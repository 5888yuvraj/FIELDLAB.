package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class WavePropagationEngineTest {

  @Test
  fun waveRelations_matchFundamentalIdentities() {
    val p = WavePropagationParameters(amplitudeM = 0.75, wavelengthM = 4.0, frequencyHz = 0.8, initialPhaseRad = 0.3)
    assertEquals(2.0 * PI / 4.0, p.waveNumberRadPerM, 1e-12)
    assertEquals(2.0 * PI * 0.8, p.angularFrequencyRadPerS, 1e-12)
    assertEquals(1.0 / 0.8, p.periodSeconds, 1e-12)
    assertEquals(3.2, p.waveSpeedMPerS, 1e-12)
    assertEquals(p.angularFrequencyRadPerS / p.waveNumberRadPerM, p.waveSpeedMPerS, 1e-12)
    assertEquals(0.75 * p.angularFrequencyRadPerS, p.maxParticleSpeedMPerS, 1e-12)
  }

  @Test
  fun propagationDirection_movesConstantPhaseCorrectly() {
    val right = WavePropagationEngine(WavePropagationParameters.positiveDirection())
    val left = WavePropagationEngine(WavePropagationParameters.negativeDirection())
    val dt = 0.4
    val dist = right.wavefrontDisplacement(dt)
    assertTrue(dist > 0.0)
    assertEquals(-dist, left.wavefrontDisplacement(dt), 1e-12)
    assertEquals(dist / right.parameters.waveSpeedMPerS, right.travelTimeForDistance(dist), 1e-12)

    // Constant-phase invariance: y(x + v*dt, dt) == y(x, 0) for +x wave.
    val y0 = right.evaluateParticle(1.2, 0.0).displacementYM
    val yShiftRight = right.evaluateParticle(1.2 + dist, dt).displacementYM
    assertEquals(y0, yShiftRight, 1e-12)

    // Constant-phase invariance: y(x - v*dt, dt) == y(x, 0) for -x wave.
    val yl0 = left.evaluateParticle(1.2, 0.0).displacementYM
    val ylShiftLeft = left.evaluateParticle(1.2 - dist, dt).displacementYM
    assertEquals(yl0, ylShiftLeft, 1e-12)
  }

  @Test
  fun particleMotion_satisfiesTransverseShmDifferentialEquation() {
    val p = WavePropagationParameters(amplitudeM = 0.9, wavelengthM = 3.0, frequencyHz = 0.6, direction = WavePropagationDirection.RIGHT)
    val engine = WavePropagationEngine(p)
    val state = engine.evaluateParticle(xM = 1.1, tSeconds = 0.35)
    assertEquals(-p.angularFrequencyRadPerS * p.angularFrequencyRadPerS * state.displacementYM, state.transverseAccelerationMPerS2, 1e-12)
    // Verify finite-difference derivative matches analytical transverse velocity.
    val eps = 1e-6
    val numVy = (engine.evaluateParticle(1.1, 0.35 + eps).displacementYM - engine.evaluateParticle(1.1, 0.35 - eps).displacementYM) / (2.0 * eps)
    assertEquals(numVy, state.transverseVelocityMPerS, 1e-6)
  }

  @Test
  fun phaseComparison_matchesWavelengthSeparation() {
    val engine = WavePropagationEngine(WavePropagationParameters(wavelengthM = 4.0, frequencyHz = 0.5))
    val oneLambda = engine.comparePhase(1.0, 5.0)
    assertEquals(1.0, oneLambda.wavelengthFraction, 1e-12)
    assertEquals(2.0 * PI, oneLambda.rawPhaseDiffRad, 1e-12)
    assertEquals(0.0, oneLambda.wrappedPhaseDiffRad, 1e-12)
    assertEquals(engine.evaluateParticle(1.0, 0.25).displacementYM, engine.evaluateParticle(5.0, 0.25).displacementYM, 1e-12)

    val halfLambda = engine.comparePhase(1.0, 3.0)
    assertEquals(0.5, halfLambda.wavelengthFraction, 1e-12)
    assertEquals(PI, halfLambda.rawPhaseDiffRad, 1e-12)
    assertEquals(-engine.evaluateParticle(1.0, 0.25).displacementYM, engine.evaluateParticle(3.0, 0.25).displacementYM, 1e-12)
  }

  @Test
  fun samplingDeterminismAndValidation() {
    val p = WavePropagationParameters.shortWavelength()
    val a = WavePropagationEngine(p)
    val b = WavePropagationEngine(p)
    repeat(80) {
      assertTrue(a.step(1.0 / 60.0))
      assertTrue(b.step(1.0 / 60.0))
    }
    val pa = a.sampleProfile(0.0, 8.0, 100)
    val pb = b.sampleProfile(0.0, 8.0, 100)
    assertEquals(pa.size, pb.size)
    assertEquals(pa[42].yM, pb[42].yM, 0.0)
    val hist = a.sampleParticleHistory(2.0, 0.0, 4.0, 80)
    assertEquals(80, hist.size)

    assertFalse(a.step(0.0))
    assertFalse(a.step(-0.1))
    assertFalse(a.step(Double.NaN))
    assertThrows(IllegalArgumentException::class.java) { WavePropagationParameters(amplitudeM = -0.2) }
    assertThrows(IllegalArgumentException::class.java) { WavePropagationParameters(wavelengthM = 0.0) }
    assertThrows(IllegalArgumentException::class.java) { WavePropagationParameters(frequencyHz = -1.0) }
    assertThrows(IllegalArgumentException::class.java) { WavePropagationParameters(initialPhaseRad = Double.POSITIVE_INFINITY) }
    assertThrows(IllegalArgumentException::class.java) { a.travelTimeForDistance(-1.0) }
    assertThrows(IllegalArgumentException::class.java) { a.sampleProfile(5.0, 2.0, 10) }
  }
}
