package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Sample point along the far-field two-source interference intensity curve `I(θ)`. */
data class InterferenceAngleSample(
  val angleRad: Double,
  val pathDifferenceM: Double,
  val phaseDifferenceRad: Double,
  val resultantAmplitudeM: Double,
  val intensity: Double,
  val normalizedIntensity: Double,
)

/** Instantaneous wave displacement sample at a point `(x, y)` and time `t`. */
data class InstantaneousInterferenceSample(
  val y1M: Double,
  val y2M: Double,
  val resultantM: Double,
)

/** Comparison summary quantifying how wavelength or source separation changes fringe spacing. */
data class FringeSpacingComparison(
  val primaryFringeSpacingM: Double?,
  val referenceFringeSpacingM: Double?,
  val primaryLambdaOverD: Double?,
  val referenceLambdaOverD: Double?,
  val spacingRatio: Double?,
)

/**
 * Validated SI parameters for W32 — Interference of Waves (Curriculum W50).
 *
 * Geometry convention:
 * - Two point sources `S₁ = (0, −d/2)` and `S₂ = (0, +d/2)`.
 * - Path difference `Δr = r₂ − r₁`.
 * - Total phase difference `Δφ = (2π/λ)·Δr + (φ₂ − φ₁)`.
 * - Resultant amplitude `A = √(A₁² + A₂² + 2 A₁ A₂ cos Δφ)`.
 * - Coherent intensity `I = A₁² + A₂² + 2 A₁ A₂ cos Δφ`; incoherent intensity `I_inc = A₁² + A₂²`.
 * - Small-angle far-field fringe spacing `Δy ≈ λ L / d` (valid for `L ≫ d` and `λ ≪ d` / small `θ`).
 */
