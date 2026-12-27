package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Representative rigid-body mass distribution archetypes used for educational presets and
 * visualization geometry in the Physical Pendulum experiment.
 */
enum class PhysicalPendulumBodyShape {
  UNIFORM_ROD,
  SOLID_DISK,
  THIN_RING,
  POINT_MASS,
}

/**
 * Immutable SI configuration for an ideal physical pendulum:
 * a rigid body of total mass [massKg], center-of-mass distance [comDistanceM] from the pivot,
 * and moment of inertia [momentOfInertiaKgM2] about the pivot, swinging in uniform gravity
 * [gravityMPerS2] with a frictionless pivot and zero air resistance.
 *
 * By the parallel-axis theorem (`I = I_cm + m d²`), physically realizable rigid bodies require
 * `I ≥ m d²`. Equality (`I = m d²`) recovers the ideal point-mass simple pendulum limit.
 */
data class PhysicalPendulumParameters(
  val massKg: Double = DEFAULT_MASS_KG,
  val comDistanceM: Double = DEFAULT_COM_DISTANCE_M,
  val momentOfInertiaKgM2: Double = DEFAULT_MOMENT_OF_INERTIA_KG_M2,
  val gravityMPerS2: Double = DEFAULT_GRAVITY_M_PER_S2,
  val initialAngleRad: Double = DEFAULT_INITIAL_ANGLE_RAD,
  val initialAngularVelocityRadPerS: Double = 0.0,
) {
  init {
    require(massKg.isFinite() && massKg > 0.0) {
      "Rigid-body mass must be finite and > 0 kg, got $massKg"
    }
    require(comDistanceM.isFinite() && comDistanceM > 0.0) {
      "Center-of-mass distance d must be finite and > 0 m, got $comDistanceM"
    }
    require(momentOfInertiaKgM2.isFinite() && momentOfInertiaKgM2 > 0.0) {
      "Moment of inertia I must be finite and > 0 kg·m², got $momentOfInertiaKgM2"
    }
    val minPhysicalInertia = massKg * comDistanceM * comDistanceM
    require(minPhysicalInertia.isFinite() && momentOfInertiaKgM2 >= minPhysicalInertia * (1.0 - PARALLEL_AXIS_REL_TOL)) {
      "Moment of inertia I ($momentOfInertiaKgM2) must satisfy I ≥ m·d² ($minPhysicalInertia) by the parallel-axis theorem"
    }
    require(gravityMPerS2.isFinite() && gravityMPerS2 > 0.0) {
      "Gravity must be finite and > 0 m/s², got $gravityMPerS2"
    }
    require(initialAngleRad.isFinite() && abs(initialAngleRad) < PI) {
      "Initial angle must be finite and strictly inside (-π, π) rad, got $initialAngleRad"
    }
    require(initialAngularVelocityRadPerS.isFinite()) {
      "Initial angular velocity must be finite, got $initialAngularVelocityRadPerS"
    }
  }

  /** Minimum physically admissible moment of inertia about the pivot: `I_min = m d²`. */
  val minimumInertiaKgM2: Double
    get() = massKg * comDistanceM * comDistanceM

  /** Centroidal moment of inertia `I_cm = max(0, I − m d²)` from the parallel-axis theorem. */
  val centroidalInertiaKgM2: Double
    get() = max(0.0, momentOfInertiaKgM2 - minimumInertiaKgM2)

  /** Equivalent simple-pendulum length `L_eq = I / (m d)` in meters. */
  val equivalentLengthM: Double
    get() = momentOfInertiaKgM2 / (massKg * comDistanceM)

  /** Small-angle natural angular frequency `ω₀ = √(m g d / I)` in rad/s. */
  val smallAngleOmegaRadPerS: Double
    get() = sqrt((massKg * gravityMPerS2 * comDistanceM) / momentOfInertiaKgM2)

  /** Small-angle natural period `T₀ = 2π √(I / (m g d))` in seconds. */
  val smallAnglePeriodSeconds: Double
    get() = 2.0 * PI * sqrt(momentOfInertiaKgM2 / (massKg * gravityMPerS2 * comDistanceM))

  /** Converts kinematics to the dynamically equivalent [PendulumParameters] (`L = L_eq`). */
  internal fun toEquivalentSimplePendulum(): PendulumParameters {
    val lEq = equivalentLengthM
    require(lEq.isFinite() && lEq > 0.0) {
      "Equivalent simple-pendulum length must be finite and > 0 m, got $lEq"
    }
    return PendulumParameters(
      lengthM = lEq,
      gravityMPerS2 = gravityMPerS2,
      massKg = massKg,
      initialAngleRad = initialAngleRad,
      initialAngularVelocityRadPerS = initialAngularVelocityRadPerS,
    )
  }

  companion object {
    // Default matches a uniform rod of length L = 1.20 m pivoted at one end.
    const val DEFAULT_MASS_KG: Double = 1.50
    const val DEFAULT_COM_DISTANCE_M: Double = 0.60
    const val DEFAULT_MOMENT_OF_INERTIA_KG_M2: Double = 0.72 // (1/3) * 1.50 * 1.20^2
    const val DEFAULT_GRAVITY_M_PER_S2: Double = 9.81
    const val DEFAULT_INITIAL_ANGLE_RAD: Double = PI / 3.0
    private const val PARALLEL_AXIS_REL_TOL: Double = 1e-12

    /** Physically consistent uniform rod of mass [massKg] and length [lengthM] pivoted at one end. */
    fun uniformRodEndPivot(
      massKg: Double,
      lengthM: Double,
      gravityMPerS2: Double = DEFAULT_GRAVITY_M_PER_S2,
      initialAngleRad: Double = DEFAULT_INITIAL_ANGLE_RAD,
      initialAngularVelocityRadPerS: Double = 0.0,
    ): PhysicalPendulumParameters {
      require(lengthM.isFinite() && lengthM > 0.0) {
        "Rod length must be finite and > 0 m, got $lengthM"
      }
      val d = 0.5 * lengthM
      val inertia = (1.0 / 3.0) * massKg * lengthM * lengthM
      return PhysicalPendulumParameters(
        massKg = massKg,
        comDistanceM = d,
        momentOfInertiaKgM2 = inertia,
        gravityMPerS2 = gravityMPerS2,
        initialAngleRad = initialAngleRad,
        initialAngularVelocityRadPerS = initialAngularVelocityRadPerS,
      )
    }

    /** Physically consistent uniform solid disk of mass [massKg] and radius [radiusM] pivoted on its rim. */
    fun solidDiskRimPivot(
      massKg: Double,
      radiusM: Double,
      gravityMPerS2: Double = DEFAULT_GRAVITY_M_PER_S2,
      initialAngleRad: Double = DEFAULT_INITIAL_ANGLE_RAD,
      initialAngularVelocityRadPerS: Double = 0.0,
    ): PhysicalPendulumParameters {
      require(radiusM.isFinite() && radiusM > 0.0) {
        "Disk radius must be finite and > 0 m, got $radiusM"
      }
      val inertia = 1.5 * massKg * radiusM * radiusM
      return PhysicalPendulumParameters(
        massKg = massKg,
        comDistanceM = radiusM,
        momentOfInertiaKgM2 = inertia,
        gravityMPerS2 = gravityMPerS2,
        initialAngleRad = initialAngleRad,
        initialAngularVelocityRadPerS = initialAngularVelocityRadPerS,
      )
    }

    /** Physically consistent thin ring/hoop of mass [massKg] and radius [radiusM] pivoted on its rim. */
    fun thinRingRimPivot(
      massKg: Double,
      radiusM: Double,
      gravityMPerS2: Double = DEFAULT_GRAVITY_M_PER_S2,
      initialAngleRad: Double = DEFAULT_INITIAL_ANGLE_RAD,
      initialAngularVelocityRadPerS: Double = 0.0,
    ): PhysicalPendulumParameters {
      require(radiusM.isFinite() && radiusM > 0.0) {
        "Ring radius must be finite and > 0 m, got $radiusM"
      }
      val inertia = 2.0 * massKg * radiusM * radiusM
      return PhysicalPendulumParameters(
        massKg = massKg,
        comDistanceM = radiusM,
        momentOfInertiaKgM2 = inertia,
        gravityMPerS2 = gravityMPerS2,
        initialAngleRad = initialAngleRad,
        initialAngularVelocityRadPerS = initialAngularVelocityRadPerS,
      )
    }

    /** Ideal point-mass limit (`I_cm = 0`, `I = m d²`, `L_eq = d`). */
    fun pointMassLimit(
      massKg: Double,
      distanceM: Double,
      gravityMPerS2: Double = DEFAULT_GRAVITY_M_PER_S2,
      initialAngleRad: Double = DEFAULT_INITIAL_ANGLE_RAD,
      initialAngularVelocityRadPerS: Double = 0.0,
    ): PhysicalPendulumParameters = PhysicalPendulumParameters(
      massKg = massKg,
      comDistanceM = distanceM,
      momentOfInertiaKgM2 = massKg * distanceM * distanceM,
      gravityMPerS2 = gravityMPerS2,
      initialAngleRad = initialAngleRad,
      initialAngularVelocityRadPerS = initialAngularVelocityRadPerS,
    )
  }
}

