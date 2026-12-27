package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.WaveEquationBoundary
import com.example.physics.waves.WaveEquationConfig
import com.example.physics.waves.WaveEquationEngine
import com.example.physics.waves.WaveEquationProfile
import com.example.physics.waves.WaveEquationSnapshot
import com.example.physics.waves.WaveEquationStepStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

/** Five required presets for W23 Wave Equation. */
enum class WaveEquationPreset(val testTag: String) {
  TRAVELING_GAUSSIAN("w23_preset_gaussian"),
  SINUSOIDAL_TRAVELING("w23_preset_sine"),
  STANDING_WAVE("w23_preset_standing"),
  FIXED_END_STRING("w23_preset_fixed_end"),
  PERIODIC_WAVE("w23_preset_periodic"),
}

/** Validated interactive parameter ranges for W23. */
object WaveEquationControlRanges {
  const val MIN_WAVE_SPEED_M_PER_S = 0.5
  const val MAX_WAVE_SPEED_M_PER_S = 5.0
  const val MIN_GRID_SEGMENTS = 16
  const val MAX_GRID_SEGMENTS = 140
  const val MIN_CFL_FACTOR = 0.2
  /** Intentionally extends above 1.0 so learners can trigger and observe explicit CFL rejection. */
  const val MAX_CFL_FACTOR = 1.25
}

/** Immutable UI state for W23 Wave Equation. */
data class WaveEquationUiState(
  val playbackState: ShmPlaybackState,
  val waveSpeedMPerS: Double,
  val gridSegments: Int,
  val dxM: Double,
  val timeStepSeconds: Double,
  val courantNumber: Double,
  val maxStableTimeStepSeconds: Double,
  val isCflStable: Boolean,
  val boundary: WaveEquationBoundary,
  val profile: WaveEquationProfile,
  val hasAnalyticalReference: Boolean,
  val showAnalyticalOverlay: Boolean,
  val showGridPoints: Boolean,
  val showInitialProfile: Boolean,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val snapshot: WaveEquationSnapshot,
  val statusMessage: String? = null,
)

/**
 * UI-independent controller managing deterministic fixed-step CTCS evolution, explicit CFL
 * rejection messaging, and throttled telemetry for W23 [WaveEquationEngine].
 */
