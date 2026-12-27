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

/** Displays live `λ, f, T, k, ω`, wave speed vs max particle speed, particle kinematics, and phase comparison. */
@Composable
fun WavePropagationMeasurementsCard(
  uiState: WavePropagationUiState,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w21_measurements_card"),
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
        W21MetricTile("λ", String.format(Locale.US, "%.2f m", uiState.wavelengthM), LabEmerald, Modifier.weight(1f))
        W21MetricTile("f", String.format(Locale.US, "%.2f Hz", uiState.frequencyHz), LabCyan, Modifier.weight(1f))
        W21MetricTile("T = 1/f", String.format(Locale.US, "%.2f s", uiState.periodSeconds), LabTextPrimary, Modifier.weight(1f))
        W21MetricTile("k = 2π/λ", String.format(Locale.US, "%.2f r/m", uiState.waveNumberRadPerM), LabViolet, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W21MetricTile("v = fλ (wave)", String.format(Locale.US, "%.2f m/s", uiState.waveSpeedMPerS), LabAmberSoft, Modifier.weight(1f))
        W21MetricTile("v_y,max = Aω", String.format(Locale.US, "%.2f m/s", uiState.maxParticleSpeedMPerS), LabCyan, Modifier.weight(1f))
        W21MetricTile("y(x₁,t)", String.format(Locale.US, "%+.2f m", uiState.particleState.displacementYM), LabCyan, Modifier.weight(1f))
      }

      if (uiState.showPhaseComparison) {
        val pc = uiState.phaseComparison
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabSurfaceContainer,
          border = BorderStroke(1.dp, LabViolet.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = String.format(
              Locale.US,
              "Phase x₁→x₂: Δx = %+.2f m (%+.2f λ)  ·  Δφ = %+.0f° (%+.2f rad)",
              pc.separationM,
              pc.wavelengthFraction,
              pc.wrappedPhaseDiffRad * 180.0 / PI,
              pc.rawPhaseDiffRad,
            ),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabViolet,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
          )
        }
      }
    }
  }
}

