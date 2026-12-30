package com.example.physics.particles

import com.example.physics.foundations.FourVector
import kotlin.math.abs

/**
 * Explicit model and data-provenance tier for [ParticlePhysicsEngine] outputs.
 *
 * Grounded strictly in authoritative Branch Q group **`Q-G`** (`Particle physics`, `Q91–Q105`,
 * grouped outline per `DQI-001` — no fabricated individual Q concept IDs).
 */
enum class ParticleModelTier(val label: String) {
  MODEL_CATALOGUE_REFERENCE("Small internally consistent Standard Model reference catalogue (not full PDG DB)"),
  EXACT_CONSERVATION_LAW("Exact symmetry conservation check (Q, B, L_total, fermion parity)"),
  INTERACTION_SELECTION_RULE("Interaction-dependent flavor symmetry rule (EM/strong vs weak)"),
  EXACT_SR_KINEMATICS("Exact special-relativistic kinematics (reusing EF-2/EF-13)"),
  PHENOMENOLOGICAL_CROSS_SECTION("Dimensional luminosity / cross-section / branching-ratio bookkeeping"),
  TREE_LEVEL_HIGGS_RELATION("Introductory tree-level Standard Model Higgs coupling relation"),
  TWO_FLAVOUR_VACUUM_OSCILLATION("Two-flavour vacuum neutrino oscillation formula (no MSW matter effect)"),
}

/** Standard Model particle family taxonomy. */
enum class ParticleFamily {
  QUARK,
  LEPTON,
  GAUGE_BOSON,
  SCALAR_BOSON,
  MESON,
  BARYON,
}

/** Fundamental interaction categories. */
enum class FundamentalInteraction {
  STRONG,
  ELECTROMAGNETIC,
  WEAK,
}

/** Typed failure taxonomy for [ParticlePhysicsEngine]. */
sealed class ParticleFailure(val message: String) {
  class InvalidInput(message: String) : ParticleFailure(message)
  class UnknownParticle(message: String) : ParticleFailure(message)
  class KinematicsError(message: String) : ParticleFailure(message)
}

/** Explicit result wrapper matching EF-2–EF-15 conventions. */
sealed class ParticleResult<out T> {
  data class Ok<T>(val value: T) : ParticleResult<T>()
  data class Err(val failure: ParticleFailure) : ParticleResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("ParticleResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/**
 * Immutable particle quantum-number descriptor using **thirds** (`chargeTimes3`, `baryonTimes3`)
 * so fractional quark charges and baryon numbers remain exact with zero floating-point drift.
 */
data class ParticleSpec(
  val id: String,
  val symbol: String,
  val name: String,
  val family: ParticleFamily,
  val massMevPerC2: Double,
  val spinTimes2: Int,
  val chargeTimes3: Int,
  val baryonTimes3: Int,
  val leptonE: Int = 0,
  val leptonMu: Int = 0,
  val leptonTau: Int = 0,
  val strangeness: Int = 0,
  val charm: Int = 0,
  val bottomness: Int = 0,
  val topness: Int = 0,
  val isAntiparticle: Boolean = false,
  val isSelfConjugate: Boolean = false,
  val feelsStrong: Boolean = false,
  val feelsEm: Boolean = false,
  val feelsWeak: Boolean = true,
  val valenceQuarkIds: List<String> = emptyList(),
  val provenanceNote: String = "Reference Standard Model catalogue entry (not full experimental PDG database)",
) {
  val chargeE: Double get() = chargeTimes3 / 3.0
  val baryonNumber: Double get() = baryonTimes3 / 3.0
  val leptonTotal: Int get() = leptonE + leptonMu + leptonTau
  val spin: Double get() = spinTimes2 / 2.0
  val isFermion: Boolean get() = (abs(spinTimes2) % 2) == 1
  val isComposite: Boolean get() = family == ParticleFamily.MESON || family == ParticleFamily.BARYON
}

/** Quark-composition consistency verification for composite hadrons. */
data class QuarkCompositionCheckResult(
  val modelTier: ParticleModelTier,
  val isConsistent: Boolean,
  val valenceQuarks: List<String>,
  val expectedChargeTimes3: Int,
  val summedChargeTimes3: Int,
  val expectedBaryonTimes3: Int,
  val summedBaryonTimes3: Int,
  val expectedStrangeness: Int,
  val summedStrangeness: Int,
  val expectedCharm: Int,
  val summedCharm: Int,
  val detail: String,
)

/** Reaction conservation-law and flavor-symmetry diagnostic. */
data class ConservationCheckResult(
  val modelTier: ParticleModelTier,
  val exactLawsConserved: Boolean,
  val flavorRulesConservedForInteraction: Boolean,
  val allowedForInteraction: Boolean,
  val chargeDeltaTimes3: Int,
  val baryonDeltaTimes3: Int,
  val leptonTotalDelta: Int,
  val fermionParityConserved: Boolean,
  val leptonFlavourConserved: Boolean,
  val strangenessDelta: Int,
  val charmDelta: Int,
  val bottomnessDelta: Int,
  val topnessDelta: Int,
  val suggestedInteraction: FundamentalInteraction?,
  val notes: List<String>,
)

/** Mandelstam relativistic scattering invariants `(s, t, u)` with sum-rule check. */
data class MandelstamResult(
  val modelTier: ParticleModelTier,
  val sJ2: Double,
  val tJ2: Double,
  val uJ2: Double,
  val sGev2: Double,
  val tGev2: Double,
  val uGev2: Double,
  val sqrtSGev: Double,
  val sumRuleExpectedJ2: Double,
  val sumRuleRelativeError: Double,
)

/** Luminosity, cross-section, event-rate, and expected-yield diagnostics. */
data class EventRateResult(
  val modelTier: ParticleModelTier,
  val crossSectionM2: Double,
  val eventRatePerS: Double,
  val integratedLuminosityInvBarn: Double?,
  val expectedEvents: Double?,
)

/** Total decay width, mean lifetime, and branching ratios from partial widths. */
class BranchingRatioResult internal constructor(
  val modelTier: ParticleModelTier,
  val totalWidthJ: Double,
  val totalWidthMev: Double,
  val meanLifetimeS: Double,
  private val branchingRatios: DoubleArray,
) {
  fun copyBranchingRatios(): DoubleArray = branchingRatios.copyOf()
}

/** Relativistic laboratory decay length and survival probability over distance `d`. */
data class DecayLengthResult(
  val modelTier: ParticleModelTier,
  val beta: Double,
  val gamma: Double,
  val properDecayLengthM: Double,
  val labDecayLengthM: Double,
  val survivalProbabilityAtDistance: Double?,
)

/** Two-flavour vacuum neutrino oscillation probabilities. */
data class NeutrinoOscillationResult(
  val modelTier: ParticleModelTier,
  val oscillationPhaseRad: Double,
  val appearanceProbability: Double,
  val survivalProbability: Double,
  val oscillationLengthKm: Double,
  val scopeNote: String,
)

/** Tree-level Higgs coupling estimate for fermions (`y_f`) or gauge bosons (`g_HVV`). */
data class HiggsCouplingResult(
  val modelTier: ParticleModelTier,
  val vevGev: Double,
  val yukawaCoupling: Double?,
  val bosonMassSquaredOverVGev: Double?,
  val scopeNote: String,
)

/** Collider vs fixed-target available center-of-momentum energy `√s`. */
data class CenterOfMassEnergyResult(
  val modelTier: ParticleModelTier,
  val totalFourMomentum: FourVector,
  val sqrtSJ: Double,
  val sqrtSGev: Double,
)
