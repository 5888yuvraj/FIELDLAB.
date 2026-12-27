package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Fine-grained alignment classification distinguishing exact from partial constructive interference. */
enum class ConstructiveAlignmentState(val label: String) {
  PERFECT_CONSTRUCTIVE("Perfect constructive (Δφ = 2mπ)"),
  PARTIAL_CONSTRUCTIVE("Partial constructive"),
  NON_CONSTRUCTIVE("Not constructive (|δφ| ≥ 90°)"),
  INCOHERENT("Incoherent (no stable boost)"),
  ZERO_AMPLITUDE("Zero amplitude"),
}

/** Exact far-field bright-fringe location for integer order `m` (`Δr = mλ`). */
data class BrightFringeLocation(
  val orderM: Int,
  val pathDifferenceM: Double,
  val angleRad: Double,
  val angleDeg: Double,
  /** Screen position `y_m = L tan(θ_m)` (m). */
  val screenPositionYM: Double,
  /** Small-angle estimate `m λ L / d` (m) for educational comparison. */
  val smallAnglePositionYM: Double,
)

/** One sample of the crest-alignment wave pair `(y₁, y₂, y₁ + y₂)`. */
data class AlignmentWaveSample(
  val phaseCycles: Double,
  val y1M: Double,
  val y2M: Double,
  val resultantM: Double,
)

/** One sample along the phase-deviation response curve `δφ ∈ [−π, π]`. */
data class PhaseResponseSample(
  val phaseErrorDeg: Double,
  val resultantAmplitudeM: Double,
  val intensity: Double,
  val normalizedIntensity: Double,
)

/**
 * Validated SI parameters for W33 — Constructive Interference (Curriculum W51).
 *
 * Uses the exact same intensity normalization as W32 (`I_i = A_i²`, `I_inc = I₁ + I₂`,
 * equal-amplitude coherent peak `I_max = (2A)² = 4I₀`).
 */
