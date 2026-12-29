package com.example.ui.optics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.physics.optics.KerrMediumPreset
import com.example.physics.optics.NonlinearOpticsParams
import com.example.physics.optics.NonlinearOpticsResult
import com.example.physics.optics.OpticalKerrParams
import com.example.physics.optics.OpticalKerrResult
import com.example.physics.optics.PulseShape
import com.example.physics.optics.SecondHarmonicParams
import com.example.physics.optics.SecondHarmonicResult
import com.example.physics.optics.UltrafastParams
import com.example.physics.optics.UltrafastResult
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens

// ==================== O77: Nonlinear Optics ====================
@Composable
internal fun NonlinearOpticsStage(result: NonlinearOpticsResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o77_nonlinear_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      // Waveform comparison: linear vs anharmonic P(t)
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(145.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Linear versus nonlinear polarization waveform with chi2 and chi3 distortion."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 16f
        val plotW = size.width - pad * 2f
        val cy = size.height * 0.5f
        val maxAmp = (result.nonlinearWave.maxOfOrNull { kotlin.math.abs(it) } ?: 1.0).coerceAtLeast(1.0).toFloat()
        val scaleY = (size.height * 0.38f) / maxAmp
        val lin = Path(); val nl = Path()
        result.linearWave.forEachIndexed { i, v ->
          val x = pad + i.toFloat() / result.linearWave.lastIndex * plotW
          val y = cy - v.toFloat() * scaleY
          if (i == 0) lin.moveTo(x, y) else lin.lineTo(x, y)
        }
        result.nonlinearWave.forEachIndexed { i, v ->
          val x = pad + i.toFloat() / result.nonlinearWave.lastIndex * plotW
          val y = cy - v.toFloat() * scaleY
          if (i == 0) nl.moveTo(x, y) else nl.lineTo(x, y)
        }
        drawPath(lin, colors.textMuted, style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
        drawPath(nl, colors.warning, style = Stroke(3f, cap = StrokeCap.Round))
      }
      // Harmonic bar chart: DC, ω, 2ω, 3ω
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(78.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg),
      ) {
        val barColors = listOf(colors.textSecondary, colors.info, colors.success, colors.error)
        val slot = size.width / 4f
        result.harmonicAmplitudes.forEachIndexed { i, amp ->
          val h = (amp.toFloat().coerceIn(0f, 1f)) * (size.height - 20f)
          drawRect(barColors[i], Offset(slot * i + slot * 0.25f, size.height - 10f - h), Size(slot * 0.5f, h))
        }
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("Linear E(t)", colors.textMuted)
        LegendDot("Nonlinear P(t)", colors.warning)
        LegendDot("2ω / 3ω harmonics", colors.success)
      }
    }
  }
}

@Composable
internal fun NonlinearOpticsControls(params: NonlinearOpticsParams, controller: NonlinearOpticsController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Field strength E₀", fmtOpt(params.fieldStrengthNorm, 2), params.fieldStrengthNorm.toFloat(), 0.1f..1.4f, { controller.setField(it.toDouble()) }, "o77_field_slider")
    OpticsSliderControl("χ⁽²⁾ strength", fmtOpt(params.chi2Strength, 2), params.chi2Strength.toFloat(), 0f..0.8f, { controller.setChi2(it.toDouble()) }, "o77_chi2_slider")
    OpticsSliderControl("χ⁽³⁾ strength", fmtOpt(params.chi3Strength, 2), params.chi3Strength.toFloat(), 0f..0.8f, { controller.setChi3(it.toDouble()) }, "o77_chi3_slider")
  }
}

// ==================== O78: Second-Harmonic Generation ====================
@Composable
internal fun SecondHarmonicStage(params: SecondHarmonicParams, result: SecondHarmonicResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val shgColor = wavelengthToRgbColor(result.harmonicWavelengthNm)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o78_shg_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(210.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "SHG conversion efficiency versus crystal length, current ${fmtOpt(result.conversionEfficiency * 100.0, 1)} percent."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 18f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH
        fun toX(l: Float) = pad + (l / 20f) * plotW
        fun toY(eta: Float) = baseY - (eta / 1f).coerceIn(0f, 1f) * plotH * 0.92f

        val path = Path()
        val fill = Path()
        result.efficiencyVsLength.forEachIndexed { idx, (z, eta) ->
          val x = toX(z.toFloat()); val y = toY(eta.toFloat())
          if (idx == 0) {
            path.moveTo(x, y); fill.moveTo(x, baseY); fill.lineTo(x, y)
          } else {
            path.lineTo(x, y); fill.lineTo(x, y)
          }
        }
        fill.lineTo(size.width - pad, baseY); fill.close()
        drawPath(fill, shgColor.copy(alpha = 0.22f))
        drawPath(path, shgColor, style = Stroke(3.2f, cap = StrokeCap.Round))

        result.coherenceLengthMm?.let { lc ->
          if (lc <= 20.0) {
            drawLine(colors.info, Offset(toX(lc.toFloat()), pad), Offset(toX(lc.toFloat()), baseY), 1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)))
          }
        }
        drawCircle(colors.warning, 7f, Offset(toX(params.crystalLengthMm.toFloat()), toY(result.conversionEfficiency.toFloat())))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("532 nm SHG η(L)", shgColor)
        LegendDot("L_c = ${result.coherenceLengthMm?.let { "${fmtOpt(it, 1)} mm" } ?: "∞"}", colors.info)
      }
    }
  }
}

