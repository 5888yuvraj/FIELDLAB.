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
class GravitationSpaceFlightWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalogAndViewModel_coverAllG1ToG75With24GroupsAndZeroErrors() {
    assertEquals((1..75).map { "G$it" }, GravitationMode.entries.map { it.curriculumId })
    assertEquals(24, GravitationModeGroup.entries.count { it != GravitationModeGroup.ALL })
    assertEquals(75, GravitationMode.filterByGroup(GravitationModeGroup.ALL).size)

    val vm = GravitationViewModel()
    val state = vm.uiState.value
    GravitationMode.entries.forEach { mode ->
      val snap = vm.evaluate(mode, state)
      assertNull("Unexpected error in ${mode.curriculumId}: ${snap.errorMessage}", snap.errorMessage)
      assertNotNull("Missing payload in ${mode.curriculumId}", snap.payload)
      assertTrue("Missing metrics in ${mode.curriculumId}", snap.formattedMetrics.isNotEmpty())
    }
  }

  @Test
  fun registry_mapsAllG64ToG75WithExactAuthoritativeTitlesInGroupGD() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val manifest = CurriculumRepository.loadFromAssets(ctx)

    (64..75).forEach { n ->
      val id = "G$n"
      val concept = manifest.conceptById(id)
      assertNotNull("Missing concept $id", concept)
      assertEquals(CurriculumImplementationStatus.READY, concept!!.status)
      assertEquals("G-D", concept.groupCode)
      val mapping = CurriculumImplementationRegistry.mappingFor(id)
      assertNotNull("Missing mapping for $id", mapping)
      assertTrue("Expected exact target for $id", mapping!!.isExactTarget)
      assertEquals("Title mismatch for $id", concept.name, mapping.implementationLabel)
      assertEquals(mapping.launchTarget, CurriculumLaunchTarget.fromKey(mapping.launchTarget.key))
    }
  }

  @Test
  fun compose_launchTargetsG64G66G71G75WithGroupChipAndBack() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("G", "G-D")))
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.PLANETARY_MOTION))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g64").assertIsDisplayed()
    composeTestRule.onNodeWithTag("grav_play_pause_button").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.LUNAR_SOLAR_ECLIPSES))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g66").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.ROCKET_PROPULSION))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g71").assertIsDisplayed()

    composeTestRule.onNodeWithTag("grav_group_chip_reentry_debris").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g73").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.SPACE_DEBRIS_COLLISION))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g75").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Curriculum("G", "G-D"), stack.current)
  }
}
