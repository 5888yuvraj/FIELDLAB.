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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.acoustics.AcousticAttenuationParameters
import com.example.physics.acoustics.AcousticBoundaryConditions
import com.example.physics.acoustics.AcousticEndCondition
import com.example.physics.acoustics.AcousticFrequencySpacing
import com.example.physics.acoustics.AcousticFrequencySweepResult
import com.example.physics.acoustics.AcousticLayer
import com.example.physics.acoustics.AttenuatedAcousticFrequencySweepResult
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max

private val LayerAccentColors = listOf(LabCyan, LabAmber, LabEmerald, LabCoral)

/**
 * Horizontal layered-medium acoustic duct visualization displaying:
 * - Visually distinct shaded regions for 2 to 4 contiguous material layers with legend chips.
 * - Solid vertical internal material interfaces at exact face positions `x_k`.
 * - Actual cell-center pressure perturbation heatmap and actual face-velocity motion arrows.
 * - Hatched rigid walls (`u = 0`) vs dashed ideal open flanges (`p' = 0`).
 * - Separate display-only amplification slider (never affects physics calculations).
 */
@Composable
fun LayeredAcousticDuctVisualizationCard(
  controller: LayeredAcousticController,
  layers: List<AcousticLayer>,
  lengthMeters: Double,
  simulationTime: Double,
  boundaryConditions: AcousticBoundaryConditions,
  displayGain: Double,
  onDisplayGainChange: (Double) -> Unit,
  layerAttenuations: List<AcousticAttenuationParameters> = emptyList(),
  modifier: Modifier = Modifier,
) {
  val cd = stringResource(R.string.cd_layered_duct_canvas)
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
          text = stringResource(R.string.layered_section_duct),
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "t = %.4f s • %s", simulationTime, boundaryConditions.label),
          style = MonoReadoutStyle.copy(fontSize = 11.sp),
          color = LabTokens.colors.branches.accentFor(LabBranchId.ACOUSTICS),
        )
      }

      // Layer legend row with distinct color bands, ρ, c, Z.
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          layers.forEachIndexed { idx, layer ->
            val accent = LayerAccentColors[idx % LayerAccentColors.size]
            Surface(
              color = accent.copy(alpha = 0.12f),
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
              modifier = Modifier
                .weight(1f)
                .testTag("layered_legend_layer_$idx"),
            ) {
              Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                Text(
                  text = "L${idx + 1}: ${layer.displayLabel(idx)}",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                  color = accent,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = String.format(Locale.US, "ρ=%.2f c=%.0f", layer.densityKgPerM3, layer.soundSpeedMPerS),
                  style = MonoReadoutStyle.copy(fontSize = 9.sp),
                  color = LabTextSecondary,
                  maxLines = 1,
                )
                Text(
                  text = String.format(Locale.US, "Z=%.0f", layer.characteristicImpedance),
                  style = MonoReadoutStyle.copy(fontSize = 9.sp),
                  color = LabTextPrimary,
                  maxLines = 1,
                )
                val att = layerAttenuations.getOrNull(idx)
                if (att != null && att.referenceAttenuationNpPerM > 0.0) {
                  val isOuter = idx == 0 || idx == layers.lastIndex
                  Text(
                    text = if (isOuter) {
                      String.format(Locale.US, "α=%.2f (ref)", att.referenceAttenuationNpPerM)
                    } else {
                      String.format(Locale.US, "α=%.2f Np/m", att.referenceAttenuationNpPerM)
                    },
                    style = MonoReadoutStyle.copy(fontSize = 8.sp),
                    color = LabCoral,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(152.dp)
          .semantics { contentDescription = cd }
          .testTag("layered_duct_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        if (tick < 0L) return@Canvas

        val pressures = controller.renderPressureBuffer
        val velocities = controller.renderVelocityBuffer
        val interfaces = controller.renderInterfacePositions
        val nCells = pressures.size
        val nFaces = velocities.size
        if (nCells < 2 || nFaces != nCells + 1) return@Canvas

        val padX = 26.dp.toPx()
        val ductTop = 22.dp.toPx()
        val ductHeight = size.height - 54.dp.toPx()
        val ductWidth = (size.width - 2f * padX).coerceAtLeast(10f)
        val ductBottom = ductTop + ductHeight
        val ductMidY = ductTop + ductHeight * 0.5f

        drawRect(color = LabCanvasBg, size = size)

        // 1. Distinct layer background tints.
        var cellCursor = 0
        val cellW = ductWidth / nCells.toFloat()
        layers.forEachIndexed { idx, layer ->
          val xStart = padX + cellCursor * cellW
          val widthPx = layer.cellCount * cellW
          val tint = LayerAccentColors[idx % LayerAccentColors.size]
          drawRect(
            color = tint.copy(alpha = 0.08f),
            topLeft = Offset(xStart, ductTop),
            size = Size(widthPx, ductHeight),
          )
          // Top strip color indicator per layer.
          drawRect(
            color = tint.copy(alpha = 0.70f),
            topLeft = Offset(xStart, ductTop - 6.dp.toPx()),
            size = Size(widthPx, 4.dp.toPx()),
          )
          cellCursor += layer.cellCount
        }

        // Display-only normalization scales from current actual fields.
        var maxAbsP = 0.0
        for (i in 0 until nCells) {
          val a = abs(pressures[i])
          if (a > maxAbsP) maxAbsP = a
        }
        val pScale = max(maxAbsP, 1e-6) / displayGain

        var maxAbsU = 0.0
        for (j in 0 until nFaces) {
          val a = abs(velocities[j])
          if (a > maxAbsU) maxAbsU = a
        }
        val uScale = max(maxAbsU, 1e-9) / displayGain

        // 2. Actual cell-center pressure heatmap overlay.
        for (i in 0 until nCells) {
          val normP = (pressures[i] / pScale).toFloat().coerceIn(-1f, 1f)
          val alpha = abs(normP) * 0.80f
          if (alpha > 0.01f) {
            val fill = if (normP >= 0f) LabCoral.copy(alpha = alpha) else LabCyan.copy(alpha = alpha)
            drawRect(
              color = fill,
              topLeft = Offset(padX + i * cellW, ductTop),
              size = Size(cellW + 0.5f, ductHeight),
            )
          }
        }

        // Centerline
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
        drawLine(
          color = LabBorderSubtle,
          start = Offset(padX, ductMidY),
          end = Offset(padX + ductWidth, ductMidY),
          strokeWidth = 1.dp.toPx(),
          pathEffect = dash,
        )

        // 3. Actual face particle-motion arrows.
        val stride = max(1, nCells / 18)
        val maxArrowHalf = (cellW * stride * 0.40f).coerceIn(6.dp.toPx(), 16.dp.toPx())
        for (j in 0 until nFaces step stride) {
          val normU = (velocities[j] / uScale).toFloat().coerceIn(-1f, 1f)
          if (abs(normU) < 0.04f) continue
          val fx = padX + (j.toFloat() / nCells.toFloat()) * ductWidth
          val endX = fx + normU * maxArrowHalf
          val arrowColor = if (normU > 0f) LabEmerald else LabAmber
          drawLine(
            color = arrowColor,
            start = Offset(fx, ductMidY),
            end = Offset(endX, ductMidY),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round,
          )
          val dir = if (normU > 0f) 1f else -1f
          drawLine(arrowColor, Offset(endX, ductMidY), Offset(endX - dir * 4.dp.toPx(), ductMidY - 3.dp.toPx()), 1.8.dp.toPx())
          drawLine(arrowColor, Offset(endX, ductMidY), Offset(endX - dir * 4.dp.toPx(), ductMidY + 3.dp.toPx()), 1.8.dp.toPx())
        }

        // 4. Internal material interfaces aligned at exact positions x_k.
        interfaces.forEach { posM ->
          val ix = padX + ((posM / lengthMeters).toFloat().coerceIn(0f, 1f)) * ductWidth
          drawLine(
            color = LabTextPrimary,
            start = Offset(ix, ductTop - 8.dp.toPx()),
            end = Offset(ix, ductBottom + 6.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 5f)),
          )
        }

        // 5. Outer walls and endpoints.
        drawLine(LabTextSecondary, Offset(padX, ductTop), Offset(padX + ductWidth, ductTop), 2.dp.toPx())
        drawLine(LabTextSecondary, Offset(padX, ductBottom), Offset(padX + ductWidth, ductBottom), 2.dp.toPx())

        val wallThick = 10.dp.toPx()
        if (boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED) {
          drawRect(LabTextSecondary.copy(alpha = 0.25f), Offset(padX - wallThick, ductTop - 3.dp.toPx()), Size(wallThick, ductHeight + 6.dp.toPx()))
          drawLine(LabTextPrimary, Offset(padX, ductTop - 4.dp.toPx()), Offset(padX, ductBottom + 4.dp.toPx()), 3.dp.toPx())
        } else {
          drawLine(LabCyan, Offset(padX, ductTop), Offset(padX, ductBottom), 2.dp.toPx(), pathEffect = dash)
        }
        val rightX = padX + ductWidth
        if (boundaryConditions.right == AcousticEndCondition.RIGID_CLOSED) {
          drawRect(LabTextSecondary.copy(alpha = 0.25f), Offset(rightX, ductTop - 3.dp.toPx()), Size(wallThick, ductHeight + 6.dp.toPx()))
          drawLine(LabTextPrimary, Offset(rightX, ductTop - 4.dp.toPx()), Offset(rightX, ductBottom + 4.dp.toPx()), 3.dp.toPx())
        } else {
          drawLine(LabCyan, Offset(rightX, ductTop), Offset(rightX, ductBottom), 2.dp.toPx(), pathEffect = dash)
        }

        // 6. Length ruler bar.
        val rulerY = ductBottom + 16.dp.toPx()
        drawLine(LabTextMuted, Offset(padX, rulerY), Offset(rightX, rulerY), 1.dp.toPx())
        drawLine(LabTextMuted, Offset(padX, rulerY - 4.dp.toPx()), Offset(padX, rulerY + 4.dp.toPx()), 1.dp.toPx())
        drawLine(LabTextMuted, Offset(rightX, rulerY - 4.dp.toPx()), Offset(rightX, rulerY + 4.dp.toPx()), 1.dp.toPx())
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = String.format(Locale.US, "0 m   •   L = %.2f m", lengthMeters),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
        Text(
          text = "Coral: +p′  Cyan: −p′  •  Green/Amber: ±u",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
      }

      // Separate display-only amplification slider.
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = String.format(Locale.US, "Display gain: %.2f×", displayGain),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
        Slider(
          value = displayGain.toFloat(),
          onValueChange = { onDisplayGainChange(it.toDouble()) },
          valueRange = 0.25f..5.0f,
          colors = SliderDefaults.colors(
            thumbColor = LabTokens.colors.branches.accentFor(LabBranchId.ACOUSTICS),
            activeTrackColor = LabTokens.colors.branches.accentFor(LabBranchId.ACOUSTICS),
          ),
          modifier = Modifier
            .weight(1f)
            .testTag("layered_display_gain_slider"),
        )
      }
      Text(
        text = "Display gain affects visual scaling only; physical solver values remain unchanged.",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
        color = LabTextMuted,
      )
    }
  }
}

