package com.example.physics.foundations

import kotlin.math.PI
import kotlin.math.pow

/**
 * Classification of a physical constant's metrological status in the revised SI (2019+)
 * and CODATA 2022 recommended values.
 */
enum class ConstantKind {
  /** Exact defining constant of the SI or exact conventional definition (zero uncertainty). */
  EXACT,

  /** Independently measured fundamental constant with nonzero standard uncertainty. */
  MEASURED,

  /** Derived from exact defining constants and/or measured constants. */
  DERIVED,
}

/**
 * Metadata-rich entry for a physical constant expressed in coherent SI units.
 *
 * @property id Stable snake_case identifier.
 * @property symbol Standard mathematical symbol.
 * @property name Full official name.
 * @property value Numerical value in coherent SI units specified by [unit].
 * @property unit Coherent SI unit string.
 * @property standardUncertainty 1σ absolute standard uncertainty in [unit] (`0.0` for exact constants).
 * @property relativeUncertainty Dimensionless 1σ relative standard uncertainty (`0.0` for exact constants).
 * @property kind Metrological classification ([ConstantKind.EXACT], [ConstantKind.MEASURED], [ConstantKind.DERIVED]).
 * @property source Authoritative source citation.
 * @property note Optional formula or convention note.
 */
data class PhysicalConstant(
  val id: String,
  val symbol: String,
  val name: String,
  val value: Double,
  val unit: String,
  val standardUncertainty: Double,
  val relativeUncertainty: Double,
  val kind: ConstantKind,
  val source: String,
  val note: String = "",
) {
  init {
    require(value.isFinite()) { "Constant $id value must be finite, got $value" }
    require(standardUncertainty.isFinite() && standardUncertainty >= 0.0) {
      "Constant $id standardUncertainty must be finite and >= 0, got $standardUncertainty"
    }
    require(relativeUncertainty.isFinite() && relativeUncertainty >= 0.0) {
      "Constant $id relativeUncertainty must be finite and >= 0, got $relativeUncertainty"
    }
    if (kind == ConstantKind.EXACT) {
      require(standardUncertainty == 0.0 && relativeUncertainty == 0.0) {
        "Exact constant $id must have zero uncertainty"
      }
    }
  }

  val isExact: Boolean get() = kind == ConstantKind.EXACT || standardUncertainty == 0.0
}

/**
 * Authoritative pure-Kotlin registry of SI physical constants based on the
 * **2019 SI redefinition** and **CODATA 2022** recommended values (NIST, published 2024).
 *
 * Design rules:
 * - Zero Android, Compose, or engine dependencies.
 * - All values are in coherent SI units unless explicitly suffixed (e.g. `EV`).
 * - Exact SI defining constants retain their exact decimal representations.
 * - Exact-derived constants (e.g. `ℏ`, `R`, `F`, `σ`, `K_J`, `R_K`, `Φ_0`) are computed directly
 *   from exact defining constants to preserve algebraic consistency in IEEE-754 binary64.
 * - Measured and measured-derived constants carry their published CODATA 2022 1σ standard
 *   uncertainties via [registry] and [byId].
 * - Note on `μ₀` and `ε₀`: since the 2019 SI redefinition, `μ₀` is no longer exactly `4π×10⁻⁷ H/m`;
 *   it is determined from the fine-structure constant `α` via `μ₀ = 4παℏ/(e²c)` and carries a
 *   relative standard uncertainty of `1.6 × 10⁻¹⁰`.
 */
object PhysicalConstants {
  private const val SOURCE_SI_2019 = "SI (2019) / CODATA 2022 exact defining constant"
  private const val SOURCE_CGPM_CONVENTION = "CGPM exact conventional value"
  private const val SOURCE_CODATA_2022 = "CODATA 2022 (NIST physics.nist.gov/constants)"

  // ---------------------------------------------------------------------------
  // 1. Exact SI defining constants & exact conventional constants
  // ---------------------------------------------------------------------------

  /** Speed of light in vacuum `c` (m/s), exact. */
  const val SPEED_OF_LIGHT_C: Double = 299_792_458.0

  /** Planck constant `h` (J·s), exact. */
  const val PLANCK_CONSTANT_H: Double = 6.626_070_15e-34

  /** Elementary charge `e` (C), exact. */
  const val ELEMENTARY_CHARGE_E: Double = 1.602_176_634e-19

  /** Boltzmann constant `k_B` (J/K), exact. */
  const val BOLTZMANN_CONSTANT_KB: Double = 1.380_649e-23

