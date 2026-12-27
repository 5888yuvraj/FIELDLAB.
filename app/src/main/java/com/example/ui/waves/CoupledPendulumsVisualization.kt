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
import com.example.physics.waves.CoupledPendulumExcitation
import com.example.physics.waves.CoupledPendulumMode
import com.example.physics.waves.CoupledPendulumsEigenSolution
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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interactive canvas displaying two suspended simple pendulums coupled by a horizontal spring
 * between their bobs, with optional live Mode 1 / Mode 2 ghost bob overlays.
 */
@Composable
fun CoupledPendulumsCanvasCard(
  controller: CoupledPendulumsController,
  mass1Kg: Double,
  mass2Kg: Double,
  length1M: Double,
  length2M: Double,
  couplingSpringNPerM: Double,
  showModeOverlay: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w17_apparatus_canvas)
  val springPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w17_apparatus_card"),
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
          text = stringResource(R.string.w17_section_visual),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          W17LegendDot(color = LabCyan, label = "m₁")
          W17LegendDot(color = LabCoral, label = "m₂")
          if (showModeOverlay) {
            W17LegendDot(color = LabEmerald, label = stringResource(R.string.w17_legend_mode1))
            W17LegendDot(color = LabViolet, label = stringResource(R.string.w17_legend_mode2))
          }
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(215.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w17_apparatus_canvas"),
      ) {
        // Subscribe to high-frequency tick without recomposing parent cards.
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val snap = controller.engine.snapshot()

        drawW17Grid()

        val beamY = size.height * 0.14f
        val leftMargin = size.width * 0.12f
        val rightMargin = size.width * 0.88f
        val pivot1X = size.width * 0.31f
        val pivot2X = size.width * 0.69f

        // Overhead rigid beam
        drawRoundRect(
          color = LabSurfaceElevated,
          topLeft = Offset(leftMargin, beamY - 9f),
          size = Size(rightMargin - leftMargin, 10f),
          cornerRadius = CornerRadius(4f, 4f),
        )
        drawLine(
          color = LabTextMuted,
          start = Offset(leftMargin, beamY + 1f),
          end = Offset(rightMargin, beamY + 1f),
          strokeWidth = 2f,
        )

        // Length scaling relative to canvas height
        val maxLen = maxOf(length1M, length2M, 1.0)
        val maxRodPx = size.height * 0.66f
        val len1Px = (length1M / maxLen * maxRodPx).toFloat().coerceAtLeast(size.height * 0.28f)
        val len2Px = (length2M / maxLen * maxRodPx).toFloat().coerceAtLeast(size.height * 0.28f)

        // Vertical equilibrium guides
        drawLine(
          color = LabBorderSubtle,
          start = Offset(pivot1X, beamY),
          end = Offset(pivot1X, size.height - 14f),
          strokeWidth = 1.4f,
          pathEffect = dashEffect,
        )
        drawLine(
          color = LabBorderSubtle,
          start = Offset(pivot2X, beamY),
          end = Offset(pivot2X, size.height - 14f),
          strokeWidth = 1.4f,
          pathEffect = dashEffect,
        )

        val pivot1 = Offset(pivot1X, beamY)
        val pivot2 = Offset(pivot2X, beamY)

        // Optional live normal-mode decomposition ghost overlays
        if (showModeOverlay) {
          drawGhostPendulum(pivot1, len1Px, snap.mode1Theta1Rad, LabEmerald.copy(alpha = 0.42f), dashEffect)
          drawGhostPendulum(pivot2, len2Px, snap.mode1Theta2Rad, LabEmerald.copy(alpha = 0.42f), dashEffect)
          drawGhostPendulum(pivot1, len1Px, snap.mode2Theta1Rad, LabViolet.copy(alpha = 0.42f), dashEffect)
          drawGhostPendulum(pivot2, len2Px, snap.mode2Theta2Rad, LabViolet.copy(alpha = 0.42f), dashEffect)
        }

        // Bob positions (positive θ swings rightward/counterclockwise from downward vertical)
        val bob1 = Offset(
          x = pivot1X + len1Px * sin(snap.theta1Rad).toFloat(),
          y = beamY + len1Px * cos(snap.theta1Rad).toFloat(),
        )
        val bob2 = Offset(
          x = pivot2X + len2Px * sin(snap.theta2Rad).toFloat(),
          y = beamY + len2Px * cos(snap.theta2Rad).toFloat(),
        )

        val r1 = (12f + 4.5f * sqrt(mass1Kg.coerceAtLeast(0.2))).toFloat().coerceIn(11f, 22f)
        val r2 = (12f + 4.5f * sqrt(mass2Kg.coerceAtLeast(0.2))).toFloat().coerceIn(11f, 22f)

        // Connecting horizontal coupling spring between bobs (drawn dashed if k == 0)
        if (couplingSpringNPerM > 0.0) {
          val vecX = bob2.x - bob1.x
          val vecY = bob2.y - bob1.y
          val dist = sqrt(vecX * vecX + vecY * vecY).coerceAtLeast(1f)
          val ux = vecX / dist
          val uy = vecY / dist
          val sStart = Offset(bob1.x + ux * r1, bob1.y + uy * r1)
          val sEnd = Offset(bob2.x - ux * r2, bob2.y - uy * r2)
          drawCouplingSpring(
            path = springPath,
            start = sStart,
            end = sEnd,
            coils = 10,
            amplitude = 7.5f,
            color = LabAmberSoft,
          )
        } else {
          drawLine(
            color = LabBorderSubtle.copy(alpha = 0.6f),
            start = bob1,
            end = bob2,
            strokeWidth = 1.4f,
            pathEffect = dashEffect,
          )
        }

        // Rods
        drawLine(
          color = LabCyan.copy(alpha = 0.85f),
          start = pivot1,
          end = bob1,
          strokeWidth = 3f,
          cap = StrokeCap.Round,
        )
        drawLine(
          color = LabCoral.copy(alpha = 0.85f),
          start = pivot2,
          end = bob2,
          strokeWidth = 3f,
          cap = StrokeCap.Round,
        )

        // Pivots
        drawCircle(color = LabTextPrimary, radius = 5f, center = pivot1)
        drawCircle(color = LabCanvasBg, radius = 2.2f, center = pivot1)
        drawCircle(color = LabTextPrimary, radius = 5f, center = pivot2)
        drawCircle(color = LabCanvasBg, radius = 2.2f, center = pivot2)

        // Bobs
        drawCircle(color = LabCyan.copy(alpha = 0.22f), radius = r1 + 4f, center = bob1)
        drawCircle(color = LabCyan, radius = r1, center = bob1)
        drawCircle(color = LabTextPrimary.copy(alpha = 0.7f), radius = r1, center = bob1, style = Stroke(width = 1.5f))

        drawCircle(color = LabCoral.copy(alpha = 0.22f), radius = r2 + 4f, center = bob2)
        drawCircle(color = LabCoral, radius = r2, center = bob2)
        drawCircle(color = LabTextPrimary.copy(alpha = 0.7f), radius = r2, center = bob2, style = Stroke(width = 1.5f))
      }
    }
  }
}

