package com.example.physics.math

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure-Kotlin stiff and implicit ordinary differential equation solver.
 *
 * Supported v1 methods:
 * - [ImplicitMethod.IMPLICIT_EULER]: order 1, A-stable, L-stable, unconditionally positive/monotone
 *   for scalar linear decay `y' = -λ y` (`λ > 0`). Uses step doubling for adaptive error control.
 * - [ImplicitMethod.IMPLICIT_TRAPEZOIDAL]: order 2, A-stable, FSAL, **not** L-stable (`R(∞) = -1`).
 *   Uses step doubling for adaptive error control.
 * - [ImplicitMethod.TR_BDF2]: order 2, stage order 2, A-stable, L-stable (`R(∞) = 0`), stiffly
 *   accurate, FSAL. Not positivity-preserving for real `hλ > 1 + √2` (Bolley–Crouzeix theorem).
 *   Uses doubly filtered embedded error estimator `ẽ = W⁻² e_raw` (provably stiffly damped for
 *   constant-`J` linear systems; a heuristic filter for nonlinear systems with varying Jacobians).
 *
 * Zero Android dependencies, zero global mutable state, strictly offline.
 */
object ImplicitOdeSolver {
  private val SQRT_2: Double = sqrt(2.0)

  // Exact TR-BDF2 constants: γ = 2 - √2, d = γ/2 = 1 - √2/2, w = √2/4.
  internal const val TR_BDF2_GAMMA_APPROX: Double = 0.5857864376269049
  internal val TR_BDF2_GAMMA: Double = 2.0 - SQRT_2
  internal val TR_BDF2_D: Double = 1.0 - SQRT_2 / 2.0
  internal val TR_BDF2_W: Double = SQRT_2 / 4.0

  // Unique order-3 interpolatory quadrature error weights e_i = b_i - b̂_i on (0, γ, 1).
  internal val TR_BDF2_E1: Double = (SQRT_2 - 1.0) / 3.0
  internal const val TR_BDF2_E2: Double = -1.0 / 3.0
  internal val TR_BDF2_E3: Double = (2.0 - SQRT_2) / 3.0

  /**
   * Adaptive implicit integration from [t0] to [tEnd] (supports forward and backward integration).
   *
   * - `TR_BDF2` uses the native doubly filtered estimator `ẽ = W⁻² e_raw`.
   * - `IMPLICIT_EULER` and `IMPLICIT_TRAPEZOIDAL` use step doubling (`h` vs two `h/2` steps).
   * - Zero-span (`t0 == tEnd`) returns immediately with `0` RHS/Jacobian/LU/linear-solve evaluations.
   * - Explicit final-step endpoint-pinning exception allows the last step to be `< minStepSize`
   *   when pinning exactly to `tEnd`, transparently flagged by [ImplicitOdeStats.finalStepWasShortPinned].
   */
  fun solve(
    system: OdeSystem,
    t0: Double,
    y0: DoubleArray,
    tEnd: Double,
    jacobian: OdeJacobian? = null,
    config: ImplicitOdeConfig = ImplicitOdeConfig(),
  ): ImplicitOdeResult<ImplicitOdeSolution> = solveInternal(
    system = system,
    t0 = t0,
    y0 = y0,
    tEnd = tEnd,
    jacobian = jacobian,
    config = config,
    filterSolveSeam = null,
    observer = null,
  )

  /**
   * Fixed-step implicit integration using exactly [stepCount] uniform steps.
   *
   * Never alters the step size, never invokes the embedded estimator, and never performs adaptive
   * error rejection. Fails terminally on any non-recoverable Newton or linear-algebra error.
   */
  fun solveFixed(
    system: OdeSystem,
    t0: Double,
    y0: DoubleArray,
    tEnd: Double,
    stepCount: Int,
    jacobian: OdeJacobian? = null,
    config: ImplicitOdeConfig = ImplicitOdeConfig(),
  ): ImplicitOdeResult<ImplicitOdeSolution> = solveFixedInternal(
    system = system,
    t0 = t0,
    y0 = y0,
    tEnd = tEnd,
    stepCount = stepCount,
    jacobian = jacobian,
    config = config,
    observer = null,
  )

  /**
   * Opt-in `O(n³)` spectral stiffness analysis at a single snapshot `(t, state, stepSize)`.
   *
   * Never invoked automatically during [solve] or [solveFixed]. Reuses [RealSchurSolver.decompose]
   * and respects `min(jacobianConfig.maxDimension, RealSchurSolver.DEFAULT_MAX_MATRIX_ORDER)`.
   */
  fun diagnoseSpectralStiffness(
    system: OdeSystem,
    t: Double,
    state: DoubleArray,
    stepSize: Double,
    jacobian: OdeJacobian? = null,
    jacobianConfig: JacobianConfig = JacobianConfig(),
    schurConfig: RealSchurConfig = RealSchurConfig(),
    explicitRealAxisRef: Double = 2.785,
  ): ImplicitOdeResult<SpectralStiffnessReport> {
    if (!t.isFinite()) return ImplicitOdeResult.Err(ImplicitOdeFailure.NonFiniteInput("t must be finite, got $t"))
    if (!stepSize.isFinite() || stepSize == 0.0) {
      return ImplicitOdeResult.Err(ImplicitOdeFailure.InvalidInput("stepSize must be finite and non-zero, got $stepSize"))
    }
    if (!explicitRealAxisRef.isFinite() || explicitRealAxisRef <= 0.0) {
      return ImplicitOdeResult.Err(
        ImplicitOdeFailure.InvalidTolerance("explicitRealAxisRef", explicitRealAxisRef, "Must be finite and > 0.0"),
      )
    }
    if (state.isEmpty()) return ImplicitOdeResult.Err(ImplicitOdeFailure.InvalidInput("state must not be empty"))
    for (i in state.indices) {
      if (!state[i].isFinite()) {
        return ImplicitOdeResult.Err(ImplicitOdeFailure.NonFiniteInput("state[$i] must be finite, got ${state[i]}"))
      }
    }
    val n = state.size
    validateJacobianConfig(n, jacobian, jacobianConfig)?.let { return ImplicitOdeResult.Err(it) }
    val maxSchurOrder = min(jacobianConfig.maxDimension, min(schurConfig.maxMatrixOrder, RealSchurSolver.DEFAULT_MAX_MATRIX_ORDER))
    if (n > maxSchurOrder) {
      return ImplicitOdeResult.Err(
        ImplicitOdeFailure.DimensionMismatch(
          "Dimension ($n) exceeds spectral diagnostic limit ($maxSchurOrder)",
        ),
      )
    }

    val yCopy = DoubleArray(n) { i -> MathTolerances.canonicalizeZero(state[i]) }
    val tCanon = MathTolerances.canonicalizeZero(t)
    val hAbs = abs(stepSize)
    val counters = ImplicitRunCounters()
    val cbIn = DoubleArray(n)
    val cbOut = DoubleArray(n)
    val jacScratch = DoubleArray(n * n)

    val jacRes = OdeJacobianBuilder.buildJacobian(
      system = system,
      jacobian = jacobian,
      t = tCanon,
      y = yCopy,
      jacConfig = jacobianConfig,
      maxRhsEvaluations = Long.MAX_VALUE,
      maxJacobianEvaluations = Long.MAX_VALUE,
      isCancelled = null,
      counters = counters,
      callbackIn = cbIn,
      callbackOut = cbOut,
      jacScratch = jacScratch,
    )
    val jacMatrix = when (jacRes) {
      is JacobianBuildResult.Ok -> jacRes.matrix
      is JacobianBuildResult.NonFinite -> return ImplicitOdeResult.Err(
        ImplicitOdeFailure.NonFiniteOutput(jacRes.stage, jacRes.t, jacRes.detail, counters.snapshot()),
      )
      is JacobianBuildResult.Unrepresentable -> return ImplicitOdeResult.Err(
        ImplicitOdeFailure.UnrepresentableResult(jacRes.kind, jacRes.stage, jacRes.t, jacRes.detail),
      )
      JacobianBuildResult.Cancelled -> return ImplicitOdeResult.Err(
        ImplicitOdeFailure.Cancelled(OdeState(tCanon, yCopy), counters.snapshot()),
      )
      is JacobianBuildResult.BudgetExceeded -> return ImplicitOdeResult.Err(
        ImplicitOdeFailure.LimitExceeded(jacRes.limitKind, jacRes.observed, jacRes.limit, tCanon, counters.snapshot(), jacRes.detail),
      )
    }

    val effectiveSchurConfig = schurConfig.copy(
      computeSchurVectors = false,
      maxMatrixOrder = maxSchurOrder,
    )
    val schur = when (val sr = RealSchurSolver.decompose(jacMatrix, effectiveSchurConfig)) {
      is SchurResult.Ok -> sr.value
      is SchurResult.Err -> return ImplicitOdeResult.Err(
        ImplicitOdeFailure.SpectralAnalysisFailed(sr.failure, "RealSchurSolver failed during spectral stiffness diagnostic"),
      )
    }

    val entries = ArrayList<ScaledEigenvalueEntry>(schur.blocks.size)
    var minReal = Double.POSITIVE_INFINITY
    var maxReal = Double.NEGATIVE_INFINITY
    var minScaledReal: Double? = Double.POSITIVE_INFINITY
    var maxScaledReal: Double? = Double.NEGATIVE_INFINITY
    var maxMod: Double? = 0.0
    var minPosMod: Double? = null
    var anyModOverflow = false

    for (block in schur.blocks) {
      val eig = block.eigenvalue
      val re: Double
      val imAbs: Double
      val mod: Double
      when (eig) {
        is SchurEigenvalue.Real -> {
          re = eig.value
          imAbs = 0.0
          mod = abs(eig.value)
        }
        is SchurEigenvalue.ComplexPair -> {
          re = eig.real
          imAbs = eig.imagAbs
          mod = hypot(eig.real, eig.imagAbs)
        }
      }
      if (re < minReal) minReal = re
      if (re > maxReal) maxReal = re

      val sReRaw = hAbs * re
      val sRe = if (sReRaw.isFinite()) MathTolerances.canonicalizeZero(sReRaw) else null
      val sImRaw = hAbs * imAbs
      val sIm = if (sImRaw.isFinite()) MathTolerances.canonicalizeZero(sImRaw) else null

      if (sRe == null) {
        minScaledReal = null
        maxScaledReal = null
      } else {
        minScaledReal = minScaledReal?.let { min(it, sRe) }
        maxScaledReal = maxScaledReal?.let { max(it, sRe) }
      }

      val modOverflow = !mod.isFinite()
      if (modOverflow) {
        anyModOverflow = true
        maxMod = null
      } else {
        maxMod = maxMod?.let { max(it, mod) }
        if (mod > 0.0) {
          minPosMod = minPosMod?.let { min(it, mod) } ?: mod
        }
      }

      entries.add(
        ScaledEigenvalueEntry(
          eigenvalue = eig,
          scaledReal = sRe,
          scaledImagAbs = sIm,
          modulus = if (modOverflow) null else MathTolerances.canonicalizeZero(mod),
          modulusOverflowed = modOverflow,
        ),
      )
    }

    val stiffnessRatio: RatioValue = when {
      anyModOverflow -> RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
      minPosMod == null -> RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
      maxMod == null -> RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
      else -> {
        val q = maxMod / minPosMod
        if (q.isFinite()) RatioValue.Defined(MathTolerances.canonicalizeZero(q))
        else RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
      }
    }

    val exceedsRef = minScaledReal != null && minScaledReal < -abs(explicitRealAxisRef)
    val highRatio = when (stiffnessRatio) {
      is RatioValue.Defined -> stiffnessRatio.value >= 100.0
      is RatioValue.Undefined -> stiffnessRatio.reason == UndefinedRatioReason.OVERFLOW
    }
    val indicator = if (exceedsRef && highRatio) {
      StiffnessIndicator.SPECTRAL_INDICATOR
    } else {
      StiffnessIndicator.NO_INDICATOR
    }

    return ImplicitOdeResult.Ok(
      SpectralStiffnessReport(
        t = tCanon,
        stepSize = stepSize,
        matrixOrder = n,
        indicator = indicator,
        eigenvalues = entries,
        minRealPart = MathTolerances.canonicalizeZero(minReal),
        maxRealPart = MathTolerances.canonicalizeZero(maxReal),
        minScaledRealPart = minScaledReal,
        maxScaledRealPart = maxScaledReal,
        maxModulus = maxMod,
        minPositiveModulus = minPosMod,
        stiffnessRatio = stiffnessRatio,
        exceedsExplicitRealAxisReference = exceedsRef,
        note = "Opt-in modal reference snapshot using RealSchurSolver; stiffness ratio threshold (100.0) and explicit real-axis reference ($explicitRealAxisRef) are reference heuristics, not universal definitions.",
      ),
    )
  }

