package com.example.ui.acoustics

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.physics.acoustics.AcousticAttenuationAnalysis
import com.example.physics.acoustics.AcousticAttenuationParameters
import com.example.physics.acoustics.AcousticBoundaryConditions
import com.example.physics.acoustics.AcousticFrequencySpacing
import com.example.physics.acoustics.AcousticIncidenceDirection
import com.example.physics.acoustics.AcousticInterfaceAnalysis
import com.example.ui.theme.FieldLabTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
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
 * Focused Robolectric + Compose UI and controller tests for Stage 6V
 * Layered Acoustic Attenuation & Absorption UI Integration.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class LayeredAcousticAttenuationUiTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun clickTag(tag: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
  }

  @Test
  fun test01_openingLayeredMediaPreservesExistingDefaults() {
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
    assertEquals(3, state.layers.size)
    assertEquals(AcousticBoundaryConditions.RIGID_RIGID, state.boundaryConditions)
    assertEquals(3, state.layerAttenuations.size)
    assertTrue(state.layerAttenuations.all { it == AcousticAttenuationParameters.LOSSLESS })
    assertNull(state.lastSweepResult)
    assertNull(state.lastAttenuatedSweepResult)
    assertNull(state.attenuationErrorMessage)
    assertFalse(state.isAttenuatedSweepOutdated)
    composeTestRule.onNodeWithTag("layered_att_toggle").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_toggle").assertExists()
  }

  @Test
  fun test02_editingAttenuationUpdatesCorrectLayerOnly() {
    val layered = LayeredAcousticController()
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

    clickTag("layered_att_toggle")
    composeTestRule.onNodeWithTag("layered_att_content").assertExists()

    // Edit ONLY Layer 2 (index 1 - finite interior slab).
    composeTestRule.onNodeWithTag("layered_att_l1_alpha_input").performTextClearance()
    composeTestRule.onNodeWithTag("layered_att_l1_alpha_input").performTextInput("0.85")
    composeTestRule.onNodeWithTag("layered_att_l1_fref_input").performTextClearance()
    composeTestRule.onNodeWithTag("layered_att_l1_fref_input").performTextInput("400")
    composeTestRule.onNodeWithTag("layered_att_l1_exp_input").performTextClearance()
    composeTestRule.onNodeWithTag("layered_att_l1_exp_input").performTextInput("1.5")
    clickTag("layered_att_l1_apply_button")

    val models = layered.uiState.value.layerAttenuations
    assertEquals(AcousticAttenuationParameters.LOSSLESS, models[0])
    assertEquals(0.85, models[1].referenceAttenuationNpPerM, 1e-12)
    assertEquals(400.0, models[1].referenceFrequencyHz, 1e-12)
    assertEquals(1.5, models[1].frequencyExponent, 1e-12)
    assertEquals(AcousticAttenuationParameters.LOSSLESS, models[2])
    assertNull(layered.uiState.value.attenuationErrorMessage)
  }

  @Test
  fun test03_invalidAttenuationParametersRejectedWithClearFeedback() {
    val layered = LayeredAcousticController()
    assertTrue(layered.setLayerAttenuation(1, 0.5, 500.0, 1.0))
    val baseline = layered.uiState.value.layerAttenuations
    val baselineParams = layered.engine.parameters

    // Reject negative alpha_ref, zero/negative f_ref, negative n, NaN, Infinity, and out-of-range layer index.
    assertFalse(layered.setLayerAttenuation(1, -0.2, 500.0, 1.0))
    assertNotNull(layered.uiState.value.attenuationErrorMessage)
    assertEquals(baseline, layered.uiState.value.layerAttenuations)

    assertFalse(layered.setLayerAttenuation(1, 0.5, 0.0, 1.0))
    assertNotNull(layered.uiState.value.attenuationErrorMessage)
    assertEquals(baseline, layered.uiState.value.layerAttenuations)

    assertFalse(layered.setLayerAttenuation(1, 0.5, 500.0, -1.0))
    assertNotNull(layered.uiState.value.attenuationErrorMessage)
    assertEquals(baseline, layered.uiState.value.layerAttenuations)

    assertFalse(layered.setLayerAttenuation(1, Double.NaN, 500.0, 1.0))
    assertFalse(layered.setLayerAttenuation(1, Double.POSITIVE_INFINITY, 500.0, 1.0))
    assertFalse(layered.setLayerAttenuation(9, 0.5, 500.0, 1.0))
    assertEquals(baseline, layered.uiState.value.layerAttenuations)
    assertEquals(baselineParams, layered.engine.parameters)

    // UI rejects non-numeric text and displays error banner without altering committed values.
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
    clickTag("layered_att_toggle")
    composeTestRule.onNodeWithTag("layered_att_l1_alpha_input").performTextClearance()
    composeTestRule.onNodeWithTag("layered_att_l1_alpha_input").performTextInput("abc")
    clickTag("layered_att_l1_apply_button")
    composeTestRule.onNodeWithTag("layered_att_error_banner").assertExists()
    assertEquals(baseline, layered.uiState.value.layerAttenuations)
  }

  @Test
  fun test04_applyingValidParametersMarksOutdatedAndRefreshesResponse() {
    val layered = LayeredAcousticController()
    assertTrue(layered.runFrequencySweep(50.0, 1200.0, 61, AcousticFrequencySpacing.LINEAR))
    val initialSweep = checkNotNull(layered.uiState.value.lastAttenuatedSweepResult)
    assertEquals(0.0, initialSweep.maxAbsorptionSample.energyAbsorption, 1e-12)
    assertFalse(layered.uiState.value.isAttenuatedSweepOutdated)

    // Updating layer 1 attenuation marks sweep outdated.
    assertTrue(layered.setLayerAttenuation(1, 1.0, 500.0, 1.0))
    assertTrue(layered.uiState.value.isAttenuatedSweepOutdated)

    // Re-running sweep refreshes attenuated results and clears outdated notice.
    assertTrue(layered.runFrequencySweep(50.0, 1200.0, 61, AcousticFrequencySpacing.LINEAR))
    assertFalse(layered.uiState.value.isAttenuatedSweepOutdated)
    val refreshed = checkNotNull(layered.uiState.value.lastAttenuatedSweepResult)
    assertTrue("Expected significant absorption after enabling attenuation", refreshed.maxAbsorptionSample.energyAbsorption > 0.3)

    // Changing incidence direction also marks attenuated sweep outdated.
    layered.setIncidenceDirection(AcousticIncidenceDirection.FROM_RIGHT)
    assertTrue(layered.uiState.value.isAttenuatedSweepOutdated)
  }

  @Test
  fun test05_losslessDefaultsReproduceStage6TResponse() {
    val layered = LayeredAcousticController()
    assertTrue(layered.runFrequencySweep(20.0, 1200.0, 101, AcousticFrequencySpacing.LINEAR))

    val lossless = checkNotNull(layered.uiState.value.lastSweepResult)
    val attenuated = checkNotNull(layered.uiState.value.lastAttenuatedSweepResult)
    assertEquals(lossless.samples.size, attenuated.samples.size)

    for (i in lossless.samples.indices) {
      val s6t = lossless.samples[i]
      val s6u = attenuated.samples[i]
      assertEquals(s6t.energyReflection, s6u.energyReflection, 1e-13)
      assertEquals(s6t.energyTransmission, s6u.energyTransmission, 1e-13)
      assertEquals(0.0, s6u.energyAbsorption, 1e-12)
      assertEquals(s6t.transmissionMagnitude, s6u.transmissionMagnitude, 1e-13)
      assertEquals(s6t.reflectionMagnitude, s6u.reflectionMagnitude, 1e-13)
    }
  }

  @Test
  fun test06_reflectedTransmittedAndAbsorbedEnergyDisplayedDistinctly() {
    val layered = LayeredAcousticController()
    assertTrue(layered.setLayerAttenuation(1, 0.9, 500.0, 1.0))
    assertTrue(layered.runFrequencySweep(50.0, 1200.0, 61, AcousticFrequencySpacing.LINEAR))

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

    // Distinct visualization canvases for pressure amplitude, energy fractions, α(f), and phase.
    composeTestRule.onNodeWithTag("layered_freq_tp_graph").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_energy_graph").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_alpha_graph").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_phase_graph").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_inspect_slider").assertExists()

    // Distinct readouts separating dimensionless pressure coefficients from % energy fractions.
    composeTestRule.onNodeWithTag("layered_freq_rp_readout").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_tp_readout").assertExists()
    composeTestRule.onNodeWithTag("layered_freq_re_readout").assertExists().assertTextContains("%", substring = true)
    composeTestRule.onNodeWithTag("layered_freq_te_readout").assertExists().assertTextContains("%", substring = true)
    composeTestRule.onNodeWithTag("layered_freq_ae_readout").assertExists().assertTextContains("%", substring = true)
  }

  @Test
  fun test07_layerCountChangesDoNotLeaveStaleAttenuationOrResults() {
    val layered = LayeredAcousticController()
    assertTrue(layered.setLayerAttenuation(1, 1.2, 600.0, 2.0))
    assertTrue(layered.runFrequencySweep(50.0, 1000.0, 41, AcousticFrequencySpacing.LINEAR))
    assertNotNull(layered.uiState.value.lastAttenuatedSweepResult)

    // Switch 3 -> 2 layers: attenuation resets cleanly and prior sweep is cleared.
    assertTrue(layered.setLayerCount(2))
    assertEquals(2, layered.uiState.value.layerAttenuations.size)
    assertTrue(layered.uiState.value.layerAttenuations.all { it == AcousticAttenuationParameters.LOSSLESS })
    assertNull(layered.uiState.value.lastAttenuatedSweepResult)
    assertFalse(layered.uiState.value.isAttenuatedSweepOutdated)
    assertNull(layered.uiState.value.attenuationErrorMessage)

    // Switch 2 -> 4 layers: fresh 4 lossless models, no stale data.
    assertTrue(layered.setLayerCount(4))
    assertEquals(4, layered.uiState.value.layerAttenuations.size)
    assertTrue(layered.uiState.value.layerAttenuations.all { it == AcousticAttenuationParameters.LOSSLESS })
    assertNull(layered.uiState.value.lastAttenuatedSweepResult)
  }

  @Test
  fun test08_switchingModulesOrModesStopsInactiveAnimationLoops() {
    val showAcoustics = mutableStateOf(true)
    val uniform = AcousticController()
    val layered = LayeredAcousticController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (showAcoustics.value) {
          AcousticsScreen(controller = uniform, layeredController = layered)
        }
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(uniform.uiState.value.isFrameLoopActive)
    assertFalse(layered.uiState.value.isFrameLoopActive)

    // Switch to Layered Media and verify Uniform loop stops.
    clickTag("acoustics_exp_layered_tab")
    assertFalse(uniform.uiState.value.isFrameLoopActive)
    assertTrue(layered.uiState.value.isFrameLoopActive)

    // Switch back to Uniform and verify Layered loop stops.
    clickTag("acoustics_exp_uniform_tab")
    assertTrue(uniform.uiState.value.isFrameLoopActive)
    assertFalse(layered.uiState.value.isFrameLoopActive)

    // Switch back to Layered and leave Acoustics (dispose composable); layered loop stops immediately.
    clickTag("acoustics_exp_layered_tab")
    assertTrue(layered.uiState.value.isFrameLoopActive)
    showAcoustics.value = false
    Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
    assertFalse(layered.uiState.value.isFrameLoopActive)
    assertFalse(uniform.uiState.value.isFrameLoopActive)
    composeTestRule.onNodeWithTag("acoustics_screen").assertDoesNotExist()
  }

  @Test
  fun test09_asyncSweepRunsOffMainThreadShowsLoadingAndBlocksDuplicates() {
    val mainThread = Thread.currentThread()
    val startedLatch = CountDownLatch(1)
    val releaseLatch = CountDownLatch(1)
    val workerThreadRef = AtomicReference<Thread?>(null)
    val callCount = AtomicInteger(0)

    val layered = LayeredAcousticController(
      sweepRunner = { params, attModels, sweepParams, dir ->
        workerThreadRef.set(Thread.currentThread())
        callCount.incrementAndGet()
        startedLatch.countDown()
        check(releaseLatch.await(5, TimeUnit.SECONDS)) { "Timed out waiting for releaseLatch" }
        val lossless = AcousticInterfaceAnalysis.sweepLayeredTransmission(params, sweepParams)
        val attenuated = AcousticAttenuationAnalysis.sweep(params, attModels, sweepParams, dir)
        lossless to attenuated
      },
    )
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

      // Trigger full 2001-sample sweep asynchronously; main thread must return immediately while worker is blocked.
      assertTrue(layered.requestFrequencySweep(20.0, 1200.0, 2001, AcousticFrequencySpacing.LINEAR))
      assertTrue(layered.uiState.value.isSweepInProgress)
      assertTrue("Worker should have started off main thread", startedLatch.await(5, TimeUnit.SECONDS))

      val workerThread = checkNotNull(workerThreadRef.get())
      assertTrue(
        "Expected background worker thread, got main thread (${workerThread.name})",
        workerThread !== mainThread,
      )

      // Duplicate request while running must be ignored.
      assertFalse(layered.requestFrequencySweep(20.0, 1200.0, 2001, AcousticFrequencySpacing.LINEAR))
      assertEquals(1, callCount.get())

      // Loading indicator is displayed and button is disabled while calculating.
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag("layered_freq_loading_indicator", useUnmergedTree = true)
        .assertExists()
      composeTestRule.onNodeWithTag("layered_freq_analyze_button").assertIsNotEnabled()

      // Release worker and wait deterministically for main-looper state delivery.
      releaseLatch.countDown()
      composeTestRule.waitUntil(timeoutMillis = 5000L) {
        ShadowLooper.idleMainLooper()
        !layered.uiState.value.isSweepInProgress
      }
      composeTestRule.mainClock.advanceTimeByFrame()

      assertFalse(layered.uiState.value.isSweepInProgress)
      assertNull(layered.uiState.value.sweepErrorMessage)
      assertEquals(2001, layered.uiState.value.lastAttenuatedSweepResult?.samples?.size)
      composeTestRule.onNodeWithTag("layered_freq_loading_indicator", useUnmergedTree = true)
        .assertDoesNotExist()
    } finally {
      releaseLatch.countDown()
      layered.dispose()
    }
  }

  @Test
  fun test10_staleInFlightSweepCannotOverwriteNewerParameters() {
    val firstStarted = CountDownLatch(1)
    val releaseFirst = CountDownLatch(1)
    val firstFinished = CountDownLatch(1)
    val interceptNext = java.util.concurrent.atomic.AtomicBoolean(false)

    val layered = LayeredAcousticController(
      sweepRunner = { params, attModels, sweepParams, dir ->
        val shouldPause = interceptNext.compareAndSet(true, false)
        if (shouldPause) {
          firstStarted.countDown()
          check(releaseFirst.await(5, TimeUnit.SECONDS)) { "Timed out waiting for releaseFirst" }
        }
        val lossless = AcousticInterfaceAnalysis.sweepLayeredTransmission(params, sweepParams)
        val attenuated = AcousticAttenuationAnalysis.sweep(params, attModels, sweepParams, dir)
        if (shouldPause) {
          firstFinished.countDown()
        }
        lossless to attenuated
      },
    )
    try {
      // Establish a valid baseline sweep first.
      assertTrue(layered.runFrequencySweep(50.0, 1000.0, 41, AcousticFrequencySpacing.LINEAR))
      val baselineAtt = checkNotNull(layered.uiState.value.lastAttenuatedSweepResult)
      interceptNext.set(true)

      // Start sweep #1 and pause it in flight.
      assertTrue(layered.requestFrequencySweep(50.0, 1000.0, 101, AcousticFrequencySpacing.LINEAR))
      assertTrue(firstStarted.await(5, TimeUnit.SECONDS))
      assertTrue(layered.uiState.value.isSweepInProgress)

      // Mutate attenuation mid-flight: cancels sweep #1 and marks baseline outdated.
      assertTrue(layered.setLayerAttenuation(1, 1.0, 500.0, 1.0))
      assertFalse(layered.uiState.value.isSweepInProgress)
      assertTrue(layered.uiState.value.isAttenuatedSweepOutdated)

      // Let sweep #1 finish ignoring cancellation; stale result MUST be discarded.
      releaseFirst.countDown()
      assertTrue(firstFinished.await(5, TimeUnit.SECONDS))
      ShadowLooper.idleMainLooper()
      assertEquals(baselineAtt, layered.uiState.value.lastAttenuatedSweepResult)
      assertTrue(layered.uiState.value.isAttenuatedSweepOutdated)

      // Launch sweep #2 for the new attenuating configuration; result must apply cleanly.
      assertTrue(layered.requestFrequencySweep(50.0, 1000.0, 51, AcousticFrequencySpacing.LINEAR))
      val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
      while (layered.uiState.value.isSweepInProgress && System.nanoTime() < deadline) {
        ShadowLooper.idleMainLooper()
        Thread.yield()
      }
      assertFalse(layered.uiState.value.isSweepInProgress)
      assertFalse(layered.uiState.value.isAttenuatedSweepOutdated)
      val refreshed = checkNotNull(layered.uiState.value.lastAttenuatedSweepResult)
      assertEquals(51, refreshed.samples.size)
      assertTrue(refreshed.maxAbsorptionSample.energyAbsorption > 0.25)
    } finally {
      releaseFirst.countDown()
      layered.dispose()
    }
  }

  @Test
  fun test11_backgroundSweepErrorPreservesPreviousValidResult() {
    val layered = LayeredAcousticController()
    try {
      // Valid baseline sweep.
      assertTrue(layered.runFrequencySweep(50.0, 1000.0, 41, AcousticFrequencySpacing.LINEAR))
      val prevLossless = checkNotNull(layered.uiState.value.lastSweepResult)
      val prevAtt = checkNotNull(layered.uiState.value.lastAttenuatedSweepResult)

      // Configure overflowing power-law parameters so Stage 6U sweep throws IllegalArgumentException off-thread.
      assertTrue(layered.setLayerAttenuation(1, 10.0, 1.0, 500.0))
      assertTrue(layered.requestFrequencySweep(500.0, 1000.0, 21, AcousticFrequencySpacing.LINEAR))

      val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
      while (layered.uiState.value.isSweepInProgress && System.nanoTime() < deadline) {
        ShadowLooper.idleMainLooper()
        Thread.yield()
      }

      assertFalse(layered.uiState.value.isSweepInProgress)
      assertNotNull(layered.uiState.value.sweepErrorMessage)
      assertEquals(prevLossless, layered.uiState.value.lastSweepResult)
      assertEquals(prevAtt, layered.uiState.value.lastAttenuatedSweepResult)
      assertTrue(layered.uiState.value.isAttenuatedSweepOutdated)
    } finally {
      layered.dispose()
    }
  }

  @Test
  fun test12_switchingExperienceCancelsInFlightBackgroundSweep() {
    val started = CountDownLatch(1)
    val release = CountDownLatch(1)
    val finished = CountDownLatch(1)
    val layered = LayeredAcousticController(
      sweepRunner = { params, attModels, sweepParams, dir ->
        started.countDown()
        release.await(5, TimeUnit.SECONDS)
        val lossless = AcousticInterfaceAnalysis.sweepLayeredTransmission(params, sweepParams)
        val attenuated = AcousticAttenuationAnalysis.sweep(params, attModels, sweepParams, dir)
        finished.countDown()
        lossless to attenuated
      },
    )
    val uniform = AcousticController()
    try {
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

      assertTrue(layered.requestFrequencySweep(20.0, 1000.0, 101, AcousticFrequencySpacing.LINEAR))
      assertTrue(started.await(5, TimeUnit.SECONDS))
      assertTrue(layered.uiState.value.isSweepInProgress)

      // Switching away from Layered Media cancels the active sweep via DisposableEffect.onDispose.
      clickTag("acoustics_exp_uniform_tab")
      assertFalse(layered.uiState.value.isSweepInProgress)
      assertFalse(layered.uiState.value.isFrameLoopActive)
      assertTrue(uniform.uiState.value.isFrameLoopActive)

      release.countDown()
      assertTrue(finished.await(5, TimeUnit.SECONDS))
      ShadowLooper.idleMainLooper()
      assertNull(layered.uiState.value.lastAttenuatedSweepResult)
    } finally {
      release.countDown()
      layered.dispose()
    }
  }
}
