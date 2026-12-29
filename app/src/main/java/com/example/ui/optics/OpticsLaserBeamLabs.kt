package com.example.ui.optics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.physics.optics.BeamDivergenceParams
import com.example.physics.optics.BeamDivergenceResult
import com.example.physics.optics.GaussianBeamParams
import com.example.physics.optics.GaussianBeamResult
import com.example.physics.optics.LaserResonatorParams
import com.example.physics.optics.LaserResonatorResult
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.abs

// ==================== O73: Laser Resonators ====================
@Composable
internal fun LaserResonatorStage(
  params: LaserResonatorParams,
  result: LaserResonatorResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val statusColor = if (result.isStable) colors.success else colors.error
  val laserColor = colors.branches.accentFor(LabBranchId.OPTICS)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o73_resonator_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      // Top: Two-mirror cavity cross-section
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(110.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Laser resonator cavity ${result.cavityTypeLabel}, g1*g2=${fmtOpt(result.gProduct, 3)}, FSR=${fmtOpt(result.freeSpectralRangeMhz, 0)} MHz."
          },
      ) {
        drawOpticalGrid(gridColor)
        val cy = size.height * 0.5f
        val leftX = size.width * 0.16f
        val rightX = size.width * 0.84f
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
        drawLine(colors.textMuted, Offset(12f, cy), Offset(size.width - 12f, cy), 1.2f, pathEffect = dash)

        // Intra-cavity standing beam envelope
        val midHalf = if (result.isStable) 11f else 26f
        val endHalf = if (result.isStable) 22f else 42f
        val env = Path().apply {
          moveTo(leftX, cy - endHalf)
          quadraticTo((leftX + rightX) * 0.5f, cy - midHalf, rightX, cy - endHalf)
          lineTo(rightX, cy + endHalf)
          quadraticTo((leftX + rightX) * 0.5f, cy + midHalf, leftX, cy + endHalf)
          close()
        }
        drawPath(env, laserColor.copy(alpha = if (result.isStable) 0.25f else 0.12f))
        drawLine(laserColor, Offset(leftX, cy), Offset(rightX, cy), 2.2f)

        // Left curved mirror M1 (curvature scales inversely with R1)
        val bend1 = (38.0 / params.radius1Cm.coerceAtLeast(10.0) * 18.0).toFloat().coerceIn(2f, 22f)
        val m1 = Path().apply {
          moveTo(leftX - bend1 * 0.4f, cy - 38f)
          quadraticTo(leftX - bend1, cy, leftX - bend1 * 0.4f, cy + 38f)
        }
        drawPath(m1, colors.info, style = Stroke(width = 4f, cap = StrokeCap.Round))

        // Right curved mirror M2
        val bend2 = (38.0 / params.radius2Cm.coerceAtLeast(10.0) * 18.0).toFloat().coerceIn(2f, 22f)
        val m2 = Path().apply {
          moveTo(rightX + bend2 * 0.4f, cy - 38f)
          quadraticTo(rightX + bend2, cy, rightX + bend2 * 0.4f, cy + 38f)
        }
        drawPath(m2, colors.info, style = Stroke(width = 4f, cap = StrokeCap.Round))
      }

      // Bottom: Live g₁–g₂ Stability Diagram (shaded region 0 ≤ g₁g₂ ≤ 1)
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(145.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Stability diagram plotting g1=${fmtOpt(result.g1, 2)}, g2=${fmtOpt(result.g2, 2)} against g1*g2=1 hyperbola."
          },
      ) {
        val pad = 16f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val gMin = -1.6f
        val gMax = 1.6f
        fun toX(g: Float) = pad + ((g - gMin) / (gMax - gMin)) * plotW
        fun toY(g: Float) = pad + ((gMax - g) / (gMax - gMin)) * plotH

        // Shade stable quadrants (g1*g2 in [0,1]) via horizontal slices
        val slices = 38
        for (i in 0 until slices) {
          val g1 = gMin + (i + 0.5f) / slices * (gMax - gMin)
          if (abs(g1) < 0.04f) continue
          val g2Bound = (1f / g1).coerceIn(gMin, gMax)
          val x = toX(g1)
          val y0 = toY(0f)
          val yb = toY(g2Bound)
          drawLine(
            color = colors.success.copy(alpha = 0.22f),
            start = Offset(x, minOf(y0, yb)),
            end = Offset(x, maxOf(y0, yb)),
            strokeWidth = plotW / slices + 1f,
          )
        }

        // Axes g1=0, g2=0
        drawLine(colors.textSecondary.copy(alpha = 0.6f), Offset(toX(gMin), toY(0f)), Offset(toX(gMax), toY(0f)), 1.4f)
        drawLine(colors.textSecondary.copy(alpha = 0.6f), Offset(toX(0f), toY(gMin)), Offset(toX(0f), toY(gMax)), 1.4f)

        // Hyperbola branches g1 * g2 = 1
        val posBranch = Path()
        val negBranch = Path()
        var startedPos = false
        var startedNeg = false
        for (s in -80..80) {
          val g1 = (s / 80f) * gMax
          if (abs(g1) < 0.55f) continue
          val g2 = 1f / g1
          if (g2 in gMin..gMax) {
            if (g1 > 0f) {
              if (!startedPos) { posBranch.moveTo(toX(g1), toY(g2)); startedPos = true } else posBranch.lineTo(toX(g1), toY(g2))
            } else {
              if (!startedNeg) { negBranch.moveTo(toX(g1), toY(g2)); startedNeg = true } else negBranch.lineTo(toX(g1), toY(g2))
            }
          }
        }
        drawPath(posBranch, colors.success, style = Stroke(2f))
        drawPath(negBranch, colors.success, style = Stroke(2f))

        // Live operating point (g1, g2)
        val px = toX(result.g1.toFloat().coerceIn(gMin, gMax))
        val py = toY(result.g2.toFloat().coerceIn(gMin, gMax))
        drawCircle(statusColor, radius = 8f, center = Offset(px, py))
        drawCircle(colors.textPrimary, radius = 8f, center = Offset(px, py), style = Stroke(2f))
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        LegendDot("Stable region (0 ≤ g₁g₂ ≤ 1)", colors.success)
        LegendDot("(${fmtOpt(result.g1, 2)}, ${fmtOpt(result.g2, 2)})", statusColor)
      }
    }
  }
}

