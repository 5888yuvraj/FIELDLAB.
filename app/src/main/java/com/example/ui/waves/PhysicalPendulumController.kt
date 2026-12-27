package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.PhysicalPendulumBodyShape
import com.example.physics.waves.PhysicalPendulumEngine
import com.example.physics.waves.PhysicalPendulumParameters
import com.example.physics.waves.PhysicalPendulumSnapshot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Valid interactive slider bounds for the Physical Pendulum screen (SI units). */
object PhysicalPendulumControlRanges {
  const val MIN_MASS_KG: Double = 0.2
  const val MAX_MASS_KG: Double = 10.0

  const val MIN_COM_DISTANCE_M: Double = 0.1
  const val MAX_COM_DISTANCE_M: Double = 2.0

  const val MIN_ANGLE_DEG: Double = -170.0
  const val MAX_ANGLE_DEG: Double = 170.0

  /** Returns the physically valid upper bound for `I` given `m` and `d` (`I_min = m d²`). */
  fun maxInertiaFor(massKg: Double, comDistanceM: Double): Double {
    val iMin = massKg * comDistanceM * comDistanceM
    return max(20.0, ceil(iMin * 4.0))
  }
}

/** Physically consistent educational rigid-body presets (all satisfy `I = I_cm + m d²`). */
enum class PhysicalPendulumPreset(
  val shape: PhysicalPendulumBodyShape,
  val massKg: Double,
  val comDistanceM: Double,
  val momentOfInertiaKgM2: Double,
  val testTag: String,
) {
  /** Uniform rod of length `L = 1.20 m` pivoted at one end: `d = L/2`, `I = mL²/3`, `L_eq = 2L/3`. */
  UNIFORM_ROD(
    shape = PhysicalPendulumBodyShape.UNIFORM_ROD,
    massKg = 1.50,
    comDistanceM = 0.60,
    momentOfInertiaKgM2 = 0.72,
    testTag = "physical_preset_rod",
  ),

  /** Solid uniform disk of radius `R = 0.50 m` pivoted on its rim: `d = R`, `I = 3mR²/2`, `L_eq = 3R/2`. */
  SOLID_DISK(
    shape = PhysicalPendulumBodyShape.SOLID_DISK,
    massKg = 2.00,
    comDistanceM = 0.50,
    momentOfInertiaKgM2 = 0.75,
    testTag = "physical_preset_disk",
  ),

  /** Thin circular ring of radius `R = 0.50 m` pivoted on its rim: `d = R`, `I = 2mR²`, `L_eq = 2R`. */
  THIN_RING(
    shape = PhysicalPendulumBodyShape.THIN_RING,
    massKg = 1.50,
    comDistanceM = 0.50,
    momentOfInertiaKgM2 = 0.75,
    testTag = "physical_preset_ring",
  ),

  /** Ideal point-mass limit (`I_cm = 0`, `I = m d²`, `L_eq = d`). */
  POINT_MASS(
    shape = PhysicalPendulumBodyShape.POINT_MASS,
    massKg = 1.00,
    comDistanceM = 0.80,
    momentOfInertiaKgM2 = 0.64,
    testTag = "physical_preset_point",
  ),
}

/** Immutable UI state for the Physical Pendulum learning experiment. */
data class PhysicalPendulumUiState(
  val playbackState: ShmPlaybackState,
  val bodyShape: PhysicalPendulumBodyShape,
  val massKg: Double,
  val comDistanceM: Double,
  val momentOfInertiaKgM2: Double,
  val gravityMPerS2: Double,
  val initialAngleDeg: Double,
  val showShmGhost: Boolean,
  val showPhaseTrail: Boolean,
  val isEquationsExpanded: Boolean,
  val snapshot: PhysicalPendulumSnapshot,
  val errorMessage: String? = null,
) {
  val minInertiaKgM2: Double
    get() = massKg * comDistanceM * comDistanceM

  val maxInertiaKgM2: Double
    get() = PhysicalPendulumControlRanges.maxInertiaFor(massKg, comDistanceM)

  val activeGravityPreset: PendulumGravityPreset?
    get() = PendulumGravityPreset.entries.firstOrNull {
      abs(it.gravityMPerS2 - gravityMPerS2) < 1e-3
    }

  val activeBodyPreset: PhysicalPendulumPreset?
    get() = PhysicalPendulumPreset.entries.firstOrNull {
      it.shape == bodyShape &&
        abs(it.massKg - massKg) < 1e-3 &&
        abs(it.comDistanceM - comDistanceM) < 1e-3 &&
        abs(it.momentOfInertiaKgM2 - momentOfInertiaKgM2) < 1e-3
    }
}

