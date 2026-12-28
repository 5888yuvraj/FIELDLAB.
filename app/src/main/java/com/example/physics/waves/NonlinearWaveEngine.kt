package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class NonlinearWaveParameters(
  val amplitudeU0: Double = 1.0,
  val nonlinearityBeta: Double = 1.2,
  val waveNumberK: Double = 1.0,
  /** Dimensionless evolution fraction `σ = t / t_b ∈ [0, 0.99]`. */
  val steepeningSigma: Double = 0.55,
) {
  init {
    require(amplitudeU0.isFinite() && amplitudeU0 > 0.0) { "u0 > 0" }
    require(nonlinearityBeta.isFinite() && nonlinearityBeta > 0.0) { "beta > 0" }
    require(waveNumberK.isFinite() && waveNumberK > 0.0) { "k > 0" }
    require(steepeningSigma.isFinite() && steepeningSigma in 0.0..0.99) { "sigma in [0, 0.99]" }
  }
}

data class NonlinearWaveAnalysis(
  val breakingTimeSeconds: Double,
  val currentTimeSeconds: Double,
  val steepeningSigma: Double,
  val maxForwardSlope: Double,
  val harmonic2Ratio: Double,
  val harmonic3Ratio: Double,
  val isNearShock: Boolean,
)

/**
 * Pure Kotlin/JVM physics engine for W67 — Nonlinear Wave Propagation (`W90`).
 *
 * Solves the inviscid Burgers equation `u_t + (c₀ + βu) u_x = 0` in the wave frame
 * via the exact implicit method of characteristics for `u(x, 0) = u₀ sin(k x)`:
 * `x = ξ + (σ / k) sin(k ξ)`, `u(x, t) = u₀ sin(k ξ)`, `σ = t / t_b`, `t_b = 1 / (β k u₀)`.
 */
class NonlinearWaveEngine {

  fun analyze(params: NonlinearWaveParameters): NonlinearWaveAnalysis {
    val tBreak = 1.0 / (params.nonlinearityBeta * params.waveNumberK * params.amplitudeU0)
    val sigma = params.steepeningSigma.coerceIn(0.0, 0.99)
    val tNow = sigma * tBreak
    // Maximum downward slope at zero-crossing grows as -k*u0 / (1 - sigma).
    val maxSlope = (params.waveNumberK * params.amplitudeU0) / (1.0 - sigma).coerceAtLeast(1e-3)

    val samples = sampleProfile(params, count = 128)
    val h1 = dftHarmonicMagnitude(samples, 1)
    val h2 = dftHarmonicMagnitude(samples, 2)
    val h3 = dftHarmonicMagnitude(samples, 3)

    return NonlinearWaveAnalysis(
      breakingTimeSeconds = tBreak,
      currentTimeSeconds = tNow,
      steepeningSigma = sigma,
      maxForwardSlope = maxSlope,
      harmonic2Ratio = if (h1 > 1e-6) h2 / h1 else 0.0,
      harmonic3Ratio = if (h1 > 1e-6) h3 / h1 else 0.0,
      isNearShock = sigma >= 0.85,
    )
  }

  /** Evaluates `u(x, t) / u₀` across `[0, 2π)` using Newton iteration on the characteristic equation. */
  fun sampleProfile(params: NonlinearWaveParameters, count: Int = 96): DoubleArray {
    val sigma = params.steepeningSigma.coerceIn(0.0, 0.99)
    val out = DoubleArray(count)
    for (i in 0 until count) {
      val phaseX = 2.0 * PI * i / count
      var xi = phaseX
      repeat(14) {
        val f = xi + sigma * sin(xi) - phaseX
        val df = (1.0 + sigma * cos(xi)).coerceAtLeast(0.01)
        xi -= f / df
      }
      out[i] = params.amplitudeU0 * sin(xi)
    }
    return out
  }

  private fun dftHarmonicMagnitude(samples: DoubleArray, k: Int): Double {
    val n = samples.size
    var re = 0.0
    var im = 0.0
    for (i in 0 until n) {
      val ang = 2.0 * PI * k * i / n
      re += samples[i] * cos(ang)
      im -= samples[i] * sin(ang)
    }
    return (2.0 / n) * sqrt(re * re + im * im)
  }
}
