package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.physics.waves.ParticleTrajectoryKind
import com.example.physics.waves.WaveType
import com.example.physics.waves.WaveTypeParameters
import com.example.physics.waves.WaveTypeParticleState
import com.example.physics.waves.WaveTypeTrajectoryPoint
import com.example.physics.waves.WaveTypesEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI

/** Useful comparative presets for W22 Types of Waves. */
enum class WaveTypesPreset(val testTag: String) {
  TRANSVERSE_STRING("w22_preset_transverse"),
  LONGITUDINAL_SOUND("w22_preset_longitudinal"),
  MIXED_CIRCULAR("w22_preset_mixed_circular"),
  MIXED_ELLIPTICAL("w22_preset_mixed_elliptical"),
  MIXED_LINEAR("w22_preset_mixed_linear"),
  MIXED_RETROGRADE("w22_preset_mixed_retrograde"),
}

/** Validated SI ranges for W22 controls. */
object WaveTypesControlRanges {
  const val MEDIUM_START_M = 0.0
  const val MEDIUM_END_M = 8.0
  const val MIN_AMPLITUDE_M = 0.1
  const val MAX_AMPLITUDE_M = 0.65
  const val MIN_WAVELENGTH_M = 1.6
  const val MAX_WAVELENGTH_M = 8.0
  const val MIN_FREQUENCY_HZ = 0.1
  const val MAX_FREQUENCY_HZ = 2.0
  const val MIN_MIXED_RATIO = 0.0
  const val MAX_MIXED_RATIO = 1.5
  const val MIN_PHASE_DIFF_DEG = -180.0
  const val MAX_PHASE_DIFF_DEG = 180.0
}

