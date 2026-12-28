package com.example.ui.acoustics

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.FieldLabRoot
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
class AcousticsWorkspaceRedesignTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun settleSheetAnimation() {
    repeat(30) {
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
    }
  }

  @Test
  fun portraitOpensFromHomeDashboardWithRedesignedChromeAndHiddenInspector() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot()
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("home_card_acoustics").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("app_shell_top_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_experience_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_exp_uniform_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_exp_layered_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_exp_layered_td_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_header_status_badge").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_theory_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_inspector_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_telemetry_strip").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustic_duct_canvas").assertIsDisplayed()

    composeTestRule.onNodeWithTag("acoustics_inspector_panel").assertDoesNotExist()
  }

  @Test
  fun switchingExperiencesPreservesExclusiveFrameLoopsAndSpecializedCanvases() {
    val uniform = AcousticController()
    val layered = LayeredAcousticController()
    val timeDomain = LayeredTimeDomainController()
    val probeSession = LayeredTimeDomainProbeSession(controller = timeDomain)
    try {
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          AcousticsScreen(
            controller = uniform,
            layeredController = layered,
            layeredTimeDomainController = timeDomain,
            layeredTimeDomainProbeSession = probeSession,
          )
        }
      }
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }

      assertTrue(uniform.uiState.value.isFrameLoopActive)
      assertFalse(layered.uiState.value.isFrameLoopActive)
      assertFalse(timeDomain.uiState.value.isFrameLoopActive)
      composeTestRule.onNodeWithTag("acoustic_duct_canvas").assertIsDisplayed()

      // Switch to Layered Media.
      composeTestRule.onNodeWithTag("acoustics_exp_layered_tab").performClick()
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
      assertFalse(uniform.uiState.value.isFrameLoopActive)
      assertTrue(layered.uiState.value.isFrameLoopActive)
      assertFalse(timeDomain.uiState.value.isFrameLoopActive)
      composeTestRule.onNodeWithTag("layered_duct_canvas").assertIsDisplayed()

      // Switch to Time-Domain.
      composeTestRule.onNodeWithTag("acoustics_exp_layered_td_tab").performClick()
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
      assertFalse(uniform.uiState.value.isFrameLoopActive)
      assertFalse(layered.uiState.value.isFrameLoopActive)
      assertTrue(timeDomain.uiState.value.isFrameLoopActive)
      composeTestRule.onNodeWithTag("layered_td_duct_card").assertIsDisplayed()

      // Switch back to Uniform Medium.
      composeTestRule.onNodeWithTag("acoustics_exp_uniform_tab").performClick()
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
      assertTrue(uniform.uiState.value.isFrameLoopActive)
      assertFalse(layered.uiState.value.isFrameLoopActive)
      assertFalse(timeDomain.uiState.value.isFrameLoopActive)
      composeTestRule.onNodeWithTag("acoustic_duct_canvas").assertIsDisplayed()
    } finally {
      probeSession.dispose()
      layered.cancelActiveSweep()
    }
  }

  @Test
  fun portraitInspectorSheetQuickTransportAndTelemetryShortcutKeepLoopActive() {
    val uniform = AcousticController()
    val layered = LayeredAcousticController()
    val timeDomain = LayeredTimeDomainController()
    val probeSession = LayeredTimeDomainProbeSession(controller = timeDomain)
    try {
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          AcousticsScreen(
            controller = uniform,
            layeredController = layered,
            layeredTimeDomainController = timeDomain,
            layeredTimeDomainProbeSession = probeSession,
          )
        }
      }
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }

      // Open Theory via header button -> loop stays active.
      composeTestRule.onNodeWithTag("acoustics_theory_button").performClick()
      settleSheetAnimation()
      composeTestRule.onNodeWithTag("acoustics_inspector_panel").assertIsDisplayed()
      composeTestRule.onNodeWithTag("acoustics_inspector_theory_content").assertIsDisplayed()
      assertTrue(uniform.uiState.value.isFrameLoopActive)

      // Measurements tab shows live readouts.
      composeTestRule.onNodeWithTag("acoustics_inspector_tab_measurements").performClick()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag("acoustics_inspector_measurements_content").assertIsDisplayed()

      // Controls tab drives real controller playback transitions.
      composeTestRule.onNodeWithTag("acoustics_inspector_tab_controls").performClick()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag("acoustics_inspector_controls_content").assertIsDisplayed()

      assertEquals(AcousticPlaybackState.READY, uniform.uiState.value.playbackState)
      composeTestRule.onNodeWithTag("acoustics_insp_start_button").performClick()
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
      assertEquals(AcousticPlaybackState.RUNNING, uniform.uiState.value.playbackState)

      composeTestRule.onNodeWithTag("acoustics_insp_pause_button").performClick()
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
      assertEquals(AcousticPlaybackState.PAUSED, uniform.uiState.value.playbackState)

      composeTestRule.onNodeWithTag("acoustics_insp_reset_button").performClick()
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
      assertEquals(AcousticPlaybackState.READY, uniform.uiState.value.playbackState)

      // Close sheet -> active loop remains alive.
      composeTestRule.onNodeWithTag("acoustics_inspector_close_button").performClick()
      settleSheetAnimation()
      composeTestRule.onNodeWithTag("acoustics_inspector_panel").assertDoesNotExist()
      assertTrue(uniform.uiState.value.isFrameLoopActive)

      // Clicking live telemetry strip opens directly to Measurements.
      composeTestRule.onNodeWithTag("acoustics_telemetry_strip").performClick()
      settleSheetAnimation()
      composeTestRule.onNodeWithTag("acoustics_inspector_panel").assertIsDisplayed()
      composeTestRule.onNodeWithTag("acoustics_inspector_measurements_content").assertIsDisplayed()
    } finally {
      probeSession.dispose()
      layered.cancelActiveSweep()
    }
  }

  @Test
  @Config(sdk = [36], qualifiers = "w840dp-h600dp-xxhdpi")
  fun wideLandscapeDocksInspectorPaneAndUpdatesWithExperienceSelection() {
    val uniform = AcousticController()
    val layered = LayeredAcousticController()
    val timeDomain = LayeredTimeDomainController()
    val probeSession = LayeredTimeDomainProbeSession(controller = timeDomain)
    try {
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          AcousticsScreen(
            controller = uniform,
            layeredController = layered,
            layeredTimeDomainController = timeDomain,
            layeredTimeDomainProbeSession = probeSession,
          )
        }
      }
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }

      composeTestRule.onNodeWithTag("acoustics_inspector_panel").assertIsDisplayed()
      composeTestRule.onNodeWithTag("acoustics_inspector_theory_content").assertIsDisplayed()
      composeTestRule.onNodeWithTag("acoustics_inspector_button").assertDoesNotExist()
      composeTestRule.onNode(hasText("Linearized 1D Acoustics"), useUnmergedTree = true).assertIsDisplayed()

      // Switch to Layered Media -> docked Theory equations update.
      composeTestRule.onNodeWithTag("acoustics_exp_layered_tab").performClick()
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
      composeTestRule.onNode(
        hasText("Normal-Incidence Interface Scattering"),
        useUnmergedTree = true,
      ).assertIsDisplayed()

      // Telemetry strip jumps docked pane directly to Measurements.
      composeTestRule.onNodeWithTag("acoustics_telemetry_strip").performClick()
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
      composeTestRule.onNodeWithTag("acoustics_inspector_measurements_content").assertIsDisplayed()

      // Switch to Time-Domain and back to Theory via header icon.
      composeTestRule.onNodeWithTag("acoustics_exp_layered_td_tab").performClick()
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
      composeTestRule.onNodeWithTag("acoustics_theory_button").performClick()
      repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
      composeTestRule.onNode(
        hasText("Relaxation Transient Solver"),
        useUnmergedTree = true,
      ).assertIsDisplayed()
    } finally {
      probeSession.dispose()
      layered.cancelActiveSweep()
    }
  }
}
