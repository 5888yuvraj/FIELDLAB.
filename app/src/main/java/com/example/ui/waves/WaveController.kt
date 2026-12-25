package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.wavepropagation.MAX_COURANT_NUMBER
import com.example.physics.wavepropagation.MAX_GRID_POINTS
import com.example.physics.wavepropagation.MIN_GRID_POINTS
import com.example.physics.wavepropagation.WaveBoundaryConditions
import com.example.physics.wavepropagation.WaveEndCondition
import com.example.physics.wavepropagation.WaveEnergy
import com.example.physics.wavepropagation.WaveEquationEngine
import com.example.physics.wavepropagation.WaveInitialState
import com.example.physics.wavepropagation.WaveStringParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Supported initial wave profiles backed directly by Stage 6L [WaveInitialState] factories. */
enum class WaveProfileType(val label: String) {
  GAUSSIAN_PULSE("Gaussian Pulse"),
  STANDING_MODE("Standing Mode"),
}

/** Validated UI slider ranges and defaults for the Stage 6M String Waves interface. */
object WaveControlRanges {
  const val MIN_LENGTH_M = 0.5
  const val MAX_LENGTH_M = 8.0
  const val DEFAULT_LENGTH_M = 2.0

  const val MIN_TENSION_N = 1.0
  const val MAX_TENSION_N = 200.0
  const val DEFAULT_TENSION_N = 20.0

  const val MIN_DENSITY_KG_PER_M = 0.05
  const val MAX_DENSITY_KG_PER_M = 5.0
  const val DEFAULT_DENSITY_KG_PER_M = 0.5

  const val MIN_GRID_POINTS_ALLOWED = MIN_GRID_POINTS
  const val MAX_GRID_POINTS_ALLOWED = MAX_GRID_POINTS
  const val DEFAULT_GRID_POINTS = 101
  val GRID_POINT_PRESETS: List<Int> = listOf(41, 101, 201, 501, 1001)

  const val MIN_AMPLITUDE_M = 0.005
  const val MAX_AMPLITUDE_M = 0.25
  const val DEFAULT_AMPLITUDE_M = 0.04

  const val MIN_PULSE_WIDTH_M = 0.04
  const val MAX_PULSE_WIDTH_M = 0.60
  const val DEFAULT_PULSE_WIDTH_M = 0.12
  const val MIN_CENTER_FRACTION = 0.15
  const val MAX_CENTER_FRACTION = 0.85
  const val DEFAULT_CENTER_FRACTION = 0.50

  const val MIN_MODE_NUMBER = 1
  const val MAX_MODE_NUMBER_UI = 8
  const val DEFAULT_MODE_NUMBER = 1

  const val REFERENCE_HALF_HEIGHT_METERS = 0.5
  const val MIN_VISUAL_GAIN = 1.0
  const val MAX_VISUAL_GAIN = 40.0
  const val DEFAULT_VISUAL_GAIN = 10.0
}

/** Theoretical discrete normal-mode quantities derived strictly from Stage 6L [WaveStringParameters]. */
data class WaveStandingModeInfo(
  val modeNumber: Int,
  val omegaRadS: Double,
  val frequencyHz: Double,
  val periodSeconds: Double,
)

/**
 * Fixed-capacity primitive ring buffer storing real probe `(t, u(x_probe, t))` samples with
 * bounded memory and zero per-frame heap allocations.
 */
class WaveProbeBuffer(
  val capacity: Int = DEFAULT_PROBE_CAPACITY,
) {
  init {
    require(capacity >= 2) { "capacity must be >= 2, got $capacity" }
  }

  private val times = DoubleArray(capacity)
  private val displacements = DoubleArray(capacity)
  private var head: Int = 0

  var size: Int = 0
    private set

  val latestTime: Double
    get() = if (size == 0) 0.0 else timeAt(size - 1)

  val oldestTime: Double
    get() = if (size == 0) 0.0 else timeAt(0)

  fun clear() {
    head = 0
    size = 0
  }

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

  fun timeAt(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return times[(head + index) % capacity]
  }

  fun displacementAt(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return displacements[(head + index) % capacity]
  }

  companion object {
    const val DEFAULT_PROBE_CAPACITY = 480
  }
}

