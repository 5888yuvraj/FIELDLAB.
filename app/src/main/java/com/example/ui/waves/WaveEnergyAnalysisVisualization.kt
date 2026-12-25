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
import androidx.compose.runtime.MutableLongState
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
import com.example.physics.wavepropagation.WaveEnergyFieldBuffers
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Spatial energy-density plot (`e_K`, `e_P`, and `e_total` in J/m vs position `x` in m)
 * reading directly from [WaveEnergyFieldBuffers] populated by Stage 6Q [WaveEnergyAnalysis].
 */
@Composable
fun WaveEnergyDensityChartCard(
  tracker: WaveEnergyAnalysisTracker,
  uiState: WaveEnergyAnalysisUiState,
  canvasTick: MutableLongState,
  tagPrefix: String,
  modifier: Modifier = Modifier,
) {
  val kePath = remember { Path() }
  val pePath = remember { Path() }
  val totPath = remember { Path() }
  val probeDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
  val contentDesc = stringResource(R.string.cd_energy_density_graph)

  val maxPlotDensity = max(1e-6, uiState.summary.maxEnergyDensityJPerM * 1.15)
  val probeXFrac = if (uiState.lengthMeters > 0.0) {
    (uiState.summary.probe.positionMeters / uiState.lengthMeters).coerceIn(0.0, 1.0).toFloat()
  } else {
    0.5f
  }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = LabSurfaceElevated.copy(alpha = 0.55f),
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("${tagPrefix}_energy_density_card"),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.energy_graph_density_title),
          style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp),
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "Peak: %.3f J/m", uiState.summary.maxEnergyDensityJPerM),
          style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
          color = LabViolet,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        EnergyLegendItem(color = LabCyan, label = "e_K")
        EnergyLegendItem(color = LabEmerald, label = "e_P")
        EnergyLegendItem(color = LabViolet, label = "e_total")
        EnergyLegendItem(color = LabAmber, label = "Probe")
      }

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(8.dp))
          .background(LabCanvasBg),
      ) {
        Canvas(
          modifier = Modifier
            .fillMaxWidth()
            .height(126.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("${tagPrefix}_energy_density_canvas"),
        ) {
          // Consume canvasTick inside DrawScope so live frames repaint without screen recomposition.
          val ignoredTick = canvasTick.longValue
          if (ignoredTick < 0L) return@Canvas

          val buffers = tracker.fieldBuffers
          val seg = buffers.segmentCount
          if (seg < 2) return@Canvas

          val padL = 8.dp.toPx()
          val padR = 8.dp.toPx()
          val padT = 8.dp.toPx()
          val padB = 10.dp.toPx()
          val plotW = size.width - padL - padR
          val plotH = size.height - padT - padB
          if (plotW <= 1f || plotH <= 1f) return@Canvas

          // Grid lines
          for (g in 0..4) {
            val y = padT + plotH * (g / 4f)
            drawLine(
              color = if (g == 4) GridMajorColor else GridMinorColor,
              start = Offset(padL, y),
              end = Offset(padL + plotW, y),
              strokeWidth = if (g == 4) 1.2f else 0.8f,
            )
          }

          fun yFor(value: Double): Float {
            val norm = (value / maxPlotDensity).coerceIn(0.0, 1.0).toFloat()
            return padT + plotH * (1f - norm)
          }

          kePath.reset()
          pePath.reset()
          totPath.reset()

          for (i in 0 until seg) {
            val x = padL + plotW * ((i + 0.5f) / seg.toFloat())
            val yK = yFor(buffers.kineticEnergyDensity[i])
            val yP = yFor(buffers.potentialEnergyDensity[i])
            val yT = yFor(buffers.totalEnergyDensity[i])
            if (i == 0) {
              kePath.moveTo(x, yK)
              pePath.moveTo(x, yP)
              totPath.moveTo(x, yT)
            } else {
              kePath.lineTo(x, yK)
              pePath.lineTo(x, yP)
              totPath.lineTo(x, yT)
            }
          }

          drawPath(
            path = kePath,
            color = LabCyan.copy(alpha = 0.9f),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
          drawPath(
            path = pePath,
            color = LabEmerald.copy(alpha = 0.9f),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
          drawPath(
            path = totPath,
            color = LabViolet,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )

          // Probe vertical reference line
          val probeX = padL + plotW * probeXFrac
          drawLine(
            color = LabAmber,
            start = Offset(probeX, padT),
            end = Offset(probeX, padT + plotH),
            strokeWidth = 1.4.dp.toPx(),
            pathEffect = probeDash,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(text = "x = 0.00 m", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted)
        Text(text = "Position x (m) · Density (J/m)", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted)
        Text(
          text = String.format(Locale.US, "x = %.2f m", uiState.lengthMeters),
          style = MonoReadoutStyle.copy(fontSize = 8.sp),
          color = LabTextMuted,
        )
      }
    }
  }
}

/**
 * Signed discrete mechanical power-flow chart (`P(x)` in W vs position `x` in m), distinguishing
 * left-to-right transport (`+`), right-to-left transport (`−`), zero baseline, and probe location.
 */
@Composable
fun WavePowerFlowChartCard(
  tracker: WaveEnergyAnalysisTracker,
  uiState: WaveEnergyAnalysisUiState,
  canvasTick: MutableLongState,
  tagPrefix: String,
  modifier: Modifier = Modifier,
) {
  val posPath = remember { Path() }
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
  val contentDesc = stringResource(R.string.cd_power_flow_graph)

  val peakPower = max(
    1e-6,
    max(abs(uiState.summary.minLinkPowerWatts), abs(uiState.summary.maxLinkPowerWatts)) * 1.15,
  )
  val probeXFrac = if (uiState.lengthMeters > 0.0) {
    (uiState.summary.probe.positionMeters / uiState.lengthMeters).coerceIn(0.0, 1.0).toFloat()
  } else {
    0.5f
  }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = LabSurfaceElevated.copy(alpha = 0.55f),
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("${tagPrefix}_power_flow_card"),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.energy_graph_power_title),
          style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp),
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "±%.3f W", peakPower / 1.15),
          style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
          color = LabCyan,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        EnergyLegendItem(color = LabCyan, label = "+P (L → R)")
        EnergyLegendItem(color = LabCoral, label = "−P (R ← L)")
        EnergyLegendItem(color = LabAmber, label = "Probe")
      }

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(8.dp))
          .background(LabCanvasBg),
      ) {
        Canvas(
          modifier = Modifier
            .fillMaxWidth()
            .height(126.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("${tagPrefix}_power_flow_canvas"),
        ) {
          val ignoredTick = canvasTick.longValue
          if (ignoredTick < 0L) return@Canvas

          val buffers = tracker.fieldBuffers
          val seg = buffers.segmentCount
          if (seg < 2) return@Canvas

          val padL = 8.dp.toPx()
          val padR = 8.dp.toPx()
          val padT = 8.dp.toPx()
          val padB = 8.dp.toPx()
          val plotW = size.width - padL - padR
          val plotH = size.height - padT - padB
          if (plotW <= 1f || plotH <= 1f) return@Canvas

          val midY = padT + plotH * 0.5f

          // Subtle +/- quarter grid
          drawLine(GridMinorColor, Offset(padL, padT + plotH * 0.25f), Offset(padL + plotW, padT + plotH * 0.25f), 0.8f)
          drawLine(GridMinorColor, Offset(padL, padT + plotH * 0.75f), Offset(padL + plotW, padT + plotH * 0.75f), 0.8f)
          // Zero-power reference axis
          drawLine(GridMajorColor, Offset(padL, midY), Offset(padL + plotW, midY), 1.4f)

          fun yForPower(p: Double): Float {
            val norm = (p / peakPower).coerceIn(-1.0, 1.0).toFloat()
            return midY - norm * (plotH * 0.46f)
          }

          val barW = max(1.2f, (plotW / seg.toFloat()) * 0.72f)
          posPath.reset()
          for (i in 0 until seg) {
            val p = buffers.linkPower[i]
            val x = padL + plotW * ((i + 0.5f) / seg.toFloat())
            val y = yForPower(p)
            val color = if (p >= 0.0) LabCyan.copy(alpha = 0.35f) else LabCoral.copy(alpha = 0.35f)
            val topY = minOf(y, midY)
            val barH = abs(y - midY)
            if (barH > 0.5f) {
              drawRect(
                color = color,
                topLeft = Offset(x - barW * 0.5f, topY),
                size = Size(barW, barH),
              )
            }
            if (i == 0) posPath.moveTo(x, y) else posPath.lineTo(x, y)
          }

          drawPath(
            path = posPath,
            color = LabTextPrimary.copy(alpha = 0.9f),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )

          // Probe marker
          val probeX = padL + plotW * probeXFrac
          drawLine(
            color = LabAmber,
            start = Offset(probeX, padT),
            end = Offset(probeX, padT + plotH),
            strokeWidth = 1.4.dp.toPx(),
            pathEffect = dash,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(text = "Boundary flux: 0.0 W", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted)
        Text(text = "Diagnostic link current P (W)", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted)
        Text(text = "Boundary flux: 0.0 W", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted)
      }
    }
  }
}

