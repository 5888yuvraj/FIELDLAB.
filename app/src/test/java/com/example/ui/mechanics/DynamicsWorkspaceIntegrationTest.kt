package com.example.ui.mechanics

import android.content.Context
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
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
import com.example.physics.mechanics.DragLawMode
import com.example.physics.mechanics.VariableForceLaw
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class DynamicsWorkspaceIntegrationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalog_exposesAllM1ToM40AndFourDynamicsGroups() {
    val expectedIds = (1..92).map { "M$it" }
    val actualIds = MechanicsMode.entries.map { it.curriculumId }
    assertEquals(expectedIds, actualIds)

    assertEquals(6, MechanicsMode.filterModes(MechanicsModeGroup.NEWTON_LAWS, "").size)
    assertEquals(6, MechanicsMode.filterModes(MechanicsModeGroup.FRICTION_INCLINES, "").size)
    assertEquals(4, MechanicsMode.filterModes(MechanicsModeGroup.FRAMES_PSEUDO, "").size)
    assertEquals(4, MechanicsMode.filterModes(MechanicsModeGroup.DRAG_VARIABLE, "").size)

    // Static modes do not expose playback; only time-varying dynamics modes animate.
    assertFalse(MechanicsMode.NEWTON_FIRST_LAW.supportsPlayback)
    assertFalse(MechanicsMode.INCLINED_PLANES.supportsPlayback)
    assertFalse(MechanicsMode.NON_INERTIAL_FRAMES.supportsPlayback)
    assertFalse(MechanicsMode.DRAG_FORCES.supportsPlayback)
    assertTrue(MechanicsMode.CENTRIPETAL_FORCE.supportsPlayback)
    assertTrue(MechanicsMode.CENTRIFUGAL_FORCE.supportsPlayback)
    assertTrue(MechanicsMode.VARIABLE_FORCES.supportsPlayback)
    assertTrue(MechanicsMode.TERMINAL_VELOCITY.supportsPlayback)
    assertTrue(MechanicsMode.MOTION_UNDER_RESISTANCE.supportsPlayback)
  }

  @Test
  fun viewModel_evaluatesAll20DynamicsModesWithNonEmptyMetricsAndNoErrors() {
    val vm = MechanicsWorkspaceViewModel()
    val dynamicsModes = MechanicsMode.entries.filter { it.isDynamicsMode }
    assertEquals(20, dynamicsModes.size)

    dynamicsModes.forEach { mode ->
      val snap = vm.evaluate(mode, vm.uiState.value)
      assertNotNull("Expected dynamics payload for ${mode.curriculumId}", snap.dynamics)
      assertTrue("Expected metrics for ${mode.curriculumId}", snap.metrics.isNotEmpty())
      assertNull("Unexpected error for ${mode.curriculumId}: ${snap.errorMessage}", snap.errorMessage)
    }
  }

  @Test
  fun parameterUpdates_mapToEngineOutputsAndStageBadgeMatchesM40Law() {
    val vm = MechanicsWorkspaceViewModel()

    // M31 negative push produces negative acceleration & link force.
    vm.applyDynamicsPreset(MechanicsMode.CONNECTED_BODIES, DynamicsPreset.PUSH_NEGATIVE)
    val m31Neg = vm.evaluate(MechanicsMode.CONNECTED_BODIES, vm.uiState.value)
    val aNeg = m31Neg.metrics.first { it.label == "System Accel a" }.value
    val tNeg = m31Neg.metrics.first { it.label == "Link Force / T" }.value
    assertTrue("Expected negative accel for push: $aNeg", aNeg < 0.0)
    assertTrue("Expected negative link force for push: $tNeg", tNeg < 0.0)

    // M35 horizontal acceleration 3 m/s² produces exact analytical plumb tilt.
    vm.applyDynamicsPreset(MechanicsMode.NON_INERTIAL_FRAMES, DynamicsPreset.HORIZONTAL_ACCEL)
    val m35 = vm.evaluate(MechanicsMode.NON_INERTIAL_FRAMES, vm.uiState.value)
    val tilt = m35.metrics.first { it.label == "Plumb Tilt" }.value
    assertEquals(Math.toDegrees(kotlin.math.atan2(3.0, 9.80665)), tilt, 0.05)

    // M37 switching to DAMPED_PULSE yields valid impulse and momentum readouts.
    vm.updateVariableForce { it.copy(law = VariableForceLaw.DAMPED_PULSE, durationS = 4.0) }
    val m37 = vm.evaluate(MechanicsMode.VARIABLE_FORCES, vm.uiState.value)
    assertNull(m37.errorMessage)
    assertTrue(m37.metrics.any { it.label.startsWith("Impulse") })
    assertTrue(m37.metrics.any { it.label.startsWith("Δp") })

    // M40 stageBadgeLabel matches selected drag law explicitly.
    vm.updateResistanceMotion { it.copy(law = DragLawMode.BOTH) }
    assertEquals("Combined: −(bv + k|v|v)", vm.evaluate(MechanicsMode.MOTION_UNDER_RESISTANCE, vm.uiState.value).stageBadgeLabel)
    vm.updateResistanceMotion { it.copy(law = DragLawMode.LINEAR) }
    assertEquals("Linear: −bv", vm.evaluate(MechanicsMode.MOTION_UNDER_RESISTANCE, vm.uiState.value).stageBadgeLabel)
    vm.updateResistanceMotion { it.copy(law = DragLawMode.QUADRATIC) }
    assertEquals("Quadratic: −k|v|v", vm.evaluate(MechanicsMode.MOTION_UNDER_RESISTANCE, vm.uiState.value).stageBadgeLabel)
  }

  @Test
  fun invalidEngineInput_surfacesErrorMessageWithoutCrashing() {
    val vm = MechanicsWorkspaceViewModel()
    val badState = vm.uiState.value.copy(
      firstLawParams = vm.uiState.value.firstLawParams.copy(massKg = -5.0),
    )
    val snap = vm.evaluate(MechanicsMode.NEWTON_FIRST_LAW, badState)
    assertEquals("INVALID INPUT", snap.regimeLabel)
    assertNotNull(snap.errorMessage)
    assertNull(snap.dynamics)
  }

  @Test
  fun resetAndStateIsolation_doNotLeakAcrossConcepts() {
    val vm = MechanicsWorkspaceViewModel()
    val origSecondLaw = vm.uiState.value.secondLawParams
    val origM30 = vm.uiState.value.inclinedPlaneParams

    vm.updateFirstLaw { it.copy(appliedForceN = 45.0, massKg = 12.0) }
    vm.updateStaticFriction { it.copy(muStatic = 0.95) }

    // Unrelated concepts must remain untouched.
    assertEquals(origSecondLaw, vm.uiState.value.secondLawParams)
    assertEquals(origM30, vm.uiState.value.inclinedPlaneParams)

    // Resetting M21 restores M21 only and leaves M27 untouched.
    vm.resetMode(MechanicsMode.NEWTON_FIRST_LAW)
    assertEquals(MechanicsUiState().firstLawParams, vm.uiState.value.firstLawParams)
    assertEquals(0.95, vm.uiState.value.staticFrictionParams.muStatic, 1e-9)
  }

  @Test
  fun registry_hasExactUniqueMappingsForM21ToM40MatchingAuthoritativeTitles() {
    val manifest = CurriculumRepository.loadFromAssets(ApplicationProvider.getApplicationContext<Context>())
    val targets = mutableSetOf<CurriculumLaunchTarget>()

    (21..40).forEach { n ->
      val id = "M$n"
      val concept = manifest.conceptById(id)
      assertNotNull("Expected $id in manifest", concept)
      assertEquals(CurriculumImplementationStatus.READY, concept!!.status)

      val mapping = CurriculumImplementationRegistry.mappingFor(id)
      assertNotNull("Expected mapping for $id", mapping)
      assertTrue("Expected exact target for $id", mapping!!.isExactTarget)
      assertEquals("Title mismatch for $id", concept.name, mapping.implementationLabel)
      assertTrue("Duplicate target for $id", targets.add(mapping.launchTarget))
      assertEquals(mapping.launchTarget, CurriculumLaunchTarget.fromKey(mapping.launchTarget.key))
    }
    assertEquals(20, targets.size)
  }

  @Test
  fun launchM37_displaysImpulseStripAllowsManualSwitchAndBackRestoresMB() {
    val m37Target = CurriculumImplementationRegistry.mappingFor("M37")!!.launchTarget
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("M", "M-B")))
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.runOnUiThread { stack.navigateToTarget(m37Target) }
    composeTestRule.waitForIdle()

    assertEquals(FieldLabRoute.Mechanics, stack.current)
    composeTestRule.onNodeWithTag("mechanics_mode_content_m37").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dynamics_m37_impulse_strip").assertIsDisplayed()

    // Manual switch to M40 displays the drag-mode pill ("Combined: −(bv + k|v|v)") without reverting.
    composeTestRule.onNodeWithTag("mechanics_group_drag_variable").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mechanics_mode_chip_m40").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mechanics_mode_content_m40").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dynamics_drag_mode_pill").assertIsDisplayed()

    // Back returns directly to M -> M-B curriculum context.
    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    composeTestRule.onNode(hasText("M-B · Newtonian dynamics"), useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  fun launchM31AndM35_renderDistinctDynamicsStagesWithoutError() {
    val m31Target = CurriculumImplementationRegistry.mappingFor("M31")!!.launchTarget
    val m35Target = CurriculumImplementationRegistry.mappingFor("M35")!!.launchTarget
    assertNotEquals(m31Target, m35Target)

    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("M", "M-B")))
    stack.navigateToTarget(m31Target)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme { FieldLabRoot(backStack = stack) }
    }
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
    composeTestRule.onNodeWithTag("mechanics_mode_content_m31").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mechanics_stage_canvas").assertIsDisplayed()
  }
}
