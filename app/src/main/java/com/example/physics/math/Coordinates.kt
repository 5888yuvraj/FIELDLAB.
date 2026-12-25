package com.example.physics.math

import kotlin.math.PI

/**
 * Validated immutable polar coordinate `(r, θ)` in a right-handed 2D plane.
 *
 * Conventions:
 * - [r] `>= 0.0` (radial distance from origin; finite).
 * - [thetaRad] in `(-π, π]` measured counterclockwise from `+X` toward `+Y` (radians).
 * - Mapping: `x = r cos(θ)`, `y = r sin(θ)`.
 *
 * No silent clamping is performed: negative radii, non-finite values, or angles outside
 * `(-π, π]` throw [IllegalArgumentException]. For inverse conversions from Cartesian points,
 * [PolarConversionResult] explicitly distinguishes the origin singularity from defined angles.
 */
data class PolarCoord(
  val r: Double,
  val thetaRad: Double,
) {
  init {
    MathTolerances.requireNonNegative(r, "r")
    require(MathTolerances.isValidAzimuthRad(thetaRad)) {
      "thetaRad must be finite and in (-π, π], got $thetaRad"
    }
  }
}

/**
 * Validated immutable cylindrical coordinate `(ρ, φ, z)` in right-handed 3D space.
 *
 * Conventions:
 * - [rho] `>= 0.0` (distance from the `z`-axis; finite).
 * - [phiRad] in `(-π, π]` measured from `+X` toward `+Y` (radians).
 * - [z] unrestricted finite axial coordinate.
 * - Mapping: `x = ρ cos(φ)`, `y = ρ sin(φ)`, `z = z`.
 *
 * No silent clamping is performed. Inverse conversions return [CylindricalConversionResult]
 * so points on the `z`-axis (`ρ == 0`) explicitly mark azimuth undefined.
 */
data class CylindricalCoord(
  val rho: Double,
  val phiRad: Double,
  val z: Double,
) {
  init {
    MathTolerances.requireNonNegative(rho, "rho")
    require(MathTolerances.isValidAzimuthRad(phiRad)) {
      "phiRad must be finite and in (-π, π], got $phiRad"
    }
    MathTolerances.requireFinite(z, "z")
  }
}

/**
 * Validated immutable spherical coordinate `(r, θ, φ)` using the ISO 80000-2 physics convention
 * in right-handed 3D space.
 *
 * Conventions:
 * - [r] `>= 0.0` (radial distance from origin; finite).
 * - [thetaRad] in `[0, π]` (polar/inclination angle measured from `+Z` toward the `xy`-plane).
 * - [phiRad] in `(-π, π]` (azimuthal angle measured from `+X` toward `+Y`).
 * - Mapping: `x = r sin(θ) cos(φ)`, `y = r sin(θ) sin(φ)`, `z = r cos(θ)`.
 *
 * No silent clamping is performed. Inverse conversions return [SphericalConversionResult] so
 * origin (`r == 0`) and polar-axis (`ρ == 0, r > 0`) singularities cannot be mistaken for
 * defined coordinate angles.
 */
data class SphericalCoord(
  val r: Double,
  val thetaRad: Double,
  val phiRad: Double,
) {
  init {
    MathTolerances.requireNonNegative(r, "r")
    require(MathTolerances.isValidPolarAngleRad(thetaRad)) {
      "thetaRad must be finite and in [0, π], got $thetaRad"
    }
    require(MathTolerances.isValidAzimuthRad(phiRad)) {
      "phiRad must be finite and in (-π, π], got $phiRad"
    }
  }
}

/** Result of converting a valid finite 2D Cartesian point into polar coordinates. */
sealed interface PolarConversionResult {
  /** Strictly positive radius (`r > 0`) with a uniquely defined angle `θ ∈ (-π, π]`. */
  data class Defined(val coord: PolarCoord) : PolarConversionResult

  /** Physical origin `(0, 0)`: valid position, but polar angle `θ` is undefined. */
  data object Origin : PolarConversionResult
}

/** Result of converting a valid finite 3D Cartesian point into cylindrical coordinates. */
sealed interface CylindricalConversionResult {
  /** Strictly positive axial radius (`ρ > 0`) with uniquely defined azimuth `φ ∈ (-π, π]`. */
  data class Defined(val coord: CylindricalCoord) : CylindricalConversionResult

  /** Physical point `(0, 0, z)` on the `z`-axis: valid position, but azimuth `φ` is undefined. */
  data class OnZAxis(val z: Double) : CylindricalConversionResult {
    init {
      MathTolerances.requireFinite(z, "z")
    }
  }
}

/** Result of converting a valid finite 3D Cartesian point into ISO 80000-2 spherical coordinates. */
sealed interface SphericalConversionResult {
  /** Non-singular point (`r > 0` and `ρ > 0`): both `θ ∈ (0, π)` and `φ ∈ (-π, π]` are defined. */
  data class Defined(val coord: SphericalCoord) : SphericalConversionResult

  /** Physical origin `(0, 0, 0)`: valid position, but both `θ` and `φ` are undefined. */
  data object Origin : SphericalConversionResult

  /**
   * Physical point `(0, 0, ±r)` on the polar axis (`r > 0, x = y = 0`).
   * Polar angle [thetaRad] is defined (`0.0` at `+Z` north pole, `π` at `-Z` south pole),
   * while azimuthal angle `φ` is undefined.
   */
  data class OnPolarAxis(val r: Double, val thetaRad: Double) : SphericalConversionResult {
    init {
      MathTolerances.requirePositive(r, "r")
      require(thetaRad == 0.0 || thetaRad == PI) {
        "OnPolarAxis thetaRad must be exactly 0.0 (+Z) or π (-Z), got $thetaRad"
      }
    }
  }
}

/** Orthogonal scale factors `(h_r, h_θ)` and Jacobian magnitude `|J| = r` for polar coordinates. */
data class PolarScaleFactors(
  val hR: Double,
  val hTheta: Double,
  val jacobianMagnitude: Double,
  val isSingular: Boolean,
)

/** Orthogonal scale factors `(h_ρ, h_φ, h_z)` and Jacobian magnitude `|J| = ρ` for cylindrical coordinates. */
data class CylindricalScaleFactors(
  val hRho: Double,
  val hPhi: Double,
  val hZ: Double,
  val jacobianMagnitude: Double,
  val isSingular: Boolean,
)

/**
 * Orthogonal scale factors `(h_r, h_θ, h_φ)` and Jacobian magnitude `|J| = r² sin(θ)` for
 * ISO 80000-2 spherical coordinates.
 *
 * Floating-point note: Exact poles `θ = 0` and `θ = π` are handled explicitly as `sin(θ) = 0`
 * (`isSingular = true`) so IEEE-754 rounding of `sin(Math.PI) ≈ 1.2246e-16` does not produce a
 * spurious nonzero Jacobian. Values strictly inside `(0, π)` very close to poles (e.g. `1e-15`
 * from `0` or `π`) report the tiny representable positive `sin(θ)` with `isSingular = false`
 * unless evaluated against a caller-specified threshold.
 */
data class SphericalScaleFactors(
  val hR: Double,
  val hTheta: Double,
  val hPhi: Double,
  val jacobianMagnitude: Double,
  val isSingular: Boolean,
)
