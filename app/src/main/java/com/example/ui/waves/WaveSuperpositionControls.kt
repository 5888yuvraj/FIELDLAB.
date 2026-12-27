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
import com.example.physics.waves.WaveSuperpositionSubMode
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

/** Context-sensitive interactive controls for W27 Superposition Principle. */
@Composable
fun WaveSuperpositionControlsCard(
  uiState: WaveSuperpositionUiState,
  onSubModeChange: (WaveSuperpositionSubMode) -> Unit,
  onWavePreset: (WaveSuperpositionWavePreset) -> Unit,
  onPulsePreset: (WaveSuperpositionPulsePreset) -> Unit,
  onUpdateWave: (index: Int, amp: Double?, lambda: Double?, freq: Double?, phaseRad: Double?, dir: WavePropagationDirection?) -> Unit,
  onToggleThirdWave: () -> Unit,
  onUpdatePulse: (index: Int, signedAmp: Double?, speed: Double?, dir: WavePropagationDirection?) -> Unit,
  onJumpToPulseOverlap: () -> Unit,
  onUpdateCoherent: (sep: Double?, lambda: Double?, relPhaseRad: Double?, obsX: Double?, obsY: Double?) -> Unit,
  onProbeXMChange: (Double) -> Unit,
  onSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WaveSuperpositionControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w27_parameters_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      // Sub-mode selector: Waves / Sources / Pulses
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W27ChoiceChip("Waves", uiState.subMode == WaveSuperpositionSubMode.SINUSOIDAL, LabEmerald, "w27_submode_waves", { onSubModeChange(WaveSuperpositionSubMode.SINUSOIDAL) }, Modifier.weight(1f))
        W27ChoiceChip("Sources", uiState.subMode == WaveSuperpositionSubMode.COHERENT_SOURCES, LabCyan, "w27_submode_sources", { onSubModeChange(WaveSuperpositionSubMode.COHERENT_SOURCES) }, Modifier.weight(1f))
        W27ChoiceChip("Pulses", uiState.subMode == WaveSuperpositionSubMode.PULSES, LabAmberSoft, "w27_submode_pulses", { onSubModeChange(WaveSuperpositionSubMode.PULSES) }, Modifier.weight(1f))
      }

      when (uiState.subMode) {
        WaveSuperpositionSubMode.SINUSOIDAL -> {
          val w1 = uiState.waves.getOrNull(0) ?: return@Column
          val w2 = uiState.waves.getOrNull(1) ?: return@Column
          val deltaPhiDeg = ((w2.phaseRad - w1.phaseRad) * 180.0 / PI).coerceIn(-180.0, 180.0)

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W27PresetChip(stringResource(R.string.w27_preset_constructive), WaveSuperpositionWavePreset.CONSTRUCTIVE.testTag, { onWavePreset(WaveSuperpositionWavePreset.CONSTRUCTIVE) }, Modifier.weight(1f))
            W27PresetChip(stringResource(R.string.w27_preset_destructive), WaveSuperpositionWavePreset.DESTRUCTIVE.testTag, { onWavePreset(WaveSuperpositionWavePreset.DESTRUCTIVE) }, Modifier.weight(1f))
            W27PresetChip(stringResource(R.string.w27_preset_unequal), WaveSuperpositionWavePreset.PARTIAL_UNEQUAL.testTag, { onWavePreset(WaveSuperpositionWavePreset.PARTIAL_UNEQUAL) }, Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W27PresetChip(stringResource(R.string.w27_preset_diff_freq), WaveSuperpositionWavePreset.DIFF_FREQ.testTag, { onWavePreset(WaveSuperpositionWavePreset.DIFF_FREQ) }, Modifier.weight(1f))
            W27PresetChip(stringResource(R.string.w27_preset_multi), WaveSuperpositionWavePreset.MULTI_WAVE.testTag, { onWavePreset(WaveSuperpositionWavePreset.MULTI_WAVE) }, Modifier.weight(1f))
            W27PresetChip(stringResource(R.string.w27_preset_opposite), WaveSuperpositionWavePreset.OPPOSITE_DIR.testTag, { onWavePreset(WaveSuperpositionWavePreset.OPPOSITE_DIR) }, Modifier.weight(1f))
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W27ChoiceChip("W2 Dir: ${w2.direction.symbol}", w2.direction == WavePropagationDirection.RIGHT, LabAmberSoft, "w27_w2_dir", {
              val nextDir = if (w2.direction == WavePropagationDirection.RIGHT) WavePropagationDirection.LEFT else WavePropagationDirection.RIGHT
              onUpdateWave(1, null, null, null, null, nextDir)
            }, Modifier.weight(1f))
            W27ChoiceChip(if (uiState.includeThirdWave) "3rd Wave: ON" else "3rd Wave: OFF", uiState.includeThirdWave, LabViolet, "w27_toggle_third", onToggleThirdWave, Modifier.weight(1f))
          }

          W27Slider("Wave 1 amplitude A₁ (m)", w1.amplitudeM, r.MIN_AMP_M, r.MAX_AMP_M, 0.05, LabCyan, "w27_slider_a1", { onUpdateWave(0, it, null, null, null, null) }, "%.2f")
          W27Slider("Wave 2 amplitude A₂ (m)", w2.amplitudeM, r.MIN_AMP_M, r.MAX_AMP_M, 0.05, LabAmberSoft, "w27_slider_a2", { onUpdateWave(1, it, null, null, null, null) }, "%.2f")
          W27Slider("Phase difference Δφ (°)", deltaPhiDeg, r.MIN_PHASE_DEG, r.MAX_PHASE_DEG, 15.0, LabEmerald, "w27_slider_dphi", { deg ->
            onUpdateWave(1, null, null, null, w1.phaseRad + deg * PI / 180.0, null)
          }, "%+.0f")
          W27Slider("Wave 1 wavelength λ₁ (m)", w1.wavelengthM, r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M, 0.25, LabCyan, "w27_slider_l1", { onUpdateWave(0, null, it, null, null, null) }, "%.2f")
          W27Slider("Wave 2 wavelength λ₂ (m)", w2.wavelengthM, r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M, 0.25, LabAmberSoft, "w27_slider_l2", { onUpdateWave(1, null, it, null, null, null) }, "%.2f")
          W27Slider("Wave 2 frequency f₂ (Hz)", w2.frequencyHz, r.MIN_FREQ_HZ, r.MAX_FREQ_HZ, 0.05, LabViolet, "w27_slider_f2", { onUpdateWave(1, null, null, it, null, null) }, "%.2f")
          W27Slider("Probe position x₀ (m)", uiState.probeXM, r.DOMAIN_START_M, r.DOMAIN_END_M, 0.25, LabEmerald, "w27_slider_probe", onProbeXMChange, "%.2f")
        }

        WaveSuperpositionSubMode.COHERENT_SOURCES -> {
          val c = uiState.coherent
          W27Slider("Source separation d (m)", c.sourceSeparationM, r.MIN_SEPARATION_M, r.MAX_SEPARATION_M, 0.25, LabAmberSoft, "w27_slider_sep", { onUpdateCoherent(it, null, null, null, null) }, "%.2f")
          W27Slider("Wavelength λ (m)", c.wavelengthM, r.MIN_WAVELENGTH_M, 4.0, 0.1, LabEmerald, "w27_slider_coh_lambda", { onUpdateCoherent(null, it, null, null, null) }, "%.2f")
          W27Slider("Source phase φ₂−φ₁ (°)", c.relativePhaseRad * 180.0 / PI, -180.0, 180.0, 15.0, LabViolet, "w27_slider_coh_phase", { onUpdateCoherent(null, null, it * PI / 180.0, null, null) }, "%+.0f")
          W27Slider("Observation x (m)", c.observationXM, r.MIN_OBS_X_M, r.MAX_OBS_X_M, 0.25, LabCyan, "w27_slider_obs_x", { onUpdateCoherent(null, null, null, it, null) }, "%.2f")
          W27Slider("Observation y (m)", c.observationYM, r.MIN_OBS_Y_M, r.MAX_OBS_Y_M, 0.25, LabCyan, "w27_slider_obs_y", { onUpdateCoherent(null, null, null, null, it) }, "%+.2f")
        }

        WaveSuperpositionSubMode.PULSES -> {
          val p1 = uiState.pulses.getOrNull(0) ?: return@Column
          val p2 = uiState.pulses.getOrNull(1) ?: return@Column
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W27PresetChip("Crest + Crest", WaveSuperpositionPulsePreset.OPPOSITE_CONSTRUCTIVE.testTag, { onPulsePreset(WaveSuperpositionPulsePreset.OPPOSITE_CONSTRUCTIVE) }, Modifier.weight(1f))
            W27PresetChip("Crest + Trough", WaveSuperpositionPulsePreset.OPPOSITE_DESTRUCTIVE.testTag, { onPulsePreset(WaveSuperpositionPulsePreset.OPPOSITE_DESTRUCTIVE) }, Modifier.weight(1f))
            W27PresetChip("Same Dir.", WaveSuperpositionPulsePreset.SAME_DIRECTION.testTag, { onPulsePreset(WaveSuperpositionPulsePreset.SAME_DIRECTION) }, Modifier.weight(1f))
          }
          W27ChoiceChip("Jump to Overlap (t = 1.75 s)", false, LabEmerald, "w27_pulse_overlap", onJumpToPulseOverlap, Modifier.fillMaxWidth())
          W27Slider("Pulse 1 height A₁ (m)", p1.signedAmplitudeM, -r.MAX_AMP_M, r.MAX_AMP_M, 0.05, LabCyan, "w27_slider_p1_amp", { onUpdatePulse(0, it, null, null) }, "%+.2f")
          W27Slider("Pulse 2 height A₂ (m)", p2.signedAmplitudeM, -r.MAX_AMP_M, r.MAX_AMP_M, 0.05, LabAmberSoft, "w27_slider_p2_amp", { onUpdatePulse(1, it, null, null) }, "%+.2f")
          W27Slider("Pulse 1 speed v₁ (m/s)", p1.speedMPerS, r.MIN_PULSE_SPEED_M_S, r.MAX_PULSE_SPEED_M_S, 0.2, LabCyan, "w27_slider_p1_speed", { onUpdatePulse(0, null, it, null) }, "%.1f")
          W27Slider("Probe position x₀ (m)", uiState.probeXM, r.DOMAIN_START_M, r.DOMAIN_END_M, 0.25, LabEmerald, "w27_slider_probe", onProbeXMChange, "%.2f")
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(text = stringResource(R.string.w20_label_speed), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
        listOf(0.5 to "0.5×", 1.0 to "1×", 1.5 to "1.5×").forEach { (speed, label) ->
          W27ChoiceChip(label, abs(uiState.playbackSpeed - speed) < 0.05, LabCyan, "w27_speed_$label", { onSpeedChange(speed) }, Modifier.weight(1f))
        }
      }
    }
  }
}

