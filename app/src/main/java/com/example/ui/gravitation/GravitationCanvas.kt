package com.example.ui.gravitation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.physics.gravitation.GravitationalFieldEval
import com.example.physics.gravitation.TwoBodyGravityEval
import com.example.physics.gravitation.UniversalGravitationEval
import com.example.ui.designsystem.LabTokens
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val GravDash = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f)
private val GravCyan = Color(0xFF38BDF8)
private val GravAmber = Color(0xFFF59E0B)
private val GravGreen = Color(0xFF34D399)

/**
 * Precision dark-instrument Canvas renderer for `G1–G3`.
 * Renders strictly pre-computed [GravitationLabEngine] DTOs without duplicating physics formulas.
 */
@Composable
fun GravitationStageCanvas(
  mode: GravitationMode,
  snapshot: GravitationDisplaySnapshot,
  accentColor: Color,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val tm = rememberTextMeasurer()

  if (snapshot.errorMessage != null) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(colors.surfaceContainer.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
        .border(1.dp, colors.error.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
        .padding(LabTokens.spacing.md)
        .testTag("grav_error_panel"),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
      ) {
        Text(
          text = "INVALID INPUT",
          style = LabTokens.typography.microLabel,
          color = colors.error,
        )
        Text(
          text = snapshot.errorMessage,
          style = LabTokens.typography.bodySecondary,
          color = colors.textSecondary,
        )
      }
    }
    return
  }

  val gridColor = colors.borderSubtle.copy(alpha = 0.4f)
  val axisColor = colors.textMuted.copy(alpha = 0.72f)
  val labelColor = colors.textPrimary

  Box(modifier = modifier.fillMaxSize()) {
    Canvas(
      modifier = Modifier
        .fillMaxSize()
        .semantics { this.contentDescription = contentDescription }
        .testTag("grav_stage_canvas"),
    ) {
      drawGravGrid(gridColor)
      when (val payload = snapshot.payload) {
        is GravitationVisualPayload.Universal ->
          drawUniversalLaw(payload.eval, accentColor, axisColor, labelColor, tm)
        is GravitationVisualPayload.TwoBody ->
          drawTwoBodyForce(payload.eval, accentColor, axisColor, labelColor, tm)
        is GravitationVisualPayload.Field ->
          drawFieldMap(payload.eval, accentColor, axisColor, labelColor, tm)
        null -> Unit
        else -> {
          if (!drawGravFieldExtension(payload, accentColor, axisColor, labelColor, tm) &&
            !drawGravOrbitalExtension(payload, accentColor, axisColor, labelColor, tm) &&
            !drawGravCelestialExtension(payload, accentColor, axisColor, labelColor, tm) &&
            !drawGravMultiBodyExtension(payload, accentColor, axisColor, labelColor, tm) &&
            !drawGravDynamicsGalaxyExtension(payload, accentColor, axisColor, labelColor, tm) &&
            !drawGravRelativityCosmosExtension(payload, accentColor, axisColor, labelColor, tm)
          ) {
            drawGravSpaceFlightExtension(payload, accentColor, axisColor, labelColor, tm)
          }
        }
      }
    }

    Box(
      modifier = Modifier
        .align(Alignment.TopEnd)
        .padding(8.dp)
        .background(colors.surface.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
        .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
        .padding(horizontal = 8.dp, vertical = 3.dp)
        .testTag("grav_stage_badge_${mode.curriculumId.lowercase()}"),
    ) {
      Text(
        text = "${mode.curriculumId} · ${snapshot.regimeLabel}",
        style = LabTokens.typography.microLabel,
        color = accentColor,
      )
    }
  }
}

private fun DrawScope.drawGravGrid(gridColor: Color) {
  val step = (min(size.width, size.height) / 9f).coerceAtLeast(28f)
  var x = step
  while (x < size.width) {
    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
    x += step
  }
  var y = step
  while (y < size.height) {
    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
    y += step
  }
}

private fun DrawScope.drawLabel(
  tm: TextMeasurer,
  text: String,
  topLeft: Offset,
  color: Color,
  sizeSp: Float = 10f,
) {
  drawText(
    textMeasurer = tm,
    text = text,
    topLeft = topLeft,
    style = TextStyle(
      color = color,
      fontSize = sizeSp.sp,
      fontWeight = FontWeight.Medium,
      fontFamily = FontFamily.Monospace,
    ),
  )
}

