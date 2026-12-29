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
import com.example.physics.optics.BirefringenceParams
import com.example.physics.optics.BirefringenceResult
import com.example.physics.optics.ChiralPreset
import com.example.physics.optics.CrystalPreset
import com.example.physics.optics.DoubleRefractionParams
import com.example.physics.optics.DoubleRefractionResult
import com.example.physics.optics.FraunhoferParams
import com.example.physics.optics.FraunhoferResult
import com.example.physics.optics.FresnelParams
import com.example.physics.optics.FresnelResult
import com.example.physics.optics.InstrumentKind
import com.example.physics.optics.OpticalActivityParams
import com.example.physics.optics.OpticalActivityResult
import com.example.physics.optics.RayleighParams
import com.example.physics.optics.RayleighResult
import com.example.physics.optics.ResolutionVerdict
import com.example.physics.optics.ResolvingPowerParams
import com.example.physics.optics.ResolvingPowerResult
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

// ==================== O49: Fresnel Diffraction ====================
@Composable
internal fun FresnelStage(result: FresnelResult, wavelengthNm: Double, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val beamColor = wavelengthToRgbColor(wavelengthNm)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o49_fresnel_content",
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
            contentDescription = "Fresnel near-field diffraction profile, N_F=${fmtOpt(result.fresnelNumber, 2)}, ${result.regimeLabel}."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 18f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH

        // Shade geometric aperture shadow boundary (|u| <= 0.5 -> middle half of plot)
        val apLeft = pad + plotW * 0.25f
        val apRight = pad + plotW * 0.75f
        drawRect(
          color = beamColor.copy(alpha = 0.08f),
          topLeft = Offset(apLeft, pad),
          size = Size(apRight - apLeft, plotH),
        )
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
        drawLine(colors.textMuted, Offset(apLeft, pad), Offset(apLeft, baseY), 1.4f, pathEffect = dash)
        drawLine(colors.textMuted, Offset(apRight, pad), Offset(apRight, baseY), 1.4f, pathEffect = dash)
        drawLine(colors.textSecondary.copy(alpha = 0.5f), Offset(pad, baseY), Offset(size.width - pad, baseY), 1.6f)

        val maxI = 1.4f
        val curve = Path()
        val fill = Path()
        result.radialProfile.forEachIndexed { idx, v ->
          val x = pad + idx.toFloat() / result.radialProfile.lastIndex * plotW
          val y = baseY - (v.toFloat() / maxI).coerceIn(0f, 1f) * plotH
          if (idx == 0) {
            curve.moveTo(x, y)
            fill.moveTo(x, baseY)
            fill.lineTo(x, y)
          } else {
            curve.lineTo(x, y)
            fill.lineTo(x, y)
          }
        }
        fill.lineTo(size.width - pad, baseY)
        fill.close()
        drawPath(fill, beamColor.copy(alpha = 0.18f))
        drawPath(curve, beamColor, style = Stroke(width = 3f, cap = StrokeCap.Round))

        // On-axis center marker
        val midX = size.width * 0.5f
        val onAxisNorm = (result.onAxisRelativeIntensity.coerceIn(0.0, 4.0) / 4.0).toFloat()
        val markerY = baseY - onAxisNorm * plotH * 0.85f
        drawLine(colors.warning.copy(alpha = 0.55f), Offset(midX, pad), Offset(midX, baseY), 1.4f, pathEffect = dash)
        drawCircle(colors.warning, radius = 6f, center = Offset(midX, markerY))
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        LegendDot("Aperture region", beamColor)
        LegendDot("On-axis I/I₀ = ${fmtOpt(result.onAxisRelativeIntensity, 2)}", colors.warning)
        LegendDot("N_F = ${fmtOpt(result.fresnelNumber, 2)}", colors.textSecondary)
      }
    }
  }
}

@Composable
internal fun FresnelControls(params: FresnelParams, controller: FresnelController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Aperture width a", "${fmtOpt(params.apertureWidthMm, 2)} mm", params.apertureWidthMm.toFloat(), 0.2f..5.0f, { controller.setAperture(it.toDouble()) }, "o49_aperture_slider")
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..750f, { controller.setWavelength(it.toDouble()) }, "o49_wavelength_slider")
    OpticsSliderControl("Screen distance L", "${fmtOpt(params.screenDistanceM, 2)} m", params.screenDistanceM.toFloat(), 0.02f..5.0f, { controller.setDistance(it.toDouble()) }, "o49_distance_slider")
  }
}

