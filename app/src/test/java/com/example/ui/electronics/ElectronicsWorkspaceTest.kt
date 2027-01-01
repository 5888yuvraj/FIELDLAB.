package com.example.ui.electronics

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
class ElectronicsWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalog_contains43ExactUniqueModesForC76ToC118() {
    val ids = ElectronicsMode.entries.map { it.curriculumId }
    val expected = (76..118).map { "C$it" }
    assertEquals(43, ids.size)
    assertEquals(expected, ids)
    assertEquals(43, ElectronicsMode.entries.map { it.contentTestTag }.toSet().size)
    assertEquals(4, ElectronicsMode.filterByGroup(ElectronicsGroup.SEMICONDUCTORS).size)
    assertEquals(6, ElectronicsMode.filterByGroup(ElectronicsGroup.DIODES).size)
    assertEquals(8, ElectronicsMode.filterByGroup(ElectronicsGroup.TRANSISTORS_ANALOG).size)
    assertEquals(7, ElectronicsMode.filterByGroup(ElectronicsGroup.DIGITAL_SENSORS).size)
    assertEquals(2, ElectronicsMode.filterByGroup(ElectronicsGroup.NETWORKS).size)
    assertEquals(8, ElectronicsMode.filterByGroup(ElectronicsGroup.SYSTEMS_FILTERS).size)
    assertEquals(8, ElectronicsMode.filterByGroup(ElectronicsGroup.POWER_SIGNAL_SPICE).size)
  }

  @Test
  fun homeCard_opensElectronicsWorkbenchAndSwitchesAllGroups() {
    val stack = FieldLabBackStack()
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("home_card_electronics").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(FieldLabRoute.Electronics, stack.current)
    composeTestRule.onNodeWithTag("electronics_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("c76_semiconductor_fundamentals_mode_content").assertIsDisplayed()

    val checks = listOf(
      "elec_group_chip_diodes" to listOf("c80" to "c80_pn_junction_mode_content", "c81" to "c81_diodes_mode_content", "c85" to "c85_rectifier_circuits_mode_content"),
      "elec_group_chip_transistors_analog" to listOf("c86" to "c86_bjt_mode_content", "c91" to "c91_op_amps_mode_content", "c93" to "c93_oscillators_mode_content"),
      "elec_group_chip_digital_sensors" to listOf("c94" to "c94_logic_gates_mode_content", "c97" to "c97_adc_mode_content", "c98" to "c98_dac_mode_content", "c100" to "c100_sensors_transducers_mode_content"),
      "elec_group_chip_networks" to listOf("c101" to "c101_network_graph_theory_mode_content", "c102" to "c102_two_port_networks_mode_content"),
      "elec_group_chip_systems_filters" to listOf("c103" to "c103_transfer_functions_mode_content", "c106" to "c106_bode_plots_mode_content", "c110" to "c110_control_systems_mode_content"),
      "elec_group_chip_power_signal_spice" to listOf("c111" to "c111_pwm_mode_content", "c114" to "c114_three_phase_ac_mode_content", "c118" to "c118_spice_simulation_mode_content"),
    )
    checks.forEach { (groupTag, modes) ->
      composeTestRule.onNodeWithTag(groupTag).performScrollTo().performClick()
      composeTestRule.waitForIdle()
      modes.forEach { (id, tag) ->
        composeTestRule.onNodeWithTag("elec_mode_chip_$id").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
      }
    }
  }
}
