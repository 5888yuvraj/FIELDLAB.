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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.physics.optics.AstronomicalTelescopeParams
import com.example.physics.optics.AstronomicalTelescopeResult
import com.example.physics.optics.ChromaticAberrationParams
import com.example.physics.optics.ChromaticAberrationResult
import com.example.physics.optics.CompoundMicroscopeParams
import com.example.physics.optics.CompoundMicroscopeResult
import com.example.physics.optics.LensOrientation
import com.example.physics.optics.PrismGlassPreset
import com.example.physics.optics.ReflectingTelescopeParams
import com.example.physics.optics.ReflectingTelescopeResult
import com.example.physics.optics.ReflectorDesign
import com.example.physics.optics.SphericalAberrationParams
import com.example.physics.optics.SphericalAberrationResult
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.abs

// ==================== O28: Chromatic Aberration ====================
@Composable
internal fun ChromaticAberrationStage(
  result: ChromaticAberrationResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.45f)
  val redColor = Color(0xFFEF4444)
  val yellowColor = Color(0xFFF59E0B)
  val blueColor = Color(0xFF3B82F6)
  val lensColor = colors.info
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o28_chromatic_content",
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
            contentDescription = "Chromatic aberration ray diagram showing axial focal spread of ${fmtOpt(result.longitudinalSpreadMm, 2)} mm."
          },
      ) {
        drawOpticalGrid(gridColor)
        val axisY = size.height * 0.5f
        val lensX = size.width * 0.24f
        val halfLensH = size.height * 0.36f
        val maxF = maxOf(result.focalRedM, result.focalBlueFM, result.focalYellowDM) * 1.12
        val minSpan = size.width * 0.64f
        val scaleX = minSpan / maxF.toFloat()

        // Optical axis.
        drawLine(colors.borderFocused, Offset(12f, axisY), Offset(size.width - 12f, axisY), strokeWidth = 1.6f)
        // Singlet or cemented doublet glyph.
        drawLine(lensColor, Offset(lensX, axisY - halfLensH), Offset(lensX, axisY + halfLensH), strokeWidth = if (result.isAchromaticDoublet) 8f else 5f, cap = StrokeCap.Round)
        if (result.isAchromaticDoublet) {
          drawLine(colors.warning, Offset(lensX + 8f, axisY - halfLensH * 0.96f), Offset(lensX + 8f, axisY + halfLensH * 0.96f), strokeWidth = 4f, cap = StrokeCap.Round)
        }

        // White incoming marginal rays.
        val yOffsets = listOf(-halfLensH * 0.78f, halfLensH * 0.78f)
        yOffsets.forEach { dy ->
          drawLine(colors.textPrimary.copy(alpha = 0.75f), Offset(18f, axisY + dy), Offset(lensX, axisY + dy), strokeWidth = 2.6f)
        }

        // Exaggerate visual separation slightly when singlet spread is small for clarity.
        val baseX = lensX + (result.focalYellowDM * scaleX).toFloat()
        val gain = if (result.isAchromaticDoublet) 1.0f else 2.2f
        val rays = listOf(
          redColor to (result.focalRedM - result.focalYellowDM),
          yellowColor to 0.0,
          blueColor to (result.focalBlueFM - result.focalYellowDM),
        )
        rays.forEach { (rayColor, deltaF) ->
          val fx = (baseX + (deltaF * scaleX).toFloat() * gain).coerceIn(lensX + 36f, size.width - 20f)
          yOffsets.forEach { dy ->
            val exitSlope = (axisY - (axisY + dy)) / (fx - lensX)
            val endX = (fx + 46f).coerceAtMost(size.width - 14f)
            drawLine(rayColor, Offset(lensX, axisY + dy), Offset(endX, (axisY + dy) + exitSlope * (endX - lensX)), strokeWidth = 2.5f)
          }
          drawCircle(rayColor, radius = 4.5f, center = Offset(fx, axisY))
        }
      }

      // Secondary f(λ) dispersion curve.
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(92.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics { contentDescription = "Focal length versus wavelength curve from 400 to 700 nm." },
      ) {
        val padL = 18f
        val padR = 14f
        val padT = 12f
        val padB = 14f
        val plotW = size.width - padL - padR
        val plotH = size.height - padT - padB
        val minF = result.focusCurve.minOf { it.focalLengthM }
        val maxF = result.focusCurve.maxOf { it.focalLengthM }
        val span = (maxF - minF).coerceAtLeast(0.002)

        val path = Path().apply {
          result.focusCurve.forEachIndexed { idx, sample ->
            val x = padL + ((sample.wavelengthNm - 400.0) / 300.0).toFloat() * plotW
            val y = padT + (1f - ((sample.focalLengthM - minF) / span).toFloat()) * plotH
            if (idx == 0) moveTo(x, y) else lineTo(x, y)
          }
        }
        drawLine(gridColor, Offset(padL, padT + plotH), Offset(padL + plotW, padT + plotH), 1.2f)
        drawPath(path, color = opticsAccent, style = Stroke(width = 3f, cap = StrokeCap.Round))
      }

      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("C · 656 nm", redColor)
        LegendDot("d · 588 nm", yellowColor)
        LegendDot("F · 486 nm", blueColor)
        LegendDot(if (result.isAchromaticDoublet) "Doublet" else "Singlet", lensColor)
      }
    }
  }
}

