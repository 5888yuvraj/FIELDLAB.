package com.example.ui.mechanics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import com.example.physics.mechanics.EfficiencyRegime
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
import kotlin.math.sqrt

private val WeDash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
private val WeLightDash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
private val PositiveColor = Color(0xFF34D399)
private val NegativeColor = Color(0xFFF59E0B)
private val SecondaryColor = Color(0xFF38BDF8)
private val AccentPink = Color(0xFFF472B6)
private val EnergyPurple = Color(0xFFA78BFA)

/**
 * Precision dark-instrument Canvas renderer for `M-C` Work, Energy & Momentum (`M41–M55`).
 * Draws exclusively from [WorkEnergyLabSnapshot] with zero duplicated physics formulas.
 */
@Composable
fun WorkEnergyStageCanvas(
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
        .testTag("work_energy_error_panel"),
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

  val we = snapshot.workEnergy ?: return
  val gridColor = colors.borderSubtle.copy(alpha = 0.42f)
  val axisColor = colors.textMuted.copy(alpha = 0.72f)
  val textPrimary = colors.textPrimary
  val textMuted = colors.textMuted
  val errorColor = colors.error
  val surfaceSubtle = colors.surfaceContainer.copy(alpha = 0.55f)

  Box(modifier = modifier.fillMaxSize()) {
    Canvas(
      modifier = Modifier
        .fillMaxSize()
        .semantics { this.contentDescription = contentDescription }
        .testTag("work_energy_stage_canvas"),
    ) {
      drawWeGrid(gridColor)
      when (val payload = we.payload) {
        is WorkEnergyVisualPayload.ConstantWorkDiagram ->
          drawConstantWork(payload, accentColor, axisColor, textPrimary, textMuted, textMeasurer)
        is WorkEnergyVisualPayload.VariableWorkPlot ->
          drawVariableWork(payload, accentColor, axisColor, textPrimary, textMuted, textMeasurer)
        is WorkEnergyVisualPayload.KineticEnergyDiagram ->
          drawKineticEnergy(payload, accentColor, axisColor, textPrimary, textMuted, surfaceSubtle, textMeasurer)
        is WorkEnergyVisualPayload.PotentialEnergyDiagram ->
          drawPotentialEnergy(payload, accentColor, axisColor, textPrimary, textMuted, textMeasurer)
        is WorkEnergyVisualPayload.ConservativeFieldDiagram ->
          drawConservativeField(payload, accentColor, errorColor, textPrimary, textMuted, textMeasurer)
        is WorkEnergyVisualPayload.DissipativeWorkDiagram ->
          drawDissipativeWork(payload, accentColor, axisColor, textPrimary, textMuted, textMeasurer)
        is WorkEnergyVisualPayload.EnergyTheoremBarDiagram ->
          drawEnergyTheorem(payload, accentColor, errorColor, axisColor, textPrimary, textMuted, textMeasurer)
        is WorkEnergyVisualPayload.ConservationDriftPlot ->
          drawConservationDrift(payload, accentColor, axisColor, textPrimary, textMuted, playbackProbeFrac, textMeasurer)
        is WorkEnergyVisualPayload.PowerEfficiencyDiagram ->
          drawPowerEfficiency(payload, accentColor, errorColor, axisColor, textPrimary, textMuted, surfaceSubtle, textMeasurer)
        is WorkEnergyVisualPayload.MomentumVectorDiagram ->
          drawMomentumVectors(payload, accentColor, axisColor, textPrimary, textMuted, textMeasurer)
        is WorkEnergyVisualPayload.ImpulseAreaPlot ->
          drawImpulseArea(payload, accentColor, axisColor, textPrimary, textMuted, playbackProbeFrac, textMeasurer)
        is WorkEnergyVisualPayload.MomentumBalanceDiagram ->
          drawMomentumBalance(payload, accentColor, errorColor, axisColor, textPrimary, textMuted, textMeasurer)
        is WorkEnergyVisualPayload.CollisionStageDiagram ->
          drawCollisionStage(payload, accentColor, axisColor, textPrimary, textMuted, surfaceSubtle, playbackProbeFrac, textMeasurer)
      }
    }

    // Mode-specific Precision Bench status overlays
    when (val payload = we.payload) {
      is WorkEnergyVisualPayload.EnergyTheoremBarDiagram -> {
        Row(
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(8.dp)
            .testTag("we_m47_status_strip"),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          StagePill(
            text = if (payload.theoremSatisfied) "Theorem: OK" else "Theorem: Mismatch",
            tint = if (payload.theoremSatisfied) PositiveColor else colors.error,
          )
          StagePill(
            text = if (payload.energyConserved) "E Mech: Conserved" else "E Mech: Not Conserved",
            tint = if (payload.energyConserved) SecondaryColor else NegativeColor,
          )
        }
      }
      is WorkEnergyVisualPayload.DissipativeWorkDiagram -> {
        if (payload.preset == DissipativeModelPreset.SAMPLED_TRAJECTORY) {
          StagePill(
            text = "Sampled O(Δt²) · tighten Δt",
            tint = NegativeColor,
            modifier = Modifier
              .align(Alignment.TopEnd)
              .padding(8.dp)
              .testTag("we_m46_sampling_pill"),
          )
        }
      }
      is WorkEnergyVisualPayload.CollisionStageDiagram -> {
        StagePill(
          text = if (payload.isCoalescing) "1D Point-Mass · Coalescing" else "1D Smooth Point-Mass",
          tint = accentColor,
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(8.dp)
            .testTag("we_collision_scope_pill"),
        )
      }
      else -> Unit
    }

    val badge = we.stageBadgeLabel
    if (!badge.isNullOrBlank()) {
      StagePill(
        text = badge,
        tint = SecondaryColor,
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(8.dp)
          .testTag("we_stage_badge_${mode.curriculumId.lowercase()}"),
      )
    }
  }
}

