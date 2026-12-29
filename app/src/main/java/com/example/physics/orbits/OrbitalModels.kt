package com.example.physics.orbits

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3

/**
 * Typed failure taxonomy for the FIELDLAB Orbital & Celestial Mechanics engines (EF-7).
 *
 * All quantities use coherent **SI units** unless a method explicitly documents dimensionless
 * (e.g. CR3BP synodic) coordinates:
 * - length: `m`
 * - time: `s`
 * - mass: `kg`
 * - angle: `rad`
 * - velocity: `m/s`
 * - acceleration: `m/s²`
 * - standard gravitational parameter `μ = G M`: `m³/s²`
 * - specific orbital energy `ε`: `J/kg = m²/s²`
 * - specific angular momentum `h`: `m²/s`
 * - energy: `J`, momentum: `kg·m/s`, angular momentum: `kg·m²/s`
 */
sealed interface OrbitFailure {
  data class InvalidInput(val detail: String) : OrbitFailure
  data class NonFiniteInput(val detail: String) : OrbitFailure
  data class NonFiniteOutput(val detail: String) : OrbitFailure
  data class DegenerateGeometry(val detail: String) : OrbitFailure
  data class SingularElements(val detail: String) : OrbitFailure
  data class UnsupportedOrbitType(val detail: String) : OrbitFailure
  data class CloseEncounter(
    val timeS: Double,
    val bodyAId: String,
    val bodyBId: String,
    val separationM: Double,
    val thresholdM: Double,
    val detail: String,
  ) : OrbitFailure
  data class ConvergenceFailure(val detail: String) : OrbitFailure
  data class NumericalFailure(val detail: String) : OrbitFailure
}

/** Result wrapper returned by all validated orbital and celestial mechanics operations. */
sealed interface OrbitResult<out T> {
  data class Ok<T>(val value: T) : OrbitResult<T>
  data class Err(val failure: OrbitFailure) : OrbitResult<Nothing>
}

/** Conic-section classification of a two-body Keplerian trajectory. */
enum class OrbitType {
  CIRCULAR,
  ELLIPTICAL,
  PARABOLIC,
  HYPERBOLIC,
  RECTILINEAR,
}

/** Coordinate-singularity flags emitted when classical orbital angles become undefined. */
enum class OrbitSingularity {
  /** `e <= eccentricityTol`: periapsis direction is undefined (`ω = null`, `ν = null`). */
  CIRCULAR,

  /** `i <= inclinationTol` or `π - i <= inclinationTol`: line of nodes is undefined (`Ω = null`, `ω = null`). */
  EQUATORIAL,

  /** `|e - 1| <= nearParabolicTol`: orbit lies in the sensitive parabolic transition band. */
  NEAR_PARABOLIC,
}

/** Standard Earth-centered orbit regime classification (G23–G27). */
enum class EarthOrbitRegime {
  SUBORBITAL,
  LEO,
  MEO,
  GEO,
  GSO,
  HEO,
  POLAR_LEO,
  ESCAPE,
}

/**
 * Astronomical and geodetic reference constants in coherent SI units.
 *
 * Sources:
 * - `G`: CODATA 2022 via [PhysicalConstants.GRAVITATIONAL_CONSTANT_G]
 * - `AU_M`: IAU 2012 exact definition
 * - Nominal solar/terrestrial `GM` and radii: IAU 2015 Resolution B3 / WGS84 / EGM2008 reference values
 */
object OrbitalConstants {
  const val G: Double = PhysicalConstants.GRAVITATIONAL_CONSTANT_G

  /** Exact IAU 2012 astronomical unit (m). */
  const val AU_M: Double = 149_597_870_700.0

  /** Standard SI solar day (s). */
  const val DAY_S: Double = 86_400.0

  /** Earth mean sidereal day (s). */
  const val SIDEREAL_DAY_S: Double = 86_164.090_5

  /** Standard Julian year (365.25 days, s). */
  const val JULIAN_YEAR_S: Double = 365.25 * DAY_S

  /** Nominal heliocentric gravitational parameter `GM_☉` (m³/s²), IAU 2015 B3. */
  const val GM_SUN: Double = 1.327_124_4e20

