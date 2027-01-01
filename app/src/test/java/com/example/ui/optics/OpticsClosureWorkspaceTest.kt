package com.example.ui.optics

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1024dp-h915dp-xxhdpi")
class OpticsClosureWorkspaceTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun opticsCatalog_containsAll86UniqueCurriculumModes() {
    val ids = OpticsMode.entries.map { it.curriculumId }
    assertEquals(86, ids.size)
    assertEquals(86, ids.toSet().size)
    (1..86).forEach { n ->
      assertTrue("Missing O$n in OpticsMode", ids.contains("O$n"))
    }
  }

  @Test
  fun closureFundamentalsAndMirrors_renderRepairedStagesAndResetButton() {
    composeRule.setContent {
      FieldLabTheme {
        OpticsScreen(initialMode = OpticsMode.NATURE_OF_LIGHT, launchKey = "remed_fund")
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("optics_closure_stage_o1").assertIsDisplayed()
    composeRule.onNodeWithTag("optics_closure_reset_button").performScrollTo().assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    val checks = listOf(
      "optics_mode_chip_o2" to "optics_closure_stage_o2",
      "optics_mode_chip_o3" to "optics_closure_stage_o3",
      "optics_mode_chip_o4" to "optics_closure_stage_o4",
      "optics_mode_chip_o7" to "optics_closure_stage_o7",
      "optics_mode_chip_o8" to "optics_closure_stage_o8",
      "optics_mode_chip_o9" to "optics_closure_stage_o9",
      "optics_mode_chip_o11" to "optics_closure_stage_o11",
      "optics_mode_chip_o12" to "optics_closure_stage_o12",
      "optics_mode_chip_o27" to "optics_closure_stage_o27",
      "optics_mode_chip_o32" to "optics_closure_stage_o32",
    )
    checks.forEach { (chipTag, stageTag) ->
      composeRule.onNodeWithTag(chipTag).performScrollTo().performClick()
      composeRule.waitForIdle()
      composeRule.onNodeWithTag(stageTag).assertIsDisplayed()
      composeRule.onNodeWithTag("optics_strip_metric_0").assertIsDisplayed()
    }
  }

  @Test
  fun closureWavePolarizationAndAdvanced_renderRepairedStagesAndControls() {
    composeRule.setContent {
      FieldLabTheme {
        OpticsScreen(initialMode = OpticsMode.DIFFRACTION_OF_LIGHT, launchKey = "remed_wave")
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("optics_closure_stage_o48").assertIsDisplayed()
    composeRule.onNodeWithTag("o48_a").assertIsDisplayed()

    val checks = listOf(
      "optics_mode_chip_o51" to "optics_closure_stage_o51",
      "optics_mode_chip_o56" to "optics_closure_stage_o56",
      "optics_mode_chip_o63" to "optics_closure_stage_o63",
      "optics_mode_chip_o65" to "optics_closure_stage_o65",
      "optics_mode_chip_o66" to "optics_closure_stage_o66",
    )
    checks.forEach { (chipTag, stageTag) ->
      composeRule.onNodeWithTag(chipTag).performScrollTo().performClick()
      composeRule.waitForIdle()
      composeRule.onNodeWithTag(stageTag).assertIsDisplayed()
      composeRule.onNodeWithTag("optics_strip_metric_0").assertIsDisplayed()
    }

    // Verify O66 temporal plot renders alongside spatial plot and R slider exists.
    composeRule.onNodeWithTag("optics_closure_stage_o66_temporal").assertIsDisplayed()
    composeRule.onNodeWithTag("o66_r").performScrollTo().assertIsDisplayed()

    // Switch back to O56 and confirm Unpolarized state renders isotropic ensemble text.
    composeRule.onNodeWithTag("optics_mode_chip_o56").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("o56_kind_unpolarized").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("optics_closure_stage_o56").assertIsDisplayed()
    composeRule.onNodeWithText("isotropic equal-weight E-field orientations (DoP = 0)", substring = true).assertIsDisplayed()
  }

  @Test
  fun closureO85O86AndO27Glass_renderProperly() {
    composeRule.setContent {
      FieldLabTheme {
        OpticsScreen(initialMode = OpticsMode.METAMATERIALS_NRI, launchKey = "o86_test")
      }
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("optics_closure_stage_o86").assertIsDisplayed()
    composeRule.onNodeWithTag("o86_ratio").assertIsDisplayed()

    composeRule.onNodeWithTag("optics_mode_chip_o85").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("optics_closure_stage_o85").assertIsDisplayed()
    composeRule.onNodeWithTag("o85_n2").assertIsDisplayed()

    // Also confirm O27 glass selector chip updates state without error
    composeRule.onNodeWithTag("optics_mode_chip_o27").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("o27_glass_flint_sf10").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("optics_closure_stage_o27").assertIsDisplayed()
  }
}