@Composable
private fun StagePill(
  text: String,
  tint: Color,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  Text(
    text = text,
    style = LabTokens.typography.microLabel,
    color = tint,
    modifier = modifier
      .background(colors.canvasBg.copy(alpha = 0.86f), RoundedCornerShape(6.dp))
      .border(1.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
      .padding(horizontal = 8.dp, vertical = 4.dp),
  )
}

private fun DrawScope.drawConstantWork(
  p: WorkEnergyVisualPayload.ConstantWorkDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  tm: TextMeasurer,
) {
  val ox = size.width * 0.28f
  val oy = size.height * 0.62f
  val maxSpan = min(size.width * 0.56f, size.height * 0.42f)

  // Baseline axis
  drawLine(axis, Offset(24f, oy), Offset(size.width - 24f, oy), strokeWidth = 1.6f)
  drawCircle(textPrimary, radius = 6f, center = Offset(ox, oy))

  val dLen = abs(p.dx).coerceAtLeast(1e-6)
  val fMag = hypot(p.fx, p.fy).coerceAtLeast(1e-6)
  val dDraw = if (hypot(p.dx, p.dy) < 1e-6) 0f else (maxSpan * 0.78f)
  val fDraw = if (hypot(p.fx, p.fy) < 1e-6) 0f else (maxSpan * 0.68f)

  val dEnd = Offset(ox + (p.dx / dLen).toFloat() * dDraw, oy - (p.dy / dLen).toFloat() * dDraw)
  val fEnd = Offset(ox + (p.fx / fMag).toFloat() * fDraw, oy - (p.fy / fMag).toFloat() * fDraw)
  val fParEnd = Offset(ox + (p.fx / fMag).toFloat() * fDraw, oy)

  // Displacement vector Δr
  if (dDraw > 0f) {
    drawWeArrow(Offset(ox, oy), dEnd, SecondaryColor, 4.5f)
    drawWeLabel(tm, "Δr", dEnd + Offset(-12f, 10f), SecondaryColor)
  }

  // Projection F∥
  if (fDraw > 0f && dDraw > 0f) {
    drawLine(textMuted.copy(alpha = 0.75f), fEnd, fParEnd, strokeWidth = 2f, pathEffect = WeLightDash)
    drawLine(PositiveColor, Offset(ox, oy), fParEnd, strokeWidth = 3.5f)
    drawWeLabel(tm, "F∥", Offset((ox + fParEnd.x) * 0.5f - 10f, oy + 10f), PositiveColor)
  }

  // Force vector F
  if (fDraw > 0f) {
    drawWeArrow(Offset(ox, oy), fEnd, accent, 4.5f)
    drawWeLabel(tm, "F", fEnd + Offset(6f, -14f), accent)
  }

  // Angle arc θ
  val deg = p.angleDeg
  if (deg != null && fDraw > 0f && dDraw > 0f) {
    val arcR = 38f
    drawArc(
      color = NegativeColor,
      startAngle = 0f,
      sweepAngle = -deg.toFloat().coerceIn(-180f, 180f),
      useCenter = false,
      topLeft = Offset(ox - arcR, oy - arcR),
      size = Size(arcR * 2f, arcR * 2f),
      style = Stroke(width = 2.5f),
    )
    drawWeLabel(tm, "θ=${fmt(deg, 0)}°", Offset(ox + arcR + 6f, oy - 24f), NegativeColor)
  }

  // Signed work bar at bottom
  val barY = size.height * 0.84f
  val barCenterX = size.width * 0.5f
  val halfBar = size.width * 0.38f
  val norm = (p.workJ / max(1.0, abs(p.workJ) * 1.15)).toFloat()
  drawLine(axis, Offset(barCenterX - halfBar, barY), Offset(barCenterX + halfBar, barY), 2f)
  drawLine(textPrimary, Offset(barCenterX, barY - 10f), Offset(barCenterX, barY + 10f), 2f)
  val barColor = if (p.workJ >= 0.0) PositiveColor else NegativeColor
  val wPx = halfBar * norm.coerceIn(-1f, 1f)
  drawRoundRect(
    color = barColor.copy(alpha = 0.78f),
    topLeft = Offset(min(barCenterX, barCenterX + wPx), barY - 7f),
    size = Size(abs(wPx), 14f),
    cornerRadius = CornerRadius(4f, 4f),
  )
  drawWeLabel(tm, "W = ${fmt(p.workJ, 2)} J", Offset(20f, 16f), textPrimary, bold = true)
}

private fun DrawScope.drawVariableWork(
  p: WorkEnergyVisualPayload.VariableWorkPlot,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  tm: TextMeasurer,
) {
  val pts = p.samples
  if (pts.size < 2) return
  val padL = 46f
  val padR = 24f
  val padT = 34f
  val padB = 34f
  val plotW = (size.width - padL - padR).coerceAtLeast(40f)
  val plotH = (size.height - padT - padB).coerceAtLeast(40f)

  val xMin = pts.minOf { it.x }
  val xMax = pts.maxOf { it.x }.let { if (it - xMin < 1e-6) xMin + 1.0 else it }
  var yMin = pts.minOf { it.y }
  var yMax = pts.maxOf { it.y }
  if (!p.isPathMode) {
    yMin = min(yMin, 0.0)
    yMax = max(yMax, 0.0)
  }
  val ySpan = (yMax - yMin).let { if (it < 1e-6) 1.0 else it * 1.15 }
  val yMid = 0.5 * (yMax + yMin)
  val loY = yMid - 0.5 * ySpan
  val hiY = yMid + 0.5 * ySpan

  fun mapX(x: Double) = padL + ((x - xMin) / (xMax - xMin)).toFloat() * plotW
  fun mapY(y: Double) = padT + ((hiY - y) / (hiY - loY)).toFloat() * plotH

  if (!p.isPathMode) {
    val zeroY = mapY(0.0)
    drawLine(axis, Offset(padL, zeroY), Offset(padL + plotW, zeroY), 1.8f)
    drawLine(axis, Offset(padL, padT), Offset(padL, padT + plotH), 1.6f)

    // Signed shaded area under F(x)
    for (i in 0 until pts.size - 1) {
      val a = pts[i]
      val b = pts[i + 1]
      val avg = 0.5 * (a.y + b.y)
      val fill = if (avg >= 0.0) PositiveColor.copy(alpha = 0.25f) else NegativeColor.copy(alpha = 0.25f)
      val quad = Path().apply {
        moveTo(mapX(a.x), zeroY)
        lineTo(mapX(a.x), mapY(a.y))
        lineTo(mapX(b.x), mapY(b.y))
        lineTo(mapX(b.x), zeroY)
        close()
      }
      drawPath(quad, color = fill)
    }
  } else {
    drawLine(axis.copy(alpha = 0.45f), Offset(padL, mapY(0.0)), Offset(padL + plotW, mapY(0.0)), 1.2f, pathEffect = WeLightDash)
  }

  val curve = Path()
  pts.forEachIndexed { idx, pt ->
    val o = Offset(mapX(pt.x), mapY(pt.y))
    if (idx == 0) curve.moveTo(o.x, o.y) else curve.lineTo(o.x, o.y)
  }
  drawPath(curve, color = accent, style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))

  if (p.isPathMode) {
    p.tangentArrows.forEach { (start, end) ->
      drawWeArrow(Offset(mapX(start.x), mapY(start.y)), Offset(mapX(end.x), mapY(end.y)), SecondaryColor, 2.6f)
    }
    drawCircle(PositiveColor, 5f, Offset(mapX(pts.first().x), mapY(pts.first().y)))
    drawCircle(NegativeColor, 5f, Offset(mapX(pts.last().x), mapY(pts.last().y)))
  }

  drawWeLabel(tm, "W = ${fmt(p.workJ, 3)} J", Offset(padL, 10f), textPrimary, bold = true)
  drawWeLabel(tm, p.xLabel, Offset(size.width - padR - 46f, size.height - 20f), textMuted)
  drawWeLabel(tm, p.yLabel, Offset(8f, padT), textMuted)
}

