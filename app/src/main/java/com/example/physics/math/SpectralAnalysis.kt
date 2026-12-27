package com.example.physics.math

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/** Typed failure taxonomy for spectral analysis and windowing operations. */
sealed interface SpectralFailure {
  data class InvalidInput(val detail: String) : SpectralFailure
  data class DimensionMismatch(val detail: String) : SpectralFailure
  data class NonFiniteInput(val detail: String) : SpectralFailure
  data class NonFiniteOutput(val detail: String) : SpectralFailure
  data class LimitExceeded(
    val requestedSize: Int,
    val limit: Int,
    val detail: String,
  ) : SpectralFailure
  data class UndefinedWindowCorrection(
    val reason: UndefinedRatioReason,
    val detail: String,
  ) : SpectralFailure
}

/** Result wrapper returned by checked [SpectralAnalysis] and [SpectralWindows] operations. */
sealed interface SpectralResult<out T> {
  data class Ok<T>(val value: T) : SpectralResult<T>
  data class Err(val failure: SpectralFailure) : SpectralResult<Nothing>
}

/** Supported spectral taper windows. */
enum class WindowType {
  RECTANGULAR,
  HANN,
  HAMMING,
  BLACKMAN,
}

/** Denominator convention for cosine-sum window generation. */
enum class WindowSymmetry {
  /** Denominator `M = N - 1` (symmetric filter design convention). */
  SYMMETRIC,

  /** Denominator `M = N` (DFT-periodic spectral analysis convention). */
  PERIODIC,
}

/**
 * Immutable spectral window specification containing defensive-copied weights and exact metrics.
 *
 * Ratio-based correction factors ([amplitudeCorrectionFactor], [enbwBins], [energyCorrectionFactor])
 * use [RatioValue] so degenerate windows (such as symmetric `HANN`/`BLACKMAN` at `N = 2`) expose
 * [RatioValue.Undefined] instead of `Infinity`, `NaN`, or fabricated constants.
 */
class WindowSpec internal constructor(
  val type: WindowType,
  val symmetry: WindowSymmetry,
  private val coefficients: DoubleArray,
  val sumWeights: Double,
  val sumSquares: Double,
  val coherentGain: Double,
  val amplitudeCorrectionFactor: RatioValue,
  val enbwBins: RatioValue,
  val energyCorrectionFactor: RatioValue,
) {
  /** Window length `N >= 1`. */
  val size: Int get() = coefficients.size

  /** Returns the weight at [index]. Throws [IndexOutOfBoundsException] if out of range. */
  operator fun get(index: Int): Double = coefficients[index]

  /** Returns a defensive copy of the window coefficients. */
  fun copyCoefficients(): DoubleArray = coefficients.copyOf()

  /** Element-wise multiplies a finite real [signal] of matching length by this window. */
  fun applyTo(signal: DoubleArray): SpectralResult<DoubleArray> {
    if (signal.size != coefficients.size) {
      return SpectralResult.Err(
        SpectralFailure.DimensionMismatch(
          "Signal length (${signal.size}) must equal window length (${coefficients.size})",
        ),
      )
    }
    val out = DoubleArray(signal.size)
    for (i in signal.indices) {
      val x = signal[i]
      if (!x.isFinite()) {
        return SpectralResult.Err(SpectralFailure.NonFiniteInput("Non-finite signal sample at index $i: $x"))
      }
      val y = MathTolerances.canonicalizeZero(x * coefficients[i])
      if (!y.isFinite()) {
        return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Windowed sample overflowed at index $i"))
      }
      out[i] = y
    }
    return SpectralResult.Ok(out)
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is WindowSpec) return false
    return type == other.type &&
      symmetry == other.symmetry &&
      sumWeights == other.sumWeights &&
      sumSquares == other.sumSquares &&
      coherentGain == other.coherentGain &&
      amplitudeCorrectionFactor == other.amplitudeCorrectionFactor &&
      enbwBins == other.enbwBins &&
      energyCorrectionFactor == other.energyCorrectionFactor &&
      coefficients.contentEquals(other.coefficients)
  }

  override fun hashCode(): Int {
    var result = type.hashCode()
    result = 31 * result + symmetry.hashCode()
    result = 31 * result + coefficients.contentHashCode()
    result = 31 * result + sumWeights.hashCode()
    result = 31 * result + sumSquares.hashCode()
    result = 31 * result + coherentGain.hashCode()
    result = 31 * result + amplitudeCorrectionFactor.hashCode()
    result = 31 * result + enbwBins.hashCode()
    result = 31 * result + energyCorrectionFactor.hashCode()
    return result
  }

  override fun toString(): String =
    "WindowSpec(type=$type, symmetry=$symmetry, size=$size, coherentGain=$coherentGain)"
}

