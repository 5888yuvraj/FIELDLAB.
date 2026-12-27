package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Validated SI parameters for a 1D sinusoidal traveling wave:
 * - Positive `x` (`WavePropagationDirection.RIGHT`): `y(x, t) = A sin(kx − ωt + φ)`
 * - Negative `x` (`WavePropagationDirection.LEFT`):  `y(x, t) = A sin(kx + ωt + φ)`
 *
 * Medium particles oscillate transversely at fixed `x`; only the wave disturbance propagates.
 */
data class WavePropagationParameters(
  val amplitudeM: Double = DEFAULT_AMPLITUDE_M,
  val wavelengthM: Double = DEFAULT_WAVELENGTH_M,
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  val initialPhaseRad: Double = 0.0,
  val direction: WavePropagationDirection = WavePropagationDirection.RIGHT,
) {
  init {
    require(amplitudeM.isFinite() && amplitudeM >= 0.0) {
      "Amplitude A must be finite and >= 0 m, got $amplitudeM"
    }
    require(wavelengthM.isFinite() && wavelengthM > 0.0) {
      "Wavelength λ must be finite and > 0 m, got $wavelengthM"
    }
    require(frequencyHz.isFinite() && frequencyHz > 0.0) {
      "Frequency f must be finite and > 0 Hz, got $frequencyHz"
    }
    require(initialPhaseRad.isFinite()) {
      "Initial phase φ must be finite, got $initialPhaseRad"
    }
  }

  /** Wave number `k = 2π / λ` (rad/m). */
  val waveNumberRadPerM: Double get() = 2.0 * PI / wavelengthM

  /** Angular frequency `ω = 2π f` (rad/s). */
  val angularFrequencyRadPerS: Double get() = 2.0 * PI * frequencyHz

  /** Period `T = 1 / f` (s). */
  val periodSeconds: Double get() = 1.0 / frequencyHz

  /** Wave propagation (phase) speed `v = f λ = ω / k` (m/s). */
  val waveSpeedMPerS: Double get() = frequencyHz * wavelengthM

  /** Signed propagation velocity (`+v` for RIGHT, `−v` for LEFT). */
  val signedWaveVelocityMPerS: Double
    get() = if (direction == WavePropagationDirection.RIGHT) waveSpeedMPerS else -waveSpeedMPerS

  /** Peak transverse particle speed `v_y,max = A ω` (distinct from wave speed `v = fλ`). */
  val maxParticleSpeedMPerS: Double get() = amplitudeM * angularFrequencyRadPerS

  /** Sign multiplying `ωt` in `sin(kx ± ωt + φ)`: `-1` for `+x`, `+1` for `−x`. */
  internal val omegaSign: Double
    get() = if (direction == WavePropagationDirection.RIGHT) -1.0 else 1.0

  companion object {
    const val DEFAULT_AMPLITUDE_M: Double = 0.8
    const val DEFAULT_WAVELENGTH_M: Double = 4.0
    const val DEFAULT_FREQUENCY_HZ: Double = 0.5

    fun longWavelength(): WavePropagationParameters = WavePropagationParameters(
      amplitudeM = 0.8,
      wavelengthM = 6.0,
      frequencyHz = 0.4,
      initialPhaseRad = 0.0,
      direction = WavePropagationDirection.RIGHT,
    )

    fun shortWavelength(): WavePropagationParameters = WavePropagationParameters(
      amplitudeM = 0.8,
      wavelengthM = 1.8,
      frequencyHz = 0.7,
      initialPhaseRad = 0.0,
      direction = WavePropagationDirection.RIGHT,
    )

    fun lowFrequency(): WavePropagationParameters = WavePropagationParameters(
      amplitudeM = 0.85,
      wavelengthM = 4.0,
      frequencyHz = 0.25,
      initialPhaseRad = 0.0,
      direction = WavePropagationDirection.RIGHT,
    )

    fun highFrequency(): WavePropagationParameters = WavePropagationParameters(
      amplitudeM = 0.85,
      wavelengthM = 4.0,
      frequencyHz = 1.25,
      initialPhaseRad = 0.0,
      direction = WavePropagationDirection.RIGHT,
    )

    fun positiveDirection(): WavePropagationParameters = WavePropagationParameters(
      amplitudeM = 0.8,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      initialPhaseRad = 0.0,
      direction = WavePropagationDirection.RIGHT,
    )

    fun negativeDirection(): WavePropagationParameters = WavePropagationParameters(
      amplitudeM = 0.8,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      initialPhaseRad = 0.0,
      direction = WavePropagationDirection.LEFT,
    )
  }
}

