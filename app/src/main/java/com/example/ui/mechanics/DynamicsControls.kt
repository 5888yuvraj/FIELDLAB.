package com.example.ui.mechanics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.example.physics.mechanics.DragLawMode
import com.example.physics.mechanics.NormalScenario
import com.example.physics.mechanics.PulleySystemType
import com.example.physics.mechanics.TensionScenario
import com.example.physics.mechanics.VariableForceLaw
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens

/**
 * Inspector parameter controls for all 20 Newtonian Dynamics concepts (`M21–M40`).
 * Reuses shared Precision Bench sliders and chips with `48.dp` minimum touch targets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DynamicsControlsPanel(
  mode: MechanicsMode,
  uiState: MechanicsUiState,
  accentColor: Color,
  viewModel: MechanicsWorkspaceViewModel,
) {
  val spacing = LabTokens.spacing
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(spacing.sm),
  ) {
    when (mode) {
      MechanicsMode.NEWTON_FIRST_LAW -> {
        val p = uiState.firstLawParams
        DynamicsPresetStrip(
          presets = listOf(DynamicsPreset.STATIC_EQ, DynamicsPreset.DYNAMIC_EQ, DynamicsPreset.UNBALANCED),
          accentColor = accentColor,
          onSelect = { viewModel.applyDynamicsPreset(mode, it) },
        )
        LabSliderRow("Mass m", p.massKg, 0.5..30.0, "kg", accentColor, "slider_m21_mass") { v ->
          viewModel.updateFirstLaw { it.copy(massKg = v) }
        }
        LabSliderRow("Applied F", p.appliedForceN, -60.0..60.0, "N", accentColor, "slider_m21_f") { v ->
          viewModel.updateFirstLaw { it.copy(appliedForceN = v) }
        }
        LabSliderRow("Opposing F_op", p.opposingForceN, 0.0..60.0, "N", accentColor, "slider_m21_fop") { v ->
          viewModel.updateFirstLaw { it.copy(opposingForceN = v) }
        }
        LabSliderRow("Initial v₀", p.initialVelMPerS, -15.0..15.0, "m/s", accentColor, "slider_m21_v0") { v ->
          viewModel.updateFirstLaw { it.copy(initialVelMPerS = v) }
        }
        DynamicsToggleRow("Include mg & Normal", p.includeGravityAndNormal, "toggle_m21_vertical") { c ->
          viewModel.updateFirstLaw { it.copy(includeGravityAndNormal = c) }
        }
      }

      MechanicsMode.NEWTON_SECOND_LAW -> {
        val p = uiState.secondLawParams
        LabSliderRow("Mass m", p.massKg, 0.5..30.0, "kg", accentColor, "slider_m22_mass") { v ->
          viewModel.updateSecondLaw { it.copy(massKg = v) }
        }
        LabSliderRow("Applied F", p.appliedForceN, 0.0..100.0, "N", accentColor, "slider_m22_f") { v ->
          viewModel.updateSecondLaw { it.copy(appliedForceN = v) }
        }
        LabSliderRow("Pull Angle θ", p.appliedAngleDeg, 0.0..90.0, "deg", accentColor, "slider_m22_angle") { v ->
          viewModel.updateSecondLaw { it.copy(appliedAngleDeg = v) }
        }
        LabSliderRow("Resistance F_r", p.opposingForceN, 0.0..60.0, "N", accentColor, "slider_m22_fr") { v ->
          viewModel.updateSecondLaw { it.copy(opposingForceN = v) }
        }
        LabSliderRow("Probe Time t", p.tProbeS, 0.0..p.tMaxS, "s", accentColor, "slider_m22_t") { v ->
          viewModel.updateSecondLaw { it.copy(tProbeS = v) }
        }
      }

      MechanicsMode.NEWTON_THIRD_LAW -> {
        val p = uiState.thirdLawParams
        LabSliderRow("Mass m_A", p.massKg, 1.0..30.0, "kg", accentColor, "slider_m23_ma") { v ->
          viewModel.updateThirdLaw { it.copy(massKg = v) }
        }
        LabSliderRow("Mass m_B", p.massBKg, 1.0..30.0, "kg", accentColor, "slider_m23_mb") { v ->
          viewModel.updateThirdLaw { it.copy(massBKg = v) }
        }
        LabSliderRow("Contact Force F", p.appliedForceN, -60.0..60.0, "N", accentColor, "slider_m23_f") { v ->
          viewModel.updateThirdLaw { it.copy(appliedForceN = v) }
        }
      }

      MechanicsMode.FREE_BODY_DIAGRAMS -> {
        val p = uiState.fbdParams
        LabSliderRow("Mass m", p.massKg, 0.5..30.0, "kg", accentColor, "slider_m24_mass") { v ->
          viewModel.updateFbd { it.copy(massKg = v) }
        }
        LabSliderRow("Pull Force F", p.appliedForceN, 0.0..100.0, "N", accentColor, "slider_m24_f") { v ->
          viewModel.updateFbd { it.copy(appliedForceN = v) }
        }
        LabSliderRow("Angle θ", p.appliedAngleDeg, 0.0..90.0, "deg", accentColor, "slider_m24_angle") { v ->
          viewModel.updateFbd { it.copy(appliedAngleDeg = v) }
        }
        LabSliderRow("Resistance F_r", p.opposingForceN, 0.0..60.0, "N", accentColor, "slider_m24_fr") { v ->
          viewModel.updateFbd { it.copy(opposingForceN = v) }
        }
      }

      MechanicsMode.NORMAL_REACTION -> {
        val p = uiState.normalReactionParams
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          NormalScenario.entries.forEach { sc ->
            LabPresetChip(
              label = sc.label,
              selected = p.normalScenario == sc,
              onClick = { viewModel.updateNormalReaction { it.copy(normalScenario = sc) } },
              accentColor = accentColor,
              testTag = "chip_m25_${sc.name.lowercase()}",
            )
          }
        }
        LabSliderRow("Mass m", p.massKg, 1.0..40.0, "kg", accentColor, "slider_m25_mass") { v ->
          viewModel.updateNormalReaction { it.copy(massKg = v) }
        }
        if (p.normalScenario == NormalScenario.HORIZONTAL_ANGLED_FORCE) {
          LabSliderRow("Pull Force F", p.appliedForceN, 0.0..200.0, "N", accentColor, "slider_m25_f") { v ->
            viewModel.updateNormalReaction { it.copy(appliedForceN = v) }
          }
          LabSliderRow("Pull Angle θ", p.angleDeg, 5.0..89.0, "deg", accentColor, "slider_m25_angle") { v ->
            viewModel.updateNormalReaction { it.copy(angleDeg = v) }
          }
        } else if (p.normalScenario == NormalScenario.ELEVATOR) {
          LabSliderRow("Elevator a_y", p.elevatorAccelMPerS2, -14.0..14.0, "m/s²", accentColor, "slider_m25_a") { v ->
            viewModel.updateNormalReaction { it.copy(elevatorAccelMPerS2 = v) }
          }
        } else {
          LabSliderRow("Ramp Angle θ", p.angleDeg, 5.0..89.0, "deg", accentColor, "slider_m25_ramp") { v ->
            viewModel.updateNormalReaction { it.copy(angleDeg = v) }
          }
        }
      }

      MechanicsMode.TENSION -> {
        val p = uiState.tensionParams
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          TensionScenario.entries.forEach { sc ->
            LabPresetChip(
              label = sc.label,
              selected = p.tensionScenario == sc,
              onClick = { viewModel.updateTension { it.copy(tensionScenario = sc) } },
              accentColor = accentColor,
              testTag = "chip_m26_${sc.name.lowercase()}",
            )
          }
        }
        LabSliderRow("Mass m", p.massKg, 1.0..40.0, "kg", accentColor, "slider_m26_mass") { v ->
          viewModel.updateTension { it.copy(massKg = v) }
        }
        if (p.tensionScenario == TensionScenario.VERTICAL_ELEVATOR) {
          LabSliderRow("Cable Accel a", p.elevatorAccelMPerS2, -14.0..14.0, "m/s²", accentColor, "slider_m26_a") { v ->
            viewModel.updateTension { it.copy(elevatorAccelMPerS2 = v) }
          }
        } else {
          LabSliderRow("Rope Angle θ", p.angleDeg, 5.0..85.0, "deg", accentColor, "slider_m26_angle") { v ->
            viewModel.updateTension { it.copy(angleDeg = v) }
          }
        }
      }

      MechanicsMode.STATIC_FRICTION -> {
        val p = uiState.staticFrictionParams
        LabSliderRow("Mass m", p.massKg, 1.0..30.0, "kg", accentColor, "slider_m27_mass") { v ->
          viewModel.updateStaticFriction { it.copy(massKg = v) }
        }
        LabSliderRow("Static μₛ", p.muStatic, 0.05..1.1, "", accentColor, "slider_m27_mus") { v ->
          viewModel.updateStaticFriction { it.copy(muStatic = v) }
        }
        LabSliderRow("Kinetic μₖ", p.muKinetic, 0.0..1.0, "", accentColor, "slider_m27_muk") { v ->
          viewModel.updateStaticFriction { it.copy(muKinetic = v) }
        }
        LabSliderRow("Applied F", p.appliedForceN, 0.0..100.0, "N", accentColor, "slider_m27_f") { v ->
          viewModel.updateStaticFriction { it.copy(appliedForceN = v) }
        }
      }

      MechanicsMode.KINETIC_FRICTION -> {
        val p = uiState.kineticFrictionParams
        LabSliderRow("Mass m", p.massKg, 1.0..30.0, "kg", accentColor, "slider_m28_mass") { v ->
          viewModel.updateKineticFriction { it.copy(massKg = v) }
        }
        LabSliderRow("Kinetic μₖ", p.muKinetic, 0.05..1.0, "", accentColor, "slider_m28_muk") { v ->
          viewModel.updateKineticFriction { it.copy(muKinetic = v) }
        }
        LabSliderRow("Applied F", p.appliedForceN, -60.0..60.0, "N", accentColor, "slider_m28_f") { v ->
          viewModel.updateKineticFriction { it.copy(appliedForceN = v) }
        }
        LabSliderRow("Sliding v₀", p.initialSpeedMPerS, -20.0..20.0, "m/s", accentColor, "slider_m28_v0") { v ->
          viewModel.updateKineticFriction { it.copy(initialSpeedMPerS = v) }
        }
      }

      MechanicsMode.ROLLING_FRICTION -> {
        val p = uiState.rollingFrictionParams
        LabSliderRow("Mass m", p.massKg, 1.0..40.0, "kg", accentColor, "slider_m29_mass") { v ->
          viewModel.updateRollingFriction { it.copy(massKg = v) }
        }
        LabSliderRow("Rolling C_rr", p.rollingCoeff, 0.005..0.20, "", accentColor, "slider_m29_crr") { v ->
          viewModel.updateRollingFriction { it.copy(rollingCoeff = v) }
        }
        LabSliderRow("Sliding μₖ", p.muKinetic, 0.05..1.0, "", accentColor, "slider_m29_muk") { v ->
          viewModel.updateRollingFriction { it.copy(muKinetic = v) }
        }
        LabSliderRow("Initial Speed v₀", p.initialSpeedMPerS, 1.0..25.0, "m/s", accentColor, "slider_m29_v0") { v ->
          viewModel.updateRollingFriction { it.copy(initialSpeedMPerS = v) }
        }
      }

      MechanicsMode.INCLINED_PLANES -> {
        val p = uiState.inclinedPlaneParams
        LabSliderRow("Mass m", p.massKg, 1.0..30.0, "kg", accentColor, "slider_m30_mass") { v ->
          viewModel.updateInclinedPlane { it.copy(massKg = v) }
        }
        LabSliderRow("Ramp Angle θ", p.inclineAngleDeg, 0.0..85.0, "deg", accentColor, "slider_m30_angle") { v ->
          viewModel.updateInclinedPlane { it.copy(inclineAngleDeg = v) }
        }
        LabSliderRow("Static μₛ", p.muStatic, 0.0..1.1, "", accentColor, "slider_m30_mus") { v ->
          viewModel.updateInclinedPlane { it.copy(muStatic = v) }
        }
        LabSliderRow("Kinetic μₖ", p.muKinetic, 0.0..1.0, "", accentColor, "slider_m30_muk") { v ->
          viewModel.updateInclinedPlane { it.copy(muKinetic = v) }
        }
        LabSliderRow("Ext. Down Force", p.appliedForceN, -60.0..60.0, "N", accentColor, "slider_m30_f") { v ->
          viewModel.updateInclinedPlane { it.copy(appliedForceN = v) }
        }
      }

      MechanicsMode.CONNECTED_BODIES -> {
        val p = uiState.connectedBodiesParams
        DynamicsPresetStrip(
          presets = listOf(DynamicsPreset.PULL_POSITIVE, DynamicsPreset.PUSH_NEGATIVE, DynamicsPreset.LOCKED_STATIC),
          accentColor = accentColor,
          onSelect = { viewModel.applyDynamicsPreset(mode, it) },
        )
        LabSliderRow("Lead Mass m₁", p.m1Kg, 1.0..30.0, "kg", accentColor, "slider_m31_m1") { v ->
          viewModel.updateConnectedBodies { it.copy(m1Kg = v) }
        }
        LabSliderRow("Trail Mass m₂", p.m2Kg, 1.0..30.0, "kg", accentColor, "slider_m31_m2") { v ->
          viewModel.updateConnectedBodies { it.copy(m2Kg = v) }
        }
        LabSliderRow("Applied F (±)", p.appliedForceN, -80.0..80.0, "N", accentColor, "slider_m31_f") { v ->
          viewModel.updateConnectedBodies { it.copy(appliedForceN = v) }
        }
        LabSliderRow("Static μₛ", p.muStatic, 0.0..0.9, "", accentColor, "slider_m31_mus") { v ->
          viewModel.updateConnectedBodies { it.copy(muStatic = v) }
        }
        LabSliderRow("Kinetic μₖ", p.muKinetic, 0.0..0.8, "", accentColor, "slider_m31_muk") { v ->
          viewModel.updateConnectedBodies { it.copy(muKinetic = v) }
        }
      }

      MechanicsMode.PULLEY_SYSTEMS -> {
        val p = uiState.pulleySystemParams
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          PulleySystemType.entries.forEach { t ->
            LabPresetChip(
              label = t.label,
              selected = p.pulleyType == t,
              onClick = { viewModel.updatePulleySystem { it.copy(pulleyType = t) } },
              accentColor = accentColor,
              testTag = "chip_m32_${t.name.lowercase()}",
            )
          }
        }
        LabSliderRow("Mass m₁", p.m1Kg, 1.0..30.0, "kg", accentColor, "slider_m32_m1") { v ->
          viewModel.updatePulleySystem { it.copy(m1Kg = v) }
        }
        LabSliderRow("Mass m₂", p.m2Kg, 1.0..30.0, "kg", accentColor, "slider_m32_m2") { v ->
          viewModel.updatePulleySystem { it.copy(m2Kg = v) }
        }
        if (p.pulleyType == PulleySystemType.TABLE_PULLEY) {
          LabSliderRow("Static μₛ", p.muStatic, 0.0..0.9, "", accentColor, "slider_m32_mus") { v ->
            viewModel.updatePulleySystem { it.copy(muStatic = v) }
          }
          LabSliderRow("Kinetic μₖ", p.muKinetic, 0.0..0.8, "", accentColor, "slider_m32_muk") { v ->
            viewModel.updatePulleySystem { it.copy(muKinetic = v) }
          }
        }
      }

      MechanicsMode.CENTRIPETAL_FORCE -> {
        val p = uiState.centripetalParams
        LabSliderRow("Mass m", p.massKg, 0.5..30.0, "kg", accentColor, "slider_m33_mass") { v ->
          viewModel.updateCentripetal { it.copy(massKg = v) }
        }
        LabSliderRow("Turn Radius r", p.radiusM, 1.5..18.0, "m", accentColor, "slider_m33_r") { v ->
          viewModel.updateCentripetal { it.copy(radiusM = v) }
        }
        LabSliderRow("Speed v", p.speedMPerS, 1.0..20.0, "m/s", accentColor, "slider_m33_v") { v ->
          viewModel.updateCentripetal { it.copy(speedMPerS = v) }
        }
        LabSliderRow("Available μ", p.muAvailable, 0.1..1.4, "", accentColor, "slider_m33_mu") { v ->
          viewModel.updateCentripetal { it.copy(muAvailable = v) }
        }
      }

      MechanicsMode.CENTRIFUGAL_FORCE -> {
        val p = uiState.centrifugalParams
        LabSliderRow("Mass m", p.massKg, 0.5..30.0, "kg", accentColor, "slider_m34_mass") { v ->
          viewModel.updateCentrifugal { it.copy(massKg = v) }
        }
        LabSliderRow("Radius r", p.radiusM, 1.5..16.0, "m", accentColor, "slider_m34_r") { v ->
          viewModel.updateCentrifugal { it.copy(radiusM = v) }
        }
        LabSliderRow("Angular ω", p.omegaZRadPerS, -4.0..4.0, "rad/s", accentColor, "slider_m34_w") { v ->
          viewModel.updateCentrifugal { it.copy(omegaZRadPerS = v) }
        }
      }

      MechanicsMode.NON_INERTIAL_FRAMES -> {
        val p = uiState.nonInertialParams
        DynamicsPresetStrip(
          presets = listOf(DynamicsPreset.HORIZONTAL_ACCEL, DynamicsPreset.FREE_FALL_FRAME, DynamicsPreset.INVERTED_GRAVITY),
          accentColor = accentColor,
          onSelect = { viewModel.applyDynamicsPreset(mode, it) },
        )
        LabSliderRow("Mass m", p.massKg, 0.5..30.0, "kg", accentColor, "slider_m35_mass") { v ->
          viewModel.updateNonInertial { it.copy(massKg = v) }
        }
        LabSliderRow("Frame aₓ", p.frameAccelXMPerS2, -16.0..16.0, "m/s²", accentColor, "slider_m35_ax") { v ->
          viewModel.updateNonInertial { it.copy(frameAccelXMPerS2 = v) }
        }
        LabSliderRow("Frame aᵧ", p.frameAccelYMPerS2, -18.0..15.0, "m/s²", accentColor, "slider_m35_ay") { v ->
          viewModel.updateNonInertial { it.copy(frameAccelYMPerS2 = v) }
        }
      }

      MechanicsMode.PSEUDO_FORCES -> {
        val p = uiState.pseudoForcesParams
        LabSliderRow("Mass m", p.massKg, 0.5..25.0, "kg", accentColor, "slider_m36_mass") { v ->
          viewModel.updatePseudoForces { it.copy(massKg = v) }
        }
        LabSliderRow("Frame aₓ", p.frameAccelXMPerS2, -10.0..10.0, "m/s²", accentColor, "slider_m36_ax") { v ->
          viewModel.updatePseudoForces { it.copy(frameAccelXMPerS2 = v) }
        }
        LabSliderRow("Spin ω_z", p.omegaZRadPerS, -4.0..4.0, "rad/s", accentColor, "slider_m36_w") { v ->
          viewModel.updatePseudoForces { it.copy(omegaZRadPerS = v) }
        }
        LabSliderRow("Angular α_z", p.alphaZRadPerS2, -2.5..2.5, "rad/s²", accentColor, "slider_m36_alpha") { v ->
          viewModel.updatePseudoForces { it.copy(alphaZRadPerS2 = v) }
        }
        LabSliderRow("Speed vₓ′", p.velXMPerS, -5.0..5.0, "m/s", accentColor, "slider_m36_vx") { v ->
          viewModel.updatePseudoForces { it.copy(velXMPerS = v) }
        }
      }

      MechanicsMode.VARIABLE_FORCES -> {
        val p = uiState.variableForceParams
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          VariableForceLaw.entries.forEach { law ->
            LabPresetChip(
              label = law.label,
              selected = p.law == law,
              onClick = { viewModel.updateVariableForce { it.copy(law = law) } },
              accentColor = accentColor,
              testTag = "chip_m37_${law.name.lowercase()}",
            )
          }
        }
        LabSliderRow("Mass m", p.massKg, 0.5..12.0, "kg", accentColor, "slider_m37_mass") { v ->
          viewModel.updateVariableForce { it.copy(massKg = v) }
        }
        LabSliderRow("Force Scale", p.forceScale, 2.0..50.0, "SI", accentColor, "slider_m37_scale") { v ->
          viewModel.updateVariableForce { it.copy(forceScale = v) }
        }
        LabSliderRow("Initial x₀", p.x0M, -2.5..3.5, "m", accentColor, "slider_m37_x0") { v ->
          viewModel.updateVariableForce { it.copy(x0M = v) }
        }
        LabSliderRow("Duration", p.durationS, 2.0..10.0, "s", accentColor, "slider_m37_dur") { v ->
          viewModel.updateVariableForce { it.copy(durationS = v) }
        }
      }

      MechanicsMode.DRAG_FORCES -> {
        val p = uiState.dragForcesParams
        DragLawSelector(p.law, accentColor, "m38") { law ->
          viewModel.updateDragForces { it.copy(law = law) }
        }
        LabSliderRow("Linear b", p.linearCoeffNsPerM, 0.1..5.0, "N·s/m", accentColor, "slider_m38_b") { v ->
          viewModel.updateDragForces { it.copy(linearCoeffNsPerM = v) }
        }
        LabSliderRow("Quadratic k", p.quadraticCoeffKgPerM, 0.01..0.5, "kg/m", accentColor, "slider_m38_k") { v ->
          viewModel.updateDragForces { it.copy(quadraticCoeffKgPerM = v) }
        }
        LabSliderRow("Probe Speed v", p.speedMPerS, 0.0..35.0, "m/s", accentColor, "slider_m38_v") { v ->
          viewModel.updateDragForces { it.copy(speedMPerS = v) }
        }
      }

      MechanicsMode.TERMINAL_VELOCITY -> {
        val p = uiState.terminalVelocityParams
        DragLawSelector(p.law, accentColor, "m39") { law ->
          viewModel.updateTerminalVelocity { it.copy(law = law) }
        }
        LabSliderRow("Mass m", p.massKg, 0.5..25.0, "kg", accentColor, "slider_m39_mass") { v ->
          viewModel.updateTerminalVelocity { it.copy(massKg = v) }
        }
        LabSliderRow("Linear b", p.linearCoeffNsPerM, 0.1..5.0, "N·s/m", accentColor, "slider_m39_b") { v ->
          viewModel.updateTerminalVelocity { it.copy(linearCoeffNsPerM = v) }
        }
        LabSliderRow("Quadratic k", p.quadraticCoeffKgPerM, 0.01..0.5, "kg/m", accentColor, "slider_m39_k") { v ->
          viewModel.updateTerminalVelocity { it.copy(quadraticCoeffKgPerM = v) }
        }
      }

      MechanicsMode.MOTION_UNDER_RESISTANCE -> {
        val p = uiState.resistanceMotionParams
        DragLawSelector(p.law, accentColor, "m40") { law ->
          viewModel.updateResistanceMotion { it.copy(law = law) }
        }
        DynamicsPresetStrip(
          presets = listOf(DynamicsPreset.DROP_FROM_REST, DynamicsPreset.FAST_LAUNCH),
          accentColor = accentColor,
          onSelect = { viewModel.applyDynamicsPreset(mode, it) },
        )
        LabSliderRow("Mass m", p.massKg, 0.5..25.0, "kg", accentColor, "slider_m40_mass") { v ->
          viewModel.updateResistanceMotion { it.copy(massKg = v) }
        }
        LabSliderRow("Linear b", p.linearCoeffNsPerM, 0.1..5.0, "N·s/m", accentColor, "slider_m40_b") { v ->
          viewModel.updateResistanceMotion { it.copy(linearCoeffNsPerM = v) }
        }
        LabSliderRow("Quadratic k", p.quadraticCoeffKgPerM, 0.01..0.5, "kg/m", accentColor, "slider_m40_k") { v ->
          viewModel.updateResistanceMotion { it.copy(quadraticCoeffKgPerM = v) }
        }
        LabSliderRow("Initial Down v₀", p.v0DownMPerS, 0.0..40.0, "m/s", accentColor, "slider_m40_v0") { v ->
          viewModel.updateResistanceMotion { it.copy(v0DownMPerS = v) }
        }
      }

      else -> Unit
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DragLawSelector(
  selected: DragLawMode,
  accentColor: Color,
  tagPrefix: String,
  onSelect: (DragLawMode) -> Unit,
) {
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
  ) {
    DragLawMode.entries.forEach { law ->
      LabPresetChip(
        label = if (law == DragLawMode.BOTH && tagPrefix == "m40") "Combined (b+k)" else law.label,
        selected = selected == law,
        onClick = { onSelect(law) },
        accentColor = accentColor,
        testTag = "chip_${tagPrefix}_law_${law.name.lowercase()}",
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DynamicsPresetStrip(
  presets: List<DynamicsPreset>,
  accentColor: Color,
  onSelect: (DynamicsPreset) -> Unit,
) {
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    modifier = Modifier.fillMaxWidth(),
  ) {
    presets.forEach { preset ->
      LabPresetChip(
        label = preset.label,
        selected = false,
        onClick = { onSelect(preset) },
        accentColor = accentColor,
        testTag = "dynamics_preset_${preset.name.lowercase()}",
      )
    }
  }
}

@Composable
private fun DynamicsToggleRow(
  label: String,
  checked: Boolean,
  testTag: String,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = LabTokens.spacing.minTouchTarget),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = LabTokens.typography.label,
      color = LabTokens.colors.textPrimary,
      modifier = Modifier.weight(1f),
    )
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}
