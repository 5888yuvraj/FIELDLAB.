package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Validated parameters for the collinear superposition (beats) of two harmonic oscillations:
 * - `x₁(t) = A₁ cos(ω₁ t + φ₁)` with `ω₁ = 2π f₁`
 * - `x₂(t) = A₂ cos(ω₂ t + φ₂)` with `ω₂ = 2π f₂`
 * - `x(t)  = x₁(t) + x₂(t)`
 */
data class BeatsParameters(
  val amplitude1M: Double = DEFAULT_AMPLITUDE_M,
  val amplitude2M: Double = DEFAULT_AMPLITUDE_M,
  val frequency1Hz: Double = DEFAULT_FREQUENCY_1_HZ,
  val frequency2Hz: Double = DEFAULT_FREQUENCY_2_HZ,
  val phase1Rad: Double = 0.0,
  val phase2Rad: Double = 0.0,
) {
  init {
    require(amplitude1M.isFinite() && amplitude1M >= 0.0) {
      "A₁ must be finite and >= 0 m, got $amplitude1M"
    }
    require(amplitude2M.isFinite() && amplitude2M >= 0.0) {
      "A₂ must be finite and >= 0 m, got $amplitude2M"
    }
    require(frequency1Hz.isFinite() && frequency1Hz > 0.0) {
      "f₁ must be finite and > 0 Hz, got $frequency1Hz"
    }
    require(frequency2Hz.isFinite() && frequency2Hz > 0.0) {
      "f₂ must be finite and > 0 Hz, got $frequency2Hz"
    }
    require(phase1Rad.isFinite()) { "φ₁ must be finite, got $phase1Rad" }
    require(phase2Rad.isFinite()) { "φ₂ must be finite, got $phase2Rad" }
  }

  val omega1RadPerS: Double get() = 2.0 * PI * frequency1Hz
  val omega2RadPerS: Double get() = 2.0 * PI * frequency2Hz
  val deltaFrequencyHz: Double get() = frequency1Hz - frequency2Hz
  val deltaOmegaRadPerS: Double get() = omega1RadPerS - omega2RadPerS
  val averageFrequencyHz: Double get() = 0.5 * (frequency1Hz + frequency2Hz)
  val averageOmegaRadPerS: Double get() = 0.5 * (omega1RadPerS + omega2RadPerS)
  val deltaPhaseRad: Double get() = phase1Rad - phase2Rad
  val averagePhaseRad: Double get() = 0.5 * (phase1Rad + phase2Rad)

  companion object {
    const val DEFAULT_AMPLITUDE_M: Double = 1.0
    const val DEFAULT_FREQUENCY_1_HZ: Double = 5.0
    const val DEFAULT_FREQUENCY_2_HZ: Double = 5.5

    fun slowBeats(): BeatsParameters = BeatsParameters(
      amplitude1M = 1.0,
      amplitude2M = 1.0,
      frequency1Hz = 5.0,
      frequency2Hz = 5.5,
      phase1Rad = 0.0,
      phase2Rad = 0.0,
    )

    fun fastBeats(): BeatsParameters = BeatsParameters(
      amplitude1M = 1.0,
      amplitude2M = 1.0,
      frequency1Hz = 5.0,
      frequency2Hz = 6.5,
      phase1Rad = 0.0,
      phase2Rad = 0.0,
    )

    fun unequalAmplitudes(): BeatsParameters = BeatsParameters(
      amplitude1M = 1.0,
      amplitude2M = 0.45,
      frequency1Hz = 5.0,
      frequency2Hz = 5.8,
      phase1Rad = 0.0,
      phase2Rad = 0.0,
    )

    fun identicalFrequencies(): BeatsParameters = BeatsParameters(
      amplitude1M = 1.0,
      amplitude2M = 1.0,
      frequency1Hz = 5.0,
      frequency2Hz = 5.0,
      phase1Rad = 0.0,
      phase2Rad = 0.0,
    )

    fun nearlyIdentical(): BeatsParameters = BeatsParameters(
      amplitude1M = 1.0,
      amplitude2M = 1.0,
      frequency1Hz = 5.0,
      frequency2Hz = 5.2,
      phase1Rad = 0.0,
      phase2Rad = 0.0,
    )

    fun destructivePhase(): BeatsParameters = BeatsParameters(
      amplitude1M = 1.0,
      amplitude2M = 1.0,
      frequency1Hz = 5.0,
      frequency2Hz = 5.0,
      phase1Rad = 0.0,
      phase2Rad = PI,
    )
  }
}

