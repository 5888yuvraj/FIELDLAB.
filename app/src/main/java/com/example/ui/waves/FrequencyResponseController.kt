package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.DampedOscillatorParameters
import com.example.physics.waves.FrequencySweepConfig
import com.example.physics.waves.FrequencySweepResult
import com.example.physics.waves.MAX_FREQUENCY_SWEEP_SAMPLES
import com.example.physics.waves.ResonanceAnalyzer
import com.example.physics.waves.ShmParameters
import com.example.physics.waves.SteadyStateResponse
import com.example.physics.waves.SweepSpacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln

/** Snapshot key identifying the physical parameters that produced a sweep result. */
data class FrequencyResponseSourceKey(
  val massKg: Double,
  val springConstantNPerM: Double,
  val dampingCoefficient: Double,
  val forceAmplitudeN: Double,
)

/** Stage 6E theoretical steady-state response evaluated at the current driving frequency. */
data class CurrentFrequencyPoint(
  val angularFrequency: Double,
  val response: SteadyStateResponse,
)

/** Immutable UI state for the collapsible Resonance & Frequency Response analysis panel. */
data class FrequencyResponseUiState(
  val isExpanded: Boolean,
  val minFrequencyInput: String,
  val maxFrequencyInput: String,
  val sampleCountInput: String,
  val spacing: SweepSpacing,
  val sourceKey: FrequencyResponseSourceKey,
  val currentDrivingFrequency: Double,
  val currentDrivingPoint: CurrentFrequencyPoint?,
  val lastResult: FrequencySweepResult?,
  val lastResultSourceKey: FrequencyResponseSourceKey?,
  val isOutdated: Boolean,
  val errorMessage: String?,
)

/**
 * Pure UI state controller delegating ALL frequency-response math, resonance classification,
 * and sweep parameter validation exclusively to Stage 6E [ResonanceAnalyzer] and
 * [FrequencySweepConfig].
 *
 * Sweeps run ONLY when [analyze] is explicitly invoked — never on keystrokes, composition,
 * or Canvas draw frames.
 */
