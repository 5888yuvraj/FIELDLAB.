package com.example.physics.electromagnetism

import com.example.physics.foundations.PhysicalConstants
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM verification suite for [MagnetismFacade] covering EM1–EM15 and
 * EM17, EM18, EM20, EM23–EM28 invariants.
 */
class MagnetismFacadeTest {

  private fun <T> EmResult<T>.requireOk(): T {
    assertTrue("Expected EmResult.Ok but got $this", this is EmResult.Ok)
    return (this as EmResult.Ok).value
  }

  @Test
  fun em1ToEm2_fieldStrengthAndEnergyDensity() {
    val probe = MagnetismFacade.evaluateFieldAndStrength(bMt = 50.0, muR = 2.0).requireOk()
    val expectedB = 0.05
    val expectedH = expectedB / (PhysicalConstants.VACUUM_PERMEABILITY_MU0 * 2.0)
    val expectedU = 0.5 * expectedB * expectedH
    assertEquals(expectedB, probe.bMagnitudeT, 1e-12)
    assertEquals(expectedH, probe.hMagnitudeAPerM, 1e-6)
    assertEquals(expectedU, probe.energyDensityJPerM3, 1e-8)
    assertTrue(MagnetismFacade.evaluateFieldAndStrength(bMt = -1.0, muR = 1.0) is EmResult.Err)
  }

  @Test
  fun em3_fluxObeysCosineLawAndVanishesAtNinetyDeg() {
    val flux0 = MagnetismFacade.evaluateFlux(bMt = 100.0, areaCm2 = 50.0, angleDeg = 0.0).requireOk()
    val flux60 = MagnetismFacade.evaluateFlux(bMt = 100.0, areaCm2 = 50.0, angleDeg = 60.0).requireOk()
    val flux90 = MagnetismFacade.evaluateFlux(bMt = 100.0, areaCm2 = 50.0, angleDeg = 90.0).requireOk()
    assertEquals(0.5, flux0.fluxMwb, 1e-9)
    assertEquals(flux0.fluxWb * cos(PI / 3.0), flux60.fluxWb, 1e-12)
    assertEquals(0.0, flux90.fluxWb, 1e-12)
  }

  @Test
  fun em4ToEm5_dipoleFieldLinesClosedAndPoleInverseSquare() {
    val loops = MagnetismFacade.evaluateDipoleFieldLines(shellCount = 4)
    assertEquals(8, loops.size)
    loops.forEach { loop ->
      assertEquals(0.0, loop.xs.first(), 1e-12)
      assertEquals(0.0, loop.ys.first(), 1e-12)
      assertEquals(0.0, loop.xs.last(), 1e-9)
      assertEquals(0.0, loop.ys.last(), 1e-9)
    }

    val repel = MagnetismFacade.evaluatePoleForce(p1 = 2.0, p2 = 3.0, separationCm = 5.0, likePoles = true).requireOk()
    val repel2x = MagnetismFacade.evaluatePoleForce(p1 = 2.0, p2 = 3.0, separationCm = 10.0, likePoles = true).requireOk()
    val attract = MagnetismFacade.evaluatePoleForce(p1 = 2.0, p2 = 3.0, separationCm = 5.0, likePoles = false).requireOk()
    assertFalse(repel.attractive)
    assertTrue(attract.attractive)
    assertEquals(-repel.forceN, attract.forceN, 1e-12)
    assertEquals(4.0, repel.forceN / repel2x.forceN, 1e-9)
  }

  @Test
  fun em6AndEm8_dipoleRatioAndBarMagnetConvergesFarAway() {
    val dip = MagnetismFacade.evaluateDipoleField(momentAM2 = 2.5, distanceCm = 10.0).requireOk()
    assertEquals(2.0 * dip.bEquatorialT, dip.bOnAxisT, 1e-12)

    val nearBar = MagnetismFacade.evaluateBarMagnet(lengthCm = 6.0, radiusCm = 1.0, magnetizationKApm = 500.0, probeZCm = 5.0).requireOk()
    val farBar = MagnetismFacade.evaluateBarMagnet(lengthCm = 6.0, radiusCm = 1.0, magnetizationKApm = 500.0, probeZCm = 40.0).requireOk()
    val veryFarBar = MagnetismFacade.evaluateBarMagnet(lengthCm = 6.0, radiusCm = 1.0, magnetizationKApm = 500.0, probeZCm = 80.0).requireOk()
    assertTrue("Expected z=40cm error < 1.5%, got ${farBar.relativeErrorPct}", farBar.relativeErrorPct < 1.5)
    assertTrue("Expected z=80cm error < 0.3%, got ${veryFarBar.relativeErrorPct}", veryFarBar.relativeErrorPct < 0.3)
    assertTrue(farBar.relativeErrorPct < nearBar.relativeErrorPct)
    assertTrue(veryFarBar.relativeErrorPct < farBar.relativeErrorPct)
  }