  internal fun solveInternal(
    system: OdeSystem,
    t0: Double,
    y0: DoubleArray,
    tEnd: Double,
    jacobian: OdeJacobian?,
    config: ImplicitOdeConfig,
    filterSolveSeam: FilterSolveSeam?,
    observer: StageObserver?,
  ): ImplicitOdeResult<ImplicitOdeSolution> {
    validateImplicitConfig(t0, y0, tEnd, jacobian, config)?.let { return ImplicitOdeResult.Err(it) }

    val t0Canon = MathTolerances.canonicalizeZero(t0)
    val tEndCanon = MathTolerances.canonicalizeZero(tEnd)
    val n = y0.size
    val yCurr = DoubleArray(n) { i -> MathTolerances.canonicalizeZero(y0[i]) }
    val counters = ImplicitRunCounters()

    // Zero-span short-circuit (0 evaluations).
    if (t0Canon == tEndCanon) {
      val state = OdeState(t0Canon, yCurr)
      val traj = if (config.recordTrajectory) OdeTrajectory(doubleArrayOf(t0Canon), arrayOf(yCurr.copyOf())) else null
      return ImplicitOdeResult.Ok(ImplicitOdeSolution(state, counters.snapshot(), traj, counters.buildStiffnessSummary()))
    }

    val absSpan = abs(tEndCanon - t0Canon)
    if (!absSpan.isFinite()) {
      return ImplicitOdeResult.Err(
        ImplicitOdeFailure.UnrepresentableResult(UnrepresentableKind.OVERFLOW, "time_span", null, "Time span |tEnd - t0| overflowed"),
      )
    }
    if (config.minStepSize > absSpan) {
      return ImplicitOdeResult.Err(
        ImplicitOdeFailure.InvalidInput(
          "minStepSize (${config.minStepSize}) must be <= |tEnd - t0| ($absSpan)",
        ),
      )
    }

    val dir = if (tEndCanon > t0Canon) 1.0 else -1.0
    val hRes0 = timeResolutionFloor(t0Canon, tEndCanon)
    if (absSpan > config.maxStepSize &&
      (t0Canon + dir * config.maxStepSize == t0Canon || hRes0 > config.maxStepSize)
    ) {
      return ImplicitOdeResult.Err(
        ImplicitOdeFailure.StepSizeUnderflow(
          t = t0Canon,
          attemptedStepSize = config.maxStepSize,
          minAllowedStepSize = max(config.minStepSize, hRes0),
          lastErrorNorm = null,
          lastNonlinearFailure = null,
          stats = counters.snapshot(),
          detail = "maxStepSize (${config.maxStepSize}) cannot resolve a distinct step from t0=$t0Canon within span $absSpan",
        ),
      )
    }

    val scratch = NewtonScratch(n)
    val k1Curr = DoubleArray(n)
    val rhsConst = DoubleArray(n)
    val yStage1 = DoubleArray(n)
    val k2 = DoubleArray(n)
    val yStage2 = DoubleArray(n)
    val k3 = DoubleArray(n)
    val eRaw = DoubleArray(n)
    val eTmp = DoubleArray(n)
    val eFiltered = DoubleArray(n)
    val yHalf1 = DoubleArray(n)
    val kHalf1 = DoubleArray(n)
    val yHalf2 = DoubleArray(n)
    val kHalf2 = DoubleArray(n)

    // Initial RHS f(t0, y0) with cancel + budget guards.
    when (val initRhs = evalRhsDirect(system, t0Canon, yCurr, k1Curr, config, counters, scratch.callbackIn, scratch.callbackOut)) {
      DirectRhsResult.Ok -> Unit
      DirectRhsResult.Cancelled -> return ImplicitOdeResult.Err(
        ImplicitOdeFailure.Cancelled(OdeState(t0Canon, yCurr), counters.snapshot()),
      )
      is DirectRhsResult.BudgetExceeded -> return ImplicitOdeResult.Err(
        ImplicitOdeFailure.LimitExceeded(initRhs.limitKind, initRhs.observed, initRhs.limit, t0Canon, counters.snapshot(), initRhs.detail),
      )
      DirectRhsResult.NonFinite -> return ImplicitOdeResult.Err(
        ImplicitOdeFailure.NonFiniteOutput("initial_rhs", t0Canon, "Initial RHS evaluation returned non-finite value at t=$t0Canon", counters.snapshot()),
      )
    }

    var h = when (val hInit = selectInitialStepSize(system, t0Canon, tEndCanon, dir, absSpan, yCurr, k1Curr, config, counters, scratch)) {
      is InitialStepResult.Ok -> hInit.h
      is InitialStepResult.Err -> return ImplicitOdeResult.Err(hInit.failure)
    }

    val cache = FactorCache()
    val trajTimes = if (config.recordTrajectory) ArrayList<Double>() else null
    val trajStates = if (config.recordTrajectory) ArrayList<DoubleArray>() else null
    if (config.recordTrajectory) {
      trajTimes!!.add(t0Canon)
      trajStates!!.add(yCurr.copyOf())
    }

    var tCurr = t0Canon
    var consecutiveRejections = 0
    var prevRejected = false
    val pOrder = config.method.classicalOrder

    while (tCurr != tEndCanon) {
      if (config.isCancelled?.invoke() == true) {
        return ImplicitOdeResult.Err(ImplicitOdeFailure.Cancelled(OdeState(tCurr, yCurr), counters.snapshot()))
      }
      if (counters.acceptedSteps >= config.maxSteps) {
        return ImplicitOdeResult.Err(
          ImplicitOdeFailure.LimitExceeded(
            limitKind = "max_steps",
            observed = counters.acceptedSteps.toLong(),
            limit = config.maxSteps.toLong(),
            t = tCurr,
            stats = counters.snapshot(),
            detail = "Reached maxSteps (${config.maxSteps}) before reaching tEnd=$tEndCanon",
          ),
        )
      }

      val rem = abs(tEndCanon - tCurr)
      if (!rem.isFinite() || rem == 0.0) {
        return ImplicitOdeResult.Err(
          ImplicitOdeFailure.UnrepresentableResult(UnrepresentableKind.OVERFLOW, "remaining_span", tCurr, "Remaining time span invalid at t=$tCurr"),
        )
      }
      val hRes = timeResolutionFloor(tCurr, tEndCanon)
      val effectiveHMin = max(config.minStepSize, hRes)

      var hStep = min(h, config.maxStepSize)
      val tTrial = tCurr + dir * hStep
      if (!tTrial.isFinite()) {
        cache.invalidate()
        return ImplicitOdeResult.Err(
          ImplicitOdeFailure.UnrepresentableResult(UnrepresentableKind.OVERFLOW, "advance_time", tCurr, "tCurr + dir*h overflowed at t=$tCurr"),
        )
      }
      val isPinnedFinal: Boolean
      val tNext: Double
      if (hStep >= rem || dir * (tTrial - tEndCanon) >= 0.0) {
        hStep = rem
        tNext = tEndCanon
        isPinnedFinal = true
      } else {
        if (tTrial == tCurr) {
          cache.invalidate()
          return ImplicitOdeResult.Err(
            ImplicitOdeFailure.StepSizeUnderflow(
              t = tCurr,
              attemptedStepSize = hStep,
              minAllowedStepSize = effectiveHMin,
              lastErrorNorm = counters.lastEstimatedErrorNorm,
              lastNonlinearFailure = null,
              stats = counters.snapshot(),
              detail = "Step size $hStep rounded to zero progress from t=$tCurr",
            ),
          )
        }
        tNext = MathTolerances.canonicalizeZero(tTrial)
        isPinnedFinal = false
      }
      val hSigned = dir * hStep
      counters.attemptedSteps++

      // Prepare reuse decision for cache based on step-size delta and convergence history.
      if (cache.state != CacheState.EMPTY) {
        val dMethod = methodDiagonalCoeff(config.method)
        val newScale = dMethod * hSigned
        val staleJac = prevRejected ||
          cache.stepsSinceJac >= config.jacobian.maxStepsPerJacobian ||
          cache.maxThetaSinceJac >= config.jacobian.refreshConvergenceRateThreshold
        if (staleJac) {
          cache.invalidate()
        } else if (cache.state == CacheState.VALID_BOTH) {
          val sameSign = (newScale > 0.0 && cache.factorScale > 0.0) || (newScale < 0.0 && cache.factorScale < 0.0)
          val denom = max(abs(newScale), abs(cache.factorScale))
          val relDelta = if (denom > 0.0) abs(newScale - cache.factorScale) / denom else 0.0
          if (!sameSign || relDelta > 0.20) {
            cache.dropFactorKeepJacobian()
          }
        }
      }

      val stepOutcome = when (config.method) {
        ImplicitMethod.TR_BDF2 -> executeTrBdf2AdaptiveStep(
          system, jacobian, tCurr, tNext, yCurr, k1Curr, hStep, hSigned, config, cache, counters, scratch,
          rhsConst, yStage1, k2, yStage2, k3, eRaw, eTmp, eFiltered, filterSolveSeam, observer,
        )

        ImplicitMethod.IMPLICIT_EULER -> executeStepDoublingStep(
          system, jacobian, ImplicitMethod.IMPLICIT_EULER, tCurr, tNext, yCurr, k1Curr, hStep, hSigned, config, cache, counters, scratch,
          rhsConst, yStage1, k2, yHalf1, kHalf1, yHalf2, kHalf2, eRaw, observer,
        )

        ImplicitMethod.IMPLICIT_TRAPEZOIDAL -> executeStepDoublingStep(
          system, jacobian, ImplicitMethod.IMPLICIT_TRAPEZOIDAL, tCurr, tNext, yCurr, k1Curr, hStep, hSigned, config, cache, counters, scratch,
          rhsConst, yStage1, k2, yHalf1, kHalf1, yHalf2, kHalf2, eRaw, observer,
        )
      }

      when (stepOutcome) {
        AdaptiveStepOutcome.Cancelled -> {
          cache.invalidate()
          return ImplicitOdeResult.Err(ImplicitOdeFailure.Cancelled(OdeState(tCurr, yCurr), counters.snapshot()))
        }

        is AdaptiveStepOutcome.Terminal -> {
          cache.invalidate()
          return ImplicitOdeResult.Err(stepOutcome.failure)
        }

        is AdaptiveStepOutcome.Retry -> {
          cache.invalidate()
          prevRejected = true
          consecutiveRejections++
          when (stepOutcome.kind) {
            RetryKind.ERROR -> counters.rejectedErrorSteps++
            RetryKind.NEWTON -> counters.rejectedNewtonSteps++
            RetryKind.LINEAR -> counters.rejectedLinearSteps++
            RetryKind.ESTIMATOR -> counters.rejectedEstimatorSteps++
          }
          if (stepOutcome.errorNorm != null && stepOutcome.errorNorm.isFinite()) {
            counters.lastEstimatedErrorNorm = stepOutcome.errorNorm
          }
          if (consecutiveRejections >= config.maxConsecutiveRejections) {
            return ImplicitOdeResult.Err(
              ImplicitOdeFailure.LimitExceeded(
                limitKind = "max_consecutive_rejections",
                observed = consecutiveRejections.toLong(),
                limit = config.maxConsecutiveRejections.toLong(),
                t = tCurr,
                stats = counters.snapshot(),
                detail = stepOutcome.detail,
              ),
            )
          }

          val hNext = if (stepOutcome.kind == RetryKind.ERROR && stepOutcome.errorNorm != null && stepOutcome.errorNorm.isFinite() && stepOutcome.errorNorm > 0.0) {
            val factor = (config.safetyFactor * stepOutcome.errorNorm.pow(-1.0 / (pOrder + 1.0)))
              .coerceIn(config.minScaleFactor, 1.0)
            hStep * factor
          } else {
            hStep * config.newtonFailureScaleFactor
          }

          if (!hNext.isFinite() || hNext < effectiveHMin || tCurr + dir * hNext == tCurr) {
            return ImplicitOdeResult.Err(
              stepOutcome.underflowOverride ?: ImplicitOdeFailure.StepSizeUnderflow(
                t = tCurr,
                attemptedStepSize = hNext,
                minAllowedStepSize = effectiveHMin,
                lastErrorNorm = stepOutcome.errorNorm,
                lastNonlinearFailure = stepOutcome.lastNonlinearFailure,
                stats = counters.snapshot(),
                detail = stepOutcome.detail,
              ),
            )
          }
          h = hNext
        }

        is AdaptiveStepOutcome.Accept -> {
          // Final pre-commit cancellation checkpoint (transactional commit invariant).
          if (config.isCancelled?.invoke() == true) {
            cache.invalidate()
            return ImplicitOdeResult.Err(ImplicitOdeFailure.Cancelled(OdeState(tCurr, yCurr), counters.snapshot()))
          }

          val errNorm = stepOutcome.errorNorm
          if (!isAllFinite(stepOutcome.yNext) || !isAllFinite(stepOutcome.kNext)) {
            cache.invalidate()
            prevRejected = true
            consecutiveRejections++
            counters.rejectedNewtonSteps++
            if (consecutiveRejections >= config.maxConsecutiveRejections) {
              return ImplicitOdeResult.Err(
                ImplicitOdeFailure.LimitExceeded(
                  "max_consecutive_rejections",
                  consecutiveRejections.toLong(),
                  config.maxConsecutiveRejections.toLong(),
                  tCurr,
                  counters.snapshot(),
                  "Non-finite accepted candidate state at t=$tNext",
                ),
              )
            }
            val hNext = hStep * config.newtonFailureScaleFactor
            if (!hNext.isFinite() || hNext < effectiveHMin || tCurr + dir * hNext == tCurr) {
              return ImplicitOdeResult.Err(
                ImplicitOdeFailure.StepSizeUnderflow(
                  tCurr, hNext, effectiveHMin, errNorm, null, counters.snapshot(),
                  "Non-finite candidate state exhausted step-size floor at t=$tCurr",
                ),
              )
            }
            h = hNext
            continue
          }

          // Atomic transactional whole-step commit.
          stepOutcome.yNext.copyInto(yCurr)
          stepOutcome.kNext.copyInto(k1Curr)
          tCurr = tNext
          consecutiveRejections = 0
          counters.recordAcceptedStep(hStep, config.minStepSize, errNorm)
          cache.markStepAccepted(stepOutcome.maxTheta)
          if (config.recordTrajectory) {
            trajTimes!!.add(tCurr)
            trajStates!!.add(yCurr.copyOf())
          }

          if (!isPinnedFinal) {
            var factor = if (errNorm == 0.0) {
              config.maxScaleFactor
            } else {
              (config.safetyFactor * errNorm.pow(-1.0 / (pOrder + 1.0)))
                .coerceIn(config.minScaleFactor, config.maxScaleFactor)
            }
            if (prevRejected) factor = min(factor, 1.0)
            val hCandidate = hStep * factor
            h = if (hCandidate.isFinite() && hCandidate > 0.0) {
              hCandidate.coerceIn(config.minStepSize, config.maxStepSize)
            } else {
              hStep
            }
          }
          prevRejected = false
        }
      }
    }

    val finalState = OdeState(tCurr, yCurr)
    val traj = if (config.recordTrajectory) {
      OdeTrajectory(trajTimes!!.toDoubleArray(), trajStates!!.toTypedArray())
    } else {
      null
    }
    return ImplicitOdeResult.Ok(
      ImplicitOdeSolution(finalState, counters.snapshot(), traj, counters.buildStiffnessSummary()),
    )
  }

