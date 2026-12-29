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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.physics.optics.CoherentSourcesParams
import com.example.physics.optics.CoherentSourcesResult
import com.example.physics.optics.FringeWidthParams
import com.example.physics.optics.FringeWidthResult
import com.example.physics.optics.HuygensMode
import com.example.physics.optics.HuygensParams
import com.example.physics.optics.HuygensResult
import com.example.physics.optics.LightSourcePreset
import com.example.physics.optics.WavefrontGeometry
import com.example.physics.optics.WavefrontParams
import com.example.physics.optics.WavefrontResult
import com.example.physics.optics.YdseParams
import com.example.physics.optics.YdseResult
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Approximate visible-spectrum sRGB mapping for 380–750 nm optical visualizations. */
internal fun wavelengthToRgbColor(wlNm: Double): Color {
  val wl = wlNm.coerceIn(380.0, 750.0)
  val (r, g, b) = when {
    wl < 440 -> Triple(-(wl - 440) / 60.0, 0.0, 1.0)
    wl < 490 -> Triple(0.0, (wl - 440) / 50.0, 1.0)
    wl < 510 -> Triple(0.0, 1.0, -(wl - 510) / 20.0)
    wl < 580 -> Triple((wl - 510) / 70.0, 1.0, 0.0)
    wl < 645 -> Triple(1.0, -(wl - 645) / 65.0, 0.0)
    else -> Triple(1.0, 0.0, 0.0)
  }
  val factor = when {
    wl < 420 -> 0.4 + 0.6 * (wl - 380) / 40.0
    wl > 700 -> 0.4 + 0.6 * (750 - wl) / 50.0
    else -> 1.0
  }
  return Color(
    red = (r * factor).coerceIn(0.0, 1.0).toFloat(),
    green = (g * factor).coerceIn(0.0, 1.0).toFloat(),
    blue = (b * factor).coerceIn(0.0, 1.0).toFloat(),
  )
}

// ==================== O39: Wavefronts ====================
@Composable
internal fun WavefrontStage(result: WavefrontResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val waveColor = wavelengthToRgbColor(result.mediumWavelengthNm.coerceIn(380.0, 750.0))
  val gridColor = colors.divider.copy(alpha = 0.4f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o39_wavefront_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(235.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics { contentDescription = "${result.geometry.label} wavefronts with wavelength ${fmtOpt(result.mediumWavelengthNm, 0)} nm." },
      ) {
        drawOpticalGrid(gridColor)
        val cy = size.height * 0.5f
        when (result.geometry) {
          WavefrontGeometry.PLANE -> {
            val step = (size.width / 8f)
            for (i in 1..7) {
              drawLine(waveColor.copy(alpha = 0.85f), Offset(i * step, 24f), Offset(i * step, size.height - 24f), 3.2f)
            }
            listOf(0.28f, 0.5f, 0.72f).forEach { frac ->
              drawLine(colors.warning, Offset(18f, size.height * frac), Offset(size.width - 18f, size.height * frac), 2f)
            }
          }
          WavefrontGeometry.SPHERICAL -> {
            val cx = size.width * 0.5f
            val maxR = minOf(size.width, size.height) * 0.45f
            for (i in 1..6) {
              val r = maxR * i / 6f
              drawCircle(waveColor.copy(alpha = (1.0f - i * 0.11f).coerceAtLeast(0.28f)), radius = r, center = Offset(cx, cy), style = Stroke(3.0f))
            }
            for (a in 0 until 8) {
              val rad = a * PI / 4.0
              drawLine(colors.warning.copy(alpha = 0.8f), Offset(cx, cy), Offset(cx + (cos(rad) * maxR).toFloat(), cy + (sin(rad) * maxR).toFloat()), 1.8f)
            }
            drawCircle(waveColor, radius = 5f, center = Offset(cx, cy))
          }
          WavefrontGeometry.CYLINDRICAL -> {
            val cx = size.width * 0.24f
            for (i in 1..7) {
              val r = (size.width * 0.70f) * i / 7f
              drawArc(
                color = waveColor.copy(alpha = (1.0f - i * 0.08f).coerceAtLeast(0.32f)),
                startAngle = -55f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(3.0f),
              )
            }
            listOf(-35.0, 0.0, 35.0).forEach { deg ->
              val rad = deg * PI / 180.0
              drawLine(colors.warning.copy(alpha = 0.8f), Offset(cx, cy), Offset(cx + (cos(rad) * size.width * 0.68).toFloat(), cy + (sin(rad) * size.width * 0.68).toFloat()), 1.8f)
            }
            drawLine(waveColor, Offset(cx, cy - 36f), Offset(cx, cy + 36f), 5f, cap = StrokeCap.Round)
          }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Wavefronts", waveColor)
        LegendDot("Orthogonal rays", colors.warning)
      }
    }
  }
}

