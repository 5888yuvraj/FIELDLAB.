package com.example.physics.acoustics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Maximum sample count permitted in a layered transmission frequency sweep. */
const val MAX_ACOUSTIC_SWEEP_SAMPLES: Int = 2001

/** Direction of plane-wave incidence at an internal acoustic interface. */
enum class AcousticIncidenceDirection(val label: String) {
  FROM_LEFT("From Left (+x)"),
  FROM_RIGHT("From Right (−x)"),
}

/** Frequency sampling grid spacing mode for layered transmission sweeps. */
enum class AcousticFrequencySpacing(val label: String) {
  LINEAR("Linear"),
  LOGARITHMIC("Logarithmic"),
}

/**
 * Immutable complex number using the explicit time-harmonic convention `e^{+j ω t}`.
 *
 * A wave propagating toward `+x` therefore carries spatial factor `e^{-j k x}`, and a wave
 * propagating toward `−x` carries `e^{+j k x}`.
 */
data class ComplexNumber(
  val real: Double,
  val imag: Double,
) {
  val magnitude: Double get() = hypot(real, imag)
  val magnitudeSquared: Double get() = real * real + imag * imag
  val phaseRad: Double get() = atan2(imag, real)
  fun isFinite(): Boolean = real.isFinite() && imag.isFinite()

  operator fun plus(other: ComplexNumber): ComplexNumber =
    ComplexNumber(real + other.real, imag + other.imag)

  operator fun minus(other: ComplexNumber): ComplexNumber =
    ComplexNumber(real - other.real, imag - other.imag)

  operator fun times(other: ComplexNumber): ComplexNumber =
    ComplexNumber(real * other.real - imag * other.imag, real * other.imag + imag * other.real)

  operator fun times(scalar: Double): ComplexNumber =
    ComplexNumber(real * scalar, imag * scalar)

  /** Overflow-safe Smith's formula complex division. */
  operator fun div(other: ComplexNumber): ComplexNumber {
    val c = other.real
    val d = other.imag
    if (abs(c) >= abs(d)) {
      val r = d / c
      val denom = c + d * r
      return ComplexNumber((real + imag * r) / denom, (imag - real * r) / denom)
    } else {
      val r = c / d
      val denom = c * r + d
      return ComplexNumber((real * r + imag) / denom, (imag * r - real) / denom)
    }
  }

  companion object {
    val ZERO = ComplexNumber(0.0, 0.0)
    val ONE = ComplexNumber(1.0, 0.0)
    fun fromPolar(r: Double, angleRad: Double): ComplexNumber =
      ComplexNumber(r * cos(angleRad), r * sin(angleRad))
  }
}

/**
 * Analytical normal-incidence scattering result across a single lossless acoustic interface.
 *
 * For a plane wave incident from medium 1 (`Z₁`) into medium 2 (`Z₂`):
 * - `R_p = (Z₂ − Z₁) / (Z₂ + Z₁)`
 * - `T_p = 2 Z₂ / (Z₁ + Z₂)`
 * - `R_u = −R_p`
 * - `T_u = 2 Z₁ / (Z₁ + Z₂)`
 * - `R_E = R_p²`
 * - `T_E = 4 Z₁ Z₂ / (Z₁ + Z₂)²` (never computed as `T_p²`!)
 */
data class AcousticInterfaceAnalysisResult(
  val interfaceIndex: Int,
  val incidenceDirection: AcousticIncidenceDirection,
  val incidentLabel: String,
  val transmittedLabel: String,
  val incidentImpedance: Double,
  val transmittedImpedance: Double,
  val pressureReflection: Double,
  val pressureTransmission: Double,
  val velocityReflection: Double,
  val velocityTransmission: Double,
  val energyReflection: Double,
  val energyTransmission: Double,
  val energyBalanceResidual: Double,
)

/**
 * Validated sweep configuration for analytical frequency-domain transmission through layered
 * acoustic media (semi-infinite first and last media, finite intermediate layers).
 */
