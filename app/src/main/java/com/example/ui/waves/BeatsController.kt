package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.BeatsEngine
import com.example.physics.waves.BeatsParameters
import com.example.physics.waves.BeatsSample
import com.example.physics.waves.BeatsSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI

/** One-tap pedagogical presets for W19 Beats. */
enum class BeatsPreset(val testTag: String) {
  SLOW_BEATS("w19_preset_slow"),
  FAST_BEATS("w19_preset_fast"),
  UNEQUAL_AMPLITUDES("w19_preset_unequal"),
  IDENTICAL_FREQ("w19_preset_identical"),
  NEARLY_IDENTICAL("w19_preset_near"),
  DESTRUCTIVE_PHASE("w19_preset_destructive"),
}

/** Validated slider ranges for W19 Beats controls (frequencies in Hz). */
object BeatsControlRanges {
  const val MIN_AMPLITUDE_M = 0.0
  const val MAX_AMPLITUDE_M = 1.5
  const val MIN_FREQ_HZ = 1.0
  const val MAX_FREQ_HZ = 12.0
  const val MIN_PHASE_DEG = -180.0
  const val MAX_PHASE_DEG = 180.0
}

/** Immutable UI state for W19 Beats. */
data class BeatsUiState(
  val playbackState: ShmPlaybackState,
  val amplitude1M: Double,
  val amplitude2M: Double,
  val frequency1Hz: Double,
  val frequency2Hz: Double,
  val phase1Deg: Double,
  val phase2Deg: Double,
  val showEnvelope: Boolean,
  val showSignedEnvelope: Boolean,
  val isEquationsExpanded: Boolean,
  val windowStartSeconds: Double,
  val windowEndSeconds: Double,
  val windowSamples: List<BeatsSample>,
  val amplitudeScaleM: Double,
  val snapshot: BeatsSnapshot,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing deterministic looping window playback and pre-sampled
 * analytical waveforms for [BeatsEngine].
 */
class BeatsController(
  initialParameters: BeatsParameters = BeatsParameters.slowBeats(),
) {
  val engine: BeatsEngine = BeatsEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var showEnvelope: Boolean = true
  private var showSignedEnvelope: Boolean = true
  private var isEquationsExpanded: Boolean = false

  private var windowDurationSeconds: Double = computeWindowDuration(engine)
  private var windowSamples: List<BeatsSample> = engine.sampleWindow(0.0, windowDurationSeconds, SAMPLE_COUNT)

  private val _uiState = MutableStateFlow(buildUiState(engine.snapshot(), errorMessage = null))
  val uiState: StateFlow<BeatsUiState> = _uiState.asStateFlow()

  val windowEndSeconds: Double get() = windowDurationSeconds

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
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
    engine.reset()
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyPreset(preset: BeatsPreset) {
    val next = when (preset) {
      BeatsPreset.SLOW_BEATS -> BeatsParameters.slowBeats()
      BeatsPreset.FAST_BEATS -> BeatsParameters.fastBeats()
      BeatsPreset.UNEQUAL_AMPLITUDES -> BeatsParameters.unequalAmplitudes()
      BeatsPreset.IDENTICAL_FREQ -> BeatsParameters.identicalFrequencies()
      BeatsPreset.NEARLY_IDENTICAL -> BeatsParameters.nearlyIdentical()
      BeatsPreset.DESTRUCTIVE_PHASE -> BeatsParameters.destructivePhase()
    }
    configureParameters(next)
  }

  fun applyParameters(
    amplitude1M: Double = engine.parameters.amplitude1M,
    amplitude2M: Double = engine.parameters.amplitude2M,
    frequency1Hz: Double = engine.parameters.frequency1Hz,
    frequency2Hz: Double = engine.parameters.frequency2Hz,
    phase1Deg: Double = engine.parameters.phase1Rad * RAD_TO_DEG,
    phase2Deg: Double = engine.parameters.phase2Rad * RAD_TO_DEG,
  ) {
    val r = BeatsControlRanges
    val next = try {
      BeatsParameters(
        amplitude1M = amplitude1M.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        amplitude2M = amplitude2M.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        frequency1Hz = frequency1Hz.coerceIn(r.MIN_FREQ_HZ, r.MAX_FREQ_HZ),
        frequency2Hz = frequency2Hz.coerceIn(r.MIN_FREQ_HZ, r.MAX_FREQ_HZ),
        phase1Rad = phase1Deg.coerceIn(r.MIN_PHASE_DEG, r.MAX_PHASE_DEG) * DEG_TO_RAD,
        phase2Rad = phase2Deg.coerceIn(r.MIN_PHASE_DEG, r.MAX_PHASE_DEG) * DEG_TO_RAD,
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid beats parameters")
      return
    }
    configureParameters(next)
  }

  private fun configureParameters(next: BeatsParameters) {
    try {
      engine.configure(next)
      windowDurationSeconds = computeWindowDuration(engine)
      windowSamples = engine.sampleWindow(0.0, windowDurationSeconds, SAMPLE_COUNT)
      playbackState = ShmPlaybackState.READY
      lastFrameNanos = NO_FRAME_TIME
      lastTelemetryNanos = NO_FRAME_TIME
      accumulatedSeconds = 0.0
      bumpCanvasTick()
      publishState(errorMessage = null)
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid beats parameters")
    }
  }

  fun setShowEnvelope(enabled: Boolean) {
    if (showEnvelope == enabled) return
    showEnvelope = enabled
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setShowSignedEnvelope(enabled: Boolean) {
    if (showSignedEnvelope == enabled) return
    showSignedEnvelope = enabled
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
      if (engine.simulationTimeSeconds >= windowDurationSeconds) {
        engine.reset()
      }
      accumulatedSeconds -= FIXED_DT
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
    snapshot: BeatsSnapshot,
    errorMessage: String?,
  ): BeatsUiState {
    val p = engine.parameters
    val scale = (p.amplitude1M + p.amplitude2M).coerceAtLeast(MIN_AMPLITUDE_SCALE_M)
    return BeatsUiState(
      playbackState = playbackState,
      amplitude1M = p.amplitude1M,
      amplitude2M = p.amplitude2M,
      frequency1Hz = p.frequency1Hz,
      frequency2Hz = p.frequency2Hz,
      phase1Deg = p.phase1Rad * RAD_TO_DEG,
      phase2Deg = p.phase2Rad * RAD_TO_DEG,
      showEnvelope = showEnvelope,
      showSignedEnvelope = showSignedEnvelope,
      isEquationsExpanded = isEquationsExpanded,
      windowStartSeconds = 0.0,
      windowEndSeconds = windowDurationSeconds,
      windowSamples = windowSamples,
      amplitudeScaleM = scale,
      snapshot = snapshot,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 120.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 8
    private const val SAMPLE_COUNT: Int = 420
    private const val TELEMETRY_INTERVAL_NANOS: Long = 50_000_000L
    private const val ACCUMULATOR_EPS: Double = 1e-12
    private const val NO_FRAME_TIME: Long = -1L
    private const val MIN_AMPLITUDE_SCALE_M: Double = 0.5
    private const val DEG_TO_RAD: Double = PI / 180.0
    private const val RAD_TO_DEG: Double = 180.0 / PI

    private fun computeWindowDuration(engine: BeatsEngine): Double {
      val tb = engine.analysis.beatPeriodSeconds
      return if (tb != null && tb.isFinite()) {
        (2.0 * tb).coerceIn(2.0, 6.0)
      } else {
        1.5
      }
    }
  }
}

/** ViewModel wrapper owning [BeatsController] across configuration changes. */
class BeatsViewModel : ViewModel() {
  val controller: BeatsController = BeatsController()
}
