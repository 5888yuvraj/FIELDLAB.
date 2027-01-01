package com.example.ui.electronics

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.example.physics.circuits.CircuitResult
import com.example.physics.circuits.PowerSignalAndSpiceFacade
import com.example.physics.circuits.PowerSignalAndSpiceFacade.ConverterTopology
import com.example.physics.circuits.PowerSignalAndSpiceFacade.SpiceNetlist
import com.example.physics.circuits.PowerSignalAndSpiceFacade.SwitchLoad
import com.example.physics.circuits.PowerSignalAndSpiceFacade.TerminationMode
import com.example.physics.circuits.SystemsAndFiltersFacade
import com.example.physics.circuits.SystemsAndFiltersFacade.ActiveAlignment
import com.example.physics.circuits.SystemsAndFiltersFacade.FilterResponseType
import com.example.physics.circuits.SystemsAndFiltersFacade.LaplaceCircuitKind
import com.example.physics.circuits.SystemsAndFiltersFacade.TfPreset
import com.example.physics.circuits.ThreePhaseConnection
import com.example.physics.foundations.DcGainResult
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.electrostatics.ElectroSliderRow
import com.example.ui.electrostatics.drawBarPair
import com.example.ui.electrostatics.drawCurvePlot
import kotlin.math.log10

/**
 * Separate immutable state holder for Group `C-F` advanced circuit modes (`C103–C118`) so
 * [ElectronicsUiState] stays well below JVM's 255-slot constructor/copy method signature limit.
 */
@Immutable
data class ElectronicsAdvState(
  // Systems, Laplace, Filters & Control (C103–C110)
  val tfPreset: TfPreset = TfPreset.SECOND_ORDER,
  val tfGain: Double = 1.0,
  val tfOmegaN: Double = 8.0,
  val tfZeta: Double = 0.4,
  val tfZero: Double = 5.0,
  val laplaceKind: LaplaceCircuitKind = LaplaceCircuitKind.SERIES_RLC,
  val laplaceROhm: Double = 50.0,
  val laplaceLMh: Double = 10.0,
  val laplaceCUf: Double = 10.0,
  val freqF0Hz: Double = 500.0,
  val freqZeta: Double = 0.35,
  val freqProbeHz: Double = 450.0,
  val bodeGain: Double = 4.0,
  val bodeCorner1Hz: Double = 200.0,
  val bodeCorner2Hz: Double = 1500.0,
  val bodeAddZero: Boolean = false,
  val filterType: FilterResponseType = FilterResponseType.BAND_PASS,
  val filterOrder: Int = 2,
  val filterFcHz: Double = 1000.0,
  val filterQ: Double = 1.8,
  val activeAlign: ActiveAlignment = ActiveAlignment.BUTTERWORTH,
  val activeF0Hz: Double = 2000.0,
  val activeGbwMhz: Double = 1.0,
  val fbGainK: Double = 5.0,
  val fbBeta: Double = 0.8,
  val fbNegative: Boolean = true,
  val fbThirdOrder: Boolean = true,
  val pidKp: Double = 3.0,
  val pidKi: Double = 1.2,
  val pidKd: Double = 0.8,
  val pidPlantZeta: Double = 0.35,
  // Power, Three-Phase, Noise, SI & SPICE (C111–C118)
  val pwmDuty: Double = 0.4,
  val pwmFreqHz: Double = 1000.0,
  val pwmFilterCutHz: Double = 150.0,
  val swLoad: SwitchLoad = SwitchLoad.RC_CAP,
  val swFreqKhz: Double = 20.0,
  val swROnOhm: Double = 2.0,
  val swRLoadOhm: Double = 100.0,
  val convTopo: ConverterTopology = ConverterTopology.BUCK,
  val convVinV: Double = 24.0,
  val convDuty: Double = 0.5,
  val convLUh: Double = 47.0,
  val convCUf: Double = 22.0,
  val convLoadOhm: Double = 10.0,
  val tpConn: ThreePhaseConnection = ThreePhaseConnection.WYE,
  val tpLineV: Double = 400.0,
  val tpPhaseR: Double = 20.0,
  val tpPhaseX: Double = 12.0,
  val txVoltageKv: Double = 132.0,
  val txPowerMw: Double = 40.0,
  val txLoadPf: Double = 0.82,
  val txLengthKm: Double = 60.0,
  val noiseROhm: Double = 10000.0,
  val noiseBwKhz: Double = 20.0,
  val noiseTempK: Double = 300.0,
  val noiseIdcMa: Double = 1.0,
  val siZ0Ohm: Double = 50.0,
  val siRsOhm: Double = 15.0,
  val siRlOhm: Double = 1000.0,
  val siLengthCm: Double = 20.0,
  val siTerm: TerminationMode = TerminationMode.NONE,
  val spiceNetlist: SpiceNetlist = SpiceNetlist.RLC_RING_TRAN,
  val spiceROhm: Double = 1000.0,
  val spiceCUf: Double = 1.0,
  val spiceLMh: Double = 10.0,
  val spiceVsV: Double = 5.0,
)

private fun fmt(p: String, v: Double): String = if (v.isFinite()) p.format(v) else "—"
private fun sciFmt(v: Double): String = if (v.isFinite()) "%.2e".format(v) else "—"

