package com.example.ui.optics

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
class Batch47OpticsWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun opticsWorkspace_batch47WaveOpticsAndAdvancedGroupsRenderCleanly() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Optics))
    stack.navigateToTarget(CurriculumLaunchTarget.Optics(OpticsMode.FRESNEL_DIFFRACTION))
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    // Remaining O-C modes inside WAVE_OPTICS.
    composeTestRule.onNodeWithTag("optics_group_wave_optics").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    listOf(
      "optics_mode_chip_o49" to "o49_fresnel_content",
      "optics_mode_chip_o50" to "o50_fraunhofer_content",
      "optics_mode_chip_o54" to "o54_resolving_content",
      "optics_mode_chip_o55" to "o55_rayleigh_content",
      "optics_mode_chip_o59" to "o59_birefringence_content",
      "optics_mode_chip_o60" to "o60_double_refraction_content",
      "optics_mode_chip_o61" to "o61_optical_activity_content",
    ).forEach { (chip, stage) ->
      composeTestRule.onNodeWithTag(chip).performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(stage).assertIsDisplayed()
    }

    // New O-D cluster inside ADVANCED ("Lasers & Beams").
    composeTestRule.onNodeWithTag("optics_group_advanced").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    listOf(
      "optics_mode_chip_o73" to "o73_resonator_content",
      "optics_mode_chip_o75" to "o75_gaussian_beam_content",
      "optics_mode_chip_o76" to "o76_divergence_content",
    ).forEach { (chip, stage) ->
      composeTestRule.onNodeWithTag(chip).performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(stage).assertIsDisplayed()
    }
  }

  @Test
  fun opticsLaunchTarget_o73OpensLaserResonatorsAndReturnsToCurriculumOD() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("O", "O-D")))
    stack.navigateToTarget(CurriculumLaunchTarget.Optics(OpticsMode.LASER_RESONATORS))

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("o73_resonator_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_back_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Curriculum("O", "O-D"), stack.current)
  }
}