/** Operating regime of the collinear two-frequency superposition. */
enum class BeatsRegime {
  ZERO_SIGNAL,
  SINGLE_TONE,
  IDENTICAL_FREQUENCY,
  BEATS,
}

/** Instantaneous constructive/destructive interference state along the beat envelope. */
enum class BeatsInterferenceState {
  CONSTRUCTIVE,
  DESTRUCTIVE,
  INTERMEDIATE,
}

/** Analytical summary of beat frequencies, envelope bounds, modulation depth, and applicability. */
data class BeatsAnalysis(
  val regime: BeatsRegime,
  val isEqualAmplitude: Boolean,
  val frequencyDifferenceHz: Double,
  /** Loudness-maximum repetition rate `f_beat = |f₁ − f₂|` (Hz); `0.0` when frequencies coincide. */
  val beatFrequencyHz: Double,
  /** Beat period `T_beat = 1 / |f₁ − f₂|` (s); `null` when `f₁ = f₂`. */
  val beatPeriodSeconds: Double?,
  /** Angular rate of the signed cosine modulation factor `|Δω| / 2` (rad/s). */
  val envelopeAngularRateRadPerS: Double,
  /** Average carrier frequency `f_avg = (f₁ + f₂) / 2` (Hz). */
  val carrierFrequencyHz: Double,
  /** Maximum possible envelope amplitude `A₁ + A₂` (m). */
  val envelopeMaxM: Double,
  /** Minimum possible envelope amplitude `|A₁ − A₂|` (m). */
  val envelopeMinM: Double,
  /**
   * Constant resultant amplitude when `f₁ = f₂` (`√(A₁² + A₂² + 2A₁A₂ cos Δφ)`), else `null`.
   */
  val staticResultantAmplitudeM: Double?,
  /** Modulation depth `m = (A_max − A_min) / (A_max + A_min)` in `[0, 1]`. */
  val modulationDepth: Double,
) {
  val hasBeats: Boolean get() = regime == BeatsRegime.BEATS
}

/** Single analytical sample for synchronized beats waveform plotting. */
data class BeatsSample(
  val timeSeconds: Double,
  val x1M: Double,
  val x2M: Double,
  val resultantM: Double,
  val envelopeAmplitudeM: Double,
  /** Signed cosine modulation factor `2A cos((Δωt + Δφ)/2)` only when `isEqualAmplitude`. */
  val signedFactorEnvelopeM: Double?,
)

/** Immutable telemetry snapshot at simulation time `t`. */
data class BeatsSnapshot(
  val timeSeconds: Double,
  val x1M: Double,
  val x2M: Double,
  val v1MPerS: Double,
  val v2MPerS: Double,
  val resultantXM: Double,
  val resultantVMPerS: Double,
  val resultantAMPerS2: Double,
  val envelopeAmplitudeM: Double,
  /** Signed cosine modulation factor `2A cos((Δωt + Δφ)/2)` strictly when `isEqualAmplitude`. */
  val signedFactorEnvelopeM: Double?,
  /** Carrier value `cos(ω_avg t + φ_avg)` strictly when `isEqualAmplitude`. */
  val carrierCos: Double?,
  val interferenceState: BeatsInterferenceState,
  val analysis: BeatsAnalysis,
)

/**
 * Pure Kotlin/JVM analytical engine for W19 Beats: collinear superposition of two harmonic
 * oscillations `x₁(t) = A₁ cos(ω₁t + φ₁)` and `x₂(t) = A₂ cos(ω₂t + φ₂)`.
 *
 * Explicitly distinguishes:
 * - General amplitude envelope `A_env(t) = √(A₁² + A₂² + 2A₁A₂ cos(Δωt + Δφ))` (valid for all `A₁, A₂`).
 * - Equal-amplitude factorization `2A cos((Δωt + Δφ)/2) cos(ω_avg t + φ_avg)` (valid only when `A₁ = A₂`).
 * - Beat loudness rate `f_beat = |f₁ − f₂|` vs. signed envelope angular rate `|Δω|/2`.
 */
