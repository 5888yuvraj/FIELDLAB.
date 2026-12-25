package com.example.physics.acoustics

import kotlin.math.exp
import kotlin.math.max

/** Minimum number of contiguous acoustic layers in a layered duct. */
const val MIN_ACOUSTIC_LAYERS: Int = 2

/** Maximum number of contiguous acoustic layers in a layered duct. */
const val MAX_ACOUSTIC_LAYERS: Int = 4

/**
 * Half-width (in standard deviations `σ`) required to lie inside the uniform source layer when
 * initializing a localized traveling Gaussian pressure pulse (`exp(-9/2) ≈ 0.0111`).
 */
const val LAYERED_PULSE_SUPPORT_SIGMAS: Double = 3.0

/**
 * Validated, immutable SI parameters for a single contiguous homogeneous acoustic layer inside a
 * layered 1D duct.
 *
 * - [cellCount]: positive number of pressure cells `N_k` assigned to this layer.
 * - [densityKgPerM3]: equilibrium density `ρ_k` (`kg/m³`).
 * - [soundSpeedMPerS]: speed of sound `c_k` (`m/s`).
 * - [label]: optional human-readable material label.
 */
data class AcousticLayer(
  val cellCount: Int,
  val densityKgPerM3: Double,
  val soundSpeedMPerS: Double,
  val label: String = "",
) {
  /** Validated Stage 6R medium descriptor wrapping [densityKgPerM3] and [soundSpeedMPerS]. */
  val medium: AcousticMediumParameters

  init {
    require(cellCount >= 1) {
      "layer cellCount must be >= 1, got $cellCount"
    }
    medium = AcousticMediumParameters(
      densityKgPerM3 = densityKgPerM3,
      soundSpeedMPerS = soundSpeedMPerS,
    )
  }

  /** Characteristic specific acoustic impedance `Z_k = ρ_k · c_k` (`Pa·s/m`). */
  val characteristicImpedance: Double get() = medium.characteristicImpedance

  /** Isentropic bulk modulus `K_k = ρ_k · c_k²` (`Pa`). */
  val bulkModulusPa: Double get() = medium.bulkModulusPa

  /** Display label falling back to `"Layer"` when blank. */
  fun displayLabel(fallbackIndex: Int): String =
    label.trim().ifEmpty { "Layer ${fallbackIndex + 1}" }
}

/**
 * Immutable metadata describing an internal material interface aligned exactly with a velocity
 * face `x_k = Δx · Σ_{i=0..k} N_i`.
 */
data class AcousticInterfaceMetadata(
  val interfaceIndex: Int,
  val faceIndex: Int,
  val positionMeters: Double,
  val leftLayerIndex: Int,
  val rightLayerIndex: Int,
  val leftLabel: String,
  val rightLabel: String,
  val leftMedium: AcousticMediumParameters,
  val rightMedium: AcousticMediumParameters,
  val leftImpedance: Double,
  val rightImpedance: Double,
  val leftSoundSpeedMPerS: Double,
  val rightSoundSpeedMPerS: Double,
)

/**
 * Validated, immutable SI parameters for a one-dimensional layered acoustic duct composed of
 * [MIN_ACOUSTIC_LAYERS] to [MAX_ACOUSTIC_LAYERS] contiguous homogeneous layers sharing uniform
 * grid spacing `Δx = L / N`.
 *
 * Staggered spatial grid:
 * - Pressure cells `p'_i` (`i = 0 .. N-1`) at `x_i = (i + ½) Δx` use layer values `ρ_i, K_i, c_i`.
 * - Particle-velocity faces `u_j` (`j = 0 .. N`) at `x_j = j Δx` use the control-volume effective
 *   density `ρ_j^{face} = (ρ_{j-1} + ρ_j) / 2` on interior faces and the adjacent cell density on
 *   external faces.
 */
