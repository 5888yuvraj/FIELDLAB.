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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

private val Ci13Dash = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)
private val Ci13Cyan = Color(0xFF38BDF8)
private val Ci13Amber = Color(0xFFF59E0B)
private val Ci13Green = Color(0xFF34D399)
private val Ci13Red = Color(0xFFF87171)
private val Ci13Violet = Color(0xFFA78BFA)

/** Distinct dark-instrument Canvas renderers for CI-13 (`F69–F79`). */
internal fun DrawScope.drawFluidCi13Extension(
  payload: FluidVisualPayload,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
): Boolean {
  when (payload) {
    is FluidVisualPayload.HypersonicFlow -> drawHypersonic(payload.eval, axis, tp, tm)
    is FluidVisualPayload.Cavitation -> drawCavitation(payload.eval, axis, tp, tm)
    is FluidVisualPayload.FluidInstability -> drawInstability(payload.eval, axis, tp, tm)
    is FluidVisualPayload.RayleighTaylor -> drawRayleighTaylor(payload.eval, axis, tp, tm)
    is FluidVisualPayload.KelvinHelmholtz -> drawKelvinHelmholtz(payload.eval, axis, tp, tm)
    is FluidVisualPayload.CfdCavity -> drawCfdCavity(payload.eval, axis, tp, tm)
    is FluidVisualPayload.MultiphaseFlow -> drawMultiphase(payload.eval, axis, tp, tm)
    is FluidVisualPayload.Fsi -> drawFsi(payload.eval, axis, tp, tm)
    is FluidVisualPayload.ShallowWater -> drawShallowWater(payload.eval, axis, tp, tm)
    is FluidVisualPayload.OpenChannel -> drawOpenChannel(payload.eval, axis, tp, tm)
    is FluidVisualPayload.HydraulicJump -> drawHydraulicJump(payload.eval, axis, tp, tm)
    else -> return false
  }
  return true
}

private fun nf1(v: Double) = String.format(Locale.US, "%.1f", v)
private fun nf2(v: Double) = String.format(Locale.US, "%.2f", v)

private fun DrawScope.curve13(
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

private fun DrawScope.drawHypersonic(e: HypersonicFlowEval, axis: Color, tp: Color, tm: TextMeasurer) {
  val nx = size.width * 0.24f; val ny = size.height * 0.54f
  val mr = Math.toRadians(e.machAngleDeg)
  val len = size.width * 0.62f
  val dy = (len * tan(mr)).toFloat().coerceAtMost(size.height * 0.36f)
  // Detached bow shock arc + Mach cone
  val bow = Path().apply {
    moveTo(nx + len * 0.45f, ny - dy * 1.15f)
    quadraticTo(nx - 22f, ny, nx + len * 0.45f, ny + dy * 1.15f)
  }
  drawPath(bow, Ci13Red, style = Stroke(3.2f, cap = StrokeCap.Round))
  drawLine(Ci13Amber.copy(alpha = 0.7f), Offset(nx, ny), Offset(nx + len, ny - dy), 1.8f, pathEffect = Ci13Dash)
  drawLine(Ci13Amber.copy(alpha = 0.7f), Offset(nx, ny), Offset(nx + len, ny + dy), 1.8f, pathEffect = Ci13Dash)
  // Blunt nose body
  drawCircle(Ci13Cyan.copy(alpha = 0.85f), 16f, Offset(nx + 12f, ny))
  drawLabel(tm, "Hypersonic M=${nf1(e.mach)} · Bow shock · μ=${nf1(e.machAngleDeg)}° · T₀=${nf1(e.stagnationTempK)} K", 20f, 16f, Ci13Red, 9.5f)
  drawLabel(tm, "Ideal-gas constant γ=${nf2(e.gamma)} (no dissociation/ionization)", 20f, size.height - 24f, axis, 8.5f)
}

private fun DrawScope.drawCavitation(e: CavitationEval, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 42f; val y0 = 48f; val w = size.width - 72f; val h = size.height - 86f
  val yMin = min(e.stationCurveToPressureKPa.minOf { it.second }, e.vaporPressureKPa) - 10.0
  val yMax = max(e.stationCurveToPressureKPa.maxOf { it.second }, e.upstreamPressurePa / 1000.0) + 15.0
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.4f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.4f)
  val pvY = y0 + h - ((e.vaporPressureKPa - yMin) / (yMax - yMin) * h).toFloat().coerceIn(0f, h)
  drawLine(Ci13Red, Offset(x0, pvY), Offset(x0 + w, pvY), 2f, pathEffect = Ci13Dash)
  curve13(e.stationCurveToPressureKPa, x0, y0, w, h, 0.0, 1.0, yMin, yMax, if (e.isCavitating) Ci13Amber else Ci13Cyan, 3f)
  drawLabel(tm, "Venturi P(x) vs P_v=${nf1(e.vaporPressureKPa)} kPa · σ=${nf2(e.cavitationNumber)} (σ_i=${nf2(e.inceptionSigma)})", x0, 16f, if (e.isCavitating) Ci13Red else tp, 9.5f)
  drawLabel(tm, "P_v", x0 + 6f, pvY - 14f, Ci13Red, 8.5f)
}

