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
import com.example.physics.wavepropagation.WavePropagationDirection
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.round

/** Live telemetry card displaying displacement, wrapped phase, spatial vs temporal phase differences, and wave parameters. */
@Composable
fun WavePhaseMeasurementsCard(
  uiState: WaveDisplacementPhaseUiState,
  modifier: Modifier = Modifier,
) {
  val pa = uiState.phaseAnalysis
  val s1 = uiState.sample1
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w24_measurements_card"),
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
        W24MetricTile("y₁(x₁,t)", String.format(Locale.US, "%+.2f m", s1.displacement1M), LabCyan, Modifier.weight(1f))
        W24MetricTile("θ₁ mod 2π", String.format(Locale.US, "%.0f°", s1.wrappedPhase1Rad * 180.0 / PI), LabCyan, Modifier.weight(1f))
        if (uiState.showTwoWaveComparison) {
          W24MetricTile("y₁ + y₂", String.format(Locale.US, "%+.2f m", s1.resultantDisplacementM), LabEmerald, Modifier.weight(1f))
          W24MetricTile("A_res", String.format(Locale.US, "%.2f m", uiState.resultantAmplitudeM), LabEmerald, Modifier.weight(1f))
        } else {
          W24MetricTile("v = fλ", String.format(Locale.US, "%.2f m/s", uiState.waveSpeedMPerS), LabAmberSoft, Modifier.weight(1f))
          W24MetricTile("T = 1/f", String.format(Locale.US, "%.2f s", uiState.periodSeconds), LabTextPrimary, Modifier.weight(1f))
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W24MetricTile("λ", String.format(Locale.US, "%.2f m", uiState.wavelengthM), LabEmerald, Modifier.weight(1f))
        W24MetricTile("f", String.format(Locale.US, "%.2f Hz", uiState.frequencyHz), LabCyan, Modifier.weight(1f))
        W24MetricTile("k = 2π/λ", String.format(Locale.US, "%.2f r/m", uiState.waveNumberRadPerM), LabViolet, Modifier.weight(1f))
        W24MetricTile("ω = 2πf", String.format(Locale.US, "%.2f r/s", uiState.angularFrequencyRadPerS), LabAmberSoft, Modifier.weight(1f))
      }

      Surface(
        shape = RoundedCornerShape(8.dp),
        color = LabSurfaceContainer,
        border = BorderStroke(1.dp, LabViolet.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = String.format(
              Locale.US,
              "Spatial: Δx = %+.2f m (%+.2fλ) → Δφₓ = %+.0f° (%+.2f rad) · %s",
              pa.pathDifferenceM,
              pa.pathDiffWavelengthFraction,
              pa.wrappedSpatialPhaseDiffRad * 180.0 / PI,
              pa.spatialPhaseDiffRad,
              pa.spatialRelation.label,
            ),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabViolet,
          )
          Text(
            text = String.format(
              Locale.US,
              "Temporal: Δt = %.2f s (%.2fT) → Δφₜ = %+.0f° (%+.2f rad) · %s",
              pa.timeDifferenceSeconds,
              pa.timeDiffPeriodFraction,
              pa.wrappedTemporalPhaseDiffRad * 180.0 / PI,
              pa.temporalPhaseDiffRad,
              pa.temporalRelation.label,
            ),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabAmberSoft,
          )
        }
      }
    }
  }
}

