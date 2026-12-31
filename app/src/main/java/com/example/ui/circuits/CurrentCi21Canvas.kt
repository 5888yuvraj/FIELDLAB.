package com.example.ui.circuits

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.physics.circuits.AcAndTransientsFacade
import com.example.ui.electrostatics.drawArrow
import com.example.ui.electrostatics.drawBarPair
import com.example.ui.electrostatics.drawCurvePlot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal fun DrawScope.drawCurrentCi21Stage(
  mode: CurrentMode,
  s: CurrentUiState,
  accentColor: Color,
  axisColor: Color,
  warnColor: Color,
  successColor: Color,
  secondaryColor: Color,
) {
  when (mode) {
    CurrentMode.RC_CIRCUITS, CurrentMode.RC_TIME_CONSTANT -> {
      val r = AcAndTransientsFacade.evaluateRcCircuit(s.rcParallel, s.rcROhm, s.rcCUf, s.voltageV, s.rcInitialV, s.rcProbeTau)
      drawCurvePlot(
        xs = r.timesTau.toList(),
        series = listOf(r.analyticVcV.toList() to accentColor, r.mnaVcV.toList() to successColor),
        axisColor = axisColor,
        highlightX = s.rcProbeTau,
        highlightColor = warnColor,
      )
    }

    CurrentMode.RL_CIRCUITS, CurrentMode.RL_TIME_CONSTANT -> {
      val r = AcAndTransientsFacade.evaluateRlCircuit(s.rlROhm, s.rlLMh, s.voltageV, s.rlInitialA, s.rcProbeTau)
      drawCurvePlot(
        xs = r.timesTau.toList(),
        series = listOf(r.analyticIA.toList() to accentColor, r.mnaIA.toList() to successColor),
        axisColor = axisColor,
        highlightX = s.rcProbeTau,
        highlightColor = warnColor,
      )
    }

    CurrentMode.LC_OSCILLATIONS -> {
      val r = AcAndTransientsFacade.evaluateLcOscillation(s.rlLMh, s.rcCUf, s.voltageV, probeFraction = s.rcProbeTau.coerceIn(0.0, 1.0))
      drawCurvePlot(
        xs = r.timesMs.toList(),
        series = listOf(r.electricEnergyMj.toList() to accentColor, r.magneticEnergyMj.toList() to secondaryColor),
        axisColor = axisColor,
        highlightX = r.probeTimeMs,
        highlightColor = successColor,
      )
    }

    CurrentMode.RLC_CIRCUITS, CurrentMode.DAMPED_OSCILLATIONS, CurrentMode.TRANSIENT_RESPONSE, CurrentMode.SECOND_ORDER_ANALYSIS -> {
      val r = AcAndTransientsFacade.evaluateRlcTransient(s.rlcParallel, s.rlcROhm, s.rlLMh, s.rcCUf, s.voltageV, s.rlcStepMode)
      drawCurvePlot(
        xs = r.timesMs.toList(),
        series = listOf(r.responseCurve.toList() to accentColor, r.mnaComparisonV.toList() to successColor),
        axisColor = axisColor,
      )
    }

    CurrentMode.FIRST_ORDER_ANALYSIS -> {
      val r = if (s.pulseIsRl) {
        AcAndTransientsFacade.evaluateFirstOrderPulse(true, s.rlROhm, s.rlLMh, s.voltageV, s.pulseWidthTau)
      } else {
        AcAndTransientsFacade.evaluateFirstOrderPulse(false, s.rcROhm, s.rcCUf, s.voltageV, s.pulseWidthTau)
      }
      drawCurvePlot(
        xs = r.timesTau.toList(),
        series = listOf(r.stateValues.toList() to accentColor),
        axisColor = axisColor,
        highlightX = r.pulseWidthTau,
        highlightColor = warnColor,
      )
    }

    CurrentMode.AC_FUNDAMENTALS, CurrentMode.SINUSOIDAL_VI, CurrentMode.PEAK_RMS, CurrentMode.AC_FREQ_PHASE -> {
      val r = AcAndTransientsFacade.evaluateSinusoidalAc(s.acVPeakV, s.acIPeakA, s.acFreqHz, s.acPhaseDeg, s.acDcOffsetV)
      drawCurvePlot(
        xs = r.timesMs.toList(),
        series = listOf(r.voltageTraceV.toList() to accentColor, r.currentTraceScaledV.toList() to successColor),
        axisColor = axisColor,
      )
    }

    CurrentMode.AC_RESISTORS, CurrentMode.AC_CAPACITORS, CurrentMode.AC_INDUCTORS -> {
      val comp = when (mode) {
        CurrentMode.AC_RESISTORS -> AcAndTransientsFacade.AcComponentType.RESISTOR
        CurrentMode.AC_CAPACITORS -> AcAndTransientsFacade.AcComponentType.CAPACITOR
        else -> AcAndTransientsFacade.AcComponentType.INDUCTOR
      }
      val r = AcAndTransientsFacade.evaluateSingleComponentAc(comp, s.acVPeakV, s.acFreqHz, s.r1Ohm, s.rcCUf, s.rlLMh)
      drawCurvePlot(
        xs = r.timesMs.toList(),
        series = listOf(r.vWave.toList() to accentColor, r.iWaveScaled.toList() to secondaryColor),
        axisColor = axisColor,
      )
    }

    CurrentMode.CAPACITIVE_REACTANCE, CurrentMode.INDUCTIVE_REACTANCE -> {
      val comp = if (mode == CurrentMode.CAPACITIVE_REACTANCE) AcAndTransientsFacade.AcComponentType.CAPACITOR else AcAndTransientsFacade.AcComponentType.INDUCTOR
      val r = AcAndTransientsFacade.evaluateSingleComponentAc(comp, s.acVPeakV, s.acFreqHz, s.r1Ohm, s.rcCUf, s.rlLMh)
      drawCurvePlot(
        xs = r.freqsHz.toList(),
        series = listOf(r.zMagSweepOhm.toList() to accentColor),
        axisColor = axisColor,
        highlightX = s.acFreqHz,
        highlightColor = warnColor,
      )
    }

    CurrentMode.IMPEDANCE, CurrentMode.PHASOR_DIAGRAMS -> {
      val r = AcAndTransientsFacade.evaluateImpedanceAndPhasors(s.rlcParallel, s.acVPeakV, s.acFreqHz, s.rlcROhm, s.rlLMh, s.rcCUf)
      val cx = size.width * 0.5f
      val cy = size.height * 0.5f
      val radius = min(size.width, size.height) * 0.38f
      drawCircle(axisColor.copy(alpha = 0.5f), radius, Offset(cx, cy), style = Stroke(2f))
      drawLine(axisColor, Offset(cx - radius * 1.1f, cy), Offset(cx + radius * 1.1f, cy), 2f)
      drawLine(axisColor, Offset(cx, cy - radius * 1.1f), Offset(cx, cy + radius * 1.1f), 2f)

      val maxMag = max(1e-6, r.phasorArrows.maxOf { it.second.abs() })
      val palette = listOf(successColor, secondaryColor, warnColor, accentColor)
      r.phasorArrows.forEachIndexed { i, (_, ph) ->
        val px = cx + (ph.re / maxMag).toFloat() * radius * 0.92f
        val py = cy - (ph.im / maxMag).toFloat() * radius * 0.92f
        drawArrow(Offset(cx, cy), Offset(px, py), palette[i % palette.size], 4.5f)
      }
    }

    CurrentMode.SERIES_RLC, CurrentMode.PARALLEL_RLC, CurrentMode.ELECTRICAL_RESONANCE -> {
      val isPar = when (mode) {
        CurrentMode.SERIES_RLC -> false
        CurrentMode.PARALLEL_RLC -> true
        else -> s.rlcParallel
      }
      val r = AcAndTransientsFacade.evaluateRlcResonanceSweep(isPar, s.acVPeakV, s.rlcROhm, s.rlLMh, s.rcCUf, s.acFreqHz)
      drawCurvePlot(
        xs = r.sweepFreqsHz.toList(),
        series = listOf(r.sweepCurrentA.toList() to accentColor),
        axisColor = axisColor,
        highlightX = r.operatingFreqHz,
        highlightColor = warnColor,
      )
    }

    CurrentMode.AC_POWER, CurrentMode.POWER_FACTOR, CurrentMode.REAL_REACTIVE_APPARENT, CurrentMode.POWER_FACTOR_CORRECTION -> {
      val r = AcAndTransientsFacade.evaluateAcPowerAndPfc(s.acVPeakV, s.acIPeakA, s.acPhaseDeg, s.acFreqHz, s.targetPf)
      if (mode == CurrentMode.REAL_REACTIVE_APPARENT || mode == CurrentMode.POWER_FACTOR_CORRECTION) {
        // Power triangle (P, Q, S)
        val p = r.power.realPowerW.toFloat().coerceAtLeast(1f)
        val q = r.power.reactivePowerVar.toFloat()
        val ox = size.width * 0.16f
        val oy = size.height * (if (q >= 0f) 0.78f else 0.25f)
        val scale = min(size.width * 0.65f / max(p, 1f), size.height * 0.52f / max(kotlin.math.abs(q), p * 0.5f))
        val pEnd = Offset(ox + p * scale, oy)
        val sEnd = Offset(ox + p * scale, oy - q * scale)
        drawArrow(Offset(ox, oy), pEnd, successColor, 5f)
        drawArrow(pEnd, sEnd, warnColor, 5f)
        drawArrow(Offset(ox, oy), sEnd, accentColor, 5.5f)
        r.pfc?.let { pfc ->
          val qNew = (pfc.requiredReactivePowerVar).toFloat()
          val sNewEnd = Offset(ox + p * scale, oy - (q - qNew) * scale)
          drawArrow(Offset(ox, oy), sNewEnd, secondaryColor, 3.5f)
        }
      } else {
        drawCurvePlot(
          xs = r.timesMs.toList(),
          series = listOf(r.instantPowerW.toList() to accentColor),
          axisColor = axisColor,
        )
      }
    }

    CurrentMode.TRANSFORMERS -> {
      val r = AcAndTransientsFacade.evaluateTransformer(s.xfmrPractical, s.xfmrN1, s.xfmrN2, s.acVPeakV, s.rLoadOhm)
      val cx = size.width * 0.5f
      val cy = size.height * 0.5f
      // Iron core bars
      drawRect(axisColor.copy(alpha = 0.55f), Offset(cx - 18f, cy - 90f), Size(12f, 180f))
      drawRect(axisColor.copy(alpha = 0.55f), Offset(cx + 6f, cy - 90f), Size(12f, 180f))
      // Primary & Secondary coil loops
      val n1Loops = (s.xfmrN1 / 40.0).toInt().coerceIn(3, 8)
      val n2Loops = (s.xfmrN2 / 40.0).toInt().coerceIn(3, 8)
      for (i in 0 until n1Loops) {
        val y = cy - 68f + i * (136f / max(1, n1Loops - 1))
        drawArc(accentColor, 90f, 180f, false, Offset(cx - 72f, y - 10f), Size(48f, 20f), style = Stroke(4f, cap = StrokeCap.Round))
      }
      for (i in 0 until n2Loops) {
        val y = cy - 68f + i * (136f / max(1, n2Loops - 1))
        drawArc(if (r.isPractical) warnColor else successColor, -90f, 180f, false, Offset(cx + 24f, y - 10f), Size(48f, 20f), style = Stroke(4f, cap = StrokeCap.Round))
      }
    }

    CurrentMode.MUTUAL_INDUCTION -> {
      val r = AcAndTransientsFacade.evaluateMutualInduction(s.rlLMh, s.rlL2Mh, s.couplingK, s.acFreqHz, s.acIPeakA, s.coilsAiding)
      val cx = size.width * 0.5f
      val cy = size.height * 0.5f
      val gap = ((1.0 - s.couplingK) * 140.0 + 36.0).toFloat()
      val c1x = cx - gap * 0.5f
      val c2x = cx + gap * 0.5f
      drawCircle(accentColor.copy(alpha = 0.18f), 42f, Offset(c1x, cy))
      drawCircle(accentColor, 42f, Offset(c1x, cy), style = Stroke(4f))
      drawCircle(secondaryColor.copy(alpha = 0.18f), 42f, Offset(c2x, cy))
      drawCircle(secondaryColor, 42f, Offset(c2x, cy), style = Stroke(4f))
      // Dot convention markers
      drawCircle(warnColor, 8f, Offset(c1x, cy - 54f))
      drawCircle(warnColor, 8f, Offset(c2x, if (r.isAiding) cy - 54f else cy + 54f))
      drawBarPair(
        values = listOf(s.rlLMh, s.rlL2Mh, r.coupled.mutualInductanceH * 1e3, r.effectiveSeriesH * 1e3),
        barColors = listOf(accentColor, secondaryColor, warnColor, successColor),
        axisColor = axisColor,
      )
    }

    else -> drawCurrentCi20Stage(mode, s, accentColor, axisColor, warnColor, successColor, secondaryColor)
  }
}
