package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.FrequencySweepResult
import com.example.physics.waves.ResonancePeakResult
import com.example.physics.waves.SteadyStateResponse
import com.example.physics.waves.SweepSpacing
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Graph A — Amplitude response `A(ω)` versus driving angular frequency `ω (rad/s)`.
 *
 * Strictly renders finite samples from Stage 6E [FrequencySweepResult], marks natural frequency
 * (`ω₀`), theoretical resonance peak (`NonzeroPeak` or `UndampedUnbounded` location), sampled
 * maximum separately, singular unbounded samples safely, and current driving frequency when within
 * the sweep window.
 */
@Composable
fun FrequencyAmplitudeGraphCard(
  result: FrequencySweepResult,
  currentDrivingPoint: CurrentFrequencyPoint?,
  modifier: Modifier = Modifier,
) {
  val tracePath = remember { Path() }
  val diamondPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }
  val contentDesc = stringResource(R.string.cd_freq_amplitude_graph)
  val cfg = result.config

  // Compute strictly finite vertical axis ceiling from bounded samples and theoretical peak.
  var maxFiniteAmp = 0.0
  for (sample in result.samples) {
    val resp = sample.response
    if (resp is SteadyStateResponse.Bounded && resp.amplitude.isFinite() && resp.amplitude > maxFiniteAmp) {
      maxFiniteAmp = resp.amplitude
    }
  }
  val peakResult = result.analyticalResonance.result
  if (peakResult is ResonancePeakResult.NonzeroPeak &&
    peakResult.peakAmplitude.isFinite() &&
    peakResult.resonanceFrequency in cfg.minFrequency..cfg.maxFrequency
  ) {
    maxFiniteAmp = max(maxFiniteAmp, peakResult.peakAmplitude)
  }
  val yMax = if (maxFiniteAmp > 1e-12) maxFiniteAmp * 1.15 else 1.0
  val midFreq = axisMidFrequency(cfg.minFrequency, cfg.maxFrequency, cfg.spacing)

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabSurfaceElevated.copy(alpha = 0.7f))
          .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.freq_graph_amplitude_title),
          style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp),
          color = LabTextPrimary,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (result.containsUnboundedSample) {
            Text(
              text = "SINGULARITY",
              style = MonoReadoutStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.SemiBold),
              color = LabDanger,
              modifier = Modifier.testTag("freq_singularity_badge"),
            )
          }
          Text(
            text = if (cfg.spacing == SweepSpacing.LOGARITHMIC) "LOG ω" else "LINEAR ω",
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(start = 6.dp, end = 10.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier
            .height(148.dp)
            .padding(end = 4.dp),
          verticalArrangement = Arrangement.SpaceBetween,
          horizontalAlignment = Alignment.End,
        ) {
          Text(formatAxisAmp(yMax), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
          Text(formatAxisAmp(yMax * 0.5), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
          Text("0.00", style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextSecondary)
        }

        Canvas(
          modifier = Modifier
            .weight(1f)
            .height(148.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("freq_amplitude_graph"),
        ) {
          val w = size.width
          val h = size.height
          val topPad = 8.dp.toPx()
          val botPad = 6.dp.toPx()
          val plotH = max(1f, h - topPad - botPad)
          val baseY = h - botPad

          for (i in 0..4) {
            val gx = w * (i / 4f)
            drawLine(GridMinorColor, Offset(gx, topPad), Offset(gx, baseY), strokeWidth = 1f)
          }
          drawLine(GridMajorColor, Offset(0f, topPad), Offset(w, topPad), strokeWidth = 1f)
          drawLine(GridMajorColor, Offset(0f, topPad + plotH * 0.5f), Offset(w, topPad + plotH * 0.5f), strokeWidth = 1f)
          drawLine(LabTextSecondary.copy(alpha = 0.6f), Offset(0f, baseY), Offset(w, baseY), strokeWidth = 1.2.dp.toPx())

          // Natural frequency ω₀ vertical dashed reference line
          FrequencyResponseController.normalizedFrequencyX(
            result.analyticalResonance.naturalFrequency,
            cfg.minFrequency,
            cfg.maxFrequency,
            cfg.spacing,
          )?.takeIf { it in 0f..1f }?.let { normX ->
            val xPx = normX * w
            drawLine(
              color = LabTextSecondary.copy(alpha = 0.75f),
              start = Offset(xPx, topPad),
              end = Offset(xPx, baseY),
              strokeWidth = 1.3.dp.toPx(),
              pathEffect = dashEffect,
            )
          }

          // Sampled amplitude curve (broken cleanly around any UnboundedResonance sample)
          tracePath.reset()
          var segmentOpen = false
          for (sample in result.samples) {
            val normX = FrequencyResponseController.normalizedFrequencyX(
              sample.angularFrequency,
              cfg.minFrequency,
              cfg.maxFrequency,
              cfg.spacing,
            ) ?: continue
            if (normX !in 0f..1f) continue
            val xPx = normX * w
            when (val resp = sample.response) {
              is SteadyStateResponse.Bounded -> {
                if (!resp.amplitude.isFinite()) {
                  segmentOpen = false
                } else {
                  val yNorm = (resp.amplitude / yMax).coerceIn(0.0, 1.0).toFloat()
                  val yPx = baseY - yNorm * plotH
                  if (!segmentOpen) {
                    tracePath.moveTo(xPx, yPx)
                    segmentOpen = true
                  } else {
                    tracePath.lineTo(xPx, yPx)
                  }
                }
              }
              is SteadyStateResponse.UnboundedResonance -> {
                segmentOpen = false
                drawLine(
                  color = LabDanger.copy(alpha = 0.85f),
                  start = Offset(xPx, topPad),
                  end = Offset(xPx, baseY),
                  strokeWidth = 1.8.dp.toPx(),
                  pathEffect = dashEffect,
                )
                drawCircle(color = LabDanger, radius = 4.5.dp.toPx(), center = Offset(xPx, topPad + 2.dp.toPx()))
              }
            }
          }
          drawPath(
            path = tracePath,
            color = LabCyan,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )

          // Theoretical resonance marker (distinct violet diamond or singular red marker)
          when (peakResult) {
            is ResonancePeakResult.NonzeroPeak -> {
              val normX = FrequencyResponseController.normalizedFrequencyX(
                peakResult.resonanceFrequency,
                cfg.minFrequency,
                cfg.maxFrequency,
                cfg.spacing,
              )
              if (normX != null && normX in 0f..1f && peakResult.peakAmplitude.isFinite()) {
                val xPx = normX * w
                val yPx = baseY - (peakResult.peakAmplitude / yMax).coerceIn(0.0, 1.0).toFloat() * plotH
                val r = 6.dp.toPx()
                diamondPath.reset()
                diamondPath.moveTo(xPx, yPx - r)
                diamondPath.lineTo(xPx + r, yPx)
                diamondPath.lineTo(xPx, yPx + r)
                diamondPath.lineTo(xPx - r, yPx)
                diamondPath.close()
                drawPath(path = diamondPath, color = LabViolet)
                drawPath(path = diamondPath, color = LabCanvasBg, style = Stroke(width = 1.2.dp.toPx()))
              }
            }
            is ResonancePeakResult.UndampedUnbounded -> {
              val normX = FrequencyResponseController.normalizedFrequencyX(
                peakResult.naturalFrequency,
                cfg.minFrequency,
                cfg.maxFrequency,
                cfg.spacing,
              )
              if (normX != null && normX in 0f..1f) {
                val xPx = normX * w
                drawLine(
                  color = LabDanger,
                  start = Offset(xPx, topPad),
                  end = Offset(xPx, baseY),
                  strokeWidth = 2.dp.toPx(),
                  pathEffect = dashEffect,
                )
              }
            }
            is ResonancePeakResult.MaxAtZeroFrequency,
            is ResonancePeakResult.ZeroForce,
            -> Unit
          }

          // Sampled maximum marker (distinct amber square — never conflated with theoretical peak)
          result.sampledMaximum?.let { maxSample ->
            val resp = maxSample.response
            val normX = FrequencyResponseController.normalizedFrequencyX(
              maxSample.angularFrequency,
              cfg.minFrequency,
              cfg.maxFrequency,
              cfg.spacing,
            )
            if (normX != null && normX in 0f..1f && resp is SteadyStateResponse.Bounded && resp.amplitude.isFinite()) {
              val xPx = normX * w
              val yPx = baseY - (resp.amplitude / yMax).coerceIn(0.0, 1.0).toFloat() * plotH
              val halfSq = 4.dp.toPx()
              drawRect(
                color = LabAmber,
                topLeft = Offset(xPx - halfSq, yPx - halfSq),
                size = Size(halfSq * 2f, halfSq * 2f),
              )
              drawRect(
                color = LabCanvasBg,
                topLeft = Offset(xPx - halfSq, yPx - halfSq),
                size = Size(halfSq * 2f, halfSq * 2f),
                style = Stroke(width = 1.dp.toPx()),
              )
            }
          }

          // Current driving frequency marker (distinct coral vertical line + circle)
          currentDrivingPoint?.let { curr ->
            val normX = FrequencyResponseController.normalizedFrequencyX(
              curr.angularFrequency,
              cfg.minFrequency,
              cfg.maxFrequency,
              cfg.spacing,
            )
            if (normX != null && normX in 0f..1f) {
              val xPx = normX * w
              drawLine(
                color = LabCoral.copy(alpha = 0.8f),
                start = Offset(xPx, topPad),
                end = Offset(xPx, baseY),
                strokeWidth = 1.4.dp.toPx(),
              )
              when (val resp = curr.response) {
                is SteadyStateResponse.Bounded -> {
                  if (resp.amplitude.isFinite()) {
                    val yPx = baseY - (resp.amplitude / yMax).coerceIn(0.0, 1.0).toFloat() * plotH
                    drawCircle(color = LabCoral.copy(alpha = 0.3f), radius = 7.dp.toPx(), center = Offset(xPx, yPx))
                    drawCircle(color = LabCoral, radius = 3.5.dp.toPx(), center = Offset(xPx, yPx))
                  }
                }
                is SteadyStateResponse.UnboundedResonance -> {
                  drawCircle(color = LabDanger, radius = 5.dp.toPx(), center = Offset(xPx, topPad + 2.dp.toPx()))
                }
              }
            }
          }
        }
      }

      // X-axis tick labels (rad/s)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(start = 42.dp, end = 10.dp, bottom = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(formatAxisFreq(cfg.minFrequency), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
        Text(formatAxisFreq(midFreq), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
        Text(formatAxisFreq(cfg.maxFrequency), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
      }

      // Legend distinguishing curve, theoretical peak, sampled max, ω₀, and current ω
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FreqLegendItem(LabCyan, "A(ω)")
        FreqLegendItem(LabViolet, "Peak")
        FreqLegendItem(LabAmber, "Max")
        FreqLegendItem(LabCoral, "Curr ω")
        Text(
          text = "ω (rad/s)",
          style = MonoReadoutStyle.copy(fontSize = 8.sp),
          color = LabTextMuted,
        )
      }
    }
  }
}

