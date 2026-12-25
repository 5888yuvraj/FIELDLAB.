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
import androidx.compose.ui.graphics.Brush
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
import com.example.physics.waves.CoupledEnergy
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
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
import kotlin.math.abs
import kotlin.math.max

/**
 * Interactive 2D two-mass coupled oscillator Canvas driven strictly by [CoupledOscillatorController.engine].
 *
 * Topology: `Left wall — k₁ — m₁ — k_c — m₂ — k₂ — Right wall`.
 * Display scaling is kept strictly separate from SI physics calculations inside the engine.
 */
@Composable
fun CoupledOscillatorCard(
  controller: CoupledOscillatorController,
  amplitudeScaleM: Double,
  mass1Kg: Double,
  mass2Kg: Double,
  spring1NPerM: Double,
  spring2NPerM: Double,
  couplingNPerM: Double,
  modifier: Modifier = Modifier,
) {
  val spring1Path = remember { Path() }
  val couplingPath = remember { Path() }
  val spring2Path = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val contentDesc = stringResource(R.string.cd_coupled_oscillator_canvas)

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
          .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.coupled_section_visual),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CoupledLegendDot(LabCyan, "m₁")
          CoupledLegendDot(LabViolet, "k_c")
          CoupledLegendDot(LabCoral, "m₂")
          CoupledLegendDot(LabEmerald, "v")
        }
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
            .testTag("coupled_oscillator_canvas"),
        ) {
          @Suppress("UNUSED_EXPRESSION")
          controller.canvasTick.longValue

          val engine = controller.engine
          val x1 = engine.displacement1
          val x2 = engine.displacement2
          val v1 = engine.velocity1
          val v2 = engine.velocity2
          val kc = engine.parameters.couplingConstant
          val w = size.width
          val h = size.height
          val centerY = h * 0.50f
          val wallWidth = 14.dp.toPx()
          val massWidth = 42.dp.toPx()
          val massHeight = 56.dp.toPx()
          val halfMassW = massWidth * 0.5f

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

          val trackLeft = wallWidth
          val trackRight = w - wallWidth
          val trackSpan = max(120f, trackRight - trackLeft)

          // Equilibrium centers positioned symmetrically across track
          val eq1X = trackLeft + trackSpan * 0.30f
          val eq2X = trackLeft + trackSpan * 0.70f
          val halfGap = (eq2X - eq1X) * 0.5f
          val maxVisualTravel = max(
            12f,
            minOf(
              eq1X - trackLeft - halfMassW - 18.dp.toPx(),
              halfGap - halfMassW - 8.dp.toPx(),
            ),
          )
          val safeScale = max(0.2, amplitudeScaleM)
          val pxPerMeter = maxVisualTravel / safeScale.toFloat()

          val cX1 = if (x1.isFinite()) x1.coerceIn(-safeScale, safeScale).toFloat() else 0f
          val cX2 = if (x2.isFinite()) x2.coerceIn(-safeScale, safeScale).toFloat() else 0f
          val m1CenterX = eq1X + cX1 * pxPerMeter
          val m2CenterX = eq2X + cX2 * pxPerMeter
          val m1LeftX = m1CenterX - halfMassW
          val m1RightX = m1CenterX + halfMassW
          val m2LeftX = m2CenterX - halfMassW
          val m2RightX = m2CenterX + halfMassW
          val massTopY = centerY - massHeight * 0.5f

          // Guide rail
          drawLine(
            color = LabBorderSubtle.copy(alpha = 0.7f),
            start = Offset(trackLeft, centerY),
            end = Offset(trackRight, centerY),
            strokeWidth = 1.4.dp.toPx(),
          )

          // Left & right fixed machined support walls
          drawSupportWall(0f, wallWidth, h, isLeft = true)
          drawSupportWall(trackRight, wallWidth, h, isLeft = false)

          // Dashed equilibrium markers for both masses
          drawLine(
            color = LabCyan.copy(alpha = 0.45f),
            start = Offset(eq1X, h * 0.16f),
            end = Offset(eq1X, h * 0.84f),
            strokeWidth = 1.2.dp.toPx(),
            pathEffect = dashEffect,
          )
          drawLine(
            color = LabCoral.copy(alpha = 0.45f),
            start = Offset(eq2X, h * 0.16f),
            end = Offset(eq2X, h * 0.84f),
            strokeWidth = 1.2.dp.toPx(),
            pathEffect = dashEffect,
          )

          // Outer spring k1 (left wall -> m1)
          drawCoilSpring(
            path = spring1Path,
            startX = trackLeft,
            endX = m1LeftX,
            y = centerY,
            coilCount = 7,
            coilRadius = 9.dp.toPx(),
            color = LabCyan.copy(alpha = 0.85f),
            strokePx = 2.1.dp.toPx(),
          )
          // Coupling spring kc (m1 -> m2); muted dashed line when kc = 0 (uncoupled limit)
          if (kc > 0.0) {
            drawCoilSpring(
              path = couplingPath,
              startX = m1RightX,
              endX = m2LeftX,
              y = centerY,
              coilCount = 8,
              coilRadius = 9.5.dp.toPx(),
              color = LabViolet,
              strokePx = 2.3.dp.toPx(),
            )
          } else {
            drawLine(
              color = LabTextMuted.copy(alpha = 0.4f),
              start = Offset(m1RightX, centerY),
              end = Offset(m2LeftX, centerY),
              strokeWidth = 1.4.dp.toPx(),
              pathEffect = dashEffect,
            )
          }
          // Outer spring k2 (m2 -> right wall)
          drawCoilSpring(
            path = spring2Path,
            startX = m2RightX,
            endX = trackRight,
            y = centerY,
            coilCount = 7,
            coilRadius = 9.dp.toPx(),
            color = LabCoral.copy(alpha = 0.85f),
            strokePx = 2.1.dp.toPx(),
          )

          // Wall anchor pins
          drawCircle(color = LabTextPrimary, radius = 2.8.dp.toPx(), center = Offset(trackLeft, centerY))
          drawCircle(color = LabTextPrimary, radius = 2.8.dp.toPx(), center = Offset(trackRight, centerY))

          // Displacement arrows below each mass from its own equilibrium position
          val dispY = massTopY + massHeight + 11.dp.toPx()
          if (abs(m1CenterX - eq1X) > 3f) {
            drawCoupledArrowHorizontal(eq1X, m1CenterX, dispY, LabCyan, 2.dp.toPx(), 5.5.dp.toPx())
          } else {
            drawCircle(LabCyan, radius = 2.5.dp.toPx(), center = Offset(eq1X, dispY))
          }
          if (abs(m2CenterX - eq2X) > 3f) {
            drawCoupledArrowHorizontal(eq2X, m2CenterX, dispY, LabCoral, 2.dp.toPx(), 5.5.dp.toPx())
          } else {
            drawCircle(LabCoral, radius = 2.5.dp.toPx(), center = Offset(eq2X, dispY))
          }

          // Moving mass 1 block (cyan)
          drawMassBlock(m1LeftX, massTopY, massWidth, massHeight, LabCyan)
          // Moving mass 2 block (coral)
          drawMassBlock(m2LeftX, massTopY, massWidth, massHeight, LabCoral)

          // Velocity arrows above each mass block (emerald)
          val vRef = max(0.5, safeScale * max(1.0, engine.maxAngularFrequency))
          val vY = massTopY - 12.dp.toPx()
          drawVelocityIndicator(m1CenterX, vY, v1, vRef, trackLeft + 4f, trackRight - 4f)
          drawVelocityIndicator(m2CenterX, vY, v2, vRef, trackLeft + 4f, trackRight - 4f)
        }

        // Top spring labels strip
        Row(
          modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 5.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = String.format(Locale.US, "k₁ %.0f", spring1NPerM),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabCyan,
          )
          Text(
            text = if (couplingNPerM > 0.0) String.format(Locale.US, "k_c %.1f N/m", couplingNPerM) else "k_c 0 (uncoupled)",
            style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
            color = if (couplingNPerM > 0.0) LabViolet else LabTextMuted,
          )
          Text(
            text = String.format(Locale.US, "k₂ %.0f", spring2NPerM),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabCoral,
          )
        }

        // Bottom mass & visual-scale readout strip
        Row(
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = String.format(Locale.US, "m₁ %.1f kg", mass1Kg),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabCyan,
          )
          Text(
            text = String.format(Locale.US, "Visual scale ±%.2f m", amplitudeScaleM),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
          Text(
            text = String.format(Locale.US, "m₂ %.1f kg", mass2Kg),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabCoral,
          )
        }
      }
    }
  }
}

