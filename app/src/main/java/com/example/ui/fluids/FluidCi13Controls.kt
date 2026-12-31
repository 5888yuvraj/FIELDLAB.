package com.example.ui.fluids

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.physics.fluids.*
import com.example.ui.mechanics.LabSliderRow

/** Interactive control panels for CI-13 Fluid Mechanics (`F69–F79`). */
@Composable
internal fun FluidCi13ControlsPanel(
  mode: FluidMode,
  s: FluidUiState,
  accent: Color,
  vm: FluidViewModel,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    when (mode) {
      FluidMode.HYPERSONIC_FLOW -> {
        val p = s.hypersonicParams
        LabSliderRow("Mach M", p.mach, 1.5..16.0, "", accent, "slider_f69_m") { v -> vm.updateHypersonic { it.copy(mach = v) } }
        LabSliderRow("Free T∞", p.freestreamTempK, 150.0..400.0, "K", accent, "slider_f69_t") { v -> vm.updateHypersonic { it.copy(freestreamTempK = v) } }
        LabSliderRow("Nose r_n", p.noseRadiusM, 0.05..1.5, "m", accent, "slider_f69_rn") { v -> vm.updateHypersonic { it.copy(noseRadiusM = v) } }
      }
      FluidMode.CAVITATION -> {
        val p = s.cavitationParams
        LabSliderRow("Upstream P₁", p.upstreamPressureKPa, 20.0..300.0, "kPa", accent, "slider_f70_p1") { v -> vm.updateCavitation { it.copy(upstreamPressureKPa = v) } }
        LabSliderRow("Speed v₁", p.freestreamSpeedMPerS, 1.0..15.0, "m/s", accent, "slider_f70_v1") { v -> vm.updateCavitation { it.copy(freestreamSpeedMPerS = v) } }
        LabSliderRow("Throat A₂/A₁", p.areaRatio, 0.25..0.85, "", accent, "slider_f70_ar") { v -> vm.updateCavitation { it.copy(areaRatio = v) } }
      }
      FluidMode.FLUID_INSTABILITIES -> {
        val p = s.instabilityParams
        LabSliderRow("Growth σ", p.growthRatePerS, -2.5..2.5, "s⁻¹", accent, "slider_f71_s") { v -> vm.updateInstability { it.copy(growthRatePerS = v) } }
        LabSliderRow("Wavenumber k", p.wavenumberPerM, 1.0..12.0, "m⁻¹", accent, "slider_f71_k") { v -> vm.updateInstability { it.copy(wavenumberPerM = v) } }
        LabSliderRow("Time t", p.evalTimeS, 0.0..3.0, "s", accent, "slider_f71_t") { v -> vm.updateInstability { it.copy(evalTimeS = v) } }
      }
      FluidMode.RAYLEIGH_TAYLOR -> {
        val p = s.rayleighTaylorParams
        LabSliderRow("Upper ρ₂", p.rhoUpperKgM3, 200.0..2_000.0, "kg/m³", accent, "slider_f72_r2") { v -> vm.updateRayleighTaylor { it.copy(rhoUpperKgM3 = v) } }
        LabSliderRow("Lower ρ₁", p.rhoLowerKgM3, 200.0..2_000.0, "kg/m³", accent, "slider_f72_r1") { v -> vm.updateRayleighTaylor { it.copy(rhoLowerKgM3 = v) } }
        LabSliderRow("Wavenumber k", p.wavenumberPerM, 5.0..120.0, "m⁻¹", accent, "slider_f72_k") { v -> vm.updateRayleighTaylor { it.copy(wavenumberPerM = v) } }
      }
      FluidMode.KELVIN_HELMHOLTZ -> {
        val p = s.kelvinHelmholtzParams
        LabSliderRow("Shear ΔU", p.shearVelocityMPerS, 0.0..25.0, "m/s", accent, "slider_f73_du") { v -> vm.updateKelvinHelmholtz { it.copy(shearVelocityMPerS = v) } }
        LabSliderRow("Wavenumber k", p.wavenumberPerM, 2.0..60.0, "m⁻¹", accent, "slider_f73_k") { v -> vm.updateKelvinHelmholtz { it.copy(wavenumberPerM = v) } }
        LabSliderRow("Tension γ", p.surfaceTensionNPerM * 1e3, 0.0..120.0, "mN/m", accent, "slider_f73_g") { v -> vm.updateKelvinHelmholtz { it.copy(surfaceTensionNPerM = v / 1e3) } }
      }
      FluidMode.CFD -> {
        val p = s.cfdCavityParams
        FluidChipRow(listOf(9, 13, 17), p.gridSize, { "${it}×${it}" }, "cfd_grid_f74", accent) { n -> vm.updateCfdCavity { it.copy(gridSize = n) } }
        LabSliderRow("Reynolds Re", p.reynoldsTarget, 10.0..120.0, "", accent, "slider_f74_re") { v -> vm.updateCfdCavity { it.copy(reynoldsTarget = v) } }
      }
      FluidMode.MULTIPHASE_FLOW -> {
        val p = s.multiphaseParams
        FluidChipRow(MultiphaseKind.entries, p.kind, { it.label }, "mp_f75", accent) { k -> vm.updateMultiphase { it.copy(kind = k) } }
        LabSliderRow("Fraction α", p.dispersedFraction, 0.05..0.85, "", accent, "slider_f75_a") { v -> vm.updateMultiphase { it.copy(dispersedFraction = v) } }
        LabSliderRow("Diameter d", p.particleDiameterMm, 0.5..12.0, "mm", accent, "slider_f75_d") { v -> vm.updateMultiphase { it.copy(particleDiameterMm = v) } }
      }
      FluidMode.FLUID_STRUCTURE_INTERACTION -> {
        val p = s.fsiParams
        LabSliderRow("Wind U∞", p.flowSpeedMPerS, 1.0..20.0, "m/s", accent, "slider_f76_u") { v -> vm.updateFsi { it.copy(flowSpeedMPerS = v) } }
        LabSliderRow("Stiffness k", p.stiffnessNPerM, 10.0..150.0, "N/m", accent, "slider_f76_k") { v -> vm.updateFsi { it.copy(stiffnessNPerM = v) } }
        LabSliderRow("Damping c", p.dampingNsPerM, 0.2..8.0, "N·s/m", accent, "slider_f76_c") { v -> vm.updateFsi { it.copy(dampingNsPerM = v) } }
      }
      FluidMode.SHALLOW_WATER_EQUATIONS -> {
        val p = s.shallowWaterParams
        LabSliderRow("Left h_L", p.leftDepthM, 0.5..5.0, "m", accent, "slider_f77_hl") { v -> vm.updateShallowWater { it.copy(leftDepthM = v) } }
        LabSliderRow("Right h_R", p.rightDepthM, 0.0..3.0, "m", accent, "slider_f77_hr") { v -> vm.updateShallowWater { it.copy(rightDepthM = v) } }
        LabSliderRow("Time t", p.evalTimeS, 0.0..2.0, "s", accent, "slider_f77_t") { v -> vm.updateShallowWater { it.copy(evalTimeS = v) } }
      }
      FluidMode.OPEN_CHANNEL_FLOW -> {
        val p = s.openChannelParams
        FluidChipRow(ChannelShapePreset.entries, p.shape, { it.label }, "oc_f78", accent) { sh -> vm.updateOpenChannel { it.copy(shape = sh) } }
        LabSliderRow("Discharge Q", p.dischargeM3PerS, 0.5..30.0, "m³/s", accent, "slider_f78_q") { v -> vm.updateOpenChannel { it.copy(dischargeM3PerS = v) } }
        LabSliderRow("Slope S₀", p.bedSlope * 1e3, 0.2..20.0, "‰", accent, "slider_f78_s") { v -> vm.updateOpenChannel { it.copy(bedSlope = v / 1e3) } }
      }
      FluidMode.HYDRAULIC_JUMPS -> {
        val p = s.hydraulicJumpParams
        LabSliderRow("Depth y₁", p.depth1M, 0.1..1.5, "m", accent, "slider_f79_y1") { v -> vm.updateHydraulicJump { it.copy(depth1M = v) } }
        LabSliderRow("Speed v₁", p.velocity1MPerS, 2.5..16.0, "m/s", accent, "slider_f79_v1") { v -> vm.updateHydraulicJump { it.copy(velocity1MPerS = v) } }
      }
      else -> Unit
    }
  }
}
