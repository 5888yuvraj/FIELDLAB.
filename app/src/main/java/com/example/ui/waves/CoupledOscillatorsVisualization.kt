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
import com.example.physics.waves.CoupledOscillatorMode
import com.example.physics.waves.CoupledOscillatorsEigenSolution
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmberSoft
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Interactive two-mass, three-spring apparatus (`Wall — k₁ — m₁ — k₂ — m₂ — k₃ — Wall`)
 * with optional live normal-mode decomposition overlay (Mode 1 & Mode 2 ghost markers).
 */
@Composable
fun CoupledOscillatorsCanvasCard(
  controller: CoupledOscillatorsController,
  amplitudeScaleM: Double,
  mass1Kg: Double,
  mass2Kg: Double,
  showModeOverlay: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w16_apparatus_canvas)
  val springPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w16_apparatus_card"),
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
          text = stringResource(R.string.w16_section_visual),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = "k₁ — m₁ — k₂ — m₂ — k₃",
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(if (showModeOverlay) 216.dp else 160.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w16_apparatus_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        if (tick < 0L) return@Canvas

        val snap = controller.engine.snapshot()
        val w = size.width
        val h = size.height
        val mainY = if (showModeOverlay) h * 0.34f else h * 0.50f

        // Subtle grid
        val gridStep = 28.dp.toPx()
        var gx = gridStep
        while (gx < w) {
          drawLine(GridMinorColor.copy(alpha = 0.2f), Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
          gx += gridStep
        }

        val wallInset = 18.dp.toPx()
        val leftWallX = wallInset
        val rightWallX = w - wallInset
        val span = (rightWallX - leftWallX).coerceAtLeast(60f)

        val eq1X = leftWallX + span * 0.33f
        val eq2X = leftWallX + span * 0.67f
        val maxShiftPx = (span * 0.12f).coerceAtLeast(18f)
        val pxPerMeter = (maxShiftPx / max(amplitudeScaleM, 0.2)).toFloat()

        val box1W = (28 + 6 * sqrt(mass1Kg)).dp.toPx().coerceAtMost(44.dp.toPx())
        val box2W = (28 + 6 * sqrt(mass2Kg)).dp.toPx().coerceAtMost(44.dp.toPx())
        val boxH = 38.dp.toPx()

        val c1X = eq1X + (snap.x1M * pxPerMeter).toFloat()
        val c2X = eq2X + (snap.x2M * pxPerMeter).toFloat()

        // Fixed anchor walls
        drawAnchorWall(leftWallX, mainY - 30.dp.toPx(), mainY + 30.dp.toPx(), isLeft = true)
        drawAnchorWall(rightWallX, mainY - 30.dp.toPx(), mainY + 30.dp.toPx(), isLeft = false)

        // Equilibrium dashed lines
        drawLine(LabTextMuted.copy(alpha = 0.5f), Offset(eq1X, mainY - 32.dp.toPx()), Offset(eq1X, mainY + 32.dp.toPx()), 1.2.dp.toPx(), pathEffect = dashEffect)
        drawLine(LabTextMuted.copy(alpha = 0.5f), Offset(eq2X, mainY - 32.dp.toPx()), Offset(eq2X, mainY + 32.dp.toPx()), 1.2.dp.toPx(), pathEffect = dashEffect)

        // Springs k₁, k₂, k₃
        drawCoilSpring(springPath, leftWallX, c1X - box1W * 0.5f, mainY, LabCyan.copy(alpha = 0.85f), coils = 7)
        drawCoilSpring(springPath, c1X + box1W * 0.5f, c2X - box2W * 0.5f, mainY, LabViolet.copy(alpha = 0.9f), coils = 6)
        drawCoilSpring(springPath, c2X + box2W * 0.5f, rightWallX, mainY, LabCoral.copy(alpha = 0.85f), coils = 7)

        // Displacement indicator vectors from equilibrium
        drawDisplacementBar(eq1X, c1X, mainY - boxH * 0.5f - 8.dp.toPx(), LabCyan)
        drawDisplacementBar(eq2X, c2X, mainY - boxH * 0.5f - 8.dp.toPx(), LabCoral)

        // Mass blocks
        drawMassBlock(c1X, mainY, box1W, boxH, LabCyan)
        drawMassBlock(c2X, mainY, box2W, boxH, LabCoral)

        // Optional live modal decomposition overlay lanes comparing Mode 1 and Mode 2
        if (showModeOverlay) {
          val lane1Y = h * 0.69f
          val lane2Y = h * 0.87f
          drawLine(LabBorderSubtle.copy(alpha = 0.6f), Offset(leftWallX, h * 0.54f), Offset(rightWallX, h * 0.54f), 1.dp.toPx())

          // Mode 1 lane
          drawModeLane(
            eq1X = eq1X,
            eq2X = eq2X,
            dx1 = (snap.mode1X1M * pxPerMeter).toFloat(),
            dx2 = (snap.mode1X2M * pxPerMeter).toFloat(),
            y = lane1Y,
            accent = LabEmerald,
            dashEffect = dashEffect,
          )
          // Mode 2 lane
          drawModeLane(
            eq1X = eq1X,
            eq2X = eq2X,
            dx1 = (snap.mode2X1M * pxPerMeter).toFloat(),
            dx2 = (snap.mode2X2M * pxPerMeter).toFloat(),
            y = lane2Y,
            accent = LabAmberSoft,
            dashEffect = dashEffect,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        W16LegendDot(LabCyan, "m₁ / k₁")
        W16LegendDot(LabViolet, "k₂")
        W16LegendDot(LabCoral, "m₂ / k₃")
        if (showModeOverlay) {
          W16LegendDot(LabEmerald, stringResource(R.string.w16_legend_mode1))
          W16LegendDot(LabAmberSoft, stringResource(R.string.w16_legend_mode2))
        }
      }
    }
  }
}

