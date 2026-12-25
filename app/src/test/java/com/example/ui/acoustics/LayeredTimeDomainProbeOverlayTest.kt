package com.example.ui.acoustics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.LayeredRelaxationSnapshot
import com.example.physics.acoustics.LayeredRelaxationWaveEngine
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1200dp-xxhdpi")
class LayeredTimeDomainProbeOverlayTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun createStateAndSnapshot(
    interiorCount: Int = 1,
    displayGain: Double = 1.0,
  ): Pair<LayeredTimeDomainUiState, LayeredRelaxationSnapshot> {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, 2.0e-4, "Air")
    val slab = AcousticRelaxationMaterial.singleRelaxation(4.0, 480.0, 0.2, 2.0e-4, "Slab")
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, 1.0, "Left"),
      interiorLayers = List(interiorCount) { idx ->
        LayeredRelaxationInteriorLayer(slab, 0.5, "Layer ${idx + 1}")
      },
      rightReference = LayeredRelaxationReferenceBuffer(air, 1.0, "Right"),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = 30,
      interiorLayerCellCounts = List(interiorCount) { 20 },
      rightBufferCellCount = 30,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    val config = LayeredTimeDomainConfiguration(
      parameters = params,
      initialStateSelection = LayeredTimeDomainInitialStateSelection.GaussianPulse(
        amplitudePa = 15.0,
        centerMeters = 0.5,
        widthMeters = 0.06,
        direction = AcousticPropagationDirection.RIGHT,
        sourceRegionIndex = 0,
      ),
    )
    val engine = LayeredRelaxationWaveEngine(params, config.buildInitialState())
    val snap = engine.snapshot()
    val uiState = LayeredTimeDomainUiState.initial(
      configuration = config,
      initialSnapshot = snap,
      displaySettings = LayeredTimeDomainDisplaySettings(displayGain = displayGain),
    )
    return uiState to snap
  }

  private fun contentDescriptionOf(tag: String, useUnmergedTree: Boolean = false): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = useUnmergedTree)
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString(" ")

  @Test
  fun projection_mapsBoundariesInteriorAndExactCoordinatesWithoutClamping() {
    val leftPx = 50f
    val widthPx = 400f
    val totalLen = 2.5

    // Left boundary x = 0.0
    val left = LayeredTimeDomainProbeMarker("l", "Left", 0.0, enabled = true, isAtLeftDomainBoundary = true)
    val leftProj = projectProbeMarkerX(left, totalLen, leftPx, widthPx)
    assertNotNull(leftProj)
    assertEquals(0.0, leftProj!!.normalizedFraction, 1e-12)
    assertEquals(leftPx, leftProj.xPx, 1e-4f)

    // Interior coordinate x = 1.25 (exact midpoint)
    val mid = LayeredTimeDomainProbeMarker("m", "Mid", 1.25, enabled = true, isReferenceBuffer = false)
    val midProj = projectProbeMarkerX(mid, totalLen, leftPx, widthPx)
    assertNotNull(midProj)
    assertEquals(0.5, midProj!!.normalizedFraction, 1e-12)
    assertEquals(250f, midProj.xPx, 1e-4f)

    // Right boundary x = 2.5
    val right = LayeredTimeDomainProbeMarker("r", "Right", 2.5, enabled = true, isAtRightDomainBoundary = true)
    val rightProj = projectProbeMarkerX(right, totalLen, leftPx, widthPx)
    assertNotNull(rightProj)
    assertEquals(1.0, rightProj!!.normalizedFraction, 1e-12)
    assertEquals(450f, rightProj.xPx, 1e-4f)

    // Out-of-domain markers are NEVER clamped to boundaries.
    val negative = LayeredTimeDomainProbeMarker("neg", "Neg", -0.01, enabled = true)
    val beyond = LayeredTimeDomainProbeMarker("hi", "High", 2.51, enabled = true)
    assertNull(projectProbeMarkerX(negative, totalLen, leftPx, widthPx))
    assertNull(projectProbeMarkerX(beyond, totalLen, leftPx, widthPx))

    // Non-finite positions are safely ignored.
    listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { bad ->
      val m = LayeredTimeDomainProbeMarker("bad_$bad", "Bad", bad, enabled = true)
      assertNull(projectProbeMarkerX(m, totalLen, leftPx, widthPx))
    }

    // Unresolved / invalid geometry statuses are NEVER projected even if numeric coordinate is in range.
    val outStatus = LayeredTimeDomainProbeMarker(
      id = "out",
      label = "Out",
      positionMeters = 1.0,
      enabled = false,
      resolutionStatus = LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN,
    )
    val invalidGeom = LayeredTimeDomainProbeMarker(
      id = "inv",
      label = "Invalid",
      positionMeters = 1.0,
      enabled = false,
      resolutionStatus = LayeredTimeDomainProbeResolutionStatus.INVALID_GEOMETRY,
    )
    assertNull(projectProbeMarkerX(outStatus, totalLen, leftPx, widthPx))
    assertNull(projectProbeMarkerX(invalidGeom, totalLen, leftPx, widthPx))

    // Invalid domain/canvas extents return null cleanly.
    assertNull(projectProbeMarkerX(mid, 0.0, leftPx, widthPx))
    assertNull(projectProbeMarkerX(mid, Double.NaN, leftPx, widthPx))
    assertNull(projectProbeMarkerX(mid, totalLen, leftPx, 0f))

    // Batch helper filters invalid entries and preserves order.
    val projected = projectProbeMarkers(listOf(left, negative, outStatus, mid, beyond, right), totalLen, leftPx, widthPx)
    assertEquals(listOf("l", "m", "r"), projected.map { it.marker.id })
  }

  @Test
  fun projection_isIndependentOfDisplayGain() {
    val (lowState, lowSnap) = createStateAndSnapshot(displayGain = 0.25)
    val (highState, highSnap) = createStateAndSnapshot(displayGain = 5.0)
    val marker = LayeredTimeDomainProbeMarker("p1", "Mic", 1.25, enabled = true, isReferenceBuffer = false)

    val pLow = projectProbeMarkerX(marker, lowState.parameters.totalComputationalLengthMeters, 28f, 300f)
    val pHigh = projectProbeMarkerX(marker, highState.parameters.totalComputationalLengthMeters, 28f, 300f)
    assertEquals(pLow, pHigh)
    assertEquals(lowSnap.stepCount, highSnap.stepCount)
  }

  @Test
  fun defaultEmptyMarkerList_leavesVisualizationAndDuctDescriptionUnchanged() {
    val (uiState, snapshot) = createStateAndSnapshot()
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualization(uiState = uiState, snapshot = snapshot)
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_duct_canvas").assertExists()
    composeTestRule.onNodeWithTag("layered_td_probe_overlay_legend").assertDoesNotExist()
    val desc = contentDescriptionOf("layered_td_duct_canvas")
    assertTrue(!desc.contains("probe marker"))
  }

  @Test
  fun singleAndMultipleMarkers_exposeStatesRegionsInterfacesBoundariesAndUnits() {
    val (uiState, snapshot) = createStateAndSnapshot(interiorCount = 2) // total L = 3.0 m
    val markers = listOf(
      LayeredTimeDomainProbeMarker(
        id = "b_left",
        label = "Inlet",
        positionMeters = 0.0,
        enabled = true,
        regionIndex = 0,
        regionLabel = "Left",
        isReferenceBuffer = true,
        isAtLeftDomainBoundary = true,
      ),
      LayeredTimeDomainProbeMarker(
        id = "ref_mid",
        label = "Buffer Mic",
        positionMeters = 0.5,
        enabled = true,
        regionIndex = 0,
        regionLabel = "Left",
        isReferenceBuffer = true,
      ),
      LayeredTimeDomainProbeMarker(
        id = "iface_0",
        label = "Interface",
        positionMeters = 1.0,
        enabled = true,
        regionIndex = 1,
        regionLabel = "Layer 1",
        isReferenceBuffer = false,
        isAtMaterialInterface = true,
        interfaceIndex = 0,
      ),
      LayeredTimeDomainProbeMarker(
        id = "phys_off",
        label = "Core Off",
        positionMeters = 1.75,
        enabled = false,
        regionIndex = 2,
        regionLabel = "Layer 2",
        isReferenceBuffer = false,
      ),
      LayeredTimeDomainProbeMarker(
        id = "b_right",
        label = "Outlet",
        positionMeters = 3.0,
        enabled = true,
        regionIndex = 3,
        regionLabel = "Right",
        isReferenceBuffer = true,
        isAtRightDomainBoundary = true,
      ),
    )

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualization(
            uiState = uiState,
            snapshot = snapshot,
            probeMarkers = markers,
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_probe_overlay_legend").assertExists()
    val ductDesc = contentDescriptionOf("layered_td_duct_canvas")
    assertTrue(ductDesc.contains("5 probe marker(s) overlaid on duct"))

    assertTrue(contentDescriptionOf("layered_td_probe_marker_b_left").contains("left domain boundary"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_b_left").contains("0.000 m"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_ref_mid").contains("reference buffer"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_iface_0").contains("exact material interface 0"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_phys_off").contains("physical layer"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_phys_off").contains("disabled"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_b_right").contains("right domain boundary"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_b_right").contains("3.000 m"))
  }

  @Test
  fun duplicateLabelsInvalidGeometryOutOfDomainAndNonFiniteMarkers_keepStableIdsAndRenderAt320dp() {
    val (uiState, snapshot) = createStateAndSnapshot(interiorCount = 1) // total L = 2.5 m
    val markers = listOf(
      LayeredTimeDomainProbeMarker(id = "dup_1", label = "Mic", positionMeters = 0.4, enabled = true, isReferenceBuffer = true),
      LayeredTimeDomainProbeMarker(id = "dup_2", label = "Mic", positionMeters = 1.25, enabled = true, isReferenceBuffer = false),
      LayeredTimeDomainProbeMarker(
        id = "out_1",
        label = "Past End",
        positionMeters = 4.2,
        enabled = false,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN,
      ),
      LayeredTimeDomainProbeMarker(
        id = "bad_geom",
        label = "Corrupt",
        positionMeters = 1.0,
        enabled = false,
        resolutionStatus = LayeredTimeDomainProbeResolutionStatus.INVALID_GEOMETRY,
      ),
      LayeredTimeDomainProbeMarker(
        id = "nan_pos",
        label = "NaN Probe",
        positionMeters = Double.NaN,
        enabled = true,
      ),
    )

    composeTestRule.setContent {
      FieldLabTheme {
        Box(modifier = Modifier.width(320.dp)) {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            LayeredTimeDomainVisualization(
              uiState = uiState,
              snapshot = snapshot,
              probeMarkers = markers,
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    val ductDesc = contentDescriptionOf("layered_td_duct_canvas")
    assertTrue("Only 2 valid probes may be overlaid: $ductDesc", ductDesc.contains("2 probe marker(s) overlaid on duct"))
    assertTrue("3 invalid probes must be reported omitted: $ductDesc", ductDesc.contains("3 unresolved or out-of-domain probe(s) omitted"))

    // Duplicate labels remain uniquely addressable by stable probe ID.
    assertTrue(contentDescriptionOf("layered_td_probe_marker_dup_1").contains("id dup_1"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_dup_2").contains("id dup_2"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_out_1").contains("OUT_OF_DOMAIN"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_out_1").contains("not plotted on duct"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_bad_geom").contains("INVALID_GEOMETRY"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_nan_pos").contains("non-finite position"))
    assertTrue(contentDescriptionOf("layered_td_probe_marker_nan_pos").contains("not plotted on duct"))

    val canvasSize = composeTestRule.onNodeWithTag("layered_td_duct_canvas").fetchSemanticsNode().size
    assertTrue(canvasSize.width > 0 && canvasSize.height > 0)
  }

  @Test
  fun singleEnabledMarker_rendersWithoutAlteringUnderlyingState() {
    val (uiState, snapshot) = createStateAndSnapshot()
    val beforeP = snapshot.pressureCopy()
    val marker = LayeredTimeDomainProbeMarker(
      id = "solo",
      label = "Solo Probe",
      positionMeters = 1.25,
      enabled = true,
      regionIndex = 1,
      regionLabel = "Layer 1",
      isReferenceBuffer = false,
    )
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualization(
            uiState = uiState,
            snapshot = snapshot,
            probeMarkers = listOf(marker),
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    val desc = contentDescriptionOf("layered_td_probe_marker_solo")
    assertTrue(desc.contains("Solo Probe") && desc.contains("id solo") && desc.contains("1.250 m"))
    assertTrue(desc.contains("physical layer") && desc.contains("enabled"))
    assertTrue(beforeP.contentEquals(snapshot.pressureCopy()))
  }
}
