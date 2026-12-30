package com.example.physics.medical

import com.example.physics.nuclear.NuclearPhysicsEngine
import com.example.physics.waves.UltrasoundMedium
import com.example.physics.waves.UltrasoundParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

class MedicalPhysicsEngineTest {

  @Test
  fun ctHounsfieldUnitsAndBeerLambertAttenuation() {
    val muW = MedicalPhysicsEngine.DEFAULT_WATER_MU_PER_M
    val muA = MedicalPhysicsEngine.DEFAULT_AIR_MU_PER_M
    assertEquals(0.0, MedicalPhysicsEngine.hounsfieldUnits(muW, muW, muA).getOrThrow(), 1e-12)
    assertEquals(-1000.0, MedicalPhysicsEngine.hounsfieldUnits(muA, muW, muA).getOrThrow(), 1e-12)
    // Round-trip inverse check for +45 HU soft tissue
    val muSoft = MedicalPhysicsEngine.attenuationFromHounsfield(45.0, muW, muA).getOrThrow()
    assertEquals(45.0, MedicalPhysicsEngine.hounsfieldUnits(muSoft, muW, muA).getOrThrow(), 1e-10)

    // Beer-Lambert additive multi-segment attenuation
    val segs = listOf(
      TissueSegment("Fat", 0.02, 16.0),
      TissueSegment("Soft", 0.10, 20.0),
    )
    val ct = MedicalPhysicsEngine.ctRayAttenuation(1000.0, segs).getOrThrow()
    val expectedSum = 0.02 * 16.0 + 0.10 * 20.0
    assertEquals(expectedSum, ct.lineIntegralMuDs, 1e-12)
    assertEquals(1000.0 * exp(-expectedSum), ct.transmittedIntensity, 1e-10)
  }

  @Test
  fun mriRelaxationLimitsSpinEchoAndErnstAngle() {
    // T1 recovery: saturation M_z(0) = 0, M_z(T1) = 1 - 1/e, M_z(∞) → 1
    assertEquals(0.0, MedicalPhysicsEngine.mriLongitudinalRecovery(0.0, 1.0, 0.0).getOrThrow(), 1e-12)
    assertEquals(1.0 - exp(-1.0), MedicalPhysicsEngine.mriLongitudinalRecovery(1.0, 1.0, 0.0).getOrThrow(), 1e-12)
    assertEquals(1.0, MedicalPhysicsEngine.mriLongitudinalRecovery(50.0, 1.0, -1.0).getOrThrow(), 1e-12)
    // Inversion recovery null point: t_null = T1 * ln(2)
    assertEquals(0.0, MedicalPhysicsEngine.mriLongitudinalRecovery(ln(2.0), 1.0, -1.0).getOrThrow(), 1e-12)

    // T2 decay: M_xy(0) = 1, M_xy(T2) = 1/e
    assertEquals(1.0, MedicalPhysicsEngine.mriTransverseDecay(0.0, 0.08).getOrThrow(), 1e-12)
    assertEquals(exp(-1.0), MedicalPhysicsEngine.mriTransverseDecay(0.08, 0.08).getOrThrow(), 1e-12)

    // Spin Echo limit: long TR, TE = 0 → signal = 1
    val seMax = MedicalPhysicsEngine.mriSpinEchoSignal(100.0, 0.0, 1.0, 0.1).getOrThrow()
    assertEquals(1.0, seMax.signalNormalized, 1e-12)

    // SPGR maximum occurs at the Ernst angle
    val tr = 0.02
    val t1 = 1.0
    val te = 0.004
    val t2Star = 0.04
    val spgrProbe = MedicalPhysicsEngine.mriSpoiledGradientEchoSignal(tr, te, t1, t2Star, 0.1).getOrThrow()
    val ernst = spgrProbe.ernstAngleRad!!
    val atErnst = MedicalPhysicsEngine.mriSpoiledGradientEchoSignal(tr, te, t1, t2Star, ernst).getOrThrow()
    val belowErnst = MedicalPhysicsEngine.mriSpoiledGradientEchoSignal(tr, te, t1, t2Star, ernst * 0.7).getOrThrow()
    val aboveErnst = MedicalPhysicsEngine.mriSpoiledGradientEchoSignal(tr, te, t1, t2Star, ernst * 1.3).getOrThrow()
    assertTrue(atErnst.signalNormalized > belowErnst.signalNormalized)
    assertTrue(atErnst.signalNormalized > aboveErnst.signalNormalized)
  }