// ==================== O50: Fraunhofer Diffraction ====================
@Composable
internal fun FraunhoferStage(result: FraunhoferResult, wavelengthNm: Double, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val beamColor = wavelengthToRgbColor(wavelengthNm)
  val validityColor = if (result.isValidFarField) colors.success else colors.warning

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o50_fraunhofer_content",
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
            contentDescription = "Fraunhofer single-slit sinc-squared profile, central width ${fmtOpt(result.centralMaxWidthMm, 1)} mm."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 18f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH - 22f
        val graphH = plotH - 26f

        // Intensity bar along bottom representing fringe band
        val segCount = result.intensityProfile.size
        val segW = plotW / segCount
        result.intensityProfile.forEachIndexed { idx, v ->
          drawRect(
            color = beamColor.copy(alpha = (v.toFloat() * 0.95f).coerceIn(0f, 1f)),
            topLeft = Offset(pad + idx * segW, baseY + 6f),
            size = Size(segW + 1f, 16f),
          )
        }

        // Far-field sinc² curve
        val path = Path()
        val fill = Path()
        result.intensityProfile.forEachIndexed { idx, v ->
          val x = pad + idx.toFloat() / result.intensityProfile.lastIndex * plotW
          val y = baseY - v.toFloat().coerceIn(0f, 1f) * graphH
          if (idx == 0) {
            path.moveTo(x, y)
            fill.moveTo(x, baseY)
            fill.lineTo(x, y)
          } else {
            path.lineTo(x, y)
            fill.lineTo(x, y)
          }
        }
        fill.lineTo(size.width - pad, baseY)
        fill.close()
        drawPath(fill, beamColor.copy(alpha = 0.22f))
        drawPath(path, beamColor, style = Stroke(width = 3f, cap = StrokeCap.Round))

        // First minima markers at u = ±1 across ±3.2 span
        val leftMinX = pad + ((3.2f - 1f) / 6.4f) * plotW
        val rightMinX = pad + ((3.2f + 1f) / 6.4f) * plotW
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
        drawLine(validityColor, Offset(leftMinX, pad), Offset(leftMinX, baseY), 1.6f, pathEffect = dash)
        drawLine(validityColor, Offset(rightMinX, pad), Offset(rightMinX, baseY), 1.6f, pathEffect = dash)
        drawLine(validityColor, Offset(leftMinX, pad + 10f), Offset(rightMinX, pad + 10f), 2.4f)
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        LegendDot("I(θ) = I₀ sinc²(β)", beamColor)
        LegendDot(if (result.isValidFarField) "L ≥ 2a²/λ (valid)" else "L < 2a²/λ (near)", validityColor)
      }
    }
  }
}

@Composable
internal fun FraunhoferControls(params: FraunhoferParams, controller: FraunhoferController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Slit width a", "${fmtOpt(params.apertureWidthMm, 2)} mm", params.apertureWidthMm.toFloat(), 0.04f..1.0f, { controller.setAperture(it.toDouble()) }, "o50_aperture_slider")
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..750f, { controller.setWavelength(it.toDouble()) }, "o50_wavelength_slider")
    OpticsSliderControl("Screen distance L", "${fmtOpt(params.screenDistanceM, 2)} m", params.screenDistanceM.toFloat(), 0.2f..6.0f, { controller.setDistance(it.toDouble()) }, "o50_distance_slider")
  }
}

