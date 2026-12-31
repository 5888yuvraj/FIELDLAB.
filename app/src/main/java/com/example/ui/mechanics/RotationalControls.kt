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
import com.example.physics.mechanics.InertiaShapePreset
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI

/**
 * Isolated inspector parameter controls for `M56–M58` and `M-D` Rotational Mechanics (`M59–M75`).
 * Reuses shared Precision Bench sliders and preset chips with `48.dp` minimum touch targets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RotationalControlsPanel(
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
      MechanicsMode.COLLISIONS_2D -> {
        val p = uiState.collision2DParams
        LabSliderRow("Mass m₁", p.m1Kg, 0.5..12.0, "kg", accentColor, "slider_m56_m1") { v ->
          viewModel.updateCollision2D { it.copy(m1Kg = v) }
        }
        LabSliderRow("Mass m₂", p.m2Kg, 0.5..12.0, "kg", accentColor, "slider_m56_m2") { v ->
          viewModel.updateCollision2D { it.copy(m2Kg = v) }
        }
        LabSliderRow("Approach v₁", p.v1SpeedMPerS, 1.0..10.0, "m/s", accentColor, "slider_m56_v1") { v ->
          viewModel.updateCollision2D { it.copy(v1SpeedMPerS = v) }
        }
        val maxB = (p.radius1M + p.radius2M - 0.08).coerceAtLeast(0.1)
        LabSliderRow("Impact param. b", p.impactParameterM, -maxB..maxB, "m", accentColor, "slider_m56_b") { v ->
          viewModel.updateCollision2D { it.copy(impactParameterM = v) }
        }
        LabSliderRow("Restitution e", p.restitution, 0.0..1.0, "", accentColor, "slider_m56_e") { v ->
          viewModel.updateCollision2D { it.copy(restitution = v) }
        }
      }

      MechanicsMode.EXPLOSIONS_RECOIL -> {
        val p = uiState.recoilParams
        LabSliderRow("Fragment m₁", p.m1Kg, 0.5..12.0, "kg", accentColor, "slider_m57_m1") { v ->
          viewModel.updateRecoil { it.copy(m1Kg = v) }
        }
        LabSliderRow("Fragment m₂", p.m2Kg, 0.5..12.0, "kg", accentColor, "slider_m57_m2") { v ->
          viewModel.updateRecoil { it.copy(m2Kg = v) }
        }
        LabSliderRow("Released Q", p.releasedEnergyJ, 0.0..100.0, "J", accentColor, "slider_m57_q") { v ->
          viewModel.updateRecoil { it.copy(releasedEnergyJ = v) }
        }
        LabSliderRow("Parent v_x", p.parentVxMPerS, -5.0..5.0, "m/s", accentColor, "slider_m57_vx") { v ->
          viewModel.updateRecoil { it.copy(parentVxMPerS = v) }
        }
        LabSliderRow("Split angle", p.angleDeg, -60.0..60.0, "deg", accentColor, "slider_m57_ang") { v ->
          viewModel.updateRecoil { it.copy(angleDeg = v) }
        }
      }

      MechanicsMode.CENTRE_OF_MASS -> {
        val p = uiState.centreOfMassParams
        RotChipRow {
          ComModePreset.entries.forEach { preset ->
            RotChip(preset.label, p.mode == preset, {
              viewModel.updateCentreOfMass { it.copy(mode = preset) }
            }, accentColor, "preset_m58_${preset.name.lowercase()}")
          }
        }
        LabSliderRow("Mass m₁", p.m1Kg, 0.5..12.0, "kg", accentColor, "slider_m58_m1") { v ->
          viewModel.updateCentreOfMass { it.copy(m1Kg = v) }
        }
        LabSliderRow("Position x₁", p.x1M, -3.5..3.5, "m", accentColor, "slider_m58_x1") { v ->
          viewModel.updateCentreOfMass { it.copy(x1M = v) }
        }
        LabSliderRow("Mass m₂", p.m2Kg, 0.5..12.0, "kg", accentColor, "slider_m58_m2") { v ->
          viewModel.updateCentreOfMass { it.copy(m2Kg = v) }
        }
        LabSliderRow("External F_x", p.extForceXN, -30.0..30.0, "N", accentColor, "slider_m58_fx") { v ->
          viewModel.updateCentreOfMass { it.copy(extForceXN = v) }
        }
      }

      MechanicsMode.ANGULAR_DISPLACEMENT,
      MechanicsMode.ANGULAR_VELOCITY,
      MechanicsMode.ANGULAR_ACCELERATION,
      -> {
        val p = when (mode) {
          MechanicsMode.ANGULAR_DISPLACEMENT -> uiState.angularDispParams
          MechanicsMode.ANGULAR_VELOCITY -> uiState.angularVelParams
          else -> uiState.angularAccelParams
        }
        val upd: ((AngularKinematicsParams) -> AngularKinematicsParams) -> Unit = when (mode) {
          MechanicsMode.ANGULAR_DISPLACEMENT -> viewModel::updateAngularDisp
          MechanicsMode.ANGULAR_VELOCITY -> viewModel::updateAngularVel
          else -> viewModel::updateAngularAccel
        }
        RotChipRow {
          AngularAccelProfile.entries.forEach { prof ->
            RotChip(prof.label, p.profile == prof, {
              upd { it.copy(profile = prof) }
            }, accentColor, "preset_${mode.curriculumId.lowercase()}_${prof.name.lowercase()}")
          }
        }
        LabSliderRow("Initial ω₀", p.initialOmegaRadPerS, -5.0..5.0, "rad/s", accentColor, "slider_ang_w0") { v ->
          upd { it.copy(initialOmegaRadPerS = v) }
        }
        LabSliderRow("Accel. α₀", p.alphaRadPerS2, -3.5..3.5, "rad/s²", accentColor, "slider_ang_a0") { v ->
          upd { it.copy(alphaRadPerS2 = v) }
        }
        LabSliderRow("Radius r", p.radiusM, 0.4..2.5, "m", accentColor, "slider_ang_r") { v ->
          upd { it.copy(radiusM = v) }
        }
        LabSliderRow("Duration", p.durationS, 1.5..10.0, "s", accentColor, "slider_ang_dur") { v ->
          upd { it.copy(durationS = v) }
        }
      }

      MechanicsMode.TORQUE -> {
        val p = uiState.torqueParams
        LabSliderRow("Lever arm r", p.leverArmM, 0.4..4.0, "m", accentColor, "slider_m62_r") { v ->
          viewModel.updateTorque { it.copy(leverArmM = v) }
        }
        LabSliderRow("Force F", p.forceN, 0.0..60.0, "N", accentColor, "slider_m62_f") { v ->
          viewModel.updateTorque { it.copy(forceN = v) }
        }
        LabSliderRow("Angle θ", p.angleDeg, 0.0..180.0, "deg", accentColor, "slider_m62_ang") { v ->
          viewModel.updateTorque { it.copy(angleDeg = v) }
        }
        RotToggleRow("Show angular impulse", p.showImpulse, "toggle_m62_impulse") { v ->
          viewModel.updateTorque { it.copy(showImpulse = v) }
        }
        if (p.showImpulse) {
          LabSliderRow("Impulse Δt", p.impulseDurationS, 0.1..3.0, "s", accentColor, "slider_m62_dt") { v ->
            viewModel.updateTorque { it.copy(impulseDurationS = v) }
          }
        }
      }

      MechanicsMode.MOMENT_OF_INERTIA,
      MechanicsMode.RADIUS_OF_GYRATION,
      -> {
        val p = if (mode == MechanicsMode.MOMENT_OF_INERTIA) uiState.inertiaParams else uiState.gyrationParams
        val upd: ((InertiaLabParams) -> InertiaLabParams) -> Unit =
          if (mode == MechanicsMode.MOMENT_OF_INERTIA) viewModel::updateInertia else viewModel::updateGyration
        RotChipRow {
          InertiaShapePreset.entries.forEach { preset ->
            RotChip(preset.label, p.preset == preset, {
              upd { it.copy(preset = preset) }
            }, accentColor, "preset_inertia_${preset.name.lowercase()}")
          }
        }
        LabSliderRow("Mass M", p.massKg, 0.5..20.0, "kg", accentColor, "slider_inertia_m") { v ->
          upd { it.copy(massKg = v) }
        }
        if (p.preset != InertiaShapePreset.THIN_ROD && p.preset != InertiaShapePreset.SOLID_BOX && p.preset != InertiaShapePreset.THIN_PLATE) {
          LabSliderRow("Radius R", p.radiusM, 0.2..2.0, "m", accentColor, "slider_inertia_r") { v ->
            upd { it.copy(radiusM = v) }
          }
        }
        if (p.preset == InertiaShapePreset.ANNULAR_CYLINDER) {
          LabSliderRow("Inner R₁", p.innerRadiusM, 0.0..(p.radiusM - 0.08).coerceAtLeast(0.05), "m", accentColor, "slider_inertia_r1") { v ->
            upd { it.copy(innerRadiusM = v) }
          }
        }
        if (p.preset == InertiaShapePreset.THIN_ROD || p.preset == InertiaShapePreset.SOLID_CYLINDER || p.preset == InertiaShapePreset.SOLID_BOX || p.preset == InertiaShapePreset.THIN_PLATE) {
          LabSliderRow("Length L", p.lengthM, 0.3..3.5, "m", accentColor, "slider_inertia_l") { v ->
            upd { it.copy(lengthM = v) }
          }
        }
      }

      MechanicsMode.ANGULAR_MOMENTUM -> {
        val p = uiState.angularMomentumParams
        RotChipRow {
          AngularMomentumSource.entries.forEach { src ->
            RotChip(src.label, p.source == src, {
              viewModel.updateAngularMomentum { it.copy(source = src) }
            }, accentColor, "preset_m65_${src.name.lowercase()}")
          }
        }
        LabSliderRow("Mass M", p.massKg, 0.5..15.0, "kg", accentColor, "slider_m65_m") { v ->
          viewModel.updateAngularMomentum { it.copy(massKg = v) }
        }
        LabSliderRow("Radius r", p.radiusM, 0.3..3.2, "m", accentColor, "slider_m65_r") { v ->
          viewModel.updateAngularMomentum { it.copy(radiusM = v) }
        }
        if (p.source == AngularMomentumSource.PARTICLE_PAIR) {
          LabSliderRow("Speed |v|", p.speedMPerS, 0.5..9.0, "m/s", accentColor, "slider_m65_v") { v ->
            viewModel.updateAngularMomentum { it.copy(speedMPerS = v) }
          }
          LabSliderRow("Angle θ", p.angleDeg, 0.0..180.0, "deg", accentColor, "slider_m65_ang") { v ->
            viewModel.updateAngularMomentum { it.copy(angleDeg = v) }
          }
        } else {
          LabSliderRow("Spin ω_z", p.omegaZRadPerS, -9.0..9.0, "rad/s", accentColor, "slider_m65_wz") { v ->
            viewModel.updateAngularMomentum { it.copy(omegaZRadPerS = v) }
          }
        }
      }

      MechanicsMode.CONSERVATION_ANGULAR_MOMENTUM -> {
        val p = uiState.angularConservationParams
        LabSliderRow("Body Mass", p.massKg, 1.0..12.0, "kg", accentColor, "slider_m66_m") { v ->
          viewModel.updateAngularConservation { it.copy(massKg = v) }
        }
        LabSliderRow("Initial ω_x", p.omegaX, -3.5..3.5, "rad/s", accentColor, "slider_m66_wx") { v ->
          viewModel.updateAngularConservation { it.copy(omegaX = v) }
        }
        LabSliderRow("Initial ω_y", p.omegaY, -3.5..3.5, "rad/s", accentColor, "slider_m66_wy") { v ->
          viewModel.updateAngularConservation { it.copy(omegaY = v) }
        }
        LabSliderRow("Initial ω_z", p.omegaZ, -3.5..3.5, "rad/s", accentColor, "slider_m66_wz") { v ->
          viewModel.updateAngularConservation { it.copy(omegaZ = v) }
        }
      }

      MechanicsMode.ROTATIONAL_KINETIC_ENERGY -> {
        val p = uiState.rotationalEnergyParams
        RotChipRow {
          listOf(InertiaShapePreset.SOLID_SPHERE, InertiaShapePreset.SOLID_CYLINDER, InertiaShapePreset.HOLLOW_CYLINDER_HOOP).forEach { preset ->
            RotChip(preset.label, p.preset == preset, {
              viewModel.updateRotationalEnergy { it.copy(preset = preset) }
            }, accentColor, "preset_m67_${preset.name.lowercase()}")
          }
        }
        LabSliderRow("Mass M", p.massKg, 0.5..15.0, "kg", accentColor, "slider_m67_m") { v ->
          viewModel.updateRotationalEnergy { it.copy(massKg = v) }
        }
        LabSliderRow("Spin ω", p.omegaRadPerS, 0.0..14.0, "rad/s", accentColor, "slider_m67_w") { v ->
          viewModel.updateRotationalEnergy { it.copy(omegaRadPerS = v) }
        }
        RotToggleRow("Include translation", p.includeTranslation, "toggle_m67_trans") { v ->
          viewModel.updateRotationalEnergy { it.copy(includeTranslation = v) }
        }
        if (p.includeTranslation) {
          LabSliderRow("COM Speed v", p.comSpeedMPerS, 0.0..10.0, "m/s", accentColor, "slider_m67_v") { v ->
            viewModel.updateRotationalEnergy { it.copy(comSpeedMPerS = v) }
          }
        }
      }

      MechanicsMode.ROTATIONAL_WORK_POWER -> {
        val p = uiState.rotationalWorkPowerParams
        RotChipRow {
          RotationalWorkMode.entries.forEach { m ->
            RotChip(m.label, p.mode == m, {
              viewModel.updateRotationalWorkPower { it.copy(mode = m) }
            }, accentColor, "preset_m68_${m.name.lowercase()}")
          }
        }
        LabSliderRow("Peak τ₀", p.torqueNm, -24.0..24.0, "N·m", accentColor, "slider_m68_t") { v ->
          viewModel.updateRotationalWorkPower { it.copy(torqueNm = v) }
        }
        LabSliderRow("Sweep Δθ", p.deltaThetaRad, 0.3..(2.0 * PI), "rad", accentColor, "slider_m68_th") { v ->
          viewModel.updateRotationalWorkPower { it.copy(deltaThetaRad = v) }
        }
        LabSliderRow("Angular ω", p.omegaRadPerS, -10.0..10.0, "rad/s", accentColor, "slider_m68_w") { v ->
          viewModel.updateRotationalWorkPower { it.copy(omegaRadPerS = v) }
        }
      }

      MechanicsMode.ROLLING_WITHOUT_SLIPPING -> {
        val p = uiState.rollingInclineParams
        RotChipRow {
          RollingShapeOption.entries.forEach { sh ->
            RotChip(sh.label, p.shape == sh, {
              viewModel.updateRollingIncline { it.copy(shape = sh) }
            }, accentColor, "preset_m69_${sh.name.lowercase()}")
          }
        }
        LabSliderRow("Incline θ", p.angleDeg, 5.0..55.0, "deg", accentColor, "slider_m69_ang") { v ->
          viewModel.updateRollingIncline { it.copy(angleDeg = v) }
        }
        LabSliderRow("Static μ_s", p.muStatic, 0.05..0.9, "", accentColor, "slider_m69_mu") { v ->
          viewModel.updateRollingIncline { it.copy(muStatic = v) }
        }
        LabSliderRow("Distance s", p.travelDistanceM, 1.0..8.0, "m", accentColor, "slider_m69_s") { v ->
          viewModel.updateRollingIncline { it.copy(travelDistanceM = v) }
        }
      }

      MechanicsMode.ROLLING_WITH_SLIPPING -> {
        val p = uiState.rollingSlipParams
        RotChipRow {
          RollingSlipMode.entries.forEach { m ->
            RotChip(m.label, p.mode == m, {
              viewModel.updateRollingSlip { it.copy(mode = m) }
            }, accentColor, "preset_m70_${m.name.lowercase()}")
          }
        }
        LabSliderRow("Kinetic μ_k", p.muKinetic, 0.03..p.muStatic.coerceAtLeast(0.05), "", accentColor, "slider_m70_muk") { v ->
          viewModel.updateRollingSlip { it.copy(muKinetic = v) }
        }
        if (p.mode == RollingSlipMode.INCLINE) {
          LabSliderRow("Static μ_s", p.muStatic, 0.05..0.8, "", accentColor, "slider_m70_mus") { v ->
            viewModel.updateRollingSlip { it.copy(muStatic = v) }
          }
          LabSliderRow("Incline θ", p.angleDeg, 8.0..55.0, "deg", accentColor, "slider_m70_ang") { v ->
            viewModel.updateRollingSlip { it.copy(angleDeg = v) }
          }
        } else {
          LabSliderRow("Launch v₀", p.v0MPerS, 1.0..10.0, "m/s", accentColor, "slider_m70_v0") { v ->
            viewModel.updateRollingSlip { it.copy(v0MPerS = v) }
          }
          LabSliderRow("Spin ω₀", p.omega0RadPerS, -6.0..6.0, "rad/s", accentColor, "slider_m70_w0") { v ->
            viewModel.updateRollingSlip { it.copy(omega0RadPerS = v) }
          }
        }
      }

      MechanicsMode.ROTATIONAL_EQUILIBRIUM -> {
        val p = uiState.equilibriumParams
        RotChipRow {
          EquilibriumViewMode.entries.forEach { m ->
            RotChip(m.label, p.mode == m, {
              viewModel.updateEquilibrium { it.copy(mode = m) }
            }, accentColor, "preset_m71_${m.name.lowercase()}")
          }
        }
        if (p.mode == EquilibriumViewMode.BEAM) {
          LabSliderRow("Load 1 Pos.", p.load1PosM, 0.3..(p.beamLengthM - 0.3), "m", accentColor, "slider_m71_x1") { v ->
            viewModel.updateEquilibrium { it.copy(load1PosM = v) }
          }
          LabSliderRow("Load 1", p.load1N, 0.0..240.0, "N", accentColor, "slider_m71_f1") { v ->
            viewModel.updateEquilibrium { it.copy(load1N = v) }
          }
          LabSliderRow("Load 2", p.load2N, 0.0..240.0, "N", accentColor, "slider_m71_f2") { v ->
            viewModel.updateEquilibrium { it.copy(load2N = v) }
          }
        } else {
          LabSliderRow("Left Force", p.leftForceN, 0.0..100.0, "N", accentColor, "slider_m71_lf") { v ->
            viewModel.updateEquilibrium { it.copy(leftForceN = v) }
          }
          LabSliderRow("Right Force", p.rightForceN, 0.0..100.0, "N", accentColor, "slider_m71_rf") { v ->
            viewModel.updateEquilibrium { it.copy(rightForceN = v) }
          }
        }
      }

      MechanicsMode.PARALLEL_AXIS_THEOREM -> {
        val p = uiState.parallelAxisParams
        RotChipRow {
          listOf(InertiaShapePreset.THIN_ROD, InertiaShapePreset.SOLID_CYLINDER, InertiaShapePreset.SOLID_SPHERE).forEach { preset ->
            RotChip(preset.label, p.preset == preset, {
              viewModel.updateParallelAxis { it.copy(preset = preset) }
            }, accentColor, "preset_m72_${preset.name.lowercase()}")
          }
        }
        LabSliderRow("Mass M", p.massKg, 0.5..15.0, "kg", accentColor, "slider_m72_m") { v ->
          viewModel.updateParallelAxis { it.copy(massKg = v) }
        }
        LabSliderRow("Shift d_x", p.shiftXM, -1.8..1.8, "m", accentColor, "slider_m72_dx") { v ->
          viewModel.updateParallelAxis { it.copy(shiftXM = v) }
        }
        LabSliderRow("Shift d_y", p.shiftYM, -1.8..1.8, "m", accentColor, "slider_m72_dy") { v ->
          viewModel.updateParallelAxis { it.copy(shiftYM = v) }
        }
      }

      MechanicsMode.PERPENDICULAR_AXIS_THEOREM -> {
        val p = uiState.perpendicularAxisParams
        RotChipRow {
          listOf(InertiaShapePreset.THIN_DISK, InertiaShapePreset.THIN_PLATE, InertiaShapePreset.HOLLOW_CYLINDER_HOOP).forEach { preset ->
            RotChip(preset.label, p.preset == preset, {
              viewModel.updatePerpendicularAxis { it.copy(preset = preset) }
            }, accentColor, "preset_m73_${preset.name.lowercase()}")
          }
        }
        LabSliderRow("Mass M", p.massKg, 0.5..15.0, "kg", accentColor, "slider_m73_m") { v ->
          viewModel.updatePerpendicularAxis { it.copy(massKg = v) }
        }
        if (p.preset == InertiaShapePreset.THIN_PLATE) {
          LabSliderRow("Length L_x", p.lengthM, 0.4..2.8, "m", accentColor, "slider_m73_lx") { v ->
            viewModel.updatePerpendicularAxis { it.copy(lengthM = v) }
          }
          LabSliderRow("Width L_y", p.widthM, 0.4..2.8, "m", accentColor, "slider_m73_ly") { v ->
            viewModel.updatePerpendicularAxis { it.copy(widthM = v) }
          }
        } else {
          LabSliderRow("Radius R", p.radiusM, 0.2..1.8, "m", accentColor, "slider_m73_r") { v ->
            viewModel.updatePerpendicularAxis { it.copy(radiusM = v) }
          }
        }
      }

      MechanicsMode.GYROSCOPIC_MOTION -> {
        val p = uiState.gyroscopeParams
        LabSliderRow("Spin rate ω_s", p.spinRateRadPerS, 4.0..150.0, "rad/s", accentColor, "slider_m74_ws") { v ->
          viewModel.updateGyroscope { it.copy(spinRateRadPerS = v) }
        }
        LabSliderRow("Torque τ", p.torqueNm, 0.0..6.0, "N·m", accentColor, "slider_m74_tau") { v ->
          viewModel.updateGyroscope { it.copy(torqueNm = v) }
        }
        LabSliderRow("Spin I_s", p.spinInertiaKgM2, 0.02..0.25, "kg·m²", accentColor, "slider_m74_is") { v ->
          viewModel.updateGyroscope { it.copy(spinInertiaKgM2 = v) }
        }
      }

      MechanicsMode.PRECESSION_NUTATION -> {
        val p = uiState.symmetricTopParams
        LabSliderRow("Initial tilt θ", p.initialThetaDeg, 12.0..115.0, "deg", accentColor, "slider_m75_th") { v ->
          viewModel.updateSymmetricTop { it.copy(initialThetaDeg = v) }
        }
        LabSliderRow("Spin ω₃", p.initialSpinOmega3, 15.0..120.0, "rad/s", accentColor, "slider_m75_w3") { v ->
          viewModel.updateSymmetricTop { it.copy(initialSpinOmega3 = v) }
        }
        LabSliderRow("Initial φ̇", p.initialPhiDot, -3.0..3.0, "rad/s", accentColor, "slider_m75_phid") { v ->
          viewModel.updateSymmetricTop { it.copy(initialPhiDot = v) }
        }
      }

      else -> Unit
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RotChipRow(content: @Composable () -> Unit) {
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    modifier = Modifier.fillMaxWidth(),
  ) {
    content()
  }
}

@Composable
private fun RotChip(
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

@Composable
private fun RotToggleRow(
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
