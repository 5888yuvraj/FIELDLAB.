package com.example.ui.optics

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.FieldLabRoot
import com.example.curriculum.CurriculumLaunchTarget
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class Batch43OpticsWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun opticsWorkspace_filtersSearchesEmptyStateAndSwitchesAllModes() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Optics))
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("optics_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("o5_reflection_laws_content").assertIsDisplayed()

    // Group filter switches to Refraction and exposes O14 / O17.
    composeTestRule.onNodeWithTag("optics_group_refraction").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("optics_mode_chip_o14").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("o14_snells_law_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("optics_mode_chip_o17").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("o17_critical_angle_content").assertIsDisplayed()

    // Switch back to All and open O6, O10.
    composeTestRule.onNodeWithTag("optics_group_all").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("optics_mode_chip_o6").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("o6_plane_mirror_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("optics_mode_chip_o10").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("o10_spherical_mirror_content").assertIsDisplayed()

    // Search shows empty state on unmatched query and resets cleanly.
    composeTestRule.onNodeWithTag("optics_search_toggle_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("optics_search_input").performTextInput("zzzzquantum")
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("optics_search_empty_state").assertIsDisplayed()

    composeTestRule.onNodeWithTag("optics_empty_reset_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("optics_mode_chip_o5").assertIsDisplayed()
  }

  @Test
  @Config(sdk = [36], qualifiers = "w840dp-h600dp-xxhdpi")
  fun opticsWorkspace_rendersDockedInspectorOnWideLayout() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Optics))
    stack.navigateToTarget(CurriculumLaunchTarget.Optics(OpticsMode.CRITICAL_ANGLE))

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    assertEquals(FieldLabRoute.Optics, stack.current)
    composeTestRule.onNodeWithTag("optics_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("o17_critical_angle_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("optics_inspector_panel").assertIsDisplayed()
    composeTestRule.onNodeWithTag("optics_inspector_open_button").assertDoesNotExist()

    composeTestRule.onNodeWithTag("optics_inspector_tab_measurements").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("optics_inspector_tab_theory").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("optics_inspector_panel").assertIsDisplayed()
  }

  @Test
  fun opticsLaunchTarget_opensExactModeAndPopsBackToCurriculum() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("O", "O-A")))
    stack.navigateToTarget(CurriculumLaunchTarget.Optics(OpticsMode.SPHERICAL_MIRROR))

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("o10_spherical_mirror_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_back_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Curriculum("O", "O-A"), stack.current)
  }
}
