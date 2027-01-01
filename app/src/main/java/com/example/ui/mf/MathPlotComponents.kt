package com.example.ui.mf

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.physics.mf.MathColorRole
import com.example.physics.mf.MathFmt
import com.example.physics.mf.MathMetric
import com.example.physics.mf.MathVisualPayload
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

internal const val MATH_LEGEND_SWATCH_WIDTH_DP = 14

/**
 * Selects evenly spaced bar indices for x-axis labels while keeping every label anchored to its
 * exact bar slot. Always includes first and last bars when [barCount] > 1.
 */
internal fun visibleBarLabelIndices(barCount: Int, maxVisible: Int = 10): Set<Int> {
  if (barCount <= 0) return emptySet()
  if (barCount <= maxVisible) return (0 until barCount).toSet()
  val stride = ((barCount - 1) + (maxVisible - 2)) / (maxVisible - 1).coerceAtLeast(1)
  val indices = mutableSetOf<Int>()
  var i = 0
  while (i < barCount) {
    indices.add(i)
    i += stride
  }
  indices.add(barCount - 1)
  return indices
}

/**
 * Splits paired coordinate arrays into contiguous finite segments so NaN/Inf samples break paths
 * rather than contaminating neighboring segments.
 */
internal fun splitFiniteSegments(
  xs: List<Double>,
  ys: List<Double>,
): List<List<Pair<Double, Double>>> {
  val n = min(xs.size, ys.size)
  val segments = mutableListOf<List<Pair<Double, Double>>>()
  var current = mutableListOf<Pair<Double, Double>>()
  for (i in 0 until n) {
    val x = xs[i]
    val y = ys[i]
    if (x.isFinite() && y.isFinite()) {
      current.add(x to y)
    } else if (current.isNotEmpty()) {
      segments.add(current)
      current = mutableListOf()
    }
  }
  if (current.isNotEmpty()) segments.add(current)
  return segments
}

@Composable
private fun colorForRole(role: MathColorRole): Color {
  val c = LabTokens.colors
  return when (role) {
    MathColorRole.PRIMARY -> c.info
    MathColorRole.SECONDARY -> c.success
    MathColorRole.TERTIARY -> c.textPrimary
    MathColorRole.WARNING -> c.warning
    MathColorRole.ERROR -> c.error
    MathColorRole.MUTED -> c.textMuted
  }
}

@Composable
fun MathVisualStage(
  payload: MathVisualPayload,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  Surface(
    color = colors.surfaceContainer,
    shape = RoundedCornerShape(14.dp),
    modifier = modifier
      .fillMaxWidth()
      .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
      .testTag("mf_visual_stage"),
  ) {
    when (payload) {
      is MathVisualPayload.LineChart -> MathLineChart(payload)
      is MathVisualPayload.VectorField2DPlot -> MathVectorFieldCanvas(payload)
      is MathVisualPayload.ScalarHeatmap2D -> MathHeatmapCanvas(payload)
      is MathVisualPayload.BarChart -> MathBarChart(payload)
      is MathVisualPayload.ArgandPlot -> MathArgandCanvas(payload)
      is MathVisualPayload.MatrixView -> MathMatrixView(payload)
    }
  }
}

@Composable
private fun ChartHeader(title: String, xLabel: String, yLabel: String) {
  val colors = LabTokens.colors
  Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelLarge,
      color = colors.textPrimary,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = "x: $xLabel  •  y: $yLabel",
      style = MaterialTheme.typography.labelSmall,
      color = colors.textSecondary,
    )
  }
}

