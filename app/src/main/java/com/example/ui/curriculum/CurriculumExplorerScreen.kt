package com.example.ui.curriculum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.curriculum.CurriculumImplementationStatus
import com.example.curriculum.CurriculumLaunchTarget
import com.example.curriculum.CurriculumManifest
import com.example.curriculum.CurriculumRepository
import com.example.curriculum.CurriculumSearchFilter
import com.example.curriculum.CurriculumSearchResult
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSectionHeader
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens

/**
 * Offline Curriculum Explorer featuring a 3-level hierarchy (Branches -> Groups -> Concepts),
 * instant normalized search across all 12 branches / 70 groups / 1,192 curriculum positions,
 * strict verified READY/PLANNED status badges, and responsive Concept Detail views.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurriculumExplorerScreen(
  initialBranchCode: String? = null,
  initialGroupCode: String? = null,
  initialSearchQuery: String = "",
  initialFilter: CurriculumSearchFilter = CurriculumSearchFilter.ALL,
  onContextChanged: (
    branchCode: String?,
    groupCode: String?,
    searchQuery: String,
    filter: CurriculumSearchFilter,
  ) -> Unit = { _, _, _, _ -> },
  onOpenLaunchTarget: (CurriculumLaunchTarget) -> Unit,
  modifier: Modifier = Modifier,
  manifestOverride: CurriculumManifest? = null,
) {
  val context = LocalContext.current
  val manifest = remember(manifestOverride, context) {
    manifestOverride ?: CurriculumRepository.loadFromAssets(context)
  }
  val searchIndex = remember(manifest) {
    CurriculumRepository.createSearchIndex(manifest)
  }

  val stateSaver = remember(manifest) {
    Saver<CurriculumExplorerState, ArrayList<String>>(
      save = { current ->
        val (branchCode, groupCode) = when (val level = current.level) {
          CurriculumLevel.Branches -> "" to ""
          is CurriculumLevel.Groups -> level.branchCode to ""
          is CurriculumLevel.Concepts -> level.branchCode to level.groupCode
        }
        val detailKey = when (val detail = current.selectedDetail) {
          is CurriculumDetailSelection.Concept -> "concept:${detail.concept.id}"
          is CurriculumDetailSelection.GroupedOutline ->
            "outline:${detail.entry.groupCode}:${detail.entry.orderIndex}"
          null -> ""
        }
        arrayListOf(
          branchCode,
          groupCode,
          current.searchQuery,
          current.filter.name,
          detailKey,
        )
      },
      restore = { saved ->
        val branchCode = saved.getOrNull(0)?.takeIf { it.isNotEmpty() }
        val groupCode = saved.getOrNull(1)?.takeIf { it.isNotEmpty() }
        val query = saved.getOrNull(2).orEmpty()
        val filter = saved.getOrNull(3)
          ?.let { name -> runCatching { CurriculumSearchFilter.valueOf(name) }.getOrNull() }
          ?: CurriculumSearchFilter.ALL
        val detailKey = saved.getOrNull(4).orEmpty()
        val detail = when {
          detailKey.startsWith("concept:") -> {
            val id = detailKey.removePrefix("concept:")
            manifest.conceptById(id)?.let { CurriculumDetailSelection.Concept(it) }
          }
          detailKey.startsWith("outline:") -> {
            val parts = detailKey.removePrefix("outline:").split(":")
            val outlineGroup = parts.getOrNull(0)
            val orderIndex = parts.getOrNull(1)?.toIntOrNull()
            if (outlineGroup != null && orderIndex != null) {
              manifest.groupByCode(outlineGroup)
                ?.groupedDescriptions
                ?.firstOrNull { it.orderIndex == orderIndex }
                ?.let { CurriculumDetailSelection.GroupedOutline(it) }
            } else {
              null
            }
          }
          else -> null
        }
        CurriculumExplorerState(
          level = initialCurriculumLevel(branchCode, groupCode),
          searchQuery = query,
          filter = filter,
          selectedDetail = detail,
        )
      },
    )
  }

  var state by rememberSaveable(stateSaver = stateSaver) {
    mutableStateOf(
      CurriculumExplorerState(
        level = initialCurriculumLevel(initialBranchCode, initialGroupCode),
        searchQuery = initialSearchQuery,
        filter = initialFilter,
      ),
    )
  }

  LaunchedEffect(state.level, state.searchQuery, state.filter) {
    val (branchCode, groupCode) = when (val level = state.level) {
      CurriculumLevel.Branches -> null to null
      is CurriculumLevel.Groups -> level.branchCode to null
      is CurriculumLevel.Concepts -> level.branchCode to level.groupCode
    }
    onContextChanged(branchCode, groupCode, state.searchQuery, state.filter)
  }

  // Clamp invalid route parameters cleanly to Branch Explorer.
  LaunchedEffect(manifest, state.level) {
    val invalid = when (val level = state.level) {
      CurriculumLevel.Branches -> false
      is CurriculumLevel.Groups -> manifest.branchByCode(level.branchCode) == null
      is CurriculumLevel.Concepts ->
        manifest.branchByCode(level.branchCode) == null ||
          manifest.groupByCode(level.groupCode) == null
    }
    if (invalid) {
      state = state.copy(level = CurriculumLevel.Branches, selectedDetail = null)
    }
  }

  BackHandler(enabled = state.canStepUpInternally) {
    state = when {
      state.selectedDetail != null -> state.copy(selectedDetail = null)
      state.level is CurriculumLevel.Concepts -> {
        val current = state.level as CurriculumLevel.Concepts
        state.copy(level = CurriculumLevel.Groups(current.branchCode))
      }
      state.level is CurriculumLevel.Groups ->
        state.copy(level = CurriculumLevel.Branches)
      else -> state
    }
  }

  val searchResults = remember(searchIndex, state.searchQuery, state.filter) {
    if (state.searchQuery.isBlank()) {
      emptyList()
    } else {
      searchIndex.search(query = state.searchQuery, filter = state.filter)
    }
  }

  val colors = LabTokens.colors
  val spacing = LabTokens.spacing

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("curriculum_explorer_screen"),
  ) {
    val isWide = maxWidth >= 720.dp
    val isCompactWidth = maxWidth < 420.dp
    val detailPaneWidth = (maxWidth * 0.36f).coerceIn(290.dp, 360.dp)
    val gutter = if (maxWidth >= 600.dp) spacing.screenGutterExpanded else spacing.screenGutterCompact

    Row(modifier = Modifier.fillMaxSize()) {
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight(),
      ) {
        CurriculumControlsHeader(
          manifest = manifest,
          state = state,
          resultCount = if (state.isSearching) searchResults.size else null,
          horizontalPadding = gutter,
          onQueryChange = { q -> state = state.copy(searchQuery = q) },
          onClearQuery = { state = state.copy(searchQuery = "") },
          onSelectFilter = { f -> state = state.copy(filter = f) },
          onNavigateLevel = { target ->
            state = state.copy(level = target, searchQuery = "", selectedDetail = null)
          },
        )

        HorizontalDivider(color = colors.divider, thickness = LabTokens.shapes.dividerThickness)

        if (state.isSearching) {
          CurriculumSearchResultsList(
            results = searchResults,
            selectedDetail = state.selectedDetail,
            horizontalPadding = gutter,
            onClearSearch = { state = state.copy(searchQuery = "") },
            onSelectHit = { hit ->
              state = when (hit) {
                is CurriculumSearchResult.ConceptHit ->
                  state.copy(selectedDetail = CurriculumDetailSelection.Concept(hit.concept))
                is CurriculumSearchResult.GroupedOutlineHit ->
                  state.copy(selectedDetail = CurriculumDetailSelection.GroupedOutline(hit.entry))
                is CurriculumSearchResult.GroupHit ->
                  state.copy(
                    level = CurriculumLevel.Concepts(hit.group.branchCode, hit.group.code),
                    searchQuery = "",
                    selectedDetail = null,
                  )
              }
            },
          )
        } else {
          when (val level = state.level) {
            CurriculumLevel.Branches -> BranchExplorerList(
              manifest = manifest,
              filter = state.filter,
              isCompactWidth = isCompactWidth,
              horizontalPadding = gutter,
              onSelectBranch = { branchCode ->
                state = state.copy(
                  level = CurriculumLevel.Groups(branchCode),
                  selectedDetail = null,
                )
              },
            )

            is CurriculumLevel.Groups -> {
              val branch = manifest.branchByCode(level.branchCode)
              if (branch != null) {
                GroupExplorerList(
                  branch = branch,
                  issues = manifest.issuesForBranch(branch.code),
                  filter = state.filter,
                  horizontalPadding = gutter,
                  onSelectGroup = { groupCode ->
                    state = state.copy(
                      level = CurriculumLevel.Concepts(branch.code, groupCode),
                      selectedDetail = null,
                    )
                  },
                )
              }
            }

            is CurriculumLevel.Concepts -> {
              val branch = manifest.branchByCode(level.branchCode)
              val group = manifest.groupByCode(level.groupCode)
              if (branch != null && group != null) {
                ConceptExplorerList(
                  branch = branch,
                  group = group,
                  filter = state.filter,
                  selectedDetail = state.selectedDetail,
                  horizontalPadding = gutter,
                  onSelectConcept = { concept ->
                    state = state.copy(
                      selectedDetail = CurriculumDetailSelection.Concept(concept),
                    )
                  },
                  onSelectOutline = { entry ->
                    state = state.copy(
                      selectedDetail = CurriculumDetailSelection.GroupedOutline(entry),
                    )
                  },
                )
              }
            }
          }
        }
      }

      // Canonical supporting pane on wide landscape windows.
      if (isWide) {
        VerticalDivider(color = colors.divider, thickness = LabTokens.shapes.dividerThickness)
        Box(
          modifier = Modifier
            .width(detailPaneWidth)
            .fillMaxHeight()
            .background(colors.surface)
            .testTag("curriculum_concept_detail_pane"),
        ) {
          val detail = state.selectedDetail
          if (detail != null) {
            val contextPair = detailContextFor(manifest, detail)
            Column(
              modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            ) {
              CurriculumConceptDetailContent(
                selection = detail,
                branchName = contextPair.branchName,
                groupTitle = contextPair.groupTitle,
                groupIdRange = contextPair.groupIdRange,
                isPriority = contextPair.isPriority,
                isPostponed = contextPair.isPostponed,
                onOpenLaunchTarget = onOpenLaunchTarget,
                onDismiss = { state = state.copy(selectedDetail = null) },
              )
            }
          } else {
            Column(
              modifier = Modifier
                .fillMaxSize()
                .padding(spacing.lg),
              verticalArrangement = Arrangement.Center,
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Text(
                text = stringResource(R.string.curriculum_detail_empty_title),
                style = LabTokens.typography.cardTitle,
                color = colors.textSecondary,
              )
              Spacer(modifier = Modifier.height(spacing.xs))
              Text(
                text = stringResource(R.string.curriculum_detail_empty_body),
                style = LabTokens.typography.bodySecondary,
                color = colors.textMuted,
              )
            }
          }
        }
      }
    }

    // Modal bottom sheet for Concept Detail on compact portrait windows.
    val activeDetail = state.selectedDetail
    if (!isWide && activeDetail != null) {
      val contextPair = detailContextFor(manifest, activeDetail)
      val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
      ModalBottomSheet(
        onDismissRequest = { state = state.copy(selectedDetail = null) },
        sheetState = sheetState,
        containerColor = colors.surfaceElevated,
        contentColor = colors.textPrimary,
        modifier = Modifier.testTag("curriculum_concept_detail_sheet"),
      ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          CurriculumConceptDetailContent(
            selection = activeDetail,
            branchName = contextPair.branchName,
            groupTitle = contextPair.groupTitle,
            groupIdRange = contextPair.groupIdRange,
            isPriority = contextPair.isPriority,
            isPostponed = contextPair.isPostponed,
            onOpenLaunchTarget = { target ->
              state = state.copy(selectedDetail = null)
              onOpenLaunchTarget(target)
            },
            onDismiss = { state = state.copy(selectedDetail = null) },
          )
          Spacer(modifier = Modifier.height(spacing.md))
        }
      }
    }
  }
}

@Composable
private fun CurriculumControlsHeader(
  manifest: CurriculumManifest,
  state: CurriculumExplorerState,
  resultCount: Int?,
  horizontalPadding: androidx.compose.ui.unit.Dp,
  onQueryChange: (String) -> Unit,
  onClearQuery: () -> Unit,
  onSelectFilter: (CurriculumSearchFilter) -> Unit,
  onNavigateLevel: (CurriculumLevel) -> Unit,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val focusManager = LocalFocusManager.current

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .background(colors.surface)
      .padding(horizontal = horizontalPadding, vertical = spacing.sm),
    verticalArrangement = Arrangement.spacedBy(spacing.xs),
  ) {
    // Breadcrumb trail
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .testTag("curriculum_breadcrumb_row"),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TextButton(
        onClick = { onNavigateLevel(CurriculumLevel.Branches) },
        contentPadding = PaddingValues(horizontal = spacing.xs, vertical = 0.dp),
        modifier = Modifier
          .heightIn(min = spacing.minTouchTarget)
          .testTag("curriculum_breadcrumb_branches"),
      ) {
        Text(
          text = stringResource(R.string.curriculum_breadcrumb_all),
          style = LabTokens.typography.label.copy(
            fontWeight = if (state.level is CurriculumLevel.Branches && !state.isSearching) {
              FontWeight.Bold
            } else {
              FontWeight.Medium
            },
          ),
          color = if (state.level is CurriculumLevel.Branches && !state.isSearching) {
            colors.textPrimary
          } else {
            colors.info
          },
        )
      }

      val branchCode = state.activeBranchCode
      if (branchCode != null && !state.isSearching) {
        val branch = manifest.branchByCode(branchCode)
        Icon(
          imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
          contentDescription = null,
          tint = colors.textMuted,
          modifier = Modifier.size(16.dp),
        )
        TextButton(
          onClick = { onNavigateLevel(CurriculumLevel.Groups(branchCode)) },
          contentPadding = PaddingValues(horizontal = spacing.xs, vertical = 0.dp),
          modifier = Modifier
            .heightIn(min = spacing.minTouchTarget)
            .testTag("curriculum_breadcrumb_branch_$branchCode"),
        ) {
          Text(
            text = branch?.code ?: branchCode,
            style = LabTokens.typography.label.copy(
              fontWeight = if (state.level is CurriculumLevel.Groups) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (state.level is CurriculumLevel.Groups) colors.textPrimary else colors.info,
          )
        }
      }

      if (state.level is CurriculumLevel.Concepts && !state.isSearching) {
        Icon(
          imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
          contentDescription = null,
          tint = colors.textMuted,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text = state.level.groupCode,
          style = LabTokens.typography.label.copy(fontWeight = FontWeight.Bold),
          color = colors.textPrimary,
          modifier = Modifier.padding(horizontal = spacing.xs),
        )
      }

      if (state.isSearching && resultCount != null) {
        Icon(
          imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
          contentDescription = null,
          tint = colors.textMuted,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text = stringResource(R.string.curriculum_search_results_count, resultCount),
          style = LabTokens.typography.label.copy(fontWeight = FontWeight.Bold),
          color = colors.textPrimary,
          modifier = Modifier
            .padding(horizontal = spacing.xs)
            .testTag("curriculum_search_count"),
        )
      }
    }

    // Offline Search Input
    OutlinedTextField(
      value = state.searchQuery,
      onValueChange = onQueryChange,
      singleLine = true,
      placeholder = {
        Text(
          text = stringResource(R.string.curriculum_search_placeholder),
          style = LabTokens.typography.bodySecondary,
          color = colors.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      },
      leadingIcon = {
        Icon(
          imageVector = Icons.Outlined.Search,
          contentDescription = null,
          tint = colors.textSecondary,
        )
      },
      trailingIcon = {
        if (state.searchQuery.isNotEmpty()) {
          IconButton(
            onClick = onClearQuery,
            modifier = Modifier.testTag("curriculum_search_clear_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Clear,
              contentDescription = stringResource(R.string.cd_curriculum_clear_search),
              tint = colors.textSecondary,
            )
          }
        }
      },
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
      shape = LabTokens.shapes.control,
      colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = colors.surfaceContainer,
        unfocusedContainerColor = colors.surfaceContainer,
        focusedBorderColor = colors.borderFocused,
        unfocusedBorderColor = colors.borderSubtle,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        cursorColor = colors.info,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = spacing.minTouchTarget)
        .testTag("curriculum_search_input"),
    )

    // Filter chips
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      LabPresetChip(
        label = stringResource(R.string.curriculum_filter_all),
        selected = state.filter == CurriculumSearchFilter.ALL,
        onClick = { onSelectFilter(CurriculumSearchFilter.ALL) },
        accentColor = colors.info,
        testTag = "curriculum_filter_all",
      )
      LabPresetChip(
        label = stringResource(R.string.curriculum_filter_ready, manifest.totalReadyCount),
        selected = state.filter == CurriculumSearchFilter.READY,
        onClick = { onSelectFilter(CurriculumSearchFilter.READY) },
        accentColor = colors.success,
        testTag = "curriculum_filter_ready",
      )
      LabPresetChip(
        label = stringResource(R.string.curriculum_filter_planned),
        selected = state.filter == CurriculumSearchFilter.PLANNED,
        onClick = { onSelectFilter(CurriculumSearchFilter.PLANNED) },
        accentColor = colors.textSecondary,
        testTag = "curriculum_filter_planned",
      )
    }
  }
}

@Composable
private fun BranchExplorerList(
  manifest: CurriculumManifest,
  filter: CurriculumSearchFilter,
  isCompactWidth: Boolean,
  horizontalPadding: androidx.compose.ui.unit.Dp,
  onSelectBranch: (String) -> Unit,
) {
  val spacing = LabTokens.spacing
  val colors = LabTokens.colors
  val filteredBranches = remember(manifest, filter) {
    when (filter) {
      CurriculumSearchFilter.ALL -> manifest.branches
      CurriculumSearchFilter.READY -> manifest.branches.filter { it.readyCount > 0 }
      CurriculumSearchFilter.PLANNED -> manifest.branches
    }
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .testTag("curriculum_branch_list"),
    contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = spacing.md),
    verticalArrangement = Arrangement.spacedBy(spacing.sm),
  ) {
    item(key = "summary_header") {
      Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        LabSectionHeader(
          title = stringResource(R.string.curriculum_branches_title),
          subtitle = stringResource(
            R.string.curriculum_manifest_meta,
            manifest.curriculumVersion,
            manifest.referenceEdition,
          ),
        )
        if (isCompactWidth) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              LabMetricTile(
                label = stringResource(R.string.curriculum_stat_branches),
                value = manifest.summary.branchCount.toString(),
                modifier = Modifier.weight(1f),
              )
              LabMetricTile(
                label = stringResource(R.string.curriculum_stat_groups),
                value = manifest.summary.groupCount.toString(),
                modifier = Modifier.weight(1f),
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              LabMetricTile(
                label = stringResource(R.string.curriculum_stat_concepts),
                value = manifest.summary.declaredConceptCount.toString(),
                modifier = Modifier.weight(1f),
              )
              LabMetricTile(
                label = stringResource(R.string.curriculum_stat_ready),
                value = manifest.totalReadyCount.toString(),
                accentColor = colors.success,
                modifier = Modifier.weight(1f),
              )
            }
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          ) {
            LabMetricTile(
              label = stringResource(R.string.curriculum_stat_branches),
              value = manifest.summary.branchCount.toString(),
              modifier = Modifier.weight(1f),
            )
            LabMetricTile(
              label = stringResource(R.string.curriculum_stat_groups),
              value = manifest.summary.groupCount.toString(),
              modifier = Modifier.weight(1f),
            )
            LabMetricTile(
              label = stringResource(R.string.curriculum_stat_concepts),
              value = manifest.summary.declaredConceptCount.toString(),
              modifier = Modifier.weight(1f),
            )
            LabMetricTile(
              label = stringResource(R.string.curriculum_stat_ready),
              value = manifest.totalReadyCount.toString(),
              accentColor = colors.success,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }

    items(items = filteredBranches, key = { it.code }) { branch ->
      CurriculumBranchCard(
        branch = branch,
        onClick = { onSelectBranch(branch.code) },
      )
    }

    item(key = "disclaimer") {
      LabSurface(
        tone = LabSurfaceTone.CONTAINER,
        shape = LabTokens.shapes.control,
        contentPadding = PaddingValues(spacing.sm),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = manifest.implementationStatusDisclaimer,
          style = LabTokens.typography.bodySecondary,
          color = colors.textMuted,
        )
      }
    }
  }
}

@Composable
private fun GroupExplorerList(
  branch: com.example.curriculum.CurriculumBranch,
  issues: List<com.example.curriculum.CurriculumDataQualityIssue>,
  filter: CurriculumSearchFilter,
  horizontalPadding: androidx.compose.ui.unit.Dp,
  onSelectGroup: (String) -> Unit,
) {
  val spacing = LabTokens.spacing
  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(curriculumBranchId(branch.code))
  val filteredGroups = remember(branch, filter) {
    when (filter) {
      CurriculumSearchFilter.ALL -> branch.groups
      CurriculumSearchFilter.READY -> branch.groups.filter { it.readyCount > 0 }
      CurriculumSearchFilter.PLANNED -> branch.groups
    }
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .testTag("curriculum_group_list"),
    contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = spacing.md),
    verticalArrangement = Arrangement.spacedBy(spacing.sm),
  ) {
    item(key = "branch_header") {
      Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        LabSectionHeader(
          title = "${branch.code} · ${branch.name}",
          subtitle = stringResource(
            R.string.curriculum_branch_detail_subtitle,
            branch.groupCount,
            branch.priorityGroupCount,
            branch.declaredConceptCount,
          ),
          trailing = {
            if (branch.readyCount > 0) {
              LabStatusBadge(
                label = stringResource(R.string.curriculum_badge_ready_count, branch.readyCount),
                kind = LabStatusKind.READY,
              )
            }
          },
        )
        if (issues.isNotEmpty()) {
          CurriculumDataQualityBanner(issues = issues)
        }
      }
    }

    items(items = filteredGroups, key = { it.code }) { group ->
      CurriculumGroupCard(
        group = group,
        accent = accent,
        onClick = { onSelectGroup(group.code) },
      )
    }
  }
}

@Composable
private fun ConceptExplorerList(
  branch: com.example.curriculum.CurriculumBranch,
  group: com.example.curriculum.CurriculumGroup,
  filter: CurriculumSearchFilter,
  selectedDetail: CurriculumDetailSelection?,
  horizontalPadding: androidx.compose.ui.unit.Dp,
  onSelectConcept: (com.example.curriculum.CurriculumConcept) -> Unit,
  onSelectOutline: (com.example.curriculum.CurriculumGroupedDescription) -> Unit,
) {
  val spacing = LabTokens.spacing
  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(curriculumBranchId(branch.code))

  val filteredConcepts = remember(group, filter) {
    when (filter) {
      CurriculumSearchFilter.ALL -> group.concepts
      CurriculumSearchFilter.READY -> group.concepts.filter {
        it.status == CurriculumImplementationStatus.READY
      }
      CurriculumSearchFilter.PLANNED -> group.concepts.filter {
        it.status == CurriculumImplementationStatus.PLANNED
      }
    }
  }

  val showGroupedOutlines = group.isGroupedOutlineOnly && filter != CurriculumSearchFilter.READY

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .testTag("curriculum_concept_list"),
    contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = spacing.md),
    verticalArrangement = Arrangement.spacedBy(spacing.xs),
  ) {
    item(key = "group_header") {
      Column(
        modifier = Modifier.padding(bottom = spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        LabSectionHeader(
          title = "${group.code} · ${group.title}",
          subtitle = stringResource(
            R.string.curriculum_group_header_subtitle,
            group.idRange,
            group.declaredConceptCount,
            group.listedIdPositionCount,
          ),
        )
        if (group.postponementNote != null) {
          LabSurface(
            tone = LabSurfaceTone.CONTAINER,
            shape = LabTokens.shapes.control,
            borderColor = colors.warning.copy(alpha = 0.5f),
            contentPadding = PaddingValues(spacing.sm),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = group.postponementNote,
              style = LabTokens.typography.bodySecondary,
              color = colors.warning,
            )
          }
        }
        group.sourceNotes.forEach { note ->
          LabSurface(
            tone = LabSurfaceTone.CONTAINER,
            shape = LabTokens.shapes.control,
            contentPadding = PaddingValues(spacing.sm),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = note,
              style = LabTokens.typography.bodySecondary,
              color = colors.textSecondary,
            )
          }
        }
      }
    }

    if (group.isGroupedOutlineOnly) {
      if (showGroupedOutlines) {
        items(
          items = group.groupedDescriptions,
          key = { "${it.groupCode}:${it.idRange}:${it.orderIndex}" },
        ) { outline ->
          val selected = (selectedDetail as? CurriculumDetailSelection.GroupedOutline)?.entry == outline
          CurriculumGroupedDescriptionCard(
            entry = outline,
            accent = accent,
            selected = selected,
            onClick = { onSelectOutline(outline) },
          )
        }
      } else {
        item(key = "no_ready_in_outline") {
          EmptyFilteredCard(message = stringResource(R.string.curriculum_filter_empty_ready))
        }
      }
    } else if (filteredConcepts.isEmpty()) {
      item(key = "no_concepts_for_filter") {
        EmptyFilteredCard(message = stringResource(R.string.curriculum_filter_empty_ready))
      }
    } else {
      items(items = filteredConcepts, key = { it.id }) { concept ->
        val selected = (selectedDetail as? CurriculumDetailSelection.Concept)?.concept?.id == concept.id
        CurriculumConceptRow(
          concept = concept,
          accent = accent,
          selected = selected,
          onClick = { onSelectConcept(concept) },
        )
      }
    }
  }
}

@Composable
private fun CurriculumSearchResultsList(
  results: List<CurriculumSearchResult>,
  selectedDetail: CurriculumDetailSelection?,
  horizontalPadding: androidx.compose.ui.unit.Dp,
  onClearSearch: () -> Unit,
  onSelectHit: (CurriculumSearchResult) -> Unit,
) {
  val spacing = LabTokens.spacing
  val colors = LabTokens.colors

  if (results.isEmpty()) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = horizontalPadding, vertical = spacing.xl)
        .testTag("curriculum_search_empty_state"),
      contentAlignment = Alignment.TopCenter,
    ) {
      LabSurface(
        tone = LabSurfaceTone.CONTAINER,
        shape = LabTokens.shapes.card,
        contentPadding = PaddingValues(spacing.lg),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          Icon(
            imageVector = Icons.Outlined.SearchOff,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(28.dp),
          )
          Text(
            text = stringResource(R.string.curriculum_search_empty_title),
            style = LabTokens.typography.cardTitle,
            color = colors.textPrimary,
          )
          Text(
            text = stringResource(R.string.curriculum_search_empty_body),
            style = LabTokens.typography.bodySecondary,
            color = colors.textSecondary,
          )
          TextButton(
            onClick = onClearSearch,
            modifier = Modifier
              .heightIn(min = spacing.minTouchTarget)
              .testTag("curriculum_search_empty_clear_button"),
          ) {
            Text(
              text = stringResource(R.string.curriculum_action_clear_search),
              style = LabTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
              color = colors.info,
            )
          }
        }
      }
    }
    return
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .testTag("curriculum_search_results_list"),
    contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = spacing.sm),
    verticalArrangement = Arrangement.spacedBy(spacing.xs),
  ) {
    items(items = results, key = { it.stableKey }) { hit ->
      val selected = when {
        hit is CurriculumSearchResult.ConceptHit &&
          selectedDetail is CurriculumDetailSelection.Concept ->
          selectedDetail.concept.id == hit.concept.id
        hit is CurriculumSearchResult.GroupedOutlineHit &&
          selectedDetail is CurriculumDetailSelection.GroupedOutline ->
          selectedDetail.entry == hit.entry
        else -> false
      }
      CurriculumSearchResultRow(
        hit = hit,
        selected = selected,
        onClick = { onSelectHit(hit) },
      )
    }
  }
}

@Composable
private fun EmptyFilteredCard(message: String) {
  val spacing = LabTokens.spacing
  val colors = LabTokens.colors
  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    shape = LabTokens.shapes.control,
    contentPadding = PaddingValues(spacing.md),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Text(
      text = message,
      style = LabTokens.typography.bodySecondary,
      color = colors.textSecondary,
    )
  }
}

private data class DetailContext(
  val branchName: String,
  val groupTitle: String,
  val groupIdRange: String,
  val isPriority: Boolean,
  val isPostponed: Boolean,
)

private fun detailContextFor(
  manifest: CurriculumManifest,
  detail: CurriculumDetailSelection,
): DetailContext {
  val branchCode = when (detail) {
    is CurriculumDetailSelection.Concept -> detail.concept.branchCode
    is CurriculumDetailSelection.GroupedOutline -> detail.entry.branchCode
  }
  val groupCode = when (detail) {
    is CurriculumDetailSelection.Concept -> detail.concept.groupCode
    is CurriculumDetailSelection.GroupedOutline -> detail.entry.groupCode
  }
  val branch = manifest.branchByCode(branchCode)
  val group = manifest.groupByCode(groupCode)
  return DetailContext(
    branchName = branch?.name ?: branchCode,
    groupTitle = group?.title ?: groupCode,
    groupIdRange = group?.idRange.orEmpty(),
    isPriority = group?.isPriority ?: false,
    isPostponed = group?.isPostponed ?: false,
  )
}
