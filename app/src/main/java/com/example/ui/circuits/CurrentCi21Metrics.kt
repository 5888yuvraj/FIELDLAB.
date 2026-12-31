package com.example.ui.circuits

import com.example.physics.circuits.AcAndTransientsFacade
import com.example.physics.circuits.CurrentFundamentalsFacade
import kotlin.math.abs

internal fun resetCi21State(mode: CurrentMode, s: CurrentUiState, d: CurrentUiState): CurrentUiState = when (mode) {
  CurrentMode.RC_CIRCUITS,
  CurrentMode.RC_TIME_CONSTANT -> s.copy(rcParallel = false, voltageV = 10.0, rcROhm = 1000.0, rcCUf = 100.0, rcProbeTau = 1.0, rcInitialV = 0.0)
  CurrentMode.RL_CIRCUITS,
  CurrentMode.RL_TIME_CONSTANT -> s.copy(voltageV = 12.0, rlROhm = 10.0, rlLMh = 200.0, rlInitialA = 0.0, rcProbeTau = 1.0)
  CurrentMode.LC_OSCILLATIONS -> s.copy(rlLMh = 100.0, rcCUf = 100.0, voltageV = 10.0, rcProbeTau = 0.25)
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
  CurrentMode.INDUCTIVE_REACTANCE -> s.copy(acFreqHz = 100.0, acVPeakV = 12.0, r1Ohm = 50.0, rcCUf = 47.0, rlLMh = 100.0)
  CurrentMode.IMPEDANCE,
  CurrentMode.PHASOR_DIAGRAMS -> s.copy(rlcParallel = false, acFreqHz = 60.0, rlcROhm = 40.0, rlLMh = 150.0, rcCUf = 80.0, acVPeakV = 120.0)
  CurrentMode.SERIES_RLC -> s.copy(rlcParallel = false, rlcROhm = 25.0, rlLMh = 100.0, rcCUf = 25.0, acFreqHz = 100.0, acVPeakV = 24.0)
  CurrentMode.PARALLEL_RLC -> s.copy(rlcParallel = true, rlcROhm = 150.0, rlLMh = 100.0, rcCUf = 25.0, acFreqHz = 100.0, acVPeakV = 24.0)
  CurrentMode.ELECTRICAL_RESONANCE -> s.copy(rlcParallel = false, rlcROhm = 20.0, rlLMh = 100.0, rcCUf = 25.0, acFreqHz = 100.0, acVPeakV = 24.0)
  CurrentMode.AC_POWER,
  CurrentMode.POWER_FACTOR,
  CurrentMode.REAL_REACTIVE_APPARENT,
  CurrentMode.POWER_FACTOR_CORRECTION -> s.copy(acVPeakV = 120.0, acIPeakA = 10.0, acPhaseDeg = 45.0, acFreqHz = 60.0, targetPf = 0.95)
  CurrentMode.TRANSFORMERS -> s.copy(xfmrPractical = false, xfmrN1 = 100.0, xfmrN2 = 200.0, acVPeakV = 120.0, rLoadOhm = 50.0)
  CurrentMode.MUTUAL_INDUCTION -> s.copy(rlLMh = 80.0, rlL2Mh = 120.0, couplingK = 0.75, acFreqHz = 60.0, acIPeakA = 2.0, coilsAiding = true)
  else -> resetCi20State(mode, s, d)
}

