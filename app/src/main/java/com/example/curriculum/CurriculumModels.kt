package com.example.curriculum

import androidx.compose.runtime.Immutable
import com.example.physics.PresetId
import com.example.ui.acoustics.AcousticsExperience
import com.example.ui.circuits.CurrentMode
import com.example.ui.electronics.ElectronicsMode
import com.example.ui.electrostatics.ElectrostaticsMode
import com.example.ui.fluids.FluidMode
import com.example.ui.gravitation.GravitationMode
import com.example.ui.magnetism.MagnetismMode
import com.example.ui.mechanics.MechanicsMode
import com.example.ui.mf.MathMode
import com.example.ui.navigation.FieldLabRoute
import com.example.ui.optics.OpticsMode
import com.example.ui.thermal.ThermalMode
import com.example.ui.waves.OscillationsMode
import com.example.ui.waves.StringWaveSubMode

/** Implementation status derived strictly from [CurriculumImplementationRegistry]. */
enum class CurriculumImplementationStatus {
  READY,
  PLANNED,
}

/** Optional filter chip for curriculum browsing and offline search. */
enum class CurriculumSearchFilter {
  ALL,
  READY,
  PLANNED,
}

/**
 * Type-safe launch target connecting a verified READY curriculum concept to an existing
 * simulation destination (or explicitly to a workbench when no single exclusive preset exists).
 */
@Immutable
sealed interface CurriculumLaunchTarget {
  val route: FieldLabRoute
  val key: String
  val isExactTarget: Boolean

  /** Launches [OscillationsScreen] at a specific verified [OscillationsMode] and optional sub-mode. */
  @Immutable
  data class Oscillations(
    val mode: OscillationsMode,
    val waveSubMode: StringWaveSubMode = StringWaveSubMode.SINGLE_WAVE,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.Oscillations
    override val key: String = "osc:${mode.name}:${waveSubMode.name}"
    override val isExactTarget: Boolean = true
  }

  /**
   * Launches [SandboxScreen] at an exact [PresetId], or opens the Electromagnetism workbench
   * without forcing a preset when [preset] is `null` (documented workbench-only mapping).
   */
  @Immutable
  data class Electromagnetism(
    val preset: PresetId? = null,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.Electromagnetism
    override val key: String = if (preset != null) "em:${preset.name}" else "em:workbench"
    override val isExactTarget: Boolean = preset != null
  }

  /** Launches [AcousticsScreen] at a specific verified [AcousticsExperience]. */
  @Immutable
  data class Acoustics(
    val experience: AcousticsExperience,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.Acoustics
    override val key: String = "acoustics:${experience.name}"
    override val isExactTarget: Boolean = true
  }

  /** Launches [OpticsScreen] at a specific verified [OpticsMode]. */
  @Immutable
  data class Optics(
    val mode: OpticsMode,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.Optics
    override val key: String = "optics:${mode.name}"
    override val isExactTarget: Boolean = true
  }

  /** Launches [MechanicsScreen] at a specific verified [MechanicsMode]. */
  @Immutable
  data class Mechanics(
    val mode: MechanicsMode,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.Mechanics
    override val key: String = "mechanics:${mode.name}"
    override val isExactTarget: Boolean = true
  }

  /** Launches [GravitationScreen] at a specific verified [GravitationMode]. */
  @Immutable
  data class Gravitation(
    val mode: GravitationMode,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.Gravitation
    override val key: String = "grav:${mode.name}"
    override val isExactTarget: Boolean = true
  }

  /** Launches [FluidScreen] at a specific verified [FluidMode]. */
  @Immutable
  data class Fluids(
    val mode: FluidMode,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.Fluids
    override val key: String = "fluids:${mode.name}"
    override val isExactTarget: Boolean = true
  }

