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
import com.example.physics.wavepropagation.WaveModeClassification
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
 * Pure-mode excitation card supporting mode number selection (adapting strictly to boundary DOFs),
 * displacement amplitude, initial modal velocity, and explicit Initialize Mode button.
 */
@Composable
fun WavePureModeControlsCard(
  uiState: WaveStandingUiState,
  onSelectMode: (Int) -> Unit,
  onAmplitudeChange: (Double) -> Unit,
  onInitialVelocityChange: (Double) -> Unit,
  onInitializeMode: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val minMode = uiState.validModeRange.first
  val maxUiMode = minOf(maxOf(minMode, uiState.validModeRange.last), minMode + 15)
  val isZeroMode = uiState.modeSpec.classification == WaveModeClassification.RIGID_TRANSLATION

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("standing_controls_card"),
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
          text = stringResource(R.string.standing_section_excitation),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = "Valid: $minMode..${uiState.validModeRange.last}",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabViolet,
          modifier = Modifier.testTag("standing_valid_mode_range"),
        )
      }

      if (uiState.numericalWarning != null) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabAmber.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, LabAmber.copy(alpha = 0.7f)),
          modifier = Modifier.fillMaxWidth().testTag("standing_warning_banner"),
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
          modifier = Modifier.fillMaxWidth().testTag("standing_error_banner"),
        ) {
          Text(
            text = uiState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        StandingChipButton(
          label = "−",
          selected = false,
          accent = LabViolet,
          onClick = { if (uiState.selectedModeNumber > minMode) onSelectMode(uiState.selectedModeNumber - 1) },
          testTag = "standing_mode_dec_button",
        )
        Box(modifier = Modifier.weight(1f)) {
          StandingSlider(
            label = "Mode number (p)",
            valueText = if (isZeroMode) "p = 0 (translation)" else "p = ${uiState.selectedModeNumber}",
            value = uiState.selectedModeNumber.toFloat().coerceIn(minMode.toFloat(), maxUiMode.toFloat()),
            range = minMode.toFloat()..maxUiMode.toFloat(),
            accentColor = if (isZeroMode) LabAmber else LabViolet,
            testTag = "standing_mode_slider",
          ) {
            onSelectMode(it.roundToInt().coerceIn(minMode, uiState.validModeRange.last))
          }
        }
        StandingChipButton(
          label = "+",
          selected = false,
          accent = LabViolet,
          onClick = { if (uiState.selectedModeNumber < uiState.validModeRange.last) onSelectMode(uiState.selectedModeNumber + 1) },
          testTag = "standing_mode_inc_button",
        )
      }

      StandingSlider(
        label = "Displacement amplitude",
        valueText = String.format(Locale.US, "%.3f m", uiState.displacementAmplitudeMeters),
        value = uiState.displacementAmplitudeMeters.toFloat(),
        range = WaveStandingControlRanges.MIN_AMPLITUDE_M.toFloat()..WaveStandingControlRanges.MAX_AMPLITUDE_M.toFloat(),
        accentColor = LabViolet,
        testTag = "standing_amplitude_slider",
      ) {
        onAmplitudeChange(roundStandingTo(it.toDouble(), 0.005))
      }

      StandingSlider(
        label = "Initial modal velocity",
        valueText = String.format(Locale.US, "%+.2f m/s", uiState.initialModalVelocityMetersPerSec),
        value = uiState.initialModalVelocityMetersPerSec.toFloat(),
        range = WaveStandingControlRanges.MIN_MODAL_VELOCITY_MPS.toFloat()..WaveStandingControlRanges.MAX_MODAL_VELOCITY_MPS.toFloat(),
        accentColor = LabCyan,
        testTag = "standing_velocity_slider",
      ) {
        onInitialVelocityChange(roundStandingTo(it.toDouble(), 0.05))
      }

      Surface(
        onClick = onInitializeMode,
        shape = RoundedCornerShape(10.dp),
        color = LabCyanContainer,
        border = BorderStroke(1.dp, LabCyan),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("standing_init_mode_button"),
      ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
          Text(
            text = stringResource(R.string.standing_action_init_mode),
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            color = LabCyan,
          )
        }
      }

      val solutionFormula = if (isZeroMode) {
        String.format(
          Locale.US,
          "q₀(t) = q₀(0) + q̇₀(0)·t = %+.4f m (rigid translation)",
          uiState.analyticalCoordinateAtTime,
        )
      } else {
        String.format(
          Locale.US,
          "q_%d(t) = q₀cos(ωt) + (q̇₀/ω)sin(ωt) = %+.4f m",
          uiState.selectedModeNumber,
          uiState.analyticalCoordinateAtTime,
        )
      }
      Text(
        text = solutionFormula,
        style = MonoReadoutStyle.copy(fontSize = 9.sp),
        color = if (isZeroMode) LabAmber else LabTextSecondary,
        modifier = Modifier.testTag("standing_modal_solution_readout"),
      )
    }
  }
}

