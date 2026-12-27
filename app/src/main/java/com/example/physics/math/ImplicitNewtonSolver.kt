package com.example.physics.math

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

internal enum class CacheState {
  EMPTY,
  JAC_VALID_NO_LU,
  VALID_BOTH,
}

internal enum class JacobianOrigin {
  NONE,
  PRIOR_STEP,
  CURRENT_STEP_OTHER_STAGE,
  CURRENT_STAGE,
}

/**
 * Per-invocation Jacobian and LU factorization cache with exact IEEE-754 evaluation-point tracking.
 *
 * Scope is strictly local to a single `solve` or `solveFixed` call (never shared globally).
 */
internal class FactorCache {
  var state: CacheState = CacheState.EMPTY
  var origin: JacobianOrigin = JacobianOrigin.NONE
  var tJac: Double = Double.NaN
  var yJac: DoubleArray? = null
  var jacMatrix: DenseMatrix? = null
  var jacNormInf: Double = Double.NaN
  var stepsSinceJac: Int = 0
  var maxThetaSinceJac: Double = 0.0
  var factorScale: Double = Double.NaN
  var wMatrix: DenseMatrix? = null
  var lu: LuDecomposition? = null
  var lastCondEstInf: ConditionEstimate? = null

  /**
   * Exact evaluation-point check using canonicalized (`-0.0 → +0.0`) binary64 bit equality.
   * Deliberately uses no tolerance so a stale Jacobian is never mislabeled exact.
   */
  fun isExactAt(t: Double, y: DoubleArray): Boolean {
    val ref = yJac ?: return false
    if (state == CacheState.EMPTY || ref.size != y.size) return false
    if (tJac.toBits() != MathTolerances.canonicalizeZero(t).toBits()) return false
    for (i in y.indices) {
      if (ref[i].toBits() != MathTolerances.canonicalizeZero(y[i]).toBits()) return false
    }
    return true
  }

  fun storeJacobian(
    tEval: Double,
    yEval: DoubleArray,
    matrix: DenseMatrix,
    normInf: Double,
  ) {
    val copyY = DoubleArray(yEval.size) { i -> MathTolerances.canonicalizeZero(yEval[i]) }
    state = CacheState.JAC_VALID_NO_LU
    origin = JacobianOrigin.CURRENT_STAGE
    tJac = MathTolerances.canonicalizeZero(tEval)
    yJac = copyY
    jacMatrix = matrix
    jacNormInf = normInf
    stepsSinceJac = 0
    maxThetaSinceJac = 0.0
    factorScale = Double.NaN
    wMatrix = null
    lu = null
    lastCondEstInf = null
  }

  fun storeFactor(
    newFactorScale: Double,
    w: DenseMatrix,
    factor: LuDecomposition,
    condEst: ConditionEstimate?,
  ) {
    factorScale = MathTolerances.canonicalizeZero(newFactorScale)
    wMatrix = w
    lu = factor
    lastCondEstInf = condEst
    state = CacheState.VALID_BOTH
  }

  fun dropFactorKeepJacobian() {
    if (state == CacheState.VALID_BOTH) {
      state = CacheState.JAC_VALID_NO_LU
    }
    factorScale = Double.NaN
    wMatrix = null
    lu = null
    lastCondEstInf = null
  }

  fun markMovedToOtherStage() {
    if (origin == JacobianOrigin.CURRENT_STAGE) {
      origin = JacobianOrigin.CURRENT_STEP_OTHER_STAGE
    }
  }

  fun markStepAccepted(maxTheta: Double) {
    if (state == CacheState.EMPTY) return
    stepsSinceJac++
    if (maxTheta > maxThetaSinceJac) maxThetaSinceJac = maxTheta
    origin = JacobianOrigin.PRIOR_STEP
  }

  fun invalidate() {
    state = CacheState.EMPTY
    origin = JacobianOrigin.NONE
    tJac = Double.NaN
    yJac = null
    jacMatrix = null
    jacNormInf = Double.NaN
    stepsSinceJac = 0
    maxThetaSinceJac = 0.0
    factorScale = Double.NaN
    wMatrix = null
    lu = null
    lastCondEstInf = null
  }
}

