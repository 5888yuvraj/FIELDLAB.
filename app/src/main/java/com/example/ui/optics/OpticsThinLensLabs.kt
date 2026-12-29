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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.physics.optics.ThinLensEngine
import com.example.physics.optics.ThinLensParams
import com.example.physics.optics.ThinLensResult
import com.example.physics.optics.ThinLensType
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.abs

@Composable
internal fun ThinLensStage(
  result: ThinLensResult,
  testTag: String,
  showHyperbolaPlot: Boolean = false,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val lensColor = colors.info
  val objColor = colors.success
  val imgColor = if (result.isReal) colors.warning else opticsAccent
  val ray1Color = colors.warning
  val ray2Color = opticsAccent
  val gridColor = colors.divider.copy(alpha = 0.35f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = testTag,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(if (showHyperbolaPlot) 190.dp else 252.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg),
    ) {
      drawOpticalGrid(gridColor)
      val lensX = size.width * 0.50f
      val axisY = size.height * 0.52f
      val maxSpan = maxOf(result.objectDistanceM, abs(result.signedFocalLengthM) * 2.4, 2.2)
      val scaleX = (size.width * 0.44f) / maxSpan.toFloat()
      val maxH = maxOf(result.objectHeightM, result.imageHeightM?.let { abs(it) }?.coerceAtMost(1.2) ?: 0.5, 0.5)
      val scaleY = (size.height * 0.36f) / maxH.toFloat()

      fun toX(x: Double): Float = lensX + (x * scaleX).toFloat()
      fun toY(y: Double): Float = axisY - (y * scaleY).toFloat()

      // Principal axis.
      drawLine(colors.borderFocused, Offset(10f, axisY), Offset(size.width - 10f, axisY), strokeWidth = 2f)

      // Lens glyph (convex <-> or concave >-<).
      val halfH = size.height * 0.39f
      drawLine(lensColor, Offset(lensX, axisY - halfH), Offset(lensX, axisY + halfH), strokeWidth = 4.5f, cap = StrokeCap.Round)
      val arrow = if (result.lensType == ThinLensType.CONVERGING_CONVEX) 10f else -10f
      drawLine(lensColor, Offset(lensX - 9f, axisY - halfH + arrow), Offset(lensX, axisY - halfH), 3.5f)
      drawLine(lensColor, Offset(lensX + 9f, axisY - halfH + arrow), Offset(lensX, axisY - halfH), 3.5f)
      drawLine(lensColor, Offset(lensX - 9f, axisY + halfH - arrow), Offset(lensX, axisY + halfH), 3.5f)
      drawLine(lensColor, Offset(lensX + 9f, axisY + halfH - arrow), Offset(lensX, axisY + halfH), 3.5f)

      // F and 2F markers.
      val fAbs = abs(result.signedFocalLengthM)
      listOf(-fAbs, fAbs).forEach { fx -> drawCircle(opticsAccent, 5f, Offset(toX(fx), axisY)) }
      listOf(-2.0 * fAbs, 2.0 * fAbs).forEach { fx -> drawCircle(colors.textMuted, 3.5f, Offset(toX(fx), axisY)) }

      val objX = toX(-result.objectDistanceM)
      val objTip = Offset(objX, toY(result.objectHeightM))
      drawLensArrow(Offset(objX, axisY), objTip, objColor, dashed = false)

      val dash = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
      val hitParallel = Offset(lensX, objTip.y)
      drawLine(ray1Color, objTip, hitParallel, strokeWidth = 2.8f)

      if (result.isAtInfinity) {
        val slope = (axisY - objTip.y) / (toX(result.signedFocalLengthM) - lensX)
        drawLine(ray1Color, hitParallel, Offset(size.width - 10f, hitParallel.y + slope * (size.width - 10f - lensX)), 2.8f)
        val cSlope = (axisY - objTip.y) / (lensX - objX)
        drawLine(ray2Color, objTip, Offset(size.width - 10f, objTip.y + cSlope * (size.width - 10f - objX)), 2.5f)
      } else {
        val dI = result.imageDistanceSignedM!!
        val hI = result.imageHeightM!!
        val imgX = toX(dI).coerceIn(16f, size.width - 16f)
        val imgTip = Offset(imgX, toY(hI).coerceIn(16f, size.height - 16f))

        if (result.isReal) {
          drawLine(ray1Color, hitParallel, imgTip, 2.8f)
          drawLine(ray2Color, objTip, imgTip, 2.5f)
        } else {
          // Virtual image: solid refracted rays diverge on right; dashed virtual back-extensions meet at imgTip.
          drawLine(ray1Color.copy(alpha = 0.65f), hitParallel, imgTip, 2.2f, pathEffect = dash)
          val dx = hitParallel.x - imgTip.x
          val dy = hitParallel.y - imgTip.y
          drawLine(ray1Color, hitParallel, Offset(hitParallel.x + dx * 1.6f, hitParallel.y + dy * 1.6f), 2.8f)
          drawLine(ray2Color.copy(alpha = 0.65f), Offset(lensX, axisY), imgTip, 2.2f, pathEffect = dash)
          val cdx = lensX - objTip.x
          val cdy = axisY - objTip.y
          drawLine(ray2Color, objTip, Offset(lensX + cdx * 1.2f, axisY + cdy * 1.2f), 2.5f)
        }

        drawLensArrow(Offset(imgX, axisY), imgTip, imgColor, dashed = !result.isReal)
      }
    }

    if (showHyperbolaPlot) {
      Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
      val curve = ThinLensEngine.sampleHyperbola(result.signedFocalLengthM)
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(112.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg),
      ) {
        val pad = 18f
        val w = size.width - 2f * pad
        val h = size.height - 2f * pad
        val xZero = pad
        val yZero = pad + h * 0.5f
        drawLine(colors.borderFocused, Offset(xZero, yZero), Offset(pad + w, yZero), 1.5f)
        drawLine(colors.borderFocused, Offset(xZero, pad), Offset(xZero, pad + h), 1.5f)
        // Focal asymptote when converging.
        if (result.signedFocalLengthM > 0.0) {
          val xF = pad + ((result.signedFocalLengthM - ThinLensEngine.MIN_OBJECT_M) / (ThinLensEngine.MAX_OBJECT_M - ThinLensEngine.MIN_OBJECT_M)).toFloat() * w
          drawLine(ray1Color.copy(alpha = 0.6f), Offset(xF, pad), Offset(xF, pad + h), 1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f))
        }
        var prev: Offset? = null
        curve.forEach { (dO, dI) ->
          val x = pad + ((dO - ThinLensEngine.MIN_OBJECT_M) / (ThinLensEngine.MAX_OBJECT_M - ThinLensEngine.MIN_OBJECT_M)).toFloat() * w
          val y = yZero - (dI.toFloat() / 4.5f) * (h * 0.48f)
          val pt = Offset(x, y)
          prev?.let { p ->
            if (abs(p.y - y) < h * 0.45f) {
              drawLine(opticsAccent, p, pt, strokeWidth = 2.6f)
            }
          }
          prev = pt
        }
        result.imageDistanceSignedM?.let { dI ->
          val ox = pad + ((result.objectDistanceM - ThinLensEngine.MIN_OBJECT_M) / (ThinLensEngine.MAX_OBJECT_M - ThinLensEngine.MIN_OBJECT_M)).toFloat() * w
          val oy = (yZero - (dI.toFloat() / 4.5f) * (h * 0.48f)).coerceIn(pad, pad + h)
          drawCircle(ray1Color, 6f, Offset(ox, oy))
        }
      }
    }

    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      LegendDot("Object", objColor)
      LegendDot(if (result.isAtInfinity) "Image: ∞" else if (result.isReal) "Real image" else "Virtual image", imgColor)
      LegendDot("f = ${fmtOpt(result.signedFocalLengthM, 2)} m", lensColor)
    }
  }
}

