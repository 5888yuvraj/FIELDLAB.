package com.example.ui.waves

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.FieldLabRoot
import com.example.curriculum.CurriculumImplementationRegistry
import com.example.curriculum.CurriculumImplementationStatus
import com.example.curriculum.CurriculumLaunchTarget
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class Batch39IntegrationTest {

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

    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum("W", "W-D")))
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
  fun w70_mapsReadyToAcousticBeats() {
    val mapping = CurriculumImplementationRegistry.mappingFor("W70")
    assertNotNull("Expected READY mapping for W70", mapping)
    assertEquals(CurriculumImplementationStatus.READY, mapping!!.status)
    assertEquals(
      CurriculumLaunchTarget.Oscillations(mode = OscillationsMode.ACOUSTIC_BEATS),
      mapping.launchTarget,
    )
  }

  @Test
  fun launchW67_opensDecibelScaleContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W67",
      expectedMode = OscillationsMode.DECIBEL_SCALE,
      expectedContentTag = "w47_decibel_scale_mode_content",
    )

  @Test
  fun launchW68_opensPitchFrequencyContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W68",
      expectedMode = OscillationsMode.PITCH_FREQUENCY,
      expectedContentTag = "w48_pitch_frequency_mode_content",
    )

  @Test
  fun launchW69_opensTimbreHarmonicsContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W69",
      expectedMode = OscillationsMode.TIMBRE_HARMONICS,
      expectedContentTag = "w49_timbre_harmonics_mode_content",
    )

  @Test
  fun launchW71_opensDopplerEffectContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W71",
      expectedMode = OscillationsMode.DOPPLER_EFFECT,
      expectedContentTag = "w50_doppler_effect_mode_content",
    )

  @Test
  fun launchW72_opensMovingSourceDopplerContent() =
    assertCurriculumConceptLaunchesMode(
      conceptId = "W72",
      expectedMode = OscillationsMode.MOVING_SOURCE_DOPPLER,
      expectedContentTag = "w51_moving_source_mode_content",
    )
}
