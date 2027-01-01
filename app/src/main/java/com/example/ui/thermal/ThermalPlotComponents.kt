package com.example.ui.thermal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.physics.thermal.ThermalFmt
import com.example.physics.thermal.ThermalMetric
import com.example.physics.thermal.ThermalSeriesTone
import com.example.physics.thermal.ThermalVisualPayload
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Composable
internal fun toneColor(tone: ThermalSeriesTone): Color {
  val colors = LabTokens.colors
  return when (tone) {
    ThermalSeriesTone.PRIMARY -> colors.branches.accentFor(LabBranchId.THERMODYNAMICS)
    ThermalSeriesTone.SECONDARY -> colors.info
    ThermalSeriesTone.TERTIARY -> colors.branches.accentFor(LabBranchId.OPTICS)
    ThermalSeriesTone.WARNING -> colors.warning
    ThermalSeriesTone.SUCCESS -> colors.success
    ThermalSeriesTone.MUTED -> colors.textMuted
  }
}

/** Responsive Precision Bench stage renderer supporting line charts, closed P–V loops, bar charts, and 2D Ising spin lattices. */
@Composable
fun ThermalVisualStage(
  payload: ThermalVisualPayload,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  Column(
    modifier = modifier
      .fillMaxWidth()
      .clip(LabTokens.shapes.card)
      .background(colors.surface)
      .border(LabTokens.shapes.borderWidth, colors.borderSubtle, LabTokens.shapes.card)
      .padding(spacing.sm)
      .testTag("thermal_visual_stage"),
    verticalArrangement = Arrangement.spacedBy(spacing.xs),
  ) {
    when (payload) {
      is ThermalVisualPayload.LineChart -> ThermalLineChartBody(payload)
      is ThermalVisualPayload.BarChart -> ThermalBarChartBody(payload)
      is ThermalVisualPayload.SpinLattice2D -> ThermalSpinLatticeBody(payload)
    }
    if (payload.caption.isNotBlank()) {
      Text(
        text = payload.caption,
        style = LabTokens.typography.bodySecondary,
        color = colors.textMuted,
      )
    }
  }
}

