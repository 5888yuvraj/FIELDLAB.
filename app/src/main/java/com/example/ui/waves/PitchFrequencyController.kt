package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.MusicalInterval
import com.example.physics.waves.PitchFrequencyAnalysis
import com.example.physics.waves.PitchFrequencyEngine
import com.example.physics.waves.PitchFrequencyParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.pow

data class PitchFrequencyUiState(
  val playbackState: ShmPlaybackState,
  val params: PitchFrequencyParameters,
  val analysis: PitchFrequencyAnalysis,
  val isEquationsExpanded: Boolean,
)

class PitchFrequencyController(
  initialParameters: PitchFrequencyParameters = PitchFrequencyParameters(),
) {
  val engine = PitchFrequencyEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState = ShmPlaybackState.READY
  private var frameLoopActive = false
  private var lastFrameNanos = NO_FRAME_TIME
  private var lastTelemetryNanos = NO_FRAME_TIME
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<PitchFrequencyUiState> = _uiState.asStateFlow()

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

  /** Sets pitch smoothly on a logarithmic MIDI scale (`48..84`, i.e., C3..C6). */
  fun setMidiFloat(midi: Double) {
    val freq = engine.midiToFrequencyHz(midi.coerceIn(45.0, 88.0))
    engine.updateParameters(engine.parameters.copy(frequencyHz = freq))
    bumpCanvas()
    publish()
  }

  fun setFrequencyHz(freqHz: Double) {
    engine.updateParameters(engine.parameters.copy(frequencyHz = freqHz.coerceIn(110.0, 1760.0)))
    bumpCanvas()
    publish()
  }

  fun setInterval(interval: MusicalInterval) {
    engine.updateParameters(engine.parameters.copy(interval = interval))
    bumpCanvas()
    publish()
  }

  fun shiftOctave(deltaOctaves: Int) {
    val next = engine.parameters.frequencyHz * 2.0.pow(deltaOctaves.toDouble())
    setFrequencyHz(next)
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

  private fun buildUiState(): PitchFrequencyUiState = PitchFrequencyUiState(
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

class PitchFrequencyViewModel : ViewModel() {
  val controller = PitchFrequencyController()
}
