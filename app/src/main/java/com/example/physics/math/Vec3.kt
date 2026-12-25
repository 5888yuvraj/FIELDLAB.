package com.example.physics.math

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Immutable 3D vector in a right-handed Cartesian frame (`+X × +Y = +Z`).
 *
 * Numerical behavior & limitations:
 * - [magnitude] and [normalizedOrNull] scale by `max(|x|, |y|, |z|)` to avoid unnecessary
 *   intermediate overflow (e.g. `1e300`) and underflow (e.g. `1e-200`). If the true mathematical
 *   magnitude itself exceeds [Double.MAX_VALUE], [magnitude] returns [Double.POSITIVE_INFINITY].
 * - [magnitudeSquared], [dot], [cross], and [scalarTriple] perform direct binary64 arithmetic
 *   and are **not** overflow-safe or cancellation-free when intermediate products exceed `Double`
 *   range or nearly cancel.
 * - [angleBetweenOrNull] normalizes both operands before evaluating `atan2(|u × v|, u · v)`,
 *   preserving accuracy near `0`, `π/2`, and `π` across wide component scales.
 * - [projectOntoOrNull] and [rejectFromOrNull] project onto a unit direction to avoid squaring
 *   extreme norms.
 * - Undefined operations (zero denominators, non-finite inputs, unrepresentable overflowed
 *   outputs) return `null` from `*OrNull` methods rather than silently substituting zero.
 */
