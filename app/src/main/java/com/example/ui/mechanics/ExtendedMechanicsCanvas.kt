package com.example.ui.mechanics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.physics.math.Vec3
import com.example.ui.designsystem.LabTokens
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private val ExtDash = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
private val ExtGreen = Color(0xFF34D399)
private val ExtAmber = Color(0xFFF59E0B)
private val ExtCyan = Color(0xFF38BDF8)
private val ExtPink = Color(0xFFF472B6)

/** Precision dark-instrument Canvas renderer for `M76–M92` (zero physics formulas computed here). */
@Composable
fun ExtendedMechanicsStageCanvas(
  mode: MechanicsMode,
  snapshot: MechanicsDisplaySnapshot,
  accentColor: Color,
  contentDescription: String,
  playbackProbeFrac: Float? = null,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val tm = rememberTextMeasurer()

  if (snapshot.errorMessage != null) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(colors.surfaceContainer.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
        .border(1.dp, colors.error.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
        .padding(16.dp)
        .testTag("extended_error_panel"),
      contentAlignment = Alignment.Center,
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("INVALID INPUT", style = LabTokens.typography.label, color = colors.error)
        Text(snapshot.errorMessage, style = LabTokens.typography.bodySecondary, color = colors.textSecondary)
      }
    }
    return
  }

  val ext = snapshot.extended ?: return
  val gridColor = colors.borderSubtle.copy(alpha = 0.42f)
  val axisColor = colors.textMuted.copy(alpha = 0.72f)
  val textPrimary = colors.textPrimary

  Box(modifier = modifier.fillMaxSize()) {
    Canvas(
      modifier = Modifier
        .fillMaxSize()
        .semantics { this.contentDescription = contentDescription }
        .testTag("extended_stage_canvas"),
    ) {
      drawExtGrid(gridColor)
      val f = playbackProbeFrac?.toDouble()?.coerceIn(0.0, 1.0)
      when (val p = ext.payload) {
        is ExtendedVisualPayload.CoupledMassVisual -> drawCoupledMass(p, f ?: p.probeFrac, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.CoupledPendulumVisual -> drawCoupledPendulums(p, f ?: p.probeFrac, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.SimplePendulumVisual -> drawSimplePendulum(p, f ?: p.probeFrac, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.PhysicalPendulumVisual -> drawPhysicalPendulum(p, f ?: p.probeFrac, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.ElasticityVisual -> drawElasticityBeam(p, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.StressStrainVisual -> drawMohrCircle(p, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.YoungsModulusVisual -> drawCurveDiagram(p.eval.curvePoints, "Strain ε", "Stress σ [MPa]", 1e3, 1e-6, accentColor, axisColor, textPrimary, tm, "Linear uniaxial σ = E·ε")
        is ExtendedVisualPayload.BulkModulusVisual -> drawCurveDiagram(p.eval.curvePoints, "ΔP [MPa]", "−ΔV/V [×10⁻³]", 1e-6, 1e3, accentColor, axisColor, textPrimary, tm, "Hydrostatic compression")
        is ExtendedVisualPayload.ShearModulusVisual -> drawCurveDiagram(p.eval.curvePoints, "Twist φ [deg]", "Torque T [N·m]", 180.0 / PI, 1.0, accentColor, axisColor, textPrimary, tm, "Circular-shaft torsion")
        is ExtendedVisualPayload.HookesLawVisual -> drawHookesBars(p, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.LagrangianVisual -> drawLagrangian(p, f ?: p.probeFrac, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.HamiltonianVisual -> drawHamiltonian(p, f ?: p.probeFrac, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.GeneralizedCoordsVisual -> drawPolarMetric(p, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.LeastActionVisual -> drawLeastAction(p, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.SymmetryVisual -> drawSymmetryOrbit(p, f ?: p.probeFrac, accentColor, axisColor, textPrimary, tm)
        is ExtendedVisualPayload.RigidBodyVisual -> drawRigidBody(p, f ?: p.probeFrac, accentColor, axisColor, textPrimary, tm)
      }
    }

    ext.stageBadgeLabel?.let { badge ->
      Text(
        text = badge,
        style = LabTokens.typography.microLabel,
        color = accentColor,
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(8.dp)
          .background(colors.surface.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
          .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
          .padding(horizontal = 6.dp, vertical = 2.dp)
          .testTag("extended_stage_badge_${mode.curriculumId.lowercase()}"),
      )
    }
  }
}

private fun DrawScope.drawExtGrid(color: Color) {
  val step = max(24f, min(size.width, size.height) / 10f)
  var x = step
  while (x < size.width) {
    drawLine(color, Offset(x, 0f), Offset(x, size.height), 0.7f)
    x += step
  }
  var y = step
  while (y < size.height) {
    drawLine(color, Offset(0f, y), Offset(size.width, y), 0.7f)
    y += step
  }
}

private fun DrawScope.extTag(tm: TextMeasurer, text: String, pos: Offset, color: Color, spSize: Float = 9.5f) {
  val layout = tm.measure(
    text = text,
    style = TextStyle(color = color, fontSize = spSize.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
  )
  drawText(layout, topLeft = pos)
}

private fun DrawScope.drawSpring(start: Offset, end: Offset, coils: Int, amp: Float, color: Color) {
  val dx = end.x - start.x
  val dy = end.y - start.y
  val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
  val ux = dx / len
  val uy = dy / len
  val nx = -uy
  val ny = ux
  val path = Path().apply {
    moveTo(start.x, start.y)
    for (i in 1..coils) {
      val frac = (i - 0.5f) / coils
      val sign = if (i % 2 == 0) 1f else -1f
      lineTo(start.x + dx * frac + nx * amp * sign, start.y + dy * frac + ny * amp * sign)
    }
    lineTo(end.x, end.y)
  }
  drawPath(path, color, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawCoupledMass(p: ExtendedVisualPayload.CoupledMassVisual, frac: Double, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val s = p.eval.samples[(frac * (p.eval.samples.size - 1)).toInt().coerceIn(0, p.eval.samples.lastIndex)]
  val rowY = size.height * 0.30f
  val scale = size.width * 0.14f
  val x1 = size.width * 0.33f + (s.x1M * scale).toFloat()
  val x2 = size.width * 0.67f + (s.x2M * scale).toFloat()
  val wallL = 20f
  val wallR = size.width - 20f
  drawLine(axis, Offset(wallL, rowY - 26f), Offset(wallL, rowY + 26f), 3f)
  drawLine(axis, Offset(wallR, rowY - 26f), Offset(wallR, rowY + 26f), 3f)
  drawSpring(Offset(wallL, rowY), Offset(x1 - 18f, rowY), 8, 8f, ExtCyan)
  drawSpring(Offset(x1 + 18f, rowY), Offset(x2 - 18f, rowY), 7, 8f, ExtAmber)
  drawSpring(Offset(x2 + 18f, rowY), Offset(wallR, rowY), 8, 8f, ExtPink)
  drawRect(ExtCyan, Offset(x1 - 18f, rowY - 18f), Size(36f, 36f))
  drawRect(ExtPink, Offset(x2 - 18f, rowY - 18f), Size(36f, 36f))
  extTag(tm, "m₁", Offset(x1 - 7f, rowY - 6f), Color.Black, 10f)
  extTag(tm, "m₂", Offset(x2 - 7f, rowY - 6f), Color.Black, 10f)
  val c1 = p.eval.samples.map { it.timeSeconds to it.x1M }
  val c2 = p.eval.samples.map { it.timeSeconds to it.x2M }
  drawDualTrace(c1, c2, 24f, size.height * 0.50f, size.width - 48f, size.height * 0.42f, frac, ExtCyan, ExtPink, axis, tm, "x₁(t) cyan · x₂(t) pink")
  extTag(tm, "t=${String.format(Locale.US, "%.2f", s.timeSeconds)} s", Offset(16f, 12f), tp)
}

private fun DrawScope.drawCoupledPendulums(p: ExtendedVisualPayload.CoupledPendulumVisual, frac: Double, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val s = p.eval.samples[(frac * (p.eval.samples.size - 1)).toInt().coerceIn(0, p.eval.samples.lastIndex)]
  val topY = 26f
  val lenPx = size.height * 0.34f
  val p1 = Offset(size.width * 0.34f, topY)
  val p2 = Offset(size.width * 0.66f, topY)
  val b1 = Offset(p1.x + lenPx * sin(s.theta1Rad).toFloat(), p1.y + lenPx * cos(s.theta1Rad).toFloat())
  val b2 = Offset(p2.x + lenPx * sin(s.theta2Rad).toFloat(), p2.y + lenPx * cos(s.theta2Rad).toFloat())
  drawLine(axis, Offset(p1.x - 40f, topY), Offset(p2.x + 40f, topY), 3f)
  drawLine(ExtCyan, p1, b1, 2.5f)
  drawLine(ExtPink, p2, b2, 2.5f)
  drawSpring(b1, b2, 8, 7f, ExtAmber)
  drawCircle(ExtCyan, 12f, b1)
  drawCircle(ExtPink, 12f, b2)
  val c1 = p.eval.samples.map { it.timeSeconds to it.theta1Rad * 180.0 / PI }
  val c2 = p.eval.samples.map { it.timeSeconds to it.theta2Rad * 180.0 / PI }
  drawDualTrace(c1, c2, 24f, size.height * 0.56f, size.width - 48f, size.height * 0.36f, frac, ExtCyan, ExtPink, axis, tm, "θ₁(t) cyan · θ₂(t) pink [deg]")
  extTag(tm, "Beat transfer", Offset(16f, 12f), tp)
}

private fun DrawScope.drawSimplePendulum(p: ExtendedVisualPayload.SimplePendulumVisual, frac: Double, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val s = p.eval.samples[(frac * (p.eval.samples.size - 1)).toInt().coerceIn(0, p.eval.samples.lastIndex)]
  val piv = Offset(size.width * 0.28f, 34f)
  val lenPx = min(size.width * 0.26f, size.height * 0.65f)
  val bob = Offset(piv.x + lenPx * sin(s.angleRad).toFloat(), piv.y + lenPx * cos(s.angleRad).toFloat())
  val shmBob = Offset(piv.x + lenPx * sin(s.shmAngleRad).toFloat(), piv.y + lenPx * cos(s.shmAngleRad).toFloat())
  drawLine(axis.copy(alpha = 0.35f), piv, Offset(piv.x, piv.y + lenPx + 12f), 1.2f, pathEffect = ExtDash)
  drawLine(ExtAmber.copy(alpha = 0.6f), piv, shmBob, 1.8f, pathEffect = ExtDash)
  drawCircle(ExtAmber.copy(alpha = 0.6f), 8f, shmBob, style = Stroke(2f))
  drawLine(accent, piv, bob, 2.8f)
  drawCircle(accent, 12f, bob)
  drawCircle(tp, 4f, piv)
  val c1 = p.eval.samples.map { it.timeSeconds to it.angleRad * 180.0 / PI }
  val c2 = p.eval.samples.map { it.timeSeconds to it.shmAngleRad * 180.0 / PI }
  drawDualTrace(c1, c2, size.width * 0.48f, 30f, size.width * 0.48f, size.height - 58f, frac, accent, ExtAmber, axis, tm, "Nonlinear vs SHM θ(t)")
  extTag(tm, "Amber dashed: SHM", Offset(14f, size.height - 22f), ExtAmber)
}

private fun DrawScope.drawPhysicalPendulum(p: ExtendedVisualPayload.PhysicalPendulumVisual, frac: Double, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val s = p.eval.samples[(frac * (p.eval.samples.size - 1)).toInt().coerceIn(0, p.eval.samples.lastIndex)]
  val piv = Offset(size.width * 0.28f, 34f)
  val lEq = p.eval.parameters.equivalentLengthM
  val d = p.eval.parameters.comDistanceM
  val scale = min(size.width * 0.28f, size.height * 0.68f) / max(lEq, d).coerceAtLeast(0.4)
  val dir = Offset(sin(s.angleRad).toFloat(), cos(s.angleRad).toFloat())
  val comPt = Offset(piv.x + (d * scale).toFloat() * dir.x, piv.y + (d * scale).toFloat() * dir.y)
  val oscPt = Offset(piv.x + (lEq * scale).toFloat() * dir.x, piv.y + (lEq * scale).toFloat() * dir.y)
  drawLine(axis.copy(alpha = 0.35f), piv, Offset(piv.x, piv.y + (lEq * scale).toFloat() + 10f), 1.2f, pathEffect = ExtDash)
  drawLine(accent, piv, oscPt, 10f, cap = StrokeCap.Round, alpha = 0.45f)
  drawCircle(ExtGreen, 7f, comPt)
  drawCircle(ExtAmber, 6f, oscPt, style = Stroke(2.2f))
  drawCircle(tp, 4f, piv)
  extTag(tm, if (p.isCompound) "Green: COM · Amber: d₂" else "Green: COM · Amber: L_eq", Offset(12f, size.height - 22f), tp, 9f)
  val phase = p.eval.samples.map { it.angleRad * 180.0 / PI to it.angularVelocityRadPerS }
  drawCurveDiagram(phase, "θ [deg]", "ω [rad/s]", 1.0, 1.0, accent, axis, tp, tm, "Phase portrait (θ, ω)", xStart = size.width * 0.48f, width = size.width * 0.48f)
}

private fun DrawScope.drawElasticityBeam(p: ExtendedVisualPayload.ElasticityVisual, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val x0 = 42f
  val w = size.width - 84f
  val y0 = size.height * 0.42f
  drawLine(axis, Offset(x0, y0 - 44f), Offset(x0, y0 + 58f), 5f)
  drawLine(axis.copy(alpha = 0.4f), Offset(x0, y0), Offset(x0 + w, y0), 2f, pathEffect = ExtDash)
  val tipDefl = (size.height * 0.24f)
  val path = Path().apply {
    moveTo(x0, y0)
    for (i in 1..24) {
      val xi = i / 24f
      val yi = y0 + tipDefl * 0.5f * xi * xi * (3f - xi)
      lineTo(x0 + w * xi, yi)
    }
  }
  drawPath(path, accent, style = Stroke(6f, cap = StrokeCap.Round))
  drawLine(ExtPink, Offset(x0 + w, y0 + tipDefl - 40f), Offset(x0 + w, y0 + tipDefl - 6f), 3f)
  extTag(tm, "Load P", Offset(x0 + w - 26f, y0 + tipDefl - 56f), ExtPink)
  extTag(tm, "δ_max = ${String.format(Locale.US, "%.2f", p.eval.beamResult.maxDeflectionM * 1000.0)} mm", Offset(x0, size.height - 28f), accent, 10.5f)
}

private fun DrawScope.drawMohrCircle(p: ExtendedVisualPayload.StressStrainVisual, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val s = p.eval.stress
  val avg = 0.5 * (s.sxx + s.syy)
  val r = sqrt(0.25 * (s.sxx - s.syy) * (s.sxx - s.syy) + s.sxy * s.sxy)
  val cx = size.width * 0.5f
  val cy = size.height * 0.50f
  val scale = min(size.width, size.height) * 0.28f / max(r, abs(avg) + 1.0).coerceAtLeast(1e6).toFloat()
  val scx = cx + (avg * scale * 0.35).toFloat()
  val radPx = (r * scale).toFloat().coerceIn(18f, min(size.width, size.height) * 0.32f)
  drawLine(axis, Offset(24f, cy), Offset(size.width - 24f, cy), 1.4f)
  drawLine(axis, Offset(cx, 24f), Offset(cx, size.height - 24f), 1.4f)
  drawCircle(accent, radPx, Offset(scx, cy), style = Stroke(2.5f))
  val dx = (0.5 * (s.sxx - s.syy) / max(r, 1e-9)).toFloat() * radPx
  val dy = (s.sxy / max(r, 1e-9)).toFloat() * radPx
  drawLine(ExtAmber, Offset(scx + dx, cy - dy), Offset(scx - dx, cy + dy), 2f)
  drawCircle(ExtAmber, 5f, Offset(scx + dx, cy - dy))
  drawCircle(ExtAmber, 5f, Offset(scx - dx, cy + dy))
  extTag(tm, "Mohr Circle (σ–τ plane)", Offset(14f, 12f), tp)
  extTag(tm, "τ_max = ${String.format(Locale.US, "%.1f", p.eval.maxShearStressPa * 1e-6)} MPa", Offset(14f, size.height - 22f), accent)
}

private fun DrawScope.drawHookesBars(p: ExtendedVisualPayload.HookesLawVisual, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val s = p.eval.outputStress
  val labels = listOf("σ_xx", "σ_yy", "σ_zz", "τ_xy")
  val vals = listOf(s.sxx * 1e-6, s.syy * 1e-6, s.szz * 1e-6, s.sxy * 1e-6)
  val maxV = vals.maxOf { abs(it) }.coerceAtLeast(1.0)
  val midY = size.height * 0.54f
  val bw = size.width * 0.14f
  drawLine(axis, Offset(24f, midY), Offset(size.width - 24f, midY), 1.5f)
  vals.forEachIndexed { i, v ->
    val x = size.width * (0.12f + i * 0.21f)
    val h = (abs(v) / maxV).toFloat() * size.height * 0.30f
    val col = if (v >= 0.0) accent else ExtPink
    val top = if (v >= 0.0) midY - h else midY
    drawRect(col, Offset(x, top), Size(bw, h))
    extTag(tm, labels[i], Offset(x + 4f, size.height - 22f), tp)
    extTag(tm, String.format(Locale.US, "%.0f", v), Offset(x + 4f, if (v >= 0) top - 16f else top + h + 2f), col, 9f)
  }
  extTag(tm, "Stress output [MPa]", Offset(14f, 12f), tp)
}

private fun DrawScope.drawLagrangian(p: ExtendedVisualPayload.LagrangianVisual, frac: Double, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val t = p.eval.trajectory
  val times = t.copyTimes()
  val energies = t.copyEnergies()
  val qPts = (0 until t.size).map { times[it] to t.copyQAt(it)[0] }
  val ePts = (0 until t.size).map { times[it] to energies[it] }
  drawDualTrace(qPts, ePts, 24f, 28f, size.width - 48f, size.height - 58f, frac, accent, ExtGreen, axis, tm, "q(t) accent · Energy E(t) green")
}

private fun DrawScope.drawHamiltonian(p: ExtendedVisualPayload.HamiltonianVisual, frac: Double, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val t = p.eval.trajectory
  val pts = (0 until t.size).map { t.copyQAt(it)[0] to t.copyQDotOrPAt(it)[0] }
  drawCurveDiagram(pts, "q", "p", 1.0, 1.0, accent, axis, tp, tm, "Phase-space contour H(q,p) = const")
  val idx = (frac * (pts.size - 1)).toInt().coerceIn(0, max(0, pts.lastIndex))
  if (pts.isNotEmpty()) {
    val minX = pts.minOf { it.first }
    val maxX = pts.maxOf { it.first }.let { if (it <= minX) minX + 1.0 else it }
    val minY = pts.minOf { it.second }
    val maxY = pts.maxOf { it.second }.let { if (it <= minY) minY + 1.0 else it }
    val px = 42f + ((pts[idx].first - minX) / (maxX - minX)).toFloat() * (size.width - 68f)
    val py = (size.height - 32f) - ((pts[idx].second - minY) / (maxY - minY)).toFloat() * (size.height - 62f)
    drawCircle(ExtAmber, 7f, Offset(px, py))
  }
}

private fun DrawScope.drawPolarMetric(p: ExtendedVisualPayload.GeneralizedCoordsVisual, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.36f
  val cy = size.height * 0.56f
  val rMax = min(size.width * 0.25f, size.height * 0.36f)
  drawCircle(axis.copy(alpha = 0.35f), rMax, Offset(cx, cy), style = Stroke(1.3f, pathEffect = ExtDash))
  val px = cx + (p.eval.xM / max(p.eval.rM, 0.1)).toFloat() * rMax * 0.85f
  val py = cy - (p.eval.yM / max(p.eval.rM, 0.1)).toFloat() * rMax * 0.85f
  drawLine(axis, Offset(cx - rMax, cy), Offset(cx + rMax, cy), 1f)
  drawLine(axis, Offset(cx, cy - rMax), Offset(cx, cy + rMax), 1f)
  drawLine(accent, Offset(cx, cy), Offset(px, py), 3f)
  drawCircle(ExtAmber, 7f, Offset(px, py))
  extTag(tm, "r=${String.format(Locale.US, "%.2f", p.eval.rM)}m", Offset(cx + 6f, cy + 8f), accent)
  extTag(tm, "M = diag(${String.format(Locale.US, "%.1f", p.eval.massMatrix[0, 0])}, ${String.format(Locale.US, "%.2f", p.eval.massMatrix[1, 1])})", Offset(size.width * 0.58f, 36f), tp, 9.5f)
  extTag(tm, "x=${String.format(Locale.US, "%.2f", p.eval.xM)}m", Offset(size.width * 0.58f, 62f), ExtCyan, 9.5f)
  extTag(tm, "y=${String.format(Locale.US, "%.2f", p.eval.yM)}m", Offset(size.width * 0.58f, 82f), ExtGreen, 9.5f)
  extTag(tm, "Atwood λ=${String.format(Locale.US, "%.1f", p.eval.atwoodConstraintTensionN)}N", Offset(size.width * 0.58f, 114f), ExtAmber, 9.5f)
}

private fun DrawScope.drawLeastAction(p: ExtendedVisualPayload.LeastActionVisual, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val pts = p.eval.sweep.map { it.epsilon to it.actionJS }
  drawCurveDiagram(pts, "Variation ε", "Action S [J·s]", 1.0, 1.0, accent, axis, tp, tm, "S[q + εη] around classical ε = 0", width = size.width * 0.54f)
  drawDualTrace(
    p.eval.classicalPath,
    p.eval.variedPath,
    size.width * 0.58f,
    30f,
    size.width * 0.38f,
    size.height - 62f,
    0.0,
    ExtGreen,
    ExtAmber,
    axis,
    tm,
    "Classical vs varied",
  )
}

private fun DrawScope.drawSymmetryOrbit(p: ExtendedVisualPayload.SymmetryVisual, frac: Double, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val t = p.eval.trajectory
  val cx = size.width * 0.30f
  val cy = size.height * 0.52f
  val pts = (0 until t.size).map {
    val q = t.copyQAt(it)
    q[0] * cos(q[1]) to q[0] * sin(q[1])
  }
  val maxR = pts.maxOfOrNull { sqrt(it.first * it.first + it.second * it.second) }?.coerceAtLeast(0.5) ?: 1.0
  val scale = min(size.width * 0.24f, size.height * 0.36f) / maxR.toFloat()
  val path = Path()
  pts.forEachIndexed { i, (x, y) ->
    val px = cx + x.toFloat() * scale
    val py = cy - y.toFloat() * scale
    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
  }
  drawPath(path, accent, style = Stroke(2.2f))
  val idx = (frac * (pts.size - 1)).toInt().coerceIn(0, max(0, pts.lastIndex))
  drawCircle(ExtAmber, 7f, Offset(cx + pts[idx].first.toFloat() * scale, cy - pts[idx].second.toFloat() * scale))
  drawCircle(ExtPink, 5f, Offset(cx, cy))
  extTag(tm, "Central potential", Offset(14f, 12f), tp)
  val times = t.copyTimes()
  val lz = (0 until t.size).map {
    val q = t.copyQAt(it)
    val qd = t.copyQDotOrPAt(it)
    times[it] to (q[0] * q[0] * qd[1])
  }
  drawCurveDiagram(lz, "t [s]", "r²φ̇", 1.0, 1.0, ExtGreen, axis, tp, tm, "Noether invariant", xStart = size.width * 0.54f, width = size.width * 0.42f)
}

private fun DrawScope.drawRigidBody(p: ExtendedVisualPayload.RigidBodyVisual, frac: Double, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val states = p.eval.trajectory.states
  val s = states[(frac * (states.size - 1)).toInt().coerceIn(0, states.lastIndex)]
  val cx = size.width * 0.28f
  val cy = size.height * 0.52f
  val sc = min(size.width * 0.16f, size.height * 0.28f)
  val corners = listOf(
    Vec3(-0.6, -1.0, -0.4), Vec3(0.6, -1.0, -0.4), Vec3(0.6, 1.0, -0.4), Vec3(-0.6, 1.0, -0.4),
    Vec3(-0.6, -1.0, 0.4), Vec3(0.6, -1.0, 0.4), Vec3(0.6, 1.0, 0.4), Vec3(-0.6, 1.0, 0.4),
  ).map { s.bodyToWorld(it) }.map { Offset(cx + (it.x + it.z * 0.35).toFloat() * sc, cy - (it.y + it.z * 0.2).toFloat() * sc) }
  val edges = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0, 4 to 5, 5 to 6, 6 to 7, 7 to 4, 0 to 4, 1 to 5, 2 to 6, 3 to 7)
  edges.forEach { (a, b) -> drawLine(accent, corners[a], corners[b], 2f) }
  val wx = states.map { it.timeS to it.omegaBodyRadPerS.x }
  val wy = states.map { it.timeS to it.omegaBodyRadPerS.y }
  drawDualTrace(wx, wy, size.width * 0.50f, 30f, size.width * 0.46f, size.height - 62f, frac, ExtCyan, ExtPink, axis, tm, "ω_x cyan · ω_y pink [rad/s]")
  extTag(tm, "3D Quaternion Box", Offset(14f, 12f), tp)
}

private fun DrawScope.drawCurveDiagram(
  points: List<Pair<Double, Double>>,
  xLabel: String,
  yLabel: String,
  xScale: Double,
  yScale: Double,
  color: Color,
  axis: Color,
  tp: Color,
  tm: TextMeasurer,
  title: String,
  xStart: Float = 42f,
  width: Float = size.width - 68f,
) {
  if (points.size < 2) return
  val gy = 30f
  val gh = size.height - 62f
  drawRect(axis.copy(alpha = 0.08f), Offset(xStart, gy), Size(width, gh))
  drawRect(axis.copy(alpha = 0.45f), Offset(xStart, gy), Size(width, gh), style = Stroke(1.1f))
  val xs = points.map { it.first * xScale }
  val ys = points.map { it.second * yScale }
  val minX = xs.minOrNull() ?: 0.0
  val maxX = (xs.maxOrNull() ?: 1.0).let { if (it <= minX) minX + 1.0 else it }
  val minY = ys.minOrNull() ?: 0.0
  val maxY = (ys.maxOrNull() ?: 1.0).let { if (it <= minY) minY + 1.0 else it }
  val path = Path()
  points.indices.forEach { i ->
    val px = xStart + ((xs[i] - minX) / (maxX - minX)).toFloat() * width
    val py = (gy + gh) - ((ys[i] - minY) / (maxY - minY)).toFloat() * gh
    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
  }
  drawPath(path, color, style = Stroke(2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
  extTag(tm, title, Offset(xStart + 4f, gy - 16f), tp, 9.5f)
  extTag(tm, "$xLabel · $yLabel", Offset(xStart + 4f, gy + gh + 4f), axis, 8.5f)
}

private fun DrawScope.drawDualTrace(
  c1: List<Pair<Double, Double>>,
  c2: List<Pair<Double, Double>>,
  gx: Float,
  gy: Float,
  gw: Float,
  gh: Float,
  probeFrac: Double,
  col1: Color,
  col2: Color,
  axis: Color,
  tm: TextMeasurer,
  title: String,
) {
  if (c1.size < 2) return
  drawRect(axis.copy(alpha = 0.08f), Offset(gx, gy), Size(gw, gh))
  drawRect(axis.copy(alpha = 0.45f), Offset(gx, gy), Size(gw, gh), style = Stroke(1.1f))
  val allY = (c1.map { it.second } + c2.map { it.second })
  val minX = c1.minOf { it.first }
  val maxX = c1.maxOf { it.first }.let { if (it <= minX) minX + 1.0 else it }
  val minY = allY.minOrNull() ?: -1.0
  val maxY = (allY.maxOrNull() ?: 1.0).let { if (it <= minY) minY + 1.0 else it }
  fun build(c: List<Pair<Double, Double>>): Path = Path().apply {
    c.forEachIndexed { i, (x, y) ->
      val px = gx + ((x - minX) / (maxX - minX)).toFloat() * gw
      val py = (gy + gh) - ((y - minY) / (maxY - minY)).toFloat() * gh
      if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
  }
  drawPath(build(c1), col1, style = Stroke(2.2f))
  drawPath(build(c2), col2, style = Stroke(1.8f, pathEffect = ExtDash))
  val px = gx + probeFrac.toFloat().coerceIn(0f, 1f) * gw
  drawLine(ExtAmber.copy(alpha = 0.7f), Offset(px, gy), Offset(px, gy + gh), 1.4f)
  extTag(tm, title, Offset(gx + 4f, gy - 15f), axis, 8.8f)
}
