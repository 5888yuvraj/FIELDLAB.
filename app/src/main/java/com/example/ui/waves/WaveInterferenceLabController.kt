package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.CoherentPointEvaluation
import com.example.physics.waves.FringeSpacingComparison
import com.example.physics.waves.WaveInterferenceEngine
import com.example.physics.waves.WaveInterferenceParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI

/** Six comparative presets for W32 — Interference of Waves (Curriculum W50). */
enum class WaveInterferenceLabPreset(val testTag: String) {
  CONSTRUCTIVE("w32_preset_constructive"),
  DESTRUCTIVE("w32_preset_destructive"),
  UNEQUAL("w32_preset_unequal"),
  CHANGING_PHASE("w32_preset_changing_phase"),
  INCOHERENT("w32_preset_incoherent"),
  WIDE_SPACING("w32_preset_wide_spacing"),
}

/** Validated SI slider ranges for W32 controls. */
object WaveInterferenceLabRanges {
  const val MIN_WAVELENGTH_M = 0.40
  const val MAX_WAVELENGTH_M = 1.80
  const val MIN_SEPARATION_M = 0.80
  const val MAX_SEPARATION_M = 4.40
  const val MIN_PHASE_DEG = -180.0
  const val MAX_PHASE_DEG = 180.0
  const val MIN_AMPLITUDE_M = 0.0
  const val MAX_AMPLITUDE_M = 1.0
  const val MIN_PROBE_Y_M = -3.0
  const val MAX_PROBE_Y_M = 3.0
}

