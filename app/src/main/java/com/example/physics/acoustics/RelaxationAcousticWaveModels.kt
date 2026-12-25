package com.example.physics.acoustics

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Acoustic endpoint termination type for the Stage 6Z time-domain relaxation engine.
 *
 * - [RIGID_CLOSED]: exact Stage 6R rigid wall (`u = 0`), zero energy outflow, `R_p = +1`.
 * - [OPEN_PRESSURE_RELEASE]: exact Stage 6R ideal pressure-release open end (`p' = 0` via
 *   antisymmetric ghost pressure), zero radiation impedance, zero energy outflow, `R_p = -1`.
 * - [RADIATING_CHARACTERISTIC]: local first-order characteristic impedance termination using a
 *   real reference impedance `Z_rad > 0` (`p_face(L) = +Z_rad u_N`, `p_face(0) = -Z_rad u_0`).
 *   Produces strictly passive, non-negative outward energy flux. Exact for non-dispersive media
 *   when `Z_rad = Z_0` (up to staggered-grid dispersion); approximate for dispersive relaxation
 *   media because an exact absorbing boundary for `K*(ω)` requires a nonlocal time-domain
 *   convolution impedance `Z*(ω)`.
 */
enum class RelaxationEndCondition(val label: String) {
  RIGID_CLOSED("Rigid"),
  OPEN_PRESSURE_RELEASE("Open"),
  RADIATING_CHARACTERISTIC("Radiating"),
}

/**
 * Left/right endpoint termination pair for [RelaxationAcousticWaveEngine].
 *
 * Preserves all four Stage 6R [AcousticBoundaryConditions] pairs verbatim and adds explicit
 * radiating/characteristic combinations without redefining [OPEN_PRESSURE_RELEASE].
 */
data class RelaxationAcousticBoundaryConditions(
  val left: RelaxationEndCondition,
  val right: RelaxationEndCondition,
) {
  /** Human-readable endpoint pair label, e.g. `"Rigid–Radiating"`. */
  val label: String get() = "${left.label}–${right.label}"

  /** Half-cell kinetic energy weight at face `0` (`0.0` rigid, `0.5` open or radiating). */
  val leftKineticWeight: Double
    get() = if (left == RelaxationEndCondition.RIGID_CLOSED) 0.0 else 0.5

  /** Half-cell kinetic energy weight at face `N` (`0.0` rigid, `0.5` open or radiating). */
  val rightKineticWeight: Double
    get() = if (right == RelaxationEndCondition.RIGID_CLOSED) 0.0 else 0.5

  /** True when either endpoint uses [RelaxationEndCondition.RADIATING_CHARACTERISTIC]. */
  val hasRadiatingEnd: Boolean
    get() = left == RelaxationEndCondition.RADIATING_CHARACTERISTIC ||
      right == RelaxationEndCondition.RADIATING_CHARACTERISTIC

  /** Converts to the matching Stage 6R [AcousticBoundaryConditions], or `null` if radiating. */
  fun toAcousticBoundaryConditionsOrNull(): AcousticBoundaryConditions? {
    val l = when (left) {
      RelaxationEndCondition.RIGID_CLOSED -> AcousticEndCondition.RIGID_CLOSED
      RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> AcousticEndCondition.OPEN_PRESSURE_RELEASE
      RelaxationEndCondition.RADIATING_CHARACTERISTIC -> return null
    }
    val r = when (right) {
      RelaxationEndCondition.RIGID_CLOSED -> AcousticEndCondition.RIGID_CLOSED
      RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> AcousticEndCondition.OPEN_PRESSURE_RELEASE
      RelaxationEndCondition.RADIATING_CHARACTERISTIC -> return null
    }
    return AcousticBoundaryConditions(l, r)
  }

  companion object {
    val RIGID_RIGID = RelaxationAcousticBoundaryConditions(
      RelaxationEndCondition.RIGID_CLOSED,
      RelaxationEndCondition.RIGID_CLOSED,
    )
    val OPEN_OPEN = RelaxationAcousticBoundaryConditions(
      RelaxationEndCondition.OPEN_PRESSURE_RELEASE,
      RelaxationEndCondition.OPEN_PRESSURE_RELEASE,
    )
    val RIGID_OPEN = RelaxationAcousticBoundaryConditions(
      RelaxationEndCondition.RIGID_CLOSED,
      RelaxationEndCondition.OPEN_PRESSURE_RELEASE,
    )
    val OPEN_RIGID = RelaxationAcousticBoundaryConditions(
      RelaxationEndCondition.OPEN_PRESSURE_RELEASE,
      RelaxationEndCondition.RIGID_CLOSED,
    )
    val RIGID_RADIATING = RelaxationAcousticBoundaryConditions(
      RelaxationEndCondition.RIGID_CLOSED,
      RelaxationEndCondition.RADIATING_CHARACTERISTIC,
    )
    val RADIATING_RIGID = RelaxationAcousticBoundaryConditions(
      RelaxationEndCondition.RADIATING_CHARACTERISTIC,
      RelaxationEndCondition.RIGID_CLOSED,
    )
    val RADIATING_RADIATING = RelaxationAcousticBoundaryConditions(
      RelaxationEndCondition.RADIATING_CHARACTERISTIC,
      RelaxationEndCondition.RADIATING_CHARACTERISTIC,
    )
    val OPEN_RADIATING = RelaxationAcousticBoundaryConditions(
      RelaxationEndCondition.OPEN_PRESSURE_RELEASE,
      RelaxationEndCondition.RADIATING_CHARACTERISTIC,
    )
    val RADIATING_OPEN = RelaxationAcousticBoundaryConditions(
      RelaxationEndCondition.RADIATING_CHARACTERISTIC,
      RelaxationEndCondition.OPEN_PRESSURE_RELEASE,
    )

    /** Maps a Stage 6R [AcousticBoundaryConditions] pair without altering its semantics. */
    fun fromAcousticBoundaryConditions(bc: AcousticBoundaryConditions): RelaxationAcousticBoundaryConditions =
      RelaxationAcousticBoundaryConditions(
        left = if (bc.left == AcousticEndCondition.RIGID_CLOSED) {
          RelaxationEndCondition.RIGID_CLOSED
        } else {
          RelaxationEndCondition.OPEN_PRESSURE_RELEASE
        },
        right = if (bc.right == AcousticEndCondition.RIGID_CLOSED) {
          RelaxationEndCondition.RIGID_CLOSED
        } else {
          RelaxationEndCondition.OPEN_PRESSURE_RELEASE
        },
      )
  }
}