/** Pressure perturbation graph plotting exact `N` cell-center `p'_i` values across layers. */
@Composable
fun LayeredAcousticPressureGraphCard(
  controller: LayeredAcousticController,
  lengthMeters: Double,
  cellCount: Int,
  boundaryConditions: AcousticBoundaryConditions,
  maxAbsPressurePa: Double,
  displayGain: Double,
  modifier: Modifier = Modifier,
) {
  val cd = stringResource(R.string.cd_layered_pressure_graph)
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
          text = String.format(Locale.US, "N=%d cells • max|p′|=%.2f Pa", cellCount, maxAbsPressurePa),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabCoral,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(136.dp)
          .semantics { contentDescription = cd }
          .testTag("layered_pressure_graph"),
      ) {
        val tick = controller.canvasTick.longValue
        if (tick < 0L) return@Canvas
        val p = controller.renderPressureBuffer
        val interfaces = controller.renderInterfacePositions
        val n = p.size
        if (n < 2) return@Canvas

        drawRect(color = LabCanvasBg, size = size)
        val padL = 12.dp.toPx()
        val padR = 12.dp.toPx()
        val padY = 14.dp.toPx()
        val w = (size.width - padL - padR).coerceAtLeast(10f)
        val h = (size.height - 2f * padY).coerceAtLeast(10f)
        val midY = padY + h * 0.5f

        // Zero baseline.
        drawLine(LabBorderSubtle, Offset(padL, midY), Offset(padL + w, midY), 1.dp.toPx())

        // Material interface dividers.
        val ifaceDash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
        interfaces.forEach { posM ->
          val ix = padL + ((posM / lengthMeters).toFloat().coerceIn(0f, 1f)) * w
          drawLine(LabTextMuted.copy(alpha = 0.7f), Offset(ix, padY), Offset(ix, padY + h), 1.2.dp.toPx(), pathEffect = ifaceDash)
        }

        var peak = 0.0
        for (i in 0 until n) {
          val a = abs(p[i])
          if (a > peak) peak = a
        }
        val scale = max(peak, 1.0) / displayGain

        val path = Path()
        for (i in 0 until n) {
          val x = padL + ((i + 0.5f) / n.toFloat()) * w
          val norm = (p[i] / scale).toFloat().coerceIn(-1f, 1f)
          val y = midY - norm * (h * 0.46f)
          if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = LabCoral, style = Stroke(width = 2.dp.toPx()))

        // Hollow ring markers at ideal open pressure-release endpoints (ghost p'=0).
        if (boundaryConditions.left == AcousticEndCondition.OPEN_PRESSURE_RELEASE) {
          drawCircle(color = LabCyan, radius = 4.dp.toPx(), center = Offset(padL, midY), style = Stroke(1.8.dp.toPx()))
        }
        if (boundaryConditions.right == AcousticEndCondition.OPEN_PRESSURE_RELEASE) {
          drawCircle(color = LabCyan, radius = 4.dp.toPx(), center = Offset(padL + w, midY), style = Stroke(1.8.dp.toPx()))
        }
      }
    }
  }
}

