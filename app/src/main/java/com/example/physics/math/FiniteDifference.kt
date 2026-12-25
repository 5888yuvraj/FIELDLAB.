package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

/**
 * Central finite-difference stencil schemes for numerical differentiation.
 *
 * - [CENTRAL_2]: 2nd-order central difference (`O(h²)` truncation error).
 *   - First derivative: 2 evaluations (`x ± h`).
 *   - Second derivative: 3 evaluations (`x - h, x, x + h`).
 *   - Mixed second partial: 2×2 tensor product (4 evaluations, `O(h₁² + h₂²)`).
 * - [CENTRAL_4]: 4th-order central difference (`O(h⁴)` truncation error).
 *   - First derivative: 4 evaluations (`x ± h, x ± 2h`).
 *   - Second derivative: 5 evaluations (`x - 2h, x - h, x, x + h, x + 2h`).
 *   - Mixed second partial: 4×4 tensor product (16 evaluations, `O(h₁⁴ + h₂⁴)`).
 */
enum class DerivativeScheme {
  CENTRAL_2,
  CENTRAL_4;

  /** Number of step multiples sampled on each side of the evaluation point (`1` or `2`). */
  fun stencilRadius(): Int = when (this) {
    CENTRAL_2 -> 1
    CENTRAL_4 -> 2
  }
}

/** Axis selector for 2D Cartesian partial derivatives. */
enum class Axis2D {
  X,
  Y,
}

/** Axis selector for 3D Cartesian partial derivatives. */
enum class Axis3D {
  X,
  Y,
  Z,
}

/**
 * Pure-Kotlin numerical finite-difference estimators for scalar first, second, partial, and mixed
 * partial derivatives.
 *
 * Default step-size scaling (using [MathTolerances.MACHINE_EPSILON_DOUBLE]):
 * - `CENTRAL_2`: first derivative `ε^(1/3) * max(1, |x|)`; second derivative `ε^(1/4) * max(1, |x|)`.
 * - `CENTRAL_4`: first derivative `ε^(1/5) * max(1, |x|)`; second derivative `ε^(1/6) * max(1, |x|)`.
 *
 * Failure contract (applied consistently across all derivative evaluators):
 * - Returns a finite [Double] on success (with `-0.0` canonicalized to `+0.0`).
 * - Returns `null` if the coordinate or explicit step is non-finite, `step <= 0.0`, the step
 *   cannot resolve distinct floating-point sample coordinates (`x + h == x`, `x - h == x`, or
 *   outer points coincide/overflow for [DerivativeScheme.CENTRAL_4]), any function sample is
 *   non-finite, or intermediate/final stencil arithmetic overflows to non-finite.
 * - Exceptions thrown directly by caller-supplied functions `f` propagate untouched.
 * - Never substitutes `0.0` for a failed derivative evaluation.
 *
 * Limitations:
 * - Numerical differentiation amplifies floating-point roundoff by `O(1/h)` (first derivative) and
 *   `O(1/h²)` (second/mixed derivatives). It is not exact symbolic differentiation.
 * - Zero global mutable state.
 */
object FiniteDifference {
  private val EPS_CBRT: Double = MathTolerances.MACHINE_EPSILON_DOUBLE.pow(1.0 / 3.0)
  private val EPS_QUART: Double = MathTolerances.MACHINE_EPSILON_DOUBLE.pow(1.0 / 4.0)
  private val EPS_FIFTH: Double = MathTolerances.MACHINE_EPSILON_DOUBLE.pow(1.0 / 5.0)
  private val EPS_SIXTH: Double = MathTolerances.MACHINE_EPSILON_DOUBLE.pow(1.0 / 6.0)

