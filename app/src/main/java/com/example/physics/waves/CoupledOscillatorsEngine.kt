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
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Validated SI parameters for the two-mass, three-spring coupled oscillator system:
 * `Wall — k₁ — m₁ — k₂ — m₂ — k₃ — Wall`
 *
 * Equations of motion:
 * - `m₁ x₁'' = −(k₁ + k₂) x₁ + k₂ x₂`
 * - `m₂ x₂'' =  k₂ x₁ − (k₂ + k₃) x₂`
 */
data class CoupledOscillatorsParameters(
  val mass1Kg: Double = DEFAULT_MASS_1_KG,
  val mass2Kg: Double = DEFAULT_MASS_2_KG,
  val spring1NPerM: Double = DEFAULT_SPRING_1_N_PER_M,
  val spring2NPerM: Double = DEFAULT_SPRING_2_N_PER_M,
  val spring3NPerM: Double = DEFAULT_SPRING_3_N_PER_M,
  val initialX1M: Double = DEFAULT_X1_M,
  val initialX2M: Double = DEFAULT_X2_M,
  val initialV1MPerS: Double = 0.0,
  val initialV2MPerS: Double = 0.0,
) {
  init {
    require(mass1Kg.isFinite() && mass1Kg > 0.0) { "m₁ must be finite and > 0 kg, got $mass1Kg" }
    require(mass2Kg.isFinite() && mass2Kg > 0.0) { "m₂ must be finite and > 0 kg, got $mass2Kg" }
    require(spring1NPerM.isFinite() && spring1NPerM > 0.0) { "k₁ must be finite and > 0 N/m, got $spring1NPerM" }
    require(spring2NPerM.isFinite() && spring2NPerM >= 0.0) { "k₂ (coupling) must be finite and >= 0 N/m, got $spring2NPerM" }
    require(spring3NPerM.isFinite() && spring3NPerM > 0.0) { "k₃ must be finite and > 0 N/m, got $spring3NPerM" }
    require(initialX1M.isFinite() && initialX2M.isFinite()) { "Initial displacements must be finite" }
    require(initialV1MPerS.isFinite() && initialV2MPerS.isFinite()) { "Initial velocities must be finite" }
    require((spring1NPerM + spring2NPerM).isFinite() && (spring2NPerM + spring3NPerM).isFinite()) {
      "Effective stiffness values must be finite"
    }
    // Validate initial energy is finite by reusing shared CoupledEnergy calculator.
    val initEnergy = computeEnergy(
      mass1 = mass1Kg,
      mass2 = mass2Kg,
      springConstant1 = spring1NPerM,
      springConstant2 = spring3NPerM,
      couplingConstant = spring2NPerM,
      x1 = initialX1M,
      x2 = initialX2M,
      v1 = initialV1MPerS,
      v2 = initialV2MPerS,
    )
    require(initEnergy.totalEnergy.isFinite()) { "Initial total mechanical energy must be finite" }
  }

  /** Whether the system has identical masses and identical outer wall springs. */
  val isSymmetricSystem: Boolean
    get() = abs(mass1Kg - mass2Kg) <= 1e-12 * maxOf(mass1Kg, mass2Kg) &&
      abs(spring1NPerM - spring3NPerM) <= 1e-12 * maxOf(spring1NPerM, spring3NPerM)

  companion object {
    const val DEFAULT_MASS_1_KG: Double = 1.0
    const val DEFAULT_MASS_2_KG: Double = 1.0
    const val DEFAULT_SPRING_1_N_PER_M: Double = 16.0
    const val DEFAULT_SPRING_2_N_PER_M: Double = 4.5
    const val DEFAULT_SPRING_3_N_PER_M: Double = 16.0
    const val DEFAULT_X1_M: Double = 0.6
    const val DEFAULT_X2_M: Double = 0.0

    /** Equal masses and equal outer springs (`ω₁ = 4 rad/s, ω₂ = 5 rad/s` for default `k₂ = 4.5`). */
    fun equalSymmetric(
      massKg: Double = DEFAULT_MASS_1_KG,
      wallSpringNPerM: Double = DEFAULT_SPRING_1_N_PER_M,
      couplingSpringNPerM: Double = DEFAULT_SPRING_2_N_PER_M,
      initialX1M: Double = DEFAULT_X1_M,
      initialX2M: Double = DEFAULT_X2_M,
    ): CoupledOscillatorsParameters = CoupledOscillatorsParameters(
      mass1Kg = massKg,
      mass2Kg = massKg,
      spring1NPerM = wallSpringNPerM,
      spring2NPerM = couplingSpringNPerM,
      spring3NPerM = wallSpringNPerM,
      initialX1M = initialX1M,
      initialX2M = initialX2M,
    )

    /** Asymmetric two-mass, three-spring configuration showcasing unequal mode components. */
    fun asymmetric(): CoupledOscillatorsParameters = CoupledOscillatorsParameters(
      mass1Kg = 1.0,
      mass2Kg = 2.2,
      spring1NPerM = 18.0,
      spring2NPerM = 6.0,
      spring3NPerM = 10.0,
      initialX1M = 0.6,
      initialX2M = -0.2,
    )

    /** Prepares pure excitation of normal mode [modeIndex] (`1` or `2`) using `SymmetricEigenSolver`. */
    fun pureMode(
      base: CoupledOscillatorsParameters,
      modeIndex: Int,
      peakDisplacementM: Double = 0.6,
    ): CoupledOscillatorsParameters {
      require(modeIndex == 1 || modeIndex == 2) { "modeIndex must be 1 or 2, got $modeIndex" }
      require(peakDisplacementM.isFinite() && peakDisplacementM >= 0.0) {
        "peakDisplacementM must be finite and >= 0, got $peakDisplacementM"
      }
      val eigen = CoupledOscillatorsEngine.solveEigenmodes(base)
      val vec = if (modeIndex == 1) eigen.mode1 else eigen.mode2
      val maxComp = maxOf(abs(vec.phi1), abs(vec.phi2)).coerceAtLeast(1e-15)
      val scale = peakDisplacementM / maxComp
      return base.copy(
        initialX1M = vec.phi1 * scale,
        initialX2M = vec.phi2 * scale,
        initialV1MPerS = 0.0,
        initialV2MPerS = 0.0,
      )
    }
  }
}