  /** Launches [ElectrostaticsScreen] at a specific verified [ElectrostaticsMode]. */
  @Immutable
  data class Electrostatics(
    val mode: ElectrostaticsMode,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.Electrostatics
    override val key: String = "electro:${mode.name}"
    override val isExactTarget: Boolean = true
  }

  /** Launches [CurrentElectricityScreen] at a specific verified [CurrentMode]. */
  @Immutable
  data class CurrentElectricity(
    val mode: CurrentMode,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.CurrentElectricity
    override val key: String = "current:${mode.name}"
    override val isExactTarget: Boolean = true
  }

  /** Launches [ElectronicsScreen] at a specific verified [ElectronicsMode]. */
  @Immutable
  data class Electronics(
    val mode: ElectronicsMode,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.Electronics
    override val key: String = "electronics:${mode.name}"
    override val isExactTarget: Boolean = true
  }

  /** Launches [MagnetismScreen] at a specific verified [MagnetismMode]. */
  @Immutable
  data class Magnetism(
    val mode: MagnetismMode,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.Magnetism
    override val key: String = "magnetism:${mode.name}"
    override val isExactTarget: Boolean = true
  }

  /** Launches [ThermalScreen] at a specific verified [ThermalMode]. */
  @Immutable
  data class Thermal(
    val mode: ThermalMode,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.Thermal
    override val key: String = "thermal:${mode.name}"
    override val isExactTarget: Boolean = true
  }

  data class MathFoundations(
    val mode: MathMode,
  ) : CurriculumLaunchTarget {
    override val route: FieldLabRoute = FieldLabRoute.MathFoundations
    override val key: String = "mf:${mode.name}"
    override val isExactTarget: Boolean = true
  }

  companion object {
    /** Safely resolves a serialized launch-target key; returns `null` for invalid or unknown keys. */
    fun fromKey(rawKey: String?): CurriculumLaunchTarget? {
      if (rawKey.isNullOrBlank()) return null
      val parts = rawKey.split(":")
      return when (parts.firstOrNull()) {
        "osc" -> {
          val modeName = parts.getOrNull(1) ?: return null
          val mode = runCatching { OscillationsMode.valueOf(modeName) }.getOrNull() ?: return null
          val subModeName = parts.getOrNull(2)
          val subMode = if (subModeName.isNullOrBlank()) {
            StringWaveSubMode.SINGLE_WAVE
          } else {
            runCatching { StringWaveSubMode.valueOf(subModeName) }.getOrNull() ?: return null
          }
          Oscillations(mode = mode, waveSubMode = subMode)
        }

        "em" -> {
          val presetName = parts.getOrNull(1) ?: return null
          if (presetName == "workbench") {
            Electromagnetism(preset = null)
          } else {
            val preset = runCatching { PresetId.valueOf(presetName) }.getOrNull() ?: return null
            Electromagnetism(preset = preset)
          }
        }

        "acoustics" -> {
          val expName = parts.getOrNull(1) ?: return null
          val experience = runCatching { AcousticsExperience.valueOf(expName) }.getOrNull()
            ?: return null
          Acoustics(experience = experience)
        }

        "optics" -> {
          val modeName = parts.getOrNull(1) ?: return null
          val mode = runCatching { OpticsMode.valueOf(modeName) }.getOrNull() ?: return null
          Optics(mode = mode)
        }

        "mechanics" -> {
          val modeName = parts.getOrNull(1) ?: return null
          val mode = runCatching { MechanicsMode.valueOf(modeName) }.getOrNull() ?: return null
          Mechanics(mode = mode)
        }

        "grav" -> {
          val modeName = parts.getOrNull(1) ?: return null
          val mode = runCatching { GravitationMode.valueOf(modeName) }.getOrNull() ?: return null
          Gravitation(mode = mode)
        }

        "fluids" -> {
          val modeName = parts.getOrNull(1) ?: return null
          val mode = runCatching { FluidMode.valueOf(modeName) }.getOrNull() ?: return null
          Fluids(mode = mode)
        }

        "electro" -> {
          val modeName = parts.getOrNull(1) ?: return null
          val mode = runCatching { ElectrostaticsMode.valueOf(modeName) }.getOrNull() ?: return null
          Electrostatics(mode = mode)
        }

        "current" -> {
          val modeName = parts.getOrNull(1) ?: return null
          val mode = runCatching { CurrentMode.valueOf(modeName) }.getOrNull() ?: return null
          CurrentElectricity(mode = mode)
        }

        "electronics" -> {
          val modeName = parts.getOrNull(1) ?: return null
          val mode = runCatching { ElectronicsMode.valueOf(modeName) }.getOrNull() ?: return null
          Electronics(mode = mode)
        }

        "magnetism" -> {
          val modeName = parts.getOrNull(1) ?: return null
          val mode = runCatching { MagnetismMode.valueOf(modeName) }.getOrNull() ?: return null
          Magnetism(mode = mode)
        }

        "thermal" -> {
          val modeName = parts.getOrNull(1) ?: return null
          val mode = runCatching { ThermalMode.valueOf(modeName) }.getOrNull() ?: return null
          Thermal(mode = mode)
        }

        "mf" -> {
          val modeName = parts.getOrNull(1) ?: return null
          val mode = runCatching { MathMode.valueOf(modeName) }.getOrNull() ?: return null
          MathFoundations(mode = mode)
        }

        else -> null
      }
    }
  }
}

