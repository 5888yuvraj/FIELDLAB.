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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.physics.optics.PlaneMirrorEngine
import com.example.physics.optics.PlaneMirrorParams
import com.example.physics.optics.PlaneMirrorResult
import com.example.physics.optics.ReflectionLawsEngine
import com.example.physics.optics.ReflectionLawsParams
import com.example.physics.optics.ReflectionLawsResult
import com.example.physics.optics.SphericalMirrorEngine
import com.example.physics.optics.SphericalMirrorParams
import com.example.physics.optics.SphericalMirrorResult
import com.example.physics.optics.SphericalMirrorType
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun ReflectionLawsStage(
  result: ReflectionLawsResult,
  pulsePhase: Float,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val incidentColor = colors.warning
  val reflectedColor = opticsAccent
  val normalColor = colors.textMuted
  val mirrorColor = colors.info
  val gridColor = colors.divider.copy(alpha = 0.45f)
  val cd = stringResource(
    R.string.cd_optics_reflection_canvas,
    fmtOpt(result.incidenceAngleDeg, 1),
    fmtOpt(result.reflectionAngleDeg, 1),
  )

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o5_reflection_laws_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(260.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg)
        .semantics { contentDescription = cd },
    ) {
      drawOpticalGrid(gridColor)
      val origin = Offset(size.width * 0.5f, size.height * 0.72f)
      val rayLen = minOf(size.width * 0.40f, size.height * 0.56f)

      val tx = result.tangentUnit.x.toFloat()
      val ty = -result.tangentUnit.y.toFloat()
      val nx = result.normalUnit.x.toFloat()
      val ny = -result.normalUnit.y.toFloat()

      // Mirror surface & backing hatching.
      val halfMirror = size.width * 0.34f
      val mStart = Offset(origin.x - tx * halfMirror, origin.y - ty * halfMirror)
      val mEnd = Offset(origin.x + tx * halfMirror, origin.y + ty * halfMirror)
      val hatchCount = 14
      for (i in 0..hatchCount) {
        val f = i.toFloat() / hatchCount.toFloat()
        val px = mStart.x + (mEnd.x - mStart.x) * f
        val py = mStart.y + (mEnd.y - mStart.y) * f
        drawLine(
          color = mirrorColor.copy(alpha = 0.38f),
          start = Offset(px, py),
          end = Offset(px - nx * 12f - tx * 7f, py - ny * 12f - ty * 7f),
          strokeWidth = 2f,
        )
      }
      drawLine(color = mirrorColor, start = mStart, end = mEnd, strokeWidth = 5f, cap = StrokeCap.Round)

      // Dashed surface normal.
      val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
      drawLine(
        color = normalColor,
        start = origin,
        end = Offset(origin.x + nx * rayLen * 0.92f, origin.y + ny * rayLen * 0.92f),
        strokeWidth = 2.5f,
        pathEffect = dash,
      )

      // Incident ray (source -> origin) & reflected ray (origin -> end).
      val srcPt = Offset(
        origin.x + (result.sourcePoint.x * rayLen).toFloat(),
        origin.y - (result.sourcePoint.y * rayLen).toFloat(),
      )
      val endPt = Offset(
        origin.x + (result.reflectedEndPoint.x * rayLen).toFloat(),
        origin.y - (result.reflectedEndPoint.y * rayLen).toFloat(),
      )
      drawLine(color = incidentColor, start = srcPt, end = origin, strokeWidth = 4.5f, cap = StrokeCap.Round)
      drawLine(color = reflectedColor, start = origin, end = endPt, strokeWidth = 4.5f, cap = StrokeCap.Round)

      // Angle arcs from normal to incident and reflected rays.
      val normalAngleDeg = atan2(ny.toDouble(), nx.toDouble()).toFloat() * (180f / PI.toFloat())
      val arcRadius = rayLen * 0.34f
      val arcRectTopLeft = Offset(origin.x - arcRadius, origin.y - arcRadius)
      val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
      val theta = result.incidenceAngleDeg.toFloat()
      drawArc(
        color = incidentColor.copy(alpha = 0.7f),
        startAngle = normalAngleDeg - theta,
        sweepAngle = theta,
        useCenter = false,
        topLeft = arcRectTopLeft,
        size = arcSize,
        style = Stroke(width = 3f),
      )
      drawArc(
        color = reflectedColor.copy(alpha = 0.7f),
        startAngle = normalAngleDeg,
        sweepAngle = theta,
        useCenter = false,
        topLeft = arcRectTopLeft,
        size = arcSize,
        style = Stroke(width = 3f),
      )

      // Animated light pulse traveling along the full path.
      val p = pulsePhase.coerceIn(0f, 1f)
      val pulsePos = if (p < 0.5f) {
        val t = p * 2f
        Offset(srcPt.x + (origin.x - srcPt.x) * t, srcPt.y + (origin.y - srcPt.y) * t)
      } else {
        val t = (p - 0.5f) * 2f
        Offset(origin.x + (endPt.x - origin.x) * t, origin.y + (endPt.y - origin.y) * t)
      }
      drawCircle(
        color = if (p < 0.5f) incidentColor else reflectedColor,
        radius = 8f,
        center = pulsePos,
      )
      drawCircle(color = colors.textPrimary, radius = 3.5f, center = pulsePos)
      drawCircle(color = mirrorColor, radius = 5f, center = origin)
    }

    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      LegendDot(label = "Incident θᵢ = ${fmtOpt(result.incidenceAngleDeg, 1)}°", color = incidentColor)
      LegendDot(label = "Reflected θᵣ = ${fmtOpt(result.reflectionAngleDeg, 1)}°", color = reflectedColor)
      LegendDot(label = "δ = ${fmtOpt(result.deviationAngleDeg, 1)}°", color = mirrorColor)
    }
  }
}

