package com.example.physics.waves

import com.example.physics.FIXED_DT
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/** Relative tolerance around `ζ = 1.0` used to classify exact critical damping. */
const val CRITICAL_DAMPING_TOLERANCE = 1e-12

/** Classification of a linear viscous damped harmonic oscillator by damping ratio `ζ`. */
enum class DampingRegime(val label: String) {
  UNDERDAMPED("Underdamped"),
  CRITICALLY_DAMPED("Critically Damped"),
  OVERDAMPED("Overdamped"),
}

/**
 * Validated SI parameters for a 1D linearly damped harmonic oscillator.
 *
 * Governing equation: `m · d²x/dt² + b · dx/dt + k · x = 0`
 *
 * Reuses [ShmParameters] for `(mass, springConstant, initialDisplacement, initialVelocity)`
 * while additionally requiring `springConstant > 0` (leaving Stage 6B's `k = 0` support
 * in [ShmParameters] / [OscillationEngine] untouched).
 *
 * Units:
 * - [shmParameters]: `mass` (`kg > 0`), `springConstant` (`N/m > 0`), `x₀` (`m`), `v₀` (`m/s`).
 * - [dampingCoefficient]: viscous damping `b` (`N·s/m >= 0`).
 */
data class DampedOscillatorParameters(
  val shmParameters: ShmParameters,
  val dampingCoefficient: Double,
) {
  init {
    require(shmParameters.springConstant > 0.0) {
      "springConstant must be > 0 N/m for damped harmonic oscillator, got ${shmParameters.springConstant}"
    }
    require(dampingCoefficient.isFinite() && dampingCoefficient >= 0.0) {
      "dampingCoefficient must be finite and >= 0 N·s/m, got $dampingCoefficient"
    }
    val g = dampingCoefficient / (2.0 * shmParameters.mass)
    require(g.isFinite()) {
      "decay rate gamma = b / (2m) must be finite, got $g"
    }
    val w0 = shmParameters.omega0
    val z = g / w0
    require(z.isFinite()) {
      "damping ratio zeta must be finite, got $z"
    }
    val lMax = computeLambdaMax(g, w0, z)
    require(lMax.isFinite()) {
      "fastest decay rate lambdaMax must be finite, got $lMax"
    }
    val bV0Sq = dampingCoefficient * shmParameters.initialVelocity * shmParameters.initialVelocity
    require(bV0Sq.isFinite()) {
      "initial dissipation rate b * v0^2 must be finite"
    }
  }

  /** Mass `m` in kilograms (`kg`). */
  val mass: Double get() = shmParameters.mass

  /** Spring constant `k` in newtons per meter (`N/m`). */
  val springConstant: Double get() = shmParameters.springConstant

  /** Initial displacement `x₀` in meters (`m`). */
  val initialDisplacement: Double get() = shmParameters.initialDisplacement

  /** Initial velocity `v₀` in meters per second (`m/s`). */
  val initialVelocity: Double get() = shmParameters.initialVelocity

  /** Squared natural angular frequency `ω₀² = k / m` (`(rad/s)²`). */
  val omega0Squared: Double get() = shmParameters.omega0Squared

  /** Natural angular frequency `ω₀ = sqrt(k / m)` (`rad/s`). */
  val omega0: Double get() = shmParameters.omega0

  /** Natural frequency `f₀ = ω₀ / (2π)` (`Hz`). */
  val frequencyHz: Double get() = shmParameters.frequencyHz

  /** Undamped natural period `T₀ = 2π / ω₀` (`s`). */
  val periodSeconds: Double get() = shmParameters.periodSeconds

  /** Exponential decay rate `γ = b / (2m)` (`s⁻¹`). */
  val gamma: Double get() = dampingCoefficient / (2.0 * shmParameters.mass)

  /**
   * Dimensionless damping ratio `ζ = b / (2 sqrt(k m)) = γ / ω₀`.
   * Computed as `γ / ω₀` to avoid premature overflow/underflow of `k · m`.
   */
  val dampingRatio: Double get() = gamma / omega0

  /** Damping regime classification based on [dampingRatio] relative to [CRITICAL_DAMPING_TOLERANCE]. */
  val regime: DampingRegime
    get() = classifyRegime(dampingRatio)

  /**
   * Damped angular frequency `ω_d = ω₀ sqrt(1 - ζ²)` (`rad/s`) for underdamped motion.
   * Returns `0.0` for critically damped and overdamped regimes.
   */
  val dampedAngularFrequency: Double
    get() = if (dampingRatio < 1.0 - CRITICAL_DAMPING_TOLERANCE) {
      omega0 * sqrt(max(0.0, 1.0 - dampingRatio * dampingRatio))
    } else {
      0.0
    }

  /**
   * Conservative maximum decay rate `λ_max = γ + sqrt(max(0, γ² - ω₀²))` (`s⁻¹`).
   * Used alongside `ω₀` to enforce numerical stability in stiff overdamped regimes.
   */
  val lambdaMax: Double
    get() = computeLambdaMax(gamma, omega0, dampingRatio)

  /** Initial mechanical energy `E₀ = ½ m v₀² + ½ k x₀²` (`J`). */
  val initialTotalEnergy: Double get() = shmParameters.initialTotalEnergy

  companion object {
    internal fun classifyRegime(zeta: Double): DampingRegime = when {
      abs(zeta - 1.0) <= CRITICAL_DAMPING_TOLERANCE -> DampingRegime.CRITICALLY_DAMPED
      zeta < 1.0 -> DampingRegime.UNDERDAMPED
      else -> DampingRegime.OVERDAMPED
    }

    /** Overflow-safe evaluation of `γ + sqrt(max(0, γ² - ω₀²))`. */
    internal fun computeLambdaMax(gamma: Double, omega0: Double, zeta: Double): Double {
      if (zeta <= 1.0) return gamma
      val ratio = omega0 / gamma
      return gamma + gamma * sqrt(max(0.0, 1.0 - ratio * ratio))
    }
  }
}

