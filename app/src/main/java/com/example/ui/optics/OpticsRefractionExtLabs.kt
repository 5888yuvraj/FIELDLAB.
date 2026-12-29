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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.physics.optics.ApparentDepthEngine
import com.example.physics.optics.ApparentDepthParams
import com.example.physics.optics.ApparentDepthResult
import com.example.physics.optics.OpticalFibreParams
import com.example.physics.optics.OpticalFibreResult
import com.example.physics.optics.OpticalMediaCatalog
import com.example.physics.optics.PrismDispersionParams
import com.example.physics.optics.PrismDispersionResult
import com.example.physics.optics.PrismGlassPreset
import com.example.physics.optics.TirApplicationParams
import com.example.physics.optics.TirApplicationResult
import com.example.physics.optics.TirApplicationType
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.tan

// --- O15 Apparent Depth ---
@Composable
internal fun ApparentDepthStage(result: ApparentDepthResult) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val waterColor = colors.info
  val rayColor = colors.warning
  val realColor = colors.success
  val gridColor = colors.divider.copy(alpha = 0.35f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o15_apparent_depth_content",
    modifier = Modifier.fillMaxWidth(),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(250.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg),
    ) {
      val surfaceY = size.height * 0.30f
      drawRect(
        color = waterColor.copy(alpha = 0.16f),
        topLeft = Offset(0f, surfaceY),
        size = Size(size.width, size.height - surfaceY),
      )
      drawOpticalGrid(gridColor)
      drawLine(waterColor, Offset(0f, surfaceY), Offset(size.width, surfaceY), strokeWidth = 3.5f)

      val maxD = maxOf(result.realDepthMeters, result.obliqueRayApparentDepthM, 1.5)
      val scaleY = (size.height * 0.60f) / maxD.toFloat()
      val objX = size.width * 0.30f
      val realY = surfaceY + (result.realDepthMeters * scaleY).toFloat()
      val appY = (surfaceY + (result.obliqueRayApparentDepthM * scaleY).toFloat()).coerceIn(surfaceY + 10f, size.height - 12f)

      val exitX = (objX + (result.surfaceOffsetM * scaleY).toFloat()).coerceIn(objX + 18f, size.width * 0.85f)
      val exitPt = Offset(exitX, surfaceY)
      val dash = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)

      // Vertical reference line through object and apparent image.
      drawLine(colors.textMuted, Offset(objX, surfaceY), Offset(objX, realY), strokeWidth = 1.5f, pathEffect = dash)
      // Underwater ray from real object to exit point.
      drawLine(rayColor, Offset(objX, realY), exitPt, strokeWidth = 4f, cap = StrokeCap.Round)
      // Emergent ray going up into air toward observer eye.
      val eyePt = Offset((exitX + (exitX - objX) * 0.85f).coerceAtMost(size.width - 18f), 22f)
      drawLine(rayColor, exitPt, eyePt, strokeWidth = 4f, cap = StrokeCap.Round)
      // Virtual back-projection to apparent image point.
      drawLine(opticsAccent, exitPt, Offset(objX, appY), strokeWidth = 2.8f, pathEffect = dash)

      drawCircle(realColor, radius = 8f, center = Offset(objX, realY))
      drawCircle(opticsAccent, radius = 8f, center = Offset(objX, appY))
      drawCircle(colors.textPrimary, radius = 5.5f, center = eyePt)
    }
    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      LegendDot("Real d = ${fmtOpt(result.realDepthMeters, 2)} m", realColor)
      LegendDot("Apparent = ${fmtOpt(result.obliqueRayApparentDepthM, 2)} m", opticsAccent)
      LegendDot("Shift = ${fmtOpt(result.normalShiftM, 2)} m", rayColor)
    }
  }
}