  /** Nominal geocentric gravitational parameter `GM_⊕` (m³/s²), IAU 2015 B3 / EGM2008. */
  const val GM_EARTH: Double = 3.986_004_418e14

  /** Nominal lunar gravitational parameter `GM_☽` (m³/s²), DE430 reference. */
  const val GM_MOON: Double = 4.904_869_5e12

  /** Nominal Mars gravitational parameter (m³/s²). */
  const val GM_MARS: Double = 4.282_837_2e13

  /** Nominal Jupiter gravitational parameter (m³/s²), IAU 2015 B3. */
  const val GM_JUPITER: Double = 1.266_865_34e17

  /** WGS84 / IAU 2015 nominal Earth equatorial radius (m). */
  const val EARTH_EQUATORIAL_RADIUS_M: Double = 6_378_137.0

  /** Earth zonal harmonic oblateness coefficient `J₂` (dimensionless, EGM2008 unnormalized). */
  const val EARTH_J2: Double = 1.082_626_68e-3

  /** Earth nominal sidereal rotation rate `ω_⊕` (rad/s). */
  const val EARTH_ROTATION_RATE_RAD_S: Double = 7.292_115_0e-5
}

/** Named numerical tolerances governing orbit classification and Kepler solvers. */
data class OrbitalTolerances(
  val eccentricityTol: Double = 1e-10,
  val inclinationTolRad: Double = 1e-10,
  val nearParabolicTol: Double = 1e-8,
  val angularMomentumRelTol: Double = 1e-12,
  val keplerAbsTolRad: Double = 1e-12,
  val keplerMaxIterations: Int = 100,
) {
  init {
    require(eccentricityTol.isFinite() && eccentricityTol >= 0.0) { "eccentricityTol must be >= 0" }
    require(inclinationTolRad.isFinite() && inclinationTolRad >= 0.0) { "inclinationTolRad must be >= 0" }
    require(nearParabolicTol.isFinite() && nearParabolicTol >= eccentricityTol) {
      "nearParabolicTol must be >= eccentricityTol"
    }
    require(angularMomentumRelTol.isFinite() && angularMomentumRelTol >= 0.0) {
      "angularMomentumRelTol must be >= 0"
    }
    require(keplerAbsTolRad.isFinite() && keplerAbsTolRad > 0.0) { "keplerAbsTolRad must be > 0" }
    require(keplerMaxIterations >= 1) { "keplerMaxIterations must be >= 1" }
  }
}

/** Immutable Cartesian orbital state vector `(r, v, t)` in an inertial body-centered frame (SI). */
data class StateVector(
  val positionM: Vec3,
  val velocityMPerS: Vec3,
  val epochS: Double = 0.0,
) {
  val radiusM: Double get() = positionM.magnitude()
  val speedMPerS: Double get() = velocityMPerS.magnitude()
  fun isFinite(): Boolean = positionM.isFinite() && velocityMPerS.isFinite() && epochS.isFinite()
}

/**
 * Classical Keplerian orbital elements with explicit singularity representation.
 *
 * When a coordinate singularity occurs:
 * - **Circular** (`e <= tol`): `argPeriapsisRad = null`, `trueAnomalyRad = null`;
 *   use `argLatitudeRad` (if inclined) or `trueLongitudeRad` (if also equatorial).
 * - **Equatorial** (`i <= tol` or `π - i <= tol`): `raanRad = null`, `argPeriapsisRad = null`;
 *   use `longitudePeriapsisRad` (if non-circular) or `trueLongitudeRad` (if circular).
 * - **Parabolic** (`|e - 1| <= nearParabolicTol`): `semiMajorAxisM = Double.POSITIVE_INFINITY`,
 *   `apoapsisM = null`, `periodS = null`, `meanMotionRadPerS = null`.
 * - **Hyperbolic** (`e > 1`): `semiMajorAxisM < 0`, `apoapsisM = null`, `periodS = null`.
 */
