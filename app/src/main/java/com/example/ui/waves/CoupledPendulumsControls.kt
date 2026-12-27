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
import com.example.physics.waves.CoupledPendulumsSnapshot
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

/** Displays live `θ₁, θ₂, ω₁, ω₂`, small-angle horizontal offset, energy distribution, and drift. */
@Composable
fun CoupledPendulumsMeasurementsCard(
  snapshot: CoupledPendulumsSnapshot,
  modifier: Modifier = Modifier,
) {
  val e = snapshot.energy
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w17_measurements_card"),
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
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = String.format(Locale.US, "t = %.2f s", snapshot.timeSeconds),
          style = MonoReadoutStyle.copy(fontSize = 11.sp),
          color = LabTextSecondary,
        )
      }

      if (snapshot.exceedsSmallAngleAdvisory) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabAmberSoft.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, LabAmberSoft.copy(alpha = 0.55f)),
          modifier = Modifier.fillMaxWidth().testTag("w17_small_angle_advisory"),
        ) {
          Text(
            text = stringResource(R.string.w17_small_angle_warning),
            style = MaterialTheme.typography.labelSmall,
            color = LabAmberSoft,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
          )
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W17MetricTile("θ₁", String.format(Locale.US, "%+.2f°", snapshot.theta1Rad * 180.0 / PI), LabCyan, Modifier.weight(1f))
        W17MetricTile("θ₂", String.format(Locale.US, "%+.2f°", snapshot.theta2Rad * 180.0 / PI), LabCoral, Modifier.weight(1f))
        W17MetricTile("ω₁", String.format(Locale.US, "%+.2f r/s", snapshot.omega1RadPerS), LabCyan, Modifier.weight(1f))
        W17MetricTile("ω₂", String.format(Locale.US, "%+.2f r/s", snapshot.omega2RadPerS), LabCoral, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W17MetricTile("x₁ ≈ L₁θ₁", String.format(Locale.US, "%+.3f m", snapshot.approxX1M), LabTextSecondary, Modifier.weight(1f))
        W17MetricTile("x₂ ≈ L₂θ₂", String.format(Locale.US, "%+.3f m", snapshot.approxX2M), LabTextSecondary, Modifier.weight(1f))
        W17MetricTile("Δx spring", String.format(Locale.US, "%+.3f m", snapshot.springExtensionM), LabAmberSoft, Modifier.weight(1f))
      }

      // Live energy-exchange stacked bar: Pendulum 1 | Coupling Spring | Pendulum 2
      val totalSafe = e.totalEnergyJ.coerceAtLeast(1e-9)
      val f1 = (e.pendulum1LocalEnergyJ / totalSafe).toFloat().coerceIn(0f, 1f)
      val fs = (e.springPotentialJ / totalSafe).toFloat().coerceIn(0f, 1f)
      val f2 = (e.pendulum2LocalEnergyJ / totalSafe).toFloat().coerceIn(0f, 1f)
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(
            text = String.format(Locale.US, "P1: %.3f J", e.pendulum1LocalEnergyJ),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabCyan,
          )
          Text(
            text = String.format(Locale.US, "PEₛ: %.3f J", e.springPotentialJ),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabAmberSoft,
          )
          Text(
            text = String.format(Locale.US, "P2: %.3f J", e.pendulum2LocalEnergyJ),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabCoral,
          )
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(LabSurfaceElevated),
        ) {
          if (f1 > 0.002f) Box(modifier = Modifier.weight(f1).height(8.dp).background(LabCyan))
          if (fs > 0.002f) Box(modifier = Modifier.weight(fs).height(8.dp).background(LabAmberSoft))
          if (f2 > 0.002f) Box(modifier = Modifier.weight(f2).height(8.dp).background(LabCoral))
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W17MetricTile("KE", String.format(Locale.US, "%.4f J", e.totalKineticJ), LabEmerald, Modifier.weight(1f))
        W17MetricTile("PEg", String.format(Locale.US, "%.4f J", e.totalGravityPotentialJ), LabViolet, Modifier.weight(1f))
        W17MetricTile("E total", String.format(Locale.US, "%.4f J", e.totalEnergyJ), LabTextPrimary, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = String.format(Locale.US, "Drift ΔE = %+.2e J", snapshot.energyDriftJ),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
        Text(
          text = String.format(Locale.US, "‖θ − θ_exact‖ = %.2e rad", snapshot.angleErrorRad),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }
    }
  }
}

