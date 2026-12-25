package com.example.ui.waves

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import com.example.physics.wavepropagation.MAX_GRID_POINTS
import com.example.physics.wavepropagation.MIN_GRID_POINTS
import com.example.physics.wavepropagation.WaveInitialState
import com.example.physics.wavepropagation.WaveStringParameters
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertArrayEquals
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
import kotlin.math.PI
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class WaveUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun test01_shmRemainsDefaultAndAllFiveModesAccessibleExclusively() {
    val shm = ShmController()
    val damped = DampedOscillatorController()
    val forced = ForcedOscillatorController()
    val coupled = CoupledOscillatorController()
    val wave = WaveController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          controller = shm,
          dampedController = damped,
          forcedController = forced,
          coupledController = coupled,
          waveController = wave,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // 1. SHM remains default mode inside Oscillations.
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("wave_mode_content").assertDoesNotExist()
    assertTrue(shm.uiState.value.isFrameLoopActive)
    assertFalse(wave.uiState.value.isFrameLoopActive)

    // 2. All 5 selector tabs are displayed.
    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_mode_damped_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_mode_forced_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_mode_coupled_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_mode_wave_tab").assertIsDisplayed()

    // 3. Switch to String Waves.
    composeTestRule.onNodeWithTag("oscillations_mode_wave_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("wave_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("wave_string_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("wave_probe_graph").assertIsDisplayed()
    assertFalse(shm.uiState.value.isFrameLoopActive)
    assertFalse(damped.uiState.value.isFrameLoopActive)
    assertFalse(forced.uiState.value.isFrameLoopActive)
    assertFalse(coupled.uiState.value.isFrameLoopActive)
    assertTrue("Wave frame loop must start when selected", wave.uiState.value.isFrameLoopActive)

    // 4. Switch to Coupled -> wave loop stops, Coupled renders cleanly.
    composeTestRule.onNodeWithTag("oscillations_mode_coupled_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("coupled_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("wave_mode_content").assertDoesNotExist()
    assertFalse("Wave loop must stop when switching to Coupled", wave.uiState.value.isFrameLoopActive)
    assertTrue(coupled.uiState.value.isFrameLoopActive)

    // 5. Verify Forced, Damped, and SHM still render cleanly.
    composeTestRule.onNodeWithTag("oscillations_mode_forced_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("forced_mode_content").assertIsDisplayed()
    assertTrue(forced.uiState.value.isFrameLoopActive)
    assertFalse(coupled.uiState.value.isFrameLoopActive)
    assertFalse(wave.uiState.value.isFrameLoopActive)

    composeTestRule.onNodeWithTag("oscillations_mode_damped_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("damped_mode_content").assertIsDisplayed()
    assertTrue(damped.uiState.value.isFrameLoopActive)
    assertFalse(forced.uiState.value.isFrameLoopActive)

    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
    assertTrue(shm.uiState.value.isFrameLoopActive)
    assertFalse(damped.uiState.value.isFrameLoopActive)
  }

  @Test
  fun test02_gaussianPulseAndStandingModeInitialProfilesMatchStage6L() {
    val controller = WaveController()
    val params = controller.engine.parameters

    // Default Gaussian pulse matches Stage 6L factory exactly.
    val expectedGauss = WaveInitialState.localizedGaussianPulse(
      parameters = params,
      centerMeters = params.lengthMeters * WaveControlRanges.DEFAULT_CENTER_FRACTION,
      widthMeters = WaveControlRanges.DEFAULT_PULSE_WIDTH_M,
      amplitudeMeters = WaveControlRanges.DEFAULT_AMPLITUDE_M,
    )
    assertArrayEquals(expectedGauss.displacementCopy(), controller.engine.displacementCopy(), 0.0)
    assertEquals(0.0, controller.engine.displacementAt(0), 0.0)
    assertEquals(0.0, controller.engine.displacementAt(params.segmentCount), 0.0)
    assertNull(controller.uiState.value.standingModeInfo)

    // Standing-wave mode initialization uses exact discrete sine mode and theoretical ω_p / f_p / T_p.
    assertTrue(
      controller.applyParameters(
        nextProfileType = WaveProfileType.STANDING_MODE,
        amplitudeM = 0.06,
        nextModeNumber = 3,
      ),
    )
    val expectedMode = WaveInitialState.discreteSineMode(params, modeNumber = 3, amplitudeMeters = 0.06)
    assertArrayEquals(expectedMode.displacementCopy(), controller.engine.displacementCopy(), 0.0)
    val modeInfo = controller.uiState.value.standingModeInfo
    assertNotNull(modeInfo)
    val expectedOmega = params.discreteModeAngularFrequency(3)
    assertEquals(3, modeInfo!!.modeNumber)
    assertEquals(expectedOmega, modeInfo.omegaRadS, 1e-14)
    assertEquals(expectedOmega / (2.0 * PI), modeInfo.frequencyHz, 1e-14)
    assertEquals((2.0 * PI) / expectedOmega, modeInfo.periodSeconds, 1e-14)
    assertEquals(0.0, controller.engine.displacementAt(0), 0.0)
    assertEquals(0.0, controller.engine.displacementAt(params.segmentCount), 0.0)
  }

  @Test
  fun test03_validParametersGridLimitsAndInvalidRejection() {
    val controller = WaveController()

    // Valid physical parameter update rebuilds engine & clears time/history.
    assertTrue(
      controller.applyParameters(
        lengthMeters = 4.0,
        tensionNewtons = 80.0,
        linearDensityKgPerM = 0.2,
        gridPointCount = 201,
      ),
    )
    assertEquals(4.0, controller.engine.parameters.lengthMeters, 0.0)
    assertEquals(80.0, controller.engine.parameters.tensionNewtons, 0.0)
    assertEquals(0.2, controller.engine.parameters.linearDensityKgPerM, 0.0)
    assertEquals(201, controller.engine.gridPointCount)
    assertEquals(20.0, controller.engine.waveSpeed, 1e-12)
    assertEquals(0.02, controller.engine.dx, 1e-15)
    assertEquals(0.0, controller.engine.simulationTime, 0.0)
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)
    assertNull(controller.uiState.value.errorMessage)

    // Grid bounds honored strictly from Stage 6L.
    assertTrue(controller.applyParameters(gridPointCount = MIN_GRID_POINTS, nextProfileType = WaveProfileType.STANDING_MODE, nextModeNumber = 1))
    assertEquals(MIN_GRID_POINTS, controller.engine.gridPointCount)
    assertTrue(controller.applyParameters(gridPointCount = MAX_GRID_POINTS))
    assertEquals(MAX_GRID_POINTS, controller.engine.gridPointCount)

    // Invalid grid sizes and invalid physical parameters rejected without mutating active engine.
    assertFalse(controller.applyParameters(gridPointCount = MIN_GRID_POINTS - 1))
    assertFalse(controller.applyParameters(gridPointCount = MAX_GRID_POINTS + 1))
    assertFalse(controller.applyParameters(lengthMeters = 0.0))
    assertFalse(controller.applyParameters(tensionNewtons = -10.0))
    assertFalse(controller.applyParameters(linearDensityKgPerM = Double.NaN))
    assertFalse(controller.applyParameters(amplitudeM = Double.POSITIVE_INFINITY))
    assertFalse(controller.applyParameters(nextProfileType = WaveProfileType.STANDING_MODE, nextModeNumber = 0))
    assertFalse(controller.applyParameters(gridPointCount = 5, nextProfileType = WaveProfileType.STANDING_MODE, nextModeNumber = 4))
    assertNotNull(controller.uiState.value.errorMessage)
    assertEquals(MAX_GRID_POINTS, controller.engine.gridPointCount)
    assertEquals(4.0, controller.engine.parameters.lengthMeters, 0.0)
  }

  @Test
  fun test04_pauseResumeResetAndFixedEndpointsDuringPropagation() {
    val controller = WaveController()
    val initU = controller.engine.displacementCopy()
    val initV = controller.engine.velocityCopy()

    controller.start()
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)

    val frameNanos = 16_666_667L
    var tNanos = 1_000_000_000L
    controller.onAnimationFrame(tNanos) // primes clock
    var calls = 0
    repeat(30) {
      tNanos += frameNanos
      calls += controller.onAnimationFrame(tNanos)
      assertEquals(0.0, controller.engine.displacementAt(0), 0.0)
      assertEquals(0.0, controller.engine.displacementAt(controller.engine.gridPointCount - 1), 0.0)
      assertEquals(0.0, controller.engine.velocityAt(0), 0.0)
      assertEquals(0.0, controller.engine.velocityAt(controller.engine.gridPointCount - 1), 0.0)
    }
    assertTrue(calls > 0)
    assertTrue(controller.engine.simulationTime > 0.2)

    // Pause prevents advancement completely.
    controller.pause()
    assertEquals(ShmPlaybackState.PAUSED, controller.uiState.value.playbackState)
    val pausedSnap = controller.engine.snapshot()
    repeat(40) {
      tNanos += frameNanos
      assertEquals(0, controller.onAnimationFrame(tNanos))
    }
    assertEquals(pausedSnap, controller.engine.snapshot())

    // Resume continues cleanly from exact paused field.
    controller.resume()
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)
    tNanos += frameNanos
    assertEquals(0, controller.onAnimationFrame(tNanos)) // re-primes frame clock
    tNanos += frameNanos
    assertTrue(controller.onAnimationFrame(tNanos) > 0)
    assertTrue(controller.engine.simulationTime > pausedSnap.timeSeconds)

    // Reset restores selected initial profile and clears probe history.
    controller.reset()
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)
    assertEquals(0.0, controller.engine.simulationTime, 0.0)
    assertEquals(0L, controller.engine.stepCount)
    assertArrayEquals(initU, controller.engine.displacementCopy(), 0.0)
    assertArrayEquals(initV, controller.engine.velocityCopy(), 0.0)
    assertEquals(1, controller.probeBuffer.size)
    assertEquals(0.0, controller.probeBuffer.timeAt(0), 0.0)
  }

  @Test
  fun test05_renderBufferMatchesActualEngineSamplesAndVisualGainPreservesPhysics() {
    val controller = WaveController()
    controller.start()
    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    repeat(20) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
    }

    val expectedU = controller.engine.displacementCopy()
    val copiedInto = DoubleArray(controller.engine.gridPointCount)
    controller.copyCurrentDisplacementsInto(copiedInto)
    assertArrayEquals(expectedU, copiedInto, 0.0)
    assertArrayEquals(expectedU, controller.renderDisplacementBuffer, 0.0)

    // Visual amplification must NOT alter physical displacement, energy, or simulation time.
    val energyBefore = controller.engine.energy()
    val timeBefore = controller.engine.simulationTime
    controller.setVisualGain(35.0)
    assertEquals(35.0, controller.uiState.value.visualGain, 0.0)
    assertArrayEquals(expectedU, controller.engine.displacementCopy(), 0.0)
    assertEquals(energyBefore, controller.engine.energy())
    assertEquals(timeBefore, controller.engine.simulationTime, 0.0)

    controller.setAutoVisualScale(true)
    assertTrue(controller.uiState.value.autoVisualScale)
    assertArrayEquals(expectedU, controller.engine.displacementCopy(), 0.0)
    assertEquals(energyBefore, controller.engine.energy())
    assertEquals(timeBefore, controller.engine.simulationTime, 0.0)
  }

  @Test
  fun test06_probeMeasurementsTrackSelectedNodeAndHistoryRemainsBounded() {
    val capacity = 80
    val controller = WaveController(probeCapacity = capacity)
    val midNode = controller.engine.gridPointCount / 2
    controller.setProbeIndex(midNode)
    assertEquals(midNode, controller.uiState.value.probeIndex)
    assertEquals(controller.engine.parameters.positionAt(midNode), controller.uiState.value.probePositionMeters, 1e-15)
    assertEquals(controller.engine.displacementAt(midNode), controller.uiState.value.probeDisplacementMeters, 0.0)

    controller.start()
    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    repeat(600) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
      assertTrue(
        "Probe buffer exceeded capacity: ${controller.probeBuffer.size} > $capacity",
        controller.probeBuffer.size <= capacity,
      )
    }
    controller.publishTelemetryNow()

    assertEquals(capacity, controller.probeBuffer.size)
    assertTrue(controller.probeBuffer.oldestTime > 0.0)
    assertEquals(controller.engine.displacementAt(midNode), controller.uiState.value.probeDisplacementMeters, 0.0)

    var prevT = -1.0
    for (i in 0 until controller.probeBuffer.size) {
      val t = controller.probeBuffer.timeAt(i)
      val y = controller.probeBuffer.displacementAt(i)
      assertTrue(t.isFinite() && y.isFinite())
      assertTrue("Probe timestamps must increase strictly monotonically", t > prevT)
      prevT = t
    }
  }

  @Test
  fun test07_cflSubstepRejectionHandledSafelyWithoutCorruptingState() {
    val controller = WaveController()
    controller.start()
    assertTrue(controller.stepExplicit(0.01))
    val beforeSnap = controller.engine.snapshot()

    // Request a timestep far beyond the Stage 6L 256-substep CFL cap.
    val excessiveDt = controller.engine.parameters.maxStableSubstepDt * (MAX_INTERNAL_SUBSTEPS + 5.0)
    assertFalse(controller.stepExplicit(excessiveDt))

    assertEquals(ShmPlaybackState.PAUSED, controller.uiState.value.playbackState)
    assertNotNull(controller.uiState.value.numericalWarning)
    assertEquals(beforeSnap, controller.engine.snapshot())
    assertTrue(abs(controller.engine.displacementAt(controller.engine.gridPointCount / 2)) > 0.0)
  }

  @Test
  fun test08_screenDisposalStopsActiveLoopAndPlaybackButtonsOperate() {
    val showScreen = mutableStateOf(true)
    val controller = WaveController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (showScreen.value) {
          OscillationsScreen(
            waveController = controller,
            initialMode = OscillationsMode.STRING_WAVES,
          )
        }
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    assertTrue(controller.uiState.value.isFrameLoopActive)
    composeTestRule.onNodeWithText("READY").assertIsDisplayed()

    composeTestRule.onNodeWithTag("shm_primary_playback_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("RUNNING").assertIsDisplayed()

    composeTestRule.onNodeWithTag("shm_primary_playback_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("PAUSED").assertIsDisplayed()

    composeTestRule.onNodeWithTag("shm_reset_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("READY").assertIsDisplayed()

    showScreen.value = false
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse("Wave frame loop must stop on screen disposal", controller.uiState.value.isFrameLoopActive)
  }
}
