package com.example.ui.mechanics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
import com.example.physics.mechanics.CircularSnapshot
import com.example.physics.mechanics.GraphCurveSample
import com.example.physics.mechanics.MotionPoint2D
import com.example.physics.mechanics.MotionSnapshot
import com.example.physics.mechanics.PolarSnapshot
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val DashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
private val LightDash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

/**
 * Precision dark-instrument Canvas stage rendering all 20 `M-A` Kinematics concepts (`M1–M20`).
 * Uses strictly `DrawScope.size` dimensions so layouts adapt seamlessly across form factors.
 */
@Composable
fun MechanicsStageCanvas(
  mode: MechanicsMode,
  snapshot: MechanicsDisplaySnapshot,
  accentColor: Color,
  contentDescription: String,
  playbackProbeFrac: Float? = null,
  modifier: Modifier = Modifier,
) {
  if (mode.isDynamicsMode) {
    DynamicsStageCanvas(
      mode = mode,
      snapshot = snapshot,
      accentColor = accentColor,
      contentDescription = contentDescription,
      playbackProbeFrac = playbackProbeFrac,
      modifier = modifier,
    )
    return
  }
  if (mode.isWorkEnergyMode) {
    WorkEnergyStageCanvas(
      mode = mode,
      snapshot = snapshot,
      accentColor = accentColor,
      contentDescription = contentDescription,
      playbackProbeFrac = playbackProbeFrac,
      modifier = modifier,
    )
    return
  }
  if (mode.isAdvancedMechanicsMode) {
    RotationalStageCanvas(
      mode = mode,
      snapshot = snapshot,
      accentColor = accentColor,
      contentDescription = contentDescription,
      playbackProbeFrac = playbackProbeFrac,
      modifier = modifier,
    )
    return
  }
  if (mode.isExtendedMechanicsMode) {
    ExtendedMechanicsStageCanvas(
      mode = mode,
      snapshot = snapshot,
      accentColor = accentColor,
      contentDescription = contentDescription,
      playbackProbeFrac = playbackProbeFrac,
      modifier = modifier,
    )
    return
  }

  val colors = LabTokens.colors
  val gridColor = colors.borderSubtle.copy(alpha = 0.45f)
  val axisColor = colors.textMuted.copy(alpha = 0.72f)
  val comparisonColor = colors.info
  val warningColor = colors.warning
  val velocityColor = Color(0xFF38BDF8)
  val accelColor = Color(0xFFF59E0B)
  val coriolisColor = Color(0xFFF472B6)
  val textPrimary = colors.textPrimary

  Canvas(
    modifier = modifier
      .fillMaxSize()
      .semantics { this.contentDescription = contentDescription }
      .testTag("mechanics_stage_canvas"),
  ) {
    drawBenchGrid(gridColor)

    when (mode) {
      MechanicsMode.DISTANCE_DISPLACEMENT ->
        snapshot.motion?.let { drawDistanceDisplacement(it, accentColor, comparisonColor, axisColor, textPrimary) }

      MechanicsMode.POSITION_TIME_GRAPH,
      MechanicsMode.SPEED_VELOCITY,
      MechanicsMode.UNIFORM_MOTION,
      MechanicsMode.NON_UNIFORM_MOTION,
      MechanicsMode.EQUATIONS_OF_MOTION,
      -> snapshot.motion?.let {
        drawTimeSeriesGraph(
          snap = it,
          accent = accentColor,
          compare = comparisonColor,
          axis = axisColor,
          probeColor = textPrimary,
          mode = mode,
        )
      }

      MechanicsMode.ACCELERATION,
      MechanicsMode.VELOCITY_TIME_GRAPH,
      -> snapshot.motion?.let {
        drawVelocityAreaGraph(
          snap = it,
          accent = velocityColor,
          areaPositive = accentColor,
          areaNegative = warningColor,
          axis = axisColor,
          probeColor = textPrimary,
        )
      }

      MechanicsMode.ACCELERATION_TIME_GRAPH -> snapshot.motion?.let {
        drawAccelerationAreaGraph(
          snap = it,
          accent = accelColor,
          axis = axisColor,
          probeColor = textPrimary,
        )
      }

      MechanicsMode.MOTION_1D -> snapshot.motion?.let {
        drawVerticalFreeFall(it, accentColor, velocityColor, accelColor, axisColor, textPrimary)
      }

      MechanicsMode.RELATIVE_MOTION -> snapshot.motion?.let {
        drawRelativeRiver(it, accentColor, comparisonColor, axisColor, textPrimary)
      }

      MechanicsMode.MOTION_2D -> snapshot.motion?.let {
        drawTrajectory2D(
          snap = it,
          accent = accentColor,
          comparison = comparisonColor,
          velColor = velocityColor,
          accColor = accelColor,
          axis = axisColor,
          probeColor = textPrimary,
          drawGround = false,
        )
      }

      MechanicsMode.MOTION_3D -> snapshot.motion?.let {
        drawHelix3D(it, accentColor, comparisonColor, axisColor, textPrimary)
      }

      MechanicsMode.PROJECTILE_MOTION,
      MechanicsMode.HORIZONTAL_PROJECTILE,
      MechanicsMode.OBLIQUE_PROJECTILE,
      -> snapshot.motion?.let {
        drawTrajectory2D(
          snap = it,
          accent = accentColor,
          comparison = comparisonColor,
          velColor = velocityColor,
          accColor = accelColor,
          axis = axisColor,
          probeColor = textPrimary,
          drawGround = true,
        )
      }

      MechanicsMode.CIRCULAR_MOTION,
      MechanicsMode.UNIFORM_CIRCULAR_MOTION,
      MechanicsMode.NON_UNIFORM_CIRCULAR_MOTION,
      -> snapshot.circular?.let {
        drawCircularStage(
          snap = it,
          accent = accentColor,
          velColor = velocityColor,
          radialColor = accelColor,
          tangColor = coriolisColor,
          axis = axisColor,
          probeColor = textPrimary,
        )
      }

      MechanicsMode.POLAR_COORDINATES -> snapshot.polar?.let {
        drawPolarStage(
          snap = it,
          accent = accentColor,
          velColor = velocityColor,
          radialColor = accelColor,
          coriolisColor = coriolisColor,
          axis = axisColor,
          probeColor = textPrimary,
        )
      }

      else -> Unit
    }
  }
}