/** Mechanical energy components (SI joules) with zero potential energy at `θ = 0`. */
data class PhysicalPendulumEnergy(
  val kineticJ: Double,
  val potentialJ: Double,
  val totalJ: Double,
)

/** Immutable simulation telemetry snapshot for [PhysicalPendulumEngine]. */
data class PhysicalPendulumSnapshot(
  val timeSeconds: Double,
  val angleRad: Double,
  val angularVelocityRadPerS: Double,
  val angularAccelerationRadPerS2: Double,
  val gravitationalTorqueNm: Double,
  val angularMomentumKgM2PerS: Double,
  val energy: PhysicalPendulumEnergy,
  val initialTotalEnergyJ: Double,
  val shmAngleRad: Double,
  val shmAngularVelocityRadPerS: Double,
  val equivalentLengthM: Double,
  val centroidalInertiaKgM2: Double,
  val smallAngleOmegaRadPerS: Double,
  val periodEstimate: PendulumPeriodEstimate,
) {
  /** Instantaneous signed energy drift `E(t) − E(0)` in joules. */
  val energyDriftJ: Double
    get() = energy.totalJ - initialTotalEnergyJ

  /** Instantaneous angular difference `θ_nonlinear(t) − θ_SHM(t)` in radians. */
  val angleDifferenceFromShmRad: Double
    get() = angleRad - shmAngleRad
}

