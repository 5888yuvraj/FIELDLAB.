package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.FrequencySweepResult
import com.example.physics.waves.MAX_FREQUENCY_SWEEP_SAMPLES
import com.example.physics.waves.ResonancePeakResult
import com.example.physics.waves.SteadyStateResponse
import com.example.physics.waves.SweepSpacing
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabCyanContainer
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabOnAccent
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

/**
 * Expandable/collapsible **Resonance & Frequency Response** panel embedded inside the
 * Forced Oscillation screen.
 *
 * Uses Stage 6E [ResonancePeakResult] directly for classification and keeps existing forced
 * simulation playback untouched whether open or collapsed.
 */
@Composable
fun FrequencyResponsePanelCard(
  uiState: FrequencyResponseUiState,
  onToggleExpanded: () -> Unit,
  onMinFrequencyChange: (String) -> Unit,
  onMaxFrequencyChange: (String) -> Unit,
  onSampleCountChange: (String) -> Unit,
  onSpacingChange: (SweepSpacing) -> Unit,
  onAnalyze: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, if (uiState.isOutdated) LabAmber.copy(alpha = 0.6f) else LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("freq_response_panel"),
  ) {
    Column {
      // Collapsible header (≥ 48.dp touch target)
      Surface(
        onClick = onToggleExpanded,
        color = LabSurfaceElevated.copy(alpha = 0.7f),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("freq_response_header_toggle"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
          ) {
            Text(
              text = stringResource(R.string.freq_panel_title),
              style = MaterialTheme.typography.titleSmall,
              color = LabTextPrimary,
            )
            if (uiState.isOutdated) {
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = LabAmber.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, LabAmber.copy(alpha = 0.6f)),
                modifier = Modifier.testTag("freq_response_outdated_badge"),
              ) {
                Text(
                  text = "OUTDATED",
                  style = MonoReadoutStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.SemiBold),
                  color = LabAmber,
                  modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                )
              }
            }
          }
          Icon(
            imageVector = if (uiState.isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = stringResource(
              if (uiState.isExpanded) R.string.cd_freq_collapse else R.string.cd_freq_expand,
            ),
            tint = LabTextSecondary,
          )
        }
      }

      if (uiState.isExpanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Source physical parameters banner clearly identifying sweep force amplitude F₀
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = LabSurfaceContainer,
            border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.8f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = String.format(
                  Locale.US,
                  "m=%.2f kg • k=%.1f N/m • b=%.1f",
                  uiState.sourceKey.massKg,
                  uiState.sourceKey.springConstantNPerM,
                  uiState.sourceKey.dampingCoefficient,
                ),
                style = MonoReadoutStyle.copy(fontSize = 9.sp),
                color = LabTextSecondary,
              )
              Text(
                text = String.format(Locale.US, "F₀ = %.1f N", uiState.sourceKey.forceAmplitudeN),
                style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = LabCoral,
                modifier = Modifier.testTag("freq_response_source_force"),
              )
            }
          }

          // Spacing toggle (Linear | Logarithmic)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            SpacingChip(
              label = stringResource(R.string.freq_spacing_linear),
              selected = uiState.spacing == SweepSpacing.LINEAR,
              onClick = { onSpacingChange(SweepSpacing.LINEAR) },
              testTag = "freq_spacing_linear",
              modifier = Modifier.weight(1f),
            )
            SpacingChip(
              label = stringResource(R.string.freq_spacing_log),
              selected = uiState.spacing == SweepSpacing.LOGARITHMIC,
              onClick = { onSpacingChange(SweepSpacing.LOGARITHMIC) },
              testTag = "freq_spacing_log",
              modifier = Modifier.weight(1f),
            )
          }

          // Min ω, Max ω, Sample Count inputs
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = uiState.minFrequencyInput,
              onValueChange = onMinFrequencyChange,
              label = { Text("Min ω", fontSize = 11.sp) },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              textStyle = MonoReadoutStyle.copy(fontSize = 12.sp, color = LabTextPrimary),
              modifier = Modifier
                .weight(1f)
                .testTag("freq_min_input"),
            )
            OutlinedTextField(
              value = uiState.maxFrequencyInput,
              onValueChange = onMaxFrequencyChange,
              label = { Text("Max ω", fontSize = 11.sp) },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              textStyle = MonoReadoutStyle.copy(fontSize = 12.sp, color = LabTextPrimary),
              modifier = Modifier
                .weight(1f)
                .testTag("freq_max_input"),
            )
            OutlinedTextField(
              value = uiState.sampleCountInput,
              onValueChange = onSampleCountChange,
              label = { Text("N", fontSize = 11.sp) },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              textStyle = MonoReadoutStyle.copy(fontSize = 12.sp, color = LabTextPrimary),
              modifier = Modifier
                .weight(0.85f)
                .testTag("freq_samples_input"),
            )
          }

          Text(
            text = stringResource(R.string.freq_sweep_hint, MAX_FREQUENCY_SWEEP_SAMPLES),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )

          // Explicit Analyze button (never recalculates automatically on keystrokes)
          Surface(
            onClick = onAnalyze,
            shape = RoundedCornerShape(10.dp),
            color = LabCyan,
            border = BorderStroke(1.dp, LabCyan),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("freq_analyze_button"),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier.padding(vertical = 10.dp),
            ) {
              Text(
                text = stringResource(R.string.freq_action_analyze),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = LabOnAccent,
              )
            }
          }

          if (uiState.errorMessage != null) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = LabDanger.copy(alpha = 0.14f),
              border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.6f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("freq_error_banner"),
            ) {
              Text(
                text = uiState.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = LabDanger,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }

          if (uiState.isOutdated) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = LabAmber.copy(alpha = 0.12f),
              border = BorderStroke(1.dp, LabAmber.copy(alpha = 0.55f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("freq_response_outdated_banner"),
            ) {
              Text(
                text = stringResource(R.string.freq_outdated_notice),
                style = MaterialTheme.typography.bodySmall,
                color = LabAmber,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }

          val result = uiState.lastResult
          if (result == null) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = LabSurfaceContainer,
              border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.6f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("freq_empty_state"),
            ) {
              Text(
                text = stringResource(R.string.freq_empty_prompt),
                style = MaterialTheme.typography.bodySmall,
                color = LabTextSecondary,
                modifier = Modifier.padding(12.dp),
              )
            }
          } else {
            ResonanceClassificationCard(result = result)
            FrequencySummaryMetrics(
              result = result,
              currentDrivingPoint = uiState.currentDrivingPoint,
            )
            FrequencyAmplitudeGraphCard(
              result = result,
              currentDrivingPoint = uiState.currentDrivingPoint,
            )
            FrequencyPhaseGraphCard(
              result = result,
              currentDrivingPoint = uiState.currentDrivingPoint,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SpacingChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(9.dp),
    color = if (selected) LabCyanContainer else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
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
        color = if (selected) LabCyan else LabTextSecondary,
      )
    }
  }
}

