package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.TorsionalBodyShape
import com.example.physics.waves.TorsionalPendulumEngine
import com.example.physics.waves.TorsionalPendulumParameters
import com.example.physics.waves.TorsionalPendulumSnapshot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Valid interactive slider bounds for the Torsional Pendulum screen (SI units). */
object TorsionalControlRanges {
  const val MIN_INERTIA_KG_M2: Double = 0.02
  const val MAX_INERTIA_KG_M2: Double = 5.0

  const val MIN_KAPPA_NM_PER_RAD: Double = 0.05
  const val MAX_KAPPA_NM_PER_RAD: Double = 10.0

  const val MIN_ANGLE_DEG: Double = -360.0
  const val MAX_ANGLE_DEG: Double = 360.0

  const val MIN_OMEGA_RAD_PER_S: Double = -6.0
  const val MAX_OMEGA_RAD_PER_S: Double = 6.0
}

/** Physically consistent centroidal rigid-body presets pivoted along their symmetry axis. */
enum class TorsionalBodyPreset(
  val shape: TorsionalBodyShape,
  val momentOfInertiaKgM2: Double,
  val descriptionHint: String,
  val testTag: String,
) {
  /** Solid uniform disk: `m = 2.0 kg, R = 0.40 m -> I = ½mR² = 0.160 kg·m²`. */
  SOLID_DISK(
    shape = TorsionalBodyShape.SOLID_DISK,
    momentOfInertiaKgM2 = 0.16,
    descriptionHint = "m=2.0 kg, R=0.40 m → I = ½mR²",
    testTag = "torsional_preset_disk",
  ),

  /** Thin circular ring: `m = 1.5 kg, R = 0.40 m -> I = mR² = 0.240 kg·m²`. */
  THIN_RING(
    shape = TorsionalBodyShape.THIN_RING,
    momentOfInertiaKgM2 = 0.24,
    descriptionHint = "m=1.5 kg, R=0.40 m → I = mR²",
    testTag = "torsional_preset_ring",
  ),

  /** Uniform thin rod (center pivot): `m = 1.8 kg, L = 1.00 m -> I = mL²/12 = 0.150 kg·m²`. */
  UNIFORM_ROD(
    shape = TorsionalBodyShape.UNIFORM_ROD,
    momentOfInertiaKgM2 = 0.15,
    descriptionHint = "m=1.8 kg, L=1.00 m → I = mL²/12",
    testTag = "torsional_preset_rod",
  ),

  /** User-adjustable rigid body rotor (`I` freely controlled by slider). */
  CUSTOM_BODY(
    shape = TorsionalBodyShape.CUSTOM_BODY,
    momentOfInertiaKgM2 = 0.50,
    descriptionHint = "Adjustable I via slider",
    testTag = "torsional_preset_custom",
  ),
}

/** Immutable UI state for the Torsional Pendulum learning experiment. */
data class TorsionalPendulumUiState(
  val playbackState: ShmPlaybackState,
  val bodyShape: TorsionalBodyShape,
  val momentOfInertiaKgM2: Double,
  val torsionalConstantNmPerRad: Double,
  val initialAngleDeg: Double,
  val initialAngularVelocityRadPerS: Double,
  val showRotationTrail: Boolean,
  val showTimePlots: Boolean,
  val isEquationsExpanded: Boolean,
  val snapshot: TorsionalPendulumSnapshot,
  val errorMessage: String? = null,
) {
  val activePreset: TorsionalBodyPreset?
    get() = TorsionalBodyPreset.entries.firstOrNull {
      it.shape == bodyShape &&
        (it.shape == TorsionalBodyShape.CUSTOM_BODY || abs(it.momentOfInertiaKgM2 - momentOfInertiaKgM2) < 1e-3)
    }
}

/**
 * UI-independent controller managing fixed-step playback, a bounded primitive `(t, θ, ω)`
 * history ring buffer for plots/rotation trail, and throttled telemetry for [TorsionalPendulumEngine].
 */
