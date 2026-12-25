package com.example.physics.acoustics

/**
 * Validated, immutable definition of a single contiguous homogeneous dispersive acoustic layer
 * backed by a Stage 6W [AcousticRelaxationMaterial].
 *
 * - [material]: causal multi-relaxation acoustic material model (`ρ`, `c₀`, `{Δᵢ, τᵢ}`).
 * - [thicknessMeters]: physical layer thickness (`m`, finite and `>= 0.0`).
 *   - For **interior** layers (`1 .. M - 2`), this is the exact propagation length used in the
 *     coherent multilayer transfer matrix. A value of `0.0` yields an exact identity layer.
 *   - For **outer** layers (`0` and `M - 1`), the layers represent semi-infinite incident and
 *     transmitted reference media; [thicknessMeters] is validated and retained as metadata only
 *     and is never used as a finite propagation thickness.
 * - [label]: optional display name.
 */
data class DispersiveAcousticLayer(
  val material: AcousticRelaxationMaterial,
  val thicknessMeters: Double,
  val label: String = "",
) {
  init {
    require(thicknessMeters.isFinite() && thicknessMeters >= 0.0) {
      "layer thicknessMeters must be finite and >= 0 m, got $thicknessMeters"
    }
  }

  /** Human-readable label falling back to [material]'s label or `"Layer <n>"`. */
  fun displayLabel(fallbackIndex: Int): String =
    label.trim().ifEmpty { material.label.trim().ifEmpty { "Layer ${fallbackIndex + 1}" } }
}

/**
 * Validated, immutable ordered stack of two or more contiguous dispersive acoustic layers.
 *
 * Layer ordering matches FieldLab's established convention:
 * - Index `0`: semi-infinite left reference medium (incident for `FROM_LEFT`, exit for `FROM_RIGHT`).
 * - Indices `1 .. M - 2`: finite interior layers retaining their exact physical thicknesses.
 * - Index `M - 1`: semi-infinite right reference medium (exit for `FROM_LEFT`, incident for `FROM_RIGHT`).
 *
 * Supports 2-, 3-, 4-layer structures and any larger layer count `M >= 2`.
 */
class DispersiveLayeredAcousticConfiguration(
  layers: List<DispersiveAcousticLayer>,
  val label: String = "",
) {
  /** Immutable defensively copied ordered layer list. */
  val layers: List<DispersiveAcousticLayer> = layers.toList()

  init {
    require(this.layers.size >= MIN_ACOUSTIC_LAYERS) {
      "dispersive layered configuration requires at least $MIN_ACOUSTIC_LAYERS layers, got ${this.layers.size}"
    }
  }

  /** Total layer count `M >= 2`. */
  val layerCount: Int get() = layers.size

  /** Number of finite interior propagation layers `M - 2 >= 0`. */
  val interiorLayerCount: Int get() = layers.size - 2

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is DispersiveLayeredAcousticConfiguration) return false
    return label == other.label && layers == other.layers
  }

  override fun hashCode(): Int {
    var result = layers.hashCode()
    result = 31 * result + label.hashCode()
    return result
  }

  override fun toString(): String =
    "DispersiveLayeredAcousticConfiguration(layers=$layerCount, interior=$interiorLayerCount, label='$label')"

  companion object {
    /**
     * Bridges an existing Stage 6T [LayeredAcousticDuctParameters] geometry with per-layer
     * Stage 6W [AcousticRelaxationMaterial] descriptors, preserving exact layer ordering and
     * physical layer thicknesses `L_i = N_i Δx`.
     */
    fun fromLayeredDuct(
      parameters: LayeredAcousticDuctParameters,
      materials: List<AcousticRelaxationMaterial>,
      label: String = "",
    ): DispersiveLayeredAcousticConfiguration {
      val materialCopy = materials.toList()
      require(materialCopy.size == parameters.layerCount) {
        "materials size (${materialCopy.size}) must equal duct layer count (${parameters.layerCount})"
      }
      val built = ArrayList<DispersiveAcousticLayer>(parameters.layerCount)
      for (i in 0 until parameters.layerCount) {
        built.add(
          DispersiveAcousticLayer(
            material = materialCopy[i],
            thicknessMeters = parameters.layerLengthMeters(i),
            label = parameters.layers[i].displayLabel(i),
          ),
        )
      }
      return DispersiveLayeredAcousticConfiguration(built, label = label)
    }
  }
}

