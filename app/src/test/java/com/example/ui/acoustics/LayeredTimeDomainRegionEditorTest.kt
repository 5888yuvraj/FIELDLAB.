package com.example.ui.acoustics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import com.example.ui.theme.FieldLabTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class LayeredTimeDomainRegionEditorTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun defaultConfig(): LayeredTimeDomainConfiguration =
    LayeredTimeDomainDefaults.defaultConfiguration()

  private fun defaultDraft(): LayeredTimeDomainRegionEditorDraft =
    LayeredTimeDomainRegionEditorDraft.fromConfiguration(defaultConfig())

  private fun contentDescriptionOf(tag: String): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = false)
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString(" ")

  private fun roleOf(tag: String): Role =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = false)
      .fetchSemanticsNode()
      .config[SemanticsProperties.Role]

  @Test
  fun initialRender_distinguishesReferenceBuffersFromPhysicalLayersAndAllowsSelection() {
    val config = defaultConfig()
    val draft = defaultDraft()
    var target by mutableStateOf<LayeredTimeDomainRegionTarget>(
      LayeredTimeDomainRegionTarget.LeftReference,
    )

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainRegionEditor(
            committedConfiguration = config,
            draft = draft,
            selectedTarget = target,
            validationIssues = emptyList(),
            onSelectTarget = { target = it },
            onDraftChange = {},
            onApply = {},
            onRevert = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_editor_status").assertTextContains("SYNCED")
    composeTestRule.onNodeWithTag("layered_td_editor_apply_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_editor_revert_button").assertIsNotEnabled()

    // Reference buffers vs physical interior layers clearly labeled in descriptions.
    assertTrue(contentDescriptionOf("layered_td_editor_region_left").contains("Ref. Buffer"))
    assertTrue(contentDescriptionOf("layered_td_editor_region_left").contains("60 cells"))
    assertTrue(contentDescriptionOf("layered_td_editor_region_left").contains("1.2 m"))
    assertTrue(contentDescriptionOf("layered_td_editor_region_interior_0").contains("Physical"))
    assertTrue(contentDescriptionOf("layered_td_editor_region_interior_0").contains("30 cells"))
    assertTrue(contentDescriptionOf("layered_td_editor_region_interior_0").contains("0.6 m"))
    assertTrue(contentDescriptionOf("layered_td_editor_region_right").contains("Ref. Buffer"))

    composeTestRule.onNodeWithTag("layered_td_editor_region_left").assertIsSelected()
    composeTestRule.onNodeWithTag("layered_td_editor_region_interior_0").assertIsNotSelected()

    composeTestRule.onNodeWithTag("layered_td_editor_region_interior_0")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()

    assertEquals(LayeredTimeDomainRegionTarget.InteriorLayer(0), target)
    composeTestRule.onNodeWithTag("layered_td_editor_region_interior_0").assertIsSelected()
    composeTestRule.onNodeWithTag("layered_td_editor_selected_title")
      .assertTextContains("Interior Layer 1 (Physical)", substring = true)

    composeTestRule.onNodeWithTag("layered_td_editor_region_right")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()

    assertEquals(LayeredTimeDomainRegionTarget.RightReference, target)
    composeTestRule.onNodeWithTag("layered_td_editor_region_right").assertIsSelected()
    composeTestRule.onNodeWithTag("layered_td_editor_selected_title")
      .assertTextContains("Right Reference Buffer (Computational)", substring = true)
  }

  @Test
  fun materialAndMechanismEditing_updatesDraftAddsRemovesAndConvertsLossless() {
    val config = defaultConfig()
    var draft by mutableStateOf(defaultDraft())
    var target by mutableStateOf<LayeredTimeDomainRegionTarget>(
      LayeredTimeDomainRegionTarget.InteriorLayer(0),
    )

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainRegionEditor(
            committedConfiguration = config,
            draft = draft,
            selectedTarget = target,
            validationIssues = emptyList(),
            onSelectTarget = { target = it },
            onDraftChange = { draft = it },
            onApply = {},
            onRevert = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    // Edit density & sound speed.
    composeTestRule.onNodeWithTag("layered_td_editor_field_density")
      .performScrollTo()
      .performTextReplacement("6.2")
    composeTestRule.onNodeWithTag("layered_td_editor_field_c0")
      .performScrollTo()
      .performTextReplacement("610.0")
    composeTestRule.waitForIdle()

    assertEquals("6.2", draft.interiorLayers[0].material.densityKgPerM3Text)
    assertEquals("610.0", draft.interiorLayers[0].material.relaxedSoundSpeedMPerSText)
    composeTestRule.onNodeWithTag("layered_td_editor_status").assertTextContains("UNSAVED")
    composeTestRule.onNodeWithTag("layered_td_editor_apply_button").assertIsEnabled()

    // Add a second mechanism and edit both fields.
    composeTestRule.onNodeWithTag("layered_td_editor_add_mech")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertEquals(2, draft.interiorLayers[0].material.mechanisms.size)

    composeTestRule.onNodeWithTag("layered_td_editor_mech_1_strength")
      .performScrollTo()
      .performTextReplacement("0.15")
    composeTestRule.onNodeWithTag("layered_td_editor_mech_1_tau")
      .performScrollTo()
      .performTextReplacement("0.0005")
    composeTestRule.waitForIdle()
    assertEquals("0.15", draft.interiorLayers[0].material.mechanisms[1].strengthText)
    assertEquals("0.0005", draft.interiorLayers[0].material.mechanisms[1].relaxationTimeSecondsText)

    // Remove second mechanism.
    composeTestRule.onNodeWithTag("layered_td_editor_mech_1_remove")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, draft.interiorLayers[0].material.mechanisms.size)
    // Final remaining mechanism cannot be removed.
    composeTestRule.onNodeWithTag("layered_td_editor_mech_0_remove").assertDoesNotExist()

    // Convert explicitly to lossless.
    composeTestRule.onNodeWithTag("layered_td_editor_make_lossless")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertTrue(draft.interiorLayers[0].material.isLosslessDraft)
    composeTestRule.onNodeWithTag("layered_td_editor_make_lossless").assertIsNotEnabled()
  }

  @Test
  fun geometryAndLayerOperations_addReorderRemoveKeepCellsAlignedAndSelectionSensible() {
    val config = defaultConfig()
    var draft by mutableStateOf(defaultDraft())
    var target by mutableStateOf<LayeredTimeDomainRegionTarget>(
      LayeredTimeDomainRegionTarget.InteriorLayer(0),
    )

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainRegionEditor(
            committedConfiguration = config,
            draft = draft,
            selectedTarget = target,
            validationIssues = emptyList(),
            onSelectTarget = { target = it },
            onDraftChange = { draft = it },
            onApply = {},
            onRevert = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    // Edit geometry of interior layer 0 and cross-sectional area.
    composeTestRule.onNodeWithTag("layered_td_editor_field_length")
      .performScrollTo()
      .performTextReplacement("0.75")
    composeTestRule.onNodeWithTag("layered_td_editor_field_cells")
      .performScrollTo()
      .performTextReplacement("45")
    composeTestRule.onNodeWithTag("layered_td_editor_field_area")
      .performScrollTo()
      .performTextReplacement("0.08")
    composeTestRule.waitForIdle()
    assertEquals("0.75", draft.interiorLayers[0].thicknessMetersText)
    assertEquals("45", draft.interiorLayers[0].cellCountText)
    assertEquals("0.08", draft.crossSectionAreaM2Text)

    // Add a second interior layer -> selection follows new layer (index 1).
    composeTestRule.onNodeWithTag("layered_td_editor_add_layer")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertEquals(2, draft.interiorLayers.size)
    assertEquals(LayeredTimeDomainRegionTarget.InteriorLayer(1), target)
    composeTestRule.onNodeWithTag("layered_td_editor_field_cells")
      .performScrollTo()
      .performTextReplacement("24")
    composeTestRule.waitForIdle()

    // Move layer 1 earlier -> swaps with layer 0 preserving paired cell count!
    composeTestRule.onNodeWithTag("layered_td_editor_move_prev")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertEquals(LayeredTimeDomainRegionTarget.InteriorLayer(0), target)
    assertEquals("24", draft.interiorLayers[0].cellCountText)
    assertEquals("45", draft.interiorLayers[1].cellCountText)
    assertEquals("0.75", draft.interiorLayers[1].thicknessMetersText)

    // Move layer 0 later -> restores original order.
    composeTestRule.onNodeWithTag("layered_td_editor_move_next")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertEquals(LayeredTimeDomainRegionTarget.InteriorLayer(1), target)
    assertEquals("45", draft.interiorLayers[0].cellCountText)
    assertEquals("24", draft.interiorLayers[1].cellCountText)

    // Remove layer 1 -> selection falls back to valid interior layer 0.
    composeTestRule.onNodeWithTag("layered_td_editor_remove_layer")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, draft.interiorLayers.size)
    assertEquals(LayeredTimeDomainRegionTarget.InteriorLayer(0), target)
    assertEquals("45", draft.interiorLayers[0].cellCountText)

    // Remove final interior layer -> selection falls back to LeftReference.
    composeTestRule.onNodeWithTag("layered_td_editor_remove_layer")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertTrue(draft.interiorLayers.isEmpty())
    assertEquals(LayeredTimeDomainRegionTarget.LeftReference, target)
  }

  @Test
  fun boundaryPresetsRadiationImpedancesAndSolverLimits_displayAndUpdateDraft() {
    val config = defaultConfig()
    var draft by mutableStateOf(defaultDraft())

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainRegionEditor(
            committedConfiguration = config,
            draft = draft,
            selectedTarget = LayeredTimeDomainRegionTarget.LeftReference,
            validationIssues = emptyList(),
            onSelectTarget = {},
            onDraftChange = { draft = it },
            onApply = {},
            onRevert = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    val presets = listOf(
      "rigid_rigid" to RelaxationAcousticBoundaryConditions.RIGID_RIGID,
      "open_open" to RelaxationAcousticBoundaryConditions.OPEN_OPEN,
      "rigid_open" to RelaxationAcousticBoundaryConditions.RIGID_OPEN,
      "open_rigid" to RelaxationAcousticBoundaryConditions.OPEN_RIGID,
      "rigid_radiating" to RelaxationAcousticBoundaryConditions.RIGID_RADIATING,
      "radiating_rigid" to RelaxationAcousticBoundaryConditions.RADIATING_RIGID,
      "radiating_radiating" to RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      "open_radiating" to RelaxationAcousticBoundaryConditions.OPEN_RADIATING,
      "radiating_open" to RelaxationAcousticBoundaryConditions.RADIATING_OPEN,
    )
    presets.forEach { (key, expected) ->
      composeTestRule.onNodeWithTag("layered_td_editor_bc_$key")
        .performScrollTo()
        .performClick()
      composeTestRule.waitForIdle()
      assertEquals(expected, draft.boundaryConditions)
      composeTestRule.onNodeWithTag("layered_td_editor_bc_$key").assertIsSelected()
    }

    // Radiation impedance fields show only on radiating ends (radiating_open -> left only).
    composeTestRule.onNodeWithTag("layered_td_editor_field_z_left").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("layered_td_editor_field_z_right").assertDoesNotExist()
    composeTestRule.onNodeWithTag("layered_td_editor_field_z_left").performTextReplacement("420.0")

    composeTestRule.onNodeWithTag("layered_td_editor_bc_rigid_rigid").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("layered_td_editor_field_z_left").assertDoesNotExist()
    composeTestRule.onNodeWithTag("layered_td_editor_field_z_right").assertDoesNotExist()

    // Solver limit fields.
    composeTestRule.onNodeWithTag("layered_td_editor_field_cfl")
      .performScrollTo()
      .performTextReplacement("0.75")
    composeTestRule.onNodeWithTag("layered_td_editor_field_substeps")
      .performScrollTo()
      .performTextReplacement("128")
    composeTestRule.waitForIdle()
    assertEquals("420.0", draft.leftRadiationImpedanceText)
    assertEquals("0.75", draft.maxCourantNumberText)
    assertEquals("128", draft.maxInternalSubstepsText)
  }

  @Test
  fun initialStateControls_switchModesAndWarnOnStandingWaveWithRadiatingBoundary() {
    val config = defaultConfig()
    var draft by mutableStateOf(defaultDraft())

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainRegionEditor(
            committedConfiguration = config,
            draft = draft,
            selectedTarget = LayeredTimeDomainRegionTarget.LeftReference,
            validationIssues = emptyList(),
            onSelectTarget = {},
            onDraftChange = { draft = it },
            onApply = {},
            onRevert = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    // Default Gaussian pulse controls.
    composeTestRule.onNodeWithTag("layered_td_editor_pulse_amplitude")
      .performScrollTo()
      .performTextReplacement("35.0")
    composeTestRule.onNodeWithTag("layered_td_editor_pulse_dir_left")
      .performScrollTo()
      .performClick()
    composeTestRule.onNodeWithTag("layered_td_editor_pulse_unrelaxed")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()

    val pulse = draft.initialState as LayeredTimeDomainInitialStateDraft.GaussianPulse
    assertEquals("35.0", pulse.amplitudePaText)
    assertEquals(AcousticPropagationDirection.LEFT, pulse.direction)
    assertFalse(pulse.useUnrelaxedImpedance)

    // Switch to Equilibrium.
    composeTestRule.onNodeWithTag("layered_td_editor_init_equilibrium")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertEquals(LayeredTimeDomainInitialStateDraft.Equilibrium, draft.initialState)

    // Switch to Standing Wave while boundary is still radiating -> warns without silently changing BC.
    composeTestRule.onNodeWithTag("layered_td_editor_init_standing")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertTrue(draft.boundaryConditions.hasRadiatingEnd)
    composeTestRule.onNodeWithTag("layered_td_editor_standing_warning")
      .performScrollTo()
      .assertIsDisplayed()

    composeTestRule.onNodeWithTag("layered_td_editor_standing_mode")
      .performScrollTo()
      .performTextReplacement("3")
    composeTestRule.onNodeWithTag("layered_td_editor_standing_strain")
      .performScrollTo()
      .performTextReplacement("2.0E-4")
    composeTestRule.waitForIdle()

    val mode = draft.initialState as LayeredTimeDomainInitialStateDraft.StandingWaveMode
    assertEquals("3", mode.modeNumberText)
    assertEquals("2.0E-4", mode.strainAmplitudeText)
    assertEquals(RelaxationAcousticBoundaryConditions.RADIATING_RADIATING, draft.boundaryConditions)
  }

  @Test
  fun applyValidConfigurationOnRunningController_resetsToReadyWithoutAutoRestart() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val controller = LayeredTimeDomainController(
      coroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
      computeDispatcher = dispatcher,
      mainDispatcher = dispatcher,
    )
    try {
      // Advance once and place controller into RUNNING before applying a valid edit.
      controller.stepSingle()
      advanceUntilIdle()
      assertEquals(1L, controller.uiState.value.stepCount)
      controller.resume()
      assertEquals(LayeredTimeDomainPlaybackState.RUNNING, controller.uiState.value.playbackState)
      val previousGeneration = controller.currentGeneration

      composeTestRule.setContent {
        FieldLabTheme {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            LayeredTimeDomainRegionEditorCard(controller = controller)
          }
        }
      }
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("layered_td_editor_region_interior_0")
        .performScrollTo()
        .performClick()
      composeTestRule.onNodeWithTag("layered_td_editor_field_density")
        .performScrollTo()
        .performTextReplacement("6.0")
      composeTestRule.onNodeWithTag("layered_td_editor_apply_button")
        .performScrollTo()
        .performClick()
      composeTestRule.waitForIdle()

      val state = controller.uiState.value
      assertTrue(controller.currentGeneration > previousGeneration)
      assertEquals(LayeredTimeDomainPlaybackState.READY, state.playbackState)
      assertEquals(0L, state.stepCount)
      assertEquals(0.0, state.simulationTimeSeconds, 0.0)
      assertEquals(6.0, state.parameters.interiorLayers[0].material.densityKgPerM3, 1e-12)
      composeTestRule.onNodeWithTag("layered_td_editor_status").assertTextContains("READY")
      composeTestRule.onNodeWithTag("layered_td_editor_apply_button").assertIsNotEnabled()
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun invalidApply_preservesCommittedControllerStateAndKeepsEditableDraftIntact() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val controller = LayeredTimeDomainController(
      coroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
      computeDispatcher = dispatcher,
      mainDispatcher = dispatcher,
    )
    try {
      controller.stepSingle()
      advanceUntilIdle()
      val generationBefore = controller.currentGeneration
      val configBefore = controller.uiState.value.configuration
      val stepsBefore = controller.uiState.value.stepCount
      val timeBefore = controller.uiState.value.simulationTimeSeconds

      composeTestRule.setContent {
        FieldLabTheme {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            LayeredTimeDomainRegionEditorCard(controller = controller)
          }
        }
      }
      composeTestRule.waitForIdle()

      // Enter invalid non-finite density and attempt Apply.
      composeTestRule.onNodeWithTag("layered_td_editor_region_interior_0")
        .performScrollTo()
        .performClick()
      composeTestRule.onNodeWithTag("layered_td_editor_field_density")
        .performScrollTo()
        .performTextReplacement("NaN")
      composeTestRule.onNodeWithTag("layered_td_editor_apply_button")
        .performScrollTo()
        .performClick()
      composeTestRule.waitForIdle()

      // Validation banner displays field-specific issue.
      composeTestRule.onNodeWithTag("layered_td_editor_validation_summary")
        .performScrollTo()
        .assertTextContains("interiorLayers[0].densityKgPerM3", substring = true)

      // Controller state untouched.
      assertEquals(generationBefore, controller.currentGeneration)
      assertEquals(configBefore, controller.uiState.value.configuration)
      assertEquals(stepsBefore, controller.uiState.value.stepCount)
      assertEquals(timeBefore, controller.uiState.value.simulationTimeSeconds, 0.0)
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)

      // Draft stays editable and retains the user's input until corrected or reverted.
      composeTestRule.onNodeWithTag("layered_td_editor_status").assertTextContains("UNSAVED")
      composeTestRule.onNodeWithTag("layered_td_editor_field_density")
        .performScrollTo()
        .assertTextContains("NaN")

      // Standing-wave incompatibility with radiating BC is also rejected without changing active sim.
      composeTestRule.onNodeWithTag("layered_td_editor_field_density")
        .performScrollTo()
        .performTextReplacement("4.8")
      composeTestRule.onNodeWithTag("layered_td_editor_init_standing")
        .performScrollTo()
        .performClick()
      composeTestRule.onNodeWithTag("layered_td_editor_apply_button")
        .performScrollTo()
        .performClick()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("layered_td_editor_validation_summary")
        .performScrollTo()
        .assertTextContains("boundaryConditions", substring = true)
      assertEquals(generationBefore, controller.currentGeneration)
      assertEquals(configBefore, controller.uiState.value.configuration)

      // Revert clears issues and restores committed density and pulse selection.
      composeTestRule.onNodeWithTag("layered_td_editor_revert_button")
        .performScrollTo()
        .performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("layered_td_editor_validation_summary").assertDoesNotExist()
      composeTestRule.onNodeWithTag("layered_td_editor_apply_button").assertIsNotEnabled()
      composeTestRule.onNodeWithTag("layered_td_editor_init_pulse")
        .performScrollTo()
        .assertIsSelected()
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun applyingGuard_disablesAllInteractiveControlsAndPreventsCallbacks() {
    val config = defaultConfig()
    val dirtyDraft = defaultDraft().copy(crossSectionAreaM2Text = "0.09")
    var callbacks = 0

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainRegionEditor(
            committedConfiguration = config,
            draft = dirtyDraft,
            selectedTarget = LayeredTimeDomainRegionTarget.InteriorLayer(0),
            validationIssues = listOf(
              LayeredTimeDomainValidationIssue("crossSectionAreaM2", "Sample issue"),
            ),
            isApplying = true,
            onSelectTarget = { callbacks++ },
            onDraftChange = { callbacks++ },
            onApply = { callbacks++ },
            onRevert = { callbacks++ },
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_editor_status").assertTextContains("APPLYING")
    composeTestRule.onNodeWithTag("layered_td_editor_region_left").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_editor_region_interior_0").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_editor_region_right").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_editor_add_layer").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_editor_remove_layer").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_editor_field_length").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_editor_field_density").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_editor_apply_button").performScrollTo().assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_editor_revert_button").performScrollTo().assertIsNotEnabled()
    assertEquals(0, callbacks)
  }

  @Test
  fun narrowScreen320dp_rendersAllKeyControlsWithNonZeroBoundsAndNoCrash() {
    val config = defaultConfig()
    val draft = defaultDraft()

    composeTestRule.setContent {
      FieldLabTheme {
        Box(modifier = Modifier.width(320.dp)) {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            LayeredTimeDomainRegionEditor(
              committedConfiguration = config,
              draft = draft,
              selectedTarget = LayeredTimeDomainRegionTarget.InteriorLayer(0),
              validationIssues = emptyList(),
              onSelectTarget = {},
              onDraftChange = {},
              onApply = {},
              onRevert = {},
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    listOf(
      "layered_td_editor_region_left",
      "layered_td_editor_region_interior_0",
      "layered_td_editor_region_right",
      "layered_td_editor_add_layer",
      "layered_td_editor_remove_layer",
      "layered_td_editor_field_label",
      "layered_td_editor_field_length",
      "layered_td_editor_field_cells",
      "layered_td_editor_field_density",
      "layered_td_editor_field_c0",
      "layered_td_editor_add_mech",
      "layered_td_editor_make_lossless",
      "layered_td_editor_bc_rigid_rigid",
      "layered_td_editor_bc_radiating_radiating",
      "layered_td_editor_init_equilibrium",
      "layered_td_editor_init_pulse",
      "layered_td_editor_init_standing",
      "layered_td_editor_apply_button",
      "layered_td_editor_revert_button",
    ).forEach { tag ->
      val bounds = composeTestRule.onNodeWithTag(tag).performScrollTo().fetchSemanticsNode().boundsInRoot
      assertTrue("Control $tag must have non-zero width on 320dp screen", bounds.width > 0f)
      assertTrue("Control $tag must have non-zero height on 320dp screen", bounds.height > 0f)
    }
  }

  @Test
  fun accessibilitySemantics_exposeRadioRolesDescriptionsAndDestructiveAction() {
    val config = defaultConfig()
    val draft = defaultDraft()

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainRegionEditor(
            committedConfiguration = config,
            draft = draft,
            selectedTarget = LayeredTimeDomainRegionTarget.InteriorLayer(0),
            validationIssues = emptyList(),
            onSelectTarget = {},
            onDraftChange = {},
            onApply = {},
            onRevert = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    assertEquals(Role.RadioButton, roleOf("layered_td_editor_region_left"))
    assertEquals(Role.RadioButton, roleOf("layered_td_editor_region_interior_0"))
    assertEquals(Role.RadioButton, roleOf("layered_td_editor_bc_rigid_rigid"))
    assertEquals(Role.RadioButton, roleOf("layered_td_editor_init_pulse"))
    assertTrue(contentDescriptionOf("layered_td_editor_remove_layer").contains("destructive"))
    assertTrue(contentDescriptionOf("layered_td_editor_apply_button").contains("READY"))
    assertTrue(contentDescriptionOf("layered_td_editor_revert_button").contains("Revert"))
  }

  @Test
  fun targetMappingHelpers_clampAndPreserveSelectionAcrossEdits() {
    val draft = defaultDraft()
    assertEquals("leftReference", fieldPrefixFor(LayeredTimeDomainRegionTarget.LeftReference))
    assertEquals("interiorLayers[0]", fieldPrefixFor(LayeredTimeDomainRegionTarget.InteriorLayer(0)))
    assertEquals("rightReference", fieldPrefixFor(LayeredTimeDomainRegionTarget.RightReference))

    assertEquals(0, regionIndexForTarget(LayeredTimeDomainRegionTarget.LeftReference, draft))
    assertEquals(1, regionIndexForTarget(LayeredTimeDomainRegionTarget.InteriorLayer(0), draft))
    assertEquals(2, regionIndexForTarget(LayeredTimeDomainRegionTarget.RightReference, draft))

    assertEquals(LayeredTimeDomainRegionTarget.LeftReference, targetForRegionIndex(0, draft))
    assertEquals(LayeredTimeDomainRegionTarget.InteriorLayer(0), targetForRegionIndex(1, draft))
    assertEquals(LayeredTimeDomainRegionTarget.RightReference, targetForRegionIndex(2, draft))

    val emptyInterior = draft.removeInteriorLayer(0)
    assertEquals(
      LayeredTimeDomainRegionTarget.LeftReference,
      clampTarget(LayeredTimeDomainRegionTarget.InteriorLayer(2), emptyInterior),
    )
    assertEquals(
      LayeredTimeDomainRegionTarget.LeftReference,
      selectTargetAfterRemove(0, emptyInterior),
    )
    val twoLayers = draft.addInteriorLayer()
    assertEquals(
      LayeredTimeDomainRegionTarget.InteriorLayer(1),
      selectTargetAfterRemove(2, twoLayers),
    )
  }
}
