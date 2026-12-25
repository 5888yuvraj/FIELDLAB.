package com.example.physics.acoustics

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Explicit computational buffer region representing a **semi-infinite** outer reference medium
 * (left or right) in [LayeredRelaxationWaveEngine].
 *
 * Important:
 * - Outer reference media remain conceptually semi-infinite.
 * - [bufferLengthMeters] is strictly a finite numerical computational region used for pulse launch,
 *   propagation, and boundary termination — it is **never** treated as a physical layer thickness.
 */
data class LayeredRelaxationReferenceBuffer(
  val material: AcousticRelaxationMaterial,
  val bufferLengthMeters: Double,
  val label: String = "",
) {
  init {
    require(bufferLengthMeters.isFinite() && bufferLengthMeters > 0.0) {
      "reference bufferLengthMeters must be finite and > 0 m, got $bufferLengthMeters"
    }
  }

  /** Display label falling back to [material]'s label or [fallback]. */
  fun displayLabel(fallback: String): String =
    label.trim().ifEmpty { material.label.trim().ifEmpty { fallback } }
}

/**
 * Validated, immutable definition of a finite physical interior acoustic layer backed by a
 * Stage 6W [AcousticRelaxationMaterial].
 *
 * Unlike [LayeredRelaxationReferenceBuffer], [thicknessMeters] is the exact physical propagation
 * thickness of this layer, preserved without rounding on the piecewise-uniform staggered grid.
 */
data class LayeredRelaxationInteriorLayer(
  val material: AcousticRelaxationMaterial,
  val thicknessMeters: Double,
  val label: String = "",
) {
  init {
    require(thicknessMeters.isFinite() && thicknessMeters > 0.0) {
      "interior layer thicknessMeters must be finite and > 0 m, got $thicknessMeters"
    }
  }

  /** Display label falling back to [material]'s label or `"Interior <n>"`. */
  fun displayLabel(fallbackIndex: Int): String =
    label.trim().ifEmpty { material.label.trim().ifEmpty { "Interior ${fallbackIndex + 1}" } }
}

/**
 * Immutable metadata describing a single region (`0` = left reference buffer,
 * `1 .. K` = finite interior layers, `K + 1` = right reference buffer) within a
 * [LayeredRelaxationDuctParameters] discretization.
 */
data class LayeredRelaxationRegionMetadata(
  val regionIndex: Int,
  val isReferenceBuffer: Boolean,
  val label: String,
  val material: AcousticRelaxationMaterial,
  val startCellIndex: Int,
  val endCellExclusive: Int,
  val startMeters: Double,
  val endMeters: Double,
  val lengthMeters: Double,
  val dxMeters: Double,
) {
  /** Number of pressure/strain cells belonging strictly to this region. */
  val cellCount: Int get() = endCellExclusive - startCellIndex
}

/**
 * Immutable metadata describing an internal material interface aligned exactly with a shared
 * particle-velocity face `u_j` between adjacent cells of potentially different materials.
 */
data class LayeredRelaxationInterfaceMetadata(
  val interfaceIndex: Int,
  val faceIndex: Int,
  val positionMeters: Double,
  val leftRegionIndex: Int,
  val rightRegionIndex: Int,
  val leftLabel: String,
  val rightLabel: String,
  val leftMaterial: AcousticRelaxationMaterial,
  val rightMaterial: AcousticRelaxationMaterial,
  val effectiveFaceDensityKgPerM3: Double,
)

/**
 * Validated, immutable SI discretization parameters for a one-dimensional heterogeneous acoustic
 * domain composed of:
 * - Left semi-infinite reference medium discretized over a finite computational buffer
 *   [leftReference] with [leftBufferCellCount] cells.
 * - Zero or more contiguous finite physical [interiorLayers] (arbitrary count `K >= 0`) with
 *   per-layer cell counts [interiorLayerCellCounts].
 * - Right semi-infinite reference medium discretized over a finite computational buffer
 *   [rightReference] with [rightBufferCellCount] cells.
 *
 * **Total region / material count:** `M = K + 2 >= 2` (`K = 0` models a single interface between
 * two semi-infinite media; `K = 1` models a 3-layer stack; `K = 2` models a 4-layer stack; etc.).
 *
 * **Exact piecewise-uniform staggered grid:**
 * - Each region `r` preserves its **exact** configured length `L_r` with local cell width
 *   `Δx_r = L_r / N_r` (no silent rounding of physical layer thicknesses or material smearing).
 * - Every cell `i` belongs strictly to one material `(ρ_i, c₀_i, K₀_i, {Δ_{r,i}, τ_{r,i}})`.
 * - Every internal velocity face `j` occupies the dual control volume spanning from cell `j − 1`'s
 *   center to cell `j`'s center with exact mass per unit area:
 *   `M_j = ½ (ρ_{j−1} Δx_{j−1} + ρ_j Δx_j)`,
 *   corresponding to effective face density:
 *   `ρ_j^{face} = (ρ_{j−1} Δx_{j−1} + ρ_j Δx_j) / (Δx_{j−1} + Δx_j)`.
 *   When adjacent cells share equal `Δx`, this reduces identically to Stage 6T's arithmetic mean
 *   `(ρ_{j−1} + ρ_j) / 2`.
 *
 * **Global CFL propagation speed:**
 * `c_{∞,max} = max_{r} [c_{0,r} √(1 + Σ Δ_{r,i})]` across all regions (reference buffers and
 * interior layers), governing `Δt_max = C_max · min_r(Δx_r) / c_{∞,max}`.
 *
 * **Boundary radiation impedances:**
 * Independent real characteristic impedances [leftRadiationImpedancePaSPerM] (defaulting to
 * `leftReference.material.unrelaxedCharacteristicImpedance`) and
 * [rightRadiationImpedancePaSPerM] (defaulting to
 * `rightReference.material.unrelaxedCharacteristicImpedance`) terminate the left and right
 * computational buffers when configured as [RelaxationEndCondition.RADIATING_CHARACTERISTIC].
 */