private fun DrawScope.drawBenchGrid(gridColor: Color) {
  val step = (min(size.width, size.height) / 10f).coerceAtLeast(24f)
  var x = step
  while (x < size.width) {
    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
    x += step
  }
  var y = step
  while (y < size.height) {
    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
    y += step
  }
}

private fun DrawScope.drawArrow(
  start: Offset,
  end: Offset,
  color: Color,
  strokeWidth: Float = 4f,
  dashed: Boolean = false,
  headSize: Float = 14f,
) {
  if (hypot(end.x - start.x, end.y - start.y) < 3f) return
  drawLine(
    color = color,
    start = start,
    end = end,
    strokeWidth = strokeWidth,
    cap = StrokeCap.Round,
    pathEffect = if (dashed) DashEffect else null,
  )
  val ang = atan2(end.y - start.y, end.x - start.x)
  val a1 = ang + PI.toFloat() * 0.82f
  val a2 = ang - PI.toFloat() * 0.82f
  val head = Path().apply {
    moveTo(end.x, end.y)
    lineTo(end.x + cos(a1) * headSize, end.y + sin(a1) * headSize)
    lineTo(end.x + cos(a2) * headSize, end.y + sin(a2) * headSize)
    close()
  }
  drawPath(head, color = color)
}

private fun DrawScope.drawDistanceDisplacement(
  snap: MotionSnapshot,
  accent: Color,
  comparison: Color,
  axis: Color,
  probeColor: Color,
) {
  val pad = 38f
  val allPts = snap.trajectory2D
  if (allPts.size < 2) return
  val xs = allPts.map { it.xM } + 0.0
  val ys = allPts.map { it.yM } + 0.0
  val minX = xs.minOrNull()!!
  val maxX = xs.maxOrNull()!!
  val minY = ys.minOrNull()!!
  val maxY = ys.maxOrNull()!!
  val spanX = max(10.0, maxX - minX)
  val spanY = max(10.0, maxY - minY)
  val scale = min((size.width - 2 * pad) / spanX, (size.height - 2 * pad) / spanY)
  val cx = (minX + maxX) * 0.5
  val cy = (minY + maxY) * 0.5

  fun toPx(p: MotionPoint2D): Offset = Offset(
    x = (size.width * 0.5f + (p.xM - cx) * scale).toFloat(),
    y = (size.height * 0.5f - (p.yM - cy) * scale).toFloat(),
  )

  val origin = toPx(MotionPoint2D(0.0, 0.0, 0.0))
  drawLine(axis, Offset(pad, origin.y), Offset(size.width - pad, origin.y), strokeWidth = 1.6f)
  drawLine(axis, Offset(origin.x, pad), Offset(origin.x, size.height - pad), strokeWidth = 1.6f)

  val path = Path().apply {
    allPts.forEachIndexed { idx, p ->
      val px = toPx(p)
      if (idx == 0) moveTo(px.x, px.y) else lineTo(px.x, px.y)
    }
  }
  drawPath(path, accent, style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))

  allPts.forEach { p ->
    drawCircle(accent.copy(alpha = 0.85f), radius = 6f, center = toPx(p))
  }

  val start = toPx(allPts.first())
  val end = toPx(allPts.last())
  drawArrow(start, end, comparison, strokeWidth = 5f, dashed = true, headSize = 18f)
  drawCircle(probeColor, radius = 9f, center = start)
  drawCircle(comparison, radius = 9f, center = end)
}

