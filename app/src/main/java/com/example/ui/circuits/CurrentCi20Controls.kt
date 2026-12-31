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
import com.example.physics.circuits.DcCircuitsAndRcFacade.SuperconductorMaterial
import com.example.physics.circuits.DcCircuitsAndRcFacade.TempMaterial
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.electrostatics.ElectroSliderRow

@Composable
internal fun CurrentCi20ControlsPanel(
  mode: CurrentMode,
  s: CurrentUiState,
  accent: Color,
  vm: CurrentViewModel,
) {
  when (mode) {
    CurrentMode.LINEAR_NONLINEAR_CONDUCTORS -> {
      ElectroSliderRow("Base R₀", s.resistanceOhm, 5.0..150.0, "Ω", accent, "c13_slider_r0") { v -> vm.update { it.copy(resistanceOhm = v) } }
      ElectroSliderRow("Sample V", s.viVoltageV, -10.0..10.0, "V", accent, "c13_slider_v") { v -> vm.update { it.copy(viVoltageV = v) } }
    }

    CurrentMode.TEMPERATURE_DEPENDENCE -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TempMaterial.entries.forEach { m ->
          LabPresetChip(m.label, s.tempMaterial == m, { vm.update { it.copy(tempMaterial = m) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("R₀ (ref)", s.r0Ohm, 1.0..500.0, "Ω", accent, "c14_slider_r0") { v -> vm.update { it.copy(r0Ohm = v) } }
      ElectroSliderRow("Temperature", s.tempC, -40.0..200.0, "°C", accent, "c14_slider_temp") { v -> vm.update { it.copy(tempC = v) } }
    }

    CurrentMode.SUPERCONDUCTIVITY -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SuperconductorMaterial.entries.forEach { m ->
          LabPresetChip(m.label, s.scMaterial == m, { vm.update { it.copy(scMaterial = m, scTempK = (m.tcK * 0.65).coerceAtLeast(0.5)) } }, accentColor = accent)
        }
      }
      val tMax = maxOf(12.0, s.scMaterial.tcK * 1.45)
      val bMax = if (s.scMaterial.isTypeTwo && s.scMaterial.tcK > 50.0) 10.0 else 0.5
      ElectroSliderRow("Temp T", s.scTempK.coerceIn(0.1, tMax), 0.1..tMax, "K", accent, "c15_slider_t") { v -> vm.update { it.copy(scTempK = v) } }
      ElectroSliderRow("Field B", s.scFieldT.coerceIn(0.0, bMax), 0.0..bMax, "T", accent, "c15_slider_b") { v -> vm.update { it.copy(scFieldT = v) } }
      ElectroSliderRow("I / I_c", s.scCurrentRatio, 0.0..1.4, "×", accent, "c15_slider_ic") { v -> vm.update { it.copy(scCurrentRatio = v) } }
    }

    CurrentMode.EMF, CurrentMode.INTERNAL_RESISTANCE, CurrentMode.TERMINAL_VOLTAGE -> {
      ElectroSliderRow("EMF ε", s.emfV, 1.5..24.0, "V", accent, "c16_slider_emf") { v -> vm.update { it.copy(emfV = v) } }
      ElectroSliderRow("Internal r", s.rIntOhm, 0.0..10.0, "Ω", accent, "c17_slider_rint") { v -> vm.update { it.copy(rIntOhm = v) } }
      ElectroSliderRow("Load R", s.rLoadOhm, 0.0..100.0, "Ω", accent, "c18_slider_rload") { v -> vm.update { it.copy(rLoadOhm = v) } }
    }

    CurrentMode.CELLS_SERIES -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Aiding (+ε₂)", !s.opposeSecondCell, { vm.update { it.copy(opposeSecondCell = false) } }, accentColor = accent)
        LabPresetChip("Opposing (−ε₂)", s.opposeSecondCell, { vm.update { it.copy(opposeSecondCell = true) } }, accentColor = accent)
      }
      ElectroSliderRow("ε₁", s.emfV, 1.5..18.0, "V", accent, "c19_slider_e1") { v -> vm.update { it.copy(emfV = v) } }
      ElectroSliderRow("ε₂", s.emf2V, 1.5..18.0, "V", accent, "c19_slider_e2") { v -> vm.update { it.copy(emf2V = v) } }
      ElectroSliderRow("Load R", s.rLoadOhm, 1.0..50.0, "Ω", accent, "c19_slider_rl") { v -> vm.update { it.copy(rLoadOhm = v) } }
    }

    CurrentMode.CELLS_PARALLEL -> {
      ElectroSliderRow("ε₁", s.emfV, 1.5..15.0, "V", accent, "c20_slider_e1") { v -> vm.update { it.copy(emfV = v) } }
      ElectroSliderRow("r₁", s.rIntOhm, 0.0..5.0, "Ω", accent, "c20_slider_r1") { v -> vm.update { it.copy(rIntOhm = v) } }
      ElectroSliderRow("ε₂", s.emf2V, 1.5..15.0, "V", accent, "c20_slider_e2") { v -> vm.update { it.copy(emf2V = v) } }
      ElectroSliderRow("r₂", s.rInt2Ohm, 0.0..5.0, "Ω", accent, "c20_slider_r2") { v -> vm.update { it.copy(rInt2Ohm = v) } }
    }

    CurrentMode.RESISTORS_SERIES, CurrentMode.RESISTORS_PARALLEL -> {
      if (mode == CurrentMode.RESISTORS_SERIES) {
        ElectroSliderRow("Supply V", s.voltageV, 1.0..48.0, "V", accent, "c21_slider_v") { v -> vm.update { it.copy(voltageV = v) } }
      } else {
        ElectroSliderRow("Total I", s.currentA, 0.2..12.0, "A", accent, "c22_slider_i") { v -> vm.update { it.copy(currentA = v) } }
      }
      ElectroSliderRow("R₁", s.r1Ohm, 2.0..100.0, "Ω", accent, "c21_slider_r1") { v -> vm.update { it.copy(r1Ohm = v) } }
      ElectroSliderRow("R₂", s.r2Ohm, 2.0..100.0, "Ω", accent, "c21_slider_r2") { v -> vm.update { it.copy(r2Ohm = v) } }
      ElectroSliderRow("R₃", s.r3Ohm, 2.0..100.0, "Ω", accent, "c21_slider_r3") { v -> vm.update { it.copy(r3Ohm = v) } }
    }

    CurrentMode.MIXED_NETWORKS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Bridge (Δ→Y / MNA)", s.useBridgeTopology, { vm.update { it.copy(useBridgeTopology = true) } }, accentColor = accent)
        LabPresetChip("Series-Parallel Ladder", !s.useBridgeTopology, { vm.update { it.copy(useBridgeTopology = false) } }, accentColor = accent)
      }
      ElectroSliderRow("Supply V", s.voltageV, 1.0..30.0, "V", accent, "c23_slider_v") { v -> vm.update { it.copy(voltageV = v) } }
      ElectroSliderRow("R₁", s.r1Ohm, 2.0..100.0, "Ω", accent, "c23_slider_r1") { v -> vm.update { it.copy(r1Ohm = v) } }
      ElectroSliderRow("R_bridge", s.rBridgeOhm, 2.0..100.0, "Ω", accent, "c23_slider_rb") { v -> vm.update { it.copy(rBridgeOhm = v) } }
    }

    CurrentMode.KCL -> {
      ElectroSliderRow("Source V₁", s.voltageV, 1.0..30.0, "V", accent, "c24_slider_v") { v -> vm.update { it.copy(voltageV = v) } }
      ElectroSliderRow("R₁ (in)", s.r1Ohm, 2.0..100.0, "Ω", accent, "c24_slider_r1") { v -> vm.update { it.copy(r1Ohm = v) } }
      ElectroSliderRow("R₂ (out)", s.r2Ohm, 2.0..100.0, "Ω", accent, "c24_slider_r2") { v -> vm.update { it.copy(r2Ohm = v) } }
      ElectroSliderRow("R₃ (out)", s.r3Ohm, 2.0..100.0, "Ω", accent, "c24_slider_r3") { v -> vm.update { it.copy(r3Ohm = v) } }
    }

    CurrentMode.KVL, CurrentMode.LOOP_NODE_ANALYSIS, CurrentMode.MESH_ANALYSIS, CurrentMode.NODAL_ANALYSIS -> {
      ElectroSliderRow("V₁", s.voltageV, 0.0..30.0, "V", accent, "c25_slider_v1") { v -> vm.update { it.copy(voltageV = v) } }
      ElectroSliderRow("V₂", s.emf2V, 0.0..30.0, "V", accent, "c25_slider_v2") { v -> vm.update { it.copy(emf2V = v) } }
      ElectroSliderRow("R₁", s.r1Ohm, 2.0..80.0, "Ω", accent, "c25_slider_r1") { v -> vm.update { it.copy(r1Ohm = v) } }
      ElectroSliderRow("R₃ (shared)", s.r3Ohm, 2.0..80.0, "Ω", accent, "c25_slider_r3") { v -> vm.update { it.copy(r3Ohm = v) } }
    }

    CurrentMode.WHEATSTONE_BRIDGE -> {
      ElectroSliderRow("R₁", s.r1Ohm, 20.0..250.0, "Ω", accent, "c29_slider_r1") { v -> vm.update { it.copy(r1Ohm = v) } }
      ElectroSliderRow("R₂", s.r2Ohm, 20.0..250.0, "Ω", accent, "c29_slider_r2") { v -> vm.update { it.copy(r2Ohm = v) } }
      ElectroSliderRow("R₃", s.r3Ohm, 20.0..250.0, "Ω", accent, "c29_slider_r3") { v -> vm.update { it.copy(r3Ohm = v) } }
      ElectroSliderRow("R₄ (test)", s.r4Ohm, 20.0..250.0, "Ω", accent, "c29_slider_r4") { v -> vm.update { it.copy(r4Ohm = v) } }
    }

    CurrentMode.METER_BRIDGE -> {
      ElectroSliderRow("Known R", s.rKnownOhm, 1.0..100.0, "Ω", accent, "c30_slider_rk") { v -> vm.update { it.copy(rKnownOhm = v) } }
      ElectroSliderRow("Null L", s.nullLengthCm, 10.0..90.0, "cm", accent, "c30_slider_l") { v -> vm.update { it.copy(nullLengthCm = v) } }
      ElectroSliderRow("End corr ΔL", s.endCorrLeftCm, 0.0..3.0, "cm", accent, "c30_slider_ec") { v -> vm.update { it.copy(endCorrLeftCm = v, endCorrRightCm = v) } }
    }

    CurrentMode.POTENTIOMETER -> {
      ElectroSliderRow("Driver E_d", s.emfV, 1.5..12.0, "V", accent, "c31_slider_ed") { v -> vm.update { it.copy(emfV = v) } }
      ElectroSliderRow("Test E₁", s.emf2V, 0.5..6.0, "V", accent, "c31_slider_e1") { v -> vm.update { it.copy(emf2V = v) } }
      ElectroSliderRow("Test E₂", s.potTest2V, 0.5..6.0, "V", accent, "c31_slider_e2") { v -> vm.update { it.copy(potTest2V = v) } }
      ElectroSliderRow("Cell r", s.rIntOhm, 0.2..8.0, "Ω", accent, "c31_slider_r") { v -> vm.update { it.copy(rIntOhm = v) } }
    }

    CurrentMode.GALVANOMETER -> {
      ElectroSliderRow("Applied I", s.galvCurrentMa, -1.5..1.5, "mA", accent, "c32_slider_i") { v -> vm.update { it.copy(galvCurrentMa = v) } }
      ElectroSliderRow("Coil R_g", s.rCoilOhm, 10.0..500.0, "Ω", accent, "c32_slider_rg") { v -> vm.update { it.copy(rCoilOhm = v) } }
    }

    CurrentMode.AMMETER_VOLTMETER -> {
      ElectroSliderRow("Load R_L", s.rLoadOhm, 20.0..500.0, "Ω", accent, "c33_slider_rl") { v -> vm.update { it.copy(rLoadOhm = v) } }
      ElectroSliderRow("Ammeter R_A", s.rAmmeterOhm, 0.1..20.0, "Ω", accent, "c33_slider_ra") { v -> vm.update { it.copy(rAmmeterOhm = v) } }
      ElectroSliderRow("Voltmeter R_V", s.rVoltmeterOhm, 200.0..5000.0, "Ω", accent, "c33_slider_rv") { v -> vm.update { it.copy(rVoltmeterOhm = v) } }
    }

    CurrentMode.ELECTRICAL_POWER, CurrentMode.JOULE_HEATING, CurrentMode.ENERGY_CONSUMPTION -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("DC", !s.useAcRms, { vm.update { it.copy(useAcRms = false) } }, accentColor = accent)
        LabPresetChip("Sinusoidal AC (RMS)", s.useAcRms, { vm.update { it.copy(useAcRms = true) } }, accentColor = accent)
      }
      ElectroSliderRow(if (s.useAcRms) "Peak V_p" else "Voltage V", s.voltageV, 5.0..240.0, "V", accent, "c34_slider_v") { v -> vm.update { it.copy(voltageV = v) } }
      ElectroSliderRow("Resistance R", s.resistanceOhm, 2.0..120.0, "Ω", accent, "c34_slider_r") { v -> vm.update { it.copy(resistanceOhm = v) } }
      ElectroSliderRow("Duration", s.durationHours, 0.5..12.0, "h", accent, "c36_slider_h") { v -> vm.update { it.copy(durationHours = v) } }
    }

    CurrentMode.MAX_POWER_TRANSFER -> {
      ElectroSliderRow("V_th", s.emfV, 2.0..30.0, "V", accent, "c37_slider_vth") { v -> vm.update { it.copy(emfV = v) } }
      ElectroSliderRow("R_th", s.rIntOhm, 5.0..60.0, "Ω", accent, "c37_slider_rth") { v -> vm.update { it.copy(rIntOhm = v) } }
      ElectroSliderRow("Load R_L", s.rLoadOhm, 1.0..120.0, "Ω", accent, "c37_slider_rl") { v -> vm.update { it.copy(rLoadOhm = v) } }
    }

    CurrentMode.THEVENIN_THEOREM, CurrentMode.NORTON_THEOREM -> {
      ElectroSliderRow("Source V₁", s.voltageV, 2.0..36.0, "V", accent, "c38_slider_v1") { v -> vm.update { it.copy(voltageV = v) } }
      ElectroSliderRow("R₁", s.r1Ohm, 2.0..60.0, "Ω", accent, "c38_slider_r1") { v -> vm.update { it.copy(r1Ohm = v) } }
      ElectroSliderRow("Load R_L", s.rLoadOhm, 2.0..120.0, "Ω", accent, "c38_slider_rl") { v -> vm.update { it.copy(rLoadOhm = v) } }
    }

    CurrentMode.SUPERPOSITION_THEOREM -> {
      ElectroSliderRow("Source V₁", s.voltageV, -20.0..20.0, "V", accent, "c40_slider_v1") { v -> vm.update { it.copy(voltageV = v) } }
      ElectroSliderRow("Source I_src", s.currentA, -2.0..2.0, "A", accent, "c40_slider_is") { v -> vm.update { it.copy(currentA = v) } }
      ElectroSliderRow("Dep. g_m", s.vccsGmS, 0.0..0.08, "S", accent, "c40_slider_gm") { v -> vm.update { it.copy(vccsGmS = v) } }
    }

    CurrentMode.CAPACITOR_CHARGING, CurrentMode.CAPACITOR_DISCHARGING -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Trap-BE (2nd order)", s.useTrapBe, { vm.update { it.copy(useTrapBe = true) } }, accentColor = accent)
        LabPresetChip("Backward Euler", !s.useTrapBe, { vm.update { it.copy(useTrapBe = false) } }, accentColor = accent)
      }
      ElectroSliderRow(if (mode == CurrentMode.CAPACITOR_CHARGING) "Supply V_s" else "Initial V₀", s.voltageV, 2.0..24.0, "V", accent, "c41_slider_v") { v -> vm.update { it.copy(voltageV = v) } }
      ElectroSliderRow("R", s.rcROhm, 200.0..5000.0, "Ω", accent, "c41_slider_r") { v -> vm.update { it.copy(rcROhm = v) } }
      ElectroSliderRow("C", s.rcCUf, 10.0..500.0, "μF", accent, "c41_slider_c") { v -> vm.update { it.copy(rcCUf = v) } }
      ElectroSliderRow("Probe t/τ", s.rcProbeTau, 0.0..5.0, "τ", accent, "c41_slider_tau") { v -> vm.update { it.copy(rcProbeTau = v) } }
    }

    else -> Unit
  }
}
