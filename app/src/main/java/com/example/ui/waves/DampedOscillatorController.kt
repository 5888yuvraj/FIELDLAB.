package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.FIXED_DT
import com.example.physics.waves.DampedOscillatorEngine
import com.example.physics.waves.DampedOscillatorParameters
import com.example.physics.waves.DampedOscillatorSnapshot
import com.example.physics.waves.DampingRegime
import com.example.physics.waves.ShmParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Validated SI parameter ranges and defaults for the interactive damped oscillator controls. */
object DampedControlRanges {
  const val MIN_MASS_KG = 0.2
  const val MAX_MASS_KG = 10.0
  const val MIN_SPRING_N_PER_M = 1.0
  const val MAX_SPRING_N_PER_M = 100.0
  const val MIN_DAMPING_N_S_PER_M = 0.0
  const val MAX_DAMPING_N_S_PER_M = 40.0
  const val MIN_DISPLACEMENT_M = -2.0
  const val MAX_DISPLACEMENT_M = 2.0
  const val MIN_VELOCITY_M_PER_S = -5.0
  const val MAX_VELOCITY_M_PER_S = 5.0

  // Default underdamped system: m = 1 kg, k = 16 N/m => ω₀ = 4 rad/s, b_crit = 8 N·s/m, ζ = 0.1875.
  const val DEFAULT_MASS_KG = 1.0
  const val DEFAULT_SPRING_N_PER_M = 16.0
  const val DEFAULT_DAMPING_N_S_PER_M = 1.5
  const val DEFAULT_DISPLACEMENT_M = 1.0
  const val DEFAULT_VELOCITY_M_PER_S = 0.0
}

/** Immutable UI telemetry snapshot for the damped harmonic oscillator mode. */
data class DampedOscillatorUiState(
  val massKg: Double,
  val springConstantNPerM: Double,
  val dampingCoefficient: Double,
  val initialDisplacementM: Double,
  val initialVelocityMPerS: Double,
  val playbackState: ShmPlaybackState,
  val snapshot: DampedOscillatorSnapshot,
  val dampedPeriodSeconds: Double?,
  val amplitudeScaleM: Double,
  val sampleCount: Int,
  val isFrameLoopActive: Boolean,
  val errorMessage: String?,
)

/**
 * Coordinates the pure Stage 6C [DampedOscillatorEngine], bounded [DisplacementSampleBuffer],
 * and lifecycle-safe display frame timing.
 *
 * Reuses [ShmPlaybackState] and [DisplacementSampleBuffer] from Stage 6G without modifying
 * any existing SHM or physics files.
 */
