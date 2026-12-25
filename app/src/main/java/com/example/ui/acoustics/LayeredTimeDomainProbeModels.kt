package com.example.ui.acoustics

import com.example.physics.acoustics.AcousticProbeAnalysisResult
import com.example.physics.acoustics.AcousticProbeConfig
import com.example.physics.acoustics.AcousticProbeLocation
import com.example.physics.acoustics.AcousticProbeStatistics
import com.example.physics.acoustics.AcousticProbeTrace
import com.example.physics.acoustics.AcousticRecordStatus
import com.example.physics.acoustics.AcousticRecorderState
import com.example.physics.acoustics.LayeredRelaxationDuctParameters

/**
 * Spatial binding status of a probe relative to the coordinator's currently committed
 * Stage 7A computational domain.
 */
enum class LayeredTimeDomainProbeResolutionStatus {
  /** Probe coordinate validated against the active domain and registered inside the active recorder. */
  BOUND,

  /**
   * Probe position fell outside `[0.0, totalComputationalLengthMeters]` after geometry replacement.
   * Retained as unresolved and disabled so the user can reposition or remove it explicitly.
   */
  OUT_OF_DOMAIN,

  /** Probe could not be resolved against the active domain due to another geometry validation error. */
  INVALID_GEOMETRY,
}

/**
 * Immutable UI-facing view of a single acoustic probe, reusing Stage 7C models directly without
 * exposing recorder internals or mutable arrays.
 */
data class LayeredTimeDomainProbeEntry(
  val config: AcousticProbeConfig,
  val location: AcousticProbeLocation?,
  val resolutionStatus: LayeredTimeDomainProbeResolutionStatus,
  val warningMessage: String? = null,
  val sampleCount: Int = 0,
  val totalRecordedCount: Long = 0L,
  val overwrittenCount: Long = 0L,
  val cachedTrace: AcousticProbeTrace? = null,
  val analysisResult: AcousticProbeAnalysisResult = AcousticProbeAnalysisResult.Empty,
  val isAnalysisStale: Boolean = false,
  val isReboundDisabled: Boolean = false,
) {
  val id: String get() = config.id
  val label: String get() = config.label
  val positionMeters: Double get() = config.positionMeters
  val isResolved: Boolean get() = resolutionStatus == LayeredTimeDomainProbeResolutionStatus.BOUND
  val isActive: Boolean get() = isResolved && config.enabled
  val statistics: AcousticProbeStatistics?
    get() = (analysisResult as? AcousticProbeAnalysisResult.Computed)?.statistics
}

/**
 * Immutable recorder telemetry and cache diagnostics for UI display and verification.
 */
data class LayeredTimeDomainProbeTelemetry(
  val sampleCapacityPerProbe: Int,
  val minSampleIntervalSeconds: Double,
  val lastRecordedTimeSeconds: Double? = null,
  val lastRecordedStepCount: Long? = null,
  val lastRecordStatus: AcousticRecordStatus? = null,
  val lastRecordMessage: String? = null,
  val totalRegisteredProbeCount: Int = 0,
  val boundProbeCount: Int = 0,
  val activeProbeCount: Int = 0,
  val unresolvedProbeCount: Int = 0,
  val totalOverwrittenSamples: Long = 0L,
  val exportCount: Long = 0L,
  val geometryGeneration: Long = 1L,
)

/**
 * Execution state of the bounded asynchronous acoustic-probe processing pipeline.
 */
enum class LayeredTimeDomainProbeWorkerState {
  /** No background processing work is currently running. */
  IDLE,

  /** Background worker is recording queued snapshots, exporting dirty traces, or computing statistics. */
  PROCESSING,

  /** Bounded queue reached capacity; recording paused explicitly to avoid silent loss or blocking. */
  OVERLOADED,

  /** Background worker encountered an unexpected failure; state preserved with error message. */
  FAILED,

  /** Session has been disposed and no further worker execution or state publication will occur. */
  SHUTDOWN,
}

/**
 * Freshness of the currently visible cached statistical analysis relative to accepted samples.
 */
enum class LayeredTimeDomainProbeAnalysisFreshness {
  /** No samples have been recorded for the active geometry generation. */
  EMPTY,

  /** Displayed analysis matches the latest committed samples for the active geometry generation. */
  CURRENT,

  /** Newer samples have been accepted or exported; displayed analysis is awaiting worker update. */
  STALE,

  /** Prior non-empty analysis was invalidated by reset or geometry/parameter replacement. */
  INVALIDATED,
}

/**
 * Immutable diagnostics describing asynchronous probe pipeline throughput, freshness, and overload state.
 */
