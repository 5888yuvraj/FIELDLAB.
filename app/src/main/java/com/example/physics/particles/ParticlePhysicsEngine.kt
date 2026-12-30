package com.example.physics.particles

import com.example.physics.foundations.FourMomentum
import com.example.physics.foundations.FourVector
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import com.example.physics.relativity.RelativityEngine
import com.example.physics.relativity.RelativityResult
import com.example.physics.relativity.ThresholdEnergyResult
import com.example.physics.relativity.TwoBodyDecayResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM introductory particle-physics engine grounded strictly in authoritative Branch Q
 * group **`Q-G`** (`Particle physics`, `Q91–Q105`, grouped outline per `DQI-001` — no fabricated Q IDs).
 *
 * **Reuse & realism boundaries:**
 * - Reuses EF-2 [FourVector], [FourMomentum], [PhysicalConstants] and EF-13 [RelativityEngine]
 *   (`twoBodyCollision`, `fixedTargetThresholdEnergy`, `twoBodyDecay`, `timeDilationAndLengthContraction`).
 * - [STANDARD_MODEL_CATALOGUE] is a **small, internally consistent reference catalogue** (quarks,
 *   leptons, gauge/scalar bosons, and representative hadrons) — NOT a complete experimental PDG database.
 * - Explicitly does NOT implement QFT amplitudes, renormalization, lattice QCD, event generators,
 *   detector simulations, or MSW matter neutrino oscillations.
 */
object ParticlePhysicsEngine {
  /** Exact conversion: 1 MeV in joules. */
  const val MEV_IN_JOULES: Double = 1.0e6 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES

  /** Exact conversion: 1 GeV in joules. */
  const val GEV_IN_JOULES: Double = 1.0e9 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES

  /** Exact conversion: 1 barn in square meters (`1 b = 1e-28 m²`). */
  const val BARN_IN_M2: Double = 1.0e-28

  /** Standard Model electroweak vacuum expectation value `v ≈ 246.22 GeV`. */
  const val HIGGS_VEV_GEV: Double = 246.22

  private val M_E_MEV =
    (PhysicalConstants.ELECTRON_MASS_KG * PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C) / MEV_IN_JOULES
  private val M_P_MEV =
    (PhysicalConstants.PROTON_MASS_KG * PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C) / MEV_IN_JOULES
  private val M_N_MEV =
    (PhysicalConstants.NEUTRON_MASS_KG * PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C) / MEV_IN_JOULES

