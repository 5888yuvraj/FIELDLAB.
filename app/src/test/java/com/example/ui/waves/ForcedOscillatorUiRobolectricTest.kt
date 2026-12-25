package com.example.ui.waves

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.physics.waves.DampedOscillatorEngine
import com.example.physics.waves.DampedOscillatorParameters
import com.example.physics.waves.ShmParameters
import com.example.physics.waves.SteadyStateResponse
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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class ForcedOscillatorUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun test01_shmRemainsDefaultAndAllThreeModesSwitchCleanly() {
    val shm = ShmController()
    val damped = DampedOscillatorController()
    val forced = ForcedOscillatorController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          controller = shm,
          dampedController = damped,
          forcedController = forced,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // 1. SHM remains the default mode.
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("damped_mode_content").assertDoesNotExist()
    composeTestRule.onNodeWithTag("forced_mode_content").assertDoesNotExist()
    assertTrue(shm.uiState.value.isFrameLoopActive)
    assertFalse(damped.uiState.value.isFrameLoopActive)
    assertFalse(forced.uiState.value.isFrameLoopActive)

    // 2. Select Forced Oscillation mode.
    composeTestRule.onNodeWithTag("oscillations_mode_forced_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("forced_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("forced_oscillator_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("forced_displacement_graph").assertIsDisplayed()
    composeTestRule.onNodeWithTag("shm_mode_content").assertDoesNotExist()
    composeTestRule.onNodeWithTag("damped_mode_content").assertDoesNotExist()
    assertFalse("SHM loop must stop when switching to Forced", shm.uiState.value.isFrameLoopActive)
    assertFalse("Damped loop must remain stopped", damped.uiState.value.isFrameLoopActive)
    assertTrue("Forced loop must start", forced.uiState.value.isFrameLoopActive)

    // 3. Switch to Damped Oscillation mode.
    composeTestRule.onNodeWithTag("oscillations_mode_damped_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("damped_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("forced_mode_content").assertDoesNotExist()
    assertFalse(shm.uiState.value.isFrameLoopActive)
    assertTrue(damped.uiState.value.isFrameLoopActive)
    assertFalse("Forced loop must stop when switching to Damped", forced.uiState.value.isFrameLoopActive)

    // Return to SHM mode.
    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
    assertTrue(shm.uiState.value.isFrameLoopActive)
    assertFalse(damped.uiState.value.isFrameLoopActive)
    assertFalse(forced.uiState.value.isFrameLoopActive)
  }

  @Test
  fun test02_parameterControlsInitializeEngineAndRejectInvalidInputsSafely() {
    val controller = ForcedOscillatorController()

    assertEquals(ForcedControlRanges.DEFAULT_MASS_KG, controller.engine.parameters.dampedParameters.mass, 0.0)
    assertEquals(ForcedControlRanges.DEFAULT_SPRING_N_PER_M, controller.engine.parameters.dampedParameters.springConstant, 0.0)
    assertEquals(ForcedControlRanges.DEFAULT_DAMPING_N_S_PER_M, controller.engine.parameters.dampedParameters.dampingCoefficient, 0.0)
    assertEquals(ForcedControlRanges.DEFAULT_FORCE_AMPLITUDE_N, controller.engine.parameters.drivingForce.amplitude, 0.0)
    assertEquals(ForcedControlRanges.DEFAULT_DRIVE_OMEGA_RAD_S, controller.engine.parameters.drivingForce.angularFrequency, 0.0)
    assertEquals(ForcedControlRanges.DEFAULT_DRIVE_PHASE_RAD, controller.engine.parameters.drivingForce.phaseRadians, 0.0)
    assertEquals(ForcedControlRanges.DEFAULT_DISPLACEMENT_M, controller.engine.parameters.dampedParameters.initialDisplacement, 0.0)
    assertEquals(ForcedControlRanges.DEFAULT_VELOCITY_M_PER_S, controller.engine.parameters.dampedParameters.initialVelocity, 0.0)
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)

    // Valid parameter update resets and recreates engine consistently (including zero driving frequency).
    assertTrue(
      controller.applyParameters(
        massKg = 2.0,
        springConstantNPerM = 32.0,
        dampingCoefficient = 4.0,
        forceAmplitudeN = 10.0,
        drivingAngularFrequencyRadS = 2.0,
        drivingPhaseRad = PI / 4.0,
        initialDisplacementM = -0.5,
        initialVelocityMPerS = 0.8,
      ),
    )
    assertEquals(2.0, controller.engine.parameters.dampedParameters.mass, 0.0)
    assertEquals(32.0, controller.engine.parameters.dampedParameters.springConstant, 0.0)
    assertEquals(4.0, controller.engine.parameters.dampedParameters.dampingCoefficient, 0.0)
    assertEquals(10.0, controller.engine.parameters.drivingForce.amplitude, 0.0)
    assertEquals(2.0, controller.engine.parameters.drivingForce.angularFrequency, 0.0)
    assertEquals(PI / 4.0, controller.engine.parameters.drivingForce.phaseRadians, 0.0)
    assertEquals(0.0, controller.engine.simulationTime, 0.0)
    assertNull(controller.uiState.value.errorMessage)

    // Zero driving frequency is valid (static load).
    assertTrue(controller.applyParameters(drivingAngularFrequencyRadS = 0.0, drivingPhaseRad = 0.0))
    val staticResp = controller.engine.steadyStateResponse as SteadyStateResponse.Bounded
    assertEquals(10.0 / 32.0, staticResp.amplitude, 1e-15)

    // Invalid inputs must be rejected without mutating the active engine.
    assertFalse(controller.applyParameters(massKg = 0.0))
    assertFalse(controller.applyParameters(springConstantNPerM = 0.0))
    assertFalse(controller.applyParameters(dampingCoefficient = -0.5))
    assertFalse(controller.applyParameters(forceAmplitudeN = -1.0))
    assertFalse(controller.applyParameters(drivingAngularFrequencyRadS = -2.0))
    assertFalse(controller.applyParameters(drivingPhaseRad = Double.NaN))
    assertFalse(controller.applyParameters(initialDisplacementM = Double.POSITIVE_INFINITY))
    assertFalse(controller.applyParameters(initialVelocityMPerS = Double.NaN))
    assertEquals(2.0, controller.engine.parameters.dampedParameters.mass, 0.0)
    assertEquals(10.0, controller.engine.parameters.drivingForce.amplitude, 0.0)
    assertEquals(0.0, controller.engine.parameters.drivingForce.angularFrequency, 0.0)
    assertNotNull(controller.uiState.value.errorMessage)
  }

  @Test
  fun test03_zeroForceBehaviorMatchesUnforcedDampedResponseAndZeroWork() {
    val controller = ForcedOscillatorController()
    assertTrue(
      controller.applyParameters(
        massKg = 1.0,
        springConstantNPerM = 16.0,
        dampingCoefficient = 1.5,
        forceAmplitudeN = 0.0,
        drivingAngularFrequencyRadS = 3.0,
        drivingPhaseRad = 0.5,
        initialDisplacementM = 0.8,
        initialVelocityMPerS = -0.4,
      ),
    )

    val reference = DampedOscillatorEngine(
      DampedOscillatorParameters(
        ShmParameters(1.0, 16.0, 0.8, -0.4),
        dampingCoefficient = 1.5,
      ),
    )

    val resp = controller.engine.steadyStateResponse
    assertTrue(resp is SteadyStateResponse.Bounded)
    assertEquals(0.0, (resp as SteadyStateResponse.Bounded).amplitude, 0.0)
    assertEquals(0.0, controller.engine.drivingForceAt(1.23), 0.0)

    controller.start()
    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    repeat(30) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
    }

    val snap = controller.engine.snapshot()
    assertEquals(0.0, snap.drivingForce, 0.0)
    assertEquals(0.0, snap.drivingWork, 0.0)
    assertTrue(snap.dissipatedEnergy > 0.0)
    assertTrue(snap.stepCount > 0L)

    repeat(snap.stepCount.toInt()) { assertTrue(reference.step()) }
    assertEquals(reference.displacement, snap.displacement, 1e-13)
    assertEquals(reference.velocity, snap.velocity, 1e-13)
  }

  @Test
  fun test04_drivingForceDirectionFollowsActualSimulationPhase() {
    val controller = ForcedOscillatorController()
    assertTrue(
      controller.applyParameters(
        massKg = 1.0,
        springConstantNPerM = 16.0,
        dampingCoefficient = 1.0,
        forceAmplitudeN = 8.0,
        drivingAngularFrequencyRadS = 2.0 * PI, // period = 1.0 s
        drivingPhaseRad = 0.0,
        initialDisplacementM = 0.0,
        initialVelocityMPerS = 0.0,
      ),
    )

    // At t = 0, cos(0) = +1 => positive rightward force (+8 N).
    assertEquals(8.0, controller.uiState.value.snapshot.drivingForce, 1e-12)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          forcedController = controller,
          initialMode = OscillationsMode.FORCED,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("forced_driving_force_readout", useUnmergedTree = true)
      .assertTextContains("→", substring = true)

    // Advance simulation to ~0.5 s where cos(2π * 0.5) ≈ -1 => negative leftward force.
    controller.start()
    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    repeat(30) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
    }
    val snap = controller.engine.snapshot()
    val expectedF = 8.0 * cos(2.0 * PI * snap.timeSeconds)
    assertEquals(expectedF, snap.drivingForce, 1e-12)
    assertTrue("Expected negative driving force near half period, got ${snap.drivingForce}", snap.drivingForce < -7.0)

    controller.publishTelemetryNow()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("forced_driving_force_readout", useUnmergedTree = true)
      .assertTextContains("←", substring = true)
  }

  @Test
  fun test05_boundedSteadyStateDisplayedAndDistinctFromActualDisplacement() {
    val controller = ForcedOscillatorController()
    // Off-resonance damped forced oscillator starting away from steady state (x₀ = 1.2 m).
    assertTrue(
      controller.applyParameters(
        massKg = 1.0,
        springConstantNPerM = 16.0,
        dampingCoefficient = 2.0,
        forceAmplitudeN = 6.0,
        drivingAngularFrequencyRadS = 2.0,
        drivingPhaseRad = 0.0,
        initialDisplacementM = 1.2,
        initialVelocityMPerS = 0.0,
      ),
    )

    val expectedAmp = 6.0 / hypot(12.0, 4.0)
    val expectedDelta = atan2(4.0, 12.0)

    val snap0 = controller.uiState.value.snapshot
    assertTrue(snap0.steadyStateResponse is SteadyStateResponse.Bounded)
    val bounded = snap0.steadyStateResponse as SteadyStateResponse.Bounded
    assertEquals(expectedAmp, bounded.amplitude, 1e-14)
    assertEquals(expectedDelta, bounded.phaseLagRadians, 1e-14)
    assertNotNull(snap0.steadyState)
    assertNotNull(snap0.transientState)

    // Actual displacement (1.2 m) must differ clearly from theoretical steady-state displacement.
    val diff = abs(snap0.displacement - snap0.steadyState!!.displacement)
    assertTrue("Actual x(0) must be distinct from x_ss(0), diff=$diff", diff > 0.5)
    assertEquals(snap0.displacement - snap0.steadyState.displacement, snap0.transientState!!.displacement, 1e-14)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          forcedController = controller,
          initialMode = OscillationsMode.FORCED,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("forced_ss_toggle").assertIsDisplayed()
    composeTestRule.onNodeWithTag("forced_ss_toggle").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(controller.uiState.value.showSteadyStateReference)
    composeTestRule.onNodeWithTag("forced_ss_toggle").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(controller.uiState.value.showSteadyStateReference)
  }

  @Test
  fun test06_undampedResonanceAndPersistentUndampedTransientHandledSafely() {
    val controller = ForcedOscillatorController()
    // Exact undamped resonance: m = 1, k = 16 (ω₀ = 4), b = 0, F₀ = 4, ω = 4.
    assertTrue(
      controller.applyParameters(
        massKg = 1.0,
        springConstantNPerM = 16.0,
        dampingCoefficient = 0.0,
        forceAmplitudeN = 4.0,
        drivingAngularFrequencyRadS = 4.0,
        drivingPhaseRad = 0.0,
        initialDisplacementM = 0.0,
        initialVelocityMPerS = 0.0,
      ),
    )

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          forcedController = controller,
          initialMode = OscillationsMode.FORCED,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    val snapRes = controller.uiState.value.snapshot
    assertTrue(snapRes.steadyStateResponse is SteadyStateResponse.UnboundedResonance)
    assertNull(snapRes.steadyState)
    assertNull(snapRes.transientState)
    assertTrue(controller.uiState.value.amplitudeScaleM.isFinite())

    composeTestRule.onNodeWithTag("forced_resonance_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("forced_ss_unavailable_chip").assertIsDisplayed()
    composeTestRule.onNodeWithTag("forced_ss_toggle").assertDoesNotExist()
    composeTestRule.onNodeWithText("Infinity", substring = true).assertDoesNotExist()
    composeTestRule.onNodeWithText("NaN", substring = true).assertDoesNotExist()

    // Step forward under exact resonance: displacement remains finite and grows cleanly.
    controller.start()
    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    repeat(60) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
    }
    controller.publishTelemetryNow()
    composeTestRule.mainClock.advanceTimeByFrame()

    assertTrue(controller.engine.displacement.isFinite())
    assertTrue(controller.engine.velocity.isFinite())
    assertTrue(controller.uiState.value.amplitudeScaleM.isFinite())
    composeTestRule.onNodeWithText("Infinity", substring = true).assertDoesNotExist()
    composeTestRule.onNodeWithText("NaN", substring = true).assertDoesNotExist()

    // Undamped off-resonance (b = 0, ω = 2.5 ≠ 4.0) keeps bounded steady-state and persistent transient messaging.
    assertTrue(controller.applyParameters(drivingAngularFrequencyRadS = 2.5))
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(controller.uiState.value.snapshot.steadyStateResponse is SteadyStateResponse.Bounded)
    composeTestRule.onNodeWithTag("forced_status_title", useUnmergedTree = true)
      .assertTextContains("Undamped Forced Motion", substring = true)
  }

  @Test
  fun test07_pauseResumeResetAndBoundedHistoryOperateCorrectly() {
    val capacity = 110
    val controller = ForcedOscillatorController(sampleCapacity = capacity)
    controller.start()
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)

    val frameNanos = 16_666_667L
    var tNanos = 1_000_000_000L
    controller.onAnimationFrame(tNanos) // primes clock
    var totalSteps = 0
    repeat(30) {
      tNanos += frameNanos
      totalSteps += controller.onAnimationFrame(tNanos)
    }
    assertTrue(totalSteps > 0)
    assertTrue(controller.engine.simulationTime > 0.0)
    assertTrue(controller.engine.dissipatedEnergy > 0.0)
    assertTrue(controller.engine.drivingWork.isFinite())

    // Pause stops advancement completely.
    controller.pause()
    assertEquals(ShmPlaybackState.PAUSED, controller.uiState.value.playbackState)
    val pausedSnap = controller.engine.snapshot()
    repeat(60) {
      tNanos += frameNanos
      assertEquals(0, controller.onAnimationFrame(tNanos))
    }
    assertEquals(pausedSnap, controller.engine.snapshot())

    // Resume continues cleanly without jumping time.
    controller.resume()
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)
    tNanos += frameNanos
    assertEquals(0, controller.onAnimationFrame(tNanos)) // re-primes frame clock
    tNanos += frameNanos
    assertTrue(controller.onAnimationFrame(tNanos) > 0)
    assertTrue(controller.engine.simulationTime > pausedSnap.timeSeconds)
    assertTrue(controller.engine.simulationTime - pausedSnap.timeSeconds < 0.05)

    // Run far past buffer capacity to confirm strict memory bound & monotonic timestamps.
    repeat(900) {
      tNanos += frameNanos
      controller.onAnimationFrame(tNanos)
      assertTrue(controller.sampleBuffer.size <= capacity)
    }
    assertEquals(capacity, controller.sampleBuffer.size)
    assertTrue(controller.sampleBuffer.oldestTime > 5.0)
    var prevT = -1.0
    for (i in 0 until controller.sampleBuffer.size) {
      val t = controller.sampleBuffer.timeAt(i)
      val x = controller.sampleBuffer.displacementAt(i)
      assertTrue(t.isFinite() && x.isFinite())
      assertTrue(t > prevT)
      prevT = t
    }

    // Reset restores initial state, zero work/dissipation, and single initial graph sample.
    controller.reset()
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)
    assertEquals(0.0, controller.engine.simulationTime, 0.0)
    assertEquals(0L, controller.engine.stepCount)
    assertEquals(0.0, controller.engine.drivingWork, 0.0)
    assertEquals(0.0, controller.engine.dissipatedEnergy, 0.0)
    assertEquals(ForcedControlRanges.DEFAULT_DISPLACEMENT_M, controller.engine.displacement, 0.0)
    assertEquals(ForcedControlRanges.DEFAULT_VELOCITY_M_PER_S, controller.engine.velocity, 0.0)
    assertEquals(1, controller.sampleBuffer.size)
    assertEquals(0.0, controller.sampleBuffer.timeAt(0), 0.0)
  }

  @Test
  fun test08_screenDisposalAndPlaybackButtonsOperateCleanly() {
    val showScreen = mutableStateOf(true)
    val controller = ForcedOscillatorController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (showScreen.value) {
          OscillationsScreen(
            forcedController = controller,
            initialMode = OscillationsMode.FORCED,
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
    assertFalse("Forced frame loop must stop on screen disposal", controller.uiState.value.isFrameLoopActive)
  }
}