internal fun resetCi23State(mode: ElectronicsMode, s: ElectronicsUiState): ElectronicsUiState {
  val d = ElectronicsAdvState()
  val a = s.adv
  val next = when (mode) {
    ElectronicsMode.TRANSFER_FUNCTIONS -> a.copy(tfPreset = d.tfPreset, tfGain = d.tfGain, tfOmegaN = d.tfOmegaN, tfZeta = d.tfZeta, tfZero = d.tfZero)
    ElectronicsMode.LAPLACE_CIRCUIT_ANALYSIS -> a.copy(laplaceKind = d.laplaceKind, laplaceROhm = d.laplaceROhm, laplaceLMh = d.laplaceLMh, laplaceCUf = d.laplaceCUf)
    ElectronicsMode.FREQUENCY_RESPONSE -> a.copy(freqF0Hz = d.freqF0Hz, freqZeta = d.freqZeta, freqProbeHz = d.freqProbeHz)
    ElectronicsMode.BODE_PLOTS -> a.copy(bodeGain = d.bodeGain, bodeCorner1Hz = d.bodeCorner1Hz, bodeCorner2Hz = d.bodeCorner2Hz, bodeAddZero = d.bodeAddZero)
    ElectronicsMode.FILTERS_TYPES -> a.copy(filterType = d.filterType, filterOrder = d.filterOrder, filterFcHz = d.filterFcHz, filterQ = d.filterQ)
    ElectronicsMode.ACTIVE_PASSIVE_FILTERS -> a.copy(activeAlign = d.activeAlign, activeF0Hz = d.activeF0Hz, activeGbwMhz = d.activeGbwMhz)
    ElectronicsMode.FEEDBACK_CIRCUITS -> a.copy(fbGainK = d.fbGainK, fbBeta = d.fbBeta, fbNegative = d.fbNegative, fbThirdOrder = d.fbThirdOrder)
    ElectronicsMode.CONTROL_SYSTEMS -> a.copy(pidKp = d.pidKp, pidKi = d.pidKi, pidKd = d.pidKd, pidPlantZeta = d.pidPlantZeta)
    ElectronicsMode.PWM -> a.copy(pwmDuty = d.pwmDuty, pwmFreqHz = d.pwmFreqHz, pwmFilterCutHz = d.pwmFilterCutHz)
    ElectronicsMode.SWITCHING_CIRCUITS -> a.copy(swLoad = d.swLoad, swFreqKhz = d.swFreqKhz, swROnOhm = d.swROnOhm, swRLoadOhm = d.swRLoadOhm)
    ElectronicsMode.POWER_ELECTRONICS -> a.copy(convTopo = d.convTopo, convVinV = d.convVinV, convDuty = d.convDuty, convLUh = d.convLUh, convCUf = d.convCUf, convLoadOhm = d.convLoadOhm)
    ElectronicsMode.THREE_PHASE_AC -> a.copy(tpConn = d.tpConn, tpLineV = d.tpLineV, tpPhaseR = d.tpPhaseR, tpPhaseX = d.tpPhaseX)
    ElectronicsMode.TRANSMISSION_DISTRIBUTION -> a.copy(txVoltageKv = d.txVoltageKv, txPowerMw = d.txPowerMw, txLoadPf = d.txLoadPf, txLengthKm = d.txLengthKm)
    ElectronicsMode.CIRCUIT_NOISE -> a.copy(noiseROhm = d.noiseROhm, noiseBwKhz = d.noiseBwKhz, noiseTempK = d.noiseTempK, noiseIdcMa = d.noiseIdcMa)
    ElectronicsMode.SIGNAL_INTEGRITY -> a.copy(siZ0Ohm = d.siZ0Ohm, siRsOhm = d.siRsOhm, siRlOhm = d.siRlOhm, siLengthCm = d.siLengthCm, siTerm = d.siTerm)
    ElectronicsMode.SPICE_SIMULATION -> a.copy(spiceNetlist = d.spiceNetlist, spiceROhm = d.spiceROhm, spiceCUf = d.spiceCUf, spiceLMh = d.spiceLMh, spiceVsV = d.spiceVsV)
    else -> a
  }
  return s.copy(adv = next)
}

