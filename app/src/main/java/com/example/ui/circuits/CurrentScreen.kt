package com.example.ui.circuits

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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
 * Current Electricity Precision Bench covering Branch `C` concepts `C1–C42` (`42` modes).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurrentElectricityScreen(
  modifier: Modifier = Modifier,
  initialMode: CurrentMode = CurrentMode.ELECTRIC_CURRENT,
  launchKey: String? = null,
  viewModel: CurrentViewModel = viewModel(),
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.CIRCUITS)

  var selectedGroup by rememberSaveable { mutableStateOf(CurrentGroup.ALL) }
  var selectedMode by rememberSaveable { mutableStateOf(initialMode) }
  var selectedTab by rememberSaveable { mutableStateOf(CurrentInspectorTab.CONTROLS) }
  var showCompactSheet by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(launchKey, initialMode) {
    if (launchKey != null) {
      selectedMode = initialMode
      selectedGroup = CurrentGroup.ALL
    }
  }

  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val (metrics, interpretation) = remember(selectedMode, uiState) {
    viewModel.metricsFor(selectedMode, uiState)
  }
  val visibleModes = remember(selectedGroup) { CurrentMode.filterByGroup(selectedGroup) }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("current_screen"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = spacing.sm, vertical = spacing.xs),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      CurrentGroup.entries.forEach { group ->
        LabPresetChip(
          label = stringResource(group.labelRes),
          selected = group == selectedGroup,
          onClick = {
            selectedGroup = group
            val filtered = CurrentMode.filterByGroup(group)
            if (selectedMode !in filtered) selectedMode = filtered.first()
          },
          accentColor = accent,
          testTag = "current_group_chip_${group.name.lowercase()}",
        )
      }
    }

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
          testTag = "current_mode_chip_${mode.curriculumId.lowercase()}",
        )
      }
    }

    HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.6f))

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
            CurrentStageCanvas(
              mode = selectedMode,
              uiState = uiState,
              accentColor = accent,
              contentDescription = stringResource(selectedMode.titleRes),
              modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            )
            CurrentBottomStrip(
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
            CurrentInspectorBody(
              mode = selectedMode,
              selectedTab = selectedTab,
              onSelectTab = { selectedTab = it },
              uiState = uiState,
              metrics = metrics,
              interpretation = interpretation,
              accent = accent,
              viewModel = viewModel,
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
          CurrentStageCanvas(
            mode = selectedMode,
            uiState = uiState,
            accentColor = accent,
            contentDescription = stringResource(selectedMode.titleRes),
            modifier = Modifier
              .weight(0.55f)
              .fillMaxWidth(),
          )
          CurrentBottomStrip(
            interpretation = interpretation,
            accent = accent,
            onReset = { viewModel.resetMode(selectedMode) },
            onOpenInspector = { showCompactSheet = true },
          )
          CurrentReadoutStrip(metrics = metrics, accent = accent)
          Surface(
            color = colors.surfaceContainer.copy(alpha = 0.65f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, colors.borderSubtle.copy(alpha = 0.55f)),
            modifier = Modifier
              .weight(0.45f)
              .fillMaxWidth(),
          ) {
            Box(
              modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(spacing.sm),
            ) {
              CurrentControlsPanel(selectedMode, uiState, accent, viewModel)
            }
          }
        }

        if (showCompactSheet) {
          ModalBottomSheet(
            onDismissRequest = { showCompactSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surface,
          ) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(420.dp),
            ) {
              CurrentInspectorBody(
                mode = selectedMode,
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
                uiState = uiState,
                metrics = metrics,
                interpretation = interpretation,
                accent = accent,
                viewModel = viewModel,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CurrentBottomStrip(
  interpretation: String,
  accent: Color,
  onReset: () -> Unit,
  onOpenInspector: (() -> Unit)?,
) {
  val colors = LabTokens.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, colors.borderSubtle.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
      .background(colors.surfaceContainer.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
      .padding(horizontal = 12.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = interpretation,
      style = LabTokens.typography.bodySecondary,
      color = colors.textPrimary,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    IconButton(
      onClick = onReset,
      modifier = Modifier.testTag("current_reset_button"),
    ) {
      Icon(
        imageVector = Icons.Outlined.RestartAlt,
        contentDescription = "Reset current parameters",
        tint = accent,
        modifier = Modifier.size(20.dp),
      )
    }
    if (onOpenInspector != null) {
      IconButton(
        onClick = onOpenInspector,
        modifier = Modifier.testTag("current_open_inspector"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Tune,
          contentDescription = "Open inspector sheet",
          tint = accent,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
private fun CurrentReadoutStrip(
  metrics: List<CurrentMetric>,
  accent: Color,
) {
  val colors = LabTokens.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    metrics.forEach { m ->
      Column(
        modifier = Modifier
          .border(1.dp, colors.borderSubtle.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
          .background(colors.surfaceContainer.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
          .padding(horizontal = 10.dp, vertical = 6.dp),
      ) {
        Text(text = m.label, style = LabTokens.typography.microLabel, color = colors.textMuted)
        Text(
          text = if (m.unit.isNotEmpty()) "${m.value} ${m.unit}" else m.value,
          style = LabTokens.typography.telemetryCompact,
          color = accent,
        )
      }
    }
  }
}

@Composable
private fun CurrentInspectorBody(
  mode: CurrentMode,
  selectedTab: CurrentInspectorTab,
  onSelectTab: (CurrentInspectorTab) -> Unit,
  uiState: CurrentUiState,
  metrics: List<CurrentMetric>,
  interpretation: String,
  accent: Color,
  viewModel: CurrentViewModel,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  Column(modifier = Modifier.fillMaxSize()) {
    PrimaryTabRow(
      selectedTabIndex = selectedTab.ordinal,
      containerColor = colors.surface,
      contentColor = accent,
    ) {
      CurrentInspectorTab.entries.forEach { tab ->
        Tab(
          selected = tab == selectedTab,
          onClick = { onSelectTab(tab) },
          text = { Text(stringResource(tab.labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.testTag("current_tab_${tab.name.lowercase()}"),
        )
      }
    }
    Column(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(spacing.sm),
      verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      when (selectedTab) {
        CurrentInspectorTab.CONTROLS -> {
          CurrentControlsPanel(mode, uiState, accent, viewModel)
        }
        CurrentInspectorTab.METRICS -> {
          metrics.forEach { m ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.borderSubtle.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(m.label, style = LabTokens.typography.bodySecondary, color = colors.textMuted)
              Text(
                if (m.unit.isNotEmpty()) "${m.value} ${m.unit}" else m.value,
                style = LabTokens.typography.telemetryCompact,
                color = accent,
              )
            }
          }
          Text(interpretation, style = LabTokens.typography.bodySecondary, color = colors.textMuted)
        }
        CurrentInspectorTab.THEORY -> {
          Text(stringResource(mode.titleRes), style = LabTokens.typography.sectionTitle, color = colors.textPrimary)
          Text(stringResource(mode.summaryRes), style = LabTokens.typography.body, color = colors.textMuted)
          Text(mode.formula, style = LabTokens.typography.equation, color = accent)
          Text("Engine: ${mode.engineName}", style = LabTokens.typography.microLabel, color = colors.textMuted)
          Text("Model notes: ${mode.assumptions}", style = LabTokens.typography.bodySecondary, color = colors.textMuted)
        }
      }
    }
  }
}
