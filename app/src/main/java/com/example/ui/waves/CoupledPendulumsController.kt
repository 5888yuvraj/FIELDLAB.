package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.CoupledPendulumsEngine
import com.example.physics.waves.CoupledPendulumsParameters
import com.example.physics.waves.CoupledPendulumsSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** One-tap pedagogical presets for W17 Coupled Pendulums. */
enum class CoupledPendulumsPreset(val testTag: String) {
  SYMMETRIC("w17_preset_symmetric"),
  ASYMMETRIC("w17_preset_asymmetric"),
  IN_PHASE("w17_preset_in_phase"),
  OUT_OF_PHASE("w17_preset_out_of_phase"),
}

/** Validated SI slider ranges for the W17 Coupled Pendulums module. */
object CoupledPendulumsControlRanges {
  const val MIN_MASS_KG = 0.2
  const val MAX_MASS_KG = 5.0
  const val MIN_LENGTH_M = 0.4
  const val MAX_LENGTH_M = 2.0
  const val MIN_SPRING_N_PER_M = 0.0
  const val MAX_SPRING_N_PER_M = 20.0
  const val MIN_GRAVITY_M_PER_S2 = 1.0
  const val MAX_GRAVITY_M_PER_S2 = 20.0
  const val MIN_ANGLE_DEG = -25.0
  const val MAX_ANGLE_DEG = 25.0
  const val MIN_OMEGA_RAD_PER_S = -2.0
  const val MAX_OMEGA_RAD_PER_S = 2.0
}

