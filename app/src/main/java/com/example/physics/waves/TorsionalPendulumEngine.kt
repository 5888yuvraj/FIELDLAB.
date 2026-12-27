package com.example.physics.waves

import com.example.physics.math.AnalysisResult
import com.example.physics.math.MechanicalState
import com.example.physics.math.SecondOrderSystem
import com.example.physics.math.SubstepConfig
import com.example.physics.math.SymplecticIntegrators
import com.example.physics.math.SymplecticMethod
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** Rigid-body geometry archetypes for the Torsional Pendulum presets. */
enum class TorsionalBodyShape {
  SOLID_DISK,
  THIN_RING,
  UNIFORM_ROD,
  CUSTOM_BODY,
}

/**
 * Immutable SI configuration for an ideal linear torsional pendulum:
 * a rigid body of moment of inertia [momentOfInertiaKgM2] (`I`) about the suspension axis,
 * attached to a massless linear elastic torsion wire of torsional constant
 * [torsionalConstantNmPerRad] (`κ`).
 *
 * Governing equation (linear for ALL angular displacements within the elastic limit of the wire,
 * **not** `sin(θ)` as in a gravitational pendulum):
 * `I θ'' + κ θ = 0  ⇒  α = −(κ / I) θ`
 */
data class TorsionalPendulumParameters(
  val momentOfInertiaKgM2: Double = DEFAULT_MOMENT_OF_INERTIA_KG_M2,
  val torsionalConstantNmPerRad: Double = DEFAULT_TORSIONAL_CONSTANT_NM_PER_RAD,
  val initialAngleRad: Double = DEFAULT_INITIAL_ANGLE_RAD,
  val initialAngularVelocityRadPerS: Double = 0.0,
) {
  init {
    require(momentOfInertiaKgM2.isFinite() && momentOfInertiaKgM2 > 0.0) {
      "Moment of inertia I must be finite and > 0 kg·m², got $momentOfInertiaKgM2"
    }
    require(torsionalConstantNmPerRad.isFinite() && torsionalConstantNmPerRad > 0.0) {
      "Torsional constant κ must be finite and > 0 N·m/rad, got $torsionalConstantNmPerRad"
    }
    require(initialAngleRad.isFinite()) {
      "Initial angular displacement θ₀ must be finite, got $initialAngleRad"
    }
    require(initialAngularVelocityRadPerS.isFinite()) {
      "Initial angular velocity ω₀ must be finite, got $initialAngularVelocityRadPerS"
    }
  }

  /** Natural angular frequency `ω₀ = √(κ / I)` in rad/s. */
  val naturalOmegaRadPerS: Double
    get() = sqrt(torsionalConstantNmPerRad / momentOfInertiaKgM2)

  /** Natural frequency `f₀ = ω₀ / (2π)` in hertz. */
  val frequencyHz: Double
    get() = naturalOmegaRadPerS / (2.0 * PI)

  /** Amplitude-independent period `T = 2π √(I / κ)` in seconds. */
  val periodSeconds: Double
    get() = 2.0 * PI * sqrt(momentOfInertiaKgM2 / torsionalConstantNmPerRad)

  /** Maximum angular displacement `θ_max = √(2E / κ)` from initial conditions (rad). */
  val maxAngleRad: Double
    get() = hypot(initialAngleRad, initialAngularVelocityRadPerS / naturalOmegaRadPerS)

  /** Maximum angular velocity `ω_max = √(2E / I)` from initial conditions (rad/s). */
  val maxAngularVelocityRadPerS: Double
    get() = hypot(initialAngularVelocityRadPerS, initialAngleRad * naturalOmegaRadPerS)

  companion object {
    // Default matches a solid uniform disk: m = 2.0 kg, R = 0.40 m -> I = 0.5 * m * R^2 = 0.16 kg·m².
    const val DEFAULT_MOMENT_OF_INERTIA_KG_M2: Double = 0.16
    const val DEFAULT_TORSIONAL_CONSTANT_NM_PER_RAD: Double = 0.64
    const val DEFAULT_INITIAL_ANGLE_RAD: Double = PI / 2.0 // 90° initial twist

    /** Solid uniform disk of mass [massKg] and radius [radiusM] pivoted through its center: `I = ½mR²`. */
    fun solidDiskCenterPivot(
      massKg: Double,
      radiusM: Double,
      torsionalConstantNmPerRad: Double = DEFAULT_TORSIONAL_CONSTANT_NM_PER_RAD,
      initialAngleRad: Double = DEFAULT_INITIAL_ANGLE_RAD,
      initialAngularVelocityRadPerS: Double = 0.0,
    ): TorsionalPendulumParameters {
      require(massKg.isFinite() && massKg > 0.0) { "Mass must be finite and > 0 kg, got $massKg" }
      require(radiusM.isFinite() && radiusM > 0.0) { "Radius must be finite and > 0 m, got $radiusM" }
      return TorsionalPendulumParameters(
        momentOfInertiaKgM2 = 0.5 * massKg * radiusM * radiusM,
        torsionalConstantNmPerRad = torsionalConstantNmPerRad,
        initialAngleRad = initialAngleRad,
        initialAngularVelocityRadPerS = initialAngularVelocityRadPerS,
      )
    }

    /** Thin circular ring/hoop of mass [massKg] and radius [radiusM] pivoted through its center: `I = mR²`. */
    fun thinRingCenterPivot(
      massKg: Double,
      radiusM: Double,
      torsionalConstantNmPerRad: Double = DEFAULT_TORSIONAL_CONSTANT_NM_PER_RAD,
      initialAngleRad: Double = DEFAULT_INITIAL_ANGLE_RAD,
      initialAngularVelocityRadPerS: Double = 0.0,
    ): TorsionalPendulumParameters {
      require(massKg.isFinite() && massKg > 0.0) { "Mass must be finite and > 0 kg, got $massKg" }
      require(radiusM.isFinite() && radiusM > 0.0) { "Radius must be finite and > 0 m, got $radiusM" }
      return TorsionalPendulumParameters(
        momentOfInertiaKgM2 = massKg * radiusM * radiusM,
        torsionalConstantNmPerRad = torsionalConstantNmPerRad,
        initialAngleRad = initialAngleRad,
        initialAngularVelocityRadPerS = initialAngularVelocityRadPerS,
      )
    }

    /** Uniform thin rod of mass [massKg] and length [lengthM] pivoted through its center: `I = mL²/12`. */
    fun uniformRodCenterPivot(
      massKg: Double,
      lengthM: Double,
      torsionalConstantNmPerRad: Double = DEFAULT_TORSIONAL_CONSTANT_NM_PER_RAD,
      initialAngleRad: Double = DEFAULT_INITIAL_ANGLE_RAD,
      initialAngularVelocityRadPerS: Double = 0.0,
    ): TorsionalPendulumParameters {
      require(massKg.isFinite() && massKg > 0.0) { "Mass must be finite and > 0 kg, got $massKg" }
      require(lengthM.isFinite() && lengthM > 0.0) { "Length must be finite and > 0 m, got $lengthM" }
      return TorsionalPendulumParameters(
        momentOfInertiaKgM2 = (massKg * lengthM * lengthM) / 12.0,
        torsionalConstantNmPerRad = torsionalConstantNmPerRad,
        initialAngleRad = initialAngleRad,
        initialAngularVelocityRadPerS = initialAngularVelocityRadPerS,
      )
    }
  }
}