@Composable
private fun ThermalLineChartBody(payload: ThermalVisualPayload.LineChart) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val resolvedSeries = payload.series.map { it to toneColor(it.tone) }
  val resolvedV = payload.verticalMarkers.map { it to toneColor(it.tone) }
  val resolvedH = payload.horizontalMarkers.map { it to toneColor(it.tone) }
  val loopColor = payload.closedLoop?.let { toneColor(it.tone) }

  // Compute safe axis bounds
  var xMin = Float.POSITIVE_INFINITY
  var xMax = Float.NEGATIVE_INFINITY
  var yMin = Float.POSITIVE_INFINITY
  var yMax = Float.NEGATIVE_INFINITY
  payload.series.forEach { s ->
    s.xs.forEach { if (it.isFinite()) { xMin = min(xMin, it); xMax = max(xMax, it) } }
    s.ys.forEach { if (it.isFinite()) { yMin = min(yMin, it); yMax = max(yMax, it) } }
  }
  payload.horizontalMarkers.forEach { if (it.y.isFinite()) { yMin = min(yMin, it.y); yMax = max(yMax, it.y) } }
  payload.verticalMarkers.forEach { if (it.x.isFinite()) { xMin = min(xMin, it.x); xMax = max(xMax, it.x) } }
  payload.xMinOverride?.let { xMin = it }
  payload.xMaxOverride?.let { xMax = it }
  payload.yMinOverride?.let { yMin = it }
  payload.yMaxOverride?.let { yMax = it }
  if (!xMin.isFinite() || !xMax.isFinite() || xMax - xMin < 1e-6f) {
    xMin = 0f; xMax = 1f
  }
  if (!yMin.isFinite() || !yMax.isFinite()) {
    yMin = 0f; yMax = 1f
  }
  if (abs(yMax - yMin) < 1e-6f) {
    yMin -= 1f; yMax += 1f
  } else if (payload.yMinOverride == null && payload.yMaxOverride == null) {
    val pad = (yMax - yMin) * 0.08f
    yMin -= pad
    yMax += pad
  }

  Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(payload.yLabel, style = LabTokens.typography.microLabel, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text("${ThermalFmt.fixed(yMax.toDouble(), 2)} max", style = LabTokens.typography.microLabel, color = colors.textMuted)
    }
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(210.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(colors.canvasBg)
        .padding(8.dp),
    ) {
      val gridColor = colors.divider
      val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
      Canvas(
        modifier = Modifier
          .fillMaxSize()
          .semantics { contentDescription = "${payload.yLabel} versus ${payload.xLabel}" },
      ) {
        val w = size.width
        val h = size.height
        for (i in 0..4) {
          val gy = h * i / 4f
          drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
          val gx = w * i / 4f
          drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
        }
        fun mapX(x: Float): Float = ((x - xMin) / (xMax - xMin)) * w
        fun mapY(y: Float): Float = h - ((y - yMin) / (yMax - yMin)) * h

        clipRect {
          resolvedH.forEach { (m, col) ->
            if (m.y.isFinite() && m.y in yMin..yMax) {
              val py = mapY(m.y)
              drawLine(col.copy(alpha = 0.7f), Offset(0f, py), Offset(w, py), strokeWidth = 1.6f, pathEffect = dashEffect)
            }
          }
          resolvedV.forEach { (m, col) ->
            if (m.x.isFinite() && m.x in xMin..xMax) {
              val px = mapX(m.x)
              drawLine(col.copy(alpha = 0.85f), Offset(px, 0f), Offset(px, h), strokeWidth = 1.8f, pathEffect = dashEffect)
            }
          }
          payload.closedLoop?.let { loop ->
            if (loop.xs.size > 2 && loopColor != null) {
              val lp = Path().apply {
                var started = false
                for (i in 0 until min(loop.xs.size, loop.ys.size)) {
                  if (loop.xs[i].isFinite() && loop.ys[i].isFinite()) {
                    val px = mapX(loop.xs[i])
                    val py = mapY(loop.ys[i])
                    if (!started) { moveTo(px, py); started = true } else { lineTo(px, py) }
                  }
                }
                if (started) close()
              }
              drawPath(lp, color = loopColor.copy(alpha = 0.18f))
              drawPath(lp, color = loopColor, style = Stroke(width = 2.6.dp.toPx()))
            }
          }
          resolvedSeries.forEach { (s, col) ->
            val n = min(s.xs.size, s.ys.size)
            if (n >= 2) {
              val strokePath = Path()
              var started = false
              var segFillPath: Path? = null
              var segStartX = 0f
              var segLastX = 0f
              var segPoints = 0
              fun flushFillSegment() {
                if (s.fillToBottom && !s.dashed && segFillPath != null && segPoints >= 2) {
                  segFillPath!!.lineTo(segLastX, h)
                  segFillPath!!.lineTo(segStartX, h)
                  segFillPath!!.close()
                  drawPath(segFillPath!!, color = col.copy(alpha = 0.14f))
                }
                segFillPath = null
                segPoints = 0
              }
              for (i in 0 until n) {
                val xv = s.xs[i]
                val yv = s.ys[i]
                if (xv.isFinite() && yv.isFinite()) {
                  val px = mapX(xv)
                  val py = mapY(yv)
                  if (!started) {
                    strokePath.moveTo(px, py)
                    started = true
                    if (s.fillToBottom && !s.dashed) {
                      segFillPath = Path().apply { moveTo(px, py) }
                      segStartX = px
                      segLastX = px
                      segPoints = 1
                    }
                  } else {
                    strokePath.lineTo(px, py)
                    if (s.fillToBottom && !s.dashed && segFillPath != null) {
                      segFillPath!!.lineTo(px, py)
                      segLastX = px
                      segPoints++
                    }
                  }
                } else {
                  if (started) {
                    flushFillSegment()
                    started = false
                  }
                }
              }
              if (started) flushFillSegment()
              drawPath(
                path = strokePath,
                color = col,
                style = Stroke(
                  width = s.strokeWidthDp.dp.toPx(),
                  cap = StrokeCap.Round,
                  pathEffect = if (s.dashed) dashEffect else null,
                ),
              )
            }
          }
        }
      }
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(ThermalFmt.fixed(xMin.toDouble(), 1), style = LabTokens.typography.microLabel, color = colors.textMuted)
      Text(payload.xLabel, style = LabTokens.typography.microLabel, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(ThermalFmt.fixed(xMax.toDouble(), 1), style = LabTokens.typography.microLabel, color = colors.textMuted)
    }
    // Scrollable legend row for all series + markers (no silent truncation; off-scale markers annotated)
    val legendItems = buildList {
      resolvedSeries.forEach { add(it.first.label to it.second) }
      resolvedV.forEach { (m, col) ->
        val suffix = if (m.x.isFinite() && m.x in xMin..xMax) "" else " (off-scale)"
        add((m.label + suffix) to col)
      }
      resolvedH.forEach { (m, col) ->
        if (!m.y.isFinite() || m.y !in yMin..yMax) {
          add("${m.label} (off-scale)" to col)
        }
      }
    }
    if (legendItems.isNotEmpty()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        legendItems.forEach { (label, col) ->
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(col))
            Text(label, style = LabTokens.typography.microLabel, color = colors.textSecondary, maxLines = 1)
          }
        }
      }
    }
  }
}

