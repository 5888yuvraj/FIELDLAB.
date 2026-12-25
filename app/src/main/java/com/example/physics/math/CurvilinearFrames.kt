package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Local right-handed orthonormal basis pair `(ê_r, ê_θ)` for 2D polar coordinates.
 *
 * Conventions (matching Stage 2B-1):
 * - Angle `θ` is measured counterclockwise from `+X` toward `+Y` (radians).
 * - `ê_r = (cos θ, sin θ)` points radially outward.
 * - `ê_θ = (-sin θ, cos θ)` points in the direction of increasing `θ`.
 * - Right-handed orientation: `ê_r.cross2D(ê_θ) == +1`.
 */
data class PolarBasis(
  val eR: Vec2,
  val eTheta: Vec2,
) {
  fun isFinite(): Boolean = eR.isFinite() && eTheta.isFinite()
}

/**
 * Local right-handed orthonormal basis triple `(ê_ρ, ê_φ, ê_z)` for 3D cylindrical coordinates.
 *
 * Conventions (matching Stage 2B-1):
 * - Azimuth `φ` is measured from `+X` toward `+Y` (radians); `+Z` is unchanged.
 * - `ê_ρ = (cos φ, sin φ, 0)`, `ê_φ = (-sin φ, cos φ, 0)`, `ê_z = (0, 0, 1)`.
 * - Right-handed orientation: `ê_ρ × ê_φ = ê_z`.
 */
data class CylindricalBasis(
  val eRho: Vec3,
  val ePhi: Vec3,
  val eZ: Vec3,
) {
  fun isFinite(): Boolean = eRho.isFinite() && ePhi.isFinite() && eZ.isFinite()
}

/**
 * Local right-handed orthonormal basis triple `(ê_r, ê_θ, ê_φ)` for ISO 80000-2 spherical
 * coordinates `(r, θ, φ)`.
 *
 * Conventions (matching Stage 2B-1):
 * - Polar/inclination angle `θ ∈ [0, π]` is measured from `+Z` toward the `xy`-plane.
 * - Azimuthal angle `φ ∈ (-π, π]` is measured from `+X` toward `+Y`.
 * - `ê_r = (sin θ cos φ, sin θ sin φ, cos θ)`
 * - `ê_θ = (cos θ cos φ, cos θ sin φ, -sin θ)`
 * - `ê_φ = (-sin φ, cos φ, 0)`
 * - Right-handed orientation: `ê_r × ê_θ = ê_φ`.
 */
data class SphericalBasis(
  val eR: Vec3,
  val eTheta: Vec3,
  val ePhi: Vec3,
) {
  fun isFinite(): Boolean = eR.isFinite() && eTheta.isFinite() && ePhi.isFinite()
}

/**
 * Vector components expressed in a local **orthonormal** polar basis `(ê_r, ê_θ)`.
 * Component order is strictly `(r, theta)`. Distinct from Cartesian `(x, y)` coordinates.
 */
data class PolarComponents(
  val r: Double,
  val theta: Double,
) {
  fun isFinite(): Boolean = r.isFinite() && theta.isFinite()
}

/**
 * Vector components expressed in a local **orthonormal** cylindrical basis `(ê_ρ, ê_φ, ê_z)`.
 * Component order is strictly `(rho, phi, z)`. Distinct from Cartesian `(x, y, z)` coordinates.
 */
data class CylindricalComponents(
  val rho: Double,
  val phi: Double,
  val z: Double,
) {
  fun isFinite(): Boolean = rho.isFinite() && phi.isFinite() && z.isFinite()
}

/**
 * Vector components expressed in a local **orthonormal** ISO 80000-2 spherical basis
 * `(ê_r, ê_θ, ê_φ)`. Component order is strictly `(r, theta, phi)`. Distinct from Cartesian
 * `(x, y, z)` coordinates.
 */
data class SphericalComponents(
  val r: Double,
  val theta: Double,
  val phi: Double,
) {
  fun isFinite(): Boolean = r.isFinite() && theta.isFinite() && phi.isFinite()
}

/** Result of evaluating a local polar basis frame at a physical 2D point. */
sealed interface PolarBasisResult {
  data class Defined(val basis: PolarBasis) : PolarBasisResult
  data object Origin : PolarBasisResult
}

/** Result of evaluating a local cylindrical basis frame at a physical 3D point. */
sealed interface CylindricalBasisResult {
  data class Defined(val basis: CylindricalBasis) : CylindricalBasisResult
  data object OnZAxis : CylindricalBasisResult
}

/** Result of evaluating a local ISO 80000-2 spherical basis frame at a coordinate pair or 3D point. */
sealed interface SphericalBasisResult {
  data class Defined(val basis: SphericalBasis) : SphericalBasisResult
  data object Origin : SphericalBasisResult

  /** Exact polar-axis singularity (`θ == 0.0` at `+Z` or `θ == π` at `-Z`); azimuth basis is undefined. */
  data class OnPolarAxis(val thetaRad: Double) : SphericalBasisResult {
    init {
      require(thetaRad == 0.0 || thetaRad == PI) {
        "OnPolarAxis thetaRad must be exactly 0.0 (+Z) or π (-Z), got $thetaRad"
      }
    }
  }
}