internal fun metricsForCi23(mode: ElectronicsMode, ui: ElectronicsUiState): Pair<List<ElectronicsMetric>, String> {
  val s = ui.adv
  return when (mode) {
    ElectronicsMode.TRANSFER_FUNCTIONS -> when (val r = SystemsAndFiltersFacade.evaluateTransferFunction(s.tfPreset, s.tfGain, s.tfOmegaN, s.tfZeta, s.tfZero)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> {
        val dc = when (val g = r.value.dcGain) {
          is DcGainResult.Finite -> fmt("%.2f", g.gain)
          is DcGainResult.PoleAtOrigin -> "∞ (pole @ 0)"
        }
        listOf(
          ElectronicsMetric("Properness", r.value.properness.name),
          ElectronicsMetric("Stability", r.value.poleZero.stability.name.substringBefore("_")),
          ElectronicsMetric("DC Gain", dc),
          ElectronicsMetric("Peak y(t)", fmt("%.2f", r.value.peakStepValue)),
        ) to "H(s) = ${r.value.tf} · ${r.value.poleZero.poles.roots.size} pole(s), ${r.value.poleZero.zeros.roots.size} zero(s)"
      }
    }
    ElectronicsMode.LAPLACE_CIRCUIT_ANALYSIS -> when (val r = SystemsAndFiltersFacade.evaluateLaplaceCircuit(s.laplaceKind, s.laplaceROhm, s.laplaceLMh, s.laplaceCUf)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Model", r.value.kind.label),
        ElectronicsMetric("Regime", r.value.dampingLabel),
        ElectronicsMetric("Poles", r.value.poles.size.toString()),
        ElectronicsMetric("Max Δ", sciFmt(r.value.maxAgreementError)),
      ) to "Laplace RK4 vs analytical circuit step max residual = ${sciFmt(r.value.maxAgreementError)}"
    }
    ElectronicsMode.FREQUENCY_RESPONSE -> when (val r = SystemsAndFiltersFacade.evaluateFrequencyResponse(s.freqF0Hz, s.freqZeta, s.freqProbeHz)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("|H(jf)|", fmt("%.2f", r.value.probePoint.magnitudeDb), "dB"),
        ElectronicsMetric("∠H(jf)", fmt("%.1f", r.value.probePoint.phaseDeg), "°"),
        ElectronicsMetric("BW (−3 dB)", r.value.bandwidth3DbHz?.let { fmt("%.0f", it) } ?: "—", "Hz"),
        ElectronicsMetric("Peak / Q", "${fmt("%.1f", r.value.peakGainDb)} dB / ${fmt("%.2f", r.value.qFactorEstimate)}"),
      ) to "Resonant peak at ${fmt("%.1f", r.value.peakFreqHz)} Hz · Probe f = ${fmt("%.0f", s.freqProbeHz)} Hz"
    }
    ElectronicsMode.BODE_PLOTS -> when (val r = SystemsAndFiltersFacade.evaluateBodePlot(s.bodeGain, s.bodeCorner1Hz, s.bodeCorner2Hz, s.bodeAddZero)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("HF Slope", fmt("%.1f", r.value.hfSlopeDbPerDec), "dB/dec"),
        ElectronicsMetric("f_gc", r.value.gainCrossoverHz?.let { fmt("%.0f", it) } ?: "—", "Hz"),
        ElectronicsMetric("Phase Margin", r.value.phaseMarginDeg?.let { fmt("%.1f", it) } ?: "∞", "°"),
        ElectronicsMetric("Gain Margin", r.value.gainMarginDb?.let { fmt("%.1f", it) } ?: "∞", "dB"),
      ) to "Corners: ${r.value.cornerFreqsHz.joinToString { "${fmt("%.0f", it)} Hz" }}"
    }
    ElectronicsMode.FILTERS_TYPES -> when (val r = SystemsAndFiltersFacade.evaluateFilter(s.filterType, s.filterOrder, s.filterFcHz, s.filterQ)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Type / Ord", "${r.value.type.label} (${r.value.order})"),
        ElectronicsMetric("DC / HF", "${fmt("%.1f", r.value.dcGainDb)} / ${fmt("%.1f", r.value.hfGainDb)}", "dB"),
        ElectronicsMetric("@ f_c", fmt("%.1f", r.value.fcGainDb), "dB"),
        ElectronicsMetric("BW", r.value.bandwidthHz?.let { fmt("%.0f", it) } ?: "—", "Hz"),
      ) to (r.value.rcCrossCheckError?.let { "Cross-check vs RC engine Δ = ${sciFmt(it)}" } ?: "2nd-order state-variable biquad model")
    }
    ElectronicsMode.ACTIVE_PASSIVE_FILTERS -> when (val r = SystemsAndFiltersFacade.evaluateActiveVsPassive(s.activeAlign, s.activeF0Hz, s.activeGbwMhz)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Alignment", r.value.alignment.label.substringBefore(" ")),
        ElectronicsMetric("Droop Gain", fmt("%.2f", r.value.passbandDroopAtHalfFcDb), "dB"),
        ElectronicsMetric("GBW Drop@5fc", fmt("%.2f", r.value.gbwDegradationAt5FcDb), "dB"),
        ElectronicsMetric("Roll-off", fmt("%.1f", r.value.activeRollOffDbDec), "dB/dec"),
      ) to "Active Sallen-Key (Q=${fmt("%.3f", r.value.alignment.q)}) vs cascaded passive RC (Q=0.33)"
    }
    ElectronicsMode.FEEDBACK_CIRCUITS -> when (val r = SystemsAndFiltersFacade.evaluateFeedback(s.fbGainK, s.fbBeta, s.fbNegative, s.fbThirdOrder)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Stability", r.value.routh.status.name.substringBefore("_")),
        ElectronicsMetric("RHP Poles", r.value.routh.rightHalfPlanePoles.toString()),
        ElectronicsMetric("CL DC Gain", r.value.dcClosedLoopGain?.let { fmt("%.3f", it) } ?: "—"),
        ElectronicsMetric("Sens. S(0)", fmt("%.3f", r.value.dcSensitivity)),
      ) to "${if (r.value.negativeFeedback) "Negative" else "Positive"} feedback · ${r.value.routh.diagnostic}"
    }
    ElectronicsMode.CONTROL_SYSTEMS -> when (val r = SystemsAndFiltersFacade.evaluateControlSystem(s.pidKp, s.pidKi, s.pidKd, s.pidPlantZeta)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Overshoot", fmt("%.1f", r.value.overshootPct), "%"),
        ElectronicsMetric("t_rise / t_s", "${fmt("%.2f", r.value.riseTimeS)} / ${fmt("%.2f", r.value.settlingTime2PctS)}", "s"),
        ElectronicsMetric("e_ss", fmt("%.3f", r.value.steadyStateError)),
        ElectronicsMetric("PM / GM", "${r.value.phaseMarginDeg?.let { fmt("%.0f", it) } ?: "—"}° / ${r.value.gainMarginDb?.let { fmt("%.1f", it) } ?: "—"} dB"),
      ) to "Routh stability: ${r.value.stability.name} (filtered PID on 2nd-order plant)"
    }
    ElectronicsMode.PWM -> when (val r = PowerSignalAndSpiceFacade.evaluatePwm(s.pwmDuty, s.pwmFreqHz, 5.0, s.pwmFilterCutHz)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("V_avg", fmt("%.2f", r.value.avgVoltageV), "V"),
        ElectronicsMetric("V_rms", fmt("%.2f", r.value.rmsVoltageV), "V"),
        ElectronicsMetric("Ripple p-p", fmt("%.3f", r.value.ripplePkPkV), "V"),
        ElectronicsMetric("c₁ Fund.", fmt("%.2f", r.value.harmonicsV[0]), "V"),
      ) to "Duty ${(s.pwmDuty * 100).toInt()}% at ${fmt("%.0f", s.pwmFreqHz)} Hz through 1st-order LPF (${fmt("%.0f", s.pwmFilterCutHz)} Hz)"
    }
    ElectronicsMode.SWITCHING_CIRCUITS -> when (val r = PowerSignalAndSpiceFacade.evaluateSwitching(s.swLoad, 12.0, s.swFreqKhz, s.swROnOhm, s.swRLoadOhm, 0.47)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Solver error"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("t_rise", fmt("%.2f", r.value.riseTimeUs), "μs"),
        ElectronicsMetric("P_sw / P_cond", "${fmt("%.2f", r.value.switchingLossW)} / ${fmt("%.2f", r.value.conductionLossW)}", "W"),
        ElectronicsMetric("Efficiency", fmt("%.1f", r.value.efficiencyPct), "%"),
        ElectronicsMetric("MNA", r.value.mnaStatus.name),
      ) to "Solved via MnaCircuitSolver.solveTransient (Trapezoidal + BE startup)"
    }
    ElectronicsMode.POWER_ELECTRONICS -> when (val r = PowerSignalAndSpiceFacade.evaluateConverter(s.convTopo, s.convVinV, s.convDuty, s.convLUh, s.convCUf, s.convLoadOhm, 100.0)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("V_out", "${fmt("%.2f", r.value.practicalVOutV)} (${fmt("%.2f", r.value.idealVOutV)} id)", "V"),
        ElectronicsMetric("I_L / ΔI_L", "${fmt("%.2f", r.value.inductorCurrentAvgA)} / ${fmt("%.2f", r.value.inductorRippleA)}", "A"),
        ElectronicsMetric("ΔV_C", fmt("%.1f", r.value.capRippleMv), "mV"),
        ElectronicsMetric("Mode / η", "${if (r.value.isCcm) "CCM" else "DCM"} · ${fmt("%.1f", r.value.efficiencyPct)}%"),
      ) to "${r.value.topology.label} @ 100 kHz · L_crit = ${fmt("%.1f", r.value.lCritUh)} μH"
    }
    ElectronicsMode.THREE_PHASE_AC -> when (val r = PowerSignalAndSpiceFacade.evaluateThreePhase(s.tpConn, s.tpLineV, s.tpPhaseR, s.tpPhaseX)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> {
        val sum = r.value.summary
        listOf(
          ElectronicsMetric("V_phase", fmt("%.1f", sum.phaseVoltageRmsV), "V"),
          ElectronicsMetric("I_line", fmt("%.2f", sum.lineCurrentRmsA), "A"),
          ElectronicsMetric("P / Q", "${fmt("%.2f", sum.totalRealPowerW * 1e-3)} kW / ${fmt("%.2f", sum.totalReactivePowerVar * 1e-3)} kvar"),
          ElectronicsMetric("PF", fmt("%.3f", sum.powerFactor)),
        ) to "Balanced ${sum.connection.name} · S = ${fmt("%.2f", sum.totalApparentPowerVA * 1e-3)} kVA · ABC sequence"
      }
    }
    ElectronicsMode.TRANSMISSION_DISTRIBUTION -> when (val r = PowerSignalAndSpiceFacade.evaluateTransmissionLine(s.txVoltageKv, s.txPowerMw, s.txLoadPf, s.txLengthKm)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("V_send", fmt("%.1f", r.value.sendingVoltageKv), "kV"),
        ElectronicsMetric("Reg. %", fmt("%.2f", r.value.voltageRegulationPct), "%"),
        ElectronicsMetric("Loss / η", "${fmt("%.0f", r.value.lineLossKw)} kW / ${fmt("%.1f", r.value.efficiencyPct)}%"),
        ElectronicsMetric("PFC C/ph", fmt("%.1f", r.value.pfCorrectionCapUf), "μF"),
      ) to "Nominal-π line (${fmt("%.0f", s.txLengthKm)} km) · I_line = ${fmt("%.1f", r.value.lineCurrentA)} A → ${fmt("%.1f", r.value.correctedCurrentA)} A w/ PFC"
    }
    ElectronicsMode.CIRCUIT_NOISE -> when (val r = PowerSignalAndSpiceFacade.evaluateCircuitNoise(s.noiseROhm, s.noiseBwKhz, s.noiseTempK, s.noiseIdcMa, 1.0)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Thermal", fmt("%.2f", r.value.thermalVrmsUv), "μV"),
        ElectronicsMetric("Shot i_n", fmt("%.1f", r.value.shotIrmsPa), "pA"),
        ElectronicsMetric("Total v_n", fmt("%.2f", r.value.totalInputNoiseUv), "μV"),
        ElectronicsMetric("SNR / NF", "${fmt("%.1f", r.value.snrDb)} / ${fmt("%.2f", r.value.noiseFigureDb)} dB"),
      ) to "2-stage Friis cascade NF = ${fmt("%.2f", r.value.friisTotalNfDb)} dB (f_c = 500 Hz flicker)"
    }
    ElectronicsMode.SIGNAL_INTEGRITY -> when (val r = PowerSignalAndSpiceFacade.evaluateSignalIntegrity(s.siZ0Ohm, s.siRsOhm, s.siRlOhm, s.siLengthCm, s.siTerm)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Γ_s / Γ_L", "${fmt("%.2f", r.value.gammaSource)} / ${fmt("%.2f", r.value.gammaLoad)}"),
        ElectronicsMetric("t_pd", fmt("%.2f", r.value.delayNs), "ns"),
        ElectronicsMetric("Overshoot", fmt("%.1f", r.value.maxOvershootPct), "%"),
        ElectronicsMetric("RC t_rise", fmt("%.2f", r.value.rcRiseTimeNs), "ns"),
      ) to "FR-4 trace (${s.siTerm.label}) bounce lattice simulation"
    }
    ElectronicsMode.SPICE_SIMULATION -> when (val r = PowerSignalAndSpiceFacade.evaluateSpice(s.spiceNetlist, s.spiceROhm, s.spiceCUf, s.spiceLMh, s.spiceVsV)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Error")) to "Solver failed"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Status", r.value.status.name),
        ElectronicsMetric("Nodes / Els", "${r.value.nodeCount} / ${r.value.elementCount}"),
        ElectronicsMetric("Result", r.value.summaryValue),
        ElectronicsMetric("Residual ∞", sciFmt(r.value.maxResidual)),
      ) to "${r.value.netlist.analysisLabel} · ${r.value.secondaryValue} · ${r.value.netlistLines.joinToString("; ")}"
    }
    else -> emptyList<ElectronicsMetric>() to ""
  }
}

