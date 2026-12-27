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
import kotlin.math.roundToInt

/** Live SI telemetry card for reinforced amplitude, 4I₀ enhancement, bright-fringe position, and spacing comparison. */
@Composable
fun ConstructiveMeasurementsCard(
  uiState: ConstructiveInterferenceUiState,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w33_measurements_card"),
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
          text = uiState.alignmentState.label,
          style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
          color = LabEmerald,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W33MetricTile("Aᵣ actual", String.format(Locale.US, "%.2f m", uiState.actualResultantAmplitudeM), LabEmerald, Modifier.weight(1f))
        W33MetricTile("A₁ + A₂", String.format(Locale.US, "%.2f m", uiState.idealMaxAmplitudeM), LabCyan, Modifier.weight(1f))
        W33MetricTile(
          label = "I / I₀ (eq A)",
          value = uiState.equalAmplitudeFactorOverI0?.let { String.format(Locale.US, "%.2f×", it) } ?: "Unequal",
          accent = LabAmberSoft,
          modifier = Modifier.weight(1f),
        )
        W33MetricTile("I / (I₁+I₂)", String.format(Locale.US, "%.2f×", uiState.enhancementOverIncoherent), LabViolet, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W33MetricTile("δφ slip", String.format(Locale.US, "%+.0f°", uiState.wrappedPhaseErrorDeg), LabAmberSoft, Modifier.weight(1f))
        W33MetricTile(
          label = "y_m (m=${uiState.targetOrderM})",
          value = uiState.selectedFringe?.let { String.format(Locale.US, "%+.1f m", it.screenPositionYM) } ?: "Out",
          accent = LabEmerald,
          modifier = Modifier.weight(1f),
        )
        W33MetricTile(
          label = "Δy ≈ λL/d",
          value = uiState.smallAngleFringeSpacingM?.let { String.format(Locale.US, "%.2f m", it) } ?: "∞",
          accent = LabTextPrimary,
          modifier = Modifier.weight(1f),
        )
        W33MetricTile("I actual", String.format(Locale.US, "%.2f", uiState.actualIntensity), LabCyan, Modifier.weight(1f))
      }

      if (uiState.showComparison) {
        val cmp = uiState.spacingComparison
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = LabSurfaceContainer,
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier.fillMaxWidth().testTag("w33_comparison_strip"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = String.format(
                Locale.US,
                "Bright Δy: ref %.2f m → cur %.2f m  (%s)",
                cmp.referenceFringeSpacingM ?: 0.0,
                cmp.primaryFringeSpacingM ?: 0.0,
                if (uiState.isFarFieldSmallAngleValid) "far-field" else "wide θ",
              ),
              style = MonoReadoutStyle.copy(fontSize = 10.sp),
              color = LabTextSecondary,
              modifier = Modifier.weight(1f),
            )
            Text(
              text = cmp.spacingRatio?.let { String.format(Locale.US, "%.2f×", it) } ?: "—",
              style = MonoReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
              color = LabAmberSoft,
            )
          }
        }
      }
    }
  }
}

