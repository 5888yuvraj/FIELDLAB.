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
import com.example.physics.waves.PolarizationIncidentKind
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
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.round

/** Live telemetry summarizing polarization state, ellipse orientation, Malus ratios, and Brewster angle. */
@Composable
fun WavePolarizationMeasurementsCard(
  uiState: WavePolarizationUiState,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w36_measurements_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.pendulum_section_measurements),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.SemiBold,
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W36MetricTile("State", uiState.polarizationState.label, LabCyan, Modifier.weight(1.25f))
        W36MetricTile(
          "Orient. ψ",
          uiState.orientationAngleDeg?.let { String.format(Locale.US, "%.1f°", it) } ?: "—",
          LabAmberSoft,
          Modifier.weight(0.9f),
        )
        W36MetricTile("Phase δ", String.format(Locale.US, "%.0f°", uiState.phaseDiffDeg), LabEmerald, Modifier.weight(0.85f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W36MetricTile("I₁ / I₀", String.format(Locale.US, "%.2f", uiState.polarizerResult.polarizerTransmissionFraction), LabAmberSoft, Modifier.weight(1f))
        W36MetricTile("I₂ / I₀", String.format(Locale.US, "%.2f", uiState.polarizerResult.totalTransmissionFraction), LabEmerald, Modifier.weight(1f))
        W36MetricTile("θ_B", String.format(Locale.US, "%.1f°", uiState.brewsterResult.brewsterAngleDeg), LabCyan, Modifier.weight(1f))
        W36MetricTile(
          "θ_t",
          uiState.brewsterResult.refractedAngleRad?.let { String.format(Locale.US, "%.1f°", it * 180.0 / PI) } ?: "TIR",
          LabCoral,
          Modifier.weight(1f),
        )
      }
    }
  }
}

/** Interactive controls for incident kind, 9 presets, E-field components, polarizers, and Brewster media. */
@Composable
fun WavePolarizationControlsCard(
  uiState: WavePolarizationUiState,
  onSelectPreset: (WavePolarizationPreset) -> Unit,
  onIncidentKindChange: (PolarizationIncidentKind) -> Unit,
  onAmplitudeXChange: (Double) -> Unit,
  onAmplitudeYChange: (Double) -> Unit,
  onPhaseChange: (Double) -> Unit,
  onPolarizerAxisChange: (Double) -> Unit,
  onAnalyzerAxisChange: (Double) -> Unit,
  onN1Change: (Double) -> Unit,
  onN2Change: (Double) -> Unit,
  onIncidentAngleChange: (Double) -> Unit,
  onSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WavePolarizationControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w36_controls_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.pendulum_section_parameters),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.SemiBold,
      )

      // Incident polarization type toggle
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PolarizationIncidentKind.entries.forEach { kind ->
          W36Chip(kind.label, uiState.incidentKind == kind, { onIncidentKindChange(kind) }, "w36_kind_${kind.name.lowercase()}", Modifier.weight(1f))
        }
      }

      // 3x3 presets grid (all 9 requested presets)
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W36Chip(stringResource(R.string.w36_preset_horizontal), false, { onSelectPreset(WavePolarizationPreset.HORIZONTAL) }, WavePolarizationPreset.HORIZONTAL.testTag, Modifier.weight(1f))
        W36Chip(stringResource(R.string.w36_preset_vertical), false, { onSelectPreset(WavePolarizationPreset.VERTICAL) }, WavePolarizationPreset.VERTICAL.testTag, Modifier.weight(1f))
        W36Chip(stringResource(R.string.w36_preset_diagonal), false, { onSelectPreset(WavePolarizationPreset.DIAGONAL) }, WavePolarizationPreset.DIAGONAL.testTag, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W36Chip(stringResource(R.string.w36_preset_circular), false, { onSelectPreset(WavePolarizationPreset.CIRCULAR) }, WavePolarizationPreset.CIRCULAR.testTag, Modifier.weight(1f))
        W36Chip(stringResource(R.string.w36_preset_elliptical), false, { onSelectPreset(WavePolarizationPreset.ELLIPTICAL) }, WavePolarizationPreset.ELLIPTICAL.testTag, Modifier.weight(1f))
        W36Chip(stringResource(R.string.w36_preset_unpolarized), false, { onSelectPreset(WavePolarizationPreset.UNPOLARIZED) }, WavePolarizationPreset.UNPOLARIZED.testTag, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W36Chip(stringResource(R.string.w36_preset_crossed), false, { onSelectPreset(WavePolarizationPreset.CROSSED) }, WavePolarizationPreset.CROSSED.testTag, Modifier.weight(1f))
        W36Chip(stringResource(R.string.w36_preset_parallel), false, { onSelectPreset(WavePolarizationPreset.PARALLEL) }, WavePolarizationPreset.PARALLEL.testTag, Modifier.weight(1f))
        W36Chip(stringResource(R.string.w36_preset_brewster), false, { onSelectPreset(WavePolarizationPreset.BREWSTER) }, WavePolarizationPreset.BREWSTER.testTag, Modifier.weight(1f))
      }

      if (uiState.incidentKind == PolarizationIncidentKind.POLARIZED) {
        W36Slider("Amplitude Aₓ", String.format(Locale.US, "%.2f", uiState.amplitudeX), uiState.amplitudeX.toFloat(), r.MIN_AMPLITUDE.toFloat()..r.MAX_AMPLITUDE.toFloat(), { onAmplitudeXChange(round(it.toDouble() * 20.0) / 20.0) }, "w36_slider_ax")
        W36Slider("Amplitude Aᵧ", String.format(Locale.US, "%.2f", uiState.amplitudeY), uiState.amplitudeY.toFloat(), r.MIN_AMPLITUDE.toFloat()..r.MAX_AMPLITUDE.toFloat(), { onAmplitudeYChange(round(it.toDouble() * 20.0) / 20.0) }, "w36_slider_ay")
        W36Slider("Phase difference δ", String.format(Locale.US, "%.0f°", uiState.phaseDiffDeg), uiState.phaseDiffDeg.toFloat(), r.MIN_PHASE_DEG.toFloat()..r.MAX_PHASE_DEG.toFloat(), { onPhaseChange(round(it.toDouble() / 5.0) * 5.0) }, "w36_slider_delta")
      }

      W36Slider("Polarizer axis θ₁", String.format(Locale.US, "%.0f°", uiState.polarizerAxisDeg), uiState.polarizerAxisDeg.toFloat(), r.MIN_AXIS_DEG.toFloat()..r.MAX_AXIS_DEG.toFloat(), { onPolarizerAxisChange(round(it.toDouble() / 5.0) * 5.0) }, "w36_slider_polarizer")
      W36Slider("Analyzer axis θ₂", String.format(Locale.US, "%.0f°", uiState.analyzerAxisDeg), uiState.analyzerAxisDeg.toFloat(), r.MIN_AXIS_DEG.toFloat()..r.MAX_AXIS_DEG.toFloat(), { onAnalyzerAxisChange(round(it.toDouble() / 5.0) * 5.0) }, "w36_slider_analyzer")

      W36Slider("Refractive index n₁", String.format(Locale.US, "%.2f", uiState.refractiveIndex1), uiState.refractiveIndex1.toFloat(), r.MIN_INDEX.toFloat()..r.MAX_INDEX.toFloat(), { onN1Change(round(it.toDouble() * 20.0) / 20.0) }, "w36_slider_n1")
      W36Slider("Refractive index n₂", String.format(Locale.US, "%.2f", uiState.refractiveIndex2), uiState.refractiveIndex2.toFloat(), r.MIN_INDEX.toFloat()..r.MAX_INDEX.toFloat(), { onN2Change(round(it.toDouble() * 20.0) / 20.0) }, "w36_slider_n2")
      W36Slider("Incident angle θ_i", String.format(Locale.US, "%.1f°", uiState.incidentAngleDeg), uiState.incidentAngleDeg.toFloat(), r.MIN_INCIDENT_DEG.toFloat()..r.MAX_INCIDENT_DEG.toFloat(), { onIncidentAngleChange(round(it.toDouble() * 2.0) / 2.0) }, "w36_slider_incident")

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(stringResource(R.string.w20_label_speed), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
        listOf(0.5, 1.0, 1.5).forEach { speed ->
          W36Chip(String.format(Locale.US, "%.1f×", speed), abs(uiState.playbackSpeed - speed) < 0.05, { onSpeedChange(speed) }, "w36_speed_${speed.toString().replace('.', '_')}", Modifier.weight(1f))
        }
      }
    }
  }
}