/** Parseval energy-conservation verification summary using compensated summation. */
data class ParsevalReport(
  val timeEnergy: Double,
  val frequencyEnergy: Double,
  val absoluteDifference: Double,
  val relativeDifference: RatioValue,
  val normalization: FourierNormalization,
)

/**
 * Pure-Kotlin generator for standard spectral windows and exact window metrics.
 *
 * Special cases:
 * - `N = 1` always returns `[1.0]` with all metrics equal to `1.0`.
 * - `SYMMETRIC` `HANN` and `BLACKMAN` at `N = 2` produce exact `[0.0, 0.0]` with
 *   `coherentGain = 0.0` and `RatioValue.Undefined(ZERO_DENOMINATOR)` for ratio-based metrics.
 * - `BLACKMAN` uses the exact factored non-negative identity `(1 - c) * (0.34 - 0.16 * c)` to
 *   prevent binary64 endpoint rounding dust (`~ -1.39e-17`).
 */
object SpectralWindows {
  /** Maximum supported window length, aligned with [FourierTransform.MAX_FFT_SIZE]. */
  const val MAX_WINDOW_SIZE: Int = FourierTransform.MAX_FFT_SIZE

  /** Relative multiplier on machine epsilon guarding against unreliable near-zero weight sums. */
  const val RELIABLE_SUM_EPS_FACTOR: Double = 64.0

