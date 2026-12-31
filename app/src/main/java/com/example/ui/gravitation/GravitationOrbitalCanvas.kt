package com.example.ui.gravitation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import java.util.Locale
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal fun DrawScope.drawGravOrbitalExtension(
  payload: GravitationVisualPayload,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
): Boolean {
  when (payload) {
    is GravitationVisualPayload.KeplerFirst -> {
      val e = payload.eval
      val pts = e.orbitPointsM
      val pad = 34f
      val minX = pts.minOf { it.first }; val maxX = pts.maxOf { it.first }
      val maxY = max(1.0, pts.maxOf { kotlin.math.abs(it.second) })
      val sc = min((size.width - 2 * pad) / max(1.0, maxX - minX), (size.height - 2 * pad) / (2 * maxY))
      val cx = size.width * 0.5f - (((minX + maxX) * 0.5) * sc).toFloat()
      val cy = size.height * 0.52f
      fun toPx(x: Double, y: Double) = Offset(cx + (x * sc).toFloat(), cy - (y * sc).toFloat())

      val path = Path().apply { pts.forEachIndexed { i, p -> val o = toPx(p.first, p.second); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(path, accent, style = Stroke(3.5f, cap = StrokeCap.Round))

      val f1 = toPx(0.0, 0.0)
      val f2 = toPx(-2.0 * e.focalOffsetM, 0.0)
      val pr = toPx(e.probePointM.first, e.probePointM.second)
      drawLine(GravColAmber.copy(alpha = 0.65f), f1, pr, 2f, pathEffect = GravDashFx)
      drawLine(GravColCyan.copy(alpha = 0.65f), f2, pr, 2f, pathEffect = GravDashFx)
      drawCircle(GravColAmber, 11f, f1); gLabel(tm, "F₁ (Sun)", Offset(f1.x - 16f, f1.y + 12f), GravColAmber, 8.5f)
      drawCircle(GravColCyan, 5.5f, f2); gLabel(tm, "F₂", Offset(f2.x - 6f, f2.y + 10f), GravColCyan, 8.5f)
      drawCircle(GravColGreen, 7.5f, pr); gLabel(tm, "P", Offset(pr.x + 8f, pr.y - 14f), GravColGreen, 9f)
      gLabel(tm, "r₁ + r₂ = 2a  (e=${String.format(Locale.US, "%.2f", e.eccentricity)})", Offset(14f, 12f), tp, 9.5f)
    }

    is GravitationVisualPayload.KeplerSecond -> {
      val e = payload.eval
      val pts = e.orbitPointsM
      val pad = 32f
      val minX = pts.minOf { it.first }; val maxX = pts.maxOf { it.first }
      val maxY = max(1.0, pts.maxOf { kotlin.math.abs(it.second) })
      val sc = min((size.width - 2 * pad) / max(1.0, maxX - minX), (size.height - 2 * pad) / (2 * maxY))
      val cx = size.width * 0.5f - (((minX + maxX) * 0.5) * sc).toFloat()
      val cy = size.height * 0.52f
      fun toPx(x: Double, y: Double) = Offset(cx + (x * sc).toFloat(), cy - (y * sc).toFloat())

      fun drawWedge(w: List<Pair<Double, Double>>, col: Color) {
        if (w.size < 3) return
        val wp = Path().apply {
          w.forEachIndexed { i, pt -> val o = toPx(pt.first, pt.second); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
          close()
        }
        drawPath(wp, col.copy(alpha = 0.34f))
        drawPath(wp, col, style = Stroke(2f))
      }
      drawWedge(e.periapsisWedge.polygonPointsM, GravColGreen)
      drawWedge(e.apoapsisWedge.polygonPointsM, GravColCyan)

      val op = Path().apply { pts.forEachIndexed { i, p -> val o = toPx(p.first, p.second); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(op, accent, style = Stroke(2.8f))
      val f1 = toPx(0.0, 0.0)
      drawCircle(GravColAmber, 10f, f1)
      gLabel(tm, "Equal Δt → Equal swept area (peri green · apo cyan)", Offset(14f, 12f), tp, 9.2f)
    }

    is GravitationVisualPayload.KeplerThird -> {
      val e = payload.eval
      val logPts = e.logCurve
      val minX = logPts.minOf { it.first }; val maxX = logPts.maxOf { it.first }
      val minY = logPts.minOf { it.second }; val maxY = logPts.maxOf { it.second }
      val padL = 46f; val padR = 20f; val padT = 34f; val padB = 36f
      fun px(x: Double) = padL + (((x - minX) / (maxX - minX)) * (size.width - padL - padR)).toFloat()
      fun py(y: Double) = size.height - padB - (((y - minY) / (maxY - minY)) * (size.height - padT - padB)).toFloat()

      drawLine(axis, Offset(padL, size.height - padB), Offset(size.width - padR, size.height - padB), 2f)
      drawLine(axis, Offset(padL, padT), Offset(padL, size.height - padB), 2f)
      val lp = Path().apply { logPts.forEachIndexed { i, pt -> if (i == 0) moveTo(px(pt.first), py(pt.second)) else lineTo(px(pt.first), py(pt.second)) } }
      drawPath(lp, accent, style = Stroke(3.2f))
      e.planets.forEach { pl ->
        val ox = px(log10(pl.semiMajorAxisAu)); val oy = py(log10(pl.periodYears))
        drawCircle(GravColCyan, 4.5f, Offset(ox, oy))
        if (pl.name in listOf("Mercury", "Earth", "Jupiter", "Neptune")) {
          gLabel(tm, pl.name, Offset(ox + 5f, oy - 12f), axis, 8f)
        }
      }
      val cx = px(log10(e.customSemiMajorAxisAu).coerceIn(minX, maxX))
      val cy = py(log10(e.customPeriodYears).coerceIn(minY, maxY))
      drawCircle(GravColGreen, 7.5f, Offset(cx, cy))
      gLabel(tm, "log₁₀ T (yr) vs log₁₀ a (AU)  slope = 3/2", Offset(padL + 4f, 12f), tp, 9.2f)
    }

    is GravitationVisualPayload.CircularOrbit -> {
      val e = payload.eval
      val cx = size.width * 0.5f; val cy = size.height * 0.52f
      val rPx = min(size.width, size.height) * 0.34f
      val bodyPx = (rPx * (e.body.radiusM / e.radiusM)).toFloat().coerceIn(14f, rPx * 0.85f)
      drawCircle(GravColAmber.copy(alpha = 0.8f), bodyPx, Offset(cx, cy))
      drawCircle(accent, rPx, Offset(cx, cy), style = Stroke(3f))
      val sx = cx + cos(e.probeAngleRad).toFloat() * rPx
      val sy = cy - sin(e.probeAngleRad).toFloat() * rPx
      // Tangential velocity vector
      val tx = -sin(e.probeAngleRad).toFloat() * 44f
      val ty = -cos(e.probeAngleRad).toFloat() * 44f
      gArrow(Offset(sx, sy), Offset(sx + tx, sy + ty), GravColGreen, 3.5f, 10f)
      // Centripetal acceleration arrow toward center
      val ax = -cos(e.probeAngleRad).toFloat() * 28f
      val ay = sin(e.probeAngleRad).toFloat() * 28f
      gArrow(Offset(sx, sy), Offset(sx + ax, sy + ay), GravColCyan, 3f, 8f)
      drawCircle(tp, 6.5f, Offset(sx, sy))
      gLabel(tm, "${e.body.label} Circular Orbit · v_c (green) · g (cyan)", Offset(14f, 12f), tp, 9.2f)
    }

    is GravitationVisualPayload.EllipticalOrbit -> {
      val e = payload.eval
      val pts = e.orbitPointsM
      val pad = 32f
      val minX = pts.minOf { it.first }; val maxX = pts.maxOf { it.first }
      val maxY = max(1.0, pts.maxOf { kotlin.math.abs(it.second) })
      val sc = min((size.width - 2 * pad) / max(1.0, maxX - minX), (size.height - 2 * pad) / (2 * maxY))
      val cx = size.width * 0.5f - (((minX + maxX) * 0.5) * sc).toFloat()
      val cy = size.height * 0.52f
      fun toPx(x: Double, y: Double) = Offset(cx + (x * sc).toFloat(), cy - (y * sc).toFloat())

      val op = Path().apply { pts.forEachIndexed { i, p -> val o = toPx(p.first, p.second); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(op, accent, style = Stroke(3.2f))
      val f1 = toPx(0.0, 0.0)
      drawCircle(GravColAmber, 12f, f1)
      val pr = toPx(e.probePointM.first, e.probePointM.second)
      drawLine(axis.copy(alpha = 0.55f), f1, pr, 1.8f, pathEffect = GravDashFx)
      gArrow(pr, Offset(pr.x + e.probeVelocityUnit.first.toFloat() * 44f, pr.y - e.probeVelocityUnit.second.toFloat() * 44f), GravColGreen, 3.8f, 10f)
      drawCircle(tp, 6.5f, pr)
      gLabel(tm, "r_p", Offset(toPx(e.periapsisM, 0.0).x + 6f, cy - 8f), GravColCyan, 8.5f)
      gLabel(tm, "r_a", Offset(toPx(-e.apoapsisM, 0.0).x - 20f, cy - 8f), GravColPink, 8.5f)
      gLabel(tm, "Elliptical Orbit e=${String.format(Locale.US, "%.2f", e.elements.eccentricity)} · vis-viva v (green)", Offset(14f, 12f), tp, 9.2f)
    }

    is GravitationVisualPayload.OrbitalVelocity -> {
      val e = payload.eval
      drawDualCurvePlot(e.escapeCurve, e.circularCurve, e.altitudeM / 1000.0, e.launchSpeedMPerS / 1000.0, "altitude h (km)", "v_esc (solid) & v_circ (dashed) [km/s]", GravColPink, accent, axis, tp, tm, "green dot = active launch speed")
    }

    is GravitationVisualPayload.OrbitalPeriod -> {
      val e = payload.eval
      drawDualCurvePlot(e.curve, null, e.altitudeM / 1000.0, e.periodS / 3600.0, "altitude h (km)", "Orbital Period T(h) [hours] on ${e.body.label}", accent, GravColAmber, axis, tp, tm, "T = 2π √(a³/μ)")
    }

    is GravitationVisualPayload.Geostationary -> {
      val e = payload.eval
      // Left: Ground-track longitude vs latitude box; Right: Equatorial / GEO ratio circle
      val padL = 36f; val midX = size.width * 0.56f; val padT = 36f; val padB = 34f
      val boxW = midX - padL - 10f; val boxH = size.height - padT - padB
      drawRect(axis.copy(alpha = 0.25f), Offset(padL, padT), androidx.compose.ui.geometry.Size(boxW, boxH), style = Stroke(1.4f))
      // Equator line
      drawLine(axis.copy(alpha = 0.5f), Offset(padL, padT + boxH * 0.5f), Offset(padL + boxW, padT + boxH * 0.5f), 1.2f, pathEffect = GravDashFx)
      fun gx(lonDeg: Double) = padL + (((lonDeg + 180.0) / 360.0) * boxW).toFloat()
      fun gy(latDeg: Double) = padT + (((90.0 - latDeg) / 180.0) * boxH).toFloat()
      // Draw track segments (break wrap-around jumps > 120 deg)
      var prev: Offset? = null
      e.groundTrackDeg.forEach { (lon, lat) ->
        val cur = Offset(gx(lon), gy(lat))
        val p = prev
        if (p != null && kotlin.math.abs(cur.x - p.x) < boxW * 0.35f) {
          drawLine(if (e.isTrueGeostationary) GravColGreen else GravColAmber, p, cur, strokeWidth = 2.8f)
        }
        prev = cur
      }
      if (e.isTrueGeostationary) {
        drawCircle(GravColGreen, 7f, Offset(gx(0.0), gy(0.0)))
      }
      gLabel(tm, "Sub-satellite track (lat vs lon)", Offset(padL, 12f), tp, 9f)
      gLabel(tm, "EQ", Offset(padL - 22f, padT + boxH * 0.5f - 6f), axis, 8.5f)

      // Right: Earth + GEO scale ring
      val rx = midX + (size.width - midX) * 0.5f
      val ry = size.height * 0.52f
      val geoPx = min(size.width - midX, size.height) * 0.34f
      val earthPx = max(10f, geoPx * (e.earthRadiusM / e.geoRadiusM).toFloat())
      drawCircle(GravColCyan.copy(alpha = 0.8f), earthPx, Offset(rx, ry))
      drawCircle(accent.copy(alpha = 0.55f), geoPx, Offset(rx, ry), style = Stroke(2f, pathEffect = GravDashFx))
      val activePx = (geoPx * (e.activeRadiusM / e.geoRadiusM)).toFloat().coerceIn(earthPx + 6f, geoPx * 1.25f)
      drawCircle(if (e.isTrueGeostationary) GravColGreen else GravColAmber, activePx, Offset(rx, ry), style = Stroke(2.8f))
      drawCircle(tp, 5f, Offset(rx + activePx, ry))
      gLabel(tm, "GEO scale", Offset(rx - 26f, ry + geoPx + 6f), axis, 8.5f)
    }

    else -> return false
  }
  return true
}
