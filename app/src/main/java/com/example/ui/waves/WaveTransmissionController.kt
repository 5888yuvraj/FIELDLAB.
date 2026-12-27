package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.WaveTransmissionEngine
import com.example.physics.waves.WaveTransmissionParameters
import com.example.physics.waves.WaveTransmissionViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Six comparative presets for W29 Transmission of Waves. */
enum class WaveTransmissionPreset(val testTag: String) {
  MATCHED("w29_preset_matched"),
  LIGHT_TO_HEAVY("w29_preset_light_heavy"),
  HEAVY_TO_LIGHT("w29_preset_heavy_light"),
  EXTREME_MISMATCH("w29_preset_extreme"),
  PULSE_LIGHT_HEAVY("w29_preset_pulse_lh"),
  PULSE_HEAVY_LIGHT("w29_preset_pulse_hl"),
}

/** Validated SI ranges for W29 controls. */
object WaveTransmissionControlRanges {
  const val DOMAIN_START_M = 0.0
  const val DOMAIN_END_M = 16.0
  const val MIN_JUNCTION_X_M = 4.0
  const val MAX_JUNCTION_X_M = 12.0
  const val MIN_TENSION_N = 4.0
  const val MAX_TENSION_N = 64.0
  const val MIN_DENSITY_KG_M = 0.25
  const val MAX_DENSITY_KG_M = 16.0
  const val MIN_AMPLITUDE_M = 0.0
  const val MAX_AMPLITUDE_M = 1.0
  const val MIN_FREQUENCY_HZ = 0.25
  const val MAX_FREQUENCY_HZ = 2.5
}