@Composable
internal fun ReflectionLawsControls(
  params: ReflectionLawsParams,
  controller: ReflectionLawsController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl(
      label = "Incidence angle θᵢ",
      valueText = "${fmtOpt(params.incidenceAngleDeg, 1)}°",
      value = params.incidenceAngleDeg.toFloat(),
      valueRange = ReflectionLawsEngine.MIN_INCIDENCE_DEG.toFloat()..ReflectionLawsEngine.MAX_INCIDENCE_DEG.toFloat(),
      onValueChange = { controller.setIncidenceAngle(it.toDouble()) },
      testTag = "o5_incidence_slider",
    )
    OpticsSliderControl(
      label = "Mirror surface tilt α",
      valueText = "${fmtOpt(params.surfaceTiltDeg, 1)}°",
      value = params.surfaceTiltDeg.toFloat(),
      valueRange = ReflectionLawsEngine.MIN_TILT_DEG.toFloat()..ReflectionLawsEngine.MAX_TILT_DEG.toFloat(),
      onValueChange = { controller.setSurfaceTilt(it.toDouble()) },
      testTag = "o5_tilt_slider",
    )
    OutlinedButton(
      onClick = controller::reset,
      modifier = Modifier
        .heightIn(min = LabTokens.spacing.minTouchTarget)
        .testTag("o5_reset_button"),
    ) {
      Text(stringResource(R.string.optics_action_reset), style = LabTokens.typography.label)
    }
  }
}

