package com.example.ui.curriculum

import androidx.compose.runtime.Immutable
import com.example.curriculum.CurriculumConcept
import com.example.curriculum.CurriculumGroupedDescription
import com.example.curriculum.CurriculumSearchFilter
import com.example.ui.designsystem.LabBranchId

/** Three hierarchical browsing levels inside the offline Curriculum Explorer. */
@Immutable
sealed interface CurriculumLevel {
  data object Branches : CurriculumLevel
  data class Groups(val branchCode: String) : CurriculumLevel
  data class Concepts(val branchCode: String, val groupCode: String) : CurriculumLevel
}

/** Selected item shown in the Concept Detail modal sheet or wide supporting pane. */
@Immutable
sealed interface CurriculumDetailSelection {
  data class Concept(val concept: CurriculumConcept) : CurriculumDetailSelection
  data class GroupedOutline(val entry: CurriculumGroupedDescription) : CurriculumDetailSelection
}

/** Complete UI state for [CurriculumExplorerScreen]. */
@Immutable
data class CurriculumExplorerState(
  val level: CurriculumLevel = CurriculumLevel.Branches,
  val searchQuery: String = "",
  val filter: CurriculumSearchFilter = CurriculumSearchFilter.ALL,
  val selectedDetail: CurriculumDetailSelection? = null,
) {
  val isSearching: Boolean get() = searchQuery.isNotBlank()

  val activeBranchCode: String?
    get() = when (val current = level) {
      CurriculumLevel.Branches -> null
      is CurriculumLevel.Groups -> current.branchCode
      is CurriculumLevel.Concepts -> current.branchCode
    }

  val canStepUpInternally: Boolean
    get() = selectedDetail != null || level !is CurriculumLevel.Branches
}

/** Maps all 12 authoritative curriculum branch codes to calibrated Precision Bench accents. */
fun curriculumBranchId(branchCode: String): LabBranchId = when (branchCode) {
  "MF" -> LabBranchId.MATH_FOUNDATIONS
  "M" -> LabBranchId.MECHANICS
  "G" -> LabBranchId.GRAVITATION
  "F" -> LabBranchId.FLUIDS
  "W" -> LabBranchId.OSCILLATIONS_WAVES
  "E" -> LabBranchId.ENERGY_MATTER
  "C" -> LabBranchId.CIRCUITS
  "EM" -> LabBranchId.ELECTROMAGNETISM
  "O" -> LabBranchId.OPTICS
  "T" -> LabBranchId.THERMODYNAMICS
  "Q" -> LabBranchId.QUANTUM
  "A" -> LabBranchId.ACOUSTICS
  else -> LabBranchId.MATH_FOUNDATIONS
}

/** Builds the starting hierarchy level from an optional route target. */
fun initialCurriculumLevel(branchCode: String?, groupCode: String?): CurriculumLevel = when {
  branchCode != null && groupCode != null -> CurriculumLevel.Concepts(branchCode, groupCode)
  branchCode != null -> CurriculumLevel.Groups(branchCode)
  else -> CurriculumLevel.Branches
}
