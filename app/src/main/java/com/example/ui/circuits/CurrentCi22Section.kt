package com.example.ui.circuits

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.example.physics.circuits.CircuitResult
import com.example.physics.circuits.GeneratorsAndRectifiersFacade
import com.example.physics.circuits.GeneratorsAndRectifiersFacade.FilterTopology
import com.example.physics.circuits.GeneratorsAndRectifiersFacade.RectifierTopology
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.electrostatics.ElectroSliderRow
import com.example.ui.electrostatics.drawCurvePlot

internal fun resetCi22State(mode: CurrentMode, s: CurrentUiState, d: CurrentUiState): CurrentUiState = when (mode) {
  CurrentMode.ELECTRICAL_GENERATORS -> s.copy(
    genTurns = d.genTurns,
    genBFieldT = d.genBFieldT,
    genAreaCm2 = d.genAreaCm2,
    genRpm = d.genRpm,
    genPolePairs = d.genPolePairs,
    genPhaseDeg = d.genPhaseDeg,
  )
  CurrentMode.RECTIFICATION -> s.copy(
    rectTopology = d.rectTopology,
    rectVPeakV = d.rectVPeakV,
    rectFreqHz = d.rectFreqHz,
    rectLoadOhm = d.rectLoadOhm,
    rectDiodeDropV = d.rectDiodeDropV,
    rectIdealMode = d.rectIdealMode,
  )
  CurrentMode.FILTERING_SMOOTHING -> s.copy(
    rectTopology = RectifierTopology.BRIDGE,
    filterTopology = d.filterTopology,
    rectVPeakV = d.rectVPeakV,
    rectFreqHz = d.rectFreqHz,
    rectLoadOhm = d.rectLoadOhm,
    filterCapUf = d.filterCapUf,
    filterIndMh = d.filterIndMh,
    rectDiodeDropV = d.rectDiodeDropV,
  )
  else -> resetCi21State(mode, s, d)
}

internal fun metricsForCi22(mode: CurrentMode, s: CurrentUiState): Pair<List<CurrentMetric>, String> {
  return when (mode) {
    CurrentMode.ELECTRICAL_GENERATORS -> {
      when (val res = GeneratorsAndRectifiersFacade.evaluateGenerator(
        turns = s.genTurns,
        bFieldT = s.genBFieldT,
        coilAreaM2 = s.genAreaCm2 * 1e-4,
        shaftRpm = s.genRpm,
        polePairs = s.genPolePairs,
        phaseDeg = s.genPhaseDeg,
      )) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to GeneratorsAndRectifiersFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          listOf(
            CurrentMetric("ε_peak", "%.1f".format(r.peakEmfV), "V"),
            CurrentMetric("ε_rms", "%.1f".format(r.rmsEmfV), "V"),
            CurrentMetric("Freq f_e", "%.1f".format(r.electricalFreqHz), "Hz"),
            CurrentMetric("Max NΦ", "%.3f".format(r.maxFluxLinkageWbTurns), "Wb·t"),
          ) to "ε(t) = N·B·A·ω·sin(ωt+φ₀) · Ideal uniform field, lossless slip rings (${r.polePairs} pole pair(s))"
        }
      }
    }
    CurrentMode.RECTIFICATION -> {
      when (val res = GeneratorsAndRectifiersFacade.evaluateRectifier(
        topology = s.rectTopology,
        vPeakInV = s.rectVPeakV,
        frequencyHz = s.rectFreqHz,
        loadResistanceOhm = s.rectLoadOhm,
        diodeForwardDropV = s.rectDiodeDropV,
        idealMode = s.rectIdealMode,
      )) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to GeneratorsAndRectifiersFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          val modeLabel = if (s.rectIdealMode) "Ideal (0 V drop)" else "Practical (${r.topology.diodeDropCount}×${"%.1f".format(s.rectDiodeDropV)} V)"
          listOf(
            CurrentMetric("V_dc", "%.2f".format(r.vDcV), "V"),
            CurrentMetric("V_rms", "%.2f".format(r.vRmsOutV), "V"),
            CurrentMetric("Ripple γ", "%.2f".format(r.rippleFactor), ""),
            CurrentMetric("η / PIV", "${"%.1f".format(r.rectificationEfficiencyPct)}% / ${"%.1f".format(r.pivV)}V", ""),
          ) to "${r.topology.label} · $modeLabel · f_r=${"%.0f".format(r.rippleFreqHz)} Hz · θ_cond=${"%.0f".format(r.conductionAngleDeg)}°"
        }
      }
    }
    CurrentMode.FILTERING_SMOOTHING -> {
      when (val res = GeneratorsAndRectifiersFacade.evaluateFilteredRectifier(
        topology = s.rectTopology,
        filter = s.filterTopology,
        vPeakInV = s.rectVPeakV,
        frequencyHz = s.rectFreqHz,
        loadResistanceOhm = s.rectLoadOhm,
        capacitanceUf = s.filterCapUf,
        inductanceMh = s.filterIndMh,
        diodeForwardDropV = s.rectDiodeDropV,
      )) {
        is CircuitResult.Err -> listOf(CurrentMetric("Status", "Invalid", "")) to GeneratorsAndRectifiersFacade.describeFailure(res.failure)
        is CircuitResult.Ok -> {
          val r = res.value
          listOf(
            CurrentMetric("V_dc", "%.2f".format(r.vDcSteadyV), "V"),
            CurrentMetric("V_rip pp", "%.2f".format(r.vRipplePpV), "V"),
            CurrentMetric("Ripple %", "%.1f".format(r.rippleFactorPct), "%"),
            CurrentMetric("I_load", "%.1f".format(r.loadCurrentMa), "mA"),
          ) to "${r.filter.label} · τ=RC=${"%.1f".format(r.rcTimeConstantMs)} ms · Startup peak ${"%.1f".format(r.startupPeakV)} V · Est. V_rip=${"%.2f".format(r.analyticRcRippleV)} V"
        }
      }
    }
    else -> metricsForCi21(mode, s)
  }
}

