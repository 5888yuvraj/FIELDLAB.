package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.BrewsterReflectionResult
import com.example.physics.waves.PolarizationIncidentKind
import com.example.physics.waves.PolarizationState
import com.example.physics.waves.PolarizerAnalyzerResult
import com.example.physics.waves.WavePolarizationEngine
import com.example.physics.waves.WavePolarizationParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI

/** Nine requested presets for W36 — Polarization of Waves (Curriculum W54). */
enum class WavePolarizationPreset(val testTag: String) {
  HORIZONTAL("w36_preset_horizontal"),
  VERTICAL("w36_preset_vertical"),
  DIAGONAL("w36_preset_diagonal"),
  CIRCULAR("w36_preset_circular"),
  ELLIPTICAL("w36_preset_elliptical"),
  UNPOLARIZED("w36_preset_unpolarized"),
  CROSSED("w36_preset_crossed"),
  PARALLEL("w36_preset_parallel"),
  BREWSTER("w36_preset_brewster"),
}

/** Validated interactive slider bounds for W36. */
object WavePolarizationControlRanges {
  const val MIN_AMPLITUDE = 0.0
  const val MAX_AMPLITUDE = 1.0
  const val MIN_PHASE_DEG = -180.0
  const val MAX_PHASE_DEG = 180.0
  const val MIN_AXIS_DEG = 0.0
  const val MAX_AXIS_DEG = 180.0
  const val MIN_INDEX = 1.0
  const val MAX_INDEX = 2.5
  const val MIN_INCIDENT_DEG = 0.0
  const val MAX_INCIDENT_DEG = 89.0
}

/** Immutable UI state for W36 — Polarization of Waves. */
data class WavePolarizationUiState(
  val playbackState: ShmPlaybackState,
  val timeSeconds: Double,
  val incidentKind: PolarizationIncidentKind,
  val amplitudeX: Double,
  val amplitudeY: Double,
  val phaseDiffDeg: Double,
  val polarizationState: PolarizationState,
  val orientationAngleDeg: Double?,
  val polarizerAxisDeg: Double,
  val analyzerAxisDeg: Double,
  val polarizerResult: PolarizerAnalyzerResult,
  val refractiveIndex1: Double,
  val refractiveIndex2: Double,
  val incidentAngleDeg: Double,
  val brewsterResult: BrewsterReflectionResult,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing animation playback, presets, polarizer/analyzer
 * Malus's law updates, and Brewster reflection telemetry for [WavePolarizationEngine].
 */
class WavePolarizationController(
  initialParameters: WavePolarizationParameters = WavePolarizationParameters.diagonal(),
) {
  val engine: WavePolarizationEngine = WavePolarizationEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var playbackSpeed: Double = 1.0
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<WavePolarizationUiState> = _uiState.asStateFlow()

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

  fun applyPreset(preset: WavePolarizationPreset) {
    val next = when (preset) {
      WavePolarizationPreset.HORIZONTAL -> WavePolarizationParameters.horizontal()
      WavePolarizationPreset.VERTICAL -> WavePolarizationParameters.vertical()
      WavePolarizationPreset.DIAGONAL -> WavePolarizationParameters.diagonal()
      WavePolarizationPreset.CIRCULAR -> WavePolarizationParameters.circular()
      WavePolarizationPreset.ELLIPTICAL -> WavePolarizationParameters.elliptical()
      WavePolarizationPreset.UNPOLARIZED -> WavePolarizationParameters.unpolarized()
      WavePolarizationPreset.CROSSED -> WavePolarizationParameters.crossedPolarizers()
      WavePolarizationPreset.PARALLEL -> WavePolarizationParameters.parallelPolarizers()
      WavePolarizationPreset.BREWSTER -> WavePolarizationParameters.brewsterAngle()
    }
    engine.configure(next)
    engine.reset()
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyParameters(
    incidentKind: PolarizationIncidentKind = engine.parameters.incidentKind,
    amplitudeX: Double = engine.parameters.amplitudeX,
    amplitudeY: Double = engine.parameters.amplitudeY,
    phaseDiffDeg: Double = engine.parameters.wrappedPhaseDiffDeg,
    polarizerAxisDeg: Double = engine.parameters.polarizerAxisDeg,
    analyzerAxisDeg: Double = engine.parameters.analyzerAxisDeg,
    refractiveIndex1: Double = engine.parameters.refractiveIndex1,
    refractiveIndex2: Double = engine.parameters.refractiveIndex2,
    incidentAngleDeg: Double = engine.parameters.incidentAngleDeg,
  ) {
    val r = WavePolarizationControlRanges
    val next = try {
      engine.parameters.copy(
        incidentKind = incidentKind,
        amplitudeX = amplitudeX.coerceIn(r.MIN_AMPLITUDE, r.MAX_AMPLITUDE),
        amplitudeY = amplitudeY.coerceIn(r.MIN_AMPLITUDE, r.MAX_AMPLITUDE),
        phaseDiffRad = phaseDiffDeg.coerceIn(r.MIN_PHASE_DEG, r.MAX_PHASE_DEG) * PI / 180.0,
        polarizerAxisDeg = polarizerAxisDeg.coerceIn(r.MIN_AXIS_DEG, r.MAX_AXIS_DEG),
        analyzerAxisDeg = analyzerAxisDeg.coerceIn(r.MIN_AXIS_DEG, r.MAX_AXIS_DEG),
        refractiveIndex1 = refractiveIndex1.coerceIn(r.MIN_INDEX, r.MAX_INDEX),
        refractiveIndex2 = refractiveIndex2.coerceIn(r.MIN_INDEX, r.MAX_INDEX),
        incidentAngleDeg = incidentAngleDeg.coerceIn(r.MIN_INCIDENT_DEG, r.MAX_INCIDENT_DEG),
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid parameters")
      return
    }
    engine.configure(next)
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

  private fun buildUiState(errorMessage: String?): WavePolarizationUiState {
    val p = engine.parameters
    return WavePolarizationUiState(
      playbackState = playbackState,
      timeSeconds = engine.timeSeconds,
      incidentKind = p.incidentKind,
      amplitudeX = p.amplitudeX,
      amplitudeY = p.amplitudeY,
      phaseDiffDeg = p.wrappedPhaseDiffDeg,
      polarizationState = p.polarizationState,
      orientationAngleDeg = p.orientationAngleDeg,
      polarizerAxisDeg = p.polarizerAxisDeg,
      analyzerAxisDeg = p.analyzerAxisDeg,
      polarizerResult = engine.analyzePolarizers(),
      refractiveIndex1 = p.refractiveIndex1,
      refractiveIndex2 = p.refractiveIndex2,
      incidentAngleDeg = p.incidentAngleDeg,
      brewsterResult = engine.analyzeBrewsterReflection(),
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

/** ViewModel wrapper owning [WavePolarizationController] across configuration changes. */
class WavePolarizationViewModel : ViewModel() {
  val controller: WavePolarizationController = WavePolarizationController()
}