@Composable
internal fun ChromaticAberrationControls(
  params: ChromaticAberrationParams,
  controller: ChromaticAberrationController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      PrismGlassPreset.entries.forEach { preset ->
        LabPresetChip(
          label = preset.label,
          selected = params.glass == preset,
          onClick = { controller.setGlass(preset) },
          accentColor = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS),
          testTag = "o28_glass_${preset.name.lowercase()}",
        )
      }
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("Achromatic doublet (BK7 + SF10)", style = LabTokens.typography.label, color = LabTokens.colors.textSecondary)
      Switch(
        checked = params.isAchromaticDoublet,
        onCheckedChange = controller::setDoublet,
        modifier = Modifier.testTag("o28_doublet_switch"),
      )
    }
    OpticsSliderControl("Focal length f_d", "${fmtOpt(params.focalLengthDM * 100.0, 0)} cm", params.focalLengthDM.toFloat(), 0.15f..1.20f, { controller.setFocalLength(it.toDouble()) }, "o28_focal_slider")
    OpticsSliderControl("Aperture Ø", "${fmtOpt(params.apertureDiameterMm, 0)} mm", params.apertureDiameterMm.toFloat(), 15f..100f, { controller.setAperture(it.toDouble()) }, "o28_aperture_slider")
    OutlinedButton(onClick = controller::reset, modifier = Modifier.heightIn(min = LabTokens.spacing.minTouchTarget)) {
      Text(stringResource(R.string.optics_action_reset), style = LabTokens.typography.label)
    }
  }
}

// ==================== O29: Spherical Aberration ====================
@Composable
internal fun SphericalAberrationStage(
  result: SphericalAberrationResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val gridColor = colors.divider.copy(alpha = 0.45f)
  val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o29_spherical_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(250.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Spherical aberration ray caustic with longitudinal error ${fmtOpt(result.longitudinalSaMm, 2)} mm."
          },
      ) {
        drawOpticalGrid(gridColor)
        val axisY = size.height * 0.5f
        val lensX = size.width * 0.22f
        val maxHalfH = size.height * 0.39f
        val fSpan = size.width * 0.65f
        val scaleX = fSpan / result.paraxialFocalM.toFloat()

        drawLine(colors.borderFocused, Offset(12f, axisY), Offset(size.width - 12f, axisY), 1.6f)
        drawLine(colors.info, Offset(lensX, axisY - maxHalfH - 8f), Offset(lensX, axisY + maxHalfH + 8f), strokeWidth = 5f, cap = StrokeCap.Round)

        val paraxX = lensX + (result.paraxialFocalM * scaleX).toFloat()
        val colcX = (paraxX - (result.leastConfusionPositionMm * 1e-3 * scaleX).toFloat()).coerceIn(lensX + 30f, size.width - 20f)

        // Circle of least confusion vertical marker.
        drawLine(colors.success, Offset(colcX, axisY - maxHalfH * 0.42f), Offset(colcX, axisY + maxHalfH * 0.42f), strokeWidth = 2.4f, pathEffect = dash)
        drawCircle(opticsAccent, radius = 4.5f, center = Offset(paraxX, axisY))

        result.rays.forEachIndexed { idx, ray ->
          val dy = ray.normalizedHeight.toFloat() * maxHalfH
          val fx = (lensX + (ray.focalLengthM * scaleX).toFloat()).coerceIn(lensX + 24f, size.width - 18f)
          val c = if (idx == result.rays.lastIndex) colors.error else colors.warning.copy(alpha = 0.72f + idx * 0.06f)
          for (sign in listOf(-1f, 1f)) {
            val yStart = axisY + sign * dy
            drawLine(c, Offset(18f, yStart), Offset(lensX, yStart), strokeWidth = 2.0f)
            val slope = (axisY - yStart) / (fx - lensX)
            val endX = (fx + 40f).coerceAtMost(size.width - 12f)
            drawLine(c, Offset(lensX, yStart), Offset(endX, yStart + slope * (endX - lensX)), strokeWidth = 2.1f)
          }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Paraxial F", opticsAccent)
        LegendDot("CoLC", colors.success)
        LegendDot("Marginal ray", colors.error)
      }
    }
  }
}

