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
import com.example.physics.waves.WaveType
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabCyanContainer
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
import kotlin.math.round

/** Selector bar allowing instant comparison across Transverse, Longitudinal, and Mixed wave types. */
@Composable
fun WaveTypesSelectorCard(
  selectedType: WaveType,
  onSelectType: (WaveType) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w22_type_selector_card"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(8.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      W22ChoiceChip(
        label = stringResource(R.string.w22_type_transverse),
        selected = selectedType == WaveType.TRANSVERSE,
        accent = LabEmerald,
        testTag = "w22_type_transverse_chip",
        onClick = { onSelectType(WaveType.TRANSVERSE) },
        modifier = Modifier.weight(1f),
      )
      W22ChoiceChip(
        label = stringResource(R.string.w22_type_longitudinal),
        selected = selectedType == WaveType.LONGITUDINAL,
        accent = LabCoral,
        testTag = "w22_type_longitudinal_chip",
        onClick = { onSelectType(WaveType.LONGITUDINAL) },
        modifier = Modifier.weight(1f),
      )
      W22ChoiceChip(
        label = stringResource(R.string.w22_type_mixed),
        selected = selectedType == WaveType.MIXED,
        accent = LabViolet,
        testTag = "w22_type_mixed_chip",
        onClick = { onSelectType(WaveType.MIXED) },
        modifier = Modifier.weight(1f),
      )
    }
  }
}

/** Live telemetry card distinguishing propagation speed from particle displacement, velocity, acceleration, and density. */
@Composable
fun WaveTypesMeasurementsCard(
  uiState: WaveTypesUiState,
  modifier: Modifier = Modifier,
) {
  val p = uiState.selectedParticle
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w22_measurements_card"),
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
          text = String.format(Locale.US, "t = %.2f s", uiState.timeSeconds),
          style = MonoReadoutStyle.copy(fontSize = 11.sp),
          color = LabTextSecondary,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W22MetricTile("v = fλ", String.format(Locale.US, "%.2f m/s", uiState.waveSpeedMPerS), LabAmberSoft, Modifier.weight(1f))
        W22MetricTile("λ", String.format(Locale.US, "%.2f m", uiState.wavelengthM), LabEmerald, Modifier.weight(1f))
        W22MetricTile("f", String.format(Locale.US, "%.2f Hz", uiState.frequencyHz), LabCyan, Modifier.weight(1f))
        W22MetricTile("T", String.format(Locale.US, "%.2f s", uiState.periodSeconds), LabTextPrimary, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W22MetricTile("ξ (∥)", String.format(Locale.US, "%+.2f m", p.longitudinalDisplacementM), LabCoral, Modifier.weight(1f))
        W22MetricTile("η (⊥)", String.format(Locale.US, "%+.2f m", p.transverseDisplacementM), LabCyan, Modifier.weight(1f))
        W22MetricTile("|v_p|", String.format(Locale.US, "%.2f m/s", p.speedMPerS), LabViolet, Modifier.weight(1f))
        W22MetricTile("|a_p|", String.format(Locale.US, "%.2f m/s²", p.accelerationMagnitudeMPerS2), LabTextPrimary, Modifier.weight(1f))
      }

      if (uiState.waveType != WaveType.TRANSVERSE) {
        val stateLabel = when {
          p.isCompression -> "Compression"
          p.isRarefaction -> "Rarefaction"
          else -> "Equilibrium"
        }
        val stateColor = when {
          p.isCompression -> LabCoral
          p.isRarefaction -> LabEmerald
          else -> LabTextSecondary
        }
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabSurfaceContainer,
          border = BorderStroke(1.dp, stateColor.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = String.format(
              Locale.US,
              "x₁ = %.2f m: %s  ·  Δρ/ρ₀ = %+.1f%%  ·  ε = %+.2f",
              uiState.selectedXM,
              stateLabel,
              p.relativeDensityChange * 100.0,
              p.strain,
            ),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = stateColor,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
          )
        }
      }
    }
  }
}

