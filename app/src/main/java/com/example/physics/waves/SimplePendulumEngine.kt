package com.example.physics.waves

import com.example.physics.math.AnalysisResult
import com.example.physics.math.MechanicalState
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureErrorEstimate
import com.example.physics.math.QuadratureResult
import com.example.physics.math.SecondOrderSystem
import com.example.physics.math.SubstepConfig
import com.example.physics.math.SymplecticIntegrators
import com.example.physics.math.SymplecticMethod
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Immutable SI configuration for an ideal simple pendulum:
 * point mass [massKg] attached to a rigid, massless rod of length [lengthM]
 * swinging in uniform gravity [gravityMPerS2] with zero drag and an ideal pivot.
 *
 * The librational domain restricts `|initialAngleRad| < π` so the pendulum starts
 * below the unstable inverted equilibrium.
 */
data class PendulumParameters(
  val lengthM: Double = DEFAULT_LENGTH_M,
  val gravityMPerS2: Double = DEFAULT_GRAVITY_M_PER_S2,
  val massKg: Double = DEFAULT_MASS_KG,
  val initialAngleRad: Double = DEFAULT_INITIAL_ANGLE_RAD,
  val initialAngularVelocityRadPerS: Double = 0.0,
) {
  init {
    require(lengthM.isFinite() && lengthM > 0.0) {
      "Pendulum length must be finite and > 0 m, got $lengthM"
    }
    require(gravityMPerS2.isFinite() && gravityMPerS2 > 0.0) {
      "Gravity must be finite and > 0 m/s², got $gravityMPerS2"
    }
    require(massKg.isFinite() && massKg > 0.0) {
      "Pendulum mass must be finite and > 0 kg, got $massKg"
    }
    require(initialAngleRad.isFinite() && abs(initialAngleRad) < PI) {
      "Initial angle must be finite and strictly inside (-π, π) rad, got $initialAngleRad"
    }
    require(initialAngularVelocityRadPerS.isFinite()) {
      "Initial angular velocity must be finite, got $initialAngularVelocityRadPerS"
    }
  }

  /** Small-angle natural angular frequency `ω₀ = √(g / L)` in rad/s. */
  val smallAngleOmegaRadPerS: Double
    get() = sqrt(gravityMPerS2 / lengthM)

  /** Small-angle natural period `T₀ = 2π √(L / g)` in seconds. */
  val smallAnglePeriodSeconds: Double
    get() = 2.0 * PI * sqrt(lengthM / gravityMPerS2)

  companion object {
    const val DEFAULT_LENGTH_M: Double = 1.0
    const val DEFAULT_GRAVITY_M_PER_S2: Double = 9.81
    const val DEFAULT_MASS_KG: Double = 1.0
    const val DEFAULT_INITIAL_ANGLE_RAD: Double = PI / 3.0
  }
}

/** Status of the numerical elliptic-integral period calculation. */
enum class PendulumPeriodStatus {
  /** `k = 0`: static equilibrium at rest; period equals the small-angle limit `T₀`. */
  SMALL_ANGLE_LIMIT,

  /** `0 < k < 1`: oscillatory libration evaluated via adaptive Simpson quadrature of `K(k)`. */
  QUADRATURE_CONVERGED,

  /** `k ≥ 1`: energy reaches or exceeds the inverted separatrix `2mgL`; no finite libration period. */
  NON_LIBRATIONAL_ENERGY,

  /** Numerical quadrature did not converge within the configured tolerance/budget. */
  QUADRATURE_FAILED,
}

/**
 * Numerical estimate of the nonlinear simple-pendulum period via the complete elliptic integral
 * of the first kind:
 *
 * `T = 4 √(L/g) ∫₀^{π/2} dφ / √(cos²φ + (1 − k²) sin²φ)`
 *
 * where `k² = sin²(θ₀/2) + (L / (4g)) ω₀²`.
 *
 * Note: This is a numerical quadrature approximation (using [Quadrature.adaptiveSimpson]),
 * not an exact elementary closed form.
 */
data class PendulumPeriodEstimate(
  val smallAnglePeriodSeconds: Double,
  val nonlinearPeriodSeconds: Double?,
  val periodRatio: Double?,
  val periodDeviationPercent: Double?,
  val ellipticModulusSquared: Double,
  val status: PendulumPeriodStatus,
  val quadratureErrorBound: Double?,
  val evaluationCount: Int,
)

