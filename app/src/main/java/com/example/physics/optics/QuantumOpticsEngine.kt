package com.example.physics.optics

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM physics engines for Quantum Optics Foundations (**O81, O82**).
 */

private const val C_VAC = 2.99792458e8
private const val H_PLANCK = 6.62607015e-34
private const val EV_J = 1.602176634e-19

// ==================== O81: Quantum Optics Fundamentals ====================
data class QuantumOpticsParams(
  val wavelengthNm: Double = 532.0,
  val opticalPowerMw: Double = 1.0,
  val gateWindowNs: Double = 10.0,
)

data class QuantumOpticsResult(
  val photonEnergyEv: Double,
  val zeroPointEnergyEv: Double,
  val photonMomentumKgMs: Double,
  val photonFluxPerSec: Double,
  val meanPhotonsPerGate: Double,
  val shotNoiseSigma: Double,
  val snrDb: Double,
)

object QuantumOpticsEngine {
  fun solve(params: QuantumOpticsParams): QuantumOpticsResult {
    val wlM = params.wavelengthNm.coerceIn(200.0, 2000.0) * 1e-9
    val powerW = params.opticalPowerMw.coerceIn(1e-9, 100.0) * 1e-3
    val dtS = params.gateWindowNs.coerceIn(0.1, 1000.0) * 1e-9

    val nu = C_VAC / wlM
    val eJ = H_PLANCK * nu
    val eEv = eJ / EV_J
    val momentum = H_PLANCK / wlM
    val flux = powerW / eJ
    val meanN = flux * dtS
    val sigma = sqrt(meanN.coerceAtLeast(0.0))
    val snrDb = if (meanN > 1e-9) 10.0 * kotlin.math.log10(meanN) else 0.0

    return QuantumOpticsResult(
      photonEnergyEv = eEv,
      zeroPointEnergyEv = 0.5 * eEv,
      photonMomentumKgMs = momentum,
      photonFluxPerSec = flux,
      meanPhotonsPerGate = meanN,
      shotNoiseSigma = sigma,
      snrDb = snrDb,
    )
  }
}

// ==================== O82: Photon Statistics ====================
enum class LightSourceStatistics(val label: String) {
  COHERENT_LASER("Coherent (Poisson)"),
  THERMAL_CHAOTIC("Thermal (Bose–Einstein)"),
  SUB_POISSONIAN("Single-Photon (Fock)"),
}

data class PhotonStatisticsParams(
  val source: LightSourceStatistics = LightSourceStatistics.COHERENT_LASER,
  val meanPhotonNumber: Double = 4.0,
)

data class PhotonStatisticsResult(
  val source: LightSourceStatistics,
  val meanN: Double,
  val varianceN: Double,
  val fanoFactor: Double, // Var(n) / <n>
  val g2Zero: Double, // Second-order correlation g⁽²⁾(0)
  val regimeLabel: String,
  val probabilities: List<Double>, // P(n) for n = 0..maxN
)

object PhotonStatisticsEngine {
  private fun logFactorial(n: Int): Double {
    var s = 0.0
    for (k in 2..n) s += ln(k.toDouble())
    return s
  }

  fun solve(params: PhotonStatisticsParams): PhotonStatisticsResult {
    val mu = params.meanPhotonNumber.coerceIn(0.5, 10.0)
    val maxN = 16
    val probs = ArrayList<Double>(maxN + 1)

    val (varN, g2, regime) = when (params.source) {
      LightSourceStatistics.COHERENT_LASER -> {
        for (n in 0..maxN) {
          val p = exp(n * ln(mu) - mu - logFactorial(n))
          probs.add(p)
        }
        Triple(mu, 1.0, "Shot-noise limited (g²=1)")
      }
      LightSourceStatistics.THERMAL_CHAOTIC -> {
        for (n in 0..maxN) {
          val p = mu.pow(n) / (1.0 + mu).pow(n + 1)
          probs.add(p)
        }
        Triple(mu + mu * mu, 2.0, "Bunched / Super-Poissonian")
      }
      LightSourceStatistics.SUB_POISSONIAN -> {
        // Ideal clipped/antibunched source near n0 = round(mu)
        val n0 = kotlin.math.round(mu).toInt().coerceIn(1, maxN)
        for (n in 0..maxN) {
          probs.add(if (n == n0) 1.0 else 0.0)
        }
        val g2Fock = ((n0 - 1).coerceAtLeast(0).toDouble()) / n0.toDouble()
        Triple(0.0, g2Fock, "Antibunched / Sub-Poissonian")
      }
    }

    val fano = if (mu > 1e-6) varN / mu else 1.0
    return PhotonStatisticsResult(
      source = params.source,
      meanN = mu,
      varianceN = varN,
      fanoFactor = fano,
      g2Zero = g2,
      regimeLabel = regime,
      probabilities = probs,
    )
  }
}
