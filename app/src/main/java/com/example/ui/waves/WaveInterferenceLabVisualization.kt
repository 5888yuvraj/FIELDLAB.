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
import com.example.physics.waves.InterferenceClassification
import com.example.physics.waves.WaveInterferenceEngine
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
import kotlin.math.hypot
import kotlin.math.sin

private const val INT_COLS = 36
private const val INT_ROWS = 22
private const val FIELD_WIDTH_M = 9.0
private const val FIELD_HALF_HEIGHT_M = 3.4

/** Precomputed distances `(r₁, r₂)` to keep 2D two-source interference animation at 60fps. */
private class TwoSourceGrid(
  val r1: FloatArray,
  val r2: FloatArray,
)

private fun buildTwoSourceGrid(separationM: Double): TwoSourceGrid {
  val total = INT_COLS * INT_ROWS
  val r1 = FloatArray(total)
  val r2 = FloatArray(total)
  val halfD = separationM * 0.5
  val dx = FIELD_WIDTH_M / INT_COLS
  val dy = (2.0 * FIELD_HALF_HEIGHT_M) / INT_ROWS
  for (row in 0 until INT_ROWS) {
    val y = -FIELD_HALF_HEIGHT_M + (row + 0.5) * dy
    for (col in 0 until INT_COLS) {
      val x = (col + 0.5) * dx
      val idx = row * INT_COLS + col
      r1[idx] = hypot(x, y + halfD).toFloat()
      r2[idx] = hypot(x, y - halfD).toFloat()
    }
  }
  return TwoSourceGrid(r1, r2)
}

/**
 * Animated 2D two-source interference canvas with expanding wavefront rings, live
 * constructive/destructive field, probe rays `r₁` and `r₂`, and incoherent contrast mode.
 */