@Composable
private fun ThermalBarChartBody(payload: ThermalVisualPayload.BarChart) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  if (payload.bars.isEmpty()) {
    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
      Text("No data", style = LabTokens.typography.bodySecondary, color = colors.textMuted)
    }
    return
  }
  val resolved = payload.bars.map { it to toneColor(it.tone) }
  var bMin = if (payload.includeZeroBaseline) 0f else (payload.bars.minOfOrNull { it.value } ?: 0f)
  var bMax = payload.bars.maxOfOrNull { it.value } ?: 1f
  if (bMin > 0f && payload.includeZeroBaseline) bMin = 0f
  if (bMax < 0f && payload.includeZeroBaseline) bMax = 0f
  if (abs(bMax - bMin) < 1e-6f) { bMin -= 1f; bMax += 1f }
  val range = bMax - bMin

  Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
    Text(payload.yLabel, style = LabTokens.typography.microLabel, color = colors.textSecondary)
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(175.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(colors.canvasBg)
        .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
      val gridColor = colors.divider
      Canvas(modifier = Modifier.fillMaxSize()) {
        val zeroY = size.height - ((0f - bMin) / range).coerceIn(0f, 1f) * size.height
        drawLine(gridColor, Offset(0f, zeroY), Offset(size.width, zeroY), strokeWidth = 2f)
        val slot = size.width / resolved.size
        val barW = slot * 0.56f
        resolved.forEachIndexed { idx, (item, col) ->
          val cx = slot * idx + slot * 0.5f
          if (!item.value.isFinite()) return@forEachIndexed
          if (abs(item.value) < 1e-9f) {
            drawLine(
              color = col.copy(alpha = 0.65f),
              start = Offset(cx - barW / 2f, zeroY),
              end = Offset(cx + barW / 2f, zeroY),
              strokeWidth = 1.5f,
            )
          } else {
            val valY = size.height - ((item.value - bMin) / range).coerceIn(0f, 1f) * size.height
            val top = min(zeroY, valY)
            val bh = max(4f, abs(zeroY - valY))
            drawRoundRect(
              color = col,
              topLeft = Offset(cx - barW / 2f, top),
              size = Size(barW, bh),
              cornerRadius = CornerRadius(6f, 6f),
            )
          }
        }
      }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
      resolved.forEach { (item, col) ->
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
          Text(item.valueText, style = LabTokens.typography.microLabel.copy(fontWeight = FontWeight.SemiBold), color = col, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(item.label, style = LabTokens.typography.microLabel, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
      }
    }
  }
}

