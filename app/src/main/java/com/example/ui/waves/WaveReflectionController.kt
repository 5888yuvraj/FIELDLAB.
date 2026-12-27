package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.ReflectionStage
import com.example.physics.waves.WaveReflectionBoundary
import com.example.physics.waves.WaveReflectionEngine
import com.example.physics.waves.WaveReflectionParameters
import com.example.physics.waves.WaveReflectionViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Six focused comparative presets for W28 Reflection of Waves. */
enum class WaveReflectionPreset(val testTag: String) {
  FIXED_PULSE("w28_preset_fixed"),
  FREE_PULSE("w28_preset_free"),
  LIGHT_TO_HEAVY("w28_preset_light_heavy"),
  HEAVY_TO_LIGHT("w28_preset_heavy_light"),
  MATCHED_JUNCTION("w28_preset_matched"),
  STANDING_FIXED("w28_preset_standing_fixed"),
}

/** Validated SI ranges for W28 controls. */
object WaveReflectionControlRanges {
  const val DOMAIN_START_M = 0.0
  const val BOUNDARY_X_M = 10.0
  const val TRANSMITTED_END_M = 16.0
  const val MIN_AMPLITUDE_M = 0.0
  const val MAX_AMPLITUDE_M = 1.0
  const val MIN_WIDTH_M = 0.4
  const val MAX_WIDTH_M = 1.5
  const val MIN_TENSION_N = 4.0
  const val MAX_TENSION_N = 64.0
  const val MIN_DENSITY_KG_M = 0.25
  const val MAX_DENSITY_KG_M = 16.0
  const val MIN_WAVELENGTH_M = 2.0
  const val MAX_WAVELENGTH_M = 8.0
}

