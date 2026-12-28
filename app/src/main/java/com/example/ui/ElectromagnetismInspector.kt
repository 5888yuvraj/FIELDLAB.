package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.physics.IntegratorType
import com.example.physics.PresetId
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabSectionHeader
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens

/** Sections available inside the Electromagnetism inspector (sheet or docked side pane). */
enum class ElectromagnetismInspectorTab {
  CONTROLS,
  MEASUREMENTS,
  THEORY,
}

/**
 * Reusable three-tab inspector panel for the Electromagnetism workspace.
 * Hosted in a [androidx.compose.material3.ModalBottomSheet] on compact portrait screens
 * and as a docked supporting side pane on wide/landscape screens.
 */
@Composable
fun ElectromagnetismInspectorPanel(
  uiState: SandboxUiState,
  activeTab: ElectromagnetismInspectorTab,
  onSelectTab: (ElectromagnetismInspectorTab) -> Unit,
  onSelectIntegrator: (IntegratorType) -> Unit,
  onToggleEFieldGrid: (Boolean) -> Unit,
  onToggleVelocityVectors: (Boolean) -> Unit,
  onToggleForceVectors: (Boolean) -> Unit,
  onEGridSpacingChange: (Float) -> Unit,
  onTrailLengthChange: (Int) -> Unit,
  onSofteningChange: (Double) -> Unit,
  onLaunchSignChange: (Boolean) -> Unit,
  onBZonePolarityChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  onClose: (() -> Unit)? = null,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val emAccent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)

  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(colors.surface)
      .testTag("em_inspector_panel"),
  ) {
    // Header row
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
          text = stringResource(R.string.em_inspector_title),
          style = LabTokens.typography.screenTitle,
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.semantics { heading() },
        )
        LabStatusBadge(
          label = uiState.integrator.shortLabel,
          kind = LabStatusKind.INFO,
          accentOverride = emAccent,
          showDot = false,
        )
      }
      if (onClose != null) {
        IconButton(
          onClick = onClose,
          modifier = Modifier.testTag("em_inspector_close_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = stringResource(R.string.em_inspector_close),
            tint = colors.textSecondary,
          )
        }
      }
    }

    // Three-tab segmented selector (Controls / Measurements / Theory)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = spacing.md, vertical = spacing.xs),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      InspectorTabButton(
        label = stringResource(R.string.em_inspector_tab_controls),
        selected = activeTab == ElectromagnetismInspectorTab.CONTROLS,
        accentColor = emAccent,
        onClick = { onSelectTab(ElectromagnetismInspectorTab.CONTROLS) },
        testTag = "em_inspector_tab_controls",
        modifier = Modifier.weight(1f),
      )
      InspectorTabButton(
        label = stringResource(R.string.em_inspector_tab_measurements),
        selected = activeTab == ElectromagnetismInspectorTab.MEASUREMENTS,
        accentColor = emAccent,
        onClick = { onSelectTab(ElectromagnetismInspectorTab.MEASUREMENTS) },
        testTag = "em_inspector_tab_measurements",
        modifier = Modifier.weight(1f),
      )
      InspectorTabButton(
        label = stringResource(R.string.em_inspector_tab_theory),
        selected = activeTab == ElectromagnetismInspectorTab.THEORY,
        accentColor = emAccent,
        onClick = { onSelectTab(ElectromagnetismInspectorTab.THEORY) },
        testTag = "em_inspector_tab_theory",
        modifier = Modifier.weight(1f),
      )
    }

    HorizontalDivider(
      thickness = LabTokens.shapes.dividerThickness,
      color = colors.divider,
    )

    val scrollState = rememberScrollState()
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f, fill = false)
        .verticalScroll(scrollState)
        .padding(horizontal = spacing.md, vertical = spacing.md),
      verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
      when (activeTab) {
        ElectromagnetismInspectorTab.CONTROLS -> ControlsTabContent(
          uiState = uiState,
          accent = emAccent,
          onSelectIntegrator = onSelectIntegrator,
          onToggleEFieldGrid = onToggleEFieldGrid,
          onToggleVelocityVectors = onToggleVelocityVectors,
          onToggleForceVectors = onToggleForceVectors,
          onEGridSpacingChange = onEGridSpacingChange,
          onTrailLengthChange = onTrailLengthChange,
          onSofteningChange = onSofteningChange,
          onLaunchSignChange = onLaunchSignChange,
          onBZonePolarityChange = onBZonePolarityChange,
        )

        ElectromagnetismInspectorTab.MEASUREMENTS -> MeasurementsTabContent(
          uiState = uiState,
          accent = emAccent,
        )

        ElectromagnetismInspectorTab.THEORY -> TheoryTabContent(
          activePreset = uiState.activePreset,
          accent = emAccent,
        )
      }
      Spacer(modifier = Modifier.height(spacing.xs))
    }
  }
}

