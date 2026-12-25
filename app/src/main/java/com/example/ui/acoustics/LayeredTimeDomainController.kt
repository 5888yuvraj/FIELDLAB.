package com.example.ui.acoustics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationSnapshot
import com.example.physics.acoustics.LayeredRelaxationWaveEngine
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.example.physics.acoustics.AcousticProbeAnalysis
import com.example.physics.acoustics.AcousticProbeAnalysisResult
import com.example.physics.acoustics.AcousticProbeTrace

/**
 * Cause of a committed [LayeredTimeDomainSnapshotEvent] published by [LayeredTimeDomainController].
 */
enum class LayeredTimeDomainPublicationReason {
  /** Initial engine snapshot committed when the controller was constructed. */
  INITIAL,

  /** Replay of the latest committed snapshot emitted immediately upon observer subscription. */
  SUBSCRIPTION_REPLAY,

  /** Snapshot committed at the end of a normal playback frame drain. */
  FRAME_DRAIN,

  /** Snapshot committed by an explicit single-step operation. */
  SINGLE_STEP,

  /** Fresh initial-state snapshot committed by [LayeredTimeDomainController.reset]. */
  RESET,

  /** Fresh initial-state snapshot committed by a valid configuration replacement. */
  CONFIGURATION_APPLIED,
}

/**
 * Immutable snapshot publication event associating a committed Stage 7A [snapshot] with its
 * owning controller [generation], [configuration], monotonic [sequenceNumber], and [reason].
 *
 * Exposes no mutable engine references or raw internal arrays.
 */
data class LayeredTimeDomainSnapshotEvent(
  val sequenceNumber: Long,
  val generation: Long,
  val configuration: LayeredTimeDomainConfiguration,
  val snapshot: LayeredRelaxationSnapshot,
  val reason: LayeredTimeDomainPublicationReason,
) {
  /** Simulation step counter of the committed [snapshot]. */
  val stepCount: Long get() = snapshot.stepCount

  /** Simulation time in seconds of the committed [snapshot]. */
  val simulationTimeSeconds: Double get() = snapshot.timeSeconds
}

/**
 * Listener receiving ordered, non-conflated [LayeredTimeDomainSnapshotEvent] deliveries.
 *
 * Callbacks are invoked synchronously outside `stateLock` and `EngineSlot.mutex`.
 */
fun interface LayeredTimeDomainSnapshotObserver {
  fun onSnapshotPublished(event: LayeredTimeDomainSnapshotEvent)
}

/**
 * Removable registration handle returned by [LayeredTimeDomainController.observeSnapshots].
 * Calling [close] is idempotent and prevents all subsequent deliveries to this registration.
 */
fun interface LayeredTimeDomainSnapshotSubscription : AutoCloseable {
  override fun close()
}

/**
 * Concurrency-safe controller owning the active Stage 7A [LayeredRelaxationWaveEngine] for the
 * Layered Time-Domain Acoustic Laboratory.
 *
 * **Timing & Pacing Semantics (Stage 7B-R2.2):**
 * - Wall-clock elapsed time is clamped to [MAX_WALL_FRAME_DT_SECONDS] (`0.05 s`) to reject
 *   unreasonable frame pauses; non-finite or non-positive deltas are rejected without advancing.
 * - Desired physics time per frame uses:
 *   `targetPhysicsDt = clampedWallDtSeconds * NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND * playbackMultiplier`
 *   where [LayeredTimeDomainTiming.NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND] (`0.002`) is fixed
 *   and [LayeredTimeDomainSimulationSpeed] (`0.25x..2.0x`) scales playback pacing only.
 * - Fractional physics time is preserved inside each [EngineSlot]'s accumulator across frames.
 * - Each background frame execution performs at most [MAX_ENGINE_CALLS_PER_FRAME] (`8`) chunked
 *   calls to [LayeredRelaxationWaveEngine.step], each bounded by
 *   `maxStableSubstepDt * maxInternalSubsteps`, leaving Stage 7A's CFL limit (`C_sub <= 0.9`) and
 *   internal substep limit untouched.
 * - If remaining accumulated time stays within [MAX_PENDING_PHYSICS_SECONDS] (`0.05 s`), it is
 *   preserved for subsequent frames without silently discarding physics time. If it exceeds that
 *   safety bound, playback pauses cleanly with an actionable warning instead of freezing the UI.
 *
 * **Concurrency & Lifecycle:**
 * - Each engine instance lives in its own immutable [EngineSlot] with a monotonic `generation` ID,
 *   isolated accumulator, and per-engine [Mutex].
 * - Reset, configuration replacement, and disposal never block the main thread waiting on an old
 *   engine's mutex; they atomically increment `generation`, cancel in-flight jobs, and swap slots.
 * - Background work checks `generation` both before stepping and atomically before publishing
 *   state, ensuring stale snapshots can never overwrite newer UI state.
 * - Playback never resumes automatically after pause, reset, configuration replacement, or
 *   lifecycle/visibility interruption.
 * - Independent of Stage 7C acoustic probes.
 */