/** Verified link between an exact curriculum concept ID and an existing FIELDLAB implementation. */
@Immutable
data class CurriculumImplementationMapping(
  val conceptId: String,
  val status: CurriculumImplementationStatus,
  val launchTarget: CurriculumLaunchTarget,
  val workbenchLabel: String,
  val implementationLabel: String,
  val engineName: String,
  val notes: String,
  val workbenchOnlyReason: String? = null,
) {
  val targetRoute: FieldLabRoute get() = launchTarget.route
  val isExactTarget: Boolean get() = launchTarget.isExactTarget
}

/** Top-level counts preserved verbatim from `fieldlab-curriculum-v1.json`. */
@Immutable
data class CurriculumSummary(
  val branchCount: Int,
  val groupCount: Int,
  val declaredConceptCount: Int,
  val enumeratedConceptCount: Int,
  val groupedDescriptionDeclaredConceptCount: Int,
  val part6ListedIdPositionCount: Int,
  val listedIdPositionTotal: Int,
  val sumOfGroupHeaderDeclaredCounts: Int,
  val priorityGroupCount: Int,
  val includedNonPriorityGroupCount: Int,
  val postponedGroupCount: Int,
  val excludedConceptCount: Int,
)

/** Data quality issue preserved verbatim from the manifest (including DQI-001). */
@Immutable
data class CurriculumDataQualityIssue(
  val id: String,
  val category: String,
  val severity: String,
  val branchCode: String,
  val status: String,
  val summary: String,
  val details: String,
  val affectedGroups: List<String>,
)

/** Individual enumerated concept (Parts 1–5). */
@Immutable
data class CurriculumConcept(
  val id: String,
  val name: String,
  val branchCode: String,
  val groupCode: String,
  val orderIndex: Int,
  val status: CurriculumImplementationStatus,
  val mapping: CurriculumImplementationMapping?,
)

/** Range-based grouped description entry preserved verbatim for Part 6 (Q, A). */
@Immutable
data class CurriculumGroupedDescription(
  val idRange: String,
  val description: String,
  val branchCode: String,
  val groupCode: String,
  val orderIndex: Int,
)

