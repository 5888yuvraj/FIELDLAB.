package com.example.ui.fluids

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
import com.example.physics.fluids.*
import com.example.ui.designsystem.LabTokens
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private val FluidDash = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)
private val FluidCyan = Color(0xFF38BDF8)
private val FluidAmber = Color(0xFFF59E0B)
private val FluidGreen = Color(0xFF34D399)
private val FluidRed = Color(0xFFF87171)

/**
 * Precision dark-instrument Canvas renderer for Branch `F`, Group `F-A` (`F1–F8`).
 * Renders strictly pre-computed [FluidFundamentalsFacade] DTOs.
 */
@Composable
fun FluidStageCanvas(
  mode: FluidMode,
  snapshot: FluidDisplaySnapshot,
  accentColor: Color,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val tm = rememberTextMeasurer()

  if (snapshot.errorMessage != null) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(colors.surfaceContainer.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
        .border(1.dp, colors.error.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
        .padding(LabTokens.spacing.md)
        .testTag("fluid_error_panel"),
      contentAlignment = Alignment.Center,
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
        Text("INVALID INPUT", style = LabTokens.typography.microLabel, color = colors.error)
        Text(snapshot.errorMessage, style = LabTokens.typography.bodySecondary, color = colors.textSecondary)
      }
    }
    return
  }

  val gridColor = colors.borderSubtle.copy(alpha = 0.4f)
  val axisColor = colors.textMuted.copy(alpha = 0.72f)
  val tp = colors.textPrimary

  Box(modifier = modifier.fillMaxSize()) {
    Canvas(
      modifier = Modifier
        .fillMaxSize()
        .semantics { this.contentDescription = contentDescription }
        .testTag("fluid_stage_canvas"),
    ) {
      val step = (min(size.width, size.height) / 9f).coerceAtLeast(28f)
      var gx = step
      while (gx < size.width) { drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), 1f); gx += step }
      var gy = step
      while (gy < size.height) { drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), 1f); gy += step }

      when (val p = snapshot.payload) {
        is FluidVisualPayload.StatesOfMatter -> drawStatesOfMatter(p.eval, accentColor, axisColor, tp, tm)
        is FluidVisualPayload.Density -> drawDensity(p.eval, accentColor, axisColor, tp, tm)
        is FluidVisualPayload.RelativeDensity -> drawRelativeDensity(p.eval, accentColor, axisColor, tp, tm)
        is FluidVisualPayload.Pressure -> drawPressure(p.eval, accentColor, axisColor, tp, tm)
        is FluidVisualPayload.Hydrostatic -> drawHydrostatic(p.eval, accentColor, axisColor, tp, tm)
        is FluidVisualPayload.PressureDepth -> drawPressureDepth(p.eval, accentColor, axisColor, tp, tm)
        is FluidVisualPayload.Pascal -> drawPascalHydraulics(p.eval, p.phase, null, accentColor, axisColor, tp, tm)
        is FluidVisualPayload.HydraulicPress -> drawPascalHydraulics(p.eval.base, p.phase, p.eval, accentColor, axisColor, tp, tm)
        null -> Unit
        else -> drawFluidCi10Extension(p, accentColor, axisColor, tp, tm)
      }
    }

    Box(
      modifier = Modifier
        .align(Alignment.TopEnd)
        .padding(8.dp)
        .background(colors.surface.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
        .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
        .padding(horizontal = 8.dp, vertical = 3.dp)
        .testTag("fluid_stage_badge_${mode.curriculumId.lowercase()}"),
    ) {
      Text(text = "${mode.curriculumId} · ${snapshot.regimeLabel}", style = LabTokens.typography.microLabel, color = accentColor)
    }
  }
}

