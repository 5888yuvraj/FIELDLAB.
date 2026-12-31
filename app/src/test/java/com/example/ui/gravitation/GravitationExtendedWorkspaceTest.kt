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
class GravitationExtendedWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalogAndViewModel_coverAllG1ToG23With7GroupsAndZeroErrors() {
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
  }

  @Test
  fun registry_mapsAllG1ToG23WithExactAuthoritativeTitlesAndGroups() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val manifest = CurriculumRepository.loadFromAssets(ctx)

    (1..23).forEach { n ->
      val id = "G$n"
      val concept = manifest.conceptById(id)
      assertNotNull("Missing concept $id", concept)
      assertEquals(CurriculumImplementationStatus.READY, concept!!.status)
      val mapping = CurriculumImplementationRegistry.mappingFor(id)
      assertNotNull("Missing mapping for $id", mapping)
      assertTrue("Expected exact target for $id", mapping!!.isExactTarget)
      assertEquals("Title mismatch for $id", concept.name, mapping.implementationLabel)
      assertEquals(mapping.launchTarget, CurriculumLaunchTarget.fromKey(mapping.launchTarget.key))
      val expectedGroup = if (n <= 15) "G-A" else "G-B"
      assertEquals("Group mismatch for $id", expectedGroup, concept.groupCode)
    }
  }

  @Test
  fun compose_groupFilterAndLaunchTargetsG15G20G23WithBackNavigation() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("G", "G-B")))
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    // Launch G20 from G-B and verify content + Back to G-B
    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.ELLIPTICAL_ORBITS))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g20").assertIsDisplayed()

    // Switch to G23 via Geostationary group chip
    composeTestRule.onNodeWithTag("grav_group_chip_geostationary").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g23").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Curriculum("G", "G-B"), stack.current)

    // Launch G15 from G-A and verify Back to G-A
    stack.navigateTo(FieldLabRoute.Curriculum("G", "G-A"))
    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.UNIFORM_SPHERE_FIELD))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g15").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Curriculum("G", "G-A"), stack.current)
  }
}