private fun DrawScope.drawKineticEnergy(
  p: WorkEnergyVisualPayload.KineticEnergyDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  surfaceSubtle: Color,
  tm: TextMeasurer,
) {
  val pts = p.curvePoints
  if (pts.size < 2) return
  val padL = 44f
  val padT = 32f
  val padR = 24f
  val splitY = size.height * 0.72f
  val plotW = (size.width - padL - padR).coerceAtLeast(40f)
  val plotH = (splitY - padT - 12f).coerceAtLeast(40f)

  val vMax = pts.maxOf { it.x }.coerceAtLeast(1.0)
  val kMax = max(pts.maxOf { it.y }, max(p.k0, p.k1)).coerceAtLeast(1.0) * 1.1
  fun mapX(v: Double) = padL + (v / vMax).toFloat() * plotW
  fun mapY(k: Double) = padT + ((kMax - k) / kMax).toFloat() * plotH

  drawLine(axis, Offset(padL, padT + plotH), Offset(padL + plotW, padT + plotH), 1.8f)
  drawLine(axis, Offset(padL, padT), Offset(padL, padT + plotH), 1.8f)

  val curve = Path()
  pts.forEachIndexed { idx, pt ->
    val o = Offset(mapX(pt.x), mapY(pt.y))
    if (idx == 0) curve.moveTo(o.x, o.y) else curve.lineTo(o.x, o.y)
  }
  drawPath(curve, color = accent, style = Stroke(width = 3.5f, cap = StrokeCap.Round))

  val p0 = Offset(mapX(p.v0), mapY(p.k0))
  val p1 = Offset(mapX(p.v1), mapY(p.k1))
  drawCircle(SecondaryColor, 6.5f, p0)
  drawCircle(if (p.deltaK >= 0) PositiveColor else NegativeColor, 7f, p1)
  drawWeLabel(tm, "K₀", p0 + Offset(-8f, -20f), SecondaryColor)
  drawWeLabel(tm, "K₁", p1 + Offset(-8f, -20f), if (p.deltaK >= 0) PositiveColor else NegativeColor)

  // Bottom comparison bars
  val barTop = size.height * 0.79f
  val barMaxW = (size.width - padL - padR - 50f).coerceAtLeast(60f)
  drawWeLabel(tm, "K₀", Offset(14f, barTop - 2f), SecondaryColor)
  drawRoundRect(surfaceSubtle, Offset(padL, barTop), Size(barMaxW, 11f), CornerRadius(4f, 4f))
  drawRoundRect(SecondaryColor, Offset(padL, barTop), Size((barMaxW * (p.k0 / kMax).toFloat()).coerceIn(2f, barMaxW), 11f), CornerRadius(4f, 4f))

  val bar2Top = barTop + 20f
  val k1Color = if (p.deltaK >= 0) PositiveColor else NegativeColor
  drawWeLabel(tm, "K₁", Offset(14f, bar2Top - 2f), k1Color)
  drawRoundRect(surfaceSubtle, Offset(padL, bar2Top), Size(barMaxW, 11f), CornerRadius(4f, 4f))
  drawRoundRect(k1Color, Offset(padL, bar2Top), Size((barMaxW * (p.k1 / kMax).toFloat()).coerceIn(2f, barMaxW), 11f), CornerRadius(4f, 4f))

  drawWeLabel(tm, "K(v) = ½mv²   ΔK = ${fmt(p.deltaK, 1)} J", Offset(padL, 10f), textPrimary, bold = true)
  drawWeLabel(tm, "v (m/s)", Offset(size.width - 70f, splitY - 12f), textMuted)
}

private fun DrawScope.drawPotentialEnergy(
  p: WorkEnergyVisualPayload.PotentialEnergyDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  tm: TextMeasurer,
) {
  val pts = p.curvePoints
  if (pts.size < 2) return
  val padL = 46f
  val padR = 24f
  val padT = 32f
  val padB = 34f
  val plotW = (size.width - padL - padR).coerceAtLeast(40f)
  val plotH = (size.height - padT - padB).coerceAtLeast(40f)

  val xMin = pts.minOf { it.x }
  val xMax = pts.maxOf { it.x }.let { if (it - xMin < 1e-6) xMin + 1.0 else it }
  val yMin = min(pts.minOf { it.y }, 0.0)
  val yMax = max(pts.maxOf { it.y }, 0.0)
  val ySpan = (yMax - yMin).let { if (it < 1e-6) 1.0 else it * 1.15 }
  val yMid = 0.5 * (yMax + yMin)
  val loY = yMid - 0.5 * ySpan
  val hiY = yMid + 0.5 * ySpan

  fun mapX(x: Double) = padL + ((x - xMin) / (xMax - xMin)).toFloat() * plotW
  fun mapY(y: Double) = padT + ((hiY - y) / (hiY - loY)).toFloat() * plotH

  val zeroY = mapY(0.0)
  drawLine(axis, Offset(padL, zeroY), Offset(padL + plotW, zeroY), 1.8f, pathEffect = WeDash)
  drawLine(axis, Offset(padL, padT), Offset(padL, padT + plotH), 1.6f)

  val curve = Path()
  pts.forEachIndexed { idx, pt ->
    val o = Offset(mapX(pt.x), mapY(pt.y))
    if (idx == 0) curve.moveTo(o.x, o.y) else curve.lineTo(o.x, o.y)
  }
  drawPath(curve, color = accent, style = Stroke(width = 3.5f, cap = StrokeCap.Round))

  val mx = mapX(p.xMarker.coerceIn(xMin, xMax))
  val my = mapY(p.uMarker.coerceIn(loY, hiY))
  drawLine(SecondaryColor.copy(alpha = 0.65f), Offset(mx, zeroY), Offset(mx, my), 2f, pathEffect = WeLightDash)
  drawCircle(SecondaryColor, 7f, Offset(mx, my))

  drawWeLabel(tm, p.referenceNote, Offset(padL, 10f), textPrimary, bold = true)
  drawWeLabel(tm, "U = 0", Offset(padL + 6f, zeroY - 18f), textMuted)
  drawWeLabel(tm, p.xLabel, Offset(size.width - 74f, size.height - 20f), textMuted)
}

