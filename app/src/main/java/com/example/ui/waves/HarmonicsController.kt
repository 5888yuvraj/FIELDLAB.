package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.HarmonicsAnalysis
import com.example.physics.waves.HarmonicsEngine
import com.example.physics.waves.HarmonicsParameters
import com.example.physics.waves.StandingBoundaryCondition
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class HarmonicsPreset(val label: String, val weights: List<Double>) {
  PURE_SINE("Sine", listOf(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)),
  SAWTOOTH("Saw (1/n)", listOf(1.0, 0.50, 0.33, 0.25, 0.20, 0.17, 0.14, 0.12)),
  SQUARE("Odd (1/n)", listOf(1.0, 0.0, 0.33, 0.0, 0.20, 0.0, 0.14, 0.0)),
  TRIANGLE("Pluck (1/n²)", listOf(1.0, 0.0, 0.11, 0.0, 0.04, 0.0, 0.02, 0.0)),
}

data class HarmonicsUiState(
  val playbackState: ShmPlaybackState,
  val phaseRad: Double,
  val params: HarmonicsParameters,
  val analysis: HarmonicsAnalysis,
  val isEquationsExpanded: Boolean,
)

class HarmonicsController(
  initialParameters: HarmonicsParameters = HarmonicsParameters(),
) {
  val engine = HarmonicsEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<HarmonicsUiState> = _uiState.asStateFlow()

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

  fun setBoundary(boundary: StandingBoundaryCondition) {
    engine.updateParameters(engine.parameters.copy(boundary = boundary))
    bumpCanvas()
    publish()
  }

  fun setFundamentalHz(hz: Double) {
    engine.updateParameters(engine.parameters.copy(fundamentalHz = hz.coerceIn(55.0, 440.0)))
    bumpCanvas()
    publish()
  }

  fun setHarmonicWeight(harmonicNumber: Int, weight: Double) {
    val updated = engine.parameters.weights.toMutableList()
    updated[harmonicNumber - 1] = weight.coerceIn(0.0, 1.0)
    engine.updateParameters(engine.parameters.copy(weights = updated))
    bumpCanvas()
    publish()
  }

  fun applyPreset(preset: HarmonicsPreset) {
    engine.updateParameters(engine.parameters.copy(weights = preset.weights))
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

  private fun buildUiState(): HarmonicsUiState = HarmonicsUiState(
    playbackState = playbackState,
    phaseRad = engine.phaseRad,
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

class HarmonicsViewModel : ViewModel() {
  val controller = HarmonicsController()
}
