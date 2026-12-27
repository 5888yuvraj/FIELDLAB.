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
import com.example.physics.waves.ReflectionStage
import com.example.physics.waves.WaveReflectionBoundary
import com.example.physics.waves.WaveReflectionViewMode
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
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
import kotlin.math.abs
import kotlin.math.round

/** Live SI telemetry card separating signed amplitude reflection `r` from non-negative energy reflectance `R = |r|²`. */
@Composable
fun WaveReflectionMeasurementsCard(
  uiState: WaveReflectionUiState,
  modifier: Modifier = Modifier,
) {
  val rFrac = uiState.energyReflectionCoefficient.toFloat().coerceIn(0f, 1f)
  val tFrac = uiState.energyTransmissionCoefficient.toFloat().coerceIn(0f, 1f)

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w28_measurements_card"),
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
          text = if (uiState.isPhaseInverted) "Phase shift: π (180°)" else "Phase shift: 0 (0°)",
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = if (uiState.isPhaseInverted) LabCoral else LabEmerald,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W28MetricTile("r = A_r/A_i", String.format(Locale.US, "%+.2f", uiState.reflectionCoefficient), if (uiState.isPhaseInverted) LabCoral else LabAmberSoft, Modifier.weight(1f))
        W28MetricTile("R = |r|²", String.format(Locale.US, "%.0f%%", uiState.energyReflectionCoefficient * 100.0), LabEmerald, Modifier.weight(1f))
        W28MetricTile("T_E trans.", String.format(Locale.US, "%.0f%%", uiState.energyTransmissionCoefficient * 100.0), LabViolet, Modifier.weight(1f))
        W28MetricTile("A_r signed", String.format(Locale.US, "%+.2f m", uiState.reflectedSignedAmplitudeM), if (uiState.isPhaseInverted) LabCoral else LabAmberSoft, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W28MetricTile("v₁ = √(T/μ₁)", String.format(Locale.US, "%.2f m/s", uiState.waveSpeed1MPerS), LabCyan, Modifier.weight(1f))
        W28MetricTile("Z₁ = √(Tμ₁)", String.format(Locale.US, "%.2f kg/s", uiState.impedance1), LabCyan, Modifier.weight(1f))
        W28MetricTile("Z₂", if (uiState.boundary == WaveReflectionBoundary.IMPEDANCE_JUNCTION) String.format(Locale.US, "%.2f kg/s", uiState.impedance2) else if (uiState.boundary == WaveReflectionBoundary.FIXED) "∞" else "0", LabViolet, Modifier.weight(1f))
        W28MetricTile("A_t", String.format(Locale.US, "%.2f m", uiState.transmittedAmplitudeM), LabViolet, Modifier.weight(1f))
      }

      // Non-negative energy conservation bar: R + T_E = 100%
      Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(String.format(Locale.US, "Reflected energy R = %.0f%% (≥ 0)", rFrac * 100f), style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = LabEmerald)
          Text(String.format(Locale.US, "Transmitted T_E = %.0f%%", tFrac * 100f), style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = LabViolet)
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(9.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(LabSurfaceContainer),
        ) {
          if (rFrac > 0f) {
            Box(modifier = Modifier.weight(rFrac).height(9.dp).background(LabEmerald))
          }
          if (tFrac > 0f) {
            Box(modifier = Modifier.weight(tFrac).height(9.dp).background(LabViolet))
          }
        }
      }
    }
  }
}

