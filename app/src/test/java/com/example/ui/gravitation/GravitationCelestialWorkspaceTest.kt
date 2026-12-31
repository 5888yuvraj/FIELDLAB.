package com.example.ui.gravitation

import android.content.Context
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.FieldLabRoot
import com.example.curriculum.CurriculumImplementationRegistry
import com.example.curriculum.CurriculumImplementationStatus
import com.example.curriculum.CurriculumLaunchTarget
import com.example.curriculum.CurriculumRepository
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
class GravitationCelestialWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalogAndViewModel_coverAllG1ToG43With14GroupsAndPlaybackEffect() {
    assertEquals((1..75).map { "G$it" }, GravitationMode.entries.map { it.curriculumId })
    assertEquals(24, GravitationModeGroup.entries.count { it != GravitationModeGroup.ALL })
    assertEquals(75, GravitationMode.filterByGroup(GravitationModeGroup.ALL).size)

    val vm = GravitationViewModel()
    val state = vm.uiState.value
    GravitationMode.entries.forEach { mode ->
      val snap = vm.evaluate(mode, state)
      assertNull("Unexpected error for ${mode.curriculumId}: ${snap.errorMessage}", snap.errorMessage)
      assertNotNull("Expected payload for ${mode.curriculumId}", snap.payload)
      assertTrue("Expected metrics for ${mode.curriculumId}", snap.formattedMetrics.isNotEmpty())
    }

    // Verify playback phase updates playback-capable mode state (e.g., G41 two-body phase)
    vm.setPlaybackPhase(0.25)
    val early = vm.evaluate(GravitationMode.TWO_BODY_PROBLEM, vm.uiState.value).payload
    vm.setPlaybackPhase(0.75)
    val late = vm.evaluate(GravitationMode.TWO_BODY_PROBLEM, vm.uiState.value).payload
    assertNotEquals("Expected playbackPhase to advance G41 state", early, late)
  }

  @Test
  fun registry_mapsAllG24ToG43WithExactAuthoritativeTitlesAndGroups() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val manifest = CurriculumRepository.loadFromAssets(ctx)

    (24..43).forEach { n ->
      val id = "G$n"
      val concept = manifest.conceptById(id)
      assertNotNull("Missing concept $id", concept)
      assertEquals(CurriculumImplementationStatus.READY, concept!!.status)
      val mapping = CurriculumImplementationRegistry.mappingFor(id)
      assertNotNull("Missing mapping for $id", mapping)
      assertTrue("Expected exact target for $id", mapping!!.isExactTarget)
      assertEquals("Title mismatch for $id", concept.name, mapping.implementationLabel)
      assertEquals(mapping.launchTarget, CurriculumLaunchTarget.fromKey(mapping.launchTarget.key))
      val expectedGroup = if (n <= 40) "G-B" else "G-C"
      assertEquals("Group mismatch for $id", expectedGroup, concept.groupCode)
    }
  }

  @Test
  fun compose_launchG24PlaybackG32G39G43AndMultiBodyGroupFilterWithBack() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("G", "G-B")))
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    // Launch G24 and verify playback button exists and toggles safely
    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.POLAR_SATELLITES))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g24").assertIsDisplayed()
    composeTestRule.onNodeWithTag("grav_play_pause_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("grav_play_pause_button").performClick()

    // Navigate directly to G32 (Hohmann) and G39 (Lagrange)
    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.HOHMANN_TRANSFERS))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g32").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.LAGRANGE_POINTS))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g39").assertIsDisplayed()
    composeTestRule.onNodeWithTag("grav_play_pause_button").assertDoesNotExist()

    // Switch via Multi-Body group chip to G41
    composeTestRule.onNodeWithTag("grav_group_chip_multi_body").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g41").assertIsDisplayed()

    // Back returns straight to G-B curriculum context
    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Curriculum("G", "G-B"), stack.current)

    // Launch G43 from G-C and verify Back returns to G-C
    stack.navigateTo(FieldLabRoute.Curriculum("G", "G-C"))
    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.RESTRICTED_THREE_BODY))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g43").assertIsDisplayed()
    composeTestRule.onNodeWithTag("grav_play_pause_button").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Curriculum("G", "G-C"), stack.current)
  }
}
