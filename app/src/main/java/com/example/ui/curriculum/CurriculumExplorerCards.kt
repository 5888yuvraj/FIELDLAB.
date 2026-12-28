package com.example.ui.curriculum

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.curriculum.CurriculumBranch
import com.example.curriculum.CurriculumConcept
import com.example.curriculum.CurriculumDataQualityIssue
import com.example.curriculum.CurriculumGroup
import com.example.curriculum.CurriculumGroupedDescription
import com.example.curriculum.CurriculumImplementationStatus
import com.example.curriculum.CurriculumLaunchTarget
import com.example.curriculum.CurriculumSearchResult
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens

@Composable
internal fun CurriculumBranchCard(
  branch: CurriculumBranch,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(curriculumBranchId(branch.code))
  val accentContainer = colors.branches.containerFor(accent)

  LabSurface(
    modifier = modifier.fillMaxWidth(),
    tone = LabSurfaceTone.BASE,
    shape = LabTokens.shapes.card,
    borderColor = colors.borderSubtle,
    contentPadding = PaddingValues(0.dp),
    onClick = onClick,
    testTag = "curriculum_branch_card_${branch.code}",
    contentDescription = stringResource(R.string.cd_curriculum_open_branch, branch.name),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(3.dp)
        .background(accent),
    )

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(spacing.cardPaddingCompact),
      verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          modifier = Modifier.weight(1f),
        ) {
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(8.dp))
              .background(accentContainer)
              .padding(horizontal = spacing.xs, vertical = spacing.xxs),
          ) {
            Text(
              text = branch.code,
              style = LabTokens.typography.telemetryValue.copy(fontWeight = FontWeight.Bold),
              color = accent,
            )
          }
          Text(
            text = stringResource(R.string.curriculum_part_label, branch.part),
            style = LabTokens.typography.microLabel,
            color = colors.textMuted,
          )
        }

        if (branch.readyCount > 0) {
          LabStatusBadge(
            label = stringResource(R.string.curriculum_badge_ready_count, branch.readyCount),
            kind = LabStatusKind.READY,
            testTag = "curriculum_branch_badge_${branch.code}",
          )
        } else {
          LabStatusBadge(
            label = stringResource(R.string.curriculum_badge_planned),
            kind = LabStatusKind.PLANNED,
            testTag = "curriculum_branch_badge_${branch.code}",
          )
        }
      }

      Text(
        text = branch.name,
        style = LabTokens.typography.cardTitle,
        color = colors.textPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      if (branch.sectionHeadingName != null && branch.sectionHeadingName != branch.name) {
        Text(
          text = stringResource(R.string.curriculum_alt_heading, branch.sectionHeadingName),
          style = LabTokens.typography.microLabel,
          color = colors.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val countsText = if (branch.enumeratedConceptCount == 0) {
          stringResource(
            R.string.curriculum_branch_counts_grouped,
            branch.groupCount,
            branch.declaredConceptCount,
          )
        } else {
          stringResource(
            R.string.curriculum_branch_counts,
            branch.groupCount,
            branch.declaredConceptCount,
          )
        }
        Text(
          text = countsText,
          style = LabTokens.typography.bodySecondary,
          color = colors.textSecondary,
          modifier = Modifier.weight(1f),
        )
        Icon(
          imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
          contentDescription = null,
          tint = accent,
          modifier = Modifier.size(20.dp),
        )
      }

      if (branch.hasHeaderCountDiscrepancy) {
        Text(
          text = stringResource(
            R.string.curriculum_header_discrepancy_note,
            branch.sumOfGroupHeaderDeclaredCounts,
            branch.declaredConceptCount,
          ),
          style = LabTokens.typography.microLabel,
          color = colors.warning,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CurriculumGroupCard(
  group: CurriculumGroup,
  accent: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing

  LabSurface(
    modifier = modifier.fillMaxWidth(),
    tone = LabSurfaceTone.BASE,
    shape = LabTokens.shapes.card,
    borderColor = if (group.isPostponed) colors.warning.copy(alpha = 0.45f) else colors.borderSubtle,
    contentPadding = PaddingValues(spacing.cardPaddingCompact),
    onClick = onClick,
    testTag = "curriculum_group_card_${group.code}",
    contentDescription = stringResource(R.string.cd_curriculum_open_group, group.title),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${group.code}  ·  ${group.idRange}",
          style = LabTokens.typography.telemetryValue,
          color = accent,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Icon(
          imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
          contentDescription = null,
          tint = colors.textMuted,
          modifier = Modifier.size(20.dp),
        )
      }

      Text(
        text = group.title,
        style = LabTokens.typography.cardTitle,
        color = colors.textPrimary,
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.xxs),
      ) {
        if (group.readyCount > 0) {
          LabStatusBadge(
            label = stringResource(R.string.curriculum_badge_ready_count, group.readyCount),
            kind = LabStatusKind.READY,
          )
        } else {
          LabStatusBadge(
            label = stringResource(R.string.curriculum_badge_planned),
            kind = LabStatusKind.PLANNED,
          )
        }

        LabStatusBadge(
          label = if (group.isPriority) {
            stringResource(R.string.curriculum_badge_priority)
          } else {
            stringResource(R.string.curriculum_badge_non_priority)
          },
          kind = if (group.isPriority) LabStatusKind.INFO else LabStatusKind.PLANNED,
          accentOverride = if (group.isPriority) accent else colors.textMuted,
          showDot = false,
        )

        if (group.isPostponed) {
          LabStatusBadge(
            label = stringResource(R.string.curriculum_badge_postponed),
            kind = LabStatusKind.WARNING,
          )
        }

        if (group.isGroupedOutlineOnly) {
          LabStatusBadge(
            label = stringResource(R.string.curriculum_badge_grouped_outline),
            kind = LabStatusKind.INFO,
            showDot = false,
          )
        }
      }

      val countLine = if (group.declaredConceptCount != group.listedIdPositionCount) {
        stringResource(
          R.string.curriculum_group_counts_mismatch,
          group.declaredConceptCount,
          group.listedIdPositionCount,
        )
      } else {
        stringResource(R.string.curriculum_group_counts, group.declaredConceptCount)
      }
      Text(
        text = countLine,
        style = LabTokens.typography.bodySecondary,
        color = if (group.declaredConceptCount != group.listedIdPositionCount) {
          colors.warning
        } else {
          colors.textSecondary
        },
      )
    }
  }
}

@Composable
internal fun CurriculumConceptRow(
  concept: CurriculumConcept,
  accent: Color,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val isReady = concept.status == CurriculumImplementationStatus.READY

  LabSurface(
    modifier = modifier.fillMaxWidth(),
    tone = if (selected) LabSurfaceTone.ELEVATED else LabSurfaceTone.BASE,
    shape = LabTokens.shapes.control,
    borderColor = if (selected) accent else colors.borderSubtle,
    borderWidth = if (selected) LabTokens.shapes.borderWidthFocused else LabTokens.shapes.borderWidth,
    contentPadding = PaddingValues(horizontal = spacing.sm, vertical = spacing.xs),
    onClick = onClick,
    testTag = "curriculum_concept_row_${concept.id}",
    contentDescription = stringResource(R.string.cd_curriculum_open_concept, concept.id, concept.name),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = spacing.minTouchTarget - spacing.sm),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      Box(
        modifier = Modifier
          .width(56.dp)
          .clip(RoundedCornerShape(6.dp))
          .background(if (isReady) colors.successContainer else colors.surfaceContainer)
          .padding(horizontal = 6.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = concept.id,
          style = LabTokens.typography.telemetryValue.copy(fontWeight = FontWeight.SemiBold),
          color = if (isReady) colors.success else accent,
          maxLines = 1,
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = concept.name,
          style = LabTokens.typography.body.copy(fontWeight = FontWeight.Medium),
          color = colors.textPrimary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        concept.mapping?.let { mapping ->
          Text(
            text = "${mapping.workbenchLabel} · ${mapping.implementationLabel}",
            style = LabTokens.typography.microLabel,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      LabStatusBadge(
        label = if (isReady) {
          stringResource(R.string.curriculum_badge_ready)
        } else {
          stringResource(R.string.curriculum_badge_planned)
        },
        kind = if (isReady) LabStatusKind.READY else LabStatusKind.PLANNED,
        showDot = isReady,
      )
    }
  }
}

@Composable
internal fun CurriculumGroupedDescriptionCard(
  entry: CurriculumGroupedDescription,
  accent: Color,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing

  LabSurface(
    modifier = modifier.fillMaxWidth(),
    tone = if (selected) LabSurfaceTone.ELEVATED else LabSurfaceTone.BASE,
    shape = LabTokens.shapes.control,
    borderColor = if (selected) accent else colors.borderSubtle,
    contentPadding = PaddingValues(spacing.cardPaddingCompact),
    onClick = onClick,
    testTag = "curriculum_outline_card_${entry.groupCode}_${entry.orderIndex}",
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = entry.idRange,
          style = LabTokens.typography.telemetryValue.copy(fontWeight = FontWeight.SemiBold),
          color = accent,
        )
        LabStatusBadge(
          label = stringResource(R.string.curriculum_badge_planned),
          kind = LabStatusKind.PLANNED,
          showDot = false,
        )
      }
      Text(
        text = entry.description,
        style = LabTokens.typography.body,
        color = colors.textPrimary,
      )
    }
  }
}

