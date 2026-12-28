package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSectionHeader
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens

/** Sections available inside the Oscillations & Waves inspector (sheet or docked side pane). */
enum class OscillationsInspectorTab {
  CONTROLS,
  MEASUREMENTS,
  THEORY,
}

/**
 * Compact workspace header for Oscillations & Waves.
 * Replaces the legacy 10-row selector wall with a clear mode-picker trigger, category identity,
 * Theory shortcut, and Inspector shortcut (compact windows).
 */
@Composable
fun OscillationsWorkspaceHeader(
  activeMode: OscillationsMode,
  onOpenModeBrowser: () -> Unit,
  onOpenTheory: () -> Unit,
  onOpenInspector: () -> Unit,
  showInspectorAction: Boolean,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val wavesAccent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val meta = modeMetaFor(activeMode)
  val pickerCd = stringResource(R.string.cd_osc_open_mode_picker, stringResource(meta.labelRes))

  Surface(
    color = colors.surface,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = spacing.xs, vertical = spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Tactile active-mode selector trigger opening the searchable 28-mode browser.
        Surface(
          onClick = onOpenModeBrowser,
          shape = LabTokens.shapes.control,
          color = colors.surfaceContainer,
          border = BorderStroke(LabTokens.shapes.borderWidth, colors.borderSubtle),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = spacing.minTouchTarget)
            .semantics { contentDescription = pickerCd }
            .testTag("osc_open_mode_picker_button"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = spacing.sm, vertical = spacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          ) {
            Icon(
              imageVector = Icons.Outlined.GridView,
              contentDescription = null,
              tint = wavesAccent,
              modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(meta.labelRes),
                style = LabTokens.typography.cardTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = stringResource(meta.category.titleRes),
                style = LabTokens.typography.microLabel,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            LabStatusBadge(
              label = "${OSCILLATIONS_MODE_CATALOG.size}",
              kind = LabStatusKind.INFO,
              accentOverride = wavesAccent,
              showDot = false,
            )
            Icon(
              imageVector = Icons.Outlined.ExpandMore,
              contentDescription = null,
              tint = colors.textSecondary,
              modifier = Modifier.size(18.dp),
            )
          }
        }

        Spacer(modifier = Modifier.width(spacing.xxs))

        IconButton(
          onClick = onOpenTheory,
          modifier = Modifier.testTag("osc_theory_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
            contentDescription = stringResource(R.string.osc_action_theory),
            tint = wavesAccent,
            modifier = Modifier.size(22.dp),
          )
        }

        if (showInspectorAction) {
          IconButton(
            onClick = onOpenInspector,
            modifier = Modifier.testTag("osc_inspector_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Tune,
              contentDescription = stringResource(R.string.osc_action_inspector),
              tint = colors.textPrimary,
              modifier = Modifier.size(22.dp),
            )
          }
        }
      }

      HorizontalDivider(
        thickness = LabTokens.shapes.dividerThickness,
        color = colors.divider,
      )
    }
  }
}

/**
 * Single sleek horizontal strip replacing the fixed 10-row selector wall.
 * Always keeps the 5 core quick-switch tabs visible (preserving test tags & instant switching)
 * plus the active non-core mode chip when browsing deeper modules.
 */
@Composable
fun OscillationsQuickModeStrip(
  activeMode: OscillationsMode,
  onSelectMode: (OscillationsMode) -> Unit,
  onOpenAllModes: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val wavesAccent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val showExtraActive = activeMode !in OSCILLATIONS_CORE_QUICK_MODES

  Surface(
    color = colors.surface,
    modifier = modifier
      .fillMaxWidth()
      .testTag("oscillations_mode_selector"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = spacing.xs, vertical = spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OSCILLATIONS_CORE_QUICK_MODES.forEach { mode ->
          val meta = modeMetaFor(mode)
          LabPresetChip(
            label = stringResource(meta.shortLabelRes ?: meta.labelRes),
            selected = activeMode == mode,
            accentColor = wavesAccent,
            onClick = { onSelectMode(mode) },
            testTag = meta.testTag,
          )
        }

        if (showExtraActive) {
          val activeMeta = modeMetaFor(activeMode)
          LabPresetChip(
            label = stringResource(activeMeta.labelRes),
            selected = true,
            accentColor = wavesAccent,
            onClick = onOpenAllModes,
            testTag = activeMeta.testTag,
          )
        }
      }

      HorizontalDivider(
        thickness = LabTokens.shapes.dividerThickness,
        color = colors.divider,
      )
    }
  }
}