class TorsionalPendulumController(
  initialParameters: TorsionalPendulumParameters = TorsionalPendulumParameters(),
) {
  val engine: TorsionalPendulumEngine = TorsionalPendulumEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private val historyTimes = DoubleArray(MAX_HISTORY_SAMPLES)
  private val historyAngles = DoubleArray(MAX_HISTORY_SAMPLES)
  private val historyOmegas = DoubleArray(MAX_HISTORY_SAMPLES)
  private var historyHead: Int = 0
  private var historyCount: Int = 0

  private var bodyShape: TorsionalBodyShape = TorsionalBodyShape.SOLID_DISK
  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0
  private var sampleAccumulator: Double = 0.0

  private var showRotationTrail: Boolean = true
  private var showTimePlots: Boolean = true
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(engine.snapshot(), errorMessage = null))
  val uiState: StateFlow<TorsionalPendulumUiState> = _uiState.asStateFlow()

  init {
    recordHistorySample(0.0, engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
  }

  val historySampleCount: Int
    get() = historyCount

  fun historyTimeAt(index: Int): Double {
    val start = if (historyCount < MAX_HISTORY_SAMPLES) 0 else historyHead
    return historyTimes[(start + index) % MAX_HISTORY_SAMPLES]
  }

  fun historyAngleAt(index: Int): Double {
    val start = if (historyCount < MAX_HISTORY_SAMPLES) 0 else historyHead
    return historyAngles[(start + index) % MAX_HISTORY_SAMPLES]
  }

  fun historyOmegaAt(index: Int): Double {
    val start = if (historyCount < MAX_HISTORY_SAMPLES) 0 else historyHead
    return historyOmegas[(start + index) % MAX_HISTORY_SAMPLES]
  }

  fun anglePlotScaleRad(): Double = max(engine.parameters.maxAngleRad * 1.15, Math.toRadians(20.0))

  fun omegaPlotScaleRadPerS(): Double = max(engine.parameters.maxAngularVelocityRadPerS * 1.15, 0.5)

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    if (playbackState == ShmPlaybackState.READY) {
      resetHistory()
      recordHistorySample(0.0, engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
    }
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
    sampleAccumulator = 0.0
    engine.reset()
    resetHistory()
    recordHistorySample(0.0, engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyBodyPreset(preset: TorsionalBodyPreset) {
    bodyShape = preset.shape
    applyParameters(
      momentOfInertiaKgM2 = if (preset == TorsionalBodyPreset.CUSTOM_BODY) {
        engine.parameters.momentOfInertiaKgM2
      } else {
        preset.momentOfInertiaKgM2
      },
    )
  }

  fun applyParameters(
    momentOfInertiaKgM2: Double = engine.parameters.momentOfInertiaKgM2,
    torsionalConstantNmPerRad: Double = engine.parameters.torsionalConstantNmPerRad,
    initialAngleDeg: Double = Math.toDegrees(engine.parameters.initialAngleRad),
    initialAngularVelocityRadPerS: Double = engine.parameters.initialAngularVelocityRadPerS,
  ) {
    val clampedI = momentOfInertiaKgM2.coerceIn(
      TorsionalControlRanges.MIN_INERTIA_KG_M2,
      TorsionalControlRanges.MAX_INERTIA_KG_M2,
    )
    val clampedK = torsionalConstantNmPerRad.coerceIn(
      TorsionalControlRanges.MIN_KAPPA_NM_PER_RAD,
      TorsionalControlRanges.MAX_KAPPA_NM_PER_RAD,
    )
    val clampedAngleDeg = initialAngleDeg.coerceIn(
      TorsionalControlRanges.MIN_ANGLE_DEG,
      TorsionalControlRanges.MAX_ANGLE_DEG,
    )
    val clampedOmega = initialAngularVelocityRadPerS.coerceIn(
      TorsionalControlRanges.MIN_OMEGA_RAD_PER_S,
      TorsionalControlRanges.MAX_OMEGA_RAD_PER_S,
    )

    try {
      val next = TorsionalPendulumParameters(
        momentOfInertiaKgM2 = clampedI,
        torsionalConstantNmPerRad = clampedK,
        initialAngleRad = clampedAngleDeg * (PI / 180.0),
        initialAngularVelocityRadPerS = clampedOmega,
      )
      engine.configure(next)
      playbackState = ShmPlaybackState.READY
      lastFrameNanos = NO_FRAME_TIME
      lastTelemetryNanos = NO_FRAME_TIME
      accumulatedSeconds = 0.0
      sampleAccumulator = 0.0
      resetHistory()
      recordHistorySample(0.0, engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
      bumpCanvasTick()
      publishState(errorMessage = null)
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid torsional pendulum parameters")
    }
  }

  fun setShowRotationTrail(enabled: Boolean) {
    if (showRotationTrail == enabled) return
    showRotationTrail = enabled
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setShowTimePlots(enabled: Boolean) {
    if (showTimePlots == enabled) return
    showTimePlots = enabled
    bumpCanvasTick()
    publishState(errorMessage = null)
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

    val frameDt = (deltaNanos / 1_000_000_000.0).coerceAtMost(MAX_FRAME_DT_SECONDS)
    accumulatedSeconds += frameDt

    var steps = 0
    var stepped = false
    while (accumulatedSeconds + ACCUMULATOR_EPS >= FIXED_DT && steps < MAX_STEPS_PER_FRAME) {
      if (!engine.step(FIXED_DT)) {
        playbackState = ShmPlaybackState.PAUSED
        accumulatedSeconds = 0.0
        publishState(errorMessage = "Simulation paused: numerical step failed")
        return
      }
      accumulatedSeconds -= FIXED_DT
      sampleAccumulator += FIXED_DT
      if (sampleAccumulator + ACCUMULATOR_EPS >= HISTORY_SAMPLE_INTERVAL_SECONDS) {
        sampleAccumulator = 0.0
        recordHistorySample(
          engine.simulationTimeSeconds,
          engine.currentAngleRad,
          engine.currentAngularVelocityRadPerS,
        )
      }
      steps++
      stepped = true
    }

    if (steps == MAX_STEPS_PER_FRAME && accumulatedSeconds > FIXED_DT) {
      accumulatedSeconds = 0.0
    }

    if (stepped) {
      bumpCanvasTick()
      if (lastTelemetryNanos == NO_FRAME_TIME || frameTimeNanos - lastTelemetryNanos >= TELEMETRY_INTERVAL_NANOS) {
        lastTelemetryNanos = frameTimeNanos
        publishState(errorMessage = null)
      }
    }
  }

  private fun recordHistorySample(t: Double, angleRad: Double, omegaRadPerS: Double) {
    if (!t.isFinite() || !angleRad.isFinite() || !omegaRadPerS.isFinite()) return
    historyTimes[historyHead] = t
    historyAngles[historyHead] = angleRad
    historyOmegas[historyHead] = omegaRadPerS
    historyHead = (historyHead + 1) % MAX_HISTORY_SAMPLES
    if (historyCount < MAX_HISTORY_SAMPLES) historyCount++
  }

  private fun resetHistory() {
    historyHead = 0
    historyCount = 0
  }

  private fun bumpCanvasTick() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publishState(errorMessage: String?) {
    _uiState.value = buildUiState(engine.snapshot(), errorMessage = errorMessage)
  }

  private fun buildUiState(
    snapshot: TorsionalPendulumSnapshot,
    errorMessage: String?,
  ): TorsionalPendulumUiState {
    val p = engine.parameters
    return TorsionalPendulumUiState(
      playbackState = playbackState,
      bodyShape = bodyShape,
      momentOfInertiaKgM2 = p.momentOfInertiaKgM2,
      torsionalConstantNmPerRad = p.torsionalConstantNmPerRad,
      initialAngleDeg = Math.toDegrees(p.initialAngleRad),
      initialAngularVelocityRadPerS = p.initialAngularVelocityRadPerS,
      showRotationTrail = showRotationTrail,
      showTimePlots = showTimePlots,
      isEquationsExpanded = isEquationsExpanded,
      snapshot = snapshot,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 120.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 12
    const val TELEMETRY_INTERVAL_NANOS: Long = 83_000_000L
    const val HISTORY_SAMPLE_INTERVAL_SECONDS: Double = 1.0 / 60.0
    const val MAX_HISTORY_SAMPLES: Int = 480
    private const val ACCUMULATOR_EPS: Double = 1e-9
    private const val NO_FRAME_TIME: Long = -1L
  }
}

/** Configuration-change surviving holder for [TorsionalPendulumController]. */
class TorsionalPendulumViewModel : ViewModel() {
  val controller: TorsionalPendulumController = TorsionalPendulumController()
}
