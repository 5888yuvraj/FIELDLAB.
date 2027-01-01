package com.example.ui.circuits

import com.example.physics.circuits.AcAndTransientsFacade
import com.example.physics.circuits.CircuitResult
import com.example.physics.circuits.CurrentFundamentalsFacade
import kotlin.math.abs

internal fun resetCi21State(mode: CurrentMode, s: CurrentUiState, d: CurrentUiState): CurrentUiState = when (mode) {
  CurrentMode.RC_CIRCUITS,
  CurrentMode.RC_TIME_CONSTANT -> s.copy(rcParallel = false, voltageV = 10.0, rcParallelCurrentMa = 10.0, rcROhm = 1000.0, rcCUf = 100.0, rcProbeTau = 1.0, rcInitialV = 0.0)
  CurrentMode.RL_CIRCUITS,
  CurrentMode.RL_TIME_CONSTANT -> s.copy(voltageV = 12.0, rlROhm = 10.0, rlLMh = 200.0, rlInitialA = 0.0, rcProbeTau = 1.0)
  CurrentMode.LC_OSCILLATIONS -> s.copy(rlLMh = 100.0, rcCUf = 100.0, voltageV = 10.0, lcProbeFraction = 0.25)
  CurrentMode.RLC_CIRCUITS,
  CurrentMode.DAMPED_OSCILLATIONS,
  CurrentMode.TRANSIENT_RESPONSE,
  CurrentMode.SECOND_ORDER_ANALYSIS -> s.copy(rlcParallel = false, rlcROhm = 20.0, rlLMh = 100.0, rcCUf = 100.0, voltageV = 10.0, rlcStepMode = true)
  CurrentMode.FIRST_ORDER_ANALYSIS -> s.copy(pulseIsRl = false, rcROhm = 1000.0, rcCUf = 100.0, rlROhm = 10.0, rlLMh = 200.0, voltageV = 10.0, pulseWidthTau = 1.5)
  CurrentMode.AC_FUNDAMENTALS,
  CurrentMode.SINUSOIDAL_VI,
  CurrentMode.PEAK_RMS,
  CurrentMode.AC_FREQ_PHASE -> s.copy(acVPeakV = 170.0, acIPeakA = 5.0, acFreqHz = 60.0, acPhaseDeg = 30.0, acDcOffsetV = 0.0)
  CurrentMode.AC_RESISTORS,
  CurrentMode.AC_CAPACITORS,
  CurrentMode.AC_INDUCTORS,
  CurrentMode.CAPACITIVE_REACTANCE,
  CurrentMode.INDUCTIVE_REACTANCE -> s.copy(acFreqHz = 100.0, acVRmsV = 12.0, r1Ohm = 50.0, rcCUf = 47.0, rlLMh = 100.0)
  CurrentMode.IMPEDANCE,
  CurrentMode.PHASOR_DIAGRAMS -> s.copy(rlcParallel = false, acFreqHz = 60.0, rlcROhm = 40.0, rlLMh = 150.0, rcCUf = 80.0, acVRmsV = 120.0)
  CurrentMode.SERIES_RLC -> s.copy(rlcParallel = false, rlcROhm = 25.0, rlLMh = 100.0, rcCUf = 25.0, acFreqHz = 100.0, acVRmsV = 24.0, rlcSweepSpanMax = 4.0)
  CurrentMode.PARALLEL_RLC -> s.copy(rlcParallel = true, rlcROhm = 150.0, rlLMh = 100.0, rcCUf = 25.0, acFreqHz = 100.0, acVRmsV = 24.0, rlcSweepSpanMax = 4.0)
  CurrentMode.ELECTRICAL_RESONANCE -> s.copy(rlcParallel = false, rlcROhm = 20.0, rlLMh = 100.0, rcCUf = 25.0, acFreqHz = 100.0, acVRmsV = 24.0, rlcSweepSpanMax = 4.0)
  CurrentMode.AC_POWER,
  CurrentMode.POWER_FACTOR,
  CurrentMode.REAL_REACTIVE_APPARENT,
  CurrentMode.POWER_FACTOR_CORRECTION -> s.copy(acVRmsV = 120.0, acIRmsA = 10.0, acPhaseDeg = 45.0, acFreqHz = 60.0, targetPf = 0.95)
  CurrentMode.TRANSFORMERS -> s.copy(
    xfmrPractical = false,
    xfmrN1 = 100.0,
    xfmrN2 = 200.0,
    acVRmsV = 120.0,
    rLoadOhm = 50.0,
    xfmrRWindingOhm = 2.0,
    xfmrXLeakOhm = 3.0,
    xfmrRCoreOhm = 1500.0,
    xfmrXMagOhm = 800.0,
  )
  CurrentMode.MUTUAL_INDUCTION -> s.copy(rlLMh = 80.0, rlL2Mh = 120.0, couplingK = 0.75, acFreqHz = 60.0, acIPeakA = 2.0, coilsAiding = true)
  else -> resetCi20State(mode, s, d)
}