private fun DrawScope.drawConservativeField(
  p: WorkEnergyVisualPayload.ConservativeFieldDiagram,
  accent: Color,
  errorColor: Color,
  textPrimary: Color,
  textMuted: Color,
  tm: TextMeasurer,
) {
  val padL = 36f
  val padR = 26f
  val padT = 36f
  val padB = 34f
  val plotW = (size.width - padL - padR).coerceAtLeast(40f)
  val plotH = (size.height - padT - padB).coerceAtLeast(40f)

  val allPts = p.pathA + p.pathB + listOf(WePlotPoint(0.0, 0.0), WePlotPoint(1.0, 1.0))
  val xMin = allPts.minOf { it.x } - 0.1
  val xMax = allPts.maxOf { it.x } + 0.1
  val yMin = allPts.minOf { it.y } - 0.1
  val yMax = allPts.maxOf { it.y } + 0.1
  fun mapX(x: Double) = padL + ((x - xMin) / (xMax - xMin)).toFloat() * plotW
  fun mapY(y: Double) = padT + ((yMax - y) / (yMax - yMin)).toFloat() * plotH

  // Quiver field
  p.arrows.forEach { (start, end) ->
    drawWeArrow(
      Offset(mapX(start.x), mapY(start.y)),
      Offset(mapX(end.x), mapY(end.y)),
      textMuted.copy(alpha = 0.52f),
      1.8f,
      headLen = 7f,
    )
  }

  // Path A (solid) & Path B (dashed)
  drawPolyline(p.pathA.map { Offset(mapX(it.x), mapY(it.y)) }, PositiveColor, 3.6f, null)
  drawPolyline(p.pathB.map { Offset(mapX(it.x), mapY(it.y)) }, if (p.isConservative) SecondaryColor else errorColor, 3.2f, WeDash)

  val startPt = p.pathA.firstOrNull()
  val endPt = p.pathA.lastOrNull()
  if (startPt != null) drawCircle(textPrimary, 5.5f, Offset(mapX(startPt.x), mapY(startPt.y)))
  if (endPt != null) drawCircle(accent, 6f, Offset(mapX(endPt.x), mapY(endPt.y)))

  val tag = if (p.is3DProjection) "3D proj. · " else ""
  val diff = abs(p.workA - p.workB)
  drawWeLabel(tm, "${tag}ΔW = ${fmt(diff, 4)} J · |∇×F| = ${fmt(p.maxCurl, 3)}", Offset(padL, 10f), textPrimary, bold = true)
  drawWeLabel(tm, "A: solid (${fmt(p.workA, 3)} J)   B: dashed (${fmt(p.workB, 3)} J)", Offset(padL, size.height - 22f), textMuted)
}

private fun DrawScope.drawDissipativeWork(
  p: WorkEnergyVisualPayload.DissipativeWorkDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  tm: TextMeasurer,
) {
  if (p.preset == DissipativeModelPreset.COULOMB_FRICTION) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.54f
    val floorY = cy + 32f
    drawLine(axis, Offset(30f, floorY), Offset(size.width - 30f, floorY), 2.5f)
    // Block
    drawRoundRect(
      color = accent.copy(alpha = 0.25f),
      topLeft = Offset(cx - 42f, cy - 28f),
      size = Size(84f, 60f),
      cornerRadius = CornerRadius(6f, 6f),
    )
    drawRoundRect(
      color = accent,
      topLeft = Offset(cx - 42f, cy - 28f),
      size = Size(84f, 60f),
      cornerRadius = CornerRadius(6f, 6f),
      style = Stroke(2.5f),
    )
    // Applied force right
    if (abs(p.appliedForceN) > 0.1) {
      val len = (abs(p.appliedForceN) * 2.2).toFloat().coerceIn(36f, size.width * 0.28f)
      val dir = if (p.appliedForceN >= 0) 1f else -1f
      drawWeArrow(Offset(cx + dir * 42f, cy), Offset(cx + dir * (42f + len), cy), SecondaryColor, 4f)
      drawWeLabel(tm, "F_app=${fmt(p.appliedForceN, 1)}N", Offset(cx + dir * 46f - if (dir < 0) 90f else 0f, cy - 24f), SecondaryColor)
    }
    // Friction force opposing
    if (abs(p.frictionForceN) > 0.1) {
      val len = (abs(p.frictionForceN) * 2.2).toFloat().coerceIn(30f, size.width * 0.26f)
      drawWeArrow(Offset(cx - 42f, floorY - 8f), Offset(cx - 42f - len, floorY - 8f), NegativeColor, 4f)
      drawWeLabel(tm, "f=${fmt(p.frictionForceN, 1)}N", Offset(cx - 42f - len, floorY - 30f), NegativeColor)
    }
    drawWeLabel(tm, "W_nc = ${fmt(p.workNonConservativeJ, 2)} J   E_diss = ${fmt(p.energyDissipatedJ, 2)} J", Offset(22f, 16f), textPrimary, bold = true)
    drawWeLabel(tm, if (p.isStatic) "Static hold (no slip)" else "Sliding distance d = ${fmt(p.pathLengthM, 2)} m", Offset(22f, size.height - 24f), textMuted)
    return
  }

  // Speed decay curve for drag & sampled trajectory
  val pts = p.speedPoints
  if (pts.size < 2) return
  val padL = 44f
  val padR = 24f
  val padT = 38f
  val padB = 34f
  val plotW = (size.width - padL - padR).coerceAtLeast(40f)
  val plotH = (size.height - padT - padB).coerceAtLeast(40f)
  val xMax = pts.maxOf { it.x }.coerceAtLeast(0.1)
  val yMax = pts.maxOf { it.y }.coerceAtLeast(0.5) * 1.15
  fun mapX(x: Double) = padL + (x / xMax).toFloat() * plotW
  fun mapY(y: Double) = padT + ((yMax - y) / yMax).toFloat() * plotH

  drawLine(axis, Offset(padL, padT + plotH), Offset(padL + plotW, padT + plotH), 1.8f)
  drawLine(axis, Offset(padL, padT), Offset(padL, padT + plotH), 1.8f)
  drawPolyline(pts.map { Offset(mapX(it.x), mapY(it.y)) }, NegativeColor, 3.2f, null)
  if (p.preset == DissipativeModelPreset.SAMPLED_TRAJECTORY) {
    pts.forEach { pt -> drawCircle(accent, 3.5f, Offset(mapX(pt.x), mapY(pt.y))) }
  }
  drawWeLabel(tm, "W_nc = ${fmt(p.workNonConservativeJ, 2)} J   E_diss = ${fmt(p.energyDissipatedJ, 2)} J", Offset(padL, 12f), textPrimary, bold = true)
  drawWeLabel(tm, "t (s)", Offset(size.width - 54f, size.height - 20f), textMuted)
  drawWeLabel(tm, "v (m/s)", Offset(8f, padT - 4f), textMuted)
}

