package com.example.physics.fusion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class FusionEngineeringEngineTest {

  @Test
  fun reactionEnergeticsAndProductEnergyPartition() {
    val dt = FusionEngineeringEngine.reactionEnergetics(FusionReaction.DT).getOrThrow()
    // D + T → He-4 (3.54 MeV / ~20%) + n (14.05 MeV / ~80%)
    assertEquals(17.589, dt.qValueMeV, 1e-6)
    assertEquals(dt.qValueMeV, dt.chargedEnergyMeV + dt.neutronEnergyMeV, 1e-12)
    assertEquals(3.54, dt.chargedEnergyMeV, 0.05)
    assertEquals(14.05, dt.neutronEnergyMeV, 0.05)
    assertEquals(0.201, dt.chargedFraction, 0.005)

    // Aneutronic p-B11 assigns 100% of Q to charged products
    val pb11 = FusionEngineeringEngine.reactionEnergetics(FusionReaction.P_B11).getOrThrow()
    assertEquals(0.0, pb11.neutronEnergyMeV, 0.0)
    assertEquals(1.0, pb11.chargedFraction, 1e-12)
  }

  @Test
  fun boschHaleDtReactivityAndRateCalculations() {
    // Canonical Bosch-Hale D-T benchmarks: 10 keV ≈ 1.13e-22, 15 keV ≈ 2.75e-22, 64 keV ≈ 8.5e-22 m³/s
    val r10 = FusionEngineeringEngine.boschHaleDtReactivityM3PerS(10.0).getOrThrow()
    val r15 = FusionEngineeringEngine.boschHaleDtReactivityM3PerS(15.0).getOrThrow()
    val r64 = FusionEngineeringEngine.boschHaleDtReactivityM3PerS(64.0).getOrThrow()
    assertTrue("D-T <σv>(10 keV) = $r10", r10 in 1.0e-22..1.3e-22)
    assertTrue("D-T <σv>(15 keV) = $r15", r15 in 2.5e-22..3.0e-22)
    assertTrue("D-T <σv>(64 keV) = $r64", r64 in 8.0e-22..9.5e-22)
    assertTrue(r64 > r15 && r15 > r10)

    // Out-of-domain temperatures rejected
    assertTrue(FusionEngineeringEngine.boschHaleDtReactivityM3PerS(0.1) is FusionResult.Err)
    assertTrue(FusionEngineeringEngine.boschHaleDtReactivityM3PerS(150.0) is FusionResult.Err)

    // Identical reactant D-D factor 1/2
    val n = 1.0e20
    val sv = 1.0e-24
    val dd = FusionEngineeringEngine.fusionRateAndPowerDensity(FusionReaction.DD_NEUTRON, 20.0, n, n, suppliedSigmaVM3PerS = sv).getOrThrow()
    assertEquals(0.5 * n * n * sv, dd.reactionRatePerM3S, 1e-6)
    // Distinct reactant D-He3 has no 1/2 factor
    val dhe3 = FusionEngineeringEngine.fusionRateAndPowerDensity(FusionReaction.D_HE3, 20.0, n, n, suppliedSigmaVM3PerS = sv).getOrThrow()
    assertEquals(n * n * sv, dhe3.reactionRatePerM3S, 1e-6)
  }

  @Test
  fun powerBalanceLawsonTripleProductAndQConventions() {
    // Sub-ignition high-Q 0D point: n_e = 1e20 m⁻³, T = 15 keV, τ_E = 1.5 s, V = 840 m³ (nTτ = 2.25e21 < ~3e21 ignition)
    val highQ = FusionEngineeringEngine.zeroDPowerBalance(
      electronDensityM3 = 1.0e20,
      temperatureKeV = 15.0,
      energyConfinementTimeS = 1.5,
      plasmaVolumeM3 = 840.0,
      thermalConversionEfficiency = 0.4,
    ).getOrThrow()
    assertEquals(1.5e20, highQ.lawsonNTauM3S, 1e14)
    assertEquals(2.25e21, highQ.tripleProductNTauTKeV, 1e15)
    assertTrue("Expected fusion power hundreds of MW, got ${highQ.fusionPowerW}", highQ.fusionPowerW in 1.5e8..2.0e9)
    assertEquals(highQ.fusionPowerW, highQ.alphaHeatingPowerW + highQ.neutronPowerW, 1e-3 * highQ.fusionPowerW)
    assertFalse(highQ.isIgnited)
    assertTrue(highQ.isScientificBreakeven)
    assertNotNull(highQ.plasmaGainQ)
    assertTrue(highQ.plasmaGainQ!! > 1.0)

    // Ignition point: very long confinement time → P_α >= P_loss → isIgnited = true, Q = null (∞)
    val ign = FusionEngineeringEngine.zeroDPowerBalance(
      electronDensityM3 = 2.0e20,
      temperatureKeV = 15.0,
      energyConfinementTimeS = 50.0,
      plasmaVolumeM3 = 800.0,
    ).getOrThrow()
    assertTrue(ign.isIgnited)
    assertEquals(0.0, ign.requiredAuxHeatingW, 0.0)
    assertNull(ign.plasmaGainQ)
  }

  @Test
  fun magneticConfinementBetaAndTokamakStellaratorComparison() {
    // Circular-section tokamak: n=1e20, T=15 keV, B=5.3 T, a=2 m, R=6.2 m, I_p=7.5 MA → q_a ≈ 2.28 >= 2
    val tok = FusionEngineeringEngine.magneticConfinementDiagnostics(
      concept = ConfinementConcept.TOKAMAK,
      electronDensityM3 = 1.0e20,
      temperatureKeV = 15.0,
      toroidalFieldT = 5.3,
      minorRadiusM = 2.0,
      majorRadiusM = 6.2,
      plasmaCurrentA = 7.5e6,
    ).getOrThrow()
    // Magnetic pressure B²/(2 μ0) ≈ 11.18 MPa, beta ≈ 4-5%
    assertEquals(1.118e7, tok.mhdDiagnostics.magneticPressurePa, 0.02e7)
    assertTrue("Expected beta ~0.04, got ${tok.mhdDiagnostics.plasmaBeta}", tok.mhdDiagnostics.plasmaBeta in 0.03..0.06)
    assertNotNull(tok.cylindricalSafetyFactorQa)
    assertEquals(2.28, tok.cylindricalSafetyFactorQa!!, 0.05)
    assertFalse("Circular q_a should be >= 2, got ${tok.cylindricalSafetyFactorQa}", tok.kinkStabilityWarning)
    assertNotNull(tok.greenwaldDensityLimitM3)
    assertTrue(tok.greenwaldFraction!! > 1.0) // 1e20 > n_G ≈ 0.6e20 for circular I_p=7.5 MA

    // Low B / excessive current triggers kink stability warning (q_a < 2)
    val unstable = FusionEngineeringEngine.magneticConfinementDiagnostics(
      concept = ConfinementConcept.TOKAMAK,
      electronDensityM3 = 1.0e20,
      temperatureKeV = 10.0,
      toroidalFieldT = 2.0,
      minorRadiusM = 2.0,
      majorRadiusM = 6.2,
      plasmaCurrentA = 20.0e6,
    ).getOrThrow()
    assertTrue(unstable.kinkStabilityWarning)

    // Stellarator omits plasma current safety factor
    val stel = FusionEngineeringEngine.magneticConfinementDiagnostics(
      concept = ConfinementConcept.STELLARATOR,
      electronDensityM3 = 1.0e20,
      temperatureKeV = 10.0,
      toroidalFieldT = 2.5,
      minorRadiusM = 0.53,
      majorRadiusM = 5.5,
    ).getOrThrow()
    assertNull(stel.cylindricalSafetyFactorQa)
    assertTrue(abs(stel.mhdDiagnostics.magneticPressurePa) > 0.0)
    assertTrue(stel.configurationTradeoffNote.contains("coil", ignoreCase = true))
  }

  @Test
  fun invalidFusionInputsRejectedCleanly() {
    assertTrue(FusionEngineeringEngine.fusionRateAndPowerDensity(FusionReaction.DD_NEUTRON, 15.0, 1e20, 1e20) is FusionResult.Err)
    assertTrue(FusionEngineeringEngine.fusionRateAndPowerDensity(FusionReaction.DT, -1.0, 1e20, 1e20) is FusionResult.Err)
    assertTrue(FusionEngineeringEngine.zeroDPowerBalance(-1.0, 15.0, 3.0, 100.0) is FusionResult.Err)
    assertTrue(FusionEngineeringEngine.zeroDPowerBalance(1e20, 15.0, 0.0, 100.0) is FusionResult.Err)
    assertTrue(FusionEngineeringEngine.zeroDPowerBalance(1e20, 15.0, 3.0, 100.0, zEffective = 0.5) is FusionResult.Err)
    assertTrue(FusionEngineeringEngine.magneticConfinementDiagnostics(ConfinementConcept.TOKAMAK, 1e20, 10.0, 5.0, 3.0, 2.0) is FusionResult.Err)
  }
}
