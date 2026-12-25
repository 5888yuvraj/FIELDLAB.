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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.wavepropagation.WaveBoundaryConditions
import com.example.physics.wavepropagation.WaveEndCondition
import com.example.physics.wavepropagation.WaveModeClassification
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabCyanContainer
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.max

/**
 * Interactive standing-wave visualization displaying the live string displacement from
 * [WaveEquationEngine], the static standing-wave envelope, permanent spatial nodes, spatial
 * antinode locations, and boundary-specific fixed walls vs free slide-rail rings.
 */
@Composable
fun WaveStandingModeCanvasCard(
  controller: WaveStandingModesController,
  uiState: WaveStandingUiState,
  modifier: Modifier = Modifier,
) {
  val stringPath = remember { Path() }
  val envTopPath = remember { Path() }
  val envBotPath = remember { Path() }
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val envDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 6f), 0f) }
  val contentDesc = stringResource(R.string.cd_standing_canvas)
  val safeHalfScale = max(1e-6, uiState.effectiveHalfScaleMeters)
  val isZeroMode = uiState.modeSpec.classification == WaveModeClassification.RIGID_TRANSLATION

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabSurfaceElevated.copy(alpha = 0.65f))
          .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (isZeroMode) "Mode p = 0 · Rigid Translation" else "Standing Mode p = ${uiState.selectedModeNumber}",
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          modifier = Modifier.testTag("standing_canvas_title"),
        )
        Text(
          text = String.format(Locale.US, "t = %.3f s", uiState.simulationTime),
          style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
          color = LabViolet,
          modifier = Modifier.testTag("standing_time_readout"),
        )
      }

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .background(LabCanvasBg),
      ) {
        Canvas(
          modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .semantics { contentDescription = contentDesc }
            .testTag("standing_mode_canvas"),
        ) {
          @Suppress("UNUSED_EXPRESSION")
          controller.canvasTick.longValue

          controller.syncRenderBuffer()
          val buf = controller.renderDisplacementBuffer
          val env = controller.renderEnvelopeBuffer
          val n = buf.size
          if (n < 2) return@Canvas

          val w = size.width
          val h = size.height
          val wallWidth = 14.dp.toPx()
          val leftX = wallWidth
          val rightX = w - wallWidth
          val spanX = max(1f, rightX - leftX)
          val eqY = h * 0.50f
          val halfPlotH = h * 0.36f

          // Subtle lab grid
          val minorStep = 24.dp.toPx()
          val majorStep = 72.dp.toPx()
          var gx = minorStep
          while (gx < w) {
            drawLine(GridMinorColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            gx += minorStep
          }
          var gy = minorStep
          while (gy < h) {
            drawLine(GridMinorColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            gy += minorStep
          }
          gx = majorStep
          while (gx < w) {
            drawLine(GridMajorColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            gx += majorStep
          }

          val bc = uiState.boundaryConditions
          val leftIsFree = bc.left == WaveEndCondition.FREE
          val rightIsFree = bc.right == WaveEndCondition.FREE
          if (leftIsFree) drawStandingFreeRail(leftX, h) else drawStandingWall(0f, wallWidth, h, isLeft = true)
          if (rightIsFree) drawStandingFreeRail(rightX, h) else drawStandingWall(rightX, wallWidth, h, isLeft = false)

          // Equilibrium line (u = 0)
          drawLine(
            color = LabTextSecondary.copy(alpha = 0.5f),
            start = Offset(leftX, eqY),
            end = Offset(rightX, eqY),
            strokeWidth = 1.2.dp.toPx(),
            pathEffect = dashEffect,
          )

          fun mapY(uVal: Double): Float = if (uVal.isFinite()) {
            eqY - (uVal / safeHalfScale).coerceIn(-1.12, 1.12).toFloat() * halfPlotH
          } else {
            eqY
          }

          val stride = max(1, (n - 1) / max(1, spanX.toInt()))
          val invSeg = 1f / (n - 1).toFloat()

          // Standing-wave envelope (for oscillatory modes only)
          if (!isZeroMode) {
            envTopPath.reset()
            envBotPath.reset()
            envTopPath.moveTo(leftX, mapY(env[0]))
            envBotPath.moveTo(leftX, mapY(-env[0]))
            var k = stride
            while (k < n - 1) {
              val px = leftX + (k * invSeg) * spanX
              envTopPath.lineTo(px, mapY(env[k]))
              envBotPath.lineTo(px, mapY(-env[k]))
              k += stride
            }
            envTopPath.lineTo(rightX, mapY(env[n - 1]))
            envBotPath.lineTo(rightX, mapY(-env[n - 1]))
            drawPath(
              path = envTopPath,
              color = LabViolet.copy(alpha = 0.38f),
              style = Stroke(width = 1.2.dp.toPx(), pathEffect = envDashEffect),
            )
            drawPath(
              path = envBotPath,
              color = LabViolet.copy(alpha = 0.38f),
              style = Stroke(width = 1.2.dp.toPx(), pathEffect = envDashEffect),
            )
          }

          // Live string profile from actual WaveEquationEngine
          val leftY = if (leftIsFree) mapY(buf[0]) else eqY
          val rightY = if (rightIsFree) mapY(buf[n - 1]) else eqY
          stringPath.reset()
          stringPath.moveTo(leftX, leftY)
          var i = stride
          while (i < n - 1) {
            stringPath.lineTo(leftX + (i * invSeg) * spanX, mapY(buf[i]))
            i += stride
          }
          stringPath.lineTo(rightX, rightY)

          drawPath(
            path = stringPath,
            color = LabViolet.copy(alpha = 0.25f),
            style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
          drawPath(
            path = stringPath,
            color = LabViolet,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
          )

          // Permanent spatial nodes (hollow coral rings on equilibrium line) & antinodes (cyan ticks)
          val invLen = 1f / max(1e-6, uiState.lengthMeters).toFloat()
          for (node in uiState.modeSpec.nodes) {
            val nx = leftX + (node.positionMeters.toFloat() * invLen).coerceIn(0f, 1f) * spanX
            drawCircle(LabCanvasBg, radius = 4.2.dp.toPx(), center = Offset(nx, eqY))
            drawCircle(LabCoral, radius = 4.2.dp.toPx(), center = Offset(nx, eqY), style = Stroke(width = 1.8.dp.toPx()))
          }
          for (anti in uiState.modeSpec.antinodes) {
            val ax = leftX + (anti.positionMeters.toFloat() * invLen).coerceIn(0f, 1f) * spanX
            val idx = anti.nearestGridIndex.coerceIn(0, n - 1)
            val envAmp = env[idx]
            val topY = mapY(envAmp)
            val botY = mapY(-envAmp)
            drawLine(LabCyan.copy(alpha = 0.45f), Offset(ax, topY), Offset(ax, botY), strokeWidth = 1.dp.toPx(), pathEffect = envDashEffect)
            drawCircle(LabCyan, radius = 2.6.dp.toPx(), center = Offset(ax, topY))
            drawCircle(LabCyan, radius = 2.6.dp.toPx(), center = Offset(ax, botY))
          }

          // Endpoint markers
          if (leftIsFree) drawStandingFreeRing(Offset(leftX, leftY)) else {
            drawCircle(LabTextPrimary, radius = 4.dp.toPx(), center = Offset(leftX, eqY))
            drawCircle(LabViolet, radius = 2.dp.toPx(), center = Offset(leftX, eqY))
          }
          if (rightIsFree) drawStandingFreeRing(Offset(rightX, rightY)) else {
            drawCircle(LabTextPrimary, radius = 4.dp.toPx(), center = Offset(rightX, eqY))
            drawCircle(LabViolet, radius = 2.dp.toPx(), center = Offset(rightX, eqY))
          }
        }

        // Top compact legend
        Row(
          modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StandingLegendDot(LabCoral, "Nodes (${uiState.modeSpec.nodes.size})")
            StandingLegendDot(LabCyan, "Antinodes (${uiState.modeSpec.antinodes.size})")
          }
          Text(
            text = uiState.boundaryConditions.label,
            style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
            color = if (uiState.boundaryConditions == WaveBoundaryConditions.FIXED_FIXED) LabTextSecondary else LabAmber,
            modifier = Modifier.testTag("standing_canvas_boundary_badge"),
          )
        }

        // Bottom info
        Row(
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = if (isZeroMode) "RIGID TRANSLATION (ω₀ = 0)" else String.format(Locale.US, "f = %.2f Hz (cont %.2f)", uiState.modeSpec.discreteFrequencyHz, uiState.modeSpec.continuousFrequencyHz),
            style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
            color = if (isZeroMode) LabAmber else LabCyan,
          )
          Text(
            text = String.format(Locale.US, "Visual %.1f× (±%.3f m)", uiState.effectiveGainFactor, safeHalfScale),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabAmber,
          )
        }
      }
    }
  }
}

