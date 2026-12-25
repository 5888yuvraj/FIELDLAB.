package com.example.ui.waves

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.physics.waves.DampingRegime
import com.example.ui.theme.FieldLabTheme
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
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class DampedOscillatorUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun test01_shmDefaultModeAndSwitchingToDampedAndBack() {
    val shm = ShmController()
    val damped = DampedOscillatorController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(controller = shm, dampedController = damped)
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // SHM is the default mode inside Oscillations.
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("shm_oscillator_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("damped_mode_content").assertDoesNotExist()
    assertTrue(shm.uiState.value.isFrameLoopActive)
    assertFalse(damped.uiState.value.isFrameLoopActive)

    // Switch to Damped Oscillation mode.
    composeTestRule.onNodeWithTag("oscillations_mode_damped_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("damped_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("damped_oscillator_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("damped_displacement_graph").assertIsDisplayed()
    composeTestRule.onNodeWithTag("shm_mode_content").assertDoesNotExist()
    assertFalse("Inactive SHM loop must stop on mode switch", shm.uiState.value.isFrameLoopActive)
    assertTrue("Active damped loop must start", damped.uiState.value.isFrameLoopActive)

    // Switch back to SHM mode.
    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("damped_mode_content").assertDoesNotExist()
    assertTrue("SHM loop should restart on return", shm.uiState.value.isFrameLoopActive)
    assertFalse("Inactive damped loop must stop on return to SHM", damped.uiState.value.isFrameLoopActive)
  }

  @Test
  fun test02_validParametersInitializeEngineAndInvalidInputsAreRejectedSafely() {
    val controller = DampedOscillatorController()

    assertEquals(DampedControlRanges.DEFAULT_MASS_KG, controller.engine.parameters.mass, 0.0)
    assertEquals(DampedControlRanges.DEFAULT_SPRING_N_PER_M, controller.engine.parameters.springConstant, 0.0)
    assertEquals(DampedControlRanges.DEFAULT_DAMPING_N_S_PER_M, controller.engine.parameters.dampingCoefficient, 0.0)
    assertEquals(DampedControlRanges.DEFAULT_DISPLACEMENT_M, controller.engine.parameters.initialDisplacement, 0.0)
    assertEquals(DampedControlRanges.DEFAULT_VELOCITY_M_PER_S, controller.engine.parameters.initialVelocity, 0.0)
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)
    assertEquals(DampingRegime.UNDERDAMPED, controller.uiState.value.snapshot.regime)

    assertTrue(
      controller.applyParameters(
        massKg = 2.0,
        springConstantNPerM = 18.0,
        dampingCoefficient = 12.0,
        initialDisplacementM = -0.75,
        initialVelocityMPerS = 1.2,
      ),
    )
    assertEquals(2.0, controller.engine.parameters.mass, 0.0)
    assertEquals(18.0, controller.engine.parameters.springConstant, 0.0)
    assertEquals(12.0, controller.engine.parameters.dampingCoefficient, 0.0)
    assertEquals(3.0, controller.engine.omega0, 1e-15)
    assertEquals(DampingRegime.CRITICALLY_DAMPED, controller.engine.regime)
    assertNull(controller.uiState.value.dampedPeriodSeconds)
    assertNull(controller.uiState.value.errorMessage)

    // Invalid parameters must be rejected without mutating the active engine.
    assertFalse(controller.applyParameters(massKg = 0.0))
    assertFalse(controller.applyParameters(springConstantNPerM = 0.0))
    assertFalse(controller.applyParameters(dampingCoefficient = -1.0))
    assertFalse(controller.applyParameters(initialDisplacementM = Double.NaN))
    assertFalse(controller.applyParameters(initialVelocityMPerS = Double.POSITIVE_INFINITY))
    assertEquals(2.0, controller.engine.parameters.mass, 0.0)
    assertEquals(18.0, controller.engine.parameters.springConstant, 0.0)
    assertEquals(12.0, controller.engine.parameters.dampingCoefficient, 0.0)
    assertNotNull(controller.uiState.value.errorMessage)
  }

  @Test
  fun test03_underdampedCriticalAndOverdampedRegimesAndPeriodDisplay() {
    val controller = DampedOscillatorController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          dampedController = controller,
          initialMode = OscillationsMode.DAMPED,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Underdamped (m = 1, k = 16, b = 1.5 -> ζ = 0.1875)
    assertEquals(DampingRegime.UNDERDAMPED, controller.uiState.value.snapshot.regime)
    val expectedOmegaD = 4.0 * sqrt(1.0 - 0.1875 * 0.1875)
    val expectedPeriodD = (2.0 * PI) / expectedOmegaD
    assertEquals(expectedOmegaD, controller.uiState.value.snapshot.dampedAngularFrequency, 1e-14)
    assertEquals(expectedPeriodD, controller.uiState.value.dampedPeriodSeconds!!, 1e-14)
    composeTestRule.onNodeWithTag("damped_regime_label", useUnmergedTree = true).assertTextEquals("Underdamped")

    // Critically damped (m = 1, k = 16, b = 8.0 -> ζ = 1.0, no finite damped period)
    assertTrue(controller.applyParameters(massKg = 1.0, springConstantNPerM = 16.0, dampingCoefficient = 8.0))
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(DampingRegime.CRITICALLY_DAMPED, controller.uiState.value.snapshot.regime)
    assertEquals(0.0, controller.uiState.value.snapshot.dampedAngularFrequency, 0.0)
    assertNull(controller.uiState.value.dampedPeriodSeconds)
    composeTestRule.onNodeWithTag("damped_regime_label", useUnmergedTree = true).assertTextEquals("Critically Damped")
    composeTestRule.onNodeWithTag("damped_period_value", useUnmergedTree = true).assertTextEquals("—")
    composeTestRule.onNodeWithTag("damped_omega_d_value", useUnmergedTree = true).assertTextEquals("—")

    // Overdamped (m = 1, k = 16, b = 16.0 -> ζ = 2.0, no finite damped period)
    assertTrue(controller.applyParameters(massKg = 1.0, springConstantNPerM = 16.0, dampingCoefficient = 16.0))
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(DampingRegime.OVERDAMPED, controller.uiState.value.snapshot.regime)
    assertEquals(0.0, controller.uiState.value.snapshot.dampedAngularFrequency, 0.0)
    assertNull(controller.uiState.value.dampedPeriodSeconds)
    composeTestRule.onNodeWithTag("damped_regime_label", useUnmergedTree = true).assertTextEquals("Overdamped")
    composeTestRule.onNodeWithTag("damped_period_value", useUnmergedTree = true).assertTextEquals("—")
    composeTestRule.onNodeWithTag("damped_omega_d_value", useUnmergedTree = true).assertTextEquals("—")
  }

  @Test
  fun test04_pauseStopsAdvancementResumeContinuesAndResetRestoresInitialState() {
    val controller = DampedOscillatorController()
    controller.start()
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)

    val frameNanos = 16_666_667L
    var tNanos = 1_000_000_000L
    controller.onAnimationFrame(tNanos) // primes clock
    var steps = 0
    repeat(30) {
      tNanos += frameNanos
      steps += controller.onAnimationFrame(tNanos)
    }
    assertTrue(steps > 0)
    assertTrue(controller.engine.simulationTime > 0.0)
    assertTrue("Dissipated energy should grow during damped motion", controller.engine.dissipatedEnergy > 0.0)

    // Pause freezes simulation state completely.
    controller.pause()
    assertEquals(ShmPlaybackState.PAUSED, controller.uiState.value.playbackState)
    val pausedSnap = controller.engine.snapshot()
    repeat(60) {
      tNanos += frameNanos
      assertEquals(0, controller.onAnimationFrame(tNanos))
    }
    assertEquals(pausedSnap, controller.engine.snapshot())

    // Resume continues smoothly without jumping elapsed time.
    controller.resume()
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)
    tNanos += frameNanos
    assertEquals(0, controller.onAnimationFrame(tNanos)) // re-primes frame clock
    tNanos += frameNanos
    assertTrue(controller.onAnimationFrame(tNanos) > 0)
    assertTrue(controller.engine.simulationTime > pausedSnap.timeSeconds)
    assertTrue(controller.engine.simulationTime - pausedSnap.timeSeconds < 0.05)

    // Reset restores initial conditions, zero dissipated energy, and single initial graph sample.
    controller.reset()
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)
    assertEquals(0.0, controller.engine.simulationTime, 0.0)
    assertEquals(0L, controller.engine.stepCount)
    assertEquals(0.0, controller.engine.dissipatedEnergy, 0.0)
    assertEquals(DampedControlRanges.DEFAULT_DISPLACEMENT_M, controller.engine.displacement, 0.0)
    assertEquals(DampedControlRanges.DEFAULT_VELOCITY_M_PER_S, controller.engine.velocity, 0.0)
    assertEquals(1, controller.sampleBuffer.size)
    assertEquals(0.0, controller.sampleBuffer.timeAt(0), 0.0)
  }

  @Test
  fun test05_graphSampleHistoryRemainsStrictlyBounded() {
    val capacity = 100
    val controller = DampedOscillatorController(sampleCapacity = capacity)
    controller.start()

    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    repeat(900) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
      assertTrue(
        "Sample buffer exceeded capacity: ${controller.sampleBuffer.size} > $capacity",
        controller.sampleBuffer.size <= capacity,
      )
    }

    assertEquals(capacity, controller.sampleBuffer.size)
    assertTrue("Oldest sample should have scrolled past t = 0", controller.sampleBuffer.oldestTime > 5.0)
    var prevT = -1.0
    for (i in 0 until controller.sampleBuffer.size) {
      val t = controller.sampleBuffer.timeAt(i)
      val x = controller.sampleBuffer.displacementAt(i)
      assertTrue(t.isFinite() && x.isFinite())
      assertTrue("Sample timestamps must increase monotonically", t > prevT)
      prevT = t
    }
  }

  @Test
  fun test06_screenDisposalStopsActiveLoopAndPlaybackButtonsOperate() {
    val showScreen = mutableStateOf(true)
    val controller = DampedOscillatorController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (showScreen.value) {
          OscillationsScreen(
            dampedController = controller,
            initialMode = OscillationsMode.DAMPED,
          )
        }
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    assertTrue(controller.uiState.value.isFrameLoopActive)
    composeTestRule.onNodeWithText("READY").assertIsDisplayed()

    // Start -> Pause -> Reset via UI controls
    composeTestRule.onNodeWithTag("shm_primary_playback_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("RUNNING").assertIsDisplayed()

    composeTestRule.onNodeWithTag("shm_primary_playback_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("PAUSED").assertIsDisplayed()

    composeTestRule.onNodeWithTag("shm_reset_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("READY").assertIsDisplayed()

    // Disposal must stop the active loop cleanly.
    showScreen.value = false
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse("Damped frame loop must stop on disposal", controller.uiState.value.isFrameLoopActive)
  }
}
