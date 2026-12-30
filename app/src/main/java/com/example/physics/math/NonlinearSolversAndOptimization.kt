package com.example.physics.math

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Finite-difference strategy used when an analytic Jacobian is omitted. */
enum class FiniteDiffJacobianMode {
  /** One-sided forward difference (`n` evaluations per Jacobian; flips backward near upper bound). */
  FORWARD,

  /** Two-sided central difference (`2n` evaluations per Jacobian; falls back one-sided near bounds). */
  CENTRAL,
}

/** Explicit convergence reason for nonlinear solvers and derivative-free optimization. */
enum class NonlinearTerminationReason {
  CONVERGED_RESIDUAL,
  CONVERGED_STEP,
  CONVERGED_GRADIENT,
  CONVERGED_COST_CHANGE,
  CONVERGED_SIMPLEX,
}

/** Typed failure taxonomy for multivariate Newton, Levenberg–Marquardt, and Nelder–Mead APIs. */
sealed interface NonlinearOptFailure {
  data class InvalidInput(val detail: String) : NonlinearOptFailure
  data class DimensionMismatch(val detail: String) : NonlinearOptFailure
  data class NonFiniteInput(val detail: String) : NonlinearOptFailure
  data class NonFiniteOutput(val detail: String) : NonlinearOptFailure

  data class SingularJacobian(
    val iteration: Int,
    val detail: String,
  ) : NonlinearOptFailure

  data class LineSearchStalled(
    val iteration: Int,
    val residualNorm: Double,
    val lastX: DoubleArray,
    val detail: String,
  ) : NonlinearOptFailure {
    fun copyLastX(): DoubleArray = lastX.copyOf()
  }

  data class DampingExhausted(
    val iteration: Int,
    val lambda: Double,
    val cost: Double,
    val lastPoint: DoubleArray,
    val detail: String,
  ) : NonlinearOptFailure {
    fun copyLastPoint(): DoubleArray = lastPoint.copyOf()
  }

  data class MaxIterationsExceeded(
    val iterations: Int,
    val functionEvaluations: Int,
    val metric: Double,
    val bestPoint: DoubleArray,
    val detail: String,
  ) : NonlinearOptFailure {
    fun copyBestPoint(): DoubleArray = bestPoint.copyOf()
  }

  data class MaxEvaluationsExceeded(
    val iterations: Int,
    val functionEvaluations: Int,
    val metric: Double,
    val bestPoint: DoubleArray,
    val detail: String,
  ) : NonlinearOptFailure {
    fun copyBestPoint(): DoubleArray = bestPoint.copyOf()
  }
}

/** Result wrapper returned by checked multivariate nonlinear solvers and optimizers. */
sealed interface NonlinearSolveResult<out T> {
  data class Ok<T>(val value: T) : NonlinearSolveResult<T>
  data class Err(val failure: NonlinearOptFailure) : NonlinearSolveResult<Nothing>
}

// =============================================================================
// 1. Damped Multivariate Newton Solver: F(x) = 0
// =============================================================================

/** Configuration for [MultivariateNewtonSolver.solve]. */
data class MultivariateNewtonConfig(
  val fTol: Double = 1e-10,
  val xTol: Double = 1e-10,
  val maxIterations: Int = 50,
  val maxFunctionEvaluations: Int = 2_000,
  val maxBacktracks: Int = 12,
  val armijoC1: Double = 1e-4,
  val jacobianMode: FiniteDiffJacobianMode = FiniteDiffJacobianMode.CENTRAL,
  val singularPivotTol: Double = 1e-14,
  val scaleVector: DoubleArray? = null,
) {
  companion object {
    const val HARD_MAX_DIMENSION: Int = 256
  }
}

/** Solution and diagnostics returned by [MultivariateNewtonSolver.solve]. */
class MultivariateNewtonSolution internal constructor(
  private val xData: DoubleArray,
  private val residualData: DoubleArray,
  val residualNorm2: Double,
  val lastScaledStepNorm: Double,
  val iterations: Int,
  val functionEvaluations: Int,
  val jacobianEvaluations: Int,
  val terminationReason: NonlinearTerminationReason,
  val estimatedConditionNumberInf: Double?,
) {
  fun copyX(): DoubleArray = xData.copyOf()
  fun copyResidual(): DoubleArray = residualData.copyOf()
}

/**
 * Reusable damped multivariate Newton solver for square nonlinear systems `F(x) = 0`.
 *
 * Uses existing [LuDecomposition] for the linear Newton step `J Δx = -F(x)`,
 * [MatrixNorms.estimateConditionNumberInf] for conditioning diagnostics, and Armijo backtracking
 * on the merit function `φ(x) = ½ ‖F(x)‖₂²`.
 *
 * Practical limit: `n <= 256` (`O(n³)` per Newton step).
 */
