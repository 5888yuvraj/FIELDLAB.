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
import com.example.physics.waves.TorsionalPendulumSnapshot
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

/** Displays live SI telemetry for torsional oscillation: frequency, period, kinematics, torque, energy, and extrema. */
@Composable
fun TorsionalPendulumMeasurementsCard(
  snapshot: TorsionalPendulumSnapshot,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("torsional_measurements_card"),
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
          text = stringResource(R.string.torsional_linear_badge),
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabViolet,
        )
      }

      // Frequency & Period (strictly amplitude-independent)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        TorsionalMetricCell("ω₀ = √(κ/I)", formatSi(snapshot.naturalOmegaRadPerS, 3, "rad/s"), LabViolet, Modifier.weight(1f))
        TorsionalMetricCell("FREQ (f₀)", formatSi(snapshot.frequencyHz, 3, "Hz"), LabCyan, Modifier.weight(1f))
        TorsionalMetricCell("PERIOD (T)", formatSi(snapshot.periodSeconds, 3, "s"), LabAmberSoft, Modifier.weight(1f))
      }

      val angleDeg = snapshot.angleRad * (180.0 / PI)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        TorsionalMetricCell("TIME (t)", formatSi(snapshot.timeSeconds, 2, "s"), LabTextPrimary, Modifier.weight(1f))
        TorsionalMetricCell(
          "ANGLE (θ)",
          String.format(Locale.US, "%+.1f° (%+.2f)", angleDeg, snapshot.angleRad),
          LabCyan,
          Modifier.weight(1f),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        TorsionalMetricCell("ANG. VEL (ω)", formatSi(snapshot.angularVelocityRadPerS, 3, "rad/s"), LabEmerald, Modifier.weight(1f))
        TorsionalMetricCell("TORQUE (τ)", formatSi(snapshot.restoringTorqueNm, 3, "N·m"), LabCoral, Modifier.weight(1f))
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        TorsionalMetricCell("ANG. MOM (L)", formatSi(snapshot.angularMomentumKgM2PerS, 3, "kg·m²/s"), LabAmberSoft, Modifier.weight(1f))
        TorsionalMetricCell(
          "MAX (θ, ω)",
          String.format(Locale.US, "%.0f° • %.2f", snapshot.maxAngleRad * (180.0 / PI), snapshot.maxAngularVelocityRadPerS),
          LabTextSecondary,
          Modifier.weight(1f),
        )
      }

      // Energy breakdown + stacked KE/PE bar
      val total = snapshot.energy.totalJ
      val keFrac = if (total > 1e-12) (snapshot.energy.rotationalKineticJ / total).toFloat().coerceIn(0f, 1f) else 0f
      val peFrac = if (total > 1e-12) (1f - keFrac).coerceIn(0f, 1f) else 1f

      Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          TorsionalMetricCell("K (½Iω²)", formatSi(snapshot.energy.rotationalKineticJ, 3, "J"), LabEmerald, Modifier.weight(1f))
          TorsionalMetricCell("U (½κθ²)", formatSi(snapshot.energy.torsionalPotentialJ, 3, "J"), LabCyan, Modifier.weight(1f))
          TorsionalMetricCell("E (J)", formatSi(total, 3, "J"), LabTextPrimary, Modifier.weight(1f))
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

