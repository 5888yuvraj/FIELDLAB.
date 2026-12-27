package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Comparison modes supported by W25 Energy and Power of Waves. */
enum class WaveEnergyMode(val label: String) {
  /** Sinusoidal traveling wave `y(x,t) = A sin(kx ∓ ωt)` carrying net power `±½ μ v ω² A²`. */
  TRAVELING("Traveling"),

  /** Standing wave `y(x,t) = A sin(kx) cos(ωt)` with oscillating local flux and zero net transport. */
  STANDING("Standing"),
}

/**
 * Validated SI parameters for W25 — Energy and Power of Transverse Waves on an Ideal Uniform String.
 *
 * Assumptions:
 * - Uniform linear mass density `μ` (kg/m) and constant tension `T` (N).
 * - Small transverse slope `|∂y/∂x| ≪ 1` (linear wave speed `v = √(T/μ)`).
 * - Zero damping or dispersion.
 */
data class WaveEnergyPowerParameters(
  val amplitudeM: Double = DEFAULT_AMPLITUDE_M,
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  val linearMassDensityKgPerM: Double = DEFAULT_MU_KG_PER_M,
  val tensionNewtons: Double = DEFAULT_TENSION_N,
  val direction: WavePropagationDirection = WavePropagationDirection.RIGHT,
  val mode: WaveEnergyMode = WaveEnergyMode.TRAVELING,
) {
  init {
    require(amplitudeM.isFinite() && amplitudeM >= 0.0) {
      "amplitudeM must be finite and >= 0 m, got $amplitudeM"
    }
    require(frequencyHz.isFinite() && frequencyHz >= 0.0) {
      "frequencyHz must be finite and >= 0 Hz, got $frequencyHz"
    }
    require(linearMassDensityKgPerM.isFinite() && linearMassDensityKgPerM > 0.0) {
      "linearMassDensityKgPerM must be finite and > 0 kg/m, got $linearMassDensityKgPerM"
    }
    require(tensionNewtons.isFinite() && tensionNewtons > 0.0) {
      "tensionNewtons must be finite and > 0 N, got $tensionNewtons"
    }
  }

  /** Wave speed `v = √(T / μ)` (m/s). */
  val waveSpeedMPerS: Double get() = sqrt(tensionNewtons / linearMassDensityKgPerM)

  /** Signed wave velocity (`+v` for RIGHT, `−v` for LEFT). */
  val signedWaveVelocityMPerS: Double
    get() = if (direction == WavePropagationDirection.RIGHT) waveSpeedMPerS else -waveSpeedMPerS

  /** Angular frequency `ω = 2π f` (rad/s). */
  val angularFrequencyRadPerS: Double get() = 2.0 * PI * frequencyHz

  /** Wave number `k = ω / v` (rad/m). Returns `0.0` for degenerate `f = 0`. */
  val waveNumberRadPerM: Double get() = if (frequencyHz == 0.0) 0.0 else angularFrequencyRadPerS / waveSpeedMPerS

  /** Period `T_p = 1 / f` (s), or `null` when `f = 0`. */
  val periodSeconds: Double? get() = if (frequencyHz > 0.0) 1.0 / frequencyHz else null

  /** Wavelength `λ = v / f` (m), or `null` when `f = 0`. */
  val wavelengthM: Double? get() = if (frequencyHz > 0.0) waveSpeedMPerS / frequencyHz else null

  /** Maximum slope `|∂y/∂x|_max = k A` (dimensionless). */
  val maxSlope: Double get() = waveNumberRadPerM * amplitudeM

  /** True when the small-displacement approximation (`kA ≤ 0.35`) is comfortably satisfied. */
  val isSmallSlopeValid: Boolean get() = maxSlope <= SMALL_SLOPE_THRESHOLD

  /**
   * Time- and space-averaged total energy per unit length (J/m):
   * - Traveling wave `y = A sin(kx ∓ ωt)`: `½ μ ω² A²`
   * - Standing wave  `y = A sin(kx) cos(ωt)`: `¼ μ ω² A²`
   */
  val averageEnergyDensityJPerM: Double
    get() {
      val factor = if (mode == WaveEnergyMode.TRAVELING) 0.5 else 0.25
      return factor * linearMassDensityKgPerM * angularFrequencyRadPerS * angularFrequencyRadPerS * amplitudeM * amplitudeM
    }

  /** Average energy carried in one full wavelength `E_λ = ē · λ` (J), or `0.0` when `f = 0`. */
  val energyPerWavelengthJ: Double
    get() {
      val lambda = wavelengthM ?: return 0.0
      return averageEnergyDensityJPerM * lambda
    }

  /**
   * Time-averaged power transmitted past a cross-section (W):
   * - Traveling wave: `±½ μ v ω² A²` (signed by propagation direction)
   * - Standing wave:  `0.0` (energy oscillates locally with zero net transport)
   */
  val averagePowerWatts: Double
    get() = when (mode) {
      WaveEnergyMode.TRAVELING -> signedWaveVelocityMPerS * averageEnergyDensityJPerM
      WaveEnergyMode.STANDING -> 0.0
    }

  /** Peak magnitude of instantaneous local power `|P|_max` (W). */
  val peakInstantaneousPowerWatts: Double
    get() = when (mode) {
      WaveEnergyMode.TRAVELING -> waveSpeedMPerS * linearMassDensityKgPerM * angularFrequencyRadPerS * angularFrequencyRadPerS * amplitudeM * amplitudeM
      WaveEnergyMode.STANDING -> 0.25 * waveSpeedMPerS * linearMassDensityKgPerM * angularFrequencyRadPerS * angularFrequencyRadPerS * amplitudeM * amplitudeM
    }

  /** Sign multiplying `ωt` in `kx ± ωt`: `-1` for `+x`, `+1` for `−x`. */
  internal val omegaSign: Double
    get() = if (direction == WavePropagationDirection.RIGHT) -1.0 else 1.0

  companion object {
    const val DEFAULT_AMPLITUDE_M: Double = 0.05
    const val DEFAULT_FREQUENCY_HZ: Double = 2.0
    const val DEFAULT_MU_KG_PER_M: Double = 0.04
    const val DEFAULT_TENSION_N: Double = 16.0 // v = sqrt(16 / 0.04) = 20 m/s, λ = 10 m
    const val SMALL_SLOPE_THRESHOLD: Double = 0.35

    fun baseline(): WaveEnergyPowerParameters = WaveEnergyPowerParameters()

    fun leftTraveling(): WaveEnergyPowerParameters = WaveEnergyPowerParameters(
      direction = WavePropagationDirection.LEFT,
    )

    fun highAmplitude(): WaveEnergyPowerParameters = WaveEnergyPowerParameters(
      amplitudeM = 0.10, // 2× A => 4× energy & power
    )

    fun highFrequency(): WaveEnergyPowerParameters = WaveEnergyPowerParameters(
      frequencyHz = 4.0, // 2× f => 4× energy & power
    )

    fun heavyString(): WaveEnergyPowerParameters = WaveEnergyPowerParameters(
      linearMassDensityKgPerM = 0.16, // 4× μ at fixed T => v halves, P = ½√(μT)ω²A² doubles
    )

    fun standingComparison(): WaveEnergyPowerParameters = WaveEnergyPowerParameters(
      mode = WaveEnergyMode.STANDING,
    )
  }
}

