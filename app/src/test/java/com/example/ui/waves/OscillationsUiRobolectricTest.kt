package com.example.ui.waves

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.example.FieldLabRoot
import com.example.physics.waves.OscillatorIntegratorType
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class OscillationsUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun test01_electromagnetismIsDefaultAndModuleSwitchingRestoresExistingScreen() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot()
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Home Dashboard is active by default on launch.
    composeTestRule.onNodeWithTag("home_dashboard_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_card_electromagnetism").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_screen").assertDoesNotExist()

    // Open Electromagnetism from Home Dashboard.
    composeTestRule.onNodeWithTag("home_card_electromagnetism").performSemanticsAction(SemanticsActions.OnClick)
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("electromagnetism_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("preset_cyclotron_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_screen").assertDoesNotExist()

    // Return Home and open Oscillations module.
    composeTestRule.onNodeWithTag("app_shell_home_button").performSemanticsAction(SemanticsActions.OnClick)
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("home_card_oscillations").performSemanticsAction(SemanticsActions.OnClick)
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("oscillations_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("shm_oscillator_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("shm_displacement_graph").assertIsDisplayed()
    composeTestRule.onNodeWithTag("electromagnetism_screen").assertDoesNotExist()

    // Return Home and reopen Electromagnetism module to confirm existing controls are restored.
    composeTestRule.onNodeWithTag("app_shell_home_button").performSemanticsAction(SemanticsActions.OnClick)
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("home_card_electromagnetism").performSemanticsAction(SemanticsActions.OnClick)
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("electromagnetism_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("preset_cyclotron_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("oscillations_screen").assertDoesNotExist()
  }

  @Test
  fun test02_shmControllerInitializesValidatedParametersAndSwitchesIntegrator() {
    val controller = ShmController()

    assertEquals(ShmControlRanges.DEFAULT_MASS_KG, controller.engine.parameters.mass, 0.0)
    assertEquals(ShmControlRanges.DEFAULT_SPRING_N_PER_M, controller.engine.parameters.springConstant, 0.0)
    assertEquals(ShmControlRanges.DEFAULT_DISPLACEMENT_M, controller.engine.parameters.initialDisplacement, 0.0)
    assertEquals(ShmControlRanges.DEFAULT_VELOCITY_M_PER_S, controller.engine.parameters.initialVelocity, 0.0)
    assertEquals(OscillatorIntegratorType.VELOCITY_VERLET, controller.engine.integratorType)
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)
    assertEquals(4.0, controller.engine.omega0, 1e-15)
    assertEquals(2.0 / PI, controller.engine.frequencyHz, 1e-15)
    assertEquals(PI / 2.0, controller.engine.periodSeconds, 1e-15)

    // Switch integrator to RK4 and confirm it persists across valid parameter updates.
    controller.setIntegrator(OscillatorIntegratorType.RK4)
    assertEquals(OscillatorIntegratorType.RK4, controller.engine.integratorType)

    assertTrue(
      controller.applyParameters(
        massKg = 2.0,
        springConstantNPerM = 50.0,
        initialDisplacementM = -1.2,
        initialVelocityMPerS = 0.5,
      ),
    )
    assertEquals(2.0, controller.engine.parameters.mass, 0.0)
    assertEquals(50.0, controller.engine.parameters.springConstant, 0.0)
    assertEquals(-1.2, controller.engine.parameters.initialDisplacement, 0.0)
    assertEquals(0.5, controller.engine.parameters.initialVelocity, 0.0)
    assertEquals(5.0, controller.engine.omega0, 1e-15)
    assertEquals(OscillatorIntegratorType.RK4, controller.engine.integratorType)
    assertEquals(0.0, controller.engine.simulationTime, 0.0)
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)

    // Invalid parameters must be rejected without corrupting the active engine.
    assertFalse(controller.applyParameters(massKg = 0.0))
    assertFalse(controller.applyParameters(springConstantNPerM = -5.0))
    assertFalse(controller.applyParameters(initialDisplacementM = Double.NaN))
    assertEquals(2.0, controller.engine.parameters.mass, 0.0)
    assertEquals(50.0, controller.engine.parameters.springConstant, 0.0)
    assertTrue(controller.uiState.value.errorMessage != null)
  }

  @Test
  fun test03_pausePreventsAdvancementAndResumeContinuesSimulation() {
    val controller = ShmController()
    controller.start()
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)

    val frameStepNanos = 16_666_667L
    var nanos = 1_000_000_000L
    controller.onAnimationFrame(nanos) // primes clock
    var totalSteps = 0
    repeat(30) {
      nanos += frameStepNanos
      totalSteps += controller.onAnimationFrame(nanos)
    }
    assertTrue("Expected engine to advance while RUNNING", totalSteps > 0)
    assertTrue(controller.engine.simulationTime > 0.0)

    controller.pause()
    assertEquals(ShmPlaybackState.PAUSED, controller.uiState.value.playbackState)
    val pausedTime = controller.engine.simulationTime
    val pausedX = controller.engine.displacement
    val pausedV = controller.engine.velocity
    val pausedStepCount = controller.engine.stepCount

    // Advance many frames while PAUSED: zero steps must occur.
    repeat(60) {
      nanos += frameStepNanos
      assertEquals(0, controller.onAnimationFrame(nanos))
    }
    assertEquals(pausedTime, controller.engine.simulationTime, 0.0)
    assertEquals(pausedX, controller.engine.displacement, 0.0)
    assertEquals(pausedV, controller.engine.velocity, 0.0)
    assertEquals(pausedStepCount, controller.engine.stepCount)

    // Resume advances cleanly from the paused state without teleporting time.
    controller.resume()
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)
    nanos += frameStepNanos
    assertEquals(0, controller.onAnimationFrame(nanos)) // re-primes frame clock after resume
    nanos += frameStepNanos
    assertTrue(controller.onAnimationFrame(nanos) > 0)
    assertTrue(controller.engine.simulationTime > pausedTime)
    assertTrue(controller.engine.simulationTime - pausedTime < 0.05)
  }

  @Test
  fun test04_resetRestoresInitialConditionsAndClearsGraphHistory() {
    val controller = ShmController()
    controller.start()

    var nanos = 0L
    controller.onAnimationFrame(nanos)
    repeat(45) {
      nanos += 16_666_667L
      controller.onAnimationFrame(nanos)
    }
    assertTrue(controller.engine.simulationTime > 0.5)
    assertTrue(controller.sampleBuffer.size > 10)

    controller.reset()
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)
    assertEquals(0.0, controller.engine.simulationTime, 0.0)
    assertEquals(0L, controller.engine.stepCount)
    assertEquals(ShmControlRanges.DEFAULT_DISPLACEMENT_M, controller.engine.displacement, 0.0)
    assertEquals(ShmControlRanges.DEFAULT_VELOCITY_M_PER_S, controller.engine.velocity, 0.0)
    assertEquals(1, controller.sampleBuffer.size)
    assertEquals(0.0, controller.sampleBuffer.timeAt(0), 0.0)
    assertEquals(ShmControlRanges.DEFAULT_DISPLACEMENT_M, controller.sampleBuffer.displacementAt(0), 0.0)
  }

  @Test
  fun test05_graphSampleHistoryRemainsStrictlyBoundedInMemory() {
    val capacity = 120
    val controller = ShmController(sampleCapacity = capacity)
    controller.start()

    var nanos = 0L
    controller.onAnimationFrame(nanos)
    // Simulate 1000 frames (~16.7 seconds), well beyond the 120-sample ring capacity.
    repeat(1000) {
      nanos += 16_666_667L
      controller.onAnimationFrame(nanos)
      assertTrue(
        "Sample buffer exceeded capacity: ${controller.sampleBuffer.size} > $capacity",
        controller.sampleBuffer.size <= capacity,
      )
    }

    assertEquals(capacity, controller.sampleBuffer.size)
    assertTrue("Oldest sample should have scrolled past t=0", controller.sampleBuffer.oldestTime > 5.0)
    assertTrue("Latest sample should match engine time", controller.sampleBuffer.latestTime <= controller.engine.simulationTime + 1e-12)

    // Verify strictly monotonic finite timestamps.
    var prevT = -1.0
    for (i in 0 until controller.sampleBuffer.size) {
      val t = controller.sampleBuffer.timeAt(i)
      val x = controller.sampleBuffer.displacementAt(i)
      assertTrue(t.isFinite() && x.isFinite())
      assertTrue("Sample times must increase monotonically", t > prevT)
      prevT = t
    }
  }

  @Test
  fun test06_screenDisposalStopsActiveSimulationLoopAndPlaybackControlsWork() {
    val showScreen = mutableStateOf(true)
    val controller = ShmController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (showScreen.value) {
          OscillationsScreen(controller = controller)
        }
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    assertTrue("Frame loop should be active while screen is mounted", controller.uiState.value.isFrameLoopActive)
    composeTestRule.onNodeWithTag("shm_playback_state_badge").assertIsDisplayed()
    composeTestRule.onNodeWithText("READY").assertIsDisplayed()

    // Start via UI button
    composeTestRule.onNodeWithTag("shm_primary_playback_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("RUNNING").assertIsDisplayed()

    // Pause via UI button
    composeTestRule.onNodeWithTag("shm_primary_playback_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("PAUSED").assertIsDisplayed()

    // Reset via UI button
    composeTestRule.onNodeWithTag("shm_reset_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("READY").assertIsDisplayed()

    // Dispose OscillationsScreen and verify loop is stopped cleanly.
    showScreen.value = false
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse("Frame loop must stop on screen disposal", controller.uiState.value.isFrameLoopActive)
  }
}
