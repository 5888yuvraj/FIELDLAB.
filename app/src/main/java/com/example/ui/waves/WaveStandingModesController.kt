package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.wavepropagation.MAX_COURANT_NUMBER
import com.example.physics.wavepropagation.WaveBoundaryConditions
import com.example.physics.wavepropagation.WaveEndCondition
import com.example.physics.wavepropagation.WaveEnergy
import com.example.physics.wavepropagation.WaveEquationEngine
import com.example.physics.wavepropagation.WaveInitialState
import com.example.physics.wavepropagation.WaveModalAnalysisResult
import com.example.physics.wavepropagation.WaveModeClassification
import com.example.physics.wavepropagation.WaveStandingModeSpec
import com.example.physics.wavepropagation.WaveStandingModes
import com.example.physics.wavepropagation.WaveStringParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Validated UI control ranges for Stage 6P Standing Waves & Harmonics. */
object WaveStandingControlRanges {
  const val MIN_AMPLITUDE_M = 0.0
  const val MAX_AMPLITUDE_M = 0.15
  const val DEFAULT_AMPLITUDE_M = 0.05

  const val MIN_MODAL_VELOCITY_MPS = -1.0
  const val MAX_MODAL_VELOCITY_MPS = 1.0
  const val DEFAULT_MODAL_VELOCITY_MPS = 0.0

  const val MAX_UI_SPECTRUM_MODES = 12
  const val DEFAULT_VISUAL_GAIN = 8.0
}

/** Immutable UI snapshot for Stage 6P Standing Waves & Harmonics. */
data class WaveStandingUiState(
  val lengthMeters: Double,
  val tensionNewtons: Double,
  val linearDensityKgPerM: Double,
  val gridPointCount: Int,
  val boundaryConditions: WaveBoundaryConditions,
  val validModeRange: IntRange,
  val totalAvailableModes: Int,
  val dx: Double,
  val waveSpeed: Double,
  val selectedModeNumber: Int,
  val displacementAmplitudeMeters: Double,
  val initialModalVelocityMetersPerSec: Double,
  val modeSpec: WaveStandingModeSpec,
  val analyticalCoordinateAtTime: Double,
  val spectrumSpecs: List<WaveStandingModeSpec>,
  val latestAnalysis: WaveModalAnalysisResult?,
  val isAnalysisOutdated: Boolean,
  val selectedModeEnergyJoules: Double,
  val visualGain: Double,
  val autoVisualScale: Boolean,
  val effectiveHalfScaleMeters: Double,
  val effectiveGainFactor: Double,
  val playbackState: ShmPlaybackState,
  val simulationTime: Double,
  val stepCount: Long,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val maxAbsDisplacement: Double,
  val energy: WaveEnergy,
  val initialTotalEnergy: Double,
  val isFrameLoopActive: Boolean,
  val errorMessage: String?,
  val numericalWarning: String?,
)

/**
 * Lifecycle-safe UI controller driving pure standing-wave excitations via Stage 6L/6N
 * [WaveEquationEngine] and on-demand O(N)-memory modal decomposition via Stage 6P
 * [WaveStandingModes].
 */