object MultivariateNewtonSolver {
  fun solve(
    initialGuess: DoubleArray,
    system: (DoubleArray) -> DoubleArray,
    analyticJacobian: ((DoubleArray) -> DenseMatrix)? = null,
    config: MultivariateNewtonConfig = MultivariateNewtonConfig(),
  ): NonlinearSolveResult<MultivariateNewtonSolution> {
    val n = initialGuess.size
    if (n < 1 || n > MultivariateNewtonConfig.HARD_MAX_DIMENSION) {
      return NonlinearSolveResult.Err(
        NonlinearOptFailure.InvalidInput("Dimension must be in [1, ${MultivariateNewtonConfig.HARD_MAX_DIMENSION}], got $n"),
      )
    }
    if (!config.fTol.isFinite() || config.fTol <= 0.0 ||
      !config.xTol.isFinite() || config.xTol <= 0.0 ||
      config.maxIterations < 1 || config.maxFunctionEvaluations < 1 ||
      config.maxBacktracks < 0 || !config.armijoC1.isFinite() || config.armijoC1 <= 0.0 || config.armijoC1 >= 0.5 ||
      !config.singularPivotTol.isFinite() || config.singularPivotTol < 0.0
    ) {
      return NonlinearSolveResult.Err(NonlinearOptFailure.InvalidInput("Invalid MultivariateNewtonConfig"))
    }
    for (i in 0 until n) {
      if (!initialGuess[i].isFinite()) {
        return NonlinearSolveResult.Err(NonlinearOptFailure.NonFiniteInput("initialGuess[$i] is not finite"))
      }
    }
    val scales = resolveScales(n, config.scaleVector)
      ?: return NonlinearSolveResult.Err(NonlinearOptFailure.InvalidInput("Invalid scaleVector (must match length $n and be > 0)"))

    var funcEvals = 0
    var jacEvals = 0
    fun evalF(pt: DoubleArray): NonlinearSolveResult<DoubleArray> {
      if (funcEvals >= config.maxFunctionEvaluations) {
        return NonlinearSolveResult.Err(
          NonlinearOptFailure.MaxEvaluationsExceeded(0, funcEvals, Double.NaN, pt.copyOf(), "Function evaluation budget exceeded"),
        )
      }
      funcEvals++
      val out = system(pt.copyOf())
      if (out.size != n) {
        return NonlinearSolveResult.Err(
          NonlinearOptFailure.DimensionMismatch("system returned length ${out.size}, expected $n"),
        )
      }
      for (i in 0 until n) {
        if (!out[i].isFinite()) {
          return NonlinearSolveResult.Err(NonlinearOptFailure.NonFiniteOutput("system[$i] returned non-finite value: ${out[i]}"))
        }
      }
      return NonlinearSolveResult.Ok(out)
    }

    var x = initialGuess.copyOf()
    var f = when (val r = evalF(x)) {
      is NonlinearSolveResult.Ok -> r.value
      is NonlinearSolveResult.Err -> return r
    }
    var fNorm = norm2(f)
    if (fNorm <= config.fTol) {
      return NonlinearSolveResult.Ok(
        MultivariateNewtonSolution(x, f, fNorm, 0.0, 0, funcEvals, jacEvals, NonlinearTerminationReason.CONVERGED_RESIDUAL, null),
      )
    }

    var lastCond: Double? = null
    for (iter in 1..config.maxIterations) {
      jacEvals++
      val jMat = if (analyticJacobian != null) {
        val j = analyticJacobian(x.copyOf())
        if (j.rows != n || j.cols != n) {
          return NonlinearSolveResult.Err(
            NonlinearOptFailure.DimensionMismatch("analyticJacobian must be ${n}x$n, got ${j.rows}x${j.cols}"),
          )
        }
        j
      } else {
        when (val jr = buildFiniteDiffJacobian(x, f, n, n, config.jacobianMode, null, null, config.maxFunctionEvaluations, funcEvals) { pt ->
          system(pt)
        }) {
          is OptJacobianBuildResult.Ok -> {
            funcEvals = jr.newEvalCount
            jr.matrix
          }
          is OptJacobianBuildResult.BudgetExceeded -> {
            return NonlinearSolveResult.Err(
              NonlinearOptFailure.MaxEvaluationsExceeded(iter, jr.evalCount, fNorm, x.copyOf(), "Evaluation budget exhausted during Jacobian"),
            )
          }
          is OptJacobianBuildResult.Err -> return NonlinearSolveResult.Err(jr.failure)
        }
      }

      val lu = when (val r = LuDecomposition.factorize(jMat, pivotTol = config.singularPivotTol)) {
        is LinearAlgebraResult.Ok -> r.value
        is LinearAlgebraResult.Err -> {
          return NonlinearSolveResult.Err(
            NonlinearOptFailure.SingularJacobian(iter, "LU factorization failed: ${r.failure}"),
          )
        }
      }
      lastCond = when (val cr = MatrixNorms.estimateConditionNumberInf(lu)) {
        is LinearAlgebraResult.Ok -> (cr.value.value as? RatioValue.Defined)?.value
        is LinearAlgebraResult.Err -> null
      }

      val rhs = DoubleArray(n) { -f[it] }
      val step = when (val sr = lu.solve(rhs)) {
        is LinearAlgebraResult.Ok -> sr.value
        is LinearAlgebraResult.Err -> {
          return NonlinearSolveResult.Err(
            NonlinearOptFailure.SingularJacobian(iter, "Newton linear solve failed: ${sr.failure}"),
          )
        }
      }

      // Merit φ(x) = 0.5 ||F(x)||²; directional derivative along Newton step is -||F(x)||² = -2 φ(x).
      val phi0 = 0.5 * fNorm * fNorm
      var alpha = 1.0
      var accepted = false
      var xNext = x
      var fNext = f
      var fNormNext = fNorm
      for (bt in 0..config.maxBacktracks) {
        val cand = DoubleArray(n) { i -> x[i] + alpha * step[i] }
        if (cand.any { !it.isFinite() }) {
          alpha *= 0.5
          continue
        }
        val fCandRes = evalF(cand)
        if (fCandRes is NonlinearSolveResult.Err) {
          val fail = fCandRes.failure
          if (fail is NonlinearOptFailure.MaxEvaluationsExceeded) {
            return NonlinearSolveResult.Err(
              NonlinearOptFailure.MaxEvaluationsExceeded(iter, funcEvals, fNorm, x.copyOf(), fail.detail),
            )
          }
          if (fail is NonlinearOptFailure.NonFiniteOutput) {
            alpha *= 0.5
            continue
          }
          return fCandRes
        }
        val fCand = (fCandRes as NonlinearSolveResult.Ok).value
        val candNorm = norm2(fCand)
        val phiCand = 0.5 * candNorm * candNorm
        if (phiCand <= (1.0 - 2.0 * config.armijoC1 * alpha) * phi0) {
          accepted = true
          xNext = cand
          fNext = fCand
          fNormNext = candNorm
          break
        }
        alpha *= 0.5
      }

      if (!accepted) {
        return NonlinearSolveResult.Err(
          NonlinearOptFailure.LineSearchStalled(
            iter,
            fNorm,
            x.copyOf(),
            "Armijo backtracking stalled after ${config.maxBacktracks + 1} trials",
          ),
        )
      }

      val scaledStep = scaledStepInfNorm(x, xNext, scales)
      x = xNext
      f = fNext
      fNorm = fNormNext

      if (fNorm <= config.fTol) {
        return NonlinearSolveResult.Ok(
          MultivariateNewtonSolution(x, f, fNorm, scaledStep, iter, funcEvals, jacEvals, NonlinearTerminationReason.CONVERGED_RESIDUAL, lastCond),
        )
      }
      if (scaledStep <= config.xTol && fNorm <= max(config.fTol * 1e3, 1e-6)) {
        return NonlinearSolveResult.Ok(
          MultivariateNewtonSolution(x, f, fNorm, scaledStep, iter, funcEvals, jacEvals, NonlinearTerminationReason.CONVERGED_STEP, lastCond),
        )
      }
    }

    return NonlinearSolveResult.Err(
      NonlinearOptFailure.MaxIterationsExceeded(
        config.maxIterations,
        funcEvals,
        fNorm,
        x.copyOf(),
        "Newton did not converge within ${config.maxIterations} iterations (||F||=$fNorm)",
      ),
    )
  }
}

// =============================================================================
// 2. Levenberg–Marquardt Nonlinear Least Squares
// =============================================================================

/** Configuration for [LevenbergMarquardtSolver.solve]. */
data class LevenbergMarquardtConfig(
  val xTol: Double = 1e-9,
  val gTol: Double = 1e-10,
  val fTol: Double = 1e-12,
  val maxIterations: Int = 100,
  val maxFunctionEvaluations: Int = 5_000,
  val initialLambda: Double = 1e-3,
  val lambdaMin: Double = 1e-15,
  val lambdaMax: Double = 1e15,
  val jacobianMode: FiniteDiffJacobianMode = FiniteDiffJacobianMode.CENTRAL,
  val rankRelTol: Double = 1e-12,
  val scaleVector: DoubleArray? = null,
  /**
   * When `null`, defaults to `true` for unweighted fits (`weights == null`) and `false` for
   * explicitly weighted fits (`weights != null`, where weights represent `1/σ_i²`).
   */
  val scaleCovarianceByReducedChiSquared: Boolean? = null,
) {
  companion object {
    const val HARD_MAX_PARAMETERS: Int = 128
  }
}

