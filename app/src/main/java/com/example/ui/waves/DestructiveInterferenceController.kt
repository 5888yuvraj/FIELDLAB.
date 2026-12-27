package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.DarkFringeLocation
import com.example.physics.waves.DestructiveCancellationState
import com.example.physics.waves.DestructiveInterferenceEngine
import com.example.physics.waves.DestructiveInterferenceParameters
import com.example.physics.waves.FringeSpacingComparison
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Six focused presets for W34 — Destructive Interference (Curriculum W52). */
enum class DestructivePreset(val testTag: String) {
  COMPLETE("w34_preset_complete"),
  UNEQUAL("w34_preset_unequal"),
  PARTIAL("w34_preset_partial"),
  FIRST_ORDER("w34_preset_order_1"),
  WIDE_SPACING("w34_preset_wide"),
  INCOHERENT("w34_preset_incoherent"),
}

/** Validated SI slider ranges for W34 controls. */
object DestructiveControlRanges {
  const val MIN_PHASE_DEV_DEG = -180.0
  const val MAX_PHASE_DEV_DEG = 180.0
  const val MIN_WAVELENGTH_M = 0.40
  const val MAX_WAVELENGTH_M = 1.80
  const val MIN_SEPARATION_M = 0.80
  const val MAX_SEPARATION_M = 4.40
  const val MIN_SCREEN_DISTANCE_M = 6.0
  const val MAX_SCREEN_DISTANCE_M = 36.0
  const val MIN_AMPLITUDE_M = 0.0
  const val MAX_AMPLITUDE_M = 1.0
  const val MIN_ORDER_M = -3
  const val MAX_ORDER_M = 3
}

