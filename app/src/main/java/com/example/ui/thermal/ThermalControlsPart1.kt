package com.example.ui.thermal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.example.physics.thermal.ThermalFmt
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens

/** Real-parameter control panels for Branch T Groups T-A (T1–T15), T-B (T16–T30), and T-C (T31–T50). */
@Composable
fun ThermalControlsPart1(
  state: ThermalWorkspaceState,
  onUpdate: ((ThermalWorkspaceState) -> ThermalWorkspaceState) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xxs)) {
    when (state.selectedMode.group) {
      ThermalModeGroup.FUNDAMENTALS -> FundamentalsControls(state, onUpdate)
      ThermalModeGroup.HEAT_TRANSFER -> HeatTransferControls(state, onUpdate)
      ThermalModeGroup.KINETIC_GASES -> KineticGasControls(state, onUpdate)
      else -> Unit
    }
  }
}

@Composable
private fun FundamentalsControls(
  state: ThermalWorkspaceState,
  onUpdate: ((ThermalWorkspaceState) -> ThermalWorkspaceState) -> Unit,
) {
  when (state.selectedMode) {
    ThermalMode.T1_TEMPERATURE,
    ThermalMode.T2_THERMAL_EQUILIBRIUM,
    ThermalMode.T3_ZEROTH_LAW,
    ThermalMode.T4_TEMPERATURE_SCALES,
    -> {
      ThermalSlider("Temperature T_A", state.taTempAK, 50f..600f, "${ThermalFmt.fixed(state.taTempAK, 1)} K", { v -> onUpdate { it.copy(taTempAK = v) } }, "thermal_ta_temp_a")
      if (state.selectedMode == ThermalMode.T2_THERMAL_EQUILIBRIUM || state.selectedMode == ThermalMode.T3_ZEROTH_LAW) {
        ThermalSlider("Temperature T_B", state.taTempBK, 50f..600f, "${ThermalFmt.fixed(state.taTempBK, 1)} K", { v -> onUpdate { it.copy(taTempBK = v) } }, "thermal_ta_temp_b")
        if (state.selectedMode == ThermalMode.T3_ZEROTH_LAW) {
          ThermalSlider("Ref body T_C", state.taTempCK, 50f..600f, "${ThermalFmt.fixed(state.taTempCK, 1)} K", { v -> onUpdate { it.copy(taTempCK = v) } }, "thermal_ta_temp_c")
        }
        ThermalSlider("Equilibrium tolerance", state.taTolK, 0.1f..20f, "${ThermalFmt.fixed(state.taTolK, 1)} K", { v -> onUpdate { it.copy(taTolK = v) } }, "thermal_ta_tol")
      }
    }
    ThermalMode.T5_THERMAL_EXPANSION,
    ThermalMode.T6_LINEAR_EXPANSION,
    ThermalMode.T7_AREA_EXPANSION,
    ThermalMode.T8_VOLUME_EXPANSION,
    -> {
      val unit = when (state.selectedMode) {
        ThermalMode.T7_AREA_EXPANSION -> "m²"
        ThermalMode.T8_VOLUME_EXPANSION -> "m³"
        else -> "m"
      }
      ThermalSlider("Initial measure", state.taInitialMeasure, 0.5f..10f, "${ThermalFmt.fixed(state.taInitialMeasure, 2)} $unit", { v -> onUpdate { it.copy(taInitialMeasure = v) } }, "thermal_ta_init")
      ThermalSlider("Linear coeff α", state.taAlphaMicroPerK, 1f..50f, "${ThermalFmt.fixed(state.taAlphaMicroPerK, 1)}×10⁻⁶ /K", { v -> onUpdate { it.copy(taAlphaMicroPerK = v) } }, "thermal_ta_alpha")
      ThermalSlider("Temp change ΔT", state.taDeltaTK, -150f..250f, "${ThermalFmt.fixed(state.taDeltaTK, 0)} K", { v -> onUpdate { it.copy(taDeltaTK = v) } }, "thermal_ta_dt")
    }
    ThermalMode.T9_ANOMALOUS_WATER -> {
      ThermalSlider("Water temperature", state.taWaterTempC, 0f..30f, "${ThermalFmt.fixed(state.taWaterTempC, 2)} °C", { v -> onUpdate { it.copy(taWaterTempC = v) } }, "thermal_ta_water_c")
    }
    ThermalMode.T10_SPECIFIC_HEAT,
    ThermalMode.T11_HEAT_CAPACITY,
    ThermalMode.T12_CALORIMETRY,
    -> {
      ThermalSlider("Mass m", state.taMassAKg, 0.1f..5f, "${ThermalFmt.fixed(state.taMassAKg, 2)} kg", { v -> onUpdate { it.copy(taMassAKg = v) } }, "thermal_ta_mass_a")
      ThermalSlider("Specific heat c", state.taSpecificHeatA, 200f..4500f, "${ThermalFmt.fixed(state.taSpecificHeatA, 0)} J/kg·K", { v -> onUpdate { it.copy(taSpecificHeatA = v) } }, "thermal_ta_ca")
      if (state.selectedMode == ThermalMode.T12_CALORIMETRY) {
        ThermalSlider("Initial T_A", state.taTempAK, 250f..450f, "${ThermalFmt.fixed(state.taTempAK, 1)} K", { v -> onUpdate { it.copy(taTempAK = v) } }, "thermal_ta_temp_a")
        ThermalSlider("Mass m_B", state.taMassBKg, 0.1f..5f, "${ThermalFmt.fixed(state.taMassBKg, 2)} kg", { v -> onUpdate { it.copy(taMassBKg = v) } }, "thermal_ta_mass_b")
        ThermalSlider("Specific heat c_B", state.taSpecificHeatB, 200f..4500f, "${ThermalFmt.fixed(state.taSpecificHeatB, 0)} J/kg·K", { v -> onUpdate { it.copy(taSpecificHeatB = v) } }, "thermal_ta_cb")
        ThermalSlider("Initial T_B", state.taTempBK, 250f..550f, "${ThermalFmt.fixed(state.taTempBK, 1)} K", { v -> onUpdate { it.copy(taTempBK = v) } }, "thermal_ta_temp_b")
      } else {
        ThermalSlider("Temp change ΔT", state.taDeltaTSensibleK, 1f..100f, "${ThermalFmt.fixed(state.taDeltaTSensibleK, 1)} K", { v -> onUpdate { it.copy(taDeltaTSensibleK = v) } }, "thermal_ta_sensible_dt")
      }
    }
    ThermalMode.T13_LATENT_HEAT -> {
      ThermalSlider("Mass m", state.taMassAKg, 0.1f..5f, "${ThermalFmt.fixed(state.taMassAKg, 2)} kg", { v -> onUpdate { it.copy(taMassAKg = v) } }, "thermal_ta_mass")
      ThermalSlider("Latent heat L", state.taLatentKJPerKg, 100f..2500f, "${ThermalFmt.fixed(state.taLatentKJPerKg, 0)} kJ/kg", { v -> onUpdate { it.copy(taLatentKJPerKg = v) } }, "thermal_ta_latent")
      ThermalSlider("Transition T", state.taTempAK, 200f..600f, "${ThermalFmt.fixed(state.taTempAK, 1)} K", { v -> onUpdate { it.copy(taTempAK = v) } }, "thermal_ta_trans_t")
    }
    ThermalMode.T14_PHASE_TRANSITIONS -> {
      ThermalSlider("Mass m", state.taMassAKg, 0.1f..5f, "${ThermalFmt.fixed(state.taMassAKg, 2)} kg", { v -> onUpdate { it.copy(taMassAKg = v) } }, "thermal_ta_mass")
      ThermalSlider("Latent heat L", state.taLatentKJPerKg, 100f..2500f, "${ThermalFmt.fixed(state.taLatentKJPerKg, 0)} kJ/kg", { v -> onUpdate { it.copy(taLatentKJPerKg = v) } }, "thermal_ta_latent")
      ThermalSlider("Transition T (>273.15 K)", state.taPhaseTransTempK, 274f..600f, "${ThermalFmt.fixed(state.taPhaseTransTempK, 1)} K (${ThermalFmt.fixed(state.taPhaseTransTempK - 273.15, 1)} °C)", { v -> onUpdate { it.copy(taPhaseTransTempK = v) } }, "thermal_ta_trans_t")
    }
    ThermalMode.T15_THERMAL_STRESS -> {
      ThermalSlider("Young's modulus E", state.taYoungGPa, 10f..400f, "${ThermalFmt.fixed(state.taYoungGPa, 0)} GPa", { v -> onUpdate { it.copy(taYoungGPa = v) } }, "thermal_ta_young")
      ThermalSlider("Thermal α", state.taAlphaMicroPerK, 2f..40f, "${ThermalFmt.fixed(state.taAlphaMicroPerK, 1)}×10⁻⁶ /K", { v -> onUpdate { it.copy(taAlphaMicroPerK = v) } }, "thermal_ta_alpha")
      ThermalSlider("Temp change ΔT", state.taDeltaTK, -150f..250f, "${ThermalFmt.fixed(state.taDeltaTK, 0)} K", { v -> onUpdate { it.copy(taDeltaTK = v) } }, "thermal_ta_dt")
      ThermalSlider("Area A", state.taAreaCm2, 1f..50f, "${ThermalFmt.fixed(state.taAreaCm2, 1)} cm²", { v -> onUpdate { it.copy(taAreaCm2 = v) } }, "thermal_ta_area")
    }
    else -> Unit
  }
}

