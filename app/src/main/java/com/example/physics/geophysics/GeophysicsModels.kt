package com.example.physics.geophysics

import com.example.physics.math.Vec3
import com.example.physics.plasma.PlasmaScalesResult

/**
 * Explicit model/approximation tier for [GeophysicsAndPlanetaryEngine].
 *
 * Grounded strictly in authoritative Branch A group **`A-C`**
 * (`Geophysics and planetary physics`, `A31–A45`, `INCOMPLETE_GROUPED_DESCRIPTIONS`
 * per `DQI-002` — no fabricated individual A concept IDs).
 */
enum class GeophysicsModelTier(val label: String) {
  LAYERED_SPHERE_ANALYTICAL("Idealized piecewise-constant concentric spherical shell model (not seismic inversion / PREM table)"),
  GRAVITY_ANOMALY_ANALYTICAL("Analytical idealized subsurface gravity anomaly (slab / buried sphere)"),
  DIPOLE_MAGNETOSTATIC("Centered axial magnetic dipole model (excludes higher multipoles, crust & external currents)"),
  PLANETARY_BULK_COMPARATIVE("Nominal bulk planetary comparison with delegated EF-7 orbital escape speed"),
  MAGNETOSPHERE_CHAPMAN_FERRARO("Idealized subsolar dipole-solar-wind pressure balance (Chapman–Ferraro standoff)"),
  IONOSPHERE_PLASMA_DELEGATION("Weakly coupled ionospheric plasma scales delegated to EF-12 PlasmaAndMhdEngine"),
}

/** Typed failure reasons for [GeophysicsAndPlanetaryEngine]. */
sealed class GeophysicsFailure(val message: String) {
  class InvalidInput(message: String) : GeophysicsFailure(message)
  class OutOfValidityDomain(message: String) : GeophysicsFailure(message)
  class NumericalFailure(message: String) : GeophysicsFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-20 conventions. */
sealed class GeophysicsResult<out T> {
  data class Ok<T>(val value: T) : GeophysicsResult<T>()
  data class Err(val failure: GeophysicsFailure) : GeophysicsResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("GeophysicsResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Concentric spherical shell with constant density extending from the previous shell's outer radius to [outerRadiusM]. */
data class SphericalShell(
  val name: String,
  val outerRadiusM: Double,
  val densityKgM3: Double,
)

/** Whole-body structural summary for a layered spherical interior model. */
data class LayeredInteriorSummary(
  val tier: GeophysicsModelTier,
  val outerRadiusM: Double,
  val totalMassKg: Double,
  val meanDensityKgM3: Double,
  val surfaceGravityMps2: Double,
  val centralPressurePa: Double,
  val momentOfInertiaKgM2: Double,
  val momentOfInertiaFactor: Double,
  val shells: List<SphericalShell>,
  val scopeNote: String,
)

/** Radial interior state evaluated at radius [radiusM] inside or outside a layered spherical body. */
data class RadialInteriorSample(
  val tier: GeophysicsModelTier,
  val radiusM: Double,
  val enclosedMassKg: Double,
  val densityKgM3: Double,
  val gravityMps2: Double,
  val hydrostaticPressurePa: Double,
  val layerName: String,
)

/** Gravity anomaly result combining SI (`m/s²`) and geophysical (`mGal = 10⁻⁵ m/s²`) units. */
data class GravityAnomalyResult(
  val tier: GeophysicsModelTier,
  val modelName: String,
  val anomalyMps2: Double,
  val anomalyMgal: Double,
  val scopeNote: String,
)

/** Centered axial geomagnetic dipole field evaluated at `(r, θ)` with optional EF-11 vector potential. */
data class DipoleFieldResult(
  val tier: GeophysicsModelTier,
  val radiusM: Double,
  val colatitudeRad: Double,
  val bRadialT: Double,
  val bThetaT: Double,
  val bMagnitudeT: Double,
  val inclinationRad: Double,
  val mcIlwainLShell: Double?,
  val vectorPotentialAtAzimuthZeroTm: Vec3?,
  val scopeNote: String,
)

/** Nominal bulk parameters for comparative planetology (educational reference constants). */
data class PlanetaryBody(
  val name: String,
  val massKg: Double,
  val meanRadiusM: Double,
  val equatorialSurfaceFieldT: Double,
  val referenceSurfaceTempK: Double,
  val referenceMeanMolarMassKgPerMol: Double,
  val referenceMoIFactor: Double? = null,
) {
  companion object {
    val EARTH = PlanetaryBody("Earth", 5.9722e24, 6.371e6, 3.07e-5, 288.0, 0.02897, 0.3308)
    val MARS = PlanetaryBody("Mars", 6.4171e23, 3.3895e6, 0.0, 210.0, 0.04334, 0.3644)
    val VENUS = PlanetaryBody("Venus", 4.8675e24, 6.0518e6, 0.0, 737.0, 0.04345, 0.337)
    val MOON = PlanetaryBody("Moon", 7.342e22, 1.7374e6, 0.0, 250.0, 0.02897, 0.3931)
    val JUPITER = PlanetaryBody("Jupiter", 1.8982e27, 6.9911e7, 4.28e-4, 165.0, 0.00222, 0.2756)

    /** Illustrative 4-layer spherical Earth interior (not a PREM table). */
    val EARTH_FOUR_LAYER_SHELLS: List<SphericalShell> = listOf(
      SphericalShell("Inner Core", 1.2215e6, 12_900.0),
      SphericalShell("Outer Core", 3.480e6, 10_900.0),
      SphericalShell("Mantle", 6.336e6, 4_500.0),
      SphericalShell("Crust", 6.371e6, 2_750.0),
    )
  }
}

/** Comparative bulk planetary diagnostics with delegated EF-7 escape speed. */
data class PlanetaryComparisonResult(
  val tier: GeophysicsModelTier,
  val bodyName: String,
  val bulkDensityKgM3: Double,
  val surfaceGravityMps2: Double,
  val escapeSpeedMps: Double,
  val atmosphericScaleHeightM: Double,
  val jeansParameterH: Double,
  val referenceMoIFactor: Double?,
  val scopeNote: String,
)

/** Subsolar Chapman–Ferraro magnetopause standoff balance summary. */
data class MagnetopauseResult(
  val tier: GeophysicsModelTier,
  val solarWindRamPressurePa: Double,
  val standoffDistanceM: Double,
  val standoffInPlanetaryRadii: Double,
  val dipoleFieldAtStandoffUncompressedT: Double,
  val scopeNote: String,
)

/** Wrapper for delegated EF-12 ionospheric plasma diagnostics. */
data class IonospherePlasmaResult(
  val tier: GeophysicsModelTier,
  val plasmaScales: PlasmaScalesResult,
  val scopeNote: String,
)
