package com.example.physics.biophysics

import com.example.physics.statmech.CanonicalEnsembleResult

/**
 * Explicit model/approximation tier for [BiophysicsEngine].
 *
 * Grounded strictly in authoritative Branch A group **`A-D`**
 * (`Biophysics and biological systems`, `A46–A60`, `INCOMPLETE_GROUPED_DESCRIPTIONS`
 * per `DQI-002` — no fabricated individual A concept IDs).
 *
 * Educational models only — NOT patient-specific physiology or clinical decision support.
 */
enum class BiophysicsModelTier(val label: String) {
  MEMBRANE_ELECTROCHEMISTRY("Ideal dilute-solution Nernst / Goldman–Hodgkin–Katz electrochemistry"),
  HODGKIN_HUXLEY_ODE("Classic 4-state squid giant axon Hodgkin–Huxley ODE (1952 parameters, 6.3 °C)"),
  HEMODYNAMICS_IDEALIZED("Laminar Poiseuille / 2-element Windkessel / Moens–Korteweg vascular approximation"),
  BIOMOLECULAR_TWO_STATE("Idealized two-state folding/conformational Boltzmann equilibrium (EF-9 delegation)"),
}

/** Standard physiological reference constants (SI units). */
object BiophysicsConstants {
  const val BODY_TEMP_K: Double = 310.15 // 37 °C
  const val SQUID_AXON_TEMP_K: Double = 279.45 // 6.3 °C
  const val BLOOD_DENSITY_KG_M3: Double = 1_060.0
  const val BLOOD_VISCOSITY_PA_S: Double = 3.5e-3
}

/** Typed failure reasons for [BiophysicsEngine]. */
sealed class BiophysicsFailure(val message: String) {
  class InvalidInput(message: String) : BiophysicsFailure(message)
  class OutOfValidityDomain(message: String) : BiophysicsFailure(message)
  class NumericalFailure(message: String) : BiophysicsFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-21 conventions. */
sealed class BiophysicsResult<out T> {
  data class Ok<T>(val value: T) : BiophysicsResult<T>()
  data class Err(val failure: BiophysicsFailure) : BiophysicsResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("BiophysicsResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Single-ion channel parameters for conductance/current calculations. */
data class IonChannelSpec(
  val name: String,
  val valenceZ: Int,
  val intracellularMolPerM3: Double,
  val extracellularMolPerM3: Double,
  val conductanceSPerM2: Double,
)

/** Per-ion current density and reversal potential breakdown at membrane voltage `V_m`. */
data class IonCurrentComponent(
  val name: String,
  val nernstPotentialV: Double,
  val conductanceSPerM2: Double,
  val currentDensityAPerM2: Double,
)

/** Aggregate membrane current density & zero-current resting voltage check. */
data class MembraneCurrentSummary(
  val tier: BiophysicsModelTier,
  val membranePotentialV: Double,
  val totalCurrentDensityAPerM2: Double,
  val zeroCurrentPotentialV: Double,
  val components: List<IonCurrentComponent>,
  val scopeNote: String,
)

/** Classic 1952 Hodgkin–Huxley squid giant axon parameter set (internal units: mV, ms, mS/cm², μF/cm², μA/cm²). */
data class HodgkinHuxleyParams(
  val gNaMaxMSPerCm2: Double = 120.0,
  val gKMaxMSPerCm2: Double = 36.0,
  val gLeakMSPerCm2: Double = 0.3,
  val eNaMv: Double = 50.0,
  val eKMv: Double = -77.0,
  val eLeakMv: Double = -54.387,
  val capacitanceUfPerCm2: Double = 1.0,
  val stimulusCurrentUaPerCm2: Double = 10.0,
  val stimulusStartMs: Double = 5.0,
  val stimulusEndMs: Double = 25.0,
)

/** Hodgkin–Huxley ODE trajectory summary. */
class HodgkinHuxleyTrajectory internal constructor(
  val tier: BiophysicsModelTier,
  private val timesMs: DoubleArray,
  private val voltageMv: DoubleArray,
  private val mGate: DoubleArray,
  private val hGate: DoubleArray,
  private val nGate: DoubleArray,
  val peakVoltageMv: Double,
  val minVoltageMv: Double,
  val spikeCount: Int,
  val scopeNote: String,
) {
  val sampleCount: Int get() = timesMs.size
  fun copyTimesMs(): DoubleArray = timesMs.copyOf()
  fun copyVoltageMv(): DoubleArray = voltageMv.copyOf()
  fun copyM(): DoubleArray = mGate.copyOf()
  fun copyH(): DoubleArray = hGate.copyOf()
  fun copyN(): DoubleArray = nGate.copyOf()
}

/** Idealized vascular segment hemodynamic summary (delegating Poiseuille flow to EF-10). */
data class HemodynamicsResult(
  val tier: BiophysicsModelTier,
  val vesselRadiusM: Double,
  val vesselLengthM: Double,
  val pressureDropPa: Double,
  val flowRateM3PerS: Double,
  val hydraulicResistancePaSPerM3: Double,
  val meanVelocityMps: Double,
  val reynoldsNumber: Double,
  val pulseWaveVelocityMps: Double?,
  val windkesselTimeConstantS: Double?,
  val scopeNote: String,
)

/** Two-state biomolecular folding/conformational equilibrium delegated to EF-9. */
data class BiomolecularTwoStateResult(
  val tier: BiophysicsModelTier,
  val temperatureK: Double,
  val deltaGJPerMol: Double,
  val foldedFraction: Double,
  val unfoldedFraction: Double,
  val equilibriumConstantK: Double,
  val ensemble: CanonicalEnsembleResult,
  val scopeNote: String,
)
