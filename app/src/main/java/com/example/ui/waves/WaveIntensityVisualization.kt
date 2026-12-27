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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.WaveIntensityTransportMode
import com.example.physics.waves.WaveSpreadingModel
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
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * Interactive wave-source and geometric spreading environment showing Plane (`A` const),
 * Cylindrical (`A = 2πrL`), or Spherical (`A = 4πr²`) wavefront propagation, observation
 * markers `r₁` and `r₂`, optional attenuation fading, and standing-wave contrast.
 */
@Composable
fun WaveIntensitySourceCanvasCard(
  controller: WaveIntensityController,
  uiState: WaveIntensityUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w26_source_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  val titleRes = when (uiState.spreadingModel) {
    WaveSpreadingModel.PLANE -> R.string.w26_source_title_plane
    WaveSpreadingModel.CYLINDRICAL -> R.string.w26_source_title_cylindrical
    WaveSpreadingModel.SPHERICAL -> R.string.w26_source_title_spherical
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w26_source_card"),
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
          text = stringResource(titleRes),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = LabSurfaceElevated,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          val badge = if (uiState.transportMode == WaveIntensityTransportMode.STANDING) {
            "Standing · I_net = 0"
          } else {
            when (uiState.spreadingModel) {
              WaveSpreadingModel.PLANE -> "I ∝ r⁰"
              WaveSpreadingModel.CYLINDRICAL -> "I ∝ 1/r"
              WaveSpreadingModel.SPHERICAL -> "I ∝ 1/r²"
            }
          }
          Text(
            text = badge,
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = if (uiState.transportMode == WaveIntensityTransportMode.STANDING) LabViolet else LabAmberSoft,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W26LegendDot(LabAmberSoft, "Source P")
        W26LegendDot(LabCyan, String.format(Locale.US, "r₁ = %.1f m", uiState.distance1M))
        W26LegendDot(LabEmerald, String.format(Locale.US, "r₂ = %.1f m", uiState.distance2M))
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(210.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w26_source_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val phase = controller.wavefrontPhase
        val alphaI = uiState.intensityAttenuationPerM
        val isStanding = uiState.transportMode == WaveIntensityTransportMode.STANDING
        val maxR = WaveIntensityControlRanges.PLOT_MAX_R_M
        val r1Frac = (uiState.distance1M / maxR).toFloat().coerceIn(0.04f, 0.98f)
        val r2Frac = (uiState.distance2M / maxR).toFloat().coerceIn(0.04f, 0.98f)

        // Subtle radial/horizontal grid
        drawLine(GridMinorColor, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), 1f)

        when (uiState.spreadingModel) {
          WaveSpreadingModel.SPHERICAL -> drawSphericalField(
            phase = phase,
            r1Frac = r1Frac,
            r2Frac = r2Frac,
            alphaI = alphaI,
            maxR = maxR,
            isStanding = isStanding,
            dash = dash,
          )
          WaveSpreadingModel.CYLINDRICAL -> drawCylindricalField(
            phase = phase,
            r1Frac = r1Frac,
            r2Frac = r2Frac,
            alphaI = alphaI,
            maxR = maxR,
            isStanding = isStanding,
            dash = dash,
          )
          WaveSpreadingModel.PLANE -> drawPlaneField(
            phase = phase,
            r1Frac = r1Frac,
            r2Frac = r2Frac,
            alphaI = alphaI,
            maxR = maxR,
            isStanding = isStanding,
            dash = dash,
          )
        }
      }

      val note = uiState.pointAtR1.diagnosticNote
      if (note != null) {
        Text(
          text = note,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = LabViolet,
        )
      }
    }
  }
}

