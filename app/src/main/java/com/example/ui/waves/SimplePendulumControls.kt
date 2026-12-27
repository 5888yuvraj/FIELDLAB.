package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.PendulumPeriodEstimate
import com.example.physics.waves.PendulumPeriodStatus
import com.example.physics.waves.PendulumSnapshot
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabCyanContainer
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.round

/** Compares the small-angle SHM period `T₀` with the numerical elliptic-integral period `T(θ₀)`. */
@Composable
fun SimplePendulumPeriodComparisonCard(
  periodEstimate: PendulumPeriodEstimate,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("pendulum_period_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.pendulum_section_period),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = when (periodEstimate.status) {
            PendulumPeriodStatus.SMALL_ANGLE_LIMIT -> stringResource(R.string.pendulum_period_status_limit)
            PendulumPeriodStatus.QUADRATURE_CONVERGED -> stringResource(R.string.pendulum_period_status_quad)
            PendulumPeriodStatus.NON_LIBRATIONAL_ENERGY -> stringResource(R.string.pendulum_period_status_rotation)
            PendulumPeriodStatus.QUADRATURE_FAILED -> stringResource(R.string.pendulum_period_status_unavailable)
          },
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabViolet,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PendulumMetricCell(
          label = stringResource(R.string.pendulum_metric_t0),
          value = formatSi(periodEstimate.smallAnglePeriodSeconds, 4, "s"),
          valueColor = LabAmberSoft,
          modifier = Modifier.weight(1f),
        )
        val nonlinearText = periodEstimate.nonlinearPeriodSeconds?.let { formatSi(it, 4, "s") } ?: "—"
        PendulumMetricCell(
          label = stringResource(R.string.pendulum_metric_t_nonlinear),
          value = nonlinearText,
          valueColor = LabCyan,
          modifier = Modifier.weight(1f),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val ratioText = periodEstimate.periodRatio?.let {
          String.format(Locale.US, "%.4f×", it)
        } ?: "—"
        val diffText = periodEstimate.periodDeviationPercent?.let {
          String.format(Locale.US, "%+.2f%%", it)
        } ?: "—"
        PendulumMetricCell(
          label = stringResource(R.string.pendulum_metric_ratio),
          value = ratioText,
          valueColor = LabTextPrimary,
          modifier = Modifier.weight(1f),
        )
        PendulumMetricCell(
          label = stringResource(R.string.pendulum_metric_diff),
          value = diffText,
          valueColor = LabEmerald,
          modifier = Modifier.weight(1f),
        )
      }

      Text(
        text = stringResource(R.string.pendulum_period_quadrature_note),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
        color = LabTextMuted,
      )
    }
  }
}

/** Displays live SI telemetry for angle, angular velocity, rod tension, and mechanical energy. */
@Composable
fun SimplePendulumMeasurementsCard(
  snapshot: PendulumSnapshot,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("pendulum_measurements_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.pendulum_section_measurements),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = "SI UNITS",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabTextMuted,
        )
      }

      val angleDeg = snapshot.angleRad * (180.0 / PI)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PendulumMetricCell(
          label = stringResource(R.string.pendulum_metric_time),
          value = formatSi(snapshot.timeSeconds, 2, "s"),
          valueColor = LabTextPrimary,
          modifier = Modifier.weight(1f),
        )
        PendulumMetricCell(
          label = stringResource(R.string.pendulum_metric_theta),
          value = String.format(Locale.US, "%+.1f° (%+.2f)", angleDeg, snapshot.angleRad),
          valueColor = LabCyan,
          modifier = Modifier.weight(1f),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PendulumMetricCell(
          label = stringResource(R.string.pendulum_metric_omega),
          value = formatSi(snapshot.angularVelocityRadPerS, 3, "rad/s"),
          valueColor = LabEmerald,
          modifier = Modifier.weight(1f),
        )
        val inCompression = snapshot.rodTensionN < -1e-6
        val tensionLabel = if (inCompression) {
          stringResource(R.string.pendulum_metric_compression)
        } else {
          stringResource(R.string.pendulum_metric_tension)
        }
        PendulumMetricCell(
          label = tensionLabel,
          value = formatSi(snapshot.rodTensionN, 2, "N"),
          valueColor = if (inCompression) LabCoral else LabAmberSoft,
          modifier = Modifier.weight(1f),
        )
      }

      // Energy breakdown + stacked KE/PE bar
      val total = snapshot.energy.totalJ
      val keFrac = if (total > 1e-12) (snapshot.energy.kineticJ / total).toFloat().coerceIn(0f, 1f) else 0f
      val peFrac = if (total > 1e-12) (1f - keFrac).coerceIn(0f, 1f) else 1f

      Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          PendulumMetricCell("K (J)", formatSi(snapshot.energy.kineticJ, 3, "J"), LabEmerald, Modifier.weight(1f))
          PendulumMetricCell("U (J)", formatSi(snapshot.energy.potentialJ, 3, "J"), LabCyan, Modifier.weight(1f))
          PendulumMetricCell("E (J)", formatSi(total, 3, "J"), LabTextPrimary, Modifier.weight(1f))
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
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = String.format(Locale.US, "α = %+.3f rad/s²", snapshot.angularAccelerationRadPerS2),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabTextMuted,
          )
          Text(
            text = String.format(Locale.US, "ΔE = %+.2e J", snapshot.energyDriftJ),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabTextMuted,
          )
        }
      }
    }
  }
}

