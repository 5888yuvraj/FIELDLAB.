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
import com.example.physics.waves.WaveIntensityTransportMode
import com.example.physics.waves.WaveSpreadingModel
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

/** Live SI telemetry card for intensity at r₁/r₂, ratios, energy transfer, impedance, and attenuation. */
@Composable
fun WaveIntensityMeasurementsCard(
  uiState: WaveIntensityUiState,
  modifier: Modifier = Modifier,
) {
  val p1 = uiState.pointAtR1
  val p2 = uiState.pointAtR2
  val cmp = uiState.comparison

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w26_measurements_card"),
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
          text = String.format(Locale.US, "Z = ρv = %.0f Pa·s/m", uiState.characteristicImpedance),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W26MetricTile("I(r₁)", p1.netAverageIntensityWPerM2?.let { formatSi(it, "W/m²") } ?: "—", LabCyan, Modifier.weight(1f))
        W26MetricTile("I(r₂)", p2.netAverageIntensityWPerM2?.let { formatSi(it, "W/m²") } ?: "—", LabEmerald, Modifier.weight(1f))
        W26MetricTile("I₂ / I₁", cmp.intensityRatio?.let { String.format(Locale.US, "%.2f×", it) } ?: "—", LabAmberSoft, Modifier.weight(1f))
        W26MetricTile("Δ%", cmp.percentageChange?.let { String.format(Locale.US, "%+.1f%%", it) } ?: "—", LabCoral, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W26MetricTile("Area A(r₁)", p1.geometricAreaM2?.let { formatSi(it, "m²") } ?: "—", LabTextPrimary, Modifier.weight(1f))
        W26MetricTile("E = I·A_p·Δt", p1.energyTransferredJ?.let { formatSi(it, "J") } ?: "—", LabEmerald, Modifier.weight(1f))
        W26MetricTile("I_plane", formatSci(uiState.planeWaveAverageIntensityWPerM2, "W/m²"), LabViolet, Modifier.weight(1f))
        W26MetricTile("α_I (dB/m)", String.format(Locale.US, "%.2f", uiState.attenuationDbPerM), LabAmberSoft, Modifier.weight(1f))
      }

      if (uiState.intensityAttenuationPerM > 0.0) {
        Text(
          text = String.format(
            Locale.US,
            "Attenuation convention: I(r) = I_geom·e^(−α_I r) with α_I = %.2f m⁻¹ (α_amp = %.2f Np/m, %.2f dB/m).",
            uiState.intensityAttenuationPerM,
            uiState.amplitudeAttenuationNpPerM,
            uiState.attenuationDbPerM,
          ),
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }
    }
  }
}

