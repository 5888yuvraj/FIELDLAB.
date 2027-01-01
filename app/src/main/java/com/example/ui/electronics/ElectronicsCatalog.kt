package com.example.ui.electronics

import androidx.annotation.StringRes
import com.example.R

enum class ElectronicsGroup(@StringRes val labelRes: Int) {
  ALL(R.string.elec_group_all),
  SEMICONDUCTORS(R.string.elec_group_semiconductors),
  DIODES(R.string.elec_group_diodes),
  TRANSISTORS_ANALOG(R.string.elec_group_analog),
  DIGITAL_SENSORS(R.string.elec_group_digital),
  NETWORKS(R.string.elec_group_networks),
  SYSTEMS_FILTERS(R.string.elec_group_systems),
  POWER_SIGNAL_SPICE(R.string.elec_group_power_spice),
}

enum class ElectronicsInspectorTab(@StringRes val labelRes: Int) {
  CONTROLS(R.string.current_tab_controls),
  METRICS(R.string.current_tab_metrics),
  THEORY(R.string.current_tab_theory),
}

/**
 * Exact 43 authoritative Branch C modes implemented in Electronics & Networks (`C76–C118`):
 * - C-E (`C76–C100`): all 25 Electronic Components and Semiconductor Physics concepts.
 * - C-F (`C101–C118`): all 18 Advanced Circuit Engineering concepts.
 */
