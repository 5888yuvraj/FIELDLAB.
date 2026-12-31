package com.example.ui.gravitation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal fun DrawScope.drawGravMultiBodyExtension(
  payload: GravitationVisualPayload,
  accent: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
): Boolean {
  when (payload) {
    is GravitationVisualPayload.TidalForces -> {
      val e = payload.eval
      val cx = size.width * 0.30f; val cy = size.height * 0.54f
      val bodyR = min(size.width * 0.14f, size.height * 0.22f)
      // Draw primary direction indicator on left
      gArrow(Offset(14f, cy), Offset(cx - bodyR - 26f, cy), GravColAmber, 3f, 9f)
      gLabel(tm, "← Primary", Offset(12f, cy + 10f), GravColAmber, 8f)
      drawCircle(GravColCyan.copy(alpha = 0.20f), bodyR, Offset(cx, cy))
      drawCircle(GravColCyan, bodyR, Offset(cx, cy), style = Stroke(2f))
      e.rimVectors.forEach { (u, v) ->
        val start = Offset(cx + (u.first * bodyR).toFloat(), cy - (u.second * bodyR).toFloat())
        val end = Offset(start.x + (v.first * bodyR * 0.52).toFloat(), start.y - (v.second * bodyR * 0.52).toFloat())
        gArrow(start, end, GravColGreen, 2.6f, 8f)
      }
      gLabel(tm, "Differential tide on rim", Offset(12f, 10f), tp, 9f)

      // Right: 1/d^3 curve
      val px0 = size.width * 0.56f; val pw = size.width * 0.40f; val py0 = 38f; val ph = size.height - 68f
      drawRect(axis.copy(alpha = 0.22f), Offset(px0, py0), Size(pw, ph), style = Stroke(1.2f))
      val maxT = max(1e-30, e.distanceCurve.maxOf { it.second })
      val minS = e.distanceCurve.first().first; val maxS = e.distanceCurve.last().first
      val path = Path().apply {
        e.distanceCurve.forEachIndexed { i, (sc, v) ->
          val o = Offset(px0 + (((sc - minS) / (maxS - minS)) * pw).toFloat(), py0 + ph - ((v / maxT) * ph).toFloat())
          if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
        }
      }
      drawPath(path, accent, style = Stroke(2.8f))
      val curS = (e.distanceM / e.pair.distanceM).coerceIn(minS, maxS)
      drawCircle(GravColAmber, 6f, Offset(px0 + (((curS - minS) / (maxS - minS)) * pw).toFloat(), py0 + ph - ((e.tidalAccelMPerS2 / maxT) * ph).toFloat()))
      gLabel(tm, "Δa(d) ∝ 1/d³", Offset(px0, 14f), tp, 8.8f)
    }

    is GravitationVisualPayload.RocheLimit -> {
      val e = payload.eval
      drawDualCurvePlot(
        curveA = e.fluidSweep,
        curveB = e.rigidSweep,
        markerX = e.primaryDensityKgM3 / e.satelliteDensityKgM3,
        markerY = e.queryDistanceInRadii,
        xLabel = "Density ratio ρ_p / ρ_s",
        title = "Fluid (solid) vs Rigid (dashed) Roche [R_p]",
        accent = GravColPink,
        secondary = GravColCyan,
        axis = axis,
        tp = tp,
        tm = tm,
      )
    }

    is GravitationVisualPayload.HillSphere -> {
      val e = payload.eval
      val cx = size.width * 0.30f; val cy = size.height * 0.54f
      val rPx = min(size.width * 0.22f, size.height * 0.34f)
      drawCircle(accent.copy(alpha = 0.14f), rPx, Offset(cx, cy))
      drawCircle(accent, rPx, Offset(cx, cy), style = Stroke(2.2f, pathEffect = GravDashFx))
      drawCircle(GravColGreen.copy(alpha = 0.16f), rPx * 0.4f, Offset(cx, cy))
      drawCircle(GravColGreen, rPx * 0.4f, Offset(cx, cy), style = Stroke(1.8f))
      drawCircle(GravColCyan, 9f, Offset(cx, cy))
      gLabel(tm, "r_H", Offset(cx + rPx * 0.62f, cy - rPx * 0.62f), accent, 8.5f)
      gLabel(tm, "~0.4 r_H", Offset(cx - 22f, cy - rPx * 0.4f - 14f), GravColGreen, 8f)

      // Right: r_H/a vs eccentricity
      val px0 = size.width * 0.58f; val pw = size.width * 0.38f; val py0 = 38f; val ph = size.height - 68f
      drawRect(axis.copy(alpha = 0.22f), Offset(px0, py0), Size(pw, ph), style = Stroke(1.2f))
      val maxY = max(1e-6, e.eccSweep.maxOf { it.second })
      val p = Path().apply {
        e.eccSweep.forEachIndexed { i, (ec, f) ->
          val o = Offset(px0 + (ec / 0.7 * pw).toFloat(), py0 + ph - (f / maxY * ph).toFloat())
          if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
        }
      }
      drawPath(p, accent, style = Stroke(2.8f))
      drawCircle(GravColAmber, 6f, Offset(px0 + (e.eccentricity / 0.7 * pw).toFloat(), py0 + ph - (e.fractionOfA / maxY * ph).toFloat()))
      gLabel(tm, "r_H(e)/a vs eccentricity", Offset(px0, 14f), tp, 8.6f)
    }

    is GravitationVisualPayload.LagrangePoints -> {
      val e = payload.eval
      val pad = 28f
      val bw = size.width - 2 * pad; val bh = size.height - 2 * pad
      val cellW = bw / e.gridW; val cellH = bh / e.gridH
      // Subtle effective potential background shading
      for (j in 0 until e.gridH) {
        for (i in 0 until e.gridW) {
          val om = e.potentialGrid[j * e.gridW + i]
          val n = ((om - 1.4) / 2.2).coerceIn(0.0, 1.0).toFloat()
          drawRect(accent.copy(alpha = 0.04f + 0.16f * n), Offset(pad + i * cellW, pad + (e.gridH - 1 - j) * cellH), Size(cellW + 0.5f, cellH + 0.5f))
        }
      }
      fun toPx(x: Double, y: Double) = Offset(pad + (((x + 1.6) / 3.2) * bw).toFloat(), pad + (((1.3 - y) / 2.6) * bh).toFloat())
      val p1 = toPx(-e.muStar, 0.0); val p2 = toPx(1.0 - e.muStar, 0.0)
      drawCircle(GravColAmber, 12f, p1); gLabel(tm, "M₁", Offset(p1.x - 8f, p1.y + 13f), GravColAmber, 8.5f)
      drawCircle(GravColCyan, 8f, p2); gLabel(tm, "M₂", Offset(p2.x - 8f, p2.y + 10f), GravColCyan, 8.5f)
      val pts = listOf("L₁" to e.points.l1, "L₂" to e.points.l2, "L₃" to e.points.l3, "L₄" to e.points.l4, "L₅" to e.points.l5)
      pts.forEachIndexed { idx, (lbl, v) ->
        val c = if (idx >= 3 && e.triangularStable) GravColGreen else GravColPink
        val o = toPx(v.x, v.y)
        drawCircle(c, 5.5f, o)
        gLabel(tm, lbl, Offset(o.x + 6f, o.y - 12f), c, 8.5f)
      }
      gLabel(tm, "CR3BP rotating frame · μ*=${String.format(Locale.US, "%.4f", e.muStar)} (${if (e.triangularStable) "L₄/L₅ stable" else "all unstable"})", Offset(12f, 8f), tp, 8.6f)
    }

    is GravitationVisualPayload.Slingshot -> {
      val e = payload.eval
      // Left: planet-relative hyperbola; Right: inertial velocity vector triangle
      val lcx = size.width * 0.28f; val lcy = size.height * 0.54f
      val maxH = max(1.0, e.hyperbolaRelPoints.maxOf { max(abs(it.first), abs(it.second)) })
      val sc = min(size.width * 0.22f, size.height * 0.34f) / maxH
      val path = Path().apply {
        e.hyperbolaRelPoints.forEachIndexed { i, p ->
          val o = Offset(lcx + (p.first * sc).toFloat(), lcy - (p.second * sc).toFloat())
          if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
        }
      }
      drawPath(path, accent, style = Stroke(3f))
      drawCircle(GravColAmber, max(8f, (e.preset.planetRadiusM * sc).toFloat()), Offset(lcx, lcy))
      gLabel(tm, "Planet frame (|v_∞| const)", Offset(10f, 10f), tp, 8.5f)

      // Right: inertial frame velocity addition diagram
      val ox = size.width * 0.60f; val oy = size.height * 0.66f
      val maxV = max(e.vPlanetInertial.magnitude(), max(e.vSpacecraftInInertial.magnitude(), e.vSpacecraftOutInertial.magnitude())).coerceAtLeast(1.0)
      val vs = min(size.width * 0.34f, size.height * 0.42f) / maxV
      fun vo(x: Double, y: Double) = Offset(ox + (x * vs).toFloat(), oy - (y * vs).toFloat())
      val pTip = vo(e.vPlanetInertial.x, e.vPlanetInertial.y)
      val inTip = vo(e.vSpacecraftInInertial.x, e.vSpacecraftInInertial.y)
      val outTip = vo(e.vSpacecraftOutInertial.x, e.vSpacecraftOutInertial.y)
      gArrow(Offset(ox, oy), pTip, GravColAmber, 3f, 8f)
      gArrow(Offset(ox, oy), inTip, GravColCyan, 2.8f, 8f)
      gArrow(Offset(ox, oy), outTip, if (e.isEnergyGain) GravColGreen else GravColPink, 3.4f, 9f)
      gLabel(tm, "Inertial frame (${if (e.isEnergyGain) "GAIN" else "BRAKE"})", Offset(size.width * 0.54f, 10f), tp, 8.5f)
      gLabel(tm, "v_p", Offset(pTip.x - 16f, pTip.y + 6f), GravColAmber, 8f)
      gLabel(tm, "v_in", Offset(inTip.x + 4f, inTip.y - 10f), GravColCyan, 8f)
      gLabel(tm, "v_out", Offset(outTip.x + 4f, outTip.y - 10f), if (e.isEnergyGain) GravColGreen else GravColPink, 8f)
    }

    is GravitationVisualPayload.TwoBodyProblem -> {
      val e = payload.eval
      val all = e.body1OrbitM + e.body2OrbitM
      val maxR = max(1.0, all.maxOf { max(abs(it.first), abs(it.second)) })
      val cx = size.width * 0.5f; val cy = size.height * 0.52f
      val sc = min(size.width * 0.40f, size.height * 0.39f) / maxR
      fun toPx(p: Pair<Double, Double>) = Offset(cx + (p.first * sc).toFloat(), cy - (p.second * sc).toFloat())
      val p1 = Path().apply { e.body1OrbitM.forEachIndexed { i, p -> val o = toPx(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      val p2 = Path().apply { e.body2OrbitM.forEachIndexed { i, p -> val o = toPx(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(p1, GravColAmber.copy(alpha = 0.85f), style = Stroke(2.4f))
      drawPath(p2, GravColCyan.copy(alpha = 0.85f), style = Stroke(2.4f))
      val b1 = toPx(e.body1NowM); val b2 = toPx(e.body2NowM)
      drawLine(axis.copy(alpha = 0.5f), b1, b2, 1.4f, pathEffect = GravDashFx)
      drawCircle(tp, 4f, Offset(cx, cy))
      drawCircle(GravColAmber, 11f, b1); gLabel(tm, "m₁", Offset(b1.x - 8f, b1.y - 24f), GravColAmber, 8.5f)
      drawCircle(GravColCyan, 8f, b2); gLabel(tm, "m₂", Offset(b2.x - 8f, b2.y - 20f), GravColCyan, 8.5f)
      gLabel(tm, "Barycenter + (analytical Kepler 2-body)", Offset(12f, 10f), tp, 9f)
    }

    is GravitationVisualPayload.ThreeBodyProblem -> {
      val e = payload.eval
      val all = e.trajectories.flatten()
      val maxR = max(0.5, all.maxOfOrNull { max(abs(it.first), abs(it.second)) } ?: 2.0)
      val cx = size.width * 0.5f; val cy = size.height * 0.52f
      val sc = min(size.width * 0.42f, size.height * 0.40f) / maxR
      val cols = listOf(GravColAmber, GravColCyan, GravColPink)
      e.trajectories.forEachIndexed { idx, tr ->
        val p = Path().apply { tr.forEachIndexed { i, pt -> val o = Offset(cx + (pt.first * sc).toFloat(), cy - (pt.second * sc).toFloat()); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
        drawPath(p, cols[idx].copy(alpha = 0.78f), style = Stroke(2.2f))
        val cur = e.currentPositions[idx]
        drawCircle(cols[idx], 7.5f, Offset(cx + (cur.first * sc).toFloat(), cy - (cur.second * sc).toFloat()))
      }
      gLabel(tm, "${e.preset.label} · ${e.methodLabel} (numerical)", Offset(12f, 10f), tp, 8.8f)
    }

    is GravitationVisualPayload.Cr3bp -> {
      val e = payload.eval
      val pad = 28f; val bw = size.width - 2 * pad; val bh = size.height - 2 * pad
      val cw = bw / e.gridW; val ch = bh / e.gridH
      for (j in 0 until e.gridH) {
        for (i in 0 until e.gridW) {
          if (e.forbiddenMask[j * e.gridW + i]) {
            drawRect(GravColPink.copy(alpha = 0.14f), Offset(pad + i * cw, pad + (e.gridH - 1 - j) * ch), Size(cw + 0.5f, ch + 0.5f))
          }
        }
      }
      fun toPx(x: Double, y: Double) = Offset(pad + (((x + 1.55) / 3.1) * bw).toFloat(), pad + (((1.35 - y) / 2.7) * bh).toFloat())
      val path = Path().apply { e.trajectoryDim.forEachIndexed { i, p -> val o = toPx(p.first, p.second); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
      drawPath(path, accent, style = Stroke(2.6f))
      drawCircle(GravColGreen, 6.5f, toPx(e.currentPosDim.first, e.currentPosDim.second))
      drawCircle(GravColAmber, 10f, toPx(-e.muStar, 0.0))
      drawCircle(GravColCyan, 7f, toPx(1.0 - e.muStar, 0.0))
      listOf("L₁" to e.points.l1, "L₂" to e.points.l2, "L₄" to e.points.l4).forEach { (l, v) ->
        val o = toPx(v.x, v.y)
        drawCircle(tp.copy(alpha = 0.8f), 3.5f, o)
        gLabel(tm, l, Offset(o.x + 5f, o.y - 11f), tp, 8f)
      }
      gLabel(tm, "CR3BP · Shaded = forbidden (2Ω < C_J)", Offset(12f, 8f), tp, 8.6f)
    }

    else -> return false
  }
  return true
}
