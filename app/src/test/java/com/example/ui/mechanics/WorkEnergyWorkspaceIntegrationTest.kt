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
import com.example.physics.mechanics.EfficiencyRegime
import com.example.physics.mechanics.WorkSignRegime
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
class WorkEnergyWorkspaceIntegrationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun catalog_exposesAllM41ToM55AcrossFourGroupsWithCorrectPlaybackFlags() {
    val expectedWeIds = (41..55).map { "M$it" }
    val actualWeIds = MechanicsMode.entries.filter { it.isWorkEnergyMode }.map { it.curriculumId }
    assertEquals(expectedWeIds, actualWeIds)

    assertEquals(4, MechanicsMode.filterModes(MechanicsModeGroup.WORK_ENERGY, "").size)
    assertEquals(5, MechanicsMode.filterModes(MechanicsModeGroup.CONSERVATION_POWER, "").size)
    assertEquals(3, MechanicsMode.filterModes(MechanicsModeGroup.MOMENTUM_IMPULSE, "").size)
    assertEquals(3, MechanicsMode.filterModes(MechanicsModeGroup.COLLISIONS, "").size)

    // Animated time-varying modes support playback; static evaluations do not.
    listOf(
      MechanicsMode.CONSERVATION_MECHANICAL_ENERGY,
      MechanicsMode.IMPULSE,
      MechanicsMode.ELASTIC_COLLISIONS,
      MechanicsMode.INELASTIC_COLLISIONS,
      MechanicsMode.PERFECTLY_INELASTIC_COLLISIONS,
    ).forEach { assertTrue("${it.curriculumId} should support playback", it.supportsPlayback) }