@Composable
internal fun ApparentDepthControls(params: ApparentDepthParams, controller: ApparentDepthController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      LabPresetChip("Water (1.333)", kotlin.math.abs(params.objectMediumN1 - OpticalMediaCatalog.WATER.refractiveIndex) < 0.01, { controller.setMedia(OpticalMediaCatalog.WATER.refractiveIndex, OpticalMediaCatalog.AIR.refractiveIndex) }, accentColor = accent, testTag = "o15_water_chip")
      LabPresetChip("Glass (1.520)", kotlin.math.abs(params.objectMediumN1 - OpticalMediaCatalog.CROWN_GLASS.refractiveIndex) < 0.01, { controller.setMedia(OpticalMediaCatalog.CROWN_GLASS.refractiveIndex, OpticalMediaCatalog.AIR.refractiveIndex) }, accentColor = accent, testTag = "o15_glass_chip")
      LabPresetChip("Diamond (2.417)", kotlin.math.abs(params.objectMediumN1 - OpticalMediaCatalog.DIAMOND.refractiveIndex) < 0.01, { controller.setMedia(OpticalMediaCatalog.DIAMOND.refractiveIndex, OpticalMediaCatalog.AIR.refractiveIndex) }, accentColor = accent, testTag = "o15_diamond_chip")
    }
    OpticsSliderControl("Real depth d_real", "${fmtOpt(params.realDepthMeters, 2)} m", params.realDepthMeters.toFloat(), ApparentDepthEngine.MIN_DEPTH_M.toFloat()..ApparentDepthEngine.MAX_DEPTH_M.toFloat(), { controller.setRealDepth(it.toDouble()) }, "o15_depth_slider")
    OpticsSliderControl("Viewing angle θ₂", "${fmtOpt(params.viewingAngleDeg, 1)}°", params.viewingAngleDeg.toFloat(), ApparentDepthEngine.MIN_VIEW_ANGLE_DEG.toFloat()..ApparentDepthEngine.MAX_VIEW_ANGLE_DEG.toFloat(), { controller.setViewingAngle(it.toDouble()) }, "o15_angle_slider")
    OutlinedButton(onClick = controller::reset, modifier = Modifier.heightIn(min = LabTokens.spacing.minTouchTarget)) { Text(stringResource(R.string.optics_action_reset)) }
  }
}

