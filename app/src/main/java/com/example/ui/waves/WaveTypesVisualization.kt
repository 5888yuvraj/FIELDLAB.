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
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.physics.waves.ParticleTrajectoryKind
import com.example.physics.waves.WaveType
import com.example.physics.waves.WaveTypeTrajectoryPoint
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Primary comparative canvas rendering distinctly differentiated demonstrations for
 * Transverse, Longitudinal (with compression/rarefaction & density curve), and Mixed waves.
 */
@Composable
fun WaveTypesMediumCanvasCard(
  controller: WaveTypesController,
  waveType: WaveType,
  direction: WavePropagationDirection,
  waveSpeedMPerS: Double,
  selectedXM: Double,
  isSmallAmplitudeValid: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w22_medium_canvas)
  val pathPrimary = remember { Path() }
  val pathSecondary = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w22_medium_card"),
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
          text = when (waveType) {
            WaveType.TRANSVERSE -> stringResource(R.string.w22_title_transverse)
            WaveType.LONGITUDINAL -> stringResource(R.string.w22_title_longitudinal)
            WaveType.MIXED -> stringResource(R.string.w22_title_mixed)
          },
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
            text = String.format(Locale.US, "%s v = %.2f m/s", direction.symbol, waveSpeedMPerS),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabAmberSoft,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W22LegendDot(LabAmberSoft, stringResource(R.string.w22_legend_prop))
        W22LegendDot(LabCyan, stringResource(R.string.w22_legend_particle))
        when (waveType) {
          WaveType.TRANSVERSE -> W22LegendDot(LabEmerald, stringResource(R.string.w22_legend_perp))
          WaveType.LONGITUDINAL -> {
            W22LegendDot(LabCoral, stringResource(R.string.w22_legend_comp))
            W22LegendDot(LabEmerald, stringResource(R.string.w22_legend_rare))
          }
          WaveType.MIXED -> {
            W22LegendDot(LabCoral, "ξ (∥)")
            W22LegendDot(LabCyan, "η (⊥)")
          }
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(225.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w22_medium_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val xStart = WaveTypesControlRanges.MEDIUM_START_M
        val xEnd = WaveTypesControlRanges.MEDIUM_END_M
        val xSpan = xEnd - xStart

        // Vertical meter grid lines
        for (m in 1 until 8) {
          val gx = (m / xSpan * size.width).toFloat()
          drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
        }

        when (waveType) {
          WaveType.TRANSVERSE -> drawTransverseScene(controller, xStart, xEnd, selectedXM, direction, pathPrimary, dashEffect)
          WaveType.LONGITUDINAL -> drawLongitudinalScene(controller, xStart, xEnd, selectedXM, direction, pathPrimary, pathSecondary, dashEffect)
          WaveType.MIXED -> drawMixedScene(controller, xStart, xEnd, selectedXM, direction, pathPrimary, pathSecondary, dashEffect)
        }
      }

      if (waveType != WaveType.TRANSVERSE && !isSmallAmplitudeValid) {
        Text(
          text = stringResource(R.string.w22_small_amp_warning),
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = LabAmberSoft,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("0 m", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabTextSecondary)
        Text(
          text = when (waveType) {
            WaveType.TRANSVERSE -> stringResource(R.string.w22_note_transverse)
            WaveType.LONGITUDINAL -> stringResource(R.string.w22_note_longitudinal)
            WaveType.MIXED -> stringResource(R.string.w22_note_mixed)
          },
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
        Text("8 m", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabTextSecondary)
      }
    }
  }
}

