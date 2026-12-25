package com.example.ui.acoustics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.FieldLabRoot
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import com.example.ui.theme.FieldLabTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class LayeredTimeDomainIntegrationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private class TestLifecycleOwner : LifecycleOwner {
    val registry = LifecycleRegistry(this).apply {
      currentState = Lifecycle.State.RESUMED
    }
    override val lifecycle: Lifecycle get() = registry
  }

  private fun newTdController(dispatcher: kotlinx.coroutines.CoroutineDispatcher): LayeredTimeDomainController =
    LayeredTimeDomainController(
      coroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
      computeDispatcher = dispatcher,
      mainDispatcher = dispatcher,
    )

  private fun clickTab(tag: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
  }

  private fun clickTag(tag: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
  }

  private fun replaceTextTag(tag: String, text: String) {
    composeTestRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.SetText) { setText ->
      setText(AnnotatedString(text))
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
  }

  private fun contentDescriptionOf(tag: String): String =
    composeTestRule.onNodeWithTag(tag, useUnmergedTree = false)
      .fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription]
      .joinToString(" ")

  @Test
  fun defaultExperience_remainsUniformMediumAndTopLevelNavigationPreserved() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot()
      }
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("module_acoustics_tab").performClick()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("acoustics_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("acoustics_exp_uniform_tab").assertIsSelected()
    composeTestRule.onNodeWithTag("acoustic_duct_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("layered_acoustics_content").assertDoesNotExist()
    composeTestRule.onNodeWithTag("layered_td_content").assertDoesNotExist()
  }

  @Test
  fun allThreeExperiences_selectableWithExclusiveSingleActiveFrameLoop() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val uniform = AcousticController()
    val layered = LayeredAcousticController()
    val td = newTdController(dispatcher)
    try {
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          AcousticsScreen(
            controller = uniform,
            layeredController = layered,
            layeredTimeDomainController = td,
          )
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      // Verify tab roles & accessible description on the third tab.
      assertEquals(
        Role.Tab,
        composeTestRule.onNodeWithTag("acoustics_exp_layered_td_tab")
          .fetchSemanticsNode()
          .config[SemanticsProperties.Role],
      )
      assertTrue(contentDescriptionOf("acoustics_exp_layered_td_tab").contains("Time-Domain"))

      // 1. Uniform active only.
      assertTrue(uniform.uiState.value.isFrameLoopActive)
      assertFalse(layered.uiState.value.isFrameLoopActive)
      assertFalse(td.uiState.value.isFrameLoopActive)

      // 2. Layered Media active only.
      clickTab("acoustics_exp_layered_tab")
      composeTestRule.onNodeWithTag("layered_acoustics_content").assertIsDisplayed()
      assertFalse(uniform.uiState.value.isFrameLoopActive)
      assertTrue(layered.uiState.value.isFrameLoopActive)
      assertFalse(td.uiState.value.isFrameLoopActive)

      // 3. Layered Time-Domain active only.
      clickTab("acoustics_exp_layered_td_tab")
      composeTestRule.onNodeWithTag("layered_td_content").assertIsDisplayed()
      composeTestRule.onNodeWithTag("layered_td_visualization").assertIsDisplayed()
      composeTestRule.onNodeWithTag("layered_td_controls_card").assertExists()
      composeTestRule.onNodeWithTag("layered_td_editor_toggle").assertExists()
      // Editor collapsed by default.
      composeTestRule.onNodeWithTag("layered_td_editor_card").assertDoesNotExist()
      assertFalse(uniform.uiState.value.isFrameLoopActive)
      assertFalse(layered.uiState.value.isFrameLoopActive)
      assertTrue(td.uiState.value.isFrameLoopActive)

      // 4. Leaving Layered Time-Domain stops its frame loop.
      clickTab("acoustics_exp_uniform_tab")
      assertTrue(uniform.uiState.value.isFrameLoopActive)
      assertFalse(layered.uiState.value.isFrameLoopActive)
      assertFalse(td.uiState.value.isFrameLoopActive)
    } finally {
      layered.dispose()
      td.dispose()
    }
  }

  @Test
  fun lifecyclePauseAndStop_pausePlaybackWithoutAutoResumeOnReturn() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    val owner = TestLifecycleOwner()
    val showScreen = mutableStateOf(true)
    try {
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          CompositionLocalProvider(LocalLifecycleOwner provides owner) {
            if (showScreen.value) {
              AcousticsScreen(
                layeredTimeDomainController = td,
                initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
              )
            }
          }
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      // Start playback and verify ON_PAUSE pauses without auto-resume.
      assertTrue(td.start())
      assertEquals(LayeredTimeDomainPlaybackState.RUNNING, td.uiState.value.playbackState)
      composeTestRule.runOnUiThread {
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
      }
      composeTestRule.waitForIdle()
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, td.uiState.value.playbackState)

      // Resume, then verify ON_STOP pauses without auto-resume.
      assertTrue(td.resume())
      assertEquals(LayeredTimeDomainPlaybackState.RUNNING, td.uiState.value.playbackState)
      composeTestRule.runOnUiThread {
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
      }
      composeTestRule.waitForIdle()
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, td.uiState.value.playbackState)

      // Return to RESUMED -> must stay PAUSED (no automatic resume).
      composeTestRule.runOnUiThread {
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
      }
      composeTestRule.waitForIdle()
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, td.uiState.value.playbackState)

      // Leaving and returning to the composable also stops loop and never auto-resumes.
      assertTrue(td.resume())
      showScreen.value = false
      Snapshot.sendApplyNotifications()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      assertFalse(td.uiState.value.isFrameLoopActive)
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, td.uiState.value.playbackState)

      showScreen.value = true
      Snapshot.sendApplyNotifications()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      assertTrue(td.uiState.value.isFrameLoopActive)
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, td.uiState.value.playbackState)
    } finally {
      td.dispose()
    }
  }

  @Test
  fun editorCollapseExpand_preservesHoistedDraftAndSharesSameController() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    try {
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          AcousticsScreen(
            layeredTimeDomainController = td,
            initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
          )
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      // Expand editor (collapsed by default).
      composeTestRule.onNodeWithTag("layered_td_editor_card").assertDoesNotExist()
      clickTag("layered_td_editor_toggle")
      composeTestRule.onNodeWithTag("layered_td_editor_card").assertExists()

      // Edit draft density and select interior region 0 (regionIndex = 1 on shared controller).
      clickTag("layered_td_editor_region_interior_0")
      assertEquals(1, td.uiState.value.selectedRegionIndex)

      replaceTextTag("layered_td_editor_field_density", "7.5")
      composeTestRule.onNodeWithTag("layered_td_editor_status").assertTextContains("UNSAVED")

      // Collapse editor -> header reflects UNSAVED draft state.
      clickTag("layered_td_editor_toggle")
      composeTestRule.onNodeWithTag("layered_td_editor_card").assertDoesNotExist()
      composeTestRule.onNodeWithTag("layered_td_editor_toggle").assertTextContains("UNSAVED")

      // Re-expand editor -> draft text & region selection are preserved intact.
      clickTag("layered_td_editor_toggle")
      composeTestRule.onNodeWithTag("layered_td_editor_region_interior_0").assertIsSelected()
      composeTestRule.onNodeWithTag("layered_td_editor_field_density")
        .assertTextContains("7.5")
    } finally {
      td.dispose()
    }
  }

  @Test
  fun visualizationAndController_updateAcrossPlayFramesStepResetAndValidApplyWithoutAutoResume() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    try {
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          AcousticsScreen(
            layeredTimeDomainController = td,
            initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
          )
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithText("READY • step 0", substring = true).assertExists()

      // Play + animation frames drive stepping through the single wired withFrameNanos loop.
      clickTag("layered_td_play_button")
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.mainClock.advanceTimeByFrame()
      advanceUntilIdle()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      assertTrue("Play + frames must advance stepCount", td.uiState.value.stepCount > 0L)
      assertTrue("Play + frames must advance simulation time", td.uiState.value.simulationTimeSeconds > 0.0)
      composeTestRule.onNodeWithText("RUNNING • step ${td.uiState.value.stepCount}", substring = true)
        .assertExists()

      // Pause and Reset via shared playback controls return visualization to READY step 0.
      clickTag("layered_td_pause_button")
      clickTag("layered_td_reset_button")
      assertEquals(0L, td.uiState.value.stepCount)
      assertEquals(0.0, td.uiState.value.simulationTimeSeconds, 0.0)
      composeTestRule.onNodeWithText("READY • step 0", substring = true).assertExists()

      // Single-step via shared playback controls card updates visualization header & telemetry.
      clickTag("layered_td_step_button")
      advanceUntilIdle()
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()
      assertEquals(1L, td.uiState.value.stepCount)
      assertTrue(td.uiState.value.simulationTimeSeconds > 0.0)
      composeTestRule.onNodeWithText("PAUSED • step 1", substring = true).assertExists()

      // Put controller into RUNNING, then apply a valid config edit via Editor.
      assertTrue(td.resume())
      assertEquals(LayeredTimeDomainPlaybackState.RUNNING, td.uiState.value.playbackState)
      val genBefore = td.currentGeneration

      clickTag("layered_td_editor_toggle")
      clickTag("layered_td_editor_region_interior_0")
      replaceTextTag("layered_td_editor_field_density", "6.5")
      clickTag("layered_td_editor_bc_rigid_rigid")
      clickTag("layered_td_editor_apply_button")

      // Same controller replaced atomically: READY, step 0, t = 0, no auto-resume, viz updated.
      assertTrue(td.currentGeneration > genBefore)
      assertEquals(LayeredTimeDomainPlaybackState.READY, td.uiState.value.playbackState)
      assertEquals(0L, td.uiState.value.stepCount)
      assertEquals(0.0, td.uiState.value.simulationTimeSeconds, 0.0)
      assertEquals(6.5, td.uiState.value.parameters.interiorLayers[0].material.densityKgPerM3, 1e-12)
      assertEquals(RelaxationAcousticBoundaryConditions.RIGID_RIGID, td.uiState.value.boundaryConditions)
      composeTestRule.onNodeWithText("READY • step 0", substring = true).assertExists()
      composeTestRule.onNodeWithTag("layered_td_editor_apply_button").assertIsNotEnabled()
    } finally {
      td.dispose()
    }
  }

  @Test
  fun invalidApplyAndRevert_preserveSimulationStateAndDraftCleanly() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val td = newTdController(dispatcher)
    try {
      // Advance simulation once so we can verify active state is preserved on failed Apply.
      td.stepSingle()
      advanceUntilIdle()
      val genBefore = td.currentGeneration
      val configBefore = td.uiState.value.configuration
      val stepsBefore = td.uiState.value.stepCount
      val timeBefore = td.uiState.value.simulationTimeSeconds

      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          AcousticsScreen(
            layeredTimeDomainController = td,
            initialExperience = AcousticsExperience.LAYERED_TIME_DOMAIN,
          )
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      clickTag("layered_td_editor_toggle")
      clickTag("layered_td_editor_region_interior_0")
      replaceTextTag("layered_td_editor_field_density", "-5.0")
      clickTag("layered_td_editor_apply_button")

      composeTestRule.onNodeWithTag("layered_td_editor_validation_summary")
        .assertTextContains("interiorLayers[0].densityKgPerM3", substring = true)

      // Active simulation and committed configuration untouched.
      assertEquals(genBefore, td.currentGeneration)
      assertEquals(configBefore, td.uiState.value.configuration)
      assertEquals(stepsBefore, td.uiState.value.stepCount)
      assertEquals(timeBefore, td.uiState.value.simulationTimeSeconds, 0.0)
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, td.uiState.value.playbackState)

      // Draft retains invalid value even across collapse/expand.
      clickTag("layered_td_editor_toggle")
      composeTestRule.onNodeWithTag("layered_td_editor_toggle").assertTextContains("ISSUES")
      clickTag("layered_td_editor_toggle")
      composeTestRule.onNodeWithTag("layered_td_editor_field_density")
        .assertTextContains("-5.0")

      // Revert restores committed density and clears issues.
      composeTestRule.onNodeWithTag("layered_td_editor_revert_button")
        .assertIsEnabled()
      clickTag("layered_td_editor_revert_button")
      composeTestRule.onNodeWithTag("layered_td_editor_validation_summary").assertDoesNotExist()
      composeTestRule.onNodeWithTag("layered_td_editor_apply_button").assertIsNotEnabled()
      composeTestRule.onNodeWithTag("layered_td_editor_field_density")
        .assertTextContains("4.8")
    } finally {
      td.dispose()
    }
  }

  @Test
  fun threeTabBar_rendersCleanlyAt320dpWidthWithNonZeroBounds() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val uniform = AcousticController()
    val layered = LayeredAcousticController()
    val td = newTdController(dispatcher)
    try {
      composeTestRule.mainClock.autoAdvance = false
      composeTestRule.setContent {
        FieldLabTheme {
          Box(modifier = Modifier.width(320.dp)) {
            AcousticsScreen(
              controller = uniform,
              layeredController = layered,
              layeredTimeDomainController = td,
            )
          }
        }
      }
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.waitForIdle()

      listOf(
        "acoustics_exp_uniform_tab",
        "acoustics_exp_layered_tab",
        "acoustics_exp_layered_td_tab",
      ).forEach { tag ->
        val node = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode()
        assertTrue("Tab $tag must have positive width at 320dp", node.boundsInRoot.width > 0f)
        assertTrue("Tab $tag must have positive height at 320dp", node.boundsInRoot.height > 0f)
      }

      // Ensure third tab is clickable and displays Time-Domain content cleanly at 320dp.
      clickTab("acoustics_exp_layered_td_tab")
      composeTestRule.onNodeWithTag("layered_td_content").assertIsDisplayed()
      composeTestRule.onNodeWithTag("layered_td_visualization").assertIsDisplayed()
    } finally {
      layered.dispose()
      td.dispose()
    }
  }
}
