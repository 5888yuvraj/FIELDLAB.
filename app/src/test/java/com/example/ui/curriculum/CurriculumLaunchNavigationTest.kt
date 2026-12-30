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
import com.example.ui.mechanics.MechanicsMode
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.optics.OpticsMode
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

    assertEquals(157, mappings.size)
    assertEquals(155, CurriculumImplementationRegistry.exactTargetCount)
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
      }
    }

    // Specifically verify the two documented workbench-only mappings.
    val em16 = CurriculumImplementationRegistry.mappingFor("EM16")!!
    val e15 = CurriculumImplementationRegistry.mappingFor("E15")!!
    assertFalse(em16.isExactTarget)
    assertFalse(e15.isExactTarget)

    // Verify PLANNED concepts remain unmapped.
    listOf("W1", "W22", "EM24", "E10", "O56").forEach { plannedId ->
      assertNull(CurriculumImplementationRegistry.mappingFor(plannedId))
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
}
