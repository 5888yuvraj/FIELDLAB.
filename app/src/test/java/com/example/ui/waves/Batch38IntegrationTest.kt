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
class Batch38IntegrationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun assertCurriculumConceptLaunchesMode(
    conceptId: String,
    groupCode: String,
    expectedMode: OscillationsMode,
    expectedContentTag: String,
  ) {
    val mapping = CurriculumImplementationRegistry.mappingFor(conceptId)
      ?: throw AssertionError("Missing registry mapping for $conceptId")
    val target = mapping.launchTarget as CurriculumLaunchTarget.Oscillations
    assertEquals(expectedMode, target.mode)

    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("W", groupCode)))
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
  fun launchW61_opensPhaseVelocityContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W61",
      groupCode = "W-C",
      expectedMode = OscillationsMode.PHASE_VELOCITY,
      expectedContentTag = "w42_phase_velocity_mode_content",
    )

  @Test
  fun launchW62_opensDispersionContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W62",
      groupCode = "W-C",
      expectedMode = OscillationsMode.DISPERSION,
      expectedContentTag = "w43_dispersion_mode_content",
    )

  @Test
  fun launchW64_opensSpeedOfSoundContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W64",
      groupCode = "W-D",
      expectedMode = OscillationsMode.SPEED_OF_SOUND,
      expectedContentTag = "w44_speed_of_sound_mode_content",
    )

  @Test
  fun launchW65_opensSoundIntensityContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W65",
      groupCode = "W-D",
      expectedMode = OscillationsMode.SOUND_INTENSITY,
      expectedContentTag = "w45_sound_intensity_mode_content",
    )

  @Test
  fun launchW66_opensSoundPressureContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W66",
      groupCode = "W-D",
      expectedMode = OscillationsMode.SOUND_PRESSURE,
      expectedContentTag = "w46_sound_pressure_mode_content",
    )
}
