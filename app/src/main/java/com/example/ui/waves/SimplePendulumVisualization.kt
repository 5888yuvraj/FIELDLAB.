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
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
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
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interactive 2D simple-pendulum canvas driven strictly by [SimplePendulumController.engine].
 *
 * Displays the ceiling pivot, dashed vertical equilibrium reference (`θ = 0`), swept initial
 * angle arc marker (`θ₀`), optional analytical small-angle SHM ghost bob, rigid massless rod
 * (tinted coral when under compression `T_rod < 0`), and point-mass bob.
 */
@Composable
fun SimplePendulumCanvasCard(
  controller: SimplePendulumController,
  lengthM: Double,
  massKg: Double,
  initialAngleDeg: Double,
  showShmGhost: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_pendulum_canvas)
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f) }
  val ghostDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("pendulum_visual_card"),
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
          text = stringResource(R.string.pendulum_section_visual),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "L=%.2f m • θ₀=%+.0f°", lengthM, initialAngleDeg),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(250.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg),
      ) {
        Canvas(
          modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("pendulum_canvas"),
        ) {
          // Read lightweight frame tick inside DrawScope so redraws skip full Compose recomposition.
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
          val maxRodPx = if (absInitDeg > 105.0) {
            min(w * 0.36f, min(pivot.y - 26.dp.toPx(), h - pivot.y - 26.dp.toPx()))
          } else {
            min(w * 0.38f, h - pivot.y - 30.dp.toPx())
          }.coerceAtLeast(48f)

          // Visual rod length gently responds to L while keeping all lengths cleanly framed.
          val lengthFactor = (0.58 + 0.42 * ((lengthM - PendulumControlRanges.MIN_LENGTH_M) /
            (PendulumControlRanges.MAX_LENGTH_M - PendulumControlRanges.MIN_LENGTH_M))).coerceIn(0.58, 1.0)
          val rodPx = (maxRodPx * lengthFactor).toFloat()
          val bobRadius = (9.5 + 3.2 * sqrt(massKg)).dp.toPx().coerceAtMost(20.dp.toPx())

          // Ceiling support beam
          val beamHalf = 34.dp.toPx()
          drawLine(
            color = GridMajorColor,
            start = Offset(pivot.x - beamHalf, pivot.y),
            end = Offset(pivot.x + beamHalf, pivot.y),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
          )

          // Dashed vertical equilibrium reference (θ = 0)
          drawLine(
            color = LabTextMuted.copy(alpha = 0.55f),
            start = pivot,
            end = Offset(pivot.x, pivot.y + rodPx + bobRadius + 6.dp.toPx()),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = dashEffect,
          )

          // Initial-angle sweep arc marker (θ₀) measured from downward vertical (90° in screen coords)
          val arcRadius = (rodPx * 0.38f).coerceIn(22.dp.toPx(), 64.dp.toPx())
          val initAngleDegFloat = initialAngleDeg.toFloat()
          if (abs(initAngleDegFloat) >= 1f) {
            drawArc(
              color = LabViolet.copy(alpha = 0.22f),
              startAngle = 90f,
              sweepAngle = -initAngleDegFloat,
              useCenter = true,
              topLeft = Offset(pivot.x - arcRadius, pivot.y - arcRadius),
              size = Size(arcRadius * 2f, arcRadius * 2f),
            )
            drawArc(
              color = LabViolet.copy(alpha = 0.78f),
              startAngle = 90f,
              sweepAngle = -initAngleDegFloat,
              useCenter = false,
              topLeft = Offset(pivot.x - arcRadius, pivot.y - arcRadius),
              size = Size(arcRadius * 2f, arcRadius * 2f),
              style = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round),
            )
          }

          // Subtle swing path arc for the nonlinear bob
          val initRad = initialAngleDeg * (PI / 180.0)
          if (absInitDeg >= 2.0) {
            val sweepDeg = (2.0 * absInitDeg).toFloat()
            drawArc(
              color = LabCyan.copy(alpha = 0.16f),
              startAngle = 90f - absInitDeg.toFloat(),
              sweepAngle = sweepDeg,
              useCenter = false,
              topLeft = Offset(pivot.x - rodPx, pivot.y - rodPx),
              size = Size(rodPx * 2f, rodPx * 2f),
              style = Stroke(width = 1.25.dp.toPx(), pathEffect = ghostDashEffect),
            )
            // Starting position marker dot
            val startBob = Offset(
              pivot.x + (rodPx * sin(initRad)).toFloat(),
              pivot.y + (rodPx * cos(initRad)).toFloat(),
            )
            drawCircle(
              color = LabViolet.copy(alpha = 0.65f),
              radius = 3.5.dp.toPx(),
              center = startBob,
            )
          }

          // Optional small-angle SHM ghost bob comparison
          if (showShmGhost) {
            val shmTheta = snap.shmAngleRad
            val shmBob = Offset(
              pivot.x + (rodPx * sin(shmTheta)).toFloat(),
              pivot.y + (rodPx * cos(shmTheta)).toFloat(),
            )
            drawLine(
              color = LabAmberSoft.copy(alpha = 0.55f),
              start = pivot,
              end = shmBob,
              strokeWidth = 1.75.dp.toPx(),
              pathEffect = ghostDashEffect,
              cap = StrokeCap.Round,
            )
            drawCircle(
              color = LabAmberSoft.copy(alpha = 0.22f),
              radius = bobRadius * 0.92f,
              center = shmBob,
            )
            drawCircle(
              color = LabAmberSoft.copy(alpha = 0.85f),
              radius = bobRadius * 0.92f,
              center = shmBob,
              style = Stroke(width = 1.8.dp.toPx(), pathEffect = ghostDashEffect),
            )
          }

          // Actual nonlinear pendulum rod and bob
          val theta = snap.angleRad
          val bob = Offset(
            pivot.x + (rodPx * sin(theta)).toFloat(),
            pivot.y + (rodPx * cos(theta)).toFloat(),
          )
          val inCompression = snap.rodTensionN < -1e-6
          val rodColor = if (inCompression) LabCoral else LabCyan

          drawLine(
            color = rodColor.copy(alpha = 0.92f),
            start = pivot,
            end = bob,
            strokeWidth = 2.6.dp.toPx(),
            cap = StrokeCap.Round,
          )

          // Soft radial glow around the nonlinear bob
          drawCircle(
            brush = Brush.radialGradient(
              colors = listOf(LabCyan.copy(alpha = 0.32f), Color.Transparent),
              center = bob,
              radius = bobRadius * 1.9f,
            ),
            radius = bobRadius * 1.9f,
            center = bob,
          )
          drawCircle(
            color = LabCyan,
            radius = bobRadius,
            center = bob,
          )
          drawCircle(
            color = Color.White.copy(alpha = 0.35f),
            radius = bobRadius * 0.38f,
            center = Offset(bob.x - bobRadius * 0.28f, bob.y - bobRadius * 0.28f),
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PendulumLegendDot(LabCyan, stringResource(R.string.pendulum_legend_nonlinear))
        if (showShmGhost) {
          PendulumLegendDot(LabAmberSoft, stringResource(R.string.pendulum_legend_shm_ghost))
        }
        PendulumLegendDot(LabViolet, stringResource(R.string.pendulum_legend_initial_angle))
        PendulumLegendDot(LabCoral, stringResource(R.string.pendulum_legend_compression))
      }
    }
  }
}