class LayeredTimeDomainController(
  initialConfiguration: LayeredTimeDomainConfiguration = LayeredTimeDomainDefaults.defaultConfiguration(),
  initialSimulationSpeed: LayeredTimeDomainSimulationSpeed = LayeredTimeDomainSimulationSpeed.DEFAULT,
  initialDisplaySettings: LayeredTimeDomainDisplaySettings = LayeredTimeDomainDisplaySettings.DEFAULT,
  initialSelectedRegionIndex: Int = 0,
  coroutineScope: CoroutineScope? = null,
  private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
  private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
  /**
   * Isolated ownership container for one active [LayeredRelaxationWaveEngine] instance.
   *
   * Lock ordering rule: never acquire [mutex] while holding [stateLock].
   */
  private class EngineSlot(
    val generation: Long,
    val configuration: LayeredTimeDomainConfiguration,
    val engine: LayeredRelaxationWaveEngine,
    val mutex: Mutex = Mutex(),
    var accumulatorSeconds: Double = 0.0,
  )

  private class SnapshotSubscriptionRecord(
    val id: Long,
    val observer: LayeredTimeDomainSnapshotObserver,
    val minSequenceExclusive: Long,
    val active: AtomicBoolean = AtomicBoolean(true),
  )

  private class PendingPublication(
    val event: LayeredTimeDomainSnapshotEvent,
    val targetSubscriptionId: Long? = null,
  )

  private val ownsScope: Boolean = coroutineScope == null
  private val scope: CoroutineScope = coroutineScope ?: CoroutineScope(SupervisorJob() + mainDispatcher)
  private val stateLock: Any = Any()
  /**
   * Dedicated leaf lock serializing observer callbacks in strict sequence order.
   * Lock ordering rule: never acquire [publicationDispatchLock] while holding [stateLock]
   * or [EngineSlot.mutex], and never acquire [EngineSlot.mutex] while holding
   * [publicationDispatchLock].
   */
  private val publicationDispatchLock: Any = Any()
  private val activeDispatcherThreadRef: AtomicReference<Thread?> = AtomicReference(null)
  private val disposed: AtomicBoolean = AtomicBoolean(false)
  private val generationCounter: AtomicLong = AtomicLong(1L)
  private val loopTokenCounter: AtomicLong = AtomicLong(0L)
  private val subscriptionIdCounter: AtomicLong = AtomicLong(0L)
  private var publicationSequenceCounter: Long = 1L

  private val activeSlotRef: AtomicReference<EngineSlot>
  private val latestSnapshotRef: AtomicReference<LayeredRelaxationSnapshot>
  private val _uiState: MutableStateFlow<LayeredTimeDomainUiState>
  val uiState: StateFlow<LayeredTimeDomainUiState>

  private val snapshotSubscriptions: MutableList<SnapshotSubscriptionRecord> = mutableListOf()
  private val pendingPublications: ArrayDeque<PendingPublication> = ArrayDeque()
  private var lastCommittedEvent: LayeredTimeDomainSnapshotEvent

  private var activeStepJob: Job? = null
  private val attachedProbeSessionRef: AtomicReference<LayeredTimeDomainProbeSession?> =
    AtomicReference(null)
  private var lastFrameNanos: Long = -1L
  private var isFrameLoopActive: Boolean = false

  init {
    val slot = createSlot(generation = generationCounter.get(), configuration = initialConfiguration)
    val initialSnap = slot.engine.snapshot()
    activeSlotRef = AtomicReference(slot)
    latestSnapshotRef = AtomicReference(initialSnap)
    lastCommittedEvent = LayeredTimeDomainSnapshotEvent(
      sequenceNumber = publicationSequenceCounter,
      generation = slot.generation,
      configuration = initialConfiguration,
      snapshot = initialSnap,
      reason = LayeredTimeDomainPublicationReason.INITIAL,
    )
    _uiState = MutableStateFlow(
      LayeredTimeDomainUiState.initial(
        configuration = initialConfiguration,
        initialSnapshot = initialSnap,
        simulationSpeed = initialSimulationSpeed,
        displaySettings = initialDisplaySettings,
        selectedRegionIndex = initialSelectedRegionIndex,
      ),
    )
    uiState = _uiState.asStateFlow()
  }

  /** Latest immutable, defensively copied Stage 7A snapshot for the active engine. */
  val latestSnapshot: LayeredRelaxationSnapshot
    get() = latestSnapshotRef.get()

  /** Current monotonic engine generation identifier. */
  val currentGeneration: Long
    get() = generationCounter.get()

  /** Current preserved fractional physics time awaiting engine stepping (seconds). */
  val pendingAccumulatorSeconds: Double
    get() = synchronized(stateLock) { activeSlotRef.get().accumulatorSeconds }

  /** Read-only count of currently registered active snapshot subscriptions. */
  internal val activeSnapshotSubscriptionCount: Int
    get() = synchronized(stateLock) { snapshotSubscriptions.size }

  /** Probe session owned by the enclosing ViewModel, if attached (read-only reference). */
  internal val attachedProbeSession: LayeredTimeDomainProbeSession?
    get() = attachedProbeSessionRef.get()

  /**
   * Compute dispatcher shared with the attached probe session worker (defaults to
   * `Dispatchers.Default`). The probe session wraps it with `limitedParallelism(1)` for sequential
   * coroutine execution without pinning a dedicated physical OS thread; tests can pass a
   * `TestDispatcher` or single-thread executor dispatcher for deterministic verification.
   */
  internal val probeWorkerDispatcher: CoroutineDispatcher
    get() = computeDispatcher

  /** Associates the enclosing ViewModel's single [LayeredTimeDomainProbeSession] without affecting stepping or publication. */
  internal fun attachProbeSession(session: LayeredTimeDomainProbeSession) {
    attachedProbeSessionRef.set(session)
  }

  /**
   * Registers an observer for ordered, non-conflated snapshot publications.
   *
   * **Subscription semantics:**
   * - If [replayCurrent] is `true` (default), the observer receives one
   *   [LayeredTimeDomainPublicationReason.SUBSCRIPTION_REPLAY] event for the exact snapshot
   *   committed at registration time before any subsequent committed publication arrives.
   * - If [replayCurrent] is `false`, the observer receives only publications committed strictly
   *   after registration (no missed events during registration, no duplicate of the current state).
   * - Registering the same observer instance multiple times creates independent subscriptions;
   *   closing one handle stops only that registration.
   * - Observer callbacks execute synchronously outside `stateLock` and `EngineSlot.mutex`.
   * - Exceptions thrown by one observer are isolated and never break the controller or other observers.
   * - Once disposed, this method returns a no-op subscription without emitting replay events.
   */
  fun observeSnapshots(
    replayCurrent: Boolean = true,
    observer: LayeredTimeDomainSnapshotObserver,
  ): LayeredTimeDomainSnapshotSubscription {
    val record: SnapshotSubscriptionRecord
    synchronized(stateLock) {
      if (disposed.get()) {
        return LayeredTimeDomainSnapshotSubscription {}
      }
      val snapshotEvent = lastCommittedEvent
      record = SnapshotSubscriptionRecord(
        id = subscriptionIdCounter.incrementAndGet(),
        observer = observer,
        minSequenceExclusive = snapshotEvent.sequenceNumber,
      )
      snapshotSubscriptions.add(record)
      if (replayCurrent) {
        pendingPublications.addLast(
          PendingPublication(
            event = snapshotEvent.copy(reason = LayeredTimeDomainPublicationReason.SUBSCRIPTION_REPLAY),
            targetSubscriptionId = record.id,
          ),
        )
      }
    }
    if (replayCurrent) {
      drainPendingPublications()
    }
    return LayeredTimeDomainSnapshotSubscription {
      if (record.active.compareAndSet(true, false)) {
        synchronized(stateLock) {
          snapshotSubscriptions.removeAll { it.id == record.id }
        }
      }
    }
  }

  /** Starts playback from [LayeredTimeDomainPlaybackState.READY] only. */
  fun start(): Boolean {
    synchronized(stateLock) {
      if (disposed.get()) return false
      var started = false
      _uiState.update { current ->
        if (!current.playbackState.canStart) {
          current
        } else {
          started = true
          lastFrameNanos = -1L
          current.copy(
            playbackState = LayeredTimeDomainPlaybackState.RUNNING,
            errorMessage = null,
            numericalWarning = null,
            validationIssues = emptyList(),
          )
        }
      }
      return started
    }
  }

  /** Pauses playback cleanly without discarding the committed engine state. */
  fun pause() {
    val jobToCancel: Job?
    synchronized(stateLock) {
      lastFrameNanos = -1L
      jobToCancel = activeStepJob
      activeStepJob = null
      _uiState.update { current ->
        if (current.playbackState == LayeredTimeDomainPlaybackState.RUNNING) {
          current.copy(playbackState = LayeredTimeDomainPlaybackState.PAUSED)
        } else {
          current
        }
      }
    }
    jobToCancel?.cancel()
  }

  /** Resumes playback from [LayeredTimeDomainPlaybackState.PAUSED] only. */
  fun resume(): Boolean {
    synchronized(stateLock) {
      if (disposed.get()) return false
      var resumed = false
      _uiState.update { current ->
        if (!current.playbackState.canResume) {
          current
        } else {
          resumed = true
          lastFrameNanos = -1L
          current.copy(
            playbackState = LayeredTimeDomainPlaybackState.RUNNING,
            errorMessage = null,
            numericalWarning = null,
          )
        }
      }
      return resumed
    }
  }

  /**
   * Atomically replaces the active engine with a fresh initial-state instance for the current
   * configuration, returning playback to [LayeredTimeDomainPlaybackState.READY].
   *
   * Building a fresh [EngineSlot] avoids blocking on any in-flight step executing on the old
   * engine and guarantees stale results cannot corrupt the reset state.
   */
  fun reset() {
    if (disposed.get()) return
    val currentConfig = activeSlotRef.get().configuration
    val newGen = generationCounter.incrementAndGet()
    val newSlot = createSlot(generation = newGen, configuration = currentConfig)
    val initialSnap = newSlot.engine.snapshot()
    val jobToCancel: Job?
    var enqueued = false
    synchronized(stateLock) {
      if (disposed.get()) return
      jobToCancel = activeStepJob
      activeStepJob = null
      lastFrameNanos = -1L
      activeSlotRef.set(newSlot)
      latestSnapshotRef.set(initialSnap)
      _uiState.update { current ->
        LayeredTimeDomainUiState.initial(
          configuration = currentConfig,
          initialSnapshot = initialSnap,
          simulationSpeed = current.simulationSpeed,
          displaySettings = current.displaySettings,
          selectedRegionIndex = current.selectedRegionIndex.coerceIn(0, currentConfig.parameters.regionCount - 1),
        ).copy(
          isFrameLoopActive = current.isFrameLoopActive,
        )
      }
      enqueueCommittedEventLocked(
        generation = newGen,
        configuration = currentConfig,
        snapshot = initialSnap,
        reason = LayeredTimeDomainPublicationReason.RESET,
      )
      enqueued = true
    }
    jobToCancel?.cancel()
    if (enqueued) {
      drainPendingPublications()
    }
  }

  /**
   * Registers an active frame loop and invalidates any previous loop token so duplicate loops
   * cannot concurrently advance the engine.
   */
  fun onFrameLoopStarted(): Long {
    synchronized(stateLock) {
      val token = loopTokenCounter.incrementAndGet()
      isFrameLoopActive = true
      lastFrameNanos = -1L
      _uiState.update { it.copy(isFrameLoopActive = true) }
      return token
    }
  }

  /**
   * Stops the frame loop matching [token] and pauses running playback without auto-resuming.
   * Stale tokens from previously disposed loops are safely ignored.
   */
  fun onFrameLoopStopped(token: Long = loopTokenCounter.get()) {
    val jobToCancel: Job?
    synchronized(stateLock) {
      if (token != loopTokenCounter.get()) return
      isFrameLoopActive = false
      lastFrameNanos = -1L
      activeSlotRef.get().accumulatorSeconds = 0.0
      jobToCancel = activeStepJob
      activeStepJob = null
      _uiState.update { current ->
        current.copy(
          isFrameLoopActive = false,
          playbackState = if (current.playbackState == LayeredTimeDomainPlaybackState.RUNNING) {
            LayeredTimeDomainPlaybackState.PAUSED
          } else {
            current.playbackState
          },
        )
      }
    }
    jobToCancel?.cancel()
  }

  /**
   * Handles Android lifecycle pause/stop interruption: clears frame deltas/accumulator and pauses
   * running playback with no automatic resume on return.
   */
  fun onVisibilityLost() {
    val jobToCancel: Job?
    synchronized(stateLock) {
      lastFrameNanos = -1L
      activeSlotRef.get().accumulatorSeconds = 0.0
      jobToCancel = activeStepJob
      activeStepJob = null
      _uiState.update { current ->
        if (current.playbackState == LayeredTimeDomainPlaybackState.RUNNING) {
          current.copy(playbackState = LayeredTimeDomainPlaybackState.PAUSED)
        } else {
          current
        }
      }
    }
    jobToCancel?.cancel()
  }

  /**
   * Processes a frame callback timestamp in nanoseconds for the active loop [loopToken].
   *
   * Returns the launched background stepping [Job], or `null` if ignored/queued onto the
   * existing active job.
   */
  fun onAnimationFrame(
    frameTimeNanos: Long,
    loopToken: Long = loopTokenCounter.get(),
  ): Job? {
    val wallDtSeconds: Double
    synchronized(stateLock) {
      if (disposed.get() || !isFrameLoopActive || loopToken != loopTokenCounter.get()) {
        return null
      }
      if (_uiState.value.playbackState != LayeredTimeDomainPlaybackState.RUNNING) {
        lastFrameNanos = -1L
        return null
      }
      if (lastFrameNanos < 0L) {
        lastFrameNanos = frameTimeNanos
        return null
      }
      val rawDeltaNanos = frameTimeNanos - lastFrameNanos
      if (rawDeltaNanos <= 0L) {
        return null
      }
      lastFrameNanos = frameTimeNanos
      wallDtSeconds = rawDeltaNanos / NANOS_PER_SECOND
    }
    return advanceByWallDelta(wallDtSeconds)
  }

  /**
   * Accumulates wall-clock elapsed time scaled by the fixed R2.2 nominal pacing constant and the
   * active playback multiplier, then schedules serialized background engine stepping.
   *
   * Rejects non-finite or non-positive [wallDtSeconds] without altering accumulated time or
   * engine state.
   */
  fun advanceByWallDelta(wallDtSeconds: Double): Job? {
    val slot: EngineSlot
    synchronized(stateLock) {
      if (disposed.get()) return null
      val current = _uiState.value
      if (current.playbackState != LayeredTimeDomainPlaybackState.RUNNING) return null

      if (!wallDtSeconds.isFinite() || wallDtSeconds <= 0.0) {
        _uiState.update {
          it.copy(
            numericalWarning = "Ignored invalid frame elapsed time ($wallDtSeconds s). Physics state preserved.",
          )
        }
        return null
      }

      slot = activeSlotRef.get()
      val clampedWallDt = wallDtSeconds.coerceAtMost(MAX_WALL_FRAME_DT_SECONDS)
      val targetPhysicsDt =
        clampedWallDt *
          LayeredTimeDomainTiming.NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND *
          current.simulationSpeed.multiplier

      if (!targetPhysicsDt.isFinite() || targetPhysicsDt <= 0.0) {
        pauseWithWarningLocked("Computed physics delta became invalid ($targetPhysicsDt s). State preserved.")
        return null
      }

      val nextAccum = slot.accumulatorSeconds + targetPhysicsDt
      if (!nextAccum.isFinite()) {
        pauseWithWarningLocked("Simulation time accumulator overflowed. State preserved.")
        return null
      }
      slot.accumulatorSeconds = nextAccum

      if (slot.accumulatorSeconds > MAX_PENDING_PHYSICS_SECONDS) {
        pauseWithWarningLocked(
          "Pending physics time (${slot.accumulatorSeconds} s) exceeded the catch-up budget " +
            "($MAX_PENDING_PHYSICS_SECONDS s). Reduce cell count, relax stiffness, or lower playback speed.",
        )
        return null
      }

      if (activeStepJob?.isActive == true) {
        // Time is preserved in slot.accumulatorSeconds for the next scheduling cycle.
        return null
      }

      val job = scope.launch(computeDispatcher) {
        drainSlotAccumulator(slot)
      }
      activeStepJob = job
      return job
    }
  }

  /**
   * Executes one explicit physics step off the main thread while remaining paused (never starts
   * continuous playback). Defaults to half of Stage 7A's `maxStableSubstepDt` (`C = 0.45`).
   */
  fun stepSingle(dtSeconds: Double? = null): Job? {
    val slot: EngineSlot
    val resolvedDt: Double
    synchronized(stateLock) {
      if (disposed.get()) return null
      val current = _uiState.value
      if (current.playbackState == LayeredTimeDomainPlaybackState.RUNNING) return null
      if (activeStepJob?.isActive == true) return null

      slot = activeSlotRef.get()
      resolvedDt = dtSeconds ?: (maxSafeSubstepDtFor(slot) * DEFAULT_SINGLE_STEP_COURANT_FRACTION)
      if (!resolvedDt.isFinite() || resolvedDt <= 0.0) {
        _uiState.update {
          it.copy(
            numericalWarning = "Single step rejected: Δt must be finite and > 0 s (got $resolvedDt).",
          )
        }
        return null
      }

      val job = scope.launch(computeDispatcher) {
        var shouldDispatch = false
        try {
          slot.mutex.withLock {
            if (!isActive || disposed.get() || generationCounter.get() != slot.generation) return@withLock
            val accepted = slot.engine.step(resolvedDt)
            if (!accepted) {
              publishPauseOnRejection(
                slot = slot,
                message = "Step Δt=$resolvedDt s rejected by Stage 7A CFL/substep limits or non-finite state. Previous state preserved.",
              )
              return@withLock
            }
            val snapshot = slot.engine.snapshot()
            shouldDispatch = publishSnapshotIfCurrent(
              slot = slot,
              snapshot = snapshot,
              moveReadyToPaused = true,
              reason = LayeredTimeDomainPublicationReason.SINGLE_STEP,
            )
          }
        } finally {
          if (shouldDispatch) {
            drainPendingPublications()
          }
        }
      }
      activeStepJob = job
      return job
    }
  }

  /** Validates and updates the relative playback multiplier (`0.25x..2.0x`). */
  fun setPlaybackSpeed(
    multiplier: Double,
  ): LayeredTimeDomainValidationResult<LayeredTimeDomainSimulationSpeed> {
    val result = LayeredTimeDomainSimulationSpeed.validate(multiplier)
    synchronized(stateLock) {
      if (disposed.get()) return result
      when (result) {
        is LayeredTimeDomainValidationResult.Valid -> {
          _uiState.update {
            it.copy(
              simulationSpeed = result.value,
              validationIssues = emptyList(),
              errorMessage = null,
            )
          }
        }
        is LayeredTimeDomainValidationResult.Invalid -> {
          _uiState.update {
            it.copy(
              errorMessage = result.summaryMessage,
              validationIssues = result.issues,
            )
          }
        }
      }
    }
    return result
  }

  /** Applies an already validated [LayeredTimeDomainSimulationSpeed]. */
  fun setPlaybackSpeed(speed: LayeredTimeDomainSimulationSpeed) {
    synchronized(stateLock) {
      if (disposed.get()) return
      _uiState.update {
        it.copy(
          simulationSpeed = speed,
          validationIssues = emptyList(),
          errorMessage = null,
        )
      }
    }
  }

  /** Updates presentation-only display settings without touching physics state or generation. */
  fun setDisplaySettings(settings: LayeredTimeDomainDisplaySettings) {
    synchronized(stateLock) {
      if (disposed.get()) return
      _uiState.update { it.copy(displaySettings = settings) }
    }
  }

  /** Validates and updates presentation-only display gain. */
  fun setDisplayGain(gain: Double): LayeredTimeDomainValidationResult<Double> {
    val result = LayeredTimeDomainValidator.validateDisplayGain(gain)
    synchronized(stateLock) {
      if (disposed.get()) return result
      when (result) {
        is LayeredTimeDomainValidationResult.Valid -> {
          _uiState.update { current ->
            current.copy(
              displaySettings = current.displaySettings.copy(displayGain = result.value),
              validationIssues = emptyList(),
              errorMessage = null,
            )
          }
        }
        is LayeredTimeDomainValidationResult.Invalid -> {
          _uiState.update {
            it.copy(
              errorMessage = result.summaryMessage,
              validationIssues = result.issues,
            )
          }
        }
      }
    }
    return result
  }

  /** Validates and selects the inspected region index without affecting physics state. */
  fun selectRegion(regionIndex: Int): LayeredTimeDomainValidationResult<Int> {
    val params = activeSlotRef.get().configuration.parameters
    val result = LayeredTimeDomainValidator.validateRegionSelection(regionIndex, params)
    synchronized(stateLock) {
      if (disposed.get()) return result
      when (result) {
        is LayeredTimeDomainValidationResult.Valid -> {
          _uiState.update {
            it.copy(
              selectedRegionIndex = result.value,
              validationIssues = emptyList(),
              errorMessage = null,
            )
          }
        }
        is LayeredTimeDomainValidationResult.Invalid -> {
          _uiState.update {
            it.copy(
              errorMessage = result.summaryMessage,
              validationIssues = result.issues,
            )
          }
        }
      }
    }
    return result
  }

  /**
   * Validates raw configuration inputs and replaces the active engine atomically if valid.
   * On any invalid input, leaves the active engine, generation, and committed state untouched.
   */
  fun applyValidatedConfiguration(
    parameters: LayeredRelaxationDuctParameters,
    initialStateSelection: LayeredTimeDomainInitialStateSelection,
    maxCourantNumber: Double = activeSlotRef.get().configuration.maxCourantNumber,
    maxInternalSubsteps: Int = activeSlotRef.get().configuration.maxInternalSubsteps,
  ): LayeredTimeDomainValidationResult<LayeredTimeDomainConfiguration> {
    val validation = LayeredTimeDomainValidator.validateConfiguration(
      parameters = parameters,
      initialStateSelection = initialStateSelection,
      maxCourantNumber = maxCourantNumber,
      maxInternalSubsteps = maxInternalSubsteps,
    )
    return when (validation) {
      is LayeredTimeDomainValidationResult.Valid -> {
        if (applyConfiguration(validation.value)) {
          validation
        } else {
          val msg = _uiState.value.errorMessage ?: "Failed to apply layered time-domain configuration."
          LayeredTimeDomainValidationResult.invalid(field = "configuration", message = msg)
        }
      }
      is LayeredTimeDomainValidationResult.Invalid -> {
        synchronized(stateLock) {
          if (!disposed.get()) {
            _uiState.update {
              it.copy(
                errorMessage = validation.summaryMessage,
                validationIssues = validation.issues,
              )
            }
          }
        }
        validation
      }
    }
  }

  /**
   * Atomically replaces the active Stage 7A engine with [configuration], resetting playback to
   * [LayeredTimeDomainPlaybackState.READY] without auto-resuming.
   *
   * Returns `false` and preserves all previous state untouched if engine construction fails.
   */
  fun applyConfiguration(configuration: LayeredTimeDomainConfiguration): Boolean {
    if (disposed.get()) return false
    val candidateSlot: EngineSlot
    val initialSnap: LayeredRelaxationSnapshot
    try {
      // Build off-lock so any validation/construction failure never mutates active state.
      candidateSlot = createSlot(generation = 0L, configuration = configuration)
      initialSnap = candidateSlot.engine.snapshot()
    } catch (e: IllegalArgumentException) {
      val message = e.message ?: "Invalid layered time-domain configuration."
      synchronized(stateLock) {
        if (!disposed.get()) {
          _uiState.update {
            it.copy(
              errorMessage = message,
              validationIssues = listOf(LayeredTimeDomainValidationIssue("configuration", message)),
            )
          }
        }
      }
      return false
    }

    val jobToCancel: Job?
    var enqueued = false
    synchronized(stateLock) {
      if (disposed.get()) return false
      val newGen = generationCounter.incrementAndGet()
      val committedSlot = EngineSlot(
        generation = newGen,
        configuration = candidateSlot.configuration,
        engine = candidateSlot.engine,
      )
      jobToCancel = activeStepJob
      activeStepJob = null
      lastFrameNanos = -1L
      activeSlotRef.set(committedSlot)
      latestSnapshotRef.set(initialSnap)
      _uiState.update { current ->
        LayeredTimeDomainUiState.initial(
          configuration = configuration,
          initialSnapshot = initialSnap,
          simulationSpeed = current.simulationSpeed,
          displaySettings = current.displaySettings,
          selectedRegionIndex = current.selectedRegionIndex.coerceIn(0, configuration.parameters.regionCount - 1),
        ).copy(
          isFrameLoopActive = current.isFrameLoopActive,
        )
      }
      enqueueCommittedEventLocked(
        generation = newGen,
        configuration = configuration,
        snapshot = initialSnap,
        reason = LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED,
      )
      enqueued = true
    }
    jobToCancel?.cancel()
    if (enqueued) {
      drainPendingPublications()
    }
    return true
  }

  /** Invalidates active work, stops playback, clears subscriptions, and cancels the owned scope if applicable. */
  fun dispose() {
    val jobToCancel: Job?
    synchronized(stateLock) {
      if (disposed.getAndSet(true)) return
      generationCounter.incrementAndGet()
      loopTokenCounter.incrementAndGet()
      isFrameLoopActive = false
      lastFrameNanos = -1L
      activeSlotRef.get().accumulatorSeconds = 0.0
      jobToCancel = activeStepJob
      activeStepJob = null
      snapshotSubscriptions.forEach { it.active.set(false) }
      snapshotSubscriptions.clear()
      pendingPublications.clear()
      _uiState.update { current ->
        current.copy(
          isFrameLoopActive = false,
          playbackState = if (current.playbackState == LayeredTimeDomainPlaybackState.RUNNING) {
            LayeredTimeDomainPlaybackState.PAUSED
          } else {
            current.playbackState
          },
        )
      }
    }
    jobToCancel?.cancel()
    if (ownsScope) {
      scope.cancel()
    }
    attachedProbeSessionRef.getAndSet(null)?.dispose()
  }

  private suspend fun drainSlotAccumulator(slot: EngineSlot) {
    var shouldDispatch = false
    try {
      slot.mutex.withLock {
        val maxSafeChunkDt = maxSafeSubstepDtFor(slot) * slot.configuration.maxInternalSubsteps * SAFE_CHUNK_SAFETY_FACTOR
        var acceptedCalls = 0
        var latestLocalSnap: LayeredRelaxationSnapshot? = null

        while (currentCoroutineContext().isActive && !disposed.get() && generationCounter.get() == slot.generation) {
          if (acceptedCalls >= MAX_ENGINE_CALLS_PER_FRAME) break

          val stepDt = synchronized(stateLock) {
            if (disposed.get() ||
              generationCounter.get() != slot.generation ||
              _uiState.value.playbackState != LayeredTimeDomainPlaybackState.RUNNING
            ) {
              return@synchronized 0.0
            }
            if (slot.accumulatorSeconds <= ACCUMULATOR_EPSILON_SECONDS) {
              return@synchronized 0.0
            }
            min(slot.accumulatorSeconds, maxSafeChunkDt)
          }

          if (stepDt <= ACCUMULATOR_EPSILON_SECONDS) break

          val accepted = slot.engine.step(stepDt)
          if (!accepted) {
            publishPauseOnRejection(
              slot = slot,
              message = "Layered relaxation step rejected (CFL C ≤ ${slot.configuration.maxCourantNumber} / " +
                "${slot.configuration.maxInternalSubsteps}-substep limit or non-finite state). State preserved.",
            )
            return
          }

          synchronized(stateLock) {
            if (generationCounter.get() == slot.generation) {
              slot.accumulatorSeconds = max(0.0, slot.accumulatorSeconds - stepDt)
            }
          }
          acceptedCalls++
          latestLocalSnap = slot.engine.snapshot()
        }

        if (latestLocalSnap != null) {
          shouldDispatch = publishSnapshotIfCurrent(
            slot = slot,
            snapshot = latestLocalSnap,
            moveReadyToPaused = false,
            reason = LayeredTimeDomainPublicationReason.FRAME_DRAIN,
          )
        }

        val overloaded = synchronized(stateLock) {
          !disposed.get() &&
            generationCounter.get() == slot.generation &&
            _uiState.value.playbackState == LayeredTimeDomainPlaybackState.RUNNING &&
            slot.accumulatorSeconds > MAX_PENDING_PHYSICS_SECONDS
        }
        if (overloaded) {
          publishPauseOnRejection(
            slot = slot,
            message = "Pending physics time exceeded catch-up budget ($MAX_PENDING_PHYSICS_SECONDS s). State preserved.",
          )
        }
      }
    } finally {
      if (shouldDispatch) {
        drainPendingPublications()
      }
    }
  }

  private fun publishSnapshotIfCurrent(
    slot: EngineSlot,
    snapshot: LayeredRelaxationSnapshot,
    moveReadyToPaused: Boolean,
    reason: LayeredTimeDomainPublicationReason,
  ): Boolean {
    synchronized(stateLock) {
      if (disposed.get() ||
        generationCounter.get() != slot.generation ||
        activeSlotRef.get() !== slot
      ) {
        return false
      }
      latestSnapshotRef.set(snapshot)
      _uiState.update { current ->
        val updated = current.withSnapshot(snapshot).copy(
          numericalWarning = null,
        )
        if (moveReadyToPaused && current.playbackState == LayeredTimeDomainPlaybackState.READY) {
          updated.copy(playbackState = LayeredTimeDomainPlaybackState.PAUSED)
        } else {
          updated
        }
      }
      enqueueCommittedEventLocked(
        generation = slot.generation,
        configuration = slot.configuration,
        snapshot = snapshot,
        reason = reason,
      )
      return true
    }
  }

  private fun enqueueCommittedEventLocked(
    generation: Long,
    configuration: LayeredTimeDomainConfiguration,
    snapshot: LayeredRelaxationSnapshot,
    reason: LayeredTimeDomainPublicationReason,
  ) {
    publicationSequenceCounter += 1L
    val event = LayeredTimeDomainSnapshotEvent(
      sequenceNumber = publicationSequenceCounter,
      generation = generation,
      configuration = configuration,
      snapshot = snapshot,
      reason = reason,
    )
    lastCommittedEvent = event
    if (snapshotSubscriptions.isNotEmpty()) {
      pendingPublications.addLast(PendingPublication(event = event))
    }
  }

  private fun drainPendingPublications() {
    val currentThread = Thread.currentThread()
    if (activeDispatcherThreadRef.get() === currentThread) {
      // Re-entrant call from inside an active observer callback on this thread:
      // events are already queued in strict sequence order and will be delivered by the outer loop.
      return
    }
    synchronized(publicationDispatchLock) {
      activeDispatcherThreadRef.set(currentThread)
      try {
        while (true) {
          val next = synchronized(stateLock) {
            if (pendingPublications.isEmpty()) null else pendingPublications.removeFirst()
          } ?: break
          val recipients = synchronized(stateLock) {
            if (next.targetSubscriptionId != null) {
              snapshotSubscriptions.filter { it.id == next.targetSubscriptionId && it.active.get() }
            } else {
              snapshotSubscriptions.filter {
                it.active.get() && next.event.sequenceNumber > it.minSequenceExclusive
              }
            }
          }
          for (sub in recipients) {
            if (!sub.active.get()) continue
            try {
              sub.observer.onSnapshotPublished(next.event)
            } catch (_: Exception) {
              // Isolate observer failures so controller and sibling observers continue unaffected.
            }
          }
        }
      } finally {
        activeDispatcherThreadRef.set(null)
      }
    }
  }

  private fun publishPauseOnRejection(slot: EngineSlot, message: String) {
    synchronized(stateLock) {
      if (disposed.get() ||
        generationCounter.get() != slot.generation ||
        activeSlotRef.get() !== slot
      ) {
        return
      }
      pauseWithWarningLocked(message)
    }
  }

  private fun pauseWithWarningLocked(message: String) {
    lastFrameNanos = -1L
    activeSlotRef.get().accumulatorSeconds = 0.0
    _uiState.update { current ->
      current.copy(
        playbackState = if (current.playbackState == LayeredTimeDomainPlaybackState.RUNNING) {
          LayeredTimeDomainPlaybackState.PAUSED
        } else {
          current.playbackState
        },
        numericalWarning = message,
      )
    }
  }

  private fun createSlot(
    generation: Long,
    configuration: LayeredTimeDomainConfiguration,
  ): EngineSlot {
    val initialState = configuration.buildInitialState()
    val engine = LayeredRelaxationWaveEngine(
      parameters = configuration.parameters,
      initialState = initialState,
      maxCourantNumber = configuration.maxCourantNumber,
      maxInternalSubsteps = configuration.maxInternalSubsteps,
    )
    return EngineSlot(
      generation = generation,
      configuration = configuration,
      engine = engine,
    )
  }

  private fun maxSafeSubstepDtFor(slot: EngineSlot): Double =
    (slot.configuration.maxCourantNumber * slot.engine.parameters.minDxMeters) /
      slot.engine.parameters.maxUnrelaxedSoundSpeedMPerS

  companion object {
    private const val NANOS_PER_SECOND: Double = 1_000_000_000.0
    private const val DEFAULT_SINGLE_STEP_COURANT_FRACTION: Double = 0.5
    private const val SAFE_CHUNK_SAFETY_FACTOR: Double = 0.999

    /** Maximum wall-clock elapsed frame duration accepted before clamping (seconds). */
    const val MAX_WALL_FRAME_DT_SECONDS: Double = 0.05

    /**
     * Maximum number of chunked `LayeredRelaxationWaveEngine.step` calls executed in a single
     * frame drain to prevent unbounded catch-up work from stalling the UI.
     */
    const val MAX_ENGINE_CALLS_PER_FRAME: Int = 8

    /** Upper limit on preserved pending physics time before pausing cleanly (seconds). */
    const val MAX_PENDING_PHYSICS_SECONDS: Double = 0.05

    /** Minimum fractional physics time worth submitting to the solver (seconds). */
    const val ACCUMULATOR_EPSILON_SECONDS: Double = 1e-12
  }
}

