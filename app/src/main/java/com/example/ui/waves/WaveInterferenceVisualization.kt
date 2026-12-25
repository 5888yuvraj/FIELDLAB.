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
import com.example.physics.wavepropagation.WaveBoundaryConditions
import com.example.physics.wavepropagation.WaveEndCondition
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.max

/** Consistent distinct colors assigned to components `u₁..u₄` across canvas, graph, and cards. */
fun interferenceComponentColor(index: Int): Color = when (index) {
  0 -> LabAmber
  1 -> LabViolet
  2 -> LabEmerald
  else -> LabCoral
}

/**
 * Live superposition visualization showing individual traveling components and their stronger
 * resultant string profile, all sourced directly from independent Stage 6L/6N [WaveEquationEngine]
 * instances via preallocated caller buffers.
 */
@Composable
fun WaveInterferenceCanvasCard(
  controller: WaveInterferenceController,
  uiState: WaveInterferenceUiState,
  modifier: Modifier = Modifier,
) {
  val resultantPath = remember { Path() }
  val componentPaths = remember { Array(4) { Path() } }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val compDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
  val contentDesc = stringResource(R.string.cd_interference_canvas)
  val safeHalfScale = max(1e-6, uiState.effectiveHalfScaleMeters)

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
          text = stringResource(R.string.wave_interf_section_visual),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "t = %.3f s", uiState.simulationTime),
          style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
          color = LabCyan,
          modifier = Modifier.testTag("interference_time_readout"),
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
            .height(206.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("interference_string_canvas"),
        ) {
          @Suppress("UNUSED_EXPRESSION")
          controller.canvasTick.longValue

          controller.syncRenderBuffers()
          val resBuf = controller.renderResultantBuffer
          val compBufs = controller.renderComponentBuffers
          val n = resBuf.size
          if (n < 2) return@Canvas

          val w = size.width
          val h = size.height
          val wallWidth = 14.dp.toPx()
          val leftX = wallWidth
          val rightX = w - wallWidth
          val spanX = max(1f, rightX - leftX)
          val eqY = h * 0.50f
          val halfPlotH = h * 0.36f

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

          val bc = uiState.boundaryConditions
          val leftIsFree = bc.left == WaveEndCondition.FREE
          val rightIsFree = bc.right == WaveEndCondition.FREE
          if (leftIsFree) drawInterfFreeRail(leftX, h) else drawInterfSupportWall(0f, wallWidth, h, isLeft = true)
          if (rightIsFree) drawInterfFreeRail(rightX, h) else drawInterfSupportWall(rightX, wallWidth, h, isLeft = false)

          // Equilibrium line (u = 0)
          drawLine(
            color = LabTextSecondary.copy(alpha = 0.55f),
            start = Offset(leftX, eqY),
            end = Offset(rightX, eqY),
            strokeWidth = 1.2.dp.toPx(),
            pathEffect = dashEffect,
          )

          fun mapY(uVal: Double): Float = if (uVal.isFinite()) {
            eqY - (uVal / safeHalfScale).coerceIn(-1.12, 1.12).toFloat() * halfPlotH
          } else {
            eqY
          }

          val stride = max(1, (n - 1) / max(1, spanX.toInt()))
          val invSeg = 1f / (n - 1).toFloat()

          // Individual component curves (dashed & semi-transparent so resultant dominates)
          val count = compBufs.size.coerceAtMost(componentPaths.size)
          for (cIdx in 0 until count) {
            val buf = compBufs[cIdx]
            val path = componentPaths[cIdx]
            path.reset()
            val cLeftY = if (leftIsFree) mapY(buf[0]) else eqY
            val cRightY = if (rightIsFree) mapY(buf[n - 1]) else eqY
            path.moveTo(leftX, cLeftY)
            var i = stride
            while (i < n - 1) {
              path.lineTo(leftX + (i * invSeg) * spanX, mapY(buf[i]))
              i += stride
            }
            path.lineTo(rightX, cRightY)
            drawPath(
              path = path,
              color = interferenceComponentColor(cIdx).copy(alpha = 0.72f),
              style = Stroke(
                width = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = compDashEffect,
              ),
            )
          }

          // Resultant string profile (stronger glow + solid crisp stroke)
          val leftY = if (leftIsFree) mapY(resBuf[0]) else eqY
          val rightY = if (rightIsFree) mapY(resBuf[n - 1]) else eqY
          resultantPath.reset()
          resultantPath.moveTo(leftX, leftY)
          var i = stride
          while (i < n - 1) {
            resultantPath.lineTo(leftX + (i * invSeg) * spanX, mapY(resBuf[i]))
            i += stride
          }
          resultantPath.lineTo(rightX, rightY)

          drawPath(
            path = resultantPath,
            color = LabCyan.copy(alpha = 0.25f),
            style = Stroke(width = 6.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
          drawPath(
            path = resultantPath,
            color = LabCyan,
            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )

          // Endpoint indicators for resultant string
          if (leftIsFree) {
            drawInterfFreeRing(Offset(leftX, leftY))
          } else {
            drawCircle(LabTextPrimary, radius = 4.2.dp.toPx(), center = Offset(leftX, eqY))
            drawCircle(LabCyan, radius = 2.2.dp.toPx(), center = Offset(leftX, eqY))
          }
          if (rightIsFree) {
            drawInterfFreeRing(Offset(rightX, rightY))
          } else {
            drawCircle(LabTextPrimary, radius = 4.2.dp.toPx(), center = Offset(rightX, eqY))
            drawCircle(LabCyan, radius = 2.2.dp.toPx(), center = Offset(rightX, eqY))
          }
        }

        // Top compact legend showing resultant, active boundary, and wave speed
        Row(
          modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          InterfLegendDot(LabCyan, "u = Σuⱼ")
          Text(
            text = uiState.boundaryConditions.label,
            style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
            color = if (uiState.boundaryConditions == WaveBoundaryConditions.FIXED_FIXED) LabTextSecondary else LabAmber,
            modifier = Modifier.testTag("interference_canvas_boundary_badge"),
          )
          Text(
            text = String.format(Locale.US, "c = %.2f m/s", uiState.waveSpeed),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
        }

        // Bottom direction summary + visual scale label
        Row(
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            uiState.pulses.forEachIndexed { idx, pulse ->
              InterfLegendDot(
                color = interferenceComponentColor(idx),
                label = "u${idx + 1} ${pulse.direction.symbol}",
              )
            }
          }
          Text(
            text = String.format(Locale.US, "Visual %.1f× (±%.3f m)", uiState.effectiveGainFactor, safeHalfScale),
            style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
            color = LabAmber,
            modifier = Modifier.testTag("interference_visual_scale_label"),
          )
        }
      }
    }
  }
}

