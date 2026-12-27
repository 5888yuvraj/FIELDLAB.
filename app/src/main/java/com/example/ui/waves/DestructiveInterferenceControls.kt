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
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

/** Live SI telemetry card for residual amplitude, residual intensity, dark-fringe position, and equal-A comparison. */
@Composable
fun DestructiveMeasurementsCard(
  uiState: DestructiveInterferenceUiState,
  modifier: Modifier = Modifier,
) {
  val nullColor = if (uiState.actualResultantAmplitudeM <= 1e-4 && uiState.isCoherent) LabEmerald else LabAmberSoft

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w34_measurements_card"),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
          text = uiState.cancellationState.label,
          style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
          color = nullColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W34MetricTile("Aᵣ actual", String.format(Locale.US, "%.2f m", uiState.actualResultantAmplitudeM), nullColor, Modifier.weight(1f))
        W34MetricTile("|A₁ − A₂|", String.format(Locale.US, "%.2f m", uiState.idealMinResidualAmplitudeM), if (uiState.isEqualAmplitude) LabEmerald else LabAmberSoft, Modifier.weight(1f))
        W34MetricTile("I residual", String.format(Locale.US, "%.2f", uiState.actualIntensity), nullColor, Modifier.weight(1f))
        W34MetricTile("I_min floor", String.format(Locale.US, "%.2f", uiState.idealMinIntensity), if (uiState.idealMinIntensity > 1e-4) LabAmberSoft else LabEmerald, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W34MetricTile("δφ dev.", String.format(Locale.US, "%+.0f°", uiState.wrappedDeviationDeg), LabCoral, Modifier.weight(1f))
        W34MetricTile(
          label = "y_m (m=${uiState.targetOrderM})",
          value = uiState.selectedFringe?.let { String.format(Locale.US, "%+.1f m", it.screenPositionYM) } ?: "Out",
          accent = LabCoral,
          modifier = Modifier.weight(1f),
        )
        W34MetricTile(
          label = "Δy ≈ λL/d",
          value = uiState.smallAngleFringeSpacingM?.let { String.format(Locale.US, "%.2f m", it) } ?: "∞",
          accent = LabTextPrimary,
          modifier = Modifier.weight(1f),
        )
        W34MetricTile("I₁ + I₂", String.format(Locale.US, "%.2f", uiState.incoherentBaselineIntensity), LabCyan, Modifier.weight(1f))
      }

      if (uiState.showEqualComparison) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = LabSurfaceContainer,
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier.fillMaxWidth().testTag("w34_comparison_strip"),
        ) {
          val text = if (uiState.isEqualAmplitude) {
            "Equal A₁ = A₂: complete null I_min = 0 possible at exact opposition."
          } else {
            String.format(
              Locale.US,
              "Unequal A₁≠A₂: cannot reach 0 — minimum is |A₁−A₂| = %.2f m (I_min = %.2f).",
              uiState.idealMinResidualAmplitudeM,
              uiState.idealMinIntensity,
            )
          }
          Text(
            text = text,
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = if (uiState.isEqualAmplitude) LabEmerald else LabAmberSoft,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
          )
        }
      }
    }
  }
}