private fun DrawScope.drawEnergyTheorem(
  p: WorkEnergyVisualPayload.EnergyTheoremBarDiagram,
  accent: Color,
  errorColor: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  tm: TextMeasurer,
) {
  val bars = listOf(
    Triple("K₀", p.k0, SecondaryColor),
    Triple("U₀", p.u0, EnergyPurple),
    Triple("E₀", p.e0, textPrimary),
    Triple("W_nc", p.wNc, if (p.wNc >= 0) PositiveColor else NegativeColor),
    Triple("K₁", p.k1, SecondaryColor),
    Triple("U₁", p.u1, EnergyPurple),
    Triple("E₁", p.e1, if (p.theoremSatisfied) accent else errorColor),
  )
  val padL = 22f
  val padR = 22f
  val padT = 56f
  val padB = 42f
  val plotW = (size.width - padL - padR).coerceAtLeast(60f)
  val plotH = (size.height - padT - padB).coerceAtLeast(60f)
  val maxAbs = bars.maxOf { abs(it.second) }.coerceAtLeast(10.0) * 1.18
  val minVal = min(0.0, bars.minOf { it.second })
  val maxVal = max(0.0, bars.maxOf { it.second })
  val span = max(maxVal - minVal, maxAbs * 0.5).coerceAtLeast(10.0) * 1.12
  val hi = maxVal + 0.08 * span
  val lo = hi - span
  val zeroY = padT + ((hi - 0.0) / (hi - lo)).toFloat() * plotH

  drawLine(axis, Offset(padL, zeroY), Offset(padL + plotW, zeroY), 1.8f)

  val slotW = plotW / bars.size
  val barW = slotW * 0.58f
  bars.forEachIndexed { i, (label, value, color) ->
    val cx = padL + slotW * (i + 0.5f)
    val yVal = padT + ((hi - value) / (hi - lo)).toFloat() * plotH
    val top = min(zeroY, yVal)
    val h = abs(zeroY - yVal).coerceAtLeast(2f)
    drawRoundRect(
      color = color.copy(alpha = 0.85f),
      topLeft = Offset(cx - barW * 0.5f, top),
      size = Size(barW, h),
      cornerRadius = CornerRadius(4f, 4f),
    )
    drawWeLabel(tm, label, Offset(cx - 14f, size.height - 26f), textMuted)
  }

  drawWeLabel(tm, "Res: ${fmt(p.residualJ, 2)} J   ΔE: ${fmt(p.driftJ, 2)} J", Offset(padL, size.height - 46f), textPrimary)
}

private fun DrawScope.drawConservationDrift(
  p: WorkEnergyVisualPayload.ConservationDriftPlot,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  playbackProbeFrac: Float?,
  tm: TextMeasurer,
) {
  if (p.kPoints.size < 2) return
  val padL = 46f
  val padR = 20f
  val topStart = 32f
  val topEnd = size.height * 0.56f
  val botStart = size.height * 0.66f
  val botEnd = size.height - 24f
  val plotW = (size.width - padL - padR).coerceAtLeast(40f)
  val tMax = p.tMaxS.coerceAtLeast(0.1)

  fun mapX(t: Double) = padL + (t / tMax).toFloat().coerceIn(0f, 1f) * plotW

  // Top pane: K(t), U(t), E(t)
  val eMax = max(p.ePoints.maxOf { it.y }, max(p.kPoints.maxOf { it.y }, p.uPoints.maxOf { it.y })).coerceAtLeast(0.1) * 1.12
  fun mapTopY(e: Double) = topStart + ((eMax - e) / eMax).toFloat() * (topEnd - topStart)
  drawLine(axis, Offset(padL, topEnd), Offset(padL + plotW, topEnd), 1.5f)
  drawPolyline(p.kPoints.map { Offset(mapX(it.x), mapTopY(it.y)) }, SecondaryColor, 2.5f, null)
  drawPolyline(p.uPoints.map { Offset(mapX(it.x), mapTopY(it.y)) }, EnergyPurple, 2.5f, null)
  drawPolyline(p.ePoints.map { Offset(mapX(it.x), mapTopY(it.y)) }, PositiveColor, 2.8f, null)

  // Bottom pane: DOPRI5 vs Verlet drift
  val allDrift = p.dopriDriftPoints.map { abs(it.y) } + p.symplecticDriftPoints.map { abs(it.y) }
  val dMax = (allDrift.maxOrNull() ?: 1e-4).coerceAtLeast(1e-6) * 1.25
  val botMid = 0.5f * (botStart + botEnd)
  val botHalf = 0.5f * (botEnd - botStart)
  fun mapBotY(d: Double) = botMid - (d / dMax).toFloat().coerceIn(-1f, 1f) * botHalf
  drawLine(axis, Offset(padL, botMid), Offset(padL + plotW, botMid), 1.4f, pathEffect = WeLightDash)
  drawPolyline(p.symplecticDriftPoints.map { Offset(mapX(it.x), mapBotY(it.y)) }, NegativeColor, 2.2f, null)
  drawPolyline(p.dopriDriftPoints.map { Offset(mapX(it.x), mapBotY(it.y)) }, accent, 2.2f, WeDash)

  // Playback cursor
  val frac = playbackProbeFrac ?: (p.tProbeS / tMax).toFloat().coerceIn(0f, 1f)
  val cx = padL + frac * plotW
  drawLine(textPrimary.copy(alpha = 0.72f), Offset(cx, topStart), Offset(cx, botEnd), 1.8f, pathEffect = WeLightDash)

  drawWeLabel(tm, "K(cyan) · U(purple) · E(green)", Offset(padL, 10f), textPrimary)
  drawWeLabel(tm, "Drift ΔE(t): Verlet(amber) vs DOPRI5(dash)", Offset(padL, botStart - 16f), textMuted)
}

