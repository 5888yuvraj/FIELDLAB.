package com.example.physics.nuclear

/**
 * Explicit model and data-provenance tier for [NuclearPhysicsEngine] outputs.
 *
 * Grounded strictly in authoritative Branch Q group **`Q-F`** (`Nuclear physics`, `Q76–Q90`,
 * grouped outline per `DQI-001` — no fabricated individual Q concept IDs).
 */
enum class NuclearModelTier(val label: String) {
  EXACT_CONSERVATION_LAW("Exact conservation law or analytical identity"),
  EXPLICIT_MASS_INPUT("Exact kinematics/energetics from caller-supplied empirical mass inputs"),
  SEMF_LIQUID_DROP("Semi-empirical mass formula (Bethe–Weizsäcker liquid-drop approximation)"),
  EXPONENTIAL_DECAY_EXACT("Exact analytical exponential decay / Bateman chain solution"),
  SIMPLIFIED_NEUTRON_TRANSPORT("Simplified monoenergetic macroscopic cross-section attenuation"),
  SIMPLIFIED_REACTOR_MODEL("Simplified four-factor reactor criticality estimate"),
  POISSON_COUNTING_STATS("Poisson / normal-approx radioactive counting statistics"),
  SIMPLIFIED_DOSIMETRY("Definition-based absorbed / equivalent / effective radiation dose"),
}

/** Nuclide pair classification. */
enum class NuclideRelation {
  SAME_NUCLIDE,
  ISOTOPE,
  ISOBAR,
  ISOTONE,
  UNRELATED,
}

/** Nuclear beta/alpha decay mode tags. */
enum class NuclearDecayMode {
  ALPHA,
  BETA_MINUS,
  BETA_PLUS,
  ELECTRON_CAPTURE,
  GAMMA,
}

/** Typed failure taxonomy for [NuclearPhysicsEngine]. */
sealed class NuclearFailure(val message: String) {
  class InvalidInput(message: String) : NuclearFailure(message)
  class ConservationViolation(message: String) : NuclearFailure(message)
  class OutOfValidityDomain(message: String) : NuclearFailure(message)
}