/** Mechanical energy components (SI joules) for the ideal torsional pendulum. */
data class TorsionalPendulumEnergy(
  val rotationalKineticJ: Double,
  val torsionalPotentialJ: Double,
  val totalJ: Double,
)

/** Immutable simulation telemetry snapshot for [TorsionalPendulumEngine]. */
data class TorsionalPendulumSnapshot(
  val timeSeconds: Double,
  val angleRad: Double,
  val angularVelocityRadPerS: Double,
  val angularAccelerationRadPerS2: Double,
  val restoringTorqueNm: Double,
  val angularMomentumKgM2PerS: Double,
  val energy: TorsionalPendulumEnergy,
  val initialTotalEnergyJ: Double,
  val analyticalAngleRad: Double,
  val analyticalAngularVelocityRadPerS: Double,
  val naturalOmegaRadPerS: Double,
  val frequencyHz: Double,
  val periodSeconds: Double,
  val maxAngleRad: Double,
  val maxAngularVelocityRadPerS: Double,
) {
  /** Signed numerical energy drift `E(t) − E(0)` in joules. */
  val energyDriftJ: Double
    get() = energy.totalJ - initialTotalEnergyJ

  /** Difference `θ_numerical(t) − θ_analytical(t)` in radians. */
  val angleErrorRad: Double
    get() = angleRad - analyticalAngleRad
}

