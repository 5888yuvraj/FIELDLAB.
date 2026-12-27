package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

class WaveSuperpositionEngineTest {

  @Test
  fun algebraicDisplacementAdditionHoldsForTwoAndMultipleWaves() {
    val waves = WaveSuperpositionEngine.multiWaveHarmonicStack()
    val engine = WaveSuperpositionEngine(initialWaves = waves)

    for (x in listOf(0.0, 1.3, 3.7, 6.2, 9.8)) {
      val s = engine.evaluateWaves(x, tSeconds = 0.42)
      assertEquals(3, s.components.size)
      assertEquals(s.components.sum(), s.resultantM, 1e-12)
    }
  }

  @Test
  fun constructiveDestructiveAndUnequalPartialCancellationAreExact() {
    val cons = WaveSuperpositionEngine(initialWaves = WaveSuperpositionEngine.constructiveTwoWave())
    val cSum = cons.analyzeTwoWaveResultant()
    assertTrue(cSum.isUniformFrequencyAndDirection)
    assertEquals(1.10, cSum.resultantAmplitudeM!!, 1e-12)
    assertEquals(InterferenceClassification.CONSTRUCTIVE, cSum.classification)

    val dest = WaveSuperpositionEngine(initialWaves = WaveSuperpositionEngine.destructiveTwoWave())
    val dSum = dest.analyzeTwoWaveResultant()
    assertEquals(0.0, dSum.resultantAmplitudeM!!, 1e-12)
    assertEquals(InterferenceClassification.DESTRUCTIVE, dSum.classification)
    assertEquals(0.0, dest.evaluateWaves(2.7, 0.9).resultantM, 1e-12)

    val unequal = WaveSuperpositionEngine(initialWaves = WaveSuperpositionEngine.partialUnequalTwoWave())
    val uSum = unequal.analyzeTwoWaveResultant()
    assertEquals(0.30, uSum.resultantAmplitudeM!!, 1e-12)
    assertEquals(0.30, uSum.minPossibleAmplitudeM, 1e-12)
    assertEquals(1.10, uSum.maxPossibleAmplitudeM, 1e-12)
    assertEquals(InterferenceClassification.DESTRUCTIVE, uSum.classification)
  }

  @Test
  fun resultantAmplitudeFormulaMatchesArbitraryPhaseDifference() {
    val a1 = 0.8
    val a2 = 0.5
    val dPhi = PI / 3.0 // 60°: cos(60°) = 0.5
    val expected = sqrt(a1 * a1 + a2 * a2 + 2.0 * a1 * a2 * 0.5)
    assertEquals(expected, WaveSuperpositionEngine.resultantAmplitude(a1, a2, dPhi), 1e-12)

    // Quadrature check
    val quad = WaveSuperpositionEngine.resultantAmplitude(0.6, 0.8, PI / 2.0)
    assertEquals(1.0, quad, 1e-12)

    val engine = WaveSuperpositionEngine(
      initialWaves = listOf(
        SuperpositionWaveComponent(a1, 4.0, 0.5, 0.0),
        SuperpositionWaveComponent(a2, 4.0, 0.5, dPhi),
      ),
    )
    val summary = engine.analyzeTwoWaveResultant()
    assertEquals(expected, summary.resultantAmplitudeM!!, 1e-12)
    assertEquals(InterferenceClassification.PARTIAL, summary.classification)
  }

  @Test
  fun differentFrequencyWavesStillSumAlgebraicallyWithoutSingleStationaryAmplitude() {
    val engine = WaveSuperpositionEngine(initialWaves = WaveSuperpositionEngine.differentFrequencyWaves())
    val summary = engine.analyzeTwoWaveResultant()
    assertFalse(summary.isUniformFrequencyAndDirection)
    assertNull(summary.resultantAmplitudeM)

    val s = engine.evaluateWaves(3.1, 1.25)
    assertEquals(s.components[0] + s.components[1], s.resultantM, 1e-12)
  }