  fun generate(
    type: WindowType,
    length: Int,
    symmetry: WindowSymmetry = WindowSymmetry.PERIODIC,
  ): SpectralResult<WindowSpec> {
    if (length <= 0) {
      return SpectralResult.Err(SpectralFailure.InvalidInput("Window length must be >= 1, got $length"))
    }
    if (length > MAX_WINDOW_SIZE) {
      return SpectralResult.Err(
        SpectralFailure.LimitExceeded(
          requestedSize = length,
          limit = MAX_WINDOW_SIZE,
          detail = "Window length $length exceeds MAX_WINDOW_SIZE ($MAX_WINDOW_SIZE)",
        ),
      )
    }

    if (length == 1) {
      return SpectralResult.Ok(
        WindowSpec(
          type = type,
          symmetry = symmetry,
          coefficients = doubleArrayOf(1.0),
          sumWeights = 1.0,
          sumSquares = 1.0,
          coherentGain = 1.0,
          amplitudeCorrectionFactor = RatioValue.Defined(1.0),
          enbwBins = RatioValue.Defined(1.0),
          energyCorrectionFactor = RatioValue.Defined(1.0),
        ),
      )
    }

    val denom = if (symmetry == WindowSymmetry.SYMMETRIC) (length - 1).toDouble() else length.toDouble()
    val w = DoubleArray(length)
    var maxAbsW = 0.0
    for (n in 0 until length) {
      val theta = MathTolerances.TWO_PI * n.toDouble() / denom
      val value = when (type) {
        WindowType.RECTANGULAR -> 1.0
        WindowType.HANN -> 0.5 * (1.0 - cos(theta))
        WindowType.HAMMING -> 0.54 - 0.46 * cos(theta)
        WindowType.BLACKMAN -> {
          // Exact factored identity for 0.42 - 0.5*cos(θ) + 0.08*cos(2θ), guaranteed >= 0 and exact 0 at cos(θ) = 1.
          val c = cos(theta)
          (1.0 - c) * (0.34 - 0.16 * c)
        }
      }
      val clean = MathTolerances.canonicalizeZero(value)
      w[n] = clean
      val av = abs(clean)
      if (av > maxAbsW) maxAbsW = av
    }

    val sumAcc = NeumaierAccumulator()
    val sqAcc = NeumaierAccumulator()
    for (n in 0 until length) {
      val wn = w[n]
      if (!sumAcc.add(wn) || !sqAcc.add(wn * wn)) {
        return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Window metric accumulation overflowed"))
      }
    }
    val sumWeights = sumAcc.resultOrNull()
      ?: return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Window sum overflowed"))
    val sumSquares = sqAcc.resultOrNull()
      ?: return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Window sum-of-squares overflowed"))
    val nDouble = length.toDouble()
    val coherentGain = MathTolerances.canonicalizeZero(if (sumWeights == 0.0) 0.0 else sumWeights / nDouble)

    if (maxAbsW == 0.0) {
      val undef = RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
      return SpectralResult.Ok(
        WindowSpec(
          type = type,
          symmetry = symmetry,
          coefficients = w,
          sumWeights = 0.0,
          sumSquares = 0.0,
          coherentGain = 0.0,
          amplitudeCorrectionFactor = undef,
          enbwBins = undef,
          energyCorrectionFactor = undef,
        ),
      )
    }

    val scaledSumAcc = NeumaierAccumulator()
    val scaledSqAcc = NeumaierAccumulator()
    for (n in 0 until length) {
      val s = w[n] / maxAbsW
      if (!scaledSumAcc.add(s) || !scaledSqAcc.add(s * s)) {
        return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Scaled window accumulation overflowed"))
      }
    }
    val scaledSumW = scaledSumAcc.resultOrNull()
      ?: return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Scaled window sum overflowed"))
    val scaledSumSq = scaledSqAcc.resultOrNull()
      ?: return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Scaled window sum-of-squares overflowed"))

    val reliableTol = RELIABLE_SUM_EPS_FACTOR * MathTolerances.MACHINE_EPSILON_DOUBLE * nDouble
    val reliableSum = abs(scaledSumW) > reliableTol

    val acf: RatioValue = if (!reliableSum) {
      RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
    } else {
      val v = (nDouble / scaledSumW) / maxAbsW
      if (v.isFinite()) RatioValue.Defined(MathTolerances.canonicalizeZero(v))
      else RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }

    val enbw: RatioValue = if (!reliableSum) {
      RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
    } else {
      val v = nDouble * scaledSumSq / (scaledSumW * scaledSumW)
      if (v.isFinite()) RatioValue.Defined(MathTolerances.canonicalizeZero(v))
      else RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }

    val ecf: RatioValue = if (scaledSumSq == 0.0) {
      RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
    } else {
      val v = sqrt(nDouble / scaledSumSq) / maxAbsW
      if (v.isFinite()) RatioValue.Defined(MathTolerances.canonicalizeZero(v))
      else RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }

    return SpectralResult.Ok(
      WindowSpec(
        type = type,
        symmetry = symmetry,
        coefficients = w,
        sumWeights = sumWeights,
        sumSquares = sumSquares,
        coherentGain = coherentGain,
        amplitudeCorrectionFactor = acf,
        enbwBins = enbw,
        energyCorrectionFactor = ecf,
      ),
    )
  }
}

