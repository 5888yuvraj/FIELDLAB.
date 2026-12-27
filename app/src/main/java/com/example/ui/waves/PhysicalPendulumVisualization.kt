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
import com.example.physics.waves.PhysicalPendulumBodyShape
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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Live rigid-body physical pendulum canvas driven by [PhysicalPendulumController.engine].
 *
 * Displays: pivot pin, rigid body shape matching the selected archetype (uniform rod, solid disk,
 * thin ring, or point mass), center of mass (CM) at distance `d`, center of oscillation (`L_eq`),
 * downward gravity vector `g`, vertical dashed equilibrium line, initial-angle arc `θ₀`, and
 * optional analytical small-angle SHM ghost line/marker.
 */
@Composable
fun PhysicalPendulumCanvasCard(
  controller: PhysicalPendulumController,
  bodyShape: PhysicalPendulumBodyShape,
  comDistanceM: Double,
  equivalentLengthM: Double,
  initialAngleDeg: Double,
  showShmGhost: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_physical_pendulum_canvas)
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f) }
  val ghostDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("physical_pendulum_visual_card"),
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
          text = stringResource(R.string.physical_section_visual),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "d=%.2f m • L_eq=%.2f m", comDistanceM, equivalentLengthM),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(256.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg),
      ) {
        Canvas(
          modifier = Modifier
            .fillMaxWidth()
            .height(256.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("physical_pendulum_canvas"),
        ) {
          val tick = controller.canvasTick.longValue
          if (tick < 0L) return@Canvas

          val snap = controller.engine.snapshot()
          val w = size.width
          val h = size.height

          // Subtle background calibration grid
          val gridStep = 28.dp.toPx()
          var gx = gridStep
          while (gx < w) {
            drawLine(GridMinorColor.copy(alpha = 0.25f), Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            gx += gridStep
          }
          var gy = gridStep
          while (gy < h) {
            drawLine(GridMinorColor.copy(alpha = 0.25f), Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            gy += gridStep
          }

          val absInitDeg = abs(initialAngleDeg)
          val pivot = Offset(
            x = w * 0.5f,
            y = if (absInitDeg > 105.0) h * 0.46f else h * 0.16f,
          )
          val availableRadius = if (absInitDeg > 105.0) {
            min(w * 0.36f, min(pivot.y - 24.dp.toPx(), h - pivot.y - 24.dp.toPx()))
          } else {
            min(w * 0.38f, h - pivot.y - 28.dp.toPx())
          }.coerceAtLeast(48f)

          // Map physical lengths consistently so L_eq and d share the exact same scale.
          val bodyExtentM = when (bodyShape) {
            PhysicalPendulumBodyShape.UNIFORM_ROD,
            PhysicalPendulumBodyShape.SOLID_DISK,
            PhysicalPendulumBodyShape.THIN_RING,
            -> max(comDistanceM * 2.0, equivalentLengthM)
            PhysicalPendulumBodyShape.POINT_MASS -> max(comDistanceM, equivalentLengthM)
          }
          val pxPerMeter = (availableRadius / bodyExtentM.coerceAtLeast(0.2)).toFloat()
          val dPx = (comDistanceM * pxPerMeter).toFloat()
          val lEqPx = (equivalentLengthM * pxPerMeter).toFloat().coerceAtMost(availableRadius * 1.15f)

          // Ceiling support beam
          val beamHalf = 36.dp.toPx()
          drawLine(
            color = GridMajorColor,
            start = Offset(pivot.x - beamHalf, pivot.y),
            end = Offset(pivot.x + beamHalf, pivot.y),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
          )

          // Vertical dashed equilibrium reference (θ = 0)
          drawLine(
            color = LabTextMuted.copy(alpha = 0.55f),
            start = pivot,
            end = Offset(pivot.x, min(h - 10.dp.toPx(), pivot.y + availableRadius + 8.dp.toPx())),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = dashEffect,
          )

          // Initial-angle sweep arc (θ₀)
          val arcRadius = (dPx * 0.55f).coerceIn(22.dp.toPx(), 60.dp.toPx())
          val initDegFloat = initialAngleDeg.toFloat()
          if (abs(initDegFloat) >= 1f) {
            drawArc(
              color = LabViolet.copy(alpha = 0.22f),
              startAngle = 90f,
              sweepAngle = -initDegFloat,
              useCenter = true,
              topLeft = Offset(pivot.x - arcRadius, pivot.y - arcRadius),
              size = Size(arcRadius * 2f, arcRadius * 2f),
            )
            drawArc(
              color = LabViolet.copy(alpha = 0.78f),
              startAngle = 90f,
              sweepAngle = -initDegFloat,
              useCenter = false,
              topLeft = Offset(pivot.x - arcRadius, pivot.y - arcRadius),
              size = Size(arcRadius * 2f, arcRadius * 2f),
              style = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round),
            )
          }

          // Optional small-angle SHM ghost marker (tracks equivalent length axis)
          if (showShmGhost) {
            val shmTheta = snap.shmAngleRad
            val ghostEnd = Offset(
              pivot.x + (lEqPx * sin(shmTheta)).toFloat(),
              pivot.y + (lEqPx * cos(shmTheta)).toFloat(),
            )
            drawLine(
              color = LabAmberSoft.copy(alpha = 0.55f),
              start = pivot,
              end = ghostEnd,
              strokeWidth = 1.6.dp.toPx(),
              pathEffect = ghostDashEffect,
              cap = StrokeCap.Round,
            )
            drawCircle(
              color = LabAmberSoft.copy(alpha = 0.25f),
              radius = 7.dp.toPx(),
              center = ghostEnd,
            )
            drawCircle(
              color = LabAmberSoft.copy(alpha = 0.9f),
              radius = 7.dp.toPx(),
              center = ghostEnd,
              style = Stroke(width = 1.6.dp.toPx(), pathEffect = ghostDashEffect),
            )
          }

          // Rigid body drawn rotated around pivot by -θ (screen +y is down, CCW is +θ).
          val theta = snap.angleRad
          val thetaDeg = Math.toDegrees(theta).toFloat()
          rotate(degrees = -thetaDeg, pivot = pivot) {
            when (bodyShape) {
              PhysicalPendulumBodyShape.UNIFORM_ROD -> {
                val rodLenPx = dPx * 2f
                val rodWidth = 12.dp.toPx()
                drawRoundRect(
                  color = LabCyan.copy(alpha = 0.26f),
                  topLeft = Offset(pivot.x - rodWidth * 0.5f, pivot.y - 4.dp.toPx()),
                  size = Size(rodWidth, rodLenPx + 4.dp.toPx()),
                  cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                )
                drawRoundRect(
                  color = LabCyan.copy(alpha = 0.88f),
                  topLeft = Offset(pivot.x - rodWidth * 0.5f, pivot.y - 4.dp.toPx()),
                  size = Size(rodWidth, rodLenPx + 4.dp.toPx()),
                  cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                  style = Stroke(width = 2.dp.toPx()),
                )
              }
              PhysicalPendulumBodyShape.SOLID_DISK -> {
                val diskCenter = Offset(pivot.x, pivot.y + dPx)
                drawCircle(
                  color = LabCyan.copy(alpha = 0.24f),
                  radius = dPx,
                  center = diskCenter,
                )
                drawCircle(
                  color = LabCyan.copy(alpha = 0.9f),
                  radius = dPx,
                  center = diskCenter,
                  style = Stroke(width = 2.2.dp.toPx()),
                )
                // Symmetry axis line to make rotation unmistakable
                drawLine(
                  color = LabCyan.copy(alpha = 0.45f),
                  start = pivot,
                  end = Offset(pivot.x, pivot.y + 2f * dPx),
                  strokeWidth = 1.4.dp.toPx(),
                  pathEffect = ghostDashEffect,
                )
              }
              PhysicalPendulumBodyShape.THIN_RING -> {
                val ringCenter = Offset(pivot.x, pivot.y + dPx)
                drawCircle(
                  color = LabCyan.copy(alpha = 0.9f),
                  radius = dPx,
                  center = ringCenter,
                  style = Stroke(width = 6.dp.toPx()),
                )
                drawLine(
                  color = LabCyan.copy(alpha = 0.45f),
                  start = pivot,
                  end = Offset(pivot.x, pivot.y + 2f * dPx),
                  strokeWidth = 1.4.dp.toPx(),
                  pathEffect = ghostDashEffect,
                )
              }
              PhysicalPendulumBodyShape.POINT_MASS -> {
                drawLine(
                  color = LabCyan.copy(alpha = 0.9f),
                  start = pivot,
                  end = Offset(pivot.x, pivot.y + dPx),
                  strokeWidth = 2.5.dp.toPx(),
                  cap = StrokeCap.Round,
                )
                drawCircle(
                  color = LabCyan.copy(alpha = 0.35f),
                  radius = 12.dp.toPx(),
                  center = Offset(pivot.x, pivot.y + dPx),
                )
              }
            }

            // Pivot-to-CM distance line (d)
            drawLine(
              color = LabEmerald.copy(alpha = 0.85f),
              start = pivot,
              end = Offset(pivot.x, pivot.y + dPx),
              strokeWidth = 2.dp.toPx(),
            )
          }

          // World-space center of mass (CM) marker
          val cmPos = Offset(
            pivot.x + (dPx * sin(theta)).toFloat(),
            pivot.y + (dPx * cos(theta)).toFloat(),
          )

          // Gravity vector arrow `g` pointing straight downward from CM
          val gLen = 30.dp.toPx()
          val gEnd = Offset(cmPos.x, min(h - 6.dp.toPx(), cmPos.y + gLen))
          if (gEnd.y - cmPos.y > 10f) {
            drawLine(
              color = LabCoral,
              start = cmPos,
              end = gEnd,
              strokeWidth = 2.2.dp.toPx(),
              cap = StrokeCap.Round,
            )
            val head = 5.5.dp.toPx()
            drawLine(LabCoral, gEnd, Offset(gEnd.x - head, gEnd.y - head), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            drawLine(LabCoral, gEnd, Offset(gEnd.x + head, gEnd.y - head), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
          }

          // Center-of-mass dot (Emerald)
          drawCircle(color = LabCanvasBg, radius = 7.dp.toPx(), center = cmPos)
          drawCircle(color = LabEmerald, radius = 5.2.dp.toPx(), center = cmPos)

          // Center-of-oscillation marker (L_eq) along the rigid body axis
          val oscCenter = Offset(
            pivot.x + (lEqPx * sin(theta)).toFloat(),
            pivot.y + (lEqPx * cos(theta)).toFloat(),
          )
          drawCircle(
            color = LabViolet,
            radius = 5.5.dp.toPx(),
            center = oscCenter,
            style = Stroke(width = 2.dp.toPx()),
          )

          // Pivot pin
          drawCircle(color = LabSurfaceElevated, radius = 5.5.dp.toPx(), center = pivot)
          drawCircle(
            color = LabTextPrimary,
            radius = 5.5.dp.toPx(),
            center = pivot,
            style = Stroke(width = 1.8.dp.toPx()),
          )
        }
      }

      // Legend row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PhysicalLegendDot(LabEmerald, stringResource(R.string.physical_legend_com))
        PhysicalLegendDot(LabViolet, stringResource(R.string.physical_legend_leq))
        PhysicalLegendDot(LabCoral, stringResource(R.string.physical_legend_gravity))
        if (showShmGhost) {
          PhysicalLegendDot(LabAmberSoft, stringResource(R.string.physical_legend_shm))
        }
      }
    }
  }
}

