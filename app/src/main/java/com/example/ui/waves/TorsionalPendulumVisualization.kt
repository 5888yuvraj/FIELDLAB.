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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.TorsionalBodyShape
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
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
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Interactive Torsional Pendulum visualization showing:
 * - Left schematic: fixed overhead support + twisting torsion wire + edge profile of suspended body.
 * - Main dial: overhead view of the rotating body, equilibrium axis (`θ = 0`), swept angular
 *   displacement arc & direction, and optional fading rotation trail.
 */
@Composable
fun TorsionalPendulumCanvasCard(
  controller: TorsionalPendulumController,
  bodyShape: TorsionalBodyShape,
  momentOfInertiaKgM2: Double,
  torsionalConstantNmPerRad: Double,
  showRotationTrail: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_torsional_canvas)
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("torsional_visual_card"),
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
          text = stringResource(R.string.torsional_section_visual),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "I=%.3f • κ=%.2f", momentOfInertiaKgM2, torsionalConstantNmPerRad),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(240.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg),
      ) {
        Canvas(
          modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("torsional_canvas"),
        ) {
          val tick = controller.canvasTick.longValue
          if (tick < 0L) return@Canvas

          val snap = controller.engine.snapshot()
          val w = size.width
          val h = size.height

          // Background grid
          val gridStep = 28.dp.toPx()
          var gx = gridStep
          while (gx < w) {
            drawLine(GridMinorColor.copy(alpha = 0.22f), Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            gx += gridStep
          }
          var gy = gridStep
          while (gy < h) {
            drawLine(GridMinorColor.copy(alpha = 0.22f), Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            gy += gridStep
          }

          // Divider between side suspension-wire schematic and overhead dial view
          val sideWidth = (w * 0.28f).coerceIn(72.dp.toPx(), 120.dp.toPx())
          drawLine(
            color = LabBorderSubtle.copy(alpha = 0.7f),
            start = Offset(sideWidth, 12.dp.toPx()),
            end = Offset(sideWidth, h - 12.dp.toPx()),
            strokeWidth = 1.dp.toPx(),
          )

          // --- Left: Fixed support + torsion wire + edge view of body ---
          val wireX = sideWidth * 0.5f
          val supportY = h * 0.16f
          val bodyY = h * 0.74f
          val beamHalf = (sideWidth * 0.34f).coerceAtMost(32.dp.toPx())
          drawLine(
            color = GridMajorColor,
            start = Offset(wireX - beamHalf, supportY),
            end = Offset(wireX + beamHalf, supportY),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
          )
          // Support hatch marks
          var hx = wireX - beamHalf + 4.dp.toPx()
          while (hx <= wireX + beamHalf - 2.dp.toPx()) {
            drawLine(
              color = LabTextMuted.copy(alpha = 0.5f),
              start = Offset(hx, supportY),
              end = Offset(hx - 4.dp.toPx(), supportY - 6.dp.toPx()),
              strokeWidth = 1.dp.toPx(),
            )
            hx += 8.dp.toPx()
          }
          // Vertical torsion wire
          val wireColor = if (abs(snap.angleRad) > 0.05) LabViolet else LabTextSecondary
          drawLine(
            color = wireColor,
            start = Offset(wireX, supportY),
            end = Offset(wireX, bodyY),
            strokeWidth = 2.6.dp.toPx(),
            cap = StrokeCap.Round,
          )
          // Subtle helical twist bands proportional to instantaneous angle
          val bandCount = 6
          val wireSpan = bodyY - supportY
          for (i in 1 until bandCount) {
            val frac = i.toFloat() / bandCount.toFloat()
            val yBand = supportY + frac * wireSpan
            val twistShift = (sin(snap.angleRad * frac + i * 0.7) * 3.5).dp.toPx()
            drawLine(
              color = LabCyan.copy(alpha = 0.65f),
              start = Offset(wireX - 3.dp.toPx() + twistShift * 0.4f, yBand - 2.dp.toPx()),
              end = Offset(wireX + 3.dp.toPx() + twistShift * 0.4f, yBand + 2.dp.toPx()),
              strokeWidth = 1.3.dp.toPx(),
              cap = StrokeCap.Round,
            )
          }
          // Edge profile of suspended body
          val profileW = beamHalf * 1.9f
          val profileH = when (bodyShape) {
            TorsionalBodyShape.UNIFORM_ROD -> 7.dp.toPx()
            else -> 12.dp.toPx()
          }
          drawRoundRect(
            color = LabCyan.copy(alpha = 0.28f),
            topLeft = Offset(wireX - profileW * 0.5f, bodyY - profileH * 0.5f),
            size = Size(profileW, profileH),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
          )
          drawRoundRect(
            color = LabCyan,
            topLeft = Offset(wireX - profileW * 0.5f, bodyY - profileH * 0.5f),
            size = Size(profileW, profileH),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            style = Stroke(width = 1.8.dp.toPx()),
          )
          // Reference tick on edge profile moving with cos/sin(theta)
          val tickX = wireX + (sin(snap.angleRad) * (profileW * 0.42f)).toFloat()
          drawCircle(color = LabEmerald, radius = 3.dp.toPx(), center = Offset(tickX, bodyY))

          // --- Right: Top-down rotating body & angular dial ---
          val dialWidth = w - sideWidth
          val center = Offset(sideWidth + dialWidth * 0.5f, h * 0.5f)
          val bodyR = min(dialWidth, h) * 0.36f

          // Outer protractor ring
          drawCircle(
            color = GridMajorColor.copy(alpha = 0.55f),
            radius = bodyR + 12.dp.toPx(),
            center = center,
            style = Stroke(width = 1.2.dp.toPx()),
          )
          // Equilibrium orientation line (θ = 0 points right/+x in top-down view)
          drawLine(
            color = LabTextMuted.copy(alpha = 0.65f),
            start = Offset(center.x - bodyR - 14.dp.toPx(), center.y),
            end = Offset(center.x + bodyR + 14.dp.toPx(), center.y),
            strokeWidth = 1.4.dp.toPx(),
            pathEffect = dashEffect,
          )

          // Swept angular displacement arc (clamped visually to ±360° with direction indicator)
          val displaySweepDeg = Math.toDegrees(snap.angleRad).coerceIn(-359.0, 359.0).toFloat()
          if (abs(displaySweepDeg) >= 1f) {
            val arcR = bodyR * 0.56f
            drawArc(
              color = LabViolet.copy(alpha = 0.22f),
              startAngle = 0f,
              sweepAngle = -displaySweepDeg,
              useCenter = true,
              topLeft = Offset(center.x - arcR, center.y - arcR),
              size = Size(arcR * 2f, arcR * 2f),
            )
            drawArc(
              color = LabViolet.copy(alpha = 0.85f),
              startAngle = 0f,
              sweepAngle = -displaySweepDeg,
              useCenter = false,
              topLeft = Offset(center.x - arcR, center.y - arcR),
              size = Size(arcR * 2f, arcR * 2f),
              style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
          }

          // Optional fading rotation trail around outer track
          if (showRotationTrail) {
            val count = controller.historySampleCount
            val trailStart = (count - 45).coerceAtLeast(0)
            val trailR = bodyR + 4.dp.toPx()
            for (i in trailStart until count) {
              val ageFrac = (i - trailStart + 1).toFloat() / (count - trailStart).coerceAtLeast(1).toFloat()
              val a = controller.historyAngleAt(i)
              val pt = Offset(
                center.x + (trailR * cos(a)).toFloat(),
                center.y - (trailR * sin(a)).toFloat(),
              )
              drawCircle(
                color = LabEmerald.copy(alpha = 0.12f + 0.65f * ageFrac),
                radius = (1.6f + 1.8f * ageFrac).dp.toPx(),
                center = pt,
              )
            }
          }

          // Suspended rigid body rotated counter-clockwise by +θ
          val rotDeg = -Math.toDegrees(snap.angleRad).toFloat()
          rotate(degrees = rotDeg, pivot = center) {
            when (bodyShape) {
              TorsionalBodyShape.SOLID_DISK -> {
                drawCircle(color = LabCyan.copy(alpha = 0.22f), radius = bodyR, center = center)
                drawCircle(
                  color = LabCyan,
                  radius = bodyR,
                  center = center,
                  style = Stroke(width = 2.2.dp.toPx()),
                )
              }
              TorsionalBodyShape.THIN_RING -> {
                drawCircle(
                  color = LabCyan,
                  radius = bodyR,
                  center = center,
                  style = Stroke(width = 6.dp.toPx()),
                )
                drawLine(
                  color = LabCyan.copy(alpha = 0.45f),
                  start = Offset(center.x - bodyR, center.y),
                  end = Offset(center.x + bodyR, center.y),
                  strokeWidth = 1.6.dp.toPx(),
                )
                drawLine(
                  color = LabCyan.copy(alpha = 0.45f),
                  start = Offset(center.x, center.y - bodyR),
                  end = Offset(center.x, center.y + bodyR),
                  strokeWidth = 1.6.dp.toPx(),
                )
              }
              TorsionalBodyShape.UNIFORM_ROD -> {
                val rodH = 14.dp.toPx()
                drawRoundRect(
                  color = LabCyan.copy(alpha = 0.26f),
                  topLeft = Offset(center.x - bodyR, center.y - rodH * 0.5f),
                  size = Size(bodyR * 2f, rodH),
                  cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                )
                drawRoundRect(
                  color = LabCyan,
                  topLeft = Offset(center.x - bodyR, center.y - rodH * 0.5f),
                  size = Size(bodyR * 2f, rodH),
                  cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                  style = Stroke(width = 2.dp.toPx()),
                )
              }
              TorsionalBodyShape.CUSTOM_BODY -> {
                drawCircle(color = LabCyan.copy(alpha = 0.16f), radius = bodyR, center = center)
                drawCircle(
                  color = LabCyan,
                  radius = bodyR,
                  center = center,
                  style = Stroke(width = 2.2.dp.toPx(), pathEffect = dashEffect),
                )
                drawRoundRect(
                  color = LabCyan.copy(alpha = 0.30f),
                  topLeft = Offset(center.x - bodyR * 0.72f, center.y - bodyR * 0.32f),
                  size = Size(bodyR * 1.44f, bodyR * 0.64f),
                  cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                )
                drawRoundRect(
                  color = LabCyan,
                  topLeft = Offset(center.x - bodyR * 0.72f, center.y - bodyR * 0.32f),
                  size = Size(bodyR * 1.44f, bodyR * 0.64f),
                  cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                  style = Stroke(width = 1.8.dp.toPx()),
                )
              }
            }

            // Reference orientation pointer on +x axis of rotating body
            drawLine(
              color = LabEmerald,
              start = center,
              end = Offset(center.x + bodyR, center.y),
              strokeWidth = 2.6.dp.toPx(),
              cap = StrokeCap.Round,
            )
            drawCircle(
              color = LabEmerald,
              radius = 5.dp.toPx(),
              center = Offset(center.x + bodyR, center.y),
            )
          }

          // Center suspension axis hub
          drawCircle(color = LabSurfaceElevated, radius = 6.dp.toPx(), center = center)
          drawCircle(
            color = LabTextPrimary,
            radius = 6.dp.toPx(),
            center = center,
            style = Stroke(width = 1.8.dp.toPx()),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TorsionalLegendDot(LabCyan, stringResource(R.string.torsional_legend_body))
        TorsionalLegendDot(LabEmerald, stringResource(R.string.torsional_legend_pointer))
        TorsionalLegendDot(LabViolet, stringResource(R.string.torsional_legend_twist))
      }
    }
  }
}

/** Dual-trace live plot of angular displacement `θ(t)` and angular velocity `ω(t)`. */
@Composable
fun TorsionalTimePlotCard(
  controller: TorsionalPendulumController,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_torsional_time_plot)
  val thetaPath = remember { Path() }
  val omegaPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("torsional_plot_card"),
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
          text = stringResource(R.string.torsional_section_plots),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          TorsionalLegendDot(LabCyan, "θ(t)")
          TorsionalLegendDot(LabAmberSoft, "ω(t)")
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(144.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("torsional_plot_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        if (tick < 0L) return@Canvas

        val padX = 12.dp.toPx()
        val padY = 14.dp.toPx()
        val plotW = (size.width - 2f * padX).coerceAtLeast(1f)
        val plotH = (size.height - 2f * padY).coerceAtLeast(1f)
        val midY = padY + plotH * 0.5f

        drawLine(
          color = GridMajorColor.copy(alpha = 0.7f),
          start = Offset(padX, midY),
          end = Offset(size.width - padX, midY),
          strokeWidth = 1.dp.toPx(),
          pathEffect = dashEffect,
        )

        val count = controller.historySampleCount
        if (count >= 2) {
          val tStart = controller.historyTimeAt(0)
          val tEnd = controller.historyTimeAt(count - 1)
          val tSpan = (tEnd - tStart).coerceAtLeast(1e-3)
          val thetaScale = controller.anglePlotScaleRad()
          val omegaScale = controller.omegaPlotScaleRadPerS()

          thetaPath.reset()
          omegaPath.reset()
          for (i in 0 until count) {
            val fracX = ((controller.historyTimeAt(i) - tStart) / tSpan).toFloat()
            val x = padX + fracX * plotW
            val yTheta = midY - ((controller.historyAngleAt(i) / thetaScale) * (plotH * 0.48f)).toFloat()
            val yOmega = midY - ((controller.historyOmegaAt(i) / omegaScale) * (plotH * 0.48f)).toFloat()
            if (i == 0) {
              thetaPath.moveTo(x, yTheta)
              omegaPath.moveTo(x, yOmega)
            } else {
              thetaPath.lineTo(x, yTheta)
              omegaPath.lineTo(x, yOmega)
            }
          }
          drawPath(
            path = omegaPath,
            color = LabAmberSoft.copy(alpha = 0.85f),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
          drawPath(
            path = thetaPath,
            color = LabCyan,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
        }
      }
    }
  }
}

@Composable
private fun TorsionalLegendDot(
  color: Color,
  label: String,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Box(
      modifier = Modifier
        .size(7.dp)
        .clip(CircleShape)
        .background(color),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
      color = LabTextSecondary,
      maxLines = 1,
    )
  }
}