private fun DrawScope.drawTransverseScene(
  controller: WaveTypesController,
  xStart: Double,
  xEnd: Double,
  selectedXM: Double,
  direction: WavePropagationDirection,
  wavePath: Path,
  dashEffect: PathEffect,
) {
  val xSpan = xEnd - xStart
  val midY = size.height * 0.54f
  val halfH = size.height * 0.34f
  val scale = controller.engine.parameters.amplitudeM.coerceAtLeast(0.4)

  drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.4f, pathEffect = dashEffect)

  // Smooth string curve
  val samples = 140
  wavePath.reset()
  for (i in 0..samples) {
    val xm = xStart + xSpan * (i.toDouble() / samples)
    val eta = controller.engine.evaluateParticle(xm).transverseDisplacementM
    val px = (i.toFloat() / samples) * size.width
    val py = midY - ((eta / scale).coerceIn(-1.2, 1.2) * halfH).toFloat()
    if (i == 0) wavePath.moveTo(px, py) else wavePath.lineTo(px, py)
  }
  drawPath(wavePath, LabEmerald, style = Stroke(width = 2.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))

  // Particle markers with vertical oscillation stems
  val count = 24
  for (i in 0..count) {
    val xm = xStart + xSpan * (i.toDouble() / count)
    val eta = controller.engine.evaluateParticle(xm).transverseDisplacementM
    val px = (i.toFloat() / count) * size.width
    val py = midY - ((eta / scale).coerceIn(-1.2, 1.2) * halfH).toFloat()
    drawLine(LabTextMuted.copy(alpha = 0.25f), Offset(px, midY), Offset(px, py), strokeWidth = 1f)
    drawCircle(LabTextMuted.copy(alpha = 0.45f), radius = 2.2f, center = Offset(px, midY))
    drawCircle(LabEmerald, radius = 3.2f, center = Offset(px, py))
  }

  // Tracked crest + propagation arrow
  val crestX = controller.engine.trackedFeaturePosition(xStart, xEnd)
  val crestPx = (((crestX - xStart) / xSpan) * size.width).toFloat()
  val crestPy = midY - ((controller.engine.evaluateParticle(crestX).transverseDisplacementM / scale).coerceIn(-1.2, 1.2) * halfH).toFloat()
  val dirSign = if (direction == WavePropagationDirection.RIGHT) 1f else -1f
  val arrowY = (crestPy - 18f).coerceAtLeast(14f)
  drawArrow(Offset(crestPx - dirSign * 10f, arrowY), Offset(crestPx + dirSign * 26f, arrowY), LabAmberSoft, 2.6f)
  drawCircle(LabAmberSoft, radius = 5.2f, center = Offset(crestPx, crestPy))

  // Highlighted particle x1 showing strictly perpendicular displacement arrow vs propagation arrow
  val p1 = controller.engine.evaluateParticle(selectedXM)
  val p1x = (((selectedXM - xStart) / xSpan) * size.width).toFloat()
  val p1y = midY - ((p1.transverseDisplacementM / scale).coerceIn(-1.2, 1.2) * halfH).toFloat()
  drawLine(LabCyan.copy(alpha = 0.55f), Offset(p1x, 14f), Offset(p1x, size.height - 14f), strokeWidth = 1.3f, pathEffect = dashEffect)
  if (abs(p1y - midY) > 3f) {
    drawArrow(Offset(p1x, midY), Offset(p1x, p1y), LabCyan, 2.8f)
  }
  // Small horizontal propagation cue at equilibrium to emphasize right angle
  drawArrow(Offset(p1x, midY), Offset(p1x + dirSign * 28f, midY), LabAmberSoft.copy(alpha = 0.9f), 2.2f)
  drawCircle(LabCyan.copy(alpha = 0.28f), radius = 11f, center = Offset(p1x, p1y))
  drawCircle(LabCyan, radius = 6f, center = Offset(p1x, p1y))
  drawCircle(LabTextPrimary, radius = 6f, center = Offset(p1x, p1y), style = Stroke(width = 1.4f))
}