/** Immutable UI state for W28 Reflection of Waves. */
data class WaveReflectionUiState(
  val playbackState: ShmPlaybackState,
  val boundary: WaveReflectionBoundary,
  val viewMode: WaveReflectionViewMode,
  val stage: ReflectionStage,
  val timeSeconds: Double,
  val boundaryArrivalTimeSeconds: Double,
  val incidentAmplitudeM: Double,
  val reflectedSignedAmplitudeM: Double,
  val transmittedAmplitudeM: Double,
  val pulseWidthSigmaM: Double,
  val tensionNewtons: Double,
  val density1KgPerM: Double,
  val density2KgPerM: Double,
  val waveSpeed1MPerS: Double,
  val waveSpeed2MPerS: Double,
  val impedance1: Double,
  val impedance2: Double,
  val reflectionCoefficient: Double,
  val transmissionCoefficient: Double,
  val energyReflectionCoefficient: Double,
  val energyTransmissionCoefficient: Double,
  val reflectionPhaseShiftRad: Double,
  val isPhaseInverted: Boolean,
  val wavelengthM: Double,
  val boundaryDisplacementM: Double,
  val boundarySlope: Double,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing deterministic playback, stage jumping, presets, and live SI
 * telemetry for [WaveReflectionEngine].
 */
class WaveReflectionController(
  initialParameters: WaveReflectionParameters = WaveReflectionParameters.fixedEndPulse(),
) {
  val engine: WaveReflectionEngine = WaveReflectionEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var playbackSpeed: Double = 0.75
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<WaveReflectionUiState> = _uiState.asStateFlow()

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

  fun jumpToStage(stage: ReflectionStage) {
    val tHit = engine.boundaryArrivalTimeSeconds
    val targetT = when (stage) {
      ReflectionStage.APPROACHING -> (tHit - 1.1).coerceAtLeast(0.0)
      ReflectionStage.INTERACTING -> tHit.coerceAtLeast(0.0)
      ReflectionStage.REFLECTED -> (tHit + 1.1).coerceAtLeast(0.0)
    }
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    engine.setTime(targetT)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyPreset(preset: WaveReflectionPreset) {
    val next = when (preset) {
      WaveReflectionPreset.FIXED_PULSE -> WaveReflectionParameters.fixedEndPulse()
      WaveReflectionPreset.FREE_PULSE -> WaveReflectionParameters.freeEndPulse()
      WaveReflectionPreset.LIGHT_TO_HEAVY -> WaveReflectionParameters.lightToHeavyJunction()
      WaveReflectionPreset.HEAVY_TO_LIGHT -> WaveReflectionParameters.heavyToLightJunction()
      WaveReflectionPreset.MATCHED_JUNCTION -> WaveReflectionParameters.matchedJunction()
      WaveReflectionPreset.STANDING_FIXED -> WaveReflectionParameters.fixedStandingWave()
    }
    engine.configure(next, resetTime = true)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyParameters(
    boundary: WaveReflectionBoundary = engine.parameters.boundary,
    viewMode: WaveReflectionViewMode = engine.parameters.viewMode,
    incidentAmplitudeM: Double = engine.parameters.incidentAmplitudeM,
    pulseWidthSigmaM: Double = engine.parameters.pulseWidthSigmaM,
    tensionNewtons: Double = engine.parameters.tensionNewtons,
    density1KgPerM: Double = engine.parameters.density1KgPerM,
    density2KgPerM: Double = engine.parameters.density2KgPerM,
    wavelengthM: Double = engine.parameters.wavelengthM,
  ) {
    val r = WaveReflectionControlRanges
    val next = try {
      engine.parameters.copy(
        boundary = boundary,
        viewMode = viewMode,
        incidentAmplitudeM = incidentAmplitudeM.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        pulseWidthSigmaM = pulseWidthSigmaM.coerceIn(r.MIN_WIDTH_M, r.MAX_WIDTH_M),
        tensionNewtons = tensionNewtons.coerceIn(r.MIN_TENSION_N, r.MAX_TENSION_N),
        density1KgPerM = density1KgPerM.coerceIn(r.MIN_DENSITY_KG_M, r.MAX_DENSITY_KG_M),
        density2KgPerM = density2KgPerM.coerceIn(r.MIN_DENSITY_KG_M, r.MAX_DENSITY_KG_M),
        wavelengthM = wavelengthM.coerceIn(r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M),
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid parameters")
      return
    }
    val resetClock = viewMode != engine.parameters.viewMode
    engine.configure(next, resetTime = resetClock)
    bumpCanvasTick()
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
      val wrapAt = if (engine.parameters.viewMode == WaveReflectionViewMode.PULSE) {
        (engine.boundaryArrivalTimeSeconds * 2.15).coerceIn(2.5, 10.0)
      } else {
        120.0
      }
      if (engine.timeSeconds >= wrapAt) {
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

  private fun buildUiState(errorMessage: String?): WaveReflectionUiState {
    val p = engine.parameters
    val t = engine.timeSeconds
    val boundaryDisp = engine.evaluate(p.boundaryXM, t).resultantM
    return WaveReflectionUiState(
      playbackState = playbackState,
      boundary = p.boundary,
      viewMode = p.viewMode,
      stage = engine.stageAt(t),
      timeSeconds = t,
      boundaryArrivalTimeSeconds = engine.boundaryArrivalTimeSeconds,
      incidentAmplitudeM = p.incidentAmplitudeM,
      reflectedSignedAmplitudeM = p.reflectedSignedAmplitudeM,
      transmittedAmplitudeM = p.transmittedAmplitudeM,
      pulseWidthSigmaM = p.pulseWidthSigmaM,
      tensionNewtons = p.tensionNewtons,
      density1KgPerM = p.density1KgPerM,
      density2KgPerM = p.density2KgPerM,
      waveSpeed1MPerS = p.waveSpeed1MPerS,
      waveSpeed2MPerS = p.waveSpeed2MPerS,
      impedance1 = p.impedance1,
      impedance2 = p.impedance2,
      reflectionCoefficient = p.reflectionCoefficient,
      transmissionCoefficient = p.transmissionCoefficient,
      energyReflectionCoefficient = p.energyReflectionCoefficient,
      energyTransmissionCoefficient = p.energyTransmissionCoefficient,
      reflectionPhaseShiftRad = p.reflectionPhaseShiftRad,
      isPhaseInverted = p.isPhaseInverted,
      wavelengthM = p.wavelengthM,
      boundaryDisplacementM = boundaryDisp,
      boundarySlope = engine.boundarySlopeAt(t),
      playbackSpeed = playbackSpeed,
      isEquationsExpanded = isEquationsExpanded,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 120.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 10
    private const val TELEMETRY_INTERVAL_NANOS: Long = 50_000_000L
    private const val ACCUMULATOR_EPS: Double = 1e-12
    private const val NO_FRAME_TIME: Long = -1L
  }
}

/** ViewModel wrapper owning [WaveReflectionController] across configuration changes. */
class WaveReflectionViewModel : ViewModel() {
  val controller: WaveReflectionController = WaveReflectionController()
}
