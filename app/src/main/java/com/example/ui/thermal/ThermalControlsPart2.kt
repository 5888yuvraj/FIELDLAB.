package com.example.ui.thermal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import com.example.physics.thermal.ThermalFmt
import com.example.ui.designsystem.LabTokens

/** Real-parameter control panels for Branch T Groups T-D (T51–T80) and T-E (T81–T105). */
@Composable
fun ThermalControlsPart2(
  state: ThermalWorkspaceState,
  onUpdate: ((ThermalWorkspaceState) -> ThermalWorkspaceState) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xxs)) {
    when (state.selectedMode.group) {
      ThermalModeGroup.LAWS_CYCLES -> LawsAndCyclesControls(state, onUpdate)
      ThermalModeGroup.STAT_MECH -> StatMechControls(state, onUpdate)
      else -> Unit
    }
  }
}

@Composable
private fun LawsAndCyclesControls(
  state: ThermalWorkspaceState,
  onUpdate: ((ThermalWorkspaceState) -> ThermalWorkspaceState) -> Unit,
) {
  when (state.selectedMode) {
    ThermalMode.T62_CYCLIC_PROCESSES,
    ThermalMode.T63_HEAT_ENGINES,
    ThermalMode.T64_CARNOT_CYCLE,
    ThermalMode.T65_CARNOT_EFFICIENCY,
    ThermalMode.T66_REFRIGERATORS,
    ThermalMode.T67_HEAT_PUMPS,
    ThermalMode.T68_COP,
    -> {
      ThermalSlider("Hot reservoir T_H", state.tdTHotK, 350f..1400f, "${ThermalFmt.fixed(state.tdTHotK, 0)} K", { v -> onUpdate { it.copy(tdTHotK = v) } }, "thermal_td_thot")
      ThermalSlider("Cold reservoir T_C", state.tdTColdK, 150f..550f, "${ThermalFmt.fixed(state.tdTColdK, 0)} K", { v -> onUpdate { it.copy(tdTColdK = v) } }, "thermal_td_tcold")
      val heatLabel = when (state.selectedMode) {
        ThermalMode.T66_REFRIGERATORS -> "Cold load Q_C"
        ThermalMode.T67_HEAT_PUMPS -> "Heat load Q_H"
        ThermalMode.T68_COP -> "Reference load Q"
        else -> "Heat input Q_H"
      }
      ThermalSlider(heatLabel, state.tdHeatInKJ, 1f..50f, "${ThermalFmt.fixed(state.tdHeatInKJ, 1)} kJ", { v -> onUpdate { it.copy(tdHeatInKJ = v) } }, "thermal_td_qin")
      if (state.selectedMode != ThermalMode.T68_COP) {
        ThermalSlider("Compression ratio r", state.tdCompRatio, 2f..20f, ThermalFmt.fixed(state.tdCompRatio, 1), { v -> onUpdate { it.copy(tdCompRatio = v) } }, "thermal_td_r")
      }
    }
    ThermalMode.T69_SECOND_LAW,
    ThermalMode.T70_ENTROPY,
    ThermalMode.T71_ENTROPY_CHANGES,
    ThermalMode.T72_REVERSIBLE,
    ThermalMode.T74_THIRD_LAW,
    -> {
      ThermalSlider("Moles n", state.tdMoles, 0.2f..5f, "${ThermalFmt.fixed(state.tdMoles, 2)} mol", { v -> onUpdate { it.copy(tdMoles = v) } }, "thermal_td_n")
      ThermalSlider("Initial T₁", state.tdT1K, 10f..600f, "${ThermalFmt.fixed(state.tdT1K, 0)} K", { v -> onUpdate { it.copy(tdT1K = v) } }, "thermal_td_t1")
      if (state.selectedMode == ThermalMode.T74_THIRD_LAW) {
        ThermalSlider("Debye Θ_D", state.tdDebyeTempK, 80f..800f, "${ThermalFmt.fixed(state.tdDebyeTempK, 0)} K", { v -> onUpdate { it.copy(tdDebyeTempK = v) } }, "thermal_td_debye")
      } else {
        ThermalSlider("Final T₂", state.tdT2K, 100f..900f, "${ThermalFmt.fixed(state.tdT2K, 0)} K", { v -> onUpdate { it.copy(tdT2K = v) } }, "thermal_td_t2")
        ThermalSlider("Initial V₁", state.tdV1L, 2f..30f, "${ThermalFmt.fixed(state.tdV1L, 1)} L", { v -> onUpdate { it.copy(tdV1L = v) } }, "thermal_td_v1")
        ThermalSlider("Final V₂", state.tdV2L, 2f..60f, "${ThermalFmt.fixed(state.tdV2L, 1)} L", { v -> onUpdate { it.copy(tdV2L = v) } }, "thermal_td_v2")
      }
    }
    ThermalMode.T75_POTENTIALS,
    ThermalMode.T76_ENTHALPY,
    ThermalMode.T77_HELMHOLTZ,
    ThermalMode.T78_GIBBS,
    -> {
      ThermalSlider("Internal energy U", state.tdPotentialUKJ, -10f..40f, "${ThermalFmt.fixed(state.tdPotentialUKJ, 1)} kJ", { v -> onUpdate { it.copy(tdPotentialUKJ = v) } }, "thermal_td_u")
      ThermalSlider("Entropy S", state.tdEntropyJPerK, 0f..60f, "${ThermalFmt.fixed(state.tdEntropyJPerK, 1)} J/K", { v -> onUpdate { it.copy(tdEntropyJPerK = v) } }, "thermal_td_s")
      ThermalSlider("Temperature T", state.tdT1K, 100f..800f, "${ThermalFmt.fixed(state.tdT1K, 0)} K", { v -> onUpdate { it.copy(tdT1K = v) } }, "thermal_td_t1")
      ThermalSlider("Pressure P", state.tdPressureKPa, 20f..800f, "${ThermalFmt.fixed(state.tdPressureKPa, 0)} kPa", { v -> onUpdate { it.copy(tdPressureKPa = v) } }, "thermal_td_p")
      ThermalSlider("Volume V", state.tdV1L, 1f..50f, "${ThermalFmt.fixed(state.tdV1L, 1)} L", { v -> onUpdate { it.copy(tdV1L = v) } }, "thermal_td_v1")
    }
    ThermalMode.T79_MAXWELL_RELATIONS -> {
      ThermalSlider("Moles n", state.tdMoles, 0.2f..5f, "${ThermalFmt.fixed(state.tdMoles, 2)} mol", { v -> onUpdate { it.copy(tdMoles = v) } }, "thermal_td_n")
      ThermalSlider("Temperature T", state.tdT1K, 150f..700f, "${ThermalFmt.fixed(state.tdT1K, 0)} K", { v -> onUpdate { it.copy(tdT1K = v) } }, "thermal_td_t1")
      ThermalSlider("Volume V", state.tdV1L, 2f..50f, "${ThermalFmt.fixed(state.tdV1L, 1)} L", { v -> onUpdate { it.copy(tdV1L = v) } }, "thermal_td_v1")
      ThermalSlider("Degrees of freedom f", state.tdDof, 3f..6f, ThermalFmt.fixed(state.tdDof, 0), { v -> onUpdate { it.copy(tdDof = Math.round(v).toDouble()) } }, "thermal_td_dof", steps = 2)
    }
    ThermalMode.T80_JOULE_THOMSON -> {
      ThermalSlider("Temperature T", state.tdJtTempK, 200f..2800f, "${ThermalFmt.fixed(state.tdJtTempK, 0)} K", { v -> onUpdate { it.copy(tdJtTempK = v) } }, "thermal_td_jt_t")
      ThermalSlider("VdW attraction a", state.tdJtVdWa, 0.0f..1.2f, "${ThermalFmt.fixed(state.tdJtVdWa, 3)} Pa·m⁶/mol²", { v -> onUpdate { it.copy(tdJtVdWa = v) } }, "thermal_td_a")
      ThermalSlider("VdW covolume b", state.tdJtVdWbLPerMol, 0.0f..0.10f, "${ThermalFmt.fixed(state.tdJtVdWbLPerMol, 4)} L/mol", { v -> onUpdate { it.copy(tdJtVdWbLPerMol = v) } }, "thermal_td_b")
      ThermalSlider("Molar volume V_m", state.tdJtMolarVolL, 0.05f..40f, "${ThermalFmt.fixed(state.tdJtMolarVolL, 2)} L/mol", { v -> onUpdate { it.copy(tdJtMolarVolL = v) } }, "thermal_td_v1")
    }
    else -> {
      val showT2 = state.selectedMode == ThermalMode.T58_ISOBARIC ||
        state.selectedMode == ThermalMode.T59_ISOCHORIC ||
        state.selectedMode == ThermalMode.T51_SYSTEMS ||
        state.selectedMode == ThermalMode.T52_STATE_VARIABLES ||
        state.selectedMode == ThermalMode.T53_INTERNAL_ENERGY ||
        state.selectedMode == ThermalMode.T54_HEAT_AND_WORK ||
        state.selectedMode == ThermalMode.T55_FIRST_LAW
      ThermalSlider("Moles n", state.tdMoles, 0.2f..4f, "${ThermalFmt.fixed(state.tdMoles, 2)} mol", { v -> onUpdate { it.copy(tdMoles = v) } }, "thermal_td_n")
      ThermalSlider("Initial T₁", state.tdT1K, 150f..700f, "${ThermalFmt.fixed(state.tdT1K, 0)} K", { v -> onUpdate { it.copy(tdT1K = v) } }, "thermal_td_t1")
      ThermalSlider("Initial V₁", state.tdV1L, 2f..30f, "${ThermalFmt.fixed(state.tdV1L, 1)} L", { v -> onUpdate { it.copy(tdV1L = v) } }, "thermal_td_v1")
      if (showT2) {
        ThermalSlider("Final T₂", state.tdT2K, 150f..900f, "${ThermalFmt.fixed(state.tdT2K, 0)} K", { v -> onUpdate { it.copy(tdT2K = v) } }, "thermal_td_t2")
      }
      if (state.selectedMode != ThermalMode.T58_ISOBARIC && state.selectedMode != ThermalMode.T59_ISOCHORIC) {
        ThermalSlider("Final V₂", state.tdV2L, 3f..60f, "${ThermalFmt.fixed(state.tdV2L, 1)} L", { v -> onUpdate { it.copy(tdV2L = v) } }, "thermal_td_v2")
      }
      if (state.selectedMode == ThermalMode.T60_POLYTROPIC) {
        ThermalSlider("Polytropic index n", state.tdPolyIndex, 0.0f..2.2f, ThermalFmt.fixed(state.tdPolyIndex, 2), { v -> onUpdate { it.copy(tdPolyIndex = v) } }, "thermal_td_poly")
      }
    }
  }
}

