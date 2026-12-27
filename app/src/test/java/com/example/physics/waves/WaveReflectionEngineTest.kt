package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class WaveReflectionEngineTest {

  @Test
  fun fixedEndInvertsPulsePhaseAndEnforcesZeroBoundaryDisplacement() {
    val engine = WaveReflectionEngine(WaveReflectionParameters.fixedEndPulse())
    val tHit = engine.boundaryArrivalTimeSeconds

    assertEquals(-1.0, engine.parameters.reflectionCoefficient, 1e-12)
    assertEquals(1.0, engine.parameters.energyReflectionCoefficient, 1e-12)
    assertEquals(PI, engine.parameters.reflectionPhaseShiftRad, 1e-12)
    assertTrue(engine.parameters.isPhaseInverted)

    // At boundary interaction, y(x_B, t) = 0 identically
    assertEquals(0.0, engine.evaluate(engine.parameters.boundaryXM, tHit).resultantM, 1e-12)
    assertEquals(0.0, engine.evaluate(engine.parameters.boundaryXM, tHit - 0.15).resultantM, 1e-12)
    assertEquals(ReflectionStage.INTERACTING, engine.stageAt(tHit))

    // Post-reflection: reflected pulse travels left (-x) and is inverted (-A_i)
    val tAfter = tHit + 1.2
    val cRef = engine.reflectedCenterAt(tAfter)
    assertTrue(cRef < engine.parameters.boundaryXM)
    assertEquals(ReflectionStage.REFLECTED, engine.stageAt(tAfter))
    val peak = engine.evaluate(cRef, tAfter)
    assertEquals(-engine.parameters.incidentAmplitudeM, peak.reflectedM, 1e-12)
    assertEquals(peak.incidentM + peak.reflectedM, peak.resultantM, 1e-12)
  }

  @Test
  fun freeEndPreservesPhaseAndEnforcesZeroBoundarySlope() {
    val engine = WaveReflectionEngine(WaveReflectionParameters.freeEndPulse())
    val tHit = engine.boundaryArrivalTimeSeconds

    assertEquals(1.0, engine.parameters.reflectionCoefficient, 1e-12)
    assertEquals(1.0, engine.parameters.energyReflectionCoefficient, 1e-12)
    assertEquals(0.0, engine.parameters.reflectionPhaseShiftRad, 1e-12)
    assertFalse(engine.parameters.isPhaseInverted)

    // At boundary hit, amplitude doubles and slope dy/dx = 0
    val hit = engine.evaluate(engine.parameters.boundaryXM, tHit)
    assertEquals(2.0 * engine.parameters.incidentAmplitudeM, hit.resultantM, 1e-12)
    assertEquals(0.0, engine.boundarySlopeAt(tHit), 1e-5)

    // Post-reflection: pulse is upright (+A_i) and moving left
    val tAfter = tHit + 1.2
    val peak = engine.evaluate(engine.reflectedCenterAt(tAfter), tAfter)
    assertEquals(engine.parameters.incidentAmplitudeM, peak.reflectedM, 1e-12)
  }

  @Test
  fun impedanceJunctionConservesEnergyAndMatchesContinuity() {
    val lightToHeavy = WaveReflectionEngine(WaveReflectionParameters.lightToHeavyJunction())
    val p1 = lightToHeavy.parameters
    assertEquals(-0.5, p1.reflectionCoefficient, 1e-12)
    assertEquals(0.5, p1.transmissionCoefficient, 1e-12)
    assertEquals(0.25, p1.energyReflectionCoefficient, 1e-12)
    assertEquals(0.75, p1.energyTransmissionCoefficient, 1e-12)
    assertEquals(1.0, p1.energyReflectionCoefficient + p1.energyTransmissionCoefficient, 1e-12)
    assertTrue(p1.isPhaseInverted)

    // Continuity at junction x = x_B
    val tSample = lightToHeavy.boundaryArrivalTimeSeconds - 0.1
    val left = lightToHeavy.evaluate(p1.boundaryXM, tSample).resultantM
    val right = lightToHeavy.evaluate(p1.boundaryXM + 1e-6, tSample).transmittedM
    assertEquals(left, right, 1e-4)

    // Heavy-to-light: positive r (no inversion)
    val heavyToLight = WaveReflectionEngine(WaveReflectionParameters.heavyToLightJunction())
    assertEquals(0.5, heavyToLight.parameters.reflectionCoefficient, 1e-12)
    assertEquals(0.25, heavyToLight.parameters.energyReflectionCoefficient, 1e-12)
    assertFalse(heavyToLight.parameters.isPhaseInverted)

    // Matched junction: r = 0, full energy transmission
    val matched = WaveReflectionEngine(WaveReflectionParameters.matchedJunction())
    assertEquals(0.0, matched.parameters.reflectionCoefficient, 1e-12)
    assertEquals(0.0, matched.parameters.energyReflectionCoefficient, 1e-12)
    assertEquals(1.0, matched.parameters.energyTransmissionCoefficient, 1e-12)
  }

  @Test
  fun standingWavePlacesNodesAndAntinodesCorrectlyForFixedAndFreeEnds() {
    val fixed = WaveReflectionEngine(WaveReflectionParameters.fixedStandingWave())
    val (fixedNodes, fixedAntis) = fixed.standingWaveNodesAndAntinodes()
    assertTrue(fixedNodes.any { abs(it - fixed.parameters.boundaryXM) < 1e-9 })
    assertEquals(0.0, fixed.evaluate(fixed.parameters.boundaryXM, 0.37).resultantM, 1e-12)
    assertTrue(fixedAntis.any { abs(it - (fixed.parameters.boundaryXM - 1.0)) < 1e-9 })

    val free = WaveReflectionEngine(WaveReflectionParameters.freeStandingWave())
    val (freeNodes, freeAntis) = free.standingWaveNodesAndAntinodes()
    assertTrue(freeAntis.any { abs(it - free.parameters.boundaryXM) < 1e-9 })
    assertTrue(freeNodes.any { abs(it - (free.parameters.boundaryXM - 1.0)) < 1e-9 })
    assertEquals(0.0, free.boundarySlopeAt(0.37), 1e-4)
  }

  @Test
  fun reflectedPulseDirectionMovesAwayFromBoundary() {
    val engine = WaveReflectionEngine(WaveReflectionParameters.fixedEndPulse())
    val t1 = engine.boundaryArrivalTimeSeconds + 0.5
    val t2 = t1 + 0.5
    assertTrue(engine.incidentCenterAt(t2) > engine.incidentCenterAt(t1))
    assertTrue(engine.reflectedCenterAt(t2) < engine.reflectedCenterAt(t1))
  }

  @Test
  fun invalidAndZeroAmplitudeInputsAreHandledSafely() {
    val zeroAmp = WaveReflectionEngine(WaveReflectionParameters(incidentAmplitudeM = 0.0))
    assertEquals(0.0, zeroAmp.evaluate(5.0, 1.0).resultantM, 0.0)
    assertEquals(0.0, zeroAmp.parameters.reflectedSignedAmplitudeM, 0.0)
    assertEquals(1.0, zeroAmp.parameters.energyReflectionCoefficient, 1e-12)

    assertFalse(zeroAmp.step(0.0))
    assertFalse(zeroAmp.step(-0.1))

    var threw = false
    try {
      WaveReflectionParameters(density1KgPerM = 0.0)
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue(threw)

    var threwTension = false
    try {
      WaveReflectionParameters(tensionNewtons = -5.0)
    } catch (_: IllegalArgumentException) {
      threwTension = true
    }
    assertTrue(threwTension)
  }
}
