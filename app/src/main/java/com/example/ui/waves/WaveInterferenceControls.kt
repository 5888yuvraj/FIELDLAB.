package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.wavepropagation.WaveInterferencePreset
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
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
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/** Preset selector card for Constructive, Destructive, Partial, and Custom interference experiments. */
@Composable
fun WaveInterferencePresetsCard(
  activePreset: WaveInterferencePreset,
  numericalWarning: String?,
  errorMessage: String?,
  onSelectPreset: (WaveInterferencePreset) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("interference_presets_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.wave_interf_section_presets),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
      )

      if (numericalWarning != null) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabAmber.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, LabAmber.copy(alpha = 0.7f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("interference_warning_banner"),
        ) {
          Text(
            text = numericalWarning,
            style = MaterialTheme.typography.bodySmall,
            color = LabAmber,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      if (errorMessage != null) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabDanger.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.65f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("interference_error_banner"),
        ) {
          Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        InterfChipButton(
          label = "Constructive",
          selected = activePreset == WaveInterferencePreset.CONSTRUCTIVE,
          accent = LabCyan,
          onClick = { onSelectPreset(WaveInterferencePreset.CONSTRUCTIVE) },
          testTag = "interference_preset_constructive",
          modifier = Modifier.weight(1f),
        )
        InterfChipButton(
          label = "Destructive",
          selected = activePreset == WaveInterferencePreset.DESTRUCTIVE,
          accent = LabCyan,
          onClick = { onSelectPreset(WaveInterferencePreset.DESTRUCTIVE) },
          testTag = "interference_preset_destructive",
          modifier = Modifier.weight(1f),
        )
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        InterfChipButton(
          label = "Partial",
          selected = activePreset == WaveInterferencePreset.PARTIAL,
          accent = LabCyan,
          onClick = { onSelectPreset(WaveInterferencePreset.PARTIAL) },
          testTag = "interference_preset_partial",
          modifier = Modifier.weight(1f),
        )
        InterfChipButton(
          label = "Custom",
          selected = activePreset == WaveInterferencePreset.CUSTOM,
          accent = LabAmber,
          onClick = { onSelectPreset(WaveInterferencePreset.CUSTOM) },
          testTag = "interference_preset_custom",
          modifier = Modifier.weight(1f),
        )
      }

      val description = when (activePreset) {
        WaveInterferencePreset.CONSTRUCTIVE -> stringResource(R.string.wave_interf_desc_constructive)
        WaveInterferencePreset.DESTRUCTIVE -> stringResource(R.string.wave_interf_desc_destructive)
        WaveInterferencePreset.PARTIAL -> stringResource(R.string.wave_interf_desc_partial)
        WaveInterferencePreset.CUSTOM -> stringResource(R.string.wave_interf_desc_custom)
      }
      Text(
        text = description,
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
        color = LabTextSecondary,
      )
    }
  }
}

/**
 * Pulse configuration card supporting 2, 3, or 4 independently editable traveling Gaussian pulses
 * with signed amplitude, center position, width, and LEFT / RIGHT propagation direction.
 */
