package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.NodesAntinodesAnalysis
import com.example.physics.waves.NodesAntinodesEngine
import com.example.physics.waves.NodesAntinodesParameters
import com.example.physics.waves.StandingBoundaryCondition
import com.example.physics.waves.StandingWaveProbeReadout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NodesAntinodesUiState(
  val playbackState: ShmPlaybackState,
  val timeSeconds: Double,
  val params: NodesAntinodesParameters,
  val analysis: NodesAntinodesAnalysis,
  val probe: StandingWaveProbeReadout,
  val isEquationsExpanded: Boolean,
)

class NodesAntinodesController(
  initialParameters: NodesAntinodesParameters = NodesAntinodesParameters(),
) {
  val engine = NodesAntinodesEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<NodesAntinodesUiState> = _uiState.asStateFlow()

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

  fun setOrderIndex(order: Int) {
    engine.updateParameters(
      engine.parameters.copy(orderIndex = order.coerceIn(1, NodesAntinodesParameters.MAX_ORDER_INDEX)),
    )
    bumpCanvas()
    publish()
  }

  fun setProbeFraction(fraction: Double) {
    engine.updateParameters(engine.parameters.copy(probeFraction = fraction.coerceIn(0.0, 1.0)))
    bumpCanvas()
    publish()
  }

  fun setWaveSpeed(speedMps: Double) {
    engine.updateParameters(engine.parameters.copy(waveSpeedMps = speedMps.coerceIn(1.0, 10.0)))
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
    engine.advanceBy(dt * 0.5) // slow-motion display scale for clear node/antinode phase viewing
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

  private fun buildUiState(): NodesAntinodesUiState = NodesAntinodesUiState(
    playbackState = playbackState,
    timeSeconds = engine.timeSeconds,
    params = engine.parameters,
    analysis = engine.analyze(),
    probe = engine.evaluateProbe(),
    isEquationsExpanded = isEquationsExpanded,
  )

  private companion object {
    const val NO_FRAME_TIME = -1L
    const val MAX_DT_SECONDS = 0.05
    const val TELEMETRY_INTERVAL_NANOS = 80_000_000L
  }
}

class NodesAntinodesViewModel : ViewModel() {
  val controller = NodesAntinodesController()
}
