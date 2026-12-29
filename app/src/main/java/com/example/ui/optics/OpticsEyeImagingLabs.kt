package com.example.ui.optics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.physics.optics.CameraOpticsParams
import com.example.physics.optics.CameraOpticsResult
import com.example.physics.optics.HumanEyeParams
import com.example.physics.optics.HumanEyeResult
import com.example.physics.optics.ProjectorParams
import com.example.physics.optics.ProjectorResult
import com.example.physics.optics.VisionDefectParams
import com.example.physics.optics.VisionDefectResult
import com.example.physics.optics.VisionDefectType
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.abs

// ==================== O34: Human Eye ====================
@Composable
internal fun HumanEyeStage(
  result: HumanEyeResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val gridColor = colors.divider.copy(alpha = 0.45f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o34_eye_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(245.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Reduced human eye diagram with required optical power ${fmtOpt(result.requiredPowerD, 1)} diopters."
          },
      ) {
        drawOpticalGrid(gridColor)
        val axisY = size.height * 0.50f
        val lensX = size.width * 0.46f
        val retinaX = size.width * 0.80f
        val eyeRadius = size.height * 0.34f
        val eyeCenterX = (lensX + retinaX) * 0.5f + 12f

        // Eyeball outline.
        drawCircle(colors.textSecondary, radius = eyeRadius, center = Offset(eyeCenterX, axisY), style = Stroke(3.2f))
        // Crystalline lens bulges with accommodation.
        val lensThick = 12f + (result.accommodationUsedD.toFloat() * 1.4f).coerceAtMost(14f)
        drawOval(
          color = opticsAccent.copy(alpha = 0.35f),
          topLeft = Offset(lensX - lensThick / 2f, axisY - 40f),
          size = Size(lensThick, 80f),
        )
        drawOval(
          color = opticsAccent,
          topLeft = Offset(lensX - lensThick / 2f, axisY - 40f),
          size = Size(lensThick, 80f),
          style = Stroke(2.4f),
        )

        // Focus point sits on retina if accommodated, behind retina if near-blurred.
        val focusX = if (result.isFocusedOnRetina) retinaX else (retinaX + 42f).coerceAtMost(size.width - 14f)
        val rayColor = if (result.isFocusedOnRetina) colors.success else colors.warning
        for (sign in listOf(-1f, 1f)) {
          val yObj = axisY + sign * 28f
          drawLine(rayColor, Offset(24f, axisY), Offset(lensX, yObj), 2.3f)
          drawLine(rayColor, Offset(lensX, yObj), Offset(focusX, axisY), 2.3f)
        }
        drawCircle(rayColor, radius = 5f, center = Offset(focusX, axisY))
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Lens", opticsAccent)
        LegendDot(if (result.isFocusedOnRetina) "Focused on retina" else "Behind retina", if (result.isFocusedOnRetina) colors.success else colors.warning)
      }
    }
  }
}

@Composable
internal fun HumanEyeControls(
  params: HumanEyeParams,
  controller: HumanEyeController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Object distance", "${fmtOpt(params.objectDistanceM, 2)} m", params.objectDistanceM.toFloat(), 0.12f..6.0f, { controller.setObjectDistance(it.toDouble()) }, "o34_dist_slider")
    OpticsSliderControl("Pupil Ø", "${fmtOpt(params.pupilDiameterMm, 1)} mm", params.pupilDiameterMm.toFloat(), 2.0f..8.0f, { controller.setPupilDiameter(it.toDouble()) }, "o34_pupil_slider")
    OpticsSliderControl("Max accommodation", "${fmtOpt(params.maxAccommodationD, 1)} D", params.maxAccommodationD.toFloat(), 1.0f..10.0f, { controller.setMaxAccommodation(it.toDouble()) }, "o34_accom_slider")
  }
}

