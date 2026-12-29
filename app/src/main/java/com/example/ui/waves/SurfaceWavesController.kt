package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.SurfaceLiquidPreset
import com.example.physics.waves.SurfaceWaveAnalysis
import com.example.physics.waves.SurfaceWaveParameters
import com.example.physics.waves.SurfaceWavesEngine
import kotlin.math.PI
import kotlin.math.pow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SurfaceWavesUiState(
  val playbackState: ShmPlaybackState,
  val params: SurfaceWaveParameters,
  val analysis: SurfaceWaveAnalysis,
  val isEquationsExpanded: Boolean,
)

class SurfaceWavesController(
  initialParameters: SurfaceWaveParameters = SurfaceWaveParameters(),
) {
  val engine = SurfaceWavesEngine()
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
  val uiState: StateFlow<SurfaceWavesUiState> = _uiState.asStateFlow()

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

  fun setLiquid(liquid: SurfaceLiquidPreset) {
    params = params.copy(liquid = liquid)
    bumpCanvas()
    publish()
  }

  /** Sets wavelength logarithmically via slider fraction `[0, 1]` spanning `0.005 m .. 20 m`. */
  fun setWavelengthLogFraction(frac: Double) {
    val f = frac.coerceIn(0.0, 1.0)
    val lambda = 0.005 * (4000.0).pow(f)
    params = params.copy(wavelengthMeters = lambda.coerceIn(0.005, 20.0))
    bumpCanvas()
    publish()
  }

  fun setDepthMeters(depthM: Double) {
    params = params.copy(depthMeters = depthM.coerceIn(0.05, 10.0))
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
    val speedRate = engine.analyze(params).phaseVelocityMps.coerceIn(0.25, 3.0)
    phaseRad = (phaseRad + dt * 2.0 * PI * 0.48 * speedRate) % (2.0 * PI)
    bumpCanvas()
  }

  private fun bumpCanvas() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): SurfaceWavesUiState = SurfaceWavesUiState(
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

class SurfaceWavesViewModel : ViewModel() {
  val controller = SurfaceWavesController()
}
