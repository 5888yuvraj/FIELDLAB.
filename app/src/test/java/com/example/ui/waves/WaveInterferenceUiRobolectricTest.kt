package com.example.ui.waves

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import com.example.physics.wavepropagation.WaveBoundaryConditions
import com.example.physics.wavepropagation.WaveEndCondition
import com.example.physics.wavepropagation.WaveInterferencePreset
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class WaveInterferenceUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun test01_singleWaveRemainsDefaultAndInterferenceLoopSwitchesExclusively() {
    val single = WaveController()
    val interference = WaveInterferenceController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          waveController = single,
          waveInterferenceController = interference,
          initialMode = OscillationsMode.STRING_WAVES,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // 1. Single Wave remains default inside String Waves.
    composeTestRule.onNodeWithTag("wave_single_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("wave_interference_content").assertDoesNotExist()
    assertTrue(single.uiState.value.isFrameLoopActive)
    assertFalse(interference.uiState.value.isFrameLoopActive)

    // 2. Select Superposition & Interference -> Single loop stops, Interference starts.
    composeTestRule.onNodeWithTag("wave_submode_interference_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("wave_interference_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("interference_string_canvas").assertIsDisplayed()
    assertFalse(single.uiState.value.isFrameLoopActive)
    assertTrue(interference.uiState.value.isFrameLoopActive)

    // 3. Return to Single Wave -> Interference loop stops.
    composeTestRule.onNodeWithTag("wave_submode_single_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("wave_single_content").assertIsDisplayed()
    assertTrue(single.uiState.value.isFrameLoopActive)
    assertFalse(interference.uiState.value.isFrameLoopActive)

    // 4. Switch to Interference, then switch top-level mode to SHM -> both wave loops stop.
    composeTestRule.onNodeWithTag("wave_submode_interference_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(interference.uiState.value.isFrameLoopActive)

    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
    assertFalse(single.uiState.value.isFrameLoopActive)
    assertFalse(interference.uiState.value.isFrameLoopActive)
  }

  @Test
  fun test02_constructiveAndDestructivePresetsConfigureExpectedPulses() {
    val controller = WaveInterferenceController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val state by controller.uiState.collectAsState()
      FieldLabTheme {
        WaveInterferencePresetsCard(
          activePreset = state.preset,
          numericalWarning = state.numericalWarning,
          errorMessage = state.errorMessage,
          onSelectPreset = { controller.selectPreset(it) },
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Constructive default: both positive amplitudes traveling toward each other.
    assertEquals(WaveInterferencePreset.CONSTRUCTIVE, controller.uiState.value.preset)
    assertEquals(2, controller.uiState.value.componentCount)
    assertTrue(controller.uiState.value.pulses[0].signedAmplitudeMeters > 0.0)
    assertTrue(controller.uiState.value.pulses[1].signedAmplitudeMeters > 0.0)
    assertEquals(WavePropagationDirection.RIGHT, controller.uiState.value.pulses[0].direction)
    assertEquals(WavePropagationDirection.LEFT, controller.uiState.value.pulses[1].direction)

    // Tap Destructive preset -> opposite polarity pulses.
    composeTestRule.onNodeWithTag("interference_preset_destructive").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(WaveInterferencePreset.DESTRUCTIVE, controller.uiState.value.preset)
    assertTrue(controller.uiState.value.pulses[0].signedAmplitudeMeters > 0.0)
    assertTrue(controller.uiState.value.pulses[1].signedAmplitudeMeters < 0.0)

    // Tap Partial preset -> unequal amplitudes/widths.
    composeTestRule.onNodeWithTag("interference_preset_partial").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(WaveInterferencePreset.PARTIAL, controller.uiState.value.preset)
    assertTrue(
      abs(controller.uiState.value.pulses[0].signedAmplitudeMeters) !=
        abs(controller.uiState.value.pulses[1].signedAmplitudeMeters),
    )
  }

  @Test
  fun test03_customTwoThreeFourPulsesAndDirectionAndPolarityControls() {
    val controller = WaveInterferenceController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val state by controller.uiState.collectAsState()
      FieldLabTheme {
        WaveInterferencePulsesCard(
          uiState = state,
          onComponentCountChange = { controller.setComponentCount(it) },
          onUpdatePulse = { idx, amp, centerFrac, width, dir ->
            controller.updatePulse(idx, amp, centerFrac, width, dir)
          },
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("interference_count_3_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(3, controller.uiState.value.componentCount)
    assertEquals(WaveInterferencePreset.CUSTOM, controller.uiState.value.preset)
    composeTestRule.onNodeWithTag("interference_pulse_3_card").assertIsDisplayed()

    composeTestRule.onNodeWithTag("interference_count_4_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(4, controller.uiState.value.componentCount)
    composeTestRule.onNodeWithTag("interference_pulse_4_card").assertExists()

    // Flip pulse 1 direction from RIGHT to LEFT via UI button.
    composeTestRule.onNodeWithTag("interference_pulse_1_left").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(WavePropagationDirection.LEFT, controller.uiState.value.pulses[0].direction)

    // Update pulse 2 signed amplitude to negative via controller.
    assertTrue(controller.updatePulse(1, signedAmplitudeMeters = -0.05))
    assertEquals(-0.05, controller.uiState.value.pulses[1].signedAmplitudeMeters, 0.0)

    // Drop back to 2 pulses.
    composeTestRule.onNodeWithTag("interference_count_2_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(2, controller.uiState.value.componentCount)
    composeTestRule.onNodeWithTag("interference_pulse_3_card").assertDoesNotExist()
    composeTestRule.onNodeWithTag("interference_pulse_4_card").assertDoesNotExist()
  }

  @Test
  fun test04_boundaryConditionsPreservedAndCanvasBadgeUpdates() {
    val controller = WaveInterferenceController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val state by controller.uiState.collectAsState()
      FieldLabTheme {
        WaveInterferenceCanvasCard(controller = controller, uiState = state)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    assertTrue(controller.setLeftEndCondition(WaveEndCondition.FREE))
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(WaveBoundaryConditions.FREE_FIXED, controller.uiState.value.boundaryConditions)
    composeTestRule.onNodeWithTag("interference_canvas_boundary_badge")
      .assertTextEquals("Free–Fixed")

    // Switching preset preserves active boundary condition.
    assertTrue(controller.selectPreset(WaveInterferencePreset.DESTRUCTIVE))
    assertEquals(WaveBoundaryConditions.FREE_FIXED, controller.uiState.value.boundaryConditions)
  }

  @Test
  fun test05_renderBuffersMatchActualEngineStatesAndPauseResumeResetSynchronize() {
    val controller = WaveInterferenceController()
    val initSnap = controller.engine.snapshot()
    controller.start()
    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    repeat(20) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
    }

    controller.syncRenderBuffers()
    assertArrayEquals(controller.engine.resultantDisplacementCopy(), controller.renderResultantBuffer, 0.0)
    assertArrayEquals(controller.engine.componentDisplacementCopy(0), controller.renderComponentBuffers[0], 0.0)
    assertArrayEquals(controller.engine.componentDisplacementCopy(1), controller.renderComponentBuffers[1], 0.0)

    controller.pause()
    val pausedSnap = controller.engine.snapshot()
    repeat(30) {
      tNanos += 16_666_667L
      assertEquals(0, controller.onAnimationFrame(tNanos))
    }
    assertEquals(pausedSnap, controller.engine.snapshot())
    for (j in 0 until controller.engine.componentCount) {
      assertEquals(pausedSnap.timeSeconds, controller.engine.componentSimulationTime(j), 0.0)
    }

    controller.resume()
    tNanos += 16_666_667L
    controller.onAnimationFrame(tNanos) // prime
    tNanos += 16_666_667L
    assertTrue(controller.onAnimationFrame(tNanos) > 0)
    assertTrue(controller.engine.simulationTime > pausedSnap.timeSeconds)

    controller.reset()
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)
    assertEquals(initSnap, controller.engine.snapshot())
    assertEquals(1, controller.extremaHistory.size)
  }

  @Test
  fun test06_parameterChangesRebuildExperimentAndExtremaHistoryRemainsBounded() {
    val cap = 60
    val controller = WaveInterferenceController(extremaHistoryCapacity = cap)
    assertTrue(controller.applyParameters(lengthMeters = 4.0, tensionNewtons = 64.0, linearDensityKgPerM = 0.25, gridPointCount = 201))
    assertEquals(4.0, controller.engine.parameters.lengthMeters, 0.0)
    assertEquals(201, controller.engine.gridPointCount)
    assertEquals(16.0, controller.engine.waveSpeed, 1e-12)
    assertEquals(0.0, controller.engine.simulationTime, 0.0)

    controller.start()
    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    repeat(500) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
      assertTrue(controller.extremaHistory.size <= cap)
    }
    assertEquals(cap, controller.extremaHistory.size)
  }

  @Test
  fun test07_groupNumericalRejectionPausesExperimentAndScreenDisposalStopsLoop() {
    val controller = WaveInterferenceController()
    controller.start()
    assertTrue(controller.stepExplicit(0.01))
    val before = controller.engine.snapshot()
    val excessiveDt = controller.engine.parameters.maxStableSubstepDt * (MAX_INTERNAL_SUBSTEPS + 5.0)
    assertFalse(controller.stepExplicit(excessiveDt))
    assertEquals(ShmPlaybackState.PAUSED, controller.uiState.value.playbackState)
    assertNotNull(controller.uiState.value.numericalWarning)
    assertEquals(before, controller.engine.snapshot())

    val show = mutableStateOf(true)
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (show.value) {
          OscillationsScreen(
            waveInterferenceController = controller,
            initialMode = OscillationsMode.STRING_WAVES,
            initialWaveSubMode = StringWaveSubMode.INTERFERENCE,
          )
        }
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(controller.uiState.value.isFrameLoopActive)
    composeTestRule.onNodeWithText("PAUSED").assertIsDisplayed()

    show.value = false
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(controller.uiState.value.isFrameLoopActive)
  }
}
