package com.example.physics.math

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Explicit discrete Fourier transform exponent sign convention.
 *
 * - [FORWARD] uses `exp(-i * 2π * k * n / N)`, aligning with
 *   [HarmonicConvention.ENGINEERING_E_PLUS_J_OMEGA_T] (`x(t) = Re{ X * e^{+j ω t} }`).
 * - [INVERSE] uses `exp(+i * 2π * k * n / N)`.
 */
enum class FourierDirection(val sign: Int) {
  FORWARD(sign = -1),
  INVERSE(sign = 1),
}

/**
 * Normalization convention for the forward/inverse DFT pair.
 *
 * In every mode, `s_forward(N) * s_inverse(N) = 1 / N`.
 */
enum class FourierNormalization {
  /** Forward scale `1`, inverse scale `1 / N` (standard NumPy/FFTW/engineering default). */
  INVERSE_NORMALIZED,

  /** Forward scale `1 / N`, inverse scale `1` (Fourier-series coefficient scaling). */
  FORWARD_NORMALIZED,

  /** Forward and inverse both scale by `1 / sqrt(N)` (unitary/orthonormal transform). */
  ORTHONORMAL,
  ;

  /** Returns the multiplicative scale factor applied to a length-[length] transform in [direction]. */
  fun scaleFactor(length: Int, direction: FourierDirection): Double {
    require(length >= 1) { "Transform length must be >= 1, got $length" }
    return when (this) {
      INVERSE_NORMALIZED -> if (direction == FourierDirection.FORWARD) 1.0 else 1.0 / length.toDouble()
      FORWARD_NORMALIZED -> if (direction == FourierDirection.FORWARD) 1.0 / length.toDouble() else 1.0
      ORTHONORMAL -> 1.0 / sqrt(length.toDouble())
    }
  }
}

/** Typed failure taxonomy for discrete Fourier transforms. */
sealed interface FourierFailure {
  data class InvalidInput(val detail: String) : FourierFailure
  data class DimensionMismatch(val detail: String) : FourierFailure
  data class AliasedBuffer(val detail: String) : FourierFailure
  data class NonFiniteInput(val detail: String) : FourierFailure
  data class NonFiniteOutput(val detail: String) : FourierFailure
  data class LimitExceeded(
    val requestedSize: Int,
    val limit: Int,
    val detail: String,
  ) : FourierFailure
}

/** Result wrapper returned by checked [FourierTransform] operations. */
sealed interface FourierResult<out T> {
  data class Ok<T>(val value: T) : FourierResult<T>
  data class Err(val failure: FourierFailure) : FourierResult<Nothing>
}

/**
 * Pure-Kotlin, strictly offline discrete Fourier transform foundation supporting:
 * - Reference `O(N²)` direct DFT with [NeumaierAccumulator] compensated summation.
 * - Iterative in-place radix-2 Cooley–Tukey FFT with bit reversal and direct-angle twiddles.
 * - Bluestein chirp-Z FFT for arbitrary non-power-of-two lengths above [DIRECT_DFT_THRESHOLD],
 *   using overflow-safe `Long` modular phase reduction.
 * - Real-input convenience wrapper and even/odd `fftShift`/`ifftShift`.
 *
 * Zero Android, Compose, coroutine, or network dependencies. Reuses [ComplexArray] and
 * [NeumaierAccumulator] directly without duplication.
 */
object FourierTransform {
  /** Maximum length accepted by the `O(N²)` reference [dft]. */
  const val MAX_DIRECT_DFT_SIZE: Int = 4096

  /** Maximum length accepted by radix-2 [fft], [fftInPlace], and [realFft]. */
  const val MAX_FFT_SIZE: Int = 1 shl 20

  /** Maximum non-power-of-two length accepted by Bluestein (ensures padded size `<= MAX_FFT_SIZE`). */
  const val MAX_BLUESTEIN_SIZE: Int = 1 shl 19

  /** Non-power-of-two lengths at or below this threshold use the compensated direct DFT core. */
  const val DIRECT_DFT_THRESHOLD: Int = 32

