package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.AdvancedWaveSystemsEngine
import com.example.physics.waves.CoupledWaveAnalysis
import com.example.physics.waves.CoupledWaveParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CoupledWaveSystemsUiState(
  val playbackState: ShmPlaybackState,
  val params: CoupledWaveParameters,
  val analysis: CoupledWaveAnalysis,
  val energyA: Double,
  val energyB: Double,
  val isEquationsExpanded: Boolean,
)

class CoupledWaveSystemsController(
  initialParameters: CoupledWaveParameters = CoupledWaveParameters(),
) {
  val engine = AdvancedWaveSystemsEngine()
  private var params = initialParameters
  var timeSeconds: Double = 0.0
    private set

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<CoupledWaveSystemsUiState> = _uiState.asStateFlow()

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
    timeSeconds = 0.0
    bumpCanvas()
    publish()
  }

  fun setSpeed2(speed2: Double) {
    params = params.copy(speed2 = speed2.coerceIn(0.6, 2.0))
    bumpCanvas()
    publish()
  }

  fun setCouplingStrength(kappa: Double) {
    params = params.copy(couplingStrength = kappa.coerceIn(0.0, 2.5))
    bumpCanvas()
    publish()
  }

  fun setWaveNumberK(k: Double) {
    params = params.copy(waveNumberK = k.coerceIn(0.5, 4.5))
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
    timeSeconds += dt * 1.6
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

  private fun buildUiState(): CoupledWaveSystemsUiState {
    val (eA, eB) = engine.coupledEnergiesAt(params, timeSeconds)
    return CoupledWaveSystemsUiState(
      playbackState = playbackState,
      params = params,
      analysis = engine.analyzeCoupled(params),
      energyA = eA,
      energyB = eB,
      isEquationsExpanded = isEquationsExpanded,
    )
  }

  private companion object {
    const val NO_FRAME_TIME = -1L
    const val MAX_DT_SECONDS = 0.05
    const val TELEMETRY_INTERVAL_NANOS = 80_000_000L
  }
}

class CoupledWaveSystemsViewModel : ViewModel() {
  val controller = CoupledWaveSystemsController()
}
