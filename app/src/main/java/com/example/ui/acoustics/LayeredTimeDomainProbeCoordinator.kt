package com.example.ui.acoustics

import com.example.physics.acoustics.AcousticProbeAnalysis
import com.example.physics.acoustics.AcousticProbeAnalysisResult
import com.example.physics.acoustics.AcousticProbeConfig
import com.example.physics.acoustics.AcousticProbeInterpolator
import com.example.physics.acoustics.AcousticProbeLocation
import com.example.physics.acoustics.AcousticProbeRecorder
import com.example.physics.acoustics.AcousticProbeTrace
import com.example.physics.acoustics.AcousticRecordResult
import com.example.physics.acoustics.AcousticRecordStatus
import com.example.physics.acoustics.AcousticRecorderState
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationSnapshot
import com.example.physics.acoustics.ResolvedAcousticProbeGeometry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thread-safe pure-Kotlin coordinator owning a single Stage 7C [AcousticProbeRecorder] for the
 * currently committed Stage 7A [LayeredRelaxationDuctParameters] domain.
 *
 * **Synchronization contract:**
 * - Every access to [recorder], cached traces/statistics, unresolved probe definitions, and state
 *   publication is serialized by the dedicated [recorderLock].
 * - This coordinator holds no reference to `LayeredTimeDomainController`, `EngineSlot`, or any
 *   `LayeredRelaxationWaveEngine`, so [recorderLock] can never nest inside the controller's
 *   `stateLock` or `EngineSlot.mutex`.
 * - No Compose, Android, lifecycle, or background frame loop dependencies.
 *
 * **Geometry & lifecycle semantics:**
 * - [AcousticProbeRecorder] has no `rebindGeometry` API; on committed geometry/parameter changes
 *   via [replaceParameters], a brand-new recorder is constructed with empty traces and `STOPPED`
 *   state (never auto-resuming). Probes remaining valid are preserved verbatim; probes falling
 *   outside the new domain are retained as unresolved/disabled entries with explicit warnings.
 * - [onSimulationReset] clears samples, watermarks, and stale cached traces/statistics while
 *   preserving valid probe configurations and never starting/resuming recording.
 * - [onVisibilityLost] pauses active recording without auto-resuming.
 *
 * **Export caching:**
 * - Immutable [AcousticProbeTrace] and [AcousticProbeAnalysisResult] objects are cached per bound
 *   probe and re-exported only when sample counts, overwrite counters, geometry generation, or
 *   probe configuration actually change.
 */
