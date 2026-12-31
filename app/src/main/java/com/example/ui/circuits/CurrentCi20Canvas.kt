package com.example.ui.circuits

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.physics.circuits.DcCircuitsAndRcFacade
import com.example.ui.electrostatics.drawArrow
import com.example.ui.electrostatics.drawBarPair
import com.example.ui.electrostatics.drawCurvePlot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal fun DrawScope.drawResistorBox(cx: Float, cy: Float, w: Float, h: Float, stroke: Color) {
  val left = cx - w * 0.5f
  val top = cy - h * 0.5f
  drawRect(stroke.copy(alpha = 0.14f), Offset(left, top), Size(w, h))
  drawRect(stroke, Offset(left, top), Size(w, h), style = Stroke(3f))
}

internal fun DrawScope.drawBatterySymbol(x: Float, cy: Float, color: Color) {
  drawLine(color, Offset(x - 20f, cy - 8f), Offset(x + 20f, cy - 8f), strokeWidth = 4f, cap = StrokeCap.Round)
  drawLine(color, Offset(x - 10f, cy + 8f), Offset(x + 10f, cy + 8f), strokeWidth = 6f, cap = StrokeCap.Round)
}

internal fun DrawScope.drawCurrentCi20Stage(
  mode: CurrentMode,
  s: CurrentUiState,
  accentColor: Color,
  axisColor: Color,
  warnColor: Color,
  successColor: Color,
  secondaryColor: Color,
) {
  when (mode) {
    CurrentMode.LINEAR_NONLINEAR_CONDUCTORS -> {
      val r = DcCircuitsAndRcFacade.evaluateLinearVsNonlinear(s.resistanceOhm, s.viVoltageV)
      drawCurvePlot(
        xs = r.voltagesV.toList(),
        series = listOf(
          r.ohmicCurrentsA.toList() to accentColor,
          r.filamentCurrentsA.toList() to warnColor,
          r.diodeScaledCurrentsA.toList() to successColor,
        ),
        axisColor = axisColor,
        highlightX = r.sampleVoltageV,
        highlightColor = secondaryColor,
      )
    }

    CurrentMode.TEMPERATURE_DEPENDENCE -> {
      val r = DcCircuitsAndRcFacade.evaluateTempResistance(s.tempMaterial, s.r0Ohm, s.tempC)
      drawCurvePlot(
        xs = r.tempsC.toList(),
        series = listOf(r.resistancesOhm.toList() to if (r.material.isThermistor) warnColor else accentColor),
        axisColor = axisColor,
        highlightX = r.currentTempC,
        highlightColor = successColor,
      )
    }

    CurrentMode.SUPERCONDUCTIVITY -> {
      val r = DcCircuitsAndRcFacade.evaluateSuperconductivity(s.scMaterial, s.scTempK, s.scFieldT, s.scCurrentRatio)
      drawCurvePlot(
        xs = r.tempsK.toList(),
        series = listOf(r.resistanceCurveOhm.toList() to if (r.isSuperconducting) successColor else warnColor),
        axisColor = axisColor,
        highlightX = r.tempK,
        highlightColor = if (r.isVortexMixedState) secondaryColor else accentColor,
      )
    }

    CurrentMode.EMF, CurrentMode.INTERNAL_RESISTANCE, CurrentMode.TERMINAL_VOLTAGE -> {
      val r = DcCircuitsAndRcFacade.evaluateRealSource(s.emfV, s.rIntOhm, s.rLoadOhm)
      val rs = (0..30).map { it * 4.0 }
      val vs = rs.map { rl -> s.emfV * rl / (s.rIntOhm + rl).coerceAtLeast(0.05) }
      drawCurvePlot(
        xs = rs,
        series = listOf(vs to accentColor),
        axisColor = axisColor,
        highlightX = r.rLoadOhm,
        highlightColor = if (r.isShortCircuit) warnColor else successColor,
      )
    }

    CurrentMode.CELLS_SERIES -> {
      val r = DcCircuitsAndRcFacade.evaluateCellsInSeries(s.emfV, s.rIntOhm, s.emf2V, s.rInt2Ohm, s.opposeSecondCell, s.rLoadOhm)
      drawBarPair(
        values = listOf(s.emfV, if (r.opposeSecond) abs(s.emf2V) else s.emf2V, abs(r.equivalentEmfV), r.terminalVoltageV.coerceAtLeast(0.1)),
        barColors = listOf(accentColor, if (r.opposeSecond) warnColor else secondaryColor, successColor, accentColor.copy(alpha = 0.7f)),
        axisColor = axisColor,
      )
    }

    CurrentMode.CELLS_PARALLEL -> {
      val r = DcCircuitsAndRcFacade.evaluateCellsInParallel(s.emfV, s.rIntOhm, s.emf2V, s.rInt2Ohm, s.rLoadOhm)
      drawBarPair(
        values = if (r.isValid) listOf(abs(r.cell1CurrentA) + 0.05, abs(r.cell2CurrentA) + 0.05, abs(r.loadCurrentA) + 0.05) else listOf(1.0, 1.0, 0.2),
        barColors = if (r.isValid) listOf(accentColor, secondaryColor, successColor) else listOf(warnColor, warnColor, warnColor),
        axisColor = axisColor,
      )
    }

    CurrentMode.RESISTORS_SERIES -> {
      val r = DcCircuitsAndRcFacade.evaluateSeriesResistors(s.voltageV, s.r1Ohm, s.r2Ohm, s.r3Ohm)
      drawBarPair(
        values = listOf(r.v1V, r.v2V, r.v3V, s.voltageV),
        barColors = listOf(accentColor, secondaryColor, successColor, warnColor.copy(alpha = 0.65f)),
        axisColor = axisColor,
      )
    }

    CurrentMode.RESISTORS_PARALLEL -> {
      val r = DcCircuitsAndRcFacade.evaluateParallelResistors(s.currentA, s.r1Ohm, s.r2Ohm, s.r3Ohm)
      drawBarPair(
        values = listOf(r.i1A, r.i2A, r.i3A, s.currentA),
        barColors = listOf(accentColor, secondaryColor, successColor, warnColor.copy(alpha = 0.65f)),
        axisColor = axisColor,
      )
    }

    CurrentMode.MIXED_NETWORKS -> {
      val r = DcCircuitsAndRcFacade.evaluateMixedNetwork(s.voltageV, s.r1Ohm, s.r2Ohm, s.r3Ohm, s.r4Ohm, s.rBridgeOhm, s.useBridgeTopology)
      val cx = size.width * 0.5f
      val cy = size.height * 0.5f
      val rx = min(size.width * 0.28f, 170f)
      val ry = min(size.height * 0.32f, 120f)
      val top = Offset(cx, cy - ry)
      val bot = Offset(cx, cy + ry)
      val left = Offset(cx - rx, cy)
      val right = Offset(cx + rx, cy)
      drawLine(axisColor, top, left, 3.5f)
      drawLine(axisColor, top, right, 3.5f)
      drawLine(axisColor, left, bot, 3.5f)
      drawLine(axisColor, right, bot, 3.5f)
      if (r.isIrreducibleBridge) {
        drawLine(warnColor, left, right, 4.5f)
        drawResistorBox(cx, cy, 46f, 22f, warnColor)
      }
      listOf(top, bot, left, right).forEach { drawCircle(accentColor, 8f, it) }
    }

    CurrentMode.KCL -> {
      val r = DcCircuitsAndRcFacade.evaluateKclJunction(s.voltageV, s.r1Ohm, s.r2Ohm, s.r3Ohm)
      val cx = size.width * 0.5f
      val cy = size.height * 0.5f
      drawArrow(Offset(size.width * 0.14f, cy), Offset(cx - 18f, cy), accentColor, 5f)
      drawArrow(Offset(cx + 18f, cy - 10f), Offset(size.width * 0.84f, size.height * 0.26f), successColor, 4.5f)
      drawArrow(Offset(cx + 18f, cy + 10f), Offset(size.width * 0.84f, size.height * 0.74f), secondaryColor, 4.5f)
      drawCircle(if (r.isSatisfied) successColor else warnColor, 14f, Offset(cx, cy))
    }

    CurrentMode.KVL, CurrentMode.LOOP_NODE_ANALYSIS, CurrentMode.MESH_ANALYSIS, CurrentMode.NODAL_ANALYSIS -> {
      val l = size.width * 0.16f
      val r = size.width * 0.84f
      val m = size.width * 0.5f
      val t = size.height * 0.22f
      val b = size.height * 0.78f
      val stroke = axisColor
      drawRect(stroke, Offset(l, t), Size(r - l, b - t), style = Stroke(3.5f))
      drawLine(stroke, Offset(m, t), Offset(m, b), 3.5f)
      drawBatterySymbol(l, (t + b) * 0.5f, accentColor)
      drawBatterySymbol(r, (t + b) * 0.5f, secondaryColor)
      drawResistorBox((l + m) * 0.5f, t, 54f, 22f, accentColor)
      drawResistorBox((m + r) * 0.5f, t, 54f, 22f, secondaryColor)
      drawResistorBox(m, (t + b) * 0.5f, 24f, 54f, successColor)
      drawCircle(successColor, 8f, Offset(m, t))
      // Loop arrows
      drawArrow(Offset(l + (m - l) * 0.35f, (t + b) * 0.5f), Offset(l + (m - l) * 0.65f, (t + b) * 0.5f), accentColor, 3f)
      drawArrow(Offset(m + (r - m) * 0.35f, (t + b) * 0.5f), Offset(m + (r - m) * 0.65f, (t + b) * 0.5f), secondaryColor, 3f)
    }

    CurrentMode.WHEATSTONE_BRIDGE -> {
      val r = DcCircuitsAndRcFacade.evaluateWheatstone(s.voltageV, s.r1Ohm, s.r2Ohm, s.r3Ohm, s.r4Ohm)
      val cx = size.width * 0.5f
      val cy = size.height * 0.5f
      val rx = min(size.width * 0.28f, 175f)
      val ry = min(size.height * 0.34f, 125f)
      val top = Offset(cx, cy - ry)
      val bot = Offset(cx, cy + ry)
      val left = Offset(cx - rx, cy)
      val right = Offset(cx + rx, cy)
      drawLine(axisColor, top, left, 3.5f)
      drawLine(axisColor, top, right, 3.5f)
      drawLine(axisColor, left, bot, 3.5f)
      drawLine(axisColor, right, bot, 3.5f)
      val detColor = if (r.bridge.isBalanced) successColor else warnColor
      drawLine(detColor, left, right, 4f)
      drawCircle(detColor.copy(alpha = 0.2f), 26f, Offset(cx, cy))
      drawCircle(detColor, 26f, Offset(cx, cy), style = Stroke(3.5f))
      listOf(top, bot, left, right).forEach { drawCircle(accentColor, 8f, it) }
    }

    CurrentMode.METER_BRIDGE -> {
      val r = DcCircuitsAndRcFacade.evaluateMeterBridge(s.rKnownOhm, s.nullLengthCm, s.endCorrLeftCm, s.endCorrRightCm)
      val left = size.width * 0.1f
      val right = size.width * 0.9f
      val wireY = size.height * 0.66f
      val nullX = left + (right - left) * (r.nullLengthCm / 100.0).toFloat()
      drawLine(accentColor, Offset(left, wireY), Offset(right, wireY), 6f, cap = StrokeCap.Round)
      drawLine(successColor, Offset(nullX, size.height * 0.26f), Offset(nullX, wireY), 3.5f)
      drawCircle(successColor, 10f, Offset(nullX, wireY))
      drawResistorBox(size.width * 0.3f, size.height * 0.26f, 64f, 26f, accentColor)
      drawResistorBox(size.width * 0.7f, size.height * 0.26f, 64f, 26f, warnColor)
    }

    CurrentMode.POTENTIOMETER -> {
      val r = DcCircuitsAndRcFacade.evaluatePotentiometer(s.emfV, s.emf2V, s.potTest2V, s.rLoadOhm, s.rIntOhm)
      val left = size.width * 0.1f
      val right = size.width * 0.9f
      val yWire = size.height * 0.65f
      drawLine(axisColor, Offset(left, yWire), Offset(right, yWire), 6f, cap = StrokeCap.Round)
      val x1 = left + (right - left) * (r.nullL1Cm / 100.0).toFloat().coerceIn(0f, 1f)
      val x2 = left + (right - left) * (r.nullL2Cm / 100.0).toFloat().coerceIn(0f, 1f)
      drawLine(accentColor, Offset(x1, size.height * 0.3f), Offset(x1, yWire), 3.5f)
      drawLine(successColor, Offset(x2, size.height * 0.4f), Offset(x2, yWire), 3.5f)
      drawCircle(accentColor, 9f, Offset(x1, yWire))
      drawCircle(successColor, 9f, Offset(x2, yWire))
    }

    CurrentMode.GALVANOMETER -> {
      val r = DcCircuitsAndRcFacade.evaluateGalvanometer(s.rCoilOhm, s.galvFsMa, s.galvCurrentMa)
      val cx = size.width * 0.5f
      val cy = size.height * 0.72f
      val rad = min(size.width * 0.34f, size.height * 0.55f)
      drawArc(axisColor, 210f, 120f, false, Offset(cx - rad, cy - rad), Size(rad * 2f, rad * 2f), style = Stroke(5f))
      val angleDeg = -90.0 + r.deflectionDeg
      val aRad = angleDeg * PI / 180.0
      val tip = Offset(cx + (rad * 0.9f * cos(aRad)).toFloat(), cy + (rad * 0.9f * sin(aRad)).toFloat())
      drawLine(if (r.isOverRange) warnColor else accentColor, Offset(cx, cy), tip, 5f, cap = StrokeCap.Round)
      drawCircle(accentColor, 9f, Offset(cx, cy))
    }

    CurrentMode.AMMETER_VOLTMETER -> {
      val r = DcCircuitsAndRcFacade.evaluateMeterLoading(s.voltageV, s.r1Ohm, s.rLoadOhm, s.rAmmeterOhm, s.rVoltmeterOhm)
      drawBarPair(
        values = listOf(r.idealCurrentA, r.measuredCurrentA, r.idealLoadVoltageV / 10.0, r.measuredLoadVoltageV / 10.0),
        barColors = listOf(successColor, accentColor, successColor.copy(alpha = 0.7f), warnColor),
        axisColor = axisColor,
      )
    }

    CurrentMode.ELECTRICAL_POWER, CurrentMode.JOULE_HEATING, CurrentMode.ENERGY_CONSUMPTION -> {
      val r = DcCircuitsAndRcFacade.evaluatePowerJouleEnergy(s.voltageV, s.resistanceOhm, s.durationHours, isSinusoidalAc = s.useAcRms)
      val ts = (0..24).map { it * s.durationHours / 24.0 }
      val es = ts.map { t -> r.powerW * t / 1000.0 }
      drawCurvePlot(xs = ts, series = listOf(es to warnColor), axisColor = axisColor, highlightX = s.durationHours, highlightColor = accentColor)
    }

    CurrentMode.MAX_POWER_TRANSFER -> {
      val r = DcCircuitsAndRcFacade.evaluateMaxPowerTransfer(s.emfV, s.rIntOhm, s.rLoadOhm)
      drawCurvePlot(
        xs = r.loadRatios.toList(),
        series = listOf(
          r.powerCurveW.toList() to accentColor,
          r.efficiencyCurvePct.map { it * r.maxPowerW / 100.0 } to successColor,
        ),
        axisColor = axisColor,
        highlightX = r.rLoadOhm / r.rThOhm,
        highlightColor = warnColor,
      )
    }

    CurrentMode.THEVENIN_THEOREM, CurrentMode.NORTON_THEOREM -> {
      val r = DcCircuitsAndRcFacade.evaluateTheveninNorton(s.voltageV, s.r1Ohm, s.r2Ohm, s.r3Ohm, s.rLoadOhm)
      drawCurvePlot(
        xs = r.loadResistances.toList(),
        series = listOf(r.loadPowersW.toList() to accentColor),
        axisColor = axisColor,
        highlightX = s.rLoadOhm,
        highlightColor = successColor,
      )
    }

    CurrentMode.SUPERPOSITION_THEOREM -> {
      val r = DcCircuitsAndRcFacade.evaluateSuperposition(s.voltageV, s.currentA, s.r1Ohm, s.r2Ohm, s.vccsGmS)
      drawBarPair(
        values = listOf(abs(r.vFromV1OnlyV) + 0.05, abs(r.vFromIOnlyV) + 0.05, abs(r.vTotalV) + 0.05),
        barColors = listOf(accentColor, secondaryColor, successColor),
        axisColor = axisColor,
      )
    }

    CurrentMode.CAPACITOR_CHARGING, CurrentMode.CAPACITOR_DISCHARGING -> {
      val ch = mode == CurrentMode.CAPACITOR_CHARGING
      val r = DcCircuitsAndRcFacade.evaluateRcTransient(ch, s.voltageV, s.rcROhm, s.rcCUf, s.rcProbeTau, s.useTrapBe)
      drawCurvePlot(
        xs = r.timesTau.toList(),
        series = listOf(
          r.analyticVoltageV.toList() to accentColor,
          r.mnaVoltageV.toList() to successColor,
        ),
        axisColor = axisColor,
        highlightX = s.rcProbeTau,
        highlightColor = warnColor,
      )
    }

    else -> Unit
  }
}
