package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.FIXED_DT
import com.example.physics.waves.OscillationEngine
import com.example.physics.waves.OscillatorIntegratorType
import com.example.physics.waves.ShmParameters
import com.example.physics.waves.ShmSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Explicit playback states for the SHM simulation. */
enum class ShmPlaybackState(val label: String) {
  READY("Ready"),
  RUNNING("Running"),
  PAUSED("Paused"),
}

/** Validated parameter ranges for the interactive SHM controls (SI units). */
object ShmControlRanges {
  const val MIN_MASS_KG = 0.2
  const val MAX_MASS_KG = 10.0
  const val MIN_SPRING_N_PER_M = 1.0
  const val MAX_SPRING_N_PER_M = 100.0
  const val MIN_DISPLACEMENT_M = -2.0
  const val MAX_DISPLACEMENT_M = 2.0
  const val MIN_VELOCITY_M_PER_S = -5.0
  const val MAX_VELOCITY_M_PER_S = 5.0
  const val DEFAULT_MASS_KG = 1.0
  const val DEFAULT_SPRING_N_PER_M = 16.0
  const val DEFAULT_DISPLACEMENT_M = 0.8
  const val DEFAULT_VELOCITY_M_PER_S = 0.0
}

/**
 * Fixed-capacity primitive ring buffer storing `(timeSeconds, displacementMeters)` samples
 * from [OscillationEngine] with strictly bounded memory and zero per-frame heap allocations.
 */
class DisplacementSampleBuffer(
  val capacity: Int = DEFAULT_SAMPLE_CAPACITY,
) {
  init {
    require(capacity >= 2) { "capacity must be >= 2, got $capacity" }
  }

  private val times = DoubleArray(capacity)
  private val displacements = DoubleArray(capacity)
  private var head: Int = 0

  /** Current number of stored samples, always in `0..capacity`. */
  var size: Int = 0
    private set

  /** Most recently appended simulation time (`s`), or `0.0` when empty. */
  val latestTime: Double
    get() = if (size == 0) 0.0 else timeAt(size - 1)

  /** Oldest stored simulation time (`s`), or `0.0` when empty. */
  val oldestTime: Double
    get() = if (size == 0) 0.0 else timeAt(0)

  /** Removes all recorded samples without reallocating backing arrays. */
  fun clear() {
    head = 0
    size = 0
  }

  /** Appends a single finite `(timeSeconds, displacementMeters)` sample, overwriting oldest when full. */
  fun append(timeSeconds: Double, displacementMeters: Double) {
    if (!timeSeconds.isFinite() || !displacementMeters.isFinite()) return
    val writeIndex = if (size < capacity) {
      val idx = (head + size) % capacity
      size++
      idx
    } else {
      val idx = head
      head = (head + 1) % capacity
      idx
    }
    times[writeIndex] = timeSeconds
    displacements[writeIndex] = displacementMeters
  }

  /** Returns the time (`s`) of logical sample [index] (`0` = oldest, `size - 1` = newest). */
  fun timeAt(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return times[(head + index) % capacity]
  }

  /** Returns the displacement (`m`) of logical sample [index] (`0` = oldest, `size - 1` = newest). */
  fun displacementAt(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return displacements[(head + index) % capacity]
  }

  companion object {
    /** 600 samples at 1/60 s covers a full 10.0-second scrolling oscilloscope window. */
    const val DEFAULT_SAMPLE_CAPACITY = 600
  }
}

/** Immutable UI telemetry snapshot for the SHM screen. */
data class ShmUiState(
  val massKg: Double,
  val springConstantNPerM: Double,
  val initialDisplacementM: Double,
  val initialVelocityMPerS: Double,
  val integrator: OscillatorIntegratorType,
  val playbackState: ShmPlaybackState,
  val snapshot: ShmSnapshot,
  val amplitudeScaleM: Double,
  val sampleCount: Int,
  val isFrameLoopActive: Boolean,
  val errorMessage: String?,
)

/**
 * Coordinates the pure [OscillationEngine], bounded [DisplacementSampleBuffer], and frame timing.
 *
 * Frame-rate drawing reads [canvasTick] inside Canvas `DrawScope`, while [uiState] telemetry
 * emits at ~12 Hz during active playback and immediately on user control actions.
 */