/** Geometry presets, parameter sliders, and overlay toggles for the Torsional Pendulum experiment. */
@Composable
fun TorsionalPendulumParameterControlsCard(
  uiState: TorsionalPendulumUiState,
  onSelectPreset: (TorsionalBodyPreset) -> Unit,
  onInertiaChange: (Double) -> Unit,
  onKappaChange: (Double) -> Unit,
  onInitialAngleDegChange: (Double) -> Unit,
  onInitialOmegaChange: (Double) -> Unit,
  onToggleTrail: (Boolean) -> Unit,
  onTogglePlots: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("torsional_parameters_card"),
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
            .testTag("torsional_error_banner"),
        ) {
          Text(
            text = uiState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      // 2x2 geometry presets
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = stringResource(R.string.torsional_presets_title),
          style = MaterialTheme.typography.bodySmall,
          color = LabTextSecondary,
        )
        val activePreset = uiState.activePreset
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          TorsionalChipButton(
            label = stringResource(R.string.torsional_preset_disk),
            selected = activePreset == TorsionalBodyPreset.SOLID_DISK,
            onClick = { onSelectPreset(TorsionalBodyPreset.SOLID_DISK) },
            testTag = TorsionalBodyPreset.SOLID_DISK.testTag,
            modifier = Modifier.weight(1f),
          )
          TorsionalChipButton(
            label = stringResource(R.string.torsional_preset_ring),
            selected = activePreset == TorsionalBodyPreset.THIN_RING,
            onClick = { onSelectPreset(TorsionalBodyPreset.THIN_RING) },
            testTag = TorsionalBodyPreset.THIN_RING.testTag,
            modifier = Modifier.weight(1f),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          TorsionalChipButton(
            label = stringResource(R.string.torsional_preset_rod),
            selected = activePreset == TorsionalBodyPreset.UNIFORM_ROD,
            onClick = { onSelectPreset(TorsionalBodyPreset.UNIFORM_ROD) },
            testTag = TorsionalBodyPreset.UNIFORM_ROD.testTag,
            modifier = Modifier.weight(1f),
          )
          TorsionalChipButton(
            label = stringResource(R.string.torsional_preset_custom),
            selected = activePreset == TorsionalBodyPreset.CUSTOM_BODY,
            onClick = { onSelectPreset(TorsionalBodyPreset.CUSTOM_BODY) },
            testTag = TorsionalBodyPreset.CUSTOM_BODY.testTag,
            modifier = Modifier.weight(1f),
          )
        }
        activePreset?.let { preset ->
          Text(
            text = preset.descriptionHint,
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabTextMuted,
          )
        }
      }

      TorsionalParameterSlider(
        label = stringResource(R.string.torsional_param_inertia),
        valueText = String.format(Locale.US, "%.3f kg·m²", uiState.momentOfInertiaKgM2),
        value = uiState.momentOfInertiaKgM2.toFloat(),
        range = TorsionalControlRanges.MIN_INERTIA_KG_M2.toFloat()..TorsionalControlRanges.MAX_INERTIA_KG_M2.toFloat(),
        onValueChange = { onInertiaChange(roundTo(it.toDouble(), 0.01)) },
        testTag = "torsional_inertia_slider",
      )

      TorsionalParameterSlider(
        label = stringResource(R.string.torsional_param_kappa),
        valueText = String.format(Locale.US, "%.2f N·m/rad", uiState.torsionalConstantNmPerRad),
        value = uiState.torsionalConstantNmPerRad.toFloat(),
        range = TorsionalControlRanges.MIN_KAPPA_NM_PER_RAD.toFloat()..TorsionalControlRanges.MAX_KAPPA_NM_PER_RAD.toFloat(),
        onValueChange = { onKappaChange(roundTo(it.toDouble(), 0.05)) },
        testTag = "torsional_kappa_slider",
      )

      TorsionalParameterSlider(
        label = stringResource(R.string.torsional_param_angle),
        valueText = String.format(Locale.US, "%+.0f°", uiState.initialAngleDeg),
        value = uiState.initialAngleDeg.toFloat(),
        range = TorsionalControlRanges.MIN_ANGLE_DEG.toFloat()..TorsionalControlRanges.MAX_ANGLE_DEG.toFloat(),
        onValueChange = { onInitialAngleDegChange(roundTo(it.toDouble(), 1.0)) },
        testTag = "torsional_angle_slider",
      )

      TorsionalParameterSlider(
        label = stringResource(R.string.torsional_param_omega0),
        valueText = String.format(Locale.US, "%+.2f rad/s", uiState.initialAngularVelocityRadPerS),
        value = uiState.initialAngularVelocityRadPerS.toFloat(),
        range = TorsionalControlRanges.MIN_OMEGA_RAD_PER_S.toFloat()..TorsionalControlRanges.MAX_OMEGA_RAD_PER_S.toFloat(),
        onValueChange = { onInitialOmegaChange(roundTo(it.toDouble(), 0.1)) },
        testTag = "torsional_omega_slider",
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        TorsionalChipButton(
          label = stringResource(R.string.torsional_toggle_trail),
          selected = uiState.showRotationTrail,
          onClick = { onToggleTrail(!uiState.showRotationTrail) },
          testTag = "torsional_toggle_trail",
          modifier = Modifier.weight(1f),
        )
        TorsionalChipButton(
          label = stringResource(R.string.torsional_toggle_plots),
          selected = uiState.showTimePlots,
          onClick = { onTogglePlots(!uiState.showTimePlots) },
          testTag = "torsional_toggle_plots",
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

/** Collapsible card explaining torsional equations, assumptions, linearity vs gravity pendulums, and applications. */
@Composable
fun TorsionalPendulumEquationsCard(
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
      .testTag("torsional_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("torsional_equations_toggle"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.torsional_section_equations),
            style = MaterialTheme.typography.titleSmall,
            color = LabTextPrimary,
          )
          Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = stringResource(
              if (expanded) R.string.cd_torsional_equations_collapse else R.string.cd_torsional_equations_expand,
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
          TorsionalEquationRow(stringResource(R.string.torsional_eq_eom_label), "I θ'' + κ θ = 0   ⇒   α = −(κ / I) θ")
          TorsionalEquationRow(stringResource(R.string.torsional_eq_freq_label), "ω₀ = √(κ / I),   T = 2π √(I / κ)")
          TorsionalEquationRow(stringResource(R.string.torsional_eq_energy_label), "K = ½ I ω²,   U = ½ κ θ²,   E = K + U")
          TorsionalEquationRow(stringResource(R.string.torsional_eq_extrema_label), "θ_max = √(2E / κ),   ω_max = √(2E / I)")
          TorsionalEquationRow(stringResource(R.string.torsional_eq_torque_label), "τ = −κ θ,   L = I ω")
          Text(
            text = stringResource(R.string.torsional_assumptions_body),
            style = MaterialTheme.typography.bodySmall,
            color = LabTextSecondary,
          )
        }
      }
    }
  }
}

@Composable
private fun TorsionalEquationRow(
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
private fun TorsionalMetricCell(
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
private fun TorsionalChipButton(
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
private fun TorsionalParameterSlider(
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
