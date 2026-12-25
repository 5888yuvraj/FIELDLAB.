package com.example.ui.acoustics

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import com.example.physics.acoustics.AcousticAttenuationAnalysis
import com.example.physics.acoustics.AcousticAttenuationParameters
import com.example.physics.acoustics.AcousticBoundaryConditions
import com.example.physics.acoustics.AcousticEndCondition
import com.example.physics.acoustics.AcousticEnergy
import com.example.physics.acoustics.AcousticFrequencySpacing
import com.example.physics.acoustics.AcousticFrequencySweepParameters
import com.example.physics.acoustics.AcousticFrequencySweepResult
import com.example.physics.acoustics.AcousticIncidenceDirection
import com.example.physics.acoustics.AcousticInterfaceAnalysis
import com.example.physics.acoustics.AcousticInterfaceAnalysisResult
import com.example.physics.acoustics.AcousticInterfaceMetadata
import com.example.physics.acoustics.AcousticLayer
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.AcousticRelaxationMechanism
import com.example.physics.acoustics.AttenuatedAcousticFrequencySweepResult
import com.example.physics.acoustics.DispersiveLayeredAcousticAnalysis
import com.example.physics.acoustics.DispersiveLayeredAcousticConfiguration
import com.example.physics.acoustics.DispersiveLayeredSweepResult
import com.example.physics.acoustics.LayeredAcousticDuctParameters
import com.example.physics.acoustics.LayeredAcousticInitialState
import com.example.physics.acoustics.LayeredAcousticWaveEngine
import com.example.physics.acoustics.MAX_ACOUSTIC_COURANT_NUMBER
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/** Sub-experience selector inside the top-level Acoustics module. */
enum class AcousticsExperience(val label: String) {
  UNIFORM_MEDIUM("Uniform Medium"),
  LAYERED_MEDIA("Layered Media"),
  LAYERED_TIME_DOMAIN("Time-Domain"),
}

/**
 * Frequency-domain material-loss analysis mode inside Acoustics → Layered Media.
 *
 * The two models are physically distinct and never silently converted into one another:
 * - [POWER_LAW_ATTENUATION]: Stage 6U empirical power-law `α(f) = α_ref (f / f_ref)^n`.
 * - [CAUSAL_RELAXATION]: Stage 6W + 6X causal multi-relaxation bulk-modulus dispersion `K*(ω)`.
 */
enum class LayeredAnalysisMode(val label: String) {
  POWER_LAW_ATTENUATION("Power-Law Attenuation"),
  CAUSAL_RELAXATION("Causal Relaxation"),
}

/** Default values and presets for the Stage 6T Layered Media acoustics experience. */
object LayeredAcousticDefaults {
  const val DEFAULT_LENGTH_M = 3.0
  const val DEFAULT_AREA_M2 = 0.04
  const val DEFAULT_CELL_COUNT = 180
  const val DEFAULT_PULSE_AMPLITUDE_PA = 20.0
  const val DEFAULT_PULSE_WIDTH_M = 0.07
  const val DEFAULT_SWEEP_MIN_HZ = 20.0
  const val DEFAULT_SWEEP_MAX_HZ = 1200.0
  const val DEFAULT_SWEEP_SAMPLES = 241

  fun defaultLayers(): List<AcousticLayer> = listOf(
    AcousticLayer(cellCount = 60, densityKgPerM3 = 1.2, soundSpeedMPerS = 340.0, label = "Air-like"),
    AcousticLayer(cellCount = 60, densityKgPerM3 = 4.8, soundSpeedMPerS = 500.0, label = "Dense Slab"),
    AcousticLayer(cellCount = 60, densityKgPerM3 = 1.2, soundSpeedMPerS = 340.0, label = "Air-like"),
  )

  fun layersForCount(count: Int, totalCells: Int): List<AcousticLayer> {
    val safeTotal = totalCells.coerceAtLeast(count * 2)
    val base = safeTotal / count
    val rem = safeTotal % count
    val templates = listOf(
      Triple(1.2, 340.0, "Air-like"),
      Triple(4.8, 500.0, "Dense Slab"),
      Triple(0.8, 700.0, "Light Gas"),
      Triple(3.6, 420.0, "Medium 4"),
    )
    return List(count) { idx ->
      val cells = base + if (idx == count - 1) rem else 0
      val (rho, c, name) = templates[idx % templates.size]
      AcousticLayer(cellCount = cells, densityKgPerM3 = rho, soundSpeedMPerS = c, label = name)
    }
  }

  fun defaultParameters(): LayeredAcousticDuctParameters = LayeredAcousticDuctParameters(
    lengthMeters = DEFAULT_LENGTH_M,
    crossSectionAreaM2 = DEFAULT_AREA_M2,
    cellCount = DEFAULT_CELL_COUNT,
    layers = defaultLayers(),
    boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
  )
}

