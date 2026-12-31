package com.example.ui.mechanics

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
import com.example.ui.gravitation.GravitationMode
import com.example.ui.gravitation.GravitationViewModel
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.theme.FieldLabTheme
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
class ExtendedMechanicsAndGravitationWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalog_preservesExistingFlagsAndAddsExtendedGroupsAndStaticPlaybackFlags() {
    val extendedIds = MechanicsMode.entries.filter { it.isExtendedMechanicsMode }.map { it.curriculumId }
    assertEquals((76..92).map { "M$it" }, extendedIds)

    assertEquals(5, MechanicsMode.filterModes(MechanicsModeGroup.PENDULUMS_COUPLED, "").size)
    assertEquals(6, MechanicsMode.filterModes(MechanicsModeGroup.ELASTICITY_MODULI, "").size)
    assertEquals(5, MechanicsMode.filterModes(MechanicsModeGroup.ANALYTICAL_MECHANICS, "").size)
    assertEquals(1, MechanicsMode.filterModes(MechanicsModeGroup.RIGID_BODY_DYNAMICS, "").size)

    // Existing mode flags remain untouched
    assertEquals((41..55).map { "M$it" }, MechanicsMode.entries.filter { it.isWorkEnergyMode }.map { it.curriculumId })
    assertEquals((56..75).map { "M$it" }, MechanicsMode.entries.filter { it.isAdvancedMechanicsMode }.map { it.curriculumId })

    // Static M-E modes must not animate; time-varying ones must animate
    assertFalse(MechanicsMode.ELASTICITY_DEFORMATION.supportsPlayback)
    assertFalse(MechanicsMode.HOOKES_LAW.supportsPlayback)
    assertFalse(MechanicsMode.GENERALIZED_COORDINATES.supportsPlayback)
    assertFalse(MechanicsMode.PRINCIPLE_OF_LEAST_ACTION.supportsPlayback)
    assertTrue(MechanicsMode.COUPLED_MECHANICAL_SYSTEMS.supportsPlayback)
    assertTrue(MechanicsMode.SIMPLE_PENDULUM.supportsPlayback)
    assertTrue(MechanicsMode.LAGRANGIAN_MECHANICS.supportsPlayback)
    assertTrue(MechanicsMode.RIGID_BODY_DYNAMICS.supportsPlayback)
  }

  @Test
  fun viewModels_evaluateAllM76ToM92AndG1ToG3CleanlyWithMetrics() {
    val mechVm = MechanicsWorkspaceViewModel()
    val mechState = mechVm.uiState.value
    MechanicsMode.entries.filter { it.isExtendedMechanicsMode }.forEach { mode ->
      val snap = mechVm.evaluate(mode, mechState)
      assertNull("Unexpected error in ${mode.curriculumId}: ${snap.errorMessage}", snap.errorMessage)
      assertNotNull("Expected extended snapshot for ${mode.curriculumId}", snap.extended)
      assertTrue("Expected metrics for ${mode.curriculumId}", snap.metrics.isNotEmpty())
    }

    val gravVm = GravitationViewModel()
    val gravState = gravVm.uiState.value
    GravitationMode.entries.forEach { mode ->
      val snap = gravVm.evaluate(mode, gravState)
      assertNull("Unexpected error in ${mode.curriculumId}: ${snap.errorMessage}", snap.errorMessage)
      assertNotNull("Expected gravitation payload for ${mode.curriculumId}", snap.payload)
      assertTrue("Expected formatted metrics for ${mode.curriculumId}", snap.formattedMetrics.isNotEmpty())
    }
  }

  @Test
  fun registry_mapsAllM76ToM92AndG1ToG3WithExactTitlesAndRoundTrips() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val manifest = CurriculumRepository.loadFromAssets(ctx)
    val expectedIds = (76..92).map { "M$it" } + listOf("G1", "G2", "G3")

    expectedIds.forEach { id ->
      val concept = manifest.conceptById(id)
      assertNotNull("Missing concept $id in manifest", concept)
      assertEquals(CurriculumImplementationStatus.READY, concept!!.status)
      val mapping = CurriculumImplementationRegistry.mappingFor(id)
      assertNotNull("Missing mapping for $id", mapping)
      assertTrue("Expected exact target for $id", mapping!!.isExactTarget)
      assertEquals("Label mismatch for $id", concept.name, mapping.implementationLabel)
      assertEquals(mapping.launchTarget, CurriculumLaunchTarget.fromKey(mapping.launchTarget.key))
    }
  }

  @Test
  fun compose_launchesM76AndM92AndReturnsToCurriculumME() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("M", "M-E")))
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    stack.navigateToTarget(CurriculumLaunchTarget.Mechanics(MechanicsMode.COUPLED_MECHANICAL_SYSTEMS))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mechanics_mode_content_m76").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Mechanics(MechanicsMode.RIGID_BODY_DYNAMICS))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mechanics_mode_content_m92").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Curriculum("M", "M-E"), stack.current)
  }

  @Test
  fun compose_opensGravitationFromHomeAndSwitchesG1ToG3WithBackToGA() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home))
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("home_card_gravitation").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Gravitation, stack.current)
    composeTestRule.onNodeWithTag("gravitation_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("grav_mode_content_g1").assertIsDisplayed()

    composeTestRule.onNodeWithTag("grav_mode_chip_g2").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g2").assertIsDisplayed()

    composeTestRule.onNodeWithTag("grav_mode_chip_g3").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g3").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Home, stack.current)

    // Launch directly from Curriculum G-A target and confirm Back returns to G-A
    stack.navigateTo(FieldLabRoute.Curriculum("G", "G-A"))
    stack.navigateToTarget(CurriculumLaunchTarget.Gravitation(GravitationMode.GRAVITATIONAL_FIELD))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grav_mode_content_g3").assertIsDisplayed()
    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Curriculum("G", "G-A"), stack.current)
  }
}