/**
 * Pure Kotlin/JVM simulation engine for the ideal physical pendulum:
 *
 * `d²θ/dt² = −(m g d / I) sin(θ) = −(g / L_eq) sin(θ)`
 *
 * Reuses [SimplePendulumEngine] (substepped Velocity Verlet and adaptive Simpson elliptic-integral
 * quadrature) via the exact dynamical equivalence `L_eq = I / (m d)`, while computing rigid-body
 * rotational energy, gravitational torque, angular momentum, and centroidal inertia directly from
 * `(m, d, I, g)`.
 */
class PhysicalPendulumEngine(
  initialParameters: PhysicalPendulumParameters = PhysicalPendulumParameters(),
) {
  var parameters: PhysicalPendulumParameters = initialParameters
    private set

  private val equivalentEngine: SimplePendulumEngine =
    SimplePendulumEngine(initialParameters.toEquivalentSimplePendulum())

  private var initialEnergyJ: Double = computeEnergy(
    initialParameters,
    initialParameters.initialAngleRad,
    initialParameters.initialAngularVelocityRadPerS,
  ).totalJ

  /** Current simulation time in seconds. */
  val simulationTimeSeconds: Double
    get() = equivalentEngine.simulationTimeSeconds

  /** Current angular displacement `θ` from the downward vertical in radians. */
  val currentAngleRad: Double
    get() = equivalentEngine.currentAngleRad

  /** Current angular velocity `ω = dθ/dt` in rad/s. */
  val currentAngularVelocityRadPerS: Double
    get() = equivalentEngine.currentAngularVelocityRadPerS

  /** Replaces [parameters] and resets the state to `t = 0`. */
  fun configure(newParameters: PhysicalPendulumParameters) {
    val equivalent = newParameters.toEquivalentSimplePendulum()
    parameters = newParameters
    equivalentEngine.configure(equivalent)
    initialEnergyJ = computeEnergy(
      newParameters,
      newParameters.initialAngleRad,
      newParameters.initialAngularVelocityRadPerS,
    ).totalJ
  }

  /** Resets the simulation to `t = 0` and the configured initial conditions. */
  fun reset() {
    equivalentEngine.reset()
    initialEnergyJ = computeEnergy(
      parameters,
      parameters.initialAngleRad,
      parameters.initialAngularVelocityRadPerS,
    ).totalJ
  }

  /**
   * Advances the physical pendulum by [dtSeconds] via the equivalent [SimplePendulumEngine].
   *
   * Returns `false` without mutating state if [dtSeconds] is non-finite, `<= 0`, or if the
   * underlying symplectic solver fails or produces non-finite rigid-body observables.
   */
  fun step(dtSeconds: Double): Boolean {
    if (!equivalentEngine.step(dtSeconds)) return false
    val snap = snapshot()
    return snap.angleRad.isFinite() &&
      snap.angularVelocityRadPerS.isFinite() &&
      snap.angularAccelerationRadPerS2.isFinite() &&
      snap.gravitationalTorqueNm.isFinite() &&
      snap.angularMomentumKgM2PerS.isFinite() &&
      snap.energy.totalJ.isFinite()
  }

  /** Returns an immutable rigid-body and SHM comparison telemetry snapshot. */
  fun snapshot(): PhysicalPendulumSnapshot {
    val p = parameters
    val base = equivalentEngine.snapshot()
    val theta = base.angleRad
    val omega = base.angularVelocityRadPerS
    val torque = computeGravitationalTorqueNm(p, theta)
    val alpha = torque / p.momentOfInertiaKgM2
    val angularMomentum = p.momentOfInertiaKgM2 * omega
    val energy = computeEnergy(p, theta, omega)

    return PhysicalPendulumSnapshot(
      timeSeconds = base.timeSeconds,
      angleRad = theta,
      angularVelocityRadPerS = omega,
      angularAccelerationRadPerS2 = canonicalizeZero(alpha),
      gravitationalTorqueNm = canonicalizeZero(torque),
      angularMomentumKgM2PerS = canonicalizeZero(angularMomentum),
      energy = energy,
      initialTotalEnergyJ = initialEnergyJ,
      shmAngleRad = base.shmAngleRad,
      shmAngularVelocityRadPerS = base.shmAngularVelocityRadPerS,
      equivalentLengthM = p.equivalentLengthM,
      centroidalInertiaKgM2 = p.centroidalInertiaKgM2,
      smallAngleOmegaRadPerS = p.smallAngleOmegaRadPerS,
      periodEstimate = base.periodEstimate,
    )
  }

  companion object {
    /** Computes rigid-body mechanical energy `(K = ½Iω², U = mgd(1 − cos θ), E = K + U)`. */
    fun computeEnergy(
      parameters: PhysicalPendulumParameters,
      angleRad: Double,
      angularVelocityRadPerS: Double,
    ): PhysicalPendulumEnergy {
      val kinetic = 0.5 * parameters.momentOfInertiaKgM2 * angularVelocityRadPerS * angularVelocityRadPerS
      val halfSin = sin(0.5 * angleRad)
      val potential = parameters.massKg * parameters.gravityMPerS2 * parameters.comDistanceM *
        (2.0 * halfSin * halfSin)
      val total = kinetic + potential
      return PhysicalPendulumEnergy(
        kineticJ = canonicalizeZero(kinetic),
        potentialJ = canonicalizeZero(potential),
        totalJ = canonicalizeZero(total),
      )
    }

    /** Computes gravitational torque about the pivot: `τ = −m g d sin(θ)` in N·m. */
    fun computeGravitationalTorqueNm(
      parameters: PhysicalPendulumParameters,
      angleRad: Double,
    ): Double = -parameters.massKg * parameters.gravityMPerS2 * parameters.comDistanceM * sin(angleRad)

    /** Reuses W13's adaptive Simpson elliptic-integral period estimator via `L_eq = I / (m d)`. */
    fun computePeriodEstimate(parameters: PhysicalPendulumParameters): PendulumPeriodEstimate =
      SimplePendulumEngine.computePeriodEstimate(parameters.toEquivalentSimplePendulum())

    private fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value
  }
}
