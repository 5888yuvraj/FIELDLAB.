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
import com.example.physics.wavepropagation.WaveEndCondition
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
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Independent Left/Right endpoint boundary-condition selector (`Fixed` / `Free`) explaining
 * inverted (`R = −1`) vs non-inverted (`R = +1`) reflection and finite-grid dispersion.
 */
@Composable
fun WaveBoundarySelectorCard(
  uiState: WaveUiState,
  onSelectLeft: (WaveEndCondition) -> Unit,
  onSelectRight: (WaveEndCondition) -> Unit,
  modifier: Modifier = Modifier,
) = WaveBoundarySelectorCard(
  boundaryConditions = uiState.boundaryConditions,
  onSelectLeft = onSelectLeft,
  onSelectRight = onSelectRight,
  modifier = modifier,
)

@Composable
fun WaveBoundarySelectorCard(
  boundaryConditions: com.example.physics.wavepropagation.WaveBoundaryConditions,
  onSelectLeft: (WaveEndCondition) -> Unit,
  onSelectRight: (WaveEndCondition) -> Unit,
  modifier: Modifier = Modifier,
) {
  val bc = boundaryConditions
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("wave_boundary_card"),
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
          text = stringResource(R.string.wave_section_boundaries),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = bc.label,
          style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
          color = LabAmber,
          modifier = Modifier.testTag("wave_boundary_label"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(stringResource(R.string.wave_left_endpoint), style = MaterialTheme.typography.bodySmall, color = LabTextSecondary)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WaveChipButton("Fixed", bc.left == WaveEndCondition.FIXED, LabCyan, { onSelectLeft(WaveEndCondition.FIXED) }, "wave_left_fixed_tab", Modifier.weight(1f))
            WaveChipButton("Free", bc.left == WaveEndCondition.FREE, LabAmber, { onSelectLeft(WaveEndCondition.FREE) }, "wave_left_free_tab", Modifier.weight(1f))
          }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(stringResource(R.string.wave_right_endpoint), style = MaterialTheme.typography.bodySmall, color = LabTextSecondary)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WaveChipButton("Fixed", bc.right == WaveEndCondition.FIXED, LabCyan, { onSelectRight(WaveEndCondition.FIXED) }, "wave_right_fixed_tab", Modifier.weight(1f))
            WaveChipButton("Free", bc.right == WaveEndCondition.FREE, LabAmber, { onSelectRight(WaveEndCondition.FREE) }, "wave_right_free_tab", Modifier.weight(1f))
          }
        }
      }

      Text(
        text = stringResource(R.string.wave_boundary_explanation),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
        color = LabTextSecondary,
      )
    }
  }
}

/**
 * Initial wave profile selector and profile-specific validated controls backed strictly by Stage 6L/6N
 * [com.example.physics.wavepropagation.WaveInitialState] factories.
 */
