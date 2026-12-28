package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BorderOuter
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ElectricBolt
import androidx.compose.material.icons.outlined.PanToolAlt
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.physics.InteractionTool
import com.example.physics.PresetId
import com.example.physics.SimulationController
import com.example.physics.SimulationSnapshot
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens

/**
 * Compact single-row concept/preset header for the Electromagnetism workspace.
 * Avoids duplicating app branding or the root shell's Back control.
 */
@Composable
fun SandboxWorkspaceHeader(
  activePreset: PresetId,
  onSelectPreset: (PresetId) -> Unit,
  onOpenTheory: () -> Unit,
  onOpenInspector: () -> Unit,
  showInspectorAction: Boolean,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val emAccent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)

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
        Row(
          modifier = Modifier
            .weight(1f)
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          LabPresetChip(
            label = stringResource(R.string.preset_cyclotron),
            selected = activePreset == PresetId.CYCLOTRON_ORBIT,
            accentColor = emAccent,
            onClick = { onSelectPreset(PresetId.CYCLOTRON_ORBIT) },
            testTag = "preset_cyclotron_button",
          )
          LabPresetChip(
            label = stringResource(R.string.preset_velocity_selector),
            selected = activePreset == PresetId.VELOCITY_SELECTOR,
            accentColor = emAccent,
            onClick = { onSelectPreset(PresetId.VELOCITY_SELECTOR) },
            testTag = "preset_velocity_selector_button",
          )
          LabPresetChip(
            label = stringResource(R.string.preset_dipole),
            selected = activePreset == PresetId.ELECTRIC_DIPOLE_SLINGSHOT,
            accentColor = emAccent,
            onClick = { onSelectPreset(PresetId.ELECTRIC_DIPOLE_SLINGSHOT) },
            testTag = "preset_dipole_button",
          )
        }

        Spacer(modifier = Modifier.width(spacing.xxs))

        IconButton(
          onClick = onOpenTheory,
          modifier = Modifier.testTag("em_theory_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
            contentDescription = stringResource(R.string.em_action_theory),
            tint = emAccent,
            modifier = Modifier.size(22.dp),
          )
        }

        if (showInspectorAction) {
          IconButton(
            onClick = onOpenInspector,
            modifier = Modifier.testTag("open_settings_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Tune,
              contentDescription = stringResource(R.string.em_action_inspector),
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
 * Compact live telemetry strip docked beneath the simulation canvas so it never occludes
 * particles or field geometry. Tapping opens the Measurements tab in the inspector.
 */
@Composable
fun LiveTelemetryStrip(
  fps: Double,
  timeScale: Float,
  snapshot: SimulationSnapshot,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val emAccent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)
  val stripCd = stringResource(R.string.cd_em_telemetry_strip)

  Surface(
    color = colors.surfaceContainer,
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .heightIn(min = spacing.minTouchTarget)
      .semantics { contentDescription = stripCd }
      .testTag("telemetry_hud_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      HorizontalDivider(
        thickness = LabTokens.shapes.dividerThickness,
        color = colors.divider,
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = spacing.minTouchTarget)
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = spacing.sm, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
      ) {
        StripMetric(
          label = "t",
          value = Formatters.formatTime(snapshot.simulationTime),
          valueColor = colors.textPrimary,
        )
        StripDivider()
        val keText = snapshot.selectedParticleKE?.let {
          "${Formatters.formatScientific(it, 2)} J"
        } ?: "—"
        StripMetric(
          label = snapshot.selectedObjectLabel?.uppercase() ?: "SEL KE",
          value = keText,
          valueColor = if (snapshot.selectedParticleKE != null) emAccent else colors.textMuted,
        )
        StripDivider()
        StripMetric(
          label = "ACT",
          value = "${snapshot.activeParticleCount}",
          valueColor = colors.textPrimary,
        )
        StripDivider()
        StripMetric(
          label = "INT",
          value = snapshot.integrator.shortLabel,
          valueColor = emAccent,
        )
        StripDivider()
        StripMetric(
          label = "FPS",
          value = Formatters.formatFps(fps),
          valueColor = colors.success,
        )
        StripDivider()
        StripMetric(
          label = "SUB",
          value = "${snapshot.lastSubstepsMax}",
          valueColor = if (snapshot.lastSubstepsMax > 1) colors.warning else colors.textSecondary,
        )
        StripDivider()
        StripMetric(
          label = "×",
          value = Formatters.formatScale(timeScale.toDouble()),
          valueColor = colors.textSecondary,
        )
      }
      HorizontalDivider(
        thickness = LabTokens.shapes.dividerThickness,
        color = colors.divider,
      )
    }
  }
}