@Composable
fun WaveInterferencePulsesCard(
  uiState: WaveInterferenceUiState,
  onComponentCountChange: (Int) -> Unit,
  onUpdatePulse: (index: Int, amp: Double?, centerFrac: Double?, width: Double?, dir: WavePropagationDirection?) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("interference_pulses_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.wave_interf_section_pulses),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = "${uiState.componentCount} active",
          style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
          color = LabCyan,
          modifier = Modifier.testTag("interference_component_count_label"),
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (count in 2..4) {
          InterfChipButton(
            label = "$count pulses",
            selected = uiState.componentCount == count,
            accent = LabCyan,
            onClick = { onComponentCountChange(count) },
            testTag = "interference_count_${count}_button",
            modifier = Modifier.weight(1f),
          )
        }
      }

      uiState.pulses.forEachIndexed { idx, pulse ->
        val accent = interferenceComponentColor(idx)
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = LabSurfaceContainer,
          border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("interference_pulse_${idx + 1}_card"),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Pulse ${idx + 1} (${if (pulse.signedAmplitudeMeters >= 0.0) "+" else "−"})",
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp),
                color = accent,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                InterfChipButton(
                  label = "← Left",
                  selected = pulse.direction == WavePropagationDirection.LEFT,
                  accent = accent,
                  onClick = { onUpdatePulse(idx, null, null, null, WavePropagationDirection.LEFT) },
                  testTag = "interference_pulse_${idx + 1}_left",
                )
                InterfChipButton(
                  label = "Right →",
                  selected = pulse.direction == WavePropagationDirection.RIGHT,
                  accent = accent,
                  onClick = { onUpdatePulse(idx, null, null, null, WavePropagationDirection.RIGHT) },
                  testTag = "interference_pulse_${idx + 1}_right",
                )
              }
            }

            InterfSlider(
              label = "Amplitude (A${idx + 1})",
              valueText = String.format(Locale.US, "%+.3f m", pulse.signedAmplitudeMeters),
              value = pulse.signedAmplitudeMeters.toFloat(),
              range = WaveInterferenceControlRanges.MIN_SIGNED_AMPLITUDE_M.toFloat()..WaveInterferenceControlRanges.MAX_SIGNED_AMPLITUDE_M.toFloat(),
              accentColor = accent,
              testTag = "interference_pulse_${idx + 1}_amp_slider",
            ) {
              onUpdatePulse(idx, roundInterfTo(it.toDouble(), 0.005), null, null, null)
            }

            val centerM = pulse.centerFraction * uiState.lengthMeters
            InterfSlider(
              label = "Center (x${idx + 1})",
              valueText = String.format(Locale.US, "%.2f m", centerM),
              value = pulse.centerFraction.toFloat(),
              range = WaveInterferenceControlRanges.MIN_CENTER_FRACTION.toFloat()..WaveInterferenceControlRanges.MAX_CENTER_FRACTION.toFloat(),
              accentColor = accent,
              testTag = "interference_pulse_${idx + 1}_center_slider",
            ) {
              onUpdatePulse(idx, null, roundInterfTo(it.toDouble(), 0.05), null, null)
            }

            InterfSlider(
              label = "Width (σ${idx + 1})",
              valueText = String.format(Locale.US, "%.2f m", pulse.widthMeters),
              value = pulse.widthMeters.toFloat(),
              range = WaveInterferenceControlRanges.MIN_WIDTH_M.toFloat()..WaveInterferenceControlRanges.MAX_WIDTH_M.toFloat(),
              accentColor = accent,
              testTag = "interference_pulse_${idx + 1}_width_slider",
            ) {
              onUpdatePulse(idx, null, null, roundInterfTo(it.toDouble(), 0.01), null)
            }
          }
        }
      }
    }
  }
}

/**
 * Superposition measurements card displaying resultant extrema, wave speed, boundaries, and
 * mechanical energy computed directly from the resultant field (including quadratic cross terms).
 */
@Composable
fun WaveInterferenceMeasurementsCard(
  uiState: WaveInterferenceUiState,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("interference_measurements_card"),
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
          text = stringResource(R.string.wave_interf_section_measurements),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = uiState.boundaryConditions.label,
          style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
          color = LabAmber,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        InterfMetricCell("PULSES", "${uiState.componentCount}", LabCyan, Modifier.weight(1f))
        InterfMetricCell("TIME t", String.format(Locale.US, "%.3f s", uiState.simulationTime), LabCyan, Modifier.weight(1f))
        InterfMetricCell("SPEED c", String.format(Locale.US, "%.2f m/s", uiState.waveSpeed), LabTextPrimary, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        InterfMetricCell("MAX u", String.format(Locale.US, "%+.4f m", uiState.resultantMaxMeters), LabCyan, Modifier.weight(1f))
        InterfMetricCell("MIN u", String.format(Locale.US, "%+.4f m", uiState.resultantMinMeters), LabAmber, Modifier.weight(1f))
        InterfMetricCell("PEAK |u|", String.format(Locale.US, "%.4f m", uiState.peakAbsResultantMeters), LabTextPrimary, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        InterfMetricCell("KE (res)", formatInterfEnergy(uiState.resultantEnergy.kineticEnergy), LabEmerald, Modifier.weight(1f))
        InterfMetricCell("PE (res)", formatInterfEnergy(uiState.resultantEnergy.potentialEnergy), LabCyan, Modifier.weight(1f))
        InterfMetricCell("TOTAL E", formatInterfEnergy(uiState.resultantEnergy.totalEnergy), LabTextPrimary, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        InterfMetricCell("INIT E₀", formatInterfEnergy(uiState.initialResultantTotalEnergy), LabTextSecondary, Modifier.weight(1f))
        InterfMetricCell("Σ Eⱼ (ref)", formatInterfEnergy(uiState.sumOfComponentEnergies), LabTextMuted, Modifier.weight(1f))
        InterfMetricCell("COURANT C", String.format(Locale.US, "%.3f", uiState.lastCourantNumber), LabAmber, Modifier.weight(1f))
      }

      Text(
        text = stringResource(R.string.wave_interf_energy_explanation),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
        color = LabTextSecondary,
      )
    }
  }
}

