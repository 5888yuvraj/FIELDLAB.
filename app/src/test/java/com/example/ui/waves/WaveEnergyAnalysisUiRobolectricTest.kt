package com.example.ui.waves

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.example.physics.wavepropagation.WaveBoundaryConditions
import com.example.physics.wavepropagation.WaveEnergyAnalysis
import com.example.physics.wavepropagation.WaveInterferencePreset
import com.example.physics.wavepropagation.WavePowerDirection
import com.example.physics.wavepropagation.computeWaveEnergy
import com.example.ui.theme.FieldLabTheme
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
class WaveEnergyAnalysisUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun test01_02_03_panelOpensAndClosesAcrossAllThreeSubModes() {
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

    // 1. Single Wave: starts collapsed, opens and closes
    assertFalse(single.energyTracker.uiState.value.isExpanded)
    composeTestRule.onNodeWithTag("single_energy_toggle").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(single.energyTracker.uiState.value.isExpanded)
    composeTestRule.onNodeWithTag("single_energy_density_card").assertExists()
    composeTestRule.onNodeWithTag("single_power_flow_card").assertExists()
    composeTestRule.onNodeWithTag("single_energy_dist_card").assertExists()
    composeTestRule.onNodeWithTag("single_energy_toggle").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(single.energyTracker.uiState.value.isExpanded)

    // 2. Superposition & Interference
    composeTestRule.onNodeWithTag("wave_submode_interference_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(interference.energyTracker.uiState.value.isExpanded)
    composeTestRule.onNodeWithTag("interference_energy_toggle").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(interference.energyTracker.uiState.value.isExpanded)
    composeTestRule.onNodeWithTag("interference_energy_density_card").assertExists()
    composeTestRule.onNodeWithTag("interference_energy_toggle").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(interference.energyTracker.uiState.value.isExpanded)

    // 3. Standing Waves & Harmonics
    composeTestRule.onNodeWithTag("wave_submode_standing_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(standing.energyTracker.uiState.value.isExpanded)
    composeTestRule.onNodeWithTag("standing_energy_toggle").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(standing.energyTracker.uiState.value.isExpanded)
    composeTestRule.onNodeWithTag("standing_energy_density_card").assertExists()
    composeTestRule.onNodeWithTag("standing_energy_toggle").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(standing.energyTracker.uiState.value.isExpanded)
  }

  @Test
  fun test04_simulationContinuesWhenPanelExpandsOrCollapses() {
    val controller = WaveController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          waveController = controller,
          initialMode = OscillationsMode.STRING_WAVES,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    controller.start()
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)

    val tBefore = controller.engine.simulationTime
    composeTestRule.onNodeWithTag("single_energy_toggle").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(controller.energyTracker.uiState.value.isExpanded)
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)
    assertTrue(controller.stepExplicit(0.01))
    assertTrue(controller.engine.simulationTime > tBefore)

