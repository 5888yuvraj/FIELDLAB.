package com.example.physics.waves

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/** Ideal gas specific-heat ratio presets for W64 (`W87`: Shock Waves in Gases). */
enum class ShockGasPreset(
  val label: String,
  val gamma: Double,
) {
  AIR("Air (γ = 1.40)", 1.40),
  HELIUM("Helium (γ = 1.67)", 5.0 / 3.0),
  CO2("CO₂ (γ = 1.30)", 1.30),
}

data class GasShockParameters(
  val upstreamMach: Double = 2.0,
  val gas: ShockGasPreset = ShockGasPreset.AIR,
) {
  init {
    require(upstreamMach.isFinite() && upstreamMach in 1.0..10.0) { "M1 must be in 1..10" }
  }
}

/** Exact Rankine–Hugoniot normal-shock jump ratios across a stationary shock front. */
data class GasShockAnalysis(
  val upstreamMach: Double,
  val downstreamMach: Double,
  val pressureRatioP2P1: Double,
  val densityRatioRho2Rho1: Double,
  val maxDensityRatioLimit: Double,
  val temperatureRatioT2T1: Double,
  val stagnationPressureRatioP02P01: Double,
  /** Dimensionless entropy increase `Δs / R = −ln(p₀₂/p₀₁)` (≥ 0 by Second Law). */
  val entropyJumpOverR: Double,
  val isWeakAcousticLimit: Boolean,
)

/**
 * Pure Kotlin/JVM physics engine for W64 — Shock Waves in Gases (`W87`).
 *
 * Implements exact steady 1D Rankine–Hugoniot normal shock jump equations for an ideal gas
 * with constant specific heat ratio `γ`.
 */
class GasShockWaveEngine {

  fun analyze(params: GasShockParameters): GasShockAnalysis {
    val g = params.gas.gamma
    val m1 = params.upstreamMach
    val m1Sq = m1 * m1

    val m2Sq = (1.0 + 0.5 * (g - 1.0) * m1Sq) / (g * m1Sq - 0.5 * (g - 1.0))
    val m2 = sqrt(m2Sq.coerceAtLeast(1e-9))

    val pRatio = 1.0 + (2.0 * g / (g + 1.0)) * (m1Sq - 1.0)
    val rhoRatio = ((g + 1.0) * m1Sq) / (2.0 + (g - 1.0) * m1Sq)
    val maxRhoLimit = (g + 1.0) / (g - 1.0)
    val tRatio = pRatio / rhoRatio

    val term1 = (((g + 1.0) * m1Sq) / (2.0 + (g - 1.0) * m1Sq)).pow(g / (g - 1.0))
    val term2 = ((g + 1.0) / (2.0 * g * m1Sq - (g - 1.0))).pow(1.0 / (g - 1.0))
    val p0Ratio = (term1 * term2).coerceIn(1e-9, 1.0)
    val dsOverR = (-ln(p0Ratio)).coerceAtLeast(0.0)

    return GasShockAnalysis(
      upstreamMach = m1,
      downstreamMach = m2,
      pressureRatioP2P1 = pRatio,
      densityRatioRho2Rho1 = rhoRatio,
      maxDensityRatioLimit = maxRhoLimit,
      temperatureRatioT2T1 = tRatio,
      stagnationPressureRatioP02P01 = p0Ratio,
      entropyJumpOverR = dsOverR,
      isWeakAcousticLimit = m1 <= 1.05,
    )
  }
}
