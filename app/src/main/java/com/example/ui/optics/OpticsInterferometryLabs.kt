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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.physics.optics.GratingParams
import com.example.physics.optics.GratingResult
import com.example.physics.optics.MichelsonParams
import com.example.physics.optics.MichelsonResult
import com.example.physics.optics.NewtonsRingsParams
import com.example.physics.optics.NewtonsRingsResult
import com.example.physics.optics.ThinFilmParams
import com.example.physics.optics.ThinFilmPreset
import com.example.physics.optics.ThinFilmResult
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens

// ==================== O45: Thin-Film Interference ====================
@Composable
internal fun ThinFilmStage(result: ThinFilmResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val peakColor = wavelengthToRgbColor(result.dominantConstructiveNm)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o45_thin_film_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      // Cross-section bouncing rays.
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(115.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics { contentDescription = "Thin film ${result.preset.label} reflectance spectrum." },
      ) {
        val topY = size.height * 0.38f
        val botY = size.height * 0.72f
        drawRect(colors.info.copy(alpha = 0.25f), Offset(0f, topY), Size(size.width, botY - topY))
        drawRect(colors.textSecondary.copy(alpha = 0.16f), Offset(0f, botY), Size(size.width, size.height - botY))
        val hit1 = Offset(size.width * 0.36f, topY)
        val hit2 = Offset(size.width * 0.50f, botY)
        val hit3 = Offset(size.width * 0.64f, topY)
        drawLine(colors.warning, Offset(size.width * 0.18f, 12f), hit1, 2.6f)
        drawLine(peakColor, hit1, Offset(size.width * 0.54f, 12f), 2.6f)
        drawLine(colors.warning, hit1, hit2, 2.4f)
        drawLine(peakColor, hit2, hit3, 2.4f)
        drawLine(peakColor, hit3, Offset(size.width * 0.82f, 12f), 2.6f)
      }
      // Rainbow Airy reflectance R(λ) spectrum.
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(125.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg),
      ) {
        drawOpticalGrid(gridColor)
        val pad = 14f
        val plotW = size.width - pad * 2
        val plotH = size.height - pad * 2
        val maxR = (result.spectrum.maxOf { it.reflectance } * 1.15).coerceAtLeast(0.10)
        result.spectrum.forEachIndexed { idx, sample ->
          val x = pad + idx.toFloat() / result.spectrum.lastIndex * plotW
          val barH = (sample.reflectance / maxR).toFloat() * plotH
          drawRect(wavelengthToRgbColor(sample.wavelengthNm).copy(alpha = 0.82f), Offset(x, pad + plotH - barH), Size((plotW / result.spectrum.size) + 1f, barH))
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Peak λ ≈ ${fmtOpt(result.dominantConstructiveNm, 0)} nm", peakColor)
        LegendDot(if (result.hasHalfWaveShift) "Net π shift" else "Net 0 shift", colors.info)
      }
    }
  }
}

@Composable
internal fun ThinFilmControls(params: ThinFilmParams, controller: ThinFilmController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      ThinFilmPreset.entries.forEach { preset ->
        LabPresetChip(
          label = preset.label,
          selected = params.preset == preset,
          onClick = { controller.setPreset(preset) },
          accentColor = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS),
          testTag = "o45_preset_${preset.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Thickness t", "${fmtOpt(params.thicknessNm, 0)} nm", params.thicknessNm.toFloat(), 50f..750f, { controller.setThickness(it.toDouble()) }, "o45_t_slider")
    OpticsSliderControl("Incidence θ₁", "${fmtOpt(params.incidenceAngleDeg, 0)}°", params.incidenceAngleDeg.toFloat(), 0f..60f, { controller.setAngle(it.toDouble()) }, "o45_ang_slider")
    OpticsSliderControl("Probe λ", "${fmtOpt(params.targetWavelengthNm, 0)} nm", params.targetWavelengthNm.toFloat(), 380f..740f, { controller.setTargetWavelength(it.toDouble()) }, "o45_wl_slider")
  }
}

// ==================== O46: Newton's Rings ====================
@Composable
internal fun NewtonsRingsStage(result: NewtonsRingsResult, wavelengthNm: Double, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val ringColor = wavelengthToRgbColor(wavelengthNm)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o46_newtons_rings_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(235.dp)
          .clip(LabTokens.shapes.control)
          .background(Color.Black)
          .semantics { contentDescription = "Newton concentric interference rings with dark center." },
      ) {
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val maxVisualR = minOf(size.width, size.height) * 0.45f
        val maxPhysR = result.darkRadiiMm.last().coerceAtLeast(1e-3)
        // Draw bright rings glowing around central dark spot.
        result.brightRadiiMm.forEachIndexed { idx, rMm ->
          val px = (rMm / maxPhysR).toFloat() * maxVisualR
          drawCircle(ringColor.copy(alpha = 0.78f - idx * 0.04f), radius = px, center = center, style = Stroke(width = 4.5f))
        }
        // Central destructive dark contact spot.
        drawCircle(Color.Black, radius = 9f, center = center)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Bright rings", ringColor)
        LegendDot("Dark center (π shift)", colors.textSecondary)
      }
    }
  }
}

@Composable
internal fun NewtonsRingsControls(params: NewtonsRingsParams, controller: NewtonsRingsController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 400f..700f, { controller.setWavelength(it.toDouble()) }, "o46_wl_slider")
    OpticsSliderControl("Lens radius R", "${fmtOpt(params.lensRadiusM, 2)} m", params.lensRadiusM.toFloat(), 0.30f..3.5f, { controller.setLensRadius(it.toDouble()) }, "o46_r_slider")
    OpticsSliderControl("Gap index n", fmtOpt(params.gapIndex, 2), params.gapIndex.toFloat(), 1.0f..1.65f, { controller.setGapIndex(it.toDouble()) }, "o46_n_slider")
    OpticsSliderControl("Ring order m", "${params.highlightOrder}", params.highlightOrder.toFloat(), 1f..10f, { controller.setOrder(it.toInt()) }, "o46_m_slider")
  }
}

