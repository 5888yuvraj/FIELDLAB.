package com.example.ui.fluids

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.physics.fluids.*
import com.example.ui.designsystem.LabTokens
import com.example.ui.mechanics.LabSliderRow

/**
 * Interactive parameter controls for CI-10 modes (`F9–F28`).
 * Reuses shared [LabSliderRow] and [FluidChipRow].
 */
@Composable
internal fun FluidCi10ControlsPanel(
  mode: FluidMode,
  s: FluidUiState,
  accent: Color,
  vm: FluidViewModel,
) {
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    when (mode) {
      FluidMode.ATMOSPHERIC_PRESSURE -> {
        val p = s.atmosParams
        LabSliderRow("Altitude z", p.altitudeM, 0.0..20_000.0, "m", accent, "slider_f9_alt") { v -> vm.updateAtmos { it.copy(altitudeM = v) } }
        LabSliderRow("Gauge offset", p.gaugeOffsetPa / 1000.0, -50.0..250.0, "kPa", accent, "slider_f9_gauge") { v -> vm.updateAtmos { it.copy(gaugeOffsetPa = v * 1000.0) } }
      }
      FluidMode.MANOMETERS -> {
        val p = s.manometerParams
        FluidChipRow(ManometerKind.entries, p.kind, { it.label }, "mano_f10", accent) { k -> vm.updateManometer { it.copy(kind = k) } }
        FluidChipRow(listOf(FluidSubstancePreset.MERCURY, FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.OLIVE_OIL), p.manometerFluid, { it.label }, "manof_f10", accent) { fl -> vm.updateManometer { it.copy(manometerFluid = fl) } }
        LabSliderRow("Reading L", p.readingLengthM, -1.0..1.2, "m", accent, "slider_f10_len") { v -> vm.updateManometer { it.copy(readingLengthM = v) } }
        if (p.kind == ManometerKind.INCLINED_U_TUBE) {
          LabSliderRow("Angle θ", p.inclinationDeg, 10.0..90.0, "°", accent, "slider_f10_deg") { v -> vm.updateManometer { it.copy(inclinationDeg = v) } }
        }
      }
      FluidMode.BUOYANCY -> {
        val p = s.buoyancyParams
        FluidChipRow(FloatingObjectPreset.entries, p.objectPreset, { it.label }, "buoy_f11", accent) { pr -> vm.updateBuoyancy { it.copy(objectPreset = pr, objectDensityKgM3 = pr.densityKgM3, objectVolumeM3 = pr.defaultVolumeM3) } }
        FluidChipRow(listOf(FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.SEAWATER, FluidSubstancePreset.ETHANOL, FluidSubstancePreset.GLYCERIN), p.fluidPreset, { it.label }, "buoyf_f11", accent) { fl -> vm.updateBuoyancy { it.copy(fluidPreset = fl) } }
        LabSliderRow("Submerged %", p.submergedFraction * 100.0, 0.0..100.0, "%", accent, "slider_f11_sub") { v -> vm.updateBuoyancy { it.copy(submergedFraction = v / 100.0) } }
      }
      FluidMode.ARCHIMEDES_PRINCIPLE -> {
        val p = s.archimedesParams
        FluidChipRow(FloatingObjectPreset.entries, p.objectPreset, { it.label }, "arch_f12", accent) { pr -> vm.updateArchimedes { it.copy(objectPreset = pr, objectVolumeM3 = pr.defaultVolumeM3) } }
        LabSliderRow("Submerged %", p.submergedFraction * 100.0, 5.0..100.0, "%", accent, "slider_f12_sub") { v -> vm.updateArchimedes { it.copy(submergedFraction = v / 100.0) } }
        LabSliderRow("Volume V", p.objectVolumeM3 * 1000.0, 1.0..20.0, "L", accent, "slider_f12_vol") { v -> vm.updateArchimedes { it.copy(objectVolumeM3 = v / 1000.0) } }
      }
      FluidMode.FLOATING_SINKING -> {
        val p = s.floatingSinkingParams
        FluidChipRow(FloatingObjectPreset.entries, p.objectPreset, { it.label }, "fs_f13", accent) { pr -> vm.updateFloatingSinking { it.copy(objectPreset = pr, objectDensityKgM3 = pr.densityKgM3) } }
        LabSliderRow("Object ρ", p.objectDensityKgM3, 200.0..3000.0, "kg/m³", accent, "slider_f13_rho") { v -> vm.updateFloatingSinking { it.copy(objectDensityKgM3 = v) } }
        FluidChipRow(listOf(FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.SEAWATER, FluidSubstancePreset.ETHANOL), p.fluidPreset, { it.label }, "fsf_f13", accent) { fl -> vm.updateFloatingSinking { it.copy(fluidPreset = fl) } }
      }
      FluidMode.APPARENT_WEIGHT -> {
        val p = s.apparentWeightParams
        FluidChipRow(listOf(FloatingObjectPreset.ALUMINUM, FloatingObjectPreset.STEEL, FloatingObjectPreset.OAK_BLOCK), p.objectPreset, { it.label }, "aw_f14", accent) { pr -> vm.updateApparentWeight { it.copy(objectPreset = pr, objectVolumeM3 = pr.defaultVolumeM3) } }
        LabSliderRow("Submerged %", p.submergedFraction * 100.0, 0.0..100.0, "%", accent, "slider_f14_sub") { v -> vm.updateApparentWeight { it.copy(submergedFraction = v / 100.0) } }
      }
      FluidMode.CENTRE_OF_BUOYANCY -> {
        val p = s.centreOfBuoyancyParams
        LabSliderRow("Beam B", p.beamM, 1.5..8.0, "m", accent, "slider_f15_b") { v -> vm.updateCentreOfBuoyancy { it.copy(beamM = v) } }
        LabSliderRow("Draft T", p.draftM, 0.3..1.8, "m", accent, "slider_f15_t") { v -> vm.updateCentreOfBuoyancy { it.copy(draftM = v) } }
        LabSliderRow("KG height", p.kgHeightM, 0.3..3.0, "m", accent, "slider_f15_kg") { v -> vm.updateCentreOfBuoyancy { it.copy(kgHeightM = v) } }
        LabSliderRow("Heel θ", p.heelAngleDeg, -20.0..20.0, "°", accent, "slider_f15_th") { v -> vm.updateCentreOfBuoyancy { it.copy(heelAngleDeg = v) } }
      }
      FluidMode.STABILITY_FLOATING_BODIES -> {
        val p = s.floatingStabilityParams
        LabSliderRow("Beam B", p.beamM, 1.0..8.0, "m", accent, "slider_f16_b") { v -> vm.updateFloatingStability { it.copy(beamM = v) } }
        LabSliderRow("KG height", p.kgHeightM, 0.3..3.5, "m", accent, "slider_f16_kg") { v -> vm.updateFloatingStability { it.copy(kgHeightM = v) } }
        LabSliderRow("Heel θ", p.heelAngleDeg, -25.0..25.0, "°", accent, "slider_f16_th") { v -> vm.updateFloatingStability { it.copy(heelAngleDeg = v) } }
      }
      FluidMode.STREAMLINES -> {
        val p = s.streamlinesParams
        FluidChipRow(StreamlineFlowPreset.entries, p.preset, { it.label }, "str_f17", accent) { pr -> vm.updateStreamlines { it.copy(preset = pr) } }
        LabSliderRow("Speed U_∞", p.freeStreamU, 0.5..5.0, "m/s", accent, "slider_f17_u") { v -> vm.updateStreamlines { it.copy(freeStreamU = v) } }
        LabSliderRow("Strength / Γ", p.strength, -4.0..4.0, "m²/s", accent, "slider_f17_g") { v -> vm.updateStreamlines { it.copy(strength = v) } }
      }
      FluidMode.PATHLINES -> {
        val p = s.pathlinesParams
        FluidChipRow(UnsteadyFieldPreset.entries, p.preset, { it.label }, "pth_f18", accent) { pr -> vm.updatePathlines { it.copy(preset = pr) } }
        LabSliderRow("Osc. amp V_a", p.oscillationAmpV, 0.0..1.8, "m/s", accent, "slider_f18_a") { v -> vm.updatePathlines { it.copy(oscillationAmpV = v) } }
        LabSliderRow("Frequency ω", p.omegaRadS, 0.8..5.0, "rad/s", accent, "slider_f18_w") { v -> vm.updatePathlines { it.copy(omegaRadS = v) } }
      }
      FluidMode.STREAKLINES -> {
        val p = s.streaklinesParams
        FluidChipRow(UnsteadyFieldPreset.entries, p.preset, { it.label }, "stk_f19", accent) { pr -> vm.updateStreaklines { it.copy(preset = pr) } }
        LabSliderRow("Osc. amp V_a", p.oscillationAmpV, 0.0..1.8, "m/s", accent, "slider_f19_a") { v -> vm.updateStreaklines { it.copy(oscillationAmpV = v) } }
        LabSliderRow("Frequency ω", p.omegaRadS, 0.8..5.0, "rad/s", accent, "slider_f19_w") { v -> vm.updateStreaklines { it.copy(omegaRadS = v) } }
      }
      FluidMode.STEADY_UNSTEADY -> {
        val p = s.steadyUnsteadyParams
        FluidChipRow(UnsteadyFieldPreset.entries, p.preset, { it.label }, "su_f20", accent) { pr -> vm.updateSteadyUnsteady { it.copy(preset = pr) } }
        LabSliderRow("Unsteady amp", p.ampV, 0.0..2.5, "m/s", accent, "slider_f20_a") { v -> vm.updateSteadyUnsteady { it.copy(ampV = v) } }
        LabSliderRow("Base speed U", p.baseSpeedU, 0.5..4.0, "m/s", accent, "slider_f20_u") { v -> vm.updateSteadyUnsteady { it.copy(baseSpeedU = v) } }
      }
      FluidMode.LAMINAR_FLOW -> {
        val p = s.laminarFlowParams
        FluidChipRow(listOf(FluidSubstancePreset.GLYCERIN, FluidSubstancePreset.OLIVE_OIL, FluidSubstancePreset.FRESH_WATER), p.fluid, { it.label }, "lam_f21", accent) { fl -> vm.updateLaminarFlow { it.copy(fluid = fl) } }
        LabSliderRow("Mean speed U", p.meanVelocityMPerS, 0.05..3.0, "m/s", accent, "slider_f21_u") { v -> vm.updateLaminarFlow { it.copy(meanVelocityMPerS = v) } }
        LabSliderRow("Pipe D", p.pipeDiameterM * 100.0, 1.0..12.0, "cm", accent, "slider_f21_d") { v -> vm.updateLaminarFlow { it.copy(pipeDiameterM = v / 100.0) } }
      }
      FluidMode.TURBULENT_FLOW -> {
        val p = s.turbulentFlowParams
        FluidChipRow(listOf(FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.ETHANOL, FluidSubstancePreset.AIR), p.fluid, { it.label }, "trb_f22", accent) { fl -> vm.updateTurbulentFlow { it.copy(fluid = fl) } }
        LabSliderRow("Mean speed U", p.meanVelocityMPerS, 0.1..8.0, "m/s", accent, "slider_f22_u") { v -> vm.updateTurbulentFlow { it.copy(meanVelocityMPerS = v) } }
        LabSliderRow("Pipe D", p.pipeDiameterM * 100.0, 2.0..25.0, "cm", accent, "slider_f22_d") { v -> vm.updateTurbulentFlow { it.copy(pipeDiameterM = v / 100.0) } }
      }
      FluidMode.COMPRESSIBLE_FLOW -> {
        val p = s.compressibleFlowParams
        LabSliderRow("Mach M", p.mach, 0.0..3.0, "", accent, "slider_f23_m") { v -> vm.updateCompressibleFlow { it.copy(mach = v) } }
        LabSliderRow("Gas γ", p.gamma, 1.2..1.67, "", accent, "slider_f23_g") { v -> vm.updateCompressibleFlow { it.copy(gamma = v) } }
      }
      FluidMode.INCOMPRESSIBLE_FLOW -> {
        val p = s.incompressibleFlowParams
        FluidChipRow(listOf(FluidSubstancePreset.AIR, FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.SEAWATER), p.fluid, { it.label }, "inc_f24", accent) { fl -> vm.updateIncompressibleFlow { it.copy(fluid = fl) } }
        LabSliderRow("Flow speed v", p.speedMPerS, 1.0..350.0, "m/s", accent, "slider_f24_v") { v -> vm.updateIncompressibleFlow { it.copy(speedMPerS = v) } }
      }
      FluidMode.EQUATION_OF_CONTINUITY -> {
        val p = s.continuityParams
        LabSliderRow("Inlet A₁", p.area1M2, 0.02..0.16, "m²", accent, "slider_f25_a1") { v -> vm.updateContinuity { it.copy(area1M2 = v) } }
        LabSliderRow("Outlet A₂", p.area2M2, 0.01..0.12, "m²", accent, "slider_f25_a2") { v -> vm.updateContinuity { it.copy(area2M2 = v) } }
        LabSliderRow("Inlet v₁", p.velocity1MPerS, 0.5..6.0, "m/s", accent, "slider_f25_v1") { v -> vm.updateContinuity { it.copy(velocity1MPerS = v) } }
        FluidChipRow(listOf(false, true), p.compressible, { if (it) "Variable ρ" else "Constant ρ" }, "cmp_f25", accent) { c -> vm.updateContinuity { it.copy(compressible = c) } }
      }
      FluidMode.VOLUME_FLOW_RATE -> {
        val p = s.volumeFlowRateParams
        FluidChipRow(DuctShapePreset.entries, p.ductShape, { it.label }, "vfr_f26", accent) { sh -> vm.updateVolumeFlowRate { it.copy(ductShape = sh) } }
        LabSliderRow(if (p.ductShape == DuctShapePreset.CIRCULAR) "Diameter D" else "Width W", p.dim1M * 100.0, 5.0..40.0, "cm", accent, "slider_f26_d1") { v -> vm.updateVolumeFlowRate { it.copy(dim1M = v / 100.0) } }
        LabSliderRow("Velocity v", p.meanVelocityMPerS, 0.2..8.0, "m/s", accent, "slider_f26_v") { v -> vm.updateVolumeFlowRate { it.copy(meanVelocityMPerS = v) } }
      }
      FluidMode.MASS_FLOW_RATE -> {
        val p = s.massFlowRateParams
        LabSliderRow("ρ₁ inlet", p.density1KgM3, 0.5..10.0, "kg/m³", accent, "slider_f27_r1") { v -> vm.updateMassFlowRate { it.copy(density1KgM3 = v) } }
        LabSliderRow("ρ₂ outlet", p.density2KgM3, 0.5..10.0, "kg/m³", accent, "slider_f27_r2") { v -> vm.updateMassFlowRate { it.copy(density2KgM3 = v) } }
        LabSliderRow("v₁ inlet", p.velocity1MPerS, 1.0..20.0, "m/s", accent, "slider_f27_v1") { v -> vm.updateMassFlowRate { it.copy(velocity1MPerS = v) } }
      }
      FluidMode.BERNOULLIS_PRINCIPLE -> {
        val p = s.bernoulliParams
        FluidChipRow(listOf(FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.ETHANOL, FluidSubstancePreset.AIR), p.fluid, { it.label }, "brn_f28", accent) { fl -> vm.updateBernoulli { it.copy(fluid = fl) } }
        LabSliderRow("Inlet P₁", p.p1KPa, 50.0..400.0, "kPa", accent, "slider_f28_p1") { v -> vm.updateBernoulli { it.copy(p1KPa = v) } }
        LabSliderRow("Outlet A₂", p.area2M2, 0.015..0.12, "m²", accent, "slider_f28_a2") { v -> vm.updateBernoulli { it.copy(area2M2 = v) } }
        LabSliderRow("Elevation z₂", p.z2M, 0.0..8.0, "m", accent, "slider_f28_z2") { v -> vm.updateBernoulli { it.copy(z2M = v) } }
        LabSliderRow("Head loss h_L", p.headLossM, 0.0..6.0, "m", accent, "slider_f28_hl") { v -> vm.updateBernoulli { it.copy(headLossM = v) } }
      }
      else -> FluidCi11ControlsPanel(mode, s, accent, vm)
    }
  }
}
