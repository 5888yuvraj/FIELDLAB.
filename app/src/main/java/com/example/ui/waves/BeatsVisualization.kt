package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.BeatsAnalysis
import com.example.physics.waves.BeatsSample
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale

/**
 * Primary W19 canvas plotting the resultant beat waveform `x(t)`, upper/lower amplitude envelopes
 * `±A_env(t)`, optional signed cosine envelope `2A cos((Δωt+Δφ)/2)` (strictly for equal amplitudes),
 * beat-period markers, and a synchronized moving time cursor.
 */
@Composable
fun BeatsResultantCanvasCard(
  controller: BeatsController,
  samples: List<BeatsSample>,
  windowEndSeconds: Double,
  amplitudeScaleM: Double,
  analysis: BeatsAnalysis,
  showEnvelope: Boolean,
  showSignedEnvelope: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w19_resultant_canvas)
  val resPath = remember { Path() }
  val upperPath = remember { Path() }
  val lowerPath = remember { Path() }
  val signedPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w19_resultant_card"),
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
          text = stringResource(R.string.w19_section_resultant),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = LabSurfaceElevated,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          val badgeText = if (analysis.hasBeats) {
            String.format(Locale.US, "f_beat = %.2f Hz · T = %.2f s", analysis.beatFrequencyHz, analysis.beatPeriodSeconds ?: 0.0)
          } else {
            stringResource(R.string.w19_badge_no_beats)
          }
          Text(
            text = badgeText,
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = if (analysis.hasBeats) LabAmberSoft else LabTextSecondary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        W19LegendDot(LabEmerald, "x(t)")
        if (showEnvelope) W19LegendDot(LabAmberSoft, "±A_env")
        if (showSignedEnvelope && analysis.isEqualAmplitude) {
          W19LegendDot(LabViolet, stringResource(R.string.w19_legend_signed))
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(205.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w19_resultant_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val snap = controller.engine.snapshot()
        val midY = size.height * 0.5f
        val halfH = (size.height * 0.5f - 14f).coerceAtLeast(20f)
        val scale = amplitudeScaleM.coerceAtLeast(0.5)
        val tSpan = windowEndSeconds.coerceAtLeast(0.5)

        // Baseline & beat-period vertical guides
        drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.2f)
        drawLine(GridMinorColor, Offset(0f, midY - halfH * 0.5f), Offset(size.width, midY - halfH * 0.5f), pathEffect = dashEffect)
        drawLine(GridMinorColor, Offset(0f, midY + halfH * 0.5f), Offset(size.width, midY + halfH * 0.5f), pathEffect = dashEffect)

        val tb = analysis.beatPeriodSeconds
        if (tb != null && tb > 0.0) {
          var mark = tb
          while (mark < tSpan) {
            val mx = (mark / tSpan * size.width).toFloat()
            drawLine(LabAmberSoft.copy(alpha = 0.28f), Offset(mx, 8f), Offset(mx, size.height - 8f), strokeWidth = 1.2f, pathEffect = dashEffect)
            mark += tb
          }
        }

        if (samples.size >= 2) {
          resPath.reset()
          upperPath.reset()
          lowerPath.reset()
          signedPath.reset()
          var hasSigned = false

          for (i in samples.indices) {
            val s = samples[i]
            val px = ((s.timeSeconds / tSpan) * size.width).toFloat()
            val yr = midY - ((s.resultantM / scale).coerceIn(-1.15, 1.15) * halfH).toFloat()
            val yu = midY - ((s.envelopeAmplitudeM / scale).coerceIn(0.0, 1.15) * halfH).toFloat()
            val yl = midY + ((s.envelopeAmplitudeM / scale).coerceIn(0.0, 1.15) * halfH).toFloat()
            if (i == 0) {
              resPath.moveTo(px, yr)
              upperPath.moveTo(px, yu)
              lowerPath.moveTo(px, yl)
            } else {
              resPath.lineTo(px, yr)
              upperPath.lineTo(px, yu)
              lowerPath.lineTo(px, yl)
            }
            val signed = s.signedFactorEnvelopeM
            if (signed != null) {
              val ys = midY - ((signed / scale).coerceIn(-1.15, 1.15) * halfH).toFloat()
              if (!hasSigned) {
                signedPath.moveTo(px, ys)
                hasSigned = true
              } else {
                signedPath.lineTo(px, ys)
              }
            }
          }

          drawPath(resPath, LabEmerald, style = Stroke(width = 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
          if (showEnvelope) {
            drawPath(upperPath, LabAmberSoft, style = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(lowerPath, LabAmberSoft, style = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round))
          }
          if (showSignedEnvelope && hasSigned) {
            drawPath(
              signedPath,
              LabViolet.copy(alpha = 0.85f),
              style = Stroke(width = 1.6f, pathEffect = dashEffect, cap = StrokeCap.Round),
            )
          }
        }

        // Synchronized moving time cursor
        val cursorX = ((snap.timeSeconds / tSpan).coerceIn(0.0, 1.0) * size.width).toFloat()
        val cursorY = midY - ((snap.resultantXM / scale).coerceIn(-1.15, 1.15) * halfH).toFloat()
        drawLine(LabTextPrimary.copy(alpha = 0.55f), Offset(cursorX, 4f), Offset(cursorX, size.height - 4f), strokeWidth = 1.5f)
        if (showEnvelope) {
          val envY = midY - ((snap.envelopeAmplitudeM / scale).coerceIn(0.0, 1.15) * halfH).toFloat()
          drawCircle(color = LabAmberSoft, radius = 4.2f, center = Offset(cursorX, envY))
        }
        drawCircle(color = LabEmerald.copy(alpha = 0.28f), radius = 10f, center = Offset(cursorX, cursorY))
        drawCircle(color = LabEmerald, radius = 5.5f, center = Offset(cursorX, cursorY))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = "0.00 s", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabTextSecondary)
        Text(
          text = String.format(Locale.US, "Carrier f_avg = %.2f Hz", analysis.carrierFrequencyHz),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabEmerald,
        )
        Text(text = String.format(Locale.US, "%.2f s", windowEndSeconds), style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabTextSecondary)
      }
    }
  }
}