private fun DrawScope.drawSphericalField(
  phase: Double,
  r1Frac: Float,
  r2Frac: Float,
  alphaI: Double,
  maxR: Double,
  isStanding: Boolean,
  dash: PathEffect,
) {
  val origin = Offset(size.width * 0.14f, size.height * 0.5f)
  val maxRadiusPx = size.width * 0.80f

  // Highlighted cone showing same power spreading over area A ∝ r²
  val coneHalfAngle = 0.24f
  val coneTop = Offset(origin.x + maxRadiusPx * cos(coneHalfAngle), origin.y - maxRadiusPx * sin(coneHalfAngle))
  val coneBot = Offset(origin.x + maxRadiusPx * cos(coneHalfAngle), origin.y + maxRadiusPx * sin(coneHalfAngle))
  val conePath = Path().apply {
    moveTo(origin.x, origin.y)
    lineTo(coneTop.x, coneTop.y)
    lineTo(coneBot.x, coneBot.y)
    close()
  }
  drawPath(
    path = conePath,
    brush = Brush.horizontalGradient(
      colors = listOf(LabAmberSoft.copy(alpha = 0.16f), LabAmberSoft.copy(alpha = 0.02f)),
      startX = origin.x,
      endX = origin.x + maxRadiusPx,
    ),
  )
  drawLine(LabAmberSoft.copy(alpha = 0.35f), origin, coneTop, strokeWidth = 1.2f, pathEffect = dash)
  drawLine(LabAmberSoft.copy(alpha = 0.35f), origin, coneBot, strokeWidth = 1.2f, pathEffect = dash)

  // Expanding concentric wavefront arcs
  val waveCount = 7
  for (i in 0 until waveCount) {
    val raw = if (isStanding) {
      (i + 0.5) / waveCount.toDouble()
    } else {
      (i + phase) / waveCount.toDouble()
    }
    val distM = raw * maxR
    val rad = (raw * maxRadiusPx).toFloat()
    val atten = exp(-alphaI * distM).toFloat().coerceIn(0.08f, 1f)
    val standingPulse = if (isStanding) (0.35f + 0.65f * abs(sin(2.0 * PI * phase)).toFloat()) else 1f
    val alpha = ((1f - raw.toFloat() * 0.55f) * atten * standingPulse * 0.65f).coerceIn(0.05f, 0.72f)
    val arcColor = if (isStanding) LabViolet else LabAmberSoft
    drawArc(
      color = arcColor.copy(alpha = alpha),
      startAngle = -58f,
      sweepAngle = 116f,
      useCenter = false,
      topLeft = Offset(origin.x - rad, origin.y - rad),
      size = Size(rad * 2f, rad * 2f),
      style = Stroke(width = 2.0f),
    )
  }

  // Observation arcs r1 & r2 (with thicker patch inside the solid-angle cone)
  val r1Px = r1Frac * maxRadiusPx
  val r2Px = r2Frac * maxRadiusPx
  drawObservationArc(origin, r1Px, LabCyan, dash)
  drawObservationArc(origin, r2Px, LabEmerald, dash)

  // Point source glow
  drawCircle(LabAmberSoft.copy(alpha = 0.25f), radius = 14f, center = origin)
  drawCircle(LabAmberSoft, radius = 6.5f, center = origin)
}

private fun DrawScope.drawCylindricalField(
  phase: Double,
  r1Frac: Float,
  r2Frac: Float,
  alphaI: Double,
  maxR: Double,
  isStanding: Boolean,
  dash: PathEffect,
) {
  val sourceX = size.width * 0.14f
  val topY = size.height * 0.16f
  val botY = size.height * 0.84f
  val maxDistPx = size.width * 0.80f

  // Vertical line source of length L
  drawLine(LabAmberSoft.copy(alpha = 0.28f), Offset(sourceX, topY), Offset(sourceX, botY), strokeWidth = 10f, cap = StrokeCap.Round)
  drawLine(LabAmberSoft, Offset(sourceX, topY), Offset(sourceX, botY), strokeWidth = 4f, cap = StrokeCap.Round)

  // Expanding cylindrical wavefront sheets (side-view cross section showing constant height L)
  val waveCount = 7
  for (i in 0 until waveCount) {
    val raw = if (isStanding) (i + 0.5) / waveCount.toDouble() else (i + phase) / waveCount.toDouble()
    val x = sourceX + (raw * maxDistPx).toFloat()
    val distM = raw * maxR
    val atten = exp(-alphaI * distM).toFloat().coerceIn(0.08f, 1f)
    val standingPulse = if (isStanding) (0.35f + 0.65f * abs(sin(2.0 * PI * phase)).toFloat()) else 1f
    val alpha = ((1f - raw.toFloat() * 0.4f) * atten * standingPulse * 0.68f).coerceIn(0.06f, 0.72f)
    val color = if (isStanding) LabViolet else LabAmberSoft
    drawLine(color.copy(alpha = alpha), Offset(x, topY), Offset(x, botY), strokeWidth = 2.4f)
    // Top/bottom curved rim hints emphasizing cylindrical geometry
    drawArc(
      color = color.copy(alpha = alpha * 0.45f),
      startAngle = -85f,
      sweepAngle = 170f,
      useCenter = false,
      topLeft = Offset(x - 10f, topY - 8f),
      size = Size(20f, 16f),
      style = Stroke(width = 1.2f),
    )
  }

  // Top & bottom envelope guides showing fixed axial length L
  drawLine(LabAmberSoft.copy(alpha = 0.3f), Offset(sourceX, topY), Offset(sourceX + maxDistPx, topY), 1.2f, pathEffect = dash)
  drawLine(LabAmberSoft.copy(alpha = 0.3f), Offset(sourceX, botY), Offset(sourceX + maxDistPx, botY), 1.2f, pathEffect = dash)

  val x1 = sourceX + r1Frac * maxDistPx
  val x2 = sourceX + r2Frac * maxDistPx
  drawLine(LabCyan, Offset(x1, topY - 8f), Offset(x1, botY + 8f), strokeWidth = 2.2f, pathEffect = dash)
  drawLine(LabEmerald, Offset(x2, topY - 8f), Offset(x2, botY + 8f), strokeWidth = 2.2f, pathEffect = dash)
  drawCircle(LabCyan, radius = 5f, center = Offset(x1, size.height * 0.5f))
  drawCircle(LabEmerald, radius = 5f, center = Offset(x2, size.height * 0.5f))
}

