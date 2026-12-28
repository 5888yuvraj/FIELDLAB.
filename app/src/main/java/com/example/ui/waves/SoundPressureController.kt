package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.SoundPressureAnalysis
import com.example.physics.waves.SoundPressureEngine
import com.example.physics.waves.SoundPressureMedium
import com.example.physics.waves.SoundPressureParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SoundPressurePreset(val label: String, val splDb: Double) {
  QUIET("Quiet 40 dB", 40.0),
  SPEECH("Speech 65 dB", 65.0),
  TRAFFIC("Traffic 85 dB", 85.0),
  LOUD("Peak 120 dB", 120.0),
}

data class SoundPressureUiState(
  val playbackState: ShmPlaybackState,
  val params: SoundPressureParameters,
  val analysis: SoundPressureAnalysis,
  val isEquationsExpanded: Boolean,
)

class SoundPressureController(
  initialParameters: SoundPressureParameters = SoundPressureParameters(),
) {
  val engine = SoundPressureEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<SoundPressureUiState> = _uiState.asStateFlow()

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
    engine.resetPhase()
    bumpCanvas()
    publish()
  }

  fun setMedium(medium: SoundPressureMedium) {
    engine.updateParameters(engine.parameters.copy(medium = medium))
    bumpCanvas()
    publish()
  }

  fun setSplDb(splDb: Double) {
    engine.updateParameters(engine.parameters.copy(splDb = splDb.coerceIn(20.0, 140.0)))
    bumpCanvas()
    publish()
  }

  fun setFrequencyHz(freqHz: Double) {
    engine.updateParameters(engine.parameters.copy(frequencyHz = freqHz.coerceIn(100.0, 2000.0)))
    bumpCanvas()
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
    engine.advanceBy(dt)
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

  private fun buildUiState(): SoundPressureUiState = SoundPressureUiState(
    playbackState = playbackState,
    params = engine.parameters,
    analysis = engine.analyze(),
    isEquationsExpanded = isEquationsExpanded,
  )

  private companion object {
    const val NO_FRAME_TIME = -1L
    const val MAX_DT_SECONDS = 0.05
    const val TELEMETRY_INTERVAL_NANOS = 80_000_000L
  }
}

class SoundPressureViewModel : ViewModel() {
  val controller = SoundPressureController()
}
