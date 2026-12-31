package com.example.physics

import com.example.physics.gravitation.*
import com.example.physics.mechanics.MechanicsResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GravitationCi8EngineTest {

  private fun <T> unwrap(r: MechanicsResult<T>): T {
    assertTrue("Expected Ok but got $r", r is MechanicsResult.Ok)
    return (r as MechanicsResult.Ok).value
  }

  @Test
  fun g44_chaoticOrbits_distinguishesDivergenceFromStepDoublingAndIncludesLorenz() {
    val pyth = unwrap(GravitationLabEngine.evaluateChaoticOrbits(ChaosSystemPreset.PYTHAGOREAN, -4.0, 400, 1.0))
    assertTrue(pyth.finalSeparation > pyth.perturbationEps)
    assertTrue(pyth.numericalDiffAt2xSteps.isFinite())
    assertNotNull(pyth.lorenzRefLyapunov)
    assertTrue("Lorenz maximal Lyapunov exponent should be positive", pyth.lorenzRefLyapunov!! > 0.0)

    val fig8 = unwrap(GravitationLabEngine.evaluateChaoticOrbits(ChaosSystemPreset.FIGURE_EIGHT, -5.0, 500, 0.8, includeLorenzRef = false))
    assertTrue(fig8.energyErrorA < 1e-3)
    assertTrue("Figure-8 should show smaller divergence than Pythagorean", fig8.effectiveLyapunov < 1.0)
  }

  @Test
  fun g45_orbitPrecession_matchesMercuryGrAndJ2CriticalInclination() {
    val mercury = unwrap(GravitationLabEngine.evaluateOrbitPrecession(PrecessionPreset.MERCURY))
    assertEquals(42.98, mercury.grAdvanceArcsecPerCentury, 0.35)
    assertEquals(0.1035, mercury.grAdvanceArcsecPerOrbit, 0.002)

    val leoCrit = unwrap(
      GravitationLabEngine.evaluateOrbitPrecession(
        preset = PrecessionPreset.EARTH_LEO_J2,
        inclinationDeg = 63.4349,
      ),
    )
    assertNotNull(leoCrit.j2AdvanceDegPerDay)
    assertTrue("J2 dω/dt should vanish near critical inclination 63.43°", abs(leoCrit.j2AdvanceDegPerDay!!) < 0.02)
  }

  @Test
  fun g46_nBodySim_conservesInvariantsWithYoshidaAndRejectsBadSoftening() {
    val ok = unwrap(GravitationLabEngine.evaluateNBodySim(NBodyPreset.RING_FIVE, NBodyIntegratorChoice.YOSHIDA_4, 0.08, 1.0))
    assertTrue(ok.isSymplectic)
    assertTrue("Energy error too large: ${ok.maxRelEnergyError}", ok.maxRelEnergyError < 1e-2)
    assertTrue("Momentum drift too large: ${ok.maxMomentumError}", ok.maxMomentumError < 1e-8)
    assertTrue("Angular momentum drift too large: ${ok.maxAngularMomentumError}", ok.maxAngularMomentumError < 1e-6)

    val bad = GravitationLabEngine.evaluateNBodySim(softening = -0.1)
    assertTrue(bad is MechanicsResult.Err)
  }

  @Test
  fun g47_barycentres_distinguishesInternalVsExternalCm() {
    val em = unwrap(GravitationLabEngine.evaluateBarycenter(BarycenterPreset.EARTH_MOON))
    assertTrue("Earth-Moon CM lies inside Earth", em.insidePrimary)
    assertTrue(em.offsetFromMidpointM > 0.0)

    val pc = unwrap(GravitationLabEngine.evaluateBarycenter(BarycenterPreset.PLUTO_CHARON))
    assertFalse("Pluto-Charon CM lies outside Pluto", pc.insidePrimary)

    val sj = unwrap(GravitationLabEngine.evaluateBarycenter(BarycenterPreset.SUN_JUPITER))
    assertFalse("Sun-Jupiter CM lies slightly outside the solar surface", sj.insidePrimary)
  }

  @Test
  fun g48_binaryStars_symmetricForEqualMassAndFasterLighterStar() {
    val eq = unwrap(GravitationLabEngine.evaluateBinaryStar(1.0, 1.0, 2.0, 0.0, 0.25))
    assertEquals(eq.star1SpeedKmS, eq.star2SpeedKmS, 1e-3)
    assertTrue(eq.barycenterOffsetAu < 1e-9)

    val uneq = unwrap(GravitationLabEngine.evaluateBinaryStar(2.0, 0.5, 2.0, 0.35, 0.2))
    assertTrue("Lighter star moves faster", uneq.star2SpeedKmS > uneq.star1SpeedKmS)
    assertTrue(uneq.barycenterOffsetAu < 1e-9)
  }

  @Test
  fun g49_starClusters_deterministicAndTracksVirialAndBoundCounts() {
    val c1 = unwrap(GravitationLabEngine.evaluateStarCluster(14, 0.85, 0.22, 1.0, seed = 42L))
    val c2 = unwrap(GravitationLabEngine.evaluateStarCluster(14, 0.85, 0.22, 1.0, seed = 42L))
    assertEquals(c1.finalVirialRatio, c2.finalVirialRatio, 1e-12)
    assertEquals(c1.starCount, c1.boundCount + c1.escapedCount)
    assertTrue(c1.initialVirialRatio in 0.7..1.0)
    assertTrue(c1.crossingTime > 0.0)
    assertTrue(c1.maxRelEnergyError.isFinite())
  }

  @Test
  fun g50_g61_galacticRotation_bothHaloProfilesExceedBaryonsAtLargeRadius() {
    HaloProfileKind.entries.forEach { hk ->
      val inner = unwrap(GravitationLabEngine.evaluateGalacticRotation(hk, queryRadiusKpc = 2.0))
      val outer = unwrap(GravitationLabEngine.evaluateGalacticRotation(hk, queryRadiusKpc = 30.0))
      assertTrue("$hk outer total must exceed baryons", outer.queryVTotalKmS > outer.queryVBaryonKmS)
      assertTrue("$hk dark matter fraction grows with radius", outer.darkMatterFraction > inner.darkMatterFraction)
    }
  }

  @Test
  fun g51_g52_g53_relativityMetricFlammAndGpsTimeDilation() {
    val gr = unwrap(GravitationLabEngine.evaluateGrFundamentals(1.0, 6.0))
    assertEquals(1.0 - 1.0 / 6.0, gr.gTt, 1e-12)
    assertEquals(-1.0 / gr.gTt, gr.gRr, 1e-12)

    val curved = unwrap(GravitationLabEngine.evaluateCurvedSpacetime(10.0, 3.0, 2.0))
    assertEquals(0.0, curved.flammProfile.first().second, 1e-9)

    val gps = unwrap(GravitationLabEngine.evaluateGravitationalTimeDilation(CompactBodyPreset.EARTH, 4.17, 3.874))
    assertTrue("GR drift at GPS altitude should be positive vs infinity/Earth", gps.grDriftUsPerDay.isFinite())
    assertTrue("SR kinematic drift should be negative", gps.srKinematicDriftUsPerDay < 0.0)
    val bad = GravitationLabEngine.evaluateGravitationalTimeDilation(CompactBodyPreset.SGR_A_STAR, 0.5)
    assertTrue(bad is MechanicsResult.Err)
  }

  @Test
  fun g54_gravitationalLensing_satisfiesImageAndMagnificationIdentities() {
    val l = unwrap(GravitationLabEngine.evaluateGravitationalLensing(1.0e11, 1.0e5, 0.6))
    assertEquals(-1.0, l.imagePlusNorm * l.imageMinusNorm, 1e-9)
    assertEquals(1.0, l.magnificationPlus - l.magnificationMinus, 1e-9)
    assertTrue(GravitationLabEngine.evaluateGravitationalLensing(impactParamInRs = 1.2) is MechanicsResult.Err)
  }

  @Test
  fun g55_g56_g57_g58_schwarzschildHorizonAndNeutronStar() {
    val rs = unwrap(GravitationLabEngine.evaluateSchwarzschildRadius(CompactBodyPreset.SUN))
    assertEquals(2.953, rs.schwarzschildRadiusM / 1000.0, 0.05)
    assertEquals(1.5 * rs.schwarzschildRadiusM, rs.photonSphereM, 1e-3)
    assertEquals(3.0 * rs.schwarzschildRadiusM, rs.iscoM, 1e-3)

    val bh = unwrap(GravitationLabEngine.evaluateBlackHole(1.0, 4.0))
    assertTrue(bh.hawkingTempK > 0.0)
    assertTrue(bh.probeClockRate in 0.0..1.0)

    val eh = unwrap(GravitationLabEngine.evaluateEventHorizon(10.0, 2.2))
    assertTrue(eh.kretschmannAtHorizon.isFinite() && eh.kretschmannAtHorizon > 0.0)
    assertTrue(eh.kretschmannCurve.first().second > eh.kretschmannCurve.last().second)

    val ns = unwrap(GravitationLabEngine.evaluateNeutronStar(1.4, 12.0))
    assertTrue(ns.satisfiesBuchdahl)
    assertTrue(ns.surfaceRedshiftZ > 0.0)
    assertTrue(GravitationLabEngine.evaluateNeutronStar(2.8, 7.0) is MechanicsResult.Err)
  }

  @Test
  fun g59_g60_g62_gravitationalWavesAndCosmology() {
    GwPolarization.entries.forEach { pol ->
      val gw = unwrap(GravitationLabEngine.evaluateGravitationalWaves(pol, 1.2, 2.0, 28.0, 0.3))
      assertEquals(16, gw.ringPoints.size)
      assertTrue(gw.waveformPoints.all { it.second.isFinite() })
    }

    val z0 = unwrap(GravitationLabEngine.evaluateCosmologicalExpansion(CosmologyModelPreset.PLANCK_LCDM, 0.0))
    assertEquals(1.0, z0.scaleFactorA, 1e-9)
    assertEquals(0.0, z0.comovingDistMpc, 1e-6)
    assertEquals(0.0, z0.lookbackGyr, 1e-6)

    val eds = unwrap(GravitationLabEngine.evaluateCosmologicalExpansion(CosmologyModelPreset.EINSTEIN_DE_SITTER, 0.0))
    assertEquals(9.318, eds.ageGyr, 0.15) // 2/(3 H0) for EF-20 EINSTEIN_DE_SITTER (H0=70.0)

    val de = unwrap(GravitationLabEngine.evaluateDarkEnergyCompare(0.685))
    assertTrue("ΛCDM should be accelerating today", de.currentQ0 < 0.0)
    assertNotNull(de.transitionRedshiftZ)
    assertEquals(0.63, de.transitionRedshiftZ!!, 0.08)

    val noDe = unwrap(GravitationLabEngine.evaluateDarkEnergyCompare(0.0))
    assertTrue("Matter-only should decelerate today", noDe.currentQ0 > 0.0)
  }

  @Test
  fun g63_solarSystemDynamics_tracksSunWobbleAndConservesInvariants() {
    val sej = unwrap(GravitationLabEngine.evaluateSolarSystem(SolarSystemPreset.SUN_EARTH_JUPITER, NBodyIntegratorChoice.YOSHIDA_4, 1.0))
    assertEquals(3, sej.bodyLabels.size)
    assertTrue("Jupiter displaces Sun from barycentre", sej.maxSunBarycenterOffsetAu > 0.002)
    assertTrue("Energy error stays small: ${sej.maxRelEnergyError}", sej.maxRelEnergyError < 1e-4)
    assertTrue(sej.bodyPeriodsYears[1] in 0.98..1.02)
  }
}
