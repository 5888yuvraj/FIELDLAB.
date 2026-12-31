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
 * Interactive parameter controls for CI-11 modes (`F29–F48`).
 * Reuses shared [LabSliderRow] and [FluidChipRow].
 */
@Composable
internal fun FluidCi11ControlsPanel(
  mode: FluidMode,
  s: FluidUiState,
  accent: Color,
  vm: FluidViewModel,
) {
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    when (mode) {
      FluidMode.VENTURI_EFFECT -> {
        val p = s.venturiParams
        FluidChipRow(listOf(FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.ETHANOL, FluidSubstancePreset.AIR), p.fluid, { it.label }, "vent_f29", accent) { fl -> vm.updateVenturi { it.copy(fluid = fl) } }
        LabSliderRow("Throat d₂", p.throatDiameterM * 100.0, 4.0..14.0, "cm", accent, "slider_f29_d2") { v -> vm.updateVenturi { it.copy(throatDiameterM = v / 100.0) } }
        LabSliderRow("Drop ΔP₁₂", p.deltaP12KPa, 5.0..180.0, "kPa", accent, "slider_f29_dp") { v -> vm.updateVenturi { it.copy(deltaP12KPa = v) } }
        LabSliderRow("Recovery η", p.recoveryFactor * 100.0, 40.0..100.0, "%", accent, "slider_f29_rec") { v -> vm.updateVenturi { it.copy(recoveryFactor = v / 100.0) } }
      }
      FluidMode.TORRICELLIS_THEOREM -> {
        val p = s.torricelliParams
        LabSliderRow("Head h", p.headM, 0.0..15.0, "m", accent, "slider_f30_h") { v -> vm.updateTorricelli { it.copy(headM = v) } }
        LabSliderRow("Orifice d", p.orificeDiameterM * 100.0, 1.0..10.0, "cm", accent, "slider_f30_d") { v -> vm.updateTorricelli { it.copy(orificeDiameterM = v / 100.0) } }
        LabSliderRow("Coeff C_v", p.cv, 0.6..1.0, "", accent, "slider_f30_cv") { v -> vm.updateTorricelli { it.copy(cv = v) } }
        LabSliderRow("Coeff C_c", p.cc, 0.55..1.0, "", accent, "slider_f30_cc") { v -> vm.updateTorricelli { it.copy(cc = v) } }
      }
      FluidMode.DYNAMIC_PRESSURE -> {
        val p = s.dynamicPressureParams
        FluidChipRow(listOf(FluidSubstancePreset.AIR, FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.ETHANOL), p.fluid, { it.label }, "dyn_f31", accent) { fl -> vm.updateDynamicPressure { it.copy(fluid = fl) } }
        LabSliderRow("Speed v", p.speedMPerS, 0.0..180.0, "m/s", accent, "slider_f31_v") { v -> vm.updateDynamicPressure { it.copy(speedMPerS = v) } }
        LabSliderRow("Static P_s", p.staticPressureKPa, 50.0..250.0, "kPa", accent, "slider_f31_ps") { v -> vm.updateDynamicPressure { it.copy(staticPressureKPa = v) } }
      }
      FluidMode.PITOT_TUBE -> {
        val p = s.pitotParams
        FluidChipRow(listOf(FluidSubstancePreset.AIR, FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.SEAWATER), p.fluid, { it.label }, "pit_f32", accent) { fl -> vm.updatePitot { it.copy(fluid = fl) } }
        LabSliderRow("P₀ − P_s", p.deltaPPa, 0.0..12_000.0, "Pa", accent, "slider_f32_dp") { v -> vm.updatePitot { it.copy(deltaPPa = v) } }
      }
      FluidMode.EULERS_EQUATION -> {
        val p = s.eulerParams
        FluidChipRow(EulerCasePreset.entries, p.preset, { it.label }, "eul_f33", accent) { pr -> vm.updateEuler { it.copy(preset = pr) } }
        LabSliderRow("Inlet v₀", p.inletSpeedMPerS, 0.5..10.0, "m/s", accent, "slider_f33_v0") { v -> vm.updateEuler { it.copy(inletSpeedMPerS = v) } }
        LabSliderRow("Probe s/L", p.evalFrac, 0.0..1.0, "", accent, "slider_f33_s") { v -> vm.updateEuler { it.copy(evalFrac = v) } }
      }
      FluidMode.NAVIER_STOKES -> {
        val p = s.navierStokesParams
        FluidChipRow(NavierStokesCasePreset.entries, p.preset, { it.label }, "ns_f34", accent) { pr -> vm.updateNavierStokes { it.copy(preset = pr) } }
        LabSliderRow("dp/dx", p.pressureGradPaPerM, -300.0..300.0, "Pa/m", accent, "slider_f34_dp") { v -> vm.updateNavierStokes { it.copy(pressureGradPaPerM = v) } }
        LabSliderRow("Top wall U", p.topWallSpeedMPerS, 0.0..3.0, "m/s", accent, "slider_f34_u") { v -> vm.updateNavierStokes { it.copy(topWallSpeedMPerS = v) } }
      }
      FluidMode.VISCOSITY -> {
        val p = s.viscosityParams
        FluidChipRow(listOf(FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.OLIVE_OIL, FluidSubstancePreset.GLYCERIN, FluidSubstancePreset.AIR), p.fluid, { it.label }, "visc_f35", accent) { fl -> vm.updateViscosity { it.copy(fluid = fl) } }
        LabSliderRow("Plate speed U", p.plateSpeedMPerS, 0.0..4.0, "m/s", accent, "slider_f35_u") { v -> vm.updateViscosity { it.copy(plateSpeedMPerS = v) } }
        LabSliderRow("Gap h", p.gapHeightM * 1000.0, 2.0..40.0, "mm", accent, "slider_f35_h") { v -> vm.updateViscosity { it.copy(gapHeightM = v / 1000.0) } }
      }
      FluidMode.DYNAMIC_VISCOSITY -> {
        val p = s.dynamicViscosityParams
        FluidChipRow(listOf(FluidSubstancePreset.AIR, FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.OLIVE_OIL, FluidSubstancePreset.GLYCERIN), p.fluid, { it.label }, "dmu_f36", accent) { fl -> vm.updateDynamicViscosity { it.copy(fluid = fl) } }
        LabSliderRow("Shear rate γ̇", p.shearRateSInv, 0.0..500.0, "s⁻¹", accent, "slider_f36_g") { v -> vm.updateDynamicViscosity { it.copy(shearRateSInv = v) } }
      }
      FluidMode.KINEMATIC_VISCOSITY -> {
        val p = s.kinematicViscosityParams
        FluidChipRow(listOf(FluidSubstancePreset.MERCURY, FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.AIR, FluidSubstancePreset.OLIVE_OIL, FluidSubstancePreset.GLYCERIN), p.fluid, { it.label }, "knu_f37", accent) { fl -> vm.updateKinematicViscosity { it.copy(fluid = fl) } }
      }
      FluidMode.NEWTONIAN_FLUIDS -> {
        val p = s.newtonianParams
        FluidChipRow(listOf(FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.ETHANOL, FluidSubstancePreset.OLIVE_OIL, FluidSubstancePreset.GLYCERIN), p.fluid, { it.label }, "nwt_f38", accent) { fl -> vm.updateNewtonian { it.copy(fluid = fl) } }
        LabSliderRow("Shear rate γ̇", p.shearRateSInv, 0.0..1000.0, "s⁻¹", accent, "slider_f38_g") { v -> vm.updateNewtonian { it.copy(shearRateSInv = v) } }
      }
      FluidMode.NON_NEWTONIAN_FLUIDS -> {
        val p = s.nonNewtonianParams
        FluidChipRow(NonNewtonianPreset.entries, p.preset, { it.label }, "nnwt_f39", accent) { pr -> vm.updateNonNewtonian { it.copy(preset = pr) } }
        LabSliderRow("Shear rate γ̇", p.shearRateSInv, 0.0..200.0, "s⁻¹", accent, "slider_f39_g") { v -> vm.updateNonNewtonian { it.copy(shearRateSInv = v) } }
      }
      FluidMode.POISEUILLES_LAW -> {
        val p = s.poiseuilleParams
        FluidChipRow(listOf(FluidSubstancePreset.OLIVE_OIL, FluidSubstancePreset.GLYCERIN, FluidSubstancePreset.FRESH_WATER), p.fluid, { it.label }, "poi_f40", accent) { fl -> vm.updatePoiseuille { it.copy(fluid = fl) } }
        LabSliderRow("Radius R", p.radiusMm, 2.0..30.0, "mm", accent, "slider_f40_r") { v -> vm.updatePoiseuille { it.copy(radiusMm = v) } }
        LabSliderRow("Drop ΔP", p.pressureDropKPa, 1.0..60.0, "kPa", accent, "slider_f40_dp") { v -> vm.updatePoiseuille { it.copy(pressureDropKPa = v) } }
      }
      FluidMode.HAGEN_POISEUILLE_FLOW -> {
        val p = s.hagenPoiseuilleParams
        FluidChipRow(listOf(FluidSubstancePreset.GLYCERIN, FluidSubstancePreset.OLIVE_OIL, FluidSubstancePreset.FRESH_WATER), p.fluid, { it.label }, "hp_f41", accent) { fl -> vm.updateHagenPoiseuille { it.copy(fluid = fl) } }
        LabSliderRow("Radius R", p.radiusMm, 5.0..60.0, "mm", accent, "slider_f41_r") { v -> vm.updateHagenPoiseuille { it.copy(radiusMm = v) } }
        LabSliderRow("Drop ΔP", p.pressureDropKPa, 1.0..80.0, "kPa", accent, "slider_f41_dp") { v -> vm.updateHagenPoiseuille { it.copy(pressureDropKPa = v) } }
      }
      FluidMode.STOKES_LAW -> {
        val p = s.stokesParams
        FluidChipRow(listOf(FluidSubstancePreset.GLYCERIN, FluidSubstancePreset.OLIVE_OIL, FluidSubstancePreset.FRESH_WATER), p.fluid, { it.label }, "stk_f42", accent) { fl -> vm.updateStokes { it.copy(fluid = fl) } }
        LabSliderRow("Radius R", p.sphereRadiusMm, 0.5..20.0, "mm", accent, "slider_f42_r") { v -> vm.updateStokes { it.copy(sphereRadiusMm = v) } }
        LabSliderRow("Speed v", p.speedMPerS, 0.0..1.0, "m/s", accent, "slider_f42_v") { v -> vm.updateStokes { it.copy(speedMPerS = v) } }
      }
      FluidMode.TERMINAL_VELOCITY -> {
        val p = s.terminalVelocityParams
        FluidChipRow(SphereMaterialPreset.entries, p.material, { it.label }, "tv_f43", accent) { m -> vm.updateTerminalVelocity { it.copy(material = m) } }
        FluidChipRow(listOf(FluidSubstancePreset.GLYCERIN, FluidSubstancePreset.OLIVE_OIL, FluidSubstancePreset.FRESH_WATER), p.fluid, { it.label }, "tvf_f43", accent) { fl -> vm.updateTerminalVelocity { it.copy(fluid = fl) } }
        LabSliderRow("Radius R", p.sphereRadiusMm, 0.5..12.0, "mm", accent, "slider_f43_r") { v -> vm.updateTerminalVelocity { it.copy(sphereRadiusMm = v) } }
      }
      FluidMode.REYNOLDS_NUMBER -> {
        val p = s.reynoldsParams
        FluidChipRow(ReynoldsGeometryPreset.entries, p.geometry, { it.label }, "re_f44", accent) { g -> vm.updateReynolds { it.copy(geometry = g) } }
        FluidChipRow(listOf(FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.AIR, FluidSubstancePreset.GLYCERIN), p.fluid, { it.label }, "ref_f44", accent) { fl -> vm.updateReynolds { it.copy(fluid = fl) } }
        LabSliderRow("Speed v", p.speedMPerS, 0.05..20.0, "m/s", accent, "slider_f44_v") { v -> vm.updateReynolds { it.copy(speedMPerS = v) } }
        LabSliderRow("Length L", p.charLengthM, 0.01..1.0, "m", accent, "slider_f44_l") { v -> vm.updateReynolds { it.copy(charLengthM = v) } }
      }
      FluidMode.DRAG_COEFFICIENT -> {
        val p = s.dragParams
        FluidChipRow(DragBodyPreset.entries, p.body, { it.label }, "drg_f45", accent) { b -> vm.updateDrag { it.copy(body = b) } }
        LabSliderRow("Speed v", p.speedMPerS, 0.2..80.0, "m/s", accent, "slider_f45_v") { v -> vm.updateDrag { it.copy(speedMPerS = v) } }
        LabSliderRow("Area A", p.refAreaM2, 0.01..1.0, "m²", accent, "slider_f45_a") { v -> vm.updateDrag { it.copy(refAreaM2 = v) } }
      }
      FluidMode.BOUNDARY_LAYERS -> {
        val p = s.boundaryLayerParams
        FluidChipRow(listOf(FluidSubstancePreset.AIR, FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.OLIVE_OIL), p.fluid, { it.label }, "bl_f46", accent) { fl -> vm.updateBoundaryLayer { it.copy(fluid = fl) } }
        LabSliderRow("Speed U∞", p.freeStreamU, 0.5..30.0, "m/s", accent, "slider_f46_u") { v -> vm.updateBoundaryLayer { it.copy(freeStreamU = v) } }
        LabSliderRow("Position x", p.evalXM, 0.1..2.0, "m", accent, "slider_f46_x") { v -> vm.updateBoundaryLayer { it.copy(evalXM = v) } }
      }
      FluidMode.FLOW_SEPARATION -> {
        val p = s.flowSeparationParams
        LabSliderRow("Adverse dp/dx", p.adverseGradient, 0.0..1.0, "", accent, "slider_f47_grad") { v -> vm.updateFlowSeparation { it.copy(adverseGradient = v) } }
      }
      FluidMode.SKIN_FRICTION -> {
        val p = s.skinFrictionParams
        FluidChipRow(listOf(FluidSubstancePreset.AIR, FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.OLIVE_OIL), p.fluid, { it.label }, "sf_f48", accent) { fl -> vm.updateSkinFriction { it.copy(fluid = fl) } }
        LabSliderRow("Speed U∞", p.freeStreamU, 0.5..40.0, "m/s", accent, "slider_f48_u") { v -> vm.updateSkinFriction { it.copy(freeStreamU = v) } }
        LabSliderRow("Position x", p.evalXM, 0.1..2.0, "m", accent, "slider_f48_x") { v -> vm.updateSkinFriction { it.copy(evalXM = v) } }
      }
      else -> FluidCi12ControlsPanel(mode, s, accent, vm)
    }
  }
}