@Composable
fun WaveProfileSelectorCard(
  uiState: WaveUiState,
  onSelectProfile: (WaveProfileType) -> Unit,
  onAmplitudeChange: (Double) -> Unit,
  onCenterFractionChange: (Double) -> Unit,
  onWidthChange: (Double) -> Unit,
  onModeNumberChange: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("wave_profile_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.wave_section_profile),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WaveChipButton(
          label = stringResource(R.string.wave_profile_gaussian),
          selected = uiState.profileType == WaveProfileType.GAUSSIAN_PULSE,
          accent = LabCyan,
          onClick = { onSelectProfile(WaveProfileType.GAUSSIAN_PULSE) },
          testTag = "wave_profile_gaussian_tab",
          modifier = Modifier.weight(1f),
        )
        WaveChipButton(
          label = stringResource(R.string.wave_profile_standing_mode),
          selected = uiState.profileType == WaveProfileType.STANDING_MODE,
          accent = LabViolet,
          onClick = { onSelectProfile(WaveProfileType.STANDING_MODE) },
          testTag = "wave_profile_mode_tab",
          modifier = Modifier.weight(1f),
        )
      }

      WaveSlider(
        label = stringResource(R.string.wave_param_amplitude),
        valueText = String.format(Locale.US, "%.3f m", uiState.amplitudeMeters),
        value = uiState.amplitudeMeters.toFloat(),
        range = WaveControlRanges.MIN_AMPLITUDE_M.toFloat()..WaveControlRanges.MAX_AMPLITUDE_M.toFloat(),
        accentColor = if (uiState.profileType == WaveProfileType.GAUSSIAN_PULSE) LabCyan else LabViolet,
        testTag = "wave_amplitude_slider",
      ) {
        onAmplitudeChange(roundWaveTo(it.toDouble(), 0.005))
      }

      if (uiState.profileType == WaveProfileType.GAUSSIAN_PULSE) {
        WaveSlider(
          label = stringResource(R.string.wave_param_center),
          valueText = String.format(Locale.US, "%.2f m (%.0f%%)", uiState.pulseCenterMeters, uiState.pulseCenterFraction * 100.0),
          value = uiState.pulseCenterFraction.toFloat(),
          range = WaveControlRanges.MIN_CENTER_FRACTION.toFloat()..WaveControlRanges.MAX_CENTER_FRACTION.toFloat(),
          accentColor = LabCyan,
          testTag = "wave_pulse_center_slider",
        ) {
          onCenterFractionChange(roundWaveTo(it.toDouble(), 0.05))
        }
        WaveSlider(
          label = stringResource(R.string.wave_param_width),
          valueText = String.format(Locale.US, "%.2f m", uiState.pulseWidthMeters),
          value = uiState.pulseWidthMeters.toFloat(),
          range = WaveControlRanges.MIN_PULSE_WIDTH_M.toFloat()..WaveControlRanges.MAX_PULSE_WIDTH_M.toFloat(),
          accentColor = LabCyan,
          testTag = "wave_pulse_width_slider",
        ) {
          onWidthChange(roundWaveTo(it.toDouble(), 0.02))
        }
      } else {
        val minMode = uiState.validModeRange.first
        val maxSelectableMode = minOf(WaveControlRanges.MAX_MODE_NUMBER_UI, uiState.validModeRange.last).coerceAtLeast(minMode)
        WaveSlider(
          label = stringResource(R.string.wave_param_mode_number),
          valueText = if (uiState.modeNumber == 0) "p = 0 (translation)" else "p = ${uiState.modeNumber}",
          value = uiState.modeNumber.toFloat().coerceIn(minMode.toFloat(), maxSelectableMode.toFloat()),
          range = minMode.toFloat()..maxSelectableMode.toFloat(),
          accentColor = LabViolet,
          testTag = "wave_mode_number_slider",
        ) {
          onModeNumberChange(it.roundToInt().coerceIn(minMode, maxSelectableMode))
        }
        uiState.standingModeInfo?.let { mode ->
          val periodText = if (mode.periodSeconds.isFinite()) {
            String.format(Locale.US, "T%d = %.3f s", mode.modeNumber, mode.periodSeconds)
          } else {
            "T0 = ∞"
          }
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = LabViolet.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, LabViolet.copy(alpha = 0.5f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("wave_standing_mode_summary"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = String.format(Locale.US, "ω%d = %.2f rad/s", mode.modeNumber, mode.omegaRadS),
                style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = LabViolet,
              )
              Text(
                text = String.format(Locale.US, "f%d = %.2f Hz", mode.modeNumber, mode.frequencyHz),
                style = MonoReadoutStyle.copy(fontSize = 10.sp),
                color = LabTextPrimary,
              )
              Text(
                text = periodText,
                style = MonoReadoutStyle.copy(fontSize = 10.sp),
                color = LabTextSecondary,
              )
            }
          }
        }
      }
    }
  }
}

/**
 * Validated physical parameter controls (L, T, μ, N) and separate visual-only gain scaling.
 */
