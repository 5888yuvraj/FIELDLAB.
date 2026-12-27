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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Remove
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
import com.example.physics.waves.LissajousGeometry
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
import kotlin.math.round

/** Geometry measurements card: reduced ratio, closure period, bounds, lobes, crossings, intercepts, and symmetries. */
@Composable
fun LissajousMeasurementsCard(
  geometry: LissajousGeometry,
  amplitudeA: Double,
  amplitudeB: Double,
  isReducible: Boolean,
  rawRatioLabel: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w20_measurements_card"),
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
          text = stringResource(R.string.w20_section_measurements),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        if (isReducible) {
          Text(
            text = "$rawRatioLabel → ${geometry.reducedP}:${geometry.reducedQ}",
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabCyan,
          )
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W20MetricTile("Ratio p:q", "${geometry.reducedP}:${geometry.reducedQ}", LabEmerald, Modifier.weight(1f))
        W20MetricTile("Period T", String.format(Locale.US, "%.2f s", geometry.closedPeriodSeconds), LabCyan, Modifier.weight(1f))
        W20MetricTile("A / B", if (amplitudeB > 1e-6) String.format(Locale.US, "%.2f", amplitudeA / amplitudeB) else "∞", LabViolet, Modifier.weight(1f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W20MetricTile("Lobes (x / y)", "${geometry.horizontalLobes.size} / ${geometry.verticalLobes.size}", LabAmberSoft, Modifier.weight(1f))
        W20MetricTile(
          label = "Crossings",
          value = if (geometry.isRetraced) "Retraced" else "${geometry.crossings.size}",
          accent = if (geometry.isRetraced) LabAmberSoft else LabCoral,
          modifier = Modifier.weight(1f),
        )
        W20MetricTile("Intercepts x/y", "${geometry.xIntercepts.size} / ${geometry.yIntercepts.size}", LabTextPrimary, Modifier.weight(1f))
      }

      val symText = if (geometry.symmetry.labels.isEmpty()) {
        stringResource(R.string.w20_symmetry_none)
      } else {
        geometry.symmetry.labels.joinToString(" · ")
      }
      Text(
        text = "Bounds: [±${String.format(Locale.US, "%.2f", amplitudeA)}, ±${String.format(Locale.US, "%.2f", amplitudeB)}]   ·   Symmetry: $symText",
        style = MaterialTheme.typography.labelSmall,
        color = LabTextMuted,
      )
    }
  }
}

