package com.example.ui.acoustics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.acoustics.AcousticFrequencySpacing
import com.example.physics.acoustics.DispersiveLayeredSweepResult
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Multi-trace frequency-response plots for Stage 6W+6X causal relaxation dispersive stacks:
 * 1. Pressure-amplitude coefficients `|Tₚ(f)|` and `|Rₚ(f)|`.
 * 2. Energy fractions `R_E`, `T_E`, unclamped reference residual `A_E = 1 − R_E − T_E`, and
 *    (when the incident outer medium is lossy) physical interior dissipation `interiorA_E`.
 * 3. Per-layer causal attenuation coefficient `α_i(f)` (`Np/m`).
 * 4. Per-layer phase velocity `c_p,i(f)` (`m/s`).
 * 5. Transmission phase `∠Tₚ(f)` (`rad`).
 *
 * Uses existing FieldLab Compose `Canvas` infrastructure with zero extra physics evaluations.
 */
@Composable
fun LayeredDispersiveFrequencyResponseGraphs(
  sweep: DispersiveLayeredSweepResult,
  inspectedIndex: Int,
  modifier: Modifier = Modifier,
) {
  val samples = sweep.samples
  if (samples.size < 2) return
  val safeIndex = inspectedIndex.coerceIn(samples.indices)
  val inspectedFreq = samples[safeIndex].frequencyHz
  val fMin = sweep.sweepParameters.minFrequencyHz
  val fMax = sweep.sweepParameters.maxFrequencyHz
  val isLog = sweep.sweepParameters.spacing == AcousticFrequencySpacing.LOGARITHMIC
  val logMin = if (isLog) kotlin.math.ln(fMin) else 0.0
  val logSpan = if (isLog) (kotlin.math.ln(fMax) - logMin).coerceAtLeast(1e-12) else 1.0
  val linSpan = (fMax - fMin).coerceAtLeast(1e-12)

  fun xFrac(f: Double): Float = if (isLog) {
    ((kotlin.math.ln(f) - logMin) / logSpan).toFloat().coerceIn(0f, 1f)
  } else {
    ((f - fMin) / linSpan).toFloat().coerceIn(0f, 1f)
  }

  val markerXFrac = xFrac(inspectedFreq)
  val markerDash = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
  val outerDash = PathEffect.dashPathEffect(floatArrayOf(7f, 4f))
  val layerCount = sweep.configuration.layerCount

  val palette = listOf(LabCyan, LabAmber, LabEmerald, LabCoral)

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // 1. Pressure-amplitude coefficients |T_p(f)| and |R_p(f)|.
    val maxAmp = max(
      1.0,
      samples.maxOf { max(it.transmissionMagnitude, it.reflectionMagnitude) },
    )
    val cdTp = stringResource(R.string.cd_layered_disp_tp_graph)
    Text(
      text = String.format(Locale.US, "Pressure Amplitude: |Tₚ(f)| (cyan) & |Rₚ(f)| (amber dashed) — max %.3f", maxAmp),
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(104.dp)
        .semantics { contentDescription = cdTp }
        .testTag("layered_freq_tp_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      val tpPath = Path()
      val rpPath = Path()
      samples.forEachIndexed { idx, s ->
        val x = pad + xFrac(s.frequencyHz) * w
        val yT = pad + h - ((s.transmissionMagnitude / maxAmp).toFloat().coerceIn(0f, 1f)) * h
        val yR = pad + h - ((s.reflectionMagnitude / maxAmp).toFloat().coerceIn(0f, 1f)) * h
        if (idx == 0) {
          tpPath.moveTo(x, yT)
          rpPath.moveTo(x, yR)
        } else {
          tpPath.lineTo(x, yT)
          rpPath.lineTo(x, yR)
        }
      }
      val mx = pad + markerXFrac * w
      drawLine(LabTextMuted.copy(alpha = 0.6f), Offset(mx, pad), Offset(mx, pad + h), 1.dp.toPx(), pathEffect = markerDash)
      drawPath(rpPath, color = LabAmber, style = Stroke(width = 1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f))))
      drawPath(tpPath, color = LabCyan, style = Stroke(width = 2.dp.toPx()))
    }

    // 2. Energy fractions R_E, T_E, unclamped A_E = 1 - R_E - T_E, and physical interior dissipation.
    val hasLossyIncidentOuter = samples.any { abs(it.incidentSusceptance) > 0.0 }
    val minEnergyVal = min(0.0, samples.minOf { min(it.energyAbsorption, it.interiorEnergyAbsorption) })
    val maxEnergyVal = max(1.0, samples.maxOf { max(max(it.energyReflection, it.energyTransmission), max(it.energyAbsorption, it.interiorEnergyAbsorption)) })
    val energySpan = (maxEnergyVal - minEnergyVal).coerceAtLeast(1e-6)
    val cdEnergy = stringResource(R.string.cd_layered_disp_energy_graph)

    Text(
      text = if (hasLossyIncidentOuter) {
        "Energy Fractions: T_E (green) • R_E (amber) • A_E raw (coral) • Interior (cyan dashed)"
      } else {
        "Energy Fractions: T_E (green) • R_E (amber) • A_E absorbed (coral)"
      },
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(120.dp)
        .semantics { contentDescription = cdEnergy }
        .testTag("layered_freq_energy_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      fun yOf(v: Double): Float {
        val frac = ((v - minEnergyVal) / energySpan).toFloat().coerceIn(0f, 1f)
        return pad + h - frac * h
      }

      val yZero = yOf(0.0)
      val yOne = yOf(1.0)
      drawLine(LabBorderSubtle, Offset(pad, yOne), Offset(pad + w, yOne), 1.dp.toPx())
      drawLine(
        LabBorderSubtle,
        Offset(pad, yZero),
        Offset(pad + w, yZero),
        1.dp.toPx(),
        pathEffect = if (minEnergyVal < 0.0) markerDash else null,
      )

      val teLine = Path()
      val reLine = Path()
      val aeLine = Path()
      val interiorLine = Path()
      samples.forEachIndexed { idx, s ->
        val x = pad + xFrac(s.frequencyHz) * w
        val yT = yOf(s.energyTransmission)
        val yR = yOf(s.energyReflection)
        val yA = yOf(s.energyAbsorption)
        val yInt = yOf(s.interiorEnergyAbsorption)
        if (idx == 0) {
          teLine.moveTo(x, yT)
          reLine.moveTo(x, yR)
          aeLine.moveTo(x, yA)
          interiorLine.moveTo(x, yInt)
        } else {
          teLine.lineTo(x, yT)
          reLine.lineTo(x, yR)
          aeLine.lineTo(x, yA)
          interiorLine.lineTo(x, yInt)
        }
      }

      val mx = pad + markerXFrac * w
      drawLine(LabTextMuted.copy(alpha = 0.6f), Offset(mx, pad), Offset(mx, pad + h), 1.dp.toPx(), pathEffect = markerDash)
      drawPath(teLine, color = LabEmerald, style = Stroke(width = 2.dp.toPx()))
      drawPath(reLine, color = LabAmber, style = Stroke(width = 2.dp.toPx()))
      drawPath(aeLine, color = LabCoral, style = Stroke(width = 2.dp.toPx()))
      if (hasLossyIncidentOuter) {
        drawPath(interiorLine, color = LabCyan, style = Stroke(width = 1.6.dp.toPx(), pathEffect = outerDash))
      }
    }
    Text(
      text = if (hasLossyIncidentOuter) {
        String.format(
          Locale.US,
          "Axis [%.2f, %.2f] unclamped: lossy incident outer medium adds cross-term 2(B_in/G_in)Im(r), so raw A_E can differ from physical interior dissipation.",
          minEnergyVal,
          maxEnergyVal,
        )
      } else {
        "Lossless incident outer medium: raw A_E = 1 − R_E − T_E equals physical interior dissipation."
      },
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = LabTextMuted,
    )

    // 3. Per-layer attenuation α_i(f) (Np/m) for all layers (solid = interior, dashed = outer ref).
    val maxAlpha = samples.maxOf { sample ->
      sample.layerSamples.maxOfOrNull { it.attenuationNpPerM } ?: 0.0
    }
    val allAlphaZero = maxAlpha == 0.0
    val cdAlpha = stringResource(R.string.cd_layered_disp_alpha_graph)
    Text(
      text = if (allAlphaZero) {
        "Attenuation α(f): 0.000 Np/m (all layers lossless)"
      } else {
        String.format(Locale.US, "Per-Layer Attenuation α(f) (Np/m, max %.4g)", maxAlpha)
      },
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(96.dp)
        .semantics { contentDescription = cdAlpha }
        .testTag("layered_freq_alpha_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      val bottomY = pad + h
      drawLine(LabBorderSubtle, Offset(pad, bottomY), Offset(pad + w, bottomY), 1.dp.toPx())
      val mx = pad + markerXFrac * w
      drawLine(LabTextMuted.copy(alpha = 0.6f), Offset(mx, pad), Offset(mx, bottomY), 1.dp.toPx(), pathEffect = markerDash)

      val scaleMax = if (maxAlpha > 0.0) maxAlpha else 1.0
      for (layerIdx in 0 until layerCount) {
        val isOuter = layerIdx == 0 || layerIdx == layerCount - 1
        val path = Path()
        samples.forEachIndexed { sIdx, sample ->
          val x = pad + xFrac(sample.frequencyHz) * w
          val alpha = sample.layerSamples.getOrNull(layerIdx)?.attenuationNpPerM ?: 0.0
          val y = bottomY - ((alpha / scaleMax).toFloat().coerceIn(0f, 1f)) * h
          if (sIdx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val color = palette[layerIdx % palette.size]
        drawPath(
          path = path,
          color = color,
          style = Stroke(width = if (isOuter) 1.5.dp.toPx() else 2.dp.toPx(), pathEffect = if (isOuter) outerDash else null),
        )
      }
    }

    // 4. Per-layer phase velocity c_p,i(f) (m/s).
    val minCp = samples.minOf { sample ->
      sample.layerSamples.minOfOrNull { it.phaseVelocityMPerS } ?: 0.0
    }
    val maxCp = samples.maxOf { sample ->
      sample.layerSamples.maxOfOrNull { it.phaseVelocityMPerS } ?: 0.0
    }
    val cpSpan = maxCp - minCp
    val plotMinCp = if (cpSpan < 1e-6) minCp - 1.0 else minCp - 0.05 * cpSpan
    val plotMaxCp = if (cpSpan < 1e-6) maxCp + 1.0 else maxCp + 0.05 * cpSpan
    val plotCpSpan = (plotMaxCp - plotMinCp).coerceAtLeast(1e-6)
    val cdCp = stringResource(R.string.cd_layered_disp_cp_graph)
    val isNonDispersive = sweep.configuration.layers.all { it.material.isLossless }

    Text(
      text = String.format(Locale.US, "Phase Velocity cₚ(f) (m/s, %.1f – %.1f)", minCp, maxCp),
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(96.dp)
        .semantics { contentDescription = cdCp }
        .testTag("layered_freq_cp_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      drawLine(LabBorderSubtle, Offset(pad, pad), Offset(pad + w, pad), 1.dp.toPx())
      drawLine(LabBorderSubtle, Offset(pad, pad + h), Offset(pad + w, pad + h), 1.dp.toPx())
      val mx = pad + markerXFrac * w
      drawLine(LabTextMuted.copy(alpha = 0.6f), Offset(mx, pad), Offset(mx, pad + h), 1.dp.toPx(), pathEffect = markerDash)

      for (layerIdx in 0 until layerCount) {
        val isOuter = layerIdx == 0 || layerIdx == layerCount - 1
        val path = Path()
        samples.forEachIndexed { sIdx, sample ->
          val x = pad + xFrac(sample.frequencyHz) * w
          val cp = sample.layerSamples.getOrNull(layerIdx)?.phaseVelocityMPerS ?: plotMinCp
          val y = pad + h - (((cp - plotMinCp) / plotCpSpan).toFloat().coerceIn(0f, 1f)) * h
          if (sIdx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val color = palette[layerIdx % palette.size]
        drawPath(
          path = path,
          color = color,
          style = Stroke(width = if (isOuter) 1.5.dp.toPx() else 2.dp.toPx(), pathEffect = if (isOuter) outerDash else null),
        )
      }
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      for (layerIdx in 0 until layerCount) {
        val isOuter = layerIdx == 0 || layerIdx == layerCount - 1
        Text(
          text = "L${layerIdx + 1}${if (isOuter) " (ref)" else ""}",
          style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
          color = palette[layerIdx % palette.size],
        )
      }
      if (isNonDispersive) {
        Text(
          text = "Flat cₚ = c₀ (lossless)",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
          color = LabTextMuted,
          modifier = Modifier.testTag("layered_freq_cp_notice_lossless"),
        )
      } else {
        Text(
          text = "Dashed = outer ref",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
          color = LabTextMuted,
        )
      }
    }

    // 5. Phase response ∠T_p(f) in radians [-π, π].
    val cdPhase = stringResource(R.string.cd_layered_disp_phase_graph)
    Text(
      text = "Transmission Phase ∠Tₚ(f) (rad, −π to +π)",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(92.dp)
        .semantics { contentDescription = cdPhase }
        .testTag("layered_freq_phase_graph"),
    ) {
      drawRect(LabCanvasBg, size = size)
      val pad = 10.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(10f)
      val h = (size.height - 2f * pad).coerceAtLeast(10f)
      val midY = pad + h * 0.5f
      drawLine(LabBorderSubtle, Offset(pad, midY), Offset(pad + w, midY), 1.dp.toPx())
      val mx = pad + markerXFrac * w
      drawLine(LabTextMuted.copy(alpha = 0.6f), Offset(mx, pad), Offset(mx, pad + h), 1.dp.toPx(), pathEffect = markerDash)

      var prevX = 0f
      var prevY = 0f
      var prevPhase = 0.0
      samples.forEachIndexed { idx, s ->
        val x = pad + xFrac(s.frequencyHz) * w
        val norm = (s.transmissionPhaseRad / PI).toFloat().coerceIn(-1f, 1f)
        val y = midY - norm * (h * 0.45f)
        if (idx > 0 && abs(s.transmissionPhaseRad - prevPhase) < PI) {
          drawLine(LabCoral, Offset(prevX, prevY), Offset(x, y), 1.8.dp.toPx())
        }
        prevX = x
        prevY = y
        prevPhase = s.transmissionPhaseRad
      }
    }
  }
}