data class WaveInterferenceParameters(
  val wavelengthM: Double = DEFAULT_WAVELENGTH_M,
  val sourceSeparationM: Double = DEFAULT_SEPARATION_M,
  val screenDistanceM: Double = DEFAULT_SCREEN_DISTANCE_M,
  val amplitude1M: Double = DEFAULT_AMPLITUDE_M,
  val amplitude2M: Double = DEFAULT_AMPLITUDE_M,
  /** Relative source phase `φ₀ = φ₂ − φ₁` in degrees. */
  val relativePhaseDeg: Double = 0.0,
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  val observationXM: Double = 6.0,
  val observationYM: Double = 0.0,
  /** True for stable coherent phase relation; false models incoherent intensity addition (`I₁ + I₂`). */
  val isCoherent: Boolean = true,
  /** When true (and coherent), sweeps relative source phase over time to demonstrate shifting fringes. */
  val driftPhaseOverTime: Boolean = false,
  val phaseDriftSpeedDegPerS: Double = 72.0,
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
    require(relativePhaseDeg.isFinite()) { "relativePhaseDeg must be finite" }
    require(frequencyHz.isFinite() && frequencyHz > 0.0) {
      "frequencyHz must be finite and > 0 Hz, got $frequencyHz"
    }
    require(observationXM.isFinite() && observationXM >= 0.0) {
      "observationXM must be finite and >= 0 m"
    }
    require(observationYM.isFinite()) { "observationYM must be finite" }
    require(phaseDriftSpeedDegPerS.isFinite()) { "phaseDriftSpeedDegPerS must be finite" }
  }

  val waveNumberRadPerM: Double get() = 2.0 * PI / wavelengthM
  val angularFrequencyRadPerS: Double get() = 2.0 * PI * frequencyHz
  val relativePhaseRad: Double get() = relativePhaseDeg * PI / 180.0
  val wrappedRelativePhaseRad: Double
    get() = WaveDisplacementPhaseParameters.wrapMinusPiToPi(relativePhaseRad)

  /** Normalized individual intensities `I_i = A_i²` (same medium/frequency proportionality). */
  val intensity1: Double get() = amplitude1M * amplitude1M
  val intensity2: Double get() = amplitude2M * amplitude2M

  /** Incoherent baseline intensity `I_inc = I₁ + I₂` (no interference cross term). */
  val incoherentIntensity: Double get() = intensity1 + intensity2

  val maxAmplitudeM: Double get() = amplitude1M + amplitude2M
  val minAmplitudeM: Double get() = abs(amplitude1M - amplitude2M)

  /** Maximum coherent intensity `(A₁ + A₂)²`. */
  val maxIntensity: Double get() = maxAmplitudeM * maxAmplitudeM

  /** Minimum coherent intensity `(A₁ − A₂)²` — zero ONLY when `A₁ == A₂`! */
  val minIntensity: Double get() = minAmplitudeM * minAmplitudeM

  val isEqualAmplitude: Boolean get() = abs(amplitude1M - amplitude2M) <= 1e-6

  /**
   * Fringe visibility (Michelson contrast) `V = (I_max − I_min) / (I_max + I_min)`.
   * Equals `0` for incoherent sources or zero amplitudes; equals `1` only for coherent equal amplitudes.
   */
  val fringeVisibility: Double
    get() {
      if (!isCoherent) return 0.0
      val denom = maxIntensity + minIntensity
      return if (denom <= 1e-12) 0.0 else ((maxIntensity - minIntensity) / denom).coerceIn(0.0, 1.0)
    }

  /** Ratio `λ / d`, or `null` in the degenerate case `d = 0`. */
  val lambdaOverSeparation: Double?
    get() = if (sourceSeparationM > 1e-9) wavelengthM / sourceSeparationM else null

  /** Small-angle far-field fringe spacing `Δy ≈ λ L / d` (m), or `null` when `d = 0`. */
  val smallAngleFringeSpacingM: Double?
    get() = if (sourceSeparationM > 1e-9) wavelengthM * screenDistanceM / sourceSeparationM else null

  /** True when the standard far-field/small-angle approximation `Δy ≈ λL/d` is reasonably valid. */
  val isFarFieldSmallAngleValid: Boolean
    get() = sourceSeparationM > 1e-9 &&
      screenDistanceM >= 5.0 * sourceSeparationM &&
      wavelengthM <= 0.6 * sourceSeparationM

  companion object {
    const val DEFAULT_WAVELENGTH_M = 0.80
    const val DEFAULT_SEPARATION_M = 2.40
    const val DEFAULT_SCREEN_DISTANCE_M = 16.0
    const val DEFAULT_AMPLITUDE_M = 0.70
    const val DEFAULT_FREQUENCY_HZ = 0.80

    fun constructiveEqual(): WaveInterferenceParameters = WaveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.70,
      amplitude2M = 0.70,
      relativePhaseDeg = 0.0,
      observationXM = 6.0,
      observationYM = 0.0,
      isCoherent = true,
      driftPhaseOverTime = false,
    )

    fun destructiveEqual(): WaveInterferenceParameters = WaveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.70,
      amplitude2M = 0.70,
      relativePhaseDeg = 180.0,
      observationXM = 6.0,
      observationYM = 0.0,
      isCoherent = true,
      driftPhaseOverTime = false,
    )

    fun unequalAmplitudes(): WaveInterferenceParameters = WaveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.90,
      amplitude2M = 0.35,
      relativePhaseDeg = 180.0,
      observationXM = 6.0,
      observationYM = 0.0,
      isCoherent = true,
      driftPhaseOverTime = false,
    )

    fun changingPhase(): WaveInterferenceParameters = WaveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.70,
      amplitude2M = 0.70,
      relativePhaseDeg = 0.0,
      observationXM = 6.0,
      observationYM = 0.0,
      isCoherent = true,
      driftPhaseOverTime = true,
      phaseDriftSpeedDegPerS = 72.0,
    )

    fun incoherentSources(): WaveInterferenceParameters = WaveInterferenceParameters(
      wavelengthM = 0.80,
      sourceSeparationM = 2.40,
      screenDistanceM = 16.0,
      amplitude1M = 0.70,
      amplitude2M = 0.70,
      relativePhaseDeg = 0.0,
      observationXM = 6.0,
      observationYM = 0.0,
      isCoherent = false,
      driftPhaseOverTime = false,
    )

    fun wideFringeSpacing(): WaveInterferenceParameters = WaveInterferenceParameters(
      wavelengthM = 1.20,
      sourceSeparationM = 1.80,
      screenDistanceM = 16.0,
      amplitude1M = 0.70,
      amplitude2M = 0.70,
      relativePhaseDeg = 0.0,
      observationXM = 6.0,
      observationYM = 0.0,
      isCoherent = true,
      driftPhaseOverTime = false,
    )
  }
}