data class AcousticFrequencySweepParameters(
  val minFrequencyHz: Double,
  val maxFrequencyHz: Double,
  val sampleCount: Int,
  val spacing: AcousticFrequencySpacing = AcousticFrequencySpacing.LINEAR,
) {
  init {
    require(minFrequencyHz.isFinite() && maxFrequencyHz.isFinite()) {
      "frequencies must be finite (Hz)"
    }
    require(minFrequencyHz < maxFrequencyHz) {
      "minFrequencyHz ($minFrequencyHz) must be < maxFrequencyHz ($maxFrequencyHz)"
    }
    if (spacing == AcousticFrequencySpacing.LOGARITHMIC) {
      require(minFrequencyHz > 0.0) {
        "logarithmic sweep requires minFrequencyHz > 0 Hz, got $minFrequencyHz"
      }
    } else {
      require(minFrequencyHz >= 0.0) {
        "linear sweep requires minFrequencyHz >= 0 Hz, got $minFrequencyHz"
      }
    }
    require(sampleCount in 2..MAX_ACOUSTIC_SWEEP_SAMPLES) {
      "sampleCount must be in 2..$MAX_ACOUSTIC_SWEEP_SAMPLES, got $sampleCount"
    }
  }
}

/** Analytical steady-state harmonic response sample at a single frequency (`e^{+j ω t}`). */
data class AcousticFrequencySample(
  val frequencyHz: Double,
  val angularFrequencyRadS: Double,
  val reflectionCoefficient: ComplexNumber,
  val transmissionCoefficient: ComplexNumber,
  val reflectionMagnitude: Double,
  val reflectionPhaseRad: Double,
  val transmissionMagnitude: Double,
  val transmissionPhaseRad: Double,
  val energyReflection: Double,
  val energyTransmission: Double,
  val energyBalanceResidual: Double,
)

/** Result of an analytical layered transmission frequency sweep. Extrema are sampled on the grid. */
data class AcousticFrequencySweepResult(
  val parameters: AcousticFrequencySweepParameters,
  val samples: List<AcousticFrequencySample>,
  val maxTransmissionSample: AcousticFrequencySample,
  val minTransmissionSample: AcousticFrequencySample,
  val sampledMaximaFrequenciesHz: List<Double>,
  val sampledMinimaFrequenciesHz: List<Double>,
  val maxEnergyBalanceResidual: Double,
)

/**
 * Pure Kotlin analytical scattering and layered transmission analyzer.
 *
 * Time-harmonic convention: **`p'(x, t) = Re{ p̂(x) · e^{+j ω t} }`**, so forward (`+x`) propagation
 * has spatial factor `e^{-j k x}` with `k_i = ω / c_i` and layer phase `θ_i = ω L_i / c_i`.
 *
 * For multi-layer frequency-domain analysis, the first and last layers act as semi-infinite
 * incident and transmitted media; intermediate layers (thickness `L_i = N_i Δx`) produce full
 * multiple internal reflections via exact lossless wave propagation (no product-of-interfaces
 * approximation).
 */
object AcousticInterfaceAnalysis {

  /**
   * Computes overflow-safe normal-incidence plane-wave reflection and transmission coefficients
   * between [incidentImpedance] (`Z₁`) and [transmittedImpedance] (`Z₂`).
   */
  fun analyzeImpedances(
    incidentImpedance: Double,
    transmittedImpedance: Double,
    interfaceIndex: Int = 0,
    incidenceDirection: AcousticIncidenceDirection = AcousticIncidenceDirection.FROM_LEFT,
    incidentLabel: String = "Medium 1",
    transmittedLabel: String = "Medium 2",
  ): AcousticInterfaceAnalysisResult {
    require(incidentImpedance.isFinite() && incidentImpedance > 0.0) {
      "incidentImpedance must be finite and > 0 Pa*s/m, got $incidentImpedance"
    }
    require(transmittedImpedance.isFinite() && transmittedImpedance > 0.0) {
      "transmittedImpedance must be finite and > 0 Pa*s/m, got $transmittedImpedance"
    }

    // Overflow-safe ratio formulation: exact for extreme impedance mismatches (e.g. 1e150:1).
    val zMin = min(incidentImpedance, transmittedImpedance)
    val zMax = max(incidentImpedance, transmittedImpedance)
    val q = zMin / zMax
    val invOnePlusQ = 1.0 / (1.0 + q)
    val diffMag = (1.0 - q) * invOnePlusQ
    val rp = if (transmittedImpedance >= incidentImpedance) diffMag else -diffMag
    val tp = if (transmittedImpedance >= incidentImpedance) 2.0 * invOnePlusQ else 2.0 * q * invOnePlusQ
    val ru = -rp
    val tu = if (transmittedImpedance >= incidentImpedance) 2.0 * q * invOnePlusQ else 2.0 * invOnePlusQ
    val re = rp * rp
    val te = 4.0 * q * invOnePlusQ * invOnePlusQ
    val residual = (re + te) - 1.0

    return AcousticInterfaceAnalysisResult(
      interfaceIndex = interfaceIndex,
      incidenceDirection = incidenceDirection,
      incidentLabel = incidentLabel,
      transmittedLabel = transmittedLabel,
      incidentImpedance = incidentImpedance,
      transmittedImpedance = transmittedImpedance,
      pressureReflection = if (rp == 0.0) 0.0 else rp,
      pressureTransmission = tp,
      velocityReflection = if (ru == 0.0) 0.0 else ru,
      velocityTransmission = tu,
      energyReflection = if (re == 0.0) 0.0 else re,
      energyTransmission = te,
      energyBalanceResidual = if (residual == 0.0) 0.0 else residual,
    )
  }