private fun DrawScope.drawPlaneField(
  phase: Double,
  r1Frac: Float,
  r2Frac: Float,
  alphaI: Double,
  maxR: Double,
  isStanding: Boolean,
  dash: PathEffect,
) {
  val startX = size.width * 0.08f
  val endX = size.width * 0.94f
  val spanX = endX - startX
  val topY = size.height * 0.22f
  val botY = size.height * 0.78f

  // Uniform collimated duct region showing constant cross-sectional area A
  drawRect(
    brush = Brush.horizontalGradient(
      colors = listOf(LabAmberSoft.copy(alpha = 0.12f), LabAmberSoft.copy(alpha = 0.12f * exp(-alphaI * maxR).toFloat())),
      startX = startX,
      endX = endX,
    ),
    topLeft = Offset(startX, topY),
    size = Size(spanX, botY - topY),
  )
  drawLine(LabTextMuted.copy(alpha = 0.55f), Offset(startX, topY), Offset(endX, topY), 1.8f)
  drawLine(LabTextMuted.copy(alpha = 0.55f), Offset(startX, botY), Offset(endX, botY), 1.8f)

  val waveCount = 8
  for (i in 0 until waveCount) {
    val raw = if (isStanding) (i + 0.5) / waveCount.toDouble() else (i + phase) / waveCount.toDouble()
    val x = startX + (raw * spanX).toFloat()
    val distM = raw * maxR
    val atten = exp(-alphaI * distM).toFloat().coerceIn(0.08f, 1f)
    val standingPulse = if (isStanding) (0.35f + 0.65f * abs(sin(2.0 * PI * phase)).toFloat()) else 1f
    val color = if (isStanding) LabViolet else LabAmberSoft
    drawLine(color.copy(alpha = (0.78f * atten * standingPulse).coerceIn(0.08f, 0.85f)), Offset(x, topY + 3f), Offset(x, botY - 3f), strokeWidth = 2.6f)
  }

  val x1 = startX + r1Frac * spanX
  val x2 = startX + r2Frac * spanX
  drawLine(LabCyan, Offset(x1, topY - 12f), Offset(x1, botY + 12f), strokeWidth = 2.2f, pathEffect = dash)
  drawLine(LabEmerald, Offset(x2, topY - 12f), Offset(x2, botY + 12f), strokeWidth = 2.2f, pathEffect = dash)
  drawCircle(LabCyan, radius = 5f, center = Offset(x1, size.height * 0.5f))
  drawCircle(LabEmerald, radius = 5f, center = Offset(x2, size.height * 0.5f))
}

private fun DrawScope.drawObservationArc(origin: Offset, radius: Float, color: Color, dash: PathEffect) {
  drawArc(
    color = color.copy(alpha = 0.6f),
    startAngle = -52f,
    sweepAngle = 104f,
    useCenter = false,
    topLeft = Offset(origin.x - radius, origin.y - radius),
    size = Size(radius * 2f, radius * 2f),
    style = Stroke(width = 1.6f, pathEffect = dash),
  )
  // Solid highlighted patch inside the cone
  drawArc(
    color = color,
    startAngle = -14f,
    sweepAngle = 28f,
    useCenter = false,
    topLeft = Offset(origin.x - radius, origin.y - radius),
    size = Size(radius * 2f, radius * 2f),
    style = Stroke(width = 4.2f, cap = StrokeCap.Round),
  )
}

/**
 * Intensity-versus-distance plot comparing the lossless geometric curve (dashed) against the
 * active attenuated intensity `I(r)` (solid), with observation markers at `r₁` and `r₂`.
 */