// ==================== O54: Resolving Power ====================
@Composable
internal fun ResolvingPowerStage(result: ResolvingPowerResult, wavelengthNm: Double, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val wlColor = wavelengthToRgbColor(wavelengthNm)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o54_resolving_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(190.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "${result.instrument.label} resolving power ${fmtOpt(result.resolvingPower, 0)}, limit ${fmtOpt(result.limitValue, 2)} ${result.limitUnit}."
          },
      ) {
        drawOpticalGrid(gridColor)
        val cy = size.height * 0.50f
        // Visual representation of aperture/slit width & minimum resolvable separation gauge
        val cxLeft = size.width * 0.28f
        val cxRight = size.width * 0.72f
        val normScale = when (result.instrument) {
          InstrumentKind.TELESCOPE -> (result.limitValue / 10.0).coerceIn(0.08, 1.0)
          InstrumentKind.MICROSCOPE -> (result.limitValue / 2.0).coerceIn(0.08, 1.0)
          InstrumentKind.GRATING -> (result.limitValue / 10.0).coerceIn(0.08, 1.0)
        }.toFloat()

        // Left: schematic instrument element
        drawCircle(opticsAccent.copy(alpha = 0.20f), radius = 44f, center = Offset(cxLeft, cy))
        drawCircle(opticsAccent, radius = 44f, center = Offset(cxLeft, cy), style = Stroke(width = 3f))
        if (result.instrument == InstrumentKind.GRATING) {
          for (i in -3..3) {
            val gx = cxLeft + i * 9f
            drawLine(wlColor, Offset(gx, cy - 30f), Offset(gx, cy + 30f), 2f)
          }
        } else {
          drawCircle(wlColor.copy(alpha = 0.45f), radius = 40f * (1.1f - normScale * 0.55f), center = Offset(cxLeft, cy))
        }

        // Right: dual Airy/spectral spots separated by scaled limit
        val sep = 8f + normScale * 44f
        drawCircle(wlColor.copy(alpha = 0.7f), radius = 16f, center = Offset(cxRight - sep * 0.5f, cy))
        drawCircle(colors.info.copy(alpha = 0.7f), radius = 16f, center = Offset(cxRight + sep * 0.5f, cy))
        drawLine(colors.warning, Offset(cxRight - sep * 0.5f, cy + 34f), Offset(cxRight + sep * 0.5f, cy + 34f), 2.5f)
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        LegendDot("${result.instrument.label}: ${result.formulaLabel}", opticsAccent)
        LegendDot("Limit = ${fmtOpt(result.limitValue, 2)} ${result.limitUnit}", colors.warning)
      }
    }
  }
}

@Composable
internal fun ResolvingPowerControls(params: ResolvingPowerParams, controller: ResolvingPowerController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      InstrumentKind.entries.forEach { kind ->
        LabPresetChip(
          label = kind.label,
          selected = params.instrument == kind,
          onClick = { controller.setInstrument(kind) },
          accentColor = accent,
          testTag = "o54_instrument_${kind.name.lowercase()}",
        )
      }
    }
    when (params.instrument) {
      InstrumentKind.TELESCOPE -> OpticsSliderControl("Aperture D", "${fmtOpt(params.apertureOrNa, 0)} mm", params.apertureOrNa.toFloat(), 10f..500f, { controller.setApertureOrNa(it.toDouble()) }, "o54_aperture_slider")
      InstrumentKind.MICROSCOPE -> OpticsSliderControl("Numerical aperture NA", fmtOpt(params.apertureOrNa, 2), params.apertureOrNa.toFloat(), 0.10f..1.40f, { controller.setApertureOrNa(it.toDouble()) }, "o54_na_slider")
      InstrumentKind.GRATING -> OpticsSliderControl("Product m·N", params.gratingOrderTimesN.toString(), params.gratingOrderTimesN.toFloat(), 20f..10000f, { controller.setGratingMn(it.toInt()) }, "o54_mn_slider")
    }
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..750f, { controller.setWavelength(it.toDouble()) }, "o54_wavelength_slider")
  }
}

// ==================== O55: Rayleigh Criterion ====================
@Composable
internal fun RayleighStage(result: RayleighResult, wavelengthNm: Double, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val s1Color = wavelengthToRgbColor(wavelengthNm)
  val s2Color = colors.info
  val dipColor = when (result.verdict) {
    ResolutionVerdict.RESOLVED, ResolutionVerdict.JUST_RESOLVED -> colors.success
    ResolutionVerdict.SPARROW_LIMIT -> colors.warning
    ResolutionVerdict.UNRESOLVED -> colors.error
  }

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o55_rayleigh_content",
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
            contentDescription = "Rayleigh criterion two overlapping Airy profiles, central dip ${fmtOpt(result.centralDipRatio * 100.0, 1)} percent, ${result.verdict.label}."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 18f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH

        fun drawCurve(data: List<Double>, color: androidx.compose.ui.graphics.Color, width: Float, dashed: Boolean) {
          val path = Path()
          data.forEachIndexed { idx, v ->
            val x = pad + idx.toFloat() / data.lastIndex * plotW
            val y = baseY - v.toFloat().coerceIn(0f, 1f) * plotH * 0.92f
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
          }
          drawPath(
            path = path,
            color = color,
            style = Stroke(
              width = width,
              cap = StrokeCap.Round,
              pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6f, 5f)) else null,
            ),
          )
        }

        drawCurve(result.source1Profile, s1Color.copy(alpha = 0.65f), 2f, dashed = true)
        drawCurve(result.source2Profile, s2Color.copy(alpha = 0.65f), 2f, dashed = true)
        drawCurve(result.combinedProfile, dipColor, 3.2f, dashed = false)

        // Saddle dip dot at x = 0
        val dipY = baseY - result.centralDipRatio.toFloat().coerceIn(0f, 1f) * plotH * 0.92f
        drawCircle(colors.warning, radius = 6f, center = Offset(size.width * 0.5f, dipY))
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        LegendDot("Source 1", s1Color)
        LegendDot("Source 2", s2Color)
        LegendDot("Sum (${result.verdict.label})", dipColor)
      }
    }
  }
}