  @Test
  fun coherentSourcesIdentifyConstructiveAndDestructivePathDifferences() {
    val engine = WaveSuperpositionEngine(
      initialCoherent = CoherentSourcesParameters(
        sourceSeparationM = 3.0,
        wavelengthM = 1.5,
        amplitude1M = 0.6,
        amplitude2M = 0.6,
        relativePhaseRad = 0.0,
      ),
    )

    // Central axis y = 0 => Δr = 0 => constructive m = 0
    val center = engine.evaluateCoherentPoint(xM = 6.0, yM = 0.0)
    assertEquals(0.0, center.pathDifferenceM, 1e-12)
    assertEquals(1.2, center.resultantAmplitudeM, 1e-12)
    assertEquals(InterferenceClassification.CONSTRUCTIVE, center.classification)

    // Construct a point with exact Δr = λ/2 = 0.75 m along source line x = 0, y ∈ (-1.5, 1.5)
    // r2 = 1.5 - y, r1 = 1.5 + y => r2 - r1 = -2y = 0.75 => y = -0.375
    val halfLambda = engine.evaluateCoherentPoint(xM = 0.0, yM = -0.375)
    assertEquals(0.75, halfLambda.pathDifferenceM, 1e-12)
    assertEquals(0.5, halfLambda.orderM, 1e-12)
    assertEquals(0.0, halfLambda.resultantAmplitudeM, 1e-12)
    assertEquals(InterferenceClassification.DESTRUCTIVE, halfLambda.classification)
  }

  @Test
  fun oppositeAndSameDirectionPulsesOverlapThenContinueIndependently() {
    val engine = WaveSuperpositionEngine(initialPulses = WaveSuperpositionEngine.oppositePulsesConstructive())

    // Before overlap (t = 0): peaks near x = 2.5 and x = 9.5
    val p0Left = engine.evaluatePulses(2.5, 0.0)
    assertEquals(0.65, p0Left.resultantM, 1e-4)

    // Exact overlap (t = 1.75 s: both centers at x = 6.0)
    val overlap = engine.evaluatePulses(6.0, 1.75)
    assertEquals(1.20, overlap.resultantM, 1e-12)

    // After overlap (t = 3.5 s: pulse 1 moved right to 9.5, pulse 2 moved left to 2.5)
    val after1 = engine.evaluatePulses(9.5, 3.5)
    val after2 = engine.evaluatePulses(2.5, 3.5)
    assertEquals(0.65, after1.components[0], 1e-12)
    assertEquals(0.55, after2.components[1], 1e-12)
    assertEquals(0.65, after1.resultantM, 1e-4)
    assertEquals(0.55, after2.resultantM, 1e-4)

    // Destructive opposite pulses cancel completely at overlap center
    val cancelEngine = WaveSuperpositionEngine(initialPulses = WaveSuperpositionEngine.oppositePulsesDestructive())
    assertEquals(0.0, cancelEngine.evaluatePulses(6.0, 1.75).resultantM, 1e-12)
    assertNotNull(cancelEngine.evaluatePulses(9.5, 3.5).resultantM)
  }

  @Test
  fun invalidAndZeroAmplitudeInputsAreHandledSafely() {
    val zeroEngine = WaveSuperpositionEngine(
      initialWaves = listOf(
        SuperpositionWaveComponent(0.0, 4.0, 0.5),
        SuperpositionWaveComponent(0.0, 4.0, 0.5),
      ),
    )
    assertEquals(0.0, zeroEngine.evaluateWaves(2.0, 1.0).resultantM, 0.0)
    assertEquals(InterferenceClassification.ZERO, zeroEngine.analyzeTwoWaveResultant().classification)

    var threw = false
    try {
      SuperpositionWaveComponent(amplitudeM = 0.5, wavelengthM = 0.0, frequencyHz = 1.0)
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue(threw)

    var threwPulse = false
    try {
      WavePulseComponent(0.5, 2.0, widthSigmaM = -0.1, speedMPerS = 1.0, direction = WavePropagationDirection.RIGHT)
    } catch (_: IllegalArgumentException) {
      threwPulse = true
    }
    assertTrue(threwPulse)
  }
}
