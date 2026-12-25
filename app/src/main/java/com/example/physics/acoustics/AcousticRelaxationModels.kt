package com.example.physics.acoustics

import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Validated, immutable parameters for a single causal Debye-type acoustic bulk-modulus relaxation
 * mechanism contributing the complex term:
 *
 * `Δᵢ · (j ω τᵢ) / (1 + j ω τᵢ)`
 *
 * under FieldLab's established time-harmonic convention **`e^{+j ω t}`** (forward wave `e^{-j k* x}`).
 *
 * - [strength] (`Δᵢ >= 0`, dimensionless): relaxation strength equal to `(K_{∞,i} - K_0) / K_0`.
 *   A value of `0.0` disables this mechanism's contribution (lossless).
 * - [relaxationTimeSeconds] (`τᵢ > 0`, `s`): characteristic relaxation time controlling the
 *   transition frequency `fᵢ = 1 / (2π τᵢ)` where `Im(K*)` peaks.
 */
data class AcousticRelaxationMechanism(
  val strength: Double,
  val relaxationTimeSeconds: Double,
) {
  init {
    require(strength.isFinite() && strength >= 0.0) {
      "relaxation strength Δ must be finite and >= 0, got $strength"
    }
    require(relaxationTimeSeconds.isFinite() && relaxationTimeSeconds > 0.0) {
      "relaxationTimeSeconds τ must be finite and > 0 s, got $relaxationTimeSeconds"
    }
  }

  /** Characteristic relaxation angular frequency `ωᵢ = 1 / τᵢ` (`rad/s`), if representable. */
  val characteristicAngularFrequencyRadS: Double
    get() = 1.0 / relaxationTimeSeconds

  /** Characteristic relaxation frequency `fᵢ = 1 / (2π τᵢ)` (`Hz`). */
  val characteristicFrequencyHz: Double
    get() = 1.0 / (2.0 * PI * relaxationTimeSeconds)
}

/**
 * Validated, immutable material descriptor for a generalized multi-relaxation acoustic medium
 * governed by the causal complex bulk-modulus law (under time convention `e^{+j ω t}`):
 *
 * ```
 * K₀    = ρ · c₀²
 * K*(ω) = K₀ · [ 1 + Σᵢ Δᵢ · (j ω τᵢ) / (1 + j ω τᵢ) ]
 * ```
 *
 * **Causal link between attenuation and dispersion:**
 * Each relaxation contribution `Δᵢ (jωτᵢ) / (1 + jωτᵢ) = Δᵢ [1 - 1 / (1 + jωτᵢ)]` has a single
 * simple pole at `ω = +j / τᵢ` in the upper half complex `ω`-plane. Under the `e^{+jωt}` Fourier
 * convention, the corresponding time-domain memory kernel is strictly zero for `t < 0` and decays
 * exponentially as `(Δᵢ / τᵢ) exp(-t / τᵢ)` for `t > 0`. Consequently, `K*(ω)` is analytic in the
 * closed lower half complex `ω`-plane (`Im(ω) ≤ 0`) and satisfies subtracted Kramers–Kronig
 * relations linking its real and imaginary parts. Any positive relaxation strength (`Δᵢ > 0`)
 * therefore necessarily produces both:
 * - energy dissipation / attenuation (`Im(K*) > 0`, `Im(k*) < 0`, `α = −Im(k*) > 0`), and
 * - normal positive phase-velocity dispersion (`c_p(ω)` rising smoothly from `c₀` at `ω → 0⁺`
 *   to `c_∞ = c₀ √(1 + Σᵢ Δᵢ)` at `ω → +∞`).
 *
 * **Modeling assumptions:**
 * - Homogeneous, isotropic, linear, passive fluid-like acoustic medium with constant real
 *   equilibrium density `ρ` (thermal/viscous bulk relaxation is lumped into `K*(ω)`).
 * - Steady-state frequency-domain response only (no time-domain convolution engine in Stage 6W).
 * - Discrete finite sum of positive-strength single-pole Debye relaxation processes.
 * - Does not model classical viscous shear boundary layers, wall losses, or non-linear effects.
 *
 * Internal primitive arrays are stored alongside the defensive immutable [mechanisms] list so
 * repeated frequency evaluations avoid per-call list/iterator overhead.
 */
