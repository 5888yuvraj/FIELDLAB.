package com.example.ui.acoustics

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import com.example.physics.acoustics.AcousticBoundaryConditions
import com.example.physics.acoustics.AcousticDuctParameters
import com.example.physics.acoustics.AcousticEndCondition
import com.example.physics.acoustics.AcousticEnergy
import com.example.physics.acoustics.AcousticInitialState
import com.example.physics.acoustics.AcousticMediumParameters
import com.example.physics.acoustics.AcousticModeDescriptor
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticWaveEngine
import com.example.physics.acoustics.MAX_ACOUSTIC_CELLS
import com.example.physics.acoustics.MAX_ACOUSTIC_COURANT_NUMBER
import com.example.physics.acoustics.MIN_ACOUSTIC_CELLS
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Supported initial acoustic profiles backed strictly by Stage 6R [AcousticInitialState] factories. */
enum class AcousticProfileType(val label: String) {
  EQUILIBRIUM("Equilibrium"),
  GAUSSIAN_PULSE("Gaussian Pulse"),
  NORMAL_MODE("Normal Mode"),
}

/** Explicit lifecycle playback states for the Acoustics laboratory. */
enum class AcousticPlaybackState(val label: String) {
  READY("READY"),
  RUNNING("RUNNING"),
  PAUSED("PAUSED"),
}

/** Illustrative approximate acoustic medium example presets (not universal physical constants). */
data class AcousticMediumPreset(
  val label: String,
  val densityKgPerM3: Double,
  val soundSpeedMPerS: Double,
)

/** Validated UI defaults and presets respecting Stage 6R limits. */
object AcousticControlRanges {
  // Approximate illustrative air-like starting values (not universal constants).
  const val DEFAULT_DENSITY_KG_PER_M3 = 1.2
  const val DEFAULT_SOUND_SPEED_M_PER_S = 340.0
  const val DEFAULT_LENGTH_M = 2.0
  const val DEFAULT_AREA_M2 = 0.04
  const val DEFAULT_CELL_COUNT = 80

  const val MIN_CELL_COUNT_ALLOWED = MIN_ACOUSTIC_CELLS
  const val MAX_CELL_COUNT_ALLOWED = MAX_ACOUSTIC_CELLS
  val CELL_COUNT_PRESETS: List<Int> = listOf(40, 80, 120, 200, 320, 512)

  const val DEFAULT_PULSE_AMPLITUDE_PA = 20.0
  const val MIN_PULSE_AMPLITUDE_PA = -100.0
  const val MAX_PULSE_AMPLITUDE_PA = 100.0

  const val DEFAULT_CENTER_FRACTION = 0.50
  const val MIN_CENTER_FRACTION = 0.15
  const val MAX_CENTER_FRACTION = 0.85

  const val DEFAULT_PULSE_WIDTH_M = 0.14
  const val MAX_PULSE_WIDTH_M = 0.80

  const val DEFAULT_MODE_NUMBER = 1
  const val NEGLIGIBLE_INTENSITY_THRESHOLD = 1e-9

  val MEDIUM_PRESETS: List<AcousticMediumPreset> = listOf(
    AcousticMediumPreset("Air-like (~20 °C)", 1.2, 340.0),
    AcousticMediumPreset("Helium-like (~20 °C)", 0.164, 972.0),
    AcousticMediumPreset("Water-like (~20 °C)", 1000.0, 1500.0),
  )
}

/** Snapshot of probe readings keeping cell-center pressure and face-based velocity coordinates distinct. */
data class AcousticProbeSnapshot(
  val normalizedPosition: Double,
  val requestedPositionMeters: Double,
  val pressureCellIndex: Int,
  val pressureCellPositionMeters: Double,
  val pressurePa: Double,
  val velocityFaceIndex: Int,
  val velocityFacePositionMeters: Double,
  val velocityMPerS: Double,
  val energyDensityJPerM3: Double,
  val intensityWPerM2: Double,
  val powerWatts: Double,
  val directionLabel: String,
)