/**
 * Per-layer complex frequency-domain material response evaluated via Stage 6W
 * [AcousticRelaxationAnalysis] at a single frequency.
 */
data class DispersiveLayerMaterialSample(
  val layerIndex: Int,
  val label: String,
  val bulkModulus: ComplexNumber,
  val characteristicImpedance: ComplexNumber,
  val wavenumber: ComplexNumber,
  val attenuationNpPerM: Double,
  val phaseVelocityMPerS: Double,
)

/**
 * Steady-state coherent frequency-domain response of a dispersive multilayer acoustic stack at a
 * single frequency under FieldLab's established `e^{+j ω t}` convention (forward wave `e^{-j k* x}`).
 *
 * **Energy-flux convention (using real characteristic admittance `G = Re(1 / Z*)`):**
 * - Incident wave admittance: `Y_in* = 1 / Z_in* = G_in + j B_in` (`G_in > 0`, `B_in <= 0`)
 * - Transmitted wave admittance: `Y_out* = 1 / Z_out* = G_out + j B_out` (`G_out > 0`, `B_out <= 0`)
 * - Reflected energy fraction: `R_E = |r|²`
 * - Transmitted energy fraction: `T_E = (G_out / G_in) · |t|²`
 * - Absorbed energy fraction: `A_E = 1 − R_E − T_E` (returned **raw and unclamped**)
 *
 * **Note on lossy incident semi-infinite media (`B_in != 0`):**
 * The exact time-averaged power entering the entrance plane `x = 0` normalized by the isolated
 * incident-wave power `(1/2)|p_inc|² G_in` contains the exact incident/reflected interference
 * cross-term `2 (B_in / G_in) Im(r)`:
 * ```
 * <I(0)> / <I_inc> = 1 − R_E + 2 (B_in / G_in) Im(r)
 * ```
 * Thus the exact power dissipated strictly inside the finite interior layers is:
 * ```
 * interiorEnergyAbsorption = (1 − R_E + 2 (B_in / G_in) Im(r)) − T_E  (>= 0 for all passive stacks)
 * ```
 * Whenever the incident semi-infinite medium is lossless (`B_in = 0`), the cross-term vanishes
 * identically and `energyAbsorption == interiorEnergyAbsorption >= 0` (within floating-point
 * precision). Both values are exposed transparently without clamping.
 */
data class DispersiveLayeredFrequencySample(
  val frequencyHz: Double,
  val angularFrequencyRadS: Double,
  val incidenceDirection: AcousticIncidenceDirection,
  val reflectionCoefficient: ComplexNumber,
  val transmissionCoefficient: ComplexNumber,
  val reflectionMagnitude: Double,
  val reflectionPhaseRad: Double,
  val transmissionMagnitude: Double,
  val transmissionPhaseRad: Double,
  val incidentConductance: Double,
  val incidentSusceptance: Double,
  val transmittedConductance: Double,
  val energyReflection: Double,
  val energyTransmission: Double,
  val energyAbsorption: Double,
  val incidentReflectedFluxCrossTerm: Double,
  val interiorEnergyAbsorption: Double,
  val energyBalanceResidual: Double,
  val layerSamples: List<DispersiveLayerMaterialSample>,
)

/** Deterministic frequency-sweep result for a [DispersiveLayeredAcousticConfiguration]. */
data class DispersiveLayeredSweepResult(
  val configuration: DispersiveLayeredAcousticConfiguration,
  val sweepParameters: AcousticFrequencySweepParameters,
  val incidenceDirection: AcousticIncidenceDirection,
  val samples: List<DispersiveLayeredFrequencySample>,
  val maxTransmissionSample: DispersiveLayeredFrequencySample,
  val minTransmissionSample: DispersiveLayeredFrequencySample,
  val maxAbsorptionSample: DispersiveLayeredFrequencySample,
  val maxEnergyBalanceResidual: Double,
)

/**
 * Reusable preallocated scratch buffers for evaluating a fixed-layer-count dispersive stack
 * across repeated frequencies without allocating intermediate relaxation buffers per sample.
 */
class DispersiveLayeredWorkspace(val layerCount: Int) {
  init {
    require(layerCount >= MIN_ACOUSTIC_LAYERS) {
      "workspace layerCount must be >= $MIN_ACOUSTIC_LAYERS, got $layerCount"
    }
  }

  internal val materialBuffers: Array<AcousticRelaxationResultBuffer> =
    Array(layerCount) { AcousticRelaxationResultBuffer() }
}
