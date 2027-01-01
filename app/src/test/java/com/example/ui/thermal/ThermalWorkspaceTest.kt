package com.example.ui.thermal

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.curriculum.CurriculumImplementationRegistry
import com.example.curriculum.CurriculumLaunchTarget
import com.example.curriculum.CurriculumRepository
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric tests verifying Branch T (`T1–T105`) catalog integrity, launch-target routing,
 * search filtering, group/mode switching, inspector tabs, and reset behavior.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThermalWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalogMatchesAuthoritativeCurriculumIdsAndTitlesVerbatim() {
    val manifest = CurriculumRepository.loadFromAssets(ApplicationProvider.getApplicationContext<Context>())
    val branchT = manifest.branchByCode("T")
    assertNotNull(branchT)
    val concepts = branchT!!.groups.flatMap { it.concepts }
    assertEquals(105, concepts.size)
    assertEquals(105, ThermalMode.entries.size)
    assertEquals(105, ThermalMode.entries.map { it.curriculumId }.toSet().size)

    concepts.forEach { concept ->
      val mode = ThermalMode.byId[concept.id]
      assertNotNull("Missing ThermalMode for ${concept.id}", mode)
      assertEquals("Title mismatch for ${concept.id}", concept.name, mode!!.title)
      val mapping = CurriculumImplementationRegistry.mappingFor(concept.id)
      assertNotNull("Missing registry mapping for ${concept.id}", mapping)
      assertTrue(mapping!!.isExactTarget)
      assertEquals(CurriculumLaunchTarget.Thermal(mode), mapping.launchTarget)
    }
  }

  @Test
  fun launchTargetRoundTripAndInvalidKeyHandling() {
    ThermalMode.entries.forEach { mode ->
      val target = CurriculumLaunchTarget.Thermal(mode)
      assertEquals(target, CurriculumLaunchTarget.fromKey(target.key))
      assertEquals(FieldLabRoute.Thermal, target.route)
    }
    assertNull(CurriculumLaunchTarget.fromKey("thermal:NON_EXISTENT"))
    assertEquals(FieldLabRoute.Thermal, FieldLabRoute.fromKey("thermal"))

    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home))
    stack.navigateToTarget(CurriculumLaunchTarget.Thermal(ThermalMode.T64_CARNOT_CYCLE))
    assertEquals(FieldLabRoute.Thermal, stack.current)
  }

  @Test
  fun thermalScreen_switchesGroupsModesTabsAndSearches() {
    composeTestRule.setContent {
      FieldLabTheme {
        ThermalScreen(initialMode = ThermalMode.T1_TEMPERATURE)
      }
    }
    composeTestRule.onNodeWithTag("thermal_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("thermal_visual_stage").assertIsDisplayed()
    composeTestRule.onNodeWithText("T1 · Temperature", substring = true).assertIsDisplayed()

    // Switch to Group T-D Thermodynamics
    composeTestRule.onNodeWithTag("thermal_group_t_d").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("thermal_mode_t64").performScrollTo().performClick()
    composeTestRule.onNodeWithText("T64 · Carnot cycle", substring = true).assertIsDisplayed()

    // Switch tabs (Data & Theory)
    composeTestRule.onNodeWithTag("thermal_tab_measurements").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Heat in Q_H", substring = true).assertExists()

    composeTestRule.onNodeWithTag("thermal_tab_theory").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Governing Law", substring = true).assertExists()

    composeTestRule.onNodeWithTag("thermal_tab_controls").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("thermal_reset_button").performScrollTo().performClick()

    // Offline search finds Ising model (T96)
    composeTestRule.onNodeWithTag("thermal_search_input").performScrollTo().performTextInput("Ising")
    composeTestRule.onNodeWithTag("thermal_mode_t96").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("thermal_active_title").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("T96 · Ising model", substring = true).assertIsDisplayed()
  }

  @Test
  fun isolatedStateFieldsDoNotCrossCoupleAndResetCleanly() {
    val vm = ThermalWorkspaceViewModel(ThermalMode.T28_NEWTON_COOLING)
    val base28 = vm.state.value.evaluate()
    vm.update { it.copy(taMassAKg = 4.9, taSpecificHeatB = 4200.0) }
    assertEquals("T28 must not depend on Group T-A fields", base28.primaryMetrics, vm.state.value.evaluate().primaryMetrics)

    vm.selectMode(ThermalMode.T30_THERMAL_INSULATION)
    val base30 = vm.state.value.evaluate()
    vm.update { it.copy(tbTHotK = 750.0, tbTColdK = 220.0) }
    assertEquals("T30 must not depend on conduction T sliders", base30.primaryMetrics, vm.state.value.evaluate().primaryMetrics)

    vm.selectMode(ThermalMode.T80_JOULE_THOMSON)
    val base80 = vm.state.value.evaluate()
    vm.update { it.copy(tcVdWa = 1.1, tcVdWbLPerMol = 0.09, tdMoles = 4.0) }
    assertEquals("T80 must not depend on T-C VdW or tdMoles", base80.primaryMetrics, vm.state.value.evaluate().primaryMetrics)

    vm.selectMode(ThermalMode.T101_NONEQUILIBRIUM)
    val base101 = vm.state.value.evaluate()
    vm.update { it.copy(tdTHotK = 1200.0) }
    assertEquals("T101 must not depend on tdTHotK", base101.primaryMetrics, vm.state.value.evaluate().primaryMetrics)

    vm.selectMode(ThermalMode.T102_MICRO_ENGINES)
    val base102 = vm.state.value.evaluate()
    vm.update { it.copy(tdTHotK = 1200.0) }
    assertEquals("T102 must not depend on tdTHotK", base102.primaryMetrics, vm.state.value.evaluate().primaryMetrics)

    vm.update { it.copy(teOttoTHotK = 950.0, teOttoFreqRatio = 2.2, tdDebyeTempK = 550.0, taTempCK = 310.0) }
    vm.resetParameters()
    assertEquals(600.0, vm.state.value.teOttoTHotK, 1e-9)
    assertEquals(1.5, vm.state.value.teOttoFreqRatio, 1e-9)
    assertEquals(300.0, vm.state.value.tdDebyeTempK, 1e-9)
    assertEquals(360.0, vm.state.value.taTempCK, 1e-9)
  }

  @Test
  fun finalFive_isolationResetAndControlBinding() {
    // T14 isolated from taTempAK (T1/T13)
    val vm = ThermalWorkspaceViewModel(ThermalMode.T14_PHASE_TRANSITIONS)
    val base14 = vm.state.value.evaluate()
    vm.update { it.copy(taTempAK = 120.0) }
    assertEquals("T14 must not depend on taTempAK", base14.primaryMetrics, vm.state.value.evaluate().primaryMetrics)

    // T28 isolated from T20–T22 shared fields (tbTHotK, tbTColdK, tbAreaM2, tbConvectionH)
    vm.selectMode(ThermalMode.T28_NEWTON_COOLING)
    val base28 = vm.state.value.evaluate()
    vm.update { it.copy(tbTHotK = 750.0, tbTColdK = 450.0, tbAreaM2 = 9.5, tbConvectionH = 220.0) }
    assertEquals("T28 must not depend on T20–T22 fields", base28.primaryMetrics, vm.state.value.evaluate().primaryMetrics)

    // T29 isolated from T20–T28 fields
    vm.selectMode(ThermalMode.T29_HEAT_EXCHANGERS)
    val base29 = vm.state.value.evaluate()
    vm.update {
      it.copy(
        tbTHotK = 790.0,
        tbTColdK = 210.0,
        tbAreaM2 = 9.0,
        tbCoolingT0K = 700.0,
        tbCoolingTAmbK = 260.0,
        tbCoolingAreaM2 = 4.5,
      )
    }
    assertEquals("T29 must not depend on T20–T28 fields", base29.primaryMetrics, vm.state.value.evaluate().primaryMetrics)

    // T81 isolated from T82/T86 teOscillatorsN and teQuantaQ
    vm.selectMode(ThermalMode.T81_MICROSTATES)
    val base81 = vm.state.value.evaluate()
    vm.update { it.copy(teOscillatorsN = 8, teQuantaQ = 75) }
    assertEquals("T81 must not depend on T82/T86 fields", base81.primaryMetrics, vm.state.value.evaluate().primaryMetrics)
    assertNull("T81 remains valid when T82/T86 q >> N", vm.state.value.evaluate().errorMessage)

    // Reset restores all newly introduced defaults cleanly
    vm.update {
      it.copy(
        taPhaseTransTempK = 310.0,
        tbCoolingT0K = 650.0,
        tbCoolingTAmbK = 270.0,
        tbCoolingAreaM2 = 4.2,
        tbCoolingH = 95.0,
        tbHxTHotInK = 600.0,
        tbHxTColdInK = 260.0,
        tbHxAreaM2 = 8.0,
        teSpinN = 40,
        teSpinUpK = 22,
      )
    }
    vm.resetParameters()
    val s = vm.state.value
    assertEquals(373.15, s.taPhaseTransTempK, 1e-9)
    assertEquals(400.0, s.tbCoolingT0K, 1e-9)
    assertEquals(300.0, s.tbCoolingTAmbK, 1e-9)
    assertEquals(2.0, s.tbCoolingAreaM2, 1e-9)
    assertEquals(25.0, s.tbCoolingH, 1e-9)
    assertEquals(400.0, s.tbHxTHotInK, 1e-9)
    assertEquals(300.0, s.tbHxTColdInK, 1e-9)
    assertEquals(2.0, s.tbHxAreaM2, 1e-9)
    assertEquals(20, s.teSpinN)
    assertEquals(10, s.teSpinUpK)
  }

  @Test
  fun finalFive_uiExposesRequiredControlsAndHidesUnusedT68CompressionRatio() {
    composeTestRule.setContent {
      FieldLabTheme {
        ThermalScreen(initialMode = ThermalMode.T28_NEWTON_COOLING)
      }
    }
    composeTestRule.onNodeWithTag("thermal_tb_cool_area").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("thermal_tb_cool_t0").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("thermal_tb_cool_tinf").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("thermal_tb_cool_h").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("thermal_search_input").performScrollTo()
    composeTestRule.onNodeWithTag("thermal_mode_t29").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("T29 · Heat exchangers", substring = true).assertExists()
    composeTestRule.onNodeWithTag("thermal_tb_hx_thot").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("thermal_tb_hx_tcold").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("thermal_tb_hx_area").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("thermal_search_input").performScrollTo()
    composeTestRule.onNodeWithTag("thermal_group_t_d").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("thermal_mode_t68").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("T68 · Coefficient of performance", substring = true).assertExists()
    composeTestRule.onNodeWithTag("thermal_td_r").assertDoesNotExist()

    composeTestRule.onNodeWithTag("thermal_search_input").performScrollTo()
    composeTestRule.onNodeWithTag("thermal_group_t_e").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("thermal_mode_t81").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("T81 · Microstates and macrostates", substring = true).assertExists()
    composeTestRule.onNodeWithTag("thermal_te_spin_n").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("thermal_te_spin_k").performScrollTo().assertIsDisplayed()
  }
}
