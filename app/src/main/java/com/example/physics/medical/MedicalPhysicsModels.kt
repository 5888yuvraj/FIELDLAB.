package com.example.physics.medical

import com.example.physics.nuclear.CountingStatsResult
import com.example.physics.waves.UltrasoundAnalysis

/**
 * Explicit model/approximation tier for [MedicalPhysicsEngine].
 *
 * Grounded strictly in authoritative Branch A group **`A-E`**
 * (`Medical physics`, `A61–A75`, `INCOMPLETE_GROUPED_DESCRIPTIONS`
 * per `DQI-002` — no fabricated individual A concept IDs).
 *
 * Educational physical foundations only — NOT clinical diagnostic, reconstruction,
 * treatment-planning, or patient-specific medical software.
 */
enum class MedicalModelTier(val label: String) {
  CT_BEER_LAMBERT_1D("Monochromatic 1D Beer–Lambert attenuation & Hounsfield conversion (no FBP/iterative reconstruction)"),
  MRI_BLOCH_ANALYTICAL("Idealized Bloch T1/T2 analytical signal equations (excludes B0/B1 inhomogeneity, diffusion & flow)"),
  ULTRASOUND_IMPEDANCE_DOPPLER("1D normal-incidence acoustic impedance & narrowband blood-flow Doppler"),
  PET_COINCIDENCE_FOUNDATION("Idealized PET LOR true/random coincidence & decay model (EF-15 delegation)"),
  SPECT_COLLIMATOR_FOUNDATION("Anger parallel-hole collimator sensitivity & Poisson counting model (EF-15 delegation)"),
}

/** Typed failure reasons for [MedicalPhysicsEngine]. */
sealed class MedicalFailure(val message: String) {
  class InvalidInput(message: String) : MedicalFailure(message)
  class OutOfValidityDomain(message: String) : MedicalFailure(message)
  class NumericalFailure(message: String) : MedicalFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-21 conventions. */
sealed class MedicalResult<out T> {
  data class Ok<T>(val value: T) : MedicalResult<T>()
  data class Err(val failure: MedicalFailure) : MedicalResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("MedicalResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Uniform tissue path segment for 1D CT/X-ray Beer–Lambert attenuation. */
data class TissueSegment(
  val label: String,
  val thicknessM: Double,
  val linearAttenuationPerM: Double,
)

/** Result of a 1D monochromatic CT/radiography ray projection. */
data class CtAttenuationResult(
  val tier: MedicalModelTier,
  val incidentIntensity: Double,
  val transmittedIntensity: Double,
  val transmissionFraction: Double,
  val lineIntegralMuDs: Double,
  val scopeNote: String,
)

/** MRI spin-echo / spoiled gradient-echo analytical signal summary. */
data class MriSignalResult(
  val tier: MedicalModelTier,
  val sequenceName: String,
  val signalNormalized: Double,
  val longitudinalFractionBeforeExcitation: Double,
  val transverseDecayFactor: Double,
  val ernstAngleRad: Double?,
  val scopeNote: String,
)

/** Normal-incidence acoustic impedance reflection/transmission summary. */
data class AcousticInterfaceResult(
  val tier: MedicalModelTier,
  val impedance1Rayl: Double,
  val impedance2Rayl: Double,
  val amplitudeReflectionR: Double,
  val intensityReflectionR: Double,
  val intensityTransmissionT: Double,
  val conservationResidual: Double,
  val echoStrengthDb: Double?,
  val scopeNote: String,
)

/** Wrapper delegating preset tissue ultrasound echo/attenuation analysis to EF-8. */
data class UltrasoundPresetResult(
  val tier: MedicalModelTier,
  val analysis: UltrasoundAnalysis,
  val scopeNote: String,
)

/** Narrowband pulse-echo Doppler frequency shift summary. */
data class DopplerShiftResult(
  val tier: MedicalModelTier,
  val transmittedFreqHz: Double,
  val soundSpeedMps: Double,
  val scattererSpeedMps: Double,
  val beamFlowAngleRad: Double,
  val frequencyShiftHz: Double,
  val receivedFreqHz: Double,
  val scopeNote: String,
)

/** Bounded PET true/random coincidence rate and NECR estimate (activity decay delegated to EF-15). */
data class PetCoincidenceResult(
  val tier: MedicalModelTier,
  val activityAtScanBq: Double,
  val lorAttenuationFactor: Double,
  val trueCoincidenceRatePerS: Double,
  val randomCoincidenceRatePerS: Double,
  val noiseEquivalentCountRatePerS: Double,
  val randomToTrueRatio: Double?,
  val scopeNote: String,
)

/** Bounded SPECT parallel-hole collimator sensitivity and delegated EF-15 Poisson counting stats. */
data class SpectProjectionResult(
  val tier: MedicalModelTier,
  val geometricEfficiency: Double,
  val attenuationFactor: Double,
  val expectedCounts: Double,
  val countingStats: CountingStatsResult,
  val scopeNote: String,
)
