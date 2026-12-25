package com.example.physics.waves

import com.example.physics.FIXED_DT
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure, deterministic 1D two-mass coupled harmonic oscillator engine in SI units.
 *
 * Zero Android, AndroidX, or Compose dependencies.
 *
 * Governing equations (undamped, unforced):
 * - `m₁ · d²x₁/dt² = -(k₁ + k_c) x₁ + k_c x₂`
 * - `m₂ · d²x₂/dt² =  k_c x₁ - (k₂ + k_c) x₂`
 *
 * Capabilities:
 * - Analytical normal-mode decomposition (`K φ = ω² M φ`, `φᵢᵀ M φⱼ = δᵢⱼ`).
 * - Exact modal coordinate projection, physical reconstruction, and analytical reference state
 *   at arbitrary nonnegative simulation times.
 * - Conservative simultaneous Velocity Verlet numerical integration with zero heap allocations
 *   inside the internal substep loop.
 * - Phase stability limiter enforcing `ω_max · dtSub ≤ maxPhaseStep` (default `0.1 rad`)
 *   within [maxInternalSubsteps] (default [MAX_INTERNAL_SUBSTEPS] = `256`).
 * - Atomic state rollback on invalid timesteps, substep overflow, or non-finite intermediates.
 */
class CoupledOscillatorEngine(
  val parameters: CoupledOscillatorParameters,
  val maxPhaseStep: Double = MAX_OSCILLATION_PHASE_STEP,
  val maxInternalSubsteps: Int = MAX_INTERNAL_SUBSTEPS,
) {
  init {
    require(maxPhaseStep.isFinite() && maxPhaseStep > 0.0) {
      "maxPhaseStep must be finite and > 0 rad, got $maxPhaseStep"
    }
    require(maxInternalSubsteps >= 1) {
      "maxInternalSubsteps must be >= 1, got $maxInternalSubsteps"
    }
  }

  private val m1: Double = parameters.mass1
  private val m2: Double = parameters.mass2
  private val invM1: Double = 1.0 / m1
  private val invM2: Double = 1.0 / m2
  private val sqrtM1: Double = sqrt(m1)
  private val sqrtM2: Double = sqrt(m2)
  private val k1: Double = parameters.springConstant1
  private val k2: Double = parameters.springConstant2
  private val kc: Double = parameters.couplingConstant
  private val k1Eff: Double = k1 + kc
  private val k2Eff: Double = k2 + kc

  /** Complete analytical normal-mode analysis sorted from lower to higher frequency. */
  val normalModes: NormalModeAnalysis = solveNormalModes(
    mass1 = m1,
    mass2 = m2,
    springConstant1 = k1,
    springConstant2 = k2,
    couplingConstant = kc,
  )

  /** Lower-frequency normal mode (`ω₁`). */
  val mode1: NormalMode = normalModes.mode1

  /** Higher-frequency normal mode (`ω₂`). */
  val mode2: NormalMode = normalModes.mode2

  /** Highest normal-mode angular frequency `ω_max = ω₂` (`rad/s`), governing stability substepping. */
  val maxAngularFrequency: Double = normalModes.maxAngularFrequency

  // Precomputed mass-normalized orthonormal eigenvectors (u = M^(1/2) phi) for well-conditioned projection.
  private val u1x: Double = mode1.massNormalizedVector1
  private val u1y: Double = mode1.massNormalizedVector2
  private val u2x: Double = mode2.massNormalizedVector1
  private val u2y: Double = mode2.massNormalizedVector2

  // Precomputed physical eigenvectors (phi = M^(-1/2) u) for physical reconstruction.
  private val phi1x: Double = mode1.eigenvector1
  private val phi1y: Double = mode1.eigenvector2
  private val phi2x: Double = mode2.eigenvector1
  private val phi2y: Double = mode2.eigenvector2

  /** Initial modal coordinates `(q₁(0), q₂(0), q̇₁(0), q̇₂(0))`. */
  val initialModalCoordinates: ModalCoordinates = projectToModal(
    x1 = parameters.initialDisplacement1,
    x2 = parameters.initialDisplacement2,
    v1 = parameters.initialVelocity1,
    v2 = parameters.initialVelocity2,
  )

  /** Initial total mechanical energy `E₀ = E_K(0) + E_P(0)` in joules (`J`). */
  val initialTotalEnergy: Double = parameters.initialTotalEnergy

  /** Current displacement of mass 1 from equilibrium (`m`). */
  var displacement1: Double = parameters.initialDisplacement1
    private set

  /** Current displacement of mass 2 from equilibrium (`m`). */
  var displacement2: Double = parameters.initialDisplacement2
    private set

  /** Current velocity of mass 1 (`m/s`). */
  var velocity1: Double = parameters.initialVelocity1
    private set

  /** Current velocity of mass 2 (`m/s`). */
  var velocity2: Double = parameters.initialVelocity2
    private set

  /** Accumulated simulation time (`s`). */
  var simulationTime: Double = 0.0
    private set

  /** Number of accepted outer [step] calls since initialization or [reset]. */
  var stepCount: Long = 0L
    private set

  /** Number of internal Velocity Verlet substeps executed on the most recently accepted [step]. */
  var lastSubsteps: Int = 0
    private set

  /** Restores both masses, velocities, simulation time, and step counters to initial conditions. */
  fun reset() {
    displacement1 = parameters.initialDisplacement1
    displacement2 = parameters.initialDisplacement2
    velocity1 = parameters.initialVelocity1
    velocity2 = parameters.initialVelocity2
    simulationTime = 0.0
    stepCount = 0L
    lastSubsteps = 0
  }

  /** Instantaneous acceleration of mass 1: `a₁ = (-(k₁ + k_c) x₁ + k_c x₂) / m₁` (`m/s²`). */
  fun acceleration1At(x1: Double = displacement1, x2: Double = displacement2): Double =
    (-k1Eff * x1 + kc * x2) * invM1

  /** Instantaneous acceleration of mass 2: `a₂ = (k_c x₁ - (k₂ + k_c) x₂) / m₂` (`m/s²`). */
  fun acceleration2At(x1: Double = displacement1, x2: Double = displacement2): Double =
    (kc * x1 - k2Eff * x2) * invM2

  /** Instantaneous total kinetic energy `E_K = ½ m₁ v₁² + ½ m₂ v₂²` (`J`). */
  fun kineticEnergy(): Double =
    0.5 * m1 * velocity1 * velocity1 + 0.5 * m2 * velocity2 * velocity2

  /** Instantaneous total potential energy `E_P = ½ k₁ x₁² + ½ k₂ x₂² + ½ k_c (x₁ - x₂)²` (`J`). */
  fun potentialEnergy(): Double {
    val dx = displacement1 - displacement2
    return (0.5 * k1 * displacement1 * displacement1 + 0.5 * k2 * displacement2 * displacement2) +
      0.5 * kc * dx * dx
  }

  /** Instantaneous detailed mechanical energy breakdown (`J`). */
  fun energy(): CoupledEnergy = computeEnergy(
    mass1 = m1,
    mass2 = m2,
    springConstant1 = k1,
    springConstant2 = k2,
    couplingConstant = kc,
    x1 = displacement1,
    x2 = displacement2,
    v1 = velocity1,
    v2 = velocity2,
  )

  /**
   * Projects physical coordinates `(x₁, x₂, v₁, v₂)` into mass-normalized modal coordinates:
   * - `qᵢ = φᵢᵀ M x = uᵢᵀ M¹/² x`
   * - `q̇ᵢ = φᵢᵀ M v = uᵢᵀ M¹/² v`
   *
   * Using `uᵢᵀ M¹/²` avoids premature overflow/underflow of `φᵢ · m` for extreme masses.
   */
  fun projectToModal(
    x1: Double = displacement1,
    x2: Double = displacement2,
    v1: Double = velocity1,
    v2: Double = velocity2,
  ): ModalCoordinates {
    require(x1.isFinite() && x2.isFinite() && v1.isFinite() && v2.isFinite()) {
      "Physical state must be finite for modal projection"
    }
    val sx1 = sqrtM1 * x1
    val sx2 = sqrtM2 * x2
    val sv1 = sqrtM1 * v1
    val sv2 = sqrtM2 * v2
    val q1 = u1x * sx1 + u1y * sx2
    val q2 = u2x * sx1 + u2y * sx2
    val qDot1 = u1x * sv1 + u1y * sv2
    val qDot2 = u2x * sv1 + u2y * sv2
    require(q1.isFinite() && q2.isFinite() && qDot1.isFinite() && qDot2.isFinite()) {
      "Projected modal coordinates must be finite"
    }
    return ModalCoordinates(q1 = q1, q2 = q2, qDot1 = qDot1, qDot2 = qDot2)
  }

  /**
   * Reconstructs physical displacements `x = φ₁ q₁ + φ₂ q₂` from modal displacements `(q₁, q₂)`.
   */
  fun reconstructDisplacement(q1: Double, q2: Double): Pair<Double, Double> {
    require(q1.isFinite() && q2.isFinite()) {
      "Modal displacements must be finite"
    }
    val x1 = phi1x * q1 + phi2x * q2
    val x2 = phi1y * q1 + phi2y * q2
    require(x1.isFinite() && x2.isFinite()) {
      "Reconstructed displacements must be finite"
    }
    return x1 to x2
  }

  /**
   * Reconstructs physical velocities `v = φ₁ q̇₁ + φ₂ q̇₂` from modal velocities `(q̇₁, q̇₂)`.
   */
  fun reconstructVelocity(qDot1: Double, qDot2: Double): Pair<Double, Double> {
    require(qDot1.isFinite() && qDot2.isFinite()) {
      "Modal velocities must be finite"
    }
    val v1 = phi1x * qDot1 + phi2x * qDot2
    val v2 = phi1y * qDot1 + phi2y * qDot2
    require(v1.isFinite() && v2.isFinite()) {
      "Reconstructed velocities must be finite"
    }
    return v1 to v2
  }

  /**
   * Closed-form modal analytical reference solution at nonnegative time [tSeconds] (`s`).
   *
   * Uses a Taylor `sin(u)/u` series for very small phase products `|ωᵢ t| < 1e-4` to preserve
   * accuracy when `ωᵢ` is tiny, and rejects non-finite phase products `ωᵢ t`.
   */
  fun analyticalStateAt(tSeconds: Double): CoupledPhaseState {
    require(tSeconds.isFinite() && tSeconds >= 0.0) {
      "tSeconds must be finite and >= 0 s, got $tSeconds"
    }
    val q01 = initialModalCoordinates.q1
    val q02 = initialModalCoordinates.q2
    val qd01 = initialModalCoordinates.qDot1
    val qd02 = initialModalCoordinates.qDot2

    val w1 = mode1.angularFrequency
    val w2 = mode2.angularFrequency
    val phase1 = w1 * tSeconds
    val phase2 = w2 * tSeconds
    require(phase1.isFinite() && phase2.isFinite()) {
      "Modal phase product omega * t must be finite (phase1=$phase1, phase2=$phase2)"
    }

    val cos1 = cos(phase1)
    val sin1 = sin(phase1)
    val tSinc1 = if (abs(phase1) < SMALL_ANGLE_THRESHOLD) {
      tSeconds * sincSeries(phase1)
    } else {
      sin1 / w1
    }
    val q1 = q01 * cos1 + qd01 * tSinc1
    val qd1 = -q01 * w1 * sin1 + qd01 * cos1

    val cos2 = cos(phase2)
    val sin2 = sin(phase2)
    val tSinc2 = if (abs(phase2) < SMALL_ANGLE_THRESHOLD) {
      tSeconds * sincSeries(phase2)
    } else {
      sin2 / w2
    }
    val q2 = q02 * cos2 + qd02 * tSinc2
    val qd2 = -q02 * w2 * sin2 + qd02 * cos2

    require(q1.isFinite() && q2.isFinite() && qd1.isFinite() && qd2.isFinite()) {
      "Analytical modal coordinates must be finite at t=$tSeconds"
    }

    val x1 = phi1x * q1 + phi2x * q2
    val x2 = phi1y * q1 + phi2y * q2
    val v1 = phi1x * qd1 + phi2x * qd2
    val v2 = phi1y * qd1 + phi2y * qd2
    require(x1.isFinite() && x2.isFinite() && v1.isFinite() && v2.isFinite()) {
      "Analytical physical state must be finite at t=$tSeconds"
    }

    return CoupledPhaseState(
      timeSeconds = tSeconds,
      displacement1 = x1,
      displacement2 = x2,
      velocity1 = v1,
      velocity2 = v2,
      modalCoordinates = ModalCoordinates(q1 = q1, q2 = q2, qDot1 = qd1, qDot2 = qd2),
    )
  }

  /** Returns an immutable telemetry snapshot of the current coupled oscillator state. */
  fun snapshot(): CoupledOscillatorSnapshot {
    val currentEnergy = energy()
    val drift = currentEnergy.totalEnergy - initialTotalEnergy
    val relDrift = if (initialTotalEnergy > 0.0) drift / initialTotalEnergy else 0.0
    return CoupledOscillatorSnapshot(
      timeSeconds = simulationTime,
      stepCount = stepCount,
      displacement1 = displacement1,
      displacement2 = displacement2,
      velocity1 = velocity1,
      velocity2 = velocity2,
      acceleration1 = acceleration1At(displacement1, displacement2),
      acceleration2 = acceleration2At(displacement1, displacement2),
      energy = currentEnergy,
      initialTotalEnergy = initialTotalEnergy,
      energyDrift = drift,
      relativeEnergyDrift = relDrift,
      modalCoordinates = projectToModal(displacement1, displacement2, velocity1, velocity2),
      mode1 = mode1,
      mode2 = mode2,
      maxAngularFrequency = maxAngularFrequency,
      lastSubsteps = lastSubsteps,
    )
  }

  /**
   * Advances both masses simultaneously by outer timestep [dt] seconds using conservative
   * Velocity Verlet integration with zero heap allocations inside the substep loop.
   *
   * Enforces `ω_max · dtSub ≤ maxPhaseStep` within [maxInternalSubsteps] (default `256`).
   * If [dt] is invalid, if the stability limit requires more than [maxInternalSubsteps], or if
   * any intermediate kinematic or energy calculation produces a non-finite value, returns `false`
   * and leaves all state completely unchanged.
   */
  fun step(dt: Double = FIXED_DT): Boolean {
    if (!dt.isFinite() || dt <= 0.0) return false
    if (!maxAngularFrequency.isFinite() || maxAngularFrequency <= 0.0) return false

    val phaseAdvance = maxAngularFrequency * dt
    if (!phaseAdvance.isFinite()) return false

    var substeps = if (phaseAdvance > maxPhaseStep) {
      val needed = ceil(phaseAdvance / maxPhaseStep)
      if (!needed.isFinite() || needed > maxInternalSubsteps.toDouble()) {
        return false
      }
      needed.toInt().coerceAtLeast(1)
    } else {
      1
    }

    // Guard against 1-ULP IEEE-754 rounding pushing ω_max * (dt / substeps) above maxPhaseStep.
    while (maxAngularFrequency * (dt / substeps) > maxPhaseStep) {
      if (substeps >= maxInternalSubsteps) return false
      substeps++
    }

    val dtSub = dt / substeps
    val halfDt = 0.5 * dtSub
    val halfDtSq = 0.5 * dtSub * dtSub

    var workX1 = displacement1
    var workX2 = displacement2
    var workV1 = velocity1
    var workV2 = velocity2

    var a1 = (-k1Eff * workX1 + kc * workX2) * invM1
    var a2 = (kc * workX1 - k2Eff * workX2) * invM2
    if (!a1.isFinite() || !a2.isFinite()) return false

    for (i in 0 until substeps) {
      val x1Next = workX1 + workV1 * dtSub + a1 * halfDtSq
      val x2Next = workX2 + workV2 * dtSub + a2 * halfDtSq
      if (!x1Next.isFinite() || !x2Next.isFinite()) return false

      val a1Next = (-k1Eff * x1Next + kc * x2Next) * invM1
      val a2Next = (kc * x1Next - k2Eff * x2Next) * invM2
      if (!a1Next.isFinite() || !a2Next.isFinite()) return false

      val v1Next = workV1 + halfDt * (a1 + a1Next)
      val v2Next = workV2 + halfDt * (a2 + a2Next)
      if (!v1Next.isFinite() || !v2Next.isFinite()) return false

      workX1 = x1Next
      workX2 = x2Next
      workV1 = v1Next
      workV2 = v2Next
      a1 = a1Next
      a2 = a2Next
    }

    // Post-condition checks on time, energy, and relative displacement before committing atomically.
    val nextTime = simulationTime + dt
    val dx = workX1 - workX2
    val ke1 = 0.5 * m1 * workV1 * workV1
    val ke2 = 0.5 * m2 * workV2 * workV2
    val ke = ke1 + ke2
    val pe1 = 0.5 * k1 * workX1 * workX1
    val pe2 = 0.5 * k2 * workX2 * workX2
    val pec = 0.5 * kc * dx * dx
    val pe = (pe1 + pe2) + pec
    val total = ke + pe
    if (!nextTime.isFinite() || !dx.isFinite() ||
      !ke1.isFinite() || !ke2.isFinite() || !ke.isFinite() ||
      !pe1.isFinite() || !pe2.isFinite() || !pec.isFinite() ||
      !pe.isFinite() || !total.isFinite()
    ) {
      return false
    }

    // Commit atomically only after every substep and post-condition passes.
    displacement1 = workX1
    displacement2 = workX2
    velocity1 = workV1
    velocity2 = workV2
    simulationTime = nextTime
    stepCount++
    lastSubsteps = substeps
    return true
  }

  private fun sincSeries(u: Double): Double {
    val u2 = u * u
    return 1.0 - u2 / 6.0 + (u2 * u2) / 120.0 - (u2 * u2 * u2) / 5040.0
  }

  companion object {
    private const val SMALL_ANGLE_THRESHOLD = 1e-4
  }
}