private fun DrawScope.drawTimeSeriesGraph(
  snap: MotionSnapshot,
  accent: Color,
  compare: Color,
  axis: Color,
  probeColor: Color,
  mode: MechanicsMode,
) {
  val samples = snap.samples
  if (samples.size < 2) return
  val padX = 40f
  val padY = 34f
  val tMax = max(1e-6, snap.tMaxS)
  val ys = samples.map { it.xM }
  val rawMin = min(0.0, ys.minOrNull()!!)
  val rawMax = max(0.0, ys.maxOrNull()!!)
  val spanY = max(2.0, rawMax - rawMin) * 1.15
  val midY = (rawMin + rawMax) * 0.5
  val minY = midY - spanY * 0.5
  val maxY = midY + spanY * 0.5

  fun pxX(t: Double): Float = padX + ((t / tMax) * (size.width - 2 * padX)).toFloat()
  fun pxY(y: Double): Float = padY + (((maxY - y) / (maxY - minY)) * (size.height - 2 * padY)).toFloat()

  // Axes
  val zeroY = pxY(0.0).coerceIn(padY, size.height - padY)
  drawLine(axis, Offset(padX, zeroY), Offset(size.width - padX, zeroY), strokeWidth = 2f)
  drawLine(axis, Offset(padX, padY), Offset(padX, size.height - padY), strokeWidth = 2f)

  // Curve
  val path = Path().apply {
    samples.forEachIndexed { idx, s ->
      val pt = Offset(pxX(s.tS), pxY(s.xM))
      if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
    }
  }
  drawPath(path, accent, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))

  val probe = nearestSample(samples, snap.tProbeS)
  val p0 = samples.first()
  val pPt = Offset(pxX(probe.tS), pxY(probe.xM))
  val sPt = Offset(pxX(p0.tS), pxY(p0.xM))

  if (mode == MechanicsMode.POSITION_TIME_GRAPH || mode == MechanicsMode.SPEED_VELOCITY) {
    // Secant chord (average velocity)
    drawLine(compare.copy(alpha = 0.85f), sPt, pPt, strokeWidth = 3.2f, pathEffect = DashEffect)
    // Tangent line (instantaneous velocity)
    val dtHalf = tMax * 0.14
    val tL = max(0.0, probe.tS - dtHalf)
    val tR = min(tMax, probe.tS + dtHalf)
    val xL = probe.xM + probe.vMPerS * (tL - probe.tS)
    val xR = probe.xM + probe.vMPerS * (tR - probe.tS)
    drawLine(
      color = Color(0xFFF59E0B),
      start = Offset(pxX(tL), pxY(xL)),
      end = Offset(pxX(tR), pxY(xR)),
      strokeWidth = 3.6f,
      cap = StrokeCap.Round,
    )
  }

  // Probe guide + marker
  drawLine(probeColor.copy(alpha = 0.35f), Offset(pPt.x, padY), Offset(pPt.x, size.height - padY), strokeWidth = 1.6f, pathEffect = LightDash)
  drawCircle(accent, radius = 12f, center = pPt, style = Stroke(width = 2.5f))
  drawCircle(probeColor, radius = 6.5f, center = pPt)
}

