package com.example.ui.waves

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.curriculum.CurriculumImplementationRegistry
import com.example.curriculum.CurriculumImplementationStatus
import com.example.curriculum.CurriculumLaunchTarget
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class Batch42IntegrationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun registryMapsW95AndW97ThroughW100AndKeepsW96Skipped() {
    val expected = mapOf(
      "W95" to OscillationsMode.EM_WAVE_FUNDAMENTALS,
      "W97" to OscillationsMode.SEISMIC_WAVES,
      "W98" to OscillationsMode.SURFACE_WAVES,
      "W99" to OscillationsMode.PERIODIC_MEDIA,
      "W100" to OscillationsMode.PHONON_LATTICE,
    )

    expected.forEach { (id, mode) ->
      val mapping = CurriculumImplementationRegistry.mappingFor(id)
      requireNotNull(mapping) { "Missing registry mapping for $id" }
      assertEquals(CurriculumImplementationStatus.READY, mapping.status)
      assertTrue(mapping.launchTarget is CurriculumLaunchTarget.Oscillations)
      assertEquals(mode, (mapping.launchTarget as CurriculumLaunchTarget.Oscillations).mode)
    }

    // Formerly skipped W96, W70, and W84 now have authoritative READY mappings.
    val closedTargets = mapOf(
      "W96" to OscillationsMode.MECHANICAL_DISPERSION,
      "W70" to OscillationsMode.ACOUSTIC_BEATS,
      "W84" to OscillationsMode.ACOUSTIC_INTERFERENCE,
    )
    closedTargets.forEach { (id, mode) ->
      val mapping = CurriculumImplementationRegistry.mappingFor(id)
      requireNotNull(mapping) { "Missing registry mapping for $id" }
      assertEquals(CurriculumImplementationStatus.READY, mapping.status)
      assertEquals(CurriculumLaunchTarget.Oscillations(mode), mapping.launchTarget)
    }
  }

  @Test
  fun allFiveBatch42ModesRenderWithExpectedContentTags() {
    val targets = listOf(
      OscillationsMode.EM_WAVE_FUNDAMENTALS to "w95_em_wave_mode_content",
      OscillationsMode.SEISMIC_WAVES to "w97_seismic_mode_content",
      OscillationsMode.SURFACE_WAVES to "w98_surface_waves_mode_content",
      OscillationsMode.PERIODIC_MEDIA to "w99_periodic_media_mode_content",
      OscillationsMode.PHONON_LATTICE to "w100_phonon_lattice_mode_content",
    )

    val activeState = mutableStateOf(targets.first())
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val (mode, _) = activeState.value
      FieldLabTheme {
        OscillationsScreen(
          initialMode = mode,
          launchKey = "test_${mode.name}",
        )
      }
    }

    targets.forEach { target ->
      composeTestRule.runOnIdle { activeState.value = target }
      composeTestRule.waitForIdle()
      repeat(4) { composeTestRule.mainClock.advanceTimeByFrame() }
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(target.second).assertIsDisplayed()
    }
  }
}