/** Stacked component waveform canvas showing `x₁(t)` and `x₂(t)` aligned to the same time cursor. */
@Composable
fun BeatsComponentsCanvasCard(
  controller: BeatsController,
  samples: List<BeatsSample>,
  windowEndSeconds: Double,
  amplitudeScaleM: Double,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w19_components_canvas)
  val path1 = remember { Path() }
  val path2 = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w19_components_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.w19_section_components),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          W19LegendDot(LabCyan, "x₁(t)")
          W19LegendDot(LabCoral, "x₂(t)")
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(112.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w19_components_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val snap = controller.engine.snapshot()
        val mid1 = size.height * 0.25f
        val mid2 = size.height * 0.75f
        val ampPx = (size.height * 0.20f).coerceAtLeast(8f)
        val scale = (amplitudeScaleM * 0.6).coerceAtLeast(0.5)
        val tSpan = windowEndSeconds.coerceAtLeast(0.5)

        drawLine(LabBorderSubtle.copy(alpha = 0.5f), Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), strokeWidth = 1f)
        drawLine(GridMinorColor, Offset(0f, mid1), Offset(size.width, mid1), pathEffect = dashEffect)
        drawLine(GridMinorColor, Offset(0f, mid2), Offset(size.width, mid2), pathEffect = dashEffect)

        if (samples.size >= 2) {
          path1.reset()
          path2.reset()
          for (i in samples.indices) {
            val s = samples[i]
            val px = ((s.timeSeconds / tSpan) * size.width).toFloat()
            val y1 = mid1 - ((s.x1M / scale).coerceIn(-1.1, 1.1) * ampPx).toFloat()
            val y2 = mid2 - ((s.x2M / scale).coerceIn(-1.1, 1.1) * ampPx).toFloat()
            if (i == 0) {
              path1.moveTo(px, y1)
              path2.moveTo(px, y2)
            } else {
              path1.lineTo(px, y1)
              path2.lineTo(px, y2)
            }
          }
          drawPath(path1, LabCyan, style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
          drawPath(path2, LabCoral, style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        val cursorX = ((snap.timeSeconds / tSpan).coerceIn(0.0, 1.0) * size.width).toFloat()
        drawLine(LabTextPrimary.copy(alpha = 0.5f), Offset(cursorX, 4f), Offset(cursorX, size.height - 4f), strokeWidth = 1.4f)
      }
    }
  }
}

@Composable
private fun W19LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}