private fun DrawScope.drawVelocityAreaGraph(
  snap: MotionSnapshot,
  accent: Color,
  areaPositive: Color,
  areaNegative: Color,
  axis: Color,
  probeColor: Color,
) {
  val samples = snap.samples
  if (samples.size < 2) return
  val padX = 40f
  val padY = 34f
  val tMax = max(1e-6, snap.tMaxS)
  val vs = samples.map { it.vMPerS }
  val minV = min(0.0, vs.minOrNull()!!) - 1.0
  val maxV = max(0.0, vs.maxOrNull()!!) + 1.0

  fun pxX(t: Double): Float = padX + ((t / tMax) * (size.width - 2 * padX)).toFloat()
  fun pxY(v: Double): Float = padY + (((maxV - v) / max(1e-6, maxV - minV)) * (size.height - 2 * padY)).toFloat()

  val zeroY = pxY(0.0).coerceIn(padY, size.height - padY)

  // Shaded signed area under v(t) up to tProbe
  val upTo = samples.filter { it.tS <= snap.tProbeS + 1e-6 }
  if (upTo.size >= 2) {
    for (i in 0 until upTo.lastIndex) {
      val s0 = upTo[i]
      val s1 = upTo[i + 1]
      val midV = 0.5 * (s0.vMPerS + s1.vMPerS)
      val fillColor = (if (midV >= 0.0) areaPositive else areaNegative).copy(alpha = 0.24f)
      val quad = Path().apply {
        moveTo(pxX(s0.tS), zeroY)
        lineTo(pxX(s0.tS), pxY(s0.vMPerS))
        lineTo(pxX(s1.tS), pxY(s1.vMPerS))
        lineTo(pxX(s1.tS), zeroY)
        close()
      }
      drawPath(quad, fillColor)
    }
  }

  drawLine(axis, Offset(padX, zeroY), Offset(size.width - padX, zeroY), strokeWidth = 2f)
  drawLine(axis, Offset(padX, padY), Offset(padX, size.height - padY), strokeWidth = 2f)

  val path = Path().apply {
    samples.forEachIndexed { idx, s ->
      val pt = Offset(pxX(s.tS), pxY(s.vMPerS))
      if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
    }
  }
  drawPath(path, accent, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))

  val probe = nearestSample(samples, snap.tProbeS)
  val pPt = Offset(pxX(probe.tS), pxY(probe.vMPerS))
  drawLine(probeColor.copy(alpha = 0.35f), Offset(pPt.x, padY), Offset(pPt.x, size.height - padY), strokeWidth = 1.6f, pathEffect = LightDash)
  drawCircle(probeColor, radius = 7f, center = pPt)
}

private fun DrawScope.drawAccelerationAreaGraph(
  snap: MotionSnapshot,
  accent: Color,
  axis: Color,
  probeColor: Color,
) {
  val samples = snap.samples
  if (samples.size < 2) return
  val padX = 40f
  val padY = 34f
  val tMax = max(1e-6, snap.tMaxS)
  val accs = samples.map { it.aMPerS2 }
  val minA = min(-1.0, accs.minOrNull()!! - 1.0)
  val maxA = max(1.0, accs.maxOrNull()!! + 1.0)

  fun pxX(t: Double): Float = padX + ((t / tMax) * (size.width - 2 * padX)).toFloat()
  fun pxY(a: Double): Float = padY + (((maxA - a) / max(1e-6, maxA - minA)) * (size.height - 2 * padY)).toFloat()
  val zeroY = pxY(0.0).coerceIn(padY, size.height - padY)

  val upTo = samples.filter { it.tS <= snap.tProbeS + 1e-6 }
  if (upTo.size >= 2) {
    val area = Path().apply {
      moveTo(pxX(upTo.first().tS), zeroY)
      upTo.forEach { lineTo(pxX(it.tS), pxY(it.aMPerS2)) }
      lineTo(pxX(upTo.last().tS), zeroY)
      close()
    }
    drawPath(area, accent.copy(alpha = 0.24f))
  }

  drawLine(axis, Offset(padX, zeroY), Offset(size.width - padX, zeroY), strokeWidth = 2f)
  drawLine(axis, Offset(padX, padY), Offset(padX, size.height - padY), strokeWidth = 2f)

  val path = Path().apply {
    samples.forEachIndexed { idx, s ->
      val pt = Offset(pxX(s.tS), pxY(s.aMPerS2))
      if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
    }
  }
  drawPath(path, accent, style = Stroke(width = 5f, cap = StrokeCap.Round))

  val probe = nearestSample(samples, snap.tProbeS)
  val pPt = Offset(pxX(probe.tS), pxY(probe.aMPerS2))
  drawCircle(probeColor, radius = 7f, center = pPt)
}

