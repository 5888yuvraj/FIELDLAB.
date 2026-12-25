package com.example.ui.acoustics

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.AcousticRelaxationMechanism
import com.example.physics.acoustics.LAYERED_PULSE_SUPPORT_SIGMAS
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationEnergy
import com.example.physics.acoustics.LayeredRelaxationInitialState
import com.example.physics.acoustics.LayeredRelaxationInterfaceMetadata
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.LayeredRelaxationRegionMetadata
import com.example.physics.acoustics.LayeredRelaxationSnapshot
import com.example.physics.acoustics.MAX_ACOUSTIC_CELLS
import com.example.physics.acoustics.MAX_ACOUSTIC_COURANT_NUMBER
import com.example.physics.acoustics.MIN_ACOUSTIC_CELLS
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions

/**
 * Playback lifecycle state for the Layered Time-Domain Acoustic Laboratory.
 *
 * Intentionally separate from frequency-domain [LayeredAnalysisMode] and from the
 * existing uniform/lossless controllers.
 */
enum class LayeredTimeDomainPlaybackState(val label: String) {
  READY("READY"),
  RUNNING("RUNNING"),
  PAUSED("PAUSED"),
  ;

  val canStart: Boolean get() = this == READY
  val canPause: Boolean get() = this == RUNNING
  val canResume: Boolean get() = this == PAUSED
}

/**
 * Actionable validation finding bound to a logical field identifier.
 */
data class LayeredTimeDomainValidationIssue(
  val field: String,
  val message: String,
) {
  init {
    require(field.isNotBlank()) { "Validation issue field must not be blank" }
    require(message.isNotBlank()) { "Validation issue message must not be blank" }
  }
}

/**
 * Type-safe validation outcome carrying either a validated value or one or more
 * actionable [LayeredTimeDomainValidationIssue] entries.
 */
sealed class LayeredTimeDomainValidationResult<out T> {
  data class Valid<T>(val value: T) : LayeredTimeDomainValidationResult<T>()

  class Invalid(issues: List<LayeredTimeDomainValidationIssue>) :
    LayeredTimeDomainValidationResult<Nothing>() {
    val issues: List<LayeredTimeDomainValidationIssue> = issues.toList()

    init {
      require(this.issues.isNotEmpty()) {
        "Invalid validation result must contain at least one issue"
      }
    }

    val summaryMessage: String
      get() = issues.joinToString(separator = " ") { it.message }

    override fun equals(other: Any?): Boolean {
      if (this === other) return true
      if (other !is Invalid) return false
      return issues == other.issues
    }

    override fun hashCode(): Int = issues.hashCode()

    override fun toString(): String = "Invalid(issues=$issues)"
  }

  val isValid: Boolean get() = this is Valid
  val isInvalid: Boolean get() = this is Invalid

  fun getOrNull(): T? = when (this) {
    is Valid -> value
    is Invalid -> null
  }

  fun issuesOrEmpty(): List<LayeredTimeDomainValidationIssue> = when (this) {
    is Valid -> emptyList()
    is Invalid -> issues
  }

  companion object {
    fun invalid(field: String, message: String): Invalid =
      Invalid(listOf(LayeredTimeDomainValidationIssue(field = field, message = message)))
  }
}

/**
 * Presentation-pacing constants keeping nominal slow-motion scaling strictly separate from both
 * user-selected [LayeredTimeDomainSimulationSpeed] (`0.25x–2.0x`) and Stage 7A's physical solver
 * timestep and CFL enforcement.
 *
 * - [NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND] (`0.002`) is a fixed, dimensionless presentation
 *   pacing ratio establishing the nominal slow-motion baseline (`s_phys / s_wall` at `1.0x`
 *   playback).
 * - It is **not** the Stage 7A engine timestep (`dt`), does **not** determine or replace the
 *   Courant/CFL limit (`C_sub <= maxCourantNumber <= 0.9`), and does **not** bypass Stage 7A's
 *   internal substep limit (`maxInternalSubsteps`).
 * - A future controller combines it with the user-selected playback multiplier via:
 *   `targetPhysicsDt = clampedWallDtSeconds * NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND * playbackMultiplier`
 *   and passes chunked intervals to `LayeredRelaxationWaveEngine.step` unchanged.
 *
 * Reference full-duct traversal timing at `1.0x` (`0.002 s_phys / s_wall`) for
 * [LayeredTimeDomainDefaults.defaultParameters] (`1.2 m` air at `340 m/s`, `0.6 m` relaxing slab
 * with `c₀ = 500 m/s` / `c_∞ ≈ 547.72 m/s`, `1.2 m` air at `340 m/s`):
 * - Relaxed low-frequency limit (`c₀` in slab): `~8.26 ms` physics (`~4.13 s` wall).
 * - Unrelaxed high-frequency limit (`c_∞` in slab): `~8.15 ms` physics (`~4.08 s` wall).
 * - Note: A uniform `340 m/s` air duct of length `3.0 m` would take `~8.82 ms` (`~4.41 s` wall).
 */
