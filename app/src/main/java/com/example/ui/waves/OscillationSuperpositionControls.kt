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
import com.example.physics.waves.SuperpositionPeriodicity
import com.example.physics.waves.SuperpositionPhaseCase
import com.example.physics.waves.SuperpositionSnapshot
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

/** Displays live `(x, y, r, v)`, frequency ratio, phase difference, and periodicity classification. */
@Composable
fun OscillationSuperpositionMeasurementsCard(
  snapshot: SuperpositionSnapshot,
  modifier: Modifier = Modifier,
) {
  val a = snapshot.analysis
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w18_measurements_card"),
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
          text = String.format(Locale.US, "t = %.2f s", snapshot.timeSeconds),
          style = MonoReadoutStyle.copy(fontSize = 11.sp),
          color = LabTextSecondary,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W18MetricTile("x(t)", String.format(Locale.US, "%+.3f m", snapshot.xM), LabCyan, Modifier.weight(1f))
        W18MetricTile("y(t)", String.format(Locale.US, "%+.3f m", snapshot.yM), LabCoral, Modifier.weight(1f))
        W18MetricTile("r(t)", String.format(Locale.US, "%.3f m", snapshot.displacementMagnitudeM), LabEmerald, Modifier.weight(1f))
        W18MetricTile("v(t)", String.format(Locale.US, "%.2f m/s", snapshot.speedMPerS), LabTextPrimary, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W18MetricTile("ωₓ : ωᵧ", a.ratioLabel, LabViolet, Modifier.weight(1f))
        W18MetricTile(
          label = "Δφ = φᵧ − φₓ",
          value = String.format(Locale.US, "%+.0f°", a.phaseDifferenceRad * 180.0 / PI),
          accent = LabCyan,
          modifier = Modifier.weight(1f),
        )
        val periodText = when (a.periodicity) {
          SuperpositionPeriodicity.OPEN_QUASIPERIODIC -> stringResource(R.string.w18_period_open)
          SuperpositionPeriodicity.STATIC_POINT -> stringResource(R.string.w18_period_static)
          else -> a.closedPeriodSeconds?.let { String.format(Locale.US, "%.2f s", it) } ?: "—"
        }
        W18MetricTile(
          label = stringResource(R.string.w18_label_periodicity),
          value = periodText,
          accent = if (a.periodicity == SuperpositionPeriodicity.OPEN_QUASIPERIODIC) LabAmberSoft else LabEmerald,
          modifier = Modifier.weight(1f),
        )
      }

      val phaseNote = when (a.phaseCase) {
        SuperpositionPhaseCase.IN_PHASE -> stringResource(R.string.w18_phase_in_phase)
        SuperpositionPhaseCase.OPPOSITE_PHASE -> stringResource(R.string.w18_phase_opposite)
        SuperpositionPhaseCase.QUADRATURE -> stringResource(R.string.w18_phase_quadrature)
        SuperpositionPhaseCase.GENERAL -> stringResource(R.string.w18_phase_general)
        SuperpositionPhaseCase.NOT_APPLICABLE -> if (a.isClosed) {
          stringResource(R.string.w18_period_note_closed)
        } else {
          stringResource(R.string.w18_period_note_open)
        }
      }
      Text(text = phaseNote, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
    }
  }
}