private fun DrawScope.drawVerticalFreeFall(
  snap: MotionSnapshot,
  accent: Color,
  velColor: Color,
  accColor: Color,
  axis: Color,
  probeColor: Color,
) {
  val samples = snap.samples
  if (samples.size < 2) return
  val pad = 34f
  val trackX = size.width * 0.22f
  val ys = samples.map { it.xM } + 0.0
  val minY = ys.minOrNull()!!
  val maxY = max(minY + 4.0, ys.maxOrNull()!!)

  fun pxY(y: Double): Float = pad + (((maxY - y) / (maxY - minY)) * (size.height - 2 * pad)).toFloat()

  // Ground line
  val gY = pxY(0.0)
  drawLine(axis, Offset(pad, gY), Offset(size.width - pad, gY), strokeWidth = 2.2f)
  // Vertical track
  drawLine(axis.copy(alpha = 0.6f), Offset(trackX, pad), Offset(trackX, size.height - pad), strokeWidth = 2f, pathEffect = LightDash)

  // Right side y(t) trace
  val gLeft = size.width * 0.36f
  val gRight = size.width - pad
  val tMax = max(1e-6, snap.tMaxS)
  val path = Path().apply {
    samples.forEachIndexed { i, s ->
      val px = gLeft + ((s.tS / tMax) * (gRight - gLeft)).toFloat()
      val py = pxY(s.xM)
      if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
  }
  drawPath(path, accent, style = Stroke(width = 4.5f, cap = StrokeCap.Round))

  val probe = nearestSample(samples, snap.tProbeS)
  val ballY = pxY(probe.xM)
  val ballCenter = Offset(trackX, ballY)
  val graphPt = Offset(gLeft + ((probe.tS / tMax) * (gRight - gLeft)).toFloat(), ballY)
  drawLine(probeColor.copy(alpha = 0.35f), ballCenter, graphPt, strokeWidth = 1.6f, pathEffect = LightDash)

  // Velocity vector + constant -g arrow
  val vLen = (probe.vMPerS * 2.4).coerceIn(-68.0, 68.0).toFloat()
  drawArrow(ballCenter, Offset(ballCenter.x, ballCenter.y - vLen), velColor, strokeWidth = 4.5f)
  drawArrow(
    Offset(ballCenter.x + 28f, ballCenter.y),
    Offset(ballCenter.x + 28f, ballCenter.y + 42f),
    accColor,
    strokeWidth = 3.5f,
  )
  drawCircle(accent, radius = 12f, center = ballCenter)
  drawCircle(probeColor, radius = 6f, center = graphPt)
}

private fun DrawScope.drawRelativeRiver(
  snap: MotionSnapshot,
  accent: Color,
  comparison: Color,
  axis: Color,
  probeColor: Color,
) {
  val ground = snap.trajectory2D
  val rel = snap.comparisonTrajectory2D
  if (ground.size < 2 || rel.size < 2) return
  val pad = 34f
  val all = ground + rel
  val minX = min(-10.0, all.minOf { it.xM })
  val maxX = max(10.0, all.maxOf { it.xM })
  val minY = min(0.0, all.minOf { it.yM })
  val maxY = max(20.0, all.maxOf { it.yM })
  val scale = min((size.width - 2 * pad) / (maxX - minX), (size.height - 2 * pad) / (maxY - minY))
  val cx = (minX + maxX) * 0.5
  val cy = (minY + maxY) * 0.5

  fun toPx(p: MotionPoint2D): Offset = Offset(
    x = (size.width * 0.5f + (p.xM - cx) * scale).toFloat(),
    y = (size.height * 0.5f - (p.yM - cy) * scale).toFloat(),
  )

  // River banks
  val startBankY = toPx(MotionPoint2D(0.0, 0.0, 0.0)).y
  val farBankY = toPx(MotionPoint2D(0.0, 0.0, maxY)).y
  drawLine(axis, Offset(pad, startBankY), Offset(size.width - pad, startBankY), strokeWidth = 3f)
  drawLine(axis.copy(alpha = 0.7f), Offset(pad, farBankY), Offset(size.width - pad, farBankY), strokeWidth = 3f, pathEffect = DashEffect)

  // Relative path (dashed cyan)
  val relPath = Path().apply {
    rel.forEachIndexed { idx, p ->
      val px = toPx(p)
      if (idx == 0) moveTo(px.x, px.y) else lineTo(px.x, px.y)
    }
  }
  drawPath(relPath, comparison, style = Stroke(width = 4f, pathEffect = DashEffect, cap = StrokeCap.Round))

  // Ground path (solid emerald)
  val gPath = Path().apply {
    ground.forEachIndexed { idx, p ->
      val px = toPx(p)
      if (idx == 0) moveTo(px.x, px.y) else lineTo(px.x, px.y)
    }
  }
  drawPath(gPath, accent, style = Stroke(width = 5.5f, cap = StrokeCap.Round))

  // Velocity triangle arrows at tProbe
  val gPt = nearestPoint(ground, snap.tProbeS)
  val rPt = nearestPoint(rel, snap.tProbeS)
  drawArrow(toPx(rPt), toPx(gPt), Color(0xFFF59E0B), strokeWidth = 4f)
  drawCircle(probeColor, radius = 8f, center = toPx(gPt))
}

private fun DrawScope.drawTrajectory2D(
  snap: MotionSnapshot,
  accent: Color,
  comparison: Color,
  velColor: Color,
  accColor: Color,
  axis: Color,
  probeColor: Color,
  drawGround: Boolean,
) {
  val pts = snap.trajectory2D
  val comp = snap.comparisonTrajectory2D
  if (pts.size < 2) return
  val pad = 34f
  val all = pts + comp
  val minX = min(0.0, all.minOf { it.xM })
  val maxX = max(minX + 5.0, all.maxOf { it.xM })
  val minY = min(0.0, all.minOf { it.yM })
  val maxY = max(minY + 5.0, all.maxOf { it.yM }) * 1.1
  val scale = min((size.width - 2 * pad) / (maxX - minX), (size.height - 2 * pad) / (maxY - minY))
  val ox = pad + ((0.0 - minX) * scale).toFloat()
  val oy = size.height - pad - ((0.0 - minY) * scale).toFloat()

  fun toPx(p: MotionPoint2D): Offset = Offset(
    x = (ox + p.xM * scale).toFloat(),
    y = (oy - p.yM * scale).toFloat(),
  )

  if (drawGround) {
    drawLine(axis, Offset(pad, oy.coerceIn(pad, size.height - pad)), Offset(size.width - pad, oy.coerceIn(pad, size.height - pad)), strokeWidth = 2.5f)
  } else {
    drawLine(axis, Offset(pad, oy.coerceIn(pad, size.height - pad)), Offset(size.width - pad, oy.coerceIn(pad, size.height - pad)), strokeWidth = 1.6f)
    drawLine(axis, Offset(ox.coerceIn(pad, size.width - pad), pad), Offset(ox.coerceIn(pad, size.width - pad), size.height - pad), strokeWidth = 1.6f)
  }

  if (comp.size >= 2) {
    val cPath = Path().apply {
      comp.forEachIndexed { idx, p ->
        val px = toPx(p)
        if (idx == 0) moveTo(px.x, px.y) else lineTo(px.x, px.y)
      }
    }
    drawPath(cPath, comparison, style = Stroke(width = 4.2f, pathEffect = DashEffect, cap = StrokeCap.Round))
  }

  val path = Path().apply {
    pts.forEachIndexed { idx, p ->
      val px = toPx(p)
      if (idx == 0) moveTo(px.x, px.y) else lineTo(px.x, px.y)
    }
  }
  drawPath(path, accent, style = Stroke(width = 5.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))

  // Apex marker
  val apex = pts.maxByOrNull { it.yM }
  if (apex != null && drawGround) {
    val aPx = toPx(apex)
    drawCircle(accColor, radius = 6f, center = aPx, style = Stroke(width = 2.5f))
  }

  // Probe position + finite-difference tangent velocity arrow
  val idx = pts.indices.minByOrNull { abs(pts[it].tS - snap.tProbeS) } ?: 0
  val pNow = toPx(pts[idx])
  if (idx < pts.lastIndex) {
    val pNext = toPx(pts[idx + 1])
    val dx = pNext.x - pNow.x
    val dy = pNext.y - pNow.y
    val len = hypot(dx, dy).coerceAtLeast(1e-3f)
    val arrowLen = 48f
    drawArrow(pNow, Offset(pNow.x + dx / len * arrowLen, pNow.y + dy / len * arrowLen), velColor, strokeWidth = 4f)
  }
  if (drawGround) {
    drawArrow(pNow, Offset(pNow.x, pNow.y + 34f), accColor, strokeWidth = 3f)
  }
  drawCircle(probeColor, radius = 8f, center = pNow)
}

private fun DrawScope.drawHelix3D(
  snap: MotionSnapshot,
  accent: Color,
  comparison: Color,
  axis: Color,
  probeColor: Color,
) {
  val pts = snap.trajectory2D
  val shadow = snap.comparisonTrajectory2D
  if (pts.size < 2) return
  val maxR = max(2.0, pts.maxOf { hypot(it.xM, it.yM) })
  val maxZ = max(2.0, pts.maxOf { abs(it.zM) })
  val cx = size.width * 0.5f
  val baseY = size.height * 0.78f
  val isoScale = (min(size.width, size.height) * 0.28f / maxR).toFloat()
  val zScale = (size.height * 0.52f / maxZ).toFloat()

  fun iso(p: MotionPoint2D): Offset = Offset(
    x = cx + ((p.xM - p.yM) * 0.866 * isoScale).toFloat(),
    y = baseY + ((p.xM + p.yM) * 0.36 * isoScale).toFloat() - (p.zM * zScale).toFloat(),
  )

  // Axes
  val o = iso(MotionPoint2D(0.0, 0.0, 0.0))
  drawLine(axis, o, iso(MotionPoint2D(0.0, maxR * 1.2, 0.0)), strokeWidth = 1.6f)
  drawLine(axis, o, iso(MotionPoint2D(0.0, -maxR * 1.2, 0.0)), strokeWidth = 1.6f)
  drawLine(axis, o, iso(MotionPoint2D(0.0, 0.0, maxZ * 1.15)), strokeWidth = 2f)

  // Ground shadow ellipse
  val sPath = Path().apply {
    shadow.forEachIndexed { idx, p ->
      val px = iso(p)
      if (idx == 0) moveTo(px.x, px.y) else lineTo(px.x, px.y)
    }
  }
  drawPath(sPath, comparison.copy(alpha = 0.65f), style = Stroke(width = 3f, pathEffect = DashEffect))

  // 3D helix
  val hPath = Path().apply {
    pts.forEachIndexed { idx, p ->
      val px = iso(p)
      if (idx == 0) moveTo(px.x, px.y) else lineTo(px.x, px.y)
    }
  }
  drawPath(hPath, accent, style = Stroke(width = 5f, cap = StrokeCap.Round))

  val probe = nearestPoint(pts, snap.tProbeS)
  val pPx = iso(probe)
  val dropPx = iso(MotionPoint2D(probe.tS, probe.xM, probe.yM, 0.0))
  drawLine(probeColor.copy(alpha = 0.45f), pPx, dropPx, strokeWidth = 2f, pathEffect = LightDash)
  drawCircle(comparison, radius = 5f, center = dropPx)
  drawCircle(probeColor, radius = 8.5f, center = pPx)
}

private fun DrawScope.drawCircularStage(
  snap: CircularSnapshot,
  accent: Color,
  velColor: Color,
  radialColor: Color,
  tangColor: Color,
  axis: Color,
  probeColor: Color,
) {
  val polar = snap.polar
  val radiusPx = min(size.width, size.height) * 0.34f
  val center = Offset(size.width * 0.5f, size.height * 0.5f)

  drawLine(axis, Offset(center.x - radiusPx * 1.25f, center.y), Offset(center.x + radiusPx * 1.25f, center.y), strokeWidth = 1.6f)
  drawLine(axis, Offset(center.x, center.y - radiusPx * 1.25f), Offset(center.x, center.y + radiusPx * 1.25f), strokeWidth = 1.6f)
  drawCircle(accent.copy(alpha = 0.65f), radius = radiusPx, center = center, style = Stroke(width = 4f))

  val th = polar.thetaRad
  val rHat = Offset(cos(th).toFloat(), (-sin(th)).toFloat())
  val thHat = Offset((-sin(th)).toFloat(), (-cos(th)).toFloat())
  val pPx = Offset(center.x + rHat.x * radiusPx, center.y + rHat.y * radiusPx)

  drawLine(axis, center, pPx, strokeWidth = 2f, pathEffect = LightDash)

  // Velocity vector
  val vMag = abs(polar.transverseVelocityMPerS)
  val vScale = (vMag * 7.5).coerceIn(0.0, 68.0).toFloat() * (if (polar.transverseVelocityMPerS >= 0) 1f else -1f)
  drawArrow(pPx, Offset(pPx.x + thHat.x * vScale, pPx.y + thHat.y * vScale), velColor, strokeWidth = 4.5f)

  // Centripetal inward vector
  val acScale = (abs(polar.centripetalAccelerationTermMPerS2) * 3.5).coerceIn(0.0, 66.0).toFloat()
  drawArrow(pPx, Offset(pPx.x - rHat.x * acScale, pPx.y - rHat.y * acScale), radialColor, strokeWidth = 4f)

  // Tangential acceleration vector
  if (abs(polar.transverseAccelerationMPerS2) > 1e-4) {
    val atScale = (polar.transverseAccelerationMPerS2 * 14.0).coerceIn(-56.0, 56.0).toFloat()
    drawArrow(pPx, Offset(pPx.x + thHat.x * atScale, pPx.y + thHat.y * atScale), tangColor, strokeWidth = 4f)
  }

  drawCircle(probeColor, radius = 9f, center = pPx)
  drawCircle(axis, radius = 4f, center = center)
}

private fun DrawScope.drawPolarStage(
  snap: PolarSnapshot,
  accent: Color,
  velColor: Color,
  radialColor: Color,
  coriolisColor: Color,
  axis: Color,
  probeColor: Color,
) {
  val pts = snap.spiralPath
  if (pts.size < 2) return
  val maxR = max(2.0, pts.maxOf { hypot(it.xM, it.yM) }) * 1.15
  val scale = (min(size.width, size.height) * 0.42f / maxR).toFloat()
  val center = Offset(size.width * 0.5f, size.height * 0.5f)

  // Polar reference rings
  for (frac in listOf(0.33f, 0.66f, 1.0f)) {
    drawCircle(axis.copy(alpha = 0.28f), radius = maxR.toFloat() * scale * frac, center = center, style = Stroke(width = 1.2f))
  }
  drawLine(axis, Offset(center.x - maxR.toFloat() * scale, center.y), Offset(center.x + maxR.toFloat() * scale, center.y), strokeWidth = 1.5f)
  drawLine(axis, Offset(center.x, center.y - maxR.toFloat() * scale), Offset(center.x, center.y + maxR.toFloat() * scale), strokeWidth = 1.5f)

  val path = Path().apply {
    pts.forEachIndexed { idx, p ->
      val px = Offset(center.x + (p.xM * scale).toFloat(), center.y - (p.yM * scale).toFloat())
      if (idx == 0) moveTo(px.x, px.y) else lineTo(px.x, px.y)
    }
  }
  drawPath(path, accent, style = Stroke(width = 5f, cap = StrokeCap.Round))

  val polar = snap.polar
  val th = polar.thetaRad
  val rHat = Offset(cos(th).toFloat(), (-sin(th)).toFloat())
  val thHat = Offset((-sin(th)).toFloat(), (-cos(th)).toFloat())
  val pPx = Offset(
    center.x + (polar.rM * scale * rHat.x).toFloat(),
    center.y + (polar.rM * scale * rHat.y).toFloat(),
  )

  drawLine(axis, center, pPx, strokeWidth = 2f, pathEffect = LightDash)
  // Unit basis indicators
  drawArrow(pPx, Offset(pPx.x + rHat.x * 34f, pPx.y + rHat.y * 34f), accent.copy(alpha = 0.75f), strokeWidth = 2.6f, headSize = 10f)
  drawArrow(pPx, Offset(pPx.x + thHat.x * 34f, pPx.y + thHat.y * 34f), velColor.copy(alpha = 0.75f), strokeWidth = 2.6f, headSize = 10f)

  // Radial & Coriolis components
  val arLen = (polar.radialAccelerationMPerS2 * 6.0).coerceIn(-62.0, 62.0).toFloat()
  val corLen = (polar.coriolisAccelerationTermMPerS2 * 8.0).coerceIn(-62.0, 62.0).toFloat()
  drawArrow(pPx, Offset(pPx.x + rHat.x * arLen, pPx.y + rHat.y * arLen), radialColor, strokeWidth = 4.2f)
  drawArrow(pPx, Offset(pPx.x + thHat.x * corLen, pPx.y + thHat.y * corLen), coriolisColor, strokeWidth = 4.2f)

  drawCircle(probeColor, radius = 8.5f, center = pPx)
  drawCircle(axis, radius = 4f, center = center)
}

private fun nearestSample(samples: List<GraphCurveSample>, t: Double): GraphCurveSample =
  samples.minByOrNull { abs(it.tS - t) } ?: samples.first()

private fun nearestPoint(pts: List<MotionPoint2D>, t: Double): MotionPoint2D =
  pts.minByOrNull { abs(it.tS - t) } ?: pts.first()
