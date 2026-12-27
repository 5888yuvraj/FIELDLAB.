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
import com.example.physics.waves.WaveEnergyMode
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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Animated transverse stretched string canvas highlighting a local oscillating segment at `x₁`,
 * perpendicular particle velocity vector, and signed horizontal energy-flow arrow `P(x₁, t)`.
 */
@Composable
fun WaveEnergyStringCanvasCard(
  controller: WaveEnergyPowerController,
  mode: WaveEnergyMode,
  direction: WavePropagationDirection,
  waveSpeedMPerS: Double,
  selectedXM: Double,
  isSmallSlopeValid: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w25_string_canvas)
  val wavePath = remember { Path() }
  val segPath = remember { Path() }
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w25_string_card"),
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
          text = if (mode == WaveEnergyMode.TRAVELING) {
            stringResource(R.string.w25_title_traveling)
          } else {
            stringResource(R.string.w25_title_standing)
          },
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
            text = if (mode == WaveEnergyMode.TRAVELING) {
              String.format(Locale.US, "%s v = %.1f m/s", direction.symbol, waveSpeedMPerS)
            } else {
              String.format(Locale.US, "P̄ = 0 W (v = %.1f m/s)", waveSpeedMPerS)
            },
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = if (mode == WaveEnergyMode.TRAVELING) LabAmberSoft else LabViolet,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W25LegendDot(LabCyan, stringResource(R.string.w25_legend_segment))
        W25LegendDot(LabEmerald, "P > 0 (+x)")
        W25LegendDot(LabCoral, "P < 0 (−x)")
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(195.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w25_string_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val xStart = WaveEnergyPowerControlRanges.STRING_START_M
        val xEnd = WaveEnergyPowerControlRanges.STRING_END_M
        val xSpan = xEnd - xStart
        val midY = size.height * 0.54f
        val halfH = size.height * 0.34f
        val p = controller.engine.parameters
        val scale = max(p.amplitudeM, 0.05)

        for (m in 1 until 12) {
          if (m % 2 == 0) {
            val gx = (m / xSpan * size.width).toFloat()
            drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
          }
        }
        drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.2f, pathEffect = dash)

        // Full string curve
        val samples = 140
        wavePath.reset()
        for (i in 0..samples) {
          val xm = xStart + xSpan * (i.toDouble() / samples)
          val y = controller.engine.evaluate(xm).displacementM
          val px = (i.toFloat() / samples) * size.width
          val py = midY - ((y / scale).coerceIn(-1.2, 1.2) * halfH).toFloat()
          if (i == 0) wavePath.moveTo(px, py) else wavePath.lineTo(px, py)
        }
        drawPath(wavePath, LabTextSecondary.copy(alpha = 0.85f), style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Highlighted string segment centered at selectedXM showing local oscillation
        val segHalfM = 0.45
        val sStart = (selectedXM - segHalfM).coerceAtLeast(xStart)
        val sEnd = (selectedXM + segHalfM).coerceAtMost(xEnd)
        segPath.reset()
        for (i in 0..16) {
          val xm = sStart + (sEnd - sStart) * (i / 16.0)
          val y = controller.engine.evaluate(xm).displacementM
          val px = (((xm - xStart) / xSpan) * size.width).toFloat()
          val py = midY - ((y / scale).coerceIn(-1.2, 1.2) * halfH).toFloat()
          if (i == 0) segPath.moveTo(px, py) else segPath.lineTo(px, py)
        }
        drawPath(segPath, LabCyan, style = Stroke(width = 4.6f, cap = StrokeCap.Round))

        // Observation particle & vertical velocity vs horizontal energy-flow arrow
        val s1 = controller.engine.evaluate(selectedXM)
        val x1Px = (((selectedXM - xStart) / xSpan) * size.width).toFloat()
        val y1Px = midY - ((s1.displacementM / scale).coerceIn(-1.2, 1.2) * halfH).toFloat()
        drawLine(LabCyan.copy(alpha = 0.45f), Offset(x1Px, 14f), Offset(x1Px, size.height - 14f), strokeWidth = 1.2f, pathEffect = dash)

        val maxVy = (p.angularFrequencyRadPerS * p.amplitudeM).coerceAtLeast(0.1)
        val vyLen = ((s1.particleVelocityMPerS / maxVy).coerceIn(-1.0, 1.0) * 32.0).toFloat()
        if (abs(vyLen) > 2.5f) {
          drawW25Arrow(Offset(x1Px, y1Px), Offset(x1Px, y1Px - vyLen), LabCyan, 2.5f)
        }

        // Signed horizontal power-flow vector P(x₁, t)
        val pMax = p.peakInstantaneousPowerWatts.coerceAtLeast(1e-6)
        val pRatio = (s1.instantaneousPowerWatts / pMax).coerceIn(-1.0, 1.0).toFloat()
        val pLen = pRatio * 46f
        val pColor = if (pRatio >= 0f) LabEmerald else LabCoral
        if (abs(pLen) > 3f) {
          val arrowEnd = (x1Px + pLen).coerceIn(6f, size.width - 6f)
          drawW25Arrow(Offset(x1Px, 20f), Offset(arrowEnd, 20f), pColor, 3.0f)
        }

        // Top propagation-direction cue for traveling wave
        if (mode == WaveEnergyMode.TRAVELING) {
          val dSign = if (direction == WavePropagationDirection.RIGHT) 1f else -1f
          drawW25Arrow(Offset(size.width * 0.5f - dSign * 22f, size.height - 14f), Offset(size.width * 0.5f + dSign * 22f, size.height - 14f), LabAmberSoft, 2.2f)
        }

        drawCircle(LabCyan.copy(alpha = 0.28f), radius = 10f, center = Offset(x1Px, y1Px))
        drawCircle(LabCyan, radius = 5.4f, center = Offset(x1Px, y1Px))
        drawCircle(LabTextPrimary, radius = 5.4f, center = Offset(x1Px, y1Px), style = Stroke(width = 1.3f))
      }

      if (!isSmallSlopeValid) {
        Text(
          text = stringResource(R.string.w25_small_slope_warning),
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = LabAmberSoft,
        )
      }
    }
  }
}