/** Dual-trace angular displacement `θ₁(t)` and `θ₂(t)` history graph reusing [CoupledSampleBuffer]. */
@Composable
fun CoupledPendulumsGraphCard(
  controller: CoupledPendulumsController,
  angleScaleRad: Double,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w17_angle_graph)
  val path1 = remember { Path() }
  val path2 = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w17_graph_card"),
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
          text = stringResource(R.string.w17_section_graph),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = String.format(Locale.US, "±%.1f°", angleScaleRad * 180.0 / PI),
          style = MonoReadoutStyle.copy(fontSize = 11.sp),
          color = LabTextSecondary,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(126.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w17_angle_graph_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val midY = size.height * 0.5f
        val padY = 10f
        val halfH = (size.height * 0.5f - padY).coerceAtLeast(10f)

        drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.2f)
        drawLine(GridMinorColor, Offset(0f, midY - halfH * 0.5f), Offset(size.width, midY - halfH * 0.5f), pathEffect = dashEffect)
        drawLine(GridMinorColor, Offset(0f, midY + halfH * 0.5f), Offset(size.width, midY + halfH * 0.5f), pathEffect = dashEffect)

        val buf = controller.sampleBuffer
        val count = buf.size
        if (count < 2) return@Canvas
        val tStart = buf.oldestTime
        val tSpan = max(buf.latestTime - tStart, 4.0)
        val scale = angleScaleRad.coerceAtLeast(0.05)

        path1.reset()
        path2.reset()
        for (i in 0 until count) {
          val x = (((buf.timeAt(i) - tStart) / tSpan) * size.width).toFloat()
          val y1 = midY - ((buf.x1At(i) / scale).coerceIn(-1.2, 1.2) * halfH).toFloat()
          val y2 = midY - ((buf.x2At(i) / scale).coerceIn(-1.2, 1.2) * halfH).toFloat()
          if (i == 0) {
            path1.moveTo(x, y1)
            path2.moveTo(x, y2)
          } else {
            path1.lineTo(x, y1)
            path2.lineTo(x, y2)
          }
        }
        drawPath(path1, color = LabCyan, style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path2, color = LabCoral, style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
      }
    }
  }
}