class LayeredAcousticDuctParameters(
  val lengthMeters: Double,
  val crossSectionAreaM2: Double,
  val cellCount: Int,
  layers: List<AcousticLayer>,
  val boundaryConditions: AcousticBoundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
) {
  /** Immutable defensively copied ordered list of contiguous acoustic layers. */
  val layers: List<AcousticLayer> = layers.toList()

  /** Uniform spatial grid spacing `Δx = L / N` (`m`). */
  val dx: Double

  /** Number of particle-velocity faces `N + 1`. */
  val faceCount: Int

  /** Single cell volume `V_cell = A · Δx` (`m³`). */
  val cellVolumeM3: Double

  /** Total internal duct volume `V = A · L` (`m³`). */
  val totalVolumeM3: Double

  /** Maximum sound speed across all layers `c_max = max_k c_k` (`m/s`). */
  val maxSoundSpeedMPerS: Double

  /** Maximum internal substep duration satisfying `c_max · Δt / Δx ≤ 0.9` (`s`). */
  val maxStableSubstepDt: Double

  /** Immutable metadata for every internal interface between adjacent layers. */
  val interfaces: List<AcousticInterfaceMetadata>

  private val cellLayerIndices: IntArray
  private val cellDensities: DoubleArray
  private val cellBulkModuli: DoubleArray
  private val cellSoundSpeeds: DoubleArray
  private val faceDensities: DoubleArray
  private val layerStartCells: IntArray
  private val interfacePositions: DoubleArray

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
    require(this.layers.size in MIN_ACOUSTIC_LAYERS..MAX_ACOUSTIC_LAYERS) {
      "layer count must be in $MIN_ACOUSTIC_LAYERS..$MAX_ACOUSTIC_LAYERS, got ${this.layers.size}"
    }

    var totalLayerCells = 0L
    for ((idx, layer) in this.layers.withIndex()) {
      require(layer.cellCount >= 1) {
        "layer $idx cellCount must be >= 1, got ${layer.cellCount}"
      }
      totalLayerCells += layer.cellCount.toLong()
    }
    require(totalLayerCells == cellCount.toLong()) {
      "sum of layer cell counts ($totalLayerCells) must equal total cellCount ($cellCount)"
    }

    dx = lengthMeters / cellCount
    require(dx.isFinite() && dx > 0.0) {
      "derived spatial spacing dx must be finite and > 0 m, got $dx"
    }
    val invDx = 1.0 / dx
    require(invDx.isFinite() && invDx > 0.0) {
      "derived inverse spacing 1 / dx must be finite and > 0 m^-1, got $invDx"
    }

    faceCount = cellCount + 1
    cellVolumeM3 = crossSectionAreaM2 * dx
    require(cellVolumeM3.isFinite() && cellVolumeM3 > 0.0) {
      "derived cell volume A * dx must be finite and > 0 m^3, got $cellVolumeM3"
    }
    totalVolumeM3 = crossSectionAreaM2 * lengthMeters
    require(totalVolumeM3.isFinite() && totalVolumeM3 > 0.0) {
      "derived total volume A * L must be finite and > 0 m^3, got $totalVolumeM3"
    }

    cellLayerIndices = IntArray(cellCount)
    cellDensities = DoubleArray(cellCount)
    cellBulkModuli = DoubleArray(cellCount)
    cellSoundSpeeds = DoubleArray(cellCount)
    layerStartCells = IntArray(this.layers.size)

    var cursor = 0
    var cMax = 0.0
    for ((layerIdx, layer) in this.layers.withIndex()) {
      layerStartCells[layerIdx] = cursor
      val rho = layer.densityKgPerM3
      val c = layer.soundSpeedMPerS
      val k = layer.bulkModulusPa
      val pressureRate = k * invDx
      val potentialCoeff = cellVolumeM3 / (2.0 * k)
      require(pressureRate.isFinite() && pressureRate > 0.0) {
        "derived factor K / dx overflowed in layer $layerIdx: $pressureRate"
      }
      require(potentialCoeff.isFinite() && potentialCoeff > 0.0) {
        "derived potential energy coefficient A * dx / (2K) overflowed in layer $layerIdx: $potentialCoeff"
      }
      cMax = max(cMax, c)
      for (local in 0 until layer.cellCount) {
        val i = cursor + local
        cellLayerIndices[i] = layerIdx
        cellDensities[i] = rho
        cellBulkModuli[i] = k
        cellSoundSpeeds[i] = c
      }
      cursor += layer.cellCount
    }

    maxSoundSpeedMPerS = cMax
    require(maxSoundSpeedMPerS.isFinite() && maxSoundSpeedMPerS > 0.0) {
      "derived maxSoundSpeedMPerS must be finite and > 0 m/s, got $maxSoundSpeedMPerS"
    }
    maxStableSubstepDt = (MAX_ACOUSTIC_COURANT_NUMBER * dx) / maxSoundSpeedMPerS
    require(maxStableSubstepDt.isFinite() && maxStableSubstepDt > 0.0) {
      "derived maxStableSubstepDt must be finite and > 0 s, got $maxStableSubstepDt"
    }

    // Control-volume effective density at every velocity face.
    faceDensities = DoubleArray(faceCount)
    faceDensities[0] = cellDensities[0]
    for (j in 1 until cellCount) {
      val rhoFace = 0.5 * (cellDensities[j - 1] + cellDensities[j])
      require(rhoFace.isFinite() && rhoFace > 0.0) {
        "derived effective face density overflowed at face $j: $rhoFace"
      }
      faceDensities[j] = rhoFace
    }
    faceDensities[cellCount] = cellDensities[cellCount - 1]

    for (j in 0 until faceCount) {
      val rhoFace = faceDensities[j]
      val velocityRate = 1.0 / (rhoFace * dx)
      val kineticCoeff = 0.5 * rhoFace * cellVolumeM3
      require(velocityRate.isFinite() && velocityRate > 0.0) {
        "derived velocity rate factor 1 / (rho_face * dx) overflowed at face $j: $velocityRate"
      }
      require(kineticCoeff.isFinite() && kineticCoeff > 0.0) {
        "derived kinetic energy coefficient 0.5 * rho_face * A * dx overflowed at face $j: $kineticCoeff"
      }
    }

    val interfaceCount = this.layers.size - 1
    interfacePositions = DoubleArray(interfaceCount)
    val builtInterfaces = ArrayList<AcousticInterfaceMetadata>(interfaceCount)
    var faceCursor = 0
    for (k in 0 until interfaceCount) {
      val leftLayer = this.layers[k]
      val rightLayer = this.layers[k + 1]
      faceCursor += leftLayer.cellCount
      val pos = faceCursor * dx
      require(pos.isFinite() && pos > 0.0 && pos < lengthMeters) {
        "derived interface position at interface $k must lie strictly in (0, $lengthMeters), got $pos"
      }
      interfacePositions[k] = pos
      builtInterfaces.add(
        AcousticInterfaceMetadata(
          interfaceIndex = k,
          faceIndex = faceCursor,
          positionMeters = pos,
          leftLayerIndex = k,
          rightLayerIndex = k + 1,
          leftLabel = leftLayer.displayLabel(k),
          rightLabel = rightLayer.displayLabel(k + 1),
          leftMedium = leftLayer.medium,
          rightMedium = rightLayer.medium,
          leftImpedance = leftLayer.characteristicImpedance,
          rightImpedance = rightLayer.characteristicImpedance,
          leftSoundSpeedMPerS = leftLayer.soundSpeedMPerS,
          rightSoundSpeedMPerS = rightLayer.soundSpeedMPerS,
        ),
      )
    }
    interfaces = builtInterfaces.toList()
  }

  /** Number of contiguous layers (2..4). */
  val layerCount: Int get() = layers.size

  /** Starting pressure-cell index (inclusive) for [layerIndex]. */
  fun layerStartCell(layerIndex: Int): Int {
    require(layerIndex in layers.indices) {
      "layerIndex $layerIndex out of bounds for layerCount ${layers.size}"
    }
    return layerStartCells[layerIndex]
  }

  /** Ending pressure-cell index (exclusive) for [layerIndex]. */
  fun layerEndCellExclusive(layerIndex: Int): Int {
    require(layerIndex in layers.indices) {
      "layerIndex $layerIndex out of bounds for layerCount ${layers.size}"
    }
    return layerStartCells[layerIndex] + layers[layerIndex].cellCount
  }

  /** Left boundary coordinate (`m`) of [layerIndex]. */
  fun layerStartMeters(layerIndex: Int): Double = layerStartCell(layerIndex) * dx

  /** Right boundary coordinate (`m`) of [layerIndex]. */
  fun layerEndMeters(layerIndex: Int): Double = layerEndCellExclusive(layerIndex) * dx

  /** Physical thickness (`m`) of [layerIndex]. */
  fun layerLengthMeters(layerIndex: Int): Double {
    require(layerIndex in layers.indices) {
      "layerIndex $layerIndex out of bounds for layerCount ${layers.size}"
    }
    return layers[layerIndex].cellCount * dx
  }

  /** Index of the layer containing pressure cell [cellIndex]. */
  fun layerIndexForCell(cellIndex: Int): Int {
    require(cellIndex in 0 until cellCount) {
      "cellIndex $cellIndex out of bounds for cellCount $cellCount"
    }
    return cellLayerIndices[cellIndex]
  }

  /** Cell-center coordinate `x_i = (i + ½) Δx` (`m`). */
  fun cellCenterPositionAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) {
      "cellIndex $cellIndex out of bounds for cellCount $cellCount"
    }
    return (cellIndex + 0.5) * dx
  }

  /** Face coordinate `x_j = j Δx` (`m`). */
  fun facePositionAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) {
      "faceIndex $faceIndex out of bounds for faceCount $faceCount"
    }
    return faceIndex * dx
  }

  fun cellDensityAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds" }
    return cellDensities[cellIndex]
  }

  fun cellBulkModulusAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds" }
    return cellBulkModuli[cellIndex]
  }

  fun cellSoundSpeedAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds" }
    return cellSoundSpeeds[cellIndex]
  }

  fun faceDensityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds" }
    return faceDensities[faceIndex]
  }

  fun cellDensitiesCopy(): DoubleArray = cellDensities.copyOf()
  fun cellBulkModuliCopy(): DoubleArray = cellBulkModuli.copyOf()
  fun cellSoundSpeedsCopy(): DoubleArray = cellSoundSpeeds.copyOf()
  fun faceDensitiesCopy(): DoubleArray = faceDensities.copyOf()
  fun interfacePositionsCopy(): DoubleArray = interfacePositions.copyOf()

  internal fun copyCellDensitiesIntoInternal(target: DoubleArray) {
    cellDensities.copyInto(target)
  }

  internal fun copyCellBulkModuliIntoInternal(target: DoubleArray) {
    cellBulkModuli.copyInto(target)
  }

  internal fun copyCellSoundSpeedsIntoInternal(target: DoubleArray) {
    cellSoundSpeeds.copyInto(target)
  }

  internal fun copyFaceDensitiesIntoInternal(target: DoubleArray) {
    faceDensities.copyInto(target)
  }

  internal fun copyInterfacePositionsIntoInternal(target: DoubleArray) {
    interfacePositions.copyInto(target)
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is LayeredAcousticDuctParameters) return false
    return lengthMeters == other.lengthMeters &&
      crossSectionAreaM2 == other.crossSectionAreaM2 &&
      cellCount == other.cellCount &&
      boundaryConditions == other.boundaryConditions &&
      layers == other.layers
  }

  override fun hashCode(): Int {
    var result = lengthMeters.hashCode()
    result = 31 * result + crossSectionAreaM2.hashCode()
    result = 31 * result + cellCount
    result = 31 * result + boundaryConditions.hashCode()
    result = 31 * result + layers.hashCode()
    return result
  }

  override fun toString(): String =
    "LayeredAcousticDuctParameters(L=$lengthMeters, A=$crossSectionAreaM2, N=$cellCount, layers=${layers.size}, bc=${boundaryConditions.label})"
}

