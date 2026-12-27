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
import com.example.physics.waves.WaveEquationBoundary
import com.example.physics.waves.WaveEquationSnapshot
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Primary 1D wave-equation displacement canvas displaying initial profile, exact analytical
 * overlay, finite-difference numerical curve, discrete grid points, and boundary markers.
 */
@Composable
fun WaveEquationCanvasCard(
  controller: WaveEquationController,
  snapshot: WaveEquationSnapshot,
  boundary: WaveEquationBoundary,
  domainLengthM: Double,
  amplitudeScaleM: Double,
  courantNumber: Double,
  isCflStable: Boolean,
  showAnalyticalOverlay: Boolean,
  showGridPoints: Boolean,
  showInitialProfile: Boolean,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w23_main_canvas)
  val initPath = remember { Path() }
  val exactPath = remember { Path() }
  val numPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, if (isCflStable) LabBorderSubtle else LabDanger.copy(alpha = 0.7f)),
    modifier = modifier.fillMaxWidth().testTag("w23_main_card"),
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
          text = stringResource(R.string.w23_section_profile),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = if (isCflStable) LabSurfaceElevated else LabDanger.copy(alpha = 0.16f),
          border = BorderStroke(1.dp, if (isCflStable) LabEmerald.copy(alpha = 0.6f) else LabDanger),
          modifier = Modifier.testTag("w23_cfl_badge"),
        ) {
          Text(
            text = String.format(
              Locale.US,
              if (isCflStable) "CFL r = %.2f ✓" else "CFL r = %.2f UNSTABLE",
              courantNumber,
            ),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = if (isCflStable) LabEmerald else LabDanger,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W23LegendDot(LabCyan, stringResource(R.string.w23_legend_numerical))
        if (showAnalyticalOverlay && snapshot.analyticalDisplacementM != null) {
          W23LegendDot(LabEmerald, stringResource(R.string.w23_legend_analytical))
        }
        if (showInitialProfile) {
          W23LegendDot(LabTextMuted, stringResource(R.string.w23_legend_initial))
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(215.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w23_main_canvas"),
      ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.canvasTick.longValue
        val snap = controller.engine.snapshot()
        val midY = size.height * 0.52f
        val halfH = size.height * 0.36f
        val yScale = max(amplitudeScaleM, 0.5)
        val n = snap.positionsM.size
        val denom = domainLengthM.coerceAtLeast(1e-6)

        // Background spatial grid
        for (m in 1 until 8) {
          val gx = (m / 8.0 * size.width).toFloat()
          drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
        }
        drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.2f, pathEffect = dashEffect)

        // Boundary-condition indicators at x = 0 and x = L
        val bcColor = if (boundary == WaveEquationBoundary.FIXED) LabCoral else LabAmberSoft
        drawLine(
          bcColor.copy(alpha = 0.7f),
          Offset(2f, 10f),
          Offset(2f, size.height - 10f),
          strokeWidth = if (boundary == WaveEquationBoundary.FIXED) 3f else 1.8f,
          pathEffect = if (boundary == WaveEquationBoundary.PERIODIC) dashEffect else null,
        )
        drawLine(
          bcColor.copy(alpha = 0.7f),
          Offset(size.width - 2f, 10f),
          Offset(size.width - 2f, size.height - 10f),
          strokeWidth = if (boundary == WaveEquationBoundary.FIXED) 3f else 1.8f,
          pathEffect = if (boundary == WaveEquationBoundary.PERIODIC) dashEffect else null,
        )

        if (n >= 2) {
          // Initial profile u(x, 0)
          if (showInitialProfile) {
            initPath.reset()
            for (i in 0 until n) {
              val px = ((snap.positionsM[i] / denom) * size.width).toFloat()
              val py = midY - ((snap.initialProfileM[i] / yScale).coerceIn(-1.25, 1.25) * halfH).toFloat()
              if (i == 0) initPath.moveTo(px, py) else initPath.lineTo(px, py)
            }
            drawPath(initPath, LabTextMuted.copy(alpha = 0.55f), style = Stroke(width = 1.6f, pathEffect = dashEffect))
          }

          // Exact analytical overlay u_exact(x, t)
          val exact = snap.analyticalDisplacementM
          if (showAnalyticalOverlay && exact != null) {
            exactPath.reset()
            for (i in 0 until n) {
              val px = ((snap.positionsM[i] / denom) * size.width).toFloat()
              val py = midY - ((exact[i] / yScale).coerceIn(-1.25, 1.25) * halfH).toFloat()
              if (i == 0) exactPath.moveTo(px, py) else exactPath.lineTo(px, py)
            }
            drawPath(exactPath, LabEmerald, style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
          }

          // Finite-difference numerical profile u_num(x_i, t)
          numPath.reset()
          for (i in 0 until n) {
            val px = ((snap.positionsM[i] / denom) * size.width).toFloat()
            val py = midY - ((snap.numericalDisplacementM[i] / yScale).coerceIn(-1.25, 1.25) * halfH).toFloat()
            if (i == 0) numPath.moveTo(px, py) else numPath.lineTo(px, py)
          }
          drawPath(numPath, LabCyan, style = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))

          // Discrete finite-difference grid points
          if (showGridPoints) {
            val step = if (n > 90) 2 else 1
            for (i in 0 until n step step) {
              val px = ((snap.positionsM[i] / denom) * size.width).toFloat()
              val py = midY - ((snap.numericalDisplacementM[i] / yScale).coerceIn(-1.25, 1.25) * halfH).toFloat()
              drawCircle(LabCyan.copy(alpha = 0.9f), radius = if (n <= 40) 3.4f else 2.2f, center = Offset(px, py))
            }
          }

          // Fixed-end pin caps
          if (boundary == WaveEquationBoundary.FIXED) {
            drawCircle(LabCoral, radius = 4.8f, center = Offset(3f, midY))
            drawCircle(LabCoral, radius = 4.8f, center = Offset(size.width - 3f, midY))
          }
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("x = 0 m", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabTextSecondary)
        Text(
          text = if (boundary == WaveEquationBoundary.FIXED) {
            stringResource(R.string.w23_bc_note_fixed)
          } else {
            stringResource(R.string.w23_bc_note_periodic)
          },
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
        Text(String.format(Locale.US, "L = %.0f m", domainLengthM), style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabTextSecondary)
      }
    }
  }
}

/** Compact error plot displaying `u_num(x_i, t) − u_exact(x_i, t)` when an exact reference exists. */
@Composable
fun WaveEquationErrorCard(
  snapshot: WaveEquationSnapshot,
  domainLengthM: Double,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w23_error_canvas)
  val errPath = remember { Path() }
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w23_error_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.w23_section_error),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = if (snapshot.errorMetrics.hasReference) {
            String.format(Locale.US, "RMSE = %.4f m  ·  max = %.4f m", snapshot.errorMetrics.rmseM, snapshot.errorMetrics.maxAbsErrorM)
          } else {
            stringResource(R.string.w23_error_unavailable)
          },
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = if (snapshot.errorMetrics.hasReference) LabAmberSoft else LabTextMuted,
        )
      }

      if (snapshot.errorMetrics.hasReference && snapshot.errorM != null) {
        Canvas(
          modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(LabCanvasBg)
            .semantics { contentDescription = contentDesc }
            .testTag("w23_error_canvas"),
        ) {
          val midY = size.height * 0.5f
          val halfH = size.height * 0.38f
          val errs = snapshot.errorM
          val pos = snapshot.positionsM
          val scale = max(snapshot.errorMetrics.maxAbsErrorM * 1.15, 0.005)
          val denom = domainLengthM.coerceAtLeast(1e-6)

          drawLine(GridMajorColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.1f, pathEffect = dash)
          if (errs.size >= 2) {
            errPath.reset()
            for (i in errs.indices) {
              val px = ((pos[i] / denom) * size.width).toFloat()
              val py = midY - ((errs[i] / scale).coerceIn(-1.1, 1.1) * halfH).toFloat()
              if (i == 0) errPath.moveTo(px, py) else errPath.lineTo(px, py)
            }
            drawPath(errPath, LabAmberSoft, style = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round))
          }
        }
        Text(
          text = if (abs(snapshot.errorMetrics.maxAbsErrorM) < 1e-6) {
            stringResource(R.string.w23_error_exact_note)
          } else {
            stringResource(R.string.w23_error_dispersion_note)
          },
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = LabTextMuted,
        )
      } else {
        Text(
          text = stringResource(R.string.w23_error_mismatch_note),
          style = MaterialTheme.typography.bodySmall,
          color = LabTextSecondary,
        )
      }
    }
  }
}

@Composable
private fun W23LegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextSecondary)
  }
}
