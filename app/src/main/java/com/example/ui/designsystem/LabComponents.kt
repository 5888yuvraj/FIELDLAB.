package com.example.ui.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Tonal elevation levels for [LabSurface]. */
enum class LabSurfaceTone {
  BASE,
  ELEVATED,
  CONTAINER,
}

/** Semantic states supported by [LabStatusBadge]. */
enum class LabStatusKind {
  READY,
  PLANNED,
  ACTIVE,
  INFO,
  WARNING,
  ERROR,
}

/**
 * Standardized tonal container with subtle hairline border.
 * When [onClick] is supplied, guarantees the `48.dp` minimum interactive touch target.
 */
@Composable
fun LabSurface(
  modifier: Modifier = Modifier,
  tone: LabSurfaceTone = LabSurfaceTone.BASE,
  shape: Shape = LabTokens.shapes.card,
  borderColor: Color = LabTokens.colors.borderSubtle,
  borderWidth: Dp = LabTokens.shapes.borderWidth,
  contentPadding: PaddingValues = PaddingValues(LabTokens.spacing.cardPaddingCompact),
  onClick: (() -> Unit)? = null,
  testTag: String? = null,
  contentDescription: String? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val bg = when (tone) {
    LabSurfaceTone.BASE -> LabTokens.colors.surface
    LabSurfaceTone.ELEVATED -> LabTokens.colors.surfaceElevated
    LabSurfaceTone.CONTAINER -> LabTokens.colors.surfaceContainer
  }
  val taggedModifier = modifier
    .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    .then(
      if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
      } else {
        Modifier
      },
    )

  if (onClick != null) {
    Surface(
      onClick = onClick,
      shape = shape,
      color = bg,
      border = BorderStroke(borderWidth, borderColor),
      modifier = taggedModifier.heightIn(min = LabTokens.spacing.minTouchTarget),
    ) {
      Column(modifier = Modifier.padding(contentPadding), content = content)
    }
  } else {
    Surface(
      shape = shape,
      color = bg,
      border = BorderStroke(borderWidth, borderColor),
      modifier = taggedModifier,
    ) {
      Column(modifier = Modifier.padding(contentPadding), content = content)
    }
  }
}

/**
 * Consistent section title with optional supporting subtitle and trailing action or badge slot.
 */
@Composable
fun LabSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  trailing: (@Composable () -> Unit)? = null,
  testTag: String? = null,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = title,
        style = LabTokens.typography.sectionTitle,
        color = LabTokens.colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.semantics { heading() },
      )
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = LabTokens.typography.bodySecondary,
          color = LabTokens.colors.textSecondary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (trailing != null) {
      Spacer(modifier = Modifier.width(LabTokens.spacing.xs))
      trailing()
    }
  }
}

/**
 * Compact semantic status indicator pill for ready, planned, active, and informational states.
 */
