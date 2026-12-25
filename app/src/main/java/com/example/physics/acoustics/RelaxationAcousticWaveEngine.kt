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
 * acoustic wave propagation in a homogeneous causal multi-relaxation medium (Stage 6W model).
 *
 * **Governing equations (compression strain `e`, particle velocity `u`, memory variables `m_r`):**
 * ```
 * ∂u/∂t   = -(1 / ρ) ∂p/∂x
 * ∂e/∂t   = -∂u/∂x
 * ∂m_r/∂t = Δ_r (∂e/∂t) - m_r / τ_r
 * p       = K₀ (e + Σ_r m_r),    K₀ = ρ c₀²
 * ```
 *
 * **Exact equivalence with Stage 6W frequency-domain bulk modulus (`e^{+jωt}` convention):**
 * Substituting `e(t) = ê e^{+jωt}`, `m_r(t) = m̂_r e^{+jωt}`, `p(t) = p̂ e^{+jωt}`:
 * ```
 * jω m̂_r = jω Δ_r ê - m̂_r / τ_r  ⇒  m̂_r = Δ_r [jωτ_r / (1 + jωτ_r)] ê
 * p̂      = K₀ [1 + Σ_r Δ_r jωτ_r / (1 + jωτ_r)] ê  =  K*(ω) ê
 * ```
 * Forward-propagating plane waves `e^{-jk*x}` satisfy `k*(ω) = ω √(ρ / K*(ω))` and
 * `Z*(ω) = √(ρ K*(ω))`, matching [AcousticRelaxationAnalysis] identically.
 *
 * **Staggered spatial grid:**
 * - Cell centers `x_i = (i + ½) Δx`: `e_i`, `p_i`, and `m_{r,i}` (`i = 0 .. N − 1`).
 * - Cell faces `x_j = j Δx`: `u_j` (`j = 0 .. N`).
 *
 * **Symmetric Velocity-Verlet / leapfrog integration with exact exponential memory update:**
 * Over each internal substep `h = Δt / S` satisfying `C_sub = c_∞ h / Δx ≤ maxCourantNumber`:
 * 1. Kick 1: `u^{half} = u^n - (h / (2ρ)) G(p^n)` (rigid `u = 0`; open ghost `p_{-1}=-p_0`, `p_N=-p_{N-1}`).
 * 2. Drift strain: `e^{n+1} = e^n - (h / Δx) (u_{i+1}^{half} - u_i^{half})`.
 * 3. Exact exponential memory update (piecewise-constant strain rate `ė = (e^{n+1} - e^n) / h`):
 *    ```
 *    a_r = exp(-h / τ_r)
 *    m_r^{n+1} = a_r m_r^n + Δ_r φ₁(-h / τ_r) (e^{n+1} - e^n),   φ₁(-x) = (1 - e^{-x}) / x
 *    ```
 * 4. Constitutive pressure: `p^{n+1} = K₀ (e^{n+1} + Σ_r m_r^{n+1})`.
 * 5. Kick 2: `u^{n+1} = u^{half} - (h / (2ρ)) G(p^{n+1})`.
 *
 * **Temporal accuracy & assumptions:**
 * - Spatial staggered differences are second-order `O(Δx²)`.
 * - For lossless media (`Δ_r = 0`), reduces identically to Stage 6R second-order symplectic
 *   Velocity Verlet (`m_r ≡ 0`).
 * - For lossy media (`Δ_r > 0`), the exact exponential memory update uses the midpoint
 *   piecewise-constant strain rate `ė = (e^{n+1} - e^n) / h = e'(t_{n+1/2}) + O(h²)`. Because the
 *   leading `O(h²)` Duhamel integral residual cancels, this scheme is unconditionally stable across
 *   all positive `τ_r ∈ (0, ∞)` with instantaneous effective stiffness bounded in `[K₀, K_∞]`,
 *   **locally third-order `O(h³)`**, and **globally second-order `O(h²)`** in `(e, u, m)` for fixed
 *   `τ_r > 0` across `h ≪ τ_r`, `h ~ τ_r`, and multiple mixed mechanisms. In the stiff regime
 *   `h > τ_r`, it remains unconditionally stable and converges monotonically to `O(h²)` under step
 *   refinement without clamping or artificial damping.
 * - **Physical relaxation dissipation** is accumulated from the exact analytical integral of
 *   `D = K₀ Σ_{Δ_r > 0} m_r(t)² / (Δ_r τ_r)` over each substep using a Gram-matrix-positive
 *   quadratic form (`q00, q01, q11`). It is strictly non-negative, monotonic, zero for lossless
 *   materials, and never conflated with mechanical discretization drift or boundary outflow.
 *
 * **Boundary conditions & energy outflow:**
 * - [RelaxationEndCondition.RIGID_CLOSED]: exact Stage 6R rigid wall (`u = 0`, `R_p = +1`).
 *   Zero boundary energy outflow.
 * - [RelaxationEndCondition.OPEN_PRESSURE_RELEASE]: exact Stage 6R ideal pressure-release open end
 *   (`p' = 0` via antisymmetric ghost pressure, zero radiation impedance, `R_p = -1`). Zero net
 *   energy outflow (`p_face = 0 ⇒ P_out = 0`).
 * - [RelaxationEndCondition.RADIATING_CHARACTERISTIC]: local first-order characteristic impedance
 *   termination with real reference impedance `Z_rad = parameters.radiationImpedancePaSPerM > 0`:
 *   `p_face(L) = +Z_rad u_N` (right), `p_face(0) = -Z_rad u_0` (left). Integrated via symmetric
 *   Crank–Nicolson half-kicks (`β = h Z_rad / (2 ρ Δx)`):
 *   ```
 *   u_N* = ((1 - β) u_N + (h / (ρ Δx)) p_{N-1}) / (1 + β)
 *   u_0* = ((1 - β) u_0 - (h / (ρ Δx)) p_0)     / (1 + β)
 *   ```
 *   Each half-kick satisfies the exact discrete outward power identity
 *   `ΔE_out = A (h/2) Z_rad ū² ≥ 0` with `ū = (u + u*) / 2`, guaranteeing strict passivity for all
 *   `Z_rad > 0` and `h > 0`. This local real-impedance termination is exact in the continuous limit
 *   for non-dispersive media (`Z_rad = Z₀`) and **approximate** for dispersive relaxation media
 *   (where exact absorption of complex `Z*(ω)` requires a nonlocal time-domain convolution).
 *
 * Zero Android, AndroidX, Compose, AWT, or Swing dependencies.
 */
