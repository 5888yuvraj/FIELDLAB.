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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.OrganPipeType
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

@Composable
fun AirColumnResonanceContent(
  controller: AirColumnResonanceController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val a = uiState.analysis
  val p = uiState.params

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w57_air_column_mode_content"),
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
                title = "Resonance Tube Sweep",
                subtitle = "L_n = (2n − 1)λ/4 − e",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (a.isNearResonance) "Resonance!" else "Off-Resonance",
                kind = if (a.isNearResonance) LabStatusKind.READY else LabStatusKind.INFO,
              )
            }

            // Resonance response vs tube length curve
            val wallColor = colors.divider
            val waterColor = colors.success
            val markerColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(115.dp)
                .semantics {
                  contentDescription = "Resonance loudness response versus air column length showing peaks at odd quarter wavelengths"
                },
            ) {
              val w = size.width
              val h = size.height
              val pad = 14f
              drawLine(wallColor, Offset(pad, h - pad), Offset(w - pad, h - pad), strokeWidth = 1.6f)
              val path = Path()
              val steps = 120
              val k = 2.0 * PI / a.wavelengthMeters
              for (i in 0..steps) {
                val len = 0.05 + (p.maxTubeLengthMeters - 0.05) * i / steps
                val mismatch = cos(k * (len + a.endCorrectionMeters))
                val resp = 1.0 / (1.0 + (mismatch / 0.14) * (mismatch / 0.14))
                val x = pad + (i.toFloat() / steps) * (w - 2 * pad)
                val y = (h - pad) - (resp.toFloat() * (h - 2 * pad))
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
              }
              drawPath(path, color = accent, style = Stroke(width = 3f))

              val curX = pad + (((p.tubeLengthMeters - 0.05) / (p.maxTubeLengthMeters - 0.05)).toFloat().coerceIn(0f, 1f)) * (w - 2 * pad)
              drawLine(markerColor, Offset(curX, pad), Offset(curX, h - pad), strokeWidth = 3f)
            }

            // Standing-wave displacement envelope inside current air column
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .semantics {
                  contentDescription = "Air column cross section showing closed bottom boundary, displacement node, and open-end antinode"
                },
            ) {
              val w = size.width
              val h = size.height
              val pad = 16f
              val mid = h * 0.5f
              val colW = (w - 2 * pad) * (p.tubeLengthMeters / p.maxTubeLengthMeters).toFloat().coerceIn(0.1f, 1f)
              // Closed wall at left
              drawLine(waterColor, Offset(pad, 10f), Offset(pad, h - 10f), strokeWidth = 6f)
              drawLine(wallColor, Offset(pad, 10f), Offset(pad + colW, 10f), strokeWidth = 2.4f)
              drawLine(wallColor, Offset(pad, h - 10f), Offset(pad + colW, h - 10f), strokeWidth = 2.4f)

              val nOrder = a.nearestResonanceOrder ?: 1
              val amp = (h * 0.34f) * (0.28f + 0.72f * a.resonanceResponse.toFloat())
              val topPath = Path()
              val botPath = Path()
              val steps = 64
              for (i in 0..steps) {
                val u = i.toDouble() / steps
                val s = controller.engine.displacementProfile(OrganPipeType.CLOSED_OPEN, nOrder, u)
                val x = pad + (u * colW).toFloat()
                val yt = mid - (s * amp).toFloat()
                val yb = mid + (s * amp).toFloat()
                if (i == 0) {
                  topPath.moveTo(x, yt); botPath.moveTo(x, yb)
                } else {
                  topPath.lineTo(x, yt); botPath.lineTo(x, yb)
                }
              }
              drawPath(topPath, color = accent, style = Stroke(width = 2.6f))
              drawPath(botPath, color = accent.copy(alpha = 0.55f), style = Stroke(width = 2.0f))
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "RESPONSE",
            value = String.format(Locale.US, "%.0f", a.resonanceResponse * 100.0),
            unit = "%",
            accentColor = if (a.isNearResonance) colors.success else accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "ΔL = λ/2",
            value = String.format(Locale.US, "%.3f", a.deltaLMeters),
            unit = "m",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "END CORR. e",
            value = String.format(Locale.US, "%.3f", a.endCorrectionMeters),
            unit = "m",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("JUMP TO RESONANT LENGTH", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              a.resonantLengthsMeters.forEachIndexed { idx, lRes ->
                LabPresetChip(
                  label = "L${idx + 1} = ${String.format(Locale.US, "%.2f", lRes)} m",
                  selected = abs(p.tubeLengthMeters - lRes) < 0.015,
                  accentColor = colors.success,
                  onClick = { controller.jumpToResonance(idx) },
                  testTag = "w57_jump_res_${idx + 1}",
                )
              }
            }

            Text(
              text = "Air column length L = ${String.format(Locale.US, "%.3f", p.tubeLengthMeters)} m",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.tubeLengthMeters.toFloat(),
              onValueChange = { controller.setTubeLengthMeters(it.toDouble()) },
              valueRange = 0.05f..p.maxTubeLengthMeters.toFloat(),
              modifier = Modifier.testTag("w57_length_slider"),
            )

            Text(
              text = "Tuning fork f = ${String.format(Locale.US, "%.0f", p.tuningForkFrequencyHz)} Hz (λ = ${String.format(Locale.US, "%.3f", a.wavelengthMeters)} m)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.tuningForkFrequencyHz.toFloat(),
              onValueChange = { controller.setTuningForkFrequencyHz(it.toDouble()) },
              valueRange = 256f..1024f,
              modifier = Modifier.testTag("w57_freq_slider"),
            )

            Text(
              text = "Tube radius r = ${String.format(Locale.US, "%.1f", p.tubeRadiusMeters * 100.0)} cm (e = 0.6r)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.tubeRadiusMeters.toFloat(),
              onValueChange = { controller.setTubeRadiusMeters(it.toDouble()) },
              valueRange = 0.005f..0.06f,
              modifier = Modifier.testTag("w57_radius_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Closed-Bottom Air Column Resonance (W78)",
          formula = "L_n + e = (2n − 1)λ/4,   e ≈ 0.6r,   c = 2f(L₂ − L₁)",
          explanation = "Resonance peaks whenever a displacement node sits at the water surface and an antinode forms slightly outside the open top (end correction e). Subtracting consecutive resonant lengths cancels e cleanly.",
          assumptions = "Uniform air speed c = 343 m/s · narrow cylindrical tube · small open-end radiation correction.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}