  /**
   * Computes the reference `O(N²)` direct DFT using [NeumaierAccumulator] compensated summation
   * and exact `Long` modular angle reduction.
   */
  fun dft(
    input: ComplexArray,
    direction: FourierDirection = FourierDirection.FORWARD,
    normalization: FourierNormalization = FourierNormalization.INVERSE_NORMALIZED,
  ): FourierResult<ComplexArray> {
    val n = input.size
    if (n <= 0) {
      return FourierResult.Err(FourierFailure.InvalidInput("Input must not be empty"))
    }
    if (n > MAX_DIRECT_DFT_SIZE) {
      return FourierResult.Err(
        FourierFailure.LimitExceeded(
          requestedSize = n,
          limit = MAX_DIRECT_DFT_SIZE,
          detail = "Direct DFT length $n exceeds MAX_DIRECT_DFT_SIZE ($MAX_DIRECT_DFT_SIZE)",
        ),
      )
    }
    val inRe = input.copyReal()
    val inIm = input.copyImag()
    validateAllFinite(inRe, inIm)?.let { return FourierResult.Err(it) }

    val outRe = DoubleArray(n)
    val outIm = DoubleArray(n)
    val scale = normalization.scaleFactor(n, direction)
    directDftCore(inRe, inIm, outRe, outIm, direction.sign, scale)?.let { return FourierResult.Err(it) }
    return FourierResult.Ok(ComplexArray.fromOwned(outRe, outIm))
  }

  /**
   * Computes the FFT of [input] using radix-2 Cooley–Tukey for power-of-two lengths, compensated
   * direct DFT for non-power-of-two lengths `<= DIRECT_DFT_THRESHOLD`, and Bluestein chirp-Z for
   * larger non-power-of-two lengths up to [MAX_BLUESTEIN_SIZE].
   */
  fun fft(
    input: ComplexArray,
    direction: FourierDirection = FourierDirection.FORWARD,
    normalization: FourierNormalization = FourierNormalization.INVERSE_NORMALIZED,
  ): FourierResult<ComplexArray> {
    val n = input.size
    validateFftLength(n)?.let { return FourierResult.Err(it) }

    val re = input.copyReal()
    val im = input.copyImag()
    validateAllFinite(re, im)?.let { return FourierResult.Err(it) }

    val scale = normalization.scaleFactor(n, direction)
    transformInPlaceCore(re, im, direction.sign, scale)?.let { return FourierResult.Err(it) }
    return FourierResult.Ok(ComplexArray.fromOwned(re, im))
  }

  /**
   * Transforms caller-owned split arrays [re] and [im] in place.
   *
   * **Failure & mutation guarantee:**
   * - Validation failures (`InvalidInput`, `DimensionMismatch`, `AliasedBuffer`, `LimitExceeded`,
   *   `NonFiniteInput`) occur strictly before any write: caller arrays are **guaranteed unmodified**.
   * - `NonFiniteOutput` during Bluestein or small non-power-of-two (`N <= 32`) paths also leaves
   *   caller arrays **unmodified**, because computation writes back only after validating scratch
   *   output.
   * - `NonFiniteOutput` during power-of-two radix-2 execution may leave caller arrays **partially
   *   modified**, because butterflies execute directly in place without an `O(N)` backup copy.
   *   The method never silently returns [FourierResult.Ok] with non-finite output.
   */
  fun fftInPlace(
    re: DoubleArray,
    im: DoubleArray,
    direction: FourierDirection = FourierDirection.FORWARD,
    normalization: FourierNormalization = FourierNormalization.INVERSE_NORMALIZED,
  ): FourierResult<Unit> {
    if (re === im) {
      return FourierResult.Err(
        FourierFailure.AliasedBuffer("Real and imaginary arrays must be distinct instances"),
      )
    }
    if (re.size != im.size) {
      return FourierResult.Err(
        FourierFailure.DimensionMismatch(
          "Real length (${re.size}) must equal imaginary length (${im.size})",
        ),
      )
    }
    val n = re.size
    validateFftLength(n)?.let { return FourierResult.Err(it) }
    validateAllFinite(re, im)?.let { return FourierResult.Err(it) }

    val scale = normalization.scaleFactor(n, direction)
    transformInPlaceCore(re, im, direction.sign, scale)?.let { return FourierResult.Err(it) }
    return FourierResult.Ok(Unit)
  }

