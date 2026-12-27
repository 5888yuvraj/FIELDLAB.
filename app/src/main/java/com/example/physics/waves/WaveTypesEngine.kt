package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Fundamental polarization/displacement classifications compared in W22. */
enum class WaveType {
  /** Particle displacement strictly perpendicular to propagation (`ξ = 0, η = A sin θ`). */
  TRANSVERSE,

  /** Particle displacement strictly parallel to propagation (`ξ = A sin θ, η = 0`). */
  LONGITUDINAL,

  /**
   * Two-component displacement field with both parallel and perpendicular components
   * (`ξ = A_x sin(θ + δ), η = A_y sin θ`). Models specific coupled-motion media such as
   * surface gravity waves or Rayleigh-like waves — not a universal property of all media.
   */
  MIXED,
}

/** Classification of a single particle's path in the `(ξ, η)` displacement plane. */
enum class ParticleTrajectoryKind(val label: String) {
  TRANSVERSE_LINE("Vertical line (⊥)"),
  LONGITUDINAL_LINE("Horizontal line (∥)"),
  DIAGONAL_IN_PHASE("Diagonal line (0°)"),
  DIAGONAL_ANTI_PHASE("Diagonal line (180°)"),
  ELLIPTICAL_CW("Ellipse (CW)"),
  ELLIPTICAL_CCW("Ellipse (CCW)"),
  CIRCULAR_CW("Circle (CW)"),
  CIRCULAR_CCW("Circle (CCW)"),
}

/**
 * Validated SI parameters for W22 Types of Waves.
 *
 * Traveling-wave phase convention (matching W21 [WavePropagationEngine]):
 * - `+x` (`WavePropagationDirection.RIGHT`): `θ(x, t) = kx − ωt + φ` (`omegaSign = -1`)
 * - `−x` (`WavePropagationDirection.LEFT`):  `θ(x, t) = kx + ωt + φ` (`omegaSign = +1`)
 *
 * Small-amplitude longitudinal density variation:
 * - Strain `ε = ∂ξ/∂x = k A_x cos(θ + δ)`
 * - Relative density perturbation `Δρ/ρ₀ = −∂ξ/∂x = −k A_x cos(θ + δ)`
 *   - Compression: `Δρ/ρ₀ > 0` (`ε < 0`, particles crowded together)
 *   - Rarefaction: `Δρ/ρ₀ < 0` (`ε > 0`, particles spread apart)
 */