@Composable
internal fun PlaneMirrorStage(
  result: PlaneMirrorResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val objectColor = colors.success
  val imageColor = opticsAccent
  val mirrorColor = colors.info
  val rayColor = colors.warning
  val gridColor = colors.divider.copy(alpha = 0.45f)
  val cd = stringResource(
    R.string.cd_optics_plane_mirror_canvas,
    fmtOpt(result.objectDistanceM, 2),
    fmtOpt(result.minimumMirrorHeightM, 2),
  )

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o6_plane_mirror_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(260.dp)
        .clip(LabTokens.shapes.control)
        .background(colors.canvasBg)
        .semantics { contentDescription = cd },
    ) {
      drawOpticalGrid(gridColor)
      val mirrorX = size.width * 0.52f
      val floorY = size.height * 0.86f
      val maxHalfSpan = maxOf(result.objectDistanceM, result.observerDistanceM, 2.2)
      val pxPerMeterX = (size.width * 0.42f) / maxHalfSpan.toFloat()
      val maxH = maxOf(result.objectHeightM, result.eyeHeightM, 2.0)
      val pxPerMeterY = (size.height * 0.68f) / maxH.toFloat()

      fun toX(worldX: Double): Float = mirrorX + (worldX * pxPerMeterX).toFloat()
      fun toY(worldY: Double): Float = floorY - (worldY * pxPerMeterY).toFloat()

      // Floor axis and full mirror plane.
      drawLine(color = colors.borderFocused, start = Offset(12f, floorY), end = Offset(size.width - 12f, floorY), strokeWidth = 2f)
      drawLine(color = mirrorColor.copy(alpha = 0.4f), start = Offset(mirrorX, toY(maxH + 0.2)), end = Offset(mirrorX, floorY), strokeWidth = 4f)

      // Highlighted minimum required mirror span H_min.
      val hitTop = Offset(mirrorX, toY(result.topMirrorHitYM))
      val hitBot = Offset(mirrorX, toY(result.bottomMirrorHitYM))
      drawLine(color = mirrorColor, start = hitTop, end = hitBot, strokeWidth = 9f, cap = StrokeCap.Round)

      val objX = toX(-result.objectDistanceM)
      val objFoot = Offset(objX, floorY)
      val objHead = Offset(objX, toY(result.objectHeightM))

      val imgX = toX(result.objectDistanceM)
      val imgFoot = Offset(imgX, floorY)
      val imgHead = Offset(imgX, toY(result.objectHeightM))

      val eyePt = Offset(toX(-result.observerDistanceM), toY(result.eyeHeightM))
      val dash = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)

      // Virtual ray extensions behind mirror.
      drawLine(color = imageColor.copy(alpha = 0.65f), start = imgHead, end = hitTop, strokeWidth = 2.5f, pathEffect = dash)
      drawLine(color = imageColor.copy(alpha = 0.65f), start = imgFoot, end = hitBot, strokeWidth = 2.5f, pathEffect = dash)

      // Real rays: object -> mirror -> eye.
      drawLine(color = rayColor, start = objHead, end = hitTop, strokeWidth = 3f)
      drawLine(color = rayColor, start = hitTop, end = eyePt, strokeWidth = 3f)
      drawLine(color = rayColor.copy(alpha = 0.78f), start = objFoot, end = hitBot, strokeWidth = 2.5f)
      drawLine(color = rayColor.copy(alpha = 0.78f), start = hitBot, end = eyePt, strokeWidth = 2.5f)

      // Object arrow (solid) & virtual image arrow (dashed).
      drawArrow(objFoot, objHead, objectColor, strokeWidth = 5f, dashed = false)
      drawArrow(imgFoot, imgHead, imageColor, strokeWidth = 4.5f, dashed = true)

      // Observer eye dot.
      drawCircle(color = colors.textPrimary, radius = 7f, center = eyePt)
      drawCircle(color = rayColor, radius = 3.5f, center = eyePt)
      drawCircle(color = mirrorColor, radius = 4.5f, center = hitTop)
      drawCircle(color = mirrorColor, radius = 4.5f, center = hitBot)
    }

    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      LegendDot(label = "Object (${fmtOpt(result.objectDistanceM, 2)} m)", color = objectColor)
      LegendDot(label = "Virtual image", color = imageColor)
      LegendDot(label = "Min H = ${fmtOpt(result.minimumMirrorHeightM, 2)} m", color = mirrorColor)
    }
  }
}

