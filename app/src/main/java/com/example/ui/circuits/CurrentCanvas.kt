package com.example.ui.circuits

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.physics.circuits.CurrentFundamentalsFacade
import com.example.physics.circuits.CurrentFundamentalsFacade.MaterialPreset
import com.example.ui.designsystem.LabTokens
import com.example.ui.electrostatics.drawArrow
import com.example.ui.electrostatics.drawBarPair
import com.example.ui.electrostatics.drawCurvePlot
import com.example.ui.electrostatics.drawSubtleGrid
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

@Composable
fun CurrentStageCanvas(
  mode: CurrentMode,
  uiState: CurrentUiState,
  accentColor: Color,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val gridColor = colors.borderSubtle.copy(alpha = 0.35f)
  val axisColor = colors.textMuted.copy(alpha = 0.55f)
  val warnColor = colors.warning
  val successColor = colors.success
  val secondaryColor = colors.branches.electromagnetism
  val electronColor = Color(0xFF60A5FA)

  Canvas(
    modifier = modifier
      .fillMaxSize()
      .clip(RoundedCornerShape(10.dp))
      .background(colors.surfaceContainer.copy(alpha = 0.45f))
      .border(1.dp, colors.borderSubtle.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
      .semantics { this.contentDescription = contentDescription },
  ) {
    drawSubtleGrid(gridColor)

    when (mode) {
      CurrentMode.ELECTRIC_CURRENT -> {
        val r = CurrentFundamentalsFacade.evaluateCurrent(uiState.chargeC, uiState.timeS)
        val midY = size.height * 0.5f
        val wireH = min(size.height * 0.28f, 110f)
        val left = size.width * 0.1f
        val w = size.width * 0.8f
        drawRect(colors.surface.copy(alpha = 0.7f), Offset(left, midY - wireH * 0.5f), Size(w, wireH))
        drawRect(accentColor, Offset(left, midY - wireH * 0.5f), Size(w, wireH), style = Stroke(3f))
        // Cross-section marker
        drawLine(warnColor, Offset(size.width * 0.5f, midY - wireH * 0.62f), Offset(size.width * 0.5f, midY + wireH * 0.62f), strokeWidth = 4f)
        val count = (abs(r.currentA).coerceIn(1.0, 12.0)).toInt()
        val dir = if (r.currentA >= 0) 1f else -1f
        for (i in 0 until count) {
          val x = left + w * (i + 0.5f) / count
          drawCircle(accentColor, radius = 9f, center = Offset(x, midY))
          if (abs(r.currentA) > 0.05) {
            drawArrow(Offset(x - dir * 16f, midY - wireH * 0.72f), Offset(x + dir * 16f, midY - wireH * 0.72f), successColor, 3f)
          }
        }
      }

      CurrentMode.CONVENTIONAL_VS_ELECTRON -> {
        val r = CurrentFundamentalsFacade.evaluateConventionalVsElectron(uiState.currentA, uiState.areaMm2)
        val cy1 = size.height * 0.34f
        val cy2 = size.height * 0.66f
        val left = size.width * 0.12f
        val right = size.width * 0.88f
        val dir = if (r.signedCurrentA >= 0) 1f else -1f
        drawRect(colors.surface.copy(alpha = 0.6f), Offset(left, cy1 - 30f), Size(right - left, 60f))
        drawRect(colors.surface.copy(alpha = 0.6f), Offset(left, cy2 - 30f), Size(right - left, 60f))
        if (abs(r.signedCurrentA) > 0.05) {
          drawArrow(
            Offset(if (dir > 0) left + 30f else right - 30f, cy1),
            Offset(if (dir > 0) right - 30f else left + 30f, cy1),
            accentColor,
            6f,
          )
          drawArrow(
            Offset(if (dir > 0) right - 30f else left + 30f, cy2),
            Offset(if (dir > 0) left + 30f else right - 30f, cy2),
            electronColor,
            6f,
          )
        }
        for (i in 0 until 6) {
          val x = left + (right - left) * (i + 0.5f) / 6f
          drawCircle(electronColor, radius = 8f, center = Offset(x, cy2))
        }
      }

      CurrentMode.CURRENT_DENSITY,
      CurrentMode.DRIFT_VELOCITY,
      CurrentMode.CARRIER_MOBILITY -> {
        val wireH = (uiState.areaMm2 / 25.0).coerceIn(0.15, 0.55).toFloat() * size.height * 0.72f
        val cy = size.height * 0.5f
        val left = size.width * 0.1f
        val w = size.width * 0.8f
        drawRect(colors.surface.copy(alpha = 0.65f), Offset(left, cy - wireH * 0.5f), Size(w, wireH))
        drawRect(accentColor, Offset(left, cy - wireH * 0.5f), Size(w, wireH), style = Stroke(3f))
        val rows = 3
        for (row in 0 until rows) {
          val y = cy - wireH * 0.3f + wireH * 0.6f * row / (rows - 1)
          for (col in 0 until 4) {
            val x1 = left + w * (col + 0.15f) / 4f
            val x2 = x1 + w * 0.14f
            drawArrow(Offset(x1, y), Offset(x2, y), if (mode == CurrentMode.DRIFT_VELOCITY) electronColor else secondaryColor, 4f)
          }
        }
      }

      CurrentMode.CURRENT_CHARGE_RELATION -> {
        val r = CurrentFundamentalsFacade.evaluateChargeIntegral(uiState.profile, uiState.peakCurrentA, uiState.durationS)
        drawCurvePlot(
          xs = r.timesS.toList(),
          series = listOf(
            r.currentsA.toList() to accentColor,
            r.cumulativeChargeC.map { it * 0.5 } to successColor,
          ),
          axisColor = axisColor,
        )
      }

      CurrentMode.CONDUCTORS_SEMICONDUCTORS_INSULATORS,
      CurrentMode.ELECTRICAL_CONDUCTIVITY,
      CurrentMode.ELECTRICAL_RESISTIVITY -> {
        val materials = MaterialPreset.entries
        val values = materials.map { m ->
          val sigma = 1.0 / m.resistivityOhmM
          (log10(sigma) + 18.0).coerceAtLeast(0.5)
        }
        val barColors = materials.map { m ->
          when {
            m == uiState.material -> accentColor
            m.category.contains("Conductor") -> successColor.copy(alpha = 0.55f)
            m.category == "Semiconductor" -> secondaryColor.copy(alpha = 0.55f)
            else -> warnColor.copy(alpha = 0.45f)
          }
        }
        drawBarPair(values = values, barColors = barColors, axisColor = axisColor)
      }

      CurrentMode.RESISTANCE -> {
        val r = CurrentFundamentalsFacade.evaluateResistance(uiState.material, uiState.lengthM, uiState.areaMm2)
        val wireW = (uiState.lengthM / 100.0).coerceIn(0.22, 0.85).toFloat() * size.width * 0.88f
        val wireH = (uiState.areaMm2 / 20.0).coerceIn(0.18, 0.85).toFloat() * min(size.height * 0.42f, 130f)
        val left = (size.width - wireW) * 0.5f
        val top = (size.height - wireH) * 0.5f
        drawRect(accentColor.copy(alpha = 0.28f), Offset(left, top), Size(wireW, wireH))
        drawRect(if (r.resistanceOhm > 10.0) warnColor else accentColor, Offset(left, top), Size(wireW, wireH), style = Stroke(3.5f))
      }

      CurrentMode.OHMS_LAW -> {
        val r = CurrentFundamentalsFacade.evaluateOhmsLaw(uiState.voltageV, uiState.resistanceOhm)
        val vs = (0..25).map { it * 2.0 }
        val isArr = vs.map { v -> v / uiState.resistanceOhm }
        drawCurvePlot(
          xs = vs,
          series = listOf(isArr to accentColor),
          axisColor = axisColor,
          highlightX = r.voltageV,
          highlightColor = successColor,
        )
      }

      CurrentMode.VI_CHARACTERISTICS -> {
        val r = CurrentFundamentalsFacade.evaluateViCurve(uiState.viDevice, uiState.resistanceOhm, uiState.viVoltageV)
        drawCurvePlot(
          xs = r.voltagesV.toList(),
          series = listOf(r.currentsA.toList() to accentColor),
          axisColor = axisColor,
          highlightX = r.operatingVoltageV,
          highlightColor = if (r.isLinear) successColor else warnColor,
        )
      }

      else -> drawCurrentCi22Stage(
        mode = mode,
        s = uiState,
        accentColor = accentColor,
        axisColor = axisColor,
        warnColor = warnColor,
        successColor = successColor,
        secondaryColor = secondaryColor,
      )
    }
  }
}
