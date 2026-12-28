package com.example.ui.waves

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.RoomAcousticPreset
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSectionHeader
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import java.util.Locale
import kotlin.math.abs

@Composable
fun ReverberationContent(
  controller: ReverberationController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val a = uiState.analysis

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w56_reverberation_mode_content"),
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = spacing.sm, vertical = spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
      ) {
        LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              LabSectionHeader(
                title = "Room Energy Decay Curve",
                subtitle = "Sabine vs. Eyring −60 dB decay",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = a.suitabilityLabel,
                kind = LabStatusKind.INFO,
              )
            }

            val sabineColor = accent
            val eyringColor = colors.success
            val gridColor = colors.divider
            val threshColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(165.dp)
                .semantics {
                  contentDescription = "Sound pressure level decay curve comparing Sabine and Eyring reverberation models down to minus 60 dB"
                },
            ) {
              val w = size.width
              val h = size.height
              val pad = 16f
              val maxT = (maxOf(a.rt60SabineSeconds, a.rt60EyringSeconds) * 1.25).coerceAtLeast(1.0)
              // -60 dB dashed threshold
              val y60 = pad + (h - 2 * pad) * (60f / 80f)
              drawLine(
                color = threshColor,
                start = Offset(pad, y60),
                end = Offset(w - pad, y60),
                strokeWidth = 2.2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
              )
              drawLine(gridColor, Offset(pad, pad), Offset(w - pad, pad), strokeWidth = 1.5f)
              drawLine(gridColor, Offset(pad, pad), Offset(pad, h - pad), strokeWidth = 1.5f)

              fun drawCurve(rt60: Double, color: androidx.compose.ui.graphics.Color) {
                val path = Path()
                val steps = 60
                for (i in 0..steps) {
                  val t = maxT * i / steps
                  val db = controller.engine.decayDbAt(t, rt60).coerceAtLeast(-80.0)
                  val x = pad + (i.toFloat() / steps) * (w - 2 * pad)
                  val y = pad + ((-db / 80.0).toFloat()) * (h - 2 * pad)
                  if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = color, style = Stroke(width = 3.2f))
              }

              drawCurve(a.rt60SabineSeconds, sabineColor)
              drawCurve(a.rt60EyringSeconds, eyringColor)
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("Sabine", style = LabTokens.typography.microLabel, color = accent)
              Text("Eyring", style = LabTokens.typography.microLabel, color = colors.success)
              Text("−60 dB threshold", style = LabTokens.typography.microLabel, color = colors.warning)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "RT₆₀ SABINE",
            value = String.format(Locale.US, "%.2f", a.rt60SabineSeconds),
            unit = "s",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "RT₆₀ EYRING",
            value = String.format(Locale.US, "%.2f", a.rt60EyringSeconds),
            unit = "s",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "ABSORPTION A",
            value = String.format(Locale.US, "%.0f", a.totalAbsorptionSabinsM2),
            unit = "m²",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("ROOM PRESETS", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              RoomAcousticPreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = abs(uiState.params.volumeM3 - preset.volumeM3) < 1.0 &&
                    abs(uiState.params.meanAbsorption - preset.meanAbsorption) < 0.01,
                  accentColor = accent,
                  onClick = { controller.applyPreset(preset) },
                  testTag = "w56_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Room volume V = ${String.format(Locale.US, "%.0f", uiState.params.volumeM3)} m³",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.volumeM3.toFloat(),
              onValueChange = { controller.setVolumeM3(it.toDouble()) },
              valueRange = 25f..30_000f,
              modifier = Modifier.testTag("w56_volume_slider"),
            )

            Text(
              text = "Surface area S = ${String.format(Locale.US, "%.0f", uiState.params.surfaceAreaM2)} m²",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.surfaceAreaM2.toFloat(),
              onValueChange = { controller.setSurfaceAreaM2(it.toDouble()) },
              valueRange = 50f..8_000f,
              modifier = Modifier.testTag("w56_area_slider"),
            )

            Text(
              text = "Mean absorption ᾱ = ${String.format(Locale.US, "%.2f", uiState.params.meanAbsorption)} (Δ = ${String.format(Locale.US, "%.1f", a.sabineEyringDifferencePercent)}%)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.meanAbsorption.toFloat(),
              onValueChange = { controller.setMeanAbsorption(it.toDouble()) },
              valueRange = 0.03f..0.92f,
              modifier = Modifier.testTag("w56_alpha_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Sabine & Eyring Reverberation Time (W77)",
          formula = "RT₆₀ = 0.161 V / A,   Eyring: 0.161 V / (−S ln(1 − ᾱ))",
          explanation = "Reverberation is the persistence of sound after the source stops due to many overlapping reflections. Sabine's formula assumes low absorption; Eyring's correction stays accurate in very dead rooms (high ᾱ → RT₆₀ → 0).",
          assumptions = "Diffuse sound field · metric sabins (m²) · air absorption neglected.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}