/** Dual-trace displacement history graph reusing [CoupledSampleBuffer]. */
@Composable
fun CoupledOscillatorsGraphCard(
  controller: CoupledOscillatorsController,
  amplitudeScaleM: Double,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w16_displacement_graph)
  val path1 = remember { Path() }
  val path2 = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w16_graph_card"),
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
          text = stringResource(R.string.coupled_section_graph),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          W16LegendDot(LabCyan, "x₁(t)")
          W16LegendDot(LabCoral, "x₂(t)")
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(132.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w16_graph_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        if (tick < 0L) return@Canvas

        val padX = 10.dp.toPx()
        val padY = 12.dp.toPx()
        val plotW = (size.width - 2f * padX).coerceAtLeast(1f)
        val plotH = (size.height - 2f * padY).coerceAtLeast(1f)
        val midY = padY + plotH * 0.5f

        drawLine(GridMajorColor.copy(alpha = 0.65f), Offset(padX, midY), Offset(size.width - padX, midY), 1.dp.toPx(), pathEffect = dashEffect)

        val buf = controller.sampleBuffer
        val count = buf.size
        if (count >= 2) {
          val tStart = buf.oldestTime
          val tSpan = (buf.latestTime - tStart).coerceAtLeast(1e-3)
          val yScale = max(amplitudeScaleM * 1.1, 0.2)
          path1.reset()
          path2.reset()
          for (i in 0 until count) {
            val x = padX + (((buf.timeAt(i) - tStart) / tSpan) * plotW).toFloat()
            val y1 = midY - ((buf.x1At(i) / yScale) * (plotH * 0.48f)).toFloat()
            val y2 = midY - ((buf.x2At(i) / yScale) * (plotH * 0.48f)).toFloat()
            if (i == 0) {
              path1.moveTo(x, y1)
              path2.moveTo(x, y2)
            } else {
              path1.lineTo(x, y1)
              path2.lineTo(x, y2)
            }
          }
          drawPath(path1, LabCyan, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
          drawPath(path2, LabCoral, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
      }
    }
  }
}

/** Side-by-side normal-mode shape comparison with frequencies, amplitudes, energies, and relative phase. */
@Composable
fun CoupledOscillatorsModeSummaryCard(
  eigenSolution: CoupledOscillatorsEigenSolution,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w16_modes_card"),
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
          text = stringResource(R.string.w16_section_modes),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = eigenSolution.excitation.name.replace('_', ' '),
          style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
          color = LabViolet,
          modifier = Modifier.testTag("w16_excitation_badge"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ModeMiniCard(eigenSolution.mode1, LabEmerald, Modifier.weight(1f))
        ModeMiniCard(eigenSolution.mode2, LabAmberSoft, Modifier.weight(1f))
      }

      val relPhaseText = eigenSolution.relativePhaseRad?.let {
        String.format(Locale.US, "Δφ = φ₂ − φ₁ = %+.1f° (%+.2f rad)", it * (180.0 / PI), it)
      } ?: stringResource(R.string.w16_relative_phase_single_mode)

      Text(
        text = relPhaseText,
        style = MonoReadoutStyle.copy(fontSize = 10.sp),
        color = LabTextSecondary,
      )
    }
  }
}

