package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Classic periodic waveforms for W65 (`W88`: Fourier Analysis of Waves). */
enum class FourierWaveform(
  val label: String,
  val hasDiscontinuity: Boolean,
  val decayLawLabel: String,
) {
  SQUARE("Square", true, "Odd harmonics · 1/n"),
  SAWTOOTH("Sawtooth", true, "All harmonics · 1/n"),
  TRIANGLE("Triangle", false, "Odd harmonics · 1/n²"),
  HALF_RECTIFIED("Half-Sine", false, "DC + even · 1/(n²−1)"),
  PULSE_TRAIN("Pulse (25%)", true, "sinc(n·d) envelope"),
}

data class FourierHarmonic(
  val n: Int,
  val an: Double,
  val bn: Double,
  val magnitude: Double,
)

data class FourierAnalysisResult(
  val waveform: FourierWaveform,
  val termCount: Int,
  val a0Half: Double,
  val harmonics: List<FourierHarmonic>,
  val rmsError: Double,
  /** Peak overshoot percentage relative to target peak near jump discontinuities. */
  val peakOvershootPercent: Double,
)

/**
 * Pure Kotlin/JVM physics engine for W65 — Fourier Analysis of Waves (`W88`).
 *
 * Computes analytical Fourier series over `[−π, π]`:
 * `f(x) ≈ a₀/2 + Σ_{n=1..N} [aₙ cos(nx) + bₙ sin(nx)]`
 */
class FourierAnalysisEngine {

  fun targetSample(waveform: FourierWaveform, xRad: Double): Double {
    val w = wrapMinusPiToPi(xRad)
    return when (waveform) {
      FourierWaveform.SQUARE -> if (w >= 0.0) 1.0 else -1.0
      FourierWaveform.SAWTOOTH -> w / PI
      FourierWaveform.TRIANGLE -> 1.0 - (2.0 / PI) * abs(w)
      FourierWaveform.HALF_RECTIFIED -> if (w >= 0.0) sin(w) else 0.0
      FourierWaveform.PULSE_TRAIN -> if (abs(w) <= PI * 0.25) 1.0 else 0.0
    }
  }

  fun analyze(waveform: FourierWaveform, termCount: Int): FourierAnalysisResult {
    val nMax = termCount.coerceIn(1, 25)
    val a0Half = when (waveform) {
      FourierWaveform.SQUARE, FourierWaveform.SAWTOOTH, FourierWaveform.TRIANGLE -> 0.0
      FourierWaveform.HALF_RECTIFIED -> 1.0 / PI
      FourierWaveform.PULSE_TRAIN -> 0.25
    }

    val harmonics = (1..nMax).map { n ->
      val (an, bn) = coefficients(waveform, n)
      FourierHarmonic(n = n, an = an, bn = bn, magnitude = sqrt(an * an + bn * bn))
    }

    val grid = 256
    var sqErr = 0.0
    var maxTarget = 0.0
    var maxApprox = 0.0
    for (i in 0 until grid) {
      val x = -PI + 2.0 * PI * i / grid
      val t = targetSample(waveform, x)
      val s = evalSeries(a0Half, harmonics, x)
      val d = s - t
      sqErr += d * d
      maxTarget = max(maxTarget, abs(t))
      maxApprox = max(maxApprox, abs(s))
    }
    val rms = sqrt(sqErr / grid)
    val overshoot = if (waveform.hasDiscontinuity && maxTarget > 1e-6) {
      val fullJump = if (waveform == FourierWaveform.PULSE_TRAIN) 1.0 else 2.0
      val peakExcursion = (maxApprox - maxTarget).coerceAtLeast(0.0)
      (peakExcursion / fullJump) * 100.0
    } else {
      0.0
    }

    return FourierAnalysisResult(
      waveform = waveform,
      termCount = nMax,
      a0Half = a0Half,
      harmonics = harmonics,
      rmsError = rms,
      peakOvershootPercent = overshoot,
    )
  }

  fun evalSeries(a0Half: Double, harmonics: List<FourierHarmonic>, xRad: Double): Double {
    var sum = a0Half
    harmonics.forEach { h ->
      sum += h.an * cos(h.n * xRad) + h.bn * sin(h.n * xRad)
    }
    return sum
  }

  private fun coefficients(waveform: FourierWaveform, n: Int): Pair<Double, Double> {
    return when (waveform) {
      FourierWaveform.SQUARE -> 0.0 to (if (n % 2 == 1) 4.0 / (n * PI) else 0.0)
      FourierWaveform.SAWTOOTH -> {
        val sign = if (n % 2 == 1) 1.0 else -1.0
        0.0 to (2.0 * sign / (n * PI))
      }
      FourierWaveform.TRIANGLE -> {
        val an = if (n % 2 == 1) 8.0 / (PI * PI * n * n) else 0.0
        an to 0.0
      }
      FourierWaveform.HALF_RECTIFIED -> {
        val an = when {
          n == 1 -> 0.0
          n % 2 == 0 -> -2.0 / (PI * (n * n - 1.0))
          else -> 0.0
        }
        val bn = if (n == 1) 0.5 else 0.0
        an to bn
      }
      FourierWaveform.PULSE_TRAIN -> {
        val an = (2.0 / (n * PI)) * sin(n * PI * 0.25)
        an to 0.0
      }
    }
  }

  private fun wrapMinusPiToPi(x: Double): Double {
    var r = (x + PI) % (2.0 * PI)
    if (r < 0.0) r += 2.0 * PI
    return r - PI
  }
}