@Composable
internal fun PlaneMirrorControls(
  params: PlaneMirrorParams,
  controller: PlaneMirrorController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl(
      label = "Object distance dₒ",
      valueText = "${fmtOpt(params.objectDistanceM, 2)} m",
      value = params.objectDistanceM.toFloat(),
      valueRange = PlaneMirrorEngine.MIN_DISTANCE_M.toFloat()..PlaneMirrorEngine.MAX_DISTANCE_M.toFloat(),
      onValueChange = { controller.setObjectDistance(it.toDouble()) },
      testTag = "o6_object_distance_slider",
    )
    OpticsSliderControl(
      label = "Object height hₒ",
      valueText = "${fmtOpt(params.objectHeightM, 2)} m",
      value = params.objectHeightM.toFloat(),
      valueRange = PlaneMirrorEngine.MIN_HEIGHT_M.toFloat()..PlaneMirrorEngine.MAX_HEIGHT_M.toFloat(),
      onValueChange = { controller.setObjectHeight(it.toDouble()) },
      testTag = "o6_object_height_slider",
    )
    OpticsSliderControl(
      label = "Observer distance dₑ",
      valueText = "${fmtOpt(params.observerDistanceM, 2)} m",
      value = params.observerDistanceM.toFloat(),
      valueRange = PlaneMirrorEngine.MIN_DISTANCE_M.toFloat()..PlaneMirrorEngine.MAX_DISTANCE_M.toFloat(),
      onValueChange = { controller.setObserverDistance(it.toDouble()) },
      testTag = "o6_observer_distance_slider",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      OutlinedButton(
        onClick = controller::matchSelfView,
        modifier = Modifier
          .heightIn(min = LabTokens.spacing.minTouchTarget)
          .testTag("o6_self_view_button"),
      ) {
        Text("Self-view (dₑ = dₒ)", style = LabTokens.typography.label)
      }
      OutlinedButton(
        onClick = controller::reset,
        modifier = Modifier
          .heightIn(min = LabTokens.spacing.minTouchTarget)
          .testTag("o6_reset_button"),
      ) {
        Text(stringResource(R.string.optics_action_reset), style = LabTokens.typography.label)
      }
    }
  }
}

