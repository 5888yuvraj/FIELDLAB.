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
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val Ci11Dash = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)
private val Ci11Cyan = Color(0xFF38BDF8)
private val Ci11Amber = Color(0xFFF59E0B)
private val Ci11Green = Color(0xFF34D399)
private val Ci11Red = Color(0xFFF87171)
private val Ci11Violet = Color(0xFFA78BFA)

/**
 * Distinct dark-instrument Canvas renderers for CI-11 (`F29–F48`).
 * Renders strictly pre-computed facade DTOs with zero physics duplication.
 */
internal fun DrawScope.drawFluidCi11Extension(
  payload: FluidVisualPayload,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
): Boolean {
  when (payload) {
    is FluidVisualPayload.Venturi -> drawVenturi(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.Torricelli -> drawTorricelli(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.DynamicPressure -> drawDynamicPressure(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.PitotTube -> drawPitotTube(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.EulerEquation -> drawEulerEquation(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.NavierStokes -> drawNavierStokes(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.ViscosityCouette -> drawViscosityCouette(payload.eval, payload.phase, accent, axis, tp, tm)
    is FluidVisualPayload.DynamicViscosity -> drawViscosityBars(payload.eval.comparisonMuBars, payload.eval.fluid.label, "Dynamic μ (mPa·s = cP, log scale)", accent, axis, tp, tm)
    is FluidVisualPayload.KinematicViscosity -> drawViscosityBars(payload.eval.comparisonNuBars, payload.eval.fluid.label, "Kinematic ν = μ/ρ (cSt, log scale)", Ci11Cyan, axis, tp, tm)
    is FluidVisualPayload.NewtonianFluid -> drawNewtonian(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.NonNewtonianFluid -> drawNonNewtonian(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.PoiseuilleLaw -> drawPoiseuilleR4(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.HagenPoiseuille -> drawHagenPoiseuille(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.StokesLaw -> drawStokesLaw(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.TerminalVelocity -> drawTerminalVelocity(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.ReynoldsNumber -> drawReynolds(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.DragCoefficient -> drawDragCoeff(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.BoundaryLayer -> drawBoundaryLayer(payload.eval, accent, axis, tp, tm)
    is FluidVisualPayload.FlowSeparation -> drawFlowSeparation(payload.eval, payload.phase, accent, axis, tp, tm)
    is FluidVisualPayload.SkinFriction -> drawSkinFriction(payload.eval, accent, axis, tp, tm)
    else -> return drawFluidCi12Extension(payload, accent, axis, tp, tm)
  }
  return true
}

private fun nf1(v: Double) = String.format(Locale.US, "%.1f", v)
private fun nf2(v: Double) = String.format(Locale.US, "%.2f", v)

private fun DrawScope.drawArr(start: Offset, end: Offset, color: Color, sw: Float = 2.6f, head: Float = 7.5f) {
  if (hypot(end.x - start.x, end.y - start.y) < 3f) return
  drawLine(color, start, end, sw, cap = StrokeCap.Round)
  val a = atan2(end.y - start.y, end.x - start.x)
  drawLine(color, end, Offset(end.x - head * cos(a - 0.5f), end.y - head * sin(a - 0.5f)), sw * 0.8f)
  drawLine(color, end, Offset(end.x - head * cos(a + 0.5f), end.y - head * sin(a + 0.5f)), sw * 0.8f)
}

private fun DrawScope.plotLine(
  pts: List<Pair<Double, Double>>,
  x0: Float,
  y0: Float,
  w: Float,
  h: Float,
  minX: Double,
  maxX: Double,
  minY: Double,
  maxY: Double,
  c: Color,
  sw: Float = 2.8f,
  dash: PathEffect? = null,
) {
  if (pts.size < 2) return
  val rx = (maxX - minX).coerceAtLeast(1e-9)
  val ry = (maxY - minY).coerceAtLeast(1e-9)
  val p = Path()
  pts.forEachIndexed { i, (x, y) ->
    val px = x0 + ((x - minX) / rx * w).toFloat().coerceIn(0f, w)
    val py = y0 + h - ((y - minY) / ry * h).toFloat().coerceIn(0f, h)
    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
  }
  drawPath(p, c, style = Stroke(sw, cap = StrokeCap.Round, pathEffect = dash))
}

private fun DrawScope.drawVenturi(e: VenturiEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  // Top: Venturi duct geometry
  val x0 = 32f; val w = size.width - 64f; val cy = size.height * 0.34f
  val r1 = 36f
  val r2 = (r1 * (e.d2M / e.d1M)).toFloat().coerceIn(12f, 30f)
  val top = Path(); val bot = Path(); val fill = Path()
  for (i in 0..24) {
    val s = i / 24.0
    val shape = when {
      s < 0.42 -> 0.5 * (1.0 - cos(Math.PI * s / 0.42))
      s <= 0.56 -> 1.0
      else -> 0.5 * (1.0 + cos(Math.PI * (s - 0.56) / 0.44))
    }
    val px = x0 + (s * w).toFloat()
    val r = (r1 + (r2 - r1) * shape).toFloat()
    if (i == 0) { top.moveTo(px, cy - r); fill.moveTo(px, cy - r) } else { top.lineTo(px, cy - r); fill.lineTo(px, cy - r) }
  }
  for (i in 24 downTo 0) {
    val s = i / 24.0
    val shape = when {
      s < 0.42 -> 0.5 * (1.0 - cos(Math.PI * s / 0.42))
      s <= 0.56 -> 1.0
      else -> 0.5 * (1.0 + cos(Math.PI * (s - 0.56) / 0.44))
    }
    val px = x0 + (s * w).toFloat()
    val r = (r1 + (r2 - r1) * shape).toFloat()
    fill.lineTo(px, cy + r)
    if (i == 24) bot.moveTo(px, cy + r) else bot.lineTo(px, cy + r)
  }
  fill.close()
  drawPath(fill, Ci11Cyan.copy(alpha = 0.22f))
  drawPath(top, axis, style = Stroke(2.2f))
  drawPath(bot, axis, style = Stroke(2.2f))
  drawArr(Offset(x0 + 18f, cy), Offset(x0 + 58f, cy), Ci11Green, 2.8f)
  drawArr(Offset(x0 + w * 0.44f, cy), Offset(x0 + w * 0.57f, cy), Ci11Amber, 3.2f)
  drawArr(Offset(x0 + w - 62f, cy), Offset(x0 + w - 20f, cy), Ci11Green, 2.8f)

  // Bottom: Axial pressure profile showing dip and recovery
  val py0 = size.height * 0.58f; val ph = size.height * 0.30f
  val minP = min(0.0, e.pressureProfileXToKPa.minOf { it.second } - 10.0)
  val maxP = max(e.p1KPa + 15.0, e.pressureProfileXToKPa.maxOf { it.second } + 10.0)
  drawLine(axis, Offset(x0, py0 + ph), Offset(x0 + w, py0 + ph), 1.4f)
  drawLine(axis, Offset(x0, py0), Offset(x0, py0 + ph), 1.4f)
  plotLine(e.pressureProfileXToKPa, x0, py0, w, ph, 0.0, 1.0, minP, maxP, accent, 2.8f)
  drawLabel(tm, "Axial P(x) kPa · P₁=${nf1(e.p1KPa)} → P₂=${nf1(e.p2KPa)} → P₃=${nf1(e.p3RecoveredKPa)}", x0, py0 - 18f, if (e.cavitationRisk) Ci11Red else tp, 9.5f)
  drawLabel(tm, "Venturi Tube (d₁=${nf2(e.d1M)}m, d₂=${nf2(e.d2M)}m, C_d=${nf2(e.dischargeCoeff)})", x0, 14f, tp, 10f)
}

private fun DrawScope.drawTorricelli(e: TorricelliEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val tx = 36f; val ty = 52f; val tw = size.width * 0.24f; val th = size.height - 96f
  val nozzleY = ty + th * 0.56f
  val waterH = (e.headM / 25.0 * th * 0.52).toFloat().coerceIn(8f, th * 0.52f)
  drawRect(Ci11Cyan.copy(alpha = 0.30f), Offset(tx, nozzleY - waterH), Size(tw, waterH + (ty + th - nozzleY)))
  drawRect(axis, Offset(tx, ty), Size(tw, th), style = Stroke(2.2f))
  val jx0 = tx + tw
  val jw = size.width - jx0 - 32f
  val maxRange = max(e.idealJetTrajectory.maxOfOrNull { it.first } ?: 1.0, 1.0)
  val dropH = (ty + th) - nozzleY
  fun mapTraj(pts: List<Pair<Double, Double>>, c: Color, dash: PathEffect? = null) {
    val p = Path()
    pts.forEachIndexed { i, (x, y) ->
      val px = jx0 + (x / maxRange * jw).toFloat()
      val py = nozzleY + ((1.0 - y / e.nozzleDropM) * dropH).toFloat().coerceIn(0f, dropH)
      if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
    }
    drawPath(p, c, style = Stroke(2.8f, cap = StrokeCap.Round, pathEffect = dash))
  }
  mapTraj(e.idealJetTrajectory, Ci11Cyan, Ci11Dash)
  mapTraj(e.actualJetTrajectory, accent)
  drawLabel(tm, "Ideal √(2gh) (cyan dashed) vs Real C_v·v (solid)", 28f, 16f, tp, 10f)
  drawLabel(tm, "h=${nf1(e.headM)}m", tx + 6f, nozzleY - waterH - 18f, Ci11Amber, 9.5f)
}

private fun DrawScope.drawDynamicPressure(e: DynamicPressureEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  // Left: Stacked bar P_s + q = P_0
  val bx = 36f; val by = size.height * 0.80f; val bw = 64f; val maxH = size.height * 0.54f
  val maxP = max(e.stagnationPressureKPa, 1.0)
  val hS = (e.staticPressureKPa / maxP * maxH).toFloat()
  val hQ = (e.dynamicPressurePa / 1000.0 / maxP * maxH).toFloat()
  drawRect(Ci11Cyan.copy(alpha = 0.7f), Offset(bx, by - hS), Size(bw, hS))
  drawRect(accent.copy(alpha = 0.85f), Offset(bx, by - hS - hQ), Size(bw, hQ))
  drawLabel(tm, "P_s+q", bx + 8f, by + 6f, tp, 9.5f)
  drawLabel(tm, "P₀=${nf1(e.stagnationPressureKPa)}kPa", bx - 8f, by - hS - hQ - 18f, accent, 9.5f)

  // Right: q(v) = ½ρv² curve
  val x0 = size.width * 0.36f; val y0 = 54f; val w = size.width * 0.58f; val h = size.height - 102f
  val maxV = e.speedCurveToDynamicKPa.maxOf { it.first }.coerceAtLeast(1.0)
  val maxQ = e.speedCurveToDynamicKPa.maxOf { it.second }.coerceAtLeast(0.5)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  plotLine(e.speedCurveToDynamicKPa, x0, y0, w, h, 0.0, maxV, 0.0, maxQ, Ci11Amber, 2.8f)
  val qx = x0 + (e.speedMPerS / maxV * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (e.dynamicPressurePa / 1000.0 / maxQ * h).toFloat().coerceIn(0f, h)
  drawCircle(accent, 7f, Offset(qx, qy))
  drawLabel(tm, "Dynamic q(v) = ½ρv² (kPa)", x0, 18f, tp, 10f)
}

private fun DrawScope.drawPitotTube(e: PitotTubeEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  // Top: Pitot-static probe diagram
  val cx = size.width * 0.32f; val cy = size.height * 0.28f
  for (k in -1..1) {
    drawArr(Offset(28f, cy + k * 24f), Offset(92f, cy + k * 24f), Ci11Cyan.copy(alpha = 0.65f), 2f, 6f)
  }
  drawRect(axis.copy(alpha = 0.4f), Offset(102f, cy - 10f), Size(140f, 20f))
  drawRect(tp, Offset(102f, cy - 10f), Size(140f, 20f), style = Stroke(2f))
  drawCircle(Ci11Amber, 5f, Offset(102f, cy)) // Stagnation port
  drawCircle(Ci11Green, 4.5f, Offset(168f, cy - 10f)) // Static port
  drawLabel(tm, "P₀", 96f, cy + 16f, Ci11Amber, 9.5f)
  drawLabel(tm, "P_s", 160f, cy - 28f, Ci11Green, 9.5f)

  // Bottom: v(ΔP) curve
  val x0 = 46f; val y0 = size.height * 0.50f; val w = size.width - 84f; val h = size.height * 0.38f
  val maxDp = e.speedCurveDeltaPToV.maxOf { it.first }.coerceAtLeast(10.0)
  val maxV = e.speedCurveDeltaPToV.maxOf { it.second }.coerceAtLeast(1.0)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.4f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.4f)
  plotLine(e.speedCurveDeltaPToV, x0, y0, w, h, 0.0, maxDp, 0.0, maxV, accent, 2.8f)
  val qx = x0 + (e.stagnationMinusStaticPa / maxDp * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (e.inferredSpeedMPerS / maxV * h).toFloat().coerceIn(0f, h)
  drawCircle(if (e.isLowMachValid) Ci11Green else Ci11Red, 7f, Offset(qx, qy))
  drawLabel(tm, "Inferred v = √(2ΔP/ρ) = ${nf1(e.inferredSpeedMPerS)} m/s", x0, y0 - 18f, tp, 9.5f)
}

private fun DrawScope.drawEulerEquation(e: EulerEquationEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 44f; val y0 = 52f; val w = size.width * 0.52f; val h = size.height - 102f
  val minP = e.pressureProfileSToKPa.minOf { it.second } - 5.0
  val maxP = e.pressureProfileSToKPa.maxOf { it.second } + 5.0
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.4f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.4f)
  plotLine(e.pressureProfileSToKPa, x0, y0, w, h, 0.0, 1.0, minP, maxP, accent, 2.8f)
  val sx = x0 + (e.evalFractionS * w).toFloat()
  drawLine(Ci11Amber, Offset(sx, y0), Offset(sx, y0 + h), 1.6f, pathEffect = Ci11Dash)
  drawLabel(tm, "Euler P(s) kPa (${e.preset.label})", x0, 16f, tp, 9.5f)

  // Right: Force-density balance bars
  val bx = size.width * 0.64f; val by = y0 + h * 0.52f; val bw = 28f; val maxH = h * 0.40f
  val maxF = max(10.0, max(abs(e.inertialTermNPerM3), max(abs(e.pressureGradForceNPerM3), abs(e.bodyForceNPerM3))))
  fun bar(idx: Int, v: Double, c: Color, lbl: String) {
    val bh = (v / maxF * maxH).toFloat()
    val x = bx + idx * 42f
    if (bh >= 0f) drawRect(c, Offset(x, by - bh), Size(bw, bh)) else drawRect(c, Offset(x, by), Size(bw, -bh))
    drawLabel(tm, lbl, x - 2f, y0 + h + 4f, tp, 8.5f)
  }
  drawLine(axis, Offset(bx - 8f, by), Offset(bx + 122f, by), 1.2f)
  bar(0, e.inertialTermNPerM3, Ci11Cyan, "Inert")
  bar(1, e.pressureGradForceNPerM3, Ci11Amber, "−∇p")
  bar(2, e.bodyForceNPerM3, Ci11Green, "ρg")
}

private fun DrawScope.drawNavierStokes(e: NavierStokesEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 44f; val y0 = 54f; val w = size.width - 88f; val h = size.height - 102f
  if (e.cavityCenterU != null && e.cavityGridN != null) {
    drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.4f)
    drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.4f)
    val zeroX = x0 + (0.4f / 1.4f * w)
    drawLine(axis.copy(alpha = 0.6f), Offset(zeroX, y0), Offset(zeroX, y0 + h), 1.2f, pathEffect = Ci11Dash)
    val swapped = e.cavityCenterU.map { it.second to it.first }
    plotLine(swapped, x0, y0, w, h, -0.4, 1.0, 0.0, 1.0, accent, 3f)
    drawLabel(tm, "2D Lid-Driven Cavity u(y)/U_lid (EF-8 ${e.cavityGridN}×${e.cavityGridN}, Re≈${nf1(e.reynoldsNumber)})", x0, 16f, tp, 9.5f)
    e.cavityStreamlines?.firstOrNull()?.let { (vx, vy) ->
      drawLabel(tm, "Primary vortex center: (${nf2(vx)}, ${nf2(vy)})", x0, y0 + h + 8f, Ci11Amber, 9f)
    }
  } else {
    val minU = min(0.0, e.channelProfileYToU.minOf { it.second }) - 0.1
    val maxU = max(0.5, e.channelProfileYToU.maxOf { it.second }) + 0.1
    drawLine(tp, Offset(x0, y0), Offset(x0 + w, y0), 2.5f)
    drawLine(tp, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 2.5f)
    val zeroX = x0 + ((-minU) / (maxU - minU) * w).toFloat()
    drawLine(axis.copy(alpha = 0.6f), Offset(zeroX, y0), Offset(zeroX, y0 + h), 1.2f, pathEffect = Ci11Dash)
    val swapped = e.channelProfileYToU.map { it.second to it.first }
    plotLine(swapped, x0, y0, w, h, minU, maxU, 0.0, 1.0, accent, 3.2f)
    drawLabel(tm, "1D Exact Couette–Poiseuille u(y) · μ∇²u = ∂p/∂x − ρg", x0, 16f, tp, 9.5f)
  }
}

private fun DrawScope.drawViscosityCouette(e: ViscosityCouetteEval, phase: Double, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 44f; val y0 = 60f; val w = size.width - 88f; val h = size.height - 110f
  drawRect(axis.copy(alpha = 0.5f), Offset(x0, y0 - 12f), Size(w, 12f))
  drawRect(tp.copy(alpha = 0.65f), Offset(x0, y0 + h), Size(w, 10f))
  val maxU = max(0.2, e.plateSpeedMPerS)
  for (i in 1..6) {
    val eta = i / 6.0
    val py = y0 + h - (eta * h).toFloat()
    val len = (eta * e.plateSpeedMPerS / maxU * w * 0.6f).toFloat()
    val off = ((phase * eta * 50.0) % 24.0).toFloat()
    drawArr(Offset(x0 + off, py), Offset(x0 + off + len, py), Ci11Cyan, 2.2f, 6f)
  }
  drawLine(accent, Offset(x0, y0 + h), Offset(x0 + (e.plateSpeedMPerS / maxU * w * 0.6f).toFloat(), y0), 3f)
  drawLabel(tm, "Top Plate U=${nf2(e.plateSpeedMPerS)} m/s  →  τ=${nf2(e.shearStressPa)} Pa", x0, 20f, tp, 10f)
}

private fun DrawScope.drawViscosityBars(bars: List<Pair<String, Double>>, activeLabel: String, title: String, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 32f; val y0 = 56f; val w = size.width - 64f; val h = size.height - 110f
  val minLog = log10((bars.minOfOrNull { it.second } ?: 0.01).coerceAtLeast(1e-4)) - 0.3
  val maxLog = log10((bars.maxOfOrNull { it.second } ?: 100.0).coerceAtLeast(1.0)) + 0.3
  val slot = w / bars.size.coerceAtLeast(1)
  bars.forEachIndexed { idx, (lbl, v) ->
    val frac = ((log10(v.coerceAtLeast(1e-4)) - minLog) / (maxLog - minLog)).toFloat().coerceIn(0.05f, 1f)
    val bh = frac * h
    val isActive = activeLabel.startsWith(lbl.take(4), ignoreCase = true)
    drawRect(if (isActive) Ci11Amber else accent.copy(alpha = 0.55f), Offset(x0 + idx * slot + 6f, y0 + h - bh), Size(slot - 12f, bh))
    drawLabel(tm, lbl, x0 + idx * slot + 4f, y0 + h + 6f, if (isActive) Ci11Amber else tp, 8.5f)
  }
  drawLabel(tm, title, x0, 18f, tp, 10f)
}

private fun DrawScope.drawNewtonian(e: NewtonianFluidEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 104f
  val maxT = e.stressCurve.maxOf { it.second }.coerceAtLeast(0.1)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  plotLine(e.stressCurve, x0, y0, w, h, 0.0, 1000.0, 0.0, maxT, accent, 3.2f)
  val qx = x0 + (e.shearRateSInv / 1000.0 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (e.shearStressPa / maxT * h).toFloat().coerceIn(0f, h)
  drawCircle(Ci11Amber, 7f, Offset(qx, qy))
  drawLabel(tm, "Linear Newtonian τ = μγ̇ (slope μ = const)", x0, 18f, tp, 10f)
}

private fun DrawScope.drawNonNewtonian(e: NonNewtonianFluidEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 104f
  val maxT = max(e.modelCurve.maxOf { it.second }, e.newtonianRefCurve.maxOf { it.second }).coerceAtLeast(10.0)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  plotLine(e.newtonianRefCurve, x0, y0, w, h, 0.0, 200.0, 0.0, maxT, axis.copy(alpha = 0.7f), 2f, Ci11Dash)
  plotLine(e.modelCurve, x0, y0, w, h, 0.0, 200.0, 0.0, maxT, accent, 3.2f)
  val qx = x0 + (e.shearRateSInv / 200.0 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (e.shearStressPa / maxT * h).toFloat().coerceIn(0f, h)
  drawCircle(Ci11Amber, 7f, Offset(qx, qy))
  drawLabel(tm, "${e.preset.label} (solid) vs Newtonian (dashed)", x0, 18f, tp, 9.5f)
}

private fun DrawScope.drawPoiseuilleR4(e: PoiseuilleLawEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 104f
  val maxQ = e.r4CurveMmToLpm.maxOf { it.second }.coerceAtLeast(1.0)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  plotLine(e.r4CurveMmToLpm, x0, y0, w, h, 1.0, 30.0, 0.0, maxQ, accent, 3f)
  val qx = x0 + ((e.radiusM * 1000.0 - 1.0) / 29.0 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (e.flowRateLPerMin / maxQ * h).toFloat().coerceIn(0f, h)
  drawCircle(if (e.isLaminarValid) Ci11Green else Ci11Red, 7f, Offset(qx, qy))
  drawLabel(tm, "Poiseuille Q ∝ R⁴ (L/min vs Radius mm)", x0, 18f, if (e.isLaminarValid) tp else Ci11Red, 10f)
}

private fun DrawScope.drawHagenPoiseuille(e: HagenPoiseuilleEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 42f; val y0 = 56f; val w = size.width * 0.48f; val h = size.height - 106f
  val cy = y0 + h * 0.5f; val halfH = h * 0.5f
  drawLine(tp, Offset(x0, y0), Offset(x0 + w, y0), 2.5f)
  drawLine(tp, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 2.5f)
  val vp = Path()
  e.velocityProfile.forEachIndexed { i, (rf, un) ->
    val px = x0 + (un * w * 0.85).toFloat(); val py = cy - (rf * halfH).toFloat()
    if (i == 0) vp.moveTo(px, py) else vp.lineTo(px, py)
  }
  drawPath(vp, accent, style = Stroke(3.2f, cap = StrokeCap.Round))
  drawLabel(tm, "u(r)/u_max", x0, 20f, tp, 9.5f)

  val sx = size.width * 0.58f; val sw = size.width * 0.36f
  val midX = sx + sw * 0.5f
  drawLine(axis, Offset(midX, y0), Offset(midX, y0 + h), 1.4f, pathEffect = Ci11Dash)
  val sp = Path()
  e.shearProfile.forEachIndexed { i, (rf, tn) ->
    val px = midX + (tn * sw * 0.44).toFloat(); val py = cy - (rf * halfH).toFloat()
    if (i == 0) sp.moveTo(px, py) else sp.lineTo(px, py)
  }
  drawPath(sp, Ci11Amber, style = Stroke(2.8f, cap = StrokeCap.Round))
  drawLabel(tm, "Linear τ(r)/τ_w", sx, 20f, Ci11Amber, 9.5f)
}

private fun DrawScope.drawStokesLaw(e: StokesLawEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 104f
  val maxV = e.speedCurveToDrag.maxOf { it.first }.coerceAtLeast(0.05)
  val maxF = max(e.speedCurveToDrag.maxOf { it.second }, e.schillerNaumannDragN).coerceAtLeast(1e-4)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  plotLine(e.speedCurveToDrag, x0, y0, w, h, 0.0, maxV, 0.0, maxF, accent, 3f)
  val qx = x0 + (e.speedMPerS / maxV * w).toFloat().coerceIn(0f, w)
  val qyS = y0 + h - (e.stokesDragN / maxF * h).toFloat().coerceIn(0f, h)
  val qyN = y0 + h - (e.schillerNaumannDragN / maxF * h).toFloat().coerceIn(0f, h)
  drawCircle(if (e.isCreepingValid) Ci11Green else Ci11Red, 7f, Offset(qx, qyS))
  drawCircle(Ci11Amber, 6f, Offset(qx, qyN))
  drawLabel(tm, "Stokes F_d (line) vs Schiller–Naumann (amber dot)", x0, 18f, if (e.isCreepingValid) tp else Ci11Red, 9.5f)
}

private fun DrawScope.drawTerminalVelocity(e: TerminalVelocityEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 104f
  val maxT = e.velocityTimeHistory.maxOf { it.first }.coerceAtLeast(0.05)
  val vMin = min(0.0, e.velocityTimeHistory.minOf { it.second })
  val vMax = max(0.0, e.velocityTimeHistory.maxOf { it.second })
  val pad = max(1e-4, (vMax - vMin) * 0.15)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  plotLine(e.velocityTimeHistory, x0, y0, w, h, 0.0, maxT, vMin - pad, vMax + pad, if (e.isRising) Ci11Green else accent, 3f)
  drawLabel(tm, "v(t) → v_t = ${String.format(Locale.US, "%.3f", e.stokesTerminalSpeedMPerS)} m/s (${if (e.isRising) "RISING" else "SETTLING"})", x0, 18f, tp, 9.5f)
}

private fun DrawScope.drawReynolds(e: ReynoldsNumberEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 40f; val w = size.width - 80f; val cy = size.height * 0.50f
  val maxScale = max(e.inertialScalePa, e.viscousScalePa).coerceAtLeast(1e-4)
  val hI = (e.inertialScalePa / maxScale * (size.height * 0.34)).toFloat().coerceAtLeast(4f)
  val hV = (e.viscousScalePa / maxScale * (size.height * 0.34)).toFloat().coerceAtLeast(4f)
  drawRect(Ci11Amber, Offset(x0 + 24f, cy + 56f - hI), Size(68f, hI))
  drawRect(Ci11Cyan, Offset(x0 + 128f, cy + 56f - hV), Size(68f, hV))
  drawLabel(tm, "Inertial\nρv²", x0 + 28f, cy + 64f, Ci11Amber, 9.5f)
  drawLabel(tm, "Viscous\nμv/L", x0 + 132f, cy + 64f, Ci11Cyan, 9.5f)
  drawLabel(tm, "Re = ${String.format(Locale.US, "%.1f", e.reynoldsNumber)}  (${e.geometry.label})", x0, 20f, tp, 10.5f)
  drawLabel(tm, e.regimeLabel, x0, 44f, accent, 11f)
}

private fun DrawScope.drawDragCoeff(e: DragCoefficientEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 104f
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  plotLine(e.logReToCdCurve, x0, y0, w, h, -0.5, 6.0, 0.0, 10.0, accent, 3f)
  val lx = log10(e.reynoldsNumber.coerceAtLeast(0.32))
  val qx = x0 + ((lx + 0.5) / 6.5 * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - (e.cdUsed.coerceAtMost(10.0) / 10.0 * h).toFloat().coerceIn(0f, h)
  drawCircle(Ci11Amber, 7f, Offset(qx, qy))
  drawLabel(tm, "C_D vs log₁₀(Re) · ${e.body.label} (C_D=${nf2(e.cdUsed)})", x0, 18f, tp, 9.5f)
}

private fun DrawScope.drawBoundaryLayer(e: BoundaryLayerEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  // Left: u(y)/U profile comparing laminar vs 1/7 turbulent
  val x0 = 36f; val y0 = 56f; val w = size.width * 0.40f; val h = size.height - 106f
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  plotLine(e.laminarProfileYToU.map { it.second to it.first }, x0, y0, w, h, 0.0, 1.05, 0.0, 1.0, Ci11Cyan, 2.6f, Ci11Dash)
  plotLine(e.turbulentProfileYToU.map { it.second to it.first }, x0, y0, w, h, 0.0, 1.05, 0.0, 1.0, Ci11Amber, 2.8f)
  drawLabel(tm, "u(y)/U: Lam vs Turb", x0, 18f, tp, 9.5f)

  // Right: δ(x) envelope growth
  val ex = size.width * 0.52f; val ew = size.width * 0.43f
  val maxD = e.deltaEnvelopeXToMm.maxOf { it.second }.coerceAtLeast(1.0)
  drawLine(tp, Offset(ex, y0 + h), Offset(ex + ew, y0 + h), 2.5f)
  drawLine(axis, Offset(ex, y0), Offset(ex, y0 + h), 1.4f)
  plotLine(e.deltaEnvelopeXToMm, ex, y0, ew, h, 0.0, e.plateLengthM, 0.0, maxD * 1.15, accent, 3f)
  drawLabel(tm, "δ(x) mm along plate", ex, 18f, accent, 9.5f)
}

private fun DrawScope.drawFlowSeparation(e: FlowSeparationEval, phase: Double, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 32f; val y0 = 60f; val w = size.width - 64f; val h = size.height - 108f
  drawLine(tp, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 2.8f)
  e.profiles.forEach { (xf, pts) ->
    val sx = x0 + (xf * w).toFloat()
    drawLine(axis.copy(alpha = 0.5f), Offset(sx, y0 + 10f), Offset(sx, y0 + h), 1.2f, pathEffect = Ci11Dash)
    val p = Path()
    pts.forEachIndexed { i, (eta, uNorm) ->
      val px = sx + (uNorm * 42f).toFloat()
      val py = y0 + h - (eta * h * 0.85f).toFloat()
      if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
    }
    val hasRev = pts.any { it.second < -0.01 }
    drawPath(p, if (hasRev) Ci11Red else Ci11Cyan, style = Stroke(2.8f, cap = StrokeCap.Round))
  }
  e.separationFracX?.let { xs ->
    val px = x0 + (xs * w).toFloat()
    drawCircle(Ci11Amber, 6.5f, Offset(px, y0 + h))
    drawLabel(tm, "SEP x=${nf2(xs)}L", px - 36f, y0 + h + 6f, Ci11Amber, 9f)
    // Illustrative recirculation swirl dot
    val swX = px + 36f + (16f * cos(phase * 6.283)).toFloat()
    val swY = y0 + h - 22f + (12f * sin(phase * 6.283)).toFloat()
    drawCircle(Ci11Red.copy(alpha = 0.7f), 5f, Offset(swX, swY))
  }
  drawLabel(tm, "Illustrative Adverse dp/dx Separation (NOT CFD)", x0, 18f, if (e.isSeparated) Ci11Red else tp, 9.5f)
}

private fun DrawScope.drawSkinFriction(e: SkinFrictionEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 46f; val y0 = 56f; val w = size.width - 88f; val h = size.height - 104f
  val maxCf = e.cfCurveXToCf.maxOf { it.second }.coerceAtLeast(1.0)
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.5f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.5f)
  plotLine(e.cfCurveXToCf, x0, y0, w, h, 0.0, e.plateLengthM, 0.0, maxCf * 1.1, accent, 3f)
  val qx = x0 + (e.evalXM / e.plateLengthM * w).toFloat().coerceIn(0f, w)
  val qy = y0 + h - ((e.result.localSkinFrictionCf * 1000.0) / (maxCf * 1.1) * h).toFloat().coerceIn(0f, h)
  drawCircle(Ci11Amber, 7f, Offset(qx, qy))
  drawLabel(tm, "Local C_f(x) ×10³ · τ_w = ${nf2(e.localWallShearPa)} Pa", x0, 18f, tp, 9.5f)
}
