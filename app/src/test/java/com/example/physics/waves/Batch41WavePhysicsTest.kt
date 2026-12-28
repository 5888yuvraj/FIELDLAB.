package com.example.physics.waves

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Batch41WavePhysicsTest {

  @Test
  fun acousticEngineering_massLawWeakLinkAndArchitecturalModes() {
    val engine = AcousticEngineeringEngine()

    // Mass Law rises by ~6 dB per doubling of surface density or frequency.
    val tl500 = engine.massLawTlDb(100.0, 500.0)
    val tl1000 = engine.massLawTlDb(100.0, 1000.0)
    assertEquals(6.02, tl1000 - tl500, 0.05)

    // Small open air gap drastically degrades high-TL brick wall.
    val sealed = engine.analyzeInsulation(
      SoundInsulationParameters(
        material = BarrierMaterial.BRICK,
        frequencyHz = 1000.0,
        openingAreaFraction = 0.0,
        openingTlDb = 0.0,
      ),
    )
    val leaky = engine.analyzeInsulation(
      SoundInsulationParameters(
        material = BarrierMaterial.BRICK,
        frequencyHz = 1000.0,
        openingAreaFraction = 0.01,
        openingTlDb = 0.0,
      ),
    )
    assertEquals(0.0, sealed.weakLinkPenaltyDb, 1e-6)
    assertTrue(leaky.weakLinkPenaltyDb > 25.0)
    assertTrue(leaky.compositeTlDb < 21.0)
    assertEquals(leaky.insideLevelDb, 85.0 - leaky.compositeTlDb, 1e-6)
  }

  @Test
  fun acousticEngineering_cubeHasDegenerateModesAndCriticalDistanceSwitchesField() {
    val engine = AcousticEngineeringEngine()

    val cube = engine.analyzeArchitectural(
      ArchitecturalAcousticsParameters(lengthM = 4.0, widthM = 4.0, heightM = 4.0, rt60Seconds = 0.7),
    )
    assertTrue(cube.degeneratePairsCount >= 4)
    assertEquals(64.0, cube.volumeM3, 1e-6)
    assertEquals(2000.0 * kotlin.math.sqrt(0.7 / 64.0), cube.schroederFrequencyHz, 1e-3)
    assertEquals(RoomModeKind.AXIAL, cube.lowestModes.first().kind)
    assertEquals(343.0 / 8.0, cube.lowestModes.first().frequencyHz, 1e-3)

    val near = engine.analyzeArchitectural(
      ArchitecturalAcousticsParameters(listenerDistanceM = 0.5, rt60Seconds = 0.4),
    )
    val far = engine.analyzeArchitectural(
      ArchitecturalAcousticsParameters(listenerDistanceM = 12.0, rt60Seconds = 0.4),
    )
    assertTrue(near.inDirectField)
    assertTrue(near.directMinusReverbDb > 0.0)
    assertFalse(far.inDirectField)
    assertTrue(far.directMinusReverbDb < 0.0)
  }

  @Test
  fun gasShockWave_acousticLimitStrongShockCompressionAndSecondLaw() {
    val engine = GasShockWaveEngine()

    // M1 = 1 -> acoustic limit with zero entropy production.
    val weak = engine.analyze(GasShockParameters(upstreamMach = 1.0, gas = ShockGasPreset.AIR))
    assertEquals(1.0, weak.downstreamMach, 1e-6)
    assertEquals(1.0, weak.pressureRatioP2P1, 1e-6)
    assertEquals(1.0, weak.densityRatioRho2Rho1, 1e-6)
    assertEquals(1.0, weak.temperatureRatioT2T1, 1e-6)
    assertEquals(1.0, weak.stagnationPressureRatioP02P01, 1e-6)
    assertEquals(0.0, weak.entropyJumpOverR, 1e-6)
    assertTrue(weak.isWeakAcousticLimit)

    // Known textbook normal shock in air (γ = 1.4, M1 = 2.0):
    // M2 ≈ 0.5774, p2/p1 = 4.5, rho2/rho1 = 8/3 ≈ 2.6667, T2/T1 = 1.6875.
    val m2Air = engine.analyze(GasShockParameters(upstreamMach = 2.0, gas = ShockGasPreset.AIR))
    assertEquals(0.57735, m2Air.downstreamMach, 1e-4)
    assertEquals(4.5, m2Air.pressureRatioP2P1, 1e-5)
    assertEquals(8.0 / 3.0, m2Air.densityRatioRho2Rho1, 1e-4)
    assertEquals(1.6875, m2Air.temperatureRatioT2T1, 1e-4)
    assertTrue(m2Air.stagnationPressureRatioP02P01 < 1.0)
    assertTrue(m2Air.entropyJumpOverR > 0.0)
    assertEquals(6.0, m2Air.maxDensityRatioLimit, 1e-6)

    // Strong shock density ratio approaches (γ+1)/(γ-1) monotonically.
    val hypAir = engine.analyze(GasShockParameters(upstreamMach = 10.0, gas = ShockGasPreset.AIR))
    val hypHe = engine.analyze(GasShockParameters(upstreamMach = 10.0, gas = ShockGasPreset.HELIUM))
    assertTrue(hypAir.densityRatioRho2Rho1 > 5.5 && hypAir.densityRatioRho2Rho1 < 6.0)
    assertEquals(4.0, hypHe.maxDensityRatioLimit, 1e-6)
    assertTrue(hypHe.densityRatioRho2Rho1 < 4.0)
    assertTrue(hypAir.entropyJumpOverR > m2Air.entropyJumpOverR)
  }

  @Test
  fun fourierAnalysis_gibbsOvershootAndSmoothConvergence() {
    val engine = FourierAnalysisEngine()

    val sq1 = engine.analyze(FourierWaveform.SQUARE, 1)
    val sq25 = engine.analyze(FourierWaveform.SQUARE, 25)
    assertTrue(sq25.rmsError < sq1.rmsError)
    // Gibbs overshoot near jump discontinuity persists (~8.95% of full jump height).
    assertTrue(sq25.peakOvershootPercent in 7.0..11.0)
    assertEquals(0.0, sq25.harmonics[1].magnitude, 1e-9) // even harmonic zero for square wave

    val tri1 = engine.analyze(FourierWaveform.TRIANGLE, 1)
    val tri15 = engine.analyze(FourierWaveform.TRIANGLE, 15)
    assertTrue(tri15.rmsError < tri1.rmsError)
    assertTrue(tri15.rmsError < 0.02)
    assertEquals(0.0, tri15.peakOvershootPercent, 1e-9)
  }

  @Test
  fun multiDSuperposition_obliqueMembraneAndNodalLines() {
    val engine = MultiDSuperpositionEngine()

    val membrane = MultiDSuperpositionParameters(kind = MultiDModeKind.MEMBRANE_MODE, modeM = 2, modeN = 3)
    // Fixed boundaries and interior nodal lines vanish identically.
    assertEquals(0.0, engine.sample(membrane, 0.0, 0.4), 1e-9)
    assertEquals(0.0, engine.sample(membrane, 0.5, 0.4), 1e-9)
    assertEquals(0.0, engine.sample(membrane, 0.3, 1.0 / 3.0), 1e-9)
    assertTrue(engine.nodalFraction(membrane) > 0.08)

    val chladni = MultiDSuperpositionParameters(kind = MultiDModeKind.CHLADNI_MIX, modeM = 2, modeN = 3)
    // Diagonal u = v is an exact nodal line for degenerate difference sin(mπu)sin(nπv) - sin(nπu)sin(mπv).
    assertEquals(0.0, engine.sample(chladni, 0.37, 0.37), 1e-9)
    assertTrue(engine.nodalFraction(chladni) > 0.05)

    // Sample bounds stay within [-1, 1] across all regimes.
    MultiDModeKind.entries.forEach { kind ->
      val p = MultiDSuperpositionParameters(kind = kind)
      val z = engine.sample(p, 0.33, 0.61, 0.4)
      assertTrue("Expected |z|<=1 for $kind", abs(z) <= 1.0 + 1e-9)
    }
  }

  @Test
  fun nonlinearWaves_breakingTimeAndHarmonicGrowth() {
    val engine = NonlinearWaveEngine()

    val p0 = NonlinearWaveParameters(amplitudeU0 = 1.0, nonlinearityBeta = 1.25, waveNumberK = 2.0, steepeningSigma = 0.0)
    val a0 = engine.analyze(p0)
    assertEquals(0.4, a0.breakingTimeSeconds, 1e-6)
    assertEquals(0.0, a0.currentTimeSeconds, 1e-6)
    assertTrue(a0.harmonic2Ratio < 0.01)
    assertTrue(a0.harmonic3Ratio < 0.01)
    assertFalse(a0.isNearShock)

    val pSteep = p0.copy(steepeningSigma = 0.90)
    val aSteep = engine.analyze(pSteep)
    assertTrue(aSteep.isNearShock)
    assertTrue(aSteep.maxForwardSlope > a0.maxForwardSlope * 8.0)
    assertTrue(aSteep.harmonic2Ratio > 0.25)
    assertTrue(aSteep.harmonic3Ratio > 0.10)

    // Verify linear profile matches sin(phase) at sigma = 0.
    val prof0 = engine.sampleProfile(p0, count = 64)
    assertEquals(sin(2.0 * Math.PI * 11 / 64), prof0[11], 1e-6)
  }

  @Test
  fun solitonKdv_twoSolitonAsymptoticsAndBalanceInvariants() {
    val engine = SolitonKdvEngine()
    val p = TwoSolitonParameters(k1 = 1.4, k2 = 0.8, timeSeconds = 0.0)
    val a = engine.analyzeTwoSoliton(p)

    assertEquals(2.0 * 1.4 * 1.4, a.amplitude1, 1e-6)
    assertEquals(2.0 * 0.8 * 0.8, a.amplitude2, 1e-6)
    assertEquals(4.0 * 1.4 * 1.4, a.speed1, 1e-6)
    assertEquals(4.0 * 0.8 * 0.8, a.speed2, 1e-6)
    assertTrue(a.phaseShift1 > 0.0)
    assertTrue(a.phaseShift2 < 0.0)

    // Far before and after collision, peak height stays close to taller soliton amplitude A1.
    val before = engine.sampleTwoSoliton(p.copy(timeSeconds = -1.6), xMin = -20.0, xMax = 20.0, count = 400)
    val after = engine.sampleTwoSoliton(p.copy(timeSeconds = 1.6), xMin = -20.0, xMax = 20.0, count = 400)
    assertEquals(a.amplitude1, before.max(), 0.25)
    assertEquals(a.amplitude1, after.max(), 0.25)

    // Balanced KdV preserves pulse peak height and area across time.
    val (kdv0, stats0) = engine.sampleKdvRegime(KdvRegime.BALANCED_KDV, 1.6, 1.0, 0.0)
    val (kdvT, statsT) = engine.sampleKdvRegime(KdvRegime.BALANCED_KDV, 1.6, 1.0, 1.5)
    assertEquals(kdv0.max(), kdvT.max(), 0.05)
    assertEquals(stats0.massInvariantI1, statsT.massInvariantI1, 0.05)
    assertEquals(stats0.momentumInvariantI2, statsT.momentumInvariantI2, 0.05)

    // Dispersion lowers peak while preserving broad envelope.
    val (dispT, _) = engine.sampleKdvRegime(KdvRegime.DISPERSION_ONLY, 1.6, 1.0, 2.0)
    assertTrue(dispT.max() < 1.3)
  }

  @Test
  fun advancedWaveSystems_turbulenceSlopeAndCoupledAvoidedCrossing() {
    val engine = AdvancedWaveSystemsEngine()

    val turb = engine.analyzeTurbulence(
      WaveTurbulenceParameters(regime = WaveTurbulenceRegime.CAPILLARY, forcingK = 1.5, dissipationK = 80.0),
      binCount = 50,
    )
    assertEquals(log10(80.0 / 1.5), turb.inertialDecadeWidth, 1e-6)
    // Check inertial slope between k ≈ 5 and k ≈ 20 matches -7/4 = -1.75.
    val pLow = turb.points.minBy { abs(it.k - 5.0) }
    val pHigh = turb.points.minBy { abs(it.k - 20.0) }
    val slope = (log10(pHigh.energy) - log10(pLow.energy)) / (log10(pHigh.k) - log10(pLow.k))
    assertEquals(-1.75, slope, 0.15)

    val field = engine.sampleTurbulentField(WaveTurbulenceParameters())
    assertEquals(120, field.size)
    assertTrue(field.all { abs(it) <= 1.0 + 1e-9 })

    // Coupled waves at degeneracy (v1 == v2): exact full Rabi hybridization = 1.0 and E_A + E_B = 1.
    val degen = CoupledWaveParameters(speed1 = 1.0, speed2 = 1.0, couplingStrength = 0.8, waveNumberK = 2.0)
    val dAnalysis = engine.analyzeCoupled(degen)
    assertEquals(1.0, dAnalysis.hybridizationFactor, 1e-6)
    assertTrue(dAnalysis.gapDeltaOmega > 0.0)
    assertNotNull(dAnalysis.beatPeriodSeconds)

    val (eA0, eB0) = engine.coupledEnergiesAt(degen, 0.0)
    assertEquals(1.0, eA0, 1e-6)
    assertEquals(0.0, eB0, 1e-6)

    val halfBeat = dAnalysis.beatPeriodSeconds!! * 0.5
    val (eAH, eBH) = engine.coupledEnergiesAt(degen, halfBeat)
    assertEquals(0.0, eAH, 1e-4)
    assertEquals(1.0, eBH, 1e-4)
    assertEquals(1.0, eAH + eBH, 1e-9)

    // Uncoupled waves never exchange energy.
    val uncoupled = degen.copy(couplingStrength = 0.0)
    val uAnalysis = engine.analyzeCoupled(uncoupled)
    assertEquals(0.0, uAnalysis.hybridizationFactor, 1e-6)
    val (uA, uB) = engine.coupledEnergiesAt(uncoupled, 3.0)
    assertEquals(1.0, uA, 1e-9)
    assertEquals(0.0, uB, 1e-9)
  }
}
