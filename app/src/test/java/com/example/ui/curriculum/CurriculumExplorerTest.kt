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

    assertEquals(892, CurriculumImplementationRegistry.totalVerifiedCount)
    assertEquals(892, manifest.totalReadyCount)
    assertEquals(0, manifest.totalPlannedEnumeratedCount)

    // Verified READY concepts (including all EM1–EM105, O1–O86, T1–T105, and MF1–MF55).
    val readyEmAll = (1..105).map { "EM$it" }
    val readyOAll = (1..86).map { "O$it" }
    val readyTAll = (1..105).map { "T$it" }
    val readyMfAll = (1..55).map { "MF$it" }
    (listOf("W1", "W2", "W3", "W4", "W5", "W6", "W7", "W8", "W9", "W10", "W11", "W12", "W13", "W19", "W20", "W21", "W22", "W23", "W24", "W25", "W26", "W27", "W28", "W29", "W30", "W31", "W32", "W33", "W34", "W35", "W36", "W39", "W40", "W41", "W42", "W53", "W54", "W55", "W56", "W57", "W58", "W59", "W60", "W61", "W62", "W63", "W64", "W65", "W66", "W67", "W68", "W69", "W70", "W71", "W72", "W73", "W74", "W75", "W76", "W77", "W78", "W79", "W80", "W81", "W82", "W83", "W84", "W85", "W86", "W87", "W88", "W89", "W90", "W91", "W92", "W93", "W94", "W95", "W96", "W97", "W98", "W99", "W100") + readyEmAll + listOf("E1", "E2", "E3", "E4", "E5", "E6", "E7", "E8", "E9", "E10", "E11", "E12", "E13", "E14", "E15", "E16", "E17", "E18", "E19", "E20", "E21", "E22", "E23", "E24", "E25", "E26", "E27", "E28", "E29", "E30", "E31", "E32", "E33", "E34", "E35", "E36", "E37", "E38", "E39", "E40", "E41", "E42", "E43", "E44", "E45", "E46", "E47", "E48", "E49", "E50", "E51", "E52", "E53", "E54", "E55", "E56", "E57", "E58", "E59", "E60", "E61", "E62", "E63", "E64", "E65", "E66", "E67", "E68", "E69", "E70", "E71", "E72", "E73", "E74", "E75", "E76", "E77", "C1", "C2", "C3", "C4", "C5", "C6", "C7", "C8", "C9", "C10", "C11", "C12", "C13", "C14", "C15", "C16", "C17", "C18", "C19", "C20", "C21", "C22", "C23", "C24", "C25", "C26", "C27", "C28", "C29", "C30", "C31", "C32", "C33", "C34", "C35", "C36", "C37", "C38", "C39", "C40", "C41", "C42", "C43", "C44", "C45", "C46", "C47", "C48", "C49", "C50", "C51", "C52", "C53", "C54", "C55", "C56", "C57", "C58", "C59", "C60", "C61", "C62", "C63", "C64", "C65", "C66", "C67", "C68", "C69", "C70", "C71", "C72", "C73", "C74", "C75", "C76", "C77", "C78", "C79", "C80", "C81", "C82", "C83", "C84", "C85", "C86", "C87", "C88", "C89", "C90", "C91", "C92", "C93", "C94", "C95", "C96", "C97", "C98", "C99", "C100", "C101", "C102", "C103", "C104", "C105", "C106", "C107", "C108", "C109", "C110", "C111", "C112", "C113", "C114", "C115", "C116", "C117", "C118") + readyOAll + readyTAll + readyMfAll + listOf("M1", "M2", "M3", "M4", "M5", "M6", "M7", "M8", "M9", "M10", "M11", "M12", "M13", "M14", "M15", "M16", "M17", "M18", "M19", "M20", "M21", "M22", "M23", "M24", "M25", "M26", "M27", "M28", "M29", "M30", "M31", "M32", "M33", "M34", "M35", "M36", "M37", "M38", "M39", "M40", "M41", "M42", "M43", "M44", "M45", "M46", "M47", "M48", "M49", "M50", "M51", "M52", "M53", "M54", "M55", "M56", "M57", "M58", "M59", "M60", "M61", "M62", "M63", "M64", "M65", "M66", "M67", "M68", "M69", "M70", "M71", "M72", "M73", "M74", "M75", "M76", "M77", "M78", "M79", "M80", "M81", "M82", "M83", "M84", "M85", "M86", "M87", "M88", "M89", "M90", "M91", "M92", "G1", "G2", "G3", "G4", "G5", "G6", "G7", "G8", "G9", "G10", "G11", "G12", "G13", "G14", "G15", "G16", "G17", "G18", "G19", "G20", "G21", "G22", "G23", "G24", "G25", "G26", "G27", "G28", "G29", "G30", "G31", "G32", "G33", "G34", "G35", "G36", "G37", "G38", "G39", "G40", "G41", "G42", "G43", "G44", "G45", "G46", "G47", "G48", "G49", "G50", "G51", "G52", "G53", "G54", "G55", "G56", "G57", "G58", "G59", "G60", "G61", "G62", "G63", "G64", "G65", "G66", "G67", "G68", "G69", "G70", "G71", "G72", "G73", "G74", "G75", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12", "F13", "F14", "F15", "F16", "F17", "F18", "F19", "F20", "F21", "F22", "F23", "F24", "F25", "F26", "F27", "F28", "F29", "F30", "F31", "F32", "F33", "F34", "F35", "F36", "F37", "F38", "F39", "F40", "F41", "F42", "F43", "F44", "F45", "F46", "F47", "F48", "F49", "F50", "F51", "F52", "F53", "F54", "F55", "F56", "F57", "F58", "F59", "F60", "F61", "F62", "F63", "F64", "F65", "F66", "F67", "F68", "F69", "F70", "F71", "F72", "F73", "F74", "F75", "F76", "F77", "F78", "F79")).forEach { id ->
      val concept = manifest.conceptById(id)
      assertNotNull("Expected concept $id in manifest", concept)
      assertEquals("Expected $id READY", CurriculumImplementationStatus.READY, concept!!.status)
      assertNotNull("Expected verified mapping for $id", concept.mapping)
    }

    // All 892 enumerated concepts across M, G, F, W, E, C, EM, O, T, and MF are now READY.
    assertEquals(0, manifest.branches.flatMap { it.groups }.flatMap { it.concepts }.count { it.status == CurriculumImplementationStatus.PLANNED })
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
    // Optics O56 is now inducted READY and appears in the READY filter.
    assertTrue(polarReady.any { (it as CurriculumSearchResult.ConceptHit).concept.id == "O56" })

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