private fun DrawScope.drawPowerEfficiency(
  p: WorkEnergyVisualPayload.PowerEfficiencyDiagram,
  accent: Color,
  errorColor: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  surfaceSubtle: Color,
  tm: TextMeasurer,
) {
  // Vector half (top)
  val ox = size.width * 0.24f
  val oy = size.height * 0.36f
  val fMag = hypot(p.fx, p.fy).coerceAtLeast(1e-6)
  val vMag = hypot(p.vx, p.vy).coerceAtLeast(1e-6)
  val span = min(size.width * 0.3f, size.height * 0.25f)
  drawWeArrow(Offset(ox, oy), Offset(ox + (p.vx / vMag).toFloat() * span, oy - (p.vy / vMag).toFloat() * span), SecondaryColor, 4f)
  drawWeArrow(Offset(ox, oy), Offset(ox + (p.fx / fMag).toFloat() * span * 0.9f, oy - (p.fy / fMag).toFloat() * span * 0.9f), accent, 4f)
  drawWeLabel(tm, "v", Offset(ox + span + 6f, oy - 8f), SecondaryColor)
  drawWeLabel(tm, "F", Offset(ox + (p.fx / fMag).toFloat() * span * 0.9f + 6f, oy - (p.fy / fMag).toFloat() * span * 0.9f - 12f), accent)

  // Power readout bars on top-right
  val rx = size.width * 0.54f
  val rMaxW = size.width * 0.38f
  val pMax = max(10.0, max(abs(p.pInstW), abs(p.pAvgW))) * 1.15
  drawWeLabel(tm, "P_inst = ${fmt(p.pInstW, 1)} W", Offset(rx, size.height * 0.16f), textPrimary)
  drawRoundRect(surfaceSubtle, Offset(rx, size.height * 0.25f), Size(rMaxW, 12f), CornerRadius(4f, 4f))
  drawRoundRect(
    if (p.pInstW >= 0) PositiveColor else NegativeColor,
    Offset(rx, size.height * 0.25f),
    Size((rMaxW * abs(p.pInstW / pMax).toFloat()).coerceIn(2f, rMaxW), 12f),
    CornerRadius(4f, 4f),
  )
  drawWeLabel(tm, "P_avg = ${fmt(p.pAvgW, 1)} W", Offset(rx, size.height * 0.36f), textMuted)
  drawRoundRect(surfaceSubtle, Offset(rx, size.height * 0.45f), Size(rMaxW, 12f), CornerRadius(4f, 4f))
  drawRoundRect(
    SecondaryColor,
    Offset(rx, size.height * 0.45f),
    Size((rMaxW * abs(p.pAvgW / pMax).toFloat()).coerceIn(2f, rMaxW), 12f),
    CornerRadius(4f, 4f),
  )

  // Un-clamped Efficiency Gauge: -50% .. 0% .. 100% .. 150%
  val gL = 24f
  val gR = size.width - 24f
  val gW = (gR - gL).coerceAtLeast(80f)
  val gY = size.height * 0.74f
  fun etaX(eta: Double) = gL + (((eta - (-0.5)) / 2.0).coerceIn(0.0, 1.0)).toFloat() * gW

  // Background zones
  drawRoundRect(errorColor.copy(alpha = 0.22f), Offset(etaX(-0.5), gY - 8f), Size(etaX(0.0) - etaX(-0.5), 16f), CornerRadius(4f, 4f))
  drawRoundRect(PositiveColor.copy(alpha = 0.18f), Offset(etaX(0.0), gY - 8f), Size(etaX(1.0) - etaX(0.0), 16f), CornerRadius(4f, 4f))
  drawRoundRect(NegativeColor.copy(alpha = 0.26f), Offset(etaX(1.0), gY - 8f), Size(etaX(1.5) - etaX(1.0), 16f), CornerRadius(4f, 4f))

  val x0 = etaX(0.0)
  val xVal = etaX(p.efficiency)
  val valColor = when (p.regime) {
    EfficiencyRegime.NEGATIVE_OUTPUT -> errorColor
    EfficiencyRegime.OVER_UNITY -> NegativeColor
    EfficiencyRegime.UNIT_IDEAL -> SecondaryColor
    else -> PositiveColor
  }
  drawRoundRect(valColor, Offset(min(x0, xVal), gY - 5f), Size(abs(xVal - x0).coerceAtLeast(3f), 10f), CornerRadius(3f, 3f))
  drawLine(axis, Offset(x0, gY - 14f), Offset(x0, gY + 14f), 2f)
  drawLine(textPrimary, Offset(etaX(1.0), gY - 14f), Offset(etaX(1.0), gY + 14f), 2f)

  drawWeLabel(tm, "Efficiency η = ${fmt(p.efficiency * 100.0, 1)}% (un-clamped)", Offset(gL, gY - 34f), valColor, bold = true)
  drawWeLabel(tm, "−50%", Offset(gL, gY + 18f), textMuted)
  drawWeLabel(tm, "0%", Offset(x0 - 8f, gY + 18f), textMuted)
  drawWeLabel(tm, "100%", Offset(etaX(1.0) - 18f, gY + 18f), textMuted)
  drawWeLabel(tm, "150%", Offset(gR - 36f, gY + 18f), textMuted)
}

private fun DrawScope.drawMomentumVectors(
  p: WorkEnergyVisualPayload.MomentumVectorDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  tm: TextMeasurer,
) {
  val ox = size.width * 0.36f
  val oy = size.height * 0.56f
  val maxMag = max(1.0, max(hypot(p.p1x, p.p1y), max(hypot(p.p2x, p.p2y), hypot(p.pTotX, p.pTotY)))) * 1.2
  val scale = min(size.width * 0.36f, size.height * 0.36f) / maxMag.toFloat()

  drawLine(axis.copy(alpha = 0.5f), Offset(24f, oy), Offset(size.width - 24f, oy), 1.2f, pathEffect = WeLightDash)
  drawLine(axis.copy(alpha = 0.5f), Offset(ox, 28f), Offset(ox, size.height - 28f), 1.2f, pathEffect = WeLightDash)

  val o = Offset(ox, oy)
  val tip1 = Offset(ox + p.p1x.toFloat() * scale, oy - p.p1y.toFloat() * scale)
  val tipTot = Offset(tip1.x + p.p2x.toFloat() * scale, tip1.y - p.p2y.toFloat() * scale)
  drawWeArrow(o, tip1, SecondaryColor, 4f)
  drawWeArrow(tip1, tipTot, EnergyPurple, 4f)
  drawWeArrow(o, tipTot, PositiveColor, 4.5f)

  // Center-of-mass velocity indicator near bottom
  val vMag = hypot(p.vCmX, p.vCmY)
  if (vMag > 1e-4) {
    val vScale = (min(size.width, size.height) * 0.14f) / max(1.0, vMag).toFloat()
    val vStart = Offset(size.width * 0.72f, size.height * 0.80f)
    val vEnd = Offset(vStart.x + p.vCmX.toFloat() * vScale, vStart.y - p.vCmY.toFloat() * vScale)
    drawWeArrow(vStart, vEnd, accent, 3.5f)
    drawWeLabel(tm, "v_cm", vStart + Offset(-12f, 12f), accent)
  }

  drawWeLabel(tm, "p₁", (o + tip1) * 0.5f + Offset(-12f, -16f), SecondaryColor)
  drawWeLabel(tm, "p₂", (tip1 + tipTot) * 0.5f + Offset(6f, -14f), EnergyPurple)
  drawWeLabel(tm, "P_sys = p₁ + p₂", Offset(22f, 14f), textPrimary, bold = true)
  drawWeLabel(tm, "|P_sys| = ${fmt(hypot(p.pTotX, p.pTotY), 2)} kg·m/s", Offset(22f, size.height - 22f), textMuted)
}

