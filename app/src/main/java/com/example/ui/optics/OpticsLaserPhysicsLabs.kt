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
import com.example.physics.optics.LaserFundamentalsParams
import com.example.physics.optics.LaserFundamentalsResult
import com.example.physics.optics.LaserLevelScheme
import com.example.physics.optics.LaserModesParams
import com.example.physics.optics.LaserModesResult
import com.example.physics.optics.PopulationInversionParams
import com.example.physics.optics.PopulationInversionResult
import com.example.physics.optics.StimulatedEmissionParams
import com.example.physics.optics.StimulatedEmissionResult
import com.example.physics.optics.TransverseMode
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens

// ==================== O70: Laser Fundamentals ====================
@Composable
internal fun LaserFundamentalsStage(params: LaserFundamentalsParams, result: LaserFundamentalsResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val statusColor = if (result.isLasing) colors.success else colors.warning

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o70_laser_fundamentals_content",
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
            contentDescription = "Laser L-I output power curve, threshold ${fmtOpt(result.thresholdPumpW, 2)} W, output ${fmtOpt(result.outputPowerW, 2)} W."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 20f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH
        val maxPump = 15f
        val maxOut = 6.5f
        fun toX(p: Float) = pad + (p / maxPump) * plotW
        fun toY(o: Float) = baseY - (o / maxOut).coerceIn(0f, 1f) * plotH

        val curve = Path()
        result.powerCurve.forEachIndexed { idx, (p, o) ->
          val x = toX(p.toFloat()); val y = toY(o.toFloat())
          if (idx == 0) curve.moveTo(x, y) else curve.lineTo(x, y)
        }
        drawPath(curve, colors.info, style = Stroke(3.2f, cap = StrokeCap.Round))

        // Threshold marker
        val thX = toX(result.thresholdPumpW.toFloat().coerceIn(0f, maxPump))
        drawLine(colors.warning, Offset(thX, pad), Offset(thX, baseY), 1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)))

        // Live operating dot
        val opX = toX(params.pumpPowerW.toFloat().coerceIn(0f, maxPump))
        val opY = toY(result.outputPowerW.toFloat())
        drawCircle(statusColor, 7f, Offset(opX, opY))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("L–I slope curve", colors.info)
        LegendDot("P_th = ${fmtOpt(result.thresholdPumpW, 2)} W", colors.warning)
        LegendDot(if (result.isLasing) "Lasing" else "Sub-threshold", statusColor)
      }
    }
  }
}

@Composable
internal fun LaserFundamentalsControls(params: LaserFundamentalsParams, controller: LaserFundamentalsController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Pump power P", "${fmtOpt(params.pumpPowerW, 1)} W", params.pumpPowerW.toFloat(), 0f..15f, { controller.setPump(it.toDouble()) }, "o70_pump_slider")
    OpticsSliderControl("Output coupler R₂", "${fmtOpt(params.outputCouplerR2 * 100.0, 0)}%", (params.outputCouplerR2 * 100.0).toFloat(), 40f..99f, { controller.setCouplerR2(it.toDouble() / 100.0) }, "o70_r2_slider")
    OpticsSliderControl("Internal loss", "${fmtOpt(params.internalLossPerRoundTrip * 100.0, 1)}%", (params.internalLossPerRoundTrip * 100.0).toFloat(), 0f..25f, { controller.setLoss(it.toDouble() / 100.0) }, "o70_loss_slider")
    OpticsSliderControl("Cavity length L", "${fmtOpt(params.cavityLengthCm, 0)} cm", params.cavityLengthCm.toFloat(), 5f..200f, { controller.setLength(it.toDouble()) }, "o70_length_slider")
  }
}

// ==================== O71: Stimulated Emission ====================
@Composable
internal fun StimulatedEmissionStage(params: StimulatedEmissionParams, result: StimulatedEmissionResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val wlColor = wavelengthToRgbColor(params.wavelengthNm.coerceIn(380.0, 750.0))

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o71_stimulated_emission_content",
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
            contentDescription = "Log ratio of stimulated to spontaneous emission vs temperature, current regime ${result.regimeLabel}."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 20f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val minT = 300f; val maxT = 12000f
        val minLog = -12f; val maxLog = 2f
        fun toX(t: Float) = pad + ((t - minT) / (maxT - minT)).coerceIn(0f, 1f) * plotW
        fun toY(l: Float) = pad + ((maxLog - l) / (maxLog - minLog)).coerceIn(0f, 1f) * plotH

        // Equality threshold log10(1) = 0
        drawLine(colors.success, Offset(pad, toY(0f)), Offset(size.width - pad, toY(0f)), 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)))

        val path = Path()
        result.ratioCurveVsTemp.forEachIndexed { idx, (t, lg) ->
          val x = toX(t.toFloat()); val y = toY(lg.toFloat())
          if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, wlColor, style = Stroke(3.2f, cap = StrokeCap.Round))

        val currLog = kotlin.math.log10(result.stimToSpontRatioThermal.coerceAtLeast(1e-12)).toFloat()
        drawCircle(colors.warning, 7f, Offset(toX(params.temperatureK.toFloat()), toY(currLog)))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("log₁₀(R_stim/R_spon)", wlColor)
        LegendDot("Parity (R=1)", colors.success)
        LegendDot("T = ${fmtOpt(params.temperatureK, 0)} K", colors.warning)
      }
    }
  }
}

