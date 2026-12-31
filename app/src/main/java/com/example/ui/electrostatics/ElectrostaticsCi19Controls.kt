package com.example.ui.electrostatics

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.BreakdownMaterial
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.DielectricMode
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.EnergyMinScenario
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.FemBenchmark
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.ImageGeometry
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.QuadrupoleLayout
import com.example.ui.designsystem.LabPresetChip

@Composable
internal fun ElectrostaticsCi19ControlsPanel(
  mode: ElectrostaticsMode,
  s: ElectrostaticsUiState,
  accent: Color,
  vm: ElectrostaticsViewModel,
) {
  when (mode) {
    ElectrostaticsMode.CAPACITORS_PARALLEL -> {
      ElectroSliderRow("C₁", s.c1Uf, 0.5..50.0, "μF", accent, "electro_slider_c1") { v -> vm.update { it.copy(c1Uf = v) } }
      ElectroSliderRow("C₂", s.c2Uf, 0.5..50.0, "μF", accent, "electro_slider_c2") { v -> vm.update { it.copy(c2Uf = v) } }
      ElectroSliderRow("C₃", s.c3Uf, 0.5..50.0, "μF", accent, "electro_slider_c3") { v -> vm.update { it.copy(c3Uf = v) } }
      ElectroSliderRow("Supply V", s.capVoltageV, 1.0..100.0, "V", accent, "electro_slider_cap_v") { v -> vm.update { it.copy(capVoltageV = v) } }
    }

    ElectrostaticsMode.CAPACITORS_DIELECTRICS -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        DielectricMode.entries.forEach { dm ->
          LabPresetChip(dm.label, s.dielectricMode == dm, { vm.update { it.copy(dielectricMode = dm) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Insertion f", s.dielectricInsertion, 0.0..1.0, "", accent, "electro_slider_ins") { v -> vm.update { it.copy(dielectricInsertion = v) } }
      ElectroSliderRow("Permittivity ε_r", s.relativePermittivity, 1.0..12.0, "", accent, "electro_slider_er") { v -> vm.update { it.copy(relativePermittivity = v) } }
      ElectroSliderRow("Initial V₀", s.capVoltageV, 5.0..200.0, "V", accent, "electro_slider_cap_v") { v -> vm.update { it.copy(capVoltageV = v) } }
    }

    ElectrostaticsMode.CAPACITOR_ENERGY -> {
      ElectroSliderRow("Capacitance C", s.c1Uf, 0.5..100.0, "μF", accent, "electro_slider_c1") { v -> vm.update { it.copy(c1Uf = v) } }
      ElectroSliderRow("Voltage V", s.capVoltageV, 1.0..200.0, "V", accent, "electro_slider_cap_v") { v -> vm.update { it.copy(capVoltageV = v) } }
    }

    ElectrostaticsMode.FIELD_ENERGY_DENSITY,
    ElectrostaticsMode.CONDUCTOR_FORCES,
    ElectrostaticsMode.ELECTROSTATIC_PRESSURE -> {
      ElectroSliderRow("Plate area A", s.capAreaCm2, 20.0..1500.0, "cm²", accent, "electro_slider_cap_a") { v -> vm.update { it.copy(capAreaCm2 = v) } }
      ElectroSliderRow("Gap d", s.capSepMm, 0.4..12.0, "mm", accent, "electro_slider_cap_d") { v -> vm.update { it.copy(capSepMm = v) } }
      ElectroSliderRow("Voltage V", s.capVoltageV, 1.0..300.0, "V", accent, "electro_slider_cap_v") { v -> vm.update { it.copy(capVoltageV = v) } }
      ElectroSliderRow("Permittivity ε_r", s.relativePermittivity, 1.0..12.0, "", accent, "electro_slider_er") { v -> vm.update { it.copy(relativePermittivity = v) } }
    }

    ElectrostaticsMode.ELECTROSTATIC_BREAKDOWN -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        BreakdownMaterial.entries.forEach { mat ->
          LabPresetChip(mat.label, s.breakdownMaterial == mat, { vm.update { it.copy(breakdownMaterial = mat) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Gap d", s.capSepMm, 0.2..8.0, "mm", accent, "electro_slider_gap_mm") { v -> vm.update { it.copy(capSepMm = v) } }
      ElectroSliderRow("Voltage", s.breakdownKv, 0.5..80.0, "kV", accent, "electro_slider_bk_kv") { v -> vm.update { it.copy(breakdownKv = v) } }
    }

    ElectrostaticsMode.METHOD_OF_IMAGES -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        ImageGeometry.entries.forEach { g ->
          LabPresetChip(g.label, s.imageGeometry == g, { vm.update { it.copy(imageGeometry = g) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Charge q", s.chargeNc, -30.0..30.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
      ElectroSliderRow("Distance d", s.distanceM, 0.3..1.8, "m", accent, "electro_slider_r") { v -> vm.update { it.copy(distanceM = v) } }
      if (s.imageGeometry == ImageGeometry.GROUNDED_SPHERE) {
        ElectroSliderRow("Sphere R", s.sphereRadiusCm, 15.0..60.0, "cm", accent, "electro_slider_R") { v -> vm.update { it.copy(sphereRadiusCm = v) } }
      }
    }

    ElectrostaticsMode.BOUNDARY_CONDITIONS -> {
      ElectroSliderRow("|E₁|", s.appliedFieldVPerM, 200.0..4000.0, "V/m", accent, "electro_slider_e1") { v -> vm.update { it.copy(appliedFieldVPerM = v) } }
      ElectroSliderRow("Angle θ₁", s.boundaryAngleDeg, 5.0..80.0, "°", accent, "electro_slider_th1") { v -> vm.update { it.copy(boundaryAngleDeg = v) } }
      ElectroSliderRow("Medium 1 ε_r1", s.epsR1, 1.0..10.0, "", accent, "electro_slider_er1") { v -> vm.update { it.copy(epsR1 = v) } }
      ElectroSliderRow("Medium 2 ε_r2", s.epsR2, 1.0..10.0, "", accent, "electro_slider_er2") { v -> vm.update { it.copy(epsR2 = v) } }
      ElectroSliderRow("Free σ_f", s.sigmaFreeNcPerM2, -15.0..15.0, "nC/m²", accent, "electro_slider_sf") { v -> vm.update { it.copy(sigmaFreeNcPerM2 = v) } }
    }

    ElectrostaticsMode.POISSONS_EQUATION -> {
      ElectroSliderRow("Grid N", s.bvpGridN.toDouble(), 7.0..21.0, "", accent, "electro_slider_bvp_n") { v -> vm.update { it.copy(bvpGridN = v.toInt()) } }
      ElectroSliderRow("Top V", s.wallPotentialV, 0.0..200.0, "V", accent, "electro_slider_top_v") { v -> vm.update { it.copy(wallPotentialV = v) } }
      ElectroSliderRow("Charge ρ", s.bvpChargeNcPerM3, -40.0..40.0, "nC/m³", accent, "electro_slider_rho") { v -> vm.update { it.copy(bvpChargeNcPerM3 = v) } }
    }

    ElectrostaticsMode.LAPLACES_EQUATION -> {
      ElectroSliderRow("Grid N", s.bvpGridN.toDouble(), 7.0..21.0, "", accent, "electro_slider_bvp_n") { v -> vm.update { it.copy(bvpGridN = v.toInt()) } }
      ElectroSliderRow("Top V", s.wallPotentialV, 0.0..200.0, "V", accent, "electro_slider_top_v") { v -> vm.update { it.copy(wallPotentialV = v) } }
    }

    ElectrostaticsMode.UNIQUENESS_THEOREM -> {
      ElectroSliderRow("Base top V", s.wallPotentialV, 20.0..160.0, "V", accent, "electro_slider_top_v") { v -> vm.update { it.copy(wallPotentialV = v) } }
      ElectroSliderRow("BC shift ΔV", s.perturbedDeltaV, 5.0..80.0, "V", accent, "electro_slider_bc_dv") { v -> vm.update { it.copy(perturbedDeltaV = v) } }
    }

    ElectrostaticsMode.MULTIPOLE_EXPANSION -> {
      ElectroSliderRow("Scale q", s.chargeNc, 1.0..20.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
      ElectroSliderRow("Half-span a", s.dipoleSepCm, 2.0..20.0, "cm", accent, "electro_slider_a") { v -> vm.update { it.copy(dipoleSepCm = v) } }
      ElectroSliderRow("Ratio r / a", s.multipoleROverA, 2.0..12.0, "", accent, "electro_slider_r_over_a") { v -> vm.update { it.copy(multipoleROverA = v) } }
      ElectroSliderRow("Angle θ", s.dipolePotAngleDeg, 0.0..180.0, "°", accent, "electro_slider_theta") { v -> vm.update { it.copy(dipolePotAngleDeg = v) } }
    }

    ElectrostaticsMode.ELECTRIC_QUADRUPOLES -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        QuadrupoleLayout.entries.forEach { layout ->
          LabPresetChip(layout.label, s.quadrupoleLayout == layout, { vm.update { it.copy(quadrupoleLayout = layout) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Charge q", s.chargeNc, 1.0..20.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
      ElectroSliderRow("Span a", s.dipoleSepCm, 2.0..15.0, "cm", accent, "electro_slider_a") { v -> vm.update { it.copy(dipoleSepCm = v) } }
      ElectroSliderRow("Distance r", s.distanceM, 0.5..2.5, "m", accent, "electro_slider_r") { v -> vm.update { it.copy(distanceM = v) } }
      ElectroSliderRow("Angle θ", s.dipolePotAngleDeg, 0.0..180.0, "°", accent, "electro_slider_theta") { v -> vm.update { it.copy(dipolePotAngleDeg = v) } }
    }

    ElectrostaticsMode.ENERGY_MINIMIZATION -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        EnergyMinScenario.entries.forEach { sc ->
          LabPresetChip(sc.label, s.energyMinScenario == sc, { vm.update { it.copy(energyMinScenario = sc) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Ratio q₂/q₁ or C₂/C₁", s.energyMinRatio, 0.25..4.0, "", accent, "electro_slider_ratio") { v -> vm.update { it.copy(energyMinRatio = v) } }
      ElectroSliderRow("Total Q", s.chargeNc, 2.0..30.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
    }

    ElectrostaticsMode.NUMERICAL_SOLUTIONS,
    ElectrostaticsMode.FD_ELECTROSTATICS -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf(7, 11, 15, 21).forEach { n ->
          LabPresetChip("${n}×${n}", s.bvpGridN == n, { vm.update { it.copy(bvpGridN = n) } }, accentColor = accent)
        }
      }
    }

    ElectrostaticsMode.FEM_ELECTROSTATICS -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        FemBenchmark.entries.forEach { bm ->
          LabPresetChip(bm.label, s.femBenchmark == bm, { vm.update { it.copy(femBenchmark = bm) } }, accentColor = accent)
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf(4, 6, 8, 10).forEach { n ->
          LabPresetChip("${n}×${n} (${2 * (n - 1) * (n - 1)}△)", s.femNodes == n, { vm.update { it.copy(femNodes = n) } }, accentColor = accent)
        }
      }
    }

    else -> Unit
  }
}