    composeTestRule.onNodeWithTag("single_energy_toggle").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(controller.energyTracker.uiState.value.isExpanded)
    assertEquals(ShmPlaybackState.RUNNING, controller.uiState.value.playbackState)
  }

  @Test
  fun test05_interferenceUsesResultantFieldEnergyNotSumOfComponents() {
    val controller = WaveInterferenceController(initialPreset = WaveInterferencePreset.DESTRUCTIVE)
    // Advance until opposite-polarity pulses overlap near the center
    repeat(10) { assertTrue(controller.stepExplicit(0.01)) }

    val directResultant = controller.engine.resultantEnergy()
    val tracked = controller.energyTracker.uiState.value.summary.energy
    assertEquals(directResultant.kineticEnergy, tracked.kineticEnergy, 1e-12)
    assertEquals(directResultant.potentialEnergy, tracked.potentialEnergy, 1e-12)
    assertEquals(directResultant.totalEnergy, tracked.totalEnergy, 1e-12)

    val compSum = controller.engine.componentEnergy(0).totalEnergy +
      controller.engine.componentEnergy(1).totalEnergy
    // During overlap of destructive pulses, resultant kinetic vs potential split differs from components
    assertEquals(
      controller.energyTracker.uiState.value.summary.integratedTotalEnergyJoules,
      directResultant.totalEnergy,
      1e-12,
    )
    assertTrue(compSum > 0.0)
  }

  @Test
  fun test06_07_08_12_displaysEnergyMetricsDensityGraphPowerDirectionAndNetTransport() {
    val controller = WaveController()
    controller.selectProfile(WaveProfileType.GAUSSIAN_PULSE)
    controller.energyTracker.setExpanded(true)
    repeat(6) { assertTrue(controller.stepExplicit(0.008)) }

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          waveController = controller,
          initialMode = OscillationsMode.STRING_WAVES,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("single_energy_ke").assertExists()
    composeTestRule.onNodeWithTag("single_energy_pe").assertExists()
    composeTestRule.onNodeWithTag("single_energy_total").assertExists()
    composeTestRule.onNodeWithTag("single_energy_inst_power").assertExists()
    composeTestRule.onNodeWithTag("single_energy_direction").assertExists()
    composeTestRule.onNodeWithTag("single_energy_avg_power").assertExists()
    composeTestRule.onNodeWithTag("single_energy_net_transported").assertExists()
    composeTestRule.onNodeWithTag("single_energy_obs_duration").assertExists()

    // Spatial density buffer matches actual WaveEquationEngine state directly
    val u = controller.engine.displacementCopy()
    val v = controller.engine.velocityCopy()
    val expected = WaveEnergyAnalysis.analyze(controller.engine.parameters, u, v, controller.energyTracker.uiState.value.summary.probe.linkIndex)
    assertEquals(
      expected.kineticDensityAt(12),
      controller.energyTracker.fieldBuffers.kineticEnergyDensity[12],
      1e-12,
    )
    assertEquals(
      expected.potentialDensityAt(12),
      controller.energyTracker.fieldBuffers.potentialEnergyDensity[12],
      1e-12,
    )
    assertEquals(
      expected.linkPowerAt(12),
      controller.energyTracker.fieldBuffers.linkPower[12],
      1e-12,
    )
  }

  @Test
  fun test09_10_11_probeMoveResetsHistoryAndBoundedCapacityHolds() {
    val controller = WaveController()
    controller.energyTracker.setExpanded(true)
    repeat(8) { assertTrue(controller.stepExplicit(0.01)) }
    val countBefore = controller.energyTracker.powerHistory.size
    val posBefore = controller.energyTracker.uiState.value.summary.probe.positionMeters
    assertTrue(countBefore >= 8)

    // Move probe to a clearly different physical location
    assertTrue(controller.setEnergyProbeNormalizedPosition(0.20))
    val afterMove = controller.energyTracker.uiState.value
    assertTrue("Probe position should update", abs(afterMove.summary.probe.positionMeters - posBefore) > 0.2)
    assertEquals(1, controller.energyTracker.powerHistory.size)
    assertEquals(0.0, afterMove.transport.netTransportedEnergyJoules, 0.0)

    // Bounded history check
    val bounded = controller.energyTracker.powerHistory
    repeat(bounded.capacity + 25) {
      controller.stepExplicit(0.002)
    }
    assertEquals(bounded.capacity, bounded.size)
  }

  @Test
  fun test13_14_invalidProbeRejectedAndBoundaryChangeRefreshesAnalysis() {
    val controller = WaveController()
    assertFalse(controller.setEnergyProbeLinkIndex(-1))
    assertNotNull(controller.energyTracker.uiState.value.errorMessage)
    assertFalse(controller.setEnergyProbeLinkIndex(controller.engine.parameters.segmentCount))
    assertNotNull(controller.energyTracker.uiState.value.errorMessage)
    assertFalse(controller.setEnergyProbeNormalizedPosition(1.5))
    assertNotNull(controller.energyTracker.uiState.value.errorMessage)

    assertTrue(controller.setBoundaryConditions(WaveBoundaryConditions.FREE_FREE))
    val summary = controller.energyTracker.uiState.value.summary
    assertEquals(WaveBoundaryConditions.FREE_FREE, summary.boundaryConditions)
    val recomputed = computeWaveEnergy(
      controller.engine.parameters.linearDensityKgPerM,
      controller.engine.parameters.tensionNewtons,
      controller.engine.parameters.dx,
      controller.engine.displacementCopy(),
      controller.engine.velocityCopy(),
      WaveBoundaryConditions.FREE_FREE,
    )
    assertEquals(recomputed.totalEnergy, summary.energy.totalEnergy, 1e-12)
  }

  @Test
  fun test15_16_noDuplicateLoopsAndSwitchingExperiencesCancelsInactiveLoops() {
    val single = WaveController()
    val interference = WaveInterferenceController()
    val standing = WaveStandingModesController()
    var showScreen by mutableStateOf(true)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        if (showScreen) {
          OscillationsScreen(
            waveController = single,
            waveInterferenceController = interference,
            waveStandingController = standing,
            initialMode = OscillationsMode.STRING_WAVES,
          )
        }
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Opening energy panel must not activate other controllers or disrupt active loop
    single.energyTracker.setExpanded(true)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(single.uiState.value.isFrameLoopActive)
    assertFalse(interference.uiState.value.isFrameLoopActive)
    assertFalse(standing.uiState.value.isFrameLoopActive)

    // Switch to Interference
    composeTestRule.onNodeWithTag("wave_submode_interference_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(single.uiState.value.isFrameLoopActive)
    assertTrue(interference.uiState.value.isFrameLoopActive)
    assertFalse(standing.uiState.value.isFrameLoopActive)

    // Switch to Standing Waves
    composeTestRule.onNodeWithTag("wave_submode_standing_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(single.uiState.value.isFrameLoopActive)
    assertFalse(interference.uiState.value.isFrameLoopActive)
    assertTrue(standing.uiState.value.isFrameLoopActive)

    // Dispose stops all loops cleanly
    showScreen = false
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(single.uiState.value.isFrameLoopActive)
    assertFalse(interference.uiState.value.isFrameLoopActive)
    assertFalse(standing.uiState.value.isFrameLoopActive)
  }

  @Test
  fun test_directionClassificationNegligibleAtZeroState() {
    val controller = WaveStandingModesController()
    controller.initializeMode(nextModeNumber = 1, amplitudeMeters = 0.0, initialVelocityMps = 0.0)
    val t = controller.energyTracker.uiState.value.transport
    assertEquals(WavePowerDirection.NEGLIGIBLE, t.direction)
    assertEquals(0.0, controller.energyTracker.uiState.value.summary.kineticPercent, 0.0)
    assertEquals(0.0, controller.energyTracker.uiState.value.summary.potentialPercent, 0.0)
  }
}
