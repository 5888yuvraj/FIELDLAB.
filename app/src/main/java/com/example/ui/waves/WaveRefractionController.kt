package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.RefractionBendingDirection
import com.example.physics.waves.RefractionRegime
import com.example.physics.waves.WaveRefractionEngine
import com.example.physics.waves.WaveRefractionParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Six educational presets for W31 — Refraction of Waves (Curriculum W49). */
enum class WaveRefractionPreset(val testTag: String) {
  TOWARD_NORMAL("w31_preset_toward"),
  AWAY_FROM_NORMAL("w31_preset_away"),
  NORMAL_INCIDENCE("w31_preset_normal"),
  CRITICAL_ANGLE("w31_preset_critical"),
  TIR("w31_preset_tir"),
  MATCHED("w31_preset_matched"),
}

/** Validated SI slider ranges for W31 controls. */
object WaveRefractionControlRanges {
  const val MIN_SPEED_M_S = 0.8
  const val MAX_SPEED_M_S = 4.5
  const val MIN_FREQUENCY_HZ = 0.5
  const val MAX_FREQUENCY_HZ = 2.5
  const val MIN_ANGLE_DEG = 0.0
  const val MAX_ANGLE_DEG = 85.0
}

/** Immutable UI state for W31 — Refraction of Waves. */
data class WaveRefractionUiState(
  val playbackState: ShmPlaybackState,
  val timeSeconds: Double,
  val speed1MPerS: Double,
  val speed2MPerS: Double,
  val frequencyHz: Double,
  val incidentAngleDeg: Double,
  val refractedAngleDeg: Double?,
  val reflectedAngleDeg: Double,
  val criticalAngleDeg: Double?,
  val hasCriticalAngle: Boolean,
  val deflectionDeg: Double?,
  val wavelength1M: Double,
  val wavelength2M: Double,
  val wavelengthRatio: Double,
  val relativeIndexN21: Double,
  val snellInvariantMedium1: Double,
  val snellInvariantMedium2: Double?,
  val boundaryCrestSpacingM: Double?,
  val evanescentDecayConstantPerM: Double?,
  val regime: RefractionRegime,
  val bendingDirection: RefractionBendingDirection,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing deterministic wave playback, presets, and live SI telemetry
 * for [WaveRefractionEngine].
 */
class WaveRefractionController(
  initialParameters: WaveRefractionParameters = WaveRefractionParameters.towardNormal(),
) {
  val engine: WaveRefractionEngine = WaveRefractionEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var playbackSpeed: Double = 0.85
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<WaveRefractionUiState> = _uiState.asStateFlow()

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

  fun applyPreset(preset: WaveRefractionPreset) {
    val next = when (preset) {
      WaveRefractionPreset.TOWARD_NORMAL -> WaveRefractionParameters.towardNormal()
      WaveRefractionPreset.AWAY_FROM_NORMAL -> WaveRefractionParameters.awayFromNormal()
      WaveRefractionPreset.NORMAL_INCIDENCE -> WaveRefractionParameters.normalIncidence()
      WaveRefractionPreset.CRITICAL_ANGLE -> WaveRefractionParameters.criticalAngle()
      WaveRefractionPreset.TIR -> WaveRefractionParameters.totalInternalReflection()
      WaveRefractionPreset.MATCHED -> WaveRefractionParameters.matchedMedia()
    }
    engine.configure(next, resetTime = true)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyParameters(
    speed1MPerS: Double = engine.parameters.speed1MPerS,
    speed2MPerS: Double = engine.parameters.speed2MPerS,
    frequencyHz: Double = engine.parameters.frequencyHz,
    incidentAngleDeg: Double = engine.parameters.incidentAngleDeg,
  ) {
    val r = WaveRefractionControlRanges
    val next = try {
      engine.parameters.copy(
        speed1MPerS = speed1MPerS.coerceIn(r.MIN_SPEED_M_S, r.MAX_SPEED_M_S),
        speed2MPerS = speed2MPerS.coerceIn(r.MIN_SPEED_M_S, r.MAX_SPEED_M_S),
        frequencyHz = frequencyHz.coerceIn(r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ),
        incidentAngleDeg = incidentAngleDeg.coerceIn(r.MIN_ANGLE_DEG, r.MAX_ANGLE_DEG),
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid parameters")
      return
    }
    engine.configure(next, resetTime = false)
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

  private fun buildUiState(errorMessage: String?): WaveRefractionUiState {
    val p = engine.parameters
    return WaveRefractionUiState(
      playbackState = playbackState,
      timeSeconds = engine.timeSeconds,
      speed1MPerS = p.speed1MPerS,
      speed2MPerS = p.speed2MPerS,
      frequencyHz = p.frequencyHz,
      incidentAngleDeg = p.incidentAngleDeg,
      refractedAngleDeg = p.refractedAngleDeg,
      reflectedAngleDeg = p.reflectedAngleDeg,
      criticalAngleDeg = p.criticalAngleDeg,
      hasCriticalAngle = p.hasCriticalAngle,
      deflectionDeg = p.deflectionDeg,
      wavelength1M = p.wavelength1M,
      wavelength2M = p.wavelength2M,
      wavelengthRatio = p.wavelengthRatio,
      relativeIndexN21 = p.relativeIndexN21,
      snellInvariantMedium1 = p.snellInvariantMedium1,
      snellInvariantMedium2 = p.snellInvariantMedium2,
      boundaryCrestSpacingM = p.boundaryCrestSpacingM,
      evanescentDecayConstantPerM = p.evanescentDecayConstantPerM,
      regime = p.regime,
      bendingDirection = p.bendingDirection,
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

/** ViewModel wrapper owning [WaveRefractionController] across configuration changes. */
class WaveRefractionViewModel : ViewModel() {
  val controller: WaveRefractionController = WaveRefractionController()
}
