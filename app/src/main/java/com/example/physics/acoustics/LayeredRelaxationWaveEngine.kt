package com.example.physics.acoustics

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure Kotlin, deterministic, allocation-free time-domain solver for one-dimensional linear
 * acoustic wave propagation across two or more adjoining causal multi-relaxation materials
 * backed by Stage 6W [AcousticRelaxationMaterial].
 *
 * **Governing heterogeneous PDEs (per cell `i`, region `r(i)`):**
 * ```
 * ∂u/∂t   = −(1 / ρ) ∂p/∂x
 * ∂e/∂t   = −∂u/∂x
 * ∂m_k/∂t = Δ_{r,k} (∂e/∂t) − m_k / τ_{r,k}
 * p       = K₀(x) (e + Σ_k m_k),    K₀(x) = ρ(x) c₀(x)²
 * ```
 *
 * **Staggered finite-volume interface discretization:**
 * - Cell centers (`i = 0 .. N − 1`): compression strain `e_i`, pressure `p_i`, and that cell's
 *   exact per-material relaxation memory variables `m_{k,i}` (flat CSR layout supporting different
 *   mechanism counts in different layers with zero heap allocation in [step]).
 * - Cell faces (`j = 0 .. N`): shared longitudinal particle velocity `u_j`.
 * - Each region `r` retains its exact physical length `L_r` with local width `Δx_r = L_r / N_r`
 *   (no rounding of interior layer thicknesses and no smearing of material properties across
 *   interfaces).
 * - At every internal face `j` (including material interfaces), the dual momentum control volume
 *   spans `[x_{j−1/2}, x_{j+1/2}]` with exact mass per unit area
 *   `M_j = ½ (ρ_{j−1} Δx_{j−1} + ρ_j Δx_j)` and effective face density
 *   `ρ_j^{face} = (ρ_{j−1} Δx_{j−1} + ρ_j Δx_j) / (Δx_{j−1} + Δx_j)`.
 *   On uniform grids (`Δx_{j−1} = Δx_j`), this reduces identically to Stage 6T's arithmetic mean
 *   `(ρ_{j−1} + ρ_j) / 2`. The resulting discrete divergence/gradient pair is strictly
 *   skew-adjoint, preserving exact discrete energy balance across arbitrary impedance contrasts and
 *   piecewise-uniform spacings while enforcing continuity of pressure and normal velocity at the
 *   shared interface face.
 *
 * **Temporal integration (reusing Stage 6Z exact exponential memory update):**
 * Each internal substep `h = Δt / S` advances:
 * 1. Half-kick `u^{half}` (exact rigid, antisymmetric open, or passive Crank–Nicolson radiating).
 * 2. Strain drift `e^{n+1} = e^n − (h / Δx_i) (u_{i+1}^{half} − u_i^{half})`.
 * 3. Exact per-region exponential memory update `m_k^{n+1} = e^{-h/τ_k} m_k^n + Δ_k φ₁(-h/τ_k) Δe_i`
 *    and strictly non-negative Gram-matrix dissipation integral `Q_relax >= 0`.
 * 4. Constitutive pressure `p_i^{n+1} = K_{0,i} (e_i^{n+1} + Σ_k m_{k,i}^{n+1})`.
 * 5. Half-kick `u^{n+1}` with exact separate left/right boundary outward work accumulation.
 *
 * Temporal convergence inherits Stage 6Z's verified `O(h³)` local truncation error and `O(h²)`
 * global order for smooth fixed-`τ` problems, while remaining unconditionally stable for stiff
 * relaxation timescales `h > τ` without clamping. Spatial accuracy is `O(Δx²)` in homogeneous
 * regions and `O(Δx)` locally across discontinuous material jumps (standard staggered finite
 * volume treatment).
 *
 * **Global CFL enforcement:**
 * `C_sub = c_{∞,max} · Δt_sub / Δx_min ≤ maxCourantNumber ≤ 0.9`, where
 * `c_{∞,max} = max_r [c_{0,r} √(1 + Σ Δ_{r,k})]` across all reference buffers and interior layers.
 *
 * **Boundary conditions (reusing Stage 6Z.1 semantics):**
 * - [RelaxationEndCondition.RIGID_CLOSED]: `u = 0`, zero outflow (`R_p = +1`).
 * - [RelaxationEndCondition.OPEN_PRESSURE_RELEASE]: antisymmetric ghost pressure (`p' = 0`), zero
 *   radiation impedance, zero outflow (`R_p = −1`).
 * - [RelaxationEndCondition.RADIATING_CHARACTERISTIC]: independent real characteristic impedances
 *   `Z_rad,L` and `Z_rad,R` (defaulting to each reference medium's `Z_∞`). Strictly passive with
 *   separate non-negative accumulators [leftBoundaryEnergyOutflow] and
 *   [rightBoundaryEnergyOutflow]. Exact in the continuous limit for non-dispersive reference media
 *   (`Z_rad = Z₀`); **approximate** for dispersive relaxation reference media where exact
 *   non-reflecting absorption requires a nonlocal time-domain convolution impedance `Z*(ω)`.
 *
 * Zero Android, AndroidX, Compose, AWT, or Swing dependencies.
 */
class LayeredRelaxationWaveEngine(
  val parameters: LayeredRelaxationDuctParameters,
  initialState: LayeredRelaxationInitialState,
  val maxCourantNumber: Double = MAX_ACOUSTIC_COURANT_NUMBER,
  val maxInternalSubsteps: Int = MAX_INTERNAL_SUBSTEPS,
) {
  init {
    require(initialState.parameters === parameters || (
      initialState.cellCount == parameters.cellCount &&
        initialState.faceCount == parameters.faceCount
      )
    ) {
      "initialState dimensions (${initialState.cellCount}, ${initialState.faceCount}) must match parameters (${parameters.cellCount}, ${parameters.faceCount})"
    }
    if (initialState.parameters !== parameters) {
      val stateParams = initialState.parameters
      for (i in 0 until parameters.cellCount) {
        val targetMat = parameters.regions[parameters.regionIndexForCell(i)].material
        val srcMat = stateParams.regions[stateParams.regionIndexForCell(i)].material
        require(srcMat.mechanismCount == targetMat.mechanismCount) {
          "initialState cell $i mechanismCount (${srcMat.mechanismCount}) must match parameters (${targetMat.mechanismCount})"
        }
        for (k in 0 until targetMat.mechanismCount) {
          if (targetMat.strengthAt(k) == 0.0) {
            require(initialState.memoryAt(i, k) == 0.0) {
              "zero-strength mechanism $k at cell $i requires zero initial memory (got ${initialState.memoryAt(i, k)})"
            }
          }
        }
      }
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
    if (bc.left == RelaxationEndCondition.RIGID_CLOSED) {
      require(initialState.velocityAt(0) == 0.0) {
        "rigid left endpoint requires zero initial particle velocity"
      }
    }
    if (bc.right == RelaxationEndCondition.RIGID_CLOSED) {
      require(initialState.velocityAt(parameters.cellCount) == 0.0) {
        "rigid right endpoint requires zero initial particle velocity"
      }
    }
  }

  val boundaryConditions: RelaxationAcousticBoundaryConditions = parameters.boundaryConditions
  val leftRadiationImpedancePaSPerM: Double = parameters.leftRadiationImpedancePaSPerM
  val rightRadiationImpedancePaSPerM: Double = parameters.rightRadiationImpedancePaSPerM
  val cellCount: Int = parameters.cellCount
  val faceCount: Int = parameters.faceCount
  val regionCount: Int = parameters.regionCount
  val crossSectionAreaM2: Double = parameters.crossSectionAreaM2
  val minDxMeters: Double = parameters.minDxMeters
  val maxUnrelaxedSoundSpeedMPerS: Double = parameters.maxUnrelaxedSoundSpeedMPerS
  val regions: List<LayeredRelaxationRegionMetadata> = parameters.regions
  val interfaces: List<LayeredRelaxationInterfaceMetadata> = parameters.interfaces

  private val leftEnd: RelaxationEndCondition = boundaryConditions.left
  private val rightEnd: RelaxationEndCondition = boundaryConditions.right
  private val leftIsFree: Boolean = leftEnd != RelaxationEndCondition.RIGID_CLOSED
  private val rightIsFree: Boolean = rightEnd != RelaxationEndCondition.RIGID_CLOSED
  private val leftIsRadiating: Boolean = leftEnd == RelaxationEndCondition.RADIATING_CHARACTERISTIC
  private val rightIsRadiating: Boolean = rightEnd == RelaxationEndCondition.RADIATING_CHARACTERISTIC

  // Geometry & inertia arrays.
  private val cellDx = DoubleArray(cellCount)
  private val cellInvDx = DoubleArray(cellCount)
  private val cellVol = DoubleArray(cellCount)
  private val cellK0 = DoubleArray(cellCount)
  private val cellHalfK0 = DoubleArray(cellCount)
  private val cellHalfK0Vol = DoubleArray(cellCount)
  private val cellK0Vol = DoubleArray(cellCount)
  private val cellQuarterRho = DoubleArray(cellCount)
  private val faceMassPerArea = DoubleArray(faceCount)
  private val faceInvMassPerArea = DoubleArray(faceCount)
  private val faceRho = DoubleArray(faceCount)
  private val cellCenters = DoubleArray(cellCount)
  private val facePositions = DoubleArray(faceCount)

  // Flat CSR per-region relaxation parameter metadata.
  private val regStartCell = IntArray(regionCount)
  private val regEndCell = IntArray(regionCount)
  private val regMechOffset = IntArray(regionCount)
  private val regMechCount = IntArray(regionCount)
  private val totalRegionMechs: Int
  private val deltaArr: DoubleArray
  private val invDeltaArr: DoubleArray
  private val tauArr: DoubleArray
  private val isPositiveStrength: BooleanArray

  // Precomputed per-outer-step exponential & Gram-matrix coefficients.
  private val aArr: DoubleArray
  private val gArr: DoubleArray
  private val sqrtQ00Arr: DoubleArray
  private val q01OverSqrtQ00Arr: DoubleArray
  private val schurQ11Arr: DoubleArray

  // Flat per-cell memory offsets & preallocated state/scratch buffers (zero step() allocation).
  private val cellMemOffset = IntArray(cellCount)
  private val totalCellMemSlots: Int
  private val initialE = DoubleArray(cellCount)
  private val initialU = DoubleArray(faceCount)
  private val initialM: DoubleArray

  private val e = DoubleArray(cellCount)
  private val p = DoubleArray(cellCount)
  private val u = DoubleArray(faceCount)
  private val m: DoubleArray

  private val workE = DoubleArray(cellCount)
  private val workP = DoubleArray(cellCount)
  private val workU = DoubleArray(faceCount)
  private val workM: DoubleArray

  private val leftRhoDx: Double
  private val rightRhoDx: Double

  /** Initial total stored acoustic energy `E₀` (`J`). */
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

  /** Global unrelaxed Courant number `C = c_{∞,max} · Δt_sub / Δx_min` on the last accepted [step]. */
  var lastCourantNumber: Double = 0.0
    private set

  /** Monotonically accumulated exact constitutive relaxation dissipation (`J`, `>= 0`). */
  var cumulativeRelaxationDissipation: Double = 0.0
    private set

  /** Cumulative outward acoustic energy leaving across the left boundary `x = 0` (`J`, `>= 0`). */
  var leftBoundaryEnergyOutflow: Double = 0.0
    private set

  /** Cumulative outward acoustic energy leaving across the right boundary `x = L` (`J`, `>= 0`). */
  var rightBoundaryEnergyOutflow: Double = 0.0
    private set

  /** Combined cumulative outward boundary energy `left + right` (`J`, `>= 0`). */
  val cumulativeBoundaryEnergyOutflow: Double
    get() = leftBoundaryEnergyOutflow + rightBoundaryEnergyOutflow

  init {
    parameters.copyCellDxIntoInternal(cellDx)
    parameters.copyFaceMassPerAreaIntoInternal(faceMassPerArea)
    parameters.copyFaceDensitiesIntoInternal(faceRho)

    for (j in 0 until faceCount) {
      facePositions[j] = parameters.facePositionAt(j)
      val invM = 1.0 / faceMassPerArea[j]
      require(invM.isFinite() && invM > 0.0) {
        "derived 1 / faceMassPerArea overflowed at face $j"
      }
      faceInvMassPerArea[j] = invM
    }

    var mechParamCursor = 0
    var memSlotCursor = 0
    for (reg in 0 until regionCount) {
      val info = regions[reg]
      val mat = info.material
      regStartCell[reg] = info.startCellIndex
      regEndCell[reg] = info.endCellExclusive
      regMechOffset[reg] = mechParamCursor
      regMechCount[reg] = mat.mechanismCount
      mechParamCursor += mat.mechanismCount

      val k0 = mat.relaxedBulkModulusPa
      val rho = mat.densityKgPerM3
      for (i in info.startCellIndex until info.endCellExclusive) {
        val dxI = cellDx[i]
        val vI = crossSectionAreaM2 * dxI
        cellInvDx[i] = 1.0 / dxI
        cellVol[i] = vI
        cellK0[i] = k0
        cellHalfK0[i] = 0.5 * k0
        cellK0Vol[i] = k0 * vI
        cellHalfK0Vol[i] = 0.5 * k0 * vI
        cellQuarterRho[i] = 0.25 * rho
        cellCenters[i] = parameters.cellCenterPositionAt(i)
        cellMemOffset[i] = memSlotCursor
        memSlotCursor += mat.mechanismCount
      }
    }

    totalRegionMechs = mechParamCursor
    totalCellMemSlots = memSlotCursor
    deltaArr = DoubleArray(totalRegionMechs)
    invDeltaArr = DoubleArray(totalRegionMechs)
    tauArr = DoubleArray(totalRegionMechs)
    isPositiveStrength = BooleanArray(totalRegionMechs)

    aArr = DoubleArray(totalRegionMechs)
    gArr = DoubleArray(totalRegionMechs)
    sqrtQ00Arr = DoubleArray(totalRegionMechs)
    q01OverSqrtQ00Arr = DoubleArray(totalRegionMechs)
    schurQ11Arr = DoubleArray(totalRegionMechs)

    for (reg in 0 until regionCount) {
      val mat = regions[reg].material
      val base = regMechOffset[reg]
      for (k in 0 until mat.mechanismCount) {
        val pIdx = base + k
        val d = mat.strengthAt(k)
        val t = mat.relaxationTimeAt(k)
        deltaArr[pIdx] = d
        tauArr[pIdx] = t
        if (d > 0.0) {
          val invD = 1.0 / d
          require(invD.isFinite() && invD > 0.0) {
            "derived 1 / delta overflowed for region $reg mechanism $k (delta=$d)"
          }
          isPositiveStrength[pIdx] = true
          invDeltaArr[pIdx] = invD
        } else {
          isPositiveStrength[pIdx] = false
          invDeltaArr[pIdx] = 0.0
        }
      }
    }

    leftRhoDx = regions[0].material.densityKgPerM3 * cellDx[0]
    rightRhoDx = regions[regionCount - 1].material.densityKgPerM3 * cellDx[cellCount - 1]
    require(leftRhoDx.isFinite() && leftRhoDx > 0.0 && rightRhoDx.isFinite() && rightRhoDx > 0.0) {
      "boundary rho*dx must be finite and > 0"
    }

    initialM = DoubleArray(totalCellMemSlots)
    m = DoubleArray(totalCellMemSlots)
    workM = DoubleArray(totalCellMemSlots)

    initialState.copyStrainInto(initialE)
    initialState.copyVelocityInto(initialU)
    if (!leftIsFree) initialU[0] = 0.0
    if (!rightIsFree) initialU[cellCount] = 0.0
    for (i in 0 until cellCount) {
      initialState.copyCellMemoryInto(i, initialM, cellMemOffset[i])
    }

    initialE.copyInto(e)
    initialU.copyInto(u)
    initialM.copyInto(m)
    require(recomputePressure(e, m, p)) {
      "initial constitutive pressure overflowed or became non-finite"
    }

    val initEnergy = computeEnergy(e, u, m, 0.0, 0.0, 0.0, 0.0)
    require(initEnergy.isFinite()) {
      "initial layered relaxation energy must be finite (got $initEnergy)"
    }
    initialTotalEnergy = initEnergy.storedTotalEnergy
  }

  fun pressureAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return p[cellIndex]
  }

  fun strainAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return e[cellIndex]
  }

  fun velocityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds for $faceCount" }
    return u[faceIndex]
  }

  fun memoryAt(cellIndex: Int, mechanismIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    val count = regions[parameters.regionIndexForCell(cellIndex)].material.mechanismCount
    require(mechanismIndex in 0 until count) {
      "mechanismIndex $mechanismIndex out of bounds for cell $cellIndex (count=$count)"
    }
    return m[cellMemOffset[cellIndex] + mechanismIndex]
  }

  fun copyPressureInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    p.copyInto(target)
  }

  fun copyStrainInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    e.copyInto(target)
  }

  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == faceCount) { "target length (${target.size}) must equal faceCount ($faceCount)" }
    u.copyInto(target)
  }

  fun pressureCopy(): DoubleArray = p.copyOf()
  fun strainCopy(): DoubleArray = e.copyOf()
  fun velocityCopy(): DoubleArray = u.copyOf()

  /**
   * Computes cell stored energy density (`J/m³`):
   * `w_i = (K_{0,i} / 2)(e_i² + Σ_{Δ_k > 0} m_{k,i}² / Δ_k) + (ρ_i / 4)(u_i² + u_{i+1}²)`.
   * Summing `A Δx_i w_i` reproduces exact mass-weighted face kinetic energy across every
   * interior interface and open/radiating boundary half-cell.
   */
  fun copyEnergyDensityInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    for (reg in 0 until regionCount) {
      val mBase = regMechOffset[reg]
      val mCount = regMechCount[reg]
      for (i in regStartCell[reg] until regEndCell[reg]) {
        val ei = e[i]
        val slot = cellMemOffset[i]
        var memSum = 0.0
        for (k in 0 until mCount) {
          val pIdx = mBase + k
          if (isPositiveStrength[pIdx]) {
            val mk = m[slot + k]
            memSum += (mk * mk) * invDeltaArr[pIdx]
          }
        }
        val stored = cellHalfK0[i] * (ei * ei + memSum)
        val ul = u[i]
        val ur = u[i + 1]
        val kinetic = cellQuarterRho[i] * (ul * ul + ur * ur)
        val total = stored + kinetic
        require(total.isFinite()) { "energy density overflowed at cell $i" }
        target[i] = total
      }
    }
  }

  /**
   * Computes instantaneous local relaxation dissipation rate density per cell (`W/m³`):
   * `D_i = K_{0,i} Σ_{Δ_k > 0} m_{k,i}² / (Δ_k τ_k)`.
   */
  fun copyDissipationRateDensityInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    for (reg in 0 until regionCount) {
      val mBase = regMechOffset[reg]
      val mCount = regMechCount[reg]
      for (i in regStartCell[reg] until regEndCell[reg]) {
        val slot = cellMemOffset[i]
        var dSum = 0.0
        for (k in 0 until mCount) {
          val pIdx = mBase + k
          if (isPositiveStrength[pIdx]) {
            val mk = m[slot + k]
            dSum += (mk * mk) * (invDeltaArr[pIdx] / tauArr[pIdx])
          }
        }
        val rate = cellK0[i] * dSum
        require(rate.isFinite() && rate >= 0.0) { "dissipation rate density invalid at cell $i" }
        target[i] = if (rate == 0.0) 0.0 else rate
      }
    }
  }

  /**
   * Computes instantaneous acoustic intensity `I_j = p_j^{face} · u_j` (`W/m²`) at each face.
   * - Interior faces use distance-weighted linear interpolation
   *   `p_j^{face} = (Δx_j p_{j-1} + Δx_{j-1} p_j) / (Δx_{j-1} + Δx_j)` (reduces to `(p_{j-1}+p_j)/2`
   *   when adjacent cells share equal `Δx`).
   * - Ideal rigid and open endpoints report `0.0`.
   * - Radiating endpoints report `I_0 = -Z_rad,L u_0² <= 0` and `I_N = +Z_rad,R u_N² >= 0`.
   */
  fun copyIntensityInto(target: DoubleArray) {
    require(target.size == faceCount) { "target length (${target.size}) must equal faceCount ($faceCount)" }
    if (leftIsRadiating) {
      val i0 = -leftRadiationImpedancePaSPerM * u[0] * u[0]
      require(i0.isFinite()) { "acoustic intensity overflowed at left face 0" }
      target[0] = if (i0 == 0.0) 0.0 else i0
    } else {
      target[0] = 0.0
    }
    for (j in 1 until cellCount) {
      val dxL = cellDx[j - 1]
      val dxR = cellDx[j]
      val pFace = (dxR * p[j - 1] + dxL * p[j]) / (dxL + dxR)
      val intensity = pFace * u[j]
      require(intensity.isFinite()) { "acoustic intensity overflowed at face $j" }
      target[j] = if (intensity == 0.0) 0.0 else intensity
    }
    if (rightIsRadiating) {
      val uN = u[cellCount]
      val iN = rightRadiationImpedancePaSPerM * uN * uN
      require(iN.isFinite()) { "acoustic intensity overflowed at right face $cellCount" }
      target[cellCount] = if (iN == 0.0) 0.0 else iN
    } else {
      target[cellCount] = 0.0
    }
  }

  fun energyDensityCopy(): DoubleArray = DoubleArray(cellCount).also(::copyEnergyDensityInto)
  fun dissipationRateDensityCopy(): DoubleArray = DoubleArray(cellCount).also(::copyDissipationRateDensityInto)
  fun intensityCopy(): DoubleArray = DoubleArray(faceCount).also(::copyIntensityInto)

  fun energy(): LayeredRelaxationEnergy = computeEnergy(
    strain = e,
    velocity = u,
    memory = m,
    dissipation = cumulativeRelaxationDissipation,
    leftOutflow = leftBoundaryEnergyOutflow,
    rightOutflow = rightBoundaryEnergyOutflow,
    initialE = initialTotalEnergy,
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

  fun maxAbsStrain(): Double {
    var best = 0.0
    for (i in 0 until cellCount) {
      val a = abs(e[i])
      if (a > best) best = a
    }
    return best
  }

  /** Returns an immutable, defensively copied state snapshot. */
  fun snapshot(): LayeredRelaxationSnapshot = LayeredRelaxationSnapshot(
    timeSeconds = simulationTime,
    stepCount = stepCount,
    cellCount = cellCount,
    faceCount = faceCount,
    maxUnrelaxedSoundSpeedMPerS = maxUnrelaxedSoundSpeedMPerS,
    minDxMeters = minDxMeters,
    lastCourantNumber = lastCourantNumber,
    lastSubsteps = lastSubsteps,
    energy = energy(),
    maxAbsPressurePa = maxAbsPressure(),
    maxAbsVelocityMPerS = maxAbsVelocity(),
    maxAbsStrain = maxAbsStrain(),
    boundaryConditions = boundaryConditions,
    leftRadiationImpedancePaSPerM = leftRadiationImpedancePaSPerM,
    rightRadiationImpedancePaSPerM = rightRadiationImpedancePaSPerM,
    regions = regions,
    interfaces = interfaces,
    pressure = p,
    velocity = u,
    strain = e,
    energyDensity = energyDensityCopy(),
    dissipationRateDensity = dissipationRateDensityCopy(),
    intensity = intensityCopy(),
    cellCenters = cellCenters,
    facePositions = facePositions,
  )

  /** Restores all fields, memory variables, time, dissipation, outflows, and CFL telemetry. */
  fun reset() {
    initialE.copyInto(e)
    initialU.copyInto(u)
    if (!leftIsFree) u[0] = 0.0
    if (!rightIsFree) u[cellCount] = 0.0
    initialM.copyInto(m)
    recomputePressure(e, m, p)
    simulationTime = 0.0
    stepCount = 0L
    lastSubsteps = 0
    lastCourantNumber = 0.0
    cumulativeRelaxationDissipation = 0.0
    leftBoundaryEnergyOutflow = 0.0
    rightBoundaryEnergyOutflow = 0.0
  }

  /**
   * Advances strain, velocity, per-material memory variables, pressure, dissipation, and separate
   * left/right boundary energy outflows atomically by [dt] seconds using equal substepping
   * governed by `C_sub = c_{∞,max} · Δt_sub / Δx_min <= maxCourantNumber`.
   *
   * Returns `false` and preserves all committed state untouched on any invalid [dt], substep
   * budget overflow, time overflow, or non-finite intermediate/post-condition value.
   */
  fun step(dt: Double): Boolean {
    if (!dt.isFinite() || dt <= 0.0) return false

    val courantTotal = (maxUnrelaxedSoundSpeedMPerS * dt) / minDxMeters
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

    // Guard against 1-ULP rounding pushing C_sub above maxCourantNumber.
    while ((maxUnrelaxedSoundSpeedMPerS * (dt / substeps)) / minDxMeters > maxCourantNumber) {
      if (substeps >= maxInternalSubsteps) return false
      substeps++
    }

    val dtSub = dt / substeps
    val courantSub = (maxUnrelaxedSoundSpeedMPerS * dtSub) / minDxMeters
    if (!dtSub.isFinite() || dtSub <= 0.0 || !courantSub.isFinite() || courantSub > maxCourantNumber) {
      return false
    }

    val nextTime = simulationTime + dt
    if (!nextTime.isFinite()) return false

    val halfDt = 0.5 * dtSub
    if (!halfDt.isFinite() || halfDt <= 0.0) return false

    // Independent boundary half-kick coefficients (exact mass-weighted half-cells).
    val radBetaL = (halfDt * leftRadiationImpedancePaSPerM) / leftRhoDx
    val radInvDenomL = 1.0 / (1.0 + radBetaL)
    val radNumL = 1.0 - radBetaL
    val radPressL = dtSub / leftRhoDx
    val radEnergyL = halfDt * crossSectionAreaM2 * leftRadiationImpedancePaSPerM

    val radBetaR = (halfDt * rightRadiationImpedancePaSPerM) / rightRhoDx
    val radInvDenomR = 1.0 / (1.0 + radBetaR)
    val radNumR = 1.0 - radBetaR
    val radPressR = dtSub / rightRhoDx
    val radEnergyR = halfDt * crossSectionAreaM2 * rightRadiationImpedancePaSPerM

    if (leftIsRadiating) {
      if (!radBetaL.isFinite() || radBetaL < 0.0 || !radInvDenomL.isFinite() ||
        !radNumL.isFinite() || !radPressL.isFinite() || !radEnergyL.isFinite() || radEnergyL < 0.0
      ) {
        return false
      }
    }
    if (rightIsRadiating) {
      if (!radBetaR.isFinite() || radBetaR < 0.0 || !radInvDenomR.isFinite() ||
        !radNumR.isFinite() || !radPressR.isFinite() || !radEnergyR.isFinite() || radEnergyR < 0.0
      ) {
        return false
      }
    }

    // Precompute exact exponential memory and Gram-matrix dissipation coefficients for every mechanism.
    for (pIdx in 0 until totalRegionMechs) {
      if (!isPositiveStrength[pIdx]) {
        aArr[pIdx] = 1.0
        gArr[pIdx] = 0.0
        sqrtQ00Arr[pIdx] = 0.0
        q01OverSqrtQ00Arr[pIdx] = 0.0
        schurQ11Arr[pIdx] = 0.0
        continue
      }
      val x = dtSub / tauArr[pIdx]
      if (!x.isFinite() || x < 0.0) return false
      val delta = deltaArr[pIdx]

      val a: Double
      val phi1: Double
      val q00: Double
      val q01: Double
      val q11: Double
      if (x == 0.0) {
        a = 1.0
        phi1 = 1.0
        q00 = 0.0
        q01 = 0.0
        q11 = 0.0
      } else if (x < 1e-3) {
        // High-precision Taylor expansions matching Stage 6Z (prevents cancellation as h / tau -> 0).
        a = exp(-x)
        phi1 = 1.0 - x * (0.5 - x * (ONE_SIXTH - x * (ONE_24TH - x * ONE_120TH)))
        q00 = x * (1.0 - x * (1.0 - x * (TWO_THIRDS - x * (ONE_THIRD - x * TWO_FIFTEENTHS))))
        q01 = x * (0.5 - x * (0.5 - x * (SEVEN_24THS - x * ONE_EIGHTH)))
        q11 = x * (ONE_THIRD - x * (0.25 - x * (SEVEN_60THS - x * ONE_24TH)))
      } else {
        a = exp(-x)
        val c1 = -expm1(-x) / x
        val c2 = -expm1(-2.0 * x) / (2.0 * x)
        phi1 = c1
        q00 = -0.5 * expm1(-2.0 * x)
        q01 = max(0.0, c1 - c2)
        q11 = max(0.0, (1.0 - 2.0 * c1 + c2) / x)
      }

      val g = delta * phi1
      if (!a.isFinite() || !g.isFinite() || !q00.isFinite() || !q01.isFinite() || !q11.isFinite()) {
        return false
      }
      aArr[pIdx] = a
      gArr[pIdx] = g
      if (q00 > 0.0) {
        val sq00 = sqrt(q00)
        val q01Ratio = q01 / sq00
        val schur = max(0.0, q11 - q01Ratio * q01Ratio)
        sqrtQ00Arr[pIdx] = sq00
        q01OverSqrtQ00Arr[pIdx] = q01Ratio
        schurQ11Arr[pIdx] = schur
      } else {
        sqrtQ00Arr[pIdx] = 0.0
        q01OverSqrtQ00Arr[pIdx] = 0.0
        schurQ11Arr[pIdx] = 0.0
      }
    }

    // Copy committed state into transactional scratch buffers.
    e.copyInto(workE)
    p.copyInto(workP)
    u.copyInto(workU)
    if (!leftIsFree) workU[0] = 0.0
    if (!rightIsFree) workU[cellCount] = 0.0
    m.copyInto(workM)

    var substepDissipation = 0.0
    var substepLeftOutflow = 0.0
    var substepRightOutflow = 0.0
    val n = cellCount

    for (s in 0 until substeps) {
      // 1. Kick 1: half-step velocity update using dual finite-volume face masses M_j.
      when (leftEnd) {
        RelaxationEndCondition.RIGID_CLOSED -> {
          workU[0] = 0.0
        }
        RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> {
          val uHalf0 = workU[0] - radPressL * workP[0]
          if (!uHalf0.isFinite()) return false
          workU[0] = uHalf0
        }
        RelaxationEndCondition.RADIATING_CHARACTERISTIC -> {
          val uOld0 = workU[0]
          val uHalf0 = (radNumL * uOld0 - radPressL * workP[0]) * radInvDenomL
          if (!uHalf0.isFinite()) return false
          val uBar0 = 0.5 * (uOld0 + uHalf0)
          val dOut0 = radEnergyL * (uBar0 * uBar0)
          if (!dOut0.isFinite() || dOut0 < 0.0) return false
          workU[0] = uHalf0
          substepLeftOutflow += dOut0
          if (!substepLeftOutflow.isFinite()) return false
        }
      }

      for (j in 1 until n) {
        val uHalf = workU[j] - (halfDt * faceInvMassPerArea[j]) * (workP[j] - workP[j - 1])
        if (!uHalf.isFinite()) return false
        workU[j] = uHalf
      }

      when (rightEnd) {
        RelaxationEndCondition.RIGID_CLOSED -> {
          workU[n] = 0.0
        }
        RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> {
          val uHalfN = workU[n] + radPressR * workP[n - 1]
          if (!uHalfN.isFinite()) return false
          workU[n] = uHalfN
        }
        RelaxationEndCondition.RADIATING_CHARACTERISTIC -> {
          val uOldN = workU[n]
          val uHalfN = (radNumR * uOldN + radPressR * workP[n - 1]) * radInvDenomR
          if (!uHalfN.isFinite()) return false
          val uBarN = 0.5 * (uOldN + uHalfN)
          val dOutN = radEnergyR * (uBarN * uBarN)
          if (!dOutN.isFinite() || dOutN < 0.0) return false
          workU[n] = uHalfN
          substepRightOutflow += dOutN
          if (!substepRightOutflow.isFinite()) return false
        }
      }

      // 2. Drift strain, 3. Exact exponential memory update + Gram-matrix dissipation, 4. Pressure.
      var subDiss = 0.0
      for (reg in 0 until regionCount) {
        val start = regStartCell[reg]
        val end = regEndCell[reg]
        val mBase = regMechOffset[reg]
        val mCount = regMechCount[reg]

        for (i in start until end) {
          val de = -(dtSub * cellInvDx[i]) * (workU[i + 1] - workU[i])
          val eNew = workE[i] + de
          if (!de.isFinite() || !eNew.isFinite()) return false
          workE[i] = eNew

          val slot = cellMemOffset[i]
          var mSum = 0.0
          var cellDiss = 0.0
          for (k in 0 until mCount) {
            val pIdx = mBase + k
            if (!isPositiveStrength[pIdx]) continue
            val mIdx = slot + k
            val mOld = workM[mIdx]
            val mNew = aArr[pIdx] * mOld + gArr[pIdx] * de
            if (!mNew.isFinite()) return false
            workM[mIdx] = mNew
            mSum += mNew

            val sq00 = sqrtQ00Arr[pIdx]
            if (sq00 > 0.0) {
              val deltaDe = deltaArr[pIdx] * de
              val t1 = sq00 * mOld + q01OverSqrtQ00Arr[pIdx] * deltaDe
              val qTerm = (t1 * t1 + schurQ11Arr[pIdx] * (deltaDe * deltaDe)) * invDeltaArr[pIdx]
              if (!qTerm.isFinite() || qTerm < 0.0) return false
              cellDiss += qTerm
            }
          }

          val pNew = cellK0[i] * (eNew + mSum)
          if (!pNew.isFinite()) return false
          workP[i] = pNew

          if (cellDiss > 0.0) {
            val dQ = cellK0Vol[i] * cellDiss
            if (!dQ.isFinite() || dQ < 0.0) return false
            subDiss += dQ
            if (!subDiss.isFinite()) return false
          }
        }
      }
      substepDissipation += subDiss
      if (!substepDissipation.isFinite()) return false

      // 5. Kick 2: second half-step velocity update from updated pressure field p^{n+1}.
      when (leftEnd) {
        RelaxationEndCondition.RIGID_CLOSED -> {
          workU[0] = 0.0
        }
        RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> {
          val uNew0 = workU[0] - radPressL * workP[0]
          if (!uNew0.isFinite()) return false
          workU[0] = uNew0
        }
        RelaxationEndCondition.RADIATING_CHARACTERISTIC -> {
          val uOld0 = workU[0]
          val uNew0 = (radNumL * uOld0 - radPressL * workP[0]) * radInvDenomL
          if (!uNew0.isFinite()) return false
          val uBar0 = 0.5 * (uOld0 + uNew0)
          val dOut0 = radEnergyL * (uBar0 * uBar0)
          if (!dOut0.isFinite() || dOut0 < 0.0) return false
          workU[0] = uNew0
          substepLeftOutflow += dOut0
          if (!substepLeftOutflow.isFinite()) return false
        }
      }

      for (j in 1 until n) {
        val uNew = workU[j] - (halfDt * faceInvMassPerArea[j]) * (workP[j] - workP[j - 1])
        if (!uNew.isFinite()) return false
        workU[j] = uNew
      }

      when (rightEnd) {
        RelaxationEndCondition.RIGID_CLOSED -> {
          workU[n] = 0.0
        }
        RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> {
          val uNewN = workU[n] + radPressR * workP[n - 1]
          if (!uNewN.isFinite()) return false
          workU[n] = uNewN
        }
        RelaxationEndCondition.RADIATING_CHARACTERISTIC -> {
          val uOldN = workU[n]
          val uNewN = (radNumR * uOldN + radPressR * workP[n - 1]) * radInvDenomR
          if (!uNewN.isFinite()) return false
          val uBarN = 0.5 * (uOldN + uNewN)
          val dOutN = radEnergyR * (uBarN * uBarN)
          if (!dOutN.isFinite() || dOutN < 0.0) return false
          workU[n] = uNewN
          substepRightOutflow += dOutN
          if (!substepRightOutflow.isFinite()) return false
        }
      }
    }

    val nextDiss = cumulativeRelaxationDissipation + substepDissipation
    val nextLeftOut = leftBoundaryEnergyOutflow + substepLeftOutflow
    val nextRightOut = rightBoundaryEnergyOutflow + substepRightOutflow
    if (!nextDiss.isFinite() || nextDiss < cumulativeRelaxationDissipation) return false
    if (!nextLeftOut.isFinite() || nextLeftOut < leftBoundaryEnergyOutflow) return false
    if (!nextRightOut.isFinite() || nextRightOut < rightBoundaryEnergyOutflow) return false

    val nextEnergy = computeEnergy(workE, workU, workM, nextDiss, nextLeftOut, nextRightOut, initialTotalEnergy)
    if (!nextEnergy.isFinite()) return false

    // Atomic commit.
    workE.copyInto(e)
    workP.copyInto(p)
    workU.copyInto(u)
    if (!leftIsFree) u[0] = 0.0
    if (!rightIsFree) u[n] = 0.0
    workM.copyInto(m)
    simulationTime = nextTime
    stepCount++
    lastSubsteps = substeps
    lastCourantNumber = courantSub
    cumulativeRelaxationDissipation = nextDiss
    leftBoundaryEnergyOutflow = nextLeftOut
    rightBoundaryEnergyOutflow = nextRightOut
    return true
  }

  private fun recomputePressure(
    strain: DoubleArray,
    memory: DoubleArray,
    outPressure: DoubleArray,
  ): Boolean {
    for (reg in 0 until regionCount) {
      val mBase = regMechOffset[reg]
      val mCount = regMechCount[reg]
      for (i in regStartCell[reg] until regEndCell[reg]) {
        val slot = cellMemOffset[i]
        var mSum = 0.0
        for (k in 0 until mCount) {
          if (isPositiveStrength[mBase + k]) {
            mSum += memory[slot + k]
          }
        }
        val pi = cellK0[i] * (strain[i] + mSum)
        if (!pi.isFinite()) return false
        outPressure[i] = pi
      }
    }
    return true
  }

  private fun computeEnergy(
    strain: DoubleArray,
    velocity: DoubleArray,
    memory: DoubleArray,
    dissipation: Double,
    leftOutflow: Double,
    rightOutflow: Double,
    initialE: Double,
  ): LayeredRelaxationEnergy {
    var strainE = 0.0
    var memE = 0.0
    for (reg in 0 until regionCount) {
      val mBase = regMechOffset[reg]
      val mCount = regMechCount[reg]
      for (i in regStartCell[reg] until regEndCell[reg]) {
        val ei = strain[i]
        val eTerm = cellHalfK0Vol[i] * (ei * ei)
        if (!eTerm.isFinite()) return INFINITE_ENERGY
        strainE += eTerm
        if (!strainE.isFinite()) return INFINITE_ENERGY

        val slot = cellMemOffset[i]
        var memSum = 0.0
        for (k in 0 until mCount) {
          val pIdx = mBase + k
          if (!isPositiveStrength[pIdx]) continue
          val mk = memory[slot + k]
          val mTerm = (mk * mk) * invDeltaArr[pIdx]
          if (!mTerm.isFinite()) return INFINITE_ENERGY
          memSum += mTerm
          if (!memSum.isFinite()) return INFINITE_ENERGY
        }
        if (memSum > 0.0) {
          val cellMemE = cellHalfK0Vol[i] * memSum
          if (!cellMemE.isFinite()) return INFINITE_ENERGY
          memE += cellMemE
          if (!memE.isFinite()) return INFINITE_ENERGY
        }
      }
    }

    var ke = 0.0
    val halfArea = 0.5 * crossSectionAreaM2
    if (leftIsFree) {
      val u0 = velocity[0]
      val t = halfArea * faceMassPerArea[0] * (u0 * u0)
      if (!t.isFinite()) return INFINITE_ENERGY
      ke += t
    }
    for (j in 1 until cellCount) {
      val uj = velocity[j]
      val t = halfArea * faceMassPerArea[j] * (uj * uj)
      if (!t.isFinite()) return INFINITE_ENERGY
      ke += t
      if (!ke.isFinite()) return INFINITE_ENERGY
    }
    if (rightIsFree) {
      val uN = velocity[cellCount]
      val t = halfArea * faceMassPerArea[cellCount] * (uN * uN)
      if (!t.isFinite()) return INFINITE_ENERGY
      ke += t
      if (!ke.isFinite()) return INFINITE_ENERGY
    }

    val stored = ke + strainE + memE
    return LayeredRelaxationEnergy(
      kineticEnergy = ke,
      strainEnergy = strainE,
      relaxationMemoryEnergy = memE,
      storedTotalEnergy = stored,
      cumulativeRelaxationDissipation = dissipation,
      leftBoundaryEnergyOutflow = leftOutflow,
      rightBoundaryEnergyOutflow = rightOutflow,
      initialTotalEnergy = initialE,
    )
  }

  companion object {
    private const val ONE_SIXTH = 1.0 / 6.0
    private const val ONE_24TH = 1.0 / 24.0
    private const val ONE_120TH = 1.0 / 120.0
    private const val TWO_THIRDS = 2.0 / 3.0
    private const val TWO_FIFTEENTHS = 2.0 / 15.0
    private const val SEVEN_24THS = 7.0 / 24.0
    private const val ONE_EIGHTH = 1.0 / 8.0
    private const val ONE_THIRD = 1.0 / 3.0
    private const val SEVEN_60THS = 7.0 / 60.0

    private val INFINITE_ENERGY = LayeredRelaxationEnergy(
      kineticEnergy = Double.POSITIVE_INFINITY,
      strainEnergy = Double.POSITIVE_INFINITY,
      relaxationMemoryEnergy = Double.POSITIVE_INFINITY,
      storedTotalEnergy = Double.POSITIVE_INFINITY,
      cumulativeRelaxationDissipation = Double.POSITIVE_INFINITY,
      leftBoundaryEnergyOutflow = Double.POSITIVE_INFINITY,
      rightBoundaryEnergyOutflow = Double.POSITIVE_INFINITY,
      initialTotalEnergy = Double.POSITIVE_INFINITY,
    )
  }
}