/**
 * Energy-distribution bar comparison contrasting Kinetic (`E_K`), Potential (`E_P`), and
 * Total (`E`) mechanical energy without implying dissipation during conservative exchange.
 */
@Composable
fun WaveEnergyDistributionCard(
  uiState: WaveEnergyAnalysisUiState,
  tagPrefix: String,
  modifier: Modifier = Modifier,
) {
  val ke = uiState.summary.energy.kineticEnergy
  val pe = uiState.summary.energy.potentialEnergy
  val tot = uiState.summary.energy.totalEnergy
  val keFrac = uiState.summary.kineticFraction.coerceIn(0.0, 1.0).toFloat()
  val peFrac = uiState.summary.potentialFraction.coerceIn(0.0, 1.0).toFloat()

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = LabSurfaceElevated.copy(alpha = 0.55f),
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("${tagPrefix}_energy_dist_card"),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.energy_graph_distribution_title),
          style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp),
          color = LabTextPrimary,
        )
        Text(
          text = String.format(Locale.US, "E = %.4f J", tot),
          style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
          color = LabViolet,
        )
      }

      EnergyBarRow(
        label = "Kinetic (E_K)",
        valueText = String.format(Locale.US, "%.4f J (%.1f%%)", ke, uiState.summary.kineticPercent),
        fraction = keFrac,
        color = LabCyan,
      )
      EnergyBarRow(
        label = "Potential (E_P)",
        valueText = String.format(Locale.US, "%.4f J (%.1f%%)", pe, uiState.summary.potentialPercent),
        fraction = peFrac,
        color = LabEmerald,
      )
      EnergyBarRow(
        label = "Total (E_K + E_P)",
        valueText = String.format(Locale.US, "%.4f J (100%%)", tot),
        fraction = if (tot > 0.0) 1f else 0f,
        color = LabViolet,
      )

      Text(
        text = stringResource(R.string.energy_exchange_note),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp, lineHeight = 12.sp),
        color = LabTextMuted,
      )
    }
  }
}

@Composable
private fun EnergyBarRow(
  label: String,
  valueText: String,
  fraction: Float,
  color: Color,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(text = label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp), color = LabTextSecondary)
      Text(text = valueText, style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold), color = color)
    }
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(8.dp)
        .clip(RoundedCornerShape(4.dp))
        .background(LabSurface),
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth(fraction.coerceIn(0f, 1f))
          .height(8.dp)
          .clip(RoundedCornerShape(4.dp))
          .background(color),
      )
    }
  }
}

@Composable
private fun EnergyLegendItem(
  color: Color,
  label: String,
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(7.dp)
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
