package com.example.ui.acoustics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.physics.acoustics.AcousticProbeConfig
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.LayeredRelaxationWaveEngine
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import com.example.ui.theme.FieldLabTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Stage 7B-R7J regression tests verifying `isReboundDisabled` parity across:
 * - [LayeredTimeDomainProbeEntry.toProbeMarker] / [toProbeMarkers]
 * - Duct canvas overlay accessibility description and marker projection
 * - [ProbeMarkerChip] visible text & accessibility description
 * - [ProbeItemCard] expanded panel badge/notice/accessibility
 * - [AcousticsScreen] collapsed/expanded toggle header badge & accessibility priority
 * - Coexistence with R7H invalidation and R7I minimum sample interval configuration
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1400dp-xxhdpi")
class LayeredTimeDomainProbeReboundParityTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun createConfig(
    leftLength: Double = 1.0,
    interiorLength: Double = 0.5,
    rightLength: Double = 1.0,
  ): LayeredTimeDomainConfiguration {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, 2.0e-4, "Air")
    val slab = AcousticRelaxationMaterial.singleRelaxation(4.0, 480.0, 0.2, 2.0e-4, "Slab")
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, leftLength, "Left"),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(slab, interiorLength, "Slab 1")),
      rightReference = LayeredRelaxationReferenceBuffer(air, rightLength, "Right"),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = 30,
      interiorLayerCellCounts = listOf(20),
      rightBufferCellCount = 30,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    return LayeredTimeDomainConfiguration(
      parameters = params,
      initialStateSelection = LayeredTimeDomainInitialStateSelection.GaussianPulse(
        amplitudePa = 15.0,
        centerMeters = 0.5,
        widthMeters = 0.06,
        direction = AcousticPropagationDirection.RIGHT,
        sourceRegionIndex = 0,
      ),
    )
  }

  private fun newTdController(
    dispatcher: kotlinx.coroutines.test.TestDispatcher,
    config: LayeredTimeDomainConfiguration,
  ): LayeredTimeDomainController = LayeredTimeDomainController(
    initialConfiguration = config,
    coroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
    computeDispatcher = dispatcher,
  )

  private fun syntheticEvent(
    seq: Long,
    gen: Long,
    config: LayeredTimeDomainConfiguration,
    snapshot: com.example.physics.acoustics.LayeredRelaxationSnapshot,
    reason: LayeredTimeDomainPublicationReason = LayeredTimeDomainPublicationReason.SINGLE_STEP,
  ): LayeredTimeDomainSnapshotEvent = LayeredTimeDomainSnapshotEvent(
    sequenceNumber = seq,
    generation = gen,
    reason = reason,
    configuration = config,
    snapshot = snapshot,
  )

  private fun contentDescriptionOf(tag: String, useUnmergedTree: Boolean = false): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = useUnmergedTree)
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString(" ")

  private fun textOf(tag: String, useUnmergedTree: Boolean = false): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = useUnmergedTree)
      .fetchSemanticsNode()
      .config[SemanticsProperties.Text]
      .joinToString(" ") { it.text }

  private fun clickTag(tag: String, useUnmergedTree: Boolean = false) {
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = useUnmergedTree)
      .performSemanticsAction(SemanticsActions.OnClick)
    pumpFrame()
  }

  private fun replaceText(tag: String, value: String) {
    composeTestRule.onNodeWithTag(tag)
      .performSemanticsAction(SemanticsActions.SetText) { setText ->
        setText(AnnotatedString(value))
      }
    pumpFrame()
  }

  private fun pumpFrame() {
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
  }

  private fun applyConfigChange(
    session: LayeredTimeDomainProbeSession,
    config: LayeredTimeDomainConfiguration,
  ) {
    session.handleSnapshotEvent(
      syntheticEvent(
        seq = session.lastProcessedSequenceNumber + 1L,
        gen = session.lastProcessedGenerationNumber + 1L,
        config = config,
        snapshot = LayeredRelaxationWaveEngine(config.parameters, config.buildInitialState()).snapshot(),
        reason = LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED,
      ),
    )
  }

  @Test
  fun toProbeMarker_preservesReboundDisabledAndDistinctFromManualDisabledAndEnabled() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val wide = createConfig(leftLength = 1.0, interiorLength = 0.5, rightLength = 1.5) // total = 3.0 m
    val narrow = createConfig(leftLength = 1.0, interiorLength = 0.5, rightLength = 0.5) // total = 2.0 m
    val td = newTdController(dispatcher, wide)
    val session = LayeredTimeDomainProbeSession(controller = td, workerDispatcher = dispatcher)
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p_on", "Enabled", 0.5, enabled = true)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p_off", "Manual", 0.8, enabled = false)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("p_reb", "Rebound", 2.6, enabled = true)).isValid)

      applyConfigChange(session, narrow)
      advanceUntilIdle()
      assertEquals(
        LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN,
        session.coordinator.uiState.value.probes.first { it.id == "p_reb" }.resolutionStatus,
      )

      applyConfigChange(session, wide)
      advanceUntilIdle()

      val markers = session.coordinator.uiState.value.probes.toProbeMarkers()
      val mOn = markers.first { it.id == "p_on" }
      val mOff = markers.first { it.id == "p_off" }
      val mReb = markers.first { it.id == "p_reb" }

      assertTrue(mOn.enabled)
      assertFalse(mOn.isReboundDisabled)
      assertTrue(mOn.isBound)

      assertFalse(mOff.enabled)
      assertFalse(mOff.isReboundDisabled)
      assertTrue(mOff.isBound)

      assertFalse(mReb.enabled)
      assertTrue(mReb.isReboundDisabled)
      assertTrue(mReb.isBound)
      assertEquals(2.6, mReb.positionMeters, 1e-12)
    } finally {
      td.dispose()
    }
  }

  @Test
  fun overlayAndPanel_reboundDisabledDisplaysConsistentMarkersAndAccessibility() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val wide = createConfig(leftLength = 1.0, interiorLength = 0.5, rightLength = 1.5) // total = 3.0 m
    val engine = LayeredRelaxationWaveEngine(wide.parameters, wide.buildInitialState())
    val snap = engine.snapshot()
    val uiState = LayeredTimeDomainUiState.initial(
      configuration = wide,
      initialSnapshot = snap,
      displaySettings = LayeredTimeDomainDisplaySettings(displayGain = 1.0),
    )

    val markers = listOf(
      LayeredTimeDomainProbeMarker(
        id = "rebound_phys",
        label = "Rebound Mic",
        positionMeters = 1.25,
        enabled = false,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
        regionIndex = 1,
        regionLabel = "Slab 1",
        isReferenceBuffer = false,
        isReboundDisabled = true,
      ),
      LayeredTimeDomainProbeMarker(
        id = "phys_on",
        label = "Active Mic",
        positionMeters = 1.4,
        enabled = true,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
        regionIndex = 1,
        regionLabel = "Slab 1",
        isReferenceBuffer = false,
        isReboundDisabled = false,
      ),
      LayeredTimeDomainProbeMarker(
        id = "phys_off",
        label = "Muted Mic",
        positionMeters = 1.1,
        enabled = false,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
        regionIndex = 1,
        regionLabel = "Slab 1",
        isReferenceBuffer = false,
        isReboundDisabled = false,
      ),
      LayeredTimeDomainProbeMarker(
        id = "ref_mid",
        label = "Ref Mic",
        positionMeters = 0.5,
        enabled = true,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
        regionIndex = 0,
        regionLabel = "Left",
        isReferenceBuffer = true,
      ),
      LayeredTimeDomainProbeMarker(
        id = "iface_0",
        label = "Iface Mic",
        positionMeters = 1.0,
        enabled = true,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
        regionIndex = 1,
        regionLabel = "Slab 1",
        isReferenceBuffer = false,
        isAtMaterialInterface = true,
        interfaceIndex = 0,
      ),
      LayeredTimeDomainProbeMarker(
        id = "b_left",
        label = "Left End",
        positionMeters = 0.0,
        enabled = true,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
        regionIndex = 0,
        regionLabel = "Left",
        isReferenceBuffer = true,
        isAtLeftDomainBoundary = true,
      ),
      LayeredTimeDomainProbeMarker(
        id = "b_right",
        label = "Right End",
        positionMeters = 3.0,
        enabled = true,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
        regionIndex = 2,
        regionLabel = "Right",
        isReferenceBuffer = true,
        isAtRightDomainBoundary = true,
      ),
      LayeredTimeDomainProbeMarker(
        id = "out_1",
        label = "Outside",
        positionMeters = 4.2,
        enabled = false,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN,
      ),
    )

    val td = newTdController(dispatcher, wide)
    val session = LayeredTimeDomainProbeSession(controller = td, workerDispatcher = dispatcher)
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("rebound_phys", "Rebound Mic", 1.25, enabled = true)).isValid)
      applyConfigChange(session, createConfig(leftLength = 0.8, interiorLength = 0.2, rightLength = 0.2))
      applyConfigChange(session, wide)
      advanceUntilIdle()

      composeTestRule.setContent {
        FieldLabTheme {
          Box(modifier = Modifier.width(411.dp)) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
              LayeredTimeDomainVisualization(
                uiState = uiState,
                snapshot = snap,
                probeMarkers = markers,
              )
              LayeredTimeDomainProbePanel(coordinator = session.coordinator)
            }
          }
        }
      }
      composeTestRule.waitForIdle()

      val ductDesc = contentDescriptionOf("layered_td_duct_canvas")
      assertTrue(ductDesc.contains("7 probe marker(s) overlaid on duct"))
      assertTrue(ductDesc.contains("1 rebound but disabled"))
      assertTrue(ductDesc.contains("1 unresolved or out-of-domain probe(s) omitted"))

      // Rebound marker chip & panel card agree.
      assertTrue(textOf("layered_td_probe_marker_rebound_phys").contains("REBOUND • OFF"))
      val reboundChipDesc = contentDescriptionOf("layered_td_probe_marker_rebound_phys")
      assertTrue(reboundChipDesc.contains("rebound but disabled"))
      assertTrue(reboundChipDesc.contains("enable explicitly to record"))
      assertTrue(reboundChipDesc.contains("status BOUND"))

      composeTestRule.onNodeWithTag("probe_rebound_badge_rebound_phys", useUnmergedTree = true).assertExists()
      composeTestRule.onNodeWithTag("probe_rebound_notice_rebound_phys", useUnmergedTree = true).assertExists()
      assertTrue(contentDescriptionOf("probe_item_rebound_phys").contains("rebound but disabled"))

      // Unrelated markers remain unaffected.
      assertFalse(textOf("layered_td_probe_marker_phys_on").contains("REBOUND"))
      assertFalse(textOf("layered_td_probe_marker_phys_on").contains("OFF"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_phys_on").contains(", enabled"))

      assertFalse(textOf("layered_td_probe_marker_phys_off").contains("REBOUND"))
      assertTrue(textOf("layered_td_probe_marker_phys_off").contains("• OFF"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_phys_off").contains(", disabled"))
      assertFalse(contentDescriptionOf("layered_td_probe_marker_phys_off").contains("rebound"))

      assertFalse(textOf("layered_td_probe_marker_ref_mid").contains("REBOUND"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_ref_mid").contains("reference buffer"))

      assertFalse(textOf("layered_td_probe_marker_iface_0").contains("REBOUND"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_iface_0").contains("exact material interface 0"))

      assertFalse(textOf("layered_td_probe_marker_b_left").contains("REBOUND"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_b_left").contains("left domain boundary"))

      assertFalse(textOf("layered_td_probe_marker_b_right").contains("REBOUND"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_b_right").contains("right domain boundary"))

      assertFalse(textOf("layered_td_probe_marker_out_1").contains("REBOUND"))
      assertTrue(textOf("layered_td_probe_marker_out_1").contains("• OMITTED"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_out_1").contains("OUT_OF_DOMAIN"))
    } finally {
      td.dispose()
    }
  }

  @Test
  fun overlay_contradictorySyntheticMarker_guardsReboundPresentationAndA11y() {
    val cfg = createConfig()
    val snap = LayeredRelaxationWaveEngine(cfg.parameters, cfg.buildInitialState()).snapshot()
    val uiState = LayeredTimeDomainUiState.initial(
      configuration = cfg,
      initialSnapshot = snap,
      displaySettings = LayeredTimeDomainDisplaySettings(displayGain = 1.0),
    )

    val markers = listOf(
      LayeredTimeDomainProbeMarker(
        id = "contradictory_enabled",
        label = "Enabled",
        positionMeters = 0.5,
        enabled = true,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
        isReferenceBuffer = true,
        isReboundDisabled = true,
      ),
      LayeredTimeDomainProbeMarker(
        id = "contradictory_out",
        label = "Out",
        positionMeters = 4.0,
        enabled = false,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN,
        isReboundDisabled = true,
      ),
      LayeredTimeDomainProbeMarker(
        id = "contradictory_nan",
        label = "NaN",
        positionMeters = Double.NaN,
        enabled = false,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.BOUND,
        isReboundDisabled = true,
      ),
    )

    composeTestRule.setContent {
      FieldLabTheme {
        LayeredTimeDomainVisualization(
          uiState = uiState,
          snapshot = snap,
          probeMarkers = markers,
        )
      }
    }
    composeTestRule.waitForIdle()

    val ductDesc = contentDescriptionOf("layered_td_duct_canvas")
    assertFalse(ductDesc.contains("rebound but disabled"))
    assertTrue(ductDesc.contains("1 probe marker(s) overlaid on duct"))
    assertTrue(ductDesc.contains("2 unresolved or out-of-domain probe(s) omitted"))

    assertFalse(textOf("layered_td_probe_marker_contradictory_enabled").contains("REBOUND"))
    assertFalse(textOf("layered_td_probe_marker_contradictory_enabled").contains("OFF"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_contradictory_enabled").contains(", enabled"))

    assertFalse(textOf("layered_td_probe_marker_contradictory_out").contains("REBOUND"))
    assertTrue(textOf("layered_td_probe_marker_contradictory_out").contains("OMITTED"))

    assertFalse(textOf("layered_td_probe_marker_contradictory_nan").contains("REBOUND"))
    assertTrue(textOf("layered_td_probe_marker_contradictory_nan").contains("OMITTED"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_contradictory_nan").contains("non-finite position"))
  }

  @Test
  fun enableReboundAndManualDisable_andSecondShrinkExpand_syncAllSurfaces() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val wide = createConfig(leftLength = 1.0, interiorLength = 0.5, rightLength = 1.5) // 3.0 m
    val narrow = createConfig(leftLength = 1.0, interiorLength = 0.5, rightLength = 0.5) // 2.0 m
    val td = newTdController(dispatcher, wide)
    val session = LayeredTimeDomainProbeSession(controller = td, workerDispatcher = dispatcher)
    td.attachProbeSession(session)

    try {
      composeTestRule.mainClock.autoAdvance = false
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("edge", "Edge", 2.5, enabled = true)).isValid)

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

      // Shrink -> OUT_OF_DOMAIN: UNRESOLVED badge, omitted from duct.
      applyConfigChange(session, narrow)
      advanceUntilIdle()
      pumpFrame()

      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("UNRESOLVED")
      assertTrue(contentDescriptionOf("layered_td_duct_canvas").contains("1 unresolved or out-of-domain"))
      assertFalse(contentDescriptionOf("layered_td_duct_canvas").contains("rebound but disabled"))

      // Expand -> BOUND & isReboundDisabled = true: REBOUND across chip, duct, and collapsed header.
      applyConfigChange(session, wide)
      advanceUntilIdle()
      pumpFrame()

      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("REBOUND")
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("rebound probe(s) disabled"))
      assertTrue(textOf("layered_td_probe_marker_edge").contains("REBOUND • OFF"))
      assertTrue(contentDescriptionOf("layered_td_duct_canvas").contains("1 rebound but disabled"))

      // Expand panel -> panel shows REBOUND badge & notice; collapsed summary suffix removed.
      clickTag("layered_td_probe_panel_toggle")

      assertFalse(contentDescriptionOf("layered_td_probe_panel_toggle").contains("rebound probe(s) disabled"))
      composeTestRule.onNodeWithTag("probe_rebound_badge_edge", useUnmergedTree = true).assertExists()
      composeTestRule.onNodeWithTag("probe_rebound_notice_edge", useUnmergedTree = true).assertExists()

      // Explicitly enable -> clears REBOUND everywhere.
      assertTrue(session.coordinator.setProbeEnabled("edge", true).isValid)
      pumpFrame()

      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true).assertDoesNotExist()
      composeTestRule.onNodeWithTag("probe_rebound_badge_edge", useUnmergedTree = true).assertDoesNotExist()
      composeTestRule.onNodeWithTag("probe_rebound_notice_edge", useUnmergedTree = true).assertDoesNotExist()
      assertFalse(textOf("layered_td_probe_marker_edge").contains("REBOUND"))
      assertFalse(textOf("layered_td_probe_marker_edge").contains("OFF"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_edge").contains(", enabled"))
      assertFalse(contentDescriptionOf("layered_td_duct_canvas").contains("rebound but disabled"))

      // Manual disable -> shows OFF without REBOUND.
      assertTrue(session.coordinator.setProbeEnabled("edge", false).isValid)
      pumpFrame()

      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true).assertDoesNotExist()
      composeTestRule.onNodeWithTag("probe_rebound_badge_edge", useUnmergedTree = true).assertDoesNotExist()
      assertFalse(textOf("layered_td_probe_marker_edge").contains("REBOUND"))
      assertTrue(textOf("layered_td_probe_marker_edge").contains("• OFF"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_edge").contains(", disabled"))
      assertFalse(contentDescriptionOf("layered_td_probe_marker_edge").contains("rebound"))

      // Second shrink + expand -> REBOUND returns automatically.
      applyConfigChange(session, narrow)
      advanceUntilIdle()
      applyConfigChange(session, wide)
      advanceUntilIdle()
      pumpFrame()

      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("REBOUND")
      composeTestRule.onNodeWithTag("probe_rebound_badge_edge", useUnmergedTree = true).assertExists()
      assertTrue(textOf("layered_td_probe_marker_edge").contains("REBOUND • OFF"))
      assertTrue(contentDescriptionOf("layered_td_duct_canvas").contains("1 rebound but disabled"))
    } finally {
      td.dispose()
    }
  }

  @Test
  fun acousticsScreenCollapsedHeader_reboundPriorityRespectsFailedOverloadedAndUnresolved() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val wide = createConfig(leftLength = 1.0, interiorLength = 0.5, rightLength = 1.5)
    val narrow = createConfig(leftLength = 1.0, interiorLength = 0.5, rightLength = 0.5)
    val td = newTdController(dispatcher, wide)
    val snaps = run {
      val engine = LayeredRelaxationWaveEngine(wide.parameters, wide.buildInitialState())
      List(2) {
        assertTrue(engine.step(2.0e-5))
        engine.snapshot()
      }
    }
    val session = LayeredTimeDomainProbeSession(
      controller = td,
      maxPendingEvents = 1,
      workerDispatcher = dispatcher,
      analysisExecutor = { throw IllegalStateException("Forced worker error") },
    )
    td.attachProbeSession(session)

    try {
      composeTestRule.mainClock.autoAdvance = false
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("active", "Active", 0.5, enabled = true)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("edge", "Edge", 2.5, enabled = true)).isValid)
      applyConfigChange(session, narrow)
      advanceUntilIdle()
      applyConfigChange(session, wide)
      advanceUntilIdle()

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

      // Baseline rebound state.
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("REBOUND")
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("rebound probe(s) disabled"))

      // 1. UNRESOLVED outranks REBOUND.
      applyConfigChange(session, narrow)
      advanceUntilIdle()
      pumpFrame()
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("UNRESOLVED")
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("unresolved probes"))

      // Back to wide -> REBOUND returns.
      applyConfigChange(session, wide)
      advanceUntilIdle()
      pumpFrame()
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("REBOUND")

      // 2. FAILED outranks REBOUND.
      session.coordinator.startRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, wide, snaps[0]),
      )
      advanceUntilIdle()
      pumpFrame()
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("FAILED")
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("worker failed"))

      // Reset clears FAILED (R7H) while preserving isReboundDisabled -> REBOUND returns.
      session.coordinator.onSimulationReset()
      pumpFrame()
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("REBOUND")
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("rebound probe(s) disabled"))

      // 3. OVERLOADED outranks REBOUND.
      session.coordinator.resumeRecording()
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, wide, snaps[0]),
      )
      session.handleSnapshotEvent(
        syntheticEvent(session.lastProcessedSequenceNumber + 1L, session.lastProcessedGenerationNumber, wide, snaps[1]),
      )
      pumpFrame()
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("OVERLOADED")
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("overloaded and paused"))

      // Reset clears OVERLOADED (R7H) while preserving isReboundDisabled -> REBOUND returns.
      session.coordinator.onSimulationReset()
      pumpFrame()
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("REBOUND")
      assertTrue(contentDescriptionOf("layered_td_probe_panel_toggle").contains("rebound probe(s) disabled"))
    } finally {
      td.dispose()
    }
  }

  @Test
  fun acousticsScreen_reboundDoesNotInterfereWithMinSampleIntervalControl() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val wide = createConfig(leftLength = 1.0, interiorLength = 0.5, rightLength = 1.5)
    val narrow = createConfig(leftLength = 1.0, interiorLength = 0.5, rightLength = 0.5)
    val td = newTdController(dispatcher, wide)
    val session = LayeredTimeDomainProbeSession(controller = td, workerDispatcher = dispatcher)
    td.attachProbeSession(session)

    try {
      composeTestRule.mainClock.autoAdvance = false
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("edge", "Edge", 2.5, enabled = true)).isValid)
      applyConfigChange(session, narrow)
      advanceUntilIdle()
      applyConfigChange(session, wide)
      advanceUntilIdle()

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

      clickTag("layered_td_probe_panel_toggle")
      replaceText("probe_min_interval_field", "0.0025")
      clickTag("probe_min_interval_apply_button")

      assertEquals(0.0025, session.coordinator.uiState.value.telemetry.minSampleIntervalSeconds, 1e-12)
      val edge = session.coordinator.uiState.value.probes.first { it.id == "edge" }
      assertTrue(edge.isReboundDisabled)
      assertFalse(edge.config.enabled)

      composeTestRule.onNodeWithTag("probe_rebound_badge_edge", useUnmergedTree = true).assertExists()
      composeTestRule.onNodeWithTag("layered_td_probe_panel_status_badge", useUnmergedTree = true)
        .assertTextContains("REBOUND")
      assertTrue(textOf("layered_td_probe_marker_edge").contains("REBOUND • OFF"))
    } finally {
      td.dispose()
    }
  }

  @Test
  fun reboundDisabledBoundaryAndInteriorProbes_bothReportCountAndMetadata() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val wide = createConfig(leftLength = 1.0, interiorLength = 0.5, rightLength = 1.5) // 3.0 m
    val narrow = createConfig(leftLength = 1.0, interiorLength = 0.5, rightLength = 0.5) // 2.0 m
    val snap = LayeredRelaxationWaveEngine(wide.parameters, wide.buildInitialState()).snapshot()
    val uiState = LayeredTimeDomainUiState.initial(
      configuration = wide,
      initialSnapshot = snap,
      displaySettings = LayeredTimeDomainDisplaySettings(displayGain = 1.0),
    )
    val td = newTdController(dispatcher, wide)
    val session = LayeredTimeDomainProbeSession(controller = td, workerDispatcher = dispatcher)
    td.attachProbeSession(session)

    try {
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("interior_r", "Int R", 2.4, enabled = true)).isValid)
      assertTrue(session.coordinator.addProbe(AcousticProbeConfig("boundary_r", "End R", 3.0, enabled = true)).isValid)
      applyConfigChange(session, narrow)
      advanceUntilIdle()
      applyConfigChange(session, wide)
      advanceUntilIdle()

      val markers = session.coordinator.uiState.value.probes.toProbeMarkers()
      assertEquals(2, markers.count { it.isReboundDisabled })
      assertNotNull(markers.first { it.id == "boundary_r" }.takeIf { it.isAtRightDomainBoundary })

      composeTestRule.setContent {
        FieldLabTheme {
          LayeredTimeDomainVisualization(
            uiState = uiState,
            snapshot = snap,
            probeMarkers = markers,
          )
        }
      }
      composeTestRule.waitForIdle()

      val ductDesc = contentDescriptionOf("layered_td_duct_canvas")
      assertTrue(ductDesc.contains("2 probe marker(s) overlaid on duct"))
      assertTrue(ductDesc.contains("2 rebound but disabled"))

      assertTrue(textOf("layered_td_probe_marker_interior_r").contains("REBOUND • OFF"))
      assertTrue(textOf("layered_td_probe_marker_boundary_r").contains("Right boundary • REBOUND • OFF"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_boundary_r").contains("right domain boundary"))
      assertTrue(contentDescriptionOf("layered_td_probe_marker_boundary_r").contains("rebound but disabled"))
    } finally {
      td.dispose()
    }
  }
}
