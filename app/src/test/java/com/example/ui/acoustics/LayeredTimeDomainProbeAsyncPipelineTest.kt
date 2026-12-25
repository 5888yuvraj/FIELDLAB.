package com.example.ui.acoustics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.physics.acoustics.AcousticProbeAnalysis
import com.example.physics.acoustics.AcousticProbeAnalysisResult
import com.example.physics.acoustics.AcousticProbeConfig
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRecordStatus
import com.example.physics.acoustics.AcousticRecorderState
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInitialState
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.LayeredRelaxationSnapshot
import com.example.physics.acoustics.LayeredRelaxationWaveEngine
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import com.example.ui.theme.FieldLabTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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
class LayeredTimeDomainProbeAsyncPipelineTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun createCustomConfig(
    leftLength: Double = 1.2,
    interiorLength: Double = 0.6,
    rightLength: Double = 1.2,
    leftCells: Int = 60,
    interiorCells: Int = 30,
    rightCells: Int = 60,
    interiorDensity: Double = 4.8,
    interiorSpeed: Double = 500.0,
    relaxationStrength: Double = 0.2,
    boundaryConditions: RelaxationAcousticBoundaryConditions =
      RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    pulseAmplitudePa: Double = 20.0,
  ): LayeredTimeDomainConfiguration {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, 2.0e-4, "Air-like")
    val slab = AcousticRelaxationMaterial.singleRelaxation(
      densityKgPerM3 = interiorDensity,
      relaxedSoundSpeedMPerS = interiorSpeed,
      strength = relaxationStrength,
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
    config: LayeredTimeDomainConfiguration = createCustomConfig(),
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
    val snapshots = ArrayList<LayeredRelaxationSnapshot>(count)
    repeat(count) {
      assertTrue(engine.step(dt))
      snapshots.add(engine.snapshot())
    }
    return snapshots
  }

  private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    while (System.nanoTime() < deadline) {
      if (predicate()) return
      Thread.onSpinWait()
      Thread.yield()
    }
    assertTrue("Timed out waiting for condition", predicate())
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

  // --- Category A: Threading & Ownership ---

  @Test
  fun analysisExecutesOffCallbackThreadOnSingleWorkerWithNoOverlap() {
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-worker-test-a1") }
    val workerDispatcher = executor.asCoroutineDispatcher()
    val testDispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "ctrl-test-a1") }
    val ctrlDispatcher = testDispatcher.asCoroutineDispatcher()
    val config = createCustomConfig()
    val td = newTdController(ctrlDispatcher, config)

    val callbackThread = Thread.currentThread()
    val analysisThreadRef = AtomicReference<Thread?>(null)
    val inFlight = AtomicInteger(0)
    val maxConcurrent = AtomicInteger(0)
    val analysisCalls = AtomicInteger(0)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        analysisThreadRef.set(Thread.currentThread())
        val active = inFlight.incrementAndGet()
        maxConcurrent.accumulateAndGet(active, ::maxOf)
        analysisCalls.incrementAndGet()
        try {
          AcousticProbeAnalysis.analyze(trace)
        } finally {
          inFlight.decrementAndGet()
        }
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()

      val snaps = generateSnapshots(config, 4)
      snaps.forEachIndexed { idx, snap ->
        session.handleSnapshotEvent(
          syntheticEvent(
            seq = session.lastProcessedSequenceNumber + 1L,
            gen = td.currentGeneration,
            config = config,
            snapshot = snap,
          ),
        )
      }

      awaitCondition {
        session.coordinator.uiState.value.processingStatus.let {
          it.processedSampleEventCount == 4L &&
            it.workerState == LayeredTimeDomainProbeWorkerState.IDLE &&
            it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT
        }
      }

      assertNotNull(analysisThreadRef.get())
      assertFalse(
        "Analysis must execute off the simulation-completing thread",
        analysisThreadRef.get() === callbackThread,
      )
      assertTrue(
        "Expected dedicated probe worker thread, got ${analysisThreadRef.get()!!.name}",
        analysisThreadRef.get()!!.name.startsWith("probe-worker-test-a1"),
      )
      assertEquals(1, maxConcurrent.get())
      assertTrue(analysisCalls.get() >= 1)
    } finally {
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      ctrlDispatcher.close()
      executor.shutdownNow()
      testDispatcher.shutdownNow()
    }
  }

  @Test
  fun analysisRunsOutsideRecorderLockSoCoordinatorReadsAndUiStayNonBlocking() {
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-worker-test-a2") }
    val workerDispatcher = executor.asCoroutineDispatcher()
    val config = createCustomConfig()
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
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p2", "Far", 2.0)).isValid)
      session.coordinator.startRecording()

      val snap = generateSnapshots(config, 1).single()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap),
      )

      assertTrue("Worker must enter analysisExecutor", analysisEntered.await(5, TimeUnit.SECONDS))

      // While analysis is blocked on releaseAnalysis, recorderLock MUST NOT be held.
      assertEquals(2, session.coordinator.probeConfigs().size)
      assertEquals(AcousticRecorderState.RECORDING, session.coordinator.recorderState)
      assertTrue(session.coordinator.selectProbe("p2"))
      assertEquals("p2", session.coordinator.uiState.value.selectedProbeId)
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.STALE,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )
      assertEquals(
        LayeredTimeDomainProbeWorkerState.PROCESSING,
        session.coordinator.uiState.value.processingStatus.workerState,
      )

      releaseAnalysis.countDown()
      awaitCondition {
        session.coordinator.uiState.value.processingStatus.let {
          it.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT &&
            it.workerState == LayeredTimeDomainProbeWorkerState.IDLE
        }
      }
    } finally {
      releaseAnalysis.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      executor.shutdownNow()
    }
  }

  // --- Category B: Ordering & Integrity ---

  @Test
  fun queuedSnapshotsPreserveStrictFifoOrderTimestampsAndExactCounts() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createCustomConfig()
    val td = newTdController(dispatcher, config)
    val session = LayeredTimeDomainProbeSession(td, maxPendingEvents = 16)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()

      val snaps = generateSnapshots(config, 10)
      snaps.forEach { snap ->
        session.handleSnapshotEvent(
          syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap),
        )
      }
      assertEquals(10, session.pendingQueueSize)
      assertEquals(10L, session.capturedSampleEventCount)

      advanceUntilIdle()

      val ps = session.coordinator.uiState.value.processingStatus
      assertEquals(0, ps.pendingEventCount)
      assertEquals(10L, ps.capturedSampleEventCount)
      assertEquals(10L, ps.processedSampleEventCount)
      assertEquals(0L, ps.interruptedSampleCount)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, ps.analysisFreshness)

      val trace = session.coordinator.getCachedTrace("p1")!!
      assertEquals(10, trace.sampleCount)
      for (i in 0 until 10) {
        assertEquals(snaps[i].timeSeconds, trace.timeAt(i), 0.0)
        if (i > 0) {
          assertTrue(trace.timeAt(i) > trace.timeAt(i - 1))
        }
      }

      val expectedAnalysis = AcousticProbeAnalysis.analyze(trace)
      assertEquals(expectedAnalysis, session.coordinator.uiState.value.probes[0].analysisResult)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun pauseStopAndResetFlushDirtyAnalysisInvalidateStaleAndNeverAutoResume() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createCustomConfig()
    val td = newTdController(dispatcher, config)
    val session = LayeredTimeDomainProbeSession(td)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()

      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      session.coordinator.stopRecording()
      advanceUntilIdle()
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
      assertEquals(1, session.coordinator.uiState.value.probes[0].sampleCount)
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.CURRENT,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )

      // Reset clears samples/watermarks and marks previously non-empty analysis INVALIDATED.
      session.coordinator.startRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(2, session.coordinator.uiState.value.probes[0].sampleCount)
      td.reset()

      val afterReset = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.PAUSED, afterReset.recorderState)
      assertEquals(0, afterReset.probes[0].sampleCount)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, afterReset.processingStatus.analysisFreshness)

      // Advancing while paused records zero samples.
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(0, session.coordinator.uiState.value.probes[0].sampleCount)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  // --- Category C: Geometry & Generations ---

  @Test
  fun geometryReplacementRejectsPendingOldGenSamplesAndLateAnalysisCompletion() {
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-worker-test-c1") }
    val workerDispatcher = executor.asCoroutineDispatcher()
    val originalConfig = createCustomConfig()
    val shrunkConfig = createCustomConfig(
      leftLength = 0.8,
      interiorLength = 0.4,
      rightLength = 0.8,
      leftCells = 40,
      interiorCells = 20,
      rightCells = 40,
    )
    val td = newTdController(workerDispatcher, originalConfig)

    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val analysisFinished = CountDownLatch(1)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        analysisEntered.countDown()
        assertTrue(releaseAnalysis.await(5, TimeUnit.SECONDS))
        try {
          AcousticProbeAnalysis.analyze(trace)
        } finally {
          analysisFinished.countDown()
        }
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("keep", "Keep", 0.5)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("far", "Far", 2.5)).isValid)
      session.coordinator.startRecording()

      val snaps = generateSnapshots(originalConfig, 3)
      // 1st snapshot enters blocked analysisExecutor; 2nd and 3rd remain queued in old epoch.
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, originalConfig, snaps[0]),
      )
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, originalConfig, snaps[1]),
      )
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, originalConfig, snaps[2]),
      )
      assertEquals(2, session.pendingQueueSize)

      val genBefore = session.coordinator.uiState.value.geometryGeneration
      val analysisRunsBefore = session.coordinator.uiState.value.processingStatus.analysisRunCount
      // Replace geometry while old-gen analysis is in flight and 2 old-gen snapshots are queued.
      session.handleSnapshotEvent(
        syntheticEvent(
          seq = session.lastProcessedSequenceNumber + 1L,
          gen = td.currentGeneration + 1L,
          config = shrunkConfig,
          snapshot = LayeredRelaxationWaveEngine(shrunkConfig.parameters, shrunkConfig.buildInitialState()).snapshot(),
          reason = LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED,
        ),
      )

      assertEquals(0, session.pendingQueueSize)
      assertEquals(2L, session.supersededEventCount)
      assertEquals(genBefore + 1L, session.coordinator.uiState.value.geometryGeneration)
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )

      // Release blocked old-gen analysis; its commit MUST be rejected.
      releaseAnalysis.countDown()
      assertTrue(analysisFinished.await(5, TimeUnit.SECONDS))
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE }

      val after = session.coordinator.uiState.value
      assertEquals(0, after.probes.first { it.id == "keep" }.sampleCount)
      assertEquals(AcousticProbeAnalysisResult.Empty, after.probes.first { it.id == "keep" }.analysisResult)
      assertEquals(LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN, after.probes.first { it.id == "far" }.resolutionStatus)
      assertFalse(after.probes.first { it.id == "far" }.config.enabled)
      assertEquals(analysisRunsBefore, after.processingStatus.analysisRunCount)
    } finally {
      releaseAnalysis.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      executor.shutdownNow()
    }
  }

  @Test
  fun moveAndRemoveDuringInFlightAnalysisRejectStaleCommits() {
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-worker-test-c2") }
    val workerDispatcher = executor.asCoroutineDispatcher()
    val config = createCustomConfig()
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
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("moveMe", "Move", 0.5)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("dropMe", "Drop", 0.9)).isValid)
      session.coordinator.startRecording()

      val snap = generateSnapshots(config, 1).single()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap),
      )
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))

      assertTrue(session.coordinator.moveProbe("moveMe", 1.5).isValid)
      assertTrue(session.coordinator.removeProbe("dropMe"))

      releaseAnalysis.countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE }

      val after = session.coordinator.uiState.value
      assertEquals(1, after.probes.size)
      assertEquals("moveMe", after.probes[0].id)
      assertEquals(1.5, after.probes[0].positionMeters, 0.0)
      assertEquals(0, after.probes[0].sampleCount)
      assertEquals(AcousticProbeAnalysisResult.Empty, after.probes[0].analysisResult)
    } finally {
      releaseAnalysis.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      executor.shutdownNow()
    }
  }

  @Test
  fun materialAndBoundaryConditionChangesRebuildAndInitialStateOnlyResets() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val baseConfig = createCustomConfig()
    val td = newTdController(dispatcher, baseConfig)
    val session = LayeredTimeDomainProbeSession(td)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(1, session.coordinator.uiState.value.probes[0].sampleCount)

      val gen1 = session.coordinator.uiState.value.geometryGeneration
      assertTrue(td.applyConfiguration(createCustomConfig(interiorDensity = 7.5, interiorSpeed = 610.0)))
      assertEquals(gen1 + 1L, session.coordinator.uiState.value.geometryGeneration)
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )

      session.coordinator.startRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      val gen2 = session.coordinator.uiState.value.geometryGeneration
      assertTrue(
        td.applyConfiguration(
          createCustomConfig(
            interiorDensity = 7.5,
            interiorSpeed = 610.0,
            boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
          ),
        ),
      )
      assertEquals(gen2 + 1L, session.coordinator.uiState.value.geometryGeneration)
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)

      // Initial-state-only change does NOT bump geometryGeneration.
      session.coordinator.startRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      val gen3 = session.coordinator.uiState.value.geometryGeneration
      assertTrue(
        td.applyConfiguration(
          createCustomConfig(
            interiorDensity = 7.5,
            interiorSpeed = 610.0,
            boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
            pulseAmplitudePa = 35.0,
          ),
        ),
      )
      assertEquals(gen3, session.coordinator.uiState.value.geometryGeneration)
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      assertEquals(0, session.coordinator.uiState.value.probes[0].sampleCount)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  // --- Category D: Backpressure ---

  @Test
  fun boundedQueueOverloadIsDeterministicPreservesAcceptedSamplesAndRequiresExplicitResume() {
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-worker-test-d1") }
    val workerDispatcher = executor.asCoroutineDispatcher()
    val config = createCustomConfig()
    val td = newTdController(workerDispatcher, config)

    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      maxPendingEvents = 2,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        if (trace.sampleCount == 1) {
          analysisEntered.countDown()
          assertTrue(releaseAnalysis.await(5, TimeUnit.SECONDS))
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()

      val snaps = generateSnapshots(config, 5)
      // Snap 0 starts worker and blocks in analysisExecutor.
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]),
      )
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))

      // Snaps 1 and 2 fill the bounded queue (capacity 2).
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]),
      )
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[2]),
      )
      assertEquals(2, session.pendingQueueSize)
      assertFalse(session.coordinator.uiState.value.processingStatus.overloaded)

      // Snap 3 overflows -> deterministic non-blocking OVERLOADED + PAUSED.
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[3]),
      )
      val overloadedState = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.PAUSED, overloadedState.recorderState)
      assertTrue(overloadedState.processingStatus.overloaded)
      assertEquals(LayeredTimeDomainProbeWorkerState.OVERLOADED, overloadedState.processingStatus.workerState)
      assertEquals(1L, overloadedState.processingStatus.interruptedSampleCount)
      assertTrue(overloadedState.warnings.any { it.contains("reached capacity (2)") })

      // Release blocked worker: already-recorded snap 0 stays preserved; OVERLOADED stays visible until Resume.
      releaseAnalysis.countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.pendingEventCount == 0 }
      val postDrain = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.PAUSED, postDrain.recorderState)
      assertTrue(postDrain.processingStatus.overloaded)
      assertEquals(LayeredTimeDomainProbeWorkerState.OVERLOADED, postDrain.processingStatus.workerState)
      assertEquals(1, postDrain.probes[0].sampleCount)

      // Explicit resume clears overload flag and allows snap 4 to be recorded.
      session.coordinator.resumeRecording()
      assertFalse(session.coordinator.uiState.value.processingStatus.overloaded)
      assertEquals(AcousticRecorderState.RECORDING, session.coordinator.recorderState)

      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[4]),
      )
      awaitCondition {
        session.coordinator.uiState.value.probes[0].sampleCount == 2 &&
          session.coordinator.uiState.value.processingStatus.analysisFreshness ==
            LayeredTimeDomainProbeAnalysisFreshness.CURRENT
      }
      assertEquals(snaps[4].timeSeconds, session.coordinator.getCachedTrace("p1")!!.timeAt(1), 0.0)
    } finally {
      releaseAnalysis.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      executor.shutdownNow()
    }
  }

  // --- Category E: Analysis Coalescing & Exactness ---

  @Test
  fun burstCoalescesAnalysisSkipsUnchangedDisabledProbesAndMatchesSyncAnalysis() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createCustomConfig()
    val td = newTdController(dispatcher, config)
    val analysisInvocations = AtomicInteger(0)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      analysisExecutor = { trace ->
        analysisInvocations.incrementAndGet()
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("active", "Active", 0.6, enabled = true)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("muted", "Muted", 1.5, enabled = false)).isValid)
      val exportsAfterSetup = session.coordinator.totalExportCount

      session.coordinator.startRecording()
      val snaps = generateSnapshots(config, 6)
      snaps.forEach { snap ->
        session.handleSnapshotEvent(
          syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap),
        )
      }
      advanceUntilIdle()

      val exportsAfterBurst = session.coordinator.totalExportCount
      // All 6 snapshots coalesced into a single export & analysis pass for ONLY the active probe.
      assertEquals(1L, exportsAfterBurst - exportsAfterSetup)
      assertEquals(1, analysisInvocations.get())

      val trace = session.coordinator.getCachedTrace("active")!!
      assertEquals(6, trace.sampleCount)
      assertEquals(
        AcousticProbeAnalysis.analyze(trace),
        session.coordinator.uiState.value.probes.first { it.id == "active" }.analysisResult,
      )
      assertEquals(0, session.coordinator.uiState.value.probes.first { it.id == "muted" }.sampleCount)
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.CURRENT,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  // --- Category F: Lifecycle & Failure ---

  @Test
  fun workerExceptionTransitionsToFailedPreservingAcceptedSamplesWithoutCrashing() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createCustomConfig()
    val td = newTdController(dispatcher, config)
    val shouldFail = true
    var failNext = shouldFail
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      analysisExecutor = { trace ->
        if (failNext) {
          throw IllegalStateException("Synthetic analysis failure")
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      val snaps = generateSnapshots(config, 2)

      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]),
      )
      advanceUntilIdle()

      val failedState = session.coordinator.uiState.value
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, failedState.processingStatus.workerState)
      assertEquals("Synthetic analysis failure", failedState.processingStatus.workerErrorMessage)
      assertEquals(AcousticRecorderState.PAUSED, failedState.recorderState)
      assertEquals(1, failedState.probes[0].sampleCount)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, failedState.processingStatus.analysisFreshness)

      // Recovery on explicit Resume after transient failure resolves.
      failNext = false
      session.coordinator.resumeRecording()
      assertNull(session.coordinator.uiState.value.processingStatus.workerErrorMessage)
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]),
      )
      advanceUntilIdle()

      val recovered = session.coordinator.uiState.value
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, recovered.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, recovered.processingStatus.analysisFreshness)
      assertEquals(2, recovered.probes[0].sampleCount)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun disposeDuringInFlightAnalysisCancelsWorkerPreventsPostDisposalPublicationAndIsIdempotent() {
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "probe-worker-test-f2") }
    val workerDispatcher = executor.asCoroutineDispatcher()
    val config = createCustomConfig()
    val td = newTdController(workerDispatcher, config)

    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        analysisEntered.countDown()
        try {
          releaseAnalysis.await(5, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
          // Expected on dispose() cancellation.
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    val emissionsAfterDispose = AtomicLong(0L)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()

      val snap = generateSnapshots(config, 1).single()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap),
      )
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))

      session.dispose()
      session.dispose() // idempotent
      assertTrue(session.isDisposed)
      assertEquals(0, td.activeSnapshotSubscriptionCount)
      val stateAtDispose = session.coordinator.uiState.value
      assertEquals(LayeredTimeDomainProbeWorkerState.SHUTDOWN, stateAtDispose.processingStatus.workerState)
      assertEquals(0, session.pendingQueueSize)

      val snapshotAfterDispose = session.coordinator.uiState.value
      // Trigger late completions / direct telemetry updates after dispose: must be ignored.
      releaseAnalysis.countDown()
      session.coordinator.updateProcessingTelemetry(workerState = LayeredTimeDomainProbeWorkerState.IDLE)
      session.coordinator.markWorkerFailed("late error")
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap),
      )
      if (session.coordinator.uiState.value !== snapshotAfterDispose) {
        emissionsAfterDispose.incrementAndGet()
      }

      assertEquals(0L, emissionsAfterDispose.get())
      assertEquals(
        LayeredTimeDomainProbeWorkerState.SHUTDOWN,
        session.coordinator.uiState.value.processingStatus.workerState,
      )
    } finally {
      releaseAnalysis.countDown()
      session.dispose()
      td.dispose()
      workerDispatcher.close()
      executor.shutdownNow()
    }
  }

  // --- Category G: UI Regression ---

  @Test
  fun panelDisplaysProcessingFreshnessStaleOverloadAndErrorStatesAt320dp() {
    val params = createCustomConfig().parameters
    val probe = LayeredTimeDomainProbeEntry(
      config = AcousticProbeConfig("p1", "Mic", 0.6),
      location = null,
      resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
      sampleCount = 4,
      totalRecordedCount = 4L,
      overwrittenCount = 0L,
      cachedTrace = null,
      analysisResult = AcousticProbeAnalysisResult.Empty,
    )
    val telemetry = LayeredTimeDomainProbeTelemetry(
      sampleCapacityPerProbe = 512,
      minSampleIntervalSeconds = 0.0,
      totalRegisteredProbeCount = 1,
      boundProbeCount = 1,
      activeProbeCount = 1,
      lastRecordStatus = AcousticRecordStatus.RECORDED,
    )
    val overloadedUiState = LayeredTimeDomainProbeUiState(
      domainLengthMeters = params.totalComputationalLengthMeters,
      geometryGeneration = 1L,
      recorderState = AcousticRecorderState.PAUSED,
      probes = listOf(probe),
      selectedProbeId = "p1",
      telemetry = telemetry,
      warnings = listOf("Probe processing queue reached capacity (2)."),
      processingStatus = LayeredTimeDomainProbeProcessingStatus(
        workerState = LayeredTimeDomainProbeWorkerState.OVERLOADED,
        analysisFreshness = LayeredTimeDomainProbeAnalysisFreshness.STALE,
        pendingEventCount = 2,
        maxPendingEventCount = 2,
        capturedSampleEventCount = 2L,
        processedSampleEventCount = 0L,
        interruptedSampleCount = 1L,
        overloaded = true,
        overloadMessage = "Probe processing queue reached capacity (2).",
        workerErrorMessage = "Worker diagnostic error.",
      ),
    )

    composeTestRule.setContent {
      FieldLabTheme {
        Box(modifier = Modifier.width(320.dp)) {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            LayeredTimeDomainProbePanelContent(
              uiState = overloadedUiState,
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
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("probe_worker_state").assertTextContains("OVERLOADED", substring = true)
    composeTestRule.onNodeWithTag("probe_analysis_freshness").assertTextContains("STALE", substring = true)
    composeTestRule.onNodeWithTag("probe_overload_banner").assertTextContains("reached capacity (2)", substring = true)
    composeTestRule.onNodeWithTag("probe_worker_error_banner").assertTextContains("Worker diagnostic error", substring = true)
    composeTestRule.onNodeWithTag("probe_stats_freshness_badge")
      .assertContentDescriptionContains("STALE", substring = true)
    composeTestRule.onNodeWithTag("probe_telemetry_grid").assertExists()

    val size = composeTestRule.onNodeWithTag("probe_panel").fetchSemanticsNode().size
    assertTrue("probe_panel width must be > 0 at 320dp", size.width > 0)
    assertTrue("probe_panel height must be > 0 at 320dp", size.height > 0)
  }
}