class FrequencyResponseController(
  initialDampedParameters: DampedOscillatorParameters = DampedOscillatorParameters(
    shmParameters = ShmParameters(
      mass = ForcedControlRanges.DEFAULT_MASS_KG,
      springConstant = ForcedControlRanges.DEFAULT_SPRING_N_PER_M,
      initialDisplacement = ForcedControlRanges.DEFAULT_DISPLACEMENT_M,
      initialVelocity = ForcedControlRanges.DEFAULT_VELOCITY_M_PER_S,
    ),
    dampingCoefficient = ForcedControlRanges.DEFAULT_DAMPING_N_S_PER_M,
  ),
  initialForceAmplitudeN: Double = ForcedControlRanges.DEFAULT_FORCE_AMPLITUDE_N,
  initialDrivingFrequencyRadS: Double = ForcedControlRanges.DEFAULT_DRIVE_OMEGA_RAD_S,
) {
  private var sourceDamped: DampedOscillatorParameters = initialDampedParameters
  private var sourceForceAmplitudeN: Double = initialForceAmplitudeN
  private var currentDrivingFrequency: Double = initialDrivingFrequencyRadS
  private var currentDrivingPoint: CurrentFrequencyPoint? = evaluateCurrentPoint(
    initialDampedParameters,
    initialForceAmplitudeN,
    initialDrivingFrequencyRadS,
  )

  private var isExpanded: Boolean = false
  private var minFrequencyInput: String = DEFAULT_MIN_FREQUENCY
  private var maxFrequencyInput: String = DEFAULT_MAX_FREQUENCY
  private var sampleCountInput: String = DEFAULT_SAMPLE_COUNT
  private var spacing: SweepSpacing = SweepSpacing.LINEAR
  private var lastResult: FrequencySweepResult? = null
  private var lastResultSourceKey: FrequencyResponseSourceKey? = null
  private var errorMessage: String? = null

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<FrequencyResponseUiState> = _uiState.asStateFlow()

  /** Expands or collapses the analysis panel without losing the last valid sweep result. */
  fun setExpanded(expanded: Boolean) {
    if (isExpanded == expanded) return
    isExpanded = expanded
    emit()
  }

  /** Toggles panel expansion while retaining sweep inputs and the last valid result. */
  fun toggleExpanded() {
    isExpanded = !isExpanded
    emit()
  }

  /** Updates minimum frequency text without triggering a sweep. */
  fun onMinFrequencyChanged(value: String) {
    minFrequencyInput = value
    emit()
  }

  /** Updates maximum frequency text without triggering a sweep. */
  fun onMaxFrequencyChanged(value: String) {
    maxFrequencyInput = value
    emit()
  }

  /** Updates sample count text without triggering a sweep. */
  fun onSampleCountChanged(value: String) {
    sampleCountInput = value
    emit()
  }

  /** Updates sweep spacing without triggering a sweep. */
  fun onSpacingChanged(newSpacing: SweepSpacing) {
    if (spacing == newSpacing) return
    spacing = newSpacing
    emit()
  }

  /**
   * Synchronizes the currently configured oscillator physical parameters and driving frequency.
   *
   * If `m`, `k`, `b`, or `F₀` changes relative to the last computed sweep, marks the existing
   * sweep result as outdated (`isOutdated = true`) rather than presenting stale data as current
   * or silently re-running a heavy sweep.
   */
  fun syncSourceParameters(
    dampedParameters: DampedOscillatorParameters,
    forceAmplitudeN: Double,
    drivingAngularFrequencyRadS: Double,
  ) {
    val newKey = keyFor(dampedParameters, forceAmplitudeN)
    val oldKey = keyFor(sourceDamped, sourceForceAmplitudeN)
    if (newKey == oldKey && drivingAngularFrequencyRadS == currentDrivingFrequency) {
      return
    }
    sourceDamped = dampedParameters
    sourceForceAmplitudeN = forceAmplitudeN
    currentDrivingFrequency = drivingAngularFrequencyRadS
    currentDrivingPoint = evaluateCurrentPoint(dampedParameters, forceAmplitudeN, drivingAngularFrequencyRadS)
    emit()
  }

  /**
   * Validates inputs via Stage 6E [FrequencySweepConfig] and [ResonanceAnalyzer] and computes
   * a fresh [FrequencySweepResult].
   *
   * Invalid settings publish [errorMessage] and leave [lastResult] completely untouched.
   */
  fun analyze(): Boolean {
    val minF = minFrequencyInput.trim().toDoubleOrNull()
    if (minF == null) {
      errorMessage = "Minimum frequency must be a valid finite number (rad/s)."
      emit()
      return false
    }
    val maxF = maxFrequencyInput.trim().toDoubleOrNull()
    if (maxF == null) {
      errorMessage = "Maximum frequency must be a valid finite number (rad/s)."
      emit()
      return false
    }
    val count = sampleCountInput.trim().toIntOrNull()
    if (count == null) {
      errorMessage = "Sample count must be an integer between 2 and $MAX_FREQUENCY_SWEEP_SAMPLES."
      emit()
      return false
    }

    val result = try {
      val config = FrequencySweepConfig(
        minFrequency = minF,
        maxFrequency = maxF,
        sampleCount = count,
        spacing = spacing,
      )
      val analyzer = ResonanceAnalyzer(
        dampedParameters = sourceDamped,
        forceAmplitude = sourceForceAmplitudeN,
      )
      analyzer.sweep(config)
    } catch (e: IllegalArgumentException) {
      errorMessage = e.message ?: "Invalid frequency-sweep configuration."
      emit()
      return false
    }

    lastResult = result
    lastResultSourceKey = keyFor(sourceDamped, sourceForceAmplitudeN)
    currentDrivingPoint = evaluateCurrentPoint(sourceDamped, sourceForceAmplitudeN, currentDrivingFrequency)
    errorMessage = null
    emit()
    return true
  }

  private fun emit() {
    _uiState.update { buildUiState() }
  }

  private fun buildUiState(): FrequencyResponseUiState {
    val currentKey = keyFor(sourceDamped, sourceForceAmplitudeN)
    val outdated = lastResult != null && lastResultSourceKey != currentKey
    return FrequencyResponseUiState(
      isExpanded = isExpanded,
      minFrequencyInput = minFrequencyInput,
      maxFrequencyInput = maxFrequencyInput,
      sampleCountInput = sampleCountInput,
      spacing = spacing,
      sourceKey = currentKey,
      currentDrivingFrequency = currentDrivingFrequency,
      currentDrivingPoint = currentDrivingPoint,
      lastResult = lastResult,
      lastResultSourceKey = lastResultSourceKey,
      isOutdated = outdated,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val DEFAULT_MIN_FREQUENCY = "0.0"
    const val DEFAULT_MAX_FREQUENCY = "12.0"
    const val DEFAULT_SAMPLE_COUNT = "121"

    /** Breaks phase polyline segments across sharp steps (e.g. undamped `0 ↔ π`) or wrapped jumps. */
    const val PHASE_DISCONTINUITY_RAD = 0.75 * PI

    /** Returns true when consecutive phase samples cross a discontinuity or phase wrap. */
    fun isPhaseDiscontinuity(prevPhaseRad: Double, nextPhaseRad: Double): Boolean {
      if (!prevPhaseRad.isFinite() || !nextPhaseRad.isFinite()) return true
      return abs(nextPhaseRad - prevPhaseRad) > PHASE_DISCONTINUITY_RAD
    }

    /**
     * Maps angular frequency [omega] onto `[0, 1]` using linear or logarithmic spacing.
     * Returns `null` if coordinates would be non-finite or non-positive under logarithmic scaling.
     */
    fun normalizedFrequencyX(
      omega: Double,
      minFreq: Double,
      maxFreq: Double,
      spacing: SweepSpacing,
    ): Float? {
      if (!omega.isFinite() || !minFreq.isFinite() || !maxFreq.isFinite()) return null
      if (maxFreq <= minFreq) return null
      val fraction = when (spacing) {
        SweepSpacing.LINEAR -> (omega - minFreq) / (maxFreq - minFreq)
        SweepSpacing.LOGARITHMIC -> {
          if (omega <= 0.0 || minFreq <= 0.0 || maxFreq <= 0.0) return null
          val lnMin = ln(minFreq)
          val lnMax = ln(maxFreq)
          if (lnMax <= lnMin) return null
          (ln(omega) - lnMin) / (lnMax - lnMin)
        }
      }
      if (!fraction.isFinite()) return null
      return fraction.toFloat()
    }

    private fun keyFor(
      damped: DampedOscillatorParameters,
      forceAmplitudeN: Double,
    ): FrequencyResponseSourceKey = FrequencyResponseSourceKey(
      massKg = damped.mass,
      springConstantNPerM = damped.springConstant,
      dampingCoefficient = damped.dampingCoefficient,
      forceAmplitudeN = forceAmplitudeN,
    )

    private fun evaluateCurrentPoint(
      damped: DampedOscillatorParameters,
      forceAmplitudeN: Double,
      drivingOmega: Double,
    ): CurrentFrequencyPoint? = try {
      val analyzer = ResonanceAnalyzer(dampedParameters = damped, forceAmplitude = forceAmplitudeN)
      CurrentFrequencyPoint(
        angularFrequency = drivingOmega,
        response = analyzer.evaluateAt(drivingOmega),
      )
    } catch (_: IllegalArgumentException) {
      null
    }
  }
}

/** ViewModel wrapper preserving [FrequencyResponseController] across configuration changes. */
class FrequencyResponseViewModel : ViewModel() {
  val controller: FrequencyResponseController = FrequencyResponseController()
}