@Composable
internal fun RayleighControls(params: RayleighParams, controller: RayleighController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Separation θ / θ_R", "${fmtOpt(params.separationRatioToRayleigh, 2)}×", params.separationRatioToRayleigh.toFloat(), 0.2f..2.2f, { controller.setRatio(it.toDouble()) }, "o55_ratio_slider")
    OpticsSliderControl("Aperture Ø", "${fmtOpt(params.apertureMm, 1)} mm", params.apertureMm.toFloat(), 0.2f..20.0f, { controller.setAperture(it.toDouble()) }, "o55_aperture_slider")
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..750f, { controller.setWavelength(it.toDouble()) }, "o55_wavelength_slider")
  }
}

// ==================== O59: Birefringence ====================
@Composable
internal fun BirefringenceStage(result: BirefringenceResult, wavelengthNm: Double, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val wlColor = wavelengthToRgbColor(wavelengthNm)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o59_birefringence_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(200.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Birefringence in ${result.crystal.label}, retardance ${fmtOpt(result.retardanceWaves, 2)} waves, ${result.outputEllipticityLabel}."
          },
      ) {
        drawOpticalGrid(gridColor)
        val cy = size.height * 0.50f
        val slabLeft = size.width * 0.34f
        val slabRight = size.width * 0.56f
        // Crystal slab
        drawRect(colors.info.copy(alpha = 0.22f), Offset(slabLeft, 24f), Size(slabRight - slabLeft, size.height - 48f))
        drawRect(colors.info, Offset(slabLeft, 24f), Size(slabRight - slabLeft, size.height - 48f), style = Stroke(width = 2.2f))

        // Fast & slow orthogonal wave traces
        val amp = 32f
        val fastPath = Path()
        val slowPath = Path()
        val shift = (result.retardanceRad % (2.0 * PI)).toFloat()
        for (i in 0..80) {
          val t = i / 80f
          val x = 18f + t * (size.width * 0.72f - 18f)
          val k = 14f * t
          val phaseSlow = if (x > slabLeft) ((x - slabLeft) / (slabRight - slabLeft)).coerceAtMost(1f) * shift else 0f
          val yf = cy - amp * sin(k)
          val ys = cy - amp * sin(k - phaseSlow)
          if (i == 0) { fastPath.moveTo(x, yf); slowPath.moveTo(x, ys) }
          else { fastPath.lineTo(x, yf); slowPath.lineTo(x, ys) }
        }
        drawPath(fastPath, wlColor, style = Stroke(width = 2.4f))
        drawPath(slowPath, colors.warning, style = Stroke(width = 2.4f))

        // Output Lissajous polarization ellipse on the right
        val ecx = size.width * 0.84f
        val er = 34f
        val ellipse = Path()
        for (i in 0..60) {
          val a = (i / 60f) * 2f * PI.toFloat()
          val ex = ecx + er * cos(a)
          val ey = cy - er * cos(a - shift)
          if (i == 0) ellipse.moveTo(ex, ey) else ellipse.lineTo(ex, ey)
        }
        drawCircle(colors.borderSubtle, radius = er + 4f, center = Offset(ecx, cy), style = Stroke(1.2f))
        drawPath(ellipse, wlColor, style = Stroke(width = 3f))
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        LegendDot("Fast axis (o/e)", wlColor)
        LegendDot("Slow (Δ = ${fmtOpt(result.retardanceWaves, 2)}λ)", colors.warning)
        LegendDot(result.outputEllipticityLabel, colors.info)
      }
    }
  }
}

