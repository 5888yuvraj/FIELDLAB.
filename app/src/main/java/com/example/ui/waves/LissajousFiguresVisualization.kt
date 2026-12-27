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
import androidx.compose.ui.geometry.Size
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
import com.example.physics.waves.LissajousGeometry
import com.example.physics.waves.TrajectoryPoint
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
import kotlin.math.max
import kotlin.math.min

/**
 * Large geometry-focused Lissajous figure canvas with reference axes, optional symmetry guides,
 * marked boundary lobes (amber), detected self-intersections (coral rings), optional rolling live
 * trace, and moving particle marker.
 */
@Composable
fun LissajousFiguresCanvasCard(
  controller: LissajousFiguresController,
  trajectory: List<TrajectoryPoint>,
  geometry: LissajousGeometry,
  axisScale: Double,
  deltaDeg: Double,
  showTrace: Boolean,
  showGuides: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w20_figure_canvas)
  val curvePath = remember { Path() }
  val tracePath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w20_figure_card"),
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
          text = geometry.classification,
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
            text = String.format(Locale.US, "%d:%d · δ = %.0f°", geometry.reducedP, geometry.reducedQ, deltaDeg),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabEmerald,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W20LegendDot(LabEmerald, stringResource(R.string.w20_legend_curve))
        if (showTrace) W20LegendDot(LabViolet, stringResource(R.string.w20_legend_trace))
        if (showGuides) {
          W20LegendDot(LabAmberSoft, stringResource(R.string.w20_legend_lobes))
          W20LegendDot(LabCoral, stringResource(R.string.w20_legend_crossings))
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(268.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w20_figure_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val snap = controller.engine.snapshot()
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val margin = 22f
        val halfSpan = (min(size.width, size.height) * 0.5f - margin).coerceAtLeast(30f)
        val scalePx = halfSpan / axisScale.coerceAtLeast(0.5).toFloat()

        // Reference axes
        drawLine(GridMajorColor, Offset(cx - halfSpan - 8f, cy), Offset(cx + halfSpan + 8f, cy), strokeWidth = 1.4f)
        drawLine(GridMajorColor, Offset(cx, cy - halfSpan - 8f), Offset(cx, cy + halfSpan + 8f), strokeWidth = 1.4f)

        // Optional bounding box & verified symmetry guides
        if (showGuides) {
          val bxMin = cx + geometry.bounds.xMin.toFloat() * scalePx
          val bxMax = cx + geometry.bounds.xMax.toFloat() * scalePx
          val byTop = cy - geometry.bounds.yMax.toFloat() * scalePx
          val byBot = cy - geometry.bounds.yMin.toFloat() * scalePx
          drawRect(
            color = LabBorderSubtle.copy(alpha = 0.5f),
            topLeft = Offset(bxMin, byTop),
            size = Size((bxMax - bxMin).coerceAtLeast(0f), (byBot - byTop).coerceAtLeast(0f)),
            style = Stroke(width = 1f, pathEffect = dashEffect),
          )
          if (geometry.symmetry.acrossDiagonalPos) {
            drawLine(LabCyan.copy(alpha = 0.35f), Offset(cx - halfSpan, cy + halfSpan), Offset(cx + halfSpan, cy - halfSpan), strokeWidth = 1.2f, pathEffect = dashEffect)
          }
          if (geometry.symmetry.acrossDiagonalNeg) {
            drawLine(LabCyan.copy(alpha = 0.35f), Offset(cx - halfSpan, cy - halfSpan), Offset(cx + halfSpan, cy + halfSpan), strokeWidth = 1.2f, pathEffect = dashEffect)
          }
          if (geometry.symmetry.acrossXAxis) {
            drawLine(LabEmerald.copy(alpha = 0.38f), Offset(cx - halfSpan, cy), Offset(cx + halfSpan, cy), strokeWidth = 1.8f)
          }
          if (geometry.symmetry.acrossYAxis) {
            drawLine(LabEmerald.copy(alpha = 0.38f), Offset(cx, cy - halfSpan), Offset(cx, cy + halfSpan), strokeWidth = 1.8f)
          }
        }

        // Exact closed analytical Lissajous figure
        if (trajectory.size >= 2) {
          curvePath.reset()
          for (i in trajectory.indices) {
            val pt = trajectory[i]
            val px = cx + pt.xM.toFloat() * scalePx
            val py = cy - pt.yM.toFloat() * scalePx
            if (i == 0) curvePath.moveTo(px, py) else curvePath.lineTo(px, py)
          }
          drawPath(
            curvePath,
            LabEmerald.copy(alpha = if (showTrace) 0.42f else 0.9f),
            style = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
        }

        // Optional rolling live trace
        if (showTrace) {
          val buf = controller.sampleBuffer
          val count = buf.size
          if (count >= 2) {
            tracePath.reset()
            for (i in 0 until count) {
              val px = cx + buf.x1At(i).toFloat() * scalePx
              val py = cy - buf.x2At(i).toFloat() * scalePx
              if (i == 0) tracePath.moveTo(px, py) else tracePath.lineTo(px, py)
            }
            drawPath(
              tracePath,
              LabViolet.copy(alpha = 0.88f),
              style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
          }
        }

        // Marked lobes and self-intersections
        if (showGuides) {
          geometry.horizontalLobes.forEach { pt ->
            drawCircle(LabAmberSoft, radius = 4.2f, center = Offset(cx + pt.x.toFloat() * scalePx, cy - pt.y.toFloat() * scalePx))
          }
          geometry.verticalLobes.forEach { pt ->
            drawCircle(LabAmberSoft, radius = 4.2f, center = Offset(cx + pt.x.toFloat() * scalePx, cy - pt.y.toFloat() * scalePx))
          }
          geometry.crossings.forEach { pt ->
            val center = Offset(cx + pt.x.toFloat() * scalePx, cy - pt.y.toFloat() * scalePx)
            drawCircle(LabCanvasBg, radius = 5.5f, center = center)
            drawCircle(LabCoral, radius = 5.5f, center = center, style = Stroke(width = 2f))
          }
        }

        // Live particle marker
        val px = cx + snap.x.toFloat() * scalePx
        val py = cy - snap.y.toFloat() * scalePx
        drawCircle(LabEmerald.copy(alpha = 0.25f), radius = 12f, center = Offset(px, py))
        drawCircle(LabEmerald, radius = 6.2f, center = Offset(px, py))
        drawCircle(LabTextPrimary, radius = 6.2f, center = Offset(px, py), style = Stroke(width = 1.5f))
      }

      Text(
        text = geometry.explanation,
        style = MaterialTheme.typography.bodySmall,
        color = LabTextSecondary,
        lineHeight = 17.sp,
      )
    }
  }
}

