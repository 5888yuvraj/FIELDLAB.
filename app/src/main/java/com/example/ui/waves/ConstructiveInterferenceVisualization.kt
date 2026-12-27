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
import com.example.physics.waves.ConstructiveAlignmentState
import com.example.physics.waves.ConstructiveInterferenceEngine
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
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

private const val C_COLS = 34
private const val C_ROWS = 20
private const val C_FIELD_W_M = 9.0
private const val C_HALF_H_M = 3.2

private class ConstructiveGrid(val r1: FloatArray, val r2: FloatArray)

private fun buildConstructiveGrid(separationM: Double): ConstructiveGrid {
  val total = C_COLS * C_ROWS
  val r1 = FloatArray(total)
  val r2 = FloatArray(total)
  val halfD = separationM * 0.5
  val dx = C_FIELD_W_M / C_COLS
  val dy = (2.0 * C_HALF_H_M) / C_ROWS
  for (row in 0 until C_ROWS) {
    val y = -C_HALF_H_M + (row + 0.5) * dy
    for (col in 0 until C_COLS) {
      val x = (col + 0.5) * dx
      val idx = row * C_COLS + col
      r1[idx] = hypot(x, y + halfD).toFloat()
      r2[idx] = hypot(x, y - halfD).toFloat()
    }
  }
  return ConstructiveGrid(r1, r2)
}

/**
 * Animated crest-alignment view illustrating why exact in-phase addition yields `Aᵣ = A₁ + A₂`
 * (`2A` when equal amplitudes) while phase slip `δφ` reduces the reinforced peak.
 */
@Composable
fun ConstructiveAlignmentCanvasCard(
  controller: ConstructiveInterferenceController,
  uiState: ConstructiveInterferenceUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w33_alignment_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val fineDash = remember { PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f) }
  val p1Path = remember { Path() }
  val p2Path = remember { Path() }
  val sumPath = remember { Path() }

  val badgeColor = when (uiState.alignmentState) {
    ConstructiveAlignmentState.PERFECT_CONSTRUCTIVE -> LabEmerald
    ConstructiveAlignmentState.PARTIAL_CONSTRUCTIVE -> LabAmberSoft
    ConstructiveAlignmentState.NON_CONSTRUCTIVE,
    ConstructiveAlignmentState.INCOHERENT -> LabCoral
    ConstructiveAlignmentState.ZERO_AMPLITUDE -> LabTextMuted
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w33_alignment_canvas_card"),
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
          text = stringResource(R.string.w33_title_alignment),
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
            text = when (uiState.alignmentState) {
              ConstructiveAlignmentState.PERFECT_CONSTRUCTIVE -> "Exact 2mπ"
              ConstructiveAlignmentState.PARTIAL_CONSTRUCTIVE -> "Partial"
              ConstructiveAlignmentState.NON_CONSTRUCTIVE -> "|δφ| ≥ 90°"
              ConstructiveAlignmentState.INCOHERENT -> "Incoherent"
              ConstructiveAlignmentState.ZERO_AMPLITUDE -> "Zero A"
            },
            style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
            color = badgeColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(148.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w33_alignment_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        @Suppress("UNUSED_EXPRESSION")
        tick

        val padH = 12.dp.toPx()
        val padV = 12.dp.toPx()
        val plotW = size.width - 2f * padH
        val midY = size.height * 0.5f
        val maxScale = (size.height * 0.5f - padV) / 2.0f

        val samples = controller.engine.sampleAlignmentWaveforms(sampleCount = 97, cycles = 2.0)
        val p = controller.engine.parameters

        // Zero axis + theoretical max envelope ±(A₁ + A₂)
        drawLine(GridMajorColor, Offset(padH, midY), Offset(size.width - padH, midY), strokeWidth = 1f)
        val envY = (p.idealMaxAmplitudeM.toFloat().coerceAtMost(2.0f)) * maxScale
        drawLine(LabEmerald.copy(alpha = 0.45f), Offset(padH, midY - envY), Offset(size.width - padH, midY - envY), strokeWidth = 1.2f, pathEffect = fineDash)
        drawLine(LabEmerald.copy(alpha = 0.45f), Offset(padH, midY + envY), Offset(size.width - padH, midY + envY), strokeWidth = 1.2f, pathEffect = fineDash)

        p1Path.reset()
        p2Path.reset()
        sumPath.reset()
        samples.forEachIndexed { idx, s ->
          val x = padH + (s.phaseCycles.toFloat() / 2f) * plotW
          val y1 = midY - s.y1M.toFloat().coerceIn(-2f, 2f) * maxScale
          val y2 = midY - s.y2M.toFloat().coerceIn(-2f, 2f) * maxScale
          val yR = midY - s.resultantM.toFloat().coerceIn(-2f, 2f) * maxScale
          if (idx == 0) {
            p1Path.moveTo(x, y1)
            p2Path.moveTo(x, y2)
            sumPath.moveTo(x, yR)
          } else {
            p1Path.lineTo(x, y1)
            p2Path.lineTo(x, y2)
            sumPath.lineTo(x, yR)
          }
        }

        drawPath(p1Path, color = LabCyan.copy(alpha = 0.8f), style = Stroke(width = 1.8.dp.toPx(), pathEffect = dash, cap = StrokeCap.Round))
        drawPath(p2Path, color = LabViolet.copy(alpha = 0.85f), style = Stroke(width = 1.8.dp.toPx(), pathEffect = fineDash, cap = StrokeCap.Round))
        if (p.isCoherent) {
          drawPath(sumPath, color = badgeColor, style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        W33LegendDot(LabCyan, "Wave 1 (A₁)")
        W33LegendDot(LabViolet, "Wave 2 (A₂)")
        W33LegendDot(badgeColor, "Sum y₁+y₂ (max A₁+A₂)")
      }
    }
  }
}