@Composable
private fun StatMechControls(
  state: ThermalWorkspaceState,
  onUpdate: ((ThermalWorkspaceState) -> ThermalWorkspaceState) -> Unit,
) {
  when (state.selectedMode) {
    ThermalMode.T81_MICROSTATES -> {
      ThermalSlider(
        "Spins N",
        state.teSpinN.toDouble(),
        6f..60f,
        state.teSpinN.toString(),
        { v ->
          onUpdate { cur ->
            val nextN = Math.round(v).toInt().coerceIn(6, 60)
            cur.copy(teSpinN = nextN, teSpinUpK = cur.teSpinUpK.coerceIn(0, nextN))
          }
        },
        "thermal_te_spin_n",
      )
      ThermalSlider(
        "Spins up k (0..${state.teSpinN})",
        state.teSpinUpK.toDouble(),
        0f..state.teSpinN.toFloat(),
        state.teSpinUpK.toString(),
        { v -> onUpdate { it.copy(teSpinUpK = Math.round(v).toInt().coerceIn(0, it.teSpinN)) } },
        "thermal_te_spin_k",
      )
    }
    ThermalMode.T82_STAT_ENTROPY,
    ThermalMode.T86_MICROCANONICAL,
    -> {
      ThermalSlider("Oscillators / Spins N", state.teOscillatorsN.toDouble(), 6f..60f, state.teOscillatorsN.toString(), { v -> onUpdate { it.copy(teOscillatorsN = Math.round(v).toInt()) } }, "thermal_te_n")
      ThermalSlider("Energy quanta q", state.teQuantaQ.toDouble(), 2f..80f, state.teQuantaQ.toString(), { v -> onUpdate { it.copy(teQuantaQ = Math.round(v).toInt()) } }, "thermal_te_q")
    }
    ThermalMode.T83_BOLTZMANN_DIST,
    ThermalMode.T84_PARTITION_FN,
    ThermalMode.T85_CANONICAL,
    ThermalMode.T92_FLUCTUATIONS,
    -> {
      ThermalSlider("Temperature T", state.teTempK, 50f..1500f, "${ThermalFmt.fixed(state.teTempK, 0)} K", { v -> onUpdate { it.copy(teTempK = v) } }, "thermal_te_t")
      ThermalSlider("Level spacing ΔE", state.teGapMeV, 5f..100f, "${ThermalFmt.fixed(state.teGapMeV, 0)} meV", { v -> onUpdate { it.copy(teGapMeV = v) } }, "thermal_te_gap")
      if (state.selectedMode == ThermalMode.T92_FLUCTUATIONS) {
        ThermalSlider("Subsystem size N", state.teParticleCount.toDouble(), 10f..1000f, state.teParticleCount.toString(), { v -> onUpdate { it.copy(teParticleCount = Math.round(v).toInt()) } }, "thermal_te_count")
      }
    }
    ThermalMode.T87_GRAND_CANONICAL,
    ThermalMode.T88_FERMI_DIRAC,
    ThermalMode.T89_BOSE_EINSTEIN,
    ThermalMode.T90_CLASSICAL_MB,
    ThermalMode.T91_CHEMICAL_POTENTIAL,
    ThermalMode.T105_QUANTUM_STAT_MECH,
    -> {
      ThermalSlider("Temperature T", state.teTempK, 50f..1500f, "${ThermalFmt.fixed(state.teTempK, 0)} K", { v -> onUpdate { it.copy(teTempK = v) } }, "thermal_te_t")
      if (state.selectedMode == ThermalMode.T87_GRAND_CANONICAL) {
        ThermalSlider("Chemical potential μ", state.teMuMeV, -50f..80f, "${ThermalFmt.fixed(state.teMuMeV, 1)} meV", { v -> onUpdate { it.copy(teMuMeV = v) } }, "thermal_te_mu_mev")
      } else if (state.selectedMode != ThermalMode.T105_QUANTUM_STAT_MECH) {
        ThermalSlider("μ / (k_B T)", state.teMuOverKBT, -2.0f..2.0f, ThermalFmt.fixed(state.teMuOverKBT, 2), { v -> onUpdate { it.copy(teMuOverKBT = v) } }, "thermal_te_mu")
      }
    }
    ThermalMode.T93_PHASE_DIAGRAMS,
    ThermalMode.T94_CRITICAL_PHENOMENA,
    ThermalMode.T95_CRITICAL_EXPONENTS,
    -> {
      val tRange = if (state.selectedMode == ThermalMode.T93_PHASE_DIAGRAMS) 190f..500f else 150f..550f
      ThermalSlider("Temperature T", state.teTempK, tRange, "${ThermalFmt.fixed(state.teTempK, 0)} K", { v -> onUpdate { it.copy(teTempK = v) } }, "thermal_te_t")
      if (state.selectedMode != ThermalMode.T93_PHASE_DIAGRAMS) {
        ThermalSlider("Critical T_c", state.teCriticalTempK, 200f..500f, "${ThermalFmt.fixed(state.teCriticalTempK, 0)} K", { v -> onUpdate { it.copy(teCriticalTempK = v) } }, "thermal_te_tc")
      }
    }
    ThermalMode.T96_ISING_MODEL,
    ThermalMode.T97_LATTICE_GAS,
    -> {
      ThermalSlider("Temperature T", state.teTempK, 80f..550f, "${ThermalFmt.fixed(state.teTempK, 0)} K", { v -> onUpdate { it.copy(teTempK = v) } }, "thermal_te_t")
      ThermalSlider("Coupling J / k_B", state.teCouplingOverKB, 40f..220f, "${ThermalFmt.fixed(state.teCouplingOverKB, 0)} K", { v -> onUpdate { it.copy(teCouplingOverKB = v) } }, "thermal_te_j")
      ThermalSlider("Field h / k_B", state.teFieldOverKB, -50f..50f, "${ThermalFmt.fixed(state.teFieldOverKB, 0)} K", { v -> onUpdate { it.copy(teFieldOverKB = v) } }, "thermal_te_h")
      ThermalSlider("Lattice size L", state.teLatticeSize.toDouble(), 6f..16f, "${state.teLatticeSize}×${state.teLatticeSize}", { v -> onUpdate { it.copy(teLatticeSize = Math.round(v).toInt()) } }, "thermal_te_l")
    }
    ThermalMode.T98_BROWNIAN,
    ThermalMode.T99_LANGEVIN,
    ThermalMode.T100_FDT,
    -> {
      ThermalSlider("Temperature T", state.teTempK, 100f..800f, "${ThermalFmt.fixed(state.teTempK, 0)} K", { v -> onUpdate { it.copy(teTempK = v) } }, "thermal_te_t")
      ThermalSlider("log₁₀(γ / kg·s⁻¹)", state.teFrictionLog10, -9.5f..-7.0f, ThermalFmt.fixed(state.teFrictionLog10, 2), { v -> onUpdate { it.copy(teFrictionLog10 = v) } }, "thermal_te_gamma")
      ThermalSlider("Diffusion time t", state.teBrownianTimeS, 0.2f..10f, "${ThermalFmt.fixed(state.teBrownianTimeS, 1)} s", { v -> onUpdate { it.copy(teBrownianTimeS = v) } }, "thermal_te_time")
    }
    else -> {
      ThermalSlider("Temperature T", state.teTempK, 50f..1000f, "${ThermalFmt.fixed(state.teTempK, 0)} K", { v -> onUpdate { it.copy(teTempK = v) } }, "thermal_te_t")
      if (state.selectedMode == ThermalMode.T101_NONEQUILIBRIUM) {
        ThermalSlider("Hot bath T_H", state.teNonEqTHotK, 100f..1200f, "${ThermalFmt.fixed(state.teNonEqTHotK, 0)} K", { v -> onUpdate { it.copy(teNonEqTHotK = v) } }, "thermal_te_noneq_thot")
        ThermalSlider("Conductance κ", state.teNonEqConductanceWPerK, 0.1f..20f, "${ThermalFmt.fixed(state.teNonEqConductanceWPerK, 1)} W/K", { v -> onUpdate { it.copy(teNonEqConductanceWPerK = v) } }, "thermal_te_kappa")
      }
      if (state.selectedMode == ThermalMode.T103_INFO_ENTROPY) {
        ThermalSlider("Parameter p", state.teProbP, 0.02f..0.98f, ThermalFmt.fixed(state.teProbP, 2), { v -> onUpdate { it.copy(teProbP = v) } }, "thermal_te_p")
      }
      if (state.selectedMode == ThermalMode.T104_LANDAUER) {
        ThermalSlider("Bits erased", state.teBitsErased, 1f..64f, "${ThermalFmt.fixed(state.teBitsErased, 0)} bits", { v -> onUpdate { it.copy(teBitsErased = v) } }, "thermal_te_bits")
      }
      if (state.selectedMode == ThermalMode.T102_MICRO_ENGINES) {
        ThermalSlider("Hot bath T_H", state.teOttoTHotK, 100f..1200f, "${ThermalFmt.fixed(state.teOttoTHotK, 0)} K", { v -> onUpdate { it.copy(teOttoTHotK = v) } }, "thermal_te_otto_thot")
        ThermalSlider("Compression ω_H/ω_C", state.teOttoFreqRatio, 1.05f..3.0f, ThermalFmt.fixed(state.teOttoFreqRatio, 2), { v -> onUpdate { it.copy(teOttoFreqRatio = v) } }, "thermal_te_otto_ratio")
      }
    }
  }
}