/** Collapsible learning card summarizing polarization states, Malus's law, Brewster's law, and assumptions. */
@Composable
fun WavePolarizationEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val toggleDesc = stringResource(
    if (expanded) R.string.cd_w36_equations_collapse else R.string.cd_w36_equations_expand,
  )
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w36_equations_card"),
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = toggleDesc }.testTag("w36_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(stringResource(R.string.w36_section_equations), style = MaterialTheme.typography.titleSmall, color = LabTextPrimary, fontWeight = FontWeight.SemiBold)
          Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null, tint = LabTextSecondary, modifier = Modifier.size(20.dp))
        }
      }

      if (expanded) {
        Column(modifier = Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          W36EquationRow(stringResource(R.string.w36_eq_components_label), "Eₓ = Aₓ cos(ωt),  Eᵧ = Aᵧ cos(ωt + δ)", LabCyan)
          W36EquationRow(stringResource(R.string.w36_eq_malus_label), "I₁(unpol) = I₀/2,   I₂ = I₁ cos²(θ₂ − θ₁)", LabEmerald)
          W36EquationRow(stringResource(R.string.w36_eq_brewster_label), "tan θ_B = n₂/n₁   (at θ_i = θ_B: R_p = 0, θ_B + θ_t = 90°)", LabAmberSoft)
          Text(stringResource(R.string.w36_concepts_body), style = MaterialTheme.typography.bodySmall, color = LabTextSecondary, lineHeight = 18.sp)
        }
      }
    }
  }
}

@Composable
private fun W36MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
  Surface(shape = RoundedCornerShape(10.dp), color = LabSurfaceContainer, border = BorderStroke(1.dp, LabBorderSubtle), modifier = modifier) {
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 9.5.sp)
      Text(value, style = MonoReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W36Chip(label: String, selected: Boolean, onClick: () -> Unit, testTag: String, modifier: Modifier = Modifier) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) LabCyan.copy(alpha = 0.16f) else LabSurfaceContainer,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) LabCyan else LabTextPrimary, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W36Slider(label: String, valueText: String, value: Float, valueRange: ClosedFloatingPointRange<Float>, onValueChange: (Float) -> Unit, testTag: String) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
      Text(valueText, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = LabCyan)
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = valueRange,
      colors = SliderDefaults.colors(thumbColor = LabCyan, activeTrackColor = LabCyan, inactiveTrackColor = LabSurfaceElevated),
      modifier = Modifier.fillMaxWidth().testTag(testTag),
    )
  }
}

@Composable
private fun W36EquationRow(label: String, formula: String, color: Color) {
  Surface(shape = RoundedCornerShape(10.dp), color = LabSurfaceContainer, border = BorderStroke(1.dp, LabBorderSubtle), modifier = Modifier.fillMaxWidth()) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(formula, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = color)
    }
  }
}
