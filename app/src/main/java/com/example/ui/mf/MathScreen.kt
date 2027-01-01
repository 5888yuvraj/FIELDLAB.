package com.example.ui.mf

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens

/**
 * Adaptive Precision Bench workbench for Branch MF (`MF1–MF55`): Mathematical Physics & Foundations.
 */
@Composable
fun MathScreen(
  initialMode: MathMode = MathMode.MF1_SCALARS_VECTORS,
  launchKey: String? = null,
  modifier: Modifier = Modifier,
  viewModel: MathWorkspaceViewModel = viewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val colors = LabTokens.colors

  LaunchedEffect(initialMode, launchKey) {
    if (launchKey != null) {
      viewModel.applyLaunch(initialMode, launchKey)
    }
  }

  val output = remember(state.activeMode, state.foundations, state.calculus, state.vectorCalc, state.advanced) {
    state.evaluate()
  }
  val visibleModes = remember(state.activeGroup, state.searchQuery) { state.filteredModes() }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("mf_screen"),
  ) {
    // Search & Group Picker
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .background(colors.surface)
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      OutlinedTextField(
        value = state.searchQuery,
        onValueChange = viewModel::updateSearch,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.mf_search_placeholder)) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
          if (state.searchQuery.isNotEmpty()) {
            IconButton(onClick = { viewModel.updateSearch("") }) {
              Icon(Icons.Outlined.Close, contentDescription = "Clear search")
            }
          }
        },
        modifier = Modifier.fillMaxWidth().testTag("mf_search_field"),
      )

      // Group filter chips
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        MathModeGroup.entries.forEach { group ->
          FilterChip(
            selected = state.activeGroup == group && state.searchQuery.isBlank(),
            onClick = { viewModel.selectGroup(group) },
            label = { Text(group.shortLabel, maxLines = 1) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("mf_group_${group.code}"),
          )
        }
      }

      // Mode chips
      if (visibleModes.isEmpty()) {
        Text(
          text = stringResource(R.string.mf_search_empty),
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary,
          modifier = Modifier.padding(vertical = 4.dp),
        )
      } else {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          visibleModes.forEach { mode ->
            FilterChip(
              selected = state.activeMode == mode,
              onClick = { viewModel.selectMode(mode) },
              label = { Text("${mode.conceptId} · ${mode.shortTitle}", maxLines = 1) },
              modifier = Modifier.heightIn(min = 48.dp).testTag("mf_mode_${mode.conceptId}"),
            )
          }
        }
      }
    }

    // Adaptive main workspace
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val isWide = maxWidth >= 820.dp
      if (isWide) {
        Row(
          modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Column(
            modifier = Modifier
              .weight(1.2f)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            MathStageSection(state.activeMode, output)
          }
          Column(
            modifier = Modifier
              .weight(0.95f)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            MathInspectorSection(state, output, viewModel)
          }
        }
      } else {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          MathStageSection(state.activeMode, output)
          MathInspectorSection(state, output, viewModel)
          Spacer(Modifier.height(12.dp))
        }
      }
    }
  }
}

@Composable
private fun MathStageSection(
  mode: MathMode,
  output: com.example.physics.mf.MathEvalOutput,
) {
  val colors = LabTokens.colors
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "${mode.conceptId} · ${mode.title}",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = colors.textPrimary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = mode.summary,
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary,
        )
      }
    }

    // Equation banner
    Surface(
      color = colors.surfaceContainer,
      shape = RoundedCornerShape(10.dp),
      modifier = Modifier
        .fillMaxWidth()
        .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp)),
    ) {
      Text(
        text = output.equationReadout,
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        color = colors.branches.accentFor(LabBranchId.MATH_FOUNDATIONS),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).testTag("mf_equation_banner"),
      )
    }

    MathVisualStage(output.visual)
    output.secondaryVisual?.let { secondary ->
      MathVisualStage(secondary, modifier = Modifier.testTag("mf_secondary_visual_stage"))
    }
    if (output.primaryMetrics.isNotEmpty()) {
      MathReadoutStrip(output.primaryMetrics)
    }
    output.errorMessage?.let { MathNoteBanner(it, isError = true) }
    output.note?.let { MathNoteBanner(it, isError = false) }
  }
}

@Composable
private fun MathInspectorSection(
  state: MathWorkspaceState,
  output: com.example.physics.mf.MathEvalOutput,
  viewModel: MathWorkspaceViewModel,
) {
  val colors = LabTokens.colors
  Surface(
    color = colors.surfaceContainer,
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp)),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      TabRow(selectedTabIndex = state.inspectorTab.ordinal) {
        MathInspectorTab.entries.forEach { tab ->
          Tab(
            selected = state.inspectorTab == tab,
            onClick = { viewModel.selectTab(tab) },
            text = { Text(tab.label, maxLines = 1) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("mf_tab_${tab.name}"),
          )
        }
      }

      Column(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        when (state.inspectorTab) {
          MathInspectorTab.CONTROLS -> {
            if (state.activeMode.group == MathModeGroup.MF_A || state.activeMode.group == MathModeGroup.MF_B) {
              MathControlsPart1(
                mode = state.activeMode,
                foundations = state.foundations,
                calculus = state.calculus,
                onUpdateFoundations = viewModel::updateFoundations,
                onUpdateCalculus = viewModel::updateCalculus,
              )
            } else {
              MathControlsPart2(
                mode = state.activeMode,
                vectorCalc = state.vectorCalc,
                advanced = state.advanced,
                onUpdateVectorCalc = viewModel::updateVectorCalc,
                onUpdateAdvanced = viewModel::updateAdvanced,
              )
            }
            TextButton(
              onClick = viewModel::resetActiveGroup,
              modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp).testTag("mf_reset_button"),
            ) {
              Icon(Icons.Outlined.RestartAlt, contentDescription = null)
              Text(stringResource(R.string.mf_reset_params), modifier = Modifier.padding(start = 6.dp))
            }
          }
          MathInspectorTab.DATA -> {
            output.detailMetrics.forEach { metric ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .border(0.5.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                  .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(metric.label, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.weight(1f))
                Text(
                  text = if (metric.unit.isNotEmpty()) "${metric.value} ${metric.unit}" else metric.value,
                  style = MaterialTheme.typography.bodySmall,
                  fontFamily = FontFamily.Monospace,
                  color = colors.textPrimary,
                )
              }
            }
          }
          MathInspectorTab.THEORY -> {
            Text(output.theorySummary, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text("Model & Numerical Engine", style = MaterialTheme.typography.labelLarge, color = colors.info)
            Text(state.activeMode.engineName, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = colors.textSecondary)
            Text("Assumptions", style = MaterialTheme.typography.labelLarge, color = colors.info)
            Text(output.assumptions, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
          }
        }
      }
    }
  }
}