object LayeredTimeDomainTiming {
  const val NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND: Double = 0.002
}

/**
 * Validated relative playback speed multiplier (`0.25x..2.0x`, default `1.0x`) for the Layered
 * Time-Domain Lab.
 *
 * Scales the nominal slow-motion baseline [LayeredTimeDomainTiming.NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND]
 * without representing an absolute slow-motion ratio, a physical solver timestep, or a CFL/substep
 * limit. Invalid values are rejected rather than silently clamped.
 */
data class LayeredTimeDomainSimulationSpeed(val multiplier: Double) {
  init {
    require(multiplier.isFinite() && multiplier in MIN_MULTIPLIER..MAX_MULTIPLIER) {
      "Playback speed multiplier must be finite and in $MIN_MULTIPLIER..$MAX_MULTIPLIER, got $multiplier"
    }
  }

  companion object {
    const val MIN_MULTIPLIER: Double = 0.25
    const val DEFAULT_MULTIPLIER: Double = 1.0
    const val MAX_MULTIPLIER: Double = 2.0

    val DEFAULT: LayeredTimeDomainSimulationSpeed =
      LayeredTimeDomainSimulationSpeed(DEFAULT_MULTIPLIER)

    val PRESETS: List<LayeredTimeDomainSimulationSpeed> = listOf(
      LayeredTimeDomainSimulationSpeed(0.25),
      LayeredTimeDomainSimulationSpeed(0.5),
      LayeredTimeDomainSimulationSpeed(1.0),
      LayeredTimeDomainSimulationSpeed(1.5),
      LayeredTimeDomainSimulationSpeed(2.0),
    )

    fun validate(
      multiplier: Double,
    ): LayeredTimeDomainValidationResult<LayeredTimeDomainSimulationSpeed> =
      LayeredTimeDomainValidator.validateSimulationSpeed(multiplier)
  }
}

/**
 * Presentation-only rendering preferences kept strictly separate from physical SI parameters.
 *
 * Changing these values must never alter solver state, material constants, or initial conditions.
 */
data class LayeredTimeDomainDisplaySettings(
  val displayGain: Double = DEFAULT_DISPLAY_GAIN,
  val showEnergyDensityOverlay: Boolean = false,
  val showDissipationOverlay: Boolean = false,
  val showVelocityArrows: Boolean = true,
  val showInterfaceMarkers: Boolean = true,
) {
  init {
    require(displayGain.isFinite() && displayGain in MIN_DISPLAY_GAIN..MAX_DISPLAY_GAIN) {
      "displayGain must be finite and in $MIN_DISPLAY_GAIN..$MAX_DISPLAY_GAIN, got $displayGain"
    }
  }

  companion object {
    const val MIN_DISPLAY_GAIN: Double = 0.25
    const val DEFAULT_DISPLAY_GAIN: Double = 1.0
    const val MAX_DISPLAY_GAIN: Double = 5.0

    val DEFAULT: LayeredTimeDomainDisplaySettings = LayeredTimeDomainDisplaySettings()
  }
}

/**
 * Type-safe initial-state selection corresponding directly to Stage 7A
 * [LayeredRelaxationInitialState] companion factory methods.
 */
sealed interface LayeredTimeDomainInitialStateSelection {
  val label: String

  /** Zero-state equilibrium (`LayeredRelaxationInitialState.equilibrium`). */
  data object Equilibrium : LayeredTimeDomainInitialStateSelection {
    override val label: String = "Equilibrium"
  }

  /**
   * Localized traveling Gaussian pressure pulse inside one homogeneous region
   * (`LayeredRelaxationInitialState.gaussianPressurePulse`).
   */
  data class GaussianPulse(
    val amplitudePa: Double,
    val centerMeters: Double,
    val widthMeters: Double,
    val direction: AcousticPropagationDirection,
    val sourceRegionIndex: Int = 0,
    val useUnrelaxedImpedance: Boolean = true,
  ) : LayeredTimeDomainInitialStateSelection {
    override val label: String = "Gaussian Pulse"

    init {
      require(amplitudePa.isFinite()) {
        "Gaussian pulse amplitudePa must be finite, got $amplitudePa"
      }
      require(centerMeters.isFinite()) {
        "Gaussian pulse centerMeters must be finite, got $centerMeters"
      }
      require(widthMeters.isFinite() && widthMeters > 0.0) {
        "Gaussian pulse widthMeters must be finite and > 0 m, got $widthMeters"
      }
      require(sourceRegionIndex >= 0) {
        "Gaussian pulse sourceRegionIndex must be >= 0, got $sourceRegionIndex"
      }
    }
  }