/** Solution, fit statistics, and covariance diagnostics from [LevenbergMarquardtSolver.solve]. */
class LevenbergMarquardtSolution internal constructor(
  private val pData: DoubleArray,
  private val residualData: DoubleArray,
  private val weightedResidualData: DoubleArray,
  val chiSquared: Double,
  val cost: Double,
  val degreesOfFreedom: Int,
  val reducedChiSquared: Double?,
  val gradientInfNorm: Double,
  val lastScaledStepNorm: Double,
  val finalLambda: Double,
  val iterations: Int,
  val functionEvaluations: Int,
  val jacobianEvaluations: Int,
  val terminationReason: NonlinearTerminationReason,
  val activeBoundIndices: IntArray,
  val covarianceValid: Boolean,
  val covarianceNote: String,
  private val covarianceMat: DenseMatrix?,
  private val stdErrData: DoubleArray?,
) {
  fun copyParameters(): DoubleArray = pData.copyOf()
  fun copyResiduals(): DoubleArray = residualData.copyOf()
  fun copyWeightedResiduals(): DoubleArray = weightedResidualData.copyOf()
  fun copyActiveBoundIndices(): IntArray = activeBoundIndices.copyOf()
  fun copyCovarianceMatrix(): DenseMatrix? = covarianceMat
  fun copyStandardErrors(): DoubleArray? = stdErrData?.copyOf()
}

/**
 * Reusable box-bounded or unconstrained **Levenberg–Marquardt** nonlinear least-squares solver
 * minimizing `½ Σ w_i r_i(p)²`.
 *
 * Uses augmented Householder **[QrDecomposition]** on `[J_w; √λ D] Δp = [-r_w; 0]` rather than
 * forming normal equations `Jᵀ J`. Parameter covariance `(J_freeᵀ W J_free)⁻¹` is computed directly
 * from the QR factor `R` via triangular solves whenever the free-parameter Jacobian has full rank
 * and `m >= freeParams`.
 */
