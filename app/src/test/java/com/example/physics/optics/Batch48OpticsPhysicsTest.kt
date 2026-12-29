package com.example.physics.optics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

class Batch48OpticsPhysicsTest {

  @Test
  fun fourierSpatialAndHolography_verifyCanonicalScalingAndOrders() {
    val fourier = FourierOpticsEngine.solve(
      FourierOpticsParams(FourierApertureKind.DOUBLE_SLIT, featureWidthMm = 0.25, lensFocalLengthCm = 25.0, wavelengthNm = 500.0),
    )
    assertEquals(4.0, fourier.characteristicFreqCyclesPerMm, 1e-4)
    assertEquals(0.50, fourier.firstOrderSpotMm, 1e-3)
    assertEquals(101, fourier.spectrumProfile.size)

    val lp = SpatialFilteringEngine.solve(SpatialFilteringParams(SpatialFilterType.LOW_PASS, cutoffNormalized = 0.30))
    val hp = SpatialFilteringEngine.solve(SpatialFilteringParams(SpatialFilterType.HIGH_PASS, cutoffNormalized = 0.30))
    assertTrue(lp.energyRetainedFraction > hp.energyRetainedFraction)
    assertTrue(hp.edgeEnhancementRatio > lp.edgeEnhancementRatio)

    val holoMatched = HolographyEngine.solve(
      HolographyParams(wavelengthNm = 632.8, referenceAngleDeg = 22.0, reconstructionAngleDeg = 22.0, modulationDepth = 1.0),
    )
    assertTrue(holoMatched.braggMatched)
    assertEquals(6.25, holoMatched.diffractionEfficiencyPct, 1e-3)
    assertTrue(holoMatched.realOrderAngleDeg > holoMatched.virtualOrderAngleDeg)

    val holoMismatch = HolographyEngine.solve(
      HolographyParams(wavelengthNm = 632.8, referenceAngleDeg = 22.0, reconstructionAngleDeg = 40.0, modulationDepth = 1.0),
    )
    assertFalse(holoMismatch.braggMatched)
    assertTrue(holoMismatch.diffractionEfficiencyPct < holoMatched.diffractionEfficiencyPct)
  }

  @Test
  fun laserPhysicsEngines_verifyThresholdEinsteinInversionAndModes() {
    val below = LaserFundamentalsEngine.solve(LaserFundamentalsParams(pumpPowerW = 0.2))
    assertFalse(below.isLasing)
    assertEquals(0.0, below.outputPowerW, 1e-6)
    val above = LaserFundamentalsEngine.solve(LaserFundamentalsParams(pumpPowerW = 8.0))
    assertTrue(above.isLasing)
    assertTrue(above.outputPowerW > 0.0)
    assertTrue(above.thresholdGainPerM > 0.0)

    val stimOpt = StimulatedEmissionEngine.solve(StimulatedEmissionParams(wavelengthNm = 632.8, temperatureK = 300.0))
    val stimTh = StimulatedEmissionEngine.solve(StimulatedEmissionParams(wavelengthNm = 5000.0, temperatureK = 6000.0))
    assertTrue(stimOpt.stimToSpontRatioThermal < 1e-10)
    assertTrue(stimTh.stimToSpontRatioThermal > 1.0)
    assertEquals("Stimulated-dominated", stimTh.regimeLabel)

    // 3-level requires wp > 1.0 to invert; 4-level inverts for any positive pump
    val rubyLow = PopulationInversionEngine.solve(PopulationInversionParams(LaserLevelScheme.THREE_LEVEL, normalizedPumpRate = 0.5))
    val yagLow = PopulationInversionEngine.solve(PopulationInversionParams(LaserLevelScheme.FOUR_LEVEL, normalizedPumpRate = 0.5))
    assertFalse(rubyLow.isInverted)
    assertTrue(yagLow.isInverted)

    val modes = LaserModesEngine.solve(LaserModesParams(cavityLengthCm = 20.0, refractiveIndex = 1.5, transverseMode = TransverseMode.TEM_11))
    // FSR = c / (2 * 1.5 * 0.2) = 499.65 MHz = 0.49965 GHz
    assertEquals(0.49965, modes.longitudinalSpacingGhz, 1e-3)
    assertEquals(625, modes.transverseGrid.size)
  }