/** Separate longitudinal particle-velocity graph plotting exact `N + 1` face `u_j` values. */
@Composable
fun LayeredAcousticVelocityGraphCard(
  controller: LayeredAcousticController,
  lengthMeters: Double,
  faceCount: Int,
  boundaryConditions: AcousticBoundaryConditions,
  maxAbsVelocityMPerS: Double,
  displayGain: Double,
  modifier: Modifier = Modifier,
) {
  val cd = stringResource(R.string.cd_layered_velocity_graph)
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
          text = String.format(Locale.US, "%d faces • max|u|=%.4f m/s", faceCount, maxAbsVelocityMPerS),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabEmerald,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(136.dp)
          .semantics { contentDescription = cd }
          .testTag("layered_velocity_graph"),
      ) {
        val tick = controller.canvasTick.longValue
        if (tick < 0L) return@Canvas
        val u = controller.renderVelocityBuffer
        val interfaces = controller.renderInterfacePositions
        val nFaces = u.size
        if (nFaces < 3) return@Canvas
        val nCells = nFaces - 1

        drawRect(color = LabCanvasBg, size = size)
        val padL = 12.dp.toPx()
        val padR = 12.dp.toPx()
        val padY = 14.dp.toPx()
        val w = (size.width - padL - padR).coerceAtLeast(10f)
        val h = (size.height - 2f * padY).coerceAtLeast(10f)
        val midY = padY + h * 0.5f

        drawLine(LabBorderSubtle, Offset(padL, midY), Offset(padL + w, midY), 1.dp.toPx())

        val ifaceDash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
        interfaces.forEach { posM ->
          val ix = padL + ((posM / lengthMeters).toFloat().coerceIn(0f, 1f)) * w
          drawLine(LabTextMuted.copy(alpha = 0.7f), Offset(ix, padY), Offset(ix, padY + h), 1.2.dp.toPx(), pathEffect = ifaceDash)
        }

        var peak = 0.0
        for (j in 0 until nFaces) {
          val a = abs(u[j])
          if (a > peak) peak = a
        }
        val scale = max(peak, 1e-6) / displayGain

        val path = Path()
        for (j in 0 until nFaces) {
          val x = padL + (j.toFloat() / nCells.toFloat()) * w
          val norm = (u[j] / scale).toFloat().coerceIn(-1f, 1f)
          val y = midY - norm * (h * 0.46f)
          if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = LabEmerald, style = Stroke(width = 2.dp.toPx()))

        if (boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED) {
          drawCircle(color = LabAmber, radius = 4.dp.toPx(), center = Offset(padL, midY))
        }
        if (boundaryConditions.right == AcousticEndCondition.RIGID_CLOSED) {
          drawCircle(color = LabAmber, radius = 4.dp.toPx(), center = Offset(padL + w, midY))
        }
      }
    }
  }
}

