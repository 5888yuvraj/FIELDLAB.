package com.example.ui.waves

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
class Batch41IntegrationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun registryMapsW85ThroughW94AndPreservesSkippedConcepts() {
    val expected = mapOf(
      "W85" to OscillationsMode.SOUND_INSULATION,
      "W86" to OscillationsMode.ARCHITECTURAL_ACOUSTICS,
      "W87" to OscillationsMode.GAS_SHOCK_WAVES,
      "W88" to OscillationsMode.FOURIER_ANALYSIS,
      "W89" to OscillationsMode.MULTI_D_SUPERPOSITION,
      "W90" to OscillationsMode.NONLINEAR_WAVES,
      "W91" to OscillationsMode.SOLITONS,
      "W92" to OscillationsMode.KDV_EQUATION,
      "W93" to OscillationsMode.WAVE_TURBULENCE,
      "W94" to OscillationsMode.COUPLED_WAVE_SYSTEMS,
    )

    expected.forEach { (id, mode) ->
      val mapping = CurriculumImplementationRegistry.mappingFor(id)
      requireNotNull(mapping) { "Missing registry mapping for $id" }
      assertEquals(CurriculumImplementationStatus.READY, mapping.status)
      assertTrue(mapping.launchTarget is CurriculumLaunchTarget.Oscillations)
      assertEquals(mode, (mapping.launchTarget as CurriculumLaunchTarget.Oscillations).mode)
    }

    // Formerly skipped W-D concepts now have authoritative READY mappings.
    val w70 = CurriculumImplementationRegistry.mappingFor("W70")
    requireNotNull(w70) { "Missing registry mapping for W70" }
    assertEquals(CurriculumImplementationStatus.READY, w70.status)
    assertEquals(CurriculumLaunchTarget.Oscillations(OscillationsMode.ACOUSTIC_BEATS), w70.launchTarget)

    val w84 = CurriculumImplementationRegistry.mappingFor("W84")
    requireNotNull(w84) { "Missing registry mapping for W84" }
    assertEquals(CurriculumImplementationStatus.READY, w84.status)
    assertEquals(CurriculumLaunchTarget.Oscillations(OscillationsMode.ACOUSTIC_INTERFERENCE), w84.launchTarget)

    // W80 remains mapped to existing String Waves experience.
    val w80 = CurriculumImplementationRegistry.mappingFor("W80")
    requireNotNull(w80)
    assertEquals(OscillationsMode.STRING_WAVES, (w80.launchTarget as CurriculumLaunchTarget.Oscillations).mode)
  }

  @Test
  fun allTenBatch41ModesRenderWithExpectedContentTags() {
    val targets = listOf(
      OscillationsMode.SOUND_INSULATION to "w62_sound_insulation_mode_content",
      OscillationsMode.ARCHITECTURAL_ACOUSTICS to "w63_arch_acoustics_mode_content",
      OscillationsMode.GAS_SHOCK_WAVES to "w64_gas_shock_mode_content",
      OscillationsMode.FOURIER_ANALYSIS to "w65_fourier_mode_content",
      OscillationsMode.MULTI_D_SUPERPOSITION to "w66_multi_d_mode_content",
      OscillationsMode.NONLINEAR_WAVES to "w67_nonlinear_mode_content",
      OscillationsMode.SOLITONS to "w68_solitons_mode_content",
      OscillationsMode.KDV_EQUATION to "w69_kdv_mode_content",
      OscillationsMode.WAVE_TURBULENCE to "w70_turbulence_mode_content",
      OscillationsMode.COUPLED_WAVE_SYSTEMS to "w71_coupled_waves_mode_content",
    )

    val activeState = androidx.compose.runtime.mutableStateOf(targets.first())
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