/** Curriculum topic group inside a branch. */
@Immutable
data class CurriculumGroup(
  val code: String,
  val branchCode: String,
  val title: String,
  val idRange: String,
  val declaredConceptCount: Int,
  val enumeratedConceptCount: Int,
  val listedIdPositionCount: Int,
  val enumerationStatus: String,
  val inclusionStatus: String,
  val isPriority: Boolean,
  val priorityStatus: String,
  val postponementStatus: String,
  val postponementNote: String?,
  val concepts: List<CurriculumConcept>,
  val groupedDescriptions: List<CurriculumGroupedDescription>,
  val sourceNotes: List<String>,
  val dataQualityIssueIds: List<String>,
  val readyCount: Int,
) {
  val isPostponed: Boolean get() = postponementStatus == "POSTPONED"
  val isGroupedOutlineOnly: Boolean get() = concepts.isEmpty() && groupedDescriptions.isNotEmpty()
}

/** Top-level curriculum branch preserving source ordering and authoritative counts. */
@Immutable
data class CurriculumBranch(
  val code: String,
  val name: String,
  val sectionHeadingName: String?,
  val part: Int,
  val declaredConceptCount: Int,
  val enumeratedConceptCount: Int,
  val listedIdPositionCount: Int,
  val sumOfGroupHeaderDeclaredCounts: Int,
  val groupCount: Int,
  val priorityGroupCount: Int,
  val groups: List<CurriculumGroup>,
  val readyCount: Int,
) {
  val hasHeaderCountDiscrepancy: Boolean
    get() = sumOfGroupHeaderDeclaredCounts != declaredConceptCount
}

/** Complete parsed offline curriculum manifest with cached lookup maps and search index. */
@Immutable
data class CurriculumManifest(
  val schemaVersion: String,
  val curriculumVersion: String,
  val referenceEdition: String,
  val title: String,
  val implementationStatusDisclaimer: String,
  val summary: CurriculumSummary,
  val branches: List<CurriculumBranch>,
  val dataQualityIssues: List<CurriculumDataQualityIssue>,
  val totalReadyCount: Int,
  val totalPlannedEnumeratedCount: Int,
) {
  private val branchesByCode: Map<String, CurriculumBranch> = branches.associateBy { it.code }
  private val groupsByCode: Map<String, CurriculumGroup> =
    branches.flatMap { it.groups }.associateBy { it.code }
  private val conceptsById: Map<String, CurriculumConcept> =
    branches.flatMap { it.groups }.flatMap { it.concepts }.associateBy { it.id }

  fun branchByCode(code: String): CurriculumBranch? = branchesByCode[code]
  fun groupByCode(code: String): CurriculumGroup? = groupsByCode[code]
  fun conceptById(id: String): CurriculumConcept? = conceptsById[id]
  fun issuesForBranch(branchCode: String): List<CurriculumDataQualityIssue> =
    dataQualityIssues.filter { issue ->
      issue.branchCode.split(",").any { it.trim() == branchCode }
    }
}

/** Discriminated search hit returned by the offline search engine. */
@Immutable
sealed interface CurriculumSearchResult {
  val stableKey: String
  val branchCode: String
  val branchName: String
  val matchContext: String

  @Immutable
  data class ConceptHit(
    val concept: CurriculumConcept,
    val groupTitle: String,
    override val branchName: String,
    override val matchContext: String,
  ) : CurriculumSearchResult {
    override val stableKey: String = "concept:${concept.id}"
    override val branchCode: String = concept.branchCode
  }

  @Immutable
  data class GroupedOutlineHit(
    val entry: CurriculumGroupedDescription,
    val groupTitle: String,
    override val branchName: String,
    override val matchContext: String,
  ) : CurriculumSearchResult {
    override val stableKey: String = "outline:${entry.groupCode}:${entry.idRange}"
    override val branchCode: String = entry.branchCode
  }

  @Immutable
  data class GroupHit(
    val group: CurriculumGroup,
    override val branchName: String,
    override val matchContext: String,
  ) : CurriculumSearchResult {
    override val stableKey: String = "group:${group.code}"
    override val branchCode: String = group.branchCode
  }
}
