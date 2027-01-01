package com.example.ui.electronics

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.physics.circuits.AnalogElectronicsFacade.AmpTopology
import com.example.physics.circuits.AnalogElectronicsFacade.BjtBiasType
import com.example.physics.circuits.AnalogElectronicsFacade.BjtPolarity
import com.example.physics.circuits.AnalogElectronicsFacade.FetType
import com.example.physics.circuits.AnalogElectronicsFacade.MosfetMode
import com.example.physics.circuits.AnalogElectronicsFacade.OpAmpTopology
import com.example.physics.circuits.AnalogElectronicsFacade.OscillatorType
import com.example.physics.circuits.DigitalAndSensorsFacade.DacTopology
import com.example.physics.circuits.DigitalAndSensorsFacade.FlipFlopType
import com.example.physics.circuits.DigitalAndSensorsFacade.GateType
import com.example.physics.circuits.DigitalAndSensorsFacade.IcCategory
import com.example.physics.circuits.DigitalAndSensorsFacade.SensorType
import com.example.physics.circuits.GeneratorsAndRectifiersFacade.RectifierTopology
import com.example.physics.circuits.NetworkFoundationsFacade.GraphTopology
import com.example.physics.circuits.NetworkFoundationsFacade.TwoPortPreset
import com.example.physics.circuits.SemiconductorsAndDiodesFacade.LedColor
import com.example.physics.circuits.SemiconductorsAndDiodesFacade.MaterialSample
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.electrostatics.ElectroSliderRow