@Composable
private fun InspectorTabButton(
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

@Composable
private fun ControlsTabContent(
  uiState: SandboxUiState,
  accent: Color,
  onSelectIntegrator: (IntegratorType) -> Unit,
  onToggleEFieldGrid: (Boolean) -> Unit,
  onToggleVelocityVectors: (Boolean) -> Unit,
  onToggleForceVectors: (Boolean) -> Unit,
  onEGridSpacingChange: (Float) -> Unit,
  onTrailLengthChange: (Int) -> Unit,
  onSofteningChange: (Double) -> Unit,
  onLaunchSignChange: (Boolean) -> Unit,
  onBZonePolarityChange: (Boolean) -> Unit,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("em_inspector_controls_content"),
    verticalArrangement = Arrangement.spacedBy(spacing.md),
  ) {
    // Numerical Integrator
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      LabSectionHeader(
        title = stringResource(R.string.em_controls_section_integrator),
        subtitle = stringResource(R.string.em_controls_integrator_subtitle),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        OptionTile(
          title = stringResource(R.string.em_controls_boris_title),
          subtitle = stringResource(R.string.em_controls_boris_sub),
          selected = uiState.integrator == IntegratorType.BORIS,
          accent = accent,
          onClick = { onSelectIntegrator(IntegratorType.BORIS) },
          modifier = Modifier
            .weight(1f)
            .testTag("integrator_boris_button"),
        )
        OptionTile(
          title = stringResource(R.string.em_controls_rk4_title),
          subtitle = stringResource(R.string.em_controls_rk4_sub),
          selected = uiState.integrator == IntegratorType.RK4,
          accent = accent,
          onClick = { onSelectIntegrator(IntegratorType.RK4) },
          modifier = Modifier
            .weight(1f)
            .testTag("integrator_rk4_button"),
        )
      }
    }

    HorizontalDivider(color = colors.divider, thickness = LabTokens.shapes.dividerThickness)

    // Canvas Overlays
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      LabSectionHeader(title = stringResource(R.string.em_controls_section_overlays))
      InspectorToggleRow(
        label = stringResource(R.string.em_controls_e_grid),
        checked = uiState.showEFieldGrid,
        accent = accent,
        onCheckedChange = onToggleEFieldGrid,
        testTag = "toggle_e_grid_switch",
      )
      InspectorToggleRow(
        label = stringResource(R.string.em_controls_velocity),
        checked = uiState.showVelocityVectors,
        accent = accent,
        onCheckedChange = onToggleVelocityVectors,
        testTag = "toggle_velocity_switch",
      )
      InspectorToggleRow(
        label = stringResource(R.string.em_controls_force),
        checked = uiState.showForceVectors,
        accent = accent,
        onCheckedChange = onToggleForceVectors,
        testTag = "toggle_force_switch",
      )
      InspectorLabeledSlider(
        label = stringResource(R.string.em_controls_grid_spacing),
        readout = "${uiState.eGridSpacingPx.toInt()} dp",
        value = uiState.eGridSpacingPx,
        range = 30f..88f,
        accent = accent,
        onValueChange = onEGridSpacingChange,
      )
      InspectorLabeledSlider(
        label = stringResource(R.string.em_controls_trail_length),
        readout = "${uiState.trailLength} pts",
        value = uiState.trailLength.toFloat(),
        range = 60f..1200f,
        accent = accent,
        onValueChange = { onTrailLengthChange(it.toInt()) },
      )
      InspectorLabeledSlider(
        label = stringResource(R.string.em_controls_softening),
        readout = Formatters.formatDistance(uiState.softeningEpsilon),
        value = uiState.softeningEpsilon.toFloat(),
        range = 0.02f..0.20f,
        accent = accent,
        onValueChange = { onSofteningChange(it.toDouble()) },
      )
    }

    HorizontalDivider(color = colors.divider, thickness = LabTokens.shapes.dividerThickness)

    // Placement Defaults
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      LabSectionHeader(title = stringResource(R.string.em_controls_section_placement))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        OptionTile(
          title = stringResource(R.string.em_controls_launch_pos),
          subtitle = stringResource(R.string.em_controls_launch_pos_sub),
          selected = uiState.launchPositiveCharge,
          accent = accent,
          onClick = { onLaunchSignChange(true) },
          modifier = Modifier.weight(1f),
        )
        OptionTile(
          title = stringResource(R.string.em_controls_launch_neg),
          subtitle = stringResource(R.string.em_controls_launch_neg_sub),
          selected = !uiState.launchPositiveCharge,
          accent = accent,
          onClick = { onLaunchSignChange(false) },
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        OptionTile(
          title = stringResource(R.string.em_controls_b_out),
          subtitle = stringResource(R.string.em_controls_b_out_sub),
          selected = uiState.bZonePositiveOut,
          accent = accent,
          onClick = { onBZonePolarityChange(true) },
          modifier = Modifier.weight(1f),
        )
        OptionTile(
          title = stringResource(R.string.em_controls_b_in),
          subtitle = stringResource(R.string.em_controls_b_in_sub),
          selected = !uiState.bZonePositiveOut,
          accent = accent,
          onClick = { onBZonePolarityChange(false) },
          modifier = Modifier.weight(1f),
        )
      }
    }

    Text(
      text = stringResource(R.string.em_controls_footer),
      style = LabTokens.typography.bodySecondary,
      color = colors.textMuted,
    )
  }
}

