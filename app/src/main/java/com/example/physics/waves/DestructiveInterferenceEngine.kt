package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Fine-grained classification distinguishing complete cancellation from residual/partial cancellation. */
enum class DestructiveCancellationState(val label: String) {
  COMPLETE_CANCELLATION("Complete cancellation (Aᵣ = 0)"),
  RESIDUAL_OPPOSITE_PHASE("Opposite phase · residual |A₁−A₂|"),
  PARTIAL_DESTRUCTIVE("Partial destructive cancellation"),
  NON_DESTRUCTIVE("Not destructive (|δφ| ≥ 90°)"),
  INCOHERENT("Incoherent (no dark fringes)"),
  ZERO_AMPLITUDE("Zero amplitude"),
}

/** Exact far-field dark-fringe location for integer order `m` (`Δr = (m + 1/2)λ`). */
data class DarkFringeLocation(
  val orderM: Int,
  val pathDifferenceM: Double,
  val angleRad: Double,
  val angleDeg: Double,
  /** Screen position `y_m = L tan(θ_m)` (m). */
  val screenPositionYM: Double,
  /** Small-angle estimate `(m + 0.5) λ L / d` (m). */
  val smallAnglePositionYM: Double,
)

/**
 * Validated SI parameters for W34 — Destructive Interference (Curriculum W52).
 *
 * Uses the same W32/W33 intensity normalization (`I_i = A_i²`, `I_inc = I₁ + I₂`,
 * equal-amplitude peak `I_max = 4I₀`, equal-amplitude null `I_min = 0`).
 */