  /**
   * Standing-wave cavity mode for ideal rigid/open boundary pairs without radiating ends
   * (`LayeredRelaxationInitialState.standingWaveMode`).
   */
  data class StandingWaveMode(
    val modeNumber: Int,
    val strainAmplitude: Double,
    val initializeUnrelaxedMemory: Boolean = false,
  ) : LayeredTimeDomainInitialStateSelection {
    override val label: String = "Standing Wave Mode"

    init {
      require(modeNumber >= 1) {
        "Standing wave modeNumber must be >= 1, got $modeNumber"
      }
      require(strainAmplitude.isFinite()) {
        "Standing wave strainAmplitude must be finite, got $strainAmplitude"
      }
    }
  }
}

/**
 * Validated, immutable SI physics and solver configuration for the Layered Time-Domain Lab.
 *
 * Strictly excludes presentation-only fields (display gain, overlays, UI selection state).
 */
data class LayeredTimeDomainConfiguration(
  val parameters: LayeredRelaxationDuctParameters,
  val initialStateSelection: LayeredTimeDomainInitialStateSelection,
  val maxCourantNumber: Double = MAX_ACOUSTIC_COURANT_NUMBER,
  val maxInternalSubsteps: Int = MAX_INTERNAL_SUBSTEPS,
) {
  init {
    val issues = buildList {
      addAll(
        LayeredTimeDomainValidator.validateInitialStateSelection(
          parameters = parameters,
          selection = initialStateSelection,
        ).issuesOrEmpty(),
      )
      addAll(
        LayeredTimeDomainValidator.validateSolverLimits(
          maxCourantNumber = maxCourantNumber,
          maxInternalSubsteps = maxInternalSubsteps,
        ).issuesOrEmpty(),
      )
    }
    if (issues.isNotEmpty()) {
      throw IllegalArgumentException(LayeredTimeDomainValidationResult.Invalid(issues).summaryMessage)
    }
  }

  /**
   * Materializes the Stage 7A [LayeredRelaxationInitialState] matching this configuration.
   */
  fun buildInitialState(): LayeredRelaxationInitialState = when (val sel = initialStateSelection) {
    LayeredTimeDomainInitialStateSelection.Equilibrium ->
      LayeredRelaxationInitialState.equilibrium(parameters)

    is LayeredTimeDomainInitialStateSelection.GaussianPulse ->
      LayeredRelaxationInitialState.gaussianPressurePulse(
        parameters = parameters,
        amplitudePa = sel.amplitudePa,
        centerMeters = sel.centerMeters,
        widthMeters = sel.widthMeters,
        direction = sel.direction,
        sourceRegionIndex = sel.sourceRegionIndex,
        useUnrelaxedImpedance = sel.useUnrelaxedImpedance,
      )

    is LayeredTimeDomainInitialStateSelection.StandingWaveMode ->
      LayeredRelaxationInitialState.standingWaveMode(
        parameters = parameters,
        modeNumber = sel.modeNumber,
        strainAmplitude = sel.strainAmplitude,
        initializeUnrelaxedMemory = sel.initializeUnrelaxedMemory,
      )
  }
}

/**
 * Curated SI default parameters and initial-state configuration backed strictly by Stage 7A types.
 */
object LayeredTimeDomainDefaults {
  const val DEFAULT_BUFFER_LENGTH_M: Double = 1.2
  const val DEFAULT_INTERIOR_THICKNESS_M: Double = 0.6
  const val DEFAULT_AREA_M2: Double = 0.04
  const val DEFAULT_BUFFER_CELL_COUNT: Int = 60
  const val DEFAULT_INTERIOR_CELL_COUNT: Int = 30
  const val DEFAULT_PULSE_AMPLITUDE_PA: Double = 20.0
  const val DEFAULT_PULSE_CENTER_M: Double = 0.60
  const val DEFAULT_PULSE_WIDTH_M: Double = 0.08
  const val DEFAULT_RELAXATION_STRENGTH: Double = 0.20
  const val DEFAULT_RELAXATION_TIME_S: Double = 2.0e-4

  fun defaultParameters(): LayeredRelaxationDuctParameters {
    val airLike = AcousticRelaxationMaterial.lossless(
      densityKgPerM3 = 1.2,
      soundSpeedMPerS = 340.0,
      referenceRelaxationTimeSeconds = DEFAULT_RELAXATION_TIME_S,
      label = "Air-like",
    )
    val relaxingSlab = AcousticRelaxationMaterial.singleRelaxation(
      densityKgPerM3 = 4.8,
      relaxedSoundSpeedMPerS = 500.0,
      strength = DEFAULT_RELAXATION_STRENGTH,
      relaxationTimeSeconds = DEFAULT_RELAXATION_TIME_S,
      label = "Relaxing Slab",
    )
    return LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(
        material = airLike,
        bufferLengthMeters = DEFAULT_BUFFER_LENGTH_M,
        label = "Left Reference",
      ),
      interiorLayers = listOf(
        LayeredRelaxationInteriorLayer(
          material = relaxingSlab,
          thicknessMeters = DEFAULT_INTERIOR_THICKNESS_M,
          label = "Relaxing Slab",
        ),
      ),
      rightReference = LayeredRelaxationReferenceBuffer(
        material = airLike,
        bufferLengthMeters = DEFAULT_BUFFER_LENGTH_M,
        label = "Right Reference",
      ),
      crossSectionAreaM2 = DEFAULT_AREA_M2,
      leftBufferCellCount = DEFAULT_BUFFER_CELL_COUNT,
      interiorLayerCellCounts = listOf(DEFAULT_INTERIOR_CELL_COUNT),
      rightBufferCellCount = DEFAULT_BUFFER_CELL_COUNT,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
  }

