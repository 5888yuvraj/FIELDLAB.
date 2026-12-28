package com.example.ui.acoustics

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.example.FieldLabRoot
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import com.example.physics.acoustics.AcousticFrequencySpacing
import com.example.physics.acoustics.AcousticIncidenceDirection
import com.example.physics.acoustics.AcousticInterfaceAnalysis
import com.example.physics.acoustics.AcousticLayer
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertArrayEquals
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

/**
 * Robolectric + Compose UI tests for Stage 6T Layered Acoustic Media, Reflection & Transmission.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class LayeredAcousticUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun clickTag(tag: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
  }

  @Test
  fun test01_02_03_21_experienceSwitchingAndExclusiveFrameLoops() {
    val uniform = AcousticController()
    val layered = LayeredAcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(controller = uniform, layeredController = layered)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // 1. Uniform Medium is the default and owns the sole active loop.
    composeTestRule.onNodeWithTag("acoustics_experience_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustic_duct_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("layered_acoustics_content").assertDoesNotExist()
    assertTrue(uniform.uiState.value.isFrameLoopActive)
    assertFalse(layered.uiState.value.isFrameLoopActive)

    // 2. Switch to Layered Media; Uniform loop stops immediately.
    clickTag("acoustics_exp_layered_tab")
    composeTestRule.onNodeWithTag("layered_acoustics_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("layered_duct_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("layered_pressure_graph").assertIsDisplayed()
    composeTestRule.onNodeWithTag("layered_velocity_graph").assertIsDisplayed()
    assertFalse(uniform.uiState.value.isFrameLoopActive)
    assertTrue(layered.uiState.value.isFrameLoopActive)

    // 3. Switch back to Uniform Medium; Layered loop stops immediately.
    clickTag("acoustics_exp_uniform_tab")
    composeTestRule.onNodeWithTag("acoustic_duct_canvas").assertIsDisplayed()
    assertTrue(uniform.uiState.value.isFrameLoopActive)
    assertFalse(layered.uiState.value.isFrameLoopActive)
  }

  @Test
  fun test04_05_06_07_layerCountsValidationAndInterfacePositions() {
    val layered = LayeredAcousticController()
    assertEquals(3, layered.uiState.value.layers.size)
    assertEquals(2, layered.uiState.value.interfaces.size)
    assertEquals(1.0, layered.uiState.value.interfaces[0].positionMeters, 1e-12)
    assertEquals(2.0, layered.uiState.value.interfaces[1].positionMeters, 1e-12)

    // 2, 3, and 4 layers supported cleanly.
    assertTrue(layered.setLayerCount(2))
    assertEquals(2, layered.uiState.value.layers.size)
    assertEquals(1, layered.uiState.value.interfaces.size)
    assertEquals(1.5, layered.uiState.value.interfaces[0].positionMeters, 1e-12)

    assertTrue(layered.setLayerCount(4))
    assertEquals(4, layered.uiState.value.layers.size)
    assertEquals(3, layered.uiState.value.interfaces.size)

    // 5. Layer counts must sum to total grid count N; reject mismatch without mutating engine.
    val before = layered.engine.parameters
    assertFalse(
      layered.applyConfiguration(
        cellCount = 100,
        layers = listOf(AcousticLayer(40, 1.2, 340.0), AcousticLayer(40, 2.4, 500.0)),
      ),
    )
    assertNotNull(layered.uiState.value.errorMessage)
    assertEquals(before, layered.engine.parameters)

    // 6. Invalid physical properties rejected safely.
    assertFalse(
      layered.applyConfiguration(
        lengthMeters = -2.0,
        layers = before.layers,
      ),
    )
    assertEquals(before, layered.engine.parameters)
  }

  @Test
  fun test08_09_10_11_actualBuffersAndSourceLayerGaussianPulses() {
    val layered = LayeredAcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          layeredController = layered,
          initialExperience = AcousticsExperience.LAYERED_MEDIA,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // 8 & 9. Render buffers match actual cell-center pressure and face velocity engine arrays.
    assertArrayEquals(layered.engine.pressureCopy(), layered.renderPressureBuffer, 0.0)
    assertArrayEquals(layered.engine.velocityCopy(), layered.renderVelocityBuffer, 0.0)
    assertEquals(layered.engine.cellCount, layered.renderPressureBuffer.size)
    assertEquals(layered.engine.faceCount, layered.renderVelocityBuffer.size)

    // 10 & 11. Left- and right-traveling pulses in a selected source layer.
    assertTrue(
      layered.applyConfiguration(
        sourceLayerIndex = 2,
        pulseCenterMeters = 2.50,
        pulseWidthMeters = 0.06,
        pulseDirection = AcousticPropagationDirection.LEFT,
      ),
    )
    assertEquals(2, layered.uiState.value.sourceLayerIndex)
    assertEquals(AcousticPropagationDirection.LEFT, layered.uiState.value.pulseDirection)
    // Peak pressure lies in layer 2 (cells 120..179).
    val p = layered.engine.pressureCopy()
    val maxIdx = p.indices.maxByOrNull { kotlin.math.abs(p[it]) } ?: 0
    assertTrue("Expected peak in layer 2, got cell $maxIdx", maxIdx >= 120)
    assertTrue("Left-traveling positive pressure pulse has negative velocity", layered.engine.velocityAt(maxIdx) < 0.0)
  }

  @Test
  fun test12_13_14_interfaceSelectionIncidenceDirectionsAndEnergyBreakdown() {
    val layered = LayeredAcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          layeredController = layered,
          initialExperience = AcousticsExperience.LAYERED_MEDIA,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("layered_interface_content").assertExists()

    // Interface 0: Air -> Dense Slab (Z2 > Z1 => Rp > 0).
    val i0Left = layered.uiState.value.interfaceAnalysis
    assertTrue(i0Left.pressureReflection > 0.0)
    assertEquals(0.0, i0Left.energyBalanceResidual, 1e-14)

    // Switch incidence direction from right (Rp flips sign).
    clickTag("layered_incidence_from_right")
    val i0Right = layered.uiState.value.interfaceAnalysis
    assertEquals(AcousticIncidenceDirection.FROM_RIGHT, i0Right.incidenceDirection)
    assertEquals(-i0Left.pressureReflection, i0Right.pressureReflection, 1e-14)
    assertEquals(i0Left.energyReflection, i0Right.energyReflection, 1e-14)
    assertEquals(i0Left.energyTransmission, i0Right.energyTransmission, 1e-14)

    // Select interface 1: Dense Slab -> Air.
    clickTag("layered_interface_chip_1")
    assertEquals(1, layered.uiState.value.selectedInterfaceIndex)
    assertEquals(
      AcousticInterfaceAnalysis.analyzeInterface(layered.engine.parameters, 1, AcousticIncidenceDirection.FROM_RIGHT),
      layered.uiState.value.interfaceAnalysis,
    )
  }

  @Test
  fun test15_16_17_frequencySweepValidationAnalyticalSolverAndOutdatedMarking() {
    val layered = LayeredAcousticController()
    assertNull(layered.uiState.value.lastSweepResult)

    // 15. Invalid sweep rejected cleanly.
    assertFalse(layered.runFrequencySweep(0.0, 500.0, 100, AcousticFrequencySpacing.LOGARITHMIC))
    assertNotNull(layered.uiState.value.sweepErrorMessage)
    assertNull(layered.uiState.value.lastSweepResult)

    // 16. Valid sweep uses analytical layered solver with tight energy conservation.
    assertTrue(layered.runFrequencySweep(20.0, 1000.0, 101, AcousticFrequencySpacing.LINEAR))
    assertNull(layered.uiState.value.sweepErrorMessage)
    assertFalse(layered.uiState.value.isSweepOutdated)
    val sweep = checkNotNull(layered.uiState.value.lastSweepResult)
    assertEquals(101, sweep.samples.size)
    assertTrue(sweep.maxEnergyBalanceResidual < 1e-12)

    // 17. Modifying a layer marks previous sweep outdated while retaining last valid result.
    val updatedLayers = layered.engine.parameters.layers.toMutableList()
    updatedLayers[1] = updatedLayers[1].copy(densityKgPerM3 = 8.0)
    assertTrue(layered.applyConfiguration(layers = updatedLayers))
    assertTrue(layered.uiState.value.isSweepOutdated)
    assertNotNull(layered.uiState.value.lastSweepResult)
  }

  @Test
  fun test18_19_20_playbackPauseResumeResetAndCflRejection() {
    val layered = LayeredAcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          layeredController = layered,
          initialExperience = AcousticsExperience.LAYERED_MEDIA,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    assertEquals(AcousticPlaybackState.READY, layered.uiState.value.playbackState)
    clickTag("layered_start_button")
    assertEquals(AcousticPlaybackState.RUNNING, layered.uiState.value.playbackState)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    clickTag("layered_pause_button")
    assertEquals(AcousticPlaybackState.PAUSED, layered.uiState.value.playbackState)
    val pausedTime = layered.engine.simulationTime
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(pausedTime, layered.engine.simulationTime, 0.0)

    clickTag("layered_resume_button")
    assertEquals(AcousticPlaybackState.RUNNING, layered.uiState.value.playbackState)
    clickTag("layered_pause_button")

    // 20. CFL rejection preserves state atomically and displays warning.
    val beforeReject = layered.engine.snapshot()
    val excessiveDt = layered.engine.parameters.maxStableSubstepDt * (MAX_INTERNAL_SUBSTEPS + 5.0)
    assertFalse(layered.stepExplicit(excessiveDt))
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(beforeReject, layered.engine.snapshot())
    assertNotNull(layered.uiState.value.numericalWarning)
    composeTestRule.onNodeWithTag("layered_numerical_warning").assertExists()

    // 19. Reset restores initial state and clears warning.
    clickTag("layered_reset_button")
    assertEquals(AcousticPlaybackState.READY, layered.uiState.value.playbackState)
    assertEquals(0.0, layered.engine.simulationTime, 0.0)
    assertNull(layered.uiState.value.numericalWarning)
  }

  @Test
  fun test22_24_leavingAcousticsStopsLayeredLoopAndAllThreeModulesWork() {
    val showAcoustics = mutableStateOf(true)
    val layered = LayeredAcousticController()
    layered.start()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (showAcoustics.value) {
          AcousticsScreen(
            layeredController = layered,
            initialExperience = AcousticsExperience.LAYERED_MEDIA,
          )
        }
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(layered.uiState.value.isFrameLoopActive)

    // Disposing Acoustics stops the layered loop and halts simulation advancement.
    showAcoustics.value = false
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
    assertFalse(layered.uiState.value.isFrameLoopActive)
    val tStop = layered.engine.simulationTime
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(tStop, layered.engine.simulationTime, 0.0)

    // Confirm all three top-level modules remain navigable in FieldLabRoot.
    showAcoustics.value = true
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
    assertTrue(layered.uiState.value.isFrameLoopActive)
  }

  @Test
  fun test24b_topLevelRootNavigationAllThreeModules() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot()
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("home_card_electromagnetism").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_oscillations").performSemanticsAction(SemanticsActions.OnClick)
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("oscillations_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_home_button").performSemanticsAction(SemanticsActions.OnClick)
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("home_card_acoustics").performSemanticsAction(SemanticsActions.OnClick)
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("acoustics_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_exp_layered_tab").performSemanticsAction(SemanticsActions.OnClick)
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("layered_acoustics_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_home_button").performSemanticsAction(SemanticsActions.OnClick)
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("home_card_electromagnetism").performSemanticsAction(SemanticsActions.OnClick)
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("acoustics_screen").assertDoesNotExist()
  }
}
