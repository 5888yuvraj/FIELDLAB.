package com.example.physics.wavepropagation

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import kotlin.math.cos
import kotlin.math.ceil
import kotlin.math.sin

/**
 * Pure, deterministic, allocation-free numerical solver for one-dimensional transverse waves on a
 * uniform stretched string with independently configurable fixed (`u = 0`) and free (`∂u/∂x = 0`)
 * endpoints.
 *
 * Zero Android, AndroidX, or Compose dependencies.
 *
 * Spatial discretization (second-order central finite difference):
 * - Interior `i = 1 .. N − 2`: `a_i = c² · (u_{i+1} − 2u_i + u_{i-1}) / Δx²`
 * - Free left `i = 0` (ghost node `u_{-1} = u_1`): `a_0 = 2c² · (u_1 − u_0) / Δx²`
 * - Free right `i = N − 1` (ghost node `u_N = u_{N-2}`): `a_{N-1} = 2c² · (u_{N-2} − u_{N-1}) / Δx²`
 * - Fixed endpoint: `u = 0` and `v = 0` enforced strictly.
 *
 * Time integration (second-order symplectic Velocity Verlet, synchronous across the whole string):
 * - `v_i^{half} = v_i + ½ a_i Δt`
 * - `u_i^{new}  = u_i + v_i^{half} Δt`
 * - Recompute accelerations `a_i^{new}` purely from `u^{new}`
 * - `v_i^{new}  = v_i^{half} + ½ a_i^{new} Δt`
 *
 * Stability & atomicity:
 * - Enforces Courant condition `C = c · Δt_sub / Δx ≤ maxCourantNumber` (default `0.9`) via
 *   equal automatic substepping up to [maxInternalSubsteps] (default [MAX_INTERNAL_SUBSTEPS] = `256`).
 * - Executes all substeps inside preallocated working buffers and commits atomically only after
 *   every kinematic, simulation-time, and energy post-condition passes.
 */