  internal fun solveFixedInternal(
    system: OdeSystem,
    t0: Double,
    y0: DoubleArray,
    tEnd: Double,
    stepCount: Int,
    jacobian: OdeJacobian?,
    config: ImplicitOdeConfig,
    observer: StageObserver?,
  ): ImplicitOdeResult<ImplicitOdeSolution> {
    validateImplicitConfig(t0, y0, tEnd, jacobian, config)?.let { return ImplicitOdeResult.Err(it) }
    if (stepCount < 1) {
      return ImplicitOdeResult.Err(ImplicitOdeFailure.InvalidInput("stepCount must be >= 1, got $stepCount"))
    }
    if (stepCount > config.maxSteps) {
      return ImplicitOdeResult.Err(
        ImplicitOdeFailure.LimitExceeded(
          limitKind = "max_steps",
          observed = stepCount.toLong(),
          limit = config.maxSteps.toLong(),
          t = MathTolerances.canonicalizeZero(t0),
          stats = ImplicitRunCounters().snapshot(),
          detail = "stepCount ($stepCount) exceeds maxSteps (${config.maxSteps})",
        ),
      )
    }

    val t0Canon = MathTolerances.canonicalizeZero(t0)
    val tEndCanon = MathTolerances.canonicalizeZero(tEnd)
    val n = y0.size
    val yCurr = DoubleArray(n) { i -> MathTolerances.canonicalizeZero(y0[i]) }
    val counters = ImplicitRunCounters()

    if (t0Canon == tEndCanon) {
      val state = OdeState(t0Canon, yCurr)
      val traj = if (config.recordTrajectory) OdeTrajectory(doubleArrayOf(t0Canon), arrayOf(yCurr.copyOf())) else null
      return ImplicitOdeResult.Ok(ImplicitOdeSolution(state, counters.snapshot(), traj, counters.buildStiffnessSummary()))
    }

    val absSpan = abs(tEndCanon - t0Canon)
    if (!absSpan.isFinite()) {
      return ImplicitOdeResult.Err(
        ImplicitOdeFailure.UnrepresentableResult(UnrepresentableKind.OVERFLOW, "time_span", null, "Time span |tEnd - t0| overflowed"),
      )
    }
    val hNominal = absSpan / stepCount.toDouble()
    if (!hNominal.isFinite() || hNominal <= 0.0) {
      return ImplicitOdeResult.Err(
        ImplicitOdeFailure.InvalidInput("Nominal fixed step size |tEnd - t0| / stepCount is invalid ($hNominal)"),
      )
    }
    if (hNominal < config.minStepSize || hNominal > config.maxStepSize) {
      return ImplicitOdeResult.Err(
        ImplicitOdeFailure.InvalidInput(
          "Fixed nominal step size ($hNominal) must lie in [minStepSize (${config.minStepSize}), maxStepSize (${config.maxStepSize})]",
        ),
      )
    }

    val dir = if (tEndCanon > t0Canon) 1.0 else -1.0
    val scratch = NewtonScratch(n)
    val k1Curr = DoubleArray(n)
    val rhsConst = DoubleArray(n)
    val yStage1 = DoubleArray(n)
    val k2 = DoubleArray(n)
    val yStage2 = DoubleArray(n)
    val k3 = DoubleArray(n)

    when (val initRhs = evalRhsDirect(system, t0Canon, yCurr, k1Curr, config, counters, scratch.callbackIn, scratch.callbackOut)) {
      DirectRhsResult.Ok -> Unit
      DirectRhsResult.Cancelled -> return ImplicitOdeResult.Err(
        ImplicitOdeFailure.Cancelled(OdeState(t0Canon, yCurr), counters.snapshot()),
      )
      is DirectRhsResult.BudgetExceeded -> return ImplicitOdeResult.Err(
        ImplicitOdeFailure.LimitExceeded(initRhs.limitKind, initRhs.observed, initRhs.limit, t0Canon, counters.snapshot(), initRhs.detail),
      )
      DirectRhsResult.NonFinite -> return ImplicitOdeResult.Err(
        ImplicitOdeFailure.NonFiniteOutput("initial_rhs", t0Canon, "Initial RHS evaluation returned non-finite value at t=$t0Canon", counters.snapshot()),
      )
    }

    val cache = FactorCache()
    val trajTimes = if (config.recordTrajectory) ArrayList<Double>(stepCount + 1) else null
    val trajStates = if (config.recordTrajectory) ArrayList<DoubleArray>(stepCount + 1) else null
    if (config.recordTrajectory) {
      trajTimes!!.add(t0Canon)
      trajStates!!.add(yCurr.copyOf())
    }

    var tCurr = t0Canon
    for (stepIdx in 0 until stepCount) {
      if (config.isCancelled?.invoke() == true) {
        return ImplicitOdeResult.Err(ImplicitOdeFailure.Cancelled(OdeState(tCurr, yCurr), counters.snapshot()))
      }
      val tNextRaw = if (stepIdx == stepCount - 1) tEndCanon else t0Canon + dir * ((stepIdx + 1).toDouble() * hNominal)
      if (!tNextRaw.isFinite()) {
        return ImplicitOdeResult.Err(
          ImplicitOdeFailure.UnrepresentableResult(UnrepresentableKind.OVERFLOW, "advance_time", tCurr, "Fixed step time overflowed"),
        )
      }
      val tNext = MathTolerances.canonicalizeZero(tNextRaw)
      val hStep = abs(tNext - tCurr)
      if (hStep == 0.0) {
        return ImplicitOdeResult.Err(
          ImplicitOdeFailure.StepSizeUnderflow(
            tCurr, hNominal, max(config.minStepSize, timeResolutionFloor(tCurr, tEndCanon)), null, null, counters.snapshot(),
            "Fixed step size rounded to zero progress from t=$tCurr",
          ),
        )
      }
      val hSigned = dir * hStep
      counters.attemptedSteps++

      // Reuse check (same rule, without error rejections).
      if (cache.state != CacheState.EMPTY) {
        val dMethod = methodDiagonalCoeff(config.method)
        val newScale = dMethod * hSigned
        if (cache.stepsSinceJac >= config.jacobian.maxStepsPerJacobian ||
          cache.maxThetaSinceJac >= config.jacobian.refreshConvergenceRateThreshold
        ) {
          cache.invalidate()
        } else if (cache.state == CacheState.VALID_BOTH) {
          val denom = max(abs(newScale), abs(cache.factorScale))
          val relDelta = if (denom > 0.0) abs(newScale - cache.factorScale) / denom else 0.0
          if (relDelta > 0.20) cache.dropFactorKeepJacobian()
        }
      }

      val yNextOut: DoubleArray
      val kNextOut: DoubleArray
      val maxTheta: Double

      when (config.method) {
        ImplicitMethod.IMPLICIT_EULER -> {
          rhsConst.fill(0.0)
          val s = ImplicitNewtonSolver.solveStage(
            system, jacobian, tNext, yCurr, hStep, hSigned, 1.0, rhsConst, null, 1, config, cache, counters, scratch, observer,
          )
          when (s) {
            is StageSolveOutcome.Converged -> {
              s.yStage.copyInto(yStage1)
              s.fStage.copyInto(k2)
              yNextOut = yStage1
              kNextOut = k2
              maxTheta = s.maxTheta
            }
            StageSolveOutcome.Cancelled -> return ImplicitOdeResult.Err(ImplicitOdeFailure.Cancelled(OdeState(tCurr, yCurr), counters.snapshot()))
            is StageSolveOutcome.BudgetExceeded -> return ImplicitOdeResult.Err(
              ImplicitOdeFailure.LimitExceeded(s.limitKind, s.observed, s.limit, tCurr, counters.snapshot(), s.detail),
            )
            is StageSolveOutcome.Failed -> return ImplicitOdeResult.Err(mapTerminalStageFailure(s, tCurr, hStep, 1, counters))
          }
        }

        ImplicitMethod.IMPLICIT_TRAPEZOIDAL -> {
          val d = 0.5
          for (i in 0 until n) rhsConst[i] = d * hSigned * k1Curr[i]
          val s = ImplicitNewtonSolver.solveStage(
            system, jacobian, tNext, yCurr, hStep, hSigned, d, rhsConst, null, 1, config, cache, counters, scratch, observer,
          )
          when (s) {
            is StageSolveOutcome.Converged -> {
              s.yStage.copyInto(yStage1)
              s.fStage.copyInto(k2)
              yNextOut = yStage1
              kNextOut = k2
              maxTheta = s.maxTheta
            }
            StageSolveOutcome.Cancelled -> return ImplicitOdeResult.Err(ImplicitOdeFailure.Cancelled(OdeState(tCurr, yCurr), counters.snapshot()))
            is StageSolveOutcome.BudgetExceeded -> return ImplicitOdeResult.Err(
              ImplicitOdeFailure.LimitExceeded(s.limitKind, s.observed, s.limit, tCurr, counters.snapshot(), s.detail),
            )
            is StageSolveOutcome.Failed -> return ImplicitOdeResult.Err(mapTerminalStageFailure(s, tCurr, hStep, 1, counters))
          }
        }

        ImplicitMethod.TR_BDF2 -> {
          // Stage 1: TR to tCurr + γ * hSigned (NO embedded estimator in solveFixed!).
          val tMid = MathTolerances.canonicalizeZero(tCurr + TR_BDF2_GAMMA * hSigned)
          for (i in 0 until n) rhsConst[i] = TR_BDF2_D * hSigned * k1Curr[i]
          val s1 = ImplicitNewtonSolver.solveStage(
            system, jacobian, tMid, yCurr, hStep, hSigned, TR_BDF2_D, rhsConst, null, 1, config, cache, counters, scratch, observer,
          )
          val theta1 = when (s1) {
            is StageSolveOutcome.Converged -> {
              s1.yStage.copyInto(yStage1)
              s1.fStage.copyInto(k2)
              s1.maxTheta
            }
            StageSolveOutcome.Cancelled -> return ImplicitOdeResult.Err(ImplicitOdeFailure.Cancelled(OdeState(tCurr, yCurr), counters.snapshot()))
            is StageSolveOutcome.BudgetExceeded -> return ImplicitOdeResult.Err(
              ImplicitOdeFailure.LimitExceeded(s1.limitKind, s1.observed, s1.limit, tCurr, counters.snapshot(), s1.detail),
            )
            is StageSolveOutcome.Failed -> return ImplicitOdeResult.Err(mapTerminalStageFailure(s1, tCurr, hStep, 1, counters))
          }

          if (config.isCancelled?.invoke() == true) {
            return ImplicitOdeResult.Err(ImplicitOdeFailure.Cancelled(OdeState(tCurr, yCurr), counters.snapshot()))
          }
          cache.markMovedToOtherStage()

          // Stage 2: BDF2 to tNext using same d = 1 - √2/2 (modified Newton reuse of Stage 1 factor).
          for (i in 0 until n) rhsConst[i] = TR_BDF2_W * hSigned * (k1Curr[i] + k2[i])
          val s2 = ImplicitNewtonSolver.solveStage(
            system, jacobian, tNext, yCurr, hStep, hSigned, TR_BDF2_D, rhsConst, null, 2, config, cache, counters, scratch, observer,
          )
          when (s2) {
            is StageSolveOutcome.Converged -> {
              s2.yStage.copyInto(yStage2)
              s2.fStage.copyInto(k3)
              yNextOut = yStage2
              kNextOut = k3
              maxTheta = max(theta1, s2.maxTheta)
            }
            StageSolveOutcome.Cancelled -> return ImplicitOdeResult.Err(ImplicitOdeFailure.Cancelled(OdeState(tCurr, yCurr), counters.snapshot()))
            is StageSolveOutcome.BudgetExceeded -> return ImplicitOdeResult.Err(
              ImplicitOdeFailure.LimitExceeded(s2.limitKind, s2.observed, s2.limit, tCurr, counters.snapshot(), s2.detail),
            )
            is StageSolveOutcome.Failed -> return ImplicitOdeResult.Err(mapTerminalStageFailure(s2, tCurr, hStep, 2, counters))
          }
        }
      }

      if (config.isCancelled?.invoke() == true) {
        return ImplicitOdeResult.Err(ImplicitOdeFailure.Cancelled(OdeState(tCurr, yCurr), counters.snapshot()))
      }
      if (!isAllFinite(yNextOut) || !isAllFinite(kNextOut)) {
        cache.invalidate()
        return ImplicitOdeResult.Err(
          ImplicitOdeFailure.NonFiniteOutput("candidate_state", tNext, "Non-finite fixed-step state at t=$tNext", counters.snapshot()),
        )
      }

      yNextOut.copyInto(yCurr)
      kNextOut.copyInto(k1Curr)
      tCurr = tNext
      counters.recordAcceptedStep(hStep, config.minStepSize, null)
      cache.markStepAccepted(maxTheta)
      if (config.recordTrajectory) {
        trajTimes!!.add(tCurr)
        trajStates!!.add(yCurr.copyOf())
      }
    }

    val finalState = OdeState(tCurr, yCurr)
    val traj = if (config.recordTrajectory) {
      OdeTrajectory(trajTimes!!.toDoubleArray(), trajStates!!.toTypedArray())
    } else {
      null
    }
    return ImplicitOdeResult.Ok(
      ImplicitOdeSolution(finalState, counters.snapshot(), traj, counters.buildStiffnessSummary()),
    )
  }

