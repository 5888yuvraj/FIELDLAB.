package com.example.physics.foundations

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhysicalConstantsAndUnitsTest {

  private fun assertThrowsIae(block: () -> Unit) {
    try {
      block()
      throw AssertionError("Expected IllegalArgumentException but none was thrown")
    } catch (_: IllegalArgumentException) {
      // Expected
    }
  }

  private fun assertRelClose(expected: Double, actual: Double, relTol: Double, msg: String = "") {
    val tol = relTol * maxOf(1.0, abs(expected))
    assertEquals(msg, expected, actual, if (abs(expected) < 1.0) relTol * abs(expected) else tol)
  }

  @Test
  fun exactDefiningConstants_haveExactValuesAndZeroUncertainty() {
    val exactIds = listOf("c", "h", "e", "k_B", "N_A", "nu_Cs", "K_cd", "g_0", "atm")
    for (id in exactIds) {
      val entry = PhysicalConstants.byId(id)
      assertNotNull("Missing constant $id", entry)
      assertEquals(ConstantKind.EXACT, entry!!.kind)
      assertTrue(entry.isExact)
      assertEquals(0.0, entry.standardUncertainty, 0.0)
      assertEquals(0.0, entry.relativeUncertainty, 0.0)
    }
    assertEquals(299_792_458.0, PhysicalConstants.SPEED_OF_LIGHT_C, 0.0)
    assertEquals(6.626_070_15e-34, PhysicalConstants.PLANCK_CONSTANT_H, 0.0)
    assertEquals(1.602_176_634e-19, PhysicalConstants.ELEMENTARY_CHARGE_E, 0.0)
    assertEquals(1.380_649e-23, PhysicalConstants.BOLTZMANN_CONSTANT_KB, 0.0)
    assertEquals(6.022_140_76e23, PhysicalConstants.AVOGADRO_CONSTANT_NA, 0.0)
    assertEquals(9_192_631_770.0, PhysicalConstants.HYPERFINE_CS133_NU, 0.0)
    assertEquals(683.0, PhysicalConstants.LUMINOUS_EFFICACY_KCD, 0.0)
  }

  @Test
  fun exactDerivedConstants_satisfyAlgebraicDefinitions() {
    assertRelClose(8.314_462_618_153_24, PhysicalConstants.MOLAR_GAS_CONSTANT_R, 1e-14, "R")
    assertRelClose(96_485.332_123_310_02, PhysicalConstants.FARADAY_CONSTANT_F, 1e-14, "F")
    assertRelClose(5.670_374_419_184_429e-8, PhysicalConstants.STEFAN_BOLTZMANN_SIGMA, 1e-12, "sigma_SB")
    assertRelClose(2.897_771_955e-3, PhysicalConstants.WIEN_DISPLACEMENT_B, 1e-9, "Wien b")
    assertRelClose(1.0, PhysicalConstants.JOSEPHSON_CONSTANT_KJ * PhysicalConstants.MAGNETIC_FLUX_QUANTUM_PHI0, 1e-15, "K_J * Phi_0")
    assertRelClose(2.0, PhysicalConstants.VON_KLITZING_CONSTANT_RK * PhysicalConstants.CONDUCTANCE_QUANTUM_G0, 1e-15, "R_K * G_0")
    assertRelClose(
      2.0 / PhysicalConstants.ELEMENTARY_CHARGE_E,
      PhysicalConstants.JOSEPHSON_CONSTANT_KJ * PhysicalConstants.VON_KLITZING_CONSTANT_RK,
      1e-14,
      "K_J * R_K = 2/e",
    )
    assertRelClose(
      PhysicalConstants.PLANCK_CONSTANT_H / (2.0 * PI),
      PhysicalConstants.REDUCED_PLANCK_HBAR,
      1e-15,
      "hbar",
    )
  }

  @Test
  fun codata2022MeasuredConstants_areMutuallyConsistentWithinUncertainty() {
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val h = PhysicalConstants.PLANCK_CONSTANT_H
    val hbar = PhysicalConstants.REDUCED_PLANCK_HBAR
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val alpha = PhysicalConstants.FINE_STRUCTURE_ALPHA
    val mu0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val me = PhysicalConstants.ELECTRON_MASS_KG
    val mp = PhysicalConstants.PROTON_MASS_KG

    assertFalse(PhysicalConstants.byId("G")!!.isExact)
    assertTrue(PhysicalConstants.byId("G")!!.standardUncertainty > 0.0)
    assertEquals(ConstantKind.MEASURED, PhysicalConstants.byId("G")!!.kind)
    assertEquals(ConstantKind.DERIVED, PhysicalConstants.byId("mu_0")!!.kind)
    assertTrue(PhysicalConstants.byId("mu_0")!!.relativeUncertainty > 1e-10)

    // 1 / (mu0 * eps0 * c^2) == 1 within 1e-9
    assertRelClose(1.0, mu0 * eps0 * c * c, 1e-9, "mu0 * eps0 * c^2")
    // Z0 == mu0 * c
    assertRelClose(mu0 * c, PhysicalConstants.VACUUM_IMPEDANCE_Z0, 1e-9, "Z0")
    // mu0 == 4 * pi * alpha * hbar / (e^2 * c)
    assertRelClose((4.0 * PI * alpha * hbar) / (e * e * c), mu0, 1e-9, "mu0 from alpha")
    // alpha * alpha_inv == 1
    assertRelClose(1.0, alpha * PhysicalConstants.INVERSE_FINE_STRUCTURE_ALPHA_INV, 1e-9, "alpha * alpha^-1")
    // Bohr radius a0 == hbar / (m_e * c * alpha)
    assertRelClose(hbar / (me * c * alpha), PhysicalConstants.BOHR_RADIUS_A0, 1e-9, "a0")
    // Rydberg constant R_inf == alpha^2 * m_e * c / (2 h)
    assertRelClose((alpha * alpha * me * c) / (2.0 * h), PhysicalConstants.RYDBERG_CONSTANT_RINF, 1e-9, "R_inf")
    // Hartree energy E_h == alpha^2 * m_e * c^2
    assertRelClose(alpha * alpha * me * c * c, PhysicalConstants.HARTREE_ENERGY_J, 1e-9, "E_h")
    assertRelClose(
      PhysicalConstants.HARTREE_ENERGY_J / e,
      PhysicalConstants.HARTREE_ENERGY_EV,
      1e-9,
      "E_h in eV",
    )
    // Compton wavelength lambda_C == h / (m_e * c)
    assertRelClose(h / (me * c), PhysicalConstants.ELECTRON_COMPTON_WAVELENGTH_M, 1e-9, "lambda_C")
    // Bohr & nuclear magnetons
    assertRelClose((e * hbar) / (2.0 * me), PhysicalConstants.BOHR_MAGNETON_MUB, 1e-9, "mu_B")
    assertRelClose((e * hbar) / (2.0 * mp), PhysicalConstants.NUCLEAR_MAGNETON_MUN, 1e-9, "mu_N")
    // Registry contains no duplicate IDs
    val ids = PhysicalConstants.registry.map { it.id }
    assertEquals(ids.size, ids.toSet().size)
  }

  @Test
  fun linearUnitConversions_coverAllDomainsAccurately() {
    // Length & astronomy
    assertRelClose(10.0, UnitsConverter.convert(1.0, UnitsConverter.NANOMETER, UnitsConverter.ANGSTROM), 1e-14)
    assertRelClose(25.4, UnitsConverter.convert(1.0, UnitsConverter.INCH, UnitsConverter.MILLIMETER), 1e-14)
    assertRelClose(3.261_563_777, UnitsConverter.convert(1.0, UnitsConverter.PARSEC, UnitsConverter.LIGHT_YEAR), 1e-7)

    // Mass & relativistic mass
    assertRelClose(931.494_103_72, UnitsConverter.convert(1.0, UnitsConverter.ATOMIC_MASS_UNIT, UnitsConverter.MEV_OVER_C2), 1e-8)
    assertRelClose(0.510_998_950_69, UnitsConverter.convert(1.0, UnitsConverter.ELECTRON_MASS_UNIT, UnitsConverter.MEV_OVER_C2), 1e-8)

    // Energy & power & pressure
    assertRelClose(1e7, UnitsConverter.convert(1.0, UnitsConverter.JOULE, UnitsConverter.ERG), 1e-14)
    assertRelClose(4.184, UnitsConverter.convert(1.0, UnitsConverter.CALORIE_TH, UnitsConverter.JOULE), 1e-14)
    assertRelClose(3.6e6, UnitsConverter.convert(1.0, UnitsConverter.KILOWATT_HOUR, UnitsConverter.JOULE), 1e-14)
    assertRelClose(2.0, UnitsConverter.convert(1.0, UnitsConverter.HARTREE, UnitsConverter.RYDBERG), 1e-14)
    assertRelClose(760.0, UnitsConverter.convert(1.0, UnitsConverter.ATMOSPHERE, UnitsConverter.TORR), 1e-14)
    assertRelClose(1.01325, UnitsConverter.convert(1.0, UnitsConverter.ATMOSPHERE, UnitsConverter.BAR), 1e-14)

    // EM & angle
    assertRelClose(1e4, UnitsConverter.convert(1.0, UnitsConverter.TESLA, UnitsConverter.GAUSS), 1e-14)
    assertRelClose(180.0, UnitsConverter.convert(PI, UnitsConverter.RADIAN, UnitsConverter.DEGREE), 1e-14)
    assertRelClose(3600.0, UnitsConverter.convert(1.0, UnitsConverter.DEGREE, UnitsConverter.ARCSECOND), 1e-12)

    // Velocity & viscosity & thermal
    assertRelClose(10.0, UnitsConverter.convert(36.0, UnitsConverter.KM_PER_H, UnitsConverter.M_PER_S), 1e-14)
    assertRelClose(1000.0, UnitsConverter.convert(1.0, UnitsConverter.PA_SECOND, UnitsConverter.CENTIPOISE), 1e-14)
    assertRelClose(4184.0, UnitsConverter.convert(1.0, UnitsConverter.CAL_PER_G_K, UnitsConverter.J_PER_KG_K), 1e-14)
  }

  @Test
  fun affineTemperatureConversions_andIntervals_areExact() {
    assertEquals(0.0, UnitsConverter.convert(-273.15, UnitsConverter.CELSIUS, UnitsConverter.KELVIN), 1e-12)
    assertEquals(273.15, UnitsConverter.convert(0.0, UnitsConverter.CELSIUS, UnitsConverter.KELVIN), 1e-12)
    assertEquals(373.15, UnitsConverter.convert(100.0, UnitsConverter.CELSIUS, UnitsConverter.KELVIN), 1e-12)
    assertEquals(212.0, UnitsConverter.convert(100.0, UnitsConverter.CELSIUS, UnitsConverter.FAHRENHEIT), 1e-11)
    assertEquals(-40.0, UnitsConverter.convert(-40.0, UnitsConverter.CELSIUS, UnitsConverter.FAHRENHEIT), 1e-11)
    assertEquals(0.0, UnitsConverter.convert(0.0, UnitsConverter.KELVIN, UnitsConverter.RANKINE), 1e-12)
    assertEquals(491.67, UnitsConverter.convert(273.15, UnitsConverter.KELVIN, UnitsConverter.RANKINE), 1e-10)

    // Intervals ignore offsets
    assertEquals(18.0, UnitsConverter.convertTemperatureInterval(10.0, UnitsConverter.CELSIUS, UnitsConverter.FAHRENHEIT), 1e-12)
    assertEquals(10.0, UnitsConverter.convertTemperatureInterval(10.0, UnitsConverter.CELSIUS, UnitsConverter.KELVIN), 1e-12)

    // Unphysical temperatures below 0 K rejected
    val res = UnitsConverter.tryConvert(-274.0, UnitsConverter.CELSIUS, UnitsConverter.KELVIN)
    assertTrue(res is UnitConversionResult.Err && res.failure is UnitConversionFailure.UnphysicalTemperature)
    assertThrowsIae { UnitsConverter.convert(-1.0, UnitsConverter.KELVIN, UnitsConverter.CELSIUS) }
  }

  @Test
  fun dimensionalMismatchesAndNonFiniteInputs_areRejected() {
    val badPairs = listOf(
      UnitsConverter.METER to UnitsConverter.KILOGRAM,
      UnitsConverter.ELECTRON_VOLT to UnitsConverter.HERTZ,
      UnitsConverter.ELECTRON_VOLT to UnitsConverter.NANOMETER,
      UnitsConverter.NEWTON to UnitsConverter.JOULE,
      UnitsConverter.TESLA to UnitsConverter.VOLT,
      UnitsConverter.RADIAN to UnitsConverter.STERADIAN,
      UnitsConverter.KELVIN to UnitsConverter.JOULE,
    )
    for ((from, to) in badPairs) {
      val res = UnitsConverter.tryConvert(1.0, from, to)
      assertTrue("Expected DimensionMismatch for ${from.symbol} -> ${to.symbol}",
        res is UnitConversionResult.Err && res.failure is UnitConversionFailure.DimensionMismatch)
      assertThrowsIae { UnitsConverter.convert(1.0, from, to) }
    }

    assertTrue(UnitsConverter.tryConvert(Double.NaN, UnitsConverter.METER, UnitsConverter.KILOMETER) is UnitConversionResult.Err)
    assertTrue(UnitsConverter.tryConvert(Double.POSITIVE_INFINITY, UnitsConverter.JOULE, UnitsConverter.ERG) is UnitConversionResult.Err)
    assertEquals(SiDimension.FORCE, SiDimension.MASS * SiDimension.ACCELERATION)
    assertEquals(SiDimension.ENERGY, SiDimension.FORCE * SiDimension.LENGTH)
    assertEquals(SiDimension.POWER, SiDimension.ENERGY / SiDimension.TIME)
    assertEquals(SiDimension.VELOCITY, SiDimension.LENGTH.pow(1) / SiDimension.TIME)
  }

  @Test
  fun explicitDomainCorrespondenceHelpers_roundTripCleanly() {
    // 1239.841984 nm ~ 1 eV
    val eEv = UnitsConverter.photonEnergyEvFromWavelengthNm(1239.841_984)
    assertRelClose(1.0, eEv, 1e-7, "1239.84 nm photon energy")
    assertRelClose(532.0, UnitsConverter.wavelengthNmFromPhotonEnergyEv(UnitsConverter.photonEnergyEvFromWavelengthNm(532.0)), 1e-12)
    assertRelClose(20_000.0, UnitsConverter.wavenumberInvCmFromWavelengthNm(500.0), 1e-12)
    assertRelClose(500.0, UnitsConverter.wavelengthNmFromWavenumberInvCm(20_000.0), 1e-12)
    // Room temperature k_B * 300 K ≈ 0.025852 eV
    assertRelClose(0.025_852_0, UnitsConverter.thermalEnergyEvFromTemperatureK(300.0), 1e-5)
    assertRelClose(300.0, UnitsConverter.temperatureKFromThermalEnergyJ(UnitsConverter.thermalEnergyJFromTemperatureK(300.0)), 1e-12)
    // Decibels
    assertEquals(3.010_299_956_639_812, UnitsConverter.decibelsFromPowerRatio(2.0), 1e-12)
    assertEquals(20.0, UnitsConverter.decibelsFromAmplitudeRatio(10.0), 1e-12)
    assertRelClose(100.0, UnitsConverter.powerRatioFromDecibels(20.0), 1e-12)
  }
}
