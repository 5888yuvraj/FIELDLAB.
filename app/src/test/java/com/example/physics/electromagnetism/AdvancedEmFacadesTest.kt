package com.example.physics.electromagnetism

import com.example.physics.foundations.PhysicalConstants
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedEmFacadesTest {
  @Test
  fun biotSavartAndAmpere_convergeAndRemainContinuous() {
    val wire = (CurrentFieldsAndInductionFacade.evaluateStraightWire(10.0, 20.0, 2.0) as EmResult.Ok).value
    assertEquals(1.0, wire.ratioToInfinite, 1e-3)

    val inside = (CurrentFieldsAndInductionFacade.evaluateAmpereCylinder(10.0, 2.0, 1.0) as EmResult.Ok).value
    val surface = (CurrentFieldsAndInductionFacade.evaluateAmpereCylinder(10.0, 2.0, 2.0) as EmResult.Ok).value
    assertTrue(inside.isInsideWire)
    assertFalse(surface.isInsideWire)
    assertEquals(surface.bAtProbeMt * 0.5, inside.bAtProbeMt, 1e-6)
    assertEquals(PhysicalConstants.VACUUM_PERMEABILITY_MU0 * 10.0, surface.circulationTm, 1e-10)
  }

  @Test
  fun loopSolenoidToroid_matchClosedFormLaws() {
    val loop = (CurrentFieldsAndInductionFacade.evaluateCircularLoop(5.0, 5.0, 0.0, 10) as EmResult.Ok).value
    val expectedB0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * 10 * 5.0 / (2.0 * 0.05) * 1e3
    assertEquals(expectedB0, loop.bCenterMt, 1e-6)

    val sol = (CurrentFieldsAndInductionFacade.evaluateSolenoid(200, 2.0, 40.0, 1.5, 0.0) as EmResult.Ok).value
    assertTrue(sol.bFiniteCenterMt / sol.bIdealMt > 0.99)

    val tor = (CurrentFieldsAndInductionFacade.evaluateToroid(500, 1.5, 4.0, 8.0) as EmResult.Ok).value
    assertEquals(2.0, tor.bInnerMt / tor.bOuterMt, 1e-6)
  }

  @Test
  fun faradayLenzEddyInductanceAndRl_satisfyEnergyLaws() {
    val f = (CurrentFieldsAndInductionFacade.evaluateFaradayLenz(20, 100.0, 50.0, 10.0, 0.015) as EmResult.Ok).value
    assertTrue(f.opposesChange)
    assertEquals(-20.0 * f.dFluxDtWbPerS, f.inducedEmfV, 1e-9)

    val eddy = (CurrentFieldsAndInductionFacade.evaluateEddyBraking(200.0, 10.0, 2.0, 20.0, 1.0) as EmResult.Ok).value
    assertEquals(eddy.brake.brakingForceN * 10.0, eddy.brake.inducedPowerW, 1e-9)
    assertTrue(eddy.speedCurveMps.last() < eddy.speedCurveMps.first())

    val ind = (CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(200, 10.0, 20.0, 5.0, 0.8) as EmResult.Ok).value
    assertEquals(0.5 * (ind.lSolenoidMh * 1e-3) * 25.0, ind.storedEnergyJ, 1e-9)

    val rl = (CurrentFieldsAndInductionFacade.evaluateRlInduction(10.0, 100.0, 20.0) as EmResult.Ok).value
    assertEquals(10.0, rl.tauMs, 1e-6)
    assertEquals(2.0 * (1.0 - Math.exp(-1.0)), rl.iAtTauA, 1e-6)
  }

  @Test
  fun devices_relayMotorTransformerMaglev_areConsistent() {
    val relay = (EmDevicesAndMaxwellWavesFacade.evaluateRelay(12.0, 10.0, 200, 1.0) as EmResult.Ok).value
    assertTrue(relay.releaseCurrentA < relay.pullInCurrentA)

    val dc = (EmDevicesAndMaxwellWavesFacade.evaluateMotor(24.0, 2.0, 0.2, 600.0, 60.0, 4, false) as EmResult.Ok).value
    assertTrue(dc.backEmfV > 0.0 && dc.torqueNm > 0.0)

    val tr = (EmDevicesAndMaxwellWavesFacade.evaluateTransformer(100, 200, 120.0, 40.0) as EmResult.Ok).value
    assertEquals(240.0, tr.vSecondaryV, 1e-6)
    assertEquals(6.0, tr.iSecondaryA, 1e-6)
    assertEquals(12.0, tr.iPrimaryA, 1e-6)
    assertEquals(10.0, tr.zReflectedOhm, 1e-6)
    assertEquals("Step-Up", tr.kind)
  }

  @Test
  fun maxwellPlaneWaveFresnelAndSpectrum_conserveEnergyAndClassifyBands() {
    val mw = (EmDevicesAndMaxwellWavesFacade.evaluateMaxwellSuite(100.0, 50.0, 1.0, 60.0) as EmResult.Ok).value
    assertEquals(0.0, mw.continuityResidual, 1e-12)
    assertTrue(mw.displacementCurrentA > 0.0)

    val pw = (EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(300.0, 1.0, 1.0, 0.0, 100.0) as EmResult.Ok).value
    assertEquals(PhysicalConstants.SPEED_OF_LIGHT_C, pw.lossy.phaseSpeedMps, 1.0)
    assertEquals(2.0 * pw.radPressureAbsorbPa, pw.radPressureReflectPa, 1e-15)

    val fr = (EmDevicesAndMaxwellWavesFacade.evaluateFresnelAndStanding(1.0, 2.25) as EmResult.Ok).value
    assertEquals(1.0, fr.fresnel.powerReflectance + fr.fresnel.powerTransmittance, 1e-9)
    assertTrue(fr.fresnel.vswr >= 1.0)

    val vis = (EmDevicesAndMaxwellWavesFacade.evaluateSpectrum(14.7) as EmResult.Ok).value
    assertEquals(EmSpectrumBand.VISIBLE, vis.band)
    val rad = (EmDevicesAndMaxwellWavesFacade.evaluateSpectrum(7.0) as EmResult.Ok).value
    assertEquals(EmSpectrumBand.RADIO, rad.band)
  }

  @Test
  fun waveguidesCavitiesAntennasPlasmaMhd_matchAnalyticalTargets() {
    val wg = (AdvancedEmFacade.evaluateWaveguide(2.286, 1.016, 10.0, isCircular = false, isTe = true, m = 1, n = 0) as EmResult.Ok).value
    assertEquals(6.557, wg.cutoffFrequencyHz * 1e-9, 0.02)
    assertTrue(wg.isPropagating)

    val cav = (AdvancedEmFacade.evaluateCavity(3.0, 2.0, 4.0, 1, 0, 1) as EmResult.Ok).value
    assertTrue(cav.resonantFrequencyHz > 5e9)

    val hw = (AdvancedEmFacade.evaluateAntenna(300.0, 1.0, isHalfWave = true) as EmResult.Ok).value
    assertEquals(73.13, hw.antenna.radiationResistanceOhm, 0.05)

    val plCutoff = (AdvancedEmFacade.evaluatePlasma(16.0, 0.5, 0.7) as EmResult.Ok).value
    assertTrue(plCutoff.isCutoff)
    val plProp = (AdvancedEmFacade.evaluatePlasma(16.0, 0.5, 1.5) as EmResult.Ok).value
    assertFalse(plProp.isCutoff)

    val mhd = (AdvancedEmFacade.evaluateMhd(0.01) as EmResult.Ok).value
    assertTrue(mhd.wavesAtAngle.slowMagnetosonicSpeedMps <= mhd.wavesAtAngle.shearAlfvenPhaseSpeedMps + 1e-6)
    assertTrue(mhd.wavesAtAngle.shearAlfvenPhaseSpeedMps <= mhd.wavesAtAngle.fastMagnetosonicSpeedMps + 1e-6)
  }

  @Test
  fun relativisticInvariantsSynchrotronCherenkovAndFdtd_pass() {
    val rel = (AdvancedEmFacade.evaluateRelativisticEm(1.2e7, 0.8, 0.75) as EmResult.Ok).value
    assertEquals(rel.inv1Before, rel.inv1After, 1e-10 * abs(rel.inv1Before).coerceAtLeast(1.0))
    assertEquals(rel.inv2Before, rel.inv2After, 1e-10 * abs(rel.inv2Before).coerceAtLeast(1.0))

    val rLow = (AdvancedEmFacade.evaluateExoticRadiation(1e18, 100.0, 5.0, 1.5, 0.5) as EmResult.Ok).value
    val rHigh = (AdvancedEmFacade.evaluateExoticRadiation(1e18, 200.0, 5.0, 1.5, 0.9) as EmResult.Ok).value
    assertFalse(rLow.cherenkovActive)
    assertTrue(rHigh.cherenkovActive)
    assertEquals(Math.acos(1.0 / (0.9 * 1.5)) * 180.0 / PI, rHigh.cherenkovAngleDeg, 1e-6)
    assertTrue(rHigh.synchrotronPowerW / rLow.synchrotronPowerW > 15.0)

    val fdtd = (AdvancedEmFacade.runFdtdSimulation(20, 1.0) as EmResult.Ok).value
    assertTrue(fdtd.stable && fdtd.cflSatisfied)
    assertTrue(fdtd.totalEnergyJPerM > 0.0)
    assertEquals(20, fdtd.stepsCompleted)
  }
}
