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
class GravitationCi8WorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalogAndViewModel_coverAllG1ToG75With24GroupsAndPlaybackEffect() {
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

    listOf(
      GravitationMode.BINARY_STAR_SYSTEMS,
      GravitationMode.GRAVITATIONAL_WAVES,
      GravitationMode.SOLAR_SYSTEM_DYNAMICS,
    ).forEach { mode ->
      vm.setPlaybackPhase(0.2)
      val early = vm.evaluate(mode, vm.uiState.value).payload
      vm.setPlaybackPhase(0.8)
      val late = vm.evaluate(mode, vm.uiState.value).payload
      assertNotEquals("Expected playbackPhase to update ${mode.curriculumId}", early, late)
    }
  }

  @Test
  fun registry_mapsAllG44ToG63WithExactAuthoritativeTitlesAndGroups() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val manifest = CurriculumRepository.loadFromAssets(ctx)

    (44..63).forEach { n ->
      val id = "G$n"
      val concept = manifest.conceptById(id)
      assertNotNull("Missing concept $id", concept)
      assertEquals(CurriculumImplementationStatus.READY, concept!!.status)
      val mapping = CurriculumImplementationRegistry.mappingFor(id)
      assertNotNull("Missing mapping for $id", mapping)
      assertTrue("Expected exact target for $id", mapping!!.isExactTarget)
      assertEquals("Title mismatch for $id", concept.name, mapping.implementationLabel)
      assertEquals(mapping.launchTarget, CurriculumLaunchTarget.fromKey(mapping.launchTarget.key))
      val expectedGroup = if (n <= 62) "G-C" else "G-D"
      assertEquals("Group mismatch for $id", expectedGroup, concept.groupCode)
    }
  }

  @Test
  fun compose_launchTargetsG44G53G59G63WithGroupChipAndBack() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("G", "G-C")))
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.CHAOTIC_ORBITAL_DYNAMICS))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g44").assertIsDisplayed()
    composeTestRule.onNodeWithTag("grav_play_pause_button").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.GRAVITATIONAL_TIME_DILATION))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g53").assertIsDisplayed()
    composeTestRule.onNodeWithTag("grav_play_pause_button").assertDoesNotExist()

    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.GRAVITATIONAL_WAVES))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g59").assertIsDisplayed()
    composeTestRule.onNodeWithTag("grav_play_pause_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("grav_group_chip_solar_system").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g63").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Curriculum("G", "G-C"), stack.current)

    stack.navigateTo(FieldLabRoute.Curriculum("G", "G-D"))
    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.SOLAR_SYSTEM_DYNAMICS))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g63").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Curriculum("G", "G-D"), stack.current)
  }
}