/**
 * Dual-trace oscilloscope plotting synchronized actual numerical displacements `(t, x₁)` and `(t, x₂)`
 * from [CoupledOscillatorController.sampleBuffer].
 */
@Composable
fun CoupledDisplacementTimeGraphCard(
  controller: CoupledOscillatorController,
  amplitudeScaleM: Double,
  modifier: Modifier = Modifier,
) {
  val path1 = remember { Path() }
  val path2 = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }
  val contentDesc = stringResource(R.string.cd_coupled_displacement_graph)
  val windowSeconds = CoupledOscillatorController.GRAPH_WINDOW_SECONDS
  val safeScale = max(0.2, amplitudeScaleM)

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
          .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.coupled_section_graph),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "%.0f s rolling", windowSeconds),
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabTextMuted,
        )
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(start = 6.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier
            .height(144.dp)
            .padding(end = 4.dp),
          verticalArrangement = Arrangement.SpaceBetween,
          horizontalAlignment = Alignment.End,
        ) {
          Text(String.format(Locale.US, "+%.2f", safeScale), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
          Text("0.00", style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextSecondary)
          Text(String.format(Locale.US, "−%.2f", safeScale), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
        }

        Canvas(
          modifier = Modifier
            .weight(1f)
            .height(144.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("coupled_displacement_graph"),
        ) {
          @Suppress("UNUSED_EXPRESSION")
          controller.canvasTick.longValue

          val buf = controller.sampleBuffer
          val w = size.width
          val h = size.height
          val zeroY = h * 0.5f
          val halfPlotH = h * 0.44f

          for (i in 0..5) {
            val gx = w * (i / 5f)
            drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
          }
          drawLine(GridMajorColor, Offset(0f, zeroY - halfPlotH), Offset(w, zeroY - halfPlotH), strokeWidth = 1f)
          drawLine(GridMajorColor, Offset(0f, zeroY + halfPlotH), Offset(w, zeroY + halfPlotH), strokeWidth = 1f)

          drawLine(
            color = LabTextSecondary.copy(alpha = 0.7f),
            start = Offset(0f, zeroY),
            end = Offset(w, zeroY),
            strokeWidth = 1.3.dp.toPx(),
            pathEffect = dashEffect,
          )

          if (buf.size > 0) {
            val latestT = buf.latestTime
            val tStart = if (latestT > windowSeconds) latestT - windowSeconds else 0.0
            val tSpan = windowSeconds

            path1.reset()
            path2.reset()
            var started = false
            var lastX = 0f
            var lastY1 = zeroY
            var lastY2 = zeroY

            for (i in 0 until buf.size) {
              val t = buf.timeAt(i)
              if (t < tStart - 1e-6) continue
              val px = (((t - tStart) / tSpan).coerceIn(0.0, 1.0) * w).toFloat()
              val py1 = zeroY - (buf.x1At(i) / safeScale).coerceIn(-1.05, 1.05).toFloat() * halfPlotH
              val py2 = zeroY - (buf.x2At(i) / safeScale).coerceIn(-1.05, 1.05).toFloat() * halfPlotH
              if (!started) {
                path1.moveTo(px, py1)
                path2.moveTo(px, py2)
                started = true
              } else {
                path1.lineTo(px, py1)
                path2.lineTo(px, py2)
              }
              lastX = px
              lastY1 = py1
              lastY2 = py2
            }

            if (started) {
              drawPath(path1, LabCyan, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
              drawPath(path2, LabCoral, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
              drawCircle(LabCyan, radius = 3.2.dp.toPx(), center = Offset(lastX, lastY1))
              drawCircle(LabCoral, radius = 3.2.dp.toPx(), center = Offset(lastX, lastY2))
            }
          }
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(start = 44.dp, end = 12.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          CoupledLegendDot(LabCyan, "m₁: x₁(t) (m)")
          CoupledLegendDot(LabCoral, "m₂: x₂(t) (m)")
        }
        Text("t (s)", style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
      }
    }
  }
}

/**
 * Compact energy-exchange bar showing instantaneous kinetic, outer-spring potential, and
 * coupling-spring potential contributions relative to total mechanical energy.
 */
@Composable
fun CoupledEnergyExchangeCard(
  energy: CoupledEnergy,
  initialTotalEnergy: Double,
  modifier: Modifier = Modifier,
) {
  val total = energy.totalEnergy
  val ke = energy.kineticEnergy
  val peOuter = energy.potentialEnergy1 + energy.potentialEnergy2
  val peCoupling = energy.couplingPotentialEnergy
  val denom = if (total.isFinite() && total > 1e-12) total else 1.0
  val keFrac = if (ke.isFinite()) (ke / denom).toFloat().coerceIn(0f, 1f) else 0f
  val outerFrac = if (peOuter.isFinite()) (peOuter / denom).toFloat().coerceIn(0f, 1f) else 0f
  val coupFrac = if (peCoupling.isFinite()) (peCoupling / denom).toFloat().coerceIn(0f, 1f) else 0f

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("coupled_energy_exchange_card"),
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
          text = stringResource(R.string.coupled_section_energy_exchange),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = if (total.isFinite() && initialTotalEnergy.isFinite()) {
            String.format(Locale.US, "E=%.3f / E₀=%.3f J", total, initialTotalEnergy)
          } else {
            "E —"
          },
          style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
      }

      // Stacked energy distribution bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .height(10.dp)
          .clip(RoundedCornerShape(5.dp))
          .background(LabSurfaceContainer),
      ) {
        if (keFrac > 0.002f) {
          Box(modifier = Modifier.weight(keFrac).height(10.dp).background(LabEmerald))
        }
        if (outerFrac > 0.002f) {
          Box(modifier = Modifier.weight(outerFrac).height(10.dp).background(LabCyan))
        }
        if (coupFrac > 0.002f) {
          Box(modifier = Modifier.weight(coupFrac).height(10.dp).background(LabViolet))
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        CoupledLegendDot(LabEmerald, String.format(Locale.US, "KE %.2f J", if (ke.isFinite()) ke else 0.0))
        CoupledLegendDot(LabCyan, String.format(Locale.US, "Outer %.2f J", if (peOuter.isFinite()) peOuter else 0.0))
        CoupledLegendDot(LabViolet, String.format(Locale.US, "Coup %.2f J", if (peCoupling.isFinite()) peCoupling else 0.0))
      }

      Text(
        text = stringResource(R.string.coupled_energy_note),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
        color = LabTextSecondary,
      )
    }
  }
}