private fun DrawScope.drawImpulseArea(
  p: WorkEnergyVisualPayload.ImpulseAreaPlot,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  playbackProbeFrac: Float?,
  tm: TextMeasurer,
) {
  val pts = p.forcePoints
  if (pts.size < 2) return
  val padL = 44f
  val padR = 20f
  val padT = 34f
  val padB = 34f
  val plotW = (size.width - padL - padR).coerceAtLeast(40f)
  val plotH = (size.height - padT - padB).coerceAtLeast(40f)
  val tMax = p.durationS.coerceAtLeast(0.05)
  val fMax = max(1.0, pts.maxOf { abs(it.y) }) * 1.18
  fun mapX(t: Double) = padL + (t / tMax).toFloat().coerceIn(0f, 1f) * plotW
  fun mapY(f: Double) = padT + 0.5f * plotH - (f / fMax).toFloat() * 0.48f * plotH

  val zeroY = mapY(0.0)
  drawLine(axis, Offset(padL, zeroY), Offset(padL + plotW, zeroY), 1.8f)

  for (i in 0 until pts.size - 1) {
    val a = pts[i]
    val b = pts[i + 1]
    val avg = 0.5 * (a.y + b.y)
    val fill = if (avg >= 0.0) PositiveColor.copy(alpha = 0.28f) else NegativeColor.copy(alpha = 0.28f)
    val quad = Path().apply {
      moveTo(mapX(a.x), zeroY)
      lineTo(mapX(a.x), mapY(a.y))
      lineTo(mapX(b.x), mapY(b.y))
      lineTo(mapX(b.x), zeroY)
      close()
    }
    drawPath(quad, fill)
  }

  drawPolyline(pts.map { Offset(mapX(it.x), mapY(it.y)) }, accent, 3f, null)

  val fAvg = p.averageForceN
  if (fAvg != null) {
    val yAvg = mapY(fAvg)
    drawLine(SecondaryColor, Offset(padL, yAvg), Offset(padL + plotW, yAvg), 2f, pathEffect = WeDash)
    drawWeLabel(tm, "F_avg", Offset(padL + plotW - 44f, yAvg - 18f), SecondaryColor)
  }

  val frac = playbackProbeFrac ?: (p.tProbeS / tMax).toFloat().coerceIn(0f, 1f)
  val cx = padL + frac * plotW
  drawLine(textPrimary.copy(alpha = 0.8f), Offset(cx, padT), Offset(cx, padT + plotH), 2f, pathEffect = WeLightDash)

  drawWeLabel(tm, "J = ∫F dt = ${fmt(p.impulseNs, 3)} N·s", Offset(padL, 10f), textPrimary, bold = true)
  drawWeLabel(tm, "t (s)", Offset(size.width - 54f, size.height - 20f), textMuted)
}

private fun DrawScope.drawMomentumBalance(
  p: WorkEnergyVisualPayload.MomentumBalanceDiagram,
  accent: Color,
  errorColor: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  tm: TextMeasurer,
) {
  val ox = size.width * 0.22f
  val oy = size.height * 0.62f
  val maxMag = max(
    2.0,
    listOf(hypot(p.p0x, p.p0y), hypot(p.predX, p.predY), hypot(p.p1x, p.p1y)).maxOrNull() ?: 2.0,
  ) * 1.18
  val scale = min(size.width * 0.54f, size.height * 0.42f) / maxMag.toFloat()

  drawLine(axis.copy(alpha = 0.45f), Offset(24f, oy), Offset(size.width - 24f, oy), 1.2f, pathEffect = WeLightDash)
  val o = Offset(ox, oy)
  val p0Tip = Offset(ox + p.p0x.toFloat() * scale, oy - p.p0y.toFloat() * scale)
  val predTip = Offset(ox + p.predX.toFloat() * scale, oy - p.predY.toFloat() * scale)
  val p1Tip = Offset(ox + p.p1x.toFloat() * scale, oy - p.p1y.toFloat() * scale)

  drawWeArrow(o, p0Tip, SecondaryColor, 4f)
  if (hypot(p.jx, p.jy) > 1e-4) {
    drawWeArrow(p0Tip, predTip, NegativeColor, 3.6f)
    drawWeLabel(tm, "+J_ext", (p0Tip + predTip) * 0.5f + Offset(-10f, -18f), NegativeColor)
  }
  drawWeArrow(o, p1Tip, if (p.balanced) PositiveColor else errorColor, 4.5f)
  if (!p.balanced && p.residualMag > 1e-4) {
    drawLine(errorColor, predTip, p1Tip, 2.8f, pathEffect = WeDash)
    drawWeLabel(tm, "r", (predTip + p1Tip) * 0.5f + Offset(6f, -12f), errorColor)
  }

  drawWeLabel(tm, "p₀", (o + p0Tip) * 0.5f + Offset(-12f, 8f), SecondaryColor)
  drawWeLabel(tm, "p₁", p1Tip + Offset(6f, -12f), if (p.balanced) PositiveColor else errorColor)
  drawWeLabel(
    tm,
    if (p.balanced) "Balanced · |r| = ${fmt(p.residualMag, 3)}" else "Residual |r| = ${fmt(p.residualMag, 3)} kg·m/s",
    Offset(22f, 14f),
    textPrimary,
    bold = true,
  )
  drawWeLabel(tm, "Predicted p₀ + J_ext vs actual p₁", Offset(22f, size.height - 22f), textMuted)
}