  /** Analyzes a single internal interface of [parameters] for the requested incidence direction. */
  fun analyzeInterface(
    parameters: LayeredAcousticDuctParameters,
    interfaceIndex: Int,
    incidenceDirection: AcousticIncidenceDirection = AcousticIncidenceDirection.FROM_LEFT,
  ): AcousticInterfaceAnalysisResult {
    require(interfaceIndex in parameters.interfaces.indices) {
      "interfaceIndex $interfaceIndex out of bounds for ${parameters.interfaces.size} interface(s)"
    }
    val meta = parameters.interfaces[interfaceIndex]
    return if (incidenceDirection == AcousticIncidenceDirection.FROM_LEFT) {
      analyzeImpedances(
        incidentImpedance = meta.leftImpedance,
        transmittedImpedance = meta.rightImpedance,
        interfaceIndex = interfaceIndex,
        incidenceDirection = incidenceDirection,
        incidentLabel = meta.leftLabel,
        transmittedLabel = meta.rightLabel,
      )
    } else {
      analyzeImpedances(
        incidentImpedance = meta.rightImpedance,
        transmittedImpedance = meta.leftImpedance,
        interfaceIndex = interfaceIndex,
        incidenceDirection = incidenceDirection,
        incidentLabel = meta.rightLabel,
        transmittedLabel = meta.leftLabel,
      )
    }
  }

  /** Internal raw output of the shared normalized complex transfer-matrix solver. */
  internal data class ComplexTransferEvaluation(
    val angularFrequencyRadS: Double,
    val reflectionCoefficient: ComplexNumber,
    val transmissionCoefficient: ComplexNumber,
    val energyReflection: Double,
    val energyTransmission: Double,
    val energyAbsorption: Double,
  )

