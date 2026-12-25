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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.DampingRegime
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/** Accent color associated with each damping regime returned by Stage 6C [DampingRegime]. */
internal fun regimeAccentColor(regime: DampingRegime): Color = when (regime) {
  DampingRegime.UNDERDAMPED -> LabCyan
  DampingRegime.CRITICALLY_DAMPED -> LabEmerald
  DampingRegime.OVERDAMPED -> LabAmberSoft
}

/**
 * Interactive 2D spring-mass-damper Canvas visualization driven strictly by [DampedOscillatorController.engine].
 *
 * Displays parallel spring and viscous dashpot damper anchored to a fixed left support wall,
 * moving mass block, equilibrium line (`x = 0`), signed displacement arrow, and motion arrow.
 */
@Composable
fun DampedOscillatorCard(
  controller: DampedOscillatorController,
  amplitudeScaleM: Double,
  massKg: Double,
  regime: DampingRegime,
  modifier: Modifier = Modifier,
) {
  val springPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
  val contentDesc = stringResource(R.string.cd_damped_oscillator_canvas)
  val traceColor = regimeAccentColor(regime)

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabSurfaceElevated.copy(alpha = 0.65f))
          .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.damped_section_visual),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(9.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          DampedLegendDot(color = LabTextMuted, label = "EQ")
          DampedLegendDot(color = LabCyan, label = "k")
          DampedLegendDot(color = LabAmber, label = "b")
          DampedLegendDot(color = LabEmerald, label = "v")
        }
      }

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg),
      ) {
        Canvas(
          modifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("damped_oscillator_canvas"),
        ) {
          @Suppress("UNUSED_EXPRESSION")
          controller.canvasTick.longValue

          val engine = controller.engine
          val x = engine.displacement
          val v = engine.velocity
          val b = engine.parameters.dampingCoefficient
          val w = size.width
          val h = size.height
          val centerY = h * 0.50f
          val springY = centerY - 22.dp.toPx()
          val damperY = centerY + 22.dp.toPx()
          val wallWidth = 18.dp.toPx()
          val massWidth = 54.dp.toPx()
          val massHeight = 74.dp.toPx()
          val halfMassW = massWidth * 0.5f

          // Subtle laboratory grid backdrop
          val minorStep = 24.dp.toPx()
          val majorStep = 72.dp.toPx()
          var gx = minorStep
          while (gx < w) {
            drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            gx += minorStep
          }
          var gy = minorStep
          while (gy < h) {
            drawLine(GridMinorColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            gy += minorStep
          }
          gx = majorStep
          while (gx < w) {
            drawLine(GridMajorColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            gx += majorStep
          }

          val trackLeft = wallWidth
          val trackRight = w - 16.dp.toPx()
          val minSpanMargin = 38.dp.toPx()
          val eqX = trackLeft + (trackRight - trackLeft) * 0.58f
          val maxTravelPx = max(
            24f,
            minOf(eqX - trackLeft - halfMassW - minSpanMargin, trackRight - eqX - halfMassW - 10.dp.toPx()),
          )
          val safeScale = max(0.2, amplitudeScaleM)
          val pxPerMeter = maxTravelPx / safeScale.toFloat()
          val clampedX = x.coerceIn(-safeScale, safeScale).toFloat()
          val massCenterX = eqX + clampedX * pxPerMeter
          val massLeftX = massCenterX - halfMassW
          val massTopY = centerY - massHeight * 0.5f

          // Subtle horizontal guide rail
          drawLine(
            color = LabBorderSubtle.copy(alpha = 0.7f),
            start = Offset(trackLeft, centerY),
            end = Offset(trackRight, centerY),
            strokeWidth = 1.4.dp.toPx(),
          )

          // Fixed left support wall with machined hatching
          drawRect(
            color = LabSurfaceContainer,
            topLeft = Offset(0f, h * 0.14f),
            size = Size(wallWidth, h * 0.72f),
          )
          var hatchY = h * 0.16f
          while (hatchY < h * 0.86f) {
            drawLine(
              color = LabBorderSubtle,
              start = Offset(2.dp.toPx(), hatchY),
              end = Offset(wallWidth - 2.dp.toPx(), hatchY - 12.dp.toPx()),
              strokeWidth = 1.5.dp.toPx(),
            )
            hatchY += 12.dp.toPx()
          }
          drawLine(
            color = LabTextSecondary,
            start = Offset(wallWidth, h * 0.14f),
            end = Offset(wallWidth, h * 0.86f),
            strokeWidth = 2.5.dp.toPx(),
          )

          // Dashed equilibrium line (x = 0) and bottom ruler ticks
          drawLine(
            color = LabTextMuted.copy(alpha = 0.85f),
            start = Offset(eqX, h * 0.14f),
            end = Offset(eqX, h * 0.86f),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = dashEffect,
          )
          drawLine(
            color = LabBorderSubtle,
            start = Offset(eqX - maxTravelPx, h * 0.86f),
            end = Offset(eqX + maxTravelPx, h * 0.86f),
            strokeWidth = 1.dp.toPx(),
          )
          for (tick in -2..2) {
            val tx = eqX + (tick * 0.5f) * maxTravelPx
            val tickH = if (tick == 0) 9.dp.toPx() else 5.dp.toPx()
            drawLine(
              color = if (tick == 0) LabTextSecondary else LabTextMuted,
              start = Offset(tx, h * 0.86f - tickH * 0.5f),
              end = Offset(tx, h * 0.86f + tickH * 0.5f),
              strokeWidth = 1.5.dp.toPx(),
            )
          }

          // Top branch: coiled linear spring connected to wall and mass block
          val anchorX = wallWidth
          val springEndX = massLeftX
          val leadIn = 12.dp.toPx().coerceAtMost((springEndX - anchorX) * 0.18f)
          val coilStart = anchorX + leadIn
          val coilEnd = springEndX - leadIn
          val coilCount = 10
          val coilRadius = 11.dp.toPx()
          springPath.reset()
          springPath.moveTo(anchorX, springY)
          springPath.lineTo(coilStart, springY)
          if (coilEnd > coilStart + 1f) {
            val halfCoils = coilCount * 2
            val dxCoil = (coilEnd - coilStart) / halfCoils
            for (i in 1 until halfCoils) {
              val px = coilStart + i * dxCoil
              val py = springY + if (i % 2 == 1) -coilRadius else coilRadius
              springPath.lineTo(px, py)
            }
          }
          springPath.lineTo(coilEnd, springY)
          springPath.lineTo(springEndX, springY)
          drawPath(
            path = springPath,
            color = LabCyan.copy(alpha = 0.92f),
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
          drawCircle(color = LabTextPrimary, radius = 3.dp.toPx(), center = Offset(anchorX, springY))

          // Bottom branch: viscous dashpot damper (wall-mounted cylinder + moving piston)
          val cylHalfH = 11.dp.toPx()
          val spanTotal = max(24f, eqX - trackLeft - halfMassW)
          val cylStartX = anchorX + 12.dp.toPx()
          val cylLength = (spanTotal * 0.44f).coerceAtLeast(30.dp.toPx())
          val cylEndX = (cylStartX + cylLength).coerceAtMost(massLeftX - 8.dp.toPx())
          val vRef = max(0.5, safeScale * max(1.0, engine.omega0))
          val dampingActivity = if (b > 0.0) ((abs(v) / vRef) * (0.4 + 0.6 * (b / 20.0).coerceAtMost(1.0))).coerceIn(0.0, 1.0).toFloat() else 0f
          val damperColor = if (b > 0.0) LabAmber else LabTextMuted

          // Wall mounting rod to dashpot cylinder
          drawLine(
            color = damperColor.copy(alpha = 0.85f),
            start = Offset(anchorX, damperY),
            end = Offset(cylStartX, damperY),
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round,
          )
          // Translucent viscous fluid chamber
          val chamberW = max(8f, cylEndX - cylStartX)
          drawRect(
            color = damperColor.copy(alpha = 0.10f + 0.24f * dampingActivity),
            topLeft = Offset(cylStartX, damperY - cylHalfH),
            size = Size(chamberW, cylHalfH * 2f),
          )
          // Open-ended C-shaped cylinder walls (left, top, bottom)
          drawLine(damperColor, Offset(cylStartX, damperY - cylHalfH), Offset(cylStartX, damperY + cylHalfH), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
          drawLine(damperColor, Offset(cylStartX, damperY - cylHalfH), Offset(cylEndX, damperY - cylHalfH), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
          drawLine(damperColor, Offset(cylStartX, damperY + cylHalfH), Offset(cylEndX, damperY + cylHalfH), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)

          // Moving piston head inside cylinder & rod to mass block
          val pistonX = (cylStartX + chamberW * (0.52f + 0.34f * (x / safeScale).toFloat()))
            .coerceIn(cylStartX + 4.dp.toPx(), cylEndX - 3.dp.toPx())
          drawLine(
            color = if (b > 0.0) LabAmberSoft else LabTextSecondary,
            start = Offset(pistonX, damperY - cylHalfH + 3.dp.toPx()),
            end = Offset(pistonX, damperY + cylHalfH - 3.dp.toPx()),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
          )
          drawLine(
            color = damperColor.copy(alpha = 0.9f),
            start = Offset(pistonX, damperY),
            end = Offset(massLeftX, damperY),
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round,
          )
          drawCircle(color = LabTextPrimary, radius = 3.dp.toPx(), center = Offset(anchorX, damperY))

          // Displacement bracket/arrow below mass from equilibrium (x = 0) to mass center
          val dispY = massTopY + massHeight + 12.dp.toPx()
          if (abs(massCenterX - eqX) > 4f) {
            drawDampedArrowHorizontal(
              startX = eqX,
              endX = massCenterX,
              y = dispY,
              color = traceColor,
              strokePx = 2.2.dp.toPx(),
              headPx = 6.5.dp.toPx(),
            )
          } else {
            drawCircle(color = traceColor, radius = 3.dp.toPx(), center = Offset(eqX, dispY))
          }

          // Moving mass block
          drawRoundRect(
            brush = Brush.verticalGradient(
              colors = listOf(LabSurfaceContainer, LabSurfaceElevated),
              startY = massTopY,
              endY = massTopY + massHeight,
            ),
            topLeft = Offset(massLeftX, massTopY),
            size = Size(massWidth, massHeight),
            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
          )
          drawRoundRect(
            color = traceColor,
            topLeft = Offset(massLeftX, massTopY),
            size = Size(massWidth, massHeight),
            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
            style = Stroke(width = 2.dp.toPx()),
          )
          // Center crosshair on mass
          drawLine(
            color = traceColor.copy(alpha = 0.55f),
            start = Offset(massCenterX - 6.dp.toPx(), centerY),
            end = Offset(massCenterX + 6.dp.toPx(), centerY),
            strokeWidth = 1.4.dp.toPx(),
          )
          drawLine(
            color = traceColor.copy(alpha = 0.55f),
            start = Offset(massCenterX, centerY - 6.dp.toPx()),
            end = Offset(massCenterX, centerY + 6.dp.toPx()),
            strokeWidth = 1.4.dp.toPx(),
          )

          // Velocity / motion direction arrow above mass block
          val vY = massTopY - 12.dp.toPx()
          val vNorm = (v / vRef).coerceIn(-1.0, 1.0).toFloat()
          if (abs(v) > 1e-3 && abs(vNorm) > 0.025f) {
            val arrowLen = max(14.dp.toPx(), abs(vNorm) * 44.dp.toPx()) * if (v > 0.0) 1f else -1f
            drawDampedArrowHorizontal(
              startX = massCenterX,
              endX = (massCenterX + arrowLen).coerceIn(trackLeft + 6f, trackRight - 6f),
              y = vY,
              color = LabEmerald,
              strokePx = 2.4.dp.toPx(),
              headPx = 7.dp.toPx(),
            )
          } else {
            drawCircle(color = LabEmerald.copy(alpha = 0.65f), radius = 3.dp.toPx(), center = Offset(massCenterX, vY))
          }
        }

        // Ruler labels along bottom edge
        Row(
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = String.format(Locale.US, "−%.2f m", amplitudeScaleM),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
          Text(
            text = String.format(Locale.US, "EQ 0 m • %.1f kg", massKg),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextSecondary,
          )
          Text(
            text = String.format(Locale.US, "+%.2f m", amplitudeScaleM),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
        }
      }
    }
  }
}

/**
 * Live displacement-versus-time oscilloscope plotting actual numerical samples from
 * [DampedOscillatorController.sampleBuffer] with a bounded rolling window.
 */
@Composable
fun DampedDisplacementTimeGraphCard(
  controller: DampedOscillatorController,
  amplitudeScaleM: Double,
  regime: DampingRegime,
  modifier: Modifier = Modifier,
) {
  val linePath = remember { Path() }
  val fillPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }
  val contentDesc = stringResource(R.string.cd_damped_displacement_graph)
  val windowSeconds = DampedOscillatorController.GRAPH_WINDOW_SECONDS
  val safeScale = max(0.2, amplitudeScaleM)
  val traceColor = regimeAccentColor(regime)

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabSurfaceElevated.copy(alpha = 0.65f))
          .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.damped_section_graph),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "%.0f s window", windowSeconds),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(start = 6.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier
            .height(136.dp)
            .padding(end = 4.dp),
          verticalArrangement = Arrangement.SpaceBetween,
          horizontalAlignment = Alignment.End,
        ) {
          Text(
            text = String.format(Locale.US, "+%.2f", safeScale),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
          Text(
            text = "0.00",
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextSecondary,
          )
          Text(
            text = String.format(Locale.US, "−%.2f", safeScale),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
        }

        Canvas(
          modifier = Modifier
            .weight(1f)
            .height(136.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("damped_displacement_graph"),
        ) {
          @Suppress("UNUSED_EXPRESSION")
          controller.canvasTick.longValue

          val buf = controller.sampleBuffer
          val w = size.width
          val h = size.height
          val zeroY = h * 0.5f
          val halfPlotH = h * 0.44f

          for (i in 0..5) {
            val gx = w * (i / 5f)
            drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
          }
          drawLine(GridMajorColor, Offset(0f, zeroY - halfPlotH), Offset(w, zeroY - halfPlotH), strokeWidth = 1f)
          drawLine(GridMajorColor, Offset(0f, zeroY + halfPlotH), Offset(w, zeroY + halfPlotH), strokeWidth = 1f)

          // Zero-displacement equilibrium line
          drawLine(
            color = LabTextSecondary.copy(alpha = 0.7f),
            start = Offset(0f, zeroY),
            end = Offset(w, zeroY),
            strokeWidth = 1.4.dp.toPx(),
            pathEffect = dashEffect,
          )

          if (buf.size > 0) {
            val latestT = buf.latestTime
            val tStart = if (latestT > windowSeconds) latestT - windowSeconds else 0.0
            val tSpan = windowSeconds

            linePath.reset()
            fillPath.reset()
            var started = false
            var firstX = 0f
            var lastX = 0f
            var lastY = zeroY

            for (i in 0 until buf.size) {
              val t = buf.timeAt(i)
              if (t < tStart - 1e-6) continue
              val xVal = buf.displacementAt(i)
              val px = (((t - tStart) / tSpan).coerceIn(0.0, 1.0) * w).toFloat()
              val py = (zeroY - (xVal / safeScale).coerceIn(-1.05, 1.05).toFloat() * halfPlotH)
              if (!started) {
                linePath.moveTo(px, py)
                fillPath.moveTo(px, zeroY)
                fillPath.lineTo(px, py)
                firstX = px
                started = true
              } else {
                linePath.lineTo(px, py)
                fillPath.lineTo(px, py)
              }
              lastX = px
              lastY = py
            }

            if (started) {
              if (lastX > firstX) {
                fillPath.lineTo(lastX, zeroY)
                fillPath.close()
                drawPath(
                  path = fillPath,
                  brush = Brush.verticalGradient(
                    colors = listOf(traceColor.copy(alpha = 0.16f), Color.Transparent),
                    startY = zeroY - halfPlotH,
                    endY = zeroY + halfPlotH,
                  ),
                )
              }
              drawPath(
                path = linePath,
                color = traceColor,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
              )
              drawCircle(color = traceColor.copy(alpha = 0.28f), radius = 8.dp.toPx(), center = Offset(lastX, lastY))
              drawCircle(color = traceColor, radius = 3.5.dp.toPx(), center = Offset(lastX, lastY))
            }
          }
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(start = 44.dp, end = 12.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "x (m)",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = traceColor,
        )
        Text(
          text = "t (s)",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabTextMuted,
        )
      }
    }
  }
}

@Composable
private fun DampedLegendDot(color: Color, label: String) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(7.dp)
        .clip(CircleShape)
        .background(color),
    )
    Text(
      text = label,
      style = MonoReadoutStyle.copy(fontSize = 9.sp),
      color = LabTextSecondary,
    )
  }
}

private fun DrawScope.drawDampedArrowHorizontal(
  startX: Float,
  endX: Float,
  y: Float,
  color: Color,
  strokePx: Float,
  headPx: Float,
) {
  drawLine(
    color = color,
    start = Offset(startX, y),
    end = Offset(endX, y),
    strokeWidth = strokePx,
    cap = StrokeCap.Round,
  )
  val dir = if (endX >= startX) 1f else -1f
  drawLine(
    color = color,
    start = Offset(endX, y),
    end = Offset(endX - dir * headPx, y - headPx * 0.55f),
    strokeWidth = strokePx,
    cap = StrokeCap.Round,
  )
  drawLine(
    color = color,
    start = Offset(endX, y),
    end = Offset(endX - dir * headPx, y + headPx * 0.55f),
    strokeWidth = strokePx,
    cap = StrokeCap.Round,
  )
}
