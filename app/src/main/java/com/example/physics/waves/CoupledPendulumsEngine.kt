package com.example.physics.waves

import com.example.physics.math.AnalysisResult
import com.example.physics.math.DenseMatrix
import com.example.physics.math.EigenResult
import com.example.physics.math.GeneralizedNormalization
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.MechanicalState
import com.example.physics.math.SecondOrderSystem
import com.example.physics.math.SubstepConfig
import com.example.physics.math.SymmetricEigenSolver
import com.example.physics.math.SymplecticIntegrators
import com.example.physics.math.SymplecticMethod
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Validated SI parameters for two simple pendulums coupled by a horizontal linear spring
 * connecting their bobs under the small-angle approximation (`xᵢ ≈ Lᵢ θᵢ`).
 *
 * Sign convention:
 * - Angular coordinates `θ₁, θ₂` (rad) are measured from the downward vertical; positive is
 *   counterclockwise (rightward bob deflection `xᵢ ≈ Lᵢ θᵢ`).
 * - Spring extension is `Δx = x₂ − x₁ = L₂ θ₂ − L₁ θ₁`.
 *
 * Linearized small-angle equations of motion:
 * - `m₁ L₁² θ₁'' + m₁ g L₁ θ₁ + k L₁ (L₁ θ₁ − L₂ θ₂) = 0`
 * - `m₂ L₂² θ₂'' + m₂ g L₂ θ₂ + k L₂ (L₂ θ₂ − L₁ θ₁) = 0`
 */
