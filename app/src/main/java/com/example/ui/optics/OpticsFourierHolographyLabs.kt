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
import com.example.physics.optics.FourierApertureKind
import com.example.physics.optics.FourierOpticsParams
import com.example.physics.optics.FourierOpticsResult
import com.example.physics.optics.HolographyParams
import com.example.physics.optics.HolographyResult
import com.example.physics.optics.SpatialFilterType
import com.example.physics.optics.SpatialFilteringParams
import com.example.physics.optics.SpatialFilteringResult
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.cos

// ==================== O67: Fourier Optics ====================
@Composable
internal fun FourierOpticsStage(params: FourierOpticsParams, result: FourierOpticsResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val wlColor = wavelengthToRgbColor(params.wavelengthNm.coerceIn(380.0, 750.0))

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o67_fourier_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      // Top: aperture transmittance t(x)
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(92.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Aperture transmittance profile for ${result.aperture.label}."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 16f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH
        val path = Path()
        result.objectProfile.forEachIndexed { i, v ->
          val x = pad + i.toFloat() / result.objectProfile.lastIndex * plotW
          val y = baseY - v.toFloat() * plotH * 0.85f
          if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawLine(colors.textMuted, Offset(pad, baseY), Offset(size.width - pad, baseY), 1.3f)
        drawPath(path, colors.info, style = Stroke(width = 2.6f, cap = StrokeCap.Round))
      }
      // Bottom: focal plane power spectrum |F{t}(ν)|²
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(140.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Optical Fourier power spectrum, characteristic frequency ${fmtOpt(result.characteristicFreqCyclesPerMm, 2)} cycles per mm."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 16f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH
        val path = Path()
        val fill = Path()
        result.spectrumProfile.forEachIndexed { i, v ->
          val x = pad + i.toFloat() / result.spectrumProfile.lastIndex * plotW
          val y = baseY - v.toFloat() * plotH * 0.9f
          if (i == 0) {
            path.moveTo(x, y); fill.moveTo(x, baseY); fill.lineTo(x, y)
          } else {
            path.lineTo(x, y); fill.lineTo(x, y)
          }
        }
        fill.lineTo(size.width - pad, baseY); fill.close()
        drawPath(fill, wlColor.copy(alpha = 0.22f))
        drawPath(path, wlColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("Aperture t(x)", colors.info)
        LegendDot("Focal spectrum |ℱ(ν)|²", wlColor)
      }
    }
  }
}

@Composable
internal fun FourierOpticsControls(params: FourierOpticsParams, controller: FourierOpticsController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      FourierApertureKind.entries.forEach { kind ->
        LabPresetChip(
          label = kind.label,
          selected = params.aperture == kind,
          onClick = { controller.setAperture(kind) },
          accentColor = accent,
          testTag = "o67_aperture_${kind.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Feature width a", "${fmtOpt(params.featureWidthMm, 2)} mm", params.featureWidthMm.toFloat(), 0.05f..1.0f, { controller.setWidth(it.toDouble()) }, "o67_width_slider")
    OpticsSliderControl("Lens focal length f", "${fmtOpt(params.lensFocalLengthCm, 0)} cm", params.lensFocalLengthCm.toFloat(), 5f..100f, { controller.setFocalLength(it.toDouble()) }, "o67_focal_slider")
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..1550f, { controller.setWavelength(it.toDouble()) }, "o67_wavelength_slider")
  }
}

// ==================== O68: Spatial Filtering ====================
@Composable
internal fun SpatialFilteringStage(result: SpatialFilteringResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o68_spatial_filter_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      // Mask transfer function H(ν)
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(74.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "4f Fourier plane mask H(nu) for ${result.filterType.label}."
          },
      ) {
        val pad = 16f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val segW = plotW / result.maskProfile.size
        result.maskProfile.forEachIndexed { idx, h ->
          drawRect(
            color = if (h > 0.5) colors.success.copy(alpha = 0.45f) else colors.error.copy(alpha = 0.22f),
            topLeft = Offset(pad + idx * segW, pad),
            size = Size(segW + 1f, plotH),
          )
        }
        drawRect(colors.borderSubtle, Offset(pad, pad), Size(plotW, plotH), style = Stroke(1.4f))
      }
      // Input vs filtered spatial waveform
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(145.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Filtered image waveform retaining ${fmtOpt(result.energyRetainedFraction * 100.0, 1)} percent energy."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 16f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH

        val inPath = Path()
        val outPath = Path()
        result.inputProfile.forEachIndexed { i, v ->
          val x = pad + i.toFloat() / result.inputProfile.lastIndex * plotW
          val y = baseY - (v.toFloat()).coerceIn(0f, 1.15f) / 1.15f * plotH
          if (i == 0) inPath.moveTo(x, y) else inPath.lineTo(x, y)
        }
        result.filteredProfile.forEachIndexed { i, v ->
          val x = pad + i.toFloat() / result.filteredProfile.lastIndex * plotW
          val y = baseY - (v.toFloat()).coerceIn(0f, 1.15f) / 1.15f * plotH
          if (i == 0) outPath.moveTo(x, y) else outPath.lineTo(x, y)
        }
        drawPath(inPath, colors.textMuted, style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
        drawPath(outPath, colors.warning, style = Stroke(3.2f, cap = StrokeCap.Round))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("Passband H(ν)", colors.success)
        LegendDot("Input edge", colors.textMuted)
        LegendDot("Filtered output", colors.warning)
      }
    }
  }
}