class LayeredRelaxationDuctParameters(
  val leftReference: LayeredRelaxationReferenceBuffer,
  interiorLayers: List<LayeredRelaxationInteriorLayer>,
  val rightReference: LayeredRelaxationReferenceBuffer,
  val crossSectionAreaM2: Double,
  val leftBufferCellCount: Int,
  interiorLayerCellCounts: List<Int>,
  val rightBufferCellCount: Int,
  val boundaryConditions: RelaxationAcousticBoundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
  val leftRadiationImpedancePaSPerM: Double = leftReference.material.unrelaxedCharacteristicImpedance,
  val rightRadiationImpedancePaSPerM: Double = rightReference.material.unrelaxedCharacteristicImpedance,
) {
  /** Immutable defensively copied list of finite physical interior layers (`K >= 0`). */
  val interiorLayers: List<LayeredRelaxationInteriorLayer> = interiorLayers.toList()

  /** Immutable defensively copied cell counts corresponding 1:1 with [interiorLayers]. */
  val interiorLayerCellCounts: List<Int> = interiorLayerCellCounts.toList()

  /** Total region count `M = K + 2 >= 2`. */
  val regionCount: Int = this.interiorLayers.size + 2

  /** Total pressure/strain cell count `N`. */
  val cellCount: Int

  /** Total particle-velocity face count `N + 1`. */
  val faceCount: Int

  /** Total computational domain length `L_leftBuf + Σ L_interior + L_rightBuf` (`m`). */
  val totalComputationalLengthMeters: Double

  /** Smallest cell spacing `Δx_min = min_r Δx_r` (`m`) used in global CFL enforcement. */
  val minDxMeters: Double

  /** Largest cell spacing `Δx_max = max_r Δx_r` (`m`). */
  val maxDxMeters: Double

  /** Global maximum unrelaxed sound speed `c_{∞,max} = max_r c_{∞,r}` (`m/s`). */
  val maxUnrelaxedSoundSpeedMPerS: Double

  /** Maximum internal substep duration satisfying `c_{∞,max} · Δt / Δx_min ≤ 0.9` (`s`). */
  val maxStableSubstepDt: Double

  /** True when every region is strictly lossless (`Σ Δ = 0` across all materials). */
  val isLossless: Boolean

  /** Immutable region metadata ordered from left reference buffer to right reference buffer. */
  val regions: List<LayeredRelaxationRegionMetadata>

  /** Immutable interface metadata for every adjacent material boundary (`M − 1 >= 1`). */
  val interfaces: List<LayeredRelaxationInterfaceMetadata>

  /** True when all regions share identical cell width `Δx` within `1e-12` relative tolerance. */
  val isUniformGrid: Boolean

  private val cellDxArr: DoubleArray
  private val cellCenterArr: DoubleArray
  private val facePosArr: DoubleArray
  private val faceMassPerAreaArr: DoubleArray
  private val faceRhoArr: DoubleArray
  private val cellRegionArr: IntArray

  init {
    require(crossSectionAreaM2.isFinite() && crossSectionAreaM2 > 0.0) {
      "crossSectionAreaM2 must be finite and > 0 m^2, got $crossSectionAreaM2"
    }
    require(this.interiorLayerCellCounts.size == this.interiorLayers.size) {
      "interiorLayerCellCounts size (${this.interiorLayerCellCounts.size}) must equal interiorLayers size (${this.interiorLayers.size})"
    }
    require(leftBufferCellCount >= 1) {
      "leftBufferCellCount must be >= 1, got $leftBufferCellCount"
    }
    require(rightBufferCellCount >= 1) {
      "rightBufferCellCount must be >= 1, got $rightBufferCellCount"
    }
    for (k in this.interiorLayerCellCounts.indices) {
      require(this.interiorLayerCellCounts[k] >= 1) {
        "interior layer $k cell count must be >= 1, got ${this.interiorLayerCellCounts[k]}"
      }
    }
    require(leftRadiationImpedancePaSPerM.isFinite() && leftRadiationImpedancePaSPerM > 0.0) {
      "leftRadiationImpedancePaSPerM must be finite and > 0 Pa·s/m, got $leftRadiationImpedancePaSPerM"
    }
    require(rightRadiationImpedancePaSPerM.isFinite() && rightRadiationImpedancePaSPerM > 0.0) {
      "rightRadiationImpedancePaSPerM must be finite and > 0 Pa·s/m, got $rightRadiationImpedancePaSPerM"
    }

    var totalCellsLong = leftBufferCellCount.toLong() + rightBufferCellCount.toLong()
    for (c in this.interiorLayerCellCounts) {
      totalCellsLong += c.toLong()
    }
    require(totalCellsLong in MIN_ACOUSTIC_CELLS.toLong()..MAX_ACOUSTIC_CELLS.toLong()) {
      "total cellCount ($totalCellsLong) must be in $MIN_ACOUSTIC_CELLS..$MAX_ACOUSTIC_CELLS"
    }
    cellCount = totalCellsLong.toInt()
    faceCount = cellCount + 1

    cellDxArr = DoubleArray(cellCount)
    cellCenterArr = DoubleArray(cellCount)
    facePosArr = DoubleArray(faceCount)
    faceMassPerAreaArr = DoubleArray(faceCount)
    faceRhoArr = DoubleArray(faceCount)
    cellRegionArr = IntArray(cellCount)

    val builtRegions = ArrayList<LayeredRelaxationRegionMetadata>(regionCount)
    var cursorCell = 0
    var cursorX = 0.0
    var cInfMax = 0.0
    var minDx = Double.POSITIVE_INFINITY
    var maxDx = 0.0
    var allLossless = true

    fun appendRegion(
      regionIdx: Int,
      isRef: Boolean,
      label: String,
      material: AcousticRelaxationMaterial,
      length: Double,
      nCells: Int,
    ) {
      val localDx = length / nCells
      require(localDx.isFinite() && localDx > 0.0) {
        "derived spacing dx in region $regionIdx ($label) must be finite and > 0 m, got $localDx"
      }
      val invDx = 1.0 / localDx
      require(invDx.isFinite() && invDx > 0.0) {
        "derived 1/dx in region $regionIdx ($label) must be finite and > 0 m^-1, got $invDx"
      }
      val cellVol = crossSectionAreaM2 * localDx
      require(cellVol.isFinite() && cellVol > 0.0) {
        "derived cell volume A*dx in region $regionIdx ($label) must be finite and > 0 m^3, got $cellVol"
      }
      val elasticCoeff = 0.5 * material.relaxedBulkModulusPa * cellVol
      require(elasticCoeff.isFinite() && elasticCoeff > 0.0) {
        "derived elastic energy coeff in region $regionIdx ($label) must be finite and > 0, got $elasticCoeff"
      }
      val kineticCoeff = 0.5 * material.densityKgPerM3 * cellVol
      require(kineticCoeff.isFinite() && kineticCoeff > 0.0) {
        "derived kinetic energy coeff in region $regionIdx ($label) must be finite and > 0, got $kineticCoeff"
      }

      if (!material.isLossless) allLossless = false
      cInfMax = max(cInfMax, material.unrelaxedSoundSpeedMPerS)
      minDx = min(minDx, localDx)
      maxDx = max(maxDx, localDx)

      val startX = cursorX
      for (local in 0 until nCells) {
        val i = cursorCell + local
        cellDxArr[i] = localDx
        cellRegionArr[i] = regionIdx
        facePosArr[i] = startX + local * localDx
        cellCenterArr[i] = startX + (local + 0.5) * localDx
      }
      val endX = startX + length
      require(endX.isFinite() && endX > startX) {
        "cumulative position overflowed at region $regionIdx ($label)"
      }

      builtRegions.add(
        LayeredRelaxationRegionMetadata(
          regionIndex = regionIdx,
          isReferenceBuffer = isRef,
          label = label,
          material = material,
          startCellIndex = cursorCell,
          endCellExclusive = cursorCell + nCells,
          startMeters = startX,
          endMeters = endX,
          lengthMeters = length,
          dxMeters = localDx,
        ),
      )
      cursorCell += nCells
      cursorX = endX
    }

    appendRegion(
      regionIdx = 0,
      isRef = true,
      label = leftReference.displayLabel("Left Reference"),
      material = leftReference.material,
      length = leftReference.bufferLengthMeters,
      nCells = leftBufferCellCount,
    )
    for (k in this.interiorLayers.indices) {
      val layer = this.interiorLayers[k]
      appendRegion(
        regionIdx = k + 1,
        isRef = false,
        label = layer.displayLabel(k),
        material = layer.material,
        length = layer.thicknessMeters,
        nCells = this.interiorLayerCellCounts[k],
      )
    }
    appendRegion(
      regionIdx = regionCount - 1,
      isRef = true,
      label = rightReference.displayLabel("Right Reference"),
      material = rightReference.material,
      length = rightReference.bufferLengthMeters,
      nCells = rightBufferCellCount,
    )
    facePosArr[cellCount] = cursorX

    regions = builtRegions.toList()
    totalComputationalLengthMeters = cursorX
    minDxMeters = minDx
    maxDxMeters = maxDx
    maxUnrelaxedSoundSpeedMPerS = cInfMax
    isLossless = allLossless
    isUniformGrid = (maxDx - minDx) <= 1e-12 * maxDx

    val stableDt = (MAX_ACOUSTIC_COURANT_NUMBER * minDxMeters) / maxUnrelaxedSoundSpeedMPerS
    require(stableDt.isFinite() && stableDt > 0.0) {
      "derived maxStableSubstepDt (using c_inf_max=$maxUnrelaxedSoundSpeedMPerS m/s, dx_min=$minDxMeters m) must be finite and > 0 s, got $stableDt"
    }
    maxStableSubstepDt = stableDt

    // Dual control-volume face masses M_j = 0.5 * (rho_{j-1} dx_{j-1} + rho_j dx_j)
    // and effective face densities rho_j^face = M_j / (0.5 * (dx_{j-1} + dx_j)).
    val rhoLeft0 = regions[0].material.densityKgPerM3
    val dxLeft0 = cellDxArr[0]
    faceMassPerAreaArr[0] = 0.5 * rhoLeft0 * dxLeft0
    faceRhoArr[0] = rhoLeft0
    require(faceMassPerAreaArr[0].isFinite() && faceMassPerAreaArr[0] > 0.0) {
      "left boundary face mass must be finite and > 0"
    }

    for (j in 1 until cellCount) {
      val rhoL = regions[cellRegionArr[j - 1]].material.densityKgPerM3
      val rhoR = regions[cellRegionArr[j]].material.densityKgPerM3
      val dxL = cellDxArr[j - 1]
      val dxR = cellDxArr[j]
      val mFace = 0.5 * (rhoL * dxL + rhoR * dxR)
      val dxSum = dxL + dxR
      val rhoEff = (rhoL * dxL + rhoR * dxR) / dxSum
      require(mFace.isFinite() && mFace > 0.0 && rhoEff.isFinite() && rhoEff > 0.0) {
        "derived face inertia invalid at face $j (mass=$mFace, rhoEff=$rhoEff)"
      }
      faceMassPerAreaArr[j] = mFace
      faceRhoArr[j] = rhoEff
    }

    val rhoRightN = regions[regionCount - 1].material.densityKgPerM3
    val dxRightN = cellDxArr[cellCount - 1]
    faceMassPerAreaArr[cellCount] = 0.5 * rhoRightN * dxRightN
    faceRhoArr[cellCount] = rhoRightN
    require(faceMassPerAreaArr[cellCount].isFinite() && faceMassPerAreaArr[cellCount] > 0.0) {
      "right boundary face mass must be finite and > 0"
    }

    // Validate radiating boundary coefficients against the max stable substep.
    val betaLeft = (0.5 * maxStableSubstepDt * leftRadiationImpedancePaSPerM) / (rhoLeft0 * dxLeft0)
    val betaRight = (0.5 * maxStableSubstepDt * rightRadiationImpedancePaSPerM) / (rhoRightN * dxRightN)
    require(betaLeft.isFinite() && betaLeft >= 0.0 && betaRight.isFinite() && betaRight >= 0.0) {
      "derived radiating boundary coefficients invalid (betaL=$betaLeft, betaR=$betaRight)"
    }

    // Build interface metadata aligned exactly with shared velocity faces.
    val builtInterfaces = ArrayList<LayeredRelaxationInterfaceMetadata>(regionCount - 1)
    for (k in 0 until regionCount - 1) {
      val leftReg = regions[k]
      val rightReg = regions[k + 1]
      val faceIdx = leftReg.endCellExclusive
      builtInterfaces.add(
        LayeredRelaxationInterfaceMetadata(
          interfaceIndex = k,
          faceIndex = faceIdx,
          positionMeters = facePosArr[faceIdx],
          leftRegionIndex = k,
          rightRegionIndex = k + 1,
          leftLabel = leftReg.label,
          rightLabel = rightReg.label,
          leftMaterial = leftReg.material,
          rightMaterial = rightReg.material,
          effectiveFaceDensityKgPerM3 = faceRhoArr[faceIdx],
        ),
      )
    }
    interfaces = builtInterfaces.toList()
  }

  /** Number of finite physical interior layers (`K = regionCount - 2 >= 0`). */
  val interiorLayerCount: Int get() = interiorLayers.size

  /** Global CFL Courant number `C = c_{∞,max} · dt / Δx_min` for step duration [dt]. */
  fun maxUnrelaxedCourantNumber(dt: Double): Double = (maxUnrelaxedSoundSpeedMPerS * dt) / minDxMeters

  fun cellDxAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return cellDxArr[cellIndex]
  }

  fun cellCenterPositionAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return cellCenterArr[cellIndex]
  }

  fun facePositionAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds for $faceCount" }
    return facePosArr[faceIndex]
  }

  fun faceMassPerAreaAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds for $faceCount" }
    return faceMassPerAreaArr[faceIndex]
  }

  fun faceDensityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds for $faceCount" }
    return faceRhoArr[faceIndex]
  }

  fun regionIndexForCell(cellIndex: Int): Int {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return cellRegionArr[cellIndex]
  }

  fun cellDxCopy(): DoubleArray = cellDxArr.copyOf()
  fun cellCentersCopy(): DoubleArray = cellCenterArr.copyOf()
  fun facePositionsCopy(): DoubleArray = facePosArr.copyOf()
  fun faceDensitiesCopy(): DoubleArray = faceRhoArr.copyOf()

  internal fun copyCellDxIntoInternal(target: DoubleArray) {
    cellDxArr.copyInto(target)
  }

  internal fun copyFaceMassPerAreaIntoInternal(target: DoubleArray) {
    faceMassPerAreaArr.copyInto(target)
  }

  internal fun copyFaceDensitiesIntoInternal(target: DoubleArray) {
    faceRhoArr.copyInto(target)
  }

  /**
   * Converts directly to a Stage 6X [DispersiveLayeredAcousticConfiguration] for frequency-domain
   * comparison without duplicating any transfer-matrix physics.
   *
   * Outer reference buffers retain metadata only in Stage 6X and remain semi-infinite reference
   * media; every interior layer retains its exact physical thickness.
   */
  fun toDispersiveLayeredConfiguration(label: String = ""): DispersiveLayeredAcousticConfiguration {
    val layers = ArrayList<DispersiveAcousticLayer>(regionCount)
    layers.add(
      DispersiveAcousticLayer(
        material = leftReference.material,
        thicknessMeters = leftReference.bufferLengthMeters,
        label = leftReference.displayLabel("Left Reference"),
      ),
    )
    for (k in interiorLayers.indices) {
      val interior = interiorLayers[k]
      layers.add(
        DispersiveAcousticLayer(
          material = interior.material,
          thicknessMeters = interior.thicknessMeters,
          label = interior.displayLabel(k),
        ),
      )
    }
    layers.add(
      DispersiveAcousticLayer(
        material = rightReference.material,
        thicknessMeters = rightReference.bufferLengthMeters,
        label = rightReference.displayLabel("Right Reference"),
      ),
    )
    return DispersiveLayeredAcousticConfiguration(layers, label = label)
  }

  companion object {
    /**
     * Convenience factory that partitions each reference buffer and physical interior layer into
     * integer cell counts targeting [targetDxMeters], while preserving **exact** physical layer
     * thicknesses via piecewise-uniform spacing `Δx_r = L_r / N_r`.
     */
    fun fromTargetGridSpacing(
      leftReference: LayeredRelaxationReferenceBuffer,
      interiorLayers: List<LayeredRelaxationInteriorLayer>,
      rightReference: LayeredRelaxationReferenceBuffer,
      crossSectionAreaM2: Double,
      targetDxMeters: Double,
      minCellsPerRegion: Int = 1,
      boundaryConditions: RelaxationAcousticBoundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      leftRadiationImpedancePaSPerM: Double = leftReference.material.unrelaxedCharacteristicImpedance,
      rightRadiationImpedancePaSPerM: Double = rightReference.material.unrelaxedCharacteristicImpedance,
    ): LayeredRelaxationDuctParameters {
      require(targetDxMeters.isFinite() && targetDxMeters > 0.0) {
        "targetDxMeters must be finite and > 0 m, got $targetDxMeters"
      }
      require(minCellsPerRegion >= 1) {
        "minCellsPerRegion must be >= 1, got $minCellsPerRegion"
      }
      fun cellsFor(length: Double, name: String): Int {
        val needed = ceil(length / targetDxMeters)
        require(needed.isFinite() && needed >= 0.0 && needed <= MAX_ACOUSTIC_CELLS.toDouble()) {
          "derived cell count for $name ($needed) exceeds allowed range"
        }
        return max(minCellsPerRegion, needed.toInt())
      }
      return LayeredRelaxationDuctParameters(
        leftReference = leftReference,
        interiorLayers = interiorLayers,
        rightReference = rightReference,
        crossSectionAreaM2 = crossSectionAreaM2,
        leftBufferCellCount = cellsFor(leftReference.bufferLengthMeters, "leftReference"),
        interiorLayerCellCounts = interiorLayers.mapIndexed { idx, l ->
          cellsFor(l.thicknessMeters, "interiorLayer[$idx]")
        },
        rightBufferCellCount = cellsFor(rightReference.bufferLengthMeters, "rightReference"),
        boundaryConditions = boundaryConditions,
        leftRadiationImpedancePaSPerM = leftRadiationImpedancePaSPerM,
        rightRadiationImpedancePaSPerM = rightRadiationImpedancePaSPerM,
      )
    }
  }
}