@Composable
private fun HeatTransferControls(
  state: ThermalWorkspaceState,
  onUpdate: ((ThermalWorkspaceState) -> ThermalWorkspaceState) -> Unit,
) {
  when (state.selectedMode) {
    ThermalMode.T16_HEAT_CONDUCTION,
    ThermalMode.T17_THERMAL_CONDUCTIVITY,
    ThermalMode.T18_FOURIERS_LAW,
    ThermalMode.T19_COMPOSITE_SYSTEMS,
    -> {
      ThermalSlider("Conductivity k", state.tbConductivity, 0.05f..50f, "${ThermalFmt.fixed(state.tbConductivity, 2)} W/m·K", { v -> onUpdate { it.copy(tbConductivity = v) } }, "thermal_tb_k")
      ThermalSlider("Thickness L", state.tbThicknessM, 0.02f..0.5f, "${ThermalFmt.fixed(state.tbThicknessM * 100.0, 1)} cm", { v -> onUpdate { it.copy(tbThicknessM = v) } }, "thermal_tb_l")
      ThermalSlider("Area A", state.tbAreaM2, 0.2f..10f, "${ThermalFmt.fixed(state.tbAreaM2, 2)} m²", { v -> onUpdate { it.copy(tbAreaM2 = v) } }, "thermal_tb_area")
      ThermalSlider("T_hot", state.tbTHotK, 300f..800f, "${ThermalFmt.fixed(state.tbTHotK, 0)} K", { v -> onUpdate { it.copy(tbTHotK = v) } }, "thermal_tb_thot")
      ThermalSlider("T_cold", state.tbTColdK, 200f..450f, "${ThermalFmt.fixed(state.tbTColdK, 0)} K", { v -> onUpdate { it.copy(tbTColdK = v) } }, "thermal_tb_tcold")
    }
    ThermalMode.T20_CONVECTION,
    ThermalMode.T21_NATURAL_CONVECTION,
    ThermalMode.T22_FORCED_CONVECTION,
    -> {
      ThermalSlider("Surface T_s", state.tbTHotK, 280f..650f, "${ThermalFmt.fixed(state.tbTHotK, 0)} K", { v -> onUpdate { it.copy(tbTHotK = v) } }, "thermal_tb_ts")
      ThermalSlider("Fluid T_∞", state.tbTColdK, 250f..450f, "${ThermalFmt.fixed(state.tbTColdK, 0)} K", { v -> onUpdate { it.copy(tbTColdK = v) } }, "thermal_tb_tinf")
      ThermalSlider("Area A", state.tbAreaM2, 0.2f..10f, "${ThermalFmt.fixed(state.tbAreaM2, 2)} m²", { v -> onUpdate { it.copy(tbAreaM2 = v) } }, "thermal_tb_area")
      if (state.selectedMode == ThermalMode.T20_CONVECTION) {
        ThermalSlider("Convection h", state.tbConvectionH, 5f..250f, "${ThermalFmt.fixed(state.tbConvectionH, 1)} W/m²·K", { v -> onUpdate { it.copy(tbConvectionH = v) } }, "thermal_tb_h")
      } else {
        ThermalSlider("Char. length / D", state.tbCharLengthM, 0.05f..2.0f, "${ThermalFmt.fixed(state.tbCharLengthM, 2)} m", { v -> onUpdate { it.copy(tbCharLengthM = v) } }, "thermal_tb_char_l")
        if (state.selectedMode == ThermalMode.T22_FORCED_CONVECTION) {
          ThermalSlider("Flow velocity v", state.tbVelocityMPerS, 0.5f..25f, "${ThermalFmt.fixed(state.tbVelocityMPerS, 1)} m/s", { v -> onUpdate { it.copy(tbVelocityMPerS = v) } }, "thermal_tb_vel")
        }
      }
    }
    ThermalMode.T23_THERMAL_RADIATION,
    ThermalMode.T24_STEFAN_BOLTZMANN,
    ThermalMode.T25_WIENS_LAW,
    ThermalMode.T26_KIRCHHOFFS_LAW,
    ThermalMode.T27_BLACKBODY,
    -> {
      ThermalSlider("Temperature T", state.tbRadTempK, 300f..6500f, "${ThermalFmt.fixed(state.tbRadTempK, 0)} K", { v -> onUpdate { it.copy(tbRadTempK = v) } }, "thermal_tb_rad_t")
      ThermalSlider("Emissivity ε", state.tbEmissivity, 0.05f..1.0f, ThermalFmt.fixed(state.tbEmissivity, 2), { v -> onUpdate { it.copy(tbEmissivity = v) } }, "thermal_tb_eps")
      ThermalSlider("Ambient T_env", state.tbAmbientK, 3f..600f, "${ThermalFmt.fixed(state.tbAmbientK, 0)} K", { v -> onUpdate { it.copy(tbAmbientK = v) } }, "thermal_tb_amb")
      ThermalSlider("Surface area A", state.tbAreaM2, 0.1f..5f, "${ThermalFmt.fixed(state.tbAreaM2, 2)} m²", { v -> onUpdate { it.copy(tbAreaM2 = v) } }, "thermal_tb_area")
    }
    ThermalMode.T28_NEWTON_COOLING -> {
      ThermalSlider("Initial T₀", state.tbCoolingT0K, 320f..800f, "${ThermalFmt.fixed(state.tbCoolingT0K, 0)} K", { v -> onUpdate { it.copy(tbCoolingT0K = v) } }, "thermal_tb_cool_t0")
      ThermalSlider("Ambient T_∞", state.tbCoolingTAmbK, 250f..400f, "${ThermalFmt.fixed(state.tbCoolingTAmbK, 0)} K", { v -> onUpdate { it.copy(tbCoolingTAmbK = v) } }, "thermal_tb_cool_tinf")
      ThermalSlider("Surface area A", state.tbCoolingAreaM2, 0.05f..5.0f, "${ThermalFmt.fixed(state.tbCoolingAreaM2, 2)} m²", { v -> onUpdate { it.copy(tbCoolingAreaM2 = v) } }, "thermal_tb_cool_area")
      ThermalSlider("Convection h", state.tbCoolingH, 5f..200f, "${ThermalFmt.fixed(state.tbCoolingH, 1)} W/m²·K", { v -> onUpdate { it.copy(tbCoolingH = v) } }, "thermal_tb_cool_h")
      ThermalSlider("Mass m (ρ = 2700 kg/m³ Al ref)", state.tbCoolingMassKg, 0.1f..10f, "${ThermalFmt.fixed(state.tbCoolingMassKg, 2)} kg", { v -> onUpdate { it.copy(tbCoolingMassKg = v) } }, "thermal_tb_cool_m")
      ThermalSlider("Specific heat c", state.tbCoolingSpecificHeat, 200f..4500f, "${ThermalFmt.fixed(state.tbCoolingSpecificHeat, 0)} J/kg·K", { v -> onUpdate { it.copy(tbCoolingSpecificHeat = v) } }, "thermal_tb_cool_c")
      ThermalSlider("Solid k", state.tbCoolingSolidK, 0.5f..400f, "${ThermalFmt.fixed(state.tbCoolingSolidK, 1)} W/m·K", { v -> onUpdate { it.copy(tbCoolingSolidK = v) } }, "thermal_tb_cool_k")
      ThermalSlider("Elapsed time t", state.tbCoolingTimeS, 5f..600f, "${ThermalFmt.fixed(state.tbCoolingTimeS, 0)} s", { v -> onUpdate { it.copy(tbCoolingTimeS = v) } }, "thermal_tb_time")
    }
    ThermalMode.T29_HEAT_EXCHANGERS -> {
      val colors = LabTokens.colors
      val accent = colors.branches.accentFor(LabBranchId.THERMODYNAMICS)
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
        FilterChip(
          selected = state.tbCounterFlow,
          onClick = { onUpdate { it.copy(tbCounterFlow = true) } },
          label = { Text("Counter-flow") },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.branches.containerFor(accent), selectedLabelColor = accent),
          modifier = Modifier.testTag("thermal_hx_counter"),
        )
        FilterChip(
          selected = !state.tbCounterFlow,
          onClick = { onUpdate { it.copy(tbCounterFlow = false) } },
          label = { Text("Parallel-flow") },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.branches.containerFor(accent), selectedLabelColor = accent),
          modifier = Modifier.testTag("thermal_hx_parallel"),
        )
      }
      ThermalSlider("Hot inlet T_h,in", state.tbHxTHotInK, 300f..800f, "${ThermalFmt.fixed(state.tbHxTHotInK, 0)} K", { v -> onUpdate { it.copy(tbHxTHotInK = v) } }, "thermal_tb_hx_thot")
      ThermalSlider("Cold inlet T_c,in", state.tbHxTColdInK, 200f..550f, "${ThermalFmt.fixed(state.tbHxTColdInK, 0)} K", { v -> onUpdate { it.copy(tbHxTColdInK = v) } }, "thermal_tb_hx_tcold")
      ThermalSlider("Overall U", state.tbOverallU, 20f..800f, "${ThermalFmt.fixed(state.tbOverallU, 0)} W/m²·K", { v -> onUpdate { it.copy(tbOverallU = v) } }, "thermal_tb_u")
      ThermalSlider("Area A", state.tbHxAreaM2, 0.5f..20f, "${ThermalFmt.fixed(state.tbHxAreaM2, 1)} m²", { v -> onUpdate { it.copy(tbHxAreaM2 = v) } }, "thermal_tb_hx_area")
      ThermalSlider("C_hot", state.tbCapHotWPerK, 100f..3000f, "${ThermalFmt.fixed(state.tbCapHotWPerK, 0)} W/K", { v -> onUpdate { it.copy(tbCapHotWPerK = v) } }, "thermal_tb_chot")
      ThermalSlider("C_cold", state.tbCapColdWPerK, 100f..3000f, "${ThermalFmt.fixed(state.tbCapColdWPerK, 0)} W/K", { v -> onUpdate { it.copy(tbCapColdWPerK = v) } }, "thermal_tb_ccold")
    }
    ThermalMode.T30_THERMAL_INSULATION -> {
      ThermalSlider("Insulation k", state.tbInsulK, 0.02f..0.8f, "${ThermalFmt.fixed(state.tbInsulK, 3)} W/m·K", { v -> onUpdate { it.copy(tbInsulK = v) } }, "thermal_tb_insul_k")
      ThermalSlider("Outer h", state.tbConvectionH, 2f..60f, "${ThermalFmt.fixed(state.tbConvectionH, 1)} W/m²·K", { v -> onUpdate { it.copy(tbConvectionH = v) } }, "thermal_tb_h")
      ThermalSlider("Inner radius r₁", state.tbInsulInnerRadiusM, 0.005f..0.04f, "${ThermalFmt.fixed(state.tbInsulInnerRadiusM * 100.0, 2)} cm", { v -> onUpdate { it.copy(tbInsulInnerRadiusM = v) } }, "thermal_tb_r1")
      ThermalSlider("Outer radius r₂", state.tbOuterRadiusM, 0.025f..0.15f, "${ThermalFmt.fixed(state.tbOuterRadiusM * 100.0, 2)} cm", { v -> onUpdate { it.copy(tbOuterRadiusM = v) } }, "thermal_tb_r2")
      ThermalSlider("Inner T_inner", state.tbInsulTInnerK, 300f..800f, "${ThermalFmt.fixed(state.tbInsulTInnerK, 0)} K", { v -> onUpdate { it.copy(tbInsulTInnerK = v) } }, "thermal_tb_insul_ti")
      ThermalSlider("Ambient T_amb", state.tbInsulTAmbientK, 220f..400f, "${ThermalFmt.fixed(state.tbInsulTAmbientK, 0)} K", { v -> onUpdate { it.copy(tbInsulTAmbientK = v) } }, "thermal_tb_insul_ta")
    }
    else -> Unit
  }
}

