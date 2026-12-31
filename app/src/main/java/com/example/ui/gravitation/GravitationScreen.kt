package com.example.ui.gravitation

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlinx.coroutines.delay

/**
 * Dedicated Precision Bench workspace for **Branch G — Gravitation (`G-A` Fundamentals: `G1–G3`)**.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GravitationScreen(
  initialMode: GravitationMode = GravitationMode.UNIVERSAL_LAW,
  launchKey: String? = null,
  modifier: Modifier = Modifier,
  workspaceViewModel: GravitationViewModel = viewModel(),
) {
  var activeMode by rememberSaveable { mutableStateOf(initialMode) }
  var activeGroup by rememberSaveable { mutableStateOf(GravitationModeGroup.ALL) }
  var appliedLaunchKey by rememberSaveable { mutableStateOf<String?>(null) }
  var activeInspectorTab by rememberSaveable { mutableStateOf(GravitationInspectorTab.CONTROLS) }
  var showInspectorSheet by rememberSaveable { mutableStateOf(false) }
  var isPlaying by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(launchKey, initialMode) {
    if (launchKey != null && launchKey != appliedLaunchKey) {
      appliedLaunchKey = launchKey
      activeMode = initialMode
      activeGroup = GravitationModeGroup.ALL
      isPlaying = false
      workspaceViewModel.setPlaybackPhase(1.0)
    }
  }

  LaunchedEffect(activeMode) {
    isPlaying = false
    workspaceViewModel.setPlaybackPhase(1.0)
  }

  LaunchedEffect(isPlaying, activeMode) {
    if (!isPlaying || !activeMode.supportsPlayback) return@LaunchedEffect
    var p = workspaceViewModel.uiState.value.playbackPhase
    if (p >= 0.99) p = 0.0
    while (isPlaying && activeMode.supportsPlayback) {
      p += 0.025
      if (p >= 1.0) {
        workspaceViewModel.setPlaybackPhase(1.0)
        isPlaying = false
        break
      }
      workspaceViewModel.setPlaybackPhase(p)
      delay(45L)
    }
  }

  val uiState by workspaceViewModel.uiState.collectAsStateWithLifecycle()
  val snapshot = remember(activeMode, uiState) { workspaceViewModel.evaluate(activeMode, uiState) }

  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val gravAccent = colors.branches.accentFor(LabBranchId.GRAVITATION)

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("gravitation_screen"),
  ) {
    val isWide = maxWidth >= 720.dp
    val inspectorWidth = (maxWidth * 0.34f).coerceIn(296.dp, 344.dp)

    Row(modifier = Modifier.fillMaxSize()) {
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        // Header
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(activeMode.titleRes),
              style = LabTokens.typography.cardTitle,
              color = colors.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.semantics { heading() },
            )
            Text(
              text = "${activeMode.curriculumId} · ${activeMode.engineName}",
              style = LabTokens.typography.microLabel,
              color = gravAccent,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          LabStatusBadge(
            label = snapshot.regimeLabel,
            kind = if (snapshot.errorMessage != null) LabStatusKind.ERROR else LabStatusKind.READY,
            accentOverride = if (snapshot.errorMessage == null) gravAccent else null,
            testTag = "grav_status_badge",
          )

          if (activeMode.supportsPlayback) {
            IconButton(
              onClick = { isPlaying = !isPlaying },
              modifier = Modifier.testTag("grav_play_pause_button"),
            ) {
              Icon(
                imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                contentDescription = if (isPlaying) "Pause simulation playback" else "Play simulation playback",
                tint = gravAccent,
              )
            }
          }

          if (!isWide) {
            IconButton(
              onClick = { showInspectorSheet = true },
              modifier = Modifier.testTag("grav_inspector_open_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = "Open Gravitation inspector",
                tint = gravAccent,
              )
            }
          }
        }
        HorizontalDivider(color = colors.divider)

        // Group filter strip
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceContainer.copy(alpha = 0.55f))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          GravitationModeGroup.entries.forEach { grp ->
            LabPresetChip(
              label = stringResource(grp.labelRes),
              selected = activeGroup == grp,
              onClick = {
                activeGroup = grp
                val members = GravitationMode.filterByGroup(grp)
                if (activeMode !in members && members.isNotEmpty()) {
                  activeMode = members.first()
                }
              },
              accentColor = gravAccent,
              testTag = "grav_group_chip_${grp.name.lowercase()}",
            )
          }
        }
        HorizontalDivider(color = colors.divider)

        // Mode chip strip
        val visibleModes = remember(activeGroup) { GravitationMode.filterByGroup(activeGroup) }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          visibleModes.forEach { mode ->
            LabPresetChip(
              label = "${mode.curriculumId} · ${stringResource(mode.shortLabelRes)}",
              selected = activeMode == mode,
              onClick = { activeMode = mode },
              accentColor = gravAccent,
              testTag = "grav_mode_chip_${mode.curriculumId.lowercase()}",
            )
          }
        }
        HorizontalDivider(color = colors.divider)

        // Canvas-first stage
        Column(
          modifier = Modifier
            .weight(1f)
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(spacing.sm)
            .testTag("grav_mode_content_${activeMode.curriculumId.lowercase()}"),
          verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
          LabSurface(
            tone = LabSurfaceTone.BASE,
            contentPadding = PaddingValues(spacing.xs),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(296.dp),
            ) {
              GravitationStageCanvas(
                mode = activeMode,
                snapshot = snapshot,
                accentColor = gravAccent,
                contentDescription = stringResource(activeMode.summaryRes),
              )
            }
          }

          GravitationMeasurementsPanel(
            formattedMetrics = snapshot.formattedMetrics,
            accentColor = gravAccent,
          )

          if (!isWide) {
            GravitationTheoryPanel(
              mode = activeMode,
              snapshot = snapshot,
              accentColor = gravAccent,
            )
          }
        }
      }

      if (isWide) {
        VerticalDivider(color = colors.divider)
        Column(
          modifier = Modifier
            .width(inspectorWidth)
            .fillMaxHeight()
            .background(colors.surface)
            .padding(spacing.sm)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
          GravInspectorTabs(activeInspectorTab, gravAccent) { activeInspectorTab = it }
          when (activeInspectorTab) {
            GravitationInspectorTab.CONTROLS ->
              GravitationControlsPanel(activeMode, uiState, gravAccent, workspaceViewModel)
            GravitationInspectorTab.MEASUREMENTS ->
              GravitationMeasurementsPanel(snapshot.formattedMetrics, gravAccent)
            GravitationInspectorTab.THEORY ->
              GravitationTheoryPanel(activeMode, snapshot, gravAccent)
          }
        }
      }
    }

    if (showInspectorSheet && !isWide) {
      val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
      ModalBottomSheet(
        onDismissRequest = { showInspectorSheet = false },
        sheetState = sheetState,
        containerColor = colors.surface,
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.sm, vertical = spacing.xs)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
          GravInspectorTabs(activeInspectorTab, gravAccent) { activeInspectorTab = it }
          when (activeInspectorTab) {
            GravitationInspectorTab.CONTROLS ->
              GravitationControlsPanel(activeMode, uiState, gravAccent, workspaceViewModel)
            GravitationInspectorTab.MEASUREMENTS ->
              GravitationMeasurementsPanel(snapshot.formattedMetrics, gravAccent)
            GravitationInspectorTab.THEORY ->
              GravitationTheoryPanel(activeMode, snapshot, gravAccent)
          }
        }
      }
    }
  }
}

@Composable
private fun GravInspectorTabs(
  activeTab: GravitationInspectorTab,
  accentColor: Color,
  onSelect: (GravitationInspectorTab) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
  ) {
    GravitationInspectorTab.entries.forEach { tab ->
      LabPresetChip(
        label = stringResource(tab.labelRes),
        selected = activeTab == tab,
        onClick = { onSelect(tab) },
        accentColor = accentColor,
        testTag = "grav_tab_${tab.name.lowercase()}",
      )
    }
  }
}