/** Parameter sliders, gravity presets, and overlay toggles for the Simple Pendulum experiment. */
@Composable
fun SimplePendulumParameterControlsCard(
  uiState: SimplePendulumUiState,
  onLengthChange: (Double) -> Unit,
  onGravityChange: (Double) -> Unit,
  onMassChange: (Double) -> Unit,
  onInitialAngleDegChange: (Double) -> Unit,
  onSelectGravityPreset: (PendulumGravityPreset) -> Unit,
  onToggleShmGhost: (Boolean) -> Unit,
  onTogglePhaseTrail: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("pendulum_parameters_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = stringResource(R.string.pendulum_section_parameters),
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
            .testTag("pendulum_error_banner"),
        ) {
          Text(
            text = uiState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      PendulumParameterSlider(
        label = stringResource(R.string.pendulum_param_length),
        valueText = String.format(Locale.US, "%.2f m", uiState.lengthM),
        value = uiState.lengthM.toFloat(),
        range = PendulumControlRanges.MIN_LENGTH_M.toFloat()..PendulumControlRanges.MAX_LENGTH_M.toFloat(),
        onValueChange = { onLengthChange(roundTo(it.toDouble(), 0.05)) },
        testTag = "pendulum_length_slider",
      )

      PendulumParameterSlider(
        label = stringResource(R.string.pendulum_param_gravity),
        valueText = String.format(Locale.US, "%.2f m/s²", uiState.gravityMPerS2),
        value = uiState.gravityMPerS2.toFloat(),
        range = PendulumControlRanges.MIN_GRAVITY_M_PER_S2.toFloat()..PendulumControlRanges.MAX_GRAVITY_M_PER_S2.toFloat(),
        onValueChange = { onGravityChange(roundTo(it.toDouble(), 0.01)) },
        testTag = "pendulum_gravity_slider",
      )

      // Gravity presets (Earth / Moon / Jupiter)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val activePreset = uiState.activeGravityPreset
        for (preset in PendulumGravityPreset.entries) {
          val labelRes = when (preset) {
            PendulumGravityPreset.EARTH -> R.string.pendulum_preset_earth
            PendulumGravityPreset.MOON -> R.string.pendulum_preset_moon
            PendulumGravityPreset.JUPITER -> R.string.pendulum_preset_jupiter
          }
          PendulumChipButton(
            label = stringResource(labelRes),
            selected = activePreset == preset,
            onClick = { onSelectGravityPreset(preset) },
            testTag = preset.testTag,
            modifier = Modifier.weight(1f),
          )
        }
      }

      PendulumParameterSlider(
        label = stringResource(R.string.pendulum_param_mass),
        valueText = String.format(Locale.US, "%.2f kg", uiState.massKg),
        value = uiState.massKg.toFloat(),
        range = PendulumControlRanges.MIN_MASS_KG.toFloat()..PendulumControlRanges.MAX_MASS_KG.toFloat(),
        onValueChange = { onMassChange(roundTo(it.toDouble(), 0.1)) },
        testTag = "pendulum_mass_slider",
      )

      Text(
        text = stringResource(R.string.pendulum_mass_independence_note),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
        color = LabTextMuted,
      )

      PendulumParameterSlider(
        label = stringResource(R.string.pendulum_param_angle),
        valueText = String.format(Locale.US, "%+.0f°", uiState.initialAngleDeg),
        value = uiState.initialAngleDeg.toFloat(),
        range = PendulumControlRanges.MIN_ANGLE_DEG.toFloat()..PendulumControlRanges.MAX_ANGLE_DEG.toFloat(),
        onValueChange = { onInitialAngleDegChange(roundTo(it.toDouble(), 1.0)) },
        testTag = "pendulum_angle_slider",
      )

      // Overlay toggles
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PendulumChipButton(
          label = stringResource(R.string.pendulum_toggle_shm_ghost),
          selected = uiState.showShmGhost,
          onClick = { onToggleShmGhost(!uiState.showShmGhost) },
          testTag = "pendulum_toggle_shm_ghost",
          modifier = Modifier.weight(1f),
        )
        PendulumChipButton(
          label = stringResource(R.string.pendulum_toggle_phase_trail),
          selected = uiState.showPhaseTrail,
          onClick = { onTogglePhaseTrail(!uiState.showPhaseTrail) },
          testTag = "pendulum_toggle_phase_trail",
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

/** Collapsible reference card listing governing equations, elliptic period, and model assumptions. */
@Composable
fun SimplePendulumEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("pendulum_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("pendulum_equations_toggle"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.pendulum_section_equations),
            style = MaterialTheme.typography.titleSmall,
            color = LabTextPrimary,
          )
          Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = stringResource(
              if (expanded) R.string.cd_pendulum_equations_collapse else R.string.cd_pendulum_equations_expand,
            ),
            tint = LabCyan,
            modifier = Modifier.size(22.dp),
          )
        }
      }

      if (expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          EquationRow(stringResource(R.string.pendulum_eq_nonlinear_label), "d²θ/dt² = −(g / L) sin(θ)")
          EquationRow(stringResource(R.string.pendulum_eq_shm_label), "d²θ/dt² ≈ −(g / L) θ   •   T₀ = 2π √(L / g)")
          EquationRow(
            stringResource(R.string.pendulum_eq_period_label),
            "T = 4 √(L / g) ∫₀^{π/2} dφ / √(1 − k² sin²φ),  k = sin(|θ₀| / 2)",
          )
          EquationRow(
            stringResource(R.string.pendulum_eq_energy_label),
            "K = ½ m (Lω)²,  U = m g L (1 − cos θ),  E = K + U",
          )
          EquationRow(
            stringResource(R.string.pendulum_eq_tension_label),
            "T_rod = m (g cos θ + Lω²)",
          )
          Text(
            text = stringResource(R.string.pendulum_assumptions_body),
            style = MaterialTheme.typography.bodySmall,
            color = LabTextSecondary,
          )
        }
      }
    }
  }
}

@Composable
private fun EquationRow(
  label: String,
  formula: String,
) {
  Surface(
    shape = RoundedCornerShape(9.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.7f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = LabTextMuted,
      )
      Text(
        text = formula,
        style = MonoReadoutStyle.copy(fontSize = 11.sp),
        color = LabCyan,
      )
    }
  }
}

@Composable
private fun PendulumMetricCell(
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
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = value,
        style = MonoReadoutStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
        color = valueColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun PendulumChipButton(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) LabCyanContainer else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = modifier
      .heightIn(min = 48.dp)
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall.copy(
          fontSize = 11.sp,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) LabCyan else LabTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun PendulumParameterSlider(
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

private fun formatSi(value: Double, decimals: Int, unit: String): String {
  if (!value.isFinite()) return "—"
  return String.format(Locale.US, "%.${decimals}f %s", value, unit)
}

private fun roundTo(value: Double, step: Double): Double =
  round(value / step) * step