private fun DrawScope.drawArrow(
  start: Offset,
  end: Offset,
  color: Color,
  strokeWidth: Float = 4f,
  headSize: Float = 13f,
) {
  if (hypot(end.x - start.x, end.y - start.y) < 3f) return
  drawLine(color, start, end, strokeWidth = strokeWidth, cap = StrokeCap.Round)
  val ang = atan2(end.y - start.y, end.x - start.x)
  val a1 = ang + PI.toFloat() * 0.82f
  val a2 = ang - PI.toFloat() * 0.82f
  val head = Path().apply {
    moveTo(end.x, end.y)
    lineTo(end.x + cos(a1) * headSize, end.y + sin(a1) * headSize)
    lineTo(end.x + cos(a2) * headSize, end.y + sin(a2) * headSize)
    close()
  }
  drawPath(head, color)
}

private fun DrawScope.drawUniversalLaw(
  eval: UniversalGravitationEval,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val pts = eval.curvePoints
  if (pts.size < 2) return
  val padX = 46f
  val padTop = 36f
  val padBot = 38f
  val minR = pts.first().first
  val maxR = pts.last().first
  val maxF = max(1e-30, pts.maxOf { it.second })

  fun pxX(r: Double): Float = padX + (((r - minR) / max(1e-9, maxR - minR)) * (size.width - padX - 24f)).toFloat()
  fun pxY(f: Double): Float = size.height - padBot - ((f / maxF) * (size.height - padTop - padBot)).toFloat()

  drawLine(axis, Offset(padX, size.height - padBot), Offset(size.width - 20f, size.height - padBot), strokeWidth = 2f)
  drawLine(axis, Offset(padX, padTop), Offset(padX, size.height - padBot), strokeWidth = 2f)

  val path = Path().apply {
    pts.forEachIndexed { idx, (r, f) ->
      val o = Offset(pxX(r), pxY(f))
      if (idx == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
    }
  }
  drawPath(path, accent, style = Stroke(width = 4.5f, cap = StrokeCap.Round))

  // Active r marker
  val rPt = Offset(pxX(eval.distanceM), pxY(eval.forceMagN))
  drawLine(GravGreen.copy(alpha = 0.5f), Offset(rPt.x, size.height - padBot), rPt, strokeWidth = 2f, pathEffect = GravDash)
  drawCircle(GravGreen, radius = 9f, center = rPt)
  drawLabel(tm, "r=${String.format(Locale.US, "%.1f", eval.distanceM)}m", Offset(rPt.x + 8f, rPt.y - 18f), GravGreen)

  // Doubled-distance 2r marker (F/4)
  val r2 = eval.distanceM * 2.0
  if (r2 <= maxR) {
    val r2Pt = Offset(pxX(r2), pxY(eval.doubledDistanceForceN))
    drawLine(GravAmber.copy(alpha = 0.5f), Offset(r2Pt.x, size.height - padBot), r2Pt, strokeWidth = 2f, pathEffect = GravDash)
    drawCircle(GravAmber, radius = 7.5f, center = r2Pt)
    drawLabel(tm, "2r → F/4", Offset(r2Pt.x - 18f, r2Pt.y - 22f), GravAmber)
  }

  drawLabel(tm, "F(r) ∝ 1/r²", Offset(padX + 10f, padTop - 4f), textPrimary)
  drawLabel(tm, "separation r (m)", Offset(size.width * 0.5f - 40f, size.height - 20f), axis)
}

private fun DrawScope.drawTwoBodyForce(
  eval: TwoBodyGravityEval,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val spanX = 16.0
  val spanY = 12.0
  val pad = 32f
  val scale = min((size.width - 2 * pad) / spanX, (size.height - 2 * pad) / spanY)
  val cx = size.width * 0.5f
  val cy = size.height * 0.5f

  fun toPx(x: Double, y: Double) = Offset(cx + (x * scale).toFloat(), cy - (y * scale).toFloat())

  // Crosshair axes
  drawLine(axis.copy(alpha = 0.4f), Offset(pad, cy), Offset(size.width - pad, cy), strokeWidth = 1.4f)
  drawLine(axis.copy(alpha = 0.4f), Offset(cx, pad), Offset(cx, size.height - pad), strokeWidth = 1.4f)

  val p1 = toPx(eval.pos1M.x, eval.pos1M.y)
  val p2 = toPx(eval.pos2M.x, eval.pos2M.y)

  // Separation line
  drawLine(axis.copy(alpha = 0.65f), p1, p2, strokeWidth = 2f, pathEffect = GravDash)
  val mid = Offset((p1.x + p2.x) * 0.5f, (p1.y + p2.y) * 0.5f)
  drawLabel(tm, "r=${String.format(Locale.US, "%.2f", eval.separationM)}m", Offset(mid.x - 24f, mid.y - 18f), axis)

  val dx = p2.x - p1.x
  val dy = p2.y - p1.y
  val distPx = hypot(dx, dy).coerceAtLeast(1f)
  val ux = dx / distPx
  val uy = dy / distPx
  val arrowLen = min(72f, distPx * 0.34f).coerceAtLeast(28f)

  // F2→1 on body 1 (toward body 2)
  drawArrow(p1, Offset(p1.x + ux * arrowLen, p1.y + uy * arrowLen), GravCyan, strokeWidth = 4.5f)
  // F1→2 on body 2 (toward body 1)
  drawArrow(p2, Offset(p2.x - ux * arrowLen, p2.y - uy * arrowLen), GravAmber, strokeWidth = 4.5f)

  // Bodies
  drawCircle(accent, radius = 17f, center = p1)
  drawCircle(GravGreen, radius = 13f, center = p2)
  drawLabel(tm, "m₁", Offset(p1.x - 7f, p1.y - 28f), textPrimary)
  drawLabel(tm, "m₂", Offset(p2.x - 7f, p2.y - 26f), textPrimary)
  drawLabel(tm, "F₂→₁", Offset(p1.x + ux * arrowLen * 0.55f - 14f, p1.y + uy * arrowLen * 0.55f + 10f), GravCyan)
  drawLabel(tm, "F₁→₂", Offset(p2.x - ux * arrowLen * 0.55f - 14f, p2.y - uy * arrowLen * 0.55f + 10f), GravAmber)
}

private fun DrawScope.drawFieldMap(
  eval: GravitationalFieldEval,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val extent = 8.0
  val pad = 28f
  val scale = min((size.width - 2 * pad) / (2 * extent), (size.height - 2 * pad) / (2 * extent))
  val cx = size.width * 0.5f
  val cy = size.height * 0.5f

  fun toPx(x: Double, y: Double) = Offset(cx + (x * scale).toFloat(), cy - (y * scale).toFloat())

  drawLine(axis.copy(alpha = 0.35f), Offset(pad, cy), Offset(size.width - pad, cy), strokeWidth = 1.2f)
  drawLine(axis.copy(alpha = 0.35f), Offset(cx, pad), Offset(cx, size.height - pad), strokeWidth = 1.2f)

  val maxMag = max(1e-30, eval.samples.maxOfOrNull { it.magnitude } ?: 1.0)
  eval.samples.forEach { s ->
    if (s.magnitude > 0.0) {
      val start = toPx(s.xM, s.yM)
      val norm = (s.magnitude / maxMag).coerceIn(0.18, 1.0)
      val len = (10f + 22f * kotlin.math.sqrt(norm)).toFloat()
      val dirX = (s.gx / s.magnitude).toFloat()
      val dirY = (-s.gy / s.magnitude).toFloat()
      drawArrow(
        start = start,
        end = Offset(start.x + dirX * len, start.y + dirY * len),
        color = accent.copy(alpha = (0.35 + 0.55 * norm).toFloat()),
        strokeWidth = 2.4f,
        headSize = 7f,
      )
    }
  }

  // Sources
  val s1 = toPx(eval.source1PosM.x, eval.source1PosM.y)
  drawCircle(GravAmber, radius = 13f, center = s1)
  drawLabel(tm, "M₁", Offset(s1.x - 8f, s1.y - 26f), GravAmber)

  eval.source2PosM?.let { pos2 ->
    val s2 = toPx(pos2.x, pos2.y)
    drawCircle(GravCyan, radius = 11f, center = s2)
    drawLabel(tm, "M₂", Offset(s2.x - 8f, s2.y - 24f), GravCyan)
  }

  // Probe point + net field vector
  val probePx = toPx(eval.probePosM.x, eval.probePosM.y)
  if (eval.fieldMagnitudeMPerS2 > 0.0) {
    val gx = (eval.fieldAtProbe.x / eval.fieldMagnitudeMPerS2).toFloat()
    val gy = (-eval.fieldAtProbe.y / eval.fieldMagnitudeMPerS2).toFloat()
    drawArrow(probePx, Offset(probePx.x + gx * 48f, probePx.y + gy * 48f), GravGreen, strokeWidth = 4.5f)
  }
  drawCircle(textPrimary, radius = 7f, center = probePx)
  drawLabel(tm, "g(r)", Offset(probePx.x + 10f, probePx.y - 16f), GravGreen)
}
