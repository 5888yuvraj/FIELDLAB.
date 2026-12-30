package com.example.ui.curriculum

import android.content.Context
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.FieldLabRoot
import com.example.curriculum.CurriculumImplementationRegistry
import com.example.curriculum.CurriculumImplementationStatus
import com.example.curriculum.CurriculumRepository
import com.example.curriculum.CurriculumSearchFilter
import com.example.curriculum.CurriculumSearchResult
import com.example.ui.navigation.FieldLabBackStack
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.theme.FieldLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class CurriculumExplorerTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun loadManifest() =
    CurriculumRepository.loadFromAssets(ApplicationProvider.getApplicationContext<Context>())

  @Test
  fun manifestLoader_readsBundledAssetVerbatimAndPreservesDqi001() {
    val manifest = loadManifest()

    assertEquals("1.0.0", manifest.schemaVersion)
    assertEquals("1.0.0", manifest.curriculumVersion)
    assertEquals(12, manifest.summary.branchCount)
    assertEquals(70, manifest.summary.groupCount)
    assertEquals(1192, manifest.summary.declaredConceptCount)
    assertEquals(892, manifest.summary.enumeratedConceptCount)
    assertEquals(300, manifest.summary.groupedDescriptionDeclaredConceptCount)
    assertEquals(300, manifest.summary.part6ListedIdPositionCount)
    assertEquals(1192, manifest.summary.listedIdPositionTotal)
    // DQI-001 discrepancy intentionally preserved untouched.
    assertEquals(1197, manifest.summary.sumOfGroupHeaderDeclaredCounts)
    assertEquals(63, manifest.summary.priorityGroupCount)
    assertEquals(6, manifest.summary.includedNonPriorityGroupCount)
    assertEquals(1, manifest.summary.postponedGroupCount)
    assertEquals(0, manifest.summary.excludedConceptCount)

    // Verify Branch Q header discrepancy and Part 6 grouped-outline fidelity.
    val branchQ = manifest.branchByCode("Q")!!
    assertEquals(150, branchQ.declaredConceptCount)
    assertEquals(0, branchQ.enumeratedConceptCount)
    assertEquals(155, branchQ.sumOfGroupHeaderDeclaredCounts)
    assertTrue(branchQ.hasHeaderCountDiscrepancy)
    assertTrue(branchQ.groups.all { it.concepts.isEmpty() && it.groupedDescriptions.isNotEmpty() })
    assertTrue(manifest.issuesForBranch("Q").any { it.id == "DQI-001" })

    // Verify F-D is the sole postponed group.
    val fd = manifest.groupByCode("F-D")!!
    assertTrue(fd.isPostponed)
    assertFalse(fd.isPriority)
    assertEquals(10, fd.declaredConceptCount)
    assertEquals(1, manifest.branches.flatMap { it.groups }.count { it.isPostponed })

    // Verify Branch C dual wording is preserved.
    val branchC = manifest.branchByCode("C")!!
    assertEquals("Current Electricity & Circuits", branchC.name)
    assertEquals("Current Electricity & Electronic Circuits", branchC.sectionHeadingName)
  }

  @Test
  fun implementationRegistry_strictlyMapsVerifiedReadyAndLeavesAmbiguousPlanned() {
    val manifest = loadManifest()

    assertEquals(157, CurriculumImplementationRegistry.totalVerifiedCount)
    assertEquals(157, manifest.totalReadyCount)
    assertEquals(735, manifest.totalPlannedEnumeratedCount)

    // Verified READY concepts.
    listOf("W5", "W13", "W19", "W20", "W21", "W27", "W28", "W36", "W42", "W53", "W54", "W55", "W56", "W57", "W58", "W59", "W60", "W61", "W62", "W63", "W64", "W65", "W66", "W67", "W68", "W69", "W71", "W72", "W73", "W74", "W75", "W76", "W77", "W78", "W79", "W80", "W81", "W82", "W83", "W85", "W86", "W87", "W88", "W89", "W90", "W91", "W92", "W93", "W94", "W95", "W97", "W98", "W99", "W100", "EM16", "EM19", "EM21", "EM22", "E15", "E16", "E44", "O5", "O6", "O10", "O14", "O15", "O16", "O17", "O18", "O19", "O21", "O22", "O23", "O24", "O25", "O26", "O28", "O29", "O30", "O31", "O33", "O34", "O35", "O36", "O37", "O38", "O39", "O40", "O42", "O43", "O44", "O45", "O46", "O47", "O49", "O50", "O53", "O54", "O55", "O59", "O60", "O61", "O67", "O68", "O69", "O70", "O71", "O72", "O73", "O74", "O75", "O76", "O77", "O78", "O79", "O80", "O81", "O82", "O83", "O84", "M1", "M2", "M3", "M4", "M5", "M6", "M7", "M8", "M9", "M10", "M11", "M12", "M13", "M14", "M15", "M16", "M17", "M18", "M19", "M20").forEach { id ->
      val concept = manifest.conceptById(id)
      assertNotNull("Expected concept $id in manifest", concept)
      assertEquals("Expected $id READY", CurriculumImplementationStatus.READY, concept!!.status)
      assertNotNull("Expected verified mapping for $id", concept.mapping)
    }

    // Ambiguous / cross-branch / partial / deferred concepts must stay PLANNED.
    listOf("W1", "W6", "W22", "W24", "W29", "W39", "W70", "W84", "W96", "EM24", "E10", "E17", "O27", "O32", "O41", "O48", "O51", "O52", "O56", "O57", "O58", "O63", "O64", "O65", "O66", "O85", "O86", "M21").forEach { id ->
      val concept = manifest.conceptById(id)
      assertNotNull("Expected concept $id in manifest", concept)
      assertEquals("Expected $id PLANNED", CurriculumImplementationStatus.PLANNED, concept!!.status)
      assertNull("Expected no launch mapping for $id", concept.mapping)
    }
  }

  @Test
  fun searchIndex_matchesIdNameGroupBranchAndPart6Outline() {
    val manifest = loadManifest()
    val index = CurriculumRepository.createSearchIndex(manifest)

    // Exact ID match ranks first.
    val w53Hits = index.search("W53")
    assertTrue(w53Hits.isNotEmpty())
    val first = w53Hits.first()
    assertTrue(first is CurriculumSearchResult.ConceptHit && first.concept.id == "W53")

    // Name search + READY filter returns only verified concepts.
    val polarReady = index.search("polarization", filter = CurriculumSearchFilter.READY)
    assertTrue(polarReady.isNotEmpty())
    assertTrue(polarReady.all { it is CurriculumSearchResult.ConceptHit && it.concept.status == CurriculumImplementationStatus.READY })
    assertTrue(polarReady.any { (it as CurriculumSearchResult.ConceptHit).concept.id == "W54" })
    // Optics O56 remains PLANNED and must not appear in READY filter.
    assertFalse(polarReady.any { (it as CurriculumSearchResult.ConceptHit).concept.id == "O56" })

    // Group code search.
    val fdHits = index.search("F-D")
    assertTrue(fdHits.any { it is CurriculumSearchResult.GroupHit && it.group.code == "F-D" })

    // Part 6 grouped-outline text search.
    val lorentzRelativity = index.search("Lorentz transformations")
    assertTrue(
      lorentzRelativity.any {
        it is CurriculumSearchResult.GroupedOutlineHit && it.entry.groupCode == "Q-A"
      },
    )

    // Empty result for nonexistent term.
    assertTrue(index.search("zzzznonexistentphysics").isEmpty())
  }

  @Test
  fun curriculumRoute_roundTripsBranchAndGroupKeys() {
    val bare = FieldLabRoute.Curriculum()
    val branch = FieldLabRoute.Curriculum(branchCode = "EM")
    val group = FieldLabRoute.Curriculum(branchCode = "W", groupCode = "W-D")

    assertEquals(bare, FieldLabRoute.fromKey(bare.key))
    assertEquals(branch, FieldLabRoute.fromKey(branch.key))
    assertEquals(group, FieldLabRoute.fromKey(group.key))
  }

  @Test
  fun explorerUi_navigatesHomeToBranchesGroupsConceptsDetailAndBack() {
    val stack = FieldLabBackStack()
    var backDispatcher: OnBackPressedDispatcher? = null

    composeTestRule.setContent {
      FieldLabTheme {
        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        FieldLabRoot(backStack = stack)
      }
    }

    // Navigate from Home -> Curriculum Explorer.
    composeTestRule.onNodeWithTag("home_card_curriculum").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Curriculum(), stack.current)
    composeTestRule.onNodeWithTag("curriculum_explorer_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("curriculum_branch_list").assertIsDisplayed()

    // Scroll to W branch and open Groups.
    composeTestRule.onNodeWithTag("curriculum_branch_list").performScrollToKey("W")
    composeTestRule.onNodeWithTag("curriculum_branch_card_W").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("curriculum_group_list").assertIsDisplayed()

    // Open W-C group and view Concepts.
    composeTestRule.onNodeWithTag("curriculum_group_list").performScrollToKey("W-C")
    composeTestRule.onNodeWithTag("curriculum_group_card_W-C").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("curriculum_concept_list").assertIsDisplayed()

    // Open W53 (verified READY) detail sheet.
    composeTestRule.onNodeWithTag("curriculum_concept_list").performScrollToKey("W53")
    composeTestRule.onNodeWithTag("curriculum_concept_row_W53").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("curriculum_concept_detail_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithTag("curriculum_detail_open_workbench_button").assertIsDisplayed()

    // System Back steps: Detail -> Concepts -> Groups -> Branches -> Home.
    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("curriculum_concept_detail_sheet").assertDoesNotExist()
    composeTestRule.onNodeWithTag("curriculum_concept_list").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("curriculum_group_list").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("curriculum_branch_list").assertIsDisplayed()

    composeTestRule.runOnUiThread { backDispatcher?.onBackPressed() }
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Home, stack.current)
    composeTestRule.onNodeWithTag("home_dashboard_screen").assertIsDisplayed()
  }

  @Test
  fun explorerUi_searchShowsEmptyStateAndClearsCleanly() {
    val stack = FieldLabBackStack(listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum()))

    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }

    composeTestRule.onNodeWithTag("curriculum_search_input").performTextInput("zzzzunknown")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("curriculum_search_empty_state").assertIsDisplayed()

    composeTestRule.onNodeWithTag("curriculum_search_clear_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("curriculum_branch_list").assertIsDisplayed()

    composeTestRule.onNodeWithTag("curriculum_search_input").performTextInput("W53")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("curriculum_search_results_list").assertIsDisplayed()
    composeTestRule.onNodeWithTag("curriculum_search_hit_concept_W53").assertIsDisplayed()
  }

  @Test
  fun homeBranchShortcut_opensMatchingCurriculumBranchAndGroup() {
    val stack = FieldLabBackStack()

    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }

    composeTestRule.onNodeWithTag("home_syllabus_link_acoustics").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(FieldLabRoute.Curriculum(branchCode = "W", groupCode = "W-D"), stack.current)
    composeTestRule.onNodeWithTag("curriculum_concept_list").assertIsDisplayed()
    composeTestRule.onNode(hasText("W-D · Sound and acoustics"), useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  @Config(sdk = [36], qualifiers = "w840dp-h600dp-xxhdpi")
  fun explorerUi_wideLandscapeShowsSupportingDetailPane() {
    val stack = FieldLabBackStack(
      listOf(FieldLabRoute.Home, FieldLabRoute.Curriculum(branchCode = "EM", groupCode = "EM-B")),
    )

    composeTestRule.setContent {
      FieldLabTheme {
        FieldLabRoot(backStack = stack)
      }
    }

    composeTestRule.onNodeWithTag("curriculum_concept_detail_pane").assertIsDisplayed()
    composeTestRule.onNodeWithTag("curriculum_concept_row_EM16").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("curriculum_detail_open_workbench_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("curriculum_concept_detail_sheet").assertDoesNotExist()
  }
}
