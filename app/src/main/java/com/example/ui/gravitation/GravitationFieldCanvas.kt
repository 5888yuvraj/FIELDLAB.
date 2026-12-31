package com.example.ui.gravitation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal val GravDashFx = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f)
internal val GravColCyan = Color(0xFF38BDF8)
internal val GravColAmber = Color(0xFFF59E0B)
internal val GravColGreen = Color(0xFF34D399)
internal val GravColPink = Color(0xFFF472B6)

internal fun DrawScope.gLabel(tm: TextMeasurer, text: String, topLeft: Offset, color: Color, sp: Float = 10f) {
  drawText(
    textMeasurer = tm,
    text = text,
    topLeft = topLeft,
    style = TextStyle(color = color, fontSize = sp.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace),
  )
}

internal fun DrawScope.gArrow(start: Offset, end: Offset, color: Color, strokeWidth: Float = 4f, headSize: Float = 12f) {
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

internal fun DrawScope.drawDualCurvePlot(
  curveA: List<Pair<Double, Double>>,
  curveB: List<Pair<Double, Double>>?,
  markerX: Double?,
  markerY: Double?,
  xLabel: String,
  title: String,
  accent: Color,
  secondary: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
  legend: String? = null,
  verticalLineX: Double? = null,
) {
  if (curveA.size < 2) return
  val allPts = if (curveB != null) curveA + curveB else curveA
  val minX = allPts.minOf { it.first }
  val maxX = allPts.maxOf { it.first }.let { if (it <= minX) minX + 1.0 else it }
  val minY = allPts.minOf { it.second }
  val maxY = allPts.maxOf { it.second }.let { if (it <= minY) minY + 1.0 else it }
  val padL = 48f; val padR = 22f; val padT = 36f; val padB = 38f
  val pw = size.width - padL - padR
  val ph = size.height - padT - padB
  fun px(x: Double) = padL + (((x - minX) / (maxX - minX)) * pw).toFloat()
  fun py(y: Double) = size.height - padB - (((y - minY) / (maxY - minY)) * ph).toFloat()

  drawLine(axis, Offset(padL, size.height - padB), Offset(size.width - padR, size.height - padB), 2f)
  drawLine(axis, Offset(padL, padT), Offset(padL, size.height - padB), 2f)

  if (verticalLineX != null && verticalLineX in minX..maxX) {
    val vx = px(verticalLineX)
    drawLine(GravColAmber.copy(alpha = 0.65f), Offset(vx, padT), Offset(vx, size.height - padB), 1.8f, pathEffect = GravDashFx)
  }
  if (minY < 0.0 && maxY > 0.0) {
    val y0 = py(0.0)
    drawLine(axis.copy(alpha = 0.4f), Offset(padL, y0), Offset(size.width - padR, y0), 1.2f, pathEffect = GravDashFx)
  }

  curveB?.takeIf { it.size >= 2 }?.let { b ->
    val pb = Path().apply { b.forEachIndexed { i, p -> if (i == 0) moveTo(px(p.first), py(p.second)) else lineTo(px(p.first), py(p.second)) } }
    drawPath(pb, secondary, style = Stroke(3f, pathEffect = GravDashFx, cap = StrokeCap.Round))
  }
  val pa = Path().apply { curveA.forEachIndexed { i, p -> if (i == 0) moveTo(px(p.first), py(p.second)) else lineTo(px(p.first), py(p.second)) } }
  drawPath(pa, accent, style = Stroke(4.5f, cap = StrokeCap.Round))

  if (markerX != null && markerY != null && markerX in minX..maxX) {
    val mx = px(markerX); val my = py(markerY.coerceIn(minY, maxY))
    drawLine(GravColGreen.copy(alpha = 0.55f), Offset(mx, size.height - padB), Offset(mx, my), 1.8f, pathEffect = GravDashFx)
    drawCircle(GravColGreen, 7.5f, Offset(mx, my))
  }

  gLabel(tm, title, Offset(padL + 6f, 12f), tp)
  legend?.let { gLabel(tm, it, Offset(padL + 6f, padT - 4f), secondary, 9f) }
  gLabel(tm, String.format(Locale.US, "%.2g", maxY), Offset(6f, padT - 6f), axis, 8.5f)
  gLabel(tm, String.format(Locale.US, "%.2g", minY), Offset(6f, size.height - padB - 10f), axis, 8.5f)
  gLabel(tm, xLabel, Offset(size.width * 0.5f - 40f, size.height - 20f), axis, 9.5f)
}

internal fun DrawScope.drawGravFieldExtension(
  payload: GravitationVisualPayload,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
): Boolean {
  when (payload) {
    is GravitationVisualPayload.FieldStrength -> {
      val e = payload.eval
      drawDualCurvePlot(e.radialCurve, null, e.distanceM, e.magnitudeMPerS2, "radius r (m)", "g(r) = GM / r² (m/s²)", accent, GravColAmber, axis, tp, tm)
    }
    is GravitationVisualPayload.Potential -> {
      val e = payload.eval
      drawDualCurvePlot(e.wellCurve, null, e.distance1M, e.potentialJPerKg, "radius r (m)", "Potential Well Φ(r) = −GM/r", accent, GravColAmber, axis, tp, tm, "Φ(∞) = 0 reference")
    }
    is GravitationVisualPayload.PotentialEnergy -> {
      val e = payload.eval
      drawDualCurvePlot(e.curve, null, e.r2M, e.u2J, "radius r (m)", "U(r) = −Gm₁m₂/r (J)", accent, GravColGreen, axis, tp, tm, "Active marker at r₂")
    }
    is GravitationVisualPayload.FieldLines -> {
      val e = payload.eval
      val extent = 8.0; val pad = 22f
      val sc = min((size.width - 2 * pad) / (2 * extent), (size.height - 2 * pad) / (2 * extent))
      val cx = size.width * 0.5f; val cy = size.height * 0.5f
      fun toPx(x: Double, y: Double) = Offset(cx + (x * sc).toFloat(), cy - (y * sc).toFloat())

      e.streamlines.forEach { sl ->
        if (sl.pointsM.size >= 2) {
          val p = Path().apply {
            sl.pointsM.forEachIndexed { idx, pt ->
              val o = toPx(pt.first, pt.second)
              if (idx == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
            }
          }
          drawPath(p, accent.copy(alpha = 0.72f), style = Stroke(2.2f, cap = StrokeCap.Round))
          // Draw inward-pointing arrow toward sink near 1/3 along outward-traced streamline
          val ai = (sl.pointsM.size * 0.30).toInt().coerceIn(1, sl.pointsM.lastIndex)
          val pFrom = toPx(sl.pointsM[ai].first, sl.pointsM[ai].second)
          val pTo = toPx(sl.pointsM[ai - 1].first, sl.pointsM[ai - 1].second)
          gArrow(pFrom, pTo, accent, strokeWidth = 2f, headSize = 7f)
        }
      }
      val c1 = toPx(e.source1PosM.x, e.source1PosM.y)
      drawCircle(GravColAmber, 12f, c1); gLabel(tm, "M₁", Offset(c1.x - 8f, c1.y - 24f), GravColAmber)
      e.source2PosM?.let {
        val c2 = toPx(it.x, it.y)
        drawCircle(GravColCyan, 10f, c2); gLabel(tm, "M₂", Offset(c2.x - 8f, c2.y - 22f), GravColCyan)
      }
      e.saddlePointM?.let {
        val sp = toPx(it.first, it.second)
        drawCircle(GravColPink, 5.5f, sp); gLabel(tm, "null", Offset(sp.x - 10f, sp.y + 8f), GravColPink, 8.5f)
      }
      gLabel(tm, "RK2 Streamlines (arrows → inward)", Offset(14f, 12f), tp, 9.5f)
    }
    is GravitationVisualPayload.Superposition -> {
      val e = payload.eval
      val extent = 7.0; val pad = 26f
      val sc = min((size.width - 2 * pad) / (2 * extent), (size.height - 2 * pad) / (2 * extent))
      val cx = size.width * 0.5f; val cy = size.height * 0.5f
      fun toPx(x: Double, y: Double) = Offset(cx + (x * sc).toFloat(), cy - (y * sc).toFloat())
      val probe = toPx(e.probePosM.x, e.probePosM.y)
      val maxG = max(1e-30, e.sources.maxOf { it.contribution.magnitude() }.coerceAtLeast(e.netMagnitudeMPerS2))
      val vecColors = listOf(GravColAmber, GravColCyan, GravColPink)
      e.sources.forEachIndexed { idx, src ->
        val sp = toPx(src.positionM.x, src.positionM.y)
        val col = vecColors[idx % vecColors.size]
        drawLine(col.copy(alpha = 0.25f), sp, probe, 1.5f, pathEffect = GravDashFx)
        drawCircle(col, 11f, sp); gLabel(tm, src.label, Offset(sp.x - 7f, sp.y - 22f), col)
        val len = ((src.contribution.magnitude() / maxG) * 64.0).toFloat().coerceAtLeast(18f)
        val m = src.contribution.magnitude()
        if (m > 0.0) gArrow(probe, Offset(probe.x + (src.contribution.x / m).toFloat() * len, probe.y - (src.contribution.y / m).toFloat() * len), col, 3f, 9f)
      }
      if (e.netMagnitudeMPerS2 > 0.0) {
        val len = ((e.netMagnitudeMPerS2 / maxG) * 68.0).toFloat().coerceAtLeast(22f)
        gArrow(probe, Offset(probe.x + (e.netField.x / e.netMagnitudeMPerS2).toFloat() * len, probe.y - (e.netField.y / e.netMagnitudeMPerS2).toFloat() * len), GravColGreen, 4.8f, 12f)
      }
      drawCircle(tp, 6f, probe); gLabel(tm, "g_net", Offset(probe.x + 8f, probe.y - 16f), GravColGreen)
      gLabel(tm, "Vector sum g_net (green) vs components", Offset(14f, 12f), tp, 9.5f)
    }
    is GravitationVisualPayload.GravityAccel -> {
      val e = payload.eval
      drawDualCurvePlot(e.distanceCurve, e.speedCurve, e.fallDurationS, e.dropDistanceM, "time t (s)", "Free-fall y(t) & v(t) on ${e.body.label}", accent, GravColCyan, axis, tp, tm, "solid y(m) · dashed v(m/s)")
    }
    is GravitationVisualPayload.Altitude -> {
      val e = payload.eval
      drawDualCurvePlot(e.exactCurve, e.linearCurve, e.altitudeKm, e.exactGMPerS2, "altitude h (km)", "g(h) Exact vs Linear Approx", accent, GravColAmber, axis, tp, tm, "solid exact · dashed g₀(1−2h/R)")
    }
    is GravitationVisualPayload.Depth -> {
      val e = payload.eval
      drawDualCurvePlot(e.uniformCurve, e.twoLayerCurve, e.depthKm, e.uniformSphereGMPerS2, "depth d (km)", "g(d) Uniform vs 2-Layer Core/Mantle", accent, GravColAmber, axis, tp, tm, "solid uniform · dashed 2-layer", verticalLineX = e.earthRadiusKm - e.coreRadiusKm)
    }
    is GravitationVisualPayload.Latitude -> {
      val e = payload.eval
      drawDualCurvePlot(e.sphericalCurve, e.ellipsoidCurve, abs(e.latitudeDeg), e.sphericalRotatingGMPerS2, "latitude |φ| (deg)", "g(φ) Rotating Sphere vs WGS84/IGF", accent, GravColCyan, axis, tp, tm, "solid sphere · dashed oblate IGF")
    }
    is GravitationVisualPayload.Shielding -> {
      val e = payload.eval
      val cy = size.height * 0.54f
      val sx = size.width * 0.16f; val bx = size.width * 0.44f; val px = size.width * 0.78f
      drawLine(axis.copy(alpha = 0.45f), Offset(sx, cy), Offset(px, cy), 1.6f, pathEffect = GravDashFx)
      drawCircle(GravColAmber, 18f, Offset(sx, cy)); gLabel(tm, "Source M", Offset(sx - 24f, cy - 34f), GravColAmber)
      if (e.barrierEnabled) {
        drawRect(GravColPink.copy(alpha = 0.75f), Offset(bx - 12f, cy - 42f), androidx.compose.ui.geometry.Size(24f, 84f))
        gLabel(tm, "Mass Barrier", Offset(bx - 34f, cy - 60f), GravColPink, 9f)
      }
      drawCircle(tp, 8f, Offset(px, cy)); gLabel(tm, "Probe", Offset(px - 16f, cy - 26f), tp)
      val maxMag = max(1e-30, e.gWithBarrier.magnitude())
      val lNo = ((e.gWithoutBarrier.magnitude() / maxMag) * 86.0).toFloat()
      val lWith = 86f
      gArrow(Offset(px, cy - 18f), Offset(px - lNo, cy - 18f), GravColCyan, 3.5f, 9f)
      gLabel(tm, "without barrier", Offset(px - lNo - 8f, cy - 36f), GravColCyan, 8.5f)
      gArrow(Offset(px, cy + 20f), Offset(px - lWith, cy + 20f), GravColGreen, 4.5f, 11f)
      gLabel(tm, "with barrier (STRONGER!)", Offset(px - lWith - 16f, cy + 28f), GravColGreen, 8.5f)
      gLabel(tm, "NO gravitational shielding: +mass adds pull", Offset(14f, 12f), GravColPink, 9.5f)
    }
    is GravitationVisualPayload.SpherePotential -> {
      val e = payload.eval
      val xr = e.queryRadiusM / e.radiusM
      val norm = abs(e.surfacePotentialJPerKg)
      drawDualCurvePlot(e.solidCurve, e.shellCurve, xr, e.solidPotentialJPerKg / norm, "normalized radius r / R", "Φ(r) / |Φ(R)| Solid vs Hollow Shell", accent, GravColAmber, axis, tp, tm, "solid sphere · dashed thin shell", verticalLineX = 1.0)
    }
    is GravitationVisualPayload.SphereField -> {
      val e = payload.eval
      val xr = e.queryRadiusM / e.radiusM
      drawDualCurvePlot(e.solidCurve, e.shellCurve, xr, e.solidFieldMPerS2 / e.surfaceFieldMPerS2, "normalized radius r / R", "g(r) / g(R) Solid vs Hollow Shell", accent, GravColAmber, axis, tp, tm, "solid sphere · dashed thin shell", verticalLineX = 1.0)
    }
    else -> return false
  }
  return true
}