  /**
   * Convenience forward FFT for a real-valued input sequence.
   *
   * Returns the full length-`N` complex spectrum obeying Hermitian symmetry `X[N - k] = conj(X[k])`
   * with real DC (`k = 0`) and even-`N` Nyquist (`k = N / 2`) bins. Specialized packed `N/2` real
   * FFT kernels are intentionally deferred in v1.
   */
  fun realFft(
    realInput: DoubleArray,
    normalization: FourierNormalization = FourierNormalization.INVERSE_NORMALIZED,
  ): FourierResult<ComplexArray> {
    val n = realInput.size
    validateFftLength(n)?.let { return FourierResult.Err(it) }
    for (i in 0 until n) {
      val v = realInput[i]
      if (!v.isFinite()) {
        return FourierResult.Err(
          FourierFailure.NonFiniteInput("Non-finite real sample at index $i: $v"),
        )
      }
    }
    val re = realInput.copyOf()
    val im = DoubleArray(n)
    val scale = normalization.scaleFactor(n, FourierDirection.FORWARD)
    transformInPlaceCore(re, im, FourierDirection.FORWARD.sign, scale)?.let { return FourierResult.Err(it) }
    return FourierResult.Ok(ComplexArray.fromOwned(re, im))
  }

  /** Shifts zero-frequency bin `k = 0` to the center index `floor(N / 2)` (matches NumPy `fftshift`). */
  fun fftShift(input: ComplexArray): ComplexArray {
    val n = input.size
    if (n <= 1) return input.copy()
    val outRe = DoubleArray(n)
    val outIm = DoubleArray(n)
    val shift = n / 2
    for (k in 0 until n) {
      val dst = (k + shift) % n
      outRe[dst] = input.realAt(k)
      outIm[dst] = input.imagAt(k)
    }
    return ComplexArray.fromOwned(outRe, outIm)
  }

  /** Inverse of [fftShift], restoring zero-frequency bin to `k = 0` for both even and odd lengths. */
  fun ifftShift(input: ComplexArray): ComplexArray {
    val n = input.size
    if (n <= 1) return input.copy()
    val outRe = DoubleArray(n)
    val outIm = DoubleArray(n)
    val shift = (n + 1) / 2
    for (k in 0 until n) {
      val dst = (k + shift) % n
      outRe[dst] = input.realAt(k)
      outIm[dst] = input.imagAt(k)
    }
    return ComplexArray.fromOwned(outRe, outIm)
  }

  /** Shifts zero-frequency bin `k = 0` to the center index `floor(N / 2)` on a defensive copy. */
  fun fftShift(input: DoubleArray): DoubleArray {
    val n = input.size
    if (n <= 1) return input.copyOf()
    val out = DoubleArray(n)
    val shift = n / 2
    for (k in 0 until n) {
      out[(k + shift) % n] = input[k]
    }
    return out
  }

  /** Inverse of [fftShift] for [DoubleArray], returning a defensive copy. */
  fun ifftShift(input: DoubleArray): DoubleArray {
    val n = input.size
    if (n <= 1) return input.copyOf()
    val out = DoubleArray(n)
    val shift = (n + 1) / 2
    for (k in 0 until n) {
      out[(k + shift) % n] = input[k]
    }
    return out
  }

  private fun validateFftLength(n: Int): FourierFailure? {
    if (n <= 0) return FourierFailure.InvalidInput("Input must not be empty")
    if (n > MAX_FFT_SIZE) {
      return FourierFailure.LimitExceeded(
        requestedSize = n,
        limit = MAX_FFT_SIZE,
        detail = "FFT length $n exceeds MAX_FFT_SIZE ($MAX_FFT_SIZE)",
      )
    }
    if (!isPowerOfTwo(n) && n > MAX_BLUESTEIN_SIZE) {
      return FourierFailure.LimitExceeded(
        requestedSize = n,
        limit = MAX_BLUESTEIN_SIZE,
        detail = "Non-power-of-two FFT length $n exceeds MAX_BLUESTEIN_SIZE ($MAX_BLUESTEIN_SIZE)",
      )
    }
    return null
  }

  private fun validateAllFinite(re: DoubleArray, im: DoubleArray): FourierFailure? {
    for (i in re.indices) {
      val r = re[i]
      val v = im[i]
      if (!r.isFinite() || !v.isFinite()) {
        return FourierFailure.NonFiniteInput("Non-finite sample at index $i: ($r, $v)")
      }
    }
    return null
  }