@Composable
internal fun ConvexLensControls(params: ThinLensParams, controller: ThinLensController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  val f = params.focalLengthMagnitudeM
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      LabPresetChip("> 2F", params.objectDistanceM > 2.2 * f, { controller.setObjectDistance(2.8 * f) }, accentColor = accent, testTag = "o21_zone_beyond_2f")
      LabPresetChip("At 2F", abs(params.objectDistanceM - 2.0 * f) < 0.05, { controller.setObjectDistance(2.0 * f) }, accentColor = accent, testTag = "o21_zone_at_2f")
      LabPresetChip("F–2F", params.objectDistanceM > 1.1 * f && params.objectDistanceM < 1.9 * f, { controller.setObjectDistance(1.4 * f) }, accentColor = accent, testTag = "o21_zone_between")
      LabPresetChip("At F", abs(params.objectDistanceM - f) < 0.02, { controller.setObjectDistance(f) }, accentColor = accent, testTag = "o21_zone_at_f")
      LabPresetChip("< F", params.objectDistanceM < 0.9 * f, { controller.setObjectDistance(0.55 * f) }, accentColor = accent, testTag = "o21_zone_inside_f")
    }
    OpticsSliderControl("Focal length f", "${fmtOpt(params.focalLengthMagnitudeM, 2)} m", params.focalLengthMagnitudeM.toFloat(), ThinLensEngine.MIN_FOCAL_M.toFloat()..ThinLensEngine.MAX_FOCAL_M.toFloat(), { controller.setFocalMagnitude(it.toDouble()) }, "o21_focal_slider")
    OpticsSliderControl("Object distance dₒ", "${fmtOpt(params.objectDistanceM, 2)} m", params.objectDistanceM.toFloat(), ThinLensEngine.MIN_OBJECT_M.toFloat()..ThinLensEngine.MAX_OBJECT_M.toFloat(), { controller.setObjectDistance(it.toDouble()) }, "o21_object_slider")
    OutlinedButton(onClick = controller::reset, modifier = Modifier.heightIn(min = LabTokens.spacing.minTouchTarget)) { Text(stringResource(R.string.optics_action_reset)) }
  }
}

