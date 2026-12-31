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
import com.example.physics.mechanics.InertiaShapePreset
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.theme.FieldLabTheme
import kotlin.math.abs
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
class RotationalWorkspaceIntegrationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalog_exposesAllM56ToM75AcrossSevenGroupsAndPreservesM41ToM55() {
    val expectedIds = (56..75).map { "M$it" }
    val actualIds = MechanicsMode.entries.filter { it.isAdvancedMechanicsMode }.map { it.curriculumId }
    assertEquals(expectedIds, actualIds)

    // M41–M55 contract remains untouched.
    assertEquals((41..55).map { "M$it" }, MechanicsMode.entries.filter { it.isWorkEnergyMode }.map { it.curriculumId })

    assertEquals(3, MechanicsMode.filterModes(MechanicsModeGroup.COLLISIONS_COM, "").size)
    assertEquals(3, MechanicsMode.filterModes(MechanicsModeGroup.ANGULAR_KINEMATICS, "").size)
    assertEquals(5, MechanicsMode.filterModes(MechanicsModeGroup.ROTATIONAL_DYNAMICS, "").size)
    assertEquals(4, MechanicsMode.filterModes(MechanicsModeGroup.INERTIA_THEOREMS, "").size)
    assertEquals(2, MechanicsMode.filterModes(MechanicsModeGroup.ROLLING_MOTION, "").size)
    assertEquals(1, MechanicsMode.filterModes(MechanicsModeGroup.ROTATIONAL_EQUILIBRIUM, "").size)
    assertEquals(2, MechanicsMode.filterModes(MechanicsModeGroup.GYROSCOPIC_MOTION, "").size)

    // Animated modes support playback; static evaluations do not.
    listOf(
      MechanicsMode.COLLISIONS_2D,
      MechanicsMode.EXPLOSIONS_RECOIL,
      MechanicsMode.ANGULAR_DISPLACEMENT,
      MechanicsMode.ANGULAR_VELOCITY,
      MechanicsMode.ANGULAR_ACCELERATION,
      MechanicsMode.CONSERVATION_ANGULAR_MOMENTUM,
      MechanicsMode.ROLLING_WITHOUT_SLIPPING,
      MechanicsMode.ROLLING_WITH_SLIPPING,
      MechanicsMode.GYROSCOPIC_MOTION,
      MechanicsMode.PRECESSION_NUTATION,
    ).forEach { assertTrue("${it.curriculumId} should support playback", it.supportsPlayback) }

