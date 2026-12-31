package com.example.ui.gravitation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import com.example.physics.gravitation.BlackHoleEval
import com.example.physics.gravitation.CosmologyExpansionEval
import com.example.physics.gravitation.CurvedSpacetimeEval
import com.example.physics.gravitation.DarkEnergyCompareEval
import com.example.physics.gravitation.EventHorizonEval
import com.example.physics.gravitation.GrFundamentalsEval
import com.example.physics.gravitation.GravLensingEval
import com.example.physics.gravitation.GravTimeDilationEval
import com.example.physics.gravitation.GravWaveEval
import com.example.physics.gravitation.NeutronStarEval
import com.example.physics.gravitation.SchwarzschildRadiusEval
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Canvas renderer extension for CI-8 general relativity, compact objects, gravitational waves,
 * and cosmology modes: `G51–G60` and `G62`. Strictly renders pre-computed facade DTOs.
 */
internal fun DrawScope.drawGravRelativityCosmosExtension(
  payload: GravitationVisualPayload,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
): Boolean {
  when (payload) {
    is GravitationVisualPayload.GrFundamentals -> drawGrFundamentals(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.CurvedSpacetime -> drawCurvedSpacetime(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.GravTimeDilation -> drawGravTimeDilation(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.GravLensing -> drawGravLensing(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.SchwarzschildRadius -> drawSchwarzschildRadius(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.BlackHole -> drawBlackHole(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.EventHorizon -> drawEventHorizon(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.NeutronStar -> drawNeutronStar(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.GravWave -> drawGravWave(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.CosmologyExpansion -> drawCosmologyExpansion(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.DarkEnergyCompare -> drawDarkEnergyCompare(payload.eval, accent, axis, tp, tm)
    else -> return false
  }
  return true
}

private fun DrawScope.drawGrFundamentals(
  eval: GrFundamentalsEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  drawDualCurvePlot(
    curveA = eval.gTtCurve,
    curveB = eval.newtonianPotentialCurve,
    markerX = eval.radiusInRs,
    markerY = eval.gTt,
    xLabel = "radius r / r_s",
    title = "Schwarzschild g_tt vs √g_tt",
    accent = accent,
    secondary = GravColCyan,
    axis = axis,
    tp = tp,
    tm = tm,
    legend = "solid=g_tt  dashed=1−r_s/2r",
  )
}

private fun DrawScope.drawCurvedSpacetime(
  eval: CurvedSpacetimeEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val pts = eval.flammProfile
  if (pts.size < 2) return
  val maxR = pts.maxOf { it.first }
  val maxZ = pts.maxOf { it.second }.coerceAtLeast(1.0)
  val cx = size.width * 0.5f
  val topY = 44f
  val botY = size.height - 40f
  val halfW = size.width * 0.43f

  fun pxX(r: Double, sign: Float) = cx + sign * ((r / maxR) * halfW).toFloat()
  fun pxY(z: Double) = botY - ((z / maxZ) * (botY - topY)).toFloat()

  // Draw Flamm paraboloid left and right branches (constant-t equatorial slice)
  val left = Path().apply { pts.forEachIndexed { i, (r, z) -> if (i == 0) moveTo(pxX(r, -1f), pxY(z)) else lineTo(pxX(r, -1f), pxY(z)) } }
  val right = Path().apply { pts.forEachIndexed { i, (r, z) -> if (i == 0) moveTo(pxX(r, 1f), pxY(z)) else lineTo(pxX(r, 1f), pxY(z)) } }
  drawPath(left, accent, style = Stroke(3.6f, cap = StrokeCap.Round))
  drawPath(right, accent, style = Stroke(3.6f, cap = StrokeCap.Round))

  // Throat rings for visual 3D cue
  for (i in 0 until pts.size step 6) {
    val (r, z) = pts[i]
    val rx = ((r / maxR) * halfW).toFloat()
    val y = pxY(z)
    drawOval(accent.copy(alpha = 0.25f), Offset(cx - rx, y - 6f), Size(rx * 2f, 12f), style = Stroke(1.4f))
  }

  // Horizon throat marker
  val rsX = ((1.0 / maxR) * halfW).toFloat()
  drawLine(GravColPink, Offset(cx - rsX, botY), Offset(cx + rsX, botY), 3f)
  gLabel(tm, "r_s throat", Offset(cx - 26f, botY + 6f), GravColPink, 8.5f)

  // Query radius marker
  val qr = eval.queryRadiusInRs.coerceIn(1.0, maxR)
  val qz = 2.0 * kotlin.math.sqrt((qr - 1.0).coerceAtLeast(0.0))
  drawCircle(GravColGreen, 7f, Offset(pxX(qr, 1f), pxY(qz)))
  drawCircle(GravColGreen, 7f, Offset(pxX(qr, -1f), pxY(qz)))
  gLabel(tm, "Flamm's Paraboloid (spatial slice only)", Offset(14f, 12f), tp, 9.5f)
  gLabel(tm, "r=${String.format(Locale.US, "%.1f", qr)} r_s", Offset(pxX(qr, 1f) + 6f, pxY(qz) - 18f), GravColGreen, 8.5f)
}

private fun DrawScope.drawGravTimeDilation(
  eval: GravTimeDilationEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val mX = (eval.emitterRadiusM / max(1.0, eval.schwarzschildRadiusM * 1.05)).let {
    eval.rateCurve.minByOrNull { p -> abs(p.second - (1.0 / eval.tauObsOverTauEmit)) }?.first
  }
  drawDualCurvePlot(
    curveA = eval.rateCurve,
    curveB = null,
    markerX = mX,
    markerY = 1.0 / eval.tauObsOverTauEmit,
    xLabel = "emitter radius (scaled)",
    title = "${eval.bodyLabel} · Clock Rate dτ/dt",
    accent = accent,
    secondary = GravColAmber,
    axis = axis,
    tp = tp,
    tm = tm,
    legend = String.format(Locale.US, "GR=%+.2g μs/d  SR=%+.2g μs/d", eval.grDriftUsPerDay, eval.srKinematicDriftUsPerDay),
  )
}

private fun DrawScope.drawGravLensing(
  eval: GravLensingEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val cx = size.width * 0.5f
  val cy = size.height * 0.5f + 4f
  val unitPx = min(size.width, size.height) * 0.16f

  // Einstein ring
  drawCircle(GravColAmber.copy(alpha = 0.7f), unitPx, Offset(cx, cy), style = Stroke(2.2f, pathEffect = GravDashFx))
  gLabel(tm, "θ_E", Offset(cx + unitPx * 0.72f, cy - unitPx * 0.76f), GravColAmber, 8.5f)

  // Central lens mass
  drawCircle(tp.copy(alpha = 0.9f), 9f, Offset(cx, cy))
  gLabel(tm, "Lens", Offset(cx - 12f, cy + 12f), axis, 8.5f)

  // Unlensed source position (vertical axis)
  val srcY = cy - (eval.sourceOffsetBetaNorm * unitPx).toFloat()
  drawCircle(axis.copy(alpha = 0.8f), 6f, Offset(cx, srcY), style = Stroke(2f))
  gLabel(tm, "β", Offset(cx + 9f, srcY - 8f), axis, 8.5f)

  // Two lensed images θ+ and θ−
  val yPlus = cy - (eval.imagePlusNorm * unitPx).toFloat()
  val yMinus = cy - (eval.imageMinusNorm * unitPx).toFloat()
  val arcWPlus = (10f + eval.magnificationPlus.coerceAtMost(8.0) * 5f).toFloat()
  val arcWMinus = (8f + abs(eval.magnificationMinus).coerceAtMost(8.0) * 5f).toFloat()
  drawOval(accent, Offset(cx - arcWPlus, yPlus - 5.5f), Size(arcWPlus * 2f, 11f))
  drawOval(GravColCyan, Offset(cx - arcWMinus, yMinus - 5f), Size(arcWMinus * 2f, 10f))
  gLabel(tm, String.format(Locale.US, "θ+ (μ=%.2f)", eval.magnificationPlus), Offset(cx + arcWPlus + 6f, yPlus - 8f), accent, 8.5f)
  gLabel(tm, String.format(Locale.US, "θ− (μ=%.2f)", eval.magnificationMinus), Offset(cx + arcWMinus + 6f, yMinus - 8f), GravColCyan, 8.5f)

  gLabel(tm, "Point-Mass Thin Lens (image plane)", Offset(14f, 12f), tp, 9.5f)
  gLabel(tm, String.format(Locale.US, "α=%.3g″  total μ=%.2f×", eval.deflectionArcsec, eval.totalMagnification), Offset(14f, size.height - 20f), GravColGreen, 8.5f)
}

private fun DrawScope.drawSchwarzschildRadius(
  eval: SchwarzschildRadiusEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val items = eval.comparisons
  if (items.isEmpty()) return
  val padL = 78f; val padR = 24f; val padT = 36f; val padB = 34f
  val minLog = items.minOf { min(it.second, it.third) } - 0.5
  val maxLog = items.maxOf { max(it.second, it.third) } + 0.5
  val rowH = (size.height - padT - padB) / items.size
  fun px(logM: Double) = padL + (((logM - minLog) / max(1e-6, maxLog - minLog)) * (size.width - padL - padR)).toFloat()

  drawLine(axis.copy(alpha = 0.4f), Offset(padL, padT), Offset(padL, size.height - padB), 1.4f)
  items.forEachIndexed { idx, (label, logRs, logR) ->
    val y = padT + rowH * (idx + 0.5f)
    val xRs = px(logRs); val xR = px(logR)
    drawLine(axis.copy(alpha = 0.2f), Offset(padL, y), Offset(size.width - padR, y), 1f)
    drawLine(accent.copy(alpha = 0.55f), Offset(xRs, y), Offset(xR, y), 3f)
    drawCircle(GravColPink, 6.5f, Offset(xRs, y))
    drawCircle(GravColCyan, 6f, Offset(xR, y))
    gLabel(tm, label.take(10), Offset(8f, y - 7f), tp, 8.5f)
  }
  gLabel(tm, "log₁₀(r / m) — pink: r_s, cyan: R_phys", Offset(14f, 12f), tp, 9.5f)
  gLabel(tm, String.format(Locale.US, "Selected r_s=%s km", gravFmt(eval.schwarzschildRadiusM / 1000.0)), Offset(14f, size.height - 20f), GravColPink, 8.5f)
}

private fun DrawScope.drawBlackHole(
  eval: BlackHoleEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val cx = size.width * 0.5f
  val cy = size.height * 0.5f + 6f
  val unitR = min(size.width, size.height) * 0.085f
  val rsPx = unitR * 1.0f
  val phPx = unitR * 1.5f
  val iscoPx = unitR * 3.0f
  val probePx = (unitR * eval.probeRadiusInRs.coerceIn(1.1, 4.6).toFloat())

  // Conceptual accretion disc band
  drawOval(GravColAmber.copy(alpha = 0.22f), Offset(cx - iscoPx * 1.55f, cy - 16f), Size(iscoPx * 3.1f, 32f))
  drawOval(GravColAmber.copy(alpha = 0.55f), Offset(cx - iscoPx * 1.55f, cy - 16f), Size(iscoPx * 3.1f, 32f), style = Stroke(2f))

  // ISCO & Photon sphere
  drawCircle(GravColCyan.copy(alpha = 0.65f), iscoPx, Offset(cx, cy), style = Stroke(2f, pathEffect = GravDashFx))
  drawCircle(GravColAmber.copy(alpha = 0.85f), phPx, Offset(cx, cy), style = Stroke(2.2f))

  // Event horizon shadow
  drawCircle(Color.Black, rsPx, Offset(cx, cy))
  drawCircle(GravColPink, rsPx, Offset(cx, cy), style = Stroke(2.4f))

  // Probe orbit marker
  drawCircle(GravColGreen, 6f, Offset(cx + probePx, cy))

  gLabel(tm, "r_s", Offset(cx - 10f, cy - 6f), GravColPink, 8.5f)
  gLabel(tm, "1.5 r_s", Offset(cx + phPx + 4f, cy - 26f), GravColAmber, 8f)
  gLabel(tm, "ISCO 3 r_s", Offset(cx + iscoPx * 0.65f, cy - iscoPx * 0.78f), GravColCyan, 8.5f)
  gLabel(tm, "probe", Offset(cx + probePx - 14f, cy + 10f), GravColGreen, 8.5f)
  gLabel(tm, "Schwarzschild BH (conceptual disc)", Offset(14f, 12f), tp, 9.5f)
  gLabel(tm, String.format(Locale.US, "r_s=%s km  T_H=%.2e K", gravFmt(eval.schwarzschildRadiusKm), eval.hawkingTempK), Offset(14f, size.height - 20f), axis, 8.5f)
}

private fun DrawScope.drawEventHorizon(
  eval: EventHorizonEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val midX = size.width * 0.52f
  // Left: light cone tipping curve c·dt/dr
  val c1 = eval.ingoingConeCurve
  if (c1.size >= 2) {
    val px0 = 36f; val px1 = midX - 16f; val py0 = 38f; val py1 = size.height - 34f
    val minR = c1.first().first; val maxR = c1.last().first
    val maxS = c1.maxOf { it.second }.coerceAtLeast(2.0)
    fun dx(r: Double) = px0 + (((r - minR) / max(1e-6, maxR - minR)) * (px1 - px0)).toFloat()
    fun dy(v: Double) = py1 - ((v / maxS) * (py1 - py0)).toFloat()
    drawLine(axis, Offset(px0, py1), Offset(px1, py1), 1.5f)
    drawLine(GravColPink, Offset(px0, py0), Offset(px0, py1), 2.5f, pathEffect = GravDashFx)
    val path = Path().apply { c1.forEachIndexed { i, (r, s) -> if (i == 0) moveTo(dx(r), dy(s)) else lineTo(dx(r), dy(s)) } }
    drawPath(path, accent, style = Stroke(3.2f, cap = StrokeCap.Round))
    drawCircle(GravColGreen, 6f, Offset(dx(eval.probeRadiusInRs.coerceIn(minR, maxR)), dy(eval.schwarzschildSlopeDtDr.coerceAtMost(maxS))))
    gLabel(tm, "Light cone c·dt/dr", Offset(px0, 12f), tp, 9f)
    gLabel(tm, "r/r_s → ∞", Offset(px0 + 18f, size.height - 20f), axis, 8.5f)
  }

  // Right: log10(K/K_horizon) finite across r_s, diverging at r=0
  val c2 = eval.kretschmannCurve
  if (c2.size >= 2) {
    val px0 = midX + 20f; val px1 = size.width - 14f; val py0 = 38f; val py1 = size.height - 34f
    val minR = c2.first().first; val maxR = c2.last().first
    val minY = c2.minOf { it.second }; val maxY = c2.maxOf { it.second }.let { if (it <= minY) minY + 1.0 else it }
    fun dx(r: Double) = px0 + (((r - minR) / max(1e-6, maxR - minR)) * (px1 - px0)).toFloat()
    fun dy(v: Double) = py1 - (((v - minY) / (maxY - minY)) * (py1 - py0)).toFloat()
    drawLine(axis, Offset(px0, py1), Offset(px1, py1), 1.5f)
    drawLine(GravColPink, Offset(dx(1.0), py0), Offset(dx(1.0), py1), 2f, pathEffect = GravDashFx)
    val path = Path().apply { c2.forEachIndexed { i, (r, v) -> if (i == 0) moveTo(dx(r), dy(v)) else lineTo(dx(r), dy(v)) } }
    drawPath(path, GravColCyan, style = Stroke(3.2f, cap = StrokeCap.Round))
    drawCircle(GravColPink, 5.5f, Offset(dx(1.0), dy(0.0)))
    gLabel(tm, "log₁₀(K/K_rs)", Offset(px0, 12f), tp, 9f)
    gLabel(tm, "finite at r_s!", Offset(dx(1.0) + 5f, dy(0.0) - 14f), GravColPink, 8f)
  }
}

private fun DrawScope.drawNeutronStar(
  eval: NeutronStarEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val buchPts = eval.massRadiusCurve.map { it.first to it.second }
  drawDualCurvePlot(
    curveA = buchPts,
    curveB = null,
    markerX = eval.radiusKm,
    markerY = eval.massSolar,
    xLabel = "radius R (km)",
    title = "Buchdahl Limit GM/(Rc²) < 4/9",
    accent = GravColPink,
    secondary = GravColAmber,
    axis = axis,
    tp = tp,
    tm = tm,
    legend = if (eval.satisfiesBuchdahl) "green marker=stable bound" else "ABOVE BUCHDAHL LIMIT",
  )
}

private fun DrawScope.drawGravWave(
  eval: GravWaveEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  // Left: 16 free test particles deformed by TT-gauge h+ / hx
  val cx = size.width * 0.28f
  val cy = size.height * 0.52f
  val rad = min(size.width * 0.2f, size.height * 0.34f)
  drawCircle(axis.copy(alpha = 0.28f), rad, Offset(cx, cy), style = Stroke(1.5f, pathEffect = GravDashFx))
  eval.ringPoints.forEach { (x, y) ->
    drawCircle(accent, 5.5f, Offset(cx + (x * rad).toFloat(), cy - (y * rad).toFloat()))
  }
  gLabel(tm, "TT-gauge ring", Offset(14f, 12f), tp, 9.5f)
  gLabel(tm, String.format(Locale.US, "amp≈%.1e×", eval.visualAmplification), Offset(14f, size.height - 20f), GravColAmber, 8.5f)

  // Right: waveform h(t) in 10^-21
  val wf = eval.waveformPoints
  if (wf.size >= 2) {
    val px0 = size.width * 0.52f; val px1 = size.width - 14f; val py0 = 38f; val py1 = size.height - 34f
    val maxH = max(1.0, wf.maxOf { abs(it.second) })
    fun dx(u: Double) = px0 + (u * (px1 - px0)).toFloat()
    fun dy(h: Double) = (py0 + py1) * 0.5f - ((h / maxH) * ((py1 - py0) * 0.45f)).toFloat()
    drawLine(axis.copy(alpha = 0.4f), Offset(px0, (py0 + py1) * 0.5f), Offset(px1, (py0 + py1) * 0.5f), 1.4f)
    val path = Path().apply { wf.forEachIndexed { i, (u, h) -> if (i == 0) moveTo(dx(u), dy(h)) else lineTo(dx(u), dy(h)) } }
    drawPath(path, GravColCyan, style = Stroke(3f, cap = StrokeCap.Round))
    val idx = ((eval.phaseRad / (4.0 * kotlin.math.PI)) * wf.lastIndex).toInt().coerceIn(0, wf.lastIndex)
    val cur = wf[idx]
    drawCircle(GravColGreen, 6f, Offset(dx(cur.first), dy(cur.second)))
    gLabel(tm, "Strain h(t) [10⁻²¹]", Offset(px0, 12f), tp, 9f)
  }
}

private fun DrawScope.drawCosmologyExpansion(
  eval: CosmologyExpansionEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val aCurve = eval.timesGyr.zip(eval.scaleFactors)
  val hMax = (eval.hubbleCurve.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
  val hNorm = eval.timesGyr.zip(eval.hubbleCurve.map { it / hMax })
  drawDualCurvePlot(
    curveA = aCurve,
    curveB = hNorm,
    markerX = (eval.ageGyr - eval.lookbackGyr).coerceAtLeast(eval.timesGyr.firstOrNull() ?: 0.0),
    markerY = eval.scaleFactorA,
    xLabel = "cosmic time t (Gyr)",
    title = "${eval.preset.label} · a(t) & H(t)",
    accent = accent,
    secondary = GravColAmber,
    axis = axis,
    tp = tp,
    tm = tm,
    legend = "solid=a(t)  dashed=H(t)/H_max",
  )
}

private fun DrawScope.drawDarkEnergyCompare(
  eval: DarkEnergyCompareEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  drawDualCurvePlot(
    curveA = eval.lcdmCurve,
    curveB = eval.matterOnlyCurve,
    markerX = null,
    markerY = null,
    xLabel = "cosmic time t (Gyr)",
    title = String.format(Locale.US, "ΛCDM (Ω_Λ=%.2f) vs EdS vs Milne", eval.omegaLambda),
    accent = accent,
    secondary = GravColAmber,
    axis = axis,
    tp = tp,
    tm = tm,
    legend = "solid=ΛCDM  dashed=EdS  cyan=Milne",
  )
  // Overlay empty Milne coasting curve
  val all = eval.lcdmCurve + eval.matterOnlyCurve + eval.milneCurve
  if (all.size >= 2 && eval.milneCurve.size >= 2) {
    val minX = all.minOf { it.first }; val maxX = all.maxOf { it.first }.let { if (it <= minX) minX + 1.0 else it }
    val minY = all.minOf { it.second }; val maxY = all.maxOf { it.second }.let { if (it <= minY) minY + 1.0 else it }
    val padL = 48f; val padR = 22f; val padT = 36f; val padB = 38f
    val pw = size.width - padL - padR; val ph = size.height - padT - padB
    fun px(x: Double) = padL + (((x - minX) / (maxX - minX)) * pw).toFloat()
    fun py(y: Double) = size.height - padB - (((y - minY) / (maxY - minY)) * ph).toFloat()
    val mp = Path().apply {
      eval.milneCurve.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(px(x), py(y)) else lineTo(px(x), py(y)) }
    }
    drawPath(mp, GravColCyan, style = Stroke(2.6f, cap = StrokeCap.Round))
  }
}
