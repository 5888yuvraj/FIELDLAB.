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
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.physics.waves.WaveTemporalSample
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
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale

/**
 * Spatial traveling-wave canvas showing the 1D medium, equilibrium axis, vertically oscillating
 * particle beads, tracked wavefront/crest arrow, highlighted particle `x₁`, and optional phase-comparison
 * marker `x₂`.
 */
@Composable
fun WavePropagationSpatialCanvasCard(
  controller: WavePropagationController,
  amplitudeM: Double,
  direction: WavePropagationDirection,
  selectedXM: Double,
  comparisonXM: Double,
  showPhaseComparison: Boolean,
  waveSpeedMPerS: Double,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w21_spatial_canvas)
  val wavePath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w21_spatial_card"),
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
          text = stringResource(R.string.w21_section_spatial),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = LabSurfaceElevated,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          Text(
            text = String.format(Locale.US, "%s v = %.2f m/s", direction.symbol, waveSpeedMPerS),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabAmberSoft,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W21LegendDot(LabEmerald, stringResource(R.string.w21_legend_wave))
        W21LegendDot(LabCyan, "x₁")
        if (showPhaseComparison) W21LegendDot(LabCoral, "x₂")
        W21LegendDot(LabAmberSoft, stringResource(R.string.w21_legend_crest))
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(210.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w21_spatial_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val xStart = WavePropagationControlRanges.MEDIUM_START_M
        val xEnd = WavePropagationControlRanges.MEDIUM_END_M
        val xSpan = xEnd - xStart
        val midY = size.height * 0.52f
        val halfH = (size.height * 0.36f).coerceAtLeast(24f)
        val yScale = amplitudeM.coerceAtLeast(0.5)

        // Equilibrium line and vertical meter grid lines
        for (m in 1 until 8) {
          val gx = (m / xSpan * size.width).toFloat()
          drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
        }
        drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.4f, pathEffect = dashEffect)

        // Wave profile path
        val samples = 140
        wavePath.reset()
        for (i in 0..samples) {
          val xm = xStart + xSpan * (i.toDouble() / samples)
          val y = controller.engine.evaluateParticle(xm).displacementYM
          val px = (i.toFloat() / samples) * size.width
          val py = midY - ((y / yScale).coerceIn(-1.2, 1.2) * halfH).toFloat()
          if (i == 0) wavePath.moveTo(px, py) else wavePath.lineTo(px, py)
        }
        drawPath(wavePath, LabEmerald, style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Row of medium particles demonstrating strictly transverse (vertical) motion
        val beadCount = 24
        for (i in 0..beadCount) {
          val xm = xStart + xSpan * (i.toDouble() / beadCount)
          val y = controller.engine.evaluateParticle(xm).displacementYM
          val px = (i.toFloat() / beadCount) * size.width
          val py = midY - ((y / yScale).coerceIn(-1.2, 1.2) * halfH).toFloat()
          drawCircle(LabTextMuted.copy(alpha = 0.4f), radius = 2.5f, center = Offset(px, midY))
          drawCircle(LabEmerald.copy(alpha = 0.85f), radius = 3.2f, center = Offset(px, py))
        }

        // Tracked crest wavefront marker + propagation arrow
        val crestX = controller.engine.trackedCrestPosition(xStart, xEnd)
        val crestPx = (((crestX - xStart) / xSpan) * size.width).toFloat()
        val crestY = midY - ((controller.engine.evaluateParticle(crestX).displacementYM / yScale).coerceIn(-1.2, 1.2) * halfH).toFloat()
        val arrowDir = if (direction == WavePropagationDirection.RIGHT) 1f else -1f
        val arrowTipX = (crestPx + arrowDir * 24f).coerceIn(6f, size.width - 6f)
        drawLine(LabAmberSoft, Offset(crestPx, (crestY - 18f).coerceAtLeast(12f)), Offset(arrowTipX, (crestY - 18f).coerceAtLeast(12f)), strokeWidth = 2.4f, cap = StrokeCap.Round)
        drawCircle(LabAmberSoft, radius = 5.2f, center = Offset(crestPx, crestY))

        // Optional phase-comparison bracket between x1 and x2
        val p1 = controller.engine.evaluateParticle(selectedXM)
        val p1x = (((selectedXM - xStart) / xSpan) * size.width).toFloat()
        val p1y = midY - ((p1.displacementYM / yScale).coerceIn(-1.2, 1.2) * halfH).toFloat()
        if (showPhaseComparison) {
          val p2 = controller.engine.evaluateParticle(comparisonXM)
          val p2x = (((comparisonXM - xStart) / xSpan) * size.width).toFloat()
          val p2y = midY - ((p2.displacementYM / yScale).coerceIn(-1.2, 1.2) * halfH).toFloat()
          drawLine(LabViolet.copy(alpha = 0.65f), Offset(p1x, size.height - 16f), Offset(p2x, size.height - 16f), strokeWidth = 2f)
          drawLine(LabCoral.copy(alpha = 0.6f), Offset(p2x, 12f), Offset(p2x, size.height - 10f), strokeWidth = 1.4f, pathEffect = dashEffect)
          drawCircle(LabCoral.copy(alpha = 0.25f), radius = 10f, center = Offset(p2x, p2y))
          drawCircle(LabCoral, radius = 5.5f, center = Offset(p2x, p2y))
        }

        // Highlighted medium particle x1 with vertical guide & transverse velocity vector
        drawLine(LabCyan.copy(alpha = 0.65f), Offset(p1x, 12f), Offset(p1x, size.height - 10f), strokeWidth = 1.4f, pathEffect = dashEffect)
        val maxVy = controller.engine.parameters.maxParticleSpeedMPerS.coerceAtLeast(0.1)
        val vyLen = ((p1.transverseVelocityMPerS / maxVy).coerceIn(-1.0, 1.0) * 32.0).toFloat()
        if (kotlin.math.abs(vyLen) > 2f) {
          drawLine(LabCyan, Offset(p1x, p1y), Offset(p1x, p1y - vyLen), strokeWidth = 2.6f, cap = StrokeCap.Round)
        }
        drawCircle(LabCyan.copy(alpha = 0.28f), radius = 11f, center = Offset(p1x, p1y))
        drawCircle(LabCyan, radius = 6f, center = Offset(p1x, p1y))
        drawCircle(LabTextPrimary, radius = 6f, center = Offset(p1x, p1y), style = Stroke(width = 1.4f))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("0 m", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabTextSecondary)
        Text(stringResource(R.string.w21_medium_note), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextMuted)
        Text("8 m", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabTextSecondary)
      }
    }
  }
}

