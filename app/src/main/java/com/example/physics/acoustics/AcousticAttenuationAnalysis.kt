package com.example.physics.acoustics

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/**
 * Maximum floating-point rounding tolerance below zero permitted for energy absorption
 * `A_E = 1 - R_E - T_E` (never used to clamp or conceal significant negative absorption).
 */
const val MAX_NEGATIVE_ABSORPTION_TOLERANCE: Double = 1e-9

/**
 * Validated, immutable power-law acoustic pressure-amplitude attenuation model for a single layer:
 *
 * `α(f) = α_ref · (f / f_ref)^n`
 *
 * where:
 * - [referenceAttenuationNpPerM] (`α_ref >= 0`, `Np/m`) is the pressure-amplitude attenuation
 *   coefficient at [referenceFrequencyHz].
 * - [referenceFrequencyHz] (`f_ref > 0`, `Hz`) is the positive reference frequency.
 * - [frequencyExponent] (`n >= 0`, finite) is the power-law frequency exponent (`n = 0` for
 *   frequency-independent loss, `n = 1` for linear-with-frequency loss, `n = 2` for classical
 *   viscothermal-like quadratic loss).
 *
 * **Modeling assumption:** This is a phenomenological frequency-domain attenuation model. It
 * introduces the imaginary attenuation term into `k(f) = 2πf / c - j α(f)` under the `e^{+jωt}`
 * convention while keeping each layer's sound speed `c` and characteristic impedance `Z = ρ c`
 * real and frequency-independent (it does not independently model Kramers–Kronig sound-speed
 * dispersion or complex characteristic impedance).
 */
data class AcousticAttenuationParameters(
  val referenceAttenuationNpPerM: Double,
  val referenceFrequencyHz: Double,
  val frequencyExponent: Double,
) {
  init {
    require(referenceAttenuationNpPerM.isFinite() && referenceAttenuationNpPerM >= 0.0) {
      "referenceAttenuationNpPerM must be finite and >= 0 Np/m, got $referenceAttenuationNpPerM"
    }
    require(referenceFrequencyHz.isFinite() && referenceFrequencyHz > 0.0) {
      "referenceFrequencyHz must be finite and > 0 Hz, got $referenceFrequencyHz"
    }
    require(frequencyExponent.isFinite() && frequencyExponent >= 0.0) {
      "frequencyExponent must be finite and >= 0, got $frequencyExponent"
    }
  }

  /**
   * Evaluates `α(f) = α_ref · (f / f_ref)^n` (`Np/m`) at [frequencyHz] (`>= 0 Hz`).
   *
   * At `f = 0 Hz`:
   * - returns `0.0` if `n > 0` or `α_ref == 0.0`;
   * - returns `α_ref` if `n == 0` (frequency-independent attenuation).
   */
  fun attenuationAt(frequencyHz: Double): Double {
    require(frequencyHz.isFinite() && frequencyHz >= 0.0) {
      "frequencyHz must be finite and >= 0 Hz, got $frequencyHz"
    }
    if (referenceAttenuationNpPerM == 0.0) return 0.0
    if (frequencyHz == 0.0) {
      return if (frequencyExponent == 0.0) referenceAttenuationNpPerM else 0.0
    }
    val ratio = frequencyHz / referenceFrequencyHz
    require(ratio.isFinite() && ratio > 0.0) {
      "frequency ratio f / f_ref became invalid ($ratio) for f=$frequencyHz Hz, f_ref=$referenceFrequencyHz Hz"
    }
    val alpha = if (frequencyExponent == 0.0) {
      referenceAttenuationNpPerM
    } else if (frequencyExponent == 1.0) {
      referenceAttenuationNpPerM * ratio
    } else {
      referenceAttenuationNpPerM * ratio.pow(frequencyExponent)
    }
    require(alpha.isFinite() && alpha >= 0.0) {
      "computed attenuation overflowed or became invalid ($alpha Np/m) at f=$frequencyHz Hz"
    }
    return if (alpha == 0.0) 0.0 else alpha
  }

  companion object {
    /** Lossless layer configuration (`α(f) = 0 Np/m` for all frequencies). */
    val LOSSLESS = AcousticAttenuationParameters(
      referenceAttenuationNpPerM = 0.0,
      referenceFrequencyHz = 1000.0,
      frequencyExponent = 1.0,
    )
  }
}

/**
 * Steady-state attenuated layered acoustic response sample at a single frequency (`e^{+j ω t}`).
 *
 * Energy fractions satisfy `R_E + T_E + A_E = 1` within IEEE-754 floating-point precision, where
 * [energyAbsorption] is returned raw as `1 - R_E - T_E` (never clamped to hide negative errors).
 */
