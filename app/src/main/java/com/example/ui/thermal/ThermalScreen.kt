package com.example.ui.thermal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabTokens

/**
 * Adaptive Precision Bench workspace for Branch T — Thermal Physics & Thermodynamics (**T1–T105**).
 * Runs 100% offline with real-time SI calculations delegating to [ThermodynamicsEngine] and
 * [StatisticalMechanicsEngine].
 */
@Composable
fun ThermalScreen(
  initialMode: ThermalMode = ThermalMode.T1_TEMPERATURE,
  launchKey: String? = null,
  modifier: Modifier = Modifier,
) {
  val vm: ThermalWorkspaceViewModel = viewModel()
  val state by vm.state.collectAsStateWithLifecycle()

  LaunchedEffect(initialMode, launchKey) {
    if (launchKey != null || state.selectedMode != initialMode) {
      vm.selectMode(initialMode)
    }
  }

  val output = remember(state) { state.evaluate() }
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.THERMODYNAMICS)

  val visibleModes = remember(state.activeGroup, state.searchQuery) {
    val q = state.searchQuery.trim().lowercase()
    if (q.isEmpty()) {
      ThermalMode.modesForGroup(state.activeGroup)
    } else {
      ThermalMode.entries.filter { m ->
        m.curriculumId.lowercase().contains(q) ||
          m.title.lowercase().contains(q) ||
          m.shortLabel.lowercase().contains(q) ||
          m.summary.lowercase().contains(q) ||
          m.keywords.lowercase().contains(q)
      }
    }
  }

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("thermal_screen"),
  ) {
    val isWide = maxWidth >= 840.dp
    val hPad = if (isWide) spacing.screenGutterExpanded else spacing.screenGutterCompact

    Column(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = hPad, vertical = spacing.sm),
      verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
      // Concept header
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "${state.selectedMode.curriculumId} · ${state.selectedMode.title}",
            style = LabTokens.typography.screenTitle,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("thermal_active_title"),
          )
          Text(
            text = state.selectedMode.summary,
            style = LabTokens.typography.bodySecondary,
            color = colors.textSecondary,
          )
        }
        Spacer(Modifier.width(spacing.xs))
        LabStatusBadge(
          label = state.selectedMode.group.code,
          kind = LabStatusKind.READY,
          accentOverride = accent,
          showDot = false,
        )
      }

      // Offline search
      OutlinedTextField(
        value = state.searchQuery,
        onValueChange = vm::updateSearch,
        placeholder = { Text(stringResource(R.string.thermal_search_placeholder)) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
          if (state.searchQuery.isNotEmpty()) {
            IconButton(
              onClick = { vm.updateSearch("") },
              modifier = Modifier.testTag("thermal_search_clear"),
            ) {
              Icon(Icons.Outlined.Close, contentDescription = "Clear search")
            }
          }
        },
        singleLine = true,
        shape = LabTokens.shapes.control,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("thermal_search_input"),
      )

      // Group filter chips
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        ThermalModeGroup.entries.forEach { grp ->
          val selected = state.activeGroup == grp && state.searchQuery.isBlank()
          FilterChip(
            selected = selected,
            onClick = {
              vm.updateSearch("")
              vm.selectGroup(grp)
            },
            label = { Text("${grp.code} · ${grp.label}") },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = colors.branches.containerFor(accent),
              selectedLabelColor = accent,
            ),
            modifier = Modifier.testTag("thermal_group_${grp.code.lowercase().replace('-', '_')}"),
          )
        }
      }

      // Mode chips
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        if (visibleModes.isEmpty()) {
          Text(
            text = stringResource(R.string.thermal_search_empty),
            style = LabTokens.typography.bodySecondary,
            color = colors.textMuted,
          )
        } else {
          visibleModes.forEach { m ->
            val selected = m == state.selectedMode
            FilterChip(
              selected = selected,
              onClick = { vm.selectMode(m) },
              label = { Text("${m.curriculumId} ${m.shortLabel}") },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = colors.branches.containerFor(accent),
                selectedLabelColor = accent,
              ),
              modifier = Modifier.testTag("thermal_mode_${m.curriculumId.lowercase()}"),
            )
          }
        }
      }

      if (isWide) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.md),
          verticalAlignment = Alignment.Top,
        ) {
          Column(
            modifier = Modifier.weight(1.3f),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
          ) {
            ThermalVisualStage(payload = output.visual)
            ThermalReadoutStrip(metrics = output.primaryMetrics)
            output.note?.let { ThermalNoteBanner(it) }
            output.errorMessage?.let { ThermalNoteBanner(it) }
          }
          ThermalInspectorPanel(
            state = state,
            output = output,
            onSelectTab = vm::selectTab,
            onUpdate = vm::update,
            onReset = vm::resetParameters,
            modifier = Modifier.weight(1f),
          )
        }
      } else {
        ThermalVisualStage(payload = output.visual)
        ThermalReadoutStrip(metrics = output.primaryMetrics)
        output.note?.let { ThermalNoteBanner(it) }
        output.errorMessage?.let { ThermalNoteBanner(it) }
        ThermalInspectorPanel(
          state = state,
          output = output,
          onSelectTab = vm::selectTab,
          onUpdate = vm::update,
          onReset = vm::resetParameters,
          modifier = Modifier.fillMaxWidth(),
        )
      }

      Spacer(Modifier.height(spacing.md))
    }
  }
}