/**
 * Validated SI parameters for a uniform one-dimensional linear acoustic duct containing a
 * homogeneous causal multi-relaxation medium backed directly by Stage 6W
 * [AcousticRelaxationMaterial].
 *
 * Spatial discretization (staggered grid matching Stage 6R):
 * - [cellCount] (`N`) cell-centered compression strain `e_i`, pressure `p'_i`, and relaxation
 *   memory variables `m_{r,i}` at `x_i = (i + ½) Δx`.
 * - [faceCount] (`N + 1`) face-centered longitudinal particle velocities `u_j` at `x_j = j Δx`.
 *
 * **CFL propagation speed:**
 * The high-frequency frozen (unrelaxed) sound speed `c_∞ = c₀ √(1 + Σ Δᵢ)` governs stability,
 * never merely `c₀`, so the maximum internal substep is:
 * `Δt_max = C_max · Δx / c_∞`.
 *
 * **Boundary conditions:**
 * [relaxationBoundaryConditions] is the authoritative endpoint pair used by
 * [RelaxationAcousticWaveEngine]. It defaults directly from [boundaryConditions] for full
 * backwards compatibility with Stage 6Z callers. When either end is
 * [RelaxationEndCondition.RADIATING_CHARACTERISTIC], [radiationImpedancePaSPerM] defines the
 * real local characteristic impedance `Z_rad > 0` (defaulting to `Z_∞ = ρ c_∞`).
 */