  private enum class RetryKind { ERROR, NEWTON, LINEAR, ESTIMATOR }

  private sealed interface AdaptiveStepOutcome {
    data class Accept(val yNext: DoubleArray, val kNext: DoubleArray, val errorNorm: Double, val maxTheta: Double) : AdaptiveStepOutcome
    data class Retry(
      val kind: RetryKind,
      val errorNorm: Double?,
      val lastNonlinearFailure: NonlinearFailure?,
      val detail: String,
      val underflowOverride: ImplicitOdeFailure? = null,
    ) : AdaptiveStepOutcome
    data object Cancelled : AdaptiveStepOutcome
    data class Terminal(val failure: ImplicitOdeFailure) : AdaptiveStepOutcome
  }

  private fun executeTrBdf2AdaptiveStep(
    system: OdeSystem,
    jacobian: OdeJacobian?,
    tCurr: Double,
    tNext: Double,
    yCurr: DoubleArray,
    k1Curr: DoubleArray,
    hStep: Double,
    hSigned: Double,
    config: ImplicitOdeConfig,
    cache: FactorCache,
    counters: ImplicitRunCounters,
    scratch: NewtonScratch,
    rhsConst: DoubleArray,
    yStage1: DoubleArray,
    k2: DoubleArray,
    yStage2: DoubleArray,
    k3: DoubleArray,
    eRaw: DoubleArray,
    eTmp: DoubleArray,
    eFiltered: DoubleArray,
    filterSolveSeam: FilterSolveSeam?,
    observer: StageObserver?,
  ): AdaptiveStepOutcome {
    val n = yCurr.size
    val tMid = MathTolerances.canonicalizeZero(tCurr + TR_BDF2_GAMMA * hSigned)
    for (i in 0 until n) {
      val v = TR_BDF2_D * hSigned * k1Curr[i]
      if (!v.isFinite()) {
        return AdaptiveStepOutcome.Retry(RetryKind.NEWTON, null, null, "TR-BDF2 stage 1 RHS constant overflowed at t=$tCurr")
      }
      rhsConst[i] = v
    }

    val s1 = ImplicitNewtonSolver.solveStage(
      system, jacobian, tMid, yCurr, hStep, hSigned, TR_BDF2_D, rhsConst, null, 1, config, cache, counters, scratch, observer,
    )
    val theta1 = when (s1) {
      is StageSolveOutcome.Converged -> {
        s1.yStage.copyInto(yStage1)
        s1.fStage.copyInto(k2)
        s1.maxTheta
      }
      StageSolveOutcome.Cancelled -> return AdaptiveStepOutcome.Cancelled
      is StageSolveOutcome.BudgetExceeded -> return AdaptiveStepOutcome.Terminal(
        ImplicitOdeFailure.LimitExceeded(s1.limitKind, s1.observed, s1.limit, tCurr, counters.snapshot(), s1.detail),
      )
      is StageSolveOutcome.Failed -> return mapAdaptiveStageFailure(s1, tCurr, hStep, 1, counters)
    }

    if (config.isCancelled?.invoke() == true) return AdaptiveStepOutcome.Cancelled
    cache.markMovedToOtherStage()

    for (i in 0 until n) {
      val v = TR_BDF2_W * hSigned * (k1Curr[i] + k2[i])
      if (!v.isFinite()) {
        return AdaptiveStepOutcome.Retry(RetryKind.NEWTON, null, null, "TR-BDF2 stage 2 RHS constant overflowed at t=$tCurr")
      }
      rhsConst[i] = v
    }

    val s2 = ImplicitNewtonSolver.solveStage(
      system, jacobian, tNext, yCurr, hStep, hSigned, TR_BDF2_D, rhsConst, null, 2, config, cache, counters, scratch, observer,
    )
    val maxTheta = when (s2) {
      is StageSolveOutcome.Converged -> {
        s2.yStage.copyInto(yStage2)
        s2.fStage.copyInto(k3)
        max(theta1, s2.maxTheta)
      }
      StageSolveOutcome.Cancelled -> return AdaptiveStepOutcome.Cancelled
      is StageSolveOutcome.BudgetExceeded -> return AdaptiveStepOutcome.Terminal(
        ImplicitOdeFailure.LimitExceeded(s2.limitKind, s2.observed, s2.limit, tCurr, counters.snapshot(), s2.detail),
      )
      is StageSolveOutcome.Failed -> return mapAdaptiveStageFailure(s2, tCurr, hStep, 2, counters)
    }

    // --- Stage 2B-8F Doubly Filtered Embedded Estimator: ẽ = W⁻² e_raw ---
    // Single immutable LU snapshot, distinct non-aliasing buffers, NO same-h refresh on failure.
    val expectedScale = MathTolerances.canonicalizeZero(TR_BDF2_D * hSigned)
    val filterLu = cache.lu
    if (cache.state != CacheState.VALID_BOTH || filterLu == null || cache.factorScale.toBits() != expectedScale.toBits()) {
      cache.invalidate()
      counters.rejectedEstimatorSteps++
      return AdaptiveStepOutcome.Terminal(
        ImplicitOdeFailure.LinearAlgebra(
          failure = LinearAlgebraFailure.InvalidInput("TR-BDF2 estimator filter requires VALID_BOTH cache matching factorScale=$expectedScale"),
          t = tCurr,
          stepSize = hStep,
          conditionEstimateInf = null,
          stats = counters.snapshot(),
        ),
      )
    }

    for (i in 0 until n) {
      val er = hSigned * (TR_BDF2_E1 * k1Curr[i] + TR_BDF2_E2 * k2[i] + TR_BDF2_E3 * k3[i])
      if (!er.isFinite()) {
        return AdaptiveStepOutcome.Retry(RetryKind.ESTIMATOR, null, null, "TR-BDF2 raw error vector non-finite at t=$tCurr")
      }
      eRaw[i] = MathTolerances.canonicalizeZero(er)
    }

    // Solve 1: eRaw -> eTmp (distinct non-aliasing buffers).
    observer?.onBeforeEstimatorFilter(1, filterLu)
    if (config.isCancelled?.invoke() == true) return AdaptiveStepOutcome.Cancelled
    if (counters.linearSolves >= config.maxLinearSolves) {
      return AdaptiveStepOutcome.Terminal(
        ImplicitOdeFailure.LimitExceeded(
          limitKind = "max_linear_solves",
          observed = counters.linearSolves,
          limit = config.maxLinearSolves,
          t = tCurr,
          stats = counters.snapshot(),
          detail = "Linear solve budget exhausted before TR-BDF2 filter solve 1 at t=$tCurr",
        ),
      )
    }
    counters.linearSolves++
    val r1 = filterSolveSeam?.interceptSolve(1, filterLu, eRaw, eTmp) ?: filterLu.solveInto(eRaw, eTmp)
    when (r1) {
      is LinearAlgebraResult.Err -> return handleEstimatorSolveError(r1.failure, 1, tCurr, hStep, cache, counters)
      is LinearAlgebraResult.Ok -> Unit
    }
    if (!isAllFinite(eTmp)) {
      return AdaptiveStepOutcome.Retry(RetryKind.ESTIMATOR, null, null, "TR-BDF2 estimator filter solve 1 produced non-finite output at t=$tCurr")
    }

    // Solve 2: eTmp -> eFiltered (distinct non-aliasing buffers, identical filterLu snapshot).
    observer?.onBeforeEstimatorFilter(2, filterLu)
    if (config.isCancelled?.invoke() == true) return AdaptiveStepOutcome.Cancelled
    if (counters.linearSolves >= config.maxLinearSolves) {
      return AdaptiveStepOutcome.Terminal(
        ImplicitOdeFailure.LimitExceeded(
          limitKind = "max_linear_solves",
          observed = counters.linearSolves,
          limit = config.maxLinearSolves,
          t = tCurr,
          stats = counters.snapshot(),
          detail = "Linear solve budget exhausted before TR-BDF2 filter solve 2 at t=$tCurr",
        ),
      )
    }
    counters.linearSolves++
    val r2 = filterSolveSeam?.interceptSolve(2, filterLu, eTmp, eFiltered) ?: filterLu.solveInto(eTmp, eFiltered)
    when (r2) {
      is LinearAlgebraResult.Err -> return handleEstimatorSolveError(r2.failure, 2, tCurr, hStep, cache, counters)
      is LinearAlgebraResult.Ok -> Unit
    }
    if (!isAllFinite(eFiltered)) {
      return AdaptiveStepOutcome.Retry(RetryKind.ESTIMATOR, null, null, "TR-BDF2 estimator filter solve 2 produced non-finite output at t=$tCurr")
    }

    val errNorm = scaledErrorNorm(yCurr, yStage2, eFiltered, config)
    if (!errNorm.isFinite()) {
      return AdaptiveStepOutcome.Retry(RetryKind.ERROR, null, null, "TR-BDF2 error norm overflowed/non-finite at t=$tCurr")
    }
    if (errNorm > 1.0) {
      return AdaptiveStepOutcome.Retry(RetryKind.ERROR, errNorm, null, "TR-BDF2 local error $errNorm > 1.0 at t=$tCurr")
    }
    return AdaptiveStepOutcome.Accept(yStage2, k3, errNorm, maxTheta)
  }

