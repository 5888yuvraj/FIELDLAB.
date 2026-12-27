package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

private fun canonicalizeZero(value: Double): Double = if (abs(value) == 0.0) 0.0 else value

/** Active sub-experiment inside W27 — Superposition Principle. */
enum class WaveSuperpositionSubMode(val label: String) {
  /** Two or more sinusoidal traveling waves summed algebraically: `y_R(x,t) = Σ y_i(x,t)`. */
  SINUSOIDAL("Waves"),

  /** Two coherent 2D point sources producing spatial constructive/destructive interference fringes. */
  COHERENT_SOURCES("Sources"),

  /** Overlapping Gaussian pulses propagating independently before, during, and after collision. */
  PULSES("Pulses"),
}

/** Qualitative interference regime classification. */
enum class InterferenceClassification(val label: String) {
  CONSTRUCTIVE("Constructive"),
  DESTRUCTIVE("Destructive"),
  PARTIAL("Partial"),
  ZERO("Zero (A = 0)"),
}

/** Specification of one sinusoidal traveling wave `y(x,t) = A sin(kx + s ωt + φ)`. */
data class SuperpositionWaveComponent(
  val amplitudeM: Double,
  val wavelengthM: Double,
  val frequencyHz: Double,
  val phaseRad: Double = 0.0,
  val direction: WavePropagationDirection = WavePropagationDirection.RIGHT,
) {
  init {
    require(amplitudeM.isFinite() && amplitudeM >= 0.0) {
      "amplitudeM must be finite and >= 0 m, got $amplitudeM"
    }
    require(wavelengthM.isFinite() && wavelengthM > 0.0) {
      "wavelengthM must be finite and > 0 m, got $wavelengthM"
    }
    require(frequencyHz.isFinite() && frequencyHz >= 0.0) {
      "frequencyHz must be finite and >= 0 Hz, got $frequencyHz"
    }
    require(phaseRad.isFinite()) { "phaseRad must be finite, got $phaseRad" }
  }

  val waveNumberRadPerM: Double get() = 2.0 * PI / wavelengthM
  val angularFrequencyRadPerS: Double get() = 2.0 * PI * frequencyHz
  val waveSpeedMPerS: Double get() = wavelengthM * frequencyHz
  val omegaSign: Double get() = if (direction == WavePropagationDirection.RIGHT) -1.0 else 1.0

  fun evaluate(xM: Double, tSeconds: Double): Double {
    require(xM.isFinite() && tSeconds.isFinite()) { "xM and tSeconds must be finite" }
    if (amplitudeM == 0.0) return 0.0
    val theta = waveNumberRadPerM * xM + omegaSign * angularFrequencyRadPerS * tSeconds + phaseRad
    return canonicalizeZero(amplitudeM * sin(theta))
  }
}

/** Specification of a Gaussian traveling pulse `y(x,t) = A exp(-((x - x_c(t))²)/(2σ²))`. */
data class WavePulseComponent(
  /** Signed amplitude (positive = crest, negative = trough). */
  val signedAmplitudeM: Double,
  /** Initial pulse center `x₀` (m) at `t = 0`. */
  val initialCenterM: Double,
  /** Gaussian width parameter `σ` (m). */
  val widthSigmaM: Double,
  /** Propagation speed `v ≥ 0` (m/s). */
  val speedMPerS: Double,
  val direction: WavePropagationDirection = WavePropagationDirection.RIGHT,
) {
  init {
    require(signedAmplitudeM.isFinite()) { "signedAmplitudeM must be finite" }
    require(initialCenterM.isFinite()) { "initialCenterM must be finite" }
    require(widthSigmaM.isFinite() && widthSigmaM > 0.0) {
      "widthSigmaM must be finite and > 0 m, got $widthSigmaM"
    }
    require(speedMPerS.isFinite() && speedMPerS >= 0.0) {
      "speedMPerS must be finite and >= 0 m/s, got $speedMPerS"
    }
  }

  val signedVelocityMPerS: Double
    get() = if (direction == WavePropagationDirection.RIGHT) speedMPerS else -speedMPerS

  fun centerAt(tSeconds: Double): Double = initialCenterM + signedVelocityMPerS * tSeconds

  fun evaluate(xM: Double, tSeconds: Double): Double {
    require(xM.isFinite() && tSeconds.isFinite()) { "xM and tSeconds must be finite" }
    if (signedAmplitudeM == 0.0) return 0.0
    val dx = xM - centerAt(tSeconds)
    val exponent = -(dx * dx) / (2.0 * widthSigmaM * widthSigmaM)
    val valOut = if (exponent < -700.0) 0.0 else signedAmplitudeM * exp(exponent)
    return canonicalizeZero(valOut)
  }
}