/** Compact synchronized `x(t)` and `y(t)` component graph reading from the rolling trace buffer. */
@Composable
fun LissajousComponentGraphCard(
  controller: LissajousFiguresController,
  axisScale: Double,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w20_components_canvas)
  val pathX = remember { Path() }
  val pathY = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w20_components_card"),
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
          text = stringResource(R.string.w20_section_components),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          W20LegendDot(LabCyan, "x(t)")
          W20LegendDot(LabCoral, "y(t)")
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(92.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w20_components_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val midY = size.height * 0.5f
        val halfH = (size.height * 0.5f - 8f).coerceAtLeast(10f)
        drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.1f)
        drawLine(GridMinorColor, Offset(0f, midY - halfH * 0.5f), Offset(size.width, midY - halfH * 0.5f), pathEffect = dashEffect)
        drawLine(GridMinorColor, Offset(0f, midY + halfH * 0.5f), Offset(size.width, midY + halfH * 0.5f), pathEffect = dashEffect)

        val buf = controller.sampleBuffer
        val count = buf.size
        if (count < 2) return@Canvas
        val tStart = buf.oldestTime
        val tSpan = max(buf.latestTime - tStart, 4.0)
        val scale = axisScale.coerceAtLeast(0.5)

        pathX.reset()
        pathY.reset()
        for (i in 0 until count) {
          val xp = (((buf.timeAt(i) - tStart) / tSpan) * size.width).toFloat()
          val yx = midY - ((buf.x1At(i) / scale).coerceIn(-1.1, 1.1) * halfH).toFloat()
          val yy = midY - ((buf.x2At(i) / scale).coerceIn(-1.1, 1.1) * halfH).toFloat()
          if (i == 0) {
            pathX.moveTo(xp, yx)
            pathY.moveTo(xp, yy)
          } else {
            pathX.lineTo(xp, yx)
            pathY.lineTo(xp, yy)
          }
        }
        drawPath(pathX, LabCyan, style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(pathY, LabCoral, style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
      }
    }
  }
}

@Composable
private fun W20LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}