  private fun handleEstimatorSolveError(
    failure: LinearAlgebraFailure,
    solveIndex: Int,
    tCurr: Double,
    hStep: Double,
    cache: FactorCache,
    counters: ImplicitRunCounters,
  ): AdaptiveStepOutcome {
    val isStructural = failure is LinearAlgebraFailure.InvalidInput ||
      failure is LinearAlgebraFailure.DimensionMismatch ||
      failure is LinearAlgebraFailure.NonFiniteInput
    val condEst = cache.lastCondEstInf
    cache.invalidate()
    if (isStructural) {
      counters.rejectedEstimatorSteps++
      return AdaptiveStepOutcome.Terminal(
        ImplicitOdeFailure.LinearAlgebra(failure, tCurr, hStep, condEst, counters.snapshot()),
      )
    }
    return AdaptiveStepOutcome.Retry(
      kind = RetryKind.ESTIMATOR,
      errorNorm = null,
      lastNonlinearFailure = null,
      detail = "TR-BDF2 estimator filter solve $solveIndex failed at t=$tCurr: $failure",
    )
  }

  private fun executeStepDoublingStep(
    system: OdeSystem,
    jacobian: OdeJacobian?,
    method: ImplicitMethod,
    tCurr: Double,
    tNext: Double,
    yCurr: DoubleArray,
    k1Curr: DoubleArray,
    hStep: Double,
    hSigned: Double,
    config: ImplicitOdeConfig,
    cache: FactorCache,
    counters: ImplicitRunCounters,
    scratch: NewtonScratch,
    rhsConst: DoubleArray,
    yFull: DoubleArray,
    kFull: DoubleArray,
    yHalf1: DoubleArray,
    kHalf1: DoubleArray,
    yHalf2: DoubleArray,
    kHalf2: DoubleArray,
    errVec: DoubleArray,
    observer: StageObserver?,
  ): AdaptiveStepOutcome {
    val n = yCurr.size
    val d = if (method == ImplicitMethod.IMPLICIT_EULER) 1.0 else 0.5
    val errDiv = if (method == ImplicitMethod.IMPLICIT_EULER) 1.0 else 3.0

    // Full step h.
    for (i in 0 until n) rhsConst[i] = if (method == ImplicitMethod.IMPLICIT_EULER) 0.0 else d * hSigned * k1Curr[i]
    val sFull = ImplicitNewtonSolver.solveStage(
      system, jacobian, tNext, yCurr, hStep, hSigned, d, rhsConst, null, 1, config, cache, counters, scratch, observer,
    )
    val thetaFull = when (sFull) {
      is StageSolveOutcome.Converged -> {
        sFull.yStage.copyInto(yFull)
        sFull.fStage.copyInto(kFull)
        sFull.maxTheta
      }
      StageSolveOutcome.Cancelled -> return AdaptiveStepOutcome.Cancelled
      is StageSolveOutcome.BudgetExceeded -> return AdaptiveStepOutcome.Terminal(
        ImplicitOdeFailure.LimitExceeded(sFull.limitKind, sFull.observed, sFull.limit, tCurr, counters.snapshot(), sFull.detail),
      )
      is StageSolveOutcome.Failed -> return mapAdaptiveStageFailure(sFull, tCurr, hStep, 1, counters)
    }

    if (config.isCancelled?.invoke() == true) return AdaptiveStepOutcome.Cancelled
    cache.markMovedToOtherStage()

    val hHalfAbs = 0.5 * hStep
    val hHalfSigned = 0.5 * hSigned
    val tMid = MathTolerances.canonicalizeZero(tCurr + hHalfSigned)

    // Half step 1.
    for (i in 0 until n) rhsConst[i] = if (method == ImplicitMethod.IMPLICIT_EULER) 0.0 else d * hHalfSigned * k1Curr[i]
    val sH1 = ImplicitNewtonSolver.solveStage(
      system, jacobian, tMid, yCurr, hHalfAbs, hHalfSigned, d, rhsConst, null, 2, config, cache, counters, scratch, observer,
    )
    val thetaH1 = when (sH1) {
      is StageSolveOutcome.Converged -> {
        sH1.yStage.copyInto(yHalf1)
        sH1.fStage.copyInto(kHalf1)
        sH1.maxTheta
      }
      StageSolveOutcome.Cancelled -> return AdaptiveStepOutcome.Cancelled
      is StageSolveOutcome.BudgetExceeded -> return AdaptiveStepOutcome.Terminal(
        ImplicitOdeFailure.LimitExceeded(sH1.limitKind, sH1.observed, sH1.limit, tCurr, counters.snapshot(), sH1.detail),
      )
      is StageSolveOutcome.Failed -> return mapAdaptiveStageFailure(sH1, tCurr, hHalfAbs, 2, counters)
    }

    if (config.isCancelled?.invoke() == true) return AdaptiveStepOutcome.Cancelled

    // Half step 2 (reuses factorScale = d * hHalfSigned from half step 1).
    for (i in 0 until n) rhsConst[i] = if (method == ImplicitMethod.IMPLICIT_EULER) 0.0 else d * hHalfSigned * kHalf1[i]
    val sH2 = ImplicitNewtonSolver.solveStage(
      system, jacobian, tNext, yHalf1, hHalfAbs, hHalfSigned, d, rhsConst, null, 3, config, cache, counters, scratch, observer,
    )
    val thetaH2 = when (sH2) {
      is StageSolveOutcome.Converged -> {
        sH2.yStage.copyInto(yHalf2)
        sH2.fStage.copyInto(kHalf2)
        sH2.maxTheta
      }
      StageSolveOutcome.Cancelled -> return AdaptiveStepOutcome.Cancelled
      is StageSolveOutcome.BudgetExceeded -> return AdaptiveStepOutcome.Terminal(
        ImplicitOdeFailure.LimitExceeded(sH2.limitKind, sH2.observed, sH2.limit, tCurr, counters.snapshot(), sH2.detail),
      )
      is StageSolveOutcome.Failed -> return mapAdaptiveStageFailure(sH2, tCurr, hHalfAbs, 3, counters)
    }

    for (i in 0 until n) {
      val e = (yHalf2[i] - yFull[i]) / errDiv
      if (!e.isFinite()) {
        return AdaptiveStepOutcome.Retry(RetryKind.ERROR, null, null, "Step-doubling error difference non-finite at t=$tCurr")
      }
      errVec[i] = e
    }
    val errNorm = scaledErrorNorm(yCurr, yHalf2, errVec, config)
    if (!errNorm.isFinite()) {
      return AdaptiveStepOutcome.Retry(RetryKind.ERROR, null, null, "Step-doubling error norm overflowed at t=$tCurr")
    }
    if (errNorm > 1.0) {
      return AdaptiveStepOutcome.Retry(RetryKind.ERROR, errNorm, null, "Step-doubling local error $errNorm > 1.0 at t=$tCurr")
    }
    return AdaptiveStepOutcome.Accept(yHalf2, kHalf2, errNorm, max(thetaFull, max(thetaH1, thetaH2)))
  }

