package com.example.ui.optics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.physics.optics.LensCombinationParams
import com.example.physics.optics.LensCombinationResult
import com.example.physics.optics.LensMakersParams
import com.example.physics.optics.LensMakersResult
import com.example.physics.optics.LensPowerResult
import com.example.physics.optics.LensShapePreset
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.tan

// --- O24 Lens Maker's Equation ---
@Composable
internal fun LensMakersStage(result: LensMakersResult) {
  val colors = LabTokens.colors
  val glassColor = colors.info
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val rayColor = if (result.isConverging) colors.success else colors.warning
  val gridColor = colors.divider.copy(alpha = 0.35f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o24_lens_makers_content",
    modifier = Modifier.fillMaxWidth(),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(236.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg),
    ) {
      val medAlpha = ((result.mediumIndex - 1.0) / 1.0).coerceIn(0.0, 1.0).toFloat() * 0.22f
      drawRect(opticsAccent.copy(alpha = medAlpha), Offset.Zero, size)
      drawOpticalGrid(gridColor)

      val cx = size.width * 0.44f
      val cy = size.height * 0.50f
      val halfH = size.height * 0.34f
      val baseHalfW = 24f
      val c1 = (result.curvature1InvM * 5.5).toFloat().coerceIn(-22f, 22f)
      val c2 = (result.curvature2InvM * 5.5).toFloat().coerceIn(-22f, 22f)

      val lensPath = Path().apply {
        val steps = 24
        for (i in 0..steps) {
          val u = (i.toFloat() / steps) * 2f - 1f
          val y = cy + u * halfH
          val x = cx - baseHalfW - c1 * (1f - u * u)
          if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        for (i in steps downTo 0) {
          val u = (i.toFloat() / steps) * 2f - 1f
          val y = cy + u * halfH
          val x = cx + baseHalfW - c2 * (1f - u * u)
          lineTo(x, y)
        }
        close()
      }
      drawPath(lensPath, glassColor.copy(alpha = 0.28f))
      drawPath(lensPath, glassColor, style = Stroke(width = 3f))

      drawLine(colors.borderFocused, Offset(12f, cy), Offset(size.width - 12f, cy), 1.5f)
      val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
      val slopePerPx = (result.opticalPowerDiopters.toFloat() * 0.0022f).coerceIn(-0.009f, 0.009f)
      listOf(-0.65f, -0.32f, 0.32f, 0.65f).forEach { frac ->
        val y0 = cy + frac * halfH
        drawLine(rayColor, Offset(14f, y0), Offset(cx, y0), 2.8f)
        val endX = size.width - 14f
        val endY = y0 - (y0 - cy) * slopePerPx * (endX - cx)
        drawLine(rayColor, Offset(cx, y0), Offset(endX, endY), 2.8f)
      }
      result.focalLengthM?.let { f ->
        val fPx = (cx + (f * 130.0).toFloat()).coerceIn(20f, size.width - 20f)
        drawCircle(opticsAccent, 6f, Offset(fPx, cy))
        if (f < 0) drawLine(opticsAccent, Offset(fPx, cy - 16f), Offset(fPx, cy + 16f), 1.8f, pathEffect = dash)
      }
    }
    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      LegendDot("n_lens = ${fmtOpt(result.lensIndex, 2)}", glassColor)
      LegendDot("n_med = ${fmtOpt(result.mediumIndex, 2)}", opticsAccent)
      LegendDot(if (result.isFlippedByImmersion) "Sign flipped!" else if (result.isConverging) "Converging" else "Diverging", rayColor)
    }
  }
}

@Composable
internal fun LensMakersControls(params: LensMakersParams, controller: LensMakersController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      LensShapePreset.entries.forEach { preset ->
        val selected = abs(params.curvature1InvM - preset.curvature1InvM) < 0.05 && abs(params.curvature2InvM - preset.curvature2InvM) < 0.05
        LabPresetChip(preset.label, selected, { controller.applyShape(preset) }, accentColor = accent, testTag = "o24_shape_${preset.name.lowercase()}")
      }
    }
    OpticsSliderControl("Lens index n_lens", fmtOpt(params.lensIndex, 2), params.lensIndex.toFloat(), 1.35f..2.20f, { controller.setLensIndex(it.toDouble()) }, "o24_nlens_slider")
    OpticsSliderControl("Medium index n_med", fmtOpt(params.mediumIndex, 2), params.mediumIndex.toFloat(), 1.00f..1.90f, { controller.setMediumIndex(it.toDouble()) }, "o24_nmed_slider")
    OutlinedButton(onClick = controller::reset, modifier = Modifier.heightIn(min = LabTokens.spacing.minTouchTarget)) { Text(stringResource(R.string.optics_action_reset)) }
  }
}

