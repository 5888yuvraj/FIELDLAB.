package com.example.ui.acoustics

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.physics.acoustics.AcousticAttenuationParameters
import com.example.physics.acoustics.AcousticBoundaryConditions
import com.example.physics.acoustics.AcousticFrequencySpacing
import com.example.physics.acoustics.AcousticFrequencySweepParameters
import com.example.physics.acoustics.AcousticIncidenceDirection
import com.example.physics.acoustics.AcousticInterfaceAnalysis
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.AcousticRelaxationMechanism
import com.example.physics.acoustics.DispersiveLayeredAcousticAnalysis
import com.example.physics.acoustics.DispersiveLayeredAcousticConfiguration
import com.example.ui.theme.FieldLabTheme
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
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
import org.robolectric.shadows.ShadowLooper

/**
 * Focused Robolectric + Compose UI and controller test suite for Stage 6Y:
 * Causal Relaxation & Dispersive Layered Media UI Integration.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class LayeredAcousticRelaxationUiTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun clickTag(tag: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
  }

  private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      ShadowLooper.idleMainLooper()
      if (predicate()) return
      Thread.sleep(10L)
    }
    ShadowLooper.idleMainLooper()
    assertTrue("Timed out waiting for async controller state", predicate())
  }

  @Test
  fun test01_powerLawDefaultsAndBehaviorPreserved() {
    val uniform = AcousticController()
    val layered = LayeredAcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          controller = uniform,
          layeredController = layered,
          initialExperience = AcousticsExperience.LAYERED_MEDIA,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    val state = layered.uiState.value
    assertEquals(LayeredAnalysisMode.POWER_LAW_ATTENUATION, state.analysisMode)
    assertEquals(3, state.layers.size)
    assertEquals(AcousticBoundaryConditions.RIGID_RIGID, state.boundaryConditions)
    assertTrue(state.layerAttenuations.all { it == AcousticAttenuationParameters.LOSSLESS })
    assertTrue(state.layerRelaxationMechanisms.all { it.isEmpty() })
    assertNull(state.lastDispersiveSweepResult)
    assertFalse(state.isDispersiveSweepOutdated)

    composeTestRule.onNodeWithTag("layered_active_mode_badge")
      .assertTextContains("Stage 6U", substring = true)
    composeTestRule.onNodeWithTag("layered_att_toggle").assertExists()
    composeTestRule.onNodeWithTag("layered_relax_toggle").assertDoesNotExist()
  }

  @Test
  fun test02_switchingModesInvalidatesResultsAndCancelsActiveSweep() {
    val startedLatch = CountDownLatch(1)
    val releaseLatch = CountDownLatch(1)
    val layered = LayeredAcousticController(
      sweepRunner = { params, attModels, sweepParams, direction ->
        startedLatch.countDown()
        releaseLatch.await(5, TimeUnit.SECONDS)
        val lossless = AcousticInterfaceAnalysis.sweepLayeredTransmission(params, sweepParams)
        val att = com.example.physics.acoustics.AcousticAttenuationAnalysis.sweep(params, attModels, sweepParams, direction)
        lossless to att
      },
    )
    try {
      // First verify committed Power-Law result is cleared on mode switch.
      val quickController = LayeredAcousticController()
      assertTrue(quickController.setLayerAttenuation(1, 0.4, 500.0, 1.0))
      assertTrue(quickController.runFrequencySweep(100.0, 800.0, 21, AcousticFrequencySpacing.LINEAR))
      assertNotNull(quickController.uiState.value.lastAttenuatedSweepResult)
      assertNotNull(quickController.uiState.value.lastSweepResult)

      quickController.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
      val afterSwitch = quickController.uiState.value
      assertEquals(LayeredAnalysisMode.CAUSAL_RELAXATION, afterSwitch.analysisMode)
      assertNull(afterSwitch.lastSweepResult)
      assertNull(afterSwitch.lastAttenuatedSweepResult)
      assertNull(afterSwitch.lastDispersiveSweepResult)
      assertFalse(afterSwitch.isSweepOutdated)
      assertFalse(afterSwitch.isAttenuatedSweepOutdated)
      assertEquals(0.4, afterSwitch.layerAttenuations[1].referenceAttenuationNpPerM, 1e-12)
      assertTrue(afterSwitch.layerRelaxationMechanisms.all { it.isEmpty() })
      quickController.dispose()

      // Verify switching mode cancels an active in-flight sweep.
      assertTrue(layered.requestFrequencySweep(100.0, 800.0, 21, AcousticFrequencySpacing.LINEAR))
      assertTrue(startedLatch.await(3, TimeUnit.SECONDS))
      assertTrue(layered.uiState.value.isSweepInProgress)

      layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
      releaseLatch.countDown()
      ShadowLooper.idleMainLooper()
      Thread.sleep(50L)
      ShadowLooper.idleMainLooper()

      assertFalse(layered.uiState.value.isSweepInProgress)
      assertNull(layered.uiState.value.lastAttenuatedSweepResult)
      assertNull(layered.uiState.value.lastDispersiveSweepResult)
    } finally {
      releaseLatch.countDown()
      layered.dispose()
    }
  }

  @Test
  fun test03_addingRelaxationMechanismUpdatesOnlySelectedLayer() {
    val layered = LayeredAcousticController()
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          layeredController = layered,
          initialExperience = AcousticsExperience.LAYERED_MEDIA,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    clickTag("layered_relax_toggle")
    composeTestRule.onNodeWithTag("layered_relax_content").assertExists()

    composeTestRule.onNodeWithTag("layered_relax_l1_add_delta_input").performTextClearance()
    composeTestRule.onNodeWithTag("layered_relax_l1_add_delta_input").performTextInput("0.25")
    composeTestRule.onNodeWithTag("layered_relax_l1_add_tau_input").performTextClearance()
    composeTestRule.onNodeWithTag("layered_relax_l1_add_tau_input").performTextInput("0.0004")
    clickTag("layered_relax_l1_add_button")

    val mechs = layered.uiState.value.layerRelaxationMechanisms
    assertTrue(mechs[0].isEmpty())
    assertEquals(1, mechs[1].size)
    assertEquals(0.25, mechs[1][0].strength, 1e-12)
    assertEquals(0.0004, mechs[1][0].relaxationTimeSeconds, 1e-12)
    assertTrue(mechs[2].isEmpty())
    assertNull(layered.uiState.value.relaxationErrorMessage)
  }

  @Test
  fun test04_removingMechanismsWorksIncludingZeroMechanismLosslessCase() {
    val layered = LayeredAcousticController()
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
    assertTrue(layered.addRelaxationMechanism(1, 0.2, 5e-4))
    assertTrue(layered.addRelaxationMechanism(1, 0.1, 2e-4))
    assertEquals(2, layered.uiState.value.layerRelaxationMechanisms[1].size)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          layeredController = layered,
          initialExperience = AcousticsExperience.LAYERED_MEDIA,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    clickTag("layered_relax_toggle")
    clickTag("layered_relax_l1_mech_0_remove")
    assertEquals(1, layered.uiState.value.layerRelaxationMechanisms[1].size)
    assertEquals(0.1, layered.uiState.value.layerRelaxationMechanisms[1][0].strength, 1e-12)

    // Removing the last remaining mechanism transitions to lossless (0 mechanisms).
    clickTag("layered_relax_l1_mech_0_remove")
    assertTrue(layered.uiState.value.layerRelaxationMechanisms[1].isEmpty())
    composeTestRule.onNodeWithTag("layered_relax_l1_status")
      .assertTextContains("Lossless", substring = true)

    val builtMaterials = LayeredAcousticController.buildRelaxationMaterials(
      layered.engine.parameters,
      layered.uiState.value.layerRelaxationMechanisms,
    )
    assertTrue(builtMaterials[1].isLossless)
  }

  @Test
  fun test05_invalidRelaxationParametersRejectedWithoutMutatingCommittedValues() {
    val layered = LayeredAcousticController()
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
    assertTrue(layered.addRelaxationMechanism(1, 0.18, 3e-4))
    val baseline = layered.uiState.value.layerRelaxationMechanisms

    assertFalse(layered.addRelaxationMechanism(1, Double.NaN, 3e-4))
    assertFalse(layered.addRelaxationMechanism(1, Double.POSITIVE_INFINITY, 3e-4))
    assertFalse(layered.addRelaxationMechanism(1, -0.05, 3e-4))
    assertFalse(layered.addRelaxationMechanism(1, 0.1, 0.0))
    assertFalse(layered.addRelaxationMechanism(1, 0.1, -1e-4))
    assertFalse(layered.addRelaxationMechanism(1, 0.1, Double.NaN))
    assertFalse(layered.addRelaxationMechanism(1, 0.1, Double.POSITIVE_INFINITY))
    assertFalse(layered.addRelaxationMechanism(9, 0.1, 3e-4))
    assertEquals(baseline, layered.uiState.value.layerRelaxationMechanisms)
    assertNotNull(layered.uiState.value.relaxationErrorMessage)

    // UI text validation rejects non-numeric text without overwriting committed list.
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          layeredController = layered,
          initialExperience = AcousticsExperience.LAYERED_MEDIA,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    clickTag("layered_relax_toggle")
    composeTestRule.onNodeWithTag("layered_relax_l1_add_delta_input").performTextClearance()
    composeTestRule.onNodeWithTag("layered_relax_l1_add_delta_input").performTextInput("abc")
    clickTag("layered_relax_l1_add_button")

    assertEquals(baseline, layered.uiState.value.layerRelaxationMechanisms)
    composeTestRule.onNodeWithTag("layered_relax_error_banner").assertExists()
  }

  @Test
  fun test06_displayedMaterialRhoAndRelaxedC0MatchUnderlyingAcousticLayer() {
    val layered = LayeredAcousticController()
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          layeredController = layered,
          initialExperience = AcousticsExperience.LAYERED_MEDIA,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    clickTag("layered_relax_toggle")
    layered.engine.parameters.layers.forEachIndexed { idx, layer ->
      val expectedRho = String.format(Locale.US, "ρ=%.3g kg/m³", layer.densityKgPerM3)
      val expectedC0 = String.format(Locale.US, "c₀=%.1f m/s", layer.soundSpeedMPerS)
      composeTestRule.onNodeWithTag("layered_relax_l${idx}_medium")
        .assertTextContains(expectedRho, substring = true)
        .assertTextContains(expectedC0, substring = true)
    }
    composeTestRule.onNodeWithTag("layered_relax_l0_role")
      .assertTextContains("Semi-infinite", substring = true)
    composeTestRule.onNodeWithTag("layered_relax_l2_role")
      .assertTextContains("Semi-infinite", substring = true)
    composeTestRule.onNodeWithTag("layered_relax_l1_role")
      .assertTextContains("Interior layer", substring = true)
  }

  @Test
  fun test07_zeroStrengthCausalRelaxationReproducesLosslessStage6TResponse() {
    val layered = LayeredAcousticController()
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
    // Mix 0-mechanism lossless layers and explicit zero-strength mechanism.
    assertTrue(layered.addRelaxationMechanism(1, 0.0, 5e-4))
    assertTrue(layered.runFrequencySweep(50.0, 1000.0, 39, AcousticFrequencySpacing.LINEAR))

    val disp = layered.uiState.value.lastDispersiveSweepResult!!
    val ref = AcousticInterfaceAnalysis.sweepLayeredTransmission(
      layered.engine.parameters,
      AcousticFrequencySweepParameters(50.0, 1000.0, 39, AcousticFrequencySpacing.LINEAR),
    )

    assertEquals(ref.samples.size, disp.samples.size)
    for (i in ref.samples.indices) {
      val rs = ref.samples[i]
      val ds = disp.samples[i]
      assertEquals(rs.transmissionMagnitude, ds.transmissionMagnitude, 1e-11)
      assertEquals(rs.reflectionMagnitude, ds.reflectionMagnitude, 1e-11)
      assertEquals(rs.energyTransmission, ds.energyTransmission, 1e-11)
      assertEquals(rs.energyReflection, ds.energyReflection, 1e-11)
      assertEquals(0.0, ds.energyAbsorption, 1e-11)
      assertEquals(0.0, ds.interiorEnergyAbsorption, 1e-11)
      assertEquals(0.0, ds.incidentReflectedFluxCrossTerm, 1e-15)
    }
  }

  @Test
  fun test08_dispersiveFrequencyResponseValuesDisplayedCorrectly() {
    val layered = LayeredAcousticController()
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
    assertTrue(layered.addRelaxationMechanism(1, 0.30, 4e-4))
    assertTrue(layered.runFrequencySweep(100.0, 1000.0, 19, AcousticFrequencySpacing.LINEAR))

    val disp = layered.uiState.value.lastDispersiveSweepResult!!
    val expectedIdx = disp.samples.indexOfFirst { it.frequencyHz == disp.maxAbsorptionSample.frequencyHz }
    val s = disp.samples[expectedIdx]

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          layeredController = layered,
          initialExperience = AcousticsExperience.LAYERED_MEDIA,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    clickTag("layered_freq_toggle")
    composeTestRule.onNodeWithTag("layered_freq_rp_readout")
      .assertTextContains(String.format(Locale.US, "%.4f", s.reflectionMagnitude), substring = true)
    composeTestRule.onNodeWithTag("layered_freq_tp_readout")
      .assertTextContains(String.format(Locale.US, "%.4f", s.transmissionMagnitude), substring = true)
    composeTestRule.onNodeWithTag("layered_freq_re_readout")
      .assertTextContains(String.format(Locale.US, "%.4f", s.energyReflection), substring = true)
    composeTestRule.onNodeWithTag("layered_freq_te_readout")
      .assertTextContains(String.format(Locale.US, "%.4f", s.energyTransmission), substring = true)
    composeTestRule.onNodeWithTag("layered_disp_freq_domain_disclaimer").assertExists()
  }

  @Test
  fun test09_lossyIncidentOuterMediaKeepRawAeDistinctFromInteriorAbsorption() {
    val layered = LayeredAcousticController()
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
    // Make outer incident layer (index 0) strongly lossy so B_in != 0 and cross-term is nonzero.
    assertTrue(layered.addRelaxationMechanism(0, 0.45, 5e-4))
    assertTrue(layered.runFrequencySweep(100.0, 1200.0, 45, AcousticFrequencySpacing.LINEAR))

    val disp = layered.uiState.value.lastDispersiveSweepResult!!
    assertTrue(disp.samples.any { abs(it.incidentReflectedFluxCrossTerm) > 1e-4 })
    assertTrue(disp.samples.any { abs(it.energyAbsorption - it.interiorEnergyAbsorption) > 1e-4 })
    assertTrue(disp.samples.all { it.interiorEnergyAbsorption >= -1e-12 })

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          layeredController = layered,
          initialExperience = AcousticsExperience.LAYERED_MEDIA,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    clickTag("layered_freq_toggle")
    composeTestRule.onNodeWithTag("layered_freq_ae_readout").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_interior_ae_readout").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_cross_term_readout").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_lossy_outer_note").assertExists()
  }

  @Test
  fun test10_attenuationAlphaAndPhaseVelocityCpPlotsAndReadoutsDisplayExpectedData() {
    val layered = LayeredAcousticController()
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
    assertTrue(layered.addRelaxationMechanism(1, 0.35, 3e-4))
    assertTrue(layered.runFrequencySweep(50.0, 2000.0, 41, AcousticFrequencySpacing.LINEAR))

    val disp = layered.uiState.value.lastDispersiveSweepResult!!
    val layer1Alphas = disp.samples.map { it.layerSamples[1].attenuationNpPerM }
    val layer1Cps = disp.samples.map { it.layerSamples[1].phaseVelocityMPerS }
    assertTrue(layer1Alphas.max() > 0.1)
    // Normal positive dispersion: phase velocity rises strictly above c0 = 500 m/s.
    assertTrue(layer1Cps.last() > layer1Cps.first())
    assertTrue(layer1Cps.first() >= 500.0)

    val expectedIdx = disp.samples.indexOfFirst { it.frequencyHz == disp.maxAbsorptionSample.frequencyHz }
    val s = disp.samples[expectedIdx]

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          layeredController = layered,
          initialExperience = AcousticsExperience.LAYERED_MEDIA,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    clickTag("layered_freq_toggle")
    composeTestRule.onNodeWithTag("layered_freq_tp_graph").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_energy_graph").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_alpha_graph").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_cp_graph").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_phase_graph").assertExists()

    composeTestRule.onNodeWithTag("layered_freq_layer_1_alpha_readout")
      .assertTextContains(String.format(Locale.US, "%.4f Np/m", s.layerSamples[1].attenuationNpPerM), substring = true)
    composeTestRule.onNodeWithTag("layered_freq_layer_1_cp_readout")
      .assertTextContains(String.format(Locale.US, "%.2f m/s", s.layerSamples[1].phaseVelocityMPerS), substring = true)
  }

  @Test
  fun test11_backgroundDispersiveSweepRunsOffMainThreadAndShowsLoadingIndicator() {
    val mainThread = Thread.currentThread()
    val workerThreadRef = AtomicReference<Thread>()
    val enteredWorker = CountDownLatch(1)
    val releaseWorker = CountDownLatch(1)

    val layered = LayeredAcousticController(
      dispersiveSweepRunner = { params, mechs, sweepParams, direction ->
        workerThreadRef.set(Thread.currentThread())
        enteredWorker.countDown()
        releaseWorker.await(5, TimeUnit.SECONDS)
        val mats = LayeredAcousticController.buildRelaxationMaterials(params, mechs)
        val cfg = DispersiveLayeredAcousticConfiguration.fromLayeredDuct(params, mats)
        DispersiveLayeredAcousticAnalysis.sweep(cfg, sweepParams, direction)
      },
    )
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
    assertTrue(layered.addRelaxationMechanism(1, 0.2, 4e-4))

    try {
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          AcousticsScreen(
            layeredController = layered,
            initialExperience = AcousticsExperience.LAYERED_MEDIA,
          )
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()

      clickTag("layered_freq_toggle")
      clickTag("layered_freq_analyze_button")

      assertTrue("Worker did not enter Dispatchers.Default", enteredWorker.await(3, TimeUnit.SECONDS))
      assertTrue("Sweep must run off main thread", workerThreadRef.get() !== mainThread)
      assertTrue(layered.uiState.value.isSweepInProgress)

      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag("layered_freq_analyze_button").assertIsNotEnabled()
      composeTestRule.onNodeWithTag("layered_freq_loading_indicator", useUnmergedTree = true).assertExists()

      releaseWorker.countDown()
      awaitCondition { !layered.uiState.value.isSweepInProgress && layered.uiState.value.lastDispersiveSweepResult != null }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag("layered_freq_loading_indicator", useUnmergedTree = true).assertDoesNotExist()
    } finally {
      releaseWorker.countDown()
      layered.dispose()
    }
  }

  @Test
  fun test12_duplicateAndStaleDispersiveRequestsHandledCorrectly() {
    val calls = AtomicInteger(0)
    val enteredFirst = CountDownLatch(1)
    val releaseFirst = CountDownLatch(1)

    val layered = LayeredAcousticController(
      dispersiveSweepRunner = { params, mechs, sweepParams, direction ->
        calls.incrementAndGet()
        enteredFirst.countDown()
        releaseFirst.await(5, TimeUnit.SECONDS)
        val mats = LayeredAcousticController.buildRelaxationMaterials(params, mechs)
        val cfg = DispersiveLayeredAcousticConfiguration.fromLayeredDuct(params, mats)
        DispersiveLayeredAcousticAnalysis.sweep(cfg, sweepParams, direction)
      },
    )
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)

    try {
      assertTrue(layered.requestFrequencySweep(100.0, 500.0, 21, AcousticFrequencySpacing.LINEAR))
      assertTrue(enteredFirst.await(3, TimeUnit.SECONDS))

      // Duplicate request while active must be ignored.
      assertFalse(layered.requestFrequencySweep(100.0, 500.0, 21, AcousticFrequencySpacing.LINEAR))
      assertEquals(1, calls.get())

      // Mutating relaxation parameter mid-flight cancels/invalidates the stale result.
      assertTrue(layered.addRelaxationMechanism(1, 0.25, 3e-4))
      releaseFirst.countDown()
      Thread.sleep(60L)
      ShadowLooper.idleMainLooper()

      assertFalse(layered.uiState.value.isSweepInProgress)
      assertNull("Stale dispersive result must be discarded", layered.uiState.value.lastDispersiveSweepResult)
    } finally {
      releaseFirst.countDown()
      layered.dispose()
    }
  }

  @Test
  fun test13_failedDispersiveSweepPreservesPreviousValidResult() {
    val shouldFail = AtomicInteger(0)
    val layered = LayeredAcousticController(
      dispersiveSweepRunner = { params, mechs, sweepParams, direction ->
        if (shouldFail.get() == 1) {
          throw IllegalArgumentException("Simulated dispersive solver failure")
        }
        val mats = LayeredAcousticController.buildRelaxationMaterials(params, mechs)
        val cfg = DispersiveLayeredAcousticConfiguration.fromLayeredDuct(params, mats)
        DispersiveLayeredAcousticAnalysis.sweep(cfg, sweepParams, direction)
      },
    )
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
    assertTrue(layered.addRelaxationMechanism(1, 0.15, 5e-4))

    try {
      assertTrue(layered.requestFrequencySweep(100.0, 600.0, 15, AcousticFrequencySpacing.LINEAR))
      awaitCondition { !layered.uiState.value.isSweepInProgress && layered.uiState.value.lastDispersiveSweepResult != null }
      val baseline = layered.uiState.value.lastDispersiveSweepResult

      shouldFail.set(1)
      assertTrue(layered.requestFrequencySweep(100.0, 600.0, 15, AcousticFrequencySpacing.LINEAR))
      awaitCondition { !layered.uiState.value.isSweepInProgress && layered.uiState.value.sweepErrorMessage != null }

      assertEquals(baseline, layered.uiState.value.lastDispersiveSweepResult)
      assertTrue(layered.uiState.value.sweepErrorMessage!!.contains("Simulated dispersive solver failure"))
    } finally {
      layered.dispose()
    }
  }

  @Test
  fun test14_switchingExperienceCancelsActiveDispersiveSweep() {
    val startedLatch = CountDownLatch(1)
    val releaseLatch = CountDownLatch(1)
    val layered = LayeredAcousticController(
      dispersiveSweepRunner = { params, mechs, sweepParams, direction ->
        startedLatch.countDown()
        releaseLatch.await(5, TimeUnit.SECONDS)
        val mats = LayeredAcousticController.buildRelaxationMaterials(params, mechs)
        val cfg = DispersiveLayeredAcousticConfiguration.fromLayeredDuct(params, mats)
        DispersiveLayeredAcousticAnalysis.sweep(cfg, sweepParams, direction)
      },
    )
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)

    try {
      val showAcoustics = mutableStateOf(true)
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          if (showAcoustics.value) {
            AcousticsScreen(
              layeredController = layered,
              initialExperience = AcousticsExperience.LAYERED_MEDIA,
            )
          }
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()

      assertTrue(layered.requestFrequencySweep(100.0, 700.0, 21, AcousticFrequencySpacing.LINEAR))
      assertTrue(startedLatch.await(3, TimeUnit.SECONDS))
      assertTrue(layered.uiState.value.isSweepInProgress)

      // Leaving Layered Media / switching module disposes LayeredMediaContent -> cancels active sweep.
      composeTestRule.runOnUiThread { showAcoustics.value = false }
      composeTestRule.mainClock.advanceTimeByFrame()
      releaseLatch.countDown()
      Thread.sleep(60L)
      ShadowLooper.idleMainLooper()

      assertFalse(layered.uiState.value.isSweepInProgress)
      assertNull(layered.uiState.value.lastDispersiveSweepResult)
    } finally {
      releaseLatch.countDown()
      layered.dispose()
    }
  }

  @Test
  fun test15_uniformMediumBehaviorRemainsUnchanged() {
    val uniform = AcousticController()
    val layered = LayeredAcousticController()
    layered.setAnalysisMode(LayeredAnalysisMode.CAUSAL_RELAXATION)
    assertTrue(layered.addRelaxationMechanism(1, 0.3, 4e-4))
    assertTrue(layered.runFrequencySweep(100.0, 1000.0, 21, AcousticFrequencySpacing.LINEAR))

    val initialUniformEnergy = uniform.uiState.value.energy.totalEnergy
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsScreen(
          controller = uniform,
          layeredController = layered,
          initialExperience = AcousticsExperience.UNIFORM_MEDIUM,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("acoustic_duct_canvas").assertExists()
    composeTestRule.onNodeWithTag("layered_mode_selector_card").assertDoesNotExist()
    composeTestRule.onNodeWithTag("layered_relax_toggle").assertDoesNotExist()
    assertEquals(initialUniformEnergy, uniform.uiState.value.energy.totalEnergy, 1e-12)
    assertEquals(0L, uniform.uiState.value.stepCount)
  }
}