@Composable
internal fun SpatialFilteringControls(params: SpatialFilteringParams, controller: SpatialFilteringController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      SpatialFilterType.entries.forEach { t ->
        LabPresetChip(
          label = t.label,
          selected = params.filterType == t,
          onClick = { controller.setFilterType(t) },
          accentColor = accent,
          testTag = "o68_filter_${t.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Cutoff ν_c (norm.)", fmtOpt(params.cutoffNormalized, 2), params.cutoffNormalized.toFloat(), 0.08f..0.85f, { controller.setCutoff(it.toDouble()) }, "o68_cutoff_slider")
    OpticsSliderControl("4f lens focal length", "${fmtOpt(params.focalLengthCm, 0)} cm", params.focalLengthCm.toFloat(), 5f..60f, { controller.setFocalLength(it.toDouble()) }, "o68_focal_slider")
  }
}

// ==================== O69: Holography ====================
@Composable
internal fun HolographyStage(params: HolographyParams, result: HolographyResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val wlColor = wavelengthToRgbColor(params.wavelengthNm.coerceIn(380.0, 750.0))

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o69_holography_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(175.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Off-axis hologram diffraction schematic, pitch ${fmtOpt(result.fringeSpacingUm, 2)} micrometers, efficiency ${fmtOpt(result.diffractionEfficiencyPct, 2)} percent."
          },
      ) {
        drawOpticalGrid(gridColor)
        val plateX = size.width * 0.48f
        val cy = size.height * 0.5f
        // Holographic plate
        drawRect(colors.info.copy(alpha = 0.35f), Offset(plateX - 5f, 18f), Size(10f, size.height - 36f))
        drawRect(colors.info, Offset(plateX - 5f, 18f), Size(10f, size.height - 36f), style = Stroke(2f))

        // Reconstruction beam from left at θ_rec
        val recRad = (params.reconstructionAngleDeg * PI / 180.0).toFloat()
        val len = size.width * 0.36f
        val incStart = Offset(plateX - len * cos(recRad), cy - len * sin(recRad))
        drawLine(wlColor, incStart, Offset(plateX, cy), 3.2f, cap = StrokeCap.Round)

        // 0-order undiffracted ray
        val zEnd = Offset(plateX + len * cos(recRad), cy + len * sin(recRad))
        drawLine(colors.textMuted, Offset(plateX, cy), zEnd, 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)))

        // +1 virtual and -1 real diffracted orders
        val vRad = (result.virtualOrderAngleDeg * PI / 180.0).toFloat()
        val rRad = (result.realOrderAngleDeg * PI / 180.0).toFloat()
        drawLine(colors.success, Offset(plateX, cy), Offset(plateX + len * cos(vRad), cy + len * sin(vRad)), 2.8f)
        drawLine(colors.warning, Offset(plateX, cy), Offset(plateX + len * cos(rRad), cy + len * sin(rRad)), 2.8f)
        drawCircle(wlColor, 5f, Offset(plateX, cy))
      }
      // Fringe carrier strip
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(34.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg),
      ) {
        val segW = size.width / result.interferencePattern.size
        result.interferencePattern.forEachIndexed { idx, v ->
          drawRect(wlColor.copy(alpha = v.toFloat().coerceIn(0.05f, 1f)), Offset(idx * segW, 0f), Size(segW + 1f, size.height))
        }
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("Ref/Rec beam", wlColor)
        LegendDot("Virtual (+1)", colors.success)
        LegendDot("Real (−1)", colors.warning)
      }
    }
  }
}

@Composable
internal fun HolographyControls(params: HolographyParams, controller: HolographyController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 400f..1064f, { controller.setWavelength(it.toDouble()) }, "o69_wavelength_slider")
    OpticsSliderControl("Reference angle θ_ref", "${fmtOpt(params.referenceAngleDeg, 1)}°", params.referenceAngleDeg.toFloat(), 5f..60f, { controller.setReferenceAngle(it.toDouble()) }, "o69_ref_slider")
    OpticsSliderControl("Reconstruct θ_rec", "${fmtOpt(params.reconstructionAngleDeg, 1)}°", params.reconstructionAngleDeg.toFloat(), 5f..60f, { controller.setReconstructionAngle(it.toDouble()) }, "o69_rec_slider")
    OpticsSliderControl("Fringe visibility", fmtOpt(params.modulationDepth, 2), params.modulationDepth.toFloat(), 0.1f..1.0f, { controller.setModulation(it.toDouble()) }, "o69_mod_slider")
  }
}
