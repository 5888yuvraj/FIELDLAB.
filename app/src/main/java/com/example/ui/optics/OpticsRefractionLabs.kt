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
import androidx.compose.ui.graphics.Brush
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
import com.example.physics.optics.CriticalAngleResult
import com.example.physics.optics.OpticalMediaCatalog
import com.example.physics.optics.SnellsLawEngine
import com.example.physics.optics.SnellsLawParams
import com.example.physics.optics.SnellsLawResult
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun SnellsLawStage(
  result: SnellsLawResult,
  pulsePhase: Float,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val incidentColor = colors.warning
  val refractedColor = colors.success
  val reflectedColor = opticsAccent
  val interfaceColor = colors.info
  val gridColor = colors.divider.copy(alpha = 0.35f)
  val cd = stringResource(
    R.string.cd_optics_snells_canvas,
    fmtOpt(result.n1, 3),
    fmtOpt(result.n2, 3),
    fmtOpt(result.incidenceAngleDeg, 1),
    result.refractedAngleDeg?.let { fmtOpt(it, 1) } ?: "TIR",
  )

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o14_snells_law_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(264.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg)
        .semantics { contentDescription = cd },
    ) {
      val origin = Offset(size.width * 0.5f, size.height * 0.5f)
      val medium1Alpha = ((result.n1 - 1.0) / 1.6).coerceIn(0.0, 1.0).toFloat() * 0.24f
      val medium2Alpha = ((result.n2 - 1.0) / 1.6).coerceIn(0.0, 1.0).toFloat() * 0.24f

      // Shaded dielectric half-planes proportional to refractive index.
      drawRect(
        color = interfaceColor.copy(alpha = medium1Alpha),
        topLeft = Offset.Zero,
        size = Size(size.width, origin.y),
      )
      drawRect(
        color = opticsAccent.copy(alpha = medium2Alpha),
        topLeft = Offset(0f, origin.y),
        size = Size(size.width, size.height - origin.y),
      )
      drawOpticalGrid(gridColor)

      // Interface & normal line.
      drawLine(
        color = interfaceColor,
        start = Offset(0f, origin.y),
        end = Offset(size.width, origin.y),
        strokeWidth = 3f,
      )
      val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
      drawLine(
        color = colors.textMuted,
        start = Offset(origin.x, 12f),
        end = Offset(origin.x, size.height - 12f),
        strokeWidth = 2f,
        pathEffect = dash,
      )

      val rayLen = minOf(size.width, size.height) * 0.44f
      val t1Rad = (result.incidenceAngleDeg * PI / 180.0).toFloat()
      val srcPt = Offset(origin.x - sin(t1Rad) * rayLen, origin.y - cos(t1Rad) * rayLen)
      val reflEnd = Offset(origin.x + sin(t1Rad) * rayLen, origin.y - cos(t1Rad) * rayLen)

      // Incident ray.
      drawLine(color = incidentColor, start = srcPt, end = origin, strokeWidth = 4.5f, cap = StrokeCap.Round)

      // Partially (or totally) reflected ray scaled by Fresnel R.
      val reflAlpha = (0.28f + 0.72f * result.fresnelReflectance.toFloat()).coerceIn(0.28f, 1f)
      drawLine(
        color = reflectedColor.copy(alpha = reflAlpha),
        start = origin,
        end = reflEnd,
        strokeWidth = (2.5f + 2.5f * result.fresnelReflectance.toFloat()),
        cap = StrokeCap.Round,
      )

      // Refracted ray when below critical angle.
      val refrEnd = result.refractedAngleDeg?.let { t2Deg ->
        val t2Rad = (t2Deg * PI / 180.0).toFloat()
        Offset(origin.x + sin(t2Rad) * rayLen, origin.y + cos(t2Rad) * rayLen)
      }
      if (refrEnd != null) {
        val transAlpha = (0.3f + 0.7f * result.fresnelTransmittance.toFloat()).coerceIn(0.3f, 1f)
        drawLine(
          color = refractedColor.copy(alpha = transAlpha),
          start = origin,
          end = refrEnd,
          strokeWidth = 4.5f,
          cap = StrokeCap.Round,
        )
      }

      // Animated pulse showing wave speed change v2/v1 = n1/n2.
      val p = pulsePhase.coerceIn(0f, 1f)
      if (p < 0.5f) {
        val t = p * 2f
        val pt = Offset(srcPt.x + (origin.x - srcPt.x) * t, srcPt.y + (origin.y - srcPt.y) * t)
        drawCircle(color = incidentColor, radius = 7.5f, center = pt)
      } else {
        val t = (p - 0.5f) * 2f
        val target = refrEnd ?: reflEnd
        val pt = Offset(origin.x + (target.x - origin.x) * t, origin.y + (target.y - origin.y) * t)
        drawCircle(color = if (refrEnd != null) refractedColor else reflectedColor, radius = 7.5f, center = pt)
      }
      drawCircle(color = colors.textPrimary, radius = 4f, center = origin)
    }

    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      LegendDot(label = "θ₁ = ${fmtOpt(result.incidenceAngleDeg, 1)}°", color = incidentColor)
      LegendDot(
        label = result.refractedAngleDeg?.let { "θ₂ = ${fmtOpt(it, 1)}°" } ?: "TIR (R = 100%)",
        color = if (result.isTotalInternalReflection) reflectedColor else refractedColor,
      )
      LegendDot(label = "R = ${fmtOpt(result.fresnelReflectance * 100.0, 1)}%", color = reflectedColor)
    }
  }
}

