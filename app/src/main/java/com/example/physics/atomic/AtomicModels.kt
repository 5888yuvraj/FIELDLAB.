package com.example.physics.atomic

import com.example.physics.math.Complex
import kotlin.math.abs

/**
 * Physical model tier and approximation scope for [AtomicPhysicsEngine] outputs.
 *
 * All analytical models in EF-13 target authoritative Branch Q group **`Q-B`**
 * (`Atomic physics and atomic structure`, `Q13–Q25`, grouped outline per `DQI-001`).
 */
enum class AtomicModelTier {
  RUTHERFORD_CLASSICAL,
  BOHR_REDUCED_MASS,
  SCHRODINGER_HYDROGENIC,
  DIRAC_PAULI_FINE_STRUCTURE,
  HYPERFINE_H_21CM,
  HYPERFINE_GENERAL,
  ZEEMAN_WEAK_FIELD,
  PASCHEN_BACK_STRONG_FIELD,
  STARK_LINEAR,
  STARK_QUADRATIC,
  BOLTZMANN_EQUILIBRIUM,
  AUFBAU_IDEALIZED,
}

/** Magnetic-field splitting regime classification. */
enum class ZeemanRegime {
  WEAK_FIELD_ANOMALOUS,
  INTERMEDIATE_CROSSOVER,
  STRONG_FIELD_PASCHEN_BACK,
}

/** Typed failure reasons for [AtomicPhysicsEngine]. */
sealed class AtomicFailure(val message: String) {
  class InvalidInput(message: String) : AtomicFailure(message)
  class InvalidQuantumNumbers(message: String) : AtomicFailure(message)
  class OutOfValidityDomain(message: String) : AtomicFailure(message)
}