/**
 * Pure-Kotlin frequency-axis helpers, normalization-aware spectrum extractors, and Parseval
 * energy verification adhering strictly to the Stage 2B-12A/R1 contracts:
 * - Unshifted double-sided signed mapping places even-`N` Nyquist (`k = N / 2`) at `-fs / 2` Hz
 *   (`-π * fs` rad/s), matching NumPy `fftfreq` and `fftShift`.
 * - Single-sided axes always have length `floor(N / 2) + 1`, with unsigned positive `+fs / 2` at
 *   even-`N` Nyquist.
 * - [rawMagnitude] / [rawSquaredMagnitude] reflect transform normalization; [amplitudeSpectrum],
 *   [powerPerBinSpectrum], [powerSpectralDensity], and [phaseSpectrum] remove forward normalization
 *   first so results are invariant across all three [FourierNormalization] modes.
 * - Single-sided doubling applies strictly to bins `k in 1 until (N + 1) / 2`: DC (`k = 0`) and
 *   even-`N` Nyquist (`k = N / 2`) are never doubled. Power/PSD double by `2.0`, not `4.0`.
 */
object SpectralAnalysis {
  /** Signed DFT bin index matching NumPy `fftfreq` (`-N/2` at even-`N` Nyquist). */
  internal fun signedBinIndex(k: Int, length: Int): Int = if (k < (length + 1) / 2) k else k - length

  /** Unshifted signed frequency axis in Hz (`length` elements, `-fs / 2` at even-`N` Nyquist). */
  fun frequencyBinsHz(length: Int, sampleRateHz: Double): SpectralResult<DoubleArray> {
    validateAxisArgs(length, sampleRateHz)?.let { return SpectralResult.Err(it) }
    val df = sampleRateHz / length.toDouble()
    val out = DoubleArray(length)
    for (k in 0 until length) {
      val f = MathTolerances.canonicalizeZero(signedBinIndex(k, length).toDouble() * df)
      if (!f.isFinite()) {
        return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Frequency bin overflowed at index $k"))
      }
      out[k] = f
    }
    return SpectralResult.Ok(out)
  }

  /** Unshifted signed angular frequency axis in rad/s (`length` elements, `-π * fs` at even-`N` Nyquist). */
  fun angularFrequencyBinsRadS(length: Int, sampleRateHz: Double): SpectralResult<DoubleArray> {
    validateAxisArgs(length, sampleRateHz)?.let { return SpectralResult.Err(it) }
    val dOmega = MathTolerances.TWO_PI * (sampleRateHz / length.toDouble())
    if (!dOmega.isFinite()) {
      return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Angular frequency spacing overflowed"))
    }
    val out = DoubleArray(length)
    for (k in 0 until length) {
      val w = MathTolerances.canonicalizeZero(signedBinIndex(k, length).toDouble() * dOmega)
      if (!w.isFinite()) {
        return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Angular frequency overflowed at index $k"))
      }
      out[k] = w
    }
    return SpectralResult.Ok(out)
  }

  /** Unsigned single-sided frequency axis in Hz (`floor(N / 2) + 1` elements, `+fs / 2` at even-`N` Nyquist). */
  fun singleSidedFrequenciesHz(length: Int, sampleRateHz: Double): SpectralResult<DoubleArray> {
    validateAxisArgs(length, sampleRateHz)?.let { return SpectralResult.Err(it) }
    val df = sampleRateHz / length.toDouble()
    val count = length / 2 + 1
    val out = DoubleArray(count)
    for (k in 0 until count) {
      val f = MathTolerances.canonicalizeZero(k.toDouble() * df)
      if (!f.isFinite()) {
        return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Single-sided frequency overflowed at bin $k"))
      }
      out[k] = f
    }
    return SpectralResult.Ok(out)
  }

  /** Unsigned single-sided angular frequency axis in rad/s (`floor(N / 2) + 1` elements). */
  fun singleSidedAngularFrequenciesRadS(length: Int, sampleRateHz: Double): SpectralResult<DoubleArray> {
    validateAxisArgs(length, sampleRateHz)?.let { return SpectralResult.Err(it) }
    val dOmega = MathTolerances.TWO_PI * (sampleRateHz / length.toDouble())
    if (!dOmega.isFinite()) {
      return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Single-sided angular spacing overflowed"))
    }
    val count = length / 2 + 1
    val out = DoubleArray(count)
    for (k in 0 until count) {
      val w = MathTolerances.canonicalizeZero(k.toDouble() * dOmega)
      if (!w.isFinite()) {
        return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Single-sided angular freq overflowed at bin $k"))
      }
      out[k] = w
    }
    return SpectralResult.Ok(out)
  }