/** Side-by-side normal-mode summary cards with frequencies, periods, mode shapes, and relative phase. */
@Composable
fun CoupledPendulumsModeSummaryCard(
  eigenSolution: CoupledPendulumsEigenSolution,
  length1M: Double,
  length2M: Double,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("w17_modes_card"),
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
          text = stringResource(R.string.w17_section_modes),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = LabSurfaceElevated,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          val badgeLabel = when {
            eigenSolution.isDegenerate && eigenSolution.isUncoupled -> stringResource(R.string.w17_status_degenerate_uncoupled)
            eigenSolution.isUncoupled -> stringResource(R.string.w17_status_uncoupled)
            eigenSolution.excitation == CoupledPendulumExcitation.PURE_MODE_1 -> "Pure Mode 1"
            eigenSolution.excitation == CoupledPendulumExcitation.PURE_MODE_2 -> "Pure Mode 2"
            eigenSolution.excitation == CoupledPendulumExcitation.STATIC_EQUILIBRIUM -> "Equilibrium"
            else -> "Superposition"
          }
          Text(
            text = badgeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = LabTextSecondary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        W17ModeMiniCard(
          mode = eigenSolution.mode1,
          length1M = length1M,
          length2M = length2M,
          accent = LabEmerald,
          isUncoupled = eigenSolution.isUncoupled,
          isDegenerate = eigenSolution.isDegenerate,
          modifier = Modifier.weight(1f),
        )
        W17ModeMiniCard(
          mode = eigenSolution.mode2,
          length1M = length1M,
          length2M = length2M,
          accent = LabViolet,
          isUncoupled = eigenSolution.isUncoupled,
          isDegenerate = eigenSolution.isDegenerate,
          modifier = Modifier.weight(1f),
        )
      }

      val phaseText = when {
        eigenSolution.isDegenerate -> stringResource(R.string.w17_relative_phase_degenerate)
        eigenSolution.relativePhaseRad != null -> String.format(
          Locale.US,
          "Relative modal phase Δα = %.1f° (%.3f rad)",
          eigenSolution.relativePhaseRad * 180.0 / PI,
          eigenSolution.relativePhaseRad,
        )
        else -> stringResource(R.string.w17_relative_phase_single_mode)
      }
      Text(
        text = phaseText,
        style = MonoReadoutStyle.copy(fontSize = 11.sp),
        color = LabTextSecondary,
      )
    }
  }
}

