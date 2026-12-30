package com.example.physics.fusion

import com.example.physics.plasma.MhdDiagnosticsResult
import com.example.physics.plasma.PlasmaScalesResult

/**
 * Explicit model/approximation tier for [FusionEngineeringEngine] and [LaserPlasmaInteractionEngine].
 *
 * Grounded strictly in authoritative Branch A group **`A-B`**
 * (`Plasma physics and fusion science`, `A16–A30`, `INCOMPLETE_GROUPED_DESCRIPTIONS`
 * per `DQI-002` — no fabricated individual A concept IDs).
 */
enum class FusionModelTier(val label: String) {
  EXACT_REACTION_KINEMATICS("Exact two-body non-relativistic Q-value energy partition"),
  EMPIRICAL_BOSCH_HALE("Bosch–Hale (1992) parameterized Maxwellian reactivity (D-T, 0.2–100 keV)"),
  ZERO_D_POWER_BALANCE("0D uniform-profile fusion power, Lawson & bremsstrahlung balance"),
  MAGNETIC_CONFINEMENT_EDUCATIONAL("Cylindrical tokamak/stellarator educational estimate with EF-12 MHD delegation"),
  LASER_ANALYTICAL("Plane-wave / Gaussian-spot analytical laser-plasma coupling (not PIC/kinetic)"),
  COLD_PLASMA_DELEGATION("Cold-plasma frequency & dielectric delegated to EF-12 PlasmaAndMhdEngine"),
}

/** Supported primary fusion fuel reactions with exact released energy `Q` and product masses. */
enum class FusionReaction(
  val label: String,
  val qValueMeV: Double,
  val chargedProductMassU: Double,
  val neutralProductMassU: Double,
  val hasNeutron: Boolean,
  val requiresIdenticalReactants: Boolean,
) {
  DT("D + T -> He-4 (3.52 MeV) + n (14.07 MeV)", 17.589, 4.001506, 1.008665, true, false),
  DD_NEUTRON("D + D -> He-3 (0.82 MeV) + n (2.45 MeV)", 3.269, 3.016029, 1.008665, true, true),
  DD_PROTON("D + D -> T (1.01 MeV) + p (3.02 MeV)", 4.033, 3.016049, 1.007276, false, true),
  D_HE3("D + He-3 -> He-4 (3.67 MeV) + p (14.68 MeV)", 18.353, 4.001506, 1.007276, false, false),
  P_B11("p + B-11 -> 3 He-4 (8.68 MeV total, charged)", 8.682, 4.001506, 0.0, false, false),
}

/** Confinement concept for educational comparison. */
enum class ConfinementConcept(val label: String) {
  TOKAMAK("Tokamak (axisymmetric toroidal field + induced plasma current)"),
  STELLARATOR("Stellarator (3D external coils producing rotational transform)"),
}

/** Optical propagation regime of a laser inside an unmagnetized plasma. */
enum class PlasmaDensityRegime(val label: String) {
  UNDERDENSE("Underdense (n_e < n_c): propagating wave"),
  CRITICAL("Critical (n_e ≈ n_c): reflection/resonance turning point"),
  OVERDENSE("Overdense (n_e > n_c): evanescent / skin-depth reflection"),
}

/** Typed failure reasons for EF-24 engines. */
sealed class FusionFailure(val message: String) {
  class InvalidInput(message: String) : FusionFailure(message)
  class OutOfValidityDomain(message: String) : FusionFailure(message)
  class NumericalFailure(message: String) : FusionFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-23 conventions. */
sealed class FusionResult<out T> {
  data class Ok<T>(val value: T) : FusionResult<T>()
  data class Err(val failure: FusionFailure) : FusionResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("FusionResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Exact energy partition for a fusion reaction. */
data class FusionEnergeticsResult(
  val tier: FusionModelTier,
  val reaction: FusionReaction,
  val qValueMeV: Double,
  val qValueJ: Double,
  val chargedEnergyMeV: Double,
  val neutronEnergyMeV: Double,
  val chargedFraction: Double,
  val scopeNote: String,
)

/** Maxwellian reactivity `⟨σv⟩` and volumetric reaction rate summary. */
data class FusionReactivityResult(
  val tier: FusionModelTier,
  val reaction: FusionReaction,
  val temperatureKeV: Double,
  val sigmaVM3PerS: Double,
  val reactionRatePerM3S: Double,
  val fusionPowerDensityWPerM3: Double,
  val alphaPowerDensityWPerM3: Double,
  val neutronPowerDensityWPerM3: Double,
  val scopeNote: String,
)

/** 0D fusion power balance, Lawson parameter, triple product, and gain (`Q`) summary. */
data class FusionPowerBalanceResult(
  val tier: FusionModelTier,
  val storedThermalEnergyJ: Double,
  val energyConfinementTimeS: Double,
  val lossPowerW: Double,
  val bremsstrahlungPowerW: Double,
  val fusionPowerW: Double,
  val alphaHeatingPowerW: Double,
  val neutronPowerW: Double,
  val requiredAuxHeatingW: Double,
  val plasmaGainQ: Double?,
  val engineeringGainQ: Double?,
  val lawsonNTauM3S: Double,
  val tripleProductNTauTKeV: Double,
  val isIgnited: Boolean,
  val isScientificBreakeven: Boolean,
  val warning: String?,
  val scopeNote: String,
)

/** Magnetic confinement diagnostics delegating beta and magnetic pressure to EF-12. */
data class MagneticConfinementResult(
  val tier: FusionModelTier,
  val concept: ConfinementConcept,
  val mhdDiagnostics: MhdDiagnosticsResult,
  val cylindricalSafetyFactorQa: Double?,
  val greenwaldDensityLimitM3: Double?,
  val greenwaldFraction: Double?,
  val kinkStabilityWarning: Boolean,
  val configurationTradeoffNote: String,
)

/** Laser pulse intensity, EM field amplitude, and normalized strength `a_0`. */
data class LaserPulseResult(
  val tier: FusionModelTier,
  val wavelengthM: Double,
  val angularFreqRadPerS: Double,
  val pulseEnergyJ: Double,
  val pulseDurationS: Double,
  val spotAreaM2: Double,
  val peakPowerW: Double,
  val peakIntensityWPerM2: Double,
  val peakIntensityWPerCm2: Double,
  val electricFieldVPerM: Double,
  val magneticFieldT: Double,
  val normalizedVectorPotentialA0: Double,
  val isRelativisticRegime: Boolean,
  val radiationPressurePa: Double,
  val ponderomotiveEnergyNonRelJ: Double,
  val ponderomotiveEnergyRelEv: Double,
  val scopeNote: String,
)

/** Laser-plasma coupling, critical density, dielectric, and absorption summary. */
data class LaserPlasmaCouplingResult(
  val tier: FusionModelTier,
  val regime: PlasmaDensityRegime,
  val electronDensityM3: Double,
  val criticalDensityM3: Double,
  val densityRatioNeOverNc: Double,
  val plasmaScales: PlasmaScalesResult,
  val dielectricEpsReal: Double,
  val dielectricEpsImag: Double,
  val isCutoff: Boolean,
  val skinDepthM: Double?,
  val inverseBremsstrahlungCoeffPerM: Double?,
  val scopeNote: String,
)