/** Presets, propagation direction, parameter sliders (plus mixed ratio & phase), and playback speed. */
@Composable
fun WaveTypesControlsCard(
  uiState: WaveTypesUiState,
  onSelectPreset: (WaveTypesPreset) -> Unit,
  onDirectionChange: (WavePropagationDirection) -> Unit,
  onAmplitudeChange: (Double) -> Unit,
  onWavelengthChange: (Double) -> Unit,
  onFrequencyChange: (Double) -> Unit,
  onMixedRatioChange: (Double) -> Unit,
  onMixedPhaseDegChange: (Double) -> Unit,
  onSelectedXMChange: (Double) -> Unit,
  onSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WaveTypesControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w22_parameters_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      Text(
        text = stringResource(R.string.pendulum_section_parameters),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.SemiBold,
      )

      // 3×2 preset chips
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W22PresetChip(stringResource(R.string.w22_preset_transverse), WaveTypesPreset.TRANSVERSE_STRING.testTag, { onSelectPreset(WaveTypesPreset.TRANSVERSE_STRING) }, Modifier.weight(1f))
        W22PresetChip(stringResource(R.string.w22_preset_longitudinal), WaveTypesPreset.LONGITUDINAL_SOUND.testTag, { onSelectPreset(WaveTypesPreset.LONGITUDINAL_SOUND) }, Modifier.weight(1f))
        W22PresetChip(stringResource(R.string.w22_preset_mixed_circular), WaveTypesPreset.MIXED_CIRCULAR.testTag, { onSelectPreset(WaveTypesPreset.MIXED_CIRCULAR) }, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W22PresetChip(stringResource(R.string.w22_preset_mixed_elliptical), WaveTypesPreset.MIXED_ELLIPTICAL.testTag, { onSelectPreset(WaveTypesPreset.MIXED_ELLIPTICAL) }, Modifier.weight(1f))
        W22PresetChip(stringResource(R.string.w22_preset_mixed_linear), WaveTypesPreset.MIXED_LINEAR.testTag, { onSelectPreset(WaveTypesPreset.MIXED_LINEAR) }, Modifier.weight(1f))
        W22PresetChip(stringResource(R.string.w22_preset_mixed_retrograde), WaveTypesPreset.MIXED_RETROGRADE.testTag, { onSelectPreset(WaveTypesPreset.MIXED_RETROGRADE) }, Modifier.weight(1f))
      }

      // Direction toggle
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W22ChoiceChip(
          label = "← −x (Left)",
          selected = uiState.direction == WavePropagationDirection.LEFT,
          accent = LabCyan,
          testTag = "w22_dir_left",
          onClick = { onDirectionChange(WavePropagationDirection.LEFT) },
          modifier = Modifier.weight(1f),
        )
        W22ChoiceChip(
          label = "+x (Right) →",
          selected = uiState.direction == WavePropagationDirection.RIGHT,
          accent = LabCyan,
          testTag = "w22_dir_right",
          onClick = { onDirectionChange(WavePropagationDirection.RIGHT) },
          modifier = Modifier.weight(1f),
        )
      }

      W22ParameterSlider("Amplitude A (m)", uiState.amplitudeM, r.MIN_AMPLITUDE_M, r.MAX_AMPLITUDE_M, 0.01, LabEmerald, "w22_slider_amplitude", onAmplitudeChange)
      W22ParameterSlider("Wavelength λ (m)", uiState.wavelengthM, r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M, 0.1, LabAmberSoft, "w22_slider_wavelength", onWavelengthChange)
      W22ParameterSlider("Frequency f (Hz)", uiState.frequencyHz, r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ, 0.05, LabCyan, "w22_slider_frequency", onFrequencyChange)

      if (uiState.waveType == WaveType.MIXED) {
        W22ParameterSlider("Ratio Aₓ / Aᵧ (∥ / ⊥)", uiState.mixedLongitudinalRatio, r.MIN_MIXED_RATIO, r.MAX_MIXED_RATIO, 0.05, LabCoral, "w22_slider_ratio", onMixedRatioChange)
        W22ParameterSlider("Component phase δ (°)", uiState.mixedPhaseDiffDeg, r.MIN_PHASE_DIFF_DEG, r.MAX_PHASE_DIFF_DEG, 5.0, LabViolet, "w22_slider_phase_diff", onMixedPhaseDegChange)
      }

      W22ParameterSlider("Selected particle x₁ (m)", uiState.selectedXM, r.MEDIUM_START_M, r.MEDIUM_END_M, 0.1, LabCyan, "w22_slider_x1", onSelectedXMChange)

      // Playback speed selector
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.w20_label_speed),
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary,
        )
        listOf(0.5 to "0.5×", 1.0 to "1×", 2.0 to "2×").forEach { (speed, label) ->
          W22ChoiceChip(
            label = label,
            selected = kotlin.math.abs(uiState.playbackSpeed - speed) < 0.05,
            accent = LabCyan,
            testTag = "w22_speed_$label",
            onClick = { onSpeedChange(speed) },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

/** Concise expandable learning section comparing transverse, longitudinal, and mixed waves. */
@Composable
fun WaveTypesEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w22_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) {
        stringResource(R.string.cd_w22_equations_collapse)
      } else {
        stringResource(R.string.cd_w22_equations_expand)
      }
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w22_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w22_section_equations),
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
          W22EquationRow(
            stringResource(R.string.w22_eq_transverse_label),
            "ξ = 0,   η(x,t) = A sin(kx ∓ ωt + φ)\nDisplacement ⊥ propagation  (e.g., string wave)",
          )
          W22EquationRow(
            stringResource(R.string.w22_eq_longitudinal_label),
            "ξ(x,t) = A sin(kx ∓ ωt + φ),   η = 0\nε = ∂ξ/∂x,   Δρ/ρ₀ = −∂ξ/∂x = −kA cos(θ)\nDisplacement ∥ propagation  (e.g., sound wave)",
          )
          W22EquationRow(
            stringResource(R.string.w22_eq_mixed_label),
            "ξ = Aₓ sin(θ + δ),   η = Aᵧ sin(θ)\nδ = 0°/180° → line;  δ = ±90° → ellipse/circle",
          )
          Text(
            text = stringResource(R.string.w22_concepts_body),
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
private fun W22ChoiceChip(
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
    Box(modifier = Modifier.padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
        color = if (selected) accent else LabTextSecondary,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W22PresetChip(label: String, testTag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
private fun W22MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(text = value, style = MonoReadoutStyle.copy(fontSize = 10.5.sp), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W22ParameterSlider(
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
private fun W22EquationRow(label: String, formula: String) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(text = formula, style = MonoReadoutStyle.copy(fontSize = 11.sp, lineHeight = 16.sp), color = LabTextPrimary)
    }
  }
}