// --- O16 Total Internal Reflection Applications ---
@Composable
internal fun TirApplicationStage(result: TirApplicationResult) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val glassColor = colors.info
  val rayColor = if (result.isTirAchieved) colors.warning else colors.error
  val gridColor = colors.divider.copy(alpha = 0.35f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o16_tir_app_content",
    modifier = Modifier.fillMaxWidth(),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(240.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg),
    ) {
      drawOpticalGrid(gridColor)
      val w = size.width
      val h = size.height
      when (result.application) {
        TirApplicationType.RIGHT_ANGLE_90 -> {
          val p1 = Offset(w * 0.32f, h * 0.22f)
          val p2 = Offset(w * 0.32f, h * 0.78f)
          val p3 = Offset(w * 0.74f, h * 0.78f)
          val prism = Path().apply { moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close() }
          drawPath(prism, glassColor.copy(alpha = 0.18f))
          drawPath(prism, glassColor, style = Stroke(width = 3.5f))
          val hit = Offset(w * 0.53f, h * 0.50f)
          drawLine(rayColor, Offset(w * 0.10f, hit.y), hit, strokeWidth = 4.5f, cap = StrokeCap.Round)
          drawLine(if (result.isTirAchieved) opticsAccent else rayColor, hit, Offset(hit.x, h * 0.94f), strokeWidth = 4.5f, cap = StrokeCap.Round)
          drawCircle(colors.textPrimary, radius = 4.5f, center = hit)
        }
        TirApplicationType.PORRO_180 -> {
          val p1 = Offset(w * 0.62f, h * 0.18f)
          val p2 = Offset(w * 0.62f, h * 0.82f)
          val p3 = Offset(w * 0.26f, h * 0.50f)
          val prism = Path().apply { moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close() }
          drawPath(prism, glassColor.copy(alpha = 0.18f))
          drawPath(prism, glassColor, style = Stroke(width = 3.5f))
          val hit1 = Offset(w * 0.44f, h * 0.34f)
          val hit2 = Offset(w * 0.44f, h * 0.66f)
          drawLine(rayColor, Offset(w * 0.88f, hit1.y), hit1, strokeWidth = 4.5f, cap = StrokeCap.Round)
          drawLine(opticsAccent, hit1, hit2, strokeWidth = 4.5f, cap = StrokeCap.Round)
          drawLine(if (result.isTirAchieved) colors.success else rayColor, hit2, Offset(w * 0.88f, hit2.y), strokeWidth = 4.5f, cap = StrokeCap.Round)
        }
        TirApplicationType.SLAB_WAVEGUIDE -> {
          val top = h * 0.32f
          val bot = h * 0.68f
          drawRect(glassColor.copy(alpha = 0.18f), Offset(24f, top), Size(w - 48f, bot - top))
          drawLine(glassColor, Offset(24f, top), Offset(w - 24f, top), strokeWidth = 3f)
          drawLine(glassColor, Offset(24f, bot), Offset(w - 24f, bot), strokeWidth = 3f)
          val bounces = result.bounceCount.coerceIn(1, 10)
          val stepX = (w - 80f) / bounces.toFloat()
          var x = 40f
          var y = (top + bot) * 0.5f
          var goingUp = true
          for (i in 0 until bounces) {
            val nextX = x + stepX
            val nextY = if (goingUp) top else bot
            drawLine(rayColor, Offset(x, y), Offset(nextX, nextY), strokeWidth = 3.8f, cap = StrokeCap.Round)
            x = nextX
            y = nextY
            goingUp = !goingUp
          }
          drawLine(if (result.isTirAchieved) colors.success else rayColor, Offset(x, y), Offset(w - 24f, (top + bot) * 0.5f), strokeWidth = 3.8f)
        }
      }
    }
    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      LegendDot(if (result.isTirAchieved) "Lossless TIR (100%)" else "Leaking (${fmtOpt(result.totalReflectance * 100.0, 1)}%)", rayColor)
      LegendDot("Metal (0.90^N): ${fmtOpt(result.metallicMirrorComparisonReflectance * 100.0, 1)}%", opticsAccent)
    }
  }
}

@Composable
internal fun TirApplicationControls(params: TirApplicationParams, controller: TirApplicationController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      LabPresetChip("90° Prism", params.application == TirApplicationType.RIGHT_ANGLE_90, { controller.setApplication(TirApplicationType.RIGHT_ANGLE_90) }, accentColor = accent, testTag = "o16_app_90")
      LabPresetChip("180° Porro", params.application == TirApplicationType.PORRO_180, { controller.setApplication(TirApplicationType.PORRO_180) }, accentColor = accent, testTag = "o16_app_180")
      LabPresetChip("Slab Bounces", params.application == TirApplicationType.SLAB_WAVEGUIDE, { controller.setApplication(TirApplicationType.SLAB_WAVEGUIDE) }, accentColor = accent, testTag = "o16_app_slab")
    }
    OpticsSliderControl("Prism / slab index n₁", fmtOpt(params.coreIndexN1, 3), params.coreIndexN1.toFloat(), 1.15f..2.45f, { controller.setCoreIndex(it.toDouble()) }, "o16_index_slider")
    if (params.application == TirApplicationType.SLAB_WAVEGUIDE) {
      OpticsSliderControl("Slab incidence θᵢ", "${fmtOpt(params.slabIncidenceDeg, 1)}°", params.slabIncidenceDeg.toFloat(), 25f..82f, { controller.setSlabIncidence(it.toDouble()) }, "o16_slab_angle_slider")
    }
    OutlinedButton(onClick = controller::reset, modifier = Modifier.heightIn(min = LabTokens.spacing.minTouchTarget)) { Text(stringResource(R.string.optics_action_reset)) }
  }
}

