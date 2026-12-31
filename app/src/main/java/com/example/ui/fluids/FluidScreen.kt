package com.example.ui.fluids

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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens
import kotlinx.coroutines.isActive

/**
 * Fluid Fundamentals Precision Bench covering Branch `F`, Group `F-A` (`F1–F8`).
 * Mirrors the responsive Gravitation Precision Bench layout (wide docked inspector vs compact sheet).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FluidScreen(
  modifier: Modifier = Modifier,
  initialMode: FluidMode = FluidMode.STATES_OF_MATTER,
  launchKey: String? = null,
  viewModel: FluidViewModel = viewModel(),
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.FLUIDS)

  var selectedGroup by rememberSaveable { mutableStateOf(FluidModeGroup.ALL) }
  var selectedMode by rememberSaveable { mutableStateOf(initialMode) }
  var selectedTab by rememberSaveable { mutableStateOf(FluidInspectorTab.CONTROLS) }
  var showCompactSheet by rememberSaveable { mutableStateOf(false) }
  var isPlaying by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(launchKey, initialMode) {
    if (launchKey != null) {
      selectedMode = initialMode
      selectedGroup = FluidModeGroup.ALL
      isPlaying = false
    }
  }

  LaunchedEffect(isPlaying, selectedMode) {
    if (!isPlaying || !selectedMode.supportsPlayback) return@LaunchedEffect
    var lastNs = withFrameNanos { it }
    while (isActive) {
      val nowNs = withFrameNanos { it }
      val dt = ((nowNs - lastNs) / 1e9).coerceIn(0.0, 0.05)
      lastNs = nowNs
      val cur = viewModel.uiState.value.playbackPhase
      viewModel.setPlaybackPhase((cur + dt * 0.35) % 1.0)
    }
  }

  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val snapshot = remember(selectedMode, uiState) { viewModel.evaluate(selectedMode, uiState) }
  val visibleModes = remember(selectedGroup) { FluidMode.filterByGroup(selectedGroup) }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("fluid_screen"),
  ) {
    // Group selector bar
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = spacing.sm, vertical = spacing.xs),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      FluidModeGroup.entries.forEach { group ->
        LabPresetChip(
          label = stringResource(group.labelRes),
          selected = group == selectedGroup,
          onClick = {
            selectedGroup = group
            val filtered = FluidMode.filterByGroup(group)
            if (selectedMode !in filtered) selectedMode = filtered.first()
          },
          accentColor = accent,
          testTag = "fluid_group_chip_${group.name.lowercase()}",
        )
      }
    }

    // Mode selector bar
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
          onClick = {
            selectedMode = mode
            isPlaying = false
          },
          accentColor = accent,
          testTag = "fluid_mode_chip_${mode.curriculumId.lowercase()}",
        )
      }
    }

    HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.6f))

    // Main workspace
    BoxWithConstraints(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .testTag("fluid_mode_content_${selectedMode.curriculumId.lowercase()}"),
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
            FluidStageCanvas(
              mode = selectedMode,
              snapshot = snapshot,
              accentColor = accent,
              contentDescription = stringResource(selectedMode.titleRes),
              modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            )
            FluidBottomStrip(
              mode = selectedMode,
              snapshot = snapshot,
              accent = accent,
              isPlaying = isPlaying,
              onTogglePlay = { isPlaying = !isPlaying },
              onReset = {
                isPlaying = false
                viewModel.resetMode(selectedMode)
              },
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
            FluidInspectorBody(selectedMode, selectedTab, { selectedTab = it }, uiState, snapshot, accent, viewModel)
          }
        }
      } else {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(spacing.sm),
          verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          FluidStageCanvas(
            mode = selectedMode,
            snapshot = snapshot,
            accentColor = accent,
            contentDescription = stringResource(selectedMode.titleRes),
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
          )
          FluidCompactMetricsRow(snapshot, accent)
          FluidBottomStrip(
            mode = selectedMode,
            snapshot = snapshot,
            accent = accent,
            isPlaying = isPlaying,
            onTogglePlay = { isPlaying = !isPlaying },
            onReset = {
              isPlaying = false
              viewModel.resetMode(selectedMode)
            },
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
        FluidInspectorBody(selectedMode, selectedTab, { selectedTab = it }, uiState, snapshot, accent, viewModel)
      }
    }
  }
}

@Composable
private fun FluidCompactMetricsRow(snapshot: FluidDisplaySnapshot, accent: androidx.compose.ui.graphics.Color) {
  val colors = LabTokens.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
  ) {
    snapshot.formattedMetrics.take(3).forEach { (label, value, unit) ->
      Surface(
        color = colors.surfaceContainer.copy(alpha = 0.7f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, colors.borderSubtle.copy(alpha = 0.6f)),
      ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
          Text(label, style = LabTokens.typography.microLabel, color = colors.textMuted, maxLines = 1)
          Text("$value $unit".trim(), style = LabTokens.typography.telemetryCompact, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

@Composable
private fun FluidBottomStrip(
  mode: FluidMode,
  snapshot: FluidDisplaySnapshot,
  accent: androidx.compose.ui.graphics.Color,
  isPlaying: Boolean,
  onTogglePlay: () -> Unit,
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
    if (mode.supportsPlayback) {
      IconButton(onClick = onTogglePlay, modifier = Modifier.testTag("fluid_play_pause_button")) {
        Icon(
          imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
          contentDescription = if (isPlaying) "Pause" else "Play",
          tint = accent,
          modifier = Modifier.size(22.dp),
        )
      }
    }
    IconButton(onClick = onReset, modifier = Modifier.testTag("fluid_reset_button")) {
      Icon(Icons.Outlined.RestartAlt, contentDescription = "Reset", tint = colors.textSecondary, modifier = Modifier.size(20.dp))
    }
    Text(
      text = snapshot.interpretation,
      style = LabTokens.typography.bodySecondary,
      color = colors.textSecondary,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (onOpenInspector != null) {
      IconButton(onClick = onOpenInspector, modifier = Modifier.testTag("fluid_open_inspector_button")) {
        Icon(Icons.Outlined.Tune, contentDescription = "Controls", tint = accent, modifier = Modifier.size(20.dp))
      }
    }
  }
}

@Composable
private fun FluidInspectorBody(
  mode: FluidMode,
  selectedTab: FluidInspectorTab,
  onSelectTab: (FluidInspectorTab) -> Unit,
  uiState: FluidUiState,
  snapshot: FluidDisplaySnapshot,
  accent: androidx.compose.ui.graphics.Color,
  vm: FluidViewModel,
) {
  val colors = LabTokens.colors
  Column(modifier = Modifier.fillMaxSize()) {
    TabRow(selectedTabIndex = selectedTab.ordinal, containerColor = colors.surface, contentColor = accent) {
      FluidInspectorTab.entries.forEach { tab ->
        Tab(
          selected = tab == selectedTab,
          onClick = { onSelectTab(tab) },
          text = { Text(stringResource(tab.labelRes), style = LabTokens.typography.microLabel, maxLines = 1) },
          modifier = Modifier.testTag("fluid_tab_${tab.name.lowercase()}"),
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
        FluidInspectorTab.CONTROLS -> {
          Text(stringResource(mode.titleRes), style = LabTokens.typography.sectionTitle, color = colors.textPrimary)
          FluidControlsPanel(mode, uiState, accent, vm)
        }
        FluidInspectorTab.MEASUREMENTS -> {
          snapshot.formattedMetrics.forEach { (k, v, u) ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text(k, style = LabTokens.typography.bodySecondary, color = colors.textSecondary)
              Text("$v $u".trim(), style = LabTokens.typography.telemetryCompact, color = accent)
            }
          }
          snapshot.edgeNote?.let { note ->
            HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.5f))
            Text(note, style = LabTokens.typography.bodySecondary, color = colors.textMuted)
          }
        }
        FluidInspectorTab.THEORY -> {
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