  /** Raw normalization-dependent FFT magnitude `|X[k]|` (overflow/underflow-safe via `hypot`). */
  fun rawMagnitude(spectrum: ComplexArray): SpectralResult<DoubleArray> {
    validateSpectrum(spectrum)?.let { return SpectralResult.Err(it) }
    val n = spectrum.size
    val out = DoubleArray(n)
    for (k in 0 until n) {
      val m = hypot(spectrum.realAt(k), spectrum.imagAt(k))
      if (!m.isFinite()) {
        return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Raw magnitude overflowed at bin $k"))
      }
      out[k] = m
    }
    return SpectralResult.Ok(out)
  }

  /** Raw normalization-dependent squared magnitude `|X[k]|²`. */
  fun rawSquaredMagnitude(spectrum: ComplexArray): SpectralResult<DoubleArray> {
    validateSpectrum(spectrum)?.let { return SpectralResult.Err(it) }
    val n = spectrum.size
    val out = DoubleArray(n)
    for (k in 0 until n) {
      val re = spectrum.realAt(k)
      val im = spectrum.imagAt(k)
      val sq = re * re + im * im
      if (!sq.isFinite()) {
        return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Raw squared magnitude overflowed at bin $k"))
      }
      out[k] = sq
    }
    return SpectralResult.Ok(out)
  }

  /**
   * Phase spectrum `arg(X[k])` in closed `[-π, +π]` radians (normalization-invariant since `s_f > 0`).
   * Near-zero magnitude bins reflect binary64 rounding noise without silent zero-threshold masking.
   */
  fun phaseSpectrum(
    spectrum: ComplexArray,
    singleSided: Boolean = false,
  ): SpectralResult<DoubleArray> {
    validateSpectrum(spectrum)?.let { return SpectralResult.Err(it) }
    val count = if (singleSided) spectrum.size / 2 + 1 else spectrum.size
    val out = DoubleArray(count)
    for (k in 0 until count) {
      out[k] = spectrum[k].arg()
    }
    return SpectralResult.Ok(out)
  }

