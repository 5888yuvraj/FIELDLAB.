package com.example.ui.optics

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
@Config(sdk = [36], qualifiers = "w840dp-h600dp-xxhdpi")
class Batch44OpticsWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun opticsWorkspace_lensesGroupAndExtendedModesRenderCleanly() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Optics))
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Refraction group extended concepts (O15, O16, O18, O19).
    composeTestRule.onNodeWithTag("optics_group_refraction").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    listOf(
      "optics_mode_chip_o15" to "o15_apparent_depth_content",
      "optics_mode_chip_o16" to "o16_tir_app_content",
      "optics_mode_chip_o18" to "o18_optical_fibre_content",
      "optics_mode_chip_o19" to "o19_dispersion_content",
    ).forEach { (chip, stage) ->
      composeTestRule.onNodeWithTag(chip).performClick()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag(stage).assertIsDisplayed()
    }

    // Lenses group concepts (O21-O26).
    composeTestRule.onNodeWithTag("optics_group_lenses").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    listOf(
      "optics_mode_chip_o21" to "o21_convex_lens_content",
      "optics_mode_chip_o22" to "o22_concave_lens_content",
      "optics_mode_chip_o23" to "o23_lens_formula_content",
      "optics_mode_chip_o24" to "o24_lens_makers_content",
      "optics_mode_chip_o25" to "o25_lens_power_content",
      "optics_mode_chip_o26" to "o26_lens_combo_content",
    ).forEach { (chip, stage) ->
      composeTestRule.onNodeWithTag(chip).performClick()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag(stage).assertIsDisplayed()
    }
  }

  @Test
  fun opticsLaunchTarget_o26OpensLensCombinationAndReturnsToCurriculum() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("O", "O-B")))
    stack.navigateToTarget(CurriculumLaunchTarget.Optics(OpticsMode.LENS_COMBINATION))

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("o26_lens_combo_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_back_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Curriculum("O", "O-B"), stack.current)
  }
}