data class LayeredTimeDomainProbeProcessingStatus(
  val workerState: LayeredTimeDomainProbeWorkerState = LayeredTimeDomainProbeWorkerState.IDLE,
  val analysisFreshness: LayeredTimeDomainProbeAnalysisFreshness = LayeredTimeDomainProbeAnalysisFreshness.EMPTY,
  val pendingEventCount: Int = 0,
  val maxPendingEventCount: Int = LayeredTimeDomainProbeDefaults.DEFAULT_MAX_PENDING_EVENTS,
  val maxObservedPendingEventCount: Int = 0,
  val capturedSampleEventCount: Long = 0L,
  val processedSampleEventCount: Long = 0L,
  val recordedSampleEventCount: Long = 0L,
  val skippedSampleEventCount: Long = 0L,
  val rejectedSampleEventCount: Long = 0L,
  val interruptedSampleCount: Long = 0L,
  val supersededEventCount: Long = 0L,
  val analysisRunCount: Long = 0L,
  val analysisRevision: Long = 0L,
  val completedAnalysisRevision: Long = 0L,
  val overloaded: Boolean = false,
  val overloadMessage: String? = null,
  val workerErrorMessage: String? = null,
  val staleProbeIds: Set<String> = emptySet(),
  val isRetryingAnalysis: Boolean = false,
  val retryAttemptCount: Long = 0L,
) {
  val hasPendingWork: Boolean
    get() = pendingEventCount > 0 ||
      workerState == LayeredTimeDomainProbeWorkerState.PROCESSING ||
      analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE

  val canRetryAnalysis: Boolean
    get() = !isRetryingAnalysis &&
      workerState != LayeredTimeDomainProbeWorkerState.SHUTDOWN &&
      workerState != LayeredTimeDomainProbeWorkerState.PROCESSING &&
      staleProbeIds.isNotEmpty() &&
      (workerState == LayeredTimeDomainProbeWorkerState.FAILED ||
        analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE)
}

/**
 * Immutable coordinator-wide UI state exposed via `StateFlow` for the future probe panel.
 */
class LayeredTimeDomainProbeUiState(
  val domainLengthMeters: Double,
  val geometryGeneration: Long,
  val recorderState: AcousticRecorderState,
  probes: List<LayeredTimeDomainProbeEntry>,
  val selectedProbeId: String?,
  val telemetry: LayeredTimeDomainProbeTelemetry,
  warnings: List<String> = emptyList(),
  val errorMessage: String? = null,
  validationIssues: List<LayeredTimeDomainValidationIssue> = emptyList(),
  val processingStatus: LayeredTimeDomainProbeProcessingStatus = LayeredTimeDomainProbeProcessingStatus(),
) {
  /** Defensively copied immutable probe entries in registration order. */
  val probes: List<LayeredTimeDomainProbeEntry> = probes.toList()

  /** Defensively copied immutable warning list. */
  val warnings: List<String> = warnings.toList()

  /** Defensively copied immutable validation issue list. */
  val validationIssues: List<LayeredTimeDomainValidationIssue> = validationIssues.toList()

  val selectedProbe: LayeredTimeDomainProbeEntry?
    get() = selectedProbeId?.let { id -> probes.firstOrNull { it.id == id } }

  val hasUnresolvedProbes: Boolean
    get() = probes.any { !it.isResolved }

  val canStart: Boolean get() = recorderState == AcousticRecorderState.STOPPED
  val canPause: Boolean get() = recorderState == AcousticRecorderState.RECORDING
  val canResume: Boolean get() = recorderState == AcousticRecorderState.PAUSED
  val canStop: Boolean get() = recorderState != AcousticRecorderState.STOPPED

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is LayeredTimeDomainProbeUiState) return false
    return domainLengthMeters == other.domainLengthMeters &&
      geometryGeneration == other.geometryGeneration &&
      recorderState == other.recorderState &&
      probes == other.probes &&
      selectedProbeId == other.selectedProbeId &&
      telemetry == other.telemetry &&
      warnings == other.warnings &&
      errorMessage == other.errorMessage &&
      validationIssues == other.validationIssues &&
      processingStatus == other.processingStatus
  }

  override fun hashCode(): Int {
    var result = domainLengthMeters.hashCode()
    result = 31 * result + geometryGeneration.hashCode()
    result = 31 * result + recorderState.hashCode()
    result = 31 * result + probes.hashCode()
    result = 31 * result + (selectedProbeId?.hashCode() ?: 0)
    result = 31 * result + telemetry.hashCode()
    result = 31 * result + warnings.hashCode()
    result = 31 * result + (errorMessage?.hashCode() ?: 0)
    result = 31 * result + validationIssues.hashCode()
    result = 31 * result + processingStatus.hashCode()
    return result
  }

  override fun toString(): String =
    "LayeredTimeDomainProbeUiState(domainLengthMeters=$domainLengthMeters, " +
      "geometryGeneration=$geometryGeneration, recorderState=$recorderState, " +
      "probeCount=${probes.size}, selectedProbeId=$selectedProbeId, telemetry=$telemetry, " +
      "warnings=$warnings, errorMessage=$errorMessage, validationIssues=$validationIssues, " +
      "processingStatus=$processingStatus)"
}

