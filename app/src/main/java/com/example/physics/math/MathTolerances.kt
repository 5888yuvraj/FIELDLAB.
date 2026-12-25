package com.example.physics.math

import kotlin.math.IEEErem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure-Kotlin numerical tolerances, validation helpers, and angle-unit utilities shared by
 * FIELDLAB's mathematical physics foundations.
 *
 * Design rules:
 * - Zero Android, Compose, or engine dependencies.
 * - Zero global mutable numerical configuration.
 * - Separate named tolerances by physical/numerical purpose rather than reusing one universal
 *   epsilon across unrelated checks.
 * - Never silently interpret an arbitrary [Double] as degrees: all trigonometric and angular
 *   model parameters use radians unless converted explicitly via [degreesToRadians].
 */
object MathTolerances {
  /** IEEE-754 binary64 machine epsilon (`2^-52`). */
  const val MACHINE_EPSILON_DOUBLE: Double = 2.220446049250313e-16

  /** Smallest positive normal IEEE-754 binary64 value. */
  const val MIN_NORMAL_DOUBLE: Double = 2.2250738585072014e-308

  /** Full circle in radians (`2π rad`). */
  const val TWO_PI: Double = 2.0 * PI

  /** Conversion factor from degrees to radians (`rad/deg`). */
  const val RADIANS_PER_DEGREE: Double = PI / 180.0

  /** Conversion factor from radians to degrees (`deg/rad`). */
  const val DEGREES_PER_RADIAN: Double = 180.0 / PI

  /** Default dimensionless relative tolerance for analytical floating-point comparisons. */
  const val DEFAULT_RELATIVE_TOLERANCE: Double = 1e-12

  /**
   * Default absolute tolerance (`rad`) for angular comparisons when values are near zero or `π`.
   * Not intended for coordinate singularity classification unless passed explicitly.
   */
  const val DEFAULT_ANGLE_ABS_TOLERANCE_RAD: Double = 1e-12

  /**
   * Default dimensionless tolerance on `|a · b| / (|a| |b|)` when checking approximate
   * orthogonality of unit-scaled vectors.
   */
  const val DEFAULT_ORTHOGONALITY_TOLERANCE: Double = 1e-12

  /**
   * Default dimensionless tolerance on `|a × b| / (|a| |b|)` when checking approximate
   * collinearity of unit-scaled vectors.
   */
  const val DEFAULT_COLLINEARITY_TOLERANCE: Double = 1e-12

  /**
   * Default absolute tolerance for opt-in approximate zero checks on unit-scale quantities.
   * Never used silently to discard small valid nonzero physical values.
   */
  const val DEFAULT_APPROX_ZERO_TOLERANCE: Double = 1e-15

  /** Explicit angular unit tag for callers carrying unit metadata alongside values. */
  enum class AngleUnit {
    RADIANS,
    DEGREES,
  }

  /** Rejects `NaN` and `±Infinity` with [IllegalArgumentException]. */
  fun requireFinite(value: Double, name: String): Double {
    require(value.isFinite()) { "$name must be finite, got $value" }
    return value
  }

  /** Rejects non-finite and non-positive (`<= 0.0`) values with [IllegalArgumentException]. */
  fun requirePositive(value: Double, name: String): Double {
    require(value.isFinite() && value > 0.0) { "$name must be finite and > 0, got $value" }
    return value
  }

  /** Rejects non-finite and negative (`< 0.0`) values with [IllegalArgumentException]. */
  fun requireNonNegative(value: Double, name: String): Double {
    require(value.isFinite() && value >= 0.0) { "$name must be finite and >= 0, got $value" }
    return value
  }

  /** Rejects non-finite values or values outside the closed interval `[min, max]`. */
  fun requireInClosedRange(value: Double, min: Double, max: Double, name: String): Double {
    require(min.isFinite() && max.isFinite() && min <= max) {
      "Invalid closed range [$min, $max] for $name"
    }
    require(value.isFinite() && value in min..max) {
      "$name must be finite and in [$min, $max], got $value"
    }
    return value
  }

  /** Canonicalizes IEEE-754 negative zero (`-0.0`) to `+0.0`. */
  fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value

  /** Explicitly converts an angle in degrees to radians. Rejects non-finite input. */
  fun degreesToRadians(degrees: Double): Double {
    requireFinite(degrees, "degrees")
    val rad = degrees * RADIANS_PER_DEGREE
    return canonicalizeZero(rad)
  }

  /** Explicitly converts an angle in radians to degrees. Rejects non-finite input. */
  fun radiansToDegrees(radians: Double): Double {
    requireFinite(radians, "radians")
    val deg = radians * DEGREES_PER_RADIAN
    require(deg.isFinite()) { "degrees conversion overflowed for radians=$radians" }
    return canonicalizeZero(deg)
  }

  /**
   * Normalizes a finite angle in radians into the canonical half-open azimuth interval `(-π, π]`.
   *
   * Uses IEEE-754 remainder reduction (`IEEErem`), so arbitrarily large finite angles remain
   * bounded and `-π` wraps deterministically to `+π`, while `-0.0` canonicalizes to `+0.0`.
   */
  fun normalizeAzimuthRad(angleRad: Double): Double {
    requireFinite(angleRad, "angleRad")
    var rem = angleRad.IEEErem(TWO_PI)
    if (rem <= -PI) {
      rem = PI
    } else if (rem > PI) {
      rem -= TWO_PI
    }
    if (rem == -PI) rem = PI
    return canonicalizeZero(rem)
  }

  /**
   * Normalizes a finite angle in radians into the canonical half-open interval `[0, 2π)`.
   *
   * Handles negative values, exact multiples of `2π`, `-0.0`, and tiny negative values such as
   * `-1e-17` (where `-1e-17 + 2π` rounds to `2π`, which wraps cleanly back to `0.0`).
   */
  fun normalizeAngleZeroToTwoPiRad(angleRad: Double): Double {
    requireFinite(angleRad, "angleRad")
    var rem = angleRad.IEEErem(TWO_PI)
    if (rem < 0.0) rem += TWO_PI
    if (rem >= TWO_PI) rem = 0.0
    return canonicalizeZero(rem)
  }

  /** Returns `true` iff [thetaRad] is finite and inside the ISO 80000-2 polar domain `[0, π]`. */
  fun isValidPolarAngleRad(thetaRad: Double): Boolean = thetaRad.isFinite() && thetaRad in 0.0..PI

  /** Returns `true` iff [phiRad] is finite and inside the canonical azimuth domain `(-π, π]`. */
  fun isValidAzimuthRad(phiRad: Double): Boolean = phiRad.isFinite() && phiRad > -PI && phiRad <= PI

  /**
   * Scale-aware equality check: `|a - b| <= max(absTol, relTol * max(|a|, |b|))`.
   *
   * Returns `false` if [a] or [b] is non-finite. Throws [IllegalArgumentException] if either
   * tolerance is non-finite or negative.
   */
  fun isApproxEqual(
    a: Double,
    b: Double,
    absTol: Double = DEFAULT_APPROX_ZERO_TOLERANCE,
    relTol: Double = DEFAULT_RELATIVE_TOLERANCE,
  ): Boolean {
    requireNonNegative(absTol, "absTol")
    requireNonNegative(relTol, "relTol")
    if (!a.isFinite() || !b.isFinite()) return false
    val diff = abs(a - b)
    if (!diff.isFinite()) return false
    val scale = max(abs(a), abs(b))
    val tol = max(absTol, relTol * scale)
    return diff <= tol
  }
}
