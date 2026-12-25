package com.example.physics.acoustics

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Pure, deterministic, allocation-free numerical solver for one-dimensional linear acoustic wave
 * propagation through 2 to 4 contiguous lossless layers with uniform spacing `Δx = L / N`.
 *
 * Variable-medium coupled equations (SI units):
 * - `∂p'/∂t = −K(x) ∂u/∂x`
 * - `ρ(x) ∂u/∂t = −∂p'/∂x`
 *
 * Spatial discretization (staggered grid matching Stage 6R):
 * - `N` pressure-perturbation cells `p'_i` (`Pa`) at `x_i = (i + ½) Δx` with cell values `ρ_i, K_i, c_i`.
 * - `N + 1` particle-velocity faces `u_j` (`m/s`) at `x_j = j Δx` with control-volume effective
 *   face density `ρ_j^{face} = (ρ_{j-1} + ρ_j) / 2` on interior faces.
 *
 * Reflection and transmission at material interfaces emerge strictly from the variable-medium
 * discrete PDE — internal interfaces are never treated as rigid or open boundaries and no pulse
 * arrays are manually copied, inverted, or scaled.
 *
 * Zero Android, AndroidX, Compose, AWT, or Swing dependencies.
 */
class LayeredAcousticWaveEngine(
  val parameters: LayeredAcousticDuctParameters,
  initialState: LayeredAcousticInitialState,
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

  val boundaryConditions: AcousticBoundaryConditions = parameters.boundaryConditions
  val cellCount: Int = parameters.cellCount
  val faceCount: Int = parameters.faceCount
  val dx: Double = parameters.dx
  val crossSectionAreaM2: Double = parameters.crossSectionAreaM2
  val maxSoundSpeedMPerS: Double = parameters.maxSoundSpeedMPerS
  val interfaces: List<AcousticInterfaceMetadata> = parameters.interfaces

  private val leftIsOpen: Boolean = boundaryConditions.left == AcousticEndCondition.OPEN_PRESSURE_RELEASE
  private val rightIsOpen: Boolean = boundaryConditions.right == AcousticEndCondition.OPEN_PRESSURE_RELEASE
  private val invDx: Double = 1.0 / dx

  // Preallocated material arrays (immutable after construction; never exposed directly).
  private val cellRho = DoubleArray(cellCount)
  private val cellK = DoubleArray(cellCount)
  private val cellInvTwoK = DoubleArray(cellCount)
  private val cellQuarterRho = DoubleArray(cellCount)
  private val cellC = DoubleArray(cellCount)
  private val faceRho = DoubleArray(faceCount)
  private val faceInvRho = DoubleArray(faceCount)
  private val interfacePos = DoubleArray(parameters.interfaces.size)

  // Preallocated integration buffers — zero heap allocation inside repeated step() substeps.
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

  /** Maximum Courant number `C = c_max · Δt_sub / Δx` used on the most recently accepted [step]. */
  var lastCourantNumber: Double = 0.0
    private set

  init {
    parameters.copyCellDensitiesIntoInternal(cellRho)
    parameters.copyCellBulkModuliIntoInternal(cellK)
    parameters.copyCellSoundSpeedsIntoInternal(cellC)
    parameters.copyFaceDensitiesIntoInternal(faceRho)
    parameters.copyInterfacePositionsIntoInternal(interfacePos)

    for (i in 0 until cellCount) {
      val invTwoK = 1.0 / (2.0 * cellK[i])
      require(invTwoK.isFinite() && invTwoK > 0.0) {
        "derived 1 / (2 K_i) not finite at cell $i"
      }
      cellInvTwoK[i] = invTwoK
      cellQuarterRho[i] = 0.25 * cellRho[i]
    }
    for (j in 0 until faceCount) {
      val invRho = 1.0 / faceRho[j]
      require(invRho.isFinite() && invRho > 0.0) {
        "derived 1 / rho_face not finite at face $j"
      }
      faceInvRho[j] = invRho
    }

    initialState.copyPressureInto(initialP)
    initialState.copyVelocityInto(initialU)
    if (!leftIsOpen) initialU[0] = 0.0
    if (!rightIsOpen) initialU[cellCount] = 0.0

    initialP.copyInto(p)
    initialU.copyInto(u)

    val initEnergy = computeLayeredAcousticEnergy(
      areaM2 = crossSectionAreaM2,
      dx = dx,
      cellBulkModuli = cellK,
      faceDensities = faceRho,
      pressure = p,
      velocity = u,
      boundaryConditions = boundaryConditions,
    )
    require(initEnergy.isFinite()) {
      "initial layered acoustic energy must be finite (got $initEnergy)"
    }
    initialTotalEnergy = initEnergy.totalEnergy
  }

  fun pressureAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds" }
    return p[cellIndex]
  }

  fun velocityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds" }
    return u[faceIndex]
  }

  fun cellDensityCopy(): DoubleArray = cellRho.copyOf()
  fun cellBulkModulusCopy(): DoubleArray = cellK.copyOf()
  fun cellSoundSpeedCopy(): DoubleArray = cellC.copyOf()
  fun faceDensityCopy(): DoubleArray = faceRho.copyOf()
  fun interfacePositionsCopy(): DoubleArray = interfacePos.copyOf()
  fun pressureCopy(): DoubleArray = p.copyOf()
  fun velocityCopy(): DoubleArray = u.copyOf()

  fun copyPressureInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    p.copyInto(target)
  }

  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == faceCount) { "target length (${target.size}) must equal faceCount ($faceCount)" }
    u.copyInto(target)
  }

  fun copyCellDensitiesInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    cellRho.copyInto(target)
  }

  fun copyCellBulkModuliInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    cellK.copyInto(target)
  }

  fun copyCellSoundSpeedsInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    cellC.copyInto(target)
  }

  fun copyFaceDensitiesInto(target: DoubleArray) {
    require(target.size == faceCount) { "target length (${target.size}) must equal faceCount ($faceCount)" }
    faceRho.copyInto(target)
  }

  fun copyInterfacePositionsInto(target: DoubleArray) {
    require(target.size == interfacePos.size) {
      "target length (${target.size}) must equal interface count (${interfacePos.size})"
    }
    interfacePos.copyInto(target)
  }

  /**
   * Computes cell energy density `e_i = p_i² / (2 K_i) + (ρ_i / 4) (u_i² + u_{i+1}²)` (`J/m³`)
   * into caller-provided [target] (length `N`).
   *
   * Summing `A Δx Σ_i e_i` reproduces the effective face kinetic energy `ρ_j^{face} = (ρ_{j-1} + ρ_j) / 2`
   * at every internal interface and the exact open/rigid boundary weights at external faces.
   */
  fun copyEnergyDensityInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    for (i in 0 until cellCount) {
      val pi = p[i]
      val ul = u[i]
      val ur = u[i + 1]
      val potential = (pi * pi) * cellInvTwoK[i]
      val kinetic = cellQuarterRho[i] * (ul * ul + ur * ur)
      val total = potential + kinetic
      require(total.isFinite()) { "layered acoustic energy density overflowed at cell $i" }
      target[i] = total
    }
  }

  /**
   * Computes instantaneous acoustic intensity `I_j = p_j^{face} · u_j` (`W/m²`) into [target].
   * At ideal rigid (`u = 0`) and open pressure-release (`p' = 0` via ghost cell) endpoints, net
   * instantaneous intensity is `0.0`.
   */
  fun copyIntensityInto(target: DoubleArray) {
    require(target.size == faceCount) { "target length (${target.size}) must equal faceCount ($faceCount)" }
    target[0] = 0.0
    for (j in 1 until cellCount) {
      val pFace = 0.5 * (p[j - 1] + p[j])
      val intensity = pFace * u[j]
      require(intensity.isFinite()) { "layered acoustic intensity overflowed at face $j" }
      target[j] = if (intensity == 0.0) 0.0 else intensity
    }
    target[cellCount] = 0.0
  }

  /** Computes instantaneous total acoustic power `P_j = A · I_j` (`W`) into [target]. */
  fun copyPowerInto(target: DoubleArray) {
    require(target.size == faceCount) { "target length (${target.size}) must equal faceCount ($faceCount)" }
    copyIntensityInto(target)
    for (j in 0 until faceCount) {
      val power = crossSectionAreaM2 * target[j]
      require(power.isFinite()) { "layered acoustic power overflowed at face $j" }
      target[j] = if (power == 0.0) 0.0 else power
    }
  }

  fun energyDensityCopy(): DoubleArray = DoubleArray(cellCount).also(::copyEnergyDensityInto)
  fun intensityCopy(): DoubleArray = DoubleArray(faceCount).also(::copyIntensityInto)
  fun powerCopy(): DoubleArray = DoubleArray(faceCount).also(::copyPowerInto)

  fun energy(): AcousticEnergy = computeLayeredAcousticEnergy(
    areaM2 = crossSectionAreaM2,
    dx = dx,
    cellBulkModuli = cellK,
    faceDensities = faceRho,
    pressure = p,
    velocity = u,
    boundaryConditions = boundaryConditions,
  )

  fun maxAbsPressure(): Double {
    var best = 0.0
    for (i in 0 until cellCount) {
      val a = abs(p[i])
      if (a > best) best = a
    }
    return best
  }

  fun maxAbsVelocity(): Double {
    var best = 0.0
    for (j in 0 until faceCount) {
      val a = abs(u[j])
      if (a > best) best = a
    }
    return best
  }

  fun snapshot(): LayeredAcousticSnapshot {
    val currentEnergy = energy()
    val drift = currentEnergy.totalEnergy - initialTotalEnergy
    val relDrift = if (initialTotalEnergy > 0.0) drift / initialTotalEnergy else 0.0
    return LayeredAcousticSnapshot(
      timeSeconds = simulationTime,
      stepCount = stepCount,
      cellCount = cellCount,
      faceCount = faceCount,
      dx = dx,
      maxSoundSpeedMPerS = maxSoundSpeedMPerS,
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
      energyDensity = energyDensityCopy(),
      intensity = intensityCopy(),
      power = powerCopy(),
      interfacePositions = interfacePos,
      boundaryConditions = boundaryConditions,
      interfaces = interfaces,
    )
  }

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
   * Advances pressure and particle velocity synchronously by [dt] seconds using the variable-medium
   * symmetric second-order staggered-grid Velocity Verlet / leapfrog scheme with CFL substepping.
   *
   * Returns `false` and rolls back completely (zero partial state mutation) on any invalid [dt],
   * Courant/substep budget violation, time overflow, or non-finite intermediate/post-condition value.
   */
  fun step(dt: Double): Boolean {
    if (!dt.isFinite() || dt <= 0.0) return false

    val courantTotal = (maxSoundSpeedMPerS * dt) / dx
    if (!courantTotal.isFinite()) return false

    var substeps = if (courantTotal > maxCourantNumber) {
      val needed = ceil(courantTotal / maxCourantNumber)
      if (!needed.isFinite() || needed > maxInternalSubsteps.toDouble()) return false
      needed.toInt().coerceAtLeast(1)
    } else {
      1
    }

    // Guard against 1-ULP IEEE-754 rounding pushing C_sub above maxCourantNumber.
    while ((maxSoundSpeedMPerS * (dt / substeps)) / dx > maxCourantNumber) {
      if (substeps >= maxInternalSubsteps) return false
      substeps++
    }

    val dtSub = dt / substeps
    val courantSub = (maxSoundSpeedMPerS * dtSub) / dx
    if (!dtSub.isFinite() || dtSub <= 0.0 || !courantSub.isFinite() || courantSub > maxCourantNumber) {
      return false
    }

    val nextTime = simulationTime + dt
    if (!nextTime.isFinite()) return false

    val halfDt = 0.5 * dtSub
    val dtOverDx = dtSub * invDx
    if (!halfDt.isFinite() || !dtOverDx.isFinite()) return false

    p.copyInto(workP)
    u.copyInto(workU)
    if (!leftIsOpen) workU[0] = 0.0
    if (!rightIsOpen) workU[cellCount] = 0.0

    var curP = workP
    var dstP = nextP
    val n = cellCount
    val invDxLocal = invDx

    for (s in 0 until substeps) {
      // Kick 1: half-step particle velocity using effective face densities.
      if (leftIsOpen) {
        val gp0 = (2.0 * curP[0]) * invDxLocal
        val uHalf0 = workU[0] - (halfDt * faceInvRho[0]) * gp0
        if (!gp0.isFinite() || !uHalf0.isFinite()) return false
        workU[0] = uHalf0
      } else {
        workU[0] = 0.0
      }

      for (j in 1 until n) {
        val gp = (curP[j] - curP[j - 1]) * invDxLocal
        val uHalf = workU[j] - (halfDt * faceInvRho[j]) * gp
        if (!gp.isFinite() || !uHalf.isFinite()) return false
        workU[j] = uHalf
      }

      if (rightIsOpen) {
        val gpN = (-2.0 * curP[n - 1]) * invDxLocal
        val uHalfN = workU[n] - (halfDt * faceInvRho[n]) * gpN
        if (!gpN.isFinite() || !uHalfN.isFinite()) return false
        workU[n] = uHalfN
      } else {
        workU[n] = 0.0
      }

      // Drift: full-step pressure update using each cell's own bulk modulus K_i.
      for (i in 0 until n) {
        val du = workU[i + 1] - workU[i]
        val pNew = curP[i] - (cellK[i] * dtOverDx) * du
        if (!du.isFinite() || !pNew.isFinite()) return false
        dstP[i] = pNew
      }

      // Kick 2: second half-step particle velocity using updated pressure field.
      if (leftIsOpen) {
        val gp0 = (2.0 * dstP[0]) * invDxLocal
        val uNew0 = workU[0] - (halfDt * faceInvRho[0]) * gp0
        if (!gp0.isFinite() || !uNew0.isFinite()) return false
        workU[0] = uNew0
      } else {
        workU[0] = 0.0
      }

      for (j in 1 until n) {
        val gp = (dstP[j] - dstP[j - 1]) * invDxLocal
        val uNew = workU[j] - (halfDt * faceInvRho[j]) * gp
        if (!gp.isFinite() || !uNew.isFinite()) return false
        workU[j] = uNew
      }

      if (rightIsOpen) {
        val gpN = (-2.0 * dstP[n - 1]) * invDxLocal
        val uNewN = workU[n] - (halfDt * faceInvRho[n]) * gpN
        if (!gpN.isFinite() || !uNewN.isFinite()) return false
        workU[n] = uNewN
      } else {
        workU[n] = 0.0
      }

      val tmp = curP
      curP = dstP
      dstP = tmp
    }

    val nextEnergy = computeLayeredAcousticEnergy(
      areaM2 = crossSectionAreaM2,
      dx = dx,
      cellBulkModuli = cellK,
      faceDensities = faceRho,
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
}