@Composable
fun WaveInterferenceLabWavefrontCard(
  controller: WaveInterferenceLabController,
  uiState: WaveInterferenceLabUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w32_wavefront_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val grid = remember(uiState.sourceSeparationM) {
    buildTwoSourceGrid(uiState.sourceSeparationM)
  }

  val statusColor = when {
    !uiState.isCoherent -> LabAmberSoft
    uiState.probeEvaluation.classification == InterferenceClassification.CONSTRUCTIVE -> LabEmerald
    uiState.probeEvaluation.classification == InterferenceClassification.DESTRUCTIVE -> LabCoral
    else -> LabCyan
  }
  val statusText = when {
    !uiState.isCoherent -> "Incoherent (I₁+I₂)"
    uiState.driftPhaseOverTime -> "Drifting φ(t)"
    else -> uiState.probeEvaluation.classification.label
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w32_wavefront_canvas_card"),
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
          text = stringResource(R.string.w32_title_two_source),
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
            text = statusText,
            style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
            color = statusColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(216.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w32_wavefront_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        @Suppress("UNUSED_EXPRESSION")
        tick

        val w = size.width
        val h = size.height
        val srcX = 24.dp.toPx()
        val fieldW = w - srcX
        val halfH = h * 0.5f
        val pxPerMX = fieldW / FIELD_WIDTH_M.toFloat()
        val pxPerMY = h / (2f * FIELD_HALF_HEIGHT_M.toFloat())

        val p = controller.engine.parameters
        val t = controller.engine.timeSeconds
        val k = p.waveNumberRadPerM.toFloat()
        val wt = (p.angularFrequencyRadPerS * t).toFloat()
        val effPhase = controller.engine.effectiveRelativePhaseRad(t).toFloat()
        val a1 = p.amplitude1M.toFloat()
        val a2 = p.amplitude2M.toFloat()
        val maxAmp = (a1 + a2).coerceAtLeast(1e-4f)

        val cellW = fieldW / INT_COLS
        val cellH = h / INT_ROWS

        // Render live 2D interference field
        for (row in 0 until INT_ROWS) {
          val top = row * cellH
          for (col in 0 until INT_COLS) {
            val idx = row * INT_COLS + col
            val r1 = grid.r1[idx]
            val r2 = grid.r2[idx]
            val cellColor = if (p.isCoherent) {
              val ySum = a1 * sin(k * r1 - wt) + a2 * sin(k * r2 - wt + effPhase)
              val norm = (ySum / maxAmp).coerceIn(-1f, 1f)
              if (norm >= 0f) {
                LabCyan.copy(alpha = 0.05f + 0.68f * norm)
              } else {
                LabViolet.copy(alpha = 0.05f + 0.42f * abs(norm))
              }
            } else {
              // Incoherent: flat intensity baseline I₁ + I₂, no stable nodal bands
              val flat = (p.incoherentIntensity / p.maxIntensity.coerceAtLeast(1e-4)).toFloat().coerceIn(0f, 1f)
              LabAmberSoft.copy(alpha = 0.14f + 0.30f * flat)
            }
            drawRect(
              color = cellColor,
              topLeft = Offset(srcX + col * cellW, top),
              size = Size(cellW + 0.6f, cellH + 0.6f),
            )
          }
        }

        // Subtle expanding circular wavefront rings from S₁ and S₂
        val s1Y = halfH + (p.sourceSeparationM.toFloat() * 0.5f) * pxPerMY
        val s2Y = halfH - (p.sourceSeparationM.toFloat() * 0.5f) * pxPerMY
        val lambda = p.wavelengthM.toFloat()
        val shift = ((p.frequencyHz * t) % 1.0).toFloat() * lambda
        val phaseRingShift = if (p.isCoherent) ((effPhase / (2f * PI.toFloat())) % 1f) * lambda else 0f
        clipRect(left = srcX, top = 0f, right = w, bottom = h) {
          val maxR = hypot(fieldW, h)
          if (a1 > 0.01f) {
            var r = shift
            while (r * pxPerMX < maxR) {
              if (r > 0.1f) {
                drawCircle(
                  color = LabCyan.copy(alpha = 0.24f),
                  radius = r * pxPerMX,
                  center = Offset(srcX, s1Y),
                  style = Stroke(width = 1.2f),
                )
              }
              r += lambda
            }
          }
          if (a2 > 0.01f) {
            var r = (shift - phaseRingShift).let { v -> ((v % lambda) + lambda) % lambda }
            while (r * pxPerMX < maxR) {
              if (r > 0.1f) {
                drawCircle(
                  color = LabViolet.copy(alpha = 0.28f),
                  radius = r * pxPerMX,
                  center = Offset(srcX, s2Y),
                  style = Stroke(width = 1.2f),
                )
              }
              r += lambda
            }
          }
        }

        // Probe point P and path rays r₁, r₂
        val probeX = srcX + (p.observationXM.toFloat() * pxPerMX).coerceIn(10f, fieldW - 10f)
        val probeY = halfH - (p.observationYM.toFloat() * pxPerMY).coerceIn(-halfH + 10f, halfH - 10f)
        drawLine(LabCyan.copy(alpha = 0.85f), Offset(srcX, s1Y), Offset(probeX, probeY), strokeWidth = 1.6f, pathEffect = dash)
        drawLine(LabViolet.copy(alpha = 0.85f), Offset(srcX, s2Y), Offset(probeX, probeY), strokeWidth = 1.6f, pathEffect = dash)
        drawCircle(statusColor, radius = 5.5.dp.toPx(), center = Offset(probeX, probeY))
        drawCircle(LabTextPrimary, radius = 5.5.dp.toPx(), center = Offset(probeX, probeY), style = Stroke(width = 1.6f))

        // Sources S₁ & S₂ markers
        drawCircle(LabCyan, radius = 5.dp.toPx(), center = Offset(srcX, s1Y))
        drawCircle(LabViolet, radius = 5.dp.toPx(), center = Offset(srcX, s2Y))
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        W32LegendDot(LabCyan, "Source S₁ (+)")
        W32LegendDot(LabViolet, "Source S₂ (−)")
        W32LegendDot(statusColor, "Probe P (r₁, r₂)")
      }
    }
  }
}

/**
 * Far-field two-source intensity/fringe graph `I(θ) / I_max` over `[-75°, +75°]`,
 * marking maxima (`Δr = mλ`), minima (`Δr = (m+½)λ`), incoherent baseline `I₁+I₂`,
 * and optional reference spacing curve.
 */
