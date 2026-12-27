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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.DiffractionFieldRegime
import com.example.physics.waves.DiffractionGeometry
import com.example.physics.waves.RayleighResolutionStatus
import com.example.physics.waves.WaveDiffractionEngine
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
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

private const val FIELD_COLS = 34
private const val FIELD_ROWS = 22
private const val TANK_HALF_Y_M = 3.2
private const val TANK_RIGHT_X_M = 8.4
private const val AIRY_GRID_COLS = 64
private const val AIRY_GRID_ROWS = 36

/** Precomputed complex phasor field for fast 60fps animated 2D Huygens–Fresnel rendering. */
private class PrecomputedDiffractionField(
  val emittersY: List<Double>,
  val re: FloatArray,
  val im: FloatArray,
  val maxAmp: Float,
)

private fun buildPrecomputedField(
  engine: WaveDiffractionEngine,
): PrecomputedDiffractionField {
  val p = engine.parameters
  val emitters = engine.huygensEmitterPositionsY(halfDomainYM = TANK_HALF_Y_M)
  val k = 2.0 * PI / p.wavelengthM
  val total = FIELD_COLS * FIELD_ROWS
  val re = FloatArray(total)
  val im = FloatArray(total)
  var maxAmp = 1e-4f
  val dx = TANK_RIGHT_X_M / FIELD_COLS
  val dy = (2.0 * TANK_HALF_Y_M) / FIELD_ROWS

  for (r in 0 until FIELD_ROWS) {
    val yM = -TANK_HALF_Y_M + (r + 0.5) * dy
    for (c in 0 until FIELD_COLS) {
      val xM = (c + 0.5) * dx
      var sumRe = 0.0
      var sumIm = 0.0
      for (ey in emitters) {
        val dist = hypot(xM, yM - ey).coerceAtLeast(0.18)
        val w = 1.0 / sqrt(dist)
        val phase = k * dist
        sumRe += w * cos(phase)
        sumIm += w * sin(phase)
      }
      val idx = r * FIELD_COLS + c
      re[idx] = sumRe.toFloat()
      im[idx] = sumIm.toFloat()
      val amp = hypot(sumRe, sumIm).toFloat()
      if (amp > maxAmp) maxAmp = amp
    }
  }
  return PrecomputedDiffractionField(emitters, re, im, maxAmp)
}

/**
 * Animated 2D wavefront tank (single slit, double slit, obstacle, Huygens) or 2D Airy-disc
 * & Rayleigh two-source intensity map (circular aperture).
 */
