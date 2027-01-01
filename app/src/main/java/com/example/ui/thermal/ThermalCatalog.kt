package com.example.ui.thermal

import androidx.compose.runtime.Immutable

/** Authoritative curriculum topic groups inside Branch T (`T1–T105`). */
enum class ThermalModeGroup(
  val code: String,
  val label: String,
  val rangeLabel: String,
) {
  FUNDAMENTALS("T-A", "Fundamentals", "T1–T15"),
  HEAT_TRANSFER("T-B", "Heat Transfer", "T16–T30"),
  KINETIC_GASES("T-C", "Kinetic & Gases", "T31–T50"),
  LAWS_CYCLES("T-D", "Thermodynamics", "T51–T80"),
  STAT_MECH("T-E", "Stat. Mech", "T81–T105"),
}

/**
 * Exact 1:1 mode catalog for all 105 authoritative Thermal Physics & Thermodynamics concepts
 * (`T1–T105`). Titles match `curriculum/fieldlab-curriculum-v1.json` verbatim.
 */
@Immutable
enum class ThermalMode(
  val curriculumId: String,
  val group: ThermalModeGroup,
  val title: String,
  val shortLabel: String,
  val summary: String,
  val engineName: String,
  val formula: String,
  val assumptions: String,
  val keywords: String = "",
) {
  // Group T-A: Temperature and thermal fundamentals (T1–T15)
  T1_TEMPERATURE("T1", ThermalModeGroup.FUNDAMENTALS, "Temperature", "Temperature", "Absolute thermodynamic temperature measure across K, °C, °F, and °R scales.", "ThermalFundamentalsFacade", "T(K) = T(°C) + 273.15", "Ideal affine scale conversions anchored at 0 K."),
  T2_THERMAL_EQUILIBRIUM("T2", ThermalModeGroup.FUNDAMENTALS, "Thermal equilibrium", "Equilibrium", "Two bodies reach common equilibrium temperature with zero net heat flow.", "ThermalFundamentalsFacade", "|T_A − T_B| ≤ tol", "Equal heat capacities assumed for illustrative relaxation curve."),
  T3_ZEROTH_LAW("T3", ThermalModeGroup.FUNDAMENTALS, "Zeroth law of thermodynamics", "Zeroth Law", "Transitive thermal equilibrium defining temperature as a state property.", "ThermalFundamentalsFacade", "A~C ∧ B~C ⇒ A~B", "Quasi-static macroscopic bodies in diathermal contact."),
  T4_TEMPERATURE_SCALES("T4", ThermalModeGroup.FUNDAMENTALS, "Temperature scales", "Temp Scales", "Side-by-side conversion between Kelvin, Celsius, Fahrenheit, and Rankine.", "UnitsConverter", "°F = (9/5)°C + 32", "Exact ITS-90 / SI affine definitions."),
  T5_THERMAL_EXPANSION("T5", ThermalModeGroup.FUNDAMENTALS, "Thermal expansion", "Expansion", "Thermal dilation of matter driven by anharmonic atomic vibrations.", "ThermalFundamentalsFacade", "ΔL / L₀ = α ΔT", "Small-strain isotropic solid approximation."),
  T6_LINEAR_EXPANSION("T6", ThermalModeGroup.FUNDAMENTALS, "Linear expansion", "Linear Exp.", "1D rod length change ΔL = α L₀ ΔT under heating or cooling.", "ThermodynamicsEngine", "ΔL = α L₀ ΔT", "Constant mean linear coefficient α over ΔT."),
  T7_AREA_EXPANSION("T7", ThermalModeGroup.FUNDAMENTALS, "Area expansion", "Area Exp.", "2D isotropic surface dilation ΔA = 2 α A₀ ΔT.", "ThermodynamicsEngine", "ΔA = 2 α A₀ ΔT", "First-order expansion neglecting (αΔT)²."),
  T8_VOLUME_EXPANSION("T8", ThermalModeGroup.FUNDAMENTALS, "Volume expansion", "Volume Exp.", "3D isotropic bulk dilation ΔV = 3 α V₀ ΔT.", "ThermodynamicsEngine", "ΔV = β V₀ ΔT, β ≈ 3α", "First-order isotropic approximation."),
  T9_ANOMALOUS_WATER("T9", ThermalModeGroup.FUNDAMENTALS, "Anomalous expansion of water", "Water Anomaly", "Density maximum of pure water at 3.98 °C at 1 atm via CIPM/Tanaka.", "ThermodynamicsEngine", "ρ_max ≈ 999.975 kg/m³", "Empirical Tanaka/CIPM correlation valid 0–100 °C at 1 atm."),
  T10_SPECIFIC_HEAT("T10", ThermalModeGroup.FUNDAMENTALS, "Specific heat capacity", "Specific Heat", "Sensible energy per unit mass per kelvin: Q = m c ΔT.", "ThermodynamicsEngine", "c = Q / (m ΔT)", "Constant specific heat without phase change."),
  T11_HEAT_CAPACITY("T11", ThermalModeGroup.FUNDAMENTALS, "Heat capacity", "Heat Capacity", "Extensive thermal inertia C = m c of a body.", "ThermodynamicsEngine", "C = m c = Q / ΔT", "Uniform temperature body, no phase change."),
  T12_CALORIMETRY("T12", ThermalModeGroup.FUNDAMENTALS, "Calorimetry", "Calorimetry", "Adiabatic mixture equilibrium T_f balancing heat lost and gained.", "ThermodynamicsEngine", "Σ m_i c_i (T_f − T_i) = 0", "Isolated vessel, negligible container capacity, no phase change."),
  T13_LATENT_HEAT("T13", ThermalModeGroup.FUNDAMENTALS, "Latent heat", "Latent Heat", "Isothermal energy Q = m L absorbed or released during phase change.", "ThermodynamicsEngine", "Q = m L, ΔS = mL/T", "Constant pressure reversible phase transition."),
  T14_PHASE_TRANSITIONS("T14", ThermalModeGroup.FUNDAMENTALS, "Phase transitions", "Phase Trans.", "Heating curve plateaus and Clausius–Clapeyron slope dP/dT = ΔH/(TΔV).", "ThermodynamicsEngine", "dP/dT = ΔH / (T ΔV)", "Pure substance at saturation; representative H₂O curve."),
  T15_THERMAL_STRESS("T15", ThermalModeGroup.FUNDAMENTALS, "Thermal stress", "Thermal Stress", "Axial stress σ = −E α ΔT induced in a rigidly constrained elastic bar.", "ThermodynamicsEngine", "σ = −E α ΔT", "Linear isotropic elasticity within yield limit; no buckling."),

  // Group T-B: Heat transfer (T16–T30)
  T16_HEAT_CONDUCTION("T16", ThermalModeGroup.HEAT_TRANSFER, "Heat conduction", "Conduction", "Steady 1D diffusive heat transfer across a planar slab.", "ThermodynamicsEngine", "Q̇ = k A ΔT / L", "Constant k, steady state, negligible side losses."),
  T17_THERMAL_CONDUCTIVITY("T17", ThermalModeGroup.HEAT_TRANSFER, "Thermal conductivity", "Conductivity", "Material transport property k relating heat flux to gradient.", "ThermodynamicsEngine", "k = Q̇ L / (A ΔT)", "Homogeneous isotropic solid."),
  T18_FOURIERS_LAW("T18", ThermalModeGroup.HEAT_TRANSFER, "Fourier's law of heat conduction", "Fourier's Law", "Local conductive flux q'' = −k dT/dx down the thermal gradient.", "ThermodynamicsEngine", "q'' = −k dT/dx", "Steady 1D slab with linear T(x)."),
  T19_COMPOSITE_SYSTEMS("T19", ThermalModeGroup.HEAT_TRANSFER, "Composite thermal systems", "Composite Wall", "3-layer series thermal resistance network with interface temperatures.", "ThermodynamicsEngine", "R_tot = Σ L_i/(k_i A)", "Perfect thermal contact between planar layers."),
  T20_CONVECTION("T20", ThermalModeGroup.HEAT_TRANSFER, "Convection", "Convection", "Fluid-solid boundary heat rate Q̇ = h A (T_s − T_∞).", "ThermodynamicsEngine", "Q̇ = h A (T_s − T_∞)", "Constant convective coefficient h."),
  T21_NATURAL_CONVECTION("T21", ThermalModeGroup.HEAT_TRANSFER, "Natural convection", "Nat. Convect.", "Buoyancy-driven vertical-plate Churchill–Chu correlation (Ra, Nu, h).", "ThermodynamicsEngine", "Nu = f(Ra, Pr)", "Dry air film properties at mean temperature."),
  T22_FORCED_CONVECTION("T22", ThermalModeGroup.HEAT_TRANSFER, "Forced convection", "Forced Conv.", "Turbulent pipe Dittus–Boelter correlation (Re, Pr, Nu, h).", "ThermodynamicsEngine", "Nu = 0.023 Re^0.8 Pr^n", "Strictly turbulent pipe flow Re ≳ 10⁴; air properties."),
  T23_THERMAL_RADIATION("T23", ThermalModeGroup.HEAT_TRANSFER, "Thermal radiation", "Radiation", "Electromagnetic emission from matter exchanging power with surroundings.", "ThermodynamicsEngine", "P = ε σ A (T⁴ − T_env⁴)", "Gray diffuse emitter enclosed by large black environment."),
  T24_STEFAN_BOLTZMANN("T24", ThermalModeGroup.HEAT_TRANSFER, "Stefan–Boltzmann law", "Stefan–Boltz.", "Fourth-power temperature scaling of total radiative exitance.", "ThermodynamicsEngine", "M = ε σ T⁴", "σ = 5.670374×10⁻⁸ W/(m²·K⁴) exact SI."),
  T25_WIENS_LAW("T25", ThermalModeGroup.HEAT_TRANSFER, "Wien's displacement law", "Wien's Law", "Inverse peak-wavelength shift λ_max T = b across blackbody spectra.", "ThermodynamicsEngine", "λ_max T = 2.898×10⁻³ m·K", "Ideal Planckian radiator in vacuum."),
  T26_KIRCHHOFFS_LAW("T26", ThermalModeGroup.HEAT_TRANSFER, "Kirchhoff's law of thermal radiation", "Kirchhoff Rad.", "Thermal equilibrium equality of absorptivity and emissivity α = ε.", "ThermodynamicsEngine", "α(λ,T) = ε(λ,T)", "Local thermodynamic equilibrium; opaque gray surface."),
  T27_BLACKBODY("T27", ThermalModeGroup.HEAT_TRANSFER, "Blackbody radiation", "Blackbody", "Full Planck spectral exitance curve, visible band share, and energy density.", "ThermodynamicsEngine", "M_λ = C₁ λ⁻⁵ / (e^{C₂/λT}−1)", "Ideal cavity radiator (ε = 1)."),
  T28_NEWTON_COOLING("T28", ThermalModeGroup.HEAT_TRANSFER, "Newton's law of cooling", "Newton Cool.", "Exponential lumped-capacitance cooling with Biot validity check.", "ThermodynamicsEngine", "T(t) = T_∞ + ΔT₀ e^{−t/τ}", "Valid strictly when Biot number Bi = h L_c / k < 0.1."),
  T29_HEAT_EXCHANGERS("T29", ThermalModeGroup.HEAT_TRANSFER, "Heat exchangers", "Heat Exch.", "LMTD and effectiveness–NTU comparison of counter vs parallel flow.", "ThermodynamicsEngine", "Q̇ = ε C_min ΔT_in", "Steady, adiabatic shell, constant U and heat capacities."),
  T30_THERMAL_INSULATION("T30", ThermalModeGroup.HEAT_TRANSFER, "Thermal insulation", "Insulation", "Cylindrical pipe insulation loss revealing critical radius r_c = k/h.", "ThermodynamicsEngine", "r_c = k / h", "Long cylinder, constant outer h and insulation k."),

  // Group T-C: Kinetic theory and ideal gases (T31–T50)
  T31_KINETIC_THEORY("T31", ThermalModeGroup.KINETIC_GASES, "Kinetic theory of gases", "Kinetic Theory", "Microscopic molecular motion connecting temperature to gas speeds.", "ThermodynamicsEngine", "v_rms = √(3 k_B T / m)", "Point-like elastic ideal gas molecules in equilibrium."),
  T32_IDEAL_GAS_EQ("T32", ThermalModeGroup.KINETIC_GASES, "Ideal gas equation", "Ideal Gas Eq.", "State law P V = n R T relating pressure, volume, moles, and temperature.", "ThermodynamicsEngine", "P V = n R T", "Dilute gas, negligible molecular volume and attraction."),
  T33_GAS_PRESSURE("T33", ThermalModeGroup.KINETIC_GASES, "Gas pressure from molecular motion", "Gas Pressure", "Pressure generated by momentum transfer P = (1/3) n m ⟨v²⟩.", "ThermodynamicsEngine", "P = (1/3) n m ⟨v²⟩", "Isotropic elastic wall collisions."),
  T34_MOLECULAR_KE("T34", ThermalModeGroup.KINETIC_GASES, "Molecular kinetic energy", "Mol. KE", "Average translational kinetic energy ⟨K⟩ = (3/2) k_B T per molecule.", "ThermodynamicsEngine", "⟨K⟩ = (3/2) k_B T", "Classical non-relativistic gas."),
  T35_DEGREES_OF_FREEDOM("T35", ThermalModeGroup.KINETIC_GASES, "Degrees of freedom", "DOFs", "Quadratic translational, rotational, and vibrational energy modes f.", "ThermodynamicsEngine", "γ = 1 + 2 / f", "Calorically perfect gas with f ≥ 3."),
  T36_EQUIPARTITION("T36", ThermalModeGroup.KINETIC_GASES, "Equipartition of energy", "Equipartition", "Each active quadratic degree of freedom carries (1/2) k_B T energy.", "ThermodynamicsEngine", "U_m = (f / 2) R T", "Classical limit k_B T ≫ ΔE_quantum."),
  T37_MAXWELL_BOLTZMANN("T37", ThermalModeGroup.KINETIC_GASES, "Maxwell–Boltzmann distribution", "MB Speed PDF", "Continuous 3D molecular speed distribution with v_p, ⟨v⟩, v_rms markers.", "ThermodynamicsEngine", "f(v) ∝ v² e^{−mv²/2k_BT}", "Dilute classical gas in thermal equilibrium."),
  T38_RMS_SPEED("T38", ThermalModeGroup.KINETIC_GASES, "Root mean square speed", "v_rms", "Speed characterizing average kinetic energy: √(3 R T / M).", "ThermodynamicsEngine", "v_rms = √(3 R T / M)", "Ideal Maxwell–Boltzmann gas."),
  T39_MEAN_SPEED("T39", ThermalModeGroup.KINETIC_GASES, "Mean speed", "Mean Speed", "Arithmetic mean molecular speed ⟨v⟩ = √(8 R T / π M).", "ThermodynamicsEngine", "⟨v⟩ = √(8 R T / π M)", "Ideal Maxwell–Boltzmann gas."),
  T40_MOST_PROBABLE_SPEED("T40", ThermalModeGroup.KINETIC_GASES, "Most probable speed", "v_p", "Peak of the Maxwell–Boltzmann distribution: v_p = √(2 R T / M).", "ThermodynamicsEngine", "v_p = √(2 R T / M)", "Ideal Maxwell–Boltzmann gas."),
  T41_MEAN_FREE_PATH("T41", ThermalModeGroup.KINETIC_GASES, "Mean free path", "Mean Free Path", "Average distance between binary hard-sphere collisions λ = 1/(√2 n σ).", "ThermodynamicsEngine", "λ = 1 / (√2 n σ)", "Hard-sphere diameter approximation."),
  T42_COLLISION_FREQUENCY("T42", ThermalModeGroup.KINETIC_GASES, "Collision frequency", "Collision Rate", "Mean rate of collisions per molecule z = √2 n σ ⟨v⟩.", "ThermodynamicsEngine", "z = √2 n σ ⟨v⟩", "Hard-sphere binary collisions."),
  T43_AVOGADROS_LAW("T43", ThermalModeGroup.KINETIC_GASES, "Avogadro's law", "Avogadro Law", "Gas volume scales linearly with moles V ∝ n at fixed P and T.", "ThermodynamicsEngine", "V / n = R T / P", "Ideal gas approximation."),
  T44_BOYLES_LAW("T44", ThermalModeGroup.KINETIC_GASES, "Boyle's law", "Boyle's Law", "Hyperbolic isothermal pressure–volume relation P V = constant.", "ThermodynamicsEngine", "P₁ V₁ = P₂ V₂", "Constant n and T ideal gas."),
  T45_CHARLES_LAW("T45", ThermalModeGroup.KINETIC_GASES, "Charles's law", "Charles's Law", "Isobaric linear volume expansion with absolute temperature V ∝ T.", "ThermodynamicsEngine", "V₁ / T₁ = V₂ / T₂", "Constant n and P ideal gas."),
  T46_GAY_LUSSACS_LAW("T46", ThermalModeGroup.KINETIC_GASES, "Gay-Lussac's law", "Gay-Lussac", "Isochoric linear pressure scaling with absolute temperature P ∝ T.", "ThermodynamicsEngine", "P₁ / T₁ = P₂ / T₂", "Constant n and V ideal gas."),
  T47_DALTONS_LAW("T47", ThermalModeGroup.KINETIC_GASES, "Dalton's law", "Dalton's Law", "Partial pressures p_i = x_i P_total and entropy of mixing for N₂/O₂/Ar.", "ThermodynamicsEngine", "P = Σ p_i, p_i = x_i P", "Non-reacting ideal gas mixture."),
  T48_REAL_GASES("T48", ThermalModeGroup.KINETIC_GASES, "Real gases", "Real Gases", "Deviation of real fluid isotherms from ideal gas law at high P / low T.", "ThermodynamicsEngine", "P_real ≠ nRT / V", "Van der Waals two-parameter model."),
  T49_VAN_DER_WAALS("T49", ThermalModeGroup.KINETIC_GASES, "Van der Waals equation", "Van der Waals", "Intermolecular attraction (a) and excluded covolume (b) EOS + critical point.", "ThermodynamicsEngine", "(P + a/V_m²)(V_m − b) = RT", "Requires V_m > b; subcritical raw loop shown."),
  T50_COMPRESSIBILITY_FACTOR("T50", ThermalModeGroup.KINETIC_GASES, "Compressibility factor", "Factor Z", "Dimensionless departure Z = P V_m / (R T) plotted against pressure.", "ThermodynamicsEngine", "Z = P V_m / (R T)", "Van der Waals EOS; Z = 1 marks ideal gas."),

  // Group T-D: Thermodynamics (T51–T80)
  T51_SYSTEMS("T51", ThermalModeGroup.LAWS_CYCLES, "Thermodynamic systems", "Systems", "Macroscopic energy exchange across open, closed, and isolated boundaries.", "ThermalLawsCyclesFacade", "ΔU = Q − W", "Closed simple compressible ideal gas."),
  T52_STATE_VARIABLES("T52", ThermalModeGroup.LAWS_CYCLES, "Thermodynamic state variables", "State Vars", "Path-independent coordinates (P, V, T, U, S) defining equilibrium.", "ThermalLawsCyclesFacade", "f(P, V, T) = 0", "Equilibrium states only."),
  T53_INTERNAL_ENERGY("T53", ThermalModeGroup.LAWS_CYCLES, "Internal energy", "Internal U", "State function U depending strictly on temperature for an ideal gas.", "ThermodynamicsEngine", "ΔU = C_V ΔT", "Calorically perfect ideal gas."),
  T54_HEAT_AND_WORK("T54", ThermalModeGroup.LAWS_CYCLES, "Heat and work", "Heat & Work", "Path-dependent energy transfers Q (in) and W = ∫P dV (by system).", "ThermodynamicsEngine", "W = ∫ P dV", "Quasi-static boundary work; ΔU = Q − W."),
  T55_FIRST_LAW("T55", ThermalModeGroup.LAWS_CYCLES, "First law of thermodynamics", "First Law", "Energy conservation ΔU = Q − W verified to numerical precision.", "ThermodynamicsEngine", "ΔU = Q − W", "Q > 0 into system, W > 0 done by system."),
  T56_ISOTHERMAL("T56", ThermalModeGroup.LAWS_CYCLES, "Isothermal processes", "Isothermal", "Constant-temperature expansion where ΔU = 0 and Q = W = nRT ln(V₂/V₁).", "ThermodynamicsEngine", "W = n R T ln(V₂ / V₁)", "Reversible ideal gas process."),
  T57_ADIABATIC("T57", ThermalModeGroup.LAWS_CYCLES, "Adiabatic processes", "Adiabatic", "Zero heat exchange (Q = 0) obeying P V^γ = constant.", "ThermodynamicsEngine", "P V^γ = const, ΔU = −W", "Reversible (isentropic) ideal gas."),
  T58_ISOBARIC("T58", ThermalModeGroup.LAWS_CYCLES, "Isobaric processes", "Isobaric", "Constant-pressure process where Q = ΔH = C_P ΔT and W = P ΔV.", "ThermodynamicsEngine", "W = P ΔV, Q = C_P ΔT", "Quasi-static ideal gas."),
  T59_ISOCHORIC("T59", ThermalModeGroup.LAWS_CYCLES, "Isochoric processes", "Isochoric", "Constant-volume heating/cooling where W = 0 and Q = ΔU = C_V ΔT.", "ThermodynamicsEngine", "W = 0, ΔU = Q = C_V ΔT", "Rigid boundary ideal gas."),
  T60_POLYTROPIC("T60", ThermalModeGroup.LAWS_CYCLES, "Polytropic processes", "Polytropic", "Generalized P V^n = const unifying isothermal, adiabatic, isobaric limits.", "ThermodynamicsEngine", "P V^n = const", "Handles n → 1 isothermal limit cleanly."),
  T61_PV_DIAGRAMS("T61", ThermalModeGroup.LAWS_CYCLES, "P-V diagrams", "P–V Diagram", "Interactive P–V path comparing isothermal and adiabatic work areas.", "ThermodynamicsEngine", "W = ∫ P(V) dV", "Quasi-static equilibrium trajectory."),
  T62_CYCLIC_PROCESSES("T62", ThermalModeGroup.LAWS_CYCLES, "Cyclic processes", "Cyclic Proc.", "Closed thermodynamic cycles returning ΔU = 0 while producing net work.", "ThermodynamicsEngine", "∮ δQ = ∮ δW", "Compares Carnot, Otto, and Brayton ideal cycles."),
  T63_HEAT_ENGINES("T63", ThermalModeGroup.LAWS_CYCLES, "Heat engines", "Heat Engines", "Thermal efficiency η = W_net / Q_H bounded by the Carnot limit.", "ThermodynamicsEngine", "η = 1 − Q_C / Q_H", "Air-standard reversible Otto/Brayton/Carnot."),
  T64_CARNOT_CYCLE("T64", ThermalModeGroup.LAWS_CYCLES, "Carnot cycle", "Carnot Cycle", "Closed 4-leg P–V loop of two isotherms and two adiabats.", "ThermodynamicsEngine", "η_C = 1 − T_C / T_H", "Ideal gas reversible Carnot cycle."),
  T65_CARNOT_EFFICIENCY("T65", ThermalModeGroup.LAWS_CYCLES, "Carnot efficiency", "Carnot η", "Maximum theoretical efficiency fixed solely by reservoir temperatures.", "ThermodynamicsEngine", "η_C = 1 − T_C / T_H", "Requires T_H > T_C > 0 K."),
  T66_REFRIGERATORS("T66", ThermalModeGroup.LAWS_CYCLES, "Refrigerators", "Refrigerator", "Reversed Carnot cycle removing heat Q_C from a cold reservoir.", "ThermodynamicsEngine", "COP_ref = T_C / (T_H − T_C)", "Reversible ideal limit."),
  T67_HEAT_PUMPS("T67", ThermalModeGroup.LAWS_CYCLES, "Heat pumps", "Heat Pump", "Reversed cycle delivering Q_H to a warm space with COP_HP = COP_ref + 1.", "ThermodynamicsEngine", "COP_HP = T_H / (T_H − T_C)", "Reversible ideal limit."),
  T68_COP("T68", ThermalModeGroup.LAWS_CYCLES, "Coefficient of performance", "COP", "Performance curves comparing refrigeration and heating COP vs T_H.", "ThermodynamicsEngine", "COP_HP = COP_ref + 1", "Reversible Carnot reservoirs."),
  T69_SECOND_LAW("T69", ThermalModeGroup.LAWS_CYCLES, "Second law of thermodynamics", "Second Law", "Directional arrow of spontaneous change: ΔS_universe ≥ 0.", "ThermodynamicsEngine", "ΔS_universe ≥ 0", "Macroscopic closed + surroundings balance."),
  T70_ENTROPY("T70", ThermalModeGroup.LAWS_CYCLES, "Entropy", "Entropy", "State function measuring energy dispersal dS = δQ_rev / T.", "ThermodynamicsEngine", "ΔS = C_V ln(T₂/T₁) + nR ln(V₂/V₁)", "Ideal gas with constant C_V."),
  T71_ENTROPY_CHANGES("T71", ThermalModeGroup.LAWS_CYCLES, "Entropy changes", "ΔS Changes", "Decomposition of thermal and volume expansion entropy contributions.", "ThermodynamicsEngine", "ΔS = ΔS_T + ΔS_V", "Path-independent between equilibrium states."),
  T72_REVERSIBLE("T72", ThermalModeGroup.LAWS_CYCLES, "Reversible processes", "Reversible", "Quasi-static ideal limit producing zero total entropy generation.", "ThermodynamicsEngine", "ΔS_univ = 0", "Zero friction and infinitesimal gradients."),
  T73_IRREVERSIBLE("T73", ThermalModeGroup.LAWS_CYCLES, "Irreversible processes", "Irreversible", "Adiabatic Joule free expansion generating ΔS_univ = n R ln(V₂/V₁) > 0.", "ThermodynamicsEngine", "Q=W=ΔU=0, ΔS=nR ln(V₂/V₁)", "Ideal gas expanding into vacuum."),
  T74_THIRD_LAW("T74", ThermalModeGroup.LAWS_CYCLES, "Third law of thermodynamics", "Third Law", "Entropy vanishes smoothly as absolute temperature approaches 0 K.", "ThermalLawsCyclesFacade", "lim_{T→0} S(T) = 0", "Qualitative Debye-like T³ crystalline solid curve."),
  T75_POTENTIALS("T75", ThermalModeGroup.LAWS_CYCLES, "Thermodynamic potentials", "Potentials", "Unified Legendre-transform comparison of U, H, F, and G.", "ThermodynamicsEngine", "U, H=U+PV, F=U−TS, G=H−TS", "Single-component equilibrium state."),
  T76_ENTHALPY("T76", ThermalModeGroup.LAWS_CYCLES, "Enthalpy", "Enthalpy H", "Constant-pressure heat potential H = U + P V.", "ThermodynamicsEngine", "H = U + P V", "Coherent SI energy units."),
  T77_HELMHOLTZ("T77", ThermalModeGroup.LAWS_CYCLES, "Helmholtz free energy", "Helmholtz F", "Maximum useful work at constant T and V: F = U − T S.", "ThermodynamicsEngine", "F = U − T S", "Coherent SI energy units."),
  T78_GIBBS("T78", ThermalModeGroup.LAWS_CYCLES, "Gibbs free energy", "Gibbs G", "Spontaneity potential at constant T and P: G = H − T S.", "ThermodynamicsEngine", "G = H − T S", "Coherent SI energy units."),
  T79_MAXWELL_RELATIONS("T79", ThermalModeGroup.LAWS_CYCLES, "Maxwell relations", "Maxwell Rel.", "Finite-difference verification of all four mixed-partial identities.", "ThermodynamicsEngine", "(∂S/∂V)_T = (∂P/∂T)_V", "Ideal gas EOS with ε = 10⁻⁶ central differences."),
  T80_JOULE_THOMSON("T80", ThermalModeGroup.LAWS_CYCLES, "Joule–Thomson effect", "Joule–Thomson", "Isenthalpic throttling coefficient μ_JT(T) locating cooling inversion.", "ThermodynamicsEngine", "μ_JT = (∂T/∂P)_H", "Van der Waals gas; μ_JT ≡ 0 for ideal gas."),

  // Group T-E: Statistical mechanics and advanced thermal physics (T81–T105)
  T81_MICROSTATES("T81", ThermalModeGroup.STAT_MECH, "Microstates and macrostates", "Microstates", "Log-space Einstein solid and two-state spin multiplicity Ω.", "StatisticalMechanicsEngine", "Ω = C(N, k)", "Combinatorial Stirling/log-gamma safe."),
  T82_STAT_ENTROPY("T82", ThermalModeGroup.STAT_MECH, "Statistical interpretation of entropy", "S = k_B ln Ω", "Boltzmann's bridge from microscopic multiplicity to entropy.", "StatisticalMechanicsEngine", "S = k_B ln Ω", "Equal a priori probability of accessible microstates."),
  T83_BOLTZMANN_DIST("T83", ThermalModeGroup.STAT_MECH, "Boltzmann distribution", "Boltzmann", "Canonical probability weights p_i ∝ exp(−β E_i) across energy levels.", "StatisticalMechanicsEngine", "p_i = e^{−β E_i} / Z", "Log-sum-exp stabilized against overflow."),
  T84_PARTITION_FN("T84", ThermalModeGroup.STAT_MECH, "Partition functions", "Partition Z", "Generating function ln Z yielding ⟨E⟩, F, S, and C_V.", "StatisticalMechanicsEngine", "F = −k_B T ln Z", "5-level equally spaced discrete spectrum."),
  T85_CANONICAL("T85", ThermalModeGroup.STAT_MECH, "Canonical ensemble", "Canonical", "Fixed (N, V, T) system exchanging energy with a thermal reservoir.", "StatisticalMechanicsEngine", "Z(N,V,T) = Σ g_i e^{−βE_i}", "Equilibrium discrete level model."),
  T86_MICROCANONICAL("T86", ThermalModeGroup.STAT_MECH, "Microcanonical ensemble", "Microcanonical", "Isolated (N, V, E) Einstein solid with temperature from ∂S/∂E.", "StatisticalMechanicsEngine", "1/T = (∂S / ∂E)_{N,V}", "Representative ħω/k_B = 200 K."),
  T87_GRAND_CANONICAL("T87", ThermalModeGroup.STAT_MECH, "Grand canonical ensemble", "Grand Canon.", "Open (μ, V, T) system exchanging both energy and particles.", "StatisticalMechanicsEngine", "Ξ = Σ e^{−β(E_i − μN_i)}", "4-state toy spectrum illustrating ⟨N⟩ & Var(N)."),
  T88_FERMI_DIRAC("T88", ThermalModeGroup.STAT_MECH, "Fermi–Dirac statistics", "Fermi–Dirac", "Pauli-excluded fermion occupancy bounded by 0 ≤ n(E) ≤ 1.", "StatisticalMechanicsEngine", "n_FD = 1 / (e^{β(E−μ)} + 1)", "Non-interacting ideal fermions."),
  T89_BOSE_EINSTEIN("T89", ThermalModeGroup.STAT_MECH, "Bose–Einstein statistics", "Bose–Einstein", "Symmetric boson occupancy diverging as E → μ⁺.", "StatisticalMechanicsEngine", "n_BE = 1 / (e^{β(E−μ)} − 1)", "Requires E > μ for positive occupancy."),
  T90_CLASSICAL_MB("T90", ThermalModeGroup.STAT_MECH, "Classical Maxwell–Boltzmann statistics", "Classical MB", "High-temperature dilute limit matching FD and BE when E − μ ≫ k_B T.", "StatisticalMechanicsEngine", "n_MB = e^{−β(E−μ)}", "Classical non-degenerate limit."),
  T91_CHEMICAL_POTENTIAL("T91", ThermalModeGroup.STAT_MECH, "Chemical potential", "Chem. Pot. μ", "Energy cost μ = (∂F/∂N)_{T,V} shifting quantum occupancy curves.", "StatisticalMechanicsEngine", "μ = (∂F / ∂N)_{T,V}", "Controlled as dimensionless μ / (k_B T)."),
  T92_FLUCTUATIONS("T92", ThermalModeGroup.STAT_MECH, "Fluctuations in thermodynamic systems", "Fluctuations", "Relative energy spread σ_E / ⟨E⟩ decaying as 1/√N toward the bulk limit.", "StatisticalMechanicsEngine", "σ_E² = k_B T² C_V", "Independent additive subsystems."),
  T93_PHASE_DIAGRAMS("T93", ThermalModeGroup.STAT_MECH, "Phase diagrams", "Phase Diagram", "Integrated Clausius–Clapeyron liquid–vapor coexistence boundary P(T).", "ThermodynamicsEngine", "ln(P/P₁) = −(ΔH/R)(1/T−1/T₁)", "Constant ΔH_vap approximation (water-like)."),
  T94_CRITICAL_PHENOMENA("T94", ThermalModeGroup.STAT_MECH, "Critical phenomena", "Critical Phen.", "Landau mean-field double-well free energy symmetry breaking below T_c.", "StatisticalMechanicsEngine", "F = F₀ + a₀(T−T_c)m² + bm⁴", "Mean-field Landau theory (no spatial fluctuations)."),
  T95_CRITICAL_EXPONENTS("T95", ThermalModeGroup.STAT_MECH, "Critical exponents", "Crit. Expon.", "Universal mean-field scaling exponents (α, β, γ, δ) = (0, ½, 1, 3).", "StatisticalMechanicsEngine", "m ∝ |T−T_c|^β, χ ∝ |T−T_c|^{−γ}", "Mean-field Landau universality class."),
  T96_ISING_MODEL("T96", ThermalModeGroup.STAT_MECH, "Ising model", "Ising Model", "2D Metropolis Monte Carlo spin lattice + exact 1D transfer matrix.", "StatisticalMechanicsEngine", "H = −J Σ s_i s_j − h Σ s_i", "Square lattice with periodic BCs; deterministic seed."),
  T97_LATTICE_GAS("T97", ThermalModeGroup.STAT_MECH, "Lattice gas models", "Lattice Gas", "Exact binary mapping n_i = (s_i + 1)/2 from Ising spins to site density ρ.", "StatisticalMechanicsEngine", "ρ = (m + 1) / 2", "Isomorphic to 2D Metropolis Ising model."),
  T98_BROWNIAN("T98", ThermalModeGroup.STAT_MECH, "Brownian motion", "Brownian", "3D Einstein–Smoluchowski diffusion MSD = 6 D t.", "StatisticalMechanicsEngine", "⟨r²⟩ = 6 D t, D = k_B T / γ", "Overdamped Stokes–Einstein regime."),
  T99_LANGEVIN("T99", ThermalModeGroup.STAT_MECH, "Langevin equation", "Langevin Eq.", "Seeded 1D stochastic Ornstein–Uhlenbeck velocity trajectory v(t).", "StatisticalMechanicsEngine", "m v̇ = −γ v + η(t)", "Euler–Maruyama / exact OU update with thermal noise."),
  T100_FDT("T100", ThermalModeGroup.STAT_MECH, "Fluctuation-dissipation theorem", "FDT", "Connects thermal velocity variance k_B T / m and diffusivity D to drag γ.", "StatisticalMechanicsEngine", "D = k_B T / γ", "Linear response near thermal equilibrium."),
  T101_NONEQUILIBRIUM("T101", ThermalModeGroup.STAT_MECH, "Non-equilibrium thermodynamics", "Non-Eq. Thermo", "Positive entropy production rate σ = Σ J_i X_i from fluxes and affinities.", "StatisticalMechanicsEngine", "σ = Σ J_i X_i ≥ 0", "Linear irreversible thermodynamics."),
  T102_MICRO_ENGINES("T102", ThermalModeGroup.STAT_MECH, "Heat engines at microscopic scales", "Quantum Otto", "Two-level quantum Otto engine cycle bounded by Carnot efficiency.", "StatisticalMechanicsEngine", "η = 1 − ω_C / ω_H ≤ η_C", "Quasi-static unitary strokes with thermalizing baths."),
  T103_INFO_ENTROPY("T103", ThermalModeGroup.STAT_MECH, "Information theory and thermodynamic entropy", "Info Entropy", "Binary Shannon entropy H(p), KL divergence, and Gibbs entropy k_B H.", "StatisticalMechanicsEngine", "S_G = k_B H = −k_B Σ p_i ln p_i", "Two-outcome discrete distribution."),
  T104_LANDAUER("T104", ThermalModeGroup.STAT_MECH, "Landauer's principle", "Landauer", "Fundamental minimum heat dissipation Q_min = k_B T ln 2 per erased bit.", "StatisticalMechanicsEngine", "Q_min = k_B T ln 2", "Reversible bath at constant temperature T."),
  T105_QUANTUM_STAT_MECH("T105", ThermalModeGroup.STAT_MECH, "Quantum statistical mechanics", "Quantum Stat.", "3D degenerate Fermi gas E_F, T_F, degeneracy pressure, DOS, and photon gas.", "StatisticalMechanicsEngine", "E_F = (ħ²/2m)(3π²n)^{2/3}", "Non-interacting 3D free fermions at Cu-like density."),
  ;

  companion object {
    val byId: Map<String, ThermalMode> = entries.associateBy { it.curriculumId }
    fun modesForGroup(group: ThermalModeGroup): List<ThermalMode> = entries.filter { it.group == group }
  }
}