/** Immutable UI state for W29 Transmission of Waves. */
data class WaveTransmissionUiState(
  val playbackState: ShmPlaybackState,
  val viewMode: WaveTransmissionViewMode,
  val timeSeconds: Double,
  val tensionNewtons: Double,
  val density1KgPerM: Double,
  val density2KgPerM: Double,
  val incidentAmplitudeM: Double,
  val reflectedSignedAmplitudeM: Double,
  val transmittedAmplitudeM: Double,
  val frequencyHz: Double,
  val junctionXM: Double,
  val waveSpeed1MPerS: Double,
  val waveSpeed2MPerS: Double,
  val wavelength1M: Double,
  val wavelength2M: Double,
  val wavelengthRatio: Double,
  val impedance1: Double,
  val impedance2: Double,
  val impedanceRatioZ2OverZ1: Double,
  val amplitudeReflectionCoeff: Double,
  val amplitudeTransmissionCoeff: Double,
  val naiveAmplitudeRatioSquared: Double,
  val energyReflectionCoeff: Double,
  val energyTransmissionCoeff: Double,
  val isReflectedPhaseInverted: Boolean,
  val incidentPowerWatts: Double,
  val reflectedPowerWatts: Double,
  val transmittedPowerWatts: Double,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing deterministic playback, presets, and live SI telemetry
 * for [WaveTransmissionEngine].
 */
class WaveTransmissionController(
  initialParameters: WaveTransmissionParameters = WaveTransmissionParameters.heavyToLight(),
) {
  val engine: WaveTransmissionEngine = WaveTransmissionEngine(initialParameters)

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
  val uiState: StateFlow<WaveTransmissionUiState> = _uiState.asStateFlow()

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

  fun applyPreset(preset: WaveTransmissionPreset) {
    val next = when (preset) {
      WaveTransmissionPreset.MATCHED -> WaveTransmissionParameters.matched()
      WaveTransmissionPreset.LIGHT_TO_HEAVY -> WaveTransmissionParameters.lightToHeavy()
      WaveTransmissionPreset.HEAVY_TO_LIGHT -> WaveTransmissionParameters.heavyToLight()
      WaveTransmissionPreset.EXTREME_MISMATCH -> WaveTransmissionParameters.extremeMismatch()
      WaveTransmissionPreset.PULSE_LIGHT_HEAVY -> WaveTransmissionParameters.lightToHeavyPulse()
      WaveTransmissionPreset.PULSE_HEAVY_LIGHT -> WaveTransmissionParameters.heavyToLightPulse()
    }
    engine.configure(next, resetTime = true)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyParameters(
    viewMode: WaveTransmissionViewMode = engine.parameters.viewMode,
    tensionNewtons: Double = engine.parameters.tensionNewtons,
    density1KgPerM: Double = engine.parameters.density1KgPerM,
    density2KgPerM: Double = engine.parameters.density2KgPerM,
    incidentAmplitudeM: Double = engine.parameters.incidentAmplitudeM,
    frequencyHz: Double = engine.parameters.frequencyHz,
    junctionXM: Double = engine.parameters.junctionXM,
  ) {
    val r = WaveTransmissionControlRanges
    val next = try {
      engine.parameters.copy(
        viewMode = viewMode,
        tensionNewtons = tensionNewtons.coerceIn(r.MIN_TENSION_N, r.MAX_TENSION_N),
        density1KgPerM = density1KgPerM.coerceIn(r.MIN_DENSITY_KG_M, r.MAX_DENSITY_KG_M),
        density2KgPerM = density2KgPerM.coerceIn(r.MIN_DENSITY_KG_M, r.MAX_DENSITY_KG_M),
        incidentAmplitudeM = incidentAmplitudeM.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        frequencyHz = frequencyHz.coerceIn(r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ),
        junctionXM = junctionXM.coerceIn(r.MIN_JUNCTION_X_M, r.MAX_JUNCTION_X_M),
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
      val wrapAt = if (engine.parameters.viewMode == WaveTransmissionViewMode.PULSE) {
        (engine.junctionArrivalTimeSeconds * 2.8).coerceIn(3.5, 11.0)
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

  private fun buildUiState(errorMessage: String?): WaveTransmissionUiState {
    val p = engine.parameters
    return WaveTransmissionUiState(
      playbackState = playbackState,
      viewMode = p.viewMode,
      timeSeconds = engine.timeSeconds,
      tensionNewtons = p.tensionNewtons,
      density1KgPerM = p.density1KgPerM,
      density2KgPerM = p.density2KgPerM,
      incidentAmplitudeM = p.incidentAmplitudeM,
      reflectedSignedAmplitudeM = p.reflectedSignedAmplitudeM,
      transmittedAmplitudeM = p.transmittedAmplitudeM,
      frequencyHz = p.frequencyHz,
      junctionXM = p.junctionXM,
      waveSpeed1MPerS = p.waveSpeed1MPerS,
      waveSpeed2MPerS = p.waveSpeed2MPerS,
      wavelength1M = p.wavelength1M,
      wavelength2M = p.wavelength2M,
      wavelengthRatio = p.wavelengthRatio,
      impedance1 = p.impedance1,
      impedance2 = p.impedance2,
      impedanceRatioZ2OverZ1 = p.impedanceRatioZ2OverZ1,
      amplitudeReflectionCoeff = p.amplitudeReflectionCoeff,
      amplitudeTransmissionCoeff = p.amplitudeTransmissionCoeff,
      naiveAmplitudeRatioSquared = p.naiveAmplitudeRatioSquared,
      energyReflectionCoeff = p.energyReflectionCoeff,
      energyTransmissionCoeff = p.energyTransmissionCoeff,
      isReflectedPhaseInverted = p.isReflectedPhaseInverted,
      incidentPowerWatts = p.incidentPowerWatts,
      reflectedPowerWatts = p.reflectedPowerWatts,
      transmittedPowerWatts = p.transmittedPowerWatts,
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

/** ViewModel wrapper owning [WaveTransmissionController] across configuration changes. */
class WaveTransmissionViewModel : ViewModel() {
  val controller: WaveTransmissionController = WaveTransmissionController()
}
