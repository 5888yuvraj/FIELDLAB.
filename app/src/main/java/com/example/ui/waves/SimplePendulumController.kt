package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.PendulumParameters
import com.example.physics.waves.PendulumSnapshot
import com.example.physics.waves.SimplePendulumEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Valid interactive parameter bounds for the Simple Pendulum screen (SI units). */
object PendulumControlRanges {
  const val MIN_LENGTH_M: Double = 0.2
  const val MAX_LENGTH_M: Double = 5.0

  const val MIN_GRAVITY_M_PER_S2: Double = 0.5
  const val MAX_GRAVITY_M_PER_S2: Double = 30.0

  const val MIN_MASS_KG: Double = 0.1
  const val MAX_MASS_KG: Double = 10.0

  const val MIN_ANGLE_DEG: Double = -170.0
  const val MAX_ANGLE_DEG: Double = 170.0
}

/** Standard uniform-gravity presets for comparing pendulum motion across celestial bodies. */
enum class PendulumGravityPreset(
  val gravityMPerS2: Double,
  val testTag: String,
) {
  EARTH(9.81, "pendulum_preset_earth"),
  MOON(1.62, "pendulum_preset_moon"),
  JUPITER(24.79, "pendulum_preset_jupiter"),
}

/** Immutable UI state for the Simple Pendulum learning experiment. */
data class SimplePendulumUiState(
  val playbackState: ShmPlaybackState,
  val lengthM: Double,
  val gravityMPerS2: Double,
  val massKg: Double,
  val initialAngleDeg: Double,
  val showShmGhost: Boolean,
  val showPhaseTrail: Boolean,
  val isEquationsExpanded: Boolean,
  val snapshot: PendulumSnapshot,
  val errorMessage: String? = null,
) {
  val activeGravityPreset: PendulumGravityPreset?
    get() = PendulumGravityPreset.entries.firstOrNull {
      abs(it.gravityMPerS2 - gravityMPerS2) < 1e-3
    }
}

/**
 * UI-independent controller managing fixed-step simulation playback, a bounded primitive
 * `(θ, ω)` phase-space ring buffer, and throttled telemetry updates for [SimplePendulumEngine].
 */
