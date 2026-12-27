package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.CoupledOscillatorsEngine
import com.example.physics.waves.CoupledOscillatorsParameters
import com.example.physics.waves.CoupledOscillatorsSnapshot
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One-tap educational configuration presets for the W16 Coupled Oscillators mode. */
enum class CoupledOscillatorsPreset(val testTag: String) {
  EQUAL_SYMMETRIC("w16_preset_equal"),
  ASYMMETRIC("w16_preset_asymmetric"),
  PURE_MODE_1("w16_preset_mode1"),
  PURE_MODE_2("w16_preset_mode2"),
}

/** Immutable UI state for the W16 Coupled Oscillators learning experiment. */
data class CoupledOscillatorsUiState(
  val playbackState: ShmPlaybackState,
  val mass1Kg: Double,
  val mass2Kg: Double,
  val spring1NPerM: Double,
  val spring2NPerM: Double,
  val spring3NPerM: Double,
  val initialX1M: Double,
  val initialX2M: Double,
  val initialV1MPerS: Double,
  val initialV2MPerS: Double,
  val showModeOverlay: Boolean,
  val isEquationsExpanded: Boolean,
  val snapshot: CoupledOscillatorsSnapshot,
  val amplitudeScaleM: Double,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing fixed-step playback, bounded dual-trace `(t, x₁, x₂)`
 * history (reusing [CoupledSampleBuffer]), and throttled telemetry for [CoupledOscillatorsEngine].
 */
class CoupledOscillatorsController(
  initialParameters: CoupledOscillatorsParameters = CoupledOscillatorsParameters.equalSymmetric(),
) {
  val engine: CoupledOscillatorsEngine = CoupledOscillatorsEngine(initialParameters)
  val sampleBuffer: CoupledSampleBuffer = CoupledSampleBuffer()

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0
  private var sampleAccumulator: Double = 0.0

  private var showModeOverlay: Boolean = true
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(engine.snapshot(), errorMessage = null))
  val uiState: StateFlow<CoupledOscillatorsUiState> = _uiState.asStateFlow()

  init {
    sampleBuffer.append(0.0, engine.displacement1M, engine.displacement2M)
  }

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    if (playbackState == ShmPlaybackState.READY) {
      sampleBuffer.clear()
      sampleBuffer.append(0.0, engine.displacement1M, engine.displacement2M)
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
    sampleBuffer.clear()
    sampleBuffer.append(0.0, engine.displacement1M, engine.displacement2M)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyPreset(preset: CoupledOscillatorsPreset) {
    val next = when (preset) {
      CoupledOscillatorsPreset.EQUAL_SYMMETRIC -> CoupledOscillatorsParameters.equalSymmetric()
      CoupledOscillatorsPreset.ASYMMETRIC -> CoupledOscillatorsParameters.asymmetric()
      CoupledOscillatorsPreset.PURE_MODE_1 -> CoupledOscillatorsParameters.pureMode(engine.parameters, modeIndex = 1, peakDisplacementM = 0.6)
      CoupledOscillatorsPreset.PURE_MODE_2 -> CoupledOscillatorsParameters.pureMode(engine.parameters, modeIndex = 2, peakDisplacementM = 0.6)
    }
    configureParameters(next)
  }

  fun applyParameters(
    mass1Kg: Double = engine.parameters.mass1Kg,
    mass2Kg: Double = engine.parameters.mass2Kg,
    spring1NPerM: Double = engine.parameters.spring1NPerM,
    spring2NPerM: Double = engine.parameters.spring2NPerM,
    spring3NPerM: Double = engine.parameters.spring3NPerM,
    initialX1M: Double = engine.parameters.initialX1M,
    initialX2M: Double = engine.parameters.initialX2M,
    initialV1MPerS: Double = engine.parameters.initialV1MPerS,
    initialV2MPerS: Double = engine.parameters.initialV2MPerS,
  ) {
    val next = try {
      CoupledOscillatorsParameters(
        mass1Kg = mass1Kg.coerceIn(CoupledControlRanges.MIN_MASS_KG, CoupledControlRanges.MAX_MASS_KG),
        mass2Kg = mass2Kg.coerceIn(CoupledControlRanges.MIN_MASS_KG, CoupledControlRanges.MAX_MASS_KG),
        spring1NPerM = spring1NPerM.coerceIn(CoupledControlRanges.MIN_SPRING_N_PER_M, CoupledControlRanges.MAX_SPRING_N_PER_M),
        spring2NPerM = spring2NPerM.coerceIn(CoupledControlRanges.MIN_COUPLING_N_PER_M, CoupledControlRanges.MAX_COUPLING_N_PER_M),
        spring3NPerM = spring3NPerM.coerceIn(CoupledControlRanges.MIN_SPRING_N_PER_M, CoupledControlRanges.MAX_SPRING_N_PER_M),
        initialX1M = initialX1M.coerceIn(CoupledControlRanges.MIN_DISPLACEMENT_M, CoupledControlRanges.MAX_DISPLACEMENT_M),
        initialX2M = initialX2M.coerceIn(CoupledControlRanges.MIN_DISPLACEMENT_M, CoupledControlRanges.MAX_DISPLACEMENT_M),
        initialV1MPerS = initialV1MPerS.coerceIn(CoupledControlRanges.MIN_VELOCITY_M_PER_S, CoupledControlRanges.MAX_VELOCITY_M_PER_S),
        initialV2MPerS = initialV2MPerS.coerceIn(CoupledControlRanges.MIN_VELOCITY_M_PER_S, CoupledControlRanges.MAX_VELOCITY_M_PER_S),
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid coupled oscillator parameters")
      return
    }
    configureParameters(next)
  }

  private fun configureParameters(next: CoupledOscillatorsParameters) {
    try {
      engine.configure(next)
      playbackState = ShmPlaybackState.READY
      lastFrameNanos = NO_FRAME_TIME
      lastTelemetryNanos = NO_FRAME_TIME
      accumulatedSeconds = 0.0
      sampleAccumulator = 0.0
      sampleBuffer.clear()
      sampleBuffer.append(0.0, engine.displacement1M, engine.displacement2M)
      bumpCanvasTick()
      publishState(errorMessage = null)
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid coupled oscillator parameters")
    }
  }

  fun setShowModeOverlay(enabled: Boolean) {
    if (showModeOverlay == enabled) return
    showModeOverlay = enabled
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
        publishState(errorMessage = "Simulation paused: numerical step failed")
        return
      }
      accumulatedSeconds -= FIXED_DT
      sampleAccumulator += FIXED_DT
      if (sampleAccumulator + ACCUMULATOR_EPS >= SAMPLE_INTERVAL_SECONDS) {
        sampleAccumulator = 0.0
        sampleBuffer.append(engine.simulationTimeSeconds, engine.displacement1M, engine.displacement2M)
      }
      steps++
      stepped = true
    }

    if (steps == MAX_STEPS_PER_FRAME && accumulatedSeconds > FIXED_DT) {
      accumulatedSeconds = 0.0
    }

    if (stepped) {
      bumpCanvasTick()
      if (lastTelemetryNanos == NO_FRAME_TIME || frameTimeNanos - lastTelemetryNanos >= TELEMETRY_INTERVAL_NANOS) {
        lastTelemetryNanos = frameTimeNanos
        publishState(errorMessage = null)
      }
    }
  }

  private fun computeAmplitudeScale(snapshot: CoupledOscillatorsSnapshot): Double {
    val m1 = snapshot.eigenSolution.mode1
    val m2 = snapshot.eigenSolution.mode2
    val bound1 = abs(m1.phi1) * m1.modalAmplitude + abs(m2.phi1) * m2.modalAmplitude
    val bound2 = abs(m1.phi2) * m1.modalAmplitude + abs(m2.phi2) * m2.modalAmplitude
    return max(max(bound1, bound2), 0.35)
  }

  private fun bumpCanvasTick() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publishState(errorMessage: String?) {
    _uiState.value = buildUiState(engine.snapshot(), errorMessage = errorMessage)
  }

  private fun buildUiState(
    snapshot: CoupledOscillatorsSnapshot,
    errorMessage: String?,
  ): CoupledOscillatorsUiState {
    val p = engine.parameters
    return CoupledOscillatorsUiState(
      playbackState = playbackState,
      mass1Kg = p.mass1Kg,
      mass2Kg = p.mass2Kg,
      spring1NPerM = p.spring1NPerM,
      spring2NPerM = p.spring2NPerM,
      spring3NPerM = p.spring3NPerM,
      initialX1M = p.initialX1M,
      initialX2M = p.initialX2M,
      initialV1MPerS = p.initialV1MPerS,
      initialV2MPerS = p.initialV2MPerS,
      showModeOverlay = showModeOverlay,
      isEquationsExpanded = isEquationsExpanded,
      snapshot = snapshot,
      amplitudeScaleM = computeAmplitudeScale(snapshot),
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 120.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 12
    const val TELEMETRY_INTERVAL_NANOS: Long = 83_000_000L
    const val SAMPLE_INTERVAL_SECONDS: Double = 1.0 / 60.0
    private const val ACCUMULATOR_EPS: Double = 1e-9
    private const val NO_FRAME_TIME: Long = -1L
  }
}

/** Configuration-change surviving holder for [CoupledOscillatorsController]. */
class CoupledOscillatorsViewModel : ViewModel() {
  val controller: CoupledOscillatorsController = CoupledOscillatorsController()
}