/**
 * Physically distinct discrete energy, dissipation, and per-boundary outflow accounting (`J`) for
 * the heterogeneous layered relaxation engine.
 *
 * - [kineticEnergy]: `½ A Σ_{j=0..N} w_j M_j u_j²` where `M_j = ½ (ρ_{j-1} Δx_{j-1} + ρ_j Δx_j)`
 *   on interior faces, `½ ρ₀ Δx₀` at `j = 0`, `½ ρ_{N-1} Δx_{N-1}` at `j = N` (`w = 0` rigid, `1`
 *   open or radiating since the half-cell mass is already included in `M_0, M_N`).
 * - [strainEnergy]: `A Σ_{i=0..N-1} Δx_i (K_{0,i} / 2) e_i²`.
 * - [relaxationMemoryEnergy]: `A Σ_{i=0..N-1} Δx_i (K_{0,i} / 2) Σ_{Δ_r > 0} m_{r,i}² / Δ_r`.
 * - [storedTotalEnergy]: `kineticEnergy + strainEnergy + relaxationMemoryEnergy`.
 * - [cumulativeRelaxationDissipation]: strictly non-negative, monotonically accumulated exact
 *   constitutive dissipation across all relaxing cells (never includes numerical drift or outflow).
 * - [leftBoundaryEnergyOutflow]: cumulative outward energy transfer across `x = 0` (`>= 0`).
 * - [rightBoundaryEnergyOutflow]: cumulative outward energy transfer across `x = L` (`>= 0`).
 * - [cumulativeBoundaryEnergyOutflow]: `leftBoundaryEnergyOutflow + rightBoundaryEnergyOutflow`.
 */
