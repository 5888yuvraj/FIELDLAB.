package com.example.ui.fluids

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import com.example.physics.fluids.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

private val Ci12Dash = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)
private val Ci12Cyan = Color(0xFF38BDF8)
private val Ci12Amber = Color(0xFFF59E0B)
private val Ci12Green = Color(0xFF34D399)
private val Ci12Red = Color(0xFFF87171)
private val Ci12Violet = Color(0xFFA78BFA)

/** Distinct dark-instrument Canvas renderers for CI-12 (`F49–F68`). */
internal fun DrawScope.drawFluidCi12Extension(
  payload: FluidVisualPayload,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
): Boolean {
  when (payload) {
    is FluidVisualPayload.TurbulenceVortices -> drawTurbulenceVortices(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.SurfaceTension -> drawSurfaceTension(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.SurfaceEnergy -> drawSurfaceEnergy(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.CohesionAdhesion -> drawCohesionAdhesion(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.ContactAngle -> drawContactAngle(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.CapillaryRise -> drawCapillaryRise(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Meniscus -> drawMeniscus(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.LaplacePressure -> drawLaplace(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.SoapFilm -> drawSoapFilm(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.CapillaryComparison -> drawCapillaryComparison(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Vorticity -> drawVorticity(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Circulation -> drawCirculation(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.RotationalComparison -> drawRotationalComp(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.PotentialFlow -> drawPotentialFlow(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.LiftDrag -> drawLiftDrag(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Magnus -> drawMagnus(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Aerofoil -> drawAerofoil(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.NormalShock -> drawNormalShock(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.SupersonicFlow -> drawSupersonic(payload.eval, accent, axis, tp, tm)
    else -> return drawFluidCi13Extension(payload, accent, axis, tp, tm)
  }
  return true
}

private fun nf1(v: Double) = String.format(Locale.US, "%.1f", v)
private fun nf2(v: Double) = String.format(Locale.US, "%.2f", v)

private fun DrawScope.vecArr(s: Offset, e: Offset, c: Color, sw: Float = 2f, head: Float = 6f) {
  drawLine(c, s, e, sw, cap = StrokeCap.Round)
  val dx = e.x - s.x; val dy = e.y - s.y
  if (hypot(dx, dy) < 3f) return
  val a = atan2(dy, dx)
  drawLine(c, e, Offset(e.x - head * cos(a - 0.5f), e.y - head * sin(a - 0.5f)), sw)
  drawLine(c, e, Offset(e.x - head * cos(a + 0.5f), e.y - head * sin(a + 0.5f)), sw)
}

private fun DrawScope.curveXY(
  pts: List<Pair<Double, Double>>,
  x0: Float, y0: Float, w: Float, h: Float,
  xMin: Double, xMax: Double, yMin: Double, yMax: Double,
  c: Color, sw: Float = 2.8f, pe: PathEffect? = null,
) {
  if (pts.size < 2) return
  val dx = (xMax - xMin).coerceAtLeast(1e-9)
  val dy = (yMax - yMin).coerceAtLeast(1e-9)
  val p = Path()
  pts.forEachIndexed { i, (x, y) ->
    val px = x0 + ((x - xMin) / dx * w).toFloat().coerceIn(0f, w)
    val py = y0 + h - ((y - yMin) / dy * h).toFloat().coerceIn(0f, h)
    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
  }
  drawPath(p, c, style = Stroke(sw, cap = StrokeCap.Round, pathEffect = pe))
}

private fun DrawScope.drawTurbulenceVortices(e: TurbulenceVorticesEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.34f; val cy = size.height * 0.54f; val sc = min(size.width, size.height) * 0.34f
  drawCircle(if (e.isTurbulentRegime) Ci12Amber.copy(alpha = 0.25f) else Ci12Cyan.copy(alpha = 0.2f), (e.coreRadiusM * sc).toFloat(), Offset(cx, cy))
  val maxV = e.swirlVectors.maxOf { hypot(it.third.first, it.third.second) }.coerceAtLeast(0.5)
  e.swirlVectors.forEach { (x, y, uv) ->
    val sx = cx + (x * sc).toFloat(); val sy = cy - (y * sc).toFloat()
    val len = (hypot(uv.first, uv.second) / maxV * 20f).toFloat()
    val ang = atan2(-uv.second, uv.first)
    vecArr(Offset(sx, sy), Offset(sx + len * cos(ang).toFloat(), sy + len * sin(ang).toFloat()), if (e.isTurbulentRegime) Ci12Amber else Ci12Cyan, 1.5f, 4.5f)
  }
  val gx = size.width * 0.64f; val gy = 58f; val gw = size.width * 0.31f; val gh = size.height - 108f
  drawLine(axis, Offset(gx, gy + gh * 0.5f), Offset(gx + gw, gy + gh * 0.5f), 1.3f, pathEffect = Ci12Dash)
  curveXY(e.fluctuationSeries, gx, gy, gw, gh, 0.0, 1.0, -0.22, 0.22, if (e.isTurbulentRegime) Ci12Red else Ci12Green, 2.5f)
  drawLabel(tm, "Rankine Vortex + ${if (e.isTurbulentRegime) "Illustrative Eddies (NOT CFD)" else "Laminar"}", 24f, 16f, if (e.isTurbulentRegime) Ci12Amber else tp, 9.5f)
  drawLabel(tm, "u'(t)/U", gx, gy - 18f, tp, 9f)
}

private fun DrawScope.drawSurfaceTension(e: SurfaceTensionEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 106f
  val maxG = e.tempCurveToGammaMN.maxOf { it.second }.coerceAtLeast(10.0) * 1.1
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.4f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.4f)
  curveXY(e.tempCurveToGammaMN, x0, y0, w, h, 0.0, 120.0, 0.0, maxG, accent, 3f)
  val qx = x0 + (e.temperatureC / 120.0 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (e.gammaMNPerM / maxG * h).toFloat().coerceIn(0f, h)
  drawCircle(Ci12Amber, 7f, Offset(qx, qy))
  drawLabel(tm, "γ(T) mN/m · ${e.liquid.label} (${nf1(e.gammaMNPerM)} mN/m at ${e.temperatureC.toInt()}°C)", x0, 18f, tp, 9.5f)
}

private fun DrawScope.drawSurfaceEnergy(e: SurfaceEnergyEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 106f
  val maxE = e.energyCurveRadiusToUJ.maxOf { it.second }.coerceAtLeast(1.0) * 1.1
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.4f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.4f)
  curveXY(e.energyCurveRadiusToUJ, x0, y0, w, h, 0.0, 20.0, 0.0, maxE, Ci12Cyan, 2.8f)
  curveXY(e.energyCurveRadiusToUJ.map { it.first to it.second * 2.0 }, x0, y0, w, h, 0.0, 20.0, 0.0, maxE * 2.0, Ci12Amber, 2.4f, Ci12Dash)
  drawLabel(tm, "Surface Energy E(r): Drop (solid, 4πr²γ) vs Bubble (dashed, 8πr²γ)", x0, 18f, tp, 9f)
}

private fun DrawScope.drawCohesionAdhesion(e: CohesionAdhesionEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = size.width * 0.28f; val w = size.width * 0.44f; val y0 = 70f; val h = size.height - 110f
  drawLine(tp, Offset(x0, y0), Offset(x0, y0 + h), 4f)
  drawLine(tp, Offset(x0 + w, y0), Offset(x0 + w, y0 + h), 4f)
  val midY = y0 + h * 0.46f
  val p = Path()
  val fill = Path()
  e.meniscusProfileXToZ.forEachIndexed { i, (xn, zn) ->
    val px = x0 + ((xn + 1.0) * 0.5 * w).toFloat()
    val py = midY - (zn * 58.0).toFloat()
    if (i == 0) { p.moveTo(px, py); fill.moveTo(px, y0 + h); fill.lineTo(px, py) } else { p.lineTo(px, py); fill.lineTo(px, py) }
  }
  fill.lineTo(x0 + w, y0 + h); fill.close()
  drawPath(fill, accent.copy(alpha = 0.28f))
  drawPath(p, accent, style = Stroke(3.2f))
  drawLabel(tm, "θ = ${nf1(e.predictedContactAngleDeg)}° · ${if (e.predictedContactAngleDeg < 90) "Adhesion > Cohesion" else "Cohesion > Adhesion"}", 28f, 20f, tp, 9.5f)
}

private fun DrawScope.drawContactAngle(e: ContactAngleEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val baseY = size.height * 0.72f; val sc = min(size.width, size.height) * 0.28f
  drawRect(axis.copy(alpha = 0.4f), Offset(32f, baseY), Size(size.width - 64f, 16f))
  val fill = Path(); val stroke = Path()
  e.dropletOutline.forEachIndexed { i, (x, y) ->
    val px = cx + (x * sc).toFloat(); val py = baseY - (y * sc).toFloat()
    if (i == 0) { fill.moveTo(px, baseY); fill.lineTo(px, py); stroke.moveTo(px, py) } else { fill.lineTo(px, py); stroke.lineTo(px, py) }
  }
  fill.lineTo(cx - sc, baseY); fill.close()
  drawPath(fill, accent.copy(alpha = 0.35f))
  drawPath(stroke, accent, style = Stroke(3f))
  // Triple-phase contact tangent arrow at right edge
  val tr = Math.toRadians(e.contactAngleDeg.coerceIn(5.0, 175.0))
  vecArr(Offset(cx + sc, baseY), Offset(cx + sc - 48f * cos(tr).toFloat(), baseY - 48f * sin(tr).toFloat()), Ci12Amber, 2.5f, 7f)
  drawLabel(tm, "Young's Contact Angle θ = ${nf1(e.contactAngleDeg)}° · ${e.classification}", 28f, 20f, tp, 9.5f)
}

private fun DrawScope.drawCapillaryRise(e: CapillaryRiseEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.28f; val bathY = size.height * 0.62f
  drawRect(accent.copy(alpha = 0.22f), Offset(28f, bathY), Size(size.width * 0.40f, size.height - bathY - 22f))
  drawLine(accent, Offset(28f, bathY), Offset(28f + size.width * 0.40f, bathY), 2f)
  val tubeW = (14f + e.tubeRadiusMm * 5f).toFloat().coerceIn(14f, 44f)
  val hPx = (e.capillaryHeightMm.coerceIn(-35.0, 35.0) * 2.2).toFloat()
  val liqY = bathY - hPx
  drawRect(accent.copy(alpha = 0.55f), Offset(cx - tubeW / 2, min(liqY, bathY)), Size(tubeW, abs(hPx)))
  drawLine(tp, Offset(cx - tubeW / 2, 46f), Offset(cx - tubeW / 2, size.height - 28f), 2.5f)
  drawLine(tp, Offset(cx + tubeW / 2, 46f), Offset(cx + tubeW / 2, size.height - 28f), 2.5f)

  val gx = size.width * 0.52f; val gy = 56f; val gw = size.width * 0.43f; val gh = size.height - 106f
  drawLine(axis, Offset(gx, gy + gh * 0.5f), Offset(gx + gw, gy + gh * 0.5f), 1.3f, pathEffect = Ci12Dash)
  curveXY(e.radiusCurveMmToHeightMm, gx, gy, gw, gh, 0.15, 5.0, -80.0, 80.0, accent, 2.8f)
  drawLabel(tm, "Jurin h(r) mm · Bo = ${nf2(e.bondNumber)}", gx, 18f, if (e.isEquilibriumValid) tp else Ci12Red, 9.5f)
}

private fun DrawScope.drawMeniscus(e: MeniscusEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = size.width * 0.24f; val w = size.width * 0.52f; val y0 = 64f; val h = size.height - 100f
  drawLine(tp, Offset(x0, y0), Offset(x0, y0 + h), 4f)
  drawLine(tp, Offset(x0 + w, y0), Offset(x0 + w, y0 + h), 4f)
  val midY = y0 + h * 0.45f
  val fill = Path(); val stroke = Path()
  e.profileXToZ.forEachIndexed { i, (xn, zn) ->
    val px = x0 + ((xn + 1.0) * 0.5 * w).toFloat()
    val py = midY - (zn * 58.0).toFloat()
    if (i == 0) { fill.moveTo(px, y0 + h); fill.lineTo(px, py); stroke.moveTo(px, py) } else { fill.lineTo(px, py); stroke.lineTo(px, py) }
  }
  fill.lineTo(x0 + w, y0 + h); fill.close()
  drawPath(fill, accent.copy(alpha = 0.28f))
  drawPath(stroke, accent, style = Stroke(3.2f))
  drawLabel(tm, "${e.meniscusKind} · θ = ${e.contactAngleDeg.toInt()}°", 28f, 20f, tp, 10f)
}

private fun DrawScope.drawLaplace(e: LaplacePressureEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.25f; val cy = size.height * 0.55f
  val rPx = (24f + e.radiusMm.coerceAtMost(20.0) * 2.0).toFloat().coerceIn(26f, 62f)
  if (e.interfaceCount == 1) {
    drawCircle(accent.copy(alpha = 0.45f), rPx, Offset(cx, cy))
    drawCircle(accent, rPx, Offset(cx, cy), style = Stroke(3f))
    drawLabel(tm, "1 Interface\n2γ/r", cx - 32f, cy - 12f, tp, 9.5f)
  } else {
    drawCircle(accent.copy(alpha = 0.14f), rPx, Offset(cx, cy))
    drawCircle(Ci12Amber, rPx, Offset(cx, cy), style = Stroke(3f))
    drawCircle(accent, rPx - 8f, Offset(cx, cy), style = Stroke(2.2f))
    drawLabel(tm, "2 Interfaces\n4γ/r", cx - 34f, cy - 12f, tp, 9.5f)
  }
  val gx = size.width * 0.48f; val gy = 56f; val gw = size.width * 0.47f; val gh = size.height - 106f
  val maxP = e.radiusCurveMmToPa.maxOf { it.second }.coerceAtLeast(10.0)
  drawLine(axis, Offset(gx, gy + gh), Offset(gx + gw, gy + gh), 1.4f)
  drawLine(axis, Offset(gx, gy), Offset(gx, gy + gh), 1.4f)
  curveXY(e.radiusCurveMmToPa, gx, gy, gw, gh, 0.0, e.radiusCurveMmToPa.last().first, 0.0, maxP, if (e.interfaceCount == 1) accent else Ci12Amber, 3f)
  drawLabel(tm, "ΔP(r) Pa · ${if (e.interfaceCount == 1) "Liquid Drop (2γ/r)" else "Soap Bubble (4γ/r)"}", gx, 18f, tp, 9f)
}

private fun DrawScope.drawSoapFilm(e: SoapFilmEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 56f; val y0 = 66f; val w = size.width * 0.56f; val h = size.height - 124f
  val extW = (e.extensionM / 0.2 * size.width * 0.18f).toFloat()
  drawRect(accent.copy(alpha = 0.28f), Offset(x0, y0), Size(w + extW, h))
  drawLine(tp, Offset(x0, y0), Offset(x0 + w + extW + 18f, y0), 4f)
  drawLine(tp, Offset(x0, y0 + h), Offset(x0 + w + extW + 18f, y0 + h), 4f)
  drawLine(tp, Offset(x0, y0), Offset(x0, y0 + h), 4f)
  drawLine(Ci12Amber, Offset(x0 + w + extW, y0 - 8f), Offset(x0 + w + extW, y0 + h + 8f), 5f)
  vecArr(Offset(x0 + w + extW, y0 + h * 0.5f), Offset(x0 + w + extW - 50f, y0 + h * 0.5f), Ci12Red, 2.8f, 7f)
  drawLabel(tm, "F = 2γL = ${nf2(e.tensionForceN * 1e3)} mN (pulls inward · 2 faces)", x0, 20f, tp, 9.5f)
}

private fun DrawScope.drawCapillaryComparison(e: CapillaryComparisonEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val bathY = size.height * 0.62f
  drawRect(accent.copy(alpha = 0.20f), Offset(32f, bathY), Size(size.width - 64f, size.height - bathY - 24f))
  drawLine(accent, Offset(32f, bathY), Offset(size.width - 32f, bathY), 2f)
  fun tube(cx: Float, rMm: Double, hMm: Double, c: Color, lbl: String) {
    val tw = (12f + rMm * 6f).toFloat().coerceIn(12f, 52f)
    val hp = (hMm.coerceIn(-45.0, 45.0) * 2.2).toFloat()
    drawRect(c.copy(alpha = 0.55f), Offset(cx - tw / 2, min(bathY, bathY - hp)), Size(tw, abs(hp)))
    drawLine(tp, Offset(cx - tw / 2, 54f), Offset(cx - tw / 2, size.height - 28f), 2.5f)
    drawLine(tp, Offset(cx + tw / 2, 54f), Offset(cx + tw / 2, size.height - 28f), 2.5f)
    drawLabel(tm, "$lbl\n${nf1(hMm)} mm", cx - 28f, bathY + 12f, c, 9f)
  }
  tube(size.width * 0.34f, e.radiusAMm, e.riseAMm, Ci12Cyan, "A r=${nf1(e.radiusAMm)}")
  tube(size.width * 0.66f, e.radiusBMm, e.riseBMm, Ci12Amber, "B r=${nf1(e.radiusBMm)}")
  drawLabel(tm, "Jurin Scaling: h_A / h_B = ${nf2(e.ratioAOverB)}×", 32f, 20f, tp, 10f)
}

private fun DrawScope.drawVorticity(e: VorticityEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val cy = size.height * 0.54f; val sc = min(size.width, size.height) * 0.34f
  val maxV = e.gridVectors.maxOf { hypot(it.third.first, it.third.second) }.coerceAtLeast(0.5)
  e.gridVectors.forEach { (x, y, uv) ->
    val sx = cx + (x * sc).toFloat(); val sy = cy - (y * sc).toFloat()
    val len = (hypot(uv.first, uv.second) / maxV * 24f).toFloat()
    val ang = atan2(-uv.second, uv.first)
    vecArr(Offset(sx, sy), Offset(sx + len * cos(ang).toFloat(), sy + len * sin(ang).toFloat()), if (e.isIrrotational) Ci12Cyan else Ci12Amber, 1.8f, 5f)
  }
  drawCircle(if (e.isIrrotational) Ci12Green else Ci12Red, 7f, Offset(cx + (e.probeX * sc).toFloat(), cy - (e.probeY * sc).toFloat()))
  drawLabel(tm, "${e.fieldPreset.label} · ω_z = ${nf2(e.omegaZ)} s⁻¹", 24f, 18f, tp, 10f)
}

private fun DrawScope.drawCirculation(e: CirculationEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val cy = size.height * 0.54f; val rPx = (e.contourRadiusM * min(size.width, size.height) * 0.32f).toFloat()
  drawCircle(Ci12Violet, rPx, Offset(cx, cy), style = Stroke(2.4f, pathEffect = Ci12Dash))
  val maxV = e.contourVectors.maxOf { hypot(it.third.first, it.third.second) }.coerceAtLeast(0.5)
  e.contourVectors.forEach { (x, y, uv) ->
    val sx = cx + (x / e.contourRadiusM * rPx).toFloat(); val sy = cy - (y / e.contourRadiusM * rPx).toFloat()
    val len = (hypot(uv.first, uv.second) / maxV * 26f).toFloat()
    val ang = atan2(-uv.second, uv.first)
    vecArr(Offset(sx, sy), Offset(sx + len * cos(ang).toFloat(), sy + len * sin(ang).toFloat()), Ci12Cyan, 2f, 5.5f)
  }
  if (e.isSingularCoreEnclosed) drawCircle(Ci12Red, 6f, Offset(cx, cy))
  drawLabel(tm, "CCW Γ = ∮u·ds = ${nf2(e.circulationCcw)} m²/s (Stokes: ${nf2(e.expectedStokesGamma)})", 24f, 18f, tp, 9.5f)
}

private fun DrawScope.drawRotationalComp(e: RotationalComparisonEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 106f
  val maxV = max(e.freeRadialSpeedCurve.maxOf { it.second }, e.solidRadialSpeedCurve.maxOf { it.second }).coerceAtLeast(1.0)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.4f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.4f)
  curveXY(e.freeRadialSpeedCurve, x0, y0, w, h, 0.0, 1.5, 0.0, maxV, Ci12Cyan, 3f)
  curveXY(e.solidRadialSpeedCurve, x0, y0, w, h, 0.0, 1.5, 0.0, maxV, Ci12Amber, 3f, Ci12Dash)
  drawLabel(tm, "v_θ(r): Free Vortex 1/r (cyan, ω=0) vs Solid-Body r (amber, ω=2Ω)", x0, 18f, tp, 9f)
}

private fun DrawScope.drawPotentialFlow(e: PotentialFlowEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val cy = size.height * 0.54f
  val scX = size.width / 4.8f; val scY = size.height / 3.6f
  e.streamlines.forEach { pts ->
    val p = Path()
    pts.forEachIndexed { i, v ->
      val px = cx + (v.x * scX).toFloat(); val py = cy - (v.y * scY).toFloat()
      if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
    }
    drawPath(p, accent.copy(alpha = 0.85f), style = Stroke(2.2f))
  }
  if (e.preset == PotentialPreset.CYLINDER_FLOW || e.preset == PotentialPreset.LIFTING_CYLINDER) {
    drawCircle(axis.copy(alpha = 0.35f), (0.65f * scY), Offset(cx, cy))
    drawCircle(tp, (0.65f * scY), Offset(cx, cy), style = Stroke(2.4f))
  }
  e.stagnationPoints.forEach { drawCircle(Ci12Amber, 6f, Offset(cx + (it.x * scX).toFloat(), cy - (it.y * scY).toFloat())) }
  drawLabel(tm, "${e.preset.label} · ∇²φ = 0, ∇²ψ = 0", 24f, 18f, tp, 10f)
}

private fun DrawScope.drawLiftDrag(e: LiftDragEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.42f; val cy = size.height * 0.58f
  drawLine(axis, Offset(40f, cy), Offset(size.width - 40f, cy), 1.4f, pathEffect = Ci12Dash)
  val maxF = max(abs(e.liftForceN), max(abs(e.dragForceN), 1.0))
  val lLen = (e.liftForceN / maxF * 80.0).toFloat()
  val dLen = (e.dragForceN / maxF * 80.0).toFloat()
  drawOval(tp.copy(alpha = 0.7f), Offset(cx - 32f, cy - 9f), Size(64f, 18f))
  vecArr(Offset(cx, cy), Offset(cx, cy - lLen), Ci12Green, 3.2f, 8f)
  vecArr(Offset(cx, cy), Offset(cx + dLen, cy), Ci12Red, 3.2f, 8f)
  vecArr(Offset(cx, cy), Offset(cx + dLen, cy - lLen), Ci12Amber, 2.2f, 6.5f)
  drawLabel(tm, "Lift L (green) ⊥ Flow · Drag D (red) ∥ Flow", 28f, 20f, tp, 9.5f)
}

private fun DrawScope.drawMagnus(e: MagnusEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val cy = size.height * 0.54f
  val scX = size.width / 4.8f; val scY = size.height / 3.6f
  e.streamlines.forEach { pts ->
    val p = Path()
    pts.forEachIndexed { i, v ->
      val px = cx + (v.x * scX).toFloat(); val py = cy - (v.y * scY).toFloat()
      if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
    }
    drawPath(p, Ci12Cyan.copy(alpha = 0.75f), style = Stroke(2f))
  }
  drawCircle(tp.copy(alpha = 0.3f), (0.65f * scY), Offset(cx, cy))
  drawCircle(Ci12Amber, (0.65f * scY), Offset(cx, cy), style = Stroke(2.6f))
  if (abs(e.liftPerUnitSpanNPerM) > 1e-3) {
    val dirY = if (e.liftPerUnitSpanNPerM > 0.0) -65f else 65f
    vecArr(Offset(cx, cy), Offset(cx, cy + dirY), Ci12Green, 3.5f, 9f)
  }
  drawLabel(tm, "Magnus Spin ${e.spinRpm.toInt()} rpm → ${e.deflectionDirection}", 24f, 18f, tp, 9.5f)
}

private fun DrawScope.drawAerofoil(e: AerofoilEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 106f
  val maxCl = e.polarCurveAlphaToCl.maxOf { it.second }.coerceAtLeast(1.0) + 0.2
  val minCl = e.polarCurveAlphaToCl.minOf { it.second }.coerceAtMost(-0.5) - 0.1
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.4f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.4f)
  curveXY(e.polarCurveAlphaToCl, x0, y0, w, h, -8.0, 22.0, minCl, maxCl, if (e.isStalled) Ci12Red else Ci12Green, 3f)
  val qx = x0 + ((e.alphaDeg + 8.0) / 30.0 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - ((e.cl - minCl) / (maxCl - minCl) * h).toFloat().coerceIn(0f, h)
  drawCircle(Ci12Amber, 7f, Offset(qx, qy))
  drawLabel(tm, "Wing C_L(α) · AR=${nf1(e.aspectRatio)} (Stall > 14°)", x0, 18f, if (e.isStalled) Ci12Red else tp, 9.5f)
}

private fun DrawScope.drawNormalShock(e: NormalShockEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 106f
  val maxP = e.curveM1ToP2P1.maxOf { it.second }.coerceAtLeast(5.0)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.4f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.4f)
  curveXY(e.curveM1ToP2P1, x0, y0, w, h, 1.0, 5.0, 1.0, maxP, Ci12Red, 3f)
  val qx = x0 + ((e.m1 - 1.0) / 4.0 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - ((e.p2OverP1 - 1.0) / (maxP - 1.0) * h).toFloat().coerceIn(0f, h)
  drawCircle(Ci12Amber, 7f, Offset(qx, qy))
  drawLabel(tm, "Normal Shock P₂/P₁ vs M₁ · M₂=${nf2(e.m2)} · Δs/R=${String.format(Locale.US, "%.3f", e.entropyJumpOverR)}", x0, 18f, tp, 9.5f)
}

private fun DrawScope.drawSupersonic(e: SupersonicFlowEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val nx = size.width * 0.24f; val ny = size.height * 0.56f
  drawCircle(Ci12Amber, 7f, Offset(nx, ny))
  if (e.machAngleDeg != null) {
    val mr = Math.toRadians(e.machAngleDeg)
    val len = size.width * 0.62f
    val dy = (len * tan(mr)).toFloat().coerceAtMost(size.height * 0.40f)
    drawLine(Ci12Red, Offset(nx, ny), Offset(nx + len, ny - dy), 3f)
    drawLine(Ci12Red, Offset(nx, ny), Offset(nx + len, ny + dy), 3f)
    drawCircle(axis.copy(alpha = 0.45f), 26f, Offset(nx + 42f, ny), style = Stroke(1.4f, pathEffect = Ci12Dash))
    drawCircle(axis.copy(alpha = 0.35f), 52f, Offset(nx + 84f, ny), style = Stroke(1.4f, pathEffect = Ci12Dash))
    drawLabel(tm, "Mach Cone μ = arcsin(1/M) = ${nf1(e.machAngleDeg)}° (M=${nf2(e.mach)})", 24f, 18f, Ci12Red, 10f)
  } else {
    drawCircle(Ci12Cyan.copy(alpha = 0.6f), 28f, Offset(nx, ny), style = Stroke(1.8f))
    drawCircle(Ci12Cyan.copy(alpha = 0.4f), 56f, Offset(nx, ny), style = Stroke(1.8f))
    drawLabel(tm, "Subsonic M = ${nf2(e.mach)} < 1 (no Mach cone)", 24f, 18f, Ci12Cyan, 10f)
  }
}
