package com.example.ui.acoustics

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.LayeredRelaxationSnapshot
import com.example.physics.acoustics.LayeredRelaxationWaveEngine
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import com.example.ui.theme.FieldLabTheme
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1200dp-xxhdpi")
class LayeredTimeDomainVisualizationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun createEngineAndState(
    configuration: LayeredTimeDomainConfiguration = LayeredTimeDomainDefaults.defaultConfiguration(),
    displaySettings: LayeredTimeDomainDisplaySettings = LayeredTimeDomainDisplaySettings.DEFAULT,
    steps: Int = 0,
    dtSeconds: Double = 2.5e-5,
  ): Pair<LayeredTimeDomainUiState, LayeredRelaxationSnapshot> {
    val engine = LayeredRelaxationWaveEngine(
      parameters = configuration.parameters,
      initialState = configuration.buildInitialState(),
      maxCourantNumber = configuration.maxCourantNumber,
      maxInternalSubsteps = configuration.maxInternalSubsteps,
    )
    repeat(steps) {
      assertTrue(engine.step(dtSeconds))
    }
    val snap = engine.snapshot()
    val uiState = LayeredTimeDomainUiState.initial(
      configuration = configuration,
      initialSnapshot = snap,
      displaySettings = displaySettings,
    )
    return uiState to snap
  }

  private fun createConfigWithBoundaries(
    bc: RelaxationAcousticBoundaryConditions,
    interiorCount: Int = 1,
  ): LayeredTimeDomainConfiguration {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, 2.0e-4, "Air")
    val slab = AcousticRelaxationMaterial.singleRelaxation(4.0, 480.0, 0.2, 2.0e-4, "Slab")
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, 1.0, "Left Air"),
      interiorLayers = List(interiorCount) { idx ->
        LayeredRelaxationInteriorLayer(slab, 0.4 + 0.1 * idx, "Core ${idx + 1}")
      },
      rightReference = LayeredRelaxationReferenceBuffer(air, 1.0, "Right Air"),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = 30,
      interiorLayerCellCounts = List(interiorCount) { 20 },
      rightBufferCellCount = 30,
      boundaryConditions = bc,
    )
    val selection = if (bc.hasRadiatingEnd) {
      LayeredTimeDomainInitialStateSelection.GaussianPulse(
        amplitudePa = 18.0,
        centerMeters = 0.5,
        widthMeters = 0.06,
        direction = AcousticPropagationDirection.RIGHT,
        sourceRegionIndex = 0,
      )
    } else {
      LayeredTimeDomainInitialStateSelection.StandingWaveMode(
        modeNumber = 1,
        strainAmplitude = 1e-4,
      )
    }
    return LayeredTimeDomainConfiguration(params, selection)
  }

  private fun contentDescriptionOf(tag: String): String {
    val node = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
    return node.config[SemanticsProperties.ContentDescription].joinToString(" ")
  }

  @Test
  fun composesValidInitialState_showsAllPanelsUnitsAndDiagnostics() {
    val (uiState, snapshot) = createEngineAndState()
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualization(uiState = uiState, snapshot = snapshot)
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_visualization").assertExists()
    composeTestRule.onNodeWithTag("layered_td_header").assertExists()
    composeTestRule.onNodeWithTag("layered_td_duct_card").assertExists()
    composeTestRule.onNodeWithTag("layered_td_duct_canvas").assertExists()
    composeTestRule.onNodeWithTag("layered_td_pressure_card").assertExists()
    composeTestRule.onNodeWithTag("layered_td_pressure_canvas").assertExists()
    composeTestRule.onNodeWithTag("layered_td_velocity_card").assertExists()
    composeTestRule.onNodeWithTag("layered_td_velocity_canvas").assertExists()
    composeTestRule.onNodeWithTag("layered_td_energy_flux_card").assertExists()
    composeTestRule.onNodeWithTag("layered_td_net_flux_bar").assertExists()
    composeTestRule.onNodeWithTag("layered_td_data_warning").assertDoesNotExist()

    composeTestRule.onNodeWithTag("layered_td_pressure_peak").assertTextContains("Pa", substring = true)
    composeTestRule.onNodeWithTag("layered_td_velocity_peak").assertTextContains("m/s", substring = true)
    composeTestRule.onNodeWithTag("layered_td_net_flux_value").assertTextContains("W", substring = true)
  }

  @Test
  fun distinguishesReferenceBuffersFromPhysicalInteriorLayers() {
    val config = createConfigWithBoundaries(
      bc = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      interiorCount = 2,
    )
    val (uiState, snapshot) = createEngineAndState(configuration = config)
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualization(uiState = uiState, snapshot = snapshot)
        }
      }
    }
    composeTestRule.waitForIdle()

    val r0 = contentDescriptionOf("layered_td_region_chip_0")
    val r1 = contentDescriptionOf("layered_td_region_chip_1")
    val r2 = contentDescriptionOf("layered_td_region_chip_2")
    val r3 = contentDescriptionOf("layered_td_region_chip_3")

    assertTrue("Left buffer must be labeled as computational: $r0", r0.contains("Computational Buffer"))
    assertTrue("Interior 1 must be labeled as physical: $r1", r1.contains("Physical Layer"))
    assertTrue("Interior 2 must be labeled as physical: $r2", r2.contains("Physical Layer"))
    assertTrue("Right buffer must be labeled as computational: $r3", r3.contains("Computational Buffer"))

    // Verify exact interface locations (1.00 m, 1.40 m, 1.90 m).
    composeTestRule.onNodeWithTag("layered_td_interfaces_row")
      .assertTextContains("1.00 m", substring = true)
      .assertTextContains("1.40 m", substring = true)
      .assertTextContains("1.90 m", substring = true)

    val ductDesc = contentDescriptionOf("layered_td_duct_canvas")
    assertTrue(ductDesc.contains("2 hatched computational reference buffers"))
    assertTrue(ductDesc.contains("2 solid physical interior layers"))
  }

  @Test
  fun displaysAllBoundaryTypesDistinctlyAndQualifiesRadiatingAsApproximate() {
    val bcState = mutableStateOf(RelaxationAcousticBoundaryConditions.RIGID_RIGID)
    composeTestRule.setContent {
      val config = createConfigWithBoundaries(bcState.value)
      val (uiState, snap) = createEngineAndState(configuration = config)
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualization(uiState = uiState, snapshot = snap)
        }
      }
    }
    composeTestRule.waitForIdle()

    // 1. RIGID_RIGID
    assertTrue(contentDescriptionOf("layered_td_boundary_left").contains("Rigid (u = 0)"))
    assertTrue(contentDescriptionOf("layered_td_boundary_right").contains("Rigid (u = 0)"))
    composeTestRule.onNodeWithTag("layered_td_boundary_approx_note").assertDoesNotExist()

    // 2. OPEN_OPEN
    composeTestRule.runOnUiThread { bcState.value = RelaxationAcousticBoundaryConditions.OPEN_OPEN }
    composeTestRule.waitForIdle()
    assertTrue(contentDescriptionOf("layered_td_boundary_left").contains("Open (p′ = 0)"))
    assertTrue(contentDescriptionOf("layered_td_boundary_right").contains("Open (p′ = 0)"))
    composeTestRule.onNodeWithTag("layered_td_boundary_approx_note").assertDoesNotExist()

    // 3. RIGID_OPEN
    composeTestRule.runOnUiThread { bcState.value = RelaxationAcousticBoundaryConditions.RIGID_OPEN }
    composeTestRule.waitForIdle()
    assertTrue(contentDescriptionOf("layered_td_boundary_left").contains("Rigid (u = 0)"))
    assertTrue(contentDescriptionOf("layered_td_boundary_right").contains("Open (p′ = 0)"))
    composeTestRule.onNodeWithTag("layered_td_boundary_approx_note").assertDoesNotExist()

    // 4. RIGID_RADIATING
    composeTestRule.runOnUiThread { bcState.value = RelaxationAcousticBoundaryConditions.RIGID_RADIATING }
    composeTestRule.waitForIdle()
    assertTrue(contentDescriptionOf("layered_td_boundary_left").contains("Rigid (u = 0)"))
    assertTrue(contentDescriptionOf("layered_td_boundary_right").contains("Radiating ~approx."))
    composeTestRule.onNodeWithTag("layered_td_boundary_approx_note").assertExists()

    // 5. RADIATING_RADIATING
    composeTestRule.runOnUiThread { bcState.value = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING }
    composeTestRule.waitForIdle()
    assertTrue(contentDescriptionOf("layered_td_boundary_left").contains("Radiating ~approx."))
    assertTrue(contentDescriptionOf("layered_td_boundary_right").contains("Radiating ~approx."))
    composeTestRule.onNodeWithTag("layered_td_boundary_approx_note").assertExists()
  }

  @Test
  fun pressureAndVelocityPlotsRenderFromSuppliedSnapshotAndExactUnits() {
    val (uiState, snapshot) = createEngineAndState(steps = 12, dtSeconds = 2.5e-5)
    val plotData = buildLayeredTimeDomainPlotData(uiState.configuration, snapshot)

    assertTrue(plotData.hasRenderableFields)
    assertFalse(plotData.hasInvalidSamples)
    assertNull(plotData.unavailableReason)
    assertEquals(snapshot.cellCount, plotData.cellCentersM.size)
    assertEquals(snapshot.faceCount, plotData.facePositionsM.size)
    assertArrayEquals(snapshot.cellCentersCopy(), plotData.cellCentersM, 0.0)
    assertArrayEquals(snapshot.facePositionsCopy(), plotData.facePositionsM, 0.0)
    assertArrayEquals(snapshot.pressureCopy(), plotData.pressurePa, 0.0)
    assertArrayEquals(snapshot.velocityCopy(), plotData.velocityMPerS, 0.0)
    assertTrue(plotData.maxAbsPressurePa > 0.0)
    assertTrue(plotData.maxAbsVelocityMPerS > 0.0)
    assertTrue(plotData.fluxMetrics != null && plotData.fluxMetrics.isFinite)

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualization(uiState = uiState, snapshot = snapshot)
        }
      }
    }
    composeTestRule.waitForIdle()

    val expectedP = formatSiValue(plotData.maxAbsPressurePa, "Pa")
    val expectedU = formatSiValue(plotData.maxAbsVelocityMPerS, "m/s", 4)
    composeTestRule.onNodeWithTag("layered_td_pressure_peak").assertTextContains(expectedP, substring = true)
    composeTestRule.onNodeWithTag("layered_td_velocity_peak").assertTextContains(expectedU, substring = true)
  }

  @Test
  fun displayGain_changesOnlyVisualScaleWithoutAlteringPhysicalStateOrTelemetry() {
    val (baseState, snapshot) = createEngineAndState(steps = 8, dtSeconds = 2.5e-5)
    val pBefore = snapshot.pressureCopy()
    val uBefore = snapshot.velocityCopy()
    val energyBefore = snapshot.energy
    var gainState by mutableStateOf(0.5)

    composeTestRule.setContent {
      val state = baseState.copy(
        displaySettings = baseState.displaySettings.copy(displayGain = gainState),
      )
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualization(uiState = state, snapshot = snapshot)
        }
      }
    }
    composeTestRule.waitForIdle()

    val pPeakAtLow = composeTestRule.onNodeWithTag("layered_td_pressure_peak")
      .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    val uPeakAtLow = composeTestRule.onNodeWithTag("layered_td_velocity_peak")
      .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    val fluxAtLow = composeTestRule.onNodeWithTag("layered_td_net_flux_value")
      .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    val pScaleAtLow = composeTestRule.onNodeWithTag("layered_td_pressure_scale")
      .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    val uScaleAtLow = composeTestRule.onNodeWithTag("layered_td_velocity_scale")
      .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    composeTestRule.runOnUiThread { gainState = 2.5 }
    composeTestRule.waitForIdle()

    val pPeakAtHigh = composeTestRule.onNodeWithTag("layered_td_pressure_peak")
      .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    val uPeakAtHigh = composeTestRule.onNodeWithTag("layered_td_velocity_peak")
      .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    val fluxAtHigh = composeTestRule.onNodeWithTag("layered_td_net_flux_value")
      .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    val pScaleAtHigh = composeTestRule.onNodeWithTag("layered_td_pressure_scale")
      .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    val uScaleAtHigh = composeTestRule.onNodeWithTag("layered_td_velocity_scale")
      .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    // Visual display scale changed while physical readouts stayed identical.
    assertNotEquals(pScaleAtLow, pScaleAtHigh)
    assertNotEquals(uScaleAtLow, uScaleAtHigh)
    assertEquals(pPeakAtLow, pPeakAtHigh)
    assertEquals(uPeakAtLow, uPeakAtHigh)
    assertEquals(fluxAtLow, fluxAtHigh)
    composeTestRule.onNodeWithTag("layered_td_gain_badge").assertTextContains("2.50×", substring = true)

    assertArrayEquals(pBefore, snapshot.pressureCopy(), 0.0)
    assertArrayEquals(uBefore, snapshot.velocityCopy(), 0.0)
    assertEquals(energyBefore, snapshot.energy)
  }

  @Test
  fun missingAndMismatchedSnapshot_doesNotCrashAndShowsWarningBanner() {
    val (uiState, _) = createEngineAndState()
    val otherConfig = createConfigWithBoundaries(RelaxationAcousticBoundaryConditions.RIGID_RIGID, interiorCount = 2)
    val (_, mismatchedSnap) = createEngineAndState(configuration = otherConfig)
    var currentSnap by mutableStateOf<LayeredRelaxationSnapshot?>(null)

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualization(uiState = uiState, snapshot = currentSnap)
        }
      }
    }
    composeTestRule.waitForIdle()

    // Null snapshot.
    composeTestRule.onNodeWithTag("layered_td_data_warning")
      .assertExists()
      .assertTextContains("unavailable", substring = true)
    composeTestRule.onNodeWithTag("layered_td_net_flux_value")
      .assertTextContains("— W", substring = true)

    // Mismatched snapshot dimensions/BC.
    composeTestRule.runOnUiThread { currentSnap = mismatchedSnap }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("layered_td_data_warning")
      .assertExists()
      .assertTextContains("do not match", substring = true)
  }

  @Test
  fun invalidNonFiniteAndEmptyDisplayData_doesNotCrashComposition() {
    val (uiState, validSnap) = createEngineAndState()
    val corruptedData = buildLayeredTimeDomainPlotData(uiState.configuration, validSnap).copy(
      cellCentersM = doubleArrayOf(0.0, Double.NaN, 1.5, 2.5),
      facePositionsM = doubleArrayOf(0.0, 0.5, Double.POSITIVE_INFINITY, 2.0, 3.0),
      pressurePa = doubleArrayOf(10.0, Double.NaN, Double.NEGATIVE_INFINITY, -5.0),
      velocityMPerS = doubleArrayOf(0.01, Double.NaN, 0.02, Double.POSITIVE_INFINITY, -0.01),
      energyDensityJPerM3 = doubleArrayOf(-1.0, Double.NaN, 0.2, 0.1),
      dissipationRateWPerM3 = doubleArrayOf(Double.NaN, -0.5, 0.0, 0.1),
      fluxMetrics = LayeredTimeDomainFluxMetrics(
        leftIntensityWPerM2 = Double.NaN,
        rightIntensityWPerM2 = Double.POSITIVE_INFINITY,
        leftOutwardPowerW = Double.NaN,
        rightOutwardPowerW = Double.POSITIVE_INFINITY,
        netOutwardPowerW = Double.NaN,
        peakAbsInteriorIntensityWPerM2 = Double.NaN,
        cumulativeLeftOutflowJ = 0.0,
        cumulativeRightOutflowJ = 0.0,
        cumulativeOutflowJ = 0.0,
        cumulativeDissipationJ = 0.0,
        storedTotalEnergyJ = Double.NaN,
        kineticEnergyJ = 0.0,
        strainEnergyJ = 0.0,
        relaxationMemoryEnergyJ = 0.0,
        initialTotalEnergyJ = 0.0,
        relativeBalanceResidual = Double.NaN,
        isFinite = false,
      ),
      hasInvalidSamples = true,
    )

    val emptyData = corruptedData.copy(
      totalLengthMeters = 0.0,
      cellCentersM = DoubleArray(0),
      facePositionsM = DoubleArray(0),
      pressurePa = DoubleArray(0),
      velocityMPerS = DoubleArray(0),
      energyDensityJPerM3 = DoubleArray(0),
      dissipationRateWPerM3 = DoubleArray(0),
      fluxMetrics = null,
      unavailableReason = "Empty dataset",
    )

    var dataState by mutableStateOf(corruptedData)
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualizationContent(
            data = dataState,
            selectedRegionIndex = 0,
            displaySettings = LayeredTimeDomainDisplaySettings(
              displayGain = 1.0,
              showEnergyDensityOverlay = true,
              showDissipationOverlay = true,
              showVelocityArrows = true,
              showInterfaceMarkers = true,
            ),
            simulationTimeSeconds = Double.NaN,
            stepCount = 0L,
            playbackLabel = "PAUSED",
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("layered_td_data_warning").assertExists()
    composeTestRule.onNodeWithTag("layered_td_net_flux_value").assertTextContains("— W", substring = true)

    composeTestRule.runOnUiThread { dataState = emptyData }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("layered_td_data_warning").assertTextContains("Empty dataset", substring = true)
  }

  @Test
  fun renderingDoesNotMutateInputConfigurationSnapshotOrUiState() {
    val config = LayeredTimeDomainDefaults.defaultConfiguration()
    val (uiState, snapshot) = createEngineAndState(
      configuration = config,
      displaySettings = LayeredTimeDomainDisplaySettings(
        displayGain = 1.8,
        showEnergyDensityOverlay = true,
        showDissipationOverlay = true,
        showVelocityArrows = true,
        showInterfaceMarkers = true,
      ),
      steps = 15,
      dtSeconds = 2.5e-5,
    )
    val origState = uiState.copy()
    val origP = snapshot.pressureCopy()
    val origU = snapshot.velocityCopy()
    val origI = snapshot.intensityCopy()
    val origEnergy = snapshot.energy

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualization(uiState = uiState, snapshot = snapshot)
        }
      }
    }
    composeTestRule.waitForIdle()

    assertEquals(origState, uiState)
    assertEquals(config, uiState.configuration)
    assertArrayEquals(origP, snapshot.pressureCopy(), 0.0)
    assertArrayEquals(origU, snapshot.velocityCopy(), 0.0)
    assertArrayEquals(origI, snapshot.intensityCopy(), 0.0)
    assertEquals(origEnergy, snapshot.energy)
  }

  @Test
  fun accessibilitySemanticsExposeRegionsBoundariesPlotsAndEnergyFlux() {
    val (uiState, snapshot) = createEngineAndState(steps = 10, dtSeconds = 2.5e-5)
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainVisualization(uiState = uiState, snapshot = snapshot)
        }
      }
    }
    composeTestRule.waitForIdle()

    val pressureDesc = contentDescriptionOf("layered_td_pressure_canvas")
    val velocityDesc = contentDescriptionOf("layered_td_velocity_canvas")
    val fluxDesc = contentDescriptionOf("layered_td_energy_flux_card")

    assertTrue(pressureDesc.contains("Pascals") && pressureDesc.contains("meters"))
    assertTrue(velocityDesc.contains("meters per second") && velocityDesc.contains("staggered faces"))
    assertTrue(fluxDesc.contains("Net outward boundary energy flux") && fluxDesc.contains("W"))
  }

  @Test
  fun helperFunctions_computeDisplayedAmplitudeScaleAndFormatSiValueHandleEdgeCases() {
    val s1 = computeDisplayedAmplitudeScale(peakAbsSi = 20.0, floorSi = 1e-6, displayGain = 1.0)
    val s2 = computeDisplayedAmplitudeScale(peakAbsSi = 20.0, floorSi = 1e-6, displayGain = 2.0)
    assertEquals(20.0, s1, 1e-12)
    assertEquals(10.0, s2, 1e-12)

    assertTrue(abs(computeDisplayedAmplitudeScale(Double.NaN, 1e-6, Double.NaN) - 1e-6) < 1e-15)
    assertTrue(computeDisplayedAmplitudeScale(0.0, 0.0, 0.0) > 0.0)
    assertTrue(computeDisplayedAmplitudeScale(-5.0, 1e-6, Double.POSITIVE_INFINITY).isFinite())

    assertEquals("— Pa", formatSiValue(Double.NaN, "Pa"))
    assertEquals("— W", formatSiValue(Double.POSITIVE_INFINITY, "W"))
    assertTrue(formatSiValue(12.345, "Pa", 2).endsWith("Pa"))
    assertTrue(formatSiValue(0.00012, "J", 2).contains("e-04 J"))
  }
}