private fun DrawScope.drawInstability(e: FluidInstabilityEval, axis: Color, tp: Color, tm: TextMeasurer) {
  val midY = size.height * 0.56f
  val x0 = 28f; val w = size.width - 56f
  drawLine(axis, Offset(x0, midY), Offset(x0 + w, midY), 1.2f, pathEffect = Ci13Dash)
  val c = when (e.regime) {
    InstabilityRegime.UNSTABLE -> Ci13Red
    InstabilityRegime.MARGINAL -> Ci13Amber
    InstabilityRegime.STABLE -> Ci13Green
  }
  curve13(e.interfaceXToEta, x0, 44f, w, size.height - 76f, 0.0, 2.0 * Math.PI, -0.5, 0.5, c, 3f)
  drawLabel(tm, "${e.regime.label} · σ=${nf2(e.growthRatePerS)} s⁻¹ · λ=${nf2(e.wavelengthM)} m", x0, 16f, c, 9.5f)
}

private fun DrawScope.drawRayleighTaylor(e: RayleighTaylorEval, axis: Color, tp: Color, tm: TextMeasurer) {
  val midY = size.height * 0.56f
  val x0 = 28f; val w = size.width - 56f
  val h = size.height - 84f
  // Shade upper heavy vs lower light fluid
  drawRect(Ci13Violet.copy(alpha = 0.16f), Offset(x0, 44f), Size(w, midY - 44f))
  drawRect(Ci13Cyan.copy(alpha = 0.14f), Offset(x0, midY), Size(w, h - (midY - 44f)))
  curve13(e.interfaceXToEta, x0, 44f, w, h, 0.0, 2.0 * Math.PI, -0.5, 0.5, if (e.growthRatePerS > 0) Ci13Red else Ci13Green, 3f)
  drawLabel(tm, "Rayleigh–Taylor · A=${String.format(Locale.US, "%.2f", e.atwoodNumber)} · σ=${nf2(e.growthRatePerS)} s⁻¹", x0, 16f, tp, 9.5f)
  drawLabel(tm, "ρ_top=${e.rhoUpperKgM3.toInt()}  |  ρ_bot=${e.rhoLowerKgM3.toInt()} kg/m³", x0, size.height - 24f, axis, 8.5f)
}

private fun DrawScope.drawKelvinHelmholtz(e: KelvinHelmholtzEval, axis: Color, tp: Color, tm: TextMeasurer) {
  val midY = size.height * 0.55f
  val x0 = 28f; val w = size.width - 56f
  drawLine(axis, Offset(x0, midY), Offset(x0 + w, midY), 1f, pathEffect = Ci13Dash)
  // Upper/lower opposing shear indicators
  drawLine(Ci13Cyan, Offset(x0 + 20f, 58f), Offset(x0 + 110f, 58f), 2.5f)
  drawLine(Ci13Amber, Offset(x0 + w - 20f, size.height - 40f), Offset(x0 + w - 110f, size.height - 40f), 2.5f)
  curve13(e.interfaceXToEta, x0, 48f, w, size.height - 86f, 0.0, 2.0 * Math.PI, -0.5, 0.5, if (e.growthRatePerS > 0) Ci13Red else Ci13Green, 3f)
  drawLabel(tm, "Kelvin–Helmholtz · ΔU=${nf1(e.shearVelocityMPerS)} vs ΔU_c=${nf1(e.criticalShearVelocityMPerS)} m/s (linear)", x0, 16f, tp, 9.5f)
}