/** Narrow internal seam for deterministic Stage 2B-8F estimator-filter testing (E1–E5). */
internal fun interface FilterSolveSeam {
  /**
   * Invoked for each TR-BDF2 filter solve (`solveIndex` is `1` or `2`).
   * Return `null` to execute the real [LuDecomposition.solveInto], or a custom result to inject
   * a deterministic failure/non-finite value while verifying buffer non-aliasing (`rhs !== out`).
   */
  fun interceptSolve(
    solveIndex: Int,
    lu: LuDecomposition,
    rhs: DoubleArray,
    out: DoubleArray,
  ): LinearAlgebraResult<Unit>?
}

/** Narrow internal observer seam for deterministic unit testing of refresh/cache/stage behavior. */
internal interface StageObserver {
  fun onStageAttempt(stageIndex: Int, tStage: Double, hAbs: Double, cacheOrigin: JacobianOrigin, isExactAtStart: Boolean) {}
  fun onSameHRefresh(stageIndex: Int, tStage: Double, refreshCountForStage: Int) {}
  fun onBeforeEstimatorFilter(solveIndex: Int, lu: LuDecomposition) {}
}

/** Scratch arrays reused inside a single solver invocation (never exposed publicly). */
internal class NewtonScratch(n: Int) {
  val delta = DoubleArray(n)
  val deltaTrial = DoubleArray(n)
  val yStage = DoubleArray(n)
  val yTrial = DoubleArray(n)
  val fStage = DoubleArray(n)
  val fTrial = DoubleArray(n)
  val residual = DoubleArray(n)
  val negResidual = DoubleArray(n)
  val residualTrial = DoubleArray(n)
  val stepVec = DoubleArray(n)
  val scaleRef = DoubleArray(n)
  val frozenScale = DoubleArray(n)
  val callbackIn = DoubleArray(n)
  val callbackOut = DoubleArray(n)
  val jacScratch = DoubleArray(n * n)
  val fdBaseScratch = DoubleArray(n)
  val fdPertScratch = DoubleArray(n)
}

internal sealed interface StageSolveOutcome {
  data class Converged(
    val yStage: DoubleArray,
    val fStage: DoubleArray,
    val iterations: Int,
    val maxTheta: Double,
    val refreshesUsed: Int,
  ) : StageSolveOutcome

  data object Cancelled : StageSolveOutcome

  data class BudgetExceeded(
    val limitKind: String,
    val observed: Long,
    val limit: Long,
    val detail: String,
  ) : StageSolveOutcome

  data class Failed(
    val failure: NonlinearFailure,
    val canReduceH: Boolean,
    val countsAsLinearRejection: Boolean,
    val terminalOverride: ImplicitOdeFailure? = null,
    val linearFailureForMapping: LinearAlgebraFailure? = null,
    val conditionEstimateInf: ConditionEstimate? = null,
  ) : StageSolveOutcome
}

/**
 * Increment-form modified/damped Newton solver with exact evaluation-point cache tracking,
 * stage-frozen RMS merit Armijo backtracking, and two-part stopping rule.
 *
 * Reuses [LuDecomposition], [MatrixNorms], and [OdeJacobianBuilder].
 */
internal object ImplicitNewtonSolver {

