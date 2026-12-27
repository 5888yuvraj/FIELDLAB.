package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.physics.waves.CoherentPointEvaluation
import com.example.physics.waves.CoherentSourcesParameters
import com.example.physics.waves.SuperpositionWaveComponent
import com.example.physics.waves.SuperpositionWaveSample
import com.example.physics.waves.TwoWaveResultantSummary
import com.example.physics.waves.WavePulseComponent
import com.example.physics.waves.WaveSuperpositionEngine
import com.example.physics.waves.WaveSuperpositionSubMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI

/** Presets for sinusoidal wave superposition. */
enum class WaveSuperpositionWavePreset(val testTag: String) {
  CONSTRUCTIVE("w27_preset_constructive"),
  DESTRUCTIVE("w27_preset_destructive"),
  PARTIAL_UNEQUAL("w27_preset_unequal"),
  DIFF_FREQ("w27_preset_diff_freq"),
  MULTI_WAVE("w27_preset_multi"),
  OPPOSITE_DIR("w27_preset_opposite"),
}

/** Presets for pulse superposition. */
enum class WaveSuperpositionPulsePreset(val testTag: String) {
  OPPOSITE_CONSTRUCTIVE("w27_pulse_constructive"),
  OPPOSITE_DESTRUCTIVE("w27_pulse_destructive"),
  SAME_DIRECTION("w27_pulse_same_dir"),
}

/** Validated SI control ranges for W27 Superposition Principle. */
object WaveSuperpositionControlRanges {
  const val DOMAIN_START_M = 0.0
  const val DOMAIN_END_M = 12.0
  const val MIN_AMP_M = 0.0
  const val MAX_AMP_M = 1.0
  const val MIN_WAVELENGTH_M = 1.0
  const val MAX_WAVELENGTH_M = 8.0
  const val MIN_FREQ_HZ = 0.0
  const val MAX_FREQ_HZ = 2.5
  const val MIN_PHASE_DEG = -180.0
  const val MAX_PHASE_DEG = 180.0
  const val MIN_SEPARATION_M = 0.5
  const val MAX_SEPARATION_M = 6.0
  const val MIN_OBS_X_M = 0.5
  const val MAX_OBS_X_M = 10.0
  const val MIN_OBS_Y_M = -5.0
  const val MAX_OBS_Y_M = 5.0
  const val MIN_PULSE_SPEED_M_S = 0.5
  const val MAX_PULSE_SPEED_M_S = 4.0
}

