package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.example.physics.waves.WaveTransmissionViewMode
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

/** Live SI telemetry card for impedances, reflection/transmission coefficients, and power balance. */
@Composable
fun WaveTransmissionMeasurementsCard(
  uiState: WaveTransmissionUiState,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w29_measurements_card"),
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
          text = String.format(Locale.US, "Z₂/Z₁ = %.2f", uiState.impedanceRatioZ2OverZ1),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W29MetricTile("Z₁ (kg/s)", String.format(Locale.US, "%.2f", uiState.impedance1), LabCyan, Modifier.weight(1f))
        W29MetricTile("Z₂ (kg/s)", String.format(Locale.US, "%.2f", uiState.impedance2), LabViolet, Modifier.weight(1f))
        W29MetricTile("r", String.format(Locale.US, "%+.2f", uiState.amplitudeReflectionCoeff), if (uiState.isReflectedPhaseInverted) LabCoral else LabAmberSoft, Modifier.weight(1f))
        W29MetricTile("t", String.format(Locale.US, "%.2f", uiState.amplitudeTransmissionCoeff), LabEmerald, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W29MetricTile("A_r", String.format(Locale.US, "%+.2f m", uiState.reflectedSignedAmplitudeM), if (uiState.isReflectedPhaseInverted) LabCoral else LabAmberSoft, Modifier.weight(1f))
        W29MetricTile("A_t", String.format(Locale.US, "%.2f m", uiState.transmittedAmplitudeM), LabViolet, Modifier.weight(1f))
        W29MetricTile("P_r", String.format(Locale.US, "%.1f W", uiState.reflectedPowerWatts), LabEmerald, Modifier.weight(1f))
        W29MetricTile("P_t", String.format(Locale.US, "%.1f W", uiState.transmittedPowerWatts), LabViolet, Modifier.weight(1f))
      }
    }
  }
}