  fun solveStage(
    system: OdeSystem,
    jacobian: OdeJacobian?,
    tStage: Double,
    yBase: DoubleArray,
    hAbs: Double,
    hSigned: Double,
    dCoeff: Double,
    rhsConst: DoubleArray,
    initialDelta: DoubleArray?,
    stageIndex: Int,
    config: ImplicitOdeConfig,
    cache: FactorCache,
    counters: ImplicitRunCounters,
    scratch: NewtonScratch,
    observer: StageObserver? = null,
  ): StageSolveOutcome {
    val n = yBase.size
    val factorScale = dCoeff * hSigned
    if (!factorScale.isFinite()) {
      cache.invalidate()
      return StageSolveOutcome.Failed(
        failure = NonlinearFailure.UnrepresentableResult(
          kind = UnrepresentableKind.OVERFLOW,
          stage = "assemble_w_product",
          detail = "d * hSigned overflowed for d=$dCoeff, hSigned=$hSigned",
        ),
        canReduceH = true,
        countsAsLinearRejection = true,
        terminalOverride = ImplicitOdeFailure.UnrepresentableResult(
          kind = UnrepresentableKind.OVERFLOW,
          stage = "assemble_w_product",
          t = tStage,
          detail = "d * hSigned overflowed for d=$dCoeff, hSigned=$hSigned",
        ),
      )
    }

    // Initialize delta0 and stage-start state.
    for (i in 0 until n) {
      val d0 = if (initialDelta != null && initialDelta[i].isFinite()) initialDelta[i] else 0.0
      scratch.delta[i] = MathTolerances.canonicalizeZero(d0)
      val y0 = yBase[i] + scratch.delta[i]
      if (!y0.isFinite()) {
        cache.invalidate()
        return StageSolveOutcome.Failed(
          failure = NonlinearFailure.NonFiniteEvaluation("newton_init", 0, "Initial stage iterate overflowed at i=$i"),
          canReduceH = true,
          countsAsLinearRejection = false,
        )
      }
      scratch.yStage[i] = MathTolerances.canonicalizeZero(y0)
    }

    // Freeze scaling vector D = diag(sc) for the entire Newton stage (all iterations and line-search trials).
    for (i in 0 until n) {
      val ref = max(abs(yBase[i]), abs(scratch.yStage[i]))
      scratch.scaleRef[i] = ref
      scratch.frozenScale[i] = config.absTolAt(i) + config.relTol * ref
    }

    val isExactAtStart = cache.isExactAt(tStage, scratch.yStage)
    observer?.onStageAttempt(stageIndex, tStage, hAbs, cache.origin, isExactAtStart)

    var stageRefreshUsed = false
    var totalRefreshesForStage = 0
    val nc = config.newton
    val newtonTol = nc.toleranceFactor
    val residualTol = nc.residualToleranceFactor * newtonTol
    val pivotTol = nc.pivotTolerance ?: LuDecomposition.defaultPivotTolerance(n)

    // Ensure a valid factorization exists before entering k = 0; at most one refresh per stage.
    var needFreshJacobianAtCurrentIterate = false
    while (true) {
      if (config.isCancelled?.invoke() == true) return StageSolveOutcome.Cancelled

      // Evaluate base residual RHS at current scratch.yStage (reused by forward FD if rebuilding J).
      val f0Status = evalRhsChecked(
        system = system,
        t = tStage,
        y = scratch.yStage,
        out = scratch.fStage,
        maxRhs = config.maxRhsEvaluations,
        isCancelled = config.isCancelled,
        counters = counters,
        callbackIn = scratch.callbackIn,
        callbackOut = scratch.callbackOut,
      )
      when (f0Status) {
        RhsEvalStatus.Ok -> Unit
        RhsEvalStatus.Cancelled -> return StageSolveOutcome.Cancelled
        is RhsEvalStatus.BudgetExceeded -> return StageSolveOutcome.BudgetExceeded(
          f0Status.limitKind,
          f0Status.observed,
          f0Status.limit,
          f0Status.detail,
        )
        RhsEvalStatus.NonFinite -> {
          cache.invalidate()
          return StageSolveOutcome.Failed(
            failure = NonlinearFailure.NonFiniteEvaluation(
              stage = "newton_residual",
              iteration = 0,
              detail = "RHS returned non-finite value at stage=$stageIndex, t=$tStage, k=0",
            ),
            canReduceH = true,
            countsAsLinearRejection = false,
          )
        }
      }

      if (needFreshJacobianAtCurrentIterate) {
        cache.invalidate()
      }

      // Check whether the cache already holds a valid factor for this exact factorScale.
      val needBuildJac = cache.state == CacheState.EMPTY
      val needBuildLu = cache.state != CacheState.VALID_BOTH ||
        cache.lu == null ||
        cache.factorScale.toBits() != MathTolerances.canonicalizeZero(factorScale).toBits()

      if (needBuildJac) {
        val jacOutcome = OdeJacobianBuilder.buildJacobian(
          system = system,
          jacobian = jacobian,
          t = tStage,
          y = scratch.yStage,
          jacConfig = config.jacobian,
          maxRhsEvaluations = config.maxRhsEvaluations,
          maxJacobianEvaluations = config.maxJacobianEvaluations,
          isCancelled = config.isCancelled,
          counters = counters,
          callbackIn = scratch.callbackIn,
          callbackOut = scratch.callbackOut,
          jacScratch = scratch.jacScratch,
          precomputedBaseRhs = scratch.fStage,
          baseScratch = scratch.fdBaseScratch,
          pertScratch = scratch.fdPertScratch,
        )
        when (jacOutcome) {
          JacobianBuildResult.Cancelled -> return StageSolveOutcome.Cancelled
          is JacobianBuildResult.BudgetExceeded -> return StageSolveOutcome.BudgetExceeded(
            jacOutcome.limitKind,
            jacOutcome.observed,
            jacOutcome.limit,
            jacOutcome.detail,
          )
          is JacobianBuildResult.NonFinite -> {
            cache.invalidate()
            return StageSolveOutcome.Failed(
              failure = NonlinearFailure.NonFiniteEvaluation(jacOutcome.stage, 0, jacOutcome.detail),
              canReduceH = false,
              countsAsLinearRejection = false,
              terminalOverride = ImplicitOdeFailure.NonFiniteOutput(
                stage = jacOutcome.stage,
                t = jacOutcome.t,
                detail = jacOutcome.detail,
                stats = counters.snapshot(),
              ),
            )
          }
          is JacobianBuildResult.Unrepresentable -> {
            cache.invalidate()
            return StageSolveOutcome.Failed(
              failure = NonlinearFailure.UnrepresentableResult(jacOutcome.kind, jacOutcome.stage, jacOutcome.detail),
              canReduceH = false,
              countsAsLinearRejection = false,
              terminalOverride = ImplicitOdeFailure.UnrepresentableResult(
                kind = jacOutcome.kind,
                stage = jacOutcome.stage,
                t = jacOutcome.t,
                detail = jacOutcome.detail,
              ),
            )
          }
          is JacobianBuildResult.Ok -> {
            cache.storeJacobian(tStage, scratch.yStage, jacOutcome.matrix, jacOutcome.normInf)
            counters.recordStepTimesJacNorm(hAbs, jacOutcome.normInf)
          }
        }
      }

      if (needBuildJac || needBuildLu) {
        val jacMat = cache.jacMatrix!!
        if (!needBuildJac) {
          cache.dropFactorKeepJacobian()
        }
        val wRes = OdeJacobianBuilder.assembleIterationMatrix(jacMat, factorScale)
        val wMat = when (wRes) {
          is IterationMatrixResult.Ok -> wRes.matrix
          is IterationMatrixResult.Overflow -> {
            cache.invalidate()
            return StageSolveOutcome.Failed(
              failure = NonlinearFailure.UnrepresentableResult(UnrepresentableKind.OVERFLOW, wRes.stage, wRes.detail),
              canReduceH = true,
              countsAsLinearRejection = true,
              terminalOverride = ImplicitOdeFailure.UnrepresentableResult(
                kind = UnrepresentableKind.OVERFLOW,
                stage = wRes.stage,
                t = tStage,
                detail = wRes.detail,
              ),
            )
          }
        }

        if (counters.luFactorizations >= config.maxLuFactorizations) {
          return StageSolveOutcome.BudgetExceeded(
            limitKind = "max_lu_factorizations",
            observed = counters.luFactorizations,
            limit = config.maxLuFactorizations,
            detail = "LU factorization budget exhausted at t=$tStage",
          )
        }
        counters.luFactorizations++

        val luFactor = when (val fr = LuDecomposition.factorize(wMat, pivotTol)) {
          is LinearAlgebraResult.Ok -> fr.value
          is LinearAlgebraResult.Err -> {
            val wasExactHere = cache.isExactAt(tStage, scratch.yStage)
            cache.invalidate()
            if (!wasExactHere && !stageRefreshUsed) {
              stageRefreshUsed = true
              totalRefreshesForStage++
              needFreshJacobianAtCurrentIterate = true
              observer?.onSameHRefresh(stageIndex, tStage, totalRefreshesForStage)
              continue
            }
            return StageSolveOutcome.Failed(
              failure = NonlinearFailure.SingularJacobian(
                iteration = 0,
                linearFailure = fr.failure,
                conditionEstimateInf = null,
                detail = "LU factorization failed at stage=$stageIndex, t=$tStage: ${fr.failure}",
              ),
              canReduceH = true,
              countsAsLinearRejection = true,
              linearFailureForMapping = fr.failure,
              conditionEstimateInf = null,
            )
          }
        }

        val condEst: ConditionEstimate? = if (nc.estimateConditionOnFactor) {
          when (val cr = MatrixNorms.estimateConditionNumberInf(luFactor)) {
            is LinearAlgebraResult.Ok -> {
              counters.recordConditionEstimate(cr.value)
              cr.value
            }
            is LinearAlgebraResult.Err -> null
          }
        } else {
          null
        }
        cache.storeFactor(factorScale, wMat, luFactor, condEst)
        if (!needBuildJac) {
          counters.recordStepTimesJacNorm(hAbs, cache.jacNormInf)
        }
      }

      needFreshJacobianAtCurrentIterate = false

      // Run simplified/damped Newton loop starting from current scratch.delta and scratch.fStage.
      val loopOutcome = runNewtonLoop(
        system = system,
        tStage = tStage,
        yBase = yBase,
        factorScale = factorScale,
        rhsConst = rhsConst,
        stageIndex = stageIndex,
        config = config,
        newtonTol = newtonTol,
        residualTol = residualTol,
        cache = cache,
        counters = counters,
        scratch = scratch,
        refreshesUsed = totalRefreshesForStage,
      )

      when (loopOutcome) {
        is NewtonLoopOutcome.Converged -> return StageSolveOutcome.Converged(
          yStage = scratch.yStage,
          fStage = scratch.fStage,
          iterations = loopOutcome.iterations,
          maxTheta = loopOutcome.maxTheta,
          refreshesUsed = totalRefreshesForStage,
        )

        NewtonLoopOutcome.Cancelled -> return StageSolveOutcome.Cancelled

        is NewtonLoopOutcome.BudgetExceeded -> return StageSolveOutcome.BudgetExceeded(
          loopOutcome.limitKind,
          loopOutcome.observed,
          loopOutcome.limit,
          loopOutcome.detail,
        )

        is NewtonLoopOutcome.Failed -> {
          val canRefreshSameH = loopOutcome.refreshEligible &&
            !cache.isExactAt(tStage, scratch.yStage) &&
            !stageRefreshUsed

          if (canRefreshSameH) {
            // Preserve current finite iterate in scratch.delta / scratch.yStage and refresh J there once.
            stageRefreshUsed = true
            totalRefreshesForStage++
            needFreshJacobianAtCurrentIterate = true
            cache.invalidate()
            observer?.onSameHRefresh(stageIndex, tStage, totalRefreshesForStage)
            continue
          }

          cache.invalidate()
          return StageSolveOutcome.Failed(
            failure = loopOutcome.failure,
            canReduceH = loopOutcome.canReduceH,
            countsAsLinearRejection = loopOutcome.countsAsLinearRejection,
            linearFailureForMapping = loopOutcome.linearFailure,
            conditionEstimateInf = loopOutcome.conditionEstimateInf,
          )
        }
      }
    }
  }

