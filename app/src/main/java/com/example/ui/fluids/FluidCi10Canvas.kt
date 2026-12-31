package com.example.ui.fluids

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import com.example.physics.Vec2
import com.example.physics.fluids.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val Ci10Dash = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)
private val Ci10Cyan = Color(0xFF38BDF8)
private val Ci10Amber = Color(0xFFF59E0B)
private val Ci10Green = Color(0xFF34D399)
private val Ci10Red = Color(0xFFF87171)
private val Ci10Pink = Color(0xFFF472B6)

/**
 * Distinct dark-instrument Canvas renderers for CI-10 (`F9–F28`).
 * Renders strictly pre-computed facade DTOs with zero physics duplication.
 */
internal fun DrawScope.drawFluidCi10Extension(
  payload: FluidVisualPayload,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
): Boolean {
  when (payload) {
    is FluidVisualPayload.AtmosphericPressure -> drawAtmospheric(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Manometer -> drawManometer(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Buoyancy -> drawBuoyancyBlock(payload.eval, accent, axis, tp, tm, null)
    is FluidVisualPayload.Archimedes -> drawBuoyancyBlock(payload.eval.base, accent, axis, tp, tm, "F_b=${f1(payload.eval.base.base.buoyantForceN)}N = W_disp=${f1(payload.eval.displacedFluidWeightN)}N")
    is FluidVisualPayload.FloatingSinking -> drawFloatingSinking(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.ApparentWeight -> drawApparentWeight(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.CentreOfBuoyancy -> drawHullSection(payload.eval, null, accent, axis, tp, tm)
    is FluidVisualPayload.FloatingStability -> drawHullSection(payload.eval.base, payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Streamlines -> drawStreamlines(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Pathlines -> drawPathlines(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Streaklines -> drawStreaklines(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.SteadyUnsteady -> drawSteadyUnsteady(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.LaminarFlow -> drawLaminarPipe(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.TurbulentFlow -> drawTurbulentPipe(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.CompressibleFlow -> drawCompressible(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.IncompressibleFlow -> drawIncompressible(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Continuity -> drawContinuityNozzle(payload.eval.area1M2, payload.eval.area2M2, payload.eval.velocity1MPerS, payload.eval.velocity2MPerS, "ρ₁A₁v₁ = ρ₂A₂v₂ = ${f2(payload.eval.massFlow1KgPerS)} kg/s", accent, axis, tp, tm)
    is FluidVisualPayload.VolumeFlowRate -> drawVolumeFlow(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.MassFlowRate -> drawContinuityNozzle(payload.eval.area1M2, payload.eval.area2M2, payload.eval.velocity1MPerS, payload.eval.velocity2MPerS, "ṁ = ${f2(payload.eval.massFlowKgPerS)} kg/s (Q₁=${f2(payload.eval.q1M3PerS)} → Q₂=${f2(payload.eval.q2M3PerS)} m³/s)", accent, axis, tp, tm)
    is FluidVisualPayload.Bernoulli -> drawBernoulli(payload.eval, accent, axis, tp, tm)
    else -> return drawFluidCi11Extension(payload, accent, axis, tp, tm)
  }
  return true
}

private fun f1(v: Double) = String.format(Locale.US, "%.1f", v)
private fun f2(v: Double) = String.format(Locale.US, "%.2f", v)

private fun DrawScope.drawArrow(start: Offset, end: Offset, color: Color, strokeWidth: Float = 2.8f, head: Float = 8f) {
  if (hypot(end.x - start.x, end.y - start.y) < 3f) return
  drawLine(color, start, end, strokeWidth, cap = StrokeCap.Round)
  val a = atan2(end.y - start.y, end.x - start.x)
  drawLine(color, end, Offset(end.x - head * cos(a - 0.5f), end.y - head * sin(a - 0.5f)), strokeWidth * 0.8f)
  drawLine(color, end, Offset(end.x - head * cos(a + 0.5f), end.y - head * sin(a + 0.5f)), strokeWidth * 0.8f)
}

private fun DrawScope.drawCurve(pts: List<Pair<Double, Double>>, x0: Float, y0: Float, w: Float, h: Float, minX: Double, maxX: Double, minY: Double, maxY: Double, c: Color, stroke: Float = 2.8f, dash: PathEffect? = null) {
  if (pts.size < 2) return
  val rx = (maxX - minX).coerceAtLeast(1e-9)
  val ry = (maxY - minY).coerceAtLeast(1e-9)
  val path = Path()
  pts.forEachIndexed { i, (x, y) ->
    val px = x0 + ((x - minX) / rx * w).toFloat().coerceIn(0f, w)
    val py = y0 + h - ((y - minY) / ry * h).toFloat().coerceIn(0f, h)
    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
  }
  drawPath(path, c, style = Stroke(stroke, cap = StrokeCap.Round, pathEffect = dash))
}

private fun DrawScope.drawWorldPolyline(pts: List<Vec2>, cx: Float, cy: Float, scale: Float, c: Color, stroke: Float = 2.4f, dash: PathEffect? = null) {
  if (pts.size < 2) return
  val p = Path()
  pts.forEachIndexed { i, v ->
    val sx = cx + (v.x * scale).toFloat()
    val sy = cy - (v.y * scale).toFloat()
    if (i == 0) p.moveTo(sx, sy) else p.lineTo(sx, sy)
  }
  drawPath(p, c, style = Stroke(stroke, cap = StrokeCap.Round, pathEffect = dash))
}

private fun DrawScope.drawAtmospheric(e: AtmosphericPressureEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 54f; val y0 = 52f; val w = size.width - 96f; val h = size.height - 96f
  val tropY = y0 + h - (11.0 / 20.0 * h).toFloat()
  drawRect(Ci10Cyan.copy(alpha = 0.08f), Offset(x0, tropY), Size(w, y0 + h - tropY))
  drawLine(axis.copy(alpha = 0.6f), Offset(x0, tropY), Offset(x0 + w, tropY), 1.4f, pathEffect = Ci10Dash)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.6f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.6f)
  val swapped = e.profileKmToKPa.map { it.second to it.first }
  drawCurve(swapped, x0, y0, w, h, 0.0, 105.0, 0.0, 20.0, accent, 3f)
  val qx = x0 + (e.absoluteAtmPressurePa / 1000.0 / 105.0 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (e.altitudeM / 20_000.0 * h).toFloat().coerceIn(0f, h)
  drawCircle(Ci10Amber, 7f, Offset(qx, qy))
  drawLabel(tm, "ISA P(z) kPa vs Altitude (0–20 km)", x0, 16f, tp)
  drawLabel(tm, "Tropopause 11 km", x0 + w - 120f, tropY - 16f, axis, 9.5f)
}

private fun DrawScope.drawManometer(e: ManometerEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.45f; val botY = size.height * 0.78f; val tubeW = 28f; val halfSpan = 86f
  val legH = 160f
  val headPx = (e.verticalHeadM / 1.5 * 54.0).toFloat().coerceIn(-56f, 56f)
  val midY = botY - 82f
  val leftY = midY + headPx * 0.5f
  val rightY = midY - headPx * 0.5f
  val fColor = if (e.manometerFluid == FluidSubstancePreset.MERCURY) Color(0xFF94A3B8) else Ci10Cyan

  if (e.kind == ManometerKind.INCLINED_U_TUBE) {
    val ang = Math.toRadians(e.inclinationDeg)
    val endX = cx + 110f * cos(ang).toFloat()
    val endY = botY - 110f * sin(ang).toFloat()
    drawLine(fColor.copy(alpha = 0.75f), Offset(cx - halfSpan, botY), Offset(cx + 10f, botY), tubeW, StrokeCap.Round)
    drawLine(fColor.copy(alpha = 0.75f), Offset(cx - halfSpan, botY), Offset(cx - halfSpan, leftY), tubeW, StrokeCap.Round)
    drawLine(fColor.copy(alpha = 0.75f), Offset(cx + 10f, botY), Offset(endX, endY), tubeW * 0.7f, StrokeCap.Round)
    drawLine(axis, Offset(cx - halfSpan, botY), Offset(cx + 10f, botY), 1.5f)
    drawLabel(tm, "θ = ${f1(e.inclinationDeg)}°,  L = ${f2(e.readingLengthM)} m,  h = ${f2(e.verticalHeadM)} m", 24f, 20f, tp)
  } else {
    // Vertical U-tube
    drawRect(fColor.copy(alpha = 0.65f), Offset(cx - halfSpan, leftY), Size(tubeW, botY - leftY))
    drawRect(fColor.copy(alpha = 0.65f), Offset(cx + halfSpan - tubeW, rightY), Size(tubeW, botY - rightY))
    drawRect(fColor.copy(alpha = 0.65f), Offset(cx - halfSpan, botY - tubeW), Size(halfSpan * 2f, tubeW))
    if (e.kind == ManometerKind.DIFFERENTIAL_MULTI_FLUID) {
      drawRect(accent.copy(alpha = 0.45f), Offset(cx - halfSpan, botY - legH), Size(tubeW, max(4f, leftY - (botY - legH))))
      drawRect(accent.copy(alpha = 0.45f), Offset(cx + halfSpan - tubeW, botY - legH), Size(tubeW, max(4f, rightY - (botY - legH))))
    }
    drawRect(axis, Offset(cx - halfSpan, botY - legH), Size(tubeW, legH), style = Stroke(2f))
    drawRect(axis, Offset(cx + halfSpan - tubeW, botY - legH), Size(tubeW, legH), style = Stroke(2f))
    drawLine(Ci10Amber, Offset(cx - halfSpan - 12f, leftY), Offset(cx + halfSpan + 12f, leftY), 1.4f, pathEffect = Ci10Dash)
    drawLine(Ci10Red, Offset(cx - halfSpan - 12f, rightY), Offset(cx + halfSpan + 12f, rightY), 1.4f, pathEffect = Ci10Dash)
    drawLabel(tm, "P_A", cx - halfSpan + 2f, botY - legH - 18f, tp)
    drawLabel(tm, "P_B", cx + halfSpan - tubeW + 2f, botY - legH - 18f, tp)
  }
  drawLabel(tm, "ΔP = ${f2(e.deltaPPa / 1000.0)} kPa  (${e.manometerFluid.label})", 24f, botY + 18f, accent)
}

private fun DrawScope.drawBuoyancyBlock(e: BuoyancyEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer, banner: String?) {
  val tx = 44f; val ty = 52f; val tw = size.width * 0.42f; val th = size.height - 96f
  val waterY = ty + th * 0.28f
  drawRect(Ci10Cyan.copy(alpha = 0.24f), Offset(tx, waterY), Size(tw, ty + th - waterY))
  drawRect(axis, Offset(tx, ty), Size(tw, th), style = Stroke(2f))
  val boxS = min(tw, th) * 0.36f
  val sub = e.submergedFraction.toFloat().coerceIn(0f, 1f)
  val bx = tx + (tw - boxS) * 0.5f
  val by = waterY - boxS * (1f - sub)
  drawRect(accent.copy(alpha = 0.8f), Offset(bx, by), Size(boxS, boxS))
  val bcx = bx + boxS * 0.5f; val bcy = by + boxS * 0.5f
  val scaleF = 55f / max(1.0, max(e.base.buoyantForceN, e.base.objectWeightN)).toFloat()
  drawArrow(Offset(bcx - 10f, bcy), Offset(bcx - 10f, bcy - (e.base.buoyantForceN * scaleF).toFloat()), Ci10Green, 3.2f)
  drawArrow(Offset(bcx + 10f, bcy), Offset(bcx + 10f, bcy + (e.base.objectWeightN * scaleF).toFloat()), Ci10Red, 3.2f)
  drawLabel(tm, banner ?: "F_b=${f1(e.base.buoyantForceN)}N (up)  W=${f1(e.base.objectWeightN)}N (down)", 24f, 18f, tp)

  val rx = size.width * 0.58f
  drawLabel(tm, "ρ_obj = ${f1(e.objectDensityKgM3)} kg/m³", rx, ty + 16f, tp)
  drawLabel(tm, "ρ_fluid = ${f1(e.fluidPreset.properties.densityKgM3)} kg/m³", rx, ty + 38f, Ci10Cyan)
  drawLabel(tm, "V_sub = ${f2(e.displacedVolumeM3 * 1000.0)} L (${(sub * 100).toInt()}%)", rx, ty + 60f, accent)
  drawLabel(tm, "Regime: ${e.regime.label}", rx, ty + 88f, if (e.regime == BuoyancyRegime.FLOATS) Ci10Green else Ci10Amber)
}

private fun DrawScope.drawFloatingSinking(e: FloatingSinkingEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  drawBuoyancyBlock(e.base, accent, axis, tp, tm, "ρ_obj / ρ_fluid = ${f2(e.densityRatio)} → ${e.base.regime.label}")
  val x0 = size.width * 0.54f; val y0 = size.height * 0.50f; val w = size.width * 0.40f; val h = size.height * 0.36f
  drawLine(axis, Offset(x0, y0 + h * 0.5f), Offset(x0 + w, y0 + h * 0.5f), 1.4f, pathEffect = Ci10Dash)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.4f)
  drawCurve(e.regimeCurve, x0, y0, w, h, 0.2, 2.5, -1.0, 2.0, Ci10Cyan, 2.6f)
  val qx = x0 + ((e.densityRatio - 0.2) / 2.3 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (((1.0 - e.densityRatio) / e.densityRatio + 1.0) / 3.0 * h).toFloat().coerceIn(0f, h)
  drawCircle(Ci10Amber, 6.5f, Offset(qx, qy))
  drawLabel(tm, "a/g vs ρ_o/ρ_f", x0, y0 - 18f, tp, 9.5f)
}

private fun DrawScope.drawApparentWeight(e: ApparentWeightEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  drawBuoyancyBlock(e.base, accent, axis, tp, tm, "W_true=${f1(e.trueWeightN)}N  W_app=${f1(e.apparentWeightN)}N")
  val bx = size.width * 0.56f; val by = size.height * 0.78f; val bw = 40f; val maxH = size.height * 0.42f
  val maxW = max(1.0, e.trueWeightN)
  val hT = (e.trueWeightN / maxW * maxH).toFloat()
  val hB = (e.buoyantForceN / maxW * maxH).toFloat().coerceAtMost(maxH)
  val hA = (e.apparentWeightN / maxW * maxH).toFloat()
  drawRect(Ci10Red.copy(alpha = 0.75f), Offset(bx, by - hT), Size(bw, hT))
  drawRect(Ci10Green.copy(alpha = 0.75f), Offset(bx + bw + 18f, by - hB), Size(bw, hB))
  drawRect(Ci10Amber.copy(alpha = 0.85f), Offset(bx + (bw + 18f) * 2f, by - hA), Size(bw, hA))
  drawLabel(tm, "True   F_b   App.", bx, by + 6f, tp, 9.5f)
}

private fun DrawScope.drawHullSection(cb: CentreOfBuoyancyEval, stab: FloatingStabilityEval?, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = if (stab != null) size.width * 0.34f else size.width * 0.5f
  val wlY = size.height * 0.52f
  drawRect(Ci10Cyan.copy(alpha = 0.22f), Offset(16f, wlY), Size(size.width * (if (stab != null) 0.56f else 0.94f), size.height - wlY - 16f))
  drawLine(Ci10Cyan, Offset(16f, wlY), Offset(size.width * (if (stab != null) 0.56f else 0.94f), wlY), 1.8f, pathEffect = Ci10Dash)

  val sc = 26f
  val bw = (cb.beamM * sc).toFloat().coerceIn(60f, 160f)
  val hh = (cb.hullDepthM * sc).toFloat().coerceIn(48f, 92f)
  val dr = (cb.draftM * sc).toFloat().coerceIn(14f, hh - 6f)
  val keelY = wlY + dr

  rotate(degrees = -cb.heelAngleDeg.toFloat(), pivot = Offset(cx, wlY)) {
    drawRect(accent.copy(alpha = 0.35f), Offset(cx - bw * 0.5f, keelY - hh), Size(bw, hh))
    drawRect(axis, Offset(cx - bw * 0.5f, keelY - hh), Size(bw, hh), style = Stroke(2.2f))
    val gY = keelY - (cb.kgHeightM * sc).toFloat()
    val bY = keelY - (cb.kbHeightM * sc).toFloat()
    val mY = bY - (cb.stability.bmM * sc).toFloat()
    val bX = cx + (cb.bLateralShiftM * sc).toFloat().coerceIn(-bw * 0.45f, bw * 0.45f)
    drawCircle(Ci10Red, 6f, Offset(cx, gY))
    drawCircle(Ci10Green, 6f, Offset(bX, bY))
    drawCircle(Ci10Amber, 6f, Offset(cx, mY))
    drawLabel(tm, "G", cx + 8f, gY - 8f, Ci10Red)
    drawLabel(tm, "B", bX + 8f, bY - 8f, Ci10Green)
    drawLabel(tm, "M", cx + 8f, mY - 8f, Ci10Amber)
  }
  drawLabel(tm, "GM = ${f2(cb.stability.metacentricHeightGmM)} m (${cb.stability.statusLabel})", 18f, 16f, if (cb.stability.isStable) Ci10Green else Ci10Red)

  if (stab != null) {
    val x0 = size.width * 0.62f; val y0 = 56f; val w = size.width * 0.33f; val h = size.height - 104f
    val maxGz = max(0.3, stab.stabilityCurveDegToGz.maxOfOrNull { abs(it.second) } ?: 0.5)
    drawLine(axis, Offset(x0, y0 + h * 0.5f), Offset(x0 + w, y0 + h * 0.5f), 1.4f, pathEffect = Ci10Dash)
    drawLine(axis, Offset(x0 + w * 0.5f, y0), Offset(x0 + w * 0.5f, y0 + h), 1.4f)
    drawCurve(stab.stabilityCurveDegToGz, x0, y0, w, h, -25.0, 25.0, -maxGz, maxGz, accent, 2.6f)
    val qx = x0 + ((stab.heelAngleDeg + 25.0) / 50.0 * w).toFloat().coerceIn(0f, w)
    val qy = y0 + h - ((stab.rightingArmGzM + maxGz) / (2 * maxGz) * h).toFloat().coerceIn(0f, h)
    drawCircle(Ci10Amber, 6f, Offset(qx, qy))
    drawLabel(tm, "GZ(θ) Righting Arm", x0, 32f, tp, 9.5f)
  }
}

private fun DrawScope.drawStreamlines(e: StreamlinesEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val cy = size.height * 0.52f
  val sc = min(size.width, size.height) * 0.19f
  e.streamlines.forEach { pts -> drawWorldPolyline(pts, cx, cy, sc, accent.copy(alpha = 0.85f), 2.2f) }
  e.sampleVectors.forEach { (pt, v) ->
    val spd = hypot(v.x, v.y).coerceAtLeast(1e-4)
    val len = (spd / e.freeStreamU * 14.0).toFloat().coerceIn(6f, 22f)
    val sx = cx + (pt.x * sc).toFloat(); val sy = cy - (pt.y * sc).toFloat()
    drawArrow(Offset(sx, sy), Offset(sx + (v.x / spd * len).toFloat(), sy - (v.y / spd * len).toFloat()), Ci10Amber.copy(alpha = 0.85f), 1.6f, 5f)
  }
  e.obstacleRadiusM?.let { r ->
    drawCircle(axis.copy(alpha = 0.35f), (r * sc).toFloat(), Offset(cx, cy))
    drawCircle(tp.copy(alpha = 0.7f), (r * sc).toFloat(), Offset(cx, cy), style = Stroke(2f))
  }
  drawLabel(tm, "Instantaneous Streamlines (EF-8 DP54) · ${e.preset.label}", 16f, 16f, tp)
}

private fun DrawScope.drawPathlines(e: PathlinesEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.14f; val cy = size.height * 0.54f
  val sc = min(size.width * 0.18f, size.height * 0.24f)
  drawWorldPolyline(e.instantStreamline, cx, cy, sc, axis.copy(alpha = 0.8f), 2f, Ci10Dash)
  val cols = listOf(Ci10Cyan, Ci10Green, accent)
  e.pathlines.forEachIndexed { idx, pts ->
    drawWorldPolyline(pts, cx, cy, sc, cols[idx % cols.size], 2.8f)
    pts.lastOrNull()?.let { p -> drawCircle(cols[idx % cols.size], 6.5f, Offset(cx + (p.x * sc).toFloat(), cy - (p.y * sc).toFloat())) }
  }
  drawCircle(Ci10Amber, 6f, Offset(cx, cy))
  drawLabel(tm, "Pathlines (solid) vs Streamline at t=${f1(e.currentTimeS)}s (dashed)", 16f, 16f, tp)
}

private fun DrawScope.drawStreaklines(e: StreaklinesEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.14f; val cy = size.height * 0.54f
  val sc = min(size.width * 0.18f, size.height * 0.24f)
  drawWorldPolyline(e.instantStreamline, cx, cy, sc, axis.copy(alpha = 0.75f), 2f, Ci10Dash)
  drawWorldPolyline(e.referencePathline, cx, cy, sc, Ci10Cyan.copy(alpha = 0.75f), 2.2f)
  drawWorldPolyline(e.streakline, cx, cy, sc, Ci10Amber, 3.2f)
  e.streakline.forEach { p -> drawCircle(Ci10Amber, 3f, Offset(cx + (p.x * sc).toFloat(), cy - (p.y * sc).toFloat())) }
  drawCircle(Ci10Red, 6f, Offset(cx, cy))
  drawLabel(tm, "Streakline (amber dye) · Pathline (cyan) · Streamline (dashed)", 16f, 16f, tp)
}

private fun DrawScope.drawSteadyUnsteady(e: SteadyUnsteadyEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 48f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 104f
  val maxV = max(e.baseSpeedU + e.ampV + 0.5, 2.5)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  drawCurve(e.velocityTimeSeriesSteady, x0, y0, w, h, 0.0, 6.0, 0.0, maxV, Ci10Green, 2.6f, Ci10Dash)
  drawCurve(e.velocityTimeSeriesUnsteady, x0, y0, w, h, 0.0, 6.0, 0.0, maxV, accent, 3f)
  val qx = x0 + (e.timeS / 6.0 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (e.unsteadySpeedMPerS / maxV * h).toFloat().coerceIn(0f, h)
  drawCircle(Ci10Amber, 7f, Offset(qx, qy))
  drawLabel(tm, "Eulerian |v(t)|: Steady (green dashed) vs Unsteady (solid)", x0, 18f, tp)
}

private fun DrawScope.drawLaminarPipe(e: LaminarFlowEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 48f; val y0 = 58f; val w = size.width - 96f; val h = size.height - 116f
  val cy = y0 + h * 0.5f; val halfH = h * 0.5f
  drawLine(tp, Offset(x0, y0), Offset(x0 + w, y0), 3f)
  drawLine(tp, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 3f)
  // Orderly parallel ribbon streamlines
  for (k in -3..3) {
    val ry = cy + k * halfH * 0.26f
    drawLine(Ci10Cyan.copy(alpha = 0.28f), Offset(x0, ry), Offset(x0 + w, ry), 1.5f)
  }
  val prof = Path()
  e.profileRToU.forEachIndexed { i, (rf, uNorm) ->
    val px = x0 + (uNorm / 2.2 * w * 0.72).toFloat()
    val py = cy - (rf * halfH).toFloat()
    if (i == 0) prof.moveTo(px, py) else prof.lineTo(px, py)
  }
  drawPath(prof, accent, style = Stroke(3.2f, cap = StrokeCap.Round))
  for (k in -4..4 step 2) {
    val rf = k / 5.0
    val uNorm = 2.0 * (1.0 - rf * rf)
    drawArrow(Offset(x0, (cy - rf * halfH).toFloat()), Offset(x0 + (uNorm / 2.2 * w * 0.72).toFloat(), (cy - rf * halfH).toFloat()), Ci10Amber, 2f, 6f)
  }
  drawLabel(tm, "Laminar Parabolic Poiseuille Profile (Re=${f1(e.reynoldsNumber)})", x0, 20f, if (e.assumptionWarning != null) Ci10Red else tp)
}

private fun DrawScope.drawTurbulentPipe(e: TurbulentFlowEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 36f; val y0 = 56f; val w = size.width * 0.48f; val h = size.height - 108f
  val cy = y0 + h * 0.5f; val halfH = h * 0.5f
  drawLine(tp, Offset(x0, y0), Offset(x0 + w, y0), 2.5f)
  drawLine(tp, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 2.5f)
  val lamP = Path(); val turbP = Path()
  e.laminarProfileRef.forEachIndexed { i, (rf, uN) ->
    val px = x0 + (uN / 2.2 * w * 0.92).toFloat(); val py = cy - (rf * halfH).toFloat()
    if (i == 0) lamP.moveTo(px, py) else lamP.lineTo(px, py)
  }
  e.turbulentMeanProfile.forEachIndexed { i, (rf, uN) ->
    val px = x0 + (uN / 2.2 * w * 0.92).toFloat(); val py = cy - (rf * halfH).toFloat()
    if (i == 0) turbP.moveTo(px, py) else turbP.lineTo(px, py)
  }
  drawPath(lamP, axis.copy(alpha = 0.65f), style = Stroke(2f, pathEffect = Ci10Dash))
  drawPath(turbP, accent, style = Stroke(3f, cap = StrokeCap.Round))
  drawLabel(tm, "1/7-Power vs Parabolic", x0, 20f, tp, 9.5f)

  val fx = size.width * 0.56f; val fw = size.width * 0.39f
  drawLine(axis, Offset(fx, cy), Offset(fx + fw, cy), 1.2f, pathEffect = Ci10Dash)
  drawCurve(e.fluctuatingSignal, fx, y0, fw, h, 0.0, 1.0, -0.15, 0.15, Ci10Amber, 2.4f)
  drawLabel(tm, "Illustrative u'(t)/U (NOT CFD)", fx, 20f, Ci10Amber, 9.5f)
}

private fun DrawScope.drawCompressible(e: CompressibleFlowEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 48f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 104f
  val m1x = x0 + (1.0 / 3.5 * w).toFloat()
  drawLine(Ci10Red.copy(alpha = 0.5f), Offset(m1x, y0), Offset(m1x, y0 + h), 1.6f, pathEffect = Ci10Dash)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  drawCurve(e.machCurveRhoRatio, x0, y0, w, h, 0.0, 3.5, 0.0, 1.05, Ci10Cyan, 2.8f)
  drawCurve(e.machCurvePRatio, x0, y0, w, h, 0.0, 3.5, 0.0, 1.05, Ci10Amber, 2.4f, Ci10Dash)
  val qx = x0 + (e.mach / 3.5 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (e.isentropic.rhoOverRho0 / 1.05 * h).toFloat().coerceIn(0f, h)
  drawCircle(accent, 7f, Offset(qx, qy))
  drawLabel(tm, "ρ/ρ₀ (cyan) & p/p₀ (amber dashed) vs Mach M", x0, 18f, tp)
  drawLabel(tm, "M=1", m1x - 10f, y0 + 4f, Ci10Red, 9.5f)
}

private fun DrawScope.drawIncompressible(e: IncompressibleFlowEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 48f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 104f
  val m03x = x0 + (0.3 / 1.2 * w).toFloat()
  drawRect(Ci10Green.copy(alpha = 0.12f), Offset(x0, y0), Size(m03x - x0, h))
  drawLine(Ci10Green, Offset(m03x, y0), Offset(m03x, y0 + h), 1.6f, pathEffect = Ci10Dash)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  drawCurve(e.machThresholdCurve, x0, y0, w, h, 0.0, 1.2, 0.0, 50.0, accent, 2.8f)
  val qx = x0 + (e.machNumber / 1.2 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (e.densityChangePct / 50.0 * h).toFloat().coerceIn(0f, h)
  drawCircle(if (e.isIncompressibleValid) Ci10Green else Ci10Red, 7f, Offset(qx, qy))
  drawLabel(tm, "%Δρ vs Mach (green zone: M ≤ 0.3)", x0, 18f, tp)
}

private fun DrawScope.drawContinuityNozzle(a1: Double, a2: Double, v1: Double, v2: Double, footer: String, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 40f; val xMid = size.width * 0.5f; val x1 = size.width - 40f
  val cy = size.height * 0.50f
  val maxA = max(a1, a2).coerceAtLeast(0.01)
  val h1 = (a1 / maxA * size.height * 0.28).toFloat().coerceIn(18f, 82f)
  val h2 = (a2 / maxA * size.height * 0.28).toFloat().coerceIn(14f, 82f)
  val duct = Path().apply {
    moveTo(x0, cy - h1); lineTo(xMid - 30f, cy - h1); lineTo(xMid + 30f, cy - h2); lineTo(x1, cy - h2)
    lineTo(x1, cy + h2); lineTo(xMid + 30f, cy + h2); lineTo(xMid - 30f, cy + h1); lineTo(x0, cy + h1); close()
  }
  drawPath(duct, Ci10Cyan.copy(alpha = 0.2f))
  drawPath(duct, axis, style = Stroke(2.2f))
  val maxV = max(v1, v2).coerceAtLeast(0.1)
  drawArrow(Offset(x0 + 20f, cy), Offset(x0 + 20f + (v1 / maxV * 80.0).toFloat(), cy), Ci10Green, 3.5f)
  drawArrow(Offset(x1 - 105f, cy), Offset(x1 - 105f + (v2 / maxV * 85.0).toFloat(), cy), accent, 3.5f)
  drawLabel(tm, "v₁ = ${f2(v1)} m/s", x0 + 18f, cy - h1 - 22f, Ci10Green)
  drawLabel(tm, "v₂ = ${f2(v2)} m/s", x1 - 108f, cy - h2 - 22f, accent)
  drawLabel(tm, footer, 28f, size.height - 34f, tp)
}

private fun DrawScope.drawVolumeFlow(e: VolumeFlowRateEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.30f; val cy = size.height * 0.50f
  if (e.ductShape == DuctShapePreset.CIRCULAR) {
    drawCircle(Ci10Cyan.copy(alpha = 0.35f), 58f, Offset(cx, cy))
    drawCircle(accent, 58f, Offset(cx, cy), style = Stroke(2.8f))
  } else {
    drawRect(Ci10Cyan.copy(alpha = 0.35f), Offset(cx - 58f, cy - 42f), Size(116f, 84f))
    drawRect(accent, Offset(cx - 58f, cy - 42f), Size(116f, 84f), style = Stroke(2.8f))
  }
  drawLabel(tm, "A = ${String.format(Locale.US, "%.4f", e.areaM2)} m²", cx - 50f, cy + 72f, tp)

  val rx = size.width * 0.56f; val ty = 64f
  drawLabel(tm, "Q = ${String.format(Locale.US, "%.4f", e.qM3PerS)} m³/s", rx, ty, accent)
  drawLabel(tm, "   = ${f2(e.qLPerS)} L/s", rx, ty + 24f, tp)
  drawLabel(tm, "   = ${f1(e.qLPerMin)} L/min", rx, ty + 48f, tp)
  drawLabel(tm, "   = ${f1(e.qGpm)} US GPM", rx, ty + 72f, Ci10Amber)
  drawLabel(tm, "Fill ${f2(e.tankVolumeM3)} m³ in ${if (e.fillTimeS.isFinite()) f1(e.fillTimeS) else "∞"} s", rx, ty + 104f, Ci10Green)
}

private fun DrawScope.drawBernoulli(e: BernoulliEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val baseY = size.height * 0.80f; val w = 52f
  val x1 = size.width * 0.24f; val x2 = size.width * 0.62f
  val maxH = max(e.result.totalHead1M, e.result.totalHead2M).coerceAtLeast(1.0)
  val sc = (size.height * 0.55f) / maxH.toFloat()

  fun drawStack(x: Float, z: Double, hp: Double, hv: Double, tag: String) {
    var y = baseY
    val hz = (max(0.0, z) * sc).toFloat()
    val hh = (max(0.0, hp) * sc).toFloat()
    val hk = (max(0.0, hv) * sc).toFloat()
    drawRect(Ci10Amber.copy(alpha = 0.7f), Offset(x, y - hz), Size(w, hz)); y -= hz
    drawRect(Ci10Cyan.copy(alpha = 0.75f), Offset(x, y - hh), Size(w, hh)); y -= hh
    drawRect(Ci10Green.copy(alpha = 0.85f), Offset(x, y - hk), Size(w, hk))
    drawLabel(tm, tag, x, baseY + 6f, tp)
  }
  drawStack(x1, e.z1M, e.staticHead1M, e.velocityHead1M, "Stn 1")
  drawStack(x2, e.z2M, e.staticHead2M, e.velocityHead2M, "Stn 2")

  val tel1Y = baseY - (e.result.totalHead1M * sc).toFloat()
  val tel2Y = baseY - (e.result.totalHead2M * sc).toFloat()
  drawLine(accent, Offset(x1 - 12f, tel1Y), Offset(x2 + w + 12f, tel2Y), 2.4f, pathEffect = Ci10Dash)
  drawLabel(tm, "TEL (amber=z, cyan=P/ρg, green=v²/2g)", 20f, 16f, tp)
  drawLabel(tm, "P₂ = ${f1(e.result.staticPressure2Pa / 1000.0)} kPa", x2, tel2Y - 22f, if (e.result.staticPressure2Pa < 0) Ci10Red else Ci10Pink)
}
