package com.example.ui.acoustics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.acoustics.AcousticBoundaryConditions
import com.example.physics.acoustics.AcousticEndCondition
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Horizontal 1D acoustic duct visualization displaying:
 * - Actual cell-center pressure perturbation heatmap (compression warm coral, rarefaction cyan).
 * - Actual face-based longitudinal particle-motion arrows.
 * - Distinct solid hatched walls (rigid `u = 0`) vs open dashed flanges (ideal `p' = 0`).
 * - Active probe position marker, duct length, boundary configuration, and simulation time.
 */
@Composable
fun AcousticDuctVisualizationCard(
  controller: AcousticController,
  lengthMeters: Double,
  simulationTime: Double,
  boundaryConditions: AcousticBoundaryConditions,
  probeNormalizedPosition: Double,
  modifier: Modifier = Modifier,
) {
  val cd = stringResource(R.string.cd_acoustic_duct_canvas)
  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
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
          text = stringResource(R.string.acoustics_section_duct),
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "t = %.4f s • %s", simulationTime, boundaryConditions.label),
          style = MonoReadoutStyle.copy(fontSize = 11.sp),
          color = LabTokens.colors.branches.accentFor(LabBranchId.ACOUSTICS),
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(148.dp)
          .semantics { contentDescription = cd }
          .testTag("acoustic_duct_canvas"),
      ) {
        // Observe tick inside draw scope so only Canvas redraws at 60 Hz.
        val tick = controller.canvasTick.longValue
        if (tick < 0L) return@Canvas

        val pressures = controller.renderPressureBuffer
        val velocities = controller.renderVelocityBuffer
        val nCells = pressures.size
        val nFaces = velocities.size
        if (nCells < 1 || nFaces != nCells + 1) return@Canvas

        val padX = 28.dp.toPx()
        val ductTop = 26.dp.toPx()
        val ductHeight = size.height - 58.dp.toPx()
        val ductWidth = (size.width - 2f * padX).coerceAtLeast(10f)
        val ductBottom = ductTop + ductHeight
        val ductMidY = ductTop + ductHeight * 0.5f

        // Background
        drawRect(color = LabCanvasBg, size = size)

        // Compute display-only normalization scales from current actual fields.
        var maxAbsP = 0.0
        for (i in 0 until nCells) {
          val a = abs(pressures[i])
          if (a > maxAbsP) maxAbsP = a
        }
        val pScale = max(maxAbsP, 1e-6)

        var maxAbsU = 0.0
        for (j in 0 until nFaces) {
          val a = abs(velocities[j])
          if (a > maxAbsU) maxAbsU = a
        }
        val uScale = max(maxAbsU, 1e-9)

        // 1. Pressure perturbation cell heatmap (exact N cell centers).
        val cellW = ductWidth / nCells.toFloat()
        for (i in 0 until nCells) {
          val normP = (pressures[i] / pScale).toFloat().coerceIn(-1f, 1f)
          val fill = if (normP >= 0f) {
            lerp(LabCanvasBg, LabCoral, normP * 0.85f)
          } else {
            lerp(LabCanvasBg, LabCyan, (-normP) * 0.85f)
          }
          drawRect(
            color = fill,
            topLeft = Offset(padX + i * cellW, ductTop),
            size = Size(cellW + 0.5f, ductHeight),
          )
        }

        // Duct centerline
        drawLine(
          color = LabBorderSubtle,
          start = Offset(padX, ductMidY),
          end = Offset(padX + ductWidth, ductMidY),
          strokeWidth = 1.dp.toPx(),
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )

        // 2. Longitudinal particle-motion arrows sampled from actual face velocities.
        val stride = max(1, nCells / 16)
        val maxArrowHalf = (cellW * stride * 0.42f).coerceIn(6.dp.toPx(), 18.dp.toPx())
        for (j in 0 until nFaces step stride) {
          val normU = (velocities[j] / uScale).toFloat().coerceIn(-1f, 1f)
          if (abs(normU) < 0.04f) continue
          val fx = padX + (j.toFloat() / nCells.toFloat()) * ductWidth
          val len = normU * maxArrowHalf
          val endX = fx + len
          val arrowColor = if (normU > 0f) LabEmerald else LabAmber
          drawLine(
            color = arrowColor,
            start = Offset(fx, ductMidY),
            end = Offset(endX, ductMidY),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
          )
          val dir = if (normU > 0f) 1f else -1f
          val headLen = 4.5.dp.toPx()
          val headHalf = 3.5.dp.toPx()
          drawLine(
            color = arrowColor,
            start = Offset(endX, ductMidY),
            end = Offset(endX - dir * headLen, ductMidY - headHalf),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
          )
          drawLine(
            color = arrowColor,
            start = Offset(endX, ductMidY),
            end = Offset(endX - dir * headLen, ductMidY + headHalf),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
          )
        }

        // 3. Duct top & bottom walls.
        drawLine(
          color = LabTextSecondary,
          start = Offset(padX, ductTop),
          end = Offset(padX + ductWidth, ductTop),
          strokeWidth = 2.dp.toPx(),
        )
        drawLine(
          color = LabTextSecondary,
          start = Offset(padX, ductBottom),
          end = Offset(padX + ductWidth, ductBottom),
          strokeWidth = 2.dp.toPx(),
        )

        // 4. Left and right boundary representations.
        val wallThick = 10.dp.toPx()
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
        if (boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED) {
          drawRect(
            color = LabTextSecondary.copy(alpha = 0.25f),
            topLeft = Offset(padX - wallThick, ductTop - 3.dp.toPx()),
            size = Size(wallThick, ductHeight + 6.dp.toPx()),
          )
          drawLine(
            color = LabTextPrimary,
            start = Offset(padX, ductTop - 4.dp.toPx()),
            end = Offset(padX, ductBottom + 4.dp.toPx()),
            strokeWidth = 3.dp.toPx(),
          )
          // Hatch lines
          val step = 10.dp.toPx()
          var y = ductTop
          while (y < ductBottom) {
            drawLine(
              color = LabTextSecondary,
              start = Offset(padX - wallThick, y + 6.dp.toPx()),
              end = Offset(padX, y),
              strokeWidth = 1.2.dp.toPx(),
            )
            y += step
          }
        } else {
          // Ideal open flange — visually open, dashed p'=0 boundary plane.
          drawLine(
            color = LabTextSecondary,
            start = Offset(padX, ductTop),
            end = Offset(padX - 10.dp.toPx(), ductTop - 6.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
          )
          drawLine(
            color = LabTextSecondary,
            start = Offset(padX, ductBottom),
            end = Offset(padX - 10.dp.toPx(), ductBottom + 6.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
          )
          drawLine(
            color = LabCyan,
            start = Offset(padX, ductTop),
            end = Offset(padX, ductBottom),
            strokeWidth = 2.dp.toPx(),
            pathEffect = dashEffect,
          )
        }

        val rightX = padX + ductWidth
        if (boundaryConditions.right == AcousticEndCondition.RIGID_CLOSED) {
          drawRect(
            color = LabTextSecondary.copy(alpha = 0.25f),
            topLeft = Offset(rightX, ductTop - 3.dp.toPx()),
            size = Size(wallThick, ductHeight + 6.dp.toPx()),
          )
          drawLine(
            color = LabTextPrimary,
            start = Offset(rightX, ductTop - 4.dp.toPx()),
            end = Offset(rightX, ductBottom + 4.dp.toPx()),
            strokeWidth = 3.dp.toPx(),
          )
          val step = 10.dp.toPx()
          var y = ductTop
          while (y < ductBottom) {
            drawLine(
              color = LabTextSecondary,
              start = Offset(rightX, y + 6.dp.toPx()),
              end = Offset(rightX + wallThick, y),
              strokeWidth = 1.2.dp.toPx(),
            )
            y += step
          }
        } else {
          drawLine(
            color = LabTextSecondary,
            start = Offset(rightX, ductTop),
            end = Offset(rightX + 10.dp.toPx(), ductTop - 6.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
          )
          drawLine(
            color = LabTextSecondary,
            start = Offset(rightX, ductBottom),
            end = Offset(rightX + 10.dp.toPx(), ductBottom + 6.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
          )
          drawLine(
            color = LabCyan,
            start = Offset(rightX, ductTop),
            end = Offset(rightX, ductBottom),
            strokeWidth = 2.dp.toPx(),
            pathEffect = dashEffect,
          )
        }

        // 5. Probe vertical indicator line.
        val probeX = padX + (probeNormalizedPosition.toFloat().coerceIn(0f, 1f)) * ductWidth
        drawLine(
          color = LabAmber.copy(alpha = 0.9f),
          start = Offset(probeX, ductTop - 8.dp.toPx()),
          end = Offset(probeX, ductBottom + 8.dp.toPx()),
          strokeWidth = 1.5.dp.toPx(),
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f)),
        )
        drawCircle(
          color = LabAmber,
          radius = 3.5.dp.toPx(),
          center = Offset(probeX, ductTop - 8.dp.toPx()),
        )

        // Length ruler baseline.
        val rulerY = ductBottom + 16.dp.toPx()
        drawLine(
          color = LabTextMuted,
          start = Offset(padX, rulerY),
          end = Offset(rightX, rulerY),
          strokeWidth = 1.dp.toPx(),
        )
        drawLine(
          color = LabTextMuted,
          start = Offset(padX, rulerY - 4.dp.toPx()),
          end = Offset(padX, rulerY + 4.dp.toPx()),
          strokeWidth = 1.dp.toPx(),
        )
        drawLine(
          color = LabTextMuted,
          start = Offset(rightX, rulerY - 4.dp.toPx()),
          end = Offset(rightX, rulerY + 4.dp.toPx()),
          strokeWidth = 1.dp.toPx(),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = endpointBadge("L", boundaryConditions.left),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = if (boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED) LabTextSecondary else LabCyan,
        )
        Text(
          text = String.format(Locale.US, "L = %.2f m", lengthMeters),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
        Text(
          text = endpointBadge("R", boundaryConditions.right),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = if (boundaryConditions.right == AcousticEndCondition.RIGID_CLOSED) LabTextSecondary else LabCyan,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        LegendDot(LabCoral, "p′ > 0 (Compression)")
        LegendDot(LabCyan, "p′ < 0 (Rarefaction)")
        LegendDot(LabEmerald, "u → +x")
        LegendDot(LabAmber, "u ← −x")
      }

      if (boundaryConditions.left == AcousticEndCondition.OPEN_PRESSURE_RELEASE ||
        boundaryConditions.right == AcousticEndCondition.OPEN_PRESSURE_RELEASE
      ) {
        Text(
          text = stringResource(R.string.acoustics_open_end_note),
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }
    }
  }
}

/**
 * Dedicated acoustic pressure-perturbation graph `p'(x)` vs `x` (`Pa` vs `m`).
 *
 * Plots exact `N` cell-center engine samples at `x_i = (i + ½) Δx`. For ideal open endpoints,
 * displays the odd ghost-cell pressure-release boundary point `(0, 0)` or `(L, 0)` with a hollow
 * ring **without** altering the adjacent cell-center value `p_0` or `p_{N-1}`.
 */
@Composable
fun AcousticPressureGraphCard(
  controller: AcousticController,
  lengthMeters: Double,
  cellCount: Int,
  boundaryConditions: AcousticBoundaryConditions,
  simulationTime: Double,
  maxAbsPressurePa: Double,
  modifier: Modifier = Modifier,
) {
  val cd = stringResource(R.string.cd_acoustic_pressure_graph)
  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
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
          text = stringResource(R.string.acoustics_section_pressure),
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "max |p′| = %.2f Pa • N = %d cells", maxAbsPressurePa, cellCount),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabCoral,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(140.dp)
          .semantics { contentDescription = cd }
          .testTag("acoustic_pressure_graph"),
      ) {
        val tick = controller.canvasTick.longValue
        if (tick < 0L) return@Canvas

        val pressures = controller.renderPressureBuffer
        val n = pressures.size
        if (n < 1) return@Canvas

        val padX = 16.dp.toPx()
        val padY = 14.dp.toPx()
        val w = (size.width - 2f * padX).coerceAtLeast(10f)
        val h = (size.height - 2f * padY).coerceAtLeast(10f)
        val midY = padY + h * 0.5f

        drawRect(color = LabCanvasBg, size = size)

        var maxAbs = 0.0
        for (i in 0 until n) {
          val a = abs(pressures[i])
          if (a > maxAbs) maxAbs = a
        }
        val scale = max(maxAbs * 1.15, 1.0)

        fun xForMeters(x: Double): Float = padX + (x / lengthMeters).toFloat() * w
        fun yForPressure(p: Double): Float = midY - (p / scale).toFloat() * (h * 0.48f)

        // Zero-pressure equilibrium reference line.
        drawLine(
          color = LabBorderSubtle,
          start = Offset(padX, midY),
          end = Offset(padX + w, midY),
          strokeWidth = 1.dp.toPx(),
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )

        // Border lines indicating endpoints.
        drawLine(
          color = if (boundaryConditions.left == AcousticEndCondition.OPEN_PRESSURE_RELEASE) LabCyan.copy(alpha = 0.55f) else LabTextMuted.copy(alpha = 0.5f),
          start = Offset(padX, padY),
          end = Offset(padX, padY + h),
          strokeWidth = 1.5.dp.toPx(),
        )
        drawLine(
          color = if (boundaryConditions.right == AcousticEndCondition.OPEN_PRESSURE_RELEASE) LabCyan.copy(alpha = 0.55f) else LabTextMuted.copy(alpha = 0.5f),
          start = Offset(padX + w, padY),
          end = Offset(padX + w, padY + h),
          strokeWidth = 1.5.dp.toPx(),
        )

        val dx = lengthMeters / n
        val path = Path()
        if (boundaryConditions.left == AcousticEndCondition.OPEN_PRESSURE_RELEASE) {
          path.moveTo(xForMeters(0.0), midY)
          path.lineTo(xForMeters(0.5 * dx), yForPressure(pressures[0]))
        } else {
          path.moveTo(xForMeters(0.5 * dx), yForPressure(pressures[0]))
        }
        for (i in 1 until n) {
          path.lineTo(xForMeters((i + 0.5) * dx), yForPressure(pressures[i]))
        }
        if (boundaryConditions.right == AcousticEndCondition.OPEN_PRESSURE_RELEASE) {
          path.lineTo(xForMeters(lengthMeters), midY)
        }
        drawPath(
          path = path,
          color = LabCoral,
          style = Stroke(width = 2.dp.toPx()),
        )

        // Sample markers at actual cell centers (stride for readability at high N).
        val markerStride = max(1, n / 40)
        for (i in 0 until n step markerStride) {
          drawCircle(
            color = LabCoral,
            radius = 2.dp.toPx(),
            center = Offset(xForMeters((i + 0.5) * dx), yForPressure(pressures[i])),
          )
        }

        // Open-end ghost-cell pressure-release boundary markers (p'=0 at x=0 / x=L).
        if (boundaryConditions.left == AcousticEndCondition.OPEN_PRESSURE_RELEASE) {
          drawCircle(
            color = LabCyan,
            radius = 4.dp.toPx(),
            center = Offset(xForMeters(0.0), midY),
            style = Stroke(width = 1.8.dp.toPx()),
          )
        }
        if (boundaryConditions.right == AcousticEndCondition.OPEN_PRESSURE_RELEASE) {
          drawCircle(
            color = LabCyan,
            radius = 4.dp.toPx(),
            center = Offset(xForMeters(lengthMeters), midY),
            style = Stroke(width = 1.8.dp.toPx()),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "x = 0 m (${boundaryConditions.left.label})",
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
        Text(
          text = String.format(Locale.US, "t = %.4f s", simulationTime),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
        Text(
          text = String.format(Locale.US, "L = %.2f m (%s)", lengthMeters, boundaryConditions.right.label),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }

      Text(
        text = "Cell-center sampling: xᵢ = (i + ½)Δx (N points). Ideal open-end ring marks p′ = 0 at the boundary face via odd ghost cell p₋₁ = −p₀; cell center p₀ is never forced to zero.",
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
        color = LabTextMuted,
      )
    }
  }
}

/**
 * Separate longitudinal particle-velocity graph `u(x)` vs `x` (`m/s` vs `m`).
 *
 * Plots exact `N + 1` staggered face samples at `x_j = j Δx`. Never shares scale with pressure.
 */
@Composable
fun AcousticVelocityGraphCard(
  controller: AcousticController,
  lengthMeters: Double,
  faceCount: Int,
  boundaryConditions: AcousticBoundaryConditions,
  maxAbsVelocityMPerS: Double,
  modifier: Modifier = Modifier,
) {
  val cd = stringResource(R.string.cd_acoustic_velocity_graph)
  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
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
          text = stringResource(R.string.acoustics_section_velocity),
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "max |u| = %.4f m/s • N+1 = %d faces", maxAbsVelocityMPerS, faceCount),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabEmerald,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(140.dp)
          .semantics { contentDescription = cd }
          .testTag("acoustic_velocity_graph"),
      ) {
        val tick = controller.canvasTick.longValue
        if (tick < 0L) return@Canvas

        val velocities = controller.renderVelocityBuffer
        val nFaces = velocities.size
        val nCells = nFaces - 1
        if (nCells < 1) return@Canvas

        val padX = 16.dp.toPx()
        val padY = 14.dp.toPx()
        val w = (size.width - 2f * padX).coerceAtLeast(10f)
        val h = (size.height - 2f * padY).coerceAtLeast(10f)
        val midY = padY + h * 0.5f

        drawRect(color = LabCanvasBg, size = size)

        var maxAbs = 0.0
        for (j in 0 until nFaces) {
          val a = abs(velocities[j])
          if (a > maxAbs) maxAbs = a
        }
        val scale = max(maxAbs * 1.15, 1e-4)

        fun xForFace(j: Int): Float = padX + (j.toFloat() / nCells.toFloat()) * w
        fun yForVelocity(u: Double): Float = midY - (u / scale).toFloat() * (h * 0.48f)

        // Zero-velocity reference line.
        drawLine(
          color = LabBorderSubtle,
          start = Offset(padX, midY),
          end = Offset(padX + w, midY),
          strokeWidth = 1.dp.toPx(),
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )

        val path = Path()
        path.moveTo(xForFace(0), yForVelocity(velocities[0]))
        for (j in 1 until nFaces) {
          path.lineTo(xForFace(j), yForVelocity(velocities[j]))
        }
        drawPath(
          path = path,
          color = LabEmerald,
          style = Stroke(width = 2.dp.toPx()),
        )

        // Face sample markers.
        val markerStride = max(1, nFaces / 40)
        for (j in 0 until nFaces step markerStride) {
          drawCircle(
            color = LabEmerald,
            radius = 2.dp.toPx(),
            center = Offset(xForFace(j), yForVelocity(velocities[j])),
          )
        }

        // Endpoint indicators showing rigid u=0 clamp.
        val leftColor = if (boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED) LabTextPrimary else LabEmerald
        val rightColor = if (boundaryConditions.right == AcousticEndCondition.RIGID_CLOSED) LabTextPrimary else LabEmerald
        drawCircle(
          color = leftColor,
          radius = 3.5.dp.toPx(),
          center = Offset(xForFace(0), yForVelocity(velocities[0])),
        )
        drawCircle(
          color = rightColor,
          radius = 3.5.dp.toPx(),
          center = Offset(xForFace(nCells), yForVelocity(velocities[nCells])),
        )
      }

      Text(
        text = "Face-based sampling: xⱼ = jΔx (N+1 points). Pressure p′ (Pa) measures local compression/rarefaction; particle velocity u (m/s) measures longitudinal medium motion — related but not interchangeable.",
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
        color = LabTextMuted,
      )
    }
  }
}

private fun endpointBadge(side: String, condition: AcousticEndCondition): String =
  if (condition == AcousticEndCondition.RIGID_CLOSED) {
    "$side: Rigid (u=0, Rₚ=+1)"
  } else {
    "$side: Ideal Open (p′=0, Rₚ=−1)"
  }

@Composable
private fun LegendDot(color: Color, text: String) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Canvas(modifier = Modifier.height(8.dp)) {
      drawCircle(color = color, radius = 3.dp.toPx(), center = Offset(3.dp.toPx(), size.height * 0.5f))
    }
    Text(
      text = text,
      style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp),
      color = LabTextMuted,
      maxLines = 1,
    )
  }
}
