package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.OscillatorIntegratorType
import com.example.physics.waves.ShmSnapshot
import com.example.ui.theme.LabAmberSoft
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
import java.util.Locale
import kotlin.math.round

/** Displays live SI telemetry from [OscillationEngine]: kinematics, energies, and frequency properties. */
@Composable
fun ShmMeasurementsCard(
  snapshot: ShmSnapshot,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("shm_measurements_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.shm_section_measurements),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = "SI UNITS",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabTextMuted,
        )
      }

      // Row 1: Kinematics
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MetricCell("TIME (t)", formatSi(snapshot.timeSeconds, 2, "s"), LabTextPrimary, Modifier.weight(1f))
        MetricCell("DISP (x)", formatSi(snapshot.displacement, 3, "m"), LabCyan, Modifier.weight(1f))
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MetricCell("VEL (v)", formatSi(snapshot.velocity, 3, "m/s"), LabEmerald, Modifier.weight(1f))
        MetricCell("ACCEL (a)", formatSi(snapshot.acceleration, 3, "m/s²"), LabAmberSoft, Modifier.weight(1f))
      }

      // Energy breakdown + stacked visual bar
      val total = snapshot.energy.totalEnergy
      val keFrac = if (total > 1e-12) (snapshot.energy.kineticEnergy / total).toFloat().coerceIn(0f, 1f) else 0.5f
      val peFrac = (1f - keFrac).coerceIn(0f, 1f)

      Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          MetricCell("KE (½mv²)", formatSi(snapshot.energy.kineticEnergy, 3, "J"), LabEmerald, Modifier.weight(1f))
          MetricCell("PE (½kx²)", formatSi(snapshot.energy.potentialEnergy, 3, "J"), LabCyan, Modifier.weight(1f))
          MetricCell("TOTAL (E)", formatSi(total, 3, "J"), LabTextPrimary, Modifier.weight(1f))
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(LabSurfaceContainer),
        ) {
          if (keFrac > 0.001f) {
            Box(
              modifier = Modifier
                .weight(keFrac)
                .height(6.dp)
                .background(LabEmerald),
            )
          }
          if (peFrac > 0.001f) {
            Box(
              modifier = Modifier
                .weight(peFrac)
                .height(6.dp)
                .background(LabCyan),
            )
          }
        }
      }

      // Modal / natural frequency metrics
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MetricCell("ω₀", formatSi(snapshot.omega0, 2, "rad/s"), LabTextSecondary, Modifier.weight(1f))
        MetricCell("f₀", formatSi(snapshot.frequencyHz, 2, "Hz"), LabTextSecondary, Modifier.weight(1f))
        val periodText = if (snapshot.periodSeconds.isFinite()) {
          formatSi(snapshot.periodSeconds, 2, "s")
        } else {
          "∞"
        }
        MetricCell("PERIOD (T)", periodText, LabTextSecondary, Modifier.weight(1f))
      }
    }
  }
}

@Composable
private fun MetricCell(
  label: String,
  value: String,
  valueColor: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(9.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.7f)),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MonoReadoutStyle.copy(fontSize = 9.sp),
        color = LabTextMuted,
        maxLines = 1,
      )
      Text(
        text = value,
        style = MonoReadoutStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
        color = valueColor,
        maxLines = 1,
      )
    }
  }
}

