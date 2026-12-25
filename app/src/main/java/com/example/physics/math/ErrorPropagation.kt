package com.example.physics.math

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Scalar measurement or parameter carrying a central value and an absolute standard uncertainty.
 *
 * Validation is performed by [ErrorPropagation] functions so invalid values produce typed
 * [AnalysisResult.Err] failures rather than throwing unexpectedly.
 */
data class UncertainValue(
  val value: Double,
  val uncertainty: Double,
) {
  /** Returns `true` iff both [value] and [uncertainty] are finite and [uncertainty] is nonnegative. */
  fun isValid(): Boolean = value.isFinite() && uncertainty.isFinite() && uncertainty >= 0.0
}

/** First-order uncertainty propagation result for independent inputs (RSS and worst-case linear). */
data class PropagatedResult(
  val value: Double,
  val rssUncertainty: Double,
  val worstCaseUncertainty: Double,
  val sensitivities: List<Double>,
  val contributionsRss: List<Double>,
  val contributionsWorstCase: List<Double>,
  val derivativeSource: DerivativeSource,
)

/**
 * First-order correlated uncertainty propagation result for two variables with correlation
 * coefficient `ρ ∈ [-1, 1]`.
 *
 * Variance is computed in scaled space to prevent premature overflow/underflow. A tiny negative
 * variance within `16 * MACHINE_EPSILON_DOUBLE * (a² + b²)` is clamped to `0.0` with
 * [clampedNegativeVariance] set to `true`; larger negative variances fail with
 * [AnalysisFailure.NegativeVariance].
 */
data class CorrelatedPropagatedResult(
  val value: Double,
  val rssUncertainty: Double,
  val independentRssUncertainty: Double,
  val worstCaseUncertainty: Double,
  val covarianceTerm: Double,
  val variance: Double,
  val correlation: Double,
  val clampedNegativeVariance: Boolean,
  val sensitivities: List<Double>,
  val derivativeSource: DerivativeSource,
)

/**
 * Local sensitivity and condition-number diagnostics for a scalar function `f(x)`:
 * - Relative sensitivity (elasticity): `E = (x / f(x)) * f'(x)`
 * - Condition number: `κ = |E|`
 */
data class ConditionDiagnostics(
  val x: Double,
  val fx: Double,
  val derivative: Double,
  val derivativeSource: DerivativeSource,
  val relativeSensitivity: RatioValue,
  val conditionNumber: RatioValue,
)

/**
 * Pure-Kotlin first-order error and uncertainty propagation routines.
 *
 * Contracts:
 * - Elementary operations use exact analytic derivatives ([DerivativeSource.ANALYTIC_OVERRIDE]).
 * - General propagators enforce all-or-nothing analytic overrides: partial overrides are rejected
 *   with [AnalysisFailure.InvalidInput]; missing overrides fall back completely to [FiniteDifference].
 * - RSS and worst-case aggregation reuse scaled L2 and compensated L1 helpers from [ErrorMetrics].
 * - Exceptions thrown by caller-supplied functions propagate untouched.
 * - First-order propagation assumes small uncertainties relative to curvature; it is a local
 *   linearization, not a global interval bound.
 */
object ErrorPropagation {

  /** Propagates independent uncertainties for `a + b`. */
  fun add(a: UncertainValue, b: UncertainValue): AnalysisResult<PropagatedResult> {
    validateUncertain(a, "a")?.let { return AnalysisResult.Err(it) }
    validateUncertain(b, "b")?.let { return AnalysisResult.Err(it) }
    val value = a.value + b.value
    if (!value.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Addition overflowed: ${a.value} + ${b.value}"))
    }
    return buildIndependentResult(
      value = value,
      sensitivities = doubleArrayOf(1.0, 1.0),
      uncertainties = doubleArrayOf(a.uncertainty, b.uncertainty),
      source = DerivativeSource.ANALYTIC_OVERRIDE,
    )
  }

