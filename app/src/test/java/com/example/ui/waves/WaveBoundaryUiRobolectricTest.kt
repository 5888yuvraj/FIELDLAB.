package com.example.ui.waves

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.physics.wavepropagation.WaveBoundaryConditions
import com.example.physics.wavepropagation.WaveEndCondition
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
class WaveBoundaryUiRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun test01_independentLeftRightButtonsUpdateControllerAndLabels() {
    val controller = WaveController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val state by controller.uiState.collectAsState()
      FieldLabTheme {
        WaveBoundarySelectorCard(
          uiState = state,
          onSelectLeft = controller::setLeftEndCondition,
          onSelectRight = controller::setRightEndCondition,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Default is Fixed–Fixed.
    composeTestRule.onNodeWithTag("wave_boundary_label").assertTextEquals("Fixed–Fixed")
    assertEquals(WaveBoundaryConditions.FIXED_FIXED, controller.uiState.value.boundaryConditions)

    // Switch right endpoint -> Fixed–Free.
    composeTestRule.onNodeWithTag("wave_right_free_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(WaveBoundaryConditions.FIXED_FREE, controller.uiState.value.boundaryConditions)
    composeTestRule.onNodeWithTag("wave_boundary_label").assertTextEquals("Fixed–Free")

    // Switch left endpoint -> Free–Free.
    composeTestRule.onNodeWithTag("wave_left_free_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(WaveBoundaryConditions.FREE_FREE, controller.uiState.value.boundaryConditions)
    composeTestRule.onNodeWithTag("wave_boundary_label").assertTextEquals("Free–Free")

    // Switch right endpoint back -> Free–Fixed.
    composeTestRule.onNodeWithTag("wave_right_fixed_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(WaveBoundaryConditions.FREE_FIXED, controller.uiState.value.boundaryConditions)
    composeTestRule.onNodeWithTag("wave_boundary_label").assertTextEquals("Free–Fixed")

    // Switch left endpoint back -> Fixed–Fixed.
    composeTestRule.onNodeWithTag("wave_left_fixed_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(WaveBoundaryConditions.FIXED_FIXED, controller.uiState.value.boundaryConditions)
    composeTestRule.onNodeWithTag("wave_boundary_label").assertTextEquals("Fixed–Fixed")
  }

  @Test
  fun test02_canvasBadgeUpdatesWithBoundaryConfiguration() {
    val controller = WaveController()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val state by controller.uiState.collectAsState()
      FieldLabTheme {
        WaveStringCanvasCard(
          controller = controller,
          lengthMeters = state.lengthMeters,
          waveSpeed = state.waveSpeed,
          simulationTime = state.simulationTime,
          effectiveHalfScaleMeters = state.effectiveHalfScaleMeters,
          effectiveGainFactor = state.effectiveGainFactor,
          probeIndex = state.probeIndex,
          boundaryConditions = state.boundaryConditions,
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    val expectedSequence = listOf(
      WaveBoundaryConditions.FIXED_FIXED,
      WaveBoundaryConditions.FIXED_FREE,
      WaveBoundaryConditions.FREE_FREE,
      WaveBoundaryConditions.FREE_FIXED,
    )
    for (bc in expectedSequence) {
      assertTrue(controller.setBoundaryConditions(bc))
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag("wave_canvas_boundary_badge")
        .assertIsDisplayed()
        .assertTextEquals(bc.label)
    }
  }

  @Test
  fun test03_boundarySwitchResetsTimeHistoryAndClampsZeroModeSafely() {
    val controller = WaveController()
    assertTrue(controller.setBoundaryConditions(WaveBoundaryConditions.FREE_FREE))
    assertTrue(
      controller.applyParameters(
        nextProfileType = WaveProfileType.STANDING_MODE,
        nextModeNumber = 0,
        amplitudeM = 0.05,
      ),
    )
    assertEquals(0, controller.uiState.value.modeNumber)
    assertEquals(0..controller.engine.parameters.segmentCount, controller.uiState.value.validModeRange)

    // Verify p = 0 uniform translation metadata has no NaN and infinite period.
    val zeroInfo = controller.uiState.value.standingModeInfo
    assertNotNull(zeroInfo)
    assertEquals(0, zeroInfo!!.modeNumber)
    assertEquals(0.0, zeroInfo.omegaRadS, 0.0)
    assertEquals(0.0, zeroInfo.frequencyHz, 0.0)
    assertTrue(zeroInfo.periodSeconds.isInfinite() && zeroInfo.periodSeconds > 0.0)

    // Advance time & probe history so we confirm boundary switch resets them cleanly.
    controller.start()
    assertTrue(controller.stepExplicit(0.01))
    assertTrue(controller.stepExplicit(0.01))
    assertTrue(controller.engine.simulationTime > 0.0)
    assertTrue(controller.probeBuffer.size > 1)

    // Switching to FIXED–FIXED must clamp mode 0 -> 1 and reset simulation clock & probe history.
    assertTrue(controller.setBoundaryConditions(WaveBoundaryConditions.FIXED_FIXED))
    assertEquals(1, controller.uiState.value.modeNumber)
    assertEquals(0.0, controller.engine.simulationTime, 0.0)
    assertEquals(0L, controller.engine.stepCount)
    assertEquals(ShmPlaybackState.READY, controller.uiState.value.playbackState)
    assertEquals(1, controller.probeBuffer.size)
    assertEquals(0.0, controller.probeBuffer.timeAt(0), 0.0)
    assertTrue(controller.uiState.value.standingModeInfo!!.omegaRadS > 0.0)
    assertTrue(controller.uiState.value.standingModeInfo!!.periodSeconds.isFinite())

    // Also confirm switching from FREE–FREE p=0 to FIXED–FREE clamps to p=1.
    assertTrue(controller.setBoundaryConditions(WaveBoundaryConditions.FREE_FREE))
    assertTrue(controller.applyParameters(nextModeNumber = 0))
    assertTrue(controller.setLeftEndCondition(WaveEndCondition.FIXED))
    assertEquals(WaveBoundaryConditions.FIXED_FREE, controller.uiState.value.boundaryConditions)
    assertEquals(1, controller.uiState.value.modeNumber)
  }

  @Test
  fun test04_freeFreeZeroModeRendersCleanlyInProfileAndMeasurementsCards() {
    val controller = WaveController()
    assertTrue(controller.setBoundaryConditions(WaveBoundaryConditions.FREE_FREE))
    assertTrue(
      controller.applyParameters(
        nextProfileType = WaveProfileType.STANDING_MODE,
        nextModeNumber = 0,
        amplitudeM = 0.05,
      ),
    )

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val state by controller.uiState.collectAsState()
      FieldLabTheme {
        WaveProfileSelectorCard(
          uiState = state,
          onSelectProfile = controller::selectProfile,
          onAmplitudeChange = { controller.applyParameters(amplitudeM = it) },
          onCenterFractionChange = { controller.applyParameters(centerFraction = it) },
          onWidthChange = { controller.applyParameters(widthM = it) },
          onModeNumberChange = { controller.applyParameters(nextModeNumber = it) },
        )
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("p = 0 (translation)").assertIsDisplayed()
    composeTestRule.onNodeWithText("ω0 = 0.00 rad/s").assertIsDisplayed()
    composeTestRule.onNodeWithText("T0 = ∞").assertIsDisplayed()
  }

  @Test
  fun test05_renderBufferShowsFreeEndpointsMovingAndFixedEndpointsZero() {
    val configs = listOf(
      WaveBoundaryConditions.FIXED_FIXED,
      WaveBoundaryConditions.FREE_FREE,
      WaveBoundaryConditions.FIXED_FREE,
      WaveBoundaryConditions.FREE_FIXED,
    )
    for (bc in configs) {
      val controller = WaveController()
      assertTrue(controller.setBoundaryConditions(bc))
      assertTrue(
        controller.applyParameters(
          lengthMeters = 2.0,
          tensionNewtons = 25.0,
          linearDensityKgPerM = 0.25,
          gridPointCount = 101,
          nextProfileType = WaveProfileType.GAUSSIAN_PULSE,
          amplitudeM = 0.04,
          centerFraction = 0.5,
          widthM = 0.08,
        ),
      )

      var maxLeft = 0.0
      var maxRight = 0.0
      val last = controller.engine.gridPointCount - 1
      repeat(140) {
        assertTrue(controller.stepExplicit(0.001))
        val buf = controller.renderDisplacementBuffer
        if (bc.left == WaveEndCondition.FIXED) {
          assertEquals("Left render sample must stay 0 for ${bc.label}", 0.0, buf[0], 0.0)
        } else {
          maxLeft = maxOf(maxLeft, abs(buf[0]))
        }
        if (bc.right == WaveEndCondition.FIXED) {
          assertEquals("Right render sample must stay 0 for ${bc.label}", 0.0, buf[last], 0.0)
        } else {
          maxRight = maxOf(maxRight, abs(buf[last]))
        }
      }
      if (bc.left == WaveEndCondition.FREE) {
        assertTrue("Expected moving free left endpoint in render buffer for ${bc.label}", maxLeft > 0.02)
      }
      if (bc.right == WaveEndCondition.FREE) {
        assertTrue("Expected moving free right endpoint in render buffer for ${bc.label}", maxRight > 0.02)
      }
    }
  }

  @Test
  fun test06_boundaryConditionControlsReflectedPulseSignInController() {
    val controller = WaveController()
    // Fixed–Fixed produces negative (inverted) reflected pulse at probe node 70 (x=1.4m).
    assertTrue(
      controller.applyParameters(
        lengthMeters = 2.0,
        tensionNewtons = 25.0,
        linearDensityKgPerM = 0.25,
        gridPointCount = 101,
        nextProfileType = WaveProfileType.GAUSSIAN_PULSE,
        amplitudeM = 0.04,
        centerFraction = 0.5,
        widthM = 0.08,
        nextBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
      ),
    )
    controller.setProbeIndex(70)
    var minFixed = 0.0
    repeat(170) {
      assertTrue(controller.stepExplicit(0.001))
      if (controller.engine.simulationTime >= 0.12) {
        minFixed = minOf(minFixed, controller.uiState.value.probeDisplacementMeters)
      }
    }
    assertTrue("Expected inverted pulse at fixed right reflection, got $minFixed", minFixed < -0.016)

    // Switch to Free–Free -> upright (non-inverted) reflected pulse at the same probe node.
    assertTrue(controller.setBoundaryConditions(WaveBoundaryConditions.FREE_FREE))
    assertFalse(controller.uiState.value.boundaryConditions == WaveBoundaryConditions.FIXED_FIXED)
    var minFree = Double.POSITIVE_INFINITY
    var maxFree = Double.NEGATIVE_INFINITY
    repeat(170) {
      assertTrue(controller.stepExplicit(0.001))
      if (controller.engine.simulationTime >= 0.12) {
        val y = controller.uiState.value.probeDisplacementMeters
        minFree = minOf(minFree, y)
        maxFree = maxOf(maxFree, y)
      }
    }
    assertTrue("Expected upright pulse at free right reflection, got max=$maxFree", maxFree > 0.016)
    assertTrue("Expected non-negative pulse after free reflection, got min=$minFree", minFree > -0.002)
  }
}