/** Interactive controls: presets, direction, 2-wave toggle, amplitude/wavelength/frequency/phase/position sliders, speed. */
@Composable
fun WavePhaseControlsCard(
  uiState: WaveDisplacementPhaseUiState,
  onSelectPreset: (WaveDisplacementPhasePreset) -> Unit,
  onDirectionChange: (WavePropagationDirection) -> Unit,
  onToggleTwoWave: () -> Unit,
  onAmplitude1Change: (Double) -> Unit,
  onAmplitude2Change: (Double) -> Unit,
  onWavelengthChange: (Double) -> Unit,
  onFrequencyChange: (Double) -> Unit,
  onPhase1DegChange: (Double) -> Unit,
  onPhase2DegChange: (Double) -> Unit,
  onX1Change: (Double) -> Unit,
  onX2Change: (Double) -> Unit,
  onTimeOffsetChange: (Double) -> Unit,
  onSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WaveDisplacementPhaseControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w24_parameters_card"),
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
        W24ChoiceChip(
          label = stringResource(R.string.w24_toggle_two_wave),
          selected = uiState.showTwoWaveComparison,
          accent = LabEmerald,
          testTag = "w24_toggle_two_wave",
          onClick = onToggleTwoWave,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W24PresetChip(stringResource(R.string.w24_preset_in_phase), WaveDisplacementPhasePreset.IN_PHASE.testTag, { onSelectPreset(WaveDisplacementPhasePreset.IN_PHASE) }, Modifier.weight(1f))
        W24PresetChip(stringResource(R.string.w24_preset_opposite), WaveDisplacementPhasePreset.OPPOSITE_PHASE.testTag, { onSelectPreset(WaveDisplacementPhasePreset.OPPOSITE_PHASE) }, Modifier.weight(1f))
        W24PresetChip(stringResource(R.string.w24_preset_quadrature), WaveDisplacementPhasePreset.QUADRATURE.testTag, { onSelectPreset(WaveDisplacementPhasePreset.QUADRATURE) }, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W24PresetChip(stringResource(R.string.w24_preset_intermediate), WaveDisplacementPhasePreset.INTERMEDIATE.testTag, { onSelectPreset(WaveDisplacementPhasePreset.INTERMEDIATE) }, Modifier.weight(1f))
        W24PresetChip(stringResource(R.string.w24_preset_left), WaveDisplacementPhasePreset.LEFT_TRAVELING.testTag, { onSelectPreset(WaveDisplacementPhasePreset.LEFT_TRAVELING) }, Modifier.weight(1f))
        W24PresetChip(stringResource(R.string.w24_preset_half_lambda), WaveDisplacementPhasePreset.HALF_LAMBDA_PATH.testTag, { onSelectPreset(WaveDisplacementPhasePreset.HALF_LAMBDA_PATH) }, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W24ChoiceChip("← −x (Left)", uiState.direction == WavePropagationDirection.LEFT, LabCyan, "w24_dir_left", { onDirectionChange(WavePropagationDirection.LEFT) }, Modifier.weight(1f))
        W24ChoiceChip("+x (Right) →", uiState.direction == WavePropagationDirection.RIGHT, LabCyan, "w24_dir_right", { onDirectionChange(WavePropagationDirection.RIGHT) }, Modifier.weight(1f))
      }

      W24Slider("Phase φ₁ (°)", uiState.phase1Deg, r.MIN_PHASE_DEG, r.MAX_PHASE_DEG, 5.0, LabCyan, "w24_slider_phi1", onPhase1DegChange)
      if (uiState.showTwoWaveComparison) {
        W24Slider("Phase φ₂ (°)", uiState.phase2Deg, r.MIN_PHASE_DEG, r.MAX_PHASE_DEG, 5.0, LabCoral, "w24_slider_phi2", onPhase2DegChange)
        W24Slider("Amplitude A₁ (m)", uiState.amplitude1M, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.05, LabCyan, "w24_slider_a1", onAmplitude1Change)
        W24Slider("Amplitude A₂ (m)", uiState.amplitude2M, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.05, LabCoral, "w24_slider_a2", onAmplitude2Change)
      } else {
        W24Slider("Amplitude A₁ (m)", uiState.amplitude1M, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.05, LabCyan, "w24_slider_a1", onAmplitude1Change)
      }
      W24Slider("Wavelength λ (m)", uiState.wavelengthM, r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M, 0.1, LabEmerald, "w24_slider_wavelength", onWavelengthChange)
      W24Slider("Frequency f (Hz)", uiState.frequencyHz, r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ, 0.05, LabAmberSoft, "w24_slider_frequency", onFrequencyChange)
      W24Slider("Position x₁ (m)", uiState.selectedX1M, r.MEDIUM_START_M, r.MEDIUM_END_M, 0.1, LabCyan, "w24_slider_x1", onX1Change)
      W24Slider("Position x₂ (m)", uiState.selectedX2M, r.MEDIUM_START_M, r.MEDIUM_END_M, 0.1, LabViolet, "w24_slider_x2", onX2Change)
      W24Slider("Time offset Δt (s)", uiState.timeOffsetSeconds, r.MIN_TIME_OFFSET_S, r.MAX_TIME_OFFSET_S, 0.05, LabAmberSoft, "w24_slider_dt", onTimeOffsetChange)

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(text = stringResource(R.string.w20_label_speed), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
        listOf(0.5 to "0.5×", 1.0 to "1×", 2.0 to "2×").forEach { (speed, label) ->
          W24ChoiceChip(label, abs(uiState.playbackSpeed - speed) < 0.05, LabCyan, "w24_speed_$label", { onSpeedChange(speed) }, Modifier.weight(1f))
        }
      }
    }
  }
}

/** Concise expandable learning card with equations, definitions, and worked interpretation. */
@Composable
fun WavePhaseEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w24_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) stringResource(R.string.cd_w24_equations_collapse) else stringResource(R.string.cd_w24_equations_expand)
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w24_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w24_section_equations),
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
          W24EquationRow(stringResource(R.string.w24_eq_disp_label), "y(x,t) = A sin(θ),   θ = kx ∓ ωt + φ₀\n(− for +x travel, + for −x travel)")
          W24EquationRow(stringResource(R.string.w24_eq_diff_label), "Spatial (fixed t): Δφₓ = k·Δx = (2π/λ)·Δx\nTemporal (fixed x): Δφₜ = ∓ω·Δt = ∓(2π/T)·Δt")
          W24EquationRow(stringResource(R.string.w24_eq_sum_label), "A_res = √(A₁² + A₂² + 2A₁A₂ cos(φ₂ − φ₁))")
          Text(
            text = stringResource(R.string.w24_concepts_body),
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
private fun W24ChoiceChip(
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
    Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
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
private fun W24PresetChip(label: String, testTag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
private fun W24MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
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
private fun W24Slider(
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
private fun W24EquationRow(label: String, formula: String) {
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