@Composable
fun WaveIntensityGraphCanvasCard(
  controller: WaveIntensityController,
  uiState: WaveIntensityUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w26_graph_canvas)
  val losslessPath = remember { Path() }
  val activePath = remember { Path() }
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  val cmp = uiState.comparison
  val ratioBadge = when {
    uiState.transportMode == WaveIntensityTransportMode.STANDING -> "I_net = 0 W/m²"
    cmp.intensityRatio != null && cmp.percentageChange != null ->
      String.format(Locale.US, "I₂/I₁ = %.2f× (%+.0f%%)", cmp.intensityRatio, cmp.percentageChange)
    else -> "Ratio n/a"
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w26_graph_card"),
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
          text = stringResource(R.string.w26_section_graph),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = ratioBadge,
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = if (uiState.transportMode == WaveIntensityTransportMode.STANDING) LabViolet else LabEmerald,
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W26LegendDot(LabAmberSoft, if (uiState.intensityAttenuationPerM > 0.0) "Attenuated I(r)" else "I(r)")
        if (uiState.intensityAttenuationPerM > 0.0) {
          W26LegendDot(LabTextMuted, "Lossless geom.")
        }
        W26LegendDot(LabCyan, "r₁")
        W26LegendDot(LabEmerald, "r₂")
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(160.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w26_graph_canvas"),
      ) {
        val rMin = WaveIntensityControlRanges.PLOT_MIN_R_M
        val rMax = WaveIntensityControlRanges.PLOT_MAX_R_M
        val spanR = rMax - rMin
        val padL = 10f
        val padR = 10f
        val padT = 14f
        val padB = 14f
        val plotW = (size.width - padL - padR).coerceAtLeast(24f)
        val plotH = (size.height - padT - padB).coerceAtLeast(24f)
        val baseY = padT + plotH

        val samples = controller.engine.sampleIntensityProfile(rMin, rMax, sampleCount = 96)
        val maxY = max(
          samples.mapNotNull { it.losslessIntensityWPerM2 }.maxOrNull() ?: 0.0,
          1e-6,
        )

        // Axes & subtle grid
        drawLine(GridMinorColor, Offset(padL, padT + plotH * 0.5f), Offset(padL + plotW, padT + plotH * 0.5f), 1f)
        drawLine(GridMajorColor, Offset(padL, baseY), Offset(padL + plotW, baseY), 1.4f)
        drawLine(GridMajorColor, Offset(padL, padT), Offset(padL, baseY), 1.4f)

        losslessPath.reset()
        activePath.reset()
        samples.forEachIndexed { idx, pt ->
          val px = padL + (((pt.distanceM - rMin) / spanR) * plotW).toFloat()
          val yLoss = baseY - (((pt.losslessIntensityWPerM2 ?: 0.0) / maxY).coerceIn(0.0, 1.0) * plotH).toFloat()
          val yAct = baseY - (((pt.netAverageIntensityWPerM2 ?: 0.0) / maxY).coerceIn(0.0, 1.0) * plotH).toFloat()
          if (idx == 0) {
            losslessPath.moveTo(px, yLoss)
            activePath.moveTo(px, yAct)
          } else {
            losslessPath.lineTo(px, yLoss)
            activePath.lineTo(px, yAct)
          }
        }

        if (uiState.intensityAttenuationPerM > 0.0 || uiState.transportMode == WaveIntensityTransportMode.STANDING) {
          drawPath(losslessPath, LabTextMuted.copy(alpha = 0.65f), style = Stroke(width = 1.6f, pathEffect = dash))
        }
        val activeColor = if (uiState.transportMode == WaveIntensityTransportMode.STANDING) LabViolet else LabAmberSoft
        drawPath(activePath, activeColor, style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Observation markers r1 & r2
        drawDistanceMarker(uiState.distance1M, uiState.pointAtR1.netAverageIntensityWPerM2, rMin, spanR, padL, plotW, baseY, plotH, maxY, LabCyan, dash)
        drawDistanceMarker(uiState.distance2M, uiState.pointAtR2.netAverageIntensityWPerM2, rMin, spanR, padL, plotW, baseY, plotH, maxY, LabEmerald, dash)
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("r = 0.5 m", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextMuted)
        Text("r = 6.0 m", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextMuted)
        Text("r = 12.0 m", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextMuted)
      }
    }
  }
}

