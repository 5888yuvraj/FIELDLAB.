package com.example.physics.cosmology

import com.example.physics.statmech.StatMechResult
import com.example.physics.statmech.StatisticalMechanicsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

class CosmologyEngineTest {

  @Test
  fun einsteinDeSitterAnalyticalBenchmarks() {
    val eds = CosmologyParams.EINSTEIN_DE_SITTER
    val tH = CosmologyEngine.hubbleTimeGyr(eds.h0KmSPerMpc).getOrThrow()
    val dH = CosmologyEngine.hubbleDistanceMpc(eds.h0KmSPerMpc).getOrThrow()

    // Exact EdS age: t_0 = (2/3) t_H
    val t0 = CosmologyEngine.ageOfUniverseGyr(eds).getOrThrow()
    assertEquals((2.0 / 3.0) * tH, t0, 1e-6)

    // Exact EdS deceleration parameter: q(z) = 0.5 everywhere
    assertEquals(0.5, CosmologyEngine.decelerationParameterQ(eds, 0.0).getOrThrow(), 1e-12)
    assertEquals(0.5, CosmologyEngine.decelerationParameterQ(eds, 3.0).getOrThrow(), 1e-12)

    // Exact EdS comoving distance: D_C(z) = 2 D_H (1 - 1/√(1+z))
    val z = 2.0
    val dC = CosmologyEngine.comovingDistanceMpc(eds, z).getOrThrow()
    val dCExact = 2.0 * dH * (1.0 - 1.0 / sqrt(1.0 + z))
    assertEquals(dCExact, dC, 1e-4)

    // Exact EdS lookback time: t_L(z) = t_0 (1 - (1+z)^(-3/2))
    val tSummary = CosmologyEngine.cosmicTimeSummary(eds, z).getOrThrow()
    val tLExact = t0 * (1.0 - (1.0 + z).pow(-1.5))
    assertEquals(tLExact, tSummary.lookbackTimeGyr, 1e-6)
    assertEquals(t0 - tLExact, tSummary.ageAtZGyr, 1e-6)
  }

  @Test
  fun radiationAndMilneAnalyticalBenchmarks() {
    val rad = CosmologyParams.RADIATION_ONLY
    val tHRad = CosmologyEngine.hubbleTimeGyr(rad.h0KmSPerMpc).getOrThrow()
    // Exact radiation-only age: t_0 = (1/2) t_H, q(z) = 1.0
    assertEquals(0.5 * tHRad, CosmologyEngine.ageOfUniverseGyr(rad).getOrThrow(), 1e-6)
    assertEquals(1.0, CosmologyEngine.decelerationParameterQ(rad, 5.0).getOrThrow(), 1e-12)

    val milne = CosmologyParams.EMPTY_MILNE
    val tHMilne = CosmologyEngine.hubbleTimeGyr(milne.h0KmSPerMpc).getOrThrow()
    // Exact empty Milne universe: t_0 = t_H, q(z) = 0, D_M(z) = D_H sinh(ln(1+z)) = (D_H/2)((1+z) - 1/(1+z))
    assertEquals(tHMilne, CosmologyEngine.ageOfUniverseGyr(milne).getOrThrow(), 1e-6)
    assertEquals(0.0, CosmologyEngine.decelerationParameterQ(milne, 1.0).getOrThrow(), 1e-12)
    val dH = CosmologyEngine.hubbleDistanceMpc(milne.h0KmSPerMpc).getOrThrow()
    val dMilne = CosmologyEngine.distancesAtRedshift(milne, 1.0).getOrThrow()
    assertEquals(0.75 * dH, dMilne.transverseComovingDistanceMpc, 1e-4)
    assertTrue(dMilne.curvatureType.startsWith("Open"))
  }

  @Test
  fun flatLcdmDistancesAgeAndEtheringtonReciprocity() {
    val lcdm = CosmologyParams.PLANCK_FLAT_LCDM
    val diag0 = CosmologyEngine.friedmannDiagnostics(lcdm, 1.0).getOrThrow()
    assertTrue(abs(diag0.firstFriedmannResidual) < 1e-12)
    assertEquals(-0.527, diag0.decelerationParameterQ, 0.005)
    assertTrue("Critical density should be ~8.5e-27 kg/m³", diag0.criticalDensityKgPerM3 in 8e-27..9.5e-27)

    // Planck 2018-like age ≈ 13.79 Gyr
    val age0 = CosmologyEngine.ageOfUniverseGyr(lcdm).getOrThrow()
    assertEquals(13.79, age0, 0.1)

    // Luminosity distance at z = 1 ≈ 6790 Mpc; distance modulus ≈ 44.16 mag
    val d1 = CosmologyEngine.distancesAtRedshift(lcdm, 1.0).getOrThrow()
    assertEquals(6790.0, d1.luminosityDistanceMpc, 40.0)
    assertNotNull(d1.distanceModulusMag)
    assertEquals(44.16, d1.distanceModulusMag!!, 0.05)
    assertEquals(1.0, d1.etheringtonReciprocityRatio!!, 1e-12)
    assertTrue(d1.curvatureType.startsWith("Flat"))

    // Angular-diameter distance turnover: D_A(z=1.6) > D_A(z=0.5) and D_A(z=1.6) > D_A(z=5.0)
    val d05 = CosmologyEngine.distancesAtRedshift(lcdm, 0.5).getOrThrow()
    val d16 = CosmologyEngine.distancesAtRedshift(lcdm, 1.6).getOrThrow()
    val d50 = CosmologyEngine.distancesAtRedshift(lcdm, 5.0).getOrThrow()
    assertTrue(d16.angularDiameterDistanceMpc > d05.angularDiameterDistanceMpc)
    assertTrue(d16.angularDiameterDistanceMpc > d50.angularDiameterDistanceMpc)
  }

