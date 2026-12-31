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
  fun catalog_contains42ExactUniqueModesForC1ToC42() {
    val ids = CurrentMode.entries.map { it.curriculumId }
    val expected = (1..42).map { "C$it" }
    assertEquals(42, ids.size)
    assertEquals(expected, ids)
    assertEquals(42, CurrentMode.entries.map { it.contentTestTag }.toSet().size)
    assertEquals(6, CurrentMode.filterByGroup(CurrentGroup.CHARGE_FLOW).size)
    assertEquals(6, CurrentMode.filterByGroup(CurrentGroup.MATERIALS_RESISTANCE).size)
    assertEquals(3, CurrentMode.filterByGroup(CurrentGroup.OHMS_VI).size)
    assertEquals(8, CurrentMode.filterByGroup(CurrentGroup.DC_SOURCES_NETWORKS).size)
    assertEquals(12, CurrentMode.filterByGroup(CurrentGroup.ANALYSIS_THEOREMS).size)
    assertEquals(5, CurrentMode.filterByGroup(CurrentGroup.BRIDGES_METERS).size)
    assertEquals(2, CurrentMode.filterByGroup(CurrentGroup.RC_TRANSIENTS).size)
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
  }
}
