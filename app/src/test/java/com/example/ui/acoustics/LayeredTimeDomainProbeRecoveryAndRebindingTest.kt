package com.example.ui.acoustics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.example.physics.acoustics.AcousticProbeAnalysis
import com.example.physics.acoustics.AcousticProbeAnalysisResult
import com.example.physics.acoustics.AcousticProbeConfig
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRecordStatus
import com.example.physics.acoustics.AcousticRecorderState
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.LayeredRelaxationSnapshot
import com.example.physics.acoustics.LayeredRelaxationWaveEngine
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import com.example.ui.theme.FieldLabTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1200dp-xxhdpi")
class LayeredTimeDomainProbeRecoveryAndRebindingTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun createConfig(
    leftLength: Double = 1.2,
    interiorLength: Double = 0.6,
    rightLength: Double = 1.2,
    leftCells: Int = 60,
    interiorCells: Int = 30,
    rightCells: Int = 60,
    interiorDensity: Double = 4.8,
    interiorSpeed: Double = 500.0,
    boundaryConditions: RelaxationAcousticBoundaryConditions =
      RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    pulseAmplitudePa: Double = 20.0,
  ): LayeredTimeDomainConfiguration {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, 2.0e-4, "Air-like")
    val slab = AcousticRelaxationMaterial.singleRelaxation(
      densityKgPerM3 = interiorDensity,
      relaxedSoundSpeedMPerS = interiorSpeed,
      strength = 0.2,
      relaxationTimeSeconds = 2.0e-4,
      label = "Relaxing Slab",
    )
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, leftLength, "Left Reference"),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(slab, interiorLength, "Relaxing Slab")),
      rightReference = LayeredRelaxationReferenceBuffer(air, rightLength, "Right Reference"),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = leftCells,
      interiorLayerCellCounts = listOf(interiorCells),
      rightBufferCellCount = rightCells,
      boundaryConditions = boundaryConditions,
    )
    val initial = if (boundaryConditions.hasRadiatingEnd) {
      LayeredTimeDomainInitialStateSelection.GaussianPulse(
        amplitudePa = pulseAmplitudePa,
        centerMeters = leftLength * 0.5,
        widthMeters = 0.08,
        direction = AcousticPropagationDirection.RIGHT,
        sourceRegionIndex = 0,
      )
    } else {
      LayeredTimeDomainInitialStateSelection.StandingWaveMode(
        modeNumber = 1,
        strainAmplitude = 5.0e-5,
      )
    }
    return LayeredTimeDomainConfiguration(parameters = params, initialStateSelection = initial)
  }

  private fun newTdController(
    dispatcher: CoroutineDispatcher,
    config: LayeredTimeDomainConfiguration = createConfig(),
  ): LayeredTimeDomainController =
    LayeredTimeDomainController(
      initialConfiguration = config,
      coroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
      computeDispatcher = dispatcher,
      mainDispatcher = dispatcher,
    )

  private fun generateSnapshots(
    config: LayeredTimeDomainConfiguration,
    count: Int,
    dt: Double = 2.0e-5,
  ): List<LayeredRelaxationSnapshot> {
    val engine = LayeredRelaxationWaveEngine(config.parameters, config.buildInitialState())
    val list = ArrayList<LayeredRelaxationSnapshot>(count)
    repeat(count) {
      assertTrue(engine.step(dt))
      list.add(engine.snapshot())
    }
    return list
  }

  private fun syntheticEvent(
    seq: Long,
    gen: Long,
    config: LayeredTimeDomainConfiguration,
    snapshot: LayeredRelaxationSnapshot,
    reason: LayeredTimeDomainPublicationReason = LayeredTimeDomainPublicationReason.FRAME_DRAIN,
  ): LayeredTimeDomainSnapshotEvent =
    LayeredTimeDomainSnapshotEvent(
      sequenceNumber = seq,
      generation = gen,
      configuration = config,
      snapshot = snapshot,
      reason = reason,
    )

  private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    while (System.nanoTime() < deadline) {
      if (predicate()) return
      Thread.onSpinWait()
      Thread.yield()
    }
    assertTrue("Timed out waiting for condition", predicate())
  }

  private fun contentDescriptionOf(tag: String, useUnmergedTree: Boolean = false): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = useUnmergedTree)
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString(" ")

  private fun stateDescriptionOf(tag: String): String =
    composeTestRule.onNodeWithTag(tag)
      .fetchSemanticsNode()
      .config[SemanticsProperties.StateDescription]

  private fun assertStateInvariants(session: LayeredTimeDomainProbeSession) {
    val state = session.coordinator.uiState.value
    val ps = state.processingStatus
    if (session.isDisposed) {
      assertEquals(LayeredTimeDomainProbeWorkerState.SHUTDOWN, ps.workerState)
      assertFalse(ps.canRetryAnalysis)
    }
    if (ps.workerState == LayeredTimeDomainProbeWorkerState.FAILED) {
      assertFalse("FAILED worker must surface error message", ps.workerErrorMessage.isNullOrBlank())
      assertTrue(
        "FAILED worker with stale probes must never report CURRENT",
        ps.staleProbeIds.isEmpty() || ps.analysisFreshness != LayeredTimeDomainProbeAnalysisFreshness.CURRENT,
      )
    }
    if (ps.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE) {
      assertTrue(ps.analysisFreshness != LayeredTimeDomainProbeAnalysisFreshness.CURRENT)
    }
    for (probe in state.probes) {
      if (!probe.isResolved) {
        assertFalse("OUT_OF_DOMAIN probe '${probe.id}' must stay disabled", probe.config.enabled)
        assertEquals("OUT_OF_DOMAIN probe '${probe.id}' must have 0 samples", 0, probe.sampleCount)
        assertFalse(probe.isReboundDisabled)
      }
      if (probe.isReboundDisabled) {
        assertTrue(probe.isResolved)
        assertFalse(probe.config.enabled)
      }
    }
    assertTrue(session.pendingQueueSize <= session.maxPendingEvents)
    assertTrue(session.maxObservedConcurrentWorkers <= 1)
  }

  // --- A. Empty-queue worker failure recovery ---

  @Test
  fun emptyQueueWorkerFailure_retryFromIdleStoppedRecordingRestoresMultipleProbesWithoutAutoResume() {
    val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g1-empty") }
    val workerDispatcher = exec.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(workerDispatcher, config)

    val failAnalysis = AtomicBoolean(true)
    val analysisCalls = AtomicInteger(0)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        analysisCalls.incrementAndGet()
        if (failAnalysis.get()) {
          throw IllegalStateException("Analysis failure on empty queue")
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic 1", 0.5)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p2", "Mic 2", 1.5)).isValid)
      session.coordinator.startRecording()

      val snap = generateSnapshots(config, 1).single()
      val simTimeBefore = td.latestSnapshot.timeSeconds
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap))

      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED }
      assertEquals(0, session.pendingQueueSize)

      // Move explicitly to STOPPED while simulation is idle and queue is empty.
      // (stopRecording schedules a flush which also fails while failAnalysis == true.)
      val callsBeforeStop = analysisCalls.get()
      session.coordinator.stopRecording()
      awaitCondition {
        analysisCalls.get() > callsBeforeStop &&
          session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED
      }

      val failed = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.STOPPED, failed.recorderState)
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, failed.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, failed.processingStatus.analysisFreshness)
      assertEquals(setOf("p1", "p2"), failed.processingStatus.staleProbeIds)
      assertTrue(failed.processingStatus.canRetryAnalysis)
      assertFalse(failed.processingStatus.isRetryingAnalysis)
      assertTrue(failed.probes.all { it.isAnalysisStale })
      assertEquals(1, failed.probes.first { it.id == "p1" }.sampleCount)
      assertEquals(1, failed.probes.first { it.id == "p2" }.sampleCount)
      assertEquals(simTimeBefore, td.latestSnapshot.timeSeconds, 0.0)
      assertStateInvariants(session)

      val revisionBeforeRetry = failed.processingStatus.analysisRevision
      val geomGenBeforeRetry = failed.geometryGeneration

      // Worker recovers; explicit Retry Analysis runs from STOPPED + idle with ZERO new snapshots.
      failAnalysis.set(false)
      assertTrue(session.coordinator.retryAnalysis())

      awaitCondition {
        session.coordinator.uiState.value.processingStatus.let {
          it.workerState == LayeredTimeDomainProbeWorkerState.IDLE &&
            it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT &&
            !it.isRetryingAnalysis
        }
      }

      val recovered = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.STOPPED, recovered.recorderState) // never auto-resumed
      assertEquals(geomGenBeforeRetry, recovered.geometryGeneration)
      assertEquals(revisionBeforeRetry, recovered.processingStatus.completedAnalysisRevision)
      assertEquals(1L, recovered.processingStatus.retryAttemptCount)
      assertTrue(recovered.processingStatus.staleProbeIds.isEmpty())
      assertFalse(recovered.processingStatus.canRetryAnalysis)
      assertNull(recovered.processingStatus.workerErrorMessage)
      assertEquals(simTimeBefore, td.latestSnapshot.timeSeconds, 0.0)
      for (id in listOf("p1", "p2")) {
        val entry = recovered.probes.first { it.id == id }
        assertFalse(entry.isAnalysisStale)
        assertEquals(1, entry.sampleCount)
        assertEquals(1L, entry.totalRecordedCount)
        val trace = entry.cachedTrace!!
        assertEquals(snap.timeSeconds, trace.timeAt(0), 0.0)
        assertEquals(AcousticProbeAnalysis.analyze(trace), entry.analysisResult)
      }
      assertStateInvariants(session)
    } finally {
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      exec.shutdownNow()
    }
  }

  @Test
  fun retryFailureStaysVisibleAndRecoverableUntilSubsequentRetrySucceeds() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val td = newTdController(dispatcher, config)
    val failureMode = AtomicInteger(1) // 1 = initial fail, 2 = retry #1 fail, 0 = succeed

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      analysisExecutor = { trace ->
        when (failureMode.get()) {
          1 -> throw IllegalStateException("Initial failure")
          2 -> throw IllegalStateException("Retry attempt failed")
          else -> AcousticProbeAnalysis.analyze(trace)
        }
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      val snap = generateSnapshots(config, 1).single()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap))
      advanceUntilIdle()

      assertEquals("Initial failure", session.coordinator.uiState.value.processingStatus.workerErrorMessage)
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, session.coordinator.uiState.value.processingStatus.workerState)

      // First retry also fails -> remains FAILED, STALE, visible, recoverable.
      failureMode.set(2)
      assertTrue(session.coordinator.retryAnalysis())
      advanceUntilIdle()

      val afterFailedRetry = session.coordinator.uiState.value.processingStatus
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, afterFailedRetry.workerState)
      assertEquals("Retry attempt failed", afterFailedRetry.workerErrorMessage)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, afterFailedRetry.analysisFreshness)
      assertTrue(afterFailedRetry.canRetryAnalysis)
      assertFalse(afterFailedRetry.isRetryingAnalysis)
      assertEquals(1L, afterFailedRetry.retryAttemptCount)
      assertEquals(1, session.coordinator.uiState.value.probes[0].sampleCount)

      // Second retry succeeds -> CURRENT & IDLE, zero duplicate samples.
      failureMode.set(0)
      assertTrue(session.coordinator.retryAnalysis())
      advanceUntilIdle()

      val afterSuccess = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.PAUSED, afterSuccess.recorderState)
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, afterSuccess.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, afterSuccess.processingStatus.analysisFreshness)
      assertNull(afterSuccess.processingStatus.workerErrorMessage)
      assertEquals(2L, afterSuccess.processingStatus.retryAttemptCount)
      assertEquals(1, afterSuccess.probes[0].sampleCount)
      assertEquals(1L, afterSuccess.probes[0].totalRecordedCount)
      assertEquals(
        AcousticProbeAnalysis.analyze(afterSuccess.probes[0].cachedTrace!!),
        afterSuccess.probes[0].analysisResult,
      )
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  // --- B. Recovery races & fencing ---

  @Test
  fun duplicateRetryAndPostSuccessRetry_areRejectedWithZeroDuplicateAnalysis() {
    val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g1-dup") }
    val workerDispatcher = exec.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(workerDispatcher, config)

    val failFirst = AtomicBoolean(true)
    val retryEntered = CountDownLatch(1)
    val releaseRetry = CountDownLatch(1)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        if (failFirst.getAndSet(false)) {
          throw IllegalStateException("Transient error")
        }
        retryEntered.countDown()
        assertTrue(releaseRetry.await(5, TimeUnit.SECONDS))
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      val snap = generateSnapshots(config, 1).single()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap))
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED }

      // Launch one retry; duplicate retries while active must be rejected.
      assertTrue(session.coordinator.retryAnalysis())
      assertTrue(retryEntered.await(5, TimeUnit.SECONDS))
      assertTrue(session.coordinator.uiState.value.processingStatus.isRetryingAnalysis)
      assertFalse(session.coordinator.uiState.value.processingStatus.canRetryAnalysis)
      assertFalse(session.coordinator.retryAnalysis())
      assertFalse(session.coordinator.retryAnalysis())
      assertEquals(1L, session.coordinator.uiState.value.processingStatus.retryAttemptCount)

      releaseRetry.countDown()
      awaitCondition {
        session.coordinator.uiState.value.processingStatus.let {
          it.workerState == LayeredTimeDomainProbeWorkerState.IDLE &&
            it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT
        }
      }

      val runsAfterSuccess = session.coordinator.uiState.value.processingStatus.analysisRunCount
      // Duplicate retry on an already-CURRENT unchanged revision must return false.
      assertFalse(session.coordinator.retryAnalysis())
      assertEquals(1L, session.coordinator.uiState.value.processingStatus.retryAttemptCount)
      assertEquals(runsAfterSuccess, session.coordinator.uiState.value.processingStatus.analysisRunCount)
      assertEquals(1, session.maxObservedConcurrentWorkers)
    } finally {
      releaseRetry.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      exec.shutdownNow()
    }
  }

  @Test
  fun retryVsStopClearResetGeometryAndDisposal_fencesStaleCompletions() {
    // 1. Retry vs Clear (onSimulationReset)
    run {
      val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g1-rclear") }
      val d = exec.asCoroutineDispatcher()
      val config = createConfig()
      val td = newTdController(d, config)
      val failFirst = AtomicBoolean(true)
      val entered = CountDownLatch(1)
      val release = CountDownLatch(1)
      val session = LayeredTimeDomainProbeSession(
        controller = td,
        workerDispatcher = d,
        analysisExecutor = { trace ->
          if (failFirst.getAndSet(false)) throw IllegalStateException("fail")
          entered.countDown()
          assertTrue(release.await(5, TimeUnit.SECONDS))
          AcousticProbeAnalysis.analyze(trace)
        },
      )
      try {
        assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
        session.coordinator.startRecording()
        session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, generateSnapshots(config, 1).single()))
        awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED }

        assertTrue(session.coordinator.retryAnalysis())
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        session.coordinator.onSimulationReset()
        release.countDown()
        awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE }

        assertEquals(0, session.coordinator.uiState.value.probes[0].sampleCount)
        assertEquals(AcousticProbeAnalysisResult.Empty, session.coordinator.uiState.value.probes[0].analysisResult)
        assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, session.coordinator.uiState.value.processingStatus.analysisFreshness)
        assertFalse(session.coordinator.uiState.value.processingStatus.isRetryingAnalysis)
      } finally {
        release.countDown()
        session.dispose()
        td.dispose()
        d.close()
        exec.shutdownNow()
      }
    }

    // 2. Retry vs Stop, Reset, and Geometry Replacement
    run {
      val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g1-rgeom") }
      val d = exec.asCoroutineDispatcher()
      val config = createConfig()
      val shrunk = createConfig(leftLength = 0.8, interiorLength = 0.4, rightLength = 0.8, leftCells = 40, interiorCells = 20, rightCells = 40)
      val td = newTdController(d, config)
      val failCount = AtomicInteger(1)
      val entered = AtomicReference(CountDownLatch(1))
      val release = AtomicReference(CountDownLatch(1))
      val session = LayeredTimeDomainProbeSession(
        controller = td,
        workerDispatcher = d,
        analysisExecutor = { trace ->
          if (failCount.getAndDecrement() > 0) throw IllegalStateException("fail")
          entered.get().countDown()
          assertTrue(release.get().await(5, TimeUnit.SECONDS))
          AcousticProbeAnalysis.analyze(trace)
        },
      )
      try {
        assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
        val snaps = generateSnapshots(config, 2)

        // Retry followed by Stop (must still complete cleanly to CURRENT in STOPPED state)
        session.coordinator.startRecording()
        session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]))
        awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED }
        assertTrue(session.coordinator.retryAnalysis())
        assertTrue(entered.get().await(5, TimeUnit.SECONDS))
        session.coordinator.stopRecording()
        assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
        release.get().countDown()
        awaitCondition {
          session.coordinator.uiState.value.processingStatus.let {
            it.workerState == LayeredTimeDomainProbeWorkerState.IDLE &&
              it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT
          }
        }
        assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)

        // Retry followed by controller Reset
        failCount.set(1)
        entered.set(CountDownLatch(1))
        release.set(CountDownLatch(1))
        session.coordinator.startRecording()
        session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]))
        awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED }
        assertTrue(session.coordinator.retryAnalysis())
        assertTrue(entered.get().await(5, TimeUnit.SECONDS))
        session.handleSnapshotEvent(
          syntheticEvent(
            seq = session.lastProcessedSequenceNumber + 1L,
            gen = session.lastProcessedGenerationNumber + 1L,
            config = config,
            snapshot = LayeredRelaxationWaveEngine(config.parameters, config.buildInitialState()).snapshot(),
            reason = LayeredTimeDomainPublicationReason.RESET,
          ),
        )
        release.get().countDown()
        awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE }
        assertEquals(0, session.coordinator.uiState.value.probes[0].sampleCount)
        assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, session.coordinator.uiState.value.processingStatus.analysisFreshness)

        // Retry followed by Geometry Replacement
        failCount.set(1)
        entered.set(CountDownLatch(1))
        release.set(CountDownLatch(1))
        val genBefore = session.coordinator.uiState.value.geometryGeneration
        session.coordinator.resumeRecording()
        session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, config, snaps[0]))
        awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED }
        assertTrue(session.coordinator.retryAnalysis())
        assertTrue(entered.get().await(5, TimeUnit.SECONDS))
        session.handleSnapshotEvent(
          syntheticEvent(
            seq = session.lastProcessedSequenceNumber + 1L,
            gen = session.lastProcessedGenerationNumber + 1L,
            config = shrunk,
            snapshot = LayeredRelaxationWaveEngine(shrunk.parameters, shrunk.buildInitialState()).snapshot(),
            reason = LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED,
          ),
        )
        release.get().countDown()
        awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE }
        assertEquals(genBefore + 1L, session.coordinator.uiState.value.geometryGeneration)
        assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
        assertEquals(0, session.coordinator.uiState.value.probes[0].sampleCount)
        assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, session.coordinator.uiState.value.processingStatus.analysisFreshness)
      } finally {
        release.get().countDown()
        session.dispose()
        td.dispose()
        d.close()
        exec.shutdownNow()
      }
    }

    // 3. Retry followed by Disposal
    run {
      val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g1-rdisp") }
      val d = exec.asCoroutineDispatcher()
      val config = createConfig()
      val td = newTdController(d, config)
      val failFirst = AtomicBoolean(true)
      val entered = CountDownLatch(1)
      val release = CountDownLatch(1)
      val session = LayeredTimeDomainProbeSession(
        controller = td,
        workerDispatcher = d,
        analysisExecutor = { trace ->
          if (failFirst.getAndSet(false)) throw IllegalStateException("fail")
          entered.countDown()
          try {
            release.await(5, TimeUnit.SECONDS)
          } catch (_: InterruptedException) {
            // Expected on cancel.
          }
          AcousticProbeAnalysis.analyze(trace)
        },
      )
      try {
        assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
        session.coordinator.startRecording()
        session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, generateSnapshots(config, 1).single()))
        awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED }

        assertTrue(session.coordinator.retryAnalysis())
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        session.dispose()
        val afterDispose = session.coordinator.uiState.value
        assertEquals(LayeredTimeDomainProbeWorkerState.SHUTDOWN, afterDispose.processingStatus.workerState)
        assertFalse(session.coordinator.retryAnalysis())
        release.countDown()
        assertEquals(afterDispose, session.coordinator.uiState.value)
        assertStateInvariants(session)
      } finally {
        release.countDown()
        session.dispose()
        td.dispose()
        d.close()
        exec.shutdownNow()
      }
    }
  }

  @Test
  fun oldAttemptCompletionAfterRetry_isRejectedByAttemptTokenFence() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val td = newTdController(dispatcher, config)
    val session = LayeredTimeDomainProbeSession(td)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      val snap = generateSnapshots(config, 1).single()
      assertTrue(session.coordinator.recordSnapshotDeferredAnalysis(snap, session.coordinator.currentAnalysisEpoch, session.coordinator.currentGeometryGeneration)!!.recorded)

      // Export batch #1 (attemptToken = 1), simulate worker failure bumping activeAttemptToken.
      val staleBatch = session.coordinator.exportDirtyTracesForAnalysis()!!
      session.coordinator.markWorkerFailed(
        message = "First attempt failed",
        failedBatchEpoch = staleBatch.epoch,
        failedBatchGeometryGeneration = staleBatch.geometryGeneration,
        failedProbeIds = staleBatch.exports.map { it.probeId },
      )

      // Stale completion from attempt #1 MUST be rejected (same epoch, geomGen, and revision!).
      val committedOld = session.coordinator.commitAnalysisResults(
        LayeredTimeDomainProbeCoordinator.AnalysisBatchResult(
          epoch = staleBatch.epoch,
          geometryGeneration = staleBatch.geometryGeneration,
          revision = staleBatch.revision,
          attemptToken = staleBatch.attemptToken,
          entries = staleBatch.exports.map { it to AcousticProbeAnalysisResult.Empty },
        ),
      )
      assertFalse(committedOld)
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, session.coordinator.uiState.value.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, session.coordinator.uiState.value.processingStatus.analysisFreshness)

      // Explicit retry succeeds and publishes exact analysis.
      assertTrue(session.coordinator.retryAnalysis())
      advanceUntilIdle()
      val recovered = session.coordinator.uiState.value
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, recovered.processingStatus.analysisFreshness)
      val expected = AcousticProbeAnalysis.analyze(recovered.probes[0].cachedTrace!!)
      assertEquals(expected, recovered.probes[0].analysisResult)

      // Even after recovery, late old-attempt completion cannot overwrite CURRENT analysis with Empty.
      val lateOverwrite = session.coordinator.commitAnalysisResults(
        LayeredTimeDomainProbeCoordinator.AnalysisBatchResult(
          epoch = staleBatch.epoch,
          geometryGeneration = staleBatch.geometryGeneration,
          revision = staleBatch.revision,
          attemptToken = staleBatch.attemptToken,
          entries = staleBatch.exports.map { it to AcousticProbeAnalysisResult.Empty },
        ),
      )
      assertFalse(lateOverwrite)
      assertEquals(expected, session.coordinator.uiState.value.probes[0].analysisResult)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun retryWhenOverloadedAndFailed_preservesOverloadedStateUntilExplicitResume() {
    val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g1-ovl") }
    val workerDispatcher = exec.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(workerDispatcher, config)

    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    val failFirst = AtomicBoolean(true)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      maxPendingEvents = 1,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        if (failFirst.getAndSet(false)) {
          entered.countDown()
          assertTrue(release.await(5, TimeUnit.SECONDS))
          throw IllegalStateException("Failure while overloaded")
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      val snaps = generateSnapshots(config, 3)

      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]))
      assertTrue(entered.await(5, TimeUnit.SECONDS))
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1])) // fills cap 1
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[2])) // triggers OVERLOADED
      assertTrue(session.coordinator.uiState.value.processingStatus.overloaded)

      release.countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED }
      assertTrue(session.coordinator.uiState.value.processingStatus.overloaded)

      // Retry fixes stale statistics while KEEPING overloaded=true and workerState=OVERLOADED.
      assertTrue(session.coordinator.retryAnalysis())
      awaitCondition {
        session.coordinator.uiState.value.processingStatus.let {
          it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT &&
            !it.isRetryingAnalysis &&
            it.workerState == LayeredTimeDomainProbeWorkerState.OVERLOADED
        }
      }
      val afterRetry = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.PAUSED, afterRetry.recorderState)
      assertTrue(afterRetry.processingStatus.overloaded)
      assertEquals(LayeredTimeDomainProbeWorkerState.OVERLOADED, afterRetry.processingStatus.workerState)

      // Explicit Resume clears overload cleanly.
      session.coordinator.resumeRecording()
      assertFalse(session.coordinator.uiState.value.processingStatus.overloaded)
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, session.coordinator.uiState.value.processingStatus.workerState)
    } finally {
      release.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      exec.shutdownNow()
    }
  }

  // --- C. Domain shrink and expansion qualification ---

  @Test
  fun domainShrinkPartialExpandBoundaryExpandAndFullExpand_preservesCoordinatesAndRequiresExplicitEnable() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config30 = createConfig(leftLength = 1.2, interiorLength = 0.6, rightLength = 1.2, leftCells = 60, interiorCells = 30, rightCells = 60)
    val config20 = createConfig(leftLength = 0.8, interiorLength = 0.4, rightLength = 0.8, leftCells = 40, interiorCells = 20, rightCells = 40)
    val config24 = createConfig(leftLength = 0.8, interiorLength = 0.4, rightLength = 1.2, leftCells = 40, interiorCells = 20, rightCells = 60)
    val config25 = createConfig(leftLength = 0.8, interiorLength = 0.4, rightLength = 1.3, leftCells = 40, interiorCells = 20, rightCells = 65)
    val td = newTdController(dispatcher, config30)
    val session = LayeredTimeDomainProbeSession(td)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("leftBuf", "Left Buf", 0.4)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("iface", "Iface", 1.2)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("slab", "Slab", 1.5)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("far", "Far 2.5", 2.5)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("end", "Right Edge", 3.0)).isValid)

      // 1. Shrink to 2.0 m: far (2.5) and end (3.0) become OUT_OF_DOMAIN & disabled; coords untouched.
      assertTrue(td.applyConfiguration(config20))
      val s20 = session.coordinator.uiState.value
      assertEquals(2.0, s20.domainLengthMeters, 0.0)
      assertEquals(LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN, s20.probes.first { it.id == "far" }.resolutionStatus)
      assertEquals(2.5, s20.probes.first { it.id == "far" }.positionMeters, 0.0)
      assertFalse(s20.probes.first { it.id == "far" }.config.enabled)
      assertFalse(s20.probes.first { it.id == "far" }.isReboundDisabled)
      assertEquals(LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN, s20.probes.first { it.id == "end" }.resolutionStatus)
      assertEquals(3.0, s20.probes.first { it.id == "end" }.positionMeters, 0.0)
      assertTrue(s20.probes.first { it.id == "leftBuf" }.isActive)
      assertStateInvariants(session)

      // 2. Partial expand to 2.4 m: still does not reach 2.5 m or 3.0 m.
      assertTrue(td.applyConfiguration(config24))
      val s24 = session.coordinator.uiState.value
      assertEquals(LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN, s24.probes.first { it.id == "far" }.resolutionStatus)
      assertEquals(LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN, s24.probes.first { it.id == "end" }.resolutionStatus)
      assertEquals(2.5, s24.probes.first { it.id == "far" }.positionMeters, 0.0)
      assertEquals(3.0, s24.probes.first { it.id == "end" }.positionMeters, 0.0)

      // 3. Exact boundary expand to 2.5 m: far (2.5) rebinds at right domain boundary, remains disabled!
      assertTrue(td.applyConfiguration(config25))
      val s25 = session.coordinator.uiState.value
      val farAtEdge = s25.probes.first { it.id == "far" }
      assertEquals(LayeredTimeDomainProbeResolutionStatus.BOUND, farAtEdge.resolutionStatus)
      assertEquals(2.5, farAtEdge.positionMeters, 0.0)
      assertFalse(farAtEdge.config.enabled)
      assertTrue(farAtEdge.isReboundDisabled)
      assertTrue(farAtEdge.location!!.isAtRightDomainBoundary)
      assertEquals(LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN, s25.probes.first { it.id == "end" }.resolutionStatus)

      // 4. Full expand to 3.0 m: both rebound, BOTH remain disabled until explicit enable.
      assertTrue(td.applyConfiguration(config30))
      val s30 = session.coordinator.uiState.value
      val farRebound = s30.probes.first { it.id == "far" }
      val endRebound = s30.probes.first { it.id == "end" }
      assertEquals(LayeredTimeDomainProbeResolutionStatus.BOUND, farRebound.resolutionStatus)
      assertEquals(LayeredTimeDomainProbeResolutionStatus.BOUND, endRebound.resolutionStatus)
      assertFalse(farRebound.config.enabled)
      assertFalse(endRebound.config.enabled)
      assertTrue(farRebound.isReboundDisabled)
      assertTrue(endRebound.isReboundDisabled)
      assertEquals(2.5, farRebound.positionMeters, 0.0)
      assertEquals(3.0, endRebound.positionMeters, 0.0)
      assertFalse(farRebound.location!!.isAtRightDomainBoundary)
      assertTrue(endRebound.location!!.isAtRightDomainBoundary)

      // Recording with explicit start records ZERO samples for rebound-disabled probes.
      session.coordinator.startRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(1, session.coordinator.uiState.value.probes.first { it.id == "leftBuf" }.sampleCount)
      assertEquals(0, session.coordinator.uiState.value.probes.first { it.id == "far" }.sampleCount)
      assertEquals(0, session.coordinator.uiState.value.probes.first { it.id == "end" }.sampleCount)

      // Explicit re-enable clears isReboundDisabled and records normally.
      assertTrue(session.coordinator.setProbeEnabled("far", true).isValid)
      assertFalse(session.coordinator.uiState.value.probes.first { it.id == "far" }.isReboundDisabled)
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(1, session.coordinator.uiState.value.probes.first { it.id == "far" }.sampleCount)
      assertEquals(0, session.coordinator.uiState.value.probes.first { it.id == "end" }.sampleCount)

      // Repeated shrink/expand churn preserves exact coordinates and rebound-disabled state.
      repeat(3) {
        assertTrue(td.applyConfiguration(config20))
        assertEquals(LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN, session.coordinator.uiState.value.probes.first { it.id == "far" }.resolutionStatus)
        assertFalse(session.coordinator.uiState.value.probes.first { it.id == "far" }.isReboundDisabled)
        assertTrue(td.applyConfiguration(config30))
        val f = session.coordinator.uiState.value.probes.first { it.id == "far" }
        assertEquals(LayeredTimeDomainProbeResolutionStatus.BOUND, f.resolutionStatus)
        assertEquals(2.5, f.positionMeters, 0.0)
        assertFalse(f.config.enabled)
        assertTrue(f.isReboundDisabled)
      }
      assertStateInvariants(session)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun geometryChangePreservingCoordinate_updatesMaterialAndBoundaryContextWithoutClamping() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    // At x = 1.2 m:
    // cfgInterface: left = 1.2, slab = 0.6, right = 1.2 -> exact material interface #0
    val cfgInterface = createConfig(leftLength = 1.2, interiorLength = 0.6, rightLength = 1.2, leftCells = 60, interiorCells = 30, rightCells = 60)
    // cfgSlab: left = 0.8, slab = 1.0, right = 1.2 -> interior relaxing slab
    val cfgSlab = createConfig(leftLength = 0.8, interiorLength = 1.0, rightLength = 1.2, leftCells = 40, interiorCells = 50, rightCells = 60)
    // cfgLeftBuf: left = 1.6, slab = 0.6, right = 0.8 -> left reference buffer
    val cfgLeftBuf = createConfig(leftLength = 1.6, interiorLength = 0.6, rightLength = 0.8, leftCells = 80, interiorCells = 30, rightCells = 40)

    val td = newTdController(dispatcher, cfgInterface)
    val session = LayeredTimeDomainProbeSession(td)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("ctx", "Context", 1.2)).isValid)
      val loc1 = session.coordinator.uiState.value.probes[0].location!!
      assertTrue(loc1.isAtMaterialInterface)
      assertEquals(0, loc1.interfaceIndex)

      assertTrue(td.applyConfiguration(cfgSlab))
      val p2 = session.coordinator.uiState.value.probes[0]
      assertEquals(1.2, p2.positionMeters, 0.0)
      assertEquals(LayeredTimeDomainProbeResolutionStatus.BOUND, p2.resolutionStatus)
      val loc2 = p2.location!!
      assertFalse(loc2.isReferenceBuffer)
      assertFalse(loc2.isAtMaterialInterface)
      assertEquals(1, loc2.regionIndex)
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)

      assertTrue(td.applyConfiguration(cfgLeftBuf))
      val p3 = session.coordinator.uiState.value.probes[0]
      assertEquals(1.2, p3.positionMeters, 0.0)
      val loc3 = p3.location!!
      assertTrue(loc3.isReferenceBuffer)
      assertFalse(loc3.isAtMaterialInterface)
      assertEquals(0, loc3.regionIndex)
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  // --- D. Combined state-machine qualification ---

  @Test
  fun combinedStateMachineLifecycle_enforcesAllInvariantsAndRejectsInvalidTransitions() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val cfgLong = createConfig()
    val cfgShort = createConfig(leftLength = 0.8, interiorLength = 0.4, rightLength = 0.8, leftCells = 40, interiorCells = 20, rightCells = 40)
    val td = newTdController(dispatcher, cfgLong)
    val failFlag = AtomicBoolean(false)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      maxPendingEvents = 4,
      analysisExecutor = { trace ->
        if (failFlag.get()) throw IllegalStateException("SM failure")
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      // STOPPED + empty
      assertStateInvariants(session)
      assertFalse(session.coordinator.retryAnalysis())

      // Add BOUND+enabled and BOUND+disabled
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Active", 0.5, enabled = true)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p2", "ManualOff", 0.9, enabled = false)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p3", "Far", 2.5, enabled = true)).isValid)
      assertStateInvariants(session)

      // Shrink -> p3 OUT_OF_DOMAIN+disabled; attempting to enable must fail.
      assertTrue(td.applyConfiguration(cfgShort))
      assertTrue(session.coordinator.setProbeEnabled("p3", true).isInvalid)
      assertStateInvariants(session)

      // Expand -> p3 BOUND+rebound-disabled; must stay disabled on expand.
      assertTrue(td.applyConfiguration(cfgLong))
      assertTrue(session.coordinator.uiState.value.probes.first { it.id == "p3" }.isReboundDisabled)
      assertStateInvariants(session)

      // Record -> CURRENT
      session.coordinator.startRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, session.coordinator.uiState.value.processingStatus.analysisFreshness)
      assertStateInvariants(session)

      // Fail worker -> FAILED + STALE + PAUSED
      failFlag.set(true)
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, session.coordinator.uiState.value.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, session.coordinator.uiState.value.processingStatus.analysisFreshness)
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      assertStateInvariants(session)

      // Explicit retry -> CURRENT + IDLE (stays PAUSED)
      failFlag.set(false)
      assertTrue(session.coordinator.retryAnalysis())
      advanceUntilIdle()
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, session.coordinator.uiState.value.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, session.coordinator.uiState.value.processingStatus.analysisFreshness)
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      assertStateInvariants(session)

      // Reset -> INVALIDATED, never auto-resumes
      session.coordinator.resumeRecording()
      td.reset()
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, session.coordinator.uiState.value.processingStatus.analysisFreshness)
      assertStateInvariants(session)

      // Dispose -> SHUTDOWN, rejects retry and snapshots
      session.dispose()
      assertFalse(session.coordinator.retryAnalysis())
      val before = session.coordinator.uiState.value
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, cfgLong, generateSnapshots(cfgLong, 1).single()))
      assertEquals(before, session.coordinator.uiState.value)
      assertStateInvariants(session)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  // --- E. Production dispatcher guarantee verification ---

  @Test
  fun productionDefaultDispatcher_usesDispatchersDefaultWithLimitedParallelismAndNoOverlap() {
    val td = LayeredTimeDomainController()
    val session = LayeredTimeDomainProbeSession(controller = td)
    try {
      // Accurately document and verify: production computeDispatcher defaults to Dispatchers.Default,
      // NOT a permanently pinned single OS thread. Sequentiality is enforced via limitedParallelism(1).
      assertEquals(Dispatchers.Default, td.probeWorkerDispatcher)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()

      val snaps = generateSnapshots(td.uiState.value.configuration, 8)
      snaps.forEach { snap ->
        session.handleSnapshotEvent(
          syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, td.uiState.value.configuration, snap),
        )
      }
      awaitCondition {
        session.coordinator.uiState.value.processingStatus.let {
          it.recordedSampleEventCount == 8L &&
            it.workerState == LayeredTimeDomainProbeWorkerState.IDLE &&
            it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT
        }
      }
      assertEquals(1, session.maxObservedConcurrentWorkers)
      assertEquals(8, session.coordinator.uiState.value.probes[0].sampleCount)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  // --- F. UI & Accessibility at 320dp ---

  @Test
  fun panelUi_retryAvailableInProgressAndHiddenWhenCurrent_at320dp() {
    val params = createConfig().parameters
    val probe = LayeredTimeDomainProbeEntry(
      config = AcousticProbeConfig("p1", "Mic", 0.6),
      location = null,
      resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
      sampleCount = 3,
      totalRecordedCount = 3L,
      isAnalysisStale = true,
    )
    val telemetry = LayeredTimeDomainProbeTelemetry(
      sampleCapacityPerProbe = 512,
      minSampleIntervalSeconds = 0.0,
      totalRegisteredProbeCount = 1,
      boundProbeCount = 1,
      activeProbeCount = 1,
      lastRecordStatus = AcousticRecordStatus.RECORDED,
    )
    val failedUi = LayeredTimeDomainProbeUiState(
      domainLengthMeters = params.totalComputationalLengthMeters,
      geometryGeneration = 1L,
      recorderState = AcousticRecorderState.STOPPED,
      probes = listOf(probe),
      selectedProbeId = "p1",
      telemetry = telemetry,
      processingStatus = LayeredTimeDomainProbeProcessingStatus(
        workerState = LayeredTimeDomainProbeWorkerState.FAILED,
        analysisFreshness = LayeredTimeDomainProbeAnalysisFreshness.STALE,
        workerErrorMessage = "Worker analysis crashed.",
        staleProbeIds = setOf("p1"),
        isRetryingAnalysis = false,
      ),
    )

    val retryClicks = AtomicInteger(0)
    val uiRef = androidx.compose.runtime.mutableStateOf(failedUi)
    composeTestRule.setContent {
      FieldLabTheme {
        Box(modifier = Modifier.width(320.dp)) {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            LayeredTimeDomainProbePanelContent(
              uiState = uiRef.value,
              onAddProbe = { LayeredTimeDomainValidationResult.Valid(it) },
              onReplaceProbe = { LayeredTimeDomainValidationResult.Valid(it) },
              onSetProbeEnabled = { _, _ -> LayeredTimeDomainValidationResult.Valid(probe.config) },
              onRemoveProbe = { true },
              onSelectProbe = { true },
              onStartRecording = {},
              onPauseRecording = {},
              onResumeRecording = {},
              onStopRecording = {},
              onClearSamples = {},
              onRetryAnalysis = { retryClicks.incrementAndGet() },
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    // 1. FAILED + STALE -> Retry Analysis visible, enabled, accessible.
    composeTestRule.onNodeWithTag("probe_retry_analysis_button")
      .assertIsEnabled()
      .assertContentDescriptionContains("Retry statistical analysis for 1 stale probe", substring = true)
    assertEquals("Available", stateDescriptionOf("probe_retry_analysis_button"))
    composeTestRule.onNodeWithTag("probe_stale_badge_p1", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithTag("probe_stats_freshness_badge")
      .assertTextContains("failed; retry analysis", substring = true)

    composeTestRule.onNodeWithTag("probe_retry_analysis_button").performSemanticsAction(SemanticsActions.OnClick)
    assertEquals(1, retryClicks.get())

    // 2. Retry in progress -> button disabled, shows Retrying Analysis… & status text.
    uiRef.value = failedUi.let {
      LayeredTimeDomainProbeUiState(
        domainLengthMeters = it.domainLengthMeters,
        geometryGeneration = it.geometryGeneration,
        recorderState = it.recorderState,
        probes = it.probes,
        selectedProbeId = it.selectedProbeId,
        telemetry = it.telemetry,
        processingStatus = it.processingStatus.copy(
          workerState = LayeredTimeDomainProbeWorkerState.PROCESSING,
          workerErrorMessage = null,
          isRetryingAnalysis = true,
          retryAttemptCount = 1L,
        ),
      )
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("probe_retry_analysis_button")
      .assertIsNotEnabled()
      .assertTextContains("Retrying Analysis", substring = true)
    assertEquals("In progress", stateDescriptionOf("probe_retry_analysis_button"))
    composeTestRule.onNodeWithTag("probe_retry_status").assertExists()
    composeTestRule.onNodeWithTag("probe_stats_freshness_badge")
      .assertTextContains("retrying analysis", substring = true)

    // 3. CURRENT + IDLE -> Retry button hidden cleanly.
    uiRef.value = failedUi.let {
      LayeredTimeDomainProbeUiState(
        domainLengthMeters = it.domainLengthMeters,
        geometryGeneration = it.geometryGeneration,
        recorderState = it.recorderState,
        probes = listOf(probe.copy(isAnalysisStale = false)),
        selectedProbeId = it.selectedProbeId,
        telemetry = it.telemetry,
        processingStatus = LayeredTimeDomainProbeProcessingStatus(
          workerState = LayeredTimeDomainProbeWorkerState.IDLE,
          analysisFreshness = LayeredTimeDomainProbeAnalysisFreshness.CURRENT,
        ),
      )
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("probe_retry_analysis_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("probe_stale_badge_p1", useUnmergedTree = true).assertDoesNotExist()

    val size = composeTestRule.onNodeWithTag("probe_panel").fetchSemanticsNode().size
    assertTrue(size.width > 0 && size.height > 0)
  }

  @Test
  fun panelUi_distinguishesReboundDisabledFromManualDisabledAndOutOfDomain_at320dp() {
    val params = createConfig().parameters
    val rebound = LayeredTimeDomainProbeEntry(
      config = AcousticProbeConfig("rebound", "Rebound", 2.5, enabled = false),
      location = null,
      resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
      isReboundDisabled = true,
    )
    val manualOff = LayeredTimeDomainProbeEntry(
      config = AcousticProbeConfig("manual", "Manual Off", 0.8, enabled = false),
      location = null,
      resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
      isReboundDisabled = false,
    )
    val outside = LayeredTimeDomainProbeEntry(
      config = AcousticProbeConfig("out", "Outside", 3.5, enabled = false),
      location = null,
      resolutionStatus = LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN,
      warningMessage = "Probe 'out' is outside active domain.",
    )
    val ui = LayeredTimeDomainProbeUiState(
      domainLengthMeters = params.totalComputationalLengthMeters,
      geometryGeneration = 2L,
      recorderState = AcousticRecorderState.STOPPED,
      probes = listOf(rebound, manualOff, outside),
      selectedProbeId = "rebound",
      telemetry = LayeredTimeDomainProbeTelemetry(
        sampleCapacityPerProbe = 512,
        minSampleIntervalSeconds = 0.0,
        totalRegisteredProbeCount = 3,
        boundProbeCount = 2,
        activeProbeCount = 0,
        unresolvedProbeCount = 1,
      ),
    )

    composeTestRule.setContent {
      FieldLabTheme {
        Box(modifier = Modifier.width(320.dp)) {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            LayeredTimeDomainProbePanelContent(
              uiState = ui,
              onAddProbe = { LayeredTimeDomainValidationResult.Valid(it) },
              onReplaceProbe = { LayeredTimeDomainValidationResult.Valid(it) },
              onSetProbeEnabled = { _, _ -> LayeredTimeDomainValidationResult.Valid(rebound.config) },
              onRemoveProbe = { true },
              onSelectProbe = { true },
              onStartRecording = {},
              onPauseRecording = {},
              onResumeRecording = {},
              onStopRecording = {},
              onClearSamples = {},
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    // Rebound-disabled: BOUND + REBOUND badge + explicit note + ENABLED toggle button.
    composeTestRule.onNodeWithTag("probe_status_rebound", useUnmergedTree = true)
      .assertContentDescriptionContains("BOUND", substring = true)
    composeTestRule.onNodeWithTag("probe_rebound_badge_rebound", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithTag("probe_rebound_notice_rebound", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithTag("probe_toggle_rebound").assertIsEnabled()
    assertTrue(contentDescriptionOf("probe_item_rebound").contains("rebound but disabled"))

    // Manually disabled: BOUND, NO rebound badge/notice, toggle enabled.
    composeTestRule.onNodeWithTag("probe_rebound_badge_manual", useUnmergedTree = true).assertDoesNotExist()
    composeTestRule.onNodeWithTag("probe_rebound_notice_manual", useUnmergedTree = true).assertDoesNotExist()
    composeTestRule.onNodeWithTag("probe_toggle_manual").assertIsEnabled()

    // Out-of-domain: OUT_OF_DOMAIN + warning + toggle DISABLED.
    composeTestRule.onNodeWithTag("probe_status_out", useUnmergedTree = true)
      .assertContentDescriptionContains("OUT_OF_DOMAIN", substring = true)
    composeTestRule.onNodeWithTag("probe_warning_out", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithTag("probe_toggle_out").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("probe_rebound_badge_out", useUnmergedTree = true).assertDoesNotExist()

    val size = composeTestRule.onNodeWithTag("probe_panel").fetchSemanticsNode().size
    assertTrue(size.width > 0 && size.height > 0)
  }

  // --- G. Exception-safe dirty-probe export recovery & retry-vs-snapshot concurrency (R7G.1-R) ---

  @Test
  fun exportExceptionOnFirstDirtyProbe_preservesAllDirtyIdsAndRecoversOnIdleRetryWithoutNewSnapshots() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val td = newTdController(dispatcher, config)
    val failExport = AtomicBoolean(false)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      sampleCapacityPerProbe = 2,
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic 1", 0.4)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p2", "Mic 2", 1.5)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p3", "Mic 3", 2.4)).isValid)

      val snaps = generateSnapshots(config, 3)
      session.coordinator.startRecording()
      // Establish a valid baseline with overwrite counter active (capacity 2, 2 baseline samples).
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]))
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]))
      advanceUntilIdle()

      val baseline = session.coordinator.uiState.value
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, baseline.processingStatus.analysisFreshness)
      val baselineTraces = baseline.probes.associate { it.id to it.cachedTrace!! }
      val baselineAnalyses = baseline.probes.associate { it.id to it.analysisResult }
      val baselineInterrupted = baseline.processingStatus.interruptedSampleCount
      val baselineRejected = baseline.processingStatus.rejectedSampleEventCount

      // Inject deterministic throw on the first dirty probe during batch export (snap[2] overwrites oldest).
      failExport.set(true)
      session.coordinator.setTraceExporter { probeId, defaultExport ->
        if (failExport.get() && probeId == "p1") {
          throw IllegalStateException("Injected export failure on first probe $probeId")
        }
        defaultExport()
      }

      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[2]))
      advanceUntilIdle()

      // Explicitly stop recording while simulation is idle and queue is empty; fault remains active.
      session.coordinator.stopRecording()
      advanceUntilIdle()

      val failed = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.STOPPED, failed.recorderState)
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, failed.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, failed.processingStatus.analysisFreshness)
      assertEquals(
        "Injected export failure on first probe p1",
        failed.processingStatus.workerErrorMessage,
      )
      assertEquals(setOf("p1", "p2", "p3"), failed.processingStatus.staleProbeIds)
      assertTrue(failed.processingStatus.canRetryAnalysis)
      assertFalse(failed.processingStatus.isRetryingAnalysis)
      assertEquals(0, session.pendingQueueSize)
      assertEquals(baselineInterrupted, failed.processingStatus.interruptedSampleCount)
      assertEquals(baselineRejected, failed.processingStatus.rejectedSampleEventCount)

      for (id in listOf("p1", "p2", "p3")) {
        val entry = failed.probes.first { it.id == id }
        assertTrue(entry.isAnalysisStale)
        assertEquals(2, entry.sampleCount)
        assertEquals(3L, entry.totalRecordedCount)
        assertEquals(1L, entry.overwrittenCount)
        // Previously published trace and analysis remain completely intact (no partial overwrite).
        assertEquals(baselineTraces.getValue(id), entry.cachedTrace)
        assertEquals(baselineAnalyses.getValue(id), entry.analysisResult)
      }
      assertStateInvariants(session)

      // Clear injected fault; explicit retry recovers all three probes from STOPPED + idle with zero new snapshots.
      failExport.set(false)
      val analysisRunsBeforeRetry = failed.processingStatus.analysisRunCount
      assertTrue(session.coordinator.retryAnalysis())
      // Duplicate retry while active must be rejected.
      assertFalse(session.coordinator.retryAnalysis())
      advanceUntilIdle()

      val recovered = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.STOPPED, recovered.recorderState) // never auto-resumed
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, recovered.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, recovered.processingStatus.analysisFreshness)
      assertNull(recovered.processingStatus.workerErrorMessage)
      assertTrue(recovered.processingStatus.staleProbeIds.isEmpty())
      assertFalse(recovered.processingStatus.canRetryAnalysis)
      assertEquals(1L, recovered.processingStatus.retryAttemptCount)
      assertEquals(analysisRunsBeforeRetry + 3L, recovered.processingStatus.analysisRunCount)
      assertEquals(baselineInterrupted, recovered.processingStatus.interruptedSampleCount)
      assertEquals(baselineRejected, recovered.processingStatus.rejectedSampleEventCount)

      for (id in listOf("p1", "p2", "p3")) {
        val entry = recovered.probes.first { it.id == id }
        assertFalse(entry.isAnalysisStale)
        assertEquals(2, entry.sampleCount)
        assertEquals(3L, entry.totalRecordedCount)
        assertEquals(1L, entry.overwrittenCount)
        val trace = entry.cachedTrace!!
        assertEquals(snaps[1].timeSeconds, trace.timeAt(0), 0.0)
        assertEquals(snaps[2].timeSeconds, trace.timeAt(1), 0.0)
        assertEquals(AcousticProbeAnalysis.analyze(trace), entry.analysisResult)
      }

      // Repeated retry after success produces zero duplicate jobs or publications.
      val runsAfterRecovery = recovered.processingStatus.analysisRunCount
      assertFalse(session.coordinator.retryAnalysis())
      advanceUntilIdle()
      assertEquals(runsAfterRecovery, session.coordinator.uiState.value.processingStatus.analysisRunCount)
      assertStateInvariants(session)
    } finally {
      session.coordinator.setTraceExporter(null)
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun exportExceptionOnLaterDirtyProbeAfterFirstSucceeded_rollsBackAtomicallyAndRecovers() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val td = newTdController(dispatcher, config)
    val failSecondProbe = AtomicBoolean(false)
    val exportedBeforeFailure = ArrayList<String>()
    val session = LayeredTimeDomainProbeSession(controller = td)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic 1", 0.5)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p2", "Mic 2", 1.5)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p3", "Mic 3", 2.5)).isValid)

      val snaps = generateSnapshots(config, 2)
      session.coordinator.startRecording()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]))
      advanceUntilIdle()

      val baseline = session.coordinator.uiState.value
      val baselineTraces = baseline.probes.associate { it.id to it.cachedTrace!! }
      val baselineAnalyses = baseline.probes.associate { it.id to it.analysisResult }

      // p1 exports via real recorder.exportTrace(id); p2 throws mid-batch before p3 exports.
      failSecondProbe.set(true)
      session.coordinator.setTraceExporter { probeId, defaultExport ->
        if (failSecondProbe.get() && probeId == "p2") {
          throw IllegalStateException("Injected mid-batch export failure on $probeId")
        }
        val trace = defaultExport()
        if (failSecondProbe.get()) {
          exportedBeforeFailure.add(probeId)
        }
        trace
      }

      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]))
      advanceUntilIdle()

      // Confirm the fault genuinely fired AFTER p1 exported and BEFORE p3 exported.
      assertEquals(listOf("p1"), exportedBeforeFailure)

      val failed = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.PAUSED, failed.recorderState)
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, failed.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, failed.processingStatus.analysisFreshness)
      assertEquals(
        "Injected mid-batch export failure on p2",
        failed.processingStatus.workerErrorMessage,
      )
      assertEquals(setOf("p1", "p2", "p3"), failed.processingStatus.staleProbeIds)
      assertTrue(failed.processingStatus.canRetryAnalysis)
      assertFalse(failed.processingStatus.isRetryingAnalysis)

      // Atomic rollback guarantee: p1's staged export MUST NOT have overwritten its published trace/analysis.
      for (id in listOf("p1", "p2", "p3")) {
        val entry = failed.probes.first { it.id == id }
        assertTrue(entry.isAnalysisStale)
        assertEquals(2, entry.sampleCount)
        assertEquals(2L, entry.totalRecordedCount)
        assertEquals(baselineTraces.getValue(id), entry.cachedTrace)
        assertEquals(baselineAnalyses.getValue(id), entry.analysisResult)
      }
      assertStateInvariants(session)

      // Retry while fault is STILL active fails again cleanly and preserves all 3 dirty IDs.
      assertTrue(session.coordinator.retryAnalysis())
      advanceUntilIdle()
      val failedAgain = session.coordinator.uiState.value.processingStatus
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, failedAgain.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, failedAgain.analysisFreshness)
      assertEquals(setOf("p1", "p2", "p3"), failedAgain.staleProbeIds)
      assertTrue(failedAgain.canRetryAnalysis)
      assertEquals(1L, failedAgain.retryAttemptCount)

      // Remove injected fault and retry without any new snapshots -> all 3 probes recover accurately.
      failSecondProbe.set(false)
      assertTrue(session.coordinator.retryAnalysis())
      advanceUntilIdle()

      val recovered = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.PAUSED, recovered.recorderState)
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, recovered.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, recovered.processingStatus.analysisFreshness)
      assertNull(recovered.processingStatus.workerErrorMessage)
      assertTrue(recovered.processingStatus.staleProbeIds.isEmpty())
      assertFalse(recovered.processingStatus.canRetryAnalysis)
      assertEquals(2L, recovered.processingStatus.retryAttemptCount)

      for (id in listOf("p1", "p2", "p3")) {
        val entry = recovered.probes.first { it.id == id }
        assertFalse(entry.isAnalysisStale)
        assertEquals(2, entry.sampleCount)
        val trace = entry.cachedTrace!!
        assertEquals(snaps[0].timeSeconds, trace.timeAt(0), 0.0)
        assertEquals(snaps[1].timeSeconds, trace.timeAt(1), 0.0)
        assertEquals(AcousticProbeAnalysis.analyze(trace), entry.analysisResult)
      }
      assertStateInvariants(session)
    } finally {
      session.coordinator.setTraceExporter(null)
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun exportExceptionFollowedByClearResetGeometryAndDisposal_fencesStaleRetryAndState() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val shrunk = createConfig(leftLength = 0.8, interiorLength = 0.4, rightLength = 0.8, leftCells = 40, interiorCells = 20, rightCells = 40)
    val td = newTdController(dispatcher, config)
    val snaps = generateSnapshots(config, 2)
    val failProbeId = AtomicReference<String?>("p2")

    val session = LayeredTimeDomainProbeSession(controller = td)
    try {
      session.coordinator.setTraceExporter { probeId, defaultExport ->
        if (failProbeId.get() == probeId) {
          throw IllegalStateException("Persistent export failure on $probeId")
        }
        defaultExport()
      }
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic 1", 0.5)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p2", "Mic 2", 2.5)).isValid)

      // 1. Export failure followed by Clear (onSimulationReset) -> INVALIDATED, retry disabled.
      session.coordinator.startRecording()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]))
      advanceUntilIdle()
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, session.coordinator.uiState.value.processingStatus.workerState)
      assertTrue(session.coordinator.uiState.value.processingStatus.canRetryAnalysis)
      assertEquals(setOf("p1", "p2"), session.coordinator.uiState.value.processingStatus.staleProbeIds)

      session.coordinator.onSimulationReset()
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, session.coordinator.uiState.value.processingStatus.analysisFreshness)
      assertTrue(session.coordinator.uiState.value.processingStatus.staleProbeIds.isEmpty())
      assertFalse(session.coordinator.uiState.value.processingStatus.canRetryAnalysis)
      assertFalse(session.coordinator.retryAnalysis())
      assertEquals(0, session.coordinator.uiState.value.probes.first { it.id == "p1" }.sampleCount)

      // 2. Export failure followed by controller RESET -> INVALIDATED, retry disabled.
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, config, snaps[0]))
      advanceUntilIdle()
      assertTrue(session.coordinator.uiState.value.processingStatus.canRetryAnalysis)

      session.handleSnapshotEvent(
        syntheticEvent(
          seq = session.lastProcessedSequenceNumber + 1L,
          gen = session.lastProcessedGenerationNumber + 1L,
          config = config,
          snapshot = LayeredRelaxationWaveEngine(config.parameters, config.buildInitialState()).snapshot(),
          reason = LayeredTimeDomainPublicationReason.RESET,
        ),
      )
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, session.coordinator.uiState.value.processingStatus.analysisFreshness)
      assertFalse(session.coordinator.retryAnalysis())
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)

      // 3. Export failure followed by geometry shrink -> p2 OUT_OF_DOMAIN with preserved coord, retry disabled.
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, config, snaps[0]))
      advanceUntilIdle()
      assertTrue(session.coordinator.uiState.value.processingStatus.canRetryAnalysis)
      val geomBefore = session.coordinator.uiState.value.geometryGeneration

      session.handleSnapshotEvent(
        syntheticEvent(
          seq = session.lastProcessedSequenceNumber + 1L,
          gen = session.lastProcessedGenerationNumber + 1L,
          config = shrunk,
          snapshot = LayeredRelaxationWaveEngine(shrunk.parameters, shrunk.buildInitialState()).snapshot(),
          reason = LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED,
        ),
      )
      val afterShrink = session.coordinator.uiState.value
      assertEquals(geomBefore + 1L, afterShrink.geometryGeneration)
      assertEquals(AcousticRecorderState.STOPPED, afterShrink.recorderState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, afterShrink.processingStatus.analysisFreshness)
      assertFalse(session.coordinator.retryAnalysis())
      val p2AfterShrink = afterShrink.probes.first { it.id == "p2" }
      assertEquals(LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN, p2AfterShrink.resolutionStatus)
      assertEquals(2.5, p2AfterShrink.positionMeters, 0.0)
      assertFalse(p2AfterShrink.config.enabled)

      // 4. Export failure on bound probe p1 followed by Disposal -> SHUTDOWN, retry rejected.
      failProbeId.set("p1")
      session.coordinator.startRecording()
      session.handleSnapshotEvent(
        syntheticEvent(
          seq = session.lastProcessedSequenceNumber + 1L,
          gen = session.lastProcessedGenerationNumber,
          config = shrunk,
          snapshot = generateSnapshots(shrunk, 1).single(),
        ),
      )
      advanceUntilIdle()
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, session.coordinator.uiState.value.processingStatus.workerState)
      assertTrue(session.coordinator.uiState.value.processingStatus.canRetryAnalysis)
      session.dispose()
      assertEquals(LayeredTimeDomainProbeWorkerState.SHUTDOWN, session.coordinator.uiState.value.processingStatus.workerState)
      assertFalse(session.coordinator.retryAnalysis())
      assertStateInvariants(session)
    } finally {
      session.coordinator.setTraceExporter(null)
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun retryRacingWithNewSnapshots_drainsAndAnalyzesAllSamplesSequentiallyWithoutLossOrDuplication() {
    val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g1r-race") }
    val workerDispatcher = exec.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(workerDispatcher, config)

    val failFirst = AtomicBoolean(true)
    val retryAnalysisEntered = CountDownLatch(1)
    val releaseRetryAnalysis = CountDownLatch(1)
    val analysisCount = AtomicInteger(0)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        analysisCount.incrementAndGet()
        if (failFirst.getAndSet(false)) {
          throw IllegalStateException("Initial failure before concurrent retry")
        }
        if (trace.sampleCount == 1) {
          retryAnalysisEntered.countDown()
          assertTrue(releaseRetryAnalysis.await(5, TimeUnit.SECONDS))
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      val snaps = generateSnapshots(config, 2)

      session.coordinator.startRecording()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]))
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED }

      // Launch explicit retry for snap[0] and block inside analysisExecutor.
      assertTrue(session.coordinator.retryAnalysis())
      assertTrue(retryAnalysisEntered.await(5, TimeUnit.SECONDS))
      assertTrue(session.coordinator.uiState.value.processingStatus.isRetryingAnalysis)

      // While retry is executing, user explicitly resumes and snap[1] arrives in the pending queue.
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]))
      assertEquals(1, session.pendingQueueSize)

      // Release retry: worker commits snap[0], loops to drain snap[1], analyzes both sequentially, parks IDLE+CURRENT.
      releaseRetryAnalysis.countDown()
      awaitCondition {
        session.coordinator.uiState.value.processingStatus.let {
          it.workerState == LayeredTimeDomainProbeWorkerState.IDLE &&
            it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT &&
            !it.isRetryingAnalysis &&
            it.recordedSampleEventCount == 2L
        }
      }

      val finalState = session.coordinator.uiState.value
      assertEquals(0, session.pendingQueueSize)
      assertEquals(1, session.maxObservedConcurrentWorkers)
      assertNull(finalState.processingStatus.workerErrorMessage)
      assertTrue(finalState.processingStatus.staleProbeIds.isEmpty())
      assertFalse(finalState.processingStatus.canRetryAnalysis)
      val entry = finalState.probes.single()
      assertEquals(2, entry.sampleCount)
      assertEquals(2L, entry.totalRecordedCount)
      val trace = entry.cachedTrace!!
      assertEquals(snaps[0].timeSeconds, trace.timeAt(0), 0.0)
      assertEquals(snaps[1].timeSeconds, trace.timeAt(1), 0.0)
      assertEquals(AcousticProbeAnalysis.analyze(trace), entry.analysisResult)
      assertStateInvariants(session)
    } finally {
      releaseRetryAnalysis.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      exec.shutdownNow()
    }
  }
}