internal fun DrawScope.drawCurrentCi22Stage(
  mode: CurrentMode,
  s: CurrentUiState,
  accentColor: Color,
  axisColor: Color,
  warnColor: Color,
  successColor: Color,
  secondaryColor: Color,
) {
  when (mode) {
    CurrentMode.ELECTRICAL_GENERATORS -> {
      val res = GeneratorsAndRectifiersFacade.evaluateGenerator(
        turns = s.genTurns,
        bFieldT = s.genBFieldT,
        coilAreaM2 = s.genAreaCm2 * 1e-4,
        shaftRpm = s.genRpm,
        polePairs = s.genPolePairs,
        phaseDeg = s.genPhaseDeg,
      )
      if (res is CircuitResult.Ok) {
        val r = res.value
        val fluxScale = if (r.maxFluxLinkageWbTurns > 1e-6) r.peakEmfV / r.maxFluxLinkageWbTurns else 1.0
        drawCurvePlot(
          xs = r.timesMs.toList(),
          series = listOf(
            r.emfV.toList() to accentColor,
            r.fluxLinkageWbTurns.map { it * fluxScale * 0.7 } to secondaryColor,
          ),
          axisColor = axisColor,
        )
      }
    }
    CurrentMode.RECTIFICATION -> {
      val res = GeneratorsAndRectifiersFacade.evaluateRectifier(
        topology = s.rectTopology,
        vPeakInV = s.rectVPeakV,
        frequencyHz = s.rectFreqHz,
        loadResistanceOhm = s.rectLoadOhm,
        diodeForwardDropV = s.rectDiodeDropV,
        idealMode = s.rectIdealMode,
      )
      if (res is CircuitResult.Ok) {
        val r = res.value
        drawCurvePlot(
          xs = r.phaseDeg.toList(),
          series = listOf(
            r.vInV.toList() to secondaryColor.copy(alpha = 0.5f),
            r.vOutV.toList() to accentColor,
            List(r.phaseDeg.size) { r.vDcV } to successColor,
          ),
          axisColor = axisColor,
        )
      }
    }
    CurrentMode.FILTERING_SMOOTHING -> {
      val res = GeneratorsAndRectifiersFacade.evaluateFilteredRectifier(
        topology = s.rectTopology,
        filter = s.filterTopology,
        vPeakInV = s.rectVPeakV,
        frequencyHz = s.rectFreqHz,
        loadResistanceOhm = s.rectLoadOhm,
        capacitanceUf = s.filterCapUf,
        inductanceMh = s.filterIndMh,
        diodeForwardDropV = s.rectDiodeDropV,
      )
      if (res is CircuitResult.Ok) {
        val r = res.value
        drawCurvePlot(
          xs = r.timesMs.toList(),
          series = listOf(
            r.vRectifiedV.toList() to secondaryColor.copy(alpha = 0.45f),
            r.vFilteredV.toList() to accentColor,
            List(r.timesMs.size) { r.vDcSteadyV } to warnColor,
          ),
          axisColor = axisColor,
        )
      }
    }
    else -> drawCurrentCi21Stage(mode, s, accentColor, axisColor, warnColor, successColor, secondaryColor)
  }
}

