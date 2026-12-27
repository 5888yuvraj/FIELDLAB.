package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class WaveDisplacementPhaseEngineTest {

  @Test
  fun phaseWrappingAndEquivalence_handleModuloTwoPiCorrectly() {
    assertEquals(0.0, WaveDisplacementPhaseParameters.wrapZeroToTwoPi(2.0 * PI), 1e-12)
    assertEquals(0.5 * PI, WaveDisplacementPhaseParameters.wrapZeroToTwoPi(2.5 * PI), 1e-12)
    assertEquals(1.5 * PI, WaveDisplacementPhaseParameters.wrapZeroToTwoPi(-0.5 * PI), 1e-12)

    assertEquals(PI, WaveDisplacementPhaseParameters.wrapMinusPiToPi(PI), 1e-12)
    assertEquals(PI, WaveDisplacementPhaseParameters.wrapMinusPiToPi(-PI), 1e-12)
    assertEquals(-0.5 * PI, WaveDisplacementPhaseParameters.wrapMinusPiToPi(1.5 * PI), 1e-12)

    assertTrue(WaveDisplacementPhaseParameters.arePhasesEquivalent(0.3, 0.3 + 4.0 * PI))
    assertTrue(WaveDisplacementPhaseParameters.arePhasesEquivalent(-0.2, 2.0 * PI - 0.2))
    assertFalse(WaveDisplacementPhaseParameters.arePhasesEquivalent(0.0, PI))

    assertEquals(WavePhaseRelation.IN_PHASE, WaveDisplacementPhaseParameters.classifyPhaseDifference(2.0 * PI))
    assertEquals(WavePhaseRelation.OPPOSITE_PHASE, WaveDisplacementPhaseParameters.classifyPhaseDifference(3.0 * PI))
    assertEquals(WavePhaseRelation.QUADRATURE, WaveDisplacementPhaseParameters.classifyPhaseDifference(-0.5 * PI))
    assertEquals(WavePhaseRelation.INTERMEDIATE, WaveDisplacementPhaseParameters.classifyPhaseDifference(PI / 3.0))
  }

  @Test
  fun spatialAndTemporalPhaseDifferences_matchPathAndPeriodRelations() {
    val params = WaveDisplacementPhaseParameters(
      amplitude1M = 0.6,
      amplitude2M = 0.6,
      wavelengthM = 4.0,
      frequencyHz = 0.5, // T = 2.0 s, v = 2.0 m/s
      direction = WavePropagationDirection.RIGHT,
    )
    val engine = WaveDisplacementPhaseEngine(params)

    // Δx = λ/2 = 2.0 m => Δφ_spatial = π (opposite phase)
    val halfLambda = engine.analyzePhaseDifference(x1M = 1.0, x2M = 3.0, t1Seconds = 0.4, t2Seconds = 0.4)
    assertEquals(2.0, halfLambda.pathDifferenceM, 1e-12)
    assertEquals(0.5, halfLambda.pathDiffWavelengthFraction, 1e-12)
    assertEquals(PI, halfLambda.spatialPhaseDiffRad, 1e-12)
    assertEquals(0.0, halfLambda.temporalPhaseDiffRad, 1e-12)
    assertEquals(WavePhaseRelation.OPPOSITE_PHASE, halfLambda.spatialRelation)
    assertEquals(2.0, engine.pathDifferenceForPhase(PI), 1e-12)

    // Pure temporal difference: Δt = T/2 = 1.0 s at fixed x => Δφ_temporal = -π for +x wave
    val halfPeriod = engine.analyzePhaseDifference(x1M = 1.5, x2M = 1.5, t1Seconds = 0.2, t2Seconds = 1.2)
    assertEquals(0.0, halfPeriod.spatialPhaseDiffRad, 1e-12)
    assertEquals(-PI, halfPeriod.temporalPhaseDiffRad, 1e-12)
    assertEquals(WavePhaseRelation.OPPOSITE_PHASE, halfPeriod.temporalRelation)

    // Constant-phase wavefront: Δx = +v Δt => Δφ_total = 0
    val wavefront = engine.analyzePhaseDifference(x1M = 1.0, x2M = 2.0, t1Seconds = 0.0, t2Seconds = 0.5)
    assertEquals(0.0, wavefront.totalPhaseDiffRad, 1e-12)
  }

  @Test
  fun travelingWaveDirection_flipsSignOfTemporalPhase() {
    val right = WaveDisplacementPhaseEngine(WaveDisplacementPhaseParameters.inPhase())
    val left = WaveDisplacementPhaseEngine(WaveDisplacementPhaseParameters.inPhase().copy(direction = WavePropagationDirection.LEFT))

    val dt = 0.3
    val dx = right.parameters.waveSpeedMPerS * dt
    assertEquals(
      right.evaluate(1.0, 0.0).displacement1M,
      right.evaluate(1.0 + dx, dt).displacement1M,
      1e-12,
    )
    assertEquals(
      left.evaluate(3.0, 0.0).displacement1M,
      left.evaluate(3.0 - dx, dt).displacement1M,
      1e-12,
    )
  }

  @Test
  fun twoWaveSuperposition_matchesExactPhasorResultant() {
    // In phase: A_res = A1 + A2 = 1.2
    val inP = WaveDisplacementPhaseParameters.inPhase()
    assertEquals(1.2, inP.resultantAmplitudeM, 1e-12)
    assertEquals(WavePhaseRelation.IN_PHASE, inP.wavePhaseRelation)

    // Opposite phase: A_res = 0 (complete cancellation)
    val opp = WaveDisplacementPhaseParameters.oppositePhase()
    assertEquals(0.0, opp.resultantAmplitudeM, 1e-12)
    assertEquals(0.0, opp.resultantPhaseRad, 1e-12)
    val oppEngine = WaveDisplacementPhaseEngine(opp)
    assertEquals(0.0, oppEngine.evaluate(1.37, 0.61).resultantDisplacementM, 1e-12)

    // Quadrature: A_res = sqrt(A1² + A2²)
    val quad = WaveDisplacementPhaseParameters.quadrature()
    assertEquals(sqrt(0.6 * 0.6 + 0.6 * 0.6), quad.resultantAmplitudeM, 1e-12)

    // General intermediate case: verify pointwise sum equals A_res sin(kx + s ωt + φ_res)
    val inter = WaveDisplacementPhaseParameters.intermediate()
    val interEngine = WaveDisplacementPhaseEngine(inter)
    val s = interEngine.evaluate(1.73, 0.42)
    val expected = inter.resultantAmplitudeM * sin(
      inter.waveNumberRadPerM * 1.73 - inter.angularFrequencyRadPerS * 0.42 + inter.resultantPhaseRad,
    )
    assertEquals(expected, s.resultantDisplacementM, 1e-12)
  }

  @Test
  fun determinismInvalidStepsAndParameterValidation() {
    val e1 = WaveDisplacementPhaseEngine(WaveDisplacementPhaseParameters.intermediate())
    val e2 = WaveDisplacementPhaseEngine(WaveDisplacementPhaseParameters.intermediate())
    repeat(25) {
      assertTrue(e1.step(0.02))
      assertTrue(e2.step(0.02))
    }
    assertEquals(e1.evaluate(2.1), e2.evaluate(2.1))
    assertFalse(e1.step(0.0))
    assertFalse(e1.step(-0.1))
    assertFalse(e1.step(Double.NaN))
    e1.reset()
    assertEquals(0.0, e1.timeSeconds, 0.0)

    // Degenerate zero amplitudes allowed
    val zero = WaveDisplacementPhaseParameters(amplitude1M = 0.0, amplitude2M = 0.0)
    assertEquals(0.0, zero.resultantAmplitudeM, 0.0)

    val badBuilders = listOf(
      { WaveDisplacementPhaseParameters(amplitude1M = -0.1) },
      { WaveDisplacementPhaseParameters(amplitude2M = -0.1) },
      { WaveDisplacementPhaseParameters(wavelengthM = 0.0) },
      { WaveDisplacementPhaseParameters(frequencyHz = -0.5) },
      { WaveDisplacementPhaseParameters(phase1Rad = Double.NaN) },
      { WaveDisplacementPhaseParameters(phase2Rad = Double.POSITIVE_INFINITY) },
    )
    for (build in badBuilders) {
      var threw = false
      try {
        build()
      } catch (_: IllegalArgumentException) {
        threw = true
      }
      assertTrue("Expected IllegalArgumentException", threw)
    }
  }
}