data class RelaxationAcousticDuctParameters(
  val lengthMeters: Double,
  val crossSectionAreaM2: Double,
  val cellCount: Int,
  val material: AcousticRelaxationMaterial,
  val boundaryConditions: AcousticBoundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
  val relaxationBoundaryConditions: RelaxationAcousticBoundaryConditions =
    RelaxationAcousticBoundaryConditions.fromAcousticBoundaryConditions(boundaryConditions),
  val radiationImpedancePaSPerM: Double = material.unrelaxedCharacteristicImpedance,
) {
  init {
    require(lengthMeters.isFinite() && lengthMeters > 0.0) {
      "lengthMeters must be finite and > 0 m, got $lengthMeters"
    }
    require(crossSectionAreaM2.isFinite() && crossSectionAreaM2 > 0.0) {
      "crossSectionAreaM2 must be finite and > 0 m^2, got $crossSectionAreaM2"
    }
    require(cellCount in MIN_ACOUSTIC_CELLS..MAX_ACOUSTIC_CELLS) {
      "cellCount must be in $MIN_ACOUSTIC_CELLS..$MAX_ACOUSTIC_CELLS, got $cellCount"
    }

    val spacing = lengthMeters / cellCount
    require(spacing.isFinite() && spacing > 0.0) {
      "derived spatial spacing dx must be finite and > 0 m, got $spacing"
    }
    val invSpacing = 1.0 / spacing
    require(invSpacing.isFinite() && invSpacing > 0.0) {
      "derived inverse spacing 1 / dx must be finite and > 0 m^-1, got $invSpacing"
    }
    val cellVol = crossSectionAreaM2 * spacing
    require(cellVol.isFinite() && cellVol > 0.0) {
      "derived cell volume A * dx must be finite and > 0 m^3, got $cellVol"
    }

    val cInf = material.unrelaxedSoundSpeedMPerS
    val stableDt = (MAX_ACOUSTIC_COURANT_NUMBER * spacing) / cInf
    require(stableDt.isFinite() && stableDt > 0.0) {
      "derived max stable substep dt (using c_inf=$cInf m/s) must be finite and > 0 s, got $stableDt"
    }

    val invRhoDx = 1.0 / (material.densityKgPerM3 * spacing)
    require(invRhoDx.isFinite() && invRhoDx > 0.0) {
      "derived factor 1 / (rho * dx) must be finite and > 0, got $invRhoDx"
    }
    val kInfOverDx = material.unrelaxedBulkModulusPa / spacing
    require(kInfOverDx.isFinite() && kInfOverDx > 0.0) {
      "derived factor K_inf / dx must be finite and > 0, got $kInfOverDx"
    }
    val elasticCoeff = 0.5 * material.relaxedBulkModulusPa * cellVol
    require(elasticCoeff.isFinite() && elasticCoeff > 0.0) {
      "derived elastic energy coefficient 0.5 * K0 * A * dx must be finite and > 0, got $elasticCoeff"
    }
    val kineticCoeff = 0.5 * material.densityKgPerM3 * cellVol
    require(kineticCoeff.isFinite() && kineticCoeff > 0.0) {
      "derived kinetic energy coefficient 0.5 * rho * A * dx must be finite and > 0, got $kineticCoeff"
    }
    require(radiationImpedancePaSPerM.isFinite() && radiationImpedancePaSPerM > 0.0) {
      "radiationImpedancePaSPerM must be finite and > 0 Pa·s/m, got $radiationImpedancePaSPerM"
    }
    val betaCheck = (0.5 * stableDt * radiationImpedancePaSPerM) * invRhoDx
    require(betaCheck.isFinite() && betaCheck >= 0.0) {
      "derived radiating boundary coefficient beta must be finite and >= 0, got $betaCheck"
    }
    val radPowerCoeff = 0.5 * crossSectionAreaM2 * stableDt * radiationImpedancePaSPerM
    require(radPowerCoeff.isFinite() && radPowerCoeff >= 0.0) {
      "derived radiating power coefficient must be finite and >= 0, got $radPowerCoeff"
    }
  }

  /** Number of velocity faces `N + 1`. */
  val faceCount: Int get() = cellCount + 1

  /** Number of configured relaxation mechanisms (`>= 1`). */
  val mechanismCount: Int get() = material.mechanismCount

  /** True when all configured relaxation strengths are identically zero (lossless, non-dispersive). */
  val isLossless: Boolean get() = material.isLossless

  /** Uniform spatial cell width `Δx = L / N` (`m`). */
  val dx: Double get() = lengthMeters / cellCount

  /** Single cell volume `V_cell = A · Δx` (`m³`). */
  val cellVolumeM3: Double get() = crossSectionAreaM2 * dx

  /** Total internal duct volume `V = A · L` (`m³`). */
  val totalVolumeM3: Double get() = crossSectionAreaM2 * lengthMeters

  /** Equilibrium density `ρ` (`kg/m³`). */
  val densityKgPerM3: Double get() = material.densityKgPerM3

  /** Relaxed (low-frequency equilibrium) sound speed `c₀` (`m/s`). */
  val relaxedSoundSpeedMPerS: Double get() = material.relaxedSoundSpeedMPerS

  /** Unrelaxed (high-frequency frozen) sound speed `c_∞ = c₀ √(1 + Σ Δᵢ)` (`m/s`). */
  val unrelaxedSoundSpeedMPerS: Double get() = material.unrelaxedSoundSpeedMPerS

  /** Relaxed bulk modulus `K₀ = ρ c₀²` (`Pa`). */
  val relaxedBulkModulusPa: Double get() = material.relaxedBulkModulusPa

  /** Unrelaxed bulk modulus `K_∞ = K₀ (1 + Σ Δᵢ)` (`Pa`). */
  val unrelaxedBulkModulusPa: Double get() = material.unrelaxedBulkModulusPa

  /** Relaxed characteristic impedance `Z₀ = ρ c₀` (`Pa·s/m`). */
  val relaxedCharacteristicImpedance: Double get() = material.relaxedCharacteristicImpedance

  /** Unrelaxed characteristic impedance `Z_∞ = ρ c_∞` (`Pa·s/m`). */
  val unrelaxedCharacteristicImpedance: Double get() = material.unrelaxedCharacteristicImpedance

  /** Maximum internal substep duration satisfying `c_∞ · Δt / Δx ≤ 0.9` (`s`). */
  val maxStableSubstepDt: Double
    get() = (MAX_ACOUSTIC_COURANT_NUMBER * dx) / material.unrelaxedSoundSpeedMPerS

  /** Computes the governing CFL Courant number `C = c_∞ · dt / Δx` for step duration [dt]. */
  fun unrelaxedCourantNumber(dt: Double): Double = (material.unrelaxedSoundSpeedMPerS * dt) / dx

  /** Cell-center coordinate `x_i = (i + ½) Δx` (`m`) for cell [cellIndex]. */
  fun cellCenterPositionAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) {
      "cellIndex $cellIndex out of bounds for cellCount $cellCount"
    }
    return (cellIndex + 0.5) * dx
  }

  /** Face coordinate `x_j = j Δx` (`m`) for particle-velocity face [faceIndex]. */
  fun facePositionAt(faceIndex: Int): Double {
    require(faceIndex in 0..cellCount) {
      "faceIndex $faceIndex out of bounds for faceCount $faceCount"
    }
    return faceIndex * dx
  }

  /**
   * Returns the equivalent lossless Stage 6R duct using the relaxed medium `(ρ, c₀)`.
   * Throws [IllegalArgumentException] if [relaxationBoundaryConditions] includes a radiating end,
   * because Stage 6R supports only ideal rigid and pressure-release open boundaries.
   */
  fun toRelaxedLosslessDuct(): AcousticDuctParameters {
    val stage6rBc = relaxationBoundaryConditions.toAcousticBoundaryConditionsOrNull()
      ?: throw IllegalArgumentException(
        "toRelaxedLosslessDuct() does not support radiating boundary conditions (${relaxationBoundaryConditions.label})",
      )
    return AcousticDuctParameters(
      lengthMeters = lengthMeters,
      crossSectionAreaM2 = crossSectionAreaM2,
      cellCount = cellCount,
      medium = material.relaxedMedium,
      boundaryConditions = stage6rBc,
    )
  }
}