@Composable
internal fun StimulatedEmissionControls(params: StimulatedEmissionParams, controller: StimulatedEmissionController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 250f..5000f, { controller.setWavelength(it.toDouble()) }, "o71_wavelength_slider")
    OpticsSliderControl("Temperature T", "${fmtOpt(params.temperatureK, 0)} K", params.temperatureK.toFloat(), 100f..12000f, { controller.setTemperature(it.toDouble()) }, "o71_temp_slider")
  }
}

// ==================== O72: Population Inversion ====================
@Composable
internal fun PopulationInversionStage(params: PopulationInversionParams, result: PopulationInversionResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val statusColor = if (result.isInverted) colors.success else colors.warning

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o72_population_inversion_content",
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
            contentDescription = "Population inversion curve for ${result.scheme.label}, inversion ${fmtOpt(result.inversionFraction * 100.0, 1)} percent."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 20f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        fun toX(wp: Float) = pad + (wp / 5f) * plotW
        fun toY(inv: Float) = pad + ((1f - inv) / 2f).coerceIn(0f, 1f) * plotH

        // Zero inversion line ΔN = 0
        drawLine(colors.textSecondary, Offset(pad, toY(0f)), Offset(size.width - pad, toY(0f)), 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)))
        drawRect(colors.success.copy(alpha = 0.08f), Offset(pad, pad), Size(plotW, toY(0f) - pad))

        val path = Path()
        result.inversionCurve.forEachIndexed { i, (wp, inv) ->
          val x = toX(wp.toFloat()); val y = toY(inv.toFloat())
          if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, colors.info, style = Stroke(3.2f, cap = StrokeCap.Round))
        drawCircle(statusColor, 7f, Offset(toX(params.normalizedPumpRate.toFloat()), toY(result.inversionFraction.toFloat())))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot(result.scheme.label, colors.info)
        LegendDot(if (result.isInverted) "Gain (ΔN > 0)" else "Absorption (ΔN ≤ 0)", statusColor)
      }
    }
  }
}

@Composable
internal fun PopulationInversionControls(params: PopulationInversionParams, controller: PopulationInversionController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      LaserLevelScheme.entries.forEach { s ->
        LabPresetChip(
          label = s.label,
          selected = params.scheme == s,
          onClick = { controller.setScheme(s) },
          accentColor = accent,
          testTag = "o72_scheme_${s.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Pump rate W_p / A₂₁", fmtOpt(params.normalizedPumpRate, 2), params.normalizedPumpRate.toFloat(), 0f..5f, { controller.setPumpRate(it.toDouble()) }, "o72_pump_slider")
    OpticsSliderControl("Cross-section σ", "${fmtOpt(params.crossSectionM2Scale, 1)}×10⁻²³ m²", params.crossSectionM2Scale.toFloat(), 0.5f..10f, { controller.setCrossSection(it.toDouble()) }, "o72_sigma_slider")
  }
}

// ==================== O74: Laser Modes ====================
@Composable
internal fun LaserModesStage(result: LaserModesResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val accent = colors.branches.accentFor(LabBranchId.OPTICS)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o74_laser_modes_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      // Left: 2D Hermite-Gaussian TEM_mn heatmap
      Canvas(
        modifier = Modifier
          .weight(0.45f)
          .height(175.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Transverse laser mode ${result.transverseMode.label} intensity heatmap."
          },
      ) {
        val g = result.gridSize
        val cellW = size.width / g
        val cellH = size.height / g
        for (iy in 0 until g) {
          for (ix in 0 until g) {
            val v = result.transverseGrid[iy * g + ix]
            drawRect(accent.copy(alpha = (v * 0.95f).coerceIn(0.02f, 1f)), Offset(ix * cellW, iy * cellH), Size(cellW + 0.5f, cellH + 0.5f))
          }
        }
      }
      // Right: Longitudinal frequency comb under Gaussian gain envelope
      Canvas(
        modifier = Modifier
          .weight(0.55f)
          .height(175.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Longitudinal cavity modes, ${result.activeLongitudinalModes} active, FSR ${fmtOpt(result.longitudinalSpacingGhz, 2)} GHz."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 16f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH
        val maxF = (result.modeIntensities.maxOfOrNull { kotlin.math.abs(it.first) } ?: 1.0).coerceAtLeast(0.5).toFloat()
        result.modeIntensities.forEach { (f, amp) ->
          val x = pad + ((f.toFloat() + maxF) / (2f * maxF)) * plotW
          val h = amp.toFloat().coerceIn(0f, 1f) * plotH * 0.9f
          val barColor = if (amp >= 0.5) colors.warning else colors.textMuted
          drawLine(barColor, Offset(x, baseY), Offset(x, baseY - h), 4f, cap = StrokeCap.Round)
        }
      }
    }
  }
}

@Composable
internal fun LaserModesControls(params: LaserModesParams, controller: LaserModesController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      TransverseMode.entries.forEach { m ->
        LabPresetChip(
          label = m.label,
          selected = params.transverseMode == m,
          onClick = { controller.setTransverseMode(m) },
          accentColor = accent,
          testTag = "o74_mode_${m.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Cavity length L", "${fmtOpt(params.cavityLengthCm, 0)} cm", params.cavityLengthCm.toFloat(), 2f..100f, { controller.setLength(it.toDouble()) }, "o74_length_slider")
    OpticsSliderControl("Index n", fmtOpt(params.refractiveIndex, 2), params.refractiveIndex.toFloat(), 1.0f..2.5f, { controller.setIndex(it.toDouble()) }, "o74_index_slider")
    OpticsSliderControl("Gain bandwidth", "${fmtOpt(params.gainBandwidthGhz, 1)} GHz", params.gainBandwidthGhz.toFloat(), 0.5f..10f, { controller.setBandwidth(it.toDouble()) }, "o74_bw_slider")
  }
}
