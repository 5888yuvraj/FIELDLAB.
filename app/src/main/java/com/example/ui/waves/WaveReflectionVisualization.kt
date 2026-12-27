package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.WaveReflectionBoundary
import com.example.physics.waves.WaveReflectionViewMode
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.max

/**
 * Interactive boundary-reflection canvas illustrating:
 * - Incident wave (`LabCyan` dashed), reflected wave (`LabCoral` when inverted / `LabAmberSoft` when upright),
 *   optional transmitted wave (`LabViolet`), and bold `LabEmerald` resultant.
 * - Rigid fixed anchor (`y = 0`), sliding massless ring on a rod (`∂y/∂x = 0`), or 1D string impedance junction.
 * - Node/antinode markers in standing-wave view.
 */
@Composable
fun WaveReflectionCanvasCard(
  controller: WaveReflectionController,
  uiState: WaveReflectionUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w28_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val incPath = remember { Path() }
  val refPath = remember { Path() }
  val transPath = remember { Path() }
  val resPath = remember { Path() }

  val refColor = if (uiState.isPhaseInverted) LabCoral else LabAmberSoft
  val titleText = when {
    uiState.viewMode == WaveReflectionViewMode.STANDING_WAVE -> stringResource(R.string.w28_title_standing)
    uiState.boundary == WaveReflectionBoundary.FIXED -> stringResource(R.string.w28_title_fixed)
    uiState.boundary == WaveReflectionBoundary.FREE -> stringResource(R.string.w28_title_free)
    else -> stringResource(R.string.w28_title_junction)
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w28_canvas_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = titleText,
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = LabSurfaceElevated,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          val badge = if (uiState.viewMode == WaveReflectionViewMode.PULSE) {
            "${uiState.stage.label} · ${if (uiState.isPhaseInverted) "π Inv." else if (uiState.reflectionCoefficient == 0.0) "No Refl." else "0° Upright"}"
          } else {
            if (uiState.boundary == WaveReflectionBoundary.FIXED) "Node at x_B" else if (uiState.boundary == WaveReflectionBoundary.FREE) "Antinode at x_B" else "Partial SW"
          }
          Text(
            text = badge,
            style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
            color = if (uiState.isPhaseInverted) LabCoral else LabEmerald,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W28LegendDot(LabCyan, "Incident")
        W28LegendDot(refColor, if (uiState.isPhaseInverted) "Reflected (−)" else "Reflected (+)")
        if (uiState.boundary == WaveReflectionBoundary.IMPEDANCE_JUNCTION) {
          W28LegendDot(LabViolet, "Transmitted")
        }
        W28LegendDot(LabEmerald, "Resultant")
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(220.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w28_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val p = controller.engine.parameters
        val isJunction = p.boundary == WaveReflectionBoundary.IMPEDANCE_JUNCTION
        val xStart = WaveReflectionControlRanges.DOMAIN_START_M
        val xEnd = if (isJunction) WaveReflectionControlRanges.TRANSMITTED_END_M else p.boundaryXM + 0.4
        val xSpan = xEnd - xStart
        val boundaryPx = (((p.boundaryXM - xStart) / xSpan) * size.width).toFloat()
        val midY = size.height * 0.5f
        val halfH = size.height * 0.37f
        val maxScale = max(p.incidentAmplitudeM * 2.0, 0.8)

        // Subtle medium-2 shading for impedance junction
        if (isJunction) {
          val heavier = p.density2KgPerM > p.density1KgPerM
          drawRect(
            color = if (heavier) LabViolet.copy(alpha = 0.08f) else LabCyan.copy(alpha = 0.05f),
            topLeft = Offset(boundaryPx, 0f),
            size = Size(size.width - boundaryPx, size.height),
          )
        }

        // Spatial grid + equilibrium line
        for (m in 2 until 16 step 2) {
          if (m < xEnd) {
            val gx = (((m - xStart) / xSpan) * size.width).toFloat()
            drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
          }
        }
        drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.2f, pathEffect = dash)

        // Compute curves in Medium 1 [0, x_B]
        val samples1 = 120
        incPath.reset(); refPath.reset(); resPath.reset()
        for (i in 0..samples1) {
          val xm = xStart + (p.boundaryXM - xStart) * (i.toDouble() / samples1)
          val s = controller.engine.evaluate(xm)
          val px = (((xm - xStart) / xSpan) * size.width).toFloat()
          val yi = midY - ((s.incidentM / maxScale).coerceIn(-1.18, 1.18) * halfH).toFloat()
          val yr = midY - ((s.reflectedM / maxScale).coerceIn(-1.18, 1.18) * halfH).toFloat()
          val yt = midY - ((s.resultantM / maxScale).coerceIn(-1.18, 1.18) * halfH).toFloat()
          if (i == 0) {
            incPath.moveTo(px, yi); refPath.moveTo(px, yr); resPath.moveTo(px, yt)
          } else {
            incPath.lineTo(px, yi); refPath.lineTo(px, yr); resPath.lineTo(px, yt)
          }
        }
        drawPath(incPath, LabCyan.copy(alpha = 0.72f), style = Stroke(width = 1.8f, pathEffect = dash))
        drawPath(refPath, refColor.copy(alpha = 0.80f), style = Stroke(width = 1.9f, pathEffect = dash))
        drawPath(resPath, LabEmerald, style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Transmitted curve in Medium 2 (x_B, xEnd]
        if (isJunction) {
          val samples2 = 70
          transPath.reset()
          for (i in 0..samples2) {
            val xm = p.boundaryXM + (xEnd - p.boundaryXM) * (i.toDouble() / samples2)
            val s = controller.engine.evaluate(xm + 1e-6)
            val px = (((xm - xStart) / xSpan) * size.width).toFloat()
            val ytr = midY - ((s.transmittedM / maxScale).coerceIn(-1.18, 1.18) * halfH).toFloat()
            if (i == 0) transPath.moveTo(px, ytr) else transPath.lineTo(px, ytr)
          }
          val thickness = if (p.density2KgPerM > p.density1KgPerM) 4.2f else 2.2f
          drawPath(transPath, LabViolet, style = Stroke(width = thickness, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        // Standing-wave node & antinode markers
        if (p.viewMode == WaveReflectionViewMode.STANDING_WAVE && p.boundary != WaveReflectionBoundary.IMPEDANCE_JUNCTION) {
          val (nodes, antis) = controller.engine.standingWaveNodesAndAntinodes()
          nodes.forEach { nx ->
            val px = (((nx - xStart) / xSpan) * size.width).toFloat()
            drawCircle(LabCoral, radius = 4.6f, center = Offset(px, midY))
          }
          antis.forEach { ax ->
            val px = (((ax - xStart) / xSpan) * size.width).toFloat()
            drawLine(LabEmerald.copy(alpha = 0.4f), Offset(px, midY - 12f), Offset(px, midY + 12f), strokeWidth = 1.6f)
          }
        }

        // Boundary geometry visual (Fixed anchor wall vs Free sliding ring vs Junction)
        val bDisp = controller.engine.evaluate(p.boundaryXM).resultantM
        val bY = midY - ((bDisp / maxScale).coerceIn(-1.18, 1.18) * halfH).toFloat()
        when (p.boundary) {
          WaveReflectionBoundary.FIXED -> {
            drawLine(LabTextPrimary, Offset(boundaryPx, 12f), Offset(boundaryPx, size.height - 12f), strokeWidth = 3.2f)
            var hy = 18f
            while (hy < size.height - 14f) {
              drawLine(LabTextMuted.copy(alpha = 0.6f), Offset(boundaryPx, hy), Offset(boundaryPx + 10f, hy + 8f), strokeWidth = 1.4f)
              hy += 14f
            }
            drawCircle(LabCoral, radius = 5.8f, center = Offset(boundaryPx, midY))
          }
          WaveReflectionBoundary.FREE -> {
            drawLine(LabTextSecondary.copy(alpha = 0.7f), Offset(boundaryPx, 12f), Offset(boundaryPx, size.height - 12f), strokeWidth = 3.0f)
            // Sliding frictionless ring centered at bY
            drawCircle(LabCanvasBg, radius = 7.2f, center = Offset(boundaryPx, bY))
            drawCircle(LabAmberSoft, radius = 7.2f, center = Offset(boundaryPx, bY), style = Stroke(width = 2.6f))
          }
          WaveReflectionBoundary.IMPEDANCE_JUNCTION -> {
            drawLine(LabViolet.copy(alpha = 0.75f), Offset(boundaryPx, 8f), Offset(boundaryPx, size.height - 8f), strokeWidth = 1.8f, pathEffect = dash)
            drawCircle(LabViolet, radius = 5.5f, center = Offset(boundaryPx, bY))
          }
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = when (uiState.boundary) {
            WaveReflectionBoundary.FIXED -> "BC: y(x_B,t) = 0"
            WaveReflectionBoundary.FREE -> String.format(Locale.US, "BC: ∂y/∂x(x_B) = %+.2f (≈0)", uiState.boundarySlope)
            WaveReflectionBoundary.IMPEDANCE_JUNCTION -> String.format(Locale.US, "BC: y₁=y₂ (%+.2f m)", uiState.boundaryDisplacementM)
          },
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
        Text(
          text = String.format(Locale.US, "t = %.2f s", uiState.timeSeconds),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      }
    }
  }
}

@Composable
private fun W28LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}