@Composable
internal fun LaserResonatorControls(params: LaserResonatorParams, controller: LaserResonatorController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Cavity length L", "${fmtOpt(params.cavityLengthCm, 0)} cm", params.cavityLengthCm.toFloat(), 5f..200f, { controller.setLength(it.toDouble()) }, "o73_length_slider")
    OpticsSliderControl("Mirror radius R₁", "${fmtOpt(params.radius1Cm, 0)} cm", params.radius1Cm.toFloat(), 10f..500f, { controller.setR1(it.toDouble()) }, "o73_r1_slider")
    OpticsSliderControl("Mirror radius R₂", "${fmtOpt(params.radius2Cm, 0)} cm", params.radius2Cm.toFloat(), 10f..500f, { controller.setR2(it.toDouble()) }, "o73_r2_slider")
    OpticsSliderControl("Reflectivity R", "${fmtOpt(params.mirrorReflectivity * 100.0, 1)}%", (params.mirrorReflectivity * 100.0).toFloat(), 50f..99.5f, { controller.setReflectivity(it.toDouble() / 100.0) }, "o73_reflectivity_slider")
  }
}

// ==================== O75: Gaussian Beams ====================
@Composable
internal fun GaussianBeamStage(
  params: GaussianBeamParams,
  result: GaussianBeamResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val beamColor = wavelengthToRgbColor(params.wavelengthNm.coerceIn(380.0, 750.0))

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o75_gaussian_beam_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(215.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Gaussian TEM00 beam envelope, Rayleigh range ${fmtOpt(result.rayleighRangeM, 2)} m, w(z)=${fmtOpt(result.beamRadiusAtZMm, 2)} mm."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 18f
        val plotW = size.width - pad * 2f
        val cy = size.height * 0.5f
        val maxScaleY = size.height * 0.40f
        val maxRatioW = 3.2f

        fun toX(u: Float) = pad + ((u + 3.0f) / 6.0f) * plotW
        val upper = Path()
        val lower = Path()
        val fill = Path()
        result.envelopeSamples.forEachIndexed { idx, (u, wRatio) ->
          val x = toX(u.toFloat())
          val dy = (wRatio.toFloat() / maxRatioW) * maxScaleY
          if (idx == 0) {
            upper.moveTo(x, cy - dy)
            lower.moveTo(x, cy + dy)
            fill.moveTo(x, cy - dy)
          } else {
            upper.lineTo(x, cy - dy)
            lower.lineTo(x, cy + dy)
            fill.lineTo(x, cy - dy)
          }
        }
        result.envelopeSamples.asReversed().forEach { (u, wRatio) ->
          val x = toX(u.toFloat())
          val dy = (wRatio.toFloat() / maxRatioW) * maxScaleY
          fill.lineTo(x, cy + dy)
        }
        fill.close()
        drawPath(fill, beamColor.copy(alpha = 0.22f))
        drawPath(upper, beamColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
        drawPath(lower, beamColor, style = Stroke(width = 3f, cap = StrokeCap.Round))

        // Optical axis & ±z_R Rayleigh markers
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
        drawLine(colors.textMuted, Offset(pad, cy), Offset(size.width - pad, cy), 1.3f, pathEffect = dash)
        drawLine(colors.info, Offset(toX(-1f), 16f), Offset(toX(-1f), size.height - 16f), 1.6f, pathEffect = dash)
        drawLine(colors.info, Offset(toX(1f), 16f), Offset(toX(1f), size.height - 16f), 1.6f, pathEffect = dash)

        // Probe line at z / z_R
        val probeU = (params.probePositionM / result.rayleighRangeM).toFloat().coerceIn(-3f, 3f)
        val probeX = toX(probeU)
        val probeDy = (kotlin.math.sqrt(1f + probeU * probeU) / maxRatioW) * maxScaleY
        drawLine(colors.warning, Offset(probeX, cy - probeDy), Offset(probeX, cy + probeDy), 2.8f)
        drawCircle(colors.warning, 5.5f, Offset(probeX, cy - probeDy))
        drawCircle(colors.warning, 5.5f, Offset(probeX, cy + probeDy))
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        LegendDot("w(z) envelope", beamColor)
        LegendDot("±z_R = ±${fmtOpt(result.rayleighRangeM, 2)} m", colors.info)
        LegendDot("Probe z = ${fmtOpt(params.probePositionM, 1)} m", colors.warning)
      }
    }
  }
}