  @Test
  fun ultrasoundImpedanceReflectionAndDopplerShift() {
    // Matched impedances → zero reflection, 100% transmission
    val matched = MedicalPhysicsEngine.acousticImpedanceInterface(1.63e6, 1.63e6).getOrThrow()
    assertEquals(0.0, matched.intensityReflectionR, 1e-15)
    assertEquals(1.0, matched.intensityTransmissionT, 1e-15)
    assertNull(matched.echoStrengthDb)

    // Soft tissue (1.63 MRayl) vs bone (7.8 MRayl) → R ≈ 0.428, R + T == 1
    val bone = MedicalPhysicsEngine.acousticImpedanceInterface(1.63e6, 7.8e6).getOrThrow()
    assertEquals(0.428, bone.intensityReflectionR, 0.005)
    assertTrue(bone.conservationResidual < 1e-12)
    assertNotNull(bone.echoStrengthDb)

    // EF-8 delegation check
    val preset = MedicalPhysicsEngine.analyzePresetUltrasound(
      UltrasoundParameters(frequencyMHz = 5.0, depthCm = 6.0, medium1 = UltrasoundMedium.SOFT_TISSUE, medium2 = UltrasoundMedium.BONE),
    ).getOrThrow()
    assertTrue(preset.analysis.wavelengthMm in 0.28..0.34)

    // Pulse-echo Doppler shift: f0=5 MHz, v=0.5 m/s, θ=60°, c=1540 m/s → Δf ≈ 1623.4 Hz
    val dop = MedicalPhysicsEngine.dopplerFrequencyShift(5.0e6, 0.5, PI / 3.0, 1_540.0).getOrThrow()
    assertEquals(1623.38, dop.frequencyShiftHz, 1.0)
    val vRec = MedicalPhysicsEngine.velocityFromDopplerShift(5.0e6, dop.frequencyShiftHz, PI / 3.0, 1_540.0).getOrThrow()
    assertEquals(0.5, vRec, 1e-12)

    // Perpendicular Doppler angle (θ = 90°) gives Δf = 0 and rejects velocity inversion
    val perp = MedicalPhysicsEngine.dopplerFrequencyShift(5.0e6, 0.5, PI / 2.0, 1_540.0).getOrThrow()
    assertEquals(0.0, perp.frequencyShiftHz, 1e-9)
    assertTrue(MedicalPhysicsEngine.velocityFromDopplerShift(5.0e6, 100.0, PI / 2.0) is MedicalResult.Err)
  }

  @Test
  fun petCoincidenceAndSpectCountingConsistency() {
    // F-18 half-life ≈ 109.77 min = 6586.2 s; after one half-life, activity and true rate halve
    val tHalf = 6_586.2
    val p0 = MedicalPhysicsEngine.petCoincidenceRates(1.0e8, tHalf, 0.0, lorLineIntegralMuDs = 2.0).getOrThrow()
    val p1 = MedicalPhysicsEngine.petCoincidenceRates(1.0e8, tHalf, tHalf, lorLineIntegralMuDs = 2.0).getOrThrow()
    assertEquals(0.5, p1.activityAtScanBq / p0.activityAtScanBq, 1e-10)
    assertEquals(0.5, p1.trueCoincidenceRatePerS / p0.trueCoincidenceRatePerS, 1e-10)
    assertEquals(exp(-2.0), p0.lorAttenuationFactor, 1e-12)
    // Verify randoms formula R_rand = 2 τ_c S_1 S_2
    val pRand = MedicalPhysicsEngine.petCoincidenceRates(
      1.0e8, tHalf, 0.0, coincidenceWindowS = 5.0e-9, singlesRate1PerS = 1.0e6, singlesRate2PerS = 2.0e6,
    ).getOrThrow()
    assertEquals(2.0 * 5.0e-9 * 1.0e6 * 2.0e6, pRand.randomCoincidenceRatePerS, 1e-9)

    // SPECT projection counting & delegated EF-15 Poisson stats
    val spect = MedicalPhysicsEngine.spectProjectionCounts(
      activityBq = 1.0e7,
      acquisitionTimeS = 60.0,
      holeDiameterM = 1.5e-3,
      holeLengthM = 30.0e-3,
      septalThicknessM = 0.2e-3,
      backgroundCounts = 100.0,
    ).getOrThrow()
    assertTrue(spect.geometricEfficiency > 0.0 && spect.geometricEfficiency < 1e-2)
    assertEquals(spect.expectedCounts, spect.countingStats.netCounts, 1e-6)
    // Inferred activity matches input activity (zero bias when expected gross = exact mean)
    assertEquals(1.0e7, spect.countingStats.inferredActivityBq!!, 1.0)
  }

  @Test
  fun invalidGeometryAndDetectorParametersRejected() {
    assertTrue(MedicalPhysicsEngine.ctRayAttenuation(0.0, listOf(TissueSegment("Soft", 0.1, 20.0))) is MedicalResult.Err)
    assertTrue(MedicalPhysicsEngine.ctRayAttenuation(100.0, emptyList()) is MedicalResult.Err)
    assertTrue(MedicalPhysicsEngine.hounsfieldUnits(10.0, 10.0, 15.0) is MedicalResult.Err)
    assertTrue(MedicalPhysicsEngine.attenuationFromHounsfield(-2000.0) is MedicalResult.Err)
    assertTrue(MedicalPhysicsEngine.mriSpinEchoSignal(1.0, 0.1, 0.5, 1.0) is MedicalResult.Err) // T2 > T1 invalid
    assertTrue(MedicalPhysicsEngine.mriSpoiledGradientEchoSignal(0.02, 0.005, 1.0, 0.05, 4.0) is MedicalResult.Err)
    assertTrue(MedicalPhysicsEngine.acousticImpedanceInterface(-1.0, 1.6e6) is MedicalResult.Err)
    assertTrue(MedicalPhysicsEngine.dopplerFrequencyShift(5e6, 500.0, 0.0, 1540.0) is MedicalResult.Err) // high Mach
    assertTrue(MedicalPhysicsEngine.petCoincidenceRates(1e6, 0.0, 0.0) is MedicalResult.Err)
    assertTrue(MedicalPhysicsEngine.petCoincidenceRates(1e6, 100.0, 0.0, detectorEfficiency = 1.5) is MedicalResult.Err)
    assertTrue(MedicalPhysicsEngine.spectProjectionCounts(1e6, 60.0, 0.0, 0.03, 0.0002) is MedicalResult.Err)
    assertTrue(abs(NuclearPhysicsEngine.radiationDose(0.0, 1.0).getOrThrow().absorbedDoseGy) == 0.0)
  }
}