  /**
   * Normalization-invariant peak amplitude spectrum (units `[x]`).
   *
   * - Uncorrected: `|X_raw[k]| / N`.
   * - With `applyCoherentGainCorrection = true`: `|X_raw[k]| / (N * coherentGain) = |X_raw[k]| / sumW`.
   *   Recovers peak amplitude **exact** only for coherent bin-centered tones free of conjugate or
   *   neighbor leakage (DC, complex exponentials, unwindowed real cosines, or `PERIODIC` cosine
   *   windows where `2 * k_0 mod N` lies outside the window's nonzero DFT support; Nyquist recovers
   *   `|A * cos(φ)|`). It is not exact for arbitrary off-bin or broadband signals.
   */
  fun amplitudeSpectrum(
    spectrum: ComplexArray,
    normalization: FourierNormalization,
    singleSided: Boolean = false,
    window: WindowSpec? = null,
    applyCoherentGainCorrection: Boolean = false,
  ): SpectralResult<DoubleArray> {
    validateSpectrum(spectrum)?.let { return SpectralResult.Err(it) }
    val n = spectrum.size
    if (window != null && window.size != n) {
      return SpectralResult.Err(
        SpectralFailure.DimensionMismatch("Window length (${window.size}) must equal spectrum length ($n)"),
      )
    }

    val denom = if (applyCoherentGainCorrection && window != null) {
      when (val acf = window.amplitudeCorrectionFactor) {
        is RatioValue.Undefined -> return SpectralResult.Err(
          SpectralFailure.UndefinedWindowCorrection(
            reason = acf.reason,
            detail = "Cannot apply coherent-gain correction for ${window.type}/${window.symmetry} N=$n (${acf.reason})",
          ),
        )
        is RatioValue.Defined -> {
          // |X_raw| / sumW = |X| / (s_f * sumW)
          when (normalization) {
            FourierNormalization.INVERSE_NORMALIZED -> window.sumWeights
            FourierNormalization.FORWARD_NORMALIZED -> window.coherentGain
            FourierNormalization.ORTHONORMAL -> sqrt(n.toDouble()) * window.coherentGain
          }
        }
      }
    } else {
      when (normalization) {
        FourierNormalization.INVERSE_NORMALIZED -> n.toDouble()
        FourierNormalization.FORWARD_NORMALIZED -> 1.0
        FourierNormalization.ORTHONORMAL -> sqrt(n.toDouble())
      }
    }
    if (!denom.isFinite() || denom <= 0.0) {
      return SpectralResult.Err(
        SpectralFailure.UndefinedWindowCorrection(
          reason = UndefinedRatioReason.ZERO_DENOMINATOR,
          detail = "Amplitude normalization denominator invalid: $denom",
        ),
      )
    }

    val count = if (singleSided) n / 2 + 1 else n
    val posEndExclusive = (n + 1) / 2
    val out = DoubleArray(count)
    for (k in 0 until count) {
      val doubleFactor = if (singleSided && k in 1 until posEndExclusive) 2.0 else 1.0
      val mag = hypot(spectrum.realAt(k), spectrum.imagAt(k))
      val amp = (mag / denom) * doubleFactor
      if (!amp.isFinite()) {
        return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Amplitude spectrum overflowed at bin $k"))
      }
      out[k] = MathTolerances.canonicalizeZero(amp)
    }
    return SpectralResult.Ok(out)
  }

  /**
   * Normalization-invariant energy-normalized **power per bin** spectrum (units `[x]²`).
   *
   * Double-sided: `P_2[k] = |X_raw[k]|² / (N * G2)`, where `G2 = window.sumSquares` (or `N` if
   * unwindowed). Sums to mean-square signal power (`∑ P_2 = (1/N) ∑ |x|²` when unwindowed).
   * Single-sided doubles interior bins `k in 1 until (N + 1) / 2` by `2.0` (not `4.0`).
   */
  fun powerPerBinSpectrum(
    spectrum: ComplexArray,
    normalization: FourierNormalization,
    singleSided: Boolean = false,
    window: WindowSpec? = null,
  ): SpectralResult<DoubleArray> {
    validateSpectrum(spectrum)?.let { return SpectralResult.Err(it) }
    val n = spectrum.size
    val g2 = resolveWindowEnergy(window, n)
      ?: return SpectralResult.Err(
        SpectralFailure.DimensionMismatch("Window length (${window?.size}) must equal spectrum length ($n)"),
      )
    if (window != null && window.energyCorrectionFactor is RatioValue.Undefined) {
      return SpectralResult.Err(
        SpectralFailure.UndefinedWindowCorrection(
          reason = window.energyCorrectionFactor.reason,
          detail = "Window energy sum G2 is undefined/zero for ${window.type}/${window.symmetry} N=$n",
        ),
      )
    }

    val sqrtN = sqrt(n.toDouble())
    val sqrtG2 = sqrt(g2)
    val magScale = when (normalization) {
      FourierNormalization.INVERSE_NORMALIZED -> 1.0 / (sqrtN * sqrtG2)
      FourierNormalization.FORWARD_NORMALIZED -> sqrtN / sqrtG2
      FourierNormalization.ORTHONORMAL -> 1.0 / sqrtG2
    }
    return computePowerArray(spectrum, n, singleSided, magScale, "Power-per-bin")
  }