class BeatsEngine(
  initialParameters: BeatsParameters = BeatsParameters.slowBeats(),
) {
  var parameters: BeatsParameters = initialParameters
    private set

  var analysis: BeatsAnalysis = analyze(initialParameters)
    private set

  private var timeSeconds: Double = 0.0

  val simulationTimeSeconds: Double get() = timeSeconds

  fun configure(newParameters: BeatsParameters) {
    val nextAnalysis = analyze(newParameters)
    parameters = newParameters
    analysis = nextAnalysis
    timeSeconds = 0.0
  }

  fun reset() {
    timeSeconds = 0.0
  }

  /** Advances simulation time deterministically by [dtSeconds]. Returns `false` for invalid steps. */
  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val next = timeSeconds + dtSeconds
    if (!next.isFinite() || next <= timeSeconds) return false
    timeSeconds = next
    return true
  }

  /** Evaluates exact analytical kinematics, envelope, and interference state at current time. */
  fun snapshot(): BeatsSnapshot = snapshotAt(timeSeconds)

  /** Evaluates exact analytical kinematics, envelope, and interference state at [tSeconds]. */
  fun snapshotAt(tSeconds: Double): BeatsSnapshot {
    require(tSeconds.isFinite()) { "tSeconds must be finite, got $tSeconds" }
    val p = parameters
    val w1 = p.omega1RadPerS
    val w2 = p.omega2RadPerS
    val arg1 = w1 * tSeconds + p.phase1Rad
    val arg2 = w2 * tSeconds + p.phase2Rad

    val x1 = canonicalizeZero(p.amplitude1M * cos(arg1))
    val x2 = canonicalizeZero(p.amplitude2M * cos(arg2))
    val v1 = canonicalizeZero(-p.amplitude1M * w1 * sin(arg1))
    val v2 = canonicalizeZero(-p.amplitude2M * w2 * sin(arg2))
    val resX = canonicalizeZero(x1 + x2)
    val resV = canonicalizeZero(v1 + v2)
    val resA = canonicalizeZero(-w1 * w1 * x1 - w2 * w2 * x2)

    val envAmp = computeEnvelopeAmplitude(p, tSeconds)
    val signedEnv = if (analysis.isEqualAmplitude) {
      val a = 0.5 * (p.amplitude1M + p.amplitude2M)
      canonicalizeZero(2.0 * a * cos(0.5 * (p.deltaOmegaRadPerS * tSeconds + p.deltaPhaseRad)))
    } else {
      null
    }
    val carrier = if (analysis.isEqualAmplitude) {
      canonicalizeZero(cos(p.averageOmegaRadPerS * tSeconds + p.averagePhaseRad))
    } else {
      null
    }

    val interference = classifyInterference(p, envAmp)

    return BeatsSnapshot(
      timeSeconds = tSeconds,
      x1M = x1,
      x2M = x2,
      v1MPerS = v1,
      v2MPerS = v2,
      resultantXM = resX,
      resultantVMPerS = resV,
      resultantAMPerS2 = resA,
      envelopeAmplitudeM = envAmp,
      signedFactorEnvelopeM = signedEnv,
      carrierCos = carrier,
      interferenceState = interference,
      analysis = analysis,
    )
  }

  /** Generates synchronized analytical samples over `[tStartSeconds, tEndSeconds]`. */
  fun sampleWindow(
    tStartSeconds: Double,
    tEndSeconds: Double,
    sampleCount: Int = DEFAULT_WINDOW_SAMPLES,
  ): List<BeatsSample> {
    require(tStartSeconds.isFinite() && tEndSeconds.isFinite() && tEndSeconds > tStartSeconds) {
      "Window must be finite with tEnd > tStart, got [$tStartSeconds, $tEndSeconds]"
    }
    require(sampleCount >= 2) { "sampleCount must be >= 2, got $sampleCount" }
    val p = parameters
    val w1 = p.omega1RadPerS
    val w2 = p.omega2RadPerS
    val span = tEndSeconds - tStartSeconds
    val denom = (sampleCount - 1).toDouble()
    val equalAmp = analysis.isEqualAmplitude
    val meanAmp = 0.5 * (p.amplitude1M + p.amplitude2M)

    val out = ArrayList<BeatsSample>(sampleCount)
    for (i in 0 until sampleCount) {
      val t = tStartSeconds + span * (i / denom)
      val x1 = canonicalizeZero(p.amplitude1M * cos(w1 * t + p.phase1Rad))
      val x2 = canonicalizeZero(p.amplitude2M * cos(w2 * t + p.phase2Rad))
      val env = computeEnvelopeAmplitude(p, t)
      val signed = if (equalAmp) {
        canonicalizeZero(2.0 * meanAmp * cos(0.5 * (p.deltaOmegaRadPerS * t + p.deltaPhaseRad)))
      } else {
        null
      }
      out.add(
        BeatsSample(
          timeSeconds = t,
          x1M = x1,
          x2M = x2,
          resultantM = canonicalizeZero(x1 + x2),
          envelopeAmplitudeM = env,
          signedFactorEnvelopeM = signed,
        ),
      )
    }
    return out
  }

  private fun classifyInterference(p: BeatsParameters, envAmp: Double): BeatsInterferenceState {
    if (analysis.regime == BeatsRegime.ZERO_SIGNAL || analysis.regime == BeatsRegime.SINGLE_TONE) {
      return BeatsInterferenceState.INTERMEDIATE
    }
    val span = analysis.envelopeMaxM - analysis.envelopeMinM
    if (span <= EPS) return BeatsInterferenceState.INTERMEDIATE
    val norm = (envAmp - analysis.envelopeMinM) / span
    return when {
      norm >= 0.85 -> BeatsInterferenceState.CONSTRUCTIVE
      norm <= 0.15 -> BeatsInterferenceState.DESTRUCTIVE
      else -> BeatsInterferenceState.INTERMEDIATE
    }
  }

  companion object {
    const val DEFAULT_WINDOW_SAMPLES: Int = 360
    private const val EPS: Double = 1e-12
    private const val FREQ_EQUAL_TOL_HZ: Double = 1e-9
    private const val AMP_EQUAL_REL_TOL: Double = 1e-9

    /** Computes general amplitude envelope `√(A₁² + A₂² + 2A₁A₂ cos(Δωt + Δφ))`. */
    fun computeEnvelopeAmplitude(parameters: BeatsParameters, tSeconds: Double): Double {
      val a1 = parameters.amplitude1M
      val a2 = parameters.amplitude2M
      val arg = parameters.deltaOmegaRadPerS * tSeconds + parameters.deltaPhaseRad
      val inside = (a1 * a1 + a2 * a2 + 2.0 * a1 * a2 * cos(arg)).coerceAtLeast(0.0)
      return canonicalizeZero(sqrt(inside))
    }

    /** Analyzes regime, beat frequency/period, envelope bounds, and modulation depth. */
    fun analyze(parameters: BeatsParameters): BeatsAnalysis {
      val a1 = parameters.amplitude1M
      val a2 = parameters.amplitude2M
      val fDiffAbs = abs(parameters.frequency1Hz - parameters.frequency2Hz)
      val maxA = max(a1, a2)
      val minA = min(a1, a2)
      val envMax = a1 + a2
      val envMin = abs(a1 - a2)
      val equalAmp = maxA > EPS && abs(a1 - a2) <= AMP_EQUAL_REL_TOL * maxA
      val envSum = envMax + envMin
      val modDepth = if (envSum > EPS) (envMax - envMin) / envSum else 0.0

      val regime = when {
        maxA <= EPS -> BeatsRegime.ZERO_SIGNAL
        minA <= EPS -> BeatsRegime.SINGLE_TONE
        fDiffAbs <= FREQ_EQUAL_TOL_HZ -> BeatsRegime.IDENTICAL_FREQUENCY
        else -> BeatsRegime.BEATS
      }

      val staticAmp = if (regime == BeatsRegime.IDENTICAL_FREQUENCY) {
        computeEnvelopeAmplitude(parameters, tSeconds = 0.0)
      } else {
        null
      }

      return BeatsAnalysis(
        regime = regime,
        isEqualAmplitude = equalAmp,
        frequencyDifferenceHz = parameters.deltaFrequencyHz,
        beatFrequencyHz = if (regime == BeatsRegime.BEATS) fDiffAbs else 0.0,
        beatPeriodSeconds = if (regime == BeatsRegime.BEATS) 1.0 / fDiffAbs else null,
        envelopeAngularRateRadPerS = 0.5 * abs(parameters.deltaOmegaRadPerS),
        carrierFrequencyHz = parameters.averageFrequencyHz,
        envelopeMaxM = canonicalizeZero(envMax),
        envelopeMinM = canonicalizeZero(envMin),
        staticResultantAmplitudeM = staticAmp,
        modulationDepth = canonicalizeZero(modDepth),
      )
    }

    private fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value
  }
}