/** Validated parameter sliders and integrator selector for [ShmParameters]. */
@Composable
fun ShmParameterControlsCard(
  uiState: ShmUiState,
  onMassChange: (Double) -> Unit,
  onSpringChange: (Double) -> Unit,
  onInitialDisplacementChange: (Double) -> Unit,
  onInitialVelocityChange: (Double) -> Unit,
  onSelectIntegrator: (OscillatorIntegratorType) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("shm_parameters_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = stringResource(R.string.shm_section_parameters),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
      )

      if (uiState.errorMessage != null) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabDanger.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.6f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("shm_error_banner"),
        ) {
          Text(
            text = uiState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      ParameterSlider(
        label = stringResource(R.string.shm_param_mass),
        valueText = String.format(Locale.US, "%.2f kg", uiState.massKg),
        value = uiState.massKg.toFloat(),
        range = ShmControlRanges.MIN_MASS_KG.toFloat()..ShmControlRanges.MAX_MASS_KG.toFloat(),
        onValueChange = { onMassChange(roundTo(it.toDouble(), 0.1)) },
        testTag = "shm_mass_slider",
      )

      ParameterSlider(
        label = stringResource(R.string.shm_param_spring),
        valueText = String.format(Locale.US, "%.1f N/m", uiState.springConstantNPerM),
        value = uiState.springConstantNPerM.toFloat(),
        range = ShmControlRanges.MIN_SPRING_N_PER_M.toFloat()..ShmControlRanges.MAX_SPRING_N_PER_M.toFloat(),
        onValueChange = { onSpringChange(roundTo(it.toDouble(), 1.0)) },
        testTag = "shm_spring_slider",
      )

      ParameterSlider(
        label = stringResource(R.string.shm_param_x0),
        valueText = String.format(Locale.US, "%+.2f m", uiState.initialDisplacementM),
        value = uiState.initialDisplacementM.toFloat(),
        range = ShmControlRanges.MIN_DISPLACEMENT_M.toFloat()..ShmControlRanges.MAX_DISPLACEMENT_M.toFloat(),
        onValueChange = { onInitialDisplacementChange(roundTo(it.toDouble(), 0.05)) },
        testTag = "shm_x0_slider",
      )

      ParameterSlider(
        label = stringResource(R.string.shm_param_v0),
        valueText = String.format(Locale.US, "%+.2f m/s", uiState.initialVelocityMPerS),
        value = uiState.initialVelocityMPerS.toFloat(),
        range = ShmControlRanges.MIN_VELOCITY_M_PER_S.toFloat()..ShmControlRanges.MAX_VELOCITY_M_PER_S.toFloat(),
        onValueChange = { onInitialVelocityChange(roundTo(it.toDouble(), 0.1)) },
        testTag = "shm_v0_slider",
      )

      // Integrator toggle (Velocity Verlet | RK4)
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = stringResource(R.string.shm_param_integrator),
          style = MaterialTheme.typography.bodySmall,
          color = LabTextSecondary,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          for (type in OscillatorIntegratorType.entries) {
            val selected = uiState.integrator == type
            Surface(
              onClick = { onSelectIntegrator(type) },
              shape = RoundedCornerShape(10.dp),
              color = if (selected) LabCyanContainer else LabSurfaceElevated,
              border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag(
                  if (type == OscillatorIntegratorType.VELOCITY_VERLET) {
                    "shm_integrator_verlet"
                  } else {
                    "shm_integrator_rk4"
                  },
                ),
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
              ) {
                Text(
                  text = type.label,
                  style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                  ),
                  color = if (selected) LabCyan else LabTextSecondary,
                  maxLines = 1,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ParameterSlider(
  label: String,
  valueText: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  testTag: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = LabTextSecondary,
      )
      Text(
        text = valueText,
        style = MonoReadoutStyle.copy(fontSize = 12.sp),
        color = LabCyan,
      )
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onValueChange,
      valueRange = range,
      colors = SliderDefaults.colors(
        thumbColor = LabCyan,
        activeTrackColor = LabCyan,
        inactiveTrackColor = LabSurfaceContainer,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .semantics { contentDescription = "$label, $valueText" }
        .testTag(testTag),
    )
  }
}

/** Pinned bottom playback bar with state badge and Start / Pause / Resume / Reset actions. */
@Composable
fun ShmPlaybackBar(
  playbackState: ShmPlaybackState,
  onStart: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onReset: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val statusColor = when (playbackState) {
    ShmPlaybackState.READY -> LabCyan
    ShmPlaybackState.RUNNING -> LabEmerald
    ShmPlaybackState.PAUSED -> LabAmberSoft
  }
  val primaryLabel = when (playbackState) {
    ShmPlaybackState.READY -> stringResource(R.string.shm_action_start)
    ShmPlaybackState.RUNNING -> stringResource(R.string.shm_action_pause)
    ShmPlaybackState.PAUSED -> stringResource(R.string.shm_action_resume)
  }
  val primaryAction = when (playbackState) {
    ShmPlaybackState.READY -> onStart
    ShmPlaybackState.RUNNING -> onPause
    ShmPlaybackState.PAUSED -> onResume
  }
  val primaryIcon = if (playbackState == ShmPlaybackState.RUNNING) {
    Icons.Outlined.Pause
  } else {
    Icons.Outlined.PlayArrow
  }

  Surface(
    color = LabSurface,
    tonalElevation = 2.dp,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Clear playback state badge
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = statusColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f)),
        modifier = Modifier.testTag("shm_playback_state_badge"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Box(
            modifier = Modifier
              .size(7.dp)
              .clip(CircleShape)
              .background(statusColor),
          )
          Text(
            text = playbackState.label.uppercase(Locale.US),
            style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = statusColor,
          )
        }
      }

      // Primary Start / Pause / Resume control
      Surface(
        onClick = primaryAction,
        shape = RoundedCornerShape(12.dp),
        color = if (playbackState == ShmPlaybackState.RUNNING) LabCyanContainer else LabCyan,
        border = BorderStroke(1.dp, LabCyan),
        modifier = Modifier
          .weight(1f)
          .heightIn(min = 48.dp)
          .testTag("shm_primary_playback_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = primaryIcon,
            contentDescription = null,
            tint = if (playbackState == ShmPlaybackState.RUNNING) LabCyan else LabOnAccent,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = primaryLabel,
            style = MaterialTheme.typography.titleSmall,
            color = if (playbackState == ShmPlaybackState.RUNNING) LabCyan else LabOnAccent,
          )
        }
      }

      // Reset control
      Surface(
        onClick = onReset,
        shape = RoundedCornerShape(12.dp),
        color = LabSurfaceElevated,
        border = BorderStroke(1.dp, LabBorderSubtle),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("shm_reset_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Outlined.Replay,
            contentDescription = stringResource(R.string.shm_action_reset),
            tint = LabTextPrimary,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.shm_action_reset),
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp),
            color = LabTextPrimary,
          )
        }
      }
    }
  }
}

private fun formatSi(value: Double, decimals: Int, unit: String): String {
  if (!value.isFinite()) return "—"
  return String.format(Locale.US, "%.${decimals}f %s", value, unit)
}

private fun roundTo(value: Double, step: Double): Double =
  round(value / step) * step