/** One-tap presets, parameter sliders (`m₁, m₂, L₁, L₂, k, g, θ₁₀, θ₂₀, ω₁₀, ω₂₀`), and overlay toggle. */
@Composable
fun CoupledPendulumsParameterControlsCard(
  uiState: CoupledPendulumsUiState,
  onSelectPreset: (CoupledPendulumsPreset) -> Unit,
  onMass1Change: (Double) -> Unit,
  onMass2Change: (Double) -> Unit,
  onLength1Change: (Double) -> Unit,
  onLength2Change: (Double) -> Unit,
  onCouplingChange: (Double) -> Unit,
  onGravityChange: (Double) -> Unit,
  onTheta1DegChange: (Double) -> Unit,
  onTheta2DegChange: (Double) -> Unit,
  onOmega1Change: (Double) -> Unit,
  onOmega2Change: (Double) -> Unit,
  onToggleModeOverlay: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = CoupledPendulumsControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w17_parameters_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.pendulum_section_parameters),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Surface(
          onClick = { onToggleModeOverlay(!uiState.showModeOverlay) },
          shape = RoundedCornerShape(999.dp),
          color = if (uiState.showModeOverlay) LabCyanContainer else LabSurfaceElevated,
          border = BorderStroke(1.dp, if (uiState.showModeOverlay) LabCyan else LabBorderSubtle),
          modifier = Modifier.heightIn(min = 48.dp).testTag("w17_mode_overlay_toggle"),
        ) {
          Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = stringResource(R.string.w17_toggle_mode_overlay),
              style = MaterialTheme.typography.labelSmall,
              color = if (uiState.showModeOverlay) LabCyan else LabTextSecondary,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W17PresetChip(stringResource(R.string.w17_preset_symmetric), CoupledPendulumsPreset.SYMMETRIC.testTag, { onSelectPreset(CoupledPendulumsPreset.SYMMETRIC) }, Modifier.weight(1f))
          W17PresetChip(stringResource(R.string.w17_preset_asymmetric), CoupledPendulumsPreset.ASYMMETRIC.testTag, { onSelectPreset(CoupledPendulumsPreset.ASYMMETRIC) }, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W17PresetChip(stringResource(R.string.w17_preset_in_phase), CoupledPendulumsPreset.IN_PHASE.testTag, { onSelectPreset(CoupledPendulumsPreset.IN_PHASE) }, Modifier.weight(1f))
          W17PresetChip(stringResource(R.string.w17_preset_out_of_phase), CoupledPendulumsPreset.OUT_OF_PHASE.testTag, { onSelectPreset(CoupledPendulumsPreset.OUT_OF_PHASE) }, Modifier.weight(1f))
        }
      }

      uiState.errorMessage?.let { msg ->
        Text(text = msg, style = MaterialTheme.typography.bodySmall, color = LabDanger)
      }

      W17ParameterSlider("m₁ (kg)", uiState.mass1Kg, r.MIN_MASS_KG, r.MAX_MASS_KG, 0.1, LabCyan, "w17_slider_m1", onMass1Change)
      W17ParameterSlider("m₂ (kg)", uiState.mass2Kg, r.MIN_MASS_KG, r.MAX_MASS_KG, 0.1, LabCoral, "w17_slider_m2", onMass2Change)
      W17ParameterSlider("L₁ (m)", uiState.length1M, r.MIN_LENGTH_M, r.MAX_LENGTH_M, 0.05, LabCyan, "w17_slider_l1", onLength1Change)
      W17ParameterSlider("L₂ (m)", uiState.length2M, r.MIN_LENGTH_M, r.MAX_LENGTH_M, 0.05, LabCoral, "w17_slider_l2", onLength2Change)
      W17ParameterSlider("k coupling (N/m)", uiState.couplingSpringNPerM, r.MIN_SPRING_N_PER_M, r.MAX_SPRING_N_PER_M, 0.5, LabAmberSoft, "w17_slider_k", onCouplingChange)
      W17ParameterSlider("g (m/s²)", uiState.gravityMPerS2, r.MIN_GRAVITY_M_PER_S2, r.MAX_GRAVITY_M_PER_S2, 0.1, LabEmerald, "w17_slider_g", onGravityChange)
      W17ParameterSlider("θ₁₀ (°)", uiState.initialTheta1Deg, r.MIN_ANGLE_DEG, r.MAX_ANGLE_DEG, 1.0, LabCyan, "w17_slider_theta1", onTheta1DegChange)
      W17ParameterSlider("θ₂₀ (°)", uiState.initialTheta2Deg, r.MIN_ANGLE_DEG, r.MAX_ANGLE_DEG, 1.0, LabCoral, "w17_slider_theta2", onTheta2DegChange)
      W17ParameterSlider("ω₁₀ (rad/s)", uiState.initialOmega1RadPerS, r.MIN_OMEGA_RAD_PER_S, r.MAX_OMEGA_RAD_PER_S, 0.1, LabCyan, "w17_slider_omega1", onOmega1Change)
      W17ParameterSlider("ω₂₀ (rad/s)", uiState.initialOmega2RadPerS, r.MIN_OMEGA_RAD_PER_S, r.MAX_OMEGA_RAD_PER_S, 0.1, LabCoral, "w17_slider_omega2", onOmega2Change)
    }
  }
}