/** Interactive controls for presets, phase deviation `δφ`, order `m`, `λ`, `d`, `L`, `A₁`, `A₂`, and coherence. */
@Composable
fun DestructiveControlsCard(
  uiState: DestructiveInterferenceUiState,
  onSelectPreset: (DestructivePreset) -> Unit,
  onPhaseDeviationChange: (Double) -> Unit,
  onOrderChange: (Int) -> Unit,
  onWavelengthChange: (Double) -> Unit,
  onSeparationChange: (Double) -> Unit,
  onDistanceChange: (Double) -> Unit,
  onAmplitude1Change: (Double) -> Unit,
  onAmplitude2Change: (Double) -> Unit,
  onToggleCoherent: () -> Unit,
  onToggleComparison: () -> Unit,
  onPlaybackSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = DestructiveControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w34_controls_card"),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = stringResource(R.string.pendulum_section_parameters),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.SemiBold,
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W34Chip(stringResource(R.string.w34_preset_complete), false, { onSelectPreset(DestructivePreset.COMPLETE) }, DestructivePreset.COMPLETE.testTag, Modifier.weight(1f))
        W34Chip(stringResource(R.string.w34_preset_unequal), false, { onSelectPreset(DestructivePreset.UNEQUAL) }, DestructivePreset.UNEQUAL.testTag, Modifier.weight(1f))
        W34Chip(stringResource(R.string.w34_preset_partial), false, { onSelectPreset(DestructivePreset.PARTIAL) }, DestructivePreset.PARTIAL.testTag, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W34Chip(stringResource(R.string.w34_preset_order1), false, { onSelectPreset(DestructivePreset.FIRST_ORDER) }, DestructivePreset.FIRST_ORDER.testTag, Modifier.weight(1f))
        W34Chip(stringResource(R.string.w34_preset_wide), false, { onSelectPreset(DestructivePreset.WIDE_SPACING) }, DestructivePreset.WIDE_SPACING.testTag, Modifier.weight(1f))
        W34Chip(stringResource(R.string.w34_preset_incoherent), false, { onSelectPreset(DestructivePreset.INCOHERENT) }, DestructivePreset.INCOHERENT.testTag, Modifier.weight(1f))
      }

      W34Slider("Phase deviation δφ (0° = exact π)", String.format(Locale.US, "%+.0f°", uiState.phaseDeviationDeg), uiState.phaseDeviationDeg.toFloat(), r.MIN_PHASE_DEV_DEG.toFloat()..r.MAX_PHASE_DEV_DEG.toFloat(), { onPhaseDeviationChange(round(it / 5.0) * 5.0) }, "w34_slider_phase_dev")
      W34Slider("Dark order m (Δr = (m+½)λ)", "m = ${uiState.targetOrderM}", uiState.targetOrderM.toFloat(), r.MIN_ORDER_M.toFloat()..r.MAX_ORDER_M.toFloat(), { onOrderChange(it.roundToInt()) }, "w34_slider_order")
      W34Slider("Wavelength λ", String.format(Locale.US, "%.2f m", uiState.wavelengthM), uiState.wavelengthM.toFloat(), r.MIN_WAVELENGTH_M.toFloat()..r.MAX_WAVELENGTH_M.toFloat(), { onWavelengthChange(round(it * 20.0) / 20.0) }, "w34_slider_wavelength")
      W34Slider("Source separation d", String.format(Locale.US, "%.2f m", uiState.sourceSeparationM), uiState.sourceSeparationM.toFloat(), r.MIN_SEPARATION_M.toFloat()..r.MAX_SEPARATION_M.toFloat(), { onSeparationChange(round(it * 20.0) / 20.0) }, "w34_slider_separation")
      W34Slider("Observation distance L", String.format(Locale.US, "%.1f m", uiState.screenDistanceM), uiState.screenDistanceM.toFloat(), r.MIN_SCREEN_DISTANCE_M.toFloat()..r.MAX_SCREEN_DISTANCE_M.toFloat(), { onDistanceChange(round(it.toDouble())) }, "w34_slider_distance")
      W34Slider("Amplitude A₁", String.format(Locale.US, "%.2f m", uiState.amplitude1M), uiState.amplitude1M.toFloat(), r.MIN_AMPLITUDE_M.toFloat()..r.MAX_AMPLITUDE_M.toFloat(), { onAmplitude1Change(round(it * 20.0) / 20.0) }, "w34_slider_a1")
      W34Slider("Amplitude A₂", String.format(Locale.US, "%.2f m", uiState.amplitude2M), uiState.amplitude2M.toFloat(), r.MIN_AMPLITUDE_M.toFloat()..r.MAX_AMPLITUDE_M.toFloat(), { onAmplitude2Change(round(it * 20.0) / 20.0) }, "w34_slider_a2")

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W34Chip(if (uiState.isCoherent) "Coherent ON" else "Incoherent", uiState.isCoherent, onToggleCoherent, "w34_toggle_coherent", Modifier.weight(1f))
        W34Chip(if (uiState.showEqualComparison) "Eq-A Cmp ON" else "Eq-A Cmp OFF", uiState.showEqualComparison, onToggleComparison, "w34_toggle_compare", Modifier.weight(1f))
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(stringResource(R.string.w20_label_speed), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
        listOf(0.5, 1.0, 1.5).forEach { speed ->
          W34Chip(
            label = String.format(Locale.US, "%.1f×", speed),
            selected = abs(uiState.playbackSpeed - speed) < 0.05,
            onClick = { onPlaybackSpeedChange(speed) },
            testTag = "w34_speed_${speed.toString().replace('.', '_')}",
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

/** Collapsible learning card covering destructive conditions, residual intensity, energy redistribution, and worked example. */
@Composable
fun DestructiveEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val toggleDesc = stringResource(
    if (expanded) R.string.cd_w34_equations_collapse else R.string.cd_w34_equations_expand,
  )
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w34_equations_card"),
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = toggleDesc }
          .testTag("w34_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w34_section_equations),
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
        Column(modifier = Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          W34EquationRow(
            label = stringResource(R.string.w34_eq_condition_label),
            formula = "Δφ = (2m+1)π  ⇔  Δr = (m+½)λ  →  Aᵣ = |A₁ − A₂|",
            color = LabCoral,
          )
          W34EquationRow(
            label = stringResource(R.string.w34_eq_intensity_label),
            formula = "I_min = (A₁−A₂)²  (0 only if A₁ = A₂)  |  Δy ≈ λL/d",
            color = LabAmberSoft,
          )
          Text(
            text = stringResource(R.string.w34_concepts_body),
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
private fun W34MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 9.5.sp)
      Text(value, style = MonoReadoutStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W34Chip(label: String, selected: Boolean, onClick: () -> Unit, testTag: String, modifier: Modifier = Modifier) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) LabCyan.copy(alpha = 0.16f) else LabSurfaceContainer,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (selected) LabCyan else LabTextPrimary,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W34Slider(label: String, valueText: String, value: Float, valueRange: ClosedFloatingPointRange<Float>, onValueChange: (Float) -> Unit, testTag: String) {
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
private fun W34EquationRow(label: String, formula: String, color: Color) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(formula, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = color)
    }
  }
}