@Composable
fun WaveParameterControlsCard(
  uiState: WaveUiState,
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
      .testTag("wave_parameters_card"),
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
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = LabSurfaceContainer,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          Text(
            text = "CFL ≤ 0.9",
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabCyan,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
          )
        }
      }

      if (uiState.numericalWarning != null) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabAmber.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, LabAmber.copy(alpha = 0.7f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("wave_numerical_warning_banner"),
        ) {
          Text(
            text = uiState.numericalWarning,
            style = MaterialTheme.typography.bodySmall,
            color = LabAmber,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      if (uiState.errorMessage != null) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabDanger.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.65f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("wave_error_banner"),
        ) {
          Text(
            text = uiState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      WaveSlider(
        label = stringResource(R.string.wave_param_length),
        valueText = String.format(Locale.US, "%.2f m", uiState.lengthMeters),
        value = uiState.lengthMeters.toFloat(),
        range = WaveControlRanges.MIN_LENGTH_M.toFloat()..WaveControlRanges.MAX_LENGTH_M.toFloat(),
        accentColor = LabCyan,
        testTag = "wave_length_slider",
      ) {
        onLengthChange(roundWaveTo(it.toDouble(), 0.1))
      }

      WaveSlider(
        label = stringResource(R.string.wave_param_tension),
        valueText = String.format(Locale.US, "%.1f N", uiState.tensionNewtons),
        value = uiState.tensionNewtons.toFloat(),
        range = WaveControlRanges.MIN_TENSION_N.toFloat()..WaveControlRanges.MAX_TENSION_N.toFloat(),
        accentColor = LabCyan,
        testTag = "wave_tension_slider",
      ) {
        onTensionChange(roundWaveTo(it.toDouble(), 1.0))
      }

      WaveSlider(
        label = stringResource(R.string.wave_param_density),
        valueText = String.format(Locale.US, "%.2f kg/m", uiState.linearDensityKgPerM),
        value = uiState.linearDensityKgPerM.toFloat(),
        range = WaveControlRanges.MIN_DENSITY_KG_PER_M.toFloat()..WaveControlRanges.MAX_DENSITY_KG_PER_M.toFloat(),
        accentColor = LabCyan,
        testTag = "wave_density_slider",
      ) {
        onDensityChange(roundWaveTo(it.toDouble(), 0.05))
      }

      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = stringResource(R.string.wave_param_grid_points),
            style = MaterialTheme.typography.bodyMedium,
            color = LabTextSecondary,
          )
          Text(
            text = "N = ${uiState.gridPointCount} (3..4096)",
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabCyan,
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          for (preset in WaveControlRanges.GRID_POINT_PRESETS) {
            WaveChipButton(
              label = "$preset",
              selected = uiState.gridPointCount == preset,
              accent = LabCyan,
              onClick = { onGridPointCountChange(preset) },
              testTag = "wave_grid_${preset}_chip",
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      // Dedicated visual-only scaling control (never alters SI displacement or energy)
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = LabSurfaceContainer,
        border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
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
              text = stringResource(R.string.wave_param_visual_gain),
              style = MaterialTheme.typography.bodySmall,
              color = LabTextSecondary,
            )
            WaveChipButton(
              label = if (uiState.autoVisualScale) "Auto ON" else "Auto OFF",
              selected = uiState.autoVisualScale,
              accent = LabAmber,
              onClick = { onAutoScaleToggle(!uiState.autoVisualScale) },
              testTag = "wave_auto_scale_toggle",
            )
          }
          WaveSlider(
            label = "Display amplification",
            valueText = String.format(Locale.US, "%.1f×", uiState.effectiveGainFactor),
            value = uiState.visualGain.toFloat(),
            range = WaveControlRanges.MIN_VISUAL_GAIN.toFloat()..WaveControlRanges.MAX_VISUAL_GAIN.toFloat(),
            accentColor = LabAmber,
            testTag = "wave_visual_gain_slider",
          ) {
            onVisualGainChange(roundWaveTo(it.toDouble(), 0.5))
          }
        }
      }
    }
  }
}

