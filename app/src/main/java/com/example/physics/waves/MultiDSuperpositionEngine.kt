package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** 2D superposition regimes for W66 (`W89`: Wave Superposition in Multiple Dimensions). */
enum class MultiDModeKind(val label: String, val shortLabel: String) {
  OBLIQUE_PLANES("Two Oblique Plane Waves", "Plane Waves"),
  MEMBRANE_MODE("2D Membrane Mode (m, n)", "Membrane"),
  CHLADNI_MIX("Chladni Degenerate Mix", "Chladni"),
  THREE_SOURCES("Three Coherent Sources", "3 Sources"),
}

data class MultiDSuperpositionParameters(
  val kind: MultiDModeKind = MultiDModeKind.OBLIQUE_PLANES,
  val crossingAngleDeg: Double = 45.0,
  val modeM: Int = 2,
  val modeN: Int = 3,
  val waveNumber: Double = 3.0,
) {
  init {
    require(crossingAngleDeg.isFinite() && crossingAngleDeg in 5.0..175.0) { "angle out of range" }
    require(modeM in 1..6 && modeN in 1..6) { "mode indices must be 1..6" }
    require(waveNumber.isFinite() && waveNumber > 0.0) { "k > 0" }
  }
}

/**
 * Pure Kotlin/JVM engine for W66 — Wave Superposition in Multiple Dimensions (`W89`).
 */
class MultiDSuperpositionEngine {

  /** Evaluates normalized amplitude `z(u, v, phaseRad) ∈ [−1, 1]` over `[0, 1] × [0, 1]`. */
  fun sample(
    params: MultiDSuperpositionParameters,
    u: Double,
    v: Double,
    phaseRad: Double = 0.0,
  ): Double {
    val x = u * 2.0 - 1.0
    val y = v * 2.0 - 1.0
    val k = params.waveNumber * PI
    return when (params.kind) {
      MultiDModeKind.OBLIQUE_PLANES -> {
        val half = (params.crossingAngleDeg * 0.5) * PI / 180.0
        val kx = k * cos(half)
        val ky = k * sin(half)
        val w1 = cos(kx * x + ky * y - phaseRad)
        val w2 = cos(kx * x - ky * y - phaseRad)
        0.5 * (w1 + w2)
      }
      MultiDModeKind.MEMBRANE_MODE -> {
        sin(params.modeM * PI * u) * sin(params.modeN * PI * v) * cos(phaseRad)
      }
      MultiDModeKind.CHLADNI_MIX -> {
        val a = sin(params.modeM * PI * u) * sin(params.modeN * PI * v)
        val b = sin(params.modeN * PI * u) * sin(params.modeM * PI * v)
        0.5 * (a - b) * cos(phaseRad)
      }
      MultiDModeKind.THREE_SOURCES -> {
        val r1 = hypot(u - 0.25, v - 0.30)
        val r2 = hypot(u - 0.75, v - 0.30)
        val r3 = hypot(u - 0.50, v - 0.78)
        (cos(k * 1.4 * r1 - phaseRad) + cos(k * 1.4 * r2 - phaseRad) + cos(k * 1.4 * r3 - phaseRad)) / 3.0
      }
    }
  }

  /** Computes the fraction of sampled domain points lying near a zero nodal line (`|z| < 0.08`). */
  fun nodalFraction(params: MultiDSuperpositionParameters, phaseRad: Double = 0.0, grid: Int = 28): Double {
    var hits = 0
    val total = grid * grid
    for (iy in 0 until grid) {
      val v = (iy + 0.5) / grid
      for (ix in 0 until grid) {
        val u = (ix + 0.5) / grid
        if (abs(sample(params, u, v, phaseRad)) < 0.08) hits++
      }
    }
    return hits.toDouble() / total
  }
}
