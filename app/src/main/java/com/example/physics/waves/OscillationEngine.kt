package com.example.physics.waves

import com.example.physics.FIXED_DT
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure, deterministic 1D undamped Simple Harmonic Motion (SHM) engine in SI units.
 *
 * Zero Android, AndroidX, or Compose dependencies.
 *
 * Governing equation:
 * `m · d²x/dt² = -k · x`
 *
 * Conventions:
 * - Equilibrium is at `x = 0 m`.
 * - Restoring acceleration is `a(x) = -(k / m) · x = -ω₀² · x`.
 * - Phase stability limiter enforces `ω₀ · dtSub ≤ maxPhaseStep` (default `0.1 rad`)
 *   within [maxInternalSubsteps] (default [MAX_INTERNAL_SUBSTEPS] = `256`).
 * - If a requested step is invalid or cannot satisfy the phase limit within [maxInternalSubsteps],
 *   or if any intermediate stage produces non-finite values, [step] returns `false` without
 *   modifying any simulation state.
 */
class OscillationEngine(
  val parameters: ShmParameters,
  var integratorType: OscillatorIntegratorType = OscillatorIntegratorType.VELOCITY_VERLET,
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

  /** Precomputed natural angular frequency squared `ω₀² = k / m` (`(rad/s)²`). */
  val omega0Squared: Double = parameters.springConstant / parameters.mass

  /** Precomputed natural angular frequency `ω₀ = sqrt(k / m)` (`rad/s`). */
  val omega0: Double = sqrt(omega0Squared)

  /** Precomputed natural frequency `f₀ = ω₀ / (2π)` (`Hz`). */
  val frequencyHz: Double = omega0 / (2.0 * PI)

  /**
   * Precomputed period `T = 2π / ω₀` (`s`).
   * Equal to [Double.POSITIVE_INFINITY] when `k = 0`.
   */
  val periodSeconds: Double = if (omega0 > 0.0) (2.0 * PI) / omega0 else Double.POSITIVE_INFINITY

  /** Precomputed initial total mechanical energy `E₀ = ½ m v₀² + ½ k x₀²` (`J`). */
  val initialTotalEnergy: Double = parameters.initialTotalEnergy

  /** Current displacement from equilibrium in meters (`m`). */
  var displacement: Double = parameters.initialDisplacement
    private set

  /** Current velocity in meters per second (`m/s`). */
  var velocity: Double = parameters.initialVelocity
    private set

  /** Accumulated simulation time in seconds (`s`). */
  var simulationTime: Double = 0.0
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

  /** Restores displacement, velocity, time, and step counters to the original initial conditions. */
  fun reset() {
    displacement = parameters.initialDisplacement
    velocity = parameters.initialVelocity
    simulationTime = 0.0
    stepCount = 0L
    lastSubsteps = 0
    derivativeEvaluationCount = 0L
  }

  /** Resets the RK4 derivative evaluation instrumentation counter without touching physical state. */
  fun resetDerivativeCounter() {
    derivativeEvaluationCount = 0L
  }

  /** Instantaneous restoring acceleration `a(x) = -(k / m) · x` (`m/s²`). */
  fun accelerationAt(x: Double = displacement): Double = -omega0Squared * x

  /** Instantaneous kinetic energy `½ m v²` (`J`). */
  fun kineticEnergy(): Double = 0.5 * parameters.mass * velocity * velocity

  /** Instantaneous elastic potential energy `½ k x²` (`J`). */
  fun potentialEnergy(): Double = 0.5 * parameters.springConstant * displacement * displacement

  /** Instantaneous mechanical energy breakdown (`J`). */
  fun energy(): ShmEnergy {
    val ke = kineticEnergy()
    val pe = potentialEnergy()
    return ShmEnergy(
      kineticEnergy = ke,
      potentialEnergy = pe,
      totalEnergy = ke + pe,
    )
  }

  /**
   * Closed-form analytical reference solution at time [tSeconds] (`s`).
   *
   * - For `ω₀ > 0`:
   *   `x(t) = x₀ cos(ω₀ t) + (v₀ / ω₀) sin(ω₀ t)`
   *   `v(t) = -x₀ ω₀ sin(ω₀ t) + v₀ cos(ω₀ t)`
   * - For `ω₀ == 0` (`k == 0`):
   *   `x(t) = x₀ + v₀ t`, `v(t) = v₀`
   */
  fun analyticalStateAt(tSeconds: Double): ShmPhaseState {
    require(tSeconds.isFinite()) { "tSeconds must be finite, got $tSeconds" }
    val x0 = parameters.initialDisplacement
    val v0 = parameters.initialVelocity
    if (omega0 == 0.0) {
      return ShmPhaseState(
        timeSeconds = tSeconds,
        displacement = x0 + v0 * tSeconds,
        velocity = v0,
      )
    }
    val phase = omega0 * tSeconds
    val cosPhase = cos(phase)
    val sinPhase = sin(phase)
    return ShmPhaseState(
      timeSeconds = tSeconds,
      displacement = x0 * cosPhase + (v0 / omega0) * sinPhase,
      velocity = -x0 * omega0 * sinPhase + v0 * cosPhase,
    )
  }

  /** Returns an immutable snapshot of the current simulation state and energy telemetry. */
  fun snapshot(): ShmSnapshot {
    val currentEnergy = energy()
    val drift = currentEnergy.totalEnergy - initialTotalEnergy
    val relDrift = if (initialTotalEnergy > 0.0) drift / initialTotalEnergy else 0.0
    return ShmSnapshot(
      timeSeconds = simulationTime,
      stepCount = stepCount,
      displacement = displacement,
      velocity = velocity,
      acceleration = accelerationAt(displacement),
      energy = currentEnergy,
      initialTotalEnergy = initialTotalEnergy,
      energyDrift = drift,
      relativeEnergyDrift = relDrift,
      omega0 = omega0,
      frequencyHz = frequencyHz,
      periodSeconds = periodSeconds,
      integrator = integratorType,
      lastSubsteps = lastSubsteps,
      derivativeEvaluationCount = derivativeEvaluationCount,
    )
  }

  /**
   * Advances simulation state atomically by outer timestep [dt] seconds.
   *
   * Enforces `ω₀ · dtSub ≤ maxPhaseStep` using up to [maxInternalSubsteps] equal internal substeps.
   * If [dt] is non-finite or non-positive, if the phase limit cannot be met within
   * [maxInternalSubsteps], or if any intermediate computation produces a non-finite value,
   * returns `false` and leaves all engine state completely unchanged.
   */
  fun step(dt: Double = FIXED_DT): Boolean {
    if (!dt.isFinite() || dt <= 0.0) return false
    if (!omega0.isFinite() || !omega0Squared.isFinite()) return false

    val phaseAdvance = omega0 * dt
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

    // Guard against 1-ULP IEEE-754 rounding pushing omega0 * (dt / substeps) above maxPhaseStep.
    while (omega0 * (dt / substeps) > maxPhaseStep) {
      if (substeps >= maxInternalSubsteps) return false
      substeps++
    }

    val dtSub = dt / substeps
    val halfDt = 0.5 * dtSub
    val halfDtSq = 0.5 * dtSub * dtSub
    val sixthDt = dtSub / 6.0
    val negOmega0Sq = -omega0Squared

    var workX = displacement
    var workV = velocity
    var workDerivEvals = 0L

    when (integratorType) {
      OscillatorIntegratorType.VELOCITY_VERLET -> {
        for (i in 0 until substeps) {
          val a0 = negOmega0Sq * workX
          val xNext = workX + workV * dtSub + a0 * halfDtSq
          val a1 = negOmega0Sq * xNext
          val vNext = workV + halfDt * (a0 + a1)
          if (!xNext.isFinite() || !vNext.isFinite() || !a0.isFinite() || !a1.isFinite()) {
            return false
          }
          workX = xNext
          workV = vNext
        }
      }

      OscillatorIntegratorType.RK4 -> {
        for (i in 0 until substeps) {
          // Stage 1
          val k1x = workV
          val k1v = negOmega0Sq * workX
          workDerivEvals++

          // Stage 2
          val x2 = workX + halfDt * k1x
          val v2 = workV + halfDt * k1v
          val k2x = v2
          val k2v = negOmega0Sq * x2
          workDerivEvals++

          // Stage 3
          val x3 = workX + halfDt * k2x
          val v3 = workV + halfDt * k2v
          val k3x = v3
          val k3v = negOmega0Sq * x3
          workDerivEvals++

          // Stage 4
          val x4 = workX + dtSub * k3x
          val v4 = workV + dtSub * k3v
          val k4x = v4
          val k4v = negOmega0Sq * x4
          workDerivEvals++

          val xNext = workX + sixthDt * (k1x + 2.0 * k2x + 2.0 * k3x + k4x)
          val vNext = workV + sixthDt * (k1v + 2.0 * k2v + 2.0 * k3v + k4v)
          if (!xNext.isFinite() || !vNext.isFinite() ||
            !k1v.isFinite() || !k2v.isFinite() || !k3v.isFinite() || !k4v.isFinite()
          ) {
            return false
          }
          workX = xNext
          workV = vNext
        }
      }
    }

    val nextTime = simulationTime + dt
    val nextKe = 0.5 * parameters.mass * workV * workV
    val nextPe = 0.5 * parameters.springConstant * workX * workX
    if (!nextTime.isFinite() || !nextKe.isFinite() || !nextPe.isFinite() || !(nextKe + nextPe).isFinite()) {
      return false
    }

    // Commit atomically only after every substep and post-condition passes.
    displacement = workX
    velocity = workV
    simulationTime = nextTime
    stepCount++
    lastSubsteps = substeps
    derivativeEvaluationCount += workDerivEvals
    return true
  }
}
