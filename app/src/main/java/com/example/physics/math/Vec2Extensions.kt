package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Non-invasive algebra and `Vec2 ↔ Vec3` bridge extensions for the existing canonical
 * [com.example.physics.Vec2] data class.
 *
 * `com.example.physics.Vec2` itself is intentionally left unmodified to preserve binary/source
 * compatibility across `PhysicsEngine`, `Camera2D`, `SandboxCanvas`, and existing tests.
 */

operator fun Vec2.plus(other: Vec2): Vec2 = Vec2(x + other.x, y + other.y)

operator fun Vec2.minus(other: Vec2): Vec2 = Vec2(x - other.x, y - other.y)

/** Negates both components, canonicalizing `-0.0` to `+0.0` for consistent equality. */
operator fun Vec2.unaryMinus(): Vec2 = Vec2(
  MathTolerances.canonicalizeZero(-x),
  MathTolerances.canonicalizeZero(-y),
)

operator fun Vec2.times(scalar: Double): Vec2 = Vec2(x * scalar, y * scalar)

operator fun Double.times(vec: Vec2): Vec2 = vec * this

/** Direct 2D Euclidean dot product `x·x' + y·y'`. Subject to binary64 overflow/cancellation. */
fun Vec2.dot(other: Vec2): Double = x * other.x + y * other.y

/**
 * Signed scalar 2D cross product `x·y' - y·x'`, equal to the `+Z` component of
 * `Vec3(x, y, 0) × Vec3(x', y', 0)` in a right-handed frame.
 */
fun Vec2.cross2D(other: Vec2): Double = x * other.y - y * other.x

/**
 * Euclidean distance `hypot(x - other.x, y - other.y)`.
 *
 * Note: Component differences can overflow if operands have opposite signs near [Double.MAX_VALUE].
 */
fun Vec2.distanceTo(other: Vec2): Double = hypot(x - other.x, y - other.y)

/**
 * Returns the unit vector in the direction of `this`, or `null` if `this` is non-finite,
 * zero-length, or normalization produces a non-finite result.
 *
 * Scales by `max(|x|, |y|)` before squaring so extreme scales (`1e300`, `1e-200`,
 * [Double.MIN_NORMAL]) normalize accurately without intermediate overflow/underflow.
 */
fun Vec2.normalizedOrNull(): Vec2? {
  if (!isFinite()) return null
  val maxAbs = max(abs(x), abs(y))
  if (maxAbs == 0.0) return null
  val sx = x / maxAbs
  val sy = y / maxAbs
  val scaledNorm = sqrt(sx * sx + sy * sy)
  if (!scaledNorm.isFinite() || scaledNorm == 0.0) return null
  val result = Vec2(sx / scaledNorm, sy / scaledNorm)
  return if (result.isFinite()) result else null
}

/**
 * Returns the unsigned angle in radians `[0, π]` between `this` and [other], using
 * `atan2(|u × v|, u · v)` on unit-normalized vectors.
 *
 * Returns `null` if either vector is zero or non-finite, or if the result is non-finite.
 */
fun Vec2.angleBetweenOrNull(other: Vec2): Double? {
  val u = this.normalizedOrNull() ?: return null
  val v = other.normalizedOrNull() ?: return null
  val sinTerm = abs(u.cross2D(v))
  val cosTerm = u.dot(v)
  if (!sinTerm.isFinite() || !cosTerm.isFinite()) return null
  val angle = atan2(sinTerm, cosTerm)
  return if (angle.isFinite()) MathTolerances.canonicalizeZero(angle) else null
}

/**
 * Returns the vector projection of `this` onto [onto], or `null` if either vector is non-finite,
 * [onto] is zero-length, or scaling overflows.
 */
fun Vec2.projectOntoOrNull(onto: Vec2): Vec2? {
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
fun Vec2.rejectFromOrNull(onto: Vec2): Vec2? {
  val proj = projectOntoOrNull(onto) ?: return null
  val rej = this - proj
  return if (rej.isFinite()) rej else null
}

/** Embeds a 2D vector into right-handed 3D space as `(x, y, z)`. Defaults to the `xy`-plane. */
fun Vec2.toVec3(z: Double = 0.0): Vec3 = Vec3(x, y, z)

/** Projects a 3D vector orthogonally onto the `xy`-plane as `(x, y)`. */
fun Vec3.xy(): Vec2 = Vec2(x, y)