@Composable
internal fun BirefringenceControls(params: BirefringenceParams, controller: BirefringenceController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      CrystalPreset.entries.forEach { preset ->
        LabPresetChip(
          label = preset.label,
          selected = params.crystal == preset,
          onClick = { controller.setCrystal(preset) },
          accentColor = accent,
          testTag = "o59_crystal_${preset.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Plate thickness d", "${fmtOpt(params.thicknessUm, 1)} µm", params.thicknessUm.toFloat(), 0.5f..120.0f, { controller.setThickness(it.toDouble()) }, "o59_thickness_slider")
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..750f, { controller.setWavelength(it.toDouble()) }, "o59_wavelength_slider")
  }
}

// ==================== O60: Double Refraction ====================
@Composable
internal fun DoubleRefractionStage(params: DoubleRefractionParams, result: DoubleRefractionResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o60_double_refraction_content",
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
            contentDescription = "Double refraction slab splitting ray into o-ray ${fmtOpt(result.ordinaryAngleDeg, 1)} degrees and e-ray ${fmtOpt(result.extraordinaryAngleDeg, 1)} degrees."
          },
      ) {
        drawOpticalGrid(gridColor)
        val topY = size.height * 0.28f
        val botY = size.height * 0.72f
        val slabH = botY - topY
        val entryX = size.width * 0.44f

        // Calcite / uniaxial slab
        drawRect(colors.info.copy(alpha = 0.16f), Offset(28f, topY), Size(size.width - 56f, slabH))
        drawRect(colors.info, Offset(28f, topY), Size(size.width - 56f, slabH), style = Stroke(2.2f))

        // Normal & optic axis marker
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
        drawLine(colors.textMuted, Offset(entryX, 14f), Offset(entryX, size.height - 14f), 1.4f, pathEffect = dash)
        val psiRad = (params.opticAxisAngleDeg * PI / 180.0).toFloat()
        val oaCenter = Offset(size.width * 0.80f, (topY + botY) * 0.5f)
        drawLine(
          colors.textSecondary,
          Offset(oaCenter.x - 28f * sin(psiRad), oaCenter.y - 28f * cos(psiRad)),
          Offset(oaCenter.x + 28f * sin(psiRad), oaCenter.y + 28f * cos(psiRad)),
          2.2f,
        )

        // Incident unpolarized ray
        val incRad = (params.incidenceAngleDeg * PI / 180.0).toFloat()
        val incLen = topY - 12f
        val incStart = Offset(entryX - incLen * tan(incRad), 12f)
        val entry = Offset(entryX, topY)
        drawLine(colors.warning, incStart, entry, 3.0f, cap = StrokeCap.Round)

        // O-ray & E-ray inside slab
        val oRad = (result.ordinaryAngleDeg * PI / 180.0).toFloat()
        val eRad = ((result.extraordinaryAngleDeg + result.walkOffAngleDeg * 0.55) * PI / 180.0).toFloat()
        val exitO = Offset(entryX + slabH * tan(oRad), botY)
        val exitE = Offset(entryX + slabH * tan(eRad), botY)
        drawLine(colors.success, entry, exitO, 2.8f, cap = StrokeCap.Round)
        drawLine(colors.error, entry, exitE, 2.8f, cap = StrokeCap.Round)

        // Parallel exiting rays
        val outLen = size.height - botY - 12f
        drawLine(colors.success, exitO, Offset(exitO.x + outLen * tan(incRad), size.height - 12f), 2.5f)
        drawLine(colors.error, exitE, Offset(exitE.x + outLen * tan(incRad), size.height - 12f), 2.5f)
        drawCircle(colors.warning, 4.5f, entry)
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        LegendDot("o-ray (${fmtOpt(result.ordinaryAngleDeg, 1)}°)", colors.success)
        LegendDot("e-ray (${fmtOpt(result.extraordinaryAngleDeg, 1)}°)", colors.error)
        LegendDot("Split ${fmtOpt(result.exitLateralSplitMm, 2)} mm", colors.info)
      }
    }
  }
}

@Composable
internal fun DoubleRefractionControls(params: DoubleRefractionParams, controller: DoubleRefractionController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      CrystalPreset.entries.forEach { preset ->
        LabPresetChip(
          label = preset.label,
          selected = params.crystal == preset,
          onClick = { controller.setCrystal(preset) },
          accentColor = accent,
          testTag = "o60_crystal_${preset.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Incidence θ₁", "${fmtOpt(params.incidenceAngleDeg, 1)}°", params.incidenceAngleDeg.toFloat(), 0f..75f, { controller.setIncidence(it.toDouble()) }, "o60_incidence_slider")
    OpticsSliderControl("Optic axis ψ", "${fmtOpt(params.opticAxisAngleDeg, 0)}°", params.opticAxisAngleDeg.toFloat(), 0f..90f, { controller.setOpticAxis(it.toDouble()) }, "o60_axis_slider")
    OpticsSliderControl("Slab thickness", "${fmtOpt(params.slabThicknessMm, 0)} mm", params.slabThicknessMm.toFloat(), 2f..40f, { controller.setThickness(it.toDouble()) }, "o60_thickness_slider")
  }
}

