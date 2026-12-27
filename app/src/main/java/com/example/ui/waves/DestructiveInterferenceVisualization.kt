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
import com.example.physics.waves.DestructiveCancellationState
import com.example.physics.waves.DestructiveInterferenceEngine
import com.example.physics.waves.DestructiveInterferenceParameters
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
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

private const val D_COLS = 34
private const val D_ROWS = 20
private const val D_FIELD_W_M = 9.0
private const val D_HALF_H_M = 3.2

private class DestructiveGrid(val r1: FloatArray, val r2: FloatArray)

private fun buildDestructiveGrid(separationM: Double): DestructiveGrid {
  val total = D_COLS * D_ROWS
  val r1 = FloatArray(total)
  val r2 = FloatArray(total)
  val halfD = separationM * 0.5
  val dx = D_FIELD_W_M / D_COLS
  val dy = (2.0 * D_HALF_H_M) / D_ROWS
  for (row in 0 until D_ROWS) {
    val y = -D_HALF_H_M + (row + 0.5) * dy
    for (col in 0 until D_COLS) {
      val x = (col + 0.5) * dx
      val idx = row * D_COLS + col
      r1[idx] = hypot(x, y + halfD).toFloat()
      r2[idx] = hypot(x, y - halfD).toFloat()
    }
  }
  return DestructiveGrid(r1, r2)
}

/**
 * Animated crest-trough opposition waveform plot illustrating complete cancellation (`Aᵣ = 0`)
 * for equal amplitudes vs residual wave (`|A₁ − A₂|`) for unequal amplitudes or phase slip.
 */
@Composable
fun DestructiveOppositionCanvasCard(
  controller: DestructiveInterferenceController,
  uiState: DestructiveInterferenceUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w34_opposition_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val fineDash = remember { PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f) }
  val p1Path = remember { Path() }
  val p2Path = remember { Path() }
  val sumPath = remember { Path() }

  val badgeColor = when (uiState.cancellationState) {
    DestructiveCancellationState.COMPLETE_CANCELLATION -> LabEmerald
    DestructiveCancellationState.RESIDUAL_OPPOSITE_PHASE,
    DestructiveCancellationState.PARTIAL_DESTRUCTIVE -> LabAmberSoft
    DestructiveCancellationState.NON_DESTRUCTIVE,
    DestructiveCancellationState.INCOHERENT -> LabCoral
    DestructiveCancellationState.ZERO_AMPLITUDE -> LabTextMuted
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w34_opposition_canvas_card"),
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
          text = stringResource(R.string.w34_title_opposition),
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
            text = when (uiState.cancellationState) {
              DestructiveCancellationState.COMPLETE_CANCELLATION -> "Null (Aᵣ=0)"
              DestructiveCancellationState.RESIDUAL_OPPOSITE_PHASE -> "Residual |A₁−A₂|"
              DestructiveCancellationState.PARTIAL_DESTRUCTIVE -> "Partial"
              DestructiveCancellationState.NON_DESTRUCTIVE -> "|δφ| ≥ 90°"
              DestructiveCancellationState.INCOHERENT -> "Incoherent"
              DestructiveCancellationState.ZERO_AMPLITUDE -> "Zero A"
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
          .testTag("w34_opposition_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        @Suppress("UNUSED_EXPRESSION")
        tick

        val padH = 12.dp.toPx()
        val padV = 12.dp.toPx()
        val plotW = size.width - 2f * padH
        val midY = size.height * 0.5f
        val maxScale = (size.height * 0.5f - padV) / 1.8f

        val samples = controller.engine.sampleOppositionWaveforms(sampleCount = 97, cycles = 2.0)
        val p = controller.engine.parameters

        drawLine(GridMajorColor, Offset(padH, midY), Offset(size.width - padH, midY), strokeWidth = 1f)
        // Residual envelope ±|A₁ - A₂| when non-zero
        if (p.idealMinResidualAmplitudeM > 0.01) {
          val resY = p.idealMinResidualAmplitudeM.toFloat().coerceAtMost(1.8f) * maxScale
          drawLine(LabAmberSoft.copy(alpha = 0.5f), Offset(padH, midY - resY), Offset(size.width - padH, midY - resY), strokeWidth = 1.2f, pathEffect = fineDash)
          drawLine(LabAmberSoft.copy(alpha = 0.5f), Offset(padH, midY + resY), Offset(size.width - padH, midY + resY), strokeWidth = 1.2f, pathEffect = fineDash)
        }

        p1Path.reset()
        p2Path.reset()
        sumPath.reset()
        samples.forEachIndexed { idx, s ->
          val x = padH + (s.phaseCycles.toFloat() / 2f) * plotW
          val y1 = midY - s.y1M.toFloat().coerceIn(-1.8f, 1.8f) * maxScale
          val y2 = midY - s.y2M.toFloat().coerceIn(-1.8f, 1.8f) * maxScale
          val yR = midY - s.resultantM.toFloat().coerceIn(-1.8f, 1.8f) * maxScale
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

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        W34LegendDot(LabCyan, "Wave 1 (A₁)")
        W34LegendDot(LabViolet, "Wave 2 (A₂)")
        W34LegendDot(badgeColor, "Residual y₁+y₂")
      }
    }
  }
}