  /** Small, internally consistent Standard Model reference catalogue (NOT a full experimental database). */
  val STANDARD_MODEL_CATALOGUE: Map<String, ParticleSpec> = listOf(
    // Quarks
    ParticleSpec("u", "u", "Up quark", ParticleFamily.QUARK, 2.2, 1, +2, +1, feelsStrong = true, feelsEm = true),
    ParticleSpec("d", "d", "Down quark", ParticleFamily.QUARK, 4.7, 1, -1, +1, feelsStrong = true, feelsEm = true),
    ParticleSpec("s", "s", "Strange quark", ParticleFamily.QUARK, 95.0, 1, -1, +1, strangeness = -1, feelsStrong = true, feelsEm = true),
    ParticleSpec("c", "c", "Charm quark", ParticleFamily.QUARK, 1275.0, 1, +2, +1, charm = +1, feelsStrong = true, feelsEm = true),
    ParticleSpec("b", "b", "Bottom quark", ParticleFamily.QUARK, 4180.0, 1, -1, +1, bottomness = -1, feelsStrong = true, feelsEm = true),
    ParticleSpec("t", "t", "Top quark", ParticleFamily.QUARK, 173_000.0, 1, +2, +1, topness = +1, feelsStrong = true, feelsEm = true),
    // Leptons
    ParticleSpec("e-", "e⁻", "Electron", ParticleFamily.LEPTON, M_E_MEV, 1, -3, 0, leptonE = +1, feelsEm = true),
    ParticleSpec("nu_e", "νₑ", "Electron neutrino", ParticleFamily.LEPTON, 0.0, 1, 0, 0, leptonE = +1),
    ParticleSpec("mu-", "μ⁻", "Muon", ParticleFamily.LEPTON, 105.658375, 1, -3, 0, leptonMu = +1, feelsEm = true),
    ParticleSpec("nu_mu", "ν_μ", "Muon neutrino", ParticleFamily.LEPTON, 0.0, 1, 0, 0, leptonMu = +1),
    ParticleSpec("tau-", "τ⁻", "Tau", ParticleFamily.LEPTON, 1776.86, 1, -3, 0, leptonTau = +1, feelsEm = true),
    ParticleSpec("nu_tau", "ν_τ", "Tau neutrino", ParticleFamily.LEPTON, 0.0, 1, 0, 0, leptonTau = +1),
    // Gauge & Scalar Bosons
    ParticleSpec("gamma", "γ", "Photon", ParticleFamily.GAUGE_BOSON, 0.0, 2, 0, 0, isSelfConjugate = true, feelsEm = true, feelsWeak = false),
    ParticleSpec("g", "g", "Gluon", ParticleFamily.GAUGE_BOSON, 0.0, 2, 0, 0, isSelfConjugate = true, feelsStrong = true, feelsWeak = false),
    ParticleSpec("W+", "W⁺", "W⁺ boson", ParticleFamily.GAUGE_BOSON, 80_377.0, 2, +3, 0, feelsEm = true),
    ParticleSpec("Z0", "Z⁰", "Z⁰ boson", ParticleFamily.GAUGE_BOSON, 91_187.6, 2, 0, 0, isSelfConjugate = true),
    ParticleSpec("H0", "H⁰", "Higgs boson", ParticleFamily.SCALAR_BOSON, 125_250.0, 0, 0, 0, isSelfConjugate = true),
    // Representative Composite Hadrons
    ParticleSpec("p", "p", "Proton", ParticleFamily.BARYON, M_P_MEV, 1, +3, +3, feelsStrong = true, feelsEm = true, valenceQuarkIds = listOf("u", "u", "d")),
    ParticleSpec("n", "n", "Neutron", ParticleFamily.BARYON, M_N_MEV, 1, 0, +3, feelsStrong = true, feelsEm = false, valenceQuarkIds = listOf("u", "d", "d")),
    ParticleSpec("pi+", "π⁺", "Positive pion", ParticleFamily.MESON, 139.57039, 0, +3, 0, feelsStrong = true, feelsEm = true, valenceQuarkIds = listOf("u", "anti_d")),
    ParticleSpec("pi0", "π⁰", "Neutral pion", ParticleFamily.MESON, 134.9768, 0, 0, 0, isSelfConjugate = true, feelsStrong = true, feelsEm = false, valenceQuarkIds = listOf("u", "anti_u")),
    ParticleSpec("K+", "K⁺", "Positive kaon", ParticleFamily.MESON, 493.677, 0, +3, 0, strangeness = +1, feelsStrong = true, feelsEm = true, valenceQuarkIds = listOf("u", "anti_s")),
    ParticleSpec("K0", "K⁰", "Neutral kaon", ParticleFamily.MESON, 497.611, 0, 0, 0, strangeness = +1, feelsStrong = true, feelsEm = false, valenceQuarkIds = listOf("d", "anti_s")),
    ParticleSpec("Lambda0", "Λ⁰", "Lambda baryon", ParticleFamily.BARYON, 1115.683, 1, 0, +3, strangeness = -1, feelsStrong = true, feelsEm = false, valenceQuarkIds = listOf("u", "d", "s")),
    ParticleSpec("J/psi", "J/ψ", "J/psi charmonium", ParticleFamily.MESON, 3096.900, 2, 0, 0, isSelfConjugate = true, feelsStrong = true, feelsEm = false, valenceQuarkIds = listOf("c", "anti_c")),
  ).associateBy { it.id }

  /** Looks up a particle (including `anti_<id>` antiparticles such as `anti_u`, `anti_e-`, `anti_p`). */
  fun lookup(id: String): ParticleResult<ParticleSpec> {
    STANDARD_MODEL_CATALOGUE[id]?.let { return ParticleResult.Ok(it) }
    if (id.startsWith("anti_")) {
      val baseId = id.removePrefix("anti_")
      val base = STANDARD_MODEL_CATALOGUE[baseId]
        ?: return ParticleResult.Err(ParticleFailure.UnknownParticle("Unknown base particle '$baseId' for '$id'"))
      return ParticleResult.Ok(antiparticleOf(base))
    }
    return ParticleResult.Err(ParticleFailure.UnknownParticle("Unknown particle id '$id'"))
  }