class AcousticRelaxationMaterial(
  val densityKgPerM3: Double,
  val relaxedSoundSpeedMPerS: Double,
  mechanisms: List<AcousticRelaxationMechanism>,
  val label: String = "",
) {
  /** Immutable defensively copied list of one or more relaxation mechanisms. */
  val mechanisms: List<AcousticRelaxationMechanism> = mechanisms.toList()

  /** Validated relaxed medium wrapper using [densityKgPerM3] and [relaxedSoundSpeedMPerS]. */
  val relaxedMedium: AcousticMediumParameters

  /** Relaxed (low-frequency equilibrium) bulk modulus `K₀ = ρ · c₀²` (`Pa`). */
  val relaxedBulkModulusPa: Double

  /** Relaxed characteristic specific acoustic impedance `Z₀ = ρ · c₀` (`Pa·s/m`). */
  val relaxedCharacteristicImpedance: Double

  /** Sum of all relaxation strengths `Σᵢ Δᵢ` (dimensionless, `>= 0`). */
  val totalRelaxationStrength: Double

  /** Unrelaxed (high-frequency frozen) bulk modulus `K_∞ = K₀ (1 + Σᵢ Δᵢ)` (`Pa`). */
  val unrelaxedBulkModulusPa: Double

  /** Unrelaxed (high-frequency limit) sound speed `c_∞ = c₀ √(1 + Σᵢ Δᵢ)` (`m/s`). */
  val unrelaxedSoundSpeedMPerS: Double

  /** Unrelaxed (high-frequency limit) characteristic impedance `Z_∞ = ρ · c_∞` (`Pa·s/m`). */
  val unrelaxedCharacteristicImpedance: Double

  private val strengths: DoubleArray
  private val relaxationTimes: DoubleArray

  init {
    require(densityKgPerM3.isFinite() && densityKgPerM3 > 0.0) {
      "densityKgPerM3 must be finite and > 0 kg/m^3, got $densityKgPerM3"
    }
    require(relaxedSoundSpeedMPerS.isFinite() && relaxedSoundSpeedMPerS > 0.0) {
      "relaxedSoundSpeedMPerS must be finite and > 0 m/s, got $relaxedSoundSpeedMPerS"
    }
    require(this.mechanisms.isNotEmpty()) {
      "at least one relaxation mechanism is required"
    }

    relaxedMedium = AcousticMediumParameters(
      densityKgPerM3 = densityKgPerM3,
      soundSpeedMPerS = relaxedSoundSpeedMPerS,
    )
    relaxedCharacteristicImpedance = relaxedMedium.characteristicImpedance
    relaxedBulkModulusPa = relaxedMedium.bulkModulusPa

    val count = this.mechanisms.size
    strengths = DoubleArray(count)
    relaxationTimes = DoubleArray(count)
    var strengthSum = 0.0
    for (i in 0 until count) {
      val m = this.mechanisms[i]
      strengths[i] = m.strength
      relaxationTimes[i] = m.relaxationTimeSeconds
      strengthSum += m.strength
      require(strengthSum.isFinite() && strengthSum >= 0.0) {
        "sum of relaxation strengths overflowed or became invalid at mechanism $i: $strengthSum"
      }
    }
    totalRelaxationStrength = strengthSum

    val onePlusSum = 1.0 + strengthSum
    require(onePlusSum.isFinite() && onePlusSum >= 1.0) {
      "derived stiffness factor (1 + ΣΔᵢ) must be finite and >= 1, got $onePlusSum"
    }

    val kInf = relaxedBulkModulusPa * onePlusSum
    require(kInf.isFinite() && kInf > 0.0) {
      "derived unrelaxed bulk modulus K_∞ = K₀(1 + ΣΔᵢ) must be finite and > 0 Pa, got $kInf"
    }
    unrelaxedBulkModulusPa = kInf

    val cInf = relaxedSoundSpeedMPerS * sqrt(onePlusSum)
    require(cInf.isFinite() && cInf > 0.0) {
      "derived unrelaxed sound speed c_∞ = c₀√(1 + ΣΔᵢ) must be finite and > 0 m/s, got $cInf"
    }
    unrelaxedSoundSpeedMPerS = cInf

    val zInf = densityKgPerM3 * cInf
    require(zInf.isFinite() && zInf > 0.0) {
      "derived unrelaxed characteristic impedance Z_∞ = ρ·c_∞ must be finite and > 0 Pa·s/m, got $zInf"
    }
    unrelaxedCharacteristicImpedance = zInf
  }

  /** Number of configured relaxation mechanisms (`>= 1`). */
  val mechanismCount: Int get() = strengths.size

  /** True when all configured relaxation strengths are identically zero (lossless, non-dispersive). */
  val isLossless: Boolean get() = totalRelaxationStrength == 0.0

  internal fun strengthAt(index: Int): Double = strengths[index]

  internal fun relaxationTimeAt(index: Int): Double = relaxationTimes[index]

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is AcousticRelaxationMaterial) return false
    return densityKgPerM3 == other.densityKgPerM3 &&
      relaxedSoundSpeedMPerS == other.relaxedSoundSpeedMPerS &&
      label == other.label &&
      mechanisms == other.mechanisms
  }

  override fun hashCode(): Int {
    var result = densityKgPerM3.hashCode()
    result = 31 * result + relaxedSoundSpeedMPerS.hashCode()
    result = 31 * result + label.hashCode()
    result = 31 * result + mechanisms.hashCode()
    return result
  }

  override fun toString(): String =
    "AcousticRelaxationMaterial(rho=$densityKgPerM3, c0=$relaxedSoundSpeedMPerS, " +
      "mechanisms=${mechanisms.size}, sumDelta=$totalRelaxationStrength, label='$label')"

  companion object {
    /** Creates a lossless, non-dispersive material using a single zero-strength mechanism. */
    fun lossless(
      densityKgPerM3: Double,
      soundSpeedMPerS: Double,
      referenceRelaxationTimeSeconds: Double = 1.0,
      label: String = "",
    ): AcousticRelaxationMaterial = AcousticRelaxationMaterial(
      densityKgPerM3 = densityKgPerM3,
      relaxedSoundSpeedMPerS = soundSpeedMPerS,
      mechanisms = listOf(
        AcousticRelaxationMechanism(
          strength = 0.0,
          relaxationTimeSeconds = referenceRelaxationTimeSeconds,
        ),
      ),
      label = label,
    )

    /** Convenience factory for a single-mechanism Debye relaxation medium. */
    fun singleRelaxation(
      densityKgPerM3: Double,
      relaxedSoundSpeedMPerS: Double,
      strength: Double,
      relaxationTimeSeconds: Double,
      label: String = "",
    ): AcousticRelaxationMaterial = AcousticRelaxationMaterial(
      densityKgPerM3 = densityKgPerM3,
      relaxedSoundSpeedMPerS = relaxedSoundSpeedMPerS,
      mechanisms = listOf(
        AcousticRelaxationMechanism(
          strength = strength,
          relaxationTimeSeconds = relaxationTimeSeconds,
        ),
      ),
      label = label,
    )
  }
}

