package com.example.ui.mechanics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens

/** Controls panel for `M76–M92` with isolated per-concept parameters and `48.dp` min touch targets. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtendedMechanicsControlsPanel(
  mode: MechanicsMode,
  uiState: MechanicsUiState,
  accentColor: Color,
  viewModel: MechanicsWorkspaceViewModel,
) {
  val sp = LabTokens.spacing
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(sp.xs)) {
    when (mode) {
      MechanicsMode.COUPLED_MECHANICAL_SYSTEMS -> {
        val p = uiState.coupledMassParams
        LabSliderRow("Mass m₁", p.m1Kg, 0.4..4.0, "kg", accentColor, "slider_m76_m1") { v -> viewModel.updateCoupledMass { it.copy(m1Kg = v) } }
        LabSliderRow("Mass m₂", p.m2Kg, 0.4..4.0, "kg", accentColor, "slider_m76_m2") { v -> viewModel.updateCoupledMass { it.copy(m2Kg = v) } }
        LabSliderRow("Coupling k_c", p.kCouplingNPerM, 0.0..20.0, "N/m", accentColor, "slider_m76_kc") { v -> viewModel.updateCoupledMass { it.copy(kCouplingNPerM = v) } }
        LabSliderRow("Initial x₁", p.x1InitM, -1.0..1.0, "m", accentColor, "slider_m76_x1") { v -> viewModel.updateCoupledMass { it.copy(x1InitM = v) } }
      }
      MechanicsMode.COUPLED_PENDULUMS -> {
        val p = uiState.coupledPendulumParams
        LabSliderRow("Length L₁", p.l1M, 0.5..2.5, "m", accentColor, "slider_m77_l1") { v -> viewModel.updateCoupledPendulum { it.copy(l1M = v) } }
        LabSliderRow("Length L₂", p.l2M, 0.5..2.5, "m", accentColor, "slider_m77_l2") { v -> viewModel.updateCoupledPendulum { it.copy(l2M = v) } }
        LabSliderRow("Spring k", p.couplingK, 0.0..12.0, "N/m", accentColor, "slider_m77_k") { v -> viewModel.updateCoupledPendulum { it.copy(couplingK = v) } }
        LabSliderRow("θ₁ initial", p.theta1Deg, -25.0..25.0, "deg", accentColor, "slider_m77_t1") { v -> viewModel.updateCoupledPendulum { it.copy(theta1Deg = v) } }
      }
      MechanicsMode.SIMPLE_PENDULUM -> {
        val p = uiState.simplePendulumParams
        LabSliderRow("Length L", p.lengthM, 0.3..4.0, "m", accentColor, "slider_m78_l") { v -> viewModel.updateSimplePendulum { it.copy(lengthM = v) } }
        LabSliderRow("Gravity g", p.gravityMps2, 1.6..25.0, "m/s²", accentColor, "slider_m78_g") { v -> viewModel.updateSimplePendulum { it.copy(gravityMps2 = v) } }
        LabSliderRow("Release θ₀", p.initialAngleDeg, 5.0..160.0, "deg", accentColor, "slider_m78_th0") { v -> viewModel.updateSimplePendulum { it.copy(initialAngleDeg = v) } }
      }
      MechanicsMode.PHYSICAL_PENDULUM, MechanicsMode.COMPOUND_PENDULUM -> {
        val p = if (mode == MechanicsMode.COMPOUND_PENDULUM) uiState.compoundPendulumParams else uiState.physicalPendulumParams
        val update: ((PhysicalPendulumParams) -> PhysicalPendulumParams) -> Unit =
          if (mode == MechanicsMode.COMPOUND_PENDULUM) viewModel::updateCompoundPendulum else viewModel::updatePhysicalPendulum
        FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xxs), verticalArrangement = Arrangement.spacedBy(sp.xxs)) {
          PhysicalPendulumPreset.entries.forEach { preset ->
            LabPresetChip(
              label = preset.label,
              selected = p.preset == preset,
              onClick = { update { it.copy(preset = preset) } },
              accentColor = accentColor,
              testTag = "chip_${mode.curriculumId.lowercase()}_${preset.name.lowercase()}",
            )
          }
        }
        LabSliderRow("Body size L", p.dimensionM, 0.5..3.0, "m", accentColor, "slider_${mode.curriculumId.lowercase()}_l") { v -> update { it.copy(dimensionM = v) } }
        LabSliderRow("Pivot d/L", p.comOffsetFrac, 0.1..0.5, "", accentColor, "slider_${mode.curriculumId.lowercase()}_d") { v -> update { it.copy(comOffsetFrac = v) } }
        LabSliderRow("Release θ₀", p.initialAngleDeg, 5.0..140.0, "deg", accentColor, "slider_${mode.curriculumId.lowercase()}_th") { v -> update { it.copy(initialAngleDeg = v) } }
      }
      MechanicsMode.ELASTICITY_DEFORMATION -> {
        val p = uiState.elasticDeformationParams
        LabSliderRow("Young E", p.youngGPa, 10.0..400.0, "GPa", accentColor, "slider_m81_e") { v -> viewModel.updateElasticity { it.copy(youngGPa = v) } }
        LabSliderRow("Poisson ν", p.poissonRatio, -0.5..0.48, "", accentColor, "slider_m81_nu") { v -> viewModel.updateElasticity { it.copy(poissonRatio = v) } }
        LabSliderRow("Load P", p.loadKN, 1.0..50.0, "kN", accentColor, "slider_m81_p") { v -> viewModel.updateElasticity { it.copy(loadKN = v) } }
        LabSliderRow("Thermal ΔT", p.deltaTK, -40.0..120.0, "K", accentColor, "slider_m81_dt") { v -> viewModel.updateElasticity { it.copy(deltaTK = v) } }
      }
      MechanicsMode.STRESS_STRAIN -> {
        val p = uiState.stressStrainParams
        LabSliderRow("σ_xx", p.sxxMPa, -200.0..300.0, "MPa", accentColor, "slider_m82_sxx") { v -> viewModel.updateStressStrain { it.copy(sxxMPa = v) } }
        LabSliderRow("σ_yy", p.syyMPa, -200.0..300.0, "MPa", accentColor, "slider_m82_syy") { v -> viewModel.updateStressStrain { it.copy(syyMPa = v) } }
        LabSliderRow("τ_xy", p.sxyMPa, -150.0..150.0, "MPa", accentColor, "slider_m82_sxy") { v -> viewModel.updateStressStrain { it.copy(sxyMPa = v) } }
      }
      MechanicsMode.YOUNGS_MODULUS -> {
        val p = uiState.youngsModulusParams
        LabSliderRow("Young E", p.youngGPa, 10.0..400.0, "GPa", accentColor, "slider_m83_e") { v -> viewModel.updateYoungsModulus { it.copy(youngGPa = v) } }
        LabSliderRow("Area A", p.areaCm2, 0.5..10.0, "cm²", accentColor, "slider_m83_a") { v -> viewModel.updateYoungsModulus { it.copy(areaCm2 = v) } }
        LabSliderRow("Force F", p.forceKN, -80.0..120.0, "kN", accentColor, "slider_m83_f") { v -> viewModel.updateYoungsModulus { it.copy(forceKN = v) } }
      }
      MechanicsMode.BULK_MODULUS -> {
        val p = uiState.bulkModulusParams
        LabSliderRow("Young E", p.youngGPa, 10.0..400.0, "GPa", accentColor, "slider_m84_e") { v -> viewModel.updateBulkModulus { it.copy(youngGPa = v) } }
        LabSliderRow("Poisson ν", p.poissonRatio, -0.5..0.48, "", accentColor, "slider_m84_nu") { v -> viewModel.updateBulkModulus { it.copy(poissonRatio = v) } }
        LabSliderRow("Pressure ΔP", p.deltaPMPa, 1.0..200.0, "MPa", accentColor, "slider_m84_dp") { v -> viewModel.updateBulkModulus { it.copy(deltaPMPa = v) } }
      }
      MechanicsMode.SHEAR_MODULUS -> {
        val p = uiState.shearModulusParams
        LabSliderRow("Young E", p.youngGPa, 20.0..400.0, "GPa", accentColor, "slider_m85_e") { v -> viewModel.updateShearModulus { it.copy(youngGPa = v) } }
        LabSliderRow("Outer r", p.outerRadiusCm, 1.5..8.0, "cm", accentColor, "slider_m85_ro") { v -> viewModel.updateShearModulus { it.copy(outerRadiusCm = v) } }
        LabSliderRow("Inner r", p.innerRadiusCm, 0.0..4.0, "cm", accentColor, "slider_m85_ri") { v -> viewModel.updateShearModulus { it.copy(innerRadiusCm = v) } }
        LabSliderRow("Torque T", p.torqueNm, -800.0..800.0, "N·m", accentColor, "slider_m85_t") { v -> viewModel.updateShearModulus { it.copy(torqueNm = v) } }
      }
      MechanicsMode.HOOKES_LAW -> {
        val p = uiState.hookesLawParams
        LabSliderRow("Young E", p.youngGPa, 20.0..400.0, "GPa", accentColor, "slider_m86_e") { v -> viewModel.updateHookesLaw { it.copy(youngGPa = v) } }
        LabSliderRow("ε_xx", p.exxMilli, -3.0..3.0, "×10⁻³", accentColor, "slider_m86_exx") { v -> viewModel.updateHookesLaw { it.copy(exxMilli = v) } }
        LabSliderRow("γ_xy", p.gammaXYMilli, -3.0..3.0, "×10⁻³", accentColor, "slider_m86_gxy") { v -> viewModel.updateHookesLaw { it.copy(gammaXYMilli = v) } }
      }
      MechanicsMode.LAGRANGIAN_MECHANICS -> {
        val p = uiState.lagrangianParams
        FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xxs), verticalArrangement = Arrangement.spacedBy(sp.xxs)) {
          LagrangianPreset.entries.forEach { preset ->
            LabPresetChip(
              label = preset.label,
              selected = p.preset == preset,
              onClick = { viewModel.updateLagrangian { it.copy(preset = preset) } },
              accentColor = accentColor,
              testTag = "chip_m87_${preset.name.lowercase()}",
            )
          }
        }
        LabSliderRow("Mass m", p.massKg, 0.4..5.0, "kg", accentColor, "slider_m87_m") { v -> viewModel.updateLagrangian { it.copy(massKg = v) } }
        LabSliderRow("L or k", p.lengthOrK, 0.5..8.0, "SI", accentColor, "slider_m87_lk") { v -> viewModel.updateLagrangian { it.copy(lengthOrK = v) } }
        LabSliderRow("Initial q₀", p.initialQ, -1.5..1.5, "SI", accentColor, "slider_m87_q0") { v -> viewModel.updateLagrangian { it.copy(initialQ = v) } }
      }
      MechanicsMode.HAMILTONIAN_MECHANICS -> {
        val p = uiState.hamiltonianParams
        FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xxs)) {
          LabPresetChip(
            label = "Harmonic",
            selected = !p.nonlinearPendulum,
            onClick = { viewModel.updateHamiltonian { it.copy(nonlinearPendulum = false, stiffnessOrL = 4.0) } },
            accentColor = accentColor,
            testTag = "chip_m88_sho",
          )
          LabPresetChip(
            label = "Pendulum",
            selected = p.nonlinearPendulum,
            onClick = { viewModel.updateHamiltonian { it.copy(nonlinearPendulum = true, stiffnessOrL = 1.0) } },
            accentColor = accentColor,
            testTag = "chip_m88_pend",
          )
        }
        LabSliderRow("Initial q₀", p.q0, -1.8..1.8, "SI", accentColor, "slider_m88_q0") { v -> viewModel.updateHamiltonian { it.copy(q0 = v) } }
        LabSliderRow("Initial p₀", p.p0, -2.5..2.5, "SI", accentColor, "slider_m88_p0") { v -> viewModel.updateHamiltonian { it.copy(p0 = v) } }
      }
      MechanicsMode.GENERALIZED_COORDINATES -> {
        val p = uiState.generalizedCoordsParams
        LabSliderRow("Radius r", p.radiusM, 0.4..4.0, "m", accentColor, "slider_m89_r") { v -> viewModel.updateGeneralizedCoords { it.copy(radiusM = v) } }
        LabSliderRow("Angle φ", p.phiDeg, 0.0..360.0, "deg", accentColor, "slider_m89_phi") { v -> viewModel.updateGeneralizedCoords { it.copy(phiDeg = v) } }
        LabSliderRow("Atwood m₁", p.atwoodM1Kg, 0.5..8.0, "kg", accentColor, "slider_m89_m1") { v -> viewModel.updateGeneralizedCoords { it.copy(atwoodM1Kg = v) } }
        LabSliderRow("Atwood m₂", p.atwoodM2Kg, 0.5..8.0, "kg", accentColor, "slider_m89_m2") { v -> viewModel.updateGeneralizedCoords { it.copy(atwoodM2Kg = v) } }
      }
      MechanicsMode.PRINCIPLE_OF_LEAST_ACTION -> {
        val p = uiState.leastActionParams
        FlowRow(horizontalArrangement = Arrangement.spacedBy(sp.xxs)) {
          LabPresetChip(
            label = "Free Fall",
            selected = p.freeFallMode,
            onClick = { viewModel.updateLeastAction { it.copy(freeFallMode = true, gOrK = 9.81) } },
            accentColor = accentColor,
            testTag = "chip_m90_fall",
          )
          LabPresetChip(
            label = "Oscillator",
            selected = !p.freeFallMode,
            onClick = { viewModel.updateLeastAction { it.copy(freeFallMode = false, gOrK = 4.0) } },
            accentColor = accentColor,
            testTag = "chip_m90_osc",
          )
        }
        LabSliderRow("Variation ε", p.epsilon, 0.01..0.3, "m", accentColor, "slider_m90_eps") { v -> viewModel.updateLeastAction { it.copy(epsilon = v) } }
        LabSliderRow("Harmonic k", p.harmonicK.toDouble(), 1.0..4.0, "", accentColor, "slider_m90_k") { v -> viewModel.updateLeastAction { it.copy(harmonicK = v.toInt().coerceIn(1, 4)) } }
      }
      MechanicsMode.CONSERVATION_LAWS_SYMMETRIES -> {
        val p = uiState.symmetryParams
        LabSliderRow("Initial r₀", p.r0M, 0.8..3.5, "m", accentColor, "slider_m91_r0") { v -> viewModel.updateSymmetry { it.copy(r0M = v) } }
        LabSliderRow("Tangential v_φ", p.vPhi0MPerS, 0.8..3.5, "m/s", accentColor, "slider_m91_vp") { v -> viewModel.updateSymmetry { it.copy(vPhi0MPerS = v) } }
        LabSliderRow("Central κ", p.centralKappa, 1.0..10.0, "SI", accentColor, "slider_m91_k") { v -> viewModel.updateSymmetry { it.copy(centralKappa = v) } }
      }
      MechanicsMode.RIGID_BODY_DYNAMICS -> {
        val p = uiState.rigidBodyParams
        LabSliderRow("ω_x", p.omegaX, -4.0..4.0, "rad/s", accentColor, "slider_m92_wx") { v -> viewModel.updateRigidBody { it.copy(omegaX = v) } }
        LabSliderRow("ω_y", p.omegaY, -4.0..4.0, "rad/s", accentColor, "slider_m92_wy") { v -> viewModel.updateRigidBody { it.copy(omegaY = v) } }
        LabSliderRow("Torque τ_z", p.torqueZNm, -3.0..3.0, "N·m", accentColor, "slider_m92_tz") { v -> viewModel.updateRigidBody { it.copy(torqueZNm = v) } }
      }
      else -> Unit
    }
  }
}
