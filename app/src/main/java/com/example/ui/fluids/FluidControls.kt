package com.example.ui.fluids

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.physics.fluids.*
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens
import com.example.ui.mechanics.LabSliderRow

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> FluidChipRow(
  items: List<T>,
  selected: T,
  label: (T) -> String,
  tagPrefix: String,
  accent: Color,
  onSelect: (T) -> Unit,
) {
  FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
  ) {
    items.forEach { item ->
      LabPresetChip(
        label = label(item),
        selected = item == selected,
        onClick = { onSelect(item) },
        accentColor = accent,
        testTag = "${tagPrefix}_${label(item).lowercase().replace(Regex("[^a-z0-9]+"), "_")}",
      )
    }
  }
}

/**
 * Interactive parameter controls for Fluid Fundamentals `F1–F8`.
 * Reuses shared [LabSliderRow] and [LabPresetChip] with >=48.dp touch targets.
 */
@Composable
internal fun FluidControlsPanel(
  mode: FluidMode,
  s: FluidUiState,
  accent: Color,
  vm: FluidViewModel,
) {
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    when (mode) {
      FluidMode.STATES_OF_MATTER -> {
        val p = s.matterParams
        FluidChipRow(MatterSamplePreset.entries, p.preset, { it.label }, "mat_f1", accent) { pr -> vm.updateMatter { it.copy(preset = pr) } }
        if (p.preset.isFluid) {
          LabSliderRow("Shear rate γ̇", p.shearRateSInv, 0.0..200.0, "s⁻¹", accent, "slider_f1_gdot") { v -> vm.updateMatter { it.copy(shearRateSInv = v) } }
        } else {
          LabSliderRow("Applied stress τ", p.appliedStressPa, 0.0..5e6, "Pa", accent, "slider_f1_tau") { v -> vm.updateMatter { it.copy(appliedStressPa = v) } }
        }
      }
      FluidMode.DENSITY -> {
        val p = s.densityParams
        FluidChipRow(DensityMaterialPreset.entries, p.preset, { it.label }, "den_f2", accent) { pr ->
          vm.updateDensity { it.copy(preset = pr, massKg = pr.defaultMassKg, volumeM3 = pr.defaultVolumeM3) }
        }
        LabSliderRow("Mass m", p.massKg, 0.1..20.0, "kg", accent, "slider_f2_m") { v -> vm.updateDensity { it.copy(massKg = v) } }
        LabSliderRow("Volume V", p.volumeM3, 0.0005..0.02, "m³", accent, "slider_f2_v") { v -> vm.updateDensity { it.copy(volumeM3 = v) } }
        FluidChipRow(listOf(false, true), p.stratified, { if (it) "Stratified" else "Uniform" }, "strat_f2", accent) { fl -> vm.updateDensity { it.copy(stratified = fl) } }
      }
      FluidMode.RELATIVE_DENSITY -> {
        val p = s.relativeDensityParams
        FluidChipRow(DensityMaterialPreset.entries, p.samplePreset, { it.label }, "rd_f3", accent) { pr ->
          vm.updateRelativeDensity { it.copy(samplePreset = pr, sampleDensityKgM3 = pr.densityKgM3) }
        }
        FluidChipRow(listOf(FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.SEAWATER, FluidSubstancePreset.ETHANOL, FluidSubstancePreset.AIR), p.refPreset, { "Ref: ${it.label}" }, "rdref_f3", accent) { rf ->
          vm.updateRelativeDensity { it.copy(refPreset = rf) }
        }
        LabSliderRow("Sample ρ", p.sampleDensityKgM3, 1.0..14000.0, "kg/m³", accent, "slider_f3_rho") { v -> vm.updateRelativeDensity { it.copy(sampleDensityKgM3 = v) } }
      }
      FluidMode.PRESSURE -> {
        val p = s.pressureParams
        LabSliderRow("Normal force F", p.forceN, 100.0..5000.0, "N", accent, "slider_f4_f") { v -> vm.updatePressure { it.copy(forceN = v) } }
        LabSliderRow("Contact area A", p.areaM2, 0.01..0.20, "m²", accent, "slider_f4_a") { v -> vm.updatePressure { it.copy(areaM2 = v) } }
      }
      FluidMode.HYDROSTATIC_PRESSURE -> {
        val p = s.hydrostaticParams
        FluidChipRow(listOf(FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.SEAWATER, FluidSubstancePreset.GLYCERIN, FluidSubstancePreset.MERCURY), p.layer1, { it.label }, "hyd_f5", accent) { fl -> vm.updateHydrostatic { it.copy(layer1 = fl) } }
        FluidChipRow(GravityEnvironmentPreset.entries, p.gravity, { it.label }, "grav_f5", accent) { g -> vm.updateHydrostatic { it.copy(gravity = g) } }
        LabSliderRow("Depth probe h", p.queryDepthM, 0.0..8.0, "m", accent, "slider_f5_h") { v -> vm.updateHydrostatic { it.copy(queryDepthM = v) } }
        FluidChipRow(listOf(true, false), p.layer2Enabled, { if (it) "2 Layers (+Oil)" else "1 Layer" }, "lay_f5", accent) { fl -> vm.updateHydrostatic { it.copy(layer2Enabled = fl) } }
      }
      FluidMode.PRESSURE_DEPTH -> {
        val p = s.pressureDepthParams
        FluidChipRow(listOf(FluidSubstancePreset.FRESH_WATER, FluidSubstancePreset.ETHANOL, FluidSubstancePreset.OLIVE_OIL), p.fluidA, { "A: ${it.label}" }, "pda_f6", accent) { fl -> vm.updatePressureDepth { it.copy(fluidA = fl) } }
        FluidChipRow(listOf(FluidSubstancePreset.SEAWATER, FluidSubstancePreset.GLYCERIN, FluidSubstancePreset.MERCURY), p.fluidB, { "B: ${it.label}" }, "pdb_f6", accent) { fl -> vm.updatePressureDepth { it.copy(fluidB = fl) } }
        LabSliderRow("Query depth h", p.queryDepthM, 0.0..20.0, "m", accent, "slider_f6_h") { v -> vm.updatePressureDepth { it.copy(queryDepthM = v) } }
      }
      FluidMode.PASCALS_LAW -> {
        val p = s.pascalParams
        LabSliderRow("Input force F₁", p.inputForceN, 50.0..1000.0, "N", accent, "slider_f7_f1") { v -> vm.updatePascal { it.copy(inputForceN = v) } }
        LabSliderRow("Input area A₁", p.inputAreaM2, 0.005..0.05, "m²", accent, "slider_f7_a1") { v -> vm.updatePascal { it.copy(inputAreaM2 = v) } }
        LabSliderRow("Output area A₂", p.outputAreaM2, 0.05..0.40, "m²", accent, "slider_f7_a2") { v -> vm.updatePascal { it.copy(outputAreaM2 = v) } }
        LabSliderRow("Efficiency η", p.efficiency, 0.60..1.0, "", accent, "slider_f7_eta") { v -> vm.updatePascal { it.copy(efficiency = v) } }
      }
      FluidMode.HYDRAULIC_PRESS -> {
        val p = s.hydraulicPressParams
        LabSliderRow("Input force F₁", p.inputForceN, 50.0..1000.0, "N", accent, "slider_f8_f1") { v -> vm.updateHydraulicPress { it.copy(inputForceN = v) } }
        LabSliderRow("Output area A₂", p.outputAreaM2, 0.05..0.40, "m²", accent, "slider_f8_a2") { v -> vm.updateHydraulicPress { it.copy(outputAreaM2 = v) } }
        LabSliderRow("Pump strokes", p.strokeCount.toDouble(), 1.0..20.0, "", accent, "slider_f8_n") { v -> vm.updateHydraulicPress { it.copy(strokeCount = v.toInt().coerceIn(1, 20)) } }
        LabSliderRow("Efficiency η", p.efficiency, 0.60..1.0, "", accent, "slider_f8_eta") { v -> vm.updateHydraulicPress { it.copy(efficiency = v) } }
      }
      else -> FluidCi10ControlsPanel(mode, s, accent, vm)
    }
  }
}
