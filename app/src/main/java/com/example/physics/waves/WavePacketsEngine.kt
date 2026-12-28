package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** Validated parameters for W40 — Wave Packets (Curriculum W59). */
data class WavePacketsParameters(
  /** Carrier wavenumber `k₀` (rad/m). */
  val carrierKRadPerM: Double = DEFAULT_CARRIER_K,
  /** Spectral RMS bandwidth `σ_k` (rad/m). Initial spatial RMS width is `σ_x0 = 1 / (2 σ_k)`. */
  val spectralWidthK: Double = DEFAULT_SIGMA_K,
  /** Carrier phase velocity `v_p = ω₀ / k₀` (m/s). */
  val phaseVelocityMps: Double = DEFAULT_PHASE_VELOCITY,
  /** Envelope group velocity `v_g = dω / dk` (m/s). */
  val groupVelocityMps: Double = DEFAULT_GROUP_VELOCITY,
  /** Group-velocity dispersion `β₂ = d²ω / dk²` (m²/s). Non-zero causes packet spreading & chirp. */
  val gvdBeta2: Double = DEFAULT_BETA2,
) {
  init {
    require(carrierKRadPerM.isFinite() && carrierKRadPerM > 0.0) { "carrierK must be > 0" }
    require(spectralWidthK.isFinite() && spectralWidthK > 0.0) { "spectralWidthK must be > 0" }
    require(phaseVelocityMps.isFinite()) { "phaseVelocityMps must be finite" }
    require(groupVelocityMps.isFinite()) { "groupVelocityMps must be finite" }
    require(gvdBeta2.isFinite()) { "gvdBeta2 must be finite" }
  }

  companion object {
    const val DEFAULT_CARRIER_K = 6.0
    const val DEFAULT_SIGMA_K = 0.70
    const val DEFAULT_PHASE_VELOCITY = 2.4
    const val DEFAULT_GROUP_VELOCITY = 1.2
    const val DEFAULT_BETA2 = 0.15
    private const val FWHM_FACTOR = 2.3548200450309493 // 2 * sqrt(2 * ln(2))

    fun fwhmFromRms(sigma: Double): Double = FWHM_FACTOR * sigma
  }
}

/** Instantaneous packet width, uncertainty product, and dispersion length metrics. */
data class WavePacketMetrics(
  val initialSigmaXMeters: Double,
  val currentSigmaXMeters: Double,
  val sigmaKRadPerM: Double,
  val initialUncertaintyProduct: Double,
  val currentUncertaintyProduct: Double,
  val fwhmXMeters: Double,
  val fwhmKRadPerM: Double,
  val centerXMeters: Double,
  val carrierFreqRadPerS: Double,
  /** Dispersion time `t_D = 2 σ_x0² / |β₂|` at which width grows by `√2` (`null` if non-dispersive). */
  val dispersionTimeSeconds: Double?,
  val spreadRatio: Double,
)

/**
 * Pure Kotlin/JVM physics engine for W40 — Wave Packets (Curriculum W59).
 *
 * Uses the exact dispersive Gaussian wave packet solution with RMS uncertainty relation
 * `σ_x(0) · σ_k = ½` and dispersion broadening `σ_x(t) = σ_x0 √(1 + (β₂ t / (2 σ_x0²))²)`.
 */
