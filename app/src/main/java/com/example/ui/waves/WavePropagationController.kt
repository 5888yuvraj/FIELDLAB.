package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.physics.waves.WaveParticleState
import com.example.physics.waves.WavePhaseComparison
import com.example.physics.waves.WavePropagationEngine
import com.example.physics.waves.WavePropagationParameters
import com.example.physics.waves.WaveTemporalSample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI

/** Six representative presets for W21 Wave Motion and Wave Propagation. */
enum class WavePropagationPreset(val testTag: String) {
  LONG_WAVELENGTH("w21_preset_long_lambda"),
  SHORT_WAVELENGTH("w21_preset_short_lambda"),
  LOW_FREQUENCY("w21_preset_low_freq"),
  HIGH_FREQUENCY("w21_preset_high_freq"),
  POSITIVE_DIRECTION("w21_preset_right"),
  NEGATIVE_DIRECTION("w21_preset_left"),
}

/** Validated SI ranges for W21 controls. */
object WavePropagationControlRanges {
  const val MEDIUM_START_M = 0.0
  const val MEDIUM_END_M = 8.0
  const val MIN_AMPLITUDE_M = 0.1
  const val MAX_AMPLITUDE_M = 1.2
  const val MIN_WAVELENGTH_M = 1.0
  const val MAX_WAVELENGTH_M = 8.0
  const val MIN_FREQUENCY_HZ = 0.1
  const val MAX_FREQUENCY_HZ = 2.0
  const val MIN_PHASE_DEG = -180.0
  const val MAX_PHASE_DEG = 180.0
}

