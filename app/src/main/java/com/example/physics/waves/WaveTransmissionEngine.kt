package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs

private fun zeroCanon(value: Double): Double = if (abs(value) == 0.0) 0.0 else value

/** View mode inside W29 — Wave Transmission across a 1D string junction. */
enum class WaveTransmissionViewMode(val label: String) {
  SINUSOIDAL("Sinusoidal"),
  PULSE("Pulse"),
}

/**
 * Validated SI parameters for W29 — Transmission of Waves (Curriculum W48).
 *
 * Reuses W28's [WaveReflectionParameters] junction physics (`IMPEDANCE_JUNCTION`) so there is a
 * single source of truth for `v_i = √(T/μ_i)`, `Z_i = √(Tμ_i)`, `r`, `t = 1 + r`, `R = r²`, and
 * `T_E = 4 Z₁ Z₂ / (Z₁ + Z₂)² = (Z₂/Z₁) t²`.
 *
 * Crucially, frequency `f` is **continuous** across the junction (`f₁ = f₂ = f`), while wavelength
 * adjusts proportionally to wave speed (`λ_i = v_i / f`, so `λ₂ / λ₁ = v₂ / v₁ = √(μ₁ / μ₂)`).
 */
data class WaveTransmissionParameters(
  val tensionNewtons: Double = DEFAULT_TENSION_N,
  val density1KgPerM: Double = DEFAULT_DENSITY_1,
  val density2KgPerM: Double = DEFAULT_DENSITY_2,
  val incidentAmplitudeM: Double = DEFAULT_AMPLITUDE_M,
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  val junctionXM: Double = DEFAULT_JUNCTION_X_M,
  val pulseInitialCenterM: Double = DEFAULT_PULSE_CENTER_M,
  val pulseWidthSigmaM: Double = DEFAULT_PULSE_SIGMA_M,
  val viewMode: WaveTransmissionViewMode = WaveTransmissionViewMode.SINUSOIDAL,
) {
  init {
    require(tensionNewtons.isFinite() && tensionNewtons > 0.0) {
      "tensionNewtons must be finite and > 0 N, got $tensionNewtons"
    }
    require(density1KgPerM.isFinite() && density1KgPerM > 0.0) {
      "density1KgPerM must be finite and > 0 kg/m, got $density1KgPerM"
    }
    require(density2KgPerM.isFinite() && density2KgPerM > 0.0) {
      "density2KgPerM must be finite and > 0 kg/m, got $density2KgPerM"
    }
    require(incidentAmplitudeM.isFinite() && incidentAmplitudeM >= 0.0) {
      "incidentAmplitudeM must be finite and >= 0 m, got $incidentAmplitudeM"
    }
    require(frequencyHz.isFinite() && frequencyHz > 0.0) {
      "frequencyHz must be finite and > 0 Hz, got $frequencyHz"
    }
    require(junctionXM.isFinite() && junctionXM > 0.0) {
      "junctionXM must be finite and > 0 m, got $junctionXM"
    }
    require(pulseInitialCenterM.isFinite()) {
      "pulseInitialCenterM must be finite"
    }
    require(pulseWidthSigmaM.isFinite() && pulseWidthSigmaM > 0.0) {
      "pulseWidthSigmaM must be finite and > 0 m, got $pulseWidthSigmaM"
    }
  }

  /** Backing W28 junction parameter object (single source of truth for reflection/transmission). */
  val backingJunction: WaveReflectionParameters
    get() {
      val v1 = kotlin.math.sqrt(tensionNewtons / density1KgPerM)
      return WaveReflectionParameters(
        boundary = WaveReflectionBoundary.IMPEDANCE_JUNCTION,
        viewMode = if (viewMode == WaveTransmissionViewMode.PULSE) {
          WaveReflectionViewMode.PULSE
        } else {
          WaveReflectionViewMode.STANDING_WAVE
        },
        boundaryXM = junctionXM,
        incidentAmplitudeM = incidentAmplitudeM,
        pulseInitialCenterM = pulseInitialCenterM,
        pulseWidthSigmaM = pulseWidthSigmaM,
        tensionNewtons = tensionNewtons,
        density1KgPerM = density1KgPerM,
        density2KgPerM = density2KgPerM,
        wavelengthM = v1 / frequencyHz,
      )
    }

  val waveSpeed1MPerS: Double get() = backingJunction.waveSpeed1MPerS
  val waveSpeed2MPerS: Double get() = backingJunction.waveSpeed2MPerS
  val impedance1: Double get() = backingJunction.impedance1
  val impedance2: Double get() = backingJunction.impedance2

  /** Impedance ratio `Z₂ / Z₁`. */
  val impedanceRatioZ2OverZ1: Double get() = impedance2 / impedance1

  /** Speed ratio `v₂ / v₁ = λ₂ / λ₁ = √(μ₁ / μ₂)`. */
  val speedRatioV2OverV1: Double get() = waveSpeed2MPerS / waveSpeed1MPerS

  /** Wavelength in medium 1: `λ₁ = v₁ / f` (m). */
  val wavelength1M: Double get() = waveSpeed1MPerS / frequencyHz

  /** Wavelength in medium 2: `λ₂ = v₂ / f` (m). */
  val wavelength2M: Double get() = waveSpeed2MPerS / frequencyHz

  /** Wavelength ratio `λ₂ / λ₁ = v₂ / v₁`. */
  val wavelengthRatio: Double get() = wavelength2M / wavelength1M

  val angularFrequencyRadPerS: Double get() = 2.0 * PI * frequencyHz

  /** Signed displacement reflection coefficient `r = (Z₁ − Z₂) / (Z₁ + Z₂)`. */
  val amplitudeReflectionCoeff: Double get() = backingJunction.reflectionCoefficient

  /** Displacement transmission coefficient `t = 1 + r = 2 Z₁ / (Z₁ + Z₂)` (can exceed 1.0 when `Z₂ < Z₁`). */
  val amplitudeTransmissionCoeff: Double get() = backingJunction.transmissionCoefficient

  /** Energy reflection coefficient `R = r² ∈ [0, 1]`. */
  val energyReflectionCoeff: Double get() = backingJunction.energyReflectionCoefficient

  /**
   * True energy transmission coefficient `T_E = (Z₂ / Z₁) t² = 4 Z₁ Z₂ / (Z₁ + Z₂)² ∈ [0, 1]`.
   * Distinct from `t²` whenever `Z₁ ≠ Z₂`.
   */
  val energyTransmissionCoeff: Double get() = backingJunction.energyTransmissionCoefficient

  /** Reflected signed amplitude `A_r = r · A_i` (m). */
  val reflectedSignedAmplitudeM: Double get() = backingJunction.reflectedSignedAmplitudeM

  /** Transmitted amplitude `A_t = t · A_i` (m). */
  val transmittedAmplitudeM: Double get() = backingJunction.transmittedAmplitudeM

  /** True when the reflected wave experiences a `π` phase inversion (`Z₂ > Z₁`, `r < 0`). */
  val isReflectedPhaseInverted: Boolean get() = backingJunction.isPhaseInverted

  /** Naive (physically wrong for energy when `Z₁ ≠ Z₂`) squared amplitude ratio `t²`. */
  val naiveAmplitudeRatioSquared: Double get() = amplitudeTransmissionCoeff * amplitudeTransmissionCoeff

  /** Average sinusoidal incident power `P_i = ½ Z₁ ω² A_i²` (W). */
  val incidentPowerWatts: Double
    get() = zeroCanon(0.5 * impedance1 * angularFrequencyRadPerS * angularFrequencyRadPerS * incidentAmplitudeM * incidentAmplitudeM)

  /** Average sinusoidal reflected power `P_r = ½ Z₁ ω² A_r² = R · P_i` (W). */
  val reflectedPowerWatts: Double
    get() = zeroCanon(0.5 * impedance1 * angularFrequencyRadPerS * angularFrequencyRadPerS * reflectedSignedAmplitudeM * reflectedSignedAmplitudeM)

  /** Average sinusoidal transmitted power `P_t = ½ Z₂ ω² A_t² = T_E · P_i` (W). */
  val transmittedPowerWatts: Double
    get() = zeroCanon(0.5 * impedance2 * angularFrequencyRadPerS * angularFrequencyRadPerS * transmittedAmplitudeM * transmittedAmplitudeM)

  /** Power conservation residual `(P_r + P_t) − P_i` (W), identically `0` in exact arithmetic. */
  val powerBalanceResidualWatts: Double
    get() = zeroCanon((reflectedPowerWatts + transmittedPowerWatts) - incidentPowerWatts)

  companion object {
    const val DEFAULT_TENSION_N = 16.0
    const val DEFAULT_DENSITY_1 = 1.0 // v₁ = 4.0 m/s, Z₁ = 4.0 kg/s
    const val DEFAULT_DENSITY_2 = 9.0 // v₂ = 1.33 m/s, Z₂ = 12.0 kg/s -> r = -0.5, t = 0.5, R = 0.25, T_E = 0.75
    const val DEFAULT_AMPLITUDE_M = 0.60
    const val DEFAULT_FREQUENCY_HZ = 1.0
    const val DEFAULT_JUNCTION_X_M = 8.0
    const val DEFAULT_PULSE_CENTER_M = 2.5
    const val DEFAULT_PULSE_SIGMA_M = 0.70

    fun matched(): WaveTransmissionParameters = WaveTransmissionParameters(
      density1KgPerM = 4.0,
      density2KgPerM = 4.0,
      viewMode = WaveTransmissionViewMode.SINUSOIDAL,
    )

    fun lightToHeavy(): WaveTransmissionParameters = WaveTransmissionParameters(
      density1KgPerM = 1.0,
      density2KgPerM = 9.0, // r = -0.5, t = 0.5, R = 25%, T_E = 75%, λ₂ = λ₁/3
      viewMode = WaveTransmissionViewMode.SINUSOIDAL,
    )

    fun heavyToLight(): WaveTransmissionParameters = WaveTransmissionParameters(
      density1KgPerM = 9.0,
      density2KgPerM = 1.0, // r = +0.5, t = 1.5 (> 1!), t² = 2.25 vs true T_E = 75%, λ₂ = 3λ₁
      viewMode = WaveTransmissionViewMode.SINUSOIDAL,
    )

    fun extremeMismatch(): WaveTransmissionParameters = WaveTransmissionParameters(
      density1KgPerM = 0.25,
      density2KgPerM = 16.0, // Z₁ = 2, Z₂ = 16 -> r = -7/9 (-0.778), t = 2/9 (0.222), R = 60.5%, T_E = 39.5%
      viewMode = WaveTransmissionViewMode.SINUSOIDAL,
    )

    fun lightToHeavyPulse(): WaveTransmissionParameters = WaveTransmissionParameters(
      density1KgPerM = 1.0,
      density2KgPerM = 9.0,
      viewMode = WaveTransmissionViewMode.PULSE,
    )

    fun heavyToLightPulse(): WaveTransmissionParameters = WaveTransmissionParameters(
      density1KgPerM = 9.0,
      density2KgPerM = 1.0,
      viewMode = WaveTransmissionViewMode.PULSE,
    )
  }
}