/** Collapsible learning panel covering physical setup, small-angle equations, matrices, and assumptions. */
@Composable
fun CoupledPendulumsEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w17_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) {
        stringResource(R.string.cd_w17_equations_collapse)
      } else {
        stringResource(R.string.cd_w17_equations_expand)
      }
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w17_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w17_section_equations),
            style = MaterialTheme.typography.titleSmall,
            color = LabTextPrimary,
            fontWeight = FontWeight.SemiBold,
          )
          Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = LabTextSecondary,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      if (expanded) {
        Column(
          modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          W17EquationRow(
            stringResource(R.string.w17_eq_eom_label),
            "m₁L₁²θ₁'' + m₁gL₁θ₁ + kL₁(L₁θ₁ − L₂θ₂) = 0\nm₂L₂²θ₂'' + m₂gL₂θ₂ + kL₂(L₂θ₂ − L₁θ₁) = 0",
          )
          W17EquationRow(
            stringResource(R.string.w17_eq_matrices_label),
            "M = diag(m₁L₁², m₂L₂²)\nK = [[m₁gL₁ + kL₁², −kL₁L₂], [−kL₁L₂, m₂gL₂ + kL₂²]]\nK φ = ω² M φ",
          )
          W17EquationRow(
            stringResource(R.string.w17_eq_symmetric_label),
            "ω₁ = √(g / L)  (in phase, spring unstretched)\nω₂ = √(g / L + 2k / m)  (out of phase)",
          )
          W17EquationRow(
            stringResource(R.string.w17_eq_energy_label),
            "KE = ½m₁L₁²ω₁² + ½m₂L₂²ω₂²\nPEg = ½m₁gL₁θ₁² + ½m₂gL₂θ₂²\nPEₛ = ½k(L₂θ₂ − L₁θ₁)²",
          )
          Text(
            text = stringResource(R.string.w17_assumptions_body),
            style = MaterialTheme.typography.bodySmall,
            color = LabTextSecondary,
            lineHeight = 18.sp,
          )
        }
      }
    }
  }
}

@Composable
private fun W17PresetChip(
  label: String,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W17MetricTile(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = LabTextMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = value,
        style = MonoReadoutStyle.copy(fontSize = 11.sp),
        color = accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W17ParameterSlider(
  label: String,
  value: Double,
  minValue: Double,
  maxValue: Double,
  step: Double,
  accent: Color,
  testTag: String,
  onChange: (Double) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
      Text(
        text = if (step >= 1.0) String.format(Locale.US, "%.0f", value) else String.format(Locale.US, "%.2f", value),
        style = MonoReadoutStyle.copy(fontSize = 11.sp),
        color = accent,
      )
    }
    Slider(
      value = value.toFloat().coerceIn(minValue.toFloat(), maxValue.toFloat()),
      onValueChange = { raw ->
        val snapped = (round(raw.toDouble() / step) * step).coerceIn(minValue, maxValue)
        onChange(snapped)
      },
      valueRange = minValue.toFloat()..maxValue.toFloat(),
      colors = SliderDefaults.colors(
        thumbColor = accent,
        activeTrackColor = accent,
        inactiveTrackColor = LabSurfaceElevated,
      ),
      modifier = Modifier.fillMaxWidth().testTag(testTag),
    )
  }
}

@Composable
private fun W17EquationRow(label: String, formula: String) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(
        text = formula,
        style = MonoReadoutStyle.copy(fontSize = 11.sp, lineHeight = 16.sp),
        color = LabTextPrimary,
      )
    }
  }
}
