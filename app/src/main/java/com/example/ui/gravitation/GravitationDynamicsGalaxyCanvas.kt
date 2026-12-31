package com.example.ui.gravitation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import com.example.physics.gravitation.BarycenterEval
import com.example.physics.gravitation.BinaryStarEval
import com.example.physics.gravitation.ChaoticOrbitEval
import com.example.physics.gravitation.GalacticRotationEval
import com.example.physics.gravitation.NBodySimEval
import com.example.physics.gravitation.OrbitPrecessionEval
import com.example.physics.gravitation.SolarSystemEval
import com.example.physics.gravitation.StarClusterEval
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Canvas renderer extension for CI-8 dynamics, N-body, galactic rotation, and solar system modes:
 * `G44–G50`, `G61`, and `G63`. Strictly renders pre-computed facade DTOs.
 */
internal fun DrawScope.drawGravDynamicsGalaxyExtension(
  payload: GravitationVisualPayload,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
): Boolean {
  when (payload) {
    is GravitationVisualPayload.ChaoticOrbits -> drawChaoticOrbits(payload.eval, payload.phase, accent, axis, tp, tm)
    is GravitationVisualPayload.OrbitPrecession -> drawOrbitPrecession(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.NBodySim -> drawNBodySim(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.Barycenter -> drawBarycenter(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.BinaryStar -> drawBinaryStar(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.StarCluster -> drawStarCluster(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.GalacticRotation -> drawGalacticRotation(payload.eval, payload.isDarkMatterFocus, accent, axis, tp, tm)
    is GravitationVisualPayload.SolarSystem -> drawSolarSystem(payload.eval, accent, axis, tp, tm)
    else -> return false
  }
  return true
}

private fun DrawScope.drawScaledTrajectories(
  trajs: List<List<Pair<Double, Double>>>,
  currentPositions: List<Pair<Double, Double>>,
  labels: List<String>,
  colors: List<Color>,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
  title: String,
  footer: String,
  boxLeft: Float = 0f,
  boxWidth: Float = size.width,
  dashedTraj: List<List<Pair<Double, Double>>>? = null,
  extraTrail: List<Pair<Double, Double>>? = null,
) {
  val all = buildList {
    trajs.forEach { addAll(it) }
    dashedTraj?.forEach { addAll(it) }
    if (isEmpty()) addAll(currentPositions)
  }
  if (all.isEmpty()) return
  val maxAbs = all.maxOf { max(abs(it.first), abs(it.second)) }.coerceAtLeast(0.5)
  val pad = 34f
  val usableW = (boxWidth - 2f * pad).coerceAtLeast(40f)
  val usableH = (size.height - 2f * pad - 24f).coerceAtLeast(40f)
  val scale = min(usableW, usableH) / (2.0 * maxAbs * 1.12)
  val cx = boxLeft + boxWidth * 0.5f
  val cy = size.height * 0.5f + 4f

  fun px(p: Pair<Double, Double>) = Offset(cx + (p.first * scale).toFloat(), cy - (p.second * scale).toFloat())

  drawLine(axis.copy(alpha = 0.25f), Offset(boxLeft + 18f, cy), Offset(boxLeft + boxWidth - 18f, cy), 1f)
  drawLine(axis.copy(alpha = 0.25f), Offset(cx, 32f), Offset(cx, size.height - 26f), 1f)

  dashedTraj?.forEachIndexed { bi, pts ->
    if (pts.size >= 2) {
      val path = Path().apply { pts.forEachIndexed { i, p -> val o = px(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(path, colors[bi % colors.size].copy(alpha = 0.45f), style = Stroke(2f, pathEffect = GravDashFx))
    }
  }

  extraTrail?.takeIf { it.size >= 2 }?.let { trail ->
    val path = Path().apply { trail.forEachIndexed { i, p -> val o = px(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
    drawPath(path, GravColAmber.copy(alpha = 0.9f), style = Stroke(2.2f))
  }

  trajs.forEachIndexed { bi, pts ->
    if (pts.size >= 2) {
      val path = Path().apply { pts.forEachIndexed { i, p -> val o = px(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(path, colors[bi % colors.size].copy(alpha = 0.8f), style = Stroke(2.5f, cap = StrokeCap.Round))
    }
  }

  currentPositions.forEachIndexed { bi, p ->
    val o = px(p)
    val c = colors[bi % colors.size]
    drawCircle(c, radius = if (bi == 0 && labels.getOrNull(bi) == "Sun") 7.5f else 5.5f, center = o)
    labels.getOrNull(bi)?.let { lbl ->
      gLabel(tm, lbl, Offset(o.x + 7f, o.y - 12f), c, 8.5f)
    }
  }

  gLabel(tm, title, Offset(boxLeft + 14f, 12f), tp, 10f)
  gLabel(tm, footer, Offset(boxLeft + 14f, size.height - 20f), axis, 8.5f)
}

private fun DrawScope.drawChaoticOrbits(
  eval: ChaoticOrbitEval,
  phase: Double,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val palette = listOf(accent, GravColCyan, GravColAmber)
  val splitX = size.width * 0.56f
  val subA = eval.trajA.map { t -> t.take(max(2, (t.size * phase.coerceIn(0.05, 1.0)).toInt())) }
  val subB = eval.trajB.map { t -> t.take(max(2, (t.size * phase.coerceIn(0.05, 1.0)).toInt())) }
  val curA = subA.map { it.last() }
  drawScaledTrajectories(
    trajs = subA,
    currentPositions = curA,
    labels = listOf("1", "2", "3"),
    colors = palette,
    axis = axis,
    tp = tp,
    tm = tm,
    title = eval.preset.label,
    footer = "solid=base  dashed=+ε",
    boxLeft = 0f,
    boxWidth = splitX,
    dashedTraj = subB,
  )

  // Right panel: log10(|Δr|/ε) divergence vs time
  val div = eval.log10DivergenceCurve
  if (div.size >= 2) {
    val px0 = splitX + 26f
    val px1 = size.width - 14f
    val py0 = 36f
    val py1 = size.height - 34f
    val minT = div.first().first
    val maxT = div.last().first.let { if (it <= minT) minT + 1.0 else it }
    val minY = min(0.0, div.minOf { it.second })
    val maxY = max(1.0, div.maxOf { it.second })
    fun dx(t: Double) = px0 + (((t - minT) / (maxT - minT)) * (px1 - px0)).toFloat()
    fun dy(v: Double) = py1 - (((v - minY) / (maxY - minY)) * (py1 - py0)).toFloat()

    drawLine(axis, Offset(px0, py1), Offset(px1, py1), 1.6f)
    drawLine(axis, Offset(px0, py0), Offset(px0, py1), 1.6f)
    val path = Path().apply {
      div.forEachIndexed { i, (t, v) -> if (i == 0) moveTo(dx(t), dy(v)) else lineTo(dx(t), dy(v)) }
    }
    drawPath(path, GravColPink, style = Stroke(3.2f, cap = StrokeCap.Round))
    val lastIdx = (div.lastIndex * phase.coerceIn(0.0, 1.0)).toInt().coerceIn(0, div.lastIndex)
    val cur = div[lastIdx]
    drawCircle(GravColGreen, 6f, Offset(dx(cur.first), dy(cur.second)))
    gLabel(tm, "log₁₀(|Δr|/ε)", Offset(px0, 12f), tp, 9f)
    gLabel(tm, String.format(Locale.US, "λ≈%.2f", eval.effectiveLyapunov), Offset(px0 + 4f, py0 + 4f), GravColPink, 8.5f)
    gLabel(tm, "time", Offset((px0 + px1) * 0.5f - 12f, size.height - 20f), axis, 8.5f)
  }
}

private fun DrawScope.drawOrbitPrecession(
  eval: OrbitPrecessionEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val pts = eval.rosettePoints
  if (pts.size < 2) return
  val maxAbs = pts.maxOf { max(abs(it.first), abs(it.second)) }.coerceAtLeast(1.0)
  val pad = 36f
  val scale = min(size.width - 2 * pad, size.height - 2 * pad - 18f) / (2.0 * maxAbs * 1.1)
  val cx = size.width * 0.5f
  val cy = size.height * 0.5f + 4f
  fun px(p: Pair<Double, Double>) = Offset(cx + (p.first * scale).toFloat(), cy - (p.second * scale).toFloat())

  drawLine(axis.copy(alpha = 0.25f), Offset(pad, cy), Offset(size.width - pad, cy), 1f)
  drawLine(axis.copy(alpha = 0.25f), Offset(cx, pad), Offset(cx, size.height - pad), 1f)

  val path = Path().apply {
    pts.forEachIndexed { i, p -> val o = px(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
  }
  drawPath(path, accent.copy(alpha = 0.85f), style = Stroke(2.4f, cap = StrokeCap.Round))
  drawCircle(GravColAmber, radius = 9f, center = Offset(cx, cy))
  gLabel(tm, if (eval.preset.isEarthSatellite) "Earth" else "Focus", Offset(cx + 11f, cy - 10f), GravColAmber, 8.5f)
  gLabel(tm, "${eval.preset.label} · ${eval.totalOrbitsShown} orbits", Offset(14f, 12f), tp, 10f)
  gLabel(
    tm,
    "Rosette exaggerated ${gravFmt(eval.visualExaggeration)}×  (readouts exact)",
    Offset(14f, size.height - 20f),
    GravColAmber,
    8.5f,
  )
}

private fun DrawScope.drawNBodySim(
  eval: NBodySimEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val palette = listOf(accent, GravColCyan, GravColAmber, GravColGreen, GravColPink)
  drawScaledTrajectories(
    trajs = eval.trajectories,
    currentPositions = eval.currentPositions,
    labels = eval.bodyLabels,
    colors = palette,
    axis = axis,
    tp = tp,
    tm = tm,
    title = "${eval.preset.label} (${eval.integrator.label})",
    footer = String.format(Locale.US, "ε=%.2f  max|ΔE/E|=%.1e  enc=%d", eval.softening, eval.maxRelEnergyError, eval.closeEncounterCount),
  )
}

private fun DrawScope.drawBarycenter(
  eval: BarycenterEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val maxR = max(
    eval.bodyOrbitRadiiM.maxOrNull() ?: 1.0,
    eval.primaryRadiusM * 1.6,
  ).coerceAtLeast(1.0)
  val pad = 42f
  val scale = min(size.width - 2 * pad, size.height - 2 * pad - 18f) / (2.0 * maxR * 1.15)
  val cx = size.width * 0.5f
  val cy = size.height * 0.5f + 4f
  fun px(p: Pair<Double, Double>) = Offset(cx + (p.first * scale).toFloat(), cy - (p.second * scale).toFloat())

  // Orbits around barycentre
  eval.bodyOrbitRadiiM.forEachIndexed { idx, r ->
    val radPx = (r * scale).toFloat()
    if (radPx > 4f) {
      val col = if (idx == 0) GravColAmber else GravColCyan
      drawCircle(col.copy(alpha = 0.45f), radPx, Offset(cx, cy), style = Stroke(2f, pathEffect = GravDashFx))
    }
  }

  // Primary physical radius indicator when visible (especially Earth-Moon / Pluto-Charon)
  val primaryPx = px(eval.bodyPositionsM.first())
  val physRadPx = max(9f, (eval.primaryRadiusM * scale).toFloat())
  drawCircle(GravColAmber.copy(alpha = 0.28f), physRadPx, primaryPx)
  drawCircle(GravColAmber, physRadPx, primaryPx, style = Stroke(2f))

  // Geometric midpoint marker (shifted into barycentric frame)
  val midShiftX = eval.geometricMidpointM.x - eval.barycenterM.x
  val midShiftY = eval.geometricMidpointM.y - eval.barycenterM.y
  val midPx = px(midShiftX to midShiftY)
  drawLine(axis, Offset(midPx.x - 6f, midPx.y), Offset(midPx.x + 6f, midPx.y), 2f)
  drawLine(axis, Offset(midPx.x, midPx.y - 6f), Offset(midPx.x, midPx.y + 6f), 2f)
  gLabel(tm, "mid", Offset(midPx.x + 7f, midPx.y + 2f), axis, 8f)

  // Bodies
  val palette = listOf(GravColAmber, GravColCyan, GravColPink)
  eval.bodyPositionsM.forEachIndexed { i, p ->
    val o = px(p)
    drawCircle(palette[i % palette.size], if (i == 0) 6.5f else 6f, o)
    gLabel(tm, eval.bodyLabels[i], Offset(o.x + 8f, o.y - 16f), palette[i % palette.size], 9f)
  }

  // Barycentre crosshair
  drawCircle(GravColGreen, 6f, Offset(cx, cy))
  gLabel(tm, "CM", Offset(cx + 8f, cy - 16f), GravColGreen, 9f)
  gLabel(tm, eval.preset.label, Offset(14f, 12f), tp, 10f)
  gLabel(
    tm,
    if (eval.insidePrimary) "CM inside primary body" else "CM outside primary body",
    Offset(14f, size.height - 20f),
    if (eval.insidePrimary) GravColGreen else accent,
    9f,
  )
}

private fun DrawScope.drawBinaryStar(
  eval: BinaryStarEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  drawScaledTrajectories(
    trajs = listOf(eval.star1OrbitAu, eval.star2OrbitAu),
    currentPositions = listOf(eval.star1NowAu, eval.star2NowAu),
    labels = listOf(String.format(Locale.US, "M₁=%.1f", eval.m1Solar), String.format(Locale.US, "M₂=%.1f", eval.m2Solar)),
    colors = listOf(GravColAmber, GravColCyan),
    axis = axis,
    tp = tp,
    tm = tm,
    title = "Binary Orbits · e=${String.format(Locale.US, "%.2f", eval.eccentricity)}",
    footer = String.format(Locale.US, "T=%.2f yr   CM offset=%.1e AU", eval.periodYears, eval.barycenterOffsetAu),
  )
  // Stationary barycentre dot
  drawCircle(GravColGreen, 5f, Offset(size.width * 0.5f, size.height * 0.5f + 4f))
}

private fun DrawScope.drawStarCluster(
  eval: StarClusterEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val colors = eval.boundFlags.map { if (it) GravColCyan else GravColPink }
  val labels = List(eval.starCount) { "" }
  drawScaledTrajectories(
    trajs = eval.starTrajectories,
    currentPositions = eval.currentPositions,
    labels = labels,
    colors = colors,
    axis = axis,
    tp = tp,
    tm = tm,
    title = "${eval.starCount}-Star Cluster (cyan=bound, pink=esc)",
    footer = String.format(Locale.US, "2K/|U|: %.2f → %.2f   R_h=%.2f", eval.initialVirialRatio, eval.finalVirialRatio, eval.halfMassRadius),
  )
}

private fun DrawScope.drawGalacticRotation(
  eval: GalacticRotationEval,
  isDarkMatterFocus: Boolean,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val totalPts = eval.curveKpc.zip(eval.vTotalCurveKmS)
  val barPts = eval.curveKpc.zip(eval.vBaryonCurveKmS)
  val haloPts = eval.curveKpc.zip(eval.vHaloCurveKmS)
  drawDualCurvePlot(
    curveA = totalPts,
    curveB = barPts,
    markerX = eval.queryRadiusKpc,
    markerY = eval.queryVTotalKmS,
    xLabel = "radius r (kpc)",
    title = if (isDarkMatterFocus) "Dark Matter Halo (${eval.haloKind.label})" else "Galactic Rotation Curve",
    accent = accent,
    secondary = GravColAmber,
    axis = axis,
    tp = tp,
    tm = tm,
    legend = "solid=total  dashed=baryons  cyan=halo",
  )

  // Overlay halo velocity curve cleanly in same plot bounds
  val maxX = eval.curveKpc.last()
  val minX = eval.curveKpc.first()
  val allY = eval.vTotalCurveKmS + eval.vBaryonCurveKmS + eval.vHaloCurveKmS
  val minY = allY.minOrNull() ?: 0.0
  val maxY = (allY.maxOrNull() ?: 1.0).let { if (it <= minY) minY + 1.0 else it }
  val padL = 48f; val padR = 22f; val padT = 36f; val padB = 38f
  val pw = size.width - padL - padR
  val ph = size.height - padT - padB
  fun px(x: Double) = padL + (((x - minX) / max(1e-6, maxX - minX)) * pw).toFloat()
  fun py(y: Double) = size.height - padB - (((y - minY) / max(1e-6, maxY - minY)) * ph).toFloat()
  val hp = Path().apply {
    haloPts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(px(x), py(y)) else lineTo(px(x), py(y)) }
  }
  drawPath(hp, GravColCyan, style = Stroke(2.6f, cap = StrokeCap.Round))
}

private fun DrawScope.drawSolarSystem(
  eval: SolarSystemEval,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
) {
  val palette = listOf(GravColAmber, axis, Color(0xFFE879F9), GravColCyan, Color(0xFFFB7185))
  drawScaledTrajectories(
    trajs = eval.trajectoriesAu,
    currentPositions = eval.currentPositionsAu,
    labels = eval.bodyLabels,
    colors = palette,
    axis = axis,
    tp = tp,
    tm = tm,
    title = "${eval.preset.label} (AU · ${eval.integrator.label})",
    footer = String.format(Locale.US, "T=%.1f yr   Sun CM wobble=%.4f AU", eval.durationYears, eval.maxSunBarycenterOffsetAu),
    extraTrail = eval.barycenterTrailAu,
  )
}