data class DestructiveInterferenceParameters(
  val wavelengthM: Double = DEFAULT_WAVELENGTH_M,
  val sourceSeparationM: Double = DEFAULT_SEPARATION_M,
  val screenDistanceM: Double = DEFAULT_SCREEN_DISTANCE_M,
  val amplitude1M: Double = DEFAULT_AMPLITUDE_M,
  val amplitude2M: Double = DEFAULT_AMPLITUDE_M,
  /** Phase deviation `δφ` from exact opposition `(2m + 1)π` (degrees). `0°` = exact opposite phase. */
  val phaseDeviationDeg: Double = 0.0,
  /** Selected dark-fringe order `m` (`Δr = (m + 1/2)λ`). */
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
    require(phaseDeviationDeg.isFinite()) { "phaseDeviationDeg must be finite" }
    require(targetOrderM in -MAX_SELECTABLE_ORDER..MAX_SELECTABLE_ORDER) {
      "targetOrderM must be in [-$MAX_SELECTABLE_ORDER, $MAX_SELECTABLE_ORDER], got $targetOrderM"
    }
    require(frequencyHz.isFinite() && frequencyHz > 0.0) {
      "frequencyHz must be finite and > 0 Hz, got $frequencyHz"
    }
  }

  /** Converts to equivalent W32 [WaveInterferenceParameters] centered at opposition `180° + δφ`. */
  fun toInterferenceParameters(): WaveInterferenceParameters = WaveInterferenceParameters(
    wavelengthM = wavelengthM,
    sourceSeparationM = sourceSeparationM,
    screenDistanceM = screenDistanceM,
    amplitude1M = amplitude1M,
    amplitude2M = amplitude2M,
    relativePhaseDeg = 180.0 + phaseDeviationDeg,
    frequencyHz = frequencyHz,
    isCoherent = isCoherent,
  )

  val phaseDeviationRad: Double get() = phaseDeviationDeg * PI / 180.0
  val wrappedDeviationRad: Double
    get() = WaveDisplacementPhaseParameters.wrapMinusPiToPi(phaseDeviationRad)
  val wrappedDeviationDeg: Double get() = wrappedDeviationRad * 180.0 / PI

  /** Path difference for selected dark-fringe order: `Δr = (m + 0.5) λ`. */
  val targetPathDifferenceM: Double get() = (targetOrderM + 0.5) * wavelengthM

  /** Total phase difference `Δφ = (2m + 1)π + δφ` (rad). */
  val totalPhaseDifferenceRad: Double get() = (2 * targetOrderM + 1) * PI + wrappedDeviationRad

  val maxPossibleAmplitudeM: Double get() = amplitude1M + amplitude2M

  /** Theoretical minimum residual amplitude at exact opposition (`δφ = 0`): `|A₁ − A₂|`. */
  val idealMinResidualAmplitudeM: Double get() = abs(amplitude1M - amplitude2M)

  /** Actual resultant amplitude at the current phase deviation `δφ`. */
  val actualResultantAmplitudeM: Double
    get() = if (isCoherent) {
      WaveSuperpositionEngine.resultantAmplitude(amplitude1M, amplitude2M, PI + wrappedDeviationRad)
    } else {
      sqrt(incoherentBaselineIntensity)
    }

  val intensity1: Double get() = amplitude1M * amplitude1M
  val intensity2: Double get() = amplitude2M * amplitude2M
  val incoherentBaselineIntensity: Double get() = intensity1 + intensity2
  val maxPossibleIntensity: Double get() = maxPossibleAmplitudeM * maxPossibleAmplitudeM

  /** Minimum possible coherent intensity `(A₁ − A₂)²` — zero ONLY when `A₁ == A₂`. */
  val idealMinIntensity: Double get() = idealMinResidualAmplitudeM * idealMinResidualAmplitudeM

  /** Actual intensity `Aᵣ²` (or `I₁ + I₂` when incoherent). */
  val actualIntensity: Double
    get() = if (isCoherent) {
      actualResultantAmplitudeM * actualResultantAmplitudeM
    } else {
      incoherentBaselineIntensity
    }

  /** Fractional amplitude cancellation depth `1 − Aᵣ / (A₁ + A₂)` (`1.0` = complete cancellation). */
  val amplitudeCancellationDepth: Double
    get() = if (maxPossibleAmplitudeM <= 1e-12) 0.0 else (1.0 - actualResultantAmplitudeM / maxPossibleAmplitudeM).coerceIn(0.0, 1.0)

  /** Fractional intensity cancellation depth `1 − I / (A₁ + A₂)²` (`1.0` = zero residual intensity). */
  val intensityCancellationDepth: Double
    get() = if (maxPossibleIntensity <= 1e-12) 0.0 else (1.0 - actualIntensity / maxPossibleIntensity).coerceIn(0.0, 1.0)

  val isEqualAmplitude: Boolean get() = abs(amplitude1M - amplitude2M) <= 1e-6

  /** Small-angle far-field dark-fringe spacing `Δy ≈ λL / d` (m), or `null` when `d = 0`. */
  val smallAngleFringeSpacingM: Double?
    get() = toInterferenceParameters().smallAngleFringeSpacingM

  val isFarFieldSmallAngleValid: Boolean
    get() = toInterferenceParameters().isFarFieldSmallAngleValid

  /** Strict classification distinguishing complete cancellation, residual opposite phase, and partial cancellation. */
  val cancellationState: DestructiveCancellationState
    get() = when {
      maxPossibleAmplitudeM <= 1e-12 -> DestructiveCancellationState.ZERO_AMPLITUDE
      !isCoherent -> DestructiveCancellationState.INCOHERENT
      abs(wrappedDeviationDeg) <= COMPLETE_TOL_DEG && isEqualAmplitude -> DestructiveCancellationState.COMPLETE_CANCELLATION
      abs(wrappedDeviationDeg) <= COMPLETE_TOL_DEG -> DestructiveCancellationState.RESIDUAL_OPPOSITE_PHASE
      abs(wrappedDeviationDeg) < 90.0 - 1e-9 -> DestructiveCancellationState.PARTIAL_DESTRUCTIVE
      else -> DestructiveCancellationState.NON_DESTRUCTIVE
    }

  companion object {
    const val DEFAULT_WAVELENGTH_M = 0.80
    const val DEFAULT_SEPARATION_M = 2.40
    const val DEFAULT_SCREEN_DISTANCE_M = 16.0
    const val DEFAULT_AMPLITUDE_M = 0.65
    const val DEFAULT_FREQUENCY_HZ = 0.80
    const val MAX_SELECTABLE_ORDER = 6
    private const val COMPLETE_TOL_DEG = 1.0

    fun completeCancellation(): DestructiveInterferenceParameters = DestructiveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.65,
      amplitude2M = 0.65,
      phaseDeviationDeg = 0.0,
      targetOrderM = 0,
      isCoherent = true,
    )

    fun unequalResidual(): DestructiveInterferenceParameters = DestructiveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.90,
      amplitude2M = 0.40,
      phaseDeviationDeg = 0.0,
      targetOrderM = 0,
      isCoherent = true,
    )

    fun partialCancellation(): DestructiveInterferenceParameters = DestructiveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.65,
      amplitude2M = 0.65,
      phaseDeviationDeg = 35.0,
      targetOrderM = 0,
      isCoherent = true,
    )

    fun firstOrderDark(): DestructiveInterferenceParameters = DestructiveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.65,
      amplitude2M = 0.65,
      phaseDeviationDeg = 0.0,
      targetOrderM = 1,
      isCoherent = true,
    )

    fun wideDarkSpacing(): DestructiveInterferenceParameters = DestructiveInterferenceParameters(
      wavelengthM = 1.20,
      sourceSeparationM = 1.80,
      screenDistanceM = 18.0,
      amplitude1M = 0.65,
      amplitude2M = 0.65,
      phaseDeviationDeg = 0.0,
      targetOrderM = 0,
      isCoherent = true,
    )

    fun incoherentNoNull(): DestructiveInterferenceParameters = DestructiveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.65,
      amplitude2M = 0.65,
      phaseDeviationDeg = 0.0,
      targetOrderM = 0,
      isCoherent = false,
    )
  }
}