  private fun mapAdaptiveStageFailure(
    failed: StageSolveOutcome.Failed,
    tCurr: Double,
    hStep: Double,
    stageIndex: Int,
    counters: ImplicitRunCounters,
  ): AdaptiveStepOutcome {
    if (!failed.canReduceH) {
      val terminal = failed.terminalOverride ?: when (val lf = failed.linearFailureForMapping) {
        null -> ImplicitOdeFailure.NonlinearSolveFailed(failed.failure, tCurr, hStep, stageIndex, counters.snapshot())
        else -> ImplicitOdeFailure.LinearAlgebra(lf, tCurr, hStep, failed.conditionEstimateInf, counters.snapshot())
      }
      return AdaptiveStepOutcome.Terminal(terminal)
    }
    val kind = if (failed.countsAsLinearRejection) RetryKind.LINEAR else RetryKind.NEWTON
    return AdaptiveStepOutcome.Retry(
      kind = kind,
      errorNorm = null,
      lastNonlinearFailure = failed.failure,
      detail = "Stage $stageIndex failed at t=$tCurr, h=$hStep: ${failed.failure}",
    )
  }

  private fun mapTerminalStageFailure(
    failed: StageSolveOutcome.Failed,
    tCurr: Double,
    hStep: Double,
    stageIndex: Int,
    counters: ImplicitRunCounters,
  ): ImplicitOdeFailure {
    failed.terminalOverride?.let { return it }
    val lf = failed.linearFailureForMapping
    return if (failed.failure is NonlinearFailure.SingularJacobian && lf != null) {
      ImplicitOdeFailure.LinearAlgebra(lf, tCurr, hStep, failed.conditionEstimateInf, counters.snapshot())
    } else {
      ImplicitOdeFailure.NonlinearSolveFailed(failed.failure, tCurr, hStep, stageIndex, counters.snapshot())
    }
  }

