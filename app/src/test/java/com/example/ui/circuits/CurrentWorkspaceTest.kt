package com.example.ui.circuits

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.FieldLabRoot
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
class CurrentWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalog_contains75ExactUniqueModesForC1ToC75() {
    val ids = CurrentMode.entries.map { it.curriculumId }
    val expected = (1..75).map { "C$it" }
    assertEquals(75, ids.size)
    assertEquals(expected, ids)
    assertEquals(75, CurrentMode.entries.map { it.contentTestTag }.toSet().size)
    assertEquals(6, CurrentMode.filterByGroup(CurrentGroup.CHARGE_FLOW).size)
    assertEquals(6, CurrentMode.filterByGroup(CurrentGroup.MATERIALS_RESISTANCE).size)
    assertEquals(3, CurrentMode.filterByGroup(CurrentGroup.OHMS_VI).size)
    assertEquals(8, CurrentMode.filterByGroup(CurrentGroup.DC_SOURCES_NETWORKS).size)
    assertEquals(12, CurrentMode.filterByGroup(CurrentGroup.ANALYSIS_THEOREMS).size)
    assertEquals(5, CurrentMode.filterByGroup(CurrentGroup.BRIDGES_METERS).size)
    assertEquals(12, CurrentMode.filterByGroup(CurrentGroup.RC_TRANSIENTS).size)
    assertEquals(9, CurrentMode.filterByGroup(CurrentGroup.AC_FUNDAMENTALS).size)
    assertEquals(14, CurrentMode.filterByGroup(CurrentGroup.AC_RLC_POWER_XFMR).size)
  }

  @Test
  fun homeCard_opensCurrentElectricityWorkbenchAndSwitchesModes() {
    val stack = FieldLabBackStack()
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("home_card_current").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(FieldLabRoute.CurrentElectricity, stack.current)
    composeTestRule.onNodeWithTag("current_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("c1_electric_current_mode_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("current_group_chip_bridges_meters").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("current_mode_chip_c29").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("c29_wheatstone_mode_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("current_group_chip_rc_transients").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("current_mode_chip_c41").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("c41_capacitor_charging_mode_content").assertIsDisplayed()

    listOf(
      "c43" to "c43_rc_circuits_mode_content",
      "c47" to "c47_lc_oscillations_mode_content",
      "c48" to "c48_rlc_circuits_mode_content",
      "c51" to "c51_first_order_analysis_mode_content",
    ).forEach { (id, tag) ->
      composeTestRule.onNodeWithTag("current_mode_chip_$id").performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
    }

    composeTestRule.onNodeWithTag("current_group_chip_ac_fundamentals").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    listOf(
      "c53" to "c53_ac_fundamentals_mode_content",
      "c55" to "c55_peak_rms_mode_content",
      "c58" to "c58_ac_capacitors_mode_content",
      "c60" to "c60_capacitive_reactance_mode_content",
    ).forEach { (id, tag) ->
      composeTestRule.onNodeWithTag("current_mode_chip_$id").performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
    }

    composeTestRule.onNodeWithTag("current_group_chip_ac_rlc_power_xfmr").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    listOf(
      "c62" to "c62_impedance_mode_content",
      "c64" to "c64_series_rlc_mode_content",
      "c66" to "c66_electrical_resonance_mode_content",
      "c69" to "c69_real_reactive_apparent_mode_content",
      "c70" to "c70_power_factor_correction_mode_content",
      "c71" to "c71_transformers_mode_content",
      "c72" to "c72_mutual_induction_mode_content",
      "c73" to "c73_electrical_generators_mode_content",
      "c74" to "c74_rectification_mode_content",
      "c75" to "c75_filtering_smoothing_mode_content",
    ).forEach { (id, tag) ->
      composeTestRule.onNodeWithTag("current_mode_chip_$id").performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
    }
  }
}