data class LayeredRelaxationEnergy(
  val kineticEnergy: Double,
  val strainEnergy: Double,
  val relaxationMemoryEnergy: Double,
  val storedTotalEnergy: Double,
  val cumulativeRelaxationDissipation: Double,
  val leftBoundaryEnergyOutflow: Double,
  val rightBoundaryEnergyOutflow: Double,
  val initialTotalEnergy: Double,
) {
  val constitutiveStoredEnergy: Double get() = strainEnergy + relaxationMemoryEnergy
  val cumulativeBoundaryEnergyOutflow: Double get() = leftBoundaryEnergyOutflow + rightBoundaryEnergyOutflow

  /** Discrete energy balance residual `(E_stored + Q_relax + E_out,L + E_out,R) − E₀` (`J`). */
  val energyBalanceResidual: Double
    get() = (storedTotalEnergy + cumulativeRelaxationDissipation + cumulativeBoundaryEnergyOutflow) - initialTotalEnergy

  /** Relative energy balance residual divided by `E₀` (or `0.0` when `E₀ == 0`). */
  val relativeEnergyBalanceResidual: Double
    get() = if (initialTotalEnergy > 0.0) energyBalanceResidual / initialTotalEnergy else 0.0

  fun isFinite(): Boolean =
    kineticEnergy.isFinite() &&
      strainEnergy.isFinite() &&
      relaxationMemoryEnergy.isFinite() &&
      storedTotalEnergy.isFinite() &&
      cumulativeRelaxationDissipation.isFinite() &&
      leftBoundaryEnergyOutflow.isFinite() &&
      rightBoundaryEnergyOutflow.isFinite() &&
      initialTotalEnergy.isFinite()
}