  private fun methodDiagonalCoeff(method: ImplicitMethod): Double = when (method) {
    ImplicitMethod.IMPLICIT_EULER -> 1.0
    ImplicitMethod.IMPLICIT_TRAPEZOIDAL -> 0.5
    ImplicitMethod.TR_BDF2 -> TR_BDF2_D
  }

  private sealed interface DirectRhsResult {
    data object Ok : DirectRhsResult
    data object Cancelled : DirectRhsResult
    data object NonFinite : DirectRhsResult
    data class BudgetExceeded(val limitKind: String, val observed: Long, val limit: Long, val detail: String) : DirectRhsResult
  }

  private fun evalRhsDirect(
    system: OdeSystem,
    t: Double,
    y: DoubleArray,
    out: DoubleArray,
    config: ImplicitOdeConfig,
    counters: ImplicitRunCounters,
    callbackIn: DoubleArray,
    callbackOut: DoubleArray,
  ): DirectRhsResult {
    if (config.isCancelled?.invoke() == true) return DirectRhsResult.Cancelled
    if (counters.rhsEvaluations >= config.maxRhsEvaluations) {
      return DirectRhsResult.BudgetExceeded(
        "max_rhs_evaluations",
        counters.rhsEvaluations,
        config.maxRhsEvaluations,
        "RHS evaluation budget exhausted at t=$t",
      )
    }
    val n = y.size
    for (i in 0 until n) callbackIn[i] = MathTolerances.canonicalizeZero(y[i])
    callbackOut.fill(Double.NaN, 0, n)
    counters.rhsEvaluations++
    system.evaluate(MathTolerances.canonicalizeZero(t), callbackIn, callbackOut)
    if (!isAllFinite(callbackOut)) return DirectRhsResult.NonFinite
    for (i in 0 until n) out[i] = MathTolerances.canonicalizeZero(callbackOut[i])
    return DirectRhsResult.Ok
  }

