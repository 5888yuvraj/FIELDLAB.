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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.RefractionRegime
import com.example.ui.theme.GridMajorColor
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
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

private const val WORLD_HALF_WIDTH_M = 8.0
private const val WORLD_HALF_HEIGHT_M = 4.2

/**
 * Interactive 2D refraction canvas showing phase-continuous wavefront crests crossing a stationary
 * planar boundary, labelled normal, incident/reflected/refracted rays, angle arcs, critical-angle
 * grazing ray, and TIR evanescent decay band.
 */
@Composable
fun WaveRefractionCanvasCard(
  controller: WaveRefractionController,
  uiState: WaveRefractionUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w31_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
  val fineDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }

  val labelPaintCyan = remember {
    android.graphics.Paint().apply {
      isAntiAlias = true
      textSize = 28f
      color = android.graphics.Color.rgb(56, 217, 255)
      typeface = android.graphics.Typeface.MONOSPACE
    }
  }
  val labelPaintEmerald = remember {
    android.graphics.Paint().apply {
      isAntiAlias = true
      textSize = 28f
      color = android.graphics.Color.rgb(52, 211, 153)
      typeface = android.graphics.Typeface.MONOSPACE
    }
  }
  val labelPaintCoral = remember {
    android.graphics.Paint().apply {
      isAntiAlias = true
      textSize = 25f
      color = android.graphics.Color.rgb(251, 113, 133)
      typeface = android.graphics.Typeface.MONOSPACE
    }
  }
  val labelPaintMuted = remember {
    android.graphics.Paint().apply {
      isAntiAlias = true
      textSize = 24f
      color = android.graphics.Color.rgb(180, 198, 218)
      typeface = android.graphics.Typeface.MONOSPACE
    }
  }

  val regimeColor = when (uiState.regime) {
    RefractionRegime.REFRACTED -> LabEmerald
    RefractionRegime.CRITICAL -> LabAmberSoft
    RefractionRegime.TOTAL_INTERNAL_REFLECTION -> LabCoral
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w31_canvas_card"),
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
          text = uiState.bendingDirection.label,
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.weight(1f),
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = LabSurfaceElevated,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          Text(
            text = uiState.regime.label,
            style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
            color = regimeColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(256.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w31_refraction_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        @Suppress("UNUSED_EXPRESSION")
        tick

        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val pxPerMX = w / (2f * WORLD_HALF_WIDTH_M.toFloat())
        val pxPerMY = h / (2f * WORLD_HALF_HEIGHT_M.toFloat())
        val pxPerM = minOf(pxPerMX, pxPerMY)

        val p = controller.engine.parameters
        val t = controller.engine.timeSeconds

        // Subtle background tint proportional to slowness (slower medium appears slightly denser)
        val slow1 = ((4.5 - p.speed1MPerS) / 3.7).toFloat().coerceIn(0f, 1f)
        val slow2 = ((4.5 - p.speed2MPerS) / 3.7).toFloat().coerceIn(0f, 1f)
        drawRect(
          color = LabCyan.copy(alpha = 0.04f + 0.11f * slow1),
          topLeft = Offset.Zero,
          size = Size(w, cy),
        )
        drawRect(
          color = LabViolet.copy(alpha = 0.05f + 0.14f * slow2),
          topLeft = Offset(0f, cy),
          size = Size(w, h - cy),
        )

        // Medium 1 wavefronts (y < 0)
        clipRect(left = 0f, top = 0f, right = w, bottom = cy) {
          drawPlaneWavefronts(
            cx = cx,
            cy = cy,
            pxPerM = pxPerM,
            halfWidthM = w / (2f * pxPerM),
            halfHeightM = cy / pxPerM,
            yMinM = -(cy / pxPerM),
            yMaxM = 0f,
            angleRad = p.incidentAngleRad,
            wavelengthM = p.wavelength1M,
            omegaT = p.angularFrequencyRadPerS * t,
            color = LabCyan.copy(alpha = if (p.regime == RefractionRegime.TOTAL_INTERNAL_REFLECTION) 0.55f else 0.42f),
            strokeWidth = 2.0f,
          )
          // Specular reflected wavefronts rendered prominently during TIR
          if (p.regime == RefractionRegime.TOTAL_INTERNAL_REFLECTION) {
            drawPlaneWavefronts(
              cx = cx,
              cy = cy,
              pxPerM = pxPerM,
              halfWidthM = w / (2f * pxPerM),
              halfHeightM = cy / pxPerM,
              yMinM = -(cy / pxPerM),
              yMaxM = 0f,
              angleRad = PI - p.incidentAngleRad,
              wavelengthM = p.wavelength1M,
              omegaT = p.angularFrequencyRadPerS * t,
              color = LabCoral.copy(alpha = 0.52f),
              strokeWidth = 2.0f,
            )
          }
        }

        // Medium 2 wavefronts (y > 0) or evanescent decay band during TIR
        clipRect(left = 0f, top = cy, right = w, bottom = h) {
          val theta2Rad = p.refractedAngleRad
          if (theta2Rad != null) {
            drawPlaneWavefronts(
              cx = cx,
              cy = cy,
              pxPerM = pxPerM,
              halfWidthM = w / (2f * pxPerM),
              halfHeightM = (h - cy) / pxPerM,
              yMinM = 0f,
              yMaxM = (h - cy) / pxPerM,
              angleRad = theta2Rad,
              wavelengthM = p.wavelength2M,
              omegaT = p.angularFrequencyRadPerS * t,
              color = (if (p.regime == RefractionRegime.CRITICAL) LabAmberSoft else LabEmerald).copy(alpha = 0.52f),
              strokeWidth = 2.2f,
            )
          } else {
            // Evanescent localized field decaying exponentially away from the boundary
            val kappa = (p.evanescentDecayConstantPerM ?: 1.0).coerceAtLeast(0.4)
            val decayPx = (1.5 / kappa * pxPerM).toFloat().coerceIn(22f, h - cy - 12f)
            drawRect(
              brush = Brush.verticalGradient(
                colors = listOf(LabCoral.copy(alpha = 0.34f), Color.Transparent),
                startY = cy,
                endY = cy + decayPx,
              ),
              topLeft = Offset(0f, cy),
              size = Size(w, decayPx),
            )
            // Subtle traveling ripples confined to the boundary skin depth
            val kx = p.tangentialWaveNumber
            val omegaT = p.angularFrequencyRadPerS * t
            val cols = 48
            val dxPx = w / cols
            for (c in 0 until cols) {
              val xM = ((c + 0.5f) * dxPx - cx) / pxPerM
              val wave = cos(kx * xM - omegaT).toFloat()
              if (wave > 0.25f) {
                val depthPx = (wave * 0.45f * decayPx * exp(-0.25f)).coerceAtLeast(4f)
                drawLine(
                  color = LabCoral.copy(alpha = 0.45f * wave),
                  start = Offset((c + 0.5f) * dxPx, cy),
                  end = Offset((c + 0.5f) * dxPx, cy + depthPx),
                  strokeWidth = 2.5f,
                )
              }
            }
          }
        }

        // Boundary line & vertical dashed normal
        drawLine(
          color = LabTextPrimary.copy(alpha = 0.85f),
          start = Offset(0f, cy),
          end = Offset(w, cy),
          strokeWidth = 2.4f,
        )
        drawLine(
          color = GridMajorColor.copy(alpha = 0.95f),
          start = Offset(cx, 10f),
          end = Offset(cx, h - 10f),
          strokeWidth = 1.6f,
          pathEffect = dash,
        )

        val rayLen = minOf(w * 0.44f, cy - 14f)
        val incDirX = sin(p.incidentAngleRad).toFloat()
        val incDirY = cos(p.incidentAngleRad).toFloat()
        val incStart = Offset(cx - incDirX * rayLen, cy - incDirY * rayLen)

        // Incident ray + arrow
        drawLine(LabCyan, incStart, Offset(cx, cy), strokeWidth = 3.2f, cap = StrokeCap.Round)
        drawArrowHead(
          tip = Offset(cx - incDirX * rayLen * 0.35f, cy - incDirY * rayLen * 0.35f),
          dirX = incDirX,
          dirY = incDirY,
          color = LabCyan,
        )

        // Incident angle arc from negative normal (-y)
        val arcR = 34.dp.toPx()
        if (p.incidentAngleDeg > 1.0) {
          drawArc(
            color = LabCyan.copy(alpha = 0.9f),
            startAngle = -90f - p.incidentAngleDeg.toFloat(),
            sweepAngle = p.incidentAngleDeg.toFloat(),
            useCenter = false,
            topLeft = Offset(cx - arcR, cy - arcR),
            size = Size(arcR * 2f, arcR * 2f),
            style = Stroke(width = 1.8f),
          )
        }

        // Reflected ray (solid coral during TIR, subtle dashed otherwise to distinguish reflection)
        val refEnd = Offset(cx + incDirX * rayLen, cy - incDirY * rayLen)
        val isTir = p.regime == RefractionRegime.TOTAL_INTERNAL_REFLECTION
        drawLine(
          color = if (isTir) LabCoral else LabCoral.copy(alpha = 0.55f),
          start = Offset(cx, cy),
          end = refEnd,
          strokeWidth = if (isTir) 3.2f else 1.8f,
          pathEffect = if (isTir) null else fineDash,
          cap = StrokeCap.Round,
        )
        drawArrowHead(
          tip = Offset(cx + incDirX * rayLen * 0.65f, cy - incDirY * rayLen * 0.65f),
          dirX = incDirX,
          dirY = -incDirY,
          color = if (isTir) LabCoral else LabCoral.copy(alpha = 0.65f),
        )

        // Refracted ray + angle arc from positive normal (+y)
        val theta2Rad = p.refractedAngleRad
        if (theta2Rad != null) {
          val refColor = if (p.regime == RefractionRegime.CRITICAL) LabAmberSoft else LabEmerald
          val r2X = sin(theta2Rad).toFloat()
          val r2Y = cos(theta2Rad).toFloat()
          val transLen = if (p.regime == RefractionRegime.CRITICAL) w * 0.44f else rayLen
          val transEnd = Offset(cx + r2X * transLen, cy + r2Y * transLen)
          drawLine(refColor, Offset(cx, cy), transEnd, strokeWidth = 3.2f, cap = StrokeCap.Round)
          drawArrowHead(
            tip = Offset(cx + r2X * transLen * 0.65f, cy + r2Y * transLen * 0.65f),
            dirX = r2X,
            dirY = r2Y,
            color = refColor,
          )
          val theta2Deg = (theta2Rad * 180.0 / PI).toFloat()
          if (theta2Deg > 1.0f) {
            drawArc(
              color = refColor.copy(alpha = 0.9f),
              startAngle = 90f - theta2Deg,
              sweepAngle = theta2Deg,
              useCenter = false,
              topLeft = Offset(cx - arcR, cy - arcR),
              size = Size(arcR * 2f, arcR * 2f),
              style = Stroke(width = 1.8f),
            )
          }
        }

        // Hit point marker
        drawCircle(color = LabTextPrimary, radius = 4.dp.toPx(), center = Offset(cx, cy))

        // Crisp text labels drawn on native canvas
        drawContext.canvas.nativeCanvas.apply {
          drawText(
            String.format(Locale.US, "Medium 1 · v₁=%.2f m/s · λ₁=%.2f m", p.speed1MPerS, p.wavelength1M),
            16f,
            30f,
            labelPaintMuted,
          )
          drawText(
            String.format(Locale.US, "Medium 2 · v₂=%.2f m/s · λ₂=%.2f m", p.speed2MPerS, p.wavelength2M),
            16f,
            h - 16f,
            labelPaintMuted,
          )
          drawText("Normal", cx + 8f, 54f, labelPaintMuted)
          drawText(
            String.format(Locale.US, "θ₁=%.1f°", p.incidentAngleDeg),
            (cx - 108f).coerceAtLeast(12f),
            cy - 44f,
            labelPaintCyan,
          )
          if (p.incidentAngleDeg > 2.0) {
            drawText(
              String.format(Locale.US, "θr=%.1f°", p.reflectedAngleDeg),
              (cx + 18f).coerceAtMost(w - 110f),
              cy - 44f,
              labelPaintCoral,
            )
          }
          if (theta2Rad != null) {
            val deg = theta2Rad * 180.0 / PI
            drawText(
              String.format(Locale.US, "θ₂=%.1f°", deg),
              (cx + 18f).coerceAtMost(w - 115f),
              cy + 62f,
              labelPaintEmerald,
            )
          } else {
            drawText(
              "No transmitted ray (TIR) · Evanescent field decays",
              16f,
              cy + 58f,
              labelPaintCoral,
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        W31LegendDot(LabCyan, "Incident")
        W31LegendDot(if (uiState.regime == RefractionRegime.CRITICAL) LabAmberSoft else LabEmerald, "Refracted")
        W31LegendDot(LabCoral, if (uiState.regime == RefractionRegime.TOTAL_INTERNAL_REFLECTION) "TIR Reflected" else "Reflected (ref.)")
      }
    }
  }
}

/**
 * Compact educational strip reinforcing Snell's invariant, constant frequency, and wavelength ratio.
 */
@Composable
fun WaveRefractionInvariantCard(
  uiState: WaveRefractionUiState,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w31_invariant_card"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = "sin(θ₁)/v₁ = sin(θ₂)/v₂",
          style = MonoReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
          color = LabCyan,
        )
        val rhs = uiState.snellInvariantMedium2?.let {
          String.format(Locale.US, "%.3f s/m", it)
        } ?: "sin θ₂ > 1 (TIR)"
        Text(
          text = String.format(Locale.US, "M1: %.3f s/m  ·  M2: %s", uiState.snellInvariantMedium1, rhs),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
      }
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = LabSurfaceContainer,
        border = BorderStroke(1.dp, LabBorderSubtle),
      ) {
        Text(
          text = String.format(Locale.US, "f₁ = f₂ = %.2f Hz", uiState.frequencyHz),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabEmerald,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
  }
}

private fun DrawScope.drawPlaneWavefronts(
  cx: Float,
  cy: Float,
  pxPerM: Float,
  halfWidthM: Float,
  halfHeightM: Float,
  yMinM: Float,
  yMaxM: Float,
  angleRad: Double,
  wavelengthM: Double,
  omegaT: Double,
  color: Color,
  strokeWidth: Float,
) {
  val kx = sin(angleRad)
  val ky = cos(angleRad)
  // Tangent vector perpendicular to propagation direction
  val tx = -ky
  val ty = kx
  val diagM = hypot(halfWidthM.toDouble(), halfHeightM.toDouble()) * 2.2
  val sShift = (omegaT / (2.0 * PI)) * wavelengthM
  val firstIndex = ((sShift - diagM) / wavelengthM).toInt() - 1
  val lastIndex = ((sShift + diagM) / wavelengthM).toInt() + 1

  for (n in firstIndex..lastIndex) {
    val s = n * wavelengthM + (sShift % wavelengthM)
    val x0 = kx * s
    val y0 = ky * s
    val p1x = cx + ((x0 - tx * diagM) * pxPerM).toFloat()
    val p1y = cy + ((y0 - ty * diagM) * pxPerM).toFloat()
    val p2x = cx + ((x0 + tx * diagM) * pxPerM).toFloat()
    val p2y = cy + ((y0 + ty * diagM) * pxPerM).toFloat()
    // Quick vertical cull against half-plane
    if ((p1y < cy + yMinM * pxPerM - 20f && p2y < cy + yMinM * pxPerM - 20f) ||
      (p1y > cy + yMaxM * pxPerM + 20f && p2y > cy + yMaxM * pxPerM + 20f)
    ) {
      continue
    }
    drawLine(
      color = color,
      start = Offset(p1x, p1y),
      end = Offset(p2x, p2y),
      strokeWidth = strokeWidth,
      cap = StrokeCap.Round,
    )
  }
}

private fun DrawScope.drawArrowHead(
  tip: Offset,
  dirX: Float,
  dirY: Float,
  color: Color,
  length: Float = 12f,
  halfWidth: Float = 6f,
) {
  val norm = hypot(dirX, dirY).coerceAtLeast(1e-4f)
  val ux = dirX / norm
  val uy = dirY / norm
  val px = -uy
  val py = ux
  val path = Path().apply {
    moveTo(tip.x, tip.y)
    lineTo(tip.x - ux * length + px * halfWidth, tip.y - uy * length + py * halfWidth)
    lineTo(tip.x - ux * length - px * halfWidth, tip.y - uy * length - py * halfWidth)
    close()
  }
  drawPath(path, color = color)
}

@Composable
private fun W31LegendDot(color: Color, label: String) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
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
      fontSize = 10.sp,
    )
  }
}
