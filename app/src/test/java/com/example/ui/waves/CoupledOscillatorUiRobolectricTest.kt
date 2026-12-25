package com.example.ui.waves

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.physics.waves.CoupledOscillatorEngine
import com.example.physics.waves.CoupledOscillatorParameters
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
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class CoupledOscillatorUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun test01_shmRemainsDefaultAndAllFourModesSwitchExclusively() {
    val shm = ShmController()
    val damped = DampedOscillatorController()
    val forced = ForcedOscillatorController()
    val coupled = CoupledOscillatorController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          controller = shm,
          dampedController = damped,
          forcedController = forced,
          coupledController = coupled,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // SHM remains default mode.
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("coupled_mode_content").assertDoesNotExist()
    assertTrue(shm.uiState.value.isFrameLoopActive)
    assertFalse(damped.uiState.value.isFrameLoopActive)
    assertFalse(forced.uiState.value.isFrameLoopActive)
    assertFalse(coupled.uiState.value.isFrameLoopActive)

    // Switch to Coupled Oscillators.
    composeTestRule.onNodeWithTag("oscillations_mode_coupled_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("coupled_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("coupled_oscillator_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("coupled_displacement_graph").assertIsDisplayed()
    composeTestRule.onNodeWithTag("shm_mode_content").assertDoesNotExist()
    assertFalse(shm.uiState.value.isFrameLoopActive)
    assertFalse(damped.uiState.value.isFrameLoopActive)
    assertFalse(forced.uiState.value.isFrameLoopActive)
    assertTrue("Coupled frame loop must start when selected", coupled.uiState.value.isFrameLoopActive)

    // Switch to Forced -> Coupled loop must stop.
    composeTestRule.onNodeWithTag("oscillations_mode_forced_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("forced_mode_content").assertIsDisplayed()
    composeTestRule.onNodeWithTag("coupled_mode_content").assertDoesNotExist()
    assertFalse("Coupled loop must stop when switching to Forced", coupled.uiState.value.isFrameLoopActive)
    assertTrue(forced.uiState.value.isFrameLoopActive)

    // Switch to Damped -> Forced stops, Damped starts.
    composeTestRule.onNodeWithTag("oscillations_mode_damped_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("damped_mode_content").assertIsDisplayed()
    assertFalse(forced.uiState.value.isFrameLoopActive)
    assertFalse(coupled.uiState.value.isFrameLoopActive)
    assertTrue(damped.uiState.value.isFrameLoopActive)

    // Switch back to SHM -> Damped stops, SHM starts.
    composeTestRule.onNodeWithTag("oscillations_mode_shm_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("shm_mode_content").assertIsDisplayed()
    assertTrue(shm.uiState.value.isFrameLoopActive)
    assertFalse(damped.uiState.value.isFrameLoopActive)
    assertFalse(forced.uiState.value.isFrameLoopActive)
    assertFalse(coupled.uiState.value.isFrameLoopActive)
  }

  @Test
  fun test02_validInitializationUnequalParametersZeroCouplingAndInvalidRejection() {
    val controller = CoupledOscillatorController()
    assertEquals(CoupledControlRanges.DEFAULT_MASS_1_KG, controller.engine.parameters.mass1, 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_MASS_2_KG, controller.engine.parameters.mass2, 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_SPRING_1_N_PER_M, controller.engine.parameters.springConstant1, 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_SPRING_2_N_PER_M, controller.engine.parameters.springConstant2, 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_COUPLING_N_PER_M, controller.engine.parameters.couplingConstant, 0.0)
    assertEquals(CoupledExcitationMode.GENERAL, controller.uiState.value.excitationMode)
    assertEquals(4.0, controller.engine.mode1.angularFrequency, 1e-12)
    assertEquals(5.0, controller.engine.mode2.angularFrequency, 1e-12)

    // Valid unequal masses and springs.
    assertTrue(
      controller.applyParameters(
        mass1Kg = 1.5,
        mass2Kg = 3.0,
        spring1NPerM = 24.0,
        spring2NPerM = 12.0,
        couplingNPerM = 6.0,
        initialDisplacement1M = 0.5,
        initialDisplacement2M = -0.3,
        initialVelocity1MPerS = 0.2,
        initialVelocity2MPerS = -0.1,
      ),
    )
    assertNull(controller.uiState.value.errorMessage)
    assertEquals(1.5, controller.engine.parameters.mass1, 0.0)
    assertEquals(3.0, controller.engine.parameters.mass2, 0.0)
    assertTrue(controller.engine.mode1.angularFrequency < controller.engine.mode2.angularFrequency)

    // Invalid inputs must be rejected without mutating the active engine.
    assertFalse(controller.applyParameters(mass1Kg = 0.0))
    assertFalse(controller.applyParameters(mass2Kg = -1.0))
    assertFalse(controller.applyParameters(spring1NPerM = 0.0))
    assertFalse(controller.applyParameters(spring2NPerM = Double.NaN))
    assertFalse(controller.applyParameters(couplingNPerM = -2.0))
    assertFalse(controller.applyParameters(initialDisplacement1M = Double.POSITIVE_INFINITY))
    assertFalse(controller.applyParameters(initialVelocity2MPerS = Double.NaN))
    assertNotNull(controller.uiState.value.errorMessage)
    assertEquals(1.5, controller.engine.parameters.mass1, 0.0)
    assertEquals(6.0, controller.engine.parameters.couplingConstant, 0.0)

    // Zero coupling (uncoupled limit): PE_c stays zero and masses move independently.
    assertTrue(
      controller.applyParameters(
        mass1Kg = 1.0,
        mass2Kg = 2.0,
        spring1NPerM = 16.0,
        spring2NPerM = 18.0,
        couplingNPerM = 0.0,
        initialDisplacement1M = 0.6,
        initialDisplacement2M = 0.0,
        initialVelocity1MPerS = 0.0,
        initialVelocity2MPerS = 0.0,
      ),
    )
    controller.start()
    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    repeat(30) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
    }
    val snap = controller.engine.snapshot()
    assertEquals(0.0, snap.energy.couplingPotentialEnergy, 0.0)
    assertEquals(0.0, snap.displacement2, 1e-14)
    assertEquals(0.0, snap.velocity2, 1e-14)
    assertEquals(0.0, snap.energy.kineticEnergy2, 0.0)
    assertEquals(0.0, snap.energy.potentialEnergy2, 0.0)
    assertTrue(abs(snap.displacement1 - 0.6) > 0.05)
  }

  @Test
  fun test03_normalModePanelDisplaysStage6FFrequenciesAndEigenvectors() {
    val params = CoupledOscillatorParameters(
      mass1 = 1.5,
      mass2 = 2.5,
      springConstant1 = 20.0,
      springConstant2 = 15.0,
      couplingConstant = 5.0,
      initialDisplacement1 = 0.5,
      initialDisplacement2 = 0.0,
      initialVelocity1 = 0.0,
      initialVelocity2 = 0.0,
    )
    val reference = CoupledOscillatorEngine(params)
    val controller = CoupledOscillatorController(initialParameters = params)
    controller.setNormalModesExpanded(true)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        val state by controller.uiState.collectAsState()
        NormalModeAnalysisPanel(
          normalModes = state.normalModes,
          couplingNPerM = state.couplingNPerM,
          excitationMode = state.excitationMode,
          modeExcitationAmplitudeM = state.modeExcitationAmplitudeM,
          isExpanded = state.isNormalModesExpanded,
          onToggleExpanded = { controller.toggleNormalModesExpanded() },
          onModeAmplitudeChange = { controller.setModeExcitationAmplitude(it) },
          onInitMode1 = { controller.initializeInMode(1) },
          onInitMode2 = { controller.initializeInMode(2) },
          onInitGeneral = { controller.restoreGeneralInitialConditions() },
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    val expectedW1 = String.format(Locale.US, "%.3f", reference.mode1.angularFrequency)
    val expectedW2 = String.format(Locale.US, "%.3f", reference.mode2.angularFrequency)
    val expectedPhi1 = String.format(Locale.US, "(%+.3f, %+.3f)", reference.mode1.eigenvector1, reference.mode1.eigenvector2)
    val expectedPhi2 = String.format(Locale.US, "(%+.3f, %+.3f)", reference.mode2.eigenvector1, reference.mode2.eigenvector2)

    composeTestRule.onNodeWithTag("coupled_mode1_omega", useUnmergedTree = true).assertTextContains(expectedW1, substring = true)
    composeTestRule.onNodeWithTag("coupled_mode2_omega", useUnmergedTree = true).assertTextContains(expectedW2, substring = true)
    composeTestRule.onNodeWithTag("coupled_mode1_eigenvector", useUnmergedTree = true).assertTextContains(expectedPhi1, substring = true)
    composeTestRule.onNodeWithTag("coupled_mode2_eigenvector", useUnmergedTree = true).assertTextContains(expectedPhi2, substring = true)
    // Asymmetric system must NOT be mislabeled as equal-amplitude in-phase/out-of-phase.
    val asymmetricNodes = composeTestRule.onAllNodesWithText("asymmetric amplitudes", substring = true)
    asymmetricNodes.assertCountEquals(2)
    asymmetricNodes[0].assertIsDisplayed()
    asymmetricNodes[1].assertIsDisplayed()

    // Collapse and re-expand toggle works.
    composeTestRule.onNodeWithTag("coupled_normal_modes_toggle").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("coupled_mode1_card").assertDoesNotExist()
    composeTestRule.onNodeWithTag("coupled_normal_modes_toggle").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("coupled_mode1_card").assertIsDisplayed()
  }

  @Test
  fun test04_pureNormalModeInitializationAndGeneralReturnMatchEigenvectorRatios() {
    val controller = CoupledOscillatorController()
    // Asymmetric system to prove eigenvector scaling uses real Stage 6F vectors, not hardcoded (+1, ±1).
    assertTrue(
      controller.applyParameters(
        mass1Kg = 1.0,
        mass2Kg = 2.0,
        spring1NPerM = 18.0,
        spring2NPerM = 10.0,
        couplingNPerM = 4.0,
        initialDisplacement1M = 0.6,
        initialDisplacement2M = 0.0,
        initialVelocity1MPerS = 0.0,
        initialVelocity2MPerS = 0.0,
      ),
    )

    // Invalid mode index or amplitude must fail safely.
    assertFalse(controller.initializeInMode(3, 0.5))
    assertFalse(controller.initializeInMode(1, 0.0))
    assertFalse(controller.initializeInMode(2, Double.NaN))
    assertNotNull(controller.uiState.value.errorMessage)

    // Initialize in Mode 1.
    val targetAmp = 0.75
    assertTrue(controller.initializeInMode(1, targetAmp))
    assertEquals(CoupledExcitationMode.MODE_1, controller.uiState.value.excitationMode)
    assertEquals(0.0, controller.engine.velocity1, 0.0)
    assertEquals(0.0, controller.engine.velocity2, 0.0)
    val m1 = controller.engine.mode1
    val m1Max = max(abs(m1.eigenvector1), abs(m1.eigenvector2))
    assertEquals(m1.eigenvector1 * (targetAmp / m1Max), controller.engine.displacement1, 1e-14)
    assertEquals(m1.eigenvector2 * (targetAmp / m1Max), controller.engine.displacement2, 1e-14)
    assertEquals(targetAmp, max(abs(controller.engine.displacement1), abs(controller.engine.displacement2)), 1e-14)
    // Modal energy must lie almost entirely in Mode 1 (q₂ ≈ 0).
    assertEquals(0.0, controller.engine.initialModalCoordinates.q2, 1e-12)
    assertTrue(abs(controller.engine.initialModalCoordinates.q1) > 0.1)

    // Initialize in Mode 2.
    assertTrue(controller.initializeInMode(2, 0.5))
    assertEquals(CoupledExcitationMode.MODE_2, controller.uiState.value.excitationMode)
    assertEquals(0.0, controller.engine.velocity1, 0.0)
    assertEquals(0.0, controller.engine.velocity2, 0.0)
    val m2 = controller.engine.mode2
    val m2Max = max(abs(m2.eigenvector1), abs(m2.eigenvector2))
    assertEquals(m2.eigenvector1 * (0.5 / m2Max), controller.engine.displacement1, 1e-14)
    assertEquals(m2.eigenvector2 * (0.5 / m2Max), controller.engine.displacement2, 1e-14)
    assertEquals(0.0, controller.engine.initialModalCoordinates.q1, 1e-12)
    assertTrue(abs(controller.engine.initialModalCoordinates.q2) > 0.1)

    // Return to General Initial Conditions.
    assertTrue(controller.restoreGeneralInitialConditions())
    assertEquals(CoupledExcitationMode.GENERAL, controller.uiState.value.excitationMode)
    assertEquals(CoupledControlRanges.DEFAULT_DISPLACEMENT_1_M, controller.engine.displacement1, 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_DISPLACEMENT_2_M, controller.engine.displacement2, 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_VELOCITY_1_M_PER_S, controller.engine.velocity1, 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_VELOCITY_2_M_PER_S, controller.engine.velocity2, 0.0)
    assertTrue(abs(controller.engine.initialModalCoordinates.q1) > 0.05)
    assertTrue(abs(controller.engine.initialModalCoordinates.q2) > 0.05)
  }

  @Test
  fun test05_normalModePanelButtonsTriggerControllerActions() {
    val controller = CoupledOscillatorController()
    controller.setNormalModesExpanded(true)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        val state by controller.uiState.collectAsState()
        NormalModeAnalysisPanel(
          normalModes = state.normalModes,
          couplingNPerM = state.couplingNPerM,
          excitationMode = state.excitationMode,
          modeExcitationAmplitudeM = state.modeExcitationAmplitudeM,
          isExpanded = state.isNormalModesExpanded,
          onToggleExpanded = { controller.toggleNormalModesExpanded() },
          onModeAmplitudeChange = { controller.setModeExcitationAmplitude(it) },
          onInitMode1 = { controller.initializeInMode(1) },
          onInitMode2 = { controller.initializeInMode(2) },
          onInitGeneral = { controller.restoreGeneralInitialConditions() },
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("coupled_init_mode1_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(CoupledExcitationMode.MODE_1, controller.uiState.value.excitationMode)
    // Symmetric default pair => Mode 1 moves in phase with equal displacement.
    assertEquals(controller.engine.displacement1, controller.engine.displacement2, 1e-12)

    composeTestRule.onNodeWithTag("coupled_init_mode2_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(CoupledExcitationMode.MODE_2, controller.uiState.value.excitationMode)
    // Symmetric default pair => Mode 2 moves out of phase with equal magnitude.
    assertEquals(controller.engine.displacement1, -controller.engine.displacement2, 1e-12)

    composeTestRule.onNodeWithTag("coupled_init_general_button").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(CoupledExcitationMode.GENERAL, controller.uiState.value.excitationMode)
    assertEquals(CoupledControlRanges.DEFAULT_DISPLACEMENT_1_M, controller.engine.displacement1, 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_DISPLACEMENT_2_M, controller.engine.displacement2, 0.0)
  }

  @Test
  fun test06_pauseStopsBothMassesResumeContinuesAndResetClearsHistory() {
    val controller = CoupledOscillatorController()
    controller.start()
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)

    val frameNanos = 16_666_667L
    var tNanos = 1_000_000_000L
    controller.onAnimationFrame(tNanos) // primes clock
    var totalSteps = 0
    repeat(40) {
      tNanos += frameNanos
      totalSteps += controller.onAnimationFrame(tNanos)
    }
    assertTrue(totalSteps > 0)
    assertTrue(controller.engine.simulationTime > 0.5)
    assertTrue(abs(controller.engine.displacement2) > 0.01)

    // Pause freezes both masses completely.
    controller.pause()
    assertEquals(ShmPlaybackState.PAUSED, controller.uiState.value.playbackState)
    val pausedSnap = controller.engine.snapshot()
    repeat(60) {
      tNanos += frameNanos
      assertEquals(0, controller.onAnimationFrame(tNanos))
    }
    assertEquals(pausedSnap, controller.engine.snapshot())

    // Resume continues both masses cleanly without jumping simulation time.
    controller.resume()
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)
    tNanos += frameNanos
    assertEquals(0, controller.onAnimationFrame(tNanos)) // re-primes frame clock
    tNanos += frameNanos
    assertTrue(controller.onAnimationFrame(tNanos) > 0)
    assertTrue(controller.engine.simulationTime > pausedSnap.timeSeconds)
    assertTrue(controller.engine.simulationTime - pausedSnap.timeSeconds < 0.05)

    // Reset restores both masses, velocities, energy, and clears sample history to initial sample.
    controller.reset()
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)
    assertEquals(0.0, controller.engine.simulationTime, 0.0)
    assertEquals(0L, controller.engine.stepCount)
    assertEquals(CoupledControlRanges.DEFAULT_DISPLACEMENT_1_M, controller.engine.displacement1, 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_DISPLACEMENT_2_M, controller.engine.displacement2, 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_VELOCITY_1_M_PER_S, controller.engine.velocity1, 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_VELOCITY_2_M_PER_S, controller.engine.velocity2, 0.0)
    assertEquals(1, controller.sampleBuffer.size)
    assertEquals(0.0, controller.sampleBuffer.timeAt(0), 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_DISPLACEMENT_1_M, controller.sampleBuffer.x1At(0), 0.0)
    assertEquals(CoupledControlRanges.DEFAULT_DISPLACEMENT_2_M, controller.sampleBuffer.x2At(0), 0.0)
  }

  @Test
  fun test07_synchronizedSampleBufferRemainsStrictlyBoundedAndMonotonic() {
    val capacity = 120
    val controller = CoupledOscillatorController(sampleCapacity = capacity)
    controller.start()

    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    repeat(900) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
      assertTrue(
        "Coupled sample buffer exceeded capacity: ${controller.sampleBuffer.size} > $capacity",
        controller.sampleBuffer.size <= capacity,
      )
    }

    assertEquals(capacity, controller.sampleBuffer.size)
    assertTrue("Oldest sample should have scrolled past t = 0", controller.sampleBuffer.oldestTime > 5.0)
    assertTrue(controller.sampleBuffer.latestTime <= controller.engine.simulationTime + 1e-12)

    var prevT = -1.0
    for (i in 0 until controller.sampleBuffer.size) {
      val t = controller.sampleBuffer.timeAt(i)
      val x1 = controller.sampleBuffer.x1At(i)
      val x2 = controller.sampleBuffer.x2At(i)
      assertTrue(t.isFinite() && x1.isFinite() && x2.isFinite())
      assertTrue("Timestamps must increase strictly monotonically", t > prevT)
      prevT = t
    }
  }

  @Test
  fun test08_energyAccountingRemainsConsistentAndTransfersBetweenMasses() {
    val controller = CoupledOscillatorController()
    controller.start()
    val e0 = controller.engine.initialTotalEnergy

    var tNanos = 0L
    controller.onAnimationFrame(tNanos)
    var maxMass2Energy = 0.0
    repeat(240) {
      tNanos += 16_666_667L
      controller.onAnimationFrame(tNanos)
      val e = controller.engine.energy()
      assertTrue(e.kineticEnergy1.isFinite() && e.kineticEnergy2.isFinite() && e.kineticEnergy.isFinite())
      assertTrue(e.potentialEnergy1.isFinite() && e.potentialEnergy2.isFinite() && e.couplingPotentialEnergy.isFinite())
      assertTrue(e.potentialEnergy.isFinite() && e.totalEnergy.isFinite())
      assertEquals(e.kineticEnergy1 + e.kineticEnergy2, e.kineticEnergy, 1e-13)
      assertEquals(
        e.potentialEnergy1 + e.potentialEnergy2 + e.couplingPotentialEnergy,
        e.potentialEnergy,
        1e-13,
      )
      assertEquals(e.kineticEnergy + e.potentialEnergy, e.totalEnergy, 1e-13)
      assertTrue("Velocity Verlet must keep energy drift small", abs(e.totalEnergy - e0) / e0 < 1e-2)
      val m2Total = e.kineticEnergy2 + e.potentialEnergy2
      if (m2Total > maxMass2Energy) maxMass2Energy = m2Total
    }

    assertTrue("Coupling spring must transfer substantial energy to mass 2", maxMass2Energy > 0.5 * e0)
  }

  @Test
  fun test09_screenDisposalStopsActiveLoopAndPlaybackButtonsOperate() {
    val showScreen = mutableStateOf(true)
    val controller = CoupledOscillatorController()

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (showScreen.value) {
          OscillationsScreen(
            coupledController = controller,
            initialMode = OscillationsMode.COUPLED,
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
    assertFalse("Coupled frame loop must stop on screen disposal", controller.uiState.value.isFrameLoopActive)
  }
}
