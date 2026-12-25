package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.sqrt

/** Maximum allowed SHM phase advance per internal substep (radians): ω₀ · dtSub ≤ 0.1. */
const val MAX_OSCILLATION_PHASE_STEP = 0.1

/**
 * Integrators supported by [OscillationEngine] for one-dimensional undamped SHM.
 *
 * - [VELOCITY_VERLET]: Second-order symplectic integrator with bounded long-term energy oscillation.
 * - [RK4]: Classical four-stage fourth-order Runge-Kutta integrator.
 */
enum class OscillatorIntegratorType(val label: String, val shortLabel: String) {
  VELOCITY_VERLET("Velocity Verlet", "VERLET"),
  RK4("Runge-Kutta 4", "RK4"),
}

/**
 * Validated physical parameters and initial conditions for a 1D mass-spring harmonic oscillator.
 *
 * Governing equation: `m · d²x/dt² = -k · x`
 *
 * All quantities use SI units:
 * - [mass]: mass in kilograms (`kg`), must be finite and strictly positive (`> 0`).
 * - [springConstant]: linear spring stiffness in newtons per meter (`N/m`), must be finite and non-negative (`>= 0`).
 * - [initialDisplacement]: initial position relative to equilibrium in meters (`m`), must be finite.
 * - [initialVelocity]: initial velocity in meters per second (`m/s`), must be finite.
 */
data class ShmParameters(
  val mass: Double,
  val springConstant: Double,
  val initialDisplacement: Double,
  val initialVelocity: Double,
) {
  init {
    require(mass.isFinite() && mass > 0.0) {
      "mass must be finite and > 0 kg, got $mass"
    }
    require(springConstant.isFinite() && springConstant >= 0.0) {
      "springConstant must be finite and >= 0 N/m, got $springConstant"
    }
    require(initialDisplacement.isFinite()) {
      "initialDisplacement must be finite (m), got $initialDisplacement"
    }
    require(initialVelocity.isFinite()) {
      "initialVelocity must be finite (m/s), got $initialVelocity"
    }
    val ratio = springConstant / mass
    require(ratio.isFinite()) {
      "springConstant / mass must be finite, got $ratio"
    }
    val omega = sqrt(ratio)
    require(omega.isFinite()) {
      "angular frequency omega0 must be finite, got $omega"
    }
    val initialKe = 0.5 * mass * initialVelocity * initialVelocity
    val initialPe = 0.5 * springConstant * initialDisplacement * initialDisplacement
    require(initialKe.isFinite() && initialPe.isFinite() && (initialKe + initialPe).isFinite()) {
      "initial mechanical energy must be finite"
    }
  }

  /** Squared natural angular frequency `ω₀² = k / m` in `(rad/s)²`. */
  val omega0Squared: Double get() = springConstant / mass

  /** Natural angular frequency `ω₀ = sqrt(k / m)` in `rad/s`. */
  val omega0: Double get() = sqrt(omega0Squared)

  /** Natural frequency `f₀ = ω₀ / (2π)` in hertz (`Hz`). */
  val frequencyHz: Double get() = omega0 / (2.0 * PI)

  /**
   * Oscillation period `T = 2π / ω₀` in seconds (`s`).
   * Returns [Double.POSITIVE_INFINITY] when [springConstant] is `0.0`.
   */
  val periodSeconds: Double
    get() = if (omega0 > 0.0) (2.0 * PI) / omega0 else Double.POSITIVE_INFINITY

  /** Initial kinetic energy `½ m v₀²` in joules (`J`). */
  val initialKineticEnergy: Double get() = 0.5 * mass * initialVelocity * initialVelocity

  /** Initial elastic potential energy `½ k x₀²` in joules (`J`). */
  val initialPotentialEnergy: Double get() = 0.5 * springConstant * initialDisplacement * initialDisplacement

  /** Initial total mechanical energy `E₀ = ½ m v₀² + ½ k x₀²` in joules (`J`). */
  val initialTotalEnergy: Double get() = initialKineticEnergy + initialPotentialEnergy
}

/** Instantaneous kinematic phase state `(t, x, v)` in SI units (`s`, `m`, `m/s`). */
data class ShmPhaseState(
  val timeSeconds: Double,
  val displacement: Double,
  val velocity: Double,
)

/** Instantaneous mechanical energy breakdown in joules (`J`). */
data class ShmEnergy(
  val kineticEnergy: Double,
  val potentialEnergy: Double,
  val totalEnergy: Double,
) {
  fun isFinite(): Boolean =
    kineticEnergy.isFinite() && potentialEnergy.isFinite() && totalEnergy.isFinite()
}

/**
 * Immutable telemetry snapshot of [OscillationEngine] state in SI units.
 *
 * Units: [timeSeconds] (`s`), [displacement] (`m`), [velocity] (`m/s`),
 * [acceleration] (`m/s²`), [energy] / [initialTotalEnergy] / [energyDrift] (`J`),
 * [omega0] (`rad/s`), [frequencyHz] (`Hz`), [periodSeconds] (`s`).
 */
data class ShmSnapshot(
  val timeSeconds: Double,
  val stepCount: Long,
  val displacement: Double,
  val velocity: Double,
  val acceleration: Double,
  val energy: ShmEnergy,
  val initialTotalEnergy: Double,
  val energyDrift: Double,
  val relativeEnergyDrift: Double,
  val omega0: Double,
  val frequencyHz: Double,
  val periodSeconds: Double,
  val integrator: OscillatorIntegratorType,
  val lastSubsteps: Int,
  val derivativeEvaluationCount: Long,
)
