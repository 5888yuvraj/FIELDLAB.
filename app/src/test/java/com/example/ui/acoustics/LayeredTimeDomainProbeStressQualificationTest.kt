package com.example.ui.acoustics

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.physics.acoustics.AcousticProbeAnalysis
import com.example.physics.acoustics.AcousticProbeAnalysisResult
import com.example.physics.acoustics.AcousticProbeConfig
import com.example.physics.acoustics.AcousticProbeTrace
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
import java.util.concurrent.atomic.AtomicLong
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
class LayeredTimeDomainProbeStressQualificationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private class TestLifecycleOwner : LifecycleOwner {
    val registry = LifecycleRegistry(this).apply {
      currentState = Lifecycle.State.RESUMED
    }
    override val lifecycle: Lifecycle get() = registry
  }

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

  private fun clickTag(tag: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
  }

  // --- 1. Sustained-load & bounded-memory qualification ---

  @Test
  fun sustainedMultiProbeMixedPublication_respectsQueueBoundsSingleWorkerAndExactAccounting() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val td = newTdController(dispatcher, config)
    val analysisCalls = AtomicInteger(0)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      sampleCapacityPerProbe = 32,
      maxPendingEvents = 12,
      analysisExecutor = { trace ->
        analysisCalls.incrementAndGet()
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p0", "Left", 0.3)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Source", 0.6)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p2", "Interface", 1.2)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p3", "Slab", 1.5)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("off", "Muted", 2.4, enabled = false)).isValid)
      val exportsBefore = session.coordinator.totalExportCount

      session.coordinator.startRecording()
      val totalEvents = 120
      val snaps = generateSnapshots(config, totalEvents)

      // Deliver in batches of 10 (strictly <= maxPendingEvents = 12) mixing FRAME_DRAIN & SINGLE_STEP.
      var idx = 0
      while (idx < totalEvents) {
        val batchEnd = minOf(totalEvents, idx + 10)
        while (idx < batchEnd) {
          val reason = if (idx % 3 == 0) {
            LayeredTimeDomainPublicationReason.SINGLE_STEP
          } else {
            LayeredTimeDomainPublicationReason.FRAME_DRAIN
          }
          session.handleSnapshotEvent(
            syntheticEvent(
              seq = session.lastProcessedSequenceNumber + 1L,
              gen = td.currentGeneration,
              config = config,
              snapshot = snaps[idx],
              reason = reason,
            ),
          )
          assertTrue(session.pendingQueueSize <= 12)
          idx++
        }
        advanceUntilIdle()
      }

      val ps = session.coordinator.uiState.value.processingStatus
      assertEquals(0, ps.pendingEventCount)
      assertTrue("Peak queue ${ps.maxObservedPendingEventCount} must stay <= 12", ps.maxObservedPendingEventCount in 1..12)
      assertEquals(1, session.maxObservedConcurrentWorkers)
      assertEquals(totalEvents.toLong(), ps.capturedSampleEventCount)
      assertEquals(totalEvents.toLong(), ps.processedSampleEventCount)
      assertEquals(totalEvents.toLong(), ps.recordedSampleEventCount)
      assertEquals(0L, ps.skippedSampleEventCount)
      assertEquals(0L, ps.rejectedSampleEventCount)
      assertEquals(0L, ps.interruptedSampleCount)
      assertEquals(0L, ps.supersededEventCount)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, ps.analysisFreshness)
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, ps.workerState)

      // 12 batches x 4 enabled probes = 48 exports (vs 120 x 5 = 600 uncoalesced!).
      // Disabled probe "off" was NEVER exported or analyzed during the burst.
      val exportsDelta = session.coordinator.totalExportCount - exportsBefore
      assertEquals(48L, exportsDelta)
      assertEquals(48, analysisCalls.get())

      for (id in listOf("p0", "p1", "p2", "p3")) {
        val entry = session.coordinator.uiState.value.probes.first { it.id == id }
        assertEquals(32, entry.sampleCount)
        assertEquals(totalEvents.toLong(), entry.totalRecordedCount)
        assertEquals((totalEvents - 32).toLong(), entry.overwrittenCount)
        val trace = entry.cachedTrace!!
        assertEquals(AcousticProbeAnalysis.analyze(trace), entry.analysisResult)
        // Verify exact tail timestamps preserved in strict ascending order.
        for (i in 0 until 32) {
          assertEquals(snaps[totalEvents - 32 + i].timeSeconds, trace.timeAt(i), 0.0)
        }
      }
      val muted = session.coordinator.uiState.value.probes.first { it.id == "off" }
      assertEquals(0, muted.sampleCount)
      assertEquals(0L, muted.totalRecordedCount)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun rapidTransportProbeEditsAndGeometryChurn_remainBoundedWithZeroCrossGenLeak() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val configA = createConfig(leftLength = 1.2, interiorLength = 0.6, rightLength = 1.2)
    val configB = createConfig(
      leftLength = 0.8,
      interiorLength = 0.4,
      rightLength = 0.8,
      leftCells = 40,
      interiorCells = 20,
      rightCells = 40,
      interiorDensity = 6.5,
      interiorSpeed = 580.0,
    )
    val td = newTdController(dispatcher, configA)
    val session = LayeredTimeDomainProbeSession(td, maxPendingEvents = 8)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Core", 0.5)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("far", "Far", 2.5)).isValid)

      repeat(6) { cycle ->
        session.coordinator.startRecording()
        session.coordinator.pauseRecording()
        session.coordinator.resumeRecording()
        assertNotNull(td.stepSingle(2.0e-5))
        session.coordinator.moveProbe("p1", if (cycle % 2 == 0) 0.45 else 0.55)
        session.coordinator.setProbeEnabled("p1", false)
        session.coordinator.setProbeEnabled("p1", true)
        session.coordinator.stopRecording()
        advanceUntilIdle()
      }

      // Alternate geometry replacement repeatedly.
      repeat(4) { i ->
        val next = if (i % 2 == 0) configB else configA
        assertTrue(td.applyConfiguration(next))
        assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
        assertEquals(0, session.coordinator.uiState.value.probes.first { it.id == "p1" }.sampleCount)
        if (next === configB) {
          assertEquals(
            LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN,
            session.coordinator.uiState.value.probes.first { it.id == "far" }.resolutionStatus,
          )
        } else {
          // Once out-of-domain, probe remains disabled/unresolved until explicitly repositioned OR re-bound by valid domain.
          assertEquals(
            LayeredTimeDomainProbeResolutionStatus.BOUND,
            session.coordinator.uiState.value.probes.first { it.id == "far" }.resolutionStatus,
          )
        }
        advanceUntilIdle()
      }

      assertTrue(session.maxObservedPendingQueueSize <= 8)
      assertTrue(session.maxObservedConcurrentWorkers <= 1)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  // --- 2. Adversarial publication & recorder races ---

  @Test
  fun duplicateOutOfOrderAndOldGenerationEvents_rejectedWithExactCounters() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val td = newTdController(dispatcher, config)
    val session = LayeredTimeDomainProbeSession(td)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      val snaps = generateSnapshots(config, 3)

      val seqBase = session.lastProcessedSequenceNumber
      val genBase = td.currentGeneration
      session.handleSnapshotEvent(syntheticEvent(seqBase + 1L, genBase, config, snaps[0]))
      advanceUntilIdle()

      val ignoredBefore = session.ignoredEventCount
      // Duplicate sequence
      session.handleSnapshotEvent(syntheticEvent(seqBase + 1L, genBase, config, snaps[1]))
      // Out-of-order lower sequence
      session.handleSnapshotEvent(syntheticEvent(seqBase, genBase, config, snaps[1]))
      // Higher sequence from older generation after advancing generation via RESET
      session.handleSnapshotEvent(
        syntheticEvent(
          seq = seqBase + 2L,
          gen = genBase + 1L,
          config = config,
          snapshot = snaps[0],
          reason = LayeredTimeDomainPublicationReason.RESET,
        ),
      )
      session.handleSnapshotEvent(syntheticEvent(seqBase + 10L, genBase, config, snaps[2]))

      assertEquals(ignoredBefore + 3L, session.ignoredEventCount)
      assertEquals(0, session.coordinator.uiState.value.probes[0].sampleCount)
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun stopAndClearWhileSamplesQueued_accountEveryAcceptedSnapshotWithoutSilentLoss() {
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g-stop") }
    val workerDispatcher = executor.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(workerDispatcher, config)

    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        analysisEntered.countDown()
        assertTrue(releaseAnalysis.await(5, TimeUnit.SECONDS))
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      val snaps = generateSnapshots(config, 4)

      // Snap 0 recorded and enters blocked analysis.
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]))
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))

      // Snaps 1, 2, 3 sit accepted inside pendingQueue.
      for (i in 1..3) {
        session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[i]))
      }
      assertEquals(3, session.pendingQueueSize)

      // User hits Stop while snaps 1..3 are queued.
      session.coordinator.stopRecording()
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)

      releaseAnalysis.countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE }

      val ps = session.coordinator.uiState.value.processingStatus
      // Exact conservation: 4 captured = 1 recorded + 3 interrupted by STOP (zero silent loss!).
      assertEquals(4L, ps.capturedSampleEventCount)
      assertEquals(1L, ps.recordedSampleEventCount)
      assertEquals(3L, ps.interruptedSampleCount)
      assertEquals(4L, ps.processedSampleEventCount)
      assertEquals(0, ps.pendingEventCount)
      assertEquals(1, session.coordinator.uiState.value.probes[0].sampleCount)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, ps.analysisFreshness)
    } finally {
      releaseAnalysis.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      executor.shutdownNow()
    }
  }

  @Test
  fun clearWhileAnalysisPending_invalidatesOldResultWithoutResurrection() {
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g-clear") }
    val workerDispatcher = executor.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(workerDispatcher, config)

    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        analysisEntered.countDown()
        assertTrue(releaseAnalysis.await(5, TimeUnit.SECONDS))
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      val snap = generateSnapshots(config, 1).single()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap))
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))

      session.coordinator.onSimulationReset()
      assertEquals(0, session.coordinator.uiState.value.probes[0].sampleCount)
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )

      releaseAnalysis.countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE }

      assertEquals(0, session.coordinator.uiState.value.probes[0].sampleCount)
      assertEquals(AcousticProbeAnalysisResult.Empty, session.coordinator.uiState.value.probes[0].analysisResult)
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )
    } finally {
      releaseAnalysis.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      executor.shutdownNow()
    }
  }

  // --- 3. Worker failure, dirty restoration, & multi-cycle overload recovery ---

  @Test
  fun workerFailureWithQueuedSnapshots_accountsDroppedItemsAndRestoresDirtyProbeForRecovery() {
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g-fail") }
    val workerDispatcher = executor.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(workerDispatcher, config)

    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val shouldThrow = AtomicBoolean(true)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      maxPendingEvents = 8,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        if (shouldThrow.get()) {
          analysisEntered.countDown()
          assertTrue(releaseAnalysis.await(5, TimeUnit.SECONDS))
          throw IllegalStateException("Injected transient failure")
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      val snaps = generateSnapshots(config, 3)

      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]))
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))
      // Queue 2 more snapshots while analysis is about to throw.
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]))
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[2]))
      assertEquals(2, session.pendingQueueSize)

      releaseAnalysis.countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED }

      val failed = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.PAUSED, failed.recorderState)
      assertEquals("Injected transient failure", failed.processingStatus.workerErrorMessage)
      assertEquals(0, failed.processingStatus.pendingEventCount)
      assertEquals(1L, failed.processingStatus.recordedSampleEventCount)
      assertEquals(2L, failed.processingStatus.interruptedSampleCount) // Defect #3 fixed!
      assertEquals(1, failed.probes[0].sampleCount)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, failed.processingStatus.analysisFreshness)
      assertTrue("Failed probe must be restored to dirty set for recovery flush", session.coordinator.hasDirtyProbes)

      // Worker becomes healthy -> explicit Resume + Stop (NO new snapshots!) flushes restored dirty probe!
      shouldThrow.set(false)
      session.coordinator.resumeRecording()
      assertNull(session.coordinator.uiState.value.processingStatus.workerErrorMessage)
      session.coordinator.stopRecording()

      awaitCondition {
        session.coordinator.uiState.value.processingStatus.let {
          it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT &&
            it.workerState == LayeredTimeDomainProbeWorkerState.IDLE
        }
      }
      val recovered = session.coordinator.uiState.value
      val trace = recovered.probes[0].cachedTrace!!
      assertEquals(1, trace.sampleCount)
      assertEquals(AcousticProbeAnalysis.analyze(trace), recovered.probes[0].analysisResult)
    } finally {
      releaseAnalysis.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      executor.shutdownNow()
    }
  }

  @Test
  fun multiCycleOverloadAndRecovery_exactDeltaAccountingAndMonotonicHistory() {
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g-ovl") }
    val workerDispatcher = executor.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(workerDispatcher, config)

    val blockNext = AtomicBoolean(true)
    val analysisEntered = AtomicReference(CountDownLatch(1))
    val releaseAnalysis = AtomicReference(CountDownLatch(1))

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
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      val snaps = generateSnapshots(config, 9)

      // Cycle 1: snap 0 blocks, snaps 1 & 2 fill queue, snap 3 overflows -> PAUSED + OVERLOADED.
      session.coordinator.startRecording()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]))
      assertTrue(analysisEntered.get().await(5, TimeUnit.SECONDS))
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]))
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[2]))
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[3]))
      assertEquals(1L, session.coordinator.uiState.value.processingStatus.interruptedSampleCount)

      releaseAnalysis.get().countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.pendingEventCount == 0 }
      val afterCycle1 = session.coordinator.uiState.value.processingStatus
      // 1 overflow (snap 3) + 2 queued items interrupted by pause (snaps 1 & 2) = 3!
      assertEquals(3L, afterCycle1.interruptedSampleCount)
      assertEquals(1L, afterCycle1.recordedSampleEventCount)
      assertTrue(afterCycle1.overloaded)
      assertEquals(LayeredTimeDomainProbeWorkerState.OVERLOADED, afterCycle1.workerState)

      // Explicit recovery -> Cycle 2 overload must increment interruptedSampleCount further (no undercount!).
      analysisEntered.set(CountDownLatch(1))
      releaseAnalysis.set(CountDownLatch(1))
      blockNext.set(true)
      session.coordinator.resumeRecording()
      assertFalse(session.coordinator.uiState.value.processingStatus.overloaded)

      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[4]))
      assertTrue(analysisEntered.get().await(5, TimeUnit.SECONDS))
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[5]))
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[6]))
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[7]))

      releaseAnalysis.get().countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.pendingEventCount == 0 }
      val afterCycle2 = session.coordinator.uiState.value.processingStatus
      assertEquals(6L, afterCycle2.interruptedSampleCount)
      assertEquals(2L, afterCycle2.recordedSampleEventCount)
      assertTrue(afterCycle2.overloaded)

      // Final healthy recovery records snap 8 cleanly in strict timestamp order.
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[8]))
      awaitCondition {
        session.coordinator.uiState.value.processingStatus.let {
          it.recordedSampleEventCount == 3L &&
            it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT &&
            it.workerState == LayeredTimeDomainProbeWorkerState.IDLE
        }
      }
      val trace = session.coordinator.getCachedTrace("p1")!!
      assertEquals(3, trace.sampleCount)
      assertEquals(snaps[0].timeSeconds, trace.timeAt(0), 0.0)
      assertEquals(snaps[4].timeSeconds, trace.timeAt(1), 0.0)
      assertEquals(snaps[8].timeSeconds, trace.timeAt(2), 0.0)
      assertEquals(2, session.maxObservedPendingQueueSize)
    } finally {
      releaseAnalysis.get().countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      executor.shutdownNow()
    }
  }

  // --- 4. Thread isolation proof (delayed analysis never blocks simulation stepping) ---

  @Test
  fun delayedAnalysisOnWorker_neverBlocksIndependentControllerStepping() {
    val workerExec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g-worker") }
    val simExec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g-sim") }
    val workerDispatcher = workerExec.asCoroutineDispatcher()
    val simDispatcher = simExec.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(simDispatcher, config)

    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val workerThreadName = AtomicReference<String>("")

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        workerThreadName.set(Thread.currentThread().name)
        analysisEntered.countDown()
        assertTrue(releaseAnalysis.await(5, TimeUnit.SECONDS))
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()

      val firstJob = td.stepSingle(2.0e-5)
      assertNotNull(firstJob)
      assertTrue("Worker must enter blocked analysis", analysisEntered.await(5, TimeUnit.SECONDS))
      awaitCondition { firstJob!!.isCompleted }
      assertTrue(workerThreadName.get().startsWith("probe-r7g-worker"))

      // Controller must keep stepping freely on sim thread while worker analysis is blocked!
      for (expectedStep in 2L..6L) {
        val job = td.stepSingle(2.0e-5)
        assertNotNull(job)
        awaitCondition { job!!.isCompleted }
        assertEquals(expectedStep, td.uiState.value.stepCount)
      }
      assertEquals(6L, td.uiState.value.stepCount)

      releaseAnalysis.countDown()
      awaitCondition {
        session.coordinator.uiState.value.processingStatus.let {
          it.recordedSampleEventCount >= 6L &&
            it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT &&
            it.workerState == LayeredTimeDomainProbeWorkerState.IDLE
        }
      }
      val trace = session.coordinator.getCachedTrace("p1")!!
      assertEquals(6, trace.sampleCount)
      assertEquals(AcousticProbeAnalysis.analyze(trace), session.coordinator.uiState.value.probes[0].analysisResult)
    } finally {
      releaseAnalysis.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      simDispatcher.close()
      workerExec.shutdownNow()
      simExec.shutdownNow()
    }
  }

  // --- 5. Comprehensive numerical consistency vs synchronous AcousticProbeAnalysis ---

  @Test
  fun asyncAnalysisMatchesSynchronousReferenceAcrossEdgeCases() = runTest {
    val cases = listOf(
      "empty" to AcousticProbeTrace(
        probe = AcousticProbeConfig("c0", "Empty", 0.5),
        location = null,
        capacity = 8,
        totalRecordedCount = 0L,
        overwrittenCount = 0L,
        timesSeconds = DoubleArray(0),
        pressuresPa = DoubleArray(0),
        velocitiesMPerS = DoubleArray(0),
        intensitiesWPerM2 = DoubleArray(0),
      ),
      "single" to AcousticProbeTrace(
        probe = AcousticProbeConfig("c1", "Single", 0.5),
        location = null,
        capacity = 8,
        totalRecordedCount = 1L,
        overwrittenCount = 0L,
        timesSeconds = doubleArrayOf(0.00125),
        pressuresPa = doubleArrayOf(-12.5),
        velocitiesMPerS = doubleArrayOf(0.03125),
        intensitiesWPerM2 = doubleArrayOf(-0.390625),
      ),
      "nonuniform_and_mixed_sign" to AcousticProbeTrace(
        probe = AcousticProbeConfig("c2", "Nonuniform", 0.5),
        location = null,
        capacity = 8,
        totalRecordedCount = 12L,
        overwrittenCount = 7L,
        timesSeconds = doubleArrayOf(0.001, 0.0011, 0.009, 0.015, 0.01501),
        pressuresPa = doubleArrayOf(0.0, 20.0, -35.0, 12.0, -4.0),
        velocitiesMPerS = doubleArrayOf(0.0, 0.04, -0.07, 0.01, -0.02),
        intensitiesWPerM2 = doubleArrayOf(0.0, 0.8, 2.45, 0.12, 0.08),
      ),
      "small_magnitude" to AcousticProbeTrace(
        probe = AcousticProbeConfig("c3", "Tiny", 0.5),
        location = null,
        capacity = 8,
        totalRecordedCount = 3L,
        overwrittenCount = 0L,
        timesSeconds = doubleArrayOf(1e-6, 2e-6, 3e-6),
        pressuresPa = doubleArrayOf(1e-9, -2e-9, 3e-9),
        velocitiesMPerS = doubleArrayOf(1e-12, -1e-12, 2e-12),
        intensitiesWPerM2 = doubleArrayOf(1e-21, 2e-21, 6e-21),
      ),
      "large_magnitude" to AcousticProbeTrace(
        probe = AcousticProbeConfig("c4", "Large", 0.5),
        location = null,
        capacity = 8,
        totalRecordedCount = 3L,
        overwrittenCount = 0L,
        timesSeconds = doubleArrayOf(0.1, 0.2, 0.3),
        pressuresPa = doubleArrayOf(1e6, -1.5e6, 0.5e6),
        velocitiesMPerS = doubleArrayOf(1e3, -2e3, 1.5e3),
        intensitiesWPerM2 = doubleArrayOf(1e9, 3e9, 0.75e9),
      ),
    )

    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val td = newTdController(dispatcher, config)
    val session = LayeredTimeDomainProbeSession(td, sampleCapacityPerProbe = 4)
    try {
      for ((label, trace) in cases) {
        val expected = AcousticProbeAnalysis.analyze(trace)
        val actual = session.analysisExecutor(trace)
        assertEquals("Mismatch for case '$label'", expected, actual)
      }

      // Live ring-buffer wraparound (3x capacity overwrite) via full async pipeline.
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("wrap", "Wrap", 0.6)).isValid)
      session.coordinator.startRecording()
      val snaps = generateSnapshots(config, 14)
      snaps.forEach { snap ->
        session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap))
      }
      advanceUntilIdle()

      val wrappedEntry = session.coordinator.uiState.value.probes.first { it.id == "wrap" }
      assertEquals(4, wrappedEntry.sampleCount)
      assertEquals(14L, wrappedEntry.totalRecordedCount)
      assertEquals(10L, wrappedEntry.overwrittenCount)
      val ref = AcousticProbeAnalysis.analyze(wrappedEntry.cachedTrace!!)
      assertEquals(ref, wrappedEntry.analysisResult)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  // --- 6. Complete lifecycle & shutdown qualification ---

  @Test
  fun disposeWithQueuedCommandsAndActiveAnalysis_accountsInterruptedAndIsolatesNewSession() {
    val workerExec = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-r7g-disp") }
    val workerDispatcher = workerExec.asCoroutineDispatcher()
    val config = createConfig()
    val td = newTdController(workerDispatcher, config)

    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val session1 = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        analysisEntered.countDown()
        try {
          releaseAnalysis.await(5, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
          // Expected on shutdown cancellation.
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    val postDisposeChanges = AtomicLong(0L)
    try {
      assertTrue(session1.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session1.coordinator.startRecording()
      val snaps = generateSnapshots(config, 4)

      session1.handleSnapshotEvent(syntheticEvent(session1.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]))
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))
      for (i in 1..3) {
        session1.handleSnapshotEvent(syntheticEvent(session1.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[i]))
      }
      assertEquals(3, session1.pendingQueueSize)

      session1.dispose()
      session1.dispose() // idempotent
      val stateAfterDispose = session1.coordinator.uiState.value
      assertEquals(LayeredTimeDomainProbeWorkerState.SHUTDOWN, stateAfterDispose.processingStatus.workerState)
      assertEquals(3L, stateAfterDispose.processingStatus.interruptedSampleCount)
      assertEquals(0, session1.pendingQueueSize)
      assertEquals(0, td.activeSnapshotSubscriptionCount)

      releaseAnalysis.countDown()
      // Starting a brand-new session on the same controller must never receive stale publications from session1.
      val session2 = LayeredTimeDomainProbeSession(controller = td, workerDispatcher = workerDispatcher)
      try {
        assertEquals(1, td.activeSnapshotSubscriptionCount)
        assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, session2.coordinator.uiState.value.processingStatus.workerState)
        assertEquals(0L, session2.capturedSampleEventCount)
        if (session1.coordinator.uiState.value !== stateAfterDispose) {
          postDisposeChanges.incrementAndGet()
        }
        assertEquals(0L, postDisposeChanges.get())
      } finally {
        session2.dispose()
      }
      assertEquals(0, td.activeSnapshotSubscriptionCount)
    } finally {
      releaseAnalysis.countDown()
      session1.dispose()
      td.dispose()
      workerDispatcher.close()
      workerExec.shutdownNow()
    }
  }

  @Test
  fun viewModelClearAndLifecycleEvents_closeSubscriptionsPauseAndNeverAutoResume() = runTest {
    // 1. ViewModel clearing closes subscription and shuts down probe session cleanly.
    val store = ViewModelStore()
    val vm = ViewModelProvider(store, ViewModelProvider.NewInstanceFactory())[LayeredTimeDomainViewModel::class.java]
    assertEquals(1, vm.controller.activeSnapshotSubscriptionCount)
    store.clear()
    assertTrue(vm.probeSession.isDisposed)
    assertEquals(0, vm.controller.activeSnapshotSubscriptionCount)
    assertEquals(
      LayeredTimeDomainProbeWorkerState.SHUTDOWN,
      vm.probeCoordinator.uiState.value.processingStatus.workerState,
    )

    // 2. Tab exit, ON_PAUSE, ON_STOP pause active recording and never auto-resume on ON_RESUME/tab return.
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    val session = LayeredTimeDomainProbeSession(td)
    val owner = TestLifecycleOwner()
    val showScreen = mutableStateOf(true)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          CompositionLocalProvider(LocalLifecycleOwner provides owner) {
            if (showScreen.value) {
              AcousticsScreen(
                layeredTimeDomainController = td,
                layeredTimeDomainProbeSession = session,
                initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
              )
            }
          }
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      session.coordinator.startRecording()
      clickTag("acoustics_exp_uniform_tab")
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)

      clickTag("acoustics_exp_layered_td_tab")
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)

      session.coordinator.resumeRecording()
      composeTestRule.runOnUiThread {
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
      }
      composeTestRule.waitForIdle()
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)

      showScreen.value = false
      Snapshot.sendApplyNotifications()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
    } finally {
      session.dispose()
      td.dispose()
    }
    assertEquals(0, td.activeSnapshotSubscriptionCount)
  }
}