  /**
   * Computes the default first-derivative step size scaled to `max(1.0, |coord|)`.
   * Throws [IllegalArgumentException] if [coord] is non-finite or the computed step overflows.
   */
  fun defaultFirstDerivativeStep(
    coord: Double,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double {
    MathTolerances.requireFinite(coord, "coord")
    val factor = when (scheme) {
      DerivativeScheme.CENTRAL_2 -> EPS_CBRT
      DerivativeScheme.CENTRAL_4 -> EPS_FIFTH
    }
    val step = factor * max(1.0, abs(coord))
    require(step.isFinite() && step > 0.0) {
      "Computed first-derivative step is unusable for coord=$coord, scheme=$scheme (step=$step)"
    }
    return step
  }

  /**
   * Computes the default second-derivative step size scaled to `max(1.0, |coord|)`.
   * Throws [IllegalArgumentException] if [coord] is non-finite or the computed step overflows.
   */
  fun defaultSecondDerivativeStep(
    coord: Double,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double {
    MathTolerances.requireFinite(coord, "coord")
    val factor = when (scheme) {
      DerivativeScheme.CENTRAL_2 -> EPS_QUART
      DerivativeScheme.CENTRAL_4 -> EPS_SIXTH
    }
    val step = factor * max(1.0, abs(coord))
    require(step.isFinite() && step > 0.0) {
      "Computed second-derivative step is unusable for coord=$coord, scheme=$scheme (step=$step)"
    }
    return step
  }

  /**
   * Estimates `f'(x)` using [scheme] and [step]. Returns `null` on invalid inputs, unresolvable
   * steps, non-finite samples, or stencil overflow.
   */
  fun firstDerivative(
    f: (Double) -> Double,
    x: Double,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    if (!x.isFinite()) return null
    val h = resolveFirstStep(x, step, scheme) ?: return null
    val xp1 = x + h
    val xm1 = x - h
    if (!xp1.isFinite() || !xm1.isFinite() || xp1 == x || xm1 == x || xp1 == xm1) return null

    return when (scheme) {
      DerivativeScheme.CENTRAL_2 -> {
        val fp1 = f(xp1)
        val fm1 = f(xm1)
        if (!fp1.isFinite() || !fm1.isFinite()) return null
        val diff = fp1 - fm1
        if (!diff.isFinite()) return null
        val result = (diff / h) * 0.5
        if (result.isFinite()) MathTolerances.canonicalizeZero(result) else null
      }

      DerivativeScheme.CENTRAL_4 -> {
        val twoH = 2.0 * h
        if (!twoH.isFinite() || twoH <= h) return null
        val xp2 = x + twoH
        val xm2 = x - twoH
        if (!xp2.isFinite() || !xm2.isFinite() || xp2 == xp1 || xm2 == xm1) return null
        val fp1 = f(xp1)
        val fm1 = f(xm1)
        val fp2 = f(xp2)
        val fm2 = f(xm2)
        if (!fp1.isFinite() || !fm1.isFinite() || !fp2.isFinite() || !fm2.isFinite()) return null
        val diff1 = fp1 - fm1
        val diff2 = fp2 - fm2
        if (!diff1.isFinite() || !diff2.isFinite()) return null
        val term1 = 8.0 * diff1
        if (!term1.isFinite()) return null
        val num = term1 - diff2
        if (!num.isFinite()) return null
        val result = (num / h) / 12.0
        if (result.isFinite()) MathTolerances.canonicalizeZero(result) else null
      }
    }
  }

  /**
   * Estimates `f''(x)` using [scheme] and [step]. Returns `null` on invalid inputs, unresolvable
   * steps, non-finite samples, or stencil overflow.
   */
  fun secondDerivative(
    f: (Double) -> Double,
    x: Double,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    if (!x.isFinite()) return null
    val h = resolveSecondStep(x, step, scheme) ?: return null
    val xp1 = x + h
    val xm1 = x - h
    if (!xp1.isFinite() || !xm1.isFinite() || xp1 == x || xm1 == x || xp1 == xm1) return null

    val f0 = f(x)
    if (!f0.isFinite()) return null

    return when (scheme) {
      DerivativeScheme.CENTRAL_2 -> {
        val fp1 = f(xp1)
        val fm1 = f(xm1)
        if (!fp1.isFinite() || !fm1.isFinite()) return null
        val d1 = fp1 - f0
        val d2 = fm1 - f0
        if (!d1.isFinite() || !d2.isFinite()) return null
        val num = d1 + d2
        if (!num.isFinite()) return null
        val result = (num / h) / h
        if (result.isFinite()) MathTolerances.canonicalizeZero(result) else null
      }

      DerivativeScheme.CENTRAL_4 -> {
        val twoH = 2.0 * h
        if (!twoH.isFinite() || twoH <= h) return null
        val xp2 = x + twoH
        val xm2 = x - twoH
        if (!xp2.isFinite() || !xm2.isFinite() || xp2 == xp1 || xm2 == xm1) return null
        val fp1 = f(xp1)
        val fm1 = f(xm1)
        val fp2 = f(xp2)
        val fm2 = f(xm2)
        if (!fp1.isFinite() || !fm1.isFinite() || !fp2.isFinite() || !fm2.isFinite()) return null
        val d1p = fp1 - f0
        val d1m = fm1 - f0
        val d2p = fp2 - f0
        val d2m = fm2 - f0
        if (!d1p.isFinite() || !d1m.isFinite() || !d2p.isFinite() || !d2m.isFinite()) return null
        val s1 = d1p + d1m
        val s2 = d2p + d2m
        if (!s1.isFinite() || !s2.isFinite()) return null
        val term1 = 16.0 * s1
        if (!term1.isFinite()) return null
        val num = term1 - s2
        if (!num.isFinite()) return null
        val result = ((num / h) / h) / 12.0
        if (result.isFinite()) MathTolerances.canonicalizeZero(result) else null
      }
    }
  }

  /** Estimates `∂f/∂x` for a 2D Cartesian scalar function at [point]. */
  fun partialX(
    f: (Vec2) -> Double,
    point: Vec2,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    if (!point.isFinite()) return null
    val h = resolveFirstStep(point.x, step, scheme) ?: return null
    return firstDerivative({ x -> f(Vec2(x, point.y)) }, point.x, h, scheme)
  }

  /** Estimates `∂f/∂y` for a 2D Cartesian scalar function at [point]. */
  fun partialY(
    f: (Vec2) -> Double,
    point: Vec2,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    if (!point.isFinite()) return null
    val h = resolveFirstStep(point.y, step, scheme) ?: return null
    return firstDerivative({ y -> f(Vec2(point.x, y)) }, point.y, h, scheme)
  }

  /** Estimates `∂f/∂x` for a 3D Cartesian scalar function at [point]. */
  fun partialX(
    f: (Vec3) -> Double,
    point: Vec3,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    if (!point.isFinite()) return null
    val h = resolveFirstStep(point.x, step, scheme) ?: return null
    return firstDerivative({ x -> f(Vec3(x, point.y, point.z)) }, point.x, h, scheme)
  }

  /** Estimates `∂f/∂y` for a 3D Cartesian scalar function at [point]. */
  fun partialY(
    f: (Vec3) -> Double,
    point: Vec3,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    if (!point.isFinite()) return null
    val h = resolveFirstStep(point.y, step, scheme) ?: return null
    return firstDerivative({ y -> f(Vec3(point.x, y, point.z)) }, point.y, h, scheme)
  }

  /** Estimates `∂f/∂z` for a 3D Cartesian scalar function at [point]. */
  fun partialZ(
    f: (Vec3) -> Double,
    point: Vec3,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    if (!point.isFinite()) return null
    val h = resolveFirstStep(point.z, step, scheme) ?: return null
    return firstDerivative({ z -> f(Vec3(point.x, point.y, z)) }, point.z, h, scheme)
  }

  /**
   * Estimates the pure (`axis1 == axis2`) or mixed (`axis1 != axis2`) second partial derivative
   * `∂²f/(∂axis1 ∂axis2)` for a 2D Cartesian scalar function at [point].
   *
   * Mixed-partial stencil order:
   * - [DerivativeScheme.CENTRAL_2]: 2×2 central tensor product (4 evaluations, `O(h₁² + h₂²)`).
   * - [DerivativeScheme.CENTRAL_4]: 4×4 central tensor product (16 evaluations, `O(h₁⁴ + h₂⁴)`).
   */
  fun secondPartial(
    f: (Vec2) -> Double,
    point: Vec2,
    axis1: Axis2D,
    axis2: Axis2D,
    step1: Double? = null,
    step2: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    if (!point.isFinite()) return null
    val c1 = getCoord(point, axis1)
    val h1 = resolveSecondStep(c1, step1, scheme) ?: return null
    if (axis1 == axis2) {
      return secondDerivative({ v -> f(withCoord(point, axis1, v)) }, c1, h1, scheme)
    }
    val c2 = getCoord(point, axis2)
    val h2 = resolveSecondStep(c2, step2, scheme) ?: return null
    return firstDerivative(
      f = { v1 ->
        val p1 = withCoord(point, axis1, v1)
        firstDerivative({ v2 -> f(withCoord(p1, axis2, v2)) }, c2, h2, scheme) ?: Double.NaN
      },
      x = c1,
      step = h1,
      scheme = scheme,
    )
  }

  /**
   * Estimates the pure (`axis1 == axis2`) or mixed (`axis1 != axis2`) second partial derivative
   * `∂²f/(∂axis1 ∂axis2)` for a 3D Cartesian scalar function at [point].
   *
   * Mixed-partial stencil order:
   * - [DerivativeScheme.CENTRAL_2]: 2×2 central tensor product (4 evaluations, `O(h₁² + h₂²)`).
   * - [DerivativeScheme.CENTRAL_4]: 4×4 central tensor product (16 evaluations, `O(h₁⁴ + h₂⁴)`).
   */
  fun secondPartial(
    f: (Vec3) -> Double,
    point: Vec3,
    axis1: Axis3D,
    axis2: Axis3D,
    step1: Double? = null,
    step2: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    if (!point.isFinite()) return null
    val c1 = getCoord(point, axis1)
    val h1 = resolveSecondStep(c1, step1, scheme) ?: return null
    if (axis1 == axis2) {
      return secondDerivative({ v -> f(withCoord(point, axis1, v)) }, c1, h1, scheme)
    }
    val c2 = getCoord(point, axis2)
    val h2 = resolveSecondStep(c2, step2, scheme) ?: return null
    return firstDerivative(
      f = { v1 ->
        val p1 = withCoord(point, axis1, v1)
        firstDerivative({ v2 -> f(withCoord(p1, axis2, v2)) }, c2, h2, scheme) ?: Double.NaN
      },
      x = c1,
      step = h1,
      scheme = scheme,
    )
  }

  internal fun resolveFirstStep(coord: Double, explicit: Double?, scheme: DerivativeScheme): Double? {
    if (explicit != null) return if (explicit.isFinite() && explicit > 0.0) explicit else null
    if (!coord.isFinite()) return null
    val factor = when (scheme) {
      DerivativeScheme.CENTRAL_2 -> EPS_CBRT
      DerivativeScheme.CENTRAL_4 -> EPS_FIFTH
    }
    val step = factor * max(1.0, abs(coord))
    return if (step.isFinite() && step > 0.0) step else null
  }

  internal fun resolveSecondStep(coord: Double, explicit: Double?, scheme: DerivativeScheme): Double? {
    if (explicit != null) return if (explicit.isFinite() && explicit > 0.0) explicit else null
    if (!coord.isFinite()) return null
    val factor = when (scheme) {
      DerivativeScheme.CENTRAL_2 -> EPS_QUART
      DerivativeScheme.CENTRAL_4 -> EPS_SIXTH
    }
    val step = factor * max(1.0, abs(coord))
    return if (step.isFinite() && step > 0.0) step else null
  }

  private fun getCoord(point: Vec2, axis: Axis2D): Double = when (axis) {
    Axis2D.X -> point.x
    Axis2D.Y -> point.y
  }

  private fun withCoord(point: Vec2, axis: Axis2D, value: Double): Vec2 = when (axis) {
    Axis2D.X -> Vec2(value, point.y)
    Axis2D.Y -> Vec2(point.x, value)
  }

  private fun getCoord(point: Vec3, axis: Axis3D): Double = when (axis) {
    Axis3D.X -> point.x
    Axis3D.Y -> point.y
    Axis3D.Z -> point.z
  }

  private fun withCoord(point: Vec3, axis: Axis3D, value: Double): Vec3 = when (axis) {
    Axis3D.X -> Vec3(value, point.y, point.z)
    Axis3D.Y -> Vec3(point.x, value, point.z)
    Axis3D.Z -> Vec3(point.x, point.y, value)
  }
}
