package com.example.ui.acoustics

import com.example.physics.acoustics.AcousticProbeAnalysis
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
import java.io.File
import java.security.MessageDigest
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
import org.junit.BeforeClass
import org.junit.Test

/**
 * Isolated pure-JVM JUnit 4 verification harness executing the four Stage 7B-R7G.1-R
 * exception-recovery scenarios directly against the compiled FIELDLAB production sources.
 *
 * Mirrors section G of `app/src/test/java/com/example/ui/acoustics/LayeredTimeDomainProbeRecoveryAndRebindingTest.kt`
 * without Robolectric, Compose UI test artifacts, or Android Gradle Plugin dependencies.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LayeredTimeDomainProbeRecoveryIsolatedJvmTest {

  companion object {
    @JvmStatic
    @BeforeClass
    fun printAndVerifyCompiledProductionSources() {
      val stream = LayeredTimeDomainProbeRecoveryIsolatedJvmTest::class.java
        .classLoader
        .getResourceAsStream("production-sources.sha256")
        ?: error("Missing generated production-sources.sha256 manifest resource")
      val lines = stream.bufferedReader().use { it.readLines() }
      println("=== R7G.1-R.1 COMPILED PRODUCTION SOURCES & STUBS (SHA-256) ===")
      var prodCount = 0
      var stubCount = 0
      for (line in lines) {
        if (line.isBlank()) continue
        if (line.startsWith("#")) {
          println(line)
          continue
        }
        val parts = line.split('\t')
        require(parts.size == 4) { "Malformed manifest entry: $line" }
        val (kind, expectedHash, repoRelativePath, absolutePath) = parts
        val file = File(absolutePath)
        assertTrue("Compiled source file must exist on disk: $absolutePath", file.isFile)
        val actualHash = sha256Hex(file)
        assertEquals(
          "SHA-256 mismatch for $repoRelativePath between compilation and test execution",
          expectedHash,
          actualHash,
        )
        println("$kind  $actualHash  $repoRelativePath")
        if (kind == "PROD") {
          prodCount += 1
        } else if (kind == "STUB") {
          stubCount += 1
        }
      }
      assertEquals("Expected exact 16 compiled production files", 16, prodCount)
      assertEquals("Expected exact 2 minimal unused-wrapper stub files", 2, stubCount)
      println("=== VERIFIED: $prodCount production source files, $stubCount unused-wrapper stubs ===")
    }

    private fun sha256Hex(file: File): String {
      val digest = MessageDigest.getInstance("SHA-256")
      file.inputStream().use { input ->
        val buffer = ByteArray(8192)
        while (true) {
          val read = input.read(buffer)
          if (read <= 0) break
          digest.update(buffer, 0, read)
        }
      }
      return digest.digest().joinToString("") { "%02x".format(it) }
    }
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

  // --- Scenario 1: First dirty probe export exception ---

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
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[0]))
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]))
      advanceUntilIdle()

      val baseline = session.coordinator.uiState.value
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, baseline.processingStatus.analysisFreshness)
      val baselineTraces = baseline.probes.associate { it.id to it.cachedTrace!! }
      val baselineAnalyses = baseline.probes.associate { it.id to it.analysisResult }
      val baselineInterrupted = baseline.processingStatus.interruptedSampleCount
      val baselineRejected = baseline.processingStatus.rejectedSampleEventCount

      failExport.set(true)
      session.coordinator.setTraceExporter { probeId, defaultExport ->
        if (failExport.get() && probeId == "p1") {
          throw IllegalStateException("Injected export failure on first probe $probeId")
        }
        defaultExport()
      }

      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[2]))
      advanceUntilIdle()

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
        assertEquals(baselineTraces.getValue(id), entry.cachedTrace)
        assertEquals(baselineAnalyses.getValue(id), entry.analysisResult)
      }
      assertStateInvariants(session)

      failExport.set(false)
      val analysisRunsBeforeRetry = failed.processingStatus.analysisRunCount
      assertTrue(session.coordinator.retryAnalysis())
      assertFalse(session.coordinator.retryAnalysis())
      advanceUntilIdle()

      val recovered = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.STOPPED, recovered.recorderState)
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

  // --- Scenario 2: Later dirty probe export exception (atomic rollback) ---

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

      for (id in listOf("p1", "p2", "p3")) {
        val entry = failed.probes.first { it.id == id }
        assertTrue(entry.isAnalysisStale)
        assertEquals(2, entry.sampleCount)
        assertEquals(2L, entry.totalRecordedCount)
        assertEquals(baselineTraces.getValue(id), entry.cachedTrace)
        assertEquals(baselineAnalyses.getValue(id), entry.analysisResult)
      }
      assertStateInvariants(session)

      assertTrue(session.coordinator.retryAnalysis())
      advanceUntilIdle()
      val failedAgain = session.coordinator.uiState.value.processingStatus
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, failedAgain.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, failedAgain.analysisFreshness)
      assertEquals(setOf("p1", "p2", "p3"), failedAgain.staleProbeIds)
      assertTrue(failedAgain.canRetryAnalysis)
      assertEquals(1L, failedAgain.retryAttemptCount)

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

  // --- Scenario 3: Lifecycle fencing ---

  @Test
  fun exportExceptionFollowedByClearResetGeometryAndDisposal_fencesStaleRetryAndState() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val shrunk = createConfig(
      leftLength = 0.8,
      interiorLength = 0.4,
      rightLength = 0.8,
      leftCells = 40,
      interiorCells = 20,
      rightCells = 40,
    )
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

  // --- Scenario 4: Concurrent retry racing with new snapshots ---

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

      assertTrue(session.coordinator.retryAnalysis())
      assertTrue(retryAnalysisEntered.await(5, TimeUnit.SECONDS))
      assertTrue(session.coordinator.uiState.value.processingStatus.isRetryingAnalysis)

      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snaps[1]))
      assertEquals(1, session.pendingQueueSize)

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