@Composable
internal fun CurrentCi22ControlsPanel(
  mode: CurrentMode,
  s: CurrentUiState,
  accent: Color,
  vm: CurrentViewModel,
) {
  when (mode) {
    CurrentMode.ELECTRICAL_GENERATORS -> {
      ElectroSliderRow("Turns N", s.genTurns.toDouble(), 10.0..400.0, "t", accent, "c73_slider_n") { v -> vm.update { it.copy(genTurns = v.toInt()) } }
      ElectroSliderRow("Field B", s.genBFieldT, 0.05..1.5, "T", accent, "c73_slider_b") { v -> vm.update { it.copy(genBFieldT = v) } }
      ElectroSliderRow("Coil area A", s.genAreaCm2, 10.0..400.0, "cm²", accent, "c73_slider_a") { v -> vm.update { it.copy(genAreaCm2 = v) } }
      ElectroSliderRow("Speed RPM", s.genRpm, 300.0..3600.0, "rpm", accent, "c73_slider_rpm") { v -> vm.update { it.copy(genRpm = v) } }
      ElectroSliderRow("Pole pairs", s.genPolePairs.toDouble(), 1.0..6.0, "p", accent, "c73_slider_poles") { v -> vm.update { it.copy(genPolePairs = v.toInt()) } }
      ElectroSliderRow("Phase φ₀", s.genPhaseDeg, -90.0..90.0, "°", accent, "c73_slider_phi") { v -> vm.update { it.copy(genPhaseDeg = v) } }
    }
    CurrentMode.RECTIFICATION -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RectifierTopology.entries.forEach { topo ->
          LabPresetChip(topo.label, s.rectTopology == topo, { vm.update { it.copy(rectTopology = topo) } }, accentColor = accent)
        }
      }
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Practical", !s.rectIdealMode, { vm.update { it.copy(rectIdealMode = false) } }, accentColor = accent)
        LabPresetChip("Ideal (0 V)", s.rectIdealMode, { vm.update { it.copy(rectIdealMode = true) } }, accentColor = accent)
      }
      ElectroSliderRow("Input V_p", s.rectVPeakV, 3.0..40.0, "V", accent, "c74_slider_vp") { v -> vm.update { it.copy(rectVPeakV = v) } }
      ElectroSliderRow("Freq f", s.rectFreqHz, 20.0..120.0, "Hz", accent, "c74_slider_f") { v -> vm.update { it.copy(rectFreqHz = v) } }
      ElectroSliderRow("Load R_L", s.rectLoadOhm, 50.0..2000.0, "Ω", accent, "c74_slider_rl") { v -> vm.update { it.copy(rectLoadOhm = v) } }
      if (!s.rectIdealMode) {
        ElectroSliderRow("Diode V_f", s.rectDiodeDropV, 0.2..1.5, "V", accent, "c74_slider_vf") { v -> vm.update { it.copy(rectDiodeDropV = v) } }
      }
    }
    CurrentMode.FILTERING_SMOOTHING -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RectifierTopology.entries.forEach { topo ->
          LabPresetChip(topo.label, s.rectTopology == topo, { vm.update { it.copy(rectTopology = topo) } }, accentColor = accent)
        }
      }
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterTopology.entries.forEach { filt ->
          LabPresetChip(filt.label, s.filterTopology == filt, { vm.update { it.copy(filterTopology = filt) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Input V_p", s.rectVPeakV, 5.0..40.0, "V", accent, "c75_slider_vp") { v -> vm.update { it.copy(rectVPeakV = v) } }
      ElectroSliderRow("Load R_L", s.rectLoadOhm, 50.0..1500.0, "Ω", accent, "c75_slider_rl") { v -> vm.update { it.copy(rectLoadOhm = v) } }
      ElectroSliderRow("Cap C", s.filterCapUf, 20.0..2200.0, "μF", accent, "c75_slider_c") { v -> vm.update { it.copy(filterCapUf = v) } }
      if (s.filterTopology != FilterTopology.CAPACITOR) {
        ElectroSliderRow("Choke L", s.filterIndMh, 20.0..800.0, "mH", accent, "c75_slider_l") { v -> vm.update { it.copy(filterIndMh = v) } }
      }
    }
    else -> CurrentCi21ControlsPanel(mode = mode, s = s, accent = accent, vm = vm)
  }
}