/**
 * Maps a coordinator [LayeredTimeDomainProbeEntry] into the read-only R7D duct overlay marker
 * model without duplicating projection or validation rules.
 */
fun LayeredTimeDomainProbeEntry.toProbeMarker(): LayeredTimeDomainProbeMarker {
  val loc = location
  return LayeredTimeDomainProbeMarker(
    id = id,
    label = label,
    positionMeters = positionMeters,
    enabled = config.enabled,
    resolutionStatus = resolutionStatus,
    regionIndex = loc?.regionIndex,
    regionLabel = loc?.regionLabel,
    isReferenceBuffer = loc?.isReferenceBuffer,
    isAtMaterialInterface = loc?.isAtMaterialInterface == true,
    interfaceIndex = loc?.interfaceIndex,
    isAtLeftDomainBoundary = loc?.isAtLeftDomainBoundary == true,
    isAtRightDomainBoundary = loc?.isAtRightDomainBoundary == true,
    isReboundDisabled = isReboundDisabled,
  )
}

/**
 * Maps all probe entries in registration order into read-only R7D overlay markers.
 * Returns [emptyList] directly when empty so callers preserve default rendering untouched.
 */
fun List<LayeredTimeDomainProbeEntry>.toProbeMarkers(): List<LayeredTimeDomainProbeMarker> =
  if (isEmpty()) emptyList() else map { it.toProbeMarker() }