/**
 * Searchable, category-grouped modal bottom sheet exposing all 28 implemented modes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OscillationsModeBrowserSheet(
  activeMode: OscillationsMode,
  onSelectMode: (OscillationsMode) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val wavesAccent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)

  var query by rememberSaveable { mutableStateOf("") }
  var selectedCategory by rememberSaveable { mutableStateOf<OscillationsCategory?>(null) }

  // Resolve display labels once per composition for responsive offline search filtering.
  val localizedCatalog = OSCILLATIONS_MODE_CATALOG.map { meta ->
    Triple(
      meta,
      stringResource(meta.labelRes),
      "${stringResource(meta.summaryRes)} ${stringResource(meta.category.titleRes)} ${meta.equation}",
    )
  }

  val filteredItems = remember(query, selectedCategory, localizedCatalog) {
    val needle = query.trim().lowercase()
    localizedCatalog.filter { (meta, label, searchable) ->
      val catMatch = selectedCategory == null || meta.category == selectedCategory
      val queryMatch = needle.isEmpty() ||
        label.lowercase().contains(needle) ||
        searchable.lowercase().contains(needle)
      catMatch && queryMatch
    }
  }

  val grouped = remember(filteredItems) {
    filteredItems.groupBy { it.first.category }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = colors.surface,
    contentColor = colors.textPrimary,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .fillMaxHeight(0.88f)
        .testTag("osc_mode_browser_sheet"),
    ) {
      // Sheet header
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = spacing.md, vertical = spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          modifier = Modifier.weight(1f),
        ) {
          Text(
            text = stringResource(R.string.osc_browser_title),
            style = LabTokens.typography.screenTitle,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
          )
          LabStatusBadge(
            label = "${filteredItems.size}/${OSCILLATIONS_MODE_CATALOG.size}",
            kind = LabStatusKind.INFO,
            accentOverride = wavesAccent,
            showDot = false,
            testTag = "osc_mode_browser_count",
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("osc_mode_browser_close"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = stringResource(R.string.osc_action_close_browser),
            tint = colors.textSecondary,
          )
        }
      }

      // Search input
      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = {
          Text(
            text = stringResource(R.string.osc_browser_search_hint),
            style = LabTokens.typography.body,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        leadingIcon = {
          Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = colors.textMuted,
          )
        },
        trailingIcon = {
          if (query.isNotEmpty()) {
            IconButton(
              onClick = { query = "" },
              modifier = Modifier.testTag("osc_mode_search_clear"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Clear,
                contentDescription = stringResource(R.string.osc_action_clear_search),
                tint = colors.textSecondary,
              )
            }
          }
        },
        singleLine = true,
        shape = LabTokens.shapes.control,
        colors = OutlinedTextFieldDefaults.colors(
          focusedBorderColor = wavesAccent,
          unfocusedBorderColor = colors.borderSubtle,
          focusedContainerColor = colors.surfaceContainer,
          unfocusedContainerColor = colors.surfaceContainer,
          focusedTextColor = colors.textPrimary,
          unfocusedTextColor = colors.textPrimary,
          cursorColor = wavesAccent,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = spacing.md, vertical = spacing.xs)
          .testTag("osc_mode_search_input"),
      )

      // Category filter chips
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = spacing.md, vertical = spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        LabPresetChip(
          label = stringResource(R.string.osc_cat_all),
          selected = selectedCategory == null,
          accentColor = wavesAccent,
          onClick = { selectedCategory = null },
          testTag = "osc_cat_all",
        )
        OscillationsCategory.entries.forEach { cat ->
          LabPresetChip(
            label = stringResource(cat.shortTitleRes),
            selected = selectedCategory == cat,
            accentColor = wavesAccent,
            onClick = { selectedCategory = cat },
            testTag = cat.testTag,
          )
        }
      }

      Spacer(modifier = Modifier.height(spacing.xs))
      HorizontalDivider(thickness = LabTokens.shapes.dividerThickness, color = colors.divider)

      if (filteredItems.isEmpty()) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(spacing.lg),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = stringResource(R.string.osc_browser_empty),
            style = LabTokens.typography.body,
            color = colors.textSecondary,
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .testTag("osc_mode_browser_list"),
          contentPadding = PaddingValues(horizontal = spacing.md, vertical = spacing.sm),
          verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          OscillationsCategory.entries.forEach { category ->
            val rows = grouped[category].orEmpty()
            if (rows.isNotEmpty()) {
              item(key = "header_${category.name}") {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.xs, bottom = spacing.xxs),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                  Box(
                    modifier = Modifier
                      .size(6.dp)
                      .clip(CircleShape)
                      .background(wavesAccent),
                  )
                  Text(
                    text = stringResource(category.titleRes),
                    style = LabTokens.typography.microLabel,
                    color = wavesAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }

              items(rows, key = { it.first.mode.name }) { (meta, label, _) ->
                val isSelected = meta.mode == activeMode
                LabSurface(
                  tone = if (isSelected) LabSurfaceTone.ELEVATED else LabSurfaceTone.CONTAINER,
                  shape = LabTokens.shapes.control,
                  borderColor = if (isSelected) wavesAccent else colors.borderSubtle,
                  borderWidth = if (isSelected) LabTokens.shapes.borderWidthFocused else LabTokens.shapes.borderWidth,
                  contentPadding = PaddingValues(horizontal = spacing.sm, vertical = spacing.xs),
                  onClick = {
                    onSelectMode(meta.mode)
                    onDismiss()
                  },
                  testTag = "osc_browser_item_${meta.mode.name.lowercase()}",
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = label,
                      style = LabTokens.typography.cardTitle,
                      color = if (isSelected) wavesAccent else colors.textPrimary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f),
                    )
                    if (isSelected) {
                      Spacer(modifier = Modifier.width(spacing.xs))
                      LabStatusBadge(
                        label = stringResource(R.string.osc_badge_active),
                        kind = LabStatusKind.ACTIVE,
                        accentOverride = wavesAccent,
                        showDot = false,
                      )
                    }
                  }
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text = stringResource(meta.summaryRes),
                    style = LabTokens.typography.bodySecondary,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Spacer(modifier = Modifier.height(4.dp))
                  Text(
                    text = meta.equation,
                    style = LabTokens.typography.microLabel,
                    color = wavesAccent.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

/**
 * Shared three-tab inspector panel (Controls / Measurements / Theory) tailored to the active mode.
 * Hosted in a [ModalBottomSheet] on compact portrait screens and docked on wide/landscape windows.
 */