@Composable
private fun StripMetric(
  label: String,
  value: String,
  valueColor: Color,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(
      text = label,
      style = LabTokens.typography.microLabel,
      color = LabTokens.colors.textMuted,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = value,
      style = LabTokens.typography.telemetryCompact,
      color = valueColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun StripDivider() {
  VerticalDivider(
    modifier = Modifier.size(width = 1.dp, height = 16.dp),
    color = LabTokens.colors.divider,
  )
}

@Composable
fun FloatingCameraControls(
  onZoomIn: () -> Unit,
  onZoomOut: () -> Unit,
  onResetCamera: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val emAccent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)

  Surface(
    shape = LabTokens.shapes.control,
    color = colors.surface.copy(alpha = 0.90f),
    border = BorderStroke(LabTokens.shapes.borderWidth, colors.borderSubtle),
    modifier = modifier,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      IconButton(
        onClick = onZoomIn,
        modifier = Modifier.testTag("zoom_in_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Add,
          contentDescription = stringResource(R.string.action_zoom_in),
          tint = colors.textPrimary,
          modifier = Modifier.size(20.dp),
        )
      }
      IconButton(
        onClick = onZoomOut,
        modifier = Modifier.testTag("zoom_out_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Remove,
          contentDescription = stringResource(R.string.action_zoom_out),
          tint = colors.textPrimary,
          modifier = Modifier.size(20.dp),
        )
      }
      IconButton(
        onClick = onResetCamera,
        modifier = Modifier.testTag("reset_camera_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.CenterFocusStrong,
          contentDescription = stringResource(R.string.action_reset_camera),
          tint = emAccent,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
fun InteractionToolStrip(
  activeTool: InteractionTool,
  onSelectTool: (InteractionTool) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val branches = colors.branches

  Row(
    modifier = modifier
      .fillMaxWidth()
      .background(colors.surface)
      .horizontalScroll(rememberScrollState())
      .padding(horizontal = spacing.xs, vertical = spacing.xxs),
    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    ToolButton(
      label = stringResource(R.string.tool_select),
      icon = Icons.Outlined.PanToolAlt,
      selected = activeTool == InteractionTool.SELECT_MOVE,
      accentColor = branches.accentFor(LabBranchId.ELECTROMAGNETISM),
      onClick = { onSelectTool(InteractionTool.SELECT_MOVE) },
      testTag = "tool_select_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_launch),
      icon = Icons.Outlined.AutoAwesome,
      selected = activeTool == InteractionTool.LAUNCH_PARTICLE,
      accentColor = branches.accentFor(LabBranchId.ELECTROMAGNETISM),
      onClick = { onSelectTool(InteractionTool.LAUNCH_PARTICLE) },
      testTag = "tool_launch_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_pos_charge),
      icon = Icons.Outlined.AddCircleOutline,
      selected = activeTool == InteractionTool.PLACE_POS_CHARGE,
      accentColor = branches.accentFor(LabBranchId.THERMODYNAMICS),
      onClick = { onSelectTool(InteractionTool.PLACE_POS_CHARGE) },
      testTag = "tool_pos_charge_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_neg_charge),
      icon = Icons.Outlined.RemoveCircleOutline,
      selected = activeTool == InteractionTool.PLACE_NEG_CHARGE,
      accentColor = branches.accentFor(LabBranchId.OSCILLATIONS_WAVES),
      onClick = { onSelectTool(InteractionTool.PLACE_NEG_CHARGE) },
      testTag = "tool_neg_charge_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_e_field),
      icon = Icons.Outlined.ElectricBolt,
      selected = activeTool == InteractionTool.DRAW_E_FIELD,
      accentColor = colors.warning,
      onClick = { onSelectTool(InteractionTool.DRAW_E_FIELD) },
      testTag = "tool_e_field_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_b_field),
      icon = Icons.Outlined.BorderOuter,
      selected = activeTool == InteractionTool.DRAW_B_FIELD,
      accentColor = colors.success,
      onClick = { onSelectTool(InteractionTool.DRAW_B_FIELD) },
      testTag = "tool_b_field_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_delete),
      icon = Icons.Outlined.DeleteOutline,
      selected = activeTool == InteractionTool.DELETE,
      accentColor = colors.error,
      onClick = { onSelectTool(InteractionTool.DELETE) },
      testTag = "tool_delete_button",
    )
  }
}

@Composable
private fun ToolButton(
  label: String,
  icon: ImageVector,
  selected: Boolean,
  accentColor: Color,
  onClick: () -> Unit,
  testTag: String,
) {
  val colors = LabTokens.colors
  Surface(
    onClick = onClick,
    shape = LabTokens.shapes.chip,
    color = if (selected) accentColor.copy(alpha = 0.16f) else colors.surfaceContainer,
    border = BorderStroke(
      width = if (selected) LabTokens.shapes.borderWidthFocused else LabTokens.shapes.borderWidth,
      color = if (selected) accentColor else colors.borderSubtle,
    ),
    modifier = Modifier
      .heightIn(min = LabTokens.spacing.minTouchTarget)
      .semantics {
        role = Role.Tab
        this.selected = selected
      }
      .testTag(testTag),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.padding(horizontal = LabTokens.spacing.sm, vertical = LabTokens.spacing.xs),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (selected) accentColor else colors.textSecondary,
        modifier = Modifier.size(18.dp),
      )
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
fun BottomSimulationControlBar(
  isRunning: Boolean,
  timeScale: Float,
  onTogglePlayPause: () -> Unit,
  onStepFrame: () -> Unit,
  onTimeScaleChange: (Float) -> Unit,
  onClearTrails: () -> Unit,
  onResetPreset: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val emAccent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)

  Surface(
    color = colors.surfaceElevated,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      HorizontalDivider(
        thickness = LabTokens.shapes.dividerThickness,
        color = colors.divider,
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = spacing.xs, vertical = spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xxs),
      ) {
        // Play / Pause primary action
        Surface(
          onClick = onTogglePlayPause,
          shape = LabTokens.shapes.control,
          color = if (isRunning) colors.branches.containerFor(emAccent) else emAccent,
          border = BorderStroke(LabTokens.shapes.borderWidthFocused, emAccent),
          modifier = Modifier
            .size(spacing.minTouchTarget)
            .testTag("play_pause_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = if (isRunning) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
              contentDescription = stringResource(
                if (isRunning) R.string.action_pause else R.string.action_play,
              ),
              tint = if (isRunning) emAccent else colors.onAccent,
              modifier = Modifier.size(24.dp),
            )
          }
        }

        IconButton(
          onClick = onStepFrame,
          modifier = Modifier.testTag("step_frame_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.SkipNext,
            contentDescription = stringResource(R.string.action_step),
            tint = colors.textPrimary,
            modifier = Modifier.size(22.dp),
          )
        }

        // Time scale slider (0.1x – 3.0x)
        Column(
          modifier = Modifier
            .weight(1f)
            .padding(horizontal = spacing.xxs),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "SCALE",
              style = LabTokens.typography.microLabel,
              color = colors.textMuted,
              maxLines = 1,
            )
            Text(
              text = Formatters.formatScale(timeScale.toDouble()),
              style = LabTokens.typography.telemetryCompact,
              color = emAccent,
              maxLines = 1,
            )
          }
          Slider(
            value = timeScale,
            onValueChange = onTimeScaleChange,
            valueRange = SimulationController.MIN_TIME_SCALE.toFloat()..SimulationController.MAX_TIME_SCALE.toFloat(),
            colors = SliderDefaults.colors(
              thumbColor = emAccent,
              activeTrackColor = emAccent,
              inactiveTrackColor = colors.surfaceContainer,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("time_scale_slider"),
          )
        }

        IconButton(
          onClick = onClearTrails,
          modifier = Modifier.testTag("clear_trails_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.CleaningServices,
            contentDescription = stringResource(R.string.action_clear_trails),
            tint = colors.textSecondary,
            modifier = Modifier.size(20.dp),
          )
        }

        IconButton(
          onClick = onResetPreset,
          modifier = Modifier.testTag("reset_preset_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Replay,
            contentDescription = stringResource(R.string.action_reset_preset),
            tint = colors.textPrimary,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}
