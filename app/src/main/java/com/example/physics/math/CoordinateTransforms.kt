package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Pure-Kotlin coordinate conversions, scale factors, and Jacobian magnitudes between right-handed
 * Cartesian, polar, cylindrical, and ISO 80000-2 spherical coordinate systems.
 *
 * All angular inputs and outputs are strictly in radians.
 * Inverse conversions preserve exact coordinate singularities via sealed result types rather than
 * inventing arbitrary angles at the origin or along the polar/z-axis.
 * Unrepresentable overflowed outputs throw [IllegalArgumentException] rather than silently
 * returning `Infinity` or `0.0`.
 */
object CoordinateTransforms {

  /** Converts validated polar `(r, θ)` to Cartesian `(x, y)`. */
  fun polarToCartesian(coord: PolarCoord): Vec2 {
    if (coord.r == 0.0) return Vec2(0.0, 0.0)
    val x = MathTolerances.canonicalizeZero(coord.r * cos(coord.thetaRad))
    val y = MathTolerances.canonicalizeZero(coord.r * sin(coord.thetaRad))
    val result = Vec2(x, y)
    require(result.isFinite()) { "polarToCartesian overflowed for $coord" }
    return result
  }

  /**
   * Converts finite Cartesian `(x, y)` to polar coordinates, returning
   * [PolarConversionResult.Origin] when `x == 0.0 && y == 0.0`.
   */
  fun cartesianToPolar(point: Vec2): PolarConversionResult {
    require(point.isFinite()) { "point must be finite, got $point" }
    val x = MathTolerances.canonicalizeZero(point.x)
    val y = MathTolerances.canonicalizeZero(point.y)
    if (x == 0.0 && y == 0.0) return PolarConversionResult.Origin
    val r = hypot(x, y)
    require(r.isFinite() && r > 0.0) {
      "polar radius is not representable (> 0, finite) for $point (got $r)"
    }
    val theta = MathTolerances.normalizeAzimuthRad(atan2(y, x))
    return PolarConversionResult.Defined(PolarCoord(r = r, thetaRad = theta))
  }

  /** Converts validated cylindrical `(ρ, φ, z)` to Cartesian `(x, y, z)`. */
  fun cylindricalToCartesian(coord: CylindricalCoord): Vec3 {
    val z = MathTolerances.canonicalizeZero(coord.z)
    if (coord.rho == 0.0) return Vec3(0.0, 0.0, z)
    val x = MathTolerances.canonicalizeZero(coord.rho * cos(coord.phiRad))
    val y = MathTolerances.canonicalizeZero(coord.rho * sin(coord.phiRad))
    val result = Vec3(x, y, z)
    require(result.isFinite()) { "cylindricalToCartesian overflowed for $coord" }
    return result
  }

  /**
   * Converts finite Cartesian `(x, y, z)` to cylindrical coordinates, returning
   * [CylindricalConversionResult.OnZAxis] when `x == 0.0 && y == 0.0`.
   */
  fun cartesianToCylindrical(point: Vec3): CylindricalConversionResult {
    require(point.isFinite()) { "point must be finite, got $point" }
    val x = MathTolerances.canonicalizeZero(point.x)
    val y = MathTolerances.canonicalizeZero(point.y)
    val z = MathTolerances.canonicalizeZero(point.z)
    if (x == 0.0 && y == 0.0) return CylindricalConversionResult.OnZAxis(z = z)
    val rho = hypot(x, y)
    require(rho.isFinite() && rho > 0.0) {
      "cylindrical radius rho is not representable (> 0, finite) for $point (got $rho)"
    }
    val phi = MathTolerances.normalizeAzimuthRad(atan2(y, x))
    return CylindricalConversionResult.Defined(CylindricalCoord(rho = rho, phiRad = phi, z = z))
  }

  /**
   * Converts validated ISO 80000-2 spherical `(r, θ, φ)` to Cartesian `(x, y, z)`.
   *
   * Handles exact poles (`θ == 0.0` and `θ == π`) explicitly so IEEE-754 `sin(Math.PI)` does
   * not place a pole slightly off the `z`-axis.
   */
  fun sphericalToCartesian(coord: SphericalCoord): Vec3 {
    if (coord.r == 0.0) return Vec3.ZERO
    val sinTheta: Double
    val cosTheta: Double
    when (coord.thetaRad) {
      0.0 -> {
        sinTheta = 0.0
        cosTheta = 1.0
      }
      PI -> {
        sinTheta = 0.0
        cosTheta = -1.0
      }
      else -> {
        sinTheta = sin(coord.thetaRad)
        cosTheta = cos(coord.thetaRad)
      }
    }
    val rho = coord.r * sinTheta
    val x = MathTolerances.canonicalizeZero(rho * cos(coord.phiRad))
    val y = MathTolerances.canonicalizeZero(rho * sin(coord.phiRad))
    val z = MathTolerances.canonicalizeZero(coord.r * cosTheta)
    val result = Vec3(x, y, z)
    require(result.isFinite()) { "sphericalToCartesian overflowed for $coord" }
    return result
  }