  private sealed interface NewtonLoopOutcome {
    data class Converged(val iterations: Int, val maxTheta: Double) : NewtonLoopOutcome
    data object Cancelled : NewtonLoopOutcome
    data class BudgetExceeded(val limitKind: String, val observed: Long, val limit: Long, val detail: String) : NewtonLoopOutcome
    data class Failed(
      val failure: NonlinearFailure,
      val refreshEligible: Boolean,
      val canReduceH: Boolean,
      val countsAsLinearRejection: Boolean,
      val linearFailure: LinearAlgebraFailure? = null,
      val conditionEstimateInf: ConditionEstimate? = null,
    ) : NewtonLoopOutcome
  }

  private fun runNewtonLoop(
    system: OdeSystem,
    tStage: Double,
    yBase: DoubleArray,
    factorScale: Double,
    rhsConst: DoubleArray,
    stageIndex: Int,
    config: ImplicitOdeConfig,
    newtonTol: Double,
    residualTol: Double,
    cache: FactorCache,
    counters: ImplicitRunCounters,
    scratch: NewtonScratch,
    refreshesUsed: Int,
  ): NewtonLoopOutcome {
    val n = yBase.size
    val nc = config.newton
    val lu = cache.lu ?: return NewtonLoopOutcome.Failed(
      failure = NonlinearFailure.InvalidInput("Missing cached LU factor at stage=$stageIndex"),
      refreshEligible = false,
      canReduceH = false,
      countsAsLinearRejection = true,
      linearFailure = LinearAlgebraFailure.InvalidInput("Missing cached LU factor"),
    )

    var prevStepFull = Double.NaN
    var prevRes = Double.NaN
    var eta = 0.05
    var maxTheta = 0.0
    var iterationsDone = 0

    for (k in 0 until nc.maxIterations) {
      if (config.isCancelled?.invoke() == true) return NewtonLoopOutcome.Cancelled
      iterationsDone = k + 1
      counters.recordNewtonIteration(iterationsDone)

      // Form residual G(delta) = delta - factorScale * f(tStage, yBase + delta) - rhsConst.
      for (i in 0 until n) {
        val g = scratch.delta[i] - factorScale * scratch.fStage[i] - rhsConst[i]
        if (!g.isFinite()) {
          return NewtonLoopOutcome.Failed(
            failure = NonlinearFailure.NonFiniteEvaluation(
              stage = "newton_residual",
              iteration = k,
              detail = "Residual G[$i] overflowed at stage=$stageIndex, k=$k",
            ),
            refreshEligible = false,
            canReduceH = true,
            countsAsLinearRejection = false,
          )
        }
        val gc = MathTolerances.canonicalizeZero(g)
        scratch.residual[i] = gc
        scratch.negResidual[i] = MathTolerances.canonicalizeZero(-gc)
      }

      val rCurr = scaledFrozenRms(scratch.residual, scratch.frozenScale, scratch.scaleRef, config)
      if (!rCurr.isFinite()) {
        return NewtonLoopOutcome.Failed(
          failure = NonlinearFailure.NonFiniteEvaluation(
            stage = "newton_residual",
            iteration = k,
            detail = "Scaled residual norm overflowed at stage=$stageIndex, k=$k",
          ),
          refreshEligible = false,
          canReduceH = true,
          countsAsLinearRejection = false,
        )
      }

      if (counters.linearSolves >= config.maxLinearSolves) {
        return NewtonLoopOutcome.BudgetExceeded(
          limitKind = "max_linear_solves",
          observed = counters.linearSolves,
          limit = config.maxLinearSolves,
          detail = "Linear solve budget exhausted at stage=$stageIndex, k=$k",
        )
      }
      counters.linearSolves++

      when (val sr = lu.solveInto(scratch.negResidual, scratch.stepVec)) {
        is LinearAlgebraResult.Err -> {
          return NewtonLoopOutcome.Failed(
            failure = NonlinearFailure.SingularJacobian(
              iteration = k,
              linearFailure = sr.failure,
              conditionEstimateInf = cache.lastCondEstInf,
              detail = "Newton linear solve failed at stage=$stageIndex, k=$k: ${sr.failure}",
            ),
            refreshEligible = true,
            canReduceH = true,
            countsAsLinearRejection = true,
            linearFailure = sr.failure,
            conditionEstimateInf = cache.lastCondEstInf,
          )
        }
        is LinearAlgebraResult.Ok -> Unit
      }

      if (nc.computeLinearBackwardError) {
        val wMat = cache.wMatrix
        if (wMat != null) {
          when (val dr = MatrixNorms.diagnoseResidual(wMat, scratch.stepVec, scratch.negResidual, MatrixNormKind.INFINITY)) {
            is LinearAlgebraResult.Ok -> counters.recordBackwardError(dr.value.backwardError)
            is LinearAlgebraResult.Err -> Unit
          }
        }
      }

      val sFull = scaledFrozenRms(scratch.stepVec, scratch.frozenScale, scratch.scaleRef, config)
      if (!sFull.isFinite()) {
        return NewtonLoopOutcome.Failed(
          failure = NonlinearFailure.NonFiniteEvaluation(
            stage = "newton_step",
            iteration = k,
            detail = "Scaled Newton step norm overflowed at stage=$stageIndex, k=$k",
          ),
          refreshEligible = false,
          canReduceH = true,
          countsAsLinearRejection = false,
        )
      }

      // Compute full-step contraction rate theta and divergence check (k >= 1).
      var theta = 0.0
      if (k >= 1 && prevStepFull.isFinite()) {
        theta = if (prevStepFull > 0.0) sFull / prevStepFull else 0.0
        if (theta > maxTheta) maxTheta = theta
        if (theta >= nc.divergenceRateThreshold && prevRes.isFinite() && rCurr > prevRes) {
          return NewtonLoopOutcome.Failed(
            failure = NonlinearFailure.Diverged(
              iteration = k,
              lastScaledResidual = rCurr,
              lastScaledStep = sFull,
              observedRate = theta,
              detail = "Newton iteration diverged at stage=$stageIndex, k=$k (theta=$theta, r=$rCurr > $prevRes)",
            ),
            refreshEligible = true,
            canReduceH = true,
            countsAsLinearRejection = false,
          )
        }
        eta = max(eta, theta / (1.0 - minOf(theta, 0.99)))
      }

      // Line search / step acceptance.
      var acceptedAlpha = 0.0
      var rNext = Double.NaN
      var anyFiniteTrial = false
      var backtracksDone = 0

      val maxBacktracksEffective = if (nc.lineSearch == LineSearchMode.NONE || (rCurr <= residualTol && sFull <= newtonTol)) {
        0
      } else {
        nc.maxBacktracks
      }

      var alpha = 1.0
      for (m in 0..maxBacktracksEffective) {
        if (m >= 1) {
          counters.lineSearchBacktracks++
          backtracksDone = m
        }

        var stateFinite = true
        for (i in 0 until n) {
          val dt = scratch.delta[i] + alpha * scratch.stepVec[i]
          val yt = yBase[i] + dt
          if (!dt.isFinite() || !yt.isFinite()) {
            stateFinite = false
            break
          }
          scratch.deltaTrial[i] = MathTolerances.canonicalizeZero(dt)
          scratch.yTrial[i] = MathTolerances.canonicalizeZero(yt)
        }

        if (stateFinite) {
          val fTrialStatus = evalRhsChecked(
            system = system,
            t = tStage,
            y = scratch.yTrial,
            out = scratch.fTrial,
            maxRhs = config.maxRhsEvaluations,
            isCancelled = config.isCancelled,
            counters = counters,
            callbackIn = scratch.callbackIn,
            callbackOut = scratch.callbackOut,
          )
          when (fTrialStatus) {
            RhsEvalStatus.Cancelled -> return NewtonLoopOutcome.Cancelled
            is RhsEvalStatus.BudgetExceeded -> return NewtonLoopOutcome.BudgetExceeded(
              fTrialStatus.limitKind,
              fTrialStatus.observed,
              fTrialStatus.limit,
              fTrialStatus.detail,
            )
            RhsEvalStatus.NonFinite -> {
              // Non-finite trial: reject alpha and keep halving.
            }
            RhsEvalStatus.Ok -> {
              var gFinite = true
              for (i in 0 until n) {
                val g = scratch.deltaTrial[i] - factorScale * scratch.fTrial[i] - rhsConst[i]
                if (!g.isFinite()) {
                  gFinite = false
                  break
                }
                scratch.residualTrial[i] = MathTolerances.canonicalizeZero(g)
              }
              if (gFinite) {
                val rt = scaledFrozenRms(scratch.residualTrial, scratch.frozenScale, scratch.scaleRef, config)
                if (rt.isFinite()) {
                  anyFiniteTrial = true
                  val accept = when {
                    nc.lineSearch == LineSearchMode.NONE -> true
                    rCurr <= residualTol && sFull <= newtonTol && rt <= residualTol -> true
                    else -> {
                      val armijoFactor = sqrt(1.0 - 2.0 * nc.armijoC1 * alpha)
                      rt <= armijoFactor * rCurr || rt <= residualTol
                    }
                  }
                  if (accept) {
                    acceptedAlpha = alpha
                    rNext = rt
                    break
                  }
                }
              }
            }
          }
        }
        alpha *= 0.5
      }

      if (acceptedAlpha == 0.0) {
        return if (!anyFiniteTrial) {
          NewtonLoopOutcome.Failed(
            failure = NonlinearFailure.NonFiniteEvaluation(
              stage = "line_search",
              iteration = k,
              detail = "All line-search trial evaluations were non-finite at stage=$stageIndex, k=$k (refreshes=$refreshesUsed)",
            ),
            refreshEligible = false,
            canReduceH = true,
            countsAsLinearRejection = false,
          )
        } else {
          NewtonLoopOutcome.Failed(
            failure = NonlinearFailure.LineSearchStalled(
              iteration = k,
              backtracks = backtracksDone,
              lastScaledResidual = rCurr,
              alpha = alpha * 2.0,
              detail = "Backtracking line search stalled after $backtracksDone backtracks at stage=$stageIndex, k=$k",
            ),
            refreshEligible = true,
            canReduceH = true,
            countsAsLinearRejection = false,
          )
        }
      }

      // Commit trial iterate into stage scratch arrays.
      scratch.deltaTrial.copyInto(scratch.delta)
      scratch.yTrial.copyInto(scratch.yStage)
      scratch.fTrial.copyInto(scratch.fStage)

      // Two-part stopping criterion: prevent tiny-damping false stops.
      val residualOk = rNext.isFinite() && rNext <= residualTol
      val stepOk = if (acceptedAlpha == 1.0) {
        sFull <= newtonTol || (k >= 1 && theta < 1.0 && eta * sFull <= newtonTol)
      } else {
        // Strictly require full Newton correction <= newtonTol when damped (alpha < 1.0).
        sFull <= newtonTol
      }

      if (residualOk && stepOk && isAllFinite(scratch.yStage)) {
        return NewtonLoopOutcome.Converged(iterationsDone, maxTheta)
      }

      prevStepFull = if (acceptedAlpha == 1.0) sFull else Double.NaN
      prevRes = rNext
    }

    val finalR = scaledFrozenRms(scratch.residual, scratch.frozenScale, scratch.scaleRef, config)
    return NewtonLoopOutcome.Failed(
      failure = NonlinearFailure.MaxIterationsExceeded(
        iterationsPerformed = iterationsDone,
        maxIterations = nc.maxIterations,
        lastScaledResidual = finalR,
        lastScaledStep = if (prevStepFull.isFinite()) prevStepFull else 0.0,
        observedRate = if (maxTheta > 0.0) maxTheta else null,
        detail = "Newton did not converge within ${nc.maxIterations} iterations at stage=$stageIndex, t=$tStage",
      ),
      refreshEligible = true,
      canReduceH = true,
      countsAsLinearRejection = false,
    )
  }

