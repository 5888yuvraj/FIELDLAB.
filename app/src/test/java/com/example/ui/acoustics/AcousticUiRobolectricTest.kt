package com.example.ui.acoustics

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.example.FieldLabModule
import com.example.FieldLabRoot
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import com.example.physics.acoustics.AcousticBoundaryConditions
import com.example.physics.acoustics.AcousticEndCondition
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
import kotlin.math.abs

/**
 * Robolectric + Compose UI test suite verifying Stage 6S top-level module integration,
 * staggered-grid visualization contracts, profiles, boundaries, probe mapping, medium validation,
 * playback/CFL safeguards, energy/intensity telemetry, and lifecycle frame-loop disposal.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class AcousticUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun clickTag(tag: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
  }

  @Test
  fun test01_02_03_04_05_topLevelModuleNavigationAndExclusivity() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot()
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // 1. Home Dashboard is the default launch destination with all three branch cards visible.
    composeTestRule.onNodeWithTag("home_dashboard_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_electromagnetism").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_oscillations").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_acoustics").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_screen").assertDoesNotExist()
    composeTestRule.onNodeWithTag("oscillations_screen").assertDoesNotExist()

    // 2. Oscillations remains functional after adding Acoustics.
    clickTag("home_card_oscillations")
    composeTestRule.onNodeWithTag("oscillations_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_mode_wave_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_screen").assertDoesNotExist()

    // 3. Returning Home and opening Acoustics shows Acoustics exclusively.
    clickTag("app_shell_home_button")
    clickTag("home_card_acoustics")
    composeTestRule.onNodeWithTag("acoustics_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustic_duct_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustic_pressure_graph").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustic_velocity_graph").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_screen").assertDoesNotExist()

    // 4. Returning from Acoustics to Electromagnetism works cleanly.
    clickTag("app_shell_back_button")
    clickTag("home_card_electromagnetism")
    composeTestRule.onNodeWithTag("electromagnetism_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_screen").assertDoesNotExist()
    composeTestRule.onNodeWithTag("oscillations_screen").assertDoesNotExist()

    // 5. Returning to Oscillations preserves existing behavior.
    clickTag("app_shell_home_button")
    clickTag("home_card_oscillations")
    composeTestRule.onNodeWithTag("oscillations_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
  }

  @Test
  fun test06_07_08_initialProfilesEquilibriumAndGaussianDirection() {
    val controller = AcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(controller = controller)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // All three initial profile chips exist.
    composeTestRule.onNodeWithTag("acoustic_profile_equilibrium").assertExists()
    composeTestRule.onNodeWithTag("acoustic_profile_gaussian").assertExists()
    composeTestRule.onNodeWithTag("acoustic_profile_mode").assertExists()

    // Equilibrium initializes zero pressure and zero velocity everywhere.
    clickTag("acoustic_profile_equilibrium")
    assertEquals(AcousticProfileType.EQUILIBRIUM, controller.uiState.value.profileType)
    assertEquals(0.0, controller.uiState.value.maxAbsPressurePa, 0.0)
    assertEquals(0.0, controller.uiState.value.maxAbsVelocityMPerS, 0.0)
    assertEquals(0.0, controller.uiState.value.energy.totalEnergy, 0.0)

    // Gaussian pulse initializes correct pressure and velocity sign for Right vs Left direction.
    clickTag("acoustic_profile_gaussian")
    clickTag("acoustic_dir_right")
    val pR = controller.engine.pressureCopy()
    val uR = controller.engine.velocityCopy()
    val midFace = controller.engine.cellCount / 2
    assertTrue("Right pulse should have positive pressure", pR.maxOrNull()!! > 10.0)
    assertTrue("Right pulse should have positive center velocity", uR[midFace] > 0.0)

    clickTag("acoustic_dir_left")
    val uL = controller.engine.velocityCopy()
    assertTrue("Left pulse should have negative center velocity", uL[midFace] < 0.0)
    assertEquals(-uR[midFace], uL[midFace], 1e-12)
  }

  @Test
  fun test09_10_normalModeUsesEngineDataAndRigidRigidZeroIsStatic() {
    val controller = AcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(controller = controller)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    clickTag("acoustic_profile_mode")
    assertEquals(AcousticProfileType.NORMAL_MODE, controller.uiState.value.profileType)
    assertEquals(0 until controller.engine.cellCount, controller.uiState.value.validModeRange)

    // Mode 1 matches Stage 6R descriptor directly.
    val expectedMode1 = controller.engine.parameters.describeMode(1)
    assertEquals(expectedMode1, controller.uiState.value.selectedModeDescriptor)
    assertNotNull(expectedMode1.periodSeconds)

    // Stepping down to Rigid–Rigid n = 0 displays static uniform pressure notice.
    clickTag("acoustic_mode_prev")
    assertEquals(0, controller.uiState.value.modeNumber)
    val mode0 = controller.uiState.value.selectedModeDescriptor!!
    assertTrue(mode0.isStaticUniformMode)
    assertEquals(0.0, mode0.angularFrequencyRadS, 0.0)
    assertEquals(0.0, mode0.frequencyHz, 0.0)
    assertNull(mode0.periodSeconds)
    composeTestRule.onNodeWithTag("acoustic_static_mode_notice").assertExists()

    // Confirm uniform pressure and zero velocity in engine.
    val p0 = controller.uiState.value.pulseAmplitudePa
    assertEquals(p0, controller.engine.pressureAt(0), 1e-12)
    assertEquals(p0, controller.engine.pressureAt(controller.engine.cellCount - 1), 1e-12)
    assertEquals(0.0, controller.engine.maxAbsVelocity(), 0.0)
  }

  @Test
  fun test11_12_allFourBoundariesSelectableAndReinitializeSafely() {
    val controller = AcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(controller = controller)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Advance before changing boundaries to confirm time resets.
    assertTrue(controller.stepExplicit(0.001))
    assertTrue(controller.uiState.value.simulationTime > 0.0)

    // Open–Open
    clickTag("acoustic_left_open")
    clickTag("acoustic_right_open")
    assertEquals(AcousticBoundaryConditions.OPEN_OPEN, controller.uiState.value.boundaryConditions)
    assertEquals(0.0, controller.uiState.value.simulationTime, 0.0)
    assertEquals(0L, controller.uiState.value.stepCount)
    assertEquals(1..controller.engine.cellCount, controller.uiState.value.validModeRange)

    // Open–Rigid
    clickTag("acoustic_right_rigid")
    assertEquals(AcousticBoundaryConditions.OPEN_RIGID, controller.uiState.value.boundaryConditions)

    // Rigid–Open
    clickTag("acoustic_left_rigid")
    clickTag("acoustic_right_open")
    assertEquals(AcousticBoundaryConditions.RIGID_OPEN, controller.uiState.value.boundaryConditions)

    // Rigid–Rigid
    clickTag("acoustic_right_rigid")
    assertEquals(AcousticBoundaryConditions.RIGID_RIGID, controller.uiState.value.boundaryConditions)
    assertEquals(0 until controller.engine.cellCount, controller.uiState.value.validModeRange)
  }

  @Test
  fun test13_14_15_16_staggeredCellCenterPressureFaceVelocityAndOpenEndIntegrity() {
    val controller = AcousticController(
      initialProfile = AcousticProfileType.NORMAL_MODE,
      initialModeNumber = 1,
    )
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(controller = controller)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // 13 & 14. Buffers match exact N cell-center pressures and N+1 face velocities from engine.
    val expectedP = controller.engine.pressureCopy()
    val expectedU = controller.engine.velocityCopy()
    assertEquals(controller.engine.cellCount, controller.renderPressureBuffer.size)
    assertEquals(controller.engine.faceCount, controller.renderVelocityBuffer.size)
    assertArrayEquals(expectedP, controller.renderPressureBuffer, 0.0)
    assertArrayEquals(expectedU, controller.renderVelocityBuffer, 0.0)

    // 16. Rigid endpoint particle velocity remains zero after stepping.
    assertTrue(controller.stepExplicit(0.001))
    assertEquals(0.0, controller.engine.velocityAt(0), 0.0)
    assertEquals(0.0, controller.engine.velocityAt(controller.engine.cellCount), 0.0)

    // 15. Open endpoint pressure release does NOT force adjacent cell-center p_0 or p_{N-1} to zero.
    assertTrue(controller.setBoundaryConditions(AcousticBoundaryConditions.OPEN_OPEN))
    val p0 = controller.renderPressureBuffer[0]
    val pLast = controller.renderPressureBuffer[controller.engine.cellCount - 1]
    assertTrue("Adjacent cell center p_0 must remain nonzero for open-open mode 1 (got $p0)", abs(p0) > 0.1)
    assertTrue("Adjacent cell center p_{N-1} must remain nonzero for open-open mode 1 (got $pLast)", abs(pLast) > 0.1)
  }

  @Test
  fun test17_probeMapsToValidStaggeredIndices() {
    val controller = AcousticController()
    assertTrue(controller.setProbeNormalizedPosition(0.0))
    var probe = controller.uiState.value.probe
    assertEquals(0, probe.pressureCellIndex)
    assertEquals(0, probe.velocityFaceIndex)
    assertEquals(controller.engine.parameters.cellCenterPositionAt(0), probe.pressureCellPositionMeters, 1e-15)
    assertEquals(0.0, probe.velocityFacePositionMeters, 1e-15)

    assertTrue(controller.setProbeNormalizedPosition(1.0))
    probe = controller.uiState.value.probe
    assertEquals(controller.engine.cellCount - 1, probe.pressureCellIndex)
    assertEquals(controller.engine.cellCount, probe.velocityFaceIndex)
    assertEquals(controller.engine.parameters.lengthMeters, probe.velocityFacePositionMeters, 1e-15)

    assertFalse(controller.setProbePositionMeters(-0.1))
    assertFalse(controller.setProbePositionMeters(controller.engine.parameters.lengthMeters + 1.0))
    assertFalse(controller.setProbeNormalizedPosition(Double.NaN))
  }

  @Test
  fun test18_19_mediumAndDuctControlsUpdateAndRejectInvalid() {
    val controller = AcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(controller = controller)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Select Water-like preset (index 2).
    clickTag("acoustic_medium_preset_2")
    assertEquals(1000.0, controller.uiState.value.densityKgPerM3, 1e-12)
    assertEquals(1500.0, controller.uiState.value.soundSpeedMPerS, 1e-12)
    assertEquals(2.25e9, controller.uiState.value.bulkModulusPa, 1e-3)
    assertEquals(1.5e6, controller.uiState.value.characteristicImpedance, 1e-6)

    // Invalid parameters rejected without corrupting active engine.
    val beforeParams = controller.engine.parameters
    assertFalse(controller.applyParameters(densityKgPerM3 = -2.0))
    assertNotNull(controller.uiState.value.errorMessage)
    assertEquals(beforeParams, controller.engine.parameters)

    assertFalse(controller.applyParameters(soundSpeedMPerS = Double.NaN))
    assertEquals(beforeParams, controller.engine.parameters)

    assertFalse(controller.applyParameters(lengthMeters = 0.0))
    assertEquals(beforeParams, controller.engine.parameters)

    assertFalse(controller.applyParameters(cellCount = 1))
    assertEquals(beforeParams, controller.engine.parameters)

    // Valid cell preset clears error and updates grid.
    clickTag("acoustic_cells_preset_120")
    assertEquals(120, controller.uiState.value.cellCount)
    assertEquals(121, controller.uiState.value.faceCount)
    assertNull(controller.uiState.value.errorMessage)
  }

  @Test
  fun test20_21_22_23_playbackCflRejectionAndEnergyIntensityTelemetry() {
    val controller = AcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(controller = controller)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Start and advance frames cleanly.
    clickTag("acoustic_start_button")
    assertEquals(AcousticPlaybackState.RUNNING, controller.uiState.value.playbackState)
    controller.onAnimationFrame(1_000_000_000L)
    controller.onAnimationFrame(1_016_000_000L)
    val tRunning = controller.uiState.value.simulationTime
    assertTrue("Simulation time must advance while running", tRunning > 0.0)

    // 20. Pause prevents advancement.
    clickTag("acoustic_pause_button")
    assertEquals(AcousticPlaybackState.PAUSED, controller.uiState.value.playbackState)
    val pausedSnap = controller.engine.snapshot()
    controller.onAnimationFrame(1_032_000_000L)
    assertEquals(pausedSnap, controller.engine.snapshot())

    // 21. Resume continues from exact paused state.
    clickTag("acoustic_resume_button")
    assertEquals(AcousticPlaybackState.RUNNING, controller.uiState.value.playbackState)
    controller.onAnimationFrame(1_050_000_000L)
    controller.onAnimationFrame(1_066_000_000L)
    assertTrue(controller.uiState.value.simulationTime > pausedSnap.timeSeconds)

    // 24. Energy & intensity measurements match Stage 6R engine directly (flush telemetry via pause).
    clickTag("acoustic_pause_button")
    val engineEnergy = controller.engine.energy()
    assertEquals(engineEnergy, controller.uiState.value.energy)
    val probeIdx = controller.uiState.value.probe.velocityFaceIndex
    val intenArr = controller.engine.intensityCopy()
    val powerArr = controller.engine.powerCopy()
    assertEquals(intenArr[probeIdx], controller.uiState.value.probe.intensityWPerM2, 0.0)
    assertEquals(powerArr[probeIdx], controller.uiState.value.probe.powerWatts, 0.0)

    // 23. CFL / 256-substep rejection shows warning and preserves state atomically.
    val beforeReject = controller.engine.snapshot()
    val excessiveDt = controller.engine.parameters.maxStableSubstepDt * (MAX_INTERNAL_SUBSTEPS + 5.0)
    assertFalse(controller.stepExplicit(excessiveDt))
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(beforeReject, controller.engine.snapshot())
    assertEquals(AcousticPlaybackState.PAUSED, controller.uiState.value.playbackState)
    assertNotNull(controller.uiState.value.numericalWarning)
    composeTestRule.onNodeWithTag("acoustic_numerical_warning").assertExists()

    // 22. Reset restores initial conditions and clears warning.
    clickTag("acoustic_reset_button")
    assertEquals(AcousticPlaybackState.READY, controller.uiState.value.playbackState)
    assertEquals(0.0, controller.uiState.value.simulationTime, 0.0)
    assertEquals(0L, controller.uiState.value.stepCount)
    assertNull(controller.uiState.value.numericalWarning)
  }

  @Test
  fun test25_26_switchingModulesAndDisposalStopAcousticFrameLoop() {
    val showAcoustics = mutableStateOf(true)
    val controller = AcousticController()
    controller.start()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (showAcoustics.value) {
          AcousticsScreen(controller = controller)
        }
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(controller.uiState.value.isFrameLoopActive)
    composeTestRule.onNodeWithTag("acoustics_screen").assertIsDisplayed()

    // Disposal stops active frame loop immediately and prevents subsequent frame advancement.
    showAcoustics.value = false
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
    assertFalse(controller.uiState.value.isFrameLoopActive)
    val timeAfterDispose = controller.engine.simulationTime
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(timeAfterDispose, controller.engine.simulationTime, 0.0)

    // Re-attaching restarts the single frame loop cleanly with generation-token protection.
    showAcoustics.value = true
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("acoustics_screen").assertIsDisplayed()
    assertTrue(controller.uiState.value.isFrameLoopActive)

    // Verify top-level module enum contains all current modules.
    assertEquals(
      listOf(
        FieldLabModule.ELECTROMAGNETISM,
        FieldLabModule.OSCILLATIONS,
        FieldLabModule.ACOUSTICS,
        FieldLabModule.OPTICS,
        FieldLabModule.MECHANICS,
        FieldLabModule.GRAVITATION,
      ),
      FieldLabModule.entries,
    )
  }

  @Test
  fun test27_educationPanelExpandsAndCollapses() {
    val controller = AcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(controller = controller)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("acoustic_education_content").assertDoesNotExist()
    clickTag("acoustic_education_toggle")
    composeTestRule.onNodeWithTag("acoustic_education_content").assertExists()
    clickTag("acoustic_education_toggle")
    composeTestRule.mainClock.advanceTimeBy(600L)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("acoustic_education_content").assertDoesNotExist()
  }
}
