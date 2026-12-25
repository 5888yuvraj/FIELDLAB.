package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.InteractionTool
import com.example.physics.PresetId
import com.example.physics.SimulationController
import com.example.physics.SimulationSnapshot
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabCyanContainer
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabOnAccent
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle

@Composable
fun TopInstrumentBar(
  objectCount: Int,
  activePreset: PresetId,
  onSelectPreset: (PresetId) -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(LabSurface.copy(alpha = 0.94f))
      .padding(top = 6.dp, bottom = 6.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(LabCyan),
        )
        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.titleLarge,
          color = LabTextPrimary,
        )
        Surface(
          color = LabSurfaceContainer,
          shape = RoundedCornerShape(6.dp),
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          Text(
            text = "$objectCount OBJ",
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabTextSecondary,
            modifier = Modifier
              .padding(horizontal = 7.dp, vertical = 3.dp)
              .testTag("object_count_badge"),
          )
        }
      }

      IconButton(
        onClick = onOpenSettings,
        modifier = Modifier.testTag("open_settings_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Tune,
          contentDescription = stringResource(R.string.action_settings),
          tint = LabTextPrimary,
          modifier = Modifier.size(22.dp),
        )
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      PresetChip(
        label = stringResource(R.string.preset_cyclotron),
        selected = activePreset == PresetId.CYCLOTRON_ORBIT,
        onClick = { onSelectPreset(PresetId.CYCLOTRON_ORBIT) },
        testTag = "preset_cyclotron_button",
      )
      PresetChip(
        label = stringResource(R.string.preset_velocity_selector),
        selected = activePreset == PresetId.VELOCITY_SELECTOR,
        onClick = { onSelectPreset(PresetId.VELOCITY_SELECTOR) },
        testTag = "preset_velocity_selector_button",
      )
      PresetChip(
        label = stringResource(R.string.preset_dipole),
        selected = activePreset == PresetId.ELECTRIC_DIPOLE_SLINGSHOT,
        onClick = { onSelectPreset(PresetId.ELECTRIC_DIPOLE_SLINGSHOT) },
        testTag = "preset_dipole_button",
      )
    }
  }
}

@Composable
private fun PresetChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) LabCyanContainer else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = Modifier
      .heightIn(min = 48.dp)
      .padding(vertical = 4.dp)
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall.copy(
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) LabCyan else LabTextSecondary,
      )
    }
  }
}

@Composable
fun TelemetryHudCard(
  visible: Boolean,
  fps: Double,
  timeScale: Float,
  snapshot: SimulationSnapshot,
  onToggleCollapse: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = true,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier,
  ) {
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = LabSurface.copy(alpha = 0.84f),
      border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.85f)),
      modifier = Modifier
        .clickable(onClick = onToggleCollapse)
        .testTag("telemetry_hud_card"),
    ) {
      if (!visible) {
        Text(
          text = "HUD • ${Formatters.formatFps(fps)} FPS",
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabCyan,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        )
      } else {
        Column(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HudMetric(label = "FPS", value = Formatters.formatFps(fps), valueColor = LabEmerald)
            HudMetric(label = "ACT", value = "${snapshot.activeParticleCount}")
            HudMetric(label = "INT", value = snapshot.integrator.shortLabel, valueColor = LabCyan)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HudMetric(label = "t", value = Formatters.formatTime(snapshot.simulationTime))
            HudMetric(label = "×", value = Formatters.formatScale(timeScale.toDouble()))
            HudMetric(
              label = "SUB",
              value = "${snapshot.lastSubstepsMax}",
              valueColor = if (snapshot.lastSubstepsMax > 1) Color(0xFFFBBF24) else LabTextSecondary,
            )
          }
          val keText = snapshot.selectedParticleKE?.let {
            "${Formatters.formatScientific(it, 2)} J"
          } ?: "—"
          HudMetric(
            label = snapshot.selectedObjectLabel?.uppercase() ?: "SEL KE",
            value = keText,
            valueColor = if (snapshot.selectedParticleKE != null) LabCyan else LabTextMuted,
          )
        }
      }
    }
  }
}

@Composable
private fun HudMetric(
  label: String,
  value: String,
  valueColor: Color = LabTextPrimary,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(
      text = label,
      style = MonoReadoutStyle.copy(fontSize = 9.sp),
      color = LabTextMuted,
    )
    Text(
      text = value,
      style = MonoReadoutStyle.copy(fontSize = 11.sp),
      color = valueColor,
    )
  }
}