/**
 * Bounded `(θ, ω)` phase-space portrait rendered directly from [SimplePendulumController]'s
 * fixed-capacity primitive ring buffer.
 */
@Composable
fun SimplePendulumPhaseSpaceCard(
  controller: SimplePendulumController,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_pendulum_phase_graph)
  val trailPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("pendulum_phase_card"),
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
          .height(144.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("pendulum_phase_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        if (tick < 0L) return@Canvas

        val padX = 16.dp.toPx()
        val padY = 14.dp.toPx()
        val plotW = (size.width - 2f * padX).coerceAtLeast(1f)
        val plotH = (size.height - 2f * padY).coerceAtLeast(1f)
        val cx = padX + plotW * 0.5f
        val cy = padY + plotH * 0.5f

        // Zero axes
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
            val th = controller.phaseAngleAt(i)
            val om = controller.phaseOmegaAt(i)
            val x = cx + ((th / thetaScale) * (plotW * 0.5f)).toFloat()
            val y = cy - ((om / omegaScale) * (plotH * 0.5f)).toFloat()
            if (i == 0) trailPath.moveTo(x, y) else trailPath.lineTo(x, y)
          }
          drawPath(
            path = trailPath,
            color = LabEmerald.copy(alpha = 0.85f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
        }

        // Current state marker
        val curX = cx + ((controller.engine.currentAngleRad / thetaScale) * (plotW * 0.5f)).toFloat()
        val curY = cy - ((controller.engine.currentAngularVelocityRadPerS / omegaScale) * (plotH * 0.5f)).toFloat()
        drawCircle(color = LabCyan.copy(alpha = 0.28f), radius = 8.dp.toPx(), center = Offset(curX, curY))
        drawCircle(color = LabCyan, radius = 4.dp.toPx(), center = Offset(curX, curY))
      }
    }
  }
}

@Composable
private fun PendulumLegendDot(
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