/**
 * UI-independent controller managing fixed-step playback, a bounded primitive `(θ, ω)` phase
 * ring buffer, and throttled telemetry updates for [PhysicalPendulumEngine].
 */
class PhysicalPendulumController(
  initialParameters: PhysicalPendulumParameters = PhysicalPendulumParameters(),
) {
  val engine: PhysicalPendulumEngine = PhysicalPendulumEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private val phaseAngles = DoubleArray(MAX_PHASE_SAMPLES)
  private val phaseOmegas = DoubleArray(MAX_PHASE_SAMPLES)
  private var phaseHead: Int = 0
  private var phaseCount: Int = 0

  private var bodyShape: PhysicalPendulumBodyShape = PhysicalPendulumBodyShape.UNIFORM_ROD
  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0
  private var phaseSampleAccumulator: Double = 0.0

  private var showShmGhost: Boolean = true
  private var showPhaseTrail: Boolean = true
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(engine.snapshot(), errorMessage = null))
  val uiState: StateFlow<PhysicalPendulumUiState> = _uiState.asStateFlow()

  init {
    recordPhaseSample(engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
  }

  val phaseSampleCount: Int
    get() = phaseCount

  fun phaseAngleAt(index: Int): Double {
    val start = if (phaseCount < MAX_PHASE_SAMPLES) 0 else phaseHead
    return phaseAngles[(start + index) % MAX_PHASE_SAMPLES]
  }

  fun phaseOmegaAt(index: Int): Double {
    val start = if (phaseCount < MAX_PHASE_SAMPLES) 0 else phaseHead
    return phaseOmegas[(start + index) % MAX_PHASE_SAMPLES]
  }

  fun phaseAngleScaleRad(): Double =
    max(abs(engine.parameters.initialAngleRad) * 1.15, Math.toRadians(20.0))

  fun phaseOmegaScaleRadPerS(): Double {
    val p = engine.parameters
    val oneMinusCos = max(0.0, 1.0 - cos(p.initialAngleRad))
    val maxOmega = sqrt(
      (2.0 * p.massKg * p.gravityMPerS2 * p.comDistanceM / p.momentOfInertiaKgM2) * oneMinusCos +
        p.initialAngularVelocityRadPerS * p.initialAngularVelocityRadPerS,
    )
    return max(maxOmega * 1.15, 1.0)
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
    phaseSampleAccumulator = 0.0
    engine.reset()
    resetPhaseTrail()
    recordPhaseSample(engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyBodyPreset(preset: PhysicalPendulumPreset) {
    bodyShape = preset.shape
    applyParameters(
      massKg = preset.massKg,
      comDistanceM = preset.comDistanceM,
      momentOfInertiaKgM2 = preset.momentOfInertiaKgM2,
    )
  }

  fun applyGravityPreset(preset: PendulumGravityPreset) {
    applyParameters(gravityMPerS2 = preset.gravityMPerS2)
  }

  fun applyParameters(
    massKg: Double = engine.parameters.massKg,
    comDistanceM: Double = engine.parameters.comDistanceM,
    momentOfInertiaKgM2: Double = engine.parameters.momentOfInertiaKgM2,
    gravityMPerS2: Double = engine.parameters.gravityMPerS2,
    initialAngleDeg: Double = Math.toDegrees(engine.parameters.initialAngleRad),
  ) {
    val clampedMass = massKg.coerceIn(
      PhysicalPendulumControlRanges.MIN_MASS_KG,
      PhysicalPendulumControlRanges.MAX_MASS_KG,
    )
    val clampedD = comDistanceM.coerceIn(
      PhysicalPendulumControlRanges.MIN_COM_DISTANCE_M,
      PhysicalPendulumControlRanges.MAX_COM_DISTANCE_M,
    )
    val iMin = clampedMass * clampedD * clampedD
    val iMax = PhysicalPendulumControlRanges.maxInertiaFor(clampedMass, clampedD)
    val clampedI = momentOfInertiaKgM2.coerceIn(iMin, iMax)
    val clampedG = gravityMPerS2.coerceIn(
      PendulumControlRanges.MIN_GRAVITY_M_PER_S2,
      PendulumControlRanges.MAX_GRAVITY_M_PER_S2,
    )
    val clampedAngleDeg = initialAngleDeg.coerceIn(
      PhysicalPendulumControlRanges.MIN_ANGLE_DEG,
      PhysicalPendulumControlRanges.MAX_ANGLE_DEG,
    )

    try {
      val next = PhysicalPendulumParameters(
        massKg = clampedMass,
        comDistanceM = clampedD,
        momentOfInertiaKgM2 = clampedI,
        gravityMPerS2 = clampedG,
        initialAngleRad = clampedAngleDeg * (PI / 180.0),
        initialAngularVelocityRadPerS = 0.0,
      )
      engine.configure(next)
      playbackState = ShmPlaybackState.READY
      lastFrameNanos = NO_FRAME_TIME
      lastTelemetryNanos = NO_FRAME_TIME
      accumulatedSeconds = 0.0
      phaseSampleAccumulator = 0.0
      resetPhaseTrail()
      recordPhaseSample(engine.currentAngleRad, engine.currentAngularVelocityRadPerS)
      bumpCanvasTick()
      publishState(errorMessage = null)
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid physical pendulum parameters")
    }
  }

  fun setShowShmGhost(enabled: Boolean) {
    if (showShmGhost == enabled) return
    showShmGhost = enabled
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setShowPhaseTrail(enabled: Boolean) {
    if (showPhaseTrail == enabled) return
    showPhaseTrail = enabled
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
        publishState(errorMessage = null)
      }
    }
  }

  private fun recordPhaseSample(angleRad: Double, omegaRadPerS: Double) {
    if (!angleRad.isFinite() || !omegaRadPerS.isFinite()) return
    phaseAngles[phaseHead] = angleRad
    phaseOmegas[phaseHead] = omegaRadPerS
    phaseHead = (phaseHead + 1) % MAX_PHASE_SAMPLES
    if (phaseCount < MAX_PHASE_SAMPLES) phaseCount++
  }

  private fun resetPhaseTrail() {
    phaseHead = 0
    phaseCount = 0
  }

  private fun bumpCanvasTick() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publishState(errorMessage: String?) {
    _uiState.value = buildUiState(engine.snapshot(), errorMessage = errorMessage)
  }

  private fun buildUiState(
    snapshot: PhysicalPendulumSnapshot,
    errorMessage: String?,
  ): PhysicalPendulumUiState {
    val p = engine.parameters
    return PhysicalPendulumUiState(
      playbackState = playbackState,
      bodyShape = bodyShape,
      massKg = p.massKg,
      comDistanceM = p.comDistanceM,
      momentOfInertiaKgM2 = p.momentOfInertiaKgM2,
      gravityMPerS2 = p.gravityMPerS2,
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

/** Configuration-change surviving holder for [PhysicalPendulumController]. */
class PhysicalPendulumViewModel : ViewModel() {
  val controller: PhysicalPendulumController = PhysicalPendulumController()
}
