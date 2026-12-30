package com.example.physics.atmosphere

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

class AtmosphericPhysicsEngineTest {

  @Test
  fun isothermalBarometricAndHydrostaticConsistency() {
    val s0 = AtmosphericPhysicsEngine.isothermalBarometricState(0.0).getOrThrow()
    val sH = AtmosphericPhysicsEngine.isothermalBarometricState(s0.scaleHeightM).getOrThrow()

    assertEquals(AtmosphereConstants.STANDARD_PRESSURE_PA, s0.pressurePa, 1e-6)
    assertEquals(1.225, s0.densityKgM3, 0.005)
    assertTrue("Earth scale height ≈ 8.43 km", s0.scaleHeightM in 8300.0..8600.0)
    assertEquals(exp(-1.0), sH.pressurePa / s0.pressurePa, 1e-12)
    assertTrue("Ideal-gas residual should vanish", s0.idealGasResidualPa < 1e-6)

    // Layered US Standard 1976 benchmark at 11 km tropopause: T = 216.65 K, P ≈ 22,632 Pa
    val s11 = AtmosphericPhysicsEngine.layeredBarometricState(11_000.0).getOrThrow()
    assertEquals(216.65, s11.temperatureK, 0.05)
    assertEquals(22_632.0, s11.pressurePa, 100.0)

    // Hydrostatic check ∫ ρ g dz == P(z1) - P(z2) across troposphere & stratosphere boundary
    val hc = AtmosphericPhysicsEngine.verifyHydrostaticConsistency(0.0, 25_000.0).getOrThrow()
    assertTrue("Relative hydrostatic residual too high: ${hc.relativeResidual}", hc.relativeResidual < 1e-6)
  }

  @Test
  fun dryAndMoistAdiabaticLapseRates() {
    val warm = AtmosphericPhysicsEngine.adiabaticLapseRates(300.0, 101_325.0).getOrThrow()
    val cold = AtmosphericPhysicsEngine.adiabaticLapseRates(230.0, 101_325.0).getOrThrow()

    // Dry adiabatic lapse rate ≈ 9.76 K/km (0.00976 K/m)
    assertEquals(0.00976, warm.dryLapseRateKPerM, 0.0001)
    // Moist lapse rate at 300 K, 1 atm is strongly reduced (~3.8–4.8 K/km)
    assertTrue("Warm moist lapse rate ${warm.moistLapseRateKPerM}", warm.moistLapseRateKPerM in 0.0032..0.0055)
    assertTrue(warm.moistLapseRateKPerM < warm.dryLapseRateKPerM)
    // At very cold temperatures, saturation vapor pressure vanishes so Γ_m → Γ_d
    assertTrue(abs(cold.moistLapseRateKPerM - cold.dryLapseRateKPerM) / cold.dryLapseRateKPerM < 0.02)
  }

  @Test
  fun radiativeEquilibriumGreyGreenhouseAndCo2Forcing() {
    val tEq = AtmosphericPhysicsEngine.bareRockEquilibriumTempK().getOrThrow()
    // Earth bare-rock T_eq with S0=1361, α=0.30 ≈ 254.6 K
    assertEquals(254.6, tEq, 0.5)

    // Zero-emissivity single layer reduces to bare-rock equilibrium
    val eps0 = AtmosphericPhysicsEngine.singleLayerGreyGreenhouse(0.0).getOrThrow()
    assertEquals(tEq, eps0.surfaceTempK, 1e-9)
    assertEquals(0.0, eps0.greenhouseWarmingK, 1e-9)

    // Opaque single layer (ε=1): exact T_s = 2^(1/4) T_eq
    val eps1 = AtmosphericPhysicsEngine.singleLayerGreyGreenhouse(1.0).getOrThrow()
    assertEquals(tEq * 2.0.pow(0.25), eps1.surfaceTempK, 1e-9)

    // Partial emissivity ε = 0.78 yields Earth-like ~288 K
    val epsEarth = AtmosphericPhysicsEngine.singleLayerGreyGreenhouse(0.78).getOrThrow()
    assertEquals(288.1, epsEarth.surfaceTempK, 1.0)

    // N-layer opaque matches 1-layer opaque for N=1 and scales as (N+1)^(1/4)
    val n0 = AtmosphericPhysicsEngine.opaqueNLayerGreenhouse(0).getOrThrow()
    val n1 = AtmosphericPhysicsEngine.opaqueNLayerGreenhouse(1).getOrThrow()
    val n3 = AtmosphericPhysicsEngine.opaqueNLayerGreenhouse(3).getOrThrow()
    assertEquals(tEq, n0.surfaceTempK, 1e-9)
    assertEquals(eps1.surfaceTempK, n1.surfaceTempK, 1e-9)
    assertEquals(tEq * 4.0.pow(0.25), n3.surfaceTempK, 1e-9)

    // Two-stream optical depth τ = 2 matches 1-layer opaque (1 + 2/2 = 2)
    val tau2 = AtmosphericPhysicsEngine.greyOpticalDepthGreenhouse(2.0).getOrThrow()
    assertEquals(eps1.surfaceTempK, tau2.surfaceTempK, 1e-9)

    // Doubled CO2 forcing: 5.35 * ln(2) ≈ 3.708 W/m²
    val df2x = AtmosphericPhysicsEngine.co2RadiativeForcingWm2(560.0, 280.0).getOrThrow()
    assertEquals(5.35 * ln(2.0), df2x, 1e-10)
  }