  /**
   * Shared normalized backward transfer-matrix solver supporting both lossless and attenuating
   * layered media under time-harmonic convention `e^{+j ω t}` (forward wave `e^{-j k x}`).
   *
   * Each finite interior layer uses the complex wavenumber `k_i = ω / c_i - j α_i` with phase
   * `θ_i = ω L_i / c_i` and attenuation factor `β_i = α_i L_i >= 0`. To prevent IEEE-754 overflow
   * of `cosh(β_i)` / `sinh(β_i)` at large attenuation (`β_i > 700`), `e^{β_i}` is factored out
   * analytically using `e^{-2 β_i}` and accumulated in `logScale`.
   *
   * Semi-infinite outer layers (`0` and `M - 1`) define the incident and transmitted reference
   * impedances (swapped for [AcousticIncidenceDirection.FROM_RIGHT]) and carry no finite
   * propagation thickness inside the matrix.
   */
  internal fun evaluateComplexLayeredTransmission(
    parameters: LayeredAcousticDuctParameters,
    frequencyHz: Double,
    layerAttenuationsNpPerM: DoubleArray?,
    incidenceDirection: AcousticIncidenceDirection,
  ): ComplexTransferEvaluation {
    require(frequencyHz.isFinite() && frequencyHz >= 0.0) {
      "frequencyHz must be finite and >= 0 Hz, got $frequencyHz"
    }
    val layers = parameters.layers
    if (layerAttenuationsNpPerM != null) {
      require(layerAttenuationsNpPerM.size == layers.size) {
        "layerAttenuationsNpPerM size (${layerAttenuationsNpPerM.size}) must equal layer count (${layers.size})"
      }
    }

    val omega = 2.0 * PI * frequencyHz
    val fromRight = incidenceDirection == AcousticIncidenceDirection.FROM_RIGHT
    val zIn = (if (fromRight) layers.last() else layers.first()).characteristicImpedance
    val zOut = (if (fromRight) layers.first() else layers.last()).characteristicImpedance

    // Use dimensionless impedance ratios relative to Z_ref = sqrt(Z_in * Z_out) to avoid overflow.
    val zRef = sqrt(zIn) * sqrt(zOut)
    val zInRel = zIn / zRef
    val zOutRel = zOut / zRef

    // Transmitted exit state: p_t = 1, v_t = Z_ref * u_t = 1 / zOutRel.
    var pR = 1.0
    var pI = 0.0
    var vR = 1.0 / zOutRel
    var vI = 0.0
    var logScale = 0.0

    // Propagate backward from the exit interface to the entrance interface across finite interior layers.
    val interiorCount = layers.size - 2
    for (step in 0 until interiorCount) {
      val i = if (fromRight) 1 + step else layers.size - 2 - step
      val layer = layers[i]
      val lengthI = parameters.layerLengthMeters(i)
      val theta = (omega * lengthI) / layer.soundSpeedMPerS
      val alpha = if (layerAttenuationsNpPerM != null) layerAttenuationsNpPerM[i] else 0.0
      require(alpha.isFinite() && alpha >= 0.0) {
        "attenuation at layer $i must be finite and >= 0 Np/m, got $alpha"
      }
      val beta = alpha * lengthI
      require(beta.isFinite() && beta >= 0.0) {
        "attenuation-length product beta at layer $i must be finite and >= 0 Np, got $beta"
      }

      val cosTheta = cos(theta)
      val sinTheta = sin(theta)

      // Exact overflow-safe factorization of exp(beta) from cos(theta - j*beta) and sin(theta - j*beta):
      //   cosh(beta) = exp(beta) * 0.5 * (1 + exp(-2*beta))
      //   sinh(beta) = exp(beta) * 0.5 * (1 - exp(-2*beta))
      // When beta == 0, c_s = cos(theta), s_s = sin(theta), logScale += 0 (identical to lossless case).
      val cSr: Double
      val cSi: Double
      val sSr: Double
      val sSi: Double
      if (beta == 0.0) {
        cSr = cosTheta
        cSi = 0.0
        sSr = sinTheta
        sSi = 0.0
      } else {
        val e2 = exp(-2.0 * beta)
        val cp = 0.5 * (1.0 + e2)
        val cm = 0.5 * (1.0 - e2)
        cSr = cosTheta * cp
        cSi = sinTheta * cm
        sSr = sinTheta * cp
        sSi = -cosTheta * cm
        logScale += beta
      }

      val zRel = layer.characteristicImpedance / zRef
      val invZRel = 1.0 / zRel

      // Under e^{+j ω t}: [p_L; v_L] = [c_s, j Z s_s; j s_s / Z, c_s] [p_R; v_R]
      // Note j * (sSr + j*sSi) = (-sSi) + j*sSr.
      val nextPR = (cSr * pR - cSi * pI) + zRel * (-sSi * vR - sSr * vI)
      val nextPI = (cSr * pI + cSi * pR) + zRel * (sSr * vR - sSi * vI)
      val nextVR = (cSr * vR - cSi * vI) + invZRel * (-sSi * pR - sSr * pI)
      val nextVI = (cSr * vI + cSi * vR) + invZRel * (sSr * pR - sSi * pI)

      val norm = max(hypot(nextPR, nextPI), hypot(nextVR, nextVI))
      require(norm.isFinite() && norm > 0.0) {
        "transfer-matrix state became invalid at layer $i (f=$frequencyHz Hz)"
      }
      if (norm > 1e6 || norm < 1e-6) {
        pR = nextPR / norm
        pI = nextPI / norm
        vR = nextVR / norm
        vI = nextVI / norm
        logScale += ln(norm)
      } else {
        pR = nextPR
        pI = nextPI
        vR = nextVR
        vI = nextVI
      }
    }

    // Decompose into incident and reflected waves in the incident semi-infinite medium:
    // p_inc = ½ (p_0 + zInRel * v_0), p_ref = ½ (p_0 - zInRel * v_0).
    val pInc = ComplexNumber(0.5 * (pR + zInRel * vR), 0.5 * (pI + zInRel * vI))
    val pRef = ComplexNumber(0.5 * (pR - zInRel * vR), 0.5 * (pI - zInRel * vI))

    val rp = pRef / pInc
    val invScale = exp(-logScale)
    val tpRaw = ComplexNumber.ONE / pInc
    val tp = ComplexNumber(tpRaw.real * invScale, tpRaw.imag * invScale)

    val rE = rp.magnitudeSquared
    // Energy transmission for plane waves: T_E = (Z_in / Z_out) |T_p|^2.
    val tE = (zInRel / zOutRel) * tp.magnitudeSquared
    val aE = 1.0 - rE - tE

    return ComplexTransferEvaluation(
      angularFrequencyRadS = omega,
      reflectionCoefficient = rp,
      transmissionCoefficient = tp,
      energyReflection = rE,
      energyTransmission = tE,
      energyAbsorption = if (aE == 0.0) 0.0 else aE,
    )
  }