/**
 * Animated two-source wavefront canvas emphasizing bright constructive reinforcement bands
 * and highlighting the selected order `m` ray (`Δr = mλ`).
 */
@Composable
fun ConstructiveWavefrontCanvasCard(
  controller: ConstructiveInterferenceController,
  uiState: ConstructiveInterferenceUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w33_wavefront_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
  val grid = remember(uiState.sourceSeparationM) {
    buildConstructiveGrid(uiState.sourceSeparationM)
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w33_wavefront_canvas_card"),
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
          text = stringResource(R.string.w33_title_wavefronts),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = String.format(Locale.US, "Order m = %+d  (Δr = %.2f m)", uiState.targetOrderM, uiState.targetPathDifferenceM),
          style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
          color = LabEmerald,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(175.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w33_wavefront_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        @Suppress("UNUSED_EXPRESSION")
        tick

        val w = size.width
        val h = size.height
        val srcX = 22.dp.toPx()
        val fieldW = w - srcX
        val halfH = h * 0.5f
        val pxPerMX = fieldW / C_FIELD_W_M.toFloat()
        val pxPerMY = h / (2f * C_HALF_H_M.toFloat())

        val p = controller.engine.parameters
        val t = controller.engine.timeSeconds
        val k = (2.0 * PI / p.wavelengthM).toFloat()
        val wt = (2.0 * PI * p.frequencyHz * t).toFloat()
        val a1 = p.amplitude1M.toFloat()
        val a2 = p.amplitude2M.toFloat()
        val maxAmp = (a1 + a2).coerceAtLeast(1e-4f)
        val cellW = fieldW / C_COLS
        val cellH = h / C_ROWS

        // Highlight reinforcing bright regions
        for (row in 0 until C_ROWS) {
          val top = row * cellH
          for (col in 0 until C_COLS) {
            val idx = row * C_COLS + col
            val color = if (p.isCoherent) {
              val y = a1 * sin(k * grid.r1[idx] - wt) + a2 * sin(k * grid.r2[idx] - wt + p.wrappedPhaseErrorRad.toFloat())
              val pos = (y / maxAmp).coerceIn(0f, 1f)
              LabEmerald.copy(alpha = 0.03f + 0.65f * pos * pos)
            } else {
              LabAmberSoft.copy(alpha = 0.22f)
            }
            drawRect(color = color, topLeft = Offset(srcX + col * cellW, top), size = Size(cellW + 0.6f, cellH + 0.6f))
          }
        }

        val s1Y = halfH + (p.sourceSeparationM.toFloat() * 0.5f) * pxPerMY
        val s2Y = halfH - (p.sourceSeparationM.toFloat() * 0.5f) * pxPerMY

        // Subtle bright-fringe rays for accessible orders
        clipRect(left = srcX, top = 0f, right = w, bottom = h) {
          for (fringe in uiState.brightFringes) {
            val isTarget = fringe.orderM == p.targetOrderM
            val dy = fieldW * tan(fringe.angleRad).toFloat()
            drawLine(
              color = if (isTarget) LabEmerald else LabCyan.copy(alpha = 0.42f),
              start = Offset(srcX, halfH),
              end = Offset(w, halfH - dy),
              strokeWidth = if (isTarget) 2.2f else 1.2f,
              pathEffect = if (isTarget) null else dash,
            )
          }
        }

        drawCircle(LabCyan, radius = 5.dp.toPx(), center = Offset(srcX, s1Y))
        drawCircle(LabViolet, radius = 5.dp.toPx(), center = Offset(srcX, s2Y))
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        W33LegendDot(LabEmerald, "Selected max (m=${uiState.targetOrderM})")
        W33LegendDot(LabCyan, "Other maxima (mλ)")
      }
    }
  }
}

/**
 * Dual quantitative card: far-field bright-fringe graph with marked maxima AND phase-error
 * response curve `I(δφ)/I_max` tracking the live alignment slider.
 */