/** Immutable UI telemetry snapshot for the Stage 6S Acoustics laboratory. */
data class AcousticUiState(
  val densityKgPerM3: Double,
  val soundSpeedMPerS: Double,
  val bulkModulusPa: Double,
  val characteristicImpedance: Double,
  val lengthMeters: Double,
  val crossSectionAreaM2: Double,
  val cellCount: Int,
  val faceCount: Int,
  val dx: Double,
  val boundaryConditions: AcousticBoundaryConditions,
  val validModeRange: IntRange,
  val modeDescriptors: List<AcousticModeDescriptor>,
  val profileType: AcousticProfileType,
  val pulseAmplitudePa: Double,
  val pulseCenterFraction: Double,
  val pulseCenterMeters: Double,
  val pulseWidthMeters: Double,
  val pulseDirection: AcousticPropagationDirection,
  val modeNumber: Int,
  val selectedModeDescriptor: AcousticModeDescriptor?,
  val playbackState: AcousticPlaybackState,
  val simulationTime: Double,
  val stepCount: Long,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val maxAbsPressurePa: Double,
  val minPressurePa: Double,
  val maxPressurePa: Double,
  val maxAbsVelocityMPerS: Double,
  val energy: AcousticEnergy,
  val initialTotalEnergy: Double,
  val energyDrift: Double,
  val relativeEnergyDrift: Double,
  val probe: AcousticProbeSnapshot,
  val isFrameLoopActive: Boolean,
  val errorMessage: String?,
  val numericalWarning: String?,
)

/**
 * Coordinates the pure Stage 6R [AcousticWaveEngine], preallocated caller buffers, cached discrete
 * normal-mode descriptors, position probe diagnostics, and CFL-safe lifecycle frame stepping.
 *
 * Performs zero numerical integration and never duplicates acoustic physics equations.
 */
