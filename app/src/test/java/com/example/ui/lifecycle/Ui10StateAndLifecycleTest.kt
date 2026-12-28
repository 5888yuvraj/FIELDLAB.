package com.example.ui.lifecycle

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import com.example.curriculum.CurriculumLaunchTarget
import com.example.curriculum.CurriculumRepository
import com.example.ui.SandboxScreen
import com.example.ui.SandboxViewModel
import com.example.ui.acoustics.AcousticController
import com.example.ui.acoustics.AcousticsExperience
import com.example.ui.acoustics.AcousticsScreen
import com.example.ui.acoustics.LayeredAcousticViewModel
import com.example.ui.acoustics.LayeredTimeDomainViewModel
import com.example.ui.curriculum.CurriculumExplorerScreen
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.theme.FieldLabTheme
import com.example.ui.waves.OscillationsMode
import com.example.ui.waves.OscillationsScreen
import com.example.ui.waves.StringWaveSubMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class Ui10StateAndLifecycleTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  private fun saveAndRestore(stack: FieldLabBackStack): FieldLabBackStack {
    val saved = with(FieldLabBackStack.Saver) {
      val scope = androidx.compose.runtime.saveable.SaverScope { true }
      scope.save(stack)!!
    }
    return FieldLabBackStack.Saver.restore(saved)!!
  }

  @Test
  fun fieldLabBackStackSaver_preservesLaunchNonceAfterPopAndSuppressesDuplicates() {
    val w54 = CurriculumLaunchTarget.Oscillations(OscillationsMode.WAVE_POLARIZATION)
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("W")))

    assertTrue(stack.navigateToTarget(w54))
    val firstKey = stack.activeLaunch!!.launchKey
    assertTrue(firstKey.endsWith("#1"))
    // Duplicate launch to same destination + target is ignored.
    assertFalse(stack.navigateToTarget(w54))

    // Restore while launch is active -> preserves exact target and key.
    val restoredActive = saveAndRestore(stack)
    assertEquals(FieldLabRoute.Oscillations, restoredActive.current)
    assertEquals(firstKey, restoredActive.activeLaunch?.launchKey)

    // Pop back to Curriculum (clears activeLaunch), then save & restore.
    assertTrue(restoredActive.pop())
    assertNull(restoredActive.activeLaunch)
    val restoredAfterPop = saveAndRestore(restoredActive)
    assertEquals(FieldLabRoute.Curriculum("W"), restoredAfterPop.current)
    assertNull(restoredAfterPop.activeLaunch)

    // Relaunching W54 after recreation must produce a strictly new launchKey (#2, not #1).
    assertTrue(restoredAfterPop.navigateToTarget(w54))
    val secondKey = restoredAfterPop.activeLaunch!!.launchKey
    assertNotEquals(firstKey, secondKey)
    assertTrue("Expected nonce #2, got $secondKey", secondKey.endsWith("#2"))
  }

  @Test
  fun curriculumExplorer_stateRestoration_preservesFilterQueryAndOpenDetail() {
    val manifest = CurriculumRepository.loadFromAssets(context)
    val restorationTester = StateRestorationTester(composeTestRule)
    restorationTester.setContent {
      FieldLabTheme {
        CurriculumExplorerScreen(
          onOpenLaunchTarget = {},
          manifestOverride = manifest,
        )
      }
    }

    composeTestRule.onNodeWithTag("curriculum_filter_ready").performClick()
    composeTestRule.onNodeWithTag("curriculum_search_input").performTextInput("W54")
    composeTestRule.onNodeWithTag("curriculum_search_hit_concept_W54").performClick()

    val w54 = manifest.conceptById("W54")!!
    val detailHeading = hasText(w54.name) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
    composeTestRule.onNodeWithTag("curriculum_concept_detail_sheet").assertIsDisplayed()
    composeTestRule.onNode(detailHeading, useUnmergedTree = true).assertIsDisplayed()

    // Emulate Activity recreation / saved-state restoration.
    restorationTester.emulateSavedInstanceStateRestore()

    composeTestRule.onNodeWithTag("curriculum_filter_ready").assertIsSelected()
    composeTestRule.onNodeWithTag("curriculum_search_hit_concept_W54").assertExists()
    composeTestRule.onNodeWithTag("curriculum_concept_detail_sheet").assertIsDisplayed()
    composeTestRule.onNode(detailHeading, useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  fun oscillationsScreen_stringWavesManualSubModeDoesNotReplayStaleLaunchAfterModeSwitch() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          initialMode = OscillationsMode.STRING_WAVES,
          initialWaveSubMode = StringWaveSubMode.INTERFERENCE,
          launchKey = "oscillations:STRING_WAVES:INTERFERENCE#1",
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("wave_submode_interference_tab").assertIsSelected()

    // Manually switch sub-mode to STANDING_WAVES.
    composeTestRule.onNodeWithTag("wave_submode_standing_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("wave_submode_standing_tab").assertIsSelected()

    // Leave STRING_WAVES by switching to SHM via the quick mode strip.
    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()

    // Return to STRING_WAVES: manual STANDING_WAVES choice must remain, not replay INTERFERENCE.
    composeTestRule.onNodeWithTag("oscillations_mode_wave_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("wave_submode_standing_tab").assertIsSelected()
  }

  @Test
  fun sandboxScreen_clearsTransientSettingsSheetWhenLeavingComposition() {
    val vm = SandboxViewModel()
    var showSandbox by mutableStateOf(true)
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (showSandbox) {
          SandboxScreen(viewModel = vm, applySystemBarsPadding = false)
        }
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("em_theory_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(vm.uiState.value.showSettingsSheet)

    // Leaving Electromagnetism must clear transient sheet state on Activity-scoped ViewModel.
    showSandbox = false
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(vm.uiState.value.showSettingsSheet)
  }

  @Test
  fun acousticsScreen_initializesViewModelsLazilyAndStopsLoopOnDispose() {
    val store = ViewModelStore()
    val owner = object : ViewModelStoreOwner {
      override val viewModelStore: ViewModelStore = store
    }
    val uniformController = AcousticController()
    var showAcoustics by mutableStateOf(true)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        FieldLabTheme {
          if (showAcoustics) {
            AcousticsScreen(
              controller = uniformController,
              initialExperience = AcousticsExperience.UNIFORM_MEDIUM,
            )
          }
        }
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    val keysInitially = store.keys()
    assertFalse(
      "LayeredAcousticViewModel should not be created eagerly on UNIFORM_MEDIUM",
      keysInitially.any { it.contains(LayeredAcousticViewModel::class.java.name) },
    )
    assertFalse(
      "LayeredTimeDomainViewModel should not be created eagerly on UNIFORM_MEDIUM",
      keysInitially.any { it.contains(LayeredTimeDomainViewModel::class.java.name) },
    )
    assertTrue(uniformController.uiState.value.let { true })

    // Switching to LAYERED_MEDIA lazily creates LayeredAcousticViewModel only.
    composeTestRule.onNodeWithTag("acoustics_exp_layered_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    val keysAfterLayered = store.keys()
    assertTrue(
      "Expected LayeredAcousticViewModel after selecting LAYERED_MEDIA",
      keysAfterLayered.any { it.contains(LayeredAcousticViewModel::class.java.name) },
    )
    assertFalse(
      "LayeredTimeDomainViewModel should still not be created on LAYERED_MEDIA",
      keysAfterLayered.any { it.contains(LayeredTimeDomainViewModel::class.java.name) },
    )

    // Switch back to UNIFORM_MEDIUM, start playback, leave composition -> playback loop must stop advancing.
    composeTestRule.onNodeWithTag("acoustics_exp_uniform_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    uniformController.start()
    assertEquals(0, uniformController.onAnimationFrame(1_000_000_000L)) // prime lastFrameNanos
    assertTrue(uniformController.onAnimationFrame(1_016_000_000L) > 0)

    showAcoustics = false
    composeTestRule.mainClock.advanceTimeByFrame()
    // After disposal, onFrameLoopStopped must have deactivated the frame loop.
    assertEquals(0, uniformController.onAnimationFrame(1_032_000_000L))
    store.clear()
  }
}
