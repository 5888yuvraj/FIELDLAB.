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
import com.example.physics.waves.SuperpositionPeriodicity
import com.example.physics.waves.SuperpositionShape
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
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Prominent live `x-y` Lissajous canvas displaying the analytical resultant curve, optional live
 * rolling trace, glowing moving particle, and optional perpendicular `x(t)` / `y(t)` projection overlays.
 */
@Composable
fun OscillationSuperpositionCanvasCard(
  controller: OscillationSuperpositionController,
  analyticalTrajectory: List<TrajectoryPoint>,
  axisScaleM: Double,
  amplitudeXM: Double,
  amplitudeYM: Double,
  showTrace: Boolean,
  showComponentOverlays: Boolean,
  shape: SuperpositionShape,
  periodicity: SuperpositionPeriodicity,
  ratioLabel: String,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w18_trajectory_canvas)
  val analyticalPath = remember { Path() }
  val liveTracePath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w18_trajectory_card"),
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
          text = stringResource(R.string.w18_section_visual),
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
            text = "${w18ShapeLabel(shape)} · $ratioLabel",
            style = MaterialTheme.typography.labelSmall,
            color = if (periodicity == SuperpositionPeriodicity.OPEN_QUASIPERIODIC) LabAmberSoft else LabEmerald,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        W18LegendDot(LabCyan, "x(t)")
        W18LegendDot(LabCoral, "y(t)")
        W18LegendDot(LabEmerald, stringResource(R.string.w18_legend_resultant))
        if (showTrace) W18LegendDot(LabViolet, stringResource(R.string.w18_legend_trace))
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(250.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w18_trajectory_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val snap = controller.engine.snapshot()

        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val margin = 24f
        val halfSpan = (min(size.width, size.height) * 0.5f - margin).coerceAtLeast(30f)
        val scalePx = halfSpan / axisScaleM.coerceAtLeast(0.5).toFloat()

        // Cross axes & bounding box
        drawLine(GridMajorColor, Offset(cx - halfSpan - 6f, cy), Offset(cx + halfSpan + 6f, cy), strokeWidth = 1.4f)
        drawLine(GridMajorColor, Offset(cx, cy - halfSpan - 6f), Offset(cx, cy + halfSpan + 6f), strokeWidth = 1.4f)
        val boxW = (amplitudeXM * scalePx * 2f).toFloat()
        val boxH = (amplitudeYM * scalePx * 2f).toFloat()
        if (boxW > 2f && boxH > 2f) {
          drawRect(
            color = LabBorderSubtle.copy(alpha = 0.45f),
            topLeft = Offset(cx - boxW * 0.5f, cy - boxH * 0.5f),
            size = Size(boxW, boxH),
            style = Stroke(width = 1f, pathEffect = dashEffect),
          )
        }

        // Pre-sampled analytical trajectory curve
        if (analyticalTrajectory.size >= 2) {
          analyticalPath.reset()
          for (i in analyticalTrajectory.indices) {
            val pt = analyticalTrajectory[i]
            val px = cx + pt.xM.toFloat() * scalePx
            val py = cy - pt.yM.toFloat() * scalePx
            if (i == 0) analyticalPath.moveTo(px, py) else analyticalPath.lineTo(px, py)
          }
          drawPath(
            path = analyticalPath,
            color = LabEmerald.copy(alpha = if (showTrace) 0.34f else 0.78f),
            style = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
        }

        // Live rolling trajectory trace
        if (showTrace) {
          val buf = controller.sampleBuffer
          val count = buf.size
          if (count >= 2) {
            liveTracePath.reset()
            for (i in 0 until count) {
              val px = cx + buf.x1At(i).toFloat() * scalePx
              val py = cy - buf.x2At(i).toFloat() * scalePx
              if (i == 0) liveTracePath.moveTo(px, py) else liveTracePath.lineTo(px, py)
            }
            drawPath(
              path = liveTracePath,
              color = LabViolet.copy(alpha = 0.85f),
              style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
          }
        }

        val px = cx + snap.xM.toFloat() * scalePx
        val py = cy - snap.yM.toFloat() * scalePx

        // Optional independent 1D component beads & dashed projection guides
        if (showComponentOverlays) {
          val guideTopY = (cy - halfSpan - 10f).coerceAtLeast(10f)
          val guideRightX = (cx + halfSpan + 10f).coerceAtMost(size.width - 10f)

          drawLine(LabCyan.copy(alpha = 0.55f), Offset(cx - halfSpan, guideTopY), Offset(cx + halfSpan, guideTopY), strokeWidth = 1.4f)
          drawLine(LabCoral.copy(alpha = 0.55f), Offset(guideRightX, cy - halfSpan), Offset(guideRightX, cy + halfSpan), strokeWidth = 1.4f)

          drawLine(LabCyan.copy(alpha = 0.45f), Offset(px, guideTopY), Offset(px, py), strokeWidth = 1.3f, pathEffect = dashEffect)
          drawLine(LabCoral.copy(alpha = 0.45f), Offset(px, py), Offset(guideRightX, py), strokeWidth = 1.3f, pathEffect = dashEffect)

          // Resultant position vector from origin
          drawLine(LabEmerald.copy(alpha = 0.55f), Offset(cx, cy), Offset(px, py), strokeWidth = 1.8f)

          drawCircle(color = LabCyan, radius = 5.5f, center = Offset(px, guideTopY))
          drawCircle(color = LabCoral, radius = 5.5f, center = Offset(guideRightX, py))
        }

        // Resultant moving particle
        drawCircle(color = LabEmerald.copy(alpha = 0.25f), radius = 12f, center = Offset(px, py))
        drawCircle(color = LabEmerald, radius = 6.5f, center = Offset(px, py))
        drawCircle(color = LabTextPrimary, radius = 6.5f, center = Offset(px, py), style = Stroke(width = 1.6f))
      }
    }
  }
}