data class AttenuatedAcousticFrequencySample(
  val frequencyHz: Double,
  val angularFrequencyRadS: Double,
  val incidenceDirection: AcousticIncidenceDirection,
  val layerAttenuationsNpPerM: List<Double>,
  val reflectionCoefficient: ComplexNumber,
  val transmissionCoefficient: ComplexNumber,
  val reflectionMagnitude: Double,
  val reflectionPhaseRad: Double,
  val transmissionMagnitude: Double,
  val transmissionPhaseRad: Double,
  val energyReflection: Double,
  val energyTransmission: Double,
  val energyAbsorption: Double,
  val energyBalanceResidual: Double,
)

/** Result of a frequency sweep across an attenuating layered acoustic duct. */
data class AttenuatedAcousticFrequencySweepResult(
  val parameters: LayeredAcousticDuctParameters,
  val layerAttenuationModels: List<AcousticAttenuationParameters>,
  val sweepParameters: AcousticFrequencySweepParameters,
  val incidenceDirection: AcousticIncidenceDirection,
  val samples: List<AttenuatedAcousticFrequencySample>,
  val maxTransmissionSample: AttenuatedAcousticFrequencySample,
  val minTransmissionSample: AttenuatedAcousticFrequencySample,
  val maxAbsorptionSample: AttenuatedAcousticFrequencySample,
  val maxEnergyBalanceResidual: Double,
)

/**
 * Pure Kotlin frequency-domain analyzer for attenuating, absorbing layered 1D acoustic media.
 *
 * Reuses the normalized complex transfer-matrix solver in
 * [AcousticInterfaceAnalysis.evaluateComplexLayeredTransmission] with:
 * - Time-harmonic convention: `p'(x, t) = Re{ p̂(x) · e^{+j ω t} }`
 * - Forward propagation factor: `e^{-j k x}`
 * - Attenuated wavenumber: `k_i(f) = 2πf / c_i - j α_i(f)`
 * - Power-law attenuation: `α_i(f) = α_{ref,i} · (f / f_{ref,i})^{n_i}` (`Np/m`)
 *
 * Coherent multiple reflections and interference across all finite interior layers are preserved
 * exactly. Semi-infinite outer layers define the incident and transmitted reference impedances and
 * have no finite propagation thickness inside the transfer matrix (their configured attenuation
 * values are validated and reported in [AttenuatedAcousticFrequencySample.layerAttenuationsNpPerM]
 * without imposing an arbitrary propagation length).
 *
 * **Phenomenological assumption:** Characteristic impedance `Z_i = ρ_i c_i` and sound speed `c_i`
 * remain real and frequency-independent; attenuation-induced sound-speed dispersion is not modeled.
 */
object AcousticAttenuationAnalysis {

  /**
   * Evaluates steady-state complex reflection, transmission, and energy absorption for
   * [parameters] with per-layer [layerAttenuationModels] at [frequencyHz].
   *
   * Rejects invalid inputs or physically invalid significant negative absorption
   * (`A_E < -MAX_NEGATIVE_ABSORPTION_TOLERANCE`) without mutating caller state.
   */
  fun evaluate(
    parameters: LayeredAcousticDuctParameters,
    layerAttenuationModels: List<AcousticAttenuationParameters>,
    frequencyHz: Double,
    incidenceDirection: AcousticIncidenceDirection = AcousticIncidenceDirection.FROM_LEFT,
  ): AttenuatedAcousticFrequencySample {
    val models = validateModels(parameters, layerAttenuationModels)
    val attenuationScratch = DoubleArray(models.size)
    return evaluateWithScratch(parameters, models, frequencyHz, incidenceDirection, attenuationScratch)
  }