/** Compact physical string parameter & visual scaling card for Interference experiments. */
@Composable
fun WaveInterferenceParametersCard(
  uiState: WaveInterferenceUiState,
  onLengthChange: (Double) -> Unit,
  onTensionChange: (Double) -> Unit,
  onDensityChange: (Double) -> Unit,
  onGridPointCountChange: (Int) -> Unit,
  onVisualGainChange: (Double) -> Unit,
  onAutoScaleToggle: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("interference_parameters_card"),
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
          text = stringResource(R.string.wave_section_parameters),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = "CFL ≤ 0.9",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabCyan,
        )
      }

      InterfSlider(
        label = stringResource(R.string.wave_param_length),
        valueText = String.format(Locale.US, "%.2f m", uiState.lengthMeters),
        value = uiState.lengthMeters.toFloat(),
        range = WaveControlRanges.MIN_LENGTH_M.toFloat()..WaveControlRanges.MAX_LENGTH_M.toFloat(),
        accentColor = LabCyan,
        testTag = "interference_length_slider",
      ) {
        onLengthChange(roundInterfTo(it.toDouble(), 0.1))
      }

      InterfSlider(
        label = stringResource(R.string.wave_param_tension),
        valueText = String.format(Locale.US, "%.1f N", uiState.tensionNewtons),
        value = uiState.tensionNewtons.toFloat(),
        range = WaveControlRanges.MIN_TENSION_N.toFloat()..WaveControlRanges.MAX_TENSION_N.toFloat(),
        accentColor = LabCyan,
        testTag = "interference_tension_slider",
      ) {
        onTensionChange(roundInterfTo(it.toDouble(), 1.0))
      }

      InterfSlider(
        label = stringResource(R.string.wave_param_density),
        valueText = String.format(Locale.US, "%.2f kg/m", uiState.linearDensityKgPerM),
        value = uiState.linearDensityKgPerM.toFloat(),
        range = WaveControlRanges.MIN_DENSITY_KG_PER_M.toFloat()..WaveControlRanges.MAX_DENSITY_KG_PER_M.toFloat(),
        accentColor = LabCyan,
        testTag = "interference_density_slider",
      ) {
        onDensityChange(roundInterfTo(it.toDouble(), 0.05))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (preset in WaveControlRanges.GRID_POINT_PRESETS) {
          InterfChipButton(
            label = "$preset",
            selected = uiState.gridPointCount == preset,
            accent = LabCyan,
            onClick = { onGridPointCountChange(preset) },
            testTag = "interference_grid_${preset}_chip",
            modifier = Modifier.weight(1f),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.wave_param_visual_gain),
          style = MaterialTheme.typography.bodySmall,
          color = LabTextSecondary,
        )
        InterfChipButton(
          label = if (uiState.autoVisualScale) "Auto ON" else "Auto OFF",
          selected = uiState.autoVisualScale,
          accent = LabAmber,
          onClick = { onAutoScaleToggle(!uiState.autoVisualScale) },
          testTag = "interference_auto_scale_toggle",
        )
      }
      InterfSlider(
        label = "Display amplification",
        valueText = String.format(Locale.US, "%.1f×", uiState.effectiveGainFactor),
        value = uiState.visualGain.toFloat(),
        range = WaveControlRanges.MIN_VISUAL_GAIN.toFloat()..WaveControlRanges.MAX_VISUAL_GAIN.toFloat(),
        accentColor = LabAmber,
        testTag = "interference_visual_gain_slider",
      ) {
        onVisualGainChange(roundInterfTo(it.toDouble(), 0.5))
      }
    }
  }
}

@Composable
private fun InterfMetricCell(
  label: String,
  value: String,
  valueColor: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.7f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
      verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
      Text(label, style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted, maxLines = 1)
      Text(value, style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold), color = valueColor, maxLines = 1)
    }
  }
}

@Composable
private fun InterfChipButton(
  label: String,
  selected: Boolean,
  accent: Color,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(9.dp),
    color = if (selected) accent.copy(alpha = 0.16f).let { if (accent == LabCyan) LabCyanContainer else it } else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (selected) accent else LabBorderSubtle),
    modifier = modifier
      .heightIn(min = 48.dp)
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall.copy(
          fontSize = 11.sp,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) accent else LabTextSecondary,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun InterfSlider(
  label: String,
  valueText: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  accentColor: Color,
  testTag: String,
  onValueChange: (Float) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(label, style = MaterialTheme.typography.bodySmall, color = LabTextSecondary)
      Text(valueText, style = MonoReadoutStyle.copy(fontSize = 10.sp), color = accentColor)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onValueChange,
      valueRange = range,
      colors = SliderDefaults.colors(
        thumbColor = accentColor,
        activeTrackColor = accentColor,
        inactiveTrackColor = LabSurfaceElevated,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .semantics { contentDescription = "$label, $valueText" }
        .testTag(testTag),
    )
  }
}

private fun formatInterfEnergy(value: Double): String {
  if (!value.isFinite()) return "—"
  return if (abs(value) < 1e-2 && value != 0.0) {
    String.format(Locale.US, "%.2e J", value)
  } else {
    String.format(Locale.US, "%.4f J", value)
  }
}

private fun roundInterfTo(value: Double, step: Double): Double =
  round(value / step) * step