/** Configuration for two coherent 2D point sources `S₁ = (0, −d/2)` and `S₂ = (0, +d/2)`. */
data class CoherentSourcesParameters(
  val sourceSeparationM: Double = DEFAULT_SEPARATION_M,
  val wavelengthM: Double = DEFAULT_WAVELENGTH_M,
  val amplitude1M: Double = 0.6,
  val amplitude2M: Double = 0.6,
  /** Phase offset `φ₂ − φ₁` (rad). `0` = coherent in-phase sources. */
  val relativePhaseRad: Double = 0.0,
  val observationXM: Double = 6.0,
  val observationYM: Double = 1.5,
) {
  init {
    require(sourceSeparationM.isFinite() && sourceSeparationM >= 0.0) {
      "sourceSeparationM must be finite and >= 0 m, got $sourceSeparationM"
    }
    require(wavelengthM.isFinite() && wavelengthM > 0.0) {
      "wavelengthM must be finite and > 0 m, got $wavelengthM"
    }
    require(amplitude1M.isFinite() && amplitude1M >= 0.0) {
      "amplitude1M must be finite and >= 0 m"
    }
    require(amplitude2M.isFinite() && amplitude2M >= 0.0) {
      "amplitude2M must be finite and >= 0 m"
    }
    require(relativePhaseRad.isFinite()) { "relativePhaseRad must be finite" }
    require(observationXM.isFinite() && observationYM.isFinite()) {
      "observation coordinates must be finite"
    }
  }

  companion object {
    const val DEFAULT_SEPARATION_M = 3.0
    const val DEFAULT_WAVELENGTH_M = 1.5
  }
}

/** Exact interference readout at a single point `(x, y)` for two coherent point sources. */
data class CoherentPointEvaluation(
  val xM: Double,
  val yM: Double,
  val r1M: Double,
  val r2M: Double,
  /** Signed path difference `Δr = r₂ − r₁` (m). */
  val pathDifferenceM: Double,
  /** Total phase difference `Δφ = (2π/λ)·Δr + (φ₂ − φ₁)` (rad), unwrapped. */
  val totalPhaseDifferenceRad: Double,
  /** Wrapped phase difference `∈ (−π, π]`. */
  val wrappedPhaseDifferenceRad: Double,
  /** Path-difference order `Δr / λ` (dimensionless). */
  val orderM: Double,
  /** Resultant amplitude `A_R = √(A₁² + A₂² + 2 A₁ A₂ cos(Δφ))` (m). */
  val resultantAmplitudeM: Double,
  val maxPossibleAmplitudeM: Double,
  val minPossibleAmplitudeM: Double,
  val classification: InterferenceClassification,
)

/** Analytical summary for two equal-frequency, same-direction sinusoidal traveling waves. */
data class TwoWaveResultantSummary(
  val isUniformFrequencyAndDirection: Boolean,
  val phaseDifferenceRad: Double?,
  val wrappedPhaseDifferenceRad: Double?,
  val resultantAmplitudeM: Double?,
  val resultantPhaseRad: Double?,
  val maxPossibleAmplitudeM: Double,
  val minPossibleAmplitudeM: Double,
  val classification: InterferenceClassification,
)

/** Instantaneous algebraic superposition sample at `(x, t)`. */
data class SuperpositionWaveSample(
  val xM: Double,
  val tSeconds: Double,
  val components: List<Double>,
  /** Exact algebraic sum `y_R(x, t) = Σ y_i(x, t)`. */
  val resultantM: Double,
)

