package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot

class WavePolarizationEngineTest {

  @Test
  fun classifiesLinearCircularEllipticalAndUnpolarizedStates() {
    assertEquals(PolarizationState.LINEAR_HORIZONTAL, WavePolarizationParameters.horizontal().polarizationState)
    assertEquals(PolarizationState.LINEAR_VERTICAL, WavePolarizationParameters.vertical().polarizationState)
    assertEquals(PolarizationState.LINEAR_OBLIQUE, WavePolarizationParameters.diagonal().polarizationState)
    assertEquals(PolarizationState.CIRCULAR_CW, WavePolarizationParameters.circular().polarizationState)
    assertEquals(
      PolarizationState.CIRCULAR_CCW,
      WavePolarizationParameters(amplitudeX = 0.9, amplitudeY = 0.9, phaseDiffRad = -PI * 0.5).polarizationState,
    )
    assertEquals(PolarizationState.ELLIPTICAL_CW, WavePolarizationParameters.elliptical().polarizationState)
    assertEquals(
      PolarizationState.ELLIPTICAL_CCW,
      WavePolarizationParameters(amplitudeX = 1.0, amplitudeY = 0.5, phaseDiffRad = -PI / 3.0).polarizationState,
    )
    assertEquals(PolarizationState.UNPOLARIZED, WavePolarizationParameters.unpolarized().polarizationState)
  }

  @Test
  fun orthogonalComponentReconstructionAndOrientationAngleMatchTheory() {
    val p = WavePolarizationParameters(
      amplitudeX = 1.0,
      amplitudeY = 0.5,
      phaseDiffRad = 0.0,
      frequencyHz = 1.0,
    )
    val engine = WavePolarizationEngine(p)
    val s0 = engine.fieldAt(tSeconds = 0.0)
    assertEquals(1.0, s0.ex, 1e-12)
    assertEquals(0.5, s0.ey, 1e-12)
    assertEquals(atan(0.5) * 180.0 / PI, p.orientationAngleDeg!!, 1e-9)

    // Circular trajectory maintains constant radius A at every sample
    val circ = WavePolarizationEngine(WavePolarizationParameters.circular())
    val trace = circ.sampleTrajectory(64)
    for (pt in trace) {
      assertEquals(0.90, hypot(pt.ex, pt.ey), 1e-12)
    }
    assertNull(WavePolarizationParameters.circular().orientationAngleDeg)
  }

  @Test
  fun phaseWrappingAndDegenerateZeroAmplitudeCasesHandledSafely() {
    // δ = 5π/2 wraps to +π/2 (CIRCULAR_CW); δ = 3π wraps to π (LINEAR_OBLIQUE)
    val wrappedCirc = WavePolarizationParameters(amplitudeX = 1.0, amplitudeY = 1.0, phaseDiffRad = 2.5 * PI)
    assertEquals(PI * 0.5, wrappedCirc.wrappedPhaseDiffRad, 1e-12)
    assertEquals(PolarizationState.CIRCULAR_CW, wrappedCirc.polarizationState)

    val wrappedAntiDiag = WavePolarizationParameters(amplitudeX = 1.0, amplitudeY = 1.0, phaseDiffRad = 3.0 * PI)
    assertEquals(PI, wrappedAntiDiag.wrappedPhaseDiffRad, 1e-12)
    assertEquals(PolarizationState.LINEAR_OBLIQUE, wrappedAntiDiag.polarizationState)
    assertEquals(-45.0, wrappedAntiDiag.orientationAngleDeg!!, 1e-9)

    // Zero field
    val zero = WavePolarizationParameters(amplitudeX = 0.0, amplitudeY = 0.0, phaseDiffRad = PI / 4.0)
    assertEquals(PolarizationState.ZERO_FIELD, zero.polarizationState)
    assertNull(zero.orientationAngleDeg)
    val zeroRes = WavePolarizationEngine(zero).analyzePolarizers()
    assertEquals(0.0, zeroRes.afterPolarizerIntensity, 1e-12)
    assertEquals(0.0, zeroRes.afterAnalyzerIntensity, 1e-12)
  }

