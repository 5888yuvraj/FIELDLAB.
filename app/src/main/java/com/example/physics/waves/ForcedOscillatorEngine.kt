package com.example.physics.waves

import com.example.physics.FIXED_DT
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** Relative tolerance used to detect exact undamped resonance `|k - mω²| ≤ tol · k`. */
const val UNDAMPED_RESONANCE_TOLERANCE = 1e-12

/**
 * Validated periodic harmonic driving force `F(t) = F₀ cos(ωt + φ)` in SI units.
 *
 * Units:
 * - [amplitude]: force amplitude `F₀` in newtons (`N`), must be finite and `>= 0`.
 * - [angularFrequency]: driving angular frequency `ω` in `rad/s`, must be finite and `>= 0`.
 * - [phaseRadians]: initial phase `φ` in radians (`rad`), must be finite.
 */
data class PeriodicDrivingForce(
  val amplitude: Double,
  val angularFrequency: Double,
  val phaseRadians: Double = 0.0,
) {
  init {
    require(amplitude.isFinite() && amplitude >= 0.0) {
      "amplitude F0 must be finite and >= 0 N, got $amplitude"
    }
    require(angularFrequency.isFinite() && angularFrequency >= 0.0) {
      "angularFrequency omega must be finite and >= 0 rad/s, got $angularFrequency"
    }
    require(phaseRadians.isFinite()) {
      "phaseRadians phi must be finite (rad), got $phaseRadians"
    }
  }

  /** Evaluates `F(t) = F₀ cos(ωt + φ)` in newtons (`N`) at simulation time [tSeconds] (`s`). */
  fun forceAt(tSeconds: Double): Double {
    if (amplitude == 0.0) return 0.0
    return amplitude * cos(angularFrequency * tSeconds + phaseRadians)
  }
}

/**
 * Validated SI parameters for an externally driven linear harmonic oscillator:
 * `m · d²x/dt² + b · dx/dt + k · x = F₀ cos(ωt + φ)`
 *
 * Reuses [DampedOscillatorParameters] without modifying Stage 6B or Stage 6C models.
 */
data class ForcedOscillatorParameters(
  val dampedParameters: DampedOscillatorParameters,
  val drivingForce: PeriodicDrivingForce,
) {
  init {
    val forceOverMass = drivingForce.amplitude / dampedParameters.mass
    require(forceOverMass.isFinite()) {
      "F0 / m must be finite, got $forceOverMass"
    }
    val mOmegaSq = dampedParameters.mass * drivingForce.angularFrequency * drivingForce.angularFrequency
    require(mOmegaSq.isFinite()) {
      "m * omega^2 must be finite, got $mOmegaSq"
    }
    val bOmega = dampedParameters.dampingCoefficient * drivingForce.angularFrequency
    require(bOmega.isFinite()) {
      "b * omega must be finite, got $bOmega"
    }
    val initPower = drivingForce.amplitude * abs(dampedParameters.initialVelocity)
    require(initPower.isFinite()) {
      "initial driving power bound F0 * |v0| must be finite"
    }
  }

  /** Conservative stability rate accounting for `ω₀`, `λ_max`, and driving frequency `ω`. */
  val stabilityRate: Double
    get() = max(
      dampedParameters.omega0,
      max(dampedParameters.lambdaMax, drivingForce.angularFrequency),
    )

  /**
   * Computes the theoretical steady-state response descriptor.
   *
   * - For `F₀ = 0`: bounded zero-amplitude response.
   * - For undamped exact resonance (`b = 0` and `|k - mω²| ≤ tol · k`, `F₀ > 0`) or
   *   denominator overflow: explicit [SteadyStateResponse.UnboundedResonance] (never `Infinity`/`NaN`).
   * - Otherwise: [SteadyStateResponse.Bounded] with `A = F₀ / hypot(k - mω², bω)` and
   *   `δ = atan2(bω, k - mω²)`.
   */
  fun steadyStateResponse(): SteadyStateResponse {
    val f0 = drivingForce.amplitude
    if (f0 == 0.0) {
      return SteadyStateResponse.Bounded(amplitude = 0.0, phaseLagRadians = 0.0)
    }

    val k = dampedParameters.springConstant
    val m = dampedParameters.mass
    val b = dampedParameters.dampingCoefficient
    val omega = drivingForce.angularFrequency

    val realPart = k - m * omega * omega
    val imagPart = b * omega

    if (b == 0.0 && abs(realPart) <= UNDAMPED_RESONANCE_TOLERANCE * k) {
      return SteadyStateResponse.UnboundedResonance(
        "Undamped oscillator driven at natural frequency has no finite steady-state amplitude."
      )
    }

    val denom = hypot(realPart, imagPart)
    if (!denom.isFinite() || denom <= 0.0) {
      return SteadyStateResponse.UnboundedResonance(
        "Steady-state denominator is non-finite or zero."
      )
    }

    val amp = f0 / denom
    if (!amp.isFinite()) {
      return SteadyStateResponse.UnboundedResonance(
        "Steady-state amplitude overflows finite Double precision."
      )
    }

    val delta = atan2(imagPart, realPart)
    return SteadyStateResponse.Bounded(amplitude = amp, phaseLagRadians = delta)
  }
}