class WaveEquationController(
  initialConfig: WaveEquationConfig = WaveEquationConfig.travelingGaussian(),
) {
  val engine: WaveEquationEngine = WaveEquationEngine(initialConfig)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var showAnalyticalOverlay: Boolean = true
  private var showGridPoints: Boolean = true
  private var showInitialProfile: Boolean = true
  private var playbackSpeed: Double = 1.0
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(statusMessage = null))
  val uiState: StateFlow<WaveEquationUiState> = _uiState.asStateFlow()

  fun start() {
    if (!engine.config.isCflStable) {
      playbackState = ShmPlaybackState.PAUSED
      publishState(
        statusMessage = "Unstable CFL (r = ${"%.2f".format(engine.config.courantNumber)} > 1.00): reduce Δt or CFL factor to step.",
      )
      return
    }
    if (playbackState == ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(statusMessage = null)
  }

  fun pause() {
    if (playbackState != ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(statusMessage = null)
  }

  fun resume() {
    if (!engine.config.isCflStable) {
      playbackState = ShmPlaybackState.PAUSED
      publishState(
        statusMessage = "Unstable CFL (r = ${"%.2f".format(engine.config.courantNumber)} > 1.00): reduce Δt or CFL factor to resume.",
      )
      return
    }
    if (playbackState != ShmPlaybackState.PAUSED) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(statusMessage = null)
  }

  fun reset() {
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    engine.reset()
    bumpCanvasTick()
    publishState(statusMessage = null)
  }

  fun applyPreset(preset: WaveEquationPreset) {
    val next = when (preset) {
      WaveEquationPreset.TRAVELING_GAUSSIAN -> WaveEquationConfig.travelingGaussian()
      WaveEquationPreset.SINUSOIDAL_TRAVELING -> WaveEquationConfig.sinusoidalTraveling()
      WaveEquationPreset.STANDING_WAVE -> WaveEquationConfig.standingWave()
      WaveEquationPreset.FIXED_END_STRING -> WaveEquationConfig.fixedEndString()
      WaveEquationPreset.PERIODIC_WAVE -> WaveEquationConfig.periodicWave()
    }
    configure(next)
  }

  fun setWaveSpeed(speedMPerS: Double) {
    val r = WaveEquationControlRanges
    val c = speedMPerS.coerceIn(r.MIN_WAVE_SPEED_M_PER_S, r.MAX_WAVE_SPEED_M_PER_S)
    // Keep Δt fixed when changing wave speed so learners observe r = c Δt / Δx crossing 1.0!
    configure(engine.config.copy(waveSpeedMPerS = c))
  }

  fun setGridSegments(segments: Int) {
    val r = WaveEquationControlRanges
    val n = segments.coerceIn(r.MIN_GRID_SEGMENTS, r.MAX_GRID_SEGMENTS)
    val cfg = engine.config
    val nextDx = cfg.domainLengthM / n.toDouble()
    // Preserve current target CFL factor when refining the spatial grid unless it was unstable.
    val nextDt = cfg.courantNumber.coerceAtMost(WaveEquationControlRanges.MAX_CFL_FACTOR) * nextDx / cfg.waveSpeedMPerS
    configure(cfg.copy(gridSegments = n, timeStepSeconds = nextDt))
  }

  fun setCflFactor(cflFactor: Double) {
    val r = WaveEquationControlRanges
    val factor = cflFactor.coerceIn(r.MIN_CFL_FACTOR, r.MAX_CFL_FACTOR)
    val cfg = engine.config
    val nextDt = factor * cfg.dxM / cfg.waveSpeedMPerS
    configure(cfg.copy(timeStepSeconds = nextDt))
  }

  fun setBoundary(boundary: WaveEquationBoundary) {
    configure(engine.config.copy(boundary = boundary))
  }

  fun setProfile(profile: WaveEquationProfile) {
    configure(engine.config.copy(profile = profile))
  }

  fun toggleAnalyticalOverlay() {
    showAnalyticalOverlay = !showAnalyticalOverlay
    bumpCanvasTick()
    _uiState.update { it.copy(showAnalyticalOverlay = showAnalyticalOverlay) }
  }

  fun toggleGridPoints() {
    showGridPoints = !showGridPoints
    bumpCanvasTick()
    _uiState.update { it.copy(showGridPoints = showGridPoints) }
  }

  fun toggleInitialProfile() {
    showInitialProfile = !showInitialProfile
    bumpCanvasTick()
    _uiState.update { it.copy(showInitialProfile = showInitialProfile) }
  }

  fun setPlaybackSpeed(speed: Double) {
    playbackSpeed = speed.coerceIn(0.25, 3.0)
    _uiState.update { it.copy(playbackSpeed = playbackSpeed) }
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    _uiState.update { it.copy(isEquationsExpanded = isEquationsExpanded) }
  }

  private fun configure(next: WaveEquationConfig) {
    try {
      engine.configure(next)
      playbackState = ShmPlaybackState.READY
      lastFrameNanos = NO_FRAME_TIME
      lastTelemetryNanos = NO_FRAME_TIME
      accumulatedSeconds = 0.0
      bumpCanvasTick()
      val msg = if (!next.isCflStable) {
        "CFL unstable (r = ${"%.2f".format(next.courantNumber)} > 1.00): solver will not advance."
      } else {
        null
      }
      publishState(statusMessage = msg)
    } catch (e: IllegalArgumentException) {
      publishState(statusMessage = e.message ?: "Invalid configuration")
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
      publishState(statusMessage = null)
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

    val dt = engine.config.timeStepSeconds
    val frameDt = (deltaNanos / 1_000_000_000.0).coerceAtMost(MAX_FRAME_DT_SECONDS) * playbackSpeed
    accumulatedSeconds += frameDt

    var steps = 0
    var stepped = false
    while (accumulatedSeconds + ACCUMULATOR_EPS >= dt && steps < MAX_STEPS_PER_FRAME) {
      when (engine.step()) {
        WaveEquationStepStatus.ADVANCED -> {
          accumulatedSeconds -= dt
          steps++
          stepped = true
        }
        WaveEquationStepStatus.REJECTED_CFL_UNSTABLE -> {
          playbackState = ShmPlaybackState.PAUSED
          accumulatedSeconds = 0.0
          publishState(statusMessage = "Paused: CFL unstable (r > 1.00). Reduce Δt or wave speed c.")
          return
        }
        WaveEquationStepStatus.REJECTED_INVALID_DT,
        WaveEquationStepStatus.REJECTED_NON_FINITE,
        -> {
          playbackState = ShmPlaybackState.PAUSED
          accumulatedSeconds = 0.0
          publishState(statusMessage = "Paused: numerical step rejected.")
          return
        }
      }
    }
    if (accumulatedSeconds < 0.0) accumulatedSeconds = 0.0
    if (!stepped) return

    bumpCanvasTick()
    if (lastTelemetryNanos == NO_FRAME_TIME || frameTimeNanos - lastTelemetryNanos >= TELEMETRY_INTERVAL_NANOS) {
      lastTelemetryNanos = frameTimeNanos
      publishState(statusMessage = null)
    }
  }

  private fun bumpCanvasTick() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publishState(statusMessage: String?) {
    _uiState.value = buildUiState(statusMessage)
  }

  private fun buildUiState(statusMessage: String?): WaveEquationUiState {
    val cfg = engine.config
    return WaveEquationUiState(
      playbackState = playbackState,
      waveSpeedMPerS = cfg.waveSpeedMPerS,
      gridSegments = cfg.gridSegments,
      dxM = cfg.dxM,
      timeStepSeconds = cfg.timeStepSeconds,
      courantNumber = cfg.courantNumber,
      maxStableTimeStepSeconds = cfg.maxStableTimeStepSeconds,
      isCflStable = cfg.isCflStable,
      boundary = cfg.boundary,
      profile = cfg.profile,
      hasAnalyticalReference = cfg.hasAnalyticalReference,
      showAnalyticalOverlay = showAnalyticalOverlay,
      showGridPoints = showGridPoints,
      showInitialProfile = showInitialProfile,
      playbackSpeed = playbackSpeed,
      isEquationsExpanded = isEquationsExpanded,
      snapshot = engine.snapshot(),
      statusMessage = statusMessage,
    )
  }

  companion object {
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 12
    private const val TELEMETRY_INTERVAL_NANOS: Long = 50_000_000L
    private const val ACCUMULATOR_EPS: Double = 1e-12
    private const val NO_FRAME_TIME: Long = -1L

    fun snapGridSegments(raw: Float): Int = (raw / 4f).roundToInt() * 4
  }
}

/** ViewModel wrapper owning [WaveEquationController] across configuration changes. */
class WaveEquationViewModel : ViewModel() {
  val controller: WaveEquationController = WaveEquationController()
}