  @Test
  fun em9_earthDipAngleAndVectorComponents() {
    val eq = MagnetismFacade.evaluateEarthField(latitudeDeg = 0.0).requireOk()
    assertEquals(0.0, eq.inclinationDeg, 1e-9)
    assertEquals(eq.totalFieldUt, eq.horizontalUt, 1e-9)
    assertEquals(0.0, eq.verticalUt, 1e-9)

    val mid = MagnetismFacade.evaluateEarthField(latitudeDeg = 45.0).requireOk()
    assertEquals(2.0 * tan(PI / 4.0), tan(mid.inclinationDeg * PI / 180.0), 1e-9)
    assertEquals(
      mid.totalFieldUt * mid.totalFieldUt,
      mid.horizontalUt * mid.horizontalUt + mid.verticalUt * mid.verticalUt,
      1e-9,
    )
  }

  @Test
  fun em10ToEm13_diamagnetismCurieAndCurieWeiss() {
    val bi = MagnetismFacade.evaluateMaterial(MagnetismFacade.MagneticSample.BISMUTH, hAPerM = 1000.0, tempK = 300.0).requireOk()
    assertTrue(bi.effectiveChi < 0.0)
    assertTrue(bi.response.relativePermeability < 1.0)

    val alCold = MagnetismFacade.evaluateMaterial(MagnetismFacade.MagneticSample.ALUMINUM, hAPerM = 1000.0, tempK = 150.0).requireOk()
    val alWarm = MagnetismFacade.evaluateMaterial(MagnetismFacade.MagneticSample.ALUMINUM, hAPerM = 1000.0, tempK = 300.0).requireOk()
    assertEquals(2.0, alCold.effectiveChi / alWarm.effectiveChi, 1e-9)

    val niBelow = MagnetismFacade.evaluateMaterial(MagnetismFacade.MagneticSample.NICKEL, hAPerM = 1000.0, tempK = 300.0).requireOk()
    val niAbove = MagnetismFacade.evaluateMaterial(MagnetismFacade.MagneticSample.NICKEL, hAPerM = 1000.0, tempK = 750.0).requireOk()
    assertFalse(niBelow.isAboveCurie)
    assertTrue(niAbove.isAboveCurie)
    assertTrue(niBelow.effectiveChi > niAbove.effectiveChi)
  }

  @Test
  fun em14ToEm15_domainsAndHysteresisPositiveLoss() {
    val zero = MagnetismFacade.evaluateDomains(hAPerM = 0.0)
    val high = MagnetismFacade.evaluateDomains(hAPerM = 8000.0)
    assertEquals(0.5, zero.alignedFraction, 1e-9)
    assertTrue(high.alignedFraction > 0.99)

    val soft = MagnetismFacade.evaluateHysteresis(hPeakAPerM = 2000.0, coercivityHc = 150.0, bSatT = 1.4).requireOk()
    val hard = MagnetismFacade.evaluateHysteresis(hPeakAPerM = 2000.0, coercivityHc = 600.0, bSatT = 1.4).requireOk()
    assertTrue(soft.remanenceBrT > 0.0 && soft.remanenceBrT < soft.bSatT)
    assertTrue(soft.coreLossJPerM3Cycle > 0.0)
    assertTrue(hard.coreLossJPerM3Cycle > soft.coreLossJPerM3Cycle)
  }