data class WaveTypeParameters(
  val waveType: WaveType = WaveType.TRANSVERSE,
  val amplitudeM: Double = DEFAULT_AMPLITUDE_M,
  val wavelengthM: Double = DEFAULT_WAVELENGTH_M,
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  val initialPhaseRad: Double = 0.0,
  val direction: WavePropagationDirection = WavePropagationDirection.RIGHT,
  /** Ratio `A_x / A_y` used when [waveType] is [WaveType.MIXED]. */
  val mixedLongitudinalRatio: Double = 1.0,
  /** Phase lead `δ` (rad) of longitudinal component `ξ` relative to transverse `η` in [WaveType.MIXED]. */
  val mixedPhaseDiffRad: Double = PI / 2.0,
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
    require(mixedLongitudinalRatio.isFinite() && mixedLongitudinalRatio >= 0.0) {
      "mixedLongitudinalRatio must be finite and >= 0, got $mixedLongitudinalRatio"
    }
    require(mixedPhaseDiffRad.isFinite()) {
      "mixedPhaseDiffRad must be finite, got $mixedPhaseDiffRad"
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

  /** Signed propagation velocity (`+v` for `+x`, `−v` for `−x`). */
  val signedWaveVelocityMPerS: Double
    get() = if (direction == WavePropagationDirection.RIGHT) waveSpeedMPerS else -waveSpeedMPerS

  /** Longitudinal displacement amplitude `A_x` (m). */
  val longitudinalAmplitudeM: Double
    get() = when (waveType) {
      WaveType.TRANSVERSE -> 0.0
      WaveType.LONGITUDINAL -> amplitudeM
      WaveType.MIXED -> amplitudeM * mixedLongitudinalRatio
    }

  /** Transverse displacement amplitude `A_y` (m). */
  val transverseAmplitudeM: Double
    get() = when (waveType) {
      WaveType.TRANSVERSE -> amplitudeM
      WaveType.LONGITUDINAL -> 0.0
      WaveType.MIXED -> amplitudeM
    }

  /** Maximum particle displacement magnitude along the orbit. */
  val maxDisplacementM: Double
    get() = when (waveType) {
      WaveType.TRANSVERSE, WaveType.LONGITUDINAL -> amplitudeM
      WaveType.MIXED -> sqrt(longitudinalAmplitudeM * longitudinalAmplitudeM + transverseAmplitudeM * transverseAmplitudeM)
    }

  /** Maximum particle speed for reference scaling (`max(A_x, A_y) * ω` or resultant bound). */
  val maxComponentSpeedMPerS: Double
    get() = max(longitudinalAmplitudeM, transverseAmplitudeM) * angularFrequencyRadPerS

  /** Peak linear longitudinal strain magnitude `|∂ξ/∂x|_max = k A_x` (dimensionless). */
  val maxLongitudinalStrain: Double get() = waveNumberRadPerM * longitudinalAmplitudeM

  /**
   * True when the small-amplitude linear acoustic assumption holds cleanly without particles
   * overtaking one another (`k A_x < 1`).
   */
  val isSmallAmplitudeValid: Boolean get() = maxLongitudinalStrain < 1.0

  /** Sign multiplying `ωt` in `θ = kx ± ωt + φ`: `-1` for `+x`, `+1` for `−x`. */
  internal val omegaSign: Double
    get() = if (direction == WavePropagationDirection.RIGHT) -1.0 else 1.0

  /** Classifies the single-particle trajectory in the `(ξ, η)` displacement plane. */
  val trajectoryKind: ParticleTrajectoryKind
    get() {
      val ax = longitudinalAmplitudeM
      val ay = transverseAmplitudeM
      if (ax <= EPS) return ParticleTrajectoryKind.TRANSVERSE_LINE
      if (ay <= EPS) return ParticleTrajectoryKind.LONGITUDINAL_LINE
      val sinD = sin(mixedPhaseDiffRad)
      val cosD = cos(mixedPhaseDiffRad)
      if (abs(sinD) < LINEAR_EPS) {
        return if (cosD >= 0.0) {
          ParticleTrajectoryKind.DIAGONAL_IN_PHASE
        } else {
          ParticleTrajectoryKind.DIAGONAL_ANTI_PHASE
        }
      }
      // Signed cross product ξ v_y − η v_x = omegaSign * ω * A_x * A_y * sin(δ)
      // Negative => clockwise in standard (+x right, +y up) coordinates.
      val isCounterClockwise = (omegaSign * sinD) > 0.0
      val isCircular = abs(ax - ay) / max(ax, ay) < CIRCLE_RATIO_EPS && abs(cosD) < LINEAR_EPS
      return when {
        isCircular && isCounterClockwise -> ParticleTrajectoryKind.CIRCULAR_CCW
        isCircular -> ParticleTrajectoryKind.CIRCULAR_CW
        isCounterClockwise -> ParticleTrajectoryKind.ELLIPTICAL_CCW
        else -> ParticleTrajectoryKind.ELLIPTICAL_CW
      }
    }

  companion object {
    const val DEFAULT_AMPLITUDE_M: Double = 0.35
    const val DEFAULT_WAVELENGTH_M: Double = 4.0
    const val DEFAULT_FREQUENCY_HZ: Double = 0.5
    private const val EPS = 1e-9
    private const val LINEAR_EPS = 1e-2
    private const val CIRCLE_RATIO_EPS = 2e-2

    fun transverseString(): WaveTypeParameters = WaveTypeParameters(
      waveType = WaveType.TRANSVERSE,
      amplitudeM = 0.45,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      direction = WavePropagationDirection.RIGHT,
    )

    fun longitudinalSound(): WaveTypeParameters = WaveTypeParameters(
      waveType = WaveType.LONGITUDINAL,
      amplitudeM = 0.32,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      direction = WavePropagationDirection.RIGHT,
    )

    fun mixedCircular(): WaveTypeParameters = WaveTypeParameters(
      waveType = WaveType.MIXED,
      amplitudeM = 0.32,
      wavelengthM = 4.0,
      frequencyHz = 0.45,
      direction = WavePropagationDirection.RIGHT,
      mixedLongitudinalRatio = 1.0,
      mixedPhaseDiffRad = PI / 2.0,
    )

    fun mixedElliptical(): WaveTypeParameters = WaveTypeParameters(
      waveType = WaveType.MIXED,
      amplitudeM = 0.34,
      wavelengthM = 4.0,
      frequencyHz = 0.45,
      direction = WavePropagationDirection.RIGHT,
      mixedLongitudinalRatio = 0.6,
      mixedPhaseDiffRad = PI / 2.0,
    )

    fun mixedLinearDiagonal(): WaveTypeParameters = WaveTypeParameters(
      waveType = WaveType.MIXED,
      amplitudeM = 0.32,
      wavelengthM = 4.0,
      frequencyHz = 0.45,
      direction = WavePropagationDirection.RIGHT,
      mixedLongitudinalRatio = 1.0,
      mixedPhaseDiffRad = 0.0,
    )

    fun mixedRetrograde(): WaveTypeParameters = WaveTypeParameters(
      waveType = WaveType.MIXED,
      amplitudeM = 0.32,
      wavelengthM = 4.0,
      frequencyHz = 0.45,
      direction = WavePropagationDirection.RIGHT,
      mixedLongitudinalRatio = 1.0,
      mixedPhaseDiffRad = -PI / 2.0,
    )
  }
}

/** Complete particle kinematics and local density state at equilibrium position `x` and time `t`. */
data class WaveTypeParticleState(
  val equilibriumXM: Double,
  val timeSeconds: Double,
  val phaseRad: Double,
  /** Longitudinal displacement `ξ(x, t)` parallel to propagation (m). */
  val longitudinalDisplacementM: Double,
  /** Transverse displacement `η(x, t)` perpendicular to propagation (m). */
  val transverseDisplacementM: Double,
  /** Instantaneous displaced horizontal coordinate `x + ξ(x, t)` (m). */
  val displacedXM: Double,
  val longitudinalVelocityMPerS: Double,
  val transverseVelocityMPerS: Double,
  val longitudinalAccelerationMPerS2: Double,
  val transverseAccelerationMPerS2: Double,
  /** Local linear longitudinal strain `ε = ∂ξ/∂x` (dimensionless). */
  val strain: Double,
  /** Relative density perturbation `Δρ/ρ₀ = −∂ξ/∂x` (`> 0` compression, `< 0` rarefaction). */
  val relativeDensityChange: Double,
) {
  val displacementMagnitudeM: Double
    get() = sqrt(
      longitudinalDisplacementM * longitudinalDisplacementM +
        transverseDisplacementM * transverseDisplacementM,
    )

  val speedMPerS: Double
    get() = sqrt(
      longitudinalVelocityMPerS * longitudinalVelocityMPerS +
        transverseVelocityMPerS * transverseVelocityMPerS,
    )

  val accelerationMagnitudeMPerS2: Double
    get() = sqrt(
      longitudinalAccelerationMPerS2 * longitudinalAccelerationMPerS2 +
        transverseAccelerationMPerS2 * transverseAccelerationMPerS2,
    )

  /** True when local medium density exceeds equilibrium density (`Δρ/ρ₀ > 0`). */
  val isCompression: Boolean get() = relativeDensityChange > 1e-6

  /** True when local medium density is below equilibrium density (`Δρ/ρ₀ < 0`). */
  val isRarefaction: Boolean get() = relativeDensityChange < -1e-6
}

/** Single sampled point on a particle's closed `(ξ, η)` displacement orbit. */
data class WaveTypeTrajectoryPoint(
  val xiM: Double,
  val etaM: Double,
)

/**
 * Pure Kotlin/JVM analytical engine for W22 Types of Waves.
 * Compares transverse, longitudinal, and mixed two-component wave propagation.
 */
class WaveTypesEngine(
  initialParameters: WaveTypeParameters = WaveTypeParameters.transverseString(),
) {
  var parameters: WaveTypeParameters = initialParameters
    private set

  private var timeSeconds: Double = 0.0

  val simulationTimeSeconds: Double get() = timeSeconds

  fun configure(newParameters: WaveTypeParameters) {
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

  /** Evaluates particle displacement, velocity, acceleration, strain, and density change at `(xM, tSeconds)`. */
  fun evaluateParticle(xM: Double, tSeconds: Double = timeSeconds): WaveTypeParticleState {
    require(xM.isFinite() && tSeconds.isFinite()) { "xM and tSeconds must be finite" }
    val p = parameters
    val k = p.waveNumberRadPerM
    val w = p.angularFrequencyRadPerS
    val theta = k * xM + p.omegaSign * w * tSeconds + p.initialPhaseRad

    val ax = p.longitudinalAmplitudeM
    val ay = p.transverseAmplitudeM
    val delta = if (p.waveType == WaveType.MIXED) p.mixedPhaseDiffRad else 0.0

    val xiPhase = theta + delta
    val xi = if (ax == 0.0) 0.0 else canonicalizeZero(ax * sin(xiPhase))
    val eta = if (ay == 0.0) 0.0 else canonicalizeZero(ay * sin(theta))

    val vx = if (ax == 0.0) 0.0 else canonicalizeZero(p.omegaSign * ax * w * cos(xiPhase))
    val vy = if (ay == 0.0) 0.0 else canonicalizeZero(p.omegaSign * ay * w * cos(theta))

    val aX = if (ax == 0.0) 0.0 else canonicalizeZero(-w * w * xi)
    val aY = if (ay == 0.0) 0.0 else canonicalizeZero(-w * w * eta)

    val strain = if (ax == 0.0) 0.0 else canonicalizeZero(k * ax * cos(xiPhase))
    val deltaRhoOverRho0 = canonicalizeZero(-strain)

    return WaveTypeParticleState(
      equilibriumXM = xM,
      timeSeconds = tSeconds,
      phaseRad = canonicalizeZero(theta),
      longitudinalDisplacementM = xi,
      transverseDisplacementM = eta,
      displacedXM = canonicalizeZero(xM + xi),
      longitudinalVelocityMPerS = vx,
      transverseVelocityMPerS = vy,
      longitudinalAccelerationMPerS2 = aX,
      transverseAccelerationMPerS2 = aY,
      strain = strain,
      relativeDensityChange = deltaRhoOverRho0,
    )
  }

  /**
   * Returns a tracked constant-phase feature position inside `[xStartM, xEndM)`:
   * - Transverse / Mixed: transverse crest (`θ = π/2 mod 2π`).
   * - Longitudinal: compression maximum (`Δρ/ρ₀ = +kA`, i.e., `θ = π mod 2π`).
   */
  fun trackedFeaturePosition(xStartM: Double, xEndM: Double, tSeconds: Double = timeSeconds): Double {
    val span = xEndM - xStartM
    require(span.isFinite() && span > 0.0) { "Spatial span must be finite and > 0" }
    val p = parameters
    val targetPhase = if (p.waveType == WaveType.LONGITUDINAL) PI else 0.5 * PI
    val x0 = (targetPhase - p.initialPhaseRad) / p.waveNumberRadPerM
    val raw = x0 + p.signedWaveVelocityMPerS * tSeconds
    val offset = (((raw - xStartM) % span) + span) % span
    return xStartM + offset
  }

  /** Samples a uniform array of equilibrium medium particles over `[xStartM, xEndM]` at [tSeconds]. */
  fun sampleMediumParticles(
    xStartM: Double,
    xEndM: Double,
    particleCount: Int = DEFAULT_PARTICLE_COUNT,
    tSeconds: Double = timeSeconds,
  ): List<WaveTypeParticleState> {
    require(xStartM.isFinite() && xEndM.isFinite() && xEndM > xStartM) { "Invalid spatial range" }
    require(particleCount >= 2) { "particleCount must be >= 2" }
    require(tSeconds.isFinite()) { "tSeconds must be finite" }
    val span = xEndM - xStartM
    val denom = (particleCount - 1).toDouble()
    val out = ArrayList<WaveTypeParticleState>(particleCount)
    for (i in 0 until particleCount) {
      val x = xStartM + span * (i / denom)
      out.add(evaluateParticle(x, tSeconds))
    }
    return out
  }

  /**
   * Samples one full period of a selected particle's displacement trajectory `(ξ(t), η(t))`
   * centered around its equilibrium position `(0, 0)`.
   */
  fun sampleParticleTrajectory(
    xM: Double,
    sampleCount: Int = DEFAULT_TRAJECTORY_SAMPLES,
  ): List<WaveTypeTrajectoryPoint> {
    require(xM.isFinite()) { "xM must be finite" }
    require(sampleCount >= 8) { "sampleCount must be >= 8" }
    val period = parameters.periodSeconds
    val out = ArrayList<WaveTypeTrajectoryPoint>(sampleCount)
    for (i in 0 until sampleCount) {
      val t = period * (i.toDouble() / (sampleCount - 1).toDouble())
      val state = evaluateParticle(xM, t)
      out.add(WaveTypeTrajectoryPoint(state.longitudinalDisplacementM, state.transverseDisplacementM))
    }
    return out
  }

  /**
   * Computes actual adjacent spacing ratio `(x_{i+1} + ξ_{i+1}) − (x_i + ξ_i)` divided by `Δx₀`.
   * Values `< 1` indicate local compression; values `> 1` indicate rarefaction.
   */
  fun localSpacingRatio(x1M: Double, x2M: Double, tSeconds: Double = timeSeconds): Double {
    val dx0 = x2M - x1M
    require(dx0.isFinite() && dx0 > 0.0) { "x2M must be strictly greater than x1M" }
    val p1 = evaluateParticle(x1M, tSeconds)
    val p2 = evaluateParticle(x2M, tSeconds)
    return (p2.displacedXM - p1.displacedXM) / dx0
  }

  companion object {
    const val DEFAULT_PARTICLE_COUNT: Int = 29
    const val DEFAULT_TRAJECTORY_SAMPLES: Int = 96

    private fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value
  }
}