/**
 * Physically distinct discrete energy and dissipation accounting in joules (`J`):
 * - [kineticEnergy]: `A Δx (ρ / 2) Σ w_j u_j²` (`w = 0` rigid, `0.5` open, `1.0` interior).
 * - [strainEnergy]: relaxed elastic energy `A Δx (K₀ / 2) Σ e_i²`.
 * - [relaxationMemoryEnergy]: internal memory potential `A Δx (K₀ / 2) Σ_i Σ_{Δ_r > 0} m_{r,i}² / Δ_r`.
 * - [storedTotalEnergy]: `kineticEnergy + strainEnergy + relaxationMemoryEnergy`.
 * - [cumulativeRelaxationDissipation]: strictly non-negative, monotonically accumulated exact
 *   constitutive dissipation `∫ A Δx Σ_i Σ_{Δ_r > 0} K₀ m_{r,i}(t)² / (Δ_r τ_r) dt`.
 *   Never includes numerical discretization drift.
 * - [cumulativeBoundaryEnergyOutflow]: integral of net outward boundary power flux
 *   `A (p_face(L) u_N - p_face(0) u_0)`. Equals `0.0` for ideal rigid (`u = 0`) and ideal
 *   pressure-release open (`p_face = 0`, zero radiation impedance) boundaries. For
 *   [RelaxationEndCondition.RADIATING_CHARACTERISTIC] endpoints, accumulates the exact discrete
 *   Crank–Nicolson outward work `A (h/2) Z_rad ū² >= 0` across each half-kick, strictly separate
 *   from [cumulativeRelaxationDissipation].
 */