  @Test
  fun closedCurvatureAndRedshiftScaleFactorConsistency() {
    val closed = CosmologyParams(h0KmSPerMpc = 70.0, omegaM = 1.5, omegaR = 0.0, omegaLambda = 0.0)
    val dClosed = CosmologyEngine.distancesAtRedshift(closed, 1.0).getOrThrow()
    assertTrue(dClosed.curvatureType.startsWith("Closed"))
    assertTrue(dClosed.transverseComovingDistanceMpc < dClosed.comovingDistanceMpc)
    assertEquals(1.0, dClosed.etheringtonReciprocityRatio!!, 1e-12)

    val a = CosmologyEngine.scaleFactorFromRedshift(2.5).getOrThrow()
    val zBack = CosmologyEngine.redshiftFromScaleFactor(a).getOrThrow()
    assertEquals(2.5, zBack, 1e-12)
  }

  @Test
  fun expansionHistoryOdeMatchesAnalyticalEinsteinDeSitter() {
    val eds = CosmologyParams.EINSTEIN_DE_SITTER
    val t0 = CosmologyEngine.ageOfUniverseGyr(eds).getOrThrow()
    val tStart = 0.1 * t0
    val aStart = (tStart / t0).pow(2.0 / 3.0)
    val hist = CosmologyEngine.integrateExpansionHistory(eds, aStart, tStart, t0).getOrThrow()
    assertTrue(hist.sampleCount > 10)
    val times = hist.copyTimesGyr()
    val aArr = hist.copyScaleFactors()
    assertEquals(1.0, aArr.last(), 1e-5)
    for (i in times.indices) {
      val aExact = (times[i] / t0).pow(2.0 / 3.0)
      assertEquals("Mismatch at t=${times[i]}", aExact, aArr[i], 1e-4)
    }
  }

  @Test
  fun cmbAtRedshiftDelegationAndScalingLaws() {
    val lcdm = CosmologyParams.PLANCK_FLAT_LCDM
    val cmb0 = CosmologyEngine.cmbAtRedshift(lcdm, 0.0).getOrThrow()
    val cmb10 = CosmologyEngine.cmbAtRedshift(lcdm, 9.0).getOrThrow() // 1+z = 10

    assertEquals(2.7255, cmb0.temperatureK, 1e-12)
    assertEquals(27.255, cmb10.temperatureK, 1e-12)
    // u_γ ∝ (1+z)^4, n_γ ∝ (1+z)^3
    assertEquals(1e4, cmb10.energyDensityJPerM3 / cmb0.energyDensityJPerM3, 1e-6)
    assertEquals(1e3, cmb10.photonNumberDensityPerM3 / cmb0.photonNumberDensityPerM3, 1e-6)
    // Matches EF-9 StatisticalMechanicsEngine photon gas energy density
    val uRef = (StatisticalMechanicsEngine.photonGasEnergyDensityJPerM3(2.7255) as StatMechResult.Ok).value
    assertEquals(uRef, cmb0.energyDensityJPerM3, 0.0)
  }

  @Test
  fun invalidAndForbiddenCosmologiesRejectedCleanly() {
    val lcdm = CosmologyParams.PLANCK_FLAT_LCDM
    assertTrue(CosmologyEngine.scaleFactorFromRedshift(-1.0) is CosmologyResult.Err)
    assertTrue(CosmologyEngine.redshiftFromScaleFactor(0.0) is CosmologyResult.Err)
    assertTrue(CosmologyEngine.hubblePerS(-70.0) is CosmologyResult.Err)
    assertTrue(CosmologyEngine.comovingDistanceMpc(lcdm, -0.5) is CosmologyResult.Err)
    assertTrue(CosmologyEngine.lookbackTimeGyr(lcdm, -0.1) is CosmologyResult.Err)
    assertTrue(CosmologyEngine.cmbAtRedshift(lcdm, -1.5) is CosmologyResult.Err)

    val badParams = CosmologyParams(h0KmSPerMpc = 70.0, omegaM = -0.2, omegaR = 0.0, omegaLambda = 1.0)
    assertTrue(CosmologyEngine.friedmannDiagnostics(badParams, 1.0) is CosmologyResult.Err)

    // Pure de Sitter has infinite age as a -> 0 (must reject age, but allow finite lookback time)
    val deSitter = CosmologyParams(h0KmSPerMpc = 70.0, omegaM = 0.0, omegaR = 0.0, omegaLambda = 1.0)
    val dsAge = CosmologyEngine.ageOfUniverseGyr(deSitter)
    assertTrue(dsAge is CosmologyResult.Err && dsAge.failure is CosmologyFailure.OutOfValidityDomain)
    val tH = CosmologyEngine.hubbleTimeGyr(70.0).getOrThrow()
    val dsLookback = CosmologyEngine.lookbackTimeGyr(deSitter, 1.0).getOrThrow()
    assertEquals(tH * kotlin.math.ln(2.0), dsLookback, 1e-6)

    // Loitering/forbidden cosmology where E²(a) goes negative
    val bounce = CosmologyParams(h0KmSPerMpc = 70.0, omegaM = 0.1, omegaR = 0.0, omegaLambda = 2.0)
    val bounceAge = CosmologyEngine.ageOfUniverseGyr(bounce)
    assertTrue(bounceAge is CosmologyResult.Err && bounceAge.failure is CosmologyFailure.OutOfValidityDomain)
  }
}