/** Complete SI numerical readout strictly from Stage 6L [WaveEquationEngine] and [WaveStringParameters]. */
@Composable
fun WaveMeasurementsCard(
  uiState: WaveUiState,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("wave_measurements_card"),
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
          text = stringResource(R.string.wave_section_measurements),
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
        WaveMetricCell("TIME t", String.format(Locale.US, "%.3f s", uiState.simulationTime), LabCyan, Modifier.weight(1f))
        WaveMetricCell("LENGTH L", String.format(Locale.US, "%.2f m", uiState.lengthMeters), LabTextPrimary, Modifier.weight(1f))
        WaveMetricCell("TENSION T", String.format(Locale.US, "%.1f N", uiState.tensionNewtons), LabTextPrimary, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WaveMetricCell("DENSITY μ", String.format(Locale.US, "%.2f kg/m", uiState.linearDensityKgPerM), LabTextPrimary, Modifier.weight(1f))
        WaveMetricCell("SPEED c", String.format(Locale.US, "%.2f m/s", uiState.waveSpeed), LabCyan, Modifier.weight(1f))
        WaveMetricCell("SPACING Δx", String.format(Locale.US, "%.4f m", uiState.dx), LabTextSecondary, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WaveMetricCell("NODES N", "${uiState.gridPointCount}", LabTextSecondary, Modifier.weight(1f))
        WaveMetricCell("COURANT C", String.format(Locale.US, "%.3f", uiState.lastCourantNumber), LabAmber, Modifier.weight(1f))
        WaveMetricCell("SUBSTEPS", "${uiState.lastSubsteps}", LabAmber, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WaveMetricCell("MAX |u|", String.format(Locale.US, "%.4f m", uiState.maxAbsDisplacement), LabCyan, Modifier.weight(1f))
        WaveMetricCell("KE", formatWaveEnergy(uiState.energy.kineticEnergy), LabEmerald, Modifier.weight(1f))
        WaveMetricCell("PE", formatWaveEnergy(uiState.energy.potentialEnergy), LabCyan, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WaveMetricCell("TOTAL E", formatWaveEnergy(uiState.energy.totalEnergy), LabTextPrimary, Modifier.weight(1f))
        WaveMetricCell("INIT E₀", formatWaveEnergy(uiState.initialTotalEnergy), LabTextSecondary, Modifier.weight(1f))
        WaveMetricCell("ΔE / E₀", formatWaveRelDrift(uiState.relativeEnergyDrift), LabTextSecondary, Modifier.weight(1f))
      }

      uiState.standingModeInfo?.let { mode ->
        val periodVal = if (mode.periodSeconds.isFinite()) String.format(Locale.US, "%.3f s", mode.periodSeconds) else "∞"
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          WaveMetricCell("MODE p", "${mode.modeNumber}", LabViolet, Modifier.weight(0.7f))
          WaveMetricCell("ω_p", String.format(Locale.US, "%.2f rad/s", mode.omegaRadS), LabViolet, Modifier.weight(1.1f))
          WaveMetricCell("f_p", String.format(Locale.US, "%.2f Hz", mode.frequencyHz), LabViolet, Modifier.weight(1.0f))
          WaveMetricCell("T_p", periodVal, LabViolet, Modifier.weight(1.0f))
        }
      }

      Text(
        text = stringResource(R.string.wave_energy_note),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
        color = LabTextSecondary,
      )
    }
  }
}

@Composable
private fun WaveMetricCell(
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
private fun WaveChipButton(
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
private fun WaveSlider(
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
      Text(label, style = MaterialTheme.typography.bodyMedium, color = LabTextSecondary)
      Text(valueText, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = accentColor)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onValueChange,
      valueRange = range,
      colors = SliderDefaults.colors(
        thumbColor = accentColor,
        activeTrackColor = accentColor,
        inactiveTrackColor = LabSurfaceContainer,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .semantics { contentDescription = "$label, $valueText" }
        .testTag(testTag),
    )
  }
}

private fun formatWaveEnergy(value: Double): String {
  if (!value.isFinite()) return "—"
  return if (abs(value) < 1e-2 && value != 0.0) {
    String.format(Locale.US, "%.2e J", value)
  } else {
    String.format(Locale.US, "%.4f J", value)
  }
}

private fun formatWaveRelDrift(value: Double): String {
  if (!value.isFinite()) return "—"
  return if (abs(value) < 1e-3 && value != 0.0) {
    String.format(Locale.US, "%+.1e", value)
  } else {
    String.format(Locale.US, "%+.4f", value)
  }
}

private fun roundWaveTo(value: Double, step: Double): Double =
  round(value / step) * step
