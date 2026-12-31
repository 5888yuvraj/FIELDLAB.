package com.example.ui.circuits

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
import com.example.physics.circuits.CurrentFundamentalsFacade.CurrentProfile
import com.example.physics.circuits.CurrentFundamentalsFacade.MaterialPreset
import com.example.physics.circuits.CurrentFundamentalsFacade.ViDevice
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.electrostatics.ElectroSliderRow

@Composable
internal fun CurrentControlsPanel(
  mode: CurrentMode,
  s: CurrentUiState,
  accent: Color,
  vm: CurrentViewModel,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    when (mode) {
      CurrentMode.ELECTRIC_CURRENT -> {
        ElectroSliderRow("Charge ΔQ", s.chargeC, -100.0..100.0, "C", accent, "current_slider_q") { v -> vm.update { it.copy(chargeC = v) } }
        ElectroSliderRow("Time Δt", s.timeS, 0.2..30.0, "s", accent, "current_slider_t") { v -> vm.update { it.copy(timeS = v) } }
      }

      CurrentMode.CONVENTIONAL_VS_ELECTRON -> {
        ElectroSliderRow("Signed current I", s.currentA, -15.0..15.0, "A", accent, "current_slider_i") { v -> vm.update { it.copy(currentA = v) } }
        ElectroSliderRow("Wire area A", s.areaMm2, 0.5..15.0, "mm²", accent, "current_slider_area") { v -> vm.update { it.copy(areaMm2 = v) } }
      }

      CurrentMode.CURRENT_DENSITY,
      CurrentMode.DRIFT_VELOCITY,
      CurrentMode.CARRIER_MOBILITY -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          MaterialPreset.entries.take(5).forEach { mat ->
            LabPresetChip(mat.label.substringBefore(" ("), s.material == mat, { vm.update { it.copy(material = mat) } }, accentColor = accent)
          }
        }
        ElectroSliderRow("Current I", s.currentA, 0.2..30.0, "A", accent, "current_slider_i") { v -> vm.update { it.copy(currentA = v) } }
        ElectroSliderRow("Wire area A", s.areaMm2, 0.3..20.0, "mm²", accent, "current_slider_area") { v -> vm.update { it.copy(areaMm2 = v) } }
      }

      CurrentMode.CURRENT_CHARGE_RELATION -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          CurrentProfile.entries.forEach { prof ->
            LabPresetChip(prof.label, s.profile == prof, { vm.update { it.copy(profile = prof) } }, accentColor = accent)
          }
        }
        ElectroSliderRow("Peak current", s.peakCurrentA, 0.5..15.0, "A", accent, "current_slider_ipeak") { v -> vm.update { it.copy(peakCurrentA = v) } }
        ElectroSliderRow("Duration T", s.durationS, 1.0..15.0, "s", accent, "current_slider_dur") { v -> vm.update { it.copy(durationS = v) } }
      }

      CurrentMode.CONDUCTORS_SEMICONDUCTORS_INSULATORS,
      CurrentMode.ELECTRICAL_CONDUCTIVITY,
      CurrentMode.ELECTRICAL_RESISTIVITY -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          MaterialPreset.entries.forEach { mat ->
            LabPresetChip(mat.label, s.material == mat, { vm.update { it.copy(material = mat) } }, accentColor = accent)
          }
        }
      }

      CurrentMode.RESISTANCE -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          MaterialPreset.entries.take(5).forEach { mat ->
            LabPresetChip(mat.label.substringBefore(" ("), s.material == mat, { vm.update { it.copy(material = mat) } }, accentColor = accent)
          }
        }
        ElectroSliderRow("Length L", s.lengthM, 0.5..100.0, "m", accent, "current_slider_l") { v -> vm.update { it.copy(lengthM = v) } }
        ElectroSliderRow("Area A", s.areaMm2, 0.2..20.0, "mm²", accent, "current_slider_area") { v -> vm.update { it.copy(areaMm2 = v) } }
      }

      CurrentMode.OHMS_LAW -> {
        ElectroSliderRow("Voltage V", s.voltageV, 0.0..50.0, "V", accent, "current_slider_v") { v -> vm.update { it.copy(voltageV = v) } }
        ElectroSliderRow("Resistance R", s.resistanceOhm, 2.0..200.0, "Ω", accent, "current_slider_r") { v -> vm.update { it.copy(resistanceOhm = v) } }
      }

      CurrentMode.VI_CHARACTERISTICS -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          ViDevice.entries.forEach { dev ->
            LabPresetChip(
              label = dev.label,
              selected = s.viDevice == dev,
              onClick = {
                vm.update {
                  it.copy(
                    viDevice = dev,
                    viVoltageV = if (dev == ViDevice.DIODE) 0.65 else 5.0,
                  )
                }
              },
              accentColor = accent,
            )
          }
        }
        if (s.viDevice == ViDevice.DIODE) {
          ElectroSliderRow("Bias V", s.viVoltageV, -1.0..0.85, "V", accent, "current_slider_vi_v") { v -> vm.update { it.copy(viVoltageV = v) } }
        } else {
          ElectroSliderRow("Base R₀", s.resistanceOhm, 5.0..150.0, "Ω", accent, "current_slider_r") { v -> vm.update { it.copy(resistanceOhm = v) } }
          ElectroSliderRow("Voltage V", s.viVoltageV, -10.0..10.0, "V", accent, "current_slider_vi_v") { v -> vm.update { it.copy(viVoltageV = v) } }
        }
      }

      else -> CurrentCi20ControlsPanel(mode = mode, s = s, accent = accent, vm = vm)
    }
  }
}