  @Test
  fun aerosolOpticalDepthBeerLambertAndForcingSign() {
    val zeroTau = AtmosphericPhysicsEngine.aerosolOptics(0.0).getOrThrow()
    assertEquals(1.0, zeroTau.directTransmittance, 1e-12)
    assertEquals(0.0, zeroTau.attenuationFraction, 1e-12)

    val tauZenith = AtmosphericPhysicsEngine.aerosolOptics(0.2, solarZenithRad = 0.0).getOrThrow()
    val tau60 = AtmosphericPhysicsEngine.aerosolOptics(0.2, solarZenithRad = PI / 3.0).getOrThrow()
    // At θ_z = 60°, air mass = 2 → T(60°) = T(0°)²
    assertEquals(tauZenith.directTransmittance * tauZenith.directTransmittance, tau60.directTransmittance, 1e-12)

    // Angstrom scaling: shorter wavelength gives larger τ for α > 0
    val blue = AtmosphericPhysicsEngine.aerosolOptics(0.2, 550.0, 440.0, angstromExponent = 1.5).getOrThrow()
    assertEquals(0.2 * (440.0 / 550.0).pow(-1.5), blue.opticalDepthAtLambda, 1e-12)
    assertTrue(blue.opticalDepthAtLambda > tauZenith.opticalDepthAtLambda)

    // Pure scattering sulfate over dark ocean cools (ΔF < 0); absorbing soot over bright snow warms (ΔF > 0)
    val sulfate = AtmosphericPhysicsEngine.aerosolOptics(0.1, singleScatteringAlbedo = 1.0, surfaceAlbedo = 0.08).getOrThrow()
    val soot = AtmosphericPhysicsEngine.aerosolOptics(0.1, singleScatteringAlbedo = 0.2, surfaceAlbedo = 0.7).getOrThrow()
    assertNotNull(sulfate.directRadiativeForcingWm2)
    assertTrue("Pure scattering aerosol should cool: ${sulfate.directRadiativeForcingWm2}", sulfate.directRadiativeForcingWm2!! < 0.0)
    assertTrue("Absorbing soot over snow should warm: ${soot.directRadiativeForcingWm2}", soot.directRadiativeForcingWm2!! > 0.0)
  }

  @Test
  fun invalidAtmosphereParametersRejectedCleanly() {
    assertTrue(AtmosphericPhysicsEngine.isothermalBarometricState(-10.0) is AtmosphereResult.Err)
    assertTrue(AtmosphericPhysicsEngine.isothermalBarometricState(0.0, temperatureK = 0.0) is AtmosphereResult.Err)
    assertTrue(AtmosphericPhysicsEngine.layeredBarometricState(100_000.0) is AtmosphereResult.Err)
    assertTrue(AtmosphericPhysicsEngine.verifyHydrostaticConsistency(5000.0, 1000.0) is AtmosphereResult.Err)
    assertTrue(AtmosphericPhysicsEngine.adiabaticLapseRates(373.15, 50_000.0) is AtmosphereResult.Err) // P < e_s boiling
    assertTrue(AtmosphericPhysicsEngine.bareRockEquilibriumTempK(bondAlbedo = 1.0) is AtmosphereResult.Err)
    assertTrue(AtmosphericPhysicsEngine.singleLayerGreyGreenhouse(1.2) is AtmosphereResult.Err)
    assertTrue(AtmosphericPhysicsEngine.opaqueNLayerGreenhouse(-1) is AtmosphereResult.Err)
    assertTrue(AtmosphericPhysicsEngine.co2RadiativeForcingWm2(0.0) is AtmosphereResult.Err)
    assertTrue(AtmosphericPhysicsEngine.aerosolOptics(0.2, solarZenithRad = 88.0 * PI / 180.0) is AtmosphereResult.Err)
    assertTrue(AtmosphericPhysicsEngine.aerosolOptics(0.2, singleScatteringAlbedo = 1.5) is AtmosphereResult.Err)
  }
}
