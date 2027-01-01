package com.example.ui.waves

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.curriculum.CurriculumImplementationRegistry
import com.example.curriculum.CurriculumImplementationStatus
import com.example.curriculum.CurriculumLaunchTarget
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
class Batch40IntegrationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun registryMapsAllTenBatch40ConceptsAndPreservesW70AndW80() {
    val expected = mapOf(
      "W73" to OscillationsMode.MOVING_OBSERVER_DOPPLER,
      "W74" to OscillationsMode.BOTH_MOVING_DOPPLER,
      "W75" to OscillationsMode.SONIC_BOOM,
      "W76" to OscillationsMode.ECHOES,
      "W77" to OscillationsMode.REVERBERATION,
      "W78" to OscillationsMode.AIR_COLUMN_RESONANCE,
      "W79" to OscillationsMode.ORGAN_PIPES,
      "W81" to OscillationsMode.MUSICAL_INSTRUMENTS,
      "W82" to OscillationsMode.ULTRASOUND,
      "W83" to OscillationsMode.INFRASOUND,
    )
    expected.forEach { (id, mode) ->
      val mapping = CurriculumImplementationRegistry.mappingFor(id)
      assertNotNull("Missing mapping for $id", mapping)
      assertEquals(CurriculumLaunchTarget.Oscillations(mode), mapping!!.launchTarget)
    }

    // W80 remains mapped to STRING_WAVES and W70 now maps READY to ACOUSTIC_BEATS.
    val w80 = CurriculumImplementationRegistry.mappingFor("W80")!!
    assertEquals(OscillationsMode.STRING_WAVES, (w80.launchTarget as CurriculumLaunchTarget.Oscillations).mode)
    val w70 = CurriculumImplementationRegistry.mappingFor("W70")
    assertNotNull("Expected READY mapping for W70", w70)
    assertEquals(CurriculumImplementationStatus.READY, w70!!.status)
    assertEquals(CurriculumLaunchTarget.Oscillations(OscillationsMode.ACOUSTIC_BEATS), w70.launchTarget)
  }

  private fun assertModeRenders(mode: OscillationsMode, contentTag: String) {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsScreen(
          initialMode = mode,
          launchKey = "test_${mode.name}",
        )
      }
    }
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
    composeTestRule.onNodeWithTag(contentTag).assertIsDisplayed()
  }

  @Test
  fun w52_movingObserverRenders() {
    assertModeRenders(OscillationsMode.MOVING_OBSERVER_DOPPLER, "w52_moving_observer_mode_content")
  }

  @Test
  fun w53_bothMovingRenders() {
    assertModeRenders(OscillationsMode.BOTH_MOVING_DOPPLER, "w53_both_moving_mode_content")
  }

  @Test
  fun w54_sonicBoomRenders() {
    assertModeRenders(OscillationsMode.SONIC_BOOM, "w54_sonic_boom_mode_content")
  }

  @Test
  fun w55_echoesRenders() {
    assertModeRenders(OscillationsMode.ECHOES, "w55_echoes_mode_content")
  }

  @Test
  fun w56_reverberationRenders() {
    assertModeRenders(OscillationsMode.REVERBERATION, "w56_reverberation_mode_content")
  }

  @Test
  fun w57_airColumnResonanceRenders() {
    assertModeRenders(OscillationsMode.AIR_COLUMN_RESONANCE, "w57_air_column_mode_content")
  }

  @Test
  fun w58_organPipesRenders() {
    assertModeRenders(OscillationsMode.ORGAN_PIPES, "w58_organ_pipes_mode_content")
  }

  @Test
  fun w59_musicalInstrumentsRenders() {
    assertModeRenders(OscillationsMode.MUSICAL_INSTRUMENTS, "w59_musical_instruments_mode_content")
  }

  @Test
  fun w60_ultrasoundRenders() {
    assertModeRenders(OscillationsMode.ULTRASOUND, "w60_ultrasound_mode_content")
  }

  @Test
  fun w61_infrasoundRenders() {
    assertModeRenders(OscillationsMode.INFRASOUND, "w61_infrasound_mode_content")
  }
}
