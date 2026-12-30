package com.example.physics.astrophysics

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.orbits.OrbitalConstants
import com.example.physics.relativity.SchwarzschildDiagnosticsResult

/**
 * Explicit model/approximation tier for [AstrophysicsEngine].
 *
 * Grounded strictly in authoritative Branch A group **`A-A`**
 * (`Astrophysics and cosmology`, `A1–A15`, grouped outline per `DQI-002` —
 * no fabricated individual A concept IDs).
 */
enum class AstroModelTier(val label: String) {
  ORDER_OF_MAGNITUDE_SCALING("Analytical/virial stellar scaling estimate (not evolutionary stellar code)"),
  POLYTROPIC_ODE("Numerical Lane–Emden polytropic ODE with Taylor-series origin startup"),
  DEGENERATE_EOS_APPROX("Ideal zero-temperature Fermi degeneracy estimate (excludes Coulomb/QED/TOV corrections)"),
  COMPACT_OBJECT_NEWTONIAN("Newtonian/dimensional compact-object estimate with Schwarzschild diagnostics"),
  HALO_ANALYTICAL_PROFILE("Analytical spherical galactic rotation curve / dark-matter halo profile"),
}

/** Nominal IAU 2015 / standard astrophysical conversion constants derived from EF-2/EF-7. */
object AstroConstants {
  const val SOLAR_MASS_KG: Double = 1.988_47e30
  const val SOLAR_RADIUS_M: Double = 6.957e8
  const val SOLAR_LUMINOSITY_W: Double = 3.828e26
  const val PARSEC_M: Double = 3.085_677_581_491_367_3e16
  const val MEGAPARSEC_M: Double = PARSEC_M * 1.0e6
  const val KILOPARSEC_M: Double = PARSEC_M * 1.0e3
  const val GYR_S: Double = OrbitalConstants.JULIAN_YEAR_S * 1.0e9
  const val NUCLEAR_SATURATION_DENSITY_KG_M3: Double = 2.8e17
  const val THOMSON_CROSS_SECTION_M2: Double = 6.652_458_732_1e-29
  val THOMSON_OPACITY_PURE_H_M2_KG: Double = THOMSON_CROSS_SECTION_M2 / PhysicalConstants.PROTON_MASS_KG
  val RADIATION_CONSTANT_A: Double =
    4.0 * PhysicalConstants.STEFAN_BOLTZMANN_SIGMA / PhysicalConstants.SPEED_OF_LIGHT_C
}

/** Typed failure reasons for [AstrophysicsEngine]. */
sealed class AstroFailure(val message: String) {
  class InvalidInput(message: String) : AstroFailure(message)
  class OutOfValidityDomain(message: String) : AstroFailure(message)
  class NumericalFailure(message: String) : AstroFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-19 conventions. */
sealed class AstroResult<out T> {
  data class Ok<T>(val value: T) : AstroResult<T>()
  data class Err(val failure: AstroFailure) : AstroResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("AstroResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Order-of-magnitude hydrostatic & timescale estimates for a star. */
data class StellarHydrostaticSummary(
  val tier: AstroModelTier,
  val massKg: Double,
  val radiusM: Double,
  val luminosityW: Double,
  val meanDensityKgM3: Double,
  val surfaceGravityMps2: Double,
  val uniformSphereCentralPressurePa: Double,
  val virialMeanTemperatureK: Double,
  val freeFallTimeS: Double,
  val kelvinHelmholtzTimeGyr: Double,
  val scopeNote: String,
)

/** Eddington luminosity & mass-normalized ratio summary. */
data class EddingtonResult(
  val tier: AstroModelTier,
  val massKg: Double,
  val opacityM2PerKg: Double,
  val eddingtonLuminosityW: Double,
  val eddingtonLuminositySolar: Double,
  val scopeNote: String,
)

/** Solution summary for the Lane–Emden polytropic equation `θ'' + (2/ξ)θ' + θ^n = 0`. */
class LaneEmdenResult internal constructor(
  val tier: AstroModelTier,
  val polytropicIndexN: Double,
  val firstZeroXi1: Double?,
  val dThetaAtXi1: Double?,
  val dimensionlessMassOmegaN: Double?,
  val centralToMeanDensityRatio: Double?,
  val maxOdeResidual: Double,
  private val xiSamples: DoubleArray,
  private val thetaSamples: DoubleArray,
  val scopeNote: String,
) {
  val sampleCount: Int get() = xiSamples.size
  fun copyXi(): DoubleArray = xiSamples.copyOf()
  fun copyTheta(): DoubleArray = thetaSamples.copyOf()
}

/** Ideal zero-temperature white-dwarf mass–radius & Chandrasekhar limit summary. */
data class WhiteDwarfResult(
  val tier: AstroModelTier,
  val massKg: Double,
  val massSolar: Double,
  val meanMolecularWeightPerElectron: Double,
  val nonRelativisticRadiusM: Double,
  val meanDensityKgM3: Double,
  val chandrasekharLimitKg: Double,
  val chandrasekharLimitSolar: Double,
  val fractionOfChandrasekhar: Double,
  val relativisticWarning: Boolean,
  val scopeNote: String,
)

/** Bounded Newtonian/dimensional compact-object estimate with delegated EF-13 Schwarzschild diagnostics. */
data class NeutronStarEstimateResult(
  val tier: AstroModelTier,
  val massKg: Double,
  val radiusM: Double,
  val meanDensityKgM3: Double,
  val ratioToNuclearSaturation: Double,
  val surfaceGravityMps2: Double,
  val newtonianEscapeSpeedFractionC: Double,
  val compactnessRsOver2R: Double,
  val satisfiesBuchdahlBound: Boolean,
  val schwarzschild: SchwarzschildDiagnosticsResult,
  val scopeNote: String,
)

/** Dark-matter halo mass and circular rotation velocity at radius `r`. */
data class HaloRotationResult(
  val tier: AstroModelTier,
  val modelName: String,
  val radiusM: Double,
  val enclosedMassKg: Double,
  val circularVelocityMps: Double,
  val densityKgM3: Double,
)