/** Immutable UI state for W22 Types of Waves. */
data class WaveTypesUiState(
  val playbackState: ShmPlaybackState,
  val waveType: WaveType,
  val amplitudeM: Double,
  val wavelengthM: Double,
  val frequencyHz: Double,
  val direction: WavePropagationDirection,
  val mixedLongitudinalRatio: Double,
  val mixedPhaseDiffDeg: Double,
  val selectedXM: Double,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val timeSeconds: Double,
  val waveNumberRadPerM: Double,
  val angularFrequencyRadPerS: Double,
  val periodSeconds: Double,
  val waveSpeedMPerS: Double,
  val longitudinalAmplitudeM: Double,
  val transverseAmplitudeM: Double,
  val maxLongitudinalStrain: Double,
  val isSmallAmplitudeValid: Boolean,
  val trajectoryKind: ParticleTrajectoryKind,
  val selectedParticle: WaveTypeParticleState,
  val selectedOrbit: List<WaveTypeTrajectoryPoint>,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing deterministic fixed-step playback and throttled telemetry
 * for [WaveTypesEngine].
 */
class WaveTypesController(
  initialParameters: WaveTypeParameters = WaveTypeParameters.transverseString(),
) {
  val engine: WaveTypesEngine = WaveTypesEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var selectedXM: Double = 3.2
  private var playbackSpeed: Double = 1.0
  private var isEquationsExpanded: Boolean = false
  private var selectedOrbit: List<WaveTypeTrajectoryPoint> = engine.sampleParticleTrajectory(selectedXM)

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<WaveTypesUiState> = _uiState.asStateFlow()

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

  fun selectWaveType(waveType: WaveType) {
    if (engine.parameters.waveType == waveType) return
    val p = engine.parameters
    val next = p.copy(waveType = waveType)
    configureParameters(next)
  }

  fun applyPreset(preset: WaveTypesPreset) {
    val next = when (preset) {
      WaveTypesPreset.TRANSVERSE_STRING -> WaveTypeParameters.transverseString()
      WaveTypesPreset.LONGITUDINAL_SOUND -> WaveTypeParameters.longitudinalSound()
      WaveTypesPreset.MIXED_CIRCULAR -> WaveTypeParameters.mixedCircular()
      WaveTypesPreset.MIXED_ELLIPTICAL -> WaveTypeParameters.mixedElliptical()
      WaveTypesPreset.MIXED_LINEAR -> WaveTypeParameters.mixedLinearDiagonal()
      WaveTypesPreset.MIXED_RETROGRADE -> WaveTypeParameters.mixedRetrograde()
    }
    configureParameters(next)
  }

  fun applyParameters(
    amplitudeM: Double = engine.parameters.amplitudeM,
    wavelengthM: Double = engine.parameters.wavelengthM,
    frequencyHz: Double = engine.parameters.frequencyHz,
    direction: WavePropagationDirection = engine.parameters.direction,
    mixedLongitudinalRatio: Double = engine.parameters.mixedLongitudinalRatio,
    mixedPhaseDiffDeg: Double = engine.parameters.mixedPhaseDiffRad * RAD_TO_DEG,
  ) {
    val r = WaveTypesControlRanges
    val next = try {
      engine.parameters.copy(
        amplitudeM = amplitudeM.coerceIn(r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M),
        wavelengthM = wavelengthM.coerceIn(r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M),
        frequencyHz = frequencyHz.coerceIn(r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ),
        direction = direction,
        mixedLongitudinalRatio = mixedLongitudinalRatio.coerceIn(r.MIN_MIXED_RATIO, r.MAX_MIXED_RATIO),
        mixedPhaseDiffRad = mixedPhaseDiffDeg.coerceIn(r.MIN_PHASE_DIFF_DEG, r.MAX_PHASE_DIFF_DEG) * DEG_TO_RAD,
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid wave parameters")
      return
    }
    configureParameters(next)
  }

  fun setSelectedXM(xM: Double) {
    selectedXM = xM.coerceIn(WaveTypesControlRanges.MEDIUM_START_M, WaveTypesControlRanges.MEDIUM_END_M)
    selectedOrbit = engine.sampleParticleTrajectory(selectedXM)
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

  private fun configureParameters(next: WaveTypeParameters) {
    val wasRunning = playbackState == ShmPlaybackState.RUNNING
    try {
      engine.configure(next)
      selectedOrbit = engine.sampleParticleTrajectory(selectedXM)
      playbackState = if (wasRunning) ShmPlaybackState.RUNNING else ShmPlaybackState.READY
      lastFrameNanos = NO_FRAME_TIME
      lastTelemetryNanos = NO_FRAME_TIME
      accumulatedSeconds = 0.0
      bumpCanvasTick()
      publishState(errorMessage = null)
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid wave parameters")
    }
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
        publishState(errorMessage = "Simulation paused: invalid time step")
        return
      }
      if (engine.simulationTimeSeconds >= WRAP_TIME_SECONDS) {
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

  private fun buildUiState(errorMessage: String?): WaveTypesUiState {
    val p = engine.parameters
    val t = engine.simulationTimeSeconds
    return WaveTypesUiState(
      playbackState = playbackState,
      waveType = p.waveType,
      amplitudeM = p.amplitudeM,
      wavelengthM = p.wavelengthM,
      frequencyHz = p.frequencyHz,
      direction = p.direction,
      mixedLongitudinalRatio = p.mixedLongitudinalRatio,
      mixedPhaseDiffDeg = p.mixedPhaseDiffRad * RAD_TO_DEG,
      selectedXM = selectedXM,
      playbackSpeed = playbackSpeed,
      isEquationsExpanded = isEquationsExpanded,
      timeSeconds = t,
      waveNumberRadPerM = p.waveNumberRadPerM,
      angularFrequencyRadPerS = p.angularFrequencyRadPerS,
      periodSeconds = p.periodSeconds,
      waveSpeedMPerS = p.waveSpeedMPerS,
      longitudinalAmplitudeM = p.longitudinalAmplitudeM,
      transverseAmplitudeM = p.transverseAmplitudeM,
      maxLongitudinalStrain = p.maxLongitudinalStrain,
      isSmallAmplitudeValid = p.isSmallAmplitudeValid,
      trajectoryKind = p.trajectoryKind,
      selectedParticle = engine.evaluateParticle(selectedXM, t),
      selectedOrbit = selectedOrbit,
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

/** ViewModel wrapper owning [WaveTypesController] across configuration changes. */
class WaveTypesViewModel : ViewModel() {
  val controller: WaveTypesController = WaveTypesController()
}