/**
 * Animated two-source wavefront canvas highlighting dark nodal cancellation bands
 * and the selected dark-fringe order `m` ray (`Δr = (m + ½)λ`).
 */
@Composable
fun DestructiveWavefrontCanvasCard(
  controller: DestructiveInterferenceController,
  uiState: DestructiveInterferenceUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w34_wavefront_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
  val grid = remember(uiState.sourceSeparationM) {
    buildDestructiveGrid(uiState.sourceSeparationM)
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w34_wavefront_canvas_card"),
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
          text = stringResource(R.string.w34_title_wavefronts),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = String.format(Locale.US, "Dark m=%+d (Δr=%.2f m)", uiState.targetOrderM, uiState.targetPathDifferenceM),
          style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
          color = LabCoral,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(175.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w34_wavefront_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        @Suppress("UNUSED_EXPRESSION")
        tick

        val w = size.width
        val h = size.height
        val srcX = 22.dp.toPx()
        val fieldW = w - srcX
        val halfH = h * 0.5f
        val pxPerMY = h / (2f * C_HALF_H_SAFE)

        val p = controller.engine.parameters
        val t = controller.engine.timeSeconds
        val k = (2.0 * PI / p.wavelengthM).toFloat()
        val wt = (2.0 * PI * p.frequencyHz * t).toFloat()
        val phaseShift = (PI + p.wrappedDeviationRad).toFloat()
        val a1 = p.amplitude1M.toFloat()
        val a2 = p.amplitude2M.toFloat()
        val maxAmp = (a1 + a2).coerceAtLeast(1e-4f)
        val cellW = fieldW / D_COLS
        val cellH = h / D_ROWS

        for (row in 0 until D_ROWS) {
          val top = row * cellH
          for (col in 0 until D_COLS) {
            val idx = row * D_COLS + col
            val color = if (p.isCoherent) {
              val y = a1 * sin(k * grid.r1[idx] - wt) + a2 * sin(k * grid.r2[idx] - wt + phaseShift)
              val mag = abs(y / maxAmp).coerceIn(0f, 1f)
              LabCyan.copy(alpha = 0.04f + 0.62f * mag)
            } else {
              LabAmberSoft.copy(alpha = 0.20f)
            }
            drawRect(color = color, topLeft = Offset(srcX + col * cellW, top), size = Size(cellW + 0.6f, cellH + 0.6f))
          }
        }

        // Nodal dark-fringe rays
        clipRect(left = srcX, top = 0f, right = w, bottom = h) {
          for (fringe in uiState.darkFringes) {
            val isSel = fringe.orderM == p.targetOrderM
            val dy = fieldW * tan(fringe.angleRad).toFloat()
            drawLine(
              color = if (isSel) LabCoral else LabCoral.copy(alpha = 0.45f),
              start = Offset(srcX, halfH),
              end = Offset(w, halfH - dy),
              strokeWidth = if (isSel) 2.2f else 1.2f,
              pathEffect = if (isSel) null else dash,
            )
          }
        }

        val s1Y = halfH + (p.sourceSeparationM.toFloat() * 0.5f) * pxPerMY
        val s2Y = halfH - (p.sourceSeparationM.toFloat() * 0.5f) * pxPerMY
        drawCircle(LabCyan, radius = 5.dp.toPx(), center = Offset(srcX, s1Y))
        drawCircle(LabViolet, radius = 5.dp.toPx(), center = Offset(srcX, s2Y))
      }

      // Live cancellation-depth indicator bar
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = LabSurfaceContainer,
        border = BorderStroke(1.dp, LabBorderSubtle),
        modifier = Modifier.fillMaxWidth().testTag("w34_depth_bar"),
      ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Intensity cancellation depth", style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
            Text(
              String.format(Locale.US, "%.0f%%", uiState.intensityCancellationDepth * 100.0),
              style = MonoReadoutStyle.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
              color = if (uiState.intensityCancellationDepth >= 0.99) LabEmerald else LabAmberSoft,
            )
          }
          Box(
            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(999.dp)).background(LabSurfaceElevated),
          ) {
            Box(
              modifier = Modifier
                .fillMaxWidth(uiState.intensityCancellationDepth.toFloat().coerceIn(0f, 1f))
                .height(7.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (uiState.intensityCancellationDepth >= 0.99) LabEmerald else LabAmberSoft),
            )
          }
        }
      }
    }
  }
}

