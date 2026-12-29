package com.example.ui.home

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class FieldLabNavigationAndHomeTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun backStack_deduplicatesAndPopsToActualPreviousDestination() {
    val stack = FieldLabBackStack()
    assertEquals(FieldLabRoute.Home, stack.current)
    assertFalse(stack.canPop)
    assertFalse(stack.pop())

    // Duplicate Home navigation is ignored.
    assertFalse(stack.navigateTo(FieldLabRoute.Home))
    assertEquals(listOf(FieldLabRoute.Home), stack.snapshot())

    // Navigate to Oscillations; duplicate consecutive push is ignored.
    assertTrue(stack.navigateTo(FieldLabRoute.Oscillations))
    assertFalse(stack.navigateTo(FieldLabRoute.Oscillations))
    assertEquals(listOf(FieldLabRoute.Home, FieldLabRoute.Oscillations), stack.snapshot())

    // Navigate deeper to Acoustics; pop returns strictly to Oscillations (not Electromagnetism).
    assertTrue(stack.navigateTo(FieldLabRoute.Acoustics))
    assertEquals(
      listOf(FieldLabRoute.Home, FieldLabRoute.Oscillations, FieldLabRoute.Acoustics),
      stack.snapshot(),
    )
    assertTrue(stack.pop())
    assertEquals(FieldLabRoute.Oscillations, stack.current)

    // Popping again returns to Home and stops at root.
    assertTrue(stack.pop())
    assertEquals(FieldLabRoute.Home, stack.current)
    assertFalse(stack.canPop)
    assertFalse(stack.pop())

    // returnHome resets multi-entry stack cleanly.
    stack.navigateTo(FieldLabRoute.Electromagnetism)
    stack.navigateTo(FieldLabRoute.Acoustics)
    stack.returnHome()
    assertEquals(listOf(FieldLabRoute.Home), stack.snapshot())

    // Round-trip key lookup covers every destination.
    FieldLabRoute.all.forEach { route ->
      assertEquals(route, FieldLabRoute.fromKey(route.key))
    }
    assertEquals(FieldLabRoute.Home, FieldLabRoute.fromKey("unknown_route"))
  }

  @Test
  fun homeDashboard_isDefaultAndOpensEachExistingModule() {
    val stack = FieldLabBackStack()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Home is the initial destination with no simulation shell bar.
    composeTestRule.onNodeWithTag("home_dashboard_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_offline_badge").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_electromagnetism").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_oscillations").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_acoustics").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_optics").assertExists()
    composeTestRule.onNodeWithTag("app_shell_top_bar").assertDoesNotExist()
    composeTestRule.onNodeWithTag("electromagnetism_screen").assertDoesNotExist()
    composeTestRule.onNodeWithTag("oscillations_screen").assertDoesNotExist()
    composeTestRule.onNodeWithTag("acoustics_screen").assertDoesNotExist()
    composeTestRule.onNodeWithTag("optics_screen").assertDoesNotExist()

    // Open Electromagnetism and return via Back icon.
    composeTestRule.onNodeWithTag("home_card_electromagnetism").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Electromagnetism, stack.current)
    composeTestRule.onNodeWithTag("app_shell_top_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("electromagnetism_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_back_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Home, stack.current)
    composeTestRule.onNodeWithTag("home_dashboard_screen").assertIsDisplayed()

    // Open Oscillations and return via Home icon.
    composeTestRule.onNodeWithTag("home_card_oscillations").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Oscillations, stack.current)
    composeTestRule.onNodeWithTag("oscillations_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_home_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Home, stack.current)
    composeTestRule.onNodeWithTag("home_dashboard_screen").assertIsDisplayed()

    // Open Acoustics and return via Back icon.
    composeTestRule.onNodeWithTag("home_card_acoustics").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Acoustics, stack.current)
    composeTestRule.onNodeWithTag("acoustics_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_back_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Home, stack.current)
    composeTestRule.onNodeWithTag("home_dashboard_screen").assertIsDisplayed()

    // Open Optics and return via Back icon (scroll on Home with autoAdvance enabled).
    composeTestRule.mainClock.autoAdvance = true
    composeTestRule.onNodeWithTag("home_card_optics").performScrollTo()
    composeTestRule.waitForIdle()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag("home_card_optics").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Optics, stack.current)
    composeTestRule.onNodeWithTag("optics_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_back_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(FieldLabRoute.Home, stack.current)
    composeTestRule.onNodeWithTag("home_dashboard_screen").assertIsDisplayed()
  }

  @Test
  fun systemBack_returnsToActualPreviousDestinationInStack() {
    val stack = FieldLabBackStack(
      listOf(FieldLabRoute.Home, FieldLabRoute.Oscillations, FieldLabRoute.Acoustics),
    )
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("acoustics_screen").assertIsDisplayed()

    // First system Back pops Acoustics -> Oscillations (NOT Electromagnetism).
    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("oscillations_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("electromagnetism_screen").assertDoesNotExist()
    composeTestRule.onNodeWithTag("acoustics_screen").assertDoesNotExist()

    // Second system Back pops Oscillations -> Home.
    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("home_dashboard_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_shell_top_bar").assertDoesNotExist()
  }

  @Test
  @Config(sdk = [36], qualifiers = "w840dp-h600dp-xxhdpi")
  fun homeDashboard_rendersCleanlyOnWideLandscapeWindow() {
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot()
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("home_dashboard_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_electromagnetism").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_oscillations").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_acoustics").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_optics").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_approach_card").performScrollTo().assertIsDisplayed()
  }
}
