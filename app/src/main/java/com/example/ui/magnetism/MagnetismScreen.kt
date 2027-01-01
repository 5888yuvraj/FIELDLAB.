package com.example.ui.magnetism

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
 * Magnetism & Magnetic Forces Precision Bench covering `EM1–EM15` and remaining `EM-B`
 * concepts (`EM17, EM18, EM20, EM23–EM28`) = 24 exact interactive modes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MagnetismScreen(
  modifier: Modifier = Modifier,
  initialMode: MagnetismMode = MagnetismMode.MAGNETIC_FIELDS,
  launchKey: String? = null,
  viewModel: MagnetismViewModel = viewModel(),
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)

  var selectedGroup by rememberSaveable { mutableStateOf(MagnetismGroup.ALL) }
  var selectedMode by rememberSaveable { mutableStateOf(initialMode) }
  var selectedTab by rememberSaveable { mutableStateOf(MagnetismInspectorTab.CONTROLS) }
  var showCompactSheet by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(launchKey, initialMode) {
    if (launchKey != null) {
      selectedMode = initialMode
      selectedGroup = MagnetismGroup.ALL
    }
  }

  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val (metrics, interpretation) = remember(selectedMode, uiState) {
    viewModel.metricsFor(selectedMode, uiState)
  }
  val visibleModes = remember(selectedGroup) { MagnetismMode.filterByGroup(selectedGroup) }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("magnetism_screen"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = spacing.sm, vertical = spacing.xs),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      MagnetismGroup.entries.forEach { group ->
        LabPresetChip(
          label = stringResource(group.labelRes),
          selected = group == selectedGroup,
          onClick = {
            selectedGroup = group
            val filtered = MagnetismMode.filterByGroup(group)
            if (selectedMode !in filtered) selectedMode = filtered.first()
          },
          accentColor = accent,
          testTag = "mag_group_chip_${group.name.lowercase()}",
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = spacing.sm).padding(bottom = spacing.xs),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      visibleModes.forEach { mode ->
        LabPresetChip(
          label = "${mode.curriculumId} · ${stringResource(mode.shortLabelRes)}",
          selected = mode == selectedMode,
          onClick = { selectedMode = mode },
          accentColor = accent,
          testTag = "mag_mode_chip_${mode.curriculumId.lowercase()}",
        )
      }
    }

    HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.6f))

    BoxWithConstraints(
      modifier = Modifier.weight(1f).fillMaxWidth().testTag(selectedMode.contentTestTag),
    ) {
      val isWide = maxWidth >= 720.dp
      if (isWide) {
        Row(modifier = Modifier.fillMaxSize()) {
          Column(
            modifier = Modifier.weight(1f).fillMaxHeight().padding(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
          ) {
            MagnetismStageCanvas(selectedMode, uiState, accent, stringResource(selectedMode.titleRes), Modifier.weight(1f).fillMaxWidth())
            MagnetismBottomStrip(interpretation, accent, { viewModel.resetMode(selectedMode) }, null)
          }
          Surface(
            color = colors.surfaceContainer.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, colors.borderSubtle.copy(alpha = 0.55f)),
            modifier = Modifier.width(340.dp).fillMaxHeight(),
          ) {
            MagnetismInspectorPane(selectedMode, selectedTab, { selectedTab = it }, uiState, metrics, accent, viewModel)
          }
        }
      } else {
        Column(
          modifier = Modifier.fillMaxSize().padding(spacing.sm),
          verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          MagnetismStageCanvas(selectedMode, uiState, accent, stringResource(selectedMode.titleRes), Modifier.weight(1f).fillMaxWidth())
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            metrics.take(3).forEach { m ->
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = colors.surfaceContainer,
                border = BorderStroke(1.dp, colors.borderSubtle.copy(alpha = 0.5f)),
                modifier = Modifier.weight(1f),
              ) {
                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                  Text(m.label, style = LabTokens.typography.microLabel, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(if (m.unit.isEmpty()) m.value else "${m.value} ${m.unit}", style = LabTokens.typography.telemetryValue, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
              }
            }
          }
          MagnetismBottomStrip(interpretation, accent, { viewModel.resetMode(selectedMode) }, { showCompactSheet = true })
        }
      }
    }

    if (showCompactSheet) {
      ModalBottomSheet(onDismissRequest = { showCompactSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.surface) {
        MagnetismInspectorPane(
          selectedMode, selectedTab, { selectedTab = it }, uiState, metrics, accent, viewModel,
          modifier = Modifier.fillMaxWidth().height(420.dp),
        )
      }
    }
  }
}

