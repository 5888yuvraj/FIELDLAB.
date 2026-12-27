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
import com.example.physics.waves.WaveTransmissionViewMode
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
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Interactive two-medium transmission canvas separated by an adjustable junction at `x_J`.
 * Visually scales string thickness with linear density (`√μ`) and highlights `t` vs `T_E`.
 */
@Composable
fun WaveTransmissionCanvasCard(
  controller: WaveTransmissionController,
  uiState: WaveTransmissionUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w29_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val incPath = remember { Path() }
  val refPath = remember { Path() }
  val resPath = remember { Path() }
  val transPath = remember { Path() }

  val refColor = if (uiState.isReflectedPhaseInverted) LabCoral else LabAmberSoft

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w29_canvas_card"),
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
          text = if (uiState.viewMode == WaveTransmissionViewMode.SINUSOIDAL) {
            stringResource(R.string.w29_title_sine)
          } else {
            stringResource(R.string.w29_title_pulse)
          },
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = LabSurfaceElevated,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          val reflBadge = when {
            uiState.amplitudeReflectionCoeff == 0.0 -> "Matched (r=0)"
            uiState.isReflectedPhaseInverted -> "Refl: π Inverted"
            else -> "Refl: 0° Upright"
          }
          Text(
            text = reflBadge,
            style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
            color = if (uiState.isReflectedPhaseInverted) LabCoral else LabEmerald,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W29LegendDot(LabCyan, "Incident")
        W29LegendDot(refColor, if (uiState.isReflectedPhaseInverted) "Reflected (−)" else "Reflected (+)")
        W29LegendDot(LabEmerald, "Sum (M1)")
        W29LegendDot(LabViolet, "Transmitted (M2)")
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(220.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w29_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val p = controller.engine.parameters
        val xStart = WaveTransmissionControlRanges.DOMAIN_START_M
        val xEnd = WaveTransmissionControlRanges.DOMAIN_END_M
        val xSpan = xEnd - xStart
        val jPx = (((p.junctionXM - xStart) / xSpan) * size.width).toFloat()
        val midY = size.height * 0.5f
        val halfH = size.height * 0.36f
        val maxScale = max(max(p.incidentAmplitudeM * 2.0, p.transmittedAmplitudeM * 1.15), 0.8)

        // Shade both media distinctly so heavy vs light string reads immediately
        drawRect(LabCyan.copy(alpha = (0.03f + 0.015f * sqrt(p.density1KgPerM).toFloat()).coerceAtMost(0.11f)), Offset.Zero, Size(jPx, size.height))
        drawRect(LabViolet.copy(alpha = (0.03f + 0.015f * sqrt(p.density2KgPerM).toFloat()).coerceAtMost(0.13f)), Offset(jPx, 0f), Size(size.width - jPx, size.height))

        for (m in 2 until 16 step 2) {
          val gx = (((m - xStart) / xSpan) * size.width).toFloat()
          drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
        }
        drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.2f, pathEffect = dash)

        // Medium 1 curves
        val n1 = 100
        incPath.reset(); refPath.reset(); resPath.reset()
        for (i in 0..n1) {
          val xm = xStart + (p.junctionXM - xStart) * (i.toDouble() / n1)
          val s = controller.engine.evaluate(xm)
          val px = (((xm - xStart) / xSpan) * size.width).toFloat()
          val yi = midY - ((s.incidentM / maxScale).coerceIn(-1.18, 1.18) * halfH).toFloat()
          val yr = midY - ((s.reflectedM / maxScale).coerceIn(-1.18, 1.18) * halfH).toFloat()
          val ys = midY - ((s.resultantM / maxScale).coerceIn(-1.18, 1.18) * halfH).toFloat()
          if (i == 0) {
            incPath.moveTo(px, yi); refPath.moveTo(px, yr); resPath.moveTo(px, ys)
          } else {
            incPath.lineTo(px, yi); refPath.lineTo(px, yr); resPath.lineTo(px, ys)
          }
        }
        val stroke1 = (2.1f + 0.65f * sqrt(p.density1KgPerM).toFloat()).coerceIn(2.2f, 4.6f)
        drawPath(incPath, LabCyan.copy(alpha = 0.65f), style = Stroke(width = 1.7f, pathEffect = dash))
        drawPath(refPath, refColor.copy(alpha = 0.78f), style = Stroke(width = 1.8f, pathEffect = dash))
        drawPath(resPath, LabEmerald, style = Stroke(width = stroke1, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Medium 2 transmitted curve
        val n2 = 100
        transPath.reset()
        for (i in 0..n2) {
          val xm = p.junctionXM + (xEnd - p.junctionXM) * (i.toDouble() / n2)
          val s = controller.engine.evaluate(xm + 1e-6)
          val px = (((xm - xStart) / xSpan) * size.width).toFloat()
          val yt = midY - ((s.transmittedM / maxScale).coerceIn(-1.18, 1.18) * halfH).toFloat()
          if (i == 0) transPath.moveTo(px, yt) else transPath.lineTo(px, yt)
        }
        val stroke2 = (2.1f + 0.65f * sqrt(p.density2KgPerM).toFloat()).coerceIn(2.2f, 4.8f)
        drawPath(transPath, LabViolet, style = Stroke(width = stroke2, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Junction marker showing continuous displacement y₁(x_J,t) = y₂(x_J,t)
        val jDisp = controller.engine.evaluate(p.junctionXM).resultantM
        val jY = midY - ((jDisp / maxScale).coerceIn(-1.18, 1.18) * halfH).toFloat()
        drawLine(LabTextPrimary.copy(alpha = 0.55f), Offset(jPx, 10f), Offset(jPx, size.height - 10f), strokeWidth = 1.6f, pathEffect = dash)
        drawCircle(LabEmerald.copy(alpha = 0.30f), radius = 10f, center = Offset(jPx, jY))
        drawCircle(LabTextPrimary, radius = 5.0f, center = Offset(jPx, jY))
      }

      // Medium speed / wavelength / frequency continuity comparison strip
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W29MediaBadge("M1", String.format(Locale.US, "v₁=%.2f m/s · λ₁=%.2f m", uiState.waveSpeed1MPerS, uiState.wavelength1M), LabCyan, Modifier.weight(1f))
        W29MediaBadge("M2", String.format(Locale.US, "v₂=%.2f m/s · λ₂=%.2f m", uiState.waveSpeed2MPerS, uiState.wavelength2M), LabViolet, Modifier.weight(1f))
      }
      Text(
        text = String.format(Locale.US, "Frequency continuous: f₁ = f₂ = %.2f Hz   |   λ₂ / λ₁ = v₂ / v₁ = %.2f×", uiState.frequencyHz, uiState.wavelengthRatio),
        style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
        color = LabAmberSoft,
      )
    }
  }
}

/**
 * Side-by-side comparison making the distinction between **amplitude transmission `t`**, naive
 * **`t²`**, and true impedance-weighted **energy transmission `T_E = (Z₂/Z₁)t²`** unmistakable.
 */
@Composable
fun WaveTransmissionAmplitudeVsEnergyCard(
  uiState: WaveTransmissionUiState,
  modifier: Modifier = Modifier,
) {
  val t = uiState.amplitudeTransmissionCoeff
  val tSq = uiState.naiveAmplitudeRatioSquared
  val rPct = uiState.energyReflectionCoeff.toFloat().coerceIn(0f, 1f)
  val tePct = uiState.energyTransmissionCoeff.toFloat().coerceIn(0f, 1f)

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w29_amp_vs_energy_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.w29_section_amp_vs_energy),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.SemiBold,
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W29MiniTile("Amp. ratio t", String.format(Locale.US, "%.2f", t), if (t > 1.0) LabAmberSoft else LabCyan, if (t > 1.0) "t > 1 allowed!" else "A_t / A_i", Modifier.weight(1f))
        W29MiniTile("Naive t² (✗)", String.format(Locale.US, "%.2f", tSq), LabCoral, "Not energy!", Modifier.weight(1f))
        W29MiniTile("True T_E (✓)", String.format(Locale.US, "%.0f%%", uiState.energyTransmissionCoeff * 100.0), LabViolet, "(Z₂/Z₁)·t²", Modifier.weight(1f))
      }

      Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(String.format(Locale.US, "R = r² = %.0f%%", rPct * 100f), style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = LabEmerald)
          Text("R + T_E = 100%", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextMuted)
          Text(String.format(Locale.US, "T_E = %.0f%%", tePct * 100f), style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = LabViolet)
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(LabSurfaceContainer),
        ) {
          if (rPct > 0f) Box(modifier = Modifier.weight(rPct).height(10.dp).background(LabEmerald))
          if (tePct > 0f) Box(modifier = Modifier.weight(tePct).height(10.dp).background(LabViolet))
        }
      }
    }
  }
}

@Composable
private fun W29MediaBadge(tag: String, value: String, accent: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    modifier = modifier,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
      horizontalArrangement = Arrangement.spacedBy(5.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(tag, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = accent, fontWeight = FontWeight.Bold)
      Text(value, style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextPrimary, maxLines = 1)
    }
  }
}

@Composable
private fun W29MiniTile(label: String, value: String, accent: Color, caption: String, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
      Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = LabTextMuted, maxLines = 1)
      Text(value, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = accent, maxLines = 1)
      Text(caption, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp), color = LabTextSecondary, maxLines = 1)
    }
  }
}

@Composable
private fun W29LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}