object LevenbergMarquardtSolver {
  fun solve(
    initialParams: DoubleArray,
    residual: (DoubleArray) -> DoubleArray,
    analyticJacobian: ((DoubleArray) -> DenseMatrix)? = null,
    weights: DoubleArray? = null,
    lowerBounds: DoubleArray? = null,
    upperBounds: DoubleArray? = null,
    config: LevenbergMarquardtConfig = LevenbergMarquardtConfig(),
  ): NonlinearSolveResult<LevenbergMarquardtSolution> {
    val n = initialParams.size
    if (n < 1 || n > LevenbergMarquardtConfig.HARD_MAX_PARAMETERS) {
      return NonlinearSolveResult.Err(
        NonlinearOptFailure.InvalidInput("Parameter count must be in [1, ${LevenbergMarquardtConfig.HARD_MAX_PARAMETERS}], got $n"),
      )
    }
    if (!config.xTol.isFinite() || config.xTol <= 0.0 ||
      !config.gTol.isFinite() || config.gTol <= 0.0 ||
      !config.fTol.isFinite() || config.fTol <= 0.0 ||
      config.maxIterations < 1 || config.maxFunctionEvaluations < 1 ||
      !config.initialLambda.isFinite() || config.initialLambda <= 0.0 ||
      !config.lambdaMin.isFinite() || config.lambdaMin <= 0.0 ||
      !config.lambdaMax.isFinite() || config.lambdaMax <= config.lambdaMin ||
      !config.rankRelTol.isFinite() || config.rankRelTol < 0.0
    ) {
      return NonlinearSolveResult.Err(NonlinearOptFailure.InvalidInput("Invalid LevenbergMarquardtConfig"))
    }
    validateBounds(n, initialParams, lowerBounds, upperBounds)?.let { return NonlinearSolveResult.Err(it) }
    val userScales = resolveScales(n, config.scaleVector)
      ?: return NonlinearSolveResult.Err(NonlinearOptFailure.InvalidInput("Invalid scaleVector"))

    var funcEvals = 0
    var jacEvals = 0
    var expectedM = -1
    var sqrtWeights: DoubleArray? = null

    fun evalRes(pt: DoubleArray): NonlinearSolveResult<Pair<DoubleArray, DoubleArray>> {
      if (funcEvals >= config.maxFunctionEvaluations) {
        return NonlinearSolveResult.Err(
          NonlinearOptFailure.MaxEvaluationsExceeded(0, funcEvals, Double.NaN, pt.copyOf(), "Evaluation budget exceeded"),
        )
      }
      funcEvals++
      val r = residual(pt.copyOf())
      if (expectedM < 0) {
        expectedM = r.size
        if (expectedM < 1) {
          return NonlinearSolveResult.Err(NonlinearOptFailure.InvalidInput("Residual vector must be non-empty"))
        }
        if (weights != null) {
          if (weights.size != expectedM) {
            return NonlinearSolveResult.Err(
              NonlinearOptFailure.DimensionMismatch("weights length (${weights.size}) must match residual length ($expectedM)"),
            )
          }
          val sw = DoubleArray(expectedM)
          for (i in 0 until expectedM) {
            if (!weights[i].isFinite() || weights[i] < 0.0) {
              return NonlinearSolveResult.Err(NonlinearOptFailure.InvalidInput("weights[$i] must be finite and >= 0"))
            }
            sw[i] = sqrt(weights[i])
          }
          sqrtWeights = sw
        }
      } else if (r.size != expectedM) {
        return NonlinearSolveResult.Err(
          NonlinearOptFailure.DimensionMismatch("Residual length changed from $expectedM to ${r.size}"),
        )
      }
      for (i in 0 until expectedM) {
        if (!r[i].isFinite()) {
          return NonlinearSolveResult.Err(NonlinearOptFailure.NonFiniteOutput("residual[$i] non-finite: ${r[i]}"))
        }
      }
      val rw = DoubleArray(expectedM) { i ->
        val sw = sqrtWeights?.get(i) ?: 1.0
        sw * r[i]
      }
      return NonlinearSolveResult.Ok(r to rw)
    }

    var p = initialParams.copyOf()
    var (r, rw) = when (val ev = evalRes(p)) {
      is NonlinearSolveResult.Ok -> ev.value
      is NonlinearSolveResult.Err -> return ev
    }
    val m = expectedM
    var chi2 = norm2Sq(rw)
    var cost = 0.5 * chi2
    var lambda = config.initialLambda.coerceIn(config.lambdaMin, config.lambdaMax)
    var nu = 2.0
    var lastScaledStep = 0.0

    fun buildSolution(
      reason: NonlinearTerminationReason,
      iter: Int,
      jMatW: DenseMatrix,
      gradInf: Double,
    ): LevenbergMarquardtSolution {
      val active = findActiveBounds(p, lowerBounds, upperBounds)
      val activeSet = active.toHashSet()
      val freeIdx = (0 until n).filter { it !in activeSet }.toIntArray()
      val dof = m - freeIdx.size
      val redChi2 = if (dof > 0) chi2 / dof.toDouble() else null
      val shouldScale = config.scaleCovarianceByReducedChiSquared ?: (weights == null)
      val covInfo = computeCovarianceFromQr(jMatW, n, m, freeIdx, config.rankRelTol, shouldScale, redChi2)
      return LevenbergMarquardtSolution(
        pData = p.copyOf(),
        residualData = r.copyOf(),
        weightedResidualData = rw.copyOf(),
        chiSquared = MathTolerances.canonicalizeZero(chi2),
        cost = MathTolerances.canonicalizeZero(cost),
        degreesOfFreedom = dof,
        reducedChiSquared = redChi2,
        gradientInfNorm = MathTolerances.canonicalizeZero(gradInf),
        lastScaledStepNorm = lastScaledStep,
        finalLambda = lambda,
        iterations = iter,
        functionEvaluations = funcEvals,
        jacobianEvaluations = jacEvals,
        terminationReason = reason,
        activeBoundIndices = active,
        covarianceValid = covInfo.valid,
        covarianceNote = covInfo.note,
        covarianceMat = covInfo.matrix,
        stdErrData = covInfo.stdErrs,
      )
    }

    var jW = when (val jr = evaluateWeightedJacobian(p, r, m, n, sqrtWeights, analyticJacobian, config.jacobianMode, lowerBounds, upperBounds, config.maxFunctionEvaluations, funcEvals) { pt ->
      residual(pt)
    }) {
      is OptJacobianBuildResult.Ok -> {
        jacEvals++
        funcEvals = jr.newEvalCount
        jr.matrix
      }
      is OptJacobianBuildResult.BudgetExceeded -> {
        return NonlinearSolveResult.Err(
          NonlinearOptFailure.MaxEvaluationsExceeded(0, jr.evalCount, cost, p.copyOf(), "Evaluation budget exhausted during Jacobian"),
        )
      }
      is OptJacobianBuildResult.Err -> return NonlinearSolveResult.Err(jr.failure)
    }

    var grad = jW.multiplyTransposeVector(rw).let {
      when (it) {
        is LinearAlgebraResult.Ok -> it.value
        is LinearAlgebraResult.Err -> return NonlinearSolveResult.Err(NonlinearOptFailure.NonFiniteOutput("Gradient overflow"))
      }
    }
    var gradInf = projectedGradientInfNorm(p, grad, lowerBounds, upperBounds)
    if (gradInf <= config.gTol) {
      return NonlinearSolveResult.Ok(buildSolution(NonlinearTerminationReason.CONVERGED_GRADIENT, 0, jW, gradInf))
    }

    for (iter in 1..config.maxIterations) {
      // Adaptive column scaling D_j = max(||J[:, j]||_2, userScales[j])
      val diagScale = DoubleArray(n) { j ->
        var colSq = 0.0
        for (i in 0 until m) {
          val v = jW.getUnchecked(i, j)
          colSq += v * v
        }
        max(sqrt(colSq), userScales[j])
      }

      var accepted = false
      while (lambda <= config.lambdaMax) {
        val sqrtLam = sqrt(lambda)
        val augRows = m + n
        val augData = DoubleArray(augRows * n)
        val augRhs = DoubleArray(augRows)
        for (i in 0 until m) {
          val off = i * n
          for (j in 0 until n) augData[off + j] = jW.getUnchecked(i, j)
          augRhs[i] = -rw[i]
        }
        for (j in 0 until n) {
          augData[(m + j) * n + j] = sqrtLam * diagScale[j]
        }
        val augMat = DenseMatrix.fromOwnedRowMajor(augRows, n, augData)
        val qr = when (val qrRes = QrDecomposition.factorize(augMat, rankTol = config.rankRelTol)) {
          is LinearAlgebraResult.Ok -> qrRes.value
          is LinearAlgebraResult.Err -> {
            return NonlinearSolveResult.Err(
              NonlinearOptFailure.SingularJacobian(iter, "Augmented QR failed: ${qrRes.failure}"),
            )
          }
        }
        val rawStep = when (val lsRes = qr.solveLeastSquares(augRhs)) {
          is LinearAlgebraResult.Ok -> lsRes.value
          is LinearAlgebraResult.Err -> {
            return NonlinearSolveResult.Err(
              NonlinearOptFailure.SingularJacobian(iter, "Augmented LS solve failed: ${lsRes.failure}"),
            )
          }
        }
        val pCand = DoubleArray(n) { j -> clampParam(p[j] + rawStep[j], lowerBounds?.get(j), upperBounds?.get(j)) }
        val actualStep = DoubleArray(n) { j -> pCand[j] - p[j] }
        val stepScaled = scaledStepInfNorm(p, pCand, userScales)
        if (stepScaled <= config.xTol) {
          lastScaledStep = stepScaled
          return NonlinearSolveResult.Ok(buildSolution(NonlinearTerminationReason.CONVERGED_STEP, iter, jW, gradInf))
        }

        val js = when (val rJs = jW.multiplyVector(actualStep)) {
          is LinearAlgebraResult.Ok -> rJs.value
          is LinearAlgebraResult.Err -> return NonlinearSolveResult.Err(NonlinearOptFailure.NonFiniteOutput("J*s overflow"))
        }
        var gDotS = 0.0
        for (j in 0 until n) gDotS += grad[j] * actualStep[j]
        val predRed = -gDotS - 0.5 * norm2Sq(js)

        val candEval = evalRes(pCand)
        if (candEval is NonlinearSolveResult.Err) {
          val fail = candEval.failure
          if (fail is NonlinearOptFailure.MaxEvaluationsExceeded) {
            return NonlinearSolveResult.Err(
              NonlinearOptFailure.MaxEvaluationsExceeded(iter, funcEvals, cost, p.copyOf(), fail.detail),
            )
          }
          if (fail is NonlinearOptFailure.NonFiniteOutput) {
            lambda *= nu
            nu *= 2.0
            continue
          }
          return candEval
        }
        val (rCand, rwCand) = (candEval as NonlinearSolveResult.Ok).value
        val chi2Cand = norm2Sq(rwCand)
        val costCand = 0.5 * chi2Cand
        val actRed = cost - costCand

        if (predRed > 0.0 && actRed > 0.0) {
          val rho = actRed / predRed
          val relCostRed = actRed / max(cost, 1e-30)
          p = pCand
          r = rCand
          rw = rwCand
          chi2 = chi2Cand
          cost = costCand
          lastScaledStep = stepScaled
          accepted = true

          val factor = max(1.0 / 3.0, 1.0 - (2.0 * rho - 1.0).let { it * it * it })
          lambda = (lambda * factor).coerceAtLeast(config.lambdaMin)
          nu = 2.0

          // Update Jacobian & gradient
          jW = when (val jr = evaluateWeightedJacobian(p, r, m, n, sqrtWeights, analyticJacobian, config.jacobianMode, lowerBounds, upperBounds, config.maxFunctionEvaluations, funcEvals) { pt ->
            residual(pt)
          }) {
            is OptJacobianBuildResult.Ok -> {
              jacEvals++
              funcEvals = jr.newEvalCount
              jr.matrix
            }
            is OptJacobianBuildResult.BudgetExceeded -> {
              return NonlinearSolveResult.Err(
                NonlinearOptFailure.MaxEvaluationsExceeded(iter, jr.evalCount, cost, p.copyOf(), "Evaluation budget exhausted during Jacobian"),
              )
            }
            is OptJacobianBuildResult.Err -> return NonlinearSolveResult.Err(jr.failure)
          }
          grad = when (val gr = jW.multiplyTransposeVector(rw)) {
            is LinearAlgebraResult.Ok -> gr.value
            is LinearAlgebraResult.Err -> return NonlinearSolveResult.Err(NonlinearOptFailure.NonFiniteOutput("Gradient overflow"))
          }
          gradInf = projectedGradientInfNorm(p, grad, lowerBounds, upperBounds)

          if (gradInf <= config.gTol) {
            return NonlinearSolveResult.Ok(buildSolution(NonlinearTerminationReason.CONVERGED_GRADIENT, iter, jW, gradInf))
          }
          if (relCostRed <= config.fTol && stepScaled <= sqrt(config.xTol)) {
            return NonlinearSolveResult.Ok(buildSolution(NonlinearTerminationReason.CONVERGED_COST_CHANGE, iter, jW, gradInf))
          }
          if (chi2 <= config.fTol * config.fTol) {
            return NonlinearSolveResult.Ok(buildSolution(NonlinearTerminationReason.CONVERGED_RESIDUAL, iter, jW, gradInf))
          }
          break
        } else {
          lambda *= nu
          nu *= 2.0
        }
      }

      if (!accepted) {
        return NonlinearSolveResult.Err(
          NonlinearOptFailure.DampingExhausted(
            iter,
            lambda,
            cost,
            p.copyOf(),
            "Levenberg–Marquardt damping reached lambdaMax=${config.lambdaMax} without reducing cost",
          ),
        )
      }
    }

    return NonlinearSolveResult.Err(
      NonlinearOptFailure.MaxIterationsExceeded(
        config.maxIterations,
        funcEvals,
        cost,
        p.copyOf(),
        "Levenberg–Marquardt did not converge within ${config.maxIterations} iterations (cost=$cost, gradInf=$gradInf)",
      ),
    )
  }