/** Immutable UI state for W34 — Destructive Interference. */
data class DestructiveInterferenceUiState(
  val playbackState: ShmPlaybackState,
  val timeSeconds: Double,
  val wavelengthM: Double,
  val sourceSeparationM: Double,
  val screenDistanceM: Double,
  val amplitude1M: Double,
  val amplitude2M: Double,
  val phaseDeviationDeg: Double,
  val wrappedDeviationDeg: Double,
  val targetOrderM: Int,
  val targetPathDifferenceM: Double,
  val isCoherent: Boolean,
  val isEqualAmplitude: Boolean,
  val cancellationState: DestructiveCancellationState,
  val idealMinResidualAmplitudeM: Double,
  val actualResultantAmplitudeM: Double,
  val idealMinIntensity: Double,
  val actualIntensity: Double,
  val incoherentBaselineIntensity: Double,
  val maxPossibleIntensity: Double,
  val amplitudeCancellationDepth: Double,
  val intensityCancellationDepth: Double,
  val smallAngleFringeSpacingM: Double?,
  val isFarFieldSmallAngleValid: Boolean,
  val selectedFringe: DarkFringeLocation?,
  val darkFringes: List<DarkFringeLocation>,
  val showEqualComparison: Boolean,
  val spacingComparison: FringeSpacingComparison,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing playback, presets, phase deviation, cancellation depth,
 * and dark-fringe comparison for [DestructiveInterferenceEngine].
 */
class DestructiveInterferenceController(
  initialParameters: DestructiveInterferenceParameters = DestructiveInterferenceParameters.completeCancellation(),
) {
  val engine: DestructiveInterferenceEngine = DestructiveInterferenceEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var showEqualComparison: Boolean = true
  private var referenceParameters: DestructiveInterferenceParameters = DestructiveInterferenceParameters.completeCancellation()
  private var playbackSpeed: Double = 1.0
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<DestructiveInterferenceUiState> = _uiState.asStateFlow()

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

  fun applyPreset(preset: DestructivePreset) {
    val next = when (preset) {
      DestructivePreset.COMPLETE -> {
        referenceParameters = DestructiveInterferenceParameters.unequalResidual()
        DestructiveInterferenceParameters.completeCancellation()
      }
      DestructivePreset.UNEQUAL -> {
        referenceParameters = DestructiveInterferenceParameters.completeCancellation()
        showEqualComparison = true
        DestructiveInterferenceParameters.unequalResidual()
      }
      DestructivePreset.PARTIAL -> DestructiveInterferenceParameters.partialCancellation()
      DestructivePreset.FIRST_ORDER -> DestructiveInterferenceParameters.firstOrderDark()
      DestructivePreset.WIDE_SPACING -> {
        referenceParameters = DestructiveInterferenceParameters.completeCancellation()
        DestructiveInterferenceParameters.wideDarkSpacing()
      }
      DestructivePreset.INCOHERENT -> DestructiveInterferenceParameters.incoherentNoNull()
    }
    engine.configure(next, resetTime = true)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyParameters(
    wavelengthM: Double = engine.parameters.wavelengthM,
    sourceSeparationM: Double = engine.parameters.sourceSeparationM,
    screenDistanceM: Double = engine.parameters.screenDistanceM,
    amplitude1M: Double = engine.parameters.amplitude1M,
    amplitude2M: Double = engine.parameters.amplitude2M,
    phaseDeviationDeg: Double = engine.parameters.phaseDeviationDeg,
    targetOrderM: Int = engine.parameters.targetOrderM,
    isCoherent: Boolean = engine.parameters.isCoherent,
  ) {
    val r = DestructiveControlRanges
    val next = try {
      engine.parameters.copy(
        wavelengthM = wavelengthM.coerceIn(r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M),
        sourceSeparationM = sourceSeparationM.coerceIn(r.MIN_SEPARATION_M, r.MAX_SEPARATION_M),
        screenDistanceM = screenDistanceM.coerceIn(r.MIN_SCREEN_DISTANCE_M, r.MAX_SCREEN_DISTANCE_M),
        amplitude1M = amplitude1M.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        amplitude2M = amplitude2M.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        phaseDeviationDeg = phaseDeviationDeg.coerceIn(r.MIN_PHASE_DEV_DEG, r.MAX_PHASE_DEV_DEG),
        targetOrderM = targetOrderM.coerceIn(r.MIN_ORDER_M, r.MAX_ORDER_M),
        isCoherent = isCoherent,
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid parameters")
      return
    }
    engine.configure(next, resetTime = false)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setShowEqualComparison(show: Boolean) {
    showEqualComparison = show
    publishState(errorMessage = null)
  }

  fun setPlaybackSpeed(speed: Double) {
    playbackSpeed = speed.coerceIn(0.25, 2.5)
    _uiState.update { it.copy(playbackSpeed = playbackSpeed) }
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

  private fun buildUiState(errorMessage: String?): DestructiveInterferenceUiState {
    val p = engine.parameters
    return DestructiveInterferenceUiState(
      playbackState = playbackState,
      timeSeconds = engine.timeSeconds,
      wavelengthM = p.wavelengthM,
      sourceSeparationM = p.sourceSeparationM,
      screenDistanceM = p.screenDistanceM,
      amplitude1M = p.amplitude1M,
      amplitude2M = p.amplitude2M,
      phaseDeviationDeg = p.phaseDeviationDeg,
      wrappedDeviationDeg = p.wrappedDeviationDeg,
      targetOrderM = p.targetOrderM,
      targetPathDifferenceM = p.targetPathDifferenceM,
      isCoherent = p.isCoherent,
      isEqualAmplitude = p.isEqualAmplitude,
      cancellationState = p.cancellationState,
      idealMinResidualAmplitudeM = p.idealMinResidualAmplitudeM,
      actualResultantAmplitudeM = p.actualResultantAmplitudeM,
      idealMinIntensity = p.idealMinIntensity,
      actualIntensity = p.actualIntensity,
      incoherentBaselineIntensity = p.incoherentBaselineIntensity,
      maxPossibleIntensity = p.maxPossibleIntensity,
      amplitudeCancellationDepth = p.amplitudeCancellationDepth,
      intensityCancellationDepth = p.intensityCancellationDepth,
      smallAngleFringeSpacingM = p.smallAngleFringeSpacingM,
      isFarFieldSmallAngleValid = p.isFarFieldSmallAngleValid,
      selectedFringe = engine.selectedDarkFringe(),
      darkFringes = engine.darkFringes(),
      showEqualComparison = showEqualComparison,
      spacingComparison = engine.compareSpacingWith(referenceParameters),
      playbackSpeed = playbackSpeed,
      isEquationsExpanded = isEquationsExpanded,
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
  }
}

/** ViewModel wrapper owning [DestructiveInterferenceController] across configuration changes. */
class DestructiveInterferenceViewModel : ViewModel() {
  val controller: DestructiveInterferenceController = DestructiveInterferenceController()
}