/** Presets (`Line, Circle, Ellipse, Figure-8, 1:2, 2:3`), overlay toggles, and `Aₓ, Aᵧ, ωₓ, ωᵧ, φₓ, φᵧ` sliders. */
@Composable
fun OscillationSuperpositionControlsCard(
  uiState: OscillationSuperpositionUiState,
  onSelectPreset: (SuperpositionPreset) -> Unit,
  onAmplitudeXChange: (Double) -> Unit,
  onAmplitudeYChange: (Double) -> Unit,
  onOmegaXChange: (Double) -> Unit,
  onOmegaYChange: (Double) -> Unit,
  onPhaseXDegChange: (Double) -> Unit,
  onPhaseYDegChange: (Double) -> Unit,
  onToggleTrace: (Boolean) -> Unit,
  onToggleComponents: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = SuperpositionControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w18_parameters_card"),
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
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W18ToggleChip(stringResource(R.string.w18_toggle_trace), uiState.showTrace, "w18_toggle_trace") {
            onToggleTrace(!uiState.showTrace)
          }
          W18ToggleChip(stringResource(R.string.w18_toggle_components), uiState.showComponentOverlays, "w18_toggle_components") {
            onToggleComponents(!uiState.showComponentOverlays)
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W18PresetChip(stringResource(R.string.w18_preset_line), SuperpositionPreset.STRAIGHT_LINE.testTag, { onSelectPreset(SuperpositionPreset.STRAIGHT_LINE) }, Modifier.weight(1f))
          W18PresetChip(stringResource(R.string.w18_preset_circle), SuperpositionPreset.CIRCLE.testTag, { onSelectPreset(SuperpositionPreset.CIRCLE) }, Modifier.weight(1f))
          W18PresetChip(stringResource(R.string.w18_preset_ellipse), SuperpositionPreset.ELLIPSE.testTag, { onSelectPreset(SuperpositionPreset.ELLIPSE) }, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W18PresetChip(stringResource(R.string.w18_preset_fig8), SuperpositionPreset.FIGURE_EIGHT.testTag, { onSelectPreset(SuperpositionPreset.FIGURE_EIGHT) }, Modifier.weight(1f))
          W18PresetChip(stringResource(R.string.w18_preset_1_2), SuperpositionPreset.LISSAJOUS_1_2.testTag, { onSelectPreset(SuperpositionPreset.LISSAJOUS_1_2) }, Modifier.weight(1f))
          W18PresetChip(stringResource(R.string.w18_preset_2_3), SuperpositionPreset.LISSAJOUS_2_3.testTag, { onSelectPreset(SuperpositionPreset.LISSAJOUS_2_3) }, Modifier.weight(1f))
        }
      }

      uiState.errorMessage?.let { msg ->
        Text(text = msg, style = MaterialTheme.typography.bodySmall, color = LabDanger)
      }

      W18ParameterSlider("Aₓ (m)", uiState.amplitudeXM, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.05, LabCyan, "w18_slider_ax", onAmplitudeXChange)
      W18ParameterSlider("Aᵧ (m)", uiState.amplitudeYM, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.05, LabCoral, "w18_slider_ay", onAmplitudeYChange)
      W18ParameterSlider("ωₓ (rad/s)", uiState.omegaXRadPerS, r.MIN_OMEGA_RAD_PER_S, r.MAX_OMEGA_RAD_PER_S, 0.25, LabCyan, "w18_slider_wx", onOmegaXChange)
      W18ParameterSlider("ωᵧ (rad/s)", uiState.omegaYRadPerS, r.MIN_OMEGA_RAD_PER_S, r.MAX_OMEGA_RAD_PER_S, 0.25, LabCoral, "w18_slider_wy", onOmegaYChange)
      W18ParameterSlider("φₓ (°)", uiState.phaseXDeg, r.MIN_PHASE_DEG, r.MAX_PHASE_DEG, 5.0, LabCyan, "w18_slider_phix", onPhaseXDegChange)
      W18ParameterSlider("φᵧ (°)", uiState.phaseYDeg, r.MIN_PHASE_DEG, r.MAX_PHASE_DEG, 5.0, LabCoral, "w18_slider_phiy", onPhaseYDegChange)
    }
  }
}

/** Concise expandable learning section explaining equations, Lissajous formation, and collinear vs perpendicular superposition. */
@Composable
fun OscillationSuperpositionEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w18_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) {
        stringResource(R.string.cd_w18_equations_collapse)
      } else {
        stringResource(R.string.cd_w18_equations_expand)
      }
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w18_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w18_section_equations),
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
          W18EquationRow(
            stringResource(R.string.w18_eq_components_label),
            "x(t) = Aₓ sin(ωₓt + φₓ),  y(t) = Aᵧ sin(ωᵧt + φᵧ)\nr(t) = √(x² + y²),  Δφ = φᵧ − φₓ",
          )
          W18EquationRow(
            stringResource(R.string.w18_eq_equal_label),
            "Δφ = 0, ±π → straight line\nΔφ = ±π/2, Aₓ = Aᵧ → circle\nOther Δφ or Aₓ ≠ Aᵧ → ellipse",
          )
          W18EquationRow(
            stringResource(R.string.w18_eq_lissajous_label),
            "Rational ωₓ/ωᵧ = p/q → closed (T = 2πp/ωₓ)\nIrrational ωₓ/ωᵧ → non-closing quasiperiodic",
          )
          Text(
            text = stringResource(R.string.w18_concepts_body),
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
private fun W18ToggleChip(
  label: String,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(999.dp),
    color = if (selected) LabCyanContainer else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = Modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (selected) LabCyan else LabTextSecondary,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun W18PresetChip(
  label: String,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W18MetricTile(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = LabTextMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = value,
        style = MonoReadoutStyle.copy(fontSize = 11.sp),
        color = accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W18ParameterSlider(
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
private fun W18EquationRow(label: String, formula: String) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(
        text = formula,
        style = MonoReadoutStyle.copy(fontSize = 11.sp, lineHeight = 16.sp),
        color = LabTextPrimary,
      )
    }
  }
}