private fun DrawScope.drawLongitudinalScene(
  controller: WaveTypesController,
  xStart: Double,
  xEnd: Double,
  selectedXM: Double,
  direction: WavePropagationDirection,
  densityPath: Path,
  unusedPath: Path,
  dashEffect: PathEffect,
) {
  unusedPath.reset()
  val xSpan = xEnd - xStart
  val tubeTop = size.height * 0.14f
  val tubeHeight = size.height * 0.42f
  val tubeCenterY = tubeTop + tubeHeight * 0.5f
  val pxPerM = (size.width / xSpan).toFloat()
  val maxStrain = controller.engine.parameters.maxLongitudinalStrain.coerceAtLeast(0.15)

  // Continuous density shading band (compression = coral, rarefaction = emerald/cyan tint)
  val bands = 80
  val bandW = size.width / bands
  for (i in 0 until bands) {
    val xm = xStart + xSpan * ((i + 0.5) / bands)
    val relRho = controller.engine.evaluateParticle(xm).relativeDensityChange
    val norm = (relRho / maxStrain).coerceIn(-1.0, 1.0).toFloat()
    val tint = if (norm >= 0f) {
      LabCoral.copy(alpha = 0.08f + 0.34f * norm)
    } else {
      LabEmerald.copy(alpha = 0.05f + 0.22f * (-norm))
    }
    drawRect(color = tint, topLeft = Offset(i * bandW, tubeTop), size = Size(bandW + 1f, tubeHeight))
  }
  drawLine(GridMajorColor, Offset(0f, tubeTop), Offset(size.width, tubeTop), strokeWidth = 1.2f)
  drawLine(GridMajorColor, Offset(0f, tubeTop + tubeHeight), Offset(size.width, tubeTop + tubeHeight), strokeWidth = 1.2f)
  drawLine(GridMajorColor.copy(alpha = 0.5f), Offset(0f, tubeCenterY), Offset(size.width, tubeCenterY), strokeWidth = 1f, pathEffect = dashEffect)

  // Draw 3 rows of medium particles oscillating strictly horizontally around equilibrium positions
  val count = 28
  val rowOffsets = floatArrayOf(-tubeHeight * 0.26f, 0f, tubeHeight * 0.26f)
  for (i in 0..count) {
    val eqX = xStart + xSpan * (i.toDouble() / count)
    val s = controller.engine.evaluateParticle(eqX)
    val eqPx = (((eqX - xStart) / xSpan) * size.width).toFloat()
    val dispPx = (((s.displacedXM - xStart) / xSpan) * size.width).toFloat().coerceIn(2f, size.width - 2f)
    // Equilibrium spacing tick at top edge
    drawLine(LabTextMuted.copy(alpha = 0.35f), Offset(eqPx, tubeTop - 5f), Offset(eqPx, tubeTop), strokeWidth = 1f)
    val dotColor = if (s.relativeDensityChange >= 0.0) {
      LabCoral.copy(alpha = 0.65f + 0.35f * (s.relativeDensityChange / maxStrain).coerceIn(0.0, 1.0).toFloat())
    } else {
      LabEmerald.copy(alpha = 0.55f + 0.35f * (-s.relativeDensityChange / maxStrain).coerceIn(0.0, 1.0).toFloat())
    }
    for (dy in rowOffsets) {
      drawCircle(dotColor, radius = if (dy == 0f) 3.4f else 2.5f, center = Offset(dispPx, tubeCenterY + dy))
    }
  }

  // Tracked compression peak + horizontal propagation arrow above the tube
  val compX = controller.engine.trackedFeaturePosition(xStart, xEnd)
  val compPx = (((compX - xStart) / xSpan) * size.width).toFloat()
  val dirSign = if (direction == WavePropagationDirection.RIGHT) 1f else -1f
  drawArrow(Offset(compPx - dirSign * 10f, 14f), Offset(compPx + dirSign * 28f, 14f), LabAmberSoft, 2.6f)
  drawLine(LabAmberSoft.copy(alpha = 0.7f), Offset(compPx, 18f), Offset(compPx, tubeTop + tubeHeight), strokeWidth = 1.4f, pathEffect = dashEffect)

  // Highlighted particle x1 showing strictly parallel displacement ξ arrow
  val p1 = controller.engine.evaluateParticle(selectedXM)
  val p1EqPx = (((selectedXM - xStart) / xSpan) * size.width).toFloat()
  val p1DispPx = (p1EqPx + (p1.longitudinalDisplacementM * pxPerM).toFloat()).coerceIn(6f, size.width - 6f)
  drawLine(LabCyan.copy(alpha = 0.5f), Offset(p1EqPx, tubeTop), Offset(p1EqPx, tubeTop + tubeHeight), strokeWidth = 1.4f, pathEffect = dashEffect)
  if (abs(p1DispPx - p1EqPx) > 2.5f) {
    drawArrow(Offset(p1EqPx, tubeCenterY), Offset(p1DispPx, tubeCenterY), LabCyan, 2.8f)
  }
  drawCircle(LabCyan.copy(alpha = 0.28f), radius = 11f, center = Offset(p1DispPx, tubeCenterY))
  drawCircle(LabCyan, radius = 6f, center = Offset(p1DispPx, tubeCenterY))
  drawCircle(LabTextPrimary, radius = 6f, center = Offset(p1DispPx, tubeCenterY), style = Stroke(width = 1.4f))

  // Lower inset curve: relative density variation Δρ/ρ₀(x, t)
  val plotTop = size.height * 0.65f
  val plotBottom = size.height * 0.94f
  val plotMid = (plotTop + plotBottom) * 0.5f
  val plotHalf = (plotBottom - plotTop) * 0.44f
  drawLine(GridMajorColor, Offset(0f, plotMid), Offset(size.width, plotMid), strokeWidth = 1.1f, pathEffect = dashEffect)
  val samples = 120
  densityPath.reset()
  for (i in 0..samples) {
    val xm = xStart + xSpan * (i.toDouble() / samples)
    val rel = controller.engine.evaluateParticle(xm).relativeDensityChange
    val px = (i.toFloat() / samples) * size.width
    val py = plotMid - ((rel / maxStrain).coerceIn(-1.1, 1.1) * plotHalf).toFloat()
    if (i == 0) densityPath.moveTo(px, py) else densityPath.lineTo(px, py)
  }
  drawPath(densityPath, LabCoral, style = Stroke(width = 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawMixedScene(
  controller: WaveTypesController,
  xStart: Double,
  xEnd: Double,
  selectedXM: Double,
  direction: WavePropagationDirection,
  surfacePath: Path,
  orbitPath: Path,
  dashEffect: PathEffect,
) {
  val xSpan = xEnd - xStart
  val midY = size.height * 0.52f
  val pxPerM = (size.width / xSpan).toFloat() * 0.95f
  val vertScale = (size.height * 0.30f) / controller.engine.parameters.amplitudeM.coerceAtLeast(0.35)

  drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.2f, pathEffect = dashEffect)

  // Deformed surface wave connecting displaced particles (x + ξ, η)
  val samples = 120
  surfacePath.reset()
  for (i in 0..samples) {
    val xm = xStart + xSpan * (i.toDouble() / samples)
    val s = controller.engine.evaluateParticle(xm)
    val px = (((s.displacedXM - xStart) / xSpan) * size.width).toFloat()
    val py = midY - (s.transverseDisplacementM * vertScale).toFloat()
    if (i == 0) surfacePath.moveTo(px, py) else surfacePath.lineTo(px, py)
  }
  drawPath(surfacePath, LabViolet, style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))

  // Particle rows showing both longitudinal & transverse motion (deeper row scaled down subtly for wave feel)
  val count = 18
  for (i in 0..count) {
    val eqX = xStart + xSpan * (i.toDouble() / count)
    val s = controller.engine.evaluateParticle(eqX)
    val eqPx = (((eqX - xStart) / xSpan) * size.width).toFloat()
    val px = (eqPx + (s.longitudinalDisplacementM * pxPerM).toFloat()).coerceIn(4f, size.width - 4f)
    val py = midY - (s.transverseDisplacementM * vertScale).toFloat()
    drawCircle(LabTextMuted.copy(alpha = 0.32f), radius = 2.2f, center = Offset(eqPx, midY))
    drawCircle(LabViolet.copy(alpha = 0.85f), radius = 3.2f, center = Offset(px, py))
  }

  // Tracked crest + propagation arrow
  val crestX = controller.engine.trackedFeaturePosition(xStart, xEnd)
  val crestS = controller.engine.evaluateParticle(crestX)
  val crestPx = (((crestS.displacedXM - xStart) / xSpan) * size.width).toFloat()
  val crestPy = midY - (crestS.transverseDisplacementM * vertScale).toFloat()
  val dirSign = if (direction == WavePropagationDirection.RIGHT) 1f else -1f
  val arrowY = (crestPy - 20f).coerceAtLeast(14f)
  drawArrow(Offset(crestPx - dirSign * 10f, arrowY), Offset(crestPx + dirSign * 28f, arrowY), LabAmberSoft, 2.6f)
  drawCircle(LabAmberSoft, radius = 5.0f, center = Offset(crestPx, crestPy))

  // Full closed orbit drawn right around selected particle x1 equilibrium
  val p1EqPx = (((selectedXM - xStart) / xSpan) * size.width).toFloat()
  val orbit = controller.engine.sampleParticleTrajectory(selectedXM, 72)
  orbitPath.reset()
  orbit.forEachIndexed { idx, pt ->
    val ox = p1EqPx + (pt.xiM * pxPerM).toFloat()
    val oy = midY - (pt.etaM * vertScale).toFloat()
    if (idx == 0) orbitPath.moveTo(ox, oy) else orbitPath.lineTo(ox, oy)
  }
  drawPath(orbitPath, LabCyan.copy(alpha = 0.65f), style = Stroke(width = 1.7f, pathEffect = dashEffect))

  val p1 = controller.engine.evaluateParticle(selectedXM)
  val p1x = p1EqPx + (p1.longitudinalDisplacementM * pxPerM).toFloat()
  val p1y = midY - (p1.transverseDisplacementM * vertScale).toFloat()
  // Orthogonal component arrows: ξ (coral, horizontal) and η (cyan, vertical)
  if (abs(p1x - p1EqPx) > 2f) {
    drawArrow(Offset(p1EqPx, midY), Offset(p1x, midY), LabCoral, 2.4f)
  }
  if (abs(p1y - midY) > 2f) {
    drawArrow(Offset(p1x, midY), Offset(p1x, p1y), LabCyan, 2.4f)
  }
  drawCircle(LabTextPrimary.copy(alpha = 0.5f), radius = 2.6f, center = Offset(p1EqPx, midY))
  drawCircle(LabCyan.copy(alpha = 0.28f), radius = 11f, center = Offset(p1x, p1y))
  drawCircle(LabCyan, radius = 6f, center = Offset(p1x, p1y))
  drawCircle(LabTextPrimary, radius = 6f, center = Offset(p1x, p1y), style = Stroke(width = 1.4f))
}

/** Compact selected-particle `(ξ, η)` displacement orbit canvas comparing polarization shapes. */
@Composable
fun WaveTypesOrbitCard(
  controller: WaveTypesController,
  orbit: List<WaveTypeTrajectoryPoint>,
  trajectoryKind: ParticleTrajectoryKind,
  longitudinalAmplitudeM: Double,
  transverseAmplitudeM: Double,
  selectedXM: Double,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w22_orbit_canvas)
  val path = remember { Path() }
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w22_orbit_card"),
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
          text = stringResource(R.string.w22_section_orbit),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = trajectoryKind.label,
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabCyan,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(145.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w22_orbit_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val halfSpan = (minOf(size.width, size.height) * 0.37f).coerceAtLeast(24f)
        val scaleM = max(max(longitudinalAmplitudeM, transverseAmplitudeM), 0.2)

        // Axes for ξ (parallel) and η (perpendicular)
        drawLine(GridMajorColor, Offset(14f, cy), Offset(size.width - 14f, cy), strokeWidth = 1.2f, pathEffect = dash)
        drawLine(GridMajorColor, Offset(cx, 10f), Offset(cx, size.height - 10f), strokeWidth = 1.2f, pathEffect = dash)

        if (orbit.isNotEmpty()) {
          path.reset()
          orbit.forEachIndexed { i, pt ->
            val px = cx + ((pt.xiM / scaleM) * halfSpan).toFloat()
            val py = cy - ((pt.etaM / scaleM) * halfSpan).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
          }
          drawPath(path, LabViolet, style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        val p = controller.engine.evaluateParticle(selectedXM)
        val px = cx + ((p.longitudinalDisplacementM / scaleM) * halfSpan).toFloat()
        val py = cy - ((p.transverseDisplacementM / scaleM) * halfSpan).toFloat()
        drawLine(LabCoral, Offset(cx, cy), Offset(px, cy), strokeWidth = 2.2f, cap = StrokeCap.Round)
        drawLine(LabCyan, Offset(px, cy), Offset(px, py), strokeWidth = 2.2f, cap = StrokeCap.Round)
        drawCircle(LabTextMuted.copy(alpha = 0.6f), radius = 3f, center = Offset(cx, cy))
        drawCircle(LabCyan.copy(alpha = 0.3f), radius = 9f, center = Offset(px, py))
        drawCircle(LabCyan, radius = 5.2f, center = Offset(px, py))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = String.format(Locale.US, "Aₓ = %.2f m (∥)", longitudinalAmplitudeM),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabCoral,
        )
        Text(
          text = String.format(Locale.US, "Aᵧ = %.2f m (⊥)", transverseAmplitudeM),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabCyan,
        )
      }
    }
  }
}

private fun DrawScope.drawArrow(
  start: Offset,
  end: Offset,
  color: Color,
  strokeWidth: Float,
) {
  drawLine(color, start, end, strokeWidth = strokeWidth, cap = StrokeCap.Round)
  val dx = end.x - start.x
  val dy = end.y - start.y
  val len = kotlin.math.sqrt(dx * dx + dy * dy)
  if (len < 6f) return
  val angle = atan2(dy.toDouble(), dx.toDouble())
  val headLen = 7.5
  val spread = 0.48
  val x1 = end.x - (headLen * cos(angle - spread)).toFloat()
  val y1 = end.y - (headLen * sin(angle - spread)).toFloat()
  val x2 = end.x - (headLen * cos(angle + spread)).toFloat()
  val y2 = end.y - (headLen * sin(angle + spread)).toFloat()
  drawLine(color, end, Offset(x1, y1), strokeWidth = strokeWidth, cap = StrokeCap.Round)
  drawLine(color, end, Offset(x2, y2), strokeWidth = strokeWidth, cap = StrokeCap.Round)
}

@Composable
private fun W22LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}