/** Distinct geometry lab controls: integer ratio steppers, phase chips + slider, amplitude ratio, speed, and presets. */
@Composable
fun LissajousControlsCard(
  uiState: LissajousFiguresUiState,
  onSelectPreset: (LissajousPreset) -> Unit,
  onFreqAChange: (Int) -> Unit,
  onFreqBChange: (Int) -> Unit,
  onDeltaDegChange: (Double) -> Unit,
  onAmplitudeAChange: (Double) -> Unit,
  onAmplitudeBChange: (Double) -> Unit,
  onSpeedChange: (Double) -> Unit,
  onToggleTrace: (Boolean) -> Unit,
  onToggleGuides: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = LissajousControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w20_controls_card"),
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
          text = stringResource(R.string.w20_section_controls),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W20ToggleChip(stringResource(R.string.w20_toggle_trace), uiState.showTrace, "w20_toggle_trace") {
            onToggleTrace(!uiState.showTrace)
          }
          W20ToggleChip(stringResource(R.string.w20_toggle_guides), uiState.showGuides, "w20_toggle_guides") {
            onToggleGuides(!uiState.showGuides)
          }
        }
      }

      // 8 representative presets in a compact 4x2 grid
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          W20PresetChip(stringResource(R.string.w20_preset_circle), LissajousPreset.CIRCLE.testTag, { onSelectPreset(LissajousPreset.CIRCLE) }, Modifier.weight(1f))
          W20PresetChip(stringResource(R.string.w20_preset_ellipse), LissajousPreset.ELLIPSE.testTag, { onSelectPreset(LissajousPreset.ELLIPSE) }, Modifier.weight(1f))
          W20PresetChip(stringResource(R.string.w20_preset_line), LissajousPreset.STRAIGHT_LINE.testTag, { onSelectPreset(LissajousPreset.STRAIGHT_LINE) }, Modifier.weight(1f))
          W20PresetChip(stringResource(R.string.w20_preset_fig8), LissajousPreset.FIGURE_EIGHT.testTag, { onSelectPreset(LissajousPreset.FIGURE_EIGHT) }, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          W20PresetChip(stringResource(R.string.w20_preset_1_2_retrace), LissajousPreset.RATIO_1_2_RETRACE.testTag, { onSelectPreset(LissajousPreset.RATIO_1_2_RETRACE) }, Modifier.weight(1f))
          W20PresetChip(stringResource(R.string.w20_preset_2_3), LissajousPreset.RATIO_2_3.testTag, { onSelectPreset(LissajousPreset.RATIO_2_3) }, Modifier.weight(1f))
          W20PresetChip(stringResource(R.string.w20_preset_3_4), LissajousPreset.RATIO_3_4.testTag, { onSelectPreset(LissajousPreset.RATIO_3_4) }, Modifier.weight(1f))
          W20PresetChip(stringResource(R.string.w20_preset_3_5), LissajousPreset.RATIO_3_5.testTag, { onSelectPreset(LissajousPreset.RATIO_3_5) }, Modifier.weight(1f))
        }
      }

      uiState.errorMessage?.let { msg ->
        Text(text = msg, style = MaterialTheme.typography.bodySmall, color = LabDanger)
      }

      // Integer frequency ratio steppers a : b
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        W20IntStepper(
          label = "Numerator a",
          value = uiState.freqA,
          minValue = r.MIN_FREQ_INT,
          maxValue = r.MAX_FREQ_INT,
          accent = LabCyan,
          tagPrefix = "w20_freq_a",
          onChange = onFreqAChange,
          modifier = Modifier.weight(1f),
        )
        W20IntStepper(
          label = "Denominator b",
          value = uiState.freqB,
          minValue = r.MIN_FREQ_INT,
          maxValue = r.MAX_FREQ_INT,
          accent = LabCoral,
          tagPrefix = "w20_freq_b",
          onChange = onFreqBChange,
          modifier = Modifier.weight(1f),
        )
      }

      // Phase difference quick chips + slider
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          listOf(0, 30, 45, 60, 90, 180).forEach { deg ->
            val selected = kotlin.math.abs(uiState.deltaDeg - deg) < 0.5
            Surface(
              onClick = { onDeltaDegChange(deg.toDouble()) },
              shape = RoundedCornerShape(8.dp),
              color = if (selected) LabCyanContainer else LabSurfaceContainer,
              border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("w20_phase_$deg"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text(
                  text = "$deg°",
                  style = MonoReadoutStyle.copy(fontSize = 10.sp),
                  color = if (selected) LabCyan else LabTextSecondary,
                )
              }
            }
          }
        }
        W20Slider("Phase δ (°)", uiState.deltaDeg, r.MIN_DELTA_DEG, r.MAX_DELTA_DEG, 5.0, LabViolet, "w20_slider_delta", onDeltaDegChange)
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(modifier = Modifier.weight(1f)) {
          W20Slider("Width A", uiState.amplitudeA, r.MIN_AMPLITUDE, r.MAX_AMPLITUDE, 0.1, LabCyan, "w20_slider_a", onAmplitudeAChange)
        }
        Box(modifier = Modifier.weight(1f)) {
          W20Slider("Height B", uiState.amplitudeB, r.MIN_AMPLITUDE, r.MAX_AMPLITUDE, 0.1, LabCoral, "w20_slider_b", onAmplitudeBChange)
        }
      }

      // Playback speed selector
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(text = stringResource(R.string.w20_label_speed), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
        listOf(0.5, 1.0, 2.0).forEach { speed ->
          val active = kotlin.math.abs(uiState.playbackSpeed - speed) < 0.05
          Surface(
            onClick = { onSpeedChange(speed) },
            shape = RoundedCornerShape(999.dp),
            color = if (active) LabCyanContainer else LabSurfaceContainer,
            border = BorderStroke(1.dp, if (active) LabCyan else LabBorderSubtle),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("w20_speed_${speed}x"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = if (speed == 0.5) "0.5×" else "${speed.toInt()}×",
                style = MonoReadoutStyle.copy(fontSize = 11.sp),
                color = if (active) LabCyan else LabTextSecondary,
              )
            }
          }
        }
      }
    }
  }
}

/** Concise expandable learning section explaining closure, phase, symmetry, and oscilloscope applications. */
@Composable
fun LissajousEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w20_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) {
        stringResource(R.string.cd_w20_equations_collapse)
      } else {
        stringResource(R.string.cd_w20_equations_expand)
      }
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w20_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w20_section_equations),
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
          W20EquationRow(
            stringResource(R.string.w20_eq_param_label),
            "x(t) = A sin(a t + δ),   y(t) = B sin(b t)\nClosed period: T = 2π / gcd(a, b)",
          )
          W20EquationRow(
            stringResource(R.string.w20_eq_retrace_label),
            "Retraced open arc condition (coprime p:q):\n2qδ ≡ π(q − p)  (mod 2π)",
          )
          Text(
            text = stringResource(R.string.w20_concepts_body),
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
private fun W20IntStepper(
  label: String,
  value: Int,
  minValue: Int,
  maxValue: Int,
  accent: Color,
  tagPrefix: String,
  onChange: (Int) -> Unit,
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
      verticalArrangement = Arrangement.spacedBy(4.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextMuted)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          onClick = { onChange((value - 1).coerceAtLeast(minValue)) },
          enabled = value > minValue,
          shape = RoundedCornerShape(8.dp),
          color = LabSurfaceElevated,
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).testTag("${tagPrefix}_dec"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Remove, contentDescription = "Decrease $label", tint = LabTextPrimary, modifier = Modifier.size(18.dp))
          }
        }
        Text(text = "$value", style = MonoReadoutStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold), color = accent)
        Surface(
          onClick = { onChange((value + 1).coerceAtMost(maxValue)) },
          enabled = value < maxValue,
          shape = RoundedCornerShape(8.dp),
          color = LabSurfaceElevated,
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).testTag("${tagPrefix}_inc"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Add, contentDescription = "Increase $label", tint = LabTextPrimary, modifier = Modifier.size(18.dp))
          }
        }
      }
    }
  }
}

@Composable
private fun W20ToggleChip(label: String, selected: Boolean, testTag: String, onClick: () -> Unit) {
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
private fun W20PresetChip(label: String, testTag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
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
private fun W20MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(text = value, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W20Slider(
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
        text = if (step >= 1.0) String.format(Locale.US, "%.0f", value) else String.format(Locale.US, "%.1f", value),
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
private fun W20EquationRow(label: String, formula: String) {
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
