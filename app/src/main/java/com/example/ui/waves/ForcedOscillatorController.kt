package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.FIXED_DT
import com.example.physics.waves.DampedOscillatorParameters
import com.example.physics.waves.ForcedOscillatorEngine
import com.example.physics.waves.ForcedOscillatorParameters
import com.example.physics.waves.ForcedOscillatorSnapshot
import com.example.physics.waves.PeriodicDrivingForce
import com.example.physics.waves.ShmParameters
import com.example.physics.waves.SteadyStateResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Validated SI parameter ranges and defaults for the interactive forced oscillator controls. */
object ForcedControlRanges {
  const val MIN_MASS_KG = 0.2
  const val MAX_MASS_KG = 10.0
  const val MIN_SPRING_N_PER_M = 1.0
  const val MAX_SPRING_N_PER_M = 100.0
  const val MIN_DAMPING_N_S_PER_M = 0.0
  const val MAX_DAMPING_N_S_PER_M = 40.0
  const val MIN_FORCE_AMPLITUDE_N = 0.0
  const val MAX_FORCE_AMPLITUDE_N = 20.0
  const val MIN_DRIVE_OMEGA_RAD_S = 0.0
  const val MAX_DRIVE_OMEGA_RAD_S = 16.0
  const val MIN_DRIVE_PHASE_RAD = -PI
  const val MAX_DRIVE_PHASE_RAD = PI
  const val MIN_DISPLACEMENT_M = -2.0
  const val MAX_DISPLACEMENT_M = 2.0
  const val MIN_VELOCITY_M_PER_S = -5.0
  const val MAX_VELOCITY_M_PER_S = 5.0

  // Default underdamped forced system: ω₀ = 4.0 rad/s, ζ = 0.125, F₀ = 6 N, ω = 3.0 rad/s.
  // Starts away from steady state (x₀ = 0.4 m) so transient + steady-state behavior are immediately clear.
  const val DEFAULT_MASS_KG = 1.0
  const val DEFAULT_SPRING_N_PER_M = 16.0
  const val DEFAULT_DAMPING_N_S_PER_M = 1.0
  const val DEFAULT_FORCE_AMPLITUDE_N = 6.0
  const val DEFAULT_DRIVE_OMEGA_RAD_S = 3.0
  const val DEFAULT_DRIVE_PHASE_RAD = 0.0
  const val DEFAULT_DISPLACEMENT_M = 0.4
  const val DEFAULT_VELOCITY_M_PER_S = 0.0
}

/** Immutable UI telemetry snapshot for the forced harmonic oscillator mode. */
data class ForcedOscillatorUiState(
  val massKg: Double,
  val springConstantNPerM: Double,
  val dampingCoefficient: Double,
  val forceAmplitudeN: Double,
  val drivingAngularFrequencyRadS: Double,
  val drivingPhaseRad: Double,
  val initialDisplacementM: Double,
  val initialVelocityMPerS: Double,
  val showSteadyStateReference: Boolean,
  val playbackState: ShmPlaybackState,
  val snapshot: ForcedOscillatorSnapshot,
  val amplitudeScaleM: Double,
  val sampleCount: Int,
  val isFrameLoopActive: Boolean,
  val errorMessage: String?,
)

/**
 * Coordinates the pure Stage 6D [ForcedOscillatorEngine], bounded [DisplacementSampleBuffer],
 * and lifecycle-safe display frame timing.
 *
 * Reuses [ShmPlaybackState] and [DisplacementSampleBuffer] from Stage 6G without modifying
 * any existing physics or UI files.
 */