internal fun DrawScope.drawCi23Stage(
  mode: ElectronicsMode,
  ui: ElectronicsUiState,
  accentColor: Color,
  warnColor: Color,
  successColor: Color,
  secondaryColor: Color,
  axisColor: Color,
) {
  val s = ui.adv
  when (mode) {
    ElectronicsMode.TRANSFER_FUNCTIONS -> {
      val r = (SystemsAndFiltersFacade.evaluateTransferFunction(s.tfPreset, s.tfGain, s.tfOmegaN, s.tfZeta, s.tfZero) as? CircuitResult.Ok)?.value ?: return
      drawCurvePlot(r.stepTimeS.toList(), listOf(r.stepOutput.toList() to accentColor, r.impulseOutput.toList() to warnColor), axisColor)
    }
    ElectronicsMode.LAPLACE_CIRCUIT_ANALYSIS -> {
      val r = (SystemsAndFiltersFacade.evaluateLaplaceCircuit(s.laplaceKind, s.laplaceROhm, s.laplaceLMh, s.laplaceCUf) as? CircuitResult.Ok)?.value ?: return
      drawCurvePlot(r.timeS.toList(), listOf(r.laplaceRk4.toList() to accentColor, r.analyticalRef.toList() to successColor.copy(alpha = 0.7f)), axisColor)
    }
    ElectronicsMode.FREQUENCY_RESPONSE -> {
      val r = (SystemsAndFiltersFacade.evaluateFrequencyResponse(s.freqF0Hz, s.freqZeta, s.freqProbeHz) as? CircuitResult.Ok)?.value ?: return
      val logF = r.freqsHz.map { log10(it) }
      drawCurvePlot(logF, listOf(r.magDb.map { it.coerceAtLeast(-45.0) } to accentColor), axisColor, highlightX = log10(s.freqProbeHz), highlightColor = warnColor)
    }
    ElectronicsMode.BODE_PLOTS -> {
      val r = (SystemsAndFiltersFacade.evaluateBodePlot(s.bodeGain, s.bodeCorner1Hz, s.bodeCorner2Hz, s.bodeAddZero) as? CircuitResult.Ok)?.value ?: return
      val logF = r.points.map { log10(it.frequencyHz) }
      val mag = r.points.map { it.magnitudeDb.coerceAtLeast(-60.0) }
      val ph = r.points.map { it.phaseDeg * 0.25 }
      drawCurvePlot(logF, listOf(mag to accentColor, ph to secondaryColor.copy(alpha = 0.75f)), axisColor)
    }
    ElectronicsMode.FILTERS_TYPES -> {
      val r = (SystemsAndFiltersFacade.evaluateFilter(s.filterType, s.filterOrder, s.filterFcHz, s.filterQ) as? CircuitResult.Ok)?.value ?: return
      val logF = r.points.map { log10(it.frequencyHz) }
      drawCurvePlot(logF, listOf(r.points.map { it.magnitudeDb.coerceAtLeast(-60.0) } to accentColor), axisColor, highlightX = log10(s.filterFcHz), highlightColor = warnColor)
    }
    ElectronicsMode.ACTIVE_PASSIVE_FILTERS -> {
      val r = (SystemsAndFiltersFacade.evaluateActiveVsPassive(s.activeAlign, s.activeF0Hz, s.activeGbwMhz) as? CircuitResult.Ok)?.value ?: return
      val logF = r.freqsHz.map { log10(it) }
      drawCurvePlot(logF, listOf(r.passiveDb.toList() to secondaryColor, r.activeIdealDb.toList() to successColor, r.activeGbwLimitedDb.toList() to accentColor), axisColor, highlightX = log10(s.activeF0Hz), highlightColor = warnColor)
    }
    ElectronicsMode.FEEDBACK_CIRCUITS -> {
      val r = (SystemsAndFiltersFacade.evaluateFeedback(s.fbGainK, s.fbBeta, s.fbNegative, s.fbThirdOrder) as? CircuitResult.Ok)?.value ?: return
      drawCurvePlot(r.stepTimeS.toList(), listOf(r.stepOutput.toList() to (if (r.routh.rightHalfPlanePoles > 0) warnColor else accentColor)), axisColor)
    }
    ElectronicsMode.CONTROL_SYSTEMS -> {
      val r = (SystemsAndFiltersFacade.evaluateControlSystem(s.pidKp, s.pidKi, s.pidKd, s.pidPlantZeta) as? CircuitResult.Ok)?.value ?: return
      val ref = List(r.timeS.size) { r.reference }
      drawCurvePlot(r.timeS.toList(), listOf(ref to successColor.copy(alpha = 0.65f), r.response.toList() to accentColor), axisColor)
    }
    ElectronicsMode.PWM -> {
      val r = (PowerSignalAndSpiceFacade.evaluatePwm(s.pwmDuty, s.pwmFreqHz, 5.0, s.pwmFilterCutHz) as? CircuitResult.Ok)?.value ?: return
      drawCurvePlot(r.timesMs.toList(), listOf(r.pwmWaveV.toList() to secondaryColor.copy(alpha = 0.65f), r.filteredWaveV.toList() to accentColor), axisColor)
    }
    ElectronicsMode.SWITCHING_CIRCUITS -> {
      val r = (PowerSignalAndSpiceFacade.evaluateSwitching(s.swLoad, 12.0, s.swFreqKhz, s.swROnOhm, s.swRLoadOhm, 0.47) as? CircuitResult.Ok)?.value ?: return
      drawCurvePlot(r.timesUs.toList(), listOf(r.gateWaveV.toList() to secondaryColor.copy(alpha = 0.55f), r.loadOutV.toList() to accentColor), axisColor)
    }
    ElectronicsMode.POWER_ELECTRONICS -> {
      val r = (PowerSignalAndSpiceFacade.evaluateConverter(s.convTopo, s.convVinV, s.convDuty, s.convLUh, s.convCUf, s.convLoadOhm, 100.0) as? CircuitResult.Ok)?.value ?: return
      drawCurvePlot(r.phaseAxis.toList(), listOf(r.inductorCurrentWaveA.toList() to (if (r.isCcm) accentColor else warnColor)), axisColor)
    }
    ElectronicsMode.THREE_PHASE_AC -> {
      val r = (PowerSignalAndSpiceFacade.evaluateThreePhase(s.tpConn, s.tpLineV, s.tpPhaseR, s.tpPhaseX) as? CircuitResult.Ok)?.value ?: return
      drawCurvePlot(r.anglesDeg.toList(), listOf(r.vA.toList() to accentColor, r.vB.toList() to warnColor, r.vC.toList() to successColor), axisColor)
    }
    ElectronicsMode.TRANSMISSION_DISTRIBUTION -> {
      val r = (PowerSignalAndSpiceFacade.evaluateTransmissionLine(s.txVoltageKv, s.txPowerMw, s.txLoadPf, s.txLengthKm) as? CircuitResult.Ok)?.value ?: return
      drawCurvePlot(r.voltageSweepKv.toList(), listOf(r.lossVsKvSweep.toList() to warnColor), axisColor, highlightX = s.txVoltageKv, highlightColor = successColor)
    }
    ElectronicsMode.CIRCUIT_NOISE -> {
      val r = (PowerSignalAndSpiceFacade.evaluateCircuitNoise(s.noiseROhm, s.noiseBwKhz, s.noiseTempK, s.noiseIdcMa, 1.0) as? CircuitResult.Ok)?.value ?: return
      val logF = r.freqsHz.map { log10(it) }
      drawCurvePlot(logF, listOf(r.densityNvPerRootHz.toList() to accentColor), axisColor)
    }
    ElectronicsMode.SIGNAL_INTEGRITY -> {
      val r = (PowerSignalAndSpiceFacade.evaluateSignalIntegrity(s.siZ0Ohm, s.siRsOhm, s.siRlOhm, s.siLengthCm, s.siTerm) as? CircuitResult.Ok)?.value ?: return
      drawCurvePlot(r.timesNs.toList(), listOf(r.sourceVoltageV.toList() to secondaryColor.copy(alpha = 0.65f), r.loadVoltageV.toList() to accentColor), axisColor)
    }
    ElectronicsMode.SPICE_SIMULATION -> {
      val r = (PowerSignalAndSpiceFacade.evaluateSpice(s.spiceNetlist, s.spiceROhm, s.spiceCUf, s.spiceLMh, s.spiceVsV) as? CircuitResult.Ok)?.value ?: return
      if (r.netlist == SpiceNetlist.DIVIDER_DC) {
        drawBarPair(r.primaryTrace.toList(), listOf(secondaryColor, accentColor, successColor), axisColor)
      } else {
        drawCurvePlot(r.xAxis.toList(), listOf(r.primaryTrace.toList() to accentColor, r.secondaryTrace.toList() to secondaryColor.copy(alpha = 0.65f)), axisColor)
      }
      drawCircle(if (r.status.name == "CONVERGED") successColor else warnColor, 10f, Offset(size.width - 24f, 24f))
    }
    else -> Unit
  }
}

