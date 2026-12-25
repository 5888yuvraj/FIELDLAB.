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
import com.example.physics.wavepropagation.WaveBoundaryConditions
import com.example.physics.wavepropagation.WaveEndCondition
import com.example.physics.wavepropagation.WaveModeClassification
import com.example.physics.wavepropagation.WaveStandingModes
import com.example.physics.wavepropagation.WaveSuperposition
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
import kotlin.math.PI
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class WaveStandingModesUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun test01_singleWaveRemainsDefaultAndAllThreeSubModesSwitchExclusively() {
    val single = WaveController()
    val interference = WaveInterferenceController()
    val standing = WaveStandingModesController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          waveController = single,
          waveInterferenceController = interference,
          waveStandingController = standing,
          initialMode = OscillationsMode.STRING_WAVES,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Single Wave remains default inside String Waves.
    composeTestRule.onNodeWithTag("wave_single_content").assertIsDisplayed()
    assertTrue(single.uiState.value.isFrameLoopActive)
    assertFalse(interference.uiState.value.isFrameLoopActive)
    assertFalse(standing.uiState.value.isFrameLoopActive)

    // Switch to Standing Waves & Harmonics.
    composeTestRule.onNodeWithTag("wave_submode_standing_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("wave_standing_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("standing_mode_canvas").assertIsDisplayed()
    assertFalse(single.uiState.value.isFrameLoopActive)
    assertFalse(interference.uiState.value.isFrameLoopActive)
    assertTrue(standing.uiState.value.isFrameLoopActive)

    // Switch to Interference -> Standing stops, Interference runs.
    composeTestRule.onNodeWithTag("wave_submode_interference_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("wave_interference_content").assertIsDisplayed()
    assertFalse(standing.uiState.value.isFrameLoopActive)
    assertTrue(interference.uiState.value.isFrameLoopActive)

    // Switch back to Standing, then switch top-level mode to SHM -> all wave loops stop.
    composeTestRule.onNodeWithTag("wave_submode_standing_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(standing.uiState.value.isFrameLoopActive)

    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
    assertFalse(single.uiState.value.isFrameLoopActive)
    assertFalse(interference.uiState.value.isFrameLoopActive)
    assertFalse(standing.uiState.value.isFrameLoopActive)
  }

  @Test
  fun test02_pureModeInitializationMatchesEigenvectorAmplitudeAndVelocity() {
    val controller = WaveStandingModesController()
    assertTrue(
      controller.initializeMode(
        nextModeNumber = 3,
        amplitudeMeters = 0.06,
        initialVelocityMps = 0.4,
      ),
    )
    val expected = WaveStandingModes.buildPureModeInitialState(
      controller.engine.parameters,
      modeNumber = 3,
      displacementAmplitudeMeters = 0.06,
      initialModalVelocityMetersPerSec = 0.4,
    )
    assertArrayEquals(expected.displacementCopy(), controller.engine.displacementCopy(), 0.0)
    assertArrayEquals(expected.velocityCopy(), controller.engine.velocityCopy(), 0.0)
    assertEquals(0.06, controller.uiState.value.maxAbsDisplacement, 1e-12)
    assertEquals(4, controller.uiState.value.modeSpec.nodes.size)
    assertEquals(3, controller.uiState.value.modeSpec.antinodes.size)
  }

  @Test
  fun test03_validModesAdaptToBoundaryConditionsAndFreeFreeZeroModeDisplaysRigidTranslation() {
    val controller = WaveStandingModesController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val state by controller.uiState.collectAsState()
      FieldLabTheme {
        WaveStandingModeCanvasCard(controller = controller, uiState = state)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    assertEquals(1..99, controller.uiState.value.validModeRange)
    assertTrue(controller.setBoundaryConditions(WaveBoundaryConditions.FREE_FREE))
    assertEquals(0..100, controller.uiState.value.validModeRange)
    assertTrue(controller.selectMode(0))
    composeTestRule.mainClock.advanceTimeByFrame()

    assertEquals(WaveModeClassification.RIGID_TRANSLATION, controller.uiState.value.modeSpec.classification)
    assertEquals(0.0, controller.uiState.value.modeSpec.discreteAngularFrequencyRadS, 0.0)
    assertTrue(controller.uiState.value.modeSpec.periodSeconds.isInfinite())
    assertTrue(controller.uiState.value.modeSpec.nodes.isEmpty())
    composeTestRule.onNodeWithTag("standing_canvas_title").assertTextEquals("Mode p = 0 · Rigid Translation")
    composeTestRule.onNodeWithTag("standing_canvas_boundary_badge").assertTextEquals("Free–Free")

    // Mixed boundary updates valid range to 1..100 and clamps mode 0 -> 1.
    assertTrue(controller.setLeftEndCondition(WaveEndCondition.FIXED))
    assertEquals(WaveBoundaryConditions.FIXED_FREE, controller.uiState.value.boundaryConditions)
    assertEquals(1..100, controller.uiState.value.validModeRange)
    assertEquals(1, controller.uiState.value.selectedModeNumber)
  }

  @Test
  fun test04_analyzeCurrentWaveUsesActualEngineStateAndMarksOutdatedOnChange() {
    val controller = WaveStandingModesController()
    val p = controller.engine.parameters
    val m1 = WaveStandingModes.buildPureModeInitialState(p, 1, displacementAmplitudeMeters = 0.04)
    val m4 = WaveStandingModes.buildPureModeInitialState(p, 4, displacementAmplitudeMeters = 0.03)
    val combined = WaveSuperposition.combine(p, m1, m4)
    assertTrue(controller.applyCustomState(combined))

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val state by controller.uiState.collectAsState()
      FieldLabTheme {
        WaveHarmonicSpectrumCard(
          uiState = state,
          onAnalyzeCurrentWave = { controller.analyzeCurrentWave() },
          onSelectMode = { controller.selectMode(it) },
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Click Analyze Current Wave button.
    composeTestRule.onNodeWithTag("standing_analyze_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()

    val analysis = controller.uiState.value.latestAnalysis
    assertNotNull(analysis)
    assertFalse(controller.uiState.value.isAnalysisOutdated)
    assertEquals(0.04, analysis!!.entryForMode(1)!!.normalizedDisplacementAmplitude, 1e-12)
    assertEquals(0.03, analysis.entryForMode(4)!!.normalizedDisplacementAmplitude, 1e-12)
    assertEquals(0.0, analysis.entryForMode(2)!!.normalizedDisplacementAmplitude, 1e-12)
    assertTrue(analysis.relativeEnergyResidual < 1e-11)
    composeTestRule.onNodeWithTag("standing_analysis_summary").assertIsDisplayed()

    // Changing physical parameter marks analysis outdated.
    assertTrue(controller.applyParameters(tensionNewtons = 40.0))
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(controller.uiState.value.isAnalysisOutdated)
    composeTestRule.onNodeWithTag("standing_analysis_outdated_banner").assertIsDisplayed()
  }

  @Test
  fun test05_modeIncrementDecrementButtonsAndExactFrequenciesDisplayed() {
    val controller = WaveStandingModesController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val state by controller.uiState.collectAsState()
      FieldLabTheme {
        WavePureModeControlsCard(
          uiState = state,
          onSelectMode = { controller.selectMode(it) },
          onAmplitudeChange = { controller.setDisplacementAmplitude(it) },
          onInitialVelocityChange = { controller.setInitialModalVelocity(it) },
          onInitializeMode = { controller.initializeMode() },
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    assertEquals(1, controller.uiState.value.selectedModeNumber)
    composeTestRule.onNodeWithTag("standing_mode_inc_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(2, controller.uiState.value.selectedModeNumber)
    val expectedOmega = controller.engine.parameters.discreteModeAngularFrequency(2)
    assertEquals(expectedOmega, controller.uiState.value.modeSpec.discreteAngularFrequencyRadS, 1e-14)
    assertEquals((2.0 * PI) / expectedOmega, controller.uiState.value.modeSpec.periodSeconds, 1e-14)

    composeTestRule.onNodeWithTag("standing_mode_dec_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(1, controller.uiState.value.selectedModeNumber)
  }

  @Test
  fun test06_pauseResumeResetAndScreenDisposalStopFrameUpdates() {
    val controller = WaveStandingModesController()
    val initSnap = controller.engine.snapshot()
    controller.start()
    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    repeat(20) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
    }
    assertTrue(controller.engine.simulationTime > 0.1)

    controller.pause()
    val pausedSnap = controller.engine.snapshot()
    repeat(20) {
      tNanos += 16_666_667L
      assertEquals(0, controller.onAnimationFrame(tNanos))
    }
    assertEquals(pausedSnap, controller.engine.snapshot())

    controller.resume()
    tNanos += 16_666_667L
    controller.onAnimationFrame(tNanos)
    tNanos += 16_666_667L
    assertTrue(controller.onAnimationFrame(tNanos) > 0)
    assertTrue(controller.engine.simulationTime > pausedSnap.timeSeconds)

    controller.reset()
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)
    assertEquals(initSnap, controller.engine.snapshot())

    val show = mutableStateOf(true)
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (show.value) {
          OscillationsScreen(
            waveStandingController = controller,
            initialMode = OscillationsMode.STRING_WAVES,
            initialWaveSubMode = StringWaveSubMode.STANDING_WAVES,
          )
        }
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(controller.uiState.value.isFrameLoopActive)
    composeTestRule.onNodeWithText("READY").assertIsDisplayed()

    show.value = false
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(controller.uiState.value.isFrameLoopActive)
  }

  @Test
  fun test07_analyticalTrajectoryMatchesNumericalEngineInStandingMode() {
    val controller = WaveStandingModesController(initialModeNumber = 2, initialAmplitudeM = 0.05, initialModalVelocityMps = 0.2)
    repeat(50) {
      assertTrue(controller.stepExplicit(0.001))
    }
    val qAnalytic = controller.uiState.value.analyticalCoordinateAtTime
    val norm = WaveStandingModes.normalizedModeShapeCopy(controller.engine.parameters, 2)
    var maxErr = 0.0
    for (i in 0 until controller.engine.gridPointCount) {
      maxErr = maxOf(maxErr, abs(controller.engine.displacementAt(i) - qAnalytic * norm[i]))
    }
    assertTrue("Analytical vs numerical modal discrepancy too large: $maxErr", maxErr < 5e-4)
  }
}