/**
 * Graph B — Phase lag `δ(ω)` (`rad`) versus driving angular frequency `ω (rad/s)`.
 *
 * Breaks path segments across any phase discontinuity or wrap (> `0.75π`) and across
 * `UnboundedResonance` singularities so no misleading connecting lines are drawn.
 */
@Composable
fun FrequencyPhaseGraphCard(
  result: FrequencySweepResult,
  currentDrivingPoint: CurrentFrequencyPoint?,
  modifier: Modifier = Modifier,
) {
  val tracePath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }
  val contentDesc = stringResource(R.string.cd_freq_phase_graph)
  val cfg = result.config

  // Determine finite vertical phase bounds (standard lag lies in [0, π], expands safely if wrapped negative).
  var minPhase = 0.0
  var maxPhase = PI
  for (sample in result.samples) {
    val resp = sample.response
    if (resp is SteadyStateResponse.Bounded && resp.phaseLagRadians.isFinite()) {
      minPhase = min(minPhase, resp.phaseLagRadians)
      maxPhase = max(maxPhase, resp.phaseLagRadians)
    }
  }
  val phaseSpan = max(1e-6, maxPhase - minPhase)
  val midFreq = axisMidFrequency(cfg.minFrequency, cfg.maxFrequency, cfg.spacing)

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabSurfaceElevated.copy(alpha = 0.7f))
          .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.freq_graph_phase_title),
          style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp),
          color = LabTextPrimary,
        )
        Text(
          text = "δ (rad)",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabTextMuted,
        )
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(start = 6.dp, end = 10.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier
            .height(124.dp)
            .padding(end = 4.dp),
          verticalArrangement = Arrangement.SpaceBetween,
          horizontalAlignment = Alignment.End,
        ) {
          Text(formatAxisPhase(maxPhase), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
          Text(formatAxisPhase((minPhase + maxPhase) * 0.5), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
          Text(formatAxisPhase(minPhase), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextSecondary)
        }

        Canvas(
          modifier = Modifier
            .weight(1f)
            .height(124.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("freq_phase_graph"),
        ) {
          val w = size.width
          val h = size.height
          val topPad = 8.dp.toPx()
          val botPad = 6.dp.toPx()
          val plotH = max(1f, h - topPad - botPad)
          val baseY = h - botPad

          for (i in 0..4) {
            val gx = w * (i / 4f)
            drawLine(GridMinorColor, Offset(gx, topPad), Offset(gx, baseY), strokeWidth = 1f)
          }
          drawLine(GridMajorColor, Offset(0f, topPad), Offset(w, topPad), strokeWidth = 1f)
          drawLine(GridMajorColor, Offset(0f, topPad + plotH * 0.5f), Offset(w, topPad + plotH * 0.5f), strokeWidth = 1f)
          drawLine(LabTextSecondary.copy(alpha = 0.6f), Offset(0f, baseY), Offset(w, baseY), strokeWidth = 1.2.dp.toPx())

          // Natural frequency ω₀ reference line
          FrequencyResponseController.normalizedFrequencyX(
            result.analyticalResonance.naturalFrequency,
            cfg.minFrequency,
            cfg.maxFrequency,
            cfg.spacing,
          )?.takeIf { it in 0f..1f }?.let { normX ->
            val xPx = normX * w
            drawLine(
              color = LabTextSecondary.copy(alpha = 0.7f),
              start = Offset(xPx, topPad),
              end = Offset(xPx, baseY),
              strokeWidth = 1.2.dp.toPx(),
              pathEffect = dashEffect,
            )
          }

          // Plot phase segments, breaking cleanly across discontinuities / phase wrapping
          tracePath.reset()
          var prevPhase: Double? = null
          for (sample in result.samples) {
            val normX = FrequencyResponseController.normalizedFrequencyX(
              sample.angularFrequency,
              cfg.minFrequency,
              cfg.maxFrequency,
              cfg.spacing,
            ) ?: continue
            if (normX !in 0f..1f) continue
            val xPx = normX * w
            when (val resp = sample.response) {
              is SteadyStateResponse.Bounded -> {
                val p = resp.phaseLagRadians
                if (!p.isFinite()) {
                  prevPhase = null
                } else {
                  val yNorm = ((p - minPhase) / phaseSpan).coerceIn(0.0, 1.0).toFloat()
                  val yPx = baseY - yNorm * plotH
                  val pPrev = prevPhase
                  if (pPrev == null || FrequencyResponseController.isPhaseDiscontinuity(pPrev, p)) {
                    tracePath.moveTo(xPx, yPx)
                  } else {
                    tracePath.lineTo(xPx, yPx)
                  }
                  prevPhase = p
                }
              }
              is SteadyStateResponse.UnboundedResonance -> {
                prevPhase = null
                drawLine(
                  color = LabDanger.copy(alpha = 0.75f),
                  start = Offset(xPx, topPad),
                  end = Offset(xPx, baseY),
                  strokeWidth = 1.4.dp.toPx(),
                  pathEffect = dashEffect,
                )
              }
            }
          }
          drawPath(
            path = tracePath,
            color = LabViolet,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )

          // Current driving frequency marker
          currentDrivingPoint?.let { curr ->
            val normX = FrequencyResponseController.normalizedFrequencyX(
              curr.angularFrequency,
              cfg.minFrequency,
              cfg.maxFrequency,
              cfg.spacing,
            )
            if (normX != null && normX in 0f..1f) {
              val xPx = normX * w
              drawLine(
                color = LabCoral.copy(alpha = 0.8f),
                start = Offset(xPx, topPad),
                end = Offset(xPx, baseY),
                strokeWidth = 1.4.dp.toPx(),
              )
              val resp = curr.response
              if (resp is SteadyStateResponse.Bounded && resp.phaseLagRadians.isFinite()) {
                val yNorm = ((resp.phaseLagRadians - minPhase) / phaseSpan).coerceIn(0.0, 1.0).toFloat()
                val yPx = baseY - yNorm * plotH
                drawCircle(color = LabCoral.copy(alpha = 0.3f), radius = 7.dp.toPx(), center = Offset(xPx, yPx))
                drawCircle(color = LabCoral, radius = 3.5.dp.toPx(), center = Offset(xPx, yPx))
              }
            }
          }
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg)
          .padding(start = 42.dp, end = 10.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(formatAxisFreq(cfg.minFrequency), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
        Text(formatAxisFreq(midFreq), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
        Text(formatAxisFreq(cfg.maxFrequency), style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextMuted)
      }
    }
  }
}

@Composable
private fun FreqLegendItem(color: Color, label: String) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(3.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(6.dp)
        .clip(CircleShape)
        .background(color),
    )
    Text(
      text = label,
      style = MonoReadoutStyle.copy(fontSize = 8.sp),
      color = LabTextSecondary,
    )
  }
}

private fun axisMidFrequency(minF: Double, maxF: Double, spacing: SweepSpacing): Double =
  if (spacing == SweepSpacing.LOGARITHMIC && minF > 0.0 && maxF > minF) {
    exp(0.5 * (ln(minF) + ln(maxF)))
  } else {
    0.5 * (minF + maxF)
  }

private fun formatAxisAmp(value: Double): String {
  if (!value.isFinite()) return "—"
  return if (value >= 10.0) String.format(Locale.US, "%.1f", value)
  else if (value >= 0.01) String.format(Locale.US, "%.2f", value)
  else String.format(Locale.US, "%.1e", value)
}

private fun formatAxisFreq(value: Double): String {
  if (!value.isFinite()) return "—"
  return if (value >= 100.0) String.format(Locale.US, "%.0f", value)
  else String.format(Locale.US, "%.1f", value)
}

private fun formatAxisPhase(value: Double): String {
  if (!value.isFinite()) return "—"
  return String.format(Locale.US, "%.2f", value)
}