/** Immutable UI telemetry snapshot for the Stage 6T Layered Acoustic Media experience. */
data class LayeredAcousticUiState(
  val lengthMeters: Double,
  val crossSectionAreaM2: Double,
  val cellCount: Int,
  val faceCount: Int,
  val dx: Double,
  val maxSoundSpeedMPerS: Double,
  val layers: List<AcousticLayer>,
  val interfaces: List<AcousticInterfaceMetadata>,
  val boundaryConditions: AcousticBoundaryConditions,
  val pulseAmplitudePa: Double,
  val pulseCenterMeters: Double,
  val pulseWidthMeters: Double,
  val pulseDirection: AcousticPropagationDirection,
  val sourceLayerIndex: Int,
  val displayGain: Double,
  val playbackState: AcousticPlaybackState,
  val simulationTime: Double,
  val stepCount: Long,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val maxAbsPressurePa: Double,
  val maxAbsVelocityMPerS: Double,
  val energy: AcousticEnergy,
  val initialTotalEnergy: Double,
  val energyDrift: Double,
  val relativeEnergyDrift: Double,
  val selectedInterfaceIndex: Int,
  val incidenceDirection: AcousticIncidenceDirection,
  val interfaceAnalysis: AcousticInterfaceAnalysisResult,
  val lastSweepResult: AcousticFrequencySweepResult?,
  val isSweepOutdated: Boolean,
  val sweepErrorMessage: String?,
  val layerAttenuations: List<AcousticAttenuationParameters>,
  val attenuationErrorMessage: String?,
  val lastAttenuatedSweepResult: AttenuatedAcousticFrequencySweepResult?,
  val isAttenuatedSweepOutdated: Boolean,
  val analysisMode: LayeredAnalysisMode,
  val layerRelaxationMechanisms: List<List<AcousticRelaxationMechanism>>,
  val relaxationErrorMessage: String?,
  val lastDispersiveSweepResult: DispersiveLayeredSweepResult?,
  val isDispersiveSweepOutdated: Boolean,
  val isSweepInProgress: Boolean,
  val isFrameLoopActive: Boolean,
  val errorMessage: String?,
  val numericalWarning: String?,
)

/**
 * Coordinates the pure Stage 6T [LayeredAcousticWaveEngine], analytical
 * [AcousticInterfaceAnalysis], preallocated caller buffers, and CFL-safe frame loop lifecycle.
 */
