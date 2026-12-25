package com.example.ui.waves

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.DampedOscillatorParameters
import com.example.physics.waves.MAX_FREQUENCY_SWEEP_SAMPLES
import com.example.physics.waves.ResonanceAnalyzer
import com.example.physics.waves.ResonancePeakResult
import com.example.physics.waves.ShmParameters
import com.example.physics.waves.SteadyStateResponse
import com.example.physics.waves.SweepSpacing
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class FrequencyResponseUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun makeDamped(
    m: Double = 1.0,
    k: Double = 16.0,
    b: Double = 1.0,
  ) = DampedOscillatorParameters(
    shmParameters = ShmParameters(
      mass = m,
      springConstant = k,
      initialDisplacement = 0.0,
      initialVelocity = 0.0,
    ),
    dampingCoefficient = b,
  )

  @Test
  fun test01_panelOpensClosesAndRetainsLastValidResult() {
    val controller = FrequencyResponseController(
      initialDampedParameters = makeDamped(1.0, 16.0, 1.0),
      initialForceAmplitudeN = 6.0,
      initialDrivingFrequencyRadS = 3.0,
    )

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        val state by controller.uiState.collectAsStateWithLifecycle()
        FrequencyResponsePanelCard(
          uiState = state,
          onToggleExpanded = { controller.toggleExpanded() },
          onMinFrequencyChange = { controller.onMinFrequencyChanged(it) },
          onMaxFrequencyChange = { controller.onMaxFrequencyChanged(it) },
          onSampleCountChange = { controller.onSampleCountChanged(it) },
          onSpacingChange = { controller.onSpacingChanged(it) },
          onAnalyze = { controller.analyze() },
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Starts collapsed.
    assertFalse(controller.uiState.value.isExpanded)
    composeTestRule.onNodeWithTag("freq_analyze_button").assertDoesNotExist()

    // Open panel and analyze.
    composeTestRule.onNodeWithTag("freq_response_header_toggle").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(controller.uiState.value.isExpanded)
    composeTestRule.onNodeWithTag("freq_analyze_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("freq_empty_state").assertIsDisplayed()

    composeTestRule.onNodeWithTag("freq_analyze_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    val savedResult = controller.uiState.value.lastResult
    assertNotNull(savedResult)
    composeTestRule.onNodeWithTag("freq_amplitude_graph").assertIsDisplayed()
    composeTestRule.onNodeWithTag("freq_phase_graph").assertIsDisplayed()

    // Collapse panel and verify last valid result is retained.
    composeTestRule.onNodeWithTag("freq_response_header_toggle").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(controller.uiState.value.isExpanded)
    assertSame(savedResult, controller.uiState.value.lastResult)
    composeTestRule.onNodeWithTag("freq_amplitude_graph").assertDoesNotExist()

    // Reopen panel: result is still present.
    composeTestRule.onNodeWithTag("freq_response_header_toggle").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("freq_amplitude_graph").assertIsDisplayed()
  }

  @Test
  fun test02_existingForcedSimulationStatePreservedWhenPanelToggles() {
    val forced = ForcedOscillatorController()
    val freq = FrequencyResponseController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          forcedController = forced,
          frequencyResponseController = freq,
          initialMode = OscillationsMode.FORCED,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    forced.start()
    var tNanos = 0L
    forced.onAnimationFrame(tNanos)
    repeat(20) {
      tNanos += 16_666_667L
      forced.onAnimationFrame(tNanos)
    }
    val beforeSnap = forced.engine.snapshot()
    assertTrue(beforeSnap.stepCount > 0L)

    freq.toggleExpanded()
    assertTrue(freq.analyze())
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(ShmPlaybackState.RUNNING, forced.uiState.value.playbackState)
    assertEquals(beforeSnap.stepCount, forced.engine.stepCount)

    freq.toggleExpanded()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(ShmPlaybackState.RUNNING, forced.uiState.value.playbackState)
    assertEquals(beforeSnap.timeSeconds, forced.engine.simulationTime, 0.0)
  }

  @Test
  fun test03_linearAndLogarithmicSweepsAndValidationRules() {
    val controller = FrequencyResponseController(
      initialDampedParameters = makeDamped(1.0, 16.0, 1.0),
      initialForceAmplitudeN = 4.0,
      initialDrivingFrequencyRadS = 3.0,
    )

    // Linear sweep permits zero minimum frequency.
    controller.onSpacingChanged(SweepSpacing.LINEAR)
    controller.onMinFrequencyChanged("0.0")
    controller.onMaxFrequencyChanged("10.0")
    controller.onSampleCountChanged("6")
    assertNull("Changing inputs must not auto-run analyze", controller.uiState.value.lastResult)
    assertTrue(controller.analyze())
    val linResult = controller.uiState.value.lastResult!!
    assertEquals(SweepSpacing.LINEAR, linResult.config.spacing)
    assertEquals(6, linResult.samples.size)
    assertEquals(0.0, linResult.samples.first().angularFrequency, 0.0)
    assertEquals(10.0, linResult.samples.last().angularFrequency, 0.0)

    // Invalid logarithmic zero minimum must be rejected WITHOUT destroying last valid result.
    controller.onSpacingChanged(SweepSpacing.LOGARITHMIC)
    controller.onMinFrequencyChanged("0.0")
    assertFalse(controller.analyze())
    assertNotNull(controller.uiState.value.errorMessage)
    assertSame("Invalid input must preserve previous valid sweep result", linResult, controller.uiState.value.lastResult)

    // Valid logarithmic sweep succeeds.
    controller.onMinFrequencyChanged("0.5")
    controller.onMaxFrequencyChanged("50.0")
    controller.onSampleCountChanged("3")
    assertTrue(controller.analyze())
    val logResult = controller.uiState.value.lastResult!!
    assertEquals(SweepSpacing.LOGARITHMIC, logResult.config.spacing)
    assertEquals(5.0, logResult.samples[1].angularFrequency, 1e-12)
    assertNull(controller.uiState.value.errorMessage)

    // Invalid ranges rejected.
    controller.onMinFrequencyChanged("10.0")
    controller.onMaxFrequencyChanged("5.0")
    assertFalse(controller.analyze())
    controller.onMinFrequencyChanged("5.0")
    controller.onMaxFrequencyChanged("5.0")
    assertFalse(controller.analyze())
    controller.onMinFrequencyChanged("-1.0")
    controller.onMaxFrequencyChanged("5.0")
    assertFalse(controller.analyze())
    controller.onMinFrequencyChanged("abc")
    assertFalse(controller.analyze())

    // Sample-count limits enforced (must be in 2..MAX_FREQUENCY_SWEEP_SAMPLES).
    controller.onSpacingChanged(SweepSpacing.LINEAR)
    controller.onMinFrequencyChanged("0.0")
    controller.onMaxFrequencyChanged("10.0")
    controller.onSampleCountChanged("1")
    assertFalse(controller.analyze())
    controller.onSampleCountChanged("${MAX_FREQUENCY_SWEEP_SAMPLES + 1}")
    assertFalse(controller.analyze())
    controller.onSampleCountChanged("12.5")
    assertFalse(controller.analyze())
    assertSame("All invalid edits must keep last valid result intact", logResult, controller.uiState.value.lastResult)
  }

  @Test
  fun test04_theoreticalPeakDistinctFromSampledMaximumMatchesStage6E() {
    val damped = makeDamped(1.0, 16.0, 1.0) // ω₀ = 4, ω_r = sqrt(15.5) ≈ 3.937 rad/s
    val f0 = 4.0
    val controller = FrequencyResponseController(
      initialDampedParameters = damped,
      initialForceAmplitudeN = f0,
      initialDrivingFrequencyRadS = 2.0,
    )
    controller.onSpacingChanged(SweepSpacing.LINEAR)
    controller.onMinFrequencyChanged("1.0")
    controller.onMaxFrequencyChanged("9.0")
    controller.onSampleCountChanged("5") // grid: 1, 3, 5, 7, 9 (misses ω_r!)
    assertTrue(controller.analyze())

    val expected = ResonanceAnalyzer(damped, f0).sweep(controller.uiState.value.lastResult!!.config)
    val actual = controller.uiState.value.lastResult!!
    assertEquals(expected, actual)

    val peak = actual.analyticalResonance.result as ResonancePeakResult.NonzeroPeak
    assertEquals(3.0, actual.sampledMaximum!!.angularFrequency, 1e-15)
    assertTrue(
      "Theoretical resonance ω_r must be distinct from sampled grid maximum",
      abs(peak.resonanceFrequency - actual.sampledMaximum.angularFrequency) > 0.5,
    )

    controller.setExpanded(true)
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        val state by controller.uiState.collectAsStateWithLifecycle()
        FrequencyResponsePanelCard(
          uiState = state,
          onToggleExpanded = {},
          onMinFrequencyChange = {},
          onMaxFrequencyChange = {},
          onSampleCountChange = {},
          onSpacingChange = {},
          onAnalyze = {},
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("freq_theoretical_peak_value", useUnmergedTree = true)
      .assertTextContains("3.937", substring = true)
    composeTestRule.onNodeWithTag("freq_sampled_max_value", useUnmergedTree = true)
      .assertTextContains("3.000", substring = true)
    composeTestRule.onNodeWithTag("freq_current_drive_value", useUnmergedTree = true)
      .assertTextContains("A=", substring = true)
  }

  @Test
  fun test05_zeroFrequencyMaximumAndZeroForceClassifications() {
    // Heavily damped: ζ = 1.0 > 1/√2 -> MaxAtZeroFrequency
    val dcController = FrequencyResponseController(
      initialDampedParameters = makeDamped(1.0, 16.0, 8.0),
      initialForceAmplitudeN = 16.0,
      initialDrivingFrequencyRadS = 2.0,
    )
    assertTrue(dcController.analyze())
    assertTrue(dcController.uiState.value.lastResult!!.analyticalResonance.result is ResonancePeakResult.MaxAtZeroFrequency)
    dcController.setExpanded(true)

    // Zero driving force -> ZeroForce
    val zeroForceController = FrequencyResponseController(
      initialDampedParameters = makeDamped(1.0, 16.0, 0.0),
      initialForceAmplitudeN = 0.0,
      initialDrivingFrequencyRadS = 4.0,
    )
    assertTrue(zeroForceController.analyze())
    assertTrue(zeroForceController.uiState.value.lastResult!!.analyticalResonance.result is ResonancePeakResult.ZeroForce)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        val state by dcController.uiState.collectAsStateWithLifecycle()
        FrequencyResponsePanelCard(
          uiState = state,
          onToggleExpanded = {},
          onMinFrequencyChange = {},
          onMaxFrequencyChange = {},
          onSampleCountChange = {},
          onSpacingChange = {},
          onAnalyze = {},
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("Maximum at Zero Frequency").assertIsDisplayed()
  }

  @Test
  fun test06_undampedResonanceAndPhaseDiscontinuityHandledSafely() {
    val controller = FrequencyResponseController(
      initialDampedParameters = makeDamped(1.0, 16.0, 0.0), // ω₀ = 4.0 rad/s, b = 0
      initialForceAmplitudeN = 5.0,
      initialDrivingFrequencyRadS = 4.0, // exact singular resonance
    )
    controller.onMinFrequencyChanged("0.0")
    controller.onMaxFrequencyChanged("8.0")
    controller.onSampleCountChanged("5") // hits exact ω = 4.0 singularity at index 2
    assertTrue(controller.analyze())
    val result = controller.uiState.value.lastResult!!
    assertTrue(result.containsUnboundedSample)
    assertTrue(result.analyticalResonance.result is ResonancePeakResult.UndampedUnbounded)
    assertTrue(result.samples[2].response is SteadyStateResponse.UnboundedResonance)

    // Phase step 0 -> π must be flagged as a discontinuity (never connected with a vertical line).
    assertTrue(FrequencyResponseController.isPhaseDiscontinuity(0.0, PI))
    assertTrue(FrequencyResponseController.isPhaseDiscontinuity(PI, 0.0))
    assertFalse(FrequencyResponseController.isPhaseDiscontinuity(0.2, 0.5))

    // Log coordinate transform returns null safely for non-positive/non-finite frequencies.
    assertNull(FrequencyResponseController.normalizedFrequencyX(0.0, 0.5, 10.0, SweepSpacing.LOGARITHMIC))
    assertNull(FrequencyResponseController.normalizedFrequencyX(Double.NaN, 0.0, 10.0, SweepSpacing.LINEAR))
    assertEquals(0.5f, FrequencyResponseController.normalizedFrequencyX(5.0, 1.0, 25.0, SweepSpacing.LOGARITHMIC)!!, 1e-5f)

    controller.setExpanded(true)
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        val state by controller.uiState.collectAsStateWithLifecycle()
        FrequencyResponsePanelCard(
          uiState = state,
          onToggleExpanded = {},
          onMinFrequencyChange = {},
          onMaxFrequencyChange = {},
          onSampleCountChange = {},
          onSpacingChange = {},
          onAnalyze = {},
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("freq_singularity_badge", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("freq_current_drive_value", useUnmergedTree = true)
      .assertTextContains("Unbounded", substring = true)
    composeTestRule.onNodeWithText("Infinity", substring = true).assertDoesNotExist()
    composeTestRule.onNodeWithText("NaN", substring = true).assertDoesNotExist()
  }

  @Test
  fun test07_changingPhysicalParametersMarksPreviousResultOutdated() {
    val controller = FrequencyResponseController(
      initialDampedParameters = makeDamped(1.0, 16.0, 1.0),
      initialForceAmplitudeN = 6.0,
      initialDrivingFrequencyRadS = 3.0,
    )
    assertTrue(controller.analyze())
    assertFalse(controller.uiState.value.isOutdated)

    // Changing only driving frequency updates current-frequency marker WITHOUT invalidating sweep.
    controller.syncSourceParameters(makeDamped(1.0, 16.0, 1.0), 6.0, 5.0)
    assertFalse(controller.uiState.value.isOutdated)
    assertEquals(5.0, controller.uiState.value.currentDrivingPoint!!.angularFrequency, 0.0)

    // Changing mass/spring/damping/force amplitude marks existing sweep as outdated.
    controller.syncSourceParameters(makeDamped(1.0, 16.0, 2.5), 6.0, 5.0)
    assertTrue(controller.uiState.value.isOutdated)
    assertNotNull(controller.uiState.value.lastResult)

    // Re-running Analyze clears outdated flag.
    assertTrue(controller.analyze())
    assertFalse(controller.uiState.value.isOutdated)
  }

  @Test
  fun test08_switchingAwayFromForcedStopsInactiveLoops() {
    val shm = ShmController()
    val damped = DampedOscillatorController()
    val forced = ForcedOscillatorController()
    val freq = FrequencyResponseController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          controller = shm,
          dampedController = damped,
          forcedController = forced,
          frequencyResponseController = freq,
          initialMode = OscillationsMode.FORCED,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(forced.uiState.value.isFrameLoopActive)
    assertFalse(shm.uiState.value.isFrameLoopActive)
    assertFalse(damped.uiState.value.isFrameLoopActive)

    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse("Forced loop must stop when leaving Forced mode", forced.uiState.value.isFrameLoopActive)
    assertTrue(shm.uiState.value.isFrameLoopActive)
    assertFalse(damped.uiState.value.isFrameLoopActive)
  }
}
