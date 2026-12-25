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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import com.example.physics.wavepropagation.WaveBoundaryConditions
import com.example.physics.wavepropagation.WaveEndCondition
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.max

/**
 * Responsive 2D transverse string visualization powered strictly by Stage 6L
 * [com.example.physics.wavepropagation.WaveEquationEngine] displacement samples copied into a
 * preallocated buffer via `copyDisplacementInto`.
 *
 * Visual amplification affects screen height only and never alters SI displacement or energy.
 */
@Composable
fun WaveStringCanvasCard(
  controller: WaveController,
  lengthMeters: Double,
  waveSpeed: Double,
  simulationTime: Double,
  effectiveHalfScaleMeters: Double,
  effectiveGainFactor: Double,
  probeIndex: Int,
  boundaryConditions: WaveBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
  modifier: Modifier = Modifier,
) {
  val stringPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val contentDesc = stringResource(R.string.cd_wave_string_canvas)
  val safeHalfScale = max(1e-6, effectiveHalfScaleMeters)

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
          .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.wave_section_visual),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "t = %.3f s", simulationTime),
          style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
          color = LabCyan,
          modifier = Modifier.testTag("wave_time_readout"),
        )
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
            .testTag("wave_string_canvas"),
        ) {
          @Suppress("UNUSED_EXPRESSION")
          controller.canvasTick.longValue

          val buf = controller.renderDisplacementBuffer
          controller.copyCurrentDisplacementsInto(buf)
          val n = buf.size
          if (n < 2) return@Canvas

          val w = size.width
          val h = size.height
          val wallWidth = 14.dp.toPx()
          val leftX = wallWidth
          val rightX = w - wallWidth
          val spanX = max(1f, rightX - leftX)
          val eqY = h * 0.50f
          val halfPlotH = h * 0.37f

          // Subtle laboratory grid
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

          // Left & right endpoint supports (fixed wall vs frictionless vertical post for free end)
          val leftIsFree = boundaryConditions.left == WaveEndCondition.FREE
          val rightIsFree = boundaryConditions.right == WaveEndCondition.FREE
          if (leftIsFree) {
            drawWaveFreeSlideRail(leftX, h)
          } else {
            drawWaveSupportWall(0f, wallWidth, h, isLeft = true)
          }
          if (rightIsFree) {
            drawWaveFreeSlideRail(rightX, h)
          } else {
            drawWaveSupportWall(rightX, wallWidth, h, isLeft = false)
          }

          // Equilibrium line (u = 0)
          drawLine(
            color = LabTextSecondary.copy(alpha = 0.55f),
            start = Offset(leftX, eqY),
            end = Offset(rightX, eqY),
            strokeWidth = 1.2.dp.toPx(),
            pathEffect = dashEffect,
          )

          // Position probe vertical indicator
          val safeProbeIdx = probeIndex.coerceIn(0, n - 1)
          val probeX = leftX + (safeProbeIdx.toFloat() / (n - 1).toFloat()) * spanX
          drawLine(
            color = LabAmber.copy(alpha = 0.45f),
            start = Offset(probeX, h * 0.14f),
            end = Offset(probeX, h * 0.86f),
            strokeWidth = 1.1.dp.toPx(),
            pathEffect = dashEffect,
          )

          fun mapY(uVal: Double): Float = if (uVal.isFinite()) {
            eqY - (uVal / safeHalfScale).coerceIn(-1.12, 1.12).toFloat() * halfPlotH
          } else {
            eqY
          }

          val leftY = if (leftIsFree) mapY(buf[0]) else eqY
          val rightY = if (rightIsFree) mapY(buf[n - 1]) else eqY

          // Build string polyline from actual engine displacement samples (strided if N is huge)
          val stride = max(1, (n - 1) / max(1, spanX.toInt()))
          val invSeg = 1f / (n - 1).toFloat()
          stringPath.reset()
          stringPath.moveTo(leftX, leftY)
          var i = stride
          while (i < n - 1) {
            val px = leftX + (i * invSeg) * spanX
            stringPath.lineTo(px, mapY(buf[i]))
            i += stride
          }
          stringPath.lineTo(rightX, rightY)

          // Soft glow stroke + crisp core string curve
          drawPath(
            path = stringPath,
            color = LabCyan.copy(alpha = 0.25f),
            style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
          drawPath(
            path = stringPath,
            color = LabCyan,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )

          // Probe point marker sitting on actual engine displacement
          val probeY = mapY(buf[safeProbeIdx])
          drawCircle(LabAmber, radius = 4.5.dp.toPx(), center = Offset(probeX, probeY))
          drawCircle(LabCanvasBg, radius = 1.8.dp.toPx(), center = Offset(probeX, probeY))

          // Endpoint markers: solid pinned clamp for Fixed, sliding hollow ring for Free
          if (leftIsFree) {
            drawWaveFreeRing(Offset(leftX, leftY))
          } else {
            drawCircle(LabTextPrimary, radius = 4.2.dp.toPx(), center = Offset(leftX, eqY))
            drawCircle(LabCyan, radius = 2.2.dp.toPx(), center = Offset(leftX, eqY))
          }
          if (rightIsFree) {
            drawWaveFreeRing(Offset(rightX, rightY))
          } else {
            drawCircle(LabTextPrimary, radius = 4.2.dp.toPx(), center = Offset(rightX, eqY))
            drawCircle(LabCyan, radius = 2.2.dp.toPx(), center = Offset(rightX, eqY))
          }
        }

        // Top compact legend
        Row(
          modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          WaveLegendDot(LabCyan, "u(x, t)")
          Text(
            text = boundaryConditions.label,
            style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
            color = if (boundaryConditions == WaveBoundaryConditions.FIXED_FIXED) LabTextSecondary else LabAmber,
            modifier = Modifier.testTag("wave_canvas_boundary_badge"),
          )
          Text(
            text = String.format(Locale.US, "c = %.2f m/s", waveSpeed),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
        }

        // Bottom physical length & visual-amplification label (distinct from SI physics!)
        Row(
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = String.format(Locale.US, "L = %.2f m", lengthMeters),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextSecondary,
          )
          Text(
            text = String.format(Locale.US, "Visual %.1f× (±%.3f m)", effectiveGainFactor, safeHalfScale),
            style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
            color = LabAmber,
            modifier = Modifier.testTag("wave_visual_scale_label"),
          )
        }
      }
    }
  }
}