/**
 * Immutable telemetry snapshot of [DampedOscillatorEngine] state in SI units.
 *
 * Mechanical energy ([mechanicalEnergy]) and accumulated dissipated energy ([dissipatedEnergy])
 * are tracked separately. [totalAccountedEnergy] equals `E(t) + E_dissipated(t)` and approximates
 * [initialTotalEnergy] (`E(0)`).
 */
data class DampedOscillatorSnapshot(
  val timeSeconds: Double,
  val stepCount: Long,
  val displacement: Double,
  val velocity: Double,
  val acceleration: Double,
  val mechanicalEnergy: ShmEnergy,
  val dissipatedEnergy: Double,
  val totalAccountedEnergy: Double,
  val initialTotalEnergy: Double,
  val energyBalanceError: Double,
  val relativeEnergyBalanceError: Double,
  val omega0: Double,
  val frequencyHz: Double,
  val gamma: Double,
  val dampingRatio: Double,
  val regime: DampingRegime,
  val dampedAngularFrequency: Double,
  val lambdaMax: Double,
  val lastSubsteps: Int,
  val derivativeEvaluationCount: Long,
)

/**
 * Pure, deterministic 1D linearly damped harmonic oscillator engine in SI units.
 *
 * Zero Android, AndroidX, or Compose dependencies.
 *
 * Governing equation:
 * `m · d²x/dt² + b · dx/dt + k · x = 0`
 *
 * Integrates `(x, v, E_dissipated)` simultaneously using classical four-stage RK4 with zero
 * heap allocations inside the integration loop and no extra derivative evaluation passes:
 * - `dx/dt = v`
 * - `dv/dt = -(k / m) · x - (b / m) · v`
 * - `dE_dissipated/dt = b · v²`
 *
 * Stability substepping enforces `max(ω₀, λ_max) · dtSub ≤ maxPhaseStep` (default `0.1`)
 * within [maxInternalSubsteps] (default [MAX_INTERNAL_SUBSTEPS] = `256`). Any invalid step,
 * step requiring more than [maxInternalSubsteps], or step producing a non-finite intermediate
 * value returns `false` without mutating simulation state.
 */