/**
 * Spatial energy-density distribution chart displaying `u_K(x,t)`, `u_P(x,t)`, total `u_tot(x,t)`,
 * and dashed cycle-averaged density `ē` along the string.
 */
@Composable
fun WaveEnergyDensityCanvasCard(
  controller: WaveEnergyPowerController,
  selectedXM: Double,
  averageEnergyDensityJPerM: Double,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w25_density_canvas)
  val kPath = remember { Path() }
  val pPath = remember { Path() }
  val totPath = remember { Path() }
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w25_density_card"),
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
          text = stringResource(R.string.w25_section_density),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = String.format(Locale.US, "ē = %.3f J/m", averageEnergyDensityJPerM),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabAmberSoft,
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W25LegendDot(LabCyan, "u_K")
        W25LegendDot(LabViolet, "u_P")
        W25LegendDot(LabEmerald, "u_tot")
        W25LegendDot(LabAmberSoft, "ē avg")
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(140.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w25_density_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val xStart = WaveEnergyPowerControlRanges.STRING_START_M
        val xEnd = WaveEnergyPowerControlRanges.STRING_END_M
        val xSpan = xEnd - xStart
        val baselineY = size.height - 12f
        val usableH = (size.height - 26f).coerceAtLeast(24f)
        val p = controller.engine.parameters
        // Peak total density = μ ω² A² for traveling or ½ μ ω² A² for standing
        val maxDens = max(p.linearMassDensityKgPerM * p.angularFrequencyRadPerS * p.angularFrequencyRadPerS * p.amplitudeM * p.amplitudeM, 1e-4)

        drawLine(GridMajorColor, Offset(0f, baselineY), Offset(size.width, baselineY), strokeWidth = 1.2f)
        val avgY = baselineY - ((averageEnergyDensityJPerM / maxDens).coerceIn(0.0, 1.0) * usableH).toFloat()
        drawLine(LabAmberSoft.copy(alpha = 0.7f), Offset(0f, avgY), Offset(size.width, avgY), strokeWidth = 1.4f, pathEffect = dash)

        val samples = 120
        kPath.reset()
        pPath.reset()
        totPath.reset()
        for (i in 0..samples) {
          val xm = xStart + xSpan * (i.toDouble() / samples)
          val s = controller.engine.evaluate(xm)
          val px = (i.toFloat() / samples) * size.width
          val yk = baselineY - ((s.kineticDensityJPerM / maxDens).coerceIn(0.0, 1.05) * usableH).toFloat()
          val yp = baselineY - ((s.potentialDensityJPerM / maxDens).coerceIn(0.0, 1.05) * usableH).toFloat()
          val yt = baselineY - ((s.totalDensityJPerM / maxDens).coerceIn(0.0, 1.05) * usableH).toFloat()
          if (i == 0) {
            kPath.moveTo(px, yk); pPath.moveTo(px, yp); totPath.moveTo(px, yt)
          } else {
            kPath.lineTo(px, yk); pPath.lineTo(px, yp); totPath.lineTo(px, yt)
          }
        }
        drawPath(totPath, LabEmerald, style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(kPath, LabCyan, style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(pPath, LabViolet, style = Stroke(width = 1.9f, pathEffect = dash))

        val x1Px = (((selectedXM - xStart) / xSpan) * size.width).toFloat()
        drawLine(LabCyan.copy(alpha = 0.5f), Offset(x1Px, 8f), Offset(x1Px, baselineY), strokeWidth = 1.2f, pathEffect = dash)
      }
    }
  }
}

private fun DrawScope.drawW25Arrow(start: Offset, end: Offset, color: Color, strokeWidth: Float) {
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
private fun W25LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}