/** Bounded `(θ, ω)` phase-space portrait for [PhysicalPendulumController]. */
@Composable
fun PhysicalPendulumPhaseSpaceCard(
  controller: PhysicalPendulumController,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_physical_pendulum_phase_graph)
  val trailPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("physical_pendulum_phase_card"),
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
          text = stringResource(R.string.pendulum_section_phase),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = "ω (rad/s) vs θ (deg)",
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(140.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("physical_pendulum_phase_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        if (tick < 0L) return@Canvas

        val padX = 16.dp.toPx()
        val padY = 14.dp.toPx()
        val plotW = (size.width - 2f * padX).coerceAtLeast(1f)
        val plotH = (size.height - 2f * padY).coerceAtLeast(1f)
        val cx = padX + plotW * 0.5f
        val cy = padY + plotH * 0.5f

        drawLine(
          color = GridMajorColor.copy(alpha = 0.7f),
          start = Offset(padX, cy),
          end = Offset(size.width - padX, cy),
          strokeWidth = 1.dp.toPx(),
          pathEffect = dashEffect,
        )
        drawLine(
          color = GridMajorColor.copy(alpha = 0.7f),
          start = Offset(cx, padY),
          end = Offset(cx, size.height - padY),
          strokeWidth = 1.dp.toPx(),
          pathEffect = dashEffect,
        )

        val thetaScale = controller.phaseAngleScaleRad()
        val omegaScale = controller.phaseOmegaScaleRadPerS()
        val count = controller.phaseSampleCount

        if (count >= 2) {
          trailPath.reset()
          for (i in 0 until count) {
            val x = cx + ((controller.phaseAngleAt(i) / thetaScale) * (plotW * 0.5f)).toFloat()
            val y = cy - ((controller.phaseOmegaAt(i) / omegaScale) * (plotH * 0.5f)).toFloat()
            if (i == 0) trailPath.moveTo(x, y) else trailPath.lineTo(x, y)
          }
          drawPath(
            path = trailPath,
            color = LabEmerald.copy(alpha = 0.85f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
        }

        val curX = cx + ((controller.engine.currentAngleRad / thetaScale) * (plotW * 0.5f)).toFloat()
        val curY = cy - ((controller.engine.currentAngularVelocityRadPerS / omegaScale) * (plotH * 0.5f)).toFloat()
        drawCircle(color = LabCyan.copy(alpha = 0.28f), radius = 8.dp.toPx(), center = Offset(curX, curY))
        drawCircle(color = LabCyan, radius = 4.dp.toPx(), center = Offset(curX, curY))
      }
    }
  }
}

@Composable
private fun PhysicalLegendDot(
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