/** Immutable UI telemetry snapshot for the Stage 6M String Waves mode. */
data class WaveUiState(
  val lengthMeters: Double,
  val tensionNewtons: Double,
  val linearDensityKgPerM: Double,
  val gridPointCount: Int,
  val boundaryConditions: WaveBoundaryConditions,
  val validModeRange: IntRange,
  val dx: Double,
  val waveSpeed: Double,
  val profileType: WaveProfileType,
  val amplitudeMeters: Double,
  val pulseCenterFraction: Double,
  val pulseCenterMeters: Double,
  val pulseWidthMeters: Double,
  val modeNumber: Int,
  val standingModeInfo: WaveStandingModeInfo?,
  val visualGain: Double,
  val autoVisualScale: Boolean,
  val effectiveHalfScaleMeters: Double,
  val effectiveGainFactor: Double,
  val playbackState: ShmPlaybackState,
  val simulationTime: Double,
  val stepCount: Long,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val maxAbsDisplacement: Double,
  val energy: WaveEnergy,
  val initialTotalEnergy: Double,
  val energyDrift: Double,
  val relativeEnergyDrift: Double,
  val probeIndex: Int,
  val probePositionMeters: Double,
  val probeDisplacementMeters: Double,
  val probeSampleCount: Int,
  val isFrameLoopActive: Boolean,
  val errorMessage: String?,
  val numericalWarning: String?,
)

/**
 * Coordinates the pure Stage 6L [WaveEquationEngine], preallocated rendering buffers, bounded
 * position probe history, visual-only gain scaling, and lifecycle-safe frame updates.
 *
 * Never duplicates wave physics or bypasses Stage 6L CFL / 256-substep safeguards.
 */