@Composable
internal fun WavefrontControls(params: WavefrontParams, controller: WavefrontController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      WavefrontGeometry.entries.forEach { g ->
        LabPresetChip(
          label = g.label,
          selected = params.geometry == g,
          onClick = { controller.setGeometry(g) },
          accentColor = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS),
          testTag = "o39_geom_${g.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Wavelength λ₀", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..750f, { controller.setWavelength(it.toDouble()) }, "o39_wl_slider")
    OpticsSliderControl("Medium index n", fmtOpt(params.refractiveIndex, 2), params.refractiveIndex.toFloat(), 1.0f..2.2f, { controller.setIndex(it.toDouble()) }, "o39_n_slider")
    OpticsSliderControl("Probe radius r", "${fmtOpt(params.probeRadiusMm, 2)} mm", params.probeRadiusMm.toFloat(), 0.5f..5.0f, { controller.setProbeRadius(it.toDouble()) }, "o39_r_slider")
  }
}

// ==================== O40: Huygens' Principle ====================
@Composable
internal fun HuygensStage(result: HuygensResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o40_huygens_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(245.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics { contentDescription = "Huygens secondary wavelet construction in ${result.mode.label} mode." },
      ) {
        drawOpticalGrid(gridColor)
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f

        when (result.mode) {
          HuygensMode.FLAT_PROPAGATION -> {
            val baseX = size.width * 0.25f
            val r = size.width * 0.36f * result.primaryStepDistanceNorm.toFloat() / 0.24f
            drawLine(colors.info, Offset(baseX, 24f), Offset(baseX, size.height - 24f), 4f)
            val n = result.waveletCount
            for (i in 0 until n) {
              val y = 36f + (size.height - 72f) * i / (n - 1)
              drawArc(opticsAccent.copy(alpha = 0.55f), -85f, 170f, false, Offset(baseX - r, y - r), Size(r * 2, r * 2), style = Stroke(2f))
              drawCircle(colors.info, 3.5f, Offset(baseX, y))
            }
            drawLine(colors.success, Offset(baseX + r, 24f), Offset(baseX + r, size.height - 24f), 4f)
          }
          HuygensMode.SINGLE_SLIT_WAVELETS -> {
            val wallX = size.width * 0.28f
            val slitHalf = 38f
            drawLine(colors.textSecondary, Offset(wallX, 12f), Offset(wallX, cy - slitHalf), 7f)
            drawLine(colors.textSecondary, Offset(wallX, cy + slitHalf), Offset(wallX, size.height - 12f), 7f)
            val r = size.width * 0.44f * result.primaryStepDistanceNorm.toFloat() / 0.24f
            for (i in -2..2) {
              val y = cy + i * (slitHalf * 0.42f)
              drawArc(opticsAccent.copy(alpha = 0.55f), -85f, 170f, false, Offset(wallX - r, y - r), Size(r * 2, r * 2), style = Stroke(2f))
              drawCircle(colors.success, 3.5f, Offset(wallX, y))
            }
          }
          HuygensMode.REFRACTION_BOUNDARY -> {
            // Lower medium shading.
            drawRect(colors.info.copy(alpha = 0.14f), Offset(0f, cy), Size(size.width, size.height - cy))
            drawLine(colors.borderFocused, Offset(12f, cy), Offset(size.width - 12f, cy), 2.5f)
            val span = size.width * 0.48f
            val xLeft = cx - span * 0.5f
            val xRight = cx + span * 0.5f
            val theta1 = result.incidenceAngleDeg * PI / 180.0
            val r1 = (span * sin(theta1)).toFloat().coerceIn(22f, size.height * 0.40f)
            val r2 = (r1 * result.speedRatioV2OverV1).toFloat().coerceIn(10f, size.height * 0.44f)

            // Incoming wavefront touching boundary at xLeft while right end is r1 above.
            val xTop = xRight
            val yTop = cy - r1
            drawLine(colors.info, Offset(xLeft, cy), Offset(xTop, yTop), 4f)
            // Secondary wavelet from xLeft entering medium 2 with radius r2.
            drawCircle(opticsAccent.copy(alpha = 0.55f), radius = r2, center = Offset(xLeft, cy), style = Stroke(2.4f, pathEffect = dash))
            drawLine(colors.warning, Offset(xTop, yTop), Offset(xRight, cy), 2.5f)
            if (!result.isTotalInternalReflection && result.refractedAngleDeg != null) {
              val t2 = result.refractedAngleDeg * PI / 180.0
              val tx = xLeft + (r2 * sin(t2)).toFloat()
              val ty = cy + (r2 * cos(t2)).toFloat()
              drawLine(colors.success, Offset(xRight, cy), Offset(tx, ty), 4f)
              drawLine(colors.warning, Offset(xLeft, cy), Offset(tx, ty), 2.4f)
            }
          }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Incident WF", colors.info)
        LegendDot("Wavelets", opticsAccent)
        LegendDot("Envelope WF", colors.success)
      }
    }
  }
}

