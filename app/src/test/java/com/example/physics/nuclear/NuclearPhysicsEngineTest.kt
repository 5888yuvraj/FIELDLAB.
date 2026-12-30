package com.example.physics.nuclear

import com.example.physics.foundations.PhysicalConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp
import kotlin.math.ln

class NuclearPhysicsEngineTest {

  private fun <T> ok(r: NuclearResult<T>): T = when (r) {
    is NuclearResult.Ok -> r.value
    is NuclearResult.Err -> error("Unexpected NuclearResult.Err(${r.failure::class.simpleName}): ${r.failure.message}")
  }

  @Test
  fun nuclideClassificationRadiusDensityAndBindingEnergy() {
    val c12 = Nuclide(6, 12, "C")
    val c14 = Nuclide(6, 14, "C")
    val n14 = Nuclide(7, 14, "N")
    val o16 = Nuclide(8, 16, "O")
    assertEquals(NuclideRelation.ISOTOPE, NuclearPhysicsEngine.classifyRelation(c12, c14))
    assertEquals(NuclideRelation.ISOBAR, NuclearPhysicsEngine.classifyRelation(c14, n14))
    assertEquals(NuclideRelation.ISOTONE, NuclearPhysicsEngine.classifyRelation(c14, o16))
    assertEquals(NuclideRelation.SAME_NUCLIDE, NuclearPhysicsEngine.classifyRelation(c12, c12))

    // Constant nuclear density scaling: R(8A) = 2 R(A)
    val r27 = ok(NuclearPhysicsEngine.nuclearRadius(27))
    val r216 = ok(NuclearPhysicsEngine.nuclearRadius(216))
    assertEquals(2.0, r216.radiusFm / r27.radiusFm, 1e-12)
    assertEquals(r27.approximateMassDensityKgPerM3, r216.approximateMassDensityKgPerM3, 1e-12 * r27.approximateMassDensityKgPerM3)
    assertTrue(r27.approximateMassDensityKgPerM3 > 1e17 && r27.approximateMassDensityKgPerM3 < 5e17)

    // He-4 explicit atomic mass binding energy: ~28.30 MeV (~7.07 MeV/nucleon)
    val he4 = Nuclide(2, 4, "He")
    val beHe4 = ok(NuclearPhysicsEngine.bindingEnergyFromAtomicMass(he4, 4.002_603_254))
    assertEquals(NuclearModelTier.EXPLICIT_MASS_INPUT, beHe4.modelTier)
    assertTrue(beHe4.isBound)
    assertEquals(28.296, beHe4.bindingEnergyMev, 0.01)
    assertEquals(7.074, beHe4.bindingEnergyPerNucleonMev, 0.01)

    // SEMF curve peaks near Fe-56 (~8.7 MeV/nucleon), lower for O-16 and U-238
    val semfO16 = ok(NuclearPhysicsEngine.semiEmpiricalMassFormula(o16))
    val semfFe56 = ok(NuclearPhysicsEngine.semiEmpiricalMassFormula(Nuclide(26, 56, "Fe")))
    val semfU238 = ok(NuclearPhysicsEngine.semiEmpiricalMassFormula(Nuclide(92, 238, "U")))
    assertEquals(NuclearModelTier.SEMF_LIQUID_DROP, semfFe56.modelTier)
    assertTrue(semfFe56.bindingEnergyPerNucleonMev > semfO16.bindingEnergyPerNucleonMev)
    assertTrue(semfFe56.bindingEnergyPerNucleonMev > semfU238.bindingEnergyPerNucleonMev)
    assertEquals(8.7, semfFe56.bindingEnergyPerNucleonMev, 0.3)
    assertEquals(26.0, semfFe56.mostStableZForA, 1.5)
  }

  @Test
  fun decayQValuesAlphaBetaGammaAndPositronThreshold() {
    // U-238 -> Th-234 + He-4 alpha decay Q ~ 4.27 MeV
    val alpha = ok(NuclearPhysicsEngine.alphaDecayQValue(238, 238.050_788_26, 234.043_601_2, 4.002_603_254))
    assertTrue(alpha.energeticallyAllowed)
    assertEquals(4.27, alpha.qValueMev, 0.02)
    assertEquals(alpha.qValueMev * 234.0 / 238.0, alpha.emittedParticleKineticEnergyMev!!, 1e-10)
    assertEquals(alpha.qValueMev, alpha.emittedParticleKineticEnergyMev!! + alpha.daughterRecoilEnergyMev!!, 1e-10)

    // Beta-minus C-14 -> N-14: Q ~ 0.156 MeV
    val bm = ok(NuclearPhysicsEngine.betaMinusQValue(14.003_241_988, 14.003_074_004))
    assertTrue(bm.energeticallyAllowed)
    assertEquals(0.1565, bm.qValueMev, 0.005)

    // Beta-plus requires > 2 m_e c^2 (~1.022 MeV) atomic mass difference; reject smaller diff while EC is allowed
    val mP = 11.000_5
    val mD = 11.000_0 // deltaM = 0.0005 u ~ 0.466 MeV < 1.022 MeV
    val bp = ok(NuclearPhysicsEngine.betaPlusQValue(mP, mD))
    val ec = ok(NuclearPhysicsEngine.electronCaptureQValue(mP, mD))
    assertFalse(bp.energeticallyAllowed)
    assertTrue(ec.energeticallyAllowed)

    // Gamma recoil is tiny compared to 1 MeV nuclear transition
    val eGamJ = 1.0 * NuclearPhysicsEngine.MEV_IN_JOULES
    val mFe56Kg = 56.0 * PhysicalConstants.ATOMIC_MASS_CONSTANT_KG
    val gam = ok(NuclearPhysicsEngine.gammaTransition(eGamJ, mFe56Kg))
    assertEquals(1.0, gam.photonEnergyMev, 1e-4)
    assertTrue(gam.recoilEnergyEv > 5.0 && gam.recoilEnergyEv < 15.0)
  }