// ==================== O35: Vision Defects & Correction ====================
@Composable
internal fun VisionDefectStage(
  result: VisionDefectResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val gridColor = colors.divider.copy(alpha = 0.45f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o35_vision_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(245.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "${result.defect.label} diagram requiring ${fmtOpt(result.requiredPrescriptionD, 2)} diopters."
          },
      ) {
        drawOpticalGrid(gridColor)
        val axisY = size.height * 0.50f
        val glassX = size.width * 0.30f
        val eyeLensX = size.width * 0.48f
        val retinaX = size.width * 0.80f
        val eyeRadius = size.height * 0.33f

        drawCircle(colors.textSecondary, radius = eyeRadius, center = Offset((eyeLensX + retinaX) * 0.5f + 10f, axisY), style = Stroke(3.2f))
        drawLine(opticsAccent, Offset(eyeLensX, axisY - 40f), Offset(eyeLensX, axisY + 40f), 4.5f, cap = StrokeCap.Round)

        if (result.isRetinalFocusRestored) {
          val rxColor = if (result.requiredPrescriptionD < 0) colors.info else colors.success
          drawLine(rxColor, Offset(glassX, axisY - 48f), Offset(glassX, axisY + 48f), 5f, cap = StrokeCap.Round)
        }

        val errPx = if (result.isRetinalFocusRestored) 0f else (result.focusErrorBeforeCorrectionMm.toFloat() * 28f).coerceIn(-68f, 68f)
        val focusX = retinaX - errPx
        val rayColor = if (result.isRetinalFocusRestored) colors.success else colors.error

        for (sign in listOf(-1f, 1f)) {
          val y0 = axisY + sign * 30f
          val yEye = if (result.isRetinalFocusRestored) {
            axisY + sign * (if (result.requiredPrescriptionD < 0) 36f else 22f)
          } else y0
          drawLine(rayColor, Offset(20f, y0), Offset(glassX, y0), 2.3f)
          drawLine(rayColor, Offset(glassX, y0), Offset(eyeLensX, yEye), 2.3f)
          drawLine(rayColor, Offset(eyeLensX, yEye), Offset(focusX, axisY), 2.3f)
        }
        drawCircle(rayColor, radius = 5.5f, center = Offset(focusX, axisY))
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot(result.lensTypeLabel, if (result.requiredPrescriptionD < 0) colors.info else colors.success)
        LegendDot(if (result.isRetinalFocusRestored) "Corrected focus" else "Retinal blur", if (result.isRetinalFocusRestored) colors.success else colors.error)
      }
    }
  }
}

@Composable
internal fun VisionDefectControls(
  params: VisionDefectParams,
  controller: VisionDefectController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      VisionDefectType.entries.forEach { type ->
        LabPresetChip(
          label = type.label,
          selected = params.defect == type,
          onClick = { controller.setDefect(type) },
          accentColor = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS),
          testTag = "o35_defect_${type.name.lowercase()}",
        )
      }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
      Text("Corrective lens worn", style = LabTokens.typography.label, color = LabTokens.colors.textSecondary)
      Switch(checked = params.correctiveLensEnabled, onCheckedChange = controller::setCorrectiveLens, modifier = Modifier.testTag("o35_rx_switch"))
    }
    if (params.defect == VisionDefectType.MYOPIA) {
      OpticsSliderControl("Far point", "${fmtOpt(params.farPointM, 2)} m", params.farPointM.toFloat(), 0.20f..3.0f, { controller.setFarPoint(it.toDouble()) }, "o35_far_slider")
    } else {
      OpticsSliderControl("Near point", "${fmtOpt(params.nearPointM, 2)} m", params.nearPointM.toFloat(), 0.40f..2.0f, { controller.setNearPoint(it.toDouble()) }, "o35_near_slider")
    }
  }
}

// ==================== O36: Camera Optics ====================
@Composable
internal fun CameraOpticsStage(
  result: CameraOpticsResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val gridColor = colors.divider.copy(alpha = 0.45f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o36_camera_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(225.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Camera depth of field diagram at f/${fmtOpt(result.fNumber, 1)}, hyperfocal ${fmtOpt(result.hyperfocalDistanceM, 1)} m."
          },
      ) {
        drawOpticalGrid(gridColor)
        val axisY = size.height * 0.48f
        val sensorX = size.width * 0.14f
        val lensX = size.width * 0.30f
        val halfAp = (size.height * 0.30f * (1.4 / result.fNumber).coerceIn(0.18, 1.0)).toFloat()

        // Full-frame sensor & aperture blades.
        drawLine(colors.success, Offset(sensorX, axisY - 46f), Offset(sensorX, axisY + 46f), 5f, cap = StrokeCap.Round)
        drawLine(opticsAccent, Offset(lensX, axisY - 72f), Offset(lensX, axisY - halfAp), 6f, cap = StrokeCap.Round)
        drawLine(opticsAccent, Offset(lensX, axisY + halfAp), Offset(lensX, axisY + 72f), 6f, cap = StrokeCap.Round)

        // Depth-of-field sharp zone bar.
        val maxDist = maxOf(result.hyperfocalDistanceM * 1.4, 20.0)
        fun distX(m: Double): Float = (lensX + ((m / maxDist).coerceIn(0.0, 1.0) * (size.width - lensX - 18f)).toFloat())

        val nearX = distX(result.nearDofM)
        val farX = result.farDofM?.let { distX(it) } ?: (size.width - 18f)
        drawRect(
          color = colors.success.copy(alpha = 0.22f),
          topLeft = Offset(nearX, axisY - 38f),
          size = Size((farX - nearX).coerceAtLeast(8f), 76f),
        )
        drawLine(colors.warning, Offset(lensX, axisY - halfAp), Offset(farX, axisY), 2f)
        drawLine(colors.warning, Offset(lensX, axisY + halfAp), Offset(farX, axisY), 2f)
        drawLine(colors.warning, Offset(sensorX, axisY), Offset(lensX, axisY - halfAp), 2f)
        drawLine(colors.warning, Offset(sensorX, axisY), Offset(lensX, axisY + halfAp), 2f)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Sensor", colors.success)
        LegendDot("Aperture", opticsAccent)
        LegendDot("Sharp DOF zone", colors.success.copy(alpha = 0.7f))
      }
    }
  }
}