/**
 * Pure Kotlin/JVM analytical engine for W29 — Transmission of Waves (Curriculum W48).
 * Directly reuses [WaveReflectionEngine] for junction boundary evaluation and continuity.
 */
class WaveTransmissionEngine(
  initialParameters: WaveTransmissionParameters = WaveTransmissionParameters.heavyToLight(),
) {
  var parameters: WaveTransmissionParameters = initialParameters
    private set

  private val junctionEngine: WaveReflectionEngine = WaveReflectionEngine(initialParameters.backingJunction)

  val timeSeconds: Double get() = junctionEngine.timeSeconds
  val junctionArrivalTimeSeconds: Double get() = junctionEngine.boundaryArrivalTimeSeconds

  fun configure(newParameters: WaveTransmissionParameters, resetTime: Boolean = false) {
    parameters = newParameters
    junctionEngine.configure(newParameters.backingJunction, resetTime = resetTime)
  }

  fun reset() {
    junctionEngine.reset()
  }

  fun setTime(tSeconds: Double) {
    junctionEngine.setTime(tSeconds)
  }

  fun step(dtSeconds: Double): Boolean = junctionEngine.step(dtSeconds)

  /** Evaluates incident, reflected, transmitted, and resultant displacements at `(xM, tSeconds)`. */
  fun evaluate(xM: Double, tSeconds: Double = timeSeconds): WaveReflectionSample =
    junctionEngine.evaluate(xM, tSeconds)

  /** Samples displacements across `[xStartM, xEndM]`. */
  fun sampleProfile(
    xStartM: Double,
    xEndM: Double,
    sampleCount: Int = DEFAULT_PROFILE_SAMPLES,
    tSeconds: Double = timeSeconds,
  ): List<WaveReflectionSample> = junctionEngine.sampleProfile(xStartM, xEndM, sampleCount, tSeconds)

  companion object {
    const val DEFAULT_PROFILE_SAMPLES: Int = 180

    /**
     * Exact transmitted energy fraction computed via impedance-weighted flux:
     * `T_E = (Z₂ / Z₁) · t²`, strictly verifying it is NOT equal to `t²` unless `Z₁ = Z₂`.
     */
    fun energyTransmittanceFromFlux(
      z1: Double,
      z2: Double,
      amplitudeTransmissionCoeff: Double,
    ): Double {
      require(z1.isFinite() && z1 > 0.0 && z2.isFinite() && z2 > 0.0) {
        "Impedances must be finite and > 0"
      }
      require(amplitudeTransmissionCoeff.isFinite()) { "t must be finite" }
      return zeroCanon((z2 / z1) * amplitudeTransmissionCoeff * amplitudeTransmissionCoeff)
    }
  }
}
