package com.example.physics.math

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Result of a two-level observed convergence order computation `p = ln(eCoarse / eFine) / ln(hCoarse / hFine)`. */
data class PairwiseOrderResult(
  val hCoarse: Double,
  val hFine: Double,
  val errorCoarse: Double,
  val errorFine: Double,
  val refinementRatio: Double,
  val observedOrder: Double,
)

/** Result of ordinary least-squares fitting `y = slope * x + intercept` in log-log space. */
data class LogLogFitResult(
  val slope: Double,
  val intercept: Double,
  val rSquared: Double,
  val pointCount: Int,
)

/** Explicit status reminding callers that two-grid extrapolation cannot independently verify asymptotic order. */
enum class TwoGridStatus {
  UNVERIFIED_TWO_GRID,
}

/** Result of two-grid Richardson extrapolation and Grid Convergence Index (GCI). */
data class TwoGridResult(
  val hCoarse: Double,
  val hFine: Double,
  val fCoarse: Double,
  val fFine: Double,
  val refinementRatio: Double,
  val assumedOrder: Double,
  val safetyFactor: Double,
  val extrapolatedValue: Double,
  val gciFine: RatioValue,
  val status: TwoGridStatus,
  val note: String,
)

/**
 * Status of a three-grid Richardson/GCI analysis.
 *
 * Neither [SOLVED_SCALE_CONSISTENT] nor [SOLVED_SCALE_INCONSISTENT] is proof of asymptotic
 * convergence on its own: the GCI ratio reduces algebraically to `|f3| / |f2|` once `p` solves
 * `Q(p) = e21 / e32`, so it measures relative-GCI scale consistency only.
 */
enum class ThreeGridStatus {
  SOLVED_SCALE_CONSISTENT,
  SOLVED_SCALE_INCONSISTENT,
  ORDER_BRACKET_FAILED,
}

/** Result of three-grid non-uniform Richardson extrapolation and GCI scale-consistency check. */
data class ThreeGridResult(
  val h1: Double,
  val h2: Double,
  val h3: Double,
  val f1: Double,
  val f2: Double,
  val f3: Double,
  val r21: Double,
  val r32: Double,
  val e21: Double,
  val e32: Double,
  val safetyFactor: Double,
  val observedOrder: Double?,
  val extrapolatedValue: Double?,
  val gci21: RatioValue,
  val gci32: RatioValue,
  val scaleConsistencyRatio: RatioValue,
  val status: ThreeGridStatus,
  val iterations: Int,
  val note: String,
)

/** One sample from a finite-difference step-size sweep. */
data class StepSweepPoint(
  val step: Double,
  val estimate: Double,
  val reference: Double,
  val absoluteError: Double,
  val relativeError: RatioValue,
)

/** Complete summary of a finite-difference step-size sweep. */
data class StepSweepResult(
  val points: List<StepSweepPoint>,
  val bestPoint: StepSweepPoint,
  val bestIndex: Int,
  val estimatedOrder: LogLogFitResult?,
)

/** Aggregate norm and extremum summary for a residual vector. */
data class ResidualSummary(
  val count: Int,
  val l1: Double,
  val l2: Double,
  val lInf: Double,
  val meanAbs: Double,
  val rms: Double,
  val maxAbsIndex: Int,
  val minAbs: Double,
  val maxAbs: Double,
)

/**
 * Pure-Kotlin convergence-order analysis, Richardson extrapolation, GCI diagnostics,
 * finite-difference step sweeps, and residual summaries.
 *
 * Key mathematical note for three-grid GCI:
 * - Given `h1 > h2 > h3 > 0`, `r21 = h1 / h2`, `r32 = h2 / h3`, `e21 = f2 - f1`, `e32 = f3 - f2`,
 *   we solve the strictly increasing equation `Q(p) = r32^p * (r21^p - 1) / (r32^p - 1) = e21 / e32`
 *   in log space with lower limiting value `Q(0+) = ln(r21) / ln(r32)`.
 * - The relative-GCI scale consistency ratio `GCI_21 / (r32^p * GCI_32)` simplifies algebraically
 *   to `|f3| / |f2|` at the exact root of `Q(p) = e21 / e32`. A fourth grid or externally known
 *   theoretical order is required for stronger asymptotic-order verification.
 */