class WaveEquationEngine(
  val parameters: WaveStringParameters,
  initialState: WaveInitialState,
  val maxCourantNumber: Double = MAX_COURANT_NUMBER,
  val maxInternalSubsteps: Int = MAX_INTERNAL_SUBSTEPS,
) {
  init {
    require(initialState.gridPointCount == parameters.gridPointCount) {
      "initialState gridPointCount (${initialState.gridPointCount}) must match parameters (${parameters.gridPointCount})"
    }
    require(maxCourantNumber.isFinite() && maxCourantNumber > 0.0 && maxCourantNumber <= MAX_COURANT_NUMBER) {
      "maxCourantNumber must be finite and in (0, $MAX_COURANT_NUMBER], got $maxCourantNumber"
    }
    require(maxInternalSubsteps >= 1) {
      "maxInternalSubsteps must be >= 1, got $maxInternalSubsteps"
    }
    val bc = parameters.boundaryConditions
    if (bc.left == WaveEndCondition.FIXED) {
      require(initialState.displacementAt(0) == 0.0 && initialState.velocityAt(0) == 0.0) {
        "fixed left endpoint requires zero initial displacement and velocity"
      }
    }
    if (bc.right == WaveEndCondition.FIXED) {
      val last = parameters.segmentCount
      require(initialState.displacementAt(last) == 0.0 && initialState.velocityAt(last) == 0.0) {
        "fixed right endpoint requires zero initial displacement and velocity"
      }
    }
  }

  /** Active left and right endpoint boundary conditions. */
  val boundaryConditions: WaveBoundaryConditions = parameters.boundaryConditions

  /** Total number of spatial grid points `N` including both endpoints. */
  val gridPointCount: Int = parameters.gridPointCount

  /** Uniform spatial grid spacing `Δx = L / (N - 1)` in metres (`m`). */
  val dx: Double = parameters.dx

  /** Transverse wave speed `c = sqrt(T / μ)` in metres per second (`m/s`). */
  val waveSpeed: Double = parameters.waveSpeed

  private val lastIndex: Int = gridPointCount - 1
  private val leftIsFree: Boolean = boundaryConditions.left == WaveEndCondition.FREE
  private val rightIsFree: Boolean = boundaryConditions.right == WaveEndCondition.FREE
  private val mu: Double = parameters.linearDensityKgPerM
  private val tension: Double = parameters.tensionNewtons
  private val cSquaredOverDxSquared: Double = (parameters.waveSpeedSquared / dx) / dx

  // Preallocated immutable-reference primitive buffers (zero allocations during step()).
  private val initialU = DoubleArray(gridPointCount)
  private val initialV = DoubleArray(gridPointCount)
  private val u = DoubleArray(gridPointCount)
  private val v = DoubleArray(gridPointCount)
  private val workU = DoubleArray(gridPointCount)
  private val workV = DoubleArray(gridPointCount)
  private val nextU = DoubleArray(gridPointCount)
  private val accel = DoubleArray(gridPointCount)
  private val nextAccel = DoubleArray(gridPointCount)

  /** Initial total mechanical energy `E₀ = E_K(0) + E_P(0)` in joules (`J`). */
  val initialTotalEnergy: Double

  /** Accumulated simulation time (`s`). */
  var simulationTime: Double = 0.0
    private set

  /** Number of accepted outer [step] calls since initialization or [reset]. */
  var stepCount: Long = 0L
    private set

  /** Number of internal Velocity Verlet substeps executed on the most recently accepted [step]. */
  var lastSubsteps: Int = 0
    private set

  /** Courant number `C = c · Δt_sub / Δx` used on the most recently accepted [step]. */
  var lastCourantNumber: Double = 0.0
    private set

  init {
    initialState.copyDisplacementInto(initialU)
    initialState.copyVelocityInto(initialV)
    if (!leftIsFree) {
      initialU[0] = 0.0
      initialV[0] = 0.0
    }
    if (!rightIsFree) {
      initialU[lastIndex] = 0.0
      initialV[lastIndex] = 0.0
    }
    initialU.copyInto(u)
    initialV.copyInto(v)

    // Verify finite initial accelerations across all active (interior and free endpoint) nodes.
    if (leftIsFree) {
      val a0 = 2.0 * (u[1] - u[0]) * cSquaredOverDxSquared
      require(a0.isFinite()) { "initial left free-endpoint acceleration must be finite, got $a0" }
    }
    for (i in 1 until lastIndex) {
      val a = ((u[i + 1] - u[i]) - (u[i] - u[i - 1])) * cSquaredOverDxSquared
      require(a.isFinite()) { "initial acceleration at index $i must be finite (m/s^2), got $a" }
    }
    if (rightIsFree) {
      val aLast = 2.0 * (u[lastIndex - 1] - u[lastIndex]) * cSquaredOverDxSquared
      require(aLast.isFinite()) { "initial right free-endpoint acceleration must be finite, got $aLast" }
    }

    val initEnergy = computeWaveEnergy(mu, tension, dx, u, v, boundaryConditions)
    require(initEnergy.isFinite()) {
      "initial mechanical energy must be finite (got $initEnergy)"
    }
    initialTotalEnergy = initEnergy.totalEnergy
  }

  /** Returns committed displacement `u_i` (`m`) at node [index]. */
  fun displacementAt(index: Int): Double {
    require(index in 0 until gridPointCount) {
      "index $index out of bounds for gridPointCount $gridPointCount"
    }
    return u[index]
  }

  /** Returns committed velocity `v_i` (`m/s`) at node [index]. */
  fun velocityAt(index: Int): Double {
    require(index in 0 until gridPointCount) {
      "index $index out of bounds for gridPointCount $gridPointCount"
    }
    return v[index]
  }

  /** Copies committed displacements (`m`) into caller-provided [target]. */
  fun copyDisplacementInto(target: DoubleArray) {
    require(target.size == gridPointCount) {
      "target length (${target.size}) must equal gridPointCount ($gridPointCount)"
    }
    u.copyInto(target)
  }

  /** Copies committed velocities (`m/s`) into caller-provided [target]. */
  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == gridPointCount) {
      "target length (${target.size}) must equal gridPointCount ($gridPointCount)"
    }
    v.copyInto(target)
  }

  /** Returns a defensive copy of the committed displacement field (`m`). */
  fun displacementCopy(): DoubleArray = u.copyOf()

  /** Returns a defensive copy of the committed velocity field (`m/s`). */
  fun velocityCopy(): DoubleArray = v.copyOf()

  /** Returns the current discrete kinetic, potential, and total mechanical energy (`J`). */
  fun energy(): WaveEnergy = computeWaveEnergy(mu, tension, dx, u, v, boundaryConditions)

  /** Returns an immutable telemetry snapshot without mutating engine state. */
  fun snapshot(): WaveSnapshot {
    val currentEnergy = energy()
    val drift = currentEnergy.totalEnergy - initialTotalEnergy
    val relDrift = if (initialTotalEnergy > 0.0) drift / initialTotalEnergy else 0.0
    return WaveSnapshot(
      timeSeconds = simulationTime,
      stepCount = stepCount,
      gridPointCount = gridPointCount,
      dx = dx,
      waveSpeed = waveSpeed,
      lastCourantNumber = lastCourantNumber,
      lastSubsteps = lastSubsteps,
      energy = currentEnergy,
      initialTotalEnergy = initialTotalEnergy,
      energyDrift = drift,
      relativeEnergyDrift = relDrift,
      displacement = u,
      velocity = v,
      boundaryConditions = boundaryConditions,
    )
  }

  /** Restores original initial displacement/velocity, simulation time, and step telemetry. */
  fun reset() {
    initialU.copyInto(u)
    initialV.copyInto(v)
    if (!leftIsFree) {
      u[0] = 0.0
      v[0] = 0.0
    }
    if (!rightIsFree) {
      u[lastIndex] = 0.0
      v[lastIndex] = 0.0
    }
    simulationTime = 0.0
    stepCount = 0L
    lastSubsteps = 0
    lastCourantNumber = 0.0
  }

  /**
   * Advances the entire string synchronously by [dt] seconds using Velocity Verlet with automatic
   * CFL-safe equal substepping.
   *
   * Returns `true` and commits atomically on success. Returns `false` and leaves every committed
   * displacement, velocity, energy, and telemetry field completely unchanged if [dt] is invalid,
   * more than [maxInternalSubsteps] are required, or any intermediate/post-condition value becomes
   * non-finite.
   */
  fun step(dt: Double): Boolean {
    if (!dt.isFinite() || dt <= 0.0) return false

    val courantTotal = (waveSpeed * dt) / dx
    if (!courantTotal.isFinite()) return false

    var substeps = if (courantTotal > maxCourantNumber) {
      val needed = ceil(courantTotal / maxCourantNumber)
      if (!needed.isFinite() || needed > maxInternalSubsteps.toDouble()) {
        return false
      }
      needed.toInt().coerceAtLeast(1)
    } else {
      1
    }

    // Guard against 1-ULP IEEE-754 rounding pushing c * (dt / substeps) / dx above maxCourantNumber.
    while ((waveSpeed * (dt / substeps)) / dx > maxCourantNumber) {
      if (substeps >= maxInternalSubsteps) return false
      substeps++
    }

    val dtSub = dt / substeps
    val courantSub = (waveSpeed * dtSub) / dx
    if (!dtSub.isFinite() || dtSub <= 0.0 || !courantSub.isFinite() || courantSub > maxCourantNumber) {
      return false
    }

    val nextTime = simulationTime + dt
    if (!nextTime.isFinite()) return false

    val halfDt = 0.5 * dtSub

    // Initialize transactional working buffers from committed state.
    u.copyInto(workU)
    v.copyInto(workV)
    if (!leftIsFree) {
      workU[0] = 0.0
      workV[0] = 0.0
    }
    if (!rightIsFree) {
      workU[lastIndex] = 0.0
      workV[lastIndex] = 0.0
    }

    var curU = workU
    var dstU = nextU
    var curA = accel
    var dstA = nextAccel

    // Compute initial accelerations synchronously from curU (interior + active free endpoints).
    if (leftIsFree) {
      val a0 = 2.0 * (curU[1] - curU[0]) * cSquaredOverDxSquared
      if (!a0.isFinite()) return false
      curA[0] = a0
    } else {
      curA[0] = 0.0
    }
    for (i in 1 until lastIndex) {
      val curvature = (curU[i + 1] - curU[i]) - (curU[i] - curU[i - 1])
      val a = curvature * cSquaredOverDxSquared
      if (!a.isFinite()) return false
      curA[i] = a
    }
    if (rightIsFree) {
      val aLast = 2.0 * (curU[lastIndex - 1] - curU[lastIndex]) * cSquaredOverDxSquared
      if (!aLast.isFinite()) return false
      curA[lastIndex] = aLast
    } else {
      curA[lastIndex] = 0.0
    }

    for (s in 0 until substeps) {
      // Pass 1: half-step velocity and full-step position into dstU (no mixing of old/new u).
      if (leftIsFree) {
        val vHalf0 = workV[0] + halfDt * curA[0]
        val uNew0 = curU[0] + vHalf0 * dtSub
        if (!vHalf0.isFinite() || !uNew0.isFinite()) return false
        workV[0] = vHalf0
        dstU[0] = uNew0
      } else {
        workV[0] = 0.0
        dstU[0] = 0.0
      }

      for (i in 1 until lastIndex) {
        val vHalf = workV[i] + halfDt * curA[i]
        val uNew = curU[i] + vHalf * dtSub
        if (!vHalf.isFinite() || !uNew.isFinite()) return false
        workV[i] = vHalf
        dstU[i] = uNew
      }

      if (rightIsFree) {
        val vHalfLast = workV[lastIndex] + halfDt * curA[lastIndex]
        val uNewLast = curU[lastIndex] + vHalfLast * dtSub
        if (!vHalfLast.isFinite() || !uNewLast.isFinite()) return false
        workV[lastIndex] = vHalfLast
        dstU[lastIndex] = uNewLast
      } else {
        workV[lastIndex] = 0.0
        dstU[lastIndex] = 0.0
      }

      // Pass 2: recompute accelerations purely from dstU and complete velocity update.
      if (leftIsFree) {
        val aNew0 = 2.0 * (dstU[1] - dstU[0]) * cSquaredOverDxSquared
        val vNew0 = workV[0] + halfDt * aNew0
        if (!aNew0.isFinite() || !vNew0.isFinite()) return false
        dstA[0] = aNew0
        workV[0] = vNew0
      } else {
        dstA[0] = 0.0
        workV[0] = 0.0
      }

      for (i in 1 until lastIndex) {
        val curvature = (dstU[i + 1] - dstU[i]) - (dstU[i] - dstU[i - 1])
        val aNew = curvature * cSquaredOverDxSquared
        val vNew = workV[i] + halfDt * aNew
        if (!aNew.isFinite() || !vNew.isFinite()) return false
        dstA[i] = aNew
        workV[i] = vNew
      }

      if (rightIsFree) {
        val aNewLast = 2.0 * (dstU[lastIndex - 1] - dstU[lastIndex]) * cSquaredOverDxSquared
        val vNewLast = workV[lastIndex] + halfDt * aNewLast
        if (!aNewLast.isFinite() || !vNewLast.isFinite()) return false
        dstA[lastIndex] = aNewLast
        workV[lastIndex] = vNewLast
      } else {
        dstA[lastIndex] = 0.0
        workV[lastIndex] = 0.0
      }

      // O(1) buffer reference swap for the next substep (zero heap allocation).
      val tmpU = curU
      curU = dstU
      dstU = tmpU

      val tmpA = curA
      curA = dstA
      dstA = tmpA
    }

    // Post-condition validation of energy before atomic commit.
    val nextEnergy = computeWaveEnergy(mu, tension, dx, curU, workV, boundaryConditions)
    if (!nextEnergy.isFinite()) return false

    // Atomic commit into committed state arrays and telemetry fields.
    curU.copyInto(u)
    workV.copyInto(v)
    if (!leftIsFree) {
      u[0] = 0.0
      v[0] = 0.0
    }
    if (!rightIsFree) {
      u[lastIndex] = 0.0
      v[lastIndex] = 0.0
    }
    simulationTime = nextTime
    stepCount++
    lastSubsteps = substeps
    lastCourantNumber = courantSub
    return true
  }

  companion object {
    /**
     * Exact displacement of the semi-discrete string for discrete normal mode [modeNumber]
     * starting from rest with amplitude [amplitudeMeters] under [WaveStringParameters.boundaryConditions]:
     * - Fixed–Fixed: `A sin(pπi/(N−1)) cos(ω_p t)`
     * - Free–Free: `A cos(pπi/(N−1)) cos(ω_p t)` (`p = 0` yields constant translation `A`)
     * - Fixed–Free: `A sin((p−½)πi/(N−1)) cos(ω_p t)`
     * - Free–Fixed: `A cos((p−½)πi/(N−1)) cos(ω_p t)`
     */
    fun semiDiscreteModeDisplacement(
      parameters: WaveStringParameters,
      modeNumber: Int,
      amplitudeMeters: Double,
      timeSeconds: Double,
      index: Int,
    ): Double {
      val range = parameters.validModeRange()
      require(modeNumber in range) {
        "modeNumber must be in $range for ${parameters.boundaryConditions.label}, got $modeNumber"
      }
      require(index in 0 until parameters.gridPointCount) {
        "index $index out of bounds for gridPointCount ${parameters.gridPointCount}"
      }
      require(amplitudeMeters.isFinite() && timeSeconds.isFinite() && timeSeconds >= 0.0) {
        "amplitudeMeters and nonnegative timeSeconds must be finite"
      }
      val spatial = parameters.discreteModeSpatialFactor(modeNumber, index)
      if (spatial == 0.0) return 0.0
      if (parameters.boundaryConditions == WaveBoundaryConditions.FREE_FREE && modeNumber == 0) {
        return amplitudeMeters
      }
      val omegaP = parameters.discreteModeAngularFrequency(modeNumber)
      return amplitudeMeters * spatial * cos(omegaP * timeSeconds)
    }

    /**
     * Exact velocity of the semi-discrete string for discrete normal mode [modeNumber]
     * starting from rest with amplitude [amplitudeMeters] under [WaveStringParameters.boundaryConditions].
     */
    fun semiDiscreteModeVelocity(
      parameters: WaveStringParameters,
      modeNumber: Int,
      amplitudeMeters: Double,
      timeSeconds: Double,
      index: Int,
    ): Double {
      val range = parameters.validModeRange()
      require(modeNumber in range) {
        "modeNumber must be in $range for ${parameters.boundaryConditions.label}, got $modeNumber"
      }
      require(index in 0 until parameters.gridPointCount) {
        "index $index out of bounds for gridPointCount ${parameters.gridPointCount}"
      }
      require(amplitudeMeters.isFinite() && timeSeconds.isFinite() && timeSeconds >= 0.0) {
        "amplitudeMeters and nonnegative timeSeconds must be finite"
      }
      if (parameters.boundaryConditions == WaveBoundaryConditions.FREE_FREE && modeNumber == 0) {
        return 0.0
      }
      val spatial = parameters.discreteModeSpatialFactor(modeNumber, index)
      if (spatial == 0.0) return 0.0
      val omegaP = parameters.discreteModeAngularFrequency(modeNumber)
      return -amplitudeMeters * omegaP * spatial * sin(omegaP * timeSeconds)
    }
  }
}