/**
 * Simple bounded position-probe oscilloscope plotting `u(x_probe, t)` vs time from actual
 * Stage 6L engine samples.
 */
@Composable
fun WaveProbeGraphCard(
  controller: WaveController,
  probeIndex: Int,
  gridPointCount: Int,
  probePositionMeters: Double,
  probeDisplacementMeters: Double,
  effectiveHalfScaleMeters: Double,
  onProbeFractionChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val probePath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
  val contentDesc = stringResource(R.string.cd_wave_probe_graph)
  val windowSeconds = WaveController.PROBE_WINDOW_SECONDS
  val safeHalfScale = max(1e-6, effectiveHalfScaleMeters)

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("wave_probe_card"),
  ) {
    Column {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabSurfaceElevated.copy(alpha = 0.65f))
          .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.wave_section_probe),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "x=%.3f m (#%d)", probePositionMeters, probeIndex),
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabAmber,
          modifier = Modifier.testTag("wave_probe_position_readout"),
        )
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier
            .height(112.dp)
            .padding(end = 4.dp),
          verticalArrangement = Arrangement.SpaceBetween,
          horizontalAlignment = Alignment.End,
        ) {
          Text(String.format(Locale.US, "+%.2f", safeHalfScale), style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted)
          Text("0.00", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextSecondary)
          Text(String.format(Locale.US, "−%.2f", safeHalfScale), style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted)
        }

        Canvas(
          modifier = Modifier
            .weight(1f)
            .height(112.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("wave_probe_graph"),
        ) {
          @Suppress("UNUSED_EXPRESSION")
          controller.canvasTick.longValue

          val buf = controller.probeBuffer
          val w = size.width
          val h = size.height
          val zeroY = h * 0.5f
          val halfPlotH = h * 0.42f

          for (i in 0..4) {
            val gx = w * (i / 4f)
            drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
          }
          drawLine(
            color = LabTextSecondary.copy(alpha = 0.65f),
            start = Offset(0f, zeroY),
            end = Offset(w, zeroY),
            strokeWidth = 1.2.dp.toPx(),
            pathEffect = dashEffect,
          )

          if (buf.size > 0) {
            val latestT = buf.latestTime
            val tStart = if (latestT > windowSeconds) latestT - windowSeconds else 0.0
            probePath.reset()
            var started = false
            var lastX = 0f
            var lastY = zeroY
            for (i in 0 until buf.size) {
              val t = buf.timeAt(i)
              if (t < tStart - 1e-9) continue
              val px = (((t - tStart) / windowSeconds).coerceIn(0.0, 1.0) * w).toFloat()
              val py = zeroY - (buf.displacementAt(i) / safeHalfScale).coerceIn(-1.05, 1.05).toFloat() * halfPlotH
              if (!started) {
                probePath.moveTo(px, py)
                started = true
              } else {
                probePath.lineTo(px, py)
              }
              lastX = px
              lastY = py
            }
            if (started) {
              drawPath(
                path = probePath,
                color = LabAmber,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
              )
              drawCircle(LabAmber, radius = 3.2.dp.toPx(), center = Offset(lastX, lastY))
            }
          }
        }
      }

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 4.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Probe position",
            style = MaterialTheme.typography.bodySmall,
            color = LabTextSecondary,
          )
          Text(
            text = String.format(Locale.US, "u = %+.4f m", probeDisplacementMeters),
            style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = LabAmber,
            modifier = Modifier.testTag("wave_probe_value_readout"),
          )
        }
        val normFraction = if (gridPointCount > 1) probeIndex.toFloat() / (gridPointCount - 1).toFloat() else 0.5f
        Slider(
          value = normFraction.coerceIn(0f, 1f),
          onValueChange = { onProbeFractionChange(it.toDouble()) },
          valueRange = 0f..1f,
          colors = SliderDefaults.colors(
            thumbColor = LabAmber,
            activeTrackColor = LabAmber,
            inactiveTrackColor = LabSurfaceContainer,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "String position probe slider" }
            .testTag("wave_probe_slider"),
        )
      }
    }
  }
}