/** Temporal displacement-versus-time graph `y(x₁, t)` (plus optional `y(x₂, t)` comparison). */
@Composable
fun WavePropagationTemporalCanvasCard(
  controller: WavePropagationController,
  particleHistory: List<WaveTemporalSample>,
  comparisonHistory: List<WaveTemporalSample>,
  temporalWindowEndSeconds: Double,
  amplitudeM: Double,
  showPhaseComparison: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w21_temporal_canvas)
  val path1 = remember { Path() }
  val path2 = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w21_temporal_card"),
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
          text = stringResource(R.string.w21_section_temporal),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = String.format(Locale.US, "0 → %.2f s", temporalWindowEndSeconds),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(112.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w21_temporal_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val midY = size.height * 0.5f
        val halfH = (size.height * 0.5f - 10f).coerceAtLeast(10f)
        val tSpan = temporalWindowEndSeconds.coerceAtLeast(0.5)
        val yScale = amplitudeM.coerceAtLeast(0.5)

        drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.2f)
        drawLine(GridMinorColor, Offset(0f, midY - halfH * 0.5f), Offset(size.width, midY - halfH * 0.5f), pathEffect = dashEffect)
        drawLine(GridMinorColor, Offset(0f, midY + halfH * 0.5f), Offset(size.width, midY + halfH * 0.5f), pathEffect = dashEffect)

        if (showPhaseComparison && comparisonHistory.size >= 2) {
          path2.reset()
          for (i in comparisonHistory.indices) {
            val s = comparisonHistory[i]
            val px = ((s.tSeconds / tSpan) * size.width).toFloat()
            val py = midY - ((s.yM / yScale).coerceIn(-1.15, 1.15) * halfH).toFloat()
            if (i == 0) path2.moveTo(px, py) else path2.lineTo(px, py)
          }
          drawPath(path2, LabCoral.copy(alpha = 0.85f), style = Stroke(width = 1.8f, pathEffect = dashEffect, cap = StrokeCap.Round))
        }

        if (particleHistory.size >= 2) {
          path1.reset()
          for (i in particleHistory.indices) {
            val s = particleHistory[i]
            val px = ((s.tSeconds / tSpan) * size.width).toFloat()
            val py = midY - ((s.yM / yScale).coerceIn(-1.15, 1.15) * halfH).toFloat()
            if (i == 0) path1.moveTo(px, py) else path1.lineTo(px, py)
          }
          drawPath(path1, LabCyan, style = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        val cx = ((controller.engine.simulationTimeSeconds / tSpan).coerceIn(0.0, 1.0) * size.width).toFloat()
        drawLine(LabTextPrimary.copy(alpha = 0.55f), Offset(cx, 4f), Offset(cx, size.height - 4f), strokeWidth = 1.5f)
      }
    }
  }
}

@Composable
private fun W21LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}