@Composable
private fun W17ModeMiniCard(
  mode: CoupledPendulumMode,
  length1M: Double,
  length2M: Double,
  accent: Color,
  isUncoupled: Boolean,
  isDegenerate: Boolean,
  modifier: Modifier = Modifier,
) {
  val phaseLabel = when {
    isDegenerate -> stringResource(R.string.w17_mode_degenerate)
    isUncoupled -> stringResource(R.string.w17_mode_independent)
    mode.isInPhase -> stringResource(R.string.w17_mode_in_phase)
    mode.isOutOfPhase -> stringResource(R.string.w17_mode_out_of_phase)
    else -> stringResource(R.string.w17_mode_independent)
  }
  val angleRatioText = mode.angleRatio?.let { String.format(Locale.US, "%.2f", it) } ?: "∞"
  val bobRatioText = mode.bobDisplacementRatio(length1M, length2M)?.let { String.format(Locale.US, "%.2f", it) } ?: "∞"

  Surface(
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    modifier = modifier.testTag("w17_mode_${mode.index}_card"),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Mode ${mode.index}",
          style = MaterialTheme.typography.labelMedium,
          color = accent,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = phaseLabel,
          style = MaterialTheme.typography.labelSmall,
          color = LabTextMuted,
        )
      }
      Text(
        text = String.format(Locale.US, "ω = %.3f rad/s", mode.angularFrequencyRadPerS),
        style = MonoReadoutStyle.copy(fontSize = 11.sp),
        color = LabTextPrimary,
      )
      Text(
        text = String.format(Locale.US, "f = %.3f Hz  T = %.3f s", mode.frequencyHz, mode.periodSeconds),
        style = MonoReadoutStyle.copy(fontSize = 10.sp),
        color = LabTextSecondary,
      )
      Text(
        text = "θ₂/θ₁ = $angleRatioText  x₂/x₁ = $bobRatioText",
        style = MonoReadoutStyle.copy(fontSize = 10.sp),
        color = LabTextSecondary,
      )
      Text(
        text = String.format(Locale.US, "A = %.3f  E = %.4f J", mode.modalAmplitude, mode.modalEnergyJ),
        style = MonoReadoutStyle.copy(fontSize = 10.sp),
        color = accent,
      )
    }
  }
}

@Composable
private fun W17LegendDot(color: Color, label: String) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(8.dp)
        .clip(CircleShape)
        .background(color),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = LabTextSecondary,
    )
  }
}

private fun DrawScope.drawW17Grid() {
  val step = 36f
  var x = step
  while (x < size.width) {
    drawLine(GridMinorColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
    x += step
  }
  var y = step
  while (y < size.height) {
    drawLine(GridMinorColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
    y += step
  }
}

private fun DrawScope.drawGhostPendulum(
  pivot: Offset,
  lengthPx: Float,
  angleRad: Double,
  color: Color,
  dashEffect: PathEffect,
) {
  val bob = Offset(
    x = pivot.x + lengthPx * sin(angleRad).toFloat(),
    y = pivot.y + lengthPx * cos(angleRad).toFloat(),
  )
  drawLine(
    color = color,
    start = pivot,
    end = bob,
    strokeWidth = 1.6f,
    pathEffect = dashEffect,
  )
  drawCircle(color = color, radius = 6f, center = bob, style = Stroke(width = 1.5f))
}

private fun DrawScope.drawCouplingSpring(
  path: Path,
  start: Offset,
  end: Offset,
  coils: Int,
  amplitude: Float,
  color: Color,
) {
  path.reset()
  val dx = end.x - start.x
  val dy = end.y - start.y
  val length = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
  val ux = dx / length
  val uy = dy / length
  val nx = -uy
  val ny = ux
  val lead = (length * 0.12f).coerceIn(4f, 16f)
  val coilSpan = (length - 2f * lead).coerceAtLeast(4f)
  val halfSteps = coils * 2

  path.moveTo(start.x, start.y)
  path.lineTo(start.x + ux * lead, start.y + uy * lead)
  for (i in 1 until halfSteps) {
    val t = i.toFloat() / halfSteps.toFloat()
    val sign = if (i % 2 == 1) 1f else -1f
    val along = lead + t * coilSpan
    path.lineTo(
      start.x + ux * along + nx * amplitude * sign,
      start.y + uy * along + ny * amplitude * sign,
    )
  }
  path.lineTo(end.x - ux * lead, end.y - uy * lead)
  path.lineTo(end.x, end.y)

  drawPath(
    path = path,
    color = color,
    style = Stroke(width = 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round),
  )
}
