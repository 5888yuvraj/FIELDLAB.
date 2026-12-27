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
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.round

/** Live SI telemetry card for path difference, phase difference, amplitude vs intensity, and fringe spacing. */
@Composable
fun WaveInterferenceLabMeasurementsCard(
  uiState: WaveInterferenceLabUiState,
  modifier: Modifier = Modifier,
) {
  val probe = uiState.probeEvaluation
  val deltaPhiDeg = probe.wrappedPhaseDifferenceRad * 180.0 / PI

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w32_measurements_card"),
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
          text = if (uiState.isFarFieldSmallAngleValid) "Far-field Δy≈λL/d valid" else "Near-field / wide θ",
          style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
          color = if (uiState.isFarFieldSmallAngleValid) LabEmerald else LabAmberSoft,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W32MetricTile("Δr = r₂−r₁", String.format(Locale.US, "%+.2f m", probe.pathDifferenceM), LabCyan, Modifier.weight(1f))
        W32MetricTile("Δφ (wrap)", String.format(Locale.US, "%+.0f°", deltaPhiDeg), LabViolet, Modifier.weight(1f))
        W32MetricTile("A_R probe", String.format(Locale.US, "%.2f m", probe.resultantAmplitudeM), LabEmerald, Modifier.weight(1f))
        W32MetricTile(
          label = "I probe",
          value = String.format(Locale.US, "%.2f", uiState.coherentProbeIntensity),
          accent = if (uiState.isCoherent) LabCyan else LabAmberSoft,
          modifier = Modifier.weight(1f),
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W32MetricTile(
          label = "I_min (A₁−A₂)²",
          value = String.format(Locale.US, "%.2f", uiState.minIntensity),
          accent = if (uiState.minIntensity > 1e-4) LabAmberSoft else LabEmerald,
          modifier = Modifier.weight(1f),
        )
        W32MetricTile("I_inc = I₁+I₂", String.format(Locale.US, "%.2f", uiState.incoherentIntensity), LabViolet, Modifier.weight(1f))
        W32MetricTile(
          label = "Δy ≈ λL/d",
          value = uiState.smallAngleFringeSpacingM?.let { String.format(Locale.US, "%.2f m", it) } ?: "∞",
          accent = LabTextPrimary,
          modifier = Modifier.weight(1f),
        )
        W32MetricTile("Order Δr/λ", String.format(Locale.US, "%+.2f", probe.orderM), LabCoral, Modifier.weight(1f))
      }

      if (uiState.showSpacingComparison) {
        val cmp = uiState.spacingComparison
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = LabSurfaceContainer,
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier.fillMaxWidth().testTag("w32_comparison_strip"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = String.format(
                Locale.US,
                "Fringe Δy: ref %.2f m → cur %.2f m  (L=%.0f m)",
                cmp.referenceFringeSpacingM ?: 0.0,
                cmp.primaryFringeSpacingM ?: 0.0,
                uiState.screenDistanceM,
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

/** Interactive controls for presets, wavelength, source separation, phase, amplitudes, probe, and coherence. */
@Composable
fun WaveInterferenceLabControlsCard(
  uiState: WaveInterferenceLabUiState,
  onSelectPreset: (WaveInterferenceLabPreset) -> Unit,
  onWavelengthChange: (Double) -> Unit,
  onSeparationChange: (Double) -> Unit,
  onPhaseChange: (Double) -> Unit,
  onAmplitude1Change: (Double) -> Unit,
  onAmplitude2Change: (Double) -> Unit,
  onProbeYChange: (Double) -> Unit,
  onToggleCoherent: () -> Unit,
  onToggleComparison: () -> Unit,
  onPlaybackSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WaveInterferenceLabRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w32_controls_card"),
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

      // 3x2 presets grid
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W32Chip(stringResource(R.string.w32_preset_constructive), false, { onSelectPreset(WaveInterferenceLabPreset.CONSTRUCTIVE) }, WaveInterferenceLabPreset.CONSTRUCTIVE.testTag, Modifier.weight(1f))
        W32Chip(stringResource(R.string.w32_preset_destructive), false, { onSelectPreset(WaveInterferenceLabPreset.DESTRUCTIVE) }, WaveInterferenceLabPreset.DESTRUCTIVE.testTag, Modifier.weight(1f))
        W32Chip(stringResource(R.string.w32_preset_unequal), false, { onSelectPreset(WaveInterferenceLabPreset.UNEQUAL) }, WaveInterferenceLabPreset.UNEQUAL.testTag, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W32Chip(stringResource(R.string.w32_preset_drift), false, { onSelectPreset(WaveInterferenceLabPreset.CHANGING_PHASE) }, WaveInterferenceLabPreset.CHANGING_PHASE.testTag, Modifier.weight(1f))
        W32Chip(stringResource(R.string.w32_preset_incoherent), false, { onSelectPreset(WaveInterferenceLabPreset.INCOHERENT) }, WaveInterferenceLabPreset.INCOHERENT.testTag, Modifier.weight(1f))
        W32Chip(stringResource(R.string.w32_preset_wide), false, { onSelectPreset(WaveInterferenceLabPreset.WIDE_SPACING) }, WaveInterferenceLabPreset.WIDE_SPACING.testTag, Modifier.weight(1f))
      }

      W32Slider("Wavelength λ", String.format(Locale.US, "%.2f m", uiState.wavelengthM), uiState.wavelengthM.toFloat(), r.MIN_WAVELENGTH_M.toFloat()..r.MAX_WAVELENGTH_M.toFloat(), { onWavelengthChange(round(it * 20.0) / 20.0) }, "w32_slider_wavelength")
      W32Slider("Source separation d", String.format(Locale.US, "%.2f m", uiState.sourceSeparationM), uiState.sourceSeparationM.toFloat(), r.MIN_SEPARATION_M.toFloat()..r.MAX_SEPARATION_M.toFloat(), { onSeparationChange(round(it * 20.0) / 20.0) }, "w32_slider_separation")
      W32Slider("Relative phase φ₀", String.format(Locale.US, "%+.0f°", uiState.effectiveRelativePhaseDeg), uiState.relativePhaseDeg.toFloat(), r.MIN_PHASE_DEG.toFloat()..r.MAX_PHASE_DEG.toFloat(), { onPhaseChange(round(it / 5.0) * 5.0) }, "w32_slider_phase")
      W32Slider("Amplitude A₁", String.format(Locale.US, "%.2f m", uiState.amplitude1M), uiState.amplitude1M.toFloat(), r.MIN_AMPLITUDE_M.toFloat()..r.MAX_AMPLITUDE_M.toFloat(), { onAmplitude1Change(round(it * 20.0) / 20.0) }, "w32_slider_a1")
      W32Slider("Amplitude A₂", String.format(Locale.US, "%.2f m", uiState.amplitude2M), uiState.amplitude2M.toFloat(), r.MIN_AMPLITUDE_M.toFloat()..r.MAX_AMPLITUDE_M.toFloat(), { onAmplitude2Change(round(it * 20.0) / 20.0) }, "w32_slider_a2")
      W32Slider("Probe position y", String.format(Locale.US, "%+.2f m", uiState.observationYM), uiState.observationYM.toFloat(), r.MIN_PROBE_Y_M.toFloat()..r.MAX_PROBE_Y_M.toFloat(), { onProbeYChange(round(it * 10.0) / 10.0) }, "w32_slider_probe_y")

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W32Chip(
          label = if (uiState.isCoherent) "Coherent ON" else "Incoherent",
          selected = uiState.isCoherent,
          onClick = onToggleCoherent,
          testTag = "w32_toggle_coherent",
          modifier = Modifier.weight(1f),
        )
        W32Chip(
          label = if (uiState.showSpacingComparison) "Ref Δy ON" else "Ref Δy OFF",
          selected = uiState.showSpacingComparison,
          onClick = onToggleComparison,
          testTag = "w32_toggle_compare",
          modifier = Modifier.weight(1f),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = stringResource(R.string.w20_label_speed),
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary,
          modifier = Modifier.padding(end = 2.dp),
        )
        listOf(0.5, 1.0, 1.5).forEach { speed ->
          W32Chip(
            label = String.format(Locale.US, "%.1f×", speed),
            selected = abs(uiState.playbackSpeed - speed) < 0.05,
            onClick = { onPlaybackSpeedChange(speed) },
            testTag = "w32_speed_${speed.toString().replace('.', '_')}",
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

/** Collapsible learning card covering interference equations, coherence, assumptions, and worked example. */
@Composable
fun WaveInterferenceLabEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val toggleDesc = stringResource(
    if (expanded) R.string.cd_w32_equations_collapse else R.string.cd_w32_equations_expand,
  )
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w32_equations_card"),
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = toggleDesc }
          .testTag("w32_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w32_section_equations),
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
          W32EquationRow(
            label = stringResource(R.string.w32_eq_phase_amp_label),
            formula = "Δφ = 2πΔr/λ + φ₀,  A = √(A₁² + A₂² + 2A₁A₂cosΔφ)",
            color = LabCyan,
          )
          W32EquationRow(
            label = stringResource(R.string.w32_eq_intensity_label),
            formula = "I = I₁ + I₂ + 2√(I₁I₂)cosΔφ  (equal A: 4I₀cos²(Δφ/2))",
            color = LabEmerald,
          )
          W32EquationRow(
            label = stringResource(R.string.w32_eq_fringe_label),
            formula = "Max: Δr = mλ  |  Min: Δr = (m+½)λ  |  Δy ≈ λL/d",
            color = LabAmberSoft,
          )
          Text(
            text = stringResource(R.string.w32_concepts_body),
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
private fun W32MetricTile(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = LabTextMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        fontSize = 9.5.sp,
      )
      Text(
        text = value,
        style = MonoReadoutStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
        color = accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W32Chip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) LabCyan.copy(alpha = 0.16f) else LabSurfaceContainer,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = modifier
      .heightIn(min = 48.dp)
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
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
private fun W32Slider(
  label: String,
  valueText: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  testTag: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
      Text(valueText, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = LabCyan)
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = valueRange,
      colors = SliderDefaults.colors(
        thumbColor = LabCyan,
        activeTrackColor = LabCyan,
        inactiveTrackColor = LabSurfaceElevated,
      ),
      modifier = Modifier.fillMaxWidth().testTag(testTag),
    )
  }
}

@Composable
private fun W32EquationRow(
  label: String,
  formula: String,
  color: Color,
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(formula, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = color)
    }
  }
}