internal fun DrawScope.drawLabel(tm: TextMeasurer, text: String, x: Float, y: Float, color: Color, fontSizeSp: Float = 10.5f) {
  drawText(
    textMeasurer = tm,
    text = text,
    topLeft = Offset(x, y),
    style = TextStyle(color = color, fontSize = fontSizeSp.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
  )
}

private fun DrawScope.drawStatesOfMatter(e: StatesOfMatterEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  // Left: particle packing diagram
  val boxX = 28f; val boxY = 52f; val boxS = min(size.width * 0.36f, size.height - 96f)
  drawRect(axis.copy(alpha = 0.5f), Offset(boxX, boxY), Size(boxS, boxS), style = Stroke(2f))
  val (rows, cols, jitter) = when (e.preset.phaseLabel) {
    "SOLID" -> Triple(5, 5, 0f)
    "LIQUID" -> Triple(4, 5, 5f)
    else -> Triple(3, 3, 14f)
  }
  val dx = boxS / (cols + 1); val dy = boxS / (rows + 1)
  for (r in 1..rows) for (c in 1..cols) {
    val px = boxX + c * dx + if (r % 2 == 0) jitter * 0.45f else -jitter * 0.3f
    val py = boxY + r * dy + if (c % 2 == 0) -jitter * 0.35f else jitter * 0.25f
    drawCircle(accent.copy(alpha = if (e.preset.phaseLabel == "GAS") 0.65f else 0.9f), if (e.preset.phaseLabel == "SOLID") 9f else 7f, Offset(px, py))
  }
  drawLabel(tm, e.preset.label, boxX, boxY - 22f, tp)

  // Right: shear stress response curve
  val px0 = size.width * 0.48f; val py0 = 56f; val pw = size.width * 0.46f; val ph = size.height - 104f
  drawLine(axis, Offset(px0, py0 + ph), Offset(px0 + pw, py0 + ph), 1.5f)
  drawLine(axis, Offset(px0, py0), Offset(px0, py0 + ph), 1.5f)
  val maxX = e.responseCurve.maxOfOrNull { it.first }?.coerceAtLeast(1e-6) ?: 1.0
  val maxY = e.responseCurve.maxOfOrNull { it.second }?.coerceAtLeast(1e-6) ?: 1.0
  val path = Path()
  e.responseCurve.forEachIndexed { idx, (x, y) ->
    val sx = px0 + (x / maxX * pw).toFloat()
    val sy = py0 + ph - (y / maxY * ph).toFloat()
    if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
  }
  drawPath(path, if (e.preset.isFluid) accent else FluidAmber, style = Stroke(3f, cap = StrokeCap.Round))
  drawLabel(tm, if (e.preset.isFluid) "τ = μγ̇ (continuous flow)" else "τ = Gγ (elastic resistance)", px0, py0 - 22f, tp)
}

private fun DrawScope.drawDensity(e: DensityEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val tx = 38f; val ty = 56f; val tw = size.width * 0.36f; val th = size.height - 108f
  val slices = 16
  val sliceH = th / slices
  val maxRho = e.profile.maxOfOrNull { it.second }?.coerceAtLeast(1.0) ?: 1000.0
  for (i in 0 until slices) {
    val rho = e.profile.getOrNull(i)?.second ?: e.densityKgM3
    val frac = (rho / maxRho).toFloat().coerceIn(0.15f, 1f)
    drawRect(accent.copy(alpha = 0.2f + 0.65f * frac), Offset(tx, ty + i * sliceH), Size(tw, sliceH + 1f))
  }
  drawRect(axis, Offset(tx, ty), Size(tw, th), style = Stroke(2f))
  drawLabel(tm, "ρ = ${String.format(Locale.US, "%.1f", e.densityKgM3)} kg/m³", tx, ty - 22f, tp)

  // Depth profile on right
  val px0 = size.width * 0.52f; val pw = size.width * 0.42f
  drawLine(axis, Offset(px0, ty + th), Offset(px0 + pw, ty + th), 1.5f)
  drawLine(axis, Offset(px0, ty), Offset(px0, ty + th), 1.5f)
  val path = Path()
  e.profile.forEachIndexed { idx, (z, rho) ->
    val sx = px0 + (rho / (maxRho * 1.15) * pw).toFloat()
    val sy = ty + (z * th).toFloat()
    if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
  }
  drawPath(path, FluidCyan, style = Stroke(3f, cap = StrokeCap.Round))
  drawLabel(tm, "ρ(z) profile${if (e.stratified) " (stratified)" else " (uniform)"}", px0, ty - 22f, tp)
}

private fun DrawScope.drawRelativeDensity(e: RelativeDensityEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val tx = 44f; val ty = 56f; val tw = size.width * 0.36f; val th = size.height - 104f
  val waterTop = ty + th * 0.22f
  drawRect(FluidCyan.copy(alpha = 0.25f), Offset(tx, waterTop), Size(tw, ty + th - waterTop))
  drawRect(axis, Offset(tx, ty), Size(tw, th), style = Stroke(2f))
  val blockS = min(tw, th) * 0.34f
  val blockTop = if (e.floatsInReference) {
    val sub = (e.submergedFractionIfFloating ?: 0.5).toFloat().coerceIn(0.05f, 0.99f)
    waterTop - blockS * (1f - sub)
  } else {
    ty + th - blockS - 4f
  }
  drawRect(if (e.floatsInReference) FluidGreen.copy(alpha = 0.85f) else FluidAmber.copy(alpha = 0.85f), Offset(tx + (tw - blockS) * 0.5f, blockTop), Size(blockS, blockS))
  drawLabel(tm, if (e.floatsInReference) "FLOATS" else "SINKS", tx + 8f, ty - 22f, tp)

  // Comparison bar chart on right
  val bx = size.width * 0.52f; val bw = size.width * 0.14f
  val maxRho = max(e.sampleDensityKgM3, e.referenceDensityKgM3).coerceAtLeast(1.0)
  val hSamp = (e.sampleDensityKgM3 / maxRho * th).toFloat()
  val hRef = (e.referenceDensityKgM3 / maxRho * th).toFloat()
  drawRect(accent, Offset(bx, ty + th - hSamp), Size(bw, hSamp))
  drawRect(FluidCyan, Offset(bx + bw + 32f, ty + th - hRef), Size(bw, hRef))
  drawLabel(tm, "Sample\nRD=${String.format(Locale.US, "%.2f", e.relativeDensity)}", bx, ty + th + 8f, tp)
  drawLabel(tm, "Ref", bx + bw + 38f, ty + th + 8f, tp)
}

private fun DrawScope.drawPressure(e: PressureEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val cx = size.width * 0.28f; val cy = size.height * 0.65f
  val plateW = (40f + (e.areaM2 / 0.20 * 140.0).toFloat()).coerceIn(36f, size.width * 0.36f)
  drawRect(FluidCyan.copy(alpha = 0.7f), Offset(cx - plateW / 2f, cy), Size(plateW, 14f))
  val nArrows = 5
  for (i in 0 until nArrows) {
    val ax = cx - plateW * 0.4f + plateW * 0.8f * i / (nArrows - 1)
    drawLine(FluidAmber, Offset(ax, cy - 58f), Offset(ax, cy - 4f), 3f, cap = StrokeCap.Round)
    drawLine(FluidAmber, Offset(ax - 5f, cy - 12f), Offset(ax, cy - 4f), 2.5f)
    drawLine(FluidAmber, Offset(ax + 5f, cy - 12f), Offset(ax, cy - 4f), 2.5f)
  }
  drawLabel(tm, "F = ${String.format(Locale.US, "%.0f", e.forceN)} N, A = ${String.format(Locale.US, "%.3f", e.areaM2)} m²", 28f, cy + 28f, tp)

  val px0 = size.width * 0.52f; val py0 = 56f; val pw = size.width * 0.42f; val ph = size.height - 104f
  drawLine(axis, Offset(px0, py0 + ph), Offset(px0 + pw, py0 + ph), 1.5f)
  drawLine(axis, Offset(px0, py0), Offset(px0, py0 + ph), 1.5f)
  val maxP = e.comparisonCurve.maxOfOrNull { it.second }?.coerceAtLeast(1.0) ?: 100.0
  val path = Path()
  e.comparisonCurve.forEachIndexed { idx, (a, pKpa) ->
    val sx = px0 + ((a - 0.01) / 0.19 * pw).toFloat().coerceIn(0f, pw)
    val sy = py0 + ph - (pKpa / maxP * ph).toFloat().coerceIn(0f, ph)
    if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
  }
  drawPath(path, accent, style = Stroke(3f, cap = StrokeCap.Round))
  val qx = px0 + ((e.areaM2 - 0.01) / 0.19 * pw).toFloat().coerceIn(0f, pw)
  val qy = py0 + ph - (e.pressureKPa / maxP * ph).toFloat().coerceIn(0f, ph)
  drawCircle(FluidAmber, 7f, Offset(qx, qy))
  drawLabel(tm, "P(A) = F/A curve (kPa)", px0, py0 - 22f, tp)
}

private fun DrawScope.drawHydrostatic(e: HydrostaticEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val tx = 36f; val ty = 52f; val tw = size.width * 0.36f; val th = size.height - 96f
  var zCur = 0.0
  val layerColors = listOf(FluidAmber.copy(alpha = 0.45f), FluidCyan.copy(alpha = 0.40f), accent.copy(alpha = 0.45f))
  e.layers.forEachIndexed { idx, layer ->
    val yTop = ty + (zCur / e.totalDepthM * th).toFloat()
    val lh = (layer.thicknessM / e.totalDepthM * th).toFloat()
    drawRect(layerColors[idx % layerColors.size], Offset(tx, yTop), Size(tw, lh))
    drawLabel(tm, layer.preset.label, tx + 6f, yTop + 4f, tp, 9.5f)
    zCur += layer.thicknessM
  }
  drawRect(axis, Offset(tx, ty), Size(tw, th), style = Stroke(2f))
  val probeY = ty + (e.queryDepthM / e.totalDepthM * th).toFloat()
  drawLine(FluidRed, Offset(tx, probeY), Offset(tx + tw, probeY), 2f, pathEffect = FluidDash)
  drawCircle(FluidRed, 6f, Offset(tx + tw * 0.5f, probeY))

  val px0 = size.width * 0.50f; val pw = size.width * 0.44f
  val maxP = e.depthProfileAbsKPa.maxOfOrNull { it.second }?.coerceAtLeast(100.0) ?: 200.0
  drawLine(axis, Offset(px0, ty + th), Offset(px0 + pw, ty + th), 1.5f)
  drawLine(axis, Offset(px0, ty), Offset(px0, ty + th), 1.5f)
  val pathGauge = Path()
  e.depthProfileGaugeKPa.forEachIndexed { idx, (z, pKpa) ->
    val sx = px0 + (pKpa / maxP * pw).toFloat()
    val sy = ty + (z / e.totalDepthM * th).toFloat()
    if (idx == 0) pathGauge.moveTo(sx, sy) else pathGauge.lineTo(sx, sy)
  }
  drawPath(pathGauge, accent, style = Stroke(2.8f, cap = StrokeCap.Round))
  val pathAbs = Path()
  e.depthProfileAbsKPa.forEachIndexed { idx, (z, pKpa) ->
    val sx = px0 + (pKpa / maxP * pw).toFloat()
    val sy = ty + (z / e.totalDepthM * th).toFloat()
    if (idx == 0) pathAbs.moveTo(sx, sy) else pathAbs.lineTo(sx, sy)
  }
  drawPath(pathAbs, FluidAmber, style = Stroke(2.2f, pathEffect = FluidDash))
  drawLabel(tm, "Gauge (solid) vs Abs P (dashed)", px0, ty - 22f, tp)
}

private fun DrawScope.drawPressureDepth(e: PressureDepthComparisonEval, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val px0 = 48f; val py0 = 56f; val pw = size.width - 96f; val ph = size.height - 104f
  drawLine(axis, Offset(px0, py0 + ph), Offset(px0 + pw, py0 + ph), 1.5f)
  drawLine(axis, Offset(px0, py0), Offset(px0, py0 + ph), 1.5f)
  val maxD = max(e.primary.totalDepthM, e.secondary.totalDepthM).coerceAtLeast(1.0)
  val maxP = max(
    e.primary.depthProfileGaugeKPa.maxOfOrNull { it.second } ?: 10.0,
    e.secondary.depthProfileGaugeKPa.maxOfOrNull { it.second } ?: 10.0,
  ).coerceAtLeast(10.0)

  fun drawCurve(pts: List<Pair<Double, Double>>, c: Color, dash: PathEffect? = null) {
    val path = Path()
    pts.forEachIndexed { idx, (z, pKpa) ->
      val sx = px0 + (z / maxD * pw).toFloat()
      val sy = py0 + ph - (pKpa / maxP * ph).toFloat()
      if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
    }
    drawPath(path, c, style = Stroke(3f, cap = StrokeCap.Round, pathEffect = dash))
  }
  drawCurve(e.primary.depthProfileGaugeKPa, FluidCyan)
  drawCurve(e.secondary.depthProfileGaugeKPa, FluidAmber, FluidDash)
  val qx = px0 + (e.primary.queryDepthM / maxD * pw).toFloat()
  drawLine(axis.copy(alpha = 0.6f), Offset(qx, py0), Offset(qx, py0 + ph), 1.5f, pathEffect = FluidDash)
  drawLabel(tm, "${e.primaryLabel} (cyan) vs ${e.secondaryLabel} (amber)", px0, py0 - 22f, tp)
}

private fun DrawScope.drawPascalHydraulics(e: PascalLawEval, phase: Double, press: HydraulicPressEval?, accent: Color, axis: Color, tp: Color, tm: TextMeasurer) {
  val baseY = size.height * 0.78f
  val c1x = size.width * 0.22f; val c1w = 48f
  val c2x = size.width * 0.54f; val c2w = (72f + (e.idealMechanicalAdvantage * 6.0).toFloat()).coerceIn(72f, size.width * 0.34f)
  val strokeDown = (phase.coerceIn(0.0, 1.0) * 46.0).toFloat()
  val liftUp = (strokeDown / e.idealMechanicalAdvantage.toFloat().coerceAtLeast(1f)).coerceAtMost(42f)

  // Connecting fluid chamber
  drawRect(FluidCyan.copy(alpha = 0.35f), Offset(c1x, baseY - 24f), Size(c2x + c2w - c1x, 24f))
  drawRect(FluidCyan.copy(alpha = 0.4f), Offset(c1x, baseY - 110f + strokeDown), Size(c1w, 86f - strokeDown))
  drawRect(FluidCyan.copy(alpha = 0.4f), Offset(c2x, baseY - 82f - liftUp), Size(c2w, 58f + liftUp))
  drawRect(axis, Offset(c1x, baseY - 120f), Size(c1w, 120f), style = Stroke(2f))
  drawRect(axis, Offset(c2x, baseY - 140f), Size(c2w, 140f), style = Stroke(2f))

  // Pistons
  drawRect(FluidAmber, Offset(c1x + 2f, baseY - 118f + strokeDown), Size(c1w - 4f, 12f))
  drawRect(accent, Offset(c2x + 2f, baseY - 94f - liftUp), Size(c2w - 4f, 14f))

  drawLabel(tm, "F₁=${String.format(Locale.US, "%.0fN", e.inputForceN)}", c1x, baseY - 140f, tp)
  drawLabel(tm, "F₂=${String.format(Locale.US, "%.0fN", e.actualOutputForceN)}", c2x, baseY - 162f, tp)
  val footer = if (press != null) {
    "W_in=${String.format(Locale.US, "%.0fJ", press.totalInputWorkJ)}  W_out=${String.format(Locale.US, "%.0fJ", press.totalUsefulOutputWorkJ)}  (${press.strokeCount} strokes)"
  } else {
    "ΔP=${String.format(Locale.US, "%.1f kPa", e.transmittedPressurePa / 1000.0)}  ·  A₁d₁ = A₂d₂"
  }
  drawLabel(tm, footer, 28f, baseY + 18f, tp)
}