  private sealed interface RhsEvalStatus {
    data object Ok : RhsEvalStatus
    data object Cancelled : RhsEvalStatus
    data object NonFinite : RhsEvalStatus
    data class BudgetExceeded(val limitKind: String, val observed: Long, val limit: Long, val detail: String) : RhsEvalStatus
  }

  private fun evalRhsChecked(
    system: OdeSystem,
    t: Double,
    y: DoubleArray,
    out: DoubleArray,
    maxRhs: Long,
    isCancelled: (() -> Boolean)?,
    counters: ImplicitRunCounters,
    callbackIn: DoubleArray,
    callbackOut: DoubleArray,
  ): RhsEvalStatus {
    if (isCancelled?.invoke() == true) return RhsEvalStatus.Cancelled
    if (counters.rhsEvaluations >= maxRhs) {
      return RhsEvalStatus.BudgetExceeded(
        limitKind = "max_rhs_evaluations",
        observed = counters.rhsEvaluations,
        limit = maxRhs,
        detail = "RHS evaluation budget exhausted at t=$t",
      )
    }
    val n = y.size
    for (i in 0 until n) callbackIn[i] = MathTolerances.canonicalizeZero(y[i])
    callbackOut.fill(Double.NaN, 0, n)
    counters.rhsEvaluations++
    system.evaluate(MathTolerances.canonicalizeZero(t), callbackIn, callbackOut)
    if (!isAllFinite(callbackOut)) return RhsEvalStatus.NonFinite
    for (i in 0 until n) out[i] = MathTolerances.canonicalizeZero(callbackOut[i])
    return RhsEvalStatus.Ok
  }
}