class LayeredAcousticController(
  initialParameters: LayeredAcousticDuctParameters = LayeredAcousticDefaults.defaultParameters(),
  initialPulseAmplitudePa: Double = LayeredAcousticDefaults.DEFAULT_PULSE_AMPLITUDE_PA,
  initialPulseCenterMeters: Double = 0.50,
  initialPulseWidthMeters: Double = LayeredAcousticDefaults.DEFAULT_PULSE_WIDTH_M,
  initialPulseDirection: AcousticPropagationDirection = AcousticPropagationDirection.RIGHT,
  initialSourceLayerIndex: Int = 0,
  coroutineScope: CoroutineScope? = null,
  private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
  private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
  private val sweepRunner: (
    LayeredAcousticDuctParameters,
    List<AcousticAttenuationParameters>,
    AcousticFrequencySweepParameters,
    AcousticIncidenceDirection,
  ) -> Pair<AcousticFrequencySweepResult, AttenuatedAcousticFrequencySweepResult> = { params, attModels, sweepParams, direction ->
    val lossless = AcousticInterfaceAnalysis.sweepLayeredTransmission(params, sweepParams)
    val attenuated = AcousticAttenuationAnalysis.sweep(
      parameters = params,
      layerAttenuationModels = attModels,
      sweepParameters = sweepParams,
      incidenceDirection = direction,
    )
    lossless to attenuated
  },
  private val dispersiveSweepRunner: (
    LayeredAcousticDuctParameters,
    List<List<AcousticRelaxationMechanism>>,
    AcousticFrequencySweepParameters,
    AcousticIncidenceDirection,
  ) -> DispersiveLayeredSweepResult = { params, mechanismsPerLayer, sweepParams, direction ->
    val materials = buildRelaxationMaterials(params, mechanismsPerLayer)
    val config = DispersiveLayeredAcousticConfiguration.fromLayeredDuct(
      parameters = params,
      materials = materials,
    )
    DispersiveLayeredAcousticAnalysis.sweep(
      configuration = config,
      sweepParameters = sweepParams,
      incidenceDirection = direction,
    )
  },
) {
  private val ownsSweepScope: Boolean = coroutineScope == null
  private val sweepScope: CoroutineScope = coroutineScope ?: CoroutineScope(SupervisorJob() + mainDispatcher)
  private var pulseAmplitudePa: Double = initialPulseAmplitudePa
  private var pulseCenterMeters: Double = initialPulseCenterMeters
  private var pulseWidthMeters: Double = initialPulseWidthMeters
  private var pulseDirection: AcousticPropagationDirection = initialPulseDirection
  private var sourceLayerIndex: Int = initialSourceLayerIndex.coerceIn(initialParameters.layers.indices)
  private var displayGain: Double = 1.0

  var engine: LayeredAcousticWaveEngine = LayeredAcousticWaveEngine(
    parameters = initialParameters,
    initialState = LayeredAcousticInitialState.gaussianPressurePulse(
      parameters = initialParameters,
      amplitudePa = pulseAmplitudePa,
      centerMeters = pulseCenterMeters,
      widthMeters = pulseWidthMeters,
      direction = pulseDirection,
      sourceLayerIndex = sourceLayerIndex,
    ),
  )
    private set

  // Preallocated caller-owned arrays updated via engine copy APIs.
  var renderPressureBuffer: DoubleArray = DoubleArray(engine.cellCount)
    private set
  var renderVelocityBuffer: DoubleArray = DoubleArray(engine.faceCount)
    private set
  var renderEnergyDensityBuffer: DoubleArray = DoubleArray(engine.cellCount)
    private set
  var renderIntensityBuffer: DoubleArray = DoubleArray(engine.faceCount)
    private set
  var renderPowerBuffer: DoubleArray = DoubleArray(engine.faceCount)
    private set
  var renderInterfacePositions: DoubleArray = engine.interfacePositionsCopy()
    private set

  /** Observed strictly inside Compose Canvas draw scopes to keep 60 Hz redraws lightweight. */
  val canvasTick: MutableLongState = mutableLongStateOf(0L)

  private var selectedInterfaceIndex: Int = 0
  private var incidenceDirection: AcousticIncidenceDirection = AcousticIncidenceDirection.FROM_LEFT
  private var lastSweepResult: AcousticFrequencySweepResult? = null
  private var isSweepOutdated: Boolean = false
  private var sweepErrorMessage: String? = null
  private var layerAttenuations: List<AcousticAttenuationParameters> =
    List(initialParameters.layers.size) { AcousticAttenuationParameters.LOSSLESS }
  private var attenuationErrorMessage: String? = null
  private var lastAttenuatedSweepResult: AttenuatedAcousticFrequencySweepResult? = null
  private var isAttenuatedSweepOutdated: Boolean = false
  private var analysisMode: LayeredAnalysisMode = LayeredAnalysisMode.POWER_LAW_ATTENUATION
  private var layerRelaxationMechanisms: List<List<AcousticRelaxationMechanism>> =
    List(initialParameters.layers.size) { emptyList() }
  private var relaxationErrorMessage: String? = null
  private var lastDispersiveSweepResult: DispersiveLayeredSweepResult? = null
  private var isDispersiveSweepOutdated: Boolean = false
  private var isSweepInProgress: Boolean = false
  private var activeSweepJob: Job? = null
  private var activeSweepToken: Long = 0L
  private var configVersion: Long = 0L

  private var playbackState: AcousticPlaybackState = AcousticPlaybackState.READY
  private var isFrameLoopActive: Boolean = false
  private var activeLoopToken: Long = 0L
  private var errorMessage: String? = null
  private var numericalWarning: String? = null
  private var lastFrameNanos: Long = -1L
  private var lastTelemetryEmitNanos: Long = -1L
  private var accumulatorSeconds: Double = 0.0

  private val _uiState: MutableStateFlow<LayeredAcousticUiState>
  val uiState: StateFlow<LayeredAcousticUiState>

  init {
    refreshBuffersFromEngine()
    _uiState = MutableStateFlow(buildUiState())
    uiState = _uiState.asStateFlow()
  }

  /** Selects which internal material interface to analyze analytically. */
  fun selectInterface(interfaceIndex: Int): Boolean {
    if (interfaceIndex !in engine.interfaces.indices) {
      errorMessage = "Interface index $interfaceIndex is out of range."
      publishTelemetryNow()
      return false
    }
    selectedInterfaceIndex = interfaceIndex
    errorMessage = null
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  /** Switches plane-wave incidence direction for analytical single-interface, power-law, and dispersive sweeps. */
  fun setIncidenceDirection(direction: AcousticIncidenceDirection) {
    if (incidenceDirection != direction) {
      incidenceDirection = direction
      configVersion++
      cancelActiveSweepInternal()
      if (lastAttenuatedSweepResult != null) {
        isAttenuatedSweepOutdated = true
      }
      if (lastDispersiveSweepResult != null) {
        isDispersiveSweepOutdated = true
      }
      publishTelemetryNow()
    }
  }

  /**
   * Switches between Stage 6U Power-Law Attenuation and Stage 6W+6X Causal Relaxation analysis modes.
   *
   * Switching cancels any active sweep, bumps [configVersion], and clears sweep results from the
   * previous mode so incompatible model outputs are never shown under the wrong label. Material
   * parameters for each mode remain separate and are never silently converted between modes.
   */
  fun setAnalysisMode(mode: LayeredAnalysisMode) {
    if (analysisMode == mode) return
    analysisMode = mode
    configVersion++
    cancelActiveSweepInternal()
    lastSweepResult = null
    isSweepOutdated = false
    lastAttenuatedSweepResult = null
    isAttenuatedSweepOutdated = false
    lastDispersiveSweepResult = null
    isDispersiveSweepOutdated = false
    sweepErrorMessage = null
    publishTelemetryNow()
  }

  /**
   * Validates and appends a causal relaxation mechanism `(Δ, τ)` to a single layer.
   * Sibling layers remain untouched and invalid values never mutate committed state.
   */
  fun addRelaxationMechanism(
    layerIndex: Int,
    strength: Double,
    relaxationTimeSeconds: Double,
  ): Boolean {
    if (layerIndex !in engine.parameters.layers.indices) {
      relaxationErrorMessage = "Layer index ${layerIndex + 1} is out of range for ${engine.parameters.layers.size} layers."
      publishTelemetryNow()
      return false
    }
    val mechanism = try {
      AcousticRelaxationMechanism(
        strength = strength,
        relaxationTimeSeconds = relaxationTimeSeconds,
      )
    } catch (e: IllegalArgumentException) {
      relaxationErrorMessage = "Layer ${layerIndex + 1}: ${e.message ?: "Invalid relaxation mechanism."}"
      publishTelemetryNow()
      return false
    }
    val candidate = layerRelaxationMechanisms[layerIndex] + mechanism
    val layer = engine.parameters.layers[layerIndex]
    try {
      // Validate aggregate stiffness factor / sum of strengths via Stage 6W material constructor.
      AcousticRelaxationMaterial(
        densityKgPerM3 = layer.densityKgPerM3,
        relaxedSoundSpeedMPerS = layer.soundSpeedMPerS,
        mechanisms = candidate,
        label = layer.displayLabel(layerIndex),
      )
    } catch (e: IllegalArgumentException) {
      relaxationErrorMessage = "Layer ${layerIndex + 1}: ${e.message ?: "Invalid relaxation mechanism sum."}"
      publishTelemetryNow()
      return false
    }

    val updated = layerRelaxationMechanisms.toMutableList()
    updated[layerIndex] = candidate.toList()
    layerRelaxationMechanisms = updated.toList()
    relaxationErrorMessage = null
    configVersion++
    cancelActiveSweepInternal()
    if (lastDispersiveSweepResult != null) {
      isDispersiveSweepOutdated = true
    }
    publishTelemetryNow()
    return true
  }

  /** Validates and replaces an existing relaxation mechanism on a single layer. */
  fun updateRelaxationMechanism(
    layerIndex: Int,
    mechanismIndex: Int,
    strength: Double,
    relaxationTimeSeconds: Double,
  ): Boolean {
    if (layerIndex !in engine.parameters.layers.indices) {
      relaxationErrorMessage = "Layer index ${layerIndex + 1} is out of range for ${engine.parameters.layers.size} layers."
      publishTelemetryNow()
      return false
    }
    val currentList = layerRelaxationMechanisms[layerIndex]
    if (mechanismIndex !in currentList.indices) {
      relaxationErrorMessage = "Layer ${layerIndex + 1}: mechanism index ${mechanismIndex + 1} is out of range."
      publishTelemetryNow()
      return false
    }
    val nextMechanism = try {
      AcousticRelaxationMechanism(
        strength = strength,
        relaxationTimeSeconds = relaxationTimeSeconds,
      )
    } catch (e: IllegalArgumentException) {
      relaxationErrorMessage = "Layer ${layerIndex + 1}: ${e.message ?: "Invalid relaxation mechanism."}"
      publishTelemetryNow()
      return false
    }
    val candidate = currentList.toMutableList().apply { this[mechanismIndex] = nextMechanism }.toList()
    val layer = engine.parameters.layers[layerIndex]
    try {
      AcousticRelaxationMaterial(
        densityKgPerM3 = layer.densityKgPerM3,
        relaxedSoundSpeedMPerS = layer.soundSpeedMPerS,
        mechanisms = candidate,
        label = layer.displayLabel(layerIndex),
      )
    } catch (e: IllegalArgumentException) {
      relaxationErrorMessage = "Layer ${layerIndex + 1}: ${e.message ?: "Invalid relaxation mechanism sum."}"
      publishTelemetryNow()
      return false
    }

    val changed = candidate != currentList
    val updated = layerRelaxationMechanisms.toMutableList()
    updated[layerIndex] = candidate
    layerRelaxationMechanisms = updated.toList()
    relaxationErrorMessage = null
    if (changed) {
      configVersion++
      cancelActiveSweepInternal()
      if (lastDispersiveSweepResult != null) {
        isDispersiveSweepOutdated = true
      }
    }
    publishTelemetryNow()
    return true
  }

  /**
   * Removes a relaxation mechanism from a single layer. Removing the last mechanism leaves an empty
   * list representing a lossless, non-dispersive material (`AcousticRelaxationMaterial.lossless`).
   */
  fun removeRelaxationMechanism(
    layerIndex: Int,
    mechanismIndex: Int,
  ): Boolean {
    if (layerIndex !in engine.parameters.layers.indices) {
      relaxationErrorMessage = "Layer index ${layerIndex + 1} is out of range for ${engine.parameters.layers.size} layers."
      publishTelemetryNow()
      return false
    }
    val currentList = layerRelaxationMechanisms[layerIndex]
    if (mechanismIndex !in currentList.indices) {
      relaxationErrorMessage = "Layer ${layerIndex + 1}: mechanism index ${mechanismIndex + 1} is out of range."
      publishTelemetryNow()
      return false
    }
    val candidate = currentList.toMutableList().apply { removeAt(mechanismIndex) }.toList()
    val updated = layerRelaxationMechanisms.toMutableList()
    updated[layerIndex] = candidate
    layerRelaxationMechanisms = updated.toList()
    relaxationErrorMessage = null
    configVersion++
    cancelActiveSweepInternal()
    if (lastDispersiveSweepResult != null) {
      isDispersiveSweepOutdated = true
    }
    publishTelemetryNow()
    return true
  }

  /** Clears relaxation mechanisms for one layer (if [layerIndex] != null) or all layers to lossless. */
  fun clearLayerRelaxation(layerIndex: Int? = null) {
    val updated = if (layerIndex == null) {
      List(engine.parameters.layers.size) { emptyList() }
    } else {
      if (layerIndex !in engine.parameters.layers.indices) return
      layerRelaxationMechanisms.toMutableList().apply {
        this[layerIndex] = emptyList()
      }.toList()
    }
    val changed = updated != layerRelaxationMechanisms
    layerRelaxationMechanisms = updated
    relaxationErrorMessage = null
    if (changed) {
      configVersion++
      cancelActiveSweepInternal()
      if (lastDispersiveSweepResult != null) {
        isDispersiveSweepOutdated = true
      }
    }
    publishTelemetryNow()
  }

  /** Records a UI validation error for relaxation inputs without modifying committed state. */
  fun reportRelaxationError(message: String) {
    relaxationErrorMessage = message
    publishTelemetryNow()
  }

  /**
   * Validates and updates power-law attenuation parameters for a single layer without altering
   * any sibling layer or replacing invalid inputs with defaults.
   */
  fun setLayerAttenuation(
    layerIndex: Int,
    referenceAttenuationNpPerM: Double,
    referenceFrequencyHz: Double,
    frequencyExponent: Double,
  ): Boolean {
    if (layerIndex !in engine.parameters.layers.indices) {
      attenuationErrorMessage = "Layer index ${layerIndex + 1} is out of range for ${engine.parameters.layers.size} layers."
      publishTelemetryNow()
      return false
    }
    val nextModel = try {
      AcousticAttenuationParameters(
        referenceAttenuationNpPerM = referenceAttenuationNpPerM,
        referenceFrequencyHz = referenceFrequencyHz,
        frequencyExponent = frequencyExponent,
      )
    } catch (e: IllegalArgumentException) {
      attenuationErrorMessage = "Layer ${layerIndex + 1}: ${e.message ?: "Invalid attenuation parameters."}"
      publishTelemetryNow()
      return false
    }

    val updated = layerAttenuations.toMutableList()
    val changed = updated[layerIndex] != nextModel
    updated[layerIndex] = nextModel
    layerAttenuations = updated.toList()
    attenuationErrorMessage = null
    if (changed) {
      configVersion++
      cancelActiveSweepInternal()
      if (lastAttenuatedSweepResult != null) {
        isAttenuatedSweepOutdated = true
      }
    }
    publishTelemetryNow()
    return true
  }

  /** Resets attenuation for one layer (if [layerIndex] != null) or all layers to lossless defaults. */
  fun resetLayerAttenuationToLossless(layerIndex: Int? = null) {
    val updated = if (layerIndex == null) {
      List(engine.parameters.layers.size) { AcousticAttenuationParameters.LOSSLESS }
    } else {
      if (layerIndex !in engine.parameters.layers.indices) return
      layerAttenuations.toMutableList().apply {
        this[layerIndex] = AcousticAttenuationParameters.LOSSLESS
      }.toList()
    }
    val changed = updated != layerAttenuations
    layerAttenuations = updated
    attenuationErrorMessage = null
    if (changed) {
      configVersion++
      cancelActiveSweepInternal()
      if (lastAttenuatedSweepResult != null) {
        isAttenuatedSweepOutdated = true
      }
    }
    publishTelemetryNow()
  }

  /** Records a UI validation error for attenuation inputs without modifying existing valid state. */
  fun reportAttenuationError(message: String) {
    attenuationErrorMessage = message
    publishTelemetryNow()
  }

  /** Adjusts display-only amplitude amplification (never alters physical solver arrays). */
  fun setDisplayGain(gain: Double) {
    if (!gain.isFinite() || gain <= 0.0) return
    displayGain = gain.coerceIn(0.25, 5.0)
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Updates left outer boundary independently. */
  fun setLeftEndCondition(left: AcousticEndCondition): Boolean =
    applyConfiguration(
      boundaryConditions = engine.boundaryConditions.copy(left = left),
    )

  /** Updates right outer boundary independently. */
  fun setRightEndCondition(right: AcousticEndCondition): Boolean =
    applyConfiguration(
      boundaryConditions = engine.boundaryConditions.copy(right = right),
    )

  /** Replaces layers with a validated 2-, 3-, or 4-layer preset template matching current `N`. */
  fun setLayerCount(count: Int): Boolean {
    if (count !in 2..4) {
      errorMessage = "Layer count must be 2, 3, or 4."
      publishTelemetryNow()
      return false
    }
    val nextLayers = LayeredAcousticDefaults.layersForCount(count, engine.cellCount)
    val safeSource = 0
    val layerStart = 0.0
    val layerEnd = nextLayers[0].cellCount * engine.dx
    val safeCenter = 0.5 * (layerStart + layerEnd)
    val maxWidth = (layerEnd - layerStart) / 8.0
    val safeWidth = pulseWidthMeters.coerceIn(engine.dx, maxWidth.coerceAtLeast(engine.dx))
    return applyConfiguration(
      layers = nextLayers,
      sourceLayerIndex = safeSource,
      pulseCenterMeters = safeCenter,
      pulseWidthMeters = safeWidth,
    )
  }

  /** Validates and applies duct, layer, boundary, and pulse configuration atomically. */
  fun applyConfiguration(
    lengthMeters: Double = engine.parameters.lengthMeters,
    crossSectionAreaM2: Double = engine.parameters.crossSectionAreaM2,
    cellCount: Int = engine.parameters.cellCount,
    layers: List<AcousticLayer> = engine.parameters.layers,
    boundaryConditions: AcousticBoundaryConditions = engine.parameters.boundaryConditions,
    pulseAmplitudePa: Double = this.pulseAmplitudePa,
    pulseCenterMeters: Double = this.pulseCenterMeters,
    pulseWidthMeters: Double = this.pulseWidthMeters,
    pulseDirection: AcousticPropagationDirection = this.pulseDirection,
    sourceLayerIndex: Int = this.sourceLayerIndex,
  ): Boolean {
    val prevParams = engine.parameters
    val nextParams = try {
      LayeredAcousticDuctParameters(
        lengthMeters = lengthMeters,
        crossSectionAreaM2 = crossSectionAreaM2,
        cellCount = cellCount,
        layers = layers,
        boundaryConditions = boundaryConditions,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid layered acoustic configuration."
      publishTelemetryNow()
      return false
    }

    val safeSource = sourceLayerIndex.coerceIn(nextParams.layers.indices)
    val nextInit = try {
      LayeredAcousticInitialState.gaussianPressurePulse(
        parameters = nextParams,
        amplitudePa = pulseAmplitudePa,
        centerMeters = pulseCenterMeters,
        widthMeters = pulseWidthMeters,
        direction = pulseDirection,
        sourceLayerIndex = safeSource,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid initial Gaussian pulse configuration."
      publishTelemetryNow()
      return false
    }

    val nextEngine = try {
      LayeredAcousticWaveEngine(parameters = nextParams, initialState = nextInit)
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Unable to initialize layered acoustic engine."
      publishTelemetryNow()
      return false
    }

    val geometryOrMediumChanged = prevParams.layers != nextParams.layers ||
      prevParams.lengthMeters != nextParams.lengthMeters ||
      prevParams.cellCount != nextParams.cellCount

    engine = nextEngine
    this.pulseAmplitudePa = pulseAmplitudePa
    this.pulseCenterMeters = pulseCenterMeters
    this.pulseWidthMeters = pulseWidthMeters
    this.pulseDirection = pulseDirection
    this.sourceLayerIndex = safeSource
    selectedInterfaceIndex = selectedInterfaceIndex.coerceIn(nextEngine.interfaces.indices)

    if (renderPressureBuffer.size != nextEngine.cellCount) {
      renderPressureBuffer = DoubleArray(nextEngine.cellCount)
      renderEnergyDensityBuffer = DoubleArray(nextEngine.cellCount)
    }
    if (renderVelocityBuffer.size != nextEngine.faceCount) {
      renderVelocityBuffer = DoubleArray(nextEngine.faceCount)
      renderIntensityBuffer = DoubleArray(nextEngine.faceCount)
      renderPowerBuffer = DoubleArray(nextEngine.faceCount)
    }
    renderInterfacePositions = nextEngine.interfacePositionsCopy()

    val layerCountChanged = prevParams.layers.size != nextParams.layers.size
    if (layerCountChanged || geometryOrMediumChanged) {
      configVersion++
      cancelActiveSweepInternal()
    }
    if (layerCountChanged) {
      // Clear per-layer attenuation/relaxation models and prior sweeps so layer-count edits never leave stale data.
      layerAttenuations = List(nextParams.layers.size) { AcousticAttenuationParameters.LOSSLESS }
      attenuationErrorMessage = null
      lastAttenuatedSweepResult = null
      isAttenuatedSweepOutdated = false
      layerRelaxationMechanisms = List(nextParams.layers.size) { emptyList() }
      relaxationErrorMessage = null
      lastDispersiveSweepResult = null
      isDispersiveSweepOutdated = false
    } else if (geometryOrMediumChanged) {
      if (lastAttenuatedSweepResult != null) {
        isAttenuatedSweepOutdated = true
      }
      if (lastDispersiveSweepResult != null) {
        isDispersiveSweepOutdated = true
      }
    }

    if (geometryOrMediumChanged && lastSweepResult != null) {
      isSweepOutdated = true
    }

    playbackState = AcousticPlaybackState.READY
    errorMessage = null
    numericalWarning = null
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    refreshBuffersFromEngine()
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  /**
   * Launches an explicitly requested analytical frequency-response sweep off the main thread on
   * [computeDispatcher], guarding against duplicate requests, stale overwrites, and lifecycle
   * cancellation while preserving any previous valid sweep result on failure.
   *
   * Returns `true` if a new background sweep job was accepted and started; `false` if parameters
   * were invalid or another sweep is already running.
   */
  fun requestFrequencySweep(
    minFrequencyHz: Double,
    maxFrequencyHz: Double,
    sampleCount: Int,
    spacing: AcousticFrequencySpacing,
  ): Boolean {
    if (isSweepInProgress) {
      return false
    }
    val sweepParams = try {
      AcousticFrequencySweepParameters(
        minFrequencyHz = minFrequencyHz,
        maxFrequencyHz = maxFrequencyHz,
        sampleCount = sampleCount,
        spacing = spacing,
      )
    } catch (e: IllegalArgumentException) {
      sweepErrorMessage = e.message ?: "Invalid frequency sweep parameters."
      publishTelemetryNow()
      return false
    }

    // Snapshot immutable inputs before leaving the main thread.
    val modeSnapshot = analysisMode
    val paramsSnapshot = engine.parameters
    val attenuationsSnapshot = layerAttenuations.toList()
    val relaxationsSnapshot = layerRelaxationMechanisms.map { it.toList() }
    val directionSnapshot = incidenceDirection
    val capturedConfigVersion = configVersion
    val token = ++activeSweepToken

    isSweepInProgress = true
    sweepErrorMessage = null
    publishTelemetryNow()

    activeSweepJob = sweepScope.launch(mainDispatcher) {
      try {
        when (modeSnapshot) {
          LayeredAnalysisMode.POWER_LAW_ATTENUATION -> {
            val outcome = withContext(computeDispatcher) {
              sweepRunner(paramsSnapshot, attenuationsSnapshot, sweepParams, directionSnapshot)
            }
            if (token != activeSweepToken) return@launch
            if (capturedConfigVersion != configVersion) {
              // Discard results computed against outdated parameters without touching current state.
              isSweepInProgress = false
              activeSweepJob = null
              publishTelemetryNow()
              return@launch
            }
            lastSweepResult = outcome.first
            isSweepOutdated = false
            lastAttenuatedSweepResult = outcome.second
            isAttenuatedSweepOutdated = false
          }

          LayeredAnalysisMode.CAUSAL_RELAXATION -> {
            val outcome = withContext(computeDispatcher) {
              dispersiveSweepRunner(paramsSnapshot, relaxationsSnapshot, sweepParams, directionSnapshot)
            }
            if (token != activeSweepToken) return@launch
            if (capturedConfigVersion != configVersion) {
              isSweepInProgress = false
              activeSweepJob = null
              publishTelemetryNow()
              return@launch
            }
            lastDispersiveSweepResult = outcome
            isDispersiveSweepOutdated = false
          }
        }
        sweepErrorMessage = null
        isSweepInProgress = false
        activeSweepJob = null
        publishTelemetryNow()
      } catch (e: CancellationException) {
        if (token == activeSweepToken) {
          isSweepInProgress = false
          activeSweepJob = null
          publishTelemetryNow()
        }
        throw e
      } catch (e: IllegalArgumentException) {
        if (token == activeSweepToken) {
          // Preserve previous valid sweep results on error.
          isSweepInProgress = false
          activeSweepJob = null
          sweepErrorMessage = e.message ?: "Unable to evaluate layered frequency sweep."
          publishTelemetryNow()
        }
      }
    }
    return true
  }

  /** Cancels any in-flight background frequency sweep and clears the loading flag safely. */
  fun cancelActiveSweep() {
    val hadActive = isSweepInProgress || activeSweepJob != null
    cancelActiveSweepInternal()
    if (hadActive) {
      publishTelemetryNow()
    }
  }

  /** Cancels active sweeps and releases an owned coroutine scope when the controller is discarded. */
  fun dispose() {
    cancelActiveSweepInternal()
    if (ownsSweepScope) {
      sweepScope.cancel()
    }
  }

  private fun cancelActiveSweepInternal() {
    activeSweepToken++
    activeSweepJob?.cancel()
    activeSweepJob = null
    isSweepInProgress = false
  }

  /**
   * Synchronous analytical frequency-response sweep retained for direct deterministic unit tests.
   * UI interactions must use [requestFrequencySweep] so sweeps run off the Android main thread.
   */
  fun runFrequencySweep(
    minFrequencyHz: Double,
    maxFrequencyHz: Double,
    sampleCount: Int,
    spacing: AcousticFrequencySpacing,
  ): Boolean {
    if (isSweepInProgress) {
      return false
    }
    val sweepParams = try {
      AcousticFrequencySweepParameters(
        minFrequencyHz = minFrequencyHz,
        maxFrequencyHz = maxFrequencyHz,
        sampleCount = sampleCount,
        spacing = spacing,
      )
    } catch (e: IllegalArgumentException) {
      sweepErrorMessage = e.message ?: "Invalid frequency sweep parameters."
      publishTelemetryNow()
      return false
    }

    return try {
      when (analysisMode) {
        LayeredAnalysisMode.POWER_LAW_ATTENUATION -> {
          val (losslessResult, attenuatedResult) = sweepRunner(
            engine.parameters,
            layerAttenuations,
            sweepParams,
            incidenceDirection,
          )
          lastSweepResult = losslessResult
          isSweepOutdated = false
          lastAttenuatedSweepResult = attenuatedResult
          isAttenuatedSweepOutdated = false
        }

        LayeredAnalysisMode.CAUSAL_RELAXATION -> {
          val result = dispersiveSweepRunner(
            engine.parameters,
            layerRelaxationMechanisms.map { it.toList() },
            sweepParams,
            incidenceDirection,
          )
          lastDispersiveSweepResult = result
          isDispersiveSweepOutdated = false
        }
      }
      sweepErrorMessage = null
      publishTelemetryNow()
      true
    } catch (e: IllegalArgumentException) {
      if (analysisMode == LayeredAnalysisMode.POWER_LAW_ATTENUATION && lastAttenuatedSweepResult != null) {
        isAttenuatedSweepOutdated = true
      } else if (analysisMode == LayeredAnalysisMode.CAUSAL_RELAXATION && lastDispersiveSweepResult != null) {
        isDispersiveSweepOutdated = true
      }
      sweepErrorMessage = e.message ?: "Unable to evaluate layered frequency sweep."
      publishTelemetryNow()
      false
    }
  }

  fun reportInputError(message: String) {
    errorMessage = message
    publishTelemetryNow()
  }

  fun reportSweepError(message: String) {
    sweepErrorMessage = message
    publishTelemetryNow()
  }

  fun start() {
    if (playbackState == AcousticPlaybackState.RUNNING) return
    numericalWarning = null
    errorMessage = null
    playbackState = AcousticPlaybackState.RUNNING
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  fun pause() {
    if (playbackState != AcousticPlaybackState.RUNNING) return
    playbackState = AcousticPlaybackState.PAUSED
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  fun resume() {
    if (playbackState == AcousticPlaybackState.RUNNING) return
    numericalWarning = null
    errorMessage = null
    playbackState = AcousticPlaybackState.RUNNING
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  fun reset() {
    engine.reset()
    playbackState = AcousticPlaybackState.READY
    errorMessage = null
    numericalWarning = null
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    refreshBuffersFromEngine()
    publishTelemetryNow()
    bumpCanvas()
  }

  fun onFrameLoopStarted(): Long {
    activeLoopToken++
    isFrameLoopActive = true
    lastFrameNanos = -1L
    publishTelemetryNow()
    return activeLoopToken
  }

  fun onFrameLoopStopped(token: Long = activeLoopToken) {
    if (token != activeLoopToken) return
    isFrameLoopActive = false
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
  }

  fun onVisibilityLost() {
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
  }

  fun onAnimationFrame(frameTimeNanos: Long): Int {
    if (!isFrameLoopActive || playbackState != AcousticPlaybackState.RUNNING) {
      lastFrameNanos = -1L
      return 0
    }
    if (lastFrameNanos < 0L) {
      lastFrameNanos = frameTimeNanos
      lastTelemetryEmitNanos = frameTimeNanos
      return 0
    }
    val rawDeltaNanos = frameTimeNanos - lastFrameNanos
    if (rawDeltaNanos <= 0L) return 0
    lastFrameNanos = frameTimeNanos

    val clampedDt = (rawDeltaNanos / 1_000_000_000.0).coerceIn(0.0, MAX_FRAME_DT_SECONDS)
    accumulatorSeconds += clampedDt

    val maxSafeChunkDt = engine.parameters.maxStableSubstepDt * MAX_INTERNAL_SUBSTEPS
    var acceptedCalls = 0
    while (accumulatorSeconds > ACCUMULATOR_EPS && acceptedCalls < MAX_ENGINE_CALLS_PER_FRAME) {
      val stepDt = min(accumulatorSeconds, maxSafeChunkDt)
      if (stepDt <= ACCUMULATOR_EPS) break
      val accepted = engine.step(stepDt)
      if (!accepted) {
        pauseOnNumericalRejection(
          "Layered acoustic step rejected (CFL C ≤ $MAX_ACOUSTIC_COURANT_NUMBER / $MAX_INTERNAL_SUBSTEPS-substep limit or non-finite state). State preserved.",
        )
        return acceptedCalls
      }
      accumulatorSeconds = max(0.0, accumulatorSeconds - stepDt)
      acceptedCalls++
    }

    if (accumulatorSeconds > MAX_PENDING_SECONDS) {
      pauseOnNumericalRejection(
        "Frame time exceeded per-frame CFL budget. Reduce N or maximum sound speed c_max and resume.",
      )
      return acceptedCalls
    }

    if (acceptedCalls > 0) {
      refreshBuffersFromEngine()
      bumpCanvas()
    }

    if (lastTelemetryEmitNanos < 0L || frameTimeNanos - lastTelemetryEmitNanos >= TELEMETRY_INTERVAL_NANOS) {
      lastTelemetryEmitNanos = frameTimeNanos
      publishTelemetryNow()
    }
    return acceptedCalls
  }

  /** Executes a single unchunked [LayeredAcousticWaveEngine.step] for explicit CFL testing. */
  fun stepExplicit(dt: Double): Boolean {
    val accepted = engine.step(dt)
    if (!accepted) {
      pauseOnNumericalRejection(
        "Step Δt=$dt s rejected (exceeds C ≤ $MAX_ACOUSTIC_COURANT_NUMBER / $MAX_INTERNAL_SUBSTEPS-substep limit or invalid value). State preserved.",
      )
      return false
    }
    numericalWarning = null
    refreshBuffersFromEngine()
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  private fun pauseOnNumericalRejection(message: String) {
    playbackState = AcousticPlaybackState.PAUSED
    numericalWarning = message
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  private fun refreshBuffersFromEngine() {
    engine.copyPressureInto(renderPressureBuffer)
    engine.copyVelocityInto(renderVelocityBuffer)
    engine.copyEnergyDensityInto(renderEnergyDensityBuffer)
    engine.copyIntensityInto(renderIntensityBuffer)
    engine.copyPowerInto(renderPowerBuffer)
  }

  private fun bumpCanvas() {
    canvasTick.longValue = canvasTick.longValue + 1L
  }

  private fun publishTelemetryNow() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): LayeredAcousticUiState {
    val p = engine.parameters
    val e = engine.energy()
    val e0 = engine.initialTotalEnergy
    val drift = e.totalEnergy - e0
    val relDrift = if (e0 > 0.0) drift / e0 else 0.0
    val safeIface = selectedInterfaceIndex.coerceIn(p.interfaces.indices)
    val analysis = AcousticInterfaceAnalysis.analyzeInterface(p, safeIface, incidenceDirection)

    return LayeredAcousticUiState(
      lengthMeters = p.lengthMeters,
      crossSectionAreaM2 = p.crossSectionAreaM2,
      cellCount = p.cellCount,
      faceCount = p.faceCount,
      dx = p.dx,
      maxSoundSpeedMPerS = p.maxSoundSpeedMPerS,
      layers = p.layers,
      interfaces = p.interfaces,
      boundaryConditions = p.boundaryConditions,
      pulseAmplitudePa = pulseAmplitudePa,
      pulseCenterMeters = pulseCenterMeters,
      pulseWidthMeters = pulseWidthMeters,
      pulseDirection = pulseDirection,
      sourceLayerIndex = sourceLayerIndex,
      displayGain = displayGain,
      playbackState = playbackState,
      simulationTime = engine.simulationTime,
      stepCount = engine.stepCount,
      lastCourantNumber = engine.lastCourantNumber,
      lastSubsteps = engine.lastSubsteps,
      maxAbsPressurePa = engine.maxAbsPressure(),
      maxAbsVelocityMPerS = engine.maxAbsVelocity(),
      energy = e,
      initialTotalEnergy = e0,
      energyDrift = drift,
      relativeEnergyDrift = relDrift,
      selectedInterfaceIndex = safeIface,
      incidenceDirection = incidenceDirection,
      interfaceAnalysis = analysis,
      lastSweepResult = lastSweepResult,
      isSweepOutdated = isSweepOutdated,
      sweepErrorMessage = sweepErrorMessage,
      layerAttenuations = layerAttenuations,
      attenuationErrorMessage = attenuationErrorMessage,
      lastAttenuatedSweepResult = lastAttenuatedSweepResult,
      isAttenuatedSweepOutdated = isAttenuatedSweepOutdated,
      analysisMode = analysisMode,
      layerRelaxationMechanisms = layerRelaxationMechanisms.map { it.toList() },
      relaxationErrorMessage = relaxationErrorMessage,
      lastDispersiveSweepResult = lastDispersiveSweepResult,
      isDispersiveSweepOutdated = isDispersiveSweepOutdated,
      isSweepInProgress = isSweepInProgress,
      isFrameLoopActive = isFrameLoopActive,
      errorMessage = errorMessage,
      numericalWarning = numericalWarning,
    )
  }

  companion object {
    private const val MAX_FRAME_DT_SECONDS = 0.05
    private const val MAX_PENDING_SECONDS = 0.05
    private const val MAX_ENGINE_CALLS_PER_FRAME = 8
    private const val TELEMETRY_INTERVAL_NANOS = 83_000_000L
    private const val ACCUMULATOR_EPS = 1e-12

    /**
     * Builds validated Stage 6W [AcousticRelaxationMaterial] instances directly from the duct's
     * existing [AcousticLayer] density (`ρ`) and sound speed (`c₀`). An empty mechanism list maps
     * explicitly to [AcousticRelaxationMaterial.lossless].
     */
    fun buildRelaxationMaterials(
      parameters: LayeredAcousticDuctParameters,
      mechanismsPerLayer: List<List<AcousticRelaxationMechanism>>,
    ): List<AcousticRelaxationMaterial> {
      require(mechanismsPerLayer.size == parameters.layerCount) {
        "relaxation mechanism list size (${mechanismsPerLayer.size}) must equal layer count (${parameters.layerCount})"
      }
      return parameters.layers.mapIndexed { idx, layer ->
        val mechs = mechanismsPerLayer[idx]
        if (mechs.isEmpty()) {
          AcousticRelaxationMaterial.lossless(
            densityKgPerM3 = layer.densityKgPerM3,
            soundSpeedMPerS = layer.soundSpeedMPerS,
            label = layer.displayLabel(idx),
          )
        } else {
          AcousticRelaxationMaterial(
            densityKgPerM3 = layer.densityKgPerM3,
            relaxedSoundSpeedMPerS = layer.soundSpeedMPerS,
            mechanisms = mechs,
            label = layer.displayLabel(idx),
          )
        }
      }
    }
  }
}

/** ViewModel keeping [LayeredAcousticController] alive across configuration changes. */
class LayeredAcousticViewModel : ViewModel() {
  val controller: LayeredAcousticController = LayeredAcousticController(
    coroutineScope = viewModelScope,
  )

  override fun onCleared() {
    controller.cancelActiveSweep()
    super.onCleared()
  }
}