  /** Avogadro constant `N_A` (mol⁻¹), exact. */
  const val AVOGADRO_CONSTANT_NA: Double = 6.022_140_76e23

  /** Caesium-133 ground-state hyperfine transition frequency `Δν_Cs` (Hz), exact. */
  const val HYPERFINE_CS133_NU: Double = 9_192_631_770.0

  /** Luminous efficacy of 540 THz monochromatic radiation `K_cd` (lm/W), exact. */
  const val LUMINOUS_EFFICACY_KCD: Double = 683.0

  /** Standard acceleration of gravity `g_n` (m/s²), exact conventional value (CGPM 1901). */
  const val STANDARD_GRAVITY_G0: Double = 9.806_65

  /** Standard atmosphere `atm` (Pa), exact conventional value (CGPM 1954). */
  const val STANDARD_ATMOSPHERE_ATM: Double = 101_325.0

  /** Exact electron-volt energy equivalent in joules (`1 eV = e × 1 V`). */
  const val ELECTRON_VOLT_IN_JOULES: Double = ELEMENTARY_CHARGE_E

  // ---------------------------------------------------------------------------
  // 2. Exact-derived constants (algebraic functions of exact SI constants)
  // ---------------------------------------------------------------------------

  /** Reduced Planck constant `ℏ = h / (2π)` (J·s). Exact mathematically; IEEE-754 rounded. */
  val REDUCED_PLANCK_HBAR: Double = PLANCK_CONSTANT_H / (2.0 * PI)

  /** Molar gas constant `R = N_A k_B` (J/(mol·K)), exact `8.31446261815324`. */
  val MOLAR_GAS_CONSTANT_R: Double = AVOGADRO_CONSTANT_NA * BOLTZMANN_CONSTANT_KB

  /** Faraday constant `F = N_A e` (C/mol), exact `96485.3321233100184`. */
  val FARADAY_CONSTANT_F: Double = AVOGADRO_CONSTANT_NA * ELEMENTARY_CHARGE_E

  /** Stefan–Boltzmann constant `σ = 2π⁵k_B⁴ / (15 h³ c²)` (W/(m²·K⁴)), exact definition. */
  val STEFAN_BOLTZMANN_SIGMA: Double =
    (2.0 * PI.pow(5) * BOLTZMANN_CONSTANT_KB.pow(4)) /
      (15.0 * PLANCK_CONSTANT_H.pow(3) * SPEED_OF_LIGHT_C * SPEED_OF_LIGHT_C)

  /** First radiation constant `c₁ = 2πhc²` (W·m²), exact definition. */
  val FIRST_RADIATION_C1: Double =
    2.0 * PI * PLANCK_CONSTANT_H * SPEED_OF_LIGHT_C * SPEED_OF_LIGHT_C

  /** Second radiation constant `c₂ = hc / k_B` (m·K), exact definition. */
  val SECOND_RADIATION_C2: Double =
    (PLANCK_CONSTANT_H * SPEED_OF_LIGHT_C) / BOLTZMANN_CONSTANT_KB

  /**
   * Wien displacement law constant `b = c₂ / x`, where `x = 4.9651142317442763` is the unique
   * positive root of `5(1 - e⁻ˣ) = x` (m·K).
   */
  const val WIEN_DISPLACEMENT_ROOT: Double = 4.965_114_231_744_276_3
  val WIEN_DISPLACEMENT_B: Double = SECOND_RADIATION_C2 / WIEN_DISPLACEMENT_ROOT

  /** Josephson constant `K_J = 2e / h` (Hz/V), exact definition. */
  val JOSEPHSON_CONSTANT_KJ: Double = (2.0 * ELEMENTARY_CHARGE_E) / PLANCK_CONSTANT_H

  /** von Klitzing constant `R_K = h / e²` (Ω), exact definition. */
  val VON_KLITZING_CONSTANT_RK: Double =
    PLANCK_CONSTANT_H / (ELEMENTARY_CHARGE_E * ELEMENTARY_CHARGE_E)

  /** Magnetic flux quantum `Φ₀ = h / (2e)` (Wb), exact definition. */
  val MAGNETIC_FLUX_QUANTUM_PHI0: Double = PLANCK_CONSTANT_H / (2.0 * ELEMENTARY_CHARGE_E)