/** Immutable UI state for W27 Superposition Principle. */
data class WaveSuperpositionUiState(
  val playbackState: ShmPlaybackState,
  val subMode: WaveSuperpositionSubMode,
  val timeSeconds: Double,
  val probeXM: Double,
  val waves: List<SuperpositionWaveComponent>,
  val includeThirdWave: Boolean,
  val pulses: List<WavePulseComponent>,
  val coherent: CoherentSourcesParameters,
  val waveSummary: TwoWaveResultantSummary,
  val probeSample: SuperpositionWaveSample,
  val coherentPoint: CoherentPointEvaluation,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing playback, sub-mode switching, presets, and live SI telemetry
 * for [WaveSuperpositionEngine].
 */
class WaveSuperpositionController {
  val engine: WaveSuperpositionEngine = WaveSuperpositionEngine()

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var probeXM: Double = 3.0
  private var includeThirdWave: Boolean = false
  private var playbackSpeed: Double = 0.75
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<WaveSuperpositionUiState> = _uiState.asStateFlow()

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

  fun setSubMode(mode: WaveSuperpositionSubMode) {
    if (engine.subMode == mode) return
    engine.subMode = mode
    engine.reset()
    accumulatedSeconds = 0.0
    lastFrameNanos = NO_FRAME_TIME
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyWavePreset(preset: WaveSuperpositionWavePreset) {
    val list = when (preset) {
      WaveSuperpositionWavePreset.CONSTRUCTIVE -> {
        includeThirdWave = false
        WaveSuperpositionEngine.constructiveTwoWave()
      }
      WaveSuperpositionWavePreset.DESTRUCTIVE -> {
        includeThirdWave = false
        WaveSuperpositionEngine.destructiveTwoWave()
      }
      WaveSuperpositionWavePreset.PARTIAL_UNEQUAL -> {
        includeThirdWave = false
        WaveSuperpositionEngine.partialUnequalTwoWave()
      }
      WaveSuperpositionWavePreset.DIFF_FREQ -> {
        includeThirdWave = false
        WaveSuperpositionEngine.differentFrequencyWaves()
      }
      WaveSuperpositionWavePreset.MULTI_WAVE -> {
        includeThirdWave = true
        WaveSuperpositionEngine.multiWaveHarmonicStack()
      }
      WaveSuperpositionWavePreset.OPPOSITE_DIR -> {
        includeThirdWave = false
        listOf(
          SuperpositionWaveComponent(0.55, 4.0, 0.5, 0.0, WavePropagationDirection.RIGHT),
          SuperpositionWaveComponent(0.55, 4.0, 0.5, 0.0, WavePropagationDirection.LEFT),
        )
      }
    }
    engine.subMode = WaveSuperpositionSubMode.SINUSOIDAL
    engine.configureWaves(list, resetTime = false)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun updateWave(
    index: Int,
    amplitudeM: Double? = null,
    wavelengthM: Double? = null,
    frequencyHz: Double? = null,
    phaseRad: Double? = null,
    direction: WavePropagationDirection? = null,
  ) {
    val r = WaveSuperpositionControlRanges
    val current = engine.waves.toMutableList()
    if (index !in current.indices) return
    val old = current[index]
    current[index] = try {
      old.copy(
        amplitudeM = (amplitudeM ?: old.amplitudeM).coerceIn(r.MIN_AMP_M, r.MAX_AMP_M),
        wavelengthM = (wavelengthM ?: old.wavelengthM).coerceIn(r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M),
        frequencyHz = (frequencyHz ?: old.frequencyHz).coerceIn(r.MIN_FREQ_HZ, r.MAX_FREQ_HZ),
        phaseRad = phaseRad ?: old.phaseRad,
        direction = direction ?: old.direction,
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid wave parameters")
      return
    }
    engine.configureWaves(current, resetTime = false)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun toggleThirdWave() {
    val current = engine.waves.toMutableList()
    if (includeThirdWave) {
      includeThirdWave = false
      if (current.size > 2) {
        engine.configureWaves(current.take(2), resetTime = false)
      }
    } else {
      includeThirdWave = true
      if (current.size < 3) {
        current.add(SuperpositionWaveComponent(amplitudeM = 0.25, wavelengthM = 1.6, frequencyHz = 1.25, phaseRad = 0.0))
        engine.configureWaves(current, resetTime = false)
      }
    }
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyPulsePreset(preset: WaveSuperpositionPulsePreset) {
    val next = when (preset) {
      WaveSuperpositionPulsePreset.OPPOSITE_CONSTRUCTIVE -> WaveSuperpositionEngine.oppositePulsesConstructive()
      WaveSuperpositionPulsePreset.OPPOSITE_DESTRUCTIVE -> WaveSuperpositionEngine.oppositePulsesDestructive()
      WaveSuperpositionPulsePreset.SAME_DIRECTION -> WaveSuperpositionEngine.sameDirectionPulsesOvertake()
    }
    engine.subMode = WaveSuperpositionSubMode.PULSES
    engine.configurePulses(next, resetTime = true)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun updatePulse(
    index: Int,
    signedAmplitudeM: Double? = null,
    speedMPerS: Double? = null,
    direction: WavePropagationDirection? = null,
  ) {
    val r = WaveSuperpositionControlRanges
    val current = engine.pulses.toMutableList()
    if (index !in current.indices) return
    val old = current[index]
    current[index] = old.copy(
      signedAmplitudeM = (signedAmplitudeM ?: old.signedAmplitudeM).coerceIn(-r.MAX_AMP_M, r.MAX_AMP_M),
      speedMPerS = (speedMPerS ?: old.speedMPerS).coerceIn(r.MIN_PULSE_SPEED_M_S, r.MAX_PULSE_SPEED_M_S),
      direction = direction ?: old.direction,
    )
    engine.configurePulses(current, resetTime = false)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun jumpToPulseOverlap() {
    engine.setTime(1.75)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun updateCoherent(
    sourceSeparationM: Double = engine.coherentParameters.sourceSeparationM,
    wavelengthM: Double = engine.coherentParameters.wavelengthM,
    relativePhaseRad: Double = engine.coherentParameters.relativePhaseRad,
    observationXM: Double = engine.coherentParameters.observationXM,
    observationYM: Double = engine.coherentParameters.observationYM,
  ) {
    val r = WaveSuperpositionControlRanges
    val next = try {
      engine.coherentParameters.copy(
        sourceSeparationM = sourceSeparationM.coerceIn(r.MIN_SEPARATION_M, r.MAX_SEPARATION_M),
        wavelengthM = wavelengthM.coerceIn(r.MIN_WAVELENGTH_M, 4.0),
        relativePhaseRad = relativePhaseRad.coerceIn(-PI, PI),
        observationXM = observationXM.coerceIn(r.MIN_OBS_X_M, r.MAX_OBS_X_M),
        observationYM = observationYM.coerceIn(r.MIN_OBS_Y_M, r.MAX_OBS_Y_M),
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid coherent source parameters")
      return
    }
    engine.configureCoherent(next)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setProbeXM(xM: Double) {
    probeXM = xM.coerceIn(WaveSuperpositionControlRanges.DOMAIN_START_M, WaveSuperpositionControlRanges.DOMAIN_END_M)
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
      val wrapAt = if (engine.subMode == WaveSuperpositionSubMode.PULSES) PULSE_WRAP_SECONDS else WAVE_WRAP_SECONDS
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

  private fun buildUiState(errorMessage: String?): WaveSuperpositionUiState {
    val t = engine.timeSeconds
    val sample = when (engine.subMode) {
      WaveSuperpositionSubMode.PULSES -> engine.evaluatePulses(probeXM, t)
      else -> engine.evaluateWaves(probeXM, t)
    }
    return WaveSuperpositionUiState(
      playbackState = playbackState,
      subMode = engine.subMode,
      timeSeconds = t,
      probeXM = probeXM,
      waves = engine.waves,
      includeThirdWave = includeThirdWave,
      pulses = engine.pulses,
      coherent = engine.coherentParameters,
      waveSummary = engine.analyzeTwoWaveResultant(),
      probeSample = sample,
      coherentPoint = engine.evaluateCoherentPoint(),
      playbackSpeed = playbackSpeed,
      isEquationsExpanded = isEquationsExpanded,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 120.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 10
    private const val PULSE_WRAP_SECONDS: Double = 4.6
    private const val WAVE_WRAP_SECONDS: Double = 120.0
    private const val TELEMETRY_INTERVAL_NANOS: Long = 50_000_000L
    private const val ACCUMULATOR_EPS: Double = 1e-12
    private const val NO_FRAME_TIME: Long = -1L
  }
}

/** ViewModel wrapper owning [WaveSuperpositionController] across configuration changes. */
class WaveSuperpositionViewModel : ViewModel() {
  val controller: WaveSuperpositionController = WaveSuperpositionController()
}