@Composable
internal fun SnellsLawControls(
  params: SnellsLawParams,
  controller: SnellsLawController,
) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Text("Medium pair presets", style = LabTokens.typography.microLabel, color = LabTokens.colors.textMuted)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      LabPresetChip(
        label = "Air → Glass",
        selected = kotlin.math.abs(params.n1 - OpticalMediaCatalog.AIR.refractiveIndex) < 0.01 &&
          kotlin.math.abs(params.n2 - OpticalMediaCatalog.CROWN_GLASS.refractiveIndex) < 0.01,
        onClick = {
          controller.setMediaPair(
            OpticalMediaCatalog.AIR.refractiveIndex,
            OpticalMediaCatalog.CROWN_GLASS.refractiveIndex,
          )
        },
        accentColor = accent,
        testTag = "o14_preset_air_glass",
      )
      LabPresetChip(
        label = "Air → Water",
        selected = kotlin.math.abs(params.n1 - OpticalMediaCatalog.AIR.refractiveIndex) < 0.01 &&
          kotlin.math.abs(params.n2 - OpticalMediaCatalog.WATER.refractiveIndex) < 0.01,
        onClick = {
          controller.setMediaPair(
            OpticalMediaCatalog.AIR.refractiveIndex,
            OpticalMediaCatalog.WATER.refractiveIndex,
          )
        },
        accentColor = accent,
        testTag = "o14_preset_air_water",
      )
      LabPresetChip(
        label = "Glass → Air",
        selected = kotlin.math.abs(params.n1 - OpticalMediaCatalog.CROWN_GLASS.refractiveIndex) < 0.01 &&
          kotlin.math.abs(params.n2 - OpticalMediaCatalog.AIR.refractiveIndex) < 0.01,
        onClick = {
          controller.setMediaPair(
            OpticalMediaCatalog.CROWN_GLASS.refractiveIndex,
            OpticalMediaCatalog.AIR.refractiveIndex,
          )
        },
        accentColor = accent,
        testTag = "o14_preset_glass_air",
      )
      LabPresetChip(
        label = "Diamond → Air",
        selected = kotlin.math.abs(params.n1 - OpticalMediaCatalog.DIAMOND.refractiveIndex) < 0.01 &&
          kotlin.math.abs(params.n2 - OpticalMediaCatalog.AIR.refractiveIndex) < 0.01,
        onClick = {
          controller.setMediaPair(
            OpticalMediaCatalog.DIAMOND.refractiveIndex,
            OpticalMediaCatalog.AIR.refractiveIndex,
          )
        },
        accentColor = accent,
        testTag = "o14_preset_diamond_air",
      )
    }
    OpticsSliderControl(
      label = "Incidence angle θ₁",
      valueText = "${fmtOpt(params.incidenceAngleDeg, 1)}°",
      value = params.incidenceAngleDeg.toFloat(),
      valueRange = SnellsLawEngine.MIN_ANGLE_DEG.toFloat()..SnellsLawEngine.MAX_ANGLE_DEG.toFloat(),
      onValueChange = { controller.setIncidenceAngle(it.toDouble()) },
      testTag = "o14_incidence_slider",
    )
    OpticsSliderControl(
      label = "Medium 1 index n₁",
      valueText = fmtOpt(params.n1, 3),
      value = params.n1.toFloat(),
      valueRange = SnellsLawEngine.MIN_INDEX.toFloat()..SnellsLawEngine.MAX_INDEX.toFloat(),
      onValueChange = { controller.setN1(it.toDouble()) },
      testTag = "o14_n1_slider",
    )
    OpticsSliderControl(
      label = "Medium 2 index n₂",
      valueText = fmtOpt(params.n2, 3),
      value = params.n2.toFloat(),
      valueRange = SnellsLawEngine.MIN_INDEX.toFloat()..SnellsLawEngine.MAX_INDEX.toFloat(),
      onValueChange = { controller.setN2(it.toDouble()) },
      testTag = "o14_n2_slider",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      OutlinedButton(
        onClick = controller::swapMedia,
        modifier = Modifier
          .heightIn(min = LabTokens.spacing.minTouchTarget)
          .testTag("o14_swap_media_button"),
      ) {
        Text("Swap n₁ ↔ n₂", style = LabTokens.typography.label)
      }
      OutlinedButton(
        onClick = controller::reset,
        modifier = Modifier
          .heightIn(min = LabTokens.spacing.minTouchTarget)
          .testTag("o14_reset_button"),
      ) {
        Text(stringResource(R.string.optics_action_reset), style = LabTokens.typography.label)
      }
    }
  }
}