class WavePacketsEngine(
  initialParameters: WavePacketsParameters = WavePacketsParameters(),
) {
  var parameters: WavePacketsParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun updateParameters(next: WavePacketsParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  fun metrics(tSeconds: Double = timeSeconds): WavePacketMetrics {
    val p = parameters
    val sigmaX0 = 1.0 / (2.0 * p.spectralWidthK)
    val twoSigmaX0Sq = 2.0 * sigmaX0 * sigmaX0
    val chirp = (p.gvdBeta2 * tSeconds) / twoSigmaX0Sq
    val spreadRatio = sqrt(1.0 + chirp * chirp)
    val sigmaXt = sigmaX0 * spreadRatio
    val dispersionTime = if (abs(p.gvdBeta2) > 1e-9) twoSigmaX0Sq / abs(p.gvdBeta2) else null

    return WavePacketMetrics(
      initialSigmaXMeters = sigmaX0,
      currentSigmaXMeters = sigmaXt,
      sigmaKRadPerM = p.spectralWidthK,
      initialUncertaintyProduct = sigmaX0 * p.spectralWidthK,
      currentUncertaintyProduct = sigmaXt * p.spectralWidthK,
      fwhmXMeters = WavePacketsParameters.fwhmFromRms(sigmaXt),
      fwhmKRadPerM = WavePacketsParameters.fwhmFromRms(p.spectralWidthK),
      centerXMeters = p.groupVelocityMps * tSeconds,
      carrierFreqRadPerS = p.carrierKRadPerM * p.phaseVelocityMps,
      dispersionTimeSeconds = dispersionTime,
      spreadRatio = spreadRatio,
    )
  }

  /** Normalized envelope magnitude `A(x, t) ≥ 0` conserving `∫ A² dx`. */
  fun envelopeAt(xMeters: Double, tSeconds: Double = timeSeconds): Double {
    val p = parameters
    val m = metrics(tSeconds)
    val u = xMeters - m.centerXMeters
    val norm = sqrt(m.initialSigmaXMeters / m.currentSigmaXMeters)
    return norm * exp(-(u * u) / (4.0 * m.currentSigmaXMeters * m.currentSigmaXMeters))
  }

  /** Real-space wave packet displacement including quadratic dispersion phase chirp. */
  fun displacementAt(xMeters: Double, tSeconds: Double = timeSeconds): Double {
    val p = parameters
    val m = metrics(tSeconds)
    val u = xMeters - m.centerXMeters
    val twoSigmaX0Sq = 2.0 * m.initialSigmaXMeters * m.initialSigmaXMeters
    val chirp = (p.gvdBeta2 * tSeconds) / twoSigmaX0Sq
    val env = envelopeAt(xMeters, tSeconds)
    val carrierPhase = p.carrierKRadPerM * xMeters - m.carrierFreqRadPerS * tSeconds
    val chirpPhase = (chirp * u * u) / (4.0 * m.currentSigmaXMeters * m.currentSigmaXMeters) - 0.5 * atan(chirp)
    return env * cos(carrierPhase + chirpPhase)
  }

  /** Normalized Fourier wavenumber amplitude spectrum `|Ψ(k)| ∈ [0, 1]`. */
  fun spectralAmplitudeAt(kRadPerM: Double): Double {
    val p = parameters
    val dk = kRadPerM - p.carrierKRadPerM
    return exp(-(dk * dk) / (4.0 * p.spectralWidthK * p.spectralWidthK))
  }

  /**
   * Discrete Fourier synthesis of the wave packet using [componentCount] plane waves spanning
   * `k₀ ± 3.5 σ_k` with quadratic Taylor dispersion `ω(k) = ω₀ + v_g Δk + ½ β₂ Δk²`.
   */
  fun fourierSampledWave(xMeters: Double, tSeconds: Double = timeSeconds, componentCount: Int = 41): Double {
    require(componentCount >= 3 && componentCount % 2 == 1) { "componentCount must be odd >= 3" }
    val p = parameters
    val omega0 = p.carrierKRadPerM * p.phaseVelocityMps
    val halfSpan = 3.5 * p.spectralWidthK
    val dkStep = (2.0 * halfSpan) / (componentCount - 1)
    var weightSum = 0.0
    var waveSum = 0.0
    for (i in 0 until componentCount) {
      val dk = -halfSpan + i * dkStep
      val k = p.carrierKRadPerM + dk
      val w = exp(-(dk * dk) / (4.0 * p.spectralWidthK * p.spectralWidthK))
      val omega = omega0 + p.groupVelocityMps * dk + 0.5 * p.gvdBeta2 * dk * dk
      weightSum += w
      waveSum += w * cos(k * xMeters - omega * tSeconds)
    }
    return if (weightSum > 0.0) waveSum / weightSum else 0.0
  }
}
