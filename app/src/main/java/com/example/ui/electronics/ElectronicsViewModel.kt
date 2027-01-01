package com.example.ui.electronics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.example.physics.circuits.AnalogElectronicsFacade
import com.example.physics.circuits.AnalogElectronicsFacade.AmpTopology
import com.example.physics.circuits.AnalogElectronicsFacade.BjtBiasType
import com.example.physics.circuits.AnalogElectronicsFacade.BjtPolarity
import com.example.physics.circuits.AnalogElectronicsFacade.FetType
import com.example.physics.circuits.AnalogElectronicsFacade.MosfetMode
import com.example.physics.circuits.AnalogElectronicsFacade.OpAmpTopology
import com.example.physics.circuits.AnalogElectronicsFacade.OscillatorType
import com.example.physics.circuits.CircuitResult
import com.example.physics.circuits.DigitalAndSensorsFacade
import com.example.physics.circuits.DigitalAndSensorsFacade.DacTopology
import com.example.physics.circuits.DigitalAndSensorsFacade.FlipFlopType
import com.example.physics.circuits.DigitalAndSensorsFacade.GateType
import com.example.physics.circuits.DigitalAndSensorsFacade.IcCategory
import com.example.physics.circuits.DigitalAndSensorsFacade.SensorType
import com.example.physics.circuits.GeneratorsAndRectifiersFacade
import com.example.physics.circuits.GeneratorsAndRectifiersFacade.RectifierTopology
import com.example.physics.circuits.NetworkFoundationsFacade
import com.example.physics.circuits.NetworkFoundationsFacade.GraphTopology
import com.example.physics.circuits.NetworkFoundationsFacade.TwoPortPreset
import com.example.physics.circuits.SemiconductorsAndDiodesFacade
import com.example.physics.circuits.SemiconductorsAndDiodesFacade.LedColor
import com.example.physics.circuits.SemiconductorsAndDiodesFacade.MaterialSample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@Immutable
data class ElectronicsUiState(
  // Semiconductors & Diodes (C76–C85)
  val bandGapEv: Double = 1.12,
  val tempK: Double = 300.0,
  val semiMaterial: MaterialSample = MaterialSample.SILICON,
  val log10Nd: Double = 16.0,
  val log10Na: Double = 10.0,
  val pnLog10Na: Double = 16.0,
  val pnLog10Nd: Double = 16.0,
  val pnBiasV: Double = -1.0,
  val diodeIsPa: Double = 1.0,
  val diodeN: Double = 1.5,
  val diodeProbeV: Double = 0.68,
  val zenerVinV: Double = 12.0,
  val zenerVzV: Double = 5.1,
  val zenerRsOhm: Double = 220.0,
  val zenerRlOhm: Double = 470.0,
  val ledColor: LedColor = LedColor.RED,
  val ledVsV: Double = 5.0,
  val ledTargetMa: Double = 15.0,
  val pdIrradiance: Double = 20.0,
  val pdWavelengthNm: Double = 850.0,
  val pdBiasV: Double = -2.0,
  val rectTopo: RectifierTopology = RectifierTopology.BRIDGE,
  val rectVpV: Double = 16.0,
  val rectLoadOhm: Double = 220.0,
  val rectCapUf: Double = 470.0,
  // Transistors & Analog (C86–C93)
  val bjtPolarity: BjtPolarity = BjtPolarity.NPN,
  val bjtIbUa: Double = 30.0,
  val bjtVceV: Double = 6.0,
  val bjtBeta: Double = 100.0,
  val biasType: BjtBiasType = BjtBiasType.DIVIDER,
  val biasRbKOhm: Double = 33.0,
  val biasRcOhm: Double = 2200.0,
  val biasReOhm: Double = 1000.0,
  val ampTopo: AmpTopology = AmpTopology.CE,
  val ampVinMv: Double = 10.0,
  val fetType: FetType = FetType.JFET_N,
  val fetVgsV: Double = -1.5,
  val fetVdsV: Double = 6.0,
  val mosMode: MosfetMode = MosfetMode.NMOS_ENH,
  val mosVgsV: Double = 4.0,
  val mosVdsV: Double = 5.0,
  val mosVthV: Double = 1.8,
  val opAmpTopo: OpAmpTopology = OpAmpTopology.INVERTING,
  val opAmpVin1V: Double = 1.2,
  val opAmpVin2V: Double = 0.8,
  val opAmpRfKOhm: Double = 47.0,
  val opAmpRinKOhm: Double = 10.0,
  val opAmpRailV: Double = 12.0,
  val compInverting: Boolean = false,
  val compHysteresis: Boolean = true,
  val compNoiseV: Double = 0.9,
  val oscType: OscillatorType = OscillatorType.WIEN_BRIDGE,
  val oscRKOhm: Double = 10.0,
  val oscCNf: Double = 15.0,
  val oscGain: Double = 3.4,
  // Digital, IC & Sensors (C94–C100)
  val gateType: GateType = GateType.NAND,
  val gateA: Boolean = true,
  val gateB: Boolean = false,
  val gateDelayNs: Double = 8.0,
  val ffType: FlipFlopType = FlipFlopType.JK,
  val ffIn1: Boolean = true,
  val ffIn2: Boolean = true,
  val ffQPrev: Boolean = false,
  val ctrSync: Boolean = true,
  val ctrUp: Boolean = true,
  val ctrMod: Int = 10,
  val ctrEnable: Boolean = true,
  val ctrReset: Boolean = false,
  val adcBits: Int = 4,
  val adcSigHz: Double = 12.0,
  val adcSampleHz: Double = 40.0,
  val adcProbeV: Double = 3.1,
  val dacTopo: DacTopology = DacTopology.R2R_LADDER,
  val dacBits: Int = 4,
  val dacCode: Int = 10,
  val icCat: IcCategory = IcCategory.MIXED,
  val icLogT: Double = 5.0,
  val icVdd: Double = 1.8,
  val icClockMhz: Double = 120.0,
  val icAmbientC: Double = 35.0,
  val sensorType: SensorType = SensorType.THERMAL_K,
  val sensorFrac: Double = 0.5,
  val sensorNlPct: Double = 2.5,
  val sensorTauMs: Double = 40.0,
  // Networks (C101–C102)
  val graphTopo: GraphTopology = GraphTopology.BRIDGE,
  val twoPortPreset: TwoPortPreset = TwoPortPreset.T_NETWORK,
  val tpR1: Double = 50.0,
  val tpR2: Double = 50.0,
  val tpR3: Double = 100.0,
  val tpLoadOhm: Double = 100.0,
  val tpFreqHz: Double = 1000.0,
  // Nested state for Group C-F advanced modes (C103–C118)
  val adv: ElectronicsAdvState = ElectronicsAdvState(),
)

