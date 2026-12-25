package com.example.ui.acoustics

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import com.example.physics.acoustics.AcousticProbeAnalysis
import com.example.physics.acoustics.AcousticProbeAnalysisResult
import com.example.physics.acoustics.AcousticProbeConfig
import com.example.physics.acoustics.AcousticPropagationDirection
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class LayeredTimeDomainProbeR7HQualificationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun createConfig(
    leftLength: Double = 1.2,
    interiorLength: Double = 0.6,
    rightLength: Double = 1.2,
    leftCells: Int = 60,
    interiorCells: Int = 30,
    rightCells: Int = 60,
  ): LayeredTimeDomainConfiguration {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, 2.0e-4, "Air")
    val slab = AcousticRelaxationMaterial.singleRelaxation(
      densityKgPerM3 = 4.8,
      relaxedSoundSpeedMPerS = 500.0,
      strength = 0.2,
      relaxationTimeSeconds = 2.0e-4,
      label = "Slab",
    )
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, leftLength, "Left"),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(slab, interiorLength, "Slab")),
      rightReference = LayeredRelaxationReferenceBuffer(air, rightLength, "Right"),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = leftCells,
      interiorLayerCellCounts = listOf(interiorCells),
      rightBufferCellCount = rightCells,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    return LayeredTimeDomainConfiguration(
      parameters = params,
      initialStateSelection = LayeredTimeDomainInitialStateSelection.GaussianPulse(
        amplitudePa = 20.0,
        centerMeters = (leftLength * 0.5).coerceAtLeast(0.35),
        widthMeters = 0.08,
        direction = AcousticPropagationDirection.RIGHT,
        sourceRegionIndex = 0,
      ),
    )
  }

  private fun newTdController(
    dispatcher: CoroutineDispatcher,
    config: LayeredTimeDomainConfiguration = createConfig(),
  ): LayeredTimeDomainController = LayeredTimeDomainController(
    initialConfiguration = config,
    coroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
    computeDispatcher = dispatcher,
  )

  private fun generateSnapshots(
    config: LayeredTimeDomainConfiguration,
    count: Int,
  ): List<LayeredRelaxationSnapshot> {
    val engine = LayeredRelaxationWaveEngine(config.parameters, config.buildInitialState())
    val out = ArrayList<LayeredRelaxationSnapshot>(count)
    repeat(count) {
      assertTrue(engine.step(2.0e-5))
      out.add(engine.snapshot())
    }
    return out
  }

  private fun syntheticEvent(
    seq: Long,
    gen: Long,
    config: LayeredTimeDomainConfiguration,
    snapshot: LayeredRelaxationSnapshot,
    reason: LayeredTimeDomainPublicationReason = LayeredTimeDomainPublicationReason.SINGLE_STEP,
  ): LayeredTimeDomainSnapshotEvent = LayeredTimeDomainSnapshotEvent(
    sequenceNumber = seq,
    generation = gen,
    reason = reason,
    configuration = config,
    snapshot = snapshot,
  )

  private fun awaitCondition(
    timeoutMs: Long = 5_000L,
    condition: () -> Boolean,
  ) {
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    while (System.nanoTime() < deadline) {
      if (condition()) return
      Thread.yield()
    }
    assertTrue("Timed out waiting for condition within ${timeoutMs}ms", condition())
  }

  private fun clickTag(tag: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.waitForIdle()
  }

  private fun contentDescriptionOf(tag: String): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = false)
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString(" ")

  @Test
  fun clearDuringQueuedBurst_fencesQueueConservesEventsAndAcceptsPostClearSamples() {
    val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7h-clear-burst") }
    val workerDispatcher = exec.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(workerDispatcher, config)

    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val blockFirst = AtomicBoolean(true)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      maxPendingEvents = 16,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        if (blockFirst.getAndSet(false)) {
          analysisEntered.countDown()
          assertTrue(releaseAnalysis.await(5, TimeUnit.SECONDS))
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      val snaps = generateSnapshots(config, 6)

      // Snap 0 enters blocked analysis; snaps 1..4 sit in pendingQueue.
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]),
      )
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))
      for (i in 1..4) {
        session.handleSnapshotEvent(
          syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[i]),
        )
      }
      assertEquals(4, session.pendingQueueSize)

      // Panel Clear path routes through coordinator.onSimulationReset() -> session.clearRecordedSamples().
      session.coordinator.onSimulationReset()

      assertEquals(0, session.pendingQueueSize)
      assertEquals(4L, session.supersededEventCount)
      val cleared = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.PAUSED, cleared.recorderState)
      assertEquals(0, cleared.probes.single().sampleCount)
      assertEquals(AcousticProbeAnalysisResult.Empty, cleared.probes.single().analysisResult)
      assertEquals(0, cleared.processingStatus.pendingEventCount)
      assertEquals(4L, cleared.processingStatus.supersededEventCount)
      assertEquals(5L, cleared.processingStatus.capturedSampleEventCount)
      assertEquals(1L, cleared.processingStatus.processedSampleEventCount)
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED,
        cleared.processingStatus.analysisFreshness,
      )
      // Exact event conservation immediately after Clear: captured == processed + superseded + pending.
      assertEquals(
        cleared.processingStatus.capturedSampleEventCount,
        cleared.processingStatus.processedSampleEventCount +
          cleared.processingStatus.supersededEventCount +
          cleared.processingStatus.pendingEventCount,
      )

      releaseAnalysis.countDown()
      awaitCondition {
        session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE
      }

      val afterDrain = session.coordinator.uiState.value.processingStatus
      assertEquals(0, afterDrain.pendingEventCount)
      assertEquals(4L, afterDrain.supersededEventCount)
      assertEquals(5L, afterDrain.capturedSampleEventCount)
      assertEquals(1L, afterDrain.processedSampleEventCount)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, afterDrain.analysisFreshness)
      assertEquals(0, session.coordinator.uiState.value.probes.single().sampleCount)

      // Post-Clear explicit resume cleanly records and analyzes a fresh sample.
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[5]),
      )
      awaitCondition {
        session.coordinator.uiState.value.processingStatus.let {
          it.workerState == LayeredTimeDomainProbeWorkerState.IDLE &&
            it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT &&
            it.capturedSampleEventCount == 6L
        }
      }
      val finalPs = session.coordinator.uiState.value.processingStatus
      assertEquals(1, session.coordinator.uiState.value.probes.single().sampleCount)
      assertEquals(2L, finalPs.processedSampleEventCount)
      assertEquals(4L, finalPs.supersededEventCount)
      assertEquals(0, finalPs.pendingEventCount)
      assertEquals(
        finalPs.capturedSampleEventCount,
        finalPs.processedSampleEventCount + finalPs.supersededEventCount + finalPs.pendingEventCount,
      )
    } finally {
      releaseAnalysis.countDown()
      td.dispose()
      workerDispatcher.close()
      exec.shutdownNow()
    }
  }

  @Test
  fun clearWithEmptyQueueAndPendingFlush_preservesSupersededCountAndCancelsFlush() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val td = newTdController(dispatcher, config)
    val analysisCalls = AtomicInteger(0)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = dispatcher,
      analysisExecutor = { trace ->
        analysisCalls.incrementAndGet()
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      // Request a flush while queue is empty, then Clear before the dispatcher runs the worker.
      session.requestAnalysisFlush()
      session.coordinator.onSimulationReset()
      advanceUntilIdle()

      val ps = session.coordinator.uiState.value.processingStatus
      assertEquals(0L, session.supersededEventCount)
      assertEquals(0L, ps.supersededEventCount)
      assertEquals(0, ps.pendingEventCount)
      assertEquals(0, analysisCalls.get())
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, ps.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.EMPTY, ps.analysisFreshness)
    } finally {
      td.dispose()
    }
  }

  @Test
  fun recordSnapshotForWorker_distinguishesSupersededFromDisposedAndCountsInFlightRace() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val td = newTdController(dispatcher, config)
    val session = LayeredTimeDomainProbeSession(controller = td, workerDispatcher = dispatcher)
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      val snap = generateSnapshots(config, 1).single()
      val oldEpoch = session.coordinator.currentAnalysisEpoch
      val oldGeomGen = session.coordinator.currentGeometryGeneration

      // Bump epoch via Clear -> direct check returns Superseded.
      session.coordinator.onSimulationReset()
      val supersededOutcome = session.coordinator.recordSnapshotForWorker(snap, oldEpoch, oldGeomGen)
      assertEquals(LayeredTimeDomainProbeCoordinator.DeferredRecordOutcome.Superseded, supersededOutcome)

      // Enqueue a snapshot in current epoch, then advance geometry on coordinator ONLY so worker
      // experiences the exact pop-vs-fence race when it drains the already-enqueued snapshot.
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap),
      )
      assertEquals(1, session.pendingQueueSize)
      assertEquals(0L, session.supersededEventCount)

      session.coordinator.onSessionResetFence()
      advanceUntilIdle()

      val ps = session.coordinator.uiState.value.processingStatus
      assertEquals(1L, session.supersededEventCount)
      assertEquals(1L, ps.supersededEventCount)
      assertEquals(0L, ps.processedSampleEventCount)
      assertEquals(0L, ps.interruptedSampleCount)
      assertEquals(0, ps.pendingEventCount)
      assertEquals(1L, ps.capturedSampleEventCount)

      // Disposed outcome does NOT double-count shutdown drops.
      td.dispose()
      val disposedOutcome = session.coordinator.recordSnapshotForWorker(snap, oldEpoch, oldGeomGen)
      assertEquals(LayeredTimeDomainProbeCoordinator.DeferredRecordOutcome.Disposed, disposedOutcome)
      assertEquals(1L, session.supersededEventCount)
      assertEquals(1L, session.coordinator.uiState.value.processingStatus.supersededEventCount)
    } finally {
      td.dispose()
    }
  }

  @Test
  fun failedState_isClearedByClearResetAndGeometryReplacement() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val expanded = createConfig(leftLength = 1.6, interiorLength = 0.6, rightLength = 1.2)
    val td = newTdController(dispatcher, config)
    val snaps = generateSnapshots(config, 3)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = dispatcher,
      analysisExecutor = { throw IllegalStateException("Injected worker failure") },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)

      // 1. FAILED -> Panel Clear (onSimulationReset)
      session.coordinator.startRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]),
      )
      advanceUntilIdle()
      var ps = session.coordinator.uiState.value.processingStatus
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, ps.workerState)
      assertEquals("Injected worker failure", ps.workerErrorMessage)
      assertTrue(ps.canRetryAnalysis)

      session.coordinator.onSimulationReset()
      ps = session.coordinator.uiState.value.processingStatus
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, ps.workerState)
      assertNull(ps.workerErrorMessage)
      assertFalse(ps.canRetryAnalysis)
      assertTrue(ps.staleProbeIds.isEmpty())
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, ps.analysisFreshness)
      assertFalse(session.coordinator.retryAnalysis())
      assertTrue(session.coordinator.uiState.value.warnings.none { it.contains("Injected worker failure") })

      // 2. FAILED -> Controller RESET
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, config, snaps[1]),
      )
      advanceUntilIdle()
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, session.coordinator.uiState.value.processingStatus.workerState)

      session.handleSnapshotEvent(
        syntheticEvent(
          seq = session.lastProcessedSequenceNumber + 1L,
          gen = session.lastProcessedGenerationNumber + 1L,
          config = config,
          snapshot = LayeredRelaxationWaveEngine(config.parameters, config.buildInitialState()).snapshot(),
          reason = LayeredTimeDomainPublicationReason.RESET,
        ),
      )
      ps = session.coordinator.uiState.value.processingStatus
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, ps.workerState)
      assertNull(ps.workerErrorMessage)
      assertFalse(ps.canRetryAnalysis)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, ps.analysisFreshness)
      assertTrue(session.coordinator.uiState.value.warnings.none { it.contains("Injected worker failure") })

      // 3. FAILED -> Geometry Replacement (CONFIGURATION_APPLIED)
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, config, snaps[2]),
      )
      advanceUntilIdle()
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, session.coordinator.uiState.value.processingStatus.workerState)

      session.handleSnapshotEvent(
        syntheticEvent(
          seq = session.lastProcessedSequenceNumber + 1L,
          gen = session.lastProcessedGenerationNumber + 1L,
          config = expanded,
          snapshot = LayeredRelaxationWaveEngine(expanded.parameters, expanded.buildInitialState()).snapshot(),
          reason = LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED,
        ),
      )
      ps = session.coordinator.uiState.value.processingStatus
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, ps.workerState)
      assertNull(ps.workerErrorMessage)
      assertFalse(ps.canRetryAnalysis)
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, ps.analysisFreshness)
      assertTrue(session.coordinator.uiState.value.warnings.none { it.contains("Injected worker failure") })
    } finally {
      td.dispose()
    }
  }

  @Test
  fun overloadedState_isClearedByClearResetAndGeometryReplacement_andClearCountsQueuedSnapshotsAsSuperseded() {
    val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7h-ovl-clear") }
    val workerDispatcher = exec.asCoroutineDispatcher()
    val config = createConfig()
    val expanded = createConfig(leftLength = 1.6, interiorLength = 0.6, rightLength = 1.2)
    val td = newTdController(workerDispatcher, config)

    val analysisEntered = AtomicReference(CountDownLatch(1))
    val releaseAnalysis = AtomicReference(CountDownLatch(1))
    val blockNext = AtomicBoolean(true)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      maxPendingEvents = 2,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        if (blockNext.getAndSet(false)) {
          analysisEntered.get().countDown()
          assertTrue(releaseAnalysis.get().await(5, TimeUnit.SECONDS))
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      val snaps = generateSnapshots(config, 12)

      fun triggerOverload(offset: Int) {
        analysisEntered.set(CountDownLatch(1))
        releaseAnalysis.set(CountDownLatch(1))
        blockNext.set(true)
        if (session.coordinator.recorderState == AcousticRecorderState.STOPPED) {
          session.coordinator.startRecording()
        } else {
          session.coordinator.resumeRecording()
        }
        session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, config, snaps[offset]))
        assertTrue(analysisEntered.get().await(5, TimeUnit.SECONDS))
        session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, config, snaps[offset + 1]))
        session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, config, snaps[offset + 2]))
        session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, config, snaps[offset + 3]))
        assertTrue(session.coordinator.uiState.value.processingStatus.overloaded)
      }

      // 1. OVERLOADED with 2 queued snapshots -> Panel Clear clears flags AND counts 2 as superseded.
      triggerOverload(0)
      assertEquals(2, session.pendingQueueSize)
      session.coordinator.onSimulationReset()
      assertEquals(0, session.pendingQueueSize)
      assertEquals(2L, session.supersededEventCount)
      var ps = session.coordinator.uiState.value.processingStatus
      assertFalse(ps.overloaded)
      assertNull(ps.overloadMessage)
      assertEquals(0, ps.pendingEventCount)
      assertEquals(2L, ps.supersededEventCount)
      assertTrue(session.coordinator.uiState.value.warnings.none { it.contains("reached capacity") })

      releaseAnalysis.get().countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE }
      assertFalse(session.coordinator.uiState.value.processingStatus.overloaded)
      assertNull(session.coordinator.uiState.value.processingStatus.overloadMessage)

      // 2. OVERLOADED (parked after drain) -> Controller RESET clears OVERLOADED -> IDLE.
      triggerOverload(4)
      releaseAnalysis.get().countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.pendingEventCount == 0 }
      assertEquals(LayeredTimeDomainProbeWorkerState.OVERLOADED, session.coordinator.uiState.value.processingStatus.workerState)

      session.handleSnapshotEvent(
        syntheticEvent(
          seq = session.lastProcessedSequenceNumber + 1L,
          gen = session.lastProcessedGenerationNumber + 1L,
          config = config,
          snapshot = LayeredRelaxationWaveEngine(config.parameters, config.buildInitialState()).snapshot(),
          reason = LayeredTimeDomainPublicationReason.RESET,
        ),
      )
      ps = session.coordinator.uiState.value.processingStatus
      assertFalse(ps.overloaded)
      assertNull(ps.overloadMessage)
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, ps.workerState)
      assertTrue(session.coordinator.uiState.value.warnings.none { it.contains("reached capacity") })

      // 3. OVERLOADED (parked after drain) -> Geometry Replacement clears OVERLOADED -> IDLE.
      triggerOverload(8)
      releaseAnalysis.get().countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.pendingEventCount == 0 }
      assertEquals(LayeredTimeDomainProbeWorkerState.OVERLOADED, session.coordinator.uiState.value.processingStatus.workerState)

      session.handleSnapshotEvent(
        syntheticEvent(
          seq = session.lastProcessedSequenceNumber + 1L,
          gen = session.lastProcessedGenerationNumber + 1L,
          config = expanded,
          snapshot = LayeredRelaxationWaveEngine(expanded.parameters, expanded.buildInitialState()).snapshot(),
          reason = LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED,
        ),
      )
      ps = session.coordinator.uiState.value.processingStatus
      assertFalse(ps.overloaded)
      assertNull(ps.overloadMessage)
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, ps.workerState)
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
      assertTrue(session.coordinator.uiState.value.warnings.none { it.contains("reached capacity") })
    } finally {
      releaseAnalysis.get().countDown()
      td.dispose()
      workerDispatcher.close()
      exec.shutdownNow()
    }
  }

  @Test
  fun latePreClearWorkerException_doesNotPoisonPostClearIdleState_andNewFailureStillDisplays() {
    val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7h-late-fail") }
    val workerDispatcher = exec.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(workerDispatcher, config)

    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val failMessage = AtomicReference("stale pre-clear boom")
    val blockFirst = AtomicBoolean(true)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = {
        if (blockFirst.getAndSet(false)) {
          analysisEntered.countDown()
          assertTrue(releaseAnalysis.await(5, TimeUnit.SECONDS))
        }
        throw IllegalStateException(failMessage.get())
      },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      val snaps = generateSnapshots(config, 2)

      session.coordinator.startRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]),
      )
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))

      // Clear advances epoch while pre-Clear analysis is still executing.
      session.coordinator.onSimulationReset()
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, session.coordinator.uiState.value.processingStatus.analysisFreshness)

      // Release blocked pre-Clear worker so it throws from the superseded epoch.
      releaseAnalysis.countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE }

      val afterStaleThrow = session.coordinator.uiState.value.processingStatus
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, afterStaleThrow.workerState)
      assertNull(afterStaleThrow.workerErrorMessage)
      assertFalse(afterStaleThrow.canRetryAnalysis)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, afterStaleThrow.analysisFreshness)

      // A genuine new failure in the new epoch MUST still surface FAILED with its message.
      failMessage.set("fresh post-clear failure")
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]),
      )
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED }
      val afterRealFail = session.coordinator.uiState.value.processingStatus
      assertEquals("fresh post-clear failure", afterRealFail.workerErrorMessage)
      assertTrue(afterRealFail.canRetryAnalysis)
    } finally {
      releaseAnalysis.countDown()
      td.dispose()
      workerDispatcher.close()
      exec.shutdownNow()
    }
  }

  @Test
  fun panelClearButton_removesFailedAndOverloadBanners_andShowsGenuineNewFailure() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val td = newTdController(dispatcher, config)
    val snaps = generateSnapshots(config, 2)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = dispatcher,
      analysisExecutor = { throw IllegalStateException("Panel banner failure") },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      composeTestRule.setContent {
        FieldLabTheme {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            LayeredTimeDomainProbePanel(coordinator = session.coordinator)
          }
        }
      }
      composeTestRule.waitForIdle()

      // Trigger real FAILED state.
      session.coordinator.startRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]),
      )
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("probe_worker_error_banner").assertTextContains("Panel banner failure", substring = true)
      composeTestRule.onNodeWithTag("probe_retry_analysis_button").assertExists()

      // Click the REAL panel Clear + Confirm buttons.
      clickTag("probe_record_clear_button")
      clickTag("probe_record_clear_confirm_button")

      composeTestRule.onNodeWithTag("probe_worker_error_banner").assertDoesNotExist()
      composeTestRule.onNodeWithTag("probe_retry_analysis_button").assertDoesNotExist()
      composeTestRule.onNodeWithTag("probe_worker_state").assertTextContains("IDLE", substring = true)

      // Genuine new failure re-displays banner & Retry.
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]),
      )
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("probe_worker_error_banner").assertTextContains("Panel banner failure", substring = true)
      composeTestRule.onNodeWithTag("probe_retry_analysis_button").assertExists()
    } finally {
      td.dispose()
    }
  }

  @Test
  fun acousticsScreenCollapsedHeader_clearsFailedAndOverloadedBadgesAfterInvalidation() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val expanded = createConfig(leftLength = 1.6, interiorLength = 0.6, rightLength = 1.2)
    val td = newTdController(dispatcher, config)
    val snaps = generateSnapshots(config, 2)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      maxPendingEvents = 1,
      workerDispatcher = dispatcher,
      analysisExecutor = { throw IllegalStateException("Header failure") },
    )
    td.attachProbeSession(session)

    try {
      composeTestRule.mainClock.autoAdvance = false
      fun pumpFrame() {
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()
      }

      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      composeTestRule.setContent {
        FieldLabTheme {
          AcousticsScreen(
            layeredTimeDomainController = td,
            layeredTimeDomainProbeSession = session,
            initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
          )
        }
      }
      pumpFrame()

      // 1. FAILED badge appears on collapsed header, then clears on Clear.
      session.coordinator.startRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]),
      )
      advanceUntilIdle()
      pumpFrame()

      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true).assertTextContains("FAILED")
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("worker failed"))

      session.coordinator.onSimulationReset()
      pumpFrame()

      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true).assertTextContains("PAUSED")
      assertFalse(contentDescriptionOf("layered_td_probe_panel_toggle").contains("worker failed"))

      // 2. OVERLOADED badge appears on collapsed header, then clears on Geometry Replacement.
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, config, snaps[0]),
      )
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, config, snaps[1]),
      )
      pumpFrame()

      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true).assertTextContains("OVERLOADED")
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("overloaded"))

      session.handleSnapshotEvent(
        syntheticEvent(
          seq = session.lastProcessedSequenceNumber + 1L,
          gen = session.lastProcessedGenerationNumber + 1L,
          config = expanded,
          snapshot = LayeredRelaxationWaveEngine(expanded.parameters, expanded.buildInitialState()).snapshot(),
          reason = LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED,
        ),
      )
      advanceUntilIdle()
      pumpFrame()

      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true).assertDoesNotExist()
      assertFalse(contentDescriptionOf("layered_td_probe_panel_toggle").contains("overloaded"))
      assertFalse(contentDescriptionOf("layered_td_probe_panel_toggle").contains("worker failed"))
    } finally {
      td.dispose()
    }
  }
}