private fun DrawScope.drawCfdCavity(e: CfdCavityEval, axis: Color, tp: Color, tm: TextMeasurer) {
  val n = e.gridSize
  val side = min(size.width * 0.56f, size.height - 58f)
  val ox = 28f; val oy = 40f
  val cell = side / (n - 1).coerceAtLeast(1)
  val maxSpd = e.speedGrid.maxOrNull()?.coerceAtLeast(1e-6) ?: 1.0
  for (iy in 0 until n - 1) {
    for (ix in 0 until n - 1) {
      val s = (e.speedGrid[iy * n + ix] / maxSpd).coerceIn(0.0, 1.0).toFloat()
      val c = Color(red = 0.08f + 0.8f * s, green = 0.35f + 0.35f * (1f - s), blue = 0.85f - 0.65f * s, alpha = 0.82f)
      drawRect(c, Offset(ox + ix * cell, oy + (n - 2 - iy) * cell), Size(cell + 0.5f, cell + 0.5f))
    }
  }
  drawRect(axis, Offset(ox, oy), Size(side, side), style = Stroke(1.8f))
  // Moving top lid indicator
  drawLine(Ci13Amber, Offset(ox, oy), Offset(ox + side, oy), 4f)
  // Primary vortex center marker
  val vx = ox + (e.primaryVortexCenter.x * side).toFloat()
  val vy = oy + ((1.0 - e.primaryVortexCenter.y) * side).toFloat()
  drawCircle(Color.White, 5f, Offset(vx, vy))
  // Residual sparkline on the right
  val rx = ox + side + 20f; val rw = (size.width - rx - 18f).coerceAtLeast(40f)
  val hist = e.residualHistory
  if (hist.size >= 2) {
    val maxR = hist.maxOrNull()?.coerceAtLeast(1e-6) ?: 1.0
    val pts = hist.mapIndexed { i, v -> i.toDouble() to (v / maxR) }
    drawRect(axis.copy(alpha = 0.4f), Offset(rx, oy + 14f), Size(rw, side - 30f), style = Stroke(1f))
    curve13(pts, rx, oy + 14f, rw, side - 30f, 0.0, (hist.size - 1).toDouble(), 0.0, 1.0, Ci13Green, 2.2f)
    drawLabel(tm, "Residual", rx, oy - 2f, Ci13Green, 8.5f)
  }
  drawLabel(tm, "2D Lid Cavity ${n}×${n} · Re=${nf1(e.reynoldsNumber)} · ${e.timeStepsTaken} steps", ox, 14f, tp, 9.5f)
}

private fun DrawScope.drawMultiphase(e: MultiphaseFlowEval, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 32f; val y0 = 48f; val w = size.width - 64f; val h = size.height - 84f
  drawRect(Ci13Cyan.copy(alpha = 0.14f), Offset(x0, y0), Size(w, h))
  drawRect(axis, Offset(x0, y0), Size(w, h), style = Stroke(1.8f))
  val phaseColor = when (e.kind) {
    MultiphaseKind.GAS_LIQUID -> Color.White.copy(alpha = 0.72f)
    MultiphaseKind.LIQUID_LIQUID -> Ci13Amber.copy(alpha = 0.78f)
    MultiphaseKind.SOLID_FLUID -> Color(0xFFB45309).copy(alpha = 0.85f)
  }
  val count = (e.dispersedVolumeFraction * 34).toInt().coerceIn(2, 32)
  val r = (4f + e.particleDiameterMm.toFloat() * 0.65f).coerceIn(4f, 13f)
  for (i in 0 until count) {
    val px = x0 + 16f + ((i * 73) % (w.toInt() - 32).coerceAtLeast(1))
    val py = y0 + 16f + ((i * 41) % (h.toInt() - 32).coerceAtLeast(1))
    drawCircle(phaseColor, r, Offset(px, py))
  }
  drawLabel(tm, "${e.kind.label} · ${e.flowRegimeLabel} · α=${nf2(e.dispersedVolumeFraction)}", x0, 16f, tp, 9.5f)
  drawLabel(tm, "ρ_m=${nf1(e.mixtureDensityKgM3)} kg/m³ · v_slip=${nf2(e.slipVelocityMPerS)} m/s", x0, size.height - 24f, axis, 8.5f)
}

private fun DrawScope.drawFsi(e: FsiEval, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 42f; val y0 = 46f; val w = size.width - 72f; val h = size.height - 82f
  val maxX = max(e.oneWayTimeToX.maxOf { abs(it.second) }, e.twoWayTimeToX.maxOf { abs(it.second) }).coerceAtLeast(0.01) * 1.15
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 1.4f)
  drawLine(axis, Offset(x0, y0), Offset(x0, y0 + h), 1.4f)
  curve13(e.oneWayTimeToX, x0, y0, w, h, 0.0, 4.0, -0.05 * maxX, maxX, Ci13Amber, 2.4f, Ci13Dash)
  curve13(e.twoWayTimeToX, x0, y0, w, h, 0.0, 4.0, -0.05 * maxX, maxX, Ci13Cyan, 2.8f)
  drawLabel(tm, "FSI Displacement x(t): 1-way (dashed) vs 2-way (solid)", x0, 16f, tp, 9.5f)
}