// --- O18 Optical Fibres ---
@Composable
internal fun OpticalFibreStage(result: OpticalFibreResult, pulsePhase: Float) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val coreColor = colors.info
  val rayColor = if (result.isGuided) colors.success else colors.error
  val coneColor = colors.warning

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o18_optical_fibre_content",
    modifier = Modifier.fillMaxWidth(),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(230.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg),
    ) {
      val fibreStartX = size.width * 0.24f
      val coreTop = size.height * 0.34f
      val coreBot = size.height * 0.66f
      val cladTop = size.height * 0.22f
      val cladBot = size.height * 0.78f
      val axisY = size.height * 0.50f

      // Cladding & core rectangles.
      drawRect(opticsAccent.copy(alpha = 0.14f), Offset(fibreStartX, cladTop), Size(size.width - fibreStartX - 12f, cladBot - cladTop))
      drawRect(coreColor.copy(alpha = 0.22f), Offset(fibreStartX, coreTop), Size(size.width - fibreStartX - 12f, coreBot - coreTop))
      drawLine(coreColor, Offset(fibreStartX, coreTop), Offset(size.width - 12f, coreTop), strokeWidth = 2.5f)
      drawLine(coreColor, Offset(fibreStartX, coreBot), Offset(size.width - 12f, coreBot), strokeWidth = 2.5f)

      // Acceptance cone outside fibre entrance.
      val accRad = (result.acceptanceAngleDeg * PI / 180.0).toFloat()
      val coneLen = size.width * 0.20f
      val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
      drawLine(coneColor.copy(alpha = 0.7f), Offset(fibreStartX, axisY), Offset(fibreStartX - coneLen, axisY - tan(accRad).coerceAtMost(1.2f) * coneLen), strokeWidth = 2f, pathEffect = dash)
      drawLine(coneColor.copy(alpha = 0.7f), Offset(fibreStartX, axisY), Offset(fibreStartX - coneLen, axisY + tan(accRad).coerceAtMost(1.2f) * coneLen), strokeWidth = 2f, pathEffect = dash)

      // Incoming launch ray.
      val launchRad = (result.launchAngleDeg * PI / 180.0).toFloat()
      val entryStart = Offset(fibreStartX - coneLen, (axisY + tan(launchRad).coerceAtMost(1.2f) * coneLen).coerceAtMost(size.height - 8f))
      drawLine(coneColor, entryStart, Offset(fibreStartX, axisY), strokeWidth = 3.8f, cap = StrokeCap.Round)

      // Guided zig-zag or cladding-leaking ray.
      val internalSlope = tan((result.corePropagationAngleDeg * PI / 180.0).toDouble()).toFloat().coerceAtLeast(0.06f)
      if (!result.isGuided) {
        val hitX = (fibreStartX + (axisY - coreTop) / internalSlope).coerceAtMost(size.width - 24f)
        drawLine(rayColor, Offset(fibreStartX, axisY), Offset(hitX, coreTop), strokeWidth = 4f)
        drawLine(rayColor.copy(alpha = 0.85f), Offset(hitX, coreTop), Offset((hitX + 80f).coerceAtMost(size.width - 8f), cladTop - 28f), strokeWidth = 3.5f, pathEffect = dash)
      } else {
        var curX = fibreStartX
        var curY = axisY
        var goingUp = true
        val pts = mutableListOf(Offset(curX, curY))
        while (curX < size.width - 18f) {
          val targetY = if (goingUp) coreTop else coreBot
          val dx = kotlin.math.abs(targetY - curY) / internalSlope
          val nextX = curX + dx
          if (nextX >= size.width - 14f) {
            val frac = (size.width - 14f - curX) / dx.coerceAtLeast(1e-3f)
            pts.add(Offset(size.width - 14f, curY + (targetY - curY) * frac))
            break
          }
          pts.add(Offset(nextX, targetY))
          curX = nextX
          curY = targetY
          goingUp = !goingUp
        }
        for (i in 0 until pts.size - 1) {
          drawLine(rayColor, pts[i], pts[i + 1], strokeWidth = 3.8f, cap = StrokeCap.Round)
        }
        if (pts.size >= 2) {
          val idx = (pulsePhase * (pts.size - 1)).toInt().coerceIn(0, pts.size - 2)
          val localT = (pulsePhase * (pts.size - 1)) - idx
          val p0 = pts[idx]
          val p1 = pts[idx + 1]
          drawCircle(colors.textPrimary, radius = 5.5f, center = Offset(p0.x + (p1.x - p0.x) * localT, p0.y + (p1.y - p0.y) * localT))
        }
      }
    }
    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      LegendDot("NA = ${fmtOpt(result.numericalAperture, 3)}", coreColor)
      LegendDot("θ_acc = ${fmtOpt(result.acceptanceAngleDeg, 1)}°", coneColor)
      LegendDot(if (result.isGuided) "Guided (${result.approxGuidedModes}m)" else "Leaking!", rayColor)
    }
  }
}