  /** Conductance quantum `G₀ = 2e² / h` (S), exact definition. */
  val CONDUCTANCE_QUANTUM_G0: Double =
    (2.0 * ELEMENTARY_CHARGE_E * ELEMENTARY_CHARGE_E) / PLANCK_CONSTANT_H

  // ---------------------------------------------------------------------------
  // 3. Measured & measured-derived constants (CODATA 2022)
  // ---------------------------------------------------------------------------

  /** Newtonian constant of gravitation `G` (m³·kg⁻¹·s⁻²), CODATA 2022. */
  const val GRAVITATIONAL_CONSTANT_G: Double = 6.674_30e-11
  const val GRAVITATIONAL_CONSTANT_G_UNC: Double = 0.000_15e-11

  /** Fine-structure constant `α` (dimensionless), CODATA 2022. */
  const val FINE_STRUCTURE_ALPHA: Double = 7.297_352_564_3e-3
  const val FINE_STRUCTURE_ALPHA_UNC: Double = 0.000_000_001_1e-3

  /** Inverse fine-structure constant `α⁻¹` (dimensionless), CODATA 2022. */
  const val INVERSE_FINE_STRUCTURE_ALPHA_INV: Double = 137.035_999_177
  const val INVERSE_FINE_STRUCTURE_ALPHA_INV_UNC: Double = 0.000_000_021

  /** Vacuum magnetic permeability `μ₀` (H/m = N/A²), CODATA 2022 (`4παℏ/(e²c)`). */
  const val VACUUM_PERMEABILITY_MU0: Double = 1.256_637_061_27e-6
  const val VACUUM_PERMEABILITY_MU0_UNC: Double = 0.000_000_000_20e-6

  /** Vacuum electric permittivity `ε₀` (F/m), CODATA 2022 (`1/(μ₀c²)`). */
  const val VACUUM_PERMITTIVITY_EPS0: Double = 8.854_187_818_8e-12
  const val VACUUM_PERMITTIVITY_EPS0_UNC: Double = 0.000_000_001_4e-12

  /** Characteristic impedance of vacuum `Z₀ = μ₀c` (Ω), CODATA 2022. */
  const val VACUUM_IMPEDANCE_Z0: Double = 376.730_313_412
  const val VACUUM_IMPEDANCE_Z0_UNC: Double = 0.000_000_059

  /** Coulomb constant `k_e = 1 / (4πε₀)` (N·m²/C²), derived from CODATA 2022 `ε₀`. */
  val COULOMB_CONSTANT_KE: Double = 1.0 / (4.0 * PI * VACUUM_PERMITTIVITY_EPS0)
  val COULOMB_CONSTANT_KE_UNC: Double =
    COULOMB_CONSTANT_KE * (VACUUM_PERMITTIVITY_EPS0_UNC / VACUUM_PERMITTIVITY_EPS0)

  /** Electron mass `m_e` (kg), CODATA 2022. */
  const val ELECTRON_MASS_KG: Double = 9.109_383_713_9e-31
  const val ELECTRON_MASS_KG_UNC: Double = 0.000_000_002_8e-31

  /** Proton mass `m_p` (kg), CODATA 2022. */
  const val PROTON_MASS_KG: Double = 1.672_621_925_95e-27
  const val PROTON_MASS_KG_UNC: Double = 0.000_000_000_52e-27

  /** Neutron mass `m_n` (kg), CODATA 2022. */
  const val NEUTRON_MASS_KG: Double = 1.674_927_500_56e-27
  const val NEUTRON_MASS_KG_UNC: Double = 0.000_000_000_85e-27

  /** Unified atomic mass constant `m_u = 1 u` (kg), CODATA 2022. */
  const val ATOMIC_MASS_CONSTANT_KG: Double = 1.660_539_068_92e-27
  const val ATOMIC_MASS_CONSTANT_KG_UNC: Double = 0.000_000_000_52e-27

  /** Rydberg constant `R_∞` (m⁻¹), CODATA 2022. */
  const val RYDBERG_CONSTANT_RINF: Double = 10_973_731.568_157
  const val RYDBERG_CONSTANT_RINF_UNC: Double = 0.000_012

  /** Bohr radius `a₀` (m), CODATA 2022. */
  const val BOHR_RADIUS_A0: Double = 5.291_772_105_44e-11
  const val BOHR_RADIUS_A0_UNC: Double = 0.000_000_000_82e-11