/** Interactive controls for boundary types, view modes, stage jumping, presets, and SI sliders. */
@Composable
fun WaveReflectionControlsCard(
  uiState: WaveReflectionUiState,
  onSelectPreset: (WaveReflectionPreset) -> Unit,
  onBoundaryChange: (WaveReflectionBoundary) -> Unit,
  onViewModeChange: (WaveReflectionViewMode) -> Unit,
  onJumpToStage: (ReflectionStage) -> Unit,
  onAmplitudeChange: (Double) -> Unit,
  onWidthChange: (Double) -> Unit,
  onTensionChange: (Double) -> Unit,
  onDensity1Change: (Double) -> Unit,
  onDensity2Change: (Double) -> Unit,
  onWavelengthChange: (Double) -> Unit,
  onSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WaveReflectionControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w28_parameters_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      // Boundary selector
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W28ChoiceChip("Fixed End", uiState.boundary == WaveReflectionBoundary.FIXED, LabCoral, "w28_bc_fixed", { onBoundaryChange(WaveReflectionBoundary.FIXED) }, Modifier.weight(1f))
        W28ChoiceChip("Free End", uiState.boundary == WaveReflectionBoundary.FREE, LabAmberSoft, "w28_bc_free", { onBoundaryChange(WaveReflectionBoundary.FREE) }, Modifier.weight(1f))
        W28ChoiceChip("Junction", uiState.boundary == WaveReflectionBoundary.IMPEDANCE_JUNCTION, LabViolet, "w28_bc_junction", { onBoundaryChange(WaveReflectionBoundary.IMPEDANCE_JUNCTION) }, Modifier.weight(1f))
      }

      // Pulse vs Standing Wave mode
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W28ChoiceChip("Pulse Reflection", uiState.viewMode == WaveReflectionViewMode.PULSE, LabCyan, "w28_mode_pulse", { onViewModeChange(WaveReflectionViewMode.PULSE) }, Modifier.weight(1f))
        W28ChoiceChip("Standing Wave", uiState.viewMode == WaveReflectionViewMode.STANDING_WAVE, LabEmerald, "w28_mode_standing", { onViewModeChange(WaveReflectionViewMode.STANDING_WAVE) }, Modifier.weight(1f))
      }

      // Stage quick-jump buttons in pulse mode
      if (uiState.viewMode == WaveReflectionViewMode.PULSE) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W28ChoiceChip("Approach", uiState.stage == ReflectionStage.APPROACHING, LabCyan, "w28_stage_approach", { onJumpToStage(ReflectionStage.APPROACHING) }, Modifier.weight(1f))
          W28ChoiceChip("At Boundary", uiState.stage == ReflectionStage.INTERACTING, LabAmberSoft, "w28_stage_boundary", { onJumpToStage(ReflectionStage.INTERACTING) }, Modifier.weight(1f))
          W28ChoiceChip("Reflected", uiState.stage == ReflectionStage.REFLECTED, LabEmerald, "w28_stage_reflected", { onJumpToStage(ReflectionStage.REFLECTED) }, Modifier.weight(1f))
        }
      }

      // 3×2 presets
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W28PresetChip(stringResource(R.string.w28_preset_fixed), WaveReflectionPreset.FIXED_PULSE.testTag, { onSelectPreset(WaveReflectionPreset.FIXED_PULSE) }, Modifier.weight(1f))
        W28PresetChip(stringResource(R.string.w28_preset_free), WaveReflectionPreset.FREE_PULSE.testTag, { onSelectPreset(WaveReflectionPreset.FREE_PULSE) }, Modifier.weight(1f))
        W28PresetChip(stringResource(R.string.w28_preset_light_heavy), WaveReflectionPreset.LIGHT_TO_HEAVY.testTag, { onSelectPreset(WaveReflectionPreset.LIGHT_TO_HEAVY) }, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W28PresetChip(stringResource(R.string.w28_preset_heavy_light), WaveReflectionPreset.HEAVY_TO_LIGHT.testTag, { onSelectPreset(WaveReflectionPreset.HEAVY_TO_LIGHT) }, Modifier.weight(1f))
        W28PresetChip(stringResource(R.string.w28_preset_matched), WaveReflectionPreset.MATCHED_JUNCTION.testTag, { onSelectPreset(WaveReflectionPreset.MATCHED_JUNCTION) }, Modifier.weight(1f))
        W28PresetChip(stringResource(R.string.w28_preset_standing), WaveReflectionPreset.STANDING_FIXED.testTag, { onSelectPreset(WaveReflectionPreset.STANDING_FIXED) }, Modifier.weight(1f))
      }

      W28Slider("Incident amplitude A_i (m)", uiState.incidentAmplitudeM, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.05, LabCyan, "w28_slider_amp", onAmplitudeChange, "%.2f")
      if (uiState.viewMode == WaveReflectionViewMode.PULSE) {
        W28Slider("Pulse width σ (m)", uiState.pulseWidthSigmaM, r.MIN_WIDTH_M, r.MAX_WIDTH_M, 0.05, LabAmberSoft, "w28_slider_width", onWidthChange, "%.2f")
      } else {
        W28Slider("Wavelength λ₁ (m)", uiState.wavelengthM, r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M, 0.25, LabEmerald, "w28_slider_wavelength", onWavelengthChange, "%.2f")
      }
      W28Slider("String tension T (N)", uiState.tensionNewtons, r.MIN_TENSION_N, r.MAX_TENSION_N, 2.0, LabEmerald, "w28_slider_tension", onTensionChange, "%.0f")
      W28Slider("Medium 1 density μ₁ (kg/m)", uiState.density1KgPerM, r.MIN_DENSITY_KG_M, r.MAX_DENSITY_KG_M, 0.25, LabCyan, "w28_slider_mu1", onDensity1Change, "%.2f")
      if (uiState.boundary == WaveReflectionBoundary.IMPEDANCE_JUNCTION) {
        W28Slider("Medium 2 density μ₂ (kg/m)", uiState.density2KgPerM, r.MIN_DENSITY_KG_M, r.MAX_DENSITY_KG_M, 0.25, LabViolet, "w28_slider_mu2", onDensity2Change, "%.2f")
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(text = stringResource(R.string.w20_label_speed), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
        listOf(0.5 to "0.5×", 1.0 to "1×", 1.5 to "1.5×").forEach { (speed, label) ->
          W28ChoiceChip(label, abs(uiState.playbackSpeed - speed) < 0.05, LabCyan, "w28_speed_$label", { onSpeedChange(speed) }, Modifier.weight(1f))
        }
      }
    }
  }
}