class SimplePendulumController(
  initialParameters: PendulumParameters = PendulumParameters(),
) {
  val engine: SimplePendulumEngine = SimplePendulumEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)

  /** Lightweight tick incremented per rendered frame/state reset for Canvas invalidation. */
  val canvasTick: MutableLongState get() = _canvasTick

  private val phaseAngles = DoubleArray(MAX_PHASE_SAMPLES)
  private val phaseOmegas = DoubleArray(MAX_PHASE_SAMPLES)
  private var phaseHead: Int = 0
  private var phaseCount: Int = 0

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0
  private var phaseSampleAccumulator: Double = 0.0

  private var showShmGhost: Boolean = true
  private var showPhaseTrail: Boolean = true
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(
    buildUiState(
      snapshot = engine.snapshot(),
      errorMessage = null,
    ),
  )
  val uiState: StateFlow<SimplePendulumUiState> = _uiState.asStateFlow()

  init {
    recordPhaseSample(engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
  }

  /** Number of valid `(θ, ω)` points currently stored in the phase-space ring buffer. */
  val phaseSampleCount: Int
    get() = phaseCount

  /** Returns the `index`-th oldest angle sample (in radians) from the phase-space ring buffer. */
  fun phaseAngleAt(index: Int): Double {
    val start = if (phaseCount < MAX_PHASE_SAMPLES) 0 else phaseHead
    return phaseAngles[(start + index) % MAX_PHASE_SAMPLES]
  }

  /** Returns the `index`-th oldest angular velocity sample (in rad/s) from the ring buffer. */
  fun phaseOmegaAt(index: Int): Double {
    val start = if (phaseCount < MAX_PHASE_SAMPLES) 0 else phaseHead
    return phaseOmegas[(start + index) % MAX_PHASE_SAMPLES]
  }

  /** Symmetric phase-plot angular velocity scale derived from the conserved mechanical energy. */
  fun phaseOmegaScaleRadPerS(): Double {
    val p = engine.parameters
    val oneMinusCos = max(0.0, 1.0 - cos(p.initialAngleRad))
    val maxOmegaFromEnergy = sqrt(
      (2.0 * p.gravityMPerS2 / p.lengthM) * oneMinusCos +
        p.initialAngularVelocityRadPerS * p.initialAngularVelocityRadPerS,
    )
    return max(maxOmegaFromEnergy * 1.15, 1.0)
  }

  /** Symmetric phase-plot angle scale in radians. */
  fun phaseAngleScaleRad(): Double {
    val p = engine.parameters
    return max(abs(p.initialAngleRad) * 1.15, Math.toRadians(20.0))
  }

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    if (playbackState == ShmPlaybackState.READY) {
      resetPhaseTrail()
      recordPhaseSample(engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
    }
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(force = true)
  }

  fun pause() {
    if (playbackState != ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(force = true)
  }

  fun resume() {
    if (playbackState != ShmPlaybackState.PAUSED) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(force = true)
  }

  fun reset() {
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    phaseSampleAccumulator = 0.0
    engine.reset()
    resetPhaseTrail()
    recordPhaseSample(engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
    bumpCanvasTick()
    publishState(force = true)
  }

  fun applyParameters(
    lengthM: Double = engine.parameters.lengthM,
    gravityMPerS2: Double = engine.parameters.gravityMPerS2,
    massKg: Double = engine.parameters.massKg,
    initialAngleDeg: Double = Math.toDegrees(engine.parameters.initialAngleRad),
  ) {
    val clampedLength = lengthM.coerceIn(PendulumControlRanges.MIN_LENGTH_M, PendulumControlRanges.MAX_LENGTH_M)
    val clampedGravity = gravityMPerS2.coerceIn(
      PendulumControlRanges.MIN_GRAVITY_M_PER_S2,
      PendulumControlRanges.MAX_GRAVITY_M_PER_S2,
    )
    val clampedMass = massKg.coerceIn(PendulumControlRanges.MIN_MASS_KG, PendulumControlRanges.MAX_MASS_KG)
    val clampedAngleDeg = initialAngleDeg.coerceIn(
      PendulumControlRanges.MIN_ANGLE_DEG,
      PendulumControlRanges.MAX_ANGLE_DEG,
    )
    val angleRad = clampedAngleDeg * (PI / 180.0)

    try {
      val nextParams = PendulumParameters(
        lengthM = clampedLength,
        gravityMPerS2 = clampedGravity,
        massKg = clampedMass,
        initialAngleRad = angleRad,
        initialAngularVelocityRadPerS = 0.0,
      )
      engine.configure(nextParams)
      playbackState = ShmPlaybackState.READY
      lastFrameNanos = NO_FRAME_TIME
      lastTelemetryNanos = NO_FRAME_TIME
      accumulatedSeconds = 0.0
      phaseSampleAccumulator = 0.0
      resetPhaseTrail()
      recordPhaseSample(engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
      bumpCanvasTick()
      publishState(force = true, errorMessage = null)
    } catch (e: IllegalArgumentException) {
      publishState(force = true, errorMessage = e.message ?: "Invalid pendulum parameters")
    }
  }

  fun applyGravityPreset(preset: PendulumGravityPreset) {
    applyParameters(gravityMPerS2 = preset.gravityMPerS2)
  }

  fun setShowShmGhost(enabled: Boolean) {
    if (showShmGhost == enabled) return
    showShmGhost = enabled
    bumpCanvasTick()
    publishState(force = true)
  }

  fun setShowPhaseTrail(enabled: Boolean) {
    if (showPhaseTrail == enabled) return
    showPhaseTrail = enabled
    bumpCanvasTick()
    publishState(force = true)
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
      publishState(force = true)
    }
  }

  /** Called from Jetpack Compose `withFrameNanos`; advances fixed-step physics while running. */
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
      val ok = engine.step(FIXED_DT)
      if (!ok) {
        playbackState = ShmPlaybackState.PAUSED
        accumulatedSeconds = 0.0
        publishState(force = true, errorMessage = "Simulation paused: numerical step failed")
        return
      }
      accumulatedSeconds -= FIXED_DT
      phaseSampleAccumulator += FIXED_DT
      if (phaseSampleAccumulator + ACCUMULATOR_EPS >= PHASE_SAMPLE_INTERVAL_SECONDS) {
        phaseSampleAccumulator = 0.0
        recordPhaseSample(engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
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
        publishState(force = true)
      }
    }
  }

  private fun recordPhaseSample(angleRad: Double, omegaRadPerS: Double) {
    if (!angleRad.isFinite() || !omegaRadPerS.isFinite()) return
    phaseAngles[phaseHead] = angleRad
    phaseOmegas[phaseHead] = omegaRadPerS
    phaseHead = (phaseHead + 1) % MAX_PHASE_SAMPLES
    if (phaseCount < MAX_PHASE_SAMPLES) {
      phaseCount++
    }
  }

  private fun resetPhaseTrail() {
    phaseHead = 0
    phaseCount = 0
  }

  private fun bumpCanvasTick() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publishState(force: Boolean, errorMessage: String? = null) {
    if (!force) return
    _uiState.value = buildUiState(snapshot = engine.snapshot(), errorMessage = errorMessage)
  }

  private fun buildUiState(
    snapshot: PendulumSnapshot,
    errorMessage: String?,
  ): SimplePendulumUiState {
    val p = engine.parameters
    return SimplePendulumUiState(
      playbackState = playbackState,
      lengthM = p.lengthM,
      gravityMPerS2 = p.gravityMPerS2,
      massKg = p.massKg,
      initialAngleDeg = Math.toDegrees(p.initialAngleRad),
      showShmGhost = showShmGhost,
      showPhaseTrail = showPhaseTrail,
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
    const val PHASE_SAMPLE_INTERVAL_SECONDS: Double = 1.0 / 60.0
    const val MAX_PHASE_SAMPLES: Int = 900
    private const val ACCUMULATOR_EPS: Double = 1e-9
    private const val NO_FRAME_TIME: Long = -1L
  }
}

/** Configuration-change surviving holder for [SimplePendulumController]. */
class SimplePendulumViewModel : ViewModel() {
  val controller: SimplePendulumController = SimplePendulumController()
}
