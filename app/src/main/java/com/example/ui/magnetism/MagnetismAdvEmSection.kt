package com.example.ui.magnetism

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.example.physics.electromagnetism.CurrentFieldsAndInductionFacade
import com.example.physics.electromagnetism.EmDevicesAndMaxwellWavesFacade
import com.example.physics.electromagnetism.EmResult
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.electrostatics.ElectroSliderRow
import com.example.ui.electrostatics.drawBarPair
import com.example.ui.electrostatics.drawCurvePlot

private fun fmt(p: String, v: Double): String = if (v.isFinite()) p.format(v) else "—"
private fun sci(v: Double): String = if (v.isFinite()) "%.2e".format(v) else "—"

internal fun isAdvEmMode(mode: MagnetismMode): Boolean =
  mode.group == MagnetismGroup.CURRENTS_POTENTIALS ||
    mode.group == MagnetismGroup.INDUCTION ||
    mode.group == MagnetismGroup.DEVICES

internal fun metricsForAdv(mode: MagnetismMode, s: MagnetismUiState): Pair<List<MagnetismMetric>, String> {
  val a = s.adv
  if (!isAdvEmMode(mode)) return metricsForMaxwell(mode, s)
  return when (mode) {
    MagnetismMode.BIOT_SAVART_LAW, MagnetismMode.MAGNETIC_FIELD_STRAIGHT_WIRE ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateStraightWire(a.currentA, a.wireLenM, a.probeRCm, a.muR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("B_finite", fmt("%.3f", r.value.bFiniteMt), "mT"),
          MagnetismMetric("B_infinite", fmt("%.3f", r.value.bInfiniteMt), "mT"),
          MagnetismMetric("Ratio", fmt("%.3f", r.value.ratioToInfinite)),
        ) to "Biot–Savart finite segment converges to μ₀I/(2πr) as L ≫ r"
      }
    MagnetismMode.AMPERE_CIRCUITAL_LAW ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateAmpereCylinder(a.currentA, a.wireRadCm, a.probeRCm, a.muR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("B(r)", fmt("%.3f", r.value.bAtProbeMt), "mT"),
          MagnetismMetric("I_enc", fmt("%.2f", r.value.enclosedCurrentA), "A"),
          MagnetismMetric("∮B·dl", sci(r.value.circulationTm), "T·m"),
        ) to (if (r.value.isInsideWire) "Inside wire (B ∝ r)" else "Outside wire (B ∝ 1/r)")
      }
    MagnetismMode.MAGNETIC_FIELD_CIRCULAR_LOOP, MagnetismMode.MAGNETIC_FIELD_LOOP_AXIS ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateCircularLoop(a.currentA, a.loopRadCm, if (mode == MagnetismMode.MAGNETIC_FIELD_CIRCULAR_LOOP) 0.0 else a.zCm, a.turns.coerceAtMost(50), a.muR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("B_center", fmt("%.2f", r.value.bCenterMt), "mT"),
          MagnetismMetric("B(z)", fmt("%.2f", r.value.bOnAxisMt), "mT"),
          MagnetismMetric("z", fmt("%.1f", a.zCm), "cm"),
        ) to "On-axis field peaks at loop center z = 0"
      }
    MagnetismMode.MAGNETIC_FIELD_SOLENOID ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateSolenoid(a.turns, a.currentA, a.solLenCm, a.loopRadCm, a.zCm, a.muR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("B_ideal", fmt("%.2f", r.value.bIdealMt), "mT"),
          MagnetismMetric("B_center", fmt("%.2f", r.value.bFiniteCenterMt), "mT"),
          MagnetismMetric("B(z)", fmt("%.2f", r.value.bFiniteAtZMt), "mT"),
        ) to "Finite solenoid end-effect reduces B to ~half near openings"
      }
    MagnetismMode.MAGNETIC_FIELD_TOROID ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateToroid(a.turns, a.currentA, a.loopRadCm, a.toroidOuterCm.coerceAtLeast(a.loopRadCm + 1.0), a.muR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("B_inner", fmt("%.2f", r.value.bInnerMt), "mT"),
          MagnetismMetric("B_mean", fmt("%.2f", r.value.bMeanMt), "mT"),
          MagnetismMetric("B_outer", fmt("%.2f", r.value.bOuterMt), "mT"),
        ) to "Field is confined to the toroidal core and varies as 1/r"
      }
    MagnetismMode.MAGNETIC_FIELD_CURRENT_DISTRIBUTIONS ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateSquareLoop(a.currentA, a.sqLoopSideCm, a.sqLoopZCm, a.muR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Sq Loop B₀", fmt("%.3f", r.value.bCenterMt), "mT"),
          MagnetismMetric("B_z(z)", fmt("%.3f", r.value.bAtZMt), "mT"),
          MagnetismMetric("Side d / z", "${fmt("%.1f", a.sqLoopSideCm)} / ${fmt("%.1f", a.sqLoopZCm)}", "cm"),
        ) to "4-segment square loop Biot–Savart integration along axial coordinate z"
      }
    MagnetismMode.SUPERPOSITION_MAGNETIC_FIELDS ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateSuperposition(a.currentA, a.current2A, a.wireSepCm, a.probeXCm, a.muR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("B_net", fmt("%.3f", r.value.bNetMt), "mT"),
          MagnetismMetric("B₁ / B₂", "${fmt("%.2f", r.value.bWire1Mt)} / ${fmt("%.2f", r.value.bWire2Mt)}", "mT"),
          MagnetismMetric("Sep d / x", "${fmt("%.1f", a.wireSepCm)} / ${fmt("%.1f", a.probeXCm)}", "cm"),
        ) to "Linear vector superposition B_net = B₁ + B₂ of two parallel wires"
      }
    MagnetismMode.MAGNETIC_VECTOR_POTENTIAL ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateMagneticPotentials(a.currentA, a.probeRCm, a.zCm, s.momentAM2, a.muR, a.aRefRadiusM)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("A_z(r)", fmt("%.2f", r.value.vectorPotentialAzUtM), "μT·m"),
          MagnetismMetric("|A_dip|", fmt("%.3f", r.value.dipoleAMagUtM), "μT·m"),
          MagnetismMetric("Ref r₀", fmt("%.2f", r.value.rRefM), "m"),
        ) to "A_z(r) = (μI/2π) ln(r₀/r); gauge zero sits at r = r₀"
      }
    MagnetismMode.MAGNETIC_SCALAR_POTENTIAL ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateMagneticPotentials(a.currentA, a.loopRadCm, a.zCm, s.momentAM2, a.muR, a.aRefRadiusM)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Φ_m(z)", fmt("%.3f", r.value.scalarPotentialA), "A"),
          MagnetismMetric("Ω(z)", fmt("%.3f", r.value.solidAngleSr), "sr"),
          MagnetismMetric("Loop R / z", "${fmt("%.1f", a.loopRadCm)} / ${fmt("%.1f", a.zCm)}", "cm"),
        ) to "Φ_m = IΩ/(4π) plotted symmetrically against axial position z"
      }
    MagnetismMode.ELECTROMAGNETIC_INDUCTION, MagnetismMode.FARADAYS_LAW, MagnetismMode.LENZS_LAW ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateFaradayLenz(a.turns.coerceAtMost(100), a.bMt, a.areaCm2, a.freqHz, a.timeMs * 1e-3)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Φ_B", fmt("%.3f", r.value.fluxMwb), "mWb"),
          MagnetismMetric("ε = −N dΦ/dt", fmt("%.2f", r.value.inducedEmfV), "V"),
          MagnetismMetric("Lenz Sign", if (r.value.opposesChange) "Opposing" else "Aligned"),
        ) to "Negative sign enforces conservation of energy (Lenz's law)"
      }
    MagnetismMode.MOTIONAL_EMF ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(a.bMt, a.speedMps, a.railLenCm, a.rOhm, a.dBdtTPerS, a.loopRadCm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("ε = B L v", fmt("%.3f", r.value.motionalEmfV), "V"),
          MagnetismMetric("I_rail", fmt("%.3f", r.value.railCurrentA), "A"),
          MagnetismMetric("F_drag", fmt("%.4f", r.value.magneticDragN), "N"),
          MagnetismMetric("Rail L", fmt("%.1f", a.railLenCm), "cm"),
        ) to "Sliding bar motional EMF scales linearly with velocity v and rail length L"
      }
    MagnetismMode.INDUCED_ELECTRIC_FIELDS ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(a.bMt, a.speedMps, a.railLenCm, a.rOhm, a.dBdtTPerS, a.loopRadCm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("E_ind(r)", fmt("%.4f", r.value.inducedEFieldVPerM), "V/m"),
          MagnetismMetric("dB/dt", fmt("%.1f", a.dBdtTPerS), "T/s"),
          MagnetismMetric("Radius r", fmt("%.1f", a.loopRadCm), "cm"),
        ) to "Non-conservative circulating E_ind = −(r/2) dB/dt inside changing B"
      }
    MagnetismMode.EDDY_CURRENTS, MagnetismMode.ELECTROMAGNETIC_BRAKING ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateEddyBraking(a.bMt, a.speedMps, a.plateThicknessMm, a.areaCm2, a.massKg, a.plateSigmaMsPerM)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("F_drag", fmt("%.3f", r.value.brake.brakingForceN), "N"),
          MagnetismMetric("Power", fmt("%.3f", r.value.brake.inducedPowerW), "W"),
          MagnetismMetric("τ_stop", fmt("%.2f", r.value.tauS), "s"),
          MagnetismMetric("t / σ", "${fmt("%.1f", a.plateThicknessMm)} mm / ${fmt("%.0f", a.plateSigmaMsPerM)} MS/m"),
        ) to "Linear eddy damping F ∝ σtAB²v produces exponential coast-down"
      }
    MagnetismMode.SELF_INDUCTANCE ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(a.turns, a.areaCm2, a.solLenCm, a.currentA, a.couplingK, a.muR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("L_solenoid", fmt("%.3f", r.value.lSolenoidMh), "mH"),
          MagnetismMetric("L_coax", fmt("%.2f", r.value.lCoaxUh), "μH"),
          MagnetismMetric("L_toroid", fmt("%.3f", r.value.lToroidMh), "mH"),
        ) to "Solenoid inductance scales quadratically with turns: L = μ₀μ_r N² A / l"
      }
    MagnetismMode.MUTUAL_INDUCTANCE ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(a.turns, a.areaCm2, a.solLenCm, a.currentA, a.couplingK, a.muR, turns2 = a.coil2Turns)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("L₁ / L₂", "${fmt("%.2f", r.value.lSolenoidMh)} / ${fmt("%.2f", r.value.lSecondaryMh)}", "mH"),
          MagnetismMetric("M = k√(L₁L₂)", fmt("%.3f", r.value.mutualMh), "mH"),
          MagnetismMetric("M_max (k=1)", fmt("%.3f", r.value.maxMutualMh), "mH"),
        ) to "Independent coils N₁=${a.turns}, N₂=${a.coil2Turns}; bounded by |M| ≤ √(L₁L₂)"
      }
    MagnetismMode.ENERGY_STORED_MAGNETIC ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(a.turns, a.areaCm2, a.solLenCm, a.currentA, a.couplingK, a.muR)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("U_B = ½LI²", fmt("%.4f", r.value.storedEnergyJ), "J"),
          MagnetismMetric("L_solenoid", fmt("%.3f", r.value.lSolenoidMh), "mH"),
          MagnetismMetric("Current I", fmt("%.2f", a.currentA), "A"),
        ) to "Total circuit magnetic energy stored in solenoid inductance"
      }
    MagnetismMode.MAGNETIC_ENERGY_DENSITY ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(a.turns, a.areaCm2, a.solLenCm, a.currentA, a.couplingK, a.muR, bFieldOverrideT = a.energyBFieldT)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("u_B = B²/(2μ)", sci(r.value.energyDensityJPerM3), "J/m³"),
          MagnetismMetric("Field B", fmt("%.3f", r.value.bFieldT), "T"),
          MagnetismMetric("Rel. μ_r", fmt("%.1f", a.muR)),
        ) to "Local field energy density u_B (J/m³), distinct from total coil energy U_B (J)"
      }
    MagnetismMode.RL_CIRCUIT_INDUCTION ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateRlInduction(a.rOhm, a.lMh, a.supplyV)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("τ = L/R", fmt("%.1f", r.value.tauMs), "ms"),
          MagnetismMetric("I_steady", fmt("%.2f", r.value.iSteadyA), "A"),
          MagnetismMetric("I(τ) (63%)", fmt("%.2f", r.value.iAtTauA), "A"),
        ) to "Reuses CircuitAnalysisEngine.rlStepResponse"
      }
    MagnetismMode.GENERATORS_ALTERNATORS ->
      when (val r = CurrentFieldsAndInductionFacade.evaluateGenerator(a.turns.coerceAtMost(200), a.bMt, a.areaCm2, a.rpm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("ε_peak", fmt("%.2f", r.value.peakEmfV), "V"),
          MagnetismMetric("ε_RMS", fmt("%.2f", r.value.rmsEmfV), "V"),
          MagnetismMetric("f", fmt("%.1f", r.value.freqHz), "Hz"),
        ) to "Rotating coil in uniform B: ε(t) = NBAω sin(ωt)"
      }
    MagnetismMode.ELECTROMAGNETS ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateElectromagnetGap(a.turns, a.currentA, a.areaCm2, a.gapMm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("B_gap", fmt("%.2f", r.value.gapFieldT), "T"),
          MagnetismMetric("Force", fmt("%.1f", r.value.actuator.attractiveForceN), "N"),
          MagnetismMetric("Pressure", fmt("%.1f", r.value.actuator.magneticPressurePa * 1e-3), "kPa"),
        ) to "Static air-gap force F = B²A/(2μ₀) capped at soft-iron saturation (~2.2 T)"
      }
    MagnetismMode.SOLENOID_DEVICES ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateSolenoidPlunger(a.turns, a.currentA, a.areaCm2, a.gapMm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("F_plunger", fmt("%.1f", r.value.actuator.attractiveForceN), "N"),
          MagnetismMetric("L(g)", fmt("%.2f", r.value.inductanceMh), "mH"),
          MagnetismMetric("B_gap", fmt("%.2f", r.value.gapFieldT), "T"),
          MagnetismMetric("U_mag", fmt("%.3f", r.value.storedEnergyJ), "J"),
        ) to "Plunger stroke model with core + gap reluctance ℛ(g) and saturation cap (2.2 T)"
      }
    MagnetismMode.ELECTROMAGNETIC_ACTUATORS ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateDynamicActuator(a.turns, a.currentA, a.areaCm2, a.gapMm, a.massKg, a.actuatorSpringK, a.actuatorStrokeMm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("F_start", fmt("%.1f", r.value.staticForceN), "N"),
          MagnetismMetric("Final x / s_max", "${fmt("%.2f", r.value.finalDispMm)} / ${fmt("%.2f", r.value.effectiveStrokeMm)}", "mm"),
          MagnetismMetric("Close time", r.value.closureTimeMs?.let { fmt("%.2f ms", it) } ?: ">25 ms"),
          MagnetismMetric("v_min", fmt("%.3f", r.value.minVelocityMps), "m/s"),
        ) to "1-DOF damped stroke dynamics (omits inductance/back-EMF lag and hysteresis)"
      }
    MagnetismMode.RELAYS ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateRelay(a.supplyV, a.rOhm, a.turns, a.springN, a.relayContactClosed)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("I_coil", fmt("%.2f", r.value.coilCurrentA), "A"),
          MagnetismMetric("I_pull / drop", "${fmt("%.2f", r.value.pullInCurrentA)} / ${fmt("%.2f", r.value.releaseCurrentA)}", "A"),
          MagnetismMetric("State", r.value.contactState),
        ) to "Reluctance-based open/closed air-gap hysteresis (latched across deadband)"
      }
    MagnetismMode.AC_MOTORS ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateSynchronousMotor(a.supplyV.coerceAtLeast(10.0), a.syncExcitationV, a.syncReactanceOhm, a.freqHz.coerceAtLeast(10.0), a.poles, a.syncLoadAngleDeg)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("n_sync", fmt("%.0f", r.value.syncRpm), "RPM"),
          MagnetismMetric("τ(δ)", fmt("%.2f", r.value.torqueNm), "N·m"),
          MagnetismMetric("τ_pullout", fmt("%.2f", r.value.pullOutTorqueNm), "N·m"),
          MagnetismMetric("Status", if (r.value.inSynchronism) "Locked (δ≤90°)" else "Lost sync"),
        ) to "Cylindrical-rotor AC synchronous motor (lossless steady-state; no saliency/dampers)"
      }
    MagnetismMode.ELECTRIC_MOTORS, MagnetismMode.DC_MOTORS, MagnetismMode.INDUCTION_MOTORS -> {
      val ind = when (mode) {
        MagnetismMode.DC_MOTORS -> false
        MagnetismMode.INDUCTION_MOTORS -> true
        else -> a.isInductionMotor
      }
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateMotor(a.supplyV, a.rOhm.coerceAtMost(5.0), 0.15, a.rpm, a.freqHz.coerceAtLeast(10.0), a.poles, ind)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Torque", fmt("%.2f", r.value.torqueNm), "N·m"),
          MagnetismMetric("P_mech", fmt("%.1f", r.value.mechanicalPowerW), "W"),
          MagnetismMetric(if (ind) "Slip s" else "Back-EMF", if (ind) fmt("%.3f", r.value.slip) else fmt("%.1f V", r.value.backEmfV)),
          MagnetismMetric("Eff", fmt("%.0f", r.value.efficiencyPct), "%"),
        ) to (if (ind) "3-phase Thevenin induction motor (n_sync = ${fmt("%.0f", r.value.syncRpm)} RPM, X₁=X₂')" else "Brushed DC motor linear torque–speed curve")
      }
    }
    MagnetismMode.TRANSFORMERS, MagnetismMode.STEP_UP_DOWN_TRANSFORMERS ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateTransformer(a.nPrimary, a.nSecondary, a.supplyV, a.rOhm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("Type", r.value.kind),
          MagnetismMetric("V₂ / I₂", "${fmt("%.1f", r.value.vSecondaryV)} V / ${fmt("%.2f", r.value.iSecondaryA)} A"),
          MagnetismMetric("Z_reflected", fmt("%.1f", r.value.zReflectedOhm), "Ω"),
        ) to "Ideal transformer reusing CircuitAnalysisEngine.idealTransformer"
      }
    MagnetismMode.MAGNETIC_LEVITATION ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateMaglevAndBearing(a.massKg, a.bGapT, a.areaCm2, a.gapMm, a.maglevGainK)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("F_mag / mg", "${fmt("%.1f", r.value.magneticForceN)} / ${fmt("%.1f", r.value.weightN)}", "N"),
          MagnetismMetric("k_pass / k_eff", "${fmt("%.0f", r.value.kPassiveNPerMm)} / ${fmt("%.0f", r.value.stiffnessNPerMm)}", "N/mm"),
          MagnetismMetric("Hover", if (r.value.stableHover) "Stable" else "Adjust K/B"),
        ) to "1-DOF vertical suspension (no lateral/yaw dynamics or thermal limits)"
      }
    MagnetismMode.MAGNETIC_BEARINGS ->
      when (val r = EmDevicesAndMaxwellWavesFacade.evaluateMagneticBearing(a.massKg, a.bGapT, a.areaCm2, a.gapMm, a.bearingOffsetMm, a.maglevGainK, a.bearingRpm)) {
        is EmResult.Err -> listOf(MagnetismMetric("Status", "Invalid")) to "Out of range"
        is EmResult.Ok -> listOf(
          MagnetismMetric("k_eff (K=${fmt("%.0f", a.maglevGainK)})", fmt("%.1f", r.value.kEffectiveNPerMm), "N/mm"),
          MagnetismMetric("F_active(x)", fmt("%.2f", r.value.fActiveNetN), "N"),
          MagnetismMetric("F_unbalance", fmt("%.3f", r.value.unbalanceForceN), "N"),
          MagnetismMetric("Stable", if (r.value.isStable) "YES" else "NO (gain low)"),
        ) to "1-axis opposing-pole AMB (e=20 μm; omits gyroscopics & MIMO control)"
      }
    else -> emptyList<MagnetismMetric>() to ""
  }
}