  /**
   * Evaluates steady-state complex reflection `R_p(ω)` and transmission `T_p(ω)` through
   * [parameters] (semi-infinite first layer → finite intermediate layers → semi-infinite last
   * layer) using normalized backward transfer-matrix propagation.
   *
   * Convention: `e^{+j ω t}` (forward wave `e^{-j k x}`).
   * Scaling velocity by `Z_ref = √(Z_0 Z_out)` and renormalizing at each layer prevents overflow
   * even across very large impedance ratios.
   */
  fun evaluateLayeredTransmission(
    parameters: LayeredAcousticDuctParameters,
    frequencyHz: Double,
  ): AcousticFrequencySample {
    val result = evaluateComplexLayeredTransmission(
      parameters = parameters,
      frequencyHz = frequencyHz,
      layerAttenuationsNpPerM = null,
      incidenceDirection = AcousticIncidenceDirection.FROM_LEFT,
    )
    val residual = (result.energyReflection + result.energyTransmission) - 1.0

    return AcousticFrequencySample(
      frequencyHz = frequencyHz,
      angularFrequencyRadS = result.angularFrequencyRadS,
      reflectionCoefficient = result.reflectionCoefficient,
      transmissionCoefficient = result.transmissionCoefficient,
      reflectionMagnitude = result.reflectionCoefficient.magnitude,
      reflectionPhaseRad = result.reflectionCoefficient.phaseRad,
      transmissionMagnitude = result.transmissionCoefficient.magnitude,
      transmissionPhaseRad = result.transmissionCoefficient.phaseRad,
      energyReflection = result.energyReflection,
      energyTransmission = result.energyTransmission,
      energyBalanceResidual = if (residual == 0.0) 0.0 else residual,
    )
  }