@Composable
private fun ThermalSpinLatticeBody(payload: ThermalVisualPayload.SpinLattice2D) {
  val colors = LabTokens.colors
  val upColor = colors.branches.accentFor(LabBranchId.THERMODYNAMICS)
  val downColor = colors.surfaceContainer
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(payload.headline, style = LabTokens.typography.telemetryCompact, color = colors.textPrimary)
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(210.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(colors.canvasBg)
        .padding(10.dp),
      contentAlignment = Alignment.Center,
    ) {
      Canvas(modifier = Modifier.size(190.dp)) {
        val n = payload.size.coerceAtLeast(1)
        val cell = size.width / n
        val gap = 2f
        for (r in 0 until n) {
          for (c in 0 until n) {
            val s = payload.spins.getOrElse(r * n + c) { -1 }
            drawRoundRect(
              color = if (s > 0) upColor else downColor,
              topLeft = Offset(c * cell + gap * 0.5f, r * cell + gap * 0.5f),
              size = Size(cell - gap, cell - gap),
              cornerRadius = CornerRadius(3f, 3f),
            )
          }
        }
      }
    }
  }
}

/** 3-tile coherent SI readout strip displayed immediately beneath the simulation stage. */
@Composable
fun ThermalReadoutStrip(
  metrics: List<ThermalMetric>,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.THERMODYNAMICS)
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
  ) {
    metrics.take(3).forEach { m ->
      Column(
        modifier = Modifier
          .weight(1f)
          .clip(LabTokens.shapes.control)
          .background(if (m.highlight) colors.branches.containerFor(accent) else colors.surfaceContainer)
          .border(
            LabTokens.shapes.borderWidth,
            if (m.highlight) accent.copy(alpha = 0.5f) else colors.borderSubtle,
            LabTokens.shapes.control,
          )
          .padding(horizontal = spacing.xs, vertical = spacing.xs),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(m.label, style = LabTokens.typography.microLabel, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          text = if (m.unit.isNotBlank()) "${m.value} ${m.unit}" else m.value,
          style = LabTokens.typography.telemetryCompact.copy(fontWeight = FontWeight.SemiBold),
          color = if (m.highlight) accent else colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

/** Reusable Precision Bench slider with minimum 48dp touch height and live value badge. */
@Composable
fun ThermalSlider(
  label: String,
  value: Double,
  range: ClosedFloatingPointRange<Float>,
  valueText: String,
  onValueChange: (Double) -> Unit,
  testTag: String,
  steps: Int = 0,
) {
  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(LabBranchId.THERMODYNAMICS)
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(label, style = LabTokens.typography.label, color = colors.textSecondary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
      Spacer(Modifier.width(8.dp))
      Text(valueText, style = LabTokens.typography.telemetryCompact, color = accent)
    }
    Slider(
      value = value.toFloat().coerceIn(range.start, range.endInclusive),
      onValueChange = { onValueChange(it.toDouble()) },
      valueRange = range,
      steps = steps,
      colors = SliderDefaults.colors(
        thumbColor = accent,
        activeTrackColor = accent,
        inactiveTrackColor = colors.borderSubtle,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .testTag(testTag),
    )
  }
}

@Composable
fun ThermalNoteBanner(text: String) {
  val colors = LabTokens.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(LabTokens.shapes.control)
      .background(colors.warningContainer)
      .border(LabTokens.shapes.borderWidth, colors.warning.copy(alpha = 0.4f), LabTokens.shapes.control)
      .padding(10.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = colors.warning, modifier = Modifier.size(18.dp))
    Text(text, style = LabTokens.typography.bodySecondary, color = colors.textPrimary)
  }
}