data class RelaxationAcousticEnergy(
  val kineticEnergy: Double,
  val strainEnergy: Double,
  val relaxationMemoryEnergy: Double,
  val storedTotalEnergy: Double,
  val cumulativeRelaxationDissipation: Double,
  val cumulativeBoundaryEnergyOutflow: Double,
  val initialTotalEnergy: Double,
) {
  /** Total constitutive stored energy `E_strain + E_memory` (`J`). */
  val constitutiveStoredEnergy: Double get() = strainEnergy + relaxationMemoryEnergy

  /** Discrete energy balance residual `(E_stored + Q_relax + E_out) − E₀` (`J`). */
  val energyBalanceResidual: Double
    get() = (storedTotalEnergy + cumulativeRelaxationDissipation + cumulativeBoundaryEnergyOutflow) - initialTotalEnergy

  /** Relative discrete energy balance residual divided by `E₀` (or `0.0` when `E₀ == 0`). */
  val relativeEnergyBalanceResidual: Double
    get() = if (initialTotalEnergy > 0.0) energyBalanceResidual / initialTotalEnergy else 0.0

  /** Returns `true` when every reported energy and dissipation component is finite. */
  fun isFinite(): Boolean =
    kineticEnergy.isFinite() &&
      strainEnergy.isFinite() &&
      relaxationMemoryEnergy.isFinite() &&
      storedTotalEnergy.isFinite() &&
      cumulativeRelaxationDissipation.isFinite() &&
      cumulativeBoundaryEnergyOutflow.isFinite() &&
      initialTotalEnergy.isFinite()
}

/**
 * Validated, defensively copied initial state on the staggered spatial grid for
 * [RelaxationAcousticWaveEngine]:
 * - [strain]: `N` cell-centered compression strains `e_i(0)` (dimensionless).
 * - [velocity]: `N + 1` face-centered longitudinal particle velocities `u_j(0)` (`m/s`).
 * - [memoryVariables]: `M × N` cell-centered memory variables `m_{r,i}(0)` (dimensionless),
 *   indexed `[mechanismIndex][cellIndex]`.
 */