/** Compact multi-trace analytical frequency-response graphs for layered transmission sweeps. */
@Composable
fun LayeredFrequencyResponseGraphs(
  sweep: AcousticFrequencySweepResult,
  modifier: Modifier = Modifier,
) {
  val samples = sweep.samples
  if (samples.size < 2) return
  val fMin = sweep.parameters.minFrequencyHz
  val fMax = sweep.parameters.maxFrequencyHz
  val isLog = sweep.parameters.spacing == AcousticFrequencySpacing.LOGARITHMIC
  val logMin = if (isLog) ln(fMin) else 0.0
  val logSpan = if (isLog) (ln(fMax) - logMin).coerceAtLeast(1e-12) else 1.0
  val linSpan = (fMax - fMin).coerceAtLeast(1e-12)

  fun xFrac(f: Double): Float = if (isLog) {
    ((ln(f) - logMin) / logSpan).toFloat().coerceIn(0f, 1f)
  } else {
    ((f - fMin) / linSpan).toFloat().coerceIn(0f, 1f)
  }

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // 1. Transmission magnitude |T_p(f)|.
    val maxTp = max(1.0, samples.maxOf { it.transmissionMagnitude })
    Text(
      text = String.format(Locale.US, "Transmission Magnitude |Tₚ(f)| (max %.3f)", maxTp),
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(104.dp)
        .semantics { contentDescription = "Transmission pressure magnitude versus frequency" }
        .testTag("layered_freq_tp_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      val path = Path()
      samples.forEachIndexed { idx, s ->
        val x = pad + xFrac(s.frequencyHz) * w
        val y = pad + h - ((s.transmissionMagnitude / maxTp).toFloat().coerceIn(0f, 1f)) * h
        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
      }
      drawPath(path, color = LabCyan, style = Stroke(2.dp.toPx()))
    }

    // 2. Energy transmission T_E(f) and energy reflection R_E(f).
    Text(
      text = "Energy Coefficients: T_E(f) (green) & R_E(f) (amber)",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(104.dp)
        .semantics { contentDescription = "Energy transmission and reflection versus frequency" }
        .testTag("layered_freq_energy_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      drawLine(LabBorderSubtle, Offset(pad, pad), Offset(pad + w, pad), 1.dp.toPx())
      drawLine(LabBorderSubtle, Offset(pad, pad + h), Offset(pad + w, pad + h), 1.dp.toPx())

      val tePath = Path()
      val rePath = Path()
      samples.forEachIndexed { idx, s ->
        val x = pad + xFrac(s.frequencyHz) * w
        val yT = pad + h - (s.energyTransmission.toFloat().coerceIn(0f, 1f)) * h
        val yR = pad + h - (s.energyReflection.toFloat().coerceIn(0f, 1f)) * h
        if (idx == 0) {
          tePath.moveTo(x, yT)
          rePath.moveTo(x, yR)
        } else {
          tePath.lineTo(x, yT)
          rePath.lineTo(x, yR)
        }
      }
      drawPath(tePath, color = LabEmerald, style = Stroke(2.dp.toPx()))
      drawPath(rePath, color = LabAmber, style = Stroke(2.dp.toPx()))
    }

    // 3. Phase response ∠T_p(f) in radians [-π, π].
    Text(
      text = "Transmission Phase ∠Tₚ(f) (rad, −π to +π)",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(92.dp)
        .semantics { contentDescription = "Transmission phase response versus frequency" }
        .testTag("layered_freq_phase_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      val midY = pad + h * 0.5f
      drawLine(LabBorderSubtle, Offset(pad, midY), Offset(pad + w, midY), 1.dp.toPx())

      var prevX = 0f
      var prevY = 0f
      var prevPhase = 0.0
      samples.forEachIndexed { idx, s ->
        val x = pad + xFrac(s.frequencyHz) * w
        val norm = (s.transmissionPhaseRad / PI).toFloat().coerceIn(-1f, 1f)
        val y = midY - norm * (h * 0.45f)
        // Avoid vertical wrap-around artifacts across ±π branch cuts.
        if (idx > 0 && abs(s.transmissionPhaseRad - prevPhase) < PI) {
          drawLine(LabCoral, Offset(prevX, prevY), Offset(x, y), 1.8.dp.toPx())
        }
        prevX = x
        prevY = y
        prevPhase = s.transmissionPhaseRad
      }
    }
  }
}

/**
 * Multi-trace frequency-response visualization for Stage 6U attenuated layered media sweeps.
 *
 * Distinctly plots:
 * 1. Pressure-amplitude magnitudes `|Tₚ(f)|` (cyan solid) and `|Rₚ(f)|` (amber dashed) — dimensionless.
 * 2. Energy accounting fractions `T_E(f)` (emerald), `R_E(f)` (amber), and `A_E(f)` (coral),
 *    with subtle stacked energy bands showing `T_E + R_E + A_E = 100%`.
 * 3. Per-layer attenuation coefficient `α_i(f)` (`Np/m`) for finite interior layers.
 * 4. Transmission phase `∠Tₚ(f)` (rad, `−π` to `+π`).
 *
 * Note: This displays steady-state frequency-domain analysis (`e^{+jωt}`), never implying that
 * absorption `A_E` propagates as a separate time-domain wave.
 */
@Composable
fun LayeredAttenuatedFrequencyResponseGraphs(
  sweep: AttenuatedAcousticFrequencySweepResult,
  inspectedIndex: Int,
  modifier: Modifier = Modifier,
) {
  val samples = sweep.samples
  if (samples.size < 2) return
  val safeIndex = inspectedIndex.coerceIn(samples.indices)
  val inspectedFreq = samples[safeIndex].frequencyHz
  val fMin = sweep.sweepParameters.minFrequencyHz
  val fMax = sweep.sweepParameters.maxFrequencyHz
  val isLog = sweep.sweepParameters.spacing == AcousticFrequencySpacing.LOGARITHMIC
  val logMin = if (isLog) ln(fMin) else 0.0
  val logSpan = if (isLog) (ln(fMax) - logMin).coerceAtLeast(1e-12) else 1.0
  val linSpan = (fMax - fMin).coerceAtLeast(1e-12)

  fun xFrac(f: Double): Float = if (isLog) {
    ((ln(f) - logMin) / logSpan).toFloat().coerceIn(0f, 1f)
  } else {
    ((f - fMin) / linSpan).toFloat().coerceIn(0f, 1f)
  }

  val markerXFrac = xFrac(inspectedFreq)
  val markerDash = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // 1. Pressure-amplitude coefficients |T_p(f)| and |R_p(f)|.
    val maxAmp = max(
      1.0,
      samples.maxOf { max(it.transmissionMagnitude, it.reflectionMagnitude) },
    )
    Text(
      text = String.format(Locale.US, "Pressure Amplitude: |Tₚ(f)| (cyan) & |Rₚ(f)| (amber dashed) — max %.3f", maxAmp),
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(104.dp)
        .semantics { contentDescription = "Pressure transmission and reflection magnitudes versus frequency" }
        .testTag("layered_freq_tp_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      val tpPath = Path()
      val rpPath = Path()
      samples.forEachIndexed { idx, s ->
        val x = pad + xFrac(s.frequencyHz) * w
        val yT = pad + h - ((s.transmissionMagnitude / maxAmp).toFloat().coerceIn(0f, 1f)) * h
        val yR = pad + h - ((s.reflectionMagnitude / maxAmp).toFloat().coerceIn(0f, 1f)) * h
        if (idx == 0) {
          tpPath.moveTo(x, yT)
          rpPath.moveTo(x, yR)
        } else {
          tpPath.lineTo(x, yT)
          rpPath.lineTo(x, yR)
        }
      }
      val mx = pad + markerXFrac * w
      drawLine(LabTextMuted.copy(alpha = 0.6f), Offset(mx, pad), Offset(mx, pad + h), 1.dp.toPx(), pathEffect = markerDash)
      drawPath(rpPath, color = LabAmber, style = Stroke(width = 1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f))))
      drawPath(tpPath, color = LabCyan, style = Stroke(width = 2.dp.toPx()))
    }

    // 2. Energy fractions T_E(f), R_E(f), and A_E(f) with stacked area breakdown + crisp traces.
    Text(
      text = "Energy Fractions (0–100%): T_E (green) • R_E (amber) • A_E absorbed (coral)",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(120.dp)
        .semantics { contentDescription = "Reflected, transmitted, and absorbed energy fractions versus frequency" }
        .testTag("layered_freq_energy_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      val bottomY = pad + h

      // Stacked energy bands: T_E (bottom), R_E (middle), A_E (top to 100%).
      val teFill = Path()
      val reFill = Path()
      val aeFill = Path()
      val teLine = Path()
      val reLine = Path()
      val aeLine = Path()

      samples.forEachIndexed { idx, s ->
        val x = pad + xFrac(s.frequencyHz) * w
        val tE = s.energyTransmission.toFloat().coerceIn(0f, 1f)
        val rE = s.energyReflection.toFloat().coerceIn(0f, 1f)
        val aE = s.energyAbsorption.toFloat().coerceIn(0f, 1f)
        val tTopY = bottomY - tE * h
        val rTopY = bottomY - (tE + rE).coerceIn(0f, 1f) * h

        val yT = bottomY - tE * h
        val yR = bottomY - rE * h
        val yA = bottomY - aE * h

        if (idx == 0) {
          teFill.moveTo(x, bottomY)
          teFill.lineTo(x, tTopY)
          reFill.moveTo(x, tTopY)
          aeFill.moveTo(x, pad)
          teLine.moveTo(x, yT)
          reLine.moveTo(x, yR)
          aeLine.moveTo(x, yA)
        } else {
          teFill.lineTo(x, tTopY)
          reFill.lineTo(x, tTopY)
          teLine.lineTo(x, yT)
          reLine.lineTo(x, yR)
          aeLine.lineTo(x, yA)
        }
        if (idx == samples.lastIndex) {
          teFill.lineTo(x, bottomY)
          teFill.close()
        }
      }
      // Close middle (R_E) and top (A_E) stacked areas along reverse x order.
      for (idx in samples.lastIndex downTo 0) {
        val s = samples[idx]
        val x = pad + xFrac(s.frequencyHz) * w
        val tE = s.energyTransmission.toFloat().coerceIn(0f, 1f)
        val rE = s.energyReflection.toFloat().coerceIn(0f, 1f)
        val rTopY = bottomY - (tE + rE).coerceIn(0f, 1f) * h
        reFill.lineTo(x, rTopY)
        aeFill.lineTo(x, rTopY)
      }
      reFill.close()
      aeFill.lineTo(pad, pad)
      aeFill.close()

      drawPath(teFill, color = LabEmerald.copy(alpha = 0.16f))
      drawPath(reFill, color = LabAmber.copy(alpha = 0.14f))
      drawPath(aeFill, color = LabCoral.copy(alpha = 0.18f))

      drawLine(LabBorderSubtle, Offset(pad, pad), Offset(pad + w, pad), 1.dp.toPx())
      drawLine(LabBorderSubtle, Offset(pad, bottomY), Offset(pad + w, bottomY), 1.dp.toPx())

      val mx = pad + markerXFrac * w
      drawLine(LabTextMuted.copy(alpha = 0.6f), Offset(mx, pad), Offset(mx, bottomY), 1.dp.toPx(), pathEffect = markerDash)

      drawPath(teLine, color = LabEmerald, style = Stroke(width = 2.dp.toPx()))
      drawPath(reLine, color = LabAmber, style = Stroke(width = 2.dp.toPx()))
      drawPath(aeLine, color = LabCoral, style = Stroke(width = 2.2.dp.toPx()))
    }
    Text(
      text = "Shaded background shows stacked share (T_E + R_E + A_E = 100%). Solid curves plot individual fractions directly.",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = LabTextMuted,
    )

    // 3. Per-layer attenuation coefficient α_i(f) (Np/m) for finite interior layers.
    val interiorIndices = if (sweep.parameters.layers.size > 2) {
      1 until sweep.parameters.layers.size - 1
    } else {
      IntRange.EMPTY
    }
    val maxAlpha = if (interiorIndices.isEmpty()) {
      0.0
    } else {
      samples.maxOf { sample ->
        interiorIndices.maxOf { idx -> sample.layerAttenuationsNpPerM.getOrElse(idx) { 0.0 } }
      }
    }
    val cdAlpha = stringResource(R.string.cd_layered_att_alpha_graph)
    Text(
      text = if (interiorIndices.isEmpty()) {
        "Attenuation α(f): 2-layer semi-infinite interface (no finite interior layer)"
      } else {
        String.format(Locale.US, "Interior Attenuation α(f) (Np/m, max %.3f)", maxAlpha)
      },
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(92.dp)
        .semantics { contentDescription = cdAlpha }
        .testTag("layered_freq_alpha_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      val bottomY = pad + h
      drawLine(LabBorderSubtle, Offset(pad, bottomY), Offset(pad + w, bottomY), 1.dp.toPx())
      val mx = pad + markerXFrac * w
      drawLine(LabTextMuted.copy(alpha = 0.6f), Offset(mx, pad), Offset(mx, bottomY), 1.dp.toPx(), pathEffect = markerDash)

      if (!interiorIndices.isEmpty() && maxAlpha > 0.0) {
        interiorIndices.forEach { layerIdx ->
          val path = Path()
          samples.forEachIndexed { sIdx, sample ->
            val x = pad + xFrac(sample.frequencyHz) * w
            val alpha = sample.layerAttenuationsNpPerM.getOrElse(layerIdx) { 0.0 }
            val y = bottomY - ((alpha / maxAlpha).toFloat().coerceIn(0f, 1f)) * h
            if (sIdx == 0) path.moveTo(x, y) else path.lineTo(x, y)
          }
          val color = LayerAccentColors[layerIdx % LayerAccentColors.size]
          drawPath(path, color = color, style = Stroke(width = 2.dp.toPx()))
        }
      }
    }

    // 4. Phase response ∠T_p(f) in radians [-π, π].
    Text(
      text = "Transmission Phase ∠Tₚ(f) (rad, −π to +π)",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(92.dp)
        .semantics { contentDescription = "Transmission phase response versus frequency" }
        .testTag("layered_freq_phase_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      val midY = pad + h * 0.5f
      drawLine(LabBorderSubtle, Offset(pad, midY), Offset(pad + w, midY), 1.dp.toPx())
      val mx = pad + markerXFrac * w
      drawLine(LabTextMuted.copy(alpha = 0.6f), Offset(mx, pad), Offset(mx, pad + h), 1.dp.toPx(), pathEffect = markerDash)

      var prevX = 0f
      var prevY = 0f
      var prevPhase = 0.0
      samples.forEachIndexed { idx, s ->
        val x = pad + xFrac(s.frequencyHz) * w
        val norm = (s.transmissionPhaseRad / PI).toFloat().coerceIn(-1f, 1f)
        val y = midY - norm * (h * 0.45f)
        if (idx > 0 && abs(s.transmissionPhaseRad - prevPhase) < PI) {
          drawLine(LabCoral, Offset(prevX, prevY), Offset(x, y), 1.8.dp.toPx())
        }
        prevX = x
        prevY = y
        prevPhase = s.transmissionPhaseRad
      }
    }
  }
}
