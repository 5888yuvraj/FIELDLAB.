package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.OscillationSuperpositionEngine
import com.example.physics.waves.SuperpositionParameters
import com.example.physics.waves.SuperpositionSnapshot
import com.example.physics.waves.TrajectoryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.max

/** One-tap presets for W18 Superposition of Oscillations. */
enum class SuperpositionPreset(val testTag: String) {
  STRAIGHT_LINE("w18_preset_line"),
  CIRCLE("w18_preset_circle"),
  ELLIPSE("w18_preset_ellipse"),
  FIGURE_EIGHT("w18_preset_fig8"),
  LISSAJOUS_1_2("w18_preset_1_2"),
  LISSAJOUS_2_3("w18_preset_2_3"),
}

/** Validated slider bounds for W18 perpendicular SHM superposition controls. */
object SuperpositionControlRanges {
  const val MIN_AMPLITUDE_M = 0.0
  const val MAX_AMPLITUDE_M = 1.5
  const val MIN_OMEGA_RAD_PER_S = 0.5
  const val MAX_OMEGA_RAD_PER_S = 6.0
  const val MIN_PHASE_DEG = -180.0
  const val MAX_PHASE_DEG = 180.0
}

/** Immutable UI state for W18 Superposition of Oscillations. */
data class OscillationSuperpositionUiState(
  val playbackState: ShmPlaybackState,
  val amplitudeXM: Double,
  val amplitudeYM: Double,
  val omegaXRadPerS: Double,
  val omegaYRadPerS: Double,
  val phaseXDeg: Double,
  val phaseYDeg: Double,
  val showTrace: Boolean,
  val showComponentOverlays: Boolean,
  val isEquationsExpanded: Boolean,
  val snapshot: SuperpositionSnapshot,
  val analyticalTrajectory: List<TrajectoryPoint>,
  val axisScaleM: Double,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing fixed-step playback, pre-sampled analytical trajectory,
 * rolling `(t, x, y)` history (reusing [CoupledSampleBuffer]), and throttled telemetry.
 */
class OscillationSuperpositionController(
  initialParameters: SuperpositionParameters = SuperpositionParameters.lissajous2To3(),
) {
  val engine: OscillationSuperpositionEngine = OscillationSuperpositionEngine(initialParameters)
  val sampleBuffer: CoupledSampleBuffer = CoupledSampleBuffer(capacity = SAMPLE_CAPACITY)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0
  private var sampleAccumulator: Double = 0.0

  private var showTrace: Boolean = true
  private var showComponentOverlays: Boolean = true
  private var isEquationsExpanded: Boolean = false
  private var analyticalTrajectory: List<TrajectoryPoint> = engine.sampleAnalyticalTrajectory()

  private val _uiState = MutableStateFlow(buildUiState(engine.snapshot(), errorMessage = null))
  val uiState: StateFlow<OscillationSuperpositionUiState> = _uiState.asStateFlow()

  init {
    val s = engine.snapshot()
    sampleBuffer.append(0.0, s.xM, s.yM)
  }

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    if (playbackState == ShmPlaybackState.READY) {
      val s = engine.snapshot()
      sampleBuffer.clear()
      sampleBuffer.append(0.0, s.xM, s.yM)
    }
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(errorMessage = null)
  }

  fun pause() {
    if (playbackState != ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(errorMessage = null)
  }

  fun resume() {
    if (playbackState != ShmPlaybackState.PAUSED) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(errorMessage = null)
  }

  fun reset() {
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    sampleAccumulator = 0.0
    engine.reset()
    val s = engine.snapshot()
    sampleBuffer.clear()
    sampleBuffer.append(0.0, s.xM, s.yM)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyPreset(preset: SuperpositionPreset) {
    val next = when (preset) {
      SuperpositionPreset.STRAIGHT_LINE -> SuperpositionParameters.straightLine()
      SuperpositionPreset.CIRCLE -> SuperpositionParameters.circle()
      SuperpositionPreset.ELLIPSE -> SuperpositionParameters.ellipse()
      SuperpositionPreset.FIGURE_EIGHT -> SuperpositionParameters.figureEight()
      SuperpositionPreset.LISSAJOUS_1_2 -> SuperpositionParameters.lissajous1To2()
      SuperpositionPreset.LISSAJOUS_2_3 -> SuperpositionParameters.lissajous2To3()
    }
    configureParameters(next)
  }

  fun applyParameters(
    amplitudeXM: Double = engine.parameters.amplitudeXM,
    amplitudeYM: Double = engine.parameters.amplitudeYM,
    omegaXRadPerS: Double = engine.parameters.omegaXRadPerS,
    omegaYRadPerS: Double = engine.parameters.omegaYRadPerS,
    phaseXDeg: Double = engine.parameters.phaseXRad * RAD_TO_DEG,
    phaseYDeg: Double = engine.parameters.phaseYRad * RAD_TO_DEG,
  ) {
    val r = SuperpositionControlRanges
    val next = try {
      SuperpositionParameters(
        amplitudeXM = amplitudeXM.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        amplitudeYM = amplitudeYM.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        omegaXRadPerS = omegaXRadPerS.coerceIn(r.MIN_OMEGA_RAD_PER_S, r.MAX_OMEGA_RAD_PER_S),
        omegaYRadPerS = omegaYRadPerS.coerceIn(r.MIN_OMEGA_RAD_PER_S, r.MAX_OMEGA_RAD_PER_S),
        phaseXRad = phaseXDeg.coerceIn(r.MIN_PHASE_DEG, r.MAX_PHASE_DEG) * DEG_TO_RAD,
        phaseYRad = phaseYDeg.coerceIn(r.MIN_PHASE_DEG, r.MAX_PHASE_DEG) * DEG_TO_RAD,
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid superposition parameters")
      return
    }
    configureParameters(next)
  }

  private fun configureParameters(next: SuperpositionParameters) {
    try {
      engine.configure(next)
      analyticalTrajectory = engine.sampleAnalyticalTrajectory()
      playbackState = ShmPlaybackState.READY
      lastFrameNanos = NO_FRAME_TIME
      lastTelemetryNanos = NO_FRAME_TIME
      accumulatedSeconds = 0.0
      sampleAccumulator = 0.0
      val s = engine.snapshot()
      sampleBuffer.clear()
      sampleBuffer.append(0.0, s.xM, s.yM)
      bumpCanvasTick()
      publishState(errorMessage = null)
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid superposition parameters")
    }
  }

  fun setShowTrace(enabled: Boolean) {
    if (showTrace == enabled) return
    showTrace = enabled
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setShowComponentOverlays(enabled: Boolean) {
    if (showComponentOverlays == enabled) return
    showComponentOverlays = enabled
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    _uiState.update { it.copy(isEquationsExpanded = isEquationsExpanded) }
  }

  fun onFrameLoopStarted() {
    frameLoopActive = true
    lastFrameNanos = NO_FRAME_TIME
  }

  fun onFrameLoopStopped() {
    frameLoopActive = false
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
  }

  fun onVisibilityLost() {
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    if (playbackState == ShmPlaybackState.RUNNING) {
      playbackState = ShmPlaybackState.PAUSED
      publishState(errorMessage = null)
    }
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
    val deltaNanos = frameTimeNanos - lastFrameNanos
    lastFrameNanos = frameTimeNanos
    if (deltaNanos <= 0L) return

    val frameDt = (deltaNanos / 1_000_000_000.0).coerceAtMost(MAX_FRAME_DT_SECONDS)
    accumulatedSeconds += frameDt

    var steps = 0
    var stepped = false
    while (accumulatedSeconds + ACCUMULATOR_EPS >= FIXED_DT && steps < MAX_STEPS_PER_FRAME) {
      if (!engine.step(FIXED_DT)) {
        playbackState = ShmPlaybackState.PAUSED
        accumulatedSeconds = 0.0
        publishState(errorMessage = "Simulation paused: invalid time step")
        return
      }
      accumulatedSeconds -= FIXED_DT
      sampleAccumulator += FIXED_DT
      if (sampleAccumulator + ACCUMULATOR_EPS >= SAMPLE_INTERVAL_SECONDS) {
        val s = engine.snapshot()
        sampleBuffer.append(s.timeSeconds, s.xM, s.yM)
        sampleAccumulator = 0.0
      }
      steps++
      stepped = true
    }
    if (accumulatedSeconds < 0.0) accumulatedSeconds = 0.0
    if (!stepped) return

    bumpCanvasTick()
    if (lastTelemetryNanos == NO_FRAME_TIME || frameTimeNanos - lastTelemetryNanos >= TELEMETRY_INTERVAL_NANOS) {
      lastTelemetryNanos = frameTimeNanos
      publishState(errorMessage = null)
    }
  }

  private fun bumpCanvasTick() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publishState(errorMessage: String?) {
    _uiState.value = buildUiState(engine.snapshot(), errorMessage)
  }

  private fun buildUiState(
    snapshot: SuperpositionSnapshot,
    errorMessage: String?,
  ): OscillationSuperpositionUiState {
    val p = engine.parameters
    val scale = max(p.amplitudeXM, p.amplitudeYM).coerceAtLeast(MIN_AXIS_SCALE_M)
    return OscillationSuperpositionUiState(
      playbackState = playbackState,
      amplitudeXM = p.amplitudeXM,
      amplitudeYM = p.amplitudeYM,
      omegaXRadPerS = p.omegaXRadPerS,
      omegaYRadPerS = p.omegaYRadPerS,
      phaseXDeg = p.phaseXRad * RAD_TO_DEG,
      phaseYDeg = p.phaseYRad * RAD_TO_DEG,
      showTrace = showTrace,
      showComponentOverlays = showComponentOverlays,
      isEquationsExpanded = isEquationsExpanded,
      snapshot = snapshot,
      analyticalTrajectory = analyticalTrajectory,
      axisScaleM = scale,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 120.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 8
    const val SAMPLE_INTERVAL_SECONDS: Double = 1.0 / 30.0
    private const val SAMPLE_CAPACITY: Int = 360
    private const val TELEMETRY_INTERVAL_NANOS: Long = 50_000_000L
    private const val ACCUMULATOR_EPS: Double = 1e-12
    private const val NO_FRAME_TIME: Long = -1L
    private const val MIN_AXIS_SCALE_M: Double = 0.5
    private const val DEG_TO_RAD: Double = PI / 180.0
    private const val RAD_TO_DEG: Double = 180.0 / PI
  }
}

/** ViewModel wrapper owning [OscillationSuperpositionController] across configuration changes. */
class OscillationSuperpositionViewModel : ViewModel() {
  val controller: OscillationSuperpositionController = OscillationSuperpositionController()
}