/**
 * Closed-form steady-state harmonic response descriptor.
 * Represents undamped exact resonance explicitly instead of returning `Infinity` or `NaN`.
 */
sealed interface SteadyStateResponse {
  /** Bounded steady-state motion `x_ss(t) = A cos(ωt + φ - δ)`. */
  data class Bounded(
    val amplitude: Double,
    val phaseLagRadians: Double,
  ) : SteadyStateResponse {
    /** Evaluates `(t, x_ss(t), v_ss(t))` in SI units (`s`, `m`, `m/s`). */
    fun stateAt(tSeconds: Double, drivingForce: PeriodicDrivingForce): ShmPhaseState {
      require(tSeconds.isFinite()) { "tSeconds must be finite, got $tSeconds" }
      if (amplitude == 0.0) {
        return ShmPhaseState(timeSeconds = tSeconds, displacement = 0.0, velocity = 0.0)
      }
      val angle = drivingForce.angularFrequency * tSeconds + drivingForce.phaseRadians - phaseLagRadians
      return ShmPhaseState(
        timeSeconds = tSeconds,
        displacement = amplitude * cos(angle),
        velocity = -amplitude * drivingForce.angularFrequency * sin(angle),
      )
    }
  }

  /** Explicit representation when no finite bounded steady-state solution exists. */
  data class UnboundedResonance(
    val reason: String,
  ) : SteadyStateResponse
}

/**
 * Immutable telemetry snapshot distinguishing actual integrated motion, theoretical
 * steady-state motion, transient component, mechanical energy, driving work, and dissipation.
 */
data class ForcedOscillatorSnapshot(
  val timeSeconds: Double,
  val stepCount: Long,
  val displacement: Double,
  val velocity: Double,
  val acceleration: Double,
  val drivingForce: Double,
  val mechanicalEnergy: ShmEnergy,
  val drivingWork: Double,
  val dissipatedEnergy: Double,
  val initialTotalEnergy: Double,
  val energyBalanceError: Double,
  val relativeEnergyBalanceError: Double,
  val steadyStateResponse: SteadyStateResponse,
  val steadyState: ShmPhaseState?,
  val transientState: ShmPhaseState?,
  val omega0: Double,
  val drivingAngularFrequency: Double,
  val dampingRatio: Double,
  val regime: DampingRegime,
  val stabilityRate: Double,
  val lastSubsteps: Int,
  val derivativeEvaluationCount: Long,
)