  private data class CovarianceInfo(
    val valid: Boolean,
    val note: String,
    val matrix: DenseMatrix?,
    val stdErrs: DoubleArray?,
  )

  private fun computeCovarianceFromQr(
    jMatW: DenseMatrix,
    n: Int,
    m: Int,
    freeIdx: IntArray,
    rankRelTol: Double,
    scaleByReducedChi2: Boolean,
    reducedChi2: Double?,
  ): CovarianceInfo {
    val pFree = freeIdx.size
    if (pFree == 0) {
      return CovarianceInfo(false, "All parameters active at bounds", null, null)
    }
    if (m < pFree) {
      return CovarianceInfo(false, "Underdetermined fit: m ($m) < free parameters ($pFree)", null, null)
    }
    val subData = DoubleArray(m * pFree)
    for (i in 0 until m) {
      val off = i * pFree
      for (c in 0 until pFree) subData[off + c] = jMatW.getUnchecked(i, freeIdx[c])
    }
    val jFree = DenseMatrix.fromOwnedRowMajor(m, pFree, subData)
    val qr = when (val r = QrDecomposition.factorize(jFree, rankTol = rankRelTol)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return CovarianceInfo(false, "QR failed on free Jacobian: ${r.failure}", null, null)
    }
    if (qr.numericalRank < pFree) {
      return CovarianceInfo(
        false,
        "Rank-deficient Jacobian (rank=${qr.numericalRank} < free=$pFree)",
        null,
        null,
      )
    }
    val rMat = qr.copyThinR()
    val perm = qr.copyColumnPermutation()
    val scale = if (scaleByReducedChi2) {
      if (reducedChi2 == null) {
        return CovarianceInfo(false, "Zero degrees of freedom: cannot estimate variance scale σ²", null, null)
      }
      reducedChi2
    } else {
      1.0
    }
    // Invert permuted R (pFree x pFree upper triangular) without squaring J:
    // Solve R * col_j = e_j, then (J_free^T J_free)^-1 = P (R^-1 R^-T) P^T
    val rInvCols = Array(pFree) { j ->
      val ej = DoubleArray(pFree)
      ej[j] = 1.0
      when (val sr = TriangularSolvers.backSubstituteUpper(rMat, ej)) {
        is LinearAlgebraResult.Ok -> sr.value
        is LinearAlgebraResult.Err -> return CovarianceInfo(false, "R inversion failed: ${sr.failure}", null, null)
      }
    }
    val covFull = DoubleArray(n * n)
    for (a in 0 until pFree) {
      val origA = freeIdx[perm[a]]
      for (b in a until pFree) {
        val origB = freeIdx[perm[b]]
        var sum = 0.0
        for (k in max(a, b) until pFree) {
          sum += rInvCols[k][a] * rInvCols[k][b]
        }
        val v = MathTolerances.canonicalizeZero(scale * sum)
        covFull[origA * n + origB] = v
        covFull[origB * n + origA] = v
      }
    }
    val covMat = DenseMatrix.fromOwnedRowMajor(n, n, covFull)
    val stdErrs = DoubleArray(n) { j ->
      if (j in freeIdx) sqrt(max(covFull[j * n + j], 0.0)) else 0.0
    }
    val note = if (pFree < n) "Covariance computed on $pFree free parameters; active-bound entries set to 0"
    else "Full-rank covariance from QR factor R"
    return CovarianceInfo(true, note, covMat, stdErrs)
  }
}

// =============================================================================
// 3. Nelder–Mead Derivative-Free Optimizer
// =============================================================================

/** Configuration for [NelderMeadOptimizer.minimize]. */
data class NelderMeadConfig(
  val xTol: Double = 1e-8,
  val fTol: Double = 1e-10,
  val maxIterations: Int = 1_000,
  val maxFunctionEvaluations: Int = 5_000,
  val alpha: Double = 1.0,
  val gamma: Double = 2.0,
  val rho: Double = 0.5,
  val sigma: Double = 0.5,
  val initialSteps: DoubleArray? = null,
) {
  companion object {
    const val HARD_MAX_DIMENSION: Int = 64
  }
}