/**
 * Pure Kotlin/JVM simulation engine for an ideal linear torsional pendulum:
 *
 * `I θ'' + κ θ = 0  ⇒  α = −(κ / I) θ`
 *
 * Uses [SymplecticIntegrators.solveSubstepped] with [SymplecticMethod.VELOCITY_VERLET].
 * Completely independent of gravitational pendulum dynamics (`sin(θ)` is never used).
 */
class TorsionalPendulumEngine(
  initialParameters: TorsionalPendulumParameters = TorsionalPendulumParameters(),
) {
  var parameters: TorsionalPendulumParameters = initialParameters
    private set

  private var timeSeconds: Double = 0.0
  private var angleRad: Double = canonicalizeZero(initialParameters.initialAngleRad)
  private var angularVelocityRadPerS: Double = canonicalizeZero(initialParameters.initialAngularVelocityRadPerS)
  private var initialEnergyJ: Double = computeEnergy(initialParameters, angleRad, angularVelocityRadPerS).totalJ

  private val accelerationSystem = SecondOrderSystem { _, position, outAcceleration ->
    val kOverI = parameters.torsionalConstantNmPerRad / parameters.momentOfInertiaKgM2
    outAcceleration[0] = -kOverI * position[0]
  }

  /** Current simulation time in seconds. */
  val simulationTimeSeconds: Double
    get() = timeSeconds

  /** Current angular displacement `θ` from equilibrium in radians. */
  val currentAngleRad: Double
    get() = angleRad

  /** Current angular velocity `ω = dθ/dt` in rad/s. */
  val currentAngularVelocityRadPerS: Double
    get() = angularVelocityRadPerS

  /** Replaces [parameters] and resets the state to `t = 0`. */
  fun configure(newParameters: TorsionalPendulumParameters) {
    parameters = newParameters
    reset()
  }

  /** Resets the simulation to `t = 0` and configured initial conditions. */
  fun reset() {
    timeSeconds = 0.0
    angleRad = canonicalizeZero(parameters.initialAngleRad)
    angularVelocityRadPerS = canonicalizeZero(parameters.initialAngularVelocityRadPerS)
    initialEnergyJ = computeEnergy(parameters, angleRad, angularVelocityRadPerS).totalJ
  }

  /**
   * Advances the torsional oscillator by [dtSeconds] using substepped Velocity Verlet.
   *
   * Returns `false` without mutating state if [dtSeconds] is non-finite, `<= 0`, or if the
   * symplectic solver fails or produces non-finite state/observables.
   */
  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val nextTime = timeSeconds + dtSeconds
    if (!nextTime.isFinite() || nextTime <= timeSeconds) return false

    val initialState = MechanicalState(
      t = timeSeconds,
      position = doubleArrayOf(angleRad),
      velocity = doubleArrayOf(angularVelocityRadPerS),
    )
    val config = SubstepConfig(
      outerStepCount = 1,
      maxAdvancePerSubstep = MAX_PHASE_ADVANCE_PER_SUBSTEP,
      maxSubstepsPerStep = MAX_SUBSTEPS_PER_STEP,
      recordTrajectory = false,
    )

    val result = SymplecticIntegrators.solveSubstepped(
      system = accelerationSystem,
      initialState = initialState,
      tEnd = nextTime,
      angularFrequency = parameters.naturalOmegaRadPerS,
      method = SymplecticMethod.VELOCITY_VERLET,
      config = config,
    )

    return when (result) {
      is AnalysisResult.Ok -> {
        val nextAngle = result.value.finalState.positionAt(0)
        val nextOmega = result.value.finalState.velocityAt(0)
        val nextEnergy = computeEnergy(parameters, nextAngle, nextOmega).totalJ
        val nextTorque = computeRestoringTorqueNm(parameters, nextAngle)
        val nextAlpha = nextTorque / parameters.momentOfInertiaKgM2
        val nextMomentum = parameters.momentOfInertiaKgM2 * nextOmega
        if (!nextAngle.isFinite() || !nextOmega.isFinite() || !nextEnergy.isFinite() ||
          !nextTorque.isFinite() || !nextAlpha.isFinite() || !nextMomentum.isFinite()
        ) {
          false
        } else {
          timeSeconds = result.value.finalState.t
          angleRad = canonicalizeZero(nextAngle)
          angularVelocityRadPerS = canonicalizeZero(nextOmega)
          true
        }
      }
      is AnalysisResult.Err -> false
    }
  }

  /** Returns an immutable snapshot of current numerical and analytical torsional states. */
  fun snapshot(): TorsionalPendulumSnapshot {
    val p = parameters
    val omegaN = p.naturalOmegaRadPerS
    val torque = computeRestoringTorqueNm(p, angleRad)
    val alpha = torque / p.momentOfInertiaKgM2
    val angularMomentum = p.momentOfInertiaKgM2 * angularVelocityRadPerS
    val energy = computeEnergy(p, angleRad, angularVelocityRadPerS)

    val phase = omegaN * timeSeconds
    val c = cos(phase)
    val s = sin(phase)
    val exactTheta = p.initialAngleRad * c + (p.initialAngularVelocityRadPerS / omegaN) * s
    val exactOmega = -p.initialAngleRad * omegaN * s + p.initialAngularVelocityRadPerS * c

    return TorsionalPendulumSnapshot(
      timeSeconds = timeSeconds,
      angleRad = angleRad,
      angularVelocityRadPerS = angularVelocityRadPerS,
      angularAccelerationRadPerS2 = canonicalizeZero(alpha),
      restoringTorqueNm = canonicalizeZero(torque),
      angularMomentumKgM2PerS = canonicalizeZero(angularMomentum),
      energy = energy,
      initialTotalEnergyJ = initialEnergyJ,
      analyticalAngleRad = canonicalizeZero(exactTheta),
      analyticalAngularVelocityRadPerS = canonicalizeZero(exactOmega),
      naturalOmegaRadPerS = omegaN,
      frequencyHz = p.frequencyHz,
      periodSeconds = p.periodSeconds,
      maxAngleRad = p.maxAngleRad,
      maxAngularVelocityRadPerS = p.maxAngularVelocityRadPerS,
    )
  }

  companion object {
    /** Maximum dimensionless phase advance `ω₀ · Δt_sub` per Velocity Verlet substep. */
    const val MAX_PHASE_ADVANCE_PER_SUBSTEP: Double = 0.01

    /** Safety cap on substeps per outer `step(dt)` call. */
    const val MAX_SUBSTEPS_PER_STEP: Int = 100_000

    /** Computes torsional mechanical energy `(K = ½Iω², U = ½κθ², E = K + U)`. */
    fun computeEnergy(
      parameters: TorsionalPendulumParameters,
      angleRad: Double,
      angularVelocityRadPerS: Double,
    ): TorsionalPendulumEnergy {
      val kinetic = 0.5 * parameters.momentOfInertiaKgM2 * angularVelocityRadPerS * angularVelocityRadPerS
      val potential = 0.5 * parameters.torsionalConstantNmPerRad * angleRad * angleRad
      val total = kinetic + potential
      return TorsionalPendulumEnergy(
        rotationalKineticJ = canonicalizeZero(kinetic),
        torsionalPotentialJ = canonicalizeZero(potential),
        totalJ = canonicalizeZero(total),
      )
    }

    /** Computes the linear elastic restoring torque `τ = −κ θ` in N·m. */
    fun computeRestoringTorqueNm(
      parameters: TorsionalPendulumParameters,
      angleRad: Double,
    ): Double = -parameters.torsionalConstantNmPerRad * angleRad

    private fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value
  }
}
