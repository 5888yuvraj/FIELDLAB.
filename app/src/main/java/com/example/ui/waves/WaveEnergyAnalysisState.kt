package com.example.ui.waves

import com.example.physics.wavepropagation.WaveEnergyAnalysis
import com.example.physics.wavepropagation.WaveEnergyFieldBuffers
import com.example.physics.wavepropagation.WaveEnergySummary
import com.example.physics.wavepropagation.WaveIntervalEnergy
import com.example.physics.wavepropagation.WavePowerHistoryBuffer
import com.example.physics.wavepropagation.WavePowerTransportSummary
import com.example.physics.wavepropagation.WaveStringParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

/** Configurable observation-window presets for trapezoidal time-averaged power (`s`). */
object WaveEnergyAnalysisConfig {
  val WINDOW_PRESETS_SECONDS: List<Double> = listOf(0.25, 0.50, 1.00, 2.00)
  const val DEFAULT_WINDOW_SECONDS = WavePowerHistoryBuffer.DEFAULT_WINDOW_SECONDS
  const val MIN_WINDOW_SECONDS = 0.05
  const val MAX_WINDOW_SECONDS = 5.0
  const val DEFAULT_INTERVAL_START_FRACTION = 0.25
  const val DEFAULT_INTERVAL_END_FRACTION = 0.75
}

/** Immutable UI snapshot for the expandable `Energy, Power & Intensity` analysis section. */
data class WaveEnergyAnalysisUiState(
  val isExpanded: Boolean,
  val summary: WaveEnergySummary,
  val transport: WavePowerTransportSummary,
  val intervalEnergy: WaveIntervalEnergy,
  val probeFraction: Double,
  val lengthMeters: Double,
  val segmentCount: Int,
  val observationWindowSeconds: Double,
  val errorMessage: String?,
)

/**
 * Reusable allocation-free state tracker computing Stage 6Q spatial energy density, discrete
 * mechanical power flow, bounded trapezoidal power averaging, and interval energy for an active
 * String Waves controller without creating any separate frame loop.
 */