internal fun DrawScope.drawAdvStage(
  mode: MagnetismMode,
  s: MagnetismUiState,
  accent: Color,
  warn: Color,
  success: Color,
  secondary: Color,
  axis: Color,
) {
  if (!isAdvEmMode(mode)) {
    drawMaxwellStage(mode, s, accent, warn, success, secondary, axis)
    return
  }
  val a = s.adv
  when (mode) {
    MagnetismMode.BIOT_SAVART_LAW, MagnetismMode.MAGNETIC_FIELD_STRAIGHT_WIRE -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateStraightWire(a.currentA, a.wireLenM, a.probeRCm, a.muR) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.rSweepCm.toList(), listOf(r.bFiniteCurveMt.toList() to accent, r.bInfiniteCurveMt.toList() to warn.copy(alpha = 0.7f)), axis, highlightX = a.probeRCm, highlightColor = success)
    }
    MagnetismMode.AMPERE_CIRCUITAL_LAW -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateAmpereCylinder(a.currentA, a.wireRadCm, a.probeRCm, a.muR) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.rSweepCm.toList(), listOf(r.bCurveMt.toList() to accent), axis, highlightX = a.probeRCm, highlightColor = warn)
    }
    MagnetismMode.MAGNETIC_FIELD_CIRCULAR_LOOP, MagnetismMode.MAGNETIC_FIELD_LOOP_AXIS -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateCircularLoop(a.currentA, a.loopRadCm, a.zCm, a.turns.coerceAtMost(50), a.muR) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.zSweepCm.toList(), listOf(r.bCurveMt.toList() to accent), axis, highlightX = a.zCm, highlightColor = success)
    }
    MagnetismMode.MAGNETIC_FIELD_SOLENOID -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateSolenoid(a.turns, a.currentA, a.solLenCm, a.loopRadCm, a.zCm, a.muR) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.zSweepCm.toList(), listOf(r.bCurveMt.toList() to accent), axis, highlightX = a.zCm, highlightColor = warn)
    }
    MagnetismMode.MAGNETIC_FIELD_TOROID -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateToroid(a.turns, a.currentA, a.loopRadCm, a.toroidOuterCm.coerceAtLeast(a.loopRadCm + 1.0), a.muR) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.rSweepCm.toList(), listOf(r.bCurveMt.toList() to accent), axis)
    }
    MagnetismMode.MAGNETIC_FIELD_CURRENT_DISTRIBUTIONS -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateSquareLoop(a.currentA, a.sqLoopSideCm, a.sqLoopZCm, a.muR) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.zSweepCm.toList(), listOf(r.bCurveMt.toList() to accent), axis, highlightX = a.sqLoopZCm, highlightColor = warn)
    }
    MagnetismMode.SUPERPOSITION_MAGNETIC_FIELDS -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateSuperposition(a.currentA, a.current2A, a.wireSepCm, a.probeXCm, a.muR) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.xSweepCm.toList(), listOf(r.bNetCurveMt.toList() to accent), axis, highlightX = a.probeXCm, highlightColor = warn)
    }
    MagnetismMode.MAGNETIC_VECTOR_POTENTIAL -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateMagneticPotentials(a.currentA, a.probeRCm, a.zCm, s.momentAM2, a.muR, a.aRefRadiusM) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.rSweepCm.toList(), listOf(r.aWireCurve.toList() to accent), axis, highlightX = a.probeRCm, highlightColor = success)
    }
    MagnetismMode.MAGNETIC_SCALAR_POTENTIAL -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateMagneticPotentials(a.currentA, a.loopRadCm, a.zCm, s.momentAM2, a.muR, a.aRefRadiusM) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.zSweepCm.toList(), listOf(r.scalarZCurve.toList() to accent), axis, highlightX = a.zCm, highlightColor = success)
    }
    MagnetismMode.ELECTROMAGNETIC_INDUCTION, MagnetismMode.FARADAYS_LAW, MagnetismMode.LENZS_LAW -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateFaradayLenz(a.turns.coerceAtMost(100), a.bMt, a.areaCm2, a.freqHz, a.timeMs * 1e-3) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.tSweepS.map { it * 1e3 }, listOf(r.emfCurveV.toList() to accent), axis, highlightX = a.timeMs, highlightColor = warn)
    }
    MagnetismMode.MOTIONAL_EMF -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(a.bMt, a.speedMps, a.railLenCm, a.rOhm, a.dBdtTPerS, a.loopRadCm) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.vSweepMps.toList(), listOf(r.emfVsVCurveV.toList() to accent), axis, highlightX = a.speedMps, highlightColor = success)
    }
    MagnetismMode.INDUCED_ELECTRIC_FIELDS -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(a.bMt, a.speedMps, a.railLenCm, a.rOhm, a.dBdtTPerS, a.loopRadCm) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.rSweepCm.toList(), listOf(r.eCurveVPerM.toList() to accent), axis, highlightX = a.loopRadCm, highlightColor = success)
    }
    MagnetismMode.EDDY_CURRENTS, MagnetismMode.ELECTROMAGNETIC_BRAKING -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateEddyBraking(a.bMt, a.speedMps, a.plateThicknessMm, a.areaCm2, a.massKg, a.plateSigmaMsPerM) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.tSweepS.toList(), listOf(r.speedCurveMps.toList() to accent), axis)
    }
    MagnetismMode.SELF_INDUCTANCE -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(a.turns, a.areaCm2, a.solLenCm, a.currentA, a.couplingK, a.muR) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.turnsSweep.toList(), listOf(r.lSolSweepMh.toList() to accent), axis, highlightX = a.turns.toDouble(), highlightColor = warn)
    }
    MagnetismMode.MUTUAL_INDUCTANCE -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(a.turns, a.areaCm2, a.solLenCm, a.currentA, a.couplingK, a.muR, turns2 = a.coil2Turns) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.kSweep.toList(), listOf(r.mVsKCurveMh.toList() to accent), axis, highlightX = a.couplingK, highlightColor = success)
    }
    MagnetismMode.ENERGY_STORED_MAGNETIC -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(a.turns, a.areaCm2, a.solLenCm, a.currentA, a.couplingK, a.muR) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.iSweepA.toList(), listOf(r.energyCurveJ.toList() to accent), axis, highlightX = a.currentA, highlightColor = success)
    }
    MagnetismMode.MAGNETIC_ENERGY_DENSITY -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(a.turns, a.areaCm2, a.solLenCm, a.currentA, a.couplingK, a.muR, bFieldOverrideT = a.energyBFieldT) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.bSweepT.toList(), listOf(r.uDensityCurveJPerM3.toList() to warn), axis, highlightX = a.energyBFieldT, highlightColor = accent)
    }
    MagnetismMode.RL_CIRCUIT_INDUCTION -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateRlInduction(a.rOhm, a.lMh, a.supplyV) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.tSweepMs.toList(), listOf(r.currentCurveA.toList() to accent, r.inductorVoltageCurveV.map { it / a.rOhm } to warn), axis)
    }
    MagnetismMode.GENERATORS_ALTERNATORS -> {
      val r = (CurrentFieldsAndInductionFacade.evaluateGenerator(a.turns.coerceAtMost(200), a.bMt, a.areaCm2, a.rpm) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.tSweepMs.toList(), listOf(r.emfCurveV.toList() to accent), axis)
    }
    MagnetismMode.ELECTROMAGNETS -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateElectromagnetGap(a.turns, a.currentA, a.areaCm2, a.gapMm) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.gapSweepMm.toList(), listOf(r.forceCurveN.toList() to accent), axis, highlightX = a.gapMm, highlightColor = warn)
    }
    MagnetismMode.SOLENOID_DEVICES -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateSolenoidPlunger(a.turns, a.currentA, a.areaCm2, a.gapMm) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.strokeSweepMm.toList(), listOf(r.forceCurveN.toList() to accent, r.inductanceCurveMh.toList() to secondary), axis, highlightX = a.gapMm, highlightColor = warn)
    }
    MagnetismMode.ELECTROMAGNETIC_ACTUATORS -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateDynamicActuator(a.turns, a.currentA, a.areaCm2, a.gapMm, a.massKg, a.actuatorSpringK, a.actuatorStrokeMm) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.tSweepMs.toList(), listOf(r.dispCurveMm.toList() to accent), axis, highlightX = r.closureTimeMs, highlightColor = success)
    }
    MagnetismMode.RELAYS -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateRelay(a.supplyV, a.rOhm, a.turns, a.springN, a.relayContactClosed) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.iSweepA.toList(), listOf(r.forceCurveN.toList() to accent, r.forceHoldCurveN.toList() to warn.copy(alpha = 0.8f)), axis, highlightX = r.coilCurrentA, highlightColor = if (r.contactClosed) success else warn)
    }
    MagnetismMode.AC_MOTORS -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateSynchronousMotor(a.supplyV.coerceAtLeast(10.0), a.syncExcitationV, a.syncReactanceOhm, a.freqHz.coerceAtLeast(10.0), a.poles, a.syncLoadAngleDeg) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.deltaSweepDeg.toList(), listOf(r.torqueCurveNm.toList() to accent), axis, highlightX = a.syncLoadAngleDeg, highlightColor = if (r.inSynchronism) success else warn)
    }
    MagnetismMode.ELECTRIC_MOTORS, MagnetismMode.DC_MOTORS, MagnetismMode.INDUCTION_MOTORS -> {
      val ind = when (mode) {
        MagnetismMode.DC_MOTORS -> false
        MagnetismMode.INDUCTION_MOTORS -> true
        else -> a.isInductionMotor
      }
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateMotor(a.supplyV, a.rOhm.coerceAtMost(5.0), 0.15, a.rpm, a.freqHz.coerceAtLeast(10.0), a.poles, ind) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.rpmSweep.toList(), listOf(r.torqueCurveNm.toList() to accent), axis, highlightX = a.rpm, highlightColor = warn)
    }
    MagnetismMode.TRANSFORMERS, MagnetismMode.STEP_UP_DOWN_TRANSFORMERS -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateTransformer(a.nPrimary, a.nSecondary, a.supplyV, a.rOhm) as? EmResult.Ok)?.value ?: return
      drawBarPair(listOf(a.supplyV, r.vSecondaryV, r.iPrimaryA * 10.0, r.iSecondaryA * 10.0), listOf(accent, warn, success, secondary), axis)
    }
    MagnetismMode.MAGNETIC_LEVITATION -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateMaglevAndBearing(a.massKg, a.bGapT, a.areaCm2, a.gapMm, a.maglevGainK) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.gapSweepMm.toList(), listOf(r.netForceCurveN.toList() to accent), axis, highlightX = a.gapMm, highlightColor = if (r.stableHover) success else warn)
    }
    MagnetismMode.MAGNETIC_BEARINGS -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateMagneticBearing(a.massKg, a.bGapT, a.areaCm2, a.gapMm, a.bearingOffsetMm, a.maglevGainK, a.bearingRpm) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.offsetSweepMm.toList(), listOf(r.fPassiveCurveN.toList() to warn.copy(alpha = 0.7f), r.fActiveCurveN.toList() to accent), axis, highlightX = a.bearingOffsetMm, highlightColor = if (r.isStable) success else warn)
    }
    else -> {}
  }
}