  /**
   * Normalization-invariant **power spectral density (PSD)** (units `[x]² / Hz`).
   *
   * Double-sided: `PSD_2[k] = P_2[k] / Δf = |X_raw[k]|² / (fs * G2)`. Satisfies
   * `∑ PSD * Δf = ∑ P_2` and `PSD_1[k_0] * (enbwBins * Δf) = A² / 2` at a coherent tone peak.
   * Single-sided doubles interior bins `k in 1 until (N + 1) / 2` by `2.0` (not `4.0`).
   */
  fun powerSpectralDensity(
    spectrum: ComplexArray,
    sampleRateHz: Double,
    normalization: FourierNormalization,
    singleSided: Boolean = false,
    window: WindowSpec? = null,
  ): SpectralResult<DoubleArray> {
    validateSpectrum(spectrum)?.let { return SpectralResult.Err(it) }
    val n = spectrum.size
    validateAxisArgs(n, sampleRateHz)?.let { return SpectralResult.Err(it) }
    val g2 = resolveWindowEnergy(window, n)
      ?: return SpectralResult.Err(
        SpectralFailure.DimensionMismatch("Window length (${window?.size}) must equal spectrum length ($n)"),
      )
    if (window != null && window.energyCorrectionFactor is RatioValue.Undefined) {
      return SpectralResult.Err(
        SpectralFailure.UndefinedWindowCorrection(
          reason = window.energyCorrectionFactor.reason,
          detail = "Window energy sum G2 is undefined/zero for ${window.type}/${window.symmetry} N=$n",
        ),
      )
    }

    val sqrtFs = sqrt(sampleRateHz)
    val sqrtG2 = sqrt(g2)
    val magScale = when (normalization) {
      FourierNormalization.INVERSE_NORMALIZED -> 1.0 / (sqrtFs * sqrtG2)
      FourierNormalization.FORWARD_NORMALIZED -> n.toDouble() / (sqrtFs * sqrtG2)
      FourierNormalization.ORTHONORMAL -> sqrt(n.toDouble()) / (sqrtFs * sqrtG2)
    }
    return computePowerArray(spectrum, n, singleSided, magScale, "PSD")
  }

  /** Verifies Parseval's energy identity using overflow-safe scaled [NeumaierAccumulator] sums. */
  fun verifyParseval(
    timeSignal: ComplexArray,
    spectrum: ComplexArray,
    normalization: FourierNormalization,
  ): SpectralResult<ParsevalReport> {
    if (timeSignal.size <= 0 || spectrum.size <= 0) {
      return SpectralResult.Err(SpectralFailure.InvalidInput("Signals must not be empty"))
    }
    if (timeSignal.size != spectrum.size) {
      return SpectralResult.Err(
        SpectralFailure.DimensionMismatch(
          "Time signal length (${timeSignal.size}) must equal spectrum length (${spectrum.size})",
        ),
      )
    }
    validateSpectrum(timeSignal)?.let { return SpectralResult.Err(it) }
    validateSpectrum(spectrum)?.let { return SpectralResult.Err(it) }

    val n = timeSignal.size
    val timeEnergy = scaledEnergyOrNull(timeSignal, 1.0)
      ?: return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Time-domain energy overflowed"))
    val freqFactor = when (normalization) {
      FourierNormalization.INVERSE_NORMALIZED -> 1.0 / n.toDouble()
      FourierNormalization.FORWARD_NORMALIZED -> n.toDouble()
      FourierNormalization.ORTHONORMAL -> 1.0
    }
    val freqEnergy = scaledEnergyOrNull(spectrum, freqFactor)
      ?: return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Frequency-domain energy overflowed"))

    val absDiff = abs(freqEnergy - timeEnergy)
    if (!absDiff.isFinite()) {
      return SpectralResult.Err(SpectralFailure.NonFiniteOutput("Parseval energy difference overflowed"))
    }
    val relDiff: RatioValue = when {
      timeEnergy == 0.0 -> RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
      else -> {
        val r = absDiff / timeEnergy
        if (r.isFinite()) RatioValue.Defined(MathTolerances.canonicalizeZero(r))
        else RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
      }
    }
    return SpectralResult.Ok(
      ParsevalReport(
        timeEnergy = timeEnergy,
        frequencyEnergy = freqEnergy,
        absoluteDifference = MathTolerances.canonicalizeZero(absDiff),
        relativeDifference = relDiff,
        normalization = normalization,
      ),
    )
  }

