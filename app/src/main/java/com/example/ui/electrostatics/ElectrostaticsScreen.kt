package com.example.ui.electrostatics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens

/**
 * Electrostatics Precision Bench covering Branch `E` concepts `E1–E14`, `E17–E43`, and `E45–E77` (`74` modes).
 * `E15`, `E16`, and `E44` remain reused unchanged in the Electromagnetism particle sandbox.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ElectrostaticsScreen(
  modifier: Modifier = Modifier,
  initialMode: ElectrostaticsMode = ElectrostaticsMode.ELECTRIC_CHARGE,
  launchKey: String? = null,
  viewModel: ElectrostaticsViewModel = viewModel(),
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)

  var selectedGroup by rememberSaveable { mutableStateOf(ElectrostaticsGroup.ALL) }
  var selectedMode by rememberSaveable { mutableStateOf(initialMode) }
  var selectedTab by rememberSaveable { mutableStateOf(ElectrostaticsInspectorTab.CONTROLS) }
  var showCompactSheet by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(launchKey, initialMode) {
    if (launchKey != null) {
      selectedMode = initialMode
      selectedGroup = ElectrostaticsGroup.ALL
    }
  }

  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val (metrics, interpretation) = remember(selectedMode, uiState) {
    viewModel.metricsFor(selectedMode, uiState)
  }
  val visibleModes = remember(selectedGroup) { ElectrostaticsMode.filterByGroup(selectedGroup) }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("electrostatics_screen"),
  ) {
    // Group selector
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = spacing.sm, vertical = spacing.xs),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      ElectrostaticsGroup.entries.forEach { group ->
        LabPresetChip(
          label = stringResource(group.labelRes),
          selected = group == selectedGroup,
          onClick = {
            selectedGroup = group
            val filtered = ElectrostaticsMode.filterByGroup(group)
            if (selectedMode !in filtered) selectedMode = filtered.first()
          },
          accentColor = accent,
          testTag = "electro_group_chip_${group.name.lowercase()}",
        )
      }
    }

    // Mode selector
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = spacing.sm)
        .padding(bottom = spacing.xs),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      visibleModes.forEach { mode ->
        LabPresetChip(
          label = "${mode.curriculumId} · ${stringResource(mode.shortLabelRes)}",
          selected = mode == selectedMode,
          onClick = { selectedMode = mode },
          accentColor = accent,
          testTag = "electro_mode_chip_${mode.curriculumId.lowercase()}",
        )
      }
    }

    HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.6f))

    // Main workspace
    BoxWithConstraints(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .testTag(selectedMode.contentTestTag),
    ) {
      val isWide = maxWidth >= 720.dp
      if (isWide) {
        Row(modifier = Modifier.fillMaxSize()) {
          Column(
            modifier = Modifier
              .weight(1f)
              .fillMaxHeight()
              .padding(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
          ) {
            ElectrostaticsStageCanvas(
              mode = selectedMode,
              uiState = uiState,
              accentColor = accent,
              contentDescription = stringResource(selectedMode.titleRes),
              modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            )
            ElectrostaticsBottomStrip(
              interpretation = interpretation,
              accent = accent,
              onReset = { viewModel.resetMode(selectedMode) },
              onOpenInspector = null,
            )
          }
          Surface(
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderSubtle.copy(alpha = 0.6f)),
            modifier = Modifier
              .width(340.dp)
              .fillMaxHeight(),
          ) {
            ElectrostaticsInspectorBody(
              mode = selectedMode,
              selectedTab = selectedTab,
              onSelectTab = { selectedTab = it },
              uiState = uiState,
              metrics = metrics,
              accent = accent,
              vm = viewModel,
            )
          }
        }
      } else {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(spacing.sm),
          verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          ElectrostaticsStageCanvas(
            mode = selectedMode,
            uiState = uiState,
            accentColor = accent,
            contentDescription = stringResource(selectedMode.titleRes),
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
          )
          ElectrostaticsCompactMetricsRow(metrics, accent)
          ElectrostaticsBottomStrip(
            interpretation = interpretation,
            accent = accent,
            onReset = { viewModel.resetMode(selectedMode) },
            onOpenInspector = { showCompactSheet = true },
          )
        }
      }
    }
  }

  if (showCompactSheet) {
    ModalBottomSheet(
      onDismissRequest = { showCompactSheet = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = colors.surface,
    ) {
      Box(modifier = Modifier.fillMaxWidth().height(420.dp)) {
        ElectrostaticsInspectorBody(
          mode = selectedMode,
          selectedTab = selectedTab,
          onSelectTab = { selectedTab = it },
          uiState = uiState,
          metrics = metrics,
          accent = accent,
          vm = viewModel,
        )
      }
    }
  }
}

@Composable
private fun ElectrostaticsCompactMetricsRow(
  metrics: List<ElectrostaticsMetric>,
  accent: Color,
) {
  val colors = LabTokens.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
  ) {
    metrics.take(3).forEach { m ->
      Surface(
        color = colors.surfaceContainer.copy(alpha = 0.7f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, colors.borderSubtle.copy(alpha = 0.6f)),
      ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
          Text(m.label, style = LabTokens.typography.microLabel, color = colors.textMuted, maxLines = 1)
          Text(
            "${m.value} ${m.unit}".trim(),
            style = LabTokens.typography.telemetryCompact,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun ElectrostaticsBottomStrip(
  interpretation: String,
  accent: Color,
  onReset: () -> Unit,
  onOpenInspector: (() -> Unit)?,
) {
  val colors = LabTokens.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .background(colors.surface, RoundedCornerShape(8.dp))
      .border(1.dp, colors.borderSubtle.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
      .padding(horizontal = 8.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    IconButton(onClick = onReset, modifier = Modifier.testTag("electro_reset_button")) {
      Icon(Icons.Outlined.RestartAlt, contentDescription = "Reset", tint = colors.textSecondary, modifier = Modifier.size(20.dp))
    }
    Text(
      text = interpretation,
      style = LabTokens.typography.bodySecondary,
      color = colors.textSecondary,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (onOpenInspector != null) {
      IconButton(onClick = onOpenInspector, modifier = Modifier.testTag("electro_open_inspector_button")) {
        Icon(Icons.Outlined.Tune, contentDescription = "Controls", tint = accent, modifier = Modifier.size(20.dp))
      }
    }
  }
}

@Composable
private fun ElectrostaticsInspectorBody(
  mode: ElectrostaticsMode,
  selectedTab: ElectrostaticsInspectorTab,
  onSelectTab: (ElectrostaticsInspectorTab) -> Unit,
  uiState: ElectrostaticsUiState,
  metrics: List<ElectrostaticsMetric>,
  accent: Color,
  vm: ElectrostaticsViewModel,
) {
  val colors = LabTokens.colors
  Column(modifier = Modifier.fillMaxSize()) {
    TabRow(selectedTabIndex = selectedTab.ordinal, containerColor = colors.surface, contentColor = accent) {
      ElectrostaticsInspectorTab.entries.forEach { tab ->
        Tab(
          selected = tab == selectedTab,
          onClick = { onSelectTab(tab) },
          text = { Text(stringResource(tab.labelRes), style = LabTokens.typography.microLabel, maxLines = 1) },
          modifier = Modifier.testTag("electro_tab_${tab.name.lowercase()}"),
        )
      }
    }
    Column(
      modifier = Modifier
        .weight(1f)
        .verticalScroll(rememberScrollState())
        .padding(LabTokens.spacing.sm),
      verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm),
    ) {
      when (selectedTab) {
        ElectrostaticsInspectorTab.CONTROLS -> {
          Text(stringResource(mode.titleRes), style = LabTokens.typography.sectionTitle, color = colors.textPrimary)
          ElectrostaticsControlsPanel(mode, uiState, accent, vm)
        }
        ElectrostaticsInspectorTab.METRICS -> {
          metrics.forEach { m ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text(m.label, style = LabTokens.typography.bodySecondary, color = colors.textSecondary)
              Text("${m.value} ${m.unit}".trim(), style = LabTokens.typography.telemetryCompact, color = accent)
            }
          }
        }
        ElectrostaticsInspectorTab.THEORY -> {
          Text(stringResource(mode.titleRes), style = LabTokens.typography.sectionTitle, color = colors.textPrimary)
          Text(stringResource(mode.summaryRes), style = LabTokens.typography.body, color = colors.textSecondary)
          Surface(color = colors.surfaceContainer, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
            Text(mode.formula, style = LabTokens.typography.equation, color = accent, modifier = Modifier.padding(10.dp))
          }
          Text("Engine: ${mode.engineName}", style = LabTokens.typography.microLabel, color = colors.textMuted)
          Text(mode.assumptions, style = LabTokens.typography.bodySecondary, color = colors.textMuted)
        }
      }
    }
  }
}