@Composable
private fun KineticGasControls(
  state: ThermalWorkspaceState,
  onUpdate: ((ThermalWorkspaceState) -> ThermalWorkspaceState) -> Unit,
) {
  when (state.selectedMode) {
    ThermalMode.T32_IDEAL_GAS_EQ,
    ThermalMode.T43_AVOGADROS_LAW,
    ThermalMode.T44_BOYLES_LAW,
    ThermalMode.T45_CHARLES_LAW,
    ThermalMode.T46_GAY_LUSSACS_LAW,
    -> {
      ThermalSlider("Moles n", state.tcMoles, 0.2f..5f, "${ThermalFmt.fixed(state.tcMoles, 2)} mol", { v -> onUpdate { it.copy(tcMoles = v) } }, "thermal_tc_n")
      ThermalSlider("Temperature T", state.tcTempK, 100f..900f, "${ThermalFmt.fixed(state.tcTempK, 0)} K", { v -> onUpdate { it.copy(tcTempK = v) } }, "thermal_tc_t")
      ThermalSlider("Volume V", state.tcVolumeL, 2f..60f, "${ThermalFmt.fixed(state.tcVolumeL, 1)} L", { v -> onUpdate { it.copy(tcVolumeL = v) } }, "thermal_tc_v")
    }
    ThermalMode.T47_DALTONS_LAW -> {
      ThermalSlider("N₂ moles", state.tcMixN1, 0f..3f, "${ThermalFmt.fixed(state.tcMixN1, 2)} mol", { v -> onUpdate { it.copy(tcMixN1 = v) } }, "thermal_tc_n1")
      ThermalSlider("O₂ moles", state.tcMixN2, 0f..3f, "${ThermalFmt.fixed(state.tcMixN2, 2)} mol", { v -> onUpdate { it.copy(tcMixN2 = v) } }, "thermal_tc_n2")
      ThermalSlider("Ar moles", state.tcMixN3, 0f..2f, "${ThermalFmt.fixed(state.tcMixN3, 2)} mol", { v -> onUpdate { it.copy(tcMixN3 = v) } }, "thermal_tc_n3")
      ThermalSlider("Volume V", state.tcVolumeL, 5f..60f, "${ThermalFmt.fixed(state.tcVolumeL, 1)} L", { v -> onUpdate { it.copy(tcVolumeL = v) } }, "thermal_tc_v")
      ThermalSlider("Temperature T", state.tcTempK, 150f..700f, "${ThermalFmt.fixed(state.tcTempK, 0)} K", { v -> onUpdate { it.copy(tcTempK = v) } }, "thermal_tc_t")
    }
    ThermalMode.T48_REAL_GASES,
    ThermalMode.T49_VAN_DER_WAALS,
    ThermalMode.T50_COMPRESSIBILITY_FACTOR,
    -> {
      ThermalSlider("Temperature T", state.tcTempK, 180f..750f, "${ThermalFmt.fixed(state.tcTempK, 0)} K", { v -> onUpdate { it.copy(tcTempK = v) } }, "thermal_tc_t")
      ThermalSlider("Moles n", state.tcMoles, 0.2f..5f, "${ThermalFmt.fixed(state.tcMoles, 2)} mol", { v -> onUpdate { it.copy(tcMoles = v) } }, "thermal_tc_n")
      ThermalSlider("Attraction a", state.tcVdWa, 0.0f..1.2f, "${ThermalFmt.fixed(state.tcVdWa, 3)} Pa·m⁶/mol²", { v -> onUpdate { it.copy(tcVdWa = v) } }, "thermal_tc_a")
      ThermalSlider("Covolume b", state.tcVdWbLPerMol, 0.0f..0.12f, "${ThermalFmt.fixed(state.tcVdWbLPerMol, 4)} L/mol", { v -> onUpdate { it.copy(tcVdWbLPerMol = v) } }, "thermal_tc_b")
      ThermalSlider("Volume V", state.tcVolumeL, 0.5f..25f, "${ThermalFmt.fixed(state.tcVolumeL, 2)} L", { v -> onUpdate { it.copy(tcVolumeL = v) } }, "thermal_tc_v")
    }
    else -> {
      ThermalSlider("Temperature T", state.tcTempK, 100f..1500f, "${ThermalFmt.fixed(state.tcTempK, 0)} K", { v -> onUpdate { it.copy(tcTempK = v) } }, "thermal_tc_t")
      ThermalSlider("Molar mass M", state.tcMolarMassG, 2f..131f, "${ThermalFmt.fixed(state.tcMolarMassG, 1)} g/mol", { v -> onUpdate { it.copy(tcMolarMassG = v) } }, "thermal_tc_m")
      ThermalSlider("Pressure P", state.tcPressureKPa, 10f..500f, "${ThermalFmt.fixed(state.tcPressureKPa, 1)} kPa", { v -> onUpdate { it.copy(tcPressureKPa = v) } }, "thermal_tc_p")
      if (state.selectedMode == ThermalMode.T41_MEAN_FREE_PATH || state.selectedMode == ThermalMode.T42_COLLISION_FREQUENCY) {
        ThermalSlider("Collision diameter d", state.tcDiameterPm, 200f..600f, "${ThermalFmt.fixed(state.tcDiameterPm, 0)} pm", { v -> onUpdate { it.copy(tcDiameterPm = v) } }, "thermal_tc_d")
      }
      ThermalSlider("Degrees of freedom f", state.tcDegreesOfFreedom, 3f..7f, ThermalFmt.fixed(state.tcDegreesOfFreedom, 0), { v -> onUpdate { it.copy(tcDegreesOfFreedom = Math.round(v).toDouble()) } }, "thermal_tc_dof", steps = 3)
    }
  }
}
