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
import androidx.compose.foundation.layout.width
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
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.physics.waves.WaveEnergyMode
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

/** Live SI telemetry card for energy density, instantaneous/average power, and signed power-flow bar. */
@Composable
fun WaveEnergyMeasurementsCard(
  uiState: WaveEnergyPowerUiState,
  modifier: Modifier = Modifier,
) {
  val s = uiState.sample
  val pMax = uiState.peakInstantaneousPowerWatts.coerceAtLeast(1e-6)
  val flowFrac = (s.instantaneousPowerWatts / pMax).coerceIn(-1.0, 1.0).toFloat()

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w25_measurements_card"),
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
          text = String.format(Locale.US, "t = %.2f s", uiState.timeSeconds),
          style = MonoReadoutStyle.copy(fontSize = 11.sp),
          color = LabTextSecondary,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W25MetricTile("P(x₁,t)", String.format(Locale.US, "%+.2f W", s.instantaneousPowerWatts), if (s.instantaneousPowerWatts >= 0.0) LabEmerald else LabCoral, Modifier.weight(1f))
        W25MetricTile("P̄ avg", String.format(Locale.US, "%+.2f W", uiState.averagePowerWatts), if (uiState.mode == WaveEnergyMode.STANDING) LabViolet else LabAmberSoft, Modifier.weight(1f))
        W25MetricTile("ē avg", String.format(Locale.US, "%.3f J/m", uiState.averageEnergyDensityJPerM), LabAmberSoft, Modifier.weight(1f))
        W25MetricTile("E_λ", String.format(Locale.US, "%.2f J", uiState.energyPerWavelengthJ), LabTextPrimary, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W25MetricTile("v = √(T/μ)", String.format(Locale.US, "%.1f m/s", uiState.waveSpeedMPerS), LabAmberSoft, Modifier.weight(1f))
        W25MetricTile("λ", uiState.wavelengthM?.let { String.format(Locale.US, "%.2f m", it) } ?: "∞", LabEmerald, Modifier.weight(1f))
        W25MetricTile("u_K", String.format(Locale.US, "%.3f J/m", s.kineticDensityJPerM), LabCyan, Modifier.weight(1f))
        W25MetricTile("u_P", String.format(Locale.US, "%.3f J/m", s.potentialDensityJPerM), LabViolet, Modifier.weight(1f))
      }

      // Signed instantaneous power-flow bar centered at 0
      Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("−x flux", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabCoral)
          Text(
            text = if (uiState.mode == WaveEnergyMode.STANDING) {
              stringResource(R.string.w25_flow_standing_label)
            } else {
              stringResource(R.string.w25_flow_traveling_label)
            },
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = LabTextMuted,
          )
          Text("+x flux", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabEmerald)
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(LabSurfaceContainer),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(modifier = Modifier.weight(1f).height(10.dp), contentAlignment = Alignment.CenterEnd) {
            if (flowFrac < 0f) {
              Box(modifier = Modifier.fillMaxWidth(-flowFrac).height(10.dp).background(LabCoral))
            }
          }
          Box(modifier = Modifier.width(2.dp).height(10.dp).background(LabTextPrimary))
          Box(modifier = Modifier.weight(1f).height(10.dp), contentAlignment = Alignment.CenterStart) {
            if (flowFrac > 0f) {
              Box(modifier = Modifier.fillMaxWidth(flowFrac).height(10.dp).background(LabEmerald))
            }
          }
        }
      }
    }
  }
}