/** Collapsible learning card with equations, boundary conditions, limits, and worked examples. */
@Composable
fun WaveReflectionEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w28_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) stringResource(R.string.cd_w28_equations_collapse) else stringResource(R.string.cd_w28_equations_expand)
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w28_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w28_section_equations),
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
          W28EquationRow(stringResource(R.string.w28_eq_coeff_label), "r = A_r / A_i = (Z₁ − Z₂) / (Z₁ + Z₂)   (Z = √(Tμ))\nR = |r|² ≥ 0   |   T_E = 4 Z₁ Z₂ / (Z₁ + Z₂)² = 1 − R")
          W28EquationRow(stringResource(R.string.w28_eq_bc_label), "Fixed: y(x_B, t) = 0,  r = −1 (π inversion)\nFree: ∂y/∂x(x_B, t) = 0,  r = +1 (no inversion)")
          Text(
            text = stringResource(R.string.w28_concepts_body),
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
private fun W28ChoiceChip(
  label: String,
  selected: Boolean,
  accent: Color,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) accent.copy(alpha = 0.16f) else LabSurfaceContainer,
    border = BorderStroke(1.dp, if (selected) accent else LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(modifier = Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = if (selected) accent else LabTextSecondary,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W28PresetChip(label: String, testTag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
        color = LabTextPrimary,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W28MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(text = value, style = MonoReadoutStyle.copy(fontSize = 10.sp), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W28Slider(
  label: String,
  value: Double,
  minValue: Double,
  maxValue: Double,
  step: Double,
  accent: Color,
  testTag: String,
  onChange: (Double) -> Unit,
  fmt: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
      Text(text = String.format(Locale.US, fmt, value), style = MonoReadoutStyle.copy(fontSize = 11.sp), color = accent)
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
private fun W28EquationRow(label: String, formula: String) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(text = formula, style = MonoReadoutStyle.copy(fontSize = 10.5.sp, lineHeight = 16.sp), color = LabTextPrimary)
    }
  }
}