  fun defaultPulseSelection(): LayeredTimeDomainInitialStateSelection.GaussianPulse =
    LayeredTimeDomainInitialStateSelection.GaussianPulse(
      amplitudePa = DEFAULT_PULSE_AMPLITUDE_PA,
      centerMeters = DEFAULT_PULSE_CENTER_M,
      widthMeters = DEFAULT_PULSE_WIDTH_M,
      direction = AcousticPropagationDirection.RIGHT,
      sourceRegionIndex = 0,
      useUnrelaxedImpedance = true,
    )

  fun defaultConfiguration(): LayeredTimeDomainConfiguration =
    LayeredTimeDomainConfiguration(
      parameters = defaultParameters(),
      initialStateSelection = defaultPulseSelection(),
    )
}

/**
 * Immutable UI-facing state snapshot for the future Layered Time-Domain Acoustic Laboratory.
 *
 * Keeps physical [configuration] strictly separate from presentation-only [displaySettings],
 * [simulationSpeed], and UI [selectedRegionIndex].
 */
data class LayeredTimeDomainUiState(
  val configuration: LayeredTimeDomainConfiguration,
  val playbackState: LayeredTimeDomainPlaybackState,
  val simulationSpeed: LayeredTimeDomainSimulationSpeed,
  val displaySettings: LayeredTimeDomainDisplaySettings,
  val selectedRegionIndex: Int,
  val simulationTimeSeconds: Double,
  val stepCount: Long,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val maxAbsPressurePa: Double,
  val maxAbsVelocityMPerS: Double,
  val maxAbsStrain: Double,
  val energy: LayeredRelaxationEnergy,
  val isFrameLoopActive: Boolean = false,
  val errorMessage: String? = null,
  val numericalWarning: String? = null,
  val validationIssues: List<LayeredTimeDomainValidationIssue> = emptyList(),
) {
  init {
    require(selectedRegionIndex in 0 until configuration.parameters.regionCount) {
      "selectedRegionIndex $selectedRegionIndex out of bounds for regionCount ${configuration.parameters.regionCount}"
    }
    require(simulationTimeSeconds.isFinite() && simulationTimeSeconds >= 0.0) {
      "simulationTimeSeconds must be finite and >= 0 s, got $simulationTimeSeconds"
    }
    require(stepCount >= 0L) {
      "stepCount must be >= 0, got $stepCount"
    }
    require(lastCourantNumber.isFinite() && lastCourantNumber >= 0.0) {
      "lastCourantNumber must be finite and >= 0, got $lastCourantNumber"
    }
    require(lastSubsteps >= 0) {
      "lastSubsteps must be >= 0, got $lastSubsteps"
    }
    require(maxAbsPressurePa.isFinite() && maxAbsPressurePa >= 0.0) {
      "maxAbsPressurePa must be finite and >= 0 Pa, got $maxAbsPressurePa"
    }
    require(maxAbsVelocityMPerS.isFinite() && maxAbsVelocityMPerS >= 0.0) {
      "maxAbsVelocityMPerS must be finite and >= 0 m/s, got $maxAbsVelocityMPerS"
    }
    require(maxAbsStrain.isFinite() && maxAbsStrain >= 0.0) {
      "maxAbsStrain must be finite and >= 0, got $maxAbsStrain"
    }
    require(energy.isFinite()) {
      "energy components must all be finite"
    }
  }

  val parameters: LayeredRelaxationDuctParameters get() = configuration.parameters
  val regions: List<LayeredRelaxationRegionMetadata> get() = configuration.parameters.regions
  val interfaces: List<LayeredRelaxationInterfaceMetadata> get() = configuration.parameters.interfaces
  val boundaryConditions: RelaxationAcousticBoundaryConditions
    get() = configuration.parameters.boundaryConditions

  /**
   * Returns a new state updated with telemetry from a matching Stage 7A [snapshot].
   */
  fun withSnapshot(snapshot: LayeredRelaxationSnapshot): LayeredTimeDomainUiState {
    require(snapshot.cellCount == parameters.cellCount) {
      "Snapshot cellCount (${snapshot.cellCount}) does not match configuration (${parameters.cellCount})"
    }
    require(snapshot.faceCount == parameters.faceCount) {
      "Snapshot faceCount (${snapshot.faceCount}) does not match configuration (${parameters.faceCount})"
    }
    require(snapshot.boundaryConditions == parameters.boundaryConditions) {
      "Snapshot boundaryConditions (${snapshot.boundaryConditions.label}) do not match configuration (${parameters.boundaryConditions.label})"
    }
    require(snapshot.regions.size == parameters.regionCount) {
      "Snapshot regionCount (${snapshot.regions.size}) does not match configuration (${parameters.regionCount})"
    }
    require(snapshot.interfaces.size == parameters.interfaces.size) {
      "Snapshot interfaceCount (${snapshot.interfaces.size}) does not match configuration (${parameters.interfaces.size})"
    }
    return copy(
      simulationTimeSeconds = snapshot.timeSeconds,
      stepCount = snapshot.stepCount,
      lastCourantNumber = snapshot.lastCourantNumber,
      lastSubsteps = snapshot.lastSubsteps,
      maxAbsPressurePa = snapshot.maxAbsPressurePa,
      maxAbsVelocityMPerS = snapshot.maxAbsVelocityMPerS,
      maxAbsStrain = snapshot.maxAbsStrain,
      energy = snapshot.energy,
    )
  }

  /** Returns a copy with defensively copied validation issues. */
  fun withValidationIssues(
    issues: List<LayeredTimeDomainValidationIssue>,
  ): LayeredTimeDomainUiState = copy(validationIssues = issues.toList())

  companion object {
    private val ZERO_ENERGY = LayeredRelaxationEnergy(
      kineticEnergy = 0.0,
      strainEnergy = 0.0,
      relaxationMemoryEnergy = 0.0,
      storedTotalEnergy = 0.0,
      cumulativeRelaxationDissipation = 0.0,
      leftBoundaryEnergyOutflow = 0.0,
      rightBoundaryEnergyOutflow = 0.0,
      initialTotalEnergy = 0.0,
    )

    fun initial(
      configuration: LayeredTimeDomainConfiguration = LayeredTimeDomainDefaults.defaultConfiguration(),
      initialSnapshot: LayeredRelaxationSnapshot? = null,
      simulationSpeed: LayeredTimeDomainSimulationSpeed = LayeredTimeDomainSimulationSpeed.DEFAULT,
      displaySettings: LayeredTimeDomainDisplaySettings = LayeredTimeDomainDisplaySettings.DEFAULT,
      selectedRegionIndex: Int = 0,
    ): LayeredTimeDomainUiState {
      val base = LayeredTimeDomainUiState(
        configuration = configuration,
        playbackState = LayeredTimeDomainPlaybackState.READY,
        simulationSpeed = simulationSpeed,
        displaySettings = displaySettings,
        selectedRegionIndex = selectedRegionIndex,
        simulationTimeSeconds = 0.0,
        stepCount = 0L,
        lastCourantNumber = 0.0,
        lastSubsteps = 0,
        maxAbsPressurePa = 0.0,
        maxAbsVelocityMPerS = 0.0,
        maxAbsStrain = 0.0,
        energy = ZERO_ENERGY,
      )
      return if (initialSnapshot != null) base.withSnapshot(initialSnapshot) else base
    }
  }
}

