package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.SoundIntensityAnalysis
import com.example.physics.waves.SoundIntensityEngine
import com.example.physics.waves.SoundIntensityParameters
import com.example.physics.waves.SoundSourcePreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.pow

data class SoundIntensityUiState(
  val playbackState: ShmPlaybackState,
  val timeSeconds: Double,
  val params: SoundIntensityParameters,
  val analysis: SoundIntensityAnalysis,
  val activePreset: SoundSourcePreset?,
  val isEquationsExpanded: Boolean,
)

class SoundIntensityController(
  initialParameters: SoundIntensityParameters = SoundIntensityParameters(),
) {
  val engine = SoundIntensityEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var activePreset: SoundSourcePreset? = SoundSourcePreset.CONVERSATION
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<SoundIntensityUiState> = _uiState.asStateFlow()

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

  fun selectPreset(preset: SoundSourcePreset) {
    activePreset = preset
    engine.updateParameters(
      engine.parameters.copy(
        sourcePowerWatts = preset.powerWatts,
        distanceMeters = preset.defaultDistanceM,
      ),
    )
    bumpCanvas()
    publish()
  }

  /** Sets source power from a log₁₀(P) exponent slider in `[-9.0, 4.0]`. */
  fun setPowerLog10(log10Power: Double) {
    activePreset = null
    val powerW = 10.0.pow(log10Power.coerceIn(-9.0, 4.0))
    engine.updateParameters(engine.parameters.copy(sourcePowerWatts = powerW))
    bumpCanvas()
    publish()
  }

  fun setDistanceMeters(distanceM: Double) {
    engine.updateParameters(engine.parameters.copy(distanceMeters = distanceM.coerceIn(0.5, 40.0)))
    bumpCanvas()
    publish()
  }

  fun setSourceCount(count: Int) {
    engine.updateParameters(engine.parameters.copy(sourceCount = count.coerceIn(1, 10)))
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

  private fun buildUiState(): SoundIntensityUiState = SoundIntensityUiState(
    playbackState = playbackState,
    timeSeconds = engine.timeSeconds,
    params = engine.parameters,
    analysis = engine.analyze(),
    activePreset = activePreset,
    isEquationsExpanded = isEquationsExpanded,
  )

  private companion object {
    const val NO_FRAME_TIME = -1L
    const val MAX_DT_SECONDS = 0.05
    const val TELEMETRY_INTERVAL_NANOS = 80_000_000L
  }
}

class SoundIntensityViewModel : ViewModel() {
  val controller = SoundIntensityController()
}