@Composable
internal fun SphericalAberrationControls(
  params: SphericalAberrationParams,
  controller: SphericalAberrationController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      LensOrientation.entries.forEach { orient ->
        LabPresetChip(
          label = orient.label,
          selected = params.orientation == orient,
          onClick = { controller.setOrientation(orient) },
          accentColor = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS),
          testTag = "o29_orient_${orient.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Aperture radius", "${fmtOpt(params.apertureRadiusMm, 0)} mm", params.apertureRadiusMm.toFloat(), 10f..55f, { controller.setApertureRadius(it.toDouble()) }, "o29_aperture_slider")
    OpticsSliderControl("Focal length f", "${fmtOpt(params.focalLengthM * 100.0, 0)} cm", params.focalLengthM.toFloat(), 0.12f..0.75f, { controller.setFocalLength(it.toDouble()) }, "o29_focal_slider")
    OpticsSliderControl("Glass index n", fmtOpt(params.refractiveIndex, 2), params.refractiveIndex.toFloat(), 1.40f..1.85f, { controller.setRefractiveIndex(it.toDouble()) }, "o29_index_slider")
  }
}

// ==================== O30: Compound Microscope ====================
@Composable
internal fun CompoundMicroscopeStage(
  result: CompoundMicroscopeResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val gridColor = colors.divider.copy(alpha = 0.45f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o30_microscope_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(250.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Compound microscope two-stage diagram with total magnification ${fmtOpt(result.totalMagnification, 1)}x."
          },
      ) {
        drawOpticalGrid(gridColor)
        val axisY = size.height * 0.50f
        val objX = size.width * 0.11f
        val lObjX = size.width * 0.25f
        val img1X = size.width * 0.63f
        val lEyeX = size.width * 0.78f
        val eyeX = size.width * 0.92f

        drawLine(colors.borderFocused, Offset(12f, axisY), Offset(size.width - 12f, axisY), 1.6f)
        // Objective & eyepiece lenses.
        drawLine(colors.info, Offset(lObjX, axisY - 58f), Offset(lObjX, axisY + 58f), 5f, cap = StrokeCap.Round)
        drawLine(opticsAccent, Offset(lEyeX, axisY - 76f), Offset(lEyeX, axisY + 76f), 5f, cap = StrokeCap.Round)

        // Small specimen arrow.
        val objTipY = axisY - 22f
        drawLine(colors.success, Offset(objX, axisY), Offset(objX, objTipY), 4.5f, cap = StrokeCap.Round)
        // Real inverted intermediate image.
        val img1H = (abs(result.objectiveMagnification) * 2.2).coerceIn(28.0, 68.0).toFloat()
        val img1TipY = axisY + img1H
        drawLine(colors.warning, Offset(img1X, axisY), Offset(img1X, img1TipY), 4f, cap = StrokeCap.Round)

        // Principal rays through objective to intermediate image.
        drawLine(colors.warning, Offset(objX, objTipY), Offset(lObjX, objTipY), 2.2f)
        drawLine(colors.warning, Offset(lObjX, objTipY), Offset(img1X, img1TipY), 2.2f)
        drawLine(opticsAccent.copy(alpha = 0.85f), Offset(objX, objTipY), Offset(img1X, img1TipY), 2.0f)

        // Rays through eyepiece toward observer eye.
        val slopeEye = (axisY - img1TipY) / (lEyeX - img1X)
        val outY = (img1TipY + slopeEye * (eyeX - img1X)).coerceIn(20f, size.height - 20f)
        drawLine(colors.warning, Offset(img1X, img1TipY), Offset(lEyeX, img1TipY), 2.2f)
        drawLine(colors.warning, Offset(lEyeX, img1TipY), Offset(eyeX, outY), 2.2f)
        drawLine(opticsAccent.copy(alpha = 0.85f), Offset(img1X, img1TipY), Offset(eyeX, axisY + (axisY - img1TipY) * 0.4f), 2.0f)
        // Eye symbol.
        drawCircle(colors.textSecondary, radius = 10f, center = Offset(eyeX + 8f, axisY), style = Stroke(2.2f))
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Specimen", colors.success)
        LegendDot("Intermediate image", colors.warning)
        LegendDot("Eyepiece", opticsAccent)
      }
    }
  }
}