  /**
   * Executes a deterministic frequency sweep across [sweepParameters] for [parameters] and
   * per-layer [layerAttenuationModels], reusing a single scratch `DoubleArray` for per-layer
   * attenuation evaluation inside the sweep loop.
   */
  fun sweep(
    parameters: LayeredAcousticDuctParameters,
    layerAttenuationModels: List<AcousticAttenuationParameters>,
    sweepParameters: AcousticFrequencySweepParameters,
    incidenceDirection: AcousticIncidenceDirection = AcousticIncidenceDirection.FROM_LEFT,
  ): AttenuatedAcousticFrequencySweepResult {
    val models = validateModels(parameters, layerAttenuationModels)
    val count = sweepParameters.sampleCount
    val fMin = sweepParameters.minFrequencyHz
    val fMax = sweepParameters.maxFrequencyHz
    val isLog = sweepParameters.spacing == AcousticFrequencySpacing.LOGARITHMIC
    val logMin = if (isLog) ln(fMin) else 0.0
    val logSpan = if (isLog) ln(fMax) - logMin else 0.0

    val attenuationScratch = DoubleArray(models.size)
    val samples = ArrayList<AttenuatedAcousticFrequencySample>(count)
    var maxTrans: AttenuatedAcousticFrequencySample? = null
    var minTrans: AttenuatedAcousticFrequencySample? = null
    var maxAbsorb: AttenuatedAcousticFrequencySample? = null
    var maxResidual = 0.0

    for (k in 0 until count) {
      val f = when {
        k == 0 -> fMin
        k == count - 1 -> fMax
        isLog -> exp(logMin + (k.toDouble() / (count - 1).toDouble()) * logSpan)
        else -> fMin + (k.toDouble() / (count - 1).toDouble()) * (fMax - fMin)
      }
      val sample = evaluateWithScratch(parameters, models, f, incidenceDirection, attenuationScratch)
      samples.add(sample)
      if (maxTrans == null || sample.transmissionMagnitude > maxTrans.transmissionMagnitude) {
        maxTrans = sample
      }
      if (minTrans == null || sample.transmissionMagnitude < minTrans.transmissionMagnitude) {
        minTrans = sample
      }
      if (maxAbsorb == null || sample.energyAbsorption > maxAbsorb.energyAbsorption) {
        maxAbsorb = sample
      }
      val absRes = abs(sample.energyBalanceResidual)
      if (absRes > maxResidual) maxResidual = absRes
    }

    return AttenuatedAcousticFrequencySweepResult(
      parameters = parameters,
      layerAttenuationModels = models,
      sweepParameters = sweepParameters,
      incidenceDirection = incidenceDirection,
      samples = samples,
      maxTransmissionSample = checkNotNull(maxTrans),
      minTransmissionSample = checkNotNull(minTrans),
      maxAbsorptionSample = checkNotNull(maxAbsorb),
      maxEnergyBalanceResidual = maxResidual,
    )
  }

  private fun validateModels(
    parameters: LayeredAcousticDuctParameters,
    layerAttenuationModels: List<AcousticAttenuationParameters>,
  ): List<AcousticAttenuationParameters> {
    val copy = layerAttenuationModels.toList()
    require(copy.size == parameters.layers.size) {
      "layerAttenuationModels size (${copy.size}) must equal layer count (${parameters.layers.size})"
    }
    return copy
  }

  private fun evaluateWithScratch(
    parameters: LayeredAcousticDuctParameters,
    models: List<AcousticAttenuationParameters>,
    frequencyHz: Double,
    incidenceDirection: AcousticIncidenceDirection,
    attenuationScratch: DoubleArray,
  ): AttenuatedAcousticFrequencySample {
    require(frequencyHz.isFinite() && frequencyHz >= 0.0) {
      "frequencyHz must be finite and >= 0 Hz, got $frequencyHz"
    }
    for (i in models.indices) {
      attenuationScratch[i] = models[i].attenuationAt(frequencyHz)
    }

    val raw = AcousticInterfaceAnalysis.evaluateComplexLayeredTransmission(
      parameters = parameters,
      frequencyHz = frequencyHz,
      layerAttenuationsNpPerM = attenuationScratch,
      incidenceDirection = incidenceDirection,
    )

    val rp = raw.reflectionCoefficient
    val tp = raw.transmissionCoefficient
    val rE = raw.energyReflection
    val tE = raw.energyTransmission
    val aE = raw.energyAbsorption
    require(rp.isFinite() && tp.isFinite()) {
      "complex scattering coefficients became non-finite at f=$frequencyHz Hz"
    }
    require(rE.isFinite() && tE.isFinite() && aE.isFinite()) {
      "energy fractions became non-finite at f=$frequencyHz Hz"
    }
    require(rE >= 0.0 && tE >= 0.0) {
      "energy reflection ($rE) and transmission ($tE) must be >= 0 at f=$frequencyHz Hz"
    }
    require(aE >= -MAX_NEGATIVE_ABSORPTION_TOLERANCE) {
      "physically invalid negative energy absorption ($aE) exceeds tolerance " +
        "(-$MAX_NEGATIVE_ABSORPTION_TOLERANCE) at f=$frequencyHz Hz (R_E=$rE, T_E=$tE)"
    }

    // Preserve raw energyAbsorption without clamping small negative floating-point rounding.
    val residual = (rE + tE + aE) - 1.0
    val layerAlphasSnapshot = ArrayList<Double>(attenuationScratch.size).apply {
      for (value in attenuationScratch) add(value)
    }

    return AttenuatedAcousticFrequencySample(
      frequencyHz = frequencyHz,
      angularFrequencyRadS = raw.angularFrequencyRadS,
      incidenceDirection = incidenceDirection,
      layerAttenuationsNpPerM = layerAlphasSnapshot,
      reflectionCoefficient = rp,
      transmissionCoefficient = tp,
      reflectionMagnitude = rp.magnitude,
      reflectionPhaseRad = rp.phaseRad,
      transmissionMagnitude = tp.magnitude,
      transmissionPhaseRad = tp.phaseRad,
      energyReflection = rE,
      energyTransmission = tE,
      energyAbsorption = aE,
      energyBalanceResidual = if (residual == 0.0) 0.0 else residual,
    )
  }
}