    listOf(
      MechanicsMode.CENTRE_OF_MASS,
      MechanicsMode.TORQUE,
      MechanicsMode.MOMENT_OF_INERTIA,
      MechanicsMode.RADIUS_OF_GYRATION,
      MechanicsMode.ANGULAR_MOMENTUM,
      MechanicsMode.ROTATIONAL_KINETIC_ENERGY,
      MechanicsMode.ROTATIONAL_WORK_POWER,
      MechanicsMode.ROTATIONAL_EQUILIBRIUM,
      MechanicsMode.PARALLEL_AXIS_THEOREM,
      MechanicsMode.PERPENDICULAR_AXIS_THEOREM,
    ).forEach { assertFalse("${it.curriculumId} should be static", it.supportsPlayback) }
  }

  @Test
  fun viewModel_evaluatesAll20AdvancedModesAndPreservesM1ToM55() {
    val vm = MechanicsWorkspaceViewModel()
    val advModes = MechanicsMode.entries.filter { it.isAdvancedMechanicsMode }
    assertEquals(20, advModes.size)

    advModes.forEach { mode ->
      val snap = vm.evaluate(mode, vm.uiState.value)
      assertNotNull("Expected rotational snapshot for ${mode.curriculumId}", snap.rotational)
      assertTrue("Expected metrics for ${mode.curriculumId}", snap.metrics.isNotEmpty())
      assertNull("Unexpected error for ${mode.curriculumId}: ${snap.errorMessage}", snap.errorMessage)
    }

    // Earlier M1–M55 modes continue to evaluate cleanly.
    MechanicsMode.entries.filterNot { it.isAdvancedMechanicsMode }.forEach { mode ->
      val snap = vm.evaluate(mode, vm.uiState.value)
      assertNull("Unexpected regression error for ${mode.curriculumId}: ${snap.errorMessage}", snap.errorMessage)
      assertTrue("Expected metrics for ${mode.curriculumId}", snap.metrics.isNotEmpty())
    }
  }

  @Test
  fun conceptSpecificPhysicsBehaviors_surfaceRequiredScopeNotesAndWarnings() {
    val vm = MechanicsWorkspaceViewModel()

    // M56: elastic 2D collision has zero KE loss and XY plane scope note
    vm.updateCollision2D { it.copy(restitution = 1.0, impactParameterM = 0.45) }
    val m56 = vm.evaluate(MechanicsMode.COLLISIONS_2D, vm.uiState.value).rotational!!
    val m56Payload = m56.payload as RotationalVisualPayload.Collision2DDiagram
    assertTrue("Expected near-zero elastic KE loss, got ${m56Payload.keLossJ}", abs(m56Payload.keLossJ) < 1e-6)
    assertEquals("XY Smooth Plane", m56.stageBadgeLabel)
    assertNotNull(m56.edgeNote)

    // M58: both discrete and composite modes evaluate cleanly
    vm.updateCentreOfMass { it.copy(mode = ComModePreset.DISCRETE_3) }
    val m58Discrete = vm.evaluate(MechanicsMode.CENTRE_OF_MASS, vm.uiState.value).rotational!!.payload as RotationalVisualPayload.CentreOfMassDiagram
    assertFalse(m58Discrete.isComposite)
    vm.updateCentreOfMass { it.copy(mode = ComModePreset.COMPOSITE_DUMBBELL) }
    val m58Comp = vm.evaluate(MechanicsMode.CENTRE_OF_MASS, vm.uiState.value).rotational!!.payload as RotationalVisualPayload.CentreOfMassDiagram
    assertTrue(m58Comp.isComposite)

    // M63: THIN_ROD reports PSD non-SPD caution
    vm.updateInertia { it.copy(preset = InertiaShapePreset.THIN_ROD) }
    val m63Rod = vm.evaluate(MechanicsMode.MOMENT_OF_INERTIA, vm.uiState.value).rotational!!
    val m63Payload = m63Rod.payload as RotationalVisualPayload.InertiaShapeDiagram
    assertFalse(m63Payload.isSpd)
    assertNotNull(m63Rod.edgeNote)
    assertEquals("PSD / SINGULAR", m63Rod.regimeLabel)

    // M66: fixed-COM 3D scope note present
    val m66 = vm.evaluate(MechanicsMode.CONSERVATION_ANGULAR_MOMENTUM, vm.uiState.value).rotational!!
    assertEquals("Fixed-COM 3D", m66.stageBadgeLabel)
    assertNotNull(m66.edgeNote)

    // M70: incline and horizontal evaluate cleanly; mu_k > mu_s is rejected
    vm.updateRollingSlip { it.copy(mode = RollingSlipMode.INCLINE, muStatic = 0.14, muKinetic = 0.10) }
    assertNull(vm.evaluate(MechanicsMode.ROLLING_WITH_SLIPPING, vm.uiState.value).errorMessage)
    vm.updateRollingSlip { it.copy(mode = RollingSlipMode.HORIZONTAL, v0MPerS = 6.0, omega0RadPerS = 0.0, muKinetic = 0.12) }
    assertNull(vm.evaluate(MechanicsMode.ROLLING_WITH_SLIPPING, vm.uiState.value).errorMessage)
    val badFriction = vm.uiState.value.copy(
      rollingSlipParams = vm.uiState.value.rollingSlipParams.copy(
        mode = RollingSlipMode.INCLINE,
        muStatic = 0.10,
        muKinetic = 0.25,
      ),
    )
    assertEquals("INVALID INPUT", vm.evaluate(MechanicsMode.ROLLING_WITH_SLIPPING, badFriction).regimeLabel)

    // M73: planar lamina scope note and I_z = I_x + I_y
    val m73 = vm.evaluate(MechanicsMode.PERPENDICULAR_AXIS_THEOREM, vm.uiState.value).rotational!!
    val m73Payload = m73.payload as RotationalVisualPayload.PerpendicularAxisDiagram
    assertTrue(abs((m73Payload.ix + m73Payload.iy) - m73Payload.iz) < 1e-6)
    assertNotNull(m73.edgeNote)

    // M74: fast-spin valid vs weak-spin warning
    vm.updateGyroscope { it.copy(spinRateRadPerS = 90.0, torqueNm = 1.8) }
    val m74Fast = vm.evaluate(MechanicsMode.GYROSCOPIC_MOTION, vm.uiState.value).rotational!!
    assertTrue((m74Fast.payload as RotationalVisualPayload.GyroscopeDiagram).isFastSpinValid)
    vm.updateGyroscope { it.copy(spinRateRadPerS = 6.0, torqueNm = 8.0) }
    val m74Weak = vm.evaluate(MechanicsMode.GYROSCOPIC_MOTION, vm.uiState.value).rotational!!
    assertFalse((m74Weak.payload as RotationalVisualPayload.GyroscopeDiagram).isFastSpinValid)
    assertEquals("WEAK SPIN WARN", m74Weak.regimeLabel)
    assertNotNull(m74Weak.edgeNote)

    // M75: upright theta = 0 convention & polar singularity note
    val m75 = vm.evaluate(MechanicsMode.PRECESSION_NUTATION, vm.uiState.value).rotational!!
    assertEquals("θ = 0 upright", m75.stageBadgeLabel)
    assertNotNull(m75.edgeNote)
  }

  @Test
  fun invalidInputs_surfaceErrorSafely_andStateRemainsIsolated() {
    val vm = MechanicsWorkspaceViewModel()

    // M56 grazing / non-colliding |b| >= r1 + r2
    val badM56 = vm.uiState.value.copy(
      collision2DParams = vm.uiState.value.collision2DParams.copy(radius1M = 0.5, radius2M = 0.5, impactParameterM = 1.2),
    )
    val snapM56 = vm.evaluate(MechanicsMode.COLLISIONS_2D, badM56)
    assertEquals("INVALID INPUT", snapM56.regimeLabel)
    assertNotNull(snapM56.errorMessage)
    assertNull(snapM56.rotational)

    // M70 zero kinetic friction
    val badM70 = vm.uiState.value.copy(
      rollingSlipParams = vm.uiState.value.rollingSlipParams.copy(mode = RollingSlipMode.HORIZONTAL, muKinetic = 0.0),
    )
    assertEquals("INVALID INPUT", vm.evaluate(MechanicsMode.ROLLING_WITH_SLIPPING, badM70).regimeLabel)

    // M75 polar singularity theta = 0
    val badM75 = vm.uiState.value.copy(
      symmetricTopParams = vm.uiState.value.symmetricTopParams.copy(initialThetaDeg = 0.0),
    )
    assertEquals("INVALID INPUT", vm.evaluate(MechanicsMode.PRECESSION_NUTATION, badM75).regimeLabel)

    // Per-concept state isolation & resetMode
    val origTorque = vm.uiState.value.torqueParams
    vm.updateInertia { it.copy(massKg = 9.5) }
    assertEquals(origTorque, vm.uiState.value.torqueParams)
    vm.resetMode(MechanicsMode.MOMENT_OF_INERTIA)
    assertEquals(MechanicsUiState().inertiaParams, vm.uiState.value.inertiaParams)
  }

  @Test
  fun registry_mapsM56ToM75ExactlyWithAuthoritativeTitles() {
    val manifest = CurriculumRepository.loadFromAssets(ApplicationProvider.getApplicationContext<Context>())
    val targets = mutableSetOf<CurriculumLaunchTarget>()

    (56..75).forEach { n ->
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
  fun launchM56_displaysCanvasAndBadgeSwitchesToM75AndBackRestoresMD() {
    val m56Target = CurriculumImplementationRegistry.mappingFor("M56")!!.launchTarget
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("M", "M-D")))
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.runOnUiThread { stack.navigateToTarget(m56Target) }
    composeTestRule.waitForIdle()

    assertEquals(FieldLabRoute.Mechanics, stack.current)
    composeTestRule.onNodeWithTag("mechanics_mode_content_m56").assertIsDisplayed()
    composeTestRule.onNodeWithTag("rotational_stage_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("rotational_stage_badge_m56").assertIsDisplayed()

    // Switch to M75 via group and mode chips.
    composeTestRule.onNodeWithTag("mechanics_group_gyroscopic_motion").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mechanics_mode_chip_m75").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mechanics_mode_content_m75").assertIsDisplayed()
    composeTestRule.onNodeWithTag("rotational_stage_badge_m75").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mechanics_play_pause_button").assertIsDisplayed()

    // Back returns directly to M -> M-D curriculum context.
    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    composeTestRule.onNode(hasText("M-D · Rotational mechanics"), useUnmergedTree = true).assertIsDisplayed()
  }
}