@Composable
fun WaveInterferenceLabPatternCard(
  controller: WaveInterferenceLabController,
  uiState: WaveInterferenceLabUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w32_pattern_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
  val fineDash = remember { PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f) }
  val primaryPath = remember { Path() }
  val fillPath = remember { Path() }
  val refPath = remember { Path() }

  val maxAngleRad = WaveInterferenceEngine.DEFAULT_MAX_ANGLE_RAD

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w32_pattern_canvas_card"),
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
          text = stringResource(R.string.w32_section_fringe_graph),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = String.format(Locale.US, "V = %.2f", uiState.fringeVisibility),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = if (uiState.isCoherent && uiState.isEqualAmplitude) LabEmerald else LabAmberSoft,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(145.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w32_pattern_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        @Suppress("UNUSED_EXPRESSION")
        tick

        val padL = 12.dp.toPx()
        val padR = 12.dp.toPx()
        val padT = 14.dp.toPx()
        val padB = 18.dp.toPx()
        val plotW = size.width - padL - padR
        val plotH = size.height - padT - padB
        val baseY = padT + plotH

        val p = controller.engine.parameters
        val t = controller.engine.timeSeconds
        val primarySamples = controller.engine.sampleFarFieldProfile(-maxAngleRad, maxAngleRad, 181, t)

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
        drawLine(GridMajorColor, Offset(xForAngle(0.0), padT), Offset(xForAngle(0.0), baseY), strokeWidth = 1.1f)
        drawLine(GridMajorColor, Offset(padL, baseY), Offset(size.width - padR, baseY), strokeWidth = 1.2f)

        // Incoherent baseline I₁ + I₂
        val incNorm = if (p.maxIntensity > 1e-12) p.incoherentIntensity / p.maxIntensity else 0.0
        val incY = yForNorm(incNorm)
        drawLine(
          color = LabViolet.copy(alpha = 0.85f),
          start = Offset(padL, incY),
          end = Offset(size.width - padR, incY),
          strokeWidth = 1.5f,
          pathEffect = fineDash,
        )

        // Optional reference spacing curve
        if (uiState.showSpacingComparison) {
          val refEngine = WaveInterferenceEngine(uiState.referenceParameters)
          val refSamples = refEngine.sampleFarFieldProfile(-maxAngleRad, maxAngleRad, 181, 0.0)
          refPath.reset()
          refSamples.forEachIndexed { idx, s ->
            val x = xForAngle(s.angleRad)
            val y = yForNorm(s.normalizedIntensity)
            if (idx == 0) refPath.moveTo(x, y) else refPath.lineTo(x, y)
          }
          drawPath(
            path = refPath,
            color = LabAmberSoft.copy(alpha = 0.72f),
            style = Stroke(width = 1.8.dp.toPx(), pathEffect = dash, cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
        }

        // Primary curve + fill
        primaryPath.reset()
        fillPath.reset()
        primarySamples.forEachIndexed { idx, s ->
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

        drawPath(path = fillPath, color = (if (p.isCoherent) LabCyan else LabAmberSoft).copy(alpha = 0.16f))
        drawPath(
          path = primaryPath,
          color = if (p.isCoherent) LabCyan else LabAmberSoft,
          style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // Mark maxima (emerald) and minima (coral) when coherent
        val minNorm = if (p.maxIntensity > 1e-12) p.minIntensity / p.maxIntensity else 0.0
        for (theta in controller.engine.constructiveAnglesRad(maxAngleRad, t)) {
          drawCircle(LabEmerald, radius = 3.2.dp.toPx(), center = Offset(xForAngle(theta), yForNorm(1.0)))
        }
        for (theta in controller.engine.destructiveAnglesRad(maxAngleRad, t)) {
          drawCircle(LabCoral, radius = 3.2.dp.toPx(), center = Offset(xForAngle(theta), yForNorm(minNorm)))
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("−75°", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextMuted)
        Text("0°", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextSecondary)
        Text("+75°", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextMuted)
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        W32LegendDot(LabEmerald, "Max mλ")
        W32LegendDot(LabCoral, "Min (m+½)λ")
        W32LegendDot(LabViolet, "I₁+I₂")
        if (uiState.showSpacingComparison) W32LegendDot(LabAmberSoft, "Ref Δy")
      }
    }
  }
}

@Composable
private fun W32LegendDot(color: Color, label: String) {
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
      fontSize = 9.5.sp,
    )
  }
}