/** Presets, direction selector, phase comparison toggle, speed selector, and parameter sliders. */
@Composable
fun WavePropagationControlsCard(
  uiState: WavePropagationUiState,
  onSelectPreset: (WavePropagationPreset) -> Unit,
  onDirectionChange: (WavePropagationDirection) -> Unit,
  onAmplitudeChange: (Double) -> Unit,
  onWavelengthChange: (Double) -> Unit,
  onFrequencyChange: (Double) -> Unit,
  onPhaseDegChange: (Double) -> Unit,
  onSelectedXMChange: (Double) -> Unit,
  onComparisonXMChange: (Double) -> Unit,
  onTogglePhaseComparison: (Boolean) -> Unit,
  onSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WavePropagationControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w21_parameters_card"),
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
          onClick = { onTogglePhaseComparison(!uiState.showPhaseComparison) },
          shape = RoundedCornerShape(999.dp),
          color = if (uiState.showPhaseComparison) LabCyanContainer else LabSurfaceElevated,
          border = BorderStroke(1.dp, if (uiState.showPhaseComparison) LabCyan else LabBorderSubtle),
          modifier = Modifier.heightIn(min = 48.dp).testTag("w21_toggle_phase_pair"),
        ) {
          Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(
              text = stringResource(R.string.w21_toggle_phase_pair),
              style = MaterialTheme.typography.labelSmall,
              color = if (uiState.showPhaseComparison) LabCyan else LabTextSecondary,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }

      // 6 presets in a compact 3x2 grid
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W21PresetChip(stringResource(R.string.w21_preset_long_lambda), WavePropagationPreset.LONG_WAVELENGTH.testTag, { onSelectPreset(WavePropagationPreset.LONG_WAVELENGTH) }, Modifier.weight(1f))
          W21PresetChip(stringResource(R.string.w21_preset_short_lambda), WavePropagationPreset.SHORT_WAVELENGTH.testTag, { onSelectPreset(WavePropagationPreset.SHORT_WAVELENGTH) }, Modifier.weight(1f))
          W21PresetChip(stringResource(R.string.w21_preset_low_freq), WavePropagationPreset.LOW_FREQUENCY.testTag, { onSelectPreset(WavePropagationPreset.LOW_FREQUENCY) }, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W21PresetChip(stringResource(R.string.w21_preset_high_freq), WavePropagationPreset.HIGH_FREQUENCY.testTag, { onSelectPreset(WavePropagationPreset.HIGH_FREQUENCY) }, Modifier.weight(1f))
          W21PresetChip(stringResource(R.string.w21_preset_right), WavePropagationPreset.POSITIVE_DIRECTION.testTag, { onSelectPreset(WavePropagationPreset.POSITIVE_DIRECTION) }, Modifier.weight(1f))
          W21PresetChip(stringResource(R.string.w21_preset_left), WavePropagationPreset.NEGATIVE_DIRECTION.testTag, { onSelectPreset(WavePropagationPreset.NEGATIVE_DIRECTION) }, Modifier.weight(1f))
        }
      }

      // Propagation direction toggle
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        W21DirectionChip("← −x (kx + ωt)", uiState.direction == WavePropagationDirection.LEFT, "w21_dir_left", { onDirectionChange(WavePropagationDirection.LEFT) }, Modifier.weight(1f))
        W21DirectionChip("+x (kx − ωt) →", uiState.direction == WavePropagationDirection.RIGHT, "w21_dir_right", { onDirectionChange(WavePropagationDirection.RIGHT) }, Modifier.weight(1f))
      }

      uiState.errorMessage?.let { msg ->
        Text(text = msg, style = MaterialTheme.typography.bodySmall, color = LabDanger)
      }

      W21ParameterSlider("Amplitude A (m)", uiState.amplitudeM, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.05, LabEmerald, "w21_slider_amp", onAmplitudeChange)
      W21ParameterSlider("Wavelength λ (m)", uiState.wavelengthM, r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M, 0.2, LabEmerald, "w21_slider_lambda", onWavelengthChange)
      W21ParameterSlider("Frequency f (Hz)", uiState.frequencyHz, r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ, 0.05, LabCyan, "w21_slider_freq", onFrequencyChange)
      W21ParameterSlider("Initial phase φ (°)", uiState.initialPhaseDeg, r.MIN_PHASE_DEG, r.MAX_PHASE_DEG, 5.0, LabViolet, "w21_slider_phase", onPhaseDegChange)
      W21ParameterSlider("Particle x₁ (m)", uiState.selectedXM, r.MEDIUM_START_M, r.MEDIUM_END_M, 0.2, LabCyan, "w21_slider_x1", onSelectedXMChange)
      if (uiState.showPhaseComparison) {
        W21ParameterSlider("Compare x₂ (m)", uiState.comparisonXM, r.MEDIUM_START_M, r.MEDIUM_END_M, 0.2, LabCoral, "w21_slider_x2", onComparisonXMChange)
      }

      // Playback speed selector
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(text = stringResource(R.string.w20_label_speed), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
        listOf(0.5, 1.0, 2.0).forEach { speed ->
          val active = kotlin.math.abs(uiState.playbackSpeed - speed) < 0.05
          Surface(
            onClick = { onSpeedChange(speed) },
            shape = RoundedCornerShape(999.dp),
            color = if (active) LabCyanContainer else LabSurfaceContainer,
            border = BorderStroke(1.dp, if (active) LabCyan else LabBorderSubtle),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("w21_speed_${speed}x"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = if (speed == 0.5) "0.5×" else "${speed.toInt()}×",
                style = MonoReadoutStyle.copy(fontSize = 11.sp),
                color = if (active) LabCyan else LabTextSecondary,
              )
            }
          }
        }
      }
    }
  }
}

/** Concise expandable learning section explaining traveling-wave equations, particle motion, speed, and phase. */
@Composable
fun WavePropagationEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w21_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) {
        stringResource(R.string.cd_w21_equations_collapse)
      } else {
        stringResource(R.string.cd_w21_equations_expand)
      }
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w21_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w21_section_equations),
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
          W21EquationRow(
            stringResource(R.string.w21_eq_wave_label),
            "y(x,t) = A sin(kx − ωt + φ)  (+x right)\ny(x,t) = A sin(kx + ωt + φ)  (−x left)",
          )
          W21EquationRow(
            stringResource(R.string.w21_eq_speed_label),
            "k = 2π/λ,  ω = 2πf,  T = 1/f\nv = ω/k = fλ  (disturbance speed)\nv_y,max = Aω  (peak particle speed)",
          )
          W21EquationRow(
            stringResource(R.string.w21_eq_phase_label),
            "Δφ = k(x₂ − x₁) = (2π/λ) Δx",
          )
          Text(
            text = stringResource(R.string.w21_concepts_body),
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
private fun W21DirectionChip(label: String, selected: Boolean, testTag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) LabCyanContainer else LabSurfaceContainer,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MonoReadoutStyle.copy(fontSize = 11.sp),
        color = if (selected) LabCyan else LabTextSecondary,
        fontWeight = FontWeight.SemiBold,
      )
    }
  }
}

@Composable
private fun W21PresetChip(label: String, testTag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
private fun W21MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(text = value, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W21ParameterSlider(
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
private fun W21EquationRow(label: String, formula: String) {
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