@Composable
fun OscillationsInspectorPanel(
  activeMode: OscillationsMode,
  activeTab: OscillationsInspectorTab,
  onSelectTab: (OscillationsInspectorTab) -> Unit,
  onOpenModeBrowser: () -> Unit,
  modifier: Modifier = Modifier,
  onClose: (() -> Unit)? = null,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val wavesAccent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val meta = modeMetaFor(activeMode)

  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(colors.surface)
      .testTag("osc_inspector_panel"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = spacing.md, end = spacing.xs, top = spacing.xs, bottom = spacing.xxs),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        modifier = Modifier.weight(1f),
      ) {
        Text(
          text = stringResource(R.string.osc_inspector_title),
          style = LabTokens.typography.screenTitle,
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.semantics { heading() },
        )
        LabStatusBadge(
          label = stringResource(meta.category.shortTitleRes),
          kind = LabStatusKind.INFO,
          accentOverride = wavesAccent,
          showDot = false,
        )
      }
      if (onClose != null) {
        IconButton(
          onClick = onClose,
          modifier = Modifier.testTag("osc_inspector_close_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = stringResource(R.string.osc_inspector_close),
            tint = colors.textSecondary,
          )
        }
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = spacing.md, vertical = spacing.xs),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      OscInspectorTabButton(
        label = stringResource(R.string.em_inspector_tab_controls),
        selected = activeTab == OscillationsInspectorTab.CONTROLS,
        accentColor = wavesAccent,
        onClick = { onSelectTab(OscillationsInspectorTab.CONTROLS) },
        testTag = "osc_inspector_tab_controls",
        modifier = Modifier.weight(1f),
      )
      OscInspectorTabButton(
        label = stringResource(R.string.em_inspector_tab_measurements),
        selected = activeTab == OscillationsInspectorTab.MEASUREMENTS,
        accentColor = wavesAccent,
        onClick = { onSelectTab(OscillationsInspectorTab.MEASUREMENTS) },
        testTag = "osc_inspector_tab_measurements",
        modifier = Modifier.weight(1f),
      )
      OscInspectorTabButton(
        label = stringResource(R.string.em_inspector_tab_theory),
        selected = activeTab == OscillationsInspectorTab.THEORY,
        accentColor = wavesAccent,
        onClick = { onSelectTab(OscillationsInspectorTab.THEORY) },
        testTag = "osc_inspector_tab_theory",
        modifier = Modifier.weight(1f),
      )
    }

    HorizontalDivider(thickness = LabTokens.shapes.dividerThickness, color = colors.divider)

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f, fill = false)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = spacing.md, vertical = spacing.md),
      verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
      when (activeTab) {
        OscillationsInspectorTab.CONTROLS -> {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("osc_inspector_controls_content"),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
          ) {
            LabSectionHeader(
              title = stringResource(meta.labelRes),
              subtitle = stringResource(meta.category.titleRes),
            )
            LabSurface(
              tone = LabSurfaceTone.CONTAINER,
              shape = LabTokens.shapes.control,
              contentPadding = PaddingValues(spacing.sm),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = stringResource(R.string.osc_inspector_controls_note),
                style = LabTokens.typography.bodySecondary,
                color = colors.textSecondary,
              )
            }
            LabSurface(
              tone = LabSurfaceTone.ELEVATED,
              shape = LabTokens.shapes.control,
              borderColor = wavesAccent,
              contentPadding = PaddingValues(horizontal = spacing.sm, vertical = spacing.sm),
              onClick = onOpenModeBrowser,
              testTag = "osc_inspector_browse_modes_button",
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.GridView,
                    contentDescription = null,
                    tint = wavesAccent,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(
                    text = stringResource(R.string.osc_inspector_switch_mode),
                    style = LabTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                  )
                }
                LabStatusBadge(
                  label = "${OSCILLATIONS_MODE_CATALOG.size}",
                  kind = LabStatusKind.INFO,
                  accentOverride = wavesAccent,
                  showDot = false,
                )
              }
            }
          }
        }

        OscillationsInspectorTab.MEASUREMENTS -> {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("osc_inspector_measurements_content"),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
          ) {
            LabSectionHeader(title = stringResource(R.string.osc_inspector_meas_title))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              LabMetricTile(
                label = stringResource(R.string.osc_meas_active_mode),
                value = stringResource(meta.shortLabelRes ?: meta.labelRes),
                accentColor = wavesAccent,
                modifier = Modifier.weight(1f),
              )
              LabMetricTile(
                label = stringResource(R.string.osc_meas_catalog_count),
                value = "${OSCILLATIONS_MODE_CATALOG.size}",
                accentColor = colors.textPrimary,
                modifier = Modifier.weight(1f),
              )
            }
            LabMetricTile(
              label = stringResource(R.string.osc_meas_category),
              value = stringResource(meta.category.shortTitleRes),
              supportingText = stringResource(meta.category.titleRes),
              accentColor = wavesAccent,
              modifier = Modifier.fillMaxWidth(),
            )
            LabSurface(
              tone = LabSurfaceTone.CONTAINER,
              shape = LabTokens.shapes.control,
              contentPadding = PaddingValues(spacing.sm),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = stringResource(R.string.osc_inspector_meas_note),
                style = LabTokens.typography.bodySecondary,
                color = colors.textSecondary,
              )
            }
          }
        }

        OscillationsInspectorTab.THEORY -> {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("osc_inspector_theory_content"),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
          ) {
            LabSectionHeader(
              title = stringResource(meta.labelRes),
              trailing = {
                LabStatusBadge(
                  label = stringResource(meta.category.shortTitleRes),
                  kind = LabStatusKind.ACTIVE,
                  accentOverride = wavesAccent,
                  showDot = false,
                )
              },
            )
            LabEquationCard(
              label = stringResource(R.string.osc_theory_relation_label),
              formula = meta.equation,
              explanation = stringResource(meta.summaryRes),
              assumptions = meta.assumptions,
              accentColor = wavesAccent,
            )
            LabSurface(
              tone = LabSurfaceTone.CONTAINER,
              shape = LabTokens.shapes.control,
              contentPadding = PaddingValues(spacing.sm),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = stringResource(R.string.osc_theory_footer_note),
                style = LabTokens.typography.bodySecondary,
                color = colors.textSecondary,
              )
            }
          }
        }
      }
      Spacer(modifier = Modifier.height(spacing.xs))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OscillationsInspectorSheet(
  activeMode: OscillationsMode,
  activeTab: OscillationsInspectorTab,
  onSelectTab: (OscillationsInspectorTab) -> Unit,
  onOpenModeBrowser: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = LabTokens.colors.surface,
    contentColor = LabTokens.colors.textPrimary,
  ) {
    OscillationsInspectorPanel(
      activeMode = activeMode,
      activeTab = activeTab,
      onSelectTab = onSelectTab,
      onOpenModeBrowser = onOpenModeBrowser,
      onClose = onDismiss,
    )
  }
}

@Composable
private fun OscInspectorTabButton(
  label: String,
  selected: Boolean,
  accentColor: Color,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  Surface(
    onClick = onClick,
    shape = LabTokens.shapes.control,
    color = if (selected) accentColor.copy(alpha = 0.16f) else colors.surfaceContainer,
    border = BorderStroke(
      width = if (selected) LabTokens.shapes.borderWidthFocused else LabTokens.shapes.borderWidth,
      color = if (selected) accentColor else colors.borderSubtle,
    ),
    modifier = modifier
      .heightIn(min = LabTokens.spacing.minTouchTarget)
      .semantics {
        role = Role.Tab
        this.selected = selected
      }
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = LabTokens.spacing.xs, vertical = LabTokens.spacing.xs),
    ) {
      Text(
        text = label,
        style = LabTokens.typography.label.copy(
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) accentColor else colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