class RelaxationAcousticWaveEngine(
  val parameters: RelaxationAcousticDuctParameters,
  initialState: RelaxationAcousticInitialState,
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
    require(initialState.mechanismCount == parameters.mechanismCount) {
      "initialState mechanismCount (${initialState.mechanismCount}) must match material (${parameters.mechanismCount})"
    }
    require(initialState.relaxationBoundaryConditions == parameters.relaxationBoundaryConditions) {
      "initialState boundaryConditions (${initialState.relaxationBoundaryConditions.label}) must match parameters (${parameters.relaxationBoundaryConditions.label})"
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
    val mat = parameters.material
    for (r in 0 until parameters.mechanismCount) {
      if (mat.strengthAt(r) == 0.0) {
        for (i in 0 until parameters.cellCount) {
          require(initialState.memoryAt(r, i) == 0.0) {
            "zero-strength mechanism $r requires zero initial memory m[$r][$i] (got ${initialState.memoryAt(r, i)})"
          }
        }
      }
    }
  }

  /** Underlying Stage 6W causal multi-relaxation material descriptor. */
  val material: AcousticRelaxationMaterial = parameters.material

  /** Active Stage 6R-compatible boundary condition property (preserved for backwards compatibility). */
  val boundaryConditions: AcousticBoundaryConditions = parameters.boundaryConditions

  /** Authoritative Stage 6Z.1 endpoint termination pair (rigid, open, or radiating). */
  val relaxationBoundaryConditions: RelaxationAcousticBoundaryConditions =
    parameters.relaxationBoundaryConditions

  /** Real characteristic radiation impedance `Z_rad > 0` (`Pa·s/m`) used at radiating endpoints. */
  val radiationImpedancePaSPerM: Double = parameters.radiationImpedancePaSPerM

  /** Number of pressure/strain cells `N`. */
  val cellCount: Int = parameters.cellCount

  /** Number of particle-velocity faces `N + 1`. */
  val faceCount: Int = parameters.faceCount

  /** Number of relaxation mechanisms `M >= 1`. */
  val mechanismCount: Int = parameters.mechanismCount

  /** Uniform spatial grid width `Δx = L / N` (`m`). */
  val dx: Double = parameters.dx

  /** Duct cross-sectional area `A` (`m²`). */
  val crossSectionAreaM2: Double = parameters.crossSectionAreaM2

  /** Equilibrium density `ρ` (`kg/m³`). */
  val densityKgPerM3: Double = parameters.densityKgPerM3

  /** Relaxed (low-frequency) sound speed `c₀` (`m/s`). */
  val relaxedSoundSpeedMPerS: Double = parameters.relaxedSoundSpeedMPerS

  /** Unrelaxed (high-frequency) sound speed `c_∞ = c₀ √(1 + Σ Δᵢ)` (`m/s`) governing CFL. */
  val unrelaxedSoundSpeedMPerS: Double = parameters.unrelaxedSoundSpeedMPerS

  /** Relaxed bulk modulus `K₀ = ρ c₀²` (`Pa`). */
  val relaxedBulkModulusPa: Double = parameters.relaxedBulkModulusPa

  /** Unrelaxed bulk modulus `K_∞ = K₀ (1 + Σ Δᵢ)` (`Pa`). */
  val unrelaxedBulkModulusPa: Double = parameters.unrelaxedBulkModulusPa

  private val leftEnd: RelaxationEndCondition = relaxationBoundaryConditions.left
  private val rightEnd: RelaxationEndCondition = relaxationBoundaryConditions.right
  private val leftIsFree: Boolean = leftEnd != RelaxationEndCondition.RIGID_CLOSED
  private val rightIsFree: Boolean = rightEnd != RelaxationEndCondition.RIGID_CLOSED
  private val leftIsRadiating: Boolean = leftEnd == RelaxationEndCondition.RADIATING_CHARACTERISTIC
  private val rightIsRadiating: Boolean = rightEnd == RelaxationEndCondition.RADIATING_CHARACTERISTIC
  private val invDx: Double = 1.0 / dx
  private val cellVolume: Double = crossSectionAreaM2 * dx
  private val halfK0CellVol: Double = 0.5 * relaxedBulkModulusPa * cellVolume
  private val halfRhoCellVol: Double = 0.5 * densityKgPerM3 * cellVolume
  private val quarterRho: Double = 0.25 * densityKgPerM3
  private val halfK0: Double = 0.5 * relaxedBulkModulusPa

  // Material parameter arrays (avoiding division by zero for zero-strength mechanisms).
  private val deltaArr = DoubleArray(mechanismCount)
  private val invDeltaArr = DoubleArray(mechanismCount)
  private val tauArr = DoubleArray(mechanismCount)
  private val isPositiveStrength = BooleanArray(mechanismCount)

  // Precomputed per-outer-step exponential and dissipation Gram-matrix coefficients.
  private val aArr = DoubleArray(mechanismCount)
  private val gArr = DoubleArray(mechanismCount)
  private val sqrtQ00Arr = DoubleArray(mechanismCount)
  private val q01OverSqrtQ00Arr = DoubleArray(mechanismCount)
  private val schurQ11Arr = DoubleArray(mechanismCount)

  // Preallocated state and transactional scratch buffers (zero allocation in step()).
  private val initialE = DoubleArray(cellCount)
  private val initialU = DoubleArray(faceCount)
  private val initialM = Array(mechanismCount) { DoubleArray(cellCount) }

  private val e = DoubleArray(cellCount)
  private val p = DoubleArray(cellCount)
  private val u = DoubleArray(faceCount)
  private val m = Array(mechanismCount) { DoubleArray(cellCount) }

  private val workE = DoubleArray(cellCount)
  private val workP = DoubleArray(cellCount)
  private val workU = DoubleArray(faceCount)
  private val workM = Array(mechanismCount) { DoubleArray(cellCount) }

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

  /** Governing unrelaxed Courant number `C = c_∞ · Δt_sub / Δx` on the last accepted [step]. */
  var lastCourantNumber: Double = 0.0
    private set

  /** Monotonically accumulated exact constitutive relaxation dissipation (`J`, `>= 0`). */
  var cumulativeRelaxationDissipation: Double = 0.0
    private set

  /** Cumulative net acoustic energy outflow across duct boundaries (`J`). */
  var cumulativeBoundaryEnergyOutflow: Double = 0.0
    private set

  init {
    for (r in 0 until mechanismCount) {
      val d = material.strengthAt(r)
      val t = material.relaxationTimeAt(r)
      deltaArr[r] = d
      tauArr[r] = t
      if (d > 0.0) {
        val invD = 1.0 / d
        require(invD.isFinite() && invD > 0.0) {
          "derived 1 / delta overflowed for mechanism $r (delta=$d)"
        }
        isPositiveStrength[r] = true
        invDeltaArr[r] = invD
      } else {
        isPositiveStrength[r] = false
        invDeltaArr[r] = 0.0
      }
    }

    initialState.copyStrainInto(initialE)
    initialState.copyVelocityInto(initialU)
    if (!leftIsFree) initialU[0] = 0.0
    if (!rightIsFree) initialU[cellCount] = 0.0
    for (r in 0 until mechanismCount) {
      initialState.copyMemoryInto(r, initialM[r])
      if (!isPositiveStrength[r]) {
        initialM[r].fill(0.0)
      }
    }

    initialE.copyInto(e)
    initialU.copyInto(u)
    for (r in 0 until mechanismCount) {
      initialM[r].copyInto(m[r])
    }
    require(recomputePressure(e, m, p)) {
      "initial constitutive pressure overflowed or became non-finite"
    }

    val initEnergy = computeEnergy(e, u, m, 0.0, 0.0, 0.0)
    require(initEnergy.isFinite()) {
      "initial relaxation acoustic energy must be finite (got $initEnergy)"
    }
    initialTotalEnergy = initEnergy.storedTotalEnergy
  }

  /** Committed acoustic pressure perturbation `p'_i` (`Pa`) at cell center [cellIndex]. */
  fun pressureAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return p[cellIndex]
  }

  /** Committed compression strain `e_i` (dimensionless) at cell center [cellIndex]. */
  fun strainAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return e[cellIndex]
  }

  /** Committed longitudinal particle velocity `u_j` (`m/s`) at face [faceIndex]. */
  fun velocityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds for $faceCount" }
    return u[faceIndex]
  }

  /** Committed relaxation memory variable `m_{r,i}` at [mechanismIndex], [cellIndex]. */
  fun memoryAt(mechanismIndex: Int, cellIndex: Int): Double {
    require(mechanismIndex in 0 until mechanismCount) { "mechanismIndex $mechanismIndex out of bounds for $mechanismCount" }
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return m[mechanismIndex][cellIndex]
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

  fun copyMemoryInto(mechanismIndex: Int, target: DoubleArray) {
    require(mechanismIndex in 0 until mechanismCount) { "mechanismIndex $mechanismIndex out of bounds for $mechanismCount" }
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    m[mechanismIndex].copyInto(target)
  }

  /**
   * Computes local stored energy density per cell (`J/m³`):
   * `w_i = (K₀ / 2)(e_i² + Σ_{Δ_r > 0} m_{r,i}² / Δ_r) + (ρ / 4)(u_i² + u_{i+1}²)`.
   */
  fun copyEnergyDensityInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    for (i in 0 until cellCount) {
      val ei = e[i]
      var memSum = 0.0
      for (r in 0 until mechanismCount) {
        if (isPositiveStrength[r]) {
          val mr = m[r][i]
          memSum += (mr * mr) * invDeltaArr[r]
        }
      }
      val stored = halfK0 * (ei * ei + memSum)
      val ul = u[i]
      val ur = u[i + 1]
      val kinetic = quarterRho * (ul * ul + ur * ur)
      val total = stored + kinetic
      require(total.isFinite()) { "energy density overflowed at cell $i" }
      target[i] = total
    }
  }

  /**
   * Computes instantaneous local relaxation dissipation rate density per cell (`W/m³`):
   * `D_i = K₀ Σ_{Δ_r > 0} m_{r,i}² / (Δ_r τ_r)`.
   */
  fun copyDissipationRateDensityInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    for (i in 0 until cellCount) {
      var dSum = 0.0
      for (r in 0 until mechanismCount) {
        if (isPositiveStrength[r]) {
          val mr = m[r][i]
          dSum += (mr * mr) * (invDeltaArr[r] / tauArr[r])
        }
      }
      val rate = relaxedBulkModulusPa * dSum
      require(rate.isFinite() && rate >= 0.0) { "dissipation rate density invalid at cell $i" }
      target[i] = if (rate == 0.0) 0.0 else rate
    }
  }

  /**
   * Computes instantaneous acoustic intensity `I_j = p_j^{face} · u_j` (`W/m²`) at each face.
   * - Ideal rigid (`u = 0`) and ideal pressure-release open (`p_face = 0`) endpoints carry `0.0`.
   * - Radiating left endpoint (`x = 0`) reports `I_0 = -Z_rad u_0² <= 0` (outward in `-x`).
   * - Radiating right endpoint (`x = L`) reports `I_N = +Z_rad u_N² >= 0` (outward in `+x`).
   */
  fun copyIntensityInto(target: DoubleArray) {
    require(target.size == faceCount) { "target length (${target.size}) must equal faceCount ($faceCount)" }
    if (leftIsRadiating) {
      val i0 = -radiationImpedancePaSPerM * u[0] * u[0]
      require(i0.isFinite()) { "acoustic intensity overflowed at left boundary face 0" }
      target[0] = if (i0 == 0.0) 0.0 else i0
    } else {
      target[0] = 0.0
    }
    for (j in 1 until cellCount) {
      val intensity = 0.5 * (p[j - 1] + p[j]) * u[j]
      require(intensity.isFinite()) { "acoustic intensity overflowed at face $j" }
      target[j] = if (intensity == 0.0) 0.0 else intensity
    }
    if (rightIsRadiating) {
      val uN = u[cellCount]
      val iN = radiationImpedancePaSPerM * uN * uN
      require(iN.isFinite()) { "acoustic intensity overflowed at right boundary face $cellCount" }
      target[cellCount] = if (iN == 0.0) 0.0 else iN
    } else {
      target[cellCount] = 0.0
    }
  }

  fun pressureCopy(): DoubleArray = p.copyOf()
  fun strainCopy(): DoubleArray = e.copyOf()
  fun velocityCopy(): DoubleArray = u.copyOf()
  fun memoryCopy(mechanismIndex: Int): DoubleArray {
    require(mechanismIndex in 0 until mechanismCount) { "mechanismIndex $mechanismIndex out of bounds for $mechanismCount" }
    return m[mechanismIndex].copyOf()
  }

  fun energyDensityCopy(): DoubleArray = DoubleArray(cellCount).also(::copyEnergyDensityInto)
  fun dissipationRateDensityCopy(): DoubleArray = DoubleArray(cellCount).also(::copyDissipationRateDensityInto)
  fun intensityCopy(): DoubleArray = DoubleArray(faceCount).also(::copyIntensityInto)

  /** Returns the current discrete energy and dissipation breakdown (`J`). */
  fun energy(): RelaxationAcousticEnergy = computeEnergy(
    strain = e,
    velocity = u,
    memory = m,
    dissipation = cumulativeRelaxationDissipation,
    outflow = cumulativeBoundaryEnergyOutflow,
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
  fun snapshot(): RelaxationAcousticSnapshot = RelaxationAcousticSnapshot(
    timeSeconds = simulationTime,
    stepCount = stepCount,
    cellCount = cellCount,
    faceCount = faceCount,
    mechanismCount = mechanismCount,
    dx = dx,
    relaxedSoundSpeedMPerS = relaxedSoundSpeedMPerS,
    unrelaxedSoundSpeedMPerS = unrelaxedSoundSpeedMPerS,
    relaxedBulkModulusPa = relaxedBulkModulusPa,
    unrelaxedBulkModulusPa = unrelaxedBulkModulusPa,
    lastCourantNumber = lastCourantNumber,
    lastSubsteps = lastSubsteps,
    energy = energy(),
    maxAbsPressurePa = maxAbsPressure(),
    maxAbsVelocityMPerS = maxAbsVelocity(),
    maxAbsStrain = maxAbsStrain(),
    boundaryConditions = boundaryConditions,
    pressure = p,
    velocity = u,
    strain = e,
    memoryVariables = m,
    energyDensity = energyDensityCopy(),
    dissipationRateDensity = dissipationRateDensityCopy(),
    relaxationBoundaryConditions = relaxationBoundaryConditions,
    radiationImpedancePaSPerM = radiationImpedancePaSPerM,
  )

  /** Restores all committed fields, memory variables, time, dissipation, outflow, and telemetry. */
  fun reset() {
    initialE.copyInto(e)
    initialU.copyInto(u)
    if (!leftIsFree) u[0] = 0.0
    if (!rightIsFree) u[cellCount] = 0.0
    for (r in 0 until mechanismCount) {
      initialM[r].copyInto(m[r])
      if (!isPositiveStrength[r]) m[r].fill(0.0)
    }
    recomputePressure(e, m, p)
    simulationTime = 0.0
    stepCount = 0L
    lastSubsteps = 0
    lastCourantNumber = 0.0
    cumulativeRelaxationDissipation = 0.0
    cumulativeBoundaryEnergyOutflow = 0.0
  }

  /**
   * Advances strain, velocity, memory variables, pressure, and dissipation accounting atomically by
   * [dt] seconds using CFL-safe substepping governed by the unrelaxed high-frequency speed `c_∞`.
   *
   * Returns `true` and commits atomically on success. On any invalid [dt], CFL substep overflow,
   * time overflow, or non-finite intermediate/post-condition value, returns `false` leaving ALL
   * committed state, memory variables, cumulative dissipation, simulation time, and CFL telemetry
   * untouched.
   */
  fun step(dt: Double): Boolean {
    if (!dt.isFinite() || dt <= 0.0) return false

    val courantTotal = (unrelaxedSoundSpeedMPerS * dt) / dx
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
    while ((unrelaxedSoundSpeedMPerS * (dt / substeps)) / dx > maxCourantNumber) {
      if (substeps >= maxInternalSubsteps) return false
      substeps++
    }

    val dtSub = dt / substeps
    val courantSub = (unrelaxedSoundSpeedMPerS * dtSub) / dx
    if (!dtSub.isFinite() || dtSub <= 0.0 || !courantSub.isFinite() || courantSub > maxCourantNumber) {
      return false
    }

    val nextTime = simulationTime + dt
    if (!nextTime.isFinite()) return false

    val halfDtOverRho = (0.5 * dtSub) / densityKgPerM3
    val dtOverDx = dtSub * invDx
    if (!halfDtOverRho.isFinite() || !dtOverDx.isFinite()) return false

    // Exact passive Crank-Nicolson coefficients for radiating characteristic endpoints.
    val radBeta = (halfDtOverRho * radiationImpedancePaSPerM) * invDx
    val radInvDenom = 1.0 / (1.0 + radBeta)
    val radNumCoeff = 1.0 - radBeta
    val radPressureCoeff = (dtSub * invDx) / densityKgPerM3
    val radEnergyCoeff = 0.5 * crossSectionAreaM2 * dtSub * radiationImpedancePaSPerM
    if (leftIsRadiating || rightIsRadiating) {
      if (!radBeta.isFinite() || radBeta < 0.0 ||
        !radInvDenom.isFinite() ||
        !radNumCoeff.isFinite() ||
        !radPressureCoeff.isFinite() ||
        !radEnergyCoeff.isFinite() || radEnergyCoeff < 0.0
      ) {
        return false
      }
    }

    // Precompute exact exponential relaxation and Gram-matrix dissipation coefficients for dtSub.
    for (r in 0 until mechanismCount) {
      if (!isPositiveStrength[r]) {
        aArr[r] = 1.0
        gArr[r] = 0.0
        sqrtQ00Arr[r] = 0.0
        q01OverSqrtQ00Arr[r] = 0.0
        schurQ11Arr[r] = 0.0
        continue
      }
      val x = dtSub / tauArr[r]
      if (!x.isFinite() || x < 0.0) return false
      val delta = deltaArr[r]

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
        // High-precision Taylor expansions avoiding catastrophic cancellation as h / tau -> 0.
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
      aArr[r] = a
      gArr[r] = g
      if (q00 > 0.0) {
        val sq00 = sqrt(q00)
        val q01Ratio = q01 / sq00
        val schur = max(0.0, q11 - q01Ratio * q01Ratio)
        sqrtQ00Arr[r] = sq00
        q01OverSqrtQ00Arr[r] = q01Ratio
        schurQ11Arr[r] = schur
      } else {
        sqrtQ00Arr[r] = 0.0
        q01OverSqrtQ00Arr[r] = 0.0
        schurQ11Arr[r] = 0.0
      }
    }

    // Initialize transactional scratch buffers from committed state.
    e.copyInto(workE)
    p.copyInto(workP)
    u.copyInto(workU)
    if (!leftIsFree) workU[0] = 0.0
    if (!rightIsFree) workU[cellCount] = 0.0
    for (r in 0 until mechanismCount) {
      m[r].copyInto(workM[r])
    }

    var substepDissipation = 0.0
    var substepOutflow = 0.0
    val n = cellCount
    val invDxLocal = invDx
    val k0 = relaxedBulkModulusPa
    val k0CellVol = relaxedBulkModulusPa * cellVolume

    for (s in 0 until substeps) {
      // 1. Kick 1: half-step velocity update from G(p^n).
      when (leftEnd) {
        RelaxationEndCondition.RIGID_CLOSED -> {
          workU[0] = 0.0
        }
        RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> {
          val gp0 = (2.0 * workP[0]) * invDxLocal
          val uHalf0 = workU[0] - halfDtOverRho * gp0
          if (!gp0.isFinite() || !uHalf0.isFinite()) return false
          workU[0] = uHalf0
        }
        RelaxationEndCondition.RADIATING_CHARACTERISTIC -> {
          val uOld0 = workU[0]
          val uHalf0 = (radNumCoeff * uOld0 - radPressureCoeff * workP[0]) * radInvDenom
          if (!uHalf0.isFinite()) return false
          val uBar0 = 0.5 * (uOld0 + uHalf0)
          val dOut0 = radEnergyCoeff * (uBar0 * uBar0)
          if (!dOut0.isFinite() || dOut0 < 0.0) return false
          workU[0] = uHalf0
          substepOutflow += dOut0
          if (!substepOutflow.isFinite()) return false
        }
      }

      for (j in 1 until n) {
        val gp = (workP[j] - workP[j - 1]) * invDxLocal
        val uHalf = workU[j] - halfDtOverRho * gp
        if (!gp.isFinite() || !uHalf.isFinite()) return false
        workU[j] = uHalf
      }

      when (rightEnd) {
        RelaxationEndCondition.RIGID_CLOSED -> {
          workU[n] = 0.0
        }
        RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> {
          val gpN = (-2.0 * workP[n - 1]) * invDxLocal
          val uHalfN = workU[n] - halfDtOverRho * gpN
          if (!gpN.isFinite() || !uHalfN.isFinite()) return false
          workU[n] = uHalfN
        }
        RelaxationEndCondition.RADIATING_CHARACTERISTIC -> {
          val uOldN = workU[n]
          val uHalfN = (radNumCoeff * uOldN + radPressureCoeff * workP[n - 1]) * radInvDenom
          if (!uHalfN.isFinite()) return false
          val uBarN = 0.5 * (uOldN + uHalfN)
          val dOutN = radEnergyCoeff * (uBarN * uBarN)
          if (!dOutN.isFinite() || dOutN < 0.0) return false
          workU[n] = uHalfN
          substepOutflow += dOutN
          if (!substepOutflow.isFinite()) return false
        }
      }

      // 2. Drift strain, 3. Exact exponential memory update + exact dissipation, 4. Pressure update.
      var cellDissSum = 0.0
      for (i in 0 until n) {
        val de = -dtOverDx * (workU[i + 1] - workU[i])
        val eNew = workE[i] + de
        if (!de.isFinite() || !eNew.isFinite()) return false
        workE[i] = eNew

        var mSum = 0.0
        for (r in 0 until mechanismCount) {
          if (!isPositiveStrength[r]) continue
          val mRow = workM[r]
          val mOld = mRow[i]
          val mNew = aArr[r] * mOld + gArr[r] * de
          if (!mNew.isFinite()) return false
          mRow[i] = mNew
          mSum += mNew

          // Exact non-negative Gram-matrix integral of m_r(t)^2 / (Δ_r τ_r) over [0, h].
          val sq00 = sqrtQ00Arr[r]
          if (sq00 > 0.0) {
            val deltaDe = deltaArr[r] * de
            val t1 = sq00 * mOld + q01OverSqrtQ00Arr[r] * deltaDe
            val qTerm = (t1 * t1 + schurQ11Arr[r] * (deltaDe * deltaDe)) * invDeltaArr[r]
            if (!qTerm.isFinite() || qTerm < 0.0) return false
            cellDissSum += qTerm
          }
        }

        val pNew = k0 * (eNew + mSum)
        if (!pNew.isFinite()) return false
        workP[i] = pNew
      }

      val dQ = k0CellVol * cellDissSum
      if (!dQ.isFinite() || dQ < 0.0) return false
      substepDissipation += dQ
      if (!substepDissipation.isFinite()) return false

      // 5. Kick 2: second half-step velocity update from G(p^{n+1}).
      when (leftEnd) {
        RelaxationEndCondition.RIGID_CLOSED -> {
          workU[0] = 0.0
        }
        RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> {
          val gp0 = (2.0 * workP[0]) * invDxLocal
          val uNew0 = workU[0] - halfDtOverRho * gp0
          if (!gp0.isFinite() || !uNew0.isFinite()) return false
          workU[0] = uNew0
        }
        RelaxationEndCondition.RADIATING_CHARACTERISTIC -> {
          val uOld0 = workU[0]
          val uNew0 = (radNumCoeff * uOld0 - radPressureCoeff * workP[0]) * radInvDenom
          if (!uNew0.isFinite()) return false
          val uBar0 = 0.5 * (uOld0 + uNew0)
          val dOut0 = radEnergyCoeff * (uBar0 * uBar0)
          if (!dOut0.isFinite() || dOut0 < 0.0) return false
          workU[0] = uNew0
          substepOutflow += dOut0
          if (!substepOutflow.isFinite()) return false
        }
      }

      for (j in 1 until n) {
        val gp = (workP[j] - workP[j - 1]) * invDxLocal
        val uNew = workU[j] - halfDtOverRho * gp
        if (!gp.isFinite() || !uNew.isFinite()) return false
        workU[j] = uNew
      }

      when (rightEnd) {
        RelaxationEndCondition.RIGID_CLOSED -> {
          workU[n] = 0.0
        }
        RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> {
          val gpN = (-2.0 * workP[n - 1]) * invDxLocal
          val uNewN = workU[n] - halfDtOverRho * gpN
          if (!gpN.isFinite() || !uNewN.isFinite()) return false
          workU[n] = uNewN
        }
        RelaxationEndCondition.RADIATING_CHARACTERISTIC -> {
          val uOldN = workU[n]
          val uNewN = (radNumCoeff * uOldN + radPressureCoeff * workP[n - 1]) * radInvDenom
          if (!uNewN.isFinite()) return false
          val uBarN = 0.5 * (uOldN + uNewN)
          val dOutN = radEnergyCoeff * (uBarN * uBarN)
          if (!dOutN.isFinite() || dOutN < 0.0) return false
          workU[n] = uNewN
          substepOutflow += dOutN
          if (!substepOutflow.isFinite()) return false
        }
      }
    }

    val nextDissipation = cumulativeRelaxationDissipation + substepDissipation
    val nextOutflow = cumulativeBoundaryEnergyOutflow + substepOutflow
    if (!nextDissipation.isFinite() || nextDissipation < cumulativeRelaxationDissipation) return false
    if (!nextOutflow.isFinite() || nextOutflow < cumulativeBoundaryEnergyOutflow) return false

    // Post-condition energy validation before atomic commit.
    val nextEnergy = computeEnergy(workE, workU, workM, nextDissipation, nextOutflow, initialTotalEnergy)
    if (!nextEnergy.isFinite()) return false

    // Atomic commit.
    workE.copyInto(e)
    workP.copyInto(p)
    workU.copyInto(u)
    if (!leftIsFree) u[0] = 0.0
    if (!rightIsFree) u[n] = 0.0
    for (r in 0 until mechanismCount) {
      workM[r].copyInto(m[r])
    }
    simulationTime = nextTime
    stepCount++
    lastSubsteps = substeps
    lastCourantNumber = courantSub
    cumulativeRelaxationDissipation = nextDissipation
    cumulativeBoundaryEnergyOutflow = nextOutflow
    return true
  }

  private fun recomputePressure(
    strain: DoubleArray,
    memory: Array<DoubleArray>,
    outPressure: DoubleArray,
  ): Boolean {
    val k0 = relaxedBulkModulusPa
    for (i in 0 until cellCount) {
      var mSum = 0.0
      for (r in 0 until mechanismCount) {
        if (isPositiveStrength[r]) {
          mSum += memory[r][i]
        }
      }
      val pi = k0 * (strain[i] + mSum)
      if (!pi.isFinite()) return false
      outPressure[i] = pi
    }
    return true
  }

  private fun computeEnergy(
    strain: DoubleArray,
    velocity: DoubleArray,
    memory: Array<DoubleArray>,
    dissipation: Double,
    outflow: Double,
    initialE: Double,
  ): RelaxationAcousticEnergy {
    var eSqSum = 0.0
    var memSum = 0.0
    for (i in 0 until cellCount) {
      val ei = strain[i]
      val eTerm = ei * ei
      if (!eTerm.isFinite()) return INFINITE_ENERGY
      eSqSum += eTerm
      if (!eSqSum.isFinite()) return INFINITE_ENERGY

      for (r in 0 until mechanismCount) {
        if (!isPositiveStrength[r]) continue
        val mr = memory[r][i]
        val mTerm = (mr * mr) * invDeltaArr[r]
        if (!mTerm.isFinite()) return INFINITE_ENERGY
        memSum += mTerm
        if (!memSum.isFinite()) return INFINITE_ENERGY
      }
    }

    var uSqSum = 0.0
    val wLeft = relaxationBoundaryConditions.leftKineticWeight
    if (wLeft > 0.0) {
      val u0 = velocity[0]
      val t = wLeft * u0 * u0
      if (!t.isFinite()) return INFINITE_ENERGY
      uSqSum += t
    }
    for (j in 1 until cellCount) {
      val uj = velocity[j]
      val t = uj * uj
      if (!t.isFinite()) return INFINITE_ENERGY
      uSqSum += t
      if (!uSqSum.isFinite()) return INFINITE_ENERGY
    }
    val wRight = relaxationBoundaryConditions.rightKineticWeight
    if (wRight > 0.0) {
      val uN = velocity[cellCount]
      val t = wRight * uN * uN
      if (!t.isFinite()) return INFINITE_ENERGY
      uSqSum += t
      if (!uSqSum.isFinite()) return INFINITE_ENERGY
    }

    val ke = halfRhoCellVol * uSqSum
    val strainE = halfK0CellVol * eSqSum
    val memE = halfK0CellVol * memSum
    val stored = ke + strainE + memE
    return RelaxationAcousticEnergy(
      kineticEnergy = ke,
      strainEnergy = strainE,
      relaxationMemoryEnergy = memE,
      storedTotalEnergy = stored,
      cumulativeRelaxationDissipation = dissipation,
      cumulativeBoundaryEnergyOutflow = outflow,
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

    private val INFINITE_ENERGY = RelaxationAcousticEnergy(
      kineticEnergy = Double.POSITIVE_INFINITY,
      strainEnergy = Double.POSITIVE_INFINITY,
      relaxationMemoryEnergy = Double.POSITIVE_INFINITY,
      storedTotalEnergy = Double.POSITIVE_INFINITY,
      cumulativeRelaxationDissipation = Double.POSITIVE_INFINITY,
      cumulativeBoundaryEnergyOutflow = Double.POSITIVE_INFINITY,
      initialTotalEnergy = Double.POSITIVE_INFINITY,
    )

    /**
     * Exact single-cell time-domain constitutive relaxation evaluator matching Stage 6Z's memory
     * update (`m^{n+1} = e^{-dt/τ} m^n + Δ φ₁(-dt/τ) (e^{n+1} - e^n)`) so tests can drive arbitrary
     * harmonic strain histories `e(t) = e_0 sin(ωt)` and verify direct agreement with Stage 6W's
     * complex bulk modulus `K*(ω)` without duplicating Stage 6W equations.
     */
    fun advanceConstitutiveMemory(
      strength: Double,
      relaxationTimeSeconds: Double,
      currentMemory: Double,
      deltaStrain: Double,
      dt: Double,
    ): Double {
      require(strength.isFinite() && strength >= 0.0) { "strength must be finite and >= 0" }
      require(relaxationTimeSeconds.isFinite() && relaxationTimeSeconds > 0.0) { "tau must be finite and > 0" }
      require(currentMemory.isFinite() && deltaStrain.isFinite() && dt.isFinite() && dt >= 0.0) {
        "memory, deltaStrain, and non-negative dt must be finite"
      }
      if (strength == 0.0) return 0.0
      if (dt == 0.0) return currentMemory
      val x = dt / relaxationTimeSeconds
      val a = exp(-x)
      val phi1 = if (x < 1e-3) {
        1.0 - x * (0.5 - x * (ONE_SIXTH - x * (ONE_24TH - x * ONE_120TH)))
      } else {
        -expm1(-x) / x
      }
      return a * currentMemory + (strength * phi1) * deltaStrain
    }
  }
}