/**
 * Immutable steady-state material response of an [AcousticRelaxationMaterial] evaluated at a
 * single frequency under the `e^{+j ω t}` convention (forward propagation `e^{-j k* x}`).
 *
 * Quantities satisfy (for positive frequencies):
 * - `Re(Z*) > 0`, `Im(Z*) >= 0`
 * - `Re(k*) > 0`, `Im(k*) <= 0`
 * - `attenuationNpPerM = −Im(k*) >= 0` (returned directly, never clamped to hide negative values)
 * - `phaseVelocityMPerS = ω / Re(k*)` (equals the exact `ω → 0⁺` limit `c₀` at `f = 0 Hz`)
 */
data class AcousticRelaxationSample(
  val frequencyHz: Double,
  val angularFrequencyRadS: Double,
  val normalizedModulus: ComplexNumber,
  val bulkModulus: ComplexNumber,
  val characteristicImpedance: ComplexNumber,
  val wavenumber: ComplexNumber,
  val attenuationNpPerM: Double,
  val phaseVelocityMPerS: Double,
)

/**
 * Reusable mutable buffer for zero-allocation repeated evaluations via
 * [AcousticRelaxationAnalysis.evaluateInto].
 *
 * Designed for future layered transfer-matrix and sweep loops where allocating an
 * [AcousticRelaxationSample] and multiple [ComplexNumber] instances per frequency would be
 * undesirable.
 */
class AcousticRelaxationResultBuffer {
  var frequencyHz: Double = 0.0
    internal set
  var angularFrequencyRadS: Double = 0.0
    internal set
  var normalizedModulusReal: Double = 0.0
    internal set
  var normalizedModulusImag: Double = 0.0
    internal set
  var bulkModulusReal: Double = 0.0
    internal set
  var bulkModulusImag: Double = 0.0
    internal set
  var impedanceReal: Double = 0.0
    internal set
  var impedanceImag: Double = 0.0
    internal set
  var wavenumberReal: Double = 0.0
    internal set
  var wavenumberImag: Double = 0.0
    internal set
  var attenuationNpPerM: Double = 0.0
    internal set
  var phaseVelocityMPerS: Double = 0.0
    internal set

  /** Copies the current primitive buffer values into an immutable [AcousticRelaxationSample]. */
  fun toSample(): AcousticRelaxationSample = AcousticRelaxationSample(
    frequencyHz = frequencyHz,
    angularFrequencyRadS = angularFrequencyRadS,
    normalizedModulus = ComplexNumber(normalizedModulusReal, normalizedModulusImag),
    bulkModulus = ComplexNumber(bulkModulusReal, bulkModulusImag),
    characteristicImpedance = ComplexNumber(impedanceReal, impedanceImag),
    wavenumber = ComplexNumber(wavenumberReal, wavenumberImag),
    attenuationNpPerM = attenuationNpPerM,
    phaseVelocityMPerS = phaseVelocityMPerS,
  )
}

/** Result of evaluating an [AcousticRelaxationMaterial] over an [AcousticFrequencySweepParameters] grid. */
data class AcousticRelaxationSweepResult(
  val material: AcousticRelaxationMaterial,
  val sweepParameters: AcousticFrequencySweepParameters,
  val samples: List<AcousticRelaxationSample>,
)