@Composable
internal fun CameraOpticsControls(
  params: CameraOpticsParams,
  controller: CameraOpticsController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Focal length f", "${fmtOpt(params.focalLengthMm, 0)} mm", params.focalLengthMm.toFloat(), 16f..180f, { controller.setFocalLength(it.toDouble()) }, "o36_focal_slider")
    OpticsSliderControl("Aperture", "f/${fmtOpt(params.fNumber, 1)}", params.fNumber.toFloat(), 1.4f..22f, { controller.setFNumber(it.toDouble()) }, "o36_fnum_slider")
    OpticsSliderControl("Focus distance", "${fmtOpt(params.focusDistanceM, 1)} m", params.focusDistanceM.toFloat(), 0.8f..25f, { controller.setFocusDistance(it.toDouble()) }, "o36_focus_slider")
  }
}

// ==================== O37: Projectors ====================
@Composable
internal fun ProjectorStage(
  result: ProjectorResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val gridColor = colors.divider.copy(alpha = 0.45f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o37_projector_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(225.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Projector throw geometry producing ${fmtOpt(result.illuminanceLux, 0)} lux."
          },
      ) {
        drawOpticalGrid(gridColor)
        val axisY = size.height * 0.50f
        val lampX = size.width * 0.10f
        val slideX = size.width * 0.22f
        val lensX = size.width * 0.34f
        val screenX = (lensX + (size.width * 0.56f * (result.throwRatio / 3.0).coerceIn(0.35, 1.0)).toFloat()).coerceAtMost(size.width - 24f)
        val halfScreenH = (size.height * 0.40f * (result.screenHeightM / 2.2).coerceIn(0.28, 1.0)).toFloat()

        // Projection cone filled softly according to lux intensity.
        val conePath = androidx.compose.ui.graphics.Path().apply {
          moveTo(lensX, axisY - 12f)
          lineTo(screenX, axisY - halfScreenH)
          lineTo(screenX, axisY + halfScreenH)
          lineTo(lensX, axisY + 12f)
          close()
        }
        val coneAlpha = (result.illuminanceLux / 1400.0).coerceIn(0.10, 0.40).toFloat()
        drawPath(conePath, colors.warning.copy(alpha = coneAlpha))

        drawCircle(colors.warning, radius = 9f, center = Offset(lampX, axisY))
        drawLine(colors.success, Offset(slideX, axisY - 18f), Offset(slideX, axisY + 18f), 4.5f, cap = StrokeCap.Round)
        drawLine(opticsAccent, Offset(lensX, axisY - 28f), Offset(lensX, axisY + 28f), 5f, cap = StrokeCap.Round)
        drawLine(colors.info, Offset(screenX, axisY - halfScreenH), Offset(screenX, axisY + halfScreenH), 6f, cap = StrokeCap.Round)
        drawLine(colors.warning, Offset(lensX, axisY - 12f), Offset(screenX, axisY - halfScreenH), 2f)
        drawLine(colors.warning, Offset(lensX, axisY + 12f), Offset(screenX, axisY + halfScreenH), 2f)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Slide", colors.success)
        LegendDot("Lens", opticsAccent)
        LegendDot("Screen (${fmtOpt(abs(result.screenWidthM), 1)} m)", colors.info)
      }
    }
  }
}

@Composable
internal fun ProjectorControls(
  params: ProjectorParams,
  controller: ProjectorController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Lens focal f", "${fmtOpt(params.focalLengthMm, 0)} mm", params.focalLengthMm.toFloat(), 40f..180f, { controller.setFocalLength(it.toDouble()) }, "o37_focal_slider")
    OpticsSliderControl("Throw distance", "${fmtOpt(params.throwDistanceM, 1)} m", params.throwDistanceM.toFloat(), 1.2f..10.0f, { controller.setThrowDistance(it.toDouble()) }, "o37_throw_slider")
    OpticsSliderControl("Luminous flux", "${fmtOpt(params.luminousFluxLm, 0)} lm", params.luminousFluxLm.toFloat(), 500f..6000f, { controller.setLuminousFlux(it.toDouble()) }, "o37_flux_slider")
  }
}