/**
 * Pure Kotlin/JVM analytical interference engine for W32 (Curriculum W50).
 *
 * Reuses [WaveSuperpositionEngine.resultantAmplitude], [WaveSuperpositionEngine.classifyInterference],
 * and [WaveDisplacementPhaseParameters.wrapMinusPiToPi] without duplicating W27's multi-wave/pulse engine
 * or colliding with `com.example.physics.wavepropagation.WaveInterferenceEngine`.
 */
class WaveInterferenceEngine(
  initialParameters: WaveInterferenceParameters = WaveInterferenceParameters.constructiveEqual(),
) {
  var parameters: WaveInterferenceParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun configure(newParameters: WaveInterferenceParameters, resetTime: Boolean = false) {
    parameters = newParameters
    if (resetTime) timeSeconds = 0.0
  }

  fun reset() {
    timeSeconds = 0.0
  }

  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val next = timeSeconds + dtSeconds
    if (!next.isFinite() || next <= timeSeconds) return false
    timeSeconds = next
    return true
  }

  /** Effective relative source phase `φ_eff(t)` in radians (adds drift when enabled). */
  fun effectiveRelativePhaseRad(tSeconds: Double = timeSeconds): Double {
    val p = parameters
    val base = p.relativePhaseRad
    return if (p.isCoherent && p.driftPhaseOverTime) {
      base + (p.phaseDriftSpeedDegPerS * PI / 180.0) * tSeconds
    } else {
      base
    }
  }

  /** Effective wrapped relative phase in degrees `∈ (−180°, 180°]`. */
  fun effectiveRelativePhaseDeg(tSeconds: Double = timeSeconds): Double =
    WaveDisplacementPhaseParameters.wrapMinusPiToPi(effectiveRelativePhaseRad(tSeconds)) * 180.0 / PI

  /**
   * Evaluates exact coherent intensity `I = A₁² + A₂² + 2 A₁ A₂ cos(Δφ)`.
   * Matches `resultantAmplitude²` identically; returns `A₁² + A₂²` when incoherent.
   */
  fun intensityForPhase(phaseDiffRad: Double): Double {
    val p = parameters
    if (!p.isCoherent) return p.incoherentIntensity
    val aR = WaveSuperpositionEngine.resultantAmplitude(p.amplitude1M, p.amplitude2M, phaseDiffRad)
    return aR * aR
  }

  /** Closed-form equal-amplitude interference identity `I = 4 I₀ cos²(Δφ / 2)`. */
  fun equalAmplitudeIntensity(singleWaveIntensity: Double, phaseDiffRad: Double): Double {
    require(singleWaveIntensity.isFinite() && singleWaveIntensity >= 0.0) {
      "singleWaveIntensity must be finite and >= 0"
    }
    require(phaseDiffRad.isFinite()) { "phaseDiffRad must be finite" }
    val c = cos(phaseDiffRad * 0.5)
    return 4.0 * singleWaveIntensity * c * c
  }

  /** Evaluates exact two-source geometry and interference quantities at `(xM, yM)`. */
  fun evaluatePoint(
    xM: Double = parameters.observationXM,
    yM: Double = parameters.observationYM,
    tSeconds: Double = timeSeconds,
  ): CoherentPointEvaluation {
    require(xM.isFinite() && yM.isFinite()) { "observation coordinates must be finite" }
    val p = parameters
    val halfD = p.sourceSeparationM * 0.5
    val r1 = hypot(xM, yM + halfD)
    val r2 = hypot(xM, yM - halfD)
    val deltaR = r2 - r1
    val effPhase = effectiveRelativePhaseRad(tSeconds)
    val deltaPhi = p.waveNumberRadPerM * deltaR + effPhase
    val wrapped = WaveDisplacementPhaseParameters.wrapMinusPiToPi(deltaPhi)
    val aR = if (p.isCoherent) {
      WaveSuperpositionEngine.resultantAmplitude(p.amplitude1M, p.amplitude2M, deltaPhi)
    } else {
      kotlin.math.sqrt(p.incoherentIntensity)
    }
    val classification = if (!p.isCoherent) {
      InterferenceClassification.PARTIAL
    } else {
      WaveSuperpositionEngine.classifyInterference(p.amplitude1M, p.amplitude2M, deltaPhi)
    }
    return CoherentPointEvaluation(
      xM = xM,
      yM = yM,
      r1M = r1,
      r2M = r2,
      pathDifferenceM = deltaR,
      totalPhaseDifferenceRad = deltaPhi,
      wrappedPhaseDifferenceRad = wrapped,
      orderM = deltaR / p.wavelengthM,
      resultantAmplitudeM = aR,
      maxPossibleAmplitudeM = p.maxAmplitudeM,
      minPossibleAmplitudeM = p.minAmplitudeM,
      classification = classification,
    )
  }

  /** Evaluates instantaneous traveling displacements `(y₁, y₂, y₁ + y₂)` at `(xM, yM, t)`. */
  fun evaluateInstantaneous(
    xM: Double = parameters.observationXM,
    yM: Double = parameters.observationYM,
    tSeconds: Double = timeSeconds,
  ): InstantaneousInterferenceSample {
    val p = parameters
    val halfD = p.sourceSeparationM * 0.5
    val r1 = hypot(xM, yM + halfD)
    val r2 = hypot(xM, yM - halfD)
    val k = p.waveNumberRadPerM
    val wt = p.angularFrequencyRadPerS * tSeconds
    val phi2 = effectiveRelativePhaseRad(tSeconds)
    val y1 = p.amplitude1M * sin(k * r1 - wt)
    val y2 = p.amplitude2M * sin(k * r2 - wt + phi2)
    return InstantaneousInterferenceSample(y1M = y1, y2M = y2, resultantM = y1 + y2)
  }

  /**
   * Returns all physically accessible far-field constructive fringe angles `θ_m` where
   * `d sin(θ_m) = (m − φ_eff/(2π)) λ` and `|sin θ_m| < 1`.
   */
  fun constructiveAnglesRad(
    maxAngleRad: Double = DEFAULT_MAX_ANGLE_RAD,
    tSeconds: Double = timeSeconds,
  ): List<Double> = fringeAnglesRad(offsetCycles = 0.0, maxAngleRad = maxAngleRad, tSeconds = tSeconds)

  /**
   * Returns all physically accessible far-field destructive fringe angles `θ_m` where
   * `d sin(θ_m) = (m + 0.5 − φ_eff/(2π)) λ` and `|sin θ_m| < 1`.
   */
  fun destructiveAnglesRad(
    maxAngleRad: Double = DEFAULT_MAX_ANGLE_RAD,
    tSeconds: Double = timeSeconds,
  ): List<Double> = fringeAnglesRad(offsetCycles = 0.5, maxAngleRad = maxAngleRad, tSeconds = tSeconds)

  private fun fringeAnglesRad(
    offsetCycles: Double,
    maxAngleRad: Double,
    tSeconds: Double,
  ): List<Double> {
    val p = parameters
    if (!p.isCoherent || p.sourceSeparationM <= 1e-9 || p.maxAmplitudeM <= 1e-12) return emptyList()
    val phaseCycles = effectiveRelativePhaseRad(tSeconds) / (2.0 * PI)
    val sinLimit = sin(maxAngleRad).coerceIn(0.0, 0.9999)
    val minOrder = ((-sinLimit * p.sourceSeparationM / p.wavelengthM) + phaseCycles - offsetCycles).toInt() - 1
    val maxOrder = ((sinLimit * p.sourceSeparationM / p.wavelengthM) + phaseCycles - offsetCycles).toInt() + 1
    val out = ArrayList<Double>()
    for (m in minOrder..maxOrder) {
      val s = (m + offsetCycles - phaseCycles) * p.wavelengthM / p.sourceSeparationM
      if (abs(s) <= sinLimit) {
        out.add(asin(s))
      }
    }
    return out
  }

  /** Samples the far-field intensity profile `I(θ)` across `[minAngleRad, maxAngleRad]`. */
  fun sampleFarFieldProfile(
    minAngleRad: Double = -DEFAULT_MAX_ANGLE_RAD,
    maxAngleRad: Double = DEFAULT_MAX_ANGLE_RAD,
    sampleCount: Int = DEFAULT_PROFILE_SAMPLES,
    tSeconds: Double = timeSeconds,
  ): List<InterferenceAngleSample> {
    require(minAngleRad.isFinite() && maxAngleRad.isFinite() && maxAngleRad > minAngleRad)
    require(sampleCount >= 3)
    val p = parameters
    val effPhase = effectiveRelativePhaseRad(tSeconds)
    val span = maxAngleRad - minAngleRad
    val denom = (sampleCount - 1).toDouble()
    val normDenom = if (p.maxIntensity > 1e-12) p.maxIntensity else 1.0
    val out = ArrayList<InterferenceAngleSample>(sampleCount)

    for (i in 0 until sampleCount) {
      val theta = minAngleRad + span * (i / denom)
      val deltaR = p.sourceSeparationM * sin(theta)
      val deltaPhi = p.waveNumberRadPerM * deltaR + effPhase
      val intensity = intensityForPhase(deltaPhi)
      val amp = if (p.isCoherent) {
        WaveSuperpositionEngine.resultantAmplitude(p.amplitude1M, p.amplitude2M, deltaPhi)
      } else {
        kotlin.math.sqrt(p.incoherentIntensity)
      }
      out.add(
        InterferenceAngleSample(
          angleRad = theta,
          pathDifferenceM = deltaR,
          phaseDifferenceRad = deltaPhi,
          resultantAmplitudeM = amp,
          intensity = intensity,
          normalizedIntensity = (intensity / normDenom).coerceIn(0.0, 1.0),
        ),
      )
    }
    return out
  }

  /** Compares small-angle far-field fringe spacing `Δy ≈ λL/d` against a reference configuration. */
  fun compareFringeSpacingWith(reference: WaveInterferenceParameters): FringeSpacingComparison {
    val pSpace = parameters.smallAngleFringeSpacingM
    val rSpace = reference.smallAngleFringeSpacingM
    val ratio = if (pSpace != null && rSpace != null && rSpace > 0.0) pSpace / rSpace else null
    return FringeSpacingComparison(
      primaryFringeSpacingM = pSpace,
      referenceFringeSpacingM = rSpace,
      primaryLambdaOverD = parameters.lambdaOverSeparation,
      referenceLambdaOverD = reference.lambdaOverSeparation,
      spacingRatio = ratio,
    )
  }

  companion object {
    const val DEFAULT_PROFILE_SAMPLES = 181
    const val DEFAULT_MAX_ANGLE_RAD = 75.0 * PI / 180.0
  }
}