@Composable
internal fun CurriculumSearchResultRow(
  hit: CurriculumSearchResult,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(curriculumBranchId(hit.branchCode))

  val (codeLabel, titleText, isReady, tagSuffix) = when (hit) {
    is CurriculumSearchResult.ConceptHit -> Quadruple(
      hit.concept.id,
      hit.concept.name,
      hit.concept.status == CurriculumImplementationStatus.READY,
      "concept_${hit.concept.id}",
    )
    is CurriculumSearchResult.GroupHit -> Quadruple(
      hit.group.code,
      hit.group.title,
      hit.group.readyCount > 0,
      "group_${hit.group.code}",
    )
    is CurriculumSearchResult.GroupedOutlineHit -> Quadruple(
      hit.entry.idRange,
      hit.entry.description,
      false,
      "outline_${hit.entry.groupCode}_${hit.entry.orderIndex}",
    )
  }

  LabSurface(
    modifier = modifier.fillMaxWidth(),
    tone = if (selected) LabSurfaceTone.ELEVATED else LabSurfaceTone.BASE,
    shape = LabTokens.shapes.control,
    borderColor = if (selected) accent else colors.borderSubtle,
    contentPadding = PaddingValues(horizontal = spacing.sm, vertical = spacing.xs),
    onClick = onClick,
    testTag = "curriculum_search_hit_$tagSuffix",
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = spacing.minTouchTarget - spacing.sm),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(6.dp))
          .background(colors.branches.containerFor(accent))
          .padding(horizontal = 6.dp, vertical = 4.dp),
      ) {
        Text(
          text = codeLabel,
          style = LabTokens.typography.telemetryValue.copy(fontWeight = FontWeight.SemiBold),
          color = accent,
          maxLines = 1,
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = titleText,
          style = LabTokens.typography.body.copy(fontWeight = FontWeight.Medium),
          color = colors.textPrimary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = hit.matchContext,
          style = LabTokens.typography.microLabel,
          color = colors.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      LabStatusBadge(
        label = when (hit) {
          is CurriculumSearchResult.GroupHit ->
            if (isReady) {
              stringResource(R.string.curriculum_badge_ready_count, hit.group.readyCount)
            } else {
              stringResource(R.string.curriculum_badge_group)
            }
          else ->
            if (isReady) {
              stringResource(R.string.curriculum_badge_ready)
            } else {
              stringResource(R.string.curriculum_badge_planned)
            }
        },
        kind = when {
          isReady -> LabStatusKind.READY
          hit is CurriculumSearchResult.GroupHit -> LabStatusKind.INFO
          else -> LabStatusKind.PLANNED
        },
        showDot = isReady,
      )
    }
  }
}

