package com.example.ui.optics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.physics.optics.AbcdSystemParams
import com.example.physics.optics.AbcdSystemResult
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens

/**
 * Interactive **O38 — Optical Systems & 2×2 ABCD Ray-Transfer Matrix** lab stage.
 */
@Composable
internal fun AbcdMatrixStage(
  result: AbcdSystemResult,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val opticsAccent = colors.branches.accentFor(LabBranchId.OPTICS)
  val gridColor = colors.divider.copy(alpha = 0.45f)
  val dash = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o38_abcd_content",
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
            contentDescription = "ABCD matrix two-lens cascade ray trace with determinant ${fmtOpt(result.determinant, 4)}."
          },
      ) {
        drawOpticalGrid(gridColor)
        val axisY = size.height * 0.50f
        val maxX = result.primaryRayPath.last().xM.coerceAtLeast(0.5)
        val maxAbsY = maxOf(
          result.primaryRayPath.maxOf { kotlin.math.abs(it.yMm) },
          result.parallelRayPath.maxOf { kotlin.math.abs(it.yMm) },
          24.0,
        ) * 1.25

        val padX = 24f
        val scaleX = (size.width - 2f * padX) / maxX.toFloat()
        val scaleY = (size.height * 0.42f) / maxAbsY.toFloat()

        fun toPt(xM: Double, yMm: Double): Offset =
          Offset(padX + (xM * scaleX).toFloat(), (axisY - (yMm * scaleY).toFloat()).coerceIn(10f, size.height - 10f))

        drawLine(colors.borderFocused, Offset(12f, axisY), Offset(size.width - 12f, axisY), 1.6f)

        // Draw Lens 1 and Lens 2 planes.
        val l1X = padX + (result.primaryRayPath[1].xM * scaleX).toFloat()
        val l2X = padX + (result.primaryRayPath[2].xM * scaleX).toFloat()
        drawLine(colors.info, Offset(l1X, axisY - size.height * 0.39f), Offset(l1X, axisY + size.height * 0.39f), 5f, cap = StrokeCap.Round)
        drawLine(opticsAccent, Offset(l2X, axisY - size.height * 0.39f), Offset(l2X, axisY + size.height * 0.39f), 5f, cap = StrokeCap.Round)

        // Reference parallel ray (dashed).
        for (i in 0 until result.parallelRayPath.lastIndex) {
          val a = result.parallelRayPath[i]
          val b = result.parallelRayPath[i + 1]
          drawLine(colors.success, toPt(a.xM, a.yMm), toPt(b.xM, b.yMm), strokeWidth = 2.2f, pathEffect = dash)
        }
        // User-configured primary ray (solid).
        for (i in 0 until result.primaryRayPath.lastIndex) {
          val a = result.primaryRayPath[i]
          val b = result.primaryRayPath[i + 1]
          drawLine(colors.warning, toPt(a.xM, a.yMm), toPt(b.xM, b.yMm), strokeWidth = 3.0f, cap = StrokeCap.Round)
        }
      }

      // Live 2x2 matrix card.
      Surface(
        color = colors.surfaceElevated,
        shape = LabTokens.shapes.control,
        border = BorderStroke(LabTokens.shapes.borderWidth, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(LabTokens.spacing.xs),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("M =", style = LabTokens.typography.equation, color = opticsAccent)
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(fmtOpt(result.systemMatrix.a, 3), style = LabTokens.typography.telemetryCompact, color = colors.textPrimary)
            Text("${fmtOpt(result.systemMatrix.c, 3)} m⁻¹", style = LabTokens.typography.telemetryCompact, color = colors.textPrimary)
          }
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${fmtOpt(result.systemMatrix.b, 3)} m", style = LabTokens.typography.telemetryCompact, color = colors.textPrimary)
            Text(fmtOpt(result.systemMatrix.d, 3), style = LabTokens.typography.telemetryCompact, color = colors.textPrimary)
          }
          Text("det = ${fmtOpt(result.determinant, 4)}", style = LabTokens.typography.microLabel, color = colors.success)
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm)) {
        LegendDot("Lens 1", colors.info)
        LegendDot("Lens 2", opticsAccent)
        LegendDot("Primary ray", colors.warning)
        LegendDot("Parallel ref", colors.success)
      }
    }
  }
}

@Composable
internal fun AbcdMatrixControls(
  params: AbcdSystemParams,
  controller: AbcdMatrixController,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Focal f₁", "${fmtOpt(params.focal1M * 100.0, 0)} cm", params.focal1M.toFloat(), -1.2f..1.2f, { controller.setFocal1(it.toDouble()) }, "o38_f1_slider")
    OpticsSliderControl("Focal f₂", "${fmtOpt(params.focal2M * 100.0, 0)} cm", params.focal2M.toFloat(), -1.2f..1.2f, { controller.setFocal2(it.toDouble()) }, "o38_f2_slider")
    OpticsSliderControl("Gap d", "${fmtOpt(params.gapDistanceM * 100.0, 0)} cm", params.gapDistanceM.toFloat(), 0.05f..1.0f, { controller.setGap(it.toDouble()) }, "o38_gap_slider")
    OpticsSliderControl("Input y₀", "${fmtOpt(params.inputHeightMm, 1)} mm", params.inputHeightMm.toFloat(), -24f..24f, { controller.setInputHeight(it.toDouble()) }, "o38_y0_slider")
    OpticsSliderControl("Input θ₀", "${fmtOpt(params.inputAngleDeg, 1)}°", params.inputAngleDeg.toFloat(), -6f..6f, { controller.setInputAngle(it.toDouble()) }, "o38_theta0_slider")
  }
}
