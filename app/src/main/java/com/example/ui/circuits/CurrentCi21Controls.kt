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
      if (s.rcParallel) {
        ElectroSliderRow("Current I_s", s.rcParallelCurrentMa, 2.0..24.0, "mA", accent, "c43_slider_src") { v -> vm.update { it.copy(rcParallelCurrentMa = v) } }
      } else {
        ElectroSliderRow("Source V_s", s.voltageV, 2.0..24.0, "V", accent, "c43_slider_src") { v -> vm.update { it.copy(voltageV = v) } }
      }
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
      ElectroSliderRow("Probe t/τ", s.rcProbeTau, 0.0..5.0, "τ", accent, "c46_slider_tau") { v -> vm.update { it.copy(rcProbeTau = v) } }
    }

    CurrentMode.LC_OSCILLATIONS -> {
      ElectroSliderRow("L", s.rlLMh, 10.0..400.0, "mH", accent, "c47_slider_l") { v -> vm.update { it.copy(rlLMh = v) } }
      ElectroSliderRow("C", s.rcCUf, 10.0..400.0, "μF", accent, "c47_slider_c") { v -> vm.update { it.copy(rcCUf = v) } }
      ElectroSliderRow("Initial V₀", s.voltageV, 2.0..24.0, "V", accent, "c47_slider_v0") { v -> vm.update { it.copy(voltageV = v) } }
      ElectroSliderRow("Probe (0–2T)", s.lcProbeFraction, 0.0..1.0, "", accent, "c47_slider_probe") { v -> vm.update { it.copy(lcProbeFraction = v) } }
    }

    CurrentMode.RLC_CIRCUITS, CurrentMode.DAMPED_OSCILLATIONS, CurrentMode.TRANSIENT_RESPONSE, CurrentMode.SECOND_ORDER_ANALYSIS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Series RLC", !s.rlcParallel, { vm.update { it.copy(rlcParallel = false) } }, accentColor = accent)
        LabPresetChip("Parallel RLC", s.rlcParallel, { vm.update { it.copy(rlcParallel = true) } }, accentColor = accent)
      }
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Step Response", s.rlcStepMode, { vm.update { it.copy(rlcStepMode = true) } }, accentColor = accent)
        LabPresetChip("Natural Decay", !s.rlcStepMode, { vm.update { it.copy(rlcStepMode = false) } }, accentColor = accent)
      }
      val srcLabel = when {
        s.rlcParallel && s.rlcStepMode -> "Step V_eq (I_s·R)"
        s.rlcStepMode -> "Source V_s"
        else -> "Initial V₀"
      }
      ElectroSliderRow(srcLabel, s.voltageV, 2.0..24.0, "V", accent, "c48_slider_src") { v -> vm.update { it.copy(voltageV = v) } }
      ElectroSliderRow("R", s.rlcROhm, 2.0..300.0, "Ω", accent, "c48_slider_r") { v -> vm.update { it.copy(rlcROhm = v) } }
      ElectroSliderRow("L", s.rlLMh, 10.0..400.0, "mH", accent, "c48_slider_l") { v -> vm.update { it.copy(rlLMh = v) } }
      ElectroSliderRow("C", s.rcCUf, 10.0..400.0, "μF", accent, "c48_slider_c") { v -> vm.update { it.copy(rcCUf = v) } }
    }

    CurrentMode.FIRST_ORDER_ANALYSIS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("RC Pulse", !s.pulseIsRl, { vm.update { it.copy(pulseIsRl = false) } }, accentColor = accent)
        LabPresetChip("RL Pulse", s.pulseIsRl, { vm.update { it.copy(pulseIsRl = true) } }, accentColor = accent)
      }
      if (s.pulseIsRl) {
        ElectroSliderRow("R", s.rlROhm, 2.0..50.0, "Ω", accent, "c51_slider_r") { v -> vm.update { it.copy(rlROhm = v) } }
        ElectroSliderRow("L", s.rlLMh, 10.0..500.0, "mH", accent, "c51_slider_l") { v -> vm.update { it.copy(rlLMh = v) } }
      } else {
        ElectroSliderRow("R", s.rcROhm, 200.0..5000.0, "Ω", accent, "c51_slider_r") { v -> vm.update { it.copy(rcROhm = v) } }
        ElectroSliderRow("C", s.rcCUf, 10.0..500.0, "μF", accent, "c51_slider_c") { v -> vm.update { it.copy(rcCUf = v) } }
      }
      ElectroSliderRow("Pulse width", s.pulseWidthTau, 0.3..4.0, "τ", accent, "c51_slider_pw") { v -> vm.update { it.copy(pulseWidthTau = v) } }
      ElectroSliderRow("Amplitude", s.voltageV, 2.0..24.0, "V", accent, "c51_slider_amp") { v -> vm.update { it.copy(voltageV = v) } }
    }

    CurrentMode.AC_FUNDAMENTALS, CurrentMode.SINUSOIDAL_VI, CurrentMode.PEAK_RMS, CurrentMode.AC_FREQ_PHASE -> {
      ElectroSliderRow("Peak V_p", s.acVPeakV, 10.0..240.0, "V", accent, "c54_slider_vp") { v -> vm.update { it.copy(acVPeakV = v) } }
      ElectroSliderRow("Peak I_p", s.acIPeakA, 0.5..20.0, "A", accent, "c54_slider_ip") { v -> vm.update { it.copy(acIPeakA = v) } }
      ElectroSliderRow("Frequency f", s.acFreqHz, 10.0..400.0, "Hz", accent, "c56_slider_f") { v -> vm.update { it.copy(acFreqHz = v) } }
      ElectroSliderRow("Phase φ", s.acPhaseDeg, -90.0..90.0, "°", accent, "c56_slider_phi") { v -> vm.update { it.copy(acPhaseDeg = v) } }
      ElectroSliderRow("DC Offset", s.acDcOffsetV, -40.0..40.0, "V", accent, "c55_slider_dc") { v -> vm.update { it.copy(acDcOffsetV = v) } }
    }

    CurrentMode.AC_RESISTORS, CurrentMode.AC_CAPACITORS, CurrentMode.AC_INDUCTORS, CurrentMode.CAPACITIVE_REACTANCE, CurrentMode.INDUCTIVE_REACTANCE -> {
      ElectroSliderRow("Source V_rms", s.acVRmsV, 1.0..240.0, "V", accent, "c57_slider_vrms") { v -> vm.update { it.copy(acVRmsV = v) } }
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
      ElectroSliderRow("Source V_rms", s.acVRmsV, 1.0..240.0, "V", accent, "c62_slider_vrms") { v -> vm.update { it.copy(acVRmsV = v) } }
      ElectroSliderRow("Frequency f", s.acFreqHz, 20.0..400.0, "Hz", accent, "c64_slider_f") { v -> vm.update { it.copy(acFreqHz = v) } }
      ElectroSliderRow("R", s.rlcROhm, 5.0..250.0, "Ω", accent, "c64_slider_r") { v -> vm.update { it.copy(rlcROhm = v) } }
      ElectroSliderRow("L", s.rlLMh, 10.0..300.0, "mH", accent, "c64_slider_l") { v -> vm.update { it.copy(rlLMh = v) } }
      ElectroSliderRow("C", s.rcCUf, 5.0..150.0, "μF", accent, "c64_slider_c") { v -> vm.update { it.copy(rcCUf = v) } }
      if (mode == CurrentMode.SERIES_RLC || mode == CurrentMode.PARALLEL_RLC || mode == CurrentMode.ELECTRICAL_RESONANCE) {
        ElectroSliderRow("Sweep ×f₀", s.rlcSweepSpanMax, 2.0..10.0, "×", accent, "c66_slider_span") { v -> vm.update { it.copy(rlcSweepSpanMax = v) } }
      }
    }

    CurrentMode.AC_POWER, CurrentMode.POWER_FACTOR, CurrentMode.REAL_REACTIVE_APPARENT, CurrentMode.POWER_FACTOR_CORRECTION -> {
      ElectroSliderRow("V_rms", s.acVRmsV, 24.0..240.0, "V", accent, "c67_slider_v") { v -> vm.update { it.copy(acVRmsV = v) } }
      ElectroSliderRow("I_rms", s.acIRmsA, 1.0..25.0, "A", accent, "c67_slider_i") { v -> vm.update { it.copy(acIRmsA = v) } }
      ElectroSliderRow("Frequency f", s.acFreqHz, 20.0..400.0, "Hz", accent, "c67_slider_f") { v -> vm.update { it.copy(acFreqHz = v) } }
      ElectroSliderRow("Phase φ", s.acPhaseDeg, -90.0..90.0, "°", accent, "c68_slider_phi") { v -> vm.update { it.copy(acPhaseDeg = v) } }
      if (mode == CurrentMode.POWER_FACTOR_CORRECTION) {
        ElectroSliderRow("Target PF", s.targetPf, 0.70..0.99, "", accent, "c70_slider_pf") { v -> vm.update { it.copy(targetPf = v) } }
      }
    }

    CurrentMode.TRANSFORMERS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Ideal Lossless", !s.xfmrPractical, { vm.update { it.copy(xfmrPractical = false) } }, accentColor = accent)
        LabPresetChip("Practical Approx", s.xfmrPractical, { vm.update { it.copy(xfmrPractical = true) } }, accentColor = accent)
      }
      ElectroSliderRow("Primary V₁ rms", s.acVRmsV, 12.0..240.0, "V", accent, "c71_slider_v1") { v -> vm.update { it.copy(acVRmsV = v) } }
      ElectroSliderRow("Primary N₁", s.xfmrN1, 50.0..400.0, "t", accent, "c71_slider_n1") { v -> vm.update { it.copy(xfmrN1 = v) } }
      ElectroSliderRow("Secondary N₂", s.xfmrN2, 50.0..400.0, "t", accent, "c71_slider_n2") { v -> vm.update { it.copy(xfmrN2 = v) } }
      ElectroSliderRow("Load R_L", s.rLoadOhm, 10.0..200.0, "Ω", accent, "c71_slider_rl") { v -> vm.update { it.copy(rLoadOhm = v) } }
      if (s.xfmrPractical) {
        ElectroSliderRow("Winding R_w", s.xfmrRWindingOhm, 0.0..20.0, "Ω", accent, "c71_slider_rw") { v -> vm.update { it.copy(xfmrRWindingOhm = v) } }
        ElectroSliderRow("Leakage X_l", s.xfmrXLeakOhm, 0.0..25.0, "Ω", accent, "c71_slider_xl") { v -> vm.update { it.copy(xfmrXLeakOhm = v) } }
        ElectroSliderRow("Core R_c", s.xfmrRCoreOhm, 200.0..5000.0, "Ω", accent, "c71_slider_rc") { v -> vm.update { it.copy(xfmrRCoreOhm = v) } }
        ElectroSliderRow("Mag. X_m", s.xfmrXMagOhm, 100.0..4000.0, "Ω", accent, "c71_slider_xm") { v -> vm.update { it.copy(xfmrXMagOhm = v) } }
      }
    }

    CurrentMode.MUTUAL_INDUCTION -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Aiding (+2M)", s.coilsAiding, { vm.update { it.copy(coilsAiding = true) } }, accentColor = accent)
        LabPresetChip("Opposing (−2M)", !s.coilsAiding, { vm.update { it.copy(coilsAiding = false) } }, accentColor = accent)
      }
      ElectroSliderRow("Coupling k", s.couplingK, 0.0..1.0, "", accent, "c72_slider_k") { v -> vm.update { it.copy(couplingK = v) } }
      ElectroSliderRow("L₁", s.rlLMh, 10.0..250.0, "mH", accent, "c72_slider_l1") { v -> vm.update { it.copy(rlLMh = v) } }
      ElectroSliderRow("L₂", s.rlL2Mh, 10.0..250.0, "mH", accent, "c72_slider_l2") { v -> vm.update { it.copy(rlL2Mh = v) } }
      ElectroSliderRow("Frequency f", s.acFreqHz, 10.0..400.0, "Hz", accent, "c72_slider_f") { v -> vm.update { it.copy(acFreqHz = v) } }
      ElectroSliderRow("Primary I₁ pk", s.acIPeakA, 0.5..15.0, "A", accent, "c72_slider_i1") { v -> vm.update { it.copy(acIPeakA = v) } }
    }

    else -> CurrentCi20ControlsPanel(mode = mode, s = s, accent = accent, vm = vm)
  }
}