class RelaxationAcousticInitialState(
  strain: DoubleArray,
  velocity: DoubleArray,
  memoryVariables: Array<DoubleArray>,
  val boundaryConditions: AcousticBoundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
  val relaxationBoundaryConditions: RelaxationAcousticBoundaryConditions =
    RelaxationAcousticBoundaryConditions.fromAcousticBoundaryConditions(boundaryConditions),
) {
  private val strainData: DoubleArray
  private val velocityData: DoubleArray
  private val memoryData: Array<DoubleArray>

  init {
    require(strain.size in MIN_ACOUSTIC_CELLS..MAX_ACOUSTIC_CELLS) {
      "strain length must be in $MIN_ACOUSTIC_CELLS..$MAX_ACOUSTIC_CELLS, got ${strain.size}"
    }
    require(velocity.size == strain.size + 1) {
      "velocity length (${velocity.size}) must equal strain length + 1 (${strain.size + 1})"
    }
    require(memoryVariables.isNotEmpty()) {
      "memoryVariables must have at least 1 mechanism row"
    }

    val n = strain.size
    val eCopy = strain.copyOf()
    val uCopy = velocity.copyOf()
    for (i in 0 until n) {
      require(eCopy[i].isFinite()) {
        "initial strain at cell $i must be finite, got ${eCopy[i]}"
      }
    }
    for (j in 0..n) {
      require(uCopy[j].isFinite()) {
        "initial velocity at face $j must be finite (m/s), got ${uCopy[j]}"
      }
    }
    if (relaxationBoundaryConditions.left == RelaxationEndCondition.RIGID_CLOSED) {
      require(uCopy[0] == 0.0) {
        "rigid left endpoint requires zero initial particle velocity (got u[0]=${uCopy[0]})"
      }
    }
    if (relaxationBoundaryConditions.right == RelaxationEndCondition.RIGID_CLOSED) {
      require(uCopy[n] == 0.0) {
        "rigid right endpoint requires zero initial particle velocity (got u[$n]=${uCopy[n]})"
      }
    }

    val mCopy = Array(memoryVariables.size) { r ->
      val row = memoryVariables[r]
      require(row.size == n) {
        "memoryVariables[$r] length (${row.size}) must equal strain length ($n)"
      }
      val rowCopy = row.copyOf()
      for (i in 0 until n) {
        require(rowCopy[i].isFinite()) {
          "initial memory variable m[$r][$i] must be finite, got ${rowCopy[i]}"
        }
      }
      rowCopy
    }

    strainData = eCopy
    velocityData = uCopy
    memoryData = mCopy
  }

  /** Number of pressure/strain cells `N`. */
  val cellCount: Int get() = strainData.size

  /** Number of velocity faces `N + 1`. */
  val faceCount: Int get() = velocityData.size

  /** Number of relaxation mechanism memory rows `M`. */
  val mechanismCount: Int get() = memoryData.size

  fun strainAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return strainData[cellIndex]
  }

  fun velocityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds for $faceCount" }
    return velocityData[faceIndex]
  }

  fun memoryAt(mechanismIndex: Int, cellIndex: Int): Double {
    require(mechanismIndex in 0 until mechanismCount) { "mechanismIndex $mechanismIndex out of bounds for $mechanismCount" }
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return memoryData[mechanismIndex][cellIndex]
  }

  fun copyStrainInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    strainData.copyInto(target)
  }

  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == faceCount) { "target length (${target.size}) must equal faceCount ($faceCount)" }
    velocityData.copyInto(target)
  }

  fun copyMemoryInto(mechanismIndex: Int, target: DoubleArray) {
    require(mechanismIndex in 0 until mechanismCount) { "mechanismIndex $mechanismIndex out of bounds for $mechanismCount" }
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    memoryData[mechanismIndex].copyInto(target)
  }

  companion object {
    /** Equilibrium initial state: zero strain, velocity, and memory variables everywhere. */
    fun equilibrium(parameters: RelaxationAcousticDuctParameters): RelaxationAcousticInitialState =
      RelaxationAcousticInitialState(
        strain = DoubleArray(parameters.cellCount),
        velocity = DoubleArray(parameters.faceCount),
        memoryVariables = Array(parameters.mechanismCount) { DoubleArray(parameters.cellCount) },
        boundaryConditions = parameters.boundaryConditions,
        relaxationBoundaryConditions = parameters.relaxationBoundaryConditions,
      )

    /**
     * Converts a Stage 6R lossless [AcousticInitialState] directly into a relaxation state with
     * `e_i = p_i / K₀` and all `m_{r,i} = 0.0`.
     */
    fun fromLosslessState(
      losslessState: AcousticInitialState,
      parameters: RelaxationAcousticDuctParameters,
    ): RelaxationAcousticInitialState {
      require(losslessState.cellCount == parameters.cellCount) {
        "losslessState cellCount (${losslessState.cellCount}) must match parameters (${parameters.cellCount})"
      }
      val mapped = RelaxationAcousticBoundaryConditions.fromAcousticBoundaryConditions(losslessState.boundaryConditions)
      require(mapped == parameters.relaxationBoundaryConditions) {
        "losslessState boundaryConditions (${losslessState.boundaryConditions.label}) must match parameters (${parameters.relaxationBoundaryConditions.label})"
      }
      val k0 = parameters.relaxedBulkModulusPa
      val e = DoubleArray(parameters.cellCount) { i -> losslessState.pressureAt(i) / k0 }
      val u = losslessState.velocityCopy()
      val m = Array(parameters.mechanismCount) { DoubleArray(parameters.cellCount) }
      return RelaxationAcousticInitialState(
        strain = e,
        velocity = u,
        memoryVariables = m,
        boundaryConditions = losslessState.boundaryConditions,
        relaxationBoundaryConditions = parameters.relaxationBoundaryConditions,
      )
    }

    /**
     * Localized Gaussian pulse traveling in [direction]:
     * - Initializes cell-centered strain `e_i = p_i / K_eff` and zero memory variables (or relaxed
     *   strain `p_i / K₀` when [useUnrelaxedImpedance] is `false`).
     * - When [useUnrelaxedImpedance] is `true`, uses `K_eff = K_∞`, `Z_eff = Z_∞`, and
     *   `m_{r,i} = Δ_r e_i` so the instantaneous initial pressure is exactly `p_i = A_p exp(...)`
     *   matched to the high-frequency frozen wave mode.
     */
    fun gaussianPressurePulse(
      parameters: RelaxationAcousticDuctParameters,
      amplitudePa: Double,
      centerMeters: Double,
      widthMeters: Double,
      direction: AcousticPropagationDirection,
      useUnrelaxedImpedance: Boolean = true,
    ): RelaxationAcousticInitialState {
      require(amplitudePa.isFinite()) { "amplitudePa must be finite, got $amplitudePa" }
      require(centerMeters.isFinite() && centerMeters > 0.0 && centerMeters < parameters.lengthMeters) {
        "centerMeters must lie strictly inside (0, ${parameters.lengthMeters}), got $centerMeters"
      }
      require(widthMeters.isFinite() && widthMeters >= parameters.dx) {
        "widthMeters ($widthMeters m) must be finite and >= dx (${parameters.dx} m)"
      }

      val n = parameters.cellCount
      val dx = parameters.dx
      val bc = parameters.relaxationBoundaryConditions
      val kEff = if (useUnrelaxedImpedance) parameters.unrelaxedBulkModulusPa else parameters.relaxedBulkModulusPa
      val zEff = if (useUnrelaxedImpedance) parameters.unrelaxedCharacteristicImpedance else parameters.relaxedCharacteristicImpedance
      val invTwoWidthSq = 1.0 / (2.0 * widthMeters * widthMeters)
      val velocityAmp = (direction.sign * amplitudePa) / zEff

      val e = DoubleArray(n)
      val m = Array(parameters.mechanismCount) { DoubleArray(n) }
      for (i in 0 until n) {
        val d = (i + 0.5) * dx - centerMeters
        val pVal = amplitudePa * exp(-(d * d) * invTwoWidthSq)
        val eVal = pVal / kEff
        require(eVal.isFinite()) { "initial strain overflowed at cell $i" }
        e[i] = eVal
        if (useUnrelaxedImpedance) {
          for (r in 0 until parameters.mechanismCount) {
            val delta = parameters.material.strengthAt(r)
            m[r][i] = if (delta == 0.0) 0.0 else delta * eVal
          }
        }
      }

      val u = DoubleArray(n + 1)
      for (j in 0..n) {
        if ((j == 0 && bc.left == RelaxationEndCondition.RIGID_CLOSED) ||
          (j == n && bc.right == RelaxationEndCondition.RIGID_CLOSED)
        ) {
          u[j] = 0.0
        } else {
          val d = j * dx - centerMeters
          val uVal = velocityAmp * exp(-(d * d) * invTwoWidthSq)
          require(uVal.isFinite()) { "initial velocity overflowed at face $j" }
          u[j] = uVal
        }
      }

      return RelaxationAcousticInitialState(
        strain = e,
        velocity = u,
        memoryVariables = m,
        boundaryConditions = parameters.boundaryConditions,
        relaxationBoundaryConditions = bc,
      )
    }

    /**
     * Uniform static strain with explicit per-mechanism initial memory values (`m_{r,i} = value`),
     * useful for pure relaxation-decay and constitutive tests.
     */
    fun uniformStrainWithMemory(
      parameters: RelaxationAcousticDuctParameters,
      strainValue: Double,
      memoryValues: DoubleArray = DoubleArray(parameters.mechanismCount),
    ): RelaxationAcousticInitialState {
      require(strainValue.isFinite()) { "strainValue must be finite, got $strainValue" }
      require(memoryValues.size == parameters.mechanismCount) {
        "memoryValues length (${memoryValues.size}) must equal mechanismCount (${parameters.mechanismCount})"
      }
      val e = DoubleArray(parameters.cellCount) { strainValue }
      val u = DoubleArray(parameters.faceCount)
      val m = Array(parameters.mechanismCount) { r ->
        val valR = memoryValues[r]
        require(valR.isFinite()) { "memoryValues[$r] must be finite, got $valR" }
        DoubleArray(parameters.cellCount) { valR }
      }
      return RelaxationAcousticInitialState(
        strain = e,
        velocity = u,
        memoryVariables = m,
        boundaryConditions = parameters.boundaryConditions,
        relaxationBoundaryConditions = parameters.relaxationBoundaryConditions,
      )
    }

    /**
     * Standing cosine/sine strain mode matching [AcousticDuctParameters.boundaryConditions] with
     * zero initial particle velocity.
     * - When [initializeUnrelaxedMemory] is `true`, sets `m_{r,i}(0) = Δ_r e_i(0)` so the mode
     *   begins on the unrelaxed high-frequency branch (`K_∞`).
     * - When `false`, sets `m_{r,i}(0) = 0.0` (relaxed low-frequency branch `K₀`).
     */
    fun strainNormalMode(
      parameters: RelaxationAcousticDuctParameters,
      modeNumber: Int,
      strainAmplitude: Double,
      initializeUnrelaxedMemory: Boolean = false,
    ): RelaxationAcousticInitialState {
      val relaxedDuct = parameters.toRelaxedLosslessDuct()
      val qn = relaxedDuct.discreteModeWaveNumber(modeNumber)
      require(strainAmplitude.isFinite()) { "strainAmplitude must be finite, got $strainAmplitude" }
      val n = parameters.cellCount
      val leftIsRigid = parameters.relaxationBoundaryConditions.left == RelaxationEndCondition.RIGID_CLOSED
      val e = DoubleArray(n) { i ->
        val factor = if (leftIsRigid) cos(qn * (i + 0.5)) else sin(qn * (i + 0.5))
        strainAmplitude * factor
      }
      val u = DoubleArray(parameters.faceCount)
      val m = Array(parameters.mechanismCount) { r ->
        val delta = parameters.material.strengthAt(r)
        if (!initializeUnrelaxedMemory || delta == 0.0) {
          DoubleArray(n)
        } else {
          DoubleArray(n) { i -> delta * e[i] }
        }
      }
      return RelaxationAcousticInitialState(
        strain = e,
        velocity = u,
        memoryVariables = m,
        boundaryConditions = parameters.boundaryConditions,
        relaxationBoundaryConditions = parameters.relaxationBoundaryConditions,
      )
    }
  }
}