/**
 * Validated, defensively copied initial acoustic state for a layered 1D duct on the staggered grid.
 * Rigid endpoints strictly require `u = 0.0`.
 */
class LayeredAcousticInitialState(
  pressure: DoubleArray,
  velocity: DoubleArray,
  val boundaryConditions: AcousticBoundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
) {
  private val pressureData: DoubleArray
  private val velocityData: DoubleArray

  init {
    require(pressure.size in MIN_ACOUSTIC_CELLS..MAX_ACOUSTIC_CELLS) {
      "pressure length must be in $MIN_ACOUSTIC_CELLS..$MAX_ACOUSTIC_CELLS, got ${pressure.size}"
    }
    require(velocity.size == pressure.size + 1) {
      "velocity length (${velocity.size}) must equal pressure length + 1 (${pressure.size + 1})"
    }
    val n = pressure.size
    val pCopy = pressure.copyOf()
    val uCopy = velocity.copyOf()
    for (i in 0 until n) {
      require(pCopy[i].isFinite()) {
        "initial pressure at cell $i must be finite (Pa), got ${pCopy[i]}"
      }
    }
    for (j in 0..n) {
      require(uCopy[j].isFinite()) {
        "initial particle velocity at face $j must be finite (m/s), got ${uCopy[j]}"
      }
    }
    if (boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED) {
      require(uCopy[0] == 0.0) {
        "rigid left endpoint requires zero initial particle velocity (got u[0]=${uCopy[0]})"
      }
    }
    if (boundaryConditions.right == AcousticEndCondition.RIGID_CLOSED) {
      require(uCopy[n] == 0.0) {
        "rigid right endpoint requires zero initial particle velocity (got u[$n]=${uCopy[n]})"
      }
    }
    pressureData = pCopy
    velocityData = uCopy
  }

  val cellCount: Int get() = pressureData.size
  val faceCount: Int get() = velocityData.size

  fun pressureAt(cellIndex: Int): Double {
    require(cellIndex in 0 until pressureData.size) {
      "cellIndex $cellIndex out of bounds for cellCount ${pressureData.size}"
    }
    return pressureData[cellIndex]
  }

  fun velocityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until velocityData.size) {
      "faceIndex $faceIndex out of bounds for faceCount ${velocityData.size}"
    }
    return velocityData[faceIndex]
  }

  fun pressureCopy(): DoubleArray = pressureData.copyOf()
  fun velocityCopy(): DoubleArray = velocityData.copyOf()

  fun copyPressureInto(target: DoubleArray) {
    require(target.size == pressureData.size) {
      "target length (${target.size}) must equal cellCount (${pressureData.size})"
    }
    pressureData.copyInto(target)
  }

  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == velocityData.size) {
      "target length (${target.size}) must equal faceCount (${velocityData.size})"
    }
    velocityData.copyInto(target)
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is LayeredAcousticInitialState) return false
    return boundaryConditions == other.boundaryConditions &&
      pressureData.contentEquals(other.pressureData) &&
      velocityData.contentEquals(other.velocityData)
  }

  override fun hashCode(): Int {
    var result = pressureData.contentHashCode()
    result = 31 * result + velocityData.contentHashCode()
    result = 31 * result + boundaryConditions.hashCode()
    return result
  }

  override fun toString(): String =
    "LayeredAcousticInitialState(N=$cellCount, faces=$faceCount, bc=${boundaryConditions.label})"

  companion object {
    /** Equilibrium state: zero pressure perturbation and zero particle velocity everywhere. */
    fun equilibrium(
      cellCount: Int,
      boundaryConditions: AcousticBoundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
    ): LayeredAcousticInitialState {
      require(cellCount in MIN_ACOUSTIC_CELLS..MAX_ACOUSTIC_CELLS) {
        "cellCount must be in $MIN_ACOUSTIC_CELLS..$MAX_ACOUSTIC_CELLS, got $cellCount"
      }
      return LayeredAcousticInitialState(
        pressure = DoubleArray(cellCount),
        velocity = DoubleArray(cellCount + 1),
        boundaryConditions = boundaryConditions,
      )
    }

    /** Equilibrium factory derived directly from [parameters]. */
    fun equilibrium(parameters: LayeredAcousticDuctParameters): LayeredAcousticInitialState =
      equilibrium(parameters.cellCount, parameters.boundaryConditions)

    /**
     * Localized traveling Gaussian acoustic pressure pulse initialized inside uniform layer
     * [sourceLayerIndex]:
     * - `p'(x_i, 0) = A_p exp(-(x_i - x_0)² / (2σ²))` at cell centers.
     * - `u(x_j, 0) = ± p'(x_j, 0) / Z_source` at velocity faces (`+` for RIGHT, `−` for LEFT).
     *
     * Requires the significant pulse region `[x_0 - 3σ, x_0 + 3σ]` to lie within the selected
     * uniform source layer so the single-medium traveling-wave impedance relation holds cleanly.
     */
    fun gaussianPressurePulse(
      parameters: LayeredAcousticDuctParameters,
      amplitudePa: Double,
      centerMeters: Double,
      widthMeters: Double,
      direction: AcousticPropagationDirection,
      sourceLayerIndex: Int = 0,
    ): LayeredAcousticInitialState {
      require(sourceLayerIndex in parameters.layers.indices) {
        "sourceLayerIndex $sourceLayerIndex out of bounds for layerCount ${parameters.layerCount}"
      }
      require(amplitudePa.isFinite()) {
        "amplitudePa must be finite (Pa), got $amplitudePa"
      }
      require(widthMeters.isFinite() && widthMeters > 0.0) {
        "widthMeters must be finite and > 0 m, got $widthMeters"
      }
      require(widthMeters >= parameters.dx) {
        "widthMeters ($widthMeters m) must be >= dx (${parameters.dx} m) for spatial resolution"
      }

      val layerStart = parameters.layerStartMeters(sourceLayerIndex)
      val layerEnd = parameters.layerEndMeters(sourceLayerIndex)
      require(centerMeters.isFinite() && centerMeters > layerStart && centerMeters < layerEnd) {
        "centerMeters ($centerMeters m) must lie strictly inside source layer $sourceLayerIndex ($layerStart..$layerEnd m)"
      }

      val halfSupport = LAYERED_PULSE_SUPPORT_SIGMAS * widthMeters
      val supportTol = 1e-12 * parameters.lengthMeters
      require(centerMeters - halfSupport >= layerStart - supportTol && centerMeters + halfSupport <= layerEnd + supportTol) {
        "significant pulse region (±${LAYERED_PULSE_SUPPORT_SIGMAS}σ = ±$halfSupport m around $centerMeters m) must lie within source layer $sourceLayerIndex [$layerStart, $layerEnd] m"
      }

      val zSource = parameters.layers[sourceLayerIndex].characteristicImpedance
      val invTwoWidthSq = 1.0 / (2.0 * widthMeters * widthMeters)
      require(invTwoWidthSq.isFinite() && invTwoWidthSq > 0.0) {
        "derived Gaussian exponent scale 1 / (2 * width^2) overflowed or underflowed"
      }
      val velocityAmp = (direction.sign * amplitudePa) / zSource
      require(velocityAmp.isFinite()) {
        "derived pulse velocity amplitude A_p / Z_source is not finite: $velocityAmp"
      }

      val n = parameters.cellCount
      val dx = parameters.dx
      val bc = parameters.boundaryConditions
      val p = DoubleArray(n)
      val u = DoubleArray(n + 1)

      for (i in 0 until n) {
        val x = (i + 0.5) * dx
        val d = x - centerMeters
        val valP = amplitudePa * exp(-(d * d) * invTwoWidthSq)
        require(valP.isFinite()) { "initial pressure overflowed at cell $i" }
        p[i] = valP
      }

      for (j in 0..n) {
        if ((j == 0 && bc.left == AcousticEndCondition.RIGID_CLOSED) ||
          (j == n && bc.right == AcousticEndCondition.RIGID_CLOSED)
        ) {
          u[j] = 0.0
        } else {
          val x = j * dx
          val d = x - centerMeters
          val valU = velocityAmp * exp(-(d * d) * invTwoWidthSq)
          require(valU.isFinite()) { "initial velocity overflowed at face $j" }
          u[j] = valU
        }
      }

      return LayeredAcousticInitialState(pressure = p, velocity = u, boundaryConditions = bc)
    }
  }
}