private fun DrawScope.drawShallowWater(e: ShallowWaterEval, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 36f; val y0 = 48f; val w = size.width - 64f; val h = size.height - 84f
  val maxH = max(e.leftDepthM, e.rightDepthM).coerceAtLeast(1.0) * 1.15
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 2f)
  // Fill under water surface
  val poly = Path().apply {
    moveTo(x0, y0 + h)
    e.profileXToDepth.forEach { (x, d) ->
      val px = x0 + (x / 20.0 * w).toFloat().coerceIn(0f, w)
      val py = y0 + h - (d / maxH * h).toFloat().coerceIn(0f, h)
      lineTo(px, py)
    }
    lineTo(x0 + w, y0 + h); close()
  }
  drawPath(poly, Ci13Cyan.copy(alpha = 0.28f))
  curve13(e.profileXToDepth, x0, y0, w, h, 0.0, 20.0, 0.0, maxH, Ci13Cyan, 3f)
  drawLabel(tm, "1D Shallow-Water Dam-Break · t=${nf2(e.evalTimeS)} s · CFL=${nf2(e.maxCourantNumber)}", x0, 16f, tp, 9.5f)
}

private fun DrawScope.drawOpenChannel(e: OpenChannelEval, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val baseY = size.height * 0.78f
  val chH = size.height * 0.45f
  val botW = size.width * 0.36f
  val flare = if (e.shape == ChannelShapePreset.TRAPEZOIDAL) size.width * 0.14f else 0f
  val fillFrac = (e.normalDepthM / max(e.normalDepthM * 1.35, 1.5)).toFloat().coerceIn(0.2f, 0.9f)
  val topY = baseY - chH * fillFrac
  val topFlare = flare * fillFrac
  val water = Path().apply {
    moveTo(cx - botW * 0.5f, baseY)
    lineTo(cx + botW * 0.5f, baseY)
    lineTo(cx + botW * 0.5f + topFlare, topY)
    lineTo(cx - botW * 0.5f - topFlare, topY)
    close()
  }
  drawPath(water, Ci13Cyan.copy(alpha = 0.32f))
  drawLine(Ci13Cyan, Offset(cx - botW * 0.5f - topFlare, topY), Offset(cx + botW * 0.5f + topFlare, topY), 3f)
  // Channel walls
  drawLine(axis, Offset(cx - botW * 0.5f - flare, baseY - chH), Offset(cx - botW * 0.5f, baseY), 3f)
  drawLine(axis, Offset(cx - botW * 0.5f, baseY), Offset(cx + botW * 0.5f, baseY), 3f)
  drawLine(axis, Offset(cx + botW * 0.5f, baseY), Offset(cx + botW * 0.5f + flare, baseY - chH), 3f)
  drawLabel(tm, "${e.shape.label} · y_n=${nf2(e.normalDepthM)} m · Fr=${nf2(e.froudeNumber)} (${e.flowRegimeLabel})", 24f, 16f, tp, 9.5f)
}

private fun DrawScope.drawHydraulicJump(e: HydraulicJumpEval, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 36f; val y0 = 48f; val w = size.width - 64f; val h = size.height - 84f
  val maxY = max(e.depth2M, e.depth1M).coerceAtLeast(1.0) * 1.25
  drawLine(axis, Offset(x0, y0 + h), Offset(x0 + w, y0 + h), 2.2f)
  val poly = Path().apply {
    moveTo(x0, y0 + h)
    e.profileXToDepth.forEach { (x, y) ->
      val px = x0 + (x * w).toFloat().coerceIn(0f, w)
      val py = y0 + h - (y / maxY * h).toFloat().coerceIn(0f, h)
      lineTo(px, py)
    }
    lineTo(x0 + w, y0 + h); close()
  }
  drawPath(poly, Ci13Cyan.copy(alpha = 0.28f))
  curve13(e.profileXToDepth, x0, y0, w, h, 0.0, 1.0, 0.0, maxY, Ci13Cyan, 3f)
  drawLabel(tm, "${e.jumpClassification} · Fr₁=${nf2(e.fr1)} → Fr₂=${nf2(e.fr2)} · ΔE=${nf2(e.headLossM)} m", x0, 16f, Ci13Amber, 9.5f)
}