/** Interactive controls: traveling/standing toggle, direction, presets, SI sliders, and playback speed. */
@Composable
fun WaveEnergyControlsCard(
  uiState: WaveEnergyPowerUiState,
  onSelectPreset: (WaveEnergyPowerPreset) -> Unit,
  onModeChange: (WaveEnergyMode) -> Unit,
  onDirectionChange: (WavePropagationDirection) -> Unit,
  onAmplitudeChange: (Double) -> Unit,
  onFrequencyChange: (Double) -> Unit,
  onMuChange: (Double) -> Unit,
  onTensionChange: (Double) -> Unit,
  onSelectedXMChange: (Double) -> Unit,
  onSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WaveEnergyPowerControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w25_parameters_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      Text(
        text = stringResource(R.string.pendulum_section_parameters),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.SemiBold,
      )

      // Traveling vs Standing mode toggle
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W25ChoiceChip(stringResource(R.string.w25_mode_traveling), uiState.mode == WaveEnergyMode.TRAVELING, LabAmberSoft, "w25_mode_traveling", { onModeChange(WaveEnergyMode.TRAVELING) }, Modifier.weight(1f))
        W25ChoiceChip(stringResource(R.string.w25_mode_standing), uiState.mode == WaveEnergyMode.STANDING, LabViolet, "w25_mode_standing", { onModeChange(WaveEnergyMode.STANDING) }, Modifier.weight(1f))
      }

      if (uiState.mode == WaveEnergyMode.TRAVELING) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W25ChoiceChip("← −x (P < 0)", uiState.direction == WavePropagationDirection.LEFT, LabCoral, "w25_dir_left", { onDirectionChange(WavePropagationDirection.LEFT) }, Modifier.weight(1f))
          W25ChoiceChip("+x (P > 0) →", uiState.direction == WavePropagationDirection.RIGHT, LabEmerald, "w25_dir_right", { onDirectionChange(WavePropagationDirection.RIGHT) }, Modifier.weight(1f))
        }
      }

      // 3×2 presets
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W25PresetChip(stringResource(R.string.w25_preset_base), WaveEnergyPowerPreset.BASELINE.testTag, { onSelectPreset(WaveEnergyPowerPreset.BASELINE) }, Modifier.weight(1f))
        W25PresetChip(stringResource(R.string.w25_preset_left), WaveEnergyPowerPreset.LEFT_TRAVELING.testTag, { onSelectPreset(WaveEnergyPowerPreset.LEFT_TRAVELING) }, Modifier.weight(1f))
        W25PresetChip(stringResource(R.string.w25_preset_high_amp), WaveEnergyPowerPreset.HIGH_AMPLITUDE.testTag, { onSelectPreset(WaveEnergyPowerPreset.HIGH_AMPLITUDE) }, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W25PresetChip(stringResource(R.string.w25_preset_high_freq), WaveEnergyPowerPreset.HIGH_FREQUENCY.testTag, { onSelectPreset(WaveEnergyPowerPreset.HIGH_FREQUENCY) }, Modifier.weight(1f))
        W25PresetChip(stringResource(R.string.w25_preset_heavy), WaveEnergyPowerPreset.HEAVY_STRING.testTag, { onSelectPreset(WaveEnergyPowerPreset.HEAVY_STRING) }, Modifier.weight(1f))
        W25PresetChip(stringResource(R.string.w25_preset_standing), WaveEnergyPowerPreset.STANDING_COMPARE.testTag, { onSelectPreset(WaveEnergyPowerPreset.STANDING_COMPARE) }, Modifier.weight(1f))
      }

      W25Slider("Amplitude A (m)", uiState.amplitudeM, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.01, LabCyan, "w25_slider_amp", onAmplitudeChange, "%.2f")
      W25Slider("Frequency f (Hz)", uiState.frequencyHz, r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ, 0.25, LabAmberSoft, "w25_slider_freq", onFrequencyChange, "%.2f")
      W25Slider("Linear density μ (kg/m)", uiState.linearMassDensityKgPerM, r.MIN_MU_KG_PER_M, r.MAX_MU_KG_PER_M, 0.01, LabViolet, "w25_slider_mu", onMuChange, "%.2f")
      W25Slider("Tension T (N)", uiState.tensionNewtons, r.MIN_TENSION_N, r.MAX_TENSION_N, 1.0, LabEmerald, "w25_slider_tension", onTensionChange, "%.0f")
      W25Slider("Observation x₁ (m)", uiState.selectedXM, r.STRING_START_M, r.STRING_END_M, 0.25, LabCyan, "w25_slider_x1", onSelectedXMChange, "%.2f")

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(text = stringResource(R.string.w20_label_speed), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
        listOf(0.25 to "0.25×", 0.5 to "0.5×", 1.0 to "1×").forEach { (speed, label) ->
          W25ChoiceChip(label, abs(uiState.playbackSpeed - speed) < 0.05, LabCyan, "w25_speed_$label", { onSpeedChange(speed) }, Modifier.weight(1f))
        }
      }
    }
  }
}

/** Concise expandable card with equations, SI units, assumptions, and a worked numerical example. */
@Composable
fun WaveEnergyEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w25_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) stringResource(R.string.cd_w25_equations_collapse) else stringResource(R.string.cd_w25_equations_expand)
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w25_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w25_section_equations),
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
          W25EquationRow(stringResource(R.string.w25_eq_density_label), "u_K = ½ μ (∂y/∂t)²   [J/m]\nu_P = ½ T (∂y/∂x)²   [J/m]\nē_trav = ½ μ ω² A²   (standing: ¼ μ ω² A²)")
          W25EquationRow(stringResource(R.string.w25_eq_power_label), "P(x,t) = −T (∂y/∂x)(∂y/∂t)   [W]\nP̄_trav = ±½ μ v ω² A² = ±½ √(μT) ω² A²\nP̄_stand = 0 W   (local flux oscillates at 2ω)")
          Text(
            text = stringResource(R.string.w25_concepts_body),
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
private fun W25ChoiceChip(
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
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
        color = if (selected) accent else LabTextSecondary,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W25PresetChip(label: String, testTag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = LabTextPrimary,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W25MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(text = value, style = MonoReadoutStyle.copy(fontSize = 10.5.sp), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W25Slider(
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
private fun W25EquationRow(label: String, formula: String) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(text = formula, style = MonoReadoutStyle.copy(fontSize = 11.sp, lineHeight = 16.sp), color = LabTextPrimary)
    }
  }
}