@Composable
internal fun ElectronicsControlsPanel(
  mode: ElectronicsMode,
  s: ElectronicsUiState,
  accent: Color,
  vm: ElectronicsViewModel,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    when (mode) {
      ElectronicsMode.SEMICONDUCTOR_FUNDAMENTALS -> {
        ElectroSliderRow("Band gap E_g", s.bandGapEv, 0.0..6.0, "eV", accent, "c76_eg") { v -> vm.update { it.copy(bandGapEv = v) } }
        ElectroSliderRow("Temp T", s.tempK, 100.0..700.0, "K", accent, "c76_t") { v -> vm.update { it.copy(tempK = v) } }
      }
      ElectronicsMode.INTRINSIC_SEMICONDUCTORS -> {
        ChipRow(MaterialSample.entries, { it.label }, { it == s.semiMaterial }, accent) { m -> vm.update { it.copy(semiMaterial = m) } }
        ElectroSliderRow("Temp T", s.tempK, 200.0..650.0, "K", accent, "c77_t") { v -> vm.update { it.copy(tempK = v) } }
      }
      ElectronicsMode.EXTRINSIC_SEMICONDUCTORS,
      ElectronicsMode.P_TYPE_N_TYPE -> {
        ChipRow(MaterialSample.entries.take(3), { it.label }, { it == s.semiMaterial }, accent) { m -> vm.update { it.copy(semiMaterial = m) } }
        ElectroSliderRow("log₁₀ N_d", s.log10Nd, 10.0..19.0, "cm⁻³", accent, "c78_nd") { v -> vm.update { it.copy(log10Nd = v) } }
        ElectroSliderRow("log₁₀ N_a", s.log10Na, 10.0..19.0, "cm⁻³", accent, "c78_na") { v -> vm.update { it.copy(log10Na = v) } }
        ElectroSliderRow("Temp T", s.tempK, 120.0..650.0, "K", accent, "c78_t") { v -> vm.update { it.copy(tempK = v) } }
      }
      ElectronicsMode.PN_JUNCTION -> {
        ElectroSliderRow("Bias V_a", s.pnBiasV, -8.0..0.75, "V", accent, "c80_bias") { v -> vm.update { it.copy(pnBiasV = v) } }
        ElectroSliderRow("log₁₀ N_a", s.pnLog10Na, 14.5..18.0, "cm⁻³", accent, "c80_na") { v -> vm.update { it.copy(pnLog10Na = v) } }
        ElectroSliderRow("log₁₀ N_d", s.pnLog10Nd, 14.5..18.0, "cm⁻³", accent, "c80_nd") { v -> vm.update { it.copy(pnLog10Nd = v) } }
      }
      ElectronicsMode.DIODES -> {
        ElectroSliderRow("Probe V", s.diodeProbeV, -0.5..0.9, "V", accent, "c81_v") { v -> vm.update { it.copy(diodeProbeV = v) } }
        ElectroSliderRow("Ideality n", s.diodeN, 1.0..2.2, "", accent, "c81_n") { v -> vm.update { it.copy(diodeN = v) } }
        ElectroSliderRow("Temp T", s.tempK, 250.0..400.0, "K", accent, "c81_t") { v -> vm.update { it.copy(tempK = v) } }
      }
      ElectronicsMode.ZENER_DIODES -> {
        ElectroSliderRow("Supply V_in", s.zenerVinV, 2.0..24.0, "V", accent, "c82_vin") { v -> vm.update { it.copy(zenerVinV = v) } }
        ElectroSliderRow("Zener V_z", s.zenerVzV, 2.4..12.0, "V", accent, "c82_vz") { v -> vm.update { it.copy(zenerVzV = v) } }
        ElectroSliderRow("Series R_s", s.zenerRsOhm, 50.0..1000.0, "Ω", accent, "c82_rs") { v -> vm.update { it.copy(zenerRsOhm = v) } }
        ElectroSliderRow("Load R_L", s.zenerRlOhm, 100.0..2000.0, "Ω", accent, "c82_rl") { v -> vm.update { it.copy(zenerRlOhm = v) } }
      }
      ElectronicsMode.LEDS -> {
        ChipRow(LedColor.entries, { it.label }, { it == s.ledColor }, accent) { c -> vm.update { it.copy(ledColor = c) } }
        ElectroSliderRow("Supply V_s", s.ledVsV, 2.5..12.0, "V", accent, "c83_vs") { v -> vm.update { it.copy(ledVsV = v) } }
        ElectroSliderRow("Target I_f", s.ledTargetMa, 2.0..40.0, "mA", accent, "c83_if") { v -> vm.update { it.copy(ledTargetMa = v) } }
      }
      ElectronicsMode.PHOTODIODES -> {
        ElectroSliderRow("Irradiance", s.pdIrradiance, 0.0..100.0, "mW/cm²", accent, "c84_irr") { v -> vm.update { it.copy(pdIrradiance = v) } }
        ElectroSliderRow("Wavelength", s.pdWavelengthNm, 400.0..1100.0, "nm", accent, "c84_wl") { v -> vm.update { it.copy(pdWavelengthNm = v) } }
        ElectroSliderRow("Bias V", s.pdBiasV, -5.0..0.5, "V", accent, "c84_bias") { v -> vm.update { it.copy(pdBiasV = v) } }
      }
      ElectronicsMode.RECTIFIER_CIRCUITS -> {
        ChipRow(RectifierTopology.entries, { it.label }, { it == s.rectTopo }, accent) { t -> vm.update { it.copy(rectTopo = t) } }
        ElectroSliderRow("Peak V_p", s.rectVpV, 5.0..36.0, "V", accent, "c85_vp") { v -> vm.update { it.copy(rectVpV = v) } }
        ElectroSliderRow("Load R_L", s.rectLoadOhm, 50.0..1500.0, "Ω", accent, "c85_rl") { v -> vm.update { it.copy(rectLoadOhm = v) } }
        ElectroSliderRow("Filter C", s.rectCapUf, 47.0..2200.0, "μF", accent, "c85_c") { v -> vm.update { it.copy(rectCapUf = v) } }
      }
      ElectronicsMode.BJT -> {
        ChipRow(BjtPolarity.entries, { it.label }, { it == s.bjtPolarity }, accent) { p -> vm.update { it.copy(bjtPolarity = p) } }
        ElectroSliderRow("Base I_B", s.bjtIbUa, 0.0..100.0, "μA", accent, "c86_ib") { v -> vm.update { it.copy(bjtIbUa = v) } }
        ElectroSliderRow("V_CE", s.bjtVceV, 0.0..12.0, "V", accent, "c86_vce") { v -> vm.update { it.copy(bjtVceV = v) } }
        ElectroSliderRow("Gain β", s.bjtBeta, 30.0..250.0, "", accent, "c86_beta") { v -> vm.update { it.copy(bjtBeta = v) } }
      }
      ElectronicsMode.TRANSISTOR_BIASING -> {
        ChipRow(BjtBiasType.entries, { it.label }, { it == s.biasType }, accent) { t -> vm.update { it.copy(biasType = t) } }
        ElectroSliderRow("R_B", s.biasRbKOhm, 10.0..470.0, "kΩ", accent, "c87_rb") { v -> vm.update { it.copy(biasRbKOhm = v) } }
        ElectroSliderRow("R_C", s.biasRcOhm, 470.0..6800.0, "Ω", accent, "c87_rc") { v -> vm.update { it.copy(biasRcOhm = v) } }
        ElectroSliderRow("R_E", s.biasReOhm, 100.0..3300.0, "Ω", accent, "c87_re") { v -> vm.update { it.copy(biasReOhm = v) } }
        ElectroSliderRow("Gain β", s.bjtBeta, 40.0..250.0, "", accent, "c87_beta") { v -> vm.update { it.copy(bjtBeta = v) } }
      }
      ElectronicsMode.TRANSISTOR_AMPLIFIERS -> {
        ChipRow(AmpTopology.entries, { it.label }, { it == s.ampTopo }, accent) { t -> vm.update { it.copy(ampTopo = t) } }
        ElectroSliderRow("Input v_in", s.ampVinMv, 1.0..40.0, "mV", accent, "c88_vin") { v -> vm.update { it.copy(ampVinMv = v) } }
        ElectroSliderRow("Gain β", s.bjtBeta, 40.0..250.0, "", accent, "c88_beta") { v -> vm.update { it.copy(bjtBeta = v) } }
      }
      ElectronicsMode.FET -> {
        ChipRow(FetType.entries, { it.label }, { it == s.fetType }, accent) { t -> vm.update { it.copy(fetType = t, fetVgsV = if (t == FetType.JFET_N) -1.5 else 3.5) } }
        val range = if (s.fetType == FetType.JFET_N) -5.0..0.0 else 0.0..6.0
        ElectroSliderRow("Gate V_GS", s.fetVgsV, range, "V", accent, "c89_vgs") { v -> vm.update { it.copy(fetVgsV = v) } }
        ElectroSliderRow("Drain V_DS", s.fetVdsV, 0.0..12.0, "V", accent, "c89_vds") { v -> vm.update { it.copy(fetVdsV = v) } }
      }
      ElectronicsMode.MOSFETS -> {
        ChipRow(MosfetMode.entries, { it.label }, { it == s.mosMode }, accent) { m -> vm.update { it.copy(mosMode = m) } }
        ElectroSliderRow("V_GS", s.mosVgsV, -2.0..8.0, "V", accent, "c90_vgs") { v -> vm.update { it.copy(mosVgsV = v) } }
        ElectroSliderRow("V_DS", s.mosVdsV, 0.0..12.0, "V", accent, "c90_vds") { v -> vm.update { it.copy(mosVdsV = v) } }
        ElectroSliderRow("|V_th|", s.mosVthV, 0.5..3.5, "V", accent, "c90_vth") { v -> vm.update { it.copy(mosVthV = v) } }
      }
      ElectronicsMode.OP_AMPS -> {
        ChipRow(OpAmpTopology.entries, { it.label }, { it == s.opAmpTopo }, accent) { t -> vm.update { it.copy(opAmpTopo = t) } }
        ElectroSliderRow("V_in1", s.opAmpVin1V, -4.0..4.0, "V", accent, "c91_v1") { v -> vm.update { it.copy(opAmpVin1V = v) } }
        if (s.opAmpTopo == OpAmpTopology.SUMMING || s.opAmpTopo == OpAmpTopology.DIFFERENCE) {
          ElectroSliderRow("V_in2", s.opAmpVin2V, -4.0..4.0, "V", accent, "c91_v2") { v -> vm.update { it.copy(opAmpVin2V = v) } }
        }
        ElectroSliderRow("R_f", s.opAmpRfKOhm, 1.0..100.0, "kΩ", accent, "c91_rf") { v -> vm.update { it.copy(opAmpRfKOhm = v) } }
        ElectroSliderRow("R_in", s.opAmpRinKOhm, 1.0..50.0, "kΩ", accent, "c91_rin") { v -> vm.update { it.copy(opAmpRinKOhm = v) } }
      }
      ElectronicsMode.COMPARATORS -> {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          LabPresetChip("Schmitt", s.compHysteresis, { vm.update { it.copy(compHysteresis = true) } }, accentColor = accent)
          LabPresetChip("Open-Loop", !s.compHysteresis, { vm.update { it.copy(compHysteresis = false) } }, accentColor = accent)
          LabPresetChip("Inv.", s.compInverting, { vm.update { it.copy(compInverting = !it.compInverting) } }, accentColor = accent)
        }
        ElectroSliderRow("Noise amp", s.compNoiseV, 0.0..2.0, "V", accent, "c92_noise") { v -> vm.update { it.copy(compNoiseV = v) } }
      }
      ElectronicsMode.OSCILLATORS -> {
        ChipRow(OscillatorType.entries, { it.label }, { it == s.oscType }, accent) { t -> vm.update { it.copy(oscType = t, oscGain = t.requiredGain * 1.15) } }
        ElectroSliderRow("R", s.oscRKOhm, 1.0..50.0, "kΩ", accent, "c93_r") { v -> vm.update { it.copy(oscRKOhm = v) } }
        ElectroSliderRow("C", s.oscCNf, 1.0..100.0, "nF", accent, "c93_c") { v -> vm.update { it.copy(oscCNf = v) } }
        ElectroSliderRow("Amp |A|", s.oscGain, 0.5..(s.oscType.requiredGain * 2.0), "", accent, "c93_a") { v -> vm.update { it.copy(oscGain = v) } }
      }
      ElectronicsMode.LOGIC_GATES -> {
        ChipRow(GateType.entries, { it.label }, { it == s.gateType }, accent) { g -> vm.update { it.copy(gateType = g) } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          LabPresetChip("A = ${if (s.gateA) 1 else 0}", s.gateA, { vm.update { it.copy(gateA = !it.gateA) } }, accentColor = accent)
          if (!s.gateType.isUnary) {
            LabPresetChip("B = ${if (s.gateB) 1 else 0}", s.gateB, { vm.update { it.copy(gateB = !it.gateB) } }, accentColor = accent)
          }
        }
        ElectroSliderRow("Delay t_pd", s.gateDelayNs, 1.0..20.0, "ns", accent, "c94_tpd") { v -> vm.update { it.copy(gateDelayNs = v) } }
      }
      ElectronicsMode.FLIP_FLOPS -> {
        ChipRow(FlipFlopType.entries, { it.label }, { it == s.ffType }, accent) { t -> vm.update { it.copy(ffType = t) } }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          LabPresetChip("In1 = ${if (s.ffIn1) 1 else 0}", s.ffIn1, { vm.update { it.copy(ffIn1 = !it.ffIn1) } }, accentColor = accent)
          if (s.ffType == FlipFlopType.SR || s.ffType == FlipFlopType.JK) {
            LabPresetChip("In2 = ${if (s.ffIn2) 1 else 0}", s.ffIn2, { vm.update { it.copy(ffIn2 = !it.ffIn2) } }, accentColor = accent)
          }
          LabPresetChip("Q₀ = ${if (s.ffQPrev) 1 else 0}", s.ffQPrev, { vm.update { it.copy(ffQPrev = !it.ffQPrev) } }, accentColor = accent)
        }
      }
      ElectronicsMode.DIGITAL_COUNTERS -> {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          LabPresetChip(if (s.ctrSync) "Sync" else "Ripple", s.ctrSync, { vm.update { it.copy(ctrSync = !it.ctrSync) } }, accentColor = accent)
          LabPresetChip(if (s.ctrUp) "UP" else "DOWN", s.ctrUp, { vm.update { it.copy(ctrUp = !it.ctrUp) } }, accentColor = accent)
          LabPresetChip("EN", s.ctrEnable, { vm.update { it.copy(ctrEnable = !it.ctrEnable) } }, accentColor = accent)
          LabPresetChip("RST", s.ctrReset, { vm.update { it.copy(ctrReset = !it.ctrReset) } }, accentColor = accent)
        }
        ElectroSliderRow("Modulo N", s.ctrMod.toDouble(), 2.0..16.0, "", accent, "c96_mod") { v -> vm.update { it.copy(ctrMod = v.toInt()) } }
      }
      ElectronicsMode.ADC -> {
        ElectroSliderRow("Bits N", s.adcBits.toDouble(), 2.0..8.0, "b", accent, "c97_bits") { v -> vm.update { it.copy(adcBits = v.toInt()) } }
        ElectroSliderRow("f_sig", s.adcSigHz, 2.0..40.0, "Hz", accent, "c97_fsig") { v -> vm.update { it.copy(adcSigHz = v) } }
        ElectroSliderRow("f_sample", s.adcSampleHz, 10.0..120.0, "Hz", accent, "c97_fs") { v -> vm.update { it.copy(adcSampleHz = v) } }
        ElectroSliderRow("Probe V_in", s.adcProbeV, 0.0..5.0, "V", accent, "c97_vin") { v -> vm.update { it.copy(adcProbeV = v) } }
      }
      ElectronicsMode.DAC -> {
        ChipRow(DacTopology.entries, { it.label }, { it == s.dacTopo }, accent) { t -> vm.update { it.copy(dacTopo = t) } }
        ElectroSliderRow("Bits N", s.dacBits.toDouble(), 2.0..6.0, "b", accent, "c98_bits") { v -> vm.update { it.copy(dacBits = v.toInt(), dacCode = s.dacCode.coerceAtMost((1 shl v.toInt()) - 1)) } }
        val maxCode = ((1 shl s.dacBits) - 1).toDouble()
        ElectroSliderRow("Code", s.dacCode.toDouble().coerceAtMost(maxCode), 0.0..maxCode, "", accent, "c98_code") { v -> vm.update { it.copy(dacCode = v.toInt()) } }
      }
      ElectronicsMode.IC_FUNDAMENTALS -> {
        ChipRow(IcCategory.entries, { it.label }, { it == s.icCat }, accent) { c -> vm.update { it.copy(icCat = c) } }
        ElectroSliderRow("log₁₀ Trans.", s.icLogT, 1.5..7.5, "", accent, "c99_logt") { v -> vm.update { it.copy(icLogT = v) } }
        ElectroSliderRow("V_DD", s.icVdd, 0.8..5.0, "V", accent, "c99_vdd") { v -> vm.update { it.copy(icVdd = v) } }
        ElectroSliderRow("Ambient", s.icAmbientC, 15.0..75.0, "°C", accent, "c99_ta") { v -> vm.update { it.copy(icAmbientC = v) } }
      }
      ElectronicsMode.SENSORS_TRANSDUCERS -> {
        ChipRow(SensorType.entries, { it.label }, { it == s.sensorType }, accent) { t -> vm.update { it.copy(sensorType = t) } }
        ElectroSliderRow("Input %", s.sensorFrac * 100.0, 0.0..100.0, "%", accent, "c100_in") { v -> vm.update { it.copy(sensorFrac = v / 100.0) } }
        ElectroSliderRow("Nonlin. %", s.sensorNlPct, 0.0..10.0, "%", accent, "c100_nl") { v -> vm.update { it.copy(sensorNlPct = v) } }
        ElectroSliderRow("Time const", s.sensorTauMs, 10.0..150.0, "ms", accent, "c100_tau") { v -> vm.update { it.copy(sensorTauMs = v) } }
      }
      ElectronicsMode.NETWORK_GRAPH_THEORY -> {
        ChipRow(GraphTopology.entries, { it.label }, { it == s.graphTopo }, accent) { g -> vm.update { it.copy(graphTopo = g) } }
      }
      ElectronicsMode.TWO_PORT_NETWORKS -> {
        ChipRow(TwoPortPreset.entries, { it.label }, { it == s.twoPortPreset }, accent) { p -> vm.update { it.copy(twoPortPreset = p) } }
        ElectroSliderRow("R₁", s.tpR1, 10.0..200.0, "Ω", accent, "c102_r1") { v -> vm.update { it.copy(tpR1 = v) } }
        ElectroSliderRow("R₂", s.tpR2, 10.0..200.0, "Ω", accent, "c102_r2") { v -> vm.update { it.copy(tpR2 = v) } }
        ElectroSliderRow("R₃", s.tpR3, 10.0..300.0, "Ω", accent, "c102_r3") { v -> vm.update { it.copy(tpR3 = v) } }
        ElectroSliderRow("Load Z_L", s.tpLoadOhm, 10.0..500.0, "Ω", accent, "c102_zl") { v -> vm.update { it.copy(tpLoadOhm = v) } }
      }
      else -> ElectronicsCi23ControlsPanel(mode, s, accent, vm)
    }
  }
}

@Composable
private fun <T> ChipRow(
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