@Composable
private fun MathLineChart(p: MathVisualPayload.LineChart) {
  val colors = LabTokens.colors
  val seriesColors = p.series.map { colorForRole(it.colorRole) }
  val markerColors = p.markers.map { colorForRole(it.colorRole) }
  Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
    ChartHeader(p.title, p.xLabel, p.yLabel)
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(210.dp)
        .padding(horizontal = 12.dp)
        .semantics { contentDescription = "Line chart: ${p.title}" },
    ) {
      val padL = 36f
      val padR = 12f
      val padT = 10f
      val padB = 22f
      val w = (size.width - padL - padR).coerceAtLeast(10f)
      val h = (size.height - padT - padB).coerceAtLeast(10f)

      val finitePts = p.series.flatMap { s -> s.xs.zip(s.ys).filter { it.first.isFinite() && it.second.isFinite() } }
      val xMin = p.xMinOverride ?: finitePts.minOfOrNull { it.first } ?: -1.0
      val xMax = p.xMaxOverride ?: finitePts.maxOfOrNull { it.first } ?: 1.0
      val rawYMin = p.yMinOverride ?: finitePts.minOfOrNull { it.second } ?: -1.0
      val rawYMax = p.yMaxOverride ?: finitePts.maxOfOrNull { it.second } ?: 1.0
      val ySpan = (rawYMax - rawYMin).let { if (it < 1e-9) 1.0 else it }
      val yMin = rawYMin - ySpan * 0.08
      val yMax = rawYMax + ySpan * 0.08
      val xSpan = (xMax - xMin).let { if (it < 1e-9) 1.0 else it }

      fun sx(x: Double) = padL + ((x - xMin) / xSpan).toFloat() * w
      fun sy(y: Double) = padT + h - ((y - yMin) / (yMax - yMin)).toFloat() * h

      // Grid
      for (i in 0..4) {
        val gy = padT + h * i / 4f
        drawLine(colors.borderSubtle, Offset(padL, gy), Offset(padL + w, gy), strokeWidth = 1f)
        val gx = padL + w * i / 4f
        drawLine(colors.borderSubtle, Offset(gx, padT), Offset(gx, padT + h), strokeWidth = 1f)
      }
      // Zero axes
      if (yMin <= 0.0 && yMax >= 0.0) {
        val zy = sy(0.0)
        drawLine(colors.textMuted, Offset(padL, zy), Offset(padL + w, zy), strokeWidth = 1.6f)
      }
      if (xMin <= 0.0 && xMax >= 0.0) {
        val zx = sx(0.0)
        drawLine(colors.textMuted, Offset(zx, padT), Offset(zx, padT + h), strokeWidth = 1.6f)
      }

      // Series
      p.series.forEachIndexed { sIdx, s ->
        val strokeColor = seriesColors[sIdx]
        val dash = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null
        val path = Path()
        val fillPath = Path()
        var started = false
        var lastX = 0f
        var firstX = 0f
        val baseY = sy(0.0.coerceIn(yMin, yMax))
        for (i in s.xs.indices) {
          val x = s.xs[i]
          val y = s.ys.getOrNull(i) ?: Double.NaN
          if (!x.isFinite() || !y.isFinite()) {
            if (started && s.fillToZero) {
              fillPath.lineTo(lastX, baseY); fillPath.lineTo(firstX, baseY); fillPath.close()
              drawPath(fillPath, color = strokeColor.copy(alpha = 0.16f))
              fillPath.reset()
            }
            started = false
            continue
          }
          val px = sx(x)
          val py = sy(y).coerceIn(padT - 8f, padT + h + 8f)
          if (!started) {
            path.moveTo(px, py)
            fillPath.moveTo(px, py)
            firstX = px
            started = true
          } else {
            path.lineTo(px, py)
            fillPath.lineTo(px, py)
          }
          lastX = px
        }
        if (started && s.fillToZero) {
          fillPath.lineTo(lastX, baseY); fillPath.lineTo(firstX, baseY); fillPath.close()
          drawPath(fillPath, color = strokeColor.copy(alpha = 0.16f))
        }
        drawPath(path, color = strokeColor, style = Stroke(width = 3f, cap = StrokeCap.Round, pathEffect = dash))
      }

      // Markers
      p.markers.forEachIndexed { mIdx, m ->
        if (m.x.isFinite() && m.y.isFinite()) {
          val c = markerColors[mIdx]
          val pt = Offset(sx(m.x).coerceIn(padL, padL + w), sy(m.y).coerceIn(padT, padT + h))
          drawCircle(colors.surface, radius = 7f, center = pt)
          drawCircle(c, radius = 5f, center = pt)
        }
      }
    }
    if (p.series.size > 1) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        p.series.forEach { s ->
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
              modifier = Modifier
                .width(MATH_LEGEND_SWATCH_WIDTH_DP.dp)
                .height(3.dp)
                .background(colorForRole(s.colorRole), RoundedCornerShape(2.dp)),
            )
            Text(s.label, style = MaterialTheme.typography.labelSmall, color = colorForRole(s.colorRole))
          }
        }
      }
    }
  }
}