  @Test
  fun exponentialDecayAndBatemanChainsConserveTotalNuclei() {
    val n0 = 1.0e12
    val tHalf = 100.0
    val dHalf = ok(NuclearPhysicsEngine.exponentialDecay(n0, tHalf, tHalf))
    assertEquals(0.5 * n0, dHalf.remainingNuclei, 1e-3)
    assertEquals(tHalf / ln(2.0), dHalf.meanLifetimeS, 1e-10)
    assertEquals(dHalf.activityBq / NuclearPhysicsEngine.CURIE_IN_BQ, dHalf.activityCuries, 1e-15)

    // Cancellation-safe tiny t check: decayed ~ N0 * lambda * t
    val tiny = ok(NuclearPhysicsEngine.exponentialDecay(n0, 1.0e12, 1.0))
    assertEquals(n0 * (ln(2.0) / 1.0e12), tiny.decayedNuclei, 1e-8)

    // 3-stage distinct Bateman chain (terminal stable daughter)
    val l1 = 0.1
    val l2 = 0.03
    val t = 15.0
    val chain = ok(NuclearPhysicsEngine.solveDecayChainBateman(n0, doubleArrayOf(l1, l2, 0.0), t))
    assertFalse(chain.usedEqualRateLimit)
    assertTrue(chain.conservationError < 1e-12)
    val pops = chain.copyPopulations()
    val exactN2 = n0 * (l1 / (l2 - l1)) * (exp(-l1 * t) - exp(-l2 * t))
    assertEquals(n0 * exp(-l1 * t), pops[0], 1e-12 * n0)
    assertEquals(exactN2, pops[1], 1e-12 * n0)

    // Equal-rate confluent Erlang/Poisson limit: N_2(t) = N0 * (l*t) * exp(-l*t)
    val eqChain = ok(NuclearPhysicsEngine.solveDecayChainBateman(n0, doubleArrayOf(0.05, 0.05, 0.0), 10.0))
    assertTrue(eqChain.usedEqualRateLimit)
    assertTrue(eqChain.conservationError < 1e-12)
    val lt = 0.5
    assertEquals(n0 * lt * exp(-lt), eqChain.copyPopulations()[1], 1e-12 * n0)
  }

  @Test
  fun reactionsFissionFusionAttenuationCountingStatsAndDose() {
    // D + T -> He-4 + n exothermic fusion: Q ~ 17.59 MeV
    val d = Nuclide(1, 2, "H")
    val tr = Nuclide(1, 3, "H")
    val he4 = Nuclide(2, 4, "He")
    val n = Nuclide(0, 1, "n")
    val dt = ok(
      NuclearPhysicsEngine.nuclearReaction(
        projectile = d, projectileMassU = 2.014_101_778,
        target = tr, targetMassU = 3.016_049_282,
        products = listOf(he4 to 4.002_603_254, n to NuclearPhysicsEngine.NEUTRON_MASS_U),
      ),
    )
    assertTrue(dt.chargeConserved && dt.nucleonNumberConserved && dt.isExothermic)
    assertEquals(17.59, dt.qValueMev, 0.05)
    assertEquals(0.0, dt.thresholdKineticEnergyLabMev, 1e-12)

    // Four-factor reactor criticality
    assertEquals(1.0, ok(NuclearPhysicsEngine.fourFactorKeff(2.0, 1.0, 0.8, 0.625, 1.0)), 1e-12)

    // Neutron attenuation: HVL gives exact 50% transmission
    val att0 = ok(NuclearPhysicsEngine.neutronAttenuation(1.0e28, 10.0, 0.0))
    val attHvl = ok(NuclearPhysicsEngine.neutronAttenuation(1.0e28, 10.0, att0.halfValueLayerM))
    assertEquals(0.5, attHvl.transmittedFraction, 1e-12)

    // Counting statistics & Poisson PMF
    val p0 = ok(NuclearPhysicsEngine.poissonCountingPmf(0, 3.0))
    assertEquals(exp(-3.0), p0, 1e-14)
    assertTrue(ok(NuclearPhysicsEngine.samplePoissonCounts(25.0, seed = 7L)) >= 0)
    val cs = ok(NuclearPhysicsEngine.countingStatistics(1200.0, 10.0, 200.0, 10.0, detectorEfficiency = 0.5))
    assertEquals(1000.0, cs.netCounts, 1e-12)
    assertEquals(200.0, cs.inferredActivityBq!!, 1e-12)

    // Radiation dose definitions
    val dose = ok(NuclearPhysicsEngine.radiationDose(2.0, 1.0, radiationWeightingWR = 20.0, tissueWeightingWT = 0.12))
    assertEquals(2.0, dose.absorbedDoseGy, 1e-12)
    assertEquals(40.0, dose.equivalentDoseSv, 1e-12)
    assertNotNull(dose.effectiveDoseSv)
    assertEquals(4.8, dose.effectiveDoseSv!!, 1e-12)

    // Invalid inputs
    assertTrue(NuclearPhysicsEngine.nuclearRadius(0) is NuclearResult.Err)
    assertTrue(NuclearPhysicsEngine.exponentialDecay(100.0, -1.0, 1.0) is NuclearResult.Err)
  }
}
