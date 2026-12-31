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

/** Interactive control panels for CI-12 (`F49–F68`). */
@Composable
internal fun FluidCi12ControlsPanel(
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
      FluidMode.TURBULENCE_VORTICES -> {
        val p = s.turbulenceVorticesParams
        LabSliderRow("Reynolds Re", p.reynoldsNumber, 200.0..60_000.0, "", accent, "slider_f49_re") { v -> vm.updateTurbulenceVortices { it.copy(reynoldsNumber = v) } }
        LabSliderRow("Circulation Γ", p.circulation, -6.0..6.0, "m²/s", accent, "slider_f49_gamma") { v -> vm.updateTurbulenceVortices { it.copy(circulation = v) } }
        LabSliderRow("Core r_c", p.coreRadiusM, 0.1..0.6, "m", accent, "slider_f49_rc") { v -> vm.updateTurbulenceVortices { it.copy(coreRadiusM = v) } }
      }
      FluidMode.SURFACE_TENSION -> {
        val p = s.surfaceTensionParams
        FluidChipRow(SurfaceLiquidPreset.entries, p.liquid, { it.label }, "liq_f50", accent) { l -> vm.updateSurfaceTension { it.copy(liquid = l) } }
        LabSliderRow("Temp T", p.temperatureC, 0.0..100.0, "°C", accent, "slider_f50_t") { v -> vm.updateSurfaceTension { it.copy(temperatureC = v) } }
        LabSliderRow("Film length L", p.filmLengthM, 0.01..0.3, "m", accent, "slider_f50_l") { v -> vm.updateSurfaceTension { it.copy(filmLengthM = v) } }
      }
      FluidMode.SURFACE_ENERGY -> {
        val p = s.surfaceEnergyParams
        FluidChipRow(SurfaceLiquidPreset.entries, p.liquid, { it.label }, "liq_f51", accent) { l -> vm.updateSurfaceEnergy { it.copy(liquid = l) } }
        LabSliderRow("r₁ (initial)", p.initialRadiusMm, 0.2..10.0, "mm", accent, "slider_f51_r1") { v -> vm.updateSurfaceEnergy { it.copy(initialRadiusMm = v) } }
        LabSliderRow("r₂ (final)", p.finalRadiusMm, 0.2..15.0, "mm", accent, "slider_f51_r2") { v -> vm.updateSurfaceEnergy { it.copy(finalRadiusMm = v) } }
      }
      FluidMode.COHESION_ADHESION -> {
        val p = s.cohesionAdhesionParams
        LabSliderRow("Cohesion", p.cohesion, 0.2..2.0, "", accent, "slider_f52_coh") { v -> vm.updateCohesionAdhesion { it.copy(cohesion = v) } }
        LabSliderRow("Adhesion", p.adhesion, 0.2..2.0, "", accent, "slider_f52_adh") { v -> vm.updateCohesionAdhesion { it.copy(adhesion = v) } }
      }
      FluidMode.CONTACT_ANGLE -> {
        val p = s.contactAngleParams
        LabSliderRow("γ_LV", p.gammaLv * 1e3, 15.0..500.0, "mN/m", accent, "slider_f53_glv") { v -> vm.updateContactAngle { it.copy(gammaLv = v / 1e3) } }
        LabSliderRow("γ_SV", p.gammaSv * 1e3, 0.0..200.0, "mN/m", accent, "slider_f53_gsv") { v -> vm.updateContactAngle { it.copy(gammaSv = v / 1e3) } }
        LabSliderRow("γ_SL", p.gammaSl * 1e3, 0.0..200.0, "mN/m", accent, "slider_f53_gsl") { v -> vm.updateContactAngle { it.copy(gammaSl = v / 1e3) } }
      }
      FluidMode.CAPILLARY_RISE -> {
        val p = s.capillaryRiseParams
        FluidChipRow(SurfaceLiquidPreset.entries, p.liquid, { it.label }, "liq_f54", accent) { l -> vm.updateCapillaryRise { it.copy(liquid = l, contactAngleDeg = l.defaultContactAngleDeg) } }
        LabSliderRow("Tube r", p.tubeRadiusMm, 0.1..10.0, "mm", accent, "slider_f54_r") { v -> vm.updateCapillaryRise { it.copy(tubeRadiusMm = v) } }
        LabSliderRow("Angle θ", p.contactAngleDeg, 0.0..180.0, "°", accent, "slider_f54_th") { v -> vm.updateCapillaryRise { it.copy(contactAngleDeg = v) } }
      }
      FluidMode.MENISCUS_FORMATION -> {
        val p = s.meniscusParams
        FluidChipRow(InterfaceSurfacePreset.entries, InterfaceSurfacePreset.HYDROPHILIC, { it.label }, "surf_f55", accent) { sp -> vm.updateMeniscus { it.copy(contactAngleDeg = sp.contactAngleDeg) } }
        LabSliderRow("Angle θ", p.contactAngleDeg, 0.0..180.0, "°", accent, "slider_f55_th") { v -> vm.updateMeniscus { it.copy(contactAngleDeg = v) } }
        LabSliderRow("Tube r", p.tubeRadiusMm, 0.5..10.0, "mm", accent, "slider_f55_r") { v -> vm.updateMeniscus { it.copy(tubeRadiusMm = v) } }
      }
      FluidMode.LIQUID_DROP_PRESSURE -> {
        val p = s.liquidDropParams
        FluidChipRow(SurfaceLiquidPreset.entries, p.liquid, { it.label }, "liq_f56", accent) { l -> vm.updateLiquidDrop { it.copy(liquid = l) } }
        LabSliderRow("Drop r", p.radiusMm, 0.1..20.0, "mm", accent, "slider_f56_r") { v -> vm.updateLiquidDrop { it.copy(radiusMm = v) } }
      }
      FluidMode.SOAP_BUBBLE_PRESSURE -> {
        val p = s.soapBubbleParams
        FluidChipRow(SurfaceLiquidPreset.entries, p.liquid, { it.label }, "liq_f57", accent) { l -> vm.updateSoapBubble { it.copy(liquid = l) } }
        LabSliderRow("Bubble r", p.radiusMm, 0.5..30.0, "mm", accent, "slider_f57_r") { v -> vm.updateSoapBubble { it.copy(radiusMm = v) } }
      }
      FluidMode.SOAP_FILMS -> {
        val p = s.soapFilmParams
        FluidChipRow(listOf(SurfaceLiquidPreset.SOAP_SOLUTION, SurfaceLiquidPreset.WATER, SurfaceLiquidPreset.ETHANOL), p.liquid, { it.label }, "liq_f58", accent) { l -> vm.updateSoapFilm { it.copy(liquid = l) } }
        LabSliderRow("Width L", p.widthM, 0.02..0.2, "m", accent, "slider_f58_l") { v -> vm.updateSoapFilm { it.copy(widthM = v) } }
        LabSliderRow("Stretch Δx", p.extensionM, 0.0..0.15, "m", accent, "slider_f58_dx") { v -> vm.updateSoapFilm { it.copy(extensionM = v) } }
      }
      FluidMode.CAPILLARY_TUBES -> {
        val p = s.capillaryTubesParams
        FluidChipRow(SurfaceLiquidPreset.entries, p.liquid, { it.label }, "liq_f59", accent) { l -> vm.updateCapillaryTubes { it.copy(liquid = l, contactAngleDeg = l.defaultContactAngleDeg) } }
        LabSliderRow("Tube A r", p.radiusAMm, 0.2..6.0, "mm", accent, "slider_f59_ra") { v -> vm.updateCapillaryTubes { it.copy(radiusAMm = v) } }
        LabSliderRow("Tube B r", p.radiusBMm, 0.2..8.0, "mm", accent, "slider_f59_rb") { v -> vm.updateCapillaryTubes { it.copy(radiusBMm = v) } }
      }
      FluidMode.VORTICITY -> {
        val p = s.vorticityParams
        FluidChipRow(FlowFieldPreset.entries, p.preset, { it.label }, "vort_f60", accent) { fp -> vm.updateVorticity { it.copy(preset = fp) } }
        LabSliderRow("Strength", p.strength, -4.0..4.0, "", accent, "slider_f60_s") { v -> vm.updateVorticity { it.copy(strength = v) } }
      }
      FluidMode.CIRCULATION -> {
        val p = s.circulationParams
        FluidChipRow(FlowFieldPreset.entries, p.preset, { it.label }, "circ_f61", accent) { fp -> vm.updateCirculation { it.copy(preset = fp) } }
        LabSliderRow("Strength", p.strength, -6.0..6.0, "", accent, "slider_f61_s") { v -> vm.updateCirculation { it.copy(strength = v) } }
        LabSliderRow("Radius R", p.contourRadiusM, 0.25..1.2, "m", accent, "slider_f61_r") { v -> vm.updateCirculation { it.copy(contourRadiusM = v) } }
      }
      FluidMode.IRROTATIONAL_ROTATIONAL -> {
        val p = s.rotationalCompParams
        LabSliderRow("Strength", p.strength, 0.5..5.0, "", accent, "slider_f62_s") { v -> vm.updateRotationalComp { it.copy(strength = v) } }
        LabSliderRow("Radius R", p.probeRadiusM, 0.25..1.3, "m", accent, "slider_f62_r") { v -> vm.updateRotationalComp { it.copy(probeRadiusM = v) } }
      }
      FluidMode.POTENTIAL_FLOW -> {
        val p = s.potentialFlowParams
        FluidChipRow(PotentialPreset.entries, p.preset, { it.label }, "pot_f63", accent) { pr -> vm.updatePotentialFlow { it.copy(preset = pr) } }
        LabSliderRow("Stream U", p.freeStreamU, 0.5..6.0, "m/s", accent, "slider_f63_u") { v -> vm.updatePotentialFlow { it.copy(freeStreamU = v) } }
        LabSliderRow("Strength / Γ", p.strength, -10.0..10.0, "", accent, "slider_f63_k") { v -> vm.updatePotentialFlow { it.copy(strength = v) } }
      }
      FluidMode.LIFT_AND_DRAG -> {
        val p = s.liftDragParams
        LabSliderRow("Speed v", p.speedMPerS, 1.0..120.0, "m/s", accent, "slider_f64_v") { v -> vm.updateLiftDrag { it.copy(speedMPerS = v) } }
        LabSliderRow("C_L", p.cl, -1.0..2.0, "", accent, "slider_f64_cl") { v -> vm.updateLiftDrag { it.copy(cl = v) } }
        LabSliderRow("C_D", p.cd, 0.01..1.5, "", accent, "slider_f64_cd") { v -> vm.updateLiftDrag { it.copy(cd = v) } }
      }
      FluidMode.MAGNUS_EFFECT -> {
        val p = s.magnusParams
        LabSliderRow("Speed U", p.freeStreamU, 1.0..50.0, "m/s", accent, "slider_f65_u") { v -> vm.updateMagnus { it.copy(freeStreamU = v) } }
        LabSliderRow("Spin rpm", p.spinRpm, -3_000.0..3_000.0, "rpm", accent, "slider_f65_rpm") { v -> vm.updateMagnus { it.copy(spinRpm = v) } }
      }
      FluidMode.AEROFOIL_WING_DYNAMICS -> {
        val p = s.aerofoilParams
        LabSliderRow("Angle α", p.alphaDeg, -6.0..20.0, "°", accent, "slider_f66_alpha") { v -> vm.updateAerofoil { it.copy(alphaDeg = v) } }
        LabSliderRow("Aspect AR", p.aspectRatio, 3.0..18.0, "", accent, "slider_f66_ar") { v -> vm.updateAerofoil { it.copy(aspectRatio = v) } }
        LabSliderRow("Speed v", p.speedMPerS, 10.0..120.0, "m/s", accent, "slider_f66_v") { v -> vm.updateAerofoil { it.copy(speedMPerS = v) } }
      }
      FluidMode.SHOCK_WAVES -> {
        val p = s.shockWaveParams
        LabSliderRow("Upstream M₁", p.m1, 1.0..5.0, "", accent, "slider_f67_m1") { v -> vm.updateShockWave { it.copy(m1 = v) } }
      }
      FluidMode.SUPERSONIC_FLOW -> {
        val p = s.supersonicParams
        LabSliderRow("Mach M", p.mach, 0.2..4.5, "", accent, "slider_f68_m") { v -> vm.updateSupersonic { it.copy(mach = v) } }
        LabSliderRow("Total T₀", p.stagnationTempK, 200.0..800.0, "K", accent, "slider_f68_t0") { v -> vm.updateSupersonic { it.copy(stagnationTempK = v) } }
      }
      else -> FluidCi13ControlsPanel(mode, s, accent, vm)
    }
  }
}