@Composable
internal fun CurriculumDataQualityBanner(
  issues: List<CurriculumDataQualityIssue>,
  modifier: Modifier = Modifier,
) {
  if (issues.isEmpty()) return
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val hasWarning = issues.any { it.severity == "WARNING" }

  LabSurface(
    modifier = modifier.fillMaxWidth(),
    tone = LabSurfaceTone.CONTAINER,
    shape = LabTokens.shapes.control,
    borderColor = if (hasWarning) colors.warning.copy(alpha = 0.5f) else colors.borderSubtle,
    contentPadding = PaddingValues(spacing.sm),
    testTag = "curriculum_dqi_banner",
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        Icon(
          imageVector = if (hasWarning) Icons.Outlined.WarningAmber else Icons.Outlined.Info,
          contentDescription = null,
          tint = if (hasWarning) colors.warning else colors.info,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = stringResource(R.string.curriculum_source_notes_title),
          style = LabTokens.typography.microLabel,
          color = if (hasWarning) colors.warning else colors.textPrimary,
        )
      }
      issues.forEach { issue ->
        Text(
          text = "${issue.id}: ${issue.summary}",
          style = LabTokens.typography.bodySecondary,
          color = colors.textSecondary,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CurriculumConceptDetailContent(
  selection: CurriculumDetailSelection,
  branchName: String,
  groupTitle: String,
  groupIdRange: String,
  isPriority: Boolean,
  isPostponed: Boolean,
  onOpenLaunchTarget: (CurriculumLaunchTarget) -> Unit,
  onDismiss: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing

  val branchCode = when (selection) {
    is CurriculumDetailSelection.Concept -> selection.concept.branchCode
    is CurriculumDetailSelection.GroupedOutline -> selection.entry.branchCode
  }
  val groupCode = when (selection) {
    is CurriculumDetailSelection.Concept -> selection.concept.groupCode
    is CurriculumDetailSelection.GroupedOutline -> selection.entry.groupCode
  }
  val accent = colors.branches.accentFor(curriculumBranchId(branchCode))

  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(spacing.md),
    verticalArrangement = Arrangement.spacedBy(spacing.sm),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val idText = when (selection) {
        is CurriculumDetailSelection.Concept -> selection.concept.id
        is CurriculumDetailSelection.GroupedOutline -> selection.entry.idRange
      }
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(8.dp))
          .background(colors.branches.containerFor(accent))
          .padding(horizontal = spacing.xs, vertical = spacing.xxs),
      ) {
        Text(
          text = idText,
          style = LabTokens.typography.telemetryValue.copy(fontWeight = FontWeight.Bold),
          color = accent,
        )
      }

      if (onDismiss != null) {
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("curriculum_detail_close_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = stringResource(R.string.cd_curriculum_close_detail),
            tint = colors.textSecondary,
          )
        }
      }
    }

    Text(
      text = when (selection) {
        is CurriculumDetailSelection.Concept -> selection.concept.name
        is CurriculumDetailSelection.GroupedOutline -> selection.entry.description
      },
      style = LabTokens.typography.screenTitle,
      color = colors.textPrimary,
      modifier = Modifier.semantics { heading() },
    )

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      verticalArrangement = Arrangement.spacedBy(spacing.xxs),
    ) {
      val isReady = selection is CurriculumDetailSelection.Concept &&
        selection.concept.status == CurriculumImplementationStatus.READY
      LabStatusBadge(
        label = if (isReady) {
          stringResource(R.string.curriculum_badge_ready)
        } else {
          stringResource(R.string.curriculum_badge_planned)
        },
        kind = if (isReady) LabStatusKind.READY else LabStatusKind.PLANNED,
        testTag = "curriculum_detail_status_badge",
      )
      LabStatusBadge(
        label = if (isPriority) {
          stringResource(R.string.curriculum_badge_priority)
        } else {
          stringResource(R.string.curriculum_badge_non_priority)
        },
        kind = if (isPriority) LabStatusKind.INFO else LabStatusKind.PLANNED,
        showDot = false,
      )
      if (isPostponed) {
        LabStatusBadge(
          label = stringResource(R.string.curriculum_badge_postponed),
          kind = LabStatusKind.WARNING,
        )
      }
    }

    HorizontalDivider(color = colors.divider, thickness = LabTokens.shapes.dividerThickness)

    DetailMetaRow(
      label = stringResource(R.string.curriculum_detail_branch),
      value = "$branchCode · $branchName",
    )
    DetailMetaRow(
      label = stringResource(R.string.curriculum_detail_group),
      value = "$groupCode · $groupTitle ($groupIdRange)",
    )

    when (selection) {
      is CurriculumDetailSelection.Concept -> {
        val mapping = selection.concept.mapping
        if (mapping != null) {
          Surface(
            shape = LabTokens.shapes.control,
            color = colors.successContainer,
            border = androidx.compose.foundation.BorderStroke(
              LabTokens.shapes.borderWidth,
              colors.success.copy(alpha = 0.45f),
            ),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(spacing.sm),
              verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Science,
                  contentDescription = null,
                  tint = colors.success,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = stringResource(R.string.curriculum_detail_verified_title),
                  style = LabTokens.typography.microLabel,
                  color = colors.success,
                )
              }
              Text(
                text = "${mapping.workbenchLabel} — ${mapping.implementationLabel}",
                style = LabTokens.typography.body.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
              )
              Text(
                text = mapping.notes,
                style = LabTokens.typography.bodySecondary,
                color = colors.textSecondary,
              )
              Text(
                text = stringResource(R.string.curriculum_detail_engine_ref, mapping.engineName),
                style = LabTokens.typography.microLabel,
                color = colors.textMuted,
              )
              if (mapping.workbenchOnlyReason != null) {
                Text(
                  text = mapping.workbenchOnlyReason,
                  style = LabTokens.typography.microLabel,
                  color = colors.warning,
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(spacing.xxs))

          Button(
            onClick = { onOpenLaunchTarget(mapping.launchTarget) },
            colors = ButtonDefaults.buttonColors(
              containerColor = accent,
              contentColor = colors.onAccent,
            ),
            shape = LabTokens.shapes.control,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = spacing.minTouchTarget)
              .testTag("curriculum_detail_open_workbench_button"),
          ) {
            Text(
              text = if (mapping.isExactTarget) {
                stringResource(R.string.curriculum_action_open_workbench, mapping.implementationLabel)
              } else {
                stringResource(R.string.curriculum_action_open_workbench_only, mapping.workbenchLabel)
              },
              style = LabTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
            )
            Spacer(modifier = Modifier.width(spacing.xs))
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
          }
        } else {
          LabSurface(
            tone = LabSurfaceTone.CONTAINER,
            shape = LabTokens.shapes.control,
            contentPadding = PaddingValues(spacing.sm),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = stringResource(R.string.curriculum_detail_planned_desc),
              style = LabTokens.typography.bodySecondary,
              color = colors.textSecondary,
            )
          }
        }
      }

      is CurriculumDetailSelection.GroupedOutline -> {
        LabSurface(
          tone = LabSurfaceTone.CONTAINER,
          shape = LabTokens.shapes.control,
          contentPadding = PaddingValues(spacing.sm),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = stringResource(R.string.curriculum_detail_grouped_outline_desc),
            style = LabTokens.typography.bodySecondary,
            color = colors.textSecondary,
          )
        }
      }
    }
  }
}

@Composable
private fun DetailMetaRow(
  label: String,
  value: String,
) {
  val colors = LabTokens.colors
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
      text = label,
      style = LabTokens.typography.microLabel,
      color = colors.textMuted,
    )
    Text(
      text = value,
      style = LabTokens.typography.bodySecondary.copy(fontWeight = FontWeight.Medium),
      color = colors.textPrimary,
    )
  }
}

private data class Quadruple<A, B, C, D>(
  val first: A,
  val second: B,
  val third: C,
  val fourth: D,
)