/** Interactive controls for sinusoidal/pulse modes, presets, junction, tension, densities, amplitude, and frequency. */
@Composable
fun WaveTransmissionControlsCard(
  uiState: WaveTransmissionUiState,
  onSelectPreset: (WaveTransmissionPreset) -> Unit,
  onViewModeChange: (WaveTransmissionViewMode) -> Unit,
  onTensionChange: (Double) -> Unit,
  onDensity1Change: (Double) -> Unit,
  onDensity2Change: (Double) -> Unit,
  onAmplitudeChange: (Double) -> Unit,
  onFrequencyChange: (Double) -> Unit,
  onJunctionChange: (Double) -> Unit,
  onSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WaveTransmissionControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w29_parameters_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W29ChoiceChip("Sinusoidal", uiState.viewMode == WaveTransmissionViewMode.SINUSOIDAL, LabCyan, "w29_mode_sine", { onViewModeChange(WaveTransmissionViewMode.SINUSOIDAL) }, Modifier.weight(1f))
        W29ChoiceChip("Pulse", uiState.viewMode == WaveTransmissionViewMode.PULSE, LabAmberSoft, "w29_mode_pulse", { onViewModeChange(WaveTransmissionViewMode.PULSE) }, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W29PresetChip(stringResource(R.string.w29_preset_matched), WaveTransmissionPreset.MATCHED.testTag, { onSelectPreset(WaveTransmissionPreset.MATCHED) }, Modifier.weight(1f))
        W29PresetChip(stringResource(R.string.w29_preset_light_heavy), WaveTransmissionPreset.LIGHT_TO_HEAVY.testTag, { onSelectPreset(WaveTransmissionPreset.LIGHT_TO_HEAVY) }, Modifier.weight(1f))
        W29PresetChip(stringResource(R.string.w29_preset_heavy_light), WaveTransmissionPreset.HEAVY_TO_LIGHT.testTag, { onSelectPreset(WaveTransmissionPreset.HEAVY_TO_LIGHT) }, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W29PresetChip(stringResource(R.string.w29_preset_extreme), WaveTransmissionPreset.EXTREME_MISMATCH.testTag, { onSelectPreset(WaveTransmissionPreset.EXTREME_MISMATCH) }, Modifier.weight(1f))
        W29PresetChip(stringResource(R.string.w29_preset_pulse_lh), WaveTransmissionPreset.PULSE_LIGHT_HEAVY.testTag, { onSelectPreset(WaveTransmissionPreset.PULSE_LIGHT_HEAVY) }, Modifier.weight(1f))
        W29PresetChip(stringResource(R.string.w29_preset_pulse_hl), WaveTransmissionPreset.PULSE_HEAVY_LIGHT.testTag, { onSelectPreset(WaveTransmissionPreset.PULSE_HEAVY_LIGHT) }, Modifier.weight(1f))
      }

      W29Slider("Tension T (N)", uiState.tensionNewtons, r.MIN_TENSION_N, r.MAX_TENSION_N, 2.0, LabEmerald, "w29_slider_tension", onTensionChange, "%.0f")
      W29Slider("Medium 1 density μ₁ (kg/m)", uiState.density1KgPerM, r.MIN_DENSITY_KG_M, r.MAX_DENSITY_KG_M, 0.25, LabCyan, "w29_slider_mu1", onDensity1Change, "%.2f")
      W29Slider("Medium 2 density μ₂ (kg/m)", uiState.density2KgPerM, r.MIN_DENSITY_KG_M, r.MAX_DENSITY_KG_M, 0.25, LabViolet, "w29_slider_mu2", onDensity2Change, "%.2f")
      W29Slider("Incident amplitude A_i (m)", uiState.incidentAmplitudeM, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.05, LabCyan, "w29_slider_amp", onAmplitudeChange, "%.2f")
      W29Slider("Frequency f (Hz, constant)", uiState.frequencyHz, r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ, 0.05, LabAmberSoft, "w29_slider_freq", onFrequencyChange, "%.2f")
      W29Slider("Junction position x_J (m)", uiState.junctionXM, r.MIN_JUNCTION_X_M, r.MAX_JUNCTION_X_M, 0.5, LabTextPrimary, "w29_slider_junction", onJunctionChange, "%.1f")

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(text = stringResource(R.string.w20_label_speed), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
        listOf(0.5 to "0.5×", 1.0 to "1×", 1.5 to "1.5×").forEach { (speed, label) ->
          W29ChoiceChip(label, abs(uiState.playbackSpeed - speed) < 0.05, LabCyan, "w29_speed_$label", { onSpeedChange(speed) }, Modifier.weight(1f))
        }
      }
    }
  }
}

/** Collapsible learning card explaining equations, units, T_E vs t², and worked examples. */
@Composable
fun WaveTransmissionEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w29_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) stringResource(R.string.cd_w29_equations_collapse) else stringResource(R.string.cd_w29_equations_expand)
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w29_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w29_section_equations),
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
          W29EquationRow(stringResource(R.string.w29_eq_amp_label), "v_i = √(T/μ_i)   |   Z_i = √(Tμ_i) = T / v_i\nr = (Z₁ − Z₂)/(Z₁ + Z₂)   |   t = 1 + r = 2Z₁/(Z₁ + Z₂)")
          W29EquationRow(stringResource(R.string.w29_eq_energy_label), "R = r²   |   T_E = (Z₂/Z₁) t² = 4 Z₁ Z₂ / (Z₁ + Z₂)²\nR + T_E = 1   (NOT t²!)   |   f₁ = f₂,  λ₂/λ₁ = v₂/v₁")
          Text(
            text = stringResource(R.string.w29_concepts_body),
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
private fun W29ChoiceChip(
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
private fun W29PresetChip(label: String, testTag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
private fun W29MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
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
private fun W29Slider(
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
private fun W29EquationRow(label: String, formula: String) {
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
