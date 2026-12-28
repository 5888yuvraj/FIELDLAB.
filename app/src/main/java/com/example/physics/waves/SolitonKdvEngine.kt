package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/** Comparison modes for W69 (`W92`: Korteweg–de Vries Equation). */
enum class KdvRegime(val label: String, val shortLabel: String) {
  BALANCED_KDV("Balanced KdV (Soliton)", "KdV"),
  NONLINEAR_ONLY("Nonlinearity Only", "Steepen"),
  DISPERSION_ONLY("Dispersion Only", "Disperse"),
}

data class TwoSolitonParameters(
  /** Larger soliton wavenumber `k₁ > k₂ > 0`; amplitude `A₁ = 2 k₁²`, speed `c₁ = 4 k₁²`. */
  val k1: Double = 1.35,
  val k2: Double = 0.85,
  val timeSeconds: Double = 0.0,
) {
  init {
    require(k1.isFinite() && k1 > 0.2) { "k1 > 0.2" }
    require(k2.isFinite() && k2 > 0.2) { "k2 > 0.2" }
  }
}

data class TwoSolitonAnalysis(
  val amplitude1: Double,
  val amplitude2: Double,
  val speed1: Double,
  val speed2: Double,
  val width1: Double,
  val width2: Double,
  val interactionCoeffA12: Double,
  val phaseShift1: Double,
  val phaseShift2: Double,
)

data class KdvBalanceAnalysis(
  val regime: KdvRegime,
  val ursellNumber: Double,
  val massInvariantI1: Double,
  val momentumInvariantI2: Double,
  val dominantBalanceLabel: String,
)

/**
 * Pure Kotlin/JVM physics engine shared by W68 (`W91`: Solitons)
 * and W69 (`W92`: Korteweg–de Vries Equation).
 *
 * Uses the standard integrable KdV normalization:
 * `u_t + 6 u u_x + u_{xxx} = 0`
 * Exact 1-soliton: `u(x, t) = 2 k² sech²(k(x − 4 k² t))`.
 * Exact Hirota 2-soliton: `u(x, t) = 2 ∂²/∂x² ln τ(x, t)`.
 */
class SolitonKdvEngine {

  fun analyzeTwoSoliton(params: TwoSolitonParameters): TwoSolitonAnalysis {
    val k1 = maxOf(params.k1, params.k2 + 0.05)
    val k2 = minOf(params.k1, params.k2)
    val a1 = 2.0 * k1 * k1
    val a2 = 2.0 * k2 * k2
    val c1 = 4.0 * k1 * k1
    val c2 = 4.0 * k2 * k2
    val a12 = ((k1 - k2) / (k1 + k2)).let { it * it }.coerceAtLeast(1e-6)
    val shift1 = (1.0 / k1) * ln(1.0 / a12)
    val shift2 = -(1.0 / k2) * ln(1.0 / a12)
    return TwoSolitonAnalysis(
      amplitude1 = a1,
      amplitude2 = a2,
      speed1 = c1,
      speed2 = c2,
      width1 = 1.0 / k1,
      width2 = 1.0 / k2,
      interactionCoeffA12 = a12,
      phaseShift1 = shift1,
      phaseShift2 = shift2,
    )
  }

  /** Evaluates exact Hirota 2-soliton profile `u(x, t)` via central finite difference on `ln τ`. */
  fun sampleTwoSoliton(params: TwoSolitonParameters, xMin: Double = -10.0, xMax: Double = 10.0, count: Int = 128): DoubleArray {
    val k1 = maxOf(params.k1, params.k2 + 0.05)
    val k2 = minOf(params.k1, params.k2)
    val a12 = ((k1 - k2) / (k1 + k2)).let { it * it }.coerceAtLeast(1e-6)
    val h = 1e-3
    val t = params.timeSeconds
    val out = DoubleArray(count)
    for (i in 0 until count) {
      val x = xMin + (xMax - xMin) * i / (count - 1)
      val lm = logTau(x - h, t, k1, k2, a12)
      val l0 = logTau(x, t, k1, k2, a12)
      val lp = logTau(x + h, t, k1, k2, a12)
      out[i] = 2.0 * (lp - 2.0 * l0 + lm) / (h * h)
    }
    return out
  }

