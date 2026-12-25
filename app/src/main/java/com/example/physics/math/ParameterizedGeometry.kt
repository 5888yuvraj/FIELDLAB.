package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Explicit traversal orientation for parameterized curves over ascending `[tStart, tEnd]`. */
enum class CurveOrientation {
  FORWARD,
  REVERSED,
}

/** Explicit normal orientation for parameterized surfaces over ascending `[uStart, uEnd] × [vStart, vEnd]`. */
enum class SurfaceOrientation {
  POSITIVE_PARAMETER_NORMAL,
  NEGATIVE_PARAMETER_NORMAL,
}

/**
 * Validated parameterized 2D curve `r(t)` over finite ascending parameter bounds `[tStart, tEnd]`.
 *
 * Orientation is controlled exclusively via [orientation]; reversed bounds are rejected in `init`.
 * When [derivative] is omitted (`null`), interior tangents use Stage 2B-2 [FiniteDifference]
 * central stencils and points near `tStart`/`tEnd` use one-sided 2nd-order differences strictly
 * inside `[tStart, tEnd]`.
 */
class ParametricCurve2D(
  val tStart: Double,
  val tEnd: Double,
  val position: (Double) -> Vec2,
  val derivative: ((Double) -> Vec2)? = null,
  val orientation: CurveOrientation = CurveOrientation.FORWARD,
) {
  init {
    MathTolerances.requireFinite(tStart, "tStart")
    MathTolerances.requireFinite(tEnd, "tEnd")
    require(tStart <= tEnd) { "tStart must be <= tEnd, got [$tStart, $tEnd]" }
  }

  /** Evaluates Cartesian position `r(t)` (caller supplies `t ∈ [tStart, tEnd]`). */
  fun evaluatePosition(t: Double): Vec2 = position(t)

  /** Returns the oriented tangent `±r'(t)`, or `null` on non-finite evaluation or unusable finite-difference step. */
  fun evaluateTangentOrNull(
    t: Double,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Vec2? {
    if (!t.isFinite() || t < tStart || t > tEnd) return null
    val raw = if (derivative != null) {
      derivative.invoke(t)
    } else {
      val dx = boundedFirstDerivative({ s -> position(s).x }, t, tStart, tEnd, step, scheme) ?: return null
      val dy = boundedFirstDerivative({ s -> position(s).y }, t, tStart, tEnd, step, scheme) ?: return null
      Vec2(dx, dy)
    }
    if (!raw.isFinite()) return null
    val oriented = if (orientation == CurveOrientation.FORWARD) raw else -raw
    return if (oriented.isFinite()) oriented else null
  }

  /** Returns the unsigned speed `|r'(t)| >= 0`, independent of [orientation]. */
  fun evaluateSpeedOrNull(
    t: Double,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    val tangent = evaluateTangentOrNull(t, step, scheme) ?: return null
    val speed = tangent.magnitude()
    return if (speed.isFinite()) speed else null
  }

  /** Returns the oriented unit tangent, or `null` when degenerate (`|r'(t)| == 0`) or non-finite. */
  fun evaluateUnitTangentOrNull(
    t: Double,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Vec2? = evaluateTangentOrNull(t, step, scheme)?.normalizedOrNull()

  /** Returns a copy with flipped [CurveOrientation]. */
  fun reversed(): ParametricCurve2D = ParametricCurve2D(
    tStart = tStart,
    tEnd = tEnd,
    position = position,
    derivative = derivative,
    orientation = if (orientation == CurveOrientation.FORWARD) CurveOrientation.REVERSED else CurveOrientation.FORWARD,
  )
}

/**
 * Validated parameterized 3D curve `r(t)` over finite ascending parameter bounds `[tStart, tEnd]`.
 *
 * Orientation is controlled exclusively via [orientation]; reversed bounds are rejected in `init`.
 */
class ParametricCurve3D(
  val tStart: Double,
  val tEnd: Double,
  val position: (Double) -> Vec3,
  val derivative: ((Double) -> Vec3)? = null,
  val orientation: CurveOrientation = CurveOrientation.FORWARD,
) {
  init {
    MathTolerances.requireFinite(tStart, "tStart")
    MathTolerances.requireFinite(tEnd, "tEnd")
    require(tStart <= tEnd) { "tStart must be <= tEnd, got [$tStart, $tEnd]" }
  }

  fun evaluatePosition(t: Double): Vec3 = position(t)

  fun evaluateTangentOrNull(
    t: Double,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Vec3? {
    if (!t.isFinite() || t < tStart || t > tEnd) return null
    val raw = if (derivative != null) {
      derivative.invoke(t)
    } else {
      val dx = boundedFirstDerivative({ s -> position(s).x }, t, tStart, tEnd, step, scheme) ?: return null
      val dy = boundedFirstDerivative({ s -> position(s).y }, t, tStart, tEnd, step, scheme) ?: return null
      val dz = boundedFirstDerivative({ s -> position(s).z }, t, tStart, tEnd, step, scheme) ?: return null
      Vec3(dx, dy, dz)
    }
    if (!raw.isFinite()) return null
    val oriented = if (orientation == CurveOrientation.FORWARD) raw else -raw
    return if (oriented.isFinite()) oriented else null
  }

  fun evaluateSpeedOrNull(
    t: Double,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    val tangent = evaluateTangentOrNull(t, step, scheme) ?: return null
    val speed = tangent.magnitude()
    return if (speed.isFinite()) speed else null
  }

  fun evaluateUnitTangentOrNull(
    t: Double,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Vec3? = evaluateTangentOrNull(t, step, scheme)?.normalizedOrNull()

  fun reversed(): ParametricCurve3D = ParametricCurve3D(
    tStart = tStart,
    tEnd = tEnd,
    position = position,
    derivative = derivative,
    orientation = if (orientation == CurveOrientation.FORWARD) CurveOrientation.REVERSED else CurveOrientation.FORWARD,
  )
}

/**
 * Validated parameterized 3D surface `r(u, v)` over finite ascending bounds
 * `[uStart, uEnd] × [vStart, vEnd]`.
 *
 * Orientation is controlled exclusively via [orientation]:
 * - [SurfaceOrientation.POSITIVE_PARAMETER_NORMAL]: `+(r_u × r_v)`.
 * - [SurfaceOrientation.NEGATIVE_PARAMETER_NORMAL]: `-(r_u × r_v)`.
 */
class ParametricSurface3D(
  val uStart: Double,
  val uEnd: Double,
  val vStart: Double,
  val vEnd: Double,
  val position: (Double, Double) -> Vec3,
  val dU: ((Double, Double) -> Vec3)? = null,
  val dV: ((Double, Double) -> Vec3)? = null,
  val orientation: SurfaceOrientation = SurfaceOrientation.POSITIVE_PARAMETER_NORMAL,
) {
  init {
    MathTolerances.requireFinite(uStart, "uStart")
    MathTolerances.requireFinite(uEnd, "uEnd")
    MathTolerances.requireFinite(vStart, "vStart")
    MathTolerances.requireFinite(vEnd, "vEnd")
    require(uStart <= uEnd) { "uStart must be <= uEnd, got [$uStart, $uEnd]" }
    require(vStart <= vEnd) { "vStart must be <= vEnd, got [$vStart, $vEnd]" }
  }

  fun evaluatePosition(u: Double, v: Double): Vec3 = position(u, v)

  /** Returns the oriented area vector `±(r_u × r_v)`, or `null` on non-finite evaluation/unusable step. */
  fun evaluateAreaVectorOrNull(
    u: Double,
    v: Double,
    stepU: Double? = null,
    stepV: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Vec3? {
    if (!u.isFinite() || !v.isFinite() || u < uStart || u > uEnd || v < vStart || v > vEnd) return null
    val ru = if (dU != null) {
      dU.invoke(u, v)
    } else {
      val dx = boundedFirstDerivative({ s -> position(s, v).x }, u, uStart, uEnd, stepU, scheme) ?: return null
      val dy = boundedFirstDerivative({ s -> position(s, v).y }, u, uStart, uEnd, stepU, scheme) ?: return null
      val dz = boundedFirstDerivative({ s -> position(s, v).z }, u, uStart, uEnd, stepU, scheme) ?: return null
      Vec3(dx, dy, dz)
    }
    val rv = if (dV != null) {
      dV.invoke(u, v)
    } else {
      val dx = boundedFirstDerivative({ s -> position(u, s).x }, v, vStart, vEnd, stepV, scheme) ?: return null
      val dy = boundedFirstDerivative({ s -> position(u, s).y }, v, vStart, vEnd, stepV, scheme) ?: return null
      val dz = boundedFirstDerivative({ s -> position(u, s).z }, v, vStart, vEnd, stepV, scheme) ?: return null
      Vec3(dx, dy, dz)
    }
    if (!ru.isFinite() || !rv.isFinite()) return null
    val cross = ru.cross(rv)
    if (!cross.isFinite()) return null
    val oriented = if (orientation == SurfaceOrientation.POSITIVE_PARAMETER_NORMAL) cross else -cross
    return if (oriented.isFinite()) oriented else null
  }

  /** Returns the unsigned area density `|r_u × r_v| >= 0`, independent of [orientation]. */
  fun evaluateAreaDensityOrNull(
    u: Double,
    v: Double,
    stepU: Double? = null,
    stepV: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Double? {
    val areaVec = evaluateAreaVectorOrNull(u, v, stepU, stepV, scheme) ?: return null
    val density = areaVec.magnitude()
    return if (density.isFinite()) density else null
  }

  /** Returns the oriented unit normal, or `null` when degenerate (`|r_u × r_v| == 0`) or non-finite. */
  fun evaluateUnitNormalOrNull(
    u: Double,
    v: Double,
    stepU: Double? = null,
    stepV: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): Vec3? = evaluateAreaVectorOrNull(u, v, stepU, stepV, scheme)?.normalizedOrNull()

  fun reversed(): ParametricSurface3D = ParametricSurface3D(
    uStart = uStart,
    uEnd = uEnd,
    vStart = vStart,
    vEnd = vEnd,
    position = position,
    dU = dU,
    dV = dV,
    orientation = if (orientation == SurfaceOrientation.POSITIVE_PARAMETER_NORMAL) {
      SurfaceOrientation.NEGATIVE_PARAMETER_NORMAL
    } else {
      SurfaceOrientation.POSITIVE_PARAMETER_NORMAL
    },
  )
}

/** Validated axis-aligned 2D rectangle `[xMin, xMax] × [yMin, yMax]`. */
data class Box2D(
  val xMin: Double,
  val xMax: Double,
  val yMin: Double,
  val yMax: Double,
) {
  init {
    MathTolerances.requireFinite(xMin, "xMin")
    MathTolerances.requireFinite(xMax, "xMax")
    MathTolerances.requireFinite(yMin, "yMin")
    MathTolerances.requireFinite(yMax, "yMax")
    require(xMin <= xMax) { "xMin must be <= xMax, got [$xMin, $xMax]" }
    require(yMin <= yMax) { "yMin must be <= yMax, got [$yMin, $yMax]" }
  }

  /** Returns the 4 counterclockwise boundary edges (interior on the left) with exact analytic derivatives. */
  fun boundaryCurves(): List<ParametricCurve2D> = listOf(
    ParametricCurve2D(xMin, xMax, { x -> Vec2(x, yMin) }, { Vec2(1.0, 0.0) }),
    ParametricCurve2D(yMin, yMax, { y -> Vec2(xMax, y) }, { Vec2(0.0, 1.0) }),
    ParametricCurve2D(xMin, xMax, { x -> Vec2(xMax - (x - xMin), yMax) }, { Vec2(-1.0, 0.0) }),
    ParametricCurve2D(yMin, yMax, { y -> Vec2(xMin, yMax - (y - yMin)) }, { Vec2(0.0, -1.0) }),
  )
}

/** Validated closed 2D disk of finite non-negative [radius] centered at [center]. */
data class Disk2D(
  val center: Vec2,
  val radius: Double,
) {
  init {
    require(center.isFinite()) { "center must be finite, got $center" }
    MathTolerances.requireNonNegative(radius, "radius")
  }

  /** Returns the counterclockwise boundary circle `t ∈ [0, 2π]` with exact analytic derivative. */
  fun boundaryCurve(): ParametricCurve2D = ParametricCurve2D(
    tStart = 0.0,
    tEnd = MathTolerances.TWO_PI,
    position = { t -> Vec2(center.x + radius * cos(t), center.y + radius * sin(t)) },
    derivative = { t -> Vec2(-radius * sin(t), radius * cos(t)) },
    orientation = CurveOrientation.FORWARD,
  )
}

/** Validated axis-aligned 3D box `[xMin, xMax] × [yMin, yMax] × [zMin, zMax]`. */
data class Box3D(
  val xMin: Double,
  val xMax: Double,
  val yMin: Double,
  val yMax: Double,
  val zMin: Double,
  val zMax: Double,
) {
  init {
    MathTolerances.requireFinite(xMin, "xMin")
    MathTolerances.requireFinite(xMax, "xMax")
    MathTolerances.requireFinite(yMin, "yMin")
    MathTolerances.requireFinite(yMax, "yMax")
    MathTolerances.requireFinite(zMin, "zMin")
    MathTolerances.requireFinite(zMax, "zMax")
    require(xMin <= xMax) { "xMin must be <= xMax, got [$xMin, $xMax]" }
    require(yMin <= yMax) { "yMin must be <= yMax, got [$yMin, $yMax]" }
    require(zMin <= zMax) { "zMin must be <= zMax, got [$zMin, $zMax]" }
  }

  /** Returns all 6 outward-oriented faces (`+X, -X, +Y, -Y, +Z, -Z`) with exact analytic tangents. */
  fun outwardBoundarySurfaces(): List<ParametricSurface3D> = listOf(
    // +X: (0,1,0) × (0,0,1) = (+1,0,0)
    ParametricSurface3D(yMin, yMax, zMin, zMax, { y, z -> Vec3(xMax, y, z) }, { _, _ -> Vec3.UNIT_Y }, { _, _ -> Vec3.UNIT_Z }),
    // -X: (0,0,1) × (0,1,0) = (-1,0,0)
    ParametricSurface3D(zMin, zMax, yMin, yMax, { z, y -> Vec3(xMin, y, z) }, { _, _ -> Vec3.UNIT_Z }, { _, _ -> Vec3.UNIT_Y }),
    // +Y: (0,0,1) × (1,0,0) = (0,+1,0)
    ParametricSurface3D(zMin, zMax, xMin, xMax, { z, x -> Vec3(x, yMax, z) }, { _, _ -> Vec3.UNIT_Z }, { _, _ -> Vec3.UNIT_X }),
    // -Y: (1,0,0) × (0,0,1) = (0,-1,0)
    ParametricSurface3D(xMin, xMax, zMin, zMax, { x, z -> Vec3(x, yMin, z) }, { _, _ -> Vec3.UNIT_X }, { _, _ -> Vec3.UNIT_Z }),
    // +Z: (1,0,0) × (0,1,0) = (0,0,+1)
    ParametricSurface3D(xMin, xMax, yMin, yMax, { x, y -> Vec3(x, y, zMax) }, { _, _ -> Vec3.UNIT_X }, { _, _ -> Vec3.UNIT_Y }),
    // -Z: (0,1,0) × (1,0,0) = (0,0,-1)
    ParametricSurface3D(yMin, yMax, xMin, xMax, { y, x -> Vec3(x, y, zMin) }, { _, _ -> Vec3.UNIT_Y }, { _, _ -> Vec3.UNIT_X }),
  )
}

/** Validated closed 3D ball of finite non-negative [radius] centered at [center]. */
data class Ball3D(
  val center: Vec3,
  val radius: Double,
) {
  init {
    require(center.isFinite()) { "center must be finite, got $center" }
    MathTolerances.requireNonNegative(radius, "radius")
  }

  /**
   * Returns the outward-oriented ISO 80000-2 sphere boundary (`u = θ ∈ [0, π], v = φ ∈ [0, 2π]`).
   * Because `r_θ × r_φ = +R² sin(θ) ê_r`, [SurfaceOrientation.POSITIVE_PARAMETER_NORMAL] points outward.
   */
  fun outwardBoundarySurface(): ParametricSurface3D = ParametricSurface3D(
    uStart = 0.0,
    uEnd = PI,
    vStart = 0.0,
    vEnd = MathTolerances.TWO_PI,
    position = { theta, phi ->
      val sinT = if (theta == 0.0 || theta == PI) 0.0 else sin(theta)
      val cosT = if (theta == 0.0) 1.0 else if (theta == PI) -1.0 else cos(theta)
      val rho = radius * sinT
      Vec3(center.x + rho * cos(phi), center.y + rho * sin(phi), center.z + radius * cosT)
    },
    dU = { theta, phi ->
      val sinT = if (theta == 0.0 || theta == PI) 0.0 else sin(theta)
      val cosT = if (theta == 0.0) 1.0 else if (theta == PI) -1.0 else cos(theta)
      Vec3(radius * cosT * cos(phi), radius * cosT * sin(phi), -radius * sinT)
    },
    dV = { theta, phi ->
      val sinT = if (theta == 0.0 || theta == PI) 0.0 else sin(theta)
      val rho = radius * sinT
      Vec3(-rho * sin(phi), rho * cos(phi), 0.0)
    },
    orientation = SurfaceOrientation.POSITIVE_PARAMETER_NORMAL,
  )
}

/** Validated cylindrical volume box (`0 <= rhoMin <= rhoMax`, `0 <= phiMax - phiMin <= 2π`, `zMin <= zMax`). */
data class CylindricalBox(
  val rhoMin: Double,
  val rhoMax: Double,
  val phiMin: Double,
  val phiMax: Double,
  val zMin: Double,
  val zMax: Double,
) {
  init {
    MathTolerances.requireNonNegative(rhoMin, "rhoMin")
    MathTolerances.requireNonNegative(rhoMax, "rhoMax")
    MathTolerances.requireFinite(phiMin, "phiMin")
    MathTolerances.requireFinite(phiMax, "phiMax")
    MathTolerances.requireFinite(zMin, "zMin")
    MathTolerances.requireFinite(zMax, "zMax")
    require(rhoMin <= rhoMax) { "rhoMin must be <= rhoMax, got [$rhoMin, $rhoMax]" }
    require(phiMin <= phiMax) { "phiMin must be <= phiMax, got [$phiMin, $phiMax]" }
    require(phiMax - phiMin <= MathTolerances.TWO_PI) {
      "phi span must be <= 2π for single-cover cylindrical volume, got ${phiMax - phiMin}"
    }
    require(zMin <= zMax) { "zMin must be <= zMax, got [$zMin, $zMax]" }
  }
}

/** Validated ISO 80000-2 spherical volume box (`0 <= rMin <= rMax`, `0 <= thetaMin <= thetaMax <= π`, `0 <= phiMax - phiMin <= 2π`). */
data class SphericalBox(
  val rMin: Double,
  val rMax: Double,
  val thetaMin: Double,
  val thetaMax: Double,
  val phiMin: Double,
  val phiMax: Double,
) {
  init {
    MathTolerances.requireNonNegative(rMin, "rMin")
    MathTolerances.requireNonNegative(rMax, "rMax")
    require(MathTolerances.isValidPolarAngleRad(thetaMin)) {
      "thetaMin must be finite and in [0, π], got $thetaMin"
    }
    require(MathTolerances.isValidPolarAngleRad(thetaMax)) {
      "thetaMax must be finite and in [0, π], got $thetaMax"
    }
    MathTolerances.requireFinite(phiMin, "phiMin")
    MathTolerances.requireFinite(phiMax, "phiMax")
    require(rMin <= rMax) { "rMin must be <= rMax, got [$rMin, $rMax]" }
    require(thetaMin <= thetaMax) { "thetaMin must be <= thetaMax, got [$thetaMin, $thetaMax]" }
    require(phiMin <= phiMax) { "phiMin must be <= phiMax, got [$phiMin, $phiMax]" }
    require(phiMax - phiMin <= MathTolerances.TWO_PI) {
      "phi span must be <= 2π for single-cover spherical volume, got ${phiMax - phiMin}"
    }
  }
}

/**
 * Evaluates a first derivative strictly inside `[lo, hi]`:
 * - Uses Stage 2B-2 [FiniteDifference.firstDerivative] when the central stencil fits in `[lo, hi]`.
 * - Falls back to a one-sided 2nd-order forward or backward difference (`O(h²)`) near endpoints
 *   when the central stencil would leave `[lo, hi]`.
 */
private fun boundedFirstDerivative(
  f: (Double) -> Double,
  t: Double,
  lo: Double,
  hi: Double,
  explicitStep: Double?,
  scheme: DerivativeScheme,
): Double? {
  if (lo == hi) return null
  val h = FiniteDifference.resolveFirstStep(t, explicitStep, scheme) ?: return null
  val reach = scheme.stencilRadius() * h
  if (reach.isFinite() && t - reach >= lo && t + reach <= hi) {
    return FiniteDifference.firstDerivative(f, t, h, scheme)
  }
  val twoH = 2.0 * h
  if (!twoH.isFinite() || twoH <= h) return null
  val result = when {
    t + twoH <= hi && t + h != t && t + twoH != t + h -> {
      val f0 = f(t)
      val f1 = f(t + h)
      val f2 = f(t + twoH)
      if (!f0.isFinite() || !f1.isFinite() || !f2.isFinite()) return null
      ((-3.0 * f0 + 4.0 * f1 - f2) / h) * 0.5
    }
    t - twoH >= lo && t - h != t && t - twoH != t - h -> {
      val f0 = f(t)
      val f1 = f(t - h)
      val f2 = f(t - twoH)
      if (!f0.isFinite() || !f1.isFinite() || !f2.isFinite()) return null
      ((3.0 * f0 - 4.0 * f1 + f2) / h) * 0.5
    }
    else -> return null
  }
  return if (result.isFinite()) MathTolerances.canonicalizeZero(result) else null
}