data class CoupledPendulumsParameters(
  val mass1Kg: Double = DEFAULT_MASS_1_KG,
  val mass2Kg: Double = DEFAULT_MASS_2_KG,
  val length1M: Double = DEFAULT_LENGTH_1_M,
  val length2M: Double = DEFAULT_LENGTH_2_M,
  val gravityMPerS2: Double = DEFAULT_GRAVITY_M_PER_S2,
  val couplingSpringNPerM: Double = DEFAULT_COUPLING_N_PER_M,
  val initialTheta1Rad: Double = DEFAULT_THETA_1_RAD,
  val initialTheta2Rad: Double = DEFAULT_THETA_2_RAD,
  val initialOmega1RadPerS: Double = 0.0,
  val initialOmega2RadPerS: Double = 0.0,
) {
  init {
    require(mass1Kg.isFinite() && mass1Kg > 0.0) { "m₁ must be finite and > 0 kg, got $mass1Kg" }
    require(mass2Kg.isFinite() && mass2Kg > 0.0) { "m₂ must be finite and > 0 kg, got $mass2Kg" }
    require(length1M.isFinite() && length1M > 0.0) { "L₁ must be finite and > 0 m, got $length1M" }
    require(length2M.isFinite() && length2M > 0.0) { "L₂ must be finite and > 0 m, got $length2M" }
    require(gravityMPerS2.isFinite() && gravityMPerS2 > 0.0) {
      "g must be finite and > 0 m/s², got $gravityMPerS2"
    }
    require(couplingSpringNPerM.isFinite() && couplingSpringNPerM >= 0.0) {
      "k (coupling spring) must be finite and >= 0 N/m, got $couplingSpringNPerM"
    }
    require(initialTheta1Rad.isFinite() && initialTheta2Rad.isFinite()) {
      "Initial angles must be finite"
    }
    require(initialOmega1RadPerS.isFinite() && initialOmega2RadPerS.isFinite()) {
      "Initial angular velocities must be finite"
    }
    val initEnergy = CoupledPendulumsEngine.computeEnergy(
      parameters = this,
      theta1Rad = initialTheta1Rad,
      theta2Rad = initialTheta2Rad,
      omega1RadPerS = initialOmega1RadPerS,
      omega2RadPerS = initialOmega2RadPerS,
    )
    require(initEnergy.totalEnergyJ.isFinite()) { "Initial total mechanical energy must be finite" }
    val i1 = mass1Kg * length1M * length1M
    val i2 = mass2Kg * length2M * length2M
    require(i1.isFinite() && i1 > 0.0 && i2.isFinite() && i2 > 0.0) {
      "Rotational inertias mᵢ Lᵢ² must be finite and > 0"
    }
    val k11 = mass1Kg * gravityMPerS2 * length1M + couplingSpringNPerM * length1M * length1M
    val k22 = mass2Kg * gravityMPerS2 * length2M + couplingSpringNPerM * length2M * length2M
    val k12 = -couplingSpringNPerM * length1M * length2M
    require(k11.isFinite() && k22.isFinite() && k12.isFinite()) {
      "Stiffness matrix entries must be finite"
    }
  }

  /** Moment of inertia `I₁ = m₁ L₁²` (kg·m²). */
  val inertia1KgM2: Double get() = mass1Kg * length1M * length1M

  /** Moment of inertia `I₂ = m₂ L₂²` (kg·m²). */
  val inertia2KgM2: Double get() = mass2Kg * length2M * length2M

  /** Whether both pendulums share equal mass and equal length. */
  val isSymmetricSystem: Boolean
    get() = abs(mass1Kg - mass2Kg) <= 1e-12 * maxOf(mass1Kg, mass2Kg) &&
      abs(length1M - length2M) <= 1e-12 * maxOf(length1M, length2M)

  /** True when the coupling spring is absent (`k = 0`). */
  val isUncoupled: Boolean
    get() = couplingSpringNPerM <= 0.0

  companion object {
    const val DEFAULT_MASS_1_KG: Double = 1.0
    const val DEFAULT_MASS_2_KG: Double = 1.0
    const val DEFAULT_LENGTH_1_M: Double = 1.0
    const val DEFAULT_LENGTH_2_M: Double = 1.0
    const val DEFAULT_GRAVITY_M_PER_S2: Double = PendulumParameters.DEFAULT_GRAVITY_M_PER_S2
    const val DEFAULT_COUPLING_N_PER_M: Double = 2.0
    const val DEFAULT_THETA_1_RAD: Double = 10.0 * PI / 180.0
    const val DEFAULT_THETA_2_RAD: Double = 0.0

    /** Recommended upper bound for the linearized small-angle approximation (~15°). */
    const val SMALL_ANGLE_ADVISORY_RAD: Double = 15.0 * PI / 180.0

    /** Symmetric identical pendulums showing clear periodic beat energy exchange. */
    fun symmetric(
      massKg: Double = DEFAULT_MASS_1_KG,
      lengthM: Double = DEFAULT_LENGTH_1_M,
      gravityMPerS2: Double = DEFAULT_GRAVITY_M_PER_S2,
      couplingSpringNPerM: Double = DEFAULT_COUPLING_N_PER_M,
      initialTheta1Rad: Double = DEFAULT_THETA_1_RAD,
      initialTheta2Rad: Double = DEFAULT_THETA_2_RAD,
    ): CoupledPendulumsParameters = CoupledPendulumsParameters(
      mass1Kg = massKg,
      mass2Kg = massKg,
      length1M = lengthM,
      length2M = lengthM,
      gravityMPerS2 = gravityMPerS2,
      couplingSpringNPerM = couplingSpringNPerM,
      initialTheta1Rad = initialTheta1Rad,
      initialTheta2Rad = initialTheta2Rad,
    )

    /** Asymmetric two-pendulum pair with unequal masses and lengths. */
    fun asymmetric(): CoupledPendulumsParameters = CoupledPendulumsParameters(
      mass1Kg = 1.0,
      mass2Kg = 1.8,
      length1M = 0.85,
      length2M = 1.35,
      gravityMPerS2 = DEFAULT_GRAVITY_M_PER_S2,
      couplingSpringNPerM = 3.5,
      initialTheta1Rad = 12.0 * PI / 180.0,
      initialTheta2Rad = -4.0 * PI / 180.0,
    )

    /** Prepares pure excitation of normal mode [modeIndex] (`1` or `2`) from the eigensolver. */
    fun pureMode(
      base: CoupledPendulumsParameters,
      modeIndex: Int,
      peakAngleRad: Double = 10.0 * PI / 180.0,
    ): CoupledPendulumsParameters {
      require(modeIndex == 1 || modeIndex == 2) { "modeIndex must be 1 or 2, got $modeIndex" }
      require(peakAngleRad.isFinite() && peakAngleRad >= 0.0) {
        "peakAngleRad must be finite and >= 0, got $peakAngleRad"
      }
      val eigen = CoupledPendulumsEngine.solveEigenmodes(base)
      val mode = if (modeIndex == 1) eigen.mode1 else eigen.mode2
      val maxComp = maxOf(abs(mode.phi1), abs(mode.phi2)).coerceAtLeast(1e-15)
      val scale = peakAngleRad / maxComp
      return base.copy(
        initialTheta1Rad = mode.phi1 * scale,
        initialTheta2Rad = mode.phi2 * scale,
        initialOmega1RadPerS = 0.0,
        initialOmega2RadPerS = 0.0,
      )
    }
  }
}