  /** Propagates independent uncertainties for `a - b`. */
  fun subtract(a: UncertainValue, b: UncertainValue): AnalysisResult<PropagatedResult> {
    validateUncertain(a, "a")?.let { return AnalysisResult.Err(it) }
    validateUncertain(b, "b")?.let { return AnalysisResult.Err(it) }
    val value = a.value - b.value
    if (!value.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Subtraction overflowed: ${a.value} - ${b.value}"))
    }
    return buildIndependentResult(
      value = value,
      sensitivities = doubleArrayOf(1.0, -1.0),
      uncertainties = doubleArrayOf(a.uncertainty, b.uncertainty),
      source = DerivativeSource.ANALYTIC_OVERRIDE,
    )
  }

  /** Propagates independent uncertainties for `a * b`. */
  fun multiply(a: UncertainValue, b: UncertainValue): AnalysisResult<PropagatedResult> {
    validateUncertain(a, "a")?.let { return AnalysisResult.Err(it) }
    validateUncertain(b, "b")?.let { return AnalysisResult.Err(it) }
    val value = a.value * b.value
    if (!value.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Multiplication overflowed: ${a.value} * ${b.value}"))
    }
    return buildIndependentResult(
      value = value,
      sensitivities = doubleArrayOf(b.value, a.value),
      uncertainties = doubleArrayOf(a.uncertainty, b.uncertainty),
      source = DerivativeSource.ANALYTIC_OVERRIDE,
    )
  }

  /** Propagates independent uncertainties for `a / b`. Fails with [AnalysisFailure.DivisionByZero] if `b.value == 0.0`. */
  fun divide(a: UncertainValue, b: UncertainValue): AnalysisResult<PropagatedResult> {
    validateUncertain(a, "a")?.let { return AnalysisResult.Err(it) }
    validateUncertain(b, "b")?.let { return AnalysisResult.Err(it) }
    if (b.value == 0.0) {
      return AnalysisResult.Err(AnalysisFailure.DivisionByZero("Cannot divide by zero in error propagation"))
    }
    val value = a.value / b.value
    if (!value.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Division overflowed: ${a.value} / ${b.value}"))
    }
    val dA = 1.0 / b.value
    // Compute -a / b^2 as -(a / b) / b to avoid premature overflow/underflow of b^2.
    val dB = -value / b.value
    if (!dA.isFinite() || !dB.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Division sensitivity overflowed"))
    }
    return buildIndependentResult(
      value = value,
      sensitivities = doubleArrayOf(dA, dB),
      uncertainties = doubleArrayOf(a.uncertainty, b.uncertainty),
      source = DerivativeSource.ANALYTIC_OVERRIDE,
    )
  }

