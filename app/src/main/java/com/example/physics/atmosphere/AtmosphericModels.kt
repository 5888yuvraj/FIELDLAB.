package com.example.physics.atmosphere

import com.example.physics.thermodynamics.BlackbodySummary

/**
 * Explicit model/approximation tier for [AtmosphericPhysicsEngine].
 *
 * Grounded strictly in authoritative Branch A group **`A-F`**
 * (`Environmental and atmospheric physics`, `A76–A90`, `INCOMPLETE_GROUPED_DESCRIPTIONS`
 * per `DQI-002` — no fabricated individual A concept IDs).
 */
enum class AtmosphereModelTier(val label: String) {
  BAROMETRIC_IDEAL_GAS("Ideal-gas hydrostatic barometric profile (constant g and dry composition)"),
  ADIABATIC_LAPSE_APPROX("Ideal dry / Clausius–Clapeyron moist adiabatic lapse-rate approximation"),
  RADIATIVE_GREY_BALANCE("0D / grey-atmosphere idealized radiative-balance model (not a GCM)"),
  EMPIRICAL_FORCING_SCALING("Empirical radiative-forcing parameterization (Myhre CO₂ log scaling)"),
  AEROSOL_BEER_LAMBERT("Plane-parallel Beer–Lambert extinction and optically thin direct aerosol forcing"),
}

/** Standard dry-air, water-vapor, and solar reference constants for atmospheric calculations. */
object AtmosphereConstants {
  const val G0_MPS2: Double = 9.806_65
  const val STANDARD_PRESSURE_PA: Double = 101_325.0
  const val STANDARD_TEMP_K: Double = 288.15
  const val DRY_AIR_MOLAR_MASS_KG_MOL: Double = 0.028_965_2
  const val WATER_VAPOR_MOLAR_MASS_KG_MOL: Double = 0.018_015_28
  const val DRY_AIR_CP_J_KG_K: Double = 1_004.7
  const val WATER_LATENT_HEAT_VAP_J_KG: Double = 2.501e6
  const val REF_SAT_VAPOR_PRESSURE_0C_PA: Double = 611.2
  const val REF_TEMP_0C_K: Double = 273.15
  const val SOLAR_CONSTANT_1AU_WM2: Double = 1_361.0
  const val EARTH_REF_ALBEDO: Double = 0.30
}

/** Typed failure reasons for [AtmosphericPhysicsEngine]. */
sealed class AtmosphereFailure(val message: String) {
  class InvalidInput(message: String) : AtmosphereFailure(message)
  class OutOfValidityDomain(message: String) : AtmosphereFailure(message)
  class NumericalFailure(message: String) : AtmosphereFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-20 conventions. */
sealed class AtmosphereResult<out T> {
  data class Ok<T>(val value: T) : AtmosphereResult<T>()
  data class Err(val failure: AtmosphereFailure) : AtmosphereResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("AtmosphereResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Piecewise-linear atmospheric temperature layer `[baseAltitudeM, topAltitudeM]` with lapse rate `dT/dz`. */
data class AtmosphereLayer(
  val name: String,
  val baseAltitudeM: Double,
  val topAltitudeM: Double,
  val lapseRateKPerM: Double,
) {
  companion object {
    /** Reference US Standard Atmosphere (1976) piecewise-linear geopotential layers (0–84.852 km). */
    val US_STANDARD_1976_LAYERS: List<AtmosphereLayer> = listOf(
      AtmosphereLayer("Troposphere", 0.0, 11_000.0, -6.5e-3),
      AtmosphereLayer("Tropopause / Lower Stratosphere", 11_000.0, 20_000.0, 0.0),
      AtmosphereLayer("Middle Stratosphere", 20_000.0, 32_000.0, 1.0e-3),
      AtmosphereLayer("Upper Stratosphere", 32_000.0, 47_000.0, 2.8e-3),
      AtmosphereLayer("Stratopause", 47_000.0, 51_000.0, 0.0),
      AtmosphereLayer("Lower Mesosphere", 51_000.0, 71_000.0, -2.8e-3),
      AtmosphereLayer("Upper Mesosphere", 71_000.0, 84_852.0, -2.0e-3),
    )
  }
}

/** Atmospheric state `(T, P, ρ, H)` at altitude [altitudeM] with ideal-gas & hydrostatic metadata. */
data class AtmosphericState(
  val tier: AtmosphereModelTier,
  val altitudeM: Double,
  val temperatureK: Double,
  val pressurePa: Double,
  val densityKgM3: Double,
  val scaleHeightM: Double,
  val layerName: String,
  val idealGasResidualPa: Double,
)

/** Hydrostatic balance verification comparing `P(z1) - P(z2)` against `∫ ρ(z) g dz`. */
data class HydrostaticCheckResult(
  val tier: AtmosphereModelTier,
  val zLowM: Double,
  val zHighM: Double,
  val pressureDropPa: Double,
  val integratedColumnWeightPa: Double,
  val relativeResidual: Double,
)

/** Dry and moist adiabatic lapse rates at `(T, P)` using EF-9 Clausius–Clapeyron saturation pressure. */
data class LapseRateResult(
  val tier: AtmosphereModelTier,
  val temperatureK: Double,
  val pressurePa: Double,
  val dryLapseRateKPerM: Double,
  val moistLapseRateKPerM: Double,
  val saturationVaporPressurePa: Double,
  val saturationMixingRatioKgPerKg: Double,
  val scopeNote: String,
)

/** Radiative equilibrium and grey-atmosphere greenhouse energy-budget result. */
data class RadiativeBalanceResult(
  val tier: AtmosphereModelTier,
  val modelName: String,
  val solarConstantWm2: Double,
  val bondAlbedo: Double,
  val absorbedSolarFluxWm2: Double,
  val bareRockEquilibriumTempK: Double,
  val surfaceTempK: Double,
  val greenhouseWarmingK: Double,
  val surfaceBlackbody: BlackbodySummary,
  val scopeNote: String,
)

/** Aerosol optical-depth, Beer–Lambert extinction, and optically thin direct forcing summary. */
data class AerosolOpticsResult(
  val tier: AtmosphereModelTier,
  val wavelengthNm: Double,
  val opticalDepthAtLambda: Double,
  val airMassFactor: Double,
  val directTransmittance: Double,
  val attenuationFraction: Double,
  val directRadiativeForcingWm2: Double?,
  val scopeNote: String,
)
