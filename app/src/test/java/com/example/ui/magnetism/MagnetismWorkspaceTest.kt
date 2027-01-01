package com.example.ui.magnetism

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
class MagnetismWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalog_contains101ExactUniqueModesAcrossAllBranchEmGroups() {
    val ids = MagnetismMode.entries.map { it.curriculumId }
    val expected = (1..15).map { "EM$it" } + listOf("EM17", "EM18", "EM20") + (23..105).map { "EM$it" }
    assertEquals(101, ids.size)
    assertEquals(expected, ids)
    assertEquals(101, MagnetismMode.entries.map { it.contentTestTag }.toSet().size)
    assertEquals(9, MagnetismMode.filterByGroup(MagnetismGroup.FIELDS_DIPOLES).size)
    assertEquals(6, MagnetismMode.filterByGroup(MagnetismGroup.MATERIALS).size)
    assertEquals(9, MagnetismMode.filterByGroup(MagnetismGroup.FORCES_MOTION).size)
    assertEquals(11, MagnetismMode.filterByGroup(MagnetismGroup.CURRENTS_POTENTIALS).size)
    assertEquals(13, MagnetismMode.filterByGroup(MagnetismGroup.INDUCTION).size)
    assertEquals(12, MagnetismMode.filterByGroup(MagnetismGroup.DEVICES).size)
    assertEquals(22, MagnetismMode.filterByGroup(MagnetismGroup.MAXWELL_WAVES).size)
    assertEquals(19, MagnetismMode.filterByGroup(MagnetismGroup.ADVANCED_EM).size)
  }

  @Test
  fun homeCard_opensMagnetismWorkbenchAndSwitchesAllGroups() {
    val stack = FieldLabBackStack()
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("home_card_magnetism").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(FieldLabRoute.Magnetism, stack.current)
    composeTestRule.onNodeWithTag("magnetism_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("em1_magnetic_fields_mode_content").assertIsDisplayed()

    val checks = listOf(
      "mag_group_chip_fields_dipoles" to listOf("em3" to "em3_magnetic_flux_mode_content"),
      "mag_group_chip_materials" to listOf("em13" to "em13_ferromagnetism_mode_content"),
      "mag_group_chip_forces_motion" to listOf("em24" to "em24_cyclotron_mode_content"),
      "mag_group_chip_currents_potentials" to listOf("em29" to "em29_biot_savart_mode_content", "em34" to "em34_solenoid_mode_content"),
      "mag_group_chip_induction" to listOf("em41" to "em41_faradays_law_mode_content", "em50" to "em50_rl_induction_mode_content"),
      "mag_group_chip_devices" to listOf("em60" to "em60_transformers_mode_content"),
      "mag_group_chip_maxwell_waves" to listOf("em75" to "em75_poynting_mode_content", "em80" to "em80_spectrum_mode_content"),
      "mag_group_chip_advanced_em" to listOf("em88" to "em88_waveguides_mode_content", "em101" to "em101_em_tensor_mode_content", "em105" to "em105_fdtd_sim_mode_content"),
    )
    checks.forEach { (groupTag, modes) ->
      composeTestRule.onNodeWithTag(groupTag).performScrollTo().performClick()
      composeTestRule.waitForIdle()
      modes.forEach { (id, tag) ->
        composeTestRule.onNodeWithTag("mag_mode_chip_$id").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
      }
    }
  }

  @Test
  fun remediatedModes_renderWithoutConflictingControls() {
    val stack = FieldLabBackStack()
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("home_card_magnetism").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    val remediatedByGroup = listOf(
      "mag_group_chip_devices" to listOf(
        MagnetismMode.ELECTRIC_MOTORS,
        MagnetismMode.DC_MOTORS,
        MagnetismMode.AC_MOTORS,
        MagnetismMode.INDUCTION_MOTORS,
      ),
      "mag_group_chip_maxwell_waves" to listOf(
        MagnetismMode.GAUSS_ELECTRICITY,
        MagnetismMode.GAUSS_MAGNETISM,
        MagnetismMode.FARADAY_MAXWELL,
        MagnetismMode.AMPERE_MAXWELL,
        MagnetismMode.MAXWELLS_EQUATIONS,
        MagnetismMode.X_RAYS_GAMMA_RAYS,
      ),
      "mag_group_chip_advanced_em" to listOf(
        MagnetismMode.EM_BOUNDARY_CONDITIONS,
        MagnetismMode.WAVEGUIDES,
        MagnetismMode.RESONANT_CAVITIES,
        MagnetismMode.SKIN_EFFECT,
        MagnetismMode.DIELECTRIC_LOSS,
        MagnetismMode.MAGNETIC_DISPERSION,
        MagnetismMode.MAGNETOHYDRODYNAMICS,
        MagnetismMode.ACCELERATING_CHARGE_RADIATION,
        MagnetismMode.SYNCHROTRON_RADIATION,
      ),
    )

    remediatedByGroup.forEach { (groupTag, modes) ->
      composeTestRule.onNodeWithTag(groupTag).performScrollTo().performClick()
      composeTestRule.waitForIdle()
      modes.forEach { mode ->
        val chipId = mode.curriculumId.lowercase()
        composeTestRule.onNodeWithTag("mag_mode_chip_$chipId").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(mode.contentTestTag).assertIsDisplayed()
        when (mode) {
          MagnetismMode.DC_MOTORS -> {
            assertEquals(0, composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("AC Induction")).fetchSemanticsNodes().size)
          }
          MagnetismMode.INDUCTION_MOTORS -> {
            assertEquals(0, composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("DC Motor")).fetchSemanticsNodes().size)
          }
          MagnetismMode.MAGNETOHYDRODYNAMICS -> {
            assertEquals(0, composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("ω / ω_pe")).fetchSemanticsNodes().size)
          }
          else -> Unit
        }
      }
    }
  }

  @Test
  fun mediumPriorityModes_renderDedicatedControlsAndVisuals() {
    val stack = FieldLabBackStack()
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("home_card_magnetism").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    val mediumByGroup = listOf(
      "mag_group_chip_currents_potentials" to listOf(
        MagnetismMode.MAGNETIC_FIELD_CURRENT_DISTRIBUTIONS,
        MagnetismMode.SUPERPOSITION_MAGNETIC_FIELDS,
        MagnetismMode.MAGNETIC_VECTOR_POTENTIAL,
        MagnetismMode.MAGNETIC_SCALAR_POTENTIAL,
      ),
      "mag_group_chip_induction" to listOf(
        MagnetismMode.MOTIONAL_EMF,
        MagnetismMode.EDDY_CURRENTS,
        MagnetismMode.SELF_INDUCTANCE,
        MagnetismMode.MUTUAL_INDUCTANCE,
        MagnetismMode.ENERGY_STORED_MAGNETIC,
        MagnetismMode.MAGNETIC_ENERGY_DENSITY,
        MagnetismMode.ELECTROMAGNETIC_BRAKING,
      ),
      "mag_group_chip_devices" to listOf(
        MagnetismMode.MAGNETIC_LEVITATION,
        MagnetismMode.MAGNETIC_BEARINGS,
        MagnetismMode.ELECTROMAGNETIC_ACTUATORS,
      ),
      "mag_group_chip_maxwell_waves" to listOf(
        MagnetismMode.E_B_RELATIONSHIPS,
        MagnetismMode.ENERGY_TRANSPORT_EM,
        MagnetismMode.POYNTING_VECTOR,
        MagnetismMode.RADIATION_PRESSURE,
      ),
      "mag_group_chip_advanced_em" to listOf(
        MagnetismMode.NEAR_FAR_FIELD,
        MagnetismMode.RELATIVISTIC_EM,
        MagnetismMode.EM_FIELD_TENSORS,
      ),
    )

    mediumByGroup.forEach { (groupTag, modes) ->
      composeTestRule.onNodeWithTag(groupTag).performScrollTo().performClick()
      composeTestRule.waitForIdle()
      modes.forEach { mode ->
        val chipId = mode.curriculumId.lowercase()
        composeTestRule.onNodeWithTag("mag_mode_chip_$chipId").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(mode.contentTestTag).assertIsDisplayed()
      }
    }
  }

  @Test
  @Config(sdk = [36], qualifiers = "w1024dp-h915dp-xxhdpi")
  fun finalRemediationModes_renderDedicatedMetricsAndControls() {
    val stack = FieldLabBackStack()
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("home_card_magnetism").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // EM36: square loop axial metric B_z(z), not wire B_z(x)
    composeTestRule.onNodeWithTag("mag_group_chip_currents_potentials").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mag_mode_chip_em36").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(MagnetismMode.MAGNETIC_FIELD_CURRENT_DISTRIBUTIONS.contentTestTag).assertIsDisplayed()
    composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Metrics"))[0].performClick()
    composeTestRule.waitForIdle()
    assertTrue(composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("B_z(z)")).fetchSemanticsNodes().isNotEmpty())
    assertEquals(0, composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("B_z(x)")).fetchSemanticsNodes().size)

    // EM54: dedicated plunger metrics
    composeTestRule.onNodeWithTag("mag_group_chip_devices").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mag_mode_chip_em54").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(MagnetismMode.SOLENOID_DEVICES.contentTestTag).assertIsDisplayed()
    assertTrue(composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("L(g)")).fetchSemanticsNodes().isNotEmpty())
    assertTrue(composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("F_plunger")).fetchSemanticsNodes().isNotEmpty())

    // EM93: exact Mie metrics (not placeholder "Mie Resonance")
    composeTestRule.onNodeWithTag("mag_group_chip_advanced_em").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mag_mode_chip_em93").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(MagnetismMode.EM_SCATTERING.contentTestTag).assertIsDisplayed()
    assertTrue(composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Q_sca (= Q_ext)")).fetchSemanticsNodes().isNotEmpty())
    assertEquals(0, composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Mie Resonance")).fetchSemanticsNodes().size)

    // Switch to Controls tab to verify EM93, EM104, and EM64 dedicated sliders
    composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Controls"))[0].performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("em93_m").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("mag_mode_chip_em104").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(MagnetismMode.CHERENKOV_RADIATION.contentTestTag).assertIsDisplayed()
    composeTestRule.onNodeWithTag("em104_b").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("mag_group_chip_devices").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mag_mode_chip_em64").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(MagnetismMode.ELECTROMAGNETIC_ACTUATORS.contentTestTag).assertIsDisplayed()
    composeTestRule.onNodeWithTag("em64_stroke").performScrollTo().assertIsDisplayed()
  }
}