class WaveEnergyAnalysisTracker(
  initialParameters: WaveStringParameters,
  initialDisplacement: DoubleArray,
  initialVelocity: DoubleArray,
  initialTimeSeconds: Double,
  initialTotalEnergyJoules: Double?,
  historyCapacity: Int = WavePowerHistoryBuffer.DEFAULT_CAPACITY,
) {
  private var parameters: WaveStringParameters = initialParameters
  private var velocityScratch: DoubleArray = DoubleArray(initialParameters.gridPointCount)

  /** Preallocated per-cell energy-density and discrete link-power buffers read directly by Canvas. */
  var fieldBuffers: WaveEnergyFieldBuffers = WaveEnergyFieldBuffers(initialParameters.segmentCount)
    private set

  /** Bounded ring buffer storing monotonic `(t, P_probe)` samples for trapezoidal averaging. */
  val powerHistory: WavePowerHistoryBuffer = WavePowerHistoryBuffer(
    capacity = historyCapacity,
    initialObservationWindowSeconds = WaveEnergyAnalysisConfig.DEFAULT_WINDOW_SECONDS,
  )

  private var isExpanded: Boolean = false
  private var probeLinkIndex: Int = (initialParameters.segmentCount / 2).coerceIn(0, initialParameters.segmentCount - 1)
  private var intervalStartFraction: Double = WaveEnergyAnalysisConfig.DEFAULT_INTERVAL_START_FRACTION
  private var intervalEndFraction: Double = WaveEnergyAnalysisConfig.DEFAULT_INTERVAL_END_FRACTION
  private var errorMessage: String? = null
  private var lastRecordedTime: Double = -1.0
  private var lastSummary: WaveEnergySummary
  private var lastIntervalEnergy: WaveIntervalEnergy

  private val _uiState: MutableStateFlow<WaveEnergyAnalysisUiState>
  val uiState: StateFlow<WaveEnergyAnalysisUiState>

  init {
    lastSummary = WaveEnergyAnalysis.analyzeInto(
      parameters = parameters,
      displacement = initialDisplacement,
      velocity = initialVelocity,
      outBuffers = fieldBuffers,
      probeLinkIndex = probeLinkIndex,
      initialTotalEnergyJoules = initialTotalEnergyJoules,
    )
    lastIntervalEnergy = computeIntervalEnergy()
    powerHistory.recordSample(initialTimeSeconds, lastSummary.probe.instantaneousPowerWatts)
    lastRecordedTime = initialTimeSeconds
    _uiState = MutableStateFlow(buildUiState())
    uiState = _uiState.asStateFlow()
  }

  /** Expands or collapses the analysis panel without affecting simulation playback state. */
  fun toggleExpanded() {
    isExpanded = !isExpanded
    publish()
  }

  /** Explicitly sets panel expansion state without affecting simulation playback state. */
  fun setExpanded(expanded: Boolean) {
    if (isExpanded == expanded) return
    isExpanded = expanded
    publish()
  }

  /** Updates the probe link index with strict bounds validation; resets averaging history on move. */
  fun setProbeLinkIndex(
    index: Int,
    currentDisplacement: DoubleArray,
    currentVelocity: DoubleArray,
    currentTimeSeconds: Double,
    initialTotalEnergyJoules: Double?,
  ): Boolean {
    if (index !in 0 until parameters.segmentCount) {
      errorMessage = "Probe link index must be in 0..${parameters.segmentCount - 1} (got $index)."
      publish()
      return false
    }
    errorMessage = null
    if (index == probeLinkIndex) {
      publish()
      return true
    }
    probeLinkIndex = index
    recomputeAndResetHistory(currentDisplacement, currentVelocity, currentTimeSeconds, initialTotalEnergyJoules)
    return true
  }

  /** Maps normalized position `fraction` in `[0, 1]` to a cell link index and resets history on move. */
  fun setProbeNormalizedPosition(
    fraction: Double,
    currentDisplacement: DoubleArray,
    currentVelocity: DoubleArray,
    currentTimeSeconds: Double,
    initialTotalEnergyJoules: Double?,
  ): Boolean {
    if (!fraction.isFinite() || fraction < 0.0 || fraction > 1.0) {
      errorMessage = "Probe position fraction must be finite and in [0, 1]."
      publish()
      return false
    }
    val idx = WaveEnergyAnalysis.linkIndexForPosition(parameters, fraction * parameters.lengthMeters)
    return setProbeLinkIndex(idx, currentDisplacement, currentVelocity, currentTimeSeconds, initialTotalEnergyJoules)
  }

  /** Updates the trapezoidal observation window duration (`s`) with validation. */
  fun setObservationWindowSeconds(windowSeconds: Double): Boolean {
    if (!windowSeconds.isFinite() ||
      windowSeconds < WaveEnergyAnalysisConfig.MIN_WINDOW_SECONDS ||
      windowSeconds > WaveEnergyAnalysisConfig.MAX_WINDOW_SECONDS
    ) {
      errorMessage = "Observation window must be in ${WaveEnergyAnalysisConfig.MIN_WINDOW_SECONDS}..${WaveEnergyAnalysisConfig.MAX_WINDOW_SECONDS} s."
      publish()
      return false
    }
    errorMessage = null
    powerHistory.setObservationWindowSeconds(windowSeconds)
    publish()
    return true
  }

  /** Resets the power averaging window and cumulative transported energy at the current probe. */
  fun resetPowerMeasurement(currentTimeSeconds: Double) {
    errorMessage = null
    powerHistory.clear()
    powerHistory.recordSample(currentTimeSeconds, lastSummary.probe.instantaneousPowerWatts)
    lastRecordedTime = currentTimeSeconds
    publish()
  }

  /** Rebuilds buffers after string parameter, grid count, or boundary condition changes. */
  fun onParametersOrReset(
    newParameters: WaveStringParameters,
    displacement: DoubleArray,
    velocity: DoubleArray,
    timeSeconds: Double,
    initialTotalEnergyJoules: Double?,
  ) {
    val previousFraction = if (parameters.segmentCount > 1) {
      probeLinkIndex.toDouble() / (parameters.segmentCount - 1)
    } else {
      0.5
    }
    parameters = newParameters
    if (fieldBuffers.segmentCount != newParameters.segmentCount) {
      fieldBuffers = WaveEnergyFieldBuffers(newParameters.segmentCount)
    }
    if (velocityScratch.size != newParameters.gridPointCount) {
      velocityScratch = DoubleArray(newParameters.gridPointCount)
    }
    probeLinkIndex = (previousFraction * (newParameters.segmentCount - 1)).roundToInt()
      .coerceIn(0, newParameters.segmentCount - 1)
    errorMessage = null
    recomputeAndResetHistory(displacement, velocity, timeSeconds, initialTotalEnergyJoules)
  }

  /**
   * Updates energy-density & link-power buffers from the latest accepted simulation state and
   * appends a strictly monotonic `(t, P_probe)` sample to the bounded power ring buffer.
   */
  fun onAcceptedState(
    displacement: DoubleArray,
    velocity: DoubleArray,
    timeSeconds: Double,
    initialTotalEnergyJoules: Double?,
    emitUiState: Boolean = true,
  ) {
    val summary = WaveEnergyAnalysis.analyzeInto(
      parameters = parameters,
      displacement = displacement,
      velocity = velocity,
      outBuffers = fieldBuffers,
      probeLinkIndex = probeLinkIndex,
      initialTotalEnergyJoules = initialTotalEnergyJoules,
    )
    lastSummary = summary
    lastIntervalEnergy = computeIntervalEnergy()
    if (timeSeconds.isFinite() && (powerHistory.size == 0 || timeSeconds > lastRecordedTime)) {
      powerHistory.recordSample(timeSeconds, summary.probe.instantaneousPowerWatts)
      lastRecordedTime = timeSeconds
    }
    if (emitUiState) {
      publish()
    }
  }

  /** Helper copying velocities via [copyVelocityInto] without allocating per frame. */
  fun onAcceptedState(
    displacement: DoubleArray,
    copyVelocityInto: (DoubleArray) -> Unit,
    timeSeconds: Double,
    initialTotalEnergyJoules: Double?,
    emitUiState: Boolean = true,
  ) {
    copyVelocityInto(velocityScratch)
    onAcceptedState(displacement, velocityScratch, timeSeconds, initialTotalEnergyJoules, emitUiState)
  }

  /** Helper returning a reusable velocity buffer copied via [copyVelocityInto] for probe updates. */
  fun copyVelocityScratch(copyVelocityInto: (DoubleArray) -> Unit): DoubleArray {
    copyVelocityInto(velocityScratch)
    return velocityScratch
  }

  fun publish() {
    _uiState.update { buildUiState() }
  }

  private fun recomputeAndResetHistory(
    displacement: DoubleArray,
    velocity: DoubleArray,
    timeSeconds: Double,
    initialTotalEnergyJoules: Double?,
  ) {
    lastSummary = WaveEnergyAnalysis.analyzeInto(
      parameters = parameters,
      displacement = displacement,
      velocity = velocity,
      outBuffers = fieldBuffers,
      probeLinkIndex = probeLinkIndex,
      initialTotalEnergyJoules = initialTotalEnergyJoules,
    )
    lastIntervalEnergy = computeIntervalEnergy()
    powerHistory.clear()
    powerHistory.recordSample(timeSeconds, lastSummary.probe.instantaneousPowerWatts)
    lastRecordedTime = timeSeconds
    publish()
  }

  private fun computeIntervalEnergy(): WaveIntervalEnergy {
    val seg = parameters.segmentCount
    val startIdx = (intervalStartFraction * (seg - 1)).roundToInt().coerceIn(0, seg - 1)
    val endIdx = (intervalEndFraction * (seg - 1)).roundToInt().coerceIn(startIdx, seg - 1)
    return WaveEnergyAnalysis.integrateCellInterval(
      dx = parameters.dx,
      kineticDensity = fieldBuffers.kineticEnergyDensity,
      potentialDensity = fieldBuffers.potentialEnergyDensity,
      startCellIndex = startIdx,
      endCellIndex = endIdx,
    )
  }

  private fun buildUiState(): WaveEnergyAnalysisUiState {
    val transport = powerHistory.summarize(
      probeLinkIndex = probeLinkIndex,
      probePositionMeters = lastSummary.probe.positionMeters,
    )
    val fraction = if (parameters.segmentCount > 1) {
      probeLinkIndex.toDouble() / (parameters.segmentCount - 1)
    } else {
      0.5
    }
    return WaveEnergyAnalysisUiState(
      isExpanded = isExpanded,
      summary = lastSummary,
      transport = transport,
      intervalEnergy = lastIntervalEnergy,
      probeFraction = fraction,
      lengthMeters = parameters.lengthMeters,
      segmentCount = parameters.segmentCount,
      observationWindowSeconds = powerHistory.observationWindowSeconds,
      errorMessage = errorMessage,
    )
  }
}
