package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.NormalModesEngine
import com.example.physics.waves.NormalModesParameters
import com.example.physics.waves.NormalModesSummary
import com.example.physics.waves.StandingBoundaryCondition
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class NormalModesPreset(val label: String, val amplitudes: List<Double>) {
  FUNDAMENTAL("m=1", listOf(0.80, 0.0, 0.0, 0.0, 0.0)),
  SECOND("m=2", listOf(0.0, 0.70, 0.0, 0.0, 0.0)),
  ODD_MIX("Odd Mix", listOf(0.60, 0.0, 0.30, 0.0, 0.15)),
  CHORD_MIX("Chord", listOf(0.50, 0.30, 0.20, 0.12, 0.0)),
}

data class NormalModesUiState(
  val playbackState: ShmPlaybackState,
  val timeSeconds: Double,
  val params: NormalModesParameters,
  val summary: NormalModesSummary,
  val showComponents: Boolean,
  val isEquationsExpanded: Boolean,
)

class NormalModesController(
  initialParameters: NormalModesParameters = NormalModesParameters(),
) {
  val engine = NormalModesEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var showComponents = true
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<NormalModesUiState> = _uiState.asStateFlow()

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    publish()
  }

  fun pause() {
    if (playbackState != ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = NO_FRAME_TIME
    publish()
  }

  fun resume() {
    if (playbackState != ShmPlaybackState.PAUSED) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    publish()
  }

  fun reset() {
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    engine.resetTime()
    bumpCanvas()
    publish()
  }

  fun setBoundary(boundary: StandingBoundaryCondition) {
    engine.updateParameters(engine.parameters.copy(boundary = boundary))
    bumpCanvas()
    publish()
  }

  fun setModeAmplitude(orderIndex: Int, amplitudeMeters: Double) {
    val updated = engine.parameters.modalAmplitudesMeters.toMutableList()
    updated[orderIndex - 1] = amplitudeMeters.coerceIn(0.0, 0.9)
    engine.updateParameters(engine.parameters.copy(modalAmplitudesMeters = updated))
    bumpCanvas()
    publish()
  }

  fun applyPreset(preset: NormalModesPreset) {
    engine.updateParameters(engine.parameters.copy(modalAmplitudesMeters = preset.amplitudes))
    bumpCanvas()
    publish()
  }

  fun toggleShowComponents() {
    showComponents = !showComponents
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  fun onFrameLoopStarted() {
    frameLoopActive = true
    lastFrameNanos = NO_FRAME_TIME
  }

  fun onFrameLoopStopped() {
    frameLoopActive = false
    lastFrameNanos = NO_FRAME_TIME
  }

  fun onVisibilityLost() {
    lastFrameNanos = NO_FRAME_TIME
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
    val rawDt = (frameTimeNanos - lastFrameNanos) / 1_000_000_000.0
    lastFrameNanos = frameTimeNanos
    val dt = rawDt.coerceIn(0.0, MAX_DT_SECONDS)
    if (dt <= 0.0) return
    engine.advanceBy(dt * 0.45)
    bumpCanvas()
    if (frameTimeNanos - lastTelemetryNanos >= TELEMETRY_INTERVAL_NANOS) {
      lastTelemetryNanos = frameTimeNanos
      publish()
    }
  }

  private fun bumpCanvas() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): NormalModesUiState = NormalModesUiState(
    playbackState = playbackState,
    timeSeconds = engine.timeSeconds,
    params = engine.parameters,
    summary = engine.summarize(),
    showComponents = showComponents,
    isEquationsExpanded = isEquationsExpanded,
  )

  private companion object {
    const val NO_FRAME_TIME = -1L
    const val MAX_DT_SECONDS = 0.05
    const val TELEMETRY_INTERVAL_NANOS = 80_000_000L
  }
}

class NormalModesViewModel : ViewModel() {
  val controller = NormalModesController()
}