/**
 * Pure Kotlin validation functions aligned with Stage 7A invariants and explicit SI bounds.
 *
 * All functions report actionable messages and never silently clamp invalid inputs.
 */
object LayeredTimeDomainValidator {

  fun validateSimulationSpeed(
    multiplier: Double,
  ): LayeredTimeDomainValidationResult<LayeredTimeDomainSimulationSpeed> {
    if (!multiplier.isFinite()) {
      return LayeredTimeDomainValidationResult.invalid(
        field = "simulationSpeed",
        message = "Playback speed multiplier must be a finite number (got $multiplier).",
      )
    }
    if (multiplier < LayeredTimeDomainSimulationSpeed.MIN_MULTIPLIER ||
      multiplier > LayeredTimeDomainSimulationSpeed.MAX_MULTIPLIER
    ) {
      return LayeredTimeDomainValidationResult.invalid(
        field = "simulationSpeed",
        message = "Playback speed multiplier must be between " +
          "${LayeredTimeDomainSimulationSpeed.MIN_MULTIPLIER} and " +
          "${LayeredTimeDomainSimulationSpeed.MAX_MULTIPLIER} (got $multiplier).",
      )
    }
    return LayeredTimeDomainValidationResult.Valid(LayeredTimeDomainSimulationSpeed(multiplier))
  }

  fun validateDisplayGain(gain: Double): LayeredTimeDomainValidationResult<Double> {
    if (!gain.isFinite()) {
      return LayeredTimeDomainValidationResult.invalid(
        field = "displayGain",
        message = "Display gain must be a finite number (got $gain).",
      )
    }
    if (gain < LayeredTimeDomainDisplaySettings.MIN_DISPLAY_GAIN ||
      gain > LayeredTimeDomainDisplaySettings.MAX_DISPLAY_GAIN
    ) {
      return LayeredTimeDomainValidationResult.invalid(
        field = "displayGain",
        message = "Display gain must be between " +
          "${LayeredTimeDomainDisplaySettings.MIN_DISPLAY_GAIN} and " +
          "${LayeredTimeDomainDisplaySettings.MAX_DISPLAY_GAIN} (got $gain).",
      )
    }
    return LayeredTimeDomainValidationResult.Valid(gain)
  }

