package com.example.ui.mechanics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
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
import com.example.physics.mechanics.DynamicsLabSnapshot
import com.example.physics.mechanics.DynamicsVisualPayload
import com.example.physics.mechanics.ForceArrow2D
import com.example.physics.mechanics.LabMetricValue
import com.example.physics.mechanics.PulleySystemType
import com.example.ui.designsystem.LabTokens
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val DynDash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
private val DynLightDash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
private val ReactionColor = Color(0xFF38BDF8)
private val PseudoColor = Color(0xFFF472B6)
private val WeightColor = Color(0xFFF59E0B)
private val SecondaryCurveColor = Color(0xFF38BDF8)

/**
 * Precision dark-instrument Canvas renderer for `M-B` Newtonian Dynamics (`M21–M40`).
 * Never duplicates physics math; draws exclusively from [DynamicsLabSnapshot] and engine metrics.
 */
@Composable
fun DynamicsStageCanvas(
  mode: MechanicsMode,
  snapshot: MechanicsDisplaySnapshot,
  accentColor: Color,
  contentDescription: String,
  playbackProbeFrac: Float? = null,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val textMeasurer = rememberTextMeasurer()

  if (snapshot.errorMessage != null) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(colors.surfaceContainer.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
        .border(1.dp, colors.error.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
        .padding(16.dp)
        .testTag("dynamics_error_panel"),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = "INVALID INPUT",
          style = LabTokens.typography.microLabel,
          color = colors.error,
        )
        Text(
          text = snapshot.errorMessage,
          style = LabTokens.typography.bodySecondary,
          color = colors.textPrimary,
        )
      }
    }
    return
  }

  val dyn = snapshot.dynamics ?: return

  Box(modifier = modifier.fillMaxSize()) {
    Canvas(
      modifier = Modifier
        .fillMaxSize()
        .semantics { this.contentDescription = contentDescription }
        .testTag("mechanics_stage_canvas"),
    ) {
      val gridColor = colors.borderSubtle.copy(alpha = 0.42f)
      val axisColor = colors.textMuted.copy(alpha = 0.72f)
      val textPrimary = colors.textPrimary
      drawDynGrid(gridColor)

      when (val visual = dyn.visual) {
        is DynamicsVisualPayload.VectorDiagram -> drawVectorDiagram(
          visual = visual,
          accent = accentColor,
          axis = axisColor,
          textPrimary = textPrimary,
          textMeasurer = textMeasurer,
        )

        is DynamicsVisualPayload.ActionReactionDiagram -> drawActionReaction(
          visual = visual,
          accent = accentColor,
          textPrimary = textPrimary,
          textMeasurer = textMeasurer,
        )

        is DynamicsVisualPayload.InclinedPlaneDiagram -> drawInclinedPlane(
          visual = visual,
          accent = accentColor,
          axis = axisColor,
          textPrimary = textPrimary,
          textMeasurer = textMeasurer,
        )

        is DynamicsVisualPayload.PulleyDiagram -> {
          if (mode == MechanicsMode.CONNECTED_BODIES) {
            drawConnectedBlocks(
              visual = visual,
              metrics = dyn.metrics,
              accent = accentColor,
              axis = axisColor,
              textPrimary = textPrimary,
              textMeasurer = textMeasurer,
            )
          } else {
            drawPulleySystem(
              visual = visual,
              accent = accentColor,
              axis = axisColor,
              textPrimary = textPrimary,
              textMeasurer = textMeasurer,
            )
          }
        }

        is DynamicsVisualPayload.CircularForceDiagram -> drawCircularForce(
          visual = visual,
          dyn = dyn,
          playbackProbeFrac = playbackProbeFrac,
          accent = accentColor,
          axis = axisColor,
          textPrimary = textPrimary,
          textMeasurer = textMeasurer,
        )

        is DynamicsVisualPayload.RotatingFrameDiagram -> {
          if (mode == MechanicsMode.NON_INERTIAL_FRAMES) {
            drawNonInertialPlumbBob(
              visual = visual,
              accent = accentColor,
              axis = axisColor,
              textPrimary = textPrimary,
              textMeasurer = textMeasurer,
            )
          } else {
            drawRotatingPseudoFrame(
              visual = visual,
              accent = accentColor,
              axis = axisColor,
              textPrimary = textPrimary,
              textMeasurer = textMeasurer,
            )
          }
        }

        is DynamicsVisualPayload.CurvePlot -> drawCurvePlot(
          visual = visual,
          playbackProbeFrac = playbackProbeFrac,
          accent = accentColor,
          axis = axisColor,
          textPrimary = textPrimary,
          textMeasurer = textMeasurer,
          reserveBottomStrip = mode == MechanicsMode.VARIABLE_FORCES,
        )
      }
    }

    // Mode pill for M40 Motion Under Resistance (Linear / Quadratic / Combined).
    snapshot.stageBadgeLabel?.let { badge ->
      Box(
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(8.dp)
          .background(colors.surface.copy(alpha = 0.88f), RoundedCornerShape(6.dp))
          .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
          .padding(horizontal = 8.dp, vertical = 4.dp)
          .testTag("dynamics_drag_mode_pill"),
      ) {
        Text(
          text = badge,
          style = LabTokens.typography.microLabel,
          color = accentColor,
        )
      }
    }

    // Synchronized Force & Impulse readout strip for M37 Variable Forces.
    if (mode == MechanicsMode.VARIABLE_FORCES) {
      val fProbe = dyn.metrics.find { it.label.startsWith("F(") }
      val impulse = dyn.metrics.find { it.label.startsWith("Impulse") }
      val deltaP = dyn.metrics.find { it.label.startsWith("Δp") }
      Row(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .background(colors.surface.copy(alpha = 0.90f), RoundedCornerShape(6.dp))
          .border(1.dp, colors.borderSubtle, RoundedCornerShape(6.dp))
          .padding(horizontal = 10.dp, vertical = 5.dp)
          .testTag("dynamics_m37_impulse_strip"),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        StripItem("F(probe)", fmtStrip(fProbe), WeightColor)
        StripItem("∫F dt", fmtStrip(impulse), accentColor)
        StripItem("Δp = mΔv", fmtStrip(deltaP), SecondaryCurveColor)
      }
    }
  }
}