@Composable
private fun MagnetismBottomStrip(interpretation: String, accent: Color, onReset: () -> Unit, onOpenInspector: (() -> Unit)?) {
  val colors = LabTokens.colors
  Surface(shape = RoundedCornerShape(10.dp), color = colors.surfaceContainer, border = BorderStroke(1.dp, colors.borderSubtle.copy(alpha = 0.5f)), modifier = Modifier.fillMaxWidth()) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(interpretation, style = LabTokens.typography.bodySecondary, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
      IconButton(onClick = onReset, modifier = Modifier.testTag("mag_reset_button")) {
        Icon(Icons.Outlined.RestartAlt, contentDescription = "Reset mode", tint = colors.textSecondary, modifier = Modifier.size(20.dp))
      }
      if (onOpenInspector != null) {
        IconButton(onClick = onOpenInspector, modifier = Modifier.testTag("mag_open_inspector_button")) {
          Icon(Icons.Outlined.Tune, contentDescription = "Open controls", tint = accent, modifier = Modifier.size(22.dp))
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MagnetismInspectorPane(
  mode: MagnetismMode,
  selectedTab: MagnetismInspectorTab,
  onTabChange: (MagnetismInspectorTab) -> Unit,
  s: MagnetismUiState,
  metrics: List<MagnetismMetric>,
  accent: Color,
  vm: MagnetismViewModel,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  Column(modifier = modifier.fillMaxSize()) {
    PrimaryTabRow(selectedTabIndex = selectedTab.ordinal, containerColor = Color.Transparent, contentColor = accent) {
      MagnetismInspectorTab.entries.forEach { tab ->
        Tab(selected = tab == selectedTab, onClick = { onTabChange(tab) }, text = { Text(stringResource(tab.labelRes), maxLines = 1) })
      }
    }
    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      when (selectedTab) {
        MagnetismInspectorTab.CONTROLS -> MagnetismControlsPanel(mode, s, accent, vm)
        MagnetismInspectorTab.METRICS -> metrics.forEach { m ->
          Row(modifier = Modifier.fillMaxWidth().border(1.dp, colors.borderSubtle.copy(alpha = 0.45f), RoundedCornerShape(8.dp)).padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(m.label, style = LabTokens.typography.bodySecondary, color = colors.textSecondary)
            Text(if (m.unit.isEmpty()) m.value else "${m.value} ${m.unit}", style = LabTokens.typography.telemetryValue, color = colors.textPrimary)
          }
        }
        MagnetismInspectorTab.THEORY -> {
          Text(stringResource(mode.titleRes), style = LabTokens.typography.sectionTitle, color = colors.textPrimary)
          Text(stringResource(mode.summaryRes), style = LabTokens.typography.bodySecondary, color = colors.textSecondary)
          Surface(shape = RoundedCornerShape(8.dp), color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Text(mode.formula, style = LabTokens.typography.telemetryValue, color = accent, modifier = Modifier.padding(10.dp))
          }
          Text("Engine: ${mode.engineName}", style = LabTokens.typography.microLabel, color = colors.textMuted)
          Text(mode.assumptions, style = LabTokens.typography.bodySecondary, color = colors.textMuted)
        }
      }
    }
  }
}
