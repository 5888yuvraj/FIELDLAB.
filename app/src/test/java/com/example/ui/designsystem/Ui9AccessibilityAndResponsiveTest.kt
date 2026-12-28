package com.example.ui.designsystem

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.curriculum.CurriculumRepository
import com.example.ui.ElectromagnetismInspectorPanel
import com.example.ui.ElectromagnetismInspectorTab
import com.example.ui.SandboxUiState
import com.example.ui.acoustics.AcousticsExperience
import com.example.ui.acoustics.AcousticsInspectorPanel
import com.example.ui.acoustics.AcousticsInspectorSnapshot
import com.example.ui.acoustics.AcousticsInspectorTab
import com.example.ui.curriculum.CurriculumExplorerScreen
import com.example.ui.theme.FieldLabTheme
import com.example.ui.waves.OscillationsInspectorPanel
import com.example.ui.waves.OscillationsInspectorTab
import com.example.ui.waves.OscillationsMode
import com.example.ui.waves.OscillationsModeBrowserSheet
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class Ui9AccessibilityAndResponsiveTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  private fun relativeLuminance(color: Color): Double {
    fun channel(c: Float): Double {
      val v = c.toDouble()
      return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
  }

  private fun contrastRatio(fg: Color, bg: Color): Double {
    val l1 = relativeLuminance(fg)
    val l2 = relativeLuminance(bg)
    return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
  }

  private fun assertWcagAa(label: String, fg: Color, bg: Color) {
    val ratio = contrastRatio(fg, bg)
    assertTrue("$label contrast was ${"%.2f".format(ratio)}:1 (expected >= 4.50:1)", ratio >= 4.5)
  }

  private fun isHeading(): SemanticsMatcher =
    SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

  @Test
  fun precisionBenchDarkTokens_meetWcagAaContrastOnAllSurfacesAndContainers() {
    val colors = PrecisionBenchDarkTokens.colors
    val surfaces = mapOf(
      "canvasBg" to colors.canvasBg,
      "surface" to colors.surface,
      "surfaceElevated" to colors.surfaceElevated,
      "surfaceContainer" to colors.surfaceContainer,
    )

    surfaces.forEach { (surfaceName, bg) ->
      assertWcagAa("textPrimary on $surfaceName", colors.textPrimary, bg)
      assertWcagAa("textSecondary on $surfaceName", colors.textSecondary, bg)
      assertWcagAa("textMuted on $surfaceName", colors.textMuted, bg)
    }

    assertWcagAa("success on successContainer", colors.success, colors.successContainer)
    assertWcagAa("warning on warningContainer", colors.warning, colors.warningContainer)
    assertWcagAa("error on errorContainer", colors.error, colors.errorContainer)
    assertWcagAa("error on surfaceContainer", colors.error, colors.surfaceContainer)
    assertWcagAa("info on infoContainer", colors.info, colors.infoContainer)
    assertWcagAa("onAccent on error", colors.onAccent, colors.error)

    LabBranchId.entries.forEach { branchId ->
      assertWcagAa("onAccent on ${branchId.name}", colors.onAccent, colors.branches.accentFor(branchId))
    }
  }

  @Test
  @Config(sdk = [36], qualifiers = "w320dp-h640dp-xxhdpi")
  fun curriculumExplorer_compact320dp_rendersSummaryTilesInTwoByTwoGrid() {
    val manifest = CurriculumRepository.loadFromAssets(context)
    composeTestRule.setContent {
      FieldLabTheme {
        CurriculumExplorerScreen(
          onOpenLaunchTarget = {},
          manifestOverride = manifest,
        )
      }
    }

    val branchesNode = composeTestRule.onNodeWithText(context.getString(R.string.curriculum_stat_branches))
    val groupsNode = composeTestRule.onNodeWithText(context.getString(R.string.curriculum_stat_groups))
    val conceptsNode = composeTestRule.onNodeWithText(context.getString(R.string.curriculum_stat_concepts))
    val readyNode = composeTestRule.onNodeWithText(context.getString(R.string.curriculum_stat_ready))

    branchesNode.assertIsDisplayed()
    groupsNode.assertIsDisplayed()
    conceptsNode.assertIsDisplayed()
    readyNode.assertIsDisplayed()

    val branchesBounds = branchesNode.getUnclippedBoundsInRoot()
    val groupsBounds = groupsNode.getUnclippedBoundsInRoot()
    val conceptsBounds = conceptsNode.getUnclippedBoundsInRoot()
    val readyBounds = readyNode.getUnclippedBoundsInRoot()

    // 2x2 grid: BRANCHES/GROUPS share the top row; CONCEPTS/READY sit below them.
    assertEquals(branchesBounds.top.value, groupsBounds.top.value, 2f)
    assertEquals(conceptsBounds.top.value, readyBounds.top.value, 2f)
    assertTrue(
      "Expected 2x2 grid with CONCEPTS below BRANCHES on 320dp screen",
      conceptsBounds.top > branchesBounds.bottom,
    )
  }

  @Test
  @Config(sdk = [36], qualifiers = "w720dp-h600dp-xxhdpi")
  fun curriculumExplorer_wide720dp_usesProportionalSupportingDetailPane() {
    val manifest = CurriculumRepository.loadFromAssets(context)
    composeTestRule.setContent {
      FieldLabTheme {
        CurriculumExplorerScreen(
          onOpenLaunchTarget = {},
          manifestOverride = manifest,
        )
      }
    }

    val paneNode = composeTestRule.onNodeWithTag("curriculum_concept_detail_pane")
    paneNode.assertIsDisplayed()
    composeTestRule.onNodeWithTag("curriculum_branch_list").assertIsDisplayed()

    val paneWidth = paneNode.getUnclippedBoundsInRoot().let { it.right - it.left }
    assertTrue(
      "Expected proportional pane width ~290.dp at 720.dp (got $paneWidth)",
      paneWidth in 288.dp..300.dp,
    )
  }

  @Test
  fun electromagnetismInspectorTitle_hasHeadingSemantics() {
    composeTestRule.setContent {
      FieldLabTheme {
        ElectromagnetismInspectorPanel(
          uiState = SandboxUiState(),
          activeTab = ElectromagnetismInspectorTab.CONTROLS,
          onSelectTab = {},
          onSelectIntegrator = {},
          onToggleEFieldGrid = {},
          onToggleVelocityVectors = {},
          onToggleForceVectors = {},
          onEGridSpacingChange = {},
          onTrailLengthChange = {},
          onSofteningChange = {},
          onLaunchSignChange = {},
          onBZonePolarityChange = {},
        )
      }
    }

    composeTestRule
      .onNodeWithText(context.getString(R.string.em_inspector_title))
      .assert(isHeading())
  }

  @Test
  fun oscillationsInspectorAndBrowserTitles_haveHeadingSemantics() {
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsInspectorPanel(
          activeMode = OscillationsMode.SHM,
          activeTab = OscillationsInspectorTab.THEORY,
          onSelectTab = {},
          onOpenModeBrowser = {},
        )
      }
    }

    composeTestRule
      .onNodeWithText(context.getString(R.string.osc_inspector_title))
      .assert(isHeading())
  }

  @Test
  fun oscillationsModeBrowserTitle_hasHeadingSemantics() {
    composeTestRule.setContent {
      FieldLabTheme {
        OscillationsModeBrowserSheet(
          activeMode = OscillationsMode.SHM,
          onSelectMode = {},
          onDismiss = {},
        )
      }
    }

    composeTestRule
      .onNodeWithText(context.getString(R.string.osc_browser_title))
      .assert(isHeading())
  }

  @Test
  fun acousticsInspectorTitle_hasHeadingSemantics() {
    composeTestRule.setContent {
      FieldLabTheme {
        AcousticsInspectorPanel(
          snapshot = AcousticsInspectorSnapshot(
            experience = AcousticsExperience.UNIFORM_MEDIUM,
            playbackLabel = "Ready",
            isRunning = false,
            isPaused = false,
            isReady = true,
            statusKind = LabStatusKind.READY,
            stripReadouts = emptyList(),
            primaryMetrics = emptyList(),
            detailSectionTitle = "Parameters",
            detailMetrics = emptyList(),
          ),
          activeTab = AcousticsInspectorTab.CONTROLS,
          onSelectTab = {},
          onSelectExperience = {},
          onStart = {},
          onPause = {},
          onResume = {},
          onReset = {},
        )
      }
    }

    composeTestRule
      .onNodeWithText(context.getString(R.string.acoustics_inspector_title))
      .assert(isHeading())
  }

  @Test
  fun curriculumConceptDetailTitle_hasHeadingSemantics() {
    val manifest = CurriculumRepository.loadFromAssets(context)
    composeTestRule.setContent {
      FieldLabTheme {
        CurriculumExplorerScreen(
          onOpenLaunchTarget = {},
          manifestOverride = manifest,
        )
      }
    }

    composeTestRule.onNodeWithTag("curriculum_search_input").performTextInput("W54")
    composeTestRule.onNodeWithTag("curriculum_search_hit_concept_W54").performClick()

    val w54 = manifest.conceptById("W54")!!
    composeTestRule
      .onNode(hasText(w54.name) and isHeading(), useUnmergedTree = true)
      .assertIsDisplayed()
  }
}