@Composable
private fun MeasurementsTabContent(
  uiState: SandboxUiState,
  accent: Color,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val snap = uiState.snapshot

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("em_inspector_measurements_content"),
    verticalArrangement = Arrangement.spacedBy(spacing.md),
  ) {
    LabSectionHeader(title = stringResource(R.string.em_meas_section_sim))

    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        LabMetricTile(
          label = stringResource(R.string.em_meas_time),
          value = Formatters.formatTime(snap.simulationTime),
          accentColor = colors.textPrimary,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = stringResource(R.string.em_meas_steps),
          value = snap.stepCount.toString(),
          accentColor = colors.textPrimary,
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        LabMetricTile(
          label = stringResource(R.string.em_meas_active_particles),
          value = snap.activeParticleCount.toString(),
          accentColor = accent,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = stringResource(R.string.em_meas_total_objects),
          value = snap.totalObjectCount.toString(),
          accentColor = colors.textPrimary,
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        LabMetricTile(
          label = stringResource(R.string.em_meas_fps),
          value = Formatters.formatFps(uiState.fps),
          accentColor = colors.success,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = stringResource(R.string.em_meas_scale),
          value = Formatters.formatScale(uiState.timeScale.toDouble()),
          accentColor = accent,
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        LabMetricTile(
          label = stringResource(R.string.em_meas_integrator),
          value = snap.integrator.shortLabel,
          accentColor = accent,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = stringResource(R.string.em_meas_substeps),
          value = snap.lastSubstepsMax.toString(),
          accentColor = if (snap.lastSubstepsMax > 1) colors.warning else colors.textSecondary,
          modifier = Modifier.weight(1f),
        )
      }
      LabMetricTile(
        label = stringResource(R.string.em_meas_total_ke),
        value = Formatters.formatScientific(snap.totalKineticEnergy, 3),
        unit = "J",
        accentColor = accent,
        modifier = Modifier.fillMaxWidth(),
      )
    }

    HorizontalDivider(color = colors.divider, thickness = LabTokens.shapes.dividerThickness)

    LabSectionHeader(
      title = stringResource(R.string.em_meas_section_selected),
      trailing = snap.selectedObjectLabel?.let { label ->
        {
          LabStatusBadge(
            label = label.uppercase(),
            kind = LabStatusKind.ACTIVE,
            accentOverride = accent,
            showDot = false,
          )
        }
      },
    )

    if (snap.selectedParticleKE == null) {
      LabSurface(
        tone = LabSurfaceTone.CONTAINER,
        shape = LabTokens.shapes.control,
        contentPadding = PaddingValues(spacing.sm),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = stringResource(R.string.em_meas_selected_none),
          style = LabTokens.typography.bodySecondary,
          color = colors.textSecondary,
        )
      }
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        LabMetricTile(
          label = stringResource(R.string.em_meas_sel_ke),
          value = Formatters.formatScientific(snap.selectedParticleKE, 3),
          unit = "J",
          accentColor = accent,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = stringResource(R.string.em_meas_sel_speed),
            value = snap.selectedParticleSpeed?.let { Formatters.formatScientific(it, 2) } ?: "—",
            unit = "m/s",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = stringResource(R.string.em_meas_sel_charge),
            value = snap.selectedParticleCharge?.let { Formatters.formatCharge(it) } ?: "—",
            accentColor = colors.textPrimary,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
private fun TheoryTabContent(
  activePreset: PresetId,
  accent: Color,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val (presetTitleRes, presetDescRes) = when (activePreset) {
    PresetId.CYCLOTRON_ORBIT -> R.string.preset_cyclotron to R.string.em_theory_cyclotron_desc
    PresetId.VELOCITY_SELECTOR -> R.string.preset_velocity_selector to R.string.em_theory_selector_desc
    PresetId.ELECTRIC_DIPOLE_SLINGSHOT -> R.string.preset_dipole to R.string.em_theory_dipole_desc
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("em_inspector_theory_content"),
    verticalArrangement = Arrangement.spacedBy(spacing.md),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      LabSectionHeader(
        title = stringResource(R.string.em_theory_section_preset),
        trailing = {
          LabStatusBadge(
            label = stringResource(presetTitleRes),
            kind = LabStatusKind.ACTIVE,
            accentOverride = accent,
            showDot = false,
          )
        },
      )
      LabSurface(
        tone = LabSurfaceTone.CONTAINER,
        shape = LabTokens.shapes.control,
        contentPadding = PaddingValues(spacing.sm),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = stringResource(presetDescRes),
          style = LabTokens.typography.bodySecondary,
          color = colors.textSecondary,
        )
      }
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      LabSectionHeader(title = stringResource(R.string.em_theory_section_equations))
      LabEquationCard(
        label = stringResource(R.string.em_theory_eq_lorentz_label),
        formula = "F = q(E + v × B)",
        explanation = stringResource(R.string.em_theory_eq_lorentz_exp),
        assumptions = stringResource(R.string.em_theory_eq_lorentz_assump),
        accentColor = accent,
      )
      LabEquationCard(
        label = stringResource(R.string.em_theory_eq_cyclo_label),
        formula = "r = m·v / (|q·B|)",
        explanation = stringResource(R.string.em_theory_eq_cyclo_exp),
        accentColor = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES),
      )
      LabEquationCard(
        label = stringResource(R.string.em_theory_eq_selector_label),
        formula = "v₀ = E / B",
        explanation = stringResource(R.string.em_theory_eq_selector_exp),
        accentColor = colors.success,
      )
      LabEquationCard(
        label = stringResource(R.string.em_theory_eq_coulomb_label),
        formula = "F = k·q₁q₂·r / (r² + ε²)^(3/2)",
        explanation = stringResource(R.string.em_theory_eq_coulomb_exp),
        accentColor = colors.warning,
      )
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      LabSectionHeader(title = stringResource(R.string.em_theory_section_tools))
      LabSurface(
        tone = LabSurfaceTone.CONTAINER,
        shape = LabTokens.shapes.control,
        contentPadding = PaddingValues(spacing.sm),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = stringResource(R.string.em_theory_tools_body),
          style = LabTokens.typography.bodySecondary,
          color = colors.textSecondary,
        )
      }
    }
  }
}

