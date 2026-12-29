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
class Batch45OpticsWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun opticsWorkspace_aberrationsAndInstrumentsRenderCleanly() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Optics))
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Lenses group additions (O28, O29, O38).
    composeTestRule.onNodeWithTag("optics_group_lenses").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    listOf(
      "optics_mode_chip_o28" to "o28_chromatic_content",
      "optics_mode_chip_o29" to "o29_spherical_content",
      "optics_mode_chip_o38" to "o38_abcd_content",
    ).forEach { (chip, stage) ->
      composeTestRule.onNodeWithTag(chip).performClick()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag(stage).assertIsDisplayed()
    }

    // Instruments group (O30, O31, O33, O34, O35, O36, O37).
    composeTestRule.onNodeWithTag("optics_group_instruments").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    listOf(
      "optics_mode_chip_o30" to "o30_microscope_content",
      "optics_mode_chip_o31" to "o31_telescope_content",
      "optics_mode_chip_o33" to "o33_reflector_content",
      "optics_mode_chip_o34" to "o34_eye_content",
      "optics_mode_chip_o35" to "o35_vision_content",
      "optics_mode_chip_o36" to "o36_camera_content",
      "optics_mode_chip_o37" to "o37_projector_content",
    ).forEach { (chip, stage) ->
      composeTestRule.onNodeWithTag(chip).performClick()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag(stage).assertIsDisplayed()
    }
  }

  @Test
  fun opticsLaunchTarget_o38OpensAbcdMatrixAndReturnsToCurriculum() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("O", "O-B")))
    stack.navigateToTarget(CurriculumLaunchTarget.Optics(OpticsMode.ABCD_RAY_TRACING))

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("o38_abcd_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_back_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Curriculum("O", "O-B"), stack.current)
  }
}
