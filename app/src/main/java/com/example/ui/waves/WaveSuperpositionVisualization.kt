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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.InterferenceClassification
import com.example.physics.waves.WaveSuperpositionEngine
import com.example.physics.waves.WaveSuperpositionSubMode
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max

/**
 * Primary animated visualization card for W27 — switches seamlessly between:
 * - Sinusoidal traveling waves + algebraic resultant `y_R(x,t) = Σ y_i(x,t)`
 * - Two coherent 2D point sources interference amplitude map with `r₁`/`r₂` rays
 * - Overlapping Gaussian pulses passing through one another unchanged
 */
@Composable
fun WaveSuperpositionMainCanvasCard(
  controller: WaveSuperpositionController,
  uiState: WaveSuperpositionUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w27_main_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val paths = remember { List(4) { Path() } }
  val resultPath = remember { Path() }

  val titleRes = when (uiState.subMode) {
    WaveSuperpositionSubMode.SINUSOIDAL -> R.string.w27_title_waves
    WaveSuperpositionSubMode.COHERENT_SOURCES -> R.string.w27_title_sources
    WaveSuperpositionSubMode.PULSES -> R.string.w27_title_pulses
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w27_main_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(titleRes),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = LabSurfaceElevated,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          val badge = when (uiState.subMode) {
            WaveSuperpositionSubMode.SINUSOIDAL -> {
              val s = uiState.waveSummary
              if (s.resultantAmplitudeM != null) {
                String.format(Locale.US, "A_R = %.2f m · %s", s.resultantAmplitudeM, s.classification.label)
              } else {
                "Σ y_i(x,t) · Multi/Diff f"
              }
            }
            WaveSuperpositionSubMode.COHERENT_SOURCES -> uiState.coherentPoint.classification.label
            WaveSuperpositionSubMode.PULSES -> String.format(Locale.US, "t = %.2f s", uiState.timeSeconds)
          }
          Text(
            text = badge,
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = if (uiState.subMode == WaveSuperpositionSubMode.COHERENT_SOURCES) {
              when (uiState.coherentPoint.classification) {
                InterferenceClassification.CONSTRUCTIVE -> LabEmerald
                InterferenceClassification.DESTRUCTIVE -> LabCoral
                else -> LabAmberSoft
              }
            } else LabEmerald,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        when (uiState.subMode) {
          WaveSuperpositionSubMode.SINUSOIDAL -> {
            W27LegendDot(LabCyan, "y₁")
            W27LegendDot(LabAmberSoft, "y₂")
            if (uiState.waves.size > 2) W27LegendDot(LabViolet, "y₃")
            W27LegendDot(LabEmerald, "y_R = Σyᵢ")
          }
          WaveSuperpositionSubMode.COHERENT_SOURCES -> {
            W27LegendDot(LabEmerald, "Constructive")
            W27LegendDot(LabCanvasBg, "Destructive")
            W27LegendDot(LabCyan, "P(x,y)")
          }
          WaveSuperpositionSubMode.PULSES -> {
            W27LegendDot(LabCyan, "Pulse 1")
            W27LegendDot(LabAmberSoft, "Pulse 2")
            W27LegendDot(LabEmerald, "Sum y_R")
          }
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(225.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w27_main_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue

        when (uiState.subMode) {
          WaveSuperpositionSubMode.SINUSOIDAL -> {
            val xStart = WaveSuperpositionControlRanges.DOMAIN_START_M
            val xEnd = WaveSuperpositionControlRanges.DOMAIN_END_M
            val xSpan = xEnd - xStart
            val midY = size.height * 0.5f
            val halfH = size.height * 0.40f
            val maxScale = max(controller.engine.waves.sumOf { it.amplitudeM }, 0.8)

            for (m in 2 until 12 step 2) {
              val gx = (m / xSpan * size.width).toFloat()
              drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
            }
            drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.2f, pathEffect = dash)

            val compColors = listOf(LabCyan, LabAmberSoft, LabViolet, LabCoral)
            val samples = 140
            paths.forEach { it.reset() }
            resultPath.reset()

            for (i in 0..samples) {
              val xm = xStart + xSpan * (i.toDouble() / samples)
              val s = controller.engine.evaluateWaves(xm)
              val px = (i.toFloat() / samples) * size.width
              s.components.forEachIndexed { idx, y ->
                if (idx < paths.size) {
                  val py = midY - ((y / maxScale).coerceIn(-1.15, 1.15) * halfH).toFloat()
                  if (i == 0) paths[idx].moveTo(px, py) else paths[idx].lineTo(px, py)
                }
              }
              val prY = midY - ((s.resultantM / maxScale).coerceIn(-1.15, 1.15) * halfH).toFloat()
              if (i == 0) resultPath.moveTo(px, prY) else resultPath.lineTo(px, prY)
            }

            controller.engine.waves.indices.forEach { idx ->
              if (idx < paths.size) {
                drawPath(paths[idx], compColors[idx % compColors.size].copy(alpha = 0.72f), style = Stroke(width = 1.9f, pathEffect = dash))
              }
            }
            drawPath(resultPath, LabEmerald, style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Vertical algebraic-sum probe at probeXM
            val probePx = (((uiState.probeXM - xStart) / xSpan) * size.width).toFloat()
            val ps = controller.engine.evaluateWaves(uiState.probeXM)
            drawLine(LabTextMuted.copy(alpha = 0.65f), Offset(probePx, 8f), Offset(probePx, size.height - 8f), 1.2f, pathEffect = dash)
            ps.components.forEachIndexed { idx, y ->
              val py = midY - ((y / maxScale).coerceIn(-1.15, 1.15) * halfH).toFloat()
              drawCircle(compColors[idx % compColors.size], radius = 4.2f, center = Offset(probePx, py))
            }
            val pry = midY - ((ps.resultantM / maxScale).coerceIn(-1.15, 1.15) * halfH).toFloat()
            drawCircle(LabEmerald.copy(alpha = 0.3f), radius = 9.5f, center = Offset(probePx, pry))
            drawCircle(LabEmerald, radius = 5.2f, center = Offset(probePx, pry))
          }

          WaveSuperpositionSubMode.PULSES -> {
            val xStart = WaveSuperpositionControlRanges.DOMAIN_START_M
            val xEnd = WaveSuperpositionControlRanges.DOMAIN_END_M
            val xSpan = xEnd - xStart
            val midY = size.height * 0.5f
            val halfH = size.height * 0.40f
            val maxScale = max(controller.engine.pulses.sumOf { abs(it.signedAmplitudeM) }, 0.8)

            for (m in 2 until 12 step 2) {
              val gx = (m / xSpan * size.width).toFloat()
              drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
            }
            drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.2f, pathEffect = dash)

            val compColors = listOf(LabCyan, LabAmberSoft)
            val samples = 160
            paths[0].reset()
            paths[1].reset()
            resultPath.reset()
            for (i in 0..samples) {
              val xm = xStart + xSpan * (i.toDouble() / samples)
              val s = controller.engine.evaluatePulses(xm)
              val px = (i.toFloat() / samples) * size.width
              s.components.forEachIndexed { idx, y ->
                if (idx < 2) {
                  val py = midY - ((y / maxScale).coerceIn(-1.15, 1.15) * halfH).toFloat()
                  if (i == 0) paths[idx].moveTo(px, py) else paths[idx].lineTo(px, py)
                }
              }
              val prY = midY - ((s.resultantM / maxScale).coerceIn(-1.15, 1.15) * halfH).toFloat()
              if (i == 0) resultPath.moveTo(px, prY) else resultPath.lineTo(px, prY)
            }
            drawPath(paths[0], compColors[0].copy(alpha = 0.78f), style = Stroke(width = 2.0f, pathEffect = dash))
            if (controller.engine.pulses.size > 1) {
              drawPath(paths[1], compColors[1].copy(alpha = 0.78f), style = Stroke(width = 2.0f, pathEffect = dash))
            }
            drawPath(resultPath, LabEmerald, style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Probe marker
            val probePx = (((uiState.probeXM - xStart) / xSpan) * size.width).toFloat()
            drawLine(LabTextMuted.copy(alpha = 0.5f), Offset(probePx, 10f), Offset(probePx, size.height - 10f), 1.1f, pathEffect = dash)
          }

          WaveSuperpositionSubMode.COHERENT_SOURCES -> {
            val c = controller.engine.coherentParameters
            val maxXM = 10.0
            val minYM = -5.0
            val maxYM = 5.0
            val spanY = maxYM - minYM
            val cols = 42
            val rows = 26
            val cellW = size.width / cols
            val cellH = size.height / rows
            val halfD = c.sourceSeparationM * 0.5
            val k = 2.0 * PI / c.wavelengthM
            val phaseAnim = controller.engine.timeSeconds * 3.0
            val maxAmp = max(c.amplitude1M + c.amplitude2M, 1e-6)

            for (ix in 0 until cols) {
              val xm = (ix + 0.5) / cols * maxXM
              for (iy in 0 until rows) {
                val ym = minYM + (iy + 0.5) / rows * spanY
                val r1 = hypot(xm, ym + halfD)
                val r2 = hypot(xm, ym - halfD)
                val deltaPhi = k * (r2 - r1) + c.relativePhaseRad
                val envAmp = WaveSuperpositionEngine.resultantAmplitude(c.amplitude1M, c.amplitude2M, deltaPhi) / maxAmp
                val ripple = 0.65f + 0.35f * cos(k * (r1 + r2) * 0.5 - phaseAnim).toFloat()
                val intensity = (envAmp * ripple).toFloat().coerceIn(0f, 1f)
                val cellColor = LabEmerald.copy(alpha = intensity * 0.72f)
                drawRect(
                  color = cellColor,
                  topLeft = Offset(ix * cellW, iy * cellH),
                  size = Size(cellW + 0.6f, cellH + 0.6f),
                )
              }
            }

            // Source markers S1, S2 and rays to observation P(x, y)
            val s1Px = Offset(6f, (((-halfD - minYM) / spanY) * size.height).toFloat())
            val s2Px = Offset(6f, (((halfD - minYM) / spanY) * size.height).toFloat())
            val obsPx = Offset(
              ((c.observationXM / maxXM) * size.width).toFloat().coerceIn(8f, size.width - 8f),
              (((c.observationYM - minYM) / spanY) * size.height).toFloat().coerceIn(8f, size.height - 8f),
            )
            drawLine(LabCyan.copy(alpha = 0.85f), s1Px, obsPx, strokeWidth = 1.6f, pathEffect = dash)
            drawLine(LabAmberSoft.copy(alpha = 0.85f), s2Px, obsPx, strokeWidth = 1.6f, pathEffect = dash)

            drawCircle(LabAmberSoft, radius = 6.2f, center = s1Px)
            drawCircle(LabAmberSoft, radius = 6.2f, center = s2Px)
            drawCircle(LabCyan.copy(alpha = 0.32f), radius = 10f, center = obsPx)
            drawCircle(LabCyan, radius = 5.0f, center = obsPx)
          }
        }
      }
    }
  }
}

/** Crisp proof strip showing instantaneous algebraic sum (Waves/Pulses) or coherent path difference. */
@Composable
fun WaveSuperpositionReadoutCard(
  uiState: WaveSuperpositionUiState,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w27_measurements_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.pendulum_section_measurements),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = String.format(Locale.US, "t = %.2f s", uiState.timeSeconds),
          style = MonoReadoutStyle.copy(fontSize = 10.5.sp),
          color = LabTextSecondary,
        )
      }

      if (uiState.subMode == WaveSuperpositionSubMode.COHERENT_SOURCES) {
        val cp = uiState.coherentPoint
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W27MetricTile("r₁", String.format(Locale.US, "%.2f m", cp.r1M), LabCyan, Modifier.weight(1f))
          W27MetricTile("r₂", String.format(Locale.US, "%.2f m", cp.r2M), LabAmberSoft, Modifier.weight(1f))
          W27MetricTile("Δr = r₂−r₁", String.format(Locale.US, "%+.2f m", cp.pathDifferenceM), LabViolet, Modifier.weight(1f))
          W27MetricTile("Δr / λ", String.format(Locale.US, "%+.2f", cp.orderM), LabTextPrimary, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W27MetricTile("Δφ", String.format(Locale.US, "%+.0f°", cp.wrappedPhaseDifferenceRad * 180.0 / PI), LabAmberSoft, Modifier.weight(1f))
          W27MetricTile("A_R(P)", String.format(Locale.US, "%.2f m", cp.resultantAmplitudeM), LabEmerald, Modifier.weight(1f))
          W27MetricTile("A_min..max", String.format(Locale.US, "%.2f..%.2f", cp.minPossibleAmplitudeM, cp.maxPossibleAmplitudeM), LabTextSecondary, Modifier.weight(1f))
          W27MetricTile("Type", cp.classification.label, if (cp.classification == InterferenceClassification.DESTRUCTIVE) LabCoral else LabEmerald, Modifier.weight(1f))
        }
      } else {
        val ps = uiState.probeSample
        val y1 = ps.components.getOrNull(0) ?: 0.0
        val y2 = ps.components.getOrNull(1) ?: 0.0
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          W27MetricTile("y₁(x₀,t)", String.format(Locale.US, "%+.2f m", y1), LabCyan, Modifier.weight(1f))
          W27MetricTile("y₂(x₀,t)", String.format(Locale.US, "%+.2f m", y2), LabAmberSoft, Modifier.weight(1f))
          if (ps.components.size > 2) {
            W27MetricTile("y₃(x₀,t)", String.format(Locale.US, "%+.2f m", ps.components[2]), LabViolet, Modifier.weight(1f))
          }
          W27MetricTile("y_R = Σyᵢ", String.format(Locale.US, "%+.2f m", ps.resultantM), LabEmerald, Modifier.weight(1f))
        }
        if (uiState.subMode == WaveSuperpositionSubMode.SINUSOIDAL) {
          val ws = uiState.waveSummary
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W27MetricTile(
              "A_R formula",
              ws.resultantAmplitudeM?.let { String.format(Locale.US, "%.2f m", it) } ?: "Varies",
              LabEmerald,
              Modifier.weight(1f),
            )
            W27MetricTile(
              "Δφ",
              ws.wrappedPhaseDifferenceRad?.let { String.format(Locale.US, "%+.0f°", it * 180.0 / PI) } ?: "Diff f/dir",
              LabAmberSoft,
              Modifier.weight(1f),
            )
            W27MetricTile("Range", String.format(Locale.US, "%.2f..%.2f", ws.minPossibleAmplitudeM, ws.maxPossibleAmplitudeM), LabTextSecondary, Modifier.weight(1f))
          }
        }
      }
    }
  }
}

@Composable
private fun W27MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(text = value, style = MonoReadoutStyle.copy(fontSize = 10.sp), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W27LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}
