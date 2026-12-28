package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.DopplerAnalysis
import com.example.physics.waves.DopplerEffectEngine
import com.example.physics.waves.DopplerMotionMode
import com.example.physics.waves.DopplerParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DopplerUiState(
  val playbackState: ShmPlaybackState,
  val params: DopplerParameters,
  val analysis: DopplerAnalysis,
  val isEquationsExpanded: Boolean,
)

class DopplerEffectController(
  initialParameters: DopplerParameters = DopplerParameters(),
) {
  val engine = DopplerEffectEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<DopplerUiState> = _uiState.asStateFlow()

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

  fun setMotionMode(mode: DopplerMotionMode) {
    engine.updateParameters(engine.parameters.copy(motionMode = mode))
    bumpCanvas()
    publish()
  }

  fun setSourceSpeedMps(speed: Double) {
    engine.updateParameters(engine.parameters.copy(sourceSpeedMps = speed.coerceIn(0.0, 280.0)))
    bumpCanvas()
    publish()
  }

  fun setObserverSpeedMps(speed: Double) {
    engine.updateParameters(engine.parameters.copy(observerSpeedMps = speed.coerceIn(0.0, 180.0)))
    bumpCanvas()
    publish()
  }

  fun setAngleDeg(angleDeg: Double) {
    engine.updateParameters(engine.parameters.copy(lineOfSightAngleDeg = angleDeg.coerceIn(0.0, 180.0)))
    bumpCanvas()
    publish()
  }

  fun setSourceFrequencyHz(freqHz: Double) {
    engine.updateParameters(engine.parameters.copy(sourceFrequencyHz = freqHz.coerceIn(150.0, 1200.0)))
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
    engine.advanceBy(dt * 0.9)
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

  private fun buildUiState(): DopplerUiState = DopplerUiState(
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

class DopplerEffectViewModel : ViewModel() {
  val controller = DopplerEffectController()
}