  private fun transformInPlaceCore(
    re: DoubleArray,
    im: DoubleArray,
    sign: Int,
    scale: Double,
  ): FourierFailure? {
    val n = re.size
    if (n == 1) {
      val sr = MathTolerances.canonicalizeZero(re[0] * scale)
      val si = MathTolerances.canonicalizeZero(im[0] * scale)
      if (!sr.isFinite() || !si.isFinite()) {
        return FourierFailure.NonFiniteOutput("Output overflowed at index 0")
      }
      re[0] = sr
      im[0] = si
      return null
    }
    if (isPowerOfTwo(n)) {
      radix2InPlace(re, im, sign)?.let { return it }
      if (scale != 1.0) {
        for (i in 0 until n) {
          val sr = MathTolerances.canonicalizeZero(re[i] * scale)
          val si = MathTolerances.canonicalizeZero(im[i] * scale)
          if (!sr.isFinite() || !si.isFinite()) {
            return FourierFailure.NonFiniteOutput("Scaled FFT output non-finite at index $i")
          }
          re[i] = sr
          im[i] = si
        }
      } else {
        for (i in 0 until n) {
          re[i] = MathTolerances.canonicalizeZero(re[i])
          im[i] = MathTolerances.canonicalizeZero(im[i])
        }
      }
      return null
    }
    if (n <= DIRECT_DFT_THRESHOLD) {
      val outRe = DoubleArray(n)
      val outIm = DoubleArray(n)
      directDftCore(re, im, outRe, outIm, sign, scale)?.let { return it }
      outRe.copyInto(re)
      outIm.copyInto(im)
      return null
    }
    return bluesteinInPlace(re, im, sign, scale)
  }

  private fun directDftCore(
    inRe: DoubleArray,
    inIm: DoubleArray,
    outRe: DoubleArray,
    outIm: DoubleArray,
    sign: Int,
    scale: Double,
  ): FourierFailure? {
    val n = inRe.size
    val nLong = n.toLong()
    val signTwoPiOverN = sign.toDouble() * MathTolerances.TWO_PI / n.toDouble()
    for (k in 0 until n) {
      val accRe = NeumaierAccumulator()
      val accIm = NeumaierAccumulator()
      val kLong = k.toLong()
      for (t in 0 until n) {
        val idx = ((kLong * t.toLong()) % nLong).toInt()
        val angle = signTwoPiOverN * idx.toDouble()
        val wr = cos(angle)
        val wi = sin(angle)
        val xr = inRe[t]
        val xi = inIm[t]
        val tr = xr * wr - xi * wi
        val ti = xr * wi + xi * wr
        if (!accRe.add(tr) || !accIm.add(ti)) {
          return FourierFailure.NonFiniteOutput("Direct DFT accumulation overflowed at bin $k")
        }
      }
      val sumRe = accRe.resultOrNull()
        ?: return FourierFailure.NonFiniteOutput("Direct DFT real sum overflowed at bin $k")
      val sumIm = accIm.resultOrNull()
        ?: return FourierFailure.NonFiniteOutput("Direct DFT imag sum overflowed at bin $k")
      val vr = MathTolerances.canonicalizeZero(sumRe * scale)
      val vi = MathTolerances.canonicalizeZero(sumIm * scale)
      if (!vr.isFinite() || !vi.isFinite()) {
        return FourierFailure.NonFiniteOutput("Direct DFT scaled output non-finite at bin $k")
      }
      outRe[k] = vr
      outIm[k] = vi
    }
    return null
  }

  private fun radix2InPlace(re: DoubleArray, im: DoubleArray, sign: Int): FourierFailure? {
    val n = re.size
    // Bit-reversal permutation.
    var j = 0
    for (i in 1 until n) {
      var bit = n shr 1
      while ((j and bit) != 0) {
        j = j xor bit
        bit = bit shr 1
      }
      j = j xor bit
      if (i < j) {
        val tr = re[i]
        re[i] = re[j]
        re[j] = tr
        val ti = im[i]
        im[i] = im[j]
        im[j] = ti
      }
    }

    // Iterative Cooley–Tukey DIT stages with direct per-angle cos/sin twiddles.
    val signTwoPi = sign.toDouble() * MathTolerances.TWO_PI
    var len = 2
    while (len <= n) {
      val halfLen = len shr 1
      val angleStep = signTwoPi / len.toDouble()
      for (k in 0 until halfLen) {
        val angle = angleStep * k.toDouble()
        val wr = cos(angle)
        val wi = sin(angle)
        var start = k
        while (start < n) {
          val partner = start + halfLen
          val pr = re[partner]
          val pi = im[partner]
          val tr = wr * pr - wi * pi
          val ti = wr * pi + wi * pr
          val ur = re[start]
          val ui = im[start]
          val topR = ur + tr
          val topI = ui + ti
          val botR = ur - tr
          val botI = ui - ti
          if (!topR.isFinite() || !topI.isFinite() || !botR.isFinite() || !botI.isFinite()) {
            return FourierFailure.NonFiniteOutput(
              "Radix-2 FFT overflowed at stage len=$len, index=$start",
            )
          }
          re[start] = topR
          im[start] = topI
          re[partner] = botR
          im[partner] = botI
          start += len
        }
      }
      len = len shl 1
    }
    return null
  }

