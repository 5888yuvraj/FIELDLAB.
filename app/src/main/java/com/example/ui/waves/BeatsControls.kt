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
import com.example.physics.waves.BeatsInterferenceState
import com.example.physics.waves.BeatsRegime
import com.example.physics.waves.BeatsSnapshot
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

/** Displays live beat metrics, interference state, modulation depth, and equal vs unequal amplitude callout. */
@Composable
fun BeatsMeasurementsCard(
  snapshot: BeatsSnapshot,
  modifier: Modifier = Modifier,
) {
  val a = snapshot.analysis
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w19_measurements_card"),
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
        val (statusText, statusColor) = when {
          a.regime == BeatsRegime.IDENTICAL_FREQUENCY -> stringResource(R.string.w19_state_no_beats) to LabTextSecondary
          a.regime == BeatsRegime.ZERO_SIGNAL -> stringResource(R.string.w19_state_zero) to LabTextMuted
          a.regime == BeatsRegime.SINGLE_TONE -> stringResource(R.string.w19_state_single) to LabTextSecondary
          snapshot.interferenceState == BeatsInterferenceState.CONSTRUCTIVE -> stringResource(R.string.w19_state_constructive) to LabEmerald
          snapshot.interferenceState == BeatsInterferenceState.DESTRUCTIVE -> stringResource(R.string.w19_state_destructive) to LabCoral
          else -> stringResource(R.string.w19_state_intermediate) to LabAmberSoft
        }
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = statusColor.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
        ) {
          Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall,
            color = statusColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          )
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W19MetricTile("x(t)", String.format(Locale.US, "%+.3f m", snapshot.resultantXM), LabEmerald, Modifier.weight(1f))
        W19MetricTile("A_env(t)", String.format(Locale.US, "%.3f m", snapshot.envelopeAmplitudeM), LabAmberSoft, Modifier.weight(1f))
        W19MetricTile("f_beat", String.format(Locale.US, "%.2f Hz", a.beatFrequencyHz), LabAmberSoft, Modifier.weight(1f))
        W19MetricTile("Mod Depth", String.format(Locale.US, "%.0f%%", a.modulationDepth * 100.0), LabViolet, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W19MetricTile("Δf = f₁−f₂", String.format(Locale.US, "%+.2f Hz", a.frequencyDifferenceHz), LabCyan, Modifier.weight(1f))
        W19MetricTile("|Δω|/2", String.format(Locale.US, "%.2f r/s", a.envelopeAngularRateRadPerS), LabViolet, Modifier.weight(1f))
        W19MetricTile("A_max / A_min", String.format(Locale.US, "%.2f / %.2f", a.envelopeMaxM, a.envelopeMinM), LabTextPrimary, Modifier.weight(1f))
      }

      // Equal vs unequal amplitude factorization indicator
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = LabSurfaceContainer,
        border = BorderStroke(1.dp, if (a.isEqualAmplitude) LabViolet.copy(alpha = 0.45f) else LabAmberSoft.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = if (a.isEqualAmplitude) {
            stringResource(R.string.w19_compare_equal)
          } else {
            stringResource(R.string.w19_compare_unequal)
          },
          style = MaterialTheme.typography.labelSmall,
          color = if (a.isEqualAmplitude) LabViolet else LabAmberSoft,
          modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
        )
      }
    }
  }
}