@Composable
internal fun SecondHarmonicControls(params: SecondHarmonicParams, controller: SecondHarmonicController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Crystal length L", "${fmtOpt(params.crystalLengthMm, 1)} mm", params.crystalLengthMm.toFloat(), 0.5f..20f, { controller.setLength(it.toDouble()) }, "o78_length_slider")
    OpticsSliderControl("Mismatch Δk", "${fmtOpt(params.phaseMismatchPerMm, 2)} rad/mm", params.phaseMismatchPerMm.toFloat(), 0f..5f, { controller.setMismatch(it.toDouble()) }, "o78_dk_slider")
    OpticsSliderControl("Coupling d_eff·E", fmtOpt(params.effectiveCoupling, 2), params.effectiveCoupling.toFloat(), 0.02f..0.35f, { controller.setCoupling(it.toDouble()) }, "o78_coupling_slider")
  }
}

// ==================== O79: Optical Kerr Effect ====================
@Composable
internal fun OpticalKerrStage(result: OpticalKerrResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o79_kerr_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(205.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Self-phase modulation broadened spectrum for B-integral ${fmtOpt(result.bIntegralRad, 2)} radians."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 18f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH

        val path = Path()
        val fill = Path()
        result.selfPhaseSpectrum.forEachIndexed { idx, v ->
          val x = pad + idx.toFloat() / result.selfPhaseSpectrum.lastIndex * plotW
          val y = baseY - v.toFloat() * plotH * 0.9f
          if (idx == 0) {
            path.moveTo(x, y); fill.moveTo(x, baseY); fill.lineTo(x, y)
          } else {
            path.lineTo(x, y); fill.lineTo(x, y)
          }
        }
        fill.lineTo(size.width - pad, baseY); fill.close()
        drawPath(fill, colors.error.copy(alpha = 0.22f))
        drawPath(path, colors.error, style = Stroke(3f, cap = StrokeCap.Round))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("SPM broadened spectrum", colors.error)
        LegendDot("B = ${fmtOpt(result.bIntegralRad, 2)} rad", colors.warning)
      }
    }
  }
}

@Composable
internal fun OpticalKerrControls(params: OpticalKerrParams, controller: OpticalKerrController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      KerrMediumPreset.entries.forEach { m ->
        LabPresetChip(
          label = m.label,
          selected = params.medium == m,
          onClick = { controller.setMedium(m) },
          accentColor = accent,
          testTag = "o79_medium_${m.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Intensity I", "${fmtOpt(params.intensityGwPerCm2, 1)} GW/cm²", params.intensityGwPerCm2.toFloat(), 0.1f..100f, { controller.setIntensity(it.toDouble()) }, "o79_intensity_slider")
    OpticsSliderControl("Path length L", "${fmtOpt(params.interactionLengthCm, 1)} cm", params.interactionLengthCm.toFloat(), 0.5f..30f, { controller.setLength(it.toDouble()) }, "o79_length_slider")
  }
}

// ==================== O80: Ultrafast Optics ====================
@Composable
internal fun UltrafastOpticsStage(result: UltrafastResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o80_ultrafast_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(210.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Transform-limited versus chirped ultrafast pulse, stretched duration ${fmtOpt(result.stretchedDurationFs, 1)} femtoseconds."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 18f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH

        val tfPath = Path(); val chPath = Path(); val chFill = Path()
        result.transformProfile.forEachIndexed { idx, v ->
          val x = pad + idx.toFloat() / result.transformProfile.lastIndex * plotW
          val y = baseY - v.toFloat() * plotH * 0.9f
          if (idx == 0) tfPath.moveTo(x, y) else tfPath.lineTo(x, y)
        }
        result.chirpedProfile.forEachIndexed { idx, v ->
          val x = pad + idx.toFloat() / result.chirpedProfile.lastIndex * plotW
          val y = baseY - v.toFloat() * plotH * 0.9f
          if (idx == 0) {
            chPath.moveTo(x, y); chFill.moveTo(x, baseY); chFill.lineTo(x, y)
          } else {
            chPath.lineTo(x, y); chFill.lineTo(x, y)
          }
        }
        chFill.lineTo(size.width - pad, baseY); chFill.close()
        drawPath(chFill, colors.warning.copy(alpha = 0.22f))
        drawPath(tfPath, colors.info, style = Stroke(2.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
        drawPath(chPath, colors.warning, style = Stroke(3.2f, cap = StrokeCap.Round))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("Transform-limited τ₀", colors.info)
        LegendDot("Chirped τ (${fmtOpt(result.stretchFactor, 1)}×)", colors.warning)
      }
    }
  }
}

@Composable
internal fun UltrafastOpticsControls(params: UltrafastParams, controller: UltrafastOpticsController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      PulseShape.entries.forEach { s ->
        LabPresetChip(
          label = s.label,
          selected = params.pulseShape == s,
          onClick = { controller.setShape(s) },
          accentColor = accent,
          testTag = "o80_shape_${s.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Pulse duration τ₀", "${fmtOpt(params.transformLimitedDurationFs, 0)} fs", params.transformLimitedDurationFs.toFloat(), 10f..500f, { controller.setDuration(it.toDouble()) }, "o80_duration_slider")
    OpticsSliderControl("GDD dispersion", "${fmtOpt(params.gddFs2, 0)} fs²", params.gddFs2.toFloat(), 0f..20000f, { controller.setGdd(it.toDouble()) }, "o80_gdd_slider")
    OpticsSliderControl("Pulse energy", "${fmtOpt(params.pulseEnergyNj, 1)} nJ", params.pulseEnergyNj.toFloat(), 0.1f..1000f, { controller.setEnergy(it.toDouble()) }, "o80_energy_slider")
  }
}
