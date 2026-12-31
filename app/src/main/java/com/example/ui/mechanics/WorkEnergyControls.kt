package com.example.ui.mechanics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens

/**
 * Inspector parameter controls for all 15 Work, Energy & Momentum concepts (`M41–M55`).
 * Reuses shared Precision Bench sliders and preset chips with `48.dp` minimum touch targets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkEnergyControlsPanel(
  mode: MechanicsMode,
  uiState: MechanicsUiState,
  accentColor: Color,
  viewModel: MechanicsWorkspaceViewModel,
) {
  val spacing = LabTokens.spacing
  val muted = LabTokens.colors.textMuted

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(spacing.sm),
  ) {
    when (mode) {
      MechanicsMode.WORK_CONSTANT_FORCE -> {
        val p = uiState.constantWorkParams
        WeChipRow {
          WePresetChip("Positive 35°", kotlin.math.abs(p.angleDeg - 35.0) < 1.0, {
            viewModel.updateConstantWork { it.copy(forceMagN = 24.0, displacementM = 5.0, angleDeg = 35.0) }
          }, accentColor, "preset_m41_pos")
          WePresetChip("Zero 90°", kotlin.math.abs(p.angleDeg - 90.0) < 1.0, {
            viewModel.updateConstantWork { it.copy(forceMagN = 24.0, displacementM = 5.0, angleDeg = 90.0) }
          }, accentColor, "preset_m41_zero")
          WePresetChip("Negative 145°", kotlin.math.abs(p.angleDeg - 145.0) < 1.0, {
            viewModel.updateConstantWork { it.copy(forceMagN = 24.0, displacementM = 5.0, angleDeg = 145.0) }
          }, accentColor, "preset_m41_neg")
        }
        LabSliderRow("Force |F|", p.forceMagN, 0.0..80.0, "N", accentColor, "slider_m41_force") { v ->
          viewModel.updateConstantWork { it.copy(forceMagN = v) }
        }
        LabSliderRow("Displacement |Δr|", p.displacementM, 0.0..20.0, "m", accentColor, "slider_m41_disp") { v ->
          viewModel.updateConstantWork { it.copy(displacementM = v) }
        }
        LabSliderRow("Angle θ", p.angleDeg, 0.0..180.0, "deg", accentColor, "slider_m41_angle") { v ->
          viewModel.updateConstantWork { it.copy(angleDeg = v) }
        }
      }

      MechanicsMode.WORK_VARIABLE_FORCE -> {
        val p = uiState.variableWorkParams
        WeChipRow {
          VariableWorkPreset.entries.forEach { preset ->
            WePresetChip(preset.label, p.preset == preset, {
              viewModel.updateVariableWork { it.copy(preset = preset) }
            }, accentColor, "preset_m42_${preset.name.lowercase()}")
          }
        }
        LabSliderRow("Force / k Scale", p.scaleN, 1.0..40.0, "N", accentColor, "slider_m42_scale") { v ->
          viewModel.updateVariableWork { it.copy(scaleN = v) }
        }
        if (p.preset == VariableWorkPreset.HOOKE_SPRING || p.preset == VariableWorkPreset.OSCILLATORY) {
          LabSliderRow("Start x₁", p.xStartM, -4.0..2.0, "m", accentColor, "slider_m42_x1") { v ->
            viewModel.updateVariableWork { it.copy(xStartM = v) }
          }
          LabSliderRow("End x₂", p.xEndM, -2.0..6.0, "m", accentColor, "slider_m42_x2") { v ->
            viewModel.updateVariableWork { it.copy(xEndM = v) }
          }
        }
        LabSliderRow("Subintervals", p.subintervals.toDouble(), 2.0..24.0, "", accentColor, "slider_m42_sub") { v ->
          viewModel.updateVariableWork { it.copy(subintervals = v.toInt()) }
        }
      }

      MechanicsMode.KINETIC_ENERGY -> {
        val p = uiState.kineticEnergyParams
        LabSliderRow("Mass m", p.massKg, 0.5..30.0, "kg", accentColor, "slider_m43_mass") { v ->
          viewModel.updateKineticEnergy { it.copy(massKg = v) }
        }
        LabSliderRow("Initial Speed v₀", p.initialSpeedMPerS, 0.0..25.0, "m/s", accentColor, "slider_m43_v0") { v ->
          viewModel.updateKineticEnergy { it.copy(initialSpeedMPerS = v) }
        }
        LabSliderRow("Final Speed v₁", p.finalSpeedMPerS, 0.0..25.0, "m/s", accentColor, "slider_m43_v1") { v ->
          viewModel.updateKineticEnergy { it.copy(finalSpeedMPerS = v) }
        }
      }

      MechanicsMode.POTENTIAL_ENERGY -> {
        val p = uiState.potentialEnergyParams
        WeChipRow {
          PotentialModelMode.entries.forEach { model ->
            WePresetChip(model.label, p.model == model, {
              viewModel.updatePotentialEnergy { it.copy(model = model) }
            }, accentColor, "preset_m44_${model.name.lowercase()}")
          }
        }
        LabSliderRow("Mass m", p.massKg, 0.5..30.0, "kg", accentColor, "slider_m44_mass") { v ->
          viewModel.updatePotentialEnergy { it.copy(massKg = v) }
        }
        when (p.model) {
          PotentialModelMode.UNIFORM_GRAVITY -> {
            LabSliderRow("Height h", p.heightM, -15.0..40.0, "m", accentColor, "slider_m44_h") { v ->
              viewModel.updatePotentialEnergy { it.copy(heightM = v) }
            }
          }
          PotentialModelMode.HOOKE_SPRING -> {
            LabSliderRow("Stiffness k", p.springKNPerM, 5.0..250.0, "N/m", accentColor, "slider_m44_k") { v ->
              viewModel.updatePotentialEnergy { it.copy(springKNPerM = v) }
            }
            LabSliderRow("Stretch x", p.springXM, -2.5..2.5, "m", accentColor, "slider_m44_x") { v ->
              viewModel.updatePotentialEnergy { it.copy(springXM = v) }
            }
          }
          PotentialModelMode.NEWTONIAN_GRAVITY -> {
            LabSliderRow("Radius r / R_⊕", p.orbitRadiusEarthRadii, 1.0..6.0, "R_⊕", accentColor, "slider_m44_r") { v ->
              viewModel.updatePotentialEnergy { it.copy(orbitRadiusEarthRadii = v) }
            }
          }
        }
      }

      MechanicsMode.CONSERVATIVE_FORCES -> {
        val p = uiState.conservativeForcesParams
        WeChipRow {
          ConservativeFieldPreset.entries.forEach { preset ->
            WePresetChip(preset.label, p.preset == preset, {
              viewModel.updateConservativeForces { it.copy(preset = preset) }
            }, accentColor, "preset_m45_${preset.name.lowercase()}")
          }
        }
        LabSliderRow("Path B Bend", p.pathBend, -2.5..2.5, "", accentColor, "slider_m45_bend") { v ->
          viewModel.updateConservativeForces { it.copy(pathBend = v) }
        }
      }

      MechanicsMode.NON_CONSERVATIVE_FORCES -> {
        val p = uiState.dissipativeForcesParams
        WeChipRow {
          DissipativeModelPreset.entries.forEach { preset ->
            WePresetChip(preset.label, p.preset == preset, {
              viewModel.updateDissipativeForces { it.copy(preset = preset) }
            }, accentColor, "preset_m46_${preset.name.lowercase()}")
          }
        }
        LabSliderRow("Mass m", p.massKg, 0.5..20.0, "kg", accentColor, "slider_m46_mass") { v ->
          viewModel.updateDissipativeForces { it.copy(massKg = v) }
        }
        when (p.preset) {
          DissipativeModelPreset.COULOMB_FRICTION -> {
            LabSliderRow("Static μₛ", p.muStatic, 0.0..1.2, "", accentColor, "slider_m46_mus") { v ->
              viewModel.updateDissipativeForces { it.copy(muStatic = v) }
            }
            LabSliderRow("Kinetic μₖ", p.muKinetic, 0.0..1.0, "", accentColor, "slider_m46_muk") { v ->
              viewModel.updateDissipativeForces { it.copy(muKinetic = v) }
            }
            LabSliderRow("Applied F", p.appliedForceN, 0.0..80.0, "N", accentColor, "slider_m46_fapp") { v ->
              viewModel.updateDissipativeForces { it.copy(appliedForceN = v) }
            }
            LabSliderRow("Displacement d", p.displacementM, 0.5..20.0, "m", accentColor, "slider_m46_disp") { v ->
              viewModel.updateDissipativeForces { it.copy(displacementM = v) }
            }
          }
          DissipativeModelPreset.LINEAR_DRAG_CURVE,
          DissipativeModelPreset.SAMPLED_TRAJECTORY,
          -> {
            LabSliderRow("Drag b", p.dragB, 0.2..8.0, "N·s/m", accentColor, "slider_m46_b") { v ->
              viewModel.updateDissipativeForces { it.copy(dragB = v) }
            }
            LabSliderRow("Initial v₀", p.initialSpeedMPerS, 1.0..18.0, "m/s", accentColor, "slider_m46_v0") { v ->
              viewModel.updateDissipativeForces { it.copy(initialSpeedMPerS = v) }
            }
            LabSliderRow("Duration T", p.durationS, 0.5..6.0, "s", accentColor, "slider_m46_dur") { v ->
              viewModel.updateDissipativeForces { it.copy(durationS = v) }
            }
            if (p.preset == DissipativeModelPreset.SAMPLED_TRAJECTORY) {
              LabSliderRow("Sample Step Δt", p.sampleStepS, 0.01..0.25, "s", accentColor, "slider_m46_dt") { v ->
                viewModel.updateDissipativeForces { it.copy(sampleStepS = v) }
              }
              Text(
                text = "Sampling limitation: trapezoidal integration converges as O(Δt²); compare W_nc against exact ΔK.",
                style = LabTokens.typography.bodySecondary,
                color = muted,
              )
            }
          }
        }
      }

      MechanicsMode.WORK_ENERGY_THEOREM -> {
        val p = uiState.workEnergyTheoremParams
        WeChipRow {
          WePresetChip("Balanced E", p.nonConservativeWorkJ == 0.0 && p.finalKineticJ == 60.0, {
            viewModel.updateWorkEnergyTheorem {
              it.copy(initialKineticJ = 90.0, initialPotentialJ = 10.0, finalKineticJ = 60.0, finalPotentialJ = 40.0, nonConservativeWorkJ = 0.0)
            }
          }, accentColor, "preset_m47_conserved")
          WePresetChip("With W_nc", p.nonConservativeWorkJ == -15.0 && p.finalKineticJ == 45.0, {
            viewModel.updateWorkEnergyTheorem {
              it.copy(initialKineticJ = 90.0, initialPotentialJ = 10.0, finalKineticJ = 45.0, finalPotentialJ = 40.0, nonConservativeWorkJ = -15.0)
            }
          }, accentColor, "preset_m47_dissipative")
          WePresetChip("Mismatch", p.finalKineticJ == 75.0 && p.nonConservativeWorkJ == -15.0, {
            viewModel.updateWorkEnergyTheorem {
              it.copy(initialKineticJ = 90.0, initialPotentialJ = 10.0, finalKineticJ = 75.0, finalPotentialJ = 40.0, nonConservativeWorkJ = -15.0)
            }
          }, accentColor, "preset_m47_mismatch")
        }
        LabSliderRow("Initial K₀", p.initialKineticJ, 0.0..150.0, "J", accentColor, "slider_m47_k0") { v ->
          viewModel.updateWorkEnergyTheorem { it.copy(initialKineticJ = v) }
        }
        LabSliderRow("Final K₁", p.finalKineticJ, 0.0..150.0, "J", accentColor, "slider_m47_k1") { v ->
          viewModel.updateWorkEnergyTheorem { it.copy(finalKineticJ = v) }
        }
        LabSliderRow("Initial U₀", p.initialPotentialJ, -50.0..100.0, "J", accentColor, "slider_m47_u0") { v ->
          viewModel.updateWorkEnergyTheorem { it.copy(initialPotentialJ = v) }
        }
        LabSliderRow("Final U₁", p.finalPotentialJ, -50.0..100.0, "J", accentColor, "slider_m47_u1") { v ->
          viewModel.updateWorkEnergyTheorem { it.copy(finalPotentialJ = v) }
        }
        LabSliderRow("W_nc", p.nonConservativeWorkJ, -80.0..80.0, "J", accentColor, "slider_m47_wnc") { v ->
          viewModel.updateWorkEnergyTheorem { it.copy(nonConservativeWorkJ = v) }
        }
        LabSliderRow("Tolerance", p.toleranceJ, 0.1..5.0, "J", accentColor, "slider_m47_tol") { v ->
          viewModel.updateWorkEnergyTheorem { it.copy(toleranceJ = v) }
        }
      }

      MechanicsMode.CONSERVATION_MECHANICAL_ENERGY -> {
        val p = uiState.energyConservationParams
        LabSliderRow("Mass m", p.massKg, 0.5..10.0, "kg", accentColor, "slider_m48_mass") { v ->
          viewModel.updateEnergyConservation { it.copy(massKg = v) }
        }
        LabSliderRow("Stiffness k", p.springKNPerM, 1.0..30.0, "N/m", accentColor, "slider_m48_k") { v ->
          viewModel.updateEnergyConservation { it.copy(springKNPerM = v) }
        }
        LabSliderRow("Amplitude A", p.amplitudeM, 0.2..3.0, "m", accentColor, "slider_m48_amp") { v ->
          viewModel.updateEnergyConservation { it.copy(amplitudeM = v) }
        }
        LabSliderRow("Verlet Steps", p.symplecticSteps.toDouble(), 40.0..400.0, "", accentColor, "slider_m48_steps") { v ->
          viewModel.updateEnergyConservation { it.copy(symplecticSteps = v.toInt()) }
        }
        LabSliderRow("Probe Time t", p.tProbeS, 0.0..p.durationS, "s", accentColor, "slider_m48_t") { v ->
          viewModel.updateEnergyConservation { it.copy(tProbeS = v) }
        }
      }

      MechanicsMode.POWER -> {
        val p = uiState.powerParams
        WeChipRow {
          EfficiencyPreset.entries.forEach { preset ->
            WePresetChip(preset.label, false, {
              viewModel.applyEfficiencyPreset(preset)
            }, accentColor, "preset_m49_${preset.name.lowercase()}")
          }
        }
        LabSliderRow("Force |F|", p.forceN, 0.0..120.0, "N", accentColor, "slider_m49_f") { v ->
          viewModel.updatePower { it.copy(forceN = v) }
        }
        LabSliderRow("Velocity |v|", p.velocityMPerS, 0.0..20.0, "m/s", accentColor, "slider_m49_v") { v ->
          viewModel.updatePower { it.copy(velocityMPerS = v) }
        }
        LabSliderRow("Angle θ", p.angleDeg, 0.0..180.0, "deg", accentColor, "slider_m49_angle") { v ->
          viewModel.updatePower { it.copy(angleDeg = v) }
        }
        LabSliderRow("Work W", p.workJ, -500.0..1500.0, "J", accentColor, "slider_m49_work") { v ->
          viewModel.updatePower { it.copy(workJ = v) }
        }
        LabSliderRow("Duration Δt", p.durationS, 0.5..20.0, "s", accentColor, "slider_m49_dur") { v ->
          viewModel.updatePower { it.copy(durationS = v) }
        }
        LabSliderRow("Useful Output", p.usefulOutputJ, -300.0..1200.0, "J", accentColor, "slider_m49_out") { v ->
          viewModel.updatePower { it.copy(usefulOutputJ = v) }
        }
        LabSliderRow("Total Input", p.totalInputJ, 100.0..1200.0, "J", accentColor, "slider_m49_in") { v ->
          viewModel.updatePower { it.copy(totalInputJ = v) }
        }
      }

      MechanicsMode.LINEAR_MOMENTUM -> {
        val p = uiState.linearMomentumParams
        LabSliderRow("Mass m₁", p.m1Kg, 0.5..20.0, "kg", accentColor, "slider_m50_m1") { v ->
          viewModel.updateLinearMomentum { it.copy(m1Kg = v) }
        }
        LabSliderRow("v₁x", p.v1XMPerS, -12.0..12.0, "m/s", accentColor, "slider_m50_v1x") { v ->
          viewModel.updateLinearMomentum { it.copy(v1XMPerS = v) }
        }
        LabSliderRow("v₁y", p.v1YMPerS, -12.0..12.0, "m/s", accentColor, "slider_m50_v1y") { v ->
          viewModel.updateLinearMomentum { it.copy(v1YMPerS = v) }
        }
        LabSliderRow("Mass m₂", p.m2Kg, 0.5..20.0, "kg", accentColor, "slider_m50_m2") { v ->
          viewModel.updateLinearMomentum { it.copy(m2Kg = v) }
        }
        LabSliderRow("v₂x", p.v2XMPerS, -12.0..12.0, "m/s", accentColor, "slider_m50_v2x") { v ->
          viewModel.updateLinearMomentum { it.copy(v2XMPerS = v) }
        }
        LabSliderRow("v₂y", p.v2YMPerS, -12.0..12.0, "m/s", accentColor, "slider_m50_v2y") { v ->
          viewModel.updateLinearMomentum { it.copy(v2YMPerS = v) }
        }
      }

      MechanicsMode.IMPULSE -> {
        val p = uiState.impulseParams
        WeChipRow {
          ImpulseProfilePreset.entries.forEach { preset ->
            WePresetChip(preset.label, p.preset == preset, {
              viewModel.updateImpulse { it.copy(preset = preset) }
            }, accentColor, "preset_m51_${preset.name.lowercase()}")
          }
        }
        LabSliderRow("Force Amp F₀", p.forceAmpN, -40.0..40.0, "N", accentColor, "slider_m51_famp") { v ->
          viewModel.updateImpulse { it.copy(forceAmpN = v) }
        }
        LabSliderRow("Duration Δt", p.durationS, 0.4..6.0, "s", accentColor, "slider_m51_dur") { v ->
          viewModel.updateImpulse { it.copy(durationS = v) }
        }
        if (p.preset == ImpulseProfilePreset.CANCEL_SINE || p.preset == ImpulseProfilePreset.HALF_CYCLE_NET) {
          LabSliderRow("Frequency f", p.frequencyHz, 0.25..4.0, "Hz", accentColor, "slider_m51_freq") { v ->
            viewModel.updateImpulse { it.copy(frequencyHz = v) }
          }
        }
        LabSliderRow("Probe Time t", p.tProbeS, 0.0..p.durationS, "s", accentColor, "slider_m51_t") { v ->
          viewModel.updateImpulse { it.copy(tProbeS = v) }
        }
      }

      MechanicsMode.CONSERVATION_MOMENTUM -> {
        val p = uiState.momentumBalanceParams
        WeChipRow {
          WePresetChip("Isolated", p.externalJx == 0.0 && p.externalJy == 0.0, {
            viewModel.updateMomentumBalance {
              it.copy(initialPx = 8.0, initialPy = 2.0, externalJx = 0.0, externalJy = 0.0, finalPx = 8.0, finalPy = 2.0)
            }
          }, accentColor, "preset_m52_isolated")
          WePresetChip("With J_ext", p.externalJx == 4.0 && p.finalPx == 12.0, {
            viewModel.updateMomentumBalance {
              it.copy(initialPx = 8.0, initialPy = 2.0, externalJx = 4.0, externalJy = -1.0, finalPx = 12.0, finalPy = 1.0)
            }
          }, accentColor, "preset_m52_jext")
          WePresetChip("Unbalanced", p.finalPx == 15.0, {
            viewModel.updateMomentumBalance {
              it.copy(initialPx = 8.0, initialPy = 2.0, externalJx = 4.0, externalJy = -1.0, finalPx = 15.0, finalPy = 2.5)
            }
          }, accentColor, "preset_m52_unbalanced")
        }
        LabSliderRow("p₀x", p.initialPx, -20.0..20.0, "kg·m/s", accentColor, "slider_m52_p0x") { v ->
          viewModel.updateMomentumBalance { it.copy(initialPx = v) }
        }
        LabSliderRow("p₀y", p.initialPy, -20.0..20.0, "kg·m/s", accentColor, "slider_m52_p0y") { v ->
          viewModel.updateMomentumBalance { it.copy(initialPy = v) }
        }
        LabSliderRow("J_ext x", p.externalJx, -15.0..15.0, "N·s", accentColor, "slider_m52_jx") { v ->
          viewModel.updateMomentumBalance { it.copy(externalJx = v) }
        }
        LabSliderRow("J_ext y", p.externalJy, -15.0..15.0, "N·s", accentColor, "slider_m52_jy") { v ->
          viewModel.updateMomentumBalance { it.copy(externalJy = v) }
        }
        LabSliderRow("Final p₁x", p.finalPx, -25.0..25.0, "kg·m/s", accentColor, "slider_m52_p1x") { v ->
          viewModel.updateMomentumBalance { it.copy(finalPx = v) }
        }
        LabSliderRow("Final p₁y", p.finalPy, -25.0..25.0, "kg·m/s", accentColor, "slider_m52_p1y") { v ->
          viewModel.updateMomentumBalance { it.copy(finalPy = v) }
        }
        LabSliderRow("Tolerance", p.tolerance, 0.05..2.0, "kg·m/s", accentColor, "slider_m52_tol") { v ->
          viewModel.updateMomentumBalance { it.copy(tolerance = v) }
        }
      }

      MechanicsMode.ELASTIC_COLLISIONS -> CollisionControls(
        tag = "m53",
        p = uiState.elasticCollisionParams,
        showRestitution = false,
        caption = "Scope: two-body 1D head-on collision between smooth point masses (e = 1, KE conserved).",
        accentColor = accentColor,
        onChange = viewModel::updateElasticCollision,
      )

      MechanicsMode.INELASTIC_COLLISIONS -> CollisionControls(
        tag = "m54",
        p = uiState.inelasticCollisionParams,
        showRestitution = true,
        caption = "Scope: two-body 1D head-on collision with partial restitution (0 < e < 1).",
        accentColor = accentColor,
        onChange = viewModel::updateInelasticCollision,
      )

      MechanicsMode.PERFECTLY_INELASTIC_COLLISIONS -> CollisionControls(
        tag = "m55",
        p = uiState.perfectlyInelasticCollisionParams,
        showRestitution = false,
        caption = "Scope: two-body 1D head-on collision where bodies coalesce (e = 0, maximal KE loss).",
        accentColor = accentColor,
        onChange = viewModel::updatePerfectlyInelasticCollision,
      )

      else -> Unit
    }
  }
}

@Composable
private fun CollisionControls(
  tag: String,
  p: CollisionLabParams,
  showRestitution: Boolean,
  caption: String,
  accentColor: Color,
  onChange: ((CollisionLabParams) -> CollisionLabParams) -> Unit,
) {
  LabSliderRow("Mass m₁", p.m1Kg, 0.5..20.0, "kg", accentColor, "slider_${tag}_m1") { v ->
    onChange { it.copy(m1Kg = v) }
  }
  LabSliderRow("Velocity v₁", p.v1BeforeMPerS, -12.0..12.0, "m/s", accentColor, "slider_${tag}_v1") { v ->
    onChange { it.copy(v1BeforeMPerS = v) }
  }
  LabSliderRow("Mass m₂", p.m2Kg, 0.5..20.0, "kg", accentColor, "slider_${tag}_m2") { v ->
    onChange { it.copy(m2Kg = v) }
  }
  LabSliderRow("Velocity v₂", p.v2BeforeMPerS, -12.0..12.0, "m/s", accentColor, "slider_${tag}_v2") { v ->
    onChange { it.copy(v2BeforeMPerS = v) }
  }
  if (showRestitution) {
    LabSliderRow("Restitution e", p.restitution, 0.05..0.95, "", accentColor, "slider_${tag}_e") { v ->
      onChange { it.copy(restitution = v) }
    }
  }
  LabSliderRow("Probe Time t", p.tProbeS, 0.0..p.tMaxS, "s", accentColor, "slider_${tag}_t") { v ->
    onChange { it.copy(tProbeS = v) }
  }
  Text(
    text = caption,
    style = LabTokens.typography.bodySecondary,
    color = LabTokens.colors.textMuted,
  )
}

@Composable
private fun WePresetChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  accentColor: Color,
  testTag: String,
) {
  LabPresetChip(
    label = label,
    selected = selected,
    onClick = onClick,
    accentColor = accentColor,
    testTag = testTag,
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeChipRow(content: @Composable () -> Unit) {
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    modifier = Modifier.fillMaxWidth(),
  ) {
    content()
  }
}
