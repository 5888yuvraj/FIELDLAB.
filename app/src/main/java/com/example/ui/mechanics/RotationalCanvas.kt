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
import androidx.compose.ui.geometry.CornerRadius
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
import com.example.physics.mechanics.InertiaShapePreset
import com.example.ui.designsystem.LabTokens
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private val RotDash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
private val RotLightDash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
private val RotGreen = Color(0xFF34D399)
private val RotAmber = Color(0xFFF59E0B)
private val RotCyan = Color(0xFF38BDF8)
private val RotPink = Color(0xFFF472B6)
private val RotViolet = Color(0xFFA78BFA)

/**
 * Precision dark-instrument Canvas renderer for `M56–M58` and `M-D` Rotational Mechanics (`M59–M75`).
 * Renders strictly from [RotationalLabSnapshot] with zero duplicated physics formulas.
 */
@Composable
fun RotationalStageCanvas(
  mode: MechanicsMode,
  snapshot: MechanicsDisplaySnapshot,
  accentColor: Color,
  contentDescription: String,
  playbackProbeFrac: Float? = null,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val textMeasurer = rememberTextMeasurer()

  if (snapshot.errorMessage != null) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(colors.surfaceContainer.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
        .border(1.dp, colors.error.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
        .padding(16.dp)
        .testTag("rotational_error_panel"),
      contentAlignment = Alignment.Center,
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("INVALID INPUT", style = LabTokens.typography.label, color = colors.error)
        Text(
          text = snapshot.errorMessage,
          style = LabTokens.typography.bodySecondary,
          color = colors.textSecondary,
        )
      }
    }
    return
  }

  val rot = snapshot.rotational ?: return
  val gridColor = colors.borderSubtle.copy(alpha = 0.42f)
  val axisColor = colors.textMuted.copy(alpha = 0.72f)
  val textPrimary = colors.textPrimary

  Box(modifier = modifier.fillMaxSize()) {
    Canvas(
      modifier = Modifier
        .fillMaxSize()
        .semantics { this.contentDescription = contentDescription }
        .testTag("rotational_stage_canvas"),
    ) {
      drawRotGrid(gridColor)
      val p = rot.payload
      val liveFrac = playbackProbeFrac?.toDouble()?.coerceIn(0.0, 1.0)
      when (p) {
        is RotationalVisualPayload.Collision2DDiagram ->
          drawCollision2D(p.copy(probeFrac = liveFrac ?: p.probeFrac), accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.RecoilDiagram ->
          drawRecoil(p.copy(probeFrac = liveFrac ?: p.probeFrac), accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.CentreOfMassDiagram ->
          drawCentreOfMass(p, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.AngularMotionDiagram ->
          drawAngularMotion(p, liveFrac, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.TorqueVectorDiagram ->
          drawTorqueVector(p, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.InertiaShapeDiagram ->
          drawInertiaShape(p, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.AngularMomentumVectorDiagram ->
          drawAngularMomentum(p, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.AngularConservationDiagram ->
          drawAngularConservation(p, liveFrac, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.RotationalEnergyDiagram ->
          drawRotationalEnergy(p, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.RotationalWorkPowerDiagram ->
          drawRotationalWorkPower(p, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.RollingInclineDiagram ->
          drawRollingIncline(p.copy(progressFrac = liveFrac ?: p.progressFrac), accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.RollingSlipDiagram ->
          drawRollingSlip(p, liveFrac, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.EquilibriumDiagram ->
          drawEquilibrium(p, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.ParallelAxisDiagram ->
          drawParallelAxis(p, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.PerpendicularAxisDiagram ->
          drawPerpendicularAxis(p, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.GyroscopeDiagram ->
          drawGyroscope(p, liveFrac, accentColor, axisColor, textPrimary, textMeasurer)
        is RotationalVisualPayload.SymmetricTopDiagram ->
          drawSymmetricTop(p, liveFrac, accentColor, axisColor, textPrimary, textMeasurer)
      }
    }

    rot.stageBadgeLabel?.let { badge ->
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
          .testTag("rotational_stage_badge_${mode.curriculumId.lowercase()}"),
      )
    }
  }
}

private fun DrawScope.drawRotGrid(color: Color) {
  val step = 36f
  var x = step
  while (x < size.width) {
    drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
    x += step
  }
  var y = step
  while (y < size.height) {
    drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
    y += step
  }
}

private fun DrawScope.drawRotArrow(start: Offset, end: Offset, color: Color, width: Float = 4f) {
  drawLine(color, start, end, strokeWidth = width, cap = StrokeCap.Round)
  val dx = end.x - start.x
  val dy = end.y - start.y
  val len = hypot(dx, dy)
  if (len < 6f) return
  val ux = dx / len
  val uy = dy / len
  val head = min(13f, len * 0.35f)
  val p1 = Offset(end.x - head * ux + head * 0.45f * uy, end.y - head * uy - head * 0.45f * ux)
  val p2 = Offset(end.x - head * ux - head * 0.45f * uy, end.y - head * uy + head * 0.45f * ux)
  drawLine(color, end, p1, strokeWidth = width, cap = StrokeCap.Round)
  drawLine(color, end, p2, strokeWidth = width, cap = StrokeCap.Round)
}

private fun DrawScope.drawTag(tm: TextMeasurer, text: String, pos: Offset, color: Color, sp: Float = 10.5f) {
  val style = TextStyle(color = color, fontSize = sp.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
  val res = tm.measure(text, style)
  val cx = pos.x.coerceIn(4f, max(4f, size.width - res.size.width - 4f))
  val cy = pos.y.coerceIn(4f, max(4f, size.height - res.size.height - 4f))
  drawText(res, topLeft = Offset(cx, cy))
}

private fun DrawScope.drawCollision2D(
  p: RotationalVisualPayload.Collision2DDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val cx = size.width * 0.5f
  val cy = size.height * 0.5f
  val scale = min(size.width, size.height) * 0.17f
  val r1Px = (p.radius1M * scale).toFloat().coerceIn(14f, 34f)
  val r2Px = (p.radius2M * scale).toFloat().coerceIn(14f, 34f)
  val bPx = (p.impactParameterM * scale).toFloat()

  drawLine(axis.copy(alpha = 0.4f), Offset(18f, cy), Offset(size.width - 18f, cy), 1.5f, pathEffect = RotLightDash)
  val c2 = Offset(cx + 12f, cy)
  val impactOffset = p.probeFrac
  val before = impactOffset < 0.5
  val tau = if (before) (impactOffset - 0.5) * 2.0 else (impactOffset - 0.5) * 2.0
  val pos1 = if (before) {
    Offset(c2.x - (r1Px + r2Px) + (p.v1BeforeX * tau * 18.0).toFloat(), c2.y - bPx)
  } else {
    Offset(c2.x - (r1Px + r2Px) * p.normalX.toFloat() + (p.v1AfterX * tau * 18.0).toFloat(), c2.y - bPx + (p.v1AfterY * tau * 18.0).toFloat())
  }
  val pos2 = if (before) {
    Offset(c2.x + (p.v2BeforeX * tau * 18.0).toFloat(), c2.y + (p.v2BeforeY * tau * 18.0).toFloat())
  } else {
    Offset(c2.x + (p.v2AfterX * tau * 18.0).toFloat(), c2.y + (p.v2AfterY * tau * 18.0).toFloat())
  }

  // Contact normal through target
  val nLen = 58f
  drawLine(
    RotAmber.copy(alpha = 0.7f),
    Offset(c2.x - p.normalX.toFloat() * nLen, c2.y - p.normalY.toFloat() * nLen),
    Offset(c2.x + p.normalX.toFloat() * nLen, c2.y + p.normalY.toFloat() * nLen),
    2f,
    pathEffect = RotDash,
  )
  // Impact parameter marker
  drawLine(RotPink, Offset(c2.x - r1Px - r2Px - 14f, c2.y), Offset(c2.x - r1Px - r2Px - 14f, c2.y - bPx), 2.5f)
  drawTag(tm, "b=${String.format(Locale.US, "%.2f", p.impactParameterM)}m", Offset(16f, cy - bPx - 18f), RotPink)

  // Ghost contact circles
  drawCircle(accent.copy(alpha = 0.25f), r1Px, Offset(c2.x - p.normalX.toFloat() * (r1Px + r2Px), c2.y - p.normalY.toFloat() * (r1Px + r2Px)), style = Stroke(1.5f, pathEffect = RotLightDash))

  // Animated bodies + vectors
  drawCircle(accent.copy(alpha = 0.28f), r1Px, pos1)
  drawCircle(accent, r1Px, pos1, style = Stroke(2.5f))
  drawCircle(RotCyan.copy(alpha = 0.25f), r2Px, pos2)
  drawCircle(RotCyan, r2Px, pos2, style = Stroke(2.5f))

  val vScale = 12f
  drawRotArrow(pos1, Offset(pos1.x + (if (before) p.v1BeforeX else p.v1AfterX).toFloat() * vScale, pos1.y + (if (before) p.v1BeforeY else p.v1AfterY).toFloat() * vScale), accent)
  drawRotArrow(pos2, Offset(pos2.x + (if (before) p.v2BeforeX else p.v2AfterX).toFloat() * vScale, pos2.y + (if (before) p.v2BeforeY else p.v2AfterY).toFloat() * vScale), RotCyan)
  drawTag(tm, if (before) "PRE-IMPACT" else "POST-IMPACT", Offset(16f, 14f), textPrimary)
  drawTag(tm, "n̂ normal  ·  smooth XY plane", Offset(16f, size.height - 22f), RotAmber, 9.5f)
}

private fun DrawScope.drawRecoil(
  p: RotationalVisualPayload.RecoilDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val cx = size.width * 0.48f
  val cy = size.height * 0.48f
  val t = p.probeFrac.toFloat()
  val disp = 16f * t
  val p1 = Offset(cx + p.v1AfterX.toFloat() * disp, cy - p.v1AfterY.toFloat() * disp)
  val p2 = Offset(cx + p.v2AfterX.toFloat() * disp, cy - p.v2AfterY.toFloat() * disp)
  val r1 = (12f + p.m1Kg.toFloat() * 1.6f).coerceIn(14f, 32f)
  val r2 = (12f + p.m2Kg.toFloat() * 1.6f).coerceIn(14f, 32f)

  // Parent center ghost
  drawCircle(axis.copy(alpha = 0.45f), 22f, Offset(cx, cy), style = Stroke(2f, pathEffect = RotDash))
  // Explosion burst ring
  if (t > 0.02f) {
    drawCircle(RotAmber.copy(alpha = (1f - t).coerceIn(0.15f, 0.7f)), 16f + t * 50f, Offset(cx, cy), style = Stroke(2f))
  }
  drawLine(axis.copy(alpha = 0.5f), p1, p2, 1.5f, pathEffect = RotLightDash)

  drawCircle(accent.copy(alpha = 0.3f), r1, p1)
  drawCircle(accent, r1, p1, style = Stroke(2.5f))
  drawCircle(RotCyan.copy(alpha = 0.3f), r2, p2)
  drawCircle(RotCyan, r2, p2, style = Stroke(2.5f))

  val vScale = 12f
  drawRotArrow(p1, Offset(p1.x + p.v1AfterX.toFloat() * vScale, p1.y - p.v1AfterY.toFloat() * vScale), accent)
  drawRotArrow(p2, Offset(p2.x + p.v2AfterX.toFloat() * vScale, p2.y - p.v2AfterY.toFloat() * vScale), RotCyan)
  drawTag(tm, "m₁", Offset(p1.x - 8f, p1.y - 8f), textPrimary)
  drawTag(tm, "m₂", Offset(p2.x - 8f, p2.y - 8f), textPrimary)
  drawTag(tm, "Q = ${String.format(Locale.US, "%.1f", p.releasedEnergyJ)} J", Offset(16f, 14f), RotAmber)
  drawTag(tm, "p_before = (${String.format(Locale.US, "%.1f", p.pBeforeX)}, ${String.format(Locale.US, "%.1f", p.pBeforeY)})  ·  p_after = (${String.format(Locale.US, "%.1f", p.pAfterX)}, ${String.format(Locale.US, "%.1f", p.pAfterY)})", Offset(16f, size.height - 22f), RotGreen, 9.5f)
}

private fun DrawScope.drawCentreOfMass(
  p: RotationalVisualPayload.CentreOfMassDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val cx = size.width * 0.5f
  val cy = size.height * 0.52f
  val sx = size.width / 10f
  val sy = size.height / 7.5f
  val toScreen = { x: Double, y: Double -> Offset(cx + (x * sx).toFloat(), cy - (y * sy).toFloat()) }

  drawLine(axis.copy(alpha = 0.5f), Offset(20f, cy), Offset(size.width - 20f, cy), 1.5f)
  drawLine(axis.copy(alpha = 0.5f), Offset(cx, 20f), Offset(cx, size.height - 20f), 1.5f)

  val comPt = toScreen(p.comX, p.comY)
  if (p.isComposite && p.bodies.size == 2) {
    drawLine(axis.copy(alpha = 0.65f), toScreen(p.bodies[0].x, p.bodies[0].y), toScreen(p.bodies[1].x, p.bodies[1].y), 6f)
  }
  p.bodies.forEach { b ->
    val pt = toScreen(b.x, b.y)
    drawLine(axis.copy(alpha = 0.35f), pt, comPt, 1.5f, pathEffect = RotLightDash)
    val rad = (10f + b.massKg.toFloat() * 1.4f).coerceIn(12f, 28f)
    drawCircle(RotCyan.copy(alpha = 0.28f), rad, pt)
    drawCircle(RotCyan, rad, pt, style = Stroke(2.2f))
    drawTag(tm, "${b.label} (${String.format(Locale.US, "%.1f", b.massKg)}kg)", Offset(pt.x - 16f, pt.y - rad - 16f), textPrimary, 9.5f)
  }
  // Marked Centre of Mass crosshair
  drawCircle(RotAmber.copy(alpha = 0.25f), 16f, comPt)
  drawCircle(RotAmber, 11f, comPt, style = Stroke(2.5f))
  drawLine(RotAmber, Offset(comPt.x - 16f, comPt.y), Offset(comPt.x + 16f, comPt.y), 2f)
  drawLine(RotAmber, Offset(comPt.x, comPt.y - 16f), Offset(comPt.x, comPt.y + 16f), 2f)
  drawTag(tm, "COM", Offset(comPt.x + 14f, comPt.y - 20f), RotAmber)

  if (abs(p.extForceX) > 0.2) {
    val fLen = (p.extForceX * 2.0).toFloat().coerceIn(-70f, 70f)
    drawRotArrow(comPt, Offset(comPt.x + fLen, comPt.y), accent, 4f)
    drawTag(tm, "a_cm=${String.format(Locale.US, "%.2f", p.aComX)} m/s²", Offset(16f, 14f), accent)
  }
}

private fun DrawScope.drawAngularMotion(
  p: RotationalVisualPayload.AngularMotionDiagram,
  liveFrac: Double?,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  // Left: rotating disk dial; Right: θ(t), ω(t), α(t) mini-plot
  val dialCx = size.width * 0.28f
  val dialCy = size.height * 0.52f
  val rad = min(size.width * 0.2f, size.height * 0.34f)
  val curCurve = when (p.focusMode) {
    MechanicsMode.ANGULAR_DISPLACEMENT -> p.curveTheta
    MechanicsMode.ANGULAR_VELOCITY -> p.curveOmega
    else -> p.curveAlpha
  }
  val frac = (liveFrac ?: if (p.durationS > 0.0) p.tProbeS / p.durationS else 0.0).coerceIn(0.0, 1.0)
  val idx = (frac * (p.curveTheta.size - 1)).toInt().coerceIn(0, max(0, p.curveTheta.lastIndex))
  val thetaNow = p.curveTheta.getOrNull(idx)?.y ?: p.thetaRad
  val omegaNow = p.curveOmega.getOrNull(idx)?.y ?: p.omegaRadPerS

  drawCircle(accent.copy(alpha = 0.14f), rad, Offset(dialCx, dialCy))
  drawCircle(axis, rad, Offset(dialCx, dialCy), style = Stroke(2.2f))
  val rim = Offset(dialCx + rad * cos(thetaNow).toFloat(), dialCy - rad * sin(thetaNow).toFloat())
  drawLine(accent, Offset(dialCx, dialCy), rim, 3.5f, cap = StrokeCap.Round)
  drawCircle(RotAmber, 7f, rim)
  // Tangent velocity vector
  val vLen = (omegaNow * 8.0).toFloat().coerceIn(-45f, 45f)
  val tx = -sin(thetaNow).toFloat() * vLen
  val ty = -cos(thetaNow).toFloat() * vLen
  drawRotArrow(rim, Offset(rim.x + tx, rim.y + ty), RotCyan, 3f)
  drawTag(tm, "θ=${String.format(Locale.US, "%.2f", thetaNow)} rad", Offset(14f, 14f), accent)
  drawTag(tm, "ω=${String.format(Locale.US, "%.2f", omegaNow)} rad/s", Offset(14f, size.height - 22f), RotCyan)

  // Right graph
  val gx = size.width * 0.52f
  val gy = 28f
  val gw = size.width * 0.44f
  val gh = size.height - 56f
  drawMiniCurve(curCurve, gx, gy, gw, gh, frac, accent, axis, tm, when (p.focusMode) {
    MechanicsMode.ANGULAR_DISPLACEMENT -> "θ(t) [rad]"
    MechanicsMode.ANGULAR_VELOCITY -> "ω(t) [rad/s]"
    else -> "α(t) [rad/s²]"
  })
}

private fun DrawScope.drawTorqueVector(
  p: RotationalVisualPayload.TorqueVectorDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val ox = size.width * 0.24f
  val oy = size.height * 0.58f
  val rPx = (p.leverArmM * (size.width * 0.12f)).toFloat().coerceIn(48f, size.width * 0.45f)
  val tip = Offset(ox + rPx, oy)

  // Lever arm
  drawLine(textPrimary, Offset(ox, oy), tip, 5f, cap = StrokeCap.Round)
  drawCircle(RotAmber, 8f, Offset(ox, oy))
  drawTag(tm, "Pivot", Offset(ox - 16f, oy + 12f), RotAmber, 9.5f)
  drawTag(tm, "r = ${String.format(Locale.US, "%.2f", p.leverArmM)} m", Offset((ox + tip.x) * 0.5f - 26f, oy + 12f), textPrimary, 9.5f)

  // Force vector
  val fLen = (p.forceN * 1.6f).toFloat().coerceIn(28f, 92f)
  val fEnd = Offset(tip.x + fLen * cos(p.angleRad).toFloat(), tip.y - fLen * sin(p.angleRad).toFloat())
  drawRotArrow(tip, fEnd, accent, 4f)
  drawTag(tm, "F", Offset(fEnd.x + 6f, fEnd.y - 12f), accent)

  // Perpendicular line of action cue
  val perpPt = Offset(ox + rPx * cos(p.angleRad).toFloat() * cos(p.angleRad).toFloat(), oy)
  drawLine(RotCyan.copy(alpha = 0.6f), tip, Offset(tip.x, oy - fLen * sin(p.angleRad).toFloat()), 2f, pathEffect = RotDash)
  drawTag(tm, "r_⊥ = ${String.format(Locale.US, "%.2f", p.perpLeverArmM)} m", Offset(16f, 14f), RotCyan)

  // Signed torque indicator (⊙ CCW or ⊗ CW)
  val symPos = Offset(size.width * 0.80f, size.height * 0.28f)
  val tColor = if (p.signedTorqueZNm >= 0.0) RotGreen else RotPink
  drawCircle(tColor, 20f, symPos, style = Stroke(2.5f))
  if (p.signedTorqueZNm >= 0.0) {
    drawCircle(tColor, 5f, symPos)
    drawTag(tm, "⊙ +τ (CCW)", Offset(symPos.x - 36f, symPos.y + 26f), tColor, 9.5f)
  } else {
    drawLine(tColor, Offset(symPos.x - 10f, symPos.y - 10f), Offset(symPos.x + 10f, symPos.y + 10f), 2.5f)
    drawLine(tColor, Offset(symPos.x + 10f, symPos.y - 10f), Offset(symPos.x - 10f, symPos.y + 10f), 2.5f)
    drawTag(tm, "⊗ −τ (CW)", Offset(symPos.x - 32f, symPos.y + 26f), tColor, 9.5f)
  }
  p.angularImpulseZNmS?.let { j ->
    drawTag(tm, "J_ang = ${String.format(Locale.US, "%.2f", j)} N·m·s", Offset(16f, size.height - 22f), RotAmber)
  }
  drawLine(axis.copy(alpha = 0.25f), Offset(16f, oy), Offset(size.width - 16f, oy), 1f, pathEffect = RotLightDash)
}

private fun DrawScope.drawInertiaShape(
  p: RotationalVisualPayload.InertiaShapeDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val cx = size.width * 0.42f
  val cy = size.height * 0.52f
  val rad = min(size.width, size.height) * 0.28f

  // Central Z spin axis
  drawLine(RotAmber, Offset(cx, 24f), Offset(cx, size.height - 24f), 2f, pathEffect = RotDash)
  drawTag(tm, "Z axis", Offset(cx + 6f, 18f), RotAmber, 9.5f)

  when (p.preset) {
    InertiaShapePreset.SOLID_SPHERE, InertiaShapePreset.THIN_DISK, InertiaShapePreset.SOLID_CYLINDER -> {
      drawCircle(accent.copy(alpha = 0.22f), rad, Offset(cx, cy))
      drawCircle(accent, rad, Offset(cx, cy), style = Stroke(2.5f))
    }
    InertiaShapePreset.HOLLOW_SPHERE, InertiaShapePreset.HOLLOW_CYLINDER_HOOP -> {
      drawCircle(accent, rad, Offset(cx, cy), style = Stroke(7f))
    }
    InertiaShapePreset.ANNULAR_CYLINDER -> {
      val ir = (p.innerRadiusM / p.radiusM.coerceAtLeast(0.05)).toFloat().coerceIn(0.15f, 0.85f) * rad
      drawCircle(accent.copy(alpha = 0.24f), rad, Offset(cx, cy))
      drawCircle(accent, rad, Offset(cx, cy), style = Stroke(2.5f))
      drawCircle(Color(0xFF0A0F1A), ir, Offset(cx, cy))
      drawCircle(accent, ir, Offset(cx, cy), style = Stroke(2f))
    }
    InertiaShapePreset.SOLID_BOX, InertiaShapePreset.THIN_PLATE -> {
      drawRoundRect(accent.copy(alpha = 0.22f), Offset(cx - rad * 1.1f, cy - rad * 0.65f), Size(rad * 2.2f, rad * 1.3f), CornerRadius(6f))
      drawRoundRect(accent, Offset(cx - rad * 1.1f, cy - rad * 0.65f), Size(rad * 2.2f, rad * 1.3f), CornerRadius(6f), style = Stroke(2.5f))
    }
    InertiaShapePreset.THIN_ROD -> {
      drawLine(accent, Offset(cx, cy - rad * 1.05f), Offset(cx, cy + rad * 1.05f), 8f, cap = StrokeCap.Round)
    }
  }

  // Radius of gyration ring k
  val kFrac = if (p.radiusM > 0.05) (p.radiusOfGyrationM / p.radiusM).toFloat().coerceIn(0.0f, 1.3f) else 0f
  if (kFrac > 0.03f) {
    drawCircle(RotCyan, rad * kFrac, Offset(cx, cy), style = Stroke(2.5f, pathEffect = RotDash))
    drawTag(tm, "k = ${String.format(Locale.US, "%.2f", p.radiusOfGyrationM)} m", Offset(cx + rad * kFrac * 0.65f + 6f, cy - 16f), RotCyan, 9.5f)
  }

  // Principal moments bar chart on right
  val bx = size.width * 0.74f
  val maxI = max(1e-3, max(p.principalX, max(p.principalY, p.principalZ)))
  val bars = listOf("I_x" to p.principalX, "I_y" to p.principalY, "I_z" to p.principalZ)
  bars.forEachIndexed { idx, (label, valI) ->
    val y = size.height * 0.30f + idx * 42f
    val w = (valI / maxI).toFloat().coerceIn(0.02f, 1f) * (size.width * 0.2f)
    drawRect(axis.copy(alpha = 0.2f), Offset(bx, y), Size(size.width * 0.2f, 16f))
    drawRect(if (idx == 2) accent else RotCyan, Offset(bx, y), Size(w, 16f))
    drawTag(tm, "$label ${String.format(Locale.US, "%.2f", valI)}", Offset(bx, y - 14f), textPrimary, 9.5f)
  }
  if (!p.isSpd) {
    drawTag(tm, "PSD (I_z = 0, non-SPD)", Offset(14f, size.height - 22f), RotAmber, 9.5f)
  }
}

private fun DrawScope.drawAngularMomentum(
  p: RotationalVisualPayload.AngularMomentumVectorDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val cx = size.width * 0.42f
  val cy = size.height * 0.54f
  val rad = min(size.width, size.height) * 0.28f

  drawCircle(axis.copy(alpha = 0.5f), rad, Offset(cx, cy), style = Stroke(1.8f, pathEffect = RotLightDash))
  if (p.isParticleMode) {
    val p1 = Offset(cx + rad, cy)
    val p2 = Offset(cx - rad, cy)
    drawLine(axis, p1, p2, 2f)
    drawCircle(accent, 11f, p1)
    drawCircle(RotCyan, 11f, p2)
    val vScale = 9f
    drawRotArrow(p1, Offset(p1.x + p.vX.toFloat() * vScale, p1.y - p.vY.toFloat() * vScale), accent, 3.5f)
    drawRotArrow(p2, Offset(p2.x - p.vX.toFloat() * vScale, p2.y + p.vY.toFloat() * vScale), RotCyan, 3.5f)
    drawTag(tm, "v₁", Offset(p1.x + 12f, p1.y - p.vY.toFloat() * vScale * 0.6f), accent)
  } else {
    drawCircle(accent.copy(alpha = 0.2f), rad, Offset(cx, cy))
    drawCircle(accent, rad, Offset(cx, cy), style = Stroke(3f))
    drawTag(tm, "ω=${String.format(Locale.US, "%.1f", p.omegaZ)} rad/s", Offset(cx - 32f, cy - 8f), textPrimary, 9.5f)
  }
  // L vector out/into plane indicator
  val lx = size.width * 0.78f
  val ly = size.height * 0.46f
  val lCol = if (p.lZ >= 0.0) RotGreen else RotPink
  drawCircle(lCol.copy(alpha = 0.2f), 26f, Offset(lx, ly))
  drawCircle(lCol, 26f, Offset(lx, ly), style = Stroke(2.5f))
  if (p.lZ >= 0.0) drawCircle(lCol, 6f, Offset(lx, ly)) else {
    drawLine(lCol, Offset(lx - 10f, ly - 10f), Offset(lx + 10f, ly + 10f), 2.5f)
    drawLine(lCol, Offset(lx + 10f, ly - 10f), Offset(lx - 10f, ly + 10f), 2.5f)
  }
  drawTag(tm, "L_z = ${String.format(Locale.US, "%.1f", p.lZ)}", Offset(lx - 34f, ly + 32f), lCol, 9.5f)
}

private fun DrawScope.drawAngularConservation(
  p: RotationalVisualPayload.AngularConservationDiagram,
  liveFrac: Double?,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val frac = (liveFrac ?: p.probeFrac).coerceIn(0.0, 1.0)
  // Left: L_world fixed arrow vs L_probe
  val cx = size.width * 0.25f
  val cy = size.height * 0.52f
  val maxR = min(size.width * 0.19f, size.height * 0.30f)
  val scale = if (p.lMag0 > 1e-6) maxR / p.lMag0.toFloat() else 1f
  drawCircle(axis.copy(alpha = 0.35f), maxR, Offset(cx, cy), style = Stroke(1.5f, pathEffect = RotLightDash))
  drawRotArrow(Offset(cx, cy), Offset(cx + p.lx0.toFloat() * scale, cy - p.lz0.toFloat() * scale), RotGreen, 4f)
  drawRotArrow(Offset(cx, cy), Offset(cx + p.probeLx.toFloat() * scale, cy - p.probeLz.toFloat() * scale), accent, 2.5f)
  drawTag(tm, "L_world fixed", Offset(14f, 14f), RotGreen, 9.5f)
  drawTag(tm, if (p.isConserved) "CONSERVED" else "DRIFT", Offset(14f, size.height - 22f), if (p.isConserved) RotGreen else RotAmber, 9.5f)

  // Right: drift plot
  drawMiniCurve(p.driftCurve, size.width * 0.48f, 28f, size.width * 0.48f, size.height - 56f, frac, accent, axis, tm, "|L(t) − L₀| drift")
}

private fun DrawScope.drawRotationalEnergy(
  p: RotationalVisualPayload.RotationalEnergyDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val maxE = max(1e-3, p.kTotalJ)
  val padX = 36f
  val barMaxW = size.width - 140f
  val rows = listOf(
    Triple("K_rot", p.kRotJ, accent),
    Triple("K_trans", p.kTransJ, RotCyan),
    Triple("K_total", p.kTotalJ, RotGreen),
  )
  rows.forEachIndexed { idx, (label, v, col) ->
    val y = size.height * 0.24f + idx * 54f
    val w = (v / maxE).toFloat().coerceIn(0f, 1f) * barMaxW
    drawRoundRect(axis.copy(alpha = 0.2f), Offset(padX + 68f, y), Size(barMaxW, 24f), CornerRadius(5f))
    drawRoundRect(col.copy(alpha = 0.85f), Offset(padX + 68f, y), Size(w, 24f), CornerRadius(5f))
    drawTag(tm, label, Offset(padX - 10f, y + 4f), textPrimary)
    drawTag(tm, "${String.format(Locale.US, "%.1f", v)} J", Offset(padX + 74f + w.coerceAtMost(barMaxW - 54f), y + 4f), textPrimary, 9.5f)
  }
  drawTag(tm, "Rotational share: ${String.format(Locale.US, "%.1f", p.rotFraction * 100.0)}%  ·  ${p.preset.label}", Offset(padX - 10f, size.height - 26f), accent, 9.5f)
}

private fun DrawScope.drawRotationalWorkPower(
  p: RotationalVisualPayload.RotationalWorkPowerDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  drawMiniCurve(p.torqueCurve, 28f, 28f, size.width - 56f, size.height - 70f, 1.0, accent, axis, tm, "τ(θ) [N·m]  ·  Area = W")
  drawTag(tm, "W = ${String.format(Locale.US, "%.2f", p.workJ)} J  ·  P_inst = ${String.format(Locale.US, "%.2f", p.instPowerW)} W  ·  P_avg = ${String.format(Locale.US, "%.2f", p.avgPowerW)} W", Offset(24f, size.height - 26f), textPrimary, 9.5f)
}

private fun DrawScope.drawRollingIncline(
  p: RotationalVisualPayload.RollingInclineDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val start = Offset(42f, 44f)
  val end = Offset(size.width - 56f, size.height - 46f)
  val dx = end.x - start.x
  val dy = dx * kotlin.math.tan(p.angleRad).toFloat().coerceIn(0.15f, 0.72f)
  val slopeEnd = Offset(end.x, (start.y + dy).coerceAtMost(size.height - 32f))

  // Wedge triangle
  val wedge = Path().apply {
    moveTo(start.x, start.y)
    lineTo(slopeEnd.x, slopeEnd.y)
    lineTo(start.x, slopeEnd.y)
    close()
  }
  drawPath(wedge, axis.copy(alpha = 0.16f))
  drawLine(textPrimary, start, slopeEnd, 3f)

  val len = hypot(slopeEnd.x - start.x, slopeEnd.y - start.y)
  val ux = (slopeEnd.x - start.x) / len
  val uy = (slopeEnd.y - start.y) / len
  val nx = uy
  val ny = -ux
  val rPx = 22f
  val posOnSlope = Offset(start.x + (slopeEnd.x - start.x) * p.progressFrac.toFloat(), start.y + (slopeEnd.y - start.y) * p.progressFrac.toFloat())
  val center = Offset(posOnSlope.x + nx * rPx, posOnSlope.y + ny * rPx)

  val col = if (p.pureRolling) accent else RotAmber
  drawCircle(col.copy(alpha = 0.25f), rPx, center)
  drawCircle(col, rPx, center, style = Stroke(2.8f))
  val spinAngle = p.progressFrac * p.travelDistanceM / p.radiusM.coerceAtLeast(0.05)
  val spoke = Offset(center.x + rPx * cos(spinAngle).toFloat(), center.y + rPx * sin(spinAngle).toFloat())
  drawLine(col, center, spoke, 2.5f)
  drawCircle(RotGreen, 4.5f, posOnSlope)
  drawTag(tm, if (p.pureRolling) "v = ωR (PURE ROLL)" else "FRICTION EXCEEDED", Offset(16f, 14f), col, 10f)
  drawTag(tm, "c=${String.format(Locale.US, "%.2f", p.shapeFactorC)}  ·  K_t=${String.format(Locale.US, "%.1f", p.kTransJ)}J  K_r=${String.format(Locale.US, "%.1f", p.kRotJ)}J", Offset(16f, size.height - 20f), textPrimary, 9.5f)
}

private fun DrawScope.drawRollingSlip(
  p: RotationalVisualPayload.RollingSlipDiagram,
  liveFrac: Double?,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val frac = (liveFrac ?: 0.5).coerceIn(0.0, 1.0)
  val slipCurve = p.samples.map { RotPlotPoint(it.timeS, it.slipSpeedMPerS) }
  drawMiniCurve(slipCurve, 28f, 28f, size.width - 56f, size.height - 72f, frac, if (p.isSlipping) RotAmber else RotGreen, axis, tm, "Slip speed v − ωR [m/s]")
  val status = if (p.isIncline) {
    if (p.isSlipping) "SLIPPING INCLINE" else "PURE ROLLING"
  } else {
    "TRANSITION t=${String.format(Locale.US, "%.2f", p.transitionTimeS ?: 0.0)}s"
  }
  drawTag(tm, "$status  ·  E_lost=${String.format(Locale.US, "%.2f", p.eLostJ)} J", Offset(22f, size.height - 24f), textPrimary, 9.5f)
}

private fun DrawScope.drawEquilibrium(
  p: RotationalVisualPayload.EquilibriumDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val leftX = 48f
  val rightX = size.width - 48f
  val beamY = size.height * 0.54f
  val spanPx = rightX - leftX

  drawRoundRect(axis.copy(alpha = 0.35f), Offset(leftX, beamY - 6f), Size(spanPx, 12f), CornerRadius(4f))
  if (p.isBeam) {
    // Support triangles
    drawTriangle(Offset(leftX, beamY + 6f), 14f, RotGreen)
    drawTriangle(Offset(rightX, beamY + 6f), 14f, RotGreen)
    drawRotArrow(Offset(leftX, beamY + 46f), Offset(leftX, beamY + 12f), RotGreen, 3.5f)
    drawRotArrow(Offset(rightX, beamY + 46f), Offset(rightX, beamY + 12f), RotGreen, 3.5f)
    drawTag(tm, "R_A=${String.format(Locale.US, "%.1f", p.leftReactionN)}N", Offset(leftX - 10f, beamY + 50f), RotGreen, 9.5f)
    drawTag(tm, "R_B=${String.format(Locale.US, "%.1f", p.rightReactionN)}N", Offset(rightX - 66f, beamY + 50f), RotGreen, 9.5f)

    // Loads
    val x1 = leftX + (p.load1PosM / p.beamLengthM).toFloat() * spanPx
    val x2 = leftX + (p.load2PosM / p.beamLengthM).toFloat() * spanPx
    drawRotArrow(Offset(x1, beamY - 56f), Offset(x1, beamY - 8f), accent, 3.5f)
    drawRotArrow(Offset(x2, beamY - 46f), Offset(x2, beamY - 8f), RotAmber, 3.5f)
    drawTag(tm, "${String.format(Locale.US, "%.0f", p.load1N)}N", Offset(x1 - 16f, beamY - 72f), accent, 9.5f)
    drawTag(tm, "${String.format(Locale.US, "%.0f", p.load2N)}N", Offset(x2 - 16f, beamY - 62f), RotAmber, 9.5f)
  } else {
    val midX = (leftX + rightX) * 0.5f
    drawTriangle(Offset(midX, beamY + 6f), 16f, RotCyan)
    drawRotArrow(Offset(leftX + 18f, beamY - 52f), Offset(leftX + 18f, beamY - 8f), accent, 3.5f)
    drawRotArrow(Offset(rightX - 18f, beamY - 52f), Offset(rightX - 18f, beamY - 8f), RotAmber, 3.5f)
    drawTag(tm, "${String.format(Locale.US, "%.0f", p.leftForceN)}N", Offset(leftX, beamY - 68f), accent, 9.5f)
    drawTag(tm, "${String.format(Locale.US, "%.0f", p.rightForceN)}N", Offset(rightX - 36f, beamY - 68f), RotAmber, 9.5f)
  }
  drawTag(tm, if (p.isBalanced) "ΣF = 0, Στ = 0 (BALANCED)" else "UNBALANCED Στ = ${String.format(Locale.US, "%.1f", p.netTorqueZ)} N·m", Offset(18f, 14f), if (p.isBalanced) RotGreen else RotAmber)
}

private fun DrawScope.drawTriangle(apex: Offset, h: Float, color: Color) {
  val tri = Path().apply {
    moveTo(apex.x, apex.y)
    lineTo(apex.x - h * 0.7f, apex.y + h)
    lineTo(apex.x + h * 0.7f, apex.y + h)
    close()
  }
  drawPath(tri, color.copy(alpha = 0.5f))
}

private fun DrawScope.drawParallelAxis(
  p: RotationalVisualPayload.ParallelAxisDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val cx = size.width * 0.42f
  val cy = size.height * 0.52f
  val scale = 60f
  val sx = cx + (p.shiftXM * scale).toFloat().coerceIn(-size.width * 0.3f, size.width * 0.3f)
  val sy = cy - (p.shiftYM * scale).toFloat().coerceIn(-size.height * 0.25f, size.height * 0.25f)

  // Shape outline at COM
  drawCircle(accent.copy(alpha = 0.18f), 46f, Offset(cx, cy))
  drawCircle(accent, 46f, Offset(cx, cy), style = Stroke(2.2f))
  // COM axis
  drawLine(RotCyan, Offset(cx, 26f), Offset(cx, size.height - 26f), 2f, pathEffect = RotDash)
  drawTag(tm, "COM axis", Offset(cx - 26f, 12f), RotCyan, 9.5f)
  // Shifted axis
  drawLine(RotAmber, Offset(sx, 26f), Offset(sx, size.height - 26f), 2.8f)
  drawTag(tm, "Shifted axis", Offset(sx - 30f, size.height - 22f), RotAmber, 9.5f)
  drawLine(RotGreen, Offset(cx, cy), Offset(sx, sy), 3f)
  drawTag(tm, "d=${String.format(Locale.US, "%.2f", hypot(p.shiftXM, p.shiftYM))}m", Offset((cx + sx) * 0.5f - 18f, (cy + sy) * 0.5f - 18f), RotGreen, 9.5f)

  drawTag(tm, "I_com=${String.format(Locale.US, "%.2f", p.iComZ)}  +  Md²=${String.format(Locale.US, "%.2f", p.deltaIz)}  =  ${String.format(Locale.US, "%.2f", p.iShiftedZ)} kg·m²", Offset(16f, size.height - 40f), textPrimary, 9.5f)
}

private fun DrawScope.drawPerpendicularAxis(
  p: RotationalVisualPayload.PerpendicularAxisDiagram,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val cx = size.width * 0.5f
  val cy = size.height * 0.56f
  val rx = min(size.width, size.height) * 0.28f
  val ry = rx * 0.48f

  // Flat lamina ellipse/rect perspective
  drawOval(accent.copy(alpha = 0.2f), Offset(cx - rx, cy - ry), Size(rx * 2f, ry * 2f))
  drawOval(accent, Offset(cx - rx, cy - ry), Size(rx * 2f, ry * 2f), style = Stroke(2.4f))

  // X, Y in-plane axes & Z perpendicular axis
  drawRotArrow(Offset(cx - rx * 1.15f, cy), Offset(cx + rx * 1.15f, cy), RotCyan, 2.5f)
  drawRotArrow(Offset(cx + rx * 0.5f, cy + ry * 1.25f), Offset(cx - rx * 0.5f, cy - ry * 1.25f), RotGreen, 2.5f)
  drawRotArrow(Offset(cx, cy), Offset(cx, cy - rx * 0.92f), RotAmber, 3.5f)

  drawTag(tm, "I_x=${String.format(Locale.US, "%.2f", p.ix)}", Offset(cx + rx * 0.72f, cy + 8f), RotCyan, 9.5f)
  drawTag(tm, "I_y=${String.format(Locale.US, "%.2f", p.iy)}", Offset(cx - rx * 0.95f, cy - ry * 1.2f), RotGreen, 9.5f)
  drawTag(tm, "I_z = I_x + I_y = ${String.format(Locale.US, "%.2f", p.iz)} kg·m²", Offset(cx - 88f, 16f), RotAmber, 10f)
  drawTag(tm, "Planar lamina only (z = 0)", Offset(16f, size.height - 20f), textPrimary, 9.5f)
}

private fun DrawScope.drawGyroscope(
  p: RotationalVisualPayload.GyroscopeDiagram,
  liveFrac: Double?,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  val cx = size.width * 0.5f
  val cy = size.height * 0.62f
  val az = if (liveFrac != null) p.forcedPrecessionRadPerS * liveFrac * 4.0 else p.azimuthRad
  val rx = min(size.width, size.height) * 0.30f
  val ry = rx * 0.36f

  // Precession circle
  drawOval(RotCyan.copy(alpha = 0.4f), Offset(cx - rx, cy - ry), Size(rx * 2f, ry * 2f), style = Stroke(2f, pathEffect = RotDash))
  // Vertical pedestal
  drawLine(axis, Offset(cx, cy), Offset(cx, size.height - 20f), 4f)
  // Rotor shaft
  val tip = Offset(cx + rx * cos(az).toFloat(), cy + ry * sin(az).toFloat())
  drawLine(textPrimary, Offset(cx, cy), tip, 4f, cap = StrokeCap.Round)
  drawOval(accent.copy(alpha = 0.35f), Offset(tip.x - 16f, tip.y - 26f), Size(32f, 52f))
  drawOval(accent, Offset(tip.x - 16f, tip.y - 26f), Size(32f, 52f), style = Stroke(2.5f))
  // Gravity torque arrow
  drawRotArrow(tip, Offset(tip.x, tip.y + 40f), RotAmber, 3f)

  val statusColor = if (p.isFastSpinValid) RotGreen else RotAmber
  drawTag(tm, "Ω_p = ${String.format(Locale.US, "%.2f", p.forcedPrecessionRadPerS)} rad/s", Offset(16f, 14f), statusColor)
  p.fastSpinRatio?.let {
    drawTag(tm, "Fast-spin ratio: ${String.format(Locale.US, "%.1f", it)}", Offset(16f, size.height - 22f), statusColor, 9.5f)
  }
}

private fun DrawScope.drawSymmetricTop(
  p: RotationalVisualPayload.SymmetricTopDiagram,
  liveFrac: Double?,
  accent: Color,
  axis: Color,
  textPrimary: Color,
  tm: TextMeasurer,
) {
  // Left: locus of symmetry axis tip (θ, φ) on unit disk; Right: θ(t) nutation curve
  val cx = size.width * 0.27f
  val cy = size.height * 0.52f
  val rMax = min(size.width * 0.22f, size.height * 0.34f)
  drawCircle(axis.copy(alpha = 0.35f), rMax, Offset(cx, cy), style = Stroke(1.5f, pathEffect = RotLightDash))

  val locus = Path()
  p.samples.forEachIndexed { i, s ->
    val r = (s.nutationThetaRad / (PI * 0.75)).toFloat().coerceIn(0f, 1f) * rMax
    val pt = Offset(cx + r * cos(s.precessionPhiRad).toFloat(), cy + r * sin(s.precessionPhiRad).toFloat())
    if (i == 0) locus.moveTo(pt.x, pt.y) else locus.lineTo(pt.x, pt.y)
  }
  drawPath(locus, accent, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))

  val frac = (liveFrac ?: 0.3).coerceIn(0.0, 1.0)
  val idx = (frac * (p.samples.size - 1)).toInt().coerceIn(0, max(0, p.samples.lastIndex))
  val s = p.samples.getOrNull(idx) ?: p.activeSample
  val sr = (s.nutationThetaRad / (PI * 0.75)).toFloat().coerceIn(0f, 1f) * rMax
  val dot = Offset(cx + sr * cos(s.precessionPhiRad).toFloat(), cy + sr * sin(s.precessionPhiRad).toFloat())
  drawCircle(RotAmber, 6f, dot)
  drawTag(tm, "Top-down (θ, φ) locus", Offset(14f, 14f), textPrimary, 9.5f)
  drawTag(tm, "Pole θ=0 at center", Offset(14f, size.height - 22f), RotAmber, 9.5f)

  val thetaCurve = p.samples.map { RotPlotPoint(it.timeS, it.nutationThetaRad * 180.0 / PI) }
  drawMiniCurve(thetaCurve, size.width * 0.50f, 28f, size.width * 0.46f, size.height - 56f, frac, accent, axis, tm, "Nutation θ(t) [deg]")
}

private fun DrawScope.drawMiniCurve(
  points: List<RotPlotPoint>,
  gx: Float,
  gy: Float,
  gw: Float,
  gh: Float,
  probeFrac: Double,
  curveColor: Color,
  axisColor: Color,
  tm: TextMeasurer,
  title: String,
) {
  if (points.size < 2) return
  drawRect(axisColor.copy(alpha = 0.10f), Offset(gx, gy), Size(gw, gh))
  drawRect(axisColor.copy(alpha = 0.45f), Offset(gx, gy), Size(gw, gh), style = Stroke(1.2f))
  val minX = points.minOf { it.x }
  val maxX = points.maxOf { it.x }.let { if (it <= minX) minX + 1.0 else it }
  val minY = points.minOf { it.y }
  val maxY = points.maxOf { it.y }.let { if (abs(it - minY) < 1e-9) minY + 1.0 else it }
  val pad = (maxY - minY) * 0.12
  val y0 = minY - pad
  val y1 = maxY + pad

  val mapX = { x: Double -> gx + ((x - minX) / (maxX - minX)).toFloat() * gw }
  val mapY = { y: Double -> gy + gh - ((y - y0) / (y1 - y0)).toFloat() * gh }

  if (y0 < 0.0 && y1 > 0.0) {
    val zy = mapY(0.0)
    drawLine(axisColor.copy(alpha = 0.5f), Offset(gx, zy), Offset(gx + gw, zy), 1f, pathEffect = RotLightDash)
  }

  val path = Path()
  points.forEachIndexed { idx, pt ->
    val px = mapX(pt.x)
    val py = mapY(pt.y)
    if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
  }
  drawPath(path, curveColor, style = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))

  val pi = (probeFrac.coerceIn(0.0, 1.0) * (points.size - 1)).toInt().coerceIn(0, points.lastIndex)
  val pp = points[pi]
  drawCircle(RotAmber, 5.5f, Offset(mapX(pp.x), mapY(pp.y)))
  drawTag(tm, title, Offset(gx + 6f, gy - 16f), curveColor, 9.5f)
}
