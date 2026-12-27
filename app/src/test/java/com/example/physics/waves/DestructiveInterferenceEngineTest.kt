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
import kotlin.math.cos

class DestructiveInterferenceEngineTest {
  private val tol = 1e-6

  @Test
  fun equalAmplitudeOppositePhaseGivesCompleteCancellationAndZeroIntensity() {
    val p = DestructiveInterferenceParameters.completeCancellation()
    assertEquals(DestructiveCancellationState.COMPLETE_CANCELLATION, p.cancellationState)
    assertEquals(0.0, p.actualResultantAmplitudeM, tol)
    assertEquals(0.0, p.actualIntensity, tol)
    assertEquals(1.0, p.amplitudeCancellationDepth, tol)
    assertEquals(1.0, p.intensityCancellationDepth, tol)

    // Matches W32 engine normalization
    val w32 = WaveInterferenceEngine(p.toInterferenceParameters())
    assertEquals(0.0, w32.intensityForPhase(PI), tol)
  }

  @Test
  fun unequalAmplitudesNeverCancelCompletelyEvenAtExactOpposition() {
    val p = DestructiveInterferenceParameters.unequalResidual() // 0.90 vs 0.40
    assertEquals(DestructiveCancellationState.RESIDUAL_OPPOSITE_PHASE, p.cancellationState)
    assertEquals(0.50, p.idealMinResidualAmplitudeM, tol)
    assertEquals(0.50, p.actualResultantAmplitudeM, tol)
    assertEquals(0.25, p.actualIntensity, tol)
    assertTrue(p.actualIntensity > 0.0)
    assertTrue(p.amplitudeCancellationDepth < 1.0 && p.amplitudeCancellationDepth > 0.5)
    assertTrue(p.intensityCancellationDepth < 1.0 && p.intensityCancellationDepth > 0.8)
  }

  @Test
  fun partialCancellationAndPhaseDeviationBehaveAndWrapCorrectly() {
    val partial = DestructiveInterferenceParameters.partialCancellation() // δφ = 35°
    assertEquals(DestructiveCancellationState.PARTIAL_DESTRUCTIVE, partial.cancellationState)
    val expected = kotlin.math.sqrt(2.0 * 0.65 * 0.65 * (1.0 + cos(PI + 35.0 * PI / 180.0)))
    assertEquals(expected, partial.actualResultantAmplitudeM, tol)
    assertTrue(partial.actualResultantAmplitudeM > 0.0)
    assertTrue(partial.actualIntensity < partial.incoherentBaselineIntensity)

    val wrapped = DestructiveInterferenceParameters(phaseDeviationDeg = 360.0)
    assertEquals(0.0, wrapped.wrappedDeviationDeg, tol)
    assertEquals(DestructiveCancellationState.COMPLETE_CANCELLATION, wrapped.cancellationState)

    val quad = DestructiveInterferenceParameters(phaseDeviationDeg = 90.0)
    assertEquals(DestructiveCancellationState.NON_DESTRUCTIVE, quad.cancellationState)
    assertEquals(quad.incoherentBaselineIntensity, quad.actualIntensity, tol)
  }

  @Test
  fun darkFringeLocationsAndHalfLambdaPathDifferenceHold() {
    val p = DestructiveInterferenceParameters.firstOrderDark() // m=1 -> Δr = 1.5λ = 1.20 m
    assertEquals(1.20, p.targetPathDifferenceM, tol)
    assertEquals(3.0 * PI, p.totalPhaseDifferenceRad, tol)

    val engine = DestructiveInterferenceEngine(p)
    val fringes = engine.darkFringes()
    assertTrue(fringes.isNotEmpty())
    val m1 = fringes.first { it.orderM == 1 }
    assertEquals(1.20, m1.pathDifferenceM, tol)
    assertEquals(asin(1.20 / 2.40), m1.angleRad, tol)
    assertEquals(m1.angleRad, engine.selectedDarkFringe()!!.angleRad, tol)

    // Verify spacing comparison
    val wide = DestructiveInterferenceParameters.wideDarkSpacing()
    val cmp = engine.compareSpacingWith(wide)
    assertNotNull(cmp.spacingRatio)
    assertTrue(cmp.spacingRatio!! < 0.6)
  }

  @Test
  fun incoherentAndZeroAmplitudeCasesBehaveCleanly() {
    val inc = DestructiveInterferenceParameters.incoherentNoNull()
    assertEquals(DestructiveCancellationState.INCOHERENT, inc.cancellationState)
    assertEquals(inc.incoherentBaselineIntensity, inc.actualIntensity, tol)
    assertTrue(DestructiveInterferenceEngine(inc).darkFringes().isEmpty())

    val zero = DestructiveInterferenceParameters(amplitude1M = 0.0, amplitude2M = 0.0)
    assertEquals(DestructiveCancellationState.ZERO_AMPLITUDE, zero.cancellationState)
    assertEquals(0.0, zero.amplitudeCancellationDepth, tol)

    val samples = DestructiveInterferenceEngine(DestructiveInterferenceParameters.unequalResidual()).sampleOppositionWaveforms()
    assertTrue(samples.all { abs((it.y1M + it.y2M) - it.resultantM) < 1e-12 })
  }

  @Test
  fun degenerateSeparationAndInvalidInputsRejectedSafely() {
    val zeroD = DestructiveInterferenceParameters(sourceSeparationM = 0.0)
    assertNull(zeroD.smallAngleFringeSpacingM)
    assertFalse(zeroD.isFarFieldSmallAngleValid)
    assertTrue(DestructiveInterferenceEngine(zeroD).darkFringes().isEmpty())

    val invalids = listOf(
      { DestructiveInterferenceParameters(wavelengthM = 0.0) },
      { DestructiveInterferenceParameters(sourceSeparationM = -0.5) },
      { DestructiveInterferenceParameters(screenDistanceM = 0.0) },
      { DestructiveInterferenceParameters(amplitude2M = -1.0) },
      { DestructiveInterferenceParameters(phaseDeviationDeg = Double.POSITIVE_INFINITY) },
      { DestructiveInterferenceParameters(targetOrderM = -99) },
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

    val engine = DestructiveInterferenceEngine()
    assertFalse(engine.step(0.0))
    assertFalse(engine.step(-0.1))
    assertTrue(engine.step(0.05))
  }
}
