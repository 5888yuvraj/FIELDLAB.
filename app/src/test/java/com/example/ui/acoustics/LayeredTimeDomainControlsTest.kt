package com.example.ui.acoustics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.ui.theme.FieldLabTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class LayeredTimeDomainControlsTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun baseUiState(
    playbackState: LayeredTimeDomainPlaybackState = LayeredTimeDomainPlaybackState.READY,
    speed: LayeredTimeDomainSimulationSpeed = LayeredTimeDomainSimulationSpeed.DEFAULT,
    simulationTimeSeconds: Double = 0.0,
    stepCount: Long = 0L,
    lastCourantNumber: Double = 0.0,
    lastSubsteps: Int = 0,
    numericalWarning: String? = null,
    errorMessage: String? = null,
    validationIssues: List<LayeredTimeDomainValidationIssue> = emptyList(),
  ): LayeredTimeDomainUiState =
    LayeredTimeDomainUiState.initial(
      configuration = LayeredTimeDomainDefaults.defaultConfiguration(),
      simulationSpeed = speed,
    ).copy(
      playbackState = playbackState,
      simulationTimeSeconds = simulationTimeSeconds,
      stepCount = stepCount,
      lastCourantNumber = lastCourantNumber,
      lastSubsteps = lastSubsteps,
      numericalWarning = numericalWarning,
      errorMessage = errorMessage,
      validationIssues = validationIssues,
    )

  private fun contentDescriptionOf(tag: String): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = false)
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString(" ")

  @Test
  fun readyState_enablesPlayStepResetAndDisablesPauseResume() {
    val state = baseUiState(playbackState = LayeredTimeDomainPlaybackState.READY)
    composeTestRule.setContent {
      FieldLabTheme {
        LayeredTimeDomainPlaybackControls(
          uiState = state,
          onStart = {},
          onPause = {},
          onResume = {},
          onStepSingle = {},
          onReset = {},
          onSelectPlaybackSpeed = {},
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_playback_state").assertTextContains("READY")
    composeTestRule.onNodeWithTag("layered_td_play_button").assertIsEnabled()
    composeTestRule.onNodeWithTag("layered_td_pause_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_resume_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_step_button").assertIsEnabled()
    composeTestRule.onNodeWithTag("layered_td_reset_button").assertIsEnabled()
  }

  @Test
  fun runningState_enablesPauseResetAndDisablesPlayResumeStep() {
    val state = baseUiState(playbackState = LayeredTimeDomainPlaybackState.RUNNING)
    composeTestRule.setContent {
      FieldLabTheme {
        LayeredTimeDomainPlaybackControls(
          uiState = state,
          onStart = {},
          onPause = {},
          onResume = {},
          onStepSingle = {},
          onReset = {},
          onSelectPlaybackSpeed = {},
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_playback_state").assertTextContains("RUNNING")
    composeTestRule.onNodeWithTag("layered_td_play_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_pause_button").assertIsEnabled()
    composeTestRule.onNodeWithTag("layered_td_resume_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_step_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_reset_button").assertIsEnabled()
  }

  @Test
  fun pausedState_enablesResumeStepResetAndDisablesPlayPause() {
    val state = baseUiState(playbackState = LayeredTimeDomainPlaybackState.PAUSED)
    composeTestRule.setContent {
      FieldLabTheme {
        LayeredTimeDomainPlaybackControls(
          uiState = state,
          onStart = {},
          onPause = {},
          onResume = {},
          onStepSingle = {},
          onReset = {},
          onSelectPlaybackSpeed = {},
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_playback_state").assertTextContains("PAUSED")
    composeTestRule.onNodeWithTag("layered_td_play_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_pause_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_resume_button").assertIsEnabled()
    composeTestRule.onNodeWithTag("layered_td_step_button").assertIsEnabled()
    composeTestRule.onNodeWithTag("layered_td_reset_button").assertIsEnabled()
  }

  @Test
  fun transportCallbacks_fireForPlayPauseResumeStepAndReset() {
    var starts = 0
    var pauses = 0
    var resumes = 0
    var steps = 0
    var resets = 0
    var state by mutableStateOf(baseUiState(playbackState = LayeredTimeDomainPlaybackState.READY))

    composeTestRule.setContent {
      FieldLabTheme {
        LayeredTimeDomainPlaybackControls(
          uiState = state,
          onStart = {
            starts++
            state = state.copy(playbackState = LayeredTimeDomainPlaybackState.RUNNING)
          },
          onPause = {
            pauses++
            state = state.copy(playbackState = LayeredTimeDomainPlaybackState.PAUSED)
          },
          onResume = {
            resumes++
            state = state.copy(playbackState = LayeredTimeDomainPlaybackState.RUNNING)
          },
          onStepSingle = {
            steps++
            state = state.copy(playbackState = LayeredTimeDomainPlaybackState.PAUSED)
          },
          onReset = {
            resets++
            state = state.copy(playbackState = LayeredTimeDomainPlaybackState.READY)
          },
          onSelectPlaybackSpeed = {},
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_play_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, starts)

    composeTestRule.onNodeWithTag("layered_td_pause_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, pauses)

    composeTestRule.onNodeWithTag("layered_td_step_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, steps)

    composeTestRule.onNodeWithTag("layered_td_resume_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, resumes)

    composeTestRule.onNodeWithTag("layered_td_reset_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, resets)
    composeTestRule.onNodeWithTag("layered_td_playback_state").assertTextContains("READY")
  }

  @Test
  fun playbackSpeedPresets_displayAllFiveOptionsShowCurrentAndInvokeCallback() {
    val selectedSpeeds = mutableListOf<LayeredTimeDomainSimulationSpeed>()
    var state by mutableStateOf(baseUiState())

    composeTestRule.setContent {
      FieldLabTheme {
        LayeredTimeDomainPlaybackControls(
          uiState = state,
          onStart = {},
          onPause = {},
          onResume = {},
          onStepSingle = {},
          onReset = {},
          onSelectPlaybackSpeed = { speed ->
            selectedSpeeds.add(speed)
            state = state.copy(simulationSpeed = speed)
          },
        )
      }
    }
    composeTestRule.waitForIdle()

    // Default must be 1.0x.
    composeTestRule.onNodeWithTag("layered_td_speed_current").assertTextContains("1.0x")
    composeTestRule.onNodeWithTag("layered_td_speed_1_0").assertIsSelected()
    composeTestRule.onNodeWithTag("layered_td_speed_0_25").assertIsNotSelected()

    val expectedTagsAndLabels = listOf(
      "layered_td_speed_0_25" to (0.25 to "0.25x"),
      "layered_td_speed_0_5" to (0.5 to "0.5x"),
      "layered_td_speed_1_0" to (1.0 to "1.0x"),
      "layered_td_speed_1_5" to (1.5 to "1.5x"),
      "layered_td_speed_2_0" to (2.0 to "2.0x"),
    )
    expectedTagsAndLabels.forEach { (tag, pair) ->
      val (mult, label) = pair
      composeTestRule.onNodeWithTag(tag).performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(tag).assertIsSelected()
      composeTestRule.onNodeWithTag("layered_td_speed_current").assertTextContains(label)
      assertEquals(mult, selectedSpeeds.last().multiplier, 0.0)
    }
    assertEquals(LayeredTimeDomainSimulationSpeed.PRESETS, selectedSpeeds)
  }

  @Test
  fun transitioningState_disablesAllControlsAndShowsUpdatingBadge() {
    var clicks = 0
    val state = baseUiState(playbackState = LayeredTimeDomainPlaybackState.PAUSED)

    composeTestRule.setContent {
      FieldLabTheme {
        LayeredTimeDomainPlaybackControls(
          uiState = state,
          onStart = { clicks++ },
          onPause = { clicks++ },
          onResume = { clicks++ },
          onStepSingle = { clicks++ },
          onReset = { clicks++ },
          onSelectPlaybackSpeed = { clicks++ },
          isTransitioning = true,
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_transition_badge").assertIsDisplayed()
    composeTestRule.onNodeWithTag("layered_td_play_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_pause_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_resume_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_step_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_reset_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_speed_0_25").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("layered_td_speed_2_0").assertIsNotEnabled()
    assertEquals(0, clicks)
  }

  @Test
  fun telemetryReadouts_displayActualTimeStepsCflSubstepsAndMaxDt() {
    val state = baseUiState(
      playbackState = LayeredTimeDomainPlaybackState.PAUSED,
      simulationTimeSeconds = 0.00125,
      stepCount = 42L,
      lastCourantNumber = 0.742,
      lastSubsteps = 3,
    )
    composeTestRule.setContent {
      FieldLabTheme {
        LayeredTimeDomainPlaybackControls(
          uiState = state,
          onStart = {},
          onPause = {},
          onResume = {},
          onStepSingle = {},
          onReset = {},
          onSelectPlaybackSpeed = {},
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_ctrl_time").assertTextContains("0.00125 s", substring = true)
    composeTestRule.onNodeWithTag("layered_td_ctrl_steps").assertTextContains("42", substring = true)
    composeTestRule.onNodeWithTag("layered_td_ctrl_cfl").assertTextContains("0.742", substring = true)
    composeTestRule.onNodeWithTag("layered_td_ctrl_cfl").assertTextContains("0.900", substring = true)
    composeTestRule.onNodeWithTag("layered_td_ctrl_substeps").assertTextContains("3 / 256", substring = true)
    composeTestRule.onNodeWithTag("layered_td_ctrl_max_dt").assertTextContains("s", substring = true)
    composeTestRule.onNodeWithTag("layered_td_pacing_caption").assertTextContains("0.0020 s_phys/s_wall", substring = true)
  }

  @Test
  fun validationWarningsAndErrors_displayCleanlyWithMergedSemantics() {
    val state = baseUiState(
      playbackState = LayeredTimeDomainPlaybackState.PAUSED,
      numericalWarning = "CFL limit paused playback safely.",
      errorMessage = "Invalid playback multiplier rejected.",
      validationIssues = listOf(
        LayeredTimeDomainValidationIssue("simulationSpeed", "Must be in 0.25..2.0."),
      ),
    )
    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          LayeredTimeDomainPlaybackControls(
            uiState = state,
            onStart = {},
            onPause = {},
            onResume = {},
            onStepSingle = {},
            onReset = {},
            onSelectPlaybackSpeed = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_ctrl_warning")
      .assertTextContains("CFL limit paused playback safely.", substring = true)
    composeTestRule.onNodeWithTag("layered_td_ctrl_error")
      .assertTextContains("Invalid playback multiplier rejected.", substring = true)
    composeTestRule.onNodeWithTag("layered_td_ctrl_validation_issues")
      .assertTextContains("simulationSpeed", substring = true)
      .assertTextContains("Must be in 0.25..2.0.", substring = true)
  }

  @Test
  fun controllerConnectedCard_drivesRealControllerWithoutDuplicatingState() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val controller = LayeredTimeDomainController(
      coroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
      computeDispatcher = dispatcher,
      mainDispatcher = dispatcher,
    )
    try {
      composeTestRule.setContent {
        FieldLabTheme {
          LayeredTimeDomainPlaybackControlsCard(controller = controller)
        }
      }
      composeTestRule.waitForIdle()

      assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)
      composeTestRule.onNodeWithTag("layered_td_speed_1_5").performClick()
      composeTestRule.waitForIdle()
      assertEquals(1.5, controller.uiState.value.simulationSpeed.multiplier, 0.0)

      composeTestRule.onNodeWithTag("layered_td_step_button").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)
      assertEquals(1L, controller.uiState.value.stepCount)

      composeTestRule.onNodeWithTag("layered_td_resume_button").performClick()
      composeTestRule.waitForIdle()
      assertEquals(LayeredTimeDomainPlaybackState.RUNNING, controller.uiState.value.playbackState)

      composeTestRule.onNodeWithTag("layered_td_pause_button").performClick()
      composeTestRule.waitForIdle()
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)

      composeTestRule.onNodeWithTag("layered_td_reset_button").performClick()
      composeTestRule.waitForIdle()
      assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)
      assertEquals(0L, controller.uiState.value.stepCount)
      assertEquals(1.5, controller.uiState.value.simulationSpeed.multiplier, 0.0)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun narrowScreenComposition_rendersAllControlsWithValidBoundsAndNoCrash() {
    val state = baseUiState(playbackState = LayeredTimeDomainPlaybackState.PAUSED)
    composeTestRule.setContent {
      FieldLabTheme {
        Box(modifier = Modifier.width(320.dp)) {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            LayeredTimeDomainPlaybackControls(
              uiState = state,
              onStart = {},
              onPause = {},
              onResume = {},
              onStepSingle = {},
              onReset = {},
              onSelectPlaybackSpeed = {},
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    listOf(
      "layered_td_play_button",
      "layered_td_pause_button",
      "layered_td_resume_button",
      "layered_td_step_button",
      "layered_td_reset_button",
      "layered_td_speed_0_25",
      "layered_td_speed_0_5",
      "layered_td_speed_1_0",
      "layered_td_speed_1_5",
      "layered_td_speed_2_0",
    ).forEach { tag ->
      val bounds = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
      assertTrue("Control $tag must have non-zero width on 320dp screen", bounds.width > 0f)
      assertTrue("Control $tag must have non-zero height on 320dp screen", bounds.height > 0f)
    }
  }

  @Test
  fun accessibilitySemantics_exposeStateRolesDescriptionsAndDestructiveReset() {
    val state = baseUiState(playbackState = LayeredTimeDomainPlaybackState.READY)
    composeTestRule.setContent {
      FieldLabTheme {
        LayeredTimeDomainPlaybackControls(
          uiState = state,
          onStart = {},
          onPause = {},
          onResume = {},
          onStepSingle = {},
          onReset = {},
          onSelectPlaybackSpeed = {},
        )
      }
    }
    composeTestRule.waitForIdle()

    assertTrue(contentDescriptionOf("layered_td_playback_state").contains("READY"))
    assertTrue(contentDescriptionOf("layered_td_play_button").contains("Start playback"))
    assertTrue(contentDescriptionOf("layered_td_reset_button").contains("destructive"))
    assertTrue(contentDescriptionOf("layered_td_speed_1_0").contains("1.0x"))
    assertTrue(contentDescriptionOf("layered_td_speed_current").contains("1.0x"))
  }

  @Test
  fun controlsDoNotMutateSuppliedUiState() {
    val state = baseUiState(
      playbackState = LayeredTimeDomainPlaybackState.PAUSED,
      speed = LayeredTimeDomainSimulationSpeed(0.5),
      simulationTimeSeconds = 0.002,
      stepCount = 10L,
      lastCourantNumber = 0.5,
      lastSubsteps = 2,
    )
    val snapshotCopy = state.copy()

    composeTestRule.setContent {
      FieldLabTheme {
        LayeredTimeDomainPlaybackControls(
          uiState = state,
          onStart = {},
          onPause = {},
          onResume = {},
          onStepSingle = {},
          onReset = {},
          onSelectPlaybackSpeed = {},
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("layered_td_resume_button").performClick()
    composeTestRule.onNodeWithTag("layered_td_speed_2_0").performClick()
    composeTestRule.onNodeWithTag("layered_td_reset_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(snapshotCopy, state)
  }
}