@Composable
internal fun GaussianBeamControls(params: GaussianBeamParams, controller: GaussianBeamController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Waist radius w₀", "${fmtOpt(params.waistRadiusMm, 2)} mm", params.waistRadiusMm.toFloat(), 0.05f..5.0f, { controller.setWaist(it.toDouble()) }, "o75_waist_slider")
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..1550f, { controller.setWavelength(it.toDouble()) }, "o75_wavelength_slider")
    OpticsSliderControl("Probe position z", "${fmtOpt(params.probePositionM, 2)} m", params.probePositionM.toFloat(), -8f..8f, { controller.setProbeZ(it.toDouble()) }, "o75_probe_slider")
  }
}

// ==================== O76: Beam Divergence ====================
@Composable
internal fun BeamDivergenceStage(
  params: BeamDivergenceParams,
  result: BeamDivergenceResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val beamColor = wavelengthToRgbColor(params.wavelengthNm.coerceIn(380.0, 750.0))

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o76_divergence_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(205.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Beam divergence cone, half-angle ${fmtOpt(result.halfAngleMrad, 2)} mrad, spot diameter ${fmtOpt(result.spotDiameterAtRangeCm, 1)} cm at ${fmtOpt(params.targetRangeM, 0)} m."
          },
      ) {
        drawOpticalGrid(gridColor)
        val cy = size.height * 0.5f
        val startX = 28f
        val endX = size.width * 0.72f
        val coneHalfEnd = (16f + (result.halfAngleMrad / 8.0).coerceIn(0.0, 1.0).toFloat() * (size.height * 0.34f))
        val waistHalf = (6f + (params.waistRadiusMm / 25.0).toFloat() * 14f)

        val cone = Path().apply {
          moveTo(startX, cy - waistHalf)
          lineTo(endX, cy - coneHalfEnd)
          lineTo(endX, cy + coneHalfEnd)
          lineTo(startX, cy + waistHalf)
          close()
        }
        drawPath(cone, beamColor.copy(alpha = 0.24f))
        drawLine(beamColor, Offset(startX, cy - waistHalf), Offset(endX, cy - coneHalfEnd), 2.8f)
        drawLine(beamColor, Offset(startX, cy + waistHalf), Offset(endX, cy + coneHalfEnd), 2.8f)

        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
        drawLine(colors.textMuted, Offset(startX, cy), Offset(endX, cy), 1.3f, pathEffect = dash)

        // Remote spot cross-section comparison circle
        val spotCenter = Offset(size.width * 0.86f, cy)
        val spotR = coneHalfEnd.coerceIn(10f, size.height * 0.38f)
        drawCircle(beamColor.copy(alpha = 0.28f), radius = spotR, center = spotCenter)
        drawCircle(beamColor, radius = spotR, center = spotCenter, style = Stroke(2.6f))
        drawCircle(colors.warning, radius = waistHalf.coerceAtMost(spotR), center = spotCenter, style = Stroke(1.8f))
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        LegendDot("Spot Ø = ${fmtOpt(result.spotDiameterAtRangeCm, 1)} cm", beamColor)
        LegendDot("Waist w₀", colors.warning)
        LegendDot("θ = ${fmtOpt(result.halfAngleMrad, 2)} mrad", colors.info)
      }
    }
  }
}

@Composable
internal fun BeamDivergenceControls(params: BeamDivergenceParams, controller: BeamDivergenceController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Waist radius w₀", "${fmtOpt(params.waistRadiusMm, 2)} mm", params.waistRadiusMm.toFloat(), 0.05f..25.0f, { controller.setWaist(it.toDouble()) }, "o76_waist_slider")
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 380f..1550f, { controller.setWavelength(it.toDouble()) }, "o76_wavelength_slider")
    OpticsSliderControl("Beam quality M²", fmtOpt(params.mSquared, 2), params.mSquared.toFloat(), 1.0f..5.0f, { controller.setMSquared(it.toDouble()) }, "o76_msquared_slider")
    OpticsSliderControl("Target range", "${fmtOpt(params.targetRangeM, 0)} m", params.targetRangeM.toFloat(), 1f..2000f, { controller.setRange(it.toDouble()) }, "o76_range_slider")
  }
}
