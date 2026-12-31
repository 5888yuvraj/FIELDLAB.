package com.example.ui.gravitation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import com.example.physics.gravitation.*
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val SfDash = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)
private val SfCyan = Color(0xFF38BDF8)
private val SfAmber = Color(0xFFF59E0B)
private val SfGreen = Color(0xFF34D399)
private val SfRed = Color(0xFFF87171)

/**
 * Canvas renderer extension for CI-9 planetary & space-flight modes (`G64–G75`).
 * Renders strictly pre-computed [GravitationSpaceFlightFacade] DTOs.
 */
internal fun DrawScope.drawGravSpaceFlightExtension(
  payload: GravitationVisualPayload,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
): Boolean {
  when (payload) {
    is GravitationVisualPayload.PlanetaryMotion -> drawPlanetaryMotion(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.MoonMotion -> drawMoonMotion(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.Eclipse -> drawEclipse(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.TidalLocking -> drawTidalLocking(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.SmallBody -> drawSmallBody(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.MeteorTrajectory -> drawMeteorTrajectory(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.SpacecraftTrajectory -> drawSpacecraftTrajectory(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.RocketPropulsion -> drawRocketPropulsion(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.MultiStageRocket -> drawMultiStageRocket(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.Interplanetary -> drawInterplanetary(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.Reentry -> drawReentry(payload.eval, accent, axis, tp, tm)
    is GravitationVisualPayload.SpaceDebris -> drawSpaceDebris(payload.eval, accent, axis, tp, tm)
    else -> return false
  }
  return true
}

private fun DrawScope.drawClosedPolyline(pts: List<Pair<Double, Double>>, cx: Float, cy: Float, scale: Float, color: Color, strokeWidth: Float = 2.2f, dash: PathEffect? = null) {
  if (pts.size < 2) return
  val path = Path()
  pts.forEachIndexed { idx, (x, y) ->
    val px = cx + (x * scale).toFloat()
    val py = cy - (y * scale).toFloat()
    if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
  }
  drawPath(path, color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, pathEffect = dash))
}

private fun DrawScope.drawGravLabel(tm: TextMeasurer, text: String, x: Float, y: Float, color: Color, sp: Float = 10f) {
  gLabel(tm, text, Offset(x, y), color, sp)
}

private fun DrawScope.drawMiniCurvePlot(
  pts: List<Pair<Double, Double>>,
  x: Float,
  y: Float,
  w: Float,
  h: Float,
  curveColor: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
  title: String,
) {
  if (pts.size < 2 || w <= 12f || h <= 12f) return
  val minX = pts.minOf { it.first }
  val maxX = pts.maxOf { it.first }.let { if (it <= minX) minX + 1.0 else it }
  val minY = pts.minOf { it.second }
  val maxY = pts.maxOf { it.second }.let { if (it <= minY) minY + 1.0 else it }
  val padL = 8f; val padR = 8f; val padT = 22f; val padB = 10f
  val pw = (w - padL - padR).coerceAtLeast(1f)
  val ph = (h - padT - padB).coerceAtLeast(1f)
  fun px(vx: Double) = x + padL + (((vx - minX) / (maxX - minX)) * pw).toFloat()
  fun py(vy: Double) = y + padT + ((1.0 - (vy - minY) / (maxY - minY)) * ph).toFloat()

  drawLine(axis, Offset(x + padL, y + h - padB), Offset(x + w - padR, y + h - padB), 1.4f)
  drawLine(axis, Offset(x + padL, y + padT), Offset(x + padL, y + h - padB), 1.4f)
  val path = Path().apply {
    pts.forEachIndexed { i, p ->
      if (i == 0) moveTo(px(p.first), py(p.second)) else lineTo(px(p.first), py(p.second))
    }
  }
  drawPath(path, curveColor, style = Stroke(width = 2.6f, cap = StrokeCap.Round))
  drawGravLabel(tm, title, x + padL, y + 4f, tp, 9.5f)
}

private fun DrawScope.drawPlanetaryMotion(e: PlanetaryMotionEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val cy = size.height * 0.52f
  val maxR = e.keplerPointsAu.maxOfOrNull { max(abs(it.first), abs(it.second)) } ?: 1.5
  val scale = (min(size.width, size.height) * 0.37f) / maxR.toFloat().coerceAtLeast(0.2f)
  drawLine(axis.copy(alpha = 0.25f), Offset(cx - size.width * 0.4f, cy), Offset(cx + size.width * 0.4f, cy), 1f)
  drawLine(axis.copy(alpha = 0.25f), Offset(cx, cy - size.height * 0.38f), Offset(cx, cy + size.height * 0.38f), 1f)
  drawClosedPolyline(e.keplerPointsAu, cx, cy, scale, accent.copy(alpha = 0.7f), 2.5f)
  if (e.includeJupiterPerturb) drawClosedPolyline(e.perturbedPointsAu, cx, cy, scale, SfAmber.copy(alpha = 0.85f), 2f, SfDash)
  drawCircle(SfAmber, 12f, Offset(cx, cy))
  val px = cx + (e.currentPlanetAu.first * scale).toFloat()
  val py = cy - (e.currentPlanetAu.second * scale).toFloat()
  drawCircle(SfCyan, 7.5f, Offset(px, py))
  drawGravLabel(tm, "${e.preset.label} (Kepler solid${if (e.includeJupiterPerturb) ", +Jupiter dashed" else ""})", 14f, 14f, tp)
}

private fun DrawScope.drawMoonMotion(e: MoonMotionEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val cy = size.height * 0.52f
  val maxR = e.orbitPointsKm.maxOfOrNull { max(abs(it.first), abs(it.second)) } ?: 384400.0
  val scale = (min(size.width, size.height) * 0.36f) / maxR.toFloat().coerceAtLeast(1f)
  drawClosedPolyline(e.orbitPointsKm, cx, cy, scale, accent.copy(alpha = 0.75f), 2.2f)
  drawCircle(SfAmber, 4f, Offset(cx, cy)) // barycentre cross
  drawLine(SfAmber, Offset(cx - 8f, cy), Offset(cx + 8f, cy), 1.5f)
  drawLine(SfAmber, Offset(cx, cy - 8f), Offset(cx, cy + 8f), 1.5f)
  val wobbleScale = if (e.barycenterInsidePrimary) 18f else 1f
  val prx = cx + (e.currentPrimaryKm.first * scale * wobbleScale).toFloat()
  val pry = cy - (e.currentPrimaryKm.second * scale * wobbleScale).toFloat()
  drawCircle(SfCyan, 13f, Offset(prx, pry))
  val mx = cx + (e.currentMoonKm.first * scale).toFloat()
  val my = cy - (e.currentMoonKm.second * scale).toFloat()
  drawCircle(Color(0xFFE2E8F0), 6.5f, Offset(mx, my))
  drawGravLabel(tm, "${e.preset.primaryName} & ${e.preset.moonName} around CM (+)${if (e.barycenterInsidePrimary) " [wobble ×18]" else ""}", 14f, 14f, tp)
}

private fun DrawScope.drawEclipse(e: EclipseEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cy = size.height * 0.52f
  val sunX = size.width * 0.14f
  val earthX = size.width * 0.72f
  val moonAngle = Math.toRadians(e.phaseAngleDeg)
  val orbitR = min(size.width, size.height) * 0.24f
  val moonX = earthX - (cos(moonAngle) * orbitR).toFloat()
  val moonY = cy - (sin(moonAngle) * orbitR * 0.65f + (e.nodalInclinationDeg / 6.0) * 34f * cos(moonAngle)).toFloat()

  drawCircle(SfAmber, 28f, Offset(sunX, cy))
  drawCircle(axis.copy(alpha = 0.35f), orbitR, Offset(earthX, cy), style = Stroke(1.2f, pathEffect = SfDash))
  // Shadow cone illustration
  val coneOrigin = if (e.isSolarSide) Offset(moonX, moonY) else Offset(earthX, cy)
  val coneEndX = if (e.isSolarSide) size.width * 0.92f else size.width * 0.96f
  val coneColor = if (e.classification == EclipseClassification.NONE) axis.copy(alpha = 0.18f) else SfRed.copy(alpha = 0.28f)
  val penPath = Path().apply {
    moveTo(coneOrigin.x, coneOrigin.y - 11f)
    lineTo(coneEndX, coneOrigin.y - 34f)
    lineTo(coneEndX, coneOrigin.y + 34f)
    lineTo(coneOrigin.x, coneOrigin.y + 11f)
    close()
  }
  drawPath(penPath, coneColor)
  val umbPath = Path().apply {
    moveTo(coneOrigin.x, coneOrigin.y - 9f)
    lineTo(min(coneEndX, coneOrigin.x + 170f), coneOrigin.y)
    lineTo(coneOrigin.x, coneOrigin.y + 9f)
    close()
  }
  drawPath(umbPath, Color(0xFF0F172A).copy(alpha = 0.7f))
  drawCircle(SfCyan, 16f, Offset(earthX, cy))
  drawCircle(Color(0xFFE2E8F0), 8f, Offset(moonX, moonY))
  drawGravLabel(tm, "Geometry: ${e.classification.label}  (phase ${String.format(Locale.US, "%.0f°", e.phaseAngleDeg)}, node ${String.format(Locale.US, "%.1f°", e.nodalInclinationDeg)})", 14f, 14f, tp)
  drawGravLabel(tm, "Not to scale: umbra/penumbra angles exaggerated", 14f, size.height - 26f, axis)
}

private fun DrawScope.drawTidalLocking(e: TidalLockingEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.30f; val cy = size.height * 0.52f
  val lagRad = Math.toRadians(e.bulgeLagDeg)
  val moonX = size.width * 0.56f
  drawLine(axis.copy(alpha = 0.4f), Offset(cx, cy), Offset(moonX, cy), 1.4f, pathEffect = SfDash)
  // Tidal bulge ellipse rotated by lag angle
  val bulgePts = (0..36).map { i ->
    val th = 2.0 * PI * i / 36.0
    val r = 34f + 9f * cos(2.0 * (th - lagRad)).toFloat()
    Offset(cx + r * cos(th).toFloat(), cy - r * sin(th).toFloat())
  }
  val bp = Path().apply { bulgePts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }
  drawPath(bp, SfCyan.copy(alpha = 0.32f))
  drawPath(bp, SfCyan, style = Stroke(2f))
  drawCircle(Color(0xFFE2E8F0), 11f, Offset(moonX, cy))
  drawGravLabel(tm, "Bulge lag δ = ${String.format(Locale.US, "%.1f°", e.bulgeLagDeg)}", cx - 48f, cy + 52f, tp)
  // Right panel: spin/orbit ratio decay curve
  drawMiniCurvePlot(e.spinDecayCurve, size.width * 0.63f, size.height * 0.22f, size.width * 0.33f, size.height * 0.56f, accent, axis, tp, tm, "Despin t/τ → 1")
}

private fun DrawScope.drawSmallBody(e: SmallBodyEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val cy = size.height * 0.52f
  val maxR = e.orbitPointsAu.maxOfOrNull { max(abs(it.first), abs(it.second)) } ?: 2.0
  val scale = (min(size.width, size.height) * 0.38f) / maxR.toFloat().coerceAtLeast(1f)
  drawCircle(SfGreen.copy(alpha = 0.35f), (e.earthOrbitRadiusAu * scale).toFloat(), Offset(cx, cy), style = Stroke(1.3f, pathEffect = SfDash))
  if (3.0 * scale < min(size.width, size.height) * 0.45f) {
    drawCircle(SfCyan.copy(alpha = 0.28f), (3.0 * scale).toFloat(), Offset(cx, cy), style = Stroke(1.2f, pathEffect = SfDash))
  }
  drawClosedPolyline(e.orbitPointsAu, cx, cy, scale, accent, 2.3f)
  drawCircle(SfAmber, 10f, Offset(cx, cy))
  val bx = cx + (e.currentBodyAu.first * scale).toFloat()
  val by = cy - (e.currentBodyAu.second * scale).toFloat()
  drawCircle(if (e.crossesFrostLine) SfCyan else SfGreen, 6.5f, Offset(bx, by))
  drawGravLabel(tm, "${e.preset.label} · Earth=green, 3 AU frost=cyan", 14f, 14f, tp)
}

private fun DrawScope.drawMeteorTrajectory(e: MeteorTrajectoryEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val padX = 48f; val padY = 44f
  val w = size.width * 0.52f - padX; val h = size.height - 2 * padY
  val maxX = e.trajectoryKm.maxOfOrNull { it.first }?.coerceAtLeast(10.0) ?: 100.0
  val maxY = 115.0
  val path = Path()
  e.trajectoryKm.forEachIndexed { i, (x, y) ->
    val px = padX + (x / maxX * w).toFloat()
    val py = padY + ((1.0 - y / maxY) * h).toFloat()
    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
  }
  drawLine(axis, Offset(padX, padY + h), Offset(padX + w, padY + h), 1.5f)
  drawLine(axis, Offset(padX, padY), Offset(padX, padY + h), 1.5f)
  drawPath(path, SfAmber, style = Stroke(3f, cap = StrokeCap.Round))
  drawMiniCurvePlot(e.decelCurveG.map { it.second to it.first }, size.width * 0.58f, padY, size.width * 0.37f, h, SfRed, axis, tp, tm, "Decel (g) vs Alt (km)")
  drawGravLabel(tm, "Entry ${e.outcomeLabel} (0–110 km)", padX, 14f, tp)
}

private fun DrawScope.drawSpacecraftTrajectory(e: SpacecraftTrajectoryEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val cy = size.height * 0.52f
  val maxR = e.orbitPointsKm.maxOfOrNull { max(abs(it.first), abs(it.second)) } ?: 8000.0
  val scale = (min(size.width, size.height) * 0.38f) / maxR.toFloat().coerceAtLeast(1f)
  drawCircle(SfCyan.copy(alpha = 0.25f), (e.referenceCircleKm * scale).toFloat(), Offset(cx, cy))
  drawCircle(SfCyan, (e.referenceCircleKm * scale).toFloat(), Offset(cx, cy), style = Stroke(2f))
  drawClosedPolyline(e.orbitPointsKm, cx, cy, scale, accent, 2.4f)
  val sx = cx + (e.currentPosKm.first * scale).toFloat()
  val sy = cy - (e.currentPosKm.second * scale).toFloat()
  drawCircle(SfAmber, 7f, Offset(sx, sy))
  drawGravLabel(tm, "${e.perturbChoice.label} · 1.5 orbits (J₂ visual scale)", 14f, 14f, tp)
}

private fun DrawScope.drawRocketPropulsion(e: RocketPropulsionEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  drawMiniCurvePlot(e.deltaVCurve, 36f, 44f, size.width * 0.44f, size.height - 80f, accent, axis, tp, tm, "Ideal Δv(t/t_b) m/s")
  drawMiniCurvePlot(e.massCurve, size.width * 0.53f, 44f, size.width * 0.42f, size.height - 80f, SfAmber, axis, tp, tm, "Mass fraction m/m₀")
  drawGravLabel(tm, "Tsiolkovsky: ideal Δv = ${String.format(Locale.US, "%.0f", e.idealDeltaVMPerS)} m/s, net ≈ ${String.format(Locale.US, "%.0f", e.netDeltaVMPerS)} m/s", 14f, 14f, tp)
}

private fun DrawScope.drawMultiStageRocket(e: MultiStageRocketEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val padX = 42f; val topY = 54f; val h = size.height - 108f; val w = size.width - 84f
  val maxDv = max(e.totalDeltaVMPerS, e.equivalentSstoDeltaVMPerS).coerceAtLeast(1000.0)
  // Draw SSTO bar vs Stacked Stage bar
  val barW = w * 0.24f
  val sstoH = (e.equivalentSstoDeltaVMPerS / maxDv * h).toFloat()
  drawRect(SfRed.copy(alpha = 0.65f), Offset(padX + w * 0.12f, topY + h - sstoH), Size(barW, sstoH))
  drawGravLabel(tm, "SSTO\n${String.format(Locale.US, "%.0f", e.equivalentSstoDeltaVMPerS)} m/s", padX + w * 0.12f, topY + h + 8f, tp)

  val colors = listOf(accent, SfCyan, SfGreen)
  var yCur = topY + h
  val xStage = padX + w * 0.58f
  e.stages.forEachIndexed { idx, st ->
    val sh = (st.deltaVMPerS / maxDv * h).toFloat()
    yCur -= sh
    drawRect(colors[idx % colors.size].copy(alpha = 0.8f), Offset(xStage, yCur), Size(barW, sh))
    drawGravLabel(tm, "S${st.stageIndex}: +${String.format(Locale.US, "%.0f", st.deltaVMPerS)}", xStage + barW + 8f, yCur + sh * 0.35f, tp)
  }
  drawGravLabel(tm, "${e.stageCount}-Stage\n${String.format(Locale.US, "%.0f", e.totalDeltaVMPerS)} m/s", xStage, topY + h + 8f, tp)
  drawGravLabel(tm, "Staging Δv advantage: +${String.format(Locale.US, "%.0f", e.stagingAdvantageMPerS)} m/s", 14f, 14f, tp)
}

private fun DrawScope.drawInterplanetary(e: InterplanetaryEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val cy = size.height * 0.52f
  val maxR = max(e.originOrbitAu, e.targetOrbitAu).coerceAtLeast(1.0)
  val scale = (min(size.width, size.height) * 0.38f) / maxR.toFloat()
  drawCircle(SfCyan.copy(alpha = 0.55f), (e.originOrbitAu * scale).toFloat(), Offset(cx, cy), style = Stroke(1.6f))
  drawCircle(SfAmber.copy(alpha = 0.55f), (e.targetOrbitAu * scale).toFloat(), Offset(cx, cy), style = Stroke(1.6f))
  drawClosedPolyline(e.transferPointsAu, cx, cy, scale, accent, 2.8f, SfDash)
  drawCircle(SfAmber, 11f, Offset(cx, cy))
  val px = cx + (e.currentCraftAu.first * scale).toFloat()
  val py = cy - (e.currentCraftAu.second * scale).toFloat()
  drawCircle(SfGreen, 7f, Offset(px, py))
  drawGravLabel(tm, "${e.preset.label} · TOF ${String.format(Locale.US, "%.0f d", e.transferTimeDays)}", 14f, 14f, tp)
}

private fun DrawScope.drawReentry(e: ReentryEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  drawMiniCurvePlot(e.altVsSpeedProfile, 36f, 44f, size.width * 0.44f, size.height - 80f, SfCyan, axis, tp, tm, "Alt (km) vs v (km/s)")
  drawMiniCurvePlot(e.altVsGLoadProfile, size.width * 0.53f, 44f, size.width * 0.42f, size.height - 80f, SfRed, axis, tp, tm, "Alt (km) vs g-load")
  drawGravLabel(tm, "${e.preset.label} · Peak ${String.format(Locale.US, "%.1f g", e.peakGLoad)} / ${String.format(Locale.US, "%.1f MW/m²", e.peakHeatFluxMwM2)}", 14f, 14f, tp)
}

private fun DrawScope.drawSpaceDebris(e: SpaceDebrisEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.5f; val cy = size.height * 0.52f
  val maxR = e.targetTrackKm.maxOfOrNull { max(abs(it.first), abs(it.second)) } ?: 7000.0
  val scale = (min(size.width, size.height) * 0.37f) / maxR.toFloat().coerceAtLeast(1f)
  drawClosedPolyline(e.targetTrackKm, cx, cy, scale, SfCyan, 2.2f)
  drawClosedPolyline(e.debrisTrackKm, cx, cy, scale, SfRed.copy(alpha = 0.8f), 2f, SfDash)
  val tx = cx + (e.currentTargetKm.first * scale).toFloat(); val ty = cy - (e.currentTargetKm.second * scale).toFloat()
  val dx = cx + (e.currentDebrisKm.first * scale).toFloat(); val dy = cy - (e.currentDebrisKm.second * scale).toFloat()
  drawCircle(SfCyan, 7f, Offset(tx, ty))
  drawCircle(SfRed, 6f, Offset(dx, dy))
  val riskColor = when { e.riskLabel.startsWith("ACTION") -> SfRed; e.riskLabel.startsWith("WATCH") -> SfAmber; else -> SfGreen }
  drawCircle(riskColor.copy(alpha = 0.3f), 16f, Offset(cx + (maxR * scale).toFloat(), cy))
  drawGravLabel(tm, "Target (cyan) vs Debris (red) · ${e.riskLabel}", 14f, 14f, tp)
}