// --- O25 Power of a Lens ---
@Composable
internal fun LensPowerStage(result: LensPowerResult) {
  val colors = LabTokens.colors
  val lensColor = colors.info
  val rayColor = if (result.isConverging) colors.success else colors.warning
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o25_lens_power_content",
    modifier = Modifier.fillMaxWidth(),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(230.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg),
    ) {
      drawOpticalGrid(colors.divider.copy(alpha = 0.35f))
      val lensX = size.width * 0.42f
      val cy = size.height * 0.50f
      val halfH = size.height * 0.38f

      drawLine(colors.borderFocused, Offset(12f, cy), Offset(size.width - 12f, cy), 1.5f)
      drawLine(lensColor, Offset(lensX, cy - halfH), Offset(lensX, cy + halfH), 5f, cap = StrokeCap.Round)

      val slopeScale = (result.powerDiopters.toFloat() * 0.0014f)
      val offsets = listOf(-0.8f, -0.45f, 0.45f, 0.8f)
      offsets.forEach { frac ->
        val y = cy + frac * halfH
        drawLine(rayColor, Offset(16f, y), Offset(lensX, y), 3f)
        val dx = size.width - 16f - lensX
        val endY = y - (y - cy) * slopeScale * dx
        drawLine(rayColor, Offset(lensX, y), Offset(size.width - 16f, endY), 3f)
      }
      result.focalLengthMeters?.let { f ->
        val fx = (lensX + (1f / slopeScale.coerceAtLeast(0.0001f))).coerceIn(20f, size.width - 20f)
        if (result.isConverging) drawCircle(opticsAccent, 6.5f, Offset(fx, cy))
      }
    }
    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      LegendDot("P = ${fmtOpt(result.powerDiopters, 2)} D", opticsAccent)
      LegendDot("f = ${result.focalLengthMeters?.let { "${fmtOpt(it, 2)} m" } ?: "∞"}", lensColor)
      LegendDot("θ = ${fmtOpt(result.deflectionAngleDeg, 2)}°", rayColor)
    }
  }
}

@Composable
internal fun LensPowerControls(powerD: Double, heightCm: Double, controller: LensPowerController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      LabPresetChip("Myopia −2.5 D", abs(powerD + 2.5) < 0.05, { controller.setPower(-2.5) }, accentColor = accent, testTag = "o25_myopia_chip")
      LabPresetChip("Reading +2.0 D", abs(powerD - 2.0) < 0.05, { controller.setPower(2.0) }, accentColor = accent, testTag = "o25_reading_chip")
      LabPresetChip("Strong +6.0 D", abs(powerD - 6.0) < 0.05, { controller.setPower(6.0) }, accentColor = accent, testTag = "o25_strong_chip")
      LabPresetChip("Plano 0 D", abs(powerD) < 0.05, { controller.setPower(0.0) }, accentColor = accent, testTag = "o25_plano_chip")
    }
    OpticsSliderControl("Optical power P", "${fmtOpt(powerD, 2)} D", powerD.toFloat(), -10f..10f, { controller.setPower(it.toDouble()) }, "o25_power_slider")
    OpticsSliderControl("Marginal ray height h", "${fmtOpt(heightCm, 1)} cm", heightCm.toFloat(), 0.5f..5.0f, { controller.setHeightCm(it.toDouble()) }, "o25_height_slider")
    OutlinedButton(onClick = controller::reset, modifier = Modifier.heightIn(min = LabTokens.spacing.minTouchTarget)) { Text(stringResource(R.string.optics_action_reset)) }
  }
}

