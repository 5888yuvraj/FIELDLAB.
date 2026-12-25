package com.example.ui.acoustics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1200dp-xxhdpi")
class LayeredTimeDomainProbeMinIntervalUiTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun createConfig(
    leftLength: Double = 1.2,
    interiorLength: Double = 0.6,
    rightLength: Double = 1.2,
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
      leftBufferCellCount = 60,
      interiorLayerCellCounts = listOf(30),
      rightBufferCellCount = 60,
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

  private fun clickTag(tag: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.waitForIdle()
  }

  private fun replaceTextTag(tag: String, text: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.SetText) { setText ->
      setText(AnnotatedString(text))
    }
    composeTestRule.waitForIdle()
  }

  private fun contentDescriptionOf(tag: String): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = false)
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString(" ")

  private fun stateDescriptionOf(tag: String): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = false)
      .fetchSemanticsNode()
      .config[SemanticsProperties.StateDescription]

  @Test
  fun defaultInterval_displaysZeroSecondsEverySnapshotAndFitsAt320dp() {
    val config = createConfig()
    val coordinator = LayeredTimeDomainProbeCoordinator(
      initialParameters = config.parameters,
      initialProbes = listOf(AcousticProbeConfig("p1", "Mic", 0.6)),
    )

    composeTestRule.setContent {
      FieldLabTheme {
        Box(modifier = Modifier.width(320.dp)) {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            LayeredTimeDomainProbePanel(coordinator = coordinator)
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    assertEquals(
      LayeredTimeDomainProbeDefaults.DEFAULT_MIN_SAMPLE_INTERVAL_SECONDS,
      coordinator.uiState.value.telemetry.minSampleIntervalSeconds,
      0.0,
    )
    composeTestRule.onNodeWithTag("probe_min_interval_control").assertExists()
    composeTestRule.onNodeWithTag("probe_min_interval_value").assertTextContains("0 s (every snapshot)")
    assertTrue(contentDescriptionOf("probe_min_interval_value").contains("0 s (every snapshot)"))
    composeTestRule.onNodeWithTag("probe_min_interval_field").assertTextContains("0", substring = true)
    composeTestRule.onNodeWithTag("probe_min_interval_apply_button").assertIsEnabled()
    composeTestRule.onNodeWithTag("probe_min_interval_zero_button").assertIsNotEnabled()
    assertEquals("Active", stateDescriptionOf("probe_min_interval_zero_button"))

    // Untouched default still records every consecutive snapshot.
    val snaps = generateSnapshots(config, 3)
    coordinator.startRecording()
    for (s in snaps) {
      assertTrue(coordinator.recordSnapshot(s).recorded)
    }
    assertEquals(3, coordinator.uiState.value.probes.single().sampleCount)

    listOf(
      "probe_min_interval_control",
      "probe_min_interval_field",
      "probe_min_interval_apply_button",
      "probe_min_interval_zero_button",
    ).forEach { tag ->
      val size = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().size
      assertTrue("$tag width must be > 0 at 320dp", size.width > 0)
      assertTrue("$tag height must be > 0 at 320dp", size.height > 0)
    }
  }

  @Test
  fun validIntervalUpdate_supportsScientificAndDecimalWithoutClearingSamplesOrAutoResuming() {
    val config = createConfig()
    val coordinator = LayeredTimeDomainProbeCoordinator(
      initialParameters = config.parameters,
      initialProbes = listOf(AcousticProbeConfig("p1", "Mic", 0.6)),
    )
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainProbePanel(coordinator = coordinator)
        }
      }
    }
    composeTestRule.waitForIdle()

    // 1. Update while STOPPED using scientific notation -> must NOT auto-start.
    replaceTextTag("probe_min_interval_field", "2e-5")
    clickTag("probe_min_interval_apply_button")

    assertEquals(2.0e-5, coordinator.uiState.value.telemetry.minSampleIntervalSeconds, 0.0)
    assertEquals(AcousticRecorderState.STOPPED, coordinator.recorderState)
    composeTestRule.onNodeWithTag("probe_min_interval_value").assertTextContains("0.00002 s")
    composeTestRule.onNodeWithTag("probe_min_interval_zero_button").assertIsEnabled()
    assertEquals("Available", stateDescriptionOf("probe_min_interval_zero_button"))
    composeTestRule.onNodeWithTag("probe_min_interval_error").assertDoesNotExist()

    // 2. Record 2 samples, pause, then update interval -> must preserve samples and stay PAUSED.
    val snaps = generateSnapshots(config, 2)
    coordinator.startRecording()
    assertTrue(coordinator.recordSnapshot(snaps[0]).recorded)
    assertTrue(coordinator.recordSnapshot(snaps[1]).recorded)
    coordinator.pauseRecording()
    composeTestRule.waitForIdle()

    replaceTextTag("probe_min_interval_field", "0.005")
    clickTag("probe_min_interval_apply_button")

    assertEquals(0.005, coordinator.uiState.value.telemetry.minSampleIntervalSeconds, 0.0)
    assertEquals(AcousticRecorderState.PAUSED, coordinator.recorderState)
    assertEquals(2, coordinator.uiState.value.probes.single().sampleCount)
    composeTestRule.onNodeWithTag("probe_min_interval_value").assertTextContains("0.005 s")

    // 3. "Every (0 s)" restores default 0.0 without clearing samples or resuming.
    clickTag("probe_min_interval_zero_button")
    assertEquals(0.0, coordinator.uiState.value.telemetry.minSampleIntervalSeconds, 0.0)
    assertEquals(AcousticRecorderState.PAUSED, coordinator.recorderState)
    assertEquals(2, coordinator.uiState.value.probes.single().sampleCount)
    composeTestRule.onNodeWithTag("probe_min_interval_value").assertTextContains("0 s (every snapshot)")
    composeTestRule.onNodeWithTag("probe_min_interval_zero_button").assertIsNotEnabled()
  }

  @Test
  fun invalidInputs_areRejectedWithoutMutatingAuthoritativeValue() {
    val config = createConfig()
    val coordinator = LayeredTimeDomainProbeCoordinator(
      initialParameters = config.parameters,
      initialMinSampleIntervalSeconds = 1.0e-4,
      initialProbes = listOf(AcousticProbeConfig("p1", "Mic", 0.6)),
    )
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainProbePanel(coordinator = coordinator)
        }
      }
    }
    composeTestRule.waitForIdle()

    val invalidValues = listOf("", "   ", "abc", "-0.1", "-1e-5", "NaN", "Infinity", "-Infinity")
    for (bad in invalidValues) {
      replaceTextTag("probe_min_interval_field", bad)
      clickTag("probe_min_interval_apply_button")
      assertEquals(
        "Invalid value '$bad' must not alter authoritative interval",
        1.0e-4,
        coordinator.uiState.value.telemetry.minSampleIntervalSeconds,
        0.0,
      )
      composeTestRule.onNodeWithTag("probe_min_interval_error").assertExists()
    }

    // Negative zero normalizes cleanly to 0.0 without error.
    replaceTextTag("probe_min_interval_field", "-0.0")
    clickTag("probe_min_interval_apply_button")
    assertEquals(0.0, coordinator.uiState.value.telemetry.minSampleIntervalSeconds, 0.0)
    assertEquals(0.0, (1.0 / coordinator.uiState.value.telemetry.minSampleIntervalSeconds).let { if (it.isInfinite() && it > 0) 0.0 else -1.0 }, 0.0)
    composeTestRule.onNodeWithTag("probe_min_interval_error").assertDoesNotExist()
  }

  @Test
  fun effectiveInterval_isRespectedBySnapshotAdmissionThroughSessionPipeline() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val td = newTdController(dispatcher, config)
    val session = LayeredTimeDomainProbeSession(controller = td, workerDispatcher = dispatcher)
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

      // Set Min Δt = 4.0e-5 s via panel UI while snapshots step by 2.0e-5 s.
      replaceTextTag("probe_min_interval_field", "4e-5")
      clickTag("probe_min_interval_apply_button")
      assertEquals(4.0e-5, session.coordinator.uiState.value.telemetry.minSampleIntervalSeconds, 0.0)

      val snaps = generateSnapshots(config, 4) // t = 2e-5, 4e-5, 6e-5, 8e-5
      session.coordinator.startRecording()
      for (snap in snaps) {
        session.handleSnapshotEvent(
          syntheticEvent(session.lastProcessedSequenceNumber + 1L, td.currentGeneration, config, snap),
        )
      }
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      // Admitted: t=2e-5 (first) and t=6e-5 (dt=4e-5); Skipped: t=4e-5 and t=8e-5.
      val ps = session.coordinator.uiState.value.processingStatus
      assertEquals(2, session.coordinator.uiState.value.probes.single().sampleCount)
      assertEquals(2L, ps.recordedSampleEventCount)
      assertEquals(2L, ps.skippedSampleEventCount)
      assertEquals(4L, ps.processedSampleEventCount)
    } finally {
      td.dispose()
    }
  }

  @Test
  fun uiRemainsSynchronizedAcrossExternalUpdateResetGeometryReplacementAndShutdown() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val config = createConfig()
    val expanded = createConfig(leftLength = 1.6, interiorLength = 0.6, rightLength = 1.2)
    val td = newTdController(dispatcher, config)
    val session = LayeredTimeDomainProbeSession(controller = td, workerDispatcher = dispatcher)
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

      // Enter an invalid local draft, then trigger an authoritative external update -> field resyncs & error clears.
      replaceTextTag("probe_min_interval_field", "bad")
      clickTag("probe_min_interval_apply_button")
      composeTestRule.onNodeWithTag("probe_min_interval_error").assertExists()

      assertTrue(session.coordinator.setMinSampleInterval(2.5e-4).isValid)
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("probe_min_interval_error").assertDoesNotExist()
      composeTestRule.onNodeWithTag("probe_min_interval_value").assertTextContains("0.00025 s")
      composeTestRule.onNodeWithTag("probe_min_interval_field").assertTextContains("0.00025", substring = true)

      // Clear (onSimulationReset) keeps configured interval and UI synchronized.
      session.coordinator.onSimulationReset()
      composeTestRule.waitForIdle()
      assertEquals(2.5e-4, session.coordinator.uiState.value.telemetry.minSampleIntervalSeconds, 0.0)
      composeTestRule.onNodeWithTag("probe_min_interval_value").assertTextContains("0.00025 s")

      // Controller RESET keeps configured interval and UI synchronized.
      session.handleSnapshotEvent(
        syntheticEvent(
          seq = session.lastProcessedSequenceNumber + 1L,
          gen = session.lastProcessedGenerationNumber + 1L,
          config = config,
          snapshot = LayeredRelaxationWaveEngine(config.parameters, config.buildInitialState()).snapshot(),
          reason = LayeredTimeDomainPublicationReason.RESET,
        ),
      )
      composeTestRule.waitForIdle()
      assertEquals(2.5e-4, session.coordinator.uiState.value.telemetry.minSampleIntervalSeconds, 0.0)
      composeTestRule.onNodeWithTag("probe_min_interval_value").assertTextContains("0.00025 s")

      // Geometry replacement (CONFIGURATION_APPLIED) preserves interval into rebuilt recorder.
      session.handleSnapshotEvent(
        syntheticEvent(
          seq = session.lastProcessedSequenceNumber + 1L,
          gen = session.lastProcessedGenerationNumber + 1L,
          config = expanded,
          snapshot = LayeredRelaxationWaveEngine(expanded.parameters, expanded.buildInitialState()).snapshot(),
          reason = LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED,
        ),
      )
      composeTestRule.waitForIdle()
      assertEquals(2.5e-4, session.coordinator.uiState.value.telemetry.minSampleIntervalSeconds, 0.0)
      composeTestRule.onNodeWithTag("probe_min_interval_value").assertTextContains("0.00025 s")
      composeTestRule.onNodeWithTag("probe_min_interval_field").assertTextContains("0.00025", substring = true)

      // Shutdown disables interval editing controls cleanly.
      td.dispose()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("probe_min_interval_field").assertIsNotEnabled()
      composeTestRule.onNodeWithTag("probe_min_interval_apply_button").assertIsNotEnabled()
      composeTestRule.onNodeWithTag("probe_min_interval_zero_button").assertIsNotEnabled()
    } finally {
      td.dispose()
    }
  }

  @Test
  fun interactiveButtons_meetMinimumTouchTargetAndAccessibilitySemantics() {
    val config = createConfig()
    val coordinator = LayeredTimeDomainProbeCoordinator(
      initialParameters = config.parameters,
      initialMinSampleIntervalSeconds = 0.001,
    )
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainProbePanel(coordinator = coordinator)
        }
      }
    }
    composeTestRule.waitForIdle()

    val density = composeTestRule.density
    val minTargetPx = with(density) { 48.dp.toPx() }
    listOf("probe_min_interval_apply_button", "probe_min_interval_zero_button").forEach { tag ->
      val bounds = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
      assertTrue(
        "$tag height (${bounds.height}px) must be >= 48dp (${minTargetPx}px)",
        bounds.height + 0.5f >= minTargetPx,
      )
    }
    assertTrue(contentDescriptionOf("probe_min_interval_apply_button").contains("minimum sample interval"))
    assertTrue(contentDescriptionOf("probe_min_interval_zero_button").contains("zero seconds"))
    assertTrue(contentDescriptionOf("probe_min_interval_field").contains("0.001 s"))
    assertEquals("Available", stateDescriptionOf("probe_min_interval_zero_button"))
  }
}
