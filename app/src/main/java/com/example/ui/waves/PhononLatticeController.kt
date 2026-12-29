package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.PhononBranch
import com.example.physics.waves.PhononLatticeAnalysis
import com.example.physics.waves.PhononLatticeEngine
import com.example.physics.waves.PhononLatticeParameters
import kotlin.math.PI
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PhononLatticeUiState(
  val playbackState: ShmPlaybackState,
  val params: PhononLatticeParameters,
  val analysis: PhononLatticeAnalysis,
  val isEquationsExpanded: Boolean,
)

class PhononLatticeController(
  initialParameters: PhononLatticeParameters = PhononLatticeParameters(),
) {
  val engine = PhononLatticeEngine()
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
  val uiState: StateFlow<PhononLatticeUiState> = _uiState.asStateFlow()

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

  fun setBranch(branch: PhononBranch) {
    params = params.copy(branch = branch)
    bumpCanvas()
    publish()
  }

  fun setMass1(m1: Double) {
    params = params.copy(mass1 = m1.coerceIn(0.5, 5.0))
    bumpCanvas()
    publish()
  }

  fun setMass2(m2: Double) {
    params = params.copy(mass2 = m2.coerceIn(0.5, 5.0))
    bumpCanvas()
    publish()
  }

  fun setQOverPi(q: Double) {
    params = params.copy(qOverPi = q.coerceIn(-1.0, 1.0))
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
      return
    }
    val dt = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000.0).coerceIn(0.0, MAX_DT_SECONDS)
    lastFrameNanos = frameTimeNanos
    if (dt <= 0.0) return
    val omega = engine.analyze(params).activeOmega.coerceIn(0.2, 3.0)
    phaseRad = (phaseRad + dt * omega * 2.1) % (2.0 * PI)
    bumpCanvas()
  }

  private fun bumpCanvas() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): PhononLatticeUiState = PhononLatticeUiState(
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

class PhononLatticeViewModel : ViewModel() {
  val controller = PhononLatticeController()
}
