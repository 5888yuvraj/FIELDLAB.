package com.example.ui.waves

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.FieldLabRoot
import com.example.curriculum.CurriculumImplementationRegistry
import com.example.curriculum.CurriculumLaunchTarget
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class Batch37IntegrationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun assertCurriculumConceptLaunchesMode(
    conceptId: String,
    expectedMode: OscillationsMode,
    expectedContentTag: String,
  ) {
    val mapping = CurriculumImplementationRegistry.mappingFor(conceptId)
      ?: throw AssertionError("Missing registry mapping for $conceptId")
    val target = mapping.launchTarget as CurriculumLaunchTarget.Oscillations
    assertEquals(expectedMode, target.mode)

    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("W", "W-C")))
    stack.navigateToTarget(target)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }

    composeTestRule.onNodeWithTag("oscillations_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag(expectedContentTag).assertIsDisplayed()
  }

  @Test
  fun launchW56_opensNodesAntinodesContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W56",
      expectedMode = OscillationsMode.NODES_ANTINODES,
      expectedContentTag = "w37_nodes_antinodes_mode_content",
    )

  @Test
  fun launchW57_opensNormalModesContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W57",
      expectedMode = OscillationsMode.NORMAL_MODES,
      expectedContentTag = "w38_normal_modes_mode_content",
    )

  @Test
  fun launchW58_opensHarmonicsContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W58",
      expectedMode = OscillationsMode.HARMONICS,
      expectedContentTag = "w39_harmonics_mode_content",
    )

  @Test
  fun launchW59_opensWavePacketsContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W59",
      expectedMode = OscillationsMode.WAVE_PACKETS,
      expectedContentTag = "w40_wave_packets_mode_content",
    )

  @Test
  fun launchW60_opensGroupVelocityContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W60",
      expectedMode = OscillationsMode.GROUP_VELOCITY,
      expectedContentTag = "w41_group_velocity_mode_content",
    )
}