/** Explicit result wrapper matching EF-2–EF-14 engine conventions. */
sealed class NuclearResult<out T> {
  data class Ok<T>(val value: T) : NuclearResult<T>()
  data class Err(val failure: NuclearFailure) : NuclearResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("NuclearResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Immutable nuclide composition descriptor `(Z, A)`. */
data class Nuclide(
  val protonsZ: Int,
  val massNumberA: Int,
  val symbol: String? = null,
) {
  init {
    require(protonsZ >= 0) { "protonsZ must be >= 0, got $protonsZ" }
    require(massNumberA >= protonsZ && massNumberA >= 1) {
      "massNumberA ($massNumberA) must be >= protonsZ ($protonsZ) and >= 1"
    }
  }

  val neutronsN: Int get() = massNumberA - protonsZ
  val notation: String get() = if (symbol != null) "${massNumberA}${symbol}(Z=$protonsZ)" else "A=$massNumberA, Z=$protonsZ"
}

/** Semi-empirical mass formula (liquid-drop) parameter set in MeV. */
data class SemfParametersMev(
  val aV: Double = 15.75,
  val aS: Double = 17.80,
  val aC: Double = 0.711,
  val aA: Double = 23.70,
  val aP: Double = 11.18,
  val sourceNote: String = "Classic textbook Bethe–Weizsäcker coefficients (not a tabulated mass evaluation)",
)

/** Empirical nuclear size and constant-density estimate `R = r_0 A^{1/3}`. */
data class NuclearRadiusResult(
  val modelTier: NuclearModelTier,
  val radiusM: Double,
  val radiusFm: Double,
  val volumeM3: Double,
  val approximateMassDensityKgPerM3: Double,
  val nucleonNumberDensityPerFm3: Double,
  val scopeNote: String,
)

/** Mass defect and binding energy diagnostics. */
data class BindingEnergyResult(
  val modelTier: NuclearModelTier,
  val massDefectKg: Double,
  val massDefectU: Double,
  val bindingEnergyJ: Double,
  val bindingEnergyMev: Double,
  val bindingEnergyPerNucleonMev: Double,
  val isBound: Boolean,
  val scopeNote: String,
)

/** Semi-empirical mass formula decomposition. */
data class SemfResult(
  val modelTier: NuclearModelTier,
  val volumeTermMev: Double,
  val surfaceTermMev: Double,
  val coulombTermMev: Double,
  val asymmetryTermMev: Double,
  val pairingTermMev: Double,
  val totalBindingEnergyMev: Double,
  val bindingEnergyPerNucleonMev: Double,
  val predictedAtomicMassU: Double,
  val mostStableZForA: Double,
  val scopeNote: String,
)

/** Decay energetics and Q-value result. */
data class DecayQValueResult(
  val modelTier: NuclearModelTier,
  val mode: NuclearDecayMode,
  val qValueJ: Double,
  val qValueMev: Double,
  val energeticallyAllowed: Boolean,
  val emittedParticleKineticEnergyMev: Double?,
  val daughterRecoilEnergyMev: Double?,
  val scopeNote: String,
)

/** Gamma transition energy including nuclear recoil shift. */
data class GammaTransitionResult(
  val modelTier: NuclearModelTier,
  val transitionEnergyJ: Double,
  val photonEnergyJ: Double,
  val photonEnergyMev: Double,
  val recoilEnergyEv: Double,
  val wavelengthM: Double,
)

/** Exponential radioactive decay summary at elapsed time `t`. */
data class RadioactiveDecayResult(
  val modelTier: NuclearModelTier,
  val decayConstantPerS: Double,
  val halfLifeS: Double,
  val meanLifetimeS: Double,
  val remainingNuclei: Double,
  val decayedNuclei: Double,
  val survivingFraction: Double,
  val activityBq: Double,
  val activityCuries: Double,
)

/** Result of evaluating a multi-stage serial decay chain (Bateman equations). */
class DecayChainResult internal constructor(
  val modelTier: NuclearModelTier,
  val elapsedTimeS: Double,
  private val populations: DoubleArray,
  private val activitiesBq: DoubleArray,
  val totalNucleiConserved: Double,
  val conservationError: Double,
  val usedEqualRateLimit: Boolean,
  val scopeNote: String,
) {
  val stages: Int get() = populations.size
  fun copyPopulations(): DoubleArray = populations.copyOf()
  fun copyActivitiesBq(): DoubleArray = activitiesBq.copyOf()
}

/** Nuclear reaction conservation, Q-value, and relativistic threshold summary. */
data class NuclearReactionResult(
  val modelTier: NuclearModelTier,
  val chargeConserved: Boolean,
  val nucleonNumberConserved: Boolean,
  val qValueJ: Double,
  val qValueMev: Double,
  val isExothermic: Boolean,
  val thresholdKineticEnergyLabJ: Double,
  val thresholdKineticEnergyLabMev: Double,
  val scopeNote: String,
)

/** Macroscopic neutron/radiation attenuation summary. */
data class AttenuationResult(
  val modelTier: NuclearModelTier,
  val macroscopicCrossSectionPerM: Double,
  val meanFreePathM: Double,
  val halfValueLayerM: Double,
  val transmittedFraction: Double,
  val absorbedOrScatteredFraction: Double,
  val scopeNote: String,
)

/** Radioactive counting statistics and background-corrected net-rate uncertainty. */
data class CountingStatsResult(
  val modelTier: NuclearModelTier,
  val grossCounts: Double,
  val backgroundCountsScaled: Double,
  val netCounts: Double,
  val netCountUncertainty: Double,
  val netRatePerS: Double,
  val netRateUncertaintyPerS: Double,
  val inferredActivityBq: Double?,
  val inferredActivityUncertaintyBq: Double?,
  val relativeUncertainty: Double,
)

/** Radiation dosimetry summary (SI Gy & Sv). */
data class RadiationDoseResult(
  val modelTier: NuclearModelTier,
  val absorbedDoseGy: Double,
  val equivalentDoseSv: Double,
  val effectiveDoseSv: Double?,
  val scopeNote: String,
)
