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
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.physics.acoustics.AcousticProbeConfig
import com.example.physics.acoustics.AcousticProbeTrace
import com.example.physics.acoustics.AcousticRecorderState
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInitialState
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.LayeredRelaxationWaveEngine
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class LayeredTimeDomainProbePanelTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun createParameters(
    leftLength: Double = 1.2,
    interiorLength: Double = 0.6,
    rightLength: Double = 1.2,
    leftCells: Int = 60,
    interiorCells: Int = 30,
    rightCells: Int = 60,
  ): LayeredRelaxationDuctParameters {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, label = "Air")
    val slab = AcousticRelaxationMaterial.singleRelaxation(
      densityKgPerM3 = 4.8,
      relaxedSoundSpeedMPerS = 500.0,
      strength = 0.2,
      relaxationTimeSeconds = 2.0e-4,
      label = "Slab",
    )
    return LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, bufferLengthMeters = leftLength, label = "Left"),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(slab, thicknessMeters = interiorLength, label = "Slab")),
      rightReference = LayeredRelaxationReferenceBuffer(air, bufferLengthMeters = rightLength, label = "Right"),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = leftCells,
      interiorLayerCellCounts = listOf(interiorCells),
      rightBufferCellCount = rightCells,
    )
  }

  private fun createEngine(params: LayeredRelaxationDuctParameters): LayeredRelaxationWaveEngine {
    val pulse = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      parameters = params,
      amplitudePa = 20.0,
      centerMeters = params.leftReference.bufferLengthMeters * 0.5,
      widthMeters = 0.08,
      sourceRegionIndex = 0,
      useUnrelaxedImpedance = true,
    )
    return LayeredRelaxationWaveEngine(params, pulse)
  }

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

  @Test
  fun emptyPanel_rendersNoProbesEmptyPlotsAndEmptyStatistics() {
    val coordinator = LayeredTimeDomainProbeCoordinator(createParameters())
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainProbePanel(coordinator = coordinator)
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("probe_panel").assertExists()
    composeTestRule.onNodeWithTag("probe_empty_state").assertExists()
    composeTestRule.onNodeWithTag("probe_stats_empty").assertExists()
    assertTrue(contentDescriptionOf("probe_plot_pressure_canvas").contains("no recorded samples"))
    assertTrue(contentDescriptionOf("probe_plot_velocity_canvas").contains("no recorded samples"))
    assertTrue(contentDescriptionOf("probe_plot_intensity_canvas").contains("no recorded samples"))
    composeTestRule.onNodeWithTag("probe_recorder_state").assertTextContains("STOPPED")
    composeTestRule.onNodeWithTag("probe_record_start_button").assertIsEnabled()
    composeTestRule.onNodeWithTag("probe_record_pause_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("probe_record_resume_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("probe_record_stop_button").assertIsNotEnabled()
  }

  @Test
  fun multipleProbes_renderMetadataAt320dpWidthWithPositiveBounds() {
    val params = createParameters()
    val coordinator = LayeredTimeDomainProbeCoordinator(
      initialParameters = params,
      initialProbes = listOf(
        AcousticProbeConfig("buf", "Left Buffer", 0.5),
        AcousticProbeConfig("iface", "Interface 0", 1.2),
        AcousticProbeConfig("edge", "Right Edge", 3.0),
      ),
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

    assertTrue(contentDescriptionOf("probe_item_buf").contains("reference buffer"))
    assertTrue(contentDescriptionOf("probe_item_iface").contains("at interface 0"))
    assertTrue(contentDescriptionOf("probe_item_edge").contains("right domain boundary"))

    listOf("probe_panel", "probe_plot_pressure_canvas", "probe_plot_velocity_canvas", "probe_plot_intensity_canvas")
      .forEach { tag ->
        val size = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().size
        assertTrue("$tag width must be > 0 at 320dp (was ${size.width})", size.width > 0)
        assertTrue("$tag height must be > 0 at 320dp (was ${size.height})", size.height > 0)
      }
    assertTrue(composeTestRule.onNodeWithTag("probe_panel").fetchSemanticsNode().boundsInRoot.width > 0f)
  }

  @Test
  fun probeManagement_addEditMoveDisableEnableAndConfirmRemove() {
    val params = createParameters()
    val coordinator = LayeredTimeDomainProbeCoordinator(params)
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainProbePanel(coordinator = coordinator)
        }
      }
    }
    composeTestRule.waitForIdle()

    // 1. Reject invalid add input without adding a probe.
    clickTag("probe_add_toggle")
    replaceTextTag("probe_add_id_field", "bad id")
    replaceTextTag("probe_add_label_field", "Bad Probe")
    replaceTextTag("probe_add_position_field", "not-a-number")
    clickTag("probe_add_confirm_button")
    composeTestRule.onNodeWithTag("probe_add_error").assertExists()
    assertTrue(coordinator.uiState.value.probes.isEmpty())

    // 2. Add valid probe.
    replaceTextTag("probe_add_id_field", "mic1")
    replaceTextTag("probe_add_label_field", "Intake Mic")
    replaceTextTag("probe_add_position_field", "0.625")
    clickTag("probe_add_confirm_button")
    assertEquals(1, coordinator.uiState.value.probes.size)
    assertEquals("mic1", coordinator.uiState.value.probes[0].id)
    assertEquals("Intake Mic", coordinator.uiState.value.probes[0].label)
    assertEquals(0.625, coordinator.uiState.value.probes[0].positionMeters, 0.0)

    // 2. Reject invalid edit without corrupting existing probe.
    clickTag("probe_edit_mic1")
    replaceTextTag("probe_edit_position_field", "9.5")
    clickTag("probe_edit_save_button")
    composeTestRule.onNodeWithTag("probe_edit_error", useUnmergedTree = true).assertExists()
    assertEquals(0.625, coordinator.uiState.value.probes[0].positionMeters, 0.0)

    // 3. Cancel edit discards draft changes.
    clickTag("probe_edit_cancel_button")
    assertEquals("Intake Mic", coordinator.uiState.value.probes[0].label)
    assertEquals(0.625, coordinator.uiState.value.probes[0].positionMeters, 0.0)

    // 4. Valid edit updates label and moves position while keeping stable ID.
    clickTag("probe_edit_mic1")
    replaceTextTag("probe_edit_label_field", "Slab Center")
    replaceTextTag("probe_edit_position_field", "1.5")
    clickTag("probe_edit_save_button")
    val edited = coordinator.uiState.value.probes[0]
    assertEquals("mic1", edited.id)
    assertEquals("Slab Center", edited.label)
    assertEquals(1.5, edited.positionMeters, 0.0)

    // 4. Disable and re-enable.
    clickTag("probe_toggle_mic1")
    assertFalse(coordinator.uiState.value.probes[0].config.enabled)
    clickTag("probe_toggle_mic1")
    assertTrue(coordinator.uiState.value.probes[0].config.enabled)

    // 5. Remove requires confirmation; cancel preserves probe, confirm deletes it.
    clickTag("probe_remove_mic1")
    clickTag("probe_remove_cancel_mic1")
    assertEquals(1, coordinator.uiState.value.probes.size)
    clickTag("probe_remove_mic1")
    clickTag("probe_remove_confirm_mic1")
    assertTrue(coordinator.uiState.value.probes.isEmpty())
    composeTestRule.onNodeWithTag("probe_empty_state").assertExists()
  }

  @Test
  fun unresolvedProbe_displaysWarningAndRecoversWithValidPosition() {
    val initialParams = createParameters(leftLength = 1.2, interiorLength = 0.6, rightLength = 1.2)
    val coordinator = LayeredTimeDomainProbeCoordinator(
      initialParameters = initialParams,
      initialProbes = listOf(AcousticProbeConfig("far", "Far Probe", 2.6)),
    )
    // Shrink domain to 2.0 m so "far" (2.6 m) becomes OUT_OF_DOMAIN.
    coordinator.replaceParameters(
      createParameters(leftLength = 0.8, interiorLength = 0.4, rightLength = 0.8, leftCells = 40, interiorCells = 20, rightCells = 40),
    )

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainProbePanel(coordinator = coordinator)
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("probe_status_far", useUnmergedTree = true)
      .assertContentDescriptionContains("OUT_OF_DOMAIN", substring = true)
    composeTestRule.onNodeWithTag("probe_warning_far", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithTag("probe_toggle_far").assertIsNotEnabled()

    // Recover using a valid position.
    clickTag("probe_edit_far")
    replaceTextTag("probe_edit_position_field", "1.4")
    clickTag("probe_edit_save_button")
    composeTestRule.onNodeWithTag("probe_status_far", useUnmergedTree = true)
      .assertContentDescriptionContains("BOUND", substring = true)
    assertEquals(1.4, coordinator.uiState.value.probes[0].positionMeters, 0.0)
    composeTestRule.onNodeWithTag("probe_toggle_far").assertIsEnabled()
  }

  @Test
  fun recordingTransportAndTelemetry_reflectLifecycleAndUpdatePlotsAndStatistics() {
    val params = createParameters()
    val engine = createEngine(params)
    val coordinator = LayeredTimeDomainProbeCoordinator(
      initialParameters = params,
      sampleCapacityPerProbe = 32,
      initialProbes = listOf(
        AcousticProbeConfig("p1", "Source", 0.6),
        AcousticProbeConfig("p2", "Far Right", 2.6),
      ),
    )
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainProbePanel(coordinator = coordinator)
        }
      }
    }
    composeTestRule.waitForIdle()

    // Start -> Pause -> Resume -> Record real snapshots -> verify UI reflects state.
    clickTag("probe_record_start_button")
    assertEquals(AcousticRecorderState.RECORDING, coordinator.recorderState)
    composeTestRule.onNodeWithTag("probe_recorder_state").assertTextContains("RECORDING")
    composeTestRule.onNodeWithTag("probe_record_start_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("probe_record_pause_button").assertIsEnabled()
    composeTestRule.onNodeWithTag("probe_record_resume_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("probe_record_stop_button").assertIsEnabled()

    clickTag("probe_record_pause_button")
    assertEquals(AcousticRecorderState.PAUSED, coordinator.recorderState)
    composeTestRule.onNodeWithTag("probe_record_resume_button").assertIsEnabled()

    clickTag("probe_record_resume_button")
    assertEquals(AcousticRecorderState.RECORDING, coordinator.recorderState)

    // Record several simulation steps.
    repeat(4) {
      assertTrue(coordinator.recordSnapshot(engine.snapshot()).recorded)
      assertTrue(engine.step(2e-5))
    }
    composeTestRule.waitForIdle()

    // Verify telemetry labels and all 15 statistical summary rows render for p1.
    assertEquals(32, coordinator.uiState.value.telemetry.sampleCapacityPerProbe)
    composeTestRule.onNodeWithText("Overwritten").assertExists()
    composeTestRule.onNodeWithText("Capacity").assertExists()
    composeTestRule.onNodeWithText("Min Δt").assertExists()

    composeTestRule.onNodeWithTag("probe_last_record_status").assertTextContains("RECORDED", substring = true)
    composeTestRule.onNodeWithTag("probe_stats_probe_header").assertTextContains("Source (p1)")
    composeTestRule.onNodeWithText("Window").assertExists()
    composeTestRule.onNodeWithText("Pressure p′ (Pa)").assertExists()
    composeTestRule.onNodeWithText("Velocity u (m/s)").assertExists()
    composeTestRule.onNodeWithText("Velocity u(t) [m/s]").assertExists()
    composeTestRule.onNodeWithText("Instantaneous Intensity I = p′·u (W/m²)").assertExists()
    composeTestRule.onNodeWithText("First t").assertExists()
    composeTestRule.onAllNodesWithText("Last t").assertCountEquals(2)
    composeTestRule.onNodeWithText("Duration").assertExists()
    composeTestRule.onNodeWithText("Peak |p′|").assertExists()
    composeTestRule.onNodeWithText("RMS").assertExists()
    composeTestRule.onNodeWithText("Peak |u|").assertExists()
    composeTestRule.onNodeWithText("Peak +").assertExists()
    composeTestRule.onNodeWithText("Peak −").assertExists()
    composeTestRule.onAllNodesWithText("Min").assertCountEquals(2)
    composeTestRule.onAllNodesWithText("Max").assertCountEquals(2)
    composeTestRule.onAllNodesWithText("Mean").assertCountEquals(2)
    composeTestRule.onNodeWithTag("probe_stats_zero_note").assertDoesNotExist()

    // Switching to p2 displays p2's own zero-valued statistics distinctly from p1 (and not empty).
    clickTag("probe_item_p2")
    composeTestRule.onNodeWithTag("probe_stats_probe_header").assertTextContains("Far Right (p2)")
    composeTestRule.onNodeWithTag("probe_stats_zero_note").assertExists()
    composeTestRule.onNodeWithTag("probe_stats_empty").assertDoesNotExist()

    // Stop, cancel clear keeps samples, then confirm clear resets all recorded samples.
    clickTag("probe_record_stop_button")
    assertEquals(AcousticRecorderState.STOPPED, coordinator.recorderState)
    clickTag("probe_record_clear_button")
    clickTag("probe_record_clear_cancel_button")
    assertEquals(4, coordinator.uiState.value.probes[0].sampleCount)
    clickTag("probe_record_clear_button")
    clickTag("probe_record_clear_confirm_button")
    assertEquals(0, coordinator.uiState.value.probes[0].sampleCount)
    assertEquals(0, coordinator.uiState.value.probes[1].sampleCount)
    composeTestRule.onNodeWithTag("probe_stats_empty").assertExists()
  }

  @Test
  fun ringBufferOverwrite_displaysOverwrittenAndCapacityTelemetry() {
    val params = createParameters()
    val engine = createEngine(params)
    val coordinator = LayeredTimeDomainProbeCoordinator(
      initialParameters = params,
      sampleCapacityPerProbe = 3,
      initialProbes = listOf(AcousticProbeConfig("p1", "Source", 0.6)),
    )
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainProbePanel(coordinator = coordinator)
        }
      }
    }
    composeTestRule.waitForIdle()

    clickTag("probe_record_start_button")
    repeat(5) {
      assertTrue(coordinator.recordSnapshot(engine.snapshot()).recorded)
      assertTrue(engine.step(2e-5))
    }
    composeTestRule.waitForIdle()

    assertEquals(3, coordinator.uiState.value.probes[0].sampleCount)
    assertEquals(5L, coordinator.uiState.value.probes[0].totalRecordedCount)
    assertEquals(2L, coordinator.uiState.value.telemetry.totalOverwrittenSamples)
    composeTestRule.onNodeWithTag("probe_telemetry_grid").assertExists()
    composeTestRule.onAllNodesWithText("3").assertCountEquals(3) // Samples, Capacity, stats Window Samples
    composeTestRule.onNodeWithText("5").assertExists() // Total rec.
    composeTestRule.onNodeWithText("2").assertExists() // Overwritten
  }

  @Test
  fun standalonePlots_handlePositiveNegativeSingleSampleNonuniformAndRingBufferTraces() {
    val trace = AcousticProbeTrace(
      probe = AcousticProbeConfig("bip", "Bipolar", 0.5),
      location = null,
      capacity = 4,
      totalRecordedCount = 6L,
      overwrittenCount = 2L,
      timesSeconds = doubleArrayOf(0.001, 0.002, 0.010, 0.011), // deliberately nonuniform spacing
      pressuresPa = doubleArrayOf(-12.0, 20.0, -5.0, 8.0),
      velocitiesMPerS = doubleArrayOf(-0.02, 0.04, -0.01, 0.03),
      intensitiesWPerM2 = doubleArrayOf(-0.24, 0.80, -0.05, 0.24),
    )
    val singleSampleTrace = AcousticProbeTrace(
      probe = AcousticProbeConfig("one", "Single", 0.5),
      location = null,
      capacity = 4,
      totalRecordedCount = 1L,
      overwrittenCount = 0L,
      timesSeconds = doubleArrayOf(0.005),
      pressuresPa = doubleArrayOf(3.0),
      velocitiesMPerS = doubleArrayOf(0.0),
      intensitiesWPerM2 = doubleArrayOf(0.0),
    )

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainProbePressurePlot(probeLabel = "Bipolar (bip)", trace = trace)
          LayeredTimeDomainProbeVelocityPlot(probeLabel = "Bipolar (bip)", trace = trace)
          LayeredTimeDomainProbeIntensityPlot(probeLabel = "Bipolar (bip)", trace = trace)
          LayeredTimeDomainProbePressurePlot(probeLabel = "Single (one)", trace = singleSampleTrace)
        }
      }
    }
    composeTestRule.waitForIdle()

    val pressureDescriptions = composeTestRule
      .onAllNodesWithTag("probe_plot_pressure_canvas", useUnmergedTree = false)
      .fetchSemanticsNodes()
      .map { it.config[SemanticsProperties.ContentDescription].joinToString(" ") }
    assertEquals(2, pressureDescriptions.size)
    assertTrue(pressureDescriptions[0].contains("Bipolar (bip)") && pressureDescriptions[0].contains("4 samples"))
    assertTrue(pressureDescriptions[1].contains("Single (one)") && pressureDescriptions[1].contains("1 samples"))

    assertTrue(contentDescriptionOf("probe_plot_velocity_canvas").contains("4 samples"))
    assertTrue(contentDescriptionOf("probe_plot_intensity_canvas").contains("4 samples"))
    composeTestRule.onAllNodesWithText("4 pts").assertCountEquals(3)
    composeTestRule.onNodeWithText("1 pts").assertExists()
    composeTestRule.onAllNodesWithText("no FFT", substring = true, ignoreCase = true).assertCountEquals(3)
    composeTestRule.onNodeWithText("not cumulative energy or FFT", substring = true, ignoreCase = true).assertExists()
  }
}
