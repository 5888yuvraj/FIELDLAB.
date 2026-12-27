package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.physics.waves.WaveDisplacementPhaseEngine
import com.example.physics.waves.WaveDisplacementPhaseParameters
import com.example.physics.waves.WaveDisplacementSample
import com.example.physics.waves.WavePhaseDifferenceAnalysis
import com.example.physics.waves.WavePhaseRelation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI

/** Six focused presets for W24 Wave Displacement and Phase. */
enum class WaveDisplacementPhasePreset(val testTag: String) {
  IN_PHASE("w24_preset_in_phase"),
  OPPOSITE_PHASE("w24_preset_opposite"),
  QUADRATURE("w24_preset_quadrature"),
  INTERMEDIATE("w24_preset_intermediate"),
  LEFT_TRAVELING("w24_preset_left"),
  HALF_LAMBDA_PATH("w24_preset_half_lambda"),
}

/** Validated SI ranges for W24 controls. */
object WaveDisplacementPhaseControlRanges {
  const val MEDIUM_START_M = 0.0
  const val MEDIUM_END_M = 8.0
  const val MIN_AMPLITUDE_M = 0.0
  const val MAX_AMPLITUDE_M = 1.0
  const val MIN_WAVELENGTH_M = 1.5
  const val MAX_WAVELENGTH_M = 8.0
  const val MIN_FREQUENCY_HZ = 0.1
  const val MAX_FREQUENCY_HZ = 2.0
  const val MIN_PHASE_DEG = -180.0
  const val MAX_PHASE_DEG = 180.0
  const val MIN_TIME_OFFSET_S = 0.0
  const val MAX_TIME_OFFSET_S = 2.0
}