  @Test
  fun em17Em18Em20_lorentzCircularAndHelicalMotion() {
    val circular = MagnetismFacade.evaluateChargedMotion(bMt = 5.0, speedKmps = 1000.0, pitchDeg = 0.0, isProton = false).requireOk()
    val helical = MagnetismFacade.evaluateChargedMotion(bMt = 5.0, speedKmps = 1000.0, pitchDeg = 30.0, isProton = false).requireOk()
    assertEquals(0.0, circular.motion.vParallelMps, 1e-9)
    assertTrue(helical.motion.vParallelMps > 0.0)
    assertEquals(
      circular.motion.larmorRadiusM * cos(PI / 6.0),
      helical.motion.larmorRadiusM,
      1e-9,
    )
    assertEquals(
      circular.forceN * cos(PI / 6.0),
      helical.forceN,
      1e-18,
    )
    assertTrue(helical.zs.last() > 0.0)
  }

  @Test
  fun em23ToEm24_massSpectrometerAndCyclotron() {
    val spec = MagnetismFacade.evaluateMassSpectrometer(bMt = 200.0, accelV = 2000.0, massU = 12.0).requireOk()
    val uKg = PhysicalConstants.ATOMIC_MASS_CONSTANT_KG
    val expectedMq = (12.0 * uKg) / PhysicalConstants.ELEMENTARY_CHARGE_E
    assertEquals(expectedMq, spec.massToChargeKgPerC, expectedMq * 1e-9)
    assertTrue(spec.isotopeRadiiCm.first() < spec.isotopeRadiiCm.last())

    val cyc = MagnetismFacade.evaluateCyclotron(bT = 1.5, deeVoltageKv = 50.0, maxRadiusCm = 40.0).requireOk()
    val expectedFcMhz = PhysicalConstants.ELEMENTARY_CHARGE_E * 1.5 / (2.0 * PI * PhysicalConstants.PROTON_MASS_KG) * 1e-6
    assertEquals(expectedFcMhz, cyc.freqMhz, 1e-6)
    assertTrue(cyc.finalEnergyMev > 10.0)
    assertTrue(cyc.orbitCount > 10)
  }

  @Test
  fun em25ToEm28_wireForcesParallelWiresAndDipoleTorqueEnergy() {
    val wirePerp = MagnetismFacade.evaluateWireForces(i1A = 4.0, i2A = 5.0, lengthM = 0.5, bMt = 100.0, sepCm = 2.0, angleDeg = 0.0).requireOk()
    val wirePar = MagnetismFacade.evaluateWireForces(i1A = 4.0, i2A = 5.0, lengthM = 0.5, bMt = 100.0, sepCm = 2.0, angleDeg = 90.0).requireOk()
    assertEquals(0.2, wirePerp.forceMagN, 1e-9)
    assertEquals(0.0, wirePar.forceMagN, 1e-12)
    assertTrue(wirePerp.attractive)
    val expectedPar = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * 4.0 * 5.0 / (2.0 * PI * 0.02)
    assertEquals(expectedPar, wirePerp.parallelForcePerM, 1e-9)

    val opp = MagnetismFacade.evaluateWireForces(i1A = 4.0, i2A = -5.0, lengthM = 0.5, bMt = 100.0, sepCm = 2.0, angleDeg = 0.0).requireOk()
    assertFalse(opp.attractive)
    assertEquals(-expectedPar, opp.parallelForcePerM, 1e-9)

    val d0 = MagnetismFacade.evaluateLoopTorque(turns = 10, currentA = 2.0, areaCm2 = 50.0, bMt = 100.0, angleDeg = 0.0).requireOk()
    val d90 = MagnetismFacade.evaluateLoopTorque(turns = 10, currentA = 2.0, areaCm2 = 50.0, bMt = 100.0, angleDeg = 90.0).requireOk()
    val d180 = MagnetismFacade.evaluateLoopTorque(turns = 10, currentA = 2.0, areaCm2 = 50.0, bMt = 100.0, angleDeg = 180.0).requireOk()
    val m = 10.0 * 2.0 * 50e-4
    val b = 0.1
    assertEquals(0.0, d0.torqueNm.magnitude(), 1e-12)
    assertEquals(-m * b, d0.potentialEnergyJ, 1e-12)
    assertEquals(m * b, d90.torqueNm.magnitude(), 1e-12)
    assertEquals(0.0, d90.potentialEnergyJ, 1e-12)
    assertEquals(0.0, d180.torqueNm.magnitude(), 1e-12)
    assertEquals(m * b, d180.potentialEnergyJ, 1e-12)
    assertTrue(abs(d180.potentialEnergyJ - d0.potentialEnergyJ) > 0.0)
  }
}