/** 6 presets, envelope overlays, and `A₁, A₂, f₁ (Hz), f₂ (Hz), φ₁ (°), φ₂ (°)` sliders. */
@Composable
fun BeatsControlsCard(
  uiState: BeatsUiState,
  onSelectPreset: (BeatsPreset) -> Unit,
  onAmplitude1Change: (Double) -> Unit,
  onAmplitude2Change: (Double) -> Unit,
  onFrequency1Change: (Double) -> Unit,
  onFrequency2Change: (Double) -> Unit,
  onPhase1DegChange: (Double) -> Unit,
  onPhase2DegChange: (Double) -> Unit,
  onToggleEnvelope: (Boolean) -> Unit,
  onToggleSignedEnvelope: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = BeatsControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w19_parameters_card"),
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
          W19ToggleChip(stringResource(R.string.w19_toggle_env), uiState.showEnvelope, "w19_toggle_envelope") {
            onToggleEnvelope(!uiState.showEnvelope)
          }
          W19ToggleChip(stringResource(R.string.w19_toggle_signed), uiState.showSignedEnvelope, "w19_toggle_signed") {
            onToggleSignedEnvelope(!uiState.showSignedEnvelope)
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W19PresetChip(stringResource(R.string.w19_preset_slow), BeatsPreset.SLOW_BEATS.testTag, { onSelectPreset(BeatsPreset.SLOW_BEATS) }, Modifier.weight(1f))
          W19PresetChip(stringResource(R.string.w19_preset_fast), BeatsPreset.FAST_BEATS.testTag, { onSelectPreset(BeatsPreset.FAST_BEATS) }, Modifier.weight(1f))
          W19PresetChip(stringResource(R.string.w19_preset_unequal), BeatsPreset.UNEQUAL_AMPLITUDES.testTag, { onSelectPreset(BeatsPreset.UNEQUAL_AMPLITUDES) }, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W19PresetChip(stringResource(R.string.w19_preset_identical), BeatsPreset.IDENTICAL_FREQ.testTag, { onSelectPreset(BeatsPreset.IDENTICAL_FREQ) }, Modifier.weight(1f))
          W19PresetChip(stringResource(R.string.w19_preset_near), BeatsPreset.NEARLY_IDENTICAL.testTag, { onSelectPreset(BeatsPreset.NEARLY_IDENTICAL) }, Modifier.weight(1f))
          W19PresetChip(stringResource(R.string.w19_preset_destructive), BeatsPreset.DESTRUCTIVE_PHASE.testTag, { onSelectPreset(BeatsPreset.DESTRUCTIVE_PHASE) }, Modifier.weight(1f))
        }
      }

      uiState.errorMessage?.let { msg ->
        Text(text = msg, style = MaterialTheme.typography.bodySmall, color = LabDanger)
      }

      W19ParameterSlider("A₁ (m)", uiState.amplitude1M, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.05, LabCyan, "w19_slider_a1", onAmplitude1Change)
      W19ParameterSlider("A₂ (m)", uiState.amplitude2M, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.05, LabCoral, "w19_slider_a2", onAmplitude2Change)
      W19ParameterSlider(
        label = String.format(Locale.US, "f₁ (Hz)  ·  ω₁ = %.2f rad/s", 2.0 * PI * uiState.frequency1Hz),
        value = uiState.frequency1Hz,
        minValue = r.MIN_FREQ_HZ,
        maxValue = r.MAX_FREQ_HZ,
        step = 0.1,
        accent = LabCyan,
        testTag = "w19_slider_f1",
        onChange = onFrequency1Change,
      )
      W19ParameterSlider(
        label = String.format(Locale.US, "f₂ (Hz)  ·  ω₂ = %.2f rad/s", 2.0 * PI * uiState.frequency2Hz),
        value = uiState.frequency2Hz,
        minValue = r.MIN_FREQ_HZ,
        maxValue = r.MAX_FREQ_HZ,
        step = 0.1,
        accent = LabCoral,
        testTag = "w19_slider_f2",
        onChange = onFrequency2Change,
      )
      W19ParameterSlider("φ₁ (°)", uiState.phase1Deg, r.MIN_PHASE_DEG, r.MAX_PHASE_DEG, 5.0, LabCyan, "w19_slider_phi1", onPhase1DegChange)
      W19ParameterSlider("φ₂ (°)", uiState.phase2Deg, r.MIN_PHASE_DEG, r.MAX_PHASE_DEG, 5.0, LabCoral, "w19_slider_phi2", onPhase2DegChange)
    }
  }
}

/** Collapsible learning section covering derivation, beat frequency vs angular rate, envelope, and applications. */
@Composable
fun BeatsEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w19_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) {
        stringResource(R.string.cd_w19_equations_collapse)
      } else {
        stringResource(R.string.cd_w19_equations_expand)
      }
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w19_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w19_section_equations),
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
          W19EquationRow(
            stringResource(R.string.w19_eq_equal_label),
            "x(t) = 2A cos((Δωt + Δφ)/2) cos(ω_avg t + φ_avg)\nf_beat = |f₁ − f₂|   (envelope angular rate = |Δω|/2)",
          )
          W19EquationRow(
            stringResource(R.string.w19_eq_general_label),
            "A_env(t) = √(A₁² + A₂² + 2A₁A₂ cos(Δωt + Δφ))\nA_max = A₁ + A₂,  A_min = |A₁ − A₂|",
          )
          W19EquationRow(
            stringResource(R.string.w19_eq_depth_label),
            "m = (A_max − A_min) / (A_max + A_min)\nT_beat = 1 / |f₁ − f₂|  (f₁ ≠ f₂)",
          )
          Text(
            text = stringResource(R.string.w19_applications_body),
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
private fun W19ToggleChip(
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
private fun W19PresetChip(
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
private fun W19MetricTile(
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
private fun W19ParameterSlider(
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
private fun W19EquationRow(label: String, formula: String) {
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
