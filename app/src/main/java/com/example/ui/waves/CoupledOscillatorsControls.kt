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
import com.example.physics.waves.CoupledOscillatorsSnapshot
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
import kotlin.math.round

/** Displays live `x₁, x₂, v₁, v₂`, individual & coupling energy distribution, and drift. */
@Composable
fun CoupledOscillatorsMeasurementsCard(
  snapshot: CoupledOscillatorsSnapshot,
  modifier: Modifier = Modifier,
) {
  val e = snapshot.energy
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w16_measurements_card"),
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
          text = String.format(Locale.US, "t = %.2f s", snapshot.timeSeconds),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        W16MetricCell("x₁ (m)", String.format(Locale.US, "%+.3f", snapshot.x1M), LabCyan, Modifier.weight(1f))
        W16MetricCell("x₂ (m)", String.format(Locale.US, "%+.3f", snapshot.x2M), LabCoral, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        W16MetricCell("v₁ (m/s)", String.format(Locale.US, "%+.3f", snapshot.v1MPerS), LabEmerald, Modifier.weight(1f))
        W16MetricCell("v₂ (m/s)", String.format(Locale.US, "%+.3f", snapshot.v2MPerS), LabEmerald, Modifier.weight(1f))
      }

      // Energy exchange bar: Oscillator 1 | Coupling spring k₂ | Oscillator 2
      val total = e.totalEnergy
      val osc1 = snapshot.oscillator1LocalEnergyJ
      val coup = e.couplingPotentialEnergy
      val osc2 = snapshot.oscillator2LocalEnergyJ
      val f1 = if (total > 1e-12) (osc1 / total).toFloat().coerceIn(0f, 1f) else 0.34f
      val fc = if (total > 1e-12) (coup / total).toFloat().coerceIn(0f, 1f) else 0.32f
      val f2 = (1f - f1 - fc).coerceIn(0f, 1f)

      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W16MetricCell("E₁ (local)", formatSi(osc1, 3, "J"), LabCyan, Modifier.weight(1f))
          W16MetricCell("PE₂ (k₂)", formatSi(coup, 3, "J"), LabViolet, Modifier.weight(1f))
          W16MetricCell("E₂ (local)", formatSi(osc2, 3, "J"), LabCoral, Modifier.weight(1f))
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(7.dp)
            .clip(RoundedCornerShape(3.5.dp))
            .background(LabSurfaceContainer),
        ) {
          if (f1 > 0.001f) Box(Modifier.weight(f1).height(7.dp).background(LabCyan))
          if (fc > 0.001f) Box(Modifier.weight(fc).height(7.dp).background(LabViolet))
          if (f2 > 0.001f) Box(Modifier.weight(f2).height(7.dp).background(LabCoral))
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W16MetricCell("TOTAL KE", formatSi(e.kineticEnergy, 3, "J"), LabEmerald, Modifier.weight(1f))
        W16MetricCell("TOTAL PE", formatSi(e.potentialEnergy, 3, "J"), LabAmberSoft, Modifier.weight(1f))
        W16MetricCell("TOTAL E", formatSi(total, 3, "J"), LabTextPrimary, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = String.format(Locale.US, "ΔE = %+.2e J", snapshot.energyDriftJ),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
        Text(
          text = String.format(Locale.US, "‖x−x_ex‖ = %.1e m", snapshot.positionErrorM),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }
    }
  }
}

