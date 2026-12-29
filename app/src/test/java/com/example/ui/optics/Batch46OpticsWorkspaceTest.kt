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
class Batch46OpticsWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun opticsWorkspace_waveOpticsGroupRendersAllNineModesCleanly() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Optics))
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("optics_group_wave_optics").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()

    listOf(
      "optics_mode_chip_o39" to "o39_wavefront_content",
      "optics_mode_chip_o40" to "o40_huygens_content",
      "optics_mode_chip_o42" to "o42_ydse_content",
      "optics_mode_chip_o43" to "o43_coherence_content",
      "optics_mode_chip_o44" to "o44_fringe_width_content",
      "optics_mode_chip_o45" to "o45_thin_film_content",
      "optics_mode_chip_o46" to "o46_newtons_rings_content",
      "optics_mode_chip_o47" to "o47_michelson_content",
      "optics_mode_chip_o53" to "o53_grating_content",
    ).forEach { (chip, stage) ->
      composeTestRule.onNodeWithTag(chip).performClick()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag(stage).assertIsDisplayed()
    }
  }

  @Test
  fun opticsLaunchTarget_o47OpensMichelsonAndReturnsToCurriculum() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("O", "O-C")))
    stack.navigateToTarget(CurriculumLaunchTarget.Optics(OpticsMode.MICHELSON_INTERFEROMETER))

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("o47_michelson_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_back_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Curriculum("O", "O-C"), stack.current)
  }
}
