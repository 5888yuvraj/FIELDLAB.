package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.DopplerEffectEngine
import com.example.physics.waves.DopplerMotionMode
import com.example.physics.waves.DopplerParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MovingObserverPreset(val label: String, val speedMps: Double) {
  WALK("5 m/s", 5.0),
  BIKE("15 m/s", 15.0),
  CAR("35 m/s", 35.0),
  TRAIN("90 m/s", 90.0),
}

/** Controller for W52 (`W73`: Moving Observer & Stationary Source). Reuses [DopplerEffectEngine] with `v_s = 0`. */
class MovingObserverDopplerController(
  initialParameters: DopplerParameters = DopplerParameters(
    sourceFrequencyHz = 440.0,
    soundSpeedMps = 343.0,
    sourceSpeedMps = 0.0,
    observerSpeedMps = 35.0,
    motionMode = DopplerMotionMode.APPROACHING,
  ),
) {
  val engine = DopplerEffectEngine(initialParameters.copy(sourceSpeedMps = 0.0))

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

  fun setObserverSpeedMps(speed: Double) {
    engine.updateParameters(engine.parameters.copy(sourceSpeedMps = 0.0, observerSpeedMps = speed.coerceIn(0.0, 220.0)))
    bumpCanvas()
    publish()
  }

  fun setSourceFrequencyHz(freqHz: Double) {
    engine.updateParameters(engine.parameters.copy(sourceSpeedMps = 0.0, sourceFrequencyHz = freqHz.coerceIn(200.0, 1000.0)))
    bumpCanvas()
    publish()
  }

  fun setApproach(approaching: Boolean) {
    engine.updateParameters(
      engine.parameters.copy(
        sourceSpeedMps = 0.0,
        motionMode = if (approaching) DopplerMotionMode.APPROACHING else DopplerMotionMode.RECEDING,
      ),
    )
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

class MovingObserverDopplerViewModel : ViewModel() {
  val controller = MovingObserverDopplerController()
}
