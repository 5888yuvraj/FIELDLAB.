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
import com.example.physics.electromagnetism.ElectrostaticsConductorsCapsFacade.DielectricMaterial
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.GaussSymmetry
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.PlaneConfig
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.PotentialDistKind
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.SphereProfile
import com.example.ui.designsystem.LabPresetChip

@Composable
internal fun ElectrostaticsCi18ControlsPanel(
  mode: ElectrostaticsMode,
  s: ElectrostaticsUiState,
  accent: Color,
  vm: ElectrostaticsViewModel,
) {
  when (mode) {
    ElectrostaticsMode.GAUSS_APPLICATIONS -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        GaussSymmetry.entries.forEach { sym ->
          LabPresetChip(sym.label, s.gaussSymmetry == sym, { vm.update { it.copy(gaussSymmetry = sym) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Source Q / λ / σ", s.chargeNc, -40.0..40.0, "nC*", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
      ElectroSliderRow("Distance r", s.distanceM, 0.2..2.5, "m", accent, "electro_slider_r") { v -> vm.update { it.copy(distanceM = v) } }
      ElectroSliderRow("Permittivity ε_r", s.relativePermittivity, 1.0..12.0, "", accent, "electro_slider_er") { v -> vm.update { it.copy(relativePermittivity = v) } }
    }

    ElectrostaticsMode.SPHERICAL_DISTRIBUTIONS -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        SphereProfile.entries.forEach { prof ->
          LabPresetChip(prof.label, s.sphereProfile == prof, { vm.update { it.copy(sphereProfile = prof) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Total Q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
      ElectroSliderRow("Radius R", s.distRadiusM, 0.2..2.0, "m", accent, "electro_slider_R") { v -> vm.update { it.copy(distRadiusM = v) } }
      ElectroSliderRow("Ratio r / R", s.rOverR, 0.05..3.0, "", accent, "electro_slider_r_over_R") { v -> vm.update { it.copy(rOverR = v) } }
    }

    ElectrostaticsMode.CYLINDRICAL_DISTRIBUTIONS -> {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Solid uniform", !s.cylIsHollow, { vm.update { it.copy(cylIsHollow = false) } }, accentColor = accent)
        LabPresetChip("Hollow shell", s.cylIsHollow, { vm.update { it.copy(cylIsHollow = true) } }, accentColor = accent)
      }
      ElectroSliderRow("Density λ", s.linearDensityNcPerM, -40.0..40.0, "nC/m", accent, "electro_slider_lambda") { v -> vm.update { it.copy(linearDensityNcPerM = v) } }
      ElectroSliderRow("Radius R", s.distRadiusM, 0.1..1.5, "m", accent, "electro_slider_R") { v -> vm.update { it.copy(distRadiusM = v) } }
      ElectroSliderRow("Ratio r / R", s.rOverR, 0.05..3.5, "", accent, "electro_slider_r_over_R") { v -> vm.update { it.copy(rOverR = v) } }
    }

    ElectrostaticsMode.INFINITE_PLANE_DISTRIBUTIONS -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        PlaneConfig.entries.forEach { cfg ->
          LabPresetChip(cfg.label, s.planeConfig == cfg, { vm.update { it.copy(planeConfig = cfg) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Density σ", s.surfaceSigmaNcPerM2, -50.0..50.0, "nC/m²", accent, "electro_slider_sigma") { v -> vm.update { it.copy(surfaceSigmaNcPerM2 = v) } }
      ElectroSliderRow("Probe z", s.zM, -2.0..2.0, "m", accent, "electro_slider_z") { v -> vm.update { it.copy(zM = v) } }
    }

    ElectrostaticsMode.ELECTRIC_POTENTIAL,
    ElectrostaticsMode.POINT_CHARGE_POTENTIAL -> {
      ElectroSliderRow("Source Q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
      ElectroSliderRow("Distance r", s.distanceM, 0.2..2.5, "m", accent, "electro_slider_r") { v -> vm.update { it.copy(distanceM = v) } }
      if (mode == ElectrostaticsMode.POINT_CHARGE_POTENTIAL) {
        ElectroSliderRow("Reference r_ref", s.refRadiusM, 0.5..5.0, "m", accent, "electro_slider_r_ref") { v -> vm.update { it.copy(refRadiusM = v) } }
      }
    }

    ElectrostaticsMode.POTENTIAL_DIFFERENCE,
    ElectrostaticsMode.ELECTRIC_POTENTIAL_ENERGY,
    ElectrostaticsMode.WORK_BY_ELECTRIC_FIELD -> {
      ElectroSliderRow("Source Q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
      ElectroSliderRow("Test charge q₀", s.testChargeNc, -20.0..20.0, "nC", accent, "electro_slider_q0") { v -> vm.update { it.copy(testChargeNc = v) } }
      ElectroSliderRow("Start radius r_A", s.rAM, 0.2..2.5, "m", accent, "electro_slider_ra") { v -> vm.update { it.copy(rAM = v) } }
      ElectroSliderRow("End radius r_B", s.rBM, 0.2..2.5, "m", accent, "electro_slider_rb") { v -> vm.update { it.copy(rBM = v) } }
    }

    ElectrostaticsMode.MULTIPLE_CHARGES_POTENTIAL -> {
      ElectroSliderRow("q₁ (−0.7, 0)", s.q1Nc, -30.0..30.0, "nC", accent, "electro_slider_q1") { v -> vm.update { it.copy(q1Nc = v) } }
      ElectroSliderRow("q₂ (+0.7, 0)", s.q2Nc, -30.0..30.0, "nC", accent, "electro_slider_q2") { v -> vm.update { it.copy(q2Nc = v) } }
      ElectroSliderRow("q₃ (0, 0.6)", s.q3Nc, -30.0..30.0, "nC", accent, "electro_slider_q3") { v -> vm.update { it.copy(q3Nc = v) } }
      ElectroSliderRow("Probe x", s.probeXM, -1.4..1.4, "m", accent, "electro_slider_px") { v -> vm.update { it.copy(probeXM = v) } }
    }

    ElectrostaticsMode.CONTINUOUS_POTENTIAL -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        PotentialDistKind.entries.forEach { k ->
          LabPresetChip(k.label, s.potentialDistKind == k, { vm.update { it.copy(potentialDistKind = k) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Total Q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
      ElectroSliderRow("Scale R / L/2", s.distRadiusM, 0.2..2.0, "m", accent, "electro_slider_R") { v -> vm.update { it.copy(distRadiusM = v) } }
      ElectroSliderRow("Axis z", s.zM, 0.15..2.8, "m", accent, "electro_slider_z") { v -> vm.update { it.copy(zM = v) } }
    }

    ElectrostaticsMode.DIPOLE_POTENTIAL -> {
      ElectroSliderRow("Charge ±q", s.dipoleChargeNc, 1.0..35.0, "nC", accent, "electro_slider_dip_q") { v -> vm.update { it.copy(dipoleChargeNc = v) } }
      ElectroSliderRow("Separation d", s.dipoleSepCm, 2.0..30.0, "cm", accent, "electro_slider_dip_d") { v -> vm.update { it.copy(dipoleSepCm = v) } }
      ElectroSliderRow("Ratio r / d", s.dipoleDistanceOverD, 1.2..8.0, "", accent, "electro_slider_r_over_d") { v -> vm.update { it.copy(dipoleDistanceOverD = v) } }
      ElectroSliderRow("Angle θ", s.dipolePotAngleDeg, 0.0..180.0, "°", accent, "electro_slider_pot_theta") { v -> vm.update { it.copy(dipolePotAngleDeg = v) } }
    }

    ElectrostaticsMode.EQUIPOTENTIAL_SURFACES -> {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("Dipole", s.equipotentialIsDipole, { vm.update { it.copy(equipotentialIsDipole = true) } }, accentColor = accent)
        LabPresetChip("Monopole", !s.equipotentialIsDipole, { vm.update { it.copy(equipotentialIsDipole = false) } }, accentColor = accent)
      }
      ElectroSliderRow("Charge |q|", s.chargeNc, 1.0..25.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
    }

    ElectrostaticsMode.FIELD_POTENTIAL_RELATION -> {
      ElectroSliderRow("Source Q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
      ElectroSliderRow("Probe x", s.probeXM, 0.25..2.4, "m", accent, "electro_slider_px") { v -> vm.update { it.copy(probeXM = v) } }
    }

    ElectrostaticsMode.SYSTEM_POTENTIAL_ENERGY -> {
      ElectroSliderRow("q₁", s.q1Nc, -30.0..30.0, "nC", accent, "electro_slider_q1") { v -> vm.update { it.copy(q1Nc = v) } }
      ElectroSliderRow("q₂", s.q2Nc, -30.0..30.0, "nC", accent, "electro_slider_q2") { v -> vm.update { it.copy(q2Nc = v) } }
      ElectroSliderRow("q₃", s.q3Nc, -30.0..30.0, "nC", accent, "electro_slider_q3") { v -> vm.update { it.copy(q3Nc = v) } }
      ElectroSliderRow("Triangle side s", s.sideM, 0.2..2.0, "m", accent, "electro_slider_side") { v -> vm.update { it.copy(sideM = v) } }
    }

    ElectrostaticsMode.CONDUCTORS_EQUILIBRIUM_PROPS,
    ElectrostaticsMode.CONDUCTOR_CHARGE_DIST -> {
      ElectroSliderRow("Total Q", s.chargeNc, -50.0..50.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
      ElectroSliderRow("Radius r₁", s.condR1Cm, 1.0..20.0, "cm", accent, "electro_slider_r1") { v -> vm.update { it.copy(condR1Cm = v) } }
      ElectroSliderRow("Radius r₂", s.condR2Cm, 1.0..20.0, "cm", accent, "electro_slider_r2") { v -> vm.update { it.copy(condR2Cm = v) } }
    }

    ElectrostaticsMode.ELECTROSTATIC_SHIELDING,
    ElectrostaticsMode.FARADAY_CAGE -> {
      ElectroSliderRow("Wall potential V", s.wallPotentialV, -200.0..200.0, "V", accent, "electro_slider_v_wall") { v -> vm.update { it.copy(wallPotentialV = v) } }
      if (mode == ElectrostaticsMode.FARADAY_CAGE) {
        ElectroSliderRow("Aperture fraction", s.condApertureFraction, 0.0..0.5, "", accent, "electro_slider_aperture") { v -> vm.update { it.copy(condApertureFraction = v) } }
      }
    }

    ElectrostaticsMode.ELECTROSTATIC_INDUCTION -> {
      ElectroSliderRow("Charge q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
      ElectroSliderRow("Height d", s.distanceM, 0.2..2.0, "m", accent, "electro_slider_d") { v -> vm.update { it.copy(distanceM = v) } }
    }

    ElectrostaticsMode.DIELECTRIC_MATERIALS,
    ElectrostaticsMode.DIELECTRIC_POLARIZATION,
    ElectrostaticsMode.ELECTRIC_SUSCEPTIBILITY,
    ElectrostaticsMode.PERMITTIVITY -> {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        DielectricMaterial.entries.forEach { mat ->
          LabPresetChip(mat.label, s.dielectricMaterial == mat, { vm.update { it.copy(dielectricMaterial = mat) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Applied E₀", s.appliedFieldVPerM, 100.0..5000.0, "N/C", accent, "electro_slider_e0") { v -> vm.update { it.copy(appliedFieldVPerM = v) } }
    }

    ElectrostaticsMode.CAPACITANCE,
    ElectrostaticsMode.PARALLEL_PLATE_CAP -> {
      ElectroSliderRow("Plate area A", s.capAreaCm2, 10.0..2000.0, "cm²", accent, "electro_slider_cap_a") { v -> vm.update { it.copy(capAreaCm2 = v) } }
      ElectroSliderRow("Separation d", s.capSepMm, 0.2..20.0, "mm", accent, "electro_slider_cap_d") { v -> vm.update { it.copy(capSepMm = v) } }
      ElectroSliderRow("Permittivity ε_r", s.relativePermittivity, 1.0..20.0, "", accent, "electro_slider_er") { v -> vm.update { it.copy(relativePermittivity = v) } }
      ElectroSliderRow("Voltage V", s.capVoltageV, 0.0..200.0, "V", accent, "electro_slider_cap_v") { v -> vm.update { it.copy(capVoltageV = v) } }
    }

    ElectrostaticsMode.CYLINDRICAL_CAP -> {
      ElectroSliderRow("Inner radius a", s.capInnerMm, 1.0..15.0, "mm", accent, "electro_slider_cap_a") { v -> vm.update { it.copy(capInnerMm = v) } }
      ElectroSliderRow("Outer radius b", s.capOuterMm, 4.0..60.0, "mm", accent, "electro_slider_cap_b") { v -> vm.update { it.copy(capOuterMm = v) } }
      ElectroSliderRow("Length L", s.capLengthM, 0.1..3.0, "m", accent, "electro_slider_cap_l") { v -> vm.update { it.copy(capLengthM = v) } }
      ElectroSliderRow("Permittivity ε_r", s.relativePermittivity, 1.0..15.0, "", accent, "electro_slider_er") { v -> vm.update { it.copy(relativePermittivity = v) } }
      ElectroSliderRow("Voltage V", s.capVoltageV, 0.0..200.0, "V", accent, "electro_slider_cap_v") { v -> vm.update { it.copy(capVoltageV = v) } }
    }

    ElectrostaticsMode.SPHERICAL_CAP -> {
      ElectroSliderRow("Inner radius a", s.capSphereInnerCm, 1.0..15.0, "cm", accent, "electro_slider_cap_a") { v -> vm.update { it.copy(capSphereInnerCm = v) } }
      ElectroSliderRow("Outer radius b", s.capSphereOuterCm, 3.0..40.0, "cm", accent, "electro_slider_cap_b") { v -> vm.update { it.copy(capSphereOuterCm = v) } }
      ElectroSliderRow("Permittivity ε_r", s.relativePermittivity, 1.0..15.0, "", accent, "electro_slider_er") { v -> vm.update { it.copy(relativePermittivity = v) } }
      ElectroSliderRow("Voltage V", s.capVoltageV, 0.0..200.0, "V", accent, "electro_slider_cap_v") { v -> vm.update { it.copy(capVoltageV = v) } }
    }

    ElectrostaticsMode.CAPACITORS_SERIES -> {
      ElectroSliderRow("C₁", s.c1Uf, 0.5..50.0, "μF", accent, "electro_slider_c1") { v -> vm.update { it.copy(c1Uf = v) } }
      ElectroSliderRow("C₂", s.c2Uf, 0.5..50.0, "μF", accent, "electro_slider_c2") { v -> vm.update { it.copy(c2Uf = v) } }
      ElectroSliderRow("C₃", s.c3Uf, 0.5..50.0, "μF", accent, "electro_slider_c3") { v -> vm.update { it.copy(c3Uf = v) } }
      ElectroSliderRow("Supply V", s.capVoltageV, 0.0..100.0, "V", accent, "electro_slider_cap_v") { v -> vm.update { it.copy(capVoltageV = v) } }
    }

    else -> ElectrostaticsCi19ControlsPanel(mode, s, accent, vm)
  }
}