/** Immutable UI state for W21 Wave Motion and Wave Propagation. */
data class WavePropagationUiState(
  val playbackState: ShmPlaybackState,
  val amplitudeM: Double,
  val wavelengthM: Double,
  val frequencyHz: Double,
  val initialPhaseDeg: Double,
  val direction: WavePropagationDirection,
  val selectedXM: Double,
  val comparisonXM: Double,
  val showPhaseComparison: Boolean,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val timeSeconds: Double,
  val temporalWindowEndSeconds: Double,
  val particleState: WaveParticleState,
  val comparisonState: WaveParticleState,
  val phaseComparison: WavePhaseComparison,
  val particleHistory: List<WaveTemporalSample>,
  val comparisonHistory: List<WaveTemporalSample>,
  val waveNumberRadPerM: Double,
  val angularFrequencyRadPerS: Double,
  val periodSeconds: Double,
  val waveSpeedMPerS: Double,
  val maxParticleSpeedMPerS: Double,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing deterministic fixed-step playback, precomputed particle
 * time histories, and throttled telemetry for [WavePropagationEngine].
 */
class WavePropagationController(
  initialParameters: WavePropagationParameters = WavePropagationParameters.positiveDirection(),
) {
  val engine: WavePropagationEngine = WavePropagationEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var selectedXM: Double = 2.4
  private var comparisonXM: Double = 4.4
  private var showPhaseComparison: Boolean = true
  private var playbackSpeed: Double = 1.0
  private var isEquationsExpanded: Boolean = false

  private var temporalWindowEndSeconds: Double = computeTemporalWindow(engine.parameters)
  private var particleHistory: List<WaveTemporalSample> =
    engine.sampleParticleHistory(selectedXM, 0.0, temporalWindowEndSeconds, HISTORY_SAMPLES)
  private var comparisonHistory: List<WaveTemporalSample> =
    engine.sampleParticleHistory(comparisonXM, 0.0, temporalWindowEndSeconds, HISTORY_SAMPLES)

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<WavePropagationUiState> = _uiState.asStateFlow()

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(errorMessage = null)
  }

  fun pause() {
    if (playbackState != ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(errorMessage = null)
  }

  fun resume() {
    if (playbackState != ShmPlaybackState.PAUSED) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(errorMessage = null)
  }

  fun reset() {
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    engine.reset()
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyPreset(preset: WavePropagationPreset) {
    val next = when (preset) {
      WavePropagationPreset.LONG_WAVELENGTH -> WavePropagationParameters.longWavelength()
      WavePropagationPreset.SHORT_WAVELENGTH -> WavePropagationParameters.shortWavelength()
      WavePropagationPreset.LOW_FREQUENCY -> WavePropagationParameters.lowFrequency()
      WavePropagationPreset.HIGH_FREQUENCY -> WavePropagationParameters.highFrequency()
      WavePropagationPreset.POSITIVE_DIRECTION -> WavePropagationParameters.positiveDirection()
      WavePropagationPreset.NEGATIVE_DIRECTION -> WavePropagationParameters.negativeDirection()
    }
    configureParameters(next)
  }

  fun applyParameters(
    amplitudeM: Double = engine.parameters.amplitudeM,
    wavelengthM: Double = engine.parameters.wavelengthM,
    frequencyHz: Double = engine.parameters.frequencyHz,
    initialPhaseDeg: Double = engine.parameters.initialPhaseRad * RAD_TO_DEG,
    direction: WavePropagationDirection = engine.parameters.direction,
  ) {
    val r = WavePropagationControlRanges
    val next = try {
      WavePropagationParameters(
        amplitudeM = amplitudeM.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        wavelengthM = wavelengthM.coerceIn(r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M),
        frequencyHz = frequencyHz.coerceIn(r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ),
        initialPhaseRad = initialPhaseDeg.coerceIn(r.MIN_PHASE_DEG, r.MAX_PHASE_DEG) * DEG_TO_RAD,
        direction = direction,
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid wave parameters")
      return
    }
    configureParameters(next)
  }

  fun setSelectedXM(xM: Double) {
    selectedXM = xM.coerceIn(WavePropagationControlRanges.MEDIUM_START_M, WavePropagationControlRanges.MEDIUM_END_M)
    particleHistory = engine.sampleParticleHistory(selectedXM, 0.0, temporalWindowEndSeconds, HISTORY_SAMPLES)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setComparisonXM(xM: Double) {
    comparisonXM = xM.coerceIn(WavePropagationControlRanges.MEDIUM_START_M, WavePropagationControlRanges.MEDIUM_END_M)
    comparisonHistory = engine.sampleParticleHistory(comparisonXM, 0.0, temporalWindowEndSeconds, HISTORY_SAMPLES)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setShowPhaseComparison(enabled: Boolean) {
    if (showPhaseComparison == enabled) return
    showPhaseComparison = enabled
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setPlaybackSpeed(speed: Double) {
    playbackSpeed = speed.coerceIn(0.25, 3.0)
    _uiState.update { it.copy(playbackSpeed = playbackSpeed) }
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    _uiState.update { it.copy(isEquationsExpanded = isEquationsExpanded) }
  }

  private fun configureParameters(next: WavePropagationParameters) {
    try {
      engine.configure(next)
      temporalWindowEndSeconds = computeTemporalWindow(next)
      particleHistory = engine.sampleParticleHistory(selectedXM, 0.0, temporalWindowEndSeconds, HISTORY_SAMPLES)
      comparisonHistory = engine.sampleParticleHistory(comparisonXM, 0.0, temporalWindowEndSeconds, HISTORY_SAMPLES)
      playbackState = ShmPlaybackState.READY
      lastFrameNanos = NO_FRAME_TIME
      lastTelemetryNanos = NO_FRAME_TIME
      accumulatedSeconds = 0.0
      bumpCanvasTick()
      publishState(errorMessage = null)
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid wave parameters")
    }
  }

  fun onFrameLoopStarted() {
    frameLoopActive = true
    lastFrameNanos = NO_FRAME_TIME
  }

  fun onFrameLoopStopped() {
    frameLoopActive = false
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
  }

  fun onVisibilityLost() {
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    if (playbackState == ShmPlaybackState.RUNNING) {
      playbackState = ShmPlaybackState.PAUSED
      publishState(errorMessage = null)
    }
  }

  fun onAnimationFrame(frameTimeNanos: Long) {
    if (!frameLoopActive || playbackState != ShmPlaybackState.RUNNING) {
      lastFrameNanos = NO_FRAME_TIME
      return
    }
    if (lastFrameNanos == NO_FRAME_TIME) {
      lastFrameNanos = frameTimeNanos
      lastTelemetryNanos = frameTimeNanos
      return
    }
    val deltaNanos = frameTimeNanos - lastFrameNanos
    lastFrameNanos = frameTimeNanos
    if (deltaNanos <= 0L) return

    val frameDt = (deltaNanos / 1_000_000_000.0).coerceAtMost(MAX_FRAME_DT_SECONDS) * playbackSpeed
    accumulatedSeconds += frameDt

    var steps = 0
    var stepped = false
    while (accumulatedSeconds + ACCUMULATOR_EPS >= FIXED_DT && steps < MAX_STEPS_PER_FRAME) {
      if (!engine.step(FIXED_DT)) {
        playbackState = ShmPlaybackState.PAUSED
        accumulatedSeconds = 0.0
        publishState(errorMessage = "Simulation paused: invalid time step")
        return
      }
      if (engine.simulationTimeSeconds >= temporalWindowEndSeconds) {
        engine.reset()
      }
      accumulatedSeconds -= FIXED_DT
      steps++
      stepped = true
    }
    if (accumulatedSeconds < 0.0) accumulatedSeconds = 0.0
    if (!stepped) return

    bumpCanvasTick()
    if (lastTelemetryNanos == NO_FRAME_TIME || frameTimeNanos - lastTelemetryNanos >= TELEMETRY_INTERVAL_NANOS) {
      lastTelemetryNanos = frameTimeNanos
      publishState(errorMessage = null)
    }
  }

  private fun bumpCanvasTick() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publishState(errorMessage: String?) {
    _uiState.value = buildUiState(errorMessage)
  }

  private fun buildUiState(errorMessage: String?): WavePropagationUiState {
    val p = engine.parameters
    val t = engine.simulationTimeSeconds
    return WavePropagationUiState(
      playbackState = playbackState,
      amplitudeM = p.amplitudeM,
      wavelengthM = p.wavelengthM,
      frequencyHz = p.frequencyHz,
      initialPhaseDeg = p.initialPhaseRad * RAD_TO_DEG,
      direction = p.direction,
      selectedXM = selectedXM,
      comparisonXM = comparisonXM,
      showPhaseComparison = showPhaseComparison,
      playbackSpeed = playbackSpeed,
      isEquationsExpanded = isEquationsExpanded,
      timeSeconds = t,
      temporalWindowEndSeconds = temporalWindowEndSeconds,
      particleState = engine.evaluateParticle(selectedXM, t),
      comparisonState = engine.evaluateParticle(comparisonXM, t),
      phaseComparison = engine.comparePhase(selectedXM, comparisonXM),
      particleHistory = particleHistory,
      comparisonHistory = comparisonHistory,
      waveNumberRadPerM = p.waveNumberRadPerM,
      angularFrequencyRadPerS = p.angularFrequencyRadPerS,
      periodSeconds = p.periodSeconds,
      waveSpeedMPerS = p.waveSpeedMPerS,
      maxParticleSpeedMPerS = p.maxParticleSpeedMPerS,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 120.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 10
    private const val HISTORY_SAMPLES: Int = 220
    private const val TELEMETRY_INTERVAL_NANOS: Long = 50_000_000L
    private const val ACCUMULATOR_EPS: Double = 1e-12
    private const val NO_FRAME_TIME: Long = -1L
    private const val DEG_TO_RAD: Double = PI / 180.0
    private const val RAD_TO_DEG: Double = 180.0 / PI

    private fun computeTemporalWindow(p: WavePropagationParameters): Double =
      (2.5 * p.periodSeconds).coerceIn(2.0, 8.0)
  }
}

/** ViewModel wrapper owning [WavePropagationController] across configuration changes. */
class WavePropagationViewModel : ViewModel() {
  val controller: WavePropagationController = WavePropagationController()
}