@Composable
internal fun ConcaveLensControls(params: ThinLensParams, controller: ThinLensController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Focal length |f|", "${fmtOpt(params.focalLengthMagnitudeM, 2)} m", params.focalLengthMagnitudeM.toFloat(), ThinLensEngine.MIN_FOCAL_M.toFloat()..ThinLensEngine.MAX_FOCAL_M.toFloat(), { controller.setFocalMagnitude(it.toDouble()) }, "o22_focal_slider")
    OpticsSliderControl("Object distance dₒ", "${fmtOpt(params.objectDistanceM, 2)} m", params.objectDistanceM.toFloat(), ThinLensEngine.MIN_OBJECT_M.toFloat()..ThinLensEngine.MAX_OBJECT_M.toFloat(), { controller.setObjectDistance(it.toDouble()) }, "o22_object_slider")
    OutlinedButton(onClick = controller::reset, modifier = Modifier.heightIn(min = LabTokens.spacing.minTouchTarget)) { Text(stringResource(R.string.optics_action_reset)) }
  }
}

@Composable
internal fun LensFormulaControls(params: ThinLensParams, controller: ThinLensController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      LabPresetChip("Converging (f > 0)", params.lensType == ThinLensType.CONVERGING_CONVEX, { controller.setLensType(ThinLensType.CONVERGING_CONVEX) }, accentColor = accent, testTag = "o23_convex_chip")
      LabPresetChip("Diverging (f < 0)", params.lensType == ThinLensType.DIVERGING_CONCAVE, { controller.setLensType(ThinLensType.DIVERGING_CONCAVE) }, accentColor = accent, testTag = "o23_concave_chip")
    }
    OpticsSliderControl("Focal |f|", "${fmtOpt(params.focalLengthMagnitudeM, 2)} m", params.focalLengthMagnitudeM.toFloat(), ThinLensEngine.MIN_FOCAL_M.toFloat()..ThinLensEngine.MAX_FOCAL_M.toFloat(), { controller.setFocalMagnitude(it.toDouble()) }, "o23_focal_slider")
    OpticsSliderControl("Object distance dₒ", "${fmtOpt(params.objectDistanceM, 2)} m", params.objectDistanceM.toFloat(), ThinLensEngine.MIN_OBJECT_M.toFloat()..ThinLensEngine.MAX_OBJECT_M.toFloat(), { controller.setObjectDistance(it.toDouble()) }, "o23_object_slider")
    OutlinedButton(onClick = controller::reset, modifier = Modifier.heightIn(min = LabTokens.spacing.minTouchTarget)) { Text(stringResource(R.string.optics_action_reset)) }
  }
}

private fun DrawScope.drawLensArrow(
  start: Offset,
  end: Offset,
  color: androidx.compose.ui.graphics.Color,
  dashed: Boolean,
) {
  val effect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f) else null
  drawLine(color, start, end, strokeWidth = 4.5f, cap = StrokeCap.Round, pathEffect = effect)
  val dx = end.x - start.x
  val dy = end.y - start.y
  val len = kotlin.math.sqrt(dx * dx + dy * dy)
  if (len > 8f) {
    val ux = dx / len
    val uy = dy / len
    val head = 11f
    drawLine(color, end, Offset(end.x - ux * head - uy * head * 0.55f, end.y - uy * head + ux * head * 0.55f), 4f)
    drawLine(color, end, Offset(end.x - ux * head + uy * head * 0.55f, end.y - uy * head - ux * head * 0.55f), 4f)
  }
}
