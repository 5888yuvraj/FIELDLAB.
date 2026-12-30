package com.example.physics.particles

import com.example.physics.foundations.FourMomentum
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import com.example.physics.relativity.RelativityResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class ParticlePhysicsEngineTest {

  private fun <T> ok(r: ParticleResult<T>): T = when (r) {
    is ParticleResult.Ok -> r.value
    is ParticleResult.Err -> error("Unexpected ParticleResult.Err(${r.failure::class.simpleName}): ${r.failure.message}")
  }

  @Test
  fun catalogueAntiparticlesAndQuarkCompositionConsistency() {
    // Every composite hadron in the reference catalogue must match its valence quark sum exactly
    for (p in ParticlePhysicsEngine.STANDARD_MODEL_CATALOGUE.values) {
      if (p.isComposite) {
        val chk = ok(ParticlePhysicsEngine.verifyQuarkComposition(p))
        assertTrue("Quark mismatch for ${p.id}: ${chk.detail}", chk.isConsistent)
      }
    }

    // Antiparticle inversion
    val p = ok(ParticlePhysicsEngine.lookup("p"))
    val pbar = ok(ParticlePhysicsEngine.lookup("anti_p"))
    assertEquals(-p.chargeTimes3, pbar.chargeTimes3)
    assertEquals(-p.baryonTimes3, pbar.baryonTimes3)
    assertTrue(pbar.isAntiparticle)
    assertTrue(ok(ParticlePhysicsEngine.verifyQuarkComposition(pbar)).isConsistent)

    // Self-conjugate boson maps to itself
    val photon = ok(ParticlePhysicsEngine.lookup("gamma"))
    assertEquals(photon, ParticlePhysicsEngine.antiparticleOf(photon))
    assertTrue(ParticlePhysicsEngine.lookup("nonexistent") is ParticleResult.Err)
  }

  @Test
  fun reactionConservationAndInteractionSelectionRules() {
    val p = ok(ParticlePhysicsEngine.lookup("p"))
    val n = ok(ParticlePhysicsEngine.lookup("n"))
    val e = ok(ParticlePhysicsEngine.lookup("e-"))
    val eBar = ok(ParticlePhysicsEngine.lookup("anti_e-"))
    val nuE = ok(ParticlePhysicsEngine.lookup("nu_e"))
    val nuEBar = ok(ParticlePhysicsEngine.lookup("anti_nu_e"))
    val gamma = ok(ParticlePhysicsEngine.lookup("gamma"))
    val lambda0 = ok(ParticlePhysicsEngine.lookup("Lambda0"))
    val piMinus = ok(ParticlePhysicsEngine.lookup("anti_pi+"))

    // Neutron beta decay: n -> p + e- + nu_e_bar (weak allowed, EM/strong forbidden)
    val betaWeak = ok(ParticlePhysicsEngine.checkReactionConservation(listOf(n), listOf(p, e, nuEBar), FundamentalInteraction.WEAK))
    assertTrue(betaWeak.allowedForInteraction)
    assertEquals(FundamentalInteraction.WEAK, betaWeak.suggestedInteraction)
    val betaEm = ok(ParticlePhysicsEngine.checkReactionConservation(listOf(n), listOf(p, e, nuEBar), FundamentalInteraction.ELECTROMAGNETIC))
    assertFalse(betaEm.allowedForInteraction)

    // e- + e+ -> gamma + gamma (EM allowed)
    val annih = ok(ParticlePhysicsEngine.checkReactionConservation(listOf(e, eBar), listOf(gamma, gamma), FundamentalInteraction.ELECTROMAGNETIC))
    assertTrue(annih.allowedForInteraction)
    assertEquals(FundamentalInteraction.ELECTROMAGNETIC, annih.suggestedInteraction)

    // Lambda0 -> p + pi- (Delta S = +1: weak allowed, strong forbidden)
    val lamWeak = ok(ParticlePhysicsEngine.checkReactionConservation(listOf(lambda0), listOf(p, piMinus), FundamentalInteraction.WEAK))
    val lamStrong = ok(ParticlePhysicsEngine.checkReactionConservation(listOf(lambda0), listOf(p, piMinus), FundamentalInteraction.STRONG))
    assertTrue(lamWeak.allowedForInteraction)
    assertEquals(+1, lamWeak.strangenessDelta)
    assertFalse(lamStrong.allowedForInteraction)

    // Proton decay p -> e+ + pi0 violates B & L (exact laws)
    val pi0 = ok(ParticlePhysicsEngine.lookup("pi0"))
    val forbidden = ok(ParticlePhysicsEngine.checkReactionConservation(listOf(p), listOf(eBar, pi0)))
    assertFalse(forbidden.exactLawsConserved)
    assertFalse(forbidden.allowedForInteraction)

    // Electron + proton -> neutron + nu_e allowed weakly
    val ec = ok(ParticlePhysicsEngine.checkReactionConservation(listOf(e, p), listOf(n, nuE), FundamentalInteraction.WEAK))
    assertTrue(ec.allowedForInteraction)
  }

  @Test
  fun kinematicsMandelstamThresholdsLuminosityBranchingAndDecayLength() {
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val mP = PhysicalConstants.PROTON_MASS_KG
    val mPi0Mev = ok(ParticlePhysicsEngine.lookup("pi0")).massMevPerC2

    // Elastic head-on CM scattering Mandelstam sum rule: s + t + u = 4 m_p^2 c^4
    val pMom = Vec3(5.0 * mP * c, 0.0, 0.0)
    val p1 = FourMomentum.fromMassAndMomentum(mP, pMom)
    val p2 = FourMomentum.fromMassAndMomentum(mP, -pMom)
    val p3 = FourMomentum.fromMassAndMomentum(mP, Vec3(0.0, 5.0 * mP * c, 0.0)) // 90 deg scatter
    val p4 = FourMomentum.fromMassAndMomentum(mP, Vec3(0.0, -5.0 * mP * c, 0.0))
    val mand = ok(ParticlePhysicsEngine.mandelstamInvariants(p1, p2, p3, p4))
    assertTrue("Sum rule err=${mand.sumRuleRelativeError}", mand.sumRuleRelativeError < 1e-12)
    assertEquals(mand.tJ2, mand.uJ2, 1e-12 * abs(mand.sJ2))
    assertTrue(mand.tJ2 < 0.0)

    // CM energy matches sqrt(s)
    val cm = ok(ParticlePhysicsEngine.centerOfMassEnergy(p1, p2))
    assertEquals(mand.sqrtSGev, cm.sqrtSGev, 1e-11)

    // pi0 -> gamma + gamma decay via EF-13 RelativityEngine
    val dec = ParticlePhysicsEngine.twoBodyDecayKinematics(mPi0Mev, 0.0, 0.0)
    assertTrue(dec is RelativityResult.Ok)
    val dVal = (dec as RelativityResult.Ok).value
    assertEquals(0.5 * mPi0Mev, dVal.daughter1EnergyJ / ParticlePhysicsEngine.MEV_IN_JOULES, 1e-9)

    // Fixed-target p + p -> 4 p threshold kinetic energy = 6 m_p c^2
    val mPMev = ok(ParticlePhysicsEngine.lookup("p")).massMevPerC2
    val th = ParticlePhysicsEngine.fixedTargetThresholdMev(mPMev, mPMev, 4.0 * mPMev)
    assertTrue(th is RelativityResult.Ok)
    assertEquals(6.0 * mPMev, (th as RelativityResult.Ok).value.thresholdKineticEnergyJ / ParticlePhysicsEngine.MEV_IN_JOULES, 1e-6)

    // Luminosity: 1e38 m^-2 s^-1 * 1 barn (1e-28 m^2) = 1e10 Hz
    val ev = ok(ParticlePhysicsEngine.luminosityEventRate(1e38, 1.0, 100.0))
    assertEquals(1e10, ev.eventRatePerS, 1e-2)
    assertEquals(1e12, ev.expectedEvents!!, 1.0)

    // Branching ratios sum to 1 and lifetime tau = hbar / Gamma_tot
    val br = ok(ParticlePhysicsEngine.branchingRatiosAndLifetime(doubleArrayOf(3.0e-15, 1.0e-15)))
    assertEquals(1.0, br.copyBranchingRatios().sum(), 1e-14)
    assertEquals(0.75, br.copyBranchingRatios()[0], 1e-14)
    assertEquals(PhysicalConstants.REDUCED_PLANCK_HBAR / 4.0e-15, br.meanLifetimeS, 1e-32)

    // Relativistic muon decay length at beta=0.99 (~gamma=7.089) >> proper decay length c*tau0
    val dl = ok(ParticlePhysicsEngine.relativisticDecayLength(2.19698e-6, 0.99, 1000.0))
    assertTrue(dl.labDecayLengthM > 6.5 * dl.properDecayLengthM)
    assertEquals(Math.exp(-1000.0 / dl.labDecayLengthM), dl.survivalProbabilityAtDistance!!, 1e-12)
  }

  @Test
  fun higgsCouplingsAndNeutrinoOscillations() {
    // Top quark Yukawa coupling y_t ~ 1.0
    val top = ok(ParticlePhysicsEngine.higgsTreeLevelCoupling(173.0, isFermion = true))
    assertEquals(1.0, top.yukawaCoupling!!, 0.02)
    val wBos = ok(ParticlePhysicsEngine.higgsTreeLevelCoupling(80.377, isFermion = false))
    assertNotNull(wBos.bosonMassSquaredOverVGev)

    // Neutrino oscillation: maximal mixing at first oscillation maximum (phase = pi/2) -> P_app = 1
    val osc0 = ok(ParticlePhysicsEngine.twoFlavourNeutrinoOscillation(2.5e-3, PI / 4.0, 0.0, 1.0))
    assertEquals(0.0, osc0.appearanceProbability, 1e-15)
    assertEquals(1.0, osc0.survivalProbability, 1e-15)

    // Check coefficient ~1.26693 * dm2 * L / E
    val dm2 = 2.5e-3
    val lKm = 500.0
    val eGev = 1.0
    val osc = ok(ParticlePhysicsEngine.twoFlavourNeutrinoOscillation(dm2, PI / 4.0, lKm, eGev))
    assertEquals(1.26693 * dm2 * lKm / eGev, osc.oscillationPhaseRad, 1e-4)
    assertEquals(1.0, osc.appearanceProbability + osc.survivalProbability, 1e-15)
  }
}