  /** Bohr magneton `μ_B` (J/T), CODATA 2022. */
  const val BOHR_MAGNETON_MUB: Double = 9.274_010_065_7e-24
  const val BOHR_MAGNETON_MUB_UNC: Double = 0.000_000_002_9e-24

  /** Nuclear magneton `μ_N` (J/T), CODATA 2022. */
  const val NUCLEAR_MAGNETON_MUN: Double = 5.050_783_739_3e-27
  const val NUCLEAR_MAGNETON_MUN_UNC: Double = 0.000_000_001_6e-27

  /** Hartree energy `E_h` (J), CODATA 2022. */
  const val HARTREE_ENERGY_J: Double = 4.359_744_722_206_0e-18
  const val HARTREE_ENERGY_J_UNC: Double = 0.000_000_000_004_8e-18

  /** Hartree energy equivalent in eV, CODATA 2022. */
  const val HARTREE_ENERGY_EV: Double = 27.211_386_245_981
  const val HARTREE_ENERGY_EV_UNC: Double = 0.000_000_000_030

  /** Electron Compton wavelength `λ_C = h / (m_e c)` (m), CODATA 2022. */
  const val ELECTRON_COMPTON_WAVELENGTH_M: Double = 2.426_310_235_38e-12
  const val ELECTRON_COMPTON_WAVELENGTH_M_UNC: Double = 0.000_000_000_76e-12

  // ---------------------------------------------------------------------------
  // 4. Metadata registry
  // ---------------------------------------------------------------------------

  private fun rel(value: Double, unc: Double): Double = if (unc == 0.0 || value == 0.0) 0.0 else unc / value