/**
 * Validated, defensively copied initial state for [LayeredRelaxationWaveEngine].
 *
 * Memory variables are stored as a per-cell array of arrays (`memoryByCell[cellIndex]` having exact
 * length equal to that cell's material `mechanismCount`), enabling completely different mechanism
 * counts in different adjoining layers without wasted slots or invalid coupling.
 */
class LayeredRelaxationInitialState(
  val parameters: LayeredRelaxationDuctParameters,
  strain: DoubleArray,
  velocity: DoubleArray,
  memoryByCell: Array<DoubleArray>,
) {
  private val strainData: DoubleArray
  private val velocityData: DoubleArray
  private val memoryData: Array<DoubleArray>

  init {
    val n = parameters.cellCount
    require(strain.size == n) {
      "strain length (${strain.size}) must equal parameters.cellCount ($n)"
    }
    require(velocity.size == n + 1) {
      "velocity length (${velocity.size}) must equal parameters.faceCount (${n + 1})"
    }
    require(memoryByCell.size == n) {
      "memoryByCell length (${memoryByCell.size}) must equal parameters.cellCount ($n)"
    }

    val eCopy = strain.copyOf()
    val uCopy = velocity.copyOf()
    for (i in 0 until n) {
      require(eCopy[i].isFinite()) { "initial strain at cell $i must be finite, got ${eCopy[i]}" }
    }
    for (j in 0..n) {
      require(uCopy[j].isFinite()) { "initial velocity at face $j must be finite, got ${uCopy[j]}" }
    }
    val bc = parameters.boundaryConditions
    if (bc.left == RelaxationEndCondition.RIGID_CLOSED) {
      require(uCopy[0] == 0.0) {
        "rigid left endpoint requires zero initial particle velocity (got u[0]=${uCopy[0]})"
      }
    }
    if (bc.right == RelaxationEndCondition.RIGID_CLOSED) {
      require(uCopy[n] == 0.0) {
        "rigid right endpoint requires zero initial particle velocity (got u[$n]=${uCopy[n]})"
      }
    }

    val mCopy = Array(n) { i ->
      val region = parameters.regions[parameters.regionIndexForCell(i)]
      val expectedCount = region.material.mechanismCount
      val row = memoryByCell[i]
      require(row.size == expectedCount) {
        "memoryByCell[$i] length (${row.size}) must equal region ${region.regionIndex} mechanismCount ($expectedCount)"
      }
      val rowCopy = row.copyOf()
      for (k in 0 until expectedCount) {
        require(rowCopy[k].isFinite()) {
          "initial memory m[cell=$i][mech=$k] must be finite, got ${rowCopy[k]}"
        }
        if (region.material.strengthAt(k) == 0.0) {
          require(rowCopy[k] == 0.0) {
            "zero-strength mechanism $k in cell $i requires zero initial memory (got ${rowCopy[k]})"
          }
        }
      }
      rowCopy
    }

    strainData = eCopy
    velocityData = uCopy
    memoryData = mCopy
  }

  val cellCount: Int get() = strainData.size
  val faceCount: Int get() = velocityData.size

  fun strainAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return strainData[cellIndex]
  }

  fun velocityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds for $faceCount" }
    return velocityData[faceIndex]
  }

  fun memoryAt(cellIndex: Int, mechanismIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    val row = memoryData[cellIndex]
    require(mechanismIndex in row.indices) {
      "mechanismIndex $mechanismIndex out of bounds for cell $cellIndex (count=${row.size})"
    }
    return row[mechanismIndex]
  }

  fun copyStrainInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    strainData.copyInto(target)
  }

  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == faceCount) { "target length (${target.size}) must equal faceCount ($faceCount)" }
    velocityData.copyInto(target)
  }

  internal fun copyCellMemoryInto(cellIndex: Int, target: DoubleArray, destOffset: Int) {
    memoryData[cellIndex].copyInto(target, destinationOffset = destOffset)
  }

  companion object {
    /** Zero-state equilibrium initialization across all regions and relaxation mechanisms. */
    fun equilibrium(parameters: LayeredRelaxationDuctParameters): LayeredRelaxationInitialState {
      val n = parameters.cellCount
      val m = Array(n) { i ->
        DoubleArray(parameters.regions[parameters.regionIndexForCell(i)].material.mechanismCount)
      }
      return LayeredRelaxationInitialState(
        parameters = parameters,
        strain = DoubleArray(n),
        velocity = DoubleArray(parameters.faceCount),
        memoryByCell = m,
      )
    }

    /**
     * Localized traveling Gaussian acoustic pressure pulse launched inside uniform region
     * [sourceRegionIndex] (default `0`, the left reference buffer):
     * - `p'(x_i, 0) = A_p exp(-(x_i - x_0)² / (2σ²))`
     * - `u(x_j, 0) = ± p'(x_j, 0) / Z_eff` (`+` for RIGHT, `−` for LEFT)
     * - When [useUnrelaxedImpedance] is `true`, uses `K_eff = K_∞`, `Z_eff = Z_∞`, and sets
     *   `m_{r,i} = Δ_r e_i` so the initial pressure matches `p'(x_i, 0)` exactly on the frozen
     *   high-frequency branch.
     * - Requires the `±3σ` support region to lie cleanly inside [sourceRegionIndex] so the pulse
     *   starts in a single homogeneous medium with zero interface truncation.
     */
    fun gaussianPressurePulse(
      parameters: LayeredRelaxationDuctParameters,
      amplitudePa: Double,
      centerMeters: Double,
      widthMeters: Double,
      direction: AcousticPropagationDirection,
      sourceRegionIndex: Int = 0,
      useUnrelaxedImpedance: Boolean = true,
    ): LayeredRelaxationInitialState {
      require(sourceRegionIndex in parameters.regions.indices) {
        "sourceRegionIndex $sourceRegionIndex out of bounds for regionCount ${parameters.regionCount}"
      }
      val src = parameters.regions[sourceRegionIndex]
      require(amplitudePa.isFinite()) { "amplitudePa must be finite, got $amplitudePa" }
      require(widthMeters.isFinite() && widthMeters >= src.dxMeters) {
        "widthMeters ($widthMeters m) must be finite and >= source region dx (${src.dxMeters} m)"
      }
      require(centerMeters.isFinite() && centerMeters > src.startMeters && centerMeters < src.endMeters) {
        "centerMeters ($centerMeters m) must lie strictly inside region $sourceRegionIndex (${src.startMeters}..${src.endMeters} m)"
      }
      val halfSupport = LAYERED_PULSE_SUPPORT_SIGMAS * widthMeters
      val tol = 1e-12 * parameters.totalComputationalLengthMeters
      require(centerMeters - halfSupport >= src.startMeters - tol && centerMeters + halfSupport <= src.endMeters + tol) {
        "significant pulse region (±${LAYERED_PULSE_SUPPORT_SIGMAS}σ = ±$halfSupport m around $centerMeters m) " +
          "must lie within region $sourceRegionIndex [${src.startMeters}, ${src.endMeters}] m"
      }

      val mat = src.material
      val kEff = if (useUnrelaxedImpedance) mat.unrelaxedBulkModulusPa else mat.relaxedBulkModulusPa
      val zEff = if (useUnrelaxedImpedance) mat.unrelaxedCharacteristicImpedance else mat.relaxedCharacteristicImpedance
      val invTwoWidthSq = 1.0 / (2.0 * widthMeters * widthMeters)
      val velocityAmp = (direction.sign * amplitudePa) / zEff

      val n = parameters.cellCount
      val e = DoubleArray(n)
      val m = Array(n) { i ->
        DoubleArray(parameters.regions[parameters.regionIndexForCell(i)].material.mechanismCount)
      }
      for (i in src.startCellIndex until src.endCellExclusive) {
        val d = parameters.cellCenterPositionAt(i) - centerMeters
        val pVal = amplitudePa * exp(-(d * d) * invTwoWidthSq)
        val eVal = pVal / kEff
        require(eVal.isFinite()) { "initial strain overflowed at cell $i" }
        e[i] = eVal
        if (useUnrelaxedImpedance) {
          val row = m[i]
          for (k in row.indices) {
            val delta = mat.strengthAt(k)
            row[k] = if (delta == 0.0) 0.0 else delta * eVal
          }
        }
      }

      val u = DoubleArray(n + 1)
      val bc = parameters.boundaryConditions
      val faceStart = src.startCellIndex
      val faceEnd = src.endCellExclusive
      for (j in faceStart..faceEnd) {
        if ((j == 0 && bc.left == RelaxationEndCondition.RIGID_CLOSED) ||
          (j == n && bc.right == RelaxationEndCondition.RIGID_CLOSED)
        ) {
          u[j] = 0.0
        } else {
          val d = parameters.facePositionAt(j) - centerMeters
          val uVal = velocityAmp * exp(-(d * d) * invTwoWidthSq)
          require(uVal.isFinite()) { "initial velocity overflowed at face $j" }
          u[j] = uVal
        }
      }

      return LayeredRelaxationInitialState(parameters, e, u, m)
    }

    /** Convenience launcher for a right-traveling Gaussian pressure pulse. */
    fun rightTravelingGaussianPulse(
      parameters: LayeredRelaxationDuctParameters,
      amplitudePa: Double,
      centerMeters: Double,
      widthMeters: Double,
      sourceRegionIndex: Int = 0,
      useUnrelaxedImpedance: Boolean = true,
    ): LayeredRelaxationInitialState = gaussianPressurePulse(
      parameters = parameters,
      amplitudePa = amplitudePa,
      centerMeters = centerMeters,
      widthMeters = widthMeters,
      direction = AcousticPropagationDirection.RIGHT,
      sourceRegionIndex = sourceRegionIndex,
      useUnrelaxedImpedance = useUnrelaxedImpedance,
    )

    /** Convenience launcher for a left-traveling Gaussian pressure pulse. */
    fun leftTravelingGaussianPulse(
      parameters: LayeredRelaxationDuctParameters,
      amplitudePa: Double,
      centerMeters: Double,
      widthMeters: Double,
      sourceRegionIndex: Int = parameters.regionCount - 1,
      useUnrelaxedImpedance: Boolean = true,
    ): LayeredRelaxationInitialState = gaussianPressurePulse(
      parameters = parameters,
      amplitudePa = amplitudePa,
      centerMeters = centerMeters,
      widthMeters = widthMeters,
      direction = AcousticPropagationDirection.LEFT,
      sourceRegionIndex = sourceRegionIndex,
      useUnrelaxedImpedance = useUnrelaxedImpedance,
    )

    /**
     * Smooth standing-wave strain profile with zero initial particle velocity for closed/open
     * cavity configurations (no radiating ends).
     *
     * For uniform media, initializes the exact Stage 6R/6Z discrete cavity mode (`cos` or `sin`).
     * For heterogeneous media, initializes a physically consistent standing-wave spatial profile
     * satisfying the outer boundary symmetry (exciting coupled multi-layer modes).
     */
    fun standingWaveMode(
      parameters: LayeredRelaxationDuctParameters,
      modeNumber: Int,
      strainAmplitude: Double,
      initializeUnrelaxedMemory: Boolean = false,
    ): LayeredRelaxationInitialState {
      val bc = parameters.boundaryConditions
      require(!bc.hasRadiatingEnd) {
        "standingWaveMode is defined only for ideal rigid/open boundary pairs, not ${bc.label}"
      }
      require(modeNumber >= 1) { "modeNumber must be >= 1, got $modeNumber" }
      require(strainAmplitude.isFinite()) { "strainAmplitude must be finite, got $strainAmplitude" }

      val leftRigid = bc.left == RelaxationEndCondition.RIGID_CLOSED
      val rightRigid = bc.right == RelaxationEndCondition.RIGID_CLOSED
      val kCont = when {
        leftRigid && rightRigid -> (modeNumber * PI) / parameters.totalComputationalLengthMeters
        !leftRigid && !rightRigid -> (modeNumber * PI) / parameters.totalComputationalLengthMeters
        else -> ((modeNumber - 0.5) * PI) / parameters.totalComputationalLengthMeters
      }

      val n = parameters.cellCount
      val e = DoubleArray(n) { i ->
        val x = parameters.cellCenterPositionAt(i)
        val shape = if (leftRigid) cos(kCont * x) else sin(kCont * x)
        strainAmplitude * shape
      }
      val u = DoubleArray(n + 1)
      val m = Array(n) { i ->
        val mat = parameters.regions[parameters.regionIndexForCell(i)].material
        DoubleArray(mat.mechanismCount) { k ->
          val delta = mat.strengthAt(k)
          if (!initializeUnrelaxedMemory || delta == 0.0) 0.0 else delta * e[i]
        }
      }
      return LayeredRelaxationInitialState(parameters, e, u, m)
    }

    /**
     * Converts a Stage 6Z [RelaxationAcousticInitialState] on a matching uniform single-material
     * duct directly into a [LayeredRelaxationInitialState] for cross-engine verification.
     */
    fun fromUniformStage6zState(
      parameters: LayeredRelaxationDuctParameters,
      stage6zState: RelaxationAcousticInitialState,
    ): LayeredRelaxationInitialState {
      require(stage6zState.cellCount == parameters.cellCount) {
        "stage6zState cellCount (${stage6zState.cellCount}) must match parameters (${parameters.cellCount})"
      }
      val n = parameters.cellCount
      val e = DoubleArray(n) { i -> stage6zState.strainAt(i) }
      val u = DoubleArray(n + 1) { j -> stage6zState.velocityAt(j) }
      val m = Array(n) { i ->
        val mc = parameters.regions[parameters.regionIndexForCell(i)].material.mechanismCount
        require(mc == stage6zState.mechanismCount) {
          "region mechanismCount ($mc) must match stage6zState (${stage6zState.mechanismCount}) at cell $i"
        }
        DoubleArray(mc) { k -> stage6zState.memoryAt(k, i) }
      }
      return LayeredRelaxationInitialState(parameters, e, u, m)
    }
  }
}

