package com.example.ui.acoustics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabOnAccent
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale

private val tdAccent: Color
  @Composable get() = LabTokens.colors.branches.accentFor(LabBranchId.ACOUSTICS)

private val tdAccentContainer: Color
  @Composable get() = tdAccent.copy(alpha = 0.16f)

/**
 * Controller-connected playback controls card for the Layered Time-Domain Laboratory.
 *
 * Strictly delegates all playback transitions and speed updates to [controller], without
 * duplicating simulation state, introducing animation loops, or stepping the engine directly.
 */
@Composable
fun LayeredTimeDomainPlaybackControlsCard(
  controller: LayeredTimeDomainController,
  modifier: Modifier = Modifier,
  isTransitioning: Boolean = false,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  LayeredTimeDomainPlaybackControls(
    uiState = uiState,
    onStart = { controller.start() },
    onPause = { controller.pause() },
    onResume = { controller.resume() },
    onStepSingle = { controller.stepSingle() },
    onReset = { controller.reset() },
    onSelectPlaybackSpeed = { speed -> controller.setPlaybackSpeed(speed) },
    isTransitioning = isTransitioning,
    modifier = modifier,
  )
}

/**
 * Reusable, stateless playback controls component for the Layered Time-Domain Laboratory.
 *
 * Renders transport controls (`Play`, `Pause`, `Resume`, `Step`, destructive `Reset`), the
 * Stage 7B-R2.2 playback-speed selector (`0.25x..2.0x`), real controller telemetry, and
 * validation/warning/error banners. Never mutates [uiState] or performs simulation stepping.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LayeredTimeDomainPlaybackControls(
  uiState: LayeredTimeDomainUiState,
  onStart: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onStepSingle: () -> Unit,
  onReset: () -> Unit,
  onSelectPlaybackSpeed: (LayeredTimeDomainSimulationSpeed) -> Unit,
  modifier: Modifier = Modifier,
  isTransitioning: Boolean = false,
  nominalPhysicsSecondsPerWallSecond: Double =
    LayeredTimeDomainTiming.NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND,
) {
  val state = uiState.playbackState
  val canPlay = !isTransitioning && state.canStart
  val canPause = !isTransitioning && state.canPause
  val canResume = !isTransitioning && state.canResume
  val canStep = !isTransitioning && state != LayeredTimeDomainPlaybackState.RUNNING
  val canReset = !isTransitioning

  val safeNominal =
    if (nominalPhysicsSecondsPerWallSecond.isFinite() && nominalPhysicsSecondsPerWallSecond > 0.0) {
      nominalPhysicsSecondsPerWallSecond
    } else {
      LayeredTimeDomainTiming.NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND
    }

  val configuredMaxDt = run {
    val p = uiState.parameters
    val dt = (uiState.configuration.maxCourantNumber * p.minDxMeters) / p.maxUnrelaxedSoundSpeedMPerS
    if (dt.isFinite() && dt > 0.0) dt else p.maxStableSubstepDt
  }

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("layered_td_controls_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Header + current playback state badge.
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Playback Controls",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (isTransitioning) {
            StatusPill(
              label = "UPDATING",
              accent = LabTextSecondary,
              containerColor = LabSurfaceElevated,
              contentDescription = "Playback transition in progress",
              modifier = Modifier.testTag("layered_td_transition_badge"),
            )
          }
          StatusPill(
            label = state.label,
            accent = when (state) {
              LayeredTimeDomainPlaybackState.READY -> tdAccent
              LayeredTimeDomainPlaybackState.RUNNING -> LabEmerald
              LayeredTimeDomainPlaybackState.PAUSED -> LabAmber
            },
            containerColor = when (state) {
              LayeredTimeDomainPlaybackState.READY -> tdAccentContainer
              LayeredTimeDomainPlaybackState.RUNNING -> LabEmerald.copy(alpha = 0.16f)
              LayeredTimeDomainPlaybackState.PAUSED -> LabAmber.copy(alpha = 0.16f)
            },
            contentDescription = "Playback state: ${state.label}",
            modifier = Modifier.testTag("layered_td_playback_state"),
          )
        }
      }

      // Row 1: Primary transport controls (Play, Pause, Resume).
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        TransportButton(
          label = "Play",
          enabled = canPlay,
          containerColor = tdAccent,
          contentColor = LabOnAccent,
          contentDescription = "Start playback from ready state",
          onClick = onStart,
          modifier = Modifier
            .weight(1f)
            .testTag("layered_td_play_button"),
        )
        TransportButton(
          label = "Pause",
          enabled = canPause,
          containerColor = LabAmber,
          contentColor = LabOnAccent,
          contentDescription = "Pause running playback",
          onClick = onPause,
          modifier = Modifier
            .weight(1f)
            .testTag("layered_td_pause_button"),
        )
        TransportButton(
          label = "Resume",
          enabled = canResume,
          containerColor = LabEmerald,
          contentColor = LabOnAccent,
          contentDescription = "Resume paused playback",
          onClick = onResume,
          modifier = Modifier
            .weight(1f)
            .testTag("layered_td_resume_button"),
        )
      }

      // Row 2: Single-step vs clearly separated destructive Reset action.
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onStepSingle,
          enabled = canStep,
          border = BorderStroke(1.dp, if (canStep) tdAccent.copy(alpha = 0.65f) else LabTokens.colors.borderSubtle),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .semantics {
              contentDescription = "Advance one single physics step while paused"
            }
            .testTag("layered_td_step_button"),
        ) {
          Text(
            text = "Step",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (canStep) tdAccent else LabTextMuted,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        }

        OutlinedButton(
          onClick = onReset,
          enabled = canReset,
          colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (canReset) LabDanger.copy(alpha = 0.10f) else Color.Transparent,
            contentColor = LabDanger,
            disabledContentColor = LabTextMuted,
          ),
          border = BorderStroke(
            width = 1.dp,
            color = if (canReset) LabDanger.copy(alpha = 0.70f) else LabBorderSubtle,
          ),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .semantics {
              contentDescription = "Reset simulation to initial state (destructive action)"
            }
            .testTag("layered_td_reset_button"),
        ) {
          Text(
            text = "Reset",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (canReset) LabDanger else LabTextMuted,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      HorizontalDivider(color = LabBorderSubtle.copy(alpha = 0.7f))

      // Playback-speed selector (R2.2 presets: 0.25x, 0.5x, 1.0x, 1.5x, 2.0x).
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Playback Speed",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = LabTextPrimary,
          )
          Text(
            text = formatSpeedMultiplier(uiState.simulationSpeed.multiplier),
            style = MonoReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = tdAccent,
            modifier = Modifier
              .semantics {
                contentDescription =
                  "Current playback speed ${formatSpeedMultiplier(uiState.simulationSpeed.multiplier)}"
              }
              .testTag("layered_td_speed_current"),
          )
        }

        FlowRow(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("layered_td_speed_selector"),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          LayeredTimeDomainSimulationSpeed.PRESETS.forEach { preset ->
            val isSelected = uiState.simulationSpeed == preset
            val label = formatSpeedMultiplier(preset.multiplier)
            SpeedPresetChip(
              label = label,
              isSelected = isSelected,
              enabled = !isTransitioning,
              onClick = { onSelectPlaybackSpeed(preset) },
              modifier = Modifier.testTag(speedPresetTestTag(preset.multiplier)),
            )
          }
        }

        Text(
          text = "Visual pacing: ${formatSiValue(safeNominal * uiState.simulationSpeed.multiplier, "s_phys/s_wall", 4)} (scales playback only, not solver Δt or CFL).",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabTextMuted,
          modifier = Modifier.testTag("layered_td_pacing_caption"),
        )
      }

      HorizontalDivider(color = LabBorderSubtle.copy(alpha = 0.7f))

      // Actual controller telemetry readouts (no invented values).
      FlowRow(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("layered_td_telemetry_section"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        TelemetryChip(
          label = "Sim Time",
          value = formatSiValue(uiState.simulationTimeSeconds, "s", decimals = 5),
          accent = tdAccent,
          modifier = Modifier.testTag("layered_td_ctrl_time"),
        )
        TelemetryChip(
          label = "Steps",
          value = uiState.stepCount.toString(),
          accent = LabTextPrimary,
          modifier = Modifier.testTag("layered_td_ctrl_steps"),
        )
        TelemetryChip(
          label = "Last CFL",
          value = "${formatCfl(uiState.lastCourantNumber)} / ≤${formatCfl(uiState.configuration.maxCourantNumber)}",
          accent = LabEmerald,
          modifier = Modifier.testTag("layered_td_ctrl_cfl"),
        )
        TelemetryChip(
          label = "Substeps",
          value = "${uiState.lastSubsteps} / ${uiState.configuration.maxInternalSubsteps}",
          accent = LabTextSecondary,
          modifier = Modifier.testTag("layered_td_ctrl_substeps"),
        )
        TelemetryChip(
          label = "Max Δt",
          value = formatSiValue(configuredMaxDt, "s", decimals = 2),
          accent = LabTextSecondary,
          modifier = Modifier.testTag("layered_td_ctrl_max_dt"),
        )
      }

      // Numerical warning banner.
      uiState.numericalWarning?.let { warning ->
        MessageBanner(
          text = warning,
          accent = LabAmber,
          roleLabel = "Numerical warning",
          modifier = Modifier.testTag("layered_td_ctrl_warning"),
        )
      }

      // Error message banner.
      uiState.errorMessage?.let { error ->
        MessageBanner(
          text = error,
          accent = LabDanger,
          roleLabel = "Error",
          modifier = Modifier.testTag("layered_td_ctrl_error"),
        )
      }

      // Validation issue list (shown when structured issues exist).
      if (uiState.validationIssues.isNotEmpty()) {
        Surface(
          color = LabDanger.copy(alpha = 0.08f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.40f)),
          modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag("layered_td_ctrl_validation_issues"),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = "Validation Issues (${uiState.validationIssues.size})",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = LabDanger,
            )
            uiState.validationIssues.forEach { issue ->
              Text(
                text = "• ${issue.field}: ${issue.message}",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = LabTextPrimary,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TransportButton(
  label: String,
  enabled: Boolean,
  containerColor: Color,
  contentColor: Color,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Button(
    onClick = onClick,
    enabled = enabled,
    colors = ButtonDefaults.buttonColors(
      containerColor = containerColor,
      contentColor = contentColor,
      disabledContainerColor = LabSurfaceElevated,
      disabledContentColor = LabTextMuted,
    ),
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
    modifier = modifier
      .heightIn(min = 48.dp)
      .semantics {
        this.contentDescription = contentDescription
      },
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
      maxLines = 1,
      softWrap = false,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun SpeedPresetChip(
  label: String,
  isSelected: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bg = when {
    isSelected && enabled -> tdAccentContainer
    isSelected -> LabTokens.colors.surfaceElevated
    else -> LabTokens.colors.surfaceElevated.copy(alpha = 0.65f)
  }
  val border = when {
    isSelected && enabled -> tdAccent
    isSelected -> LabTokens.colors.borderSubtle
    else -> LabTokens.colors.borderSubtle.copy(alpha = 0.7f)
  }
  val textColor = when {
    isSelected && enabled -> tdAccent
    enabled -> LabTextPrimary
    else -> LabTextMuted
  }
  Surface(
    onClick = onClick,
    enabled = enabled,
    color = bg,
    shape = LabTokens.shapes.control,
    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, border),
    modifier = modifier
      .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
      .semantics {
        role = Role.RadioButton
        selected = isSelected
        contentDescription = "Set playback speed to $label"
      },
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MonoReadoutStyle.copy(
          fontSize = 11.sp,
          fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = textColor,
        maxLines = 1,
        softWrap = false,
      )
    }
  }
}

@Composable
private fun StatusPill(
  label: String,
  accent: Color,
  containerColor: Color,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = containerColor,
    shape = RoundedCornerShape(8.dp),
    modifier = modifier.semantics(mergeDescendants = true) {
      this.contentDescription = contentDescription
    },
  ) {
    Text(
      text = label,
      style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
      color = accent,
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}

@Composable
private fun TelemetryChip(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.semantics(mergeDescendants = true) {},
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = LabTextMuted,
      maxLines = 1,
    )
    Text(
      text = value,
      style = MonoReadoutStyle.copy(fontSize = 11.sp),
      color = accent,
      maxLines = 1,
    )
  }
}

@Composable
private fun MessageBanner(
  text: String,
  accent: Color,
  roleLabel: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = accent.copy(alpha = 0.13f),
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
    modifier = modifier
      .fillMaxWidth()
      .semantics(mergeDescendants = true) {
        contentDescription = "$roleLabel: $text"
      },
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.bodySmall,
      color = accent,
      modifier = Modifier.padding(10.dp),
    )
  }
}

private fun formatSpeedMultiplier(multiplier: Double): String = when (multiplier) {
  0.25 -> "0.25x"
  0.5 -> "0.5x"
  1.0 -> "1.0x"
  1.5 -> "1.5x"
  2.0 -> "2.0x"
  else -> String.format(Locale.US, "%.2fx", multiplier)
}

private fun speedPresetTestTag(multiplier: Double): String =
  "layered_td_speed_" + formatSpeedMultiplier(multiplier).removeSuffix("x").replace('.', '_')

private fun formatCfl(value: Double): String =
  if (value.isFinite()) String.format(Locale.US, "%.3f", value) else "—"