@Composable
private fun StripItem(label: String, value: String, valueColor: Color) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text = label, style = LabTokens.typography.microLabel, color = LabTokens.colors.textMuted)
    Text(text = value, style = LabTokens.typography.telemetryValue.copy(fontSize = 11.sp), color = valueColor)
  }
}

private fun fmtStrip(m: LabMetricValue?): String {
  if (m == null || !m.value.isFinite()) return "—"
  return "${String.format(Locale.US, "%.2f", m.value)} ${m.unit}"
}

private fun DrawScope.drawDynGrid(gridColor: Color) {
  val step = (min(size.width, size.height) / 10f).coerceAtLeast(24f)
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

private fun DrawScope.drawDynLabel(
  tm: TextMeasurer,
  text: String,
  pos: Offset,
  color: Color,
  sizeSp: Float = 10.5f,
  bold: Boolean = false,
) {
  val res = tm.measure(
    text = text,
    style = TextStyle(
      color = color,
      fontSize = sizeSp.sp,
      fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
      fontFamily = FontFamily.Monospace,
    ),
  )
  val x = pos.x.coerceIn(4f, (size.width - res.size.width - 4f).coerceAtLeast(4f))
  val y = pos.y.coerceIn(4f, (size.height - res.size.height - 4f).coerceAtLeast(4f))
  drawText(res, topLeft = Offset(x, y))
}

private fun DrawScope.drawDynArrow(
  start: Offset,
  end: Offset,
  color: Color,
  strokeWidth: Float = 4f,
  dashed: Boolean = false,
  headSize: Float = 14f,
) {
  if (hypot(end.x - start.x, end.y - start.y) < 3f) return
  drawLine(
    color = color,
    start = start,
    end = end,
    strokeWidth = strokeWidth,
    cap = StrokeCap.Round,
    pathEffect = if (dashed) DynDash else null,
  )
  val ang = atan2(end.y - start.y, end.x - start.x)
  val a1 = ang + PI.toFloat() * 0.82f
  val a2 = ang - PI.toFloat() * 0.82f
  val head = Path().apply {
    moveTo(end.x, end.y)
    lineTo(end.x + cos(a1) * headSize, end.y + sin(a1) * headSize)
    lineTo(end.x + cos(a2) * headSize, end.y + sin(a2) * headSize)
    close()
  }
  drawPath(head, color = color)
}

private fun arrowColor(arrow: ForceArrow2D, accent: Color): Color = when {
  arrow.isPseudo -> PseudoColor
  arrow.isReaction -> ReactionColor
  arrow.label.startsWith("Weight") || arrow.label.startsWith("Real") -> WeightColor
  else -> accent
}

private fun DrawScope.drawVectorDiagram(
  visual: DynamicsVisualPayload.VectorDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMeasurer: TextMeasurer,
) {
  val cx = size.width * 0.5f
  val cy = size.height * 0.53f
  val maxMag = max(
    1.0,
    max(
      visual.arrows.maxOfOrNull { hypot(it.fx, it.fy) } ?: 1.0,
      hypot(visual.netFx, visual.netFy),
    ),
  )
  val maxLen = min(size.width, size.height) * 0.34f
  val scale = (maxLen / maxMag).toFloat()

  drawDynLabel(textMeasurer, visual.title, Offset(12f, 10f), textPrimary, 11.5f, bold = true)
  drawDynLabel(textMeasurer, visual.subtitle, Offset(12f, 26f), accent, 10.5f)

  // Axes
  drawLine(axis, Offset(24f, cy), Offset(size.width - 24f, cy), strokeWidth = 1.2f, pathEffect = DynLightDash)
  drawLine(axis, Offset(cx, 44f), Offset(cx, size.height - 20f), strokeWidth = 1.2f, pathEffect = DynLightDash)

  // Body block
  val boxSz = 36f
  drawRoundRect(
    color = accent.copy(alpha = 0.22f),
    topLeft = Offset(cx - boxSz / 2f, cy - boxSz / 2f),
    size = Size(boxSz, boxSz),
    cornerRadius = CornerRadius(6f, 6f),
  )
  drawRoundRect(
    color = accent,
    topLeft = Offset(cx - boxSz / 2f, cy - boxSz / 2f),
    size = Size(boxSz, boxSz),
    cornerRadius = CornerRadius(6f, 6f),
    style = Stroke(width = 2.4f),
  )

  visual.arrows.forEachIndexed { idx, a ->
    val mag = hypot(a.fx, a.fy)
    if (mag < 1e-4) return@forEachIndexed
    val col = arrowColor(a, accent)
    val ex = cx + (a.fx * scale).toFloat()
    val ey = cy - (a.fy * scale).toFloat()
    drawDynArrow(Offset(cx, cy), Offset(ex, ey), col, strokeWidth = 4f)
    val labelOffset = if (idx % 2 == 0) Offset(6f, -14f) else Offset(6f, 4f)
    drawDynLabel(textMeasurer, "${a.label} (${fmt1(mag)}N)", Offset(ex + labelOffset.x, ey + labelOffset.y), col, 9.8f)
  }

  val netMag = hypot(visual.netFx, visual.netFy)
  if (netMag > 0.05) {
    val ex = cx + (visual.netFx * scale).toFloat()
    val ey = cy - (visual.netFy * scale).toFloat()
    drawDynArrow(Offset(cx, cy), Offset(ex, ey), textPrimary, strokeWidth = 3.2f, dashed = true, headSize = 15f)
    drawDynLabel(textMeasurer, "ΣF=${fmt1(netMag)}N", Offset(ex - 20f, ey - 18f), textPrimary, 10f, bold = true)
  }
}

private fun DrawScope.drawActionReaction(
  visual: DynamicsVisualPayload.ActionReactionDiagram,
  accent: Color,
  textPrimary: Color,
  textMeasurer: TextMeasurer,
) {
  val cy = size.height * 0.54f
  val midX = size.width * 0.5f
  val rA = (22f + visual.massAKg.toFloat() * 1.4f).coerceIn(26f, 44f)
  val rB = (22f + visual.massBKg.toFloat() * 1.4f).coerceIn(26f, 44f)
  val boxAX = midX - rA - 12f
  val boxBX = midX + rB + 12f

  drawDynLabel(textMeasurer, "Action–Reaction Pair (Different Bodies)", Offset(12f, 10f), textPrimary, 11.5f, bold = true)
  drawDynLabel(textMeasurer, "F_{A→B} = −F_{B→A}", Offset(12f, 26f), accent, 10.5f)

  // Block A
  drawRoundRect(accent.copy(alpha = 0.22f), Offset(boxAX - rA, cy - rA), Size(rA * 2f, rA * 2f), CornerRadius(8f, 8f))
  drawRoundRect(accent, Offset(boxAX - rA, cy - rA), Size(rA * 2f, rA * 2f), CornerRadius(8f, 8f), style = Stroke(2.5f))
  drawDynLabel(textMeasurer, "A: ${fmt1(visual.massAKg)}kg", Offset(boxAX - rA + 4f, cy - 6f), textPrimary, 9.8f, true)

  // Block B
  drawRoundRect(SecondaryCurveColor.copy(alpha = 0.22f), Offset(boxBX - rB, cy - rB), Size(rB * 2f, rB * 2f), CornerRadius(8f, 8f))
  drawRoundRect(SecondaryCurveColor, Offset(boxBX - rB, cy - rB), Size(rB * 2f, rB * 2f), CornerRadius(8f, 8f), style = Stroke(2.5f))
  drawDynLabel(textMeasurer, "B: ${fmt1(visual.massBKg)}kg", Offset(boxBX - rB + 4f, cy - 6f), textPrimary, 9.8f, true)

  val arrowLen = (abs(visual.forceN) * 1.6).coerceIn(24.0, (size.width * 0.24)).toFloat()
  val dir = if (visual.forceN >= 0.0) 1f else -1f
  // F on B (from A)
  val bStart = Offset(boxBX, cy - rB - 14f)
  val bEnd = Offset(boxBX + dir * arrowLen, cy - rB - 14f)
  drawDynArrow(bStart, bEnd, accent, strokeWidth = 4.5f)
  drawDynLabel(textMeasurer, "F_{A→B} ${fmt1(visual.forceN)}N", Offset(min(bStart.x, bEnd.x), bStart.y - 16f), accent, 10f)
  // F on A (from B)
  val aStart = Offset(boxAX, cy + rA + 14f)
  val aEnd = Offset(boxAX - dir * arrowLen, cy + rA + 14f)
  drawDynArrow(aStart, aEnd, PseudoColor, strokeWidth = 4.5f)
  drawDynLabel(textMeasurer, "F_{B→A} ${fmt1(-visual.forceN)}N", Offset(min(aStart.x, aEnd.x), aStart.y + 8f), PseudoColor, 10f)

  drawDynLabel(textMeasurer, "a_A=${fmt2(visual.accelA)} m/s²", Offset(boxAX - 36f, cy - rA - 28f), PseudoColor, 9.5f)
  drawDynLabel(textMeasurer, "a_B=${fmt2(visual.accelB)} m/s²", Offset(boxBX - 36f, cy + rB + 26f), accent, 9.5f)
}

private fun DrawScope.drawInclinedPlane(
  visual: DynamicsVisualPayload.InclinedPlaneDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMeasurer: TextMeasurer,
) {
  val th = (visual.angleDeg.coerceIn(0.0, 85.0) * PI / 180.0).toFloat()
  val baseLeft = Offset(size.width * 0.14f, size.height * 0.80f)
  val baseLen = size.width * 0.72f
  val maxRise = size.height * 0.56f
  val run = min(baseLen, if (tanSafe(th) > 0.05f) maxRise / tanSafe(th) else baseLen)
  val rise = run * tanSafe(th)
  val baseRight = Offset(baseLeft.x + run, baseLeft.y)
  val apex = Offset(baseLeft.x, baseLeft.y - rise)

  // Wedge
  val wedge = Path().apply {
    moveTo(baseLeft.x, baseLeft.y)
    lineTo(baseRight.x, baseRight.y)
    lineTo(apex.x, apex.y)
    close()
  }
  drawPath(wedge, axis.copy(alpha = 0.16f))
  drawPath(wedge, axis, style = Stroke(width = 2.5f, join = StrokeJoin.Round))

  // Block midpoint along hypotenuse
  val t = 0.45f
  val bx = apex.x + (baseRight.x - apex.x) * t
  val by = apex.y + (baseRight.y - apex.y) * t
  val downU = Offset(cos(th), sin(th))
  val normU = Offset(sin(th), -cos(th)) // outward perpendicular from ramp
  val blockCenter = Offset(bx + normU.x * 16f, by + normU.y * 16f)

  drawCircle(accent.copy(alpha = 0.25f), radius = 16f, center = blockCenter)
  drawCircle(accent, radius = 16f, center = blockCenter, style = Stroke(2.4f))

  val scale = (min(size.width, size.height) * 0.30f / max(1.0, visual.weightN)).toFloat()
  // Weight mg (straight down)
  val wEnd = Offset(blockCenter.x, blockCenter.y + (visual.weightN * scale).toFloat())
  drawDynArrow(blockCenter, wEnd, WeightColor, strokeWidth = 4f)
  drawDynLabel(textMeasurer, "mg=${fmt1(visual.weightN)}N", Offset(wEnd.x + 6f, wEnd.y - 10f), WeightColor, 9.8f)

  // Normal N (perpendicular out)
  val nEnd = Offset(blockCenter.x + normU.x * (visual.normalN * scale).toFloat(), blockCenter.y + normU.y * (visual.normalN * scale).toFloat())
  drawDynArrow(blockCenter, nEnd, ReactionColor, strokeWidth = 4f)
  drawDynLabel(textMeasurer, "N=${fmt1(visual.normalN)}N", Offset(nEnd.x + 6f, nEnd.y - 10f), ReactionColor, 9.8f)

  // Down-plane weight component (dashed)
  val wpLen = (visual.wParallelN * scale).toFloat()
  val wpEnd = Offset(blockCenter.x + downU.x * wpLen, blockCenter.y + downU.y * wpLen)
  drawDynArrow(blockCenter, wpEnd, WeightColor.copy(alpha = 0.85f), strokeWidth = 3f, dashed = true)
  drawDynLabel(textMeasurer, "mg sinθ", Offset(wpEnd.x + 4f, wpEnd.y + 2f), WeightColor, 9.5f)

  // Friction arrow (signed: positive frictionUpN points up-plane = -downU)
  if (abs(visual.frictionUpN) > 0.05) {
    val fLen = (visual.frictionUpN * scale).toFloat()
    val fEnd = Offset(blockCenter.x - downU.x * fLen, blockCenter.y - downU.y * fLen)
    drawDynArrow(blockCenter, fEnd, PseudoColor, strokeWidth = 4f)
    drawDynLabel(textMeasurer, "f=${fmt1(abs(visual.frictionUpN))}N", Offset(fEnd.x - 40f, fEnd.y - 14f), PseudoColor, 9.8f)
  }

  // Optional external down-plane arrow
  if (abs(visual.appliedDownN) > 0.05) {
    val apLen = (visual.appliedDownN * scale).toFloat()
    val apEnd = Offset(blockCenter.x + downU.x * apLen, blockCenter.y + downU.y * apLen)
    drawDynArrow(blockCenter, apEnd, accent, strokeWidth = 3.5f)
  }

  drawDynLabel(textMeasurer, "θ = ${fmt1(visual.angleDeg)}° · ${if (visual.willSlip) "SLIPPING" else "STATIC"}", Offset(12f, 10f), textPrimary, 11f, true)
}

private fun DrawScope.drawConnectedBlocks(
  visual: DynamicsVisualPayload.PulleyDiagram,
  metrics: List<LabMetricValue>,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMeasurer: TextMeasurer,
) {
  val tableY = size.height * 0.64f
  val signedT = metrics.find { it.label.startsWith("Link Force") }?.value ?: visual.tensionN
  val signedA = visual.accelMPerS2

  drawDynLabel(textMeasurer, "Two Horizontally Coupled Blocks", Offset(12f, 10f), textPrimary, 11.5f, true)
  drawDynLabel(textMeasurer, if (visual.isStatic) "LOCKED STATIC" else "a = ${fmt2(signedA)} m/s²", Offset(12f, 26f), accent, 10.5f)

  // Surface
  drawLine(axis, Offset(24f, tableY), Offset(size.width - 24f, tableY), strokeWidth = 3f)

  val b1W = 68f
  val b2W = 64f
  val bH = 44f
  val m2CenterX = size.width * 0.34f
  val m1CenterX = size.width * 0.62f
  val topY = tableY - bH

  // Link rod between m2 and m1
  val linkY = topY + bH * 0.5f
  drawLine(SecondaryCurveColor, Offset(m2CenterX + b2W / 2f, linkY), Offset(m1CenterX - b1W / 2f, linkY), strokeWidth = 4f)
  drawDynLabel(textMeasurer, "T=${fmt1(signedT)}N", Offset((m2CenterX + m1CenterX) * 0.5f - 28f, linkY - 18f), SecondaryCurveColor, 9.8f, true)

  // Block m2 (left)
  drawRoundRect(SecondaryCurveColor.copy(alpha = 0.22f), Offset(m2CenterX - b2W / 2f, topY), Size(b2W, bH), CornerRadius(6f, 6f))
  drawRoundRect(SecondaryCurveColor, Offset(m2CenterX - b2W / 2f, topY), Size(b2W, bH), CornerRadius(6f, 6f), style = Stroke(2.4f))
  drawDynLabel(textMeasurer, "m₂ ${fmt1(visual.m2Kg)}kg", Offset(m2CenterX - 27f, topY + 14f), textPrimary, 9.8f, true)

  // Block m1 (right)
  drawRoundRect(accent.copy(alpha = 0.22f), Offset(m1CenterX - b1W / 2f, topY), Size(b1W, bH), CornerRadius(6f, 6f))
  drawRoundRect(accent, Offset(m1CenterX - b1W / 2f, topY), Size(b1W, bH), CornerRadius(6f, 6f), style = Stroke(2.4f))
  drawDynLabel(textMeasurer, "m₁ ${fmt1(visual.m1Kg)}kg", Offset(m1CenterX - 27f, topY + 14f), textPrimary, 9.8f, true)

  // Direction arrow for signed force / acceleration
  val dir = when {
    signedA < -1e-4 || signedT < -1e-4 -> -1f
    else -> 1f
  }
  val fStart = Offset(if (dir > 0) m1CenterX + b1W / 2f else m2CenterX - b2W / 2f, linkY)
  drawDynArrow(fStart, Offset(fStart.x + dir * 56f, linkY), accent, strokeWidth = 4.5f)
  drawDynLabel(textMeasurer, if (dir > 0) "F (+x)" else "F (−x)", Offset(fStart.x + (if (dir > 0) 10f else -50f), linkY - 18f), accent, 9.8f)

  // Friction arrow opposing motion
  if (visual.frictionN > 0.05) {
    val frY = tableY + 14f
    val frMid = (m1CenterX + m2CenterX) * 0.5f
    drawDynArrow(Offset(frMid + dir * 28f, frY), Offset(frMid - dir * 28f, frY), PseudoColor, strokeWidth = 3.5f)
    drawDynLabel(textMeasurer, "f=${fmt1(visual.frictionN)}N", Offset(frMid - 24f, frY + 6f), PseudoColor, 9.8f)
  }
}

private fun DrawScope.drawPulleySystem(
  visual: DynamicsVisualPayload.PulleyDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMeasurer: TextMeasurer,
) {
  if (visual.type == PulleySystemType.ATWOOD) {
    val cx = size.width * 0.5f
    val py = size.height * 0.24f
    val r = 24f
    // Ceiling mount
    drawLine(axis, Offset(cx - 54f, py - 34f), Offset(cx + 54f, py - 34f), strokeWidth = 3f)
    drawLine(axis, Offset(cx, py - 34f), Offset(cx, py), strokeWidth = 3f)
    // Strings & masses
    val y1 = size.height * 0.62f
    val y2 = size.height * 0.48f
    drawLine(SecondaryCurveColor, Offset(cx - r, py), Offset(cx - r, y1), strokeWidth = 3f)
    drawLine(SecondaryCurveColor, Offset(cx + r, py), Offset(cx + r, y2), strokeWidth = 3f)
    drawCircle(axis.copy(alpha = 0.25f), radius = r, center = Offset(cx, py))
    drawCircle(accent, radius = r, center = Offset(cx, py), style = Stroke(3f))

    drawRoundRect(accent.copy(alpha = 0.25f), Offset(cx - r - 24f, y1), Size(48f, 38f), CornerRadius(6f, 6f))
    drawRoundRect(accent, Offset(cx - r - 24f, y1), Size(48f, 38f), CornerRadius(6f, 6f), style = Stroke(2.2f))
    drawDynLabel(textMeasurer, "m₁ ${fmt1(visual.m1Kg)}", Offset(cx - r - 20f, y1 + 12f), textPrimary, 9.5f, true)

    drawRoundRect(SecondaryCurveColor.copy(alpha = 0.25f), Offset(cx + r - 24f, y2), Size(48f, 38f), CornerRadius(6f, 6f))
    drawRoundRect(SecondaryCurveColor, Offset(cx + r - 24f, y2), Size(48f, 38f), CornerRadius(6f, 6f), style = Stroke(2.2f))
    drawDynLabel(textMeasurer, "m₂ ${fmt1(visual.m2Kg)}", Offset(cx + r - 20f, y2 + 12f), textPrimary, 9.5f, true)

    drawDynLabel(textMeasurer, "Atwood Machine", Offset(12f, 10f), textPrimary, 11.5f, true)
    drawDynLabel(textMeasurer, "a=${fmt2(visual.accelMPerS2)} m/s² · T=${fmt1(visual.tensionN)} N", Offset(12f, 26f), accent, 10f)
  } else {
    // Table Pulley (Half-Atwood)
    val tableY = size.height * 0.44f
    val edgeX = size.width * 0.66f
    val pr = 16f
    val pCenter = Offset(edgeX + pr * 0.7f, tableY - pr * 0.7f)
    drawLine(axis, Offset(24f, tableY), Offset(edgeX, tableY), strokeWidth = 3f)
    drawLine(axis, Offset(edgeX, tableY), Offset(edgeX, size.height - 20f), strokeWidth = 3f)
    val bX = size.width * 0.28f
    val bW = 58f
    val bH = 38f
    // String
    drawLine(SecondaryCurveColor, Offset(bX + bW / 2f, tableY - bH * 0.5f), Offset(pCenter.x, pCenter.y - pr), strokeWidth = 3f)
    drawLine(SecondaryCurveColor, Offset(pCenter.x + pr, pCenter.y), Offset(pCenter.x + pr, size.height * 0.68f), strokeWidth = 3f)
    // Pulley
    drawCircle(axis.copy(alpha = 0.25f), radius = pr, center = pCenter)
    drawCircle(accent, radius = pr, center = pCenter, style = Stroke(2.6f))
    // Block m1 on table
    drawRoundRect(accent.copy(alpha = 0.25f), Offset(bX - bW / 2f, tableY - bH), Size(bW, bH), CornerRadius(6f, 6f))
    drawRoundRect(accent, Offset(bX - bW / 2f, tableY - bH), Size(bW, bH), CornerRadius(6f, 6f), style = Stroke(2.2f))
    drawDynLabel(textMeasurer, "m₁ ${fmt1(visual.m1Kg)}kg", Offset(bX - 24f, tableY - bH + 12f), textPrimary, 9.2f, true)
    // Hanging mass m2
    val hx = pCenter.x + pr
    val hy = size.height * 0.68f
    drawRoundRect(SecondaryCurveColor.copy(alpha = 0.25f), Offset(hx - 24f, hy), Size(48f, 38f), CornerRadius(6f, 6f))
    drawRoundRect(SecondaryCurveColor, Offset(hx - 24f, hy), Size(48f, 38f), CornerRadius(6f, 6f), style = Stroke(2.2f))
    drawDynLabel(textMeasurer, "m₂ ${fmt1(visual.m2Kg)}", Offset(hx - 20f, hy + 12f), textPrimary, 9.2f, true)
    drawDynLabel(textMeasurer, "Table Pulley (Half-Atwood)", Offset(12f, 10f), textPrimary, 11.5f, true)
    drawDynLabel(textMeasurer, "a=${fmt2(visual.accelMPerS2)} m/s² · T=${fmt1(visual.tensionN)} N", Offset(12f, 26f), accent, 10f)
  }
}

private fun DrawScope.drawCircularForce(
  visual: DynamicsVisualPayload.CircularForceDiagram,
  dyn: DynamicsLabSnapshot,
  playbackProbeFrac: Float?,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMeasurer: TextMeasurer,
) {
  val center = Offset(size.width * 0.5f, size.height * 0.54f)
  val rPx = min(size.width, size.height) * 0.30f
  drawCircle(axis.copy(alpha = 0.5f), radius = rPx, center = center, style = Stroke(2.5f))

  val omegaSign = if (visual.angleRad < 0.0) -1.0 else 1.0
  val omegaMag = if (visual.radiusM > 1e-6) visual.speedMPerS / visual.radiusM else 0.0
  val angle = if (playbackProbeFrac != null) {
    omegaSign * omegaMag * (playbackProbeFrac.toDouble() * dyn.tMaxS)
  } else {
    visual.angleRad
  }
  val rHat = Offset(cos(angle).toFloat(), (-sin(angle)).toFloat())
  val pPx = Offset(center.x + rHat.x * rPx, center.y + rHat.y * rPx)
  drawLine(axis, center, pPx, strokeWidth = 1.6f, pathEffect = DynLightDash)

  // Inward real centripetal force
  val cLen = 58f
  val cEnd = Offset(pPx.x - rHat.x * cLen, pPx.y - rHat.y * cLen)
  drawDynArrow(pPx, cEnd, accent, strokeWidth = 4.5f)
  drawDynLabel(textMeasurer, "F_c=${fmt1(visual.centripetalN)}N", Offset(cEnd.x - 24f, cEnd.y - 16f), accent, 9.8f, true)

  if (visual.showPseudoOutward) {
    val cfEnd = Offset(pPx.x + rHat.x * cLen, pPx.y + rHat.y * cLen)
    drawDynArrow(pPx, cfEnd, PseudoColor, strokeWidth = 4.5f, dashed = true)
    drawDynLabel(textMeasurer, "F_cf=${fmt1(visual.centrifugalPseudoN)}N", Offset(cfEnd.x - 24f, cfEnd.y + 4f), PseudoColor, 9.8f, true)
  }

  drawCircle(textPrimary, radius = 9f, center = pPx)
  drawCircle(axis, radius = 4f, center = center)
  val title = if (visual.showPseudoOutward) "Rotating Frame Equilibrium" else "Centripetal Turn (Bank ${fmt1(visual.bankAngleDeg)}°)"
  drawDynLabel(textMeasurer, title, Offset(12f, 10f), textPrimary, 11f, true)
}

private fun DrawScope.drawNonInertialPlumbBob(
  visual: DynamicsVisualPayload.RotatingFrameDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMeasurer: TextMeasurer,
) {
  val pivot = Offset(size.width * 0.5f, size.height * 0.24f)
  val stringLen = size.height * 0.36f
  val tiltRad = (visual.plumbTiltDeg * PI / 180.0).toFloat()
  val bob = Offset(
    pivot.x - sin(tiltRad) * stringLen,
    pivot.y + cos(tiltRad) * stringLen,
  )

  // Frame outline
  drawRoundRect(
    color = axis.copy(alpha = 0.4f),
    topLeft = Offset(size.width * 0.16f, size.height * 0.18f),
    size = Size(size.width * 0.68f, size.height * 0.70f),
    cornerRadius = CornerRadius(10f, 10f),
    style = Stroke(2f),
  )
  // True vertical reference
  drawLine(axis, pivot, Offset(pivot.x, pivot.y + stringLen * 1.15f), strokeWidth = 1.6f, pathEffect = DynLightDash)
  // Tilted plumb cord
  drawLine(textPrimary, pivot, bob, strokeWidth = 3f)

  val maxMag = max(1.0, visual.arrows.maxOfOrNull { hypot(it.fx, it.fy) } ?: 1.0)
  val scale = (min(size.width, size.height) * 0.24f / maxMag).toFloat()
  visual.arrows.forEachIndexed { idx, a ->
    val col = arrowColor(a, accent)
    val ex = bob.x + (a.fx * scale).toFloat()
    val ey = bob.y - (a.fy * scale).toFloat()
    drawDynArrow(bob, Offset(ex, ey), col, strokeWidth = 3.8f, dashed = a.isPseudo)
    drawDynLabel(textMeasurer, a.label, Offset(ex + 4f, ey + (idx - 1) * 8f), col, 9.5f)
  }

  drawCircle(accent, radius = 10f, center = bob)
  drawCircle(textPrimary, radius = 4f, center = pivot)
  drawDynLabel(textMeasurer, "Plumb Tilt θ = ${fmt1(visual.plumbTiltDeg)}°", Offset(12f, 10f), textPrimary, 11f, true)
}

private fun DrawScope.drawRotatingPseudoFrame(
  visual: DynamicsVisualPayload.RotatingFrameDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMeasurer: TextMeasurer,
) {
  val cx = size.width * 0.5f
  val cy = size.height * 0.54f
  val maxCoord = max(4.0, max(abs(visual.posX), abs(visual.posY)) * 1.4)
  val coordScale = (min(size.width, size.height) * 0.34f / maxCoord).toFloat()
  val pPx = Offset(cx + (visual.posX * coordScale).toFloat(), cy - (visual.posY * coordScale).toFloat())

  drawLine(axis, Offset(24f, cy), Offset(size.width - 24f, cy), strokeWidth = 1.4f)
  drawLine(axis, Offset(cx, 38f), Offset(cx, size.height - 20f), strokeWidth = 1.4f)
  drawCircle(axis.copy(alpha = 0.25f), radius = min(size.width, size.height) * 0.34f, center = Offset(cx, cy), style = Stroke(1.6f, pathEffect = DynDash))

  // Velocity vector
  val vEnd = Offset(pPx.x + (visual.velX * 14f).toFloat(), pPx.y - (visual.velY * 14f).toFloat())
  drawDynArrow(pPx, vEnd, SecondaryCurveColor, strokeWidth = 3.2f)
  drawDynLabel(textMeasurer, "v′", Offset(vEnd.x + 4f, vEnd.y - 10f), SecondaryCurveColor, 9.8f, true)

  val maxF = max(1.0, visual.arrows.maxOfOrNull { hypot(it.fx, it.fy) } ?: 1.0)
  val fScale = (min(size.width, size.height) * 0.28f / maxF).toFloat()
  val palette = listOf(WeightColor, PseudoColor, accent, SecondaryCurveColor)
  visual.arrows.forEachIndexed { idx, a ->
    val mag = hypot(a.fx, a.fy)
    if (mag < 1e-3) return@forEachIndexed
    val ex = pPx.x + (a.fx * fScale).toFloat()
    val ey = pPx.y - (a.fy * fScale).toFloat()
    val col = palette[idx % palette.size]
    drawDynArrow(pPx, Offset(ex, ey), col, strokeWidth = 3.8f)
    drawDynLabel(textMeasurer, a.label, Offset(ex + 4f, ey - 10f), col, 9.3f)
  }

  drawCircle(textPrimary, radius = 8f, center = pPx)
  drawDynLabel(textMeasurer, "4-Vector Pseudo Decomposition", Offset(12f, 10f), textPrimary, 11f, true)
}

private fun DrawScope.drawCurvePlot(
  visual: DynamicsVisualPayload.CurvePlot,
  playbackProbeFrac: Float?,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMeasurer: TextMeasurer,
  reserveBottomStrip: Boolean,
) {
  val allPts = visual.series.flatMap { it.points }
  if (allPts.size < 2) return
  val padL = 48f
  val padR = 20f
  val padT = 36f
  val padB = if (reserveBottomStrip) 54f else 34f

  val minX = allPts.minOf { it.xM }
  val maxX = max(minX + 1e-4, allPts.maxOf { it.xM })
  val rawMinY = min(0.0, allPts.minOf { it.yM })
  val rawMaxY = max(allPts.maxOf { it.yM }, visual.referenceY ?: 0.0)
  val spanY = max(1e-3, rawMaxY - rawMinY) * 1.15
  val minY = rawMinY - spanY * 0.05
  val maxY = rawMinY + spanY * 1.05

  fun pxX(x: Double): Float = padL + (((x - minX) / (maxX - minX)) * (size.width - padL - padR)).toFloat()
  fun pxY(y: Double): Float = padT + (((maxY - y) / (maxY - minY)) * (size.height - padT - padB)).toFloat()

  val zeroY = pxY(0.0).coerceIn(padT, size.height - padB)
  drawLine(axis, Offset(padL, zeroY), Offset(size.width - padR, zeroY), strokeWidth = 1.8f)
  drawLine(axis, Offset(padL, padT), Offset(padL, size.height - padB), strokeWidth = 1.8f)

  // Reference horizontal line (f_s,max, v_t, mg)
  visual.referenceY?.let { refY ->
    val ry = pxY(refY)
    if (ry in padT..(size.height - padB)) {
      drawLine(WeightColor.copy(alpha = 0.85f), Offset(padL, ry), Offset(size.width - padR, ry), strokeWidth = 2f, pathEffect = DynDash)
      visual.referenceLabel?.let { drawDynLabel(textMeasurer, it, Offset(padL + 6f, ry - 14f), WeightColor, 9.5f, true) }
    }
  }

  // Series curves + legend
  var legendX = 12f
  visual.series.forEachIndexed { idx, s ->
    if (s.points.size < 2) return@forEachIndexed
    val col = if (idx == 0) accent else SecondaryCurveColor
    val path = Path().apply {
      s.points.forEachIndexed { i, pt ->
        val p = Offset(pxX(pt.xM), pxY(pt.yM))
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
      }
    }
    drawPath(
      path = path,
      color = col,
      style = Stroke(width = 4.2f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = if (s.isDashed) DynDash else null),
    )
    drawDynLabel(textMeasurer, if (s.isDashed) "╌ ${s.label}" else "━ ${s.label}", Offset(legendX, 10f), col, 9.8f, true)
    legendX += (s.label.length * 6.8f + 28f)
  }

  // Axis labels
  drawDynLabel(textMeasurer, visual.yLabel, Offset(8f, padT - 14f), axis, 9.5f)
  drawDynLabel(textMeasurer, visual.xLabel, Offset(size.width - padR - 110f, size.height - padB + 8f), axis, 9.5f)

  // Probe cursor (uses playbackProbeFrac when animating so ODE is never re-run per frame!)
  val probeX = when {
    playbackProbeFrac != null -> minX + playbackProbeFrac.toDouble() * (maxX - minX)
    else -> visual.probeX
  }
  if (probeX != null) {
    val px = pxX(probeX.coerceIn(minX, maxX))
    drawLine(textPrimary.copy(alpha = 0.45f), Offset(px, padT), Offset(px, size.height - padB), strokeWidth = 1.6f, pathEffect = DynLightDash)
    visual.series.forEachIndexed { idx, s ->
      val nearest = s.points.minByOrNull { abs(it.xM - probeX) } ?: return@forEachIndexed
      val col = if (idx == 0) accent else SecondaryCurveColor
      drawCircle(col, radius = 6f, center = Offset(pxX(nearest.xM), pxY(nearest.yM)))
    }
  }
}

private fun tanSafe(rad: Float): Float {
  val c = cos(rad)
  return if (abs(c) < 1e-3f) 100f else sin(rad) / c
}

private fun fmt1(v: Double): String = if (v.isFinite()) String.format(Locale.US, "%.1f", v) else "—"
private fun fmt2(v: Double): String = if (v.isFinite()) String.format(Locale.US, "%.2f", v) else "—"
