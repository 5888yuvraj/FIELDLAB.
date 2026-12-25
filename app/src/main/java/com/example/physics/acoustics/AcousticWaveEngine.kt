package com.example.physics.acoustics

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure, deterministic, allocation-free numerical solver for one-dimensional linear acoustic wave
 * propagation in a uniform lossless duct.
 *
 * Coupled first-order linear acoustic equations (SI units):
 * - `∂p'/∂t = −ρ₀ c² ∂u/∂x = −K ∂u/∂x`
 * - `∂u/∂t  = −(1 / ρ₀) ∂p'/∂x`
 *
 * Spatial discretization (staggered grid):
 * - `N` acoustic pressure perturbation samples `p'_i` (`Pa`) at cell centers `x_i = (i + ½) Δx`.
 * - `N + 1` longitudinal particle-velocity samples `u_j` (`m/s`) at faces `x_j = j Δx`.
 *
 * Time integration (symmetric second-order staggered-grid Velocity Verlet / leapfrog kick-drift-kick):
 * 1. `u_j^{half} = u_j^n − (h / (2ρ₀)) (G p^n)_j`
 * 2. `p_i^{n+1}  = p_i^n − K (h / Δx) (u_{i+1}^{half} − u_i^{half})`
 * 3. `u_j^{n+1}  = u_j^{half} − (h / (2ρ₀)) (G p^{n+1})_j`
 *
 * Boundary conditions emerge purely from the discrete gradient operator and endpoint enforcement:
 * - Rigid closed (`u = 0`): velocity clamped strictly to `0.0`.
 * - Ideal open pressure-release (`p' = 0`): ghost cells `p_{-1} = −p_0`, `p_N = −p_{N−1}`,
 *   yielding `(Gp)_0 = 2 p_0 / Δx` and `(Gp)_N = −2 p_{N−1} / Δx`.
 *
 * Zero Android, AndroidX, Compose, AWT, or Swing dependencies.
 */