/**
 * Defaults for the pure-Kotlin probe coordinator layer.
 */
object LayeredTimeDomainProbeDefaults {
  const val DEFAULT_SAMPLE_CAPACITY_PER_PROBE: Int = 512
  const val DEFAULT_MIN_SAMPLE_INTERVAL_SECONDS: Double = 0.0
  const val DEFAULT_MAX_PENDING_EVENTS: Int = 64
}

/**
 * Validation helper reusing Stage 7B validation results and delegating spatial coordinate
 * bounds and staggered-grid classification strictly to Stage 7C.
 */
object LayeredTimeDomainProbeValidator {

  fun validateCapacityAndInterval(
    sampleCapacityPerProbe: Int,
    minSampleIntervalSeconds: Double,
  ): LayeredTimeDomainValidationResult<Pair<Int, Double>> {
    val issues = mutableListOf<LayeredTimeDomainValidationIssue>()
    if (sampleCapacityPerProbe < 1) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "sampleCapacityPerProbe",
          message = "Sample capacity per probe must be >= 1 (got $sampleCapacityPerProbe).",
        ),
      )
    }
    if (!minSampleIntervalSeconds.isFinite() || minSampleIntervalSeconds < 0.0) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "minSampleIntervalSeconds",
          message = "Minimum sample interval must be finite and >= 0 s (got $minSampleIntervalSeconds).",
        ),
      )
    }
    return if (issues.isEmpty()) {
      LayeredTimeDomainValidationResult.Valid(sampleCapacityPerProbe to minSampleIntervalSeconds)
    } else {
      LayeredTimeDomainValidationResult.Invalid(issues)
    }
  }

  fun validateMinSampleInterval(
    intervalSeconds: Double,
  ): LayeredTimeDomainValidationResult<Double> {
    if (!intervalSeconds.isFinite() || intervalSeconds < 0.0) {
      return LayeredTimeDomainValidationResult.invalid(
        field = "minSampleIntervalSeconds",
        message = "Minimum sample interval must be finite and >= 0 s (got $intervalSeconds).",
      )
    }
    return LayeredTimeDomainValidationResult.Valid(intervalSeconds)
  }

  fun validateProbeDraft(
    id: String,
    label: String,
    positionMeters: Double,
    enabled: Boolean = true,
  ): LayeredTimeDomainValidationResult<AcousticProbeConfig> {
    val issues = mutableListOf<LayeredTimeDomainValidationIssue>()
    if (id.isBlank()) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "probe.id",
          message = "Probe id must not be blank.",
        ),
      )
    }
    if (label.isBlank()) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "probe.label",
          message = "Probe label must not be blank.",
        ),
      )
    }
    if (!positionMeters.isFinite()) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "probe.positionMeters",
          message = "Probe position must be a finite number in meters (got $positionMeters).",
        ),
      )
    }
    return if (issues.isEmpty()) {
      LayeredTimeDomainValidationResult.Valid(
        AcousticProbeConfig(
          id = id,
          label = label,
          positionMeters = positionMeters,
          enabled = enabled,
        ),
      )
    } else {
      LayeredTimeDomainValidationResult.Invalid(issues)
    }
  }

  internal fun hasSameCommittedParameters(
    first: LayeredRelaxationDuctParameters,
    second: LayeredRelaxationDuctParameters,
  ): Boolean =
    first.cellCount == second.cellCount &&
      first.faceCount == second.faceCount &&
      first.crossSectionAreaM2 == second.crossSectionAreaM2 &&
      first.boundaryConditions == second.boundaryConditions &&
      first.leftRadiationImpedancePaSPerM == second.leftRadiationImpedancePaSPerM &&
      first.rightRadiationImpedancePaSPerM == second.rightRadiationImpedancePaSPerM &&
      first.regions == second.regions &&
      first.interfaces == second.interfaces
}