// --- O26 Combination of Lenses ---
@Composable
internal fun LensCombinationStage(result: LensCombinationResult) {
  val colors = LabTokens.colors
  val lens1Color = colors.info
  val lens2Color = colors.branches.accentFor(LabBranchId.OPTICS)
  val objColor = colors.success
  val imgColor = colors.warning

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o26_lens_combo_content",
    modifier = Modifier.fillMaxWidth(),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(238.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg),
    ) {
      drawOpticalGrid(colors.divider.copy(alpha = 0.35f))
      val axisY = size.height * 0.52f
      val l1X = size.width * 0.36f
      val scaleX = size.width * 0.24f
      val l2X = (l1X + (result.separationM.toFloat() * scaleX)).coerceAtMost(size.width * 0.72f)
      val halfH = size.height * 0.36f

      drawLine(colors.borderFocused, Offset(10f, axisY), Offset(size.width - 10f, axisY), 1.8f)
      drawLine(lens1Color, Offset(l1X, axisY - halfH), Offset(l1X, axisY + halfH), 4.5f, cap = StrokeCap.Round)
      drawLine(lens2Color, Offset(l2X, axisY - halfH), Offset(l2X, axisY + halfH), 4.5f, cap = StrokeCap.Round)

      // Object arrow.
      val objX = (l1X - 0.8f * scaleX).coerceAtLeast(18f)
      val objTop = Offset(objX, axisY - 46f)
      drawLine(objColor, Offset(objX, axisY), objTop, 4.5f, cap = StrokeCap.Round)

      // Two-stage ray trace through lens 1 then lens 2.
      val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
      val hit1 = Offset(l1X, objTop.y)
      drawLine(imgColor, objTop, hit1, 2.8f)

      val i1X = result.intermediateImageD1M?.let { (l1X + it.toFloat() * scaleX) }
      val i1Y = result.intermediateHeightM?.let { axisY - (it.toFloat() * 140f).coerceIn(-75f, 75f) }
      if (i1X != null && i1Y != null) {
        val clampedI1X = i1X.coerceIn(20f, size.width - 20f)
        drawLine(lens1Color.copy(alpha = 0.75f), hit1, Offset(clampedI1X, i1Y), 2.2f, pathEffect = dash)
        drawCircle(lens1Color, 4.5f, Offset(clampedI1X, i1Y))
      }

      val i2X = result.finalImageFromLens2M?.let { (l2X + it.toFloat() * scaleX).coerceIn(20f, size.width - 16f) }
      val i2Y = result.finalHeightM?.let { axisY - (it.toFloat() * 140f).coerceIn(-80f, 80f) }
      if (i2X != null && i2Y != null) {
        val midY = if (i1X != null && i1Y != null && abs(i1X - l1X) > 2f) {
          hit1.y + (i1Y - hit1.y) * ((l2X - l1X) / (i1X - l1X))
        } else {
          hit1.y
        }.coerceIn(axisY - halfH, axisY + halfH)
        drawLine(imgColor, hit1, Offset(l2X, midY), 2.8f)
        drawLine(imgColor, Offset(l2X, midY), Offset(i2X, i2Y), 2.8f)
        drawLine(imgColor, Offset(i2X, axisY), Offset(i2X, i2Y), 4.5f, cap = StrokeCap.Round, pathEffect = if (result.isFinalReal) null else dash)
      }
    }
    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      LegendDot("L1 (${fmtOpt(result.power1Diopters, 1)} D)", lens1Color)
      LegendDot("L2 (${fmtOpt(result.power2Diopters, 1)} D)", lens2Color)
      LegendDot("P_eq = ${fmtOpt(result.equivalentPowerDiopters, 2)} D", imgColor)
    }
  }
}

@Composable
internal fun LensCombinationControls(params: LensCombinationParams, controller: LensCombinationController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      LabPresetChip("Contact (d=0)", params.separationM < 0.01, { controller.applyPreset(4.0, 2.0, 0.0) }, accentColor = accent, testTag = "o26_contact_chip")
      LabPresetChip("Afocal Telescope", abs(params.separationM - 0.75) < 0.02 && abs(params.power1Diopters - 2.0) < 0.1, { controller.applyPreset(2.0, 4.0, 0.75) }, accentColor = accent, testTag = "o26_afocal_chip")
      LabPresetChip("Achromat (+5/−2)", abs(params.power1Diopters - 5.0) < 0.1 && abs(params.power2Diopters + 2.0) < 0.1, { controller.applyPreset(5.0, -2.0, 0.0) }, accentColor = accent, testTag = "o26_achromat_chip")
    }
    OpticsSliderControl("Lens 1 power P₁", "${fmtOpt(params.power1Diopters, 1)} D", params.power1Diopters.toFloat(), -6f..6f, { controller.setPower1(it.toDouble()) }, "o26_p1_slider")
    OpticsSliderControl("Lens 2 power P₂", "${fmtOpt(params.power2Diopters, 1)} D", params.power2Diopters.toFloat(), -6f..6f, { controller.setPower2(it.toDouble()) }, "o26_p2_slider")
    OpticsSliderControl("Separation d", "${fmtOpt(params.separationM, 2)} m", params.separationM.toFloat(), 0f..1.2f, { controller.setSeparation(it.toDouble()) }, "o26_sep_slider")
    OutlinedButton(onClick = controller::reset, modifier = Modifier.heightIn(min = LabTokens.spacing.minTouchTarget)) { Text(stringResource(R.string.optics_action_reset)) }
  }
}
