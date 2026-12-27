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
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import com.example.physics.waves.WavePhaseRelation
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Spatial wave displacement canvas showing Wave 1, optional Wave 2 & resultant sum,
 * phase markers at `x₁` and `x₂`, path-difference bracket `Δx`, and propagation direction.
 */
@Composable
fun WavePhaseSpatialCanvasCard(
  controller: WaveDisplacementPhaseController,
  selectedX1M: Double,
  selectedX2M: Double,
  showTwoWaveComparison: Boolean,
  direction: WavePropagationDirection,
  waveSpeedMPerS: Double,
  wavePhaseRelation: WavePhaseRelation,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w24_spatial_canvas)
  val p1Path = remember { Path() }
  val p2Path = remember { Path() }
  val sumPath = remember { Path() }
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w24_spatial_card"),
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
          text = stringResource(R.string.w24_section_spatial),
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
            text = if (showTwoWaveComparison) wavePhaseRelation.label else String.format(Locale.US, "%s v = %.2f m/s", direction.symbol, waveSpeedMPerS),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = if (showTwoWaveComparison && wavePhaseRelation == WavePhaseRelation.OPPOSITE_PHASE) LabCoral else LabAmberSoft,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W24LegendDot(LabCyan, "y₁ (x₁)")
        W24LegendDot(LabViolet, "x₂")
        if (showTwoWaveComparison) {
          W24LegendDot(LabCoral, "y₂")
          W24LegendDot(LabEmerald, "y₁ + y₂")
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(205.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w24_spatial_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val xStart = WaveDisplacementPhaseControlRanges.MEDIUM_START_M
        val xEnd = WaveDisplacementPhaseControlRanges.MEDIUM_END_M
        val xSpan = xEnd - xStart
        val midY = size.height * 0.50f
        val halfH = size.height * 0.36f
        val p = controller.engine.parameters
        val scale = if (showTwoWaveComparison) max(p.amplitude1M + p.amplitude2M, 0.8) else max(p.amplitude1M, 0.5)

        for (m in 1 until 8) {
          val gx = (m / xSpan * size.width).toFloat()
          drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
        }
        drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.2f, pathEffect = dash)

        val samples = 150
        p1Path.reset()
        p2Path.reset()
        sumPath.reset()
        for (i in 0..samples) {
          val xm = xStart + xSpan * (i.toDouble() / samples)
          val s = controller.engine.evaluate(xm)
          val px = (i.toFloat() / samples) * size.width
          val y1 = midY - ((s.displacement1M / scale).coerceIn(-1.15, 1.15) * halfH).toFloat()
          val y2 = midY - ((s.displacement2M / scale).coerceIn(-1.15, 1.15) * halfH).toFloat()
          val ys = midY - ((s.resultantDisplacementM / scale).coerceIn(-1.15, 1.15) * halfH).toFloat()
          if (i == 0) {
            p1Path.moveTo(px, y1)
            p2Path.moveTo(px, y2)
            sumPath.moveTo(px, ys)
          } else {
            p1Path.lineTo(px, y1)
            p2Path.lineTo(px, y2)
            sumPath.lineTo(px, ys)
          }
        }
        if (showTwoWaveComparison) {
          drawPath(p2Path, LabCoral.copy(alpha = 0.85f), style = Stroke(width = 2.0f, pathEffect = dash))
          drawPath(sumPath, LabEmerald, style = Stroke(width = 2.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawPath(p1Path, LabCyan, style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Path-difference bracket Δx between x₁ and x₂
        val s1 = controller.engine.evaluate(selectedX1M)
        val s2 = controller.engine.evaluate(selectedX2M)
        val x1Px = (((selectedX1M - xStart) / xSpan) * size.width).toFloat()
        val y1Px = midY - ((s1.displacement1M / scale).coerceIn(-1.15, 1.15) * halfH).toFloat()
        val x2Px = (((selectedX2M - xStart) / xSpan) * size.width).toFloat()
        val y2Px = midY - ((s2.displacement1M / scale).coerceIn(-1.15, 1.15) * halfH).toFloat()

        val bracketY = size.height - 14f
        drawLine(LabViolet.copy(alpha = 0.75f), Offset(x1Px, bracketY), Offset(x2Px, bracketY), strokeWidth = 2.2f)
        drawLine(LabCyan.copy(alpha = 0.55f), Offset(x1Px, midY), Offset(x1Px, y1Px), strokeWidth = 2.2f)
        drawLine(LabViolet.copy(alpha = 0.55f), Offset(x2Px, midY), Offset(x2Px, y2Px), strokeWidth = 2.2f)
        drawLine(LabCyan.copy(alpha = 0.35f), Offset(x1Px, 12f), Offset(x1Px, bracketY), strokeWidth = 1.2f, pathEffect = dash)
        drawLine(LabViolet.copy(alpha = 0.35f), Offset(x2Px, 12f), Offset(x2Px, bracketY), strokeWidth = 1.2f, pathEffect = dash)

        // Direction arrow near top
        val dirSign = if (direction == WavePropagationDirection.RIGHT) 1f else -1f
        val arrowCx = size.width * 0.5f
        drawW24Arrow(Offset(arrowCx - dirSign * 22f, 14f), Offset(arrowCx + dirSign * 22f, 14f), LabAmberSoft, 2.4f)

        // Phase marker beads at x₁ and x₂
        drawCircle(LabCyan.copy(alpha = 0.28f), radius = 10f, center = Offset(x1Px, y1Px))
        drawCircle(LabCyan, radius = 5.5f, center = Offset(x1Px, y1Px))
        drawCircle(LabViolet.copy(alpha = 0.28f), radius = 10f, center = Offset(x2Px, y2Px))
        drawCircle(LabViolet, radius = 5.5f, center = Offset(x2Px, y2Px))
      }
    }
  }
}

/**
 * Interactive Phase Circle (phasor diagram) connecting circular phase angle `θ` directly to
 * vertical wave displacement `y = A sin(θ)`, plus spatial `x₂` and two-wave resultant phasors.
 */
@Composable
fun WavePhaseCircleCard(
  controller: WaveDisplacementPhaseController,
  selectedX1M: Double,
  selectedX2M: Double,
  showTwoWaveComparison: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w24_phase_circle)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w24_phase_circle_card"),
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
          text = stringResource(R.string.w24_section_circle),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = stringResource(R.string.w24_circle_hint),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(175.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w24_phase_circle_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val cx = size.width * 0.42f
        val cy = size.height * 0.50f
        val radius = (minOf(size.width * 0.34f, size.height * 0.39f)).coerceAtLeast(28f)
        val p = controller.engine.parameters
        val s1 = controller.engine.evaluate(selectedX1M)
        val s2 = controller.engine.evaluate(selectedX2M)
        val maxAmp = if (showTwoWaveComparison) max(p.amplitude1M + p.amplitude2M, 0.5) else max(p.amplitude1M, 0.5)

        // Axes & reference circle
        drawLine(GridMajorColor, Offset(cx - radius * 1.18f, cy), Offset(cx + radius * 1.18f, cy), strokeWidth = 1.2f, pathEffect = dash)
        drawLine(GridMajorColor, Offset(cx, cy - radius * 1.18f), Offset(cx, cy + radius * 1.18f), strokeWidth = 1.2f, pathEffect = dash)
        drawCircle(GridMajorColor, radius = radius, center = Offset(cx, cy), style = Stroke(width = 1.5f))

        // Side vertical projection axis showing y = A sin(θ)
        val projX = cx + radius * 1.48f
        drawLine(GridMajorColor, Offset(projX, cy - radius), Offset(projX, cy + radius), strokeWidth = 1.4f)

        val r1 = ((p.amplitude1M / maxAmp) * radius).toFloat()
        val tip1 = Offset(cx + r1 * cos(s1.rawPhase1Rad).toFloat(), cy - r1 * sin(s1.rawPhase1Rad).toFloat())
        val tipX2 = Offset(cx + r1 * cos(s2.rawPhase1Rad).toFloat(), cy - r1 * sin(s2.rawPhase1Rad).toFloat())

        // Arc between x1 and x2 phases (spatial phase difference Δφ_spatial)
        val startDeg = -(s1.wrappedPhase1Rad * 180.0 / PI).toFloat()
        val sweepRaw = (p.waveNumberRadPerM * (selectedX2M - selectedX1M))
        val wrappedSweep = com.example.physics.waves.WaveDisplacementPhaseParameters.wrapMinusPiToPi(sweepRaw)
        val sweepDeg = -(wrappedSweep * 180.0 / PI).toFloat()
        val arcR = (r1 * 0.48f).coerceAtLeast(14f)
        drawArc(
          color = LabViolet.copy(alpha = 0.75f),
          startAngle = startDeg,
          sweepAngle = sweepDeg,
          useCenter = false,
          topLeft = Offset(cx - arcR, cy - arcR),
          size = Size(arcR * 2f, arcR * 2f),
          style = Stroke(width = 2.4f),
        )

        // x2 phasor (violet)
        drawLine(LabViolet, Offset(cx, cy), tipX2, strokeWidth = 2.2f, cap = StrokeCap.Round)
        drawCircle(LabViolet, radius = 4.6f, center = tipX2)

        if (showTwoWaveComparison) {
          val r2 = ((p.amplitude2M / maxAmp) * radius).toFloat()
          val tip2 = Offset(cx + r2 * cos(s1.rawPhase2Rad).toFloat(), cy - r2 * sin(s1.rawPhase2Rad).toFloat())
          drawLine(LabCoral, Offset(cx, cy), tip2, strokeWidth = 2.4f, cap = StrokeCap.Round)
          drawCircle(LabCoral, radius = 4.8f, center = tip2)

          val resX = tip1.x + (tip2.x - cx)
          val resY = tip1.y + (tip2.y - cy)
          val tipRes = Offset(resX, resY)
          drawLine(LabEmerald, Offset(cx, cy), tipRes, strokeWidth = 3.0f, cap = StrokeCap.Round)
          drawCircle(LabEmerald, radius = 5.4f, center = tipRes)
          drawLine(LabEmerald.copy(alpha = 0.45f), tipRes, Offset(projX, resY), strokeWidth = 1.4f, pathEffect = dash)
          drawCircle(LabEmerald, radius = 5.0f, center = Offset(projX, resY))
        }

        // Primary x1 phasor (cyan) + projection to vertical y axis
        drawLine(LabCyan, Offset(cx, cy), tip1, strokeWidth = 2.8f, cap = StrokeCap.Round)
        drawLine(LabCyan.copy(alpha = 0.55f), tip1, Offset(projX, tip1.y), strokeWidth = 1.4f, pathEffect = dash)
        drawCircle(LabCyan, radius = 5.4f, center = tip1)
        drawCircle(LabCyan, radius = 4.8f, center = Offset(projX, tip1.y))
        drawCircle(LabTextPrimary, radius = 2.6f, center = Offset(cx, cy))
      }
    }
  }
}

private fun DrawScope.drawW24Arrow(start: Offset, end: Offset, color: Color, strokeWidth: Float) {
  drawLine(color, start, end, strokeWidth = strokeWidth, cap = StrokeCap.Round)
  val dx = end.x - start.x
  val dy = end.y - start.y
  if (abs(dx) + abs(dy) < 4f) return
  val angle = atan2(dy.toDouble(), dx.toDouble())
  val head = 7.0
  val spread = 0.48
  drawLine(color, end, Offset(end.x - (head * cos(angle - spread)).toFloat(), end.y - (head * sin(angle - spread)).toFloat()), strokeWidth, cap = StrokeCap.Round)
  drawLine(color, end, Offset(end.x - (head * cos(angle + spread)).toFloat(), end.y - (head * sin(angle + spread)).toFloat()), strokeWidth, cap = StrokeCap.Round)
}

@Composable
private fun W24LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}