  private fun logTau(x: Double, t: Double, k1: Double, k2: Double, a12: Double): Double {
    // Center collision at t = 0 around x = 0.
    val e1 = (2.0 * k1 * (x - 4.0 * k1 * k1 * t)).coerceIn(-60.0, 60.0)
    val e2 = (2.0 * k2 * (x - 4.0 * k2 * k2 * t)).coerceIn(-60.0, 60.0)
    val terms = doubleArrayOf(0.0, e1, e2, e1 + e2 + ln(a12))
    val m = terms.max()
    var sum = 0.0
    terms.forEach { sum += exp(it - m) }
    return m + ln(sum)
  }

  /** Computes shallow-water KdV comparison profile and conserved quantities (`W92`). */
  fun sampleKdvRegime(
    regime: KdvRegime,
    amplitude: Double,
    width: Double,
    timeSeconds: Double,
    count: Int = 128,
  ): Pair<DoubleArray, KdvBalanceAnalysis> {
    val xMin = -14.0
    val xMax = 14.0
    val dx = (xMax - xMin) / (count - 1)
    val out = DoubleArray(count)
    val kSol = sqrt((amplitude / 2.0).coerceAtLeast(0.1))
    val cSol = 4.0 * kSol * kSol

    for (i in 0 until count) {
      val x = xMin + dx * i
      out[i] = when (regime) {
        KdvRegime.BALANCED_KDV -> {
          val arg = (kSol * (x - cSol * timeSeconds * 0.35) / width.coerceAtLeast(0.6)).coerceIn(-25.0, 25.0)
          val ch = cosh(arg)
          amplitude / (ch * ch)
        }
        KdvRegime.NONLINEAR_ONLY -> {
          // Steepened asymmetric wave (Burgers-style shear shift)
          val shift = timeSeconds * amplitude * 0.6
          var xi = x
          repeat(8) {
            val u0 = amplitude * exp(-((xi / (width * 1.4)).let { it * it }))
            val f = xi + shift * u0 - x
            val df = (1.0 - 2.0 * shift * xi / ((width * 1.4).let { it * it }) * u0).coerceAtLeast(0.12)
            xi -= f / df
          }
          amplitude * exp(-((xi / (width * 1.4)).let { it * it }))
        }
        KdvRegime.DISPERSION_ONLY -> {
          // Wave packet with trailing dispersive Airy-like oscillation tail
          val trail = x + timeSeconds * 2.2
          val env = exp(-(((x - timeSeconds * 0.4) / (width * (1.2 + timeSeconds * 0.55))).let { it * it }))
          val osc = if (x < timeSeconds * 0.6) cos(1.9 * trail * trail / 6.0) else 1.0
          val normAmp = amplitude / sqrt(1.0 + timeSeconds * 0.55)
          normAmp * env * (0.45 + 0.55 * osc)
        }
      }
    }

    var i1 = 0.0
    var i2 = 0.0
    out.forEach { u ->
      i1 += u * dx
      i2 += u * u * dx
    }

    val ursell = amplitude * width * width // depth normalized to h = 1
    val label = when {
      ursell < 0.6 -> "Dispersion-dominated (Airy spreading)"
      ursell > 1.8 -> "Nonlinearity-dominated (steepening)"
      else -> "Balanced KdV regime (solitons form)"
    }
    return out to KdvBalanceAnalysis(
      regime = regime,
      ursellNumber = ursell,
      massInvariantI1 = i1,
      momentumInvariantI2 = i2,
      dominantBalanceLabel = label,
    )
  }
}