  fun validateRegionSelection(
    regionIndex: Int,
    parameters: LayeredRelaxationDuctParameters,
  ): LayeredTimeDomainValidationResult<Int> {
    if (regionIndex !in 0 until parameters.regionCount) {
      return LayeredTimeDomainValidationResult.invalid(
        field = "selectedRegionIndex",
        message = "Selected region index $regionIndex is out of range 0..${parameters.regionCount - 1}.",
      )
    }
    return LayeredTimeDomainValidationResult.Valid(regionIndex)
  }

  fun validateSolverLimits(
    maxCourantNumber: Double,
    maxInternalSubsteps: Int,
  ): LayeredTimeDomainValidationResult<Pair<Double, Int>> {
    val issues = mutableListOf<LayeredTimeDomainValidationIssue>()
    if (!maxCourantNumber.isFinite() ||
      maxCourantNumber <= 0.0 ||
      maxCourantNumber > MAX_ACOUSTIC_COURANT_NUMBER
    ) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "maxCourantNumber",
          message = "Max Courant number must be finite and in (0, $MAX_ACOUSTIC_COURANT_NUMBER] (got $maxCourantNumber).",
        ),
      )
    }
    if (maxInternalSubsteps < 1) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "maxInternalSubsteps",
          message = "Max internal substeps must be at least 1 (got $maxInternalSubsteps).",
        ),
      )
    }
    return if (issues.isEmpty()) {
      LayeredTimeDomainValidationResult.Valid(maxCourantNumber to maxInternalSubsteps)
    } else {
      LayeredTimeDomainValidationResult.Invalid(issues)
    }
  }

  fun validateRelaxationMechanism(
    strength: Double,
    relaxationTimeSeconds: Double,
  ): LayeredTimeDomainValidationResult<AcousticRelaxationMechanism> {
    val issues = mutableListOf<LayeredTimeDomainValidationIssue>()
    if (!strength.isFinite() || strength < 0.0) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "relaxationStrength",
          message = "Relaxation strength Δ must be finite and >= 0 (got $strength).",
        ),
      )
    }
    if (!relaxationTimeSeconds.isFinite() || relaxationTimeSeconds <= 0.0) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "relaxationTimeSeconds",
          message = "Relaxation time τ must be finite and > 0 s (got $relaxationTimeSeconds).",
        ),
      )
    }
    if (issues.isNotEmpty()) return LayeredTimeDomainValidationResult.Invalid(issues)
    return try {
      LayeredTimeDomainValidationResult.Valid(
        AcousticRelaxationMechanism(
          strength = strength,
          relaxationTimeSeconds = relaxationTimeSeconds,
        ),
      )
    } catch (e: IllegalArgumentException) {
      LayeredTimeDomainValidationResult.invalid(
        field = "relaxationMechanism",
        message = e.message ?: "Invalid relaxation mechanism parameters.",
      )
    }
  }

  fun validateGaussianPulse(
    parameters: LayeredRelaxationDuctParameters,
    amplitudePa: Double,
    centerMeters: Double,
    widthMeters: Double,
    direction: AcousticPropagationDirection,
    sourceRegionIndex: Int = 0,
    useUnrelaxedImpedance: Boolean = true,
  ): LayeredTimeDomainValidationResult<LayeredTimeDomainInitialStateSelection.GaussianPulse> {
    val issues = mutableListOf<LayeredTimeDomainValidationIssue>()
    if (!amplitudePa.isFinite()) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "amplitudePa",
          message = "Pulse amplitude must be finite (got $amplitudePa Pa).",
        ),
      )
    }
    if (!centerMeters.isFinite()) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "centerMeters",
          message = "Pulse center must be finite (got $centerMeters m).",
        ),
      )
    }
    if (!widthMeters.isFinite() || widthMeters <= 0.0) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "widthMeters",
          message = "Pulse width σ must be finite and > 0 m (got $widthMeters m).",
        ),
      )
    }
    if (sourceRegionIndex !in parameters.regions.indices) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "sourceRegionIndex",
          message = "Source region index $sourceRegionIndex is out of range 0..${parameters.regionCount - 1}.",
        ),
      )
    }
    if (issues.isNotEmpty()) return LayeredTimeDomainValidationResult.Invalid(issues)

    val selection = LayeredTimeDomainInitialStateSelection.GaussianPulse(
      amplitudePa = amplitudePa,
      centerMeters = centerMeters,
      widthMeters = widthMeters,
      direction = direction,
      sourceRegionIndex = sourceRegionIndex,
      useUnrelaxedImpedance = useUnrelaxedImpedance,
    )
    return when (val cross = validateInitialStateSelection(parameters, selection)) {
      is LayeredTimeDomainValidationResult.Valid -> LayeredTimeDomainValidationResult.Valid(selection)
      is LayeredTimeDomainValidationResult.Invalid -> cross
    }
  }

  fun validateStandingWaveMode(
    parameters: LayeredRelaxationDuctParameters,
    modeNumber: Int,
    strainAmplitude: Double,
    initializeUnrelaxedMemory: Boolean = false,
  ): LayeredTimeDomainValidationResult<LayeredTimeDomainInitialStateSelection.StandingWaveMode> {
    val issues = mutableListOf<LayeredTimeDomainValidationIssue>()
    if (modeNumber < 1) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "modeNumber",
          message = "Standing-wave mode number must be >= 1 (got $modeNumber).",
        ),
      )
    }
    if (!strainAmplitude.isFinite()) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "strainAmplitude",
          message = "Standing-wave strain amplitude must be finite (got $strainAmplitude).",
        ),
      )
    }
    if (parameters.boundaryConditions.hasRadiatingEnd) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "boundaryConditions",
          message = "Standing-wave mode requires ideal rigid or open boundary pairs, not ${parameters.boundaryConditions.label}.",
        ),
      )
    }
    if (issues.isNotEmpty()) return LayeredTimeDomainValidationResult.Invalid(issues)

    val selection = LayeredTimeDomainInitialStateSelection.StandingWaveMode(
      modeNumber = modeNumber,
      strainAmplitude = strainAmplitude,
      initializeUnrelaxedMemory = initializeUnrelaxedMemory,
    )
    return LayeredTimeDomainValidationResult.Valid(selection)
  }

  fun validateInitialStateSelection(
    parameters: LayeredRelaxationDuctParameters,
    selection: LayeredTimeDomainInitialStateSelection,
  ): LayeredTimeDomainValidationResult<LayeredTimeDomainInitialStateSelection> = when (selection) {
    LayeredTimeDomainInitialStateSelection.Equilibrium ->
      LayeredTimeDomainValidationResult.Valid(selection)

    is LayeredTimeDomainInitialStateSelection.GaussianPulse -> {
      val issues = mutableListOf<LayeredTimeDomainValidationIssue>()
      if (selection.sourceRegionIndex !in parameters.regions.indices) {
        issues.add(
          LayeredTimeDomainValidationIssue(
            field = "sourceRegionIndex",
            message = "Source region index ${selection.sourceRegionIndex} is out of range 0..${parameters.regionCount - 1}.",
          ),
        )
        return LayeredTimeDomainValidationResult.Invalid(issues)
      }
      val src = parameters.regions[selection.sourceRegionIndex]
      if (selection.widthMeters < src.dxMeters) {
        issues.add(
          LayeredTimeDomainValidationIssue(
            field = "widthMeters",
            message = "Pulse width σ (${selection.widthMeters} m) must be >= region ${src.regionIndex} cell spacing Δx (${src.dxMeters} m).",
          ),
        )
      }
      if (selection.centerMeters <= src.startMeters || selection.centerMeters >= src.endMeters) {
        issues.add(
          LayeredTimeDomainValidationIssue(
            field = "centerMeters",
            message = "Pulse center (${selection.centerMeters} m) must lie strictly inside region ${src.regionIndex} (${src.startMeters}..${src.endMeters} m).",
          ),
        )
      }
      val halfSupport = LAYERED_PULSE_SUPPORT_SIGMAS * selection.widthMeters
      val tol = 1e-12 * parameters.totalComputationalLengthMeters
      if (!halfSupport.isFinite() ||
        selection.centerMeters - halfSupport < src.startMeters - tol ||
        selection.centerMeters + halfSupport > src.endMeters + tol
      ) {
        issues.add(
          LayeredTimeDomainValidationIssue(
            field = "pulseSupport",
            message = "Pulse support (±${LAYERED_PULSE_SUPPORT_SIGMAS}σ = ±$halfSupport m around ${selection.centerMeters} m) " +
              "must fit inside region ${src.regionIndex} [${src.startMeters}, ${src.endMeters}] m.",
          ),
        )
      }
      if (issues.isEmpty()) {
        LayeredTimeDomainValidationResult.Valid(selection)
      } else {
        LayeredTimeDomainValidationResult.Invalid(issues)
      }
    }

    is LayeredTimeDomainInitialStateSelection.StandingWaveMode -> {
      if (parameters.boundaryConditions.hasRadiatingEnd) {
        LayeredTimeDomainValidationResult.invalid(
          field = "boundaryConditions",
          message = "Standing-wave mode requires ideal rigid or open boundary pairs, not ${parameters.boundaryConditions.label}.",
        )
      } else {
        LayeredTimeDomainValidationResult.Valid(selection)
      }
    }
  }

  fun validateDuctParameters(
    leftReference: LayeredRelaxationReferenceBuffer,
    interiorLayers: List<LayeredRelaxationInteriorLayer>,
    rightReference: LayeredRelaxationReferenceBuffer,
    crossSectionAreaM2: Double,
    leftBufferCellCount: Int,
    interiorLayerCellCounts: List<Int>,
    rightBufferCellCount: Int,
    boundaryConditions: RelaxationAcousticBoundaryConditions =
      RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    leftRadiationImpedancePaSPerM: Double =
      leftReference.material.unrelaxedCharacteristicImpedance,
    rightRadiationImpedancePaSPerM: Double =
      rightReference.material.unrelaxedCharacteristicImpedance,
  ): LayeredTimeDomainValidationResult<LayeredRelaxationDuctParameters> {
    val issues = mutableListOf<LayeredTimeDomainValidationIssue>()
    if (!crossSectionAreaM2.isFinite() || crossSectionAreaM2 <= 0.0) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "crossSectionAreaM2",
          message = "Cross-section area must be finite and > 0 m² (got $crossSectionAreaM2).",
        ),
      )
    }
    if (leftBufferCellCount < 1) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "leftBufferCellCount",
          message = "Left buffer cell count must be >= 1 (got $leftBufferCellCount).",
        ),
      )
    }
    if (rightBufferCellCount < 1) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "rightBufferCellCount",
          message = "Right buffer cell count must be >= 1 (got $rightBufferCellCount).",
        ),
      )
    }
    if (interiorLayerCellCounts.size != interiorLayers.size) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "interiorLayerCellCounts",
          message = "Interior cell count list size (${interiorLayerCellCounts.size}) must match interior layer count (${interiorLayers.size}).",
        ),
      )
    } else {
      interiorLayerCellCounts.forEachIndexed { idx, count ->
        if (count < 1) {
          issues.add(
            LayeredTimeDomainValidationIssue(
              field = "interiorLayerCellCounts[$idx]",
              message = "Interior layer $idx cell count must be >= 1 (got $count).",
            ),
          )
        }
      }
    }
    if (!leftRadiationImpedancePaSPerM.isFinite() || leftRadiationImpedancePaSPerM <= 0.0) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "leftRadiationImpedancePaSPerM",
          message = "Left radiation impedance must be finite and > 0 Pa·s/m (got $leftRadiationImpedancePaSPerM).",
        ),
      )
    }
    if (!rightRadiationImpedancePaSPerM.isFinite() || rightRadiationImpedancePaSPerM <= 0.0) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "rightRadiationImpedancePaSPerM",
          message = "Right radiation impedance must be finite and > 0 Pa·s/m (got $rightRadiationImpedancePaSPerM).",
        ),
      )
    }
    var totalCellsLong = leftBufferCellCount.toLong() + rightBufferCellCount.toLong()
    for (c in interiorLayerCellCounts) {
      totalCellsLong += c.toLong()
    }
    if (totalCellsLong !in MIN_ACOUSTIC_CELLS.toLong()..MAX_ACOUSTIC_CELLS.toLong()) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "cellCount",
          message = "Total cell count ($totalCellsLong) must be in $MIN_ACOUSTIC_CELLS..$MAX_ACOUSTIC_CELLS.",
        ),
      )
    }
    if (issues.isNotEmpty()) return LayeredTimeDomainValidationResult.Invalid(issues)

    return try {
      LayeredTimeDomainValidationResult.Valid(
        LayeredRelaxationDuctParameters(
          leftReference = leftReference,
          interiorLayers = interiorLayers,
          rightReference = rightReference,
          crossSectionAreaM2 = crossSectionAreaM2,
          leftBufferCellCount = leftBufferCellCount,
          interiorLayerCellCounts = interiorLayerCellCounts,
          rightBufferCellCount = rightBufferCellCount,
          boundaryConditions = boundaryConditions,
          leftRadiationImpedancePaSPerM = leftRadiationImpedancePaSPerM,
          rightRadiationImpedancePaSPerM = rightRadiationImpedancePaSPerM,
        ),
      )
    } catch (e: IllegalArgumentException) {
      LayeredTimeDomainValidationResult.invalid(
        field = "parameters",
        message = e.message ?: "Invalid layered relaxation duct parameters.",
      )
    }
  }

  fun validateConfiguration(
    parameters: LayeredRelaxationDuctParameters,
    initialStateSelection: LayeredTimeDomainInitialStateSelection,
    maxCourantNumber: Double = MAX_ACOUSTIC_COURANT_NUMBER,
    maxInternalSubsteps: Int = MAX_INTERNAL_SUBSTEPS,
  ): LayeredTimeDomainValidationResult<LayeredTimeDomainConfiguration> {
    val issues = mutableListOf<LayeredTimeDomainValidationIssue>()
    issues.addAll(validateInitialStateSelection(parameters, initialStateSelection).issuesOrEmpty())
    issues.addAll(validateSolverLimits(maxCourantNumber, maxInternalSubsteps).issuesOrEmpty())
    return if (issues.isEmpty()) {
      LayeredTimeDomainValidationResult.Valid(
        LayeredTimeDomainConfiguration(
          parameters = parameters,
          initialStateSelection = initialStateSelection,
          maxCourantNumber = maxCourantNumber,
          maxInternalSubsteps = maxInternalSubsteps,
        ),
      )
    } else {
      LayeredTimeDomainValidationResult.Invalid(issues)
    }
  }
}