/** Classification of the active modal excitation for coupled pendulums. */
enum class CoupledPendulumExcitation {
  STATIC_EQUILIBRIUM,
  PURE_MODE_1,
  PURE_MODE_2,
  SUPERPOSITION,
}

/** Small-angle energy breakdown consistent with the linearized coupled-pendulum Hamiltonian. */
data class CoupledPendulumEnergy(
  val kinetic1J: Double,
  val kinetic2J: Double,
  val gravityPotential1J: Double,
  val gravityPotential2J: Double,
  val springPotentialJ: Double,
) {
  val totalKineticJ: Double get() = kinetic1J + kinetic2J
  val totalGravityPotentialJ: Double get() = gravityPotential1J + gravityPotential2J
  val totalPotentialJ: Double get() = gravityPotential1J + gravityPotential2J + springPotentialJ
  val totalEnergyJ: Double get() = totalKineticJ + totalPotentialJ
  val pendulum1LocalEnergyJ: Double get() = kinetic1J + gravityPotential1J
  val pendulum2LocalEnergyJ: Double get() = kinetic2J + gravityPotential2J
}

/**
 * Single normal mode of the linearized coupled-pendulum system solved from `K φ = ω² M φ`
 * with mass-matrix (`M = diag(m₁L₁², m₂L₂²)`) orthonormal eigenvectors (`φᵀ M φ = 1`).
 */
data class CoupledPendulumMode(
  val index: Int,
  val eigenvalue: Double,
  val angularFrequencyRadPerS: Double,
  val frequencyHz: Double,
  val periodSeconds: Double,
  val phi1: Double,
  val phi2: Double,
  val modalAmplitude: Double,
  val modalPhaseRad: Double,
  val modalEnergyJ: Double,
) {
  /** Signed angular amplitude ratio `φ₂ / φ₁` when `|φ₁| > 1e-12`, else `null`. */
  val angleRatio: Double?
    get() = if (abs(phi1) > 1e-12) phi2 / phi1 else null

  /** Signed horizontal bob displacement ratio `(L₂ φ₂) / (L₁ φ₁)` computed by helper. */
  fun bobDisplacementRatio(length1M: Double, length2M: Double): Double? {
    val x1 = length1M * phi1
    return if (abs(x1) > 1e-12) (length2M * phi2) / x1 else null
  }

  val isInPhase: Boolean get() = phi1 * phi2 > 1e-12
  val isOutOfPhase: Boolean get() = phi1 * phi2 < -1e-12
}

/** Complete generalized eigenanalysis sorted ascending (`ω₁ ≤ ω₂`). */
data class CoupledPendulumsEigenSolution(
  val mode1: CoupledPendulumMode,
  val mode2: CoupledPendulumMode,
  /** Relative initial modal phase `α₂ − α₁` wrapped to `(−π, π]` when both modes are excited. */
  val relativePhaseRad: Double?,
  val excitation: CoupledPendulumExcitation,
  val isDegenerate: Boolean,
  val isUncoupled: Boolean,
)

/** Immutable telemetry snapshot for [CoupledPendulumsEngine]. */
data class CoupledPendulumsSnapshot(
  val timeSeconds: Double,
  val theta1Rad: Double,
  val theta2Rad: Double,
  val omega1RadPerS: Double,
  val omega2RadPerS: Double,
  val alpha1RadPerS2: Double,
  val alpha2RadPerS2: Double,
  val approxX1M: Double,
  val approxX2M: Double,
  val springExtensionM: Double,
  val energy: CoupledPendulumEnergy,
  val initialTotalEnergyJ: Double,
  val q1: Double,
  val q2: Double,
  val qDot1: Double,
  val qDot2: Double,
  val mode1Theta1Rad: Double,
  val mode1Theta2Rad: Double,
  val mode2Theta1Rad: Double,
  val mode2Theta2Rad: Double,
  val analyticalTheta1Rad: Double,
  val analyticalTheta2Rad: Double,
  val eigenSolution: CoupledPendulumsEigenSolution,
  val exceedsSmallAngleAdvisory: Boolean,
) {
  /** Signed numerical energy drift `E(t) − E(0)` in joules. */
  val energyDriftJ: Double
    get() = energy.totalEnergyJ - initialTotalEnergyJ

  /** Euclidean angular error `‖θ_num − θ_exact‖₂` (rad) against analytical small-angle superposition. */
  val angleErrorRad: Double
    get() = hypot(theta1Rad - analyticalTheta1Rad, theta2Rad - analyticalTheta2Rad)

  /** Peak instantaneous angle magnitude `max(|θ₁|, |θ₂|)` in radians. */
  val maxAngleMagnitudeRad: Double
    get() = maxOf(abs(theta1Rad), abs(theta2Rad))
}

