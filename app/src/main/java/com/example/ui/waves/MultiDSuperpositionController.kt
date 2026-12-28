package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.MultiDModeKind
import com.example.physics.waves.MultiDSuperpositionEngine
import com.example.physics.waves.MultiDSuperpositionParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MultiDSuperpositionUiState(
  val playbackState: ShmPlaybackState,
  val params: MultiDSuperpositionParameters,
  val nodalFraction: Double,
  val isEquationsExpanded: Boolean,
)

class MultiDSuperpositionController(
  initialParameters: MultiDSuperpositionParameters = MultiDSuperpositionParameters(),
) {
  val engine = MultiDSuperpositionEngine()
  private var params = initialParameters
  var phaseRad: Double = 0.0
    private set

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<MultiDSuperpositionUiState> = _uiState.asStateFlow()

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
    phaseRad = 0.0
    bumpCanvas()
    publish()
  }

  fun setKind(kind: MultiDModeKind) {
    params = params.copy(kind = kind)
    bumpCanvas()
    publish()
  }

  fun setCrossingAngleDeg(angle: Double) {
    params = params.copy(crossingAngleDeg = angle.coerceIn(10.0, 170.0))
    bumpCanvas()
    publish()
  }

  fun setModeM(m: Int) {
    params = params.copy(modeM = m.coerceIn(1, 6))
    bumpCanvas()
    publish()
  }

  fun setModeN(n: Int) {
    params = params.copy(modeN = n.coerceIn(1, 6))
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
    phaseRad += dt * 2.2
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

  private fun buildUiState(): MultiDSuperpositionUiState = MultiDSuperpositionUiState(
    playbackState = playbackState,
    params = params,
    nodalFraction = engine.nodalFraction(params, phaseRad),
    isEquationsExpanded = isEquationsExpanded,
  )

  private companion object {
    const val NO_FRAME_TIME = -1L
    const val MAX_DT_SECONDS = 0.05
    const val TELEMETRY_INTERVAL_NANOS = 120_000_000L
  }
}

class MultiDSuperpositionViewModel : ViewModel() {
  val controller = MultiDSuperpositionController()
}
