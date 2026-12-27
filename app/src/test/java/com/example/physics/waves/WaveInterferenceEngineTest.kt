package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class WaveInterferenceEngineTest {
  private val tol = 1e-6

  @Test
  fun resultantAmplitudeAndSuperpositionMatchAlgebraicSum() {
    val p = WaveInterferenceParameters(
      wavelengthM = 1.0,
      sourceSeparationM = 2.0,
      amplitude1M = 0.80,
      amplitude2M = 0.50,
      relativePhaseDeg = 60.0,
      observationXM = 5.0,
      observationYM = 1.2,
    )
    val engine = WaveInterferenceEngine(p)
    val pt = engine.evaluatePoint()

    // Exact resultant amplitude formula: √(A₁² + A₂² + 2 A₁ A₂ cos(Δφ))
    val expectedAmp = kotlin.math.sqrt(
      0.64 + 0.25 + 2.0 * 0.80 * 0.50 * cos(pt.totalPhaseDifferenceRad),
    )
    assertEquals(expectedAmp, pt.resultantAmplitudeM, tol)
    assertEquals(expectedAmp * expectedAmp, engine.intensityForPhase(pt.totalPhaseDifferenceRad), tol)

    // Instantaneous superposition y = y₁ + y₂
    val inst = engine.evaluateInstantaneous(tSeconds = 0.43)
    assertEquals(inst.y1M + inst.y2M, inst.resultantM, 1e-12)
  }

  @Test
  fun constructiveAndDestructiveConditionsMatchEqualAndUnequalAmplitudes() {
    // Equal amplitudes: constructive = 2A (4I₀), destructive = 0 (0 I₀), visibility = 1
    val eqCons = WaveInterferenceEngine(WaveInterferenceParameters.constructiveEqual())
    val cPt = eqCons.evaluatePoint(6.0, 0.0)
    assertEquals(0.0, cPt.pathDifferenceM, tol)
    assertEquals(1.40, cPt.resultantAmplitudeM, tol)
    assertEquals(InterferenceClassification.CONSTRUCTIVE, cPt.classification)
    assertEquals(1.0, eqCons.parameters.fringeVisibility, tol)
    assertEquals(eqCons.equalAmplitudeIntensity(0.49, 0.0), eqCons.intensityForPhase(0.0), tol)

    val eqDest = WaveInterferenceEngine(WaveInterferenceParameters.destructiveEqual())
    val dPt = eqDest.evaluatePoint(6.0, 0.0)
    assertEquals(0.0, dPt.resultantAmplitudeM, tol)
    assertEquals(0.0, eqDest.intensityForPhase(PI), tol)
    assertEquals(InterferenceClassification.DESTRUCTIVE, dPt.classification)

    // Unequal amplitudes: destructive minimum is |A₁ - A₂| > 0, intensity > 0, visibility < 1
    val unequal = WaveInterferenceEngine(WaveInterferenceParameters.unequalAmplitudes())
    val uPt = unequal.evaluatePoint(6.0, 0.0)
    assertEquals(InterferenceClassification.DESTRUCTIVE, uPt.classification)
    assertEquals(0.55, uPt.resultantAmplitudeM, tol)
    assertEquals(0.55 * 0.55, unequal.intensityForPhase(PI), tol)
    assertTrue(unequal.parameters.minIntensity > 0.0)
    assertTrue(unequal.parameters.fringeVisibility < 1.0 && unequal.parameters.fringeVisibility > 0.0)
  }

  @Test
  fun incoherentSuperpositionAddsIntensitiesWithoutFringes() {
    val inc = WaveInterferenceEngine(WaveInterferenceParameters.incoherentSources())
    assertEquals(0.0, inc.parameters.fringeVisibility, tol)
    assertEquals(0.98, inc.parameters.incoherentIntensity, tol)
    assertTrue(inc.constructiveAnglesRad().isEmpty())
    assertTrue(inc.destructiveAnglesRad().isEmpty())

    val profile = inc.sampleFarFieldProfile()
    assertTrue(profile.all { abs(it.intensity - 0.98) < tol })
  }

  @Test
  fun fringeSpacingAndFarFieldMaximaMinimaObeyPathDifferenceLaw() {
    val p = WaveInterferenceParameters.constructiveEqual() // λ = 0.80, d = 2.40, L = 16.0
    val engine = WaveInterferenceEngine(p)
    assertEquals(0.80 * 16.0 / 2.40, p.smallAngleFringeSpacingM!!, tol)
    assertTrue(p.isFarFieldSmallAngleValid)

    val maxAngles = engine.constructiveAnglesRad()
    assertTrue(maxAngles.isNotEmpty())
    for (theta in maxAngles) {
      val pathCycles = (p.sourceSeparationM * sin(theta)) / p.wavelengthM
      val nearestInt = kotlin.math.round(pathCycles)
      assertEquals(nearestInt, pathCycles, 1e-6)
      assertEquals(p.maxIntensity, engine.intensityForPhase(2.0 * PI * pathCycles), 1e-5)
    }

    val minAngles = engine.destructiveAnglesRad()
    assertTrue(minAngles.isNotEmpty())
    for (theta in minAngles) {
      val pathCycles = (p.sourceSeparationM * sin(theta)) / p.wavelengthM
      val nearestHalf = kotlin.math.floor(pathCycles) + 0.5
      assertEquals(nearestHalf, pathCycles, 1e-6)
      assertEquals(0.0, engine.intensityForPhase(2.0 * PI * pathCycles), 1e-5)
    }

    // Comparison: wider spacing when λ increases and d decreases
    val wide = WaveInterferenceParameters.wideFringeSpacing()
    val cmp = WaveInterferenceEngine(wide).compareFringeSpacingWith(p)
    assertNotNull(cmp.spacingRatio)
    assertTrue(cmp.spacingRatio!! > 1.5)
  }

  @Test
  fun changingPhaseShiftsFringesContinuouslyAndWrapsSafely() {
    val engine = WaveInterferenceEngine(WaveInterferenceParameters.changingPhase())
    val phi0 = engine.effectiveRelativePhaseRad(0.0)
    assertEquals(0.0, phi0, tol)
    assertTrue(engine.step(2.5)) // 72°/s * 2.5s = 180°
    val phi1 = engine.effectiveRelativePhaseDeg()
    assertEquals(180.0, abs(phi1), 1e-4)
    val pt = engine.evaluatePoint(6.0, 0.0)
    assertEquals(0.0, pt.resultantAmplitudeM, 1e-4)
    assertEquals(InterferenceClassification.DESTRUCTIVE, pt.classification)
  }

  @Test
  fun degenerateZeroSeparationZeroAmplitudeAndInvalidInputsHandledSafely() {
    val zeroD = WaveInterferenceParameters(sourceSeparationM = 0.0)
    assertNull(zeroD.smallAngleFringeSpacingM)
    assertNull(zeroD.lambdaOverSeparation)
    assertFalse(zeroD.isFarFieldSmallAngleValid)

    val zeroA = WaveInterferenceParameters(amplitude1M = 0.0, amplitude2M = 0.0)
    assertEquals(0.0, zeroA.fringeVisibility, tol)
    assertEquals(InterferenceClassification.ZERO, WaveInterferenceEngine(zeroA).evaluatePoint().classification)

    val invalids = listOf(
      { WaveInterferenceParameters(wavelengthM = 0.0) },
      { WaveInterferenceParameters(sourceSeparationM = -0.5) },
      { WaveInterferenceParameters(screenDistanceM = 0.0) },
      { WaveInterferenceParameters(amplitude1M = -1.0) },
      { WaveInterferenceParameters(frequencyHz = Double.NaN) },
      { WaveInterferenceParameters(observationXM = -0.1) },
    )
    for (case in invalids) {
      var threw = false
      try {
        case()
      } catch (_: IllegalArgumentException) {
        threw = true
      }
      assertTrue("Expected IllegalArgumentException", threw)
    }

    val engine = WaveInterferenceEngine()
    assertFalse(engine.step(0.0))
    assertFalse(engine.step(-0.2))
    assertFalse(engine.step(Double.NaN))
  }
}