/** Immutable UI state for W32 — Interference of Waves. */
data class WaveInterferenceLabUiState(
  val playbackState: ShmPlaybackState,
  val timeSeconds: Double,
  val wavelengthM: Double,
  val sourceSeparationM: Double,
  val screenDistanceM: Double,
  val amplitude1M: Double,
  val amplitude2M: Double,
  val relativePhaseDeg: Double,
  val effectiveRelativePhaseDeg: Double,
  val isCoherent: Boolean,
  val driftPhaseOverTime: Boolean,
  val isEqualAmplitude: Boolean,
  val observationXM: Double,
  val observationYM: Double,
  val probeEvaluation: CoherentPointEvaluation,
  val coherentProbeIntensity: Double,
  val incoherentIntensity: Double,
  val maxIntensity: Double,
  val minIntensity: Double,
  val fringeVisibility: Double,
  val smallAngleFringeSpacingM: Double?,
  val isFarFieldSmallAngleValid: Boolean,
  val showSpacingComparison: Boolean,
  val referenceParameters: WaveInterferenceParameters,
  val spacingComparison: FringeSpacingComparison,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing deterministic animation, presets, coherence toggle,
 * live probe readouts, and fringe-spacing comparison for [WaveInterferenceEngine].
 */
class WaveInterferenceLabController(
  initialParameters: WaveInterferenceParameters = WaveInterferenceParameters.constructiveEqual(),
) {
  val engine: WaveInterferenceEngine = WaveInterferenceEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var showSpacingComparison: Boolean = true
  private var referenceParameters: WaveInterferenceParameters = WaveInterferenceParameters.wideFringeSpacing()
  private var playbackSpeed: Double = 1.0
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<WaveInterferenceLabUiState> = _uiState.asStateFlow()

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

  fun applyPreset(preset: WaveInterferenceLabPreset) {
    val next = when (preset) {
      WaveInterferenceLabPreset.CONSTRUCTIVE -> {
        referenceParameters = WaveInterferenceParameters.wideFringeSpacing()
        WaveInterferenceParameters.constructiveEqual()
      }
      WaveInterferenceLabPreset.DESTRUCTIVE -> WaveInterferenceParameters.destructiveEqual()
      WaveInterferenceLabPreset.UNEQUAL -> WaveInterferenceParameters.unequalAmplitudes()
      WaveInterferenceLabPreset.CHANGING_PHASE -> WaveInterferenceParameters.changingPhase()
      WaveInterferenceLabPreset.INCOHERENT -> WaveInterferenceParameters.incoherentSources()
      WaveInterferenceLabPreset.WIDE_SPACING -> {
        referenceParameters = WaveInterferenceParameters.constructiveEqual()
        showSpacingComparison = true
        WaveInterferenceParameters.wideFringeSpacing()
      }
    }
    engine.configure(next, resetTime = true)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyParameters(
    wavelengthM: Double = engine.parameters.wavelengthM,
    sourceSeparationM: Double = engine.parameters.sourceSeparationM,
    amplitude1M: Double = engine.parameters.amplitude1M,
    amplitude2M: Double = engine.parameters.amplitude2M,
    relativePhaseDeg: Double = engine.parameters.relativePhaseDeg,
    observationYM: Double = engine.parameters.observationYM,
    isCoherent: Boolean = engine.parameters.isCoherent,
    driftPhaseOverTime: Boolean = engine.parameters.driftPhaseOverTime,
  ) {
    val r = WaveInterferenceLabRanges
    val next = try {
      engine.parameters.copy(
        wavelengthM = wavelengthM.coerceIn(r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M),
        sourceSeparationM = sourceSeparationM.coerceIn(r.MIN_SEPARATION_M, r.MAX_SEPARATION_M),
        amplitude1M = amplitude1M.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        amplitude2M = amplitude2M.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        relativePhaseDeg = relativePhaseDeg.coerceIn(r.MIN_PHASE_DEG, r.MAX_PHASE_DEG),
        observationYM = observationYM.coerceIn(r.MIN_PROBE_Y_M, r.MAX_PROBE_Y_M),
        isCoherent = isCoherent,
        driftPhaseOverTime = driftPhaseOverTime,
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid parameters")
      return
    }
    engine.configure(next, resetTime = false)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setShowSpacingComparison(show: Boolean) {
    showSpacingComparison = show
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

  private fun buildUiState(errorMessage: String?): WaveInterferenceLabUiState {
    val p = engine.parameters
    val probe = engine.evaluatePoint()
    val cohI = if (p.isCoherent) probe.resultantAmplitudeM * probe.resultantAmplitudeM else p.incoherentIntensity
    return WaveInterferenceLabUiState(
      playbackState = playbackState,
      timeSeconds = engine.timeSeconds,
      wavelengthM = p.wavelengthM,
      sourceSeparationM = p.sourceSeparationM,
      screenDistanceM = p.screenDistanceM,
      amplitude1M = p.amplitude1M,
      amplitude2M = p.amplitude2M,
      relativePhaseDeg = p.relativePhaseDeg,
      effectiveRelativePhaseDeg = engine.effectiveRelativePhaseDeg(),
      isCoherent = p.isCoherent,
      driftPhaseOverTime = p.driftPhaseOverTime,
      isEqualAmplitude = p.isEqualAmplitude,
      observationXM = p.observationXM,
      observationYM = p.observationYM,
      probeEvaluation = probe,
      coherentProbeIntensity = cohI,
      incoherentIntensity = p.incoherentIntensity,
      maxIntensity = p.maxIntensity,
      minIntensity = p.minIntensity,
      fringeVisibility = p.fringeVisibility,
      smallAngleFringeSpacingM = p.smallAngleFringeSpacingM,
      isFarFieldSmallAngleValid = p.isFarFieldSmallAngleValid,
      showSpacingComparison = showSpacingComparison,
      referenceParameters = referenceParameters,
      spacingComparison = engine.compareFringeSpacingWith(referenceParameters),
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

/** ViewModel wrapper owning [WaveInterferenceLabController] across configuration changes. */
class WaveInterferenceLabViewModel : ViewModel() {
  val controller: WaveInterferenceLabController = WaveInterferenceLabController()
}