  @Test
  fun nonlinearAndUltrafastEngines_verifyHarmonicsPhaseMatchKerrAndChirp() {
    val nl = NonlinearOpticsEngine.solve(NonlinearOpticsParams(fieldStrengthNorm = 1.0, chi2Strength = 0.4, chi3Strength = 0.2))
    assertEquals(0.20, nl.secondOrderDcAnd2w, 1e-4)
    assertEquals(0.05, nl.thirdOrder3w, 1e-4)
    assertEquals(4, nl.harmonicAmplitudes.size)

    val pm = SecondHarmonicEngine.solve(SecondHarmonicParams(crystalLengthMm = 5.0, phaseMismatchPerMm = 0.0, effectiveCoupling = 0.1))
    val mm = SecondHarmonicEngine.solve(SecondHarmonicParams(crystalLengthMm = 5.0, phaseMismatchPerMm = 1.2566, effectiveCoupling = 0.1))
    assertTrue(pm.phaseMatched)
    assertFalse(mm.phaseMatched)
    assertNotNull(mm.coherenceLengthMm)
    assertTrue(pm.conversionEfficiency > mm.conversionEfficiency)

    val kerr = OpticalKerrEngine.solve(OpticalKerrParams(KerrMediumPreset.CS2_LIQUID, intensityGwPerCm2 = 10.0, interactionLengthCm = 5.0, wavelengthNm = 800.0))
    assertTrue(kerr.deltaN > 0.0)
    assertTrue(kerr.bIntegralRad > 1.0)
    assertTrue(kerr.criticalPowerMw > 0.0)

    val tl = UltrafastOpticsEngine.solve(UltrafastParams(PulseShape.GAUSSIAN, transformLimitedDurationFs = 50.0, gddFs2 = 0.0))
    val ch = UltrafastOpticsEngine.solve(UltrafastParams(PulseShape.GAUSSIAN, transformLimitedDurationFs = 50.0, gddFs2 = 2000.0))
    assertEquals(1.0, tl.stretchFactor, 1e-4)
    assertTrue(ch.stretchedDurationFs > tl.stretchedDurationFs)
    assertTrue(ch.peakPowerKw < tl.peakPowerKw)
    assertEquals(0.441, tl.timeBandwidthProduct, 1e-3)
  }

  @Test
  fun quantumAndTrappingEngines_verifyStatisticsComplementarityAndTweezers() {
    val q = QuantumOpticsEngine.solve(QuantumOpticsParams(wavelengthNm = 532.0, opticalPowerMw = 1.0, gateWindowNs = 10.0))
    assertEquals(q.photonEnergyEv * 0.5, q.zeroPointEnergyEv, 1e-5)
    assertEquals(sqrt(q.meanPhotonsPerGate), q.shotNoiseSigma, 1e-3)

    val coh = PhotonStatisticsEngine.solve(PhotonStatisticsParams(LightSourceStatistics.COHERENT_LASER, meanPhotonNumber = 4.0))
    val thm = PhotonStatisticsEngine.solve(PhotonStatisticsParams(LightSourceStatistics.THERMAL_CHAOTIC, meanPhotonNumber = 4.0))
    val fock = PhotonStatisticsEngine.solve(PhotonStatisticsParams(LightSourceStatistics.SUB_POISSONIAN, meanPhotonNumber = 4.0))
    assertEquals(1.0, coh.g2Zero, 1e-4)
    assertEquals(2.0, thm.g2Zero, 1e-4)
    assertEquals(0.75, fock.g2Zero, 1e-4)
    assertEquals(1.0, coh.fanoFactor, 1e-4)
    assertTrue(thm.fanoFactor > 1.0)
    assertTrue(fock.fanoFactor < 1.0)

    val wave = SinglePhotonInterferenceEngine.solve(SinglePhotonInterferenceParams(phaseShiftRad = 0.0, whichPathStrength = 0.0, pathSplitRatio = 0.5))
    assertEquals(1.0, wave.visibility, 1e-4)
    assertEquals(1.0, wave.probDetector1, 1e-4)
    val particle = SinglePhotonInterferenceEngine.solve(SinglePhotonInterferenceParams(phaseShiftRad = 0.0, whichPathStrength = 1.0, pathSplitRatio = 0.5))
    assertEquals(0.0, particle.visibility, 1e-4)
    assertEquals(0.5, particle.probDetector1, 1e-4)
    val partial = SinglePhotonInterferenceEngine.solve(SinglePhotonInterferenceParams(phaseShiftRad = PI * 0.25, whichPathStrength = 0.6, pathSplitRatio = 0.5))
    assertTrue(partial.complementaritySum <= 1.0001)

    val stableTrap = OpticalTrappingEngine.solve(OpticalTrappingParams(TrappedBeadPreset.POLYSTYRENE, beadRadiusNm = 40.0, laserPowerMw = 100.0, objectiveNa = 1.35))
    assertTrue(stableTrap.isStablyTrapped)
    assertTrue(stableTrap.stabilityRatio > 1.0)
    assertTrue(stableTrap.trapStiffnessPnPerUm > 0.0)
    val weakTrap = OpticalTrappingEngine.solve(OpticalTrappingParams(TrappedBeadPreset.TIO2, beadRadiusNm = 180.0, laserPowerMw = 100.0, objectiveNa = 0.4))
    assertTrue(weakTrap.stabilityRatio < stableTrap.stabilityRatio)
  }
}