@Immutable
data class ElectronicsMetric(
  val label: String,
  val value: String,
  val unit: String = "",
)

class ElectronicsViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(ElectronicsUiState())
  val uiState: StateFlow<ElectronicsUiState> = _uiState.asStateFlow()

  fun update(transform: (ElectronicsUiState) -> ElectronicsUiState) {
    _uiState.update(transform)
  }

  fun resetMode(mode: ElectronicsMode) {
    val d = ElectronicsUiState()
    _uiState.update { s ->
      when (mode) {
        ElectronicsMode.SEMICONDUCTOR_FUNDAMENTALS -> s.copy(bandGapEv = d.bandGapEv, tempK = d.tempK)
        ElectronicsMode.INTRINSIC_SEMICONDUCTORS -> s.copy(semiMaterial = d.semiMaterial, tempK = d.tempK)
        ElectronicsMode.EXTRINSIC_SEMICONDUCTORS,
        ElectronicsMode.P_TYPE_N_TYPE -> s.copy(semiMaterial = d.semiMaterial, tempK = d.tempK, log10Nd = d.log10Nd, log10Na = d.log10Na)
        ElectronicsMode.PN_JUNCTION -> s.copy(pnLog10Na = d.pnLog10Na, pnLog10Nd = d.pnLog10Nd, pnBiasV = d.pnBiasV, tempK = d.tempK)
        ElectronicsMode.DIODES -> s.copy(diodeIsPa = d.diodeIsPa, diodeN = d.diodeN, diodeProbeV = d.diodeProbeV, tempK = d.tempK)
        ElectronicsMode.ZENER_DIODES -> s.copy(zenerVinV = d.zenerVinV, zenerVzV = d.zenerVzV, zenerRsOhm = d.zenerRsOhm, zenerRlOhm = d.zenerRlOhm)
        ElectronicsMode.LEDS -> s.copy(ledColor = d.ledColor, ledVsV = d.ledVsV, ledTargetMa = d.ledTargetMa)
        ElectronicsMode.PHOTODIODES -> s.copy(pdIrradiance = d.pdIrradiance, pdWavelengthNm = d.pdWavelengthNm, pdBiasV = d.pdBiasV)
        ElectronicsMode.RECTIFIER_CIRCUITS -> s.copy(rectTopo = d.rectTopo, rectVpV = d.rectVpV, rectLoadOhm = d.rectLoadOhm, rectCapUf = d.rectCapUf)
        ElectronicsMode.BJT -> s.copy(bjtPolarity = d.bjtPolarity, bjtIbUa = d.bjtIbUa, bjtVceV = d.bjtVceV, bjtBeta = d.bjtBeta)
        ElectronicsMode.TRANSISTOR_BIASING -> s.copy(biasType = d.biasType, biasRbKOhm = d.biasRbKOhm, biasRcOhm = d.biasRcOhm, biasReOhm = d.biasReOhm, bjtBeta = d.bjtBeta)
        ElectronicsMode.TRANSISTOR_AMPLIFIERS -> s.copy(ampTopo = d.ampTopo, ampVinMv = d.ampVinMv, bjtBeta = d.bjtBeta)
        ElectronicsMode.FET -> s.copy(fetType = d.fetType, fetVgsV = d.fetVgsV, fetVdsV = d.fetVdsV)
        ElectronicsMode.MOSFETS -> s.copy(mosMode = d.mosMode, mosVgsV = d.mosVgsV, mosVdsV = d.mosVdsV, mosVthV = d.mosVthV)
        ElectronicsMode.OP_AMPS -> s.copy(opAmpTopo = d.opAmpTopo, opAmpVin1V = d.opAmpVin1V, opAmpVin2V = d.opAmpVin2V, opAmpRfKOhm = d.opAmpRfKOhm, opAmpRinKOhm = d.opAmpRinKOhm, opAmpRailV = d.opAmpRailV)
        ElectronicsMode.COMPARATORS -> s.copy(compInverting = d.compInverting, compHysteresis = d.compHysteresis, compNoiseV = d.compNoiseV)
        ElectronicsMode.OSCILLATORS -> s.copy(oscType = d.oscType, oscRKOhm = d.oscRKOhm, oscCNf = d.oscCNf, oscGain = d.oscGain)
        ElectronicsMode.LOGIC_GATES -> s.copy(gateType = d.gateType, gateA = d.gateA, gateB = d.gateB, gateDelayNs = d.gateDelayNs)
        ElectronicsMode.FLIP_FLOPS -> s.copy(ffType = d.ffType, ffIn1 = d.ffIn1, ffIn2 = d.ffIn2, ffQPrev = d.ffQPrev)
        ElectronicsMode.DIGITAL_COUNTERS -> s.copy(ctrSync = d.ctrSync, ctrUp = d.ctrUp, ctrMod = d.ctrMod, ctrEnable = d.ctrEnable, ctrReset = d.ctrReset)
        ElectronicsMode.ADC -> s.copy(adcBits = d.adcBits, adcSigHz = d.adcSigHz, adcSampleHz = d.adcSampleHz, adcProbeV = d.adcProbeV)
        ElectronicsMode.DAC -> s.copy(dacTopo = d.dacTopo, dacBits = d.dacBits, dacCode = d.dacCode)
        ElectronicsMode.IC_FUNDAMENTALS -> s.copy(icCat = d.icCat, icLogT = d.icLogT, icVdd = d.icVdd, icClockMhz = d.icClockMhz, icAmbientC = d.icAmbientC)
        ElectronicsMode.SENSORS_TRANSDUCERS -> s.copy(sensorType = d.sensorType, sensorFrac = d.sensorFrac, sensorNlPct = d.sensorNlPct, sensorTauMs = d.sensorTauMs)
        ElectronicsMode.NETWORK_GRAPH_THEORY -> s.copy(graphTopo = d.graphTopo)
        ElectronicsMode.TWO_PORT_NETWORKS -> s.copy(twoPortPreset = d.twoPortPreset, tpR1 = d.tpR1, tpR2 = d.tpR2, tpR3 = d.tpR3, tpLoadOhm = d.tpLoadOhm, tpFreqHz = d.tpFreqHz)
        else -> resetCi23State(mode, s)
      }
    }
  }

  private fun sci(v: Double): String = if (v.isFinite()) "%.2e".format(v) else "—"
  private fun fix(p: String, v: Double): String = if (v.isFinite()) p.format(v) else "—"

  fun metricsFor(mode: ElectronicsMode, s: ElectronicsUiState): Pair<List<ElectronicsMetric>, String> = when (mode) {
    ElectronicsMode.SEMICONDUCTOR_FUNDAMENTALS -> when (val r = SemiconductorsAndDiodesFacade.evaluateBandGap(s.bandGapEv, s.tempK)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Class", r.value.materialClass.name),
        ElectronicsMetric("E_g", fix("%.2f", r.value.bandGapEv), "eV"),
        ElectronicsMetric("k_B T", fix("%.1f", r.value.thermalEnergyEv * 1e3), "meV"),
        ElectronicsMetric("f(E_c)", sci(r.value.fermiProbAtEc)),
      ) to "Thermal excitation probability rises sharply as E_g / k_B T shrinks"
    }
    ElectronicsMode.INTRINSIC_SEMICONDUCTORS -> when (val r = SemiconductorsAndDiodesFacade.evaluateIntrinsic(s.semiMaterial, s.tempK)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("n_i", sci(r.value.niM3), "m⁻³"),
        ElectronicsMetric("σ", sci(r.value.conductivitySPerM), "S/m"),
        ElectronicsMetric("ρ", sci(r.value.resistivityOhmM), "Ω·m"),
        ElectronicsMetric("ΔE_Fi", fix("%.1f", r.value.efOffsetFromMidEv * 1e3), "meV"),
      ) to "${r.value.material.label} at ${"%.0f".format(r.value.temperatureK)} K (Maxwell–Boltzmann parabolic bands)"
    }
    ElectronicsMode.EXTRINSIC_SEMICONDUCTORS,
    ElectronicsMode.P_TYPE_N_TYPE -> when (val r = SemiconductorsAndDiodesFacade.evaluateExtrinsic(s.semiMaterial, s.tempK, s.log10Nd, s.log10Na)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Type", r.value.majorityLabel),
        ElectronicsMetric("n / p", "${sci(r.value.electronNM3)} / ${sci(r.value.holePM3)}", "m⁻³"),
        ElectronicsMetric("E_F − E_i", fix("%.3f", r.value.fermiShiftFromEiEv), "eV"),
        ElectronicsMetric("σ", sci(r.value.conductivitySPerM), "S/m"),
      ) to r.value.regimeWarning
    }
    ElectronicsMode.PN_JUNCTION -> when (val r = SemiconductorsAndDiodesFacade.evaluatePnJunction(s.pnLog10Na, s.pnLog10Nd, s.pnBiasV, s.tempK)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("V_bi", fix("%.3f", r.value.builtInV), "V"),
        ElectronicsMetric("Width W", fix("%.3f", r.value.depletionWidthUm), "μm"),
        ElectronicsMetric("E_peak", fix("%.1f", r.value.peakElectricFieldKVPerCm), "kV/cm"),
        ElectronicsMetric("C_j", fix("%.1f", r.value.junctionCapPfPerMm2), "pF/mm²"),
      ) to r.value.approximationNote
    }
    ElectronicsMode.DIODES -> when (val r = SemiconductorsAndDiodesFacade.evaluateDiodeCurve(s.diodeIsPa, s.diodeN, s.tempK, s.diodeProbeV)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("I(V)", fix("%.3f", r.value.probeCurrentMa), "mA"),
        ElectronicsMetric("V_T", fix("%.1f", r.value.thermalVoltageMv), "mV"),
        ElectronicsMetric("R_static", fix("%.1f", r.value.staticROhm), "Ω"),
        ElectronicsMetric("r_dyn", fix("%.1f", r.value.dynamicROhm), "Ω"),
      ) to "ShockleyDiodeDevice: I_ideal(0.7 V) = ${fix("%.2f", r.value.idealCurrentMa)} mA"
    }
    ElectronicsMode.ZENER_DIODES -> when (val r = SemiconductorsAndDiodesFacade.evaluateZenerRegulator(s.zenerVinV, s.zenerVzV, s.zenerRsOhm, s.zenerRlOhm)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("V_out", fix("%.2f", r.value.vOutV), "V"),
        ElectronicsMetric("I_z", fix("%.1f", r.value.iZenerMa), "mA"),
        ElectronicsMetric("I_L", fix("%.1f", r.value.iLoadMa), "mA"),
        ElectronicsMetric("P_z", fix("%.0f", r.value.pZenerW * 1e3), "mW"),
      ) to "${r.value.status} (P_max = 500 mW)"
    }
    ElectronicsMode.LEDS -> when (val r = SemiconductorsAndDiodesFacade.evaluateLed(s.ledColor, s.ledVsV, s.ledTargetMa)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("R_series", fix("%.0f", r.value.seriesResistorOhm), "Ω"),
        ElectronicsMetric("I_actual", fix("%.1f", r.value.actualCurrentMa), "mA"),
        ElectronicsMetric("E_ph", fix("%.2f", r.value.photonEnergyEv), "eV"),
        ElectronicsMetric("η / Rel Flux", "${fix("%.0f", r.value.efficiencyPct)}% / ${fix("%.2f", r.value.relativeOpticalFlux)}"),
      ) to (if (r.value.isOverCurrent) "Warning: exceeds 30 mA nominal rating!" else "${r.value.led.label} · P_LED = ${fix("%.1f", r.value.ledPowerMw)} mW")
    }
    ElectronicsMode.PHOTODIODES -> when (val r = SemiconductorsAndDiodesFacade.evaluatePhotodiode(s.pdIrradiance, s.pdWavelengthNm, s.pdBiasV)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("I_ph", fix("%.4f", r.value.photocurrentMa), "mA"),
        ElectronicsMetric("V_oc", fix("%.3f", r.value.vOpenCircuitV), "V"),
        ElectronicsMetric("R(λ)", fix("%.3f", r.value.responsivityAPerW), "A/W"),
        ElectronicsMetric("I_dark", fix("%.1f", r.value.darkCurrentNa), "nA"),
      ) to r.value.modeLabel
    }
    ElectronicsMode.RECTIFIER_CIRCUITS -> {
      val unfilt = GeneratorsAndRectifiersFacade.evaluateRectifier(s.rectTopo, s.rectVpV, 60.0, s.rectLoadOhm)
      val filt = GeneratorsAndRectifiersFacade.evaluateFilteredRectifier(s.rectTopo, GeneratorsAndRectifiersFacade.FilterTopology.CAPACITOR, s.rectVpV, 60.0, s.rectLoadOhm, s.rectCapUf)
      if (unfilt is CircuitResult.Ok && filt is CircuitResult.Ok) {
        listOf(
          ElectronicsMetric("V_dc (unfilt/C)", "${fix("%.1f", unfilt.value.vDcV)} / ${fix("%.1f", filt.value.vDcSteadyV)}", "V"),
          ElectronicsMetric("PIV", fix("%.1f", unfilt.value.pivV), "V"),
          ElectronicsMetric("TUF", fix("%.3f", unfilt.value.transformerUtilFactor)),
          ElectronicsMetric("V_rip (C)", fix("%.2f", filt.value.vRipplePpV), "V"),
        ) to "${s.rectTopo.label} · V_sec rms = ${fix("%.1f", unfilt.value.secondaryRmsV)} V · η = ${fix("%.1f", unfilt.value.rectificationEfficiencyPct)}%"
      } else listOf(ElectronicsMetric("Status", "Invalid")) to "Check rectifier inputs"
    }
    ElectronicsMode.BJT -> when (val r = AnalogElectronicsFacade.evaluateBjt(s.bjtPolarity, 12.0, s.bjtVceV, s.bjtIbUa, s.bjtBeta)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Region", r.value.region),
        ElectronicsMetric("I_C", fix("%.2f", r.value.icMa), "mA"),
        ElectronicsMetric("I_E", fix("%.2f", r.value.ieMa), "mA"),
        ElectronicsMetric("α / P_D", "${fix("%.3f", r.value.alpha)} / ${fix("%.1f", r.value.powerMw)} mW"),
      ) to "${r.value.polarity.label} with β = ${"%.0f".format(r.value.beta)} (V_CE = ${fix("%.1f", r.value.vceV)} V)"
    }
    ElectronicsMode.TRANSISTOR_BIASING -> when (val r = AnalogElectronicsFacade.evaluateBjtBias(s.biasType, 12.0, s.biasRcOhm, s.biasReOhm, s.biasRbKOhm * 1e3, 10_000.0, s.bjtBeta)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Region", r.value.region),
        ElectronicsMetric("I_CQ", fix("%.2f", r.value.icqMa), "mA"),
        ElectronicsMetric("V_CEQ", fix("%.2f", r.value.vceqV), "V"),
        ElectronicsMetric("ΔI_C @ 2β", fix("%.1f", r.value.betaSensitivityPct), "%"),
      ) to "${r.value.biasType.label} · I_C,sat = ${fix("%.2f", r.value.icSatMa)} mA"
    }
    ElectronicsMode.TRANSISTOR_AMPLIFIERS -> when (val r = AnalogElectronicsFacade.evaluateAmplifier(s.ampTopo, 2.0, s.bjtBeta, s.biasRcOhm, s.biasReOhm, 10_000.0, s.ampVinMv)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("A_v", fix("%.1f", r.value.voltageGain), "V/V"),
        ElectronicsMetric("Gain", fix("%.1f", r.value.gainDb), "dB"),
        ElectronicsMetric("R_in / R_out", "${fix("%.0f", r.value.rInOhm)} / ${fix("%.0f", r.value.rOutOhm)}", "Ω"),
        ElectronicsMetric("Phase", if (r.value.phaseInverting) "180° Inv." else "0° Non-inv."),
      ) to if (r.value.smallSignalValid) "Small-signal valid · g_m = ${fix("%.1f", r.value.gmMs)} mS" else "Warning: |v_in| > 15 mV weakens linear hybrid-π model"
    }
    ElectronicsMode.FET -> when (val r = AnalogElectronicsFacade.evaluateFet(s.fetType, s.fetVgsV, s.fetVdsV)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Region", r.value.region),
        ElectronicsMetric("I_D", fix("%.2f", r.value.idMa), "mA"),
        ElectronicsMetric("g_m", fix("%.2f", r.value.gmMs), "mS"),
        ElectronicsMetric("V_GS / V_DS", "${fix("%.1f", r.value.vgsV)} / ${fix("%.1f", r.value.vdsV)}", "V"),
      ) to "${r.value.fetType.label} voltage-controlled high-impedance gate"
    }
    ElectronicsMode.MOSFETS -> when (val r = AnalogElectronicsFacade.evaluateMosfet(s.mosMode, s.mosVgsV, s.mosVdsV, s.mosVthV)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Region", r.value.region),
        ElectronicsMetric("I_D", fix("%.2f", r.value.idMa), "mA"),
        ElectronicsMetric("R_DS(on)", if (r.value.rdsOnOhm.isFinite()) fix("%.1f", r.value.rdsOnOhm) else "∞", "Ω"),
        ElectronicsMetric("E_sw", fix("%.2f", r.value.gateSwitchEnergyNj), "nJ"),
      ) to "${r.value.mode.label} · P_cond = ${fix("%.1f", r.value.conductionLossMw)} mW (bounded long-channel model)"
    }
    ElectronicsMode.OP_AMPS -> when (val r = AnalogElectronicsFacade.evaluateOpAmp(s.opAmpTopo, s.opAmpVin1V, s.opAmpVin2V, s.opAmpRinKOhm * 1e3, s.opAmpRfKOhm * 1e3, s.opAmpRailV)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("V_out", fix("%.3f", r.value.saturatedVoutV), "V"),
        ElectronicsMetric("Ideal V_out", fix("%.3f", r.value.idealVoutV), "V"),
        ElectronicsMetric("Ideal A_v", fix("%.2f", r.value.idealGain)),
        ElectronicsMetric("Rail", if (r.value.isSaturated) "SATURATED" else "Linear"),
      ) to "${r.value.topology.label} solved via MnaCircuitSolver (A_ol = 10⁵)"
    }
    ElectronicsMode.COMPARATORS -> when (val r = AnalogElectronicsFacade.evaluateComparator(s.compInverting, s.compHysteresis, 0.0, 0.6, s.compNoiseV)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("V_TH / V_TL", "${fix("%.2f", r.value.vHighThreshV)} / ${fix("%.2f", r.value.vLowThreshV)}", "V"),
        ElectronicsMetric("ΔV_H", fix("%.2f", r.value.hysteresisWidthV), "V"),
        ElectronicsMetric("Edges", r.value.chatterTransitions.toString()),
        ElectronicsMetric("Type", if (s.compHysteresis) "Schmitt" else "Open-loop"),
      ) to if (s.compHysteresis) "Hysteresis suppresses noise chatter around threshold" else "No hysteresis: noise triggers multiple false switches"
    }
    ElectronicsMode.OSCILLATORS -> when (val r = AnalogElectronicsFacade.evaluateOscillator(s.oscType, s.oscRKOhm, s.oscCNf, 10.0, s.oscGain)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("f₀", fix("%.1f", r.value.freqHz), "Hz"),
        ElectronicsMetric("|Aβ|", fix("%.2f", r.value.loopGainAbs)),
        ElectronicsMetric("Barkhausen", if (r.value.barkhausenMet) "MET" else "NOT MET"),
        ElectronicsMetric("Req |A|", fix("%.1f", r.value.type.requiredGain)),
      ) to r.value.statusNote
    }
    ElectronicsMode.LOGIC_GATES -> {
      val r = DigitalAndSensorsFacade.evaluateLogicGate(s.gateType, s.gateA, s.gateB, s.gateDelayNs)
      listOf(
        ElectronicsMetric("Gate", r.gate.label),
        ElectronicsMetric("Output Y", if (r.out) "1 (HIGH)" else "0 (LOW)"),
        ElectronicsMetric("Expr", r.gate.expression),
        ElectronicsMetric("t_pd", fix("%.0f", r.propDelayNs), "ns"),
      ) to "Truth table: " + r.truthTable.joinToString(" | ") { if (r.gate.isUnary) "${it.a}→${it.out}" else "${it.a}${it.b}→${it.out}" }
    }
    ElectronicsMode.FLIP_FLOPS -> {
      val r = DigitalAndSensorsFacade.evaluateFlipFlop(s.ffType, s.ffIn1, s.ffIn2, s.ffQPrev)
      listOf(
        ElectronicsMetric("Type", r.type.label),
        ElectronicsMetric("Q → Q⁺", "${r.qPrev} → ${r.qNext}"),
        ElectronicsMetric("t_su / t_h", "${fix("%.1f", r.setupTimeNs)} / ${fix("%.1f", r.holdTimeNs)}", "ns"),
        ElectronicsMetric("Valid", if (r.invalidCondition) "INVALID" else "OK"),
      ) to "${r.type.charEq} · ${r.statusNote}"
    }
    ElectronicsMode.DIGITAL_COUNTERS -> {
      val r = DigitalAndSensorsFacade.evaluateCounter(s.ctrSync, s.ctrUp, s.ctrMod, s.ctrEnable, s.ctrReset)
      listOf(
        ElectronicsMetric("Mode", if (r.isSynchronous) "Sync" else "Ripple"),
        ElectronicsMetric("Modulus", "MOD-${r.moduloN}"),
        ElectronicsMetric("Skew", fix("%.0f", r.totalSkewNs), "ns"),
        ElectronicsMetric("Dir", if (r.isCountUp) "UP" else "DOWN"),
      ) to "Sequence: ${r.states.take(10).joinToString("→")}"
    }
    ElectronicsMode.ADC -> when (val r = DigitalAndSensorsFacade.evaluateAdc(s.adcBits, 5.0, s.adcSigHz, s.adcSampleHz, s.adcProbeV)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("LSB", fix("%.3f", r.value.lsbV), "V"),
        ElectronicsMetric("SQNR", fix("%.1f", r.value.sqnrDb), "dB"),
        ElectronicsMetric("Code / V_q", "${r.value.quantizedCode} / ${fix("%.2f", r.value.quantizedV)} V"),
        ElectronicsMetric("Nyquist", if (r.value.isAliased) "ALIASED (${fix("%.1f", r.value.aliasFreqHz)} Hz)" else "OK"),
      ) to "Quantization err = ${fix("%.3f", r.value.quantErrorV)} V · Ideal uniform SAR model"
    }
    ElectronicsMode.DAC -> when (val r = DigitalAndSensorsFacade.evaluateDac(s.dacTopo, s.dacBits, 5.0, s.dacCode)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Out of range"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("V_out", fix("%.3f", r.value.idealVoutV), "V"),
        ElectronicsMetric("MNA V_out", fix("%.3f", r.value.mnaVoutV), "V"),
        ElectronicsMetric("LSB", fix("%.3f", r.value.lsbV), "V"),
        ElectronicsMetric("t_settle", fix("%.0f", r.value.settlingTimeNs), "ns"),
      ) to "${r.value.topology.label} · |Ideal−MNA| = ${sci(r.value.mnaErrorV)} V"
    }
    ElectronicsMode.IC_FUNDAMENTALS -> {
      val r = DigitalAndSensorsFacade.evaluateIcFundamentals(s.icCat, s.icLogT, s.icVdd, s.icClockMhz, s.icAmbientC, 45.0)
      listOf(
        ElectronicsMetric("Scale", r.scaleLabel.substringBefore(" ")),
        ElectronicsMetric("P_total", fix("%.3f", r.totalPowerW), "W"),
        ElectronicsMetric("T_junction", fix("%.1f", r.junctionC), "°C"),
        ElectronicsMetric("Margin", fix("%.1f", r.thermalMarginC), "°C"),
      ) to (if (r.isOverTemp) "Over-temp warning (>125 °C)! " else "") + "Flow: ${r.processSteps.joinToString(" → ")}"
    }
    ElectronicsMode.SENSORS_TRANSDUCERS -> {
      val r = DigitalAndSensorsFacade.evaluateSensor(s.sensorType, s.sensorFrac, s.sensorNlPct, 1.5, s.sensorTauMs)
      listOf(
        ElectronicsMetric("Input", "${fix("%.1f", r.inputValue)} ${r.sensor.unit}"),
        ElectronicsMetric("Output", "${fix("%.2f", r.outputValue)} ${r.outputUnit}"),
        ElectronicsMetric("±Uncert.", "${fix("%.2f", r.uncertaintyValue)} ${r.outputUnit}"),
        ElectronicsMetric("τ (63%)", fix("%.0f", r.timeConstantMs), "ms"),
      ) to "${r.sensor.principle} (sensitivity ${r.sensor.sensitivityLabel})"
    }
    ElectronicsMode.NETWORK_GRAPH_THEORY -> when (val r = NetworkFoundationsFacade.analyzeGraphTopology(s.graphTopo)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Graph error"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("N / B", "${r.value.nodesN} / ${r.value.branchesB}"),
        ElectronicsMetric("Tree / Links", "${r.value.treeBranches} / ${r.value.linksCount}"),
        ElectronicsMetric("Indep. Loops", r.value.independentLoops.toString()),
        ElectronicsMetric("||A_r B_fᵀ||", sci(r.value.orthogonalityResidual)),
      ) to if (r.value.kclKvlOrthogonalityOk) "Verified exact KCL/KVL orthogonality (A_r · B_fᵀ = 0)" else "Orthogonality residual exceeded"
    }
    ElectronicsMode.TWO_PORT_NETWORKS -> when (val r = NetworkFoundationsFacade.evaluateTwoPort(s.twoPortPreset, s.tpR1, s.tpR2, s.tpR3, 1.0, s.tpFreqHz, 50.0, s.tpLoadOhm)) {
      is CircuitResult.Err -> listOf(ElectronicsMetric("Status", "Invalid")) to "Parameter error"
      is CircuitResult.Ok -> listOf(
        ElectronicsMetric("Z₁₁ / Z₁₂", "${fix("%.1f", r.value.zMatrix[0, 0].abs())} / ${fix("%.1f", r.value.zMatrix[0, 1].abs())}", "Ω"),
        ElectronicsMetric("Z_in", r.value.zInLoadedOhm?.let { fix("%.1f", it.abs()) } ?: "—", "Ω"),
        ElectronicsMetric("Recip / Sym", "${if (r.value.isReciprocal) "Yes" else "No"} / ${if (r.value.isSymmetric) "Yes" else "No"}"),
        ElectronicsMetric("A_v(load)", r.value.voltageGainLoaded?.let { fix("%.3f", it.abs()) } ?: "—"),
      ) to r.value.conversionNotes
    }
    else -> metricsForCi23(mode, s)
  }
}