/** Solution and simplex diagnostics from [NelderMeadOptimizer.minimize]. */
class NelderMeadSolution internal constructor(
  private val xData: DoubleArray,
  val value: Double,
  val simplexCoordinateDiameter: Double,
  val simplexValueSpread: Double,
  val iterations: Int,
  val functionEvaluations: Int,
  val terminationReason: NonlinearTerminationReason,
) {
  fun copyX(): DoubleArray = xData.copyOf()
}

/**
 * Reusable derivative-free **Nelder–Mead** simplex minimizer for bounded or unconstrained
 * finite-dimensional problems (`1 <= n <= 64`).
 *
 * Convergence requires BOTH scaled simplex coordinate diameter `<= xTol` AND scaled objective
 * spread `<= fTol`. Exhaustion of iteration or evaluation budgets returns an explicit error
 * carrying the best point visited rather than claiming false convergence.
 */
object NelderMeadOptimizer {
  fun minimize(
    initialPoint: DoubleArray,
    objective: (DoubleArray) -> Double,
    lowerBounds: DoubleArray? = null,
    upperBounds: DoubleArray? = null,
    config: NelderMeadConfig = NelderMeadConfig(),
  ): NonlinearSolveResult<NelderMeadSolution> {
    val n = initialPoint.size
    if (n < 1 || n > NelderMeadConfig.HARD_MAX_DIMENSION) {
      return NonlinearSolveResult.Err(
        NonlinearOptFailure.InvalidInput("Dimension must be in [1, ${NelderMeadConfig.HARD_MAX_DIMENSION}], got $n"),
      )
    }
    if (!config.xTol.isFinite() || config.xTol <= 0.0 ||
      !config.fTol.isFinite() || config.fTol <= 0.0 ||
      config.maxIterations < 1 || config.maxFunctionEvaluations < n + 1 ||
      config.alpha <= 0.0 || config.gamma <= 1.0 ||
      config.rho <= 0.0 || config.rho >= 1.0 ||
      config.sigma <= 0.0 || config.sigma >= 1.0
    ) {
      return NonlinearSolveResult.Err(NonlinearOptFailure.InvalidInput("Invalid NelderMeadConfig"))
    }
    validateBounds(n, initialPoint, lowerBounds, upperBounds)?.let { return NonlinearSolveResult.Err(it) }
    if (config.initialSteps != null) {
      if (config.initialSteps.size != n || config.initialSteps.any { !it.isFinite() || it <= 0.0 }) {
        return NonlinearSolveResult.Err(NonlinearOptFailure.InvalidInput("initialSteps must have length $n with finite values > 0"))
      }
    }

    var evals = 0
    fun evalObj(pt: DoubleArray): NonlinearSolveResult<Double> {
      if (evals >= config.maxFunctionEvaluations) {
        return NonlinearSolveResult.Err(
          NonlinearOptFailure.MaxEvaluationsExceeded(0, evals, Double.NaN, pt.copyOf(), "Evaluation budget exceeded"),
        )
      }
      evals++
      val v = objective(pt.copyOf())
      return if (v.isFinite()) NonlinearSolveResult.Ok(MathTolerances.canonicalizeZero(v))
      else NonlinearSolveResult.Err(NonlinearOptFailure.NonFiniteOutput("objective returned non-finite value: $v"))
    }

    // Build deterministic (n + 1) simplex vertices
    val vertices = Array(n + 1) { initialPoint.copyOf() }
    for (j in 0 until n) {
      val base = initialPoint[j]
      val rawStep = config.initialSteps?.get(j) ?: (0.05 * max(1.0, abs(base)))
      val ub = upperBounds?.get(j)
      val lb = lowerBounds?.get(j)
      var cand = base + rawStep
      if (ub != null && cand > ub) {
        cand = base - rawStep
        if (lb != null && cand < lb) {
          cand = if (ub - base >= base - lb) ub else lb
        }
      } else if (lb != null && cand < lb) {
        cand = lb
      }
      vertices[j + 1][j] = cand
    }

    val fVals = DoubleArray(n + 1)
    for (i in 0..n) {
      fVals[i] = when (val r = evalObj(vertices[i])) {
        is NonlinearSolveResult.Ok -> r.value
        is NonlinearSolveResult.Err -> return r
      }
    }

    val order = Array(n + 1) { it }
    val centroid = DoubleArray(n)
    val trial = DoubleArray(n)

    for (iter in 1..config.maxIterations) {
      order.sortWith { i1, i2 -> fVals[i1].compareTo(fVals[i2]) }
      val bestIdx = order[0]
      val worstIdx = order[n]
      val secondWorstIdx = order[n - 1]
      val fBest = fVals[bestIdx]
      val fWorst = fVals[worstIdx]
      val fSecondWorst = fVals[secondWorstIdx]

      val coordDiam = computeSimplexCoordDiameter(vertices, order, n)
      val valSpread = abs(fWorst - fBest) / max(1.0, abs(fBest))
      if (coordDiam <= config.xTol && valSpread <= config.fTol) {
        return NonlinearSolveResult.Ok(
          NelderMeadSolution(
            vertices[bestIdx].copyOf(),
            fBest,
            coordDiam,
            valSpread,
            iter - 1,
            evals,
            NonlinearTerminationReason.CONVERGED_SIMPLEX,
          ),
        )
      }

      // Centroid of best n vertices (excluding worst)
      centroid.fill(0.0)
      for (k in 0 until n) {
        val v = vertices[order[k]]
        for (j in 0 until n) centroid[j] += v[j]
      }
      val invN = 1.0 / n.toDouble()
      for (j in 0 until n) centroid[j] *= invN

      // Helper returning null on budget exceeded
      fun clampedTrial(coeff: Double, out: DoubleArray) {
        val w = vertices[worstIdx]
        for (j in 0 until n) {
          out[j] = clampParam(centroid[j] + coeff * (centroid[j] - w[j]), lowerBounds?.get(j), upperBounds?.get(j))
        }
      }

      // Reflection
      clampedTrial(config.alpha, trial)
      val fR = when (val r = evalObj(trial)) {
        is NonlinearSolveResult.Ok -> r.value
        is NonlinearSolveResult.Err -> {
          val fail = r.failure
          return if (fail is NonlinearOptFailure.MaxEvaluationsExceeded) {
            NonlinearSolveResult.Err(
              NonlinearOptFailure.MaxEvaluationsExceeded(iter, evals, fBest, vertices[bestIdx].copyOf(), fail.detail),
            )
          } else r
        }
      }

      if (fR < fBest) {
        // Expansion
        val xRefl = trial.copyOf()
        clampedTrial(config.alpha * config.gamma, trial)
        val fE = when (val r = evalObj(trial)) {
          is NonlinearSolveResult.Ok -> r.value
          is NonlinearSolveResult.Err -> {
            val fail = r.failure
            return if (fail is NonlinearOptFailure.MaxEvaluationsExceeded) {
              NonlinearSolveResult.Err(
                NonlinearOptFailure.MaxEvaluationsExceeded(iter, evals, fBest, vertices[bestIdx].copyOf(), fail.detail),
              )
            } else r
          }
        }
        if (fE < fR) {
          trial.copyInto(vertices[worstIdx])
          fVals[worstIdx] = fE
        } else {
          xRefl.copyInto(vertices[worstIdx])
          fVals[worstIdx] = fR
        }
      } else if (fR < fSecondWorst) {
        trial.copyInto(vertices[worstIdx])
        fVals[worstIdx] = fR
      } else {
        // Contraction
        var doShrink = false
        if (fR < fWorst) {
          // Outside contraction
          clampedTrial(config.alpha * config.rho, trial)
          val fC = when (val r = evalObj(trial)) {
            is NonlinearSolveResult.Ok -> r.value
            is NonlinearSolveResult.Err -> {
              val fail = r.failure
              return if (fail is NonlinearOptFailure.MaxEvaluationsExceeded) {
                NonlinearSolveResult.Err(
                  NonlinearOptFailure.MaxEvaluationsExceeded(iter, evals, fBest, vertices[bestIdx].copyOf(), fail.detail),
                )
              } else r
            }
          }
          if (fC <= fR) {
            trial.copyInto(vertices[worstIdx])
            fVals[worstIdx] = fC
          } else {
            doShrink = true
          }
        } else {
          // Inside contraction
          clampedTrial(-config.rho, trial)
          val fC = when (val r = evalObj(trial)) {
            is NonlinearSolveResult.Ok -> r.value
            is NonlinearSolveResult.Err -> {
              val fail = r.failure
              return if (fail is NonlinearOptFailure.MaxEvaluationsExceeded) {
                NonlinearSolveResult.Err(
                  NonlinearOptFailure.MaxEvaluationsExceeded(iter, evals, fBest, vertices[bestIdx].copyOf(), fail.detail),
                )
              } else r
            }
          }
          if (fC < fWorst) {
            trial.copyInto(vertices[worstIdx])
            fVals[worstIdx] = fC
          } else {
            doShrink = true
          }
        }

        if (doShrink) {
          val vBest = vertices[bestIdx]
          for (k in 1..n) {
            val idx = order[k]
            val vk = vertices[idx]
            for (j in 0 until n) {
              vk[j] = clampParam(vBest[j] + config.sigma * (vk[j] - vBest[j]), lowerBounds?.get(j), upperBounds?.get(j))
            }
            fVals[idx] = when (val r = evalObj(vk)) {
              is NonlinearSolveResult.Ok -> r.value
              is NonlinearSolveResult.Err -> {
                val fail = r.failure
                return if (fail is NonlinearOptFailure.MaxEvaluationsExceeded) {
                  NonlinearSolveResult.Err(
                    NonlinearOptFailure.MaxEvaluationsExceeded(iter, evals, fBest, vBest.copyOf(), fail.detail),
                  )
                } else r
              }
            }
          }
        }
      }
    }

    order.sortWith { i1, i2 -> fVals[i1].compareTo(fVals[i2]) }
    val bestIdx = order[0]
    return NonlinearSolveResult.Err(
      NonlinearOptFailure.MaxIterationsExceeded(
        config.maxIterations,
        evals,
        fVals[bestIdx],
        vertices[bestIdx].copyOf(),
        "Nelder–Mead did not converge within ${config.maxIterations} iterations",
      ),
    )
  }