private fun safeFmt(pattern: String, value: Double): String =
  if (value.isFinite()) pattern.format(value) else "—"

internal fun metricsForCi21(mode: CurrentMode, s: CurrentUiState): Pair<List<CurrentMetric>, String> {
  val f: (Double) -> String = { CurrentFundamentalsFacade.formatSci(it) }
  return when (mode) {
    CurrentMode.RC_CIRCUITS, CurrentMode.RC_TIME_CONSTANT -> {
      val src = if (s.rcParallel) s.rcParallelCurrentMa else s.voltageV
      when (val res = AcAndTransientsFacade.evaluateRcCircuit(s.rcParallel, s.rcROhm, s.rcCUf, src, s.rcInitialV, s.rcProbeTau)) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          listOf(
            CurrentMetric("τ = RC", "%.1f".format(r.tauS * 1e3), "ms"),
            CurrentMetric("V_C(t)", "%.2f".format(r.probeVcV), "V"),
            CurrentMetric("Progress", "%.1f".format(r.pctCompleteAtProbe), "%"),
            CurrentMetric("MNA err", f(r.maxMnaErrorV), "V"),
          ) to "1τ = 63.2%%, 3τ = 95.0%%, 5τ = 99.3%% (%s)".format(if (r.isParallel) "Parallel RC" else "Series RC")
        }
      }
    }
    CurrentMode.RL_CIRCUITS, CurrentMode.RL_TIME_CONSTANT -> {
      when (val res = AcAndTransientsFacade.evaluateRlCircuit(s.rlROhm, s.rlLMh, s.voltageV, s.rlInitialA, s.rcProbeTau)) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          listOf(
            CurrentMetric("τ = L/R", "%.1f".format(r.tauS * 1e3), "ms"),
            CurrentMetric("I_L(t)", "%.3f".format(r.probeIA), "A"),
            CurrentMetric("V_L(t)", "%.2f".format(r.probeVlV), "V"),
            CurrentMetric("MNA err", f(r.maxMnaErrorA), "A"),
          ) to "Energy U_L = %.2f mJ; final steady current I_∞ = %.2f A".format(r.storedEnergyMj, r.finalIA)
        }
      }
    }
    CurrentMode.LC_OSCILLATIONS -> {
      when (val res = AcAndTransientsFacade.evaluateLcOscillation(s.rlLMh, s.rcCUf, s.voltageV, probeFraction = s.lcProbeFraction)) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          listOf(
            CurrentMetric("f₀", "%.1f".format(r.resonantFreqHz), "Hz"),
            CurrentMetric("V_C(t)", "%.2f".format(r.probeVcV), "V"),
            CurrentMetric("I_L(t)", "%.1f".format(r.probeIMa), "mA"),
            CurrentMetric("Total E", "%.2f".format(r.totalEnergyMj), "mJ"),
          ) to "t = %.2f ms (T = %.2f ms); energy drift = %s mJ".format(r.probeTimeMs, r.periodMs, f(r.maxEnergyDriftMj))
        }
      }
    }
    CurrentMode.RLC_CIRCUITS, CurrentMode.DAMPED_OSCILLATIONS, CurrentMode.TRANSIENT_RESPONSE, CurrentMode.SECOND_ORDER_ANALYSIS -> {
      when (val res = AcAndTransientsFacade.evaluateRlcTransient(s.rlcParallel, s.rlcROhm, s.rlLMh, s.rcCUf, s.voltageV, s.rlcStepMode)) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          val modeLabel = "${if (r.isParallel) "Parallel" else "Series"} ${if (r.isStepResponse) "step" else "natural"}"
          listOf(
            CurrentMetric("Regime", r.regime.name.replace('_', ' '), ""),
            CurrentMetric("ζ", "%.3f".format(r.zeta), ""),
            CurrentMetric("ω₀", "%.1f".format(r.omega0RadPerS), "rad/s"),
            CurrentMetric("MNA err", f(r.maxMnaErrorV), "V"),
          ) to (r.logDecrement?.let { "$modeLabel · δ = %.3f; Q = %.2f".format(it, r.qualityFactorQ ?: 0.0) } ?: "$modeLabel · no overshoot (α = %.1f Np/s)".format(r.alphaNeperPerS))
        }
      }
    }
    CurrentMode.FIRST_ORDER_ANALYSIS -> {
      val res = if (s.pulseIsRl) {
        AcAndTransientsFacade.evaluateFirstOrderPulse(true, s.rlROhm, s.rlLMh, s.voltageV, s.pulseWidthTau)
      } else {
        AcAndTransientsFacade.evaluateFirstOrderPulse(false, s.rcROhm, s.rcCUf, s.voltageV, s.pulseWidthTau)
      }
      when (res) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          val unit = if (r.isRl) "A" else "V"
          listOf(
            CurrentMetric("τ", "%.1f".format(r.tauS * 1e3), "ms"),
            CurrentMetric("Edge val", "%.2f".format(r.valueAtEdge), unit),
            CurrentMetric("Δ edge", f(r.edgeDiscontinuity), unit),
            CurrentMetric("Continuous", if (r.isContinuousAcrossEdge) "Yes" else "No", ""),
          ) to "1st-order %s pulse; end value = %.2f %s".format(if (r.isRl) "RL" else "RC", r.finalValue, unit)
        }
      }
    }
    CurrentMode.AC_FUNDAMENTALS, CurrentMode.SINUSOIDAL_VI, CurrentMode.PEAK_RMS, CurrentMode.AC_FREQ_PHASE -> {
      when (val res = AcAndTransientsFacade.evaluateSinusoidalAc(s.acVPeakV, s.acIPeakA, s.acFreqHz, s.acPhaseDeg, s.acDcOffsetV)) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          listOf(
            CurrentMetric("V_rms", safeFmt("%.1f", r.vRmsV), "V"),
            CurrentMetric("V_pp", safeFmt("%.1f", r.vPeakToPeakV), "V"),
            CurrentMetric("I_rms / I_pk", "${safeFmt("%.2f", r.iRmsA)} / ${safeFmt("%.2f", r.iPeakA)}", "A"),
            CurrentMetric("Rect. avg", safeFmt("%.1f", r.vHalfCycleRectAvgV), "V"),
          ) to "%s (Δt = %.2f ms) · f = %.0f Hz · T = %.2f ms · ω = %.0f rad/s".format(
            r.phaseRelationshipLabel, r.timeShiftMs, r.frequencyHz, r.periodMs, r.omegaRadPerS,
          )
        }
      }
    }
    CurrentMode.AC_RESISTORS, CurrentMode.AC_CAPACITORS, CurrentMode.AC_INDUCTORS, CurrentMode.CAPACITIVE_REACTANCE, CurrentMode.INDUCTIVE_REACTANCE -> {
      val comp = when (mode) {
        CurrentMode.AC_RESISTORS -> AcAndTransientsFacade.AcComponentType.RESISTOR
        CurrentMode.AC_CAPACITORS, CurrentMode.CAPACITIVE_REACTANCE -> AcAndTransientsFacade.AcComponentType.CAPACITOR
        else -> AcAndTransientsFacade.AcComponentType.INDUCTOR
      }
      when (val res = AcAndTransientsFacade.evaluateSingleComponentAc(comp, s.acVRmsV, s.acFreqHz, s.r1Ohm, s.rcCUf, s.rlLMh)) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          listOf(
            CurrentMetric("|Z|", safeFmt("%.2f", r.magnitudeOhm), "Ω"),
            CurrentMetric("Reactance X", safeFmt("%+.2f", r.reactanceOhm), "Ω"),
            CurrentMetric("Phase φ", safeFmt("%+.0f", r.phaseDeg), "°"),
            CurrentMetric("I_rms", safeFmt("%.3f", r.iRmsA), "A"),
          ) to "${r.phaseRelation} · P_avg = ${safeFmt("%.1f", r.avgPowerW)} W (e^{+jωt} convention)"
        }
      }
    }
    CurrentMode.IMPEDANCE, CurrentMode.PHASOR_DIAGRAMS -> {
      when (val res = AcAndTransientsFacade.evaluateImpedanceAndPhasors(s.rlcParallel, s.acVRmsV, s.acFreqHz, s.rlcROhm, s.rlLMh, s.rcCUf)) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          listOf(
            CurrentMetric("|Z|", safeFmt("%.2f", r.magnitudeOhm), "Ω"),
            CurrentMetric("∠Z", safeFmt("%+.1f", r.phaseDeg), "°"),
            CurrentMetric("I_rms", safeFmt("%.3f", r.sourceCurrentRms.abs()), "A"),
            CurrentMetric("MNA err", f(r.mnaErrorA), "A"),
          ) to "Rect Z = ${safeFmt("%.1f", r.impedance.re)} ${safeFmt("%+.1f", r.impedance.im)}j Ω  ·  Y = ${safeFmt("%.3f", r.admittance.re)} ${safeFmt("%+.3f", r.admittance.im)}j S"
        }
      }
    }
    CurrentMode.SERIES_RLC, CurrentMode.PARALLEL_RLC, CurrentMode.ELECTRICAL_RESONANCE -> {
      val isPar = when (mode) {
        CurrentMode.SERIES_RLC -> false
        CurrentMode.PARALLEL_RLC -> true
        else -> s.rlcParallel
      }
      when (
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
      ) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          val windowNote = if (r.isWithinSweepWindow) "" else " · f outside sweep window"
          val resLabel = if (r.isAtResonance) " · AT RESONANCE" else ""
          listOf(
            CurrentMetric("f₀", safeFmt("%.1f", r.resonance.resonantFreqHz), "Hz"),
            CurrentMetric("Q factor", safeFmt("%.2f", r.resonance.qualityFactorQ), ""),
            CurrentMetric("BW", safeFmt("%.1f", r.resonance.bandwidthHz), "Hz"),
            CurrentMetric("|Z(f)|", safeFmt("%.1f", r.operatingZMagOhm), "Ω"),
          ) to (if (isPar) "Parallel RLC: max |Z| = R, min I at f₀" else "Series RLC: min |Z| = R, max I at f₀") + resLabel + windowNote
        }
      }
    }
    CurrentMode.AC_POWER, CurrentMode.POWER_FACTOR, CurrentMode.REAL_REACTIVE_APPARENT, CurrentMode.POWER_FACTOR_CORRECTION -> {
      when (val res = AcAndTransientsFacade.evaluateAcPowerAndPfc(s.acVRmsV, s.acIRmsA, s.acPhaseDeg, s.acFreqHz, s.targetPf)) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          val pfcNote = r.pfc?.let {
            "PFC C = ${safeFmt("%.1f", it.capacitanceF * 1e6)} µF cuts I_rms: ${safeFmt("%.2f", it.originalCurrentRmsA)} → ${safeFmt("%.2f", it.correctedCurrentRmsA)} A"
          } ?: r.statusNote
          listOf(
            CurrentMetric("Real P", safeFmt("%.0f", r.power.realPowerW), "W"),
            CurrentMetric("Reactive Q", safeFmt("%+.0f", r.power.reactivePowerVar), "var"),
            CurrentMetric("Apparent S", safeFmt("%.0f", r.power.apparentPowerVA), "VA"),
            CurrentMetric("PF cos φ", safeFmt("%.3f", abs(r.power.powerFactor)), ""),
          ) to pfcNote
        }
      }
    }
    CurrentMode.TRANSFORMERS -> {
      when (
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
      ) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          val note = if (r.isPractical) {
            "Practical equiv (R_w+jX_l, R_c||jX_m): I_c=${safeFmt("%.3f", r.iCoreRmsA)} A, I_m=${safeFmt("%.3f", r.iMagRmsA)} A, Q_m=${safeFmt("%.1f", r.qMagVar)} var"
          } else {
            "Ideal lossless: V₂/V₁ = N₂/N₁ = ${safeFmt("%.2f", r.turnsRatio)}, Z_ref = ${safeFmt("%.1f", r.reflectedZOhm)} Ω"
          }
          listOf(
            CurrentMetric("V₂ rms", safeFmt("%.1f", r.vSecondaryRmsV), "V"),
            CurrentMetric("I₁/I₂ rms", "${safeFmt("%.2f", r.iPrimaryRmsA)} / ${safeFmt("%.2f", r.iSecondaryRmsA)}", "A"),
            CurrentMetric("Efficiency", safeFmt("%.1f", r.efficiencyPct), "%"),
            CurrentMetric("Reg. %", safeFmt("%.1f", r.voltageRegulationPct), "%"),
          ) to note
        }
      }
    }
    CurrentMode.MUTUAL_INDUCTION -> {
      when (val res = AcAndTransientsFacade.evaluateMutualInduction(s.rlLMh, s.rlL2Mh, s.couplingK, s.acFreqHz, s.acIPeakA, s.coilsAiding)) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to AcAndTransientsFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          val signLabel = if (r.isAiding) "Aiding (+2M, +jωM I₁)" else "Opposing (−2M, −jωM I₁)"
          listOf(
            CurrentMetric("M = k√L₁L₂", safeFmt("%.1f", r.coupled.mutualInductanceH * 1e3), "mH"),
            CurrentMetric("L_eq", safeFmt("%.1f", r.effectiveSeriesH * 1e3), "mH"),
            CurrentMetric("e₂ pk / rms", "${safeFmt("%.1f", r.inducedEmf2PeakV)} / ${safeFmt("%.1f", r.inducedEmf2RmsV)}", "V"),
            CurrentMetric("Passive", if (r.isPassiveAndStable) "det(L) ≥ 0" else "Invalid", ""),
          ) to "$signLabel · I₁ = ${safeFmt("%.2f", r.i1PeakA)} A pk (${safeFmt("%.2f", r.i1RmsA)} A rms)"
        }
      }
    }
    else -> metricsForCi20(mode, s)
  }
}