  /** Propagates uncertainty for `base ^ exponent` with an exact (uncertainty-free) [exponent]. */
  fun power(base: UncertainValue, exponent: Double): AnalysisResult<PropagatedResult> {
    validateUncertain(base, "base")?.let { return AnalysisResult.Err(it) }
    if (!exponent.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("exponent must be finite, got $exponent"))
    }
    val x = base.value
    val isInteger = exponent == kotlin.math.floor(exponent)
    if (x < 0.0 && !isInteger) {
      return AnalysisResult.Err(
        AnalysisFailure.DomainError("Negative base $x raised to non-integer exponent $exponent is not real"),
      )
    }
    if (x == 0.0 && exponent < 0.0) {
      return AnalysisResult.Err(
        AnalysisFailure.DomainError("Zero base raised to negative exponent $exponent is undefined"),
      )
    }
    val value = x.pow(exponent)
    if (!value.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Power overflowed: $x^$exponent"))
    }
    val derivative = when {
      exponent == 0.0 -> 0.0
      x == 0.0 && exponent == 1.0 -> 1.0
      x == 0.0 && exponent > 1.0 -> 0.0
      x == 0.0 && exponent > 0.0 && exponent < 1.0 -> {
        return AnalysisResult.Err(
          AnalysisFailure.DerivativeUnavailable("Derivative of x^$exponent diverges at x = 0"),
        )
      }
      else -> exponent * x.pow(exponent - 1.0)
    }
    if (!derivative.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Power derivative overflowed for $x^$exponent"))
    }
    return buildIndependentResult(
      value = value,
      sensitivities = doubleArrayOf(derivative),
      uncertainties = doubleArrayOf(base.uncertainty),
      source = DerivativeSource.ANALYTIC_OVERRIDE,
    )
  }

  /** Propagates independent uncertainties for `base ^ exponent` when both arguments are uncertain (`base > 0`). */
  fun power(base: UncertainValue, exponent: UncertainValue): AnalysisResult<PropagatedResult> {
    validateUncertain(base, "base")?.let { return AnalysisResult.Err(it) }
    validateUncertain(exponent, "exponent")?.let { return AnalysisResult.Err(it) }
    val x = base.value
    val y = exponent.value
    if (x <= 0.0) {
      return AnalysisResult.Err(
        AnalysisFailure.DomainError("Two-variable uncertain power x^y requires x > 0 for ∂/∂y = x^y ln(x), got x=$x"),
      )
    }
    val value = x.pow(y)
    if (!value.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Power overflowed: $x^$y"))
    }
    val dX = y * x.pow(y - 1.0)
    val dY = value * ln(x)
    if (!dX.isFinite() || !dY.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Power sensitivity overflowed for $x^$y"))
    }
    return buildIndependentResult(
      value = value,
      sensitivities = doubleArrayOf(dX, dY),
      uncertainties = doubleArrayOf(base.uncertainty, exponent.uncertainty),
      source = DerivativeSource.ANALYTIC_OVERRIDE,
    )
  }

  /** Propagates uncertainty for `sqrt(a)` (`a > 0`; `a < 0` is [AnalysisFailure.DomainError], `a == 0` is [AnalysisFailure.DerivativeUnavailable]). */
  fun sqrt(a: UncertainValue): AnalysisResult<PropagatedResult> {
    validateUncertain(a, "a")?.let { return AnalysisResult.Err(it) }
    if (a.value < 0.0) {
      return AnalysisResult.Err(AnalysisFailure.DomainError("sqrt requires value >= 0, got ${a.value}"))
    }
    if (a.value == 0.0) {
      return AnalysisResult.Err(AnalysisFailure.DerivativeUnavailable("sqrt derivative 1/(2*sqrt(x)) diverges at x = 0"))
    }
    val value = sqrt(a.value)
    val derivative = 0.5 / value
    if (!value.isFinite() || !derivative.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("sqrt sensitivity overflowed for ${a.value}"))
    }
    return buildIndependentResult(
      value = value,
      sensitivities = doubleArrayOf(derivative),
      uncertainties = doubleArrayOf(a.uncertainty),
      source = DerivativeSource.ANALYTIC_OVERRIDE,
    )
  }

  /** Propagates uncertainty for `exp(a)`. */
  fun exp(a: UncertainValue): AnalysisResult<PropagatedResult> {
    validateUncertain(a, "a")?.let { return AnalysisResult.Err(it) }
    val value = exp(a.value)
    if (!value.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("exp overflowed for ${a.value}"))
    }
    return buildIndependentResult(
      value = value,
      sensitivities = doubleArrayOf(value),
      uncertainties = doubleArrayOf(a.uncertainty),
      source = DerivativeSource.ANALYTIC_OVERRIDE,
    )
  }

  /** Propagates uncertainty for `ln(a)` (`a > 0`). */
  fun ln(a: UncertainValue): AnalysisResult<PropagatedResult> {
    validateUncertain(a, "a")?.let { return AnalysisResult.Err(it) }
    if (a.value <= 0.0) {
      return AnalysisResult.Err(AnalysisFailure.DomainError("ln requires value > 0, got ${a.value}"))
    }
    val value = ln(a.value)
    val derivative = 1.0 / a.value
    if (!value.isFinite() || !derivative.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("ln sensitivity overflowed for ${a.value}"))
    }
    return buildIndependentResult(
      value = value,
      sensitivities = doubleArrayOf(derivative),
      uncertainties = doubleArrayOf(a.uncertainty),
      source = DerivativeSource.ANALYTIC_OVERRIDE,
    )
  }

  /** Propagates uncertainty for `sin(a)` (with [a] in radians). */
  fun sin(a: UncertainValue): AnalysisResult<PropagatedResult> {
    validateUncertain(a, "a")?.let { return AnalysisResult.Err(it) }
    val value = sin(a.value)
    val derivative = cos(a.value)
    if (!value.isFinite() || !derivative.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("sin evaluation non-finite for ${a.value}"))
    }
    return buildIndependentResult(
      value = value,
      sensitivities = doubleArrayOf(derivative),
      uncertainties = doubleArrayOf(a.uncertainty),
      source = DerivativeSource.ANALYTIC_OVERRIDE,
    )
  }

  /** Propagates uncertainty for `cos(a)` (with [a] in radians). */
  fun cos(a: UncertainValue): AnalysisResult<PropagatedResult> {
    validateUncertain(a, "a")?.let { return AnalysisResult.Err(it) }
    val value = cos(a.value)
    val derivative = -sin(a.value)
    if (!value.isFinite() || !derivative.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("cos evaluation non-finite for ${a.value}"))
    }
    return buildIndependentResult(
      value = value,
      sensitivities = doubleArrayOf(derivative),
      uncertainties = doubleArrayOf(a.uncertainty),
      source = DerivativeSource.ANALYTIC_OVERRIDE,
    )
  }

  /** First-order uncertainty propagation for a general 1D scalar function `f(x)`. */
  fun propagate1D(
    f: (Double) -> Double,
    x: UncertainValue,
    analyticDerivative: ((Double) -> Double)? = null,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): AnalysisResult<PropagatedResult> {
    validateUncertain(x, "x")?.let { return AnalysisResult.Err(it) }
    validateStep(step, "step")?.let { return AnalysisResult.Err(it) }
    val fx = f(x.value)
    if (!fx.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Non-finite f(${x.value}): $fx"))
    }
    val source: DerivativeSource
    val df: Double
    if (analyticDerivative != null) {
      source = DerivativeSource.ANALYTIC_OVERRIDE
      val raw = analyticDerivative(x.value)
      if (!raw.isFinite()) {
        return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Non-finite analytic derivative at ${x.value}: $raw"))
      }
      df = raw
    } else {
      source = DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
      df = FiniteDifference.firstDerivative(f, x.value, step, scheme)
        ?: return AnalysisResult.Err(AnalysisFailure.DerivativeUnavailable("Finite difference failed at x=${x.value}"))
    }
    return buildIndependentResult(fx, doubleArrayOf(df), doubleArrayOf(x.uncertainty), source)
  }

  /**
   * First-order independent uncertainty propagation for a 2D scalar function `f(x, y)`.
   * Analytic overrides are all-or-nothing.
   */
  fun propagate2D(
    f: (Double, Double) -> Double,
    x: UncertainValue,
    y: UncertainValue,
    analyticDx: ((Double, Double) -> Double)? = null,
    analyticDy: ((Double, Double) -> Double)? = null,
    stepX: Double? = null,
    stepY: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): AnalysisResult<PropagatedResult> {
    validateUncertain(x, "x")?.let { return AnalysisResult.Err(it) }
    validateUncertain(y, "y")?.let { return AnalysisResult.Err(it) }
    validateStep(stepX, "stepX")?.let { return AnalysisResult.Err(it) }
    validateStep(stepY, "stepY")?.let { return AnalysisResult.Err(it) }
    if ((analyticDx != null) != (analyticDy != null)) {
      return AnalysisResult.Err(
        AnalysisFailure.InvalidInput("Analytic derivative overrides must be all-or-nothing for propagate2D"),
      )
    }

    val fxy = f(x.value, y.value)
    if (!fxy.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Non-finite f(${x.value}, ${y.value}): $fxy"))
    }
    val source: DerivativeSource
    val dx: Double
    val dy: Double
    if (analyticDx != null && analyticDy != null) {
      source = DerivativeSource.ANALYTIC_OVERRIDE
      dx = analyticDx(x.value, y.value)
      dy = analyticDy(x.value, y.value)
      if (!dx.isFinite() || !dy.isFinite()) {
        return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Non-finite analytic partial derivative: dx=$dx, dy=$dy"))
      }
    } else {
      source = DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
      dx = FiniteDifference.firstDerivative({ vx -> f(vx, y.value) }, x.value, stepX, scheme)
        ?: return AnalysisResult.Err(AnalysisFailure.DerivativeUnavailable("Finite difference ∂f/∂x failed"))
      dy = FiniteDifference.firstDerivative({ vy -> f(x.value, vy) }, y.value, stepY, scheme)
        ?: return AnalysisResult.Err(AnalysisFailure.DerivativeUnavailable("Finite difference ∂f/∂y failed"))
    }
    return buildIndependentResult(fxy, doubleArrayOf(dx, dy), doubleArrayOf(x.uncertainty, y.uncertainty), source)
  }

  /**
   * First-order correlated uncertainty propagation for a 2D scalar function `f(x, y)` with
   * Pearson correlation coefficient [correlation] in `[-1.0, 1.0]`.
   */
  fun propagate2DCorrelated(
    f: (Double, Double) -> Double,
    x: UncertainValue,
    y: UncertainValue,
    correlation: Double,
    analyticDx: ((Double, Double) -> Double)? = null,
    analyticDy: ((Double, Double) -> Double)? = null,
    stepX: Double? = null,
    stepY: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): AnalysisResult<CorrelatedPropagatedResult> {
    if (!correlation.isFinite() || correlation !in -1.0..1.0) {
      return AnalysisResult.Err(
        AnalysisFailure.InvalidInput("correlation must be finite and in [-1.0, 1.0], got $correlation"),
      )
    }
    val indep = when (
      val res = propagate2D(f, x, y, analyticDx, analyticDy, stepX, stepY, scheme)
    ) {
      is AnalysisResult.Err -> return res
      is AnalysisResult.Ok -> res.value
    }

    val dx = indep.sensitivities[0]
    val dy = indep.sensitivities[1]
    val a = MathTolerances.canonicalizeZero(dx * x.uncertainty)
    val b = MathTolerances.canonicalizeZero(dy * y.uncertainty)
    if (!a.isFinite() || !b.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Scaled uncertainty term overflowed"))
    }

    val scale = max(abs(a), abs(b))
    if (scale == 0.0) {
      return AnalysisResult.Ok(
        CorrelatedPropagatedResult(
          value = indep.value,
          rssUncertainty = 0.0,
          independentRssUncertainty = 0.0,
          worstCaseUncertainty = 0.0,
          covarianceTerm = 0.0,
          variance = 0.0,
          correlation = MathTolerances.canonicalizeZero(correlation),
          clampedNegativeVariance = false,
          sensitivities = indep.sensitivities,
          derivativeSource = indep.derivativeSource,
        ),
      )
    }

    val sa = a / scale
    val sb = b / scale
    val baseScaledVar = sa * sa + sb * sb
    val scaledCov = 2.0 * correlation * sa * sb
    val scaledVar = baseScaledVar + scaledCov
    val epsScaledVar = 16.0 * MathTolerances.MACHINE_EPSILON_DOUBLE * baseScaledVar

    val clamped: Boolean
    val finalScaledVar: Double
    if (scaledVar < 0.0) {
      if (scaledVar >= -epsScaledVar) {
        finalScaledVar = 0.0
        clamped = true
      } else {
        val rawVar = (scale * scaledVar) * scale
        val rawTol = (scale * epsScaledVar) * scale
        return AnalysisResult.Err(
          AnalysisFailure.NegativeVariance(
            computedVariance = rawVar,
            tolerance = rawTol,
            detail = "Correlated variance is negative beyond machine-epsilon clamp tolerance (scaledVar=$scaledVar, tol=$epsScaledVar)",
          ),
        )
      }
    } else {
      finalScaledVar = scaledVar
      clamped = false
    }

    val rss = MathTolerances.canonicalizeZero(scale * sqrt(finalScaledVar))
    if (!rss.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Correlated RSS uncertainty overflowed"))
    }
    val variance = MathTolerances.canonicalizeZero((scale * finalScaledVar) * scale)
    val covTerm = MathTolerances.canonicalizeZero((scale * scaledCov) * scale)
    if (!variance.isFinite() || !covTerm.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Correlated variance/covariance overflowed"))
    }

    return AnalysisResult.Ok(
      CorrelatedPropagatedResult(
        value = indep.value,
        rssUncertainty = rss,
        independentRssUncertainty = indep.rssUncertainty,
        worstCaseUncertainty = indep.worstCaseUncertainty,
        covarianceTerm = covTerm,
        variance = variance,
        correlation = MathTolerances.canonicalizeZero(correlation),
        clampedNegativeVariance = clamped,
        sensitivities = indep.sensitivities,
        derivativeSource = indep.derivativeSource,
      ),
    )
  }

  /**
   * First-order independent uncertainty propagation for a 3D scalar function `f(x, y, z)`.
   * Analytic overrides are all-or-nothing.
   */
  fun propagate3D(
    f: (Double, Double, Double) -> Double,
    x: UncertainValue,
    y: UncertainValue,
    z: UncertainValue,
    analyticDx: ((Double, Double, Double) -> Double)? = null,
    analyticDy: ((Double, Double, Double) -> Double)? = null,
    analyticDz: ((Double, Double, Double) -> Double)? = null,
    stepX: Double? = null,
    stepY: Double? = null,
    stepZ: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): AnalysisResult<PropagatedResult> {
    validateUncertain(x, "x")?.let { return AnalysisResult.Err(it) }
    validateUncertain(y, "y")?.let { return AnalysisResult.Err(it) }
    validateUncertain(z, "z")?.let { return AnalysisResult.Err(it) }
    validateStep(stepX, "stepX")?.let { return AnalysisResult.Err(it) }
    validateStep(stepY, "stepY")?.let { return AnalysisResult.Err(it) }
    validateStep(stepZ, "stepZ")?.let { return AnalysisResult.Err(it) }
    val overrideCount = listOf(analyticDx, analyticDy, analyticDz).count { it != null }
    if (overrideCount != 0 && overrideCount != 3) {
      return AnalysisResult.Err(
        AnalysisFailure.InvalidInput("Analytic derivative overrides must be all-or-nothing for propagate3D"),
      )
    }

    val fxyz = f(x.value, y.value, z.value)
    if (!fxyz.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Non-finite f(${x.value}, ${y.value}, ${z.value}): $fxyz"))
    }
    val source: DerivativeSource
    val dx: Double
    val dy: Double
    val dz: Double
    if (overrideCount == 3) {
      source = DerivativeSource.ANALYTIC_OVERRIDE
      dx = analyticDx!!(x.value, y.value, z.value)
      dy = analyticDy!!(x.value, y.value, z.value)
      dz = analyticDz!!(x.value, y.value, z.value)
      if (!dx.isFinite() || !dy.isFinite() || !dz.isFinite()) {
        return AnalysisResult.Err(
          AnalysisFailure.NonFiniteOutput("Non-finite analytic partial derivative: dx=$dx, dy=$dy, dz=$dz"),
        )
      }
    } else {
      source = DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
      dx = FiniteDifference.firstDerivative({ vx -> f(vx, y.value, z.value) }, x.value, stepX, scheme)
        ?: return AnalysisResult.Err(AnalysisFailure.DerivativeUnavailable("Finite difference ∂f/∂x failed"))
      dy = FiniteDifference.firstDerivative({ vy -> f(x.value, vy, z.value) }, y.value, stepY, scheme)
        ?: return AnalysisResult.Err(AnalysisFailure.DerivativeUnavailable("Finite difference ∂f/∂y failed"))
      dz = FiniteDifference.firstDerivative({ vz -> f(x.value, y.value, vz) }, z.value, stepZ, scheme)
        ?: return AnalysisResult.Err(AnalysisFailure.DerivativeUnavailable("Finite difference ∂f/∂z failed"))
    }
    return buildIndependentResult(
      fxyz,
      doubleArrayOf(dx, dy, dz),
      doubleArrayOf(x.uncertainty, y.uncertainty, z.uncertainty),
      source,
    )
  }

  /**
   * First-order independent uncertainty propagation for an N-dimensional scalar function.
   *
   * Passes defensive copies of coordinate arrays to caller closures so mutations inside [f] or
   * [analyticGradient] cannot corrupt propagation state.
   */
  fun propagateND(
    f: (DoubleArray) -> Double,
    inputs: List<UncertainValue>,
    analyticGradient: ((DoubleArray) -> DoubleArray)? = null,
    steps: DoubleArray? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): AnalysisResult<PropagatedResult> {
    if (inputs.isEmpty()) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("inputs must not be empty"))
    }
    val n = inputs.size
    if (steps != null && steps.size != n) {
      return AnalysisResult.Err(
        AnalysisFailure.DimensionMismatch("steps length (${steps.size}) must match inputs size ($n)"),
      )
    }
    val coords = DoubleArray(n)
    val uncertainties = DoubleArray(n)
    for (i in 0 until n) {
      validateUncertain(inputs[i], "inputs[$i]")?.let { return AnalysisResult.Err(it) }
      if (steps != null) {
        validateStep(steps[i], "steps[$i]")?.let { return AnalysisResult.Err(it) }
      }
      coords[i] = inputs[i].value
      uncertainties[i] = inputs[i].uncertainty
    }

    val value = f(coords.copyOf())
    if (!value.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Non-finite f(inputs): $value"))
    }

    val source: DerivativeSource
    val sensitivities = DoubleArray(n)
    if (analyticGradient != null) {
      source = DerivativeSource.ANALYTIC_OVERRIDE
      val grad = analyticGradient(coords.copyOf())
      if (grad.size != n) {
        return AnalysisResult.Err(
          AnalysisFailure.DimensionMismatch("analyticGradient returned length ${grad.size}, expected $n"),
        )
      }
      for (i in 0 until n) {
        if (!grad[i].isFinite()) {
          return AnalysisResult.Err(
            AnalysisFailure.NonFiniteOutput("Non-finite analytic gradient component at index $i: ${grad[i]}"),
          )
        }
        sensitivities[i] = MathTolerances.canonicalizeZero(grad[i])
      }
    } else {
      source = DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
      for (i in 0 until n) {
        val step = steps?.get(i)
        val dfi = FiniteDifference.firstDerivative(
          f = { vi ->
            val probe = coords.copyOf()
            probe[i] = vi
            f(probe)
          },
          x = coords[i],
          step = step,
          scheme = scheme,
        ) ?: return AnalysisResult.Err(
          AnalysisFailure.DerivativeUnavailable("Finite difference ∂f/∂x[$i] failed at ${coords[i]}"),
        )
        sensitivities[i] = dfi
      }
    }

    return buildIndependentResult(value, sensitivities, uncertainties, source)
  }

  /**
   * Computes relative sensitivity `E = (x / f(x)) * f'(x)` and condition number `κ = |E|`.
   * Returns [UndefinedRatioReason.ZERO_FUNCTION_VALUE] when `f(x) == 0.0`.
   */
  fun conditionNumber1D(
    f: (Double) -> Double,
    x: Double,
    analyticDerivative: ((Double) -> Double)? = null,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): AnalysisResult<ConditionDiagnostics> {
    if (!x.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("x must be finite, got $x"))
    }
    validateStep(step, "step")?.let { return AnalysisResult.Err(it) }
    val fx = f(x)
    if (!fx.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Non-finite f($x): $fx"))
    }
    val source: DerivativeSource
    val df: Double
    if (analyticDerivative != null) {
      source = DerivativeSource.ANALYTIC_OVERRIDE
      val raw = analyticDerivative(x)
      if (!raw.isFinite()) {
        return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Non-finite analytic derivative at $x: $raw"))
      }
      df = raw
    } else {
      source = DerivativeSource.NUMERICAL_FINITE_DIFFERENCE
      df = FiniteDifference.firstDerivative(f, x, step, scheme)
        ?: return AnalysisResult.Err(AnalysisFailure.DerivativeUnavailable("Finite difference failed at x=$x"))
    }

    if (fx == 0.0) {
      val undef = RatioValue.Undefined(UndefinedRatioReason.ZERO_FUNCTION_VALUE)
      return AnalysisResult.Ok(
        ConditionDiagnostics(
          x = MathTolerances.canonicalizeZero(x),
          fx = 0.0,
          derivative = MathTolerances.canonicalizeZero(df),
          derivativeSource = source,
          relativeSensitivity = undef,
          conditionNumber = undef,
        ),
      )
    }

    val elasticity = computeElasticityOrNull(x, df, fx)
    return if (elasticity != null) {
      AnalysisResult.Ok(
        ConditionDiagnostics(
          x = MathTolerances.canonicalizeZero(x),
          fx = MathTolerances.canonicalizeZero(fx),
          derivative = MathTolerances.canonicalizeZero(df),
          derivativeSource = source,
          relativeSensitivity = RatioValue.Defined(elasticity),
          conditionNumber = RatioValue.Defined(MathTolerances.canonicalizeZero(abs(elasticity))),
        ),
      )
    } else {
      val undef = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
      AnalysisResult.Ok(
        ConditionDiagnostics(
          x = MathTolerances.canonicalizeZero(x),
          fx = MathTolerances.canonicalizeZero(fx),
          derivative = MathTolerances.canonicalizeZero(df),
          derivativeSource = source,
          relativeSensitivity = undef,
          conditionNumber = undef,
        ),
      )
    }
  }

  private fun computeElasticityOrNull(x: Double, df: Double, fx: Double): Double? {
    if (x == 0.0 || df == 0.0) return 0.0
    val direct = (x * df) / fx
    if (direct.isFinite() && direct != 0.0) return MathTolerances.canonicalizeZero(direct)
    val alt1 = (x / fx) * df
    if (alt1.isFinite() && alt1 != 0.0) return MathTolerances.canonicalizeZero(alt1)
    val alt2 = x * (df / fx)
    if (alt2.isFinite()) return MathTolerances.canonicalizeZero(alt2)
    return null
  }

  private fun validateUncertain(v: UncertainValue, name: String): AnalysisFailure? = when {
    !v.value.isFinite() -> AnalysisFailure.NonFiniteInput("$name.value must be finite, got ${v.value}")
    !v.uncertainty.isFinite() -> AnalysisFailure.NonFiniteInput("$name.uncertainty must be finite, got ${v.uncertainty}")
    v.uncertainty < 0.0 -> AnalysisFailure.InvalidInput("$name.uncertainty must be >= 0.0, got ${v.uncertainty}")
    else -> null
  }

  private fun validateStep(step: Double?, name: String): AnalysisFailure? {
    if (step == null) return null
    return when {
      !step.isFinite() -> AnalysisFailure.NonFiniteInput("$name must be finite, got $step")
      step <= 0.0 -> AnalysisFailure.InvalidInput("$name must be > 0.0, got $step")
      else -> null
    }
  }

  private fun buildIndependentResult(
    value: Double,
    sensitivities: DoubleArray,
    uncertainties: DoubleArray,
    source: DerivativeSource,
  ): AnalysisResult<PropagatedResult> {
    val n = sensitivities.size
    val terms = DoubleArray(n)
    val cleanSens = ArrayList<Double>(n)
    for (i in 0 until n) {
      val s = MathTolerances.canonicalizeZero(sensitivities[i])
      cleanSens.add(s)
      val t = abs(s * uncertainties[i])
      if (!t.isFinite()) {
        return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Uncertainty contribution overflowed at index $i"))
      }
      terms[i] = MathTolerances.canonicalizeZero(t)
    }

    val rss = ErrorMetrics.l2NormOrNull(terms)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("RSS uncertainty overflowed"))
    val worstCase = ErrorMetrics.l1NormOrNull(terms)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Worst-case uncertainty overflowed"))

    return AnalysisResult.Ok(
      PropagatedResult(
        value = MathTolerances.canonicalizeZero(value),
        rssUncertainty = rss,
        worstCaseUncertainty = worstCase,
        sensitivities = cleanSens,
        contributionsRss = terms.toList(),
        contributionsWorstCase = terms.toList(),
        derivativeSource = source,
      ),
    )
  }
}