/**
 * Pure Kotlin/JVM small-angle coupled-pendulums engine (W17):
 * - Builds `M = diag(m₁L₁², m₂L₂²)` and symmetric `K` with `K₁₁ = m₁gL₁ + kL₁²`,
 *   `K₂₂ = m₂gL₂ + kL₂²`, `K₁₂ = K₂₁ = −kL₁L₂`.
 * - Solves `K φ = ω² M φ` via [SymmetricEigenSolver.solveGeneralized] (`B_ORTHONORMAL`).
 * - Advances `(θ₁, θ₂, ω₁, ω₂)` via [SymplecticIntegrators.solveSubstepped] (`VELOCITY_VERLET`).
 *
 * Strictly models the linearized small-angle equations (`xᵢ ≈ Lᵢ θᵢ`), not exact large-angle dynamics.
 */
class CoupledPendulumsEngine(
  initialParameters: CoupledPendulumsParameters = CoupledPendulumsParameters(),
) {
  var parameters: CoupledPendulumsParameters = initialParameters
    private set

  private var eigenSolution: CoupledPendulumsEigenSolution = solveEigenmodes(initialParameters)
  private var timeSeconds: Double = 0.0
  private var theta1: Double = canonicalizeZero(initialParameters.initialTheta1Rad)
  private var theta2: Double = canonicalizeZero(initialParameters.initialTheta2Rad)
  private var omega1: Double = canonicalizeZero(initialParameters.initialOmega1RadPerS)
  private var omega2: Double = canonicalizeZero(initialParameters.initialOmega2RadPerS)
  private var initialEnergyJ: Double = computeEnergy(
    parameters = initialParameters,
    theta1Rad = theta1,
    theta2Rad = theta2,
    omega1RadPerS = omega1,
    omega2RadPerS = omega2,
  ).totalEnergyJ

  private val accelerationSystem = SecondOrderSystem { _, position, outAcceleration ->
    val p = parameters
    val th1 = position[0]
    val th2 = position[1]
    val springForce = p.couplingSpringNPerM * (p.length1M * th1 - p.length2M * th2)
    outAcceleration[0] = (-(p.gravityMPerS2 / p.length1M) * th1) - springForce / (p.mass1Kg * p.length1M)
    outAcceleration[1] = (-(p.gravityMPerS2 / p.length2M) * th2) + springForce / (p.mass2Kg * p.length2M)
  }

  val normalModes: CoupledPendulumsEigenSolution get() = eigenSolution
  val simulationTimeSeconds: Double get() = timeSeconds
  val angle1Rad: Double get() = theta1
  val angle2Rad: Double get() = theta2
  val angularVelocity1RadPerS: Double get() = omega1
  val angularVelocity2RadPerS: Double get() = omega2

  /** Replaces [parameters], recomputes generalized eigenmodes, and resets to `t = 0`. */
  fun configure(newParameters: CoupledPendulumsParameters) {
    val nextEigen = solveEigenmodes(newParameters)
    parameters = newParameters
    eigenSolution = nextEigen
    reset()
  }

  /** Resets angles, angular velocities, and time to configured initial conditions. */
  fun reset() {
    timeSeconds = 0.0
    theta1 = canonicalizeZero(parameters.initialTheta1Rad)
    theta2 = canonicalizeZero(parameters.initialTheta2Rad)
    omega1 = canonicalizeZero(parameters.initialOmega1RadPerS)
    omega2 = canonicalizeZero(parameters.initialOmega2RadPerS)
    initialEnergyJ = computeEnergy(parameters, theta1, theta2, omega1, omega2).totalEnergyJ
  }

  /**
   * Advances both coupled pendulums by [dtSeconds] using substepped Velocity Verlet.
   * Returns `false` without mutating state for invalid timesteps, solver errors, or non-finite values.
   */
  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val nextTime = timeSeconds + dtSeconds
    if (!nextTime.isFinite() || nextTime <= timeSeconds) return false

    val initialState = MechanicalState(
      t = timeSeconds,
      position = doubleArrayOf(theta1, theta2),
      velocity = doubleArrayOf(omega1, omega2),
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
      angularFrequency = eigenSolution.mode2.angularFrequencyRadPerS,
      method = SymplecticMethod.VELOCITY_VERLET,
      config = config,
    )

    return when (result) {
      is AnalysisResult.Ok -> {
        val nt1 = result.value.finalState.positionAt(0)
        val nt2 = result.value.finalState.positionAt(1)
        val no1 = result.value.finalState.velocityAt(0)
        val no2 = result.value.finalState.velocityAt(1)
        val energy = computeEnergy(parameters, nt1, nt2, no1, no2)
        if (!nt1.isFinite() || !nt2.isFinite() || !no1.isFinite() || !no2.isFinite() ||
          !energy.totalEnergyJ.isFinite()
        ) {
          false
        } else {
          timeSeconds = result.value.finalState.t
          theta1 = canonicalizeZero(nt1)
          theta2 = canonicalizeZero(nt2)
          omega1 = canonicalizeZero(no1)
          omega2 = canonicalizeZero(no2)
          true
        }
      }
      is AnalysisResult.Err -> false
    }
  }

  /** Returns an immutable snapshot with kinematics, modal projections, analytical overlay, and energy. */
  fun snapshot(): CoupledPendulumsSnapshot {
    val p = parameters
    val m1 = eigenSolution.mode1
    val m2 = eigenSolution.mode2
    val i1 = p.inertia1KgM2
    val i2 = p.inertia2KgM2

    val springForce = p.couplingSpringNPerM * (p.length1M * theta1 - p.length2M * theta2)
    val alpha1 = -(p.gravityMPerS2 / p.length1M) * theta1 - springForce / (p.mass1Kg * p.length1M)
    val alpha2 = -(p.gravityMPerS2 / p.length2M) * theta2 + springForce / (p.mass2Kg * p.length2M)
    val energy = computeEnergy(p, theta1, theta2, omega1, omega2)

    val approxX1 = p.length1M * theta1
    val approxX2 = p.length2M * theta2
    val springExt = approxX2 - approxX1

    // Modal coordinates via M-orthonormal projection qᵢ = φᵢᵀ M θ
    val q1 = m1.phi1 * i1 * theta1 + m1.phi2 * i2 * theta2
    val q2 = m2.phi1 * i1 * theta1 + m2.phi2 * i2 * theta2
    val qd1 = m1.phi1 * i1 * omega1 + m1.phi2 * i2 * omega2
    val qd2 = m2.phi1 * i1 * omega1 + m2.phi2 * i2 * omega2

    // Analytical small-angle normal-mode evolution
    val q1Exact = m1.modalAmplitude * cos(m1.angularFrequencyRadPerS * timeSeconds + m1.modalPhaseRad)
    val q2Exact = m2.modalAmplitude * cos(m2.angularFrequencyRadPerS * timeSeconds + m2.modalPhaseRad)

    val mode1Th1 = m1.phi1 * q1Exact
    val mode1Th2 = m1.phi2 * q1Exact
    val mode2Th1 = m2.phi1 * q2Exact
    val mode2Th2 = m2.phi2 * q2Exact

    val maxAngle = maxOf(abs(theta1), abs(theta2), abs(p.initialTheta1Rad), abs(p.initialTheta2Rad))

    return CoupledPendulumsSnapshot(
      timeSeconds = timeSeconds,
      theta1Rad = theta1,
      theta2Rad = theta2,
      omega1RadPerS = omega1,
      omega2RadPerS = omega2,
      alpha1RadPerS2 = canonicalizeZero(alpha1),
      alpha2RadPerS2 = canonicalizeZero(alpha2),
      approxX1M = canonicalizeZero(approxX1),
      approxX2M = canonicalizeZero(approxX2),
      springExtensionM = canonicalizeZero(springExt),
      energy = energy,
      initialTotalEnergyJ = initialEnergyJ,
      q1 = canonicalizeZero(q1),
      q2 = canonicalizeZero(q2),
      qDot1 = canonicalizeZero(qd1),
      qDot2 = canonicalizeZero(qd2),
      mode1Theta1Rad = canonicalizeZero(mode1Th1),
      mode1Theta2Rad = canonicalizeZero(mode1Th2),
      mode2Theta1Rad = canonicalizeZero(mode2Th1),
      mode2Theta2Rad = canonicalizeZero(mode2Th2),
      analyticalTheta1Rad = canonicalizeZero(mode1Th1 + mode2Th1),
      analyticalTheta2Rad = canonicalizeZero(mode1Th2 + mode2Th2),
      eigenSolution = eigenSolution,
      exceedsSmallAngleAdvisory = maxAngle > CoupledPendulumsParameters.SMALL_ANGLE_ADVISORY_RAD,
    )
  }

  companion object {
    /** Maximum dimensionless phase advance `ω₂ · Δt_sub` per Velocity Verlet substep. */
    const val MAX_PHASE_ADVANCE_PER_SUBSTEP: Double = 0.02

    /** Safety cap on substeps per outer `step(dt)` call. */
    const val MAX_SUBSTEPS_PER_STEP: Int = 100_000

    private const val MODE_DOMINANCE_FRACTION: Double = 1e-4
    private const val DEGENERACY_REL_TOL: Double = 1e-9

    /** Computes small-angle kinetic, gravitational potential, and coupling-spring potential energies. */
    fun computeEnergy(
      parameters: CoupledPendulumsParameters,
      theta1Rad: Double,
      theta2Rad: Double,
      omega1RadPerS: Double,
      omega2RadPerS: Double,
    ): CoupledPendulumEnergy {
      val i1 = parameters.inertia1KgM2
      val i2 = parameters.inertia2KgM2
      val ke1 = 0.5 * i1 * omega1RadPerS * omega1RadPerS
      val ke2 = 0.5 * i2 * omega2RadPerS * omega2RadPerS
      val peg1 = 0.5 * parameters.mass1Kg * parameters.gravityMPerS2 * parameters.length1M * theta1Rad * theta1Rad
      val peg2 = 0.5 * parameters.mass2Kg * parameters.gravityMPerS2 * parameters.length2M * theta2Rad * theta2Rad
      val dx = parameters.length2M * theta2Rad - parameters.length1M * theta1Rad
      val pes = 0.5 * parameters.couplingSpringNPerM * dx * dx
      return CoupledPendulumEnergy(
        kinetic1J = canonicalizeZero(ke1),
        kinetic2J = canonicalizeZero(ke2),
        gravityPotential1J = canonicalizeZero(peg1),
        gravityPotential2J = canonicalizeZero(peg2),
        springPotentialJ = canonicalizeZero(pes),
      )
    }

    /**
     * Solves `K φ = ω² M φ` using [SymmetricEigenSolver.solveGeneralized] and returns the
     * ascending normal modes, modal decomposition, excitation classification, and degeneracy flag.
     */
    fun solveEigenmodes(parameters: CoupledPendulumsParameters): CoupledPendulumsEigenSolution {
      val m1gL1 = parameters.mass1Kg * parameters.gravityMPerS2 * parameters.length1M
      val m2gL2 = parameters.mass2Kg * parameters.gravityMPerS2 * parameters.length2M
      val k = parameters.couplingSpringNPerM
      val l1 = parameters.length1M
      val l2 = parameters.length2M

      val kMatrix = when (
        val r = DenseMatrix.fromRows(
          arrayOf(
            doubleArrayOf(m1gL1 + k * l1 * l1, -k * l1 * l2),
            doubleArrayOf(-k * l1 * l2, m2gL2 + k * l2 * l2),
          ),
        )
      ) {
        is LinearAlgebraResult.Ok -> r.value
        is LinearAlgebraResult.Err -> throw IllegalArgumentException("Failed to build stiffness matrix K: ${r.failure}")
      }
      val mMatrix = when (
        val r = DenseMatrix.fromRows(
          arrayOf(
            doubleArrayOf(parameters.inertia1KgM2, 0.0),
            doubleArrayOf(0.0, parameters.inertia2KgM2),
          ),
        )
      ) {
        is LinearAlgebraResult.Ok -> r.value
        is LinearAlgebraResult.Err -> throw IllegalArgumentException("Failed to build mass matrix M: ${r.failure}")
      }

      val eigen = when (
        val r = SymmetricEigenSolver.solveGeneralized(
          a = kMatrix,
          b = mMatrix,
          normalization = GeneralizedNormalization.B_ORTHONORMAL,
        )
      ) {
        is EigenResult.Ok -> r.value
        is EigenResult.Err -> throw IllegalArgumentException("Generalized eigensolve failed: ${r.failure}")
      }

      val mode1 = buildMode(1, eigen.eigenvalueAt(0), eigen.copyEigenvector(0), parameters)
      val mode2 = buildMode(2, eigen.eigenvalueAt(1), eigen.copyEigenvector(1), parameters)

      val isDegenerate = abs(mode2.eigenvalue - mode1.eigenvalue) <=
        DEGENERACY_REL_TOL * maxOf(1.0, mode2.eigenvalue)

      val totalModalEnergy = mode1.modalEnergyJ + mode2.modalEnergyJ
      val excitation = when {
        totalModalEnergy <= 1e-18 -> CoupledPendulumExcitation.STATIC_EQUILIBRIUM
        mode2.modalEnergyJ <= totalModalEnergy * MODE_DOMINANCE_FRACTION -> CoupledPendulumExcitation.PURE_MODE_1
        mode1.modalEnergyJ <= totalModalEnergy * MODE_DOMINANCE_FRACTION -> CoupledPendulumExcitation.PURE_MODE_2
        else -> CoupledPendulumExcitation.SUPERPOSITION
      }

      val relPhase = if (!isDegenerate && mode1.modalAmplitude > 1e-9 && mode2.modalAmplitude > 1e-9) {
        wrapToMinusPiPi(mode2.modalPhaseRad - mode1.modalPhaseRad)
      } else {
        null
      }

      return CoupledPendulumsEigenSolution(
        mode1 = mode1,
        mode2 = mode2,
        relativePhaseRad = relPhase,
        excitation = excitation,
        isDegenerate = isDegenerate,
        isUncoupled = parameters.isUncoupled,
      )
    }

    private fun buildMode(
      index: Int,
      lambda: Double,
      vec: DoubleArray,
      p: CoupledPendulumsParameters,
    ): CoupledPendulumMode {
      require(lambda.isFinite() && lambda > 0.0) {
        "Normal-mode eigenvalue λ_$index must be finite and > 0, got $lambda"
      }
      var phi1 = vec[0]
      var phi2 = vec[1]
      val flip = if (abs(phi1) > 1e-12) phi1 < 0.0 else phi2 < 0.0
      if (flip) {
        phi1 = -phi1
        phi2 = -phi2
      }
      val omega = sqrt(lambda)
      val freqHz = omega / (2.0 * PI)
      val period = (2.0 * PI) / omega

      val i1 = p.inertia1KgM2
      val i2 = p.inertia2KgM2
      val q0 = phi1 * i1 * p.initialTheta1Rad + phi2 * i2 * p.initialTheta2Rad
      val qd0 = phi1 * i1 * p.initialOmega1RadPerS + phi2 * i2 * p.initialOmega2RadPerS
      val amplitude = hypot(q0, qd0 / omega)
      val phase = if (amplitude > 1e-15) atan2(-qd0 / omega, q0) else 0.0
      val modeEnergy = 0.5 * (qd0 * qd0 + lambda * q0 * q0)

      return CoupledPendulumMode(
        index = index,
        eigenvalue = lambda,
        angularFrequencyRadPerS = omega,
        frequencyHz = freqHz,
        periodSeconds = period,
        phi1 = canonicalizeZero(phi1),
        phi2 = canonicalizeZero(phi2),
        modalAmplitude = canonicalizeZero(amplitude),
        modalPhaseRad = canonicalizeZero(phase),
        modalEnergyJ = canonicalizeZero(modeEnergy),
      )
    }

    private fun wrapToMinusPiPi(angleRad: Double): Double {
      var a = angleRad
      while (a <= -PI) a += 2.0 * PI
      while (a > PI) a -= 2.0 * PI
      return canonicalizeZero(a)
    }

    private fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value
  }
}