class AcousticController(
  initialParameters: AcousticDuctParameters = AcousticDuctParameters(
    lengthMeters = AcousticControlRanges.DEFAULT_LENGTH_M,
    crossSectionAreaM2 = AcousticControlRanges.DEFAULT_AREA_M2,
    cellCount = AcousticControlRanges.DEFAULT_CELL_COUNT,
    medium = AcousticMediumParameters(
      densityKgPerM3 = AcousticControlRanges.DEFAULT_DENSITY_KG_PER_M3,
      soundSpeedMPerS = AcousticControlRanges.DEFAULT_SOUND_SPEED_M_PER_S,
    ),
    boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
  ),
  initialProfile: AcousticProfileType = AcousticProfileType.GAUSSIAN_PULSE,
  initialPulseAmplitudePa: Double = AcousticControlRanges.DEFAULT_PULSE_AMPLITUDE_PA,
  initialCenterFraction: Double = AcousticControlRanges.DEFAULT_CENTER_FRACTION,
  initialPulseWidthM: Double = AcousticControlRanges.DEFAULT_PULSE_WIDTH_M,
  initialPulseDirection: AcousticPropagationDirection = AcousticPropagationDirection.RIGHT,
  initialModeNumber: Int = AcousticControlRanges.DEFAULT_MODE_NUMBER,
) {
  private var profileType: AcousticProfileType = initialProfile
  private var pulseAmplitudePa: Double = initialPulseAmplitudePa
  private var pulseCenterFraction: Double = initialCenterFraction
  private var pulseWidthMeters: Double = initialPulseWidthM
  private var pulseDirection: AcousticPropagationDirection = initialPulseDirection
  private var modeNumber: Int = initialModeNumber.coerceIn(initialParameters.validModeRange())

  /** Active pure Kotlin Stage 6R 1D linear acoustic engine. */
  var engine: AcousticWaveEngine = AcousticWaveEngine(
    parameters = initialParameters,
    initialState = buildInitialState(
      parameters = initialParameters,
      profile = profileType,
      amplitudePa = pulseAmplitudePa,
      centerFraction = pulseCenterFraction,
      widthM = pulseWidthMeters,
      direction = pulseDirection,
      mode = modeNumber,
    ),
  )
    private set

  // Preallocated caller-owned arrays updated solely via Stage 6R copy APIs.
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

  /** Cached discrete normal-mode spectrum recomputed only on duct/boundary changes. */
  private var cachedModes: List<AcousticModeDescriptor> = engine.parameters.allModes()

  /** Observed strictly inside Compose `Canvas` draw scopes to avoid full-screen recomposition. */
  val canvasTick: MutableLongState = mutableLongStateOf(0L)

  private var probeNormalizedPosition: Double = 0.50
  private var playbackState: AcousticPlaybackState = AcousticPlaybackState.READY
  private var isFrameLoopActive: Boolean = false
  private var activeLoopToken: Long = 0L
  private var errorMessage: String? = null
  private var numericalWarning: String? = null
  private var lastFrameNanos: Long = -1L
  private var lastTelemetryEmitNanos: Long = -1L
  private var accumulatorSeconds: Double = 0.0

  private val _uiState: MutableStateFlow<AcousticUiState>
  val uiState: StateFlow<AcousticUiState>

  init {
    refreshBuffersFromEngine()
    _uiState = MutableStateFlow(buildUiState())
    uiState = _uiState.asStateFlow()
  }

  /** Switches initial profile and rebuilds from `READY`. */
  fun selectProfile(nextProfile: AcousticProfileType): Boolean {
    if (nextProfile == profileType) return true
    return applyParameters(nextProfileType = nextProfile)
  }

  /** Sets left endpoint condition independently while preserving the right endpoint. */
  fun setLeftEndCondition(left: AcousticEndCondition): Boolean =
    setBoundaryConditions(engine.boundaryConditions.copy(left = left))

  /** Sets right endpoint condition independently while preserving the left endpoint. */
  fun setRightEndCondition(right: AcousticEndCondition): Boolean =
    setBoundaryConditions(engine.boundaryConditions.copy(right = right))

  /** Changes endpoint boundaries, recalculates valid modes, clears stale state, and rebuilds. */
  fun setBoundaryConditions(nextBoundary: AcousticBoundaryConditions): Boolean {
    if (nextBoundary == engine.boundaryConditions) return true
    val probeParams = try {
      AcousticDuctParameters(
        lengthMeters = engine.parameters.lengthMeters,
        crossSectionAreaM2 = engine.parameters.crossSectionAreaM2,
        cellCount = engine.parameters.cellCount,
        medium = engine.parameters.medium,
        boundaryConditions = nextBoundary,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid boundary configuration."
      publishTelemetryNow()
      return false
    }
    val clampedMode = modeNumber.coerceIn(probeParams.validModeRange())
    return applyParameters(
      nextBoundaryConditions = nextBoundary,
      nextModeNumber = clampedMode,
    )
  }

  /** Applies an illustrative medium preset (approximate density & sound speed). */
  fun applyMediumPreset(preset: AcousticMediumPreset): Boolean =
    applyParameters(
      densityKgPerM3 = preset.densityKgPerM3,
      soundSpeedMPerS = preset.soundSpeedMPerS,
    )

  /** Sets the normalized probe coordinate in `[0, 1]`. */
  fun setProbeNormalizedPosition(fraction: Double): Boolean {
    if (!fraction.isFinite()) {
      errorMessage = "Probe position must be finite."
      publishTelemetryNow()
      return false
    }
    probeNormalizedPosition = fraction.coerceIn(0.0, 1.0)
    errorMessage = null
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  /** Sets the physical probe coordinate in `[0, L]` metres. */
  fun setProbePositionMeters(positionMeters: Double): Boolean {
    val length = engine.parameters.lengthMeters
    if (!positionMeters.isFinite() || positionMeters < 0.0 || positionMeters > length) {
      errorMessage = "Probe position must lie in [0, $length] m."
      publishTelemetryNow()
      return false
    }
    return setProbeNormalizedPosition(positionMeters / length)
  }

  /**
   * Validates medium, duct, boundary, and initial-state inputs strictly via Stage 6R models.
   * On any invalid input, leaves the active engine and state completely untouched and populates
   * [AcousticUiState.errorMessage].
   */
  fun applyParameters(
    densityKgPerM3: Double = engine.parameters.densityKgPerM3,
    soundSpeedMPerS: Double = engine.parameters.soundSpeedMPerS,
    lengthMeters: Double = engine.parameters.lengthMeters,
    crossSectionAreaM2: Double = engine.parameters.crossSectionAreaM2,
    cellCount: Int = engine.parameters.cellCount,
    nextBoundaryConditions: AcousticBoundaryConditions = engine.boundaryConditions,
    nextProfileType: AcousticProfileType = profileType,
    amplitudePa: Double = pulseAmplitudePa,
    centerFraction: Double = pulseCenterFraction,
    widthMeters: Double = pulseWidthMeters,
    direction: AcousticPropagationDirection = pulseDirection,
    nextModeNumber: Int = modeNumber,
  ): Boolean {
    val validatedMedium = try {
      AcousticMediumParameters(
        densityKgPerM3 = densityKgPerM3,
        soundSpeedMPerS = soundSpeedMPerS,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid acoustic medium parameters."
      publishTelemetryNow()
      return false
    }

    val validatedDuct = try {
      AcousticDuctParameters(
        lengthMeters = lengthMeters,
        crossSectionAreaM2 = crossSectionAreaM2,
        cellCount = cellCount,
        medium = validatedMedium,
        boundaryConditions = nextBoundaryConditions,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid acoustic duct parameters."
      publishTelemetryNow()
      return false
    }

    val effectiveWidth = if (nextProfileType == AcousticProfileType.GAUSSIAN_PULSE && widthMeters < validatedDuct.dx) {
      validatedDuct.dx
    } else {
      widthMeters
    }

    // Clamp mode only when boundaries/cellCount shrank the valid range; explicitly reject out-of-range manual entry.
    val validRange = validatedDuct.validModeRange()
    if (nextProfileType == AcousticProfileType.NORMAL_MODE && nextModeNumber !in validRange) {
      errorMessage = "Mode number must be in $validRange for ${nextBoundaryConditions.label}."
      publishTelemetryNow()
      return false
    }
    val safeMode = nextModeNumber.coerceIn(validRange)

    val validatedInitial = try {
      buildInitialState(
        parameters = validatedDuct,
        profile = nextProfileType,
        amplitudePa = amplitudePa,
        centerFraction = centerFraction,
        widthM = if (nextProfileType == AcousticProfileType.GAUSSIAN_PULSE) widthMeters else effectiveWidth,
        direction = direction,
        mode = safeMode,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid initial acoustic state."
      publishTelemetryNow()
      return false
    }

    val nextEngine = try {
      AcousticWaveEngine(
        parameters = validatedDuct,
        initialState = validatedInitial,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Unable to initialize acoustic wave engine."
      publishTelemetryNow()
      return false
    }

    profileType = nextProfileType
    pulseAmplitudePa = amplitudePa
    pulseCenterFraction = centerFraction
    pulseWidthMeters = if (nextProfileType == AcousticProfileType.GAUSSIAN_PULSE) widthMeters else effectiveWidth
    pulseDirection = direction
    modeNumber = safeMode
    engine = nextEngine

    if (renderPressureBuffer.size != nextEngine.cellCount) {
      renderPressureBuffer = DoubleArray(nextEngine.cellCount)
      renderEnergyDensityBuffer = DoubleArray(nextEngine.cellCount)
    }
    if (renderVelocityBuffer.size != nextEngine.faceCount) {
      renderVelocityBuffer = DoubleArray(nextEngine.faceCount)
      renderIntensityBuffer = DoubleArray(nextEngine.faceCount)
      renderPowerBuffer = DoubleArray(nextEngine.faceCount)
    }
    cachedModes = validatedDuct.allModes()

    errorMessage = null
    numericalWarning = null
    playbackState = AcousticPlaybackState.READY
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    refreshBuffersFromEngine()
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  /** Reports an input parsing error without disturbing the active engine state. */
  fun reportInputError(message: String) {
    errorMessage = message
    publishTelemetryNow()
  }

  /** Clears any transient input validation error banner. */
  fun clearError() {
    if (errorMessage != null) {
      errorMessage = null
      publishTelemetryNow()
    }
  }

  /** Starts acoustic propagation from `READY` or `PAUSED`. */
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

  /** Pauses numerical advancement while preserving the exact pressure and velocity state. */
  fun pause() {
    if (playbackState != AcousticPlaybackState.RUNNING) return
    playbackState = AcousticPlaybackState.PAUSED
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Resumes propagation from the exact paused state. */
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

  /** Restores the configured initial conditions, simulation time, and clears warnings. */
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

  /**
   * Marks the UI animation frame loop active when the Acoustics screen enters composition and
   * returns a generation token preventing stale disposals from clobbering a newer loop.
   */
  fun onFrameLoopStarted(): Long {
    activeLoopToken++
    isFrameLoopActive = true
    lastFrameNanos = -1L
    publishTelemetryNow()
    return activeLoopToken
  }

  /** Cancels timing state and marks the frame loop inactive if [token] matches the active loop. */
  fun onFrameLoopStopped(token: Long = activeLoopToken) {
    if (token != activeLoopToken) return
    isFrameLoopActive = false
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
  }

  /** Clears frame delta tracking on Android lifecycle pause/stop so time does not jump. */
  fun onVisibilityLost() {
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
  }

  /**
   * Advances the acoustic engine by elapsed frame time using Stage 6R automatic CFL substepping.
   *
   * Never bypasses `C ≤ 0.9` or `MAX_INTERNAL_SUBSTEPS = 256`. On any rejected step or budget
   * overflow, pauses cleanly and sets [AcousticUiState.numericalWarning] without discarding
   * simulation time or corrupting engine state.
   */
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

    // Chunk up to MAX_INTERNAL_SUBSTEPS per call so normal 60 Hz frames advance within CFL limits.
    val maxSafeChunkDt = engine.parameters.maxStableSubstepDt * MAX_SUBSTEPS_PER_CHUNK
    var acceptedCalls = 0
    while (accumulatorSeconds > ACCUMULATOR_EPS && acceptedCalls < MAX_ENGINE_CALLS_PER_FRAME) {
      val stepDt = min(accumulatorSeconds, maxSafeChunkDt)
      if (stepDt <= ACCUMULATOR_EPS) break
      val accepted = engine.step(stepDt)
      if (!accepted) {
        pauseOnNumericalRejection(
          "Acoustic step rejected (CFL C ≤ $MAX_ACOUSTIC_COURANT_NUMBER / $MAX_INTERNAL_SUBSTEPS-substep limit or non-finite state). Previous state preserved.",
        )
        return acceptedCalls
      }
      accumulatorSeconds = max(0.0, accumulatorSeconds - stepDt)
      acceptedCalls++
    }

    if (accumulatorSeconds > MAX_PENDING_SECONDS) {
      // Surface budget limit instead of silently dropping simulation time.
      pauseOnNumericalRejection(
        "Frame time exceeded per-frame CFL computation budget. Reduce cell count N or sound speed c and resume.",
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

  /**
   * Executes a single unchunked [AcousticWaveEngine.step] call directly so users/tests can verify
   * CFL and 256-substep rejection behavior without partially advancing state.
   */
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

  private fun buildProbeSnapshot(): AcousticProbeSnapshot {
    val p = engine.parameters
    val requestedX = probeNormalizedPosition * p.lengthMeters
    val pIdx = ((requestedX / p.dx) - 0.5).roundToInt().coerceIn(0, p.cellCount - 1)
    val uIdx = (requestedX / p.dx).roundToInt().coerceIn(0, p.cellCount)
    val intensity = renderIntensityBuffer[uIdx]
    val direction = when {
      abs(intensity) <= AcousticControlRanges.NEGLIGIBLE_INTENSITY_THRESHOLD -> "· Near zero"
      intensity > 0.0 -> "→ +x (Right)"
      else -> "← −x (Left)"
    }
    return AcousticProbeSnapshot(
      normalizedPosition = probeNormalizedPosition,
      requestedPositionMeters = requestedX,
      pressureCellIndex = pIdx,
      pressureCellPositionMeters = p.cellCenterPositionAt(pIdx),
      pressurePa = renderPressureBuffer[pIdx],
      velocityFaceIndex = uIdx,
      velocityFacePositionMeters = p.facePositionAt(uIdx),
      velocityMPerS = renderVelocityBuffer[uIdx],
      energyDensityJPerM3 = renderEnergyDensityBuffer[pIdx],
      intensityWPerM2 = intensity,
      powerWatts = renderPowerBuffer[uIdx],
      directionLabel = direction,
    )
  }

  private fun buildUiState(): AcousticUiState {
    val p = engine.parameters
    val e = engine.energy()
    val e0 = engine.initialTotalEnergy
    val drift = e.totalEnergy - e0
    val relDrift = if (e0 > 0.0) drift / e0 else 0.0

    var minP = 0.0
    var maxP = 0.0
    if (renderPressureBuffer.isNotEmpty()) {
      minP = renderPressureBuffer[0]
      maxP = renderPressureBuffer[0]
      for (i in 1 until renderPressureBuffer.size) {
        val v = renderPressureBuffer[i]
        if (v < minP) minP = v
        if (v > maxP) maxP = v
      }
    }

    val validRange = p.validModeRange()
    val selectedMode = if (profileType == AcousticProfileType.NORMAL_MODE && modeNumber in validRange) {
      cachedModes.firstOrNull { it.modeNumber == modeNumber }
    } else {
      null
    }

    return AcousticUiState(
      densityKgPerM3 = p.densityKgPerM3,
      soundSpeedMPerS = p.soundSpeedMPerS,
      bulkModulusPa = p.bulkModulusPa,
      characteristicImpedance = p.characteristicImpedance,
      lengthMeters = p.lengthMeters,
      crossSectionAreaM2 = p.crossSectionAreaM2,
      cellCount = p.cellCount,
      faceCount = p.faceCount,
      dx = p.dx,
      boundaryConditions = p.boundaryConditions,
      validModeRange = validRange,
      modeDescriptors = cachedModes,
      profileType = profileType,
      pulseAmplitudePa = pulseAmplitudePa,
      pulseCenterFraction = pulseCenterFraction,
      pulseCenterMeters = p.lengthMeters * pulseCenterFraction,
      pulseWidthMeters = pulseWidthMeters,
      pulseDirection = pulseDirection,
      modeNumber = modeNumber,
      selectedModeDescriptor = selectedMode,
      playbackState = playbackState,
      simulationTime = engine.simulationTime,
      stepCount = engine.stepCount,
      lastCourantNumber = engine.lastCourantNumber,
      lastSubsteps = engine.lastSubsteps,
      maxAbsPressurePa = engine.maxAbsPressure(),
      minPressurePa = minP,
      maxPressurePa = maxP,
      maxAbsVelocityMPerS = engine.maxAbsVelocity(),
      energy = e,
      initialTotalEnergy = e0,
      energyDrift = drift,
      relativeEnergyDrift = relDrift,
      probe = buildProbeSnapshot(),
      isFrameLoopActive = isFrameLoopActive,
      errorMessage = errorMessage,
      numericalWarning = numericalWarning,
    )
  }

  private fun buildInitialState(
    parameters: AcousticDuctParameters,
    profile: AcousticProfileType,
    amplitudePa: Double,
    centerFraction: Double,
    widthM: Double,
    direction: AcousticPropagationDirection,
    mode: Int,
  ): AcousticInitialState = when (profile) {
    AcousticProfileType.EQUILIBRIUM -> AcousticInitialState.equilibrium(parameters)
    AcousticProfileType.GAUSSIAN_PULSE -> AcousticInitialState.gaussianPressurePulse(
      parameters = parameters,
      amplitudePa = amplitudePa,
      centerMeters = parameters.lengthMeters * centerFraction,
      widthMeters = widthM,
      direction = direction,
    )
    AcousticProfileType.NORMAL_MODE -> AcousticInitialState.pressureNormalMode(
      parameters = parameters,
      modeNumber = mode,
      amplitudePa = amplitudePa,
    )
  }

  companion object {
    private const val MAX_FRAME_DT_SECONDS = 0.05
    private const val MAX_PENDING_SECONDS = 0.05
    private const val MAX_ENGINE_CALLS_PER_FRAME = 8
    private const val MAX_SUBSTEPS_PER_CHUNK = MAX_INTERNAL_SUBSTEPS
    private const val TELEMETRY_INTERVAL_NANOS = 83_000_000L
    private const val ACCUMULATOR_EPS = 1e-12
  }
}

/** ViewModel wrapper keeping [AcousticController] alive across configuration changes. */
class AcousticViewModel : ViewModel() {
  val controller: AcousticController = AcousticController()
}
