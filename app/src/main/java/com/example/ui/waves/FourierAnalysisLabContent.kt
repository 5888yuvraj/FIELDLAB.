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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.FourierWaveform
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

@Composable
fun FourierAnalysisContent(
  controller: FourierAnalysisController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val r = uiState.result

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w65_fourier_mode_content"),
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
                title = "${uiState.waveform.label} · N = ${uiState.termCount} harmonics",
                subtitle = uiState.waveform.decayLawLabel,
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (uiState.waveform.hasDiscontinuity && r.peakOvershootPercent > 5.0) "Gibbs Ringing" else "Smooth Fit",
                kind = if (uiState.waveform.hasDiscontinuity && r.peakOvershootPercent > 5.0) LabStatusKind.WARNING else LabStatusKind.READY,
              )
            }

            val targetColor = colors.textMuted.copy(alpha = 0.65f)
            val dividerColor = colors.divider
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(145.dp)
                .semantics {
                  contentDescription = "Fourier series partial sum overlaid on ideal target periodic waveform"
                },
            ) {
              val w = size.width
              val h = size.height
              val mid = h * 0.52f
              val ampScale = h * 0.34f
              drawLine(dividerColor, Offset(0f, mid), Offset(w, mid), strokeWidth = 1.2f)

              val targetPath = Path()
              val sumPath = Path()
              val steps = 180
              for (i in 0..steps) {
                val xRad = -PI + 2.0 * PI * i / steps
                val t = controller.engine.targetSample(uiState.waveform, xRad)
                val s = controller.engine.evalSeries(r.a0Half, r.harmonics, xRad)
                val x = (i.toFloat() / steps) * w
                val yt = mid - (t * ampScale).toFloat()
                val ys = mid - (s * ampScale).toFloat()
                if (i == 0) {
                  targetPath.moveTo(x, yt); sumPath.moveTo(x, ys)
                } else {
                  targetPath.lineTo(x, yt); sumPath.lineTo(x, ys)
                }
              }
              drawPath(targetPath, color = targetColor, style = Stroke(width = 2.0f))
              drawPath(sumPath, color = accent, style = Stroke(width = 3.0f))
            }

            // Magnitude spectrum bar chart
            val specColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .semantics {
                  contentDescription = "Discrete Fourier harmonic magnitude spectrum"
                },
            ) {
              val w = size.width
              val h = size.height
              val maxMag = (r.harmonics.maxOfOrNull { it.magnitude } ?: 1.0).coerceAtLeast(0.1)
              val slotW = w / r.harmonics.size.coerceAtLeast(1)
              r.harmonics.forEachIndexed { idx, harm ->
                val bh = ((harm.magnitude / maxMag).toFloat().coerceIn(0f, 1f)) * (h - 10f)
                drawRect(
                  color = specColor,
                  topLeft = Offset(idx * slotW + slotW * 0.18f, h - 6f - bh),
                  size = Size((slotW * 0.64f).coerceAtLeast(2f), bh),
                )
              }
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
          LabMetricTile(
            label = "RMS ERROR",
            value = String.format(Locale.US, "%.3f", r.rmsError),
            unit = "",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "OVERSHOOT",
            value = String.format(Locale.US, "%.1f", r.peakOvershootPercent),
            unit = "%",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "DC TERM a₀/2",
            value = String.format(Locale.US, "%.2f", r.a0Half),
            unit = "",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("PERIODIC WAVEFORM", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              FourierWaveform.entries.forEach { wf ->
                LabPresetChip(
                  label = wf.label,
                  selected = uiState.waveform == wf,
                  accentColor = accent,
                  onClick = { controller.setWaveform(wf) },
                  testTag = "w65_wf_${wf.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Partial sum terms N = ${uiState.termCount}",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.termCount.toFloat(),
              onValueChange = { controller.setTermCount(it.toInt().coerceIn(1, 25)) },
              valueRange = 1f..25f,
              steps = 23,
              modifier = Modifier.testTag("w65_terms_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Fourier Series & Gibbs Phenomenon (W88)",
          formula = "f(x) = a₀/2 + Σ [aₙ cos(nx) + bₙ sin(nx)]",
          explanation = "Smooth waves (Triangle: 1/n²) converge rapidly, whereas jump discontinuities (Square, Sawtooth: 1/n) always retain ~8.95% peak Gibbs overshoot right beside the jump even as N grows.",
          assumptions = "2π-periodic real waveforms over [−π, π] · analytical coefficients.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}