  /** Returns the exact charge-conjugate antiparticle (or self for self-conjugate bosons/mesons). */
  fun antiparticleOf(particle: ParticleSpec): ParticleSpec {
    if (particle.isSelfConjugate) return particle
    val flippedQuarks = particle.valenceQuarkIds.map { qId ->
      if (qId.startsWith("anti_")) qId.removePrefix("anti_") else "anti_$qId"
    }
    val newId = if (particle.isAntiparticle) particle.id.removePrefix("anti_") else "anti_${particle.id}"
    return particle.copy(
      id = newId,
      symbol = "${particle.symbol}̄",
      name = if (particle.isAntiparticle) particle.name.removePrefix("Anti-") else "Anti-${particle.name}",
      chargeTimes3 = -particle.chargeTimes3,
      baryonTimes3 = -particle.baryonTimes3,
      leptonE = -particle.leptonE,
      leptonMu = -particle.leptonMu,
      leptonTau = -particle.leptonTau,
      strangeness = -particle.strangeness,
      charm = -particle.charm,
      bottomness = -particle.bottomness,
      topness = -particle.topness,
      isAntiparticle = !particle.isAntiparticle,
      valenceQuarkIds = flippedQuarks,
    )
  }

  /** Verifies that a composite hadron's valence quark composition reproduces its quantum numbers. */
  fun verifyQuarkComposition(particle: ParticleSpec): ParticleResult<QuarkCompositionCheckResult> {
    if (particle.valenceQuarkIds.isEmpty()) {
      return ParticleResult.Err(ParticleFailure.InvalidInput("Particle '${particle.id}' has no valence quark list"))
    }
    var q3 = 0
    var b3 = 0
    var s = 0
    var c = 0
    var bt = 0
    var t = 0
    for (qId in particle.valenceQuarkIds) {
      val q = when (val r = lookup(qId)) {
        is ParticleResult.Ok -> r.value
        is ParticleResult.Err -> return r
      }
      q3 += q.chargeTimes3
      b3 += q.baryonTimes3
      s += q.strangeness
      c += q.charm
      bt += q.bottomness
      t += q.topness
    }
    val ok = q3 == particle.chargeTimes3 && b3 == particle.baryonTimes3 &&
      s == particle.strangeness && c == particle.charm && bt == particle.bottomness && t == particle.topness
    val detail = if (ok) {
      "Valence quark sum matches exact quantum numbers"
    } else {
      "Mismatch between summed quarks (Q3=$q3, B3=$b3, S=$s, C=$c) and particle (${particle.id})"
    }
    return ParticleResult.Ok(
      QuarkCompositionCheckResult(
        modelTier = ParticleModelTier.EXACT_CONSERVATION_LAW,
        isConsistent = ok,
        valenceQuarks = particle.valenceQuarkIds,
        expectedChargeTimes3 = particle.chargeTimes3,
        summedChargeTimes3 = q3,
        expectedBaryonTimes3 = particle.baryonTimes3,
        summedBaryonTimes3 = b3,
        expectedStrangeness = particle.strangeness,
        summedStrangeness = s,
        expectedCharm = particle.charm,
        summedCharm = c,
        detail = detail,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Q97–Q99: Exact Conservation Laws & Interaction-Dependent Selection Rules
  // -------------------------------------------------------------------------

  /**
   * Audits exact conservation laws (`Q`, `B`, `L_total`, fermion parity) and interaction-dependent
   * flavor rules (`L_e, L_μ, L_τ` without oscillations; `S, C, B', T` in strong/EM vs weak).
   */
  fun checkReactionConservation(
    initial: List<ParticleSpec>,
    final: List<ParticleSpec>,
    interaction: FundamentalInteraction? = null,
  ): ParticleResult<ConservationCheckResult> {
    if (initial.isEmpty() || final.isEmpty()) {
      return ParticleResult.Err(ParticleFailure.InvalidInput("Initial and final particle lists must be non-empty"))
    }
    val dQ3 = final.sumOf { it.chargeTimes3 } - initial.sumOf { it.chargeTimes3 }
    val dB3 = final.sumOf { it.baryonTimes3 } - initial.sumOf { it.baryonTimes3 }
    val dL = final.sumOf { it.leptonTotal } - initial.sumOf { it.leptonTotal }
    val dLe = final.sumOf { it.leptonE } - initial.sumOf { it.leptonE }
    val dLmu = final.sumOf { it.leptonMu } - initial.sumOf { it.leptonMu }
    val dLtau = final.sumOf { it.leptonTau } - initial.sumOf { it.leptonTau }
    val dS = final.sumOf { it.strangeness } - initial.sumOf { it.strangeness }
    val dC = final.sumOf { it.charm } - initial.sumOf { it.charm }
    val dBot = final.sumOf { it.bottomness } - initial.sumOf { it.bottomness }
    val dTop = final.sumOf { it.topness } - initial.sumOf { it.topness }
    val fInit = initial.count { it.isFermion } % 2
    val fFinal = final.count { it.isFermion } % 2
    val fermionOk = fInit == fFinal

    val exactOk = dQ3 == 0 && dB3 == 0 && dL == 0 && fermionOk
    val leptonFlavOk = dLe == 0 && dLmu == 0 && dLtau == 0
    val quarkFlavOk = dS == 0 && dC == 0 && dBot == 0 && dTop == 0
    val notes = mutableListOf<String>()
    if (dQ3 != 0) notes.add("Electric charge violated (ΔQ = ${dQ3 / 3.0})")
    if (dB3 != 0) notes.add("Baryon number violated (ΔB = ${dB3 / 3.0})")
    if (dL != 0) notes.add("Total lepton number violated (ΔL = $dL)")
    if (!fermionOk) notes.add("Fermion/angular-momentum parity violated")
    if (!leptonFlavOk) notes.add("Individual lepton flavour changes (requires weak/oscillation; neglected without mixing)")
    if (!quarkFlavOk) notes.add("Quark flavour changes (ΔS=$dS, ΔC=$dC, ΔB'=$dBot, ΔT=$dTop): forbidden in strong/EM, allowed in weak")

    val allParticipants = initial + final
    val hasLeptonsOrPhoton = allParticipants.any { it.family == ParticleFamily.LEPTON || it.id == "gamma" }
    val hasNeutrino = allParticipants.any { it.id.contains("nu_") }
    val suggested = when {
      !exactOk -> null
      !quarkFlavOk || hasNeutrino -> FundamentalInteraction.WEAK
      !hasLeptonsOrPhoton && allParticipants.all { it.feelsStrong } -> FundamentalInteraction.STRONG
      else -> FundamentalInteraction.ELECTROMAGNETIC
    }
    val flavorOkForInter = when (interaction) {
      FundamentalInteraction.STRONG -> quarkFlavOk && leptonFlavOk && allParticipants.all { it.feelsStrong }
      FundamentalInteraction.ELECTROMAGNETIC -> quarkFlavOk && leptonFlavOk && !hasNeutrino
      FundamentalInteraction.WEAK -> true
      null -> quarkFlavOk
    }
    return ParticleResult.Ok(
      ConservationCheckResult(
        modelTier = if (interaction != null) ParticleModelTier.INTERACTION_SELECTION_RULE else ParticleModelTier.EXACT_CONSERVATION_LAW,
        exactLawsConserved = exactOk,
        flavorRulesConservedForInteraction = flavorOkForInter,
        allowedForInteraction = exactOk && flavorOkForInter,
        chargeDeltaTimes3 = dQ3,
        baryonDeltaTimes3 = dB3,
        leptonTotalDelta = dL,
        fermionParityConserved = fermionOk,
        leptonFlavourConserved = leptonFlavOk,
        strangenessDelta = dS,
        charmDelta = dC,
        bottomnessDelta = dBot,
        topnessDelta = dTop,
        suggestedInteraction = suggested,
        notes = notes,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Q100–Q102: Kinematics, Mandelstam, Luminosity, Branching & Decay Length
  // -------------------------------------------------------------------------

  /** Converts particle rest mass in MeV/c² to kg. */
  fun massKgFromMevPerC2(massMevPerC2: Double): Double =
    (massMevPerC2 * MEV_IN_JOULES) / (PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C)

  /** Computes center-of-momentum energy `√s` for two four-momenta by reusing EF-13 [RelativityEngine.twoBodyCollision]. */
  fun centerOfMassEnergy(p1: FourVector, p2: FourVector): ParticleResult<CenterOfMassEnergyResult> {
    return when (val r = RelativityEngine.twoBodyCollision(p1, p2)) {
      is RelativityResult.Ok -> ParticleResult.Ok(
        CenterOfMassEnergyResult(
          modelTier = ParticleModelTier.EXACT_SR_KINEMATICS,
          totalFourMomentum = r.value.totalFourMomentum,
          sqrtSJ = r.value.cmEnergyJ,
          sqrtSGev = r.value.cmEnergyJ / GEV_IN_JOULES,
        ),
      )
      is RelativityResult.Err -> ParticleResult.Err(ParticleFailure.KinematicsError("CM energy failed: ${r.failure}"))
    }
  }

  /**
   * Computes Mandelstam invariants `s = (p1+p2)²c²`, `t = (p1-p3)²c²`, `u = (p1-p4)²c²`
   * (with `(+,-,-,-)` metric signature) and verifies the sum rule `s + t + u = Σ m_i² c⁴`.
   */
  fun mandelstamInvariants(p1: FourVector, p2: FourVector, p3: FourVector, p4: FourVector): ParticleResult<MandelstamResult> {
    val c2 = PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C
    val s = (p1 + p2).intervalSquared() * c2
    val t = (p1 - p3).intervalSquared() * c2
    val u = (p1 - p4).intervalSquared() * c2
    val sumMassSqC4 = (p1.intervalSquared() + p2.intervalSquared() + p3.intervalSquared() + p4.intervalSquared()) * c2
    val denom = max(1e-30, abs(sumMassSqC4) + abs(s))
    val err = abs((s + t + u) - sumMassSqC4) / denom
    val g2 = GEV_IN_JOULES * GEV_IN_JOULES
    return ParticleResult.Ok(
      MandelstamResult(
        modelTier = ParticleModelTier.EXACT_SR_KINEMATICS,
        sJ2 = s,
        tJ2 = t,
        uJ2 = u,
        sGev2 = s / g2,
        tGev2 = t / g2,
        uGev2 = u / g2,
        sqrtSGev = sqrt(max(0.0, s)) / GEV_IN_JOULES,
        sumRuleExpectedJ2 = sumMassSqC4,
        sumRuleRelativeError = err,
      ),
    )
  }

  /** Delegates two-body decay kinematics directly to EF-13 [RelativityEngine.twoBodyDecay]. */
  fun twoBodyDecayKinematics(
    parentMassMevPerC2: Double,
    daughter1MassMevPerC2: Double,
    daughter2MassMevPerC2: Double,
    emissionDir: Vec3 = Vec3(1.0, 0.0, 0.0),
  ): RelativityResult<TwoBodyDecayResult> = RelativityEngine.twoBodyDecay(
    parentMassKg = massKgFromMevPerC2(parentMassMevPerC2),
    daughter1MassKg = massKgFromMevPerC2(daughter1MassMevPerC2),
    daughter2MassKg = massKgFromMevPerC2(daughter2MassMevPerC2),
    emissionDir = emissionDir,
  )

  /** Delegates fixed-target threshold energy directly to EF-13 [RelativityEngine.fixedTargetThresholdEnergy]. */
  fun fixedTargetThresholdMev(
    projectileMassMevPerC2: Double,
    targetMassMevPerC2: Double,
    productTotalMassMevPerC2: Double,
  ): RelativityResult<ThresholdEnergyResult> = RelativityEngine.fixedTargetThresholdEnergy(
    projectileMassKg = massKgFromMevPerC2(projectileMassMevPerC2),
    targetMassKg = massKgFromMevPerC2(targetMassMevPerC2),
    productTotalMassKg = massKgFromMevPerC2(productTotalMassMevPerC2),
  )

  /** Luminosity, cross-section, event-rate (`R = L σ`), and optional integrated event yield. */
  fun luminosityEventRate(
    luminosityPerM2S: Double,
    crossSectionBarn: Double,
    runDurationS: Double? = null,
  ): ParticleResult<EventRateResult> {
    if (!luminosityPerM2S.isFinite() || luminosityPerM2S < 0.0 || !crossSectionBarn.isFinite() || crossSectionBarn < 0.0) {
      return ParticleResult.Err(ParticleFailure.InvalidInput("Luminosity and cross section must be finite and >= 0"))
    }
    if (runDurationS != null && (!runDurationS.isFinite() || runDurationS < 0.0)) {
      return ParticleResult.Err(ParticleFailure.InvalidInput("runDurationS must be finite and >= 0"))
    }
    val sigmaM2 = crossSectionBarn * BARN_IN_M2
    val rate = luminosityPerM2S * sigmaM2
    val intLumInvB = runDurationS?.let { luminosityPerM2S * it * BARN_IN_M2 }
    val events = runDurationS?.let { rate * it }
    return ParticleResult.Ok(
      EventRateResult(
        modelTier = ParticleModelTier.PHENOMENOLOGICAL_CROSS_SECTION,
        crossSectionM2 = sigmaM2,
        eventRatePerS = rate,
        integratedLuminosityInvBarn = intLumInvB,
        expectedEvents = events,
      ),
    )
  }

  /** Total decay width, mean lifetime `τ = ℏ / Γ_tot`, and branching ratios from partial widths (J). */
  fun branchingRatiosAndLifetime(partialWidthsJ: DoubleArray): ParticleResult<BranchingRatioResult> {
    if (partialWidthsJ.isEmpty() || partialWidthsJ.any { !it.isFinite() || it < 0.0 }) {
      return ParticleResult.Err(ParticleFailure.InvalidInput("Partial widths must be non-empty, finite, and >= 0"))
    }
    val total = partialWidthsJ.sum()
    if (total <= 0.0) {
      return ParticleResult.Err(ParticleFailure.InvalidInput("Total decay width must be > 0"))
    }
    val tau = PhysicalConstants.REDUCED_PLANCK_HBAR / total
    val br = DoubleArray(partialWidthsJ.size) { i -> partialWidthsJ[i] / total }
    return ParticleResult.Ok(
      BranchingRatioResult(
        modelTier = ParticleModelTier.EXACT_CONSERVATION_LAW,
        totalWidthJ = total,
        totalWidthMev = total / MEV_IN_JOULES,
        meanLifetimeS = tau,
        branchingRatios = br,
      ),
    )
  }

  /** Relativistic laboratory decay length `L_lab = β γ c τ_0` reusing EF-13 [RelativityEngine.timeDilationAndLengthContraction]. */
  fun relativisticDecayLength(
    properLifetimeS: Double,
    beta: Double,
    travelDistanceM: Double? = null,
  ): ParticleResult<DecayLengthResult> {
    if (!properLifetimeS.isFinite() || properLifetimeS <= 0.0 || !beta.isFinite() || beta < 0.0 || beta >= 1.0) {
      return ParticleResult.Err(ParticleFailure.InvalidInput("Require tau0 > 0 and beta in [0, 1)"))
    }
    if (travelDistanceM != null && (!travelDistanceM.isFinite() || travelDistanceM < 0.0)) {
      return ParticleResult.Err(ParticleFailure.InvalidInput("travelDistanceM must be finite and >= 0"))
    }
    val td = when (val r = RelativityEngine.timeDilationAndLengthContraction(properLifetimeS, 1.0, beta)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return ParticleResult.Err(ParticleFailure.KinematicsError("Time dilation failed: ${r.failure}"))
    }
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val lProper = c * properLifetimeS
    val lLab = beta * td.gamma * lProper
    val surv = travelDistanceM?.let { d ->
      if (lLab == 0.0) (if (d == 0.0) 1.0 else 0.0) else {
        val ratio = d / lLab
        if (ratio > 745.0) 0.0 else exp(-ratio)
      }
    }
    return ParticleResult.Ok(
      DecayLengthResult(
        modelTier = ParticleModelTier.EXACT_SR_KINEMATICS,
        beta = beta,
        gamma = td.gamma,
        properDecayLengthM = lProper,
        labDecayLengthM = lLab,
        survivalProbabilityAtDistance = surv,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Q103–Q105: Higgs Tree-Level Couplings & Two-Flavour Neutrino Oscillations
  // -------------------------------------------------------------------------

  /** Introductory tree-level Standard Model Higgs coupling relation (`y_f = √2 m_f / v`, `g_HVV = 2 m_V² / v`). */
  fun higgsTreeLevelCoupling(
    particleMassGevPerC2: Double,
    isFermion: Boolean,
    vevGev: Double = HIGGS_VEV_GEV,
  ): ParticleResult<HiggsCouplingResult> {
    if (!particleMassGevPerC2.isFinite() || particleMassGevPerC2 < 0.0 || !vevGev.isFinite() || vevGev <= 0.0) {
      return ParticleResult.Err(ParticleFailure.InvalidInput("Require finite mass >= 0 and vevGev > 0"))
    }
    return ParticleResult.Ok(
      HiggsCouplingResult(
        modelTier = ParticleModelTier.TREE_LEVEL_HIGGS_RELATION,
        vevGev = vevGev,
        yukawaCoupling = if (isFermion) sqrt(2.0) * particleMassGevPerC2 / vevGev else null,
        bosonMassSquaredOverVGev = if (!isFermion) 2.0 * particleMassGevPerC2 * particleMassGevPerC2 / vevGev else null,
        scopeNote = "Tree-level SM Higgs mechanism relation using v=$vevGev GeV (radiative corrections excluded)",
      ),
    )
  }

  /**
   * Two-flavour vacuum neutrino oscillation formula derived directly from SI constants:
   * `Δ = (Δm² c⁴) L / (4 ℏ c E)`, `P(ν_α → ν_β) = sin²(2θ) sin²(Δ)`.
   */
  fun twoFlavourNeutrinoOscillation(
    deltaMSqEv2: Double,
    mixingAngleThetaRad: Double,
    baselineKm: Double,
    neutrinoEnergyGev: Double,
  ): ParticleResult<NeutrinoOscillationResult> {
    if (!deltaMSqEv2.isFinite() || !mixingAngleThetaRad.isFinite() || !baselineKm.isFinite() || baselineKm < 0.0 ||
      !neutrinoEnergyGev.isFinite() || neutrinoEnergyGev <= 0.0
    ) {
      return ParticleResult.Err(ParticleFailure.InvalidInput("Require finite inputs with baselineKm >= 0 and E > 0"))
    }
    val eV = PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    val hbarC = PhysicalConstants.REDUCED_PLANCK_HBAR * PhysicalConstants.SPEED_OF_LIGHT_C
    // Δm² c⁴ in J²; L in m; E in J
    val dm2J2 = deltaMSqEv2 * eV * eV
    val lM = baselineKm * 1_000.0
    val eJ = neutrinoEnergyGev * GEV_IN_JOULES
    val phase = (dm2J2 * lM) / (4.0 * hbarC * eJ)
    val sin2T = sin(2.0 * mixingAngleThetaRad)
    val sinD = sin(phase)
    val pApp = (sin2T * sin2T * sinD * sinD).coerceIn(0.0, 1.0)
    val oscLenKm = if (deltaMSqEv2 == 0.0) {
      Double.POSITIVE_INFINITY
    } else {
      ((4.0 * PI * hbarC * eJ) / abs(dm2J2)) / 1_000.0
    }
    return ParticleResult.Ok(
      NeutrinoOscillationResult(
        modelTier = ParticleModelTier.TWO_FLAVOUR_VACUUM_OSCILLATION,
        oscillationPhaseRad = phase,
        appearanceProbability = pApp,
        survivalProbability = 1.0 - pApp,
        oscillationLengthKm = oscLenKm,
        scopeNote = "Two-flavour vacuum oscillation (exact SI constants; reproduces 1.26693 Δm²[eV²] L[km]/E[GeV]; no MSW matter effect)",
      ),
    )
  }
}
