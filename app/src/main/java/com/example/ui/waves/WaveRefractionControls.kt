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
import com.example.physics.waves.RefractionRegime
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
import kotlin.math.abs
import kotlin.math.round

/** Live SI telemetry card for angles, critical angle, wavelengths, ratios, and boundary spacing. */
@Composable
fun WaveRefractionMeasurementsCard(
  uiState: WaveRefractionUiState,
  modifier: Modifier = Modifier,
) {
  val theta2Color = when (uiState.regime) {
    RefractionRegime.REFRACTED -> LabEmerald
    RefractionRegime.CRITICAL -> LabAmberSoft
    RefractionRegime.TOTAL_INTERNAL_REFLECTION -> LabCoral
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w31_measurements_card"),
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
          text = String.format(Locale.US, "n₂₁ = v₁/v₂ = %.2f", uiState.relativeIndexN21),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W31MetricTile("θ₁ (normal)", String.format(Locale.US, "%.1f°", uiState.incidentAngleDeg), LabCyan, Modifier.weight(1f))
        W31MetricTile(
          label = "θ₂ (normal)",
          value = uiState.refractedAngleDeg?.let { String.format(Locale.US, "%.1f°", it) } ?: "TIR",
          accent = theta2Color,
          modifier = Modifier.weight(1f),
        )
        W31MetricTile(
          label = "θ_c (critical)",
          value = uiState.criticalAngleDeg?.let { String.format(Locale.US, "%.1f°", it) } ?: "None",
          accent = if (uiState.hasCriticalAngle) LabAmberSoft else LabTextMuted,
          modifier = Modifier.weight(1f),
        )
        W31MetricTile(
          label = "Δθ = θ₂−θ₁",
          value = uiState.deflectionDeg?.let { String.format(Locale.US, "%+.1f°", it) } ?: "—",
          accent = LabTextPrimary,
          modifier = Modifier.weight(1f),
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W31MetricTile("λ₁ = v₁/f", String.format(Locale.US, "%.2f m", uiState.wavelength1M), LabCyan, Modifier.weight(1f))
        W31MetricTile("λ₂ = v₂/f", String.format(Locale.US, "%.2f m", uiState.wavelength2M), LabViolet, Modifier.weight(1f))
        W31MetricTile("λ₂/λ₁", String.format(Locale.US, "%.2f×", uiState.wavelengthRatio), LabEmerald, Modifier.weight(1f))
        W31MetricTile(
          label = "Δx boundary",
          value = uiState.boundaryCrestSpacingM?.let { String.format(Locale.US, "%.2f m", it) } ?: "∞ (0°)",
          accent = LabTextSecondary,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

/** Interactive controls for presets, speeds `v₁`/`v₂`, incident angle `θ₁`, frequency `f`, and playback speed. */
@Composable
fun WaveRefractionControlsCard(
  uiState: WaveRefractionUiState,
  onSelectPreset: (WaveRefractionPreset) -> Unit,
  onSpeed1Change: (Double) -> Unit,
  onSpeed2Change: (Double) -> Unit,
  onAngleChange: (Double) -> Unit,
  onFrequencyChange: (Double) -> Unit,
  onPlaybackSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WaveRefractionControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w31_controls_card"),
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
        W31Chip(stringResource(R.string.w31_preset_toward), false, { onSelectPreset(WaveRefractionPreset.TOWARD_NORMAL) }, WaveRefractionPreset.TOWARD_NORMAL.testTag, Modifier.weight(1f))
        W31Chip(stringResource(R.string.w31_preset_away), false, { onSelectPreset(WaveRefractionPreset.AWAY_FROM_NORMAL) }, WaveRefractionPreset.AWAY_FROM_NORMAL.testTag, Modifier.weight(1f))
        W31Chip(stringResource(R.string.w31_preset_normal), false, { onSelectPreset(WaveRefractionPreset.NORMAL_INCIDENCE) }, WaveRefractionPreset.NORMAL_INCIDENCE.testTag, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W31Chip(stringResource(R.string.w31_preset_critical), false, { onSelectPreset(WaveRefractionPreset.CRITICAL_ANGLE) }, WaveRefractionPreset.CRITICAL_ANGLE.testTag, Modifier.weight(1f))
        W31Chip(stringResource(R.string.w31_preset_tir), false, { onSelectPreset(WaveRefractionPreset.TIR) }, WaveRefractionPreset.TIR.testTag, Modifier.weight(1f))
        W31Chip(stringResource(R.string.w31_preset_matched), false, { onSelectPreset(WaveRefractionPreset.MATCHED) }, WaveRefractionPreset.MATCHED.testTag, Modifier.weight(1f))
      }

      W31Slider(
        label = "Incident angle θ₁ (from normal)",
        valueText = String.format(Locale.US, "%.1f°", uiState.incidentAngleDeg),
        value = uiState.incidentAngleDeg.toFloat(),
        valueRange = r.MIN_ANGLE_DEG.toFloat()..r.MAX_ANGLE_DEG.toFloat(),
        onValueChange = { onAngleChange(round(it * 2.0) / 2.0) },
        testTag = "w31_slider_angle",
      )

      W31Slider(
        label = "Speed in Medium 1 (v₁)",
        valueText = String.format(Locale.US, "%.2f m/s", uiState.speed1MPerS),
        value = uiState.speed1MPerS.toFloat(),
        valueRange = r.MIN_SPEED_M_S.toFloat()..r.MAX_SPEED_M_S.toFloat(),
        onValueChange = { onSpeed1Change(round(it * 20.0) / 20.0) },
        testTag = "w31_slider_v1",
      )

      W31Slider(
        label = "Speed in Medium 2 (v₂)",
        valueText = String.format(Locale.US, "%.2f m/s", uiState.speed2MPerS),
        value = uiState.speed2MPerS.toFloat(),
        valueRange = r.MIN_SPEED_M_S.toFloat()..r.MAX_SPEED_M_S.toFloat(),
        onValueChange = { onSpeed2Change(round(it * 20.0) / 20.0) },
        testTag = "w31_slider_v2",
      )

      W31Slider(
        label = "Frequency f (conserved)",
        valueText = String.format(Locale.US, "%.2f Hz", uiState.frequencyHz),
        value = uiState.frequencyHz.toFloat(),
        valueRange = r.MIN_FREQUENCY_HZ.toFloat()..r.MAX_FREQUENCY_HZ.toFloat(),
        onValueChange = { onFrequencyChange(round(it * 20.0) / 20.0) },
        testTag = "w31_slider_frequency",
      )

      // Playback speed row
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
          W31Chip(
            label = String.format(Locale.US, "%.1f×", speed),
            selected = abs(uiState.playbackSpeed - speed) < 0.05,
            onClick = { onPlaybackSpeedChange(speed) },
            testTag = "w31_speed_${speed.toString().replace('.', '_')}",
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

/** Collapsible learning card summarizing Snell's law, frequency continuity, TIR, assumptions, and worked example. */
@Composable
fun WaveRefractionEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val toggleDesc = stringResource(
    if (expanded) R.string.cd_w31_equations_collapse else R.string.cd_w31_equations_expand,
  )
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w31_equations_card"),
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = toggleDesc }
          .testTag("w31_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w31_section_equations),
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
          W31EquationRow(
            label = stringResource(R.string.w31_eq_snell_label),
            formula = "sin(θ₁) / v₁ = sin(θ₂) / v₂,  λ₁ = v₁/f,  λ₂ = v₂/f",
            color = LabCyan,
          )
          W31EquationRow(
            label = stringResource(R.string.w31_eq_tir_label),
            formula = "θ_c = arcsin(v₁ / v₂)  (only when v₂ > v₁)",
            color = LabAmberSoft,
          )
          Text(
            text = stringResource(R.string.w31_concepts_body),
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
private fun W31MetricTile(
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
private fun W31Chip(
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
private fun W31Slider(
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
private fun W31EquationRow(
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
      Text(formula, style = MonoReadoutStyle.copy(fontSize = 11.5.sp), color = color)
    }
  }
}