  /**
   * Converts finite Cartesian `(x, y, z)` to ISO 80000-2 spherical coordinates.
   *
   * Uses overflow-resistant `Vec3.magnitude()` for `r` and `atan2(ρ, z)` (not `acos(z / r)`)
   * for `θ`, preserving accuracy near both poles and the equator.
   * Explicitly returns [SphericalConversionResult.Origin] at `(0, 0, 0)` and
   * [SphericalConversionResult.OnPolarAxis] when `x == 0.0 && y == 0.0 && z != 0.0`.
   */
  fun cartesianToSpherical(point: Vec3): SphericalConversionResult {
    require(point.isFinite()) { "point must be finite, got $point" }
    val x = MathTolerances.canonicalizeZero(point.x)
    val y = MathTolerances.canonicalizeZero(point.y)
    val z = MathTolerances.canonicalizeZero(point.z)
    if (x == 0.0 && y == 0.0 && z == 0.0) return SphericalConversionResult.Origin

    val rho = hypot(x, y)
    val r = Vec3(x, y, z).magnitude()
    require(rho.isFinite() && r.isFinite() && r > 0.0) {
      "spherical radius is not representable (> 0, finite) for $point (rho=$rho, r=$r)"
    }

    if (rho == 0.0) {
      val thetaPole = if (z > 0.0) 0.0 else PI
      return SphericalConversionResult.OnPolarAxis(r = r, thetaRad = thetaPole)
    }

    val theta = MathTolerances.canonicalizeZero(atan2(rho, z))
    val phi = MathTolerances.normalizeAzimuthRad(atan2(y, x))
    return SphericalConversionResult.Defined(SphericalCoord(r = r, thetaRad = theta, phiRad = phi))
  }

  /** Polar scale factors `(h_r = 1, h_θ = r)` and Jacobian magnitude `|J| = r`. */
  fun polarScaleFactors(r: Double): PolarScaleFactors {
    MathTolerances.requireNonNegative(r, "r")
    val cleanR = MathTolerances.canonicalizeZero(r)
    return PolarScaleFactors(
      hR = 1.0,
      hTheta = cleanR,
      jacobianMagnitude = cleanR,
      isSingular = cleanR == 0.0,
    )
  }

  fun polarScaleFactors(coord: PolarCoord): PolarScaleFactors = polarScaleFactors(coord.r)

  /** Cylindrical scale factors `(h_ρ = 1, h_φ = ρ, h_z = 1)` and Jacobian magnitude `|J| = ρ`. */
  fun cylindricalScaleFactors(rho: Double): CylindricalScaleFactors {
    MathTolerances.requireNonNegative(rho, "rho")
    val cleanRho = MathTolerances.canonicalizeZero(rho)
    return CylindricalScaleFactors(
      hRho = 1.0,
      hPhi = cleanRho,
      hZ = 1.0,
      jacobianMagnitude = cleanRho,
      isSingular = cleanRho == 0.0,
    )
  }

  fun cylindricalScaleFactors(coord: CylindricalCoord): CylindricalScaleFactors =
    cylindricalScaleFactors(coord.rho)

  /**
   * ISO 80000-2 spherical scale factors `(h_r = 1, h_θ = r, h_φ = r sin θ)` and non-negative
   * Jacobian magnitude `|J| = r² sin θ`.
   *
   * Evaluates `|J|` as `h_φ * r` to avoid premature overflow of `r²` when `sin(θ)` is small,
   * and throws [IllegalArgumentException] if the resulting Jacobian overflows [Double].
   * Exact poles (`θ == 0.0` or `θ == π`) produce exact `0.0` and `isSingular = true`.
   */
  fun sphericalScaleFactors(r: Double, thetaRad: Double): SphericalScaleFactors {
    MathTolerances.requireNonNegative(r, "r")
    require(MathTolerances.isValidPolarAngleRad(thetaRad)) {
      "thetaRad must be finite and in [0, π], got $thetaRad"
    }
    val cleanR = MathTolerances.canonicalizeZero(r)
    val sinTheta = if (thetaRad == 0.0 || thetaRad == PI) 0.0 else max(0.0, sin(thetaRad))
    val hPhi = MathTolerances.canonicalizeZero(cleanR * sinTheta)
    val jacobian = MathTolerances.canonicalizeZero(hPhi * cleanR)
    require(hPhi.isFinite() && jacobian.isFinite()) {
      "spherical scale factors/Jacobian overflowed for r=$r, thetaRad=$thetaRad"
    }
    return SphericalScaleFactors(
      hR = 1.0,
      hTheta = cleanR,
      hPhi = hPhi,
      jacobianMagnitude = jacobian,
      isSingular = cleanR == 0.0 || sinTheta == 0.0,
    )
  }

  fun sphericalScaleFactors(coord: SphericalCoord): SphericalScaleFactors =
    sphericalScaleFactors(coord.r, coord.thetaRad)
}