class WaveController(
  initialParameters: WaveStringParameters = WaveStringParameters(
    lengthMeters = WaveControlRanges.DEFAULT_LENGTH_M,
    tensionNewtons = WaveControlRanges.DEFAULT_TENSION_N,
    linearDensityKgPerM = WaveControlRanges.DEFAULT_DENSITY_KG_PER_M,
    gridPointCount = WaveControlRanges.DEFAULT_GRID_POINTS,
  ),
  initialProfile: WaveProfileType = WaveProfileType.GAUSSIAN_PULSE,
  initialAmplitudeM: Double = WaveControlRanges.DEFAULT_AMPLITUDE_M,
  initialCenterFraction: Double = WaveControlRanges.DEFAULT_CENTER_FRACTION,
  initialWidthM: Double = WaveControlRanges.DEFAULT_PULSE_WIDTH_M,
  initialModeNumber: Int = WaveControlRanges.DEFAULT_MODE_NUMBER,
  probeCapacity: Int = WaveProbeBuffer.DEFAULT_PROBE_CAPACITY,
) {
  private var profileType: WaveProfileType = initialProfile
  private var amplitudeMeters: Double = initialAmplitudeM
  private var pulseCenterFraction: Double = initialCenterFraction
  private var pulseWidthMeters: Double = initialWidthM
  private var modeNumber: Int = initialModeNumber

  private var visualGain: Double = WaveControlRanges.DEFAULT_VISUAL_GAIN
  private var autoVisualScale: Boolean = false

  /** Active pure Kotlin Stage 6L 1D wave propagation engine. */
  var engine: WaveEquationEngine = WaveEquationEngine(
    parameters = initialParameters,
    initialState = buildInitialState(
      parameters = initialParameters,
      profile = profileType,
      amplitudeM = amplitudeMeters,
      centerFraction = pulseCenterFraction,
      widthM = pulseWidthMeters,
      mode = modeNumber,
    ),
  )
    private set

  /** Preallocated displacement buffer populated via [WaveEquationEngine.copyDisplacementInto]. */
  var renderDisplacementBuffer: DoubleArray = DoubleArray(engine.gridPointCount)
    private set

  /** Bounded ring buffer storing actual probe `(t, u(x_probe, t))` samples. */
  val probeBuffer: WaveProbeBuffer = WaveProbeBuffer(probeCapacity)

  /** Observed strictly inside Compose `Canvas` draw scopes to prevent full-screen recomposition. */
  val canvasTick: MutableLongState = mutableLongStateOf(0L)

  /** Stage 6Q energy density, discrete power flow, and bounded trapezoidal power tracker. */
  val energyTracker: WaveEnergyAnalysisTracker

  private var probeIndex: Int = (engine.gridPointCount / 4).coerceIn(1, engine.gridPointCount - 2)
  private var observedMaxAbsDisplacement: Double = 0.0
  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var isFrameLoopActive: Boolean = false
  private var errorMessage: String? = null
  private var numericalWarning: String? = null
  private var lastFrameNanos: Long = -1L
  private var lastTelemetryEmitNanos: Long = -1L
  private var accumulatorSeconds: Double = 0.0
  private var lastSampledTime: Double = -1.0

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<WaveUiState> = _uiState.asStateFlow()

  init {
    refreshBuffersAndMax()
    val vInit = engine.velocityCopy()
    energyTracker = WaveEnergyAnalysisTracker(
      initialParameters = engine.parameters,
      initialDisplacement = renderDisplacementBuffer,
      initialVelocity = vInit,
      initialTimeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    recordInitialProbeSample()
    publishTelemetryNow()
  }

  /** Moves the Stage 6Q power-flow probe by normalized position fraction in `[0, 1]`. */
  fun setEnergyProbeNormalizedPosition(fraction: Double): Boolean {
    val v = energyTracker.copyVelocityScratch { engine.copyVelocityInto(it) }
    val ok = energyTracker.setProbeNormalizedPosition(
      fraction = fraction,
      currentDisplacement = renderDisplacementBuffer,
      currentVelocity = v,
      currentTimeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    if (ok) bumpCanvas()
    return ok
  }

  /** Moves the Stage 6Q power-flow probe to exact cell/link [index] (`0..N-2`). */
  fun setEnergyProbeLinkIndex(index: Int): Boolean {
    val v = energyTracker.copyVelocityScratch { engine.copyVelocityInto(it) }
    val ok = energyTracker.setProbeLinkIndex(
      index = index,
      currentDisplacement = renderDisplacementBuffer,
      currentVelocity = v,
      currentTimeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    if (ok) bumpCanvas()
    return ok
  }

  /** Copies current committed displacements into [target] via Stage 6L's caller-buffer API. */
  fun copyCurrentDisplacementsInto(target: DoubleArray) {
    engine.copyDisplacementInto(target)
  }

  /** Updates the visual amplification gain (`≥ 1×`). Never mutates physical state or energy. */
  fun setVisualGain(gain: Double) {
    if (!gain.isFinite() || gain < WaveControlRanges.MIN_VISUAL_GAIN) {
      errorMessage = "Visual gain must be finite and >= ${WaveControlRanges.MIN_VISUAL_GAIN}×."
      publishTelemetryNow()
      return
    }
    autoVisualScale = false
    visualGain = gain.coerceAtMost(WaveControlRanges.MAX_VISUAL_GAIN)
    errorMessage = null
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Toggles automatic visual displacement scaling (purely visual; never alters SI physics). */
  fun setAutoVisualScale(auto: Boolean) {
    autoVisualScale = auto
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Moves the position probe to exact grid [index] and resets probe history at current time. */
  fun setProbeIndex(index: Int) {
    val clamped = index.coerceIn(0, engine.gridPointCount - 1)
    if (clamped == probeIndex) return
    probeIndex = clamped
    recordInitialProbeSample()
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Moves the position probe to the nearest node for normalized coordinate [fraction] in `0..1`. */
  fun setProbeNormalizedPosition(fraction: Double) {
    if (!fraction.isFinite()) return
    val clamped = fraction.coerceIn(0.0, 1.0)
    val idx = (clamped * (engine.gridPointCount - 1)).roundToInt()
    setProbeIndex(idx)
  }

  /** Switches initial wave profile and rebuilds the simulation from `READY`. */
  fun selectProfile(nextProfile: WaveProfileType): Boolean {
    if (nextProfile == profileType) return true
    return applyParameters(nextProfileType = nextProfile)
  }

  /** Updates the left endpoint boundary condition while preserving the right endpoint. */
  fun setLeftEndCondition(left: WaveEndCondition): Boolean =
    setBoundaryConditions(engine.boundaryConditions.copy(left = left))

  /** Updates the right endpoint boundary condition while preserving the left endpoint. */
  fun setRightEndCondition(right: WaveEndCondition): Boolean =
    setBoundaryConditions(engine.boundaryConditions.copy(right = right))

  /** Updates both endpoint boundary conditions, clamping mode number into the valid range. */
  fun setBoundaryConditions(nextBoundary: WaveBoundaryConditions): Boolean {
    if (nextBoundary == engine.boundaryConditions) return true
    val probeParams = WaveStringParameters(
      lengthMeters = engine.parameters.lengthMeters,
      tensionNewtons = engine.parameters.tensionNewtons,
      linearDensityKgPerM = engine.parameters.linearDensityKgPerM,
      gridPointCount = engine.parameters.gridPointCount,
      boundaryConditions = nextBoundary,
    )
    val clampedMode = modeNumber.coerceIn(probeParams.validModeRange())
    return applyParameters(
      nextBoundaryConditions = nextBoundary,
      nextModeNumber = clampedMode,
    )
  }

  /**
   * Validates physical parameters, boundary conditions, and initial profile strictly via Stage 6L/6N
   * [WaveStringParameters] and [WaveInitialState]. Invalid inputs leave the active engine untouched
   * and report [errorMessage].
   */
  fun applyParameters(
    lengthMeters: Double = engine.parameters.lengthMeters,
    tensionNewtons: Double = engine.parameters.tensionNewtons,
    linearDensityKgPerM: Double = engine.parameters.linearDensityKgPerM,
    gridPointCount: Int = engine.parameters.gridPointCount,
    nextProfileType: WaveProfileType = profileType,
    amplitudeM: Double = amplitudeMeters,
    centerFraction: Double = pulseCenterFraction,
    widthM: Double = pulseWidthMeters,
    nextModeNumber: Int = modeNumber,
    nextBoundaryConditions: WaveBoundaryConditions = engine.boundaryConditions,
  ): Boolean {
    val validatedParams = try {
      WaveStringParameters(
        lengthMeters = lengthMeters,
        tensionNewtons = tensionNewtons,
        linearDensityKgPerM = linearDensityKgPerM,
        gridPointCount = gridPointCount,
        boundaryConditions = nextBoundaryConditions,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid string parameters."
      publishTelemetryNow()
      return false
    }

    val validatedInitial = try {
      buildInitialState(
        parameters = validatedParams,
        profile = nextProfileType,
        amplitudeM = amplitudeM,
        centerFraction = centerFraction,
        widthM = widthM,
        mode = nextModeNumber,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid initial wave profile."
      publishTelemetryNow()
      return false
    }

    val nextEngine = try {
      WaveEquationEngine(
        parameters = validatedParams,
        initialState = validatedInitial,
      )
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Unable to initialize wave engine."
      publishTelemetryNow()
      return false
    }

    profileType = nextProfileType
    amplitudeMeters = amplitudeM
    pulseCenterFraction = centerFraction
    pulseWidthMeters = widthM
    modeNumber = nextModeNumber
    engine = nextEngine

    if (renderDisplacementBuffer.size != nextEngine.gridPointCount) {
      renderDisplacementBuffer = DoubleArray(nextEngine.gridPointCount)
    }
    probeIndex = probeIndex.coerceIn(0, nextEngine.gridPointCount - 1)
    errorMessage = null
    numericalWarning = null
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    refreshBuffersAndMax()
    val vNew = engine.velocityCopy()
    energyTracker.onParametersOrReset(
      newParameters = engine.parameters,
      displacement = renderDisplacementBuffer,
      velocity = vNew,
      timeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    recordInitialProbeSample()
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  /** Starts wave propagation from `READY`. */
  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    numericalWarning = null
    errorMessage = null
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Stops numerical advancement of the string. */
  fun pause() {
    if (playbackState != ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Resumes numerical advancement from the exact paused displacement and velocity field. */
  fun resume() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    numericalWarning = null
    errorMessage = null
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Restores the currently selected initial profile, resets time, and clears probe history. */
  fun reset() {
    engine.reset()
    playbackState = ShmPlaybackState.READY
    errorMessage = null
    numericalWarning = null
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    refreshBuffersAndMax()
    val vReset = energyTracker.copyVelocityScratch { engine.copyVelocityInto(it) }
    energyTracker.onParametersOrReset(
      newParameters = engine.parameters,
      displacement = renderDisplacementBuffer,
      velocity = vReset,
      timeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
    )
    recordInitialProbeSample()
    publishTelemetryNow()
    bumpCanvas()
  }

  /** Marks the UI frame loop active when String Waves enters composition. */
  fun onFrameLoopStarted() {
    isFrameLoopActive = true
    lastFrameNanos = -1L
    publishTelemetryNow()
  }

  /** Stops the UI frame loop and clears timing state on mode switch or disposal. */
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

  /**
   * Advances the string by elapsed frame time using Stage 6L [WaveEquationEngine.step].
   *
   * Respects Stage 6L's CFL condition (`C ≤ 0.9`) and 256-substep cap. If an explicit step is
   * rejected, pauses playback safely and sets [WaveUiState.numericalWarning] without corrupting state.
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

    // Chunk elapsed time into bounded safe calls while respecting engine CFL safeguards.
    val maxSafeChunkDt = engine.parameters.maxStableSubstepDt * MAX_SUBSTEPS_PER_CHUNK
    var acceptedCalls = 0
    while (accumulatorSeconds > ACCUMULATOR_EPS && acceptedCalls < MAX_ENGINE_CALLS_PER_FRAME) {
      val stepDt = min(accumulatorSeconds, maxSafeChunkDt)
      if (stepDt <= ACCUMULATOR_EPS) break
      val accepted = engine.step(stepDt)
      if (!accepted) {
        pauseOnNumericalRejection(
          "Wave step rejected (CFL / substep stability limit or non-finite value). Adjust parameters or grid count.",
        )
        return acceptedCalls
      }
      accumulatorSeconds = max(0.0, accumulatorSeconds - stepDt)
      acceptedCalls++
    }

    if (acceptedCalls > 0) {
      // Prevent unbounded backlog accumulation on slow devices / ultra-fine grids.
      if (accumulatorSeconds > MAX_BACKLOG_SECONDS) {
        accumulatorSeconds = 0.0
      }
      refreshBuffersAndMax()
      energyTracker.onAcceptedState(
        displacement = renderDisplacementBuffer,
        copyVelocityInto = { engine.copyVelocityInto(it) },
        timeSeconds = engine.simulationTime,
        initialTotalEnergyJoules = engine.initialTotalEnergy,
        emitUiState = false,
      )
      if (engine.simulationTime - lastSampledTime >= SAMPLE_INTERVAL_SECONDS - ACCUMULATOR_EPS) {
        probeBuffer.append(engine.simulationTime, engine.displacementAt(probeIndex))
        lastSampledTime = engine.simulationTime
      }
      bumpCanvas()
    }

    if (lastTelemetryEmitNanos < 0L || frameTimeNanos - lastTelemetryEmitNanos >= TELEMETRY_INTERVAL_NANOS) {
      lastTelemetryEmitNanos = frameTimeNanos
      energyTracker.publish()
      publishTelemetryNow()
    }

    return acceptedCalls
  }

  /**
   * Attempts an explicit single-call step directly on [engine] without chunking so callers and
   * tests can verify Stage 6L CFL / substep rejection handling safely through the controller.
   */
  fun stepExplicit(dt: Double): Boolean {
    val accepted = engine.step(dt)
    if (!accepted) {
      pauseOnNumericalRejection(
        "Step Δt=$dt s rejected (exceeds C ≤ $MAX_COURANT_NUMBER / 256-substep limit or invalid value). State preserved.",
      )
      return false
    }
    numericalWarning = null
    refreshBuffersAndMax()
    energyTracker.onAcceptedState(
      displacement = renderDisplacementBuffer,
      copyVelocityInto = { engine.copyVelocityInto(it) },
      timeSeconds = engine.simulationTime,
      initialTotalEnergyJoules = engine.initialTotalEnergy,
      emitUiState = true,
    )
    probeBuffer.append(engine.simulationTime, engine.displacementAt(probeIndex))
    lastSampledTime = engine.simulationTime
    publishTelemetryNow()
    bumpCanvas()
    return true
  }

  /** Immediately emits an immutable UI telemetry snapshot from [engine]. */
  fun publishTelemetryNow() {
    _uiState.update { buildUiState() }
  }

  private fun pauseOnNumericalRejection(message: String) {
    numericalWarning = message
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = -1L
    accumulatorSeconds = 0.0
    publishTelemetryNow()
    bumpCanvas()
  }

  private fun refreshBuffersAndMax() {
    engine.copyDisplacementInto(renderDisplacementBuffer)
    var maxAbs = 0.0
    for (i in renderDisplacementBuffer.indices) {
      val v = abs(renderDisplacementBuffer[i])
      if (v.isFinite() && v > maxAbs) maxAbs = v
    }
    if (maxAbs > observedMaxAbsDisplacement) {
      observedMaxAbsDisplacement = maxAbs
    }
  }

  private fun currentMaxAbsDisplacement(): Double {
    var maxAbs = 0.0
    for (i in renderDisplacementBuffer.indices) {
      val v = abs(renderDisplacementBuffer[i])
      if (v.isFinite() && v > maxAbs) maxAbs = v
    }
    return maxAbs
  }

  private fun recordInitialProbeSample() {
    probeBuffer.clear()
    probeBuffer.append(engine.simulationTime, engine.displacementAt(probeIndex))
    lastSampledTime = engine.simulationTime
  }

  private fun bumpCanvas() {
    canvasTick.longValue = canvasTick.longValue + 1L
  }

  private fun buildInitialState(
    parameters: WaveStringParameters,
    profile: WaveProfileType,
    amplitudeM: Double,
    centerFraction: Double,
    widthM: Double,
    mode: Int,
  ): WaveInitialState = when (profile) {
    WaveProfileType.GAUSSIAN_PULSE -> WaveInitialState.localizedGaussianPulse(
      parameters = parameters,
      centerMeters = parameters.lengthMeters * centerFraction,
      widthMeters = widthM,
      amplitudeMeters = amplitudeM,
    )
    WaveProfileType.STANDING_MODE -> WaveInitialState.discreteSineMode(
      parameters = parameters,
      modeNumber = mode,
      amplitudeMeters = amplitudeM,
    )
  }

  private fun buildUiState(): WaveUiState {
    val p = engine.parameters
    val e = engine.energy()
    val e0 = engine.initialTotalEnergy
    val drift = e.totalEnergy - e0
    val relDrift = if (e0 > 0.0) drift / e0 else 0.0
    val modeRange = p.validModeRange()
    val standingInfo = if (profileType == WaveProfileType.STANDING_MODE && modeNumber in modeRange) {
      val omega = p.discreteModeAngularFrequency(modeNumber)
      val period = if (omega > 0.0) (2.0 * PI) / omega else Double.POSITIVE_INFINITY
      WaveStandingModeInfo(
        modeNumber = modeNumber,
        omegaRadS = omega,
        frequencyHz = omega / (2.0 * PI),
        periodSeconds = period,
      )
    } else {
      null
    }

    val halfScale = if (autoVisualScale) {
      val ref = max(observedMaxAbsDisplacement, abs(amplitudeMeters))
      max(1e-3, ref * 1.35)
    } else {
      WaveControlRanges.REFERENCE_HALF_HEIGHT_METERS / visualGain
    }
    val effectiveGain = WaveControlRanges.REFERENCE_HALF_HEIGHT_METERS / halfScale

    return WaveUiState(
      lengthMeters = p.lengthMeters,
      tensionNewtons = p.tensionNewtons,
      linearDensityKgPerM = p.linearDensityKgPerM,
      gridPointCount = p.gridPointCount,
      boundaryConditions = p.boundaryConditions,
      validModeRange = modeRange,
      dx = p.dx,
      waveSpeed = p.waveSpeed,
      profileType = profileType,
      amplitudeMeters = amplitudeMeters,
      pulseCenterFraction = pulseCenterFraction,
      pulseCenterMeters = p.lengthMeters * pulseCenterFraction,
      pulseWidthMeters = pulseWidthMeters,
      modeNumber = modeNumber,
      standingModeInfo = standingInfo,
      visualGain = visualGain,
      autoVisualScale = autoVisualScale,
      effectiveHalfScaleMeters = halfScale,
      effectiveGainFactor = effectiveGain,
      playbackState = playbackState,
      simulationTime = engine.simulationTime,
      stepCount = engine.stepCount,
      lastCourantNumber = engine.lastCourantNumber,
      lastSubsteps = engine.lastSubsteps,
      maxAbsDisplacement = currentMaxAbsDisplacement(),
      energy = e,
      initialTotalEnergy = e0,
      energyDrift = drift,
      relativeEnergyDrift = relDrift,
      probeIndex = probeIndex,
      probePositionMeters = p.positionAt(probeIndex),
      probeDisplacementMeters = engine.displacementAt(probeIndex),
      probeSampleCount = probeBuffer.size,
      isFrameLoopActive = isFrameLoopActive,
      errorMessage = errorMessage,
      numericalWarning = numericalWarning,
    )
  }

  companion object {
    const val PROBE_WINDOW_SECONDS = 2.0
    const val SAMPLE_INTERVAL_SECONDS = 1.0 / 60.0
    private const val MAX_FRAME_DT_SECONDS = 0.05
    private const val MAX_BACKLOG_SECONDS = 0.05
    private const val MAX_ENGINE_CALLS_PER_FRAME = 8
    private const val MAX_SUBSTEPS_PER_CHUNK = 16
    private const val TELEMETRY_INTERVAL_NANOS = 83_000_000L
    private const val ACCUMULATOR_EPS = 1e-12
  }
}

/** ViewModel wrapper keeping [WaveController] alive across configuration changes. */
class WaveViewModel : ViewModel() {
  val controller: WaveController = WaveController()
}