@Composable
internal fun CriticalAngleStage(
  result: CriticalAngleResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val tirColor = colors.warning
  val transColor = colors.success
  val interfaceColor = colors.info
  val gridColor = colors.divider.copy(alpha = 0.35f)
  val cd = stringResource(
    R.string.cd_optics_critical_canvas,
    result.criticalAngleDeg?.let { fmtOpt(it, 1) } ?: "none",
    fmtOpt(result.incidenceAngleDeg, 1),
  )

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o17_critical_angle_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    // Top canvas: boundary ray + critical cone + evanescent decay band.
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(170.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg)
        .semantics { contentDescription = cd },
    ) {
      drawOpticalGrid(gridColor)
      val origin = Offset(size.width * 0.5f, size.height * 0.56f)
      val rayLen = minOf(size.width * 0.36f, size.height * 0.48f)

      // Upper medium (n1) tint, lower medium (n2).
      drawRect(color = interfaceColor.copy(alpha = 0.14f), topLeft = Offset.Zero, size = Size(size.width, origin.y))

      // Evanescent wave glow beneath boundary when in TIR.
      if (result.evanescentPenetrationDepthNm != null) {
        drawRect(
          brush = Brush.verticalGradient(
            colors = listOf(tirColor.copy(alpha = 0.34f), tirColor.copy(alpha = 0f)),
            startY = origin.y,
            endY = origin.y + 34f,
          ),
          topLeft = Offset(origin.x - 100f, origin.y),
          size = Size(200f, 34f),
        )
      }

      // Interface & normal.
      drawLine(color = interfaceColor, start = Offset(0f, origin.y), end = Offset(size.width, origin.y), strokeWidth = 3f)
      val dash = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
      drawLine(color = colors.textMuted, start = Offset(origin.x, 8f), end = Offset(origin.x, size.height - 8f), strokeWidth = 2f, pathEffect = dash)

      // Critical cone guideline (dashed) when n1 > n2.
      result.criticalAngleDeg?.let { tc ->
        val tcRad = (tc * PI / 180.0).toFloat()
        drawLine(
          color = opticsAccent.copy(alpha = 0.7f),
          start = origin,
          end = Offset(origin.x - sin(tcRad) * rayLen * 1.15f, origin.y - cos(tcRad) * rayLen * 1.15f),
          strokeWidth = 2f,
          pathEffect = dash,
        )
      }

      val t1Rad = (result.incidenceAngleDeg * PI / 180.0).toFloat()
      val src = Offset(origin.x - sin(t1Rad) * rayLen, origin.y - cos(t1Rad) * rayLen)
      val refl = Offset(origin.x + sin(t1Rad) * rayLen, origin.y - cos(t1Rad) * rayLen)
      drawLine(color = tirColor, start = src, end = origin, strokeWidth = 4f, cap = StrokeCap.Round)
      drawLine(
        color = opticsAccent.copy(alpha = (0.3f + 0.7f * result.fresnelReflectance.toFloat())),
        start = origin,
        end = refl,
        strokeWidth = 4f,
        cap = StrokeCap.Round,
      )
      result.refractedAngleDeg?.let { t2 ->
        val t2Rad = (t2 * PI / 180.0).toFloat()
        drawLine(
          color = transColor,
          start = origin,
          end = Offset(origin.x + sin(t2Rad) * rayLen, origin.y + cos(t2Rad) * rayLen),
          strokeWidth = 4f,
          cap = StrokeCap.Round,
        )
      }
    }

    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))

    // Bottom canvas: Fresnel reflectance R(θ₁) & θ_c marker curve.
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(126.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg),
    ) {
      val padL = 24f
      val padR = 16f
      val padT = 16f
      val padB = 20f
      val w = size.width - padL - padR
      val h = size.height - padT - padB

      // Plot frame & 50% R guide.
      drawLine(color = colors.borderFocused, start = Offset(padL, padT + h), end = Offset(padL + w, padT + h), strokeWidth = 1.5f)
      drawLine(color = colors.borderFocused, start = Offset(padL, padT), end = Offset(padL, padT + h), strokeWidth = 1.5f)
      drawLine(color = gridColor, start = Offset(padL, padT + h * 0.5f), end = Offset(padL + w, padT + h * 0.5f), strokeWidth = 1f)

      val rPath = Path()
      val t2Path = Path()
      var t2Started = false
      result.sweep.forEachIndexed { idx, pt ->
        val x = padL + (pt.incidenceDeg.toFloat() / 89f) * w
        val yR = padT + h * (1f - pt.reflectance.toFloat().coerceIn(0f, 1f))
        if (idx == 0) rPath.moveTo(x, yR) else rPath.lineTo(x, yR)

        pt.refractedDeg?.let { t2 ->
          val yT = padT + h * (1f - (t2.toFloat() / 90f).coerceIn(0f, 1f))
          if (!t2Started) {
            t2Path.moveTo(x, yT)
            t2Started = true
          } else {
            t2Path.lineTo(x, yT)
          }
        }
      }

      drawPath(path = t2Path, color = transColor, style = Stroke(width = 2.5f))
      drawPath(path = rPath, color = opticsAccent, style = Stroke(width = 3f))

      // Vertical critical-angle line.
      result.criticalAngleDeg?.let { tc ->
        val xC = padL + (tc.toFloat() / 89f) * w
        drawLine(
          color = tirColor,
          start = Offset(xC, padT),
          end = Offset(xC, padT + h),
          strokeWidth = 2.5f,
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
        )
      }

      // Live operating point on Fresnel curve.
      val xOp = padL + (result.incidenceAngleDeg.toFloat() / 89f) * w
      val yOp = padT + h * (1f - result.fresnelReflectance.toFloat().coerceIn(0f, 1f))
      drawCircle(color = tirColor, radius = 6.5f, center = Offset(xOp, yOp))
      drawCircle(color = colors.textPrimary, radius = 3f, center = Offset(xOp, yOp))
    }

    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      LegendDot(
        label = result.criticalAngleDeg?.let { "θc = ${fmtOpt(it, 1)}°" } ?: "No θc",
        color = tirColor,
      )
      LegendDot(label = "R(θ₁) Fresnel", color = opticsAccent)
      LegendDot(label = "θ₂(θ₁) / 90°", color = transColor)
    }
  }
}