class LayeredTimeDomainProbeCoordinator(
  initialParameters: LayeredRelaxationDuctParameters,
  val sampleCapacityPerProbe: Int = LayeredTimeDomainProbeDefaults.DEFAULT_SAMPLE_CAPACITY_PER_PROBE,
  initialMinSampleIntervalSeconds: Double = LayeredTimeDomainProbeDefaults.DEFAULT_MIN_SAMPLE_INTERVAL_SECONDS,
  initialProbes: List<AcousticProbeConfig> = emptyList(),
) {
  private data class UnresolvedProbeRecord(
    val config: AcousticProbeConfig,
    val status: LayeredTimeDomainProbeResolutionStatus,
    val warningMessage: String,
  )

  private data class CachedProbeData(
    val config: AcousticProbeConfig,
    val location: AcousticProbeLocation?,
    val geometryGeneration: Long,
    val sampleCount: Int,
    val totalRecordedCount: Long,
    val overwrittenCount: Long,
    val trace: AcousticProbeTrace,
    val analysisResult: AcousticProbeAnalysisResult,
    val hasCompletedAnalysis: Boolean = true,
  )

  internal data class PendingAnalysisExport(
    val probeId: String,
    val config: AcousticProbeConfig,
    val location: AcousticProbeLocation?,
    val sampleCount: Int,
    val totalRecordedCount: Long,
    val overwrittenCount: Long,
    val trace: AcousticProbeTrace,
  )

  internal data class AnalysisBatch(
    val epoch: Long,
    val geometryGeneration: Long,
    val revision: Long,
    val attemptToken: Long,
    val exports: List<PendingAnalysisExport>,
  )

  internal data class AnalysisBatchResult(
    val epoch: Long,
    val geometryGeneration: Long,
    val revision: Long,
    val attemptToken: Long,
    val entries: List<Pair<PendingAnalysisExport, AcousticProbeAnalysisResult>>,
  )

  internal sealed interface DeferredRecordOutcome {
    data class Processed(val result: AcousticRecordResult) : DeferredRecordOutcome
    data object Superseded : DeferredRecordOutcome
    data object Disposed : DeferredRecordOutcome
  }

  private sealed interface GeometryCheckOutcome {
    data class Valid(val resolved: ResolvedAcousticProbeGeometry) : GeometryCheckOutcome
    data class Invalid(
      val status: LayeredTimeDomainProbeResolutionStatus,
      val message: String,
    ) : GeometryCheckOutcome
  }

  private val recorderLock = Any()

  private var boundParameters: LayeredRelaxationDuctParameters
  private var recorder: AcousticProbeRecorder
  private var geometryGeneration: Long = 1L
  private var analysisEpoch: Long = 1L
  private var minSampleIntervalSeconds: Double = initialMinSampleIntervalSeconds
  private var selectedProbeId: String? = null

  private val orderedProbeIds = ArrayList<String>()
  private val unresolvedProbes = LinkedHashMap<String, UnresolvedProbeRecord>()
  private val reboundDisabledProbeIds = HashSet<String>()
  private val cachedByProbeId = HashMap<String, CachedProbeData>()
  private val dirtyProbeIds = LinkedHashSet<String>()

  private var lastRecordStatus: AcousticRecordStatus? = null
  private var lastRecordMessage: String? = null
  private var lastErrorMessage: String? = null
  private var lastValidationIssues: List<LayeredTimeDomainValidationIssue> = emptyList()
  private var exportCount: Long = 0L

  private var disposed: Boolean = false
  private var workerState: LayeredTimeDomainProbeWorkerState = LayeredTimeDomainProbeWorkerState.IDLE
  private var analysisFreshness: LayeredTimeDomainProbeAnalysisFreshness =
    LayeredTimeDomainProbeAnalysisFreshness.EMPTY
  private var pendingEventCount: Int = 0
  private var maxPendingEventCount: Int = LayeredTimeDomainProbeDefaults.DEFAULT_MAX_PENDING_EVENTS
  private var maxObservedPendingEventCount: Int = 0
  private var capturedSampleEventCount: Long = 0L
  private var processedSampleEventCount: Long = 0L
  private var recordedSampleEventCount: Long = 0L
  private var skippedSampleEventCount: Long = 0L
  private var rejectedSampleEventCount: Long = 0L
  private var interruptedSampleCount: Long = 0L
  private var supersededEventCount: Long = 0L
  private var analysisRunCount: Long = 0L
  private var requestedAnalysisRevision: Long = 0L
  private var completedAnalysisRevision: Long = 0L
  private var activeAttemptToken: Long = 0L
  private var isRetryingAnalysis: Boolean = false
  private var retryAttemptCount: Long = 0L
  private var overloaded: Boolean = false
  private var overloadMessage: String? = null
  private var workerErrorMessage: String? = null
  private var analysisFlushHook: (() -> Unit)? = null
  private var clearSamplesHook: (() -> Unit)? = null
  private var traceExporter: ((probeId: String, defaultExport: () -> AcousticProbeTrace) -> AcousticProbeTrace)? = null

  private val _uiState: MutableStateFlow<LayeredTimeDomainProbeUiState>
  val uiState: StateFlow<LayeredTimeDomainProbeUiState>

  init {
    require(sampleCapacityPerProbe >= 1) {
      "sampleCapacityPerProbe must be >= 1, got $sampleCapacityPerProbe"
    }
    require(initialMinSampleIntervalSeconds.isFinite() && initialMinSampleIntervalSeconds >= 0.0) {
      "initialMinSampleIntervalSeconds must be finite and >= 0, got $initialMinSampleIntervalSeconds"
    }
    val seenIds = HashSet<String>(initialProbes.size)
    for (probe in initialProbes) {
      require(seenIds.add(probe.id)) { "duplicate probe id '${probe.id}'" }
    }

    boundParameters = initialParameters
    val validInitial = ArrayList<AcousticProbeConfig>(initialProbes.size)
    for (probe in initialProbes) {
      orderedProbeIds.add(probe.id)
      when (val check = validateAgainstParameters(probe, initialParameters)) {
        is GeometryCheckOutcome.Valid -> validInitial.add(probe)
        is GeometryCheckOutcome.Invalid -> {
          unresolvedProbes[probe.id] = UnresolvedProbeRecord(
            config = probe.copy(enabled = false),
            status = check.status,
            warningMessage = check.message,
          )
        }
      }
    }

    recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = sampleCapacityPerProbe,
      initialMinSampleIntervalSeconds = initialMinSampleIntervalSeconds,
      initialProbes = validInitial,
      parameters = initialParameters,
    )
    selectedProbeId = orderedProbeIds.firstOrNull()
    refreshCachesLocked()
    _uiState = MutableStateFlow(buildUiStateLocked())
    uiState = _uiState.asStateFlow()
  }

  /**
   * Adds a new probe after checking unique ID and authoritative Stage 7C domain bounds.
   * Preserves all existing recorded traces and counters without triggering extra exports.
   */
  fun addProbe(config: AcousticProbeConfig): LayeredTimeDomainValidationResult<AcousticProbeConfig> =
    synchronized(recorderLock) {
      if (disposed) {
        return@synchronized LayeredTimeDomainValidationResult.Invalid(
          listOf(LayeredTimeDomainValidationIssue(field = "coordinator", message = "Probe coordinator is disposed.")),
        )
      }
      if (orderedProbeIds.contains(config.id)) {
        val issue = LayeredTimeDomainValidationIssue(
          field = "probe.id",
          message = "A probe with id '${config.id}' already exists.",
        )
        recordValidationErrorLocked(listOf(issue))
        return@synchronized LayeredTimeDomainValidationResult.Invalid(listOf(issue))
      }

      when (val check = validateAgainstParameters(config, boundParameters)) {
        is GeometryCheckOutcome.Invalid -> {
          val issue = LayeredTimeDomainValidationIssue(
            field = "probe.positionMeters",
            message = check.message,
          )
          recordValidationErrorLocked(listOf(issue))
          LayeredTimeDomainValidationResult.Invalid(listOf(issue))
        }
        is GeometryCheckOutcome.Valid -> {
          try {
            recorder.addProbe(config)
          } catch (e: IllegalArgumentException) {
            val issue = LayeredTimeDomainValidationIssue(
              field = "probe",
              message = e.message ?: "Failed to add probe '${config.id}'.",
            )
            recordValidationErrorLocked(listOf(issue))
            return@synchronized LayeredTimeDomainValidationResult.Invalid(listOf(issue))
          }
          orderedProbeIds.add(config.id)
          if (selectedProbeId == null) {
            selectedProbeId = config.id
          }
          clearErrorLocked()
          refreshCachesLocked(targetProbeIds = setOf(config.id))
          publishStateLocked()
          LayeredTimeDomainValidationResult.Valid(config)
        }
      }
    }

  /**
   * Removes either a bound or unresolved probe cleanly without disturbing remaining probes' traces.
   */
  fun removeProbe(probeId: String): Boolean = synchronized(recorderLock) {
    if (disposed) return@synchronized false
    if (!orderedProbeIds.contains(probeId)) {
      val issue = LayeredTimeDomainValidationIssue(
        field = "probe.id",
        message = "Probe id '$probeId' not found.",
      )
      recordValidationErrorLocked(listOf(issue))
      return@synchronized false
    }

    val wasUnresolved = unresolvedProbes.remove(probeId) != null
    if (!wasUnresolved) {
      recorder.removeProbe(probeId)
    }
    orderedProbeIds.remove(probeId)
    reboundDisabledProbeIds.remove(probeId)
    cachedByProbeId.remove(probeId)
    dirtyProbeIds.remove(probeId)
    if (selectedProbeId == probeId) {
      selectedProbeId = orderedProbeIds.firstOrNull()
    }
    clearErrorLocked()
    publishStateLocked()
    true
  }

  /**
   * Replaces an existing probe's label, position, and/or enabled flag.
   *
   * - If a bound probe moves, only that probe's ring buffer is cleared by Stage 7C so samples
   *   from different positions are never mixed.
   * - If an unresolved probe is moved back inside the active domain, it is promoted cleanly into
   *   the active recorder with an empty trace.
   * - Invalid positions are rejected without corrupting existing probe state or recorded data.
   */
  fun replaceProbe(newConfig: AcousticProbeConfig): LayeredTimeDomainValidationResult<AcousticProbeConfig> =
    synchronized(recorderLock) {
      if (disposed) {
        return@synchronized LayeredTimeDomainValidationResult.Invalid(
          listOf(LayeredTimeDomainValidationIssue(field = "coordinator", message = "Probe coordinator is disposed.")),
        )
      }
      if (!orderedProbeIds.contains(newConfig.id)) {
        val issue = LayeredTimeDomainValidationIssue(
          field = "probe.id",
          message = "Probe id '${newConfig.id}' not found.",
        )
        recordValidationErrorLocked(listOf(issue))
        return@synchronized LayeredTimeDomainValidationResult.Invalid(listOf(issue))
      }

      when (val check = validateAgainstParameters(newConfig, boundParameters)) {
        is GeometryCheckOutcome.Invalid -> {
          val issue = LayeredTimeDomainValidationIssue(
            field = "probe.positionMeters",
            message = check.message,
          )
          recordValidationErrorLocked(listOf(issue))
          LayeredTimeDomainValidationResult.Invalid(listOf(issue))
        }
        is GeometryCheckOutcome.Valid -> {
          val wasUnresolved = unresolvedProbes.containsKey(newConfig.id)
          try {
            if (wasUnresolved) {
              recorder.addProbe(newConfig)
              unresolvedProbes.remove(newConfig.id)
            } else {
              recorder.replaceProbe(newConfig)
            }
          } catch (e: IllegalArgumentException) {
            val issue = LayeredTimeDomainValidationIssue(
              field = "probe",
              message = e.message ?: "Failed to replace probe '${newConfig.id}'.",
            )
            recordValidationErrorLocked(listOf(issue))
            return@synchronized LayeredTimeDomainValidationResult.Invalid(listOf(issue))
          }

          clearErrorLocked()
          reboundDisabledProbeIds.remove(newConfig.id)
          dirtyProbeIds.remove(newConfig.id)
          refreshCachesLocked(targetProbeIds = setOf(newConfig.id))
          publishStateLocked()
          LayeredTimeDomainValidationResult.Valid(newConfig)
        }
      }
    }

  /** Moves an existing probe to [positionMeters], preserving its ID, label, and enabled flag. */
  fun moveProbe(
    probeId: String,
    positionMeters: Double,
  ): LayeredTimeDomainValidationResult<AcousticProbeConfig> = synchronized(recorderLock) {
    if (disposed) {
      return@synchronized LayeredTimeDomainValidationResult.Invalid(
        listOf(LayeredTimeDomainValidationIssue(field = "coordinator", message = "Probe coordinator is disposed.")),
      )
    }
    val existing = findConfigLocked(probeId)
      ?: run {
        val issue = LayeredTimeDomainValidationIssue(
          field = "probe.id",
          message = "Probe id '$probeId' not found.",
        )
        recordValidationErrorLocked(listOf(issue))
        return@synchronized LayeredTimeDomainValidationResult.Invalid(listOf(issue))
      }
    if (!positionMeters.isFinite()) {
      val issue = LayeredTimeDomainValidationIssue(
        field = "probe.positionMeters",
        message = "Probe '$probeId' positionMeters must be finite, got $positionMeters.",
      )
      recordValidationErrorLocked(listOf(issue))
      return@synchronized LayeredTimeDomainValidationResult.Invalid(listOf(issue))
    }
    replaceProbe(existing.copy(positionMeters = positionMeters))
  }

  /**
   * Enables or disables an existing bound probe while preserving recorded samples.
   * Unresolved probes cannot be enabled until moved inside the active domain.
   */
  fun setProbeEnabled(
    probeId: String,
    enabled: Boolean,
  ): LayeredTimeDomainValidationResult<AcousticProbeConfig> = synchronized(recorderLock) {
    if (disposed) {
      return@synchronized LayeredTimeDomainValidationResult.Invalid(
        listOf(LayeredTimeDomainValidationIssue(field = "coordinator", message = "Probe coordinator is disposed.")),
      )
    }
    if (!orderedProbeIds.contains(probeId)) {
      val issue = LayeredTimeDomainValidationIssue(
        field = "probe.id",
        message = "Probe id '$probeId' not found.",
      )
      recordValidationErrorLocked(listOf(issue))
      return@synchronized LayeredTimeDomainValidationResult.Invalid(listOf(issue))
    }

    val unresolved = unresolvedProbes[probeId]
    if (unresolved != null) {
      if (enabled) {
        val issue = LayeredTimeDomainValidationIssue(
          field = "probe.enabled",
          message = "Probe '$probeId' is outside the active domain and must be repositioned before enabling.",
        )
        recordValidationErrorLocked(listOf(issue))
        return@synchronized LayeredTimeDomainValidationResult.Invalid(listOf(issue))
      }
      return@synchronized LayeredTimeDomainValidationResult.Valid(unresolved.config)
    }

    recorder.setProbeEnabled(probeId, enabled)
    if (enabled) {
      reboundDisabledProbeIds.remove(probeId)
    }
    val updated = findConfigLocked(probeId)!!
    clearErrorLocked()
    refreshCachesLocked(targetProbeIds = setOf(probeId))
    publishStateLocked()
    LayeredTimeDomainValidationResult.Valid(updated)
  }

  /** Selects a probe for inspection without touching recorder state or triggering exports. */
  fun selectProbe(probeId: String?): Boolean = synchronized(recorderLock) {
    if (disposed) return@synchronized false
    if (probeId != null && !orderedProbeIds.contains(probeId)) {
      val issue = LayeredTimeDomainValidationIssue(
        field = "selectedProbeId",
        message = "Probe id '$probeId' not found.",
      )
      recordValidationErrorLocked(listOf(issue))
      return@synchronized false
    }
    if (selectedProbeId == probeId && lastErrorMessage == null && lastValidationIssues.isEmpty()) {
      return@synchronized true
    }
    selectedProbeId = probeId
    clearErrorLocked()
    publishStateLocked()
    true
  }

  /** Updates minimum simulation-time interval between recorded samples (`0.0` records every snapshot). */
  fun setMinSampleInterval(intervalSeconds: Double): LayeredTimeDomainValidationResult<Double> =
    synchronized(recorderLock) {
      if (disposed) {
        return@synchronized LayeredTimeDomainValidationResult.Invalid(
          listOf(LayeredTimeDomainValidationIssue(field = "coordinator", message = "Probe coordinator is disposed.")),
        )
      }
      val result = LayeredTimeDomainProbeValidator.validateMinSampleInterval(intervalSeconds)
      when (result) {
        is LayeredTimeDomainValidationResult.Invalid -> {
          recordValidationErrorLocked(result.issues)
          result
        }
        is LayeredTimeDomainValidationResult.Valid -> {
          minSampleIntervalSeconds = result.value
          recorder.setMinSampleInterval(result.value)
          clearErrorLocked()
          publishStateLocked()
          result
        }
      }
    }

  /** Starts recording from the current simulation snapshot stream (no export performed). */
  fun startRecording() {
    synchronized(recorderLock) {
      if (disposed) return
      recorder.start()
      clearRecoveryFlagsLocked()
      clearErrorLocked()
      publishStateLocked()
    }
  }

  /** Pauses active recording while preserving samples and timestamp watermarks. */
  fun pauseRecording() {
    val flushHook: (() -> Unit)?
    synchronized(recorderLock) {
      if (disposed) return
      recorder.pause()
      clearErrorLocked()
      publishStateLocked()
      flushHook = if (dirtyProbeIds.isNotEmpty() && !isRetryingAnalysis) analysisFlushHook else null
    }
    flushHook?.invoke()
  }

  /** Resumes recording from `PAUSED` or `STOPPED` state without inventing missed samples. */
  fun resumeRecording() {
    synchronized(recorderLock) {
      if (disposed) return
      recorder.resume()
      clearRecoveryFlagsLocked()
      clearErrorLocked()
      publishStateLocked()
    }
  }

  /** Stops recording while preserving captured samples and cached analysis. */
  fun stopRecording() {
    val flushHook: (() -> Unit)?
    synchronized(recorderLock) {
      if (disposed) return
      recorder.stop()
      clearErrorLocked()
      publishStateLocked()
      flushHook = if (dirtyProbeIds.isNotEmpty() && !isRetryingAnalysis) analysisFlushHook else null
    }
    flushHook?.invoke()
  }

  /**
   * Explicitly retries asynchronous statistical analysis for restored dirty/stale bound probes.
   *
   * - Safe to invoke when recording is `STOPPED` or `PAUSED` and the simulation is idle.
   * - Never automatically starts or resumes recording, never fabricates samples, and never alters
   *   simulation time or existing trace history.
   * - Duplicate requests while a retry or worker pass is active, or when no dirty probes remain,
   *   are rejected deterministically and return `false`.
   *
   * @return `true` if a bounded retry analysis run was scheduled, `false` otherwise.
   */
  fun retryAnalysis(): Boolean {
    val flushHook: () -> Unit
    synchronized(recorderLock) {
      if (disposed ||
        isRetryingAnalysis ||
        workerState == LayeredTimeDomainProbeWorkerState.PROCESSING ||
        workerState == LayeredTimeDomainProbeWorkerState.SHUTDOWN ||
        dirtyProbeIds.isEmpty()
      ) {
        return false
      }
      val eligible = workerState == LayeredTimeDomainProbeWorkerState.FAILED ||
        analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE
      if (!eligible) {
        return false
      }
      flushHook = analysisFlushHook ?: return false
      isRetryingAnalysis = true
      retryAttemptCount += 1L
      activeAttemptToken += 1L
      workerErrorMessage = null
      workerState = LayeredTimeDomainProbeWorkerState.PROCESSING
      analysisFreshness = LayeredTimeDomainProbeAnalysisFreshness.STALE
      publishStateLocked()
    }
    flushHook.invoke()
    return true
  }

  /**
   * Handles explicit simulation-reset notification:
   * - Clears all recorded samples, overwrite counters, and timestamp watermarks.
   * - Preserves valid probe configurations and unresolved probe definitions.
   * - Clears stale cached traces and statistics.
   * - Pauses/never auto-starts or auto-resumes recording.
   */
  fun onSimulationReset() {
    val hook = synchronized(recorderLock) {
      if (disposed) return
      clearSamplesHook
    }
    if (hook != null) {
      hook.invoke()
      return
    }
    synchronized(recorderLock) {
      if (disposed) return
      resetLocked(exportEmptyCaches = true)
      publishStateLocked()
    }
  }

  /**
   * Handles explicit visibility/lifecycle loss: pauses active recording without discarding samples
   * and without automatically resuming when visibility returns.
   */
  fun onVisibilityLost() {
    val flushHook: (() -> Unit)?
    synchronized(recorderLock) {
      if (disposed) return
      if (recorder.state == AcousticRecorderState.RECORDING) {
        recorder.pause()
        publishStateLocked()
        flushHook = if (dirtyProbeIds.isNotEmpty() && !isRetryingAnalysis) analysisFlushHook else null
      } else {
        flushHook = null
      }
    }
    flushHook?.invoke()
  }

  /**
   * Replaces the committed Stage 7A geometry/parameters by constructing a brand-new
   * [AcousticProbeRecorder] with empty traces and `STOPPED` state (never auto-resuming).
   *
   * - Existing probes whose coordinates remain valid under Stage 7C are preserved verbatim.
   * - Probes falling outside the new domain are NOT passed to the recorder constructor and are
   *   retained as unresolved/disabled entries with explicit warnings.
   * - If [newParameters] is structurally identical to the currently bound parameters, no rebuild
   *   occurs and `false` is returned.
   *
   * @return `true` if a new recorder was constructed for changed parameters, `false` if unchanged.
   */
  fun replaceParameters(newParameters: LayeredRelaxationDuctParameters): Boolean =
    synchronized(recorderLock) {
      if (disposed) return@synchronized false
      val rebuilt = replaceParametersLocked(newParameters, exportEmptyCaches = true)
      if (rebuilt) {
        publishStateLocked()
      }
      rebuilt
    }

  /**
   * Configures bounded-queue metadata and an optional flush hook for the owning session worker.
   */
  internal fun configurePipeline(
    maxPendingEvents: Int,
    flushHook: (() -> Unit)?,
    clearHook: (() -> Unit)? = null,
  ) {
    synchronized(recorderLock) {
      maxPendingEventCount = maxPendingEvents.coerceAtLeast(1)
      analysisFlushHook = flushHook
      clearSamplesHook = clearHook
      publishStateLocked()
    }
  }

  /**
   * Configures an optional internal export wrapper for deterministic fault-injection tests.
   * Passing `null` restores direct calls to `recorder.exportTrace(probeId)`.
   */
  internal fun setTraceExporter(
    exporter: ((probeId: String, defaultExport: () -> AcousticProbeTrace) -> AcousticProbeTrace)?,
  ) {
    synchronized(recorderLock) {
      traceExporter = exporter
    }
  }

  /**
   * O(1) admission check executed on the simulation-completing thread before enqueueing a sample.
   */
  internal fun isReadyToEnqueueSample(): Boolean = synchronized(recorderLock) {
    if (disposed || recorder.state != AcousticRecorderState.RECORDING) {
      return@synchronized false
    }
    val boundConfigs = recorder.probeConfigs()
    boundConfigs.any { it.enabled && !unresolvedProbes.containsKey(it.id) }
  }

  /** Current coordinator epoch incremented on every reset or committed geometry replacement. */
  internal val currentAnalysisEpoch: Long
    get() = synchronized(recorderLock) { analysisEpoch }

  /** Current geometry generation identifier. */
  internal val currentGeometryGeneration: Long
    get() = synchronized(recorderLock) { geometryGeneration }

  /** True when at least one bound probe has un-analyzed sample updates. */
  internal val hasDirtyProbes: Boolean
    get() = synchronized(recorderLock) { dirtyProbeIds.isNotEmpty() }

  /**
   * Lightweight session fence for `RESET` — clears samples/watermarks/caches and invalidates
   * in-flight async worker results without calling `exportTrace` or `AcousticProbeAnalysis.analyze`.
   */
  internal fun onSessionResetFence() {
    synchronized(recorderLock) {
      if (disposed) return
      resetLocked(exportEmptyCaches = false)
      publishStateLocked()
    }
  }

  /**
   * Commits an authoritative session Clear after the owning session has fenced its bounded queue
   * under `sessionLock -> queueLock -> recorderLock`.
   */
  internal fun performSessionClear(supersededCount: Long?) {
    synchronized(recorderLock) {
      if (disposed) return
      pendingEventCount = 0
      if (supersededCount != null && supersededCount > supersededEventCount) {
        supersededEventCount = supersededCount
      }
      resetLocked(exportEmptyCaches = true)
      publishStateLocked()
    }
  }

  /**
   * Lightweight session fence for `CONFIGURATION_APPLIED` — swaps the recorder for changed
   * parameters (or resets on initial-state-only change) without executing `exportTrace` or
   * `AcousticProbeAnalysis.analyze` on the simulation-completing thread.
   */
  internal fun applySessionParametersFence(
    newParameters: LayeredRelaxationDuctParameters,
    resetIfUnchanged: Boolean,
  ): Boolean = synchronized(recorderLock) {
    if (disposed) return@synchronized false
    val rebuilt = replaceParametersLocked(newParameters, exportEmptyCaches = false)
    if (rebuilt) {
      publishStateLocked()
    } else if (resetIfUnchanged) {
      resetLocked(exportEmptyCaches = false)
      publishStateLocked()
    }
    rebuilt
  }

  /**
   * Records a single immutable snapshot inside [recorderLock] WITHOUT running `exportTrace` or
   * `AcousticProbeAnalysis.analyze`. Marks modified bound probes dirty for deferred async analysis.
   */
  internal fun recordSnapshotDeferredAnalysis(
    snapshot: LayeredRelaxationSnapshot,
    expectedEpoch: Long,
    expectedGeometryGeneration: Long,
  ): AcousticRecordResult? =
    (recordSnapshotForWorker(snapshot, expectedEpoch, expectedGeometryGeneration) as? DeferredRecordOutcome.Processed)?.result

  /**
   * Worker-facing variant of [recordSnapshotDeferredAnalysis] that distinguishes epoch/geometry
   * supersession from session disposal so in-flight popped items are counted cleanly as superseded
   * without double-counting shutdown drops.
   */
  internal fun recordSnapshotForWorker(
    snapshot: LayeredRelaxationSnapshot,
    expectedEpoch: Long,
    expectedGeometryGeneration: Long,
  ): DeferredRecordOutcome = synchronized(recorderLock) {
    if (disposed) {
      return@synchronized DeferredRecordOutcome.Disposed
    }
    if (expectedEpoch != analysisEpoch || expectedGeometryGeneration != geometryGeneration) {
      return@synchronized DeferredRecordOutcome.Superseded
    }
    val result = recorder.record(snapshot)
    val statusChanged = lastRecordStatus != result.status || lastRecordMessage != result.message
    lastRecordStatus = result.status
    lastRecordMessage = result.message

    if (result.status == AcousticRecordStatus.RECORDED) {
      clearErrorLocked()
      val boundConfigs = recorder.probeConfigs()
      var anyDirty = false
      for (cfg in boundConfigs) {
        if (unresolvedProbes.containsKey(cfg.id)) continue
        val sampleCount = recorder.sampleCount(cfg.id)
        val totalRecorded = recorder.totalRecordedCount(cfg.id)
        val overwritten = recorder.overwrittenCount(cfg.id)
        val existing = cachedByProbeId[cfg.id]
        if (existing == null ||
          existing.geometryGeneration != geometryGeneration ||
          existing.sampleCount != sampleCount ||
          existing.totalRecordedCount != totalRecorded ||
          existing.overwrittenCount != overwritten ||
          existing.config != cfg
        ) {
          dirtyProbeIds.add(cfg.id)
          anyDirty = true
        }
      }
      if (anyDirty) {
        requestedAnalysisRevision += 1L
        analysisFreshness = LayeredTimeDomainProbeAnalysisFreshness.STALE
      }
      recordedSampleEventCount += 1L
      processedSampleEventCount += 1L
      // Keep publication lightweight during bursts; full trace/stat payload publishes on batch commit.
      if (statusChanged || anyDirty) {
        publishStateLocked()
      }
    } else {
      when (result.status) {
        AcousticRecordStatus.IGNORED_NOT_RECORDING -> {
          // A queued snapshot accepted while RECORDING was interrupted by PAUSE/STOP/OVERLOAD/FAILURE.
          interruptedSampleCount += 1L
        }
        AcousticRecordStatus.SKIPPED_MIN_INTERVAL,
        AcousticRecordStatus.IGNORED_NO_ACTIVE_PROBES,
        -> {
          skippedSampleEventCount += 1L
        }
        AcousticRecordStatus.REJECTED_STALE_TIMESTAMP,
        AcousticRecordStatus.REJECTED_NON_MONOTONIC_TIMESTAMP,
        AcousticRecordStatus.REJECTED_INVALID_INPUT,
        AcousticRecordStatus.REJECTED_NON_FINITE_MEASUREMENT,
        -> {
          rejectedSampleEventCount += 1L
        }
        AcousticRecordStatus.RECORDED -> Unit
      }
      processedSampleEventCount += 1L
      publishStateLocked()
    }
    DeferredRecordOutcome.Processed(result)
  }

  /**
   * Exports immutable [AcousticProbeTrace] snapshots ONLY for dirty bound probes whose counters
   * changed since the last export. Performs zero statistical analysis while holding [recorderLock].
   *
   * Exception-safe: `dirtyProbeIds`, `cachedByProbeId`, `activeAttemptToken`, and freshness are
   * mutated only after every required `exportTrace` call completes, so a mid-batch export failure
   * never loses dirty probe IDs, retry eligibility, or previously cached probe state.
   */
  internal fun exportDirtyTracesForAnalysis(): AnalysisBatch? = synchronized(recorderLock) {
    if (disposed || dirtyProbeIds.isEmpty()) return@synchronized null

    val boundConfigsById = recorder.probeConfigs().associateBy { it.id }
    val toProcess = dirtyProbeIds.toList()
    val exports = ArrayList<PendingAnalysisExport>(toProcess.size)
    val stagedCacheUpdates = ArrayList<Pair<String, CachedProbeData>>(toProcess.size)
    val exporter = traceExporter

    for (id in toProcess) {
      if (unresolvedProbes.containsKey(id)) continue
      val cfg = boundConfigsById[id] ?: continue
      val sampleCount = recorder.sampleCount(id)
      val totalRecorded = recorder.totalRecordedCount(id)
      val overwritten = recorder.overwrittenCount(id)
      val existing = cachedByProbeId[id]
      if (existing != null &&
        existing.hasCompletedAnalysis &&
        existing.geometryGeneration == geometryGeneration &&
        existing.sampleCount == sampleCount &&
        existing.totalRecordedCount == totalRecorded &&
        existing.overwrittenCount == overwritten &&
        existing.config == cfg
      ) {
        continue
      }

      val exported = if (exporter != null) {
        exporter(id) { recorder.exportTrace(id) }
      } else {
        recorder.exportTrace(id)
      }
      exportCount += 1L
      val location = exported.location ?: recorder.probeLocation(id)
      exports.add(
        PendingAnalysisExport(
          probeId = id,
          config = cfg,
          location = location,
          sampleCount = sampleCount,
          totalRecordedCount = totalRecorded,
          overwrittenCount = overwritten,
          trace = exported,
        ),
      )
      // Stage updated trace while keeping prior analysis marked STALE until commit.
      stagedCacheUpdates.add(
        id to CachedProbeData(
          config = cfg,
          location = location,
          geometryGeneration = geometryGeneration,
          sampleCount = sampleCount,
          totalRecordedCount = totalRecorded,
          overwrittenCount = overwritten,
          trace = exported,
          analysisResult = existing?.takeIf { it.geometryGeneration == geometryGeneration }?.analysisResult
            ?: AcousticProbeAnalysisResult.Empty,
          hasCompletedAnalysis = false,
        ),
      )
    }

    // Commit dirty-set removal and staged cache updates only after all required exports succeed.
    dirtyProbeIds.clear()
    for ((id, staged) in stagedCacheUpdates) {
      cachedByProbeId[id] = staged
    }

    if (exports.isEmpty()) {
      isRetryingAnalysis = false
      if (analysisFreshness != LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED) {
        updateFreshnessIfIdleLocked()
      }
      publishStateLocked()
      return@synchronized null
    }
    activeAttemptToken += 1L
    val attemptToken = activeAttemptToken
    analysisFreshness = LayeredTimeDomainProbeAnalysisFreshness.STALE
    if (workerState == LayeredTimeDomainProbeWorkerState.IDLE ||
      workerState == LayeredTimeDomainProbeWorkerState.FAILED
    ) {
      workerState = LayeredTimeDomainProbeWorkerState.PROCESSING
    }
    publishStateLocked()
    AnalysisBatch(
      epoch = analysisEpoch,
      geometryGeneration = geometryGeneration,
      revision = requestedAnalysisRevision,
      attemptToken = attemptToken,
      exports = exports,
    )
  }

  /**
   * Commits statistical analysis computed outside [recorderLock], rejecting any stale epoch,
   * geometry generation, superseded attempt token, removed/unresolved probe, or superseded sample count.
   */
  internal fun commitAnalysisResults(batchResult: AnalysisBatchResult): Boolean =
    synchronized(recorderLock) {
      if (disposed ||
        batchResult.epoch != analysisEpoch ||
        batchResult.geometryGeneration != geometryGeneration ||
        batchResult.attemptToken < activeAttemptToken ||
        batchResult.revision < completedAnalysisRevision
      ) {
        return@synchronized false
      }

      val boundConfigsById = recorder.probeConfigs().associateBy { it.id }
      var committedAny = false
      for ((export, analysis) in batchResult.entries) {
        if (unresolvedProbes.containsKey(export.probeId)) continue
        val currentCfg = boundConfigsById[export.probeId] ?: continue
        if (currentCfg != export.config) continue
        val currentSampleCount = recorder.sampleCount(export.probeId)
        val currentTotal = recorder.totalRecordedCount(export.probeId)
        val currentOverwritten = recorder.overwrittenCount(export.probeId)
        if (currentSampleCount != export.sampleCount ||
          currentTotal != export.totalRecordedCount ||
          currentOverwritten != export.overwrittenCount
        ) {
          continue
        }
        cachedByProbeId[export.probeId] = CachedProbeData(
          config = export.config,
          location = export.location,
          geometryGeneration = batchResult.geometryGeneration,
          sampleCount = export.sampleCount,
          totalRecordedCount = export.totalRecordedCount,
          overwrittenCount = export.overwrittenCount,
          trace = export.trace,
          analysisResult = analysis,
          hasCompletedAnalysis = true,
        )
        analysisRunCount += 1L
        committedAny = true
      }

      if (batchResult.revision > completedAnalysisRevision) {
        completedAnalysisRevision = batchResult.revision
      }
      if (dirtyProbeIds.isEmpty() && batchResult.revision == requestedAnalysisRevision) {
        isRetryingAnalysis = false
        updateFreshnessIfIdleLocked()
      } else if (batchResult.attemptToken == activeAttemptToken && dirtyProbeIds.isEmpty()) {
        isRetryingAnalysis = false
        if (analysisFreshness != LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED) {
          updateFreshnessIfIdleLocked()
        }
      }
      if (committedAny || batchResult.revision == requestedAnalysisRevision) {
        publishStateLocked()
      }
      committedAny
    }

  /** Updates worker pipeline counters and status without altering recorder data or physics state. */
  internal fun updateProcessingTelemetry(
    workerState: LayeredTimeDomainProbeWorkerState? = null,
    pendingCount: Int? = null,
    maxObservedPendingCount: Int? = null,
    capturedCount: Long? = null,
    supersededCount: Long? = null,
    interruptedCount: Long? = null,
    errorMessage: String? = null,
    clearError: Boolean = false,
    clearRetrying: Boolean = false,
  ) {
    synchronized(recorderLock) {
      if (disposed) return
      var changed = false
      if (workerState != null && this.workerState != workerState) {
        this.workerState = workerState
        changed = true
      }
      if (pendingCount != null && this.pendingEventCount != pendingCount) {
        this.pendingEventCount = pendingCount
        if (pendingCount > this.maxObservedPendingEventCount) {
          this.maxObservedPendingEventCount = pendingCount
        }
        changed = true
      }
      if (maxObservedPendingCount != null && maxObservedPendingCount > this.maxObservedPendingEventCount) {
        this.maxObservedPendingEventCount = maxObservedPendingCount
        changed = true
      }
      if (capturedCount != null && this.capturedSampleEventCount != capturedCount) {
        this.capturedSampleEventCount = capturedCount
        changed = true
      }
      if (supersededCount != null && supersededCount > this.supersededEventCount) {
        this.supersededEventCount = supersededCount
        changed = true
      }
      if (interruptedCount != null && interruptedCount > this.interruptedSampleCount) {
        this.interruptedSampleCount = interruptedCount
        changed = true
      }
      if (clearError && this.workerErrorMessage != null) {
        this.workerErrorMessage = null
        changed = true
      } else if (errorMessage != null && this.workerErrorMessage != errorMessage) {
        this.workerErrorMessage = errorMessage
        changed = true
      }
      if (clearRetrying && this.isRetryingAnalysis) {
        this.isRetryingAnalysis = false
        changed = true
      }
      if (changed) {
        publishStateLocked()
      }
    }
  }

  /**
   * Atomically transitions the worker to its parked state (`IDLE` or `OVERLOADED`) when idle.
   * Called under the owning session's `queueLock` (lock order: `queueLock` -> `recorderLock`)
   * so concurrent retry or enqueue calls cannot interleave with parking.
   */
  internal fun parkWorkerIfIdle(
    batchSucceeded: Boolean,
    drainedAny: Boolean,
  ) {
    synchronized(recorderLock) {
      if (disposed) return
      val parkState = if (overloaded) {
        LayeredTimeDomainProbeWorkerState.OVERLOADED
      } else {
        LayeredTimeDomainProbeWorkerState.IDLE
      }
      val recoveredFromFailed = batchSucceeded &&
        workerState == LayeredTimeDomainProbeWorkerState.FAILED &&
        dirtyProbeIds.isEmpty() &&
        !overloaded
      val shouldPark = workerState == LayeredTimeDomainProbeWorkerState.PROCESSING ||
        isRetryingAnalysis ||
        recoveredFromFailed ||
        (!drainedAny && workerState == LayeredTimeDomainProbeWorkerState.IDLE)
      if (!shouldPark) return

      var changed = false
      if (workerState != parkState) {
        workerState = parkState
        changed = true
      }
      if (pendingEventCount != 0) {
        pendingEventCount = 0
        changed = true
      }
      if ((recoveredFromFailed ||
          (batchSucceeded && dirtyProbeIds.isEmpty() && !overloaded) ||
          (isRetryingAnalysis && !overloaded)
        ) && workerErrorMessage != null
      ) {
        workerErrorMessage = null
        changed = true
      }
      if (isRetryingAnalysis) {
        isRetryingAnalysis = false
        changed = true
      }
      if (changed) {
        publishStateLocked()
      }
    }
  }

  /**
   * Explicitly records queue-overload backpressure: preserves all accepted samples, pauses active
   * recording (requiring explicit user Resume), and surfaces a deterministic warning message.
   */
  internal fun interruptForOverload(
    message: String,
    interruptedDelta: Long = 1L,
    pendingCount: Int,
  ) {
    synchronized(recorderLock) {
      if (disposed) return
      overloaded = true
      overloadMessage = message
      if (interruptedDelta > 0L) {
        interruptedSampleCount += interruptedDelta
      }
      pendingEventCount = pendingCount
      if (pendingCount > maxObservedPendingEventCount) {
        maxObservedPendingEventCount = pendingCount
      }
      workerState = LayeredTimeDomainProbeWorkerState.OVERLOADED
      if (recorder.state == AcousticRecorderState.RECORDING) {
        recorder.pause()
      }
      publishStateLocked()
    }
  }

  /**
   * Records an unexpected worker failure cleanly without losing accepted samples or crashing callers.
   * Restores [failedProbeIds] to the dirty set (when still bound in the same epoch/generation) so
   * subsequent recovery flushes recompute missing analysis without requiring new snapshots.
   */
  internal fun markWorkerFailed(
    message: String,
    interruptedDelta: Long = 0L,
    failedBatchEpoch: Long? = null,
    failedBatchGeometryGeneration: Long? = null,
    failedProbeIds: Collection<String> = emptyList(),
  ) {
    synchronized(recorderLock) {
      if (disposed) return
      val staleEpoch = failedBatchEpoch != null &&
        (failedBatchEpoch != analysisEpoch ||
          (failedBatchGeometryGeneration != null && failedBatchGeometryGeneration != geometryGeneration))
      if (interruptedDelta > 0L) {
        interruptedSampleCount += interruptedDelta
      }
      if (staleEpoch && interruptedDelta == 0L) {
        var changed = false
        if (pendingEventCount != 0) {
          pendingEventCount = 0
          changed = true
        }
        if (workerState == LayeredTimeDomainProbeWorkerState.PROCESSING) {
          workerState = if (overloaded) {
            LayeredTimeDomainProbeWorkerState.OVERLOADED
          } else {
            LayeredTimeDomainProbeWorkerState.IDLE
          }
          changed = true
        }
        if (isRetryingAnalysis) {
          isRetryingAnalysis = false
          changed = true
        }
        if (changed) {
          publishStateLocked()
        }
        return
      }
      workerState = LayeredTimeDomainProbeWorkerState.FAILED
      workerErrorMessage = message
      isRetryingAnalysis = false
      activeAttemptToken += 1L
      pendingEventCount = 0
      if (failedBatchEpoch == analysisEpoch &&
        failedBatchGeometryGeneration == geometryGeneration &&
        failedProbeIds.isNotEmpty()
      ) {
        val boundIds = recorder.probeConfigs().mapTo(HashSet()) { it.id }
        var restoredAny = false
        for (id in failedProbeIds) {
          if (id in boundIds && !unresolvedProbes.containsKey(id)) {
            dirtyProbeIds.add(id)
            restoredAny = true
          }
        }
        if (restoredAny) {
          analysisFreshness = LayeredTimeDomainProbeAnalysisFreshness.STALE
        }
      } else if (dirtyProbeIds.isNotEmpty() &&
        analysisFreshness != LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED
      ) {
        analysisFreshness = LayeredTimeDomainProbeAnalysisFreshness.STALE
      }
      if (recorder.state == AcousticRecorderState.RECORDING) {
        recorder.pause()
      }
      publishStateLocked()
    }
  }

  /** Permanently halts further UI state emissions from late worker completions on session disposal. */
  internal fun markDisposed(interruptedOnShutdownDelta: Long = 0L) {
    synchronized(recorderLock) {
      if (disposed) return
      disposed = true
      analysisEpoch += 1L
      activeAttemptToken += 1L
      isRetryingAnalysis = false
      workerState = LayeredTimeDomainProbeWorkerState.SHUTDOWN
      pendingEventCount = 0
      if (interruptedOnShutdownDelta > 0L) {
        interruptedSampleCount += interruptedOnShutdownDelta
      }
      dirtyProbeIds.clear()
      analysisFlushHook = null
      clearSamplesHook = null
      if (recorder.state == AcousticRecorderState.RECORDING) {
        recorder.pause()
      }
      _uiState.value = buildUiStateLocked()
    }
  }

  /**
   * Ingests a single immutable Stage 7A [snapshot] through the active recorder under [recorderLock].
   * Uses simulation timestamps exclusively and updates cached traces/statistics only when samples
   * are actually committed (`AcousticRecordStatus.RECORDED`).
   */
  fun recordSnapshot(snapshot: LayeredRelaxationSnapshot): AcousticRecordResult =
    synchronized(recorderLock) {
      if (disposed) {
        return@synchronized AcousticRecordResult(
          status = AcousticRecordStatus.IGNORED_NOT_RECORDING,
          recordedProbeCount = 0,
          message = "Probe coordinator is disposed.",
        )
      }
      val result = recorder.record(snapshot)
      val statusChanged = lastRecordStatus != result.status || lastRecordMessage != result.message
      lastRecordStatus = result.status
      lastRecordMessage = result.message

      when (result.status) {
        AcousticRecordStatus.RECORDED -> {
          clearErrorLocked()
          refreshCachesLocked()
          publishStateLocked()
        }
        AcousticRecordStatus.IGNORED_NOT_RECORDING,
        AcousticRecordStatus.IGNORED_NO_ACTIVE_PROBES,
        AcousticRecordStatus.SKIPPED_MIN_INTERVAL,
        -> {
          if (statusChanged) {
            publishStateLocked()
          }
        }
        AcousticRecordStatus.REJECTED_STALE_TIMESTAMP,
        AcousticRecordStatus.REJECTED_NON_FINITE_MEASUREMENT,
        AcousticRecordStatus.REJECTED_NON_MONOTONIC_TIMESTAMP,
        AcousticRecordStatus.REJECTED_INVALID_INPUT,
        -> {
          // Preserve cached traces and statistics untouched; surface status/message only.
          if (statusChanged) {
            publishStateLocked()
          }
        }
      }
      result
    }

  /**
   * Returns the immutable trace for [probeId].
   * When the async pipeline is pending, processing, overloaded, failing, recovering, or disposed,
   * returns the matching cached trace or exports raw accepted samples without running synchronous
   * analysis or altering `dirtyProbeIds` / `analysisFreshness` / retry eligibility.
   */
  fun getCachedTrace(probeId: String): AcousticProbeTrace? = synchronized(recorderLock) {
    if (unresolvedProbes.containsKey(probeId) || !orderedProbeIds.contains(probeId)) {
      return@synchronized null
    }
    findMatchingCachedTraceLocked(probeId)?.let { return@synchronized it }
    val prevExports = exportCount
    val trace = if (isAsyncExportBypassLocked(probeId)) {
      exportCount += 1L
      recorder.exportTrace(probeId)
    } else {
      ensureCachedLocked(
        probeId = probeId,
        preserveInvalidatedFreshness = (analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED),
      ).trace
    }
    if (exportCount != prevExports) {
      publishStateLocked()
    }
    trace
  }

  /**
   * Returns immutable traces for all bound probes in registration order without unnecessary exports
   * or synchronous analysis while async work is pending, processing, overloaded, or recovering.
   */
  fun getCachedTraces(): List<AcousticProbeTrace> = synchronized(recorderLock) {
    val prevExports = exportCount
    val preserveInvalidated = analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED
    val list = ArrayList<AcousticProbeTrace>(orderedProbeIds.size)
    for (id in orderedProbeIds) {
      if (unresolvedProbes.containsKey(id)) continue
      val matched = findMatchingCachedTraceLocked(id)
      val trace = if (matched != null) {
        matched
      } else if (isAsyncExportBypassLocked(id)) {
        exportCount += 1L
        recorder.exportTrace(id)
      } else {
        ensureCachedLocked(
          probeId = id,
          preserveInvalidatedFreshness = preserveInvalidated,
        ).trace
      }
      list.add(trace)
    }
    if (exportCount != prevExports) {
      publishStateLocked()
    }
    list
  }

  /**
   * Returns the immutable cached analysis result for [probeId].
   * When async work is pending, processing, overloaded, failing, recovering, or disposed, returns
   * the existing cached result without running synchronous analysis or mutating pipeline state.
   */
  fun getCachedAnalysis(probeId: String): AcousticProbeAnalysisResult = synchronized(recorderLock) {
    if (unresolvedProbes.containsKey(probeId) || !orderedProbeIds.contains(probeId)) {
      return@synchronized AcousticProbeAnalysisResult.Empty
    }
    if (isAsyncExportBypassLocked(probeId)) {
      return@synchronized cachedByProbeId[probeId]
        ?.takeIf { it.geometryGeneration == geometryGeneration }
        ?.analysisResult
        ?: AcousticProbeAnalysisResult.Empty
    }
    val prevExports = exportCount
    val result = ensureCachedLocked(
      probeId = probeId,
      preserveInvalidatedFreshness = (analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED),
    ).analysisResult
    if (exportCount != prevExports) {
      publishStateLocked()
    }
    result
  }

  private fun isAsyncExportBypassLocked(probeId: String): Boolean =
    disposed ||
      dirtyProbeIds.contains(probeId) ||
      isRetryingAnalysis ||
      workerState == LayeredTimeDomainProbeWorkerState.PROCESSING ||
      workerState == LayeredTimeDomainProbeWorkerState.FAILED ||
      workerState == LayeredTimeDomainProbeWorkerState.OVERLOADED

  private fun findMatchingCachedTraceLocked(probeId: String): AcousticProbeTrace? {
    val existing = cachedByProbeId[probeId] ?: return null
    val currentConfig = recorder.probeConfigs().firstOrNull { it.id == probeId } ?: return null
    if (existing.geometryGeneration != geometryGeneration ||
      existing.sampleCount != recorder.sampleCount(probeId) ||
      existing.totalRecordedCount != recorder.totalRecordedCount(probeId) ||
      existing.overwrittenCount != recorder.overwrittenCount(probeId) ||
      existing.config != currentConfig
    ) {
      return null
    }
    return existing.trace
  }

  /** Returns an immutable snapshot of all registered probe configurations (bound + unresolved). */
  fun probeConfigs(): List<AcousticProbeConfig> = synchronized(recorderLock) {
    orderedProbeIds.mapNotNull { findConfigLocked(it) }
  }

  /** Returns resolved spatial location metadata for a bound probe, or `null` if unresolved/missing. */
  fun probeLocation(probeId: String): AcousticProbeLocation? = synchronized(recorderLock) {
    if (unresolvedProbes.containsKey(probeId) || !orderedProbeIds.contains(probeId)) {
      return@synchronized null
    }
    recorder.probeLocation(probeId)
  }

  /** Returns the current recorder lifecycle state. */
  val recorderState: AcousticRecorderState
    get() = synchronized(recorderLock) { recorder.state }

  /** Returns the number of times `AcousticProbeRecorder.exportTrace` has been invoked. */
  val totalExportCount: Long
    get() = synchronized(recorderLock) { exportCount }

  private fun validateAgainstParameters(
    config: AcousticProbeConfig,
    parameters: LayeredRelaxationDuctParameters,
  ): GeometryCheckOutcome {
    val domainMax = parameters.totalComputationalLengthMeters
    return try {
      val resolved = AcousticProbeInterpolator.resolveGeometry(
        config = config,
        cellCenters = parameters.cellCentersCopy(),
        facePositions = parameters.facePositionsCopy(),
        regions = parameters.regions,
        interfaces = parameters.interfaces,
        boundaryConditions = parameters.boundaryConditions,
      )
      GeometryCheckOutcome.Valid(resolved)
    } catch (e: IllegalArgumentException) {
      val outOfDomain = !config.positionMeters.isFinite() ||
        config.positionMeters < 0.0 ||
        config.positionMeters > domainMax
      val status = if (outOfDomain) {
        LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN
      } else {
        LayeredTimeDomainProbeResolutionStatus.INVALID_GEOMETRY
      }
      val msg = e.message ?: "Probe '${config.id}' could not be resolved against active domain [0.0, $domainMax] m."
      GeometryCheckOutcome.Invalid(status = status, message = msg)
    }
  }

  private fun findConfigLocked(probeId: String): AcousticProbeConfig? {
    unresolvedProbes[probeId]?.let { return it.config }
    val boundConfigs = recorder.probeConfigs()
    return boundConfigs.firstOrNull { it.id == probeId }
  }

  private fun resetLocked(exportEmptyCaches: Boolean) {
    val hadSamplesOrAnalysis = cachedByProbeId.values.any { it.sampleCount > 0 } ||
      dirtyProbeIds.isNotEmpty() ||
      analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT ||
      analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE
    recorder.reset()
    if (recorder.state == AcousticRecorderState.RECORDING) {
      recorder.pause()
    }
    analysisEpoch += 1L
    activeAttemptToken += 1L
    isRetryingAnalysis = false
    pendingEventCount = 0
    dirtyProbeIds.clear()
    lastRecordStatus = null
    lastRecordMessage = null
    clearRecoveryFlagsLocked()
    clearErrorLocked()
    cachedByProbeId.clear()
    requestedAnalysisRevision += 1L
    completedAnalysisRevision = requestedAnalysisRevision
    analysisFreshness = if (hadSamplesOrAnalysis) {
      LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED
    } else {
      LayeredTimeDomainProbeAnalysisFreshness.EMPTY
    }
    if (exportEmptyCaches) {
      refreshCachesLocked(preserveInvalidatedFreshness = hadSamplesOrAnalysis)
    }
  }

  private fun replaceParametersLocked(
    newParameters: LayeredRelaxationDuctParameters,
    exportEmptyCaches: Boolean,
  ): Boolean {
    if (LayeredTimeDomainProbeValidator.hasSameCommittedParameters(boundParameters, newParameters)) {
      return false
    }

    val hadSamplesOrAnalysis = cachedByProbeId.values.any { it.sampleCount > 0 } ||
      dirtyProbeIds.isNotEmpty() ||
      analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT ||
      analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE
    val validConfigs = ArrayList<AcousticProbeConfig>(orderedProbeIds.size)
    val nextUnresolved = LinkedHashMap<String, UnresolvedProbeRecord>()
    val nextReboundDisabled = HashSet<String>()

    for (id in orderedProbeIds) {
      val existingConfig = findConfigLocked(id) ?: continue
      val wasUnresolved = unresolvedProbes.containsKey(id)
      when (val check = validateAgainstParameters(existingConfig, newParameters)) {
        is GeometryCheckOutcome.Valid -> {
          // Preserve id, label, position, and enabled flag verbatim for valid probes.
          // Probes returning from OUT_OF_DOMAIN stay disabled (enabled = false) until explicitly enabled.
          validConfigs.add(existingConfig)
          if (wasUnresolved && !existingConfig.enabled) {
            nextReboundDisabled.add(id)
          } else if (!existingConfig.enabled && reboundDisabledProbeIds.contains(id)) {
            nextReboundDisabled.add(id)
          }
        }
        is GeometryCheckOutcome.Invalid -> {
          nextUnresolved[id] = UnresolvedProbeRecord(
            config = existingConfig.copy(enabled = false),
            status = check.status,
            warningMessage = check.message,
          )
        }
      }
    }

    val nextRecorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = sampleCapacityPerProbe,
      initialMinSampleIntervalSeconds = minSampleIntervalSeconds,
      initialProbes = validConfigs,
      parameters = newParameters,
    )

    boundParameters = newParameters
    recorder = nextRecorder
    geometryGeneration += 1L
    analysisEpoch += 1L
    activeAttemptToken += 1L
    isRetryingAnalysis = false
    pendingEventCount = 0
    dirtyProbeIds.clear()
    unresolvedProbes.clear()
    unresolvedProbes.putAll(nextUnresolved)
    reboundDisabledProbeIds.clear()
    reboundDisabledProbeIds.addAll(nextReboundDisabled)
    cachedByProbeId.clear()
    lastRecordStatus = null
    lastRecordMessage = null
    clearRecoveryFlagsLocked()
    clearErrorLocked()
    requestedAnalysisRevision += 1L
    completedAnalysisRevision = requestedAnalysisRevision
    analysisFreshness = if (hadSamplesOrAnalysis) {
      LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED
    } else {
      LayeredTimeDomainProbeAnalysisFreshness.EMPTY
    }
    if (exportEmptyCaches) {
      refreshCachesLocked(preserveInvalidatedFreshness = hadSamplesOrAnalysis)
    }
    return true
  }

  private fun clearRecoveryFlagsLocked() {
    overloaded = false
    overloadMessage = null
    workerErrorMessage = null
    if (!disposed &&
      (workerState == LayeredTimeDomainProbeWorkerState.OVERLOADED ||
        workerState == LayeredTimeDomainProbeWorkerState.FAILED)
    ) {
      workerState = LayeredTimeDomainProbeWorkerState.IDLE
    }
  }

  private fun updateFreshnessIfIdleLocked() {
    val anySamples = recorder.probeConfigs().any { cfg ->
      !unresolvedProbes.containsKey(cfg.id) && recorder.sampleCount(cfg.id) > 0
    }
    analysisFreshness = if (anySamples) {
      LayeredTimeDomainProbeAnalysisFreshness.CURRENT
    } else {
      LayeredTimeDomainProbeAnalysisFreshness.EMPTY
    }
  }

  private fun refreshCachesLocked(
    targetProbeIds: Set<String>? = null,
    preserveInvalidatedFreshness: Boolean = false,
  ) {
    val boundConfigsById = recorder.probeConfigs().associateBy { it.id }
    val idsToCheck = targetProbeIds ?: boundConfigsById.keys
    for (id in idsToCheck) {
      if (unresolvedProbes.containsKey(id)) continue
      if (!boundConfigsById.containsKey(id)) continue
      ensureCachedLocked(
        probeId = id,
        knownConfig = boundConfigsById.getValue(id),
        preserveInvalidatedFreshness = preserveInvalidatedFreshness,
      )
    }
    if (!preserveInvalidatedFreshness && dirtyProbeIds.isEmpty()) {
      completedAnalysisRevision = requestedAnalysisRevision
      updateFreshnessIfIdleLocked()
    }
  }

  private fun ensureCachedLocked(
    probeId: String,
    knownConfig: AcousticProbeConfig? = null,
    preserveInvalidatedFreshness: Boolean = false,
  ): CachedProbeData {
    val currentConfig = knownConfig ?: recorder.probeConfigs().first { it.id == probeId }
    val sampleCount = recorder.sampleCount(probeId)
    val totalRecorded = recorder.totalRecordedCount(probeId)
    val overwritten = recorder.overwrittenCount(probeId)
    val existing = cachedByProbeId[probeId]

    if (existing != null &&
      existing.hasCompletedAnalysis &&
      !dirtyProbeIds.contains(probeId) &&
      existing.geometryGeneration == geometryGeneration &&
      existing.sampleCount == sampleCount &&
      existing.totalRecordedCount == totalRecorded &&
      existing.overwrittenCount == overwritten &&
      existing.config == currentConfig
    ) {
      return existing
    }

    val exported = recorder.exportTrace(probeId)
    exportCount += 1L
    val analysis = AcousticProbeAnalysis.analyze(exported)
    analysisRunCount += 1L
    dirtyProbeIds.remove(probeId)
    val updated = CachedProbeData(
      config = currentConfig,
      location = exported.location ?: recorder.probeLocation(probeId),
      geometryGeneration = geometryGeneration,
      sampleCount = sampleCount,
      totalRecordedCount = totalRecorded,
      overwrittenCount = overwritten,
      trace = exported,
      analysisResult = analysis,
      hasCompletedAnalysis = true,
    )
    cachedByProbeId[probeId] = updated
    if (!preserveInvalidatedFreshness && dirtyProbeIds.isEmpty()) {
      completedAnalysisRevision = requestedAnalysisRevision
      updateFreshnessIfIdleLocked()
    }
    return updated
  }

  private fun buildUiStateLocked(): LayeredTimeDomainProbeUiState {
    val boundConfigsById = recorder.probeConfigs().associateBy { it.id }
    val entries = ArrayList<LayeredTimeDomainProbeEntry>(orderedProbeIds.size)
    val warnings = ArrayList<String>()
    var boundCount = 0
    var activeCount = 0
    var unresolvedCount = 0
    var totalOverwritten = 0L

    for (id in orderedProbeIds) {
      val unresolved = unresolvedProbes[id]
      if (unresolved != null) {
        unresolvedCount += 1
        warnings.add(unresolved.warningMessage)
        entries.add(
          LayeredTimeDomainProbeEntry(
            config = unresolved.config,
            location = null,
            resolutionStatus = unresolved.status,
            warningMessage = unresolved.warningMessage,
            sampleCount = 0,
            totalRecordedCount = 0L,
            overwrittenCount = 0L,
            cachedTrace = null,
            analysisResult = AcousticProbeAnalysisResult.Empty,
          ),
        )
        continue
      }

      val cfg = boundConfigsById[id] ?: continue
      boundCount += 1
      if (cfg.enabled) activeCount += 1
      val cached = cachedByProbeId[id]
      val sampleCount = recorder.sampleCount(id)
      val totalRecorded = recorder.totalRecordedCount(id)
      val overwritten = recorder.overwrittenCount(id)
      totalOverwritten += overwritten

      entries.add(
        LayeredTimeDomainProbeEntry(
          config = cfg,
          location = cached?.location ?: recorder.probeLocation(id),
          resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
          warningMessage = null,
          sampleCount = sampleCount,
          totalRecordedCount = totalRecorded,
          overwrittenCount = overwritten,
          cachedTrace = cached?.trace,
          analysisResult = cached?.analysisResult ?: AcousticProbeAnalysisResult.Empty,
          isAnalysisStale = dirtyProbeIds.contains(id) ||
            (cached != null && !cached.hasCompletedAnalysis),
          isReboundDisabled = !cfg.enabled && reboundDisabledProbeIds.contains(id),
        ),
      )
    }

    val status = lastRecordStatus
    if (status == AcousticRecordStatus.REJECTED_INVALID_INPUT ||
      status == AcousticRecordStatus.REJECTED_NON_FINITE_MEASUREMENT ||
      status == AcousticRecordStatus.REJECTED_NON_MONOTONIC_TIMESTAMP ||
      status == AcousticRecordStatus.REJECTED_STALE_TIMESTAMP
    ) {
      lastRecordMessage?.let { warnings.add(it) }
    }
    if (overloaded) {
      overloadMessage?.takeIf { it.isNotBlank() }?.let { warnings.add(it) }
    }
    workerErrorMessage?.takeIf { it.isNotBlank() }?.let { warnings.add(it) }

    val telemetry = LayeredTimeDomainProbeTelemetry(
      sampleCapacityPerProbe = sampleCapacityPerProbe,
      minSampleIntervalSeconds = minSampleIntervalSeconds,
      lastRecordedTimeSeconds = recorder.lastRecordedTimeSeconds,
      lastRecordedStepCount = recorder.lastRecordedStepCount,
      lastRecordStatus = lastRecordStatus,
      lastRecordMessage = lastRecordMessage,
      totalRegisteredProbeCount = entries.size,
      boundProbeCount = boundCount,
      activeProbeCount = activeCount,
      unresolvedProbeCount = unresolvedCount,
      totalOverwrittenSamples = totalOverwritten,
      exportCount = exportCount,
      geometryGeneration = geometryGeneration,
    )

    val processingStatus = LayeredTimeDomainProbeProcessingStatus(
      workerState = workerState,
      analysisFreshness = analysisFreshness,
      pendingEventCount = pendingEventCount,
      maxPendingEventCount = maxPendingEventCount,
      maxObservedPendingEventCount = maxObservedPendingEventCount,
      capturedSampleEventCount = capturedSampleEventCount,
      processedSampleEventCount = processedSampleEventCount,
      recordedSampleEventCount = recordedSampleEventCount,
      skippedSampleEventCount = skippedSampleEventCount,
      rejectedSampleEventCount = rejectedSampleEventCount,
      interruptedSampleCount = interruptedSampleCount,
      supersededEventCount = supersededEventCount,
      analysisRunCount = analysisRunCount,
      analysisRevision = requestedAnalysisRevision,
      completedAnalysisRevision = completedAnalysisRevision,
      overloaded = overloaded,
      overloadMessage = overloadMessage,
      workerErrorMessage = workerErrorMessage,
      staleProbeIds = dirtyProbeIds.toSet(),
      isRetryingAnalysis = isRetryingAnalysis,
      retryAttemptCount = retryAttemptCount,
    )

    return LayeredTimeDomainProbeUiState(
      domainLengthMeters = boundParameters.totalComputationalLengthMeters,
      geometryGeneration = geometryGeneration,
      recorderState = recorder.state,
      probes = entries,
      selectedProbeId = selectedProbeId,
      telemetry = telemetry,
      warnings = warnings,
      errorMessage = lastErrorMessage,
      validationIssues = lastValidationIssues,
      processingStatus = processingStatus,
    )
  }

  private fun recordValidationErrorLocked(issues: List<LayeredTimeDomainValidationIssue>) {
    lastValidationIssues = issues.toList()
    lastErrorMessage = issues.joinToString(separator = " ") { it.message }
    publishStateLocked()
  }

  private fun clearErrorLocked() {
    lastValidationIssues = emptyList()
    lastErrorMessage = null
  }

  private fun publishStateLocked() {
    if (disposed) return
    _uiState.value = buildUiStateLocked()
  }
}
