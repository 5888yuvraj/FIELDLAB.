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
import com.example.physics.waves.PhysicalPendulumSnapshot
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

/** Displays live rigid-body SI telemetry: kinematics, torque, angular momentum, `L_eq`, and energy. */
@Composable
fun PhysicalPendulumMeasurementsCard(
  snapshot: PhysicalPendulumSnapshot,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("physical_pendulum_measurements_card"),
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
        PhysicalMetricCell(
          label = stringResource(R.string.pendulum_metric_time),
          value = formatSi(snapshot.timeSeconds, 2, "s"),
          valueColor = LabTextPrimary,
          modifier = Modifier.weight(1f),
        )
        PhysicalMetricCell(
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
        PhysicalMetricCell(
          label = stringResource(R.string.pendulum_metric_omega),
          value = formatSi(snapshot.angularVelocityRadPerS, 3, "rad/s"),
          valueColor = LabEmerald,
          modifier = Modifier.weight(1f),
        )
        PhysicalMetricCell(
          label = stringResource(R.string.physical_metric_torque),
          value = formatSi(snapshot.gravitationalTorqueNm, 3, "N·m"),
          valueColor = LabCoral,
          modifier = Modifier.weight(1f),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PhysicalMetricCell(
          label = stringResource(R.string.physical_metric_ang_momentum),
          value = formatSi(snapshot.angularMomentumKgM2PerS, 3, "kg·m²/s"),
          valueColor = LabAmberSoft,
          modifier = Modifier.weight(1f),
        )
        PhysicalMetricCell(
          label = stringResource(R.string.physical_metric_leq),
          value = formatSi(snapshot.equivalentLengthM, 3, "m"),
          valueColor = LabViolet,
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
          PhysicalMetricCell("K (½Iω²)", formatSi(snapshot.energy.kineticJ, 3, "J"), LabEmerald, Modifier.weight(1f))
          PhysicalMetricCell("U (mgd)", formatSi(snapshot.energy.potentialJ, 3, "J"), LabCyan, Modifier.weight(1f))
          PhysicalMetricCell("E (J)", formatSi(total, 3, "J"), LabTextPrimary, Modifier.weight(1f))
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
            text = String.format(Locale.US, "α = %+.3f rad/s² • I_cm = %.3f", snapshot.angularAccelerationRadPerS2, snapshot.centroidalInertiaKgM2),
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

/** Educational mass-distribution presets, parameter sliders, gravity presets, and overlay toggles. */
@Composable
fun PhysicalPendulumParameterControlsCard(
  uiState: PhysicalPendulumUiState,
  onSelectBodyPreset: (PhysicalPendulumPreset) -> Unit,
  onMassChange: (Double) -> Unit,
  onComDistanceChange: (Double) -> Unit,
  onMomentOfInertiaChange: (Double) -> Unit,
  onSelectGravityPreset: (PendulumGravityPreset) -> Unit,
  onInitialAngleDegChange: (Double) -> Unit,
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
      .testTag("physical_pendulum_parameters_card"),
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
            .testTag("physical_pendulum_error_banner"),
        ) {
          Text(
            text = uiState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      // Mass-distribution presets (2x2 balanced grid)
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = stringResource(R.string.physical_presets_title),
          style = MaterialTheme.typography.bodySmall,
          color = LabTextSecondary,
        )
        val activePreset = uiState.activeBodyPreset
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          PhysicalChipButton(
            label = stringResource(R.string.physical_preset_rod),
            selected = activePreset == PhysicalPendulumPreset.UNIFORM_ROD,
            onClick = { onSelectBodyPreset(PhysicalPendulumPreset.UNIFORM_ROD) },
            testTag = PhysicalPendulumPreset.UNIFORM_ROD.testTag,
            modifier = Modifier.weight(1f),
          )
          PhysicalChipButton(
            label = stringResource(R.string.physical_preset_disk),
            selected = activePreset == PhysicalPendulumPreset.SOLID_DISK,
            onClick = { onSelectBodyPreset(PhysicalPendulumPreset.SOLID_DISK) },
            testTag = PhysicalPendulumPreset.SOLID_DISK.testTag,
            modifier = Modifier.weight(1f),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          PhysicalChipButton(
            label = stringResource(R.string.physical_preset_ring),
            selected = activePreset == PhysicalPendulumPreset.THIN_RING,
            onClick = { onSelectBodyPreset(PhysicalPendulumPreset.THIN_RING) },
            testTag = PhysicalPendulumPreset.THIN_RING.testTag,
            modifier = Modifier.weight(1f),
          )
          PhysicalChipButton(
            label = stringResource(R.string.physical_preset_point),
            selected = activePreset == PhysicalPendulumPreset.POINT_MASS,
            onClick = { onSelectBodyPreset(PhysicalPendulumPreset.POINT_MASS) },
            testTag = PhysicalPendulumPreset.POINT_MASS.testTag,
            modifier = Modifier.weight(1f),
          )
        }
      }

      PhysicalParameterSlider(
        label = stringResource(R.string.physical_param_mass),
        valueText = String.format(Locale.US, "%.2f kg", uiState.massKg),
        value = uiState.massKg.toFloat(),
        range = PhysicalPendulumControlRanges.MIN_MASS_KG.toFloat()..PhysicalPendulumControlRanges.MAX_MASS_KG.toFloat(),
        onValueChange = { onMassChange(roundTo(it.toDouble(), 0.1)) },
        testTag = "physical_mass_slider",
      )

      PhysicalParameterSlider(
        label = stringResource(R.string.physical_param_com_distance),
        valueText = String.format(Locale.US, "%.2f m", uiState.comDistanceM),
        value = uiState.comDistanceM.toFloat(),
        range = PhysicalPendulumControlRanges.MIN_COM_DISTANCE_M.toFloat()..PhysicalPendulumControlRanges.MAX_COM_DISTANCE_M.toFloat(),
        onValueChange = { onComDistanceChange(roundTo(it.toDouble(), 0.05)) },
        testTag = "physical_distance_slider",
      )

      val minI = uiState.minInertiaKgM2
      val maxI = uiState.maxInertiaKgM2
      PhysicalParameterSlider(
        label = stringResource(R.string.physical_param_inertia),
        valueText = String.format(Locale.US, "%.3f kg·m²", uiState.momentOfInertiaKgM2),
        value = uiState.momentOfInertiaKgM2.toFloat(),
        range = minI.toFloat()..maxI.toFloat(),
        onValueChange = { onMomentOfInertiaChange(roundTo(it.toDouble(), 0.01)) },
        testTag = "physical_inertia_slider",
      )

      Text(
        text = stringResource(R.string.physical_parallel_axis_note, minI),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
        color = LabTextMuted,
      )

      // Gravity presets (Earth / Moon / Jupiter)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val activeGravity = uiState.activeGravityPreset
        for (preset in PendulumGravityPreset.entries) {
          val labelRes = when (preset) {
            PendulumGravityPreset.EARTH -> R.string.pendulum_preset_earth
            PendulumGravityPreset.MOON -> R.string.pendulum_preset_moon
            PendulumGravityPreset.JUPITER -> R.string.pendulum_preset_jupiter
          }
          PhysicalChipButton(
            label = stringResource(labelRes),
            selected = activeGravity == preset,
            onClick = { onSelectGravityPreset(preset) },
            testTag = "physical_${preset.testTag}",
            modifier = Modifier.weight(1f),
          )
        }
      }

      PhysicalParameterSlider(
        label = stringResource(R.string.pendulum_param_angle),
        valueText = String.format(Locale.US, "%+.0f°", uiState.initialAngleDeg),
        value = uiState.initialAngleDeg.toFloat(),
        range = PhysicalPendulumControlRanges.MIN_ANGLE_DEG.toFloat()..PhysicalPendulumControlRanges.MAX_ANGLE_DEG.toFloat(),
        onValueChange = { onInitialAngleDegChange(roundTo(it.toDouble(), 1.0)) },
        testTag = "physical_angle_slider",
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PhysicalChipButton(
          label = stringResource(R.string.pendulum_toggle_shm_ghost),
          selected = uiState.showShmGhost,
          onClick = { onToggleShmGhost(!uiState.showShmGhost) },
          testTag = "physical_toggle_shm_ghost",
          modifier = Modifier.weight(1f),
        )
        PhysicalChipButton(
          label = stringResource(R.string.pendulum_toggle_phase_trail),
          selected = uiState.showPhaseTrail,
          onClick = { onTogglePhaseTrail(!uiState.showPhaseTrail) },
          testTag = "physical_toggle_phase_trail",
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

/** Collapsible reference card listing equations, assumptions, and physical interpretation. */
@Composable
fun PhysicalPendulumEquationsCard(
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
      .testTag("physical_pendulum_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("physical_pendulum_equations_toggle"),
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
              if (expanded) R.string.cd_physical_equations_collapse else R.string.cd_physical_equations_expand,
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
          PhysicalEquationRow(stringResource(R.string.physical_eq_eom_label), "d²θ/dt² = −(m g d / I) sin(θ)")
          PhysicalEquationRow(stringResource(R.string.physical_eq_shm_label), "ω₀ = √(m g d / I)   •   T₀ = 2π √(I / (m g d))")
          PhysicalEquationRow(stringResource(R.string.physical_eq_leq_label), "L_eq = I / (m d)   •   I = I_cm + m d² ≥ m d²")
          PhysicalEquationRow(
            stringResource(R.string.physical_eq_period_label),
            "T(θ₀) = 4 √(I / (m g d)) K(sin(|θ₀| / 2))",
          )
          PhysicalEquationRow(
            stringResource(R.string.physical_eq_dynamics_label),
            "τ = −m g d sin(θ),  L_ang = I ω,  K = ½Iω²,  U = mgd(1 − cos θ)",
          )
          Text(
            text = stringResource(R.string.physical_assumptions_body),
            style = MaterialTheme.typography.bodySmall,
            color = LabTextSecondary,
          )
        }
      }
    }
  }
}

@Composable
private fun PhysicalEquationRow(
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
private fun PhysicalMetricCell(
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
private fun PhysicalChipButton(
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
private fun PhysicalParameterSlider(
  label: String,
  valueText: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  testTag: String,
) {
  val safeMax = if (range.endInclusive > range.start) range.endInclusive else range.start + 0.01f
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
      value = value.coerceIn(range.start, safeMax),
      onValueChange = onValueChange,
      valueRange = range.start..safeMax,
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
