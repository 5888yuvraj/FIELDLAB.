package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.WavePacketMetrics
import com.example.physics.waves.WavePacketsEngine
import com.example.physics.waves.WavePacketsParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class WavePacketsPreset(val label: String, val params: WavePacketsParameters) {
  BALANCED(
    "Balanced",
    WavePacketsParameters(carrierKRadPerM = 6.0, spectralWidthK = 0.70, phaseVelocityMps = 2.4, groupVelocityMps = 1.2, gvdBeta2 = 0.15),
  ),
  NARROW_PULSE(
    "Narrow Δx",
    WavePacketsParameters(carrierKRadPerM = 7.0, spectralWidthK = 1.35, phaseVelocityMps = 2.4, groupVelocityMps = 1.2, gvdBeta2 = 0.08),
  ),
  WIDE_TONE(
    "Narrow Δk",
    WavePacketsParameters(carrierKRadPerM = 6.0, spectralWidthK = 0.32, phaseVelocityMps = 2.2, groupVelocityMps = 1.4, gvdBeta2 = 0.05),
  ),
  NON_DISPERSIVE(
    "No Spread",
    WavePacketsParameters(carrierKRadPerM = 6.0, spectralWidthK = 0.75, phaseVelocityMps = 1.8, groupVelocityMps = 1.8, gvdBeta2 = 0.0),
  ),
  STRONG_GVD(
    "Fast Spread",
    WavePacketsParameters(carrierKRadPerM = 6.0, spectralWidthK = 0.90, phaseVelocityMps = 2.4, groupVelocityMps = 1.0, gvdBeta2 = 0.45),
  ),
}

data class WavePacketsUiState(
  val playbackState: ShmPlaybackState,
  val timeSeconds: Double,
  val params: WavePacketsParameters,
  val metrics: WavePacketMetrics,
  val isEquationsExpanded: Boolean,
)

class WavePacketsController(
  initialParameters: WavePacketsParameters = WavePacketsParameters(),
) {
  val engine = WavePacketsEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<WavePacketsUiState> = _uiState.asStateFlow()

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

  fun applyPreset(preset: WavePacketsPreset) {
    engine.updateParameters(preset.params)
    engine.resetTime()
    bumpCanvas()
    publish()
  }

  fun setCarrierK(k: Double) {
    engine.updateParameters(engine.parameters.copy(carrierKRadPerM = k.coerceIn(2.0, 12.0)))
    bumpCanvas()
    publish()
  }

  fun setSpectralWidthK(sigmaK: Double) {
    engine.updateParameters(engine.parameters.copy(spectralWidthK = sigmaK.coerceIn(0.25, 1.80)))
    bumpCanvas()
    publish()
  }

  fun setGvdBeta2(beta2: Double) {
    engine.updateParameters(engine.parameters.copy(gvdBeta2 = beta2.coerceIn(-0.60, 0.60)))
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
    if (engine.timeSeconds > 6.0) {
      engine.resetTime()
    }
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

  private fun buildUiState(): WavePacketsUiState = WavePacketsUiState(
    playbackState = playbackState,
    timeSeconds = engine.timeSeconds,
    params = engine.parameters,
    metrics = engine.metrics(),
    isEquationsExpanded = isEquationsExpanded,
  )

  private companion object {
    const val NO_FRAME_TIME = -1L
    const val MAX_DT_SECONDS = 0.05
    const val TELEMETRY_INTERVAL_NANOS = 80_000_000L
  }
}

class WavePacketsViewModel : ViewModel() {
  val controller = WavePacketsController()
}