@Composable
fun WaveDiffractionWavefrontCanvasCard(
  controller: WaveDiffractionController,
  uiState: WaveDiffractionUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w30_wavefront_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  val precomputed = remember(
    uiState.geometry,
    uiState.wavelengthM,
    uiState.featureWidthM,
    uiState.slitSeparationM,
    uiState.huygensWaveletCount,
  ) {
    if (uiState.geometry == DiffractionGeometry.CIRCULAR_APERTURE) {
      null
    } else {
      buildPrecomputedField(controller.engine)
    }
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w30_wavefront_canvas_card"),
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
          text = when (uiState.geometry) {
            DiffractionGeometry.SINGLE_SLIT -> stringResource(R.string.w30_title_single_slit)
            DiffractionGeometry.DOUBLE_SLIT -> stringResource(R.string.w35_title_double_slit)
            DiffractionGeometry.CIRCULAR_APERTURE -> stringResource(R.string.w35_title_circular)
            DiffractionGeometry.OBSTACLE -> stringResource(R.string.w30_title_obstacle)
            DiffractionGeometry.HUYGENS -> stringResource(R.string.w30_title_huygens)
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
          val badgeLabel = when (uiState.geometry) {
            DiffractionGeometry.DOUBLE_SLIT -> String.format(Locale.US, "d/a = %.2f", uiState.slitRatioDToA)
            DiffractionGeometry.CIRCULAR_APERTURE -> String.format(Locale.US, "λ/D = %.2f", uiState.wavelengthToWidthRatio)
            else -> String.format(Locale.US, "λ/a = %.2f", uiState.wavelengthToWidthRatio)
          }
          Text(
            text = badgeLabel,
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabCyan,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(210.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w30_wavefront_canvas"),
      ) {
        // Subscribe to high-frequency frame tick without recomposing parent controls.
        val tick = controller.canvasTick.longValue
        @Suppress("UNUSED_EXPRESSION")
        tick

        if (uiState.geometry == DiffractionGeometry.CIRCULAR_APERTURE) {
          drawAiryTwoSourceMap(controller, uiState, dash)
        } else if (precomputed != null) {
          drawWavefrontTank(controller, precomputed, dash)
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        when (uiState.geometry) {
          DiffractionGeometry.CIRCULAR_APERTURE -> {
            W30LegendDot(LabCyan, "Airy pair I(θx,θy)")
            W30LegendDot(LabCoral, "1st dark ring (±θ₁)")
            W30LegendDot(LabEmerald, uiState.rayleighStatus.label)
          }
          DiffractionGeometry.DOUBLE_SLIT -> {
            W30LegendDot(LabCyan, "Crest / Field")
            W30LegendDot(LabEmerald, "Two slits (a, d)")
            W30LegendDot(LabCoral, "Env min (±θ₁)")
          }
          DiffractionGeometry.SINGLE_SLIT -> {
            W30LegendDot(LabCyan, "Crest / Field")
            W30LegendDot(LabCoral, "1st min (±θ₁)")
            W30LegendDot(LabSurfaceElevated, "Barrier (slit a)")
          }
          DiffractionGeometry.OBSTACLE -> {
            W30LegendDot(LabCyan, "Crest / Field")
            W30LegendDot(LabAmberSoft, "Shadow edges")
            W30LegendDot(LabSurfaceElevated, "Obstacle w")
          }
          DiffractionGeometry.HUYGENS -> {
            W30LegendDot(LabCyan, "Crest / Field")
            W30LegendDot(LabEmerald, "Wavelet sources")
            W30LegendDot(LabSurfaceElevated, "Barrier (slit a)")
          }
        }
      }
    }
  }
}

private fun DrawScope.drawAiryTwoSourceMap(
  controller: WaveDiffractionController,
  uiState: WaveDiffractionUiState,
  dash: PathEffect,
) {
  val w = size.width
  val h = size.height
  val p = controller.engine.parameters
  val halfAngleRad = 70.0 * PI / 180.0
  val aspect = w / h.coerceAtLeast(1f)
  val maxSinX = sin(halfAngleRad)
  val maxSinY = maxSinX / aspect
  val kD = PI * p.featureWidthM / p.wavelengthM
  val halfSepRad = p.sourceAngularSeparationRad * 0.5
  val sinOff = sin(halfSepRad)

  val cellW = w / AIRY_GRID_COLS
  val cellH = h / AIRY_GRID_ROWS
  for (r in 0 until AIRY_GRID_ROWS) {
    val sy = (r + 0.5 - AIRY_GRID_ROWS * 0.5) / (AIRY_GRID_ROWS * 0.5) * maxSinY
    val top = r * cellH
    for (c in 0 until AIRY_GRID_COLS) {
      val sx = (c + 0.5 - AIRY_GRID_COLS * 0.5) / (AIRY_GRID_COLS * 0.5) * maxSinX
      val r1 = hypot(sx + sinOff, sy)
      val r2 = hypot(sx - sinOff, sy)
      val a1 = WaveDiffractionEngine.airyAmplitudeRatio(kD * r1)
      val a2 = WaveDiffractionEngine.airyAmplitudeRatio(kD * r2)
      val sum = (a1 * a1 + a2 * a2).coerceIn(0.0, 2.0)
      // Gamma boost so faint Airy secondary diffraction rings stay crisp and visible
      val v = sqrt((sum / 1.15).coerceIn(0.0, 1.0)).toFloat()
      val alpha = (0.04f + 0.94f * v).coerceIn(0f, 1f)
      val tint = if (v > 0.72f) Color(0xFFE6FBFF) else LabCyan
      drawRect(
        color = tint.copy(alpha = alpha),
        topLeft = Offset(c * cellW, top),
        size = Size(cellW + 0.7f, cellH + 0.7f),
      )
    }
  }

  // First dark-ring circles around each point source
  val cx1 = w * 0.5f - (sinOff / maxSinX).toFloat() * w * 0.5f
  val cx2 = w * 0.5f + (sinOff / maxSinX).toFloat() * w * 0.5f
  val cy = h * 0.5f
  p.firstAiryDarkRingAngleRad?.let { theta1 ->
    val rPx = (sin(theta1) / maxSinX).toFloat() * w * 0.5f
    drawCircle(
      color = LabCoral.copy(alpha = 0.85f),
      radius = rPx,
      center = Offset(cx1, cy),
      style = Stroke(width = 1.6f, pathEffect = dash),
    )
    if (halfSepRad > 0.005) {
      drawCircle(
        color = LabCoral.copy(alpha = 0.7f),
        radius = rPx,
        center = Offset(cx2, cy),
        style = Stroke(width = 1.4f, pathEffect = dash),
      )
    }
  }

  // Source centers
  val statusColor = when (uiState.rayleighStatus) {
    RayleighResolutionStatus.RESOLVED -> LabEmerald
    RayleighResolutionStatus.JUST_RESOLVED -> LabAmberSoft
    RayleighResolutionStatus.UNRESOLVED -> LabCoral
  }
  drawCircle(statusColor, radius = 3.5.dp.toPx(), center = Offset(cx1, cy))
  drawCircle(statusColor, radius = 3.5.dp.toPx(), center = Offset(cx2, cy))
}

private fun DrawScope.drawWavefrontTank(
  controller: WaveDiffractionController,
  precomputed: PrecomputedDiffractionField,
  dash: PathEffect,
) {
  val w = size.width
  val h = size.height
  val barrierX = w * 0.25f
  val rightW = w - barrierX
  val halfH = h * 0.5f
  val pixelsPerM = h / (2f * TANK_HALF_Y_M.toFloat())
  val p = controller.engine.parameters
  val lambdaPx = (p.wavelengthM.toFloat() * pixelsPerM).coerceAtLeast(10f)
  val halfFeaturePx = (p.featureWidthM.toFloat() * 0.5f * pixelsPerM).coerceIn(8f, halfH - 12f)

  val omegaT = (2.0 * PI * WaveDiffractionControlRanges.VISUAL_WAVE_SPEED_M_S / p.wavelengthM) *
    controller.engine.phaseTimeSeconds
  val cosWt = cos(omegaT).toFloat()
  val sinWt = sin(omegaT).toFloat()
  val phaseShiftPx = (((WaveDiffractionControlRanges.VISUAL_WAVE_SPEED_M_S * controller.engine.phaseTimeSeconds) % p.wavelengthM) * pixelsPerM).toFloat()

  // Subtle background grid on left side
  for (i in 1..3) {
    val gx = barrierX * (i / 4f)
    drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
  }

  // Right-side live Huygens–Fresnel wave field
  val cellW = rightW / FIELD_COLS
  val cellH = h / FIELD_ROWS
  val alphaBoost = if (p.geometry == DiffractionGeometry.HUYGENS) 0.42f else 0.92f
  val normScale = 1f / precomputed.maxAmp

  for (r in 0 until FIELD_ROWS) {
    val top = r * cellH
    for (c in 0 until FIELD_COLS) {
      val idx = r * FIELD_COLS + c
      val valWave = (precomputed.re[idx] * cosWt + precomputed.im[idx] * sinWt) * normScale
      val amp = abs(valWave).coerceIn(0f, 1f)
      val color = if (valWave >= 0f) {
        LabCyan.copy(alpha = (0.04f + 0.72f * amp) * alphaBoost)
      } else {
        Color(0xFF0A2438).copy(alpha = (0.10f + 0.45f * amp) * alphaBoost)
      }
      drawRect(
        color = color,
        topLeft = Offset(barrierX + c * cellW, top),
        size = Size(cellW + 0.6f, cellH + 0.6f),
      )
    }
  }

  // Clip rightward rays / wavelets behind barrier
  clipRect(left = barrierX, top = 0f, right = w, bottom = h) {
    when (p.geometry) {
      DiffractionGeometry.HUYGENS -> {
        val maxR = hypot(rightW, h)
        for (eyM in precomputed.emittersY) {
          val eyPx = halfH + eyM.toFloat() * pixelsPerM
          var rad = phaseShiftPx
          if (rad < 2f) rad += lambdaPx
          while (rad < maxR) {
            val fade = (1f - rad / (maxR * 0.85f)).coerceIn(0.08f, 0.75f)
            drawCircle(
              color = LabEmerald.copy(alpha = fade * 0.7f),
              radius = rad,
              center = Offset(barrierX, eyPx),
              style = Stroke(width = 1.4f),
            )
            rad += lambdaPx
          }
        }
      }
      DiffractionGeometry.SINGLE_SLIT, DiffractionGeometry.DOUBLE_SLIT -> {
        drawLine(
          color = GridMajorColor.copy(alpha = 0.6f),
          start = Offset(barrierX, halfH),
          end = Offset(w, halfH),
          strokeWidth = 1f,
          pathEffect = dash,
        )
        p.firstMinimumAngleRad?.let { theta1 ->
          val dy = rightW * tan(theta1).toFloat()
          drawLine(LabCoral.copy(alpha = 0.7f), Offset(barrierX, halfH), Offset(w, halfH - dy), strokeWidth = 1.6f, pathEffect = dash)
          drawLine(LabCoral.copy(alpha = 0.7f), Offset(barrierX, halfH), Offset(w, halfH + dy), strokeWidth = 1.6f, pathEffect = dash)
        }
      }
      DiffractionGeometry.OBSTACLE -> {
        drawLine(LabAmberSoft.copy(alpha = 0.65f), Offset(barrierX, halfH - halfFeaturePx), Offset(w, halfH - halfFeaturePx), strokeWidth = 1.4f, pathEffect = dash)
        drawLine(LabAmberSoft.copy(alpha = 0.65f), Offset(barrierX, halfH + halfFeaturePx), Offset(w, halfH + halfFeaturePx), strokeWidth = 1.4f, pathEffect = dash)
      }
      DiffractionGeometry.CIRCULAR_APERTURE -> Unit
    }
  }

  // Incident plane wavefronts marching rightward
  clipRect(left = 0f, top = 0f, right = barrierX, bottom = h) {
    var wx = phaseShiftPx % lambdaPx
    while (wx <= barrierX + lambdaPx) {
      drawLine(LabCyan.copy(alpha = 0.85f), Offset(wx, 6f), Offset(wx, h - 6f), strokeWidth = 2.6f, cap = StrokeCap.Round)
      drawLine(LabCyan.copy(alpha = 0.22f), Offset(wx - lambdaPx * 0.5f, 6f), Offset(wx - lambdaPx * 0.5f, h - 6f), strokeWidth = 1.2f)
      wx += lambdaPx
    }
  }

  // Barrier geometry
  val barrierThick = 8.dp.toPx()
  val bxLeft = barrierX - barrierThick * 0.5f
  when (p.geometry) {
    DiffractionGeometry.SINGLE_SLIT, DiffractionGeometry.HUYGENS -> {
      drawBarrierSegment(bxLeft, 0f, barrierThick, (halfH - halfFeaturePx).coerceAtLeast(0f))
      drawBarrierSegment(bxLeft, halfH + halfFeaturePx, barrierThick, (halfH - halfFeaturePx).coerceAtLeast(0f))
      drawLine(LabEmerald.copy(alpha = 0.85f), Offset(barrierX, halfH - halfFeaturePx), Offset(barrierX, halfH + halfFeaturePx), strokeWidth = 2.2f)
    }
    DiffractionGeometry.DOUBLE_SLIT -> {
      val halfDPx = (p.slitSeparationM.toFloat() * 0.5f * pixelsPerM).coerceIn(halfFeaturePx, halfH - 8f)
      val s1Top = (halfH - halfDPx - halfFeaturePx).coerceAtLeast(0f)
      val s1Bot = (halfH - halfDPx + halfFeaturePx).coerceAtMost(halfH)
      val s2Top = (halfH + halfDPx - halfFeaturePx).coerceAtLeast(halfH)
      val s2Bot = (halfH + halfDPx + halfFeaturePx).coerceAtMost(h)
      // Top outer wall, center septum, bottom outer wall
      drawBarrierSegment(bxLeft, 0f, barrierThick, s1Top)
      drawBarrierSegment(bxLeft, s1Bot, barrierThick, (s2Top - s1Bot).coerceAtLeast(0f))
      drawBarrierSegment(bxLeft, s2Bot, barrierThick, (h - s2Bot).coerceAtLeast(0f))
      drawLine(LabEmerald.copy(alpha = 0.9f), Offset(barrierX, s1Top), Offset(barrierX, s1Bot), strokeWidth = 2.2f)
      drawLine(LabEmerald.copy(alpha = 0.9f), Offset(barrierX, s2Top), Offset(barrierX, s2Bot), strokeWidth = 2.2f)
    }
    DiffractionGeometry.OBSTACLE -> {
      drawRect(LabSurfaceElevated, Offset(bxLeft, halfH - halfFeaturePx), Size(barrierThick, halfFeaturePx * 2f))
      drawRect(LabAmberSoft, Offset(bxLeft, halfH - halfFeaturePx), Size(barrierThick, halfFeaturePx * 2f), style = Stroke(width = 1.6f))
    }
    DiffractionGeometry.CIRCULAR_APERTURE -> Unit
  }

  if (p.geometry == DiffractionGeometry.HUYGENS) {
    for (eyM in precomputed.emittersY) {
      drawCircle(LabEmerald, radius = 3.6.dp.toPx(), center = Offset(barrierX, halfH + eyM.toFloat() * pixelsPerM))
    }
  }
}

private fun DrawScope.drawBarrierSegment(left: Float, top: Float, width: Float, height: Float) {
  if (height <= 0.5f) return
  drawRect(LabSurfaceElevated, Offset(left, top), Size(width, height))
  drawRect(LabTextMuted.copy(alpha = 0.7f), Offset(left, top), Size(width, height), style = Stroke(width = 1.2f))
}

/**
 * Far-field intensity graph across `[-85°, +85°]`:
 * - Single slit / Obstacle / Huygens: `sinc²(β)` + optional comparison reference curve.
 * - Double slit: `cos²(α) sinc²(β)` + dashed single-slit envelope `sinc²(β)` + interference maxima + missing-order markers.
 * - Circular aperture: Airy `[2 J₁(x)/x]²` + first dark ring + dashed two-source Rayleigh sum.
 */
@Composable
fun WaveDiffractionPatternCanvasCard(
  controller: WaveDiffractionController,
  uiState: WaveDiffractionUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w30_pattern_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
  val primaryPath = remember { Path() }
  val fillPath = remember { Path() }
  val secondaryPath = remember { Path() }

  val maxAngleDeg = 85.0
  val maxAngleRad = maxAngleDeg * PI / 180.0

  val samples = remember(
    uiState.geometry,
    uiState.wavelengthM,
    uiState.featureWidthM,
    uiState.slitSeparationM,
    uiState.screenDistanceM,
    uiState.sourceAngularSeparationDeg,
  ) {
    controller.engine.sampleGeometryProfile(
      minAngleRad = -maxAngleRad,
      maxAngleRad = maxAngleRad,
      sampleCount = if (uiState.geometry == DiffractionGeometry.DOUBLE_SLIT) 301 else 181,
    )
  }

  val refSamples = remember(uiState.referenceParameters) {
    WaveDiffractionEngine(uiState.referenceParameters).sampleIntensityProfile(
      minAngleRad = -maxAngleRad,
      maxAngleRad = maxAngleRad,
      sampleCount = 171,
    )
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w30_pattern_canvas_card"),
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
          text = when (uiState.geometry) {
            DiffractionGeometry.DOUBLE_SLIT -> stringResource(R.string.w35_section_double_slit_pattern)
            DiffractionGeometry.CIRCULAR_APERTURE -> stringResource(R.string.w35_section_airy_pattern)
            else -> stringResource(R.string.w30_section_fraunhofer)
          },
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
          val badgeColor = when (uiState.fieldRegime) {
            DiffractionFieldRegime.FRAUNHOFER_FAR_FIELD -> LabEmerald
            DiffractionFieldRegime.TRANSITION -> LabAmberSoft
            DiffractionFieldRegime.FRESNEL_NEAR_FIELD -> LabCoral
          }
          val badgeText = when (uiState.fieldRegime) {
            DiffractionFieldRegime.FRAUNHOFER_FAR_FIELD -> "Far-field"
            DiffractionFieldRegime.TRANSITION -> "Transition"
            DiffractionFieldRegime.FRESNEL_NEAR_FIELD -> "Near-field!"
          }
          Text(
            text = badgeText,
            style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
            color = badgeColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      if (uiState.fieldRegime == DiffractionFieldRegime.FRESNEL_NEAR_FIELD) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabCoral.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, LabCoral.copy(alpha = 0.55f)),
          modifier = Modifier.fillMaxWidth().testTag("w35_fresnel_warning"),
        ) {
          Text(
            text = stringResource(R.string.w35_fresnel_caution),
            style = MaterialTheme.typography.bodySmall,
            color = LabCoral,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
          )
        }
      } else if (uiState.geometry == DiffractionGeometry.OBSTACLE) {
        Text(
          text = stringResource(R.string.w30_obstacle_fraunhofer_note),
          style = MaterialTheme.typography.bodySmall,
          color = LabTextMuted,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(150.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w30_pattern_canvas"),
      ) {
        val padL = 12.dp.toPx()
        val padR = 12.dp.toPx()
        val padT = 14.dp.toPx()
        val padB = 18.dp.toPx()
        val plotW = size.width - padL - padR
        val plotH = size.height - padT - padB
        val baseY = padT + plotH

        fun xForAngle(rad: Double): Float {
          val frac = ((rad + maxAngleRad) / (2.0 * maxAngleRad)).toFloat()
          return padL + frac * plotW
        }

        fun yForNorm(norm: Double): Float = baseY - (norm.toFloat().coerceIn(0f, 1f) * plotH)

        // Grid
        for (i in 0..4) {
          val gy = padT + plotH * (i / 4f)
          drawLine(GridMinorColor, Offset(padL, gy), Offset(size.width - padR, gy), strokeWidth = 1f)
        }
        val centerX = xForAngle(0.0)
        drawLine(GridMajorColor, Offset(centerX, padT), Offset(centerX, baseY), strokeWidth = 1.2f)
        drawLine(GridMajorColor, Offset(padL, baseY), Offset(size.width - padR, baseY), strokeWidth = 1.2f)

        // Secondary dashed curve: envelope (double slit), two-source sum (circular), or reference (single slit)
        secondaryPath.reset()
        when (uiState.geometry) {
          DiffractionGeometry.DOUBLE_SLIT -> {
            samples.forEachIndexed { idx, s ->
              val x = xForAngle(s.angleRad)
              val y = yForNorm(s.envelopeIntensity)
              if (idx == 0) secondaryPath.moveTo(x, y) else secondaryPath.lineTo(x, y)
            }
            drawPath(secondaryPath, LabAmberSoft.copy(alpha = 0.9f), style = Stroke(width = 1.9.dp.toPx(), pathEffect = dash))
          }
          DiffractionGeometry.CIRCULAR_APERTURE -> {
            val maxTwo = samples.maxOfOrNull { it.twoSourceSumIntensity }?.coerceAtLeast(1.0) ?: 1.0
            samples.forEachIndexed { idx, s ->
              val x = xForAngle(s.angleRad)
              val y = yForNorm(s.twoSourceSumIntensity / maxTwo)
              if (idx == 0) secondaryPath.moveTo(x, y) else secondaryPath.lineTo(x, y)
            }
            drawPath(secondaryPath, LabEmerald.copy(alpha = 0.92f), style = Stroke(width = 2.0.dp.toPx(), pathEffect = dash))
          }
          else -> {
            if (uiState.showComparison) {
              refSamples.forEachIndexed { idx, s ->
                val x = xForAngle(s.angleRad)
                val y = yForNorm(s.normalizedIntensity)
                if (idx == 0) secondaryPath.moveTo(x, y) else secondaryPath.lineTo(x, y)
              }
              drawPath(secondaryPath, LabAmberSoft.copy(alpha = 0.85f), style = Stroke(width = 2.dp.toPx(), pathEffect = dash, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
          }
        }

        // Primary curve + area fill
        primaryPath.reset()
        fillPath.reset()
        samples.forEachIndexed { idx, s ->
          val x = xForAngle(s.angleRad)
          val y = yForNorm(s.normalizedIntensity)
          if (idx == 0) {
            primaryPath.moveTo(x, y)
            fillPath.moveTo(x, baseY)
            fillPath.lineTo(x, y)
          } else {
            primaryPath.lineTo(x, y)
            fillPath.lineTo(x, y)
          }
        }
        fillPath.lineTo(padL + plotW, baseY)
        fillPath.close()
        drawPath(fillPath, LabCyan.copy(alpha = 0.16f))
        drawPath(primaryPath, LabCyan, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Central maximum dot
        drawCircle(LabEmerald, radius = 3.8.dp.toPx(), center = Offset(centerX, yForNorm(1.0)))

        // Geometry-specific markers
        val p = controller.engine.parameters
        when (uiState.geometry) {
          DiffractionGeometry.DOUBLE_SLIT -> {
            for (m in uiState.accessibleInterferenceOrders.take(8)) {
              val thetaM = p.interferenceMaximumAngleRad(m) ?: continue
              if (thetaM > maxAngleRad) continue
              if (p.isOrderMissing(m)) {
                // Missing-order hollow amber ring marker on baseline
                drawCircle(LabAmberSoft, radius = 4.6.dp.toPx(), center = Offset(xForAngle(thetaM), baseY), style = Stroke(width = 1.8.dp.toPx()))
                drawCircle(LabAmberSoft, radius = 4.6.dp.toPx(), center = Offset(xForAngle(-thetaM), baseY), style = Stroke(width = 1.8.dp.toPx()))
              } else {
                val envY = yForNorm(controller.engine.doubleSlitEnvelopeAtAngle(thetaM))
                drawCircle(LabEmerald, radius = 2.8.dp.toPx(), center = Offset(xForAngle(thetaM), envY))
                drawCircle(LabEmerald, radius = 2.8.dp.toPx(), center = Offset(xForAngle(-thetaM), envY))
              }
            }
            for (m in uiState.accessibleMinimaOrders.take(3)) {
              val thetaE = p.minimumAngleRad(m) ?: continue
              if (thetaE <= maxAngleRad) {
                drawCircle(LabCoral, radius = 3.2.dp.toPx(), center = Offset(xForAngle(thetaE), baseY))
                drawCircle(LabCoral, radius = 3.2.dp.toPx(), center = Offset(xForAngle(-thetaE), baseY))
              }
            }
          }
          DiffractionGeometry.CIRCULAR_APERTURE -> {
            p.firstAiryDarkRingAngleRad?.let { theta1 ->
              if (theta1 <= maxAngleRad) {
                drawCircle(LabCoral, radius = 3.8.dp.toPx(), center = Offset(xForAngle(theta1), baseY))
                drawCircle(LabCoral, radius = 3.8.dp.toPx(), center = Offset(xForAngle(-theta1), baseY))
              }
            }
          }
          else -> {
            for (m in uiState.accessibleMinimaOrders.take(4)) {
              val thetaM = p.minimumAngleRad(m) ?: continue
              if (thetaM <= maxAngleRad) {
                drawCircle(LabCoral, radius = 3.2.dp.toPx(), center = Offset(xForAngle(thetaM), baseY))
                drawCircle(LabCoral, radius = 3.2.dp.toPx(), center = Offset(xForAngle(-thetaM), baseY))
              }
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("−85°", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextMuted)
        Text("0° (Central max)", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabEmerald)
        Text("+85°", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextMuted)
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        when (uiState.geometry) {
          DiffractionGeometry.DOUBLE_SLIT -> {
            W30LegendDot(LabCyan, "cos²α·sinc²β")
            W30LegendDot(LabAmberSoft, "sinc²β / Missing")
            W30LegendDot(LabEmerald, "Fringes")
            W30LegendDot(LabCoral, "Env min")
          }
          DiffractionGeometry.CIRCULAR_APERTURE -> {
            W30LegendDot(LabCyan, "Single Airy")
            W30LegendDot(LabEmerald, "2-source sum")
            W30LegendDot(LabCoral, "1st dark ring")
          }
          else -> {
            W30LegendDot(LabCyan, "I(θ)/I₀ primary")
            if (uiState.showComparison) {
              W30LegendDot(LabAmberSoft, "Ref (${uiState.referenceOption.label})")
            }
            W30LegendDot(LabCoral, "Minima mλ")
          }
        }
      }
    }
  }
}

@Composable
private fun W30LegendDot(color: Color, label: String) {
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