/** Displays Stage 6E's structured [ResonancePeakResult] without duplicating any classification logic. */
@Composable
private fun ResonanceClassificationCard(
  result: FrequencySweepResult,
) {
  val summary = result.analyticalResonance
  val accent: Color
  val title: String
  val detail: String

  when (val peak = summary.result) {
    is ResonancePeakResult.NonzeroPeak -> {
      accent = LabViolet
      title = stringResource(R.string.freq_class_nonzero_title)
      detail = String.format(
        Locale.US,
        "Theoretical peak at ω_r = %.3f rad/s (%.3f Hz), A_r = %.3f m, δ = %.3f rad.",
        peak.resonanceFrequency,
        peak.resonanceFrequency / (2.0 * PI),
        peak.peakAmplitude,
        peak.phaseLagRadians,
      )
    }
    is ResonancePeakResult.MaxAtZeroFrequency -> {
      accent = LabAmber
      title = stringResource(R.string.freq_class_dc_title)
      detail = String.format(
        Locale.US,
        "No nonzero-frequency displacement peak exists. Maximum is at ω = 0 rad/s (A₀ = %.3f m).",
        peak.staticAmplitude,
      )
    }
    is ResonancePeakResult.UndampedUnbounded -> {
      accent = LabDanger
      title = stringResource(R.string.freq_class_unbounded_title)
      detail = String.format(
        Locale.US,
        "Singular undamped resonance at ω₀ = %.3f rad/s (%.3f Hz): no finite steady-state amplitude exists.",
        peak.naturalFrequency,
        peak.naturalFrequency / (2.0 * PI),
      )
    }
    is ResonancePeakResult.ZeroForce -> {
      accent = LabCyan
      title = stringResource(R.string.freq_class_zero_force_title)
      detail = stringResource(R.string.freq_class_zero_force_desc)
    }
  }

  Surface(
    shape = RoundedCornerShape(10.dp),
    color = accent.copy(alpha = 0.10f),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("freq_resonance_classification"),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(accent),
        )
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
          color = accent,
        )
      }
      Text(
        text = detail,
        style = MaterialTheme.typography.bodySmall,
        color = LabTextSecondary,
      )
    }
  }
}