/**
 * Separate `x(t)` and `y(t)` component graphs plus combined resultant magnitude `r(t) = √(x² + y²)`
 * reading directly from the shared rolling [CoupledSampleBuffer].
 */
@Composable
fun OscillationSuperpositionTimeGraphsCard(
  controller: OscillationSuperpositionController,
  axisScaleM: Double,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w18_component_graphs)
  val pathX = remember { Path() }
  val pathY = remember { Path() }
  val pathR = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w18_components_card"),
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
          text = stringResource(R.string.w18_section_components),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = String.format(Locale.US, "±%.2f m", axisScaleM),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(142.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w18_components_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue

        val laneH = size.height / 3f
        val midX = laneH * 0.5f
        val midY = laneH * 1.5f
        val baseR = laneH * 2.82f
        val ampPx = (laneH * 0.36f).coerceAtLeast(8f)
        val rAmpPx = (laneH * 0.66f).coerceAtLeast(12f)

        // Lane dividers & baselines
        drawLine(LabBorderSubtle.copy(alpha = 0.5f), Offset(0f, laneH), Offset(size.width, laneH), strokeWidth = 1f)
        drawLine(LabBorderSubtle.copy(alpha = 0.5f), Offset(0f, laneH * 2f), Offset(size.width, laneH * 2f), strokeWidth = 1f)
        drawLine(GridMinorColor, Offset(0f, midX), Offset(size.width, midX), pathEffect = dashEffect)
        drawLine(GridMinorColor, Offset(0f, midY), Offset(size.width, midY), pathEffect = dashEffect)
        drawLine(GridMinorColor, Offset(0f, baseR), Offset(size.width, baseR), pathEffect = dashEffect)

        val buf = controller.sampleBuffer
        val count = buf.size
        if (count < 2) return@Canvas
        val tStart = buf.oldestTime
        val tSpan = max(buf.latestTime - tStart, 4.0)
        val s = axisScaleM.coerceAtLeast(0.5)
        val rScale = (s * 1.45).coerceAtLeast(0.5)

        pathX.reset()
        pathY.reset()
        pathR.reset()
        for (i in 0 until count) {
          val xPos = (((buf.timeAt(i) - tStart) / tSpan) * size.width).toFloat()
          val xv = buf.x1At(i)
          val yv = buf.x2At(i)
          val rv = hypot(xv, yv)
          val yLineX = midX - ((xv / s).coerceIn(-1.1, 1.1) * ampPx).toFloat()
          val yLineY = midY - ((yv / s).coerceIn(-1.1, 1.1) * ampPx).toFloat()
          val yLineR = baseR - ((rv / rScale).coerceIn(0.0, 1.1) * rAmpPx).toFloat()
          if (i == 0) {
            pathX.moveTo(xPos, yLineX)
            pathY.moveTo(xPos, yLineY)
            pathR.moveTo(xPos, yLineR)
          } else {
            pathX.lineTo(xPos, yLineX)
            pathY.lineTo(xPos, yLineY)
            pathR.lineTo(xPos, yLineR)
          }
        }
        drawPath(pathX, LabCyan, style = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(pathY, LabCoral, style = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(pathR, LabEmerald, style = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("x(t) = Aₓ sin(ωₓt + φₓ)", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabCyan)
        Text("y(t) = Aᵧ sin(ωᵧt + φᵧ)", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabCoral)
        Text("r(t) = √(x²+y²)", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabEmerald)
      }
    }
  }
}

@Composable
private fun w18ShapeLabel(shape: SuperpositionShape): String = when (shape) {
  SuperpositionShape.POINT -> stringResource(R.string.w18_shape_point)
  SuperpositionShape.AXIS_X -> stringResource(R.string.w18_shape_axis_x)
  SuperpositionShape.AXIS_Y -> stringResource(R.string.w18_shape_axis_y)
  SuperpositionShape.STRAIGHT_LINE -> stringResource(R.string.w18_shape_line)
  SuperpositionShape.CIRCLE -> stringResource(R.string.w18_shape_circle)
  SuperpositionShape.ELLIPSE -> stringResource(R.string.w18_shape_ellipse)
  SuperpositionShape.FIGURE_EIGHT -> stringResource(R.string.w18_shape_fig8)
  SuperpositionShape.LISSAJOUS_CLOSED -> stringResource(R.string.w18_shape_lissajous)
  SuperpositionShape.QUASIPERIODIC_OPEN -> stringResource(R.string.w18_shape_open)
}

@Composable
private fun W18LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}
