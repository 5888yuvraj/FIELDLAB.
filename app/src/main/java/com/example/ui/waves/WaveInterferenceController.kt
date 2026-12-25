package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.wavepropagation.MAX_COURANT_NUMBER
import com.example.physics.wavepropagation.TravelingGaussianPulse
import com.example.physics.wavepropagation.WaveBoundaryConditions
import com.example.physics.wavepropagation.WaveEndCondition
import com.example.physics.wavepropagation.WaveEnergy
import com.example.physics.wavepropagation.WaveInterferenceEngine
import com.example.physics.wavepropagation.WaveInterferencePreset
import com.example.physics.wavepropagation.WaveInterferencePresets
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.physics.wavepropagation.WaveStringParameters
import com.example.physics.wavepropagation.WaveSuperposition
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** UI-level pulse configuration retaining normalized center fraction across length edits. */
data class WavePulseUiConfig(
  val signedAmplitudeMeters: Double,
  val centerFraction: Double,
  val widthMeters: Double,
  val direction: WavePropagationDirection,
) {
  fun toTravelingPulse(lengthMeters: Double): TravelingGaussianPulse =
    TravelingGaussianPulse(
      amplitudeMeters = signedAmplitudeMeters,
      centerMeters = lengthMeters * centerFraction,
      widthMeters = widthMeters,
      direction = direction,
    )
}

/** Validated UI control ranges for Stage 6O interference experiments. */
object WaveInterferenceControlRanges {
  const val MIN_SIGNED_AMPLITUDE_M = -0.12
  const val MAX_SIGNED_AMPLITUDE_M = 0.12
  const val MIN_CENTER_FRACTION = 0.10
  const val MAX_CENTER_FRACTION = 0.90
  const val MIN_WIDTH_M = 0.04
  const val MAX_WIDTH_M = 0.35
  const val DEFAULT_VISUAL_GAIN = 6.0
}

/**
 * Fixed-capacity primitive ring buffer storing resultant `(t, minU, maxU)` extrema samples with
 * bounded memory and zero per-frame heap allocations.
 */
class WaveExtremaHistoryBuffer(
  val capacity: Int = DEFAULT_CAPACITY,
) {
  init {
    require(capacity >= 2) { "capacity must be >= 2, got $capacity" }
  }

  private val times = DoubleArray(capacity)
  private val mins = DoubleArray(capacity)
  private val maxs = DoubleArray(capacity)
  private var head: Int = 0

  var size: Int = 0
    private set

  fun clear() {
    head = 0
    size = 0
  }

  fun append(timeSeconds: Double, minMeters: Double, maxMeters: Double) {
    if (!timeSeconds.isFinite() || !minMeters.isFinite() || !maxMeters.isFinite()) return
    val idx = if (size < capacity) {
      val i = (head + size) % capacity
      size++
      i
    } else {
      val i = head
      head = (head + 1) % capacity
      i
    }
    times[idx] = timeSeconds
    mins[idx] = minMeters
    maxs[idx] = maxMeters
  }

  fun timeAt(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return times[(head + index) % capacity]
  }

  fun minAt(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return mins[(head + index) % capacity]
  }

  fun maxAt(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return maxs[(head + index) % capacity]
  }

  companion object {
    const val DEFAULT_CAPACITY = 480
  }
}

/** Immutable UI telemetry snapshot for Stage 6O Wave Superposition & Interference. */
data class WaveInterferenceUiState(
  val lengthMeters: Double,
  val tensionNewtons: Double,
  val linearDensityKgPerM: Double,
  val gridPointCount: Int,
  val boundaryConditions: WaveBoundaryConditions,
  val dx: Double,
  val waveSpeed: Double,
  val preset: WaveInterferencePreset,
  val pulses: List<WavePulseUiConfig>,
  val componentCount: Int,
  val visualGain: Double,
  val autoVisualScale: Boolean,
  val effectiveHalfScaleMeters: Double,
  val effectiveGainFactor: Double,
  val playbackState: ShmPlaybackState,
  val simulationTime: Double,
  val stepCount: Long,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val resultantMinMeters: Double,
  val resultantMaxMeters: Double,
  val peakAbsResultantMeters: Double,
  val resultantEnergy: WaveEnergy,
  val initialResultantTotalEnergy: Double,
  val sumOfComponentEnergies: Double,
  val energyDrift: Double,
  val relativeEnergyDrift: Double,
  val extremaSampleCount: Int,
  val isFrameLoopActive: Boolean,
  val errorMessage: String?,
  val numericalWarning: String?,
)

