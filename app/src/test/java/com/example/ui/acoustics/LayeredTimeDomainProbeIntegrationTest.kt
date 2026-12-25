package com.example.ui.acoustics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1200dp-xxhdpi")
class LayeredTimeDomainProbeIntegrationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private class TestLifecycleOwner : LifecycleOwner {
    val registry = LifecycleRegistry(this).apply {
      currentState = Lifecycle.State.RESUMED
    }
    override val lifecycle: Lifecycle get() = registry
  }

  private fun newTdController(dispatcher: CoroutineDispatcher): LayeredTimeDomainController =
    LayeredTimeDomainController(
      coroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
      computeDispatcher = dispatcher,
      mainDispatcher = dispatcher,
    )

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

  private fun clickTag(tag: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
  }

  private fun replaceTextTag(tag: String, text: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.SetText) { setText ->
      setText(AnnotatedString(text))
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
  }

  private fun contentDescriptionOf(tag: String, useUnmergedTree: Boolean = false): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = useUnmergedTree)
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString(" ")

  @Test
  fun viewModelOwnership_maintainsSingleCoordinatorSingleSubscriptionAndClosesOnClear() {
    val store = ViewModelStore()
    val vm = ViewModelProvider(
      store,
      ViewModelProvider.NewInstanceFactory(),
    )[LayeredTimeDomainViewModel::class.java]

    val vmAgain = ViewModelProvider(
      store,
      ViewModelProvider.NewInstanceFactory(),
    )[LayeredTimeDomainViewModel::class.java]

    assertSame(vm, vmAgain)
    assertSame(vm.probeSession, vm.controller.attachedProbeSession)
    assertSame(vm.probeCoordinator, vmAgain.probeCoordinator)
    assertEquals(1, vm.controller.activeSnapshotSubscriptionCount)
    assertEquals(
      vm.controller.uiState.value.configuration.parameters.totalComputationalLengthMeters,
      vm.probeCoordinator.uiState.value.domainLengthMeters,
      0.0,
    )
    assertEquals(AcousticRecorderState.STOPPED, vm.probeCoordinator.recorderState)
    assertFalse(vm.probeSession.isDisposed)
    // Initial SUBSCRIPTION_REPLAY verified geometry without inventing samples.
    assertEquals(1L, vm.probeSession.receivedEventCount)
    assertEquals(0L, vm.probeSession.ignoredEventCount)
    assertEquals(1L, vm.probeSession.lastProcessedSequenceNumber)
    assertEquals(1L, vm.probeSession.lastProcessedGenerationNumber)

    // Clearing the ViewModel closes the snapshot subscription deterministically.
    store.clear()
    assertTrue(vm.probeSession.isDisposed)
    assertEquals(0, vm.controller.activeSnapshotSubscriptionCount)
  }

  @Test
  fun recompositionAndReplay_doNotAddObserversOrDuplicateSamples() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    val session = LayeredTimeDomainProbeSession(td)
    val recomposeTick = mutableIntStateOf(0)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic 1", 0.6)).isValid)
      assertEquals(1, td.activeSnapshotSubscriptionCount)
      assertEquals(0, session.coordinator.getCachedTrace("p1")!!.sampleCount)

      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        val tick = recomposeTick.intValue
        FieldLabTheme {
          AcousticsScreen(
            layeredTimeDomainController = td,
            layeredTimeDomainProbeSession = session,
            initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
            modifier = if (tick >= 0) Modifier else Modifier,
          )
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      // Force multiple recompositions and verify observer count stays strictly 1.
      repeat(5) {
        recomposeTick.intValue += 1
        Snapshot.sendApplyNotifications()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()
      }
      assertEquals(1, td.activeSnapshotSubscriptionCount)

      // Inject duplicate SUBSCRIPTION_REPLAY, duplicate sequence, and stale generation events.
      val initialCfg = td.uiState.value.configuration
      val initialSnap = td.latestSnapshot
      session.coordinator.startRecording()

      val beforeIgnored = session.ignoredEventCount
      val beforeReceived = session.receivedEventCount
      session.handleSnapshotEvent(
        LayeredTimeDomainSnapshotEvent(
          sequenceNumber = session.lastProcessedSequenceNumber,
          generation = session.lastProcessedGenerationNumber,
          configuration = initialCfg,
          snapshot = initialSnap,
          reason = LayeredTimeDomainPublicationReason.SUBSCRIPTION_REPLAY,
        ),
      )
      session.handleSnapshotEvent(
        LayeredTimeDomainSnapshotEvent(
          sequenceNumber = session.lastProcessedSequenceNumber - 1L,
          generation = session.lastProcessedGenerationNumber,
          configuration = initialCfg,
          snapshot = initialSnap,
          reason = LayeredTimeDomainPublicationReason.FRAME_DRAIN,
        ),
      )
      assertEquals(beforeIgnored + 2L, session.ignoredEventCount)
      assertEquals(beforeReceived, session.receivedEventCount)
      assertEquals(0, session.coordinator.getCachedTrace("p1")!!.sampleCount)

      // Real controller reset increments generation and advances sequence cleanly.
      val genAfterReset = td.currentGeneration + 1L
      td.reset()
      assertEquals(genAfterReset, session.lastProcessedGenerationNumber)

      // Fresh INITIAL event verifies geometry without inventing a measurement sample.
      val seqAfterReset = session.lastProcessedSequenceNumber
      session.handleSnapshotEvent(
        LayeredTimeDomainSnapshotEvent(
          sequenceNumber = seqAfterReset + 1L,
          generation = genAfterReset,
          configuration = td.uiState.value.configuration,
          snapshot = td.latestSnapshot,
          reason = LayeredTimeDomainPublicationReason.INITIAL,
        ),
      )
      assertEquals(0, session.coordinator.getCachedTrace("p1")!!.sampleCount)

      // Stale generation event (higher seq, lower gen) is rejected safely.
      val ignoredBeforeStale = session.ignoredEventCount
      session.handleSnapshotEvent(
        LayeredTimeDomainSnapshotEvent(
          sequenceNumber = session.lastProcessedSequenceNumber + 10L,
          generation = genAfterReset - 1L,
          configuration = initialCfg,
          snapshot = initialSnap,
          reason = LayeredTimeDomainPublicationReason.SINGLE_STEP,
        ),
      )
      assertEquals(ignoredBeforeStale + 1L, session.ignoredEventCount)
      assertEquals(0, session.coordinator.getCachedTrace("p1")!!.sampleCount)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun recordingFlow_frameDrainSingleStepPauseResumeResetAndRejectedSnapshots() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    val session = LayeredTimeDomainProbeSession(td)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("src", "Source", 0.6)).isValid)
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)

      // Stepping while STOPPED records zero samples.
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(0, session.coordinator.getCachedTrace("src")!!.sampleCount)

      // Start recording and advance via FRAME_DRAIN.
      session.coordinator.startRecording()
      assertEquals(AcousticRecorderState.RECORDING, session.coordinator.recorderState)
      assertTrue(td.resume())
      assertNotNull(td.advanceByWallDelta(0.01))
      advanceUntilIdle()
      val afterFrameDrain = session.coordinator.getCachedTrace("src")!!
      assertEquals(1, afterFrameDrain.sampleCount)
      assertEquals(td.latestSnapshot.timeSeconds, afterFrameDrain.timeAt(0), 0.0)

      // Pause physics so single-step runs; SINGLE_STEP while RECORDING captures exact stepped sample.
      td.pause()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      val afterSingleStep = session.coordinator.getCachedTrace("src")!!
      assertEquals(2, afterSingleStep.sampleCount)
      assertEquals(td.latestSnapshot.timeSeconds, afterSingleStep.timeAt(1), 0.0)

      // Pausing recording stops new samples while physics continues running freely.
      session.coordinator.pauseRecording()
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      val stepsBefore = td.uiState.value.stepCount
      assertTrue(td.resume())
      assertNotNull(td.advanceByWallDelta(0.01))
      advanceUntilIdle()
      assertTrue(td.uiState.value.stepCount > stepsBefore)
      assertEquals(LayeredTimeDomainPlaybackState.RUNNING, td.uiState.value.playbackState)
      assertEquals(2, session.coordinator.getCachedTrace("src")!!.sampleCount)

      // Explicit resume required to capture again.
      session.coordinator.resumeRecording()
      assertNotNull(td.advanceByWallDelta(0.01))
      advanceUntilIdle()
      assertEquals(3, session.coordinator.getCachedTrace("src")!!.sampleCount)

      // Rejected snapshot (stale timestamp injected directly) never corrupts trace.
      val staleSnap = td.latestSnapshot
      val rejected = session.coordinator.recordSnapshot(staleSnap)
      assertEquals(AcousticRecordStatus.REJECTED_STALE_TIMESTAMP, rejected.status)
      assertEquals(3, session.coordinator.getCachedTrace("src")!!.sampleCount)
      assertEquals(staleSnap.timeSeconds, session.coordinator.uiState.value.telemetry.lastRecordedTimeSeconds!!, 0.0)

      // Rejected physics step emits no event and preserves trace.
      td.pause()
      val seqBeforeBadStep = session.lastProcessedSequenceNumber
      assertNull(td.stepSingle(-1.0))
      assertNotNull(td.stepSingle(10.0)) // exceeds CFL limit
      advanceUntilIdle()
      assertEquals(seqBeforeBadStep, session.lastProcessedSequenceNumber)
      assertEquals(3, session.coordinator.getCachedTrace("src")!!.sampleCount)

      // Simulation reset clears previous samples & watermarks, preserves probe, and never auto-resumes.
      session.coordinator.resumeRecording()
      assertEquals(AcousticRecorderState.RECORDING, session.coordinator.recorderState)
      val geomGenBeforeReset = session.coordinator.uiState.value.geometryGeneration
      td.reset()
      val afterReset = session.coordinator.uiState.value
      assertEquals(AcousticRecorderState.PAUSED, afterReset.recorderState)
      assertEquals(geomGenBeforeReset, afterReset.geometryGeneration)
      assertEquals(1, afterReset.probes.size)
      assertEquals(0, afterReset.probes[0].sampleCount)
      assertNull(afterReset.telemetry.lastRecordedTimeSeconds)
      assertNull(afterReset.telemetry.lastRecordedStepCount)

      // After reset, advancing simulation without explicit Resume records 0 samples.
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(0, session.coordinator.getCachedTrace("src")!!.sampleCount)

      // Explicit Resume records fresh post-reset sample cleanly.
      session.coordinator.resumeRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(1, session.coordinator.getCachedTrace("src")!!.sampleCount)
      assertEquals(td.latestSnapshot.timeSeconds, session.coordinator.getCachedTrace("src")!!.timeAt(0), 0.0)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun geometryReplacement_materialBoundaryLengthInvalidApplyAndRecoveryWorkDistinctlyFromReset() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    val session = LayeredTimeDomainProbeSession(td)
    try {
      val physicsConfigBeforeProbes = td.uiState.value.configuration
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("keep", "Keep", 0.5, enabled = true)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("off", "Muted", 0.9, enabled = false)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("far", "Far", 2.5, enabled = true)).isValid)
      // Probe edits never mutate the physics configuration.
      assertEquals(physicsConfigBeforeProbes, td.uiState.value.configuration)

      session.coordinator.startRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(1, session.coordinator.getCachedTrace("keep")!!.sampleCount)

      // 1. Invalid configuration must preserve existing geometry, generation, and traces.
      val geomGen1 = session.coordinator.uiState.value.geometryGeneration
      val invalid = td.applyValidatedConfiguration(
        parameters = td.uiState.value.configuration.parameters,
        initialStateSelection = LayeredTimeDomainInitialStateSelection.StandingWaveMode(
          modeNumber = 1,
          strainAmplitude = 5.0e-5,
        ),
      )
      assertTrue(invalid.isInvalid)
      assertEquals(geomGen1, session.coordinator.uiState.value.geometryGeneration)
      assertEquals(1, session.coordinator.getCachedTrace("keep")!!.sampleCount)
      assertEquals(AcousticRecorderState.RECORDING, session.coordinator.recorderState)

      // 2. Material change (same total duct length) rebuilds recorder to STOPPED with empty traces.
      val materialConfig = createCustomConfig(
        interiorDensity = 7.2,
        interiorSpeed = 620.0,
        relaxationStrength = 0.35,
      )
      assertTrue(td.applyConfiguration(materialConfig))
      assertEquals(geomGen1 + 1L, session.coordinator.uiState.value.geometryGeneration)
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
      assertEquals(0, session.coordinator.getCachedTrace("keep")!!.sampleCount)
      assertTrue(session.coordinator.uiState.value.probes.first { it.id == "keep" }.config.enabled)
      assertFalse(session.coordinator.uiState.value.probes.first { it.id == "off" }.config.enabled)

      // 3. Boundary-condition change (same length) rebuilds recorder cleanly.
      val geomGen2 = session.coordinator.uiState.value.geometryGeneration
      session.coordinator.startRecording()
      val bcConfig = createCustomConfig(
        interiorDensity = 7.2,
        interiorSpeed = 620.0,
        relaxationStrength = 0.35,
        boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
      )
      assertTrue(td.applyConfiguration(bcConfig))
      assertEquals(geomGen2 + 1L, session.coordinator.uiState.value.geometryGeneration)
      assertEquals(AcousticRecorderState.STOPPED, session.coordinator.recorderState)
      assertEquals(0, session.coordinator.getCachedTrace("keep")!!.sampleCount)

      // 4. Shrinking duct length marks out-of-domain probe unresolved/disabled and keeps valid probes.
      val geomGen3 = session.coordinator.uiState.value.geometryGeneration
      val shrunkConfig = createCustomConfig(
        leftLength = 0.8,
        interiorLength = 0.4,
        rightLength = 0.8,
        leftCells = 40,
        interiorCells = 20,
        rightCells = 40,
      )
      assertTrue(td.applyConfiguration(shrunkConfig))
      val shrunkState = session.coordinator.uiState.value
      assertEquals(geomGen3 + 1L, shrunkState.geometryGeneration)
      assertEquals(2.0, shrunkState.domainLengthMeters, 0.0)
      assertEquals(AcousticRecorderState.STOPPED, shrunkState.recorderState)
      assertTrue(shrunkState.hasUnresolvedProbes)

      val farProbe = shrunkState.probes.first { it.id == "far" }
      assertEquals(LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN, farProbe.resolutionStatus)
      assertFalse(farProbe.config.enabled)
      assertEquals(2.5, farProbe.positionMeters, 0.0)
      assertNull(farProbe.location)

      // Valid probes survived verbatim.
      assertEquals(LayeredTimeDomainProbeResolutionStatus.BOUND, shrunkState.probes.first { it.id == "keep" }.resolutionStatus)
      assertTrue(shrunkState.probes.first { it.id == "keep" }.config.enabled)
      assertFalse(shrunkState.probes.first { it.id == "off" }.config.enabled)

      // Repositioning unresolved probe back inside [0, 2.0] recovers it as BOUND.
      assertTrue(session.coordinator.moveProbe("far", 1.5).isValid)
      val recovered = session.coordinator.uiState.value.probes.first { it.id == "far" }
      assertEquals(LayeredTimeDomainProbeResolutionStatus.BOUND, recovered.resolutionStatus)
      assertNotNull(recovered.location)
      assertFalse(session.coordinator.uiState.value.hasUnresolvedProbes)

      // 5. Initial-state-only CONFIGURATION_APPLIED clears samples without bumping geometryGeneration or auto-resuming.
      val geomGen4 = session.coordinator.uiState.value.geometryGeneration
      session.coordinator.startRecording()
      assertNotNull(td.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(1, session.coordinator.getCachedTrace("keep")!!.sampleCount)
      val newPulseOnlyConfig = createCustomConfig(
        leftLength = 0.8,
        interiorLength = 0.4,
        rightLength = 0.8,
        leftCells = 40,
        interiorCells = 20,
        rightCells = 40,
        pulseAmplitudePa = 30.0,
      )
      assertTrue(td.applyConfiguration(newPulseOnlyConfig))
      assertEquals(geomGen4, session.coordinator.uiState.value.geometryGeneration)
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      assertEquals(0, session.coordinator.getCachedTrace("keep")!!.sampleCount)
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun panelCollapseExpand_overlayUpdatesAndUnresolvedOmissionWorkEndToEnd() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    val session = LayeredTimeDomainProbeSession(td)
    val expectedCoordinator = session.coordinator
    try {
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          AcousticsScreen(
            layeredTimeDomainController = td,
            layeredTimeDomainProbeSession = session,
            initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
          )
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      // Default state: probe panel collapsed, zero overlay legend when empty.
      composeTestRule.onNodeWithTag("layered_td_probe_panel_toggle").assertExists()
      composeTestRule.onNodeWithTag("probe_panel").assertDoesNotExist()
      composeTestRule.onNodeWithTag("layered_td_probe_overlay_legend").assertDoesNotExist()

      // Expand panel -> uses exact same coordinator instance.
      clickTag("layered_td_probe_panel_toggle")
      composeTestRule.onNodeWithTag("probe_panel").assertExists()
      assertSame(expectedCoordinator, session.coordinator)

      // Add probe via UI panel -> duct overlay immediately updates with reference buffer metadata.
      clickTag("probe_add_toggle")
      replaceTextTag("probe_add_id_field", "micA")
      replaceTextTag("probe_add_label_field", "Intake")
      replaceTextTag("probe_add_position_field", "0.6")
      clickTag("probe_add_confirm_button")

      composeTestRule.onNodeWithTag("layered_td_probe_overlay_legend").assertExists()
      assertTrue(contentDescriptionOf("layered_td_duct_canvas").contains("1 probe marker(s) overlaid on duct"))
      val addedDesc = contentDescriptionOf("layered_td_probe_marker_micA")
      assertTrue(addedDesc.contains("0.600 m"))
      assertTrue(addedDesc.contains("reference buffer"))
      assertTrue(addedDesc.contains("enabled"))

      // Collapse and re-expand -> probe configuration & selection survive intact.
      clickTag("layered_td_probe_panel_toggle")
      composeTestRule.onNodeWithTag("probe_panel").assertDoesNotExist()
      assertEquals("micA", session.coordinator.uiState.value.selectedProbeId)
      clickTag("layered_td_probe_panel_toggle")
      composeTestRule.onNodeWithTag("probe_item_micA").assertExists()
      assertSame(expectedCoordinator, session.coordinator)

      // Move probe to exact interface (x = 1.2 m) -> overlay reflects new position & interface metadata.
      clickTag("probe_edit_micA")
      replaceTextTag("probe_edit_position_field", "1.2")
      clickTag("probe_edit_save_button")
      val movedDesc = contentDescriptionOf("layered_td_probe_marker_micA")
      assertTrue(movedDesc.contains("1.200 m"))
      assertTrue(movedDesc.contains("exact material interface 0"))

      // Disable probe -> overlay marker updates to disabled distinction.
      clickTag("probe_toggle_micA")
      assertTrue(contentDescriptionOf("layered_td_probe_marker_micA").contains("disabled"))

      // Add far probe and shrink domain -> unresolved probe omitted from duct plot, visible in panel & legend.
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("farB", "Far End", 2.7)).isValid)
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      assertTrue(contentDescriptionOf("layered_td_duct_canvas").contains("2 probe marker(s) overlaid on duct"))

      val shrunk = createCustomConfig(
        leftLength = 0.8,
        interiorLength = 0.4,
        rightLength = 0.8,
        leftCells = 40,
        interiorCells = 20,
        rightCells = 40,
      )
      assertTrue(td.applyConfiguration(shrunk))
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      val ductAfterShrink = contentDescriptionOf("layered_td_duct_canvas")
      assertTrue("Only 1 valid marker may plot: $ductAfterShrink", ductAfterShrink.contains("1 probe marker(s) overlaid on duct"))
      assertTrue("Unresolved probe must be omitted: $ductAfterShrink", ductAfterShrink.contains("1 unresolved or out-of-domain probe(s) omitted"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_farB").contains("OUT_OF_DOMAIN"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_farB").contains("not plotted on duct"))
      composeTestRule.onNodeWithTag("probe_status_farB", useUnmergedTree = true)
        .assertContentDescriptionContains("OUT_OF_DOMAIN", substring = true)

      // Display gain change does not alter marker coordinate projection.
      val gainLowProj = projectProbeMarkerX(
        session.coordinator.uiState.value.probes.first { it.id == "micA" }.toProbeMarker(),
        td.uiState.value.parameters.totalComputationalLengthMeters,
        28f,
        300f,
      )
      assertTrue(td.setDisplayGain(4.0).isValid)
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      val gainHighProj = projectProbeMarkerX(
        session.coordinator.uiState.value.probes.first { it.id == "micA" }.toProbeMarker(),
        td.uiState.value.parameters.totalComputationalLengthMeters,
        28f,
        300f,
      )
      assertEquals(gainLowProj, gainHighProj)

      // Remove both probes -> overlay legend disappears cleanly.
      clickTag("probe_remove_micA")
      clickTag("probe_remove_confirm_micA")
      assertTrue(session.coordinator.removeProbe("farB"))
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("layered_td_probe_overlay_legend").assertDoesNotExist()
      composeTestRule.onNodeWithTag("probe_empty_state").assertExists()
    } finally {
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun tabSwitchingLifecycle_pausesRecordingNeverAutoResumesAndPreservesOtherTabs() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val uniform = AcousticController()
    val layered = LayeredAcousticController()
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
                controller = uniform,
                layeredController = layered,
                layeredTimeDomainController = td,
                layeredTimeDomainProbeSession = session,
              )
            }
          }
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      // Default tab remains UNIFORM_MEDIUM with zero probe panel or overlay.
      composeTestRule.onNodeWithTag("acoustics_exp_uniform_tab").assertIsSelected()
      composeTestRule.onNodeWithTag("layered_td_probe_panel_toggle").assertDoesNotExist()
      composeTestRule.onNodeWithTag("probe_panel").assertDoesNotExist()
      composeTestRule.onNodeWithTag("layered_td_probe_overlay_legend").assertDoesNotExist()

      // Layered Media (frequency-domain) tab remains unaffected.
      clickTag("acoustics_exp_layered_tab")
      composeTestRule.onNodeWithTag("layered_acoustics_content").assertIsDisplayed()
      composeTestRule.onNodeWithTag("layered_td_probe_panel_toggle").assertDoesNotExist()
      composeTestRule.onNodeWithTag("probe_panel").assertDoesNotExist()

      // Enter Time-Domain tab: exclusive active loop & single subscription.
      clickTag("acoustics_exp_layered_td_tab")
      assertTrue(td.uiState.value.isFrameLoopActive)
      assertFalse(uniform.uiState.value.isFrameLoopActive)
      assertFalse(layered.uiState.value.isFrameLoopActive)
      assertEquals(1, td.activeSnapshotSubscriptionCount)

      // Start recording, then switch away -> pauses recording cleanly.
      session.coordinator.startRecording()
      assertEquals(AcousticRecorderState.RECORDING, session.coordinator.recorderState)
      clickTag("acoustics_exp_uniform_tab")
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      assertFalse(td.uiState.value.isFrameLoopActive)

      // Return to Time-Domain tab -> must NOT auto-resume recording.
      clickTag("acoustics_exp_layered_td_tab")
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      assertTrue(td.uiState.value.isFrameLoopActive)

      // Rapid tab switches keep single subscription and paused state.
      repeat(3) {
        clickTag("acoustics_exp_layered_tab")
        clickTag("acoustics_exp_layered_td_tab")
      }
      assertEquals(1, td.activeSnapshotSubscriptionCount)
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)

      // ON_PAUSE pauses active recording without auto-resume.
      session.coordinator.resumeRecording()
      assertEquals(AcousticRecorderState.RECORDING, session.coordinator.recorderState)
      composeTestRule.runOnUiThread {
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE) // idempotent repeat
      }
      composeTestRule.waitForIdle()
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)

      // ON_STOP pauses active recording without auto-resume on ON_START/ON_RESUME.
      session.coordinator.resumeRecording()
      assertEquals(AcousticRecorderState.RECORDING, session.coordinator.recorderState)
      composeTestRule.runOnUiThread {
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) // idempotent repeat
      }
      composeTestRule.waitForIdle()
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      composeTestRule.runOnUiThread {
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
      }
      composeTestRule.waitForIdle()
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)

      // Removing screen pauses recording; disposing session closes observer cleanly.
      session.coordinator.resumeRecording()
      showScreen.value = false
      Snapshot.sendApplyNotifications()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)
      assertFalse(td.uiState.value.isFrameLoopActive)

      session.dispose()
      session.dispose() // idempotent
      assertEquals(0, td.activeSnapshotSubscriptionCount)
    } finally {
      layered.dispose()
      session.dispose()
      td.dispose()
    }
  }

  @Test
  fun fallbackOwnedSession_closesObserverWhenScreenDisposes() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    val showScreen = mutableStateOf(true)
    try {
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          if (showScreen.value) {
            AcousticsScreen(
              layeredTimeDomainController = td,
              initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
            )
          }
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      assertEquals(1, td.activeSnapshotSubscriptionCount)

      showScreen.value = false
      Snapshot.sendApplyNotifications()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      assertEquals(0, td.activeSnapshotSubscriptionCount)
    } finally {
      td.dispose()
    }
  }

  @Test
  fun editorDraftPlaybackControlsAnd320dpLayout_remainIntactWithProbePanel() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    val session = LayeredTimeDomainProbeSession(td)
    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p1", "Mic", 0.6)).isValid)
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          Box(modifier = Modifier.width(320.dp)) {
            AcousticsScreen(
              layeredTimeDomainController = td,
              layeredTimeDomainProbeSession = session,
              initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
            )
          }
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      // Edit draft density in region editor.
      clickTag("layered_td_editor_toggle")
      clickTag("layered_td_editor_region_interior_0")
      replaceTextTag("layered_td_editor_field_density", "6.25")
      composeTestRule.onNodeWithTag("layered_td_editor_status").assertTextContains("UNSAVED")

      // Expanding probe panel and adding/recording a probe must NOT reset the region editor draft.
      clickTag("layered_td_probe_panel_toggle")
      composeTestRule.onNodeWithTag("probe_panel").assertExists()
      session.coordinator.startRecording()
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p2", "Slab", 1.5)).isValid)
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("layered_td_editor_field_density").assertTextContains("6.25")
      composeTestRule.onNodeWithTag("layered_td_editor_apply_button").assertIsEnabled()

      // Existing playback controls continue working alongside active recording.
      clickTag("layered_td_step_button")
      advanceUntilIdle()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      assertEquals(1L, td.uiState.value.stepCount)
      assertEquals(1, session.coordinator.getCachedTrace("p1")!!.sampleCount)
      assertEquals(1, session.coordinator.getCachedTrace("p2")!!.sampleCount)

      clickTag("layered_td_reset_button")
      assertEquals(0L, td.uiState.value.stepCount)
      assertEquals(0, session.coordinator.getCachedTrace("p1")!!.sampleCount)
      assertEquals(AcousticRecorderState.PAUSED, session.coordinator.recorderState)

      // Positive layout dimensions at 320dp width.
      listOf(
        "layered_td_probe_panel_toggle",
        "probe_panel",
        "layered_td_duct_canvas",
        "layered_td_probe_overlay_legend",
      ).forEach { tag ->
        val size = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().size
        assertTrue("$tag width must be > 0 at 320dp", size.width > 0)
        assertTrue("$tag height must be > 0 at 320dp", size.height > 0)
      }
      composeTestRule.onNodeWithText("READY • step 0", substring = true).assertExists()
    } finally {
      session.dispose()
      td.dispose()
    }
  }
}