  /** Convenience Parseval check for a real-valued time signal. */
  fun verifyParseval(
    timeSignal: DoubleArray,
    spectrum: ComplexArray,
    normalization: FourierNormalization,
  ): SpectralResult<ParsevalReport> = verifyParseval(ComplexArray.fromReal(timeSignal), spectrum, normalization)

  private fun computePowerArray(
    spectrum: ComplexArray,
    n: Int,
    singleSided: Boolean,
    magScale: Double,
    label: String,
  ): SpectralResult<DoubleArray> {
    if (!magScale.isFinite() || magScale <= 0.0) {
      return SpectralResult.Err(SpectralFailure.NonFiniteOutput("$label scale factor non-finite: $magScale"))
    }
    val count = if (singleSided) n / 2 + 1 else n
    val posEndExclusive = (n + 1) / 2
    val out = DoubleArray(count)
    for (k in 0 until count) {
      val doubleFactor = if (singleSided && k in 1 until posEndExclusive) 2.0 else 1.0
      val scaledMag = hypot(spectrum.realAt(k), spectrum.imagAt(k)) * magScale
      val p = (scaledMag * scaledMag) * doubleFactor
      if (!p.isFinite()) {
        return SpectralResult.Err(SpectralFailure.NonFiniteOutput("$label overflowed at bin $k"))
      }
      out[k] = MathTolerances.canonicalizeZero(p)
    }
    return SpectralResult.Ok(out)
  }

  private fun resolveWindowEnergy(window: WindowSpec?, length: Int): Double? {
    if (window == null) return length.toDouble()
    return if (window.size == length) window.sumSquares else null
  }

  private fun scaledEnergyOrNull(values: ComplexArray, factor: Double): Double? {
    var maxAbs = 0.0
    for (i in 0 until values.size) {
      val a = max(abs(values.realAt(i)), abs(values.imagAt(i)))
      if (a > maxAbs) maxAbs = a
    }
    if (maxAbs == 0.0) return 0.0
    val acc = NeumaierAccumulator()
    for (i in 0 until values.size) {
      val sr = values.realAt(i) / maxAbs
      val si = values.imagAt(i) / maxAbs
      if (!acc.add(sr * sr + si * si)) return null
    }
    val scaledSum = acc.resultOrNull() ?: return null
    val energy = (maxAbs * maxAbs) * factor * scaledSum
    return if (energy.isFinite()) MathTolerances.canonicalizeZero(energy) else null
  }

  private fun validateAxisArgs(length: Int, sampleRateHz: Double): SpectralFailure? {
    if (length <= 0) return SpectralFailure.InvalidInput("Length must be >= 1, got $length")
    if (length > FourierTransform.MAX_FFT_SIZE) {
      return SpectralFailure.LimitExceeded(
        requestedSize = length,
        limit = FourierTransform.MAX_FFT_SIZE,
        detail = "Length $length exceeds MAX_FFT_SIZE (${FourierTransform.MAX_FFT_SIZE})",
      )
    }
    if (!sampleRateHz.isFinite() || sampleRateHz <= 0.0) {
      return SpectralFailure.InvalidInput("sampleRateHz must be finite and > 0, got $sampleRateHz")
    }
    return null
  }

  private fun validateSpectrum(spectrum: ComplexArray): SpectralFailure? {
    if (spectrum.size <= 0) return SpectralFailure.InvalidInput("Spectrum must not be empty")
    for (i in 0 until spectrum.size) {
      val r = spectrum.realAt(i)
      val im = spectrum.imagAt(i)
      if (!r.isFinite() || !im.isFinite()) {
        return SpectralFailure.NonFiniteInput("Non-finite element at index $i: ($r, $im)")
      }
    }
    return null
  }
}