@Composable
private fun ThermalInspectorPanel(
  state: ThermalWorkspaceState,
  output: com.example.physics.thermal.ThermalEvalOutput,
  onSelectTab: (ThermalInspectorTab) -> Unit,
  onUpdate: ((ThermalWorkspaceState) -> ThermalWorkspaceState) -> Unit,
  onReset: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.THERMODYNAMICS)

  Column(
    modifier = modifier
      .clip(LabTokens.shapes.card)
      .background(colors.surface)
      .border(LabTokens.shapes.borderWidth, colors.borderSubtle, LabTokens.shapes.card),
  ) {
    TabRow(
      selectedTabIndex = ThermalInspectorTab.entries.indexOf(state.inspectorTab),
      containerColor = colors.surfaceContainer,
      contentColor = accent,
    ) {
      ThermalInspectorTab.entries.forEach { tab ->
        Tab(
          selected = state.inspectorTab == tab,
          onClick = { onSelectTab(tab) },
          text = { Text(tab.label, style = LabTokens.typography.label) },
          modifier = Modifier.testTag("thermal_tab_${tab.name.lowercase()}"),
        )
      }
    }

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(spacing.sm),
      verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
      when (state.inspectorTab) {
        ThermalInspectorTab.CONTROLS -> {
          if (state.selectedMode.group in listOf(
              ThermalModeGroup.FUNDAMENTALS,
              ThermalModeGroup.HEAT_TRANSFER,
              ThermalModeGroup.KINETIC_GASES,
            )
          ) {
            ThermalControlsPart1(state = state, onUpdate = onUpdate)
          } else {
            ThermalControlsPart2(state = state, onUpdate = onUpdate)
          }
          OutlinedButton(
            onClick = onReset,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("thermal_reset_button"),
          ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(spacing.xs))
            Text(stringResource(R.string.thermal_reset_params))
          }
        }
        ThermalInspectorTab.MEASUREMENTS -> {
          output.detailMetrics.forEachIndexed { idx, m ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(m.label, style = LabTokens.typography.bodySecondary, color = colors.textSecondary, modifier = Modifier.weight(1f))
              Text(
                text = if (m.unit.isNotBlank()) "${m.value} ${m.unit}" else m.value,
                style = LabTokens.typography.telemetryCompact.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
              )
            }
            if (idx < output.detailMetrics.lastIndex) {
              HorizontalDivider(color = colors.divider, thickness = LabTokens.shapes.dividerThickness)
            }
          }
        }
        ThermalInspectorTab.THEORY -> {
          LabEquationCard(
            label = "Governing Law",
            formula = state.selectedMode.formula,
            explanation = output.equationReadout,
            assumptions = state.selectedMode.assumptions,
            accentColor = accent,
          )
          Text(
            text = "Assumptions & scope",
            style = LabTokens.typography.cardTitle,
            color = colors.textPrimary,
          )
          Text(
            text = state.selectedMode.assumptions,
            style = LabTokens.typography.bodySecondary,
            color = colors.textSecondary,
          )
          Text(
            text = "Engine: ${state.selectedMode.engineName} · Sign convention: ΔU = Q − W (SI)",
            style = LabTokens.typography.microLabel,
            color = colors.textMuted,
          )
        }
      }
    }
  }
}