@Composable
private fun MathVectorFieldCanvas(p: MathVisualPayload.VectorField2DPlot) {
  val colors = LabTokens.colors
  val overlayColors = p.overlays.map { colorForRole(it.colorRole) }
  val vecColors = p.vectors.map { colorForRole(it.colorRole) }
  Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
    ChartHeader(p.title, p.xLabel, p.yLabel)
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(220.dp)
        .padding(horizontal = 12.dp)
        .semantics { contentDescription = "Vector field plot: ${p.title}" },
    ) {
      val pad = 18f
      val availW = (size.width - 2 * pad).coerceAtLeast(10f)
      val availH = (size.height - 2 * pad).coerceAtLeast(10f)
      val xSpan = (p.xMax - p.xMin).coerceAtLeast(1e-6)
      val ySpan = (p.yMax - p.yMin).coerceAtLeast(1e-6)
      val scale = if (p.equalAspect) min(availW / xSpan, availH / ySpan).toFloat() else 0f
      val plotW = if (p.equalAspect) (xSpan * scale).toFloat() else availW
      val plotH = if (p.equalAspect) (ySpan * scale).toFloat() else availH
      val ox = pad + (availW - plotW) * 0.5f
      val oy = pad + (availH - plotH) * 0.5f

      fun sx(x: Double) = ox + ((x - p.xMin) / xSpan).toFloat() * plotW
      fun sy(y: Double) = oy + plotH - ((y - p.yMin) / ySpan).toFloat() * plotH

      // Background frame
      drawRect(colors.surface, Offset(ox, oy), Size(plotW, plotH))
      drawRect(colors.borderSubtle, Offset(ox, oy), Size(plotW, plotH), style = Stroke(1f))
      if (p.yMin <= 0 && p.yMax >= 0) {
        drawLine(colors.textMuted.copy(alpha = 0.5f), Offset(ox, sy(0.0)), Offset(ox + plotW, sy(0.0)), 1.4f)
      }
      if (p.xMin <= 0 && p.xMax >= 0) {
        drawLine(colors.textMuted.copy(alpha = 0.5f), Offset(sx(0.0), oy), Offset(sx(0.0), oy + plotH), 1.4f)
      }

      // Quiver grid
      if (p.gridN > 0 && p.xs.isNotEmpty()) {
        val maxMag = p.u.indices.maxOfOrNull { i -> sqrt(p.u[i] * p.u[i] + p.v[i] * p.v[i]) }?.coerceAtLeast(1e-6) ?: 1.0
        val cellPx = min(plotW, plotH) / p.gridN.toFloat()
        val maxArrow = cellPx * 0.42f
        for (i in p.xs.indices) {
          val u = p.u[i]; val v = p.v[i]
          val mag = sqrt(u * u + v * v)
          if (!mag.isFinite() || mag < 1e-9) continue
          val len = (0.35 + 0.65 * (mag / maxMag)).toFloat() * maxArrow
          val start = Offset(sx(p.xs[i]), sy(p.ys[i]))
          val dx = (u / mag).toFloat() * len
          val dy = -(v / mag).toFloat() * len
          val end = Offset(start.x + dx, start.y + dy)
          drawLine(colors.info.copy(alpha = 0.72f), start, end, strokeWidth = 2f, cap = StrokeCap.Round)
          val head = 5.5f
          val ang = kotlin.math.atan2(dy.toDouble(), dx.toDouble())
          drawLine(colors.info, end, Offset(end.x - head * cos(ang - 0.5).toFloat(), end.y - head * sin(ang - 0.5).toFloat()), 1.8f)
          drawLine(colors.info, end, Offset(end.x - head * cos(ang + 0.5).toFloat(), end.y - head * sin(ang + 0.5).toFloat()), 1.8f)
        }
      }

      // Overlays (curves / loops / polygons)
      p.overlays.forEachIndexed { oIdx, ov ->
        if (ov.xs.size == 1 && ov.ys.size == 1) {
          drawCircle(overlayColors[oIdx], 6f, Offset(sx(ov.xs[0]), sy(ov.ys[0])))
        } else if (ov.xs.size > 1) {
          val path = Path()
          var started = false
          for (i in ov.xs.indices) {
            val x = ov.xs[i]; val y = ov.ys.getOrNull(i) ?: continue
            if (!x.isFinite() || !y.isFinite()) { started = false; continue }
            val pt = Offset(sx(x), sy(y))
            if (!started) { path.moveTo(pt.x, pt.y); started = true } else path.lineTo(pt.x, pt.y)
          }
          drawPath(path, overlayColors[oIdx], style = Stroke(width = 3f, cap = StrokeCap.Round))
        }
      }

      // Named discrete vectors
      p.vectors.forEachIndexed { vIdx, vec ->
        val start = Offset(sx(vec.x0), sy(vec.y0))
        val end = Offset(sx(vec.x0 + vec.dx), sy(vec.y0 + vec.dy))
        val c = vecColors[vIdx]
        drawLine(c, start, end, strokeWidth = 4f, cap = StrokeCap.Round)
        val dx = end.x - start.x; val dy = end.y - start.y
        if (dx * dx + dy * dy > 16f) {
          val ang = kotlin.math.atan2(dy.toDouble(), dx.toDouble())
          val head = 11f
          drawLine(c, end, Offset(end.x - head * cos(ang - 0.45).toFloat(), end.y - head * sin(ang - 0.45).toFloat()), 3.2f, cap = StrokeCap.Round)
          drawLine(c, end, Offset(end.x - head * cos(ang + 0.45).toFloat(), end.y - head * sin(ang + 0.45).toFloat()), 3.2f, cap = StrokeCap.Round)
        }
      }
    }
    if (p.vectors.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        p.vectors.forEach { vec ->
          Text(vec.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = colorForRole(vec.colorRole))
        }
      }
    }
  }
}

