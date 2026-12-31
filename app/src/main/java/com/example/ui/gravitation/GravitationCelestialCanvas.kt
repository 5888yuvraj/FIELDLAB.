package com.example.ui.gravitation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal fun DrawScope.drawGravCelestialExtension(
  payload: GravitationVisualPayload,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
): Boolean {
  when (payload) {
    is GravitationVisualPayload.PolarSatellite -> {
      val e = payload.eval
      val padL = 36f; val padR = 16f; val padT = 30f; val padB = 30f
      val bw = size.width - padL - padR; val bh = size.height - padT - padB
      drawRect(axis.copy(alpha = 0.25f), Offset(padL, padT), Size(bw, bh), style = Stroke(1.3f))
      drawLine(axis.copy(alpha = 0.45f), Offset(padL, padT + bh * 0.5f), Offset(padL + bw, padT + bh * 0.5f), 1.2f, pathEffect = GravDashFx)
      fun gx(lon: Double) = padL + (((lon + 180.0) / 360.0) * bw).toFloat()
      fun gy(lat: Double) = padT + (((90.0 - lat) / 180.0) * bh).toFloat()
      val endIdx = max(1, (e.groundTrackDeg.lastIndex * payload.phase).toInt()).coerceAtMost(e.groundTrackDeg.lastIndex)
      var prev: Offset? = null
      for (i in 0..endIdx) {
        val (lon, lat) = e.groundTrackDeg[i]
        val cur = Offset(gx(lon), gy(lat))
        val p = prev
        if (p != null && abs(cur.x - p.x) < bw * 0.45f) {
          drawLine(if (e.isNearSunSync) GravColGreen else accent, p, cur, strokeWidth = 2.6f)
        }
        prev = cur
      }
      prev?.let { drawCircle(GravColAmber, 6.5f, it) }
      gLabel(tm, "Polar ground track (${e.orbitCount} orbits, i=${String.format(Locale.US, "%.1f", e.inclinationDeg)}°)", Offset(padL, 10f), tp, 9f)
      gLabel(tm, "EQ", Offset(padL - 22f, padT + bh * 0.5f - 6f), axis, 8.5f)
      gLabel(tm, "90°N", Offset(4f, padT - 2f), axis, 8f)
      gLabel(tm, "90°S", Offset(4f, padT + bh - 10f), axis, 8f)
    }

    is GravitationVisualPayload.OrbitRegime -> {
      val e = payload.eval
      val cx = size.width * 0.36f; val cy = size.height * 0.52f
      val maxPx = min(size.width * 0.28f, size.height * 0.37f)
      val bodyPx = max(16f, maxPx * (e.body.radiusM / e.radiusM).toFloat())
      drawCircle(GravColCyan.copy(alpha = 0.22f), bodyPx, Offset(cx, cy))
      drawCircle(GravColCyan, bodyPx, Offset(cx, cy), style = Stroke(2f))
      drawCircle(accent, maxPx, Offset(cx, cy), style = Stroke(3.2f))
      val sat = Offset(cx + maxPx * 0.707f, cy - maxPx * 0.707f)
      drawCircle(GravColGreen, 7f, sat)
      gArrow(sat, Offset(sat.x - 24f, sat.y - 24f), GravColAmber, 3f, 9f)
      gLabel(tm, "${e.body.label} ${e.label}", Offset(14f, 10f), tp, 9.5f)

      // Right-hand altitude bar comparison
      val rx = size.width * 0.66f; val barW = size.width * 0.26f
      val maxRef = max(e.altitudeKm, e.references.maxOfOrNull { it.second } ?: 1.0)
      gLabel(tm, "Reference Altitudes", Offset(rx, 24f), tp, 8.8f)
      e.references.forEachIndexed { idx, (name, altKm) ->
        val y = 52f + idx * 44f
        drawRect(axis.copy(alpha = 0.16f), Offset(rx, y + 14f), Size(barW, 12f))
        val frac = (altKm / max(1.0, maxRef)).coerceIn(0.03, 1.0).toFloat()
        drawRect(accent.copy(alpha = 0.78f), Offset(rx, y + 14f), Size(barW * frac, 12f))
        gLabel(tm, "$name (${String.format(Locale.US, "%.0f", altKm)} km)", Offset(rx, y), axis, 8.2f)
      }
      val actFrac = (e.altitudeKm / max(1.0, maxRef)).coerceIn(0.03, 1.0).toFloat()
      val yAct = 52f + e.references.size * 44f
      drawRect(GravColGreen, Offset(rx, yAct + 14f), Size(barW * actFrac, 12f))
      gLabel(tm, "Active (${String.format(Locale.US, "%.0f", e.altitudeKm)} km)", Offset(rx, yAct), GravColGreen, 8.4f)
    }

    is GravitationVisualPayload.Geosynchronous -> {
      val e = payload.eval
      val padL = 36f; val midX = size.width * 0.58f; val padT = 34f; val padB = 30f
      val bw = midX - padL - 10f; val bh = size.height - padT - padB
      drawRect(axis.copy(alpha = 0.25f), Offset(padL, padT), Size(bw, bh), style = Stroke(1.4f))
      drawLine(axis.copy(alpha = 0.45f), Offset(padL, padT + bh * 0.5f), Offset(padL + bw, padT + bh * 0.5f), 1.2f, pathEffect = GravDashFx)
      fun gx(lon: Double) = padL + (((lon + 180.0) / 360.0) * bw).toFloat()
      fun gy(lat: Double) = padT + (((90.0 - lat) / 180.0) * bh).toFloat()
      val endIdx = max(1, (e.groundTrackDeg.lastIndex * payload.phase).toInt()).coerceAtMost(e.groundTrackDeg.lastIndex)
      var prev: Offset? = null
      for (i in 0..endIdx) {
        val (lon, lat) = e.groundTrackDeg[i]
        val cur = Offset(gx(lon), gy(lat))
        val p = prev
        if (p != null && abs(cur.x - p.x) < bw * 0.35f) {
          drawLine(if (e.isTrueGeostationary) GravColGreen else GravColAmber, p, cur, strokeWidth = 2.8f)
        }
        prev = cur
      }
      prev?.let { drawCircle(if (e.isTrueGeostationary) GravColGreen else accent, 6.5f, it) }
      gLabel(tm, "Sub-satellite track (1 sidereal day)", Offset(padL, 10f), tp, 8.8f)

      val rx = midX + (size.width - midX) * 0.5f; val ry = size.height * 0.52f
      val rMax = min(size.width - midX, size.height) * 0.34f
      val rMaxM = max(e.geoRadiusM * 1.1, e.orbitPointsM.maxOfOrNull { kotlin.math.hypot(it.first, it.second) } ?: e.geoRadiusM)
      val sc = rMax / rMaxM
      val path = Path().apply { e.orbitPointsM.forEachIndexed { i, p -> val o = Offset(rx + (p.first * sc).toFloat(), ry - (p.second * sc).toFloat()); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(path, accent, style = Stroke(2.4f))
      drawCircle(axis.copy(alpha = 0.4f), (e.geoRadiusM * sc).toFloat(), Offset(rx, ry), style = Stroke(1.3f, pathEffect = GravDashFx))
      drawCircle(GravColCyan, max(8f, (e.earthRadiusM * sc).toFloat()), Offset(rx, ry))
      gLabel(tm, "GEO ref", Offset(midX + 10f, size.height - 20f), axis, 8f)
    }

    is GravitationVisualPayload.EscapeVelocity -> {
      val e = payload.eval
      val ratio = e.radiusM / e.body.radiusM
      drawDualCurvePlot(
        curveA = e.escapeCurve,
        curveB = e.circularCurve,
        markerX = ratio,
        markerY = e.launchSpeedMPerS / 1000.0,
        xLabel = "Radius r / R (primary)",
        title = "v_esc (solid) vs v_circ (dashed)  [km/s]",
        accent = accent,
        secondary = GravColCyan,
        axis = axis,
        tp = tp,
        tm = tm,
      )
    }

    is GravitationVisualPayload.EscapeEnergy -> {
      val e = payload.eval
      val kPts = e.energyCurves.map { it.first to it.second }
      val uPts = e.energyCurves.map { it.first to it.third }
      drawDualCurvePlot(
        curveA = uPts,
        curveB = kPts,
        markerX = e.radiusM / e.body.radiusM,
        markerY = e.specificTotalEnergyJPerKg / 1e6,
        xLabel = "Radius r / R",
        title = "Specific U(r) (solid) vs K (dashed) & ε dot [MJ/kg]",
        accent = GravColAmber,
        secondary = GravColGreen,
        axis = axis,
        tp = tp,
        tm = tm,
      )
    }

    is GravitationVisualPayload.OrbitalEnergy -> {
      val e = payload.eval
      val cx = size.width * 0.45f; val cy = size.height * 0.52f
      val maxM = max(e.periapsisM * 1.5, e.trajectoryPointsM.maxOfOrNull { max(abs(it.first), abs(it.second)) } ?: e.periapsisM)
      val sc = min(size.width * 0.36f, size.height * 0.38f) / maxM
      val path = Path().apply {
        e.trajectoryPointsM.forEachIndexed { i, p ->
          val o = Offset(cx + (p.first * sc).toFloat(), cy - (p.second * sc).toFloat())
          if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
        }
      }
      drawPath(path, when { e.eccentricity < 0.999 -> GravColGreen; e.eccentricity <= 1.001 -> GravColAmber; else -> GravColPink }, style = Stroke(3.2f))
      drawCircle(GravColCyan, max(7f, (e.body.radiusM * sc).toFloat()), Offset(cx, cy))
      drawCircle(accent, 6f, Offset(cx + (e.periapsisM * sc).toFloat(), cy))
      gLabel(tm, "${e.orbitType.name}  (e=${String.format(Locale.US, "%.2f", e.eccentricity)}, ε=${String.format(Locale.US, "%+.1f", e.specificEnergyJPerKg / 1e6)} MJ/kg)", Offset(14f, 10f), tp, 9f)
    }

    is GravitationVisualPayload.TransferOrbit -> {
      val e = payload.eval
      val maxR = max(e.r1M, max(e.r2M, e.rIntermediateM))
      val cx = size.width * 0.48f; val cy = size.height * 0.52f
      val sc = min(size.width * 0.42f, size.height * 0.40f) / maxR
      fun toPx(p: Pair<Double, Double>) = Offset(cx + (p.first * sc).toFloat(), cy - (p.second * sc).toFloat())
      drawCircle(GravColCyan.copy(alpha = 0.6f), (e.r1M * sc).toFloat(), Offset(cx, cy), style = Stroke(1.8f, pathEffect = GravDashFx))
      drawCircle(GravColGreen.copy(alpha = 0.6f), (e.r2M * sc).toFloat(), Offset(cx, cy), style = Stroke(1.8f, pathEffect = GravDashFx))
      val bi1 = Path().apply { e.biLeg1PointsM.forEachIndexed { i, p -> val o = toPx(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      val bi2 = Path().apply { e.biLeg2PointsM.forEachIndexed { i, p -> val o = toPx(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(bi1, GravColAmber.copy(alpha = 0.72f), style = Stroke(2.2f, pathEffect = GravDashFx))
      drawPath(bi2, GravColAmber.copy(alpha = 0.72f), style = Stroke(2.2f, pathEffect = GravDashFx))
      val hPath = Path().apply { e.hohmannPointsM.forEachIndexed { i, p -> val o = toPx(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(hPath, accent, style = Stroke(3.4f))
      val idx = (e.hohmannPointsM.lastIndex * payload.phase).toInt().coerceIn(0, e.hohmannPointsM.lastIndex)
      drawCircle(tp, 6.5f, toPx(e.hohmannPointsM[idx]))
      drawCircle(GravColCyan, max(6f, (e.body.radiusM * sc).toFloat()), Offset(cx, cy))
      gLabel(tm, "Hohmann (solid) vs Bi-elliptic (amber dashed)", Offset(12f, 10f), tp, 9f)
    }

    is GravitationVisualPayload.HohmannTransfer -> {
      val e = payload.eval
      val maxR = max(e.r1M, e.r2M)
      val cx = size.width * 0.50f; val cy = size.height * 0.53f
      val sc = min(size.width * 0.40f, size.height * 0.39f) / maxR
      fun toPx(p: Pair<Double, Double>) = Offset(cx + (p.first * sc).toFloat(), cy - (p.second * sc).toFloat())
      drawCircle(GravColCyan.copy(alpha = 0.75f), (e.r1M * sc).toFloat(), Offset(cx, cy), style = Stroke(2f))
      drawCircle(GravColGreen.copy(alpha = 0.75f), (e.r2M * sc).toFloat(), Offset(cx, cy), style = Stroke(2f))
      val arc = Path().apply { e.transferArcPointsM.forEachIndexed { i, p -> val o = toPx(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(arc, accent, style = Stroke(3.6f, cap = StrokeCap.Round))
      val b1 = toPx(e.transferArcPointsM.first()); val b2 = toPx(e.transferArcPointsM.last())
      drawCircle(GravColAmber, 7f, b1); gLabel(tm, "Δv₁", Offset(b1.x + 8f, b1.y - 12f), GravColAmber, 8.8f)
      drawCircle(GravColPink, 7f, b2); gLabel(tm, "Δv₂", Offset(b2.x - 24f, b2.y - 12f), GravColPink, 8.8f)
      val idx = (e.transferArcPointsM.lastIndex * payload.phase).toInt().coerceIn(0, e.transferArcPointsM.lastIndex)
      drawCircle(tp, 6.5f, toPx(e.transferArcPointsM[idx]))
      drawCircle(GravColCyan, max(6f, (e.body.radiusM * sc).toFloat()), Offset(cx, cy))
      gLabel(tm, "Hohmann ${if (e.isRaising) "raising" else "lowering"}  (Δv=${String.format(Locale.US, "%.2f", e.totalDeltaVMPerS / 1000.0)} km/s)", Offset(12f, 10f), tp, 9f)
    }

    is GravitationVisualPayload.Inclination -> {
      val e = payload.eval
      val cx = size.width * 0.34f; val cy = size.height * 0.54f
      val sc = min(size.width * 0.25f, size.height * 0.32f) / e.radiusM
      fun proj(x: Double, y: Double, z: Double): Offset =
        Offset(cx + ((x - 0.32 * y) * sc).toFloat(), cy - ((z + 0.30 * y) * sc).toFloat())
      // Equatorial reference ellipse
      val eq = Path().apply {
        for (i in 0..64) {
          val u = 2.0 * PI * i / 64.0
          val o = proj(e.radiusM * cos(u), e.radiusM * sin(u), 0.0)
          if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
        }
      }
      drawPath(eq, axis.copy(alpha = 0.5f), style = Stroke(1.8f, pathEffect = GravDashFx))
      val incPath = Path().apply {
        e.orbitPoints3D.forEachIndexed { i, v ->
          val o = proj(v.x, v.y, v.z)
          if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
        }
      }
      drawPath(incPath, accent, style = Stroke(3.2f))
      val incR = e.inclinationDeg * PI / 180.0
      gArrow(Offset(cx, cy), proj(0.0, -e.radiusM * 0.9 * sin(incR), e.radiusM * 0.9 * cos(incR)), GravColGreen, 3.2f, 9f)
      drawCircle(GravColCyan, 10f, Offset(cx, cy))
      gLabel(tm, "i = ${String.format(Locale.US, "%.1f", e.inclinationDeg)}°  (h tilted)", Offset(12f, 10f), tp, 9f)

      // Right mini-plot: Δv vs Δi
      val px0 = size.width * 0.62f; val pw = size.width * 0.34f; val py0 = 36f; val ph = size.height - 68f
      drawRect(axis.copy(alpha = 0.25f), Offset(px0, py0), Size(pw, ph), style = Stroke(1.2f))
      val maxDv = max(1e-3, e.deltaVCurve.maxOf { it.second })
      val cPath = Path().apply {
        e.deltaVCurve.forEachIndexed { i, (di, dv) ->
          val o = Offset(px0 + (di / 90.0 * pw).toFloat(), py0 + ph - (dv / maxDv * ph).toFloat())
          if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
        }
      }
      drawPath(cPath, GravColAmber, style = Stroke(2.6f))
      val mPt = Offset(px0 + (e.deltaInclinationDeg / 90.0 * pw).toFloat(), py0 + ph - ((e.planeChangeDeltaVMPerS / 1000.0) / maxDv * ph).toFloat())
      drawCircle(GravColGreen, 6f, mPt)
      gLabel(tm, "Plane Δv vs Δi", Offset(px0, 14f), tp, 8.6f)
    }

    is GravitationVisualPayload.Eccentricity -> {
      val e = payload.eval
      val maxR = e.periapsisM * 4.5
      val cx = size.width * 0.44f; val cy = size.height * 0.52f
      val sc = min(size.width * 0.34f, size.height * 0.38f) / maxR
      fun toPx(p: Pair<Double, Double>) = Offset(cx + (p.first * sc).toFloat(), cy - (p.second * sc).toFloat())
      e.ghostConics.forEach { (_, pts) ->
        if (pts.size > 2) {
          val gp = Path().apply { pts.forEachIndexed { i, p -> val o = toPx(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
          drawPath(gp, axis.copy(alpha = 0.30f), style = Stroke(1.3f, pathEffect = GravDashFx))
        }
      }
      if (e.activePointsM.size > 2) {
        val ap = Path().apply { e.activePointsM.forEachIndexed { i, p -> val o = toPx(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
        drawPath(ap, accent, style = Stroke(3.4f))
      }
      drawCircle(GravColCyan, 8f, Offset(cx, cy))
      drawCircle(GravColGreen, 6f, toPx(e.periapsisM to 0.0))
      gLabel(tm, "Conic family (shared r_p) · Active e=${String.format(Locale.US, "%.2f", e.eccentricity)} ${e.orbitType.name}", Offset(12f, 10f), tp, 8.8f)
    }

    is GravitationVisualPayload.Perturbation -> {
      val e = payload.eval
      val allPts = e.unperturbedPointsM + e.perturbedPointsM
      val maxX = max(1.0, allPts.maxOf { max(abs(it.first), abs(it.second)) })
      val cx = size.width * 0.5f; val cy = size.height * 0.52f
      val sc = min(size.width * 0.40f, size.height * 0.38f) / maxX
      fun toPx(p: Pair<Double, Double>) = Offset(cx + (p.first * sc).toFloat(), cy - (p.second * sc).toFloat())
      val up = Path().apply { e.unperturbedPointsM.forEachIndexed { i, p -> val o = toPx(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(up, axis.copy(alpha = 0.55f), style = Stroke(1.8f, pathEffect = GravDashFx))
      val endIdx = max(1, (e.perturbedPointsM.lastIndex * payload.phase).toInt()).coerceAtMost(e.perturbedPointsM.lastIndex)
      val pp = Path().apply { for (i in 0..endIdx) { val o = toPx(e.perturbedPointsM[i]); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(pp, accent, style = Stroke(2.8f))
      drawCircle(GravColGreen, 6.5f, toPx(e.perturbedPointsM[endIdx]))
      drawCircle(GravColCyan, max(8f, (6_378_137.0 * sc).toFloat()), Offset(cx, cy))
      gLabel(tm, "${e.model.label} (solid) vs Keplerian (dashed)", Offset(12f, 10f), tp, 9f)
    }

    else -> return false
  }
  return true
}