// ==================== O61: Optical Activity ====================
@Composable
internal fun OpticalActivityStage(params: OpticalActivityParams, result: OpticalActivityResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val wlColor = wavelengthToRgbColor(params.wavelengthNm)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o61_optical_activity_content",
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
            contentDescription = "Polarimeter showing optical rotation ${fmtOpt(result.rotationAngleDeg, 1)} degrees, transmitted ${fmtOpt(result.transmittedFraction * 100.0, 1)} percent."
          },
      ) {
        drawOpticalGrid(gridColor)
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val r = min(size.width, size.height) * 0.36f

        // Dial ring and vertical 0° reference
        drawCircle(colors.surfaceContainer, radius = r, center = Offset(cx, cy))
        drawCircle(colors.borderSubtle, radius = r, center = Offset(cx, cy), style = Stroke(2.2f))
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
        drawLine(colors.textMuted, Offset(cx, cy - r), Offset(cx, cy + r), 1.6f, pathEffect = dash)
        drawLine(colors.textMuted, Offset(cx - r, cy), Offset(cx + r, cy), 1.2f, pathEffect = dash)

        // Rotated polarization vector α (0° = vertical up, + = clockwise)
        val rotRad = (result.rotationAngleDeg * PI / 180.0).toFloat()
        val rotEnd = Offset(cx + r * 0.90f * sin(rotRad), cy - r * 0.90f * cos(rotRad))
        drawLine(wlColor, Offset(cx - r * 0.90f * sin(rotRad), cy + r * 0.90f * cos(rotRad)), rotEnd, 3.6f, cap = StrokeCap.Round)
        drawCircle(wlColor, 6f, rotEnd)

        // Analyzer axis
        val anRad = (params.analyzerAngleDeg * PI / 180.0).toFloat()
        val anEnd = Offset(cx + r * 0.95f * sin(anRad), cy - r * 0.95f * cos(anRad))
        drawLine(colors.warning, Offset(cx - r * 0.95f * sin(anRad), cy + r * 0.95f * cos(anRad)), anEnd, 2.2f, pathEffect = dash)
        drawCircle(colors.warning, 4.5f, anEnd)

        // Brightness preview dot proportional to Malus transmittance T
        val tAlpha = result.transmittedFraction.toFloat().coerceIn(0.08f, 1f)
        drawCircle(wlColor.copy(alpha = tAlpha), radius = 14f, center = Offset(cx, cy))
        drawCircle(colors.textPrimary.copy(alpha = 0.45f), radius = 14f, center = Offset(cx, cy), style = Stroke(1.5f))
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        LegendDot("Rotated E (α = ${fmtOpt(result.rotationAngleDeg, 1)}°)", wlColor)
        LegendDot("Analyzer (${fmtOpt(params.analyzerAngleDeg, 0)}°)", colors.warning)
      }
    }
  }
}

@Composable
internal fun OpticalActivityControls(params: OpticalActivityParams, controller: OpticalActivityController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      ChiralPreset.entries.forEach { preset ->
        LabPresetChip(
          label = preset.label,
          selected = params.substance == preset,
          onClick = { controller.setSubstance(preset) },
          accentColor = accent,
          testTag = "o61_chiral_${preset.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Path length l", "${fmtOpt(params.pathLengthDm, 1)} dm", params.pathLengthDm.toFloat(), 0.2f..5.0f, { controller.setLength(it.toDouble()) }, "o61_length_slider")
    OpticsSliderControl("Concentration c", "${fmtOpt(params.concentrationGPerMl, 2)} g/mL", params.concentrationGPerMl.toFloat(), 0.0f..0.80f, { controller.setConcentration(it.toDouble()) }, "o61_concentration_slider")
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 400f..700f, { controller.setWavelength(it.toDouble()) }, "o61_wavelength_slider")
    OpticsSliderControl("Analyzer angle", "${fmtOpt(params.analyzerAngleDeg, 1)}°", params.analyzerAngleDeg.toFloat(), -120f..120f, { controller.setAnalyzer(it.toDouble()) }, "o61_analyzer_slider")
  }
}