// ==================== O47: Michelson Interferometer ====================
@Composable
internal fun MichelsonStage(result: MichelsonResult, wavelengthNm: Double, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val tint = wavelengthToRgbColor(wavelengthNm)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o47_michelson_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
        // Left: Split-beam schematic.
        Canvas(
          modifier = Modifier
            .weight(1.1f)
            .height(210.dp)
            .clip(LabTokens.shapes.control)
            .background(colors.canvasBg)
            .semantics { contentDescription = "Michelson interferometer split-beam schematic and Haidinger rings." },
        ) {
          val cx = size.width * 0.50f
          val cy = size.height * 0.56f
          // Source -> BS -> M1 (top) & M2 (right) -> Detector (bottom).
          drawLine(tint, Offset(12f, cy), Offset(cx, cy), 3.0f)
          drawLine(tint.copy(alpha = 0.85f), Offset(cx, cy), Offset(cx, 24f), 2.5f)
          drawLine(tint.copy(alpha = 0.85f), Offset(cx, cy), Offset(size.width - 18f, cy), 2.5f)
          drawLine(tint, Offset(cx, cy), Offset(cx, size.height - 20f), 3.0f)
          // Beam splitter 45°, M1, M2.
          drawLine(colors.info, Offset(cx - 20f, cy + 20f), Offset(cx + 20f, cy - 20f), 4.5f, cap = StrokeCap.Round)
          drawLine(colors.textPrimary, Offset(cx - 22f, 22f), Offset(cx + 22f, 22f), 5f, cap = StrokeCap.Round)
          drawLine(colors.warning, Offset(size.width - 16f, cy - 22f), Offset(size.width - 16f, cy + 22f), 5f, cap = StrokeCap.Round)
        }
        // Right: Haidinger circular fringe detector view.
        Canvas(
          modifier = Modifier
            .weight(1f)
            .height(210.dp)
            .clip(LabTokens.shapes.control)
            .background(Color.Black),
        ) {
          val center = Offset(size.width * 0.5f, size.height * 0.5f)
          val maxR = minOf(size.width, size.height) * 0.45f
          for (i in result.ringIntensities.lastIndex downTo 0) {
            val frac = i.toFloat() / result.ringIntensities.lastIndex
            drawCircle(tint.copy(alpha = result.ringIntensities[i].toFloat()), radius = maxR * frac, center = center)
          }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Beam splitter", colors.info)
        LegendDot("Movable M₂", colors.warning)
        LegendDot("ΔN = ${fmtOpt(result.fringeShiftCount, 2)} fringes", tint)
      }
    }
  }
}

@Composable
internal fun MichelsonControls(params: MichelsonParams, controller: MichelsonController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Mirror shift Δd", "${fmtOpt(params.mirrorShiftUm, 2)} µm", params.mirrorShiftUm.toFloat(), 0f..8f, { controller.setMirrorShift(it.toDouble()) }, "o47_shift_slider")
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 400f..700f, { controller.setWavelength(it.toDouble()) }, "o47_wl_slider")
    OpticsSliderControl("Gas cell index n", fmtOpt(params.cellIndex, 3), params.cellIndex.toFloat(), 1.0f..1.35f, { controller.setCellIndex(it.toDouble()) }, "o47_n_slider")
  }
}

// ==================== O53: Diffraction Gratings ====================
@Composable
internal fun DiffractionGratingStage(result: GratingResult, wavelengthNm: Double, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val tint = wavelengthToRgbColor(wavelengthNm)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o53_grating_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(225.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics { contentDescription = "Diffraction grating multi-slit intensity profile with resolving power ${result.resolvingPowerR}." },
      ) {
        drawOpticalGrid(colors.divider.copy(alpha = 0.4f))
        val pad = 16f
        val plotW = size.width - pad * 2
        val plotH = size.height - pad * 2
        val path = Path().apply {
          result.spectrumProfile.forEachIndexed { idx, s ->
            val x = pad + idx.toFloat() / result.spectrumProfile.lastIndex * plotW
            val y = pad + (1f - s.normalizedIntensity.toFloat()) * plotH
            if (idx == 0) moveTo(x, y) else lineTo(x, y)
          }
        }
        drawPath(path, tint, style = Stroke(2.6f, cap = StrokeCap.Round))
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Principal maxima", tint)
        LegendDot("R = ${result.resolvingPowerR}", colors.success)
        LegendDot("Max order m = ${result.maxVisibleOrder}", colors.textSecondary)
      }
    }
  }
}

@Composable
internal fun DiffractionGratingControls(params: GratingParams, controller: DiffractionGratingController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Grating density", "${fmtOpt(params.linesPerMm, 0)} /mm", params.linesPerMm.toFloat(), 150f..1200f, { controller.setLinesPerMm(it.toDouble()) }, "o53_lines_slider")
    OpticsSliderControl("Illuminated slits N", "${params.slitCountN}", params.slitCountN.toFloat(), 2f..20f, { controller.setSlitCount(it.toInt()) }, "o53_slits_slider")
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..750f, { controller.setWavelength(it.toDouble()) }, "o53_wl_slider")
    OpticsSliderControl("Target order m", "${params.diffractionOrder}", params.diffractionOrder.toFloat(), 1f..4f, { controller.setOrder(it.toInt()) }, "o53_order_slider")
  }
}