/**
 * Live spatial graph plotting displacement `u(x)` versus position `x (m)` for every active
 * component pulse and the resultant field, with actual max/min resultant markers.
 */
@Composable
fun WaveInterferenceSpatialGraphCard(
  controller: WaveInterferenceController,
  uiState: WaveInterferenceUiState,
  modifier: Modifier = Modifier,
) {
  val resultantPath = remember { Path() }
  val componentPaths = remember { Array(4) { Path() } }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
  val contentDesc = stringResource(R.string.cd_interference_spatial_graph)
  val safeHalfScale = max(1e-6, uiState.effectiveHalfScaleMeters)

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("interference_graph_card"),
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
          text = stringResource(R.string.wave_interf_section_graph),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = String.format(
            Locale.US,
            "max %+.3f · min %+.3f m",
            uiState.resultantMaxMeters,
            uiState.resultantMinMeters,
          ),
          style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
          color = LabCyan,
          modifier = Modifier.testTag("interference_extrema_readout"),
        )
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier
            .height(126.dp)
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
            .height(126.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("interference_spatial_graph"),
        ) {
          @Suppress("UNUSED_EXPRESSION")
          controller.canvasTick.longValue

          controller.syncRenderBuffers()
          val resBuf = controller.renderResultantBuffer
          val compBufs = controller.renderComponentBuffers
          val n = resBuf.size
          if (n < 2) return@Canvas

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

          fun mapY(uVal: Double): Float = if (uVal.isFinite()) {
            zeroY - (uVal / safeHalfScale).coerceIn(-1.08, 1.08).toFloat() * halfPlotH
          } else {
            zeroY
          }

          val stride = max(1, (n - 1) / max(1, w.toInt()))
          val invSeg = 1f / (n - 1).toFloat()

          // Component traces
          val count = compBufs.size.coerceAtMost(componentPaths.size)
          for (cIdx in 0 until count) {
            val buf = compBufs[cIdx]
            val path = componentPaths[cIdx]
            path.reset()
            path.moveTo(0f, mapY(buf[0]))
            var i = stride
            while (i < n - 1) {
              path.lineTo((i * invSeg) * w, mapY(buf[i]))
              i += stride
            }
            path.lineTo(w, mapY(buf[n - 1]))
            drawPath(
              path = path,
              color = interferenceComponentColor(cIdx).copy(alpha = 0.8f),
              style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
          }

          // Resultant trace + actual max/min markers
          var minIdx = 0
          var maxIdx = 0
          var minVal = resBuf[0]
          var maxVal = resBuf[0]
          resultantPath.reset()
          resultantPath.moveTo(0f, mapY(resBuf[0]))
          var i = stride
          while (i < n - 1) {
            resultantPath.lineTo((i * invSeg) * w, mapY(resBuf[i]))
            i += stride
          }
          resultantPath.lineTo(w, mapY(resBuf[n - 1]))

          for (k in 1 until n) {
            val v = resBuf[k]
            if (v < minVal) {
              minVal = v
              minIdx = k
            }
            if (v > maxVal) {
              maxVal = v
              maxIdx = k
            }
          }

          drawPath(
            path = resultantPath,
            color = LabCyan,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )

          drawCircle(LabCyan, radius = 3.2.dp.toPx(), center = Offset(maxIdx * invSeg * w, mapY(maxVal)))
          drawCircle(LabCoral, radius = 3.2.dp.toPx(), center = Offset(minIdx * invSeg * w, mapY(minVal)))
        }
      }

      // Horizontal x-axis labels
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(start = 36.dp, end = 10.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("x = 0 m", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted)
        Text(String.format(Locale.US, "%.2f m", uiState.lengthMeters * 0.5), style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted)
        Text(String.format(Locale.US, "%.2f m", uiState.lengthMeters), style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted)
      }

      // Component legend
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        InterfLegendDot(LabCyan, "Resultant")
        for (idx in 0 until uiState.componentCount) {
          InterfLegendDot(interferenceComponentColor(idx), "u${idx + 1}")
        }
      }
    }
  }
}

@Composable
private fun InterfLegendDot(color: Color, label: String) {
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
      maxLines = 1,
    )
  }
}

private fun DrawScope.drawInterfSupportWall(xStart: Float, width: Float, h: Float, isLeft: Boolean) {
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

private fun DrawScope.drawInterfFreeRail(postX: Float, h: Float) {
  val topY = h * 0.12f
  val bottomY = h * 0.88f
  drawLine(LabAmber.copy(alpha = 0.65f), Offset(postX, topY), Offset(postX, bottomY), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
  drawLine(LabTextSecondary, Offset(postX - 5.dp.toPx(), topY), Offset(postX + 5.dp.toPx(), topY), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
  drawLine(LabTextSecondary, Offset(postX - 5.dp.toPx(), bottomY), Offset(postX + 5.dp.toPx(), bottomY), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
}

private fun DrawScope.drawInterfFreeRing(center: Offset) {
  drawCircle(LabCanvasBg, radius = 5.5.dp.toPx(), center = center)
  drawCircle(LabAmber, radius = 5.5.dp.toPx(), center = center, style = Stroke(width = 2.2.dp.toPx()))
}