/** Interactive controls for presets, phase alignment `δφ`, order `m`, `λ`, `d`, `L`, `A₁`, `A₂`, and coherence. */
@Composable
fun ConstructiveControlsCard(
  uiState: ConstructiveInterferenceUiState,
  onSelectPreset: (ConstructivePreset) -> Unit,
  onPhaseErrorChange: (Double) -> Unit,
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
  val r = ConstructiveControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w33_controls_card"),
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

      // 3x2 presets
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W33Chip(stringResource(R.string.w33_preset_perfect), false, { onSelectPreset(ConstructivePreset.PERFECT_EQUAL) }, ConstructivePreset.PERFECT_EQUAL.testTag, Modifier.weight(1f))
        W33Chip(stringResource(R.string.w33_preset_partial), false, { onSelectPreset(ConstructivePreset.PARTIAL_SLIP) }, ConstructivePreset.PARTIAL_SLIP.testTag, Modifier.weight(1f))
        W33Chip(stringResource(R.string.w33_preset_unequal), false, { onSelectPreset(ConstructivePreset.UNEQUAL_EXACT) }, ConstructivePreset.UNEQUAL_EXACT.testTag, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W33Chip(stringResource(R.string.w33_preset_order1), false, { onSelectPreset(ConstructivePreset.FIRST_ORDER) }, ConstructivePreset.FIRST_ORDER.testTag, Modifier.weight(1f))
        W33Chip(stringResource(R.string.w33_preset_wide), false, { onSelectPreset(ConstructivePreset.WIDE_SPACING) }, ConstructivePreset.WIDE_SPACING.testTag, Modifier.weight(1f))
        W33Chip(stringResource(R.string.w33_preset_incoherent), false, { onSelectPreset(ConstructivePreset.INCOHERENT) }, ConstructivePreset.INCOHERENT.testTag, Modifier.weight(1f))
      }

      W33Slider("Phase deviation δφ (0° = exact)", String.format(Locale.US, "%+.0f°", uiState.phaseErrorDeg), uiState.phaseErrorDeg.toFloat(), r.MIN_PHASE_ERROR_DEG.toFloat()..r.MAX_PHASE_ERROR_DEG.toFloat(), { onPhaseErrorChange(round(it / 5.0) * 5.0) }, "w33_slider_phase_error")
      W33Slider("Target order m (Δr = mλ)", "m = ${uiState.targetOrderM}", uiState.targetOrderM.toFloat(), r.MIN_ORDER_M.toFloat()..r.MAX_ORDER_M.toFloat(), { onOrderChange(it.roundToInt()) }, "w33_slider_order")
      W33Slider("Wavelength λ", String.format(Locale.US, "%.2f m", uiState.wavelengthM), uiState.wavelengthM.toFloat(), r.MIN_WAVELENGTH_M.toFloat()..r.MAX_WAVELENGTH_M.toFloat(), { onWavelengthChange(round(it * 20.0) / 20.0) }, "w33_slider_wavelength")
      W33Slider("Source separation d", String.format(Locale.US, "%.2f m", uiState.sourceSeparationM), uiState.sourceSeparationM.toFloat(), r.MIN_SEPARATION_M.toFloat()..r.MAX_SEPARATION_M.toFloat(), { onSeparationChange(round(it * 20.0) / 20.0) }, "w33_slider_separation")
      W33Slider("Observation distance L", String.format(Locale.US, "%.1f m", uiState.screenDistanceM), uiState.screenDistanceM.toFloat(), r.MIN_SCREEN_DISTANCE_M.toFloat()..r.MAX_SCREEN_DISTANCE_M.toFloat(), { onDistanceChange(round(it.toDouble())) }, "w33_slider_distance")
      W33Slider("Amplitude A₁", String.format(Locale.US, "%.2f m", uiState.amplitude1M), uiState.amplitude1M.toFloat(), r.MIN_AMPLITUDE_M.toFloat()..r.MAX_AMPLITUDE_M.toFloat(), { onAmplitude1Change(round(it * 20.0) / 20.0) }, "w33_slider_a1")
      W33Slider("Amplitude A₂", String.format(Locale.US, "%.2f m", uiState.amplitude2M), uiState.amplitude2M.toFloat(), r.MIN_AMPLITUDE_M.toFloat()..r.MAX_AMPLITUDE_M.toFloat(), { onAmplitude2Change(round(it * 20.0) / 20.0) }, "w33_slider_a2")

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W33Chip(if (uiState.isCoherent) "Coherent ON" else "Incoherent", uiState.isCoherent, onToggleCoherent, "w33_toggle_coherent", Modifier.weight(1f))
        W33Chip(if (uiState.showComparison) "Ref Δy ON" else "Ref Δy OFF", uiState.showComparison, onToggleComparison, "w33_toggle_compare", Modifier.weight(1f))
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(stringResource(R.string.w20_label_speed), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
        listOf(0.5, 1.0, 1.5).forEach { speed ->
          W33Chip(
            label = String.format(Locale.US, "%.1f×", speed),
            selected = abs(uiState.playbackSpeed - speed) < 0.05,
            onClick = { onPlaybackSpeedChange(speed) },
            testTag = "w33_speed_${speed.toString().replace('.', '_')}",
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

/** Collapsible learning card summarizing constructive conditions, 4I₀ enhancement, coherence, and worked example. */
@Composable
fun ConstructiveEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val toggleDesc = stringResource(
    if (expanded) R.string.cd_w33_equations_collapse else R.string.cd_w33_equations_expand,
  )
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w33_equations_card"),
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = toggleDesc }
          .testTag("w33_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w33_section_equations),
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
          modifier = Modifier.padding(bottom = 10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          W33EquationRow(
            label = stringResource(R.string.w33_eq_condition_label),
            formula = "Δφ = 2mπ  ⇔  Δr = mλ  →  Aᵣ = A₁ + A₂  (2A if equal)",
            color = LabEmerald,
          )
          W33EquationRow(
            label = stringResource(R.string.w33_eq_intensity_label),
            formula = "I_max = (A₁+A₂)² = 4I₀ (eq A)  |  Δy ≈ λL/d (L ≫ d)",
            color = LabCyan,
          )
          Text(
            text = stringResource(R.string.w33_concepts_body),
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
private fun W33MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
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
private fun W33Chip(label: String, selected: Boolean, onClick: () -> Unit, testTag: String, modifier: Modifier = Modifier) {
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
private fun W33Slider(label: String, valueText: String, value: Float, valueRange: ClosedFloatingPointRange<Float>, onValueChange: (Float) -> Unit, testTag: String) {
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
private fun W33EquationRow(label: String, formula: String, color: Color) {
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
