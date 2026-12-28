package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.BothMovingDopplerAnalysis
import com.example.physics.waves.BothMovingDopplerEngine
import com.example.physics.waves.BothMovingDopplerParameters
import com.example.physics.waves.RelativeDopplerCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BothMovingDopplerUiState(
  val playbackState: ShmPlaybackState,
  val params: BothMovingDopplerParameters,
  val analysis: BothMovingDopplerAnalysis,
  val isEquationsExpanded: Boolean,
)

class BothMovingDopplerController(
  initialParameters: BothMovingDopplerParameters = BothMovingDopplerParameters(),
) {
  val engine = BothMovingDopplerEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<BothMovingDopplerUiState> = _uiState.asStateFlow()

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

  fun setMotionCase(motionCase: RelativeDopplerCase) {
    engine.updateParameters(engine.parameters.copy(motionCase = motionCase))
    bumpCanvas()
    publish()
  }

  fun setSourceSpeedMps(speed: Double) {
    engine.updateParameters(engine.parameters.copy(sourceSpeedMps = speed.coerceIn(0.0, 260.0)))
    bumpCanvas()
    publish()
  }

  fun setObserverSpeedMps(speed: Double) {
    engine.updateParameters(engine.parameters.copy(observerSpeedMps = speed.coerceIn(0.0, 220.0)))
    bumpCanvas()
    publish()
  }

  fun swapSpeeds() {
    val p = engine.parameters
    engine.updateParameters(p.copy(sourceSpeedMps = p.observerSpeedMps, observerSpeedMps = p.sourceSpeedMps))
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

  private fun buildUiState(): BothMovingDopplerUiState = BothMovingDopplerUiState(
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

class BothMovingDopplerViewModel : ViewModel() {
  val controller = BothMovingDopplerController()
}