/** Immutable UI state for W17 Coupled Pendulums. */
data class CoupledPendulumsUiState(
  val playbackState: ShmPlaybackState,
  val mass1Kg: Double,
  val mass2Kg: Double,
  val length1M: Double,
  val length2M: Double,
  val gravityMPerS2: Double,
  val couplingSpringNPerM: Double,
  val initialTheta1Deg: Double,
  val initialTheta2Deg: Double,
  val initialOmega1RadPerS: Double,
  val initialOmega2RadPerS: Double,
  val showModeOverlay: Boolean,
  val isEquationsExpanded: Boolean,
  val snapshot: CoupledPendulumsSnapshot,
  val angleScaleRad: Double,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing fixed-step playback, bounded dual-trace `(t, θ₁, θ₂)`
 * history (reusing [CoupledSampleBuffer]), and throttled telemetry for [CoupledPendulumsEngine].
 */
class CoupledPendulumsController(
  initialParameters: CoupledPendulumsParameters = CoupledPendulumsParameters.symmetric(),
) {
  val engine: CoupledPendulumsEngine = CoupledPendulumsEngine(initialParameters)
  val sampleBuffer: CoupledSampleBuffer = CoupledSampleBuffer()

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0
  private var sampleAccumulator: Double = 0.0

  private var showModeOverlay: Boolean = true
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(engine.snapshot(), errorMessage = null))
  val uiState: StateFlow<CoupledPendulumsUiState> = _uiState.asStateFlow()

  init {
    sampleBuffer.append(0.0, engine.angle1Rad, engine.angle2Rad)
  }

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    if (playbackState == ShmPlaybackState.READY) {
      sampleBuffer.clear()
      sampleBuffer.append(0.0, engine.angle1Rad, engine.angle2Rad)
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
    sampleBuffer.clear()
    sampleBuffer.append(0.0, engine.angle1Rad, engine.angle2Rad)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyPreset(preset: CoupledPendulumsPreset) {
    val next = when (preset) {
      CoupledPendulumsPreset.SYMMETRIC -> CoupledPendulumsParameters.symmetric()
      CoupledPendulumsPreset.ASYMMETRIC -> CoupledPendulumsParameters.asymmetric()
      CoupledPendulumsPreset.IN_PHASE ->
        CoupledPendulumsParameters.pureMode(engine.parameters, modeIndex = 1, peakAngleRad = 10.0 * PI / 180.0)
      CoupledPendulumsPreset.OUT_OF_PHASE ->
        CoupledPendulumsParameters.pureMode(engine.parameters, modeIndex = 2, peakAngleRad = 10.0 * PI / 180.0)
    }
    configureParameters(next)
  }

  fun applyParameters(
    mass1Kg: Double = engine.parameters.mass1Kg,
    mass2Kg: Double = engine.parameters.mass2Kg,
    length1M: Double = engine.parameters.length1M,
    length2M: Double = engine.parameters.length2M,
    gravityMPerS2: Double = engine.parameters.gravityMPerS2,
    couplingSpringNPerM: Double = engine.parameters.couplingSpringNPerM,
    initialTheta1Deg: Double = engine.parameters.initialTheta1Rad * RAD_TO_DEG,
    initialTheta2Deg: Double = engine.parameters.initialTheta2Rad * RAD_TO_DEG,
    initialOmega1RadPerS: Double = engine.parameters.initialOmega1RadPerS,
    initialOmega2RadPerS: Double = engine.parameters.initialOmega2RadPerS,
  ) {
    val r = CoupledPendulumsControlRanges
    val next = try {
      CoupledPendulumsParameters(
        mass1Kg = mass1Kg.coerceIn(r.MIN_MASS_KG, r.MAX_MASS_KG),
        mass2Kg = mass2Kg.coerceIn(r.MIN_MASS_KG, r.MAX_MASS_KG),
        length1M = length1M.coerceIn(r.MIN_LENGTH_M, r.MAX_LENGTH_M),
        length2M = length2M.coerceIn(r.MIN_LENGTH_M, r.MAX_LENGTH_M),
        gravityMPerS2 = gravityMPerS2.coerceIn(r.MIN_GRAVITY_M_PER_S2, r.MAX_GRAVITY_M_PER_S2),
        couplingSpringNPerM = couplingSpringNPerM.coerceIn(r.MIN_SPRING_N_PER_M, r.MAX_SPRING_N_PER_M),
        initialTheta1Rad = initialTheta1Deg.coerceIn(r.MIN_ANGLE_DEG, r.MAX_ANGLE_DEG) * DEG_TO_RAD,
        initialTheta2Rad = initialTheta2Deg.coerceIn(r.MIN_ANGLE_DEG, r.MAX_ANGLE_DEG) * DEG_TO_RAD,
        initialOmega1RadPerS = initialOmega1RadPerS.coerceIn(r.MIN_OMEGA_RAD_PER_S, r.MAX_OMEGA_RAD_PER_S),
        initialOmega2RadPerS = initialOmega2RadPerS.coerceIn(r.MIN_OMEGA_RAD_PER_S, r.MAX_OMEGA_RAD_PER_S),
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid coupled pendulum parameters")
      return
    }
    configureParameters(next)
  }

  private fun configureParameters(next: CoupledPendulumsParameters) {
    try {
      engine.configure(next)
      playbackState = ShmPlaybackState.READY
      lastFrameNanos = NO_FRAME_TIME
      lastTelemetryNanos = NO_FRAME_TIME
      accumulatedSeconds = 0.0
      sampleAccumulator = 0.0
      sampleBuffer.clear()
      sampleBuffer.append(0.0, engine.angle1Rad, engine.angle2Rad)
      bumpCanvasTick()
      publishState(errorMessage = null)
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid coupled pendulum parameters")
    }
  }

  fun setShowModeOverlay(enabled: Boolean) {
    if (showModeOverlay == enabled) return
    showModeOverlay = enabled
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
      if (sampleAccumulator + ACCUMULATOR_EPS >= SAMPLE_INTERVAL_SECONDS) {
        sampleBuffer.append(engine.simulationTimeSeconds, engine.angle1Rad, engine.angle2Rad)
        sampleAccumulator = 0.0
      }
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
    _uiState.value = buildUiState(engine.snapshot(), errorMessage)
  }

  private fun buildUiState(
    snapshot: CoupledPendulumsSnapshot,
    errorMessage: String?,
  ): CoupledPendulumsUiState {
    val p = engine.parameters
    val e0 = snapshot.initialTotalEnergyJ.coerceAtLeast(0.0)
    val bound1 = sqrt(2.0 * e0 / (p.mass1Kg * p.gravityMPerS2 * p.length1M))
    val bound2 = sqrt(2.0 * e0 / (p.mass2Kg * p.gravityMPerS2 * p.length2M))
    val angleScale = max(
      max(abs(p.initialTheta1Rad), abs(p.initialTheta2Rad)),
      max(bound1, bound2),
    ).coerceAtLeast(MIN_ANGLE_SCALE_RAD)

    return CoupledPendulumsUiState(
      playbackState = playbackState,
      mass1Kg = p.mass1Kg,
      mass2Kg = p.mass2Kg,
      length1M = p.length1M,
      length2M = p.length2M,
      gravityMPerS2 = p.gravityMPerS2,
      couplingSpringNPerM = p.couplingSpringNPerM,
      initialTheta1Deg = p.initialTheta1Rad * RAD_TO_DEG,
      initialTheta2Deg = p.initialTheta2Rad * RAD_TO_DEG,
      initialOmega1RadPerS = p.initialOmega1RadPerS,
      initialOmega2RadPerS = p.initialOmega2RadPerS,
      showModeOverlay = showModeOverlay,
      isEquationsExpanded = isEquationsExpanded,
      snapshot = snapshot,
      angleScaleRad = angleScale,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 120.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 8
    const val SAMPLE_INTERVAL_SECONDS: Double = 1.0 / 30.0
    private const val TELEMETRY_INTERVAL_NANOS: Long = 50_000_000L
    private const val ACCUMULATOR_EPS: Double = 1e-12
    private const val NO_FRAME_TIME: Long = -1L
    private const val MIN_ANGLE_SCALE_RAD: Double = 0.12
    private const val DEG_TO_RAD: Double = PI / 180.0
    private const val RAD_TO_DEG: Double = 180.0 / PI
  }
}

/** ViewModel wrapper owning [CoupledPendulumsController] across configuration changes. */
class CoupledPendulumsViewModel : ViewModel() {
  val controller: CoupledPendulumsController = CoupledPendulumsController()
}
