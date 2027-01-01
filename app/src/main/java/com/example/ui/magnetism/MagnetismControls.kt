package com.example.ui.magnetism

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
import com.example.physics.electromagnetism.MagnetismFacade.MagneticSample
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.electrostatics.ElectroSliderRow

@Composable
internal fun MagnetismControlsPanel(
  mode: MagnetismMode,
  s: MagnetismUiState,
  accent: Color,
  vm: MagnetismViewModel,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    when (mode) {
      MagnetismMode.MAGNETIC_FIELDS, MagnetismMode.MAGNETIC_FIELD_STRENGTH -> {
        ElectroSliderRow("Field B", s.bMt, 1.0..200.0, "mT", accent, "em1_b") { v -> vm.update { it.copy(bMt = v) } }
        ElectroSliderRow("Rel. perm μ_r", s.muR, 1.0..20.0, "", accent, "em2_mur") { v -> vm.update { it.copy(muR = v) } }
      }
      MagnetismMode.MAGNETIC_FLUX -> {
        ElectroSliderRow("Field B", s.bMt, 1.0..200.0, "mT", accent, "em3_b") { v -> vm.update { it.copy(bMt = v) } }
        ElectroSliderRow("Area A", s.areaCm2, 5.0..200.0, "cm²", accent, "em3_a") { v -> vm.update { it.copy(areaCm2 = v) } }
        ElectroSliderRow("Angle θ", s.angleDeg, 0.0..180.0, "°", accent, "em3_ang") { v -> vm.update { it.copy(angleDeg = v) } }
      }
      MagnetismMode.MAGNETIC_FIELD_LINES -> {
        ElectroSliderRow("Dipole Moment", s.momentAM2, 0.2..5.0, "A·m²", accent, "em4_m") { v -> vm.update { it.copy(momentAM2 = v) } }
      }
      MagnetismMode.MAGNETIC_POLES -> {
        MagChipRow(listOf(false, true), { if (it) "Like (Repel)" else "Unlike (Attract)" }, { it == s.likePoles }, accent) { l -> vm.update { it.copy(likePoles = l) } }
        ElectroSliderRow("Pole p", s.poleStrength, 0.5..10.0, "A·m", accent, "em5_p") { v -> vm.update { it.copy(poleStrength = v) } }
        ElectroSliderRow("Separation", s.sepCm, 1.0..20.0, "cm", accent, "em5_r") { v -> vm.update { it.copy(sepCm = v) } }
      }
      MagnetismMode.MAGNETIC_DIPOLES -> {
        ElectroSliderRow("Moment m", s.momentAM2, 0.2..10.0, "A·m²", accent, "em6_m") { v -> vm.update { it.copy(momentAM2 = v) } }
        ElectroSliderRow("Distance r", s.sepCm, 2.0..20.0, "cm", accent, "em6_r") { v -> vm.update { it.copy(sepCm = v) } }
      }
      MagnetismMode.BAR_MAGNET_FIELD -> {
        ElectroSliderRow("Length L", s.barLenCm, 2.0..16.0, "cm", accent, "em8_l") { v -> vm.update { it.copy(barLenCm = v, barProbeZCm = maxOf(it.barProbeZCm, v * 0.6)) } }
        ElectroSliderRow("Magnetization M", s.barMKApm, 100.0..1200.0, "kA/m", accent, "em8_m") { v -> vm.update { it.copy(barMKApm = v) } }
        ElectroSliderRow("Probe z", s.barProbeZCm, 5.0..28.0, "cm", accent, "em8_z") { v -> vm.update { it.copy(barProbeZCm = maxOf(v, it.barLenCm * 0.55)) } }
      }
      MagnetismMode.EARTH_MAGNETIC_FIELD -> {
        ElectroSliderRow("Latitude λ", s.latitudeDeg, -85.0..85.0, "°", accent, "em9_lat") { v -> vm.update { it.copy(latitudeDeg = v) } }
      }
      MagnetismMode.MAGNETIC_MATERIALS, MagnetismMode.DIAMAGNETISM, MagnetismMode.PARAMAGNETISM, MagnetismMode.FERROMAGNETISM -> {
        if (mode == MagnetismMode.MAGNETIC_MATERIALS) {
          MagChipRow(MagneticSample.entries, { it.label }, { it == s.sample }, accent) { smp -> vm.update { it.copy(sample = smp) } }
        }
        ElectroSliderRow("Applied H", s.hAPerM, 100.0..5000.0, "A/m", accent, "em10_h") { v -> vm.update { it.copy(hAPerM = v) } }
        ElectroSliderRow("Temp T", s.tempK, 100.0..1300.0, "K", accent, "em10_t") { v -> vm.update { it.copy(tempK = v) } }
      }
      MagnetismMode.MAGNETIC_DOMAINS -> {
        ElectroSliderRow("Applied H", s.hAPerM, -4000.0..4000.0, "A/m", accent, "em14_h") { v -> vm.update { it.copy(hAPerM = v) } }
      }
      MagnetismMode.MAGNETIC_HYSTERESIS -> {
        ElectroSliderRow("Coercivity H_c", s.hcAPerM, 200.0..2000.0, "A/m", accent, "em15_hc") { v -> vm.update { it.copy(hcAPerM = v) } }
        ElectroSliderRow("Saturation B_s", s.bSatT, 0.4..2.2, "T", accent, "em15_bs") { v -> vm.update { it.copy(bSatT = v) } }
        ElectroSliderRow("Drive H_peak", s.hAPerM, 1000.0..5000.0, "A/m", accent, "em15_hp") { v -> vm.update { it.copy(hAPerM = v) } }
      }
      MagnetismMode.MAGNETIC_FORCE_MOVING_CHARGES, MagnetismMode.MOTION_UNIFORM_B, MagnetismMode.HELICAL_MOTION -> {
        MagChipRow(listOf(false, true), { if (it) "Proton (+e)" else "Electron (−e)" }, { it == s.isProton }, accent) { p -> vm.update { it.copy(isProton = p) } }
        ElectroSliderRow("Field B", s.bMt, 5.0..200.0, "mT", accent, "em17_b") { v -> vm.update { it.copy(bMt = v) } }
        ElectroSliderRow("Speed v", s.speedKmps, 50.0..2000.0, "km/s", accent, "em17_v") { v -> vm.update { it.copy(speedKmps = v) } }
        if (mode != MagnetismMode.MOTION_UNIFORM_B) {
          ElectroSliderRow("Pitch α", s.pitchDeg, 10.0..90.0, "°", accent, "em20_a") { v -> vm.update { it.copy(pitchDeg = v) } }
        }
      }
      MagnetismMode.MASS_SPECTROMETER -> {
        ElectroSliderRow("Field B", s.bMt, 50.0..500.0, "mT", accent, "em23_b") { v -> vm.update { it.copy(bMt = v) } }
        ElectroSliderRow("Accel V", s.accelV, 500.0..10000.0, "V", accent, "em23_v") { v -> vm.update { it.copy(accelV = v) } }
        ElectroSliderRow("Ion Mass", s.massU, 1.0..40.0, "u", accent, "em23_m") { v -> vm.update { it.copy(massU = v) } }
      }
      MagnetismMode.CYCLOTRON -> {
        ElectroSliderRow("Field B", s.cycBT, 0.2..2.5, "T", accent, "em24_b") { v -> vm.update { it.copy(cycBT = v) } }
        ElectroSliderRow("Dee Voltage", s.cycDeeKv, 10.0..200.0, "kV", accent, "em24_vd") { v -> vm.update { it.copy(cycDeeKv = v) } }
        ElectroSliderRow("Radius R", s.cycRadiusCm, 10.0..80.0, "cm", accent, "em24_r") { v -> vm.update { it.copy(cycRadiusCm = v) } }
      }
      MagnetismMode.FORCE_ON_WIRES, MagnetismMode.FORCE_PARALLEL_CURRENTS -> {
        ElectroSliderRow("Current I₁", s.wireI1A, -20.0..20.0, "A", accent, "em25_i1") { v -> vm.update { it.copy(wireI1A = v) } }
        ElectroSliderRow("Current I₂", s.wireI2A, -20.0..20.0, "A", accent, "em26_i2") { v -> vm.update { it.copy(wireI2A = v) } }
        ElectroSliderRow("Separation d", s.sepCm, 1.0..20.0, "cm", accent, "em26_d") { v -> vm.update { it.copy(sepCm = v) } }
      }
      MagnetismMode.MAGNETIC_MOMENT, MagnetismMode.TORQUE_CURRENT_LOOP, MagnetismMode.DIPOLE_IN_FIELD -> {
        ElectroSliderRow("Turns N", s.loopTurns.toDouble(), 1.0..100.0, "", accent, "em27_n") { v -> vm.update { it.copy(loopTurns = v.toInt().coerceAtLeast(1)) } }
        ElectroSliderRow("Current I", s.wireI1A, 0.5..20.0, "A", accent, "em27_i") { v -> vm.update { it.copy(wireI1A = v) } }
        ElectroSliderRow("Angle θ", s.angleDeg, 0.0..180.0, "°", accent, "em27_ang") { v -> vm.update { it.copy(angleDeg = v) } }
      }
      else -> MagnetismAdvControlsPanel(mode, s, accent, vm)
    }
  }
}

@Composable
private fun <T> MagChipRow(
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
