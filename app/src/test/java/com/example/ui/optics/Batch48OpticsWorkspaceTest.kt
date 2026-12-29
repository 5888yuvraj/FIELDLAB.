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
class Batch48OpticsWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun opticsWorkspace_allFifteenBatch48ModesRenderCleanlyAcrossGroups() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Optics))
    stack.navigateToTarget(CurriculumLaunchTarget.Optics(OpticsMode.FOURIER_OPTICS))
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    // Cluster A: Fourier & Holography (WAVE_OPTICS)
    composeTestRule.onNodeWithTag("optics_group_wave_optics").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    listOf(
      "optics_mode_chip_o67" to "o67_fourier_content",
      "optics_mode_chip_o68" to "o68_spatial_filter_content",
      "optics_mode_chip_o69" to "o69_holography_content",
    ).forEach { (chip, stage) ->
      composeTestRule.onNodeWithTag(chip).performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(stage).assertIsDisplayed()
    }

    // Cluster B: Laser Physics (ADVANCED)
    composeTestRule.onNodeWithTag("optics_group_advanced").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    listOf(
      "optics_mode_chip_o70" to "o70_laser_fundamentals_content",
      "optics_mode_chip_o71" to "o71_stimulated_emission_content",
      "optics_mode_chip_o72" to "o72_population_inversion_content",
      "optics_mode_chip_o74" to "o74_laser_modes_content",
    ).forEach { (chip, stage) ->
      composeTestRule.onNodeWithTag(chip).performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(stage).assertIsDisplayed()
    }

    // Clusters C & D: Nonlinear, Ultrafast, Quantum & Trapping (QUANTUM_NONLINEAR)
    composeTestRule.onNodeWithTag("optics_group_quantum_nonlinear").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    listOf(
      "optics_mode_chip_o77" to "o77_nonlinear_content",
      "optics_mode_chip_o78" to "o78_shg_content",
      "optics_mode_chip_o79" to "o79_kerr_content",
      "optics_mode_chip_o80" to "o80_ultrafast_content",
      "optics_mode_chip_o81" to "o81_quantum_optics_content",
      "optics_mode_chip_o82" to "o82_photon_stats_content",
      "optics_mode_chip_o83" to "o83_single_photon_content",
      "optics_mode_chip_o84" to "o84_optical_trapping_content",
    ).forEach { (chip, stage) ->
      composeTestRule.onNodeWithTag(chip).performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(stage).assertIsDisplayed()
    }
  }

  @Test
  fun opticsLaunchTarget_o84OpensOpticalTrappingAndReturnsToCurriculumOD() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("O", "O-D")))
    stack.navigateToTarget(CurriculumLaunchTarget.Optics(OpticsMode.OPTICAL_TRAPPING))

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("o84_optical_trapping_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_back_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Curriculum("O", "O-D"), stack.current)
  }
}