/**
 * Pure Kotlin/JVM analytical engine for W27 — Superposition Principle (Curriculum W46).
 *
 * Covers:
 * - Linear superposition `y_R(x,t) = Σ y_i(x,t)` for two or multiple traveling waves.
 * - Resultant amplitude `A_R = √(A₁² + A₂² + 2 A₁ A₂ cos(Δφ))` for equal-frequency coherent waves.
 * - Unequal amplitudes, different frequencies/wavelengths, and opposite propagation directions.
 * - Two-coherent-source spatial interference from path difference `Δr = r₂ − r₁`.
 * - Overlapping Gaussian pulses continuing independently after overlap.
 *
 * Reuses [WavePropagationDirection] and [WaveDisplacementPhaseParameters.wrapMinusPiToPi].
 */
class WaveSuperpositionEngine(
  initialWaves: List<SuperpositionWaveComponent> = constructiveTwoWave(),
  initialPulses: List<WavePulseComponent> = oppositePulsesConstructive(),
  initialCoherent: CoherentSourcesParameters = CoherentSourcesParameters(),
) {
  var subMode: WaveSuperpositionSubMode = WaveSuperpositionSubMode.SINUSOIDAL
  var waves: List<SuperpositionWaveComponent> = initialWaves.toList()
    private set
  var pulses: List<WavePulseComponent> = initialPulses.toList()
    private set
  var coherentParameters: CoherentSourcesParameters = initialCoherent
    private set
  var timeSeconds: Double = 0.0
    private set

  fun configureWaves(newWaves: List<SuperpositionWaveComponent>, resetTime: Boolean = false) {
    require(newWaves.isNotEmpty()) { "At least one wave component is required" }
    waves = newWaves.toList()
    if (resetTime) timeSeconds = 0.0
  }

  fun configurePulses(newPulses: List<WavePulseComponent>, resetTime: Boolean = true) {
    require(newPulses.isNotEmpty()) { "At least one pulse component is required" }
    pulses = newPulses.toList()
    if (resetTime) timeSeconds = 0.0
  }

  fun configureCoherent(newParams: CoherentSourcesParameters) {
    coherentParameters = newParams
  }

  fun reset() {
    timeSeconds = 0.0
  }

  fun setTime(tSeconds: Double) {
    require(tSeconds.isFinite() && tSeconds >= 0.0) { "tSeconds must be finite and >= 0" }
    timeSeconds = tSeconds
  }

  /** Advances simulation clock deterministically. Returns `false` if invalid step. */
  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val next = timeSeconds + dtSeconds
    if (!next.isFinite() || next <= timeSeconds) return false
    timeSeconds = next
    return true
  }

  /** Evaluates the algebraic sum of active sinusoidal waves at `(xM, tSeconds)`. */
  fun evaluateWaves(xM: Double, tSeconds: Double = timeSeconds): SuperpositionWaveSample {
    val vals = waves.map { it.evaluate(xM, tSeconds) }
    var sum = 0.0
    for (v in vals) sum += v
    return SuperpositionWaveSample(
      xM = xM,
      tSeconds = tSeconds,
      components = vals,
      resultantM = canonicalizeZero(sum),
    )
  }

  /** Evaluates the algebraic sum of active pulses at `(xM, tSeconds)`. */
  fun evaluatePulses(xM: Double, tSeconds: Double = timeSeconds): SuperpositionWaveSample {
    val vals = pulses.map { it.evaluate(xM, tSeconds) }
    var sum = 0.0
    for (v in vals) sum += v
    return SuperpositionWaveSample(
      xM = xM,
      tSeconds = tSeconds,
      components = vals,
      resultantM = canonicalizeZero(sum),
    )
  }

  /** Samples active sinusoidal waves across `[xStartM, xEndM]`. */
  fun sampleWaveProfile(
    xStartM: Double,
    xEndM: Double,
    sampleCount: Int = DEFAULT_PROFILE_SAMPLES,
    tSeconds: Double = timeSeconds,
  ): List<SuperpositionWaveSample> = sampleRange(xStartM, xEndM, sampleCount) { x -> evaluateWaves(x, tSeconds) }

  /** Samples active pulses across `[xStartM, xEndM]`. */
  fun samplePulseProfile(
    xStartM: Double,
    xEndM: Double,
    sampleCount: Int = DEFAULT_PROFILE_SAMPLES,
    tSeconds: Double = timeSeconds,
  ): List<SuperpositionWaveSample> = sampleRange(xStartM, xEndM, sampleCount) { x -> evaluatePulses(x, tSeconds) }

  /**
   * Computes exact closed-form resultant amplitude and phase for the first two waves when they
   * share the same frequency, wavelength, and propagation direction.
   * Returns `isUniformFrequencyAndDirection = false` otherwise (since instantaneous addition
   * still holds, but no single stationary amplitude `A_R` represents the combined wave).
   */
  fun analyzeTwoWaveResultant(): TwoWaveResultantSummary {
    val w1 = waves.getOrNull(0)
    val w2 = waves.getOrNull(1)
    if (w1 == null || w2 == null) {
      val amp = w1?.amplitudeM ?: 0.0
      return TwoWaveResultantSummary(
        isUniformFrequencyAndDirection = true,
        phaseDifferenceRad = 0.0,
        wrappedPhaseDifferenceRad = 0.0,
        resultantAmplitudeM = amp,
        resultantPhaseRad = w1?.phaseRad ?: 0.0,
        maxPossibleAmplitudeM = amp,
        minPossibleAmplitudeM = amp,
        classification = if (amp == 0.0) InterferenceClassification.ZERO else InterferenceClassification.CONSTRUCTIVE,
      )
    }

    val maxAmp = w1.amplitudeM + w2.amplitudeM
    val minAmp = abs(w1.amplitudeM - w2.amplitudeM)
    val sameFreq = abs(w1.frequencyHz - w2.frequencyHz) <= FREQ_TOL_HZ
    val sameWavelength = abs(w1.wavelengthM - w2.wavelengthM) <= WAVELENGTH_TOL_M
    val sameDir = w1.direction == w2.direction

    if (waves.size != 2 || !sameFreq || !sameWavelength || !sameDir) {
      return TwoWaveResultantSummary(
        isUniformFrequencyAndDirection = false,
        phaseDifferenceRad = null,
        wrappedPhaseDifferenceRad = null,
        resultantAmplitudeM = null,
        resultantPhaseRad = null,
        maxPossibleAmplitudeM = maxAmp,
        minPossibleAmplitudeM = minAmp,
        classification = if (maxAmp == 0.0) InterferenceClassification.ZERO else InterferenceClassification.PARTIAL,
      )
    }

    val deltaPhi = w2.phaseRad - w1.phaseRad
    val wrapped = WaveDisplacementPhaseParameters.wrapMinusPiToPi(deltaPhi)
    val aR = resultantAmplitude(w1.amplitudeM, w2.amplitudeM, deltaPhi)
    val re = w1.amplitudeM * cos(w1.phaseRad) + w2.amplitudeM * cos(w2.phaseRad)
    val im = w1.amplitudeM * sin(w1.phaseRad) + w2.amplitudeM * sin(w2.phaseRad)
    val phiR = if (aR <= AMP_EPS) 0.0 else canonicalizeZero(atan2(im, re))

    return TwoWaveResultantSummary(
      isUniformFrequencyAndDirection = true,
      phaseDifferenceRad = canonicalizeZero(deltaPhi),
      wrappedPhaseDifferenceRad = canonicalizeZero(wrapped),
      resultantAmplitudeM = aR,
      resultantPhaseRad = phiR,
      maxPossibleAmplitudeM = maxAmp,
      minPossibleAmplitudeM = minAmp,
      classification = classifyInterference(w1.amplitudeM, w2.amplitudeM, deltaPhi),
    )
  }

  /** Evaluates two-coherent-source interference at `(xM, yM)`. */
  fun evaluateCoherentPoint(
    xM: Double = coherentParameters.observationXM,
    yM: Double = coherentParameters.observationYM,
  ): CoherentPointEvaluation {
    val c = coherentParameters
    val halfD = c.sourceSeparationM * 0.5
    val r1 = hypot(xM, yM + halfD)
    val r2 = hypot(xM, yM - halfD)
    val pathDiff = r2 - r1
    val k = 2.0 * PI / c.wavelengthM
    // Path difference Δr = r₂ − r₁ produces phase lag −k·Δr for Wave 2 relative to Wave 1:
    // θ₂ − θ₁ = (k r₂ − ωt + φ₂) − (k r₁ − ωt + φ₁) = k·Δr + (φ₂ − φ₁)
    val deltaPhi = k * pathDiff + c.relativePhaseRad
    val wrapped = WaveDisplacementPhaseParameters.wrapMinusPiToPi(deltaPhi)
    val aR = resultantAmplitude(c.amplitude1M, c.amplitude2M, deltaPhi)
    val order = pathDiff / c.wavelengthM

    return CoherentPointEvaluation(
      xM = xM,
      yM = yM,
      r1M = r1,
      r2M = r2,
      pathDifferenceM = canonicalizeZero(pathDiff),
      totalPhaseDifferenceRad = canonicalizeZero(deltaPhi),
      wrappedPhaseDifferenceRad = canonicalizeZero(wrapped),
      orderM = canonicalizeZero(order),
      resultantAmplitudeM = aR,
      maxPossibleAmplitudeM = c.amplitude1M + c.amplitude2M,
      minPossibleAmplitudeM = abs(c.amplitude1M - c.amplitude2M),
      classification = classifyInterference(c.amplitude1M, c.amplitude2M, deltaPhi),
    )
  }

  private fun sampleRange(
    xStartM: Double,
    xEndM: Double,
    sampleCount: Int,
    eval: (Double) -> SuperpositionWaveSample,
  ): List<SuperpositionWaveSample> {
    require(xStartM.isFinite() && xEndM.isFinite() && xEndM > xStartM) { "Invalid spatial range" }
    require(sampleCount >= 2) { "sampleCount must be >= 2" }
    val span = xEndM - xStartM
    val denom = (sampleCount - 1).toDouble()
    val out = ArrayList<SuperpositionWaveSample>(sampleCount)
    for (i in 0 until sampleCount) {
      out.add(eval(xStartM + span * (i / denom)))
    }
    return out
  }

  companion object {
    const val DEFAULT_PROFILE_SAMPLES: Int = 150
    private const val AMP_EPS: Double = 1e-12
    private const val FREQ_TOL_HZ: Double = 1e-9
    private const val WAVELENGTH_TOL_M: Double = 1e-9
    private const val PHASE_TOL_RAD: Double = 8.0 * PI / 180.0

    /**
     * Exact resultant amplitude formula for two coherent equal-frequency sinusoidal waves:
     * `A_R = √(A₁² + A₂² + 2 A₁ A₂ cos(Δφ))`.
     */
    fun resultantAmplitude(amplitude1M: Double, amplitude2M: Double, phaseDifferenceRad: Double): Double {
      require(amplitude1M.isFinite() && amplitude1M >= 0.0) { "amplitude1M must be finite and >= 0" }
      require(amplitude2M.isFinite() && amplitude2M >= 0.0) { "amplitude2M must be finite and >= 0" }
      require(phaseDifferenceRad.isFinite()) { "phaseDifferenceRad must be finite" }
      val inside = amplitude1M * amplitude1M + amplitude2M * amplitude2M +
        2.0 * amplitude1M * amplitude2M * cos(phaseDifferenceRad)
      return canonicalizeZero(sqrt(inside.coerceAtLeast(0.0)))
    }

    /** Classifies phase difference `Δφ` as constructive, destructive, partial, or zero. */
    fun classifyInterference(
      amplitude1M: Double,
      amplitude2M: Double,
      phaseDifferenceRad: Double,
    ): InterferenceClassification {
      if (amplitude1M <= AMP_EPS && amplitude2M <= AMP_EPS) return InterferenceClassification.ZERO
      val wrapped = abs(WaveDisplacementPhaseParameters.wrapMinusPiToPi(phaseDifferenceRad))
      return when {
        wrapped <= PHASE_TOL_RAD -> InterferenceClassification.CONSTRUCTIVE
        abs(wrapped - PI) <= PHASE_TOL_RAD -> InterferenceClassification.DESTRUCTIVE
        else -> InterferenceClassification.PARTIAL
      }
    }

    /** Helper returning nearest integer fringe order `m` for path difference `Δr / λ`. */
    fun nearestConstructiveOrder(pathDifferenceM: Double, wavelengthM: Double): Int {
      require(wavelengthM.isFinite() && wavelengthM > 0.0) { "wavelengthM must be > 0" }
      return round(pathDifferenceM / wavelengthM).toInt()
    }

    fun constructiveTwoWave(): List<SuperpositionWaveComponent> = listOf(
      SuperpositionWaveComponent(amplitudeM = 0.55, wavelengthM = 4.0, frequencyHz = 0.5, phaseRad = 0.0),
      SuperpositionWaveComponent(amplitudeM = 0.55, wavelengthM = 4.0, frequencyHz = 0.5, phaseRad = 0.0),
    )

    fun destructiveTwoWave(): List<SuperpositionWaveComponent> = listOf(
      SuperpositionWaveComponent(amplitudeM = 0.60, wavelengthM = 4.0, frequencyHz = 0.5, phaseRad = 0.0),
      SuperpositionWaveComponent(amplitudeM = 0.60, wavelengthM = 4.0, frequencyHz = 0.5, phaseRad = PI),
    )

    fun partialUnequalTwoWave(): List<SuperpositionWaveComponent> = listOf(
      SuperpositionWaveComponent(amplitudeM = 0.70, wavelengthM = 4.0, frequencyHz = 0.5, phaseRad = 0.0),
      SuperpositionWaveComponent(amplitudeM = 0.40, wavelengthM = 4.0, frequencyHz = 0.5, phaseRad = PI),
    )

    fun differentFrequencyWaves(): List<SuperpositionWaveComponent> = listOf(
      SuperpositionWaveComponent(amplitudeM = 0.55, wavelengthM = 4.0, frequencyHz = 0.5, phaseRad = 0.0),
      SuperpositionWaveComponent(amplitudeM = 0.45, wavelengthM = 2.4, frequencyHz = 0.85, phaseRad = 0.3),
    )

    fun multiWaveHarmonicStack(): List<SuperpositionWaveComponent> = listOf(
      SuperpositionWaveComponent(amplitudeM = 0.60, wavelengthM = 6.0, frequencyHz = 0.4, phaseRad = 0.0),
      SuperpositionWaveComponent(amplitudeM = 0.25, wavelengthM = 2.0, frequencyHz = 1.2, phaseRad = 0.0),
      SuperpositionWaveComponent(amplitudeM = 0.14, wavelengthM = 1.2, frequencyHz = 2.0, phaseRad = 0.0),
    )

    fun oppositePulsesConstructive(): List<WavePulseComponent> = listOf(
      WavePulseComponent(signedAmplitudeM = 0.65, initialCenterM = 2.5, widthSigmaM = 0.65, speedMPerS = 2.0, direction = WavePropagationDirection.RIGHT),
      WavePulseComponent(signedAmplitudeM = 0.55, initialCenterM = 9.5, widthSigmaM = 0.65, speedMPerS = 2.0, direction = WavePropagationDirection.LEFT),
    )

    fun oppositePulsesDestructive(): List<WavePulseComponent> = listOf(
      WavePulseComponent(signedAmplitudeM = 0.65, initialCenterM = 2.5, widthSigmaM = 0.65, speedMPerS = 2.0, direction = WavePropagationDirection.RIGHT),
      WavePulseComponent(signedAmplitudeM = -0.65, initialCenterM = 9.5, widthSigmaM = 0.65, speedMPerS = 2.0, direction = WavePropagationDirection.LEFT),
    )

    fun sameDirectionPulsesOvertake(): List<WavePulseComponent> = listOf(
      WavePulseComponent(signedAmplitudeM = 0.60, initialCenterM = 2.0, widthSigmaM = 0.60, speedMPerS = 2.8, direction = WavePropagationDirection.RIGHT),
      WavePulseComponent(signedAmplitudeM = 0.45, initialCenterM = 4.6, widthSigmaM = 0.70, speedMPerS = 1.2, direction = WavePropagationDirection.RIGHT),
    )
  }
}