@Composable
internal fun SphericalMirrorStage(
  result: SphericalMirrorResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val objectColor = colors.success
  val imageColor = if (result.isReal) colors.warning else opticsAccent
  val mirrorColor = colors.info
  val rayColor = colors.warning
  val ray2Color = opticsAccent
  val gridColor = colors.divider.copy(alpha = 0.45f)
  val cd = stringResource(
    R.string.cd_optics_spherical_mirror_canvas,
    result.mirrorType.name.lowercase(),
    fmtOpt(result.objectDistanceM, 2),
    result.imageDistanceSignedM?.let { fmtOpt(it, 2) } ?: "infinity",
  )

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o10_spherical_mirror_content",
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
      drawOpticalGrid(gridColor)
      val vertexX = size.width * 0.62f
      val axisY = size.height * 0.52f
      val maxFront = maxOf(result.objectDistanceM, abs(result.signedRadiusM), 1.8)
      val scaleX = (size.width * 0.54f) / maxFront.toFloat()
      val maxH = maxOf(
        result.objectHeightM,
        result.imageHeightM?.let { abs(it) }?.coerceAtMost(1.3) ?: 0.5,
        0.55,
      )
      val scaleY = (size.height * 0.36f) / maxH.toFloat()

      fun worldToX(x: Double): Float = vertexX + (x * scaleX).toFloat()
      fun worldToY(y: Double): Float = axisY - (y * scaleY).toFloat()

      // Principal axis.
      drawLine(color = colors.borderFocused, start = Offset(10f, axisY), end = Offset(size.width - 10f, axisY), strokeWidth = 2f)

      // Spherical mirror arc (parabolic visual curve at vertex x = 0).
      val arcHalfH = size.height * 0.40f
      val curveDir = if (result.mirrorType == SphericalMirrorType.CONCAVE) -1f else 1f
      val mirrorPath = Path().apply {
        val steps = 32
        for (i in 0..steps) {
          val u = (i.toFloat() / steps) * 2f - 1f
          val y = axisY + u * arcHalfH
          val x = vertexX + curveDir * (u * u) * 22f
          if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
      }
      drawPath(path = mirrorPath, color = mirrorColor, style = Stroke(width = 5f, cap = StrokeCap.Round))

      // Focal (F) and center (C) markers.
      val fx = worldToX(-result.signedFocalLengthM)
      val cx = worldToX(-result.signedRadiusM)
      drawCircle(color = opticsAccent, radius = 5.5f, center = Offset(fx, axisY))
      drawCircle(color = colors.textSecondary, radius = 4.5f, center = Offset(cx, axisY))

      // Object arrow (always in front at x = -dO).
      val objX = worldToX(-result.objectDistanceM)
      val objTipY = worldToY(result.objectHeightM)
      drawArrow(Offset(objX, axisY), Offset(objX, objTipY), objectColor, strokeWidth = 5f, dashed = false)

      val dash = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
      val hitParallel = Offset(vertexX, objTipY)
      // Principal Ray 1: parallel to axis -> mirror -> through/from F.
      drawLine(color = rayColor, start = Offset(objX, objTipY), end = hitParallel, strokeWidth = 2.8f)

      if (result.isAtInfinity) {
        // Reflected ray parallel to focal ray.
        val slope = (axisY - objTipY) / (fx - vertexX)
        drawLine(
          color = rayColor,
          start = hitParallel,
          end = Offset(12f, hitParallel.y + slope * (12f - vertexX)),
          strokeWidth = 2.8f,
        )
        // Principal Ray 2: toward C -> reflects back.
        val cSlope = (axisY - objTipY) / (cx - objX)
        drawLine(
          color = ray2Color,
          start = Offset(objX, objTipY),
          end = Offset(12f, objTipY + cSlope * (12f - objX)),
          strokeWidth = 2.4f,
          pathEffect = dash,
        )
      } else {
        val dI = result.imageDistanceSignedM!!
        val hI = result.imageHeightM!!
        val imgX = worldToX(-dI).coerceIn(16f, size.width - 16f)
        val imgTipY = worldToY(hI).coerceIn(16f, size.height - 16f)
        val imgTip = Offset(imgX, imgTipY)

        if (result.isReal) {
          drawLine(color = rayColor, start = hitParallel, end = imgTip, strokeWidth = 2.8f)
        } else {
          // Virtual extension behind mirror + diverging real reflected ray to the front.
          drawLine(color = rayColor.copy(alpha = 0.6f), start = hitParallel, end = imgTip, strokeWidth = 2.2f, pathEffect = dash)
          val dx = hitParallel.x - imgTip.x
          val dy = hitParallel.y - imgTip.y
          drawLine(
            color = rayColor,
            start = hitParallel,
            end = Offset(hitParallel.x + dx * 1.4f, hitParallel.y + dy * 1.4f),
            strokeWidth = 2.8f,
          )
        }

        // Principal Ray 2: to vertex (reflects symmetrically across axis).
        drawLine(color = ray2Color, start = Offset(objX, objTipY), end = Offset(vertexX, axisY), strokeWidth = 2.4f)
        if (result.isReal) {
          drawLine(color = ray2Color, start = Offset(vertexX, axisY), end = imgTip, strokeWidth = 2.4f)
        } else {
          drawLine(color = ray2Color.copy(alpha = 0.6f), start = Offset(vertexX, axisY), end = imgTip, strokeWidth = 2.2f, pathEffect = dash)
          val dx = vertexX - imgTip.x
          val dy = axisY - imgTip.y
          drawLine(
            color = ray2Color,
            start = Offset(vertexX, axisY),
            end = Offset(vertexX + dx * 1.4f, axisY + dy * 1.4f),
            strokeWidth = 2.4f,
          )
        }

        drawArrow(
          Offset(imgX, axisY),
          imgTip,
          imageColor,
          strokeWidth = 4.5f,
          dashed = !result.isReal,
        )
      }
    }

    Spacer(modifier = Modifier.height(LabTokens.spacing.xs))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      LegendDot(label = "Object", color = objectColor)
      LegendDot(
        label = if (result.isAtInfinity) "Image: ∞" else if (result.isReal) "Real image" else "Virtual image",
        color = imageColor,
      )
      LegendDot(label = "F = ${fmtOpt(result.signedFocalLengthM, 2)} m", color = mirrorColor)
    }
  }
}