/**
 * Immutable, defensively copied state snapshot of [RelaxationAcousticWaveEngine] in SI units.
 */
class RelaxationAcousticSnapshot internal constructor(
  val timeSeconds: Double,
  val stepCount: Long,
  val cellCount: Int,
  val faceCount: Int,
  val mechanismCount: Int,
  val dx: Double,
  val relaxedSoundSpeedMPerS: Double,
  val unrelaxedSoundSpeedMPerS: Double,
  val relaxedBulkModulusPa: Double,
  val unrelaxedBulkModulusPa: Double,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val energy: RelaxationAcousticEnergy,
  val maxAbsPressurePa: Double,
  val maxAbsVelocityMPerS: Double,
  val maxAbsStrain: Double,
  val boundaryConditions: AcousticBoundaryConditions,
  pressure: DoubleArray,
  velocity: DoubleArray,
  strain: DoubleArray,
  memoryVariables: Array<DoubleArray>,
  energyDensity: DoubleArray,
  dissipationRateDensity: DoubleArray,
  val relaxationBoundaryConditions: RelaxationAcousticBoundaryConditions =
    RelaxationAcousticBoundaryConditions.fromAcousticBoundaryConditions(boundaryConditions),
  val radiationImpedancePaSPerM: Double = Double.NaN,
) {
  private val pressureData: DoubleArray = pressure.copyOf()
  private val velocityData: DoubleArray = velocity.copyOf()
  private val strainData: DoubleArray = strain.copyOf()
  private val memoryData: Array<DoubleArray> = Array(memoryVariables.size) { r -> memoryVariables[r].copyOf() }
  private val energyDensityData: DoubleArray = energyDensity.copyOf()
  private val dissipationRateData: DoubleArray = dissipationRateDensity.copyOf()

  fun pressureAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return pressureData[cellIndex]
  }

  fun velocityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds for $faceCount" }
    return velocityData[faceIndex]
  }

  fun strainAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return strainData[cellIndex]
  }

  fun memoryAt(mechanismIndex: Int, cellIndex: Int): Double {
    require(mechanismIndex in 0 until mechanismCount) { "mechanismIndex $mechanismIndex out of bounds for $mechanismCount" }
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return memoryData[mechanismIndex][cellIndex]
  }

  fun energyDensityAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return energyDensityData[cellIndex]
  }

  fun dissipationRateDensityAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return dissipationRateData[cellIndex]
  }

  fun pressureCopy(): DoubleArray = pressureData.copyOf()
  fun velocityCopy(): DoubleArray = velocityData.copyOf()
  fun strainCopy(): DoubleArray = strainData.copyOf()
  fun memoryCopy(mechanismIndex: Int): DoubleArray {
    require(mechanismIndex in 0 until mechanismCount) { "mechanismIndex $mechanismIndex out of bounds for $mechanismCount" }
    return memoryData[mechanismIndex].copyOf()
  }
  fun energyDensityCopy(): DoubleArray = energyDensityData.copyOf()
  fun dissipationRateDensityCopy(): DoubleArray = dissipationRateData.copyOf()
}