@Composable
internal fun ElectronicsCi23ControlsPanel(
  mode: ElectronicsMode,
  ui: ElectronicsUiState,
  accent: Color,
  vm: ElectronicsViewModel,
) {
  val s = ui.adv
  fun upd(fn: (ElectronicsAdvState) -> ElectronicsAdvState) = vm.update { it.copy(adv = fn(it.adv)) }
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    when (mode) {
      ElectronicsMode.TRANSFER_FUNCTIONS -> {
        ElecChipRow(TfPreset.entries, { it.label }, { it == s.tfPreset }, accent) { p -> upd { it.copy(tfPreset = p) } }
        ElectroSliderRow("Gain K", s.tfGain, 0.2..5.0, "", accent, "c103_k") { v -> upd { it.copy(tfGain = v) } }
        ElectroSliderRow("ω_n", s.tfOmegaN, 1.0..25.0, "rad/s", accent, "c103_wn") { v -> upd { it.copy(tfOmegaN = v) } }
        ElectroSliderRow("Damping ζ", s.tfZeta, 0.05..2.0, "", accent, "c103_zeta") { v -> upd { it.copy(tfZeta = v) } }
      }
      ElectronicsMode.LAPLACE_CIRCUIT_ANALYSIS -> {
        ElecChipRow(LaplaceCircuitKind.entries, { it.label }, { it == s.laplaceKind }, accent) { k -> upd { it.copy(laplaceKind = k) } }
        ElectroSliderRow("R", s.laplaceROhm, 10.0..500.0, "Ω", accent, "c104_r") { v -> upd { it.copy(laplaceROhm = v) } }
        ElectroSliderRow("L", s.laplaceLMh, 1.0..100.0, "mH", accent, "c104_l") { v -> upd { it.copy(laplaceLMh = v) } }
        ElectroSliderRow("C", s.laplaceCUf, 0.5..50.0, "μF", accent, "c104_c") { v -> upd { it.copy(laplaceCUf = v) } }
      }
      ElectronicsMode.FREQUENCY_RESPONSE -> {
        ElectroSliderRow("f₀", s.freqF0Hz, 50.0..2000.0, "Hz", accent, "c105_f0") { v -> upd { it.copy(freqF0Hz = v) } }
        ElectroSliderRow("Damping ζ", s.freqZeta, 0.1..1.5, "", accent, "c105_zeta") { v -> upd { it.copy(freqZeta = v) } }
        ElectroSliderRow("Probe f", s.freqProbeHz, 20.0..5000.0, "Hz", accent, "c105_fp") { v -> upd { it.copy(freqProbeHz = v) } }
      }
      ElectronicsMode.BODE_PLOTS -> {
        ElectroSliderRow("Gain K", s.bodeGain, 0.5..20.0, "", accent, "c106_k") { v -> upd { it.copy(bodeGain = v) } }
        ElectroSliderRow("Pole f₁", s.bodeCorner1Hz, 50.0..1000.0, "Hz", accent, "c106_f1") { v -> upd { it.copy(bodeCorner1Hz = v) } }
        ElectroSliderRow("Pole f₂", s.bodeCorner2Hz, 200.0..5000.0, "Hz", accent, "c106_f2") { v -> upd { it.copy(bodeCorner2Hz = v) } }
        ElecChipRow(listOf(false, true), { if (it) "With Zero" else "All-Pole" }, { it == s.bodeAddZero }, accent) { z -> upd { it.copy(bodeAddZero = z) } }
      }
      ElectronicsMode.FILTERS_TYPES -> {
        ElecChipRow(FilterResponseType.entries, { it.label }, { it == s.filterType }, accent) { t -> upd { it.copy(filterType = t) } }
        ElecChipRow(listOf(1, 2), { "Order $it" }, { it == s.filterOrder }, accent) { o -> upd { it.copy(filterOrder = o) } }
        ElectroSliderRow("f_c / f₀", s.filterFcHz, 100.0..5000.0, "Hz", accent, "c107_fc") { v -> upd { it.copy(filterFcHz = v) } }
        ElectroSliderRow("Q Factor", s.filterQ, 0.5..8.0, "", accent, "c107_q") { v -> upd { it.copy(filterQ = v) } }
      }
      ElectronicsMode.ACTIVE_PASSIVE_FILTERS -> {
        ElecChipRow(ActiveAlignment.entries, { it.label }, { it == s.activeAlign }, accent) { a -> upd { it.copy(activeAlign = a) } }
        ElectroSliderRow("f₀", s.activeF0Hz, 100.0..50000.0, "Hz", accent, "c108_f0") { v -> upd { it.copy(activeF0Hz = v) } }
        ElectroSliderRow("Op-amp GBW", s.activeGbwMhz, 0.5..10.0, "MHz", accent, "c108_gbw") { v -> upd { it.copy(activeGbwMhz = v) } }
      }
      ElectronicsMode.FEEDBACK_CIRCUITS -> {
        ElecChipRow(listOf(true, false), { if (it) "Negative FB" else "Positive FB" }, { it == s.fbNegative }, accent) { n -> upd { it.copy(fbNegative = n) } }
        ElecChipRow(listOf(true, false), { if (it) "3rd-Order" else "2nd-Order" }, { it == s.fbThirdOrder }, accent) { o -> upd { it.copy(fbThirdOrder = o) } }
        ElectroSliderRow("Gain K", s.fbGainK, 0.2..16.0, "", accent, "c109_k") { v -> upd { it.copy(fbGainK = v) } }
        ElectroSliderRow("Feedback β", s.fbBeta, 0.05..1.5, "", accent, "c109_beta") { v -> upd { it.copy(fbBeta = v) } }
      }
      ElectronicsMode.CONTROL_SYSTEMS -> {
        ElectroSliderRow("K_p", s.pidKp, 0.1..10.0, "", accent, "c110_kp") { v -> upd { it.copy(pidKp = v) } }
        ElectroSliderRow("K_i", s.pidKi, 0.0..5.0, "", accent, "c110_ki") { v -> upd { it.copy(pidKi = v) } }
        ElectroSliderRow("K_d", s.pidKd, 0.0..4.0, "", accent, "c110_kd") { v -> upd { it.copy(pidKd = v) } }
        ElectroSliderRow("Plant ζ", s.pidPlantZeta, 0.1..1.2, "", accent, "c110_zeta") { v -> upd { it.copy(pidPlantZeta = v) } }
      }
      ElectronicsMode.PWM -> {
        ElectroSliderRow("Duty D", s.pwmDuty * 100.0, 5.0..95.0, "%", accent, "c111_d") { v -> upd { it.copy(pwmDuty = v / 100.0) } }
        ElectroSliderRow("Carrier f", s.pwmFreqHz, 200.0..5000.0, "Hz", accent, "c111_f") { v -> upd { it.copy(pwmFreqHz = v) } }
        ElectroSliderRow("LPF f_c", s.pwmFilterCutHz, 20.0..1000.0, "Hz", accent, "c111_fc") { v -> upd { it.copy(pwmFilterCutHz = v) } }
      }
      ElectronicsMode.SWITCHING_CIRCUITS -> {
        ElecChipRow(SwitchLoad.entries, { it.label }, { it == s.swLoad }, accent) { l -> upd { it.copy(swLoad = l) } }
        ElectroSliderRow("Freq", s.swFreqKhz, 2.0..100.0, "kHz", accent, "c112_f") { v -> upd { it.copy(swFreqKhz = v) } }
        ElectroSliderRow("R_on", s.swROnOhm, 0.1..20.0, "Ω", accent, "c112_ron") { v -> upd { it.copy(swROnOhm = v) } }
        ElectroSliderRow("R_load", s.swRLoadOhm, 10.0..500.0, "Ω", accent, "c112_rl") { v -> upd { it.copy(swRLoadOhm = v) } }
      }
      ElectronicsMode.POWER_ELECTRONICS -> {
        ElecChipRow(ConverterTopology.entries, { it.label }, { it == s.convTopo }, accent) { t -> upd { it.copy(convTopo = t) } }
        ElectroSliderRow("V_in", s.convVinV, 5.0..48.0, "V", accent, "c113_vin") { v -> upd { it.copy(convVinV = v) } }
        ElectroSliderRow("Duty D", s.convDuty * 100.0, 10.0..85.0, "%", accent, "c113_d") { v -> upd { it.copy(convDuty = v / 100.0) } }
        ElectroSliderRow("Inductor L", s.convLUh, 10.0..200.0, "μH", accent, "c113_l") { v -> upd { it.copy(convLUh = v) } }
        ElectroSliderRow("Load R", s.convLoadOhm, 2.0..50.0, "Ω", accent, "c113_rl") { v -> upd { it.copy(convLoadOhm = v) } }
      }
      ElectronicsMode.THREE_PHASE_AC -> {
        ElecChipRow(ThreePhaseConnection.entries, { it.name }, { it == s.tpConn }, accent) { c -> upd { it.copy(tpConn = c) } }
        ElectroSliderRow("V_line", s.tpLineV, 120.0..480.0, "V", accent, "c114_vl") { v -> upd { it.copy(tpLineV = v) } }
        ElectroSliderRow("R_phase", s.tpPhaseR, 2.0..100.0, "Ω", accent, "c114_r") { v -> upd { it.copy(tpPhaseR = v) } }
        ElectroSliderRow("X_phase", s.tpPhaseX, -50.0..50.0, "Ω", accent, "c114_x") { v -> upd { it.copy(tpPhaseX = v) } }
      }
      ElectronicsMode.TRANSMISSION_DISTRIBUTION -> {
        ElectroSliderRow("V_line", s.txVoltageKv, 11.0..400.0, "kV", accent, "c115_v") { v -> upd { it.copy(txVoltageKv = v) } }
        ElectroSliderRow("Power P", s.txPowerMw, 5.0..150.0, "MW", accent, "c115_p") { v -> upd { it.copy(txPowerMw = v) } }
        ElectroSliderRow("Load PF", s.txLoadPf, 0.5..0.98, "", accent, "c115_pf") { v -> upd { it.copy(txLoadPf = v) } }
        ElectroSliderRow("Length", s.txLengthKm, 10.0..200.0, "km", accent, "c115_len") { v -> upd { it.copy(txLengthKm = v) } }
      }
      ElectronicsMode.CIRCUIT_NOISE -> {
        ElectroSliderRow("Resistor R", s.noiseROhm, 100.0..100000.0, "Ω", accent, "c116_r") { v -> upd { it.copy(noiseROhm = v) } }
        ElectroSliderRow("BW Δf", s.noiseBwKhz, 1.0..1000.0, "kHz", accent, "c116_bw") { v -> upd { it.copy(noiseBwKhz = v) } }
        ElectroSliderRow("Temp T", s.noiseTempK, 77.0..450.0, "K", accent, "c116_t") { v -> upd { it.copy(noiseTempK = v) } }
        ElectroSliderRow("I_dc", s.noiseIdcMa, 0.0..20.0, "mA", accent, "c116_i") { v -> upd { it.copy(noiseIdcMa = v) } }
      }
      ElectronicsMode.SIGNAL_INTEGRITY -> {
        ElecChipRow(TerminationMode.entries, { it.label }, { it == s.siTerm }, accent) { t -> upd { it.copy(siTerm = t) } }
        ElectroSliderRow("Trace Z₀", s.siZ0Ohm, 30.0..100.0, "Ω", accent, "c117_z0") { v -> upd { it.copy(siZ0Ohm = v) } }
        ElectroSliderRow("Source R_s", s.siRsOhm, 5.0..100.0, "Ω", accent, "c117_rs") { v -> upd { it.copy(siRsOhm = v) } }
        ElectroSliderRow("Load R_L", s.siRlOhm, 25.0..5000.0, "Ω", accent, "c117_rl") { v -> upd { it.copy(siRlOhm = v) } }
        ElectroSliderRow("Length", s.siLengthCm, 5.0..60.0, "cm", accent, "c117_len") { v -> upd { it.copy(siLengthCm = v) } }
      }
      ElectronicsMode.SPICE_SIMULATION -> {
        ElecChipRow(SpiceNetlist.entries, { it.label }, { it == s.spiceNetlist }, accent) { n -> upd { it.copy(spiceNetlist = n) } }
        ElectroSliderRow("R", s.spiceROhm, 100.0..10000.0, "Ω", accent, "c118_r") { v -> upd { it.copy(spiceROhm = v) } }
        ElectroSliderRow("C", s.spiceCUf, 0.1..10.0, "μF", accent, "c118_c") { v -> upd { it.copy(spiceCUf = v) } }
        ElectroSliderRow("V_s", s.spiceVsV, 1.0..12.0, "V", accent, "c118_vs") { v -> upd { it.copy(spiceVsV = v) } }
      }
      else -> Unit
    }
  }
}

@Composable
private fun <T> ElecChipRow(
  items: Iterable<T>,
  labelOf: (T) -> String,
  selected: (T) -> Boolean,
  accent: Color,
  onSelect: (T) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    items.forEach { item ->
      LabPresetChip(labelOf(item), selected(item), { onSelect(item) }, accentColor = accent)
    }
  }
}