/** Interactive controls for spreading models, presets, distances, attenuation, and plane-wave medium. */
@Composable
fun WaveIntensityControlsCard(
  uiState: WaveIntensityUiState,
  onSelectPreset: (WaveIntensityPreset) -> Unit,
  onSpreadingModelChange: (WaveSpreadingModel) -> Unit,
  onTransportModeChange: (WaveIntensityTransportMode) -> Unit,
  onPowerChange: (Double) -> Unit,
  onDistance1Change: (Double) -> Unit,
  onDistance2Change: (Double) -> Unit,
  onPlaneAreaChange: (Double) -> Unit,
  onCylinderLengthChange: (Double) -> Unit,
  onAttenuationChange: (Double) -> Unit,
  onDensityChange: (Double) -> Unit,
  onWaveSpeedChange: (Double) -> Unit,
  onAmplitudeUmChange: (Double) -> Unit,
  onFrequencyChange: (Double) -> Unit,
  onTimeChange: (Double) -> Unit,
  onSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WaveIntensityControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w26_parameters_card"),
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

      // Spreading model selector
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W26ChoiceChip("Plane", uiState.spreadingModel == WaveSpreadingModel.PLANE, LabCyan, "w26_model_plane", { onSpreadingModelChange(WaveSpreadingModel.PLANE) }, Modifier.weight(1f))
        W26ChoiceChip("Cylindrical", uiState.spreadingModel == WaveSpreadingModel.CYLINDRICAL, LabEmerald, "w26_model_cylindrical", { onSpreadingModelChange(WaveSpreadingModel.CYLINDRICAL) }, Modifier.weight(1f))
        W26ChoiceChip("Spherical", uiState.spreadingModel == WaveSpreadingModel.SPHERICAL, LabAmberSoft, "w26_model_spherical", { onSpreadingModelChange(WaveSpreadingModel.SPHERICAL) }, Modifier.weight(1f))
      }

      // Transport mode selector
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W26ChoiceChip("Traveling (Net I)", uiState.transportMode == WaveIntensityTransportMode.TRAVELING, LabAmberSoft, "w26_transport_traveling", { onTransportModeChange(WaveIntensityTransportMode.TRAVELING) }, Modifier.weight(1f))
        W26ChoiceChip("Standing (I_net = 0)", uiState.transportMode == WaveIntensityTransportMode.STANDING, LabViolet, "w26_transport_standing", { onTransportModeChange(WaveIntensityTransportMode.STANDING) }, Modifier.weight(1f))
      }

      // 3×2 presets
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W26PresetChip(stringResource(R.string.w26_preset_spherical), WaveIntensityPreset.SPHERICAL.testTag, { onSelectPreset(WaveIntensityPreset.SPHERICAL) }, Modifier.weight(1f))
        W26PresetChip(stringResource(R.string.w26_preset_cylindrical), WaveIntensityPreset.CYLINDRICAL.testTag, { onSelectPreset(WaveIntensityPreset.CYLINDRICAL) }, Modifier.weight(1f))
        W26PresetChip(stringResource(R.string.w26_preset_plane), WaveIntensityPreset.PLANE.testTag, { onSelectPreset(WaveIntensityPreset.PLANE) }, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W26PresetChip(stringResource(R.string.w26_preset_attenuated), WaveIntensityPreset.ATTENUATED.testTag, { onSelectPreset(WaveIntensityPreset.ATTENUATED) }, Modifier.weight(1f))
        W26PresetChip(stringResource(R.string.w26_preset_water), WaveIntensityPreset.DENSE_WATER.testTag, { onSelectPreset(WaveIntensityPreset.DENSE_WATER) }, Modifier.weight(1f))
        W26PresetChip(stringResource(R.string.w26_preset_standing), WaveIntensityPreset.STANDING.testTag, { onSelectPreset(WaveIntensityPreset.STANDING) }, Modifier.weight(1f))
      }

      W26Slider("Source power P (W)", uiState.sourcePowerWatts, r.MIN_POWER_W, r.MAX_POWER_W, 5.0, LabAmberSoft, "w26_slider_power", onPowerChange, "%.0f")
      W26Slider("Observation r₁ (m)", uiState.distance1M, r.MIN_DISTANCE_M, r.MAX_DISTANCE_M, 0.25, LabCyan, "w26_slider_r1", onDistance1Change, "%.2f")
      W26Slider("Comparison r₂ (m)", uiState.distance2M, r.MIN_DISTANCE_M, r.MAX_DISTANCE_M, 0.25, LabEmerald, "w26_slider_r2", onDistance2Change, "%.2f")

      when (uiState.spreadingModel) {
        WaveSpreadingModel.PLANE -> {
          W26Slider("Beam area A (m²)", uiState.planeAreaM2, r.MIN_PLANE_AREA_M2, r.MAX_PLANE_AREA_M2, 0.5, LabCyan, "w26_slider_area", onPlaneAreaChange, "%.1f")
        }
        WaveSpreadingModel.CYLINDRICAL -> {
          W26Slider("Axial length L (m)", uiState.cylinderAxialLengthM, r.MIN_CYL_LENGTH_M, r.MAX_CYL_LENGTH_M, 0.25, LabEmerald, "w26_slider_cyl_length", onCylinderLengthChange, "%.2f")
        }
        WaveSpreadingModel.SPHERICAL -> Unit
      }

      W26Slider("Attenuation α_I (m⁻¹)", uiState.intensityAttenuationPerM, r.MIN_ATTENUATION_PER_M, r.MAX_ATTENUATION_PER_M, 0.01, LabCoral, "w26_slider_alpha", onAttenuationChange, "%.2f")
      W26Slider("Exposure time Δt (s)", uiState.observationTimeSeconds, r.MIN_TIME_S, r.MAX_TIME_S, 0.5, LabEmerald, "w26_slider_time", onTimeChange, "%.1f")

      Text(
        text = stringResource(R.string.w26_section_plane_medium),
        style = MaterialTheme.typography.labelSmall,
        color = LabTextSecondary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 4.dp),
      )
      W26Slider("Medium density ρ (kg/m³)", uiState.mediumDensityKgPerM3, r.MIN_DENSITY_KG_M3, r.MAX_DENSITY_KG_M3, 0.5, LabViolet, "w26_slider_density", onDensityChange, "%.1f")
      W26Slider("Wave speed v (m/s)", uiState.waveSpeedMPerS, r.MIN_WAVE_SPEED_M_S, r.MAX_WAVE_SPEED_M_S, 10.0, LabAmberSoft, "w26_slider_speed_v", onWaveSpeedChange, "%.0f")
      W26Slider("Amplitude A (µm)", uiState.amplitudeM * 1e6, r.MIN_AMPLITUDE_UM, r.MAX_AMPLITUDE_UM, 0.5, LabCyan, "w26_slider_amp", onAmplitudeUmChange, "%.1f")
      W26Slider("Frequency f (Hz)", uiState.frequencyHz, r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ, 25.0, LabAmberSoft, "w26_slider_freq", onFrequencyChange, "%.0f")

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(text = stringResource(R.string.w20_label_speed), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
        listOf(0.5 to "0.5×", 1.0 to "1×", 1.5 to "1.5×").forEach { (speed, label) ->
          W26ChoiceChip(label, abs(uiState.playbackSpeed - speed) < 0.05, LabCyan, "w26_speed_$label", { onSpeedChange(speed) }, Modifier.weight(1f))
        }
      }
    }
  }
}

/** Collapsible learning card with equations, SI units, assumptions, W25 distinction, and worked example. */
@Composable
fun WaveIntensityEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w26_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) stringResource(R.string.cd_w26_equations_collapse) else stringResource(R.string.cd_w26_equations_expand)
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w26_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w26_section_equations),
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
          W26EquationRow(stringResource(R.string.w26_eq_def_label), "I = P / A = E / (A · Δt)   [W/m²]\nPlane: I = P / A₀   |   Cyl.: P / (2πrL)   |   Sph.: P / (4πr²)")
          W26EquationRow(stringResource(R.string.w26_eq_plane_label), "⟨u⟩ = ½ ρ ω² A²   [J/m³]\nI_trav = ⟨u⟩ v = ½ ρ v ω² A²   [W/m²]\nI(r) = I_geom(r) · e^(−α_I r)   (α_I = 2α_amp)")
          Text(
            text = stringResource(R.string.w26_concepts_body),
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
private fun W26ChoiceChip(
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
private fun W26PresetChip(label: String, testTag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
private fun W26MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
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
private fun W26Slider(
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
private fun W26EquationRow(label: String, formula: String) {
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