    listOf(
      MechanicsMode.WORK_CONSTANT_FORCE,
      MechanicsMode.WORK_VARIABLE_FORCE,
      MechanicsMode.KINETIC_ENERGY,
      MechanicsMode.POTENTIAL_ENERGY,
      MechanicsMode.CONSERVATIVE_FORCES,
      MechanicsMode.NON_CONSERVATIVE_FORCES,
      MechanicsMode.WORK_ENERGY_THEOREM,
      MechanicsMode.POWER,
      MechanicsMode.LINEAR_MOMENTUM,
      MechanicsMode.CONSERVATION_MOMENTUM,
    ).forEach { assertFalse("${it.curriculumId} should be static", it.supportsPlayback) }
  }

  @Test
  fun viewModel_evaluatesAll15WorkEnergyModesWithTypedPayloadsAndMetrics() {
    val vm = MechanicsWorkspaceViewModel()
    val modes = MechanicsMode.entries.filter { it.isWorkEnergyMode }
    assertEquals(15, modes.size)

    modes.forEach { mode ->
      val snap = vm.evaluate(mode, vm.uiState.value)
      assertNotNull("Expected workEnergy snapshot for ${mode.curriculumId}", snap.workEnergy)
      assertTrue("Expected metrics for ${mode.curriculumId}", snap.metrics.isNotEmpty())
      assertNull("Unexpected error for ${mode.curriculumId}: ${snap.errorMessage}", snap.errorMessage)
    }
  }

  @Test
  fun conceptSpecificPhysicsBehaviors_matchAuthoritativeEngineContracts() {
    val vm = MechanicsWorkspaceViewModel()

    // M41: Positive / zero (90°) / negative work regimes
    vm.updateConstantWork { it.copy(angleDeg = 35.0) }
    val m41Pos = vm.evaluate(MechanicsMode.WORK_CONSTANT_FORCE, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.ConstantWorkDiagram
    assertEquals(WorkSignRegime.POSITIVE, m41Pos.signRegime)
    assertTrue(m41Pos.workJ > 0.0)

    vm.updateConstantWork { it.copy(angleDeg = 90.0) }
    val m41Zero = vm.evaluate(MechanicsMode.WORK_CONSTANT_FORCE, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.ConstantWorkDiagram
    assertEquals(WorkSignRegime.ZERO_PERPENDICULAR, m41Zero.signRegime)

    vm.updateConstantWork { it.copy(angleDeg = 145.0) }
    val m41Neg = vm.evaluate(MechanicsMode.WORK_CONSTANT_FORCE, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.ConstantWorkDiagram
    assertEquals(WorkSignRegime.NEGATIVE, m41Neg.signRegime)

    // M42: 1D, 2D path, and 3D helix line integral presets
    VariableWorkPreset.entries.forEach { preset ->
      vm.updateVariableWork { it.copy(preset = preset) }
      val snap = vm.evaluate(MechanicsMode.WORK_VARIABLE_FORCE, vm.uiState.value)
      assertNull(snap.errorMessage)
      val payload = snap.workEnergy!!.payload as WorkEnergyVisualPayload.VariableWorkPlot
      assertEquals(preset == VariableWorkPreset.PATH_2D || preset == VariableWorkPreset.PATH_3D, payload.isPathMode)
    }

    // M44: All three potential energy forms
    PotentialModelMode.entries.forEach { model ->
      vm.updatePotentialEnergy { it.copy(model = model) }
      val snap = vm.evaluate(MechanicsMode.POTENTIAL_ENERGY, vm.uiState.value)
      assertNull(snap.errorMessage)
      val payload = snap.workEnergy!!.payload as WorkEnergyVisualPayload.PotentialEnergyDiagram
      assertEquals(model, payload.model)
    }

    // M45: Conservative zero curl vs non-conservative vortex
    vm.updateConservativeForces { it.copy(preset = ConservativeFieldPreset.CONSERVATIVE_2D) }
    val m45Cons = vm.evaluate(MechanicsMode.CONSERVATIVE_FORCES, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.ConservativeFieldDiagram
    assertTrue(m45Cons.isConservative)
    assertTrue(abs(m45Cons.workA - m45Cons.workB) < 1e-3)

    vm.updateConservativeForces { it.copy(preset = ConservativeFieldPreset.VORTEX_2D, pathBend = 1.5) }
    val m45Vortex = vm.evaluate(MechanicsMode.CONSERVATIVE_FORCES, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.ConservativeFieldDiagram
    assertFalse(m45Vortex.isConservative)

    // M46: Friction, drag curve, and sampled trajectory O(Δt²) note
    vm.updateDissipativeForces { it.copy(preset = DissipativeModelPreset.COULOMB_FRICTION) }
    assertNull(vm.evaluate(MechanicsMode.NON_CONSERVATIVE_FORCES, vm.uiState.value).errorMessage)
    vm.updateDissipativeForces { it.copy(preset = DissipativeModelPreset.LINEAR_DRAG_CURVE) }
    assertNull(vm.evaluate(MechanicsMode.NON_CONSERVATIVE_FORCES, vm.uiState.value).errorMessage)
    vm.updateDissipativeForces { it.copy(preset = DissipativeModelPreset.SAMPLED_TRAJECTORY, sampleStepS = 0.05) }
    val m46Sampled = vm.evaluate(MechanicsMode.NON_CONSERVATIVE_FORCES, vm.uiState.value)
    assertTrue(m46Sampled.workEnergy!!.edgeNote!!.contains("O(Δt²)"))

    // M47: Independent theorem satisfaction vs mechanical energy conservation
    vm.updateWorkEnergyTheorem {
      it.copy(initialKineticJ = 90.0, initialPotentialJ = 10.0, finalKineticJ = 45.0, finalPotentialJ = 40.0, nonConservativeWorkJ = -15.0)
    }
    val m47 = vm.evaluate(MechanicsMode.WORK_ENERGY_THEOREM, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.EnergyTheoremBarDiagram
    assertTrue(m47.theoremSatisfied)
    assertFalse(m47.energyConserved)

    // M48: DOPRI5 vs Verlet comparison badge & dual drift traces
    val m48 = vm.evaluate(MechanicsMode.CONSERVATION_MECHANICAL_ENERGY, vm.uiState.value).workEnergy!!
    assertEquals("DOPRI5 vs Verlet", m48.stageBadgeLabel)
    val m48Plot = m48.payload as WorkEnergyVisualPayload.ConservationDriftPlot
    assertTrue(m48Plot.dopriDriftPoints.isNotEmpty() && m48Plot.symplecticDriftPoints.isNotEmpty())

    // M49: Negative and over-unity efficiency preserved without clamping
    vm.applyEfficiencyPreset(EfficiencyPreset.NEGATIVE)
    val m49Neg = vm.evaluate(MechanicsMode.POWER, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.PowerEfficiencyDiagram
    assertEquals(EfficiencyRegime.NEGATIVE_OUTPUT, m49Neg.regime)
    assertTrue(m49Neg.efficiency < 0.0)

    vm.applyEfficiencyPreset(EfficiencyPreset.OVER_UNITY)
    val m49Over = vm.evaluate(MechanicsMode.POWER, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.PowerEfficiencyDiagram
    assertEquals(EfficiencyRegime.OVER_UNITY, m49Over.regime)
    assertTrue(m49Over.efficiency > 1.0)

    // M51: Full-cycle oscillatory sine impulse cancels to ≈ 0
    vm.updateImpulse { it.copy(preset = ImpulseProfilePreset.CANCEL_SINE, durationS = 2.0, frequencyHz = 1.0) }
    val m51 = vm.evaluate(MechanicsMode.IMPULSE, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.ImpulseAreaPlot
    assertTrue("Expected near-zero impulse, got ${m51.impulseNs}", abs(m51.impulseNs) < 1e-3)

    // M52: Zero J_ext, non-zero J_ext, and unbalanced residual
    vm.updateMomentumBalance { it.copy(initialPx = 8.0, initialPy = 2.0, externalJx = 0.0, externalJy = 0.0, finalPx = 8.0, finalPy = 2.0) }
    assertTrue((vm.evaluate(MechanicsMode.CONSERVATION_MOMENTUM, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.MomentumBalanceDiagram).balanced)
    vm.updateMomentumBalance { it.copy(finalPx = 15.0, finalPy = 2.0) }
    assertFalse((vm.evaluate(MechanicsMode.CONSERVATION_MOMENTUM, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.MomentumBalanceDiagram).balanced)

    // M53, M54, M55: Elastic (0 KE loss), Inelastic (partial KE loss), Perfectly Inelastic (coalescing)
    val m53 = vm.evaluate(MechanicsMode.ELASTIC_COLLISIONS, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.CollisionStageDiagram
    val m54 = vm.evaluate(MechanicsMode.INELASTIC_COLLISIONS, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.CollisionStageDiagram
    val m55 = vm.evaluate(MechanicsMode.PERFECTLY_INELASTIC_COLLISIONS, vm.uiState.value).workEnergy!!.payload as WorkEnergyVisualPayload.CollisionStageDiagram
    assertTrue(abs(m53.keLoss) < 1e-6)
    assertTrue(m54.keLoss > 0.0 && m54.keLoss < m55.keLoss)
    assertTrue(m55.isCoalescing)
  }

  @Test
  fun invalidInput_surfacesErrorWithoutCrash_andStateRemainsIsolated() {
    val vm = MechanicsWorkspaceViewModel()
    val badState = vm.uiState.value.copy(
      kineticEnergyParams = vm.uiState.value.kineticEnergyParams.copy(massKg = -3.0),
    )
    val snap = vm.evaluate(MechanicsMode.KINETIC_ENERGY, badState)
    assertEquals("INVALID INPUT", snap.regimeLabel)
    assertNotNull(snap.errorMessage)
    assertNull(snap.workEnergy)

    val origPower = vm.uiState.value.powerParams
    vm.updateConstantWork { it.copy(forceMagN = 77.0) }
    assertEquals(origPower, vm.uiState.value.powerParams)
    vm.resetMode(MechanicsMode.WORK_CONSTANT_FORCE)
    assertEquals(MechanicsUiState().constantWorkParams, vm.uiState.value.constantWorkParams)
  }

  @Test
  fun registry_mapsM41ToM55ExactlyWithAuthoritativeTitles() {
    val manifest = CurriculumRepository.loadFromAssets(ApplicationProvider.getApplicationContext<Context>())
    val targets = mutableSetOf<CurriculumLaunchTarget>()

    (41..55).forEach { n ->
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
    assertEquals(15, targets.size)
  }

  @Test
  fun launchM47_displaysDualStatusStripAllowsSwitchToM54AndBackRestoresMC() {
    val m47Target = CurriculumImplementationRegistry.mappingFor("M47")!!.launchTarget
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("M", "M-C")))
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.runOnUiThread { stack.navigateToTarget(m47Target) }
    composeTestRule.waitForIdle()

    assertEquals(FieldLabRoute.Mechanics, stack.current)
    composeTestRule.onNodeWithTag("mechanics_mode_content_m47").assertIsDisplayed()
    composeTestRule.onNodeWithTag("we_m47_status_strip").assertIsDisplayed()

    // Manual switch to M54 displays collision scope pill and playback button.
    composeTestRule.onNodeWithTag("mechanics_group_collisions").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mechanics_mode_chip_m54").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mechanics_mode_content_m54").assertIsDisplayed()
    composeTestRule.onNodeWithTag("we_collision_scope_pill").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mechanics_play_pause_button").assertIsDisplayed()

    // Back returns directly to M -> M-C curriculum context.
    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    composeTestRule.onNode(hasText("M-C · Work, energy and momentum"), useUnmergedTree = true).assertIsDisplayed()
  }
}