enum class ElectronicsMode(
  val curriculumId: String,
  val group: ElectronicsGroup,
  @StringRes val titleRes: Int,
  @StringRes val shortLabelRes: Int,
  @StringRes val summaryRes: Int,
  val formula: String,
  val engineName: String,
  val assumptions: String,
  val contentTestTag: String,
) {
  // --- Semiconductors (C76–C79) ---
  SEMICONDUCTOR_FUNDAMENTALS("C76", ElectronicsGroup.SEMICONDUCTORS, R.string.elec_c76_title, R.string.elec_c76_short, R.string.elec_c76_summary,
    "f(E) = 1 / (1 + exp((E − E_F)/k_B T))", "SemiconductorsAndDiodesFacade + CondensedMatterEngine",
    "Idealized parabolic band-gap classification and Fermi–Dirac probability; not a full DFT band solver.", "c76_semiconductor_fundamentals_mode_content"),
  INTRINSIC_SEMICONDUCTORS("C77", ElectronicsGroup.SEMICONDUCTORS, R.string.elec_c77_title, R.string.elec_c77_short, R.string.elec_c77_summary,
    "n_i = √(N_c N_v) e^{−E_g/(2k_B T)},  σ = q n_i (μ_e + μ_h)", "CondensedMatterEngine.intrinsicSemiconductor",
    "Non-degenerate Maxwell–Boltzmann parabolic band model (requires E_g ≫ k_B T).", "c77_intrinsic_semiconductors_mode_content"),
  EXTRINSIC_SEMICONDUCTORS("C78", ElectronicsGroup.SEMICONDUCTORS, R.string.elec_c78_title, R.string.elec_c78_short, R.string.elec_c78_summary,
    "n − p = N_d − N_a,  n·p = n_i²", "CondensedMatterEngine.extrinsicSemiconductor",
    "Complete dopant ionization assumed; flags freeze-out (<170 K), intrinsic, and degeneracy regimes.", "c78_extrinsic_semiconductors_mode_content"),
  P_TYPE_N_TYPE("C79", ElectronicsGroup.SEMICONDUCTORS, R.string.elec_c79_title, R.string.elec_c79_short, R.string.elec_c79_summary,
    "E_F − E_i = k_B T ln(n / n_i)", "CondensedMatterEngine.extrinsicSemiconductor",
    "Compares donor-doped N-type and acceptor-doped P-type carrier balance and Fermi-level shift.", "c79_p_type_n_type_mode_content"),

  // --- PN Junction, Diodes & Rectifier Circuits (C80–C85) ---
  PN_JUNCTION("C80", ElectronicsGroup.DIODES, R.string.elec_c80_title, R.string.elec_c80_short, R.string.elec_c80_summary,
    "W = √[(2ε/q)((N_a+N_d)/(N_a N_d))(V_bi − V_a)]", "SemiconductorsAndDiodesFacade + PhysicalConstants",
    "Ideal abrupt Silicon PN junction under full depletion; flags strong forward injection near V_bi.", "c80_pn_junction_mode_content"),
  DIODES("C81", ElectronicsGroup.DIODES, R.string.elec_c81_title, R.string.elec_c81_short, R.string.elec_c81_summary,
    "I = I_s (exp(V / nV_T) − 1),  r_d = dV/dI", "ShockleyDiodeDevice",
    "Numerically stabilized Shockley diode equation with SPICE pnjlim clamping and G_min leakage.", "c81_diodes_mode_content"),
  ZENER_DIODES("C82", ElectronicsGroup.DIODES, R.string.elec_c82_title, R.string.elec_c82_short, R.string.elec_c82_summary,
    "V_out = V_z + I_z r_z  (I_zk ≤ I_z, P_z ≤ P_max)", "SemiconductorsAndDiodesFacade",
    "Shunt voltage regulator valid only inside knee-current and max power limits.", "c82_zener_diodes_mode_content"),
  LEDS("C83", ElectronicsGroup.DIODES, R.string.elec_c83_title, R.string.elec_c83_short, R.string.elec_c83_summary,
    "R_s = (V_s − V_f)/I_f,  E_ph = hc/λ", "SemiconductorsAndDiodesFacade + ShockleyDiodeDevice",
    "Simplified relative optical flux with mild thermal droop; excludes full photonic cavity modeling.", "c83_leds_mode_content"),
  PHOTODIODES("C84", ElectronicsGroup.DIODES, R.string.elec_c84_title, R.string.elec_c84_short, R.string.elec_c84_summary,
    "I = I_d(V) − I_ph,  R(λ) = ηqλ/(hc)", "SemiconductorsAndDiodesFacade + ShockleyDiodeDevice",
    "Illuminated diode model comparing photovoltaic (0 V) and photoconductive (reverse-bias) operation.", "c84_photodiodes_mode_content"),
  RECTIFIER_CIRCUITS("C85", ElectronicsGroup.DIODES, R.string.elec_c85_title, R.string.elec_c85_short, R.string.elec_c85_summary,
    "TUF: HW 0.287 | CT 0.693 | Bridge 0.812", "GeneratorsAndRectifiersFacade + CircuitAnalysisEngine",
    "Circuit-level comparison extending C74 with secondary RMS rating, PIV, TUF, and optional C-filter ripple.", "c85_rectifier_circuits_mode_content"),

  // --- Transistors & Analog Electronics (C86–C93) ---
  BJT("C86", ElectronicsGroup.TRANSISTORS_ANALOG, R.string.elec_c86_title, R.string.elec_c86_short, R.string.elec_c86_summary,
    "I_C = β I_B,  I_E = I_B + I_C,  α = β/(β+1)", "AnalogElectronicsFacade",
    "Smooth active/saturation/cutoff output curves with Early voltage slope (V_A = 80 V).", "c86_bjt_mode_content"),
  TRANSISTOR_BIASING("C87", ElectronicsGroup.TRANSISTORS_ANALOG, R.string.elec_c87_title, R.string.elec_c87_short, R.string.elec_c87_summary,
    "V_CE = V_CC − I_C(R_C + R_E)", "AnalogElectronicsFacade",
    "Compares Fixed, Collector-Feedback, and Voltage-Divider Q-point stability for 2× β variation.", "c87_transistor_biasing_mode_content"),
  TRANSISTOR_AMPLIFIERS("C88", ElectronicsGroup.TRANSISTORS_ANALOG, R.string.elec_c88_title, R.string.elec_c88_short, R.string.elec_c88_summary,
    "g_m = I_CQ/V_T,  r_π = β/g_m", "AnalogElectronicsFacade",
    "Hybrid-π small-signal midband model valid for small excitation (|v_in| ≤ 15 mV).", "c88_transistor_amplifiers_mode_content"),
  FET("C89", ElectronicsGroup.TRANSISTORS_ANALOG, R.string.elec_c89_title, R.string.elec_c89_short, R.string.elec_c89_summary,
    "I_D = I_DSS(1 − V_GS/V_P)²  (JFET)", "AnalogElectronicsFacade",
    "Compares depletion JFET and enhancement MOSFET channel control and transconductance.", "c89_fet_mode_content"),
  MOSFETS("C90", ElectronicsGroup.TRANSISTORS_ANALOG, R.string.elec_c90_title, R.string.elec_c90_short, R.string.elec_c90_summary,
    "I_D = ½ k_n (V_GS − V_th)² (1 + λ V_DS)", "AnalogElectronicsFacade",
    "Bounded Shichman–Hodges long-channel model excluding subthreshold leakage and velocity saturation.", "c90_mosfets_mode_content"),
  OP_AMPS("C91", ElectronicsGroup.TRANSISTORS_ANALOG, R.string.elec_c91_title, R.string.elec_c91_short, R.string.elec_c91_summary,
    "V_out = clamp(A_ol (V_+ − V_−), ±V_rail)", "AnalogElectronicsFacade + MnaCircuitSolver",
    "Solved via MNA using finite open-loop VCVS gain, input offset V_os, and supply-rail saturation.", "c91_op_amps_mode_content"),
  COMPARATORS("C92", ElectronicsGroup.TRANSISTORS_ANALOG, R.string.elec_c92_title, R.string.elec_c92_short, R.string.elec_c92_summary,
    "V_TH = V_ref + ΔV/2,  V_TL = V_ref − ΔV/2", "AnalogElectronicsFacade",
    "Demonstrates Schmitt hysteresis chatter rejection; notes dedicated comparator vs op-amp slew/output stage.", "c92_comparators_mode_content"),
  OSCILLATORS("C93", ElectronicsGroup.TRANSISTORS_ANALOG, R.string.elec_c93_title, R.string.elec_c93_short, R.string.elec_c93_summary,
    "Barkhausen: |Aβ| ≥ 1, ∠Aβ = 0° (startup)", "AnalogElectronicsFacade",
    "Barkhausen is necessary, not sufficient for stable amplitude; nonlinear envelope limiting shown.", "c93_oscillators_mode_content"),

  // --- Digital, Conversion, IC & Sensors (C94–C100) ---
  LOGIC_GATES("C94", ElectronicsGroup.DIGITAL_SENSORS, R.string.elec_c94_title, R.string.elec_c94_short, R.string.elec_c94_summary,
    "NOT, AND, OR, NAND, NOR, XOR, XNOR", "DigitalAndSensorsFacade",
    "Ideal Boolean logic with deterministic lumped propagation delay t_pd on input transitions.", "c94_logic_gates_mode_content"),
  FLIP_FLOPS("C95", ElectronicsGroup.DIGITAL_SENSORS, R.string.elec_c95_title, R.string.elec_c95_short, R.string.elec_c95_summary,
    "SR, JK, D, T positive-edge triggered", "DigitalAndSensorsFacade",
    "Characteristic state transitions with forbidden SR=(1,1) flag and nominal setup/hold windows.", "c95_flip_flops_mode_content"),
  DIGITAL_COUNTERS("C96", ElectronicsGroup.DIGITAL_SENSORS, R.string.elec_c96_title, R.string.elec_c96_short, R.string.elec_c96_summary,
    "Q_{k+1} = (Q_k ± 1) mod N", "DigitalAndSensorsFacade",
    "4-bit bounded Modulo-N state sequence comparing synchronous and ripple propagation skew.", "c96_digital_counters_mode_content"),
  ADC("C97", ElectronicsGroup.DIGITAL_SENSORS, R.string.elec_c97_title, R.string.elec_c97_short, R.string.elec_c97_summary,
    "LSB = V_ref/2^N,  SQNR = 6.02N + 1.76 dB", "DigitalAndSensorsFacade",
    "Ideal uniform quantization and Nyquist aliasing check; excludes DNL/INL and aperture jitter.", "c97_adc_mode_content"),
  DAC("C98", ElectronicsGroup.DIGITAL_SENSORS, R.string.elec_c98_title, R.string.elec_c98_short, R.string.elec_c98_summary,
    "V_out = V_ref · (code / 2^N)", "DigitalAndSensorsFacade + MnaCircuitSolver",
    "R–2R ladder output verified directly by MNA DC solve alongside ideal binary-weighted levels.", "c98_dac_mode_content"),
  IC_FUNDAMENTALS("C99", ElectronicsGroup.DIGITAL_SENSORS, R.string.elec_c99_title, R.string.elec_c99_short, R.string.elec_c99_summary,
    "T_j = T_a + P_tot · θ_JA", "DigitalAndSensorsFacade",
    "Educational functional blocks, integration scale, thermal budget, and conceptual planar process flow.", "c99_ic_fundamentals_mode_content"),
  SENSORS_TRANSDUCERS("C100", ElectronicsGroup.DIGITAL_SENSORS, R.string.elec_c100_title, R.string.elec_c100_short, R.string.elec_c100_summary,
    "y(t) = 1 − e^{−t/τ}  (1st-order step)", "DigitalAndSensorsFacade",
    "Parameterized educational sensor models illustrating sensitivity, nonlinearity, hysteresis, and uncertainty.", "c100_sensors_transducers_mode_content"),

  // --- Advanced Circuit Engineering Foundations (C101–C102) ---
  NETWORK_GRAPH_THEORY("C101", ElectronicsGroup.NETWORKS, R.string.elec_c101_title, R.string.elec_c101_short, R.string.elec_c101_summary,
    "L = B − N + 1,  A_r · B_fᵀ = 0", "NetworkFoundationsFacade + DenseMatrix",
    "Oriented incidence matrix, BFS spanning tree, fundamental tie-set/cut-set, and KCL/KVL orthogonality check.", "c101_network_graph_theory_mode_content"),
  TWO_PORT_NETWORKS("C102", ElectronicsGroup.NETWORKS, R.string.elec_c102_title, R.string.elec_c102_short, R.string.elec_c102_summary,
    "V₁ = AV₂ − BI₂,  I₁ = CV₂ − DI₂", "NetworkFoundationsFacade + CircuitAnalysisEngine",
    "Consistent port convention: I₁, I₂ enter ports for Z/Y/h; ABCD uses −I₂ leaving port 2. Singular cases guarded.", "c102_two_port_networks_mode_content"),

  // --- Systems, Laplace, Filters & Control (C103–C110) ---
  TRANSFER_FUNCTIONS("C103", ElectronicsGroup.SYSTEMS_FILTERS, R.string.elec_c103_title, R.string.elec_c103_short, R.string.elec_c103_summary,
    "H(s) = N(s) / D(s),  p_i: D(p_i) = 0", "SystemsAndFiltersFacade + LaplaceTransferEngine",
    "Continuous-time monic rational transfer functions; RK4 controllable canonical time responses.", "c103_transfer_functions_mode_content"),
  LAPLACE_CIRCUIT_ANALYSIS("C104", ElectronicsGroup.SYSTEMS_FILTERS, R.string.elec_c104_title, R.string.elec_c104_short, R.string.elec_c104_summary,
    "Z_R = R,  Z_L = sL,  Z_C = 1/(sC)", "SystemsAndFiltersFacade + LaplaceTransferEngine + CircuitAnalysisEngine",
    "Zero-initial-state s-domain impedances cross-checked against closed-form RC/RL/RLC responses.", "c104_laplace_circuit_analysis_mode_content"),
  FREQUENCY_RESPONSE("C105", ElectronicsGroup.SYSTEMS_FILTERS, R.string.elec_c105_title, R.string.elec_c105_short, R.string.elec_c105_summary,
    "H(jω) = |H(jω)| e^{jφ(ω)}", "SystemsAndFiltersFacade + LaplaceTransferEngine",
    "Steady-state sinusoidal magnitude (dB), phase, −3 dB bandwidth, and resonant peak Q estimate.", "c105_frequency_response_mode_content"),
  BODE_PLOTS("C106", ElectronicsGroup.SYSTEMS_FILTERS, R.string.elec_c106_title, R.string.elec_c106_short, R.string.elec_c106_summary,
    "20 log₁₀|H(jω)| dB,  ∠H(jω) vs log₁₀ f", "SystemsAndFiltersFacade + LaplaceTransferEngine",
    "Exact Bode sweep with unwrapped phase, corner frequencies, high-frequency slope, and margins.", "c106_bode_plots_mode_content"),
  FILTERS_TYPES("C107", ElectronicsGroup.SYSTEMS_FILTERS, R.string.elec_c107_title, R.string.elec_c107_short, R.string.elec_c107_summary,
    "LP / HP / BP / BS  (1st & 2nd order)", "SystemsAndFiltersFacade + CircuitAnalysisEngine",
    "Standard biquad filter families; 1st-order LP/HP cross-checked with CircuitAnalysisEngine.rcFilterResponse.", "c107_filters_types_mode_content"),
  ACTIVE_PASSIVE_FILTERS("C108", ElectronicsGroup.SYSTEMS_FILTERS, R.string.elec_c108_title, R.string.elec_c108_short, R.string.elec_c108_summary,
    "Q_passive = 1/3 vs Sallen-Key Q ∈ {0.577, 0.707, 0.956}", "SystemsAndFiltersFacade + LaplaceTransferEngine",
    "Compares unbuffered 2-stage RC ladder against active Sallen-Key with first-order op-amp GBW roll-off.", "c108_active_passive_filters_mode_content"),
  FEEDBACK_CIRCUITS("C109", ElectronicsGroup.SYSTEMS_FILTERS, R.string.elec_c109_title, R.string.elec_c109_short, R.string.elec_c109_summary,
    "T(s) = G / (1 ± GH),  S = 1 / (1 + GH)", "SystemsAndFiltersFacade + LaplaceTransferEngine",
    "Closed-loop stability verified via Routh–Hurwitz criterion; negative vs positive feedback compared.", "c109_feedback_circuits_mode_content"),
  CONTROL_SYSTEMS("C110", ElectronicsGroup.SYSTEMS_FILTERS, R.string.elec_c110_title, R.string.elec_c110_short, R.string.elec_c110_summary,
    "C(s) = K_p + K_i/s + K_d s/(1 + s/N)", "SystemsAndFiltersFacade + LaplaceTransferEngine",
    "Filtered derivative PID on 2nd-order plant; reports overshoot, rise/settling time, e_ss, PM/GM.", "c110_control_systems_mode_content"),

  // --- Power, Three-Phase, Noise, SI & SPICE (C111–C118) ---
  PWM("C111", ElectronicsGroup.POWER_SIGNAL_SPICE, R.string.elec_c111_title, R.string.elec_c111_short, R.string.elec_c111_summary,
    "V_avg = D·V_H,  V_rms = √D·V_H", "PowerSignalAndSpiceFacade",
    "Fourier harmonic amplitudes and first-order low-pass averaged waveform with ripple estimate.", "c111_pwm_mode_content"),
  SWITCHING_CIRCUITS("C112", ElectronicsGroup.POWER_SIGNAL_SPICE, R.string.elec_c112_title, R.string.elec_c112_short, R.string.elec_c112_summary,
    "P_sw = ½ C V² f,  P_cond = I_rms² R_on", "PowerSignalAndSpiceFacade + MnaCircuitSolver",
    "Switched RC/RL transient simulated directly by MnaCircuitSolver.solveTransient (Trapezoidal+BE).", "c112_switching_circuits_mode_content"),
  POWER_ELECTRONICS("C113", ElectronicsGroup.POWER_SIGNAL_SPICE, R.string.elec_c113_title, R.string.elec_c113_short, R.string.elec_c113_summary,
    "Buck: DV_i | Boost: V_i/(1−D) | BB: DV_i/(1−D)", "PowerSignalAndSpiceFacade",
    "Steady-state CCM/DCM boundary check with switch/diode loss estimates; ideal ripple waveform.", "c113_power_electronics_mode_content"),
  THREE_PHASE_AC("C114", ElectronicsGroup.POWER_SIGNAL_SPICE, R.string.elec_c114_title, R.string.elec_c114_short, R.string.elec_c114_summary,
    "S = √3 V_L I_L,  P = S cosφ", "PowerSignalAndSpiceFacade + CircuitAnalysisEngine",
    "Balanced Wye/Delta positive ABC sequence solved by CircuitAnalysisEngine.balancedThreePhase.", "c114_three_phase_ac_mode_content"),
  TRANSMISSION_DISTRIBUTION("C115", ElectronicsGroup.POWER_SIGNAL_SPICE, R.string.elec_c115_title, R.string.elec_c115_short, R.string.elec_c115_summary,
    "V_S = A V_R + B I_R,  P_loss = 3 I² R", "PowerSignalAndSpiceFacade + CircuitAnalysisEngine",
    "Medium nominal-π ACSR line model paired with CircuitAnalysisEngine.powerFactorCorrection.", "c115_transmission_distribution_mode_content"),
  CIRCUIT_NOISE("C116", ElectronicsGroup.POWER_SIGNAL_SPICE, R.string.elec_c116_title, R.string.elec_c116_short, R.string.elec_c116_summary,
    "v_th = √(4kTRΔf),  i_sh = √(2qIΔf)", "PowerSignalAndSpiceFacade + PhysicalConstants",
    "Thermal, shot, and 1/f flicker spectral density with SNR, noise figure, and 2-stage Friis cascade.", "c116_circuit_noise_mode_content"),
  SIGNAL_INTEGRITY("C117", ElectronicsGroup.POWER_SIGNAL_SPICE, R.string.elec_c117_title, R.string.elec_c117_short, R.string.elec_c117_summary,
    "Γ = (Z_L − Z₀)/(Z_L + Z₀)", "PowerSignalAndSpiceFacade",
    "Lossless FR-4 bounce lattice comparing unterminated, series-source, and parallel-load terminations.", "c117_signal_integrity_mode_content"),
  SPICE_SIMULATION("C118", ElectronicsGroup.POWER_SIGNAL_SPICE, R.string.elec_c118_title, R.string.elec_c118_short, R.string.elec_c118_summary,
    ".op / .dc / .ac / .tran via MNA", "PowerSignalAndSpiceFacade + MnaCircuitSolver",
    "Live netlists executed by Modified Nodal Analysis (Newton–Raphson nonlinear diode, AC sweep, transient).", "c118_spice_simulation_mode_content"),
  ;

  companion object {
    fun filterByGroup(group: ElectronicsGroup): List<ElectronicsMode> = when (group) {
      ElectronicsGroup.ALL -> entries
      else -> entries.filter { it.group == group }
    }
  }
}
