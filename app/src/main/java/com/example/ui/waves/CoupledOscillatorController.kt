package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.FIXED_DT
import com.example.physics.waves.CoupledOscillatorEngine
import com.example.physics.waves.CoupledOscillatorParameters
import com.example.physics.waves.CoupledOscillatorSnapshot
import com.example.physics.waves.NormalModeAnalysis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Identifies how the current coupled oscillator initial state was prepared. */
enum class CoupledExcitationMode(val label: String) {
  GENERAL("General Superposition"),
  MODE_1("Pure Mode 1"),
  MODE_2("Pure Mode 2"),
}

/** Validated SI parameter ranges and defaults for the coupled oscillator controls. */
object CoupledControlRanges {
  const val MIN_MASS_KG = 0.2
  const val MAX_MASS_KG = 10.0
  const val MIN_SPRING_N_PER_M = 1.0
  const val MAX_SPRING_N_PER_M = 100.0
  const val MIN_COUPLING_N_PER_M = 0.0
  const val MAX_COUPLING_N_PER_M = 60.0
  const val MIN_DISPLACEMENT_M = -1.5
  const val MAX_DISPLACEMENT_M = 1.5
  const val MIN_VELOCITY_M_PER_S = -5.0
  const val MAX_VELOCITY_M_PER_S = 5.0
  const val MIN_MODE_AMPLITUDE_M = 0.1
  const val MAX_MODE_AMPLITUDE_M = 1.2

  // Default symmetric pair with ω₁ = 4 rad/s and ω₂ = 5 rad/s (beat energy exchange every π s).
  const val DEFAULT_MASS_1_KG = 1.0
  const val DEFAULT_MASS_2_KG = 1.0
  const val DEFAULT_SPRING_1_N_PER_M = 16.0
  const val DEFAULT_SPRING_2_N_PER_M = 16.0
  const val DEFAULT_COUPLING_N_PER_M = 4.5
  const val DEFAULT_DISPLACEMENT_1_M = 0.6
  const val DEFAULT_DISPLACEMENT_2_M = 0.0
  const val DEFAULT_VELOCITY_1_M_PER_S = 0.0
  const val DEFAULT_VELOCITY_2_M_PER_S = 0.0
  const val DEFAULT_MODE_AMPLITUDE_M = 0.6
}

/**
 * Fixed-capacity primitive ring buffer storing synchronized `(t, x₁, x₂)` samples from
 * [CoupledOscillatorEngine] with bounded memory and zero per-frame heap allocations.
 */
class CoupledSampleBuffer(
  val capacity: Int = DEFAULT_SAMPLE_CAPACITY,
) {
  init {
    require(capacity >= 2) { "capacity must be >= 2, got $capacity" }
  }

  private val times = DoubleArray(capacity)
  private val x1Samples = DoubleArray(capacity)
  private val x2Samples = DoubleArray(capacity)
  private var head: Int = 0

  /** Current number of stored synchronized sample triplets, always in `0..capacity`. */
  var size: Int = 0
    private set

  /** Most recently recorded simulation time (`s`), or `0.0` when empty. */
  val latestTime: Double
    get() = if (size == 0) 0.0 else timeAt(size - 1)

  /** Oldest recorded simulation time (`s`), or `0.0` when empty. */
  val oldestTime: Double
    get() = if (size == 0) 0.0 else timeAt(0)

  /** Clears recorded samples without reallocating backing arrays. */
  fun clear() {
    head = 0
    size = 0
  }

  /** Appends a single synchronized finite `(t, x₁, x₂)` triplet, overwriting oldest when full. */
  fun append(timeSeconds: Double, x1: Double, x2: Double) {
    if (!timeSeconds.isFinite() || !x1.isFinite() || !x2.isFinite()) return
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
    x1Samples[writeIndex] = x1
    x2Samples[writeIndex] = x2
  }

  fun timeAt(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return times[(head + index) % capacity]
  }

  fun x1At(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return x1Samples[(head + index) % capacity]
  }

  fun x2At(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return x2Samples[(head + index) % capacity]
  }

  companion object {
    const val DEFAULT_SAMPLE_CAPACITY = 600
  }
}