/** Immutable UI state for W24 Wave Displacement and Phase. */
data class WaveDisplacementPhaseUiState(
  val playbackState: ShmPlaybackState,
  val amplitude1M: Double,
  val amplitude2M: Double,
  val wavelengthM: Double,
  val frequencyHz: Double,
  val periodSeconds: Double,
  val waveNumberRadPerM: Double,
  val angularFrequencyRadPerS: Double,
  val waveSpeedMPerS: Double,
  val phase1Deg: Double,
  val phase2Deg: Double,
  val direction: WavePropagationDirection,
  val selectedX1M: Double,
  val selectedX2M: Double,
  val timeOffsetSeconds: Double,
  val showTwoWaveComparison: Boolean,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val timeSeconds: Double,
  val sample1: WaveDisplacementSample,
  val sample2: WaveDisplacementSample,
  val phaseAnalysis: WavePhaseDifferenceAnalysis,
  val wavePhaseRelation: WavePhaseRelation,
  val resultantAmplitudeM: Double,
  val resultantPhaseDeg: Double,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing deterministic fixed-step playback and throttled telemetry
 * for [WaveDisplacementPhaseEngine].
 */
class WaveDisplacementPhaseController(
  initialParameters: WaveDisplacementPhaseParameters = WaveDisplacementPhaseParameters.intermediate(),
) {
  val engine: WaveDisplacementPhaseEngine = WaveDisplacementPhaseEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var selectedX1M: Double = 1.6
  private var selectedX2M: Double = 3.6
  private var timeOffsetSeconds: Double = 0.5
  private var showTwoWaveComparison: Boolean = true
  private var playbackSpeed: Double = 1.0
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<WaveDisplacementPhaseUiState> = _uiState.asStateFlow()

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

  fun applyPreset(preset: WaveDisplacementPhasePreset) {
    val next = when (preset) {
      WaveDisplacementPhasePreset.IN_PHASE -> {
        selectedX1M = 1.0; selectedX2M = 5.0; showTwoWaveComparison = true
        WaveDisplacementPhaseParameters.inPhase()
      }
      WaveDisplacementPhasePreset.OPPOSITE_PHASE -> {
        selectedX1M = 1.0; selectedX2M = 3.0; showTwoWaveComparison = true
        WaveDisplacementPhaseParameters.oppositePhase()
      }
      WaveDisplacementPhasePreset.QUADRATURE -> {
        selectedX1M = 1.0; selectedX2M = 2.0; showTwoWaveComparison = true
        WaveDisplacementPhaseParameters.quadrature()
      }
      WaveDisplacementPhasePreset.INTERMEDIATE -> {
        selectedX1M = 1.6; selectedX2M = 3.6; showTwoWaveComparison = true
        WaveDisplacementPhaseParameters.intermediate()
      }
      WaveDisplacementPhasePreset.LEFT_TRAVELING -> {
        selectedX1M = 1.5; selectedX2M = 3.5; showTwoWaveComparison = true
        WaveDisplacementPhaseParameters.leftTraveling()
      }
      WaveDisplacementPhasePreset.HALF_LAMBDA_PATH -> {
        selectedX1M = 1.0; selectedX2M = 3.0; showTwoWaveComparison = false
        WaveDisplacementPhaseParameters.pathDifferenceHalfLambda()
      }
    }
    configure(next)
  }

  fun applyParameters(
    amplitude1M: Double = engine.parameters.amplitude1M,
    amplitude2M: Double = engine.parameters.amplitude2M,
    wavelengthM: Double = engine.parameters.wavelengthM,
    frequencyHz: Double = engine.parameters.frequencyHz,
    phase1Deg: Double = engine.parameters.phase1Rad * RAD_TO_DEG,
    phase2Deg: Double = engine.parameters.phase2Rad * RAD_TO_DEG,
    direction: WavePropagationDirection = engine.parameters.direction,
  ) {
    val r = WaveDisplacementPhaseControlRanges
    val next = try {
      WaveDisplacementPhaseParameters(
        amplitude1M = amplitude1M.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        amplitude2M = amplitude2M.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        wavelengthM = wavelengthM.coerceIn(r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M),
        frequencyHz = frequencyHz.coerceIn(r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ),
        phase1Rad = phase1Deg.coerceIn(r.MIN_PHASE_DEG, r.MAX_PHASE_DEG) * DEG_TO_RAD,
        phase2Rad = phase2Deg.coerceIn(r.MIN_PHASE_DEG, r.MAX_PHASE_DEG) * DEG_TO_RAD,
        direction = direction,
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid parameters")
      return
    }
    configure(next)
  }

  fun setSelectedX1M(xM: Double) {
    selectedX1M = xM.coerceIn(WaveDisplacementPhaseControlRanges.MEDIUM_START_M, WaveDisplacementPhaseControlRanges.MEDIUM_END_M)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setSelectedX2M(xM: Double) {
    selectedX2M = xM.coerceIn(WaveDisplacementPhaseControlRanges.MEDIUM_START_M, WaveDisplacementPhaseControlRanges.MEDIUM_END_M)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setTimeOffsetSeconds(dt: Double) {
    timeOffsetSeconds = dt.coerceIn(WaveDisplacementPhaseControlRanges.MIN_TIME_OFFSET_S, WaveDisplacementPhaseControlRanges.MAX_TIME_OFFSET_S)
    publishState(errorMessage = null)
  }

  fun toggleTwoWaveComparison() {
    showTwoWaveComparison = !showTwoWaveComparison
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setPlaybackSpeed(speed: Double) {
    playbackSpeed = speed.coerceIn(0.25, 3.0)
    _uiState.update { it.copy(playbackSpeed = playbackSpeed) }
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    _uiState.update { it.copy(isEquationsExpanded = isEquationsExpanded) }
  }

  private fun configure(next: WaveDisplacementPhaseParameters) {
    val wasRunning = playbackState == ShmPlaybackState.RUNNING
    engine.configure(next)
    playbackState = if (wasRunning) ShmPlaybackState.RUNNING else ShmPlaybackState.READY
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    bumpCanvasTick()
    publishState(errorMessage = null)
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
        publishState(errorMessage = "Paused: invalid time step")
        return
      }
      if (engine.timeSeconds >= WRAP_TIME_SECONDS) {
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
    _uiState.value = buildUiState(errorMessage)
  }

  private fun buildUiState(errorMessage: String?): WaveDisplacementPhaseUiState {
    val p = engine.parameters
    val t = engine.timeSeconds
    return WaveDisplacementPhaseUiState(
      playbackState = playbackState,
      amplitude1M = p.amplitude1M,
      amplitude2M = p.amplitude2M,
      wavelengthM = p.wavelengthM,
      frequencyHz = p.frequencyHz,
      periodSeconds = p.periodSeconds,
      waveNumberRadPerM = p.waveNumberRadPerM,
      angularFrequencyRadPerS = p.angularFrequencyRadPerS,
      waveSpeedMPerS = p.waveSpeedMPerS,
      phase1Deg = p.phase1Rad * RAD_TO_DEG,
      phase2Deg = p.phase2Rad * RAD_TO_DEG,
      direction = p.direction,
      selectedX1M = selectedX1M,
      selectedX2M = selectedX2M,
      timeOffsetSeconds = timeOffsetSeconds,
      showTwoWaveComparison = showTwoWaveComparison,
      playbackSpeed = playbackSpeed,
      isEquationsExpanded = isEquationsExpanded,
      timeSeconds = t,
      sample1 = engine.evaluate(selectedX1M, t),
      sample2 = engine.evaluate(selectedX2M, t),
      phaseAnalysis = engine.analyzePhaseDifference(selectedX1M, selectedX2M, t, t + timeOffsetSeconds),
      wavePhaseRelation = p.wavePhaseRelation,
      resultantAmplitudeM = p.resultantAmplitudeM,
      resultantPhaseDeg = p.resultantPhaseRad * RAD_TO_DEG,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 120.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 10
    private const val WRAP_TIME_SECONDS: Double = 120.0
    private const val TELEMETRY_INTERVAL_NANOS: Long = 50_000_000L
    private const val ACCUMULATOR_EPS: Double = 1e-12
    private const val NO_FRAME_TIME: Long = -1L
    private const val DEG_TO_RAD: Double = PI / 180.0
    private const val RAD_TO_DEG: Double = 180.0 / PI
  }
}

/** ViewModel wrapper owning [WaveDisplacementPhaseController] across configuration changes. */
class WaveDisplacementPhaseViewModel : ViewModel() {
  val controller: WaveDisplacementPhaseController = WaveDisplacementPhaseController()
}
