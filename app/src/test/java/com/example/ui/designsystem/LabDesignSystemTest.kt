package com.example.ui.designsystem

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
class LabDesignSystemTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun tokensMatchPrecisionBenchSpecAndReadabilityFloors() {
    val t = PrecisionBenchDarkTokens
    assertEquals(Color(0xFF22D3EE), t.colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM))
    assertEquals(Color(0xFF38BDF8), t.colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES))
    assertEquals(Color(0xFFFBBF24), t.colors.branches.accentFor(LabBranchId.ACOUSTICS))

    assertEquals(8.dp, t.spacing.xs)
    assertEquals(16.dp, t.spacing.md)
    assertEquals(12.dp, t.shapes.controlRadius)
    assertEquals(16.dp, t.shapes.cardRadius)
    assertTrue(t.spacing.minTouchTarget >= 48.dp)

    assertEquals("tnum", t.typography.telemetryValue.fontFeatureSettings)
    assertEquals("tnum", t.typography.telemetryCompact.fontFeatureSettings)
    assertEquals("tnum", t.typography.equation.fontFeatureSettings)
    assertTrue(t.typography.microLabel.fontSize >= 11.sp)
    assertTrue(t.typography.badge.fontSize >= 11.sp)
    assertTrue(t.typography.bodySecondary.fontSize >= 11.sp)
  }

  @Test
  fun foundationalComponentsRenderInteractAndMeetTouchTargetMinimums() {
    var selectedPreset by mutableStateOf(false)
    var eqExpanded by mutableStateOf(false)

    composeTestRule.setContent {
      FieldLabTheme {
        Column(modifier = Modifier.padding(LabTokens.spacing.md)) {
          LabSectionHeader(
            title = "Wave Lab",
            subtitle = "Interactive bench",
            trailing = {
              LabStatusBadge(label = "READY", kind = LabStatusKind.READY, testTag = "ds_badge")
            },
            testTag = "ds_header",
          )
          LabSurface(testTag = "ds_surface") {
            Text("Content", color = LabTokens.colors.textPrimary)
          }
          LabMetricTile(
            label = "Wavelength",
            value = "0.55",
            unit = "m",
            accentColor = LabTokens.colors.branches.oscillationsWaves,
            testTag = "ds_metric",
          )
          LabPresetChip(
            label = "Brewster",
            selected = selectedPreset,
            onClick = { selectedPreset = !selectedPreset },
            testTag = "ds_chip",
          )
          LabEquationCard(
            label = "Brewster's law",
            formula = "tan θ_B = n₂ / n₁",
            explanation = "Non-magnetic dielectrics",
            collapsible = true,
            expanded = eqExpanded,
            onToggleExpanded = { eqExpanded = !eqExpanded },
            testTag = "ds_equation",
            toggleTestTag = "ds_equation_toggle",
          )
        }
      }
    }

    composeTestRule.onNodeWithTag("ds_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ds_badge").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ds_surface").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ds_metric").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ds_chip").assertHeightIsAtLeast(48.dp).performClick()
    composeTestRule.onNodeWithTag("ds_chip").assertIsSelected()

    composeTestRule.onNodeWithText("tan θ_B = n₂ / n₁").assertDoesNotExist()
    composeTestRule.onNodeWithTag("ds_equation_toggle").assertHeightIsAtLeast(48.dp).performClick()
    composeTestRule.onNodeWithText("tan θ_B = n₂ / n₁").assertIsDisplayed()
  }
}