data class Vec3(
  val x: Double,
  val y: Double,
  val z: Double,
) {
  /** Returns `true` iff all three components are finite (`!NaN` and `!Infinite`). */
  fun isFinite(): Boolean = x.isFinite() && y.isFinite() && z.isFinite()

  operator fun plus(other: Vec3): Vec3 =
    Vec3(x + other.x, y + other.y, z + other.z)

  operator fun minus(other: Vec3): Vec3 =
    Vec3(x - other.x, y - other.y, z - other.z)

  /** Negates all three components, canonicalizing `-0.0` to `+0.0` for consistent equality. */
  operator fun unaryMinus(): Vec3 = Vec3(
    MathTolerances.canonicalizeZero(-x),
    MathTolerances.canonicalizeZero(-y),
    MathTolerances.canonicalizeZero(-z),
  )

  operator fun times(scalar: Double): Vec3 =
    Vec3(x * scalar, y * scalar, z * scalar)

  /**
   * Divides every component by [scalar], rejecting non-finite or zero divisors with
   * [IllegalArgumentException]. Use [dividedByOrNull] for nullable overflow-checked division.
   */
  operator fun div(scalar: Double): Vec3 {
    require(scalar.isFinite() && scalar != 0.0) {
      "scalar divisor must be finite and non-zero, got $scalar"
    }
    return Vec3(x / scalar, y / scalar, z / scalar)
  }

  /**
   * Returns `this / scalar`, or `null` if either operand is non-finite, [scalar] is zero, or
   * any resulting component overflows to non-finite.
   */
  fun dividedByOrNull(scalar: Double): Vec3? {
    if (!isFinite() || !scalar.isFinite() || scalar == 0.0) return null
    val result = Vec3(x / scalar, y / scalar, z / scalar)
    return if (result.isFinite()) result else null
  }

  /**
   * Direct squared Euclidean norm `x² + y² + z²`.
   *
   * **Warning:** Not overflow-safe or underflow-safe when the true square lies outside
   * representable binary64 range (e.g. `1e200` overflows to `Infinity`, `1e-200` underflows to `0`).
   */
  fun magnitudeSquared(): Double = x * x + y * y + z * z

  /**
   * Overflow- and underflow-resistant Euclidean norm `sqrt(x² + y² + z²)`.
   *
   * Returns [Double.NaN] if any component is non-finite. Returns [Double.POSITIVE_INFINITY]
   * when the true mathematical magnitude exceeds [Double.MAX_VALUE].
   */
  fun magnitude(): Double {
    if (!isFinite()) return Double.NaN
    val maxAbs = max(abs(x), max(abs(y), abs(z)))
    if (maxAbs == 0.0) return 0.0
    val sx = x / maxAbs
    val sy = y / maxAbs
    val sz = z / maxAbs
    return maxAbs * sqrt(sx * sx + sy * sy + sz * sz)
  }

  /**
   * Direct Euclidean dot product `x·x' + y·y' + z·z'`.
   *
   * Subject to standard binary64 overflow, underflow, and catastrophic cancellation when
   * large opposing terms nearly cancel.
   */
  fun dot(other: Vec3): Double = x * other.x + y * other.y + z * other.z

  /**
   * Right-handed 3D cross product `this × other`.
   *
   * Subject to standard binary64 overflow, underflow, and catastrophic cancellation for
   * nearly collinear operands.
   */
  fun cross(other: Vec3): Vec3 = Vec3(
    x = y * other.z - z * other.y,
    y = z * other.x - x * other.z,
    z = x * other.y - y * other.x,
  )

  /**
   * Euclidean distance `|this - other|` using scaled [magnitude] on the component differences.
   *
   * Note: Individual differences (`x - other.x`, etc.) can still overflow if components have
   * opposite signs near [Double.MAX_VALUE].
   */
  fun distanceTo(other: Vec3): Double = (this - other).magnitude()

  /**
   * Returns the unit vector in the direction of `this`, or `null` if `this` is non-finite,
   * the zero vector, or normalization produces a non-finite result.
   *
   * Scales by `max(|x|, |y|, |z|)` before squaring, preserving accuracy for extreme scales
   * such as `1e300`, `1e-200`, and [Double.MIN_NORMAL].
   */
  fun normalizedOrNull(): Vec3? {
    if (!isFinite()) return null
    val maxAbs = max(abs(x), max(abs(y), abs(z)))
    if (maxAbs == 0.0) return null
    val sx = x / maxAbs
    val sy = y / maxAbs
    val sz = z / maxAbs
    val scaledNorm = sqrt(sx * sx + sy * sy + sz * sz)
    if (!scaledNorm.isFinite() || scaledNorm == 0.0) return null
    val result = Vec3(sx / scaledNorm, sy / scaledNorm, sz / scaledNorm)
    return if (result.isFinite()) result else null
  }

  /**
   * Returns the angle between `this` and [other] in radians in `[0, π]`, using
   * `atan2(|u × v|, u · v)` on unit-normalized vectors for accuracy near `0` and `π`.
   *
   * Returns `null` if either vector is zero or non-finite, or if the result is non-finite.
   */
  fun angleBetweenOrNull(other: Vec3): Double? {
    val u = this.normalizedOrNull() ?: return null
    val v = other.normalizedOrNull() ?: return null
    val sinTerm = u.cross(v).magnitude()
    val cosTerm = u.dot(v)
    if (!sinTerm.isFinite() || !cosTerm.isFinite()) return null
    val angle = atan2(sinTerm, cosTerm)
    return if (angle.isFinite()) MathTolerances.canonicalizeZero(angle) else null
  }

  /**
   * Returns the vector projection of `this` onto [onto], or `null` if either vector is non-finite,
   * [onto] is the zero vector, or intermediate/final scaling overflows.
   */
  fun projectOntoOrNull(onto: Vec3): Vec3? {
    if (!isFinite()) return null
    val unit = onto.normalizedOrNull() ?: return null
    val scalarProjection = this.dot(unit)
    if (!scalarProjection.isFinite()) return null
    val projected = unit * scalarProjection
    return if (projected.isFinite()) projected else null
  }

  /**
   * Returns the orthogonal rejection `this - proj_onto(this)`, or `null` if projection is
   * undefined or subtraction produces a non-finite result.
   */
  fun rejectFromOrNull(onto: Vec3): Vec3? {
    val proj = projectOntoOrNull(onto) ?: return null
    val rej = this - proj
    return if (rej.isFinite()) rej else null
  }

  /**
   * Scalar triple product `this · (b × c)` representing the signed volume of the spanned
   * parallelepiped.
   *
   * Subject to standard binary64 overflow, underflow, and cancellation.
   */
  fun scalarTriple(b: Vec3, c: Vec3): Double = this.dot(b.cross(c))

  companion object {
    val ZERO = Vec3(0.0, 0.0, 0.0)
    val UNIT_X = Vec3(1.0, 0.0, 0.0)
    val UNIT_Y = Vec3(0.0, 1.0, 0.0)
    val UNIT_Z = Vec3(0.0, 0.0, 1.0)
  }
}

/** Left scalar multiplication `scalar * vec`. */
operator fun Double.times(vec: Vec3): Vec3 = vec * this