  /**
   * Independent normalized recursive input-impedance / local-reflection evaluation for cross-checking
   * [evaluateLayeredTransmission] across 2, 3, and 4 layers.
   *
   * Convention: `e^{+j ω t}` (forward wave `e^{-j k x}`).
   * Computes `Γ_in = (Z_in - Z_0) / (Z_in + Z_0)` and the exact forward-wave transmission amplitude
   * without any `tan(θ)` singularity.
   */
  fun evaluateLayeredReflectionByImpedanceRecursion(
    parameters: LayeredAcousticDuctParameters,
    frequencyHz: Double,
  ): ComplexNumber {
    require(frequencyHz.isFinite() && frequencyHz >= 0.0) {
      "frequencyHz must be finite and >= 0 Hz, got $frequencyHz"
    }
    val omega = 2.0 * PI * frequencyHz
    val layers = parameters.layers
    val zInMedium = layers.first().characteristicImpedance
    val zRef = sqrt(zInMedium) * sqrt(layers.last().characteristicImpedance)

    // Work in dimensionless load reflection coefficient Γ_load relative to each layer's impedance.
    // Start with normalized load impedance Z_L = Z_out / Z_ref.
    var zLoadRel = ComplexNumber(layers.last().characteristicImpedance / zRef, 0.0)

    for (i in layers.size - 2 downTo 1) {
      val layer = layers[i]
      val zI = layer.characteristicImpedance / zRef
      val theta = (omega * parameters.layerLengthMeters(i)) / layer.soundSpeedMPerS
      val c = cos(theta)
      val s = sin(theta)

      // Exact singularity-free impedance transformation:
      // Z_in = Z_i * (Z_L cos θ + j Z_i sin θ) / (Z_i cos θ + j Z_L sin θ)
      val num = ComplexNumber(zLoadRel.real * c, zLoadRel.imag * c + zI * s)
      val den = ComplexNumber(zI * c - zLoadRel.imag * s, zLoadRel.real * s)
      zLoadRel = (num / den) * zI
    }

    val z0 = ComplexNumber(zInMedium / zRef, 0.0)
    return (zLoadRel - z0) / (zLoadRel + z0)
  }

  /** Computes an analytical frequency sweep over [sweepParameters]. */
  fun sweepLayeredTransmission(
    parameters: LayeredAcousticDuctParameters,
    sweepParameters: AcousticFrequencySweepParameters,
  ): AcousticFrequencySweepResult {
    val count = sweepParameters.sampleCount
    val fMin = sweepParameters.minFrequencyHz
    val fMax = sweepParameters.maxFrequencyHz
    val samples = ArrayList<AcousticFrequencySample>(count)

    var maxSample: AcousticFrequencySample? = null
    var minSample: AcousticFrequencySample? = null
    var maxResidual = 0.0

    val logMin = if (sweepParameters.spacing == AcousticFrequencySpacing.LOGARITHMIC) ln(fMin) else 0.0
    val logSpan = if (sweepParameters.spacing == AcousticFrequencySpacing.LOGARITHMIC) ln(fMax) - logMin else 0.0

    for (k in 0 until count) {
      val frac = k.toDouble() / (count - 1).toDouble()
      val f = when {
        k == 0 -> fMin
        k == count - 1 -> fMax
        sweepParameters.spacing == AcousticFrequencySpacing.LINEAR -> fMin + frac * (fMax - fMin)
        else -> exp(logMin + frac * logSpan)
      }
      val sample = evaluateLayeredTransmission(parameters, f)
      samples.add(sample)
      if (maxSample == null || sample.transmissionMagnitude > maxSample.transmissionMagnitude) {
        maxSample = sample
      }
      if (minSample == null || sample.transmissionMagnitude < minSample.transmissionMagnitude) {
        minSample = sample
      }
      val absRes = abs(sample.energyBalanceResidual)
      if (absRes > maxResidual) maxResidual = absRes
    }

    // Identify strict interior sampled local maxima and minima of |T_p(f)| (with small flat-region tolerance).
    val maxima = ArrayList<Double>()
    val minima = ArrayList<Double>()
    val eps = 1e-12
    for (k in 1 until count - 1) {
      val prev = samples[k - 1].transmissionMagnitude
      val cur = samples[k].transmissionMagnitude
      val next = samples[k + 1].transmissionMagnitude
      if (cur > prev + eps && cur >= next - eps && cur > min(prev, next) + eps && cur >= next) {
        maxima.add(samples[k].frequencyHz)
      } else if (cur < prev - eps && cur <= next + eps && cur < max(prev, next) - eps && cur <= next) {
        minima.add(samples[k].frequencyHz)
      }
    }

    return AcousticFrequencySweepResult(
      parameters = sweepParameters,
      samples = samples.toList(),
      maxTransmissionSample = checkNotNull(maxSample),
      minTransmissionSample = checkNotNull(minSample),
      sampledMaximaFrequenciesHz = maxima.toList(),
      sampledMinimaFrequenciesHz = minima.toList(),
      maxEnergyBalanceResidual = maxResidual,
    )
  }
}