/**
 * Pure-Kotlin constructors for local orthonormal curvilinear basis frames and norm-preserving
 * vector-component conversions between Cartesian and curvilinear frames.
 *
 * Singularity policy:
 * - Never fabricates an arbitrary angular basis at the origin, `z`-axis, or spherical poles.
 * - Handles exact `0.0`, `π`, and `-π` angles explicitly so `sin(π)` floating-point residuals do
 *   not introduce spurious drift.
 * - Rejects non-finite inputs and overflowed outputs with [IllegalArgumentException].
 */
object CurvilinearFrames {

  private fun trigExactRadians(normalizedRad: Double): Pair<Double, Double> =
    when (normalizedRad) {
      0.0 -> 0.0 to 1.0
      PI -> 0.0 to -1.0
      else -> MathTolerances.canonicalizeZero(sin(normalizedRad)) to
        MathTolerances.canonicalizeZero(cos(normalizedRad))
    }

  /** Constructs the right-handed orthonormal polar basis `(ê_r, ê_θ)` for any finite angle (radians). */
  fun polarBasis(thetaRad: Double): PolarBasis {
    val theta = MathTolerances.normalizeAzimuthRad(thetaRad)
    val (sinT, cosT) = trigExactRadians(theta)
    return PolarBasis(
      eR = Vec2(cosT, sinT),
      eTheta = Vec2(MathTolerances.canonicalizeZero(-sinT), cosT),
    )
  }

  /** Evaluates the local polar basis at Cartesian [point], returning [PolarBasisResult.Origin] at `(0, 0)`. */
  fun polarBasisAt(point: Vec2): PolarBasisResult =
    when (val res = CoordinateTransforms.cartesianToPolar(point)) {
      PolarConversionResult.Origin -> PolarBasisResult.Origin
      is PolarConversionResult.Defined -> PolarBasisResult.Defined(polarBasis(res.coord.thetaRad))
    }

  /** Constructs the right-handed orthonormal cylindrical basis `(ê_ρ, ê_φ, ê_z)` for any finite azimuth (radians). */
  fun cylindricalBasis(phiRad: Double): CylindricalBasis {
    val phi = MathTolerances.normalizeAzimuthRad(phiRad)
    val (sinP, cosP) = trigExactRadians(phi)
    return CylindricalBasis(
      eRho = Vec3(cosP, sinP, 0.0),
      ePhi = Vec3(MathTolerances.canonicalizeZero(-sinP), cosP, 0.0),
      eZ = Vec3.UNIT_Z,
    )
  }

  /** Evaluates the local cylindrical basis at Cartesian [point], returning [CylindricalBasisResult.OnZAxis] when `x = y = 0`. */
  fun cylindricalBasisAt(point: Vec3): CylindricalBasisResult =
    when (val res = CoordinateTransforms.cartesianToCylindrical(point)) {
      is CylindricalConversionResult.OnZAxis -> CylindricalBasisResult.OnZAxis
      is CylindricalConversionResult.Defined ->
        CylindricalBasisResult.Defined(cylindricalBasis(res.coord.phiRad))
    }

  /**
   * Evaluates the right-handed orthonormal ISO 80000-2 spherical basis `(ê_r, ê_θ, ê_φ)`.
   *
   * Rejects `thetaRad` outside `[0, π]` and non-finite inputs with [IllegalArgumentException].
   * At exact poles (`thetaRad == 0.0` or `thetaRad == π`), returns
   * [SphericalBasisResult.OnPolarAxis] without fabricating an azimuth basis vector.
   */
  fun sphericalBasis(thetaRad: Double, phiRad: Double): SphericalBasisResult {
    require(MathTolerances.isValidPolarAngleRad(thetaRad)) {
      "thetaRad must be finite and in [0, π], got $thetaRad"
    }
    val phi = MathTolerances.normalizeAzimuthRad(phiRad)
    if (thetaRad == 0.0 || thetaRad == PI) {
      return SphericalBasisResult.OnPolarAxis(thetaRad)
    }
    val sinT = MathTolerances.canonicalizeZero(sin(thetaRad))
    val cosT = MathTolerances.canonicalizeZero(cos(thetaRad))
    val (sinP, cosP) = trigExactRadians(phi)
    val eR = Vec3(
      x = MathTolerances.canonicalizeZero(sinT * cosP),
      y = MathTolerances.canonicalizeZero(sinT * sinP),
      z = cosT,
    )
    val eTheta = Vec3(
      x = MathTolerances.canonicalizeZero(cosT * cosP),
      y = MathTolerances.canonicalizeZero(cosT * sinP),
      z = MathTolerances.canonicalizeZero(-sinT),
    )
    val ePhi = Vec3(
      x = MathTolerances.canonicalizeZero(-sinP),
      y = cosP,
      z = 0.0,
    )
    return SphericalBasisResult.Defined(SphericalBasis(eR = eR, eTheta = eTheta, ePhi = ePhi))
  }