@Composable
private fun OptionTile(
  title: String,
  subtitle: String,
  selected: Boolean,
  accent: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  Surface(
    onClick = onClick,
    shape = LabTokens.shapes.control,
    color = if (selected) accent.copy(alpha = 0.16f) else colors.surfaceContainer,
    border = BorderStroke(
      width = if (selected) LabTokens.shapes.borderWidthFocused else LabTokens.shapes.borderWidth,
      color = if (selected) accent else colors.borderSubtle,
    ),
    modifier = modifier
      .heightIn(min = 52.dp)
      .semantics {
        role = Role.RadioButton
        this.selected = selected
      },
  ) {
    Column(
      modifier = Modifier.padding(horizontal = LabTokens.spacing.sm, vertical = LabTokens.spacing.xs),
      verticalArrangement = Arrangement.Center,
    ) {
      Text(
        text = title,
        style = LabTokens.typography.label.copy(
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) accent else colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = subtitle,
        style = LabTokens.typography.microLabel,
        color = colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun InspectorToggleRow(
  label: String,
  checked: Boolean,
  accent: Color,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  val colors = LabTokens.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = LabTokens.spacing.minTouchTarget),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = LabTokens.typography.body,
      color = colors.textPrimary,
      modifier = Modifier.weight(1f),
    )
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = colors.onAccent,
        checkedTrackColor = accent,
        uncheckedTrackColor = colors.surfaceContainer,
      ),
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun InspectorLabeledSlider(
  label: String,
  readout: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  accent: Color,
  onValueChange: (Float) -> Unit,
) {
  val colors = LabTokens.colors
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = LabTokens.typography.bodySecondary,
        color = colors.textSecondary,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = readout,
        style = LabTokens.typography.telemetryCompact,
        color = accent,
      )
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = range,
      colors = SliderDefaults.colors(
        thumbColor = accent,
        activeTrackColor = accent,
        inactiveTrackColor = colors.surfaceContainer,
      ),
      modifier = Modifier.fillMaxWidth(),
    )
  }
}