class AcousticWaveEngine(
  val parameters: AcousticDuctParameters,
  initialState: AcousticInitialState,
  val maxCourantNumber: Double = MAX_ACOUSTIC_COURANT_NUMBER,
  val maxInternalSubsteps: Int = MAX_INTERNAL_SUBSTEPS,
) {
  init {
    require(initialState.cellCount == parameters.cellCount) {
      "initialState cellCount (${initialState.cellCount}) must match parameters (${parameters.cellCount})"
    }
    require(initialState.faceCount == parameters.faceCount) {
      "initialState faceCount (${initialState.faceCount}) must match parameters (${parameters.faceCount})"
    }
    require(
      maxCourantNumber.isFinite() &&
        maxCourantNumber > 0.0 &&
        maxCourantNumber <= MAX_ACOUSTIC_COURANT_NUMBER,
    ) {
      "maxCourantNumber must be finite and in (0, $MAX_ACOUSTIC_COURANT_NUMBER], got $maxCourantNumber"
    }
    require(maxInternalSubsteps >= 1) {
      "maxInternalSubsteps must be >= 1, got $maxInternalSubsteps"
    }
    val bc = parameters.boundaryConditions
    if (bc.left == AcousticEndCondition.RIGID_CLOSED) {
      require(initialState.velocityAt(0) == 0.0) {
        "rigid left endpoint requires zero initial particle velocity"
      }
    }
    if (bc.right == AcousticEndCondition.RIGID_CLOSED) {
      require(initialState.velocityAt(parameters.cellCount) == 0.0) {
        "rigid right endpoint requires zero initial particle velocity"
      }
    }
  }

  /** Active left and right acoustic endpoint conditions. */
  val boundaryConditions: AcousticBoundaryConditions = parameters.boundaryConditions

  /** Number of pressure cells `N`. */
  val cellCount: Int = parameters.cellCount

  /** Number of particle-velocity faces `N + 1`. */
  val faceCount: Int = parameters.faceCount

  /** Uniform spatial grid spacing `Δx = L / N` (`m`). */
  val dx: Double = parameters.dx

  /** Duct cross-sectional area `A` (`m²`). */
  val crossSectionAreaM2: Double = parameters.crossSectionAreaM2

  /** Equilibrium medium density `ρ₀` (`kg/m³`). */
  val densityKgPerM3: Double = parameters.densityKgPerM3

  /** Speed of sound `c` (`m/s`). */
  val waveSpeed: Double = parameters.soundSpeedMPerS

  /** Bulk modulus `K = ρ₀ c²` (`Pa`). */
  val bulkModulusPa: Double = parameters.bulkModulusPa

  /** Characteristic specific acoustic impedance `Z₀ = ρ₀ c` (`Pa·s/m`). */
  val characteristicImpedance: Double = parameters.characteristicImpedance

  private val leftIsOpen: Boolean = boundaryConditions.left == AcousticEndCondition.OPEN_PRESSURE_RELEASE
  private val rightIsOpen: Boolean = boundaryConditions.right == AcousticEndCondition.OPEN_PRESSURE_RELEASE
  private val invDx: Double = 1.0 / dx
  private val invTwoK: Double = 1.0 / (2.0 * bulkModulusPa)
  private val quarterRho: Double = 0.25 * densityKgPerM3

  // Preallocated primitive arrays — zero heap allocation inside step() substeps.
  private val initialP = DoubleArray(cellCount)
  private val initialU = DoubleArray(faceCount)
  private val p = DoubleArray(cellCount)
  private val u = DoubleArray(faceCount)
  private val workP = DoubleArray(cellCount)
  private val nextP = DoubleArray(cellCount)
  private val workU = DoubleArray(faceCount)

  /** Initial total acoustic energy `E₀ = E_K(0) + E_P(0)` (`J`). */
  val initialTotalEnergy: Double

  /** Current accumulated simulation time (`s`). */
  var simulationTime: Double = 0.0
    private set

  /** Number of accepted outer [step] calls since initialization or [reset]. */
  var stepCount: Long = 0L
    private set

  /** Actual internal substep count executed on the most recently accepted [step]. */
  var lastSubsteps: Int = 0
    private set

  /** Courant number `C = c · Δt_sub / Δx` used on the most recently accepted [step]. */
  var lastCourantNumber: Double = 0.0
    private set

  init {
    initialState.copyPressureInto(initialP)
    initialState.copyVelocityInto(initialU)
    if (!leftIsOpen) initialU[0] = 0.0
    if (!rightIsOpen) initialU[cellCount] = 0.0

    initialP.copyInto(p)
    initialU.copyInto(u)

    val initEnergy = computeAcousticEnergy(
      areaM2 = crossSectionAreaM2,
      dx = dx,
      densityKgPerM3 = densityKgPerM3,
      bulkModulusPa = bulkModulusPa,
      pressure = p,
      velocity = u,
      boundaryConditions = boundaryConditions,
    )
    require(initEnergy.isFinite()) {
      "initial acoustic energy must be finite (got $initEnergy)"
    }
    initialTotalEnergy = initEnergy.totalEnergy
  }

  /** Committed acoustic pressure perturbation `p'_i` (`Pa`) at cell center [cellIndex]. */
  fun pressureAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) {
      "cellIndex $cellIndex out of bounds for cellCount $cellCount"
    }
    return p[cellIndex]
  }

  /** Committed longitudinal particle velocity `u_j` (`m/s`) at face [faceIndex]. */
  fun velocityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) {
      "faceIndex $faceIndex out of bounds for faceCount $faceCount"
    }
    return u[faceIndex]
  }

  /** Copies committed pressure values (`Pa`) into caller-provided [target] (length `N`). */
  fun copyPressureInto(target: DoubleArray) {
    require(target.size == cellCount) {
      "target length (${target.size}) must equal cellCount ($cellCount)"
    }
    p.copyInto(target)
  }

  /** Copies committed particle velocities (`m/s`) into caller-provided [target] (length `N + 1`). */
  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == faceCount) {
      "target length (${target.size}) must equal faceCount ($faceCount)"
    }
    u.copyInto(target)
  }

  /**
   * Computes cell acoustic energy density `e_i = p_i² / (2K) + (ρ₀ / 4) (u_i² + u_{i+1}²)` (`J/m³`)
   * into caller-provided [target] (length `N`).
   */
  fun copyEnergyDensityInto(target: DoubleArray) {
    require(target.size == cellCount) {
      "target length (${target.size}) must equal cellCount ($cellCount)"
    }
    for (i in 0 until cellCount) {
      val pi = p[i]
      val ul = u[i]
      val ur = u[i + 1]
      val potential = (pi * pi) * invTwoK
      val kinetic = quarterRho * (ul * ul + ur * ur)
      val total = potential + kinetic
      require(total.isFinite()) {
        "acoustic energy density overflowed at cell $i"
      }
      target[i] = total
    }
  }

  /**
   * Computes instantaneous acoustic intensity `I_j = p_j^{face} · u_j` (`W/m²`) into caller-provided
   * [target] (length `N + 1`).
   *
   * Sign convention: positive intensity indicates left-to-right (`+x`) energy transport; negative
   * intensity indicates right-to-left (`−x`) transport. At ideal rigid (`u = 0`) and ideal open
   * pressure-release (`p' = 0`) boundaries, instantaneous net boundary intensity is `0.0`.
   */
  fun copyIntensityInto(target: DoubleArray) {
    require(target.size == faceCount) {
      "target length (${target.size}) must equal faceCount ($faceCount)"
    }
    // Ideal boundaries have zero instantaneous net energy flux (rigid: u = 0, open: p_face = 0).
    target[0] = 0.0
    for (j in 1 until cellCount) {
      val pFace = 0.5 * (p[j - 1] + p[j])
      val intensity = pFace * u[j]
      require(intensity.isFinite()) {
        "acoustic intensity overflowed at face $j"
      }
      target[j] = if (intensity == 0.0) 0.0 else intensity
    }
    target[cellCount] = 0.0
  }

  /**
   * Computes instantaneous total acoustic power `P_j = A · I_j` (`W`) across each face into
   * caller-provided [target] (length `N + 1`).
   */
  fun copyPowerInto(target: DoubleArray) {
    require(target.size == faceCount) {
      "target length (${target.size}) must equal faceCount ($faceCount)"
    }
    copyIntensityInto(target)
    for (j in 0 until faceCount) {
      val power = crossSectionAreaM2 * target[j]
      require(power.isFinite()) {
        "acoustic power overflowed at face $j"
      }
      target[j] = if (power == 0.0) 0.0 else power
    }
  }

  /** Returns a defensive copy of the committed pressure field (`Pa`, length `N`). */
  fun pressureCopy(): DoubleArray = p.copyOf()

  /** Returns a defensive copy of the committed particle-velocity field (`m/s`, length `N + 1`). */
  fun velocityCopy(): DoubleArray = u.copyOf()

  /** Returns a freshly computed energy-density array (`J/m³`, length `N`). */
  fun energyDensityCopy(): DoubleArray {
    val out = DoubleArray(cellCount)
    copyEnergyDensityInto(out)
    return out
  }

  /** Returns a freshly computed acoustic-intensity array (`W/m²`, length `N + 1`). */
  fun intensityCopy(): DoubleArray {
    val out = DoubleArray(faceCount)
    copyIntensityInto(out)
    return out
  }

  /** Returns a freshly computed acoustic-power array (`W`, length `N + 1`). */
  fun powerCopy(): DoubleArray {
    val out = DoubleArray(faceCount)
    copyPowerInto(out)
    return out
  }

  /** Returns the current discrete kinetic, compressional potential, and total acoustic energy (`J`). */
  fun energy(): AcousticEnergy = computeAcousticEnergy(
    areaM2 = crossSectionAreaM2,
    dx = dx,
    densityKgPerM3 = densityKgPerM3,
    bulkModulusPa = bulkModulusPa,
    pressure = p,
    velocity = u,
    boundaryConditions = boundaryConditions,
  )

  /** Returns the maximum absolute pressure perturbation `max_i |p'_i|` (`Pa`). */
  fun maxAbsPressure(): Double {
    var best = 0.0
    for (i in 0 until cellCount) {
      val a = abs(p[i])
      if (a > best) best = a
    }
    return best
  }

  /** Returns the maximum absolute particle velocity `max_j |u_j|` (`m/s`). */
  fun maxAbsVelocity(): Double {
    var best = 0.0
    for (j in 0 until faceCount) {
      val a = abs(u[j])
      if (a > best) best = a
    }
    return best
  }

  /** Returns an immutable, defensively copied snapshot without mutating engine state. */
  fun snapshot(): AcousticSnapshot {
    val currentEnergy = energy()
    val drift = currentEnergy.totalEnergy - initialTotalEnergy
    val relDrift = if (initialTotalEnergy > 0.0) drift / initialTotalEnergy else 0.0
    val dens = energyDensityCopy()
    val inten = intensityCopy()
    return AcousticSnapshot(
      timeSeconds = simulationTime,
      stepCount = stepCount,
      cellCount = cellCount,
      faceCount = faceCount,
      dx = dx,
      bulkModulusPa = bulkModulusPa,
      characteristicImpedance = characteristicImpedance,
      soundSpeedMPerS = waveSpeed,
      lastCourantNumber = lastCourantNumber,
      lastSubsteps = lastSubsteps,
      energy = currentEnergy,
      initialTotalEnergy = initialTotalEnergy,
      energyDrift = drift,
      relativeEnergyDrift = relDrift,
      maxAbsPressurePa = maxAbsPressure(),
      maxAbsVelocityMPerS = maxAbsVelocity(),
      pressure = p,
      velocity = u,
      energyDensity = dens,
      intensity = inten,
      boundaryConditions = boundaryConditions,
    )
  }

  /** Restores initial pressure/velocity fields, simulation time, step count, and CFL telemetry. */
  fun reset() {
    initialP.copyInto(p)
    initialU.copyInto(u)
    if (!leftIsOpen) u[0] = 0.0
    if (!rightIsOpen) u[cellCount] = 0.0
    simulationTime = 0.0
    stepCount = 0L
    lastSubsteps = 0
    lastCourantNumber = 0.0
  }

  /**
   * Advances pressure and particle velocity synchronously by [dt] seconds using the symmetric
   * second-order staggered-grid Velocity Verlet / leapfrog scheme with automatic CFL substepping.
   *
   * Returns `true` and commits atomically on success. Returns `false` and leaves all committed
   * pressure, velocity, simulation time, energy accounting, and CFL/substep telemetry completely
   * unchanged if [dt] is invalid, time overflows, more than [maxInternalSubsteps] are required,
   * or any intermediate/post-condition quantity becomes non-finite.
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

    // Guard against 1-ULP IEEE-754 rounding pushing C_sub above maxCourantNumber.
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

    val halfDtOverRho = (0.5 * dtSub) / densityKgPerM3
    val kDtOverDx = bulkModulusPa * (dtSub * invDx)
    if (!halfDtOverRho.isFinite() || !kDtOverDx.isFinite()) return false

    // Initialize transactional working buffers from committed state.
    p.copyInto(workP)
    u.copyInto(workU)
    if (!leftIsOpen) workU[0] = 0.0
    if (!rightIsOpen) workU[cellCount] = 0.0

    var curP = workP
    var dstP = nextP
    val n = cellCount
    val invDxLocal = invDx

    for (s in 0 until substeps) {
      // Kick 1: first half-step for particle velocity using G(p^n).
      if (leftIsOpen) {
        val gp0 = (2.0 * curP[0]) * invDxLocal
        val uHalf0 = workU[0] - halfDtOverRho * gp0
        if (!gp0.isFinite() || !uHalf0.isFinite()) return false
        workU[0] = uHalf0
      } else {
        workU[0] = 0.0
      }

      for (j in 1 until n) {
        val gp = (curP[j] - curP[j - 1]) * invDxLocal
        val uHalf = workU[j] - halfDtOverRho * gp
        if (!gp.isFinite() || !uHalf.isFinite()) return false
        workU[j] = uHalf
      }

      if (rightIsOpen) {
        val gpN = (-2.0 * curP[n - 1]) * invDxLocal
        val uHalfN = workU[n] - halfDtOverRho * gpN
        if (!gpN.isFinite() || !uHalfN.isFinite()) return false
        workU[n] = uHalfN
      } else {
        workU[n] = 0.0
      }

      // Drift: full pressure update using divergence of u^{half}.
      for (i in 0 until n) {
        val du = workU[i + 1] - workU[i]
        val pNew = curP[i] - kDtOverDx * du
        if (!du.isFinite() || !pNew.isFinite()) return false
        dstP[i] = pNew
      }

      // Kick 2: second half-step for particle velocity using G(p^{n+1}).
      if (leftIsOpen) {
        val gp0 = (2.0 * dstP[0]) * invDxLocal
        val uNew0 = workU[0] - halfDtOverRho * gp0
        if (!gp0.isFinite() || !uNew0.isFinite()) return false
        workU[0] = uNew0
      } else {
        workU[0] = 0.0
      }

      for (j in 1 until n) {
        val gp = (dstP[j] - dstP[j - 1]) * invDxLocal
        val uNew = workU[j] - halfDtOverRho * gp
        if (!gp.isFinite() || !uNew.isFinite()) return false
        workU[j] = uNew
      }

      if (rightIsOpen) {
        val gpN = (-2.0 * dstP[n - 1]) * invDxLocal
        val uNewN = workU[n] - halfDtOverRho * gpN
        if (!gpN.isFinite() || !uNewN.isFinite()) return false
        workU[n] = uNewN
      } else {
        workU[n] = 0.0
      }

      // O(1) pressure buffer swap for the next substep (zero heap allocation).
      val tmp = curP
      curP = dstP
      dstP = tmp
    }

    // Post-condition validation of energy before atomic commit.
    val nextEnergy = computeAcousticEnergy(
      areaM2 = crossSectionAreaM2,
      dx = dx,
      densityKgPerM3 = densityKgPerM3,
      bulkModulusPa = bulkModulusPa,
      pressure = curP,
      velocity = workU,
      boundaryConditions = boundaryConditions,
    )
    if (!nextEnergy.isFinite()) return false

    // Atomic commit.
    curP.copyInto(p)
    workU.copyInto(u)
    if (!leftIsOpen) u[0] = 0.0
    if (!rightIsOpen) u[n] = 0.0
    simulationTime = nextTime
    stepCount++
    lastSubsteps = substeps
    lastCourantNumber = courantSub
    return true
  }

  companion object {
    /**
     * Reference time-averaged intensity `I_avg = ± p_peak² / (2 ρ₀ c)` (`W/m²`) for a progressive
     * sinusoidal plane wave propagating in [direction].
     */
    fun progressiveWaveAverageIntensity(
      medium: AcousticMediumParameters,
      peakPressurePa: Double,
      direction: AcousticPropagationDirection = AcousticPropagationDirection.RIGHT,
    ): Double {
      require(peakPressurePa.isFinite()) {
        "peakPressurePa must be finite (Pa), got $peakPressurePa"
      }
      val pSq = peakPressurePa * peakPressurePa
      require(pSq.isFinite()) {
        "peakPressurePa^2 overflowed: $pSq"
      }
      val intensity = direction.sign * (pSq / (2.0 * medium.characteristicImpedance))
      require(intensity.isFinite()) {
        "derived progressive wave average intensity is not finite: $intensity"
      }
      return if (intensity == 0.0) 0.0 else intensity
    }

    /**
     * Reference time-averaged acoustic power `P_avg = A · I_avg` (`W`) for a progressive sinusoidal
     * plane wave propagating in [direction] through [duct].
     */
    fun progressiveWaveAveragePower(
      duct: AcousticDuctParameters,
      peakPressurePa: Double,
      direction: AcousticPropagationDirection = AcousticPropagationDirection.RIGHT,
    ): Double {
      val iAvg = progressiveWaveAverageIntensity(duct.medium, peakPressurePa, direction)
      val power = duct.crossSectionAreaM2 * iAvg
      require(power.isFinite()) {
        "derived progressive wave average power is not finite: $power"
      }
      return if (power == 0.0) 0.0 else power
    }

    /**
     * Exact pressure perturbation `p'_i(t)` (`Pa`) of the semi-discrete staggered-grid normal mode
     * [modeNumber] initialized with pressure amplitude [amplitudePa] and zero initial velocity.
     */
    fun semiDiscreteModePressure(
      parameters: AcousticDuctParameters,
      modeNumber: Int,
      amplitudePa: Double,
      timeSeconds: Double,
      cellIndex: Int,
    ): Double {
      val range = parameters.validModeRange()
      require(modeNumber in range) {
        "modeNumber must be in $range for ${parameters.boundaryConditions.label}, got $modeNumber"
      }
      require(cellIndex in 0 until parameters.cellCount) {
        "cellIndex $cellIndex out of bounds for cellCount ${parameters.cellCount}"
      }
      require(amplitudePa.isFinite() && timeSeconds.isFinite() && timeSeconds >= 0.0) {
        "amplitudePa and nonnegative timeSeconds must be finite"
      }
      val spatial = parameters.discreteModePressureFactor(modeNumber, cellIndex)
      if (parameters.boundaryConditions == AcousticBoundaryConditions.RIGID_RIGID && modeNumber == 0) {
        return amplitudePa * spatial
      }
      val omega = parameters.discreteModeAngularFrequency(modeNumber)
      return amplitudePa * spatial * cos(omega * timeSeconds)
    }

    /**
     * Exact particle velocity `u_j(t)` (`m/s`) of the semi-discrete staggered-grid normal mode
     * [modeNumber] initialized with pressure amplitude [amplitudePa] and zero initial velocity.
     */
    fun semiDiscreteModeVelocity(
      parameters: AcousticDuctParameters,
      modeNumber: Int,
      amplitudePa: Double,
      timeSeconds: Double,
      faceIndex: Int,
    ): Double {
      val range = parameters.validModeRange()
      require(modeNumber in range) {
        "modeNumber must be in $range for ${parameters.boundaryConditions.label}, got $modeNumber"
      }
      require(faceIndex in 0..parameters.cellCount) {
        "faceIndex $faceIndex out of bounds for faceCount ${parameters.faceCount}"
      }
      require(amplitudePa.isFinite() && timeSeconds.isFinite() && timeSeconds >= 0.0) {
        "amplitudePa and nonnegative timeSeconds must be finite"
      }
      if (parameters.boundaryConditions == AcousticBoundaryConditions.RIGID_RIGID && modeNumber == 0) {
        return 0.0
      }
      val spatial = parameters.discreteModeVelocityFactor(modeNumber, faceIndex)
      if (spatial == 0.0) return 0.0
      val omega = parameters.discreteModeAngularFrequency(modeNumber)
      val sign = if (parameters.boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED) 1.0 else -1.0
      return sign * (amplitudePa / parameters.characteristicImpedance) * spatial * sin(omega * timeSeconds)
    }
  }
}
