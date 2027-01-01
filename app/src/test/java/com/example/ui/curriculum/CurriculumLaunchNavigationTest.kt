package com.example.ui.curriculum

import android.content.Context
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.FieldLabRoot
import com.example.curriculum.CurriculumImplementationRegistry
import com.example.curriculum.CurriculumImplementationStatus
import com.example.curriculum.CurriculumLaunchTarget
import com.example.curriculum.CurriculumRepository
import com.example.physics.PresetId
import com.example.ui.SandboxScreen
import com.example.ui.SandboxViewModel
import com.example.ui.acoustics.AcousticsExperience
import com.example.ui.circuits.CurrentMode
import com.example.ui.electronics.ElectronicsMode
import com.example.ui.electrostatics.ElectrostaticsMode
import com.example.ui.fluids.FluidMode
import com.example.ui.gravitation.GravitationMode
import com.example.ui.magnetism.MagnetismMode
import com.example.ui.mechanics.MechanicsMode
import com.example.ui.mf.MathMode
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.optics.OpticsMode
import com.example.ui.thermal.ThermalMode
import com.example.ui.theme.FieldLabTheme
import com.example.ui.waves.OscillationsMode
import com.example.ui.waves.StringWaveSubMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class CurriculumLaunchNavigationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun loadManifest() =
    CurriculumRepository.loadFromAssets(ApplicationProvider.getApplicationContext<Context>())

  @Test
  fun all137ReadyMappings_haveValidTypedLaunchTargetsAndRoundTripKeys() {
    val manifest = loadManifest()
    val mappings = CurriculumImplementationRegistry.allVerifiedMappings

    assertEquals(892, mappings.size)
    assertEquals(890, CurriculumImplementationRegistry.exactTargetCount)
    assertEquals(2, CurriculumImplementationRegistry.workbenchOnlyCount)

    mappings.forEach { mapping ->
      val concept = manifest.conceptById(mapping.conceptId)
      assertNotNull("Concept ${mapping.conceptId} must exist in manifest", concept)
      assertEquals(CurriculumImplementationStatus.READY, mapping.status)

      val roundTripped = CurriculumLaunchTarget.fromKey(mapping.launchTarget.key)
      assertEquals(
        "Target key must round-trip for ${mapping.conceptId}",
        mapping.launchTarget,
        roundTripped,
      )

      when (val target = mapping.launchTarget) {
        is CurriculumLaunchTarget.Oscillations -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.Oscillations, target.route)
          assertTrue(OscillationsMode.entries.contains(target.mode))
          assertTrue(StringWaveSubMode.entries.contains(target.waveSubMode))
        }

        is CurriculumLaunchTarget.Electromagnetism -> {
          assertEquals(FieldLabRoute.Electromagnetism, target.route)
          if (target.preset != null) {
            assertTrue(target.isExactTarget)
            assertTrue(PresetId.entries.contains(target.preset))
          } else {
            assertFalse(target.isExactTarget)
            assertFalse(mapping.workbenchOnlyReason.isNullOrBlank())
          }
        }

        is CurriculumLaunchTarget.Acoustics -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.Acoustics, target.route)
          assertTrue(AcousticsExperience.entries.contains(target.experience))
        }

        is CurriculumLaunchTarget.Optics -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.Optics, target.route)
          assertTrue(OpticsMode.entries.contains(target.mode))
        }

        is CurriculumLaunchTarget.Mechanics -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.Mechanics, target.route)
          assertTrue(MechanicsMode.entries.contains(target.mode))
        }

        is CurriculumLaunchTarget.Gravitation -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.Gravitation, target.route)
          assertTrue(GravitationMode.entries.contains(target.mode))
        }

        is CurriculumLaunchTarget.Fluids -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.Fluids, target.route)
          assertTrue(FluidMode.entries.contains(target.mode))
        }

        is CurriculumLaunchTarget.Electrostatics -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.Electrostatics, target.route)
          assertTrue(ElectrostaticsMode.entries.contains(target.mode))
        }

        is CurriculumLaunchTarget.CurrentElectricity -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.CurrentElectricity, target.route)
          assertTrue(CurrentMode.entries.contains(target.mode))
        }

        is CurriculumLaunchTarget.Electronics -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.Electronics, target.route)
          assertTrue(ElectronicsMode.entries.contains(target.mode))
        }

        is CurriculumLaunchTarget.Magnetism -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.Magnetism, target.route)
          assertTrue(MagnetismMode.entries.contains(target.mode))
        }

        is CurriculumLaunchTarget.Thermal -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.Thermal, target.route)
          assertTrue(ThermalMode.entries.contains(target.mode))
        }

        is CurriculumLaunchTarget.MathFoundations -> {
          assertTrue(target.isExactTarget)
          assertEquals(FieldLabRoute.MathFoundations, target.route)
          assertTrue(MathMode.entries.contains(target.mode))
        }
      }
    }

    // Specifically verify the two documented workbench-only mappings.
    val em16 = CurriculumImplementationRegistry.mappingFor("EM16")!!
    val e15 = CurriculumImplementationRegistry.mappingFor("E15")!!
    assertFalse(em16.isExactTarget)
    assertFalse(e15.isExactTarget)

    // Verify all EM1–EM105 are READY (EM16 workbench-only, remaining 104 exact).
    (1..105).forEach { n ->
      val m = CurriculumImplementationRegistry.mappingFor("EM$n")
      assertNotNull("Expected EM$n mapping", m)
      assertEquals(n != 16, m!!.isExactTarget)
    }

    // Verify all O1–O86 are READY and exact targets.
    (1..86).forEach { n ->
      val m = CurriculumImplementationRegistry.mappingFor("O$n")
      assertNotNull("Expected O$n mapping", m)
      assertTrue("Expected O$n exact target", m!!.isExactTarget)
    }

    // Verify all T1–T105 are READY and exact targets.
    (1..105).forEach { n ->
      val m = CurriculumImplementationRegistry.mappingFor("T$n")
      assertNotNull("Expected T$n mapping", m)
      assertTrue("Expected T$n exact target", m!!.isExactTarget)
    }

    // Verify all MF1–MF55 are READY and exact targets.
    (1..55).forEach { n ->
      val m = CurriculumImplementationRegistry.mappingFor("MF$n")
      assertNotNull("Expected MF$n mapping", m)
      assertTrue("Expected MF$n exact target", m!!.isExactTarget)
    }
  }

  @Test
  fun invalidTargetKeys_failSafelyAndDoNotModifyBackStack() {
    assertNull(CurriculumLaunchTarget.fromKey(null))
    assertNull(CurriculumLaunchTarget.fromKey(""))
    assertNull(CurriculumLaunchTarget.fromKey("unknown:FOO"))
    assertNull(CurriculumLaunchTarget.fromKey("osc:NOT_A_MODE:SINGLE_WAVE"))
    assertNull(CurriculumLaunchTarget.fromKey("osc:SHM:NOT_A_SUBMODE"))
    assertNull(CurriculumLaunchTarget.fromKey("em:NOT_A_PRESET"))
    assertNull(CurriculumLaunchTarget.fromKey("acoustics:NOT_AN_EXP"))
    assertNull(CurriculumLaunchTarget.fromKey("optics:NOT_A_MODE"))
    assertNull(CurriculumLaunchTarget.fromKey("mechanics:NOT_A_MODE"))
    assertNull(CurriculumLaunchTarget.fromKey("electronics:NOT_A_MODE"))
    assertNull(CurriculumLaunchTarget.fromKey("magnetism:NOT_A_MODE"))
    assertNull(CurriculumLaunchTarget.fromKey("thermal:NOT_A_MODE"))

    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("W", "W-C")))
    assertFalse(stack.navigateToTargetKey("osc:DOES_NOT_EXIST"))
    assertEquals(2, stack.size)
    assertEquals(FieldLabRoute.Curriculum("W", "W-C"), stack.current)
    assertNull(stack.activeLaunch)
  }

  @Test
  fun backStack_deduplicatesRepeatedExactLaunchesAndClearsOnHomeLaunch() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("W", "W-C")))
    val w53 = CurriculumLaunchTarget.Oscillations(OscillationsMode.WAVE_DIFFRACTION)
    val w55 = CurriculumLaunchTarget.Oscillations(
      mode = OscillationsMode.STRING_WAVES,
      waveSubMode = StringWaveSubMode.STANDING_WAVES,
    )

    assertTrue(stack.navigateToTarget(w53))
    assertEquals(3, stack.size)
    assertEquals(w53, stack.activeLaunch?.target)

    // Launching the exact same concept/target again does not push a duplicate entry.
    assertFalse(stack.navigateToTarget(w53))
    assertEquals(3, stack.size)

    // Switching to another exact Oscillations target replaces the payload without duplicating stack depth.
    assertTrue(stack.navigateToTarget(w55))
    assertEquals(3, stack.size)
    assertEquals(w55, stack.activeLaunch?.target)

    // Popping returns straight to the curriculum entry and clears active launch payload.
    assertTrue(stack.pop())
    assertEquals(FieldLabRoute.Curriculum("W", "W-C"), stack.current)
    assertNull(stack.activeLaunch)

    // Normal Home -> workbench navigation clears any stale curriculum launch payload.
    stack.returnHome()
    assertTrue(stack.navigateTo(FieldLabRoute.Oscillations))
    assertNull(stack.activeLaunch)
  }

  @Test
  fun launchW53_opensDiffractionDirectlyAndBackRestoresCurriculumGroupContext() {
    val stack = FieldLabBackStack(
      listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum(branchCode = "W", groupCode = "W-C")),
    )
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }

    // Scroll to W53 in W-C and open its detail sheet.
    composeTestRule.onNodeWithTag("curriculum_concept_list").performScrollToKey("W53")
    composeTestRule.onNodeWithTag("curriculum_concept_row_W53").performClick()
    composeTestRule.waitForIdle()

    // Pause automatic frame advance before mounting OscillationsScreen's vsync loop.
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag("curriculum_detail_open_workbench_button").performClick()
    repeat(5) {
      composeTestRule.mainClock.advanceTimeByFrame()
    }

    // Opens directly into W30/W53 Diffraction mode (NOT default SHM).
    assertEquals(FieldLabRoute.Oscillations, stack.current)
    composeTestRule.onNodeWithTag("oscillations_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("w30_wave_diffraction_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("shm_mode_content").assertDoesNotExist()

    // System Back restores the exact W -> W-C curriculum context.
    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.mainClock.autoAdvance = true
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("curriculum_concept_list").assertIsDisplayed()
    composeTestRule.onNode(hasText("W-C · Wave fundamentals"), useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  fun launchW55_opensStringWavesStandingSubModeDirectly() {
    val target = CurriculumImplementationRegistry.mappingFor("W55")!!.launchTarget
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("W", "W-C")))
    stack.navigateToTarget(target)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }

    composeTestRule.onNodeWithTag("oscillations_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("wave_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("wave_standing_content").assertIsDisplayed()
  }

  @Test
  fun launchW63_opensAcousticsUniformMediumDirectly() {
    val target = CurriculumImplementationRegistry.mappingFor("W63")!!.launchTarget
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("W", "W-D")))
    stack.navigateToTarget(target)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }

    composeTestRule.onNodeWithTag("acoustics_screen").assertIsDisplayed()
    assertEquals(
      CurriculumLaunchTarget.Acoustics(AcousticsExperience.UNIFORM_MEDIUM),
      stack.activeLaunch?.target,
    )
  }

  @Test
  fun sandboxScreen_appliesExactPresetOnNewLaunchAndAllowsManualSwitching() {
    val vm = SandboxViewModel()
    assertEquals(PresetId.CYCLOTRON_ORBIT, vm.uiState.value.activePreset)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        SandboxScreen(
          viewModel = vm,
          applySystemBarsPadding = false,
          initialPreset = PresetId.VELOCITY_SELECTOR,
          launchKey = "em:VELOCITY_SELECTOR#1",
        )
      }
    }
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }

    // Applied exact preset on launch even though ViewModel started on CYCLOTRON_ORBIT.
    assertEquals(PresetId.VELOCITY_SELECTOR, vm.uiState.value.activePreset)

    // User can still switch presets manually without launchKey reverting it.
    composeTestRule.runOnUiThread {
      vm.selectPreset(PresetId.ELECTRIC_DIPOLE_SLINGSHOT)
    }
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
    assertEquals(PresetId.ELECTRIC_DIPOLE_SLINGSHOT, vm.uiState.value.activePreset)
  }

  @Test
  fun workbenchOnlyConceptEM16_showsReasonAndLaunchesWithoutForcingPreset() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("EM", "EM-B")))

    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }

    composeTestRule.onNodeWithTag("curriculum_concept_row_EM16").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNode(hasText("Open Electromagnetism Workbench"), useUnmergedTree = true).assertIsDisplayed()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag("curriculum_detail_open_workbench_button").performClick()
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }

    assertEquals(FieldLabRoute.Electromagnetism, stack.current)
    assertEquals(CurriculumLaunchTarget.Electromagnetism(preset = null), stack.activeLaunch?.target)
    composeTestRule.onNodeWithTag("electromagnetism_screen").assertIsDisplayed()
  }

  @Test
  fun launchW40AndW41_openExactWaveQuantitiesModesDirectly() {
    (40..69).forEach { n ->
      val mapping = CurriculumImplementationRegistry.mappingFor("W$n")
      assertNotNull("Expected W$n mapped READY", mapping)
      assertTrue("Expected W$n exact target", mapping!!.isExactTarget)
    }
    assertNotNull("Expected W70 READY after CI-16", CurriculumImplementationRegistry.mappingFor("W70"))

    val w40Target = CurriculumImplementationRegistry.mappingFor("W40")!!.launchTarget
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("W", "W-C")))
    stack.navigateToTarget(w40Target)
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
    composeTestRule.onNodeWithTag("w40_wave_speed_mode_content").assertIsDisplayed()

    val w41Target = CurriculumImplementationRegistry.mappingFor("W41")!!.launchTarget
    composeTestRule.runOnUiThread { stack.navigateToTarget(w41Target) }
    assertEquals(w41Target, stack.activeLaunch?.target)
    composeTestRule.mainClock.autoAdvance = true
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("w41_wavelength_frequency_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("w40_wave_speed_mode_content").assertDoesNotExist()
  }

  @Test
  fun launchW70W84W96_openExactModesAndAllW70ToW99Ready() {
    (70..99).forEach { n ->
      val mapping = CurriculumImplementationRegistry.mappingFor("W$n")
      assertNotNull("Expected W$n mapped READY", mapping)
      assertTrue("Expected W$n exact target", mapping!!.isExactTarget)
    }

    val w70Target = CurriculumImplementationRegistry.mappingFor("W70")!!.launchTarget
    val w84Target = CurriculumImplementationRegistry.mappingFor("W84")!!.launchTarget
    val w96Target = CurriculumImplementationRegistry.mappingFor("W96")!!.launchTarget
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("W", "W-D")))
    stack.navigateToTarget(w70Target)

    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("w70_acoustic_beats_mode_content").assertIsDisplayed()

    composeTestRule.runOnUiThread { stack.navigateToTarget(w84Target) }
    assertEquals(w84Target, stack.activeLaunch?.target)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("w84_acoustic_interference_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("w70_acoustic_beats_mode_content").assertDoesNotExist()

    composeTestRule.runOnUiThread { stack.navigateToTarget(w96Target) }
    assertEquals(w96Target, stack.activeLaunch?.target)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("w96_mechanical_dispersion_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("w84_acoustic_interference_mode_content").assertDoesNotExist()
  }

  @Test
  fun launchE1ToE29_allReadyAndSampleModesOpenDirectly() {
    assertNotNull("Expected W100 READY", CurriculumImplementationRegistry.mappingFor("W100"))
    (1..77).forEach { n ->
      val mapping = CurriculumImplementationRegistry.mappingFor("E$n")
      assertNotNull("Expected E$n mapped READY", mapping)
      if (n == 15) {
        assertFalse("Expected E15 workbench-only", mapping!!.isExactTarget)
      } else {
        assertTrue("Expected E$n exact target", mapping!!.isExactTarget)
      }
    }
    (1..118).forEach { n ->
      val mapping = CurriculumImplementationRegistry.mappingFor("C$n")
      assertNotNull("Expected C$n mapped READY", mapping)
      assertTrue("Expected C$n exact target", mapping!!.isExactTarget)
    }
    (1..105).forEach { n ->
      val mapping = CurriculumImplementationRegistry.mappingFor("EM$n")
      assertNotNull("Expected EM$n mapped READY", mapping)
      if (n == 16) {
        assertFalse("Expected EM16 workbench-only", mapping!!.isExactTarget)
      } else {
        assertTrue("Expected EM$n exact target", mapping!!.isExactTarget)
      }
    }
    (1..86).forEach { n ->
      val mapping = CurriculumImplementationRegistry.mappingFor("O$n")
      assertNotNull("Expected O$n mapped READY", mapping)
      assertTrue("Expected O$n exact target", mapping!!.isExactTarget)
    }
    (1..105).forEach { n ->
      val mapping = CurriculumImplementationRegistry.mappingFor("T$n")
      assertNotNull("Expected T$n mapped READY", mapping)
      assertTrue("Expected T$n exact target", mapping!!.isExactTarget)
    }
    (1..55).forEach { n ->
      val mapping = CurriculumImplementationRegistry.mappingFor("MF$n")
      assertNotNull("Expected MF$n mapped READY", mapping)
      assertTrue("Expected MF$n exact target", mapping!!.isExactTarget)
    }

    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("E", "E-A")))
    val e1 = CurriculumImplementationRegistry.mappingFor("E1")!!.launchTarget
    val e10 = CurriculumImplementationRegistry.mappingFor("E10")!!.launchTarget
    val e21 = CurriculumImplementationRegistry.mappingFor("E21")!!.launchTarget
    val e23 = CurriculumImplementationRegistry.mappingFor("E23")!!.launchTarget
    val e29 = CurriculumImplementationRegistry.mappingFor("E29")!!.launchTarget
    val e31 = CurriculumImplementationRegistry.mappingFor("E31")!!.launchTarget
    val e42 = CurriculumImplementationRegistry.mappingFor("E42")!!.launchTarget
    val e48 = CurriculumImplementationRegistry.mappingFor("E48")!!.launchTarget
    val e59 = CurriculumImplementationRegistry.mappingFor("E59")!!.launchTarget

    stack.navigateToTarget(e1)
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("e1_electric_charge_mode_content").assertIsDisplayed()

    listOf(
      e10 to "e10_coulombs_law_mode_content",
      e21 to "e21_dipole_torque_mode_content",
      e23 to "e23_charged_ring_mode_content",
      e29 to "e29_gauss_law_mode_content",
      e31 to "e31_spherical_dist_mode_content",
      e42 to "e42_field_potential_rel_mode_content",
      e48 to "e48_shielding_mode_content",
      e59 to "e59_series_caps_mode_content",
    ).forEach { (target, tag) ->
      composeTestRule.runOnUiThread { stack.navigateToTarget(target) }
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
    }
  }
}
