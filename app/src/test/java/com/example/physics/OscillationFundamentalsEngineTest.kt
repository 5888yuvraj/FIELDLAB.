package com.example.physics

import com.example.physics.waves.OscillationFundamentalsFacade
import com.example.physics.waves.PeriodicWaveformPreset
import com.example.physics.waves.RestoringKindPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class OscillationFundamentalsEngineTest {

  @Test
  fun w1_periodicMotion_distinguishesHarmonicSineFromNonShmWaveforms() {
    val sine = OscillationFundamentalsFacade.evaluatePeriodicMotion(PeriodicWaveformPreset.SINE, amplitude = 2.0, periodS = 4.0)
    assertTrue(sine.isSimpleHarmonic)
    assertEquals(0.25, sine.frequencyHz, 1e-6)
    assertEquals(PI / 2.0, sine.angularFrequencyRadPerS, 1e-6)
    assertEquals(listOf(0.0, 4.0, 8.0, 12.0), sine.cycleMarkersS)
    // Repeating identically after one full period T
    val y0 = sine.timeCurveToX.first().second
    val yAtT = sine.timeCurveToX.first { abs(it.first - 4.0) < 1e-6 }.second
    assertEquals(y0, yAtT, 1e-5)

    for (nonShm in listOf(PeriodicWaveformPreset.TRIANGLE, PeriodicWaveformPreset.SQUARE, PeriodicWaveformPreset.SAWTOOTH)) {
      val eval = OscillationFundamentalsFacade.evaluatePeriodicMotion(nonShm, amplitude = 1.5, periodS = 2.0)
      assertFalse("Expected $nonShm to be non-SHM", eval.isSimpleHarmonic)
      assertEquals(0.5, eval.frequencyHz, 1e-6)
    }
  }

  @Test
  fun w2_oscillatoryMotion_comparesLinearShmAgainstHardeningAndSofteningRestoringForces() {
    val ideal = OscillationFundamentalsFacade.evaluateOscillatoryMotion(RestoringKindPreset.IDEAL_SHM, amplitudeM = 1.0, baseOmegaRadPerS = 3.0, evalTimeS = 0.0)
    assertTrue(ideal.isIdealShm)
    assertEquals(-9.0, ideal.restoringForcePerKg, 1e-5)

    val hardening = OscillationFundamentalsFacade.evaluateOscillatoryMotion(RestoringKindPreset.HARDENING, amplitudeM = 1.0, baseOmegaRadPerS = 3.0, evalTimeS = 0.0)
    assertFalse(hardening.isIdealShm)
    // Harder restoring force magnitude at same positive displacement
    assertTrue(hardening.restoringForcePerKg < ideal.restoringForcePerKg)

    val softening = OscillationFundamentalsFacade.evaluateOscillatoryMotion(RestoringKindPreset.SOFTENING, amplitudeM = 1.0, baseOmegaRadPerS = 3.0, evalTimeS = 0.0)
    assertFalse(softening.isIdealShm)
    assertTrue(softening.restoringForcePerKg > ideal.restoringForcePerKg)
    assertTrue(softening.restoringForcePerKg < 0.0) // still restoring toward equilibrium
  }

  @Test
  fun w3_amplitudePeriodFrequency_satisfiesExactSiRelations() {
    val eval = OscillationFundamentalsFacade.evaluateAmpPeriodFreq(amplitudeM = 1.8, periodS = 2.5)
    assertEquals(1.8, eval.amplitudeM, 1e-6)
    assertEquals(2.5, eval.periodS, 1e-6)
    assertEquals(0.4, eval.frequencyHz, 1e-6)
    assertEquals(2.0 * PI * 0.4, eval.angularFrequencyRadPerS, 1e-6)
    assertEquals(2500.0, eval.periodMs, 1e-3)
    assertEquals(1.8, eval.timeCurveToX.first().second, 1e-6)
  }

  @Test
  fun w4_angularFrequencyAndPhase_wrapsPhaseDiffAndLabelsLeadLag() {
    val lead = OscillationFundamentalsFacade.evaluateAngularFreqPhase(angularFrequencyRadPerS = PI, phase1Rad = 0.0, phase2Rad = PI / 2.0)
    assertEquals(0.5, lead.frequencyHz, 1e-6)
    assertEquals(2.0, lead.periodS, 1e-6)
    assertEquals(PI / 2.0, lead.wrappedPhaseDiffRad, 1e-6)
    assertEquals(90.0, lead.wrappedPhaseDiffDeg, 1e-4)
    assertEquals("WAVE 2 LEADS", lead.leadLagLabel)

    val wrapped = OscillationFundamentalsFacade.evaluateAngularFreqPhase(phase1Rad = 0.0, phase2Rad = 1.5 * PI)
    assertEquals(-PI / 2.0, wrapped.wrappedPhaseDiffRad, 1e-6)
    assertEquals("WAVE 2 LAGS", wrapped.leadLagLabel)

    val inPhase = OscillationFundamentalsFacade.evaluateAngularFreqPhase(phase1Rad = 0.5, phase2Rad = 0.5 + 2.0 * PI)
    assertEquals("IN PHASE", inPhase.leadLagLabel)
    assertEquals(0.0, inPhase.wrappedPhaseDiffRad, 1e-5)

    val anti = OscillationFundamentalsFacade.evaluateAngularFreqPhase(phase1Rad = 0.0, phase2Rad = PI)
    assertEquals("ANTIPHASE (π)", anti.leadLagLabel)
  }

  @Test
  fun w6ToW9_shmKinematics_reusesOscillationEngineAndMatchesCosineIdentities() {
    val m = 2.0
    val k = 18.0 // omega = sqrt(9) = 3 rad/s
    val amp = 1.2
    val phi = PI / 6.0
    val t = 0.42
    val eval = OscillationFundamentalsFacade.evaluateShmKinematics(
      massKg = m,
      springConstantNPerM = k,
      amplitudeM = amp,
      initialPhaseRad = phi,
      evalTimeS = t,
    )
    val omega = sqrt(k / m)
    assertEquals(3.0, eval.omegaRadPerS, 1e-6)
    assertEquals(2.0 * PI / 3.0, eval.periodS, 1e-6)
    assertEquals(3.0 / (2.0 * PI), eval.frequencyHz, 1e-6)

    // W6: x = A cos(ωt + φ)
    val expectedX = amp * cos(omega * t + phi)
    assertEquals(expectedX, eval.displacementM, 1e-5)

    // W7: v = −Aω sin(ωt + φ) and |v| = ω sqrt(A² − x²)
    val expectedV = -amp * omega * sin(omega * t + phi)
    assertEquals(expectedV, eval.velocityMPerS, 1e-5)
    assertEquals(abs(eval.velocityMPerS), eval.speedIdentityCheckMPerS, 1e-5)
    assertEquals(amp * omega, eval.maxSpeedMPerS, 1e-6)

    // W8: a = −ω² x
    assertEquals(-omega * omega * eval.displacementM, eval.accelerationMPerS2, 1e-5)
    assertEquals(amp * omega * omega, eval.maxAccelerationMPerS2, 1e-6)

    // W9: F = −k x = m a
    assertEquals(-k * eval.displacementM, eval.restoringForceN, 1e-5)
    assertEquals(m * eval.accelerationMPerS2, eval.restoringForceN, 1e-5)
    assertEquals(k * amp, eval.maxForceN, 1e-6)
    assertEquals(3, eval.xToForceLine.size)
    assertEquals(65, eval.xToVelocityEllipse.size)
  }
}