@Composable
internal fun CompoundMicroscopeControls(
  params: CompoundMicroscopeParams,
  controller: CompoundMicroscopeController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Objective fₒ", "${fmtOpt(params.objectiveFocalMm, 1)} mm", params.objectiveFocalMm.toFloat(), 2.5f..25f, { controller.setObjectiveFocal(it.toDouble()) }, "o30_fo_slider")
    OpticsSliderControl("Eyepiece fₑ", "${fmtOpt(params.eyepieceFocalMm, 0)} mm", params.eyepieceFocalMm.toFloat(), 10f..50f, { controller.setEyepieceFocal(it.toDouble()) }, "o30_fe_slider")
    OpticsSliderControl("Tube length L", "${fmtOpt(params.tubeLengthMm, 0)} mm", params.tubeLengthMm.toFloat(), 120f..210f, { controller.setTubeLength(it.toDouble()) }, "o30_tube_slider")
    OpticsSliderControl("Numerical aperture NA", fmtOpt(params.numericalAperture, 2), params.numericalAperture.toFloat(), 0.15f..1.35f, { controller.setNumericalAperture(it.toDouble()) }, "o30_na_slider")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
      Text("Near-point accommodated (25 cm)", style = LabTokens.typography.label, color = LabTokens.colors.textSecondary)
      Switch(checked = params.nearPointAccommodated, onCheckedChange = controller::setAccommodated, modifier = Modifier.testTag("o30_accom_switch"))
    }
  }
}

// ==================== O31: Astronomical Telescope ====================
@Composable
internal fun AstronomicalTelescopeStage(
  result: AstronomicalTelescopeResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val gridColor = colors.divider.copy(alpha = 0.45f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o31_telescope_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(250.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Keplerian astronomical telescope with angular magnification ${fmtOpt(result.angularMagnification, 1)}x."
          },
      ) {
        drawOpticalGrid(gridColor)
        val axisY = size.height * 0.50f
        val lObjX = size.width * 0.22f
        val focalX = size.width * 0.64f
        val lEyeX = size.width * 0.80f

        drawLine(colors.borderFocused, Offset(12f, axisY), Offset(size.width - 12f, axisY), 1.6f)
        drawLine(colors.info, Offset(lObjX, axisY - 82f), Offset(lObjX, axisY + 82f), 5.5f, cap = StrokeCap.Round)
        drawLine(opticsAccent, Offset(lEyeX, axisY - 46f), Offset(lEyeX, axisY + 46f), 4.5f, cap = StrokeCap.Round)
        drawCircle(colors.success, radius = 4.5f, center = Offset(focalX, axisY))

        // Parallel incoming rays converging to shared focal plane then re-collimating steeper.
        val beamHalf = 54f
        for (sign in listOf(-1f, 1f)) {
          val yIn = axisY + sign * beamHalf
          drawLine(colors.warning, Offset(16f, yIn), Offset(lObjX, yIn), 2.4f)
          drawLine(colors.warning, Offset(lObjX, yIn), Offset(focalX, axisY), 2.4f)
          val ratio = (lEyeX - focalX) / (focalX - lObjX)
          val yEye = axisY - sign * beamHalf * ratio
          drawLine(colors.warning, Offset(focalX, axisY), Offset(lEyeX, yEye), 2.4f)
          drawLine(colors.warning, Offset(lEyeX, yEye), Offset(size.width - 16f, yEye), 2.4f)
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Objective", colors.info)
        LegendDot("Shared focus F", colors.success)
        LegendDot("Eyepiece", opticsAccent)
      }
    }
  }
}

