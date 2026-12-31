package com.example.ui.waves

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.FieldLabRoot
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class OscillationsWorkspaceRedesignTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun settleSheetAnimation() {
    repeat(30) {
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
    }
  }

  @Test
  fun modeCatalogCoversAll68ModesWithUniqueTags() {
    assertEquals(97, OscillationsMode.entries.size)
    assertEquals(97, OSCILLATIONS_MODE_CATALOG.size)
    assertEquals(
      OscillationsMode.entries.toSet(),
      OSCILLATIONS_MODE_CATALOG.map { it.mode }.toSet(),
    )
    assertEquals(
      OSCILLATIONS_MODE_CATALOG.size,
      OSCILLATIONS_MODE_CATALOG.map { it.testTag }.toSet().size,
    )
    assertEquals(
      OSCILLATIONS_MODE_CATALOG.size,
      OSCILLATIONS_MODE_CATALOG.map { it.contentTestTag }.toSet().size,
    )
    assertTrue(OSCILLATIONS_CORE_QUICK_MODES.all { it in OscillationsMode.entries })
    assertEquals(5, OSCILLATIONS_CORE_QUICK_MODES.size)
  }

  @Test
  fun portraitOpensFromHomeDashboardWithRedesignedChromeAndCoreQuickStrip() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot()
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("home_card_oscillations").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("app_shell_top_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("osc_open_mode_picker_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("osc_theory_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("osc_inspector_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_mode_selector").assertIsDisplayed()

    // All 5 core quick-access tabs stay immediately accessible in the single row.
    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_mode_damped_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_mode_forced_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_mode_coupled_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_mode_wave_tab").assertIsDisplayed()

    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
    // Compact portrait keeps inspector hidden until opened.
    composeTestRule.onNodeWithTag("osc_inspector_panel").assertDoesNotExist()
  }

  @Test
  fun modeBrowserSearchesFiltersAndSwitchesAcrossCategoriesAndBack() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen()
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()

    // Open searchable 97-mode browser sheet.
    composeTestRule.onNodeWithTag("osc_open_mode_picker_button").performClick()
    settleSheetAnimation()
    composeTestRule.onNodeWithTag("osc_mode_browser_sheet").assertIsDisplayed()
    composeTestRule.onNode(
      hasText("97/97") and hasAnyAncestor(hasTestTag("osc_mode_browser_count")),
      useUnmergedTree = true,
    ).assertIsDisplayed()

    // Filter to Boundaries & Optics (5 modes) and search Polarization.
    composeTestRule.onNodeWithTag("osc_cat_boundaries").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNode(
      hasText("5/97") and hasAnyAncestor(hasTestTag("osc_mode_browser_count")),
      useUnmergedTree = true,
    ).assertIsDisplayed()

    composeTestRule.onNodeWithTag("osc_mode_search_input").performTextInput("polarization")
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNode(
      hasText("1/97") and hasAnyAncestor(hasTestTag("osc_mode_browser_count")),
      useUnmergedTree = true,
    ).assertIsDisplayed()

    // Select Polarization Lab -> closes sheet and activates W36 content.
    composeTestRule.onNodeWithTag("osc_browser_item_wave_polarization").performClick()
    settleSheetAnimation()
    composeTestRule.onNodeWithTag("osc_mode_browser_sheet").assertDoesNotExist()
    composeTestRule.onNodeWithTag("w36_wave_polarization_mode_content").assertIsDisplayed()

    // Switch via browser to a deeper oscillation mode (Beats).
    composeTestRule.onNodeWithTag("osc_open_mode_picker_button").performClick()
    settleSheetAnimation()
    composeTestRule.onNodeWithTag("osc_mode_search_input").performTextInput("beats")
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("osc_browser_item_beats").performClick()
    settleSheetAnimation()
    composeTestRule.onNodeWithTag("w19_beats_mode_content").assertIsDisplayed()

    // Quick strip switches straight back to SHM cleanly.
    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").performClick()
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
  }

  @Test
  fun portraitInspectorSheetSwitchesTabsAndLaunchesModeBrowser() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen()
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Header Theory icon opens inspector directly to Theory tab.
    composeTestRule.onNodeWithTag("osc_theory_button").performClick()
    settleSheetAnimation()
    composeTestRule.onNodeWithTag("osc_inspector_panel").assertIsDisplayed()
    composeTestRule.onNodeWithTag("osc_inspector_theory_content").assertIsDisplayed()

    // Switch to Measurements tab.
    composeTestRule.onNodeWithTag("osc_inspector_tab_measurements").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("osc_inspector_measurements_content").assertIsDisplayed()

    // Switch to Controls tab and open mode browser from inspector CTA.
    composeTestRule.onNodeWithTag("osc_inspector_tab_controls").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("osc_inspector_controls_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("osc_inspector_browse_modes_button").performClick()
    settleSheetAnimation()
    composeTestRule.onNodeWithTag("osc_inspector_panel").assertDoesNotExist()
    composeTestRule.onNodeWithTag("osc_mode_browser_sheet").assertIsDisplayed()
  }

  @Test
  @Config(sdk = [36], qualifiers = "w840dp-h600dp-xxhdpi")
  fun wideLandscapeDocksInspectorPaneAlongsideActiveMode() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen()
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Supporting pane renders docked beside simulation on wide screens (defaults to Theory equation context).
    composeTestRule.onNodeWithTag("osc_inspector_panel").assertIsDisplayed()
    composeTestRule.onNodeWithTag("osc_inspector_theory_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("osc_inspector_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()

    // Docked pane tabs switch cleanly between Controls and Measurements.
    composeTestRule.onNodeWithTag("osc_inspector_tab_controls").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("osc_inspector_controls_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("osc_inspector_tab_measurements").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("osc_inspector_measurements_content").assertIsDisplayed()

    // Header Theory icon switches docked pane directly back to Theory.
    composeTestRule.onNodeWithTag("osc_theory_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("osc_inspector_theory_content").assertIsDisplayed()
  }
}