  val registry: List<PhysicalConstant> = listOf(
    PhysicalConstant("c", "c", "Speed of light in vacuum", SPEED_OF_LIGHT_C, "m/s", 0.0, 0.0, ConstantKind.EXACT, SOURCE_SI_2019),
    PhysicalConstant("h", "h", "Planck constant", PLANCK_CONSTANT_H, "J·s", 0.0, 0.0, ConstantKind.EXACT, SOURCE_SI_2019),
    PhysicalConstant("e", "e", "Elementary charge", ELEMENTARY_CHARGE_E, "C", 0.0, 0.0, ConstantKind.EXACT, SOURCE_SI_2019),
    PhysicalConstant("k_B", "k_B", "Boltzmann constant", BOLTZMANN_CONSTANT_KB, "J/K", 0.0, 0.0, ConstantKind.EXACT, SOURCE_SI_2019),
    PhysicalConstant("N_A", "N_A", "Avogadro constant", AVOGADRO_CONSTANT_NA, "mol⁻¹", 0.0, 0.0, ConstantKind.EXACT, SOURCE_SI_2019),
    PhysicalConstant("nu_Cs", "Δν_Cs", "Caesium-133 hyperfine frequency", HYPERFINE_CS133_NU, "Hz", 0.0, 0.0, ConstantKind.EXACT, SOURCE_SI_2019),
    PhysicalConstant("K_cd", "K_cd", "Luminous efficacy at 540 THz", LUMINOUS_EFFICACY_KCD, "lm/W", 0.0, 0.0, ConstantKind.EXACT, SOURCE_SI_2019),
    PhysicalConstant("g_0", "g_n", "Standard acceleration of gravity", STANDARD_GRAVITY_G0, "m/s²", 0.0, 0.0, ConstantKind.EXACT, SOURCE_CGPM_CONVENTION),
    PhysicalConstant("atm", "atm", "Standard atmosphere", STANDARD_ATMOSPHERE_ATM, "Pa", 0.0, 0.0, ConstantKind.EXACT, SOURCE_CGPM_CONVENTION),

    PhysicalConstant("hbar", "ℏ", "Reduced Planck constant", REDUCED_PLANCK_HBAR, "J·s", 0.0, 0.0, ConstantKind.DERIVED, SOURCE_SI_2019, "h / (2π); exact definition"),
    PhysicalConstant("R", "R", "Molar gas constant", MOLAR_GAS_CONSTANT_R, "J/(mol·K)", 0.0, 0.0, ConstantKind.DERIVED, SOURCE_SI_2019, "N_A · k_B; exact"),
    PhysicalConstant("F", "F", "Faraday constant", FARADAY_CONSTANT_F, "C/mol", 0.0, 0.0, ConstantKind.DERIVED, SOURCE_SI_2019, "N_A · e; exact"),
    PhysicalConstant("sigma_SB", "σ", "Stefan–Boltzmann constant", STEFAN_BOLTZMANN_SIGMA, "W/(m²·K⁴)", 0.0, 0.0, ConstantKind.DERIVED, SOURCE_SI_2019, "2π⁵k_B⁴ / (15h³c²); exact definition"),
    PhysicalConstant("c_1", "c₁", "First radiation constant", FIRST_RADIATION_C1, "W·m²", 0.0, 0.0, ConstantKind.DERIVED, SOURCE_SI_2019, "2πhc²; exact definition"),
    PhysicalConstant("c_2", "c₂", "Second radiation constant", SECOND_RADIATION_C2, "m·K", 0.0, 0.0, ConstantKind.DERIVED, SOURCE_SI_2019, "hc / k_B; exact definition"),
    PhysicalConstant("b_Wien", "b", "Wien displacement law constant", WIEN_DISPLACEMENT_B, "m·K", 0.0, 0.0, ConstantKind.DERIVED, SOURCE_SI_2019, "c₂ / x where 5(1 - e⁻ˣ) = x"),
    PhysicalConstant("K_J", "K_J", "Josephson constant", JOSEPHSON_CONSTANT_KJ, "Hz/V", 0.0, 0.0, ConstantKind.DERIVED, SOURCE_SI_2019, "2e / h; exact definition"),
    PhysicalConstant("R_K", "R_K", "von Klitzing constant", VON_KLITZING_CONSTANT_RK, "Ω", 0.0, 0.0, ConstantKind.DERIVED, SOURCE_SI_2019, "h / e²; exact definition"),
    PhysicalConstant("Phi_0", "Φ₀", "Magnetic flux quantum", MAGNETIC_FLUX_QUANTUM_PHI0, "Wb", 0.0, 0.0, ConstantKind.DERIVED, SOURCE_SI_2019, "h / (2e); exact definition"),
    PhysicalConstant("G_0", "G₀", "Conductance quantum", CONDUCTANCE_QUANTUM_G0, "S", 0.0, 0.0, ConstantKind.DERIVED, SOURCE_SI_2019, "2e² / h; exact definition"),

    PhysicalConstant("G", "G", "Newtonian constant of gravitation", GRAVITATIONAL_CONSTANT_G, "m³/(kg·s²)", GRAVITATIONAL_CONSTANT_G_UNC, rel(GRAVITATIONAL_CONSTANT_G, GRAVITATIONAL_CONSTANT_G_UNC), ConstantKind.MEASURED, SOURCE_CODATA_2022),
    PhysicalConstant("alpha", "α", "Fine-structure constant", FINE_STRUCTURE_ALPHA, "1", FINE_STRUCTURE_ALPHA_UNC, rel(FINE_STRUCTURE_ALPHA, FINE_STRUCTURE_ALPHA_UNC), ConstantKind.MEASURED, SOURCE_CODATA_2022),
    PhysicalConstant("alpha_inv", "α⁻¹", "Inverse fine-structure constant", INVERSE_FINE_STRUCTURE_ALPHA_INV, "1", INVERSE_FINE_STRUCTURE_ALPHA_INV_UNC, rel(INVERSE_FINE_STRUCTURE_ALPHA_INV, INVERSE_FINE_STRUCTURE_ALPHA_INV_UNC), ConstantKind.DERIVED, SOURCE_CODATA_2022, "1 / α"),
    PhysicalConstant("mu_0", "μ₀", "Vacuum magnetic permeability", VACUUM_PERMEABILITY_MU0, "H/m", VACUUM_PERMEABILITY_MU0_UNC, rel(VACUUM_PERMEABILITY_MU0, VACUUM_PERMEABILITY_MU0_UNC), ConstantKind.DERIVED, SOURCE_CODATA_2022, "4παℏ / (e²c)"),
    PhysicalConstant("eps_0", "ε₀", "Vacuum electric permittivity", VACUUM_PERMITTIVITY_EPS0, "F/m", VACUUM_PERMITTIVITY_EPS0_UNC, rel(VACUUM_PERMITTIVITY_EPS0, VACUUM_PERMITTIVITY_EPS0_UNC), ConstantKind.DERIVED, SOURCE_CODATA_2022, "1 / (μ₀c²)"),
    PhysicalConstant("Z_0", "Z₀", "Characteristic impedance of vacuum", VACUUM_IMPEDANCE_Z0, "Ω", VACUUM_IMPEDANCE_Z0_UNC, rel(VACUUM_IMPEDANCE_Z0, VACUUM_IMPEDANCE_Z0_UNC), ConstantKind.DERIVED, SOURCE_CODATA_2022, "μ₀c"),
    PhysicalConstant("k_e", "k_e", "Coulomb constant", COULOMB_CONSTANT_KE, "N·m²/C²", COULOMB_CONSTANT_KE_UNC, rel(COULOMB_CONSTANT_KE, COULOMB_CONSTANT_KE_UNC), ConstantKind.DERIVED, SOURCE_CODATA_2022, "1 / (4πε₀)"),
    PhysicalConstant("m_e", "m_e", "Electron mass", ELECTRON_MASS_KG, "kg", ELECTRON_MASS_KG_UNC, rel(ELECTRON_MASS_KG, ELECTRON_MASS_KG_UNC), ConstantKind.MEASURED, SOURCE_CODATA_2022),
    PhysicalConstant("m_p", "m_p", "Proton mass", PROTON_MASS_KG, "kg", PROTON_MASS_KG_UNC, rel(PROTON_MASS_KG, PROTON_MASS_KG_UNC), ConstantKind.MEASURED, SOURCE_CODATA_2022),
    PhysicalConstant("m_n", "m_n", "Neutron mass", NEUTRON_MASS_KG, "kg", NEUTRON_MASS_KG_UNC, rel(NEUTRON_MASS_KG, NEUTRON_MASS_KG_UNC), ConstantKind.MEASURED, SOURCE_CODATA_2022),
    PhysicalConstant("m_u", "m_u", "Atomic mass constant", ATOMIC_MASS_CONSTANT_KG, "kg", ATOMIC_MASS_CONSTANT_KG_UNC, rel(ATOMIC_MASS_CONSTANT_KG, ATOMIC_MASS_CONSTANT_KG_UNC), ConstantKind.MEASURED, SOURCE_CODATA_2022),
    PhysicalConstant("R_inf", "R_∞", "Rydberg constant", RYDBERG_CONSTANT_RINF, "m⁻¹", RYDBERG_CONSTANT_RINF_UNC, rel(RYDBERG_CONSTANT_RINF, RYDBERG_CONSTANT_RINF_UNC), ConstantKind.DERIVED, SOURCE_CODATA_2022, "α² m_e c / (2h)"),
    PhysicalConstant("a_0", "a₀", "Bohr radius", BOHR_RADIUS_A0, "m", BOHR_RADIUS_A0_UNC, rel(BOHR_RADIUS_A0, BOHR_RADIUS_A0_UNC), ConstantKind.DERIVED, SOURCE_CODATA_2022, "ℏ / (m_e c α)"),
    PhysicalConstant("mu_B", "μ_B", "Bohr magneton", BOHR_MAGNETON_MUB, "J/T", BOHR_MAGNETON_MUB_UNC, rel(BOHR_MAGNETON_MUB, BOHR_MAGNETON_MUB_UNC), ConstantKind.DERIVED, SOURCE_CODATA_2022, "eℏ / (2 m_e)"),
    PhysicalConstant("mu_N", "μ_N", "Nuclear magneton", NUCLEAR_MAGNETON_MUN, "J/T", NUCLEAR_MAGNETON_MUN_UNC, rel(NUCLEAR_MAGNETON_MUN, NUCLEAR_MAGNETON_MUN_UNC), ConstantKind.DERIVED, SOURCE_CODATA_2022, "eℏ / (2 m_p)"),
    PhysicalConstant("E_h", "E_h", "Hartree energy", HARTREE_ENERGY_J, "J", HARTREE_ENERGY_J_UNC, rel(HARTREE_ENERGY_J, HARTREE_ENERGY_J_UNC), ConstantKind.DERIVED, SOURCE_CODATA_2022, "α² m_e c²"),
    PhysicalConstant("lambda_C", "λ_C", "Electron Compton wavelength", ELECTRON_COMPTON_WAVELENGTH_M, "m", ELECTRON_COMPTON_WAVELENGTH_M_UNC, rel(ELECTRON_COMPTON_WAVELENGTH_M, ELECTRON_COMPTON_WAVELENGTH_M_UNC), ConstantKind.DERIVED, SOURCE_CODATA_2022, "h / (m_e c)"),
  )

  private val registryMap: Map<String, PhysicalConstant> = registry.associateBy { it.id }

  /** Looks up a physical constant entry by [id], or returns `null` if unknown. */
  fun byId(id: String): PhysicalConstant? = registryMap[id]
}