  private fun computeSimplexCoordDiameter(vertices: Array<DoubleArray>, order: Array<Int>, n: Int): Double {
    val best = vertices[order[0]]
    var maxDiam = 0.0
    for (k in 1..n) {
      val vk = vertices[order[k]]
      for (j in 0 until n) {
        val d = abs(vk[j] - best[j]) / max(1.0, abs(best[j]))
        if (d > maxDiam) maxDiam = d
      }
    }
    return maxDiam
  }
}

// =============================================================================
// Shared internal helpers
// =============================================================================

private sealed interface OptJacobianBuildResult {
  data class Ok(val matrix: DenseMatrix, val newEvalCount: Int) : OptJacobianBuildResult
  data class BudgetExceeded(val evalCount: Int) : OptJacobianBuildResult
  data class Err(val failure: NonlinearOptFailure) : OptJacobianBuildResult
}

private fun evaluateWeightedJacobian(
  p: DoubleArray,
  rAtP: DoubleArray,
  m: Int,
  n: Int,
  sqrtWeights: DoubleArray?,
  analyticJacobian: ((DoubleArray) -> DenseMatrix)?,
  mode: FiniteDiffJacobianMode,
  lowerBounds: DoubleArray?,
  upperBounds: DoubleArray?,
  maxEvals: Int,
  currentEvals: Int,
  evalFn: (DoubleArray) -> DoubleArray,
): OptJacobianBuildResult {
  val rawRes = if (analyticJacobian != null) {
    val j = analyticJacobian(p.copyOf())
    if (j.rows != m || j.cols != n) {
      return OptJacobianBuildResult.Err(
        NonlinearOptFailure.DimensionMismatch("analyticJacobian must be ${m}x$n, got ${j.rows}x${j.cols}"),
      )
    }
    OptJacobianBuildResult.Ok(j, currentEvals)
  } else {
    buildFiniteDiffJacobian(p, rAtP, m, n, mode, lowerBounds, upperBounds, maxEvals, currentEvals, evalFn)
  }
  if (rawRes !is OptJacobianBuildResult.Ok || sqrtWeights == null) return rawRes
  val jRaw = rawRes.matrix
  val wData = DoubleArray(m * n)
  for (i in 0 until m) {
    val sw = sqrtWeights[i]
    val off = i * n
    for (j in 0 until n) {
      val v = sw * jRaw.getUnchecked(i, j)
      if (!v.isFinite()) return OptJacobianBuildResult.Err(NonlinearOptFailure.NonFiniteOutput("Weighted Jacobian non-finite at ($i, $j)"))
      wData[off + j] = MathTolerances.canonicalizeZero(v)
    }
  }
  return OptJacobianBuildResult.Ok(DenseMatrix.fromOwnedRowMajor(m, n, wData), rawRes.newEvalCount)
}