data class ClassicalOrbitalElements(
  val semiMajorAxisM: Double,
  val semiLatusRectumM: Double,
  val eccentricity: Double,
  val inclinationRad: Double,
  val raanRad: Double?,
  val argPeriapsisRad: Double?,
  val trueAnomalyRad: Double?,
  val argLatitudeRad: Double?,
  val longitudePeriapsisRad: Double?,
  val trueLongitudeRad: Double?,
  val orbitType: OrbitType,
  val singularities: Set<OrbitSingularity>,
  val periapsisM: Double,
  val apoapsisM: Double?,
  val specificEnergyJPerKg: Double,
  val specificAngularMomentumM2PerS: Double,
  val periodS: Double?,
  val meanMotionRadPerS: Double?,
  val epochS: Double = 0.0,
)

/** Outcome of a two-impulse Hohmann transfer between coplanar circular orbits (G32). */
data class HohmannTransferResult(
  val r1M: Double,
  val r2M: Double,
  val v1CircularMPerS: Double,
  val v2CircularMPerS: Double,
  val vTransferPeriapsisOrStartMPerS: Double,
  val vTransferApoapsisOrEndMPerS: Double,
  val deltaV1MPerS: Double,
  val deltaV2MPerS: Double,
  val totalDeltaVMPerS: Double,
  val transferSemiMajorAxisM: Double,
  val transferEccentricity: Double,
  val transferTimeS: Double,
  val requiredPhaseAngleRad: Double,
)

/** Outcome of a three-impulse bi-elliptic transfer via intermediate radius [rIntermediateM]. */
data class BiEllipticTransferResult(
  val r1M: Double,
  val r2M: Double,
  val rIntermediateM: Double,
  val deltaV1MPerS: Double,
  val deltaV2MPerS: Double,
  val deltaV3MPerS: Double,
  val totalDeltaVMPerS: Double,
  val transferTimeS: Double,
  val hohmannComparisonTotalDeltaVMPerS: Double,
  val isLowerDeltaVThanHohmann: Boolean,
)

/** Outcome of a simple inclination-change burn at constant orbital speed (G33). */
data class PlaneChangeResult(
  val speedMPerS: Double,
  val deltaInclinationRad: Double,
  val deltaVMPerS: Double,
)

/** Outcome of a Hohmann transfer combined with an inclination change split across both burns. */
data class CombinedTransferResult(
  val baseHohmann: HohmannTransferResult,
  val totalDeltaInclinationRad: Double,
  val burn1PlaneChangeRad: Double,
  val burn2PlaneChangeRad: Double,
  val deltaV1MPerS: Double,
  val deltaV2MPerS: Double,
  val totalDeltaVMPerS: Double,
)

/** Hyperbolic escape / excess velocity characteristics (G28–G29, G73). */
data class HyperbolicExcessResult(
  val periapsisM: Double,
  val periapsisSpeedMPerS: Double,
  val escapeSpeedAtPeriapsisMPerS: Double,
  val vInfinityMPerS: Double,
  val characteristicEnergyC3M2PerS2: Double,
  val eccentricity: Double,
  val turningAngleRad: Double,
)

/** Outcome of a patched-conic gravitational slingshot / flyby manoeuvre (G40). */
data class FlybyResult(
  val vInfInHelioMPerS: Vec3,
  val vInfOutHelioMPerS: Vec3,
  val vSpacecraftOutHelioMPerS: Vec3,
  val vInfMagnitudeMPerS: Double,
  val eccentricity: Double,
  val turningAngleRad: Double,
  val heliocentricDeltaVMPerS: Double,
  val specificHeliocentricEnergyChangeJPerKg: Double,
)

/** Relative orbital geometry between a target and chaser spacecraft expressed in inertial & RSW frames. */
data class RelativeOrbitGeometry(
  val relativePositionInertialM: Vec3,
  val relativeVelocityInertialMPerS: Vec3,
  val rangeM: Double,
  val rangeRateMPerS: Double,
  /** RSW/LVLH frame components: `x` = radial outward, `y` = along-track, `z` = cross-track (`r × v`). */
  val relativePositionRswM: Vec3,
  val relativeVelocityRswMPerS: Vec3,
)