private const val C_HALF_H_SAFE = D_HALF_H_M.toFloat()

/**
 * Dual quantitative card: far-field intensity graph with marked minima and optional equal-amplitude
 * reference curve (showing why unequal amplitudes leave a nonzero residual floor!), plus the
 * phase-deviation response curve centered at exact opposition.
 */
@Composable
fun DestructivePatternAndResponseCard(
  controller: DestructiveInterferenceController,
  uiState: DestructiveInterferenceUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w34_pattern_canvas)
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
    modifier = modifier.fillMaxWidth().testTag("w34_pattern_card"),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = stringResource(R.string.w34_section_dark_graph),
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
          .testTag("w34_pattern_canvas"),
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

        val p = controller.engine.parameters
        // Highlight residual intensity floor when unequal amplitudes
        val minNorm = if (p.maxPossibleIntensity > 1e-12) p.idealMinIntensity / p.maxPossibleIntensity else 0.0
        if (minNorm > 0.005) {
          drawRect(
            color = LabAmberSoft.copy(alpha = 0.14f),
            topLeft = Offset(padL, yForNorm(minNorm)),
            size = Size(plotW, baseY - yForNorm(minNorm)),
          )
        }

        // Equal-amplitude complete-null comparison curve
        if (uiState.showEqualComparison && !p.isEqualAmplitude) {
          val avgA = (p.amplitude1M + p.amplitude2M) * 0.5
          val eqParams = DestructiveInterferenceParameters(
            wavelengthM = p.wavelengthM,
            sourceSeparationM = p.sourceSeparationM,
            screenDistanceM = p.screenDistanceM,
            amplitude1M = avgA,
            amplitude2M = avgA,
            phaseDeviationDeg = 0.0,
          )
          val eqSamples = DestructiveInterferenceEngine(eqParams).delegateInterferenceEngine()
            .sampleFarFieldProfile(-maxAngleRad, maxAngleRad, 161, 0.0)
          refPath.reset()
          eqSamples.forEachIndexed { idx, s ->
            val x = xForAngle(s.angleRad)
            val y = yForNorm(s.normalizedIntensity)
            if (idx == 0) refPath.moveTo(x, y) else refPath.lineTo(x, y)
          }
          drawPath(refPath, color = LabEmerald.copy(alpha = 0.65f), style = Stroke(width = 1.6.dp.toPx(), pathEffect = dash))
        }

        val samples = controller.engine.delegateInterferenceEngine().sampleFarFieldProfile(-maxAngleRad, maxAngleRad, 161, 0.0)
        fringePath.reset()
        samples.forEachIndexed { idx, s ->
          val x = xForAngle(s.angleRad)
          val y = yForNorm(s.normalizedIntensity)
          if (idx == 0) fringePath.moveTo(x, y) else fringePath.lineTo(x, y)
        }
        drawPath(fringePath, color = if (p.isCoherent) LabCyan else LabAmberSoft, style = Stroke(width = 2.3.dp.toPx()))

        // Mark minima (coral; selected dark fringe larger)
        for (fringe in uiState.darkFringes) {
          val isSel = fringe.orderM == p.targetOrderM
          drawCircle(
            color = if (isSel) LabCoral else LabAmberSoft,
            radius = if (isSel) 4.8.dp.toPx() else 3.dp.toPx(),
            center = Offset(xForAngle(fringe.angleRad), yForNorm(minNorm)),
          )
        }
      }

      Text(stringResource(R.string.w34_section_phase_response), style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(78.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .testTag("w34_phase_response_canvas"),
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
        val resp = controller.engine.sampleOppositionResponseCurve(97)
        respPath.reset()
        resp.forEachIndexed { idx, s ->
          val x = xForDeg(s.phaseErrorDeg)
          val y = yForNorm(s.normalizedIntensity)
          if (idx == 0) respPath.moveTo(x, y) else respPath.lineTo(x, y)
        }
        drawPath(respPath, color = LabCoral, style = Stroke(width = 2.dp.toPx()))

        val curNorm = if (uiState.maxPossibleIntensity > 1e-12) uiState.actualIntensity / uiState.maxPossibleIntensity else 0.0
        drawCircle(color = LabAmberSoft, radius = 4.6.dp.toPx(), center = Offset(xForDeg(uiState.wrappedDeviationDeg), yForNorm(curNorm)))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("−180°", style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
        Text("0° (Exact opposition)", style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabCoral)
        Text("+180°", style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
      }
    }
  }
}

@Composable
private fun W34LegendDot(color: Color, label: String) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary, fontSize = 9.5.sp)
  }
}