@Composable
internal fun AstronomicalTelescopeControls(
  params: AstronomicalTelescopeParams,
  controller: AstronomicalTelescopeController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Objective fₒ", "${fmtOpt(params.objectiveFocalMm, 0)} mm", params.objectiveFocalMm.toFloat(), 400f..2200f, { controller.setObjectiveFocal(it.toDouble()) }, "o31_fo_slider")
    OpticsSliderControl("Eyepiece fₑ", "${fmtOpt(params.eyepieceFocalMm, 0)} mm", params.eyepieceFocalMm.toFloat(), 6f..50f, { controller.setEyepieceFocal(it.toDouble()) }, "o31_fe_slider")
    OpticsSliderControl("Aperture Ø", "${fmtOpt(params.objectiveDiameterMm, 0)} mm", params.objectiveDiameterMm.toFloat(), 50f..300f, { controller.setObjectiveDiameter(it.toDouble()) }, "o31_diam_slider")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
      Text("Near-point accommodated", style = LabTokens.typography.label, color = LabTokens.colors.textSecondary)
      Switch(checked = params.nearPointAccommodated, onCheckedChange = controller::setAccommodated, modifier = Modifier.testTag("o31_accom_switch"))
    }
  }
}

// ==================== O33: Reflecting Telescope ====================
@Composable
internal fun ReflectingTelescopeStage(
  result: ReflectingTelescopeResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val gridColor = colors.divider.copy(alpha = 0.45f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o33_reflector_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(250.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "${result.design.label} reflecting telescope with zero chromatic aberration."
          },
      ) {
        drawOpticalGrid(gridColor)
        val axisY = size.height * 0.54f
        val priX = size.width * 0.78f
        val secX = size.width * 0.30f
        val halfH = size.height * 0.34f

        // Parabolic primary mirror.
        val mirrorPath = Path().apply {
          for (i in 0..24) {
            val u = i / 24f * 2f - 1f
            val y = axisY + u * halfH
            val x = priX - (1f - u * u) * 24f
            if (i == 0) moveTo(x, y) else lineTo(x, y)
          }
        }
        drawPath(mirrorPath, colors.info, style = Stroke(width = 6f, cap = StrokeCap.Round))

        if (result.design == ReflectorDesign.NEWTONIAN) {
          // 45° diagonal secondary mirror reflecting upward to side eyepiece.
          drawLine(opticsAccent, Offset(secX - 18f, axisY + 18f), Offset(secX + 18f, axisY - 18f), 5f, cap = StrokeCap.Round)
          for (sign in listOf(-1f, 1f)) {
            val yIn = axisY + sign * halfH * 0.72f
            drawLine(colors.warning, Offset(18f, yIn), Offset(priX - 12f, yIn), 2.3f)
            drawLine(colors.warning, Offset(priX - 12f, yIn), Offset(secX, axisY), 2.3f)
            drawLine(colors.warning, Offset(secX, axisY), Offset(secX + sign * 8f, 20f), 2.3f)
          }
        } else {
          // Convex secondary bouncing back through primary central hole.
          drawLine(opticsAccent, Offset(secX, axisY - 24f), Offset(secX, axisY + 24f), 6f, cap = StrokeCap.Round)
          for (sign in listOf(-1f, 1f)) {
            val yIn = axisY + sign * halfH * 0.72f
            drawLine(colors.warning, Offset(18f, yIn), Offset(priX - 12f, yIn), 2.3f)
            drawLine(colors.warning, Offset(priX - 12f, yIn), Offset(secX, axisY + sign * 18f), 2.3f)
            drawLine(colors.warning, Offset(secX, axisY + sign * 18f), Offset(size.width - 14f, axisY), 2.3f)
          }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Primary mirror", colors.info)
        LegendDot("Secondary mirror", opticsAccent)
        LegendDot("Achromatic rays", colors.warning)
      }
    }
  }
}

@Composable
internal fun ReflectingTelescopeControls(
  params: ReflectingTelescopeParams,
  controller: ReflectingTelescopeController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      ReflectorDesign.entries.forEach { design ->
        LabPresetChip(
          label = design.label,
          selected = params.design == design,
          onClick = { controller.setDesign(design) },
          accentColor = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS),
          testTag = "o33_design_${design.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Primary Ø", "${fmtOpt(params.primaryDiameterMm, 0)} mm", params.primaryDiameterMm.toFloat(), 100f..500f, { controller.setPrimaryDiameter(it.toDouble()) }, "o33_diam_slider")
    OpticsSliderControl("Obstruction ε", fmtOpt(params.obstructionRatio, 2), params.obstructionRatio.toFloat(), 0.12f..0.42f, { controller.setObstructionRatio(it.toDouble()) }, "o33_obs_slider")
    if (params.design == ReflectorDesign.CASSEGRAIN) {
      OpticsSliderControl("Secondary boost", "${fmtOpt(params.secondaryMultiplier, 1)}×", params.secondaryMultiplier.toFloat(), 2.0f..5.0f, { controller.setSecondaryMultiplier(it.toDouble()) }, "o33_mult_slider")
    }
  }
}