  /** Evaluates the local spherical basis at Cartesian [point], explicitly flagging origin and pole singularities. */
  fun sphericalBasisAt(point: Vec3): SphericalBasisResult =
    when (val res = CoordinateTransforms.cartesianToSpherical(point)) {
      SphericalConversionResult.Origin -> SphericalBasisResult.Origin
      is SphericalConversionResult.OnPolarAxis -> SphericalBasisResult.OnPolarAxis(res.thetaRad)
      is SphericalConversionResult.Defined -> sphericalBasis(res.coord.thetaRad, res.coord.phiRad)
    }

  /** Projects Cartesian vector [vec] onto local orthonormal polar basis [basis] as `(r, theta)`. */
  fun vecToPolarComponents(vec: Vec2, basis: PolarBasis): PolarComponents {
    require(vec.isFinite()) { "vec must be finite, got $vec" }
    require(basis.isFinite()) { "basis must be finite, got $basis" }
    val compR = MathTolerances.canonicalizeZero(vec.dot(basis.eR))
    val compT = MathTolerances.canonicalizeZero(vec.dot(basis.eTheta))
    val result = PolarComponents(r = compR, theta = compT)
    require(result.isFinite()) { "vecToPolarComponents overflowed for vec=$vec" }
    return result
  }

  /** Reconstructs a Cartesian [Vec2] from local orthonormal polar [components] `(r, theta)` in [basis]. */
  fun polarComponentsToVec2(components: PolarComponents, basis: PolarBasis): Vec2 {
    require(components.isFinite()) { "components must be finite, got $components" }
    require(basis.isFinite()) { "basis must be finite, got $basis" }
    val combined = basis.eR * components.r + basis.eTheta * components.theta
    val result = Vec2(
      MathTolerances.canonicalizeZero(combined.x),
      MathTolerances.canonicalizeZero(combined.y),
    )
    require(result.isFinite()) { "polarComponentsToVec2 overflowed for components=$components" }
    return result
  }

  /** Projects Cartesian vector [vec] onto local orthonormal cylindrical basis [basis] as `(rho, phi, z)`. */
  fun vecToCylindricalComponents(vec: Vec3, basis: CylindricalBasis): CylindricalComponents {
    require(vec.isFinite()) { "vec must be finite, got $vec" }
    require(basis.isFinite()) { "basis must be finite, got $basis" }
    val result = CylindricalComponents(
      rho = MathTolerances.canonicalizeZero(vec.dot(basis.eRho)),
      phi = MathTolerances.canonicalizeZero(vec.dot(basis.ePhi)),
      z = MathTolerances.canonicalizeZero(vec.dot(basis.eZ)),
    )
    require(result.isFinite()) { "vecToCylindricalComponents overflowed for vec=$vec" }
    return result
  }

  /** Reconstructs a Cartesian [Vec3] from local orthonormal cylindrical [components] `(rho, phi, z)` in [basis]. */
  fun cylindricalComponentsToVec3(components: CylindricalComponents, basis: CylindricalBasis): Vec3 {
    require(components.isFinite()) { "components must be finite, got $components" }
    require(basis.isFinite()) { "basis must be finite, got $basis" }
    val combined = basis.eRho * components.rho + basis.ePhi * components.phi + basis.eZ * components.z
    val result = Vec3(
      MathTolerances.canonicalizeZero(combined.x),
      MathTolerances.canonicalizeZero(combined.y),
      MathTolerances.canonicalizeZero(combined.z),
    )
    require(result.isFinite()) { "cylindricalComponentsToVec3 overflowed for components=$components" }
    return result
  }

  /** Projects Cartesian vector [vec] onto local orthonormal spherical basis [basis] as `(r, theta, phi)`. */
  fun vecToSphericalComponents(vec: Vec3, basis: SphericalBasis): SphericalComponents {
    require(vec.isFinite()) { "vec must be finite, got $vec" }
    require(basis.isFinite()) { "basis must be finite, got $basis" }
    val result = SphericalComponents(
      r = MathTolerances.canonicalizeZero(vec.dot(basis.eR)),
      theta = MathTolerances.canonicalizeZero(vec.dot(basis.eTheta)),
      phi = MathTolerances.canonicalizeZero(vec.dot(basis.ePhi)),
    )
    require(result.isFinite()) { "vecToSphericalComponents overflowed for vec=$vec" }
    return result
  }

  /** Reconstructs a Cartesian [Vec3] from local orthonormal spherical [components] `(r, theta, phi)` in [basis]. */
  fun sphericalComponentsToVec3(components: SphericalComponents, basis: SphericalBasis): Vec3 {
    require(components.isFinite()) { "components must be finite, got $components" }
    require(basis.isFinite()) { "basis must be finite, got $basis" }
    val combined = basis.eR * components.r + basis.eTheta * components.theta + basis.ePhi * components.phi
    val result = Vec3(
      MathTolerances.canonicalizeZero(combined.x),
      MathTolerances.canonicalizeZero(combined.y),
      MathTolerances.canonicalizeZero(combined.z),
    )
    require(result.isFinite()) { "sphericalComponentsToVec3 overflowed for components=$components" }
    return result
  }
}