@Composable
internal fun MagnetismAdvControlsPanel(
  mode: MagnetismMode,
  s: MagnetismUiState,
  accent: Color,
  vm: MagnetismViewModel,
) {
  if (!isAdvEmMode(mode)) {
    MagnetismMaxwellControlsPanel(mode, s, accent, vm)
    return
  }
  val a = s.adv
  fun upd(f: (MagnetismAdvState) -> MagnetismAdvState) = vm.update { it.copy(adv = f(it.adv)) }
  when (mode) {
    MagnetismMode.BIOT_SAVART_LAW, MagnetismMode.MAGNETIC_FIELD_STRAIGHT_WIRE -> {
      ElectroSliderRow("Current I", a.currentA, 0.5..30.0, "A", accent, "emc_i") { v -> upd { it.copy(currentA = v) } }
      ElectroSliderRow("Wire Length L", a.wireLenM, 0.1..5.0, "m", accent, "emc_l") { v -> upd { it.copy(wireLenM = v) } }
      ElectroSliderRow("Probe r", a.probeRCm, 0.5..20.0, "cm", accent, "emc_r") { v -> upd { it.copy(probeRCm = v) } }
    }
    MagnetismMode.AMPERE_CIRCUITAL_LAW -> {
      ElectroSliderRow("Current I", a.currentA, 1.0..30.0, "A", accent, "em30_i") { v -> upd { it.copy(currentA = v) } }
      ElectroSliderRow("Wire Radius R", a.wireRadCm, 0.5..6.0, "cm", accent, "em30_R") { v -> upd { it.copy(wireRadCm = v) } }
      ElectroSliderRow("Loop r", a.probeRCm, 0.2..15.0, "cm", accent, "em30_r") { v -> upd { it.copy(probeRCm = v) } }
    }
    MagnetismMode.MAGNETIC_FIELD_CIRCULAR_LOOP, MagnetismMode.MAGNETIC_FIELD_LOOP_AXIS -> {
      ElectroSliderRow("Current I", a.currentA, 0.5..20.0, "A", accent, "em32_i") { v -> upd { it.copy(currentA = v) } }
      ElectroSliderRow("Loop Radius", a.loopRadCm, 1.0..15.0, "cm", accent, "em32_R") { v -> upd { it.copy(loopRadCm = v) } }
      ElectroSliderRow("Axial z", a.zCm, -15.0..15.0, "cm", accent, "em33_z") { v -> upd { it.copy(zCm = v) } }
    }
    MagnetismMode.MAGNETIC_FIELD_SOLENOID, MagnetismMode.MAGNETIC_FIELD_TOROID -> {
      ElectroSliderRow("Turns N", a.turns.toDouble(), 20.0..1000.0, "", accent, "em34_n") { v -> upd { it.copy(turns = v.toInt()) } }
      ElectroSliderRow("Current I", a.currentA, 0.5..20.0, "A", accent, "em34_i") { v -> upd { it.copy(currentA = v) } }
      ElectroSliderRow(if (mode == MagnetismMode.MAGNETIC_FIELD_SOLENOID) "Axial z" else "Outer Radius", if (mode == MagnetismMode.MAGNETIC_FIELD_SOLENOID) a.zCm else a.toroidOuterCm, if (mode == MagnetismMode.MAGNETIC_FIELD_SOLENOID) -15.0..15.0 else 6.0..20.0, "cm", accent, "em34_z") { v ->
        if (mode == MagnetismMode.MAGNETIC_FIELD_SOLENOID) upd { it.copy(zCm = v) } else upd { it.copy(toroidOuterCm = v) }
      }
    }
    MagnetismMode.MAGNETIC_FIELD_CURRENT_DISTRIBUTIONS -> {
      ElectroSliderRow("Current I", a.currentA, -20.0..20.0, "A", accent, "em36_i") { v -> upd { it.copy(currentA = v) } }
      ElectroSliderRow("Loop Side d", a.sqLoopSideCm, 2.0..20.0, "cm", accent, "em36_d") { v -> upd { it.copy(sqLoopSideCm = v) } }
      ElectroSliderRow("Axial z", a.sqLoopZCm, -15.0..15.0, "cm", accent, "em36_z") { v -> upd { it.copy(sqLoopZCm = v) } }
    }
    MagnetismMode.SUPERPOSITION_MAGNETIC_FIELDS -> {
      ElectroSliderRow("Current I₁", a.currentA, -20.0..20.0, "A", accent, "em37_i1") { v -> upd { it.copy(currentA = v) } }
      ElectroSliderRow("Current I₂", a.current2A, -20.0..20.0, "A", accent, "em37_i2") { v -> upd { it.copy(current2A = v) } }
      ElectroSliderRow("Wire Sep d", a.wireSepCm, 2.0..20.0, "cm", accent, "em37_d") { v -> upd { it.copy(wireSepCm = v) } }
      ElectroSliderRow("Probe x", a.probeXCm, -15.0..15.0, "cm", accent, "em37_x") { v -> upd { it.copy(probeXCm = v) } }
    }
    MagnetismMode.MAGNETIC_VECTOR_POTENTIAL -> {
      ElectroSliderRow("Current I", a.currentA, 1.0..30.0, "A", accent, "em38_i") { v -> upd { it.copy(currentA = v) } }
      ElectroSliderRow("Probe r", a.probeRCm, 0.5..18.0, "cm", accent, "em38_r") { v -> upd { it.copy(probeRCm = v) } }
      ElectroSliderRow("Ref r₀", a.aRefRadiusM, 0.1..5.0, "m", accent, "em38_r0") { v -> upd { it.copy(aRefRadiusM = v) } }
    }
    MagnetismMode.MAGNETIC_SCALAR_POTENTIAL -> {
      ElectroSliderRow("Current I", a.currentA, 1.0..30.0, "A", accent, "em39_i") { v -> upd { it.copy(currentA = v) } }
      ElectroSliderRow("Loop Radius R", a.loopRadCm, 1.0..15.0, "cm", accent, "em39_R") { v -> upd { it.copy(loopRadCm = v) } }
      ElectroSliderRow("Axial z", a.zCm, -15.0..15.0, "cm", accent, "em39_z") { v -> upd { it.copy(zCm = v) } }
    }
    MagnetismMode.ELECTROMAGNETIC_INDUCTION, MagnetismMode.FARADAYS_LAW, MagnetismMode.LENZS_LAW -> {
      ElectroSliderRow("Field B", a.bMt, 10.0..500.0, "mT", accent, "em41_b") { v -> upd { it.copy(bMt = v) } }
      ElectroSliderRow("Freq f", a.freqHz, 1.0..60.0, "Hz", accent, "em41_f") { v -> upd { it.copy(freqHz = v) } }
      ElectroSliderRow("Time t", a.timeMs, 0.0..100.0, "ms", accent, "em41_t") { v -> upd { it.copy(timeMs = v) } }
    }
    MagnetismMode.MOTIONAL_EMF -> {
      ElectroSliderRow("Field B", a.bMt, 10.0..500.0, "mT", accent, "em43_b") { v -> upd { it.copy(bMt = v) } }
      ElectroSliderRow("Speed v", a.speedMps, 0.5..25.0, "m/s", accent, "em43_v") { v -> upd { it.copy(speedMps = v) } }
      ElectroSliderRow("Rail Length L", a.railLenCm, 5.0..100.0, "cm", accent, "em43_l") { v -> upd { it.copy(railLenCm = v) } }
      ElectroSliderRow("Load R", a.rOhm, 1.0..50.0, "Ω", accent, "em43_r") { v -> upd { it.copy(rOhm = v) } }
    }
    MagnetismMode.INDUCED_ELECTRIC_FIELDS -> {
      ElectroSliderRow("dB/dt", a.dBdtTPerS, 0.1..20.0, "T/s", accent, "em44_db") { v -> upd { it.copy(dBdtTPerS = v) } }
      ElectroSliderRow("Radius r", a.loopRadCm, 1.0..15.0, "cm", accent, "em44_r") { v -> upd { it.copy(loopRadCm = v) } }
    }
    MagnetismMode.EDDY_CURRENTS -> {
      ElectroSliderRow("Field B", a.bMt, 20.0..800.0, "mT", accent, "em45_b") { v -> upd { it.copy(bMt = v) } }
      ElectroSliderRow("Thickness t", a.plateThicknessMm, 0.5..12.0, "mm", accent, "em45_t") { v -> upd { it.copy(plateThicknessMm = v) } }
      ElectroSliderRow("Cond. σ", a.plateSigmaMsPerM, 5.0..60.0, "MS/m", accent, "em45_sig") { v -> upd { it.copy(plateSigmaMsPerM = v) } }
      ElectroSliderRow("Speed v", a.speedMps, 1.0..30.0, "m/s", accent, "em45_v") { v -> upd { it.copy(speedMps = v) } }
    }
    MagnetismMode.ELECTROMAGNETIC_BRAKING -> {
      ElectroSliderRow("Field B", a.bMt, 20.0..800.0, "mT", accent, "em51_b") { v -> upd { it.copy(bMt = v) } }
      ElectroSliderRow("Thickness t", a.plateThicknessMm, 0.5..12.0, "mm", accent, "em51_t") { v -> upd { it.copy(plateThicknessMm = v) } }
      ElectroSliderRow("Cond. σ", a.plateSigmaMsPerM, 5.0..60.0, "MS/m", accent, "em51_sig") { v -> upd { it.copy(plateSigmaMsPerM = v) } }
      ElectroSliderRow("Initial Speed", a.speedMps, 1.0..30.0, "m/s", accent, "em51_v") { v -> upd { it.copy(speedMps = v) } }
      ElectroSliderRow("Mass m", a.massKg, 0.1..5.0, "kg", accent, "em51_m") { v -> upd { it.copy(massKg = v) } }
    }
    MagnetismMode.SELF_INDUCTANCE -> {
      ElectroSliderRow("Turns N", a.turns.toDouble(), 20.0..800.0, "", accent, "em46_n") { v -> upd { it.copy(turns = v.toInt()) } }
      ElectroSliderRow("Area A", a.areaCm2, 5.0..150.0, "cm²", accent, "em46_a") { v -> upd { it.copy(areaCm2 = v) } }
      ElectroSliderRow("Length l", a.solLenCm, 5.0..60.0, "cm", accent, "em46_l") { v -> upd { it.copy(solLenCm = v) } }
    }
    MagnetismMode.MUTUAL_INDUCTANCE -> {
      ElectroSliderRow("Coil 1 N₁", a.turns.toDouble(), 20.0..800.0, "", accent, "em47_n1") { v -> upd { it.copy(turns = v.toInt()) } }
      ElectroSliderRow("Coil 2 N₂", a.coil2Turns.toDouble(), 20.0..800.0, "", accent, "em47_n2") { v -> upd { it.copy(coil2Turns = v.toInt()) } }
      ElectroSliderRow("Coupling k", a.couplingK, 0.0..1.0, "", accent, "em47_k") { v -> upd { it.copy(couplingK = v) } }
    }
    MagnetismMode.ENERGY_STORED_MAGNETIC -> {
      ElectroSliderRow("Turns N", a.turns.toDouble(), 20.0..800.0, "", accent, "em48_n") { v -> upd { it.copy(turns = v.toInt()) } }
      ElectroSliderRow("Current I", a.currentA, 0.5..25.0, "A", accent, "em48_i") { v -> upd { it.copy(currentA = v) } }
    }
    MagnetismMode.MAGNETIC_ENERGY_DENSITY -> {
      ElectroSliderRow("Field B", a.energyBFieldT, 0.05..2.5, "T", accent, "em49_b") { v -> upd { it.copy(energyBFieldT = v) } }
      ElectroSliderRow("Rel. μ_r", a.muR, 1.0..100.0, "", accent, "em49_mu") { v -> upd { it.copy(muR = v) } }
    }
    MagnetismMode.RL_CIRCUIT_INDUCTION -> {
      ElectroSliderRow("Resistance R", a.rOhm, 1.0..100.0, "Ω", accent, "em50_r") { v -> upd { it.copy(rOhm = v) } }
      ElectroSliderRow("Inductance L", a.lMh, 10.0..1000.0, "mH", accent, "em50_l") { v -> upd { it.copy(lMh = v) } }
      ElectroSliderRow("Source V", a.supplyV, 1.0..120.0, "V", accent, "em50_v") { v -> upd { it.copy(supplyV = v) } }
    }
    MagnetismMode.GENERATORS_ALTERNATORS -> {
      ElectroSliderRow("Speed", a.rpm, 60.0..3600.0, "RPM", accent, "em52_rpm") { v -> upd { it.copy(rpm = v) } }
      ElectroSliderRow("Field B", a.bMt, 20.0..600.0, "mT", accent, "em52_b") { v -> upd { it.copy(bMt = v) } }
      ElectroSliderRow("Area A", a.areaCm2, 10.0..250.0, "cm²", accent, "em52_a") { v -> upd { it.copy(areaCm2 = v) } }
    }
    MagnetismMode.ELECTROMAGNETS -> {
      ElectroSliderRow("Turns N", a.turns.toDouble(), 50.0..1000.0, "", accent, "em53_n") { v -> upd { it.copy(turns = v.toInt()) } }
      ElectroSliderRow("Current I", a.currentA, 0.2..15.0, "A", accent, "em53_i") { v -> upd { it.copy(currentA = v) } }
      ElectroSliderRow("Pole Area A", a.areaCm2, 5.0..150.0, "cm²", accent, "em53_a") { v -> upd { it.copy(areaCm2 = v) } }
      ElectroSliderRow("Air Gap", a.gapMm, 0.5..10.0, "mm", accent, "em53_g") { v -> upd { it.copy(gapMm = v) } }
    }
    MagnetismMode.SOLENOID_DEVICES -> {
      ElectroSliderRow("Turns N", a.turns.toDouble(), 50.0..1000.0, "", accent, "em54_n") { v -> upd { it.copy(turns = v.toInt()) } }
      ElectroSliderRow("Current I", a.currentA, 0.2..15.0, "A", accent, "em54_i") { v -> upd { it.copy(currentA = v) } }
      ElectroSliderRow("Plunger Area", a.areaCm2, 5.0..150.0, "cm²", accent, "em54_a") { v -> upd { it.copy(areaCm2 = v) } }
      ElectroSliderRow("Plunger Gap", a.gapMm, 0.5..10.0, "mm", accent, "em54_g") { v -> upd { it.copy(gapMm = v) } }
    }
    MagnetismMode.ELECTROMAGNETIC_ACTUATORS -> {
      ElectroSliderRow("Current I", a.currentA, 0.2..15.0, "A", accent, "em64_i") { v -> upd { it.copy(currentA = v) } }
      ElectroSliderRow("Air Gap g₀", a.gapMm, 1.0..10.0, "mm", accent, "em64_g") { v -> upd { it.copy(gapMm = v) } }
      ElectroSliderRow("Stroke s_max", a.actuatorStrokeMm, 0.5..8.0, "mm", accent, "em64_stroke") { v -> upd { it.copy(actuatorStrokeMm = v) } }
      ElectroSliderRow("Spring k", a.actuatorSpringK, 50.0..2000.0, "N/m", accent, "em64_k") { v -> upd { it.copy(actuatorSpringK = v) } }
      ElectroSliderRow("Armature m", a.massKg, 0.05..2.0, "kg", accent, "em64_m") { v -> upd { it.copy(massKg = v) } }
    }
    MagnetismMode.RELAYS -> {
      fun updRelay(next: MagnetismAdvState): MagnetismAdvState {
        val res = EmDevicesAndMaxwellWavesFacade.evaluateRelay(next.supplyV, next.rOhm, next.turns, next.springN, next.relayContactClosed)
        return if (res is EmResult.Ok) next.copy(relayContactClosed = res.value.contactClosed) else next
      }
      ElectroSliderRow("Supply V", a.supplyV, 1.0..48.0, "V", accent, "em55_v") { v -> upd { updRelay(it.copy(supplyV = v)) } }
      ElectroSliderRow("Coil R", a.rOhm, 5.0..100.0, "Ω", accent, "em55_r") { v -> upd { updRelay(it.copy(rOhm = v)) } }
      ElectroSliderRow("Spring Force", a.springN, 0.2..5.0, "N", accent, "em55_f") { v -> upd { updRelay(it.copy(springN = v)) } }
    }
    MagnetismMode.AC_MOTORS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(2, 4, 6).forEach { p ->
          LabPresetChip("$p Poles", a.poles == p, { upd { it.copy(poles = p) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Line V_LL", a.supplyV.coerceAtLeast(10.0), 50.0..480.0, "V", accent, "em58_v") { v -> upd { it.copy(supplyV = v) } }
      ElectroSliderRow("Excitation E_f", a.syncExcitationV, 20.0..320.0, "V", accent, "em58_ef") { v -> upd { it.copy(syncExcitationV = v) } }
      ElectroSliderRow("Load Angle δ", a.syncLoadAngleDeg, 0.0..120.0, "°", accent, "em58_d") { v -> upd { it.copy(syncLoadAngleDeg = v) } }
      ElectroSliderRow("Freq f", a.freqHz.coerceAtLeast(10.0), 25.0..120.0, "Hz", accent, "em58_f") { v -> upd { it.copy(freqHz = v) } }
    }
    MagnetismMode.ELECTRIC_MOTORS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LabPresetChip("DC Motor", !a.isInductionMotor, { upd { it.copy(isInductionMotor = false) } }, accentColor = accent)
        LabPresetChip("AC Induction", a.isInductionMotor, { upd { it.copy(isInductionMotor = true) } }, accentColor = accent)
      }
      ElectroSliderRow("Voltage V", a.supplyV, 10.0..240.0, "V", accent, "em56_v") { v -> upd { it.copy(supplyV = v) } }
      ElectroSliderRow("Speed", a.rpm, 0.0..1800.0, "RPM", accent, "em56_rpm") { v -> upd { it.copy(rpm = v) } }
    }
    MagnetismMode.DC_MOTORS -> {
      ElectroSliderRow("Armature V", a.supplyV, 10.0..240.0, "V", accent, "em57_v") { v -> upd { it.copy(supplyV = v) } }
      ElectroSliderRow("Resistance R", a.rOhm.coerceIn(0.5, 5.0), 0.5..5.0, "Ω", accent, "em57_r") { v -> upd { it.copy(rOhm = v) } }
      ElectroSliderRow("Speed", a.rpm, 0.0..1800.0, "RPM", accent, "em57_rpm") { v -> upd { it.copy(rpm = v) } }
    }
    MagnetismMode.INDUCTION_MOTORS -> {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(2, 4, 6).forEach { p ->
          LabPresetChip("$p Poles", a.poles == p, { upd { it.copy(poles = p) } }, accentColor = accent)
        }
      }
      ElectroSliderRow("Line V_LL", a.supplyV.coerceAtLeast(10.0), 50.0..480.0, "V", accent, "em59_v") { v -> upd { it.copy(supplyV = v) } }
      ElectroSliderRow("Freq f", a.freqHz.coerceAtLeast(10.0), 25.0..120.0, "Hz", accent, "em59_f") { v -> upd { it.copy(freqHz = v) } }
      ElectroSliderRow("Rotor R₂'", a.rOhm.coerceIn(0.5, 5.0), 0.5..5.0, "Ω", accent, "em59_r") { v -> upd { it.copy(rOhm = v) } }
      ElectroSliderRow("Speed", a.rpm, 0.0..1800.0, "RPM", accent, "em59_rpm") { v -> upd { it.copy(rpm = v) } }
    }
    MagnetismMode.TRANSFORMERS, MagnetismMode.STEP_UP_DOWN_TRANSFORMERS -> {
      ElectroSliderRow("Primary N₁", a.nPrimary.toDouble(), 20.0..500.0, "", accent, "em60_n1") { v -> upd { it.copy(nPrimary = v.toInt()) } }
      ElectroSliderRow("Secondary N₂", a.nSecondary.toDouble(), 20.0..1000.0, "", accent, "em61_n2") { v -> upd { it.copy(nSecondary = v.toInt()) } }
      ElectroSliderRow("Primary V₁", a.supplyV, 10.0..240.0, "V", accent, "em60_v1") { v -> upd { it.copy(supplyV = v) } }
    }
    MagnetismMode.MAGNETIC_LEVITATION -> {
      ElectroSliderRow("Gap B", a.bGapT, 0.1..1.8, "T", accent, "em62_b") { v -> upd { it.copy(bGapT = v) } }
      ElectroSliderRow("Mass m", a.massKg, 0.1..3.0, "kg", accent, "em62_m") { v -> upd { it.copy(massKg = v) } }
      ElectroSliderRow("Air Gap", a.gapMm, 0.5..8.0, "mm", accent, "em62_g") { v -> upd { it.copy(gapMm = v) } }
      ElectroSliderRow("Feedback K", a.maglevGainK, 0.0..150.0, "N/mm", accent, "em62_k") { v -> upd { it.copy(maglevGainK = v) } }
    }
    MagnetismMode.MAGNETIC_BEARINGS -> {
      ElectroSliderRow("Bias B₀", a.bGapT, 0.1..1.2, "T", accent, "em63_b") { v -> upd { it.copy(bGapT = v) } }
      ElectroSliderRow("Offset x", a.bearingOffsetMm, -1.0..1.0, "mm", accent, "em63_x") { v -> upd { it.copy(bearingOffsetMm = v) } }
      ElectroSliderRow("Feedback K", a.maglevGainK, 0.0..150.0, "N/mm", accent, "em63_k") { v -> upd { it.copy(maglevGainK = v) } }
      ElectroSliderRow("Rotor RPM", a.bearingRpm, 0.0..20000.0, "RPM", accent, "em63_rpm") { v -> upd { it.copy(bearingRpm = v) } }
    }
    else -> {}
  }
}
