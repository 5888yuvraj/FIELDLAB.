package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class BeatsEngineTest {

  @Test
  fun equalAmplitudeFactorization_matchesSumAndDistinguishesBeatRate() {
    val p = BeatsParameters.slowBeats() // A=1, f1=5.0, f2=5.5
    val engine = BeatsEngine(p)
    val a = engine.analysis

    assertEquals(BeatsRegime.BEATS, a.regime)
    assertTrue(a.isEqualAmplitude)
    assertEquals(0.5, a.beatFrequencyHz, 1e-12)
    assertEquals(2.0, a.beatPeriodSeconds!!, 1e-12)
    assertEquals(5.25, a.carrierFrequencyHz, 1e-12)
    // Angular rate of signed cosine envelope is |Δω|/2 = π/2 rad/s, distinct from f_beat = 0.5 Hz.
    assertEquals(0.5 * PI, a.envelopeAngularRateRadPerS, 1e-12)
    assertEquals(2.0, a.envelopeMaxM, 1e-12)
    assertEquals(0.0, a.envelopeMinM, 1e-12)
    assertEquals(1.0, a.modulationDepth, 1e-12)

    val samples = engine.sampleWindow(0.0, 4.0, 241)
    samples.forEach { s ->
      assertNotNull(s.signedFactorEnvelopeM)
      assertEquals(s.envelopeAmplitudeM, abs(s.signedFactorEnvelopeM!!), 1e-12)
      val snap = engine.snapshotAt(s.timeSeconds)
      val factored = snap.signedFactorEnvelopeM!! * snap.carrierCos!!
      assertEquals(snap.resultantXM, factored, 1e-12)
    }
  }

  @Test
  fun unequalAmplitudes_usesGeneralEnvelopeAndDisablesEqualFactorization() {
    val p = BeatsParameters.unequalAmplitudes() // A1=1.0, A2=0.45, f1=5.0, f2=5.8
    val engine = BeatsEngine(p)
    val a = engine.analysis

    assertEquals(BeatsRegime.BEATS, a.regime)
    assertFalse(a.isEqualAmplitude)
    assertEquals(0.8, a.beatFrequencyHz, 1e-12)
    assertEquals(1.25, a.beatPeriodSeconds!!, 1e-12)
    assertEquals(1.45, a.envelopeMaxM, 1e-12)
    assertEquals(0.55, a.envelopeMinM, 1e-12)
    assertEquals(0.45, a.modulationDepth, 1e-12)

    val atConstructive = engine.snapshotAt(0.0)
    assertNull(atConstructive.signedFactorEnvelopeM)
    assertNull(atConstructive.carrierCos)
    assertEquals(1.45, atConstructive.envelopeAmplitudeM, 1e-12)
    assertEquals(BeatsInterferenceState.CONSTRUCTIVE, atConstructive.interferenceState)

    val atDestructive = engine.snapshotAt(0.5 * a.beatPeriodSeconds)
    assertEquals(0.55, atDestructive.envelopeAmplitudeM, 1e-12)
    assertEquals(BeatsInterferenceState.DESTRUCTIVE, atDestructive.interferenceState)
    // Resultant displacement never exceeds envelope magnitude.
    engine.sampleWindow(0.0, 2.5, 200).forEach { s ->
      assertNull(s.signedFactorEnvelopeM)
      assertTrue(abs(s.resultantM) <= s.envelopeAmplitudeM + 1e-12)
    }
  }

  @Test
  fun identicalFrequenciesAndDestructivePhase_reportNoBeats() {
    val inPhase = BeatsEngine(BeatsParameters.identicalFrequencies())
    assertEquals(BeatsRegime.IDENTICAL_FREQUENCY, inPhase.analysis.regime)
    assertFalse(inPhase.analysis.hasBeats)
    assertEquals(0.0, inPhase.analysis.beatFrequencyHz, 0.0)
    assertNull(inPhase.analysis.beatPeriodSeconds)
    assertEquals(2.0, inPhase.analysis.staticResultantAmplitudeM!!, 1e-12)

    val destructive = BeatsEngine(BeatsParameters.destructivePhase())
    assertEquals(BeatsRegime.IDENTICAL_FREQUENCY, destructive.analysis.regime)
    assertEquals(0.0, destructive.analysis.staticResultantAmplitudeM!!, 1e-12)
    assertEquals(0.0, destructive.snapshotAt(0.37).resultantXM, 1e-12)
    assertEquals(0.0, destructive.snapshotAt(0.37).envelopeAmplitudeM, 1e-12)
  }

  @Test
  fun frequencyOrderingReversal_preservesBeatFrequencyAndPeriod() {
    val p1 = BeatsParameters(amplitude1M = 1.0, amplitude2M = 1.0, frequency1Hz = 5.0, frequency2Hz = 6.2)
    val p2 = BeatsParameters(amplitude1M = 1.0, amplitude2M = 1.0, frequency1Hz = 6.2, frequency2Hz = 5.0)
    val a1 = BeatsEngine.analyze(p1)
    val a2 = BeatsEngine.analyze(p2)

    assertEquals(1.2, a1.beatFrequencyHz, 1e-12)
    assertEquals(a1.beatFrequencyHz, a2.beatFrequencyHz, 1e-12)
    assertEquals(a1.beatPeriodSeconds!!, a2.beatPeriodSeconds!!, 1e-12)
    assertEquals(-1.2, a1.frequencyDifferenceHz, 1e-12)
    assertEquals(1.2, a2.frequencyDifferenceHz, 1e-12)
  }

  @Test
  fun kinematicsDeterminismAndValidation() {
    val p = BeatsParameters.fastBeats()
    val a = BeatsEngine(p)
    val b = BeatsEngine(p)
    repeat(120) {
      assertTrue(a.step(1.0 / 120.0))
      assertTrue(b.step(1.0 / 120.0))
    }
    val sa = a.snapshot()
    val sb = b.snapshot()
    assertEquals(sa.resultantXM, sb.resultantXM, 0.0)
    assertEquals(sa.resultantVMPerS, sb.resultantVMPerS, 0.0)
    assertEquals(sa.resultantAMPerS2, sb.resultantAMPerS2, 0.0)
    assertEquals(sa.x1M + sa.x2M, sa.resultantXM, 1e-12)
    assertEquals(sa.v1MPerS + sa.v2MPerS, sa.resultantVMPerS, 1e-12)

    // Single tone and zero signal limits
    assertEquals(BeatsRegime.SINGLE_TONE, BeatsEngine.analyze(BeatsParameters(amplitude1M = 1.0, amplitude2M = 0.0)).regime)
    assertEquals(0.0, BeatsEngine.analyze(BeatsParameters(amplitude1M = 1.0, amplitude2M = 0.0)).modulationDepth, 1e-12)
    assertEquals(BeatsRegime.ZERO_SIGNAL, BeatsEngine.analyze(BeatsParameters(amplitude1M = 0.0, amplitude2M = 0.0)).regime)

    assertFalse(a.step(0.0))
    assertFalse(a.step(-0.01))
    assertFalse(a.step(Double.NaN))
    assertFalse(a.step(Double.POSITIVE_INFINITY))

    assertThrows(IllegalArgumentException::class.java) { BeatsParameters(amplitude1M = -1.0) }
    assertThrows(IllegalArgumentException::class.java) { BeatsParameters(frequency1Hz = 0.0) }
    assertThrows(IllegalArgumentException::class.java) { BeatsParameters(frequency2Hz = -5.0) }
    assertThrows(IllegalArgumentException::class.java) { BeatsParameters(phase1Rad = Double.NaN) }
    assertThrows(IllegalArgumentException::class.java) { a.sampleWindow(2.0, 1.0, 10) }
    assertThrows(IllegalArgumentException::class.java) { a.sampleWindow(0.0, 1.0, 1) }
  }
}
