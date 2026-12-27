package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.LissajousFiguresEngine
import com.example.physics.waves.LissajousGeometry
import com.example.physics.waves.LissajousParameters
import com.example.physics.waves.LissajousSnapshot
import com.example.physics.waves.TrajectoryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.max

/** Eight representative one-tap presets for W20 Lissajous Figures. */
enum class LissajousPreset(val testTag: String) {
  CIRCLE("w20_preset_circle"),
  ELLIPSE("w20_preset_ellipse"),
  STRAIGHT_LINE("w20_preset_line"),
  FIGURE_EIGHT("w20_preset_fig8"),
  RATIO_1_2_RETRACE("w20_preset_1_2_retrace"),
  RATIO_2_3("w20_preset_2_3"),
  RATIO_3_4("w20_preset_3_4"),
  RATIO_3_5("w20_preset_3_5"),
}

/** Validated bounds for W20 geometry lab controls. */
object LissajousControlRanges {
  const val MIN_AMPLITUDE = 0.0
  const val MAX_AMPLITUDE = 1.5
  const val MIN_FREQ_INT = 1
  const val MAX_FREQ_INT = 7
  const val MIN_DELTA_DEG = 0.0
  const val MAX_DELTA_DEG = 180.0
}

/** Immutable UI state for W20 Lissajous Figures. */
data class LissajousFiguresUiState(
  val playbackState: ShmPlaybackState,
  val amplitudeA: Double,
  val amplitudeB: Double,
  val freqA: Int,
  val freqB: Int,
  val deltaDeg: Double,
  val playbackSpeed: Double,
  val showTrace: Boolean,
  val showGuides: Boolean,
  val isEquationsExpanded: Boolean,
  val trajectory: List<TrajectoryPoint>,
  val geometry: LissajousGeometry,
  val snapshot: LissajousSnapshot,
  val axisScale: Double,
  val isReducible: Boolean,
  val rawRatioLabel: String,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing fixed-step playback (with speed multiplier), rolling live
 * trace (reusing [CoupledSampleBuffer]), and precomputed geometry for [LissajousFiguresEngine].
 */
class LissajousFiguresController(
  initialParameters: LissajousParameters = LissajousParameters.ratio2To3(),
) {
  val engine: LissajousFiguresEngine = LissajousFiguresEngine(initialParameters)
  val sampleBuffer: CoupledSampleBuffer = CoupledSampleBuffer(capacity = SAMPLE_CAPACITY)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0
  private var sampleAccumulator: Double = 0.0

  private var playbackSpeed: Double = 1.0
  private var showTrace: Boolean = true
  private var showGuides: Boolean = true
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(engine.snapshot(), errorMessage = null))
  val uiState: StateFlow<LissajousFiguresUiState> = _uiState.asStateFlow()

  init {
    val s = engine.snapshot()
    sampleBuffer.append(0.0, s.x, s.y)
  }

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    if (playbackState == ShmPlaybackState.READY) {
      val s = engine.snapshot()
      sampleBuffer.clear()
      sampleBuffer.append(0.0, s.x, s.y)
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
    sampleBuffer.append(0.0, s.x, s.y)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyPreset(preset: LissajousPreset) {
    val next = when (preset) {
      LissajousPreset.CIRCLE -> LissajousParameters.circle()
      LissajousPreset.ELLIPSE -> LissajousParameters.ellipse()
      LissajousPreset.STRAIGHT_LINE -> LissajousParameters.straightLine()
      LissajousPreset.FIGURE_EIGHT -> LissajousParameters.figureEight()
      LissajousPreset.RATIO_1_2_RETRACE -> LissajousParameters.ratio1To2Retraced()
      LissajousPreset.RATIO_2_3 -> LissajousParameters.ratio2To3()
      LissajousPreset.RATIO_3_4 -> LissajousParameters.ratio3To4()
      LissajousPreset.RATIO_3_5 -> LissajousParameters.ratio3To5()
    }
    configureParameters(next)
  }

  fun applyParameters(
    amplitudeA: Double = engine.parameters.amplitudeA,
    amplitudeB: Double = engine.parameters.amplitudeB,
    freqA: Int = engine.parameters.freqA,
    freqB: Int = engine.parameters.freqB,
    deltaDeg: Double = engine.parameters.deltaRad * RAD_TO_DEG,
  ) {
    val r = LissajousControlRanges
    val next = try {
      LissajousParameters(
        amplitudeA = amplitudeA.coerceIn(r.MIN_AMPLITUDE, r.MAX_AMPLITUDE),
        amplitudeB = amplitudeB.coerceIn(r.MIN_AMPLITUDE, r.MAX_AMPLITUDE),
        freqA = freqA.coerceIn(r.MIN_FREQ_INT, r.MAX_FREQ_INT),
        freqB = freqB.coerceIn(r.MIN_FREQ_INT, r.MAX_FREQ_INT),
        deltaRad = deltaDeg.coerceIn(r.MIN_DELTA_DEG, r.MAX_DELTA_DEG) * DEG_TO_RAD,
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid Lissajous parameters")
      return
    }
    configureParameters(next)
  }

  private fun configureParameters(next: LissajousParameters) {
    try {
      engine.configure(next)
      playbackState = ShmPlaybackState.READY
      lastFrameNanos = NO_FRAME_TIME
      lastTelemetryNanos = NO_FRAME_TIME
      accumulatedSeconds = 0.0
      sampleAccumulator = 0.0
      val s = engine.snapshot()
      sampleBuffer.clear()
      sampleBuffer.append(0.0, s.x, s.y)
      bumpCanvasTick()
      publishState(errorMessage = null)
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid Lissajous parameters")
    }
  }

  fun setPlaybackSpeed(speed: Double) {
    playbackSpeed = speed.coerceIn(0.25, 4.0)
    _uiState.update { it.copy(playbackSpeed = playbackSpeed) }
  }

  fun setShowTrace(enabled: Boolean) {
    if (showTrace == enabled) return
    showTrace = enabled
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setShowGuides(enabled: Boolean) {
    if (showGuides == enabled) return
    showGuides = enabled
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

    val frameDt = (deltaNanos / 1_000_000_000.0).coerceAtMost(MAX_FRAME_DT_SECONDS) * playbackSpeed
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
        sampleBuffer.append(s.timeSeconds, s.x, s.y)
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
    snapshot: LissajousSnapshot,
    errorMessage: String?,
  ): LissajousFiguresUiState {
    val p = engine.parameters
    val scale = max(p.amplitudeA, p.amplitudeB).coerceAtLeast(MIN_AXIS_SCALE)
    return LissajousFiguresUiState(
      playbackState = playbackState,
      amplitudeA = p.amplitudeA,
      amplitudeB = p.amplitudeB,
      freqA = p.freqA,
      freqB = p.freqB,
      deltaDeg = p.deltaRad * RAD_TO_DEG,
      playbackSpeed = playbackSpeed,
      showTrace = showTrace,
      showGuides = showGuides,
      isEquationsExpanded = isEquationsExpanded,
      trajectory = engine.trajectory,
      geometry = engine.geometry,
      snapshot = snapshot,
      axisScale = scale,
      isReducible = p.isReducible,
      rawRatioLabel = "${p.freqA}:${p.freqB}",
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 120.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 12
    const val SAMPLE_INTERVAL_SECONDS: Double = 1.0 / 35.0
    private const val SAMPLE_CAPACITY: Int = 360
    private const val TELEMETRY_INTERVAL_NANOS: Long = 50_000_000L
    private const val ACCUMULATOR_EPS: Double = 1e-12
    private const val NO_FRAME_TIME: Long = -1L
    private const val MIN_AXIS_SCALE: Double = 0.5
    private const val DEG_TO_RAD: Double = PI / 180.0
    private const val RAD_TO_DEG: Double = 180.0 / PI
  }
}

/** ViewModel wrapper owning [LissajousFiguresController] across configuration changes. */
class LissajousFiguresViewModel : ViewModel() {
  val controller: LissajousFiguresController = LissajousFiguresController()
}