/**
 * Lifecycle-safe UI controller coordinating Stage 6O [WaveInterferenceEngine], preallocated
 * component & resultant render buffers, bounded extrema history, and visual-only gain scaling.
 */
class WaveInterferenceController(
  initialParameters: WaveStringParameters = WaveStringParameters(
    lengthMeters = WaveControlRanges.DEFAULT_LENGTH_M,
    tensionNewtons = WaveControlRanges.DEFAULT_TENSION_N,
    linearDensityKgPerM = WaveControlRanges.DEFAULT_DENSITY_KG_PER_M,
    gridPointCount = WaveControlRanges.DEFAULT_GRID_POINTS,
  ),
  initialPreset: WaveInterferencePreset = WaveInterferencePreset.CONSTRUCTIVE,
  extremaHistoryCapacity: Int = WaveExtremaHistoryBuffer.DEFAULT_CAPACITY,
) {
  private var preset: WaveInterferencePreset = initialPreset
  private var pulseConfigs: List<WavePulseUiConfig> =
    toUiConfigs(WaveInterferencePresets.pulsesFor(initialPreset, initialParameters), initialParameters.lengthMeters)

  private var visualGain: Double = WaveInterferenceControlRanges.DEFAULT_VISUAL_GAIN
  private var autoVisualScale: Boolean = false

  /** Active pure Kotlin Stage 6O coordinating engine. */
  var engine: WaveInterferenceEngine = buildEngine(initialParameters, pulseConfigs)
    private set

  /** Preallocated displacement buffer for the resultant string profile. */
  var renderResultantBuffer: DoubleArray = DoubleArray(engine.gridPointCount)
    private set

  /** Preallocated displacement buffers for each independent component engine. */
  var renderComponentBuffers: Array<DoubleArray> =
    Array(engine.componentCount) { DoubleArray(engine.gridPointCount) }
    private set

  /** Bounded ring buffer storing resultant `(t, minU, maxU)` overlap measurements. */
  val extremaHistory: WaveExtremaHistoryBuffer = WaveExtremaHistoryBuffer(extremaHistoryCapacity)

  /** Observed strictly inside Compose `Canvas` draw scopes to avoid full-screen recomposition. */
  val canvasTick: MutableLongState = mutableLongStateOf(0L)

  /** Stage 6Q energy/power tracker analyzing the **resultant** field (never summing components). */
  val energyTracker: WaveEnergyAnalysisTracker

  private var observedPeakAbs: Double = 0.0
  private var currentMinMeters: Double = 0.0
  private var currentMaxMeters: Double = 0.0
  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var isFrameLoopActive: Boolean = false
  private var errorMessage: String? = null
  private var numericalWarning: String? = null
  private var lastFrameNanos: Long = -1L
  private var lastTelemetryEmitNanos: Long = -1L
  private var accumulatorSeconds: Double = 0.0
  private var lastSampledTime: Double = -1.0

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<WaveInterferenceUiState> = _uiState.asStateFlow()

  init {
    refreshBuffersAndExtrema(resetPeak = true)
    energyTracker = WaveEnergyAnalysisTracker(
      initialParameters = engine.parameters,
      initialDisplacement = renderResultantBuffer,
      initialVelocity = engine.resultantVelocityCopy(),
      initialTimeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialResultantTotalEnergy,
    )
    recordInitialExtremaSample()
    publishTelemetryNow()
  }

  /** Moves the Stage 6Q power-flow probe by normalized position fraction in `[0, 1]`. */
  fun setEnergyProbeNormalizedPosition(fraction: Double): Boolean {
    val v = energyTracker.copyVelocityScratch { engine.copyResultantVelocityInto(it) }
    val ok = energyTracker.setProbeNormalizedPosition(
      fraction = fraction,
      currentDisplacement = renderResultantBuffer,
      currentVelocity = v,
      currentTimeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialResultantTotalEnergy,
    )
    if (ok) bumpCanvas()
    return ok
  }

  /** Moves the Stage 6Q power-flow probe to exact cell/link [index] (`0..N-2`). */
  fun setEnergyProbeLinkIndex(index: Int): Boolean {
    val v = energyTracker.copyVelocityScratch { engine.copyResultantVelocityInto(it) }
    val ok = energyTracker.setProbeLinkIndex(
      index = index,
      currentDisplacement = renderResultantBuffer,
      currentVelocity = v,
      currentTimeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialResultantTotalEnergy,
    )
    if (ok) bumpCanvas()
    return ok
  }

  /** Copies current resultant and component displacements into preallocated render buffers. */
  fun syncRenderBuffers() {
    engine.copyResultantDisplacementInto(renderResultantBuffer)
    for (j in 0 until engine.componentCount) {
      engine.copyComponentDisplacementInto(j, renderComponentBuffers[j])
    }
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

  /** Loads one of the built-in interference presets while keeping active string & boundary settings. */
  fun selectPreset(nextPreset: WaveInterferencePreset): Boolean {
    if (nextPreset == WaveInterferencePreset.CUSTOM) {
      preset = WaveInterferencePreset.CUSTOM
      errorMessage = null
      publishTelemetryNow()
      return true
    }
    val nextConfigs = toUiConfigs(
      WaveInterferencePresets.pulsesFor(nextPreset, engine.parameters),
      engine.parameters.lengthMeters,
    )
    return rebuildExperiment(
      nextParameters = engine.parameters,
      nextPreset = nextPreset,
      nextPulses = nextConfigs,
    )
  }

  /** Sets the number of active pulses (`2..4`) for custom superposition experiments. */
  fun setComponentCount(count: Int): Boolean {
    if (count !in WaveSuperposition.MIN_COMPONENTS..WaveSuperposition.MAX_COMPONENTS) {
      errorMessage = "Component count must be in ${WaveSuperposition.MIN_COMPONENTS}..${WaveSuperposition.MAX_COMPONENTS}."
      publishTelemetryNow()
      return false
    }
    if (count == pulseConfigs.size) {
      preset = WaveInterferencePreset.CUSTOM
      publishTelemetryNow()
      return true
    }
    val nextPulses = pulseConfigs.toMutableList()
    val defaultWidth = maxOf(0.05 * engine.parameters.lengthMeters, 1.5 * engine.parameters.dx)
    val templateCenters = listOf(0.22, 0.78, 0.42, 0.58)
    val templateDirs = listOf(
      WavePropagationDirection.RIGHT,
      WavePropagationDirection.LEFT,
      WavePropagationDirection.RIGHT,
      WavePropagationDirection.LEFT,
    )
    val templateAmps = listOf(0.04, 0.04, -0.03, 0.03)
    while (nextPulses.size < count) {
      val idx = nextPulses.size
      nextPulses.add(
        WavePulseUiConfig(
          signedAmplitudeMeters = templateAmps[idx],
          centerFraction = templateCenters[idx],
          widthMeters = defaultWidth.coerceIn(
            WaveInterferenceControlRanges.MIN_WIDTH_M,
            WaveInterferenceControlRanges.MAX_WIDTH_M,
          ),
          direction = templateDirs[idx],
        ),
      )
    }
    while (nextPulses.size > count) {
      nextPulses.removeAt(nextPulses.lastIndex)
    }
    return rebuildExperiment(
      nextParameters = engine.parameters,
      nextPreset = WaveInterferencePreset.CUSTOM,
      nextPulses = nextPulses,
    )
  }

  /** Updates a single pulse configuration and rebuilds the complete synchronized superposition. */
  fun updatePulse(
    index: Int,
    signedAmplitudeMeters: Double? = null,
    centerFraction: Double? = null,
    widthMeters: Double? = null,
    direction: WavePropagationDirection? = null,
  ): Boolean {
    if (index !in pulseConfigs.indices) {
      errorMessage = "Pulse index $index out of range."
      publishTelemetryNow()
      return false
    }
    val cur = pulseConfigs[index]
    val updated = cur.copy(
      signedAmplitudeMeters = signedAmplitudeMeters ?: cur.signedAmplitudeMeters,
      centerFraction = centerFraction ?: cur.centerFraction,
      widthMeters = widthMeters ?: cur.widthMeters,
      direction = direction ?: cur.direction,
    )
    val nextPulses = pulseConfigs.toMutableList().apply { set(index, updated) }
    return rebuildExperiment(
      nextParameters = engine.parameters,
      nextPreset = WaveInterferencePreset.CUSTOM,
      nextPulses = nextPulses,
    )
  }

  fun setLeftEndCondition(left: WaveEndCondition): Boolean =
    setBoundaryConditions(engine.boundaryConditions.copy(left = left))

  fun setRightEndCondition(right: WaveEndCondition): Boolean =
    setBoundaryConditions(engine.boundaryConditions.copy(right = right))

  fun setBoundaryConditions(nextBoundary: WaveBoundaryConditions): Boolean {
    if (nextBoundary == engine.boundaryConditions) return true
    val nextParams = try {
      engine.parameters.copy(boundaryConditions = nextBoundary)
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid boundary conditions."
      publishTelemetryNow()
      return false
    }
    return rebuildExperiment(
      nextParameters = nextParams,
      nextPreset = preset,
      nextPulses = pulseConfigs,
    )
  }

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

    val adjustedPulses = if (preset == WaveInterferencePreset.CUSTOM) {
      pulseConfigs
    } else {
      toUiConfigs(WaveInterferencePresets.pulsesFor(preset, nextParams), nextParams.lengthMeters)
    }

    return rebuildExperiment(
      nextParameters = nextParams,
      nextPreset = preset,
      nextPulses = adjustedPulses,
    )
  }

  private fun rebuildExperiment(
    nextParameters: WaveStringParameters,
    nextPreset: WaveInterferencePreset,
    nextPulses: List<WavePulseUiConfig>,
  ): Boolean {
    val nextEngine = try {
      buildEngine(nextParameters, nextPulses)
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid superposition configuration."
      publishTelemetryNow()
      return false
    }

    preset = nextPreset
    pulseConfigs = nextPulses.toList()
    engine = nextEngine

    if (renderResultantBuffer.size != nextEngine.gridPointCount) {
      renderResultantBuffer = DoubleArray(nextEngine.gridPointCount)
    }
    if (renderComponentBuffers.size != nextEngine.componentCount ||
      renderComponentBuffers.any { it.size != nextEngine.gridPointCount }
    ) {
      renderComponentBuffers = Array(nextEngine.componentCount) { DoubleArray(nextEngine.gridPointCount) }
    }

    errorMessage = null
    numericalWarning = null
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    refreshBuffersAndExtrema(resetPeak = true)
    energyTracker.onParametersOrReset(
      newParameters = engine.parameters,
      displacement = renderResultantBuffer,
      velocity = engine.resultantVelocityCopy(),
      timeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialResultantTotalEnergy,
    )
    recordInitialExtremaSample()
    publishTelemetryNow()
    bumpCanvas()
    return true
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
    refreshBuffersAndExtrema(resetPeak = true)
    val vReset = energyTracker.copyVelocityScratch { engine.copyResultantVelocityInto(it) }
    energyTracker.onParametersOrReset(
      newParameters = engine.parameters,
      displacement = renderResultantBuffer,
      velocity = vReset,
      timeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialResultantTotalEnergy,
    )
    recordInitialExtremaSample()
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

  /**
   * Advances all component simulations and the resultant simulation synchronously using bounded
   * frame-time chunking matching Stage 6M.
   */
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
        pauseOnNumericalRejection(
          engine.lastWarningMessage ?: "Group wave step rejected (C ≤ $MAX_COURANT_NUMBER / 256-substep limit).",
        )
        return acceptedCalls
      }
      accumulatorSeconds = max(0.0, accumulatorSeconds - stepDt)
      acceptedCalls++
    }

    if (acceptedCalls > 0) {
      if (accumulatorSeconds > MAX_BACKLOG_SECONDS) {
        accumulatorSeconds = 0.0
      }
      refreshBuffersAndExtrema(resetPeak = false)
      energyTracker.onAcceptedState(
        displacement = renderResultantBuffer,
        copyVelocityInto = { engine.copyResultantVelocityInto(it) },
        timeSeconds = engine.simulationTime,
        initialTotalEnergyJoules = engine.initialResultantTotalEnergy,
        emitUiState = false,
      )
      if (engine.simulationTime - lastSampledTime >= WaveController.SAMPLE_INTERVAL_SECONDS - ACCUMULATOR_EPS) {
        extremaHistory.append(engine.simulationTime, currentMinMeters, currentMaxMeters)
        lastSampledTime = engine.simulationTime
      }
      bumpCanvas()
    }

    if (lastTelemetryEmitNanos < 0L || frameTimeNanos - lastTelemetryEmitNanos >= TELEMETRY_INTERVAL_NANOS) {
      lastTelemetryEmitNanos = frameTimeNanos
      energyTracker.publish()
      publishTelemetryNow()
    }

    return acceptedCalls
  }

  /**
   * Executes an explicit single-call synchronized group step without chunking so callers and tests
   * can verify CFL / group rejection pauses the entire experiment cleanly.
   */
  fun stepExplicit(dt: Double): Boolean {
    val accepted = engine.step(dt)
    if (!accepted) {
      pauseOnNumericalRejection(
        engine.lastWarningMessage ?: "Step Δt=$dt s rejected for interference group.",
      )
      return false
    }
    numericalWarning = null
    refreshBuffersAndExtrema(resetPeak = false)
    energyTracker.onAcceptedState(
      displacement = renderResultantBuffer,
      copyVelocityInto = { engine.copyResultantVelocityInto(it) },
      timeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialResultantTotalEnergy,
      emitUiState = true,
    )
    extremaHistory.append(engine.simulationTime, currentMinMeters, currentMaxMeters)
    lastSampledTime = engine.simulationTime
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  fun publishTelemetryNow() {
    _uiState.update { buildUiState() }
  }

  private fun pauseOnNumericalRejection(message: String) {
    numericalWarning = message
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    refreshBuffersAndExtrema(resetPeak = engine.lastGroupResetOccurred)
    if (engine.lastGroupResetOccurred) {
      val vReset = energyTracker.copyVelocityScratch { engine.copyResultantVelocityInto(it) }
      energyTracker.onParametersOrReset(
        newParameters = engine.parameters,
        displacement = renderResultantBuffer,
        velocity = vReset,
        timeSeconds = engine.simulationTime,
        initialTotalEnergyJoules = engine.initialResultantTotalEnergy,
      )
      recordInitialExtremaSample()
    }
    publishTelemetryNow()
    bumpCanvas()
  }

  private fun refreshBuffersAndExtrema(resetPeak: Boolean) {
    syncRenderBuffers()
    val extrema = engine.resultantExtrema()
    currentMinMeters = extrema.minMeters
    currentMaxMeters = extrema.maxMeters
    val instMaxAbs = max(abs(currentMinMeters), abs(currentMaxMeters))
    observedPeakAbs = if (resetPeak) instMaxAbs else max(observedPeakAbs, instMaxAbs)
  }

  private fun recordInitialExtremaSample() {
    extremaHistory.clear()
    extremaHistory.append(engine.simulationTime, currentMinMeters, currentMaxMeters)
    lastSampledTime = engine.simulationTime
  }

  private fun bumpCanvas() {
    canvasTick.longValue = canvasTick.longValue + 1L
  }

  private fun buildUiState(): WaveInterferenceUiState {
    val p = engine.parameters
    val resE = engine.resultantEnergy()
    var compESum = 0.0
    for (j in 0 until engine.componentCount) {
      compESum += engine.componentEnergy(j).totalEnergy
    }
    val e0 = engine.initialResultantTotalEnergy
    val drift = resE.totalEnergy - e0
    val relDrift = if (e0 > 0.0) drift / e0 else 0.0

    val halfScale = if (autoVisualScale) {
      val sumAmp = pulseConfigs.sumOf { abs(it.signedAmplitudeMeters) }
      val ref = max(observedPeakAbs, sumAmp)
      max(1e-3, ref * 1.25)
    } else {
      WaveControlRanges.REFERENCE_HALF_HEIGHT_METERS / visualGain
    }
    val effectiveGain = WaveControlRanges.REFERENCE_HALF_HEIGHT_METERS / halfScale

    return WaveInterferenceUiState(
      lengthMeters = p.lengthMeters,
      tensionNewtons = p.tensionNewtons,
      linearDensityKgPerM = p.linearDensityKgPerM,
      gridPointCount = p.gridPointCount,
      boundaryConditions = p.boundaryConditions,
      dx = p.dx,
      waveSpeed = p.waveSpeed,
      preset = preset,
      pulses = pulseConfigs,
      componentCount = engine.componentCount,
      visualGain = visualGain,
      autoVisualScale = autoVisualScale,
      effectiveHalfScaleMeters = halfScale,
      effectiveGainFactor = effectiveGain,
      playbackState = playbackState,
      simulationTime = engine.simulationTime,
      stepCount = engine.stepCount,
      lastCourantNumber = engine.lastCourantNumber,
      lastSubsteps = engine.lastSubsteps,
      resultantMinMeters = currentMinMeters,
      resultantMaxMeters = currentMaxMeters,
      peakAbsResultantMeters = observedPeakAbs,
      resultantEnergy = resE,
      initialResultantTotalEnergy = e0,
      sumOfComponentEnergies = compESum,
      energyDrift = drift,
      relativeEnergyDrift = relDrift,
      extremaSampleCount = extremaHistory.size,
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

    private fun toUiConfigs(
      pulses: List<TravelingGaussianPulse>,
      lengthMeters: Double,
    ): List<WavePulseUiConfig> = pulses.map { pulse ->
      WavePulseUiConfig(
        signedAmplitudeMeters = pulse.amplitudeMeters,
        centerFraction = (pulse.centerMeters / lengthMeters).coerceIn(
          WaveInterferenceControlRanges.MIN_CENTER_FRACTION,
          WaveInterferenceControlRanges.MAX_CENTER_FRACTION,
        ),
        widthMeters = pulse.widthMeters,
        direction = pulse.direction,
      )
    }

    private fun buildEngine(
      parameters: WaveStringParameters,
      pulseConfigs: List<WavePulseUiConfig>,
    ): WaveInterferenceEngine {
      val travelingPulses = pulseConfigs.map { it.toTravelingPulse(parameters.lengthMeters) }
      return WaveInterferenceEngine.fromPulses(parameters, travelingPulses)
    }
  }
}

/** ViewModel wrapper keeping [WaveInterferenceController] alive across configuration changes. */
class WaveInterferenceViewModel : ViewModel() {
  val controller: WaveInterferenceController = WaveInterferenceController()
}
