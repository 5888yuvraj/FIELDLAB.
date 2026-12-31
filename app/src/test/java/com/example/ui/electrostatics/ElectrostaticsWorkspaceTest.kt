package com.example.ui.electrostatics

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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class ElectrostaticsWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalog_contains74ExactUniqueModesForE1ToE14AndE17ToE43AndE45ToE77() {
    val ids = ElectrostaticsMode.entries.map { it.curriculumId }
    val expected = ((1..14) + (17..43) + (45..77)).map { "E$it" }
    assertEquals(74, ids.size)
    assertEquals(expected, ids)
    assertEquals(74, ElectrostaticsMode.entries.map { it.contentTestTag }.toSet().size)
    assertTrue(ElectrostaticsMode.filterByGroup(ElectrostaticsGroup.CHARGE_PRINCIPLES).size == 12)
    assertTrue(ElectrostaticsMode.filterByGroup(ElectrostaticsGroup.ELECTRIC_FIELDS).size == 19)
    assertTrue(ElectrostaticsMode.filterByGroup(ElectrostaticsGroup.POTENTIAL_ENERGY).size == 11)
    assertTrue(ElectrostaticsMode.filterByGroup(ElectrostaticsGroup.CONDUCTORS_CAPS).size == 19)
    assertTrue(ElectrostaticsMode.filterByGroup(ElectrostaticsGroup.ADVANCED_ELECTROSTATICS).size == 13)
  }

  @Test
  fun homeCard_opensElectrostaticsWorkbenchAndSwitchesModes() {
    val stack = FieldLabBackStack()
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("home_card_electrostatics").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(FieldLabRoute.Electrostatics, stack.current)
    composeTestRule.onNodeWithTag("electrostatics_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("e1_electric_charge_mode_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("electro_mode_chip_e10").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("e10_coulombs_law_mode_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("electro_group_chip_electric_fields").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("e13_electric_field_mode_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("electro_mode_chip_e31").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("e31_spherical_dist_mode_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("electro_group_chip_potential_energy").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("electro_mode_chip_e41").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("e41_equipotential_mode_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("electro_group_chip_conductors_caps").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("electro_mode_chip_e56").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("e56_parallel_plate_mode_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("electro_mode_chip_e59").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("e59_series_caps_mode_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("electro_mode_chip_e60").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("e60_parallel_caps_mode_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("electro_group_chip_advanced_electrostatics").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("e65_method_of_images_mode_content").assertIsDisplayed()

    composeTestRule.onNodeWithTag("electro_mode_chip_e77").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("e77_fem_electrostatics_mode_content").assertIsDisplayed()
  }
}