class WaveStandingModesController(
  initialParameters: WaveStringParameters = WaveStringParameters(
    lengthMeters = WaveControlRanges.DEFAULT_LENGTH_M,
    tensionNewtons = WaveControlRanges.DEFAULT_TENSION_N,
    linearDensityKgPerM = WaveControlRanges.DEFAULT_DENSITY_KG_PER_M,
    gridPointCount = WaveControlRanges.DEFAULT_GRID_POINTS,
  ),
  initialModeNumber: Int = 1,
  initialAmplitudeM: Double = WaveStandingControlRanges.DEFAULT_AMPLITUDE_M,
  initialModalVelocityMps: Double = WaveStandingControlRanges.DEFAULT_MODAL_VELOCITY_MPS,
) {
  private var selectedModeNumber: Int = initialModeNumber.coerceIn(initialParameters.validModeRange())
  private var displacementAmplitudeM: Double = initialAmplitudeM
  private var initialModalVelocityMps: Double = initialModalVelocityMps
  private var visualGain: Double = WaveStandingControlRanges.DEFAULT_VISUAL_GAIN
  private var autoVisualScale: Boolean = false

  /** Active Stage 6L/6N wave solver instance. */
  var engine: WaveEquationEngine = WaveEquationEngine(
    parameters = initialParameters,
    initialState = WaveStandingModes.buildPureModeInitialState(
      parameters = initialParameters,
      modeNumber = selectedModeNumber,
      displacementAmplitudeMeters = displacementAmplitudeM,
      initialModalVelocityMetersPerSec = initialModalVelocityMps,
    ),
  )
    private set

  /** Preallocated displacement buffer copied directly from [engine]. */
  var renderDisplacementBuffer: DoubleArray = DoubleArray(engine.gridPointCount)
    private set

  /** Preallocated standing-wave envelope amplitude buffer (`≥ 0` at every node). */
  var renderEnvelopeBuffer: DoubleArray = DoubleArray(engine.gridPointCount)
    private set

  /** Observed strictly inside Compose `Canvas` draw scopes to avoid full-screen recomposition. */
  val canvasTick: MutableLongState = mutableLongStateOf(0L)

  /** Stage 6Q energy/power tracker analyzing the active numerical wave-engine state. */
  val energyTracker: WaveEnergyAnalysisTracker

  private var modeSpec: WaveStandingModeSpec = WaveStandingModes.describeMode(engine.parameters, selectedModeNumber)
  private var spectrumSpecs: List<WaveStandingModeSpec> = buildSpectrumSpecs(engine.parameters)
  private var latestAnalysis: WaveModalAnalysisResult? = null
  private var isAnalysisOutdated: Boolean = false

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var isFrameLoopActive: Boolean = false
  private var errorMessage: String? = null
  private var numericalWarning: String? = null
  private var lastFrameNanos: Long = -1L
  private var lastTelemetryEmitNanos: Long = -1L
  private var accumulatorSeconds: Double = 0.0

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<WaveStandingUiState> = _uiState.asStateFlow()

  init {
    refreshRenderBuffers()
    refreshEnvelopeBuffer()
    energyTracker = WaveEnergyAnalysisTracker(
      initialParameters = engine.parameters,
      initialDisplacement = renderDisplacementBuffer,
      initialVelocity = engine.velocityCopy(),
      initialTimeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    publishTelemetryNow()
  }

  /** Moves the Stage 6Q power-flow probe by normalized position fraction in `[0, 1]`. */
  fun setEnergyProbeNormalizedPosition(fraction: Double): Boolean {
    val v = energyTracker.copyVelocityScratch { engine.copyVelocityInto(it) }
    val ok = energyTracker.setProbeNormalizedPosition(
      fraction = fraction,
      currentDisplacement = renderDisplacementBuffer,
      currentVelocity = v,
      currentTimeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    if (ok) bumpCanvas()
    return ok
  }

  /** Moves the Stage 6Q power-flow probe to exact cell/link [index] (`0..N-2`). */
  fun setEnergyProbeLinkIndex(index: Int): Boolean {
    val v = energyTracker.copyVelocityScratch { engine.copyVelocityInto(it) }
    val ok = energyTracker.setProbeLinkIndex(
      index = index,
      currentDisplacement = renderDisplacementBuffer,
      currentVelocity = v,
      currentTimeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    if (ok) bumpCanvas()
    return ok
  }

  /** Copies live displacements directly from [engine] into caller-provided [target]. */
  fun syncRenderBuffer() {
    engine.copyDisplacementInto(renderDisplacementBuffer)
  }

  fun setVisualGain(gain: Double) {
    if (!gain.isFinite() || gain < WaveControlRanges.MIN_VISUAL_GAIN) {
      errorMessage = "Visual gain must be finite and >= ${WaveControlRanges.MIN_VISUAL_GAIN}×."
      publishTelemetryNow()
      return
    }
    autoVisualScale = false
    visualGain = gain.coerceAtMost(WaveControlRanges.MAX_VISUAL_GAIN)
    errorMessage = null
    publishTelemetryNow()
    bumpCanvas()
  }

  fun setAutoVisualScale(auto: Boolean) {
    autoVisualScale = auto
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Selects a valid mode number for the active boundary configuration and rebuilds from `READY`. */
  fun selectMode(modeNumber: Int): Boolean {
    val range = engine.parameters.validModeRange()
    if (modeNumber !in range) {
      errorMessage = "Mode number must be in $range for ${engine.boundaryConditions.label}."
      publishTelemetryNow()
      return false
    }
    return initializeMode(
      nextModeNumber = modeNumber,
      amplitudeMeters = displacementAmplitudeM,
      initialVelocityMps = initialModalVelocityMps,
    )
  }

  /** Sets displacement amplitude (`m`) and marks any prior analysis outdated until re-run. */
  fun setDisplacementAmplitude(amplitudeMeters: Double): Boolean =
    initializeMode(
      nextModeNumber = selectedModeNumber,
      amplitudeMeters = amplitudeMeters,
      initialVelocityMps = initialModalVelocityMps,
    )

  /** Sets initial modal velocity (`m/s`) and rebuilds the pure-mode initial state. */
  fun setInitialModalVelocity(velocityMps: Double): Boolean =
    initializeMode(
      nextModeNumber = selectedModeNumber,
      amplitudeMeters = displacementAmplitudeM,
      initialVelocityMps = velocityMps,
    )

  /** Rebuilds [engine] in the pure discrete normal mode defined by the current controls. */
  fun initializeMode(
    nextModeNumber: Int = selectedModeNumber,
    amplitudeMeters: Double = displacementAmplitudeM,
    initialVelocityMps: Double = initialModalVelocityMps,
  ): Boolean {
    val nextState = try {
      WaveStandingModes.buildPureModeInitialState(
        parameters = engine.parameters,
        modeNumber = nextModeNumber,
        displacementAmplitudeMeters = amplitudeMeters,
        initialModalVelocityMetersPerSec = initialVelocityMps,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid pure-mode parameters."
      publishTelemetryNow()
      return false
    }

    val nextEngine = try {
      WaveEquationEngine(engine.parameters, nextState)
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Unable to initialize standing-wave engine."
      publishTelemetryNow()
      return false
    }

    selectedModeNumber = nextModeNumber
    displacementAmplitudeM = amplitudeMeters
    initialModalVelocityMps = initialVelocityMps
    engine = nextEngine
    modeSpec = WaveStandingModes.describeMode(nextEngine.parameters, selectedModeNumber)
    if (latestAnalysis != null) {
      isAnalysisOutdated = true
    }
    errorMessage = null
    numericalWarning = null
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    refreshRenderBuffers()
    refreshEnvelopeBuffer()
    energyTracker.onParametersOrReset(
      newParameters = engine.parameters,
      displacement = renderDisplacementBuffer,
      velocity = engine.velocityCopy(),
      timeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  /**
   * Loads an arbitrary validated [WaveInitialState] into [engine] for inspection/modal analysis
   * and marks any previous modal analysis outdated.
   */
  fun applyCustomState(initialState: WaveInitialState): Boolean {
    val nextEngine = try {
      WaveEquationEngine(engine.parameters, initialState)
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid custom wave state."
      publishTelemetryNow()
      return false
    }
    engine = nextEngine
    if (latestAnalysis != null) {
      isAnalysisOutdated = true
    }
    errorMessage = null
    numericalWarning = null
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    refreshRenderBuffers()
    refreshEnvelopeBuffer()
    energyTracker.onParametersOrReset(
      newParameters = engine.parameters,
      displacement = renderDisplacementBuffer,
      velocity = engine.velocityCopy(),
      timeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  fun setLeftEndCondition(left: WaveEndCondition): Boolean =
    setBoundaryConditions(engine.boundaryConditions.copy(left = left))

  fun setRightEndCondition(right: WaveEndCondition): Boolean =
    setBoundaryConditions(engine.boundaryConditions.copy(right = right))

  fun setBoundaryConditions(nextBoundary: WaveBoundaryConditions): Boolean {
    if (nextBoundary == engine.boundaryConditions) return true
    return applyParameters(nextBoundaryConditions = nextBoundary)
  }

  /**
   * Rebuilds the standing-wave simulation with validated physical parameters & boundary conditions,
   * preserving any prior analysis with [WaveStandingUiState.isAnalysisOutdated] flagged `true`.
   */
  fun applyParameters(
    lengthMeters: Double = engine.parameters.lengthMeters,
    tensionNewtons: Double = engine.parameters.tensionNewtons,
    linearDensityKgPerM: Double = engine.parameters.linearDensityKgPerM,
    gridPointCount: Int = engine.parameters.gridPointCount,
    nextBoundaryConditions: WaveBoundaryConditions = engine.boundaryConditions,
  ): Boolean {
    val nextParams = try {
      WaveStringParameters(
        lengthMeters = lengthMeters,
        tensionNewtons = tensionNewtons,
        linearDensityKgPerM = linearDensityKgPerM,
        gridPointCount = gridPointCount,
        boundaryConditions = nextBoundaryConditions,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid string parameters."
      publishTelemetryNow()
      return false
    }

    val clampedMode = selectedModeNumber.coerceIn(nextParams.validModeRange())
    val nextState = try {
      WaveStandingModes.buildPureModeInitialState(
        parameters = nextParams,
        modeNumber = clampedMode,
        displacementAmplitudeMeters = displacementAmplitudeM,
        initialModalVelocityMetersPerSec = initialModalVelocityMps,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Unable to build pure mode for updated parameters."
      publishTelemetryNow()
      return false
    }

    val nextEngine = try {
      WaveEquationEngine(nextParams, nextState)
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Unable to rebuild wave engine."
      publishTelemetryNow()
      return false
    }

    selectedModeNumber = clampedMode
    engine = nextEngine
    if (renderDisplacementBuffer.size != nextEngine.gridPointCount) {
      renderDisplacementBuffer = DoubleArray(nextEngine.gridPointCount)
      renderEnvelopeBuffer = DoubleArray(nextEngine.gridPointCount)
    }
    modeSpec = WaveStandingModes.describeMode(nextParams, selectedModeNumber)
    spectrumSpecs = buildSpectrumSpecs(nextParams)
    if (latestAnalysis != null) {
      isAnalysisOutdated = true
    }
    errorMessage = null
    numericalWarning = null
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    refreshRenderBuffers()
    refreshEnvelopeBuffer()
    energyTracker.onParametersOrReset(
      newParameters = engine.parameters,
      displacement = renderDisplacementBuffer,
      velocity = engine.velocityCopy(),
      timeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  /**
   * Captures a consistent snapshot of the **actual current engine displacement and velocity** and
   * executes Stage 6P's O(N)-memory modal decomposition on demand (never inside animation frames).
   */
  fun analyzeCurrentWave(): WaveModalAnalysisResult {
    val snap = engine.snapshot()
    val uCopy = snap.displacementCopy()
    val vCopy = snap.velocityCopy()
    val result = WaveStandingModes.analyzeState(
      parameters = engine.parameters,
      displacement = uCopy,
      velocity = vCopy,
      capturedTimeSeconds = snap.timeSeconds,
    )
    latestAnalysis = result
    isAnalysisOutdated = false
    publishTelemetryNow()
    return result
  }

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    numericalWarning = null
    errorMessage = null
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  fun pause() {
    if (playbackState != ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  fun resume() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    numericalWarning = null
    errorMessage = null
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  fun reset() {
    engine.reset()
    playbackState = ShmPlaybackState.READY
    errorMessage = null
    numericalWarning = null
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    refreshRenderBuffers()
    refreshEnvelopeBuffer()
    val vReset = energyTracker.copyVelocityScratch { engine.copyVelocityInto(it) }
    energyTracker.onParametersOrReset(
      newParameters = engine.parameters,
      displacement = renderDisplacementBuffer,
      velocity = vReset,
      timeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    publishTelemetryNow()
    bumpCanvas()
  }

  fun onFrameLoopStarted() {
    isFrameLoopActive = true
    lastFrameNanos = -1L
    publishTelemetryNow()
  }

  fun onFrameLoopStopped() {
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
    if (playbackState != ShmPlaybackState.RUNNING) {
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

    val maxSafeChunkDt = engine.parameters.maxStableSubstepDt * MAX_SUBSTEPS_PER_CHUNK
    var acceptedCalls = 0
    while (accumulatorSeconds > ACCUMULATOR_EPS && acceptedCalls < MAX_ENGINE_CALLS_PER_FRAME) {
      val stepDt = min(accumulatorSeconds, maxSafeChunkDt)
      if (stepDt <= ACCUMULATOR_EPS) break
      if (!engine.step(stepDt)) {
        numericalWarning =
          "Standing-wave step rejected (C ≤ $MAX_COURANT_NUMBER / 256-substep limit). State preserved."
        playbackState = ShmPlaybackState.PAUSED
        lastFrameNanos = -1L
        accumulatorSeconds = 0.0
        publishTelemetryNow()
        bumpCanvas()
        return acceptedCalls
      }
      accumulatorSeconds = max(0.0, accumulatorSeconds - stepDt)
      acceptedCalls++
    }

    if (acceptedCalls > 0) {
      if (accumulatorSeconds > MAX_BACKLOG_SECONDS) {
        accumulatorSeconds = 0.0
      }
      refreshRenderBuffers()
      energyTracker.onAcceptedState(
        displacement = renderDisplacementBuffer,
        copyVelocityInto = { engine.copyVelocityInto(it) },
        timeSeconds = engine.simulationTime,
        initialTotalEnergyJoules = engine.initialTotalEnergy,
        emitUiState = false,
      )
      bumpCanvas()
    }

    if (lastTelemetryEmitNanos < 0L || frameTimeNanos - lastTelemetryEmitNanos >= TELEMETRY_INTERVAL_NANOS) {
      lastTelemetryEmitNanos = frameTimeNanos
      energyTracker.publish()
      publishTelemetryNow()
    }

    return acceptedCalls
  }

  fun stepExplicit(dt: Double): Boolean {
    if (!engine.step(dt)) {
      numericalWarning =
        "Step Δt=$dt s rejected (exceeds C ≤ $MAX_COURANT_NUMBER / 256-substep limit or invalid value). State preserved."
      playbackState = ShmPlaybackState.PAUSED
      lastFrameNanos = -1L
      accumulatorSeconds = 0.0
      publishTelemetryNow()
      bumpCanvas()
      return false
    }
    numericalWarning = null
    refreshRenderBuffers()
    energyTracker.onAcceptedState(
      displacement = renderDisplacementBuffer,
      copyVelocityInto = { engine.copyVelocityInto(it) },
      timeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
      emitUiState = true,
    )
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  fun publishTelemetryNow() {
    _uiState.update { buildUiState() }
  }

  private fun bumpCanvas() {
    canvasTick.longValue = canvasTick.longValue + 1L
  }

  private fun refreshRenderBuffers() {
    engine.copyDisplacementInto(renderDisplacementBuffer)
  }

  private fun refreshEnvelopeBuffer() {
    val norm = WaveStandingModes.normalizedModeShapeCopy(engine.parameters, selectedModeNumber)
    val peakAmp = if (modeSpec.classification == WaveModeClassification.RIGID_TRANSLATION ||
      modeSpec.discreteAngularFrequencyRadS == 0.0
    ) {
      abs(displacementAmplitudeM)
    } else {
      val vTerm = initialModalVelocityMps / modeSpec.discreteAngularFrequencyRadS
      sqrt(displacementAmplitudeM * displacementAmplitudeM + vTerm * vTerm)
    }
    for (i in renderEnvelopeBuffer.indices) {
      renderEnvelopeBuffer[i] = abs(norm[i]) * peakAmp
    }
  }

  private fun currentMaxAbsDisplacement(): Double {
    var m = 0.0
    for (i in renderDisplacementBuffer.indices) {
      val v = abs(renderDisplacementBuffer[i])
      if (v.isFinite() && v > m) m = v
    }
    return m
  }

  private fun buildUiState(): WaveStandingUiState {
    val p = engine.parameters
    val e = engine.energy()
    val range = p.validModeRange()
    val isZeroMode = modeSpec.classification == WaveModeClassification.RIGID_TRANSLATION
    val analyticalQ = if (isZeroMode || modeSpec.discreteAngularFrequencyRadS == 0.0) {
      displacementAmplitudeM + initialModalVelocityMps * engine.simulationTime
    } else {
      val w = modeSpec.discreteAngularFrequencyRadS
      displacementAmplitudeM * kotlin.math.cos(w * engine.simulationTime) +
        (initialModalVelocityMps / w) * kotlin.math.sin(w * engine.simulationTime)
    }
    val selectedEntry = latestAnalysis?.takeIf { !isAnalysisOutdated }?.entryForMode(selectedModeNumber)
    val selectedEnergy = selectedEntry?.modalEnergyJoules ?: e.totalEnergy

    val envPeak = renderEnvelopeBuffer.maxOrNull() ?: abs(displacementAmplitudeM)
    val halfScale = if (autoVisualScale) {
      max(1e-3, max(envPeak, currentMaxAbsDisplacement()) * 1.25)
    } else {
      WaveControlRanges.REFERENCE_HALF_HEIGHT_METERS / visualGain
    }
    val effectiveGain = WaveControlRanges.REFERENCE_HALF_HEIGHT_METERS / halfScale

    return WaveStandingUiState(
      lengthMeters = p.lengthMeters,
      tensionNewtons = p.tensionNewtons,
      linearDensityKgPerM = p.linearDensityKgPerM,
      gridPointCount = p.gridPointCount,
      boundaryConditions = p.boundaryConditions,
      validModeRange = range,
      totalAvailableModes = WaveStandingModes.modeCount(p),
      dx = p.dx,
      waveSpeed = p.waveSpeed,
      selectedModeNumber = selectedModeNumber,
      displacementAmplitudeMeters = displacementAmplitudeM,
      initialModalVelocityMetersPerSec = initialModalVelocityMps,
      modeSpec = modeSpec,
      analyticalCoordinateAtTime = analyticalQ,
      spectrumSpecs = spectrumSpecs,
      latestAnalysis = latestAnalysis,
      isAnalysisOutdated = isAnalysisOutdated,
      selectedModeEnergyJoules = selectedEnergy,
      visualGain = visualGain,
      autoVisualScale = autoVisualScale,
      effectiveHalfScaleMeters = halfScale,
      effectiveGainFactor = effectiveGain,
      playbackState = playbackState,
      simulationTime = engine.simulationTime,
      stepCount = engine.stepCount,
      lastCourantNumber = engine.lastCourantNumber,
      lastSubsteps = engine.lastSubsteps,
      maxAbsDisplacement = currentMaxAbsDisplacement(),
      energy = e,
      initialTotalEnergy = engine.initialTotalEnergy,
      isFrameLoopActive = isFrameLoopActive,
      errorMessage = errorMessage,
      numericalWarning = numericalWarning,
    )
  }

  companion object {
    private const val MAX_FRAME_DT_SECONDS = 0.05
    private const val MAX_BACKLOG_SECONDS = 0.05
    private const val MAX_ENGINE_CALLS_PER_FRAME = 8
    private const val MAX_SUBSTEPS_PER_CHUNK = 16
    private const val TELEMETRY_INTERVAL_NANOS = 83_000_000L
    private const val ACCUMULATOR_EPS = 1e-12

    private fun buildSpectrumSpecs(parameters: WaveStringParameters): List<WaveStandingModeSpec> {
      val range = parameters.validModeRange()
      val end = min(range.last, range.first + WaveStandingControlRanges.MAX_UI_SPECTRUM_MODES - 1)
      val list = ArrayList<WaveStandingModeSpec>(end - range.first + 1)
      for (p in range.first..end) {
        list.add(WaveStandingModes.describeMode(parameters, p))
      }
      return list
    }
  }
}

/** ViewModel wrapper keeping [WaveStandingModesController] alive across configuration changes. */
class WaveStandingModesViewModel : ViewModel() {
  val controller: WaveStandingModesController = WaveStandingModesController()
}
