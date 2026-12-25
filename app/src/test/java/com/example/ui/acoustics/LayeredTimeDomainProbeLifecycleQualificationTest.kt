package com.example.ui.acoustics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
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
class LayeredTimeDomainProbeLifecycleQualificationTest {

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

  private fun awaitCondition(
    timeoutMs: Long = 5_000L,
    predicate: () -> Boolean,
  ) {
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    while (System.nanoTime() < deadline) {
      if (predicate()) return
      Thread.sleep(2L)
    }
    assertTrue("Timed out waiting for condition within ${timeoutMs}ms", predicate())
  }

  private fun clickTag(tag: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    if (!composeTestRule.mainClock.autoAdvance) {
      composeTestRule.mainClock.advanceTimeByFrame()
    }
    composeTestRule.waitForIdle()
  }

  private fun contentDescriptionOf(tag: String, useUnmergedTree: Boolean = false): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = useUnmergedTree)
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString(" ")

  @Test
  fun exportWhileProcessingFailingAndRetrying_neverBypassesWorkerOrClearsRetryEligibility() {
    val exec = Executors.newSingleThreadExecutor()
    val workerDispatcher = exec.asCoroutineDispatcher()
    val td = newTdController(workerDispatcher)
    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val retryEntered = CountDownLatch(1)
    val releaseRetry = CountDownLatch(1)
    val phase = AtomicInteger(0) // 0=block-and-fail, 1=block-retry-and-succeed
    val executorCalls = AtomicInteger(0)

    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        val call = executorCalls.incrementAndGet()
        when (phase.get()) {
          0 -> {
            analysisEntered.countDown()
            assertTrue(releaseAnalysis.await(5, TimeUnit.SECONDS))
            throw IllegalStateException("Simulated worker failure on call $call")
          }
          1 -> {
            retryEntered.countDown()
            assertTrue(releaseRetry.await(5, TimeUnit.SECONDS))
            AcousticProbeAnalysis.analyze(trace)
          }
          else -> AcousticProbeAnalysis.analyze(trace)
        }
      },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      val baselineAnalysisRuns = session.coordinator.uiState.value.processingStatus.analysisRunCount
      session.coordinator.startRecording()

      // Production step triggers async worker.
      assertNotNull(td.stepSingle(2.0e-5))
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))

      // Export while PROCESSING: must NOT invoke synchronous analysis or clear STALE.
      val traceWhileProcessing = session.coordinator.getCachedTrace("p1")!!
      assertEquals(1, traceWhileProcessing.sampleCount)
      assertEquals(1, session.coordinator.getCachedTraces().size)
      assertTrue(session.coordinator.getCachedAnalysis("p1") is AcousticProbeAnalysisResult.Empty)
      val statusDuringProcessing = session.coordinator.uiState.value.processingStatus
      assertEquals(LayeredTimeDomainProbeWorkerState.PROCESSING, statusDuringProcessing.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, statusDuringProcessing.analysisFreshness)
      assertEquals(baselineAnalysisRuns, statusDuringProcessing.analysisRunCount)

      // Release to fail -> FAILED + STALE + canRetryAnalysis.
      releaseAnalysis.countDown()
      awaitCondition {
        session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED
      }

      // Export while FAILED (recovering): must NOT run synchronous analysis or disable Retry Analysis.
      val traceWhileFailed = session.coordinator.getCachedTrace("p1")!!
      assertEquals(1, traceWhileFailed.sampleCount)
      assertTrue(session.coordinator.getCachedAnalysis("p1") is AcousticProbeAnalysisResult.Empty)
      val statusWhileFailed = session.coordinator.uiState.value.processingStatus
      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, statusWhileFailed.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, statusWhileFailed.analysisFreshness)
      assertEquals(setOf("p1"), statusWhileFailed.staleProbeIds)
      assertTrue(statusWhileFailed.canRetryAnalysis)
      assertEquals(baselineAnalysisRuns, statusWhileFailed.analysisRunCount)

      // Explicit retry enters worker and blocks.
      phase.set(1)
      assertTrue(session.coordinator.retryAnalysis())
      assertTrue(retryEntered.await(5, TimeUnit.SECONDS))
      // Duplicate retry rejected while active.
      assertFalse(session.coordinator.retryAnalysis())

      // Export while RETRYING: must preserve isRetryingAnalysis and STALE.
      val traceWhileRetrying = session.coordinator.getCachedTrace("p1")!!
      assertEquals(1, traceWhileRetrying.sampleCount)
      val tracesWhileRetrying = session.coordinator.getCachedTraces()
      assertEquals(1, tracesWhileRetrying.size)
      assertTrue(session.coordinator.getCachedAnalysis("p1") is AcousticProbeAnalysisResult.Empty)
      assertTrue(session.coordinator.uiState.value.processingStatus.isRetryingAnalysis)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, session.coordinator.uiState.value.processingStatus.analysisFreshness)

      // pauseRecording / onVisibilityLost during retry must not fail or corrupt retry progress.
      session.coordinator.pauseRecording()
      session.onVisibilityLost()
      assertTrue(session.coordinator.uiState.value.processingStatus.isRetryingAnalysis)

      // Release retry -> IDLE + CURRENT + valid analysis computed solely by worker executor.
      releaseRetry.countDown()
      awaitCondition {
        val ps = session.coordinator.uiState.value.processingStatus
        ps.workerState == LayeredTimeDomainProbeWorkerState.IDLE &&
          ps.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT &&
          !ps.isRetryingAnalysis
      }
      val analysis = session.coordinator.getCachedAnalysis("p1")
      assertTrue(analysis is AcousticProbeAnalysisResult.Computed)
      assertEquals(1, (analysis as AcousticProbeAnalysisResult.Computed).statistics.sampleCount)
      assertEquals(2, executorCalls.get())
      assertFalse(session.coordinator.uiState.value.processingStatus.canRetryAnalysis)

      // Reset -> reading empty cached trace must preserve INVALIDATED (never clobber to EMPTY).
      td.reset()
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )
      assertEquals(0, session.coordinator.getCachedTrace("p1")!!.sampleCount)
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )
      assertTrue(session.coordinator.getCachedAnalysis("p1") is AcousticProbeAnalysisResult.Empty)
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )
    } finally {
      releaseAnalysis.countDown()
      releaseRetry.countDown()
      td.dispose()
      workerDispatcher.close()
      exec.shutdownNow()
    }
  }

  @Test
  fun stopRecordingFlushRecoveryFromFailed_clearsFailedWorkerStateAndErrorMessage() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    val failAnalysis = AtomicBoolean(true)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = dispatcher,
      analysisExecutor = { trace ->
        if (failAnalysis.get()) {
          throw IllegalStateException("Transient analysis failure")
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()

      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()

      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, session.coordinator.uiState.value.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.STALE, session.coordinator.uiState.value.processingStatus.analysisFreshness)
      assertNotNull(session.coordinator.uiState.value.processingStatus.workerErrorMessage)

      // Recovery succeeds on stopRecording flush -> workerState must NOT remain stuck in FAILED.
      failAnalysis.set(false)
      session.coordinator.stopRecording()
      advanceUntilIdle()

      val ps = session.coordinator.uiState.value.processingStatus
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, ps.workerState)
      assertNull(ps.workerErrorMessage)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, ps.analysisFreshness)
      assertTrue(ps.staleProbeIds.isEmpty())
      assertFalse(ps.canRetryAnalysis)
      assertTrue(session.coordinator.getCachedAnalysis("p1") is AcousticProbeAnalysisResult.Computed)
    } finally {
      td.dispose()
    }
  }

  @Test
  fun controllerDispose_shutsDownAttachedSessionAndRejectsPostDisposalMutations() {
    val exec = Executors.newSingleThreadExecutor()
    val workerDispatcher = exec.asCoroutineDispatcher()
    val td = newTdController(workerDispatcher)
    val analysisEntered = CountDownLatch(1)
    val releaseAnalysis = CountDownLatch(1)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        analysisEntered.countDown()
        releaseAnalysis.await(5, TimeUnit.SECONDS)
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      assertTrue(analysisEntered.await(5, TimeUnit.SECONDS))

      // Calling controller.dispose() alone must shut down the attached probe session too.
      td.dispose()
      val stateAfterDispose = session.coordinator.uiState.value
      assertEquals(LayeredTimeDomainProbeWorkerState.SHUTDOWN, stateAfterDispose.processingStatus.workerState)
      assertEquals(AcousticRecorderState.PAUSED, stateAfterDispose.recorderState)
      assertEquals(0, td.activeSnapshotSubscriptionCount)

      // Post-disposal mutations are cleanly rejected and produce zero state changes.
      session.coordinator.startRecording()
      session.coordinator.resumeRecording()
      session.coordinator.pauseRecording()
      session.coordinator.stopRecording()
      session.coordinator.onSimulationReset()
      session.coordinator.onVisibilityLost()
      assertFalse(session.coordinator.retryAnalysis())
      assertFalse(session.coordinator.removeProbe("p1"))
      assertFalse(session.coordinator.selectProbe("p1"))
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p2", "After", 1.0)).isInvalid)
      assertTrue(session.coordinator.replaceProbe(AcousticProbeConfig("p1", "Moved", 0.8)).isInvalid)
      assertTrue(session.coordinator.moveProbe("p1", 0.8).isInvalid)
      assertTrue(session.coordinator.setProbeEnabled("p1", false).isInvalid)
      assertTrue(session.coordinator.setMinSampleInterval(1e-4).isInvalid)
      assertFalse(session.coordinator.replaceParameters(createConfig(leftLength = 1.5).parameters))
      assertEquals(
        AcousticRecordStatus.IGNORED_NOT_RECORDING,
        session.coordinator.recordSnapshot(td.latestSnapshot).status,
      )

      releaseAnalysis.countDown()
      Thread.sleep(25L)
      assertEquals(stateAfterDispose, session.coordinator.uiState.value)
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
    } finally {
      releaseAnalysis.countDown()
      td.dispose()
      workerDispatcher.close()
      exec.shutdownNow()
    }
  }

  @Test
  fun resetAndGeometryReplacementDuringActiveAnalysis_rejectStaleCompletionAndPreserveReboundRules() {
    val exec = Executors.newSingleThreadExecutor()
    val workerDispatcher = exec.asCoroutineDispatcher()
    val initialCfg = createConfig(leftLength = 1.2, interiorLength = 0.6, rightLength = 1.2) // 3.0 m
    val td = newTdController(workerDispatcher, initialCfg)
    val entered = AtomicReference<CountDownLatch>(CountDownLatch(1))
    val release = AtomicReference<CountDownLatch>(CountDownLatch(1))
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        entered.get().countDown()
        release.get().await(5, TimeUnit.SECONDS)
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("in", "Inside", 0.6)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("edge", "Edge", 2.5)).isValid)
      session.coordinator.startRecording()

      // 1. Trigger active analysis, then reset mid-flight.
      assertNotNull(td.stepSingle(2.0e-5))
      assertTrue(entered.get().await(5, TimeUnit.SECONDS))
      td.reset()
      release.get().countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE }

      val afterReset = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.PAUSED, afterReset.recorderState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, afterReset.processingStatus.analysisFreshness)
      assertEquals(0, afterReset.probes.first { it.id == "in" }.sampleCount)
      assertTrue(afterReset.probes.first { it.id == "in" }.analysisResult is AcousticProbeAnalysisResult.Empty)

      // 2. Resume, trigger active analysis, then shrink domain mid-flight so "edge" becomes OUT_OF_DOMAIN.
      entered.set(CountDownLatch(1))
      release.set(CountDownLatch(1))
      session.coordinator.resumeRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      assertTrue(entered.get().await(5, TimeUnit.SECONDS))

      val shrunkCfg = createConfig(
        leftLength = 0.8,
        interiorLength = 0.4,
        rightLength = 0.8,
        leftCells = 40,
        interiorCells = 20,
        rightCells = 40,
      ) // 2.0 m
      assertTrue(
        td.applyValidatedConfiguration(
          parameters = shrunkCfg.parameters,
          initialStateSelection = shrunkCfg.initialStateSelection,
          maxCourantNumber = shrunkCfg.maxCourantNumber,
          maxInternalSubsteps = shrunkCfg.maxInternalSubsteps,
        ).isValid,
      )
      release.get().countDown()
      awaitCondition { session.coordinator.uiState.value.processingStatus.workerState == LayeredTimeDomainProbeWorkerState.IDLE }

      val afterShrink = session.coordinator.uiState.value
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED, afterShrink.processingStatus.analysisFreshness)
      assertEquals(AcousticRecorderState.STOPPED, afterShrink.recorderState)
      assertEquals(
        LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN,
        afterShrink.probes.first { it.id == "edge" }.resolutionStatus,
      )
      assertEquals(0, afterShrink.probes.first { it.id == "in" }.sampleCount)

      // Expand back to 3.0 m -> "edge" rebounds as BOUND but stays disabled (isReboundDisabled = true).
      assertTrue(
        td.applyValidatedConfiguration(
          parameters = initialCfg.parameters,
          initialStateSelection = initialCfg.initialStateSelection,
          maxCourantNumber = initialCfg.maxCourantNumber,
          maxInternalSubsteps = initialCfg.maxInternalSubsteps,
        ).isValid,
      )
      val edgeRebound = session.coordinator.uiState.value.probes.first { it.id == "edge" }
      assertEquals(LayeredTimeDomainProbeResolutionStatus.BOUND, edgeRebound.resolutionStatus)
      assertFalse(edgeRebound.config.enabled)
      assertTrue(edgeRebound.isReboundDisabled)
    } finally {
      release.get().countDown()
      td.dispose()
      workerDispatcher.close()
      exec.shutdownNow()
    }
  }

  @Test
  fun acousticsScreen_collapsedByDefaultRecompositionAndOverloadResume_at320dp() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val probeDispatcher = StandardTestDispatcher()
    val td = newTdController(dispatcher)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = probeDispatcher,
      maxPendingEvents = 2,
    )
    td.attachProbeSession(session)

    val triggerRecompose = mutableStateOf(0)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          // Reading triggerRecompose forces recomposition without mutating physics or probe state.
          val _tick = triggerRecompose.value
          Box(modifier = Modifier.width(320.dp)) {
            AcousticsScreen(
              layeredTimeDomainController = td,
              initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
            )
          }
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      // 1. Collapsed by default; single subscription.
      composeTestRule.onNodeWithTag("layered_td_probe_panel_toggle").assertExists()
      composeTestRule.onNodeWithTag("probe_panel").assertDoesNotExist()
      assertEquals(1, td.activeSnapshotSubscriptionCount)

      // 2. Expand -> collapse -> re-expand + forced recompositions keep exactly 1 subscription & worker.
      clickTag("layered_td_probe_panel_toggle")
      composeTestRule.onNodeWithTag("probe_panel").assertExists()
      triggerRecompose.value += 1
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      clickTag("layered_td_probe_panel_toggle")
      composeTestRule.onNodeWithTag("probe_panel").assertDoesNotExist()
      triggerRecompose.value += 1
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      clickTag("layered_td_probe_panel_toggle")
      composeTestRule.onNodeWithTag("probe_panel").assertExists()
      assertEquals(1, td.activeSnapshotSubscriptionCount)
      assertEquals(0L, session.workerInvocationCount)

      // 3. Record 1 step -> CURRENT freshness badge shown, zero duplicate samples.
      clickTag("probe_record_start_button")
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      probeDispatcher.scheduler.advanceUntilIdle()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      assertEquals(1, session.coordinator.uiState.value.probes.single().sampleCount)
      composeTestRule.onNodeWithTag("probe_analysis_freshness")
        .assertTextContains("CURRENT", substring = true)

      // 4. Overload queue -> OVERLOADED banner visible, recording paused, explicit Resume recovers.
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertNotNull(td.stepSingle(2.0e-5)) // exceeds maxPendingEvents = 2 while probe worker hasn't drained
      advanceUntilIdle()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      assertTrue(session.coordinator.uiState.value.processingStatus.overloaded)
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      composeTestRule.onNodeWithTag("probe_overload_banner").assertExists()
      composeTestRule.onNodeWithTag("probe_record_resume_button").assertIsEnabled()

      // Drain overloaded queue, then explicitly resume via UI button and step once more.
      probeDispatcher.scheduler.advanceUntilIdle()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      clickTag("probe_record_resume_button")
      assertEquals(AcousticRecorderState.RECORDING, session.coordinator.recorderState)
      assertFalse(session.coordinator.uiState.value.processingStatus.overloaded)

      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      probeDispatcher.scheduler.advanceUntilIdle()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      assertEquals(
        LayeredTimeDomainProbeWorkerState.IDLE,
        session.coordinator.uiState.value.processingStatus.workerState,
      )
      assertEquals(
        LayeredTimeDomainProbeAnalysisFreshness.CURRENT,
        session.coordinator.uiState.value.processingStatus.analysisFreshness,
      )
      assertEquals(2, session.coordinator.uiState.value.probes.single().sampleCount)
      assertEquals(3L, session.coordinator.uiState.value.processingStatus.interruptedSampleCount)
      assertEquals(1, session.maxObservedConcurrentWorkers)

      // Check narrow-width 320.dp bounds and accessible description.
      val panelSize = composeTestRule.onNodeWithTag("probe_panel").fetchSemanticsNode().size
      assertTrue(panelSize.width > 0 && panelSize.height > 0)
      assertTrue(contentDescriptionOf("probe_analysis_freshness").contains("CURRENT"))
      assertTrue(contentDescriptionOf("probe_worker_state").contains("IDLE"))
    } finally {
      td.dispose()
    }
  }

  @Test
  fun exportWhileOverloaded_returnsAcceptedSamplesWithoutSyncAnalysisOrClearingOverload() = runTest {
    val controllerDispatcher = StandardTestDispatcher(testScheduler)
    val probeDispatcher = StandardTestDispatcher()
    val td = newTdController(controllerDispatcher)
    val executorCalls = AtomicInteger(0)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = probeDispatcher,
      maxPendingEvents = 1,
      analysisExecutor = { trace ->
        executorCalls.incrementAndGet()
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      val baselineAnalysisRuns = session.coordinator.uiState.value.processingStatus.analysisRunCount
      session.coordinator.startRecording()

      // First step enters queue (size 1); second step triggers OVERLOADED and pauses recording.
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()

      assertTrue(session.coordinator.uiState.value.processingStatus.overloaded)
      assertEquals(LayeredTimeDomainProbeWorkerState.OVERLOADED, session.coordinator.uiState.value.processingStatus.workerState)

      // Calling export/read while OVERLOADED must NOT bypass worker or clear overload.
      val trace = session.coordinator.getCachedTrace("p1")!!
      assertEquals(0, trace.sampleCount)
      assertEquals(1, session.coordinator.getCachedTraces().size)
      assertTrue(session.coordinator.getCachedAnalysis("p1") is AcousticProbeAnalysisResult.Empty)
      val psAfterExport = session.coordinator.uiState.value.processingStatus
      assertTrue(psAfterExport.overloaded)
      assertEquals(LayeredTimeDomainProbeWorkerState.OVERLOADED, psAfterExport.workerState)
      assertEquals(baselineAnalysisRuns, psAfterExport.analysisRunCount)
      assertEquals(0, executorCalls.get())

      // Repeated read reuses cached trace with zero extra exports.
      val exportsBefore = session.coordinator.totalExportCount
      assertEquals(0, session.coordinator.getCachedTrace("p1")!!.sampleCount)
      assertEquals(exportsBefore, session.coordinator.totalExportCount)

      // Drain queued event, explicitly resume, then step cleanly.
      probeDispatcher.scheduler.advanceUntilIdle()
      session.coordinator.resumeRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      probeDispatcher.scheduler.advanceUntilIdle()

      assertEquals(LayeredTimeDomainProbeWorkerState.IDLE, session.coordinator.uiState.value.processingStatus.workerState)
      assertEquals(LayeredTimeDomainProbeAnalysisFreshness.CURRENT, session.coordinator.uiState.value.processingStatus.analysisFreshness)
      assertEquals(1, session.coordinator.uiState.value.probes.single().sampleCount)
      assertEquals(1, executorCalls.get())
    } finally {
      td.dispose()
    }
  }

  @Test
  fun concurrentRetryAndEnqueueDuringWorkerPark_neverOverwritesActiveProcessingOrRetryState() {
    val exec = Executors.newSingleThreadExecutor()
    val workerDispatcher = exec.asCoroutineDispatcher()
    val td = newTdController(workerDispatcher)
    val shouldFail = AtomicBoolean(false)
    val executorCalls = AtomicInteger(0)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = workerDispatcher,
      analysisExecutor = { trace ->
        executorCalls.incrementAndGet()
        if (shouldFail.get()) {
          throw IllegalStateException("Injected retry race failure")
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      session.coordinator.startRecording()

      repeat(15) { cycle ->
        // Trigger worker failure so retryAnalysis becomes eligible.
        shouldFail.set(true)
        assertNotNull(td.stepSingle(2.0e-5))
        awaitCondition {
          val ps = session.coordinator.uiState.value.processingStatus
          ps.workerState == LayeredTimeDomainProbeWorkerState.FAILED && ps.canRetryAnalysis
        }

        // Flip to succeeding and trigger retry concurrently with pause/visibility notifications.
        shouldFail.set(false)
        assertTrue(session.coordinator.retryAnalysis())
        // Duplicate retry or pause/visibility loss while retrying must never disrupt active retry.
        assertFalse(session.coordinator.retryAnalysis())
        session.coordinator.pauseRecording()
        session.onVisibilityLost()

        awaitCondition {
          val ps = session.coordinator.uiState.value.processingStatus
          ps.workerState == LayeredTimeDomainProbeWorkerState.IDLE &&
            ps.analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT &&
            !ps.isRetryingAnalysis
        }
        assertNull(session.coordinator.uiState.value.processingStatus.workerErrorMessage)
        assertEquals(cycle + 1, session.coordinator.uiState.value.probes.single().sampleCount)
        assertEquals(1, session.maxObservedConcurrentWorkers)

        // Resume explicitly for next cycle.
        session.coordinator.resumeRecording()
      }
    } finally {
      td.dispose()
      workerDispatcher.close()
      exec.shutdownNow()
    }
  }

  @Test
  fun collapsedAcousticsScreenToggle_surfacesFailedAndOverloadedStatesWithAccessibility_at320dp() = runTest {
    val controllerDispatcher = StandardTestDispatcher(testScheduler)
    val probeDispatcher = StandardTestDispatcher()
    val td = newTdController(controllerDispatcher)
    val failAnalysis = AtomicBoolean(true)
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      workerDispatcher = probeDispatcher,
      maxPendingEvents = 1,
      analysisExecutor = { trace ->
        if (failAnalysis.get()) {
          throw IllegalStateException("Collapsed-state worker failure")
        }
        AcousticProbeAnalysis.analyze(trace)
      },
    )
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          Box(modifier = Modifier.width(320.dp)) {
            AcousticsScreen(
              layeredTimeDomainController = td,
              initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
            )
          }
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      // Starts collapsed; no active badge when STOPPED & IDLE.
      composeTestRule.onNodeWithTag("probe_panel").assertDoesNotExist()
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true).assertDoesNotExist()

      // 1. FAILED state while collapsed -> displays FAILED badge and announces retry guidance.
      session.coordinator.startRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      probeDispatcher.scheduler.advanceUntilIdle()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      assertEquals(LayeredTimeDomainProbeWorkerState.FAILED, session.coordinator.uiState.value.processingStatus.workerState)
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("FAILED")
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("worker failed"))
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("retry analysis"))
      val failedToggleSize = composeTestRule.onNodeWithTag("layered_td_probe_panel_toggle").fetchSemanticsNode().size
      assertTrue(failedToggleSize.width > 0 && failedToggleSize.height > 0)

      // Recover via explicit retry -> shows PAUSED (since recorder paused on failure).
      failAnalysis.set(false)
      assertTrue(session.coordinator.retryAnalysis())
      probeDispatcher.scheduler.advanceUntilIdle()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("PAUSED")

      // 2. OVERLOADED state while collapsed -> displays OVERLOADED badge and announces review/resume.
      session.coordinator.resumeRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      assertTrue(session.coordinator.uiState.value.processingStatus.overloaded)
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("OVERLOADED")
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("overloaded and paused"))
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("resume"))
      val overloadedToggleSize = composeTestRule.onNodeWithTag("layered_td_probe_panel_toggle").fetchSemanticsNode().size
      assertTrue(overloadedToggleSize.width > 0 && overloadedToggleSize.height > 0)

      // Clear overload by draining and resuming -> shows REC.
      probeDispatcher.scheduler.advanceUntilIdle()
      session.coordinator.resumeRecording()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("REC")
      composeTestRule.onNodeWithTag("probe_panel").assertDoesNotExist()
    } finally {
      td.dispose()
    }
  }
}
