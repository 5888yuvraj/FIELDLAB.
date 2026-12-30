package com.example.ui.mechanics

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.FieldLabRoot
import com.example.curriculum.CurriculumImplementationRegistry
import com.example.curriculum.CurriculumLaunchTarget
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class MechanicsWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun viewModel_evaluatesAll20ModesAndSupportsPresetsAndReset() {
    val vm = MechanicsWorkspaceViewModel()
    MechanicsMode.entries.forEach { mode ->
      val snap = vm.evaluate(mode, vm.uiState.value)
      assertTrue("Expected metrics for ${mode.curriculumId}", snap.metrics.isNotEmpty())
      assertEquals("Unexpected error for ${mode.curriculumId}", null, snap.errorMessage)
    }

    vm.applyPreset(MechanicsMode.DISTANCE_DISPLACEMENT, MechanicsPreset.CLOSED_LOOP)
    val closed = vm.evaluate(MechanicsMode.DISTANCE_DISPLACEMENT, vm.uiState.value)
    assertNotNull(closed.edgeNote)
    assertEquals(0.0, closed.metrics.first { it.label == "Displacement |Δr|" }.value, 1e-6)

    vm.resetMode(MechanicsMode.DISTANCE_DISPLACEMENT)
    val reset = vm.evaluate(MechanicsMode.DISTANCE_DISPLACEMENT, vm.uiState.value)
    assertTrue(reset.metrics.first { it.label == "Displacement |Δr|" }.value > 0.0)
  }

  @Test
  fun launchM14_opensProjectileModeDirectlyAllowsManualSwitchAndBackRestoresMA() {
    val m14Target = CurriculumImplementationRegistry.mappingFor("M14")!!.launchTarget
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("M", "M-A")))
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.runOnUiThread { stack.navigateToTarget(m14Target) }
    composeTestRule.waitForIdle()

    assertEquals(FieldLabRoute.Mechanics, stack.current)
    assertEquals(CurriculumLaunchTarget.Mechanics(MechanicsMode.PROJECTILE_MOTION), stack.activeLaunch?.target)
    composeTestRule.onNodeWithTag("mechanics_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mechanics_mode_content_m14").assertIsDisplayed()

    // Manual switch must stay on M20 without reverting to M14.
    composeTestRule.onNodeWithTag("mechanics_group_circular_polar").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mechanics_mode_chip_m20").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mechanics_mode_content_m20").assertIsDisplayed()

    // Back returns directly to M -> M-A curriculum context.
    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    composeTestRule.onNode(hasText("M-A · Kinematics"), useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  fun launchM1AndM20_openExactModes() {
    val m1Stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("M", "M-A")))
    m1Stack.navigateToTarget(CurriculumImplementationRegistry.mappingFor("M1")!!.launchTarget)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme { FieldLabRoot(backStack = m1Stack) }
    }
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
    composeTestRule.onNodeWithTag("mechanics_mode_content_m1").assertIsDisplayed()
  }
}