/**
 * Immutable, defensively copied snapshot of [LayeredAcousticWaveEngine] state at a single
 * simulation instant. Internal engine arrays are never exposed.
 */
class LayeredAcousticSnapshot internal constructor(
  val timeSeconds: Double,
  val stepCount: Long,
  val cellCount: Int,
  val faceCount: Int,
  val dx: Double,
  val maxSoundSpeedMPerS: Double,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val energy: AcousticEnergy,
  val initialTotalEnergy: Double,
  val energyDrift: Double,
  val relativeEnergyDrift: Double,
  val maxAbsPressurePa: Double,
  val maxAbsVelocityMPerS: Double,
  pressure: DoubleArray,
  velocity: DoubleArray,
  energyDensity: DoubleArray,
  intensity: DoubleArray,
  power: DoubleArray,
  interfacePositions: DoubleArray,
  val boundaryConditions: AcousticBoundaryConditions,
  val interfaces: List<AcousticInterfaceMetadata>,
) {
  private val pressureData: DoubleArray = pressure.copyOf()
  private val velocityData: DoubleArray = velocity.copyOf()
  private val energyDensityData: DoubleArray = energyDensity.copyOf()
  private val intensityData: DoubleArray = intensity.copyOf()
  private val powerData: DoubleArray = power.copyOf()
  private val interfacePositionData: DoubleArray = interfacePositions.copyOf()

  fun pressureAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds" }
    return pressureData[cellIndex]
  }

  fun velocityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds" }
    return velocityData[faceIndex]
  }

  fun energyDensityAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) { "cellIndex $cellIndex out of bounds" }
    return energyDensityData[cellIndex]
  }

  fun intensityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds" }
    return intensityData[faceIndex]
  }

  fun powerAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) { "faceIndex $faceIndex out of bounds" }
    return powerData[faceIndex]
  }

  fun pressureCopy(): DoubleArray = pressureData.copyOf()
  fun velocityCopy(): DoubleArray = velocityData.copyOf()
  fun energyDensityCopy(): DoubleArray = energyDensityData.copyOf()
  fun intensityCopy(): DoubleArray = intensityData.copyOf()
  fun powerCopy(): DoubleArray = powerData.copyOf()
  fun interfacePositionsCopy(): DoubleArray = interfacePositionData.copyOf()

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is LayeredAcousticSnapshot) return false
    return timeSeconds == other.timeSeconds &&
      stepCount == other.stepCount &&
      cellCount == other.cellCount &&
      faceCount == other.faceCount &&
      dx == other.dx &&
      maxSoundSpeedMPerS == other.maxSoundSpeedMPerS &&
      lastCourantNumber == other.lastCourantNumber &&
      lastSubsteps == other.lastSubsteps &&
      energy == other.energy &&
      initialTotalEnergy == other.initialTotalEnergy &&
      energyDrift == other.energyDrift &&
      relativeEnergyDrift == other.relativeEnergyDrift &&
      maxAbsPressurePa == other.maxAbsPressurePa &&
      maxAbsVelocityMPerS == other.maxAbsVelocityMPerS &&
      boundaryConditions == other.boundaryConditions &&
      interfaces == other.interfaces &&
      pressureData.contentEquals(other.pressureData) &&
      velocityData.contentEquals(other.velocityData) &&
      energyDensityData.contentEquals(other.energyDensityData) &&
      intensityData.contentEquals(other.intensityData) &&
      powerData.contentEquals(other.powerData) &&
      interfacePositionData.contentEquals(other.interfacePositionData)
  }

  override fun hashCode(): Int {
    var result = timeSeconds.hashCode()
    result = 31 * result + stepCount.hashCode()
    result = 31 * result + cellCount
    result = 31 * result + faceCount
    result = 31 * result + dx.hashCode()
    result = 31 * result + maxSoundSpeedMPerS.hashCode()
    result = 31 * result + lastCourantNumber.hashCode()
    result = 31 * result + lastSubsteps
    result = 31 * result + energy.hashCode()
    result = 31 * result + initialTotalEnergy.hashCode()
    result = 31 * result + energyDrift.hashCode()
    result = 31 * result + relativeEnergyDrift.hashCode()
    result = 31 * result + maxAbsPressurePa.hashCode()
    result = 31 * result + maxAbsVelocityMPerS.hashCode()
    result = 31 * result + boundaryConditions.hashCode()
    result = 31 * result + interfaces.hashCode()
    result = 31 * result + pressureData.contentHashCode()
    result = 31 * result + velocityData.contentHashCode()
    result = 31 * result + energyDensityData.contentHashCode()
    result = 31 * result + intensityData.contentHashCode()
    result = 31 * result + powerData.contentHashCode()
    result = 31 * result + interfacePositionData.contentHashCode()
    return result
  }

  override fun toString(): String =
    "LayeredAcousticSnapshot(t=$timeSeconds, steps=$stepCount, N=$cellCount, interfaces=${interfaces.size}, E=${energy.totalEnergy}, C=$lastCourantNumber)"
}