  @Test
  fun malusLawHoldsAtParallelPerpendicularAndIntermediateAngles() {
    val engine = WavePolarizationEngine(WavePolarizationParameters.horizontal())
    // Polarizer aligned with horizontal beam (I₁ = 1.0)
    assertEquals(1.0, engine.analyzePolarizers(0.0, 0.0).afterAnalyzerIntensity, 1e-12)
    assertEquals(0.75, engine.analyzePolarizers(0.0, 30.0).afterAnalyzerIntensity, 1e-12)
    assertEquals(0.5, engine.analyzePolarizers(0.0, 45.0).afterAnalyzerIntensity, 1e-12)
    assertEquals(0.25, engine.analyzePolarizers(0.0, 60.0).afterAnalyzerIntensity, 1e-12)
    assertEquals(0.0, engine.analyzePolarizers(0.0, 90.0).afterAnalyzerIntensity, 1e-12)
    assertEquals(1.0, engine.analyzePolarizers(0.0, 180.0).afterAnalyzerIntensity, 1e-12)

    // Circular light transmits 50% through any single linear polarizer orientation
    val circEngine = WavePolarizationEngine(WavePolarizationParameters.circular())
    for (axis in listOf(0.0, 27.0, 45.0, 90.0, 132.0)) {
      assertEquals(0.5, circEngine.analyzePolarizers(axis, axis).polarizerTransmissionFraction, 1e-12)
    }
    assertEquals(cos(PI / 6.0) * cos(PI / 6.0), WavePolarizationEngine.malusFraction(PI / 6.0), 1e-12)
  }

  @Test
  fun unpolarizedLightTransmitsHalfAverageIntensityThroughFirstPolarizer() {
    val engine = WavePolarizationEngine(WavePolarizationParameters.unpolarized().copy(incidentIntensity = 2.0))
    val par = engine.analyzePolarizers(polarizerAxisDeg = 35.0, analyzerAxisDeg = 35.0)
    assertEquals(1.0, par.afterPolarizerIntensity, 1e-12)
    assertEquals(1.0, par.afterAnalyzerIntensity, 1e-12)
    assertEquals(0.5, par.polarizerTransmissionFraction, 1e-12)

    val crossed = engine.analyzePolarizers(polarizerAxisDeg = 0.0, analyzerAxisDeg = 90.0)
    assertEquals(1.0, crossed.afterPolarizerIntensity, 1e-12)
    assertEquals(0.0, crossed.afterAnalyzerIntensity, 1e-12)

    val mid = engine.analyzePolarizers(polarizerAxisDeg = 0.0, analyzerAxisDeg = 60.0)
    assertEquals(0.25, mid.afterAnalyzerIntensity, 1e-12)
    assertEquals(3.5, WavePolarizationEngine.unpolarizedTransmission(7.0), 1e-12)
  }

  @Test
  fun brewsterAngleFresnelNullAndInvalidInputsWorkProperly() {
    val p = WavePolarizationParameters.brewsterAngle() // n₁ = 1.0, n₂ = 1.5
    val engine = WavePolarizationEngine(p)
    val expectedDeg = atan(1.5) * 180.0 / PI
    assertEquals(expectedDeg, p.brewsterAngleDeg, 1e-9)

    val res = engine.analyzeBrewsterReflection()
    assertTrue(res.isAtBrewsterAngle)
    assertEquals(0.0, res.reflectanceP, 1e-9)
    assertTrue(res.reflectanceS > 0.1)
    assertEquals(1.0, res.reflectedDegreeOfPolarization, 1e-9)
    // Reflected and transmitted rays are strictly perpendicular: θ_B + θ_t = 90°
    assertEquals(PI * 0.5, res.incidentAngleRad + res.refractedAngleRad!!, 1e-9)

    // Total internal reflection case (glass → air, θ_i = 60° > θ_c ≈ 41.8°)
    val tirEngine = WavePolarizationEngine(
      WavePolarizationParameters(refractiveIndex1 = 1.5, refractiveIndex2 = 1.0, incidentAngleDeg = 60.0),
    )
    val tir = tirEngine.analyzeBrewsterReflection()
    assertTrue(tir.isTotalInternalReflection)
    assertNull(tir.refractedAngleRad)
    assertEquals(1.0, tir.reflectanceS, 1e-12)
    assertEquals(1.0, tir.reflectanceP, 1e-12)

    // Invalid refractive indices, amplitudes, and angle bounds are rejected
    var threwN = false
    try {
      WavePolarizationParameters(refractiveIndex2 = 0.0)
    } catch (_: IllegalArgumentException) {
      threwN = true
    }
    assertTrue(threwN)

    var threwAmp = false
    try {
      WavePolarizationParameters(amplitudeX = -0.2)
    } catch (_: IllegalArgumentException) {
      threwAmp = true
    }
    assertTrue(threwAmp)

    var threwAngle = false
    try {
      WavePolarizationParameters(incidentAngleDeg = 90.0)
    } catch (_: IllegalArgumentException) {
      threwAngle = true
    }
    assertTrue(threwAngle)
  }
}