/** Explicit result wrapper matching EF-2–EF-12 engine conventions. */
sealed class AtomicResult<out T> {
  data class Ok<T>(val value: T) : AtomicResult<T>()
  data class Err(val failure: AtomicFailure) : AtomicResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("AtomicResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Single-electron atomic quantum numbers `(n, l, m_l, m_s)` with optional total angular momentum `j`. */
data class AtomicQuantumNumbers(
  val n: Int,
  val l: Int,
  val mL: Int,
  val mS: Double = 0.5,
  val j: Double? = null,
) {
  fun isValid(): Boolean {
    if (n < 1 || l < 0 || l >= n || abs(mL) > l) return false
    if (abs(abs(mS) - 0.5) > 1e-9) return false
    if (j != null) {
      if (!j.isFinite()) return false
      val validJ = if (l == 0) {
        abs(j - 0.5) <= 1e-9
      } else {
        abs(j - (l - 0.5)) <= 1e-9 || abs(j - (l + 0.5)) <= 1e-9
      }
      if (!validJ) return false
    }
    return true
  }
}

/** Classical non-relativistic Rutherford differential Coulomb scattering cross section. */
data class RutherfordScatteringResult(
  val modelTier: AtomicModelTier,
  val distanceOfClosestApproachHeadOnM: Double,
  val differentialCrossSectionM2PerSr: Double,
  val scatteringAngleRad: Double,
  val scopeNote: String,
)

/** Hydrogenic bound energy level with exact reduced-mass scaling. */
data class HydrogenicEnergyLevelResult(
  val modelTier: AtomicModelTier,
  val n: Int,
  val atomicNumberZ: Int,
  val reducedMassKg: Double,
  val effectiveBohrRadiusM: Double,
  val energyJ: Double,
  val energyEv: Double,
  val bindingEnergyEv: Double,
  val orbitalRadiusM: Double,
  val orbitalSpeedMps: Double,
  val beta: Double,
  val totalDegeneracyWithSpin: Int,
  val scopeNote: String,
)

/** Photon transition diagnostics between hydrogenic levels `nUpper -> nLower`. */
data class AtomicTransitionResult(
  val modelTier: AtomicModelTier,
  val nUpper: Int,
  val nLower: Int,
  val atomicNumberZ: Int,
  val photonEnergyJ: Double,
  val photonEnergyUncertaintyJ: Double,
  val photonEnergyEv: Double,
  val photonEnergyUncertaintyEv: Double,
  val frequencyHz: Double,
  val wavelengthM: Double,
  val wavelengthNm: Double,
  val wavenumberPerM: Double,
  val spectralSeries: String,
  val includesFineStructure: Boolean,
  val scopeNote: String,
)

/** Electric-dipole (E1) selection rule evaluation. */
data class SelectionRuleCheckResult(
  val allowedE1: Boolean,
  val deltaL: Int,
  val deltaML: Int,
  val deltaMS: Double,
  val deltaJ: Double?,
  val parityChanges: Boolean,
  val reason: String,
)

/** Full hydrogenic wavefunction evaluation `ψ_{nlm}(r, θ, φ) = R_{nl}(r) Y_l^m(θ, φ)`. */
data class HydrogenicWavefunctionResult(
  val modelTier: AtomicModelTier,
  val radialValueMNeg3Halves: Double,
  val sphericalHarmonicValue: Complex,
  val psiMNeg3Halves: Complex,
  val probabilityDensityPerM3: Double,
  val radialProbabilityDensityPerM: Double,
  val scopeNote: String,
)

/** Leading `O((Zα)^4)` Dirac–Pauli fine-structure correction for hydrogenic `(n, l, j)`. */
data class FineStructureResult(
  val modelTier: AtomicModelTier,
  val n: Int,
  val l: Int,
  val j: Double,
  val atomicNumberZ: Int,
  val unperturbedEnergyEv: Double,
  val relativisticKineticAndDarwinEv: Double,
  val spinOrbitEv: Double,
  val totalShiftEv: Double,
  val totalShiftHz: Double,
  val zAlpha: Double,
  val perturbationValid: Boolean,
  val scopeNote: String,
)

/** Magnetic-dipole hyperfine splitting diagnostics. */
data class HyperfineSplittingResult(
  val modelTier: AtomicModelTier,
  val energyShiftJ: Double,
  val energyShiftEv: Double,
  val frequencyHz: Double,
  val wavelengthM: Double?,
  val scopeNote: String,
)

/** Zeeman / Paschen–Back magnetic field energy-shift evaluation. */
data class ZeemanEffectResult(
  val modelTier: AtomicModelTier,
  val regime: ZeemanRegime,
  val landeGJ: Double,
  val energyShiftJ: Double,
  val energyShiftEv: Double,
  val frequencyShiftHz: Double,
  val bohrMagnetonTimesBJ: Double,
  val scopeNote: String,
)

/** Linear (excited-state) or quadratic (ground-state) Stark shift in a static uniform electric field. */
data class StarkEffectResult(
  val modelTier: AtomicModelTier,
  val atomicNumberZ: Int,
  val n: Int,
  val energyShiftJ: Double,
  val energyShiftEv: Double,
  val frequencyShiftHz: Double,
  val polarizabilitySI: Double?,
  val scopeNote: String,
)

/** Two-level thermal equilibrium population ratio from Boltzmann statistics. */
data class BoltzmannPopulationResult(
  val modelTier: AtomicModelTier,
  val upperOverLowerRatio: Double,
  val lowerFraction: Double,
  val upperFraction: Double,
  val temperatureK: Double,
)

/** Subshell occupancy entry in standard Aufbau notation. */
data class SubshellOccupancy(
  val n: Int,
  val l: Int,
  val label: String,
  val electrons: Int,
)

/** Idealized Madelung–Aufbau ground-state electron configuration. */
data class ElectronConfigurationResult(
  val modelTier: AtomicModelTier,
  val atomicNumberZ: Int,
  val notation: String,
  val subshells: List<SubshellOccupancy>,
  val scopeNote: String,
)