@Composable
internal fun HuygensControls(params: HuygensParams, controller: HuygensController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      HuygensMode.entries.forEach { m ->
        LabPresetChip(
          label = m.label,
          selected = params.mode == m,
          onClick = { controller.setMode(m) },
          accentColor = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS),
          testTag = "o40_mode_${m.name.lowercase()}",
        )
      }
    }
    if (params.mode == HuygensMode.REFRACTION_BOUNDARY) {
      OpticsSliderControl("Incidence θ₁", "${fmtOpt(params.incidenceAngleDeg, 0)}°", params.incidenceAngleDeg.toFloat(), 5f..72f, { controller.setIncidence(it.toDouble()) }, "o40_theta_slider")
      OpticsSliderControl("Index n₁", fmtOpt(params.n1, 2), params.n1.toFloat(), 1.0f..2.0f, { controller.setN1(it.toDouble()) }, "o40_n1_slider")
      OpticsSliderControl("Index n₂", fmtOpt(params.n2, 2), params.n2.toFloat(), 1.0f..2.0f, { controller.setN2(it.toDouble()) }, "o40_n2_slider")
    } else {
      OpticsSliderControl("Time step Δt", "${fmtOpt(params.timeStepScale, 2)}×", params.timeStepScale.toFloat(), 0.4f..1.4f, { controller.setTimeStep(it.toDouble()) }, "o40_dt_slider")
    }
  }
}

// ==================== O42: Young's Double-Slit ====================
@Composable
internal fun YdseStage(result: YdseResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val tint = wavelengthToRgbColor(result.wavelengthNm)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o42_ydse_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      // Spectral fringe band.
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(64.dp)
          .clip(LabTokens.shapes.control)
          .background(Color.Black)
          .semantics { contentDescription = "Young double slit interference fringes with spacing ${fmtOpt(result.fringeWidthMm, 2)} mm." },
      ) {
        val count = result.intensityProfile.size
        val barW = size.width / count.toFloat()
        result.intensityProfile.forEachIndexed { idx, s ->
          drawRect(color = tint.copy(alpha = s.normalizedIntensity.toFloat()), topLeft = Offset(idx * barW, 0f), size = Size(barW + 1f, size.height))
        }
      }
      // Intensity I(y) curve.
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(155.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg),
      ) {
        drawOpticalGrid(colors.divider.copy(alpha = 0.4f))
        val pad = 16f
        val plotW = size.width - pad * 2
        val plotH = size.height - pad * 2
        val path = Path().apply {
          result.intensityProfile.forEachIndexed { idx, s ->
            val x = pad + (idx.toFloat() / result.intensityProfile.lastIndex) * plotW
            val y = pad + (1f - s.normalizedIntensity.toFloat()) * plotH
            if (idx == 0) moveTo(x, y) else lineTo(x, y)
          }
        }
        drawPath(path, tint, style = Stroke(3.0f, cap = StrokeCap.Round))
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("λ = ${fmtOpt(result.wavelengthNm, 0)} nm", tint)
        LegendDot("β = ${fmtOpt(result.fringeWidthMm, 2)} mm", colors.textSecondary)
      }
    }
  }
}

@Composable
internal fun YdseControls(params: YdseParams, controller: YdseController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..750f, { controller.setWavelength(it.toDouble()) }, "o42_wl_slider")
    OpticsSliderControl("Slit sep. d", "${fmtOpt(params.slitSeparationMm, 2)} mm", params.slitSeparationMm.toFloat(), 0.15f..1.50f, { controller.setSlitSeparation(it.toDouble()) }, "o42_d_slider")
    OpticsSliderControl("Screen dist. L", "${fmtOpt(params.screenDistanceM, 2)} m", params.screenDistanceM.toFloat(), 0.5f..3.5f, { controller.setScreenDistance(it.toDouble()) }, "o42_l_slider")
    OpticsSliderControl("Slab thickness t", "${fmtOpt(params.slabThicknessUm, 1)} µm", params.slabThicknessUm.toFloat(), 0f..10f, { controller.setSlabThickness(it.toDouble()) }, "o42_slab_slider")
  }
}