private fun DrawScope.drawCollisionStage(
  p: WorkEnergyVisualPayload.CollisionStageDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  textMuted: Color,
  surfaceSubtle: Color,
  playbackProbeFrac: Float?,
  tm: TextMeasurer,
) {
  val frac = playbackProbeFrac ?: (p.tProbeS / p.tMaxS.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f)
  val trackY = size.height * 0.52f
  val trackL = 28f
  val trackR = size.width - 28f
  val impactX = (trackL + trackR) * 0.5f

  drawLine(axis, Offset(trackL, trackY + 26f), Offset(trackR, trackY + 26f), 2.5f)

  val r1 = (14f + 3.2f * sqrt(p.m1Kg.coerceAtLeast(0.2)).toFloat()).coerceIn(16f, 28f)
  val r2 = (14f + 3.2f * sqrt(p.m2Kg.coerceAtLeast(0.2)).toFloat()).coerceIn(16f, 28f)
  val pxPerMeter = ((trackR - trackL) * 0.045f).coerceIn(12f, 28f)

  val u = (frac - 0.5f) * 2f // -1..0 before, 0..1 after
  val dt = u * (p.tMaxS * 0.5).toFloat()
  val before = frac < 0.5f

  val x1 = if (before) {
    (impactX - r1 + p.v1Before.toFloat() * dt * pxPerMeter).coerceIn(trackL + r1, trackR - r1)
  } else {
    (impactX - r1 + p.v1After.toFloat() * dt * pxPerMeter).coerceIn(trackL + r1, trackR - r1)
  }
  val x2 = if (before) {
    (impactX + r2 + p.v2Before.toFloat() * dt * pxPerMeter).coerceIn(trackL + r2, trackR - r2)
  } else {
    val sep = if (p.isCoalescing) r1 + r2 else r2 + r2
    (impactX + (if (p.isCoalescing) r2 else r2) + p.v2After.toFloat() * dt * pxPerMeter)
      .coerceIn(trackL + sep * 0.2f, trackR - r2)
  }

  val body1X = if (!before && p.isCoalescing) {
    (impactX + p.v1After.toFloat() * dt * pxPerMeter - r1 * 0.55f).coerceIn(trackL + r1, trackR - r1 - r2)
  } else {
    x1
  }
  val body2X = if (!before && p.isCoalescing) {
    body1X + r1 + r2 - 6f
  } else {
    x2
  }

  drawCircle(SecondaryColor.copy(alpha = 0.25f), r1, Offset(body1X, trackY + 26f - r1))
  drawCircle(SecondaryColor, r1, Offset(body1X, trackY + 26f - r1), style = Stroke(2.6f))
  drawCircle(AccentPink.copy(alpha = 0.25f), r2, Offset(body2X, trackY + 26f - r2))
  drawCircle(AccentPink, r2, Offset(body2X, trackY + 26f - r2), style = Stroke(2.6f))

  val v1 = if (before) p.v1Before else p.v1After
  val v2 = if (before) p.v2Before else p.v2After
  if (abs(v1) > 0.1) {
    val len = (v1 * 5.0).toFloat().coerceIn(-56f, 56f)
    drawWeArrow(Offset(body1X, trackY + 26f - 2f * r1 - 10f), Offset(body1X + len, trackY + 26f - 2f * r1 - 10f), SecondaryColor, 3f)
  }
  if (abs(v2) > 0.1) {
    val len = (v2 * 5.0).toFloat().coerceIn(-56f, 56f)
    drawWeArrow(Offset(body2X, trackY + 26f - 2f * r2 - 10f), Offset(body2X + len, trackY + 26f - 2f * r2 - 10f), AccentPink, 3f)
  }

  // KE before/after/loss stacked bar at bottom
  val barL = 28f
  val barW = (size.width - 56f).coerceAtLeast(80f)
  val barY = size.height * 0.78f
  val keRef = p.keBefore.coerceAtLeast(1.0)
  val afterW = (barW * (p.keAfter / keRef).toFloat()).coerceIn(0f, barW)
  val lossW = (barW - afterW).coerceAtLeast(0f)

  drawRoundRect(surfaceSubtle, Offset(barL, barY), Size(barW, 14f), CornerRadius(4f, 4f))
  drawRoundRect(PositiveColor.copy(alpha = 0.85f), Offset(barL, barY), Size(afterW, 14f), CornerRadius(4f, 4f))
  if (lossW > 2f) {
    drawRoundRect(NegativeColor.copy(alpha = 0.85f), Offset(barL + afterW, barY), Size(lossW, 14f), CornerRadius(4f, 4f))
  }

  val phaseLabel = when {
    !before && p.isCoalescing -> "AFTER (COALESCED)"
    before -> "BEFORE IMPACT"
    else -> "AFTER IMPACT"
  }
  drawWeLabel(tm, phaseLabel, Offset(28f, size.height * 0.2f), textPrimary, bold = true)
  drawWeLabel(tm, "KE kept: ${fmt(p.keAfter, 1)} J   Loss: ${fmt(p.keLoss, 1)} J", Offset(barL, barY + 18f), textMuted)
}

private fun DrawScope.drawWeGrid(gridColor: Color) {
  val step = 42f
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

private fun DrawScope.drawPolyline(
  points: List<Offset>,
  color: Color,
  strokeWidth: Float,
  effect: PathEffect?,
) {
  if (points.size < 2) return
  val path = Path().apply {
    moveTo(points.first().x, points.first().y)
    for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
  }
  drawPath(path, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect))
}

private fun DrawScope.drawWeArrow(
  start: Offset,
  end: Offset,
  color: Color,
  strokeWidth: Float,
  headLen: Float = 11f,
) {
  if (hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble()) < 2.0) return
  drawLine(color, start, end, strokeWidth = strokeWidth, cap = StrokeCap.Round)
  val ang = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
  val p1 = Offset(end.x - (headLen * cos(ang - 0.48)).toFloat(), end.y - (headLen * sin(ang - 0.48)).toFloat())
  val p2 = Offset(end.x - (headLen * cos(ang + 0.48)).toFloat(), end.y - (headLen * sin(ang + 0.48)).toFloat())
  val head = Path().apply {
    moveTo(end.x, end.y)
    lineTo(p1.x, p1.y)
    lineTo(p2.x, p2.y)
    close()
  }
  drawPath(head, color = color)
}

private fun DrawScope.drawWeLabel(
  tm: TextMeasurer,
  text: String,
  topLeft: Offset,
  color: Color,
  bold: Boolean = false,
) {
  val style = TextStyle(
    color = color,
    fontSize = 11.sp,
    fontFamily = FontFamily.Monospace,
    fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
  )
  val layout = tm.measure(text, style)
  val safeX = topLeft.x.coerceIn(4f, (size.width - layout.size.width - 4f).coerceAtLeast(4f))
  val safeY = topLeft.y.coerceIn(4f, (size.height - layout.size.height - 4f).coerceAtLeast(4f))
  drawText(layout, topLeft = Offset(safeX, safeY))
}

private fun fmt(value: Double, precision: Int): String =
  if (!value.isFinite()) "—" else String.format(Locale.US, "%.${precision}f", value)
