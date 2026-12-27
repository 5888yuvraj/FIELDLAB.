package com.example.physics.math

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class FourierAndSpectralTest {

  private fun deterministicSignal(n: Int): ComplexArray {
    val re = DoubleArray(n) { i -> 1.3 * sin(0.37 * i + 0.2) - 0.7 * cos(0.91 * i - 0.4) }
    val im = DoubleArray(n) { i -> -0.5 * sin(0.53 * i - 0.1) + 0.9 * cos(0.29 * i + 0.6) }
    return (ComplexArray.create(re, im) as ComplexResult.Ok).value
  }

  private fun assertComplexArrayClose(
    expected: ComplexArray,
    actual: ComplexArray,
    baseTol: Double = 1e-11,
  ) {
    assertEquals("Length mismatch", expected.size, actual.size)
    val n = expected.size
    var maxMag = 1.0
    for (i in 0 until n) {
      maxMag = maxOf(maxMag, expected[i].abs(), actual[i].abs())
    }
    val tol = baseTol * maxMag * (1.0 + sqrt(n.toDouble()))
    for (i in 0 until n) {
      val diff = (expected[i] - actual[i]).abs()
      assertTrue(
        "Mismatch at index $i: expected=${expected[i]}, actual=${actual[i]}, diff=$diff, tol=$tol",
        diff <= tol,
      )
    }
  }

  @Test
  fun dftMatchesFft_forRadix2SmallNonPow2AndBluesteinSizes() {
    val sizes = listOf(1, 2, 3, 4, 5, 8, 12, 16, 31, 33, 37, 60, 64, 100, 127)
    for (n in sizes) {
      val x = deterministicSignal(n)
      for (dir in FourierDirection.entries) {
        for (norm in FourierNormalization.entries) {
          val ref = (FourierTransform.dft(x, dir, norm) as FourierResult.Ok).value
          val fast = (FourierTransform.fft(x, dir, norm) as FourierResult.Ok).value
          assertComplexArrayClose(ref, fast, baseTol = 1e-11)
        }
      }
    }
  }

  @Test
  fun roundTrip_allNormalizations_radix2AndBluestein() {
    for (n in listOf(1, 16, 64, 37, 101)) {
      val x = deterministicSignal(n)
      for (norm in FourierNormalization.entries) {
        val fwd = (FourierTransform.fft(x, FourierDirection.FORWARD, norm) as FourierResult.Ok).value
        val inv = (FourierTransform.fft(fwd, FourierDirection.INVERSE, norm) as FourierResult.Ok).value
        assertComplexArrayClose(x, inv, baseTol = 1e-11)
      }
    }
  }

  @Test
  fun canonicalSignals_impulseConstantAlternatingSinusoidAndSingleton() {
    // Singleton
    val single = ComplexArray.fromReal(doubleArrayOf(3.5))
    val singleOut = (FourierTransform.fft(single) as FourierResult.Ok).value
    assertEquals(1, singleOut.size)
    assertEquals(3.5, singleOut.realAt(0), 0.0)
    assertEquals(0.0, singleOut.imagAt(0), 0.0)

    // Impulse delta[0] -> flat 1+0i
    val impulse = ComplexArray.fromReal(DoubleArray(16) { if (it == 0) 1.0 else 0.0 })
    val impSpec = (FourierTransform.fft(impulse) as FourierResult.Ok).value
    for (k in 0 until 16) {
      assertEquals(1.0, impSpec.realAt(k), 1e-13)
      assertEquals(0.0, impSpec.imagAt(k), 1e-13)
    }

    // Constant C -> N*C at DC, 0 elsewhere
    val constant = ComplexArray.fromReal(DoubleArray(15) { 2.5 })
    val constSpec = (FourierTransform.fft(constant) as FourierResult.Ok).value
    assertEquals(37.5, constSpec.realAt(0), 1e-12)
    assertEquals(0.0, constSpec.imagAt(0), 1e-12)
    for (k in 1 until 15) {
      assertTrue(constSpec[k].abs() <= 1e-12)
    }

    // Alternating (-1)^n -> N at Nyquist (even N)
    val alt = ComplexArray.fromReal(DoubleArray(8) { if (it % 2 == 0) 1.0 else -1.0 })
    val altSpec = (FourierTransform.fft(alt) as FourierResult.Ok).value
    assertEquals(8.0, altSpec.realAt(4), 1e-12)
    assertEquals(0.0, altSpec.imagAt(4), 1e-12)
    for (k in 0 until 8) {
      if (k != 4) assertTrue(altSpec[k].abs() <= 1e-12)
    }

    // Pure complex exponential A * exp(+i 2π k0 n / N) -> N*A at bin +k0
    val n = 45 // Bluestein
    val k0 = 7
    val amp = 2.2
    val phase = 0.4
    val toneRe = DoubleArray(n) { i -> amp * cos(2.0 * PI * k0 * i / n + phase) }
    val toneIm = DoubleArray(n) { i -> amp * sin(2.0 * PI * k0 * i / n + phase) }
    val tone = (ComplexArray.create(toneRe, toneIm) as ComplexResult.Ok).value
    val toneSpec = (FourierTransform.fft(tone) as FourierResult.Ok).value
    val expected = Complex.fromPolar(n * amp, phase)
    assertTrue((toneSpec[k0] - expected).abs() <= 1e-10)
    for (k in 0 until n) {
      if (k != k0) assertTrue(toneSpec[k].abs() <= 1e-10)
    }
  }

  @Test
  fun realFft_hermitianSymmetryAndRealDcNyquist() {
    for (n in listOf(8, 9, 44, 45)) {
      val x = DoubleArray(n) { i -> 0.8 * cos(0.41 * i) - 1.2 * sin(1.13 * i) + 0.3 }
      val spec = (FourierTransform.realFft(x) as FourierResult.Ok).value
      assertTrue(abs(spec.imagAt(0)) <= 1e-12)
      if (n % 2 == 0) {
        assertTrue(abs(spec.imagAt(n / 2)) <= 1e-12)
      }
      for (k in 1 until n) {
        val diff = (spec[n - k] - spec[k].conj()).abs()
        assertTrue("Hermitian mismatch at k=$k (n=$n): diff=$diff", diff <= 1e-11)
      }
    }
  }

  @Test
  fun parseval_allNormalizations_andZeroEnergyUndefined() {
    val x = deterministicSignal(37) // Bluestein odd
    for (norm in FourierNormalization.entries) {
      val spec = (FourierTransform.fft(x, FourierDirection.FORWARD, norm) as FourierResult.Ok).value
      val report = (SpectralAnalysis.verifyParseval(x, spec, norm) as SpectralResult.Ok).value
      val rel = report.relativeDifference as RatioValue.Defined
      assertTrue("Parseval failed for $norm: rel=${rel.value}", rel.value <= 1e-12)
    }

    val zeros = DoubleArray(8)
    val zSpec = (FourierTransform.realFft(zeros) as FourierResult.Ok).value
    val zReport = (SpectralAnalysis.verifyParseval(zeros, zSpec, FourierNormalization.ORTHONORMAL) as SpectralResult.Ok).value
    assertEquals(0.0, zReport.timeEnergy, 0.0)
    assertEquals(
      RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE),
      zReport.relativeDifference,
    )
  }

  @Test
  fun frequencyAxes_evenOddSignedNyquist_andShiftRoundTrip() {
    // Even N = 4, fs = 4.0 -> [0, 1, -2, -1], single-sided [0, 1, 2]
    val fEven = (SpectralAnalysis.frequencyBinsHz(4, 4.0) as SpectralResult.Ok).value
    assertArrayEquals(doubleArrayOf(0.0, 1.0, -2.0, -1.0), fEven, 1e-15)
    val wEven = (SpectralAnalysis.angularFrequencyBinsRadS(4, 4.0) as SpectralResult.Ok).value
    assertArrayEquals(doubleArrayOf(0.0, 2.0 * PI, -4.0 * PI, -2.0 * PI), wEven, 1e-13)
    val fEvenSs = (SpectralAnalysis.singleSidedFrequenciesHz(4, 4.0) as SpectralResult.Ok).value
    assertArrayEquals(doubleArrayOf(0.0, 1.0, 2.0), fEvenSs, 1e-15)
    val wEvenSs = (SpectralAnalysis.singleSidedAngularFrequenciesRadS(4, 4.0) as SpectralResult.Ok).value
    assertArrayEquals(doubleArrayOf(0.0, 2.0 * PI, 4.0 * PI), wEvenSs, 1e-13)

    // Odd N = 5, fs = 5.0 -> [0, 1, 2, -2, -1], single-sided [0, 1, 2]
    val fOdd = (SpectralAnalysis.frequencyBinsHz(5, 5.0) as SpectralResult.Ok).value
    assertArrayEquals(doubleArrayOf(0.0, 1.0, 2.0, -2.0, -1.0), fOdd, 1e-15)
    val wOdd = (SpectralAnalysis.angularFrequencyBinsRadS(5, 5.0) as SpectralResult.Ok).value
    assertArrayEquals(doubleArrayOf(0.0, 2.0 * PI, 4.0 * PI, -4.0 * PI, -2.0 * PI), wOdd, 1e-13)
    val fOddSs = (SpectralAnalysis.singleSidedFrequenciesHz(5, 5.0) as SpectralResult.Ok).value
    assertArrayEquals(doubleArrayOf(0.0, 1.0, 2.0), fOddSs, 1e-15)

    // Shift / inverse shift produce strictly increasing frequencies and exact round trips
    val shiftedEven = FourierTransform.fftShift(fEven)
    assertArrayEquals(doubleArrayOf(-2.0, -1.0, 0.0, 1.0), shiftedEven, 1e-15)
    assertArrayEquals(fEven, FourierTransform.ifftShift(shiftedEven), 0.0)

    val shiftedOdd = FourierTransform.fftShift(fOdd)
    assertArrayEquals(doubleArrayOf(-2.0, -1.0, 0.0, 1.0, 2.0), shiftedOdd, 1e-15)
    assertArrayEquals(fOdd, FourierTransform.ifftShift(shiftedOdd), 0.0)

    val c = deterministicSignal(7)
    val cRt = FourierTransform.ifftShift(FourierTransform.fftShift(c))
    assertEquals(c, cRt)
  }

  @Test
  fun spectrumScaling_doublingRules_powerVsPsd_andNormalizationInvariance() {
    val n = 64
    val fs = 128.0
    val df = fs / n
    val k0 = 6
    val amp = 3.0
    val dc = 1.5
    val nyqAmp = 0.8
    // x[n] = dc + amp * cos(2π k0 n / N + 0.3) + nyqAmp * (-1)^n
    val x = DoubleArray(n) { i ->
      dc + amp * cos(2.0 * PI * k0 * i / n + 0.3) + nyqAmp * (if (i % 2 == 0) 1.0 else -1.0)
    }

    var refRawMagInv = 0.0
    var refPowerSum = 0.0
    for (norm in FourierNormalization.entries) {
      val spec = (FourierTransform.realFft(x, norm) as FourierResult.Ok).value
      val rawMag = (SpectralAnalysis.rawMagnitude(spec) as SpectralResult.Ok).value
      val rawSq = (SpectralAnalysis.rawSquaredMagnitude(spec) as SpectralResult.Ok).value
      if (norm == FourierNormalization.INVERSE_NORMALIZED) {
        refRawMagInv = rawMag[k0]
      } else {
        val expectedRaw = refRawMagInv * norm.scaleFactor(n, FourierDirection.FORWARD)
        assertEquals(expectedRaw, rawMag[k0], 1e-11)
        assertEquals(expectedRaw * expectedRaw, rawSq[k0], 1e-8)
      }

      // Single-sided amplitude: DC and Nyquist NOT doubled, interior doubled
      val ampSs = (SpectralAnalysis.amplitudeSpectrum(spec, norm, singleSided = true) as SpectralResult.Ok).value
      assertEquals(n / 2 + 1, ampSs.size)
      assertEquals(dc, ampSs[0], 1e-12)
      assertEquals(amp, ampSs[k0], 1e-12)
      assertEquals(nyqAmp, ampSs[n / 2], 1e-12)

      // Power per bin vs PSD
      val p2 = (SpectralAnalysis.powerPerBinSpectrum(spec, norm, singleSided = false) as SpectralResult.Ok).value
      val p1 = (SpectralAnalysis.powerPerBinSpectrum(spec, norm, singleSided = true) as SpectralResult.Ok).value
      val psd1 = (SpectralAnalysis.powerSpectralDensity(spec, fs, norm, singleSided = true) as SpectralResult.Ok).value
      assertEquals(p2.sum(), p1.sum(), 1e-12)
      assertEquals(p1[k0] / df, psd1[k0], 1e-12)
      assertEquals(p1[0] / df, psd1[0], 1e-12)
      assertEquals(p1[n / 2] / df, psd1[n / 2], 1e-12)
      assertEquals(p2.sum(), psd1.sum() * df, 1e-12)
      if (norm == FourierNormalization.INVERSE_NORMALIZED) {
        refPowerSum = p2.sum()
      } else {
        assertEquals(refPowerSum, p2.sum(), 1e-12)
      }
      // Power doubles by 2, not 4: interior bin holds A^2 / 2
      assertEquals(0.5 * amp * amp, p1[k0], 1e-12)
    }

    // Odd-length doubling: all bins 1..floor(N/2) doubled, DC not doubled
    val nOdd = 15
    val xOdd = DoubleArray(nOdd) { i -> 1.0 + 2.0 * cos(2.0 * PI * 7 * i / nOdd) }
    val specOdd = (FourierTransform.realFft(xOdd) as FourierResult.Ok).value
    val ampOddSs = (SpectralAnalysis.amplitudeSpectrum(specOdd, FourierNormalization.INVERSE_NORMALIZED, singleSided = true) as SpectralResult.Ok).value
    assertEquals(nOdd / 2 + 1, ampOddSs.size)
    assertEquals(1.0, ampOddSs[0], 1e-12)
    assertEquals(2.0, ampOddSs[7], 1e-12)
  }

  @Test
  fun coherentGainCorrection_periodicWindows_andPsdEnbwIdentity() {
    val n = 64
    val fs = 64.0
    val df = fs / n
    val k0 = 10
    val amp = 2.4
    val x = DoubleArray(n) { i -> amp * cos(2.0 * PI * k0 * i / n + 0.5) }
    for (type in WindowType.entries) {
      val win = (SpectralWindows.generate(type, n, WindowSymmetry.PERIODIC) as SpectralResult.Ok).value
      val xw = (win.applyTo(x) as SpectralResult.Ok).value
      val spec = (FourierTransform.realFft(xw, FourierNormalization.ORTHONORMAL) as FourierResult.Ok).value
      val ampSs = (
        SpectralAnalysis.amplitudeSpectrum(
          spectrum = spec,
          normalization = FourierNormalization.ORTHONORMAL,
          singleSided = true,
          window = win,
          applyCoherentGainCorrection = true,
        ) as SpectralResult.Ok
        ).value
      assertEquals("Amplitude recovery failed for $type", amp, ampSs[k0], 1e-12)

      val psd1 = (
        SpectralAnalysis.powerSpectralDensity(spec, fs, FourierNormalization.ORTHONORMAL, singleSided = true, window = win)
          as SpectralResult.Ok<DoubleArray>
        ).value
      val enbwBins = (win.enbwBins as RatioValue.Defined).value
      assertEquals("PSD * ENBW_Hz mismatch for $type", 0.5 * amp * amp, psd1[k0] * (enbwBins * df), 1e-11)
    }
  }

  @Test
  fun windows_n1_symmetricN2Degeneracy_periodicN2_andNormalMetrics() {
    // N = 1 -> [1.0] for every type and symmetry
    for (type in WindowType.entries) {
      for (sym in WindowSymmetry.entries) {
        val w = (SpectralWindows.generate(type, 1, sym) as SpectralResult.Ok).value
        assertArrayEquals(doubleArrayOf(1.0), w.copyCoefficients(), 0.0)
        assertEquals(1.0, w.coherentGain, 0.0)
        assertEquals(RatioValue.Defined(1.0), w.amplitudeCorrectionFactor)
        assertEquals(RatioValue.Defined(1.0), w.enbwBins)
        assertEquals(RatioValue.Defined(1.0), w.energyCorrectionFactor)
      }
    }

    // Symmetric N = 2 degeneracy: Hann & Blackman exact [0.0, 0.0] with Undefined(ZERO_DENOMINATOR)
    for (type in listOf(WindowType.HANN, WindowType.BLACKMAN)) {
      val w = (SpectralWindows.generate(type, 2, WindowSymmetry.SYMMETRIC) as SpectralResult.Ok).value
      val coeffs = w.copyCoefficients()
      assertEquals(0.0, coeffs[0], 0.0)
      assertEquals(0.0, coeffs[1], 0.0)
      assertEquals(0L, coeffs[0].toRawBits()) // exact +0.0, no -1.39e-17 dust
      assertEquals(0L, coeffs[1].toRawBits())
      assertEquals(0.0, w.sumWeights, 0.0)
      assertEquals(0.0, w.sumSquares, 0.0)
      assertEquals(0.0, w.coherentGain, 0.0)
      val undef = RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
      assertEquals(undef, w.amplitudeCorrectionFactor)
      assertEquals(undef, w.enbwBins)
      assertEquals(undef, w.energyCorrectionFactor)

      // Downstream correction requests fail cleanly with UndefinedWindowCorrection
      val dummy = ComplexArray.fromReal(doubleArrayOf(1.0, 2.0))
      val ampErr = SpectralAnalysis.amplitudeSpectrum(
        dummy,
        FourierNormalization.INVERSE_NORMALIZED,
        window = w,
        applyCoherentGainCorrection = true,
      )
      assertTrue(ampErr is SpectralResult.Err && ampErr.failure is SpectralFailure.UndefinedWindowCorrection)
      val powErr = SpectralAnalysis.powerPerBinSpectrum(dummy, FourierNormalization.INVERSE_NORMALIZED, window = w)
      assertTrue(powErr is SpectralResult.Err && powErr.failure is SpectralFailure.UndefinedWindowCorrection)
      val psdErr = SpectralAnalysis.powerSpectralDensity(dummy, 2.0, FourierNormalization.INVERSE_NORMALIZED, window = w)
      assertTrue(psdErr is SpectralResult.Err && psdErr.failure is SpectralFailure.UndefinedWindowCorrection)
    }

    // Symmetric N = 2 Hamming: exact finite metrics
    val hamSym2 = (SpectralWindows.generate(WindowType.HAMMING, 2, WindowSymmetry.SYMMETRIC) as SpectralResult.Ok).value
    assertArrayEquals(doubleArrayOf(0.08, 0.08), hamSym2.copyCoefficients(), 1e-15)
    assertEquals(0.08, hamSym2.coherentGain, 1e-15)
    assertEquals(12.5, (hamSym2.amplitudeCorrectionFactor as RatioValue.Defined).value, 1e-13)
    assertEquals(1.0, (hamSym2.enbwBins as RatioValue.Defined).value, 1e-13)
    assertEquals(12.5, (hamSym2.energyCorrectionFactor as RatioValue.Defined).value, 1e-13)

    // Periodic N = 2 Hann & Blackman: [0.0, 1.0]
    for (type in listOf(WindowType.HANN, WindowType.BLACKMAN)) {
      val w = (SpectralWindows.generate(type, 2, WindowSymmetry.PERIODIC) as SpectralResult.Ok).value
      assertArrayEquals(doubleArrayOf(0.0, 1.0), w.copyCoefficients(), 0.0)
      assertEquals(0.5, w.coherentGain, 0.0)
      assertEquals(2.0, (w.amplitudeCorrectionFactor as RatioValue.Defined).value, 0.0)
      assertEquals(2.0, (w.enbwBins as RatioValue.Defined).value, 0.0)
      assertEquals(sqrt(2.0), (w.energyCorrectionFactor as RatioValue.Defined).value, 1e-15)
    }

    // Normal-length periodic Hann exact analytic metrics
    val hann64 = (SpectralWindows.generate(WindowType.HANN, 64, WindowSymmetry.PERIODIC) as SpectralResult.Ok).value
    assertEquals(0.5, hann64.coherentGain, 1e-15)
    assertEquals(2.0, (hann64.amplitudeCorrectionFactor as RatioValue.Defined).value, 1e-14)
    assertEquals(1.5, (hann64.enbwBins as RatioValue.Defined).value, 1e-14)
    assertEquals(sqrt(8.0 / 3.0), (hann64.energyCorrectionFactor as RatioValue.Defined).value, 1e-14)
  }

  @Test
  fun validation_defensiveCopies_aliases_limits_andInPlaceMutationGuarantee() {
    // Defensive copy isolation on WindowSpec
    val w = (SpectralWindows.generate(WindowType.HANN, 8, WindowSymmetry.PERIODIC) as SpectralResult.Ok).value
    val copy = w.copyCoefficients()
    copy[1] = 999.0
    assertTrue(w[1] != 999.0)

    // Aliased buffers rejected without mutation
    val shared = doubleArrayOf(1.0, 2.0, 3.0, 4.0)
    val aliasErr = FourierTransform.fftInPlace(shared, shared)
    assertTrue(aliasErr is FourierResult.Err && aliasErr.failure is FourierFailure.AliasedBuffer)
    assertArrayEquals(doubleArrayOf(1.0, 2.0, 3.0, 4.0), shared, 0.0)

    // Dimension mismatch & empty & non-finite rejected without mutation
    val r3 = doubleArrayOf(1.0, 2.0, 3.0)
    val i4 = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
    assertTrue((FourierTransform.fftInPlace(r3, i4) as FourierResult.Err).failure is FourierFailure.DimensionMismatch)
    assertTrue((FourierTransform.fftInPlace(DoubleArray(0), DoubleArray(0)) as FourierResult.Err).failure is FourierFailure.InvalidInput)
    val badRe = doubleArrayOf(1.0, Double.NaN, 3.0, 4.0)
    val badIm = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
    assertTrue((FourierTransform.fftInPlace(badRe, badIm) as FourierResult.Err).failure is FourierFailure.NonFiniteInput)
    assertEquals(1.0, badRe[0], 0.0)
    assertTrue(badRe[1].isNaN())

    // Size limit checks reject before allocating (use zeros / length checks via SpectralWindows & realFft/fftInPlace)
    assertTrue(
      (SpectralWindows.generate(WindowType.HANN, SpectralWindows.MAX_WINDOW_SIZE + 1) as SpectralResult.Err)
        .failure is SpectralFailure.LimitExceeded,
    )
    assertTrue(
      (SpectralAnalysis.frequencyBinsHz(FourierTransform.MAX_FFT_SIZE + 1, 100.0) as SpectralResult.Err)
        .failure is SpectralFailure.LimitExceeded,
    )

    // Bluestein NonFiniteOutput preserves caller arrays completely (strong guarantee)
    val bRe = DoubleArray(33) { 1e308 }
    val bIm = DoubleArray(33) { 0.0 }
    val bRes = FourierTransform.fftInPlace(bRe, bIm)
    assertTrue(bRes is FourierResult.Err && bRes.failure is FourierFailure.NonFiniteOutput)
    assertTrue(bRe.all { it == 1e308 } && bIm.all { it == 0.0 })

    // Radix-2 NonFiniteOutput returns typed failure rather than silently returning Inf/NaN
    val pRe = DoubleArray(8) { 1e308 }
    val pIm = DoubleArray(8) { 0.0 }
    val pRes = FourierTransform.fftInPlace(pRe, pIm)
    assertTrue(pRes is FourierResult.Err && pRes.failure is FourierFailure.NonFiniteOutput)
  }
}
