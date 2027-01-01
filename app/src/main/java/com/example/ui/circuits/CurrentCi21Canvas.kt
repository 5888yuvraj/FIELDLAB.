package com.example.ui.circuits

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.physics.circuits.AcAndTransientsFacade
import com.example.physics.circuits.CircuitResult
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
      val src = if (s.rcParallel) s.rcParallelCurrentMa else s.voltageV
      val res = AcAndTransientsFacade.evaluateRcCircuit(s.rcParallel, s.rcROhm, s.rcCUf, src, s.rcInitialV, s.rcProbeTau)
      if (res is CircuitResult.Ok) {
        val r = res.value
        drawCurvePlot(
          xs = r.timesTau.toList(),
          series = listOf(r.analyticVcV.toList() to accentColor, r.mnaVcV.toList() to successColor),
          axisColor = axisColor,
          highlightX = s.rcProbeTau,
          highlightColor = warnColor,
        )
      }
    }

    CurrentMode.RL_CIRCUITS, CurrentMode.RL_TIME_CONSTANT -> {
      val res = AcAndTransientsFacade.evaluateRlCircuit(s.rlROhm, s.rlLMh, s.voltageV, s.rlInitialA, s.rcProbeTau)
      if (res is CircuitResult.Ok) {
        val r = res.value
        drawCurvePlot(
          xs = r.timesTau.toList(),
          series = listOf(r.analyticIA.toList() to accentColor, r.mnaIA.toList() to successColor),
          axisColor = axisColor,
          highlightX = s.rcProbeTau,
          highlightColor = warnColor,
        )
      }
    }

    CurrentMode.LC_OSCILLATIONS -> {
      val res = AcAndTransientsFacade.evaluateLcOscillation(s.rlLMh, s.rcCUf, s.voltageV, probeFraction = s.lcProbeFraction)
      if (res is CircuitResult.Ok) {
        val r = res.value
        drawCurvePlot(
          xs = r.timesMs.toList(),
          series = listOf(r.electricEnergyMj.toList() to accentColor, r.magneticEnergyMj.toList() to secondaryColor),
          axisColor = axisColor,
          highlightX = r.probeTimeMs,
          highlightColor = successColor,
        )
      }
    }

    CurrentMode.RLC_CIRCUITS, CurrentMode.DAMPED_OSCILLATIONS, CurrentMode.TRANSIENT_RESPONSE, CurrentMode.SECOND_ORDER_ANALYSIS -> {
      val res = AcAndTransientsFacade.evaluateRlcTransient(s.rlcParallel, s.rlcROhm, s.rlLMh, s.rcCUf, s.voltageV, s.rlcStepMode)
      if (res is CircuitResult.Ok) {
        val r = res.value
        drawCurvePlot(
          xs = r.timesMs.toList(),
          series = listOf(r.responseCurve.toList() to accentColor, r.mnaComparisonV.toList() to successColor),
          axisColor = axisColor,
        )
      }
    }

    CurrentMode.FIRST_ORDER_ANALYSIS -> {
      val res = if (s.pulseIsRl) {
        AcAndTransientsFacade.evaluateFirstOrderPulse(true, s.rlROhm, s.rlLMh, s.voltageV, s.pulseWidthTau)
      } else {
        AcAndTransientsFacade.evaluateFirstOrderPulse(false, s.rcROhm, s.rcCUf, s.voltageV, s.pulseWidthTau)
      }
      if (res is CircuitResult.Ok) {
        val r = res.value
        drawCurvePlot(
          xs = r.timesTau.toList(),
          series = listOf(r.stateValues.toList() to accentColor),
          axisColor = axisColor,
          highlightX = r.pulseWidthTau,
          highlightColor = warnColor,
        )
      }
    }

    CurrentMode.AC_FUNDAMENTALS, CurrentMode.SINUSOIDAL_VI, CurrentMode.PEAK_RMS, CurrentMode.AC_FREQ_PHASE -> {
      val res = AcAndTransientsFacade.evaluateSinusoidalAc(s.acVPeakV, s.acIPeakA, s.acFreqHz, s.acPhaseDeg, s.acDcOffsetV)
      if (res is CircuitResult.Ok) {
        val r = res.value
        drawCurvePlot(
          xs = r.timesMs.toList(),
          series = listOf(r.voltageTraceV.toList() to accentColor, r.currentTraceScaledV.toList() to successColor),
          axisColor = axisColor,
        )
      }
    }

    CurrentMode.AC_RESISTORS, CurrentMode.AC_CAPACITORS, CurrentMode.AC_INDUCTORS -> {
      val comp = when (mode) {
        CurrentMode.AC_RESISTORS -> AcAndTransientsFacade.AcComponentType.RESISTOR
        CurrentMode.AC_CAPACITORS -> AcAndTransientsFacade.AcComponentType.CAPACITOR
        else -> AcAndTransientsFacade.AcComponentType.INDUCTOR
      }
      val res = AcAndTransientsFacade.evaluateSingleComponentAc(comp, s.acVRmsV, s.acFreqHz, s.r1Ohm, s.rcCUf, s.rlLMh)
      if (res is CircuitResult.Ok) {
        val r = res.value
        drawCurvePlot(
          xs = r.timesMs.toList(),
          series = listOf(r.vWave.toList() to accentColor, r.iWaveScaled.toList() to secondaryColor),
          axisColor = axisColor,
        )
      }
    }

    CurrentMode.CAPACITIVE_REACTANCE, CurrentMode.INDUCTIVE_REACTANCE -> {
      val comp = if (mode == CurrentMode.CAPACITIVE_REACTANCE) AcAndTransientsFacade.AcComponentType.CAPACITOR else AcAndTransientsFacade.AcComponentType.INDUCTOR
      val res = AcAndTransientsFacade.evaluateSingleComponentAc(comp, s.acVRmsV, s.acFreqHz, s.r1Ohm, s.rcCUf, s.rlLMh)
      if (res is CircuitResult.Ok) {
        val r = res.value
        drawCurvePlot(
          xs = r.freqsHz.toList(),
          series = listOf(r.zMagSweepOhm.toList() to accentColor),
          axisColor = axisColor,
          highlightX = s.acFreqHz,
          highlightColor = warnColor,
        )
      }
    }

    CurrentMode.IMPEDANCE, CurrentMode.PHASOR_DIAGRAMS -> {
      val res = AcAndTransientsFacade.evaluateImpedanceAndPhasors(s.rlcParallel, s.acVRmsV, s.acFreqHz, s.rlcROhm, s.rlLMh, s.rcCUf)
      if (res is CircuitResult.Ok) {
        val r = res.value
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val radius = min(size.width, size.height) * 0.38f
        drawCircle(axisColor.copy(alpha = 0.5f), radius, Offset(cx, cy), style = Stroke(2f))
        drawLine(axisColor, Offset(cx - radius * 1.1f, cy), Offset(cx + radius * 1.1f, cy), 2f)
        drawLine(axisColor, Offset(cx, cy - radius * 1.1f), Offset(cx, cy + radius * 1.1f), 2f)

        val maxMag = max(1e-6, r.phasorArrows.maxOf { it.second.abs() })
        val palette = listOf(successColor, secondaryColor, warnColor, accentColor)
        r.phasorArrows.forEachIndexed { i, (_, ph) ->
          val mag = ph.abs()
          if (mag > 1e-9) {
            val px = cx + (ph.re / maxMag).toFloat() * radius * 0.92f
            val py = cy - (ph.im / maxMag).toFloat() * radius * 0.92f
            drawArrow(Offset(cx, cy), Offset(px, py), palette[i % palette.size], 4.5f)
          }
        }
      }
    }

    CurrentMode.SERIES_RLC, CurrentMode.PARALLEL_RLC, CurrentMode.ELECTRICAL_RESONANCE -> {
      val isPar = when (mode) {
        CurrentMode.SERIES_RLC -> false
        CurrentMode.PARALLEL_RLC -> true
        else -> s.rlcParallel
      }
      val res = AcAndTransientsFacade.evaluateRlcResonanceSweep(
        isParallel = isPar,
        vRmsV = s.acVRmsV,
        rOhm = s.rlcROhm,
        lMh = s.rlLMh,
        cUf = s.rcCUf,
        operatingFreqHz = s.acFreqHz,
        sweepMinRatio = 1.0 / s.rlcSweepSpanMax.coerceAtLeast(1.5),
        sweepMaxRatio = s.rlcSweepSpanMax.coerceAtLeast(1.5),
      )
      if (res is CircuitResult.Ok) {
        val r = res.value
        val markerX = if (r.isWithinSweepWindow) r.operatingFreqHz else r.resonance.resonantFreqHz
        val markerColor = if (r.isWithinSweepWindow) warnColor else successColor
        drawCurvePlot(
          xs = r.sweepFreqsHz.toList(),
          series = listOf(r.sweepCurrentA.toList() to accentColor),
          axisColor = axisColor,
          highlightX = markerX,
          highlightColor = markerColor,
        )
      }
    }

    CurrentMode.AC_POWER, CurrentMode.POWER_FACTOR, CurrentMode.REAL_REACTIVE_APPARENT, CurrentMode.POWER_FACTOR_CORRECTION -> {
      val res = AcAndTransientsFacade.evaluateAcPowerAndPfc(s.acVRmsV, s.acIRmsA, s.acPhaseDeg, s.acFreqHz, s.targetPf)
      if (res is CircuitResult.Ok) {
        val r = res.value
        if (mode == CurrentMode.REAL_REACTIVE_APPARENT || mode == CurrentMode.POWER_FACTOR_CORRECTION) {
          // True RMS power triangle (P, Q, S) with no artificial positive clamp on P.
          val p = r.power.realPowerW.toFloat()
          val q = r.power.reactivePowerVar.toFloat()
          val absP = kotlin.math.abs(p)
          val absQ = kotlin.math.abs(q)
          val ox = if (p >= 0f) size.width * 0.22f else size.width * 0.78f
          val oy = when {
            q > 1e-3f -> size.height * 0.78f
            q < -1e-3f -> size.height * 0.24f
            else -> size.height * 0.52f
          }
          drawLine(axisColor.copy(alpha = 0.55f), Offset(size.width * 0.08f, oy), Offset(size.width * 0.92f, oy), 1.8f)
          drawLine(axisColor.copy(alpha = 0.55f), Offset(ox, size.height * 0.12f), Offset(ox, size.height * 0.88f), 1.8f)
          val denom = max(max(absP, absQ), 1f)
          val scale = min(size.width * 0.56f, size.height * 0.52f) / denom
          val pEnd = Offset(ox + p * scale, oy)
          val sEnd = Offset(ox + p * scale, oy - q * scale)
          if (absP > 1e-3f) drawArrow(Offset(ox, oy), pEnd, successColor, 5f)
          if (absQ > 1e-3f) drawArrow(pEnd, sEnd, warnColor, 5f)
          if (r.power.apparentPowerVA > 1e-6) drawArrow(Offset(ox, oy), sEnd, accentColor, 5.5f)
          r.pfc?.let { pfc ->
            val qNew = (r.correctedReactivePowerVar ?: (r.power.reactivePowerVar - pfc.requiredReactivePowerVar)).toFloat()
            val sNewEnd = Offset(ox + p * scale, oy - qNew * scale)
            drawArrow(Offset(ox, oy), sNewEnd, secondaryColor, 3.8f)
          }
        } else {
          drawCurvePlot(
            xs = r.timesMs.toList(),
            series = listOf(r.instantPowerW.toList() to accentColor),
            axisColor = axisColor,
          )
        }
      }
    }

    CurrentMode.TRANSFORMERS -> {
      val res = AcAndTransientsFacade.evaluateTransformer(
        isPractical = s.xfmrPractical,
        n1 = s.xfmrN1,
        n2 = s.xfmrN2,
        vPrimaryRmsV = s.acVRmsV,
        rLoadOhm = s.rLoadOhm,
        rWindingOhm = s.xfmrRWindingOhm,
        xLeakOhm = s.xfmrXLeakOhm,
        rCoreOhm = s.xfmrRCoreOhm,
        xMagOhm = s.xfmrXMagOhm,
      )
      if (res is CircuitResult.Ok) {
        val r = res.value
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val coreTop = cy - size.height * 0.30f
        val coreH = size.height * 0.60f
        // Primary & secondary leads
        drawLine(axisColor, Offset(cx - 120f, coreTop + 16f), Offset(cx - 50f, coreTop + 16f), 3f)
        drawLine(axisColor, Offset(cx - 120f, coreTop + coreH - 16f), Offset(cx - 50f, coreTop + coreH - 16f), 3f)
        drawLine(axisColor, Offset(cx + 50f, coreTop + 16f), Offset(cx + 120f, coreTop + 16f), 3f)
        drawLine(axisColor, Offset(cx + 50f, coreTop + coreH - 16f), Offset(cx + 120f, coreTop + coreH - 16f), 3f)
        // Laminated iron core legs
        drawRect(axisColor.copy(alpha = 0.55f), Offset(cx - 18f, coreTop), Size(12f, coreH))
        drawRect(axisColor.copy(alpha = 0.55f), Offset(cx + 6f, coreTop), Size(12f, coreH))
        // Practical excitation branch shunt indicator (R_c || jX_m)
        if (r.isPractical) {
          val shuntX = cx - 98f
          drawLine(warnColor.copy(alpha = 0.8f), Offset(shuntX, coreTop + 16f), Offset(shuntX, coreTop + coreH - 16f), 2.5f)
          drawRect(warnColor.copy(alpha = 0.25f), Offset(shuntX - 10f, cy - 22f), Size(20f, 44f))
          drawRect(warnColor, Offset(shuntX - 10f, cy - 22f), Size(20f, 44f), style = Stroke(2f))
        }
        // Primary & secondary coil loops
        val n1Loops = (s.xfmrN1 / 40.0).toInt().coerceIn(3, 8)
        val n2Loops = (s.xfmrN2 / 40.0).toInt().coerceIn(3, 8)
        val loopSpan = coreH - 40f
        for (i in 0 until n1Loops) {
          val y = coreTop + 20f + i * (loopSpan / max(1, n1Loops - 1))
          drawArc(accentColor, 90f, 180f, false, Offset(cx - 72f, y - 10f), Size(48f, 20f), style = Stroke(4f, cap = StrokeCap.Round))
        }
        for (i in 0 until n2Loops) {
          val y = coreTop + 20f + i * (loopSpan / max(1, n2Loops - 1))
          drawArc(if (r.isPractical) warnColor else successColor, -90f, 180f, false, Offset(cx + 24f, y - 10f), Size(48f, 20f), style = Stroke(4f, cap = StrokeCap.Round))
        }
      }
    }

    CurrentMode.MUTUAL_INDUCTION -> {
      val res = AcAndTransientsFacade.evaluateMutualInduction(s.rlLMh, s.rlL2Mh, s.couplingK, s.acFreqHz, s.acIPeakA, s.coilsAiding)
      if (res is CircuitResult.Ok) {
        val r = res.value
        val cx = size.width * 0.5f
        // Upper band: coupled coils, flux links, and dot-convention markers (completely separate from bars)
        val coilCy = size.height * 0.30f
        val coilR = min(size.width * 0.09f, size.height * 0.14f)
        val maxGap = size.width * 0.44f
        val minGap = coilR * 2.25f
        val gap = (minGap + (1.0 - s.couplingK) * (maxGap - minGap)).toFloat()
        val c1x = cx - gap * 0.5f
        val c2x = cx + gap * 0.5f

        // Magnetic coupling arcs scaled by k
        if (s.couplingK > 0.02) {
          val fluxAlpha = (0.18 + 0.65 * s.couplingK).toFloat()
          val fluxW = (1.5 + 3.0 * s.couplingK).toFloat()
          val leftX = c1x + coilR * 0.3f
          val spanW = max(16f, (c2x - coilR * 0.3f) - leftX)
          drawArc(successColor.copy(alpha = fluxAlpha), 190f, 160f, false, Offset(leftX, coilCy - coilR * 1.1f), Size(spanW, coilR * 1.3f), style = Stroke(fluxW))
          drawArc(successColor.copy(alpha = fluxAlpha), 10f, 160f, false, Offset(leftX, coilCy - coilR * 0.2f), Size(spanW, coilR * 1.3f), style = Stroke(fluxW))
        }

        drawCircle(accentColor.copy(alpha = 0.20f), coilR, Offset(c1x, coilCy))
        drawCircle(accentColor, coilR, Offset(c1x, coilCy), style = Stroke(4f))
        drawCircle(secondaryColor.copy(alpha = 0.20f), coilR, Offset(c2x, coilCy))
        drawCircle(secondaryColor, coilR, Offset(c2x, coilCy), style = Stroke(4f))
        // Dot convention markers clearly offset from coil edges
        drawCircle(warnColor, 7.5f, Offset(c1x, coilCy - coilR - 12f))
        drawCircle(warnColor, 7.5f, Offset(c2x, if (r.isAiding) coilCy - coilR - 12f else coilCy + coilR + 12f))

        // Lower band: non-overlapping inductance comparison bars (L₁, L₂, M, L_eq)
        val dividerY = size.height * 0.56f
        val barBottom = size.height * 0.90f
        val barMaxH = barBottom - dividerY - 12f
        val values = listOf(s.rlLMh, s.rlL2Mh, r.coupled.mutualInductanceH * 1e3, r.effectiveSeriesH * 1e3)
        val colors = listOf(accentColor, secondaryColor, warnColor, successColor)
        val maxVal = max(1e-6, values.maxOrNull() ?: 1.0)
        drawLine(axisColor.copy(alpha = 0.6f), Offset(size.width * 0.12f, barBottom), Offset(size.width * 0.88f, barBottom), 2f)
        val barRegionW = size.width * 0.72f
        val slotW = barRegionW / values.size
        val barW = slotW * 0.56f
        values.forEachIndexed { idx, v ->
          val h = ((v / maxVal) * barMaxH).toFloat().coerceAtLeast(3f)
          val x = size.width * 0.14f + idx * slotW + (slotW - barW) * 0.5f
          drawRect(colors[idx], Offset(x, barBottom - h), Size(barW, h))
        }
      }
    }

    else -> drawCurrentCi20Stage(mode, s, accentColor, axisColor, warnColor, successColor, secondaryColor)
  }
}