class DampedOscillatorController(
  initialParameters: DampedOscillatorParameters = DampedOscillatorParameters(
    shmParameters = ShmParameters(
      mass = DampedControlRanges.DEFAULT_MASS_KG,
      springConstant = DampedControlRanges.DEFAULT_SPRING_N_PER_M,
      initialDisplacement = DampedControlRanges.DEFAULT_DISPLACEMENT_M,
      initialVelocity = DampedControlRanges.DEFAULT_VELOCITY_M_PER_S,
    ),
    dampingCoefficient = DampedControlRanges.DEFAULT_DAMPING_N_S_PER_M,
  ),
  sampleCapacity: Int = DisplacementSampleBuffer.DEFAULT_SAMPLE_CAPACITY,
) {
  /** Active pure Kotlin damped harmonic oscillator engine (Stage 6C, fixed RK4). */
  var engine: DampedOscillatorEngine = DampedOscillatorEngine(parameters = initialParameters)
    private set

  /** Bounded primitive ring buffer storing real numerical `(t, x)` samples from [engine]. */
  val sampleBuffer: DisplacementSampleBuffer = DisplacementSampleBuffer(sampleCapacity)

  /** Observed strictly inside Compose `Canvas` draw scopes to avoid per-frame UI recomposition. */
  val canvasTick: MutableLongState = mutableLongStateOf(0L)

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var errorMessage: String? = null
  private var isFrameLoopActive: Boolean = false
  private var lastFrameNanos: Long = -1L
  private var lastTelemetryEmitNanos: Long = -1L
  private var accumulatorSeconds: Double = 0.0
  private var lastSampledTime: Double = -1.0

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<DampedOscillatorUiState> = _uiState.asStateFlow()

  init {
    recordInitialSample()
    publishTelemetryNow()
  }

  /** Estimated physical peak amplitude envelope used for stable viewport scaling. */
  fun amplitudeScaleMeters(): Double {
    val p = engine.parameters
    val vTerm = if (engine.omega0 > 0.0) p.initialVelocity / engine.omega0 else 0.0
    val peak = sqrt(p.initialDisplacement * p.initialDisplacement + vTerm * vTerm)
    val safePeak = if (peak.isFinite()) peak else abs(p.initialDisplacement)
    return max(0.5, safePeak * 1.15)
  }

  /** Marks the UI frame loop active when the damped screen enters composition. */
  fun onFrameLoopStarted() {
    isFrameLoopActive = true
    lastFrameNanos = -1L
    publishTelemetryNow()
  }

  /** Marks the UI frame loop inactive and clears timing state on mode switch or disposal. */
  fun onFrameLoopStopped() {
    isFrameLoopActive = false
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
  }

  /** Clears frame delta accumulation on Android lifecycle pause/stop. */
  fun onVisibilityLost() {
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
  }

  /** Starts simulation playback from `READY`. */
  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    errorMessage = null
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Freezes simulation advancement and clears accumulated frame delta. */
  fun pause() {
    if (playbackState != ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Resumes simulation advancement from `PAUSED`. */
  fun resume() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    errorMessage = null
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Restores engine state, sample history, timing accumulator, and playback state to initial conditions. */
  fun reset() {
    engine.reset()
    errorMessage = null
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    recordInitialSample()
    publishTelemetryNow()
    bumpCanvas()
  }

  /**
   * Validates and applies new physical parameters via [ShmParameters] and [DampedOscillatorParameters].
   *
   * On valid input, recreates [DampedOscillatorEngine] at the new initial conditions in `READY` state.
   * On invalid input, preserves the existing engine untouched and publishes [errorMessage].
   */
  fun applyParameters(
    massKg: Double = engine.parameters.mass,
    springConstantNPerM: Double = engine.parameters.springConstant,
    dampingCoefficient: Double = engine.parameters.dampingCoefficient,
    initialDisplacementM: Double = engine.parameters.initialDisplacement,
    initialVelocityMPerS: Double = engine.parameters.initialVelocity,
  ): Boolean {
    val validated = try {
      val shm = ShmParameters(
        mass = massKg,
        springConstant = springConstantNPerM,
        initialDisplacement = initialDisplacementM,
        initialVelocity = initialVelocityMPerS,
      )
      DampedOscillatorParameters(
        shmParameters = shm,
        dampingCoefficient = dampingCoefficient,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid damped oscillator parameters"
      publishTelemetryNow()
      return false
    }

    engine = DampedOscillatorEngine(parameters = validated)
    errorMessage = null
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    recordInitialSample()
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  /**
   * Advances the real Stage 6C [DampedOscillatorEngine] using fixed-timestep accumulation (`FIXED_DT`)
   * and the engine's internal RK4 stability substep safeguards.
   *
   * Returns the number of fixed physics steps executed (`0` when not running or on first frame).
   */
  fun onAnimationFrame(frameTimeNanos: Long): Int {
    if (playbackState != ShmPlaybackState.RUNNING) {
      lastFrameNanos = -1L
      return 0
    }

    if (lastFrameNanos < 0L) {
      lastFrameNanos = frameTimeNanos
      lastTelemetryEmitNanos = frameTimeNanos
      return 0
    }

    val rawDeltaNanos = frameTimeNanos - lastFrameNanos
    if (rawDeltaNanos <= 0L) return 0
    lastFrameNanos = frameTimeNanos

    val clampedDt = (rawDeltaNanos / 1_000_000_000.0).coerceIn(0.0, MAX_FRAME_DT_SECONDS)
    accumulatorSeconds += clampedDt

    var stepsExecuted = 0
    while (accumulatorSeconds + ACCUMULATOR_EPS >= FIXED_DT && stepsExecuted < MAX_STEPS_PER_FRAME) {
      val accepted = engine.step(FIXED_DT)
      if (!accepted) {
        errorMessage = "Simulation step rejected (substep stability limit exceeded)."
        playbackState = ShmPlaybackState.PAUSED
        lastFrameNanos = -1L
        accumulatorSeconds = 0.0
        publishTelemetryNow()
        bumpCanvas()
        return stepsExecuted
      }
      accumulatorSeconds = max(0.0, accumulatorSeconds - FIXED_DT)
      stepsExecuted++

      if (engine.simulationTime - lastSampledTime >= SAMPLE_INTERVAL_SECONDS - ACCUMULATOR_EPS) {
        sampleBuffer.append(engine.simulationTime, engine.displacement)
        lastSampledTime = engine.simulationTime
      }
    }

    if (stepsExecuted > 0) {
      bumpCanvas()
    }

    if (lastTelemetryEmitNanos < 0L || frameTimeNanos - lastTelemetryEmitNanos >= TELEMETRY_INTERVAL_NANOS) {
      lastTelemetryEmitNanos = frameTimeNanos
      publishTelemetryNow()
    }

    return stepsExecuted
  }

  /** Immediately emits an immutable UI telemetry snapshot from the engine. */
  fun publishTelemetryNow() {
    _uiState.update { buildUiState() }
  }

  private fun recordInitialSample() {
    sampleBuffer.clear()
    sampleBuffer.append(engine.simulationTime, engine.displacement)
    lastSampledTime = engine.simulationTime
  }

  private fun bumpCanvas() {
    canvasTick.longValue = canvasTick.longValue + 1L
  }

  private fun buildUiState(): DampedOscillatorUiState {
    val snap = engine.snapshot()
    // Damped period is physically defined strictly for underdamped oscillatory motion.
    val dampedPeriod = if (snap.regime == DampingRegime.UNDERDAMPED && snap.dampedAngularFrequency > 0.0) {
      (2.0 * PI) / snap.dampedAngularFrequency
    } else {
      null
    }
    return DampedOscillatorUiState(
      massKg = engine.parameters.mass,
      springConstantNPerM = engine.parameters.springConstant,
      dampingCoefficient = engine.parameters.dampingCoefficient,
      initialDisplacementM = engine.parameters.initialDisplacement,
      initialVelocityMPerS = engine.parameters.initialVelocity,
      playbackState = playbackState,
      snapshot = snap,
      dampedPeriodSeconds = dampedPeriod,
      amplitudeScaleM = amplitudeScaleMeters(),
      sampleCount = sampleBuffer.size,
      isFrameLoopActive = isFrameLoopActive,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val GRAPH_WINDOW_SECONDS = 10.0
    const val SAMPLE_INTERVAL_SECONDS = 1.0 / 60.0
    private const val MAX_FRAME_DT_SECONDS = 0.05
    private const val MAX_STEPS_PER_FRAME = 12
    private const val TELEMETRY_INTERVAL_NANOS = 83_000_000L
    private const val ACCUMULATOR_EPS = 1e-9
  }
}

/** ViewModel wrapper keeping [DampedOscillatorController] alive across configuration changes. */
class DampedOscillatorViewModel : ViewModel() {
  val controller: DampedOscillatorController = DampedOscillatorController()
}