/**
 * Computes discrete layered acoustic kinetic, compressional potential, and total energy (`J`):
 * - `E_K = A Δx (½) Σ_{j=0..N} w_j ρ_j^{face} u_j²` with `w = 0` (rigid), `0.5` (open), `1.0` (interior)
 * - `E_P = A Δx Σ_{i=0..N-1} p_i² / (2 K_i)`
 * - `E = E_K + E_P`
 */
internal fun computeLayeredAcousticEnergy(
  areaM2: Double,
  dx: Double,
  cellBulkModuli: DoubleArray,
  faceDensities: DoubleArray,
  pressure: DoubleArray,
  velocity: DoubleArray,
  boundaryConditions: AcousticBoundaryConditions,
): AcousticEnergy {
  val n = pressure.size
  val cellVol = areaM2 * dx
  val halfCellVol = 0.5 * cellVol

  var pe = 0.0
  for (i in 0 until n) {
    val pi = pressure[i]
    val term = (pi * pi) * (cellVol / (2.0 * cellBulkModuli[i]))
    if (!term.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    pe += term
    if (!pe.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
  }

  var ke = 0.0
  val wLeft = boundaryConditions.leftKineticWeight
  if (wLeft > 0.0) {
    val u0 = velocity[0]
    val term = wLeft * halfCellVol * faceDensities[0] * (u0 * u0)
    if (!term.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    ke += term
  }
  for (j in 1 until n) {
    val uj = velocity[j]
    val term = halfCellVol * faceDensities[j] * (uj * uj)
    if (!term.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    ke += term
    if (!ke.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
  }
  val wRight = boundaryConditions.rightKineticWeight
  if (wRight > 0.0) {
    val uN = velocity[n]
    val term = wRight * halfCellVol * faceDensities[n] * (uN * uN)
    if (!term.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    ke += term
    if (!ke.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
  }

  val total = ke + pe
  return AcousticEnergy(
    kineticEnergy = ke,
    potentialEnergy = pe,
    totalEnergy = total,
  )
}