/** One-tap presets, parameter sliders (`m₁, m₂, k₁, k₂, k₃, x₁, x₂, v₁, v₂`), and overlay toggle. */
@Composable
fun CoupledOscillatorsParameterControlsCard(
  uiState: CoupledOscillatorsUiState,
  onSelectPreset: (CoupledOscillatorsPreset) -> Unit,
  onMass1Change: (Double) -> Unit,
  onMass2Change: (Double) -> Unit,
  onSpring1Change: (Double) -> Unit,
  onSpring2Change: (Double) -> Unit,
  onSpring3Change: (Double) -> Unit,
  onX1Change: (Double) -> Unit,
  onX2Change: (Double) -> Unit,
  onV1Change: (Double) -> Unit,
  onV2Change: (Double) -> Unit,
  onToggleModeOverlay: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w16_parameters_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(9.dp),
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
          modifier = Modifier.fillMaxWidth().testTag("w16_error_banner"),
        ) {
          Text(
            text = uiState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      // 2x2 educational presets
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        W16ChipButton(stringResource(R.string.w16_preset_equal), false, { onSelectPreset(CoupledOscillatorsPreset.EQUAL_SYMMETRIC) }, CoupledOscillatorsPreset.EQUAL_SYMMETRIC.testTag, Modifier.weight(1f))
        W16ChipButton(stringResource(R.string.w16_preset_asymmetric), false, { onSelectPreset(CoupledOscillatorsPreset.ASYMMETRIC) }, CoupledOscillatorsPreset.ASYMMETRIC.testTag, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        W16ChipButton(
          label = stringResource(R.string.w16_preset_mode1),
          selected = uiState.snapshot.eigenSolution.excitation == com.example.physics.waves.CoupledModeExcitation.PURE_MODE_1,
          onClick = { onSelectPreset(CoupledOscillatorsPreset.PURE_MODE_1) },
          testTag = CoupledOscillatorsPreset.PURE_MODE_1.testTag,
          modifier = Modifier.weight(1f),
        )
        W16ChipButton(
          label = stringResource(R.string.w16_preset_mode2),
          selected = uiState.snapshot.eigenSolution.excitation == com.example.physics.waves.CoupledModeExcitation.PURE_MODE_2,
          onClick = { onSelectPreset(CoupledOscillatorsPreset.PURE_MODE_2) },
          testTag = CoupledOscillatorsPreset.PURE_MODE_2.testTag,
          modifier = Modifier.weight(1f),
        )
      }

      W16ChipButton(
        label = stringResource(R.string.w16_toggle_mode_overlay),
        selected = uiState.showModeOverlay,
        onClick = { onToggleModeOverlay(!uiState.showModeOverlay) },
        testTag = "w16_toggle_mode_overlay",
        modifier = Modifier.fillMaxWidth(),
      )

      W16Slider("Mass m₁", String.format(Locale.US, "%.2f kg", uiState.mass1Kg), uiState.mass1Kg.toFloat(),
        CoupledControlRanges.MIN_MASS_KG.toFloat()..CoupledControlRanges.MAX_MASS_KG.toFloat(), LabCyan, "w16_m1_slider") { onMass1Change(roundTo(it.toDouble(), 0.1)) }
      W16Slider("Mass m₂", String.format(Locale.US, "%.2f kg", uiState.mass2Kg), uiState.mass2Kg.toFloat(),
        CoupledControlRanges.MIN_MASS_KG.toFloat()..CoupledControlRanges.MAX_MASS_KG.toFloat(), LabCoral, "w16_m2_slider") { onMass2Change(roundTo(it.toDouble(), 0.1)) }
      W16Slider("Wall Spring k₁", String.format(Locale.US, "%.1f N/m", uiState.spring1NPerM), uiState.spring1NPerM.toFloat(),
        CoupledControlRanges.MIN_SPRING_N_PER_M.toFloat()..CoupledControlRanges.MAX_SPRING_N_PER_M.toFloat(), LabCyan, "w16_k1_slider") { onSpring1Change(roundTo(it.toDouble(), 1.0)) }
      W16Slider("Coupling Spring k₂", String.format(Locale.US, "%.1f N/m", uiState.spring2NPerM), uiState.spring2NPerM.toFloat(),
        CoupledControlRanges.MIN_COUPLING_N_PER_M.toFloat()..CoupledControlRanges.MAX_COUPLING_N_PER_M.toFloat(), LabViolet, "w16_k2_slider") { onSpring2Change(roundTo(it.toDouble(), 0.5)) }
      W16Slider("Wall Spring k₃", String.format(Locale.US, "%.1f N/m", uiState.spring3NPerM), uiState.spring3NPerM.toFloat(),
        CoupledControlRanges.MIN_SPRING_N_PER_M.toFloat()..CoupledControlRanges.MAX_SPRING_N_PER_M.toFloat(), LabCoral, "w16_k3_slider") { onSpring3Change(roundTo(it.toDouble(), 1.0)) }
      W16Slider("Initial x₁", String.format(Locale.US, "%+.2f m", uiState.initialX1M), uiState.initialX1M.toFloat(),
        CoupledControlRanges.MIN_DISPLACEMENT_M.toFloat()..CoupledControlRanges.MAX_DISPLACEMENT_M.toFloat(), LabCyan, "w16_x1_slider") { onX1Change(roundTo(it.toDouble(), 0.05)) }
      W16Slider("Initial x₂", String.format(Locale.US, "%+.2f m", uiState.initialX2M), uiState.initialX2M.toFloat(),
        CoupledControlRanges.MIN_DISPLACEMENT_M.toFloat()..CoupledControlRanges.MAX_DISPLACEMENT_M.toFloat(), LabCoral, "w16_x2_slider") { onX2Change(roundTo(it.toDouble(), 0.05)) }
      W16Slider("Initial v₁", String.format(Locale.US, "%+.2f m/s", uiState.initialV1MPerS), uiState.initialV1MPerS.toFloat(),
        CoupledControlRanges.MIN_VELOCITY_M_PER_S.toFloat()..CoupledControlRanges.MAX_VELOCITY_M_PER_S.toFloat(), LabEmerald, "w16_v1_slider") { onV1Change(roundTo(it.toDouble(), 0.1)) }
      W16Slider("Initial v₂", String.format(Locale.US, "%+.2f m/s", uiState.initialV2MPerS), uiState.initialV2MPerS.toFloat(),
        CoupledControlRanges.MIN_VELOCITY_M_PER_S.toFloat()..CoupledControlRanges.MAX_VELOCITY_M_PER_S.toFloat(), LabEmerald, "w16_v2_slider") { onV2Change(roundTo(it.toDouble(), 0.1)) }
    }
  }
}