@Composable
private fun CoupledLegendDot(color: Color, label: String) {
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

private fun DrawScope.drawSupportWall(xStart: Float, width: Float, h: Float, isLeft: Boolean) {
  drawRect(
    color = LabSurfaceContainer,
    topLeft = Offset(xStart, h * 0.16f),
    size = Size(width, h * 0.68f),
  )
  var hy = h * 0.18f
  while (hy < h * 0.84f) {
    drawLine(
      color = LabBorderSubtle,
      start = Offset(xStart + 2.dp.toPx(), hy),
      end = Offset(xStart + width - 2.dp.toPx(), hy - 10.dp.toPx()),
      strokeWidth = 1.4.dp.toPx(),
    )
    hy += 11.dp.toPx()
  }
  val faceX = if (isLeft) xStart + width else xStart
  drawLine(LabTextSecondary, Offset(faceX, h * 0.16f), Offset(faceX, h * 0.84f), strokeWidth = 2.4.dp.toPx())
}

private fun DrawScope.drawCoilSpring(
  path: Path,
  startX: Float,
  endX: Float,
  y: Float,
  coilCount: Int,
  coilRadius: Float,
  color: Color,
  strokePx: Float,
) {
  val span = endX - startX
  val leadIn = 8.dp.toPx().coerceAtMost(abs(span) * 0.18f)
  val coilStart = startX + leadIn
  val coilEnd = endX - leadIn
  path.reset()
  path.moveTo(startX, y)
  path.lineTo(coilStart, y)
  if (coilEnd > coilStart + 1f) {
    val halfCoils = coilCount * 2
    val dx = (coilEnd - coilStart) / halfCoils
    for (i in 1 until halfCoils) {
      val px = coilStart + i * dx
      val py = y + if (i % 2 == 1) -coilRadius else coilRadius
      path.lineTo(px, py)
    }
  }
  path.lineTo(coilEnd, y)
  path.lineTo(endX, y)
  drawPath(path = path, color = color, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawMassBlock(leftX: Float, topY: Float, w: Float, h: Float, accent: Color) {
  val cx = leftX + w * 0.5f
  val cy = topY + h * 0.5f
  drawRoundRect(
    brush = Brush.verticalGradient(listOf(LabSurfaceContainer, LabSurfaceElevated), startY = topY, endY = topY + h),
    topLeft = Offset(leftX, topY),
    size = Size(w, h),
    cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx()),
  )
  drawRoundRect(
    color = accent,
    topLeft = Offset(leftX, topY),
    size = Size(w, h),
    cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx()),
    style = Stroke(width = 2.dp.toPx()),
  )
  drawLine(accent.copy(alpha = 0.55f), Offset(cx - 5.dp.toPx(), cy), Offset(cx + 5.dp.toPx(), cy), strokeWidth = 1.3.dp.toPx())
  drawLine(accent.copy(alpha = 0.55f), Offset(cx, cy - 5.dp.toPx()), Offset(cx, cy + 5.dp.toPx()), strokeWidth = 1.3.dp.toPx())
}

private fun DrawScope.drawVelocityIndicator(
  centerX: Float,
  y: Float,
  velocity: Double,
  vRef: Double,
  minX: Float,
  maxX: Float,
) {
  if (!velocity.isFinite() || abs(velocity) <= 1e-3) {
    drawCircle(LabEmerald.copy(alpha = 0.55f), radius = 2.5.dp.toPx(), center = Offset(centerX, y))
    return
  }
  val norm = (velocity / vRef).coerceIn(-1.0, 1.0).toFloat()
  if (abs(norm) <= 0.03f) {
    drawCircle(LabEmerald.copy(alpha = 0.55f), radius = 2.5.dp.toPx(), center = Offset(centerX, y))
    return
  }
  val len = max(12.dp.toPx(), abs(norm) * 34.dp.toPx()) * if (velocity > 0.0) 1f else -1f
  drawCoupledArrowHorizontal(centerX, (centerX + len).coerceIn(minX, maxX), y, LabEmerald, 2.2.dp.toPx(), 6.dp.toPx())
}

private fun DrawScope.drawCoupledArrowHorizontal(
  startX: Float,
  endX: Float,
  y: Float,
  color: Color,
  strokePx: Float,
  headPx: Float,
) {
  drawLine(color, Offset(startX, y), Offset(endX, y), strokeWidth = strokePx, cap = StrokeCap.Round)
  val dir = if (endX >= startX) 1f else -1f
  drawLine(color, Offset(endX, y), Offset(endX - dir * headPx, y - headPx * 0.55f), strokeWidth = strokePx, cap = StrokeCap.Round)
  drawLine(color, Offset(endX, y), Offset(endX - dir * headPx, y + headPx * 0.55f), strokeWidth = strokePx, cap = StrokeCap.Round)
}