/** Measurements and educational explanation for Standing Waves, Harmonics, and Dispersion. */
@Composable
fun WaveStandingMeasurementsCard(
  uiState: WaveStandingUiState,
  modifier: Modifier = Modifier,
) {
  val spec = uiState.modeSpec
  val isZeroMode = spec.classification == WaveModeClassification.RIGID_TRANSLATION
  val periodText = if (spec.periodSeconds.isFinite()) String.format(Locale.US, "%.3f s", spec.periodSeconds) else "∞"

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("standing_measurements_card"),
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
          text = stringResource(R.string.standing_section_measurements),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = spec.classification.label,
          style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
          color = if (isZeroMode) LabAmber else LabViolet,
          modifier = Modifier.testTag("standing_mode_classification"),
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StandingMetricCell("MODE p", "${spec.modeNumber}", LabViolet, Modifier.weight(1f))
        StandingMetricCell("ω_p", String.format(Locale.US, "%.2f rad/s", spec.discreteAngularFrequencyRadS), LabViolet, Modifier.weight(1f))
        StandingMetricCell("f_p", String.format(Locale.US, "%.2f Hz", spec.discreteFrequencyHz), LabCyan, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StandingMetricCell("f_cont", if (isZeroMode) "0.00 Hz" else String.format(Locale.US, "%.2f Hz", spec.continuousFrequencyHz), LabTextSecondary, Modifier.weight(1f))
        StandingMetricCell("DISP %", if (isZeroMode) "0.00%" else String.format(Locale.US, "%+.3f%%", spec.relativeFrequencyDeviation * 100.0), LabAmber, Modifier.weight(1f))
        StandingMetricCell("PERIOD T", periodText, LabTextPrimary, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StandingMetricCell("SPEED c", String.format(Locale.US, "%.2f m/s", uiState.waveSpeed), LabCyan, Modifier.weight(1f))
        StandingMetricCell("LENGTH L", String.format(Locale.US, "%.2f m", uiState.lengthMeters), LabTextPrimary, Modifier.weight(1f))
        StandingMetricCell("BOUNDARY", uiState.boundaryConditions.label, LabAmber, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StandingMetricCell("NODES", "${spec.nodes.size}", LabCyan, Modifier.weight(1f))
        StandingMetricCell("ANTINODES", "${spec.antinodes.size}", LabViolet, Modifier.weight(1f))
        StandingMetricCell("MAX |u|", String.format(Locale.US, "%.4f m", uiState.maxAbsDisplacement), LabTextPrimary, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StandingMetricCell("TOTAL E", formatStandingEnergy(uiState.energy.totalEnergy), LabEmerald, Modifier.weight(1f))
        StandingMetricCell("MODE E_p", formatStandingEnergy(uiState.selectedModeEnergyJoules), LabCyan, Modifier.weight(1f))
        StandingMetricCell("GRID N", "${uiState.gridPointCount}", LabTextSecondary, Modifier.weight(1f))
      }

      if (isZeroMode) {
        Text(
          text = "Mode p = 0 has no ordinary standing-wave nodes: every point translates uniformly.",
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
          color = LabAmber,
        )
      } else {
        val nodeStr = spec.nodes.take(6).joinToString(", ") { String.format(Locale.US, "%.2f", it.positionMeters) }
        val antiStr = spec.antinodes.take(6).joinToString(", ") { String.format(Locale.US, "%.2f", it.positionMeters) }
        Text(
          text = "Node x (m): $nodeStr" + if (spec.nodes.size > 6) "…" else "",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabTextSecondary,
        )
        Text(
          text = "Antinode x (m): $antiStr" + if (spec.antinodes.size > 6) "…" else "",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabTextSecondary,
        )
      }

      Text(
        text = stringResource(R.string.standing_education_note),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
        color = LabTextSecondary,
      )
    }
  }
}

/** Compact physical parameter & visual-scaling card for Standing Waves mode. */
@Composable
fun WaveStandingParametersCard(
  uiState: WaveStandingUiState,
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
      .testTag("standing_parameters_card"),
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
        Text(stringResource(R.string.wave_section_parameters), style = MaterialTheme.typography.titleSmall, color = LabTextPrimary)
        Text("CFL ≤ 0.9", style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabCyan)
      }
      StandingSlider(stringResource(R.string.wave_param_length), String.format(Locale.US, "%.2f m", uiState.lengthMeters), uiState.lengthMeters.toFloat(), WaveControlRanges.MIN_LENGTH_M.toFloat()..WaveControlRanges.MAX_LENGTH_M.toFloat(), LabCyan, "standing_length_slider") {
        onLengthChange(roundStandingTo(it.toDouble(), 0.1))
      }
      StandingSlider(stringResource(R.string.wave_param_tension), String.format(Locale.US, "%.1f N", uiState.tensionNewtons), uiState.tensionNewtons.toFloat(), WaveControlRanges.MIN_TENSION_N.toFloat()..WaveControlRanges.MAX_TENSION_N.toFloat(), LabCyan, "standing_tension_slider") {
        onTensionChange(roundStandingTo(it.toDouble(), 1.0))
      }
      StandingSlider(stringResource(R.string.wave_param_density), String.format(Locale.US, "%.2f kg/m", uiState.linearDensityKgPerM), uiState.linearDensityKgPerM.toFloat(), WaveControlRanges.MIN_DENSITY_KG_PER_M.toFloat()..WaveControlRanges.MAX_DENSITY_KG_PER_M.toFloat(), LabCyan, "standing_density_slider") {
        onDensityChange(roundStandingTo(it.toDouble(), 0.05))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (preset in WaveControlRanges.GRID_POINT_PRESETS) {
          StandingChipButton("$preset", uiState.gridPointCount == preset, LabCyan, { onGridPointCountChange(preset) }, "standing_grid_${preset}_chip", Modifier.weight(1f))
        }
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.wave_param_visual_gain), style = MaterialTheme.typography.bodySmall, color = LabTextSecondary)
        StandingChipButton(if (uiState.autoVisualScale) "Auto ON" else "Auto OFF", uiState.autoVisualScale, LabAmber, { onAutoScaleToggle(!uiState.autoVisualScale) }, "standing_auto_scale_toggle")
      }
      StandingSlider("Display amplification", String.format(Locale.US, "%.1f×", uiState.effectiveGainFactor), uiState.visualGain.toFloat(), WaveControlRanges.MIN_VISUAL_GAIN.toFloat()..WaveControlRanges.MAX_VISUAL_GAIN.toFloat(), LabAmber, "standing_visual_gain_slider") {
        onVisualGainChange(roundStandingTo(it.toDouble(), 0.5))
      }
    }
  }
}

@Composable
private fun StandingMetricCell(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.7f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
      Text(label, style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted, maxLines = 1)
      Text(value, style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold), color = valueColor, maxLines = 1)
    }
  }
}

@Composable
private fun StandingChipButton(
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
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
      Text(label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), color = if (selected) accent else LabTextSecondary, maxLines = 1)
    }
  }
}

@Composable
private fun StandingSlider(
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
      Text(label, style = MaterialTheme.typography.bodySmall, color = LabTextSecondary)
      Text(valueText, style = MonoReadoutStyle.copy(fontSize = 10.sp), color = accentColor)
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

private fun formatStandingEnergy(value: Double): String {
  if (!value.isFinite()) return "—"
  return if (abs(value) < 1e-2 && value != 0.0) String.format(Locale.US, "%.2e J", value)
  else String.format(Locale.US, "%.4f J", value)
}

private fun roundStandingTo(value: Double, step: Double): Double = round(value / step) * step
