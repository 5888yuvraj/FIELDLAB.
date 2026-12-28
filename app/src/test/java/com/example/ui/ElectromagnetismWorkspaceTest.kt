package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.FieldLabRoot
import com.example.physics.IntegratorType
import com.example.physics.InteractionTool
import com.example.physics.PresetId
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
class ElectromagnetismWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun portraitOpensFromHomeDashboardWithRedesignedWorkspaceChrome() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot()
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("home_card_electromagnetism").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("app_shell_top_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("electromagnetism_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("preset_cyclotron_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("em_theory_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("open_settings_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("em_active_tool_badge").assertIsDisplayed()
    composeTestRule.onNodeWithTag("object_count_badge").assertIsDisplayed()
    composeTestRule.onNodeWithTag("telemetry_hud_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("zoom_in_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("zoom_out_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("reset_camera_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tool_select_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("play_pause_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("step_frame_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("time_scale_slider").assertIsDisplayed()
    composeTestRule.onNodeWithTag("clear_trails_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("reset_preset_button").assertIsDisplayed()
    // Compact portrait keeps inspector closed until invoked.
    composeTestRule.onNodeWithTag("em_inspector_panel").assertDoesNotExist()
  }

  @Test
  fun presetsToolsAndPlaybackControlsPreserveSimulationBehavior() {
    val vm = SandboxViewModel()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        SandboxScreen(viewModel = vm, applySystemBarsPadding = false)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Preset switching updates ViewModel and engine state.
    composeTestRule.onNodeWithTag("preset_velocity_selector_button").performScrollTo().performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(PresetId.VELOCITY_SELECTOR, vm.uiState.value.activePreset)
    assertEquals(3, vm.uiState.value.snapshot.activeParticleCount)

    composeTestRule.onNodeWithTag("preset_dipole_button").performScrollTo().performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(PresetId.ELECTRIC_DIPOLE_SLINGSHOT, vm.uiState.value.activePreset)
    assertEquals(2, vm.engine.pointCharges.size)

    // Tool switching preserves activeTool state.
    composeTestRule.onNodeWithTag("tool_launch_button").performScrollTo().performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(InteractionTool.LAUNCH_PARTICLE, vm.uiState.value.activeTool)

    composeTestRule.onNodeWithTag("tool_delete_button").performScrollTo().performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(InteractionTool.DELETE, vm.uiState.value.activeTool)

    // Playback pause, step, and reset preserve deterministic simulation behavior.
    assertTrue(vm.uiState.value.isRunning)
    composeTestRule.onNodeWithTag("play_pause_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(vm.uiState.value.isRunning)

    val beforeSteps = vm.uiState.value.snapshot.stepCount
    composeTestRule.onNodeWithTag("step_frame_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(beforeSteps + 1L, vm.uiState.value.snapshot.stepCount)

    composeTestRule.onNodeWithTag("reset_preset_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(0L, vm.uiState.value.snapshot.stepCount)
  }

  private fun settleSheetAnimation() {
    repeat(30) {
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
    }
  }

  @Test
  fun portraitInspectorSheetOpensDirectlyToControlsMeasurementsAndTheory() {
    val vm = SandboxViewModel()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        SandboxScreen(viewModel = vm, applySystemBarsPadding = false)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Theory entry point opens directly to Theory tab.
    composeTestRule.onNodeWithTag("em_theory_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(vm.uiState.value.showSettingsSheet)
    settleSheetAnimation()
    composeTestRule.onNodeWithTag("em_inspector_panel").assertExists()
    composeTestRule.onNodeWithTag("em_inspector_panel").assertIsDisplayed()
    composeTestRule.onNodeWithTag("em_inspector_theory_content").assertIsDisplayed()

    // Switch to Measurements tab.
    composeTestRule.onNodeWithTag("em_inspector_tab_measurements").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("em_inspector_measurements_content").assertIsDisplayed()

    // Switch to Controls tab and verify integrator + overlay toggle update state.
    composeTestRule.onNodeWithTag("em_inspector_tab_controls").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("em_inspector_controls_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("integrator_rk4_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(IntegratorType.RK4, vm.uiState.value.integrator)

    val eGridBefore = vm.uiState.value.showEFieldGrid
    composeTestRule.onNodeWithTag("toggle_e_grid_switch").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(!eGridBefore, vm.uiState.value.showEFieldGrid)

    // Close inspector cleanly.
    composeTestRule.onNodeWithTag("em_inspector_close_button").performClick()
    settleSheetAnimation()
    assertFalse(vm.uiState.value.showSettingsSheet)
    composeTestRule.onNodeWithTag("em_inspector_panel").assertDoesNotExist()

    // Tapping live telemetry strip opens directly to Measurements tab.
    composeTestRule.onNodeWithTag("telemetry_hud_card").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(vm.uiState.value.showSettingsSheet)
    settleSheetAnimation()
    composeTestRule.onNodeWithTag("em_inspector_measurements_content").assertIsDisplayed()
  }

  @Test
  @Config(sdk = [36], qualifiers = "w840dp-h600dp-xxhdpi")
  fun wideLandscapeDocksInspectorAlongsideCanvas() {
    val vm = SandboxViewModel()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        SandboxScreen(viewModel = vm, applySystemBarsPadding = false)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Supporting pane renders persistently beside canvas on wide windows.
    composeTestRule.onNodeWithTag("em_inspector_panel").assertIsDisplayed()
    composeTestRule.onNodeWithTag("em_inspector_controls_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("open_settings_button").assertDoesNotExist()

    // Header Theory icon switches docked pane straight to Theory without covering canvas.
    composeTestRule.onNodeWithTag("em_theory_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("em_inspector_theory_content").assertIsDisplayed()

    // Telemetry strip switches docked pane straight to Measurements.
    composeTestRule.onNodeWithTag("telemetry_hud_card").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("em_inspector_measurements_content").assertIsDisplayed()
  }
}