@Composable
private fun MathHeatmapCanvas(p: MathVisualPayload.ScalarHeatmap2D) {
  val colors = LabTokens.colors
  Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
    ChartHeader(p.title, p.xLabel, p.yLabel)
    val minVal = p.values.filter { it.isFinite() }.minOrNull() ?: 0.0
    val maxVal = p.values.filter { it.isFinite() }.maxOrNull() ?: 1.0
    val span = (maxVal - minVal).let { if (it < 1e-12) 1.0 else it }
    val absMax = maxOf(abs(minVal), abs(maxVal), 1e-12)
    val lowColor = colors.error
    val midColor = colors.surface
    val highColor = colors.info
    val seqLow = colors.surface
    val seqHigh = colors.success
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(210.dp)
        .padding(horizontal = 12.dp)
        .clip(RoundedCornerShape(8.dp))
        .semantics { contentDescription = "2D heatmap: ${p.title}" },
    ) {
      val cw = size.width / p.nx.toFloat()
      val ch = size.height / p.ny.toFloat()
      for (iy in 0 until p.ny) {
        for (ix in 0 until p.nx) {
          val v = p.values[iy * p.nx + ix]
          val cellColor = if (!v.isFinite()) colors.borderSubtle else if (p.diverging) {
            val t = (v / absMax).coerceIn(-1.0, 1.0).toFloat()
            if (t >= 0f) lerp(midColor, highColor, t) else lerp(midColor, lowColor, -t)
          } else {
            val t = ((v - minVal) / span).coerceIn(0.0, 1.0).toFloat()
            lerp(seqLow, seqHigh, t)
          }
          drawRect(cellColor, Offset(ix * cw, (p.ny - 1 - iy) * ch), Size(cw + 0.8f, ch + 0.8f))
        }
      }
      p.overlay?.let { ov ->
        val xs = ov.xs; val ys = ov.ys
        val xSpan = (p.xMax - p.xMin).coerceAtLeast(1e-9)
        val ySpan = (p.yMax - p.yMin).coerceAtLeast(1e-9)
        if (xs.size == 1 && ys.size == 1) {
          val px = ((xs[0] - p.xMin) / xSpan).toFloat() * size.width
          val py = size.height - ((ys[0] - p.yMin) / ySpan).toFloat() * size.height
          drawCircle(colors.surface, 8f, Offset(px, py))
          drawCircle(colors.warning, 5.5f, Offset(px, py))
        } else if (xs.size > 1) {
          val path = Path()
          xs.indices.forEach { i ->
            val px = ((xs[i] - p.xMin) / xSpan).toFloat() * size.width
            val py = size.height - ((ys[i] - p.yMin) / ySpan).toFloat() * size.height
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
          }
          drawPath(path, colors.warning, style = Stroke(3f))
        }
      }
    }
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("min: ${MathFmt.num(minVal, 2)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, fontFamily = FontFamily.Monospace)
      Text("max: ${MathFmt.num(maxVal, 2)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, fontFamily = FontFamily.Monospace)
    }
  }
}