/** Collapsible learning card explaining the superposition principle, equations, limits, and worked examples. */
@Composable
fun WaveSuperpositionEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w27_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) stringResource(R.string.cd_w27_equations_collapse) else stringResource(R.string.cd_w27_equations_expand)
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w27_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w27_section_equations),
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
          W27EquationRow(stringResource(R.string.w27_eq_sum_label), "y_R(x,t) = Σ y_i(x,t)\nA_R = √(A₁² + A₂² + 2 A₁ A₂ cos(Δφ))")
          W27EquationRow(stringResource(R.string.w27_eq_source_label), "Δr = r₂ − r₁   |   Δφ = (2π/λ)Δr + (φ₂ − φ₁)\nConstructive: Δφ = 2mπ   |   Destructive: Δφ = (2m+1)π")
          Text(
            text = stringResource(R.string.w27_concepts_body),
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
private fun W27ChoiceChip(
  label: String,
  selected: Boolean,
  accent: Color,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) accent.copy(alpha = 0.16f) else LabSurfaceContainer,
    border = BorderStroke(1.dp, if (selected) accent else LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(modifier = Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = if (selected) accent else LabTextSecondary,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W27PresetChip(label: String, testTag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
private fun W27Slider(
  label: String,
  value: Double,
  minValue: Double,
  maxValue: Double,
  step: Double,
  accent: Color,
  testTag: String,
  onChange: (Double) -> Unit,
  fmt: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
      Text(text = String.format(Locale.US, fmt, value), style = MonoReadoutStyle.copy(fontSize = 11.sp), color = accent)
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
private fun W27EquationRow(label: String, formula: String) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(text = formula, style = MonoReadoutStyle.copy(fontSize = 10.5.sp, lineHeight = 16.sp), color = LabTextPrimary)
    }
  }
}