private fun DrawScope.drawDistanceMarker(
  distanceM: Double,
  intensity: Double?,
  rMin: Double,
  spanR: Double,
  padL: Float,
  plotW: Float,
  baseY: Float,
  plotH: Float,
  maxY: Double,
  color: Color,
  dash: PathEffect,
) {
  val px = padL + (((distanceM - rMin) / spanR).coerceIn(0.0, 1.0) * plotW).toFloat()
  val py = baseY - (((intensity ?: 0.0) / maxY).coerceIn(0.0, 1.0) * plotH).toFloat()
  drawLine(color.copy(alpha = 0.5f), Offset(px, baseY), Offset(px, py), strokeWidth = 1.4f, pathEffect = dash)
  drawCircle(color.copy(alpha = 0.25f), radius = 8.5f, center = Offset(px, py))
  drawCircle(color, radius = 4.6f, center = Offset(px, py))
}

/**
 * Visualizes (a) the conceptual distinction between total Power `P` (W), Intensity `I = P/A` (W/m²),
 * and Energy Density `⟨u⟩ = I/v` (J/m³), and (b) how doubling `A` or `f` quadruples plane-wave intensity.
 */
@Composable
fun WaveIntensityDistinctionAndScalingCard(
  uiState: WaveIntensityUiState,
  modifier: Modifier = Modifier,
) {
  val r1 = uiState.pointAtR1
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w26_distinction_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.w26_section_distinction),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.SemiBold,
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W26ConceptBox("Total Power P", formatSi(uiState.sourcePowerWatts, "W"), "Source output", LabAmberSoft, Modifier.weight(1f))
        W26ConceptBox("Intensity I(r₁)", r1.netAverageIntensityWPerM2?.let { formatSi(it, "W/m²") } ?: "—", "Power / area", LabCyan, Modifier.weight(1f))
        W26ConceptBox("Density ⟨u⟩(r₁)", r1.progressiveEnergyDensityJPerM3?.let { formatSci(it, "J/m³") } ?: "—", "Energy / vol", LabViolet, Modifier.weight(1f))
      }

      Text(
        text = stringResource(R.string.w26_section_scaling),
        style = MaterialTheme.typography.labelSmall,
        color = LabTextSecondary,
        fontWeight = FontWeight.SemiBold,
      )

      val baseI = uiState.planeWaveAverageIntensityWPerM2
      Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        W26ScalingBar("Baseline (A, f)", 1.0, baseI, LabTextSecondary)
        W26ScalingBar("2× Amplitude → 4× I", uiState.doubleAmplitudeScaling.intensityMultiplier, uiState.doubleAmplitudeScaling.scaledIntensityWPerM2, LabCyan)
        W26ScalingBar("2× Frequency → 4× I", uiState.doubleFrequencyScaling.intensityMultiplier, uiState.doubleFrequencyScaling.scaledIntensityWPerM2, LabAmberSoft)
        W26ScalingBar("2× A & 2× f → 16× I", uiState.doubleBothScaling.intensityMultiplier, uiState.doubleBothScaling.scaledIntensityWPerM2, LabCoral)
      }
    }
  }
}

@Composable
private fun W26ConceptBox(
  title: String,
  value: String,
  caption: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = title, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(text = value, style = MonoReadoutStyle.copy(fontSize = 10.5.sp), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(text = caption, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = LabTextSecondary, maxLines = 1)
    }
  }
}

@Composable
private fun W26ScalingBar(
  label: String,
  multiplier: Double,
  valueWPerM2: Double,
  color: Color,
) {
  val frac = (multiplier / 16.0).toFloat().coerceIn(0.04f, 1.0f)
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
      Text(text = formatSci(valueWPerM2, "W/m²"), style = MonoReadoutStyle.copy(fontSize = 10.sp), color = color)
    }
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(8.dp)
        .clip(RoundedCornerShape(999.dp))
        .background(LabSurfaceContainer),
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth(frac)
          .height(8.dp)
          .clip(RoundedCornerShape(999.dp))
          .background(color),
      )
    }
  }
}

@Composable
private fun W26LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}

internal fun formatSi(value: Double, unit: String): String = when {
  abs(value) >= 100.0 -> String.format(Locale.US, "%.1f %s", value, unit)
  abs(value) >= 1.0 -> String.format(Locale.US, "%.2f %s", value, unit)
  abs(value) == 0.0 -> String.format(Locale.US, "0.00 %s", unit)
  else -> String.format(Locale.US, "%.3f %s", value, unit)
}

internal fun formatSci(value: Double, unit: String): String = when {
  abs(value) == 0.0 -> "0 $unit"
  abs(value) in 1e-2..1e3 -> String.format(Locale.US, "%.3f %s", value, unit)
  else -> String.format(Locale.US, "%.2e %s", value, unit)
}