@Composable
private fun FrequencySummaryMetrics(
  result: FrequencySweepResult,
  currentDrivingPoint: CurrentFrequencyPoint?,
) {
  val summary = result.analyticalResonance
  val f0Hz = summary.naturalFrequency / (2.0 * PI)
  val sampledMax = result.sampledMaximum
  val sampledAmp = (sampledMax?.response as? SteadyStateResponse.Bounded)?.amplitude

  val theoreticalPeakOmegaText = when (val peak = summary.result) {
    is ResonancePeakResult.NonzeroPeak -> formatFreqSi(peak.resonanceFrequency, 3, "rad/s")
    is ResonancePeakResult.MaxAtZeroFrequency -> "0.000 rad/s"
    is ResonancePeakResult.UndampedUnbounded -> formatFreqSi(peak.naturalFrequency, 3, "rad/s")
    is ResonancePeakResult.ZeroForce -> "—"
  }
  val theoreticalPeakAmpText = when (val peak = summary.result) {
    is ResonancePeakResult.NonzeroPeak -> formatFreqSi(peak.peakAmplitude, 3, "m")
    is ResonancePeakResult.MaxAtZeroFrequency -> formatFreqSi(peak.staticAmplitude, 3, "m")
    is ResonancePeakResult.UndampedUnbounded -> "Unbounded"
    is ResonancePeakResult.ZeroForce -> "0.000 m"
  }

  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      FreqMetricCell("ω₀", formatFreqSi(summary.naturalFrequency, 2, "rad/s"), LabTextPrimary, Modifier.weight(1f))
      FreqMetricCell("f₀", formatFreqSi(f0Hz, 2, "Hz"), LabTextSecondary, Modifier.weight(1f))
      FreqMetricCell(
        "RATIO (ζ)",
        if (summary.dampingRatio.isFinite()) String.format(Locale.US, "%.3f", summary.dampingRatio) else "—",
        LabCyan,
        Modifier.weight(1f),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      FreqMetricCell(
        "THEORETICAL PEAK",
        theoreticalPeakOmegaText,
        LabViolet,
        Modifier.weight(1f),
        testTag = "freq_theoretical_peak_value",
      )
      FreqMetricCell("THEORETICAL A_p", theoreticalPeakAmpText, LabViolet, Modifier.weight(1f))
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      FreqMetricCell(
        "SAMPLED MAX ω",
        if (sampledMax != null) formatFreqSi(sampledMax.angularFrequency, 3, "rad/s") else "—",
        LabAmber,
        Modifier.weight(1f),
        testTag = "freq_sampled_max_value",
      )
      FreqMetricCell(
        "SAMPLED MAX A",
        if (sampledAmp != null) formatFreqSi(sampledAmp, 3, "m") else "—",
        LabAmber,
        Modifier.weight(1f),
      )
    }

    if (currentDrivingPoint != null) {
      val currText = when (val resp = currentDrivingPoint.response) {
        is SteadyStateResponse.Bounded -> String.format(
          Locale.US,
          "A=%.3f m • δ=%.2f rad",
          resp.amplitude,
          resp.phaseLagRadians,
        )
        is SteadyStateResponse.UnboundedResonance -> "Unbounded (singular)"
      }
      FreqMetricCell(
        label = String.format(Locale.US, "CURRENT DRIVE (ω = %.2f rad/s)", currentDrivingPoint.angularFrequency),
        value = currText,
        valueColor = LabCoral,
        modifier = Modifier.fillMaxWidth(),
        testTag = "freq_current_drive_value",
      )
    }
  }
}

@Composable
private fun FreqMetricCell(
  label: String,
  value: String,
  valueColor: Color,
  modifier: Modifier = Modifier,
  testTag: String? = null,
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.7f)),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
      verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
      Text(
        text = label,
        style = MonoReadoutStyle.copy(fontSize = 8.sp),
        color = LabTextMuted,
        maxLines = 1,
      )
      Text(
        text = value,
        style = MonoReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
        color = valueColor,
        maxLines = 1,
        modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier,
      )
    }
  }
}

private fun formatFreqSi(value: Double, decimals: Int, unit: String): String {
  if (!value.isFinite()) return "—"
  return String.format(Locale.US, "%.${decimals}f %s", value, unit)
}
