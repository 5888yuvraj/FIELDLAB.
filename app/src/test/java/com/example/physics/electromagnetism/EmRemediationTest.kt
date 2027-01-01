package com.example.physics.electromagnetism

import com.example.physics.foundations.PhysicalConstants
import com.example.ui.magnetism.MagnetismAdvState
import com.example.ui.magnetism.MagnetismMode
import com.example.ui.magnetism.resetAdvStateForMode
import com.example.ui.magnetism.spectrumBandRange
import com.example.ui.magnetism.spectrumLogFreq
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmRemediationTest {

  @Test
  fun maxwellLaws_computeGenuineNonHardcodedResiduals() {
    // EM65: Gauss electricity
    val gePos = (EmDevicesAndMaxwellWavesFacade.evaluateGaussElectricity(5.0, 10.0, 2.0) as EmResult.Ok).value
    val expectedFlux = 5e-9 / (PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * 2.0)
    assertEquals(expectedFlux, gePos.expectedFluxNm2PerC, expectedFlux * 1e-12)
    assertTrue(gePos.fluxResidualNm2PerC / abs(gePos.expectedFluxNm2PerC) < 1e-4)

    val geNeg = (EmDevicesAndMaxwellWavesFacade.evaluateGaussElectricity(-4.0, 12.0, 1.0) as EmResult.Ok).value
    assertTrue(geNeg.integratedFluxNm2PerC < 0.0)
    assertTrue(geNeg.surfaceFieldVPerM < 0.0)

    val geZero = (EmDevicesAndMaxwellWavesFacade.evaluateGaussElectricity(0.0, 10.0, 1.0) as EmResult.Ok).value
    assertEquals(0.0, geZero.expectedFluxNm2PerC, 1e-18)
    assertEquals(0.0, geZero.integratedFluxNm2PerC, 1e-18)

    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateGaussElectricity(5.0, 0.0, 1.0) is EmResult.Err)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateGaussElectricity(5.0, 5.0, 0.5) is EmResult.Err)

    // EM66: Gauss magnetism (point dipole numerical hemisphere cancellation)
    val gm = (EmDevicesAndMaxwellWavesFacade.evaluateGaussMagnetism(2.5, 8.0) as EmResult.Ok).value
    assertTrue(gm.positiveHemisphereFluxWb > 0.0)
    assertEquals(-gm.positiveHemisphereFluxWb, gm.negativeHemisphereFluxWb, gm.positiveHemisphereFluxWb * 1e-10)
    assertTrue(abs(gm.netFluxWb) / gm.positiveHemisphereFluxWb < 1e-10)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateGaussMagnetism(-1.0, 8.0) is EmResult.Err)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateGaussMagnetism(1.0, 0.0) is EmResult.Err)

    // EM67: Faraday-Maxwell circulation equals -dPhi/dt
    val fmPos = (EmDevicesAndMaxwellWavesFacade.evaluateFaradayMaxwell(6.0, 4.0) as EmResult.Ok).value
    val fmNeg = (EmDevicesAndMaxwellWavesFacade.evaluateFaradayMaxwell(6.0, -4.0) as EmResult.Ok).value
    assertEquals(fmPos.inducedEmfV, fmPos.eCirculationV, 1e-12)
    assertTrue(fmPos.residualV < 1e-12)
    assertEquals(-fmPos.eTangentialVPerM, fmNeg.eTangentialVPerM, 1e-12)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateFaradayMaxwell(0.0, 2.0) is EmResult.Err)

    // EM68: Ampere-Maxwell combines conduction & displacement current
    val am = (EmDevicesAndMaxwellWavesFacade.evaluateAmpereMaxwell(2.5, 50.0, 200.0, 2.0, 5.0) as EmResult.Ok).value
    assertTrue(am.iDisplacementA > 0.0)
    assertEquals(am.iConductionA + am.iDisplacementA, am.iTotalA, 1e-12)
    assertTrue(am.residualTm < 1e-12)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateAmpereMaxwell(1.0, 0.0, 10.0, 1.0, 5.0) is EmResult.Err)

    // EM70: Coupled Maxwell suite exposes real continuity residual (never hardcoded 0)
    val suiteViolated = (
      EmDevicesAndMaxwellWavesFacade.evaluateMaxwellSuite(
        plateAreaCm2 = 50.0, dEdtKvPerMS = 100.0, epsR = 2.0, freqHz = 60.0,
        dRhoDtCPerM3S = 3.0, divJAPerM3 = -1.25, iConductionA = 2.0, dBdtTPerS = 4.0, qEncNc = 5.0, radiusCm = 6.0,
      ) as EmResult.Ok
    ).value
    assertEquals(1.75, suiteViolated.continuityResidual, 1e-12)
    assertTrue(suiteViolated.displacementCurrentA > 0.0)
    assertTrue(suiteViolated.faradayResidualV < 1e-12)
    assertTrue(suiteViolated.ampereMaxwellResidualTm < 1e-12)
  }

  @Test
  fun independentBoundaryConditions_detectBothSatisfactionAndViolations() {
    val satisfied = (
      AdvancedEmFacade.evaluateIndependentBoundary(
        epsR1 = 1.0, epsR2 = 4.0,
        e1NormVPerM = 400.0, e1TangVPerM = 150.0,
        e2NormVPerM = 100.0, e2TangVPerM = 150.0,
        sigmaFreeCPerM2 = 0.0,
        muR1 = 1.0, muR2 = 4.0,
        b1NormT = 0.2, b1TangT = 0.1,
        b2NormT = 0.2, b2TangT = 0.4,
        kFreeAPerM = 0.0,
      ) as EmResult.Ok
    ).value
    assertTrue(satisfied.electrostatic.satisfied)
    assertTrue(satisfied.magnetostatic.satisfied)

    val badE = (
      AdvancedEmFacade.evaluateIndependentBoundary(
        epsR1 = 1.0, epsR2 = 4.0,
        e1NormVPerM = 400.0, e1TangVPerM = 150.0,
        e2NormVPerM = 250.0, e2TangVPerM = 200.0,
        sigmaFreeCPerM2 = 0.0,
        muR1 = 1.0, muR2 = 4.0,
        b1NormT = 0.2, b1TangT = 0.1,
        b2NormT = 0.2, b2TangT = 0.4,
        kFreeAPerM = 0.0,
      ) as EmResult.Ok
    ).value
    assertFalse(badE.electrostatic.satisfied)
    assertEquals(50.0, abs(badE.electrostatic.tangentialResidualVPerM), 1e-9)
    assertTrue(abs(badE.electrostatic.normalDisplacementResidualCPerM2) > 0.0)
    assertTrue(badE.magnetostatic.satisfied)

    val badB = (
      AdvancedEmFacade.evaluateIndependentBoundary(
        epsR1 = 1.0, epsR2 = 4.0,
        e1NormVPerM = 400.0, e1TangVPerM = 150.0,
        e2NormVPerM = 100.0, e2TangVPerM = 150.0,
        sigmaFreeCPerM2 = 0.0,
        muR1 = 1.0, muR2 = 4.0,
        b1NormT = 0.2, b1TangT = 0.1,
        b2NormT = 0.35, b2TangT = 0.8,
        kFreeAPerM = 0.0,
      ) as EmResult.Ok
    ).value
    assertTrue(badB.electrostatic.satisfied)
    assertFalse(badB.magnetostatic.satisfied)
    assertEquals(0.15, abs(badB.magnetostatic.normalBResidualT), 1e-9)
    assertTrue(abs(badB.magnetostatic.tangentialHResidualAPerM) > 0.0)
  }

  @Test
  fun waveguidesAndCavities_respectDielectricFillZeroIndicesAndDispersion() {
    val wgAir = (AdvancedEmFacade.evaluateWaveguide(2.286, 1.016, 10.0, false, true, 1, 0, epsR = 1.0) as EmResult.Ok).value
    val wgDiel = (AdvancedEmFacade.evaluateWaveguide(2.286, 1.016, 10.0, false, true, 1, 0, epsR = 4.0) as EmResult.Ok).value
    assertEquals(wgAir.cutoffFrequencyHz * 0.5, wgDiel.cutoffFrequencyHz, wgAir.cutoffFrequencyHz * 1e-6)
    assertTrue(AdvancedEmFacade.evaluateWaveguide(2.286, 1.016, 10.0, false, false, 0, 1, epsR = 1.0) is EmResult.Err)

    val disp = (AdvancedEmFacade.evaluateWaveguideDispersion(2.286, 1.016, 10.0, false, true, 1, 0, epsR = 1.0) as EmResult.Ok).value
    val belowIdx = disp.freqSweepGhz.indexOfFirst { it * 1e9 < wgAir.cutoffFrequencyHz * 0.9 }
    val aboveIdx = disp.freqSweepGhz.indexOfFirst { it * 1e9 > wgAir.cutoffFrequencyHz * 1.2 }
    assertTrue(belowIdx >= 0 && aboveIdx >= 0)
    assertEquals(0.0, disp.betaCurveRadPerM[belowIdx], 1e-12)
    assertTrue(disp.alphaCurveNpPerM[belowIdx] > 0.0)
    assertTrue(disp.betaCurveRadPerM[aboveIdx] > 0.0)
    assertEquals(0.0, disp.alphaCurveNpPerM[aboveIdx], 1e-12)

    val cavZeroM = (AdvancedEmFacade.evaluateCavitySpectrum(3.0, 2.0, 4.0, 0, 1, 1, epsR = 1.0) as EmResult.Ok).value
    val cavDiel = (AdvancedEmFacade.evaluateCavitySpectrum(3.0, 2.0, 4.0, 0, 1, 1, epsR = 4.0) as EmResult.Ok).value
    assertEquals(cavZeroM.active.resonantFrequencyHz * 0.5, cavDiel.active.resonantFrequencyHz, cavZeroM.active.resonantFrequencyHz * 1e-6)
    assertTrue(cavZeroM.modes.size == 12)
    assertTrue(AdvancedEmFacade.evaluateCavitySpectrum(3.0, 2.0, 4.0, 0, 0, 1, epsR = 1.0) is EmResult.Err)
  }

  @Test
  fun larmorAndSynchrotronRadiation_matchScalingAndBeamingLaws() {
    val l1 = (AdvancedEmFacade.evaluateLarmorRadiation(1.0, 18.0) as EmResult.Ok).value
    val l2q = (AdvancedEmFacade.evaluateLarmorRadiation(2.0, 18.0) as EmResult.Ok).value
    val l10a = (AdvancedEmFacade.evaluateLarmorRadiation(1.0, 19.0) as EmResult.Ok).value
    assertEquals(4.0, l2q.totalPowerW / l1.totalPowerW, 1e-9)
    assertEquals(100.0, l10a.totalPowerW / l1.totalPowerW, 1e-9)
    assertEquals(0.0, l1.angularPatternNorm[0], 1e-12)
    assertEquals(1.0, l1.angularPatternNorm[18], 1e-12) // 90 deg
    assertEquals(0.0, l1.angularPatternNorm[36], 1e-12) // 180 deg
    assertEquals(1.0, l1.angularPatternNorm[54], 1e-12) // 270 deg
    assertTrue(AdvancedEmFacade.evaluateLarmorRadiation(0.0, 18.0) is EmResult.Err)

    val s1 = (AdvancedEmFacade.evaluateSynchrotronRadiation(100.0, 5.0) as EmResult.Ok).value
    val s2r = (AdvancedEmFacade.evaluateSynchrotronRadiation(100.0, 10.0) as EmResult.Ok).value
    val s2g = (AdvancedEmFacade.evaluateSynchrotronRadiation(200.0, 5.0) as EmResult.Ok).value
    assertEquals(0.25, s2r.totalPowerW / s1.totalPowerW, 1e-9)
    assertEquals(0.5, s2r.criticalFrequencyHz / s1.criticalFrequencyHz, 1e-9)
    assertEquals(8.0, s2g.criticalFrequencyHz / s1.criticalFrequencyHz, 1e-9)
    assertTrue(s2g.totalPowerW / s1.totalPowerW > 15.99)
    assertTrue(s2g.beamingHalfAngleMrad < s1.beamingHalfAngleMrad)
    assertTrue(AdvancedEmFacade.evaluateSynchrotronRadiation(1.0, 5.0) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateSynchrotronRadiation(50.0, 0.0) is EmResult.Err)
  }

  @Test
  fun motorsSpectrumMhdDispersionAndScopedReset_behavePhysically() {
    // EM58: Synchronous motor
    val sync30 = (EmDevicesAndMaxwellWavesFacade.evaluateSynchronousMotor(220.0, 140.0, 4.0, 60.0, 4, 30.0) as EmResult.Ok).value
    val sync90 = (EmDevicesAndMaxwellWavesFacade.evaluateSynchronousMotor(220.0, 140.0, 4.0, 60.0, 4, 90.0) as EmResult.Ok).value
    val sync110 = (EmDevicesAndMaxwellWavesFacade.evaluateSynchronousMotor(220.0, 140.0, 4.0, 60.0, 4, 110.0) as EmResult.Ok).value
    assertEquals(1800.0, sync30.syncRpm, 1e-9)
    assertEquals(0.5, sync30.torqueNm / sync90.pullOutTorqueNm, 1e-9)
    assertTrue(sync30.inSynchronism)
    assertFalse(sync110.inSynchronism)

    // EM59: Thevenin 3-phase induction motor
    val indSync = (EmDevicesAndMaxwellWavesFacade.evaluateMotor(220.0, 1.0, 0.15, 1800.0, 60.0, 4, true) as EmResult.Ok).value
    val indLoad = (EmDevicesAndMaxwellWavesFacade.evaluateMotor(220.0, 1.0, 0.15, 1710.0, 60.0, 4, true) as EmResult.Ok).value
    assertEquals(0.0, indSync.torqueNm, 1e-9)
    assertTrue(indLoad.torqueNm > 0.0 && indLoad.slip > 0.0)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateMotor(220.0, 1.0, 0.15, 1000.0, 60.0, 3, true) is EmResult.Err)

    // EM81–EM86 spectrum ranges (EM86 covers both X-ray and gamma)
    val xBand = (EmDevicesAndMaxwellWavesFacade.evaluateSpectrum(18.5) as EmResult.Ok).value
    val gBand = (EmDevicesAndMaxwellWavesFacade.evaluateSpectrum(20.5) as EmResult.Ok).value
    assertEquals(EmSpectrumBand.X_RAY, xBand.band)
    assertEquals(EmSpectrumBand.GAMMA, gBand.band)
    val r86 = spectrumBandRange(MagnetismMode.X_RAYS_GAMMA_RAYS)
    assertTrue(18.5 in r86 && 20.5 in r86)
    assertEquals(14.7, spectrumLogFreq(MagnetismMode.VISIBLE_LIGHT, MagnetismAdvState()), 1e-6)

    // EM99: MHD density/pressure/B/angle sensitivity
    val mhdA = (AdvancedEmFacade.evaluateMhdFromDensity(16.0, 0.5, 1e-2, 45.0) as EmResult.Ok).value
    val mhdDense = (AdvancedEmFacade.evaluateMhdFromDensity(18.0, 0.5, 1e-2, 45.0) as EmResult.Ok).value
    val mhdHighP = (AdvancedEmFacade.evaluateMhdFromDensity(16.0, 0.5, 10.0, 45.0) as EmResult.Ok).value
    val mhdAng = (AdvancedEmFacade.evaluateMhdFromDensity(16.0, 0.5, 1e-2, 80.0) as EmResult.Ok).value
    assertEquals(100.0, mhdDense.massDensityKgPerM3 / mhdA.massDensityKgPerM3, 1e-9)
    assertTrue(mhdDense.wavesAtAngle.shearAlfvenPhaseSpeedMps < mhdA.wavesAtAngle.shearAlfvenPhaseSpeedMps)
    assertTrue(mhdHighP.diagnostics.plasmaBeta > mhdA.diagnostics.plasmaBeta)
    assertTrue(mhdAng.wavesAtAngle.fastMagnetosonicSpeedMps != mhdA.wavesAtAngle.fastMagnetosonicSpeedMps)

    // EM94–EM96: Skin effect, dielectric loss, magnetic relaxation
    val s1 = (AdvancedEmFacade.evaluateSkinEffect(10.0, 10.0.pow(7.0), 1.0) as EmResult.Ok).value
    val s4 = (AdvancedEmFacade.evaluateSkinEffect(40.0, 10.0.pow(7.0), 1.0) as EmResult.Ok).value
    assertEquals(0.5, s4.wave.skinDepthM / s1.wave.skinDepthM, 1e-4)
    val deltaMm = s1.wave.skinDepthM * 1e3
    val expectedAtDelta = exp(-s1.wave.attenuationAlphaNpPerM * deltaMm * 1e-3)
    assertEquals(exp(-1.0), expectedAtDelta, 1e-4)

    val dLow = (AdvancedEmFacade.evaluateDielectricLoss(10.0, 4.0, 0.1) as EmResult.Ok).value
    val dHigh = (AdvancedEmFacade.evaluateDielectricLoss(100.0, 4.0, 0.1) as EmResult.Ok).value
    assertEquals(0.1, dHigh.wave.lossTangent / dLow.wave.lossTangent, 1e-6)

    val mPeak = (AdvancedEmFacade.evaluateSkinDielectricDispersion(80.0, 1.0, 0.0, 300.0, 80.0) as EmResult.Ok).value
    val mLow = (AdvancedEmFacade.evaluateSkinDielectricDispersion(10.0, 1.0, 0.0, 300.0, 80.0) as EmResult.Ok).value
    val mHigh = (AdvancedEmFacade.evaluateSkinDielectricDispersion(500.0, 1.0, 0.0, 300.0, 80.0) as EmResult.Ok).value
    assertTrue(mPeak.muImag > mLow.muImag && mPeak.muImag > mHigh.muImag)
    assertEquals((300.0 - 1.0) * 0.5, mPeak.muImag, 1e-9)
    assertTrue(AdvancedEmFacade.evaluateSkinEffect(0.0, 1e7, 1.0) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateDielectricLoss(10.0, 0.5, 0.1) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateSkinDielectricDispersion(10.0, 1.0, 0.0, 0.5, 50.0) is EmResult.Err)

    // Scoped reset: resetting EM65 must NOT wipe EM103 or EM87
    val modified = MagnetismAdvState(qEncNc = 17.0, synchBendRadiusM = 22.0, bcE2Norm = 333.0)
    val afterReset = resetAdvStateForMode(MagnetismMode.GAUSS_ELECTRICITY, modified)
    assertEquals(MagnetismAdvState().qEncNc, afterReset.qEncNc, 1e-12)
    assertEquals(22.0, afterReset.synchBendRadiusM, 1e-12)
    assertEquals(333.0, afterReset.bcE2Norm, 1e-12)
  }
}