/**
 * Pure-Kotlin lifecycle bridge connecting one [LayeredTimeDomainController] to exactly one
 * [LayeredTimeDomainProbeCoordinator] via a single R7D snapshot subscription and a single
 * bounded asynchronous worker pipeline.
 *
 * **Threading & Performance Isolation (Stage 7B-R7F):**
 * - Snapshot callbacks (`FRAME_DRAIN` / `SINGLE_STEP`) execute only O(1) sequence/generation/
 *   recording guards and non-blocking enqueue into a bounded FIFO queue. They never invoke
 *   `AcousticProbeRecorder.record`, `exportTrace`, or `AcousticProbeAnalysis.analyze`.
 * - A single sequential coroutine worker confined via `limitedParallelism(1)` drains queued
 *   samples in strict FIFO order, exports only dirty probes, executes statistical analysis
 *   strictly outside `recorderLock` and all controller locks, and commits results only when
 *   `(epoch, geometryGeneration, revision)` still match.
 * - `RESET` and `CONFIGURATION_APPLIED` act as immediate epoch fences without running expensive
 *   exports or analysis on the completing thread.
 * - When the bounded queue is full, enqueue never blocks and never silently discards samples
 *   while claiming complete: recording transitions to `PAUSED` with explicit `OVERLOADED`
 *   telemetry requiring explicit user `Resume`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LayeredTimeDomainProbeSession(
  val controller: LayeredTimeDomainController,
  sampleCapacityPerProbe: Int = LayeredTimeDomainProbeDefaults.DEFAULT_SAMPLE_CAPACITY_PER_PROBE,
  initialMinSampleIntervalSeconds: Double =
    LayeredTimeDomainProbeDefaults.DEFAULT_MIN_SAMPLE_INTERVAL_SECONDS,
  val maxPendingEvents: Int = LayeredTimeDomainProbeDefaults.DEFAULT_MAX_PENDING_EVENTS,
  workerDispatcher: CoroutineDispatcher? = null,
  internal val analysisExecutor: (AcousticProbeTrace) -> AcousticProbeAnalysisResult =
    AcousticProbeAnalysis::analyze,
) : AutoCloseable {
  private data class QueuedSnapshot(
    val snapshot: LayeredRelaxationSnapshot,
    val epoch: Long,
    val geometryGeneration: Long,
  )

  private val sessionLock = Any()
  private val queueLock = Any()
  private val disposed = AtomicBoolean(false)

  private var lastCommittedParameters: LayeredRelaxationDuctParameters =
    controller.uiState.value.configuration.parameters
  private var lastProcessedSequence: Long = Long.MIN_VALUE
  private var lastProcessedGeneration: Long = 0L
  private var receivedEvents: Long = 0L
  private var ignoredEvents: Long = 0L

  private val pendingQueue = ArrayDeque<QueuedSnapshot>()
  private var flushRequested: Boolean = false
  private var workerJob: Job? = null
  private var capturedSamples: Long = 0L
  private var interruptedSamples: Long = 0L
  private var supersededEvents: Long = 0L
  private var workerLaunchCount: Long = 0L
  private var peakQueueSize: Int = 0
  private var activeWorkers: Int = 0
  private var maxConcurrentWorkers: Int = 0

  private val effectiveWorkerDispatcher: CoroutineDispatcher =
    (workerDispatcher ?: controller.probeWorkerDispatcher).limitedParallelism(1)
  private val workerScope: CoroutineScope = CoroutineScope(SupervisorJob() + effectiveWorkerDispatcher)

  val coordinator: LayeredTimeDomainProbeCoordinator = LayeredTimeDomainProbeCoordinator(
    initialParameters = lastCommittedParameters,
    sampleCapacityPerProbe = sampleCapacityPerProbe,
    initialMinSampleIntervalSeconds = initialMinSampleIntervalSeconds,
  )

  private val subscription: LayeredTimeDomainSnapshotSubscription

  init {
    require(maxPendingEvents >= 1) {
      "maxPendingEvents must be >= 1, got $maxPendingEvents"
    }
    coordinator.configurePipeline(
      maxPendingEvents = maxPendingEvents,
      flushHook = { requestAnalysisFlush() },
      clearHook = { clearRecordedSamples() },
    )
    subscription = controller.observeSnapshots(replayCurrent = true) { event ->
      handleSnapshotEvent(event)
    }
  }

  /** True once [dispose] or [close] has been invoked. */
  val isDisposed: Boolean get() = disposed.get()

  /** Last accepted monotonic snapshot sequence number processed by this session. */
  val lastProcessedSequenceNumber: Long get() = synchronized(sessionLock) { lastProcessedSequence }

  /** Last accepted controller generation number processed by this session. */
  val lastProcessedGenerationNumber: Long get() = synchronized(sessionLock) { lastProcessedGeneration }

  /** Total non-duplicate, non-stale events accepted by this session. */
  val receivedEventCount: Long get() = synchronized(sessionLock) { receivedEvents }

  /** Total duplicate, stale, or failed-sync events safely ignored by this session. */
  val ignoredEventCount: Long get() = synchronized(sessionLock) { ignoredEvents }

  /** Current number of queued sample snapshots awaiting background recording. */
  val pendingQueueSize: Int get() = synchronized(queueLock) { pendingQueue.size }

  /** Total sample events accepted into the bounded worker queue while recording. */
  val capturedSampleEventCount: Long get() = synchronized(queueLock) { capturedSamples }

  /** Total sample events rejected by queue overflow while transitioning to `OVERLOADED`. */
  val interruptedSampleEventCount: Long get() = synchronized(queueLock) { interruptedSamples }

  /** Total queued sample events superseded by an explicit reset or geometry replacement fence. */
  val supersededEventCount: Long get() = synchronized(queueLock) { supersededEvents }

  /** Peak observed pending queue depth since session creation. */
  internal val maxObservedPendingQueueSize: Int get() = synchronized(queueLock) { peakQueueSize }

  /** Maximum number of concurrently active worker coroutines (must never exceed 1). */
  internal val maxObservedConcurrentWorkers: Int get() = synchronized(queueLock) { maxConcurrentWorkers }

  /** Number of times the single sequential worker coroutine has been launched. */
  internal val workerInvocationCount: Long get() = synchronized(queueLock) { workerLaunchCount }

  /** True while the sequential worker coroutine is actively executing. */
  internal val isWorkerActive: Boolean get() = synchronized(queueLock) { workerJob?.isActive == true }

  /**
   * Routes a single ordered R7D publication event into the coordinator or bounded async queue.
   *
   * Rejects disposed, duplicate-sequence, and stale-generation deliveries deterministically.
   * Never executes `exportTrace` or `AcousticProbeAnalysis.analyze` on the calling thread.
   */
  internal fun handleSnapshotEvent(event: LayeredTimeDomainSnapshotEvent) {
    if (disposed.get()) return
    var shouldLaunchWorker = false
    var overloadNotice: Triple<String, Long, Int>? = null
    var capturedSnapshot: Long? = null
    var pendingAfterEnqueue: Int? = null
    var supersededAfterFence: Long? = null

    synchronized(sessionLock) {
      if (disposed.get()) return
      if (event.sequenceNumber <= lastProcessedSequence || event.generation < lastProcessedGeneration) {
        ignoredEvents += 1L
        return
      }
      val parametersChanged = !LayeredTimeDomainProbeValidator.hasSameCommittedParameters(
        lastCommittedParameters,
        event.configuration.parameters,
      )
      when (event.reason) {
        LayeredTimeDomainPublicationReason.INITIAL,
        LayeredTimeDomainPublicationReason.SUBSCRIPTION_REPLAY,
        -> {
          if (!syncParametersFenceLocked(event.configuration.parameters, resetIfUnchanged = false)) {
            ignoredEvents += 1L
            return
          }
          // Initial and replayed snapshots verify geometry only; never record them as samples.
        }

        LayeredTimeDomainPublicationReason.RESET -> {
          if (parametersChanged &&
            !syncParametersFenceLocked(event.configuration.parameters, resetIfUnchanged = false)
          ) {
            ignoredEvents += 1L
            return
          }
          supersededAfterFence = clearQueuedSnapshotsForFence()
          coordinator.onSessionResetFence()
        }

        LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED -> {
          supersededAfterFence = clearQueuedSnapshotsForFence()
          val rebuilt = try {
            coordinator.applySessionParametersFence(
              newParameters = event.configuration.parameters,
              resetIfUnchanged = true,
            )
          } catch (_: IllegalArgumentException) {
            ignoredEvents += 1L
            return
          }
          lastCommittedParameters = event.configuration.parameters
          if (!rebuilt) {
            // Reset fence already applied inside applySessionParametersFence(resetIfUnchanged = true).
          }
        }

        LayeredTimeDomainPublicationReason.FRAME_DRAIN,
        LayeredTimeDomainPublicationReason.SINGLE_STEP,
        -> {
          if (parametersChanged) {
            supersededAfterFence = clearQueuedSnapshotsForFence()
            if (!syncParametersFenceLocked(event.configuration.parameters, resetIfUnchanged = false)) {
              ignoredEvents += 1L
              return
            }
          }
          if (coordinator.isReadyToEnqueueSample()) {
            val epoch = coordinator.currentAnalysisEpoch
            val geomGen = coordinator.currentGeometryGeneration
            synchronized(queueLock) {
              if (!disposed.get()) {
                if (pendingQueue.size >= maxPendingEvents) {
                  interruptedSamples += 1L
                  val count = interruptedSamples
                  val qSize = pendingQueue.size
                  overloadNotice = Triple(
                    "Probe processing queue reached capacity ($maxPendingEvents). Recording paused after " +
                      "accepting $capturedSamples event(s); $count sample event(s) interrupted. " +
                      "Resume explicitly to continue.",
                    count,
                    qSize,
                  )
                } else {
                  pendingQueue.addLast(
                    QueuedSnapshot(
                      snapshot = event.snapshot,
                      epoch = epoch,
                      geometryGeneration = geomGen,
                    ),
                  )
                  capturedSamples += 1L
                  capturedSnapshot = capturedSamples
                  pendingAfterEnqueue = pendingQueue.size
                  if (pendingQueue.size > peakQueueSize) {
                    peakQueueSize = pendingQueue.size
                  }
                  if (workerJob?.isActive != true) {
                    shouldLaunchWorker = true
                  }
                }
              }
            }
          }
        }
      }
      lastProcessedSequence = event.sequenceNumber
      lastProcessedGeneration = event.generation
      receivedEvents += 1L
    }

    supersededAfterFence?.let { count ->
      coordinator.updateProcessingTelemetry(pendingCount = 0, supersededCount = count)
    }

    overloadNotice?.let { (message, _, pendingCount) ->
      coordinator.interruptForOverload(
        message = message,
        interruptedDelta = 1L,
        pendingCount = pendingCount,
      )
      return
    }

    if (pendingAfterEnqueue != null || capturedSnapshot != null) {
      synchronized(queueLock) {
        if (!disposed.get()) {
          val livePending = pendingQueue.size
          val workerActiveOrLaunching = shouldLaunchWorker || workerJob?.isActive == true
          coordinator.updateProcessingTelemetry(
            workerState = if (workerActiveOrLaunching && livePending > 0) {
              LayeredTimeDomainProbeWorkerState.PROCESSING
            } else {
              null
            },
            pendingCount = if (pendingAfterEnqueue != null) livePending else null,
            maxObservedPendingCount = maxObservedPendingQueueSize,
            capturedCount = capturedSnapshot,
          )
        }
      }
    }

    if (shouldLaunchWorker) {
      ensureWorkerRunning()
    }
  }

  /** Requests an asynchronous analysis flush of any dirty bound probes (used on stop/pause). */
  internal fun requestAnalysisFlush() {
    if (disposed.get()) return
    val shouldLaunch: Boolean
    synchronized(queueLock) {
      if (disposed.get()) return
      flushRequested = true
      shouldLaunch = workerJob?.isActive != true
    }
    if (shouldLaunch) {
      ensureWorkerRunning()
    }
  }

  /** Pauses active recording on tab exit or lifecycle interruption; idempotent and never auto-resumes. */
  fun onVisibilityLost() {
    if (disposed.get()) return
    coordinator.onVisibilityLost()
  }

  /**
   * Deterministically closes the snapshot subscription, halts coordinator publication, clears
   * queued work, and cancels the worker scope. Safe to invoke multiple times.
   */
  fun dispose() {
    if (disposed.compareAndSet(false, true)) {
      subscription.close()
      val jobToCancel: Job?
      val droppedOnShutdown: Long
      synchronized(queueLock) {
        droppedOnShutdown = pendingQueue.size.toLong()
        interruptedSamples += droppedOnShutdown
        pendingQueue.clear()
        flushRequested = false
        jobToCancel = workerJob
        workerJob = null
      }
      coordinator.markDisposed(interruptedOnShutdownDelta = droppedOnShutdown)
      jobToCancel?.cancel()
      workerScope.cancel()
    }
  }

  override fun close() {
    dispose()
  }

  /**
   * Authoritative Clear path for recorded probe samples.
   *
   * Acquires locks strictly in order `sessionLock -> queueLock -> recorderLock`, clears any
   * queued snapshots and pending flush flag, counts discarded queued snapshots as superseded,
   * resets coordinator state and recovery flags (`FAILED` / `OVERLOADED` -> `IDLE`), and
   * publishes a single consistent UI state.
   */
  internal fun clearRecordedSamples() {
    if (disposed.get()) return
    synchronized(sessionLock) {
      if (disposed.get()) return
      synchronized(queueLock) {
        if (disposed.get()) return
        val supersededAfterFence = clearQueuedSnapshotsLocked()
        coordinator.performSessionClear(supersededCount = supersededAfterFence)
      }
    }
  }

  private fun clearQueuedSnapshotsForFence(): Long? = synchronized(queueLock) {
    clearQueuedSnapshotsLocked()
  }

  private fun clearQueuedSnapshotsLocked(): Long? {
    flushRequested = false
    if (pendingQueue.isEmpty()) return null
    val dropped = pendingQueue.size.toLong()
    pendingQueue.clear()
    supersededEvents += dropped
    return supersededEvents
  }

  private fun ensureWorkerRunning() {
    if (disposed.get()) return
    synchronized(queueLock) {
      if (disposed.get() || workerJob?.isActive == true) return
      workerLaunchCount += 1L
      workerJob = workerScope.launch {
        runWorkerLoop()
      }
    }
  }

  private suspend fun runWorkerLoop() {
    synchronized(queueLock) {
      activeWorkers += 1
      if (activeWorkers > maxConcurrentWorkers) {
        maxConcurrentWorkers = activeWorkers
      }
    }
    var activeBatch: LayeredTimeDomainProbeCoordinator.AnalysisBatch? = null
    var activeBatchEpoch: Long? = null
    var activeBatchGeometryGeneration: Long? = null
    var batchSucceeded = false
    try {
      while (true) {
        currentCoroutineContext().ensureActive()
        if (disposed.get()) return
        activeBatch = null
        activeBatchEpoch = null
        activeBatchGeometryGeneration = null

        // 1. Drain all currently queued snapshots strictly in FIFO order without running exports/analysis.
        var drainedAny = false
        while (true) {
          currentCoroutineContext().ensureActive()
          if (disposed.get()) return
          val nextItem = synchronized(queueLock) {
            if (pendingQueue.isEmpty()) {
              null
            } else {
              pendingQueue.removeFirst()
            }
          } ?: break

          drainedAny = true
          activeBatchEpoch = nextItem.epoch
          activeBatchGeometryGeneration = nextItem.geometryGeneration
          val outcome = coordinator.recordSnapshotForWorker(
            snapshot = nextItem.snapshot,
            expectedEpoch = nextItem.epoch,
            expectedGeometryGeneration = nextItem.geometryGeneration,
          )
          if (outcome === LayeredTimeDomainProbeCoordinator.DeferredRecordOutcome.Superseded) {
            val supersededCount = synchronized(queueLock) {
              if (!disposed.get()) {
                supersededEvents += 1L
                supersededEvents
              } else {
                null
              }
            }
            supersededCount?.let { count ->
              coordinator.updateProcessingTelemetry(supersededCount = count)
            }
          }
        }

        val pendingAfterDrain = synchronized(queueLock) {
          val size = pendingQueue.size
          flushRequested = false
          size
        }
        coordinator.updateProcessingTelemetry(pendingCount = pendingAfterDrain)

        // 2. Export only dirty probes once per drained burst (or explicit flush request).
        activeBatchEpoch = coordinator.currentAnalysisEpoch
        activeBatchGeometryGeneration = coordinator.currentGeometryGeneration
        val batch = coordinator.exportDirtyTracesForAnalysis()
        activeBatch = batch
        if (batch != null) {
          activeBatchEpoch = batch.epoch
          activeBatchGeometryGeneration = batch.geometryGeneration
          val curState = coordinator.uiState.value.processingStatus.workerState
          coordinator.updateProcessingTelemetry(
            workerState = if (curState == LayeredTimeDomainProbeWorkerState.IDLE) {
              LayeredTimeDomainProbeWorkerState.PROCESSING
            } else {
              null
            },
            pendingCount = synchronized(queueLock) { pendingQueue.size },
          )

          // 3. Execute statistical analysis strictly outside recorderLock and all controller locks.
          val entries = ArrayList<Pair<LayeredTimeDomainProbeCoordinator.PendingAnalysisExport, AcousticProbeAnalysisResult>>(
            batch.exports.size,
          )
          for (export in batch.exports) {
            currentCoroutineContext().ensureActive()
            if (disposed.get()) return
            val result = analysisExecutor(export.trace)
            entries.add(export to result)
          }

          currentCoroutineContext().ensureActive()
          if (disposed.get()) return

          // 4. Commit only if epoch, geometry generation, attempt token, config, and sample counts still match.
          val committed = coordinator.commitAnalysisResults(
            LayeredTimeDomainProbeCoordinator.AnalysisBatchResult(
              epoch = batch.epoch,
              geometryGeneration = batch.geometryGeneration,
              revision = batch.revision,
              attemptToken = batch.attemptToken,
              entries = entries,
            ),
          )
          activeBatch = null
          activeBatchEpoch = null
          activeBatchGeometryGeneration = null
          if (committed) {
            batchSucceeded = true
          }
        }

        // 5. Loop if new snapshots or a flush arrived while exporting/analyzing; otherwise park atomically.
        val hasMoreWork = synchronized(queueLock) {
          if (disposed.get()) {
            workerJob = null
            false
          } else if (pendingQueue.isNotEmpty() || flushRequested || coordinator.hasDirtyProbes) {
            true
          } else {
            coordinator.parkWorkerIfIdle(
              batchSucceeded = batchSucceeded,
              drainedAny = drainedAny,
            )
            workerJob = null
            false
          }
        }
        if (!hasMoreWork) {
          return
        }
      }
    } catch (ce: CancellationException) {
      val cancelledJob = currentCoroutineContext()[Job]
      synchronized(queueLock) {
        if (workerJob === cancelledJob) {
          workerJob = null
        }
      }
      throw ce
    } catch (e: Throwable) {
      val failedBatch = activeBatch
      val failedEpoch = failedBatch?.epoch ?: activeBatchEpoch
      val failedGeometryGeneration = failedBatch?.geometryGeneration ?: activeBatchGeometryGeneration
      synchronized(queueLock) {
        val droppedCount = pendingQueue.size.toLong()
        interruptedSamples += droppedCount
        pendingQueue.clear()
        flushRequested = false
        if (!disposed.get()) {
          val msg = e.message?.takeIf { it.isNotBlank() }
            ?: "Unexpected probe worker error (${e::class.simpleName ?: "Exception"})."
          coordinator.markWorkerFailed(
            message = msg,
            interruptedDelta = droppedCount,
            failedBatchEpoch = failedEpoch,
            failedBatchGeometryGeneration = failedGeometryGeneration,
            failedProbeIds = failedBatch?.exports?.map { it.probeId } ?: emptyList(),
          )
        }
        workerJob = null
      }
    } finally {
      synchronized(queueLock) {
        activeWorkers -= 1
      }
    }
  }

  private fun syncParametersFenceLocked(
    parameters: LayeredRelaxationDuctParameters,
    resetIfUnchanged: Boolean,
  ): Boolean = try {
    coordinator.applySessionParametersFence(parameters, resetIfUnchanged = resetIfUnchanged)
    lastCommittedParameters = parameters
    true
  } catch (_: IllegalArgumentException) {
    false
  }
}

/** ViewModel wrapper keeping [LayeredTimeDomainController] and its single probe session alive across configuration changes. */
class LayeredTimeDomainViewModel : ViewModel() {
  val controller: LayeredTimeDomainController = LayeredTimeDomainController(
    coroutineScope = viewModelScope,
  )
  val probeSession: LayeredTimeDomainProbeSession = LayeredTimeDomainProbeSession(
    controller = controller,
  )
  val probeCoordinator: LayeredTimeDomainProbeCoordinator
    get() = probeSession.coordinator

  init {
    controller.attachProbeSession(probeSession)
  }

  override fun onCleared() {
    probeSession.dispose()
    controller.dispose()
    super.onCleared()
  }
}