@Composable
internal fun CriticalAngleControls(
  incidenceAngleDeg: Double,
  n1: Double,
  n2: Double,
  hasCriticalAngle: Boolean,
  controller: CriticalAngleController,
) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Text("Interface presets", style = LabTokens.typography.microLabel, color = LabTokens.colors.textMuted)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      LabPresetChip(
        label = "Glass → Air",
        selected = kotlin.math.abs(n1 - OpticalMediaCatalog.CROWN_GLASS.refractiveIndex) < 0.01 &&
          kotlin.math.abs(n2 - OpticalMediaCatalog.AIR.refractiveIndex) < 0.01,
        onClick = { controller.applyPreset(OpticalMediaCatalog.CROWN_GLASS.refractiveIndex, OpticalMediaCatalog.AIR.refractiveIndex, 35.0) },
        accentColor = accent,
        testTag = "o17_preset_glass_air",
      )
      LabPresetChip(
        label = "Water → Air",
        selected = kotlin.math.abs(n1 - OpticalMediaCatalog.WATER.refractiveIndex) < 0.01 &&
          kotlin.math.abs(n2 - OpticalMediaCatalog.AIR.refractiveIndex) < 0.01,
        onClick = { controller.applyPreset(OpticalMediaCatalog.WATER.refractiveIndex, OpticalMediaCatalog.AIR.refractiveIndex, 42.0) },
        accentColor = accent,
        testTag = "o17_preset_water_air",
      )
      LabPresetChip(
        label = "Diamond → Air",
        selected = kotlin.math.abs(n1 - OpticalMediaCatalog.DIAMOND.refractiveIndex) < 0.01 &&
          kotlin.math.abs(n2 - OpticalMediaCatalog.AIR.refractiveIndex) < 0.01,
        onClick = { controller.applyPreset(OpticalMediaCatalog.DIAMOND.refractiveIndex, OpticalMediaCatalog.AIR.refractiveIndex, 28.0) },
        accentColor = accent,
        testTag = "o17_preset_diamond_air",
      )
      LabPresetChip(
        label = "Air → Glass (no θc)",
        selected = kotlin.math.abs(n1 - OpticalMediaCatalog.AIR.refractiveIndex) < 0.01 &&
          kotlin.math.abs(n2 - OpticalMediaCatalog.CROWN_GLASS.refractiveIndex) < 0.01,
        onClick = { controller.applyPreset(OpticalMediaCatalog.AIR.refractiveIndex, OpticalMediaCatalog.CROWN_GLASS.refractiveIndex, 45.0) },
        accentColor = accent,
        testTag = "o17_preset_air_glass",
      )
    }
    OpticsSliderControl(
      label = "Incidence angle θ₁",
      valueText = "${fmtOpt(incidenceAngleDeg, 1)}°",
      value = incidenceAngleDeg.toFloat(),
      valueRange = SnellsLawEngine.MIN_ANGLE_DEG.toFloat()..SnellsLawEngine.MAX_ANGLE_DEG.toFloat(),
      onValueChange = { controller.setIncidenceAngle(it.toDouble()) },
      testTag = "o17_incidence_slider",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      OutlinedButton(
        onClick = controller::jumpToCritical,
        enabled = hasCriticalAngle,
        modifier = Modifier
          .heightIn(min = LabTokens.spacing.minTouchTarget)
          .testTag("o17_jump_critical_button"),
      ) {
        Text("Jump to θc", style = LabTokens.typography.label)
      }
      OutlinedButton(
        onClick = controller::reset,
        modifier = Modifier
          .heightIn(min = LabTokens.spacing.minTouchTarget)
          .testTag("o17_reset_button"),
      ) {
        Text(stringResource(R.string.optics_action_reset), style = LabTokens.typography.label)
      }
    }
  }
}