data class ConstructiveInterferenceParameters(
  val wavelengthM: Double = DEFAULT_WAVELENGTH_M,
  val sourceSeparationM: Double = DEFAULT_SEPARATION_M,
  val screenDistanceM: Double = DEFAULT_SCREEN_DISTANCE_M,
  val amplitude1M: Double = DEFAULT_AMPLITUDE_M,
  val amplitude2M: Double = DEFAULT_AMPLITUDE_M,
  /** Phase deviation `δφ` from exact constructive alignment `2mπ` (degrees). */
  val phaseErrorDeg: Double = 0.0,
  /** Selected bright-fringe order `m` (`Δr = mλ`). */
  val targetOrderM: Int = 0,
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  val isCoherent: Boolean = true,
) {
  init {
    require(wavelengthM.isFinite() && wavelengthM > 0.0) {
      "wavelengthM must be finite and > 0 m, got $wavelengthM"
    }
    require(sourceSeparationM.isFinite() && sourceSeparationM >= 0.0) {
      "sourceSeparationM must be finite and >= 0 m, got $sourceSeparationM"
    }
    require(screenDistanceM.isFinite() && screenDistanceM > 0.0) {
      "screenDistanceM must be finite and > 0 m, got $screenDistanceM"
    }
    require(amplitude1M.isFinite() && amplitude1M >= 0.0) {
      "amplitude1M must be finite and >= 0 m, got $amplitude1M"
    }
    require(amplitude2M.isFinite() && amplitude2M >= 0.0) {
      "amplitude2M must be finite and >= 0 m, got $amplitude2M"
    }
    require(phaseErrorDeg.isFinite()) { "phaseErrorDeg must be finite" }
    require(targetOrderM in -MAX_SELECTABLE_ORDER..MAX_SELECTABLE_ORDER) {
      "targetOrderM must be in [-$MAX_SELECTABLE_ORDER, $MAX_SELECTABLE_ORDER], got $targetOrderM"
    }
    require(frequencyHz.isFinite() && frequencyHz > 0.0) {
      "frequencyHz must be finite and > 0 Hz, got $frequencyHz"
    }
  }

  /** Converts to equivalent W32 [WaveInterferenceParameters] for direct math reuse. */
  fun toInterferenceParameters(): WaveInterferenceParameters = WaveInterferenceParameters(
    wavelengthM = wavelengthM,
    sourceSeparationM = sourceSeparationM,
    screenDistanceM = screenDistanceM,
    amplitude1M = amplitude1M,
    amplitude2M = amplitude2M,
    relativePhaseDeg = phaseErrorDeg,
    frequencyHz = frequencyHz,
    isCoherent = isCoherent,
  )

  val phaseErrorRad: Double get() = phaseErrorDeg * PI / 180.0
  val wrappedPhaseErrorRad: Double
    get() = WaveDisplacementPhaseParameters.wrapMinusPiToPi(phaseErrorRad)
  val wrappedPhaseErrorDeg: Double get() = wrappedPhaseErrorRad * 180.0 / PI

  /** Path difference corresponding to the selected bright-fringe order `Δr = mλ`. */
  val targetPathDifferenceM: Double get() = targetOrderM * wavelengthM

  /** Total phase difference `Δφ = 2mπ + δφ` (rad). */
  val totalPhaseDifferenceRad: Double get() = 2.0 * PI * targetOrderM + wrappedPhaseErrorRad

  /** Exact theoretical maximum resultant amplitude at `δφ = 0`: `A₁ + A₂`. */
  val idealMaxAmplitudeM: Double get() = amplitude1M + amplitude2M

  /** Actual resultant amplitude at the current phase deviation `δφ`. */
  val actualResultantAmplitudeM: Double
    get() = if (isCoherent) {
      WaveSuperpositionEngine.resultantAmplitude(amplitude1M, amplitude2M, wrappedPhaseErrorRad)
    } else {
      kotlin.math.sqrt(incoherentBaselineIntensity)
    }

  /** Relative amplitude retained compared with exact constructive alignment `Aᵣ / (A₁ + A₂)`. */
  val amplitudeAlignmentFraction: Double
    get() = if (idealMaxAmplitudeM <= 1e-12) 0.0 else (actualResultantAmplitudeM / idealMaxAmplitudeM).coerceIn(0.0, 1.0)

  val intensity1: Double get() = amplitude1M * amplitude1M
  val intensity2: Double get() = amplitude2M * amplitude2M
  val incoherentBaselineIntensity: Double get() = intensity1 + intensity2

  /** Ideal coherent constructive peak intensity `(A₁ + A₂)²` (`4I₀` when `A₁ == A₂`). */
  val idealMaxIntensity: Double get() = idealMaxAmplitudeM * idealMaxAmplitudeM

  /** Actual coherent intensity `Aᵣ²`, or `I₁ + I₂` when incoherent. */
  val actualIntensity: Double
    get() = if (isCoherent) {
      actualResultantAmplitudeM * actualResultantAmplitudeM
    } else {
      incoherentBaselineIntensity
    }

  /** Intensity enhancement ratio over incoherent addition: `I / (I₁ + I₂)`. Equals `2.0` at equal-A peak. */
  val enhancementOverIncoherent: Double
    get() = if (incoherentBaselineIntensity <= 1e-12) 0.0 else actualIntensity / incoherentBaselineIntensity

  /** Ratio `I / I₀` using `I₀ = ((A₁ + A₂)/2)²` (equals `4.0` for equal amplitudes at `δφ = 0`). */
  val equalAmplitudeFactorOverI0: Double?
    get() = if (isEqualAmplitude && intensity1 > 1e-12) actualIntensity / intensity1 else null

  val isEqualAmplitude: Boolean get() = abs(amplitude1M - amplitude2M) <= 1e-6

  /** Small-angle far-field bright-fringe spacing `Δy ≈ λL / d` (m), or `null` when `d = 0`. */
  val smallAngleFringeSpacingM: Double?
    get() = toInterferenceParameters().smallAngleFringeSpacingM

  val isFarFieldSmallAngleValid: Boolean
    get() = toInterferenceParameters().isFarFieldSmallAngleValid

  /** Strict classification distinguishing perfect (`|δφ| ≤ 1°`) from partial constructive alignment. */
  val alignmentState: ConstructiveAlignmentState
    get() = when {
      idealMaxAmplitudeM <= 1e-12 -> ConstructiveAlignmentState.ZERO_AMPLITUDE
      !isCoherent -> ConstructiveAlignmentState.INCOHERENT
      abs(wrappedPhaseErrorDeg) <= PERFECT_TOL_DEG -> ConstructiveAlignmentState.PERFECT_CONSTRUCTIVE
      abs(wrappedPhaseErrorDeg) < 90.0 - 1e-9 -> ConstructiveAlignmentState.PARTIAL_CONSTRUCTIVE
      else -> ConstructiveAlignmentState.NON_CONSTRUCTIVE
    }

  companion object {
    const val DEFAULT_WAVELENGTH_M = 0.80
    const val DEFAULT_SEPARATION_M = 2.40
    const val DEFAULT_SCREEN_DISTANCE_M = 16.0
    const val DEFAULT_AMPLITUDE_M = 0.65
    const val DEFAULT_FREQUENCY_HZ = 0.80
    const val MAX_SELECTABLE_ORDER = 6
    private const val PERFECT_TOL_DEG = 1.0

    fun perfectEqual(): ConstructiveInterferenceParameters = ConstructiveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.65,
      amplitude2M = 0.65,
      phaseErrorDeg = 0.0,
      targetOrderM = 0,
      isCoherent = true,
    )

    fun partialAlignment(): ConstructiveInterferenceParameters = ConstructiveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.65,
      amplitude2M = 0.65,
      phaseErrorDeg = 45.0,
      targetOrderM = 0,
      isCoherent = true,
    )

    fun unequalAligned(): ConstructiveInterferenceParameters = ConstructiveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.90,
      amplitude2M = 0.40,
      phaseErrorDeg = 0.0,
      targetOrderM = 0,
      isCoherent = true,
    )

    fun firstOrderBright(): ConstructiveInterferenceParameters = ConstructiveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.65,
      amplitude2M = 0.65,
      phaseErrorDeg = 0.0,
      targetOrderM = 1,
      isCoherent = true,
    )

    fun wideBrightSpacing(): ConstructiveInterferenceParameters = ConstructiveInterferenceParameters(
      wavelengthM = 1.20,
      sourceSeparationM = 1.80,
      screenDistanceM = 18.0,
      amplitude1M = 0.65,
      amplitude2M = 0.65,
      phaseErrorDeg = 0.0,
      targetOrderM = 0,
      isCoherent = true,
    )

    fun incoherentBaseline(): ConstructiveInterferenceParameters = ConstructiveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.65,
      amplitude2M = 0.65,
      phaseErrorDeg = 0.0,
      targetOrderM = 0,
      isCoherent = false,
    )
  }
}

