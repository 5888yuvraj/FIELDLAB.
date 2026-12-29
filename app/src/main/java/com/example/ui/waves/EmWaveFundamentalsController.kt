package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.EmMediumPreset
import com.example.physics.waves.EmWaveAnalysis
import com.example.physics.waves.EmWaveFundamentalsEngine
import com.example.physics.waves.EmWaveParameters
import kotlin.math.PI
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EmWaveFundamentalsUiState(
  val playbackState: ShmPlaybackState,
  val params: EmWaveParameters,
  val analysis: EmWaveAnalysis,
  val isEquationsExpanded: Boolean,
)

class EmWaveFundamentalsController(
  initialParameters: EmWaveParameters = EmWaveParameters(),
) {
  val engine = EmWaveFundamentalsEngine()
  private var params = initialParameters
  var phaseRad: Double = 0.0
    private set

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.RUNNING
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<EmWaveFundamentalsUiState> = _uiState.asStateFlow()

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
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
    publish()
  }

  fun reset() {
    playbackState = ShmPlaybackState.READY
    phaseRad = 0.0
    lastFrameNanos = NO_FRAME_TIME
    bumpCanvas()
    publish()
  }

  fun setMedium(medium: EmMediumPreset) {
    params = params.copy(medium = medium)
    bumpCanvas()
    publish()
  }

  fun setElectricAmplitude(e0: Double) {
    params = params.copy(electricAmplitudeVPerM = e0.coerceIn(10.0, 1000.0))
    publish()
  }

  fun setLog10Frequency(logF: Double) {
    params = params.copy(log10FrequencyHz = logF.coerceIn(5.0, 19.0))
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
      return
    }
    val dt = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000.0).coerceIn(0.0, MAX_DT_SECONDS)
    lastFrameNanos = frameTimeNanos
    if (dt <= 0.0) return
    val speedScale = 1.0 / engine.analyze(params).refractiveIndex
    phaseRad = (phaseRad + dt * 2.0 * PI * 0.75 * speedScale) % (2.0 * PI)
    bumpCanvas()
  }

  private fun bumpCanvas() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): EmWaveFundamentalsUiState = EmWaveFundamentalsUiState(
    playbackState = playbackState,
    params = params,
    analysis = engine.analyze(params),
    isEquationsExpanded = isEquationsExpanded,
  )

  private companion object {
    const val NO_FRAME_TIME = -1L
    const val MAX_DT_SECONDS = 0.05
  }
}

class EmWaveFundamentalsViewModel : ViewModel() {
  val controller = EmWaveFundamentalsController()
}
