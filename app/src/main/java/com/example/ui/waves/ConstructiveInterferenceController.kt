package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.BrightFringeLocation
import com.example.physics.waves.ConstructiveAlignmentState
import com.example.physics.waves.ConstructiveInterferenceEngine
import com.example.physics.waves.ConstructiveInterferenceParameters
import com.example.physics.waves.FringeSpacingComparison
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Six focused presets for W33 — Constructive Interference (Curriculum W51). */
enum class ConstructivePreset(val testTag: String) {
  PERFECT_EQUAL("w33_preset_perfect"),
  PARTIAL_SLIP("w33_preset_partial"),
  UNEQUAL_EXACT("w33_preset_unequal"),
  FIRST_ORDER("w33_preset_order_1"),
  WIDE_SPACING("w33_preset_wide"),
  INCOHERENT("w33_preset_incoherent"),
}

/** Validated SI slider ranges for W33 controls. */
object ConstructiveControlRanges {
  const val MIN_PHASE_ERROR_DEG = -180.0
  const val MAX_PHASE_ERROR_DEG = 180.0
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

/** Immutable UI state for W33 — Constructive Interference. */
data class ConstructiveInterferenceUiState(
  val playbackState: ShmPlaybackState,
  val timeSeconds: Double,
  val wavelengthM: Double,
  val sourceSeparationM: Double,
  val screenDistanceM: Double,
  val amplitude1M: Double,
  val amplitude2M: Double,
  val phaseErrorDeg: Double,
  val wrappedPhaseErrorDeg: Double,
  val targetOrderM: Int,
  val targetPathDifferenceM: Double,
  val isCoherent: Boolean,
  val isEqualAmplitude: Boolean,
  val alignmentState: ConstructiveAlignmentState,
  val idealMaxAmplitudeM: Double,
  val actualResultantAmplitudeM: Double,
  val amplitudeAlignmentFraction: Double,
  val incoherentBaselineIntensity: Double,
  val idealMaxIntensity: Double,
  val actualIntensity: Double,
  val enhancementOverIncoherent: Double,
  val equalAmplitudeFactorOverI0: Double?,
  val smallAngleFringeSpacingM: Double?,
  val isFarFieldSmallAngleValid: Boolean,
  val selectedFringe: BrightFringeLocation?,
  val brightFringes: List<BrightFringeLocation>,
  val showComparison: Boolean,
  val referenceParameters: ConstructiveInterferenceParameters,
  val spacingComparison: FringeSpacingComparison,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing playback, presets, phase-alignment control,
 * and fringe-spacing comparison for [ConstructiveInterferenceEngine].
 */
class ConstructiveInterferenceController(
  initialParameters: ConstructiveInterferenceParameters = ConstructiveInterferenceParameters.perfectEqual(),
) {
  val engine: ConstructiveInterferenceEngine = ConstructiveInterferenceEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var showComparison: Boolean = true
  private var referenceParameters: ConstructiveInterferenceParameters = ConstructiveInterferenceParameters.wideBrightSpacing()
  private var playbackSpeed: Double = 1.0
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<ConstructiveInterferenceUiState> = _uiState.asStateFlow()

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

  fun applyPreset(preset: ConstructivePreset) {
    val next = when (preset) {
      ConstructivePreset.PERFECT_EQUAL -> {
        referenceParameters = ConstructiveInterferenceParameters.wideBrightSpacing()
        ConstructiveInterferenceParameters.perfectEqual()
      }
      ConstructivePreset.PARTIAL_SLIP -> ConstructiveInterferenceParameters.partialAlignment()
      ConstructivePreset.UNEQUAL_EXACT -> ConstructiveInterferenceParameters.unequalAligned()
      ConstructivePreset.FIRST_ORDER -> ConstructiveInterferenceParameters.firstOrderBright()
      ConstructivePreset.WIDE_SPACING -> {
        referenceParameters = ConstructiveInterferenceParameters.perfectEqual()
        showComparison = true
        ConstructiveInterferenceParameters.wideBrightSpacing()
      }
      ConstructivePreset.INCOHERENT -> ConstructiveInterferenceParameters.incoherentBaseline()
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
    phaseErrorDeg: Double = engine.parameters.phaseErrorDeg,
    targetOrderM: Int = engine.parameters.targetOrderM,
    isCoherent: Boolean = engine.parameters.isCoherent,
  ) {
    val r = ConstructiveControlRanges
    val next = try {
      engine.parameters.copy(
        wavelengthM = wavelengthM.coerceIn(r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M),
        sourceSeparationM = sourceSeparationM.coerceIn(r.MIN_SEPARATION_M, r.MAX_SEPARATION_M),
        screenDistanceM = screenDistanceM.coerceIn(r.MIN_SCREEN_DISTANCE_M, r.MAX_SCREEN_DISTANCE_M),
        amplitude1M = amplitude1M.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        amplitude2M = amplitude2M.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        phaseErrorDeg = phaseErrorDeg.coerceIn(r.MIN_PHASE_ERROR_DEG, r.MAX_PHASE_ERROR_DEG),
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

  fun setShowComparison(show: Boolean) {
    showComparison = show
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

  private fun buildUiState(errorMessage: String?): ConstructiveInterferenceUiState {
    val p = engine.parameters
    return ConstructiveInterferenceUiState(
      playbackState = playbackState,
      timeSeconds = engine.timeSeconds,
      wavelengthM = p.wavelengthM,
      sourceSeparationM = p.sourceSeparationM,
      screenDistanceM = p.screenDistanceM,
      amplitude1M = p.amplitude1M,
      amplitude2M = p.amplitude2M,
      phaseErrorDeg = p.phaseErrorDeg,
      wrappedPhaseErrorDeg = p.wrappedPhaseErrorDeg,
      targetOrderM = p.targetOrderM,
      targetPathDifferenceM = p.targetPathDifferenceM,
      isCoherent = p.isCoherent,
      isEqualAmplitude = p.isEqualAmplitude,
      alignmentState = p.alignmentState,
      idealMaxAmplitudeM = p.idealMaxAmplitudeM,
      actualResultantAmplitudeM = p.actualResultantAmplitudeM,
      amplitudeAlignmentFraction = p.amplitudeAlignmentFraction,
      incoherentBaselineIntensity = p.incoherentBaselineIntensity,
      idealMaxIntensity = p.idealMaxIntensity,
      actualIntensity = p.actualIntensity,
      enhancementOverIncoherent = p.enhancementOverIncoherent,
      equalAmplitudeFactorOverI0 = p.equalAmplitudeFactorOverI0,
      smallAngleFringeSpacingM = p.smallAngleFringeSpacingM,
      isFarFieldSmallAngleValid = p.isFarFieldSmallAngleValid,
      selectedFringe = engine.selectedBrightFringe(),
      brightFringes = engine.brightFringes(),
      showComparison = showComparison,
      referenceParameters = referenceParameters,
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

/** ViewModel wrapper owning [ConstructiveInterferenceController] across configuration changes. */
class ConstructiveInterferenceViewModel : ViewModel() {
  val controller: ConstructiveInterferenceController = ConstructiveInterferenceController()
}