/**
 * Pure Kotlin/JVM analytical engine for W33 — Constructive Interference (Curriculum W51).
 *
 * Delegates general two-source physics and intensity normalization to W32 [WaveInterferenceEngine]
 * and W27 [WaveSuperpositionEngine].
 */
class ConstructiveInterferenceEngine(
  initialParameters: ConstructiveInterferenceParameters = ConstructiveInterferenceParameters.perfectEqual(),
) {
  var parameters: ConstructiveInterferenceParameters = initialParameters
    private set

  private val baseEngine: WaveInterferenceEngine = WaveInterferenceEngine(initialParameters.toInterferenceParameters())

  var timeSeconds: Double = 0.0
    private set

  fun configure(newParameters: ConstructiveInterferenceParameters, resetTime: Boolean = false) {
    parameters = newParameters
    baseEngine.configure(newParameters.toInterferenceParameters(), resetTime = resetTime)
    if (resetTime) timeSeconds = 0.0
  }

  fun reset() {
    timeSeconds = 0.0
    baseEngine.reset()
  }

  fun step(dtSeconds: Double): Boolean {
    val ok = baseEngine.step(dtSeconds)
    if (ok) timeSeconds = baseEngine.timeSeconds
    return ok
  }

  /** Accesses the underlying W32 engine with synchronized parameters and clock. */
  fun delegateInterferenceEngine(): WaveInterferenceEngine = baseEngine

  /** Returns exact bright-fringe locations `d sin(θ_m) = m λ` for accessible orders. */
  fun brightFringes(maxAngleDeg: Double = 75.0): List<BrightFringeLocation> {
    val p = parameters
    if (!p.isCoherent || p.sourceSeparationM <= 1e-9 || p.idealMaxAmplitudeM <= 1e-12) return emptyList()
    val sinLimit = sin(maxAngleDeg * PI / 180.0).coerceIn(0.0, 0.9999)
    val maxOrder = ((sinLimit * p.sourceSeparationM) / p.wavelengthM).toInt()
    val out = ArrayList<BrightFringeLocation>()
    for (m in -maxOrder..maxOrder) {
      val s = (m * p.wavelengthM) / p.sourceSeparationM
      if (abs(s) <= sinLimit) {
        val theta = asin(s)
        out.add(
          BrightFringeLocation(
            orderM = m,
            pathDifferenceM = m * p.wavelengthM,
            angleRad = theta,
            angleDeg = theta * 180.0 / PI,
            screenPositionYM = p.screenDistanceM * tan(theta),
            smallAnglePositionYM = (m * p.wavelengthM * p.screenDistanceM) / p.sourceSeparationM,
          ),
        )
      }
    }
    return out
  }

  /** Evaluates the selected order `m` bright fringe, or `null` if `|mλ/d| >= 1` or incoherent. */
  fun selectedBrightFringe(): BrightFringeLocation? =
    brightFringes(maxAngleDeg = 85.0).firstOrNull { it.orderM == parameters.targetOrderM }

  /** Samples two wave profiles `(y₁, y₂, y₁ + y₂)` across two full cycles showing crest alignment. */
  fun sampleAlignmentWaveforms(
    sampleCount: Int = 97,
    cycles: Double = 2.0,
    tSeconds: Double = timeSeconds,
  ): List<AlignmentWaveSample> {
    require(sampleCount >= 5)
    val p = parameters
    val wt = 2.0 * PI * p.frequencyHz * tSeconds
    val shiftRad = p.totalPhaseDifferenceRad
    val out = ArrayList<AlignmentWaveSample>(sampleCount)
    val denom = (sampleCount - 1).toDouble()
    for (i in 0 until sampleCount) {
      val c = cycles * (i / denom)
      val baseAngle = 2.0 * PI * c - wt
      val y1 = p.amplitude1M * sin(baseAngle)
      val y2 = p.amplitude2M * sin(baseAngle + shiftRad)
      out.add(AlignmentWaveSample(phaseCycles = c, y1M = y1, y2M = y2, resultantM = y1 + y2))
    }
    return out
  }

  /** Samples resultant amplitude and normalized intensity vs phase error `δφ ∈ [−180°, +180°]`. */
  fun samplePhaseResponseCurve(sampleCount: Int = 121): List<PhaseResponseSample> {
    require(sampleCount >= 5)
    val p = parameters
    val normDenom = if (p.idealMaxIntensity > 1e-12) p.idealMaxIntensity else 1.0
    val denom = (sampleCount - 1).toDouble()
    val out = ArrayList<PhaseResponseSample>(sampleCount)
    for (i in 0 until sampleCount) {
      val deg = -180.0 + 360.0 * (i / denom)
      val rad = deg * PI / 180.0
      val amp = if (p.isCoherent) {
        WaveSuperpositionEngine.resultantAmplitude(p.amplitude1M, p.amplitude2M, rad)
      } else {
        kotlin.math.sqrt(p.incoherentBaselineIntensity)
      }
      val intensity = amp * amp
      out.add(
        PhaseResponseSample(
          phaseErrorDeg = deg,
          resultantAmplitudeM = amp,
          intensity = intensity,
          normalizedIntensity = (intensity / normDenom).coerceIn(0.0, 1.0),
        ),
      )
    }
    return out
  }

  /** Reuses W32's fringe-spacing comparison helper. */
  fun compareSpacingWith(reference: ConstructiveInterferenceParameters): FringeSpacingComparison =
    baseEngine.compareFringeSpacingWith(reference.toInterferenceParameters())
}