/**
 * Pure Kotlin/JVM analytical engine for W34 — Destructive Interference (Curriculum W52).
 *
 * Delegates two-source physics and intensity normalization to W32 [WaveInterferenceEngine]
 * and W27 [WaveSuperpositionEngine].
 */
class DestructiveInterferenceEngine(
  initialParameters: DestructiveInterferenceParameters = DestructiveInterferenceParameters.completeCancellation(),
) {
  var parameters: DestructiveInterferenceParameters = initialParameters
    private set

  private val baseEngine: WaveInterferenceEngine = WaveInterferenceEngine(initialParameters.toInterferenceParameters())

  var timeSeconds: Double = 0.0
    private set

  fun configure(newParameters: DestructiveInterferenceParameters, resetTime: Boolean = false) {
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

  /** Returns exact dark-fringe locations `d sin(θ_m) = (m + 0.5) λ` for accessible orders. */
  fun darkFringes(maxAngleDeg: Double = 75.0): List<DarkFringeLocation> {
    val p = parameters
    if (!p.isCoherent || p.sourceSeparationM <= 1e-9 || p.maxPossibleAmplitudeM <= 1e-12) return emptyList()
    val sinLimit = sin(maxAngleDeg * PI / 180.0).coerceIn(0.0, 0.9999)
    val maxOrder = ((sinLimit * p.sourceSeparationM) / p.wavelengthM).toInt() + 1
    val out = ArrayList<DarkFringeLocation>()
    for (m in -maxOrder..maxOrder) {
      val s = ((m + 0.5) * p.wavelengthM) / p.sourceSeparationM
      if (abs(s) <= sinLimit) {
        val theta = asin(s)
        out.add(
          DarkFringeLocation(
            orderM = m,
            pathDifferenceM = (m + 0.5) * p.wavelengthM,
            angleRad = theta,
            angleDeg = theta * 180.0 / PI,
            screenPositionYM = p.screenDistanceM * tan(theta),
            smallAnglePositionYM = ((m + 0.5) * p.wavelengthM * p.screenDistanceM) / p.sourceSeparationM,
          ),
        )
      }
    }
    return out
  }

  /** Evaluates the selected order `m` dark fringe, or `null` if inaccessible or incoherent. */
  fun selectedDarkFringe(): DarkFringeLocation? =
    darkFringes(maxAngleDeg = 85.0).firstOrNull { it.orderM == parameters.targetOrderM }

  /** Samples two wave profiles `(y₁, y₂, y₁ + y₂)` across two full cycles showing crest-trough cancellation. */
  fun sampleOppositionWaveforms(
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

  /** Samples resultant amplitude and normalized intensity vs phase deviation `δφ ∈ [−180°, +180°]` from opposition. */
  fun sampleOppositionResponseCurve(sampleCount: Int = 121): List<PhaseResponseSample> {
    require(sampleCount >= 5)
    val p = parameters
    val normDenom = if (p.maxPossibleIntensity > 1e-12) p.maxPossibleIntensity else 1.0
    val denom = (sampleCount - 1).toDouble()
    val out = ArrayList<PhaseResponseSample>(sampleCount)
    for (i in 0 until sampleCount) {
      val deg = -180.0 + 360.0 * (i / denom)
      val rad = PI + deg * PI / 180.0
      val amp = if (p.isCoherent) {
        WaveSuperpositionEngine.resultantAmplitude(p.amplitude1M, p.amplitude2M, rad)
      } else {
        sqrt(p.incoherentBaselineIntensity)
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
  fun compareSpacingWith(reference: DestructiveInterferenceParameters): FringeSpacingComparison =
    baseEngine.compareFringeSpacingWith(reference.toInterferenceParameters())
}