  private fun bluesteinInPlace(
    re: DoubleArray,
    im: DoubleArray,
    sign: Int,
    scale: Double,
  ): FourierFailure? {
    val n = re.size
    val m = nextPowerOfTwo(2L * n.toLong() - 1L)
    val chirpRe = DoubleArray(n)
    val chirpIm = DoubleArray(n)
    val twoN = 2L * n.toLong()
    val signPiOverN = sign.toDouble() * PI / n.toDouble()
    for (k in 0 until n) {
      val rem = (k.toLong() * k.toLong()) % twoN
      val angle = signPiOverN * rem.toDouble()
      chirpRe[k] = cos(angle)
      chirpIm[k] = sin(angle)
    }

    val aRe = DoubleArray(m)
    val aIm = DoubleArray(m)
    val bRe = DoubleArray(m)
    val bIm = DoubleArray(m)

    for (k in 0 until n) {
      val xr = re[k]
      val xi = im[k]
      val cr = chirpRe[k]
      val ci = chirpIm[k]
      val pr = xr * cr - xi * ci
      val pi = xr * ci + xi * cr
      if (!pr.isFinite() || !pi.isFinite()) {
        return FourierFailure.NonFiniteOutput("Bluestein pre-chirp overflowed at index $k")
      }
      aRe[k] = pr
      aIm[k] = pi
    }

    bRe[0] = chirpRe[0]
    bIm[0] = -chirpIm[0]
    for (k in 1 until n) {
      val cr = chirpRe[k]
      val ci = -chirpIm[k]
      bRe[k] = cr
      bIm[k] = ci
      bRe[m - k] = cr
      bIm[m - k] = ci
    }

    radix2InPlace(aRe, aIm, sign = -1)?.let { return it }
    radix2InPlace(bRe, bIm, sign = -1)?.let { return it }

    for (i in 0 until m) {
      val ar = aRe[i]
      val ai = aIm[i]
      val br = bRe[i]
      val bi = bIm[i]
      val pr = ar * br - ai * bi
      val pi = ar * bi + ai * br
      if (!pr.isFinite() || !pi.isFinite()) {
        return FourierFailure.NonFiniteOutput("Bluestein convolution multiply overflowed at index $i")
      }
      aRe[i] = pr
      aIm[i] = pi
    }

    radix2InPlace(aRe, aIm, sign = 1)?.let { return it }

    val outRe = DoubleArray(n)
    val outIm = DoubleArray(n)
    val combinedScale = scale / m.toDouble()
    for (k in 0 until n) {
      val ar = aRe[k] * combinedScale
      val ai = aIm[k] * combinedScale
      val cr = chirpRe[k]
      val ci = chirpIm[k]
      val vr = MathTolerances.canonicalizeZero(ar * cr - ai * ci)
      val vi = MathTolerances.canonicalizeZero(ar * ci + ai * cr)
      if (!vr.isFinite() || !vi.isFinite()) {
        return FourierFailure.NonFiniteOutput("Bluestein output overflowed at index $k")
      }
      outRe[k] = vr
      outIm[k] = vi
    }

    // Write back only after all outputs are validated finite.
    outRe.copyInto(re)
    outIm.copyInto(im)
    return null
  }

  private fun isPowerOfTwo(n: Int): Boolean = n > 0 && (n and (n - 1)) == 0

  private fun nextPowerOfTwo(value: Long): Int {
    require(value in 1L..MAX_FFT_SIZE.toLong()) {
      "Padded Bluestein size target $value out of range [1, $MAX_FFT_SIZE]"
    }
    var p = 1L
    while (p < value) p = p shl 1
    return p.toInt()
  }
}