internal fun metricsForCi21(mode: CurrentMode, s: CurrentUiState): Pair<List<CurrentMetric>, String> {
  val f: (Double) -> String = { CurrentFundamentalsFacade.formatSci(it) }
  return when (mode) {
    CurrentMode.RC_CIRCUITS, CurrentMode.RC_TIME_CONSTANT -> {
      val src = if (s.rcParallel) s.voltageV else s.voltageV
      val r = AcAndTransientsFacade.evaluateRcCircuit(s.rcParallel, s.rcROhm, s.rcCUf, src, s.rcInitialV, s.rcProbeTau)
      listOf(
        CurrentMetric("τ = RC", "%.1f".format(r.tauS * 1e3), "ms"),
        CurrentMetric("V_C(t)", "%.2f".format(r.probeVcV), "V"),
        CurrentMetric("Progress", "%.1f".format(r.pctCompleteAtProbe), "%"),
        CurrentMetric("MNA err", f(r.maxMnaErrorV), "V"),
      ) to "1τ = 63.2%, 3τ = 95.0%, 5τ = 99.3% (%s)".format(if (r.isParallel) "Parallel RC" else "Series RC")
    }
    CurrentMode.RL_CIRCUITS, CurrentMode.RL_TIME_CONSTANT -> {
      val r = AcAndTransientsFacade.evaluateRlCircuit(s.rlROhm, s.rlLMh, s.voltageV, s.rlInitialA, s.rcProbeTau)
      listOf(
        CurrentMetric("τ = L/R", "%.1f".format(r.tauS * 1e3), "ms"),
        CurrentMetric("I_L(t)", "%.3f".format(r.probeIA), "A"),
        CurrentMetric("V_L(t)", "%.2f".format(r.probeVlV), "V"),
        CurrentMetric("MNA err", f(r.maxMnaErrorA), "A"),
      ) to "Energy U_L = %.2f mJ; final steady current I_∞ = %.2f A".format(r.storedEnergyMj, r.finalIA)
    }
    CurrentMode.LC_OSCILLATIONS -> {
      val r = AcAndTransientsFacade.evaluateLcOscillation(s.rlLMh, s.rcCUf, s.voltageV, probeFraction = s.rcProbeTau.coerceIn(0.0, 1.0))
      listOf(
        CurrentMetric("f₀", "%.1f".format(r.resonantFreqHz), "Hz"),
        CurrentMetric("Period T", "%.2f".format(r.periodMs), "ms"),
        CurrentMetric("Total E", "%.2f".format(r.totalEnergyMj), "mJ"),
        CurrentMetric("Drift", f(r.maxEnergyDriftMj), "mJ"),
      ) to "Ideal lossless LC continuously swaps U_E = ½CV² and U_M = ½LI²"
    }
    CurrentMode.RLC_CIRCUITS, CurrentMode.DAMPED_OSCILLATIONS, CurrentMode.TRANSIENT_RESPONSE, CurrentMode.SECOND_ORDER_ANALYSIS -> {
      val r = AcAndTransientsFacade.evaluateRlcTransient(s.rlcParallel, s.rlcROhm, s.rlLMh, s.rcCUf, s.voltageV, s.rlcStepMode)
      listOf(
        CurrentMetric("Regime", r.regime.name.replace('_', ' '), ""),
        CurrentMetric("ζ", "%.3f".format(r.zeta), ""),
        CurrentMetric("ω₀", "%.1f".format(r.omega0RadPerS), "rad/s"),
        CurrentMetric("MNA err", f(r.maxMnaErrorV), "V"),
      ) to (r.logDecrement?.let { "Underdamped log decrement δ = %.3f; Q = %.2f".format(it, r.qualityFactorQ ?: 0.0) } ?: "No oscillatory overshoot (α = %.1f Np/s)".format(r.alphaNeperPerS))
    }
    CurrentMode.FIRST_ORDER_ANALYSIS -> {
      val r = if (s.pulseIsRl) {
        AcAndTransientsFacade.evaluateFirstOrderPulse(true, s.rlROhm, s.rlLMh, s.voltageV, s.pulseWidthTau)
      } else {
        AcAndTransientsFacade.evaluateFirstOrderPulse(false, s.rcROhm, s.rcCUf, s.voltageV, s.pulseWidthTau)
      }
      val unit = if (r.isRl) "A" else "V"
      listOf(
        CurrentMetric("τ", "%.1f".format(r.tauS * 1e3), "ms"),
        CurrentMetric("Edge val", "%.2f".format(r.valueAtEdge), unit),
        CurrentMetric("End val", "%.2f".format(r.finalValue), unit),
        CurrentMetric("Continuous", if (r.isContinuousAcrossEdge) "Yes" else "No", ""),
      ) to "Piecewise-constant pulse preserves continuity of %s across switch edge".format(if (r.isRl) "I_L" else "V_C")
    }
    CurrentMode.AC_FUNDAMENTALS, CurrentMode.SINUSOIDAL_VI, CurrentMode.PEAK_RMS, CurrentMode.AC_FREQ_PHASE -> {
      val r = AcAndTransientsFacade.evaluateSinusoidalAc(s.acVPeakV, s.acIPeakA, s.acFreqHz, s.acPhaseDeg, s.acDcOffsetV)
      listOf(
        CurrentMetric("V_rms", "%.1f".format(r.vRmsV), "V"),
        CurrentMetric("V_pp", "%.1f".format(r.vPeakToPeakV), "V"),
        CurrentMetric("Full avg", "%.1f".format(r.vFullCycleAvgV), "V"),
        CurrentMetric("Rect. avg", "%.1f".format(r.vHalfCycleRectAvgV), "V"),
      ) to "%s · f = %.0f Hz · T = %.2f ms · ω = %.0f rad/s".format(r.phaseRelationshipLabel, r.frequencyHz, r.periodMs, r.omegaRadPerS)
    }
    CurrentMode.AC_RESISTORS, CurrentMode.AC_CAPACITORS, CurrentMode.AC_INDUCTORS, CurrentMode.CAPACITIVE_REACTANCE, CurrentMode.INDUCTIVE_REACTANCE -> {
      val comp = when (mode) {
        CurrentMode.AC_RESISTORS -> AcAndTransientsFacade.AcComponentType.RESISTOR
        CurrentMode.AC_CAPACITORS, CurrentMode.CAPACITIVE_REACTANCE -> AcAndTransientsFacade.AcComponentType.CAPACITOR
        else -> AcAndTransientsFacade.AcComponentType.INDUCTOR
      }
      val r = AcAndTransientsFacade.evaluateSingleComponentAc(comp, s.acVPeakV, s.acFreqHz, s.r1Ohm, s.rcCUf, s.rlLMh)
      listOf(
        CurrentMetric("|Z|", "%.2f".format(r.magnitudeOhm), "Ω"),
        CurrentMetric("Reactance X", "%+.2f".format(r.reactanceOhm), "Ω"),
        CurrentMetric("Phase φ", "%+.0f".format(r.phaseDeg), "°"),
        CurrentMetric("I_rms", "%.3f".format(r.iRmsA), "A"),
      ) to "${r.phaseRelation} (e^{+jωt} convention)"
    }
    CurrentMode.IMPEDANCE, CurrentMode.PHASOR_DIAGRAMS -> {
      val r = AcAndTransientsFacade.evaluateImpedanceAndPhasors(s.rlcParallel, s.acVPeakV, s.acFreqHz, s.rlcROhm, s.rlLMh, s.rcCUf)
      listOf(
        CurrentMetric("|Z|", "%.2f".format(r.magnitudeOhm), "Ω"),
        CurrentMetric("∠Z", "%+.1f".format(r.phaseDeg), "°"),
        CurrentMetric("I_rms", "%.3f".format(r.sourceCurrentRms.abs()), "A"),
        CurrentMetric("MNA err", f(r.mnaErrorA), "A"),
      ) to "Rect Z = %.1f %+.1fj Ω  ·  Y = %.3f %+.3fj S".format(r.impedance.re, r.impedance.im, r.admittance.re, r.admittance.im)
    }
    CurrentMode.SERIES_RLC, CurrentMode.PARALLEL_RLC, CurrentMode.ELECTRICAL_RESONANCE -> {
      val isPar = when (mode) {
        CurrentMode.SERIES_RLC -> false
        CurrentMode.PARALLEL_RLC -> true
        else -> s.rlcParallel
      }
      val r = AcAndTransientsFacade.evaluateRlcResonanceSweep(isPar, s.acVPeakV, s.rlcROhm, s.rlLMh, s.rcCUf, s.acFreqHz)
      listOf(
        CurrentMetric("f₀", "%.1f".format(r.resonance.resonantFreqHz), "Hz"),
        CurrentMetric("Q factor", "%.2f".format(r.resonance.qualityFactorQ), ""),
        CurrentMetric("BW", "%.1f".format(r.resonance.bandwidthHz), "Hz"),
        CurrentMetric("|Z(f)|", "%.1f".format(r.operatingZMagOhm), "Ω"),
      ) to if (isPar) "Parallel resonance maximizes |Z| = R and minimizes source I" else "Series resonance minimizes |Z| = R and maximizes I"
    }
    CurrentMode.AC_POWER, CurrentMode.POWER_FACTOR, CurrentMode.REAL_REACTIVE_APPARENT, CurrentMode.POWER_FACTOR_CORRECTION -> {
      val r = AcAndTransientsFacade.evaluateAcPowerAndPfc(s.acVPeakV, s.acIPeakA, s.acPhaseDeg, s.acFreqHz, s.targetPf)
      val pfcNote = r.pfc?.let {
        "PFC C = %.1f µF cuts I_rms: %.2f → %.2f A".format(it.capacitanceF * 1e6, it.originalCurrentRmsA, it.correctedCurrentRmsA)
      } ?: r.statusNote
      listOf(
        CurrentMetric("Real P", "%.0f".format(r.power.realPowerW), "W"),
        CurrentMetric("Reactive Q", "%+.0f".format(r.power.reactivePowerVar), "var"),
        CurrentMetric("Apparent S", "%.0f".format(r.power.apparentPowerVA), "VA"),
        CurrentMetric("PF cos φ", "%.3f".format(abs(r.power.powerFactor)), ""),
      ) to pfcNote
    }
    CurrentMode.TRANSFORMERS -> {
      val r = AcAndTransientsFacade.evaluateTransformer(s.xfmrPractical, s.xfmrN1, s.xfmrN2, s.acVPeakV, s.rLoadOhm)
      listOf(
        CurrentMetric("V₂ rms", "%.1f".format(r.vSecondaryRmsV), "V"),
        CurrentMetric("I₁ / I₂", "%.2f / %.2f".format(r.iPrimaryRmsA, r.iSecondaryRmsA), "A"),
        CurrentMetric("Efficiency", "%.1f".format(r.efficiencyPct), "%"),
        CurrentMetric("Reg. %", "%.1f".format(r.voltageRegulationPct), "%"),
      ) to if (r.isPractical) "Practical approx (winding R + leakage X + core loss R_c)" else "Ideal lossless transformer: V₂/V₁ = N₂/N₁, Z_ref = Z_L/a²"
    }
    CurrentMode.MUTUAL_INDUCTION -> {
      val r = AcAndTransientsFacade.evaluateMutualInduction(s.rlLMh, s.rlL2Mh, s.couplingK, s.acFreqHz, s.acIPeakA, s.coilsAiding)
      listOf(
        CurrentMetric("M = k√L₁L₂", "%.1f".format(r.coupled.mutualInductanceH * 1e3), "mH"),
        CurrentMetric("L_eq", "%.1f".format(r.effectiveSeriesH * 1e3), "mH"),
        CurrentMetric("e₂ peak", "%.1f".format(r.inducedEmf2PeakV), "V"),
        CurrentMetric("Passive", if (r.isPassiveAndStable) "det(L) ≥ 0" else "Invalid", ""),
      ) to if (r.isAiding) "Series aiding (dots same sense): L_eq = L₁ + L₂ + 2M" else "Series opposing (dots opposite): L_eq = L₁ + L₂ − 2M"
    }
    else -> metricsForCi20(mode, s)
  }
}