@Composable
private fun MathBarChart(p: MathVisualPayload.BarChart) {
  val colors = LabTokens.colors
  val barColors = p.bars.map { colorForRole(it.colorRole) }
  Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
    ChartHeader(p.title, p.xLabel, p.yLabel)
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(195.dp)
        .padding(horizontal = 12.dp)
        .semantics { contentDescription = "Bar chart: ${p.title}" },
    ) {
      if (p.bars.isEmpty()) return@Canvas
      val maxV = maxOf(0.0, p.bars.maxOf { if (it.value.isFinite()) it.value else 0.0 })
      val minV = minOf(0.0, p.bars.minOf { if (it.value.isFinite()) it.value else 0.0 })
      val span = (maxV - minV).let { if (it < 1e-9) 1.0 else it }
      val pad = 12f
      val w = size.width - 2 * pad
      val h = size.height - 2 * pad
      val zeroY = pad + (maxV / span).toFloat() * h
      drawLine(colors.textMuted, Offset(pad, zeroY), Offset(pad + w, zeroY), 1.6f)
      val slot = w / p.bars.size.toFloat()
      val barW = slot * 0.62f
      p.bars.forEachIndexed { idx, bar ->
        val v = if (bar.value.isFinite()) bar.value else 0.0
        val y = pad + ((maxV - v) / span).toFloat() * h
        val top = minOf(y, zeroY)
        val bh = abs(zeroY - y).coerceAtLeast(2f)
        drawRect(barColors[idx], Offset(pad + slot * idx + (slot - barW) * 0.5f, top), Size(barW, bh))
      }
    }
    val labelIndices = visibleBarLabelIndices(p.bars.size, maxVisible = 10)
    if (p.bars.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.Top,
      ) {
        p.bars.forEachIndexed { idx, bar ->
          Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center,
          ) {
            if (idx in labelIndices) {
              Text(
                text = bar.label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Clip,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MathArgandCanvas(p: MathVisualPayload.ArgandPlot) {
  val colors = LabTokens.colors
  val vecColors = p.vectors.map { colorForRole(it.colorRole) }
  val poleColors = p.poles.map { colorForRole(it.colorRole) }
  val zeroColors = p.zeros.map { colorForRole(it.colorRole) }
  Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
    ChartHeader(p.title, "Re", "Im")
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(220.dp)
        .padding(horizontal = 12.dp)
        .semantics { contentDescription = "Argand complex plane: ${p.title}" },
    ) {
      val finiteSegments = splitFiniteSegments(p.curveXs, p.curveYs)
      val ptsX = buildList {
        p.vectors.forEach { v ->
          if (v.x0.isFinite()) add(v.x0)
          if (v.x0.isFinite() && v.dx.isFinite()) add(v.x0 + v.dx)
        }
        p.poles.forEach { if (it.x.isFinite()) add(it.x) }
        p.zeros.forEach { if (it.x.isFinite()) add(it.x) }
        finiteSegments.forEach { seg -> seg.forEach { add(it.first) } }
        if (p.showUnitCircle) { add(-1.5); add(1.5) }
      }
      val ptsY = buildList {
        p.vectors.forEach { v ->
          if (v.y0.isFinite()) add(v.y0)
          if (v.y0.isFinite() && v.dy.isFinite()) add(v.y0 + v.dy)
        }
        p.poles.forEach { if (it.y.isFinite()) add(it.y) }
        p.zeros.forEach { if (it.y.isFinite()) add(it.y) }
        finiteSegments.forEach { seg -> seg.forEach { add(it.second) } }
        if (p.showUnitCircle) { add(-1.5); add(1.5) }
      }
      val rMax = maxOf(1.5, ptsX.maxOfOrNull { abs(it) } ?: 1.5, ptsY.maxOfOrNull { abs(it) } ?: 1.5) * 1.15
      val side = min(size.width, size.height) - 24f
      val ox = (size.width - side) * 0.5f
      val oy = (size.height - side) * 0.5f
      fun sx(x: Double) = ox + side * 0.5f + (x / rMax).toFloat() * (side * 0.5f)
      fun sy(y: Double) = oy + side * 0.5f - (y / rMax).toFloat() * (side * 0.5f)

      drawRect(colors.surface, Offset(ox, oy), Size(side, side))
      drawLine(colors.textMuted, Offset(ox, sy(0.0)), Offset(ox + side, sy(0.0)), 1.5f)
      drawLine(colors.textMuted, Offset(sx(0.0), oy), Offset(sx(0.0), oy + side), 1.5f)
      if (p.showUnitCircle) {
        val radPx = (1.0 / rMax).toFloat() * (side * 0.5f)
        drawCircle(colors.borderSubtle, radPx, Offset(sx(0.0), sy(0.0)), style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
      }
      finiteSegments.forEach { seg ->
        if (seg.size > 1) {
          val path = Path()
          seg.forEachIndexed { idx, (x, y) ->
            val px = sx(x)
            val py = sy(y)
            if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
          }
          drawPath(path, colors.success, style = Stroke(2.6f))
        }
      }
      p.vectors.forEachIndexed { idx, v ->
        if (v.x0.isFinite() && v.y0.isFinite() && v.dx.isFinite() && v.dy.isFinite()) {
          val s = Offset(sx(v.x0), sy(v.y0))
          val e = Offset(sx(v.x0 + v.dx), sy(v.y0 + v.dy))
          drawLine(vecColors[idx], s, e, 3.6f, cap = StrokeCap.Round)
          drawCircle(vecColors[idx], 5f, e)
        }
      }
      p.poles.forEachIndexed { idx, m ->
        if (m.x.isFinite() && m.y.isFinite()) {
          val pt = Offset(sx(m.x), sy(m.y))
          val c = poleColors[idx]
          drawLine(c, Offset(pt.x - 8f, pt.y - 8f), Offset(pt.x + 8f, pt.y + 8f), 3f)
          drawLine(c, Offset(pt.x - 8f, pt.y + 8f), Offset(pt.x + 8f, pt.y - 8f), 3f)
        }
      }
      p.zeros.forEachIndexed { idx, m ->
        if (m.x.isFinite() && m.y.isFinite()) {
          val pt = Offset(sx(m.x), sy(m.y))
          val c = zeroColors[idx]
          drawCircle(colors.surface, radius = 7.5f, center = pt)
          drawCircle(c, radius = 7.5f, center = pt, style = Stroke(width = 3f))
        }
      }
    }
    if (p.vectors.isNotEmpty() || p.poles.isNotEmpty() || p.zeros.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        p.vectors.forEach { v ->
          Text(v.label, style = MaterialTheme.typography.labelSmall, color = colorForRole(v.colorRole), fontWeight = FontWeight.SemiBold)
        }
        if (p.poles.isNotEmpty()) {
          Text("× Pole", style = MaterialTheme.typography.labelSmall, color = colorForRole(p.poles.first().colorRole), fontWeight = FontWeight.SemiBold)
        }
        if (p.zeros.isNotEmpty()) {
          Text("○ Zero", style = MaterialTheme.typography.labelSmall, color = colorForRole(p.zeros.first().colorRole), fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}

@Composable
private fun MathMatrixView(p: MathVisualPayload.MatrixView) {
  val colors = LabTokens.colors
  Column(
    modifier = Modifier.fillMaxWidth().padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Text(p.title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
    Text(p.subtitle, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
    MatrixGrid(p.rowLabels, p.colLabels, p.values)
    p.secondaryTitle?.let { secTitle ->
      Text(secTitle, style = MaterialTheme.typography.labelLarge, color = colors.info)
      if (p.secondaryValues.isNotEmpty()) {
        MatrixGrid(p.secondaryRowLabels, p.secondaryColLabels, p.secondaryValues)
      }
    }
  }
}

@Composable
private fun MatrixGrid(
  rowLabels: List<String>,
  colLabels: List<String>,
  values: List<List<Double>>,
) {
  val colors = LabTokens.colors
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .background(colors.surface, RoundedCornerShape(10.dp))
      .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
      .padding(8.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    if (colLabels.isNotEmpty()) {
      Row(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(0.6f))
        colLabels.forEach { col ->
          Text(col, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        }
      }
    }
    values.forEachIndexed { r, row ->
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
          rowLabels.getOrElse(r) { "r${r + 1}" },
          modifier = Modifier.weight(0.6f),
          style = MaterialTheme.typography.labelSmall,
          color = colors.textMuted,
        )
        row.forEach { v ->
          Text(
            text = MathFmt.num(v, 3),
            modifier = Modifier.weight(1f).padding(vertical = 4.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = colors.textPrimary,
          )
        }
      }
    }
  }
}

@Composable
fun MathReadoutStrip(metrics: List<MathMetric>, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    metrics.take(3).forEach { metric ->
      Surface(
        color = colors.surfaceContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .weight(1f)
          .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp)),
      ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
          Text(metric.label, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(
            text = if (metric.unit.isNotEmpty()) "${metric.value} ${metric.unit}" else metric.value,
            style = MaterialTheme.typography.titleSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
fun MathNoteBanner(text: String, isError: Boolean = false) {
  val colors = LabTokens.colors
  val tint = if (isError) colors.error else colors.warning
  Surface(
    color = tint.copy(alpha = 0.12f),
    shape = RoundedCornerShape(10.dp),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.bodySmall,
      color = colors.textPrimary,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
    )
  }
}

@Composable
fun MathSlider(
  label: String,
  value: Double,
  range: ClosedFloatingPointRange<Double>,
  onValueChange: (Double) -> Unit,
  unit: String = "",
  decimals: Int = 2,
  testTag: String? = null,
) {
  val colors = LabTokens.colors
  Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
      Text(
        text = "${MathFmt.fixed(value, decimals)}${if (unit.isNotEmpty()) " $unit" else ""}",
        style = MaterialTheme.typography.labelMedium,
        fontFamily = FontFamily.Monospace,
        color = colors.textPrimary,
      )
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive).toFloat(),
      onValueChange = { onValueChange(it.toDouble()) },
      valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .let { if (testTag != null) it.testTag(testTag) else it },
    )
  }
}

@Composable
fun MathChoiceRow(
  label: String,
  options: List<String>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
) {
  val colors = LabTokens.colors
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      options.forEachIndexed { idx, opt ->
        FilterChip(
          selected = idx == selectedIndex,
          onClick = { onSelect(idx) },
          label = { Text(opt, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        )
      }
    }
  }
}