class DampedOscillatorEngine(
  val parameters: DampedOscillatorParameters,
  val maxPhaseStep: Double = MAX_OSCILLATION_PHASE_STEP,
  val maxInternalSubsteps: Int = MAX_INTERNAL_SUBSTEPS,
) {
  init {
    require(maxPhaseStep.isFinite() && maxPhaseStep > 0.0) {
      "maxPhaseStep must be finite and > 0, got $maxPhaseStep"
    }
    require(maxInternalSubsteps >= 1) {
      "maxInternalSubsteps must be >= 1, got $maxInternalSubsteps"
    }
  }

  /** Precomputed `ω₀² = k / m` (`(rad/s)²`). */
  val omega0Squared: Double = parameters.omega0Squared

  /** Precomputed natural angular frequency `ω₀ = sqrt(k / m)` (`rad/s`). */
  val omega0: Double = parameters.omega0

  /** Precomputed natural frequency `f₀ = ω₀ / (2π)` (`Hz`). */
  val frequencyHz: Double = parameters.frequencyHz

  /** Precomputed undamped natural period `T₀ = 2π / ω₀` (`s`). */
  val periodSeconds: Double = parameters.periodSeconds

  /** Precomputed decay rate `γ = b / (2m)` (`s⁻¹`). */
  val gamma: Double = parameters.gamma

  /** Precomputed `2γ = b / m` (`s⁻¹`) used in acceleration evaluation. */
  private val twoGamma: Double = parameters.dampingCoefficient / parameters.mass

  /** Precomputed damping ratio `ζ = b / (2 sqrt(k m)) = γ / ω₀`. */
  val dampingRatio: Double = parameters.dampingRatio

  /** Precomputed damping regime classification. */
  val regime: DampingRegime = parameters.regime

  /** Precomputed damped angular frequency `ω_d` (`rad/s`); `0.0` when `ζ >= 1`. */
  val dampedAngularFrequency: Double = parameters.dampedAngularFrequency

  /** Precomputed conservative fastest decay rate `λ_max` (`s⁻¹`). */
  val lambdaMax: Double = parameters.lambdaMax

  /** Conservative rate governing timestep substepping: `max(ω₀, λ_max)`. */
  val stabilityRate: Double = max(omega0, lambdaMax)

  /** Precomputed initial mechanical energy `E(0)` (`J`). */
  val initialTotalEnergy: Double = parameters.initialTotalEnergy

  /** Current displacement relative to equilibrium (`m`). */
  var displacement: Double = parameters.initialDisplacement
    private set

  /** Current velocity (`m/s`). */
  var velocity: Double = parameters.initialVelocity
    private set

  /** Accumulated simulation time (`s`). */
  var simulationTime: Double = 0.0
    private set

  /** Accumulated dissipated energy `∫₀ᵗ b v² dt` (`J`), integrated by the same RK4 stages. */
  var dissipatedEnergy: Double = 0.0
    private set

  /** Number of accepted outer [step] calls since initialization or [reset]. */
  var stepCount: Long = 0L
    private set

  /** Number of internal substeps executed on the most recently accepted [step]. */
  var lastSubsteps: Int = 0
    private set

  /** Total RK4 derivative evaluations performed since initialization or [resetDerivativeCounter]. */
  var derivativeEvaluationCount: Long = 0L
    private set

  /** Restores state, time, dissipated energy, and counters to initial conditions. */
  fun reset() {
    displacement = parameters.initialDisplacement
    velocity = parameters.initialVelocity
    simulationTime = 0.0
    dissipatedEnergy = 0.0
    stepCount = 0L
    lastSubsteps = 0
    derivativeEvaluationCount = 0L
  }

  /** Resets the RK4 derivative evaluation counter without altering physical state. */
  fun resetDerivativeCounter() {
    derivativeEvaluationCount = 0L
  }

  /** Instantaneous acceleration `a(x, v) = -(k / m) · x - (b / m) · v` (`m/s²`). */
  fun accelerationAt(x: Double = displacement, v: Double = velocity): Double =
    -omega0Squared * x - twoGamma * v

  /** Instantaneous kinetic energy `½ m v²` (`J`). */
  fun kineticEnergy(): Double = 0.5 * parameters.mass * velocity * velocity

  /** Instantaneous elastic potential energy `½ k x²` (`J`). */
  fun potentialEnergy(): Double = 0.5 * parameters.springConstant * displacement * displacement

  /** Instantaneous mechanical energy `E = E_K + E_P` (`J`), excluding dissipated energy. */
  fun mechanicalEnergy(): ShmEnergy {
    val ke = kineticEnergy()
    val pe = potentialEnergy()
    return ShmEnergy(
      kineticEnergy = ke,
      potentialEnergy = pe,
      totalEnergy = ke + pe,
    )
  }

  /**
   * Closed-form analytical reference solution `(t, x(t), v(t))` across all three damping regimes.
   *
   * Numerical stability near critical damping (`ζ ≈ 1`):
   * - Uses normalized `sin(u)/u` and `sinh(u)/u` series forms when `|u| < 1e-4` to eliminate
   *   division by vanishing `ω_d` or `β = sqrt(γ² - ω₀²)`.
   * - For overdamped motion at large `β t` (`u > 10`), switches to direct characteristic roots
   *   `r₂ = -γ - β`, `r₁ = ω₀² / r₂` (rationalized to prevent cancellation when `γ ≫ ω₀`),
   *   so `exp(r₁ t)` and `exp(r₂ t)` remain strictly in `(0, 1]` for all `t >= 0` without overflow.
   */
  fun analyticalStateAt(tSeconds: Double): ShmPhaseState {
    require(tSeconds.isFinite()) { "tSeconds must be finite, got $tSeconds" }
    val x0 = parameters.initialDisplacement
    val v0 = parameters.initialVelocity
    val c2 = v0 + gamma * x0
    val vLinearCoeff = gamma * v0 + omega0Squared * x0

    return when (regime) {
      DampingRegime.UNDERDAMPED -> {
        val omegaD = dampedAngularFrequency
        val u = omegaD * tSeconds
        val env = exp(-gamma * tSeconds)
        val cosU = cos(u)
        val tSincU = if (abs(u) < SMALL_ANGLE_THRESHOLD) {
          tSeconds * sincSeries(u)
        } else {
          sin(u) / omegaD
        }
        ShmPhaseState(
          timeSeconds = tSeconds,
          displacement = env * (x0 * cosU + c2 * tSincU),
          velocity = env * (v0 * cosU - vLinearCoeff * tSincU),
        )
      }

      DampingRegime.CRITICALLY_DAMPED -> {
        val env = exp(-omega0 * tSeconds)
        ShmPhaseState(
          timeSeconds = tSeconds,
          displacement = env * (x0 + (v0 + omega0 * x0) * tSeconds),
          velocity = env * (v0 - (omega0 * v0 + omega0Squared * x0) * tSeconds),
        )
      }

      DampingRegime.OVERDAMPED -> {
        val ratio = omega0 / gamma
        val beta = gamma * sqrt(max(0.0, 1.0 - ratio * ratio))
        val u = beta * tSeconds
        if (abs(u) <= OVERDAMPED_HYPERBOLIC_LIMIT) {
          val env = exp(-gamma * tSeconds)
          val coshU = cosh(u)
          val tSinhcU = if (abs(u) < SMALL_ANGLE_THRESHOLD) {
            tSeconds * sinhcSeries(u)
          } else {
            sinh(u) / beta
          }
          ShmPhaseState(
            timeSeconds = tSeconds,
            displacement = env * (x0 * coshU + c2 * tSinhcU),
            velocity = env * (v0 * coshU - vLinearCoeff * tSinhcU),
          )
        } else {
          // Real characteristic roots r2 = -gamma - beta, rationalized r1 = -omega0^2 / (gamma + beta).
          val r2 = -gamma - beta
          val r1 = omega0Squared / r2
          val invRootSpan = 1.0 / (2.0 * beta)
          val a1 = (v0 - r2 * x0) * invRootSpan
          val a2 = (r1 * x0 - v0) * invRootSpan
          val e1 = exp(r1 * tSeconds)
          val e2 = exp(r2 * tSeconds)
          ShmPhaseState(
            timeSeconds = tSeconds,
            displacement = a1 * e1 + a2 * e2,
            velocity = a1 * r1 * e1 + a2 * r2 * e2,
          )
        }
      }
    }
  }

  /** Returns an immutable telemetry snapshot distinguishing mechanical and dissipated energy. */
  fun snapshot(): DampedOscillatorSnapshot {
    val mech = mechanicalEnergy()
    val accounted = mech.totalEnergy + dissipatedEnergy
    val balanceErr = accounted - initialTotalEnergy
    val relBalanceErr = if (initialTotalEnergy > 0.0) balanceErr / initialTotalEnergy else 0.0
    return DampedOscillatorSnapshot(
      timeSeconds = simulationTime,
      stepCount = stepCount,
      displacement = displacement,
      velocity = velocity,
      acceleration = accelerationAt(displacement, velocity),
      mechanicalEnergy = mech,
      dissipatedEnergy = dissipatedEnergy,
      totalAccountedEnergy = accounted,
      initialTotalEnergy = initialTotalEnergy,
      energyBalanceError = balanceErr,
      relativeEnergyBalanceError = relBalanceErr,
      omega0 = omega0,
      frequencyHz = frequencyHz,
      gamma = gamma,
      dampingRatio = dampingRatio,
      regime = regime,
      dampedAngularFrequency = dampedAngularFrequency,
      lambdaMax = lambdaMax,
      lastSubsteps = lastSubsteps,
      derivativeEvaluationCount = derivativeEvaluationCount,
    )
  }

  /**
   * Advances `(displacement, velocity, dissipatedEnergy)` atomically by outer timestep [dt] (`s`)
   * using classical 4-stage RK4 with zero allocations inside the substep loop.
   *
   * Enforces `max(ω₀, λ_max) · dtSub ≤ maxPhaseStep` within [maxInternalSubsteps].
   * Returns `false` and leaves all engine state untouched if [dt] is invalid, if the stability
   * limit requires more than [maxInternalSubsteps], or if any intermediate value is non-finite.
   */
  fun step(dt: Double = FIXED_DT): Boolean {
    if (!dt.isFinite() || dt <= 0.0) return false
    if (!omega0Squared.isFinite() || !twoGamma.isFinite() || !stabilityRate.isFinite()) return false

    val stabilityAdvance = stabilityRate * dt
    if (!stabilityAdvance.isFinite()) return false

    var substeps = if (stabilityAdvance > maxPhaseStep) {
      val needed = ceil(stabilityAdvance / maxPhaseStep)
      if (!needed.isFinite() || needed > maxInternalSubsteps.toDouble()) {
        return false
      }
      needed.toInt().coerceAtLeast(1)
    } else {
      1
    }

    // Guard against 1-ULP IEEE-754 rounding pushing stabilityRate * (dt / substeps) above maxPhaseStep.
    while (stabilityRate * (dt / substeps) > maxPhaseStep) {
      if (substeps >= maxInternalSubsteps) return false
      substeps++
    }

    val dtSub = dt / substeps
    val halfDt = 0.5 * dtSub
    val sixthDt = dtSub / 6.0
    val negOmega0Sq = -omega0Squared
    val negTwoGamma = -twoGamma
    val b = parameters.dampingCoefficient

    var workX = displacement
    var workV = velocity
    var workDiss = dissipatedEnergy
    var workDerivEvals = 0L

    for (i in 0 until substeps) {
      // Stage 1
      val k1x = workV
      val k1v = negOmega0Sq * workX + negTwoGamma * workV
      val k1d = b * workV * workV
      workDerivEvals++

      // Stage 2
      val x2 = workX + halfDt * k1x
      val v2 = workV + halfDt * k1v
      val k2x = v2
      val k2v = negOmega0Sq * x2 + negTwoGamma * v2
      val k2d = b * v2 * v2
      workDerivEvals++

      // Stage 3
      val x3 = workX + halfDt * k2x
      val v3 = workV + halfDt * k2v
      val k3x = v3
      val k3v = negOmega0Sq * x3 + negTwoGamma * v3
      val k3d = b * v3 * v3
      workDerivEvals++

      // Stage 4
      val x4 = workX + dtSub * k3x
      val v4 = workV + dtSub * k3v
      val k4x = v4
      val k4v = negOmega0Sq * x4 + negTwoGamma * v4
      val k4d = b * v4 * v4
      workDerivEvals++

      val xNext = workX + sixthDt * (k1x + 2.0 * k2x + 2.0 * k3x + k4x)
      val vNext = workV + sixthDt * (k1v + 2.0 * k2v + 2.0 * k3v + k4v)
      val dissNext = workDiss + sixthDt * (k1d + 2.0 * k2d + 2.0 * k3d + k4d)

      if (!xNext.isFinite() || !vNext.isFinite() || !dissNext.isFinite() ||
        !k1v.isFinite() || !k2v.isFinite() || !k3v.isFinite() || !k4v.isFinite() ||
        !k1d.isFinite() || !k2d.isFinite() || !k3d.isFinite() || !k4d.isFinite()
      ) {
        return false
      }

      workX = xNext
      workV = vNext
      workDiss = dissNext
    }

    val nextTime = simulationTime + dt
    val nextKe = 0.5 * parameters.mass * workV * workV
    val nextPe = 0.5 * parameters.springConstant * workX * workX
    val nextMechTotal = nextKe + nextPe
    val nextAccounted = nextMechTotal + workDiss
    if (!nextTime.isFinite() || !nextKe.isFinite() || !nextPe.isFinite() ||
      !nextMechTotal.isFinite() || !nextAccounted.isFinite()
    ) {
      return false
    }

    // Commit atomically only after every substep and energy post-condition succeeds.
    displacement = workX
    velocity = workV
    dissipatedEnergy = workDiss
    simulationTime = nextTime
    stepCount++
    lastSubsteps = substeps
    derivativeEvaluationCount += workDerivEvals
    return true
  }

  private fun sincSeries(u: Double): Double {
    val u2 = u * u
    return 1.0 - u2 / 6.0 + (u2 * u2) / 120.0 - (u2 * u2 * u2) / 5040.0
  }

  private fun sinhcSeries(u: Double): Double {
    val u2 = u * u
    return 1.0 + u2 / 6.0 + (u2 * u2) / 120.0 + (u2 * u2 * u2) / 5040.0
  }

  companion object {
    private const val SMALL_ANGLE_THRESHOLD = 1e-4
    private const val OVERDAMPED_HYPERBOLIC_LIMIT = 10.0
  }
}