// ==================== O43: Coherent Sources ====================
@Composable
internal fun CoherentSourcesStage(result: CoherentSourcesResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(LabBranchId.OPTICS)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o43_coherence_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(60.dp)
          .clip(LabTokens.shapes.control)
          .background(Color.Black)
          .semantics { contentDescription = "Coherence fringe contrast strip with visibility ${fmtOpt(result.visibility, 2)}." },
      ) {
        val barW = size.width / result.contrastEnvelope.size.toFloat()
        result.contrastEnvelope.forEachIndexed { idx, s ->
          drawRect(color = accent.copy(alpha = s.normalizedIntensity.toFloat()), topLeft = Offset(idx * barW, 0f), size = Size(barW + 1f, size.height))
        }
      }
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(145.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg),
      ) {
        drawOpticalGrid(colors.divider.copy(alpha = 0.4f))
        val pad = 16f
        val plotW = size.width - pad * 2
        val plotH = size.height - pad * 2
        val path = Path().apply {
          result.contrastEnvelope.forEachIndexed { idx, s ->
            val x = pad + idx.toFloat() / result.contrastEnvelope.lastIndex * plotW
            val y = pad + (1f - s.normalizedIntensity.toFloat()) * plotH
            if (idx == 0) moveTo(x, y) else lineTo(x, y)
          }
        }
        drawPath(path, accent, style = Stroke(3.0f, cap = StrokeCap.Round))
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Visibility V = ${fmtOpt(result.visibility, 2)}", accent)
        LegendDot("|γ₁₂| = ${fmtOpt(result.temporalDegreeGamma, 2)}", colors.success)
      }
    }
  }
}

@Composable
internal fun CoherentSourcesControls(params: CoherentSourcesParams, controller: CoherentSourcesController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      LightSourcePreset.entries.forEach { preset ->
        LabPresetChip(
          label = preset.label,
          selected = params.sourcePreset == preset,
          onClick = { controller.setSource(preset) },
          accentColor = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS),
          testTag = "o43_src_${preset.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Path diff. Δs", "${fmtOpt(params.pathDifferenceUm, 1)} µm", params.pathDifferenceUm.toFloat(), 0f..55f, { controller.setPathDiff(it.toDouble()) }, "o43_opd_slider")
    OpticsSliderControl("Source 2 I₂/I₁", fmtOpt(params.intensity2, 2), params.intensity2.toFloat(), 0.05f..2.0f, { controller.setIntensity2(it.toDouble()) }, "o43_i2_slider")
  }
}

// ==================== O44: Fringe Width ====================
@Composable
internal fun FringeWidthStage(result: FringeWidthResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(LabBranchId.OPTICS)
  val tint = wavelengthToRgbColor(result.mediumWavelengthNm.coerceIn(380.0, 750.0))

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o44_fringe_width_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(190.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics { contentDescription = "Air versus medium fringe width comparison." },
      ) {
        drawOpticalGrid(colors.divider.copy(alpha = 0.4f))
        val airStep = (result.airFringeWidthMm.toFloat() * 14f).coerceIn(10f, 95f)
        val medStep = (result.mediumFringeWidthMm.toFloat() * 14f).coerceIn(6f, 95f)
        var x = 16f
        while (x < size.width - 16f) {
          drawRect(colors.info.copy(alpha = 0.72f), Offset(x, 28f), Size(airStep * 0.48f, 52f))
          x += airStep
        }
        x = 16f
        while (x < size.width - 16f) {
          drawRect(tint.copy(alpha = 0.85f), Offset(x, 108f), Size(medStep * 0.48f, 52f))
          x += medStep
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Air β = ${fmtOpt(result.airFringeWidthMm, 2)} mm", colors.info)
        LegendDot("Medium β = ${fmtOpt(result.mediumFringeWidthMm, 2)} mm", accent)
      }
    }
  }
}

@Composable
internal fun FringeWidthControls(params: FringeWidthParams, controller: FringeWidthController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Medium index n", fmtOpt(params.mediumIndex, 2), params.mediumIndex.toFloat(), 1.0f..1.85f, { controller.setMediumIndex(it.toDouble()) }, "o44_n_slider")
    OpticsSliderControl("Wavelength λ₀", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..750f, { controller.setWavelength(it.toDouble()) }, "o44_wl_slider")
    OpticsSliderControl("Slit sep. d", "${fmtOpt(params.slitSeparationMm, 2)} mm", params.slitSeparationMm.toFloat(), 0.15f..1.50f, { controller.setSlitSeparation(it.toDouble()) }, "o44_d_slider")
    OpticsSliderControl("Screen dist. L", "${fmtOpt(params.screenDistanceM, 2)} m", params.screenDistanceM.toFloat(), 0.4f..3.6f, { controller.setScreenDistance(it.toDouble()) }, "o44_l_slider")
  }
}