@Composable
private fun ModeMiniCard(
  mode: CoupledOscillatorMode,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  val shapeLabel = when {
    mode.isInPhase -> stringResource(R.string.w16_mode_in_phase)
    mode.isOutOfPhase -> stringResource(R.string.w16_mode_out_of_phase)
    else -> stringResource(R.string.w16_mode_independent)
  }
  val ratioText = mode.displacementRatio?.let { String.format(Locale.US, "%+.2f", it) } ?: "∞"

  Surface(
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "MODE ${mode.index}",
          style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
          color = accent,
        )
        Text(
          text = shapeLabel,
          style = MonoReadoutStyle.copy(fontSize = 8.sp),
          color = LabTextMuted,
        )
      }
      Text(
        text = String.format(Locale.US, "ω=%.2f • f=%.2f Hz", mode.angularFrequencyRadPerS, mode.frequencyHz),
        style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
        color = LabTextPrimary,
      )
      Text(
        text = String.format(Locale.US, "φ₂/φ₁ = %s • T=%.2f s", ratioText, mode.periodSeconds),
        style = MonoReadoutStyle.copy(fontSize = 9.sp),
        color = LabTextSecondary,
      )
      Text(
        text = String.format(Locale.US, "A=%.2f • E=%.3f J", mode.modalAmplitude, mode.modalEnergyJ),
        style = MonoReadoutStyle.copy(fontSize = 9.sp),
        color = accent,
      )
    }
  }
}

private fun DrawScope.drawAnchorWall(x: Float, topY: Float, bottomY: Float, isLeft: Boolean) {
  drawLine(GridMajorColor, Offset(x, topY), Offset(x, bottomY), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
  val sign = if (isLeft) -1f else 1f
  var hy = topY + 6.dp.toPx()
  while (hy < bottomY) {
    drawLine(LabTextMuted.copy(alpha = 0.5f), Offset(x, hy), Offset(x + sign * 7.dp.toPx(), hy - 5.dp.toPx()), 1.2.dp.toPx())
    hy += 9.dp.toPx()
  }
}

private fun DrawScope.drawCoilSpring(
  path: Path,
  startX: Float,
  endX: Float,
  centerY: Float,
  color: Color,
  coils: Int,
) {
  val left = startX
  val right = max(endX, startX + 8f)
  val len = right - left
  val lead = (len * 0.12f).coerceAtMost(10.dp.toPx())
  val coilSpan = (len - 2f * lead).coerceAtLeast(4f)
  val amp = 8.dp.toPx()

  path.reset()
  path.moveTo(left, centerY)
  path.lineTo(left + lead, centerY)
  val segments = coils * 2
  for (i in 1..segments) {
    val t = i.toFloat() / segments.toFloat()
    val x = left + lead + t * coilSpan
    val y = if (i == segments) centerY else centerY + (if (i % 2 == 1) -amp else amp)
    path.lineTo(x, y)
  }
  path.lineTo(right, centerY)
  drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawMassBlock(cx: Float, cy: Float, w: Float, h: Float, color: Color) {
  drawRoundRect(
    color = color.copy(alpha = 0.25f),
    topLeft = Offset(cx - w * 0.5f, cy - h * 0.5f),
    size = Size(w, h),
    cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
  )
  drawRoundRect(
    color = color,
    topLeft = Offset(cx - w * 0.5f, cy - h * 0.5f),
    size = Size(w, h),
    cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
    style = Stroke(width = 2.dp.toPx()),
  )
}

private fun DrawScope.drawDisplacementBar(eqX: Float, curX: Float, y: Float, color: Color) {
  if (abs(curX - eqX) < 3f) return
  drawLine(color.copy(alpha = 0.85f), Offset(eqX, y), Offset(curX, y), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
  drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(curX, y))
}

private fun DrawScope.drawModeLane(
  eq1X: Float,
  eq2X: Float,
  dx1: Float,
  dx2: Float,
  y: Float,
  accent: Color,
  dashEffect: PathEffect,
) {
  val m1x = eq1X + dx1
  val m2x = eq2X + dx2
  drawLine(accent.copy(alpha = 0.35f), Offset(eq1X, y), Offset(eq2X, y), 1.dp.toPx(), pathEffect = dashEffect)
  drawLine(accent.copy(alpha = 0.7f), Offset(m1x, y), Offset(m2x, y), 1.6.dp.toPx())
  drawCircle(accent.copy(alpha = 0.22f), radius = 7.dp.toPx(), center = Offset(m1x, y))
  drawCircle(accent, radius = 7.dp.toPx(), center = Offset(m1x, y), style = Stroke(1.6.dp.toPx()))
  drawCircle(accent.copy(alpha = 0.22f), radius = 7.dp.toPx(), center = Offset(m2x, y))
  drawCircle(accent, radius = 7.dp.toPx(), center = Offset(m2x, y), style = Stroke(1.6.dp.toPx()))
}

@Composable
private fun W16LegendDot(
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
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = LabTextSecondary,
      maxLines = 1,
    )
  }
}