object ConvergenceAnalysis {

  const val DEFAULT_TWO_GRID_SAFETY_FACTOR: Double = 3.0
  const val DEFAULT_THREE_GRID_SAFETY_FACTOR: Double = 1.25
  const val DEFAULT_ORDER_MIN: Double = 1e-6
  const val DEFAULT_ORDER_MAX: Double = 50.0
  const val DEFAULT_MAX_ITERATIONS: Int = 100
  const val DEFAULT_ORDER_TOL: Double = 1e-12
  const val DEFAULT_CONSISTENCY_TOL: Double = 0.1

  private const val TWO_GRID_NOTE =
    "Two-grid Richardson extrapolation uses an assumed order and cannot independently verify asymptotic convergence."

  private const val THREE_GRID_SCALE_NOTE =
    "Relative-GCI scale consistency ratio GCI_21 / (r32^p * GCI_32) simplifies algebraically to |f3| / |f2| at the exact root of Q(p) = e21 / e32. It is scale consistency only—not independent proof of asymptotic convergence. A fourth grid or known theoretical order is required for stronger verification."

  /**
   * Computes observed convergence order between two positive step sizes (`hCoarse > hFine > 0`)
   * with positive errors (`errorCoarse > 0`, `errorFine > 0`).
   */
  fun pairwiseOrder(
    hCoarse: Double,
    hFine: Double,
    errorCoarse: Double,
    errorFine: Double,
  ): AnalysisResult<PairwiseOrderResult> {
    if (!hCoarse.isFinite() || !hFine.isFinite() || !errorCoarse.isFinite() || !errorFine.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("All pairwiseOrder arguments must be finite"))
    }
    if (hCoarse <= 0.0 || hFine <= 0.0 || hCoarse <= hFine) {
      return AnalysisResult.Err(
        AnalysisFailure.InvalidRefinement("Require hCoarse > hFine > 0, got hCoarse=$hCoarse, hFine=$hFine"),
      )
    }
    if (errorCoarse <= 0.0 || errorFine <= 0.0) {
      return AnalysisResult.Err(
        AnalysisFailure.DomainError("Errors must be > 0 for log-ratio order, got errorCoarse=$errorCoarse, errorFine=$errorFine"),
      )
    }
    val ratio = hCoarse / hFine
    val lnR = ln(hCoarse) - ln(hFine)
    val lnErrRatio = ln(errorCoarse) - ln(errorFine)
    if (!ratio.isFinite() || !lnR.isFinite() || lnR <= 0.0 || !lnErrRatio.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Log refinement ratio unusable"))
    }
    val order = lnErrRatio / lnR
    if (!order.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Observed order overflowed"))
    }
    return AnalysisResult.Ok(
      PairwiseOrderResult(
        hCoarse = hCoarse,
        hFine = hFine,
        errorCoarse = errorCoarse,
        errorFine = errorFine,
        refinementRatio = ratio,
        observedOrder = MathTolerances.canonicalizeZero(order),
      ),
    )
  }

  /**
   * Fits `ln(errors[i]) = slope * ln(steps[i]) + intercept` via ordinary least squares
   * and computes coefficient of determination `R²`.
   */
  fun fitLogLogOrder(steps: DoubleArray, errors: DoubleArray): AnalysisResult<LogLogFitResult> {
    if (steps.size != errors.size) {
      return AnalysisResult.Err(
        AnalysisFailure.DimensionMismatch("steps (${steps.size}) and errors (${errors.size}) must have equal length"),
      )
    }
    if (steps.size < 2) {
      return AnalysisResult.Err(
        AnalysisFailure.InsufficientData("At least 2 points are required for log-log OLS fit, got ${steps.size}"),
      )
    }
    val n = steps.size
    val xs = DoubleArray(n)
    val ys = DoubleArray(n)
    for (i in 0 until n) {
      val h = steps[i]
      val e = errors[i]
      if (!h.isFinite() || !e.isFinite()) {
        return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("Non-finite input at index $i: h=$h, e=$e"))
      }
      if (h <= 0.0 || e <= 0.0) {
        return AnalysisResult.Err(
          AnalysisFailure.DomainError("steps and errors must be strictly positive for log-log fit (index $i: h=$h, e=$e)"),
        )
      }
      xs[i] = ln(h)
      ys[i] = ln(e)
    }

    val sumX = neumaierSum(xs)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Sum of ln(steps) overflowed"))
    val sumY = neumaierSum(ys)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Sum of ln(errors) overflowed"))
    val meanX = sumX / n.toDouble()
    val meanY = sumY / n.toDouble()

    val sxxTerms = DoubleArray(n)
    val sxyTerms = DoubleArray(n)
    val syyTerms = DoubleArray(n)
    for (i in 0 until n) {
      val dx = xs[i] - meanX
      val dy = ys[i] - meanY
      sxxTerms[i] = dx * dx
      sxyTerms[i] = dx * dy
      syyTerms[i] = dy * dy
    }
    val sxx = neumaierSum(sxxTerms)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Sxx overflowed in log-log fit"))
    val sxy = neumaierSum(sxyTerms)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Sxy overflowed in log-log fit"))
    val syy = neumaierSum(syyTerms)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Syy overflowed in log-log fit"))

    if (sxx == 0.0) {
      return AnalysisResult.Err(
        AnalysisFailure.InvalidInput("Degenerate log-log dataset: all step sizes are identical"),
      )
    }
    val slope = sxy / sxx
    val intercept = meanY - slope * meanX
    if (!slope.isFinite() || !intercept.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Log-log OLS parameters non-finite"))
    }

    val sseTerms = DoubleArray(n) { i ->
      val resid = ys[i] - (slope * xs[i] + intercept)
      resid * resid
    }
    val sse = neumaierSum(sseTerms)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Residual sum of squares overflowed"))
    val rSquared = if (syy == 0.0) {
      if (sse == 0.0) 1.0 else 0.0
    } else {
      (1.0 - sse / syy).coerceIn(0.0, 1.0)
    }

    return AnalysisResult.Ok(
      LogLogFitResult(
        slope = MathTolerances.canonicalizeZero(slope),
        intercept = MathTolerances.canonicalizeZero(intercept),
        rSquared = MathTolerances.canonicalizeZero(rSquared),
        pointCount = n,
      ),
    )
  }

  /**
   * Computes two-grid Richardson extrapolation and Grid Convergence Index (GCI) using an assumed
   * convergence order [assumedOrder] and default safety factor `3.0`.
   */
  fun twoGridRichardson(
    hCoarse: Double,
    hFine: Double,
    fCoarse: Double,
    fFine: Double,
    assumedOrder: Double,
    safetyFactor: Double = DEFAULT_TWO_GRID_SAFETY_FACTOR,
  ): AnalysisResult<TwoGridResult> {
    if (!hCoarse.isFinite() || !hFine.isFinite() || !fCoarse.isFinite() || !fFine.isFinite() ||
      !assumedOrder.isFinite() || !safetyFactor.isFinite()
    ) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("All twoGridRichardson inputs must be finite"))
    }
    if (hCoarse <= 0.0 || hFine <= 0.0 || hCoarse <= hFine) {
      return AnalysisResult.Err(
        AnalysisFailure.InvalidRefinement("Require hCoarse > hFine > 0, got hCoarse=$hCoarse, hFine=$hFine"),
      )
    }
    if (assumedOrder <= 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("assumedOrder must be > 0, got $assumedOrder"))
    }
    if (safetyFactor <= 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("safetyFactor must be > 0, got $safetyFactor"))
    }

    val r = hCoarse / hFine
    val lnR = ln(hCoarse) - ln(hFine)
    val diff = fFine - fCoarse
    if (!r.isFinite() || !lnR.isFinite() || lnR <= 0.0 || !diff.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Two-grid refinement calculation overflowed"))
    }

    val x = assumedOrder * lnR
    val denom = expm1Safe(x)
    val extrapolated = if (denom == null) {
      fFine
    } else {
      val corr = diff / denom
      if (!corr.isFinite()) {
        return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Richardson correction overflowed"))
      }
      fFine + corr
    }
    if (!extrapolated.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Extrapolated value overflowed"))
    }

    val gciFine = computeRelativeGci(safetyFactor, diff, fFine, x)
    return AnalysisResult.Ok(
      TwoGridResult(
        hCoarse = hCoarse,
        hFine = hFine,
        fCoarse = MathTolerances.canonicalizeZero(fCoarse),
        fFine = MathTolerances.canonicalizeZero(fFine),
        refinementRatio = r,
        assumedOrder = assumedOrder,
        safetyFactor = safetyFactor,
        extrapolatedValue = MathTolerances.canonicalizeZero(extrapolated),
        gciFine = gciFine,
        status = TwoGridStatus.UNVERIFIED_TWO_GRID,
        note = TWO_GRID_NOTE,
      ),
    )
  }

  /**
   * Performs three-grid Richardson extrapolation and GCI scale-consistency analysis for
   * `h1 > h2 > h3 > 0`, solving the strictly increasing non-uniform equation
   * `Q(p) = r32^p * (r21^p - 1) / (r32^p - 1) = e21 / e32` via bounded log-domain bisection.
   */
  fun threeGridRichardson(
    h1: Double,
    h2: Double,
    h3: Double,
    f1: Double,
    f2: Double,
    f3: Double,
    safetyFactor: Double = DEFAULT_THREE_GRID_SAFETY_FACTOR,
    pMin: Double = DEFAULT_ORDER_MIN,
    pMax: Double = DEFAULT_ORDER_MAX,
    maxIterations: Int = DEFAULT_MAX_ITERATIONS,
    orderTol: Double = DEFAULT_ORDER_TOL,
    consistencyTol: Double = DEFAULT_CONSISTENCY_TOL,
  ): AnalysisResult<ThreeGridResult> {
    if (!h1.isFinite() || !h2.isFinite() || !h3.isFinite() ||
      !f1.isFinite() || !f2.isFinite() || !f3.isFinite() ||
      !safetyFactor.isFinite() || !pMin.isFinite() || !pMax.isFinite() ||
      !orderTol.isFinite() || !consistencyTol.isFinite()
    ) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("All threeGridRichardson inputs must be finite"))
    }
    if (h3 <= 0.0 || h2 <= h3 || h1 <= h2) {
      return AnalysisResult.Err(
        AnalysisFailure.InvalidRefinement("Require h1 > h2 > h3 > 0, got h1=$h1, h2=$h2, h3=$h3"),
      )
    }
    if (safetyFactor <= 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("safetyFactor must be > 0, got $safetyFactor"))
    }
    if (pMin <= 0.0 || pMax <= pMin) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("Require 0 < pMin < pMax, got [$pMin, $pMax]"))
    }
    if (maxIterations < 1) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("maxIterations must be >= 1, got $maxIterations"))
    }
    if (orderTol <= 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("orderTol must be > 0, got $orderTol"))
    }
    if (consistencyTol < 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("consistencyTol must be >= 0, got $consistencyTol"))
    }

    val r21 = h1 / h2
    val r32 = h2 / h3
    val e21 = f2 - f1
    val e32 = f3 - f2
    if (!r21.isFinite() || !r32.isFinite() || r21 <= 1.0 || r32 <= 1.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidRefinement("Refinement ratios must be finite and > 1"))
    }
    if (!e21.isFinite() || !e32.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Grid differences e21 or e32 overflowed"))
    }

    fun bracketFailed(reason: String, iters: Int = 0): AnalysisResult<ThreeGridResult> {
      val undef = RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
      return AnalysisResult.Ok(
        ThreeGridResult(
          h1 = h1, h2 = h2, h3 = h3,
          f1 = MathTolerances.canonicalizeZero(f1),
          f2 = MathTolerances.canonicalizeZero(f2),
          f3 = MathTolerances.canonicalizeZero(f3),
          r21 = r21, r32 = r32,
          e21 = MathTolerances.canonicalizeZero(e21),
          e32 = MathTolerances.canonicalizeZero(e32),
          safetyFactor = safetyFactor,
          observedOrder = null,
          extrapolatedValue = null,
          gci21 = undef,
          gci32 = undef,
          scaleConsistencyRatio = undef,
          status = ThreeGridStatus.ORDER_BRACKET_FAILED,
          iterations = iters,
          note = reason,
        ),
      )
    }

    if (e21 == 0.0 || e32 == 0.0) {
      return bracketFailed("Grid difference is zero (e21=$e21, e32=$e32); observed order cannot be bracketed.")
    }
    val target = e21 / e32
    if (!target.isFinite() || target <= 0.0) {
      return bracketFailed("Non-monotone or oscillatory grid differences (e21/e32=$target); positive order root does not exist.")
    }

    val lnR21 = ln(h1) - ln(h2)
    val lnR32 = ln(h2) - ln(h3)
    val qZeroPlus = lnR21 / lnR32
    if (target <= qZeroPlus) {
      return bracketFailed(
        "Target ratio e21/e32=$target is <= lower limit Q(0+)=ln(r21)/ln(r32)=$qZeroPlus; no positive order root exists.",
      )
    }

    val lnTarget = ln(target)
    fun g(p: Double): Double {
      val lnQ = p * lnR32 + lnExpm1Safe(p * lnR21) - lnExpm1Safe(p * lnR32)
      return lnQ - lnTarget
    }

    val gLo = g(pMin)
    val gHi = g(pMax)
    if (!gLo.isFinite() || !gHi.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Log-domain order equation evaluated to non-finite"))
    }
    if (gLo > 0.0 || gHi < 0.0) {
      return bracketFailed(
        "Root of Q(p) = e21/e32 is not bracketed in [$pMin, $pMax] (g(pMin)=$gLo, g(pMax)=$gHi).",
      )
    }

    var lo = pMin
    var hi = pMax
    var pSolved: Double? = null
    var iterations = 0

    when {
      gLo == 0.0 -> pSolved = pMin
      gHi == 0.0 -> pSolved = pMax
      else -> {
        for (iter in 1..maxIterations) {
          iterations = iter
          val mid = 0.5 * (lo + hi)
          val gMid = g(mid)
          if (!gMid.isFinite()) {
            return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Log-domain order equation non-finite at p=$mid"))
          }
          if (abs(gMid) <= orderTol || 0.5 * (hi - lo) <= orderTol) {
            pSolved = mid
            break
          }
          if (gMid < 0.0) {
            lo = mid
          } else {
            hi = mid
          }
        }
      }
    }

    val p = pSolved ?: return AnalysisResult.Err(
      AnalysisFailure.SolverDidNotConverge(
        iterations = iterations,
        detail = "Bisection for three-grid order Q(p)=e21/e32 did not converge within $maxIterations iterations (bracket=[$lo, $hi]).",
      ),
    )

    val x32 = p * lnR32
    val x21 = p * lnR21
    val denom32 = expm1Safe(x32)
    val extrapolated = if (denom32 == null) {
      f3
    } else {
      val corr = e32 / denom32
      if (!corr.isFinite()) {
        return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Three-grid Richardson correction overflowed"))
      }
      f3 + corr
    }
    if (!extrapolated.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Three-grid extrapolated value overflowed"))
    }

    val gci32 = computeRelativeGci(safetyFactor, e32, f3, x32)
    val gci21 = computeRelativeGci(safetyFactor, e21, f2, x21)

    val scaleRatio: RatioValue = when {
      gci21 is RatioValue.Undefined -> gci21
      gci32 is RatioValue.Undefined -> gci32
      gci21 is RatioValue.Defined && gci32 is RatioValue.Defined -> {
        if (gci32.value == 0.0) {
          RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
        } else {
          // Compute GCI_21 / (r32^p * GCI_32) in log domain to avoid overflow of r32^p.
          val lnRatio = ln(gci21.value) - ln(gci32.value) - x32
          if (lnRatio > ErrorMetrics.LN_MAX_DOUBLE) {
            RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
          } else {
            val ratioVal = exp(lnRatio)
            if (ratioVal.isFinite()) {
              RatioValue.Defined(MathTolerances.canonicalizeZero(ratioVal))
            } else {
              RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
            }
          }
        }
      }
      else -> RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
    }

    val status = if (scaleRatio is RatioValue.Defined && abs(scaleRatio.value - 1.0) <= consistencyTol) {
      ThreeGridStatus.SOLVED_SCALE_CONSISTENT
    } else {
      ThreeGridStatus.SOLVED_SCALE_INCONSISTENT
    }

    val note = if (scaleRatio is RatioValue.Undefined) {
      "Relative GCI or scale-consistency ratio is undefined (${scaleRatio.reason})—cannot confirm scale consistency. $THREE_GRID_SCALE_NOTE"
    } else {
      THREE_GRID_SCALE_NOTE
    }

    return AnalysisResult.Ok(
      ThreeGridResult(
        h1 = h1, h2 = h2, h3 = h3,
        f1 = MathTolerances.canonicalizeZero(f1),
        f2 = MathTolerances.canonicalizeZero(f2),
        f3 = MathTolerances.canonicalizeZero(f3),
        r21 = r21, r32 = r32,
        e21 = MathTolerances.canonicalizeZero(e21),
        e32 = MathTolerances.canonicalizeZero(e32),
        safetyFactor = safetyFactor,
        observedOrder = p,
        extrapolatedValue = MathTolerances.canonicalizeZero(extrapolated),
        gci21 = gci21,
        gci32 = gci32,
        scaleConsistencyRatio = scaleRatio,
        status = status,
        iterations = iterations,
        note = note,
      ),
    )
  }

  /**
   * Sweeps [FiniteDifference.firstDerivative] across [steps] against a known [reference] derivative,
   * returning per-step errors, the minimum-error point, and an optional log-log order fit over
   * positive-error points.
   */
  fun finiteDifferenceStepSweep(
    f: (Double) -> Double,
    x: Double,
    reference: Double,
    steps: DoubleArray,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): AnalysisResult<StepSweepResult> {
    if (!x.isFinite() || !reference.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("x and reference must be finite"))
    }
    if (steps.isEmpty()) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("steps must not be empty"))
    }
    val points = ArrayList<StepSweepPoint>(steps.size)
    val fitSteps = ArrayList<Double>(steps.size)
    val fitErrors = ArrayList<Double>(steps.size)
    var bestIndex = -1
    var bestAbsErr = Double.POSITIVE_INFINITY

    for (i in steps.indices) {
      val h = steps[i]
      if (!h.isFinite() || h <= 0.0) {
        return AnalysisResult.Err(AnalysisFailure.InvalidInput("All steps must be finite and > 0 (index $i: $h)"))
      }
      val est = FiniteDifference.firstDerivative(f, x, h, scheme)
        ?: return AnalysisResult.Err(AnalysisFailure.DerivativeUnavailable("Finite difference failed for step=$h at x=$x"))
      val absErr = abs(est - reference)
      if (!absErr.isFinite()) {
        return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Step-sweep error overflowed at step=$h"))
      }
      val relErr = (ErrorMetrics.relativeError(est, reference) as AnalysisResult.Ok).value
      val point = StepSweepPoint(
        step = h,
        estimate = est,
        reference = MathTolerances.canonicalizeZero(reference),
        absoluteError = MathTolerances.canonicalizeZero(absErr),
        relativeError = relErr,
      )
      points.add(point)
      if (absErr < bestAbsErr) {
        bestAbsErr = absErr
        bestIndex = i
      }
      if (absErr > 0.0) {
        fitSteps.add(h)
        fitErrors.add(absErr)
      }
    }

    val fit = if (fitSteps.size >= 2) {
      when (val res = fitLogLogOrder(fitSteps.toDoubleArray(), fitErrors.toDoubleArray())) {
        is AnalysisResult.Ok -> res.value
        is AnalysisResult.Err -> null
      }
    } else {
      null
    }

    return AnalysisResult.Ok(
      StepSweepResult(
        points = points,
        bestPoint = points[bestIndex],
        bestIndex = bestIndex,
        estimatedOrder = fit,
      ),
    )
  }

  /** Summarizes a non-empty residual vector with compensated L1, scaled L2, L-inf, mean, RMS, and extrema. */
  fun summarizeResiduals(residuals: DoubleArray): AnalysisResult<ResidualSummary> {
    if (residuals.isEmpty()) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("residuals must not be empty"))
    }
    var minAbs = Double.POSITIVE_INFINITY
    var maxAbs = -1.0
    var maxIdx = 0
    for (i in residuals.indices) {
      val r = residuals[i]
      if (!r.isFinite()) {
        return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("Non-finite residual at index $i: $r"))
      }
      val ar = abs(r)
      minAbs = min(minAbs, ar)
      if (ar > maxAbs) {
        maxAbs = ar
        maxIdx = i
      }
    }
    val l1 = ErrorMetrics.l1NormOrNull(residuals)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Residual L1 norm overflowed"))
    val l2 = ErrorMetrics.l2NormOrNull(residuals)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Residual L2 norm overflowed"))
    val n = residuals.size.toDouble()
    val meanAbs = l1 / n
    val rms = l2 / sqrt(n)

    return AnalysisResult.Ok(
      ResidualSummary(
        count = residuals.size,
        l1 = l1,
        l2 = l2,
        lInf = MathTolerances.canonicalizeZero(max(0.0, maxAbs)),
        meanAbs = MathTolerances.canonicalizeZero(meanAbs),
        rms = MathTolerances.canonicalizeZero(rms),
        maxAbsIndex = maxIdx,
        minAbs = MathTolerances.canonicalizeZero(minAbs),
        maxAbs = MathTolerances.canonicalizeZero(maxAbs),
      ),
    )
  }

  /** Evaluates `ln(expm1(x))` stably for all `x > 0` (using the asymptotic identity `ln(expm1(x)) ≈ x` for `x > 35`). */
  private fun lnExpm1Safe(x: Double): Double = if (x > 35.0) x else ln(expm1(x))

  /** Evaluates `expm1(x)` or returns `null` when `x` exceeds `ln(Double.MAX_VALUE)` (meaning `corr / expm1(x)` underflows to `0`). */
  private fun expm1Safe(x: Double): Double? = if (x > ErrorMetrics.LN_MAX_DOUBLE) null else expm1(x)

  /**
   * Computes relative GCI `F_s * |e / f| / (exp(p * ln(r)) - 1)` in log space so large `p * ln(r)`
   * does not overflow prematurely.
   */
  private fun computeRelativeGci(
    safetyFactor: Double,
    errorDiff: Double,
    solutionValue: Double,
    pTimesLnR: Double,
  ): RatioValue {
    if (solutionValue == 0.0) return RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
    val absDiff = abs(errorDiff)
    if (absDiff == 0.0) return RatioValue.Defined(0.0)
    val lnGci = ln(safetyFactor) + ln(absDiff) - ln(abs(solutionValue)) - lnExpm1Safe(pTimesLnR)
    if (!lnGci.isFinite()) return RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    if (lnGci > ErrorMetrics.LN_MAX_DOUBLE) return RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    val gci = exp(lnGci)
    return if (gci.isFinite()) {
      RatioValue.Defined(MathTolerances.canonicalizeZero(gci))
    } else {
      RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }
  }
}
