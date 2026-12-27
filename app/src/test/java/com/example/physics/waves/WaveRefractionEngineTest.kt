package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.sin

class WaveRefractionEngineTest {
  private val tol = 1e-6

  @Test
  fun snellsLawAndPhaseContinuityHoldAcrossBoundary() {
    val p = WaveRefractionParameters.towardNormal()
    val engine = WaveRefractionEngine(p)

    val expectedTheta2Rad = asin((p.speed2MPerS / p.speed1MPerS) * sin(p.incidentAngleRad))
    assertEquals(expectedTheta2Rad, p.refractedAngleRad!!, tol)
    assertEquals(p.snellInvariantMedium1, p.snellInvariantMedium2!!, tol)

    // Verify phase continuity φ₁(x, 0, t) == φ₂(x, 0, t) at multiple positions and times
    for (x in listOf(-4.2, -1.0, 0.0, 2.35, 6.0)) {
      for (t in listOf(0.0, 0.37, 1.85)) {
        val residual = engine.boundaryPhaseContinuityResidual(x, t)
        assertNotNull(residual)
        assertEquals(0.0, residual!!, 1e-12)
      }
    }

    // Verify common wavefront spacing along the boundary: λ₁/sin(θ₁) == λ₂/sin(θ₂)
    val s1 = p.wavelength1M / sin(p.incidentAngleRad)
    val s2 = p.wavelength2M / sin(p.refractedAngleRad!!)
    assertEquals(s1, s2, tol)
    assertEquals(s1, p.boundaryCrestSpacingM!!, tol)
  }

  @Test
  fun frequencyIsConservedAndWavelengthRatioMatchesSpeedRatio() {
    val p = WaveRefractionParameters(
      speed1MPerS = 4.0,
      speed2MPerS = 1.6,
      frequencyHz = 2.0,
      incidentAngleDeg = 35.0,
    )
    assertEquals(2.0, p.wavelength1M, tol)
    assertEquals(0.8, p.wavelength2M, tol)
    assertEquals(p.speed2MPerS / p.speed1MPerS, p.wavelengthRatio, tol)
    assertEquals(p.speed1MPerS / p.wavelength1M, p.speed2MPerS / p.wavelength2M, tol)
    assertEquals(2.0 * PI * 2.0, p.angularFrequencyRadPerS, tol)
  }

  @Test
  fun bendingDirectionDistinguishesTowardAwayAndMatched() {
    val toward = WaveRefractionParameters.towardNormal()
    assertEquals(RefractionBendingDirection.TOWARD_NORMAL, toward.bendingDirection)
    assertTrue(toward.refractedAngleDeg!! < toward.incidentAngleDeg)
    assertTrue(toward.deflectionDeg!! < 0.0)

    val away = WaveRefractionParameters.awayFromNormal()
    assertEquals(RefractionBendingDirection.AWAY_FROM_NORMAL, away.bendingDirection)
    assertTrue(away.refractedAngleDeg!! > away.incidentAngleDeg)
    assertTrue(away.deflectionDeg!! > 0.0)

    val matched = WaveRefractionParameters.matchedMedia()
    assertEquals(RefractionBendingDirection.NONE_MATCHED_SPEED, matched.bendingDirection)
    assertEquals(matched.incidentAngleDeg, matched.refractedAngleDeg!!, tol)
    assertEquals(matched.wavelength1M, matched.wavelength2M, tol)
  }

  @Test
  fun normalIncidenceDoesNotBendButStillChangesWavelength() {
    val normal = WaveRefractionParameters.normalIncidence()
    assertEquals(RefractionRegime.REFRACTED, normal.regime)
    assertEquals(RefractionBendingDirection.NONE_NORMAL_INCIDENCE, normal.bendingDirection)
    assertEquals(0.0, normal.refractedAngleDeg!!, tol)
    assertNull(normal.boundaryCrestSpacingM)
    assertEquals(3.0, normal.wavelength1M, tol)
    assertEquals(1.5, normal.wavelength2M, tol)
  }

  @Test
  fun criticalAngleAndTotalInternalReflectionBehaveCorrectly() {
    val fastToSlow = WaveRefractionParameters.towardNormal()
    assertFalse(fastToSlow.hasCriticalAngle)
    assertNull(fastToSlow.criticalAngleDeg)

    val critical = WaveRefractionParameters.criticalAngle()
    assertTrue(critical.hasCriticalAngle)
    assertEquals(30.0, critical.criticalAngleDeg!!, 1e-6)
    assertEquals(RefractionRegime.CRITICAL, critical.regime)
    assertEquals(RefractionBendingDirection.CRITICAL_GRAZING, critical.bendingDirection)
    assertEquals(90.0, critical.refractedAngleDeg!!, 1e-4)

    val tir = WaveRefractionParameters.totalInternalReflection()
    assertEquals(RefractionRegime.TOTAL_INTERNAL_REFLECTION, tir.regime)
    assertEquals(RefractionBendingDirection.TOTAL_INTERNAL_REFLECTION, tir.bendingDirection)
    assertNull(tir.refractedAngleRad)
    assertNull(tir.refractedAngleDeg)
    assertNull(tir.deflectionDeg)
    assertNotNull(tir.evanescentDecayConstantPerM)
    assertTrue(tir.evanescentDecayConstantPerM!! > 0.0)

    val engine = WaveRefractionEngine(tir)
    assertNull(engine.refractedPhaseAt(1.0, 0.5))
    assertNull(engine.boundaryPhaseContinuityResidual(1.0))
    assertEquals(0.0, engine.refractedWaveValueAt(1.0, 0.5), tol)
  }

  @Test
  fun grazingIncidenceAndInvalidInputsAreHandledSafely() {
    // Grazing incidence into slower medium remains finite and valid
    val grazing = WaveRefractionParameters(
      speed1MPerS = 3.0,
      speed2MPerS = 1.5,
      frequencyHz = 1.0,
      incidentAngleDeg = 89.9,
    )
    assertTrue(grazing.refractedAngleDeg!!.isFinite())
    assertTrue(grazing.refractedAngleDeg!! < 30.1)

    // Invalid parameters throw IllegalArgumentException
    val invalids = listOf(
      { WaveRefractionParameters(speed1MPerS = 0.0) },
      { WaveRefractionParameters(speed2MPerS = -1.0) },
      { WaveRefractionParameters(frequencyHz = Double.NaN) },
      { WaveRefractionParameters(incidentAngleDeg = -0.1) },
      { WaveRefractionParameters(incidentAngleDeg = 90.0) },
      { WaveRefractionParameters(speed1MPerS = Double.POSITIVE_INFINITY) },
    )
    for (case in invalids) {
      var threw = false
      try {
        case()
      } catch (_: IllegalArgumentException) {
        threw = true
      }
      assertTrue("Expected IllegalArgumentException for invalid input", threw)
    }

    val engine = WaveRefractionEngine()
    assertFalse(engine.step(0.0))
    assertFalse(engine.step(-0.1))
    assertFalse(engine.step(Double.NaN))
    assertTrue(engine.step(0.05))
    assertTrue(abs(engine.timeSeconds - 0.05) < 1e-12)
  }
}