/** Classification of the active modal excitation content. */
enum class CoupledModeExcitation {
  STATIC_EQUILIBRIUM,
  PURE_MODE_1,
  PURE_MODE_2,
  SUPERPOSITION,
}

/**
 * Single normal mode obtained from `SymmetricEigenSolver.solveGeneralized(K, M)` with
 * mass-orthonormal eigenvector `φ` (`φᵀ M φ = 1`).
 */
data class CoupledOscillatorMode(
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
  /** Signed amplitude ratio `φ₂ / φ₁` when `|φ₁| > 1e-12`, else `null`. */
  val displacementRatio: Double?
    get() = if (abs(phi1) > 1e-12) phi2 / phi1 else null

  /** True when both masses oscillate in the same direction (`φ₁ · φ₂ > 0`). */
  val isInPhase: Boolean
    get() = phi1 * phi2 > 1e-12

  /** True when the two masses oscillate in opposite directions (`φ₁ · φ₂ < 0`). */
  val isOutOfPhase: Boolean
    get() = phi1 * phi2 < -1e-12
}

/** Pair of sorted ascending normal modes (`ω₁ ≤ ω₂`) and initial modal decomposition. */
data class CoupledOscillatorsEigenSolution(
  val mode1: CoupledOscillatorMode,
  val mode2: CoupledOscillatorMode,
  /** Relative initial phase `φ₂ − φ₁` wrapped to `(−π, π]` when both modes are excited. */
  val relativePhaseRad: Double?,
  val excitation: CoupledModeExcitation,
)

/** Immutable telemetry snapshot for [CoupledOscillatorsEngine]. */
data class CoupledOscillatorsSnapshot(
  val timeSeconds: Double,
  val x1M: Double,
  val x2M: Double,
  val v1MPerS: Double,
  val v2MPerS: Double,
  val a1MPerS2: Double,
  val a2MPerS2: Double,
  val energy: CoupledEnergy,
  val initialTotalEnergyJ: Double,
  val q1: Double,
  val q2: Double,
  val qDot1: Double,
  val qDot2: Double,
  val mode1X1M: Double,
  val mode1X2M: Double,
  val mode2X1M: Double,
  val mode2X2M: Double,
  val analyticalX1M: Double,
  val analyticalX2M: Double,
  val eigenSolution: CoupledOscillatorsEigenSolution,
) {
  /** Signed numerical energy drift `E(t) − E(0)` in joules. */
  val energyDriftJ: Double
    get() = energy.totalEnergy - initialTotalEnergyJ

  /** Difference between numerical and analytical positions `(‖x_num − x_exact‖₂)`. */
  val positionErrorM: Double
    get() = hypot(x1M - analyticalX1M, x2M - analyticalX2M)

  /** Energy localized in mass 1 plus its outer wall spring (`KE₁ + PE₁`). */
  val oscillator1LocalEnergyJ: Double
    get() = energy.kineticEnergy1 + energy.potentialEnergy1

  /** Energy localized in mass 2 plus its outer wall spring (`KE₂ + PE₃`). */
  val oscillator2LocalEnergyJ: Double
    get() = energy.kineticEnergy2 + energy.potentialEnergy2
}