@Composable
internal fun SphericalMirrorControls(
  params: SphericalMirrorParams,
  controller: SphericalMirrorController,
) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      LabPresetChip(
        label = "Concave (f > 0)",
        selected = params.mirrorType == SphericalMirrorType.CONCAVE,
        onClick = { controller.setMirrorType(SphericalMirrorType.CONCAVE) },
        accentColor = accent,
        testTag = "o10_concave_chip",
      )
      LabPresetChip(
        label = "Convex (f < 0)",
        selected = params.mirrorType == SphericalMirrorType.CONVEX,
        onClick = { controller.setMirrorType(SphericalMirrorType.CONVEX) },
        accentColor = accent,
        testTag = "o10_convex_chip",
      )
    }
    OpticsSliderControl(
      label = "Focal length |f|",
      valueText = "${fmtOpt(params.focalLengthMagnitudeM, 2)} m",
      value = params.focalLengthMagnitudeM.toFloat(),
      valueRange = SphericalMirrorEngine.MIN_FOCAL_M.toFloat()..SphericalMirrorEngine.MAX_FOCAL_M.toFloat(),
      onValueChange = { controller.setFocalLengthMagnitude(it.toDouble()) },
      testTag = "o10_focal_slider",
    )
    OpticsSliderControl(
      label = "Object distance dₒ",
      valueText = "${fmtOpt(params.objectDistanceM, 2)} m",
      value = params.objectDistanceM.toFloat(),
      valueRange = SphericalMirrorEngine.MIN_OBJECT_DIST_M.toFloat()..SphericalMirrorEngine.MAX_OBJECT_DIST_M.toFloat(),
      onValueChange = { controller.setObjectDistance(it.toDouble()) },
      testTag = "o10_object_distance_slider",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      OutlinedButton(
        onClick = controller::placeAtFocalPoint,
        modifier = Modifier
          .heightIn(min = LabTokens.spacing.minTouchTarget)
          .testTag("o10_at_focus_button"),
      ) {
        Text("Set dₒ = f", style = LabTokens.typography.label)
      }
      OutlinedButton(
        onClick = controller::reset,
        modifier = Modifier
          .heightIn(min = LabTokens.spacing.minTouchTarget)
          .testTag("o10_reset_button"),
      ) {
        Text(stringResource(R.string.optics_action_reset), style = LabTokens.typography.label)
      }
    }
  }
}

@Composable
internal fun OpticsSliderControl(
  label: String,
  valueText: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  testTag: String,
) {
  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(LabBranchId.OPTICS)
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(label, style = LabTokens.typography.label, color = colors.textSecondary)
      Text(valueText, style = LabTokens.typography.telemetryCompact, color = colors.textPrimary)
    }
    Slider(
      value = value.coerceIn(valueRange.start, valueRange.endInclusive),
      onValueChange = onValueChange,
      valueRange = valueRange,
      colors = SliderDefaults.colors(
        thumbColor = accent,
        activeTrackColor = accent,
        inactiveTrackColor = colors.borderSubtle,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = LabTokens.spacing.minTouchTarget)
        .testTag(testTag),
    )
  }
}

@Composable
internal fun LegendDot(
  label: String,
  color: androidx.compose.ui.graphics.Color,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Canvas(modifier = Modifier.size(8.dp)) {
      drawCircle(color = color, radius = 4.dp.toPx(), center = Offset(size.width / 2f, size.height / 2f))
    }
    Text(
      text = label,
      style = LabTokens.typography.microLabel,
      color = LabTokens.colors.textSecondary,
      maxLines = 1,
    )
  }
}

internal fun DrawScope.drawOpticalGrid(gridColor: androidx.compose.ui.graphics.Color) {
  val step = 36f
  var x = step
  while (x < size.width) {
    drawLine(color = gridColor, start = Offset(x, 0f), end = Offset(x, size.height), strokeWidth = 1f)
    x += step
  }
  var y = step
  while (y < size.height) {
    drawLine(color = gridColor, start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = 1f)
    y += step
  }
}

private fun DrawScope.drawArrow(
  start: Offset,
  end: Offset,
  color: androidx.compose.ui.graphics.Color,
  strokeWidth: Float,
  dashed: Boolean,
) {
  val effect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f) else null
  drawLine(
    color = color,
    start = start,
    end = end,
    strokeWidth = strokeWidth,
    cap = StrokeCap.Round,
    pathEffect = effect,
  )
  val dx = end.x - start.x
  val dy = end.y - start.y
  val len = kotlin.math.sqrt(dx * dx + dy * dy)
  if (len > 8f) {
    val ux = dx / len
    val uy = dy / len
    val head = 12f
    val left = Offset(end.x - ux * head - uy * head * 0.55f, end.y - uy * head + ux * head * 0.55f)
    val right = Offset(end.x - ux * head + uy * head * 0.55f, end.y - uy * head - ux * head * 0.55f)
    drawLine(color = color, start = end, end = left, strokeWidth = strokeWidth, cap = StrokeCap.Round)
    drawLine(color = color, start = end, end = right, strokeWidth = strokeWidth, cap = StrokeCap.Round)
  }
}