/** Local kinematics, energy densities (J/m), and signed power flux (W) at `(x, t)`. */
data class WaveEnergySample(
  val xM: Double,
  val tSeconds: Double,
  val displacementM: Double,
  val particleVelocityMPerS: Double,
  val slope: Double,
  /** Kinetic energy per unit length `u_K = ½ μ (∂y/∂t)²` (J/m). */
  val kineticDensityJPerM: Double,
  /** Elastic potential energy per unit length `u_P = ½ T (∂y/∂x)²` (J/m). */
  val potentialDensityJPerM: Double,
  /** Total energy density `u_tot = u_K + u_P` (J/m). */
  val totalDensityJPerM: Double,
  /** Signed instantaneous power transmitted along `+x`: `P = −T (∂y/∂x)(∂y/∂t)` (W). */
  val instantaneousPowerWatts: Double,
)

/**
 * Pure Kotlin/JVM analytical engine for W25 — Energy and Power of Waves on an ideal uniform string.
 * Reuses FIELDLAB's [WavePropagationDirection].
 */
class WaveEnergyPowerEngine(
  initialParameters: WaveEnergyPowerParameters = WaveEnergyPowerParameters.baseline(),
) {
  var parameters: WaveEnergyPowerParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun configure(newParameters: WaveEnergyPowerParameters) {
    parameters = newParameters
    timeSeconds = 0.0
  }

  fun reset() {
    timeSeconds = 0.0
  }

  /** Advances simulation time deterministically by [dtSeconds]. Returns `false` if invalid. */
  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val next = timeSeconds + dtSeconds
    if (!next.isFinite() || next <= timeSeconds) return false
    timeSeconds = next
    return true
  }

  /** Evaluates displacement, energy densities, and instantaneous signed power at `(xM, tSeconds)`. */
  fun evaluate(xM: Double, tSeconds: Double = timeSeconds): WaveEnergySample {
    require(xM.isFinite() && tSeconds.isFinite()) { "xM and tSeconds must be finite" }
    val p = parameters
    val a = p.amplitudeM
    val mu = p.linearMassDensityKgPerM
    val tension = p.tensionNewtons
    val w = p.angularFrequencyRadPerS
    val k = p.waveNumberRadPerM

    val y: Double
    val dyDt: Double
    val dyDx: Double
    when (p.mode) {
      WaveEnergyMode.TRAVELING -> {
        val theta = k * xM + p.omegaSign * w * tSeconds
        y = a * sin(theta)
        dyDt = p.omegaSign * a * w * cos(theta)
        dyDx = a * k * cos(theta)
      }
      WaveEnergyMode.STANDING -> {
        val sinKx = sin(k * xM)
        val cosKx = cos(k * xM)
        val cosWt = cos(w * tSeconds)
        val sinWt = sin(w * tSeconds)
        y = a * sinKx * cosWt
        dyDt = -a * w * sinKx * sinWt
        dyDx = a * k * cosKx * cosWt
      }
    }

    val uK = 0.5 * mu * dyDt * dyDt
    val uP = 0.5 * tension * dyDx * dyDx
    val power = -tension * dyDx * dyDt

    return WaveEnergySample(
      xM = xM,
      tSeconds = tSeconds,
      displacementM = canonicalizeZero(y),
      particleVelocityMPerS = canonicalizeZero(dyDt),
      slope = canonicalizeZero(dyDx),
      kineticDensityJPerM = canonicalizeZero(uK),
      potentialDensityJPerM = canonicalizeZero(uP),
      totalDensityJPerM = canonicalizeZero(uK + uP),
      instantaneousPowerWatts = canonicalizeZero(power),
    )
  }

  /**
   * Computes cycle-averaged energy density and power at position [xM] via exact analytical integration
   * over one full period (or returns `0.0` in the degenerate static case `f = 0`).
   */
  fun cycleAveragePowerAt(xM: Double): Double {
    require(xM.isFinite()) { "xM must be finite" }
    val p = parameters
    if (p.frequencyHz == 0.0 || p.amplitudeM == 0.0) return 0.0
    return p.averagePowerWatts
  }

  /** Samples spatial profile and energy density distribution over `[xStartM, xEndM]` at [tSeconds]. */
  fun sampleProfile(
    xStartM: Double,
    xEndM: Double,
    sampleCount: Int = DEFAULT_PROFILE_SAMPLES,
    tSeconds: Double = timeSeconds,
  ): List<WaveEnergySample> {
    require(xStartM.isFinite() && xEndM.isFinite() && xEndM > xStartM) { "Invalid spatial range" }
    require(sampleCount >= 2) { "sampleCount must be >= 2" }
    val span = xEndM - xStartM
    val denom = (sampleCount - 1).toDouble()
    val out = ArrayList<WaveEnergySample>(sampleCount)
    for (i in 0 until sampleCount) {
      out.add(evaluate(xStartM + span * (i / denom), tSeconds))
    }
    return out
  }

  /** Verifies energy balance over a full period using midpoint sampling at [xM]. */
  fun numericalAveragePowerAt(xM: Double, samplesPerPeriod: Int = 256): Double {
    val period = parameters.periodSeconds ?: return 0.0
    require(samplesPerPeriod >= 8) { "samplesPerPeriod must be >= 8" }
    var sum = 0.0
    val dt = period / samplesPerPeriod.toDouble()
    for (i in 0 until samplesPerPeriod) {
      sum += evaluate(xM, (i + 0.5) * dt).instantaneousPowerWatts
    }
    return sum / samplesPerPeriod.toDouble()
  }

  companion object {
    const val DEFAULT_PROFILE_SAMPLES: Int = 140

    private fun canonicalizeZero(value: Double): Double = if (abs(value) == 0.0) 0.0 else value
  }
}