@Composable
internal fun OpticalFibreControls(params: OpticalFibreParams, controller: OpticalFibreController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      LabPresetChip("Multimode 50µm", params.coreDiameterUm > 20.0 && params.coreIndex > 1.47, { controller.applyPreset(1.480, 1.460, 50.0, 850.0) }, accentColor = accent, testTag = "o18_multimode_chip")
      LabPresetChip("Single-mode 9µm", params.coreDiameterUm < 12.0, { controller.applyPreset(1.468, 1.463, 9.0, 1550.0) }, accentColor = accent, testTag = "o18_singlemode_chip")
      LabPresetChip("Polymer high-NA", params.coreIndex > 1.49, { controller.applyPreset(1.492, 1.402, 120.0, 650.0) }, accentColor = accent, testTag = "o18_polymer_chip")
    }
    OpticsSliderControl("Launch angle θ₀", "${fmtOpt(params.launchAngleDeg, 1)}°", params.launchAngleDeg.toFloat(), 0f..40f, { controller.setLaunchAngle(it.toDouble()) }, "o18_launch_slider")
    OpticsSliderControl("Core index n₁", fmtOpt(params.coreIndex, 3), params.coreIndex.toFloat(), 1.42f..1.60f, { controller.setCoreIndex(it.toDouble()) }, "o18_core_slider")
    OutlinedButton(onClick = controller::reset, modifier = Modifier.heightIn(min = LabTokens.spacing.minTouchTarget)) { Text(stringResource(R.string.optics_action_reset)) }
  }
}