/**
 * Pure, deterministic 1D forced harmonic oscillator engine in SI units.
 *
 * Zero Android, AndroidX, or Compose dependencies.
 *
 * Governing equation:
 * `m · d²x/dt² + b · dx/dt + k · x = F₀ cos(ωt + φ)`
 *
 * Integrates `(x, v, W_drive, E_diss)` simultaneously with classical 4-stage RK4 using zero
 * allocations inside the substep loop and no extra derivative passes:
 * - `dx/dt = v`
 * - `dv/dt = (F₀ cos(ωt + φ) - b·v - k·x) / m`
 * - `dW_drive/dt = F(t) · v`
 * - `dE_diss/dt = b · v²`
 *
 * Substepping enforces `max(ω₀, λ_max, ω) · dtSub ≤ maxPhaseStep` (default `0.1 rad`)
 * within [maxInternalSubsteps] (default [MAX_INTERNAL_SUBSTEPS] = `256`). Invalid or
 * rejected steps return `false` without mutating any simulation state.
 */
class ForcedOscillatorEngine(
  val parameters: ForcedOscillatorParameters,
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

  private val damped = parameters.dampedParameters
  private val drive = parameters.drivingForce
  private val invMass: Double = 1.0 / damped.mass
  private val negKOverM: Double = -damped.omega0Squared
  private val negBOverM: Double = -(damped.dampingCoefficient / damped.mass)

  /** Precomputed natural angular frequency `ω₀ = sqrt(k / m)` (`rad/s`). */
  val omega0: Double = damped.omega0

  /** Precomputed damping ratio `ζ = b / (2 sqrt(k m))`. */
  val dampingRatio: Double = damped.dampingRatio

  /** Precomputed damping regime classification. */
  val regime: DampingRegime = damped.regime

  /** Precomputed conservative stability rate `max(ω₀, λ_max, ω)`. */
  val stabilityRate: Double = parameters.stabilityRate

  /** Precomputed theoretical steady-state response descriptor. */
  val steadyStateResponse: SteadyStateResponse = parameters.steadyStateResponse()

  /** Precomputed initial mechanical energy `E(0)` (`J`). */
  val initialTotalEnergy: Double = damped.initialTotalEnergy

  /** Current displacement `x(t)` (`m`). */
  var displacement: Double = damped.initialDisplacement
    private set

  /** Current velocity `v(t)` (`m/s`). */
  var velocity: Double = damped.initialVelocity
    private set

  /** Accumulated simulation time `t` (`s`). */
  var simulationTime: Double = 0.0
    private set

  /** Accumulated driving work `W_drive = ∫ F(t) v(t) dt` (`J`). */
  var drivingWork: Double = 0.0
    private set

  /** Accumulated viscous dissipation `E_diss = ∫ b v(t)² dt` (`J`). */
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

  /** Restores state, time, energy integrals, and counters to initial conditions. */
  fun reset() {
    displacement = damped.initialDisplacement
    velocity = damped.initialVelocity
    simulationTime = 0.0
    drivingWork = 0.0
    dissipatedEnergy = 0.0
    stepCount = 0L
    lastSubsteps = 0
    derivativeEvaluationCount = 0L
  }

  /** Resets the RK4 derivative evaluation counter without altering physical state. */
  fun resetDerivativeCounter() {
    derivativeEvaluationCount = 0L
  }

  /** Evaluates instantaneous driving force `F(t)` (`N`). */
  fun drivingForceAt(tSeconds: Double = simulationTime): Double = drive.forceAt(tSeconds)

  /** Instantaneous acceleration `(F(t) - b·v - k·x) / m` (`m/s²`). */
  fun accelerationAt(
    tSeconds: Double = simulationTime,
    x: Double = displacement,
    v: Double = velocity,
  ): Double = drive.forceAt(tSeconds) * invMass + negBOverM * v + negKOverM * x

  /** Instantaneous kinetic energy `½ m v²` (`J`). */
  fun kineticEnergy(): Double = 0.5 * damped.mass * velocity * velocity

  /** Instantaneous elastic potential energy `½ k x²` (`J`). */
  fun potentialEnergy(): Double = 0.5 * damped.springConstant * displacement * displacement

  /** Instantaneous mechanical energy `E = ½ m v² + ½ k x²` (`J`). */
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
   * Theoretical steady-state `(t, x_ss(t), v_ss(t))`, or `null` when [steadyStateResponse]
   * is [SteadyStateResponse.UnboundedResonance].
   */
  fun steadyStateAt(tSeconds: Double = simulationTime): ShmPhaseState? =
    when (val resp = steadyStateResponse) {
      is SteadyStateResponse.Bounded -> resp.stateAt(tSeconds, drive)
      is SteadyStateResponse.UnboundedResonance -> null
    }

  /**
   * Transient component `(x(t) - x_ss(t), v(t) - v_ss(t))`, or `null` when no finite
   * bounded steady-state solution exists. Note that with zero damping, transient motion persists.
   */
  fun transientState(): ShmPhaseState? {
    val ss = steadyStateAt(simulationTime) ?: return null
    return ShmPhaseState(
      timeSeconds = simulationTime,
      displacement = displacement - ss.displacement,
      velocity = velocity - ss.velocity,
    )
  }

  /** Returns an immutable telemetry snapshot of the current simulation state. */
  fun snapshot(): ForcedOscillatorSnapshot {
    val mech = mechanicalEnergy()
    val ss = steadyStateAt(simulationTime)
    val transient = ss?.let {
      ShmPhaseState(
        timeSeconds = simulationTime,
        displacement = displacement - it.displacement,
        velocity = velocity - it.velocity,
      )
    }
    val deltaE = mech.totalEnergy - initialTotalEnergy
    val balanceErr = deltaE - (drivingWork - dissipatedEnergy)
    val scale = max(initialTotalEnergy, max(abs(drivingWork), dissipatedEnergy))
    val relErr = if (scale > 0.0) balanceErr / scale else 0.0

    return ForcedOscillatorSnapshot(
      timeSeconds = simulationTime,
      stepCount = stepCount,
      displacement = displacement,
      velocity = velocity,
      acceleration = accelerationAt(simulationTime, displacement, velocity),
      drivingForce = drive.forceAt(simulationTime),
      mechanicalEnergy = mech,
      drivingWork = drivingWork,
      dissipatedEnergy = dissipatedEnergy,
      initialTotalEnergy = initialTotalEnergy,
      energyBalanceError = balanceErr,
      relativeEnergyBalanceError = relErr,
      steadyStateResponse = steadyStateResponse,
      steadyState = ss,
      transientState = transient,
      omega0 = omega0,
      drivingAngularFrequency = drive.angularFrequency,
      dampingRatio = dampingRatio,
      regime = regime,
      stabilityRate = stabilityRate,
      lastSubsteps = lastSubsteps,
      derivativeEvaluationCount = derivativeEvaluationCount,
    )
  }

  /**
   * Advances `(displacement, velocity, drivingWork, dissipatedEnergy)` atomically by [dt] (`s`)
   * using classical 4-stage RK4 with exact stage-time force evaluation and zero allocations.
   *
   * Enforces `max(ω₀, λ_max, ω) · dtSub ≤ maxPhaseStep` within [maxInternalSubsteps].
   * Returns `false` and leaves all engine state untouched if [dt] is invalid, if the stability
   * limit requires more than [maxInternalSubsteps], or if any intermediate value is non-finite.
   */
  fun step(dt: Double = FIXED_DT): Boolean {
    if (!dt.isFinite() || dt <= 0.0) return false
    if (!invMass.isFinite() || !negKOverM.isFinite() || !negBOverM.isFinite() || !stabilityRate.isFinite()) {
      return false
    }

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
    val b = damped.dampingCoefficient
    val f0 = drive.amplitude
    val omega = drive.angularFrequency
    val phi = drive.phaseRadians
    val startTime = simulationTime

    var workX = displacement
    var workV = velocity
    var workDrive = drivingWork
    var workDiss = dissipatedEnergy
    var workDerivEvals = 0L

    for (i in 0 until substeps) {
      val t1 = startTime + i * dtSub
      val tMid = t1 + halfDt
      val t4 = if (i == substeps - 1) startTime + dt else t1 + dtSub

      val f1 = if (f0 == 0.0) 0.0 else f0 * cos(omega * t1 + phi)
      val fMid = if (f0 == 0.0) 0.0 else f0 * cos(omega * tMid + phi)
      val f4 = if (f0 == 0.0) 0.0 else f0 * cos(omega * t4 + phi)

      // Stage 1 (t = t1)
      val k1x = workV
      val k1v = f1 * invMass + negBOverM * workV + negKOverM * workX
      val k1w = f1 * workV
      val k1d = b * workV * workV
      workDerivEvals++

      // Stage 2 (t = t1 + dtSub/2)
      val x2 = workX + halfDt * k1x
      val v2 = workV + halfDt * k1v
      val k2x = v2
      val k2v = fMid * invMass + negBOverM * v2 + negKOverM * x2
      val k2w = fMid * v2
      val k2d = b * v2 * v2
      workDerivEvals++

      // Stage 3 (t = t1 + dtSub/2)
      val x3 = workX + halfDt * k2x
      val v3 = workV + halfDt * k2v
      val k3x = v3
      val k3v = fMid * invMass + negBOverM * v3 + negKOverM * x3
      val k3w = fMid * v3
      val k3d = b * v3 * v3
      workDerivEvals++

      // Stage 4 (t = t1 + dtSub)
      val x4 = workX + dtSub * k3x
      val v4 = workV + dtSub * k3v
      val k4x = v4
      val k4v = f4 * invMass + negBOverM * v4 + negKOverM * x4
      val k4w = f4 * v4
      val k4d = b * v4 * v4
      workDerivEvals++

      val xNext = workX + sixthDt * (k1x + 2.0 * k2x + 2.0 * k3x + k4x)
      val vNext = workV + sixthDt * (k1v + 2.0 * k2v + 2.0 * k3v + k4v)
      val driveNext = workDrive + sixthDt * (k1w + 2.0 * k2w + 2.0 * k3w + k4w)
      val dissNext = workDiss + sixthDt * (k1d + 2.0 * k2d + 2.0 * k3d + k4d)

      if (!xNext.isFinite() || !vNext.isFinite() || !driveNext.isFinite() || !dissNext.isFinite() ||
        !k1v.isFinite() || !k2v.isFinite() || !k3v.isFinite() || !k4v.isFinite() ||
        !k1w.isFinite() || !k2w.isFinite() || !k3w.isFinite() || !k4w.isFinite() ||
        !k1d.isFinite() || !k2d.isFinite() || !k3d.isFinite() || !k4d.isFinite()
      ) {
        return false
      }

      workX = xNext
      workV = vNext
      workDrive = driveNext
      workDiss = dissNext
    }

    val nextTime = startTime + dt
    val nextKe = 0.5 * damped.mass * workV * workV
    val nextPe = 0.5 * damped.springConstant * workX * workX
    val nextMechTotal = nextKe + nextPe
    val nextBalance = (nextMechTotal - initialTotalEnergy) - (workDrive - workDiss)
    if (!nextTime.isFinite() || !nextKe.isFinite() || !nextPe.isFinite() ||
      !nextMechTotal.isFinite() || !nextBalance.isFinite()
    ) {
      return false
    }

    // Commit atomically only after every substep and post-condition passes.
    displacement = workX
    velocity = workV
    drivingWork = workDrive
    dissipatedEnergy = workDiss
    simulationTime = nextTime
    stepCount++
    lastSubsteps = substeps
    derivativeEvaluationCount += workDerivEvals
    return true
  }
}