/** Mechanical energy components (SI joules) with zero potential energy at the lowest point `θ = 0`. */
data class PendulumEnergy(
  val kineticJ: Double,
  val potentialJ: Double,
  val totalJ: Double,
)

/**
 * Immutable simulation telemetry snapshot for [SimplePendulumEngine].
 *
 * [rodTensionN] is positive under tension (pulling the bob toward the pivot) and may become
 * negative (compression) because the model assumes a **rigid massless rod**, unlike a flexible
 * string which goes slack below zero tension.
 */
data class PendulumSnapshot(
  val timeSeconds: Double,
  val angleRad: Double,
  val angularVelocityRadPerS: Double,
  val angularAccelerationRadPerS2: Double,
  val rodTensionN: Double,
  val energy: PendulumEnergy,
  val initialTotalEnergyJ: Double,
  val shmAngleRad: Double,
  val shmAngularVelocityRadPerS: Double,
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
 * Pure Kotlin/JVM simulation engine for the ideal nonlinear simple pendulum:
 *
 * `d²θ/dt² = −(g / L) sin(θ)`
 *
 * Uses [SymplecticIntegrators.solveSubstepped] with [SymplecticMethod.VELOCITY_VERLET]
 * to preserve bounded long-time energy oscillation, and tracks the analytical small-angle SHM
 * comparison solution side by side. Both trajectory and period are strictly independent of mass.
 */
class SimplePendulumEngine(
  initialParameters: PendulumParameters = PendulumParameters(),
) {
  var parameters: PendulumParameters = initialParameters
    private set

  private var timeSeconds: Double = 0.0
  private var angleRad: Double = canonicalizeZero(initialParameters.initialAngleRad)
  private var angularVelocityRadPerS: Double = canonicalizeZero(initialParameters.initialAngularVelocityRadPerS)
  private var cachedPeriodEstimate: PendulumPeriodEstimate = computePeriodEstimate(initialParameters)
  private var initialEnergyJ: Double = computeEnergy(initialParameters, angleRad, angularVelocityRadPerS).totalJ

  private val accelerationSystem = SecondOrderSystem { _, position, outAcceleration ->
    val gOverL = parameters.gravityMPerS2 / parameters.lengthM
    outAcceleration[0] = -gOverL * sin(position[0])
  }

  /** Current simulation time in seconds. */
  val simulationTimeSeconds: Double
    get() = timeSeconds

  /** Current angle `θ` from the downward vertical in radians. */
  val currentAngleRad: Double
    get() = angleRad

  /** Current angular velocity `ω = dθ/dt` in rad/s. */
  val currentAngularVelocityRadPerS: Double
    get() = angularVelocityRadPerS

  /** Replaces [parameters] and resets the state to `t = 0`. */
  fun configure(newParameters: PendulumParameters) {
    parameters = newParameters
    reset()
  }

  /** Resets the simulation to `t = 0` and the configured initial conditions. */
  fun reset() {
    timeSeconds = 0.0
    angleRad = canonicalizeZero(parameters.initialAngleRad)
    angularVelocityRadPerS = canonicalizeZero(parameters.initialAngularVelocityRadPerS)
    cachedPeriodEstimate = computePeriodEstimate(parameters)
    initialEnergyJ = computeEnergy(parameters, angleRad, angularVelocityRadPerS).totalJ
  }

  /**
   * Advances the nonlinear pendulum state by [dtSeconds] using substepped Velocity Verlet.
   *
   * Returns `false` without mutating state if [dtSeconds] is non-finite, `<= 0`, or if the
   * symplectic solver reports an error or non-finite output.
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
      angularFrequency = parameters.smallAngleOmegaRadPerS,
      method = SymplecticMethod.VELOCITY_VERLET,
      config = config,
    )

    return when (result) {
      is AnalysisResult.Ok -> {
        val nextAngle = result.value.finalState.positionAt(0)
        val nextOmega = result.value.finalState.velocityAt(0)
        if (!nextAngle.isFinite() || !nextOmega.isFinite()) {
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

  /** Returns an immutable snapshot of the current nonlinear and small-angle SHM states. */
  fun snapshot(): PendulumSnapshot {
    val p = parameters
    val omega0 = p.smallAngleOmegaRadPerS
    val alpha = -(p.gravityMPerS2 / p.lengthM) * sin(angleRad)
    val energy = computeEnergy(p, angleRad, angularVelocityRadPerS)
    val tension = computeRodTensionN(p, angleRad, angularVelocityRadPerS)

    val phase = omega0 * timeSeconds
    val cosPhase = cos(phase)
    val sinPhase = sin(phase)
    val shmTheta = p.initialAngleRad * cosPhase + (p.initialAngularVelocityRadPerS / omega0) * sinPhase
    val shmOmega = -p.initialAngleRad * omega0 * sinPhase + p.initialAngularVelocityRadPerS * cosPhase

    return PendulumSnapshot(
      timeSeconds = timeSeconds,
      angleRad = angleRad,
      angularVelocityRadPerS = angularVelocityRadPerS,
      angularAccelerationRadPerS2 = canonicalizeZero(alpha),
      rodTensionN = canonicalizeZero(tension),
      energy = energy,
      initialTotalEnergyJ = initialEnergyJ,
      shmAngleRad = canonicalizeZero(shmTheta),
      shmAngularVelocityRadPerS = canonicalizeZero(shmOmega),
      smallAngleOmegaRadPerS = omega0,
      periodEstimate = cachedPeriodEstimate,
    )
  }

  companion object {
    /**
     * Maximum dimensionless phase advance `ω₀ · Δt_sub` per Velocity Verlet substep.
     * At `0.01`, a small-angle period uses ~628 substeps, yielding tight long-time energy bounds.
     */
    const val MAX_PHASE_ADVANCE_PER_SUBSTEP: Double = 0.01

    /** Safety cap on substeps per outer `step(dt)` call. */
    const val MAX_SUBSTEPS_PER_STEP: Int = 100_000

    private const val HALF_PI: Double = PI / 2.0
    private const val QUADRATURE_ABS_TOL: Double = 1e-12
    private const val QUADRATURE_REL_TOL: Double = 1e-12
    private const val QUADRATURE_MAX_DEPTH: Int = 20
    private const val QUADRATURE_MAX_EVALS: Int = 50_000

    /** Computes mechanical energy components for [parameters] at `(angleRad, angularVelocityRadPerS)`. */
    fun computeEnergy(
      parameters: PendulumParameters,
      angleRad: Double,
      angularVelocityRadPerS: Double,
    ): PendulumEnergy {
      val speed = parameters.lengthM * angularVelocityRadPerS
      val kinetic = 0.5 * parameters.massKg * speed * speed
      // Use 2·sin²(θ/2) = 1 − cos(θ) to avoid catastrophic cancellation at tiny angles.
      val halfSin = sin(0.5 * angleRad)
      val potential = parameters.massKg * parameters.gravityMPerS2 * parameters.lengthM * (2.0 * halfSin * halfSin)
      val total = kinetic + potential
      return PendulumEnergy(
        kineticJ = canonicalizeZero(kinetic),
        potentialJ = canonicalizeZero(potential),
        totalJ = canonicalizeZero(total),
      )
    }

    /**
     * Computes rigid-rod tension `T = m (g cos(θ) + L ω²)` in newtons.
     * Positive values indicate tension; negative values indicate compression in a rigid rod.
     */
    fun computeRodTensionN(
      parameters: PendulumParameters,
      angleRad: Double,
      angularVelocityRadPerS: Double,
    ): Double = parameters.massKg * (
      parameters.gravityMPerS2 * cos(angleRad) +
        parameters.lengthM * angularVelocityRadPerS * angularVelocityRadPerS
      )

    /**
     * Computes the small-angle period `T₀` and numerical elliptic-integral period estimate `T`
     * for [parameters] using [Quadrature.adaptiveSimpson].
     */
    fun computePeriodEstimate(parameters: PendulumParameters): PendulumPeriodEstimate {
      val t0 = parameters.smallAnglePeriodSeconds
      val sinHalf = sin(0.5 * parameters.initialAngleRad)
      val kSquared = sinHalf * sinHalf +
        (parameters.lengthM / (4.0 * parameters.gravityMPerS2)) *
        parameters.initialAngularVelocityRadPerS * parameters.initialAngularVelocityRadPerS

      if (!kSquared.isFinite() || kSquared < 0.0) {
        return PendulumPeriodEstimate(
          smallAnglePeriodSeconds = t0,
          nonlinearPeriodSeconds = null,
          periodRatio = null,
          periodDeviationPercent = null,
          ellipticModulusSquared = kSquared,
          status = PendulumPeriodStatus.QUADRATURE_FAILED,
          quadratureErrorBound = null,
          evaluationCount = 0,
        )
      }

      if (kSquared == 0.0) {
        return PendulumPeriodEstimate(
          smallAnglePeriodSeconds = t0,
          nonlinearPeriodSeconds = t0,
          periodRatio = 1.0,
          periodDeviationPercent = 0.0,
          ellipticModulusSquared = 0.0,
          status = PendulumPeriodStatus.SMALL_ANGLE_LIMIT,
          quadratureErrorBound = 0.0,
          evaluationCount = 0,
        )
      }

      val complementary = 1.0 - kSquared
      if (complementary <= 0.0) {
        return PendulumPeriodEstimate(
          smallAnglePeriodSeconds = t0,
          nonlinearPeriodSeconds = null,
          periodRatio = null,
          periodDeviationPercent = null,
          ellipticModulusSquared = kSquared,
          status = PendulumPeriodStatus.NON_LIBRATIONAL_ENERGY,
          quadratureErrorBound = null,
          evaluationCount = 0,
        )
      }

      // Evaluate K(k) = ∫₀^{π/2} dφ / √(cos²φ + (1 − k²) sin²φ)
      // Using cos²φ + (1 − k²) sin²φ preserves accuracy when k is close to 1.
      val integralResult = Quadrature.adaptiveSimpson(
        f = { phi ->
          val cosPhi = cos(phi)
          val sinPhi = sin(phi)
          1.0 / sqrt(cosPhi * cosPhi + complementary * sinPhi * sinPhi)
        },
        a = 0.0,
        b = HALF_PI,
        absTol = QUADRATURE_ABS_TOL,
        relTol = QUADRATURE_REL_TOL,
        maxDepth = QUADRATURE_MAX_DEPTH,
        maxEvaluations = QUADRATURE_MAX_EVALS,
      )

      return when (integralResult) {
        is QuadratureResult.Succeeded -> {
          val kIntegral = integralResult.value
          val period = 4.0 * sqrt(parameters.lengthM / parameters.gravityMPerS2) * kIntegral
          if (!period.isFinite() || period <= 0.0) {
            PendulumPeriodEstimate(
              smallAnglePeriodSeconds = t0,
              nonlinearPeriodSeconds = null,
              periodRatio = null,
              periodDeviationPercent = null,
              ellipticModulusSquared = kSquared,
              status = PendulumPeriodStatus.QUADRATURE_FAILED,
              quadratureErrorBound = null,
              evaluationCount = integralResult.evaluationCount,
            )
          } else {
            val ratio = period / t0
            val deviationPercent = (ratio - 1.0) * 100.0
            val errBound = when (val est = integralResult.errorEstimate) {
              is QuadratureErrorEstimate.AdaptiveHeuristic ->
                4.0 * sqrt(parameters.lengthM / parameters.gravityMPerS2) * est.value
              else -> null
            }
            PendulumPeriodEstimate(
              smallAnglePeriodSeconds = t0,
              nonlinearPeriodSeconds = period,
              periodRatio = ratio,
              periodDeviationPercent = deviationPercent,
              ellipticModulusSquared = kSquared,
              status = PendulumPeriodStatus.QUADRATURE_CONVERGED,
              quadratureErrorBound = errBound,
              evaluationCount = integralResult.evaluationCount,
            )
          }
        }
        is QuadratureResult.Failed -> PendulumPeriodEstimate(
          smallAnglePeriodSeconds = t0,
          nonlinearPeriodSeconds = null,
          periodRatio = null,
          periodDeviationPercent = null,
          ellipticModulusSquared = kSquared,
          status = PendulumPeriodStatus.QUADRATURE_FAILED,
          quadratureErrorBound = null,
          evaluationCount = 0,
        )
      }
    }

    private fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value
  }
}