// --- O19 Prism Dispersion ---
@Composable
internal fun PrismDispersionStage(result: PrismDispersionResult) {
  val colors = LabTokens.colors
  val glassColor = colors.info
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val gridColor = colors.divider.copy(alpha = 0.35f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o19_dispersion_content",
    modifier = Modifier.fillMaxWidth(),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(210.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg),
    ) {
      drawOpticalGrid(gridColor)
      val apex = Offset(size.width * 0.45f, size.height * 0.16f)
      val baseHalf = (size.height * 0.68f) * tan((result.apexAngleDeg * 0.5) * PI / 180.0).toFloat().coerceIn(0.28f, 0.72f)
      val leftBase = Offset(apex.x - baseHalf, size.height * 0.84f)
      val rightBase = Offset(apex.x + baseHalf, size.height * 0.84f)
      val prism = Path().apply { moveTo(apex.x, apex.y); lineTo(leftBase.x, leftBase.y); lineTo(rightBase.x, rightBase.y); close() }
      drawPath(prism, glassColor.copy(alpha = 0.18f))
      drawPath(prism, glassColor, style = Stroke(width = 3.2f))

      val entry = Offset((apex.x + leftBase.x) * 0.5f, (apex.y + leftBase.y) * 0.5f)
      val whiteIn = Offset(size.width * 0.06f, entry.y + size.height * 0.16f)
      drawLine(colors.textPrimary, whiteIn, entry, strokeWidth = 4.5f, cap = StrokeCap.Round)

      result.spectralRays.forEach { ray ->
        val wlColor = wavelengthToColor(ray.wavelengthNm)
        val exitFrac = 0.42f + ((ray.internalR1Deg - 20.0) / 40.0).toFloat().coerceIn(-0.18f, 0.25f)
        val exitPt = Offset(apex.x + (rightBase.x - apex.x) * exitFrac, apex.y + (rightBase.y - apex.y) * exitFrac)
        drawLine(wlColor.copy(alpha = 0.8f), entry, exitPt, strokeWidth = 2.6f)
        ray.deviationDeg?.let { dev ->
          val angleRad = (dev * PI / 180.0).toFloat() * 0.55f
          val outLen = size.width * 0.40f
          val endPt = Offset(exitPt.x + kotlin.math.cos(angleRad) * outLen, exitPt.y + sin(angleRad) * outLen)
          drawLine(wlColor, exitPt, endPt, strokeWidth = 3f, cap = StrokeCap.Round)
        }
      }
    }

    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    // Compact δ(λ) dispersion curve.
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(94.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg),
    ) {
      val pad = 18f
      val w = size.width - 2f * pad
      val h = size.height - 2f * pad
      drawLine(colors.borderFocused, Offset(pad, pad + h), Offset(pad + w, pad + h), 1.5f)
      drawLine(colors.borderFocused, Offset(pad, pad), Offset(pad, pad + h), 1.5f)
      if (result.curveWavelengths.size >= 2) {
        val minD = result.curveWavelengths.minOf { it.second } - 0.5
        val maxD = result.curveWavelengths.maxOf { it.second } + 0.5
        val path = Path()
        result.curveWavelengths.forEachIndexed { idx, (wl, d) ->
          val x = pad + ((wl - 400.0) / 300.0).toFloat() * w
          val y = pad + h * (1f - ((d - minD) / (maxD - minD).coerceAtLeast(0.1)).toFloat())
          if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, opticsAccent, style = Stroke(width = 3f))
      }
    }
    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      LegendDot("Spread = ${result.angularSpreadDeg?.let { "${fmtOpt(it, 2)}°" } ?: "TIR"}", opticsAccent)
      LegendDot("Abbe V_d = ${fmtOpt(result.abbeNumberVd, 1)}", glassColor)
    }
  }
}

@Composable
internal fun PrismDispersionControls(params: PrismDispersionParams, controller: PrismDispersionController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      PrismGlassPreset.entries.forEach { preset ->
        LabPresetChip(preset.label, params.glass == preset, { controller.setGlass(preset) }, accentColor = accent, testTag = "o19_glass_${preset.name.lowercase()}")
      }
    }
    OpticsSliderControl("Apex angle A", "${fmtOpt(params.apexAngleDeg, 1)}°", params.apexAngleDeg.toFloat(), 25f..70f, { controller.setApexAngle(it.toDouble()) }, "o19_apex_slider")
    OpticsSliderControl("Incidence θ₁", "${fmtOpt(params.incidenceAngleDeg, 1)}°", params.incidenceAngleDeg.toFloat(), 20f..80f, { controller.setIncidenceAngle(it.toDouble()) }, "o19_incidence_slider")
    OutlinedButton(onClick = controller::reset, modifier = Modifier.heightIn(min = LabTokens.spacing.minTouchTarget)) { Text(stringResource(R.string.optics_action_reset)) }
  }
}

private fun wavelengthToColor(nm: Double): Color {
  val hue = ((700.0 - nm).coerceIn(0.0, 300.0) / 300.0 * 270.0).toFloat()
  return Color.hsv(hue = hue, saturation = 0.85f, value = 0.98f)
}