  private sealed interface InitialStepResult {
    data class Ok(val h: Double) : InitialStepResult
    data class Err(val failure: ImplicitOdeFailure) : InitialStepResult
  }

  private fun selectInitialStepSize(
    system: OdeSystem,
    t0: Double,
    tEnd: Double,
    dir: Double,
    absSpan: Double,
    y0: DoubleArray,
    k1: DoubleArray,
    config: ImplicitOdeConfig,
    counters: ImplicitRunCounters,
    scratch: NewtonScratch,
  ): InitialStepResult {
    val hRes0 = timeResolutionFloor(t0, tEnd)
    val explicit = config.initialStepSize
    if (explicit != null) {
      val hSel = min(explicit, absSpan)
      if (hSel < absSpan && t0 + dir * hSel == t0) {
        return InitialStepResult.Err(
          ImplicitOdeFailure.StepSizeUnderflow(
            t0, hSel, max(config.minStepSize, hRes0), null, null, counters.snapshot(),
            "Explicit initialStepSize ($hSel) rounds to zero progress from t0=$t0",
          ),
        )
      }
      return InitialStepResult.Ok(hSel)
    }

    // Guaranteed 0 < lower0 <= upper0 < +Infinity.
    val upper0 = min(config.maxStepSize, absSpan)
    val lower0 = if (config.minStepSize > 0.0) config.minStepSize else min(1e-12, upper0)

    val n = y0.size
    for (i in 0 until n) {
      scratch.scaleRef[i] = abs(y0[i])
      scratch.frozenScale[i] = config.absTolAt(i) + config.relTol * abs(y0[i])
    }
    val d0 = scaledFrozenRms(y0, scratch.frozenScale, scratch.scaleRef, config)
    val d1 = scaledFrozenRms(k1, scratch.frozenScale, scratch.scaleRef, config)

    val h0Raw = if (!d0.isFinite() || !d1.isFinite() || d0 < 1e-5 || d1 < 1e-5) {
      min(1e-6, upper0)
    } else {
      0.01 * (d0 / d1)
    }
    var h0 = if (h0Raw.isFinite() && h0Raw > 0.0) h0Raw.coerceIn(lower0, upper0) else lower0

    var tProbe = if (h0 == absSpan) tEnd else t0 + dir * h0
    if (!tProbe.isFinite()) {
      return InitialStepResult.Err(
        ImplicitOdeFailure.UnrepresentableResult(UnrepresentableKind.OVERFLOW, "initial_step_time", t0, "t0 + dir*h0 overflowed"),
      )
    }
    if (h0 < absSpan && tProbe == t0) {
      val hCand = min(upper0, max(hRes0, lower0))
      if (hCand < absSpan && (t0 + dir * hCand == t0 || !(t0 + dir * hCand).isFinite())) {
        return InitialStepResult.Err(
          ImplicitOdeFailure.StepSizeUnderflow(
            t0, hCand, max(config.minStepSize, hRes0), null, null, counters.snapshot(),
            "Unable to select resolvable initial step from t0=$t0",
          ),
        )
      }
      return InitialStepResult.Ok(hCand)
    }

    // Up to 4 deterministic halvings if yProbe overflows.
    var probeStateValid = false
    for (attempt in 0..4) {
      val hSigned = dir * h0
      var allFin = true
      for (i in 0 until n) {
        val yp = y0[i] + hSigned * k1[i]
        if (!yp.isFinite()) {
          allFin = false
          break
        }
        scratch.yTrial[i] = MathTolerances.canonicalizeZero(yp)
      }
      if (allFin) {
        probeStateValid = true
        break
      }
      if (attempt < 4 && h0 * 0.5 >= lower0) {
        h0 *= 0.5
        tProbe = if (h0 == absSpan) tEnd else t0 + dir * h0
        if (!tProbe.isFinite() || (h0 < absSpan && tProbe == t0)) break
      } else {
        break
      }
    }
    if (!probeStateValid) {
      return InitialStepResult.Ok(lower0)
    }

    val probeStatus = evalRhsDirect(system, tProbe, scratch.yTrial, scratch.fTrial, config, counters, scratch.callbackIn, scratch.callbackOut)
    when (probeStatus) {
      DirectRhsResult.Ok -> Unit
      DirectRhsResult.Cancelled -> return InitialStepResult.Err(
        ImplicitOdeFailure.Cancelled(OdeState(t0, y0), counters.snapshot()),
      )
      is DirectRhsResult.BudgetExceeded -> return InitialStepResult.Err(
        ImplicitOdeFailure.LimitExceeded(probeStatus.limitKind, probeStatus.observed, probeStatus.limit, t0, counters.snapshot(), probeStatus.detail),
      )
      DirectRhsResult.NonFinite -> return InitialStepResult.Ok(lower0)
    }

    for (i in 0 until n) {
      scratch.residual[i] = scratch.fTrial[i] - k1[i]
    }
    val d2Num = scaledFrozenRms(scratch.residual, scratch.frozenScale, scratch.scaleRef, config)
    val d2 = if (d2Num.isFinite() && h0 > 0.0) d2Num / h0 else Double.POSITIVE_INFINITY
    val maxD = max(d1, d2)
    val p = config.method.classicalOrder
    val h1 = when {
      !maxD.isFinite() -> h0 * 0.1
      maxD <= 1e-15 -> max(1e-6, h0 * 1e-3)
      else -> (0.01 / maxD).pow(1.0 / (p + 1.0))
    }
    var hSelected = if (h1.isFinite() && h1 > 0.0) min(100.0 * h0, h1).coerceIn(lower0, upper0) else lower0
    if (hSelected < absSpan && t0 + dir * hSelected == t0) {
      hSelected = min(upper0, max(hRes0, lower0))
      if (hSelected < absSpan && t0 + dir * hSelected == t0) {
        return InitialStepResult.Err(
          ImplicitOdeFailure.StepSizeUnderflow(
            t0, hSelected, max(config.minStepSize, hRes0), null, null, counters.snapshot(),
            "Unable to select resolvable initial step from t0=$t0",
          ),
        )
      }
    }
    if (hSelected >= absSpan || dir * ((t0 + dir * hSelected) - tEnd) >= 0.0) {
      hSelected = absSpan
    }
    return InitialStepResult.Ok(hSelected)
  }
}