/**
 * Pure Kotlin/JVM two-mass, three-spring coupled-oscillator engine reusing shared FIELDLAB
 * numerical infrastructure:
 * - Generalized eigenproblem `K φ = ω² M φ` solved via [SymmetricEigenSolver.solveGeneralized].
 * - Symplectic time integration via [SymplecticIntegrators.solveSubstepped] (`VELOCITY_VERLET`).
 * - Energy breakdown via [computeEnergy] (`CoupledOscillatorModels.kt`).
 */
class CoupledOscillatorsEngine(
  initialParameters: CoupledOscillatorsParameters = CoupledOscillatorsParameters(),
) {
  var parameters: CoupledOscillatorsParameters = initialParameters
    private set

  private var eigenSolution: CoupledOscillatorsEigenSolution = solveEigenmodes(initialParameters)
  private var timeSeconds: Double = 0.0
  private var x1: Double = canonicalizeZero(initialParameters.initialX1M)
  private var x2: Double = canonicalizeZero(initialParameters.initialX2M)
  private var v1: Double = canonicalizeZero(initialParameters.initialV1MPerS)
  private var v2: Double = canonicalizeZero(initialParameters.initialV2MPerS)
  private var initialEnergyJ: Double = computeCurrentEnergy(initialParameters, x1, x2, v1, v2).totalEnergy

  private val accelerationSystem = SecondOrderSystem { _, position, outAcceleration ->
    val p = parameters
    val pos1 = position[0]
    val pos2 = position[1]
    outAcceleration[0] = (-(p.spring1NPerM + p.spring2NPerM) * pos1 + p.spring2NPerM * pos2) / p.mass1Kg
    outAcceleration[1] = (p.spring2NPerM * pos1 - (p.spring2NPerM + p.spring3NPerM) * pos2) / p.mass2Kg
  }

  /** Complete generalized eigenanalysis sorted with `ω₁ ≤ ω₂`. */
  val normalModes: CoupledOscillatorsEigenSolution
    get() = eigenSolution

  val simulationTimeSeconds: Double get() = timeSeconds
  val displacement1M: Double get() = x1
  val displacement2M: Double get() = x2
  val velocity1MPerS: Double get() = v1
  val velocity2MPerS: Double get() = v2

  /** Replaces [parameters], recomputes normal modes, and resets to `t = 0`. */
  fun configure(newParameters: CoupledOscillatorsParameters) {
    val nextEigen = solveEigenmodes(newParameters)
    parameters = newParameters
    eigenSolution = nextEigen
    reset()
  }

  /** Resets positions, velocities, and time to initial conditions. */
  fun reset() {
    timeSeconds = 0.0
    x1 = canonicalizeZero(parameters.initialX1M)
    x2 = canonicalizeZero(parameters.initialX2M)
    v1 = canonicalizeZero(parameters.initialV1MPerS)
    v2 = canonicalizeZero(parameters.initialV2MPerS)
    initialEnergyJ = computeCurrentEnergy(parameters, x1, x2, v1, v2).totalEnergy
  }

  /**
   * Advances both oscillators simultaneously by [dtSeconds] using substepped Velocity Verlet.
   * Returns `false` without mutating state for invalid timesteps, solver errors, or non-finite values.
   */
  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val nextTime = timeSeconds + dtSeconds
    if (!nextTime.isFinite() || nextTime <= timeSeconds) return false

    val initialState = MechanicalState(
      t = timeSeconds,
      position = doubleArrayOf(x1, x2),
      velocity = doubleArrayOf(v1, v2),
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
        val nx1 = result.value.finalState.positionAt(0)
        val nx2 = result.value.finalState.positionAt(1)
        val nv1 = result.value.finalState.velocityAt(0)
        val nv2 = result.value.finalState.velocityAt(1)
        val energy = computeCurrentEnergy(parameters, nx1, nx2, nv1, nv2)
        if (!nx1.isFinite() || !nx2.isFinite() || !nv1.isFinite() || !nv2.isFinite() ||
          !energy.totalEnergy.isFinite()
        ) {
          false
        } else {
          timeSeconds = result.value.finalState.t
          x1 = canonicalizeZero(nx1)
          x2 = canonicalizeZero(nx2)
          v1 = canonicalizeZero(nv1)
          v2 = canonicalizeZero(nv2)
          true
        }
      }
      is AnalysisResult.Err -> false
    }
  }

  /** Returns an immutable snapshot including live state, per-mode overlay components, and energy. */
  fun snapshot(): CoupledOscillatorsSnapshot {
    val p = parameters
    val m1Mode = eigenSolution.mode1
    val m2Mode = eigenSolution.mode2

    val a1 = (-(p.spring1NPerM + p.spring2NPerM) * x1 + p.spring2NPerM * x2) / p.mass1Kg
    val a2 = (p.spring2NPerM * x1 - (p.spring2NPerM + p.spring3NPerM) * x2) / p.mass2Kg
    val energy = computeCurrentEnergy(p, x1, x2, v1, v2)

    // Modal coordinates via mass-orthonormal inner product qᵢ = φᵢᵀ M x
    val q1 = m1Mode.phi1 * p.mass1Kg * x1 + m1Mode.phi2 * p.mass2Kg * x2
    val q2 = m2Mode.phi1 * p.mass1Kg * x1 + m2Mode.phi2 * p.mass2Kg * x2
    val qd1 = m1Mode.phi1 * p.mass1Kg * v1 + m1Mode.phi2 * p.mass2Kg * v2
    val qd2 = m2Mode.phi1 * p.mass1Kg * v1 + m2Mode.phi2 * p.mass2Kg * v2

    // Analytical modal evolution for superposition overlay and verification
    val q1Exact = m1Mode.modalAmplitude * cos(m1Mode.angularFrequencyRadPerS * timeSeconds + m1Mode.modalPhaseRad)
    val q2Exact = m2Mode.modalAmplitude * cos(m2Mode.angularFrequencyRadPerS * timeSeconds + m2Mode.modalPhaseRad)

    val mode1X1 = m1Mode.phi1 * q1Exact
    val mode1X2 = m1Mode.phi2 * q1Exact
    val mode2X1 = m2Mode.phi1 * q2Exact
    val mode2X2 = m2Mode.phi2 * q2Exact

    return CoupledOscillatorsSnapshot(
      timeSeconds = timeSeconds,
      x1M = x1,
      x2M = x2,
      v1MPerS = v1,
      v2MPerS = v2,
      a1MPerS2 = canonicalizeZero(a1),
      a2MPerS2 = canonicalizeZero(a2),
      energy = energy,
      initialTotalEnergyJ = initialEnergyJ,
      q1 = canonicalizeZero(q1),
      q2 = canonicalizeZero(q2),
      qDot1 = canonicalizeZero(qd1),
      qDot2 = canonicalizeZero(qd2),
      mode1X1M = canonicalizeZero(mode1X1),
      mode1X2M = canonicalizeZero(mode1X2),
      mode2X1M = canonicalizeZero(mode2X1),
      mode2X2M = canonicalizeZero(mode2X2),
      analyticalX1M = canonicalizeZero(mode1X1 + mode2X1),
      analyticalX2M = canonicalizeZero(mode1X2 + mode2X2),
      eigenSolution = eigenSolution,
    )
  }

  companion object {
    /** Maximum dimensionless phase advance `ω₂ · Δt_sub` per Velocity Verlet substep. */
    const val MAX_PHASE_ADVANCE_PER_SUBSTEP: Double = 0.02

    /** Safety cap on substeps per outer `step(dt)` call. */
    const val MAX_SUBSTEPS_PER_STEP: Int = 100_000

    private const val MODE_DOMINANCE_FRACTION: Double = 1e-4

    /**
     * Solves `K φ = ω² M φ` using FIELDLAB's [SymmetricEigenSolver.solveGeneralized] and extracts
     * modal amplitudes, phases, relative phase, and pure-mode/superposition classification.
     */
    fun solveEigenmodes(parameters: CoupledOscillatorsParameters): CoupledOscillatorsEigenSolution {
      val kMatrix = when (
        val r = DenseMatrix.fromRows(
          arrayOf(
            doubleArrayOf(parameters.spring1NPerM + parameters.spring2NPerM, -parameters.spring2NPerM),
            doubleArrayOf(-parameters.spring2NPerM, parameters.spring2NPerM + parameters.spring3NPerM),
          ),
        )
      ) {
        is LinearAlgebraResult.Ok -> r.value
        is LinearAlgebraResult.Err -> throw IllegalArgumentException("Failed to build stiffness matrix K: ${r.failure}")
      }
      val mMatrix = when (
        val r = DenseMatrix.fromRows(
          arrayOf(
            doubleArrayOf(parameters.mass1Kg, 0.0),
            doubleArrayOf(0.0, parameters.mass2Kg),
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

      val mode1 = buildMode(index = 1, lambda = eigen.eigenvalueAt(0), vec = eigen.copyEigenvector(0), p = parameters)
      val mode2 = buildMode(index = 2, lambda = eigen.eigenvalueAt(1), vec = eigen.copyEigenvector(1), p = parameters)

      val totalModalEnergy = mode1.modalEnergyJ + mode2.modalEnergyJ
      val excitation = when {
        totalModalEnergy <= 1e-18 -> CoupledModeExcitation.STATIC_EQUILIBRIUM
        mode2.modalEnergyJ <= totalModalEnergy * MODE_DOMINANCE_FRACTION -> CoupledModeExcitation.PURE_MODE_1
        mode1.modalEnergyJ <= totalModalEnergy * MODE_DOMINANCE_FRACTION -> CoupledModeExcitation.PURE_MODE_2
        else -> CoupledModeExcitation.SUPERPOSITION
      }

      val relPhase = if (mode1.modalAmplitude > 1e-9 && mode2.modalAmplitude > 1e-9) {
        wrapToMinusPiPi(mode2.modalPhaseRad - mode1.modalPhaseRad)
      } else {
        null
      }

      return CoupledOscillatorsEigenSolution(
        mode1 = mode1,
        mode2 = mode2,
        relativePhaseRad = relPhase,
        excitation = excitation,
      )
    }

    private fun buildMode(
      index: Int,
      lambda: Double,
      vec: DoubleArray,
      p: CoupledOscillatorsParameters,
    ): CoupledOscillatorMode {
      require(lambda.isFinite() && lambda > 0.0) {
        "Normal-mode eigenvalue λ_$index must be finite and > 0, got $lambda"
      }
      var phi1 = vec[0]
      var phi2 = vec[1]
      // Deterministic sign convention: primary component positive.
      val flip = if (abs(phi1) > 1e-12) phi1 < 0.0 else phi2 < 0.0
      if (flip) {
        phi1 = -phi1
        phi2 = -phi2
      }
      val omega = sqrt(lambda)
      val freqHz = omega / (2.0 * PI)
      val period = (2.0 * PI) / omega

      val q0 = phi1 * p.mass1Kg * p.initialX1M + phi2 * p.mass2Kg * p.initialX2M
      val qd0 = phi1 * p.mass1Kg * p.initialV1MPerS + phi2 * p.mass2Kg * p.initialV2MPerS
      val amplitude = hypot(q0, qd0 / omega)
      val phase = if (amplitude > 1e-15) atan2(-qd0 / omega, q0) else 0.0
      val modeEnergy = 0.5 * (qd0 * qd0 + lambda * q0 * q0)

      return CoupledOscillatorMode(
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

    private fun computeCurrentEnergy(
      p: CoupledOscillatorsParameters,
      x1: Double,
      x2: Double,
      v1: Double,
      v2: Double,
    ): CoupledEnergy = computeEnergy(
      mass1 = p.mass1Kg,
      mass2 = p.mass2Kg,
      springConstant1 = p.spring1NPerM,
      springConstant2 = p.spring3NPerM,
      couplingConstant = p.spring2NPerM,
      x1 = x1,
      x2 = x2,
      v1 = v1,
      v2 = v2,
    )

    private fun wrapToMinusPiPi(angleRad: Double): Double {
      var a = angleRad
      while (a <= -PI) a += 2.0 * PI
      while (a > PI) a -= 2.0 * PI
      return canonicalizeZero(a)
    }

    private fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value
  }
}
