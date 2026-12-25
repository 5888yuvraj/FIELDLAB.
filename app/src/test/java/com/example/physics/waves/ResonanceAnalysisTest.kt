package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

class ResonanceAnalysisTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    var threw = false
    try {
      block()
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue("Expected IllegalArgumentException", threw)
  }

  private fun makeDamped(
    m: Double = 2.0,
    k: Double = 32.0,
    b: Double = 4.0,
  ): DampedOscillatorParameters = DampedOscillatorParameters(
    shmParameters = ShmParameters(mass = m, springConstant = k, initialDisplacement = 0.0, initialVelocity = 0.0),
    dampingCoefficient = b,
  )

  @Test
  fun test01_frequencyResponseAmplitudeMatchesHandCalculatedValues() {
    // m = 2, k = 32 (ω₀ = 4), b = 4, F₀ = 10
    val analyzer = ResonanceAnalyzer(makeDamped(m = 2.0, k = 32.0, b = 4.0), forceAmplitude = 10.0)

    // ω = 0 => static amplitude F₀ / k = 10 / 32 = 0.3125 m
    val atZero = analyzer.evaluateAt(0.0) as SteadyStateResponse.Bounded
    assertEquals(0.3125, atZero.amplitude, 1e-15)

    // ω = 2 => k - mω² = 24, bω = 8 => A = 10 / sqrt(576 + 64) = 10 / sqrt(640)
    val at2 = analyzer.evaluateAt(2.0) as SteadyStateResponse.Bounded
    assertEquals(10.0 / hypot(24.0, 8.0), at2.amplitude, 1e-15)

    // ω = 4 (natural frequency) => k - mω² = 0, bω = 16 => A = 10 / 16 = 0.625 m
    val at4 = analyzer.evaluateAt(4.0) as SteadyStateResponse.Bounded
    assertEquals(0.625, at4.amplitude, 1e-15)

    // ω = 6 => k - mω² = -40, bω = 24 => A = 10 / hypot(40, 24)
    val at6 = analyzer.evaluateAt(6.0) as SteadyStateResponse.Bounded
    assertEquals(10.0 / hypot(40.0, 24.0), at6.amplitude, 1e-15)
  }

  @Test
  fun test02_phaseLagAcrossAllFrequencyRegions() {
    val analyzer = ResonanceAnalyzer(makeDamped(m = 2.0, k = 32.0, b = 4.0), forceAmplitude = 10.0)

    val dc = analyzer.evaluateAt(0.0) as SteadyStateResponse.Bounded
    val below = analyzer.evaluateAt(2.0) as SteadyStateResponse.Bounded
    val atW0 = analyzer.evaluateAt(4.0) as SteadyStateResponse.Bounded
    val above = analyzer.evaluateAt(6.0) as SteadyStateResponse.Bounded
    val veryHigh = analyzer.evaluateAt(1000.0) as SteadyStateResponse.Bounded

    assertEquals(0.0, dc.phaseLagRadians, 1e-15)
    assertTrue(below.phaseLagRadians in 0.0..(PI / 2.0))
    assertEquals(atan2(8.0, 24.0), below.phaseLagRadians, 1e-15)
    assertEquals(PI / 2.0, atW0.phaseLagRadians, 1e-15)
    assertTrue(above.phaseLagRadians in (PI / 2.0)..PI)
    assertEquals(atan2(24.0, -40.0), above.phaseLagRadians, 1e-15)
    assertEquals(PI, veryHigh.phaseLagRadians, 1e-2)

    // Undamped phase step: 0 below ω₀, π above ω₀.
    val undamped = ResonanceAnalyzer(makeDamped(m = 1.0, k = 16.0, b = 0.0), forceAmplitude = 5.0)
    assertEquals(0.0, (undamped.evaluateAt(3.0) as SteadyStateResponse.Bounded).phaseLagRadians, 0.0)
    assertEquals(PI, (undamped.evaluateAt(5.0) as SteadyStateResponse.Bounded).phaseLagRadians, 0.0)
  }

  @Test
  fun test03_naturalFrequencyCalculation() {
    val analyzer = ResonanceAnalyzer(makeDamped(m = 2.0, k = 50.0, b = 1.0), forceAmplitude = 4.0)
    assertEquals(5.0, analyzer.omega0, 1e-15)
    val summary = analyzer.analyzeResonance()
    assertEquals(5.0, summary.naturalFrequency, 1e-15)
    assertEquals(0.25, summary.decayRate, 1e-15)
    assertEquals(0.05, summary.dampingRatio, 1e-15)
  }

  @Test
  fun test04_resonancePeakFrequencyForLightlyDampedSystem() {
    // m = 1, k = 25 (ω₀ = 5), b = 2 (γ = 1, ζ = 0.2 < 1/√2), F₀ = 10.
    // ω_r = sqrt(25 - 2) = sqrt(23) rad/s.
    val analyzer = ResonanceAnalyzer(makeDamped(m = 1.0, k = 25.0, b = 2.0), forceAmplitude = 10.0)
    val summary = analyzer.analyzeResonance()
    assertTrue(summary.result is ResonancePeakResult.NonzeroPeak)
    val peak = summary.result as ResonancePeakResult.NonzeroPeak

    val expectedOmegaR = sqrt(23.0)
    assertEquals(expectedOmegaR, peak.resonanceFrequency, 1e-14)
    val evalAtPeak = analyzer.evaluateAt(expectedOmegaR) as SteadyStateResponse.Bounded
    assertEquals(evalAtPeak.amplitude, peak.peakAmplitude, 1e-14)
    assertEquals(evalAtPeak.phaseLagRadians, peak.phaseLagRadians, 1e-14)

    // Verify peak amplitude strictly exceeds nearby points on both sides.
    val left = (analyzer.evaluateAt(expectedOmegaR - 0.1) as SteadyStateResponse.Bounded).amplitude
    val right = (analyzer.evaluateAt(expectedOmegaR + 0.1) as SteadyStateResponse.Bounded).amplitude
    assertTrue(peak.peakAmplitude > left && peak.peakAmplitude > right)
    // Peak also exceeds amplitude at ω₀.
    val atW0 = (analyzer.evaluateAt(5.0) as SteadyStateResponse.Bounded).amplitude
    assertTrue(peak.peakAmplitude > atW0)
  }

  @Test
  fun test05_zeroFrequencyMaximumForHeavilyDampedSystem() {
    // m = 1, k = 16 (ω₀ = 4), b = 8 (critically damped, ζ = 1.0 > 1/√2), F₀ = 16 => static = 1.0 m.
    val analyzer = ResonanceAnalyzer(makeDamped(m = 1.0, k = 16.0, b = 8.0), forceAmplitude = 16.0)
    val summary = analyzer.analyzeResonance()
    assertTrue(summary.result is ResonancePeakResult.MaxAtZeroFrequency)
    val maxDc = summary.result as ResonancePeakResult.MaxAtZeroFrequency
    assertEquals(1.0, maxDc.staticAmplitude, 1e-15)
    assertEquals(0.0, maxDc.phaseLagRadians, 0.0)

    // Verify monotonically decreasing amplitude across ω > 0.
    val amps = doubleArrayOf(0.0, 0.5, 1.0, 2.0, 4.0, 8.0, 20.0).map {
      (analyzer.evaluateAt(it) as SteadyStateResponse.Bounded).amplitude
    }
    for (i in 0 until amps.lastIndex) {
      assertTrue("Expected decreasing amplitude for ζ = 1.0: ${amps[i]} vs ${amps[i + 1]}", amps[i] > amps[i + 1])
    }
  }

  @Test
  fun test06_thresholdZetaOneOverSqrtTwoBoundaryAndBothSides() {
    val m = 1.0
    val k = 16.0 // ω₀ = 4.0
    val bThreshold = sqrt(2.0 * k * m) // ζ = 1 / sqrt(2)

    val atBoundary = ResonanceAnalyzer(makeDamped(m, k, bThreshold), forceAmplitude = 10.0).analyzeResonance()
    assertTrue(
      "Expected MaxAtZeroFrequency at exact ζ=1/√2, got ${atBoundary.result}",
      atBoundary.result is ResonancePeakResult.MaxAtZeroFrequency,
    )

    val justAbove = ResonanceAnalyzer(makeDamped(m, k, bThreshold * (1.0 + 1e-6)), forceAmplitude = 10.0).analyzeResonance()
    assertTrue(justAbove.result is ResonancePeakResult.MaxAtZeroFrequency)

    val justBelow = ResonanceAnalyzer(makeDamped(m, k, bThreshold * (1.0 - 1e-4)), forceAmplitude = 10.0).analyzeResonance()
    assertTrue(justBelow.result is ResonancePeakResult.NonzeroPeak)
    val peak = justBelow.result as ResonancePeakResult.NonzeroPeak
    assertTrue(peak.resonanceFrequency > 0.0 && peak.resonanceFrequency < 0.2)
    assertTrue(peak.peakAmplitude > justBelow.staticAmplitude)
  }

  @Test
  fun test07_explicitUndampedResonanceHandling() {
    val analyzer = ResonanceAnalyzer(makeDamped(m = 1.0, k = 16.0, b = 0.0), forceAmplitude = 5.0)
    val summary = analyzer.analyzeResonance()
    assertTrue(summary.result is ResonancePeakResult.UndampedUnbounded)
    assertEquals(4.0, (summary.result as ResonancePeakResult.UndampedUnbounded).naturalFrequency, 1e-15)

    val atRes = analyzer.evaluateAt(4.0)
    assertTrue(atRes is SteadyStateResponse.UnboundedResonance)

    // Sweep containing ω = 4.0 flags unbounded explicitly without NaN/Infinity.
    val sweep = analyzer.sweep(FrequencySweepConfig(minFrequency = 0.0, maxFrequency = 8.0, sampleCount = 5))
    assertTrue(sweep.containsUnboundedSample)
    assertTrue(sweep.samples[2].response is SteadyStateResponse.UnboundedResonance)
    assertNotNull(sweep.sampledMaximum)
    assertTrue((sweep.sampledMaximum!!.response as SteadyStateResponse.Bounded).amplitude.isFinite())
  }

  @Test
  fun test08_zeroForceBehavior() {
    val undamped = ResonanceAnalyzer(makeDamped(m = 1.0, k = 16.0, b = 0.0), forceAmplitude = 0.0)
    val summary = undamped.analyzeResonance()
    assertTrue(summary.result is ResonancePeakResult.ZeroForce)
    assertEquals(0.0, (summary.result as ResonancePeakResult.ZeroForce).staticAmplitude, 0.0)

    // Even at ω = ω₀ with b = 0, zero force produces bounded zero response.
    val atW0 = undamped.evaluateAt(4.0) as SteadyStateResponse.Bounded
    assertEquals(0.0, atW0.amplitude, 0.0)
    assertEquals(0.0, atW0.phaseLagRadians, 0.0)

    val sweep = undamped.sweep(FrequencySweepConfig(0.0, 8.0, 9))
    assertFalse(sweep.containsUnboundedSample)
    assertTrue(sweep.samples.all { (it.response as SteadyStateResponse.Bounded).amplitude == 0.0 })
  }

  @Test
  fun test09_linearFrequencySweepSpacing() {
    val analyzer = ResonanceAnalyzer(makeDamped(1.0, 16.0, 1.0), forceAmplitude = 4.0)
    val result = analyzer.sweep(FrequencySweepConfig(minFrequency = 1.0, maxFrequency = 9.0, sampleCount = 5, spacing = SweepSpacing.LINEAR))
    assertEquals(5, result.samples.size)
    val expected = doubleArrayOf(1.0, 3.0, 5.0, 7.0, 9.0)
    for (i in expected.indices) {
      assertEquals(expected[i], result.samples[i].angularFrequency, 1e-15)
    }
    assertTrue(result.analyticalResonance.result is ResonancePeakResult.NonzeroPeak)
    assertNotNull(result.sampledMaximum)
    // Sampled maximum occurs on the grid (3.0 rad/s), distinct from analytical peak ω_r = sqrt(15.5) ≈ 3.937.
    assertEquals(3.0, result.sampledMaximum!!.angularFrequency, 1e-15)
    val peak = result.analyticalResonance.result as ResonancePeakResult.NonzeroPeak
    assertTrue(abs(result.sampledMaximum.angularFrequency - peak.resonanceFrequency) > 0.5)
  }

  @Test
  fun test10_logarithmicFrequencySweepSpacing() {
    val analyzer = ResonanceAnalyzer(makeDamped(1.0, 16.0, 1.0), forceAmplitude = 4.0)
    val result = analyzer.sweep(
      FrequencySweepConfig(
        minFrequency = 0.1,
        maxFrequency = 100.0,
        sampleCount = 4,
        spacing = SweepSpacing.LOGARITHMIC,
      )
    )
    assertEquals(4, result.samples.size)
    val expected = doubleArrayOf(0.1, 1.0, 10.0, 100.0)
    for (i in expected.indices) {
      assertEquals(expected[i], result.samples[i].angularFrequency, 1e-12)
    }
    // Check constant geometric ratio between consecutive frequencies.
    val r1 = result.samples[1].angularFrequency / result.samples[0].angularFrequency
    val r2 = result.samples[2].angularFrequency / result.samples[1].angularFrequency
    val r3 = result.samples[3].angularFrequency / result.samples[2].angularFrequency
    assertEquals(10.0, r1, 1e-12)
    assertEquals(r1, r2, 1e-12)
    assertEquals(r2, r3, 1e-12)
  }

  @Test
  fun test11_invalidRangeAndSampleCountRejection() {
    assertThrowsIllegalArgument { ResonanceAnalyzer(makeDamped(), -1.0) }
    assertThrowsIllegalArgument { ResonanceAnalyzer(makeDamped(), Double.NaN) }
    assertThrowsIllegalArgument { ResonanceAnalyzer(makeDamped(), Double.POSITIVE_INFINITY) }

    assertThrowsIllegalArgument { FrequencySweepConfig(-1.0, 5.0, 10) }
    assertThrowsIllegalArgument { FrequencySweepConfig(5.0, 5.0, 10) }
    assertThrowsIllegalArgument { FrequencySweepConfig(6.0, 5.0, 10) }
    assertThrowsIllegalArgument { FrequencySweepConfig(Double.NaN, 5.0, 10) }
    assertThrowsIllegalArgument { FrequencySweepConfig(0.0, Double.POSITIVE_INFINITY, 10) }
    assertThrowsIllegalArgument { FrequencySweepConfig(0.0, 10.0, 1) }
    assertThrowsIllegalArgument { FrequencySweepConfig(0.0, 10.0, 0) }
    assertThrowsIllegalArgument { FrequencySweepConfig(0.0, 10.0, MAX_FREQUENCY_SWEEP_SAMPLES + 1) }

    // Logarithmic sweeps reject zero or negative minFrequency.
    assertThrowsIllegalArgument { FrequencySweepConfig(0.0, 10.0, 10, SweepSpacing.LOGARITHMIC) }
    assertThrowsIllegalArgument { FrequencySweepConfig(-0.1, 10.0, 10, SweepSpacing.LOGARITHMIC) }

    val analyzer = ResonanceAnalyzer(makeDamped(), 1.0)
    assertThrowsIllegalArgument { analyzer.evaluateAt(-0.01) }
    assertThrowsIllegalArgument { analyzer.evaluateAt(Double.NaN) }
    assertThrowsIllegalArgument { analyzer.evaluateAt(Double.POSITIVE_INFINITY) }
  }

  @Test
  fun test12_exactResonanceDetectionWithoutFalsePositivesOnNearbyFrequencies() {
    val m = 1.0
    val k = 16.0 // ω₀ = 4.0
    val f0 = 1.0
    val analyzer = ResonanceAnalyzer(makeDamped(m, k, b = 0.0), forceAmplitude = f0)

    assertTrue(analyzer.evaluateAt(4.0) is SteadyStateResponse.UnboundedResonance)

    // Nearby frequencies strictly different from ω₀ must return finite bounded amplitudes!
    val offsets = doubleArrayOf(-1e-3, -1e-6, -1e-9, -1e-12, 1e-12, 1e-9, 1e-6, 1e-3)
    for (rel in offsets) {
      val w = 4.0 * (1.0 + rel)
      val resp = analyzer.evaluateAt(w)
      assertTrue("Nearby frequency w=$w (rel=$rel) was falsely classified as unbounded!", resp is SteadyStateResponse.Bounded)
      val bounded = resp as SteadyStateResponse.Bounded
      val expectedAmp = f0 / abs(m * (4.0 - w) * (4.0 + w))
      assertTrue(bounded.amplitude.isFinite() && bounded.amplitude > 0.0)
      assertEquals(expectedAmp, bounded.amplitude, expectedAmp * 1e-12)
      assertEquals(if (rel < 0) 0.0 else PI, bounded.phaseLagRadians, 0.0)
    }
  }

  @Test
  fun test13_numericalBehaviorAcrossVeryLowAndVeryHighFrequencies() {
    val analyzer = ResonanceAnalyzer(makeDamped(m = 1.0, k = 16.0, b = 1.0), forceAmplitude = 8.0)

    val ultraLow = analyzer.evaluateAt(1e-12) as SteadyStateResponse.Bounded
    assertEquals(0.5, ultraLow.amplitude, 1e-15)
    assertEquals(0.0, ultraLow.phaseLagRadians, 1e-10)

    // High frequency where m * ω² would overflow Double (> 1e308) if computed naively.
    val ultraHigh = analyzer.evaluateAt(1e160) as SteadyStateResponse.Bounded
    assertTrue(ultraHigh.amplitude.isFinite())
    assertEquals(0.0, ultraHigh.amplitude, 1e-15)
    assertEquals(PI, ultraHigh.phaseLagRadians, 1e-12)

    // Large but non-underflowing high frequency (ω = 1e4): A ≈ F0 / (m ω²) = 8e-8 m.
    val high = analyzer.evaluateAt(1e4) as SteadyStateResponse.Bounded
    assertEquals(8e-8, high.amplitude, 1e-12)
    assertEquals(PI, high.phaseLagRadians, 1e-3)
  }

  @Test
  fun test14_consistencyWithStage6DSteadyStateResults() {
    val damped = makeDamped(m = 1.5, k = 27.0, b = 2.1)
    val f0 = 6.5
    val analyzer = ResonanceAnalyzer(damped, forceAmplitude = f0)

    val freqs = doubleArrayOf(0.0, 0.5, 2.0, 4.0, damped.omega0, 7.5, 25.0)
    for (w in freqs) {
      val stage6D = ForcedOscillatorParameters(damped, PeriodicDrivingForce(f0, w, 0.0)).steadyStateResponse()
      val stage6E = analyzer.evaluateAt(w)
      assertTrue(stage6D is SteadyStateResponse.Bounded && stage6E is SteadyStateResponse.Bounded)
      val d = stage6D as SteadyStateResponse.Bounded
      val e = stage6E as SteadyStateResponse.Bounded
      assertEquals(d.amplitude, e.amplitude, 1e-15)
      assertEquals(d.phaseLagRadians, e.phaseLagRadians, 1e-15)
    }

    // Undamped exact resonance agrees between Stage 6D and 6E.
    val undamped = makeDamped(m = 1.0, k = 16.0, b = 0.0)
    val s6dRes = ForcedOscillatorParameters(undamped, PeriodicDrivingForce(5.0, 4.0, 0.0)).steadyStateResponse()
    val s6eRes = ResonanceAnalyzer(undamped, 5.0).evaluateAt(4.0)
    assertTrue(s6dRes is SteadyStateResponse.UnboundedResonance)
    assertTrue(s6eRes is SteadyStateResponse.UnboundedResonance)
  }

  @Test
  fun test15_deterministicAndStrictlyOrderedSweepResults() {
    val analyzer = ResonanceAnalyzer(makeDamped(m = 1.0, k = 25.0, b = 1.5), forceAmplitude = 10.0)
    val cfg = FrequencySweepConfig(0.5, 20.0, 100, SweepSpacing.LOGARITHMIC)

    val runA = analyzer.sweep(cfg)
    val runB = analyzer.sweep(cfg)
    assertEquals(runA, runB)
    assertEquals(100, runA.samples.size)
    assertFalse(runA.containsUnboundedSample)

    for (i in 0 until runA.samples.lastIndex) {
      assertTrue(
        "Sweep must be strictly increasing at index $i",
        runA.samples[i].angularFrequency < runA.samples[i + 1].angularFrequency,
      )
    }
    assertEquals(0.5, runA.samples.first().angularFrequency, 0.0)
    assertEquals(20.0, runA.samples.last().angularFrequency, 0.0)

    // Verify zero-sample-null-max case for degenerate single-regime check: not possible with sampleCount>=2,
    // so assert sampledMaximum really equals max amplitude among all bounded samples.
    val manualMax = runA.samples.maxByOrNull { (it.response as SteadyStateResponse.Bounded).amplitude }
    assertEquals(manualMax, runA.sampledMaximum)
    assertNull(runA.samples.firstOrNull { it.response is SteadyStateResponse.UnboundedResonance })
  }
}