/** Particle kinematics at a single position `x` and instant `t`. */
data class WaveParticleState(
  val positionXM: Double,
  val timeSeconds: Double,
  val phaseRad: Double,
  val displacementYM: Double,
  val transverseVelocityMPerS: Double,
  val transverseAccelerationMPerS2: Double,
)

/** Spatial sample along the 1D medium at fixed time `t`. */
data class WaveSpatialSample(
  val xM: Double,
  val yM: Double,
  val vyMPerS: Double,
  val phaseRad: Double,
)

/** Temporal sample at a fixed particle position `x`. */
data class WaveTemporalSample(
  val tSeconds: Double,
  val yM: Double,
  val vyMPerS: Double,
  val ayMPerS2: Double,
)

/** Phase comparison between two positions `x₁` and `x₂`. */
data class WavePhaseComparison(
  val x1M: Double,
  val x2M: Double,
  val separationM: Double,
  val wavelengthFraction: Double,
  val rawPhaseDiffRad: Double,
  val wrappedPhaseDiffRad: Double,
)

/**
 * Pure Kotlin/JVM analytical engine for W21 Wave Motion and Wave Propagation.
 * Reuses FIELDLAB's [WavePropagationDirection].
 */
class WavePropagationEngine(
  initialParameters: WavePropagationParameters = WavePropagationParameters.positiveDirection(),
) {
  var parameters: WavePropagationParameters = initialParameters
    private set

  private var timeSeconds: Double = 0.0

  val simulationTimeSeconds: Double get() = timeSeconds

  fun configure(newParameters: WavePropagationParameters) {
    parameters = newParameters
    timeSeconds = 0.0
  }

  fun reset() {
    timeSeconds = 0.0
  }

  /** Advances time deterministically by [dtSeconds]. Returns `false` for invalid timesteps. */
  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val next = timeSeconds + dtSeconds
    if (!next.isFinite() || next <= timeSeconds) return false
    timeSeconds = next
    return true
  }

  /** Evaluates transverse displacement, velocity, and acceleration at `(xM, timeSeconds)`. */
  fun evaluateParticle(xM: Double, tSeconds: Double = timeSeconds): WaveParticleState {
    require(xM.isFinite() && tSeconds.isFinite()) { "xM and tSeconds must be finite" }
    val p = parameters
    val k = p.waveNumberRadPerM
    val w = p.angularFrequencyRadPerS
    val phase = k * xM + p.omegaSign * w * tSeconds + p.initialPhaseRad
    val y = canonicalizeZero(p.amplitudeM * sin(phase))
    val vy = canonicalizeZero(p.omegaSign * p.amplitudeM * w * cos(phase))
    val ay = canonicalizeZero(-w * w * y)
    return WaveParticleState(
      positionXM = xM,
      timeSeconds = tSeconds,
      phaseRad = canonicalizeZero(phase),
      displacementYM = y,
      transverseVelocityMPerS = vy,
      transverseAccelerationMPerS2 = ay,
    )
  }

  /** Computes time required for a wavefront to traverse [distanceM] (`>= 0`). */
  fun travelTimeForDistance(distanceM: Double): Double {
    require(distanceM.isFinite() && distanceM >= 0.0) { "distanceM must be finite and >= 0" }
    return distanceM / parameters.waveSpeedMPerS
  }

  /** Computes signed displacement of a constant-phase wavefront over [durationSeconds]. */
  fun wavefrontDisplacement(durationSeconds: Double): Double {
    require(durationSeconds.isFinite()) { "durationSeconds must be finite" }
    return parameters.signedWaveVelocityMPerS * durationSeconds
  }

  /**
   * Returns a constant-phase crest position (`phase = π/2 mod 2π`) inside `[xStartM, xStartM + λ)`
   * shifted smoothly along the direction of propagation over time.
   */
  fun trackedCrestPosition(xStartM: Double, xEndM: Double, tSeconds: Double = timeSeconds): Double {
    val span = xEndM - xStartM
    require(span.isFinite() && span > 0.0) { "Spatial span must be finite and > 0" }
    val p = parameters
    // At t = 0, first crest satisfies kx + φ = π/2.
    val x0 = (0.5 * PI - p.initialPhaseRad) / p.waveNumberRadPerM
    val raw = x0 + p.signedWaveVelocityMPerS * tSeconds
    val offset = (((raw - xStartM) % span) + span) % span
    return xStartM + offset
  }

  /** Computes spatial phase difference `Δφ = k (x₂ − x₁)` between two positions. */
  fun comparePhase(x1M: Double, x2M: Double): WavePhaseComparison {
    require(x1M.isFinite() && x2M.isFinite()) { "Positions must be finite" }
    val sep = x2M - x1M
    val raw = parameters.waveNumberRadPerM * sep
    return WavePhaseComparison(
      x1M = x1M,
      x2M = x2M,
      separationM = canonicalizeZero(sep),
      wavelengthFraction = canonicalizeZero(sep / parameters.wavelengthM),
      rawPhaseDiffRad = canonicalizeZero(raw),
      wrappedPhaseDiffRad = wrapToMinusPiPi(raw),
    )
  }

  /** Generates spatial wave profile samples over `[xStartM, xEndM]` at fixed [tSeconds]. */
  fun sampleProfile(
    xStartM: Double,
    xEndM: Double,
    sampleCount: Int = DEFAULT_PROFILE_SAMPLES,
    tSeconds: Double = timeSeconds,
  ): List<WaveSpatialSample> {
    require(xStartM.isFinite() && xEndM.isFinite() && xEndM > xStartM) { "Invalid spatial range" }
    require(sampleCount >= 2) { "sampleCount must be >= 2" }
    require(tSeconds.isFinite()) { "tSeconds must be finite" }
    val span = xEndM - xStartM
    val denom = (sampleCount - 1).toDouble()
    val out = ArrayList<WaveSpatialSample>(sampleCount)
    for (i in 0 until sampleCount) {
      val x = xStartM + span * (i / denom)
      val state = evaluateParticle(x, tSeconds)
      out.add(WaveSpatialSample(x, state.displacementYM, state.transverseVelocityMPerS, state.phaseRad))
    }
    return out
  }

  /** Generates temporal displacement/velocity samples at fixed [xM] over `[tStartSeconds, tEndSeconds]`. */
  fun sampleParticleHistory(
    xM: Double,
    tStartSeconds: Double,
    tEndSeconds: Double,
    sampleCount: Int = DEFAULT_HISTORY_SAMPLES,
  ): List<WaveTemporalSample> {
    require(xM.isFinite()) { "xM must be finite" }
    require(tStartSeconds.isFinite() && tEndSeconds.isFinite() && tEndSeconds > tStartSeconds) {
      "Invalid temporal range"
    }
    require(sampleCount >= 2) { "sampleCount must be >= 2" }
    val span = tEndSeconds - tStartSeconds
    val denom = (sampleCount - 1).toDouble()
    val out = ArrayList<WaveTemporalSample>(sampleCount)
    for (i in 0 until sampleCount) {
      val t = tStartSeconds + span * (i / denom)
      val state = evaluateParticle(xM, t)
      out.add(WaveTemporalSample(t, state.displacementYM, state.transverseVelocityMPerS, state.transverseAccelerationMPerS2))
    }
    return out
  }

  companion object {
    const val DEFAULT_PROFILE_SAMPLES: Int = 240
    const val DEFAULT_HISTORY_SAMPLES: Int = 200

    private fun wrapToMinusPiPi(angleRad: Double): Double {
      var a = angleRad
      while (a <= -PI) a += 2.0 * PI
      while (a > PI) a -= 2.0 * PI
      return canonicalizeZero(a)
    }

    private fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value
  }
}
