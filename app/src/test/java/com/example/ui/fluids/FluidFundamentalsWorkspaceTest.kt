package com.example.ui.fluids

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
class FluidFundamentalsWorkspaceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalogAndViewModel_coverAllF1ToF79With22GroupsAndZeroErrors() {
    assertEquals((1..79).map { "F$it" }, FluidMode.entries.map { it.curriculumId })
    assertEquals(22, FluidModeGroup.entries.count { it != FluidModeGroup.ALL })
    assertEquals(79, FluidMode.filterByGroup(FluidModeGroup.ALL).size)

    val vm = FluidViewModel()
    val state = vm.uiState.value
    FluidMode.entries.forEach { mode ->
      val snap = vm.evaluate(mode, state)
      assertNull("Unexpected error in ${mode.curriculumId}: ${snap.errorMessage}", snap.errorMessage)
      assertNotNull("Missing payload in ${mode.curriculumId}", snap.payload)
      assertTrue("Missing metrics in ${mode.curriculumId}", snap.formattedMetrics.isNotEmpty())
    }
  }

  @Test
  fun registry_mapsAllF1ToF79AcrossFAToFEWithExactTitles() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val manifest = CurriculumRepository.loadFromAssets(ctx)

    (1..79).forEach { n ->
      val id = "F$n"
      val expectedGroup = when {
        n <= 16 -> "F-A"
        n <= 34 -> "F-B"
        n <= 49 -> "F-C"
        n <= 59 -> "F-D"
        else -> "F-E"
      }
      val concept = manifest.conceptById(id)
      assertNotNull("Missing concept $id", concept)
      assertEquals(CurriculumImplementationStatus.READY, concept!!.status)
      assertEquals(expectedGroup, concept.groupCode)
      val mapping = CurriculumImplementationRegistry.mappingFor(id)
      assertNotNull("Missing mapping for $id", mapping)
      assertTrue("Expected exact target for $id", mapping!!.isExactTarget)
      assertEquals("Title mismatch for $id", concept.name, mapping.implementationLabel)
      assertEquals(mapping.launchTarget, CurriculumLaunchTarget.fromKey(mapping.launchTarget.key))
    }
  }

  @Test
  fun compose_homeCardAndRepresentativeLaunchTargetsWithBackNavigation() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home))
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("home_card_fluids").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("fluid_mode_content_f1").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.HYDROSTATIC_PRESSURE))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f5").assertIsDisplayed()

    composeTestRule.onNodeWithTag("fluid_group_chip_pascal_hydraulics").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f7").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.HYDRAULIC_PRESS))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f8").assertIsDisplayed()
    composeTestRule.onNodeWithTag("fluid_play_pause_button").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.ATMOSPHERIC_PRESSURE))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f9").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.STABILITY_FLOATING_BODIES))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f16").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.STREAKLINES))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f19").assertIsDisplayed()
    composeTestRule.onNodeWithTag("fluid_play_pause_button").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.BERNOULLIS_PRINCIPLE))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f28").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.VENTURI_EFFECT))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f29").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.NAVIER_STOKES))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f34").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.NON_NEWTONIAN_FLUIDS))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f39").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.SKIN_FRICTION))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f48").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.TURBULENCE_VORTICES))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f49").assertIsDisplayed()
    composeTestRule.onNodeWithTag("fluid_play_pause_button").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.LIQUID_DROP_PRESSURE))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f56").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.SOAP_BUBBLE_PRESSURE))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f57").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.POTENTIAL_FLOW))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f63").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.SUPERSONIC_FLOW))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f68").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.HYPERSONIC_FLOW))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f69").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.CFD))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f74").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.SHALLOW_WATER_EQUATIONS))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f77").assertIsDisplayed()

    stack.navigateToTarget(CurriculumLaunchTarget.Fluids(FluidMode.HYDRAULIC_JUMPS))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fluid_mode_content_f79").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Home, stack.current)
  }
}
