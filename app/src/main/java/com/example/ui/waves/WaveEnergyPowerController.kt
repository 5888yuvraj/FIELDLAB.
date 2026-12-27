package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.physics.waves.WaveEnergyMode
import com.example.physics.waves.WaveEnergyPowerEngine
import com.example.physics.waves.WaveEnergyPowerParameters
import com.example.physics.waves.WaveEnergySample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Six focused comparative presets for W25 Energy and Power of Waves. */
enum class WaveEnergyPowerPreset(val testTag: String) {
  BASELINE("w25_preset_baseline"),
  LEFT_TRAVELING("w25_preset_left"),
  HIGH_AMPLITUDE("w25_preset_high_amp"),
  HIGH_FREQUENCY("w25_preset_high_freq"),
  HEAVY_STRING("w25_preset_heavy"),
  STANDING_COMPARE("w25_preset_standing"),
}

/** Validated SI ranges for W25 interactive controls. */
object WaveEnergyPowerControlRanges {
  const val STRING_START_M = 0.0
  const val STRING_END_M = 12.0
  const val MIN_AMPLITUDE_M = 0.0
  const val MAX_AMPLITUDE_M = 0.15
  const val MIN_FREQUENCY_HZ = 0.0
  const val MAX_FREQUENCY_HZ = 6.0
  const val MIN_MU_KG_PER_M = 0.01
  const val MAX_MU_KG_PER_M = 0.25
  const val MIN_TENSION_N = 4.0
  const val MAX_TENSION_N = 64.0
}

/** Immutable UI state for W25 Energy and Power of Waves. */
data class WaveEnergyPowerUiState(
  val playbackState: ShmPlaybackState,
  val mode: WaveEnergyMode,
  val direction: WavePropagationDirection,
  val amplitudeM: Double,
  val frequencyHz: Double,
  val linearMassDensityKgPerM: Double,
  val tensionNewtons: Double,
  val waveSpeedMPerS: Double,
  val wavelengthM: Double?,
  val periodSeconds: Double?,
  val maxSlope: Double,
  val isSmallSlopeValid: Boolean,
  val selectedXM: Double,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val timeSeconds: Double,
  val sample: WaveEnergySample,
  val averageEnergyDensityJPerM: Double,
  val energyPerWavelengthJ: Double,
  val averagePowerWatts: Double,
  val peakInstantaneousPowerWatts: Double,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing deterministic fixed-step playback and throttled telemetry
 * for [WaveEnergyPowerEngine].
 */
class WaveEnergyPowerController(
  initialParameters: WaveEnergyPowerParameters = WaveEnergyPowerParameters.baseline(),
) {
  val engine: WaveEnergyPowerEngine = WaveEnergyPowerEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var selectedXM: Double = 2.5
  private var playbackSpeed: Double = 0.5 // Slowed slightly so 2 Hz waves are easy to observe
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<WaveEnergyPowerUiState> = _uiState.asStateFlow()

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

  fun applyPreset(preset: WaveEnergyPowerPreset) {
    val next = when (preset) {
      WaveEnergyPowerPreset.BASELINE -> WaveEnergyPowerParameters.baseline()
      WaveEnergyPowerPreset.LEFT_TRAVELING -> WaveEnergyPowerParameters.leftTraveling()
      WaveEnergyPowerPreset.HIGH_AMPLITUDE -> WaveEnergyPowerParameters.highAmplitude()
      WaveEnergyPowerPreset.HIGH_FREQUENCY -> WaveEnergyPowerParameters.highFrequency()
      WaveEnergyPowerPreset.HEAVY_STRING -> WaveEnergyPowerParameters.heavyString()
      WaveEnergyPowerPreset.STANDING_COMPARE -> {
        selectedXM = 1.25 // λ/8 at baseline λ=10m => peak local power oscillation
        WaveEnergyPowerParameters.standingComparison()
      }
    }
    configure(next)
  }

  fun applyParameters(
    amplitudeM: Double = engine.parameters.amplitudeM,
    frequencyHz: Double = engine.parameters.frequencyHz,
    linearMassDensityKgPerM: Double = engine.parameters.linearMassDensityKgPerM,
    tensionNewtons: Double = engine.parameters.tensionNewtons,
    direction: WavePropagationDirection = engine.parameters.direction,
    mode: WaveEnergyMode = engine.parameters.mode,
  ) {
    val r = WaveEnergyPowerControlRanges
    val next = try {
      WaveEnergyPowerParameters(
        amplitudeM = amplitudeM.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        frequencyHz = frequencyHz.coerceIn(r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ),
        linearMassDensityKgPerM = linearMassDensityKgPerM.coerceIn(r.MIN_MU_KG_PER_M, r.MAX_MU_KG_PER_M),
        tensionNewtons = tensionNewtons.coerceIn(r.MIN_TENSION_N, r.MAX_TENSION_N),
        direction = direction,
        mode = mode,
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid parameters")
      return
    }
    configure(next)
  }

  fun setSelectedXM(xM: Double) {
    selectedXM = xM.coerceIn(WaveEnergyPowerControlRanges.STRING_START_M, WaveEnergyPowerControlRanges.STRING_END_M)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setPlaybackSpeed(speed: Double) {
    playbackSpeed = speed.coerceIn(0.15, 2.5)
    _uiState.update { it.copy(playbackSpeed = playbackSpeed) }
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    _uiState.update { it.copy(isEquationsExpanded = isEquationsExpanded) }
  }

  private fun configure(next: WaveEnergyPowerParameters) {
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

  private fun buildUiState(errorMessage: String?): WaveEnergyPowerUiState {
    val p = engine.parameters
    val t = engine.timeSeconds
    return WaveEnergyPowerUiState(
      playbackState = playbackState,
      mode = p.mode,
      direction = p.direction,
      amplitudeM = p.amplitudeM,
      frequencyHz = p.frequencyHz,
      linearMassDensityKgPerM = p.linearMassDensityKgPerM,
      tensionNewtons = p.tensionNewtons,
      waveSpeedMPerS = p.waveSpeedMPerS,
      wavelengthM = p.wavelengthM,
      periodSeconds = p.periodSeconds,
      maxSlope = p.maxSlope,
      isSmallSlopeValid = p.isSmallSlopeValid,
      selectedXM = selectedXM,
      playbackSpeed = playbackSpeed,
      isEquationsExpanded = isEquationsExpanded,
      timeSeconds = t,
      sample = engine.evaluate(selectedXM, t),
      averageEnergyDensityJPerM = p.averageEnergyDensityJPerM,
      energyPerWavelengthJ = p.energyPerWavelengthJ,
      averagePowerWatts = p.averagePowerWatts,
      peakInstantaneousPowerWatts = p.peakInstantaneousPowerWatts,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 240.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 14
    private const val WRAP_TIME_SECONDS: Double = 120.0
    private const val TELEMETRY_INTERVAL_NANOS: Long = 50_000_000L
    private const val ACCUMULATOR_EPS: Double = 1e-12
    private const val NO_FRAME_TIME: Long = -1L
  }
}

/** ViewModel wrapper owning [WaveEnergyPowerController] across configuration changes. */
class WaveEnergyPowerViewModel : ViewModel() {
  val controller: WaveEnergyPowerController = WaveEnergyPowerController()
}