@Composable
fun LabStatusBadge(
  label: String,
  kind: LabStatusKind,
  modifier: Modifier = Modifier,
  accentOverride: Color? = null,
  showDot: Boolean = true,
  contentDescription: String? = null,
  testTag: String? = null,
) {
  val colors = LabTokens.colors
  val (fg, bg) = when (kind) {
    LabStatusKind.READY -> (accentOverride ?: colors.success) to colors.successContainer
    LabStatusKind.PLANNED -> (accentOverride ?: colors.textSecondary) to colors.surfaceContainer
    LabStatusKind.ACTIVE -> (accentOverride ?: colors.info) to (accentOverride?.copy(alpha = 0.18f) ?: colors.infoContainer)
    LabStatusKind.INFO -> (accentOverride ?: colors.info) to (accentOverride?.copy(alpha = 0.16f) ?: colors.infoContainer)
    LabStatusKind.WARNING -> (accentOverride ?: colors.warning) to colors.warningContainer
    LabStatusKind.ERROR -> (accentOverride ?: colors.error) to colors.errorContainer
  }

  Surface(
    shape = LabTokens.shapes.badge,
    color = bg,
    border = BorderStroke(LabTokens.shapes.borderWidth, fg.copy(alpha = 0.45f)),
    modifier = modifier
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
      .then(
        if (contentDescription != null) {
          Modifier.semantics { this.contentDescription = contentDescription }
        } else {
          Modifier
        },
      ),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = LabTokens.spacing.xs, vertical = LabTokens.spacing.xxs),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (showDot) {
        Box(
          modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(fg),
        )
      }
      Text(
        text = label,
        style = LabTokens.typography.badge,
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Scientific measurement readout tile featuring a clear label, tabular-numeral value,
 * optional SI unit, and semantic accent color.
 */
@Composable
fun LabMetricTile(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
  unit: String? = null,
  accentColor: Color = LabTokens.colors.textPrimary,
  supportingText: String? = null,
  testTag: String? = null,
) {
  val accessibilitySummary = buildString {
    append(label)
    append(": ")
    append(value)
    if (!unit.isNullOrBlank()) {
      append(' ')
      append(unit)
    }
    if (!supportingText.isNullOrBlank()) {
      append(", ")
      append(supportingText)
    }
  }

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    shape = LabTokens.shapes.control,
    contentPadding = PaddingValues(horizontal = LabTokens.spacing.sm, vertical = LabTokens.spacing.xs),
    testTag = testTag,
    contentDescription = accessibilitySummary,
    modifier = modifier,
  ) {
    Text(
      text = label,
      style = LabTokens.typography.microLabel,
      color = LabTokens.colors.textMuted,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Spacer(modifier = Modifier.height(2.dp))
    Row(
      verticalAlignment = Alignment.Bottom,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = value,
        style = LabTokens.typography.telemetryValue,
        color = accentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (!unit.isNullOrBlank()) {
        Text(
          text = unit,
          style = LabTokens.typography.microLabel,
          color = LabTokens.colors.textSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (!supportingText.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = supportingText,
        style = LabTokens.typography.bodySecondary,
        color = LabTokens.colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Selectable preset chip adhering to `48.dp` minimum touch height and semantic branch accents.
 */
@Composable
fun LabPresetChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  accentColor: Color = LabTokens.colors.info,
  enabled: Boolean = true,
  contentDescription: String? = null,
  testTag: String? = null,
) {
  val colors = LabTokens.colors
  val containerColor = when {
    !enabled -> colors.surface
    selected -> accentColor.copy(alpha = 0.16f)
    else -> colors.surfaceContainer
  }
  val borderColor = when {
    !enabled -> colors.borderSubtle.copy(alpha = 0.5f)
    selected -> accentColor
    else -> colors.borderSubtle
  }
  val textColor = when {
    !enabled -> colors.textDisabled
    selected -> accentColor
    else -> colors.textPrimary
  }

  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = LabTokens.shapes.chip,
    color = containerColor,
    border = BorderStroke(
      width = if (selected) LabTokens.shapes.borderWidthFocused else LabTokens.shapes.borderWidth,
      color = borderColor,
    ),
    modifier = modifier
      .heightIn(min = LabTokens.spacing.minTouchTarget)
      .semantics {
        role = Role.Tab
        this.selected = selected
        if (contentDescription != null) {
          this.contentDescription = contentDescription
        }
      }
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = LabTokens.spacing.sm, vertical = LabTokens.spacing.xs),
    ) {
      Text(
        text = label,
        style = LabTokens.typography.label.copy(
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = textColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Reusable container for mathematical formulas, physical assumptions, and explanatory text.
 * Supports static display or collapsible header interaction (`48.dp` minimum touch target).
 */
@Composable
fun LabEquationCard(
  label: String,
  formula: String,
  modifier: Modifier = Modifier,
  explanation: String? = null,
  assumptions: String? = null,
  accentColor: Color = LabTokens.colors.info,
  collapsible: Boolean = false,
  expanded: Boolean = true,
  onToggleExpanded: (() -> Unit)? = null,
  toggleContentDescription: String? = null,
  testTag: String? = null,
  toggleTestTag: String? = null,
) {
  val colors = LabTokens.colors
  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    shape = LabTokens.shapes.card,
    contentPadding = PaddingValues(0.dp),
    testTag = testTag,
    modifier = modifier.fillMaxWidth(),
  ) {
    if (collapsible && onToggleExpanded != null) {
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = LabTokens.spacing.minTouchTarget)
          .then(
            if (toggleContentDescription != null) {
              Modifier.semantics { contentDescription = toggleContentDescription }
            } else {
              Modifier
            },
          )
          .then(if (toggleTestTag != null) Modifier.testTag(toggleTestTag) else Modifier),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LabTokens.spacing.md, vertical = LabTokens.spacing.sm),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = label,
            style = LabTokens.typography.cardTitle,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }

    if (!collapsible || expanded) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(
            start = LabTokens.spacing.md,
            end = LabTokens.spacing.md,
            top = if (collapsible) 0.dp else LabTokens.spacing.sm,
            bottom = LabTokens.spacing.sm,
          ),
        verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
      ) {
        if (!collapsible) {
          Text(
            text = label,
            style = LabTokens.typography.microLabel,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface)
            .padding(horizontal = LabTokens.spacing.sm, vertical = LabTokens.spacing.xs),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = Modifier
              .width(3.dp)
              .height(22.dp)
              .clip(CircleShape)
              .background(accentColor),
          )
          Spacer(modifier = Modifier.width(LabTokens.spacing.xs))
          Text(
            text = formula,
            style = LabTokens.typography.equation,
            color = accentColor,
          )
        }

        if (!explanation.isNullOrBlank()) {
          Text(
            text = explanation,
            style = LabTokens.typography.bodySecondary,
            color = colors.textSecondary,
          )
        }
        if (!assumptions.isNullOrBlank()) {
          Text(
            text = assumptions,
            style = LabTokens.typography.microLabel,
            color = colors.textMuted,
          )
        }
      }
    }
  }
}