class ForcedOscillatorController(
  initialParameters: ForcedOscillatorParameters = ForcedOscillatorParameters(
    dampedParameters = DampedOscillatorParameters(
      shmParameters = ShmParameters(
        mass = ForcedControlRanges.DEFAULT_MASS_KG,
        springConstant = ForcedControlRanges.DEFAULT_SPRING_N_PER_M,
        initialDisplacement = ForcedControlRanges.DEFAULT_DISPLACEMENT_M,
        initialVelocity = ForcedControlRanges.DEFAULT_VELOCITY_M_PER_S,
      ),
      dampingCoefficient = ForcedControlRanges.DEFAULT_DAMPING_N_S_PER_M,
    ),
    drivingForce = PeriodicDrivingForce(
      amplitude = ForcedControlRanges.DEFAULT_FORCE_AMPLITUDE_N,
      angularFrequency = ForcedControlRanges.DEFAULT_DRIVE_OMEGA_RAD_S,
      phaseRadians = ForcedControlRanges.DEFAULT_DRIVE_PHASE_RAD,
    ),
  ),
  sampleCapacity: Int = DisplacementSampleBuffer.DEFAULT_SAMPLE_CAPACITY,
) {
  /** Active pure Kotlin forced harmonic oscillator engine (Stage 6D, fixed RK4). */
  var engine: ForcedOscillatorEngine = ForcedOscillatorEngine(parameters = initialParameters)
    private set

  /** Bounded primitive ring buffer storing real numerical `(t, x)` samples from [engine]. */
  val sampleBuffer: DisplacementSampleBuffer = DisplacementSampleBuffer(sampleCapacity)

  /** Observed strictly inside Compose `Canvas` draw scopes to avoid per-frame UI recomposition. */
  val canvasTick: MutableLongState = mutableLongStateOf(0L)

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var showSteadyStateReference: Boolean = true
  private var errorMessage: String? = null
  private var isFrameLoopActive: Boolean = false
  private var lastFrameNanos: Long = -1L
  private var lastTelemetryEmitNanos: Long = -1L
  private var accumulatorSeconds: Double = 0.0
  private var lastSampledTime: Double = -1.0
  private var observedMaxAbsDisplacement: Double = abs(initialParameters.dampedParameters.initialDisplacement)

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<ForcedOscillatorUiState> = _uiState.asStateFlow()

  init {
    recordInitialSample()
    publishTelemetryNow()
  }

  /**
   * Computes a finite, stable vertical/horizontal display scale (`m`) covering initial energy,
   * bounded steady-state amplitude (when available), and observed simulated growth (e.g. resonance).
   */
  fun amplitudeScaleMeters(): Double {
    val damped = engine.parameters.dampedParameters
    val vTerm = if (engine.omega0 > 0.0) damped.initialVelocity / engine.omega0 else 0.0
    val initPeak = sqrt(damped.initialDisplacement * damped.initialDisplacement + vTerm * vTerm)
    val safeInitPeak = if (initPeak.isFinite()) initPeak else abs(damped.initialDisplacement)
    val ssAmp = when (val resp = engine.steadyStateResponse) {
      is SteadyStateResponse.Bounded -> if (resp.amplitude.isFinite()) resp.amplitude else 0.0
      is SteadyStateResponse.UnboundedResonance -> 0.0
    }
    val combined = max(observedMaxAbsDisplacement, max(safeInitPeak, ssAmp))
    val safeCombined = if (combined.isFinite()) combined else 1.0
    return max(0.5, safeCombined * 1.18)
  }

  /** Marks the UI frame loop active when the forced oscillation screen enters composition. */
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

  /** Toggles display of the theoretical steady-state reference curve when bounded. */
  fun setShowSteadyStateReference(show: Boolean) {
    if (showSteadyStateReference == show) return
    showSteadyStateReference = show
    publishTelemetryNow()
    bumpCanvas()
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
    observedMaxAbsDisplacement = abs(engine.displacement)
    recordInitialSample()
    publishTelemetryNow()
    bumpCanvas()
  }

  /**
   * Validates and applies new physical parameters via Stage 6B/6C/6D models directly.
   *
   * On valid input, recreates [ForcedOscillatorEngine] at the new initial conditions in `READY` state.
   * On invalid input, preserves the existing engine untouched and publishes [errorMessage].
   */
  fun applyParameters(
    massKg: Double = engine.parameters.dampedParameters.mass,
    springConstantNPerM: Double = engine.parameters.dampedParameters.springConstant,
    dampingCoefficient: Double = engine.parameters.dampedParameters.dampingCoefficient,
    forceAmplitudeN: Double = engine.parameters.drivingForce.amplitude,
    drivingAngularFrequencyRadS: Double = engine.parameters.drivingForce.angularFrequency,
    drivingPhaseRad: Double = engine.parameters.drivingForce.phaseRadians,
    initialDisplacementM: Double = engine.parameters.dampedParameters.initialDisplacement,
    initialVelocityMPerS: Double = engine.parameters.dampedParameters.initialVelocity,
  ): Boolean {
    val validated = try {
      val shm = ShmParameters(
        mass = massKg,
        springConstant = springConstantNPerM,
        initialDisplacement = initialDisplacementM,
        initialVelocity = initialVelocityMPerS,
      )
      val damped = DampedOscillatorParameters(
        shmParameters = shm,
        dampingCoefficient = dampingCoefficient,
      )
      val drive = PeriodicDrivingForce(
        amplitude = forceAmplitudeN,
        angularFrequency = drivingAngularFrequencyRadS,
        phaseRadians = drivingPhaseRad,
      )
      ForcedOscillatorParameters(
        dampedParameters = damped,
        drivingForce = drive,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid forced oscillator parameters"
      publishTelemetryNow()
      return false
    }

    engine = ForcedOscillatorEngine(parameters = validated)
    errorMessage = null
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    observedMaxAbsDisplacement = abs(engine.displacement)
    recordInitialSample()
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  /**
   * Advances the real Stage 6D [ForcedOscillatorEngine] using fixed-timestep accumulation (`FIXED_DT`)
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

      val absX = abs(engine.displacement)
      if (absX.isFinite() && absX > observedMaxAbsDisplacement) {
        observedMaxAbsDisplacement = absX
      }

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

  private fun buildUiState(): ForcedOscillatorUiState {
    val damped = engine.parameters.dampedParameters
    val drive = engine.parameters.drivingForce
    return ForcedOscillatorUiState(
      massKg = damped.mass,
      springConstantNPerM = damped.springConstant,
      dampingCoefficient = damped.dampingCoefficient,
      forceAmplitudeN = drive.amplitude,
      drivingAngularFrequencyRadS = drive.angularFrequency,
      drivingPhaseRad = drive.phaseRadians,
      initialDisplacementM = damped.initialDisplacement,
      initialVelocityMPerS = damped.initialVelocity,
      showSteadyStateReference = showSteadyStateReference,
      playbackState = playbackState,
      snapshot = engine.snapshot(),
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

/** ViewModel wrapper keeping [ForcedOscillatorController] alive across configuration changes. */
class ForcedOscillatorViewModel : ViewModel() {
  val controller: ForcedOscillatorController = ForcedOscillatorController()
}