@Composable
fun FloatingCameraControls(
  onZoomIn: () -> Unit,
  onZoomOut: () -> Unit,
  onResetCamera: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = LabSurface.copy(alpha = 0.86f),
    border = BorderStroke(1.dp, LabBorderSubtle),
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
          tint = LabTextPrimary,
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
          tint = LabTextPrimary,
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
          tint = LabCyan,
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
  Row(
    modifier = modifier
      .fillMaxWidth()
      .background(LabSurface.copy(alpha = 0.96f))
      .horizontalScroll(rememberScrollState())
      .padding(horizontal = 10.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    ToolButton(
      label = stringResource(R.string.tool_select),
      icon = Icons.Outlined.PanToolAlt,
      selected = activeTool == InteractionTool.SELECT_MOVE,
      onClick = { onSelectTool(InteractionTool.SELECT_MOVE) },
      testTag = "tool_select_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_launch),
      icon = Icons.Outlined.AutoAwesome,
      selected = activeTool == InteractionTool.LAUNCH_PARTICLE,
      onClick = { onSelectTool(InteractionTool.LAUNCH_PARTICLE) },
      testTag = "tool_launch_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_pos_charge),
      icon = Icons.Outlined.AddCircleOutline,
      selected = activeTool == InteractionTool.PLACE_POS_CHARGE,
      accentColor = Color(0xFFFB7185),
      onClick = { onSelectTool(InteractionTool.PLACE_POS_CHARGE) },
      testTag = "tool_pos_charge_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_neg_charge),
      icon = Icons.Outlined.RemoveCircleOutline,
      selected = activeTool == InteractionTool.PLACE_NEG_CHARGE,
      accentColor = Color(0xFF38BDF8),
      onClick = { onSelectTool(InteractionTool.PLACE_NEG_CHARGE) },
      testTag = "tool_neg_charge_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_e_field),
      icon = Icons.Outlined.ElectricBolt,
      selected = activeTool == InteractionTool.DRAW_E_FIELD,
      accentColor = Color(0xFFFBBF24),
      onClick = { onSelectTool(InteractionTool.DRAW_E_FIELD) },
      testTag = "tool_e_field_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_b_field),
      icon = Icons.Outlined.BorderOuter,
      selected = activeTool == InteractionTool.DRAW_B_FIELD,
      accentColor = Color(0xFF34D399),
      onClick = { onSelectTool(InteractionTool.DRAW_B_FIELD) },
      testTag = "tool_b_field_button",
    )
    ToolButton(
      label = stringResource(R.string.tool_delete),
      icon = Icons.Outlined.DeleteOutline,
      selected = activeTool == InteractionTool.DELETE,
      accentColor = LabDanger,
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
  accentColor: Color = LabCyan,
  onClick: () -> Unit,
  testTag: String,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) accentColor.copy(alpha = 0.16f) else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (selected) accentColor else LabBorderSubtle),
    modifier = Modifier
      .heightIn(min = 48.dp)
      .testTag(testTag),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (selected) accentColor else LabTextSecondary,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp),
        color = if (selected) LabTextPrimary else LabTextSecondary,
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
  Surface(
    color = LabSurface,
    tonalElevation = 2.dp,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      // Play / Pause primary action
      Surface(
        onClick = onTogglePlayPause,
        shape = RoundedCornerShape(12.dp),
        color = if (isRunning) LabCyanContainer else LabCyan,
        border = BorderStroke(1.dp, LabCyan),
        modifier = Modifier
          .size(48.dp)
          .testTag("play_pause_button"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = if (isRunning) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
            contentDescription = stringResource(
              if (isRunning) R.string.action_pause else R.string.action_play
            ),
            tint = if (isRunning) LabCyan else LabOnAccent,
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
          tint = LabTextPrimary,
          modifier = Modifier.size(22.dp),
        )
      }

      // Time scale slider (0.1x – 3.0x)
      Column(
        modifier = Modifier
          .weight(1f)
          .padding(horizontal = 4.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "SCALE",
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
          Text(
            text = Formatters.formatScale(timeScale.toDouble()),
            style = MonoReadoutStyle.copy(fontSize = 11.sp),
            color = LabCyan,
          )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Slider(
          value = timeScale,
          onValueChange = onTimeScaleChange,
          valueRange = SimulationController.MIN_TIME_SCALE.toFloat()..SimulationController.MAX_TIME_SCALE.toFloat(),
          colors = SliderDefaults.colors(
            thumbColor = LabCyan,
            activeTrackColor = LabCyan,
            inactiveTrackColor = LabSurfaceContainer,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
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
          tint = LabTextSecondary,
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
          tint = LabTextPrimary,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}