/** Immutable UI telemetry snapshot for the Coupled Oscillators mode. */
data class CoupledOscillatorUiState(
  val mass1Kg: Double,
  val mass2Kg: Double,
  val spring1NPerM: Double,
  val spring2NPerM: Double,
  val couplingNPerM: Double,
  val initialDisplacement1M: Double,
  val initialDisplacement2M: Double,
  val initialVelocity1MPerS: Double,
  val initialVelocity2MPerS: Double,
  val excitationMode: CoupledExcitationMode,
  val modeExcitationAmplitudeM: Double,
  val isNormalModesExpanded: Boolean,
  val playbackState: ShmPlaybackState,
  val normalModes: NormalModeAnalysis,
  val snapshot: CoupledOscillatorSnapshot,
  val amplitudeScaleM: Double,
  val sampleCount: Int,
  val isFrameLoopActive: Boolean,
  val errorMessage: String?,
)

/**
 * Coordinates the pure Stage 6F [CoupledOscillatorEngine], synchronized bounded
 * [CoupledSampleBuffer], normal-mode excitation, and lifecycle-safe display frame timing.
 *
 * Reuses [ShmPlaybackState] from Stage 6G without modifying any existing physics or UI files.
 */
class CoupledOscillatorController(
  initialParameters: CoupledOscillatorParameters = CoupledOscillatorParameters(
    mass1 = CoupledControlRanges.DEFAULT_MASS_1_KG,
    mass2 = CoupledControlRanges.DEFAULT_MASS_2_KG,
    springConstant1 = CoupledControlRanges.DEFAULT_SPRING_1_N_PER_M,
    springConstant2 = CoupledControlRanges.DEFAULT_SPRING_2_N_PER_M,
    couplingConstant = CoupledControlRanges.DEFAULT_COUPLING_N_PER_M,
    initialDisplacement1 = CoupledControlRanges.DEFAULT_DISPLACEMENT_1_M,
    initialDisplacement2 = CoupledControlRanges.DEFAULT_DISPLACEMENT_2_M,
    initialVelocity1 = CoupledControlRanges.DEFAULT_VELOCITY_1_M_PER_S,
    initialVelocity2 = CoupledControlRanges.DEFAULT_VELOCITY_2_M_PER_S,
  ),
  sampleCapacity: Int = CoupledSampleBuffer.DEFAULT_SAMPLE_CAPACITY,
) {
  /** Active pure Kotlin two-mass coupled oscillator engine (Stage 6F, Velocity Verlet). */
  var engine: CoupledOscillatorEngine = CoupledOscillatorEngine(parameters = initialParameters)
    private set

  /** Synchronized bounded ring buffer storing real numerical `(t, x₁, x₂)` samples. */
  val sampleBuffer: CoupledSampleBuffer = CoupledSampleBuffer(sampleCapacity)

  /** Observed strictly inside Compose `Canvas` draw scopes to avoid per-frame UI recomposition. */
  val canvasTick: MutableLongState = mutableLongStateOf(0L)

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var excitationMode: CoupledExcitationMode = CoupledExcitationMode.GENERAL
  private var modeExcitationAmplitudeM: Double = CoupledControlRanges.DEFAULT_MODE_AMPLITUDE_M
  private var isNormalModesExpanded: Boolean = false
  private var errorMessage: String? = null
  private var isFrameLoopActive: Boolean = false
  private var lastFrameNanos: Long = -1L
  private var lastTelemetryEmitNanos: Long = -1L
  private var accumulatorSeconds: Double = 0.0
  private var lastSampledTime: Double = -1.0
  private var observedMaxAbsDisplacement: Double = max(
    abs(initialParameters.initialDisplacement1),
    abs(initialParameters.initialDisplacement2),
  )

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<CoupledOscillatorUiState> = _uiState.asStateFlow()

  init {
    recordInitialSample()
    publishTelemetryNow()
  }

  /**
   * Computes a finite visual display scale (`m`) covering initial energy bounds and observed motion.
   * Purely for rendering; never affects SI physics calculations inside [engine].
   */
  fun amplitudeScaleMeters(): Double {
    val p = engine.parameters
    val e0 = engine.initialTotalEnergy
    val x1EnergyBound = if (p.springConstant1 > 0.0 && e0 > 0.0) sqrt((2.0 * e0) / p.springConstant1) else 0.0
    val x2EnergyBound = if (p.springConstant2 > 0.0 && e0 > 0.0) sqrt((2.0 * e0) / p.springConstant2) else 0.0
    val initMax = max(abs(p.initialDisplacement1), abs(p.initialDisplacement2))
    val combined = max(observedMaxAbsDisplacement, max(initMax, max(x1EnergyBound, x2EnergyBound) * 0.9))
    val safeCombined = if (combined.isFinite()) combined else initMax
    return max(0.5, safeCombined * 1.15)
  }

  /** Marks the UI frame loop active when the coupled oscillator screen enters composition. */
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

  /** Toggles expansion of the Normal Modes & Modal Analysis panel. */
  fun toggleNormalModesExpanded() {
    isNormalModesExpanded = !isNormalModesExpanded
    publishTelemetryNow()
  }

  /** Expands or collapses the Normal Modes & Modal Analysis panel. */
  fun setNormalModesExpanded(expanded: Boolean) {
    if (isNormalModesExpanded == expanded) return
    isNormalModesExpanded = expanded
    publishTelemetryNow()
  }

  /** Updates the requested maximum displacement amplitude (`m`) for pure normal-mode excitation. */
  fun setModeExcitationAmplitude(amplitudeM: Double) {
    if (!amplitudeM.isFinite() || amplitudeM <= 0.0) {
      errorMessage = "Mode excitation amplitude must be finite and > 0 m."
      publishTelemetryNow()
      return
    }
    modeExcitationAmplitudeM = amplitudeM
    errorMessage = null
    publishTelemetryNow()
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

  /** Stops advancement of both masses and clears accumulated frame delta. */
  fun pause() {
    if (playbackState != ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Resumes both masses from their paused positions and velocities. */
  fun resume() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    errorMessage = null
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Restores both masses, velocities, energy, and graph history to initial conditions. */
  fun reset() {
    engine.reset()
    errorMessage = null
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    observedMaxAbsDisplacement = max(abs(engine.displacement1), abs(engine.displacement2))
    recordInitialSample()
    publishTelemetryNow()
    bumpCanvas()
  }

  /**
   * Initializes the system in a pure normal mode using the actual mass-normalized eigenvector
   * returned by Stage 6F [CoupledOscillatorEngine.normalModes].
   *
   * Scales `(φ₁, φ₂)` so `max(|x₁|, |x₂|) == amplitudeM`, sets both initial velocities to `0.0`,
   * resets the engine, and clears graph history.
   */
  fun initializeInMode(
    modeNumber: Int,
    amplitudeM: Double = modeExcitationAmplitudeM,
  ): Boolean {
    if (modeNumber != 1 && modeNumber != 2) {
      errorMessage = "Normal mode number must be 1 or 2, got $modeNumber"
      publishTelemetryNow()
      return false
    }
    if (!amplitudeM.isFinite() || amplitudeM <= 0.0) {
      errorMessage = "Mode excitation amplitude must be finite and > 0 m."
      publishTelemetryNow()
      return false
    }

    val mode = if (modeNumber == 1) engine.mode1 else engine.mode2
    val maxComponent = max(abs(mode.eigenvector1), abs(mode.eigenvector2))
    if (!maxComponent.isFinite() || maxComponent <= 0.0) {
      errorMessage = "Selected normal mode eigenvector cannot be scaled safely."
      publishTelemetryNow()
      return false
    }

    val scale = amplitudeM / maxComponent
    val x1 = mode.eigenvector1 * scale
    val x2 = mode.eigenvector2 * scale
    val applied = applyParameters(
      initialDisplacement1M = x1,
      initialDisplacement2M = x2,
      initialVelocity1MPerS = 0.0,
      initialVelocity2MPerS = 0.0,
      nextExcitationMode = if (modeNumber == 1) CoupledExcitationMode.MODE_1 else CoupledExcitationMode.MODE_2,
    )
    if (applied) {
      modeExcitationAmplitudeM = amplitudeM
      publishTelemetryNow()
    }
    return applied
  }

  /** Restores default asymmetric general initial conditions so superposition is clearly visible. */
  fun restoreGeneralInitialConditions(): Boolean = applyParameters(
    initialDisplacement1M = CoupledControlRanges.DEFAULT_DISPLACEMENT_1_M,
    initialDisplacement2M = CoupledControlRanges.DEFAULT_DISPLACEMENT_2_M,
    initialVelocity1MPerS = CoupledControlRanges.DEFAULT_VELOCITY_1_M_PER_S,
    initialVelocity2MPerS = CoupledControlRanges.DEFAULT_VELOCITY_2_M_PER_S,
    nextExcitationMode = CoupledExcitationMode.GENERAL,
  )

  /**
   * Validates and applies physical parameters strictly via Stage 6F [CoupledOscillatorParameters].
   *
   * On valid input, recreates [CoupledOscillatorEngine] (recomputing normal modes in Stage 6F),
   * resets playback to `READY`, and clears synchronized graph history.
   * On invalid input, leaves the existing engine untouched and publishes [errorMessage].
   */
  fun applyParameters(
    mass1Kg: Double = engine.parameters.mass1,
    mass2Kg: Double = engine.parameters.mass2,
    spring1NPerM: Double = engine.parameters.springConstant1,
    spring2NPerM: Double = engine.parameters.springConstant2,
    couplingNPerM: Double = engine.parameters.couplingConstant,
    initialDisplacement1M: Double = engine.parameters.initialDisplacement1,
    initialDisplacement2M: Double = engine.parameters.initialDisplacement2,
    initialVelocity1MPerS: Double = engine.parameters.initialVelocity1,
    initialVelocity2MPerS: Double = engine.parameters.initialVelocity2,
    nextExcitationMode: CoupledExcitationMode = CoupledExcitationMode.GENERAL,
  ): Boolean {
    val validated = try {
      CoupledOscillatorParameters(
        mass1 = mass1Kg,
        mass2 = mass2Kg,
        springConstant1 = spring1NPerM,
        springConstant2 = spring2NPerM,
        couplingConstant = couplingNPerM,
        initialDisplacement1 = initialDisplacement1M,
        initialDisplacement2 = initialDisplacement2M,
        initialVelocity1 = initialVelocity1MPerS,
        initialVelocity2 = initialVelocity2MPerS,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid coupled oscillator parameters"
      publishTelemetryNow()
      return false
    }

    engine = CoupledOscillatorEngine(parameters = validated)
    excitationMode = nextExcitationMode
    errorMessage = null
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    observedMaxAbsDisplacement = max(abs(engine.displacement1), abs(engine.displacement2))
    recordInitialSample()
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  /**
   * Advances both masses simultaneously via Stage 6F's conservative Velocity Verlet [CoupledOscillatorEngine.step].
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

      val maxAbsNow = max(abs(engine.displacement1), abs(engine.displacement2))
      if (maxAbsNow.isFinite() && maxAbsNow > observedMaxAbsDisplacement) {
        observedMaxAbsDisplacement = maxAbsNow
      }

      if (engine.simulationTime - lastSampledTime >= SAMPLE_INTERVAL_SECONDS - ACCUMULATOR_EPS) {
        sampleBuffer.append(engine.simulationTime, engine.displacement1, engine.displacement2)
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

  /** Immediately emits an immutable UI telemetry snapshot from [engine]. */
  fun publishTelemetryNow() {
    _uiState.update { buildUiState() }
  }

  private fun recordInitialSample() {
    sampleBuffer.clear()
    sampleBuffer.append(engine.simulationTime, engine.displacement1, engine.displacement2)
    lastSampledTime = engine.simulationTime
  }

  private fun bumpCanvas() {
    canvasTick.longValue = canvasTick.longValue + 1L
  }

  private fun buildUiState(): CoupledOscillatorUiState {
    val p = engine.parameters
    return CoupledOscillatorUiState(
      mass1Kg = p.mass1,
      mass2Kg = p.mass2,
      spring1NPerM = p.springConstant1,
      spring2NPerM = p.springConstant2,
      couplingNPerM = p.couplingConstant,
      initialDisplacement1M = p.initialDisplacement1,
      initialDisplacement2M = p.initialDisplacement2,
      initialVelocity1MPerS = p.initialVelocity1,
      initialVelocity2MPerS = p.initialVelocity2,
      excitationMode = excitationMode,
      modeExcitationAmplitudeM = modeExcitationAmplitudeM,
      isNormalModesExpanded = isNormalModesExpanded,
      playbackState = playbackState,
      normalModes = engine.normalModes,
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

/** ViewModel wrapper keeping [CoupledOscillatorController] alive across configuration changes. */
class CoupledOscillatorViewModel : ViewModel() {
  val controller: CoupledOscillatorController = CoupledOscillatorController()
}
