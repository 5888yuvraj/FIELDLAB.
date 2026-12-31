package com.example.ui.circuits

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.electrostatics.ElectroSliderRow

@Composable
internal fun CurrentCi21ControlsPanel(
  mode: CurrentMode,
  s: CurrentUiState,
  accent: Color,
  vm: CurrentViewModel,
) {
  when (mode) {
    CurrentMode.RC_CIRCUITS, CurrentMode.RC_TIME_CONSTANT -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Series RC", !s.rcParallel, { vm.update { it.copy(rcParallel = false) } }, accentColor = accent)
        LabPresetChip("Parallel RC", s.rcParallel, { vm.update { it.copy(rcParallel = true) } }, accentColor = accent)
      }
      ElectroSliderRow(if (s.rcParallel) "Current I_s" else "Source V_s", s.voltageV, 2.0..24.0, if (s.rcParallel) "mA" else "V", accent, "c43_slider_src") { v -> vm.update { it.copy(voltageV = v) } }
      ElectroSliderRow("Initial V₀", s.rcInitialV, 0.0..12.0, "V", accent, "c43_slider_v0") { v -> vm.update { it.copy(rcInitialV = v) } }
      ElectroSliderRow("R", s.rcROhm, 200.0..5000.0, "Ω", accent, "c43_slider_r") { v -> vm.update { it.copy(rcROhm = v) } }
      ElectroSliderRow("C", s.rcCUf, 10.0..500.0, "μF", accent, "c44_slider_c") { v -> vm.update { it.copy(rcCUf = v) } }
      ElectroSliderRow("Probe t/τ", s.rcProbeTau, 0.0..5.0, "τ", accent, "c44_slider_tau") { v -> vm.update { it.copy(rcProbeTau = v) } }
    }

    CurrentMode.RL_CIRCUITS, CurrentMode.RL_TIME_CONSTANT -> {
      ElectroSliderRow("Source V_s", s.voltageV, 0.0..24.0, "V", accent, "c45_slider_v") { v -> vm.update { it.copy(voltageV = v) } }
      ElectroSliderRow("Initial I₀", s.rlInitialA, 0.0..2.0, "A", accent, "c45_slider_i0") { v -> vm.update { it.copy(rlInitialA = v) } }
      ElectroSliderRow("R", s.rlROhm, 2.0..50.0, "Ω", accent, "c45_slider_r") { v -> vm.update { it.copy(rlROhm = v) } }
      ElectroSliderRow("L", s.rlLMh, 10.0..500.0, "mH", accent, "c46_slider_l") { v -> vm.update { it.copy(rlLMh = v) } }
    }

    CurrentMode.LC_OSCILLATIONS -> {
      ElectroSliderRow("L", s.rlLMh, 10.0..400.0, "mH", accent, "c47_slider_l") { v -> vm.update { it.copy(rlLMh = v) } }
      ElectroSliderRow("C", s.rcCUf, 10.0..400.0, "μF", accent, "c47_slider_c") { v -> vm.update { it.copy(rcCUf = v) } }
      ElectroSliderRow("Initial V₀", s.voltageV, 2.0..24.0, "V", accent, "c47_slider_v0") { v -> vm.update { it.copy(voltageV = v) } }
    }

    CurrentMode.RLC_CIRCUITS, CurrentMode.DAMPED_OSCILLATIONS, CurrentMode.TRANSIENT_RESPONSE, CurrentMode.SECOND_ORDER_ANALYSIS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Series RLC", !s.rlcParallel, { vm.update { it.copy(rlcParallel = false) } }, accentColor = accent)
        LabPresetChip("Parallel RLC", s.rlcParallel, { vm.update { it.copy(rlcParallel = true) } }, accentColor = accent)
      }
      ElectroSliderRow("R", s.rlcROhm, 2.0..300.0, "Ω", accent, "c48_slider_r") { v -> vm.update { it.copy(rlcROhm = v) } }
      ElectroSliderRow("L", s.rlLMh, 10.0..400.0, "mH", accent, "c48_slider_l") { v -> vm.update { it.copy(rlLMh = v) } }
      ElectroSliderRow("C", s.rcCUf, 10.0..400.0, "μF", accent, "c48_slider_c") { v -> vm.update { it.copy(rcCUf = v) } }
    }

    CurrentMode.FIRST_ORDER_ANALYSIS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("RC Pulse", !s.pulseIsRl, { vm.update { it.copy(pulseIsRl = false) } }, accentColor = accent)
        LabPresetChip("RL Pulse", s.pulseIsRl, { vm.update { it.copy(pulseIsRl = true) } }, accentColor = accent)
      }
      ElectroSliderRow("Pulse width", s.pulseWidthTau, 0.3..4.0, "τ", accent, "c51_slider_pw") { v -> vm.update { it.copy(pulseWidthTau = v) } }
      ElectroSliderRow("Amplitude", s.voltageV, 2.0..24.0, "V", accent, "c51_slider_amp") { v -> vm.update { it.copy(voltageV = v) } }
    }

    CurrentMode.AC_FUNDAMENTALS, CurrentMode.SINUSOIDAL_VI, CurrentMode.PEAK_RMS, CurrentMode.AC_FREQ_PHASE -> {
      ElectroSliderRow("Peak V_p", s.acVPeakV, 10.0..240.0, "V", accent, "c54_slider_vp") { v -> vm.update { it.copy(acVPeakV = v) } }
      ElectroSliderRow("Frequency f", s.acFreqHz, 10.0..400.0, "Hz", accent, "c56_slider_f") { v -> vm.update { it.copy(acFreqHz = v) } }
      ElectroSliderRow("Phase φ", s.acPhaseDeg, -90.0..90.0, "°", accent, "c56_slider_phi") { v -> vm.update { it.copy(acPhaseDeg = v) } }
      ElectroSliderRow("DC Offset", s.acDcOffsetV, -40.0..40.0, "V", accent, "c55_slider_dc") { v -> vm.update { it.copy(acDcOffsetV = v) } }
    }

    CurrentMode.AC_RESISTORS, CurrentMode.AC_CAPACITORS, CurrentMode.AC_INDUCTORS, CurrentMode.CAPACITIVE_REACTANCE, CurrentMode.INDUCTIVE_REACTANCE -> {
      ElectroSliderRow("Frequency f", s.acFreqHz, 10.0..1000.0, "Hz", accent, "c60_slider_f") { v -> vm.update { it.copy(acFreqHz = v) } }
      if (mode == CurrentMode.AC_CAPACITORS || mode == CurrentMode.CAPACITIVE_REACTANCE) {
        ElectroSliderRow("C", s.rcCUf, 2.0..200.0, "μF", accent, "c60_slider_c") { v -> vm.update { it.copy(rcCUf = v) } }
      } else if (mode == CurrentMode.AC_INDUCTORS || mode == CurrentMode.INDUCTIVE_REACTANCE) {
        ElectroSliderRow("L", s.rlLMh, 5.0..400.0, "mH", accent, "c61_slider_l") { v -> vm.update { it.copy(rlLMh = v) } }
      } else {
        ElectroSliderRow("R", s.r1Ohm, 5.0..200.0, "Ω", accent, "c57_slider_r") { v -> vm.update { it.copy(r1Ohm = v) } }
      }
    }

    CurrentMode.IMPEDANCE, CurrentMode.PHASOR_DIAGRAMS, CurrentMode.SERIES_RLC, CurrentMode.PARALLEL_RLC, CurrentMode.ELECTRICAL_RESONANCE -> {
      if (mode == CurrentMode.IMPEDANCE || mode == CurrentMode.PHASOR_DIAGRAMS || mode == CurrentMode.ELECTRICAL_RESONANCE) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          LabPresetChip("Series", !s.rlcParallel, { vm.update { it.copy(rlcParallel = false) } }, accentColor = accent)
          LabPresetChip("Parallel", s.rlcParallel, { vm.update { it.copy(rlcParallel = true) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Frequency f", s.acFreqHz, 20.0..400.0, "Hz", accent, "c64_slider_f") { v -> vm.update { it.copy(acFreqHz = v) } }
      ElectroSliderRow("R", s.rlcROhm, 5.0..250.0, "Ω", accent, "c64_slider_r") { v -> vm.update { it.copy(rlcROhm = v) } }
      ElectroSliderRow("L", s.rlLMh, 10.0..300.0, "mH", accent, "c64_slider_l") { v -> vm.update { it.copy(rlLMh = v) } }
      ElectroSliderRow("C", s.rcCUf, 5.0..150.0, "μF", accent, "c64_slider_c") { v -> vm.update { it.copy(rcCUf = v) } }
    }

    CurrentMode.AC_POWER, CurrentMode.POWER_FACTOR, CurrentMode.REAL_REACTIVE_APPARENT, CurrentMode.POWER_FACTOR_CORRECTION -> {
      ElectroSliderRow("V_rms", s.acVPeakV, 24.0..240.0, "V", accent, "c67_slider_v") { v -> vm.update { it.copy(acVPeakV = v) } }
      ElectroSliderRow("I_rms", s.acIPeakA, 1.0..25.0, "A", accent, "c67_slider_i") { v -> vm.update { it.copy(acIPeakA = v) } }
      ElectroSliderRow("Phase φ", s.acPhaseDeg, -75.0..75.0, "°", accent, "c68_slider_phi") { v -> vm.update { it.copy(acPhaseDeg = v) } }
      if (mode == CurrentMode.POWER_FACTOR_CORRECTION) {
        ElectroSliderRow("Target PF", s.targetPf, 0.70..0.99, "", accent, "c70_slider_pf") { v -> vm.update { it.copy(targetPf = v) } }
      }
    }

    CurrentMode.TRANSFORMERS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Ideal Lossless", !s.xfmrPractical, { vm.update { it.copy(xfmrPractical = false) } }, accentColor = accent)
        LabPresetChip("Practical Approx", s.xfmrPractical, { vm.update { it.copy(xfmrPractical = true) } }, accentColor = accent)
      }
      ElectroSliderRow("Primary N₁", s.xfmrN1, 50.0..400.0, "t", accent, "c71_slider_n1") { v -> vm.update { it.copy(xfmrN1 = v) } }
      ElectroSliderRow("Secondary N₂", s.xfmrN2, 50.0..400.0, "t", accent, "c71_slider_n2") { v -> vm.update { it.copy(xfmrN2 = v) } }
      ElectroSliderRow("Load R_L", s.rLoadOhm, 10.0..200.0, "Ω", accent, "c71_slider_rl") { v -> vm.update { it.copy(rLoadOhm = v) } }
    }

    CurrentMode.MUTUAL_INDUCTION -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Aiding (+2M)", s.coilsAiding, { vm.update { it.copy(coilsAiding = true) } }, accentColor = accent)
        LabPresetChip("Opposing (−2M)", !s.coilsAiding, { vm.update { it.copy(coilsAiding = false) } }, accentColor = accent)
      }
      ElectroSliderRow("Coupling k", s.couplingK, 0.0..1.0, "", accent, "c72_slider_k") { v -> vm.update { it.copy(couplingK = v) } }
      ElectroSliderRow("L₁", s.rlLMh, 10.0..250.0, "mH", accent, "c72_slider_l1") { v -> vm.update { it.copy(rlLMh = v) } }
      ElectroSliderRow("L₂", s.rlL2Mh, 10.0..250.0, "mH", accent, "c72_slider_l2") { v -> vm.update { it.copy(rlL2Mh = v) } }
    }

    else -> CurrentCi20ControlsPanel(mode = mode, s = s, accent = accent, vm = vm)
  }
}