/**
 * Immutable, defensively copied snapshot of [LayeredRelaxationWaveEngine] state in SI units.
 */
class LayeredRelaxationSnapshot internal constructor(
  val timeSeconds: Double,
  val stepCount: Long,
  val cellCount: Int,
  val faceCount: Int,
  val maxUnrelaxedSoundSpeedMPerS: Double,
  val minDxMeters: Double,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val energy: LayeredRelaxationEnergy,
  val maxAbsPressurePa: Double,
  val maxAbsVelocityMPerS: Double,
  val maxAbsStrain: Double,
  val boundaryConditions: RelaxationAcousticBoundaryConditions,
  val leftRadiationImpedancePaSPerM: Double,
  val rightRadiationImpedancePaSPerM: Double,
  val regions: List<LayeredRelaxationRegionMetadata>,
  val interfaces: List<LayeredRelaxationInterfaceMetadata>,
  pressure: DoubleArray,
  velocity: DoubleArray,
  strain: DoubleArray,
  energyDensity: DoubleArray,
  dissipationRateDensity: DoubleArray,
  intensity: DoubleArray,
  cellCenters: DoubleArray,
  facePositions: DoubleArray,
) {
  private val pressureData: DoubleArray = pressure.copyOf()
  private val velocityData: DoubleArray = velocity.copyOf()
  private val strainData: DoubleArray = strain.copyOf()
  private val energyDensityData: DoubleArray = energyDensity.copyOf()
  private val dissipationRateData: DoubleArray = dissipationRateDensity.copyOf()
  private val intensityData: DoubleArray = intensity.copyOf()
  private val cellCentersData: DoubleArray = cellCenters.copyOf()
  private val facePositionsData: DoubleArray = facePositions.copyOf()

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

  fun energyDensityAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return energyDensityData[cellIndex]
  }

  fun dissipationRateDensityAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds for $cellCount" }
    return dissipationRateData[cellIndex]
  }

  fun intensityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds for $faceCount" }
    return intensityData[faceIndex]
  }

  fun pressureCopy(): DoubleArray = pressureData.copyOf()
  fun velocityCopy(): DoubleArray = velocityData.copyOf()
  fun strainCopy(): DoubleArray = strainData.copyOf()
  fun energyDensityCopy(): DoubleArray = energyDensityData.copyOf()
  fun dissipationRateDensityCopy(): DoubleArray = dissipationRateData.copyOf()
  fun intensityCopy(): DoubleArray = intensityData.copyOf()
  fun cellCentersCopy(): DoubleArray = cellCentersData.copyOf()
  fun facePositionsCopy(): DoubleArray = facePositionsData.copyOf()
}
