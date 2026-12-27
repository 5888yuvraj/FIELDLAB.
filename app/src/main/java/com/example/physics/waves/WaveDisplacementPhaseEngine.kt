package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Qualitative classification of a wrapped phase difference `Δφ ∈ (−π, π]`. */
enum class WavePhaseRelation(val label: String) {
  IN_PHASE("In phase (0 mod 2π)"),
  OPPOSITE_PHASE("Opposite phase (π mod 2π)"),
  QUADRATURE("Quadrature (±π/2)"),
  INTERMEDIATE("Intermediate"),
}

/**
 * Validated SI parameters for W24 — Wave Displacement and Phase.
 *
 * Traveling-wave convention (matching W21/W22):
 * - `+x` (`WavePropagationDirection.RIGHT`): `θ_i(x, t) = k x − ω t + φ_i` (`omegaSign = -1`)
 * - `−x` (`WavePropagationDirection.LEFT`):  `θ_i(x, t) = k x + ω t + φ_i` (`omegaSign = +1`)
 * - `y_i(x, t) = A_i sin(θ_i(x, t))`
 */
data class WaveDisplacementPhaseParameters(
  val amplitude1M: Double = DEFAULT_AMPLITUDE_M,
  val amplitude2M: Double = DEFAULT_AMPLITUDE_M,
  val wavelengthM: Double = DEFAULT_WAVELENGTH_M,
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  val phase1Rad: Double = 0.0,
  val phase2Rad: Double = 0.0,
  val direction: WavePropagationDirection = WavePropagationDirection.RIGHT,
) {
  init {
    require(amplitude1M.isFinite() && amplitude1M >= 0.0) {
      "amplitude1M must be finite and >= 0 m, got $amplitude1M"
    }
    require(amplitude2M.isFinite() && amplitude2M >= 0.0) {
      "amplitude2M must be finite and >= 0 m, got $amplitude2M"
    }
    require(wavelengthM.isFinite() && wavelengthM > 0.0) {
      "wavelengthM must be finite and > 0 m, got $wavelengthM"
    }
    require(frequencyHz.isFinite() && frequencyHz > 0.0) {
      "frequencyHz must be finite and > 0 Hz, got $frequencyHz"
    }
    require(phase1Rad.isFinite()) { "phase1Rad must be finite, got $phase1Rad" }
    require(phase2Rad.isFinite()) { "phase2Rad must be finite, got $phase2Rad" }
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

  /** Sign multiplying `ωt` in `θ(x, t) = kx ± ωt + φ`: `-1` for `+x`, `+1` for `−x`. */
  internal val omegaSign: Double
    get() = if (direction == WavePropagationDirection.RIGHT) -1.0 else 1.0

  /** Initial phase difference between Wave 2 and Wave 1: `Δφ₁₂ = φ₂ − φ₁`. */
  val wavePhaseOffsetRad: Double get() = phase2Rad - phase1Rad

  /** Wrapped initial phase difference `∈ (−π, π]`. */
  val wrappedWavePhaseOffsetRad: Double get() = wrapMinusPiToPi(wavePhaseOffsetRad)

  /** Qualitative relationship between Wave 1 and Wave 2. */
  val wavePhaseRelation: WavePhaseRelation get() = classifyPhaseDifference(wavePhaseOffsetRad)

  /** Exact phasor resultant amplitude `A_res = √(A₁² + A₂² + 2 A₁ A₂ cos(φ₂ − φ₁))`. */
  val resultantAmplitudeM: Double
    get() {
      val sumSq = amplitude1M * amplitude1M + amplitude2M * amplitude2M +
        2.0 * amplitude1M * amplitude2M * cos(wavePhaseOffsetRad)
      return sqrt(sumSq.coerceAtLeast(0.0))
    }

  /**
   * Exact phasor resultant phase constant `φ_res` such that
   * `y₁(x,t) + y₂(x,t) = A_res sin(kx + s ωt + φ_res)`.
   * Returns `0.0` in the degenerate case `A_res = 0`.
   */
  val resultantPhaseRad: Double
    get() {
      if (resultantAmplitudeM <= DEGENERATE_AMP_EPS) return 0.0
      val re = amplitude1M * cos(phase1Rad) + amplitude2M * cos(phase2Rad)
      val im = amplitude1M * sin(phase1Rad) + amplitude2M * sin(phase2Rad)
      return canonicalizeZero(atan2(im, re))
    }

  companion object {
    const val DEFAULT_AMPLITUDE_M: Double = 0.65
    const val DEFAULT_WAVELENGTH_M: Double = 4.0
    const val DEFAULT_FREQUENCY_HZ: Double = 0.5
    private const val DEGENERATE_AMP_EPS: Double = 1e-12
    private const val RELATION_TOL_RAD: Double = 5.0 * PI / 180.0

    fun inPhase(): WaveDisplacementPhaseParameters = WaveDisplacementPhaseParameters(
      amplitude1M = 0.6,
      amplitude2M = 0.6,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      phase1Rad = 0.0,
      phase2Rad = 0.0,
      direction = WavePropagationDirection.RIGHT,
    )

    fun oppositePhase(): WaveDisplacementPhaseParameters = WaveDisplacementPhaseParameters(
      amplitude1M = 0.6,
      amplitude2M = 0.6,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      phase1Rad = 0.0,
      phase2Rad = PI,
      direction = WavePropagationDirection.RIGHT,
    )

    fun quadrature(): WaveDisplacementPhaseParameters = WaveDisplacementPhaseParameters(
      amplitude1M = 0.6,
      amplitude2M = 0.6,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      phase1Rad = 0.0,
      phase2Rad = PI / 2.0,
      direction = WavePropagationDirection.RIGHT,
    )

    fun intermediate(): WaveDisplacementPhaseParameters = WaveDisplacementPhaseParameters(
      amplitude1M = 0.7,
      amplitude2M = 0.55,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      phase1Rad = PI / 12.0, // 15°
      phase2Rad = 3.0 * PI / 4.0, // 135° (Δφ = 120°)
      direction = WavePropagationDirection.RIGHT,
    )

    fun leftTraveling(): WaveDisplacementPhaseParameters = WaveDisplacementPhaseParameters(
      amplitude1M = 0.65,
      amplitude2M = 0.5,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      phase1Rad = 0.0,
      phase2Rad = PI / 3.0, // 60°
      direction = WavePropagationDirection.LEFT,
    )

    fun pathDifferenceHalfLambda(): WaveDisplacementPhaseParameters = WaveDisplacementPhaseParameters(
      amplitude1M = 0.65,
      amplitude2M = 0.65,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      phase1Rad = 0.0,
      phase2Rad = 0.0,
      direction = WavePropagationDirection.RIGHT,
    )

    /** Wraps any angle in radians into `[0, 2π)`. */
    fun wrapZeroToTwoPi(angleRad: Double): Double {
      require(angleRad.isFinite()) { "angleRad must be finite" }
      val twoPi = 2.0 * PI
      var wrapped = angleRad % twoPi
      if (wrapped < 0.0) wrapped += twoPi
      if (wrapped >= twoPi) wrapped = 0.0
      return canonicalizeZero(wrapped)
    }

    /** Wraps any angle in radians into `(−π, π]`. */
    fun wrapMinusPiToPi(angleRad: Double): Double {
      require(angleRad.isFinite()) { "angleRad must be finite" }
      val twoPi = 2.0 * PI
      var wrapped = angleRad % twoPi
      if (wrapped <= -PI) wrapped += twoPi
      if (wrapped > PI) wrapped -= twoPi
      return canonicalizeZero(wrapped)
    }

    /** True when two phases differ by an integer multiple of `2π` within [toleranceRad]. */
    fun arePhasesEquivalent(phiARad: Double, phiBRad: Double, toleranceRad: Double = 1e-6): Boolean {
      require(toleranceRad.isFinite() && toleranceRad >= 0.0) { "toleranceRad must be finite and >= 0" }
      return abs(wrapMinusPiToPi(phiARad - phiBRad)) <= toleranceRad
    }

    /** Classifies a phase difference as in-phase, opposite-phase, quadrature, or intermediate. */
    fun classifyPhaseDifference(deltaPhiRad: Double): WavePhaseRelation {
      val w = abs(wrapMinusPiToPi(deltaPhiRad))
      return when {
        w <= RELATION_TOL_RAD -> WavePhaseRelation.IN_PHASE
        abs(w - PI) <= RELATION_TOL_RAD -> WavePhaseRelation.OPPOSITE_PHASE
        abs(w - 0.5 * PI) <= RELATION_TOL_RAD -> WavePhaseRelation.QUADRATURE
        else -> WavePhaseRelation.INTERMEDIATE
      }
    }

    private fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value
  }
}

/** Complete instantaneous displacement and phase evaluation at `(x, t)` for Waves 1, 2, and their sum. */
data class WaveDisplacementSample(
  val xM: Double,
  val tSeconds: Double,
  val rawPhase1Rad: Double,
  val wrappedPhase1Rad: Double,
  val displacement1M: Double,
  val rawPhase2Rad: Double,
  val wrappedPhase2Rad: Double,
  val displacement2M: Double,
  val resultantDisplacementM: Double,
  val transverseVelocity1MPerS: Double,
)

/** Explicit decomposition of phase difference between `(x₁, t₁)` and `(x₂, t₂)`. */
data class WavePhaseDifferenceAnalysis(
  val x1M: Double,
  val x2M: Double,
  val t1Seconds: Double,
  val t2Seconds: Double,
  val pathDifferenceM: Double,
  val pathDiffWavelengthFraction: Double,
  val timeDifferenceSeconds: Double,
  val timeDiffPeriodFraction: Double,
  /** Pure spatial contribution `Δφ_spatial = k (x₂ − x₁)` (rad) at fixed instant. */
  val spatialPhaseDiffRad: Double,
  /** Pure temporal contribution `Δφ_temporal = s ω (t₂ − t₁)` (rad) at fixed position. */
  val temporalPhaseDiffRad: Double,
  /** Combined total phase difference `θ₁(x₂, t₂) − θ₁(x₁, t₁)` (rad). */
  val totalPhaseDiffRad: Double,
  /** Wrapped spatial phase difference `∈ (−π, π]`. */
  val wrappedSpatialPhaseDiffRad: Double,
  /** Wrapped temporal phase difference `∈ (−π, π]`. */
  val wrappedTemporalPhaseDiffRad: Double,
  /** Wrapped total phase difference `∈ (−π, π]`. */
  val wrappedTotalPhaseDiffRad: Double,
  val spatialRelation: WavePhaseRelation,
  val temporalRelation: WavePhaseRelation,
)

/**
 * Pure Kotlin/JVM engine for W24 — Wave Displacement and Phase.
 * Reuses FIELDLAB's [WavePropagationDirection].
 */
class WaveDisplacementPhaseEngine(
  initialParameters: WaveDisplacementPhaseParameters = WaveDisplacementPhaseParameters.inPhase(),
) {
  var parameters: WaveDisplacementPhaseParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun configure(newParameters: WaveDisplacementPhaseParameters) {
    parameters = newParameters
    timeSeconds = 0.0
  }

  fun reset() {
    timeSeconds = 0.0
  }

  /** Advances simulation time deterministically by [dtSeconds]. Returns `false` if invalid. */
  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val next = timeSeconds + dtSeconds
    if (!next.isFinite() || next <= timeSeconds) return false
    timeSeconds = next
    return true
  }

  /** Evaluates displacement and wrapped/unwrapped phase of Wave 1, Wave 2, and `y₁ + y₂` at `(xM, tSeconds)`. */
  fun evaluate(xM: Double, tSeconds: Double = timeSeconds): WaveDisplacementSample {
    require(xM.isFinite() && tSeconds.isFinite()) { "xM and tSeconds must be finite" }
    val p = parameters
    val k = p.waveNumberRadPerM
    val w = p.angularFrequencyRadPerS
    val base = k * xM + p.omegaSign * w * tSeconds
    val theta1 = base + p.phase1Rad
    val theta2 = base + p.phase2Rad
    val y1 = canonicalizeZero(p.amplitude1M * sin(theta1))
    val y2 = canonicalizeZero(p.amplitude2M * sin(theta2))
    val vy1 = canonicalizeZero(p.omegaSign * p.amplitude1M * w * cos(theta1))
    return WaveDisplacementSample(
      xM = xM,
      tSeconds = tSeconds,
      rawPhase1Rad = canonicalizeZero(theta1),
      wrappedPhase1Rad = WaveDisplacementPhaseParameters.wrapZeroToTwoPi(theta1),
      displacement1M = y1,
      rawPhase2Rad = canonicalizeZero(theta2),
      wrappedPhase2Rad = WaveDisplacementPhaseParameters.wrapZeroToTwoPi(theta2),
      displacement2M = y2,
      resultantDisplacementM = canonicalizeZero(y1 + y2),
      transverseVelocity1MPerS = vy1,
    )
  }

  /**
   * Computes path difference `Δx = (Δφ / 2π) λ` corresponding to a given spatial phase difference [deltaPhiRad].
   */
  fun pathDifferenceForPhase(deltaPhiRad: Double): Double {
    require(deltaPhiRad.isFinite()) { "deltaPhiRad must be finite" }
    return (deltaPhiRad / (2.0 * PI)) * parameters.wavelengthM
  }

  /**
   * Explicitly separates spatial phase difference (`Δφ_x = k Δx`) from temporal phase difference
   * (`Δφ_t = s ω Δt`) between `(x1M, t1Seconds)` and `(x2M, t2Seconds)`.
   */
  fun analyzePhaseDifference(
    x1M: Double,
    x2M: Double,
    t1Seconds: Double = timeSeconds,
    t2Seconds: Double = t1Seconds,
  ): WavePhaseDifferenceAnalysis {
    require(x1M.isFinite() && x2M.isFinite() && t1Seconds.isFinite() && t2Seconds.isFinite()) {
      "Positions and instants must be finite"
    }
    val p = parameters
    val dx = x2M - x1M
    val dt = t2Seconds - t1Seconds
    val dPhiSpatial = p.waveNumberRadPerM * dx
    val dPhiTemporal = p.omegaSign * p.angularFrequencyRadPerS * dt
    val dPhiTotal = dPhiSpatial + dPhiTemporal
    return WavePhaseDifferenceAnalysis(
      x1M = x1M,
      x2M = x2M,
      t1Seconds = t1Seconds,
      t2Seconds = t2Seconds,
      pathDifferenceM = canonicalizeZero(dx),
      pathDiffWavelengthFraction = canonicalizeZero(dx / p.wavelengthM),
      timeDifferenceSeconds = canonicalizeZero(dt),
      timeDiffPeriodFraction = canonicalizeZero(dt / p.periodSeconds),
      spatialPhaseDiffRad = canonicalizeZero(dPhiSpatial),
      temporalPhaseDiffRad = canonicalizeZero(dPhiTemporal),
      totalPhaseDiffRad = canonicalizeZero(dPhiTotal),
      wrappedSpatialPhaseDiffRad = WaveDisplacementPhaseParameters.wrapMinusPiToPi(dPhiSpatial),
      wrappedTemporalPhaseDiffRad = WaveDisplacementPhaseParameters.wrapMinusPiToPi(dPhiTemporal),
      wrappedTotalPhaseDiffRad = WaveDisplacementPhaseParameters.wrapMinusPiToPi(dPhiTotal),
      spatialRelation = WaveDisplacementPhaseParameters.classifyPhaseDifference(dPhiSpatial),
      temporalRelation = WaveDisplacementPhaseParameters.classifyPhaseDifference(dPhiTemporal),
    )
  }

  /** Samples spatial wave values over `[xStartM, xEndM]` at [tSeconds]. */
  fun sampleProfile(
    xStartM: Double,
    xEndM: Double,
    sampleCount: Int = DEFAULT_PROFILE_SAMPLES,
    tSeconds: Double = timeSeconds,
  ): List<WaveDisplacementSample> {
    require(xStartM.isFinite() && xEndM.isFinite() && xEndM > xStartM) { "Invalid spatial range" }
    require(sampleCount >= 2) { "sampleCount must be >= 2" }
    val span = xEndM - xStartM
    val denom = (sampleCount - 1).toDouble()
    val out = ArrayList<WaveDisplacementSample>(sampleCount)
    for (i in 0 until sampleCount) {
      out.add(evaluate(xStartM + span * (i / denom), tSeconds))
    }
    return out
  }

  companion object {
    const val DEFAULT_PROFILE_SAMPLES: Int = 180

    private fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value
  }
}