@Composable
private fun WaveLegendDot(color: Color, label: String) {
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

private fun DrawScope.drawWaveSupportWall(xStart: Float, width: Float, h: Float, isLeft: Boolean) {
  drawRect(
    color = LabSurfaceContainer,
    topLeft = Offset(xStart, h * 0.14f),
    size = Size(width, h * 0.72f),
  )
  var hy = h * 0.16f
  while (hy < h * 0.86f) {
    drawLine(
      color = LabBorderSubtle,
      start = Offset(xStart + 2.dp.toPx(), hy),
      end = Offset(xStart + width - 2.dp.toPx(), hy - 10.dp.toPx()),
      strokeWidth = 1.4.dp.toPx(),
    )
    hy += 11.dp.toPx()
  }
  val faceX = if (isLeft) xStart + width else xStart
  drawLine(LabTextSecondary, Offset(faceX, h * 0.14f), Offset(faceX, h * 0.86f), strokeWidth = 2.4.dp.toPx())
}

private fun DrawScope.drawWaveFreeSlideRail(postX: Float, h: Float) {
  val topY = h * 0.12f
  val bottomY = h * 0.88f
  drawLine(LabAmber.copy(alpha = 0.65f), Offset(postX, topY), Offset(postX, bottomY), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
  drawLine(LabTextSecondary, Offset(postX - 5.dp.toPx(), topY), Offset(postX + 5.dp.toPx(), topY), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
  drawLine(LabTextSecondary, Offset(postX - 5.dp.toPx(), bottomY), Offset(postX + 5.dp.toPx(), bottomY), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
}

private fun DrawScope.drawWaveFreeRing(center: Offset) {
  drawCircle(LabCanvasBg, radius = 5.5.dp.toPx(), center = center)
  drawCircle(LabAmber, radius = 5.5.dp.toPx(), center = center, style = Stroke(width = 2.2.dp.toPx()))
}