class ShmController(
  initialParameters: ShmParameters = ShmParameters(
    mass = ShmControlRanges.DEFAULT_MASS_KG,
    springConstant = ShmControlRanges.DEFAULT_SPRING_N_PER_M,
    initialDisplacement = ShmControlRanges.DEFAULT_DISPLACEMENT_M,
    initialVelocity = ShmControlRanges.DEFAULT_VELOCITY_M_PER_S,
  ),
  initialIntegrator: OscillatorIntegratorType = OscillatorIntegratorType.VELOCITY_VERLET,
  sampleCapacity: Int = DisplacementSampleBuffer.DEFAULT_SAMPLE_CAPACITY,
) {
  /** Active pure Kotlin SHM physics engine (Stage 6B). */
  var engine: OscillationEngine = OscillationEngine(
    parameters = initialParameters,
    integratorType = initialIntegrator,
  )
    private set

  /** Bounded primitive ring buffer of numerical `(t, x)` samples from [engine]. */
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
  val uiState: StateFlow<ShmUiState> = _uiState.asStateFlow()

  init {
    recordInitialSample()
    publishTelemetryNow()
  }

  /** Estimated physical peak amplitude `sqrt(x₀² + (v₀/ω₀)²)` used for stable viewport scaling. */
  fun amplitudeScaleMeters(): Double {
    val p = engine.parameters
    val vTerm = if (engine.omega0 > 0.0) p.initialVelocity / engine.omega0 else 0.0
    val peak = sqrt(p.initialDisplacement * p.initialDisplacement + vTerm * vTerm)
    val safePeak = if (peak.isFinite()) peak else abs(p.initialDisplacement)
    return max(0.5, safePeak * 1.15)
  }

  /** Marks the UI frame loop active when [OscillationsScreen] enters composition. */
  fun onFrameLoopStarted() {
    isFrameLoopActive = true
    lastFrameNanos = -1L
    publishTelemetryNow()
  }

  /** Marks the UI frame loop inactive and clears timing state on screen disposal or pause. */
  fun onFrameLoopStopped() {
    isFrameLoopActive = false
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
  }

  /** Clears frame delta tracking on lifecycle pause/stop to prevent post-resume jumps. */
  fun onVisibilityLost() {
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
  }

  /** Starts playback from the initial `READY` state. */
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

  /** Restores engine, sample history, timing accumulator, and playback state to initial conditions. */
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

  /** Switches the numerical integrator used by [OscillationEngine] (`VELOCITY_VERLET` or `RK4`). */
  fun setIntegrator(type: OscillatorIntegratorType) {
    engine.integratorType = type
    publishTelemetryNow()
    bumpCanvas()
  }

  /**
   * Validates and applies new physical parameters, recreating [OscillationEngine] safely
   * while preserving the selected integrator. Invalid values leave the current engine intact.
   */
  fun applyParameters(
    massKg: Double = engine.parameters.mass,
    springConstantNPerM: Double = engine.parameters.springConstant,
    initialDisplacementM: Double = engine.parameters.initialDisplacement,
    initialVelocityMPerS: Double = engine.parameters.initialVelocity,
  ): Boolean {
    val validated = try {
      ShmParameters(
        mass = massKg,
        springConstant = springConstantNPerM,
        initialDisplacement = initialDisplacementM,
        initialVelocity = initialVelocityMPerS,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid SHM parameters"
      publishTelemetryNow()
      return false
    }

    engine = OscillationEngine(
      parameters = validated,
      integratorType = engine.integratorType,
    )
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
   * Advances the real [OscillationEngine] from a display vsync timestamp using a fixed timestep
   * accumulator (`FIXED_DT`) and the engine's internal substep safeguards.
   *
   * Returns the number of fixed physics steps executed (`0` when paused/ready or on first frame).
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

  /** Immediately publishes an immutable snapshot to [uiState]. */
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

  private fun buildUiState(): ShmUiState = ShmUiState(
    massKg = engine.parameters.mass,
    springConstantNPerM = engine.parameters.springConstant,
    initialDisplacementM = engine.parameters.initialDisplacement,
    initialVelocityMPerS = engine.parameters.initialVelocity,
    integrator = engine.integratorType,
    playbackState = playbackState,
    snapshot = engine.snapshot(),
    amplitudeScaleM = amplitudeScaleMeters(),
    sampleCount = sampleBuffer.size,
    isFrameLoopActive = isFrameLoopActive,
    errorMessage = errorMessage,
  )

  companion object {
    const val GRAPH_WINDOW_SECONDS = 10.0
    const val SAMPLE_INTERVAL_SECONDS = 1.0 / 60.0
    private const val MAX_FRAME_DT_SECONDS = 0.05
    private const val MAX_STEPS_PER_FRAME = 12
    private const val TELEMETRY_INTERVAL_NANOS = 83_000_000L // ~12 Hz HUD updates
    private const val ACCUMULATOR_EPS = 1e-9
  }
}

/** ViewModel wrapper keeping [ShmController] alive across configuration changes. */
class ShmViewModel : ViewModel() {
  val controller: ShmController = ShmController()
}
