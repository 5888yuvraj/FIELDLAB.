package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

class ConstructiveInterferenceEngineTest {
  private val tol = 1e-6

  @Test
  fun equalAmplitudePerfectAlignmentGivesDoubleAmplitudeAndFourTimesI0() {
    val p = ConstructiveInterferenceParameters.perfectEqual() // A = 0.65, I₀ = 0.4225
    assertEquals(ConstructiveAlignmentState.PERFECT_CONSTRUCTIVE, p.alignmentState)
    assertEquals(1.30, p.idealMaxAmplitudeM, tol)
    assertEquals(1.30, p.actualResultantAmplitudeM, tol)
    assertEquals(1.0, p.amplitudeAlignmentFraction, tol)
    assertEquals(4.0, p.equalAmplitudeFactorOverI0!!, tol)
    assertEquals(4.0 * p.intensity1, p.actualIntensity, tol)
    assertEquals(2.0, p.enhancementOverIncoherent, tol)

    // Exact consistency with W32 WaveInterferenceEngine
    val w32 = WaveInterferenceEngine(p.toInterferenceParameters())
    assertEquals(w32.intensityForPhase(0.0), p.actualIntensity, tol)
  }

  @Test
  fun unequalAmplitudeExactAlignmentSumsAmplitudesNotFourI0() {
    val p = ConstructiveInterferenceParameters.unequalAligned() // 0.90 + 0.40 = 1.30
    assertEquals(ConstructiveAlignmentState.PERFECT_CONSTRUCTIVE, p.alignmentState)
    assertEquals(1.30, p.actualResultantAmplitudeM, tol)
    assertEquals(1.69, p.actualIntensity, tol)
    assertNull(p.equalAmplitudeFactorOverI0)
    assertTrue(p.enhancementOverIncoherent > 1.0 && p.enhancementOverIncoherent < 2.0)
  }

  @Test
  fun phaseDeviationSeparatesPerfectFromPartialConstructiveAndWrapsSafely() {
    val partial = ConstructiveInterferenceParameters.partialAlignment() // δφ = 45°
    assertEquals(ConstructiveAlignmentState.PARTIAL_CONSTRUCTIVE, partial.alignmentState)
    val expectedAmp = kotlin.math.sqrt(2.0 * 0.65 * 0.65 * (1.0 + cos(PI / 4.0)))
    assertEquals(expectedAmp, partial.actualResultantAmplitudeM, tol)
    assertTrue(partial.actualResultantAmplitudeM < partial.idealMaxAmplitudeM)
    assertTrue(partial.actualIntensity < partial.idealMaxIntensity)
    assertTrue(partial.actualIntensity > partial.incoherentBaselineIntensity)

    // 360° wrap equals exact alignment
    val wrapped = ConstructiveInterferenceParameters(phaseErrorDeg = 360.0)
    assertEquals(0.0, wrapped.wrappedPhaseErrorDeg, tol)
    assertEquals(ConstructiveAlignmentState.PERFECT_CONSTRUCTIVE, wrapped.alignmentState)

    // >= 90° is no longer constructive
    val quad = ConstructiveInterferenceParameters(phaseErrorDeg = 90.0)
    assertEquals(ConstructiveAlignmentState.NON_CONSTRUCTIVE, quad.alignmentState)
    assertEquals(quad.incoherentBaselineIntensity, quad.actualIntensity, tol)
  }

  @Test
  fun pathDifferenceOrdersAndBrightFringeLocationsMatchExactLaw() {
    val p = ConstructiveInterferenceParameters.firstOrderBright() // λ=0.80, d=2.40, L=16.0, m=1
    assertEquals(0.80, p.targetPathDifferenceM, tol)
    assertEquals(2.0 * PI, p.totalPhaseDifferenceRad, tol)

    val engine = ConstructiveInterferenceEngine(p)
    val fringes = engine.brightFringes()
    assertTrue(fringes.isNotEmpty())
    val m1 = fringes.first { it.orderM == 1 }
    assertEquals(0.80, m1.pathDifferenceM, tol)
    assertEquals(asin(0.80 / 2.40), m1.angleRad, tol)
    assertEquals(m1.angleRad, engine.selectedBrightFringe()!!.angleRad, tol)

    // Spacing comparison against wider config
    val wide = ConstructiveInterferenceParameters.wideBrightSpacing()
    val cmp = engine.compareSpacingWith(wide)
    assertNotNull(cmp.spacingRatio)
    assertTrue(cmp.spacingRatio!! < 0.6)
  }

  @Test
  fun incoherentAndZeroAmplitudeBehaveCleanly() {
    val inc = ConstructiveInterferenceParameters.incoherentBaseline()
    assertEquals(ConstructiveAlignmentState.INCOHERENT, inc.alignmentState)
    assertEquals(1.0, inc.enhancementOverIncoherent, tol)
    assertEquals(inc.incoherentBaselineIntensity, inc.actualIntensity, tol)
    assertTrue(ConstructiveInterferenceEngine(inc).brightFringes().isEmpty())

    val zero = ConstructiveInterferenceParameters(amplitude1M = 0.0, amplitude2M = 0.0)
    assertEquals(ConstructiveAlignmentState.ZERO_AMPLITUDE, zero.alignmentState)
    assertEquals(0.0, zero.actualIntensity, tol)
    assertEquals(0.0, zero.amplitudeAlignmentFraction, tol)

    // Check waveform algebraic sum
    val samples = ConstructiveInterferenceEngine(ConstructiveInterferenceParameters.perfectEqual()).sampleAlignmentWaveforms()
    assertTrue(samples.all { kotlin.math.abs((it.y1M + it.y2M) - it.resultantM) < 1e-12 })
  }

  @Test
  fun degenerateSeparationAndInvalidInputsHandledSafely() {
    val zeroD = ConstructiveInterferenceParameters(sourceSeparationM = 0.0)
    assertNull(zeroD.smallAngleFringeSpacingM)
    assertFalse(zeroD.isFarFieldSmallAngleValid)
    assertTrue(ConstructiveInterferenceEngine(zeroD).brightFringes().isEmpty())

    val invalids = listOf(
      { ConstructiveInterferenceParameters(wavelengthM = 0.0) },
      { ConstructiveInterferenceParameters(sourceSeparationM = -1.0) },
      { ConstructiveInterferenceParameters(screenDistanceM = 0.0) },
      { ConstructiveInterferenceParameters(amplitude1M = -0.5) },
      { ConstructiveInterferenceParameters(phaseErrorDeg = Double.NaN) },
      { ConstructiveInterferenceParameters(targetOrderM = 99) },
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

    val engine = ConstructiveInterferenceEngine()
    assertFalse(engine.step(0.0))
    assertFalse(engine.step(-0.1))
    assertTrue(engine.step(0.05))
  }
}