/** Expandable equations, assumptions, and physical interpretation card for coupled oscillators. */
@Composable
fun CoupledOscillatorsEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w16_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("w16_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w16_section_equations),
            style = MaterialTheme.typography.titleSmall,
            color = LabTextPrimary,
          )
          Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = stringResource(
              if (expanded) R.string.cd_w16_equations_collapse else R.string.cd_w16_equations_expand,
            ),
            tint = LabCyan,
            modifier = Modifier.size(22.dp),
          )
        }
      }

      if (expanded) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          W16EquationRow(stringResource(R.string.w16_eq_eom_label), "m₁x₁'' = −(k₁+k₂)x₁ + k₂x₂\nm₂x₂'' = k₂x₁ − (k₂+k₃)x₂")
          W16EquationRow(stringResource(R.string.w16_eq_eigen_label), "K φ = ω² M φ   •   φᵢᵀ M φⱼ = δᵢⱼ")
          W16EquationRow(stringResource(R.string.w16_eq_equal_label), "Equal system: ω₁ = √(k₁/m),  ω₂ = √((k₁+2k₂)/m)")
          W16EquationRow(stringResource(R.string.w16_eq_super_label), "x(t) = A₁ φ₁ cos(ω₁t + φ₀₁) + A₂ φ₂ cos(ω₂t + φ₀₂)")
          Text(
            text = stringResource(R.string.w16_assumptions_body),
            style = MaterialTheme.typography.bodySmall,
            color = LabTextSecondary,
          )
        }
      }
    }
  }
}

@Composable
private fun W16EquationRow(label: String, formula: String) {
  Surface(
    shape = RoundedCornerShape(9.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.7f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(formula, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = LabCyan)
    }
  }
}

@Composable
private fun W16MetricCell(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(9.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.7f)),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(label, style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(value, style = MonoReadoutStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold), color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W16ChipButton(label: String, selected: Boolean, onClick: () -> Unit, testTag: String, modifier: Modifier = Modifier) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) LabCyanContainer else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
        color = if (selected) LabCyan else LabTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W16Slider(
  label: String,
  valueText: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  accentColor: Color,
  testTag: String,
  onValueChange: (Float) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
      Text(label, style = MaterialTheme.typography.bodyMedium, color = LabTextSecondary)
      Text(valueText, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = accentColor)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onValueChange,
      valueRange = range,
      colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor, inactiveTrackColor = LabSurfaceContainer),
      modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$label, $valueText" }.testTag(testTag),
    )
  }
}

private fun formatSi(value: Double, decimals: Int, unit: String): String {
  if (!value.isFinite()) return "—"
  return String.format(Locale.US, "%.${decimals}f %s", value, unit)
}

private fun roundTo(value: Double, step: Double): Double = round(value / step) * step