/**
 * Interactive harmonic spectrum and modal energy distribution panel powered strictly by
 * Stage 6P [com.example.physics.wavepropagation.WaveStandingModes].
 */
@Composable
fun WaveHarmonicSpectrumCard(
  uiState: WaveStandingUiState,
  onAnalyzeCurrentWave: () -> Unit,
  onSelectMode: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val analysis = uiState.latestAnalysis
  val spectrumDesc = stringResource(R.string.cd_standing_spectrum_graph)

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("standing_spectrum_card"),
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
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.standing_section_spectrum),
            style = MaterialTheme.typography.titleSmall,
            color = LabTextPrimary,
          )
          Text(
            text = "${uiState.totalAvailableModes} discrete modes (${uiState.boundaryConditions.label})",
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
        }
        Surface(
          onClick = onAnalyzeCurrentWave,
          shape = RoundedCornerShape(9.dp),
          color = LabCyanContainer,
          border = BorderStroke(1.dp, LabCyan),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("standing_analyze_button"),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          ) {
            Text(
              text = stringResource(R.string.standing_action_analyze),
              style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
              color = LabCyan,
            )
          }
        }
      }

      if (uiState.isAnalysisOutdated && analysis != null) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabAmber.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, LabAmber.copy(alpha = 0.7f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("standing_analysis_outdated_banner"),
        ) {
          Text(
            text = stringResource(R.string.standing_analysis_outdated),
            style = MaterialTheme.typography.bodySmall,
            color = LabAmber,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      // Bar chart of modal energy fraction (%) vs mode number p
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(104.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = spectrumDesc }
          .testTag("standing_spectrum_graph"),
      ) {
        val w = size.width
        val h = size.height
        val padX = 10.dp.toPx()
        val padTop = 10.dp.toPx()
        val padBot = 12.dp.toPx()
        val plotW = max(1f, w - 2f * padX)
        val plotH = max(1f, h - padTop - padBot)
        val baseY = padTop + plotH

        drawLine(LabTextSecondary.copy(alpha = 0.45f), Offset(padX, baseY), Offset(w - padX, baseY), strokeWidth = 1f)
        drawLine(GridMinorColor, Offset(padX, padTop), Offset(w - padX, padTop), strokeWidth = 1f)

        val specs = uiState.spectrumSpecs
        if (specs.isEmpty()) return@Canvas
        val slotW = plotW / specs.size.toFloat()
        val barW = max(6.dp.toPx(), slotW * 0.56f)

        specs.forEachIndexed { idx, spec ->
          val cx = padX + (idx + 0.5f) * slotW
          val pct = analysis?.entryForMode(spec.modeNumber)?.energyPercent ?: 0.0
          val frac = (pct / 100.0).coerceIn(0.0, 1.0).toFloat()
          val barH = max(2.dp.toPx(), frac * plotH)
          val color = when {
            spec.classification == WaveModeClassification.RIGID_TRANSLATION -> LabAmber
            spec.modeNumber == uiState.selectedModeNumber -> LabCyan
            else -> LabViolet.copy(alpha = 0.78f)
          }
          drawRect(
            color = if (analysis == null) LabBorderSubtle else color,
            topLeft = Offset(cx - barW * 0.5f, baseY - barH),
            size = Size(barW, barH),
          )
        }
      }

      if (analysis != null) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = String.format(Locale.US, "Captured at t=%.3f s • Dominant p=%d", analysis.capturedTimeSeconds, analysis.dominantModeNumber),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabCyan,
            modifier = Modifier.testTag("standing_analysis_summary"),
          )
          Text(
            text = String.format(Locale.US, "ΣE residual %.1e", analysis.relativeEnergyResidual),
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
        }
      } else {
        Text(
          text = stringResource(R.string.standing_analysis_prompt),
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
          color = LabTextSecondary,
        )
      }

      // Spectrum frequency & energy table
      Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
          Text("p", style = MonoReadoutStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.SemiBold), color = LabTextMuted, modifier = Modifier.weight(0.55f))
          Text("ω (rad/s)", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted, modifier = Modifier.weight(1.05f))
          Text("f (Hz)", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted, modifier = Modifier.weight(0.95f))
          Text("f_cont", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted, modifier = Modifier.weight(0.95f))
          Text("disp %", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted, modifier = Modifier.weight(0.85f))
          Text("E %", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted, modifier = Modifier.weight(0.85f))
        }
        val rowsToShow = uiState.spectrumSpecs.take(8)
        rowsToShow.forEach { spec ->
          val selected = spec.modeNumber == uiState.selectedModeNumber
          val isZero = spec.classification == WaveModeClassification.RIGID_TRANSLATION
          val ePct = analysis?.entryForMode(spec.modeNumber)?.energyPercent
          Surface(
            onClick = { onSelectMode(spec.modeNumber) },
            shape = RoundedCornerShape(6.dp),
            color = if (selected) LabCyanContainer.copy(alpha = 0.65f) else LabSurfaceElevated,
            border = BorderStroke(1.dp, if (selected) LabCyan.copy(alpha = 0.7f) else LabBorderSubtle.copy(alpha = 0.5f)),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("standing_spectrum_row_${spec.modeNumber}"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = if (isZero) "0*" else "${spec.modeNumber}",
                style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = if (isZero) LabAmber else if (selected) LabCyan else LabTextPrimary,
                modifier = Modifier.weight(0.55f),
              )
              Text(
                text = String.format(Locale.US, "%.2f", spec.discreteAngularFrequencyRadS),
                style = MonoReadoutStyle.copy(fontSize = 9.sp),
                color = LabTextPrimary,
                modifier = Modifier.weight(1.05f),
              )
              Text(
                text = String.format(Locale.US, "%.2f", spec.discreteFrequencyHz),
                style = MonoReadoutStyle.copy(fontSize = 9.sp),
                color = LabViolet,
                modifier = Modifier.weight(0.95f),
              )
              Text(
                text = if (isZero) "—" else String.format(Locale.US, "%.2f", spec.continuousFrequencyHz),
                style = MonoReadoutStyle.copy(fontSize = 9.sp),
                color = LabTextSecondary,
                modifier = Modifier.weight(0.95f),
              )
              Text(
                text = if (isZero) "trans" else String.format(Locale.US, "%+.2f", spec.relativeFrequencyDeviation * 100.0),
                style = MonoReadoutStyle.copy(fontSize = 9.sp),
                color = if (isZero) LabAmber else LabTextSecondary,
                modifier = Modifier.weight(0.85f),
              )
              Text(
                text = if (ePct != null) String.format(Locale.US, "%.1f%%", ePct) else "—",
                style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = if ((ePct ?: 0.0) > 1.0) LabCyan else LabTextMuted,
                modifier = Modifier.weight(0.85f),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StandingLegendDot(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
    Text(label, style = MonoReadoutStyle.copy(fontSize = 9.sp), color = LabTextSecondary)
  }
}

private fun DrawScope.drawStandingWall(xStart: Float, width: Float, h: Float, isLeft: Boolean) {
  drawRect(LabSurfaceContainer, topLeft = Offset(xStart, h * 0.14f), size = Size(width, h * 0.72f))
  var hy = h * 0.16f
  while (hy < h * 0.86f) {
    drawLine(LabBorderSubtle, Offset(xStart + 2.dp.toPx(), hy), Offset(xStart + width - 2.dp.toPx(), hy - 10.dp.toPx()), strokeWidth = 1.4.dp.toPx())
    hy += 11.dp.toPx()
  }
  val faceX = if (isLeft) xStart + width else xStart
  drawLine(LabTextSecondary, Offset(faceX, h * 0.14f), Offset(faceX, h * 0.86f), strokeWidth = 2.4.dp.toPx())
}

private fun DrawScope.drawStandingFreeRail(postX: Float, h: Float) {
  val topY = h * 0.12f
  val bottomY = h * 0.88f
  drawLine(LabAmber.copy(alpha = 0.65f), Offset(postX, topY), Offset(postX, bottomY), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
  drawLine(LabTextSecondary, Offset(postX - 5.dp.toPx(), topY), Offset(postX + 5.dp.toPx(), topY), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
  drawLine(LabTextSecondary, Offset(postX - 5.dp.toPx(), bottomY), Offset(postX + 5.dp.toPx(), bottomY), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
}

private fun DrawScope.drawStandingFreeRing(center: Offset) {
  drawCircle(LabCanvasBg, radius = 5.5.dp.toPx(), center = center)
  drawCircle(LabAmber, radius = 5.5.dp.toPx(), center = center, style = Stroke(width = 2.2.dp.toPx()))
}