private fun buildFiniteDiffJacobian(
  x: DoubleArray,
  fAtX: DoubleArray,
  m: Int,
  n: Int,
  mode: FiniteDiffJacobianMode,
  lowerBounds: DoubleArray?,
  upperBounds: DoubleArray?,
  maxEvals: Int,
  startEvals: Int,
  evalFn: (DoubleArray) -> DoubleArray,
): OptJacobianBuildResult {
  var evals = startEvals
  val jData = DoubleArray(m * n)
  val probe = x.copyOf()
  for (col in 0 until n) {
    val xj = x[col]
    val lb = lowerBounds?.get(col)
    val ub = upperBounds?.get(col)
    val hBase = when (mode) {
      FiniteDiffJacobianMode.FORWARD -> sqrt(MathTolerances.MACHINE_EPSILON_DOUBLE) * max(1.0, abs(xj))
      FiniteDiffJacobianMode.CENTRAL -> FiniteDifference.defaultFirstDerivativeStep(xj, DerivativeScheme.CENTRAL_2)
    }
    val canPlus = ub == null || xj + hBase <= ub
    val canMinus = lb == null || xj - hBase >= lb
    if (mode == FiniteDiffJacobianMode.CENTRAL && canPlus && canMinus) {
      if (evals + 2 > maxEvals) return OptJacobianBuildResult.BudgetExceeded(evals)
      probe[col] = xj + hBase
      val fp = evalFn(probe.copyOf())
      evals++
      probe[col] = xj - hBase
      val fm = evalFn(probe.copyOf())
      evals++
      probe[col] = xj
      if (fp.size != m || fm.size != m) {
        return OptJacobianBuildResult.Err(NonlinearOptFailure.DimensionMismatch("Jacobian FD probe returned unexpected length"))
      }
      val inv2h = 0.5 / hBase
      for (row in 0 until m) {
        val d = (fp[row] - fm[row]) * inv2h
        if (!d.isFinite()) {
          return OptJacobianBuildResult.Err(NonlinearOptFailure.NonFiniteOutput("FD Jacobian non-finite at ($row, $col)"))
        }
        jData[row * n + col] = MathTolerances.canonicalizeZero(d)
      }
    } else {
      val h = when {
        canPlus -> hBase
        canMinus -> -hBase
        else -> {
          val span = ub - lb
          if (span <= 0.0) {
            // Fixed parameter (lower == upper): zero Jacobian column
            continue
          }
          if (ub - xj >= xj - lb) 0.5 * (ub - xj) else -0.5 * (xj - lb)
        }
      }
      if (xj + h == xj) {
        return OptJacobianBuildResult.Err(NonlinearOptFailure.NonFiniteOutput("Unresolvable FD step for coordinate $col"))
      }
      if (evals + 1 > maxEvals) return OptJacobianBuildResult.BudgetExceeded(evals)
      probe[col] = xj + h
      val fp = evalFn(probe.copyOf())
      evals++
      probe[col] = xj
      if (fp.size != m) {
        return OptJacobianBuildResult.Err(NonlinearOptFailure.DimensionMismatch("Jacobian FD probe returned unexpected length"))
      }
      for (row in 0 until m) {
        val d = (fp[row] - fAtX[row]) / h
        if (!d.isFinite()) {
          return OptJacobianBuildResult.Err(NonlinearOptFailure.NonFiniteOutput("FD Jacobian non-finite at ($row, $col)"))
        }
        jData[row * n + col] = MathTolerances.canonicalizeZero(d)
      }
    }
  }
  return OptJacobianBuildResult.Ok(DenseMatrix.fromOwnedRowMajor(m, n, jData), evals)
}

private fun resolveScales(n: Int, user: DoubleArray?): DoubleArray? {
  if (user == null) return DoubleArray(n) { 1.0 }
  if (user.size != n) return null
  for (s in user) if (!s.isFinite() || s <= 0.0) return null
  return user.copyOf()
}

private fun validateBounds(
  n: Int,
  initial: DoubleArray,
  lower: DoubleArray?,
  upper: DoubleArray?,
): NonlinearOptFailure? {
  if (lower != null && lower.size != n) {
    return NonlinearOptFailure.DimensionMismatch("lowerBounds length (${lower.size}) must equal $n")
  }
  if (upper != null && upper.size != n) {
    return NonlinearOptFailure.DimensionMismatch("upperBounds length (${upper.size}) must equal $n")
  }
  for (j in 0 until n) {
    val xj = initial[j]
    if (!xj.isFinite()) return NonlinearOptFailure.NonFiniteInput("initial[$j] is not finite")
    val lb = lower?.get(j)
    val ub = upper?.get(j)
    if (lb != null && lb.isNaN()) return NonlinearOptFailure.NonFiniteInput("lowerBounds[$j] is NaN")
    if (ub != null && ub.isNaN()) return NonlinearOptFailure.NonFiniteInput("upperBounds[$j] is NaN")
    if (lb != null && ub != null && lb > ub) {
      return NonlinearOptFailure.InvalidInput("lowerBounds[$j] ($lb) > upperBounds[$j] ($ub)")
    }
    if (lb != null && xj < lb) {
      return NonlinearOptFailure.InvalidInput("initial[$j] ($xj) < lowerBounds[$j] ($lb)")
    }
    if (ub != null && xj > ub) {
      return NonlinearOptFailure.InvalidInput("initial[$j] ($xj) > upperBounds[$j] ($ub)")
    }
  }
  return null
}

private fun clampParam(value: Double, lower: Double?, upper: Double?): Double {
  var v = value
  if (lower != null && v < lower) v = lower
  if (upper != null && v > upper) v = upper
  return v
}

private fun findActiveBounds(p: DoubleArray, lower: DoubleArray?, upper: DoubleArray?): IntArray {
  val list = mutableListOf<Int>()
  for (j in p.indices) {
    val lb = lower?.get(j)
    val ub = upper?.get(j)
    val atLower = lb != null && abs(p[j] - lb) <= 1e-12 * max(1.0, abs(lb))
    val atUpper = ub != null && abs(p[j] - ub) <= 1e-12 * max(1.0, abs(ub))
    if (atLower || atUpper) list.add(j)
  }
  return list.toIntArray()
}

private fun projectedGradientInfNorm(
  p: DoubleArray,
  grad: DoubleArray,
  lower: DoubleArray?,
  upper: DoubleArray?,
): Double {
  var maxAbs = 0.0
  for (j in p.indices) {
    val g = grad[j]
    val lb = lower?.get(j)
    val ub = upper?.get(j)
    val atLower = lb != null && p[j] <= lb + 1e-12 * max(1.0, abs(lb))
    val atUpper = ub != null && p[j] >= ub - 1e-12 * max(1.0, abs(ub))
    val pg = when {
      atLower && atUpper -> 0.0
      atLower && g > 0.0 -> 0.0
      atUpper && g < 0.0 -> 0.0
      else -> abs(g)
    }
    if (pg > maxAbs) maxAbs = pg
  }
  return maxAbs
}

private fun scaledStepInfNorm(x: DoubleArray, xNext: DoubleArray, scales: DoubleArray): Double {
  var maxNorm = 0.0
  for (j in x.indices) {
    val denom = max(scales[j], max(abs(x[j]), abs(xNext[j])))
    val s = abs(xNext[j] - x[j]) / denom
    if (s > maxNorm) maxNorm = s
  }
  return maxNorm
}

private fun norm2Sq(v: DoubleArray): Double {
  var s = 0.0
  for (x in v) s += x * x
  return s
}

private fun norm2(v: DoubleArray): Double = sqrt(norm2Sq(v))
