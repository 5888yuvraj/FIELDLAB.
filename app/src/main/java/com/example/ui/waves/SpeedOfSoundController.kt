package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.SoundMediumPreset
import com.example.physics.waves.SpeedOfSoundAnalysis
import com.example.physics.waves.SpeedOfSoundEngine
import com.example.physics.waves.SpeedOfSoundParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SpeedOfSoundUiState(
  val playbackState: ShmPlaybackState,
  val timeSeconds: Double,
  val params: SpeedOfSoundParameters,
  val analysis: SpeedOfSoundAnalysis,
  val isEquationsExpanded: Boolean,
)

class SpeedOfSoundController(
  initialParameters: SpeedOfSoundParameters = SpeedOfSoundParameters(),
) {
  val engine = SpeedOfSoundEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<SpeedOfSoundUiState> = _uiState.asStateFlow()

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

  fun setMedium(medium: SoundMediumPreset) {
    engine.updateParameters(engine.parameters.copy(medium = medium))
    engine.resetTime()
    bumpCanvas()
    publish()
  }

  fun setTemperatureC(tempC: Double) {
    engine.updateParameters(engine.parameters.copy(temperatureC = tempC.coerceIn(-40.0, 80.0)))
    bumpCanvas()
    publish()
  }

  fun setFrequencyHz(freqHz: Double) {
    engine.updateParameters(engine.parameters.copy(frequencyHz = freqHz.coerceIn(100.0, 2000.0)))
    bumpCanvas()
    publish()
  }

  fun setDistanceMeters(distanceM: Double) {
    engine.updateParameters(engine.parameters.copy(distanceMeters = distanceM.coerceIn(100.0, 2000.0)))
    engine.resetTime()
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

  private fun buildUiState(): SpeedOfSoundUiState = SpeedOfSoundUiState(
    playbackState = playbackState,
    timeSeconds = engine.timeSeconds,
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

class SpeedOfSoundViewModel : ViewModel() {
  val controller = SpeedOfSoundController()
}