@Composable
fun ConstructivePatternAndResponseCard(
  controller: ConstructiveInterferenceController,
  uiState: ConstructiveInterferenceUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w33_pattern_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
  val fineDash = remember { PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f) }
  val fringePath = remember { Path() }
  val refPath = remember { Path() }
  val respPath = remember { Path() }
  val maxAngleRad = 75.0 * PI / 180.0

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w33_pattern_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.w33_section_bright_graph),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.SemiBold,
      )

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(126.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w33_pattern_canvas"),
      ) {
        val padL = 12.dp.toPx()
        val padR = 12.dp.toPx()
        val padT = 12.dp.toPx()
        val padB = 14.dp.toPx()
        val plotW = size.width - padL - padR
        val plotH = size.height - padT - padB
        val baseY = padT + plotH

        fun xForAngle(rad: Double): Float = padL + (((rad + maxAngleRad) / (2.0 * maxAngleRad)).toFloat() * plotW)
        fun yForNorm(norm: Double): Float = baseY - (norm.toFloat().coerceIn(0f, 1f) * plotH)

        drawLine(GridMinorColor, Offset(padL, padT + plotH * 0.5f), Offset(size.width - padR, padT + plotH * 0.5f), strokeWidth = 1f)
        drawLine(GridMajorColor, Offset(padL, baseY), Offset(size.width - padR, baseY), strokeWidth = 1.2f)

        // Incoherent baseline
        val p = controller.engine.parameters
        val incNorm = if (p.idealMaxIntensity > 1e-12) p.incoherentBaselineIntensity / p.idealMaxIntensity else 0.0
        drawLine(LabViolet.copy(alpha = 0.8f), Offset(padL, yForNorm(incNorm)), Offset(size.width - padR, yForNorm(incNorm)), strokeWidth = 1.4f, pathEffect = fineDash)

        // Reference spacing curve
        if (uiState.showComparison) {
          val refEngine = ConstructiveInterferenceEngine(uiState.referenceParameters).delegateInterferenceEngine()
          val refSamples = refEngine.sampleFarFieldProfile(-maxAngleRad, maxAngleRad, 161, 0.0)
          refPath.reset()
          refSamples.forEachIndexed { idx, s ->
            val x = xForAngle(s.angleRad)
            val y = yForNorm(s.normalizedIntensity)
            if (idx == 0) refPath.moveTo(x, y) else refPath.lineTo(x, y)
          }
          drawPath(refPath, color = LabAmberSoft.copy(alpha = 0.72f), style = Stroke(width = 1.8.dp.toPx(), pathEffect = dash))
        }

        // Primary curve
        val samples = controller.engine.delegateInterferenceEngine().sampleFarFieldProfile(-maxAngleRad, maxAngleRad, 161, 0.0)
        fringePath.reset()
        samples.forEachIndexed { idx, s ->
          val x = xForAngle(s.angleRad)
          val y = yForNorm(s.normalizedIntensity)
          if (idx == 0) fringePath.moveTo(x, y) else fringePath.lineTo(x, y)
        }
        drawPath(fringePath, color = if (p.isCoherent) LabCyan else LabAmberSoft, style = Stroke(width = 2.3.dp.toPx()))

        // Mark bright maxima (highlight selected order)
        for (fringe in uiState.brightFringes) {
          val isSel = fringe.orderM == p.targetOrderM
          drawCircle(
            color = if (isSel) LabEmerald else LabCyan,
            radius = if (isSel) 4.8.dp.toPx() else 3.dp.toPx(),
            center = Offset(xForAngle(fringe.angleRad), yForNorm(1.0)),
          )
        }
      }

      Text(
        text = stringResource(R.string.w33_section_phase_response),
        style = MaterialTheme.typography.labelSmall,
        color = LabTextSecondary,
      )

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(78.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .testTag("w33_phase_response_canvas"),
      ) {
        val padL = 12.dp.toPx()
        val padR = 12.dp.toPx()
        val padT = 10.dp.toPx()
        val padB = 10.dp.toPx()
        val plotW = size.width - padL - padR
        val plotH = size.height - padT - padB
        val baseY = padT + plotH

        fun xForDeg(deg: Double): Float = padL + (((deg + 180.0) / 360.0).toFloat() * plotW)
        fun yForNorm(norm: Double): Float = baseY - (norm.toFloat().coerceIn(0f, 1f) * plotH)

        drawLine(GridMajorColor, Offset(xForDeg(0.0), padT), Offset(xForDeg(0.0), baseY), strokeWidth = 1f)
        val resp = controller.engine.samplePhaseResponseCurve(97)
        respPath.reset()
        resp.forEachIndexed { idx, s ->
          val x = xForDeg(s.phaseErrorDeg)
          val y = yForNorm(s.normalizedIntensity)
          if (idx == 0) respPath.moveTo(x, y) else respPath.lineTo(x, y)
        }
        drawPath(respPath, color = LabEmerald, style = Stroke(width = 2.dp.toPx()))

        val curDeg = uiState.wrappedPhaseErrorDeg
        val curNorm = if (uiState.idealMaxIntensity > 1e-12) uiState.actualIntensity / uiState.idealMaxIntensity else 0.0
        drawCircle(
          color = LabAmberSoft,
          radius = 4.6.dp.toPx(),
          center = Offset(xForDeg(curDeg), yForNorm(curNorm)),
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("−180°", style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
        Text("0° (4I₀ peak)", style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabEmerald)
        Text("+180°", style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
      }
    }
  }
}

@Composable
private fun W33LegendDot(color: Color, label: String) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary, fontSize = 9.5.sp)
  }
}
