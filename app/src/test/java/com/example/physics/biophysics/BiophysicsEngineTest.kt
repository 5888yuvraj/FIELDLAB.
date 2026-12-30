package com.example.physics.biophysics

import com.example.physics.fluids.FluidMechanicsEngine
import com.example.physics.fluids.FluidResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow

class BiophysicsEngineTest {

  @Test
  fun nernstPotentialAndGoldmanLimitingCases() {
    // Classic mammalian K+ at 37 °C: [K+]_in = 140 mM, [K+]_out = 4 mM → E_K ≈ -95.0 mV
    val eK = BiophysicsEngine.nernstPotentialV(140.0, 4.0, +1, 310.15).getOrThrow()
    assertEquals(-0.0950, eK, 0.002)

    // Classic Na+: [Na+]_in = 12 mM, [Na+]_out = 145 mM → E_Na ≈ +66.6 mV
    val eNa = BiophysicsEngine.nernstPotentialV(12.0, 145.0, +1, 310.15).getOrThrow()
    assertEquals(+0.0666, eNa, 0.002)

    // Classic Cl- (z = -1): [Cl-]_in = 4 mM, [Cl-]_out = 110 mM → E_Cl ≈ -88.5 mV
    val eCl = BiophysicsEngine.nernstPotentialV(4.0, 110.0, -1, 310.15).getOrThrow()
    assertEquals(-0.0885, eCl, 0.002)

    // Equal concentrations yield exactly 0 V
    assertEquals(0.0, BiophysicsEngine.nernstPotentialV(10.0, 10.0, +2).getOrThrow(), 1e-12)

    // GHK limits: when only one ion is permeable, GHK reduces identically to its Nernst potential
    val ghkKOnly = BiophysicsEngine.goldmanHodgkinKatzVoltageV(
      pK = 1.0, kIn = 140.0, kOut = 4.0,
      pNa = 0.0, naIn = 12.0, naOut = 145.0,
      pCl = 0.0, clIn = 4.0, clOut = 110.0,
      temperatureK = 310.15,
    ).getOrThrow()
    assertEquals(eK, ghkKOnly, 1e-12)

    val ghkClOnly = BiophysicsEngine.goldmanHodgkinKatzVoltageV(
      pK = 0.0, kIn = 140.0, kOut = 4.0,
      pNa = 0.0, naIn = 12.0, naOut = 145.0,
      pCl = 1.0, clIn = 4.0, clOut = 110.0,
      temperatureK = 310.15,
    ).getOrThrow()
    assertEquals(eCl, ghkClOnly, 1e-12)

    // Resting mammalian ratios (P_K:P_Na:P_Cl = 1:0.04:0.45) → resting V_m ≈ -85 mV
    val vRest = BiophysicsEngine.goldmanHodgkinKatzVoltageV(
      pK = 1.0, kIn = 140.0, kOut = 4.0,
      pNa = 0.04, naIn = 12.0, naOut = 145.0,
      pCl = 0.45, clIn = 4.0, clOut = 110.0,
      temperatureK = 310.15,
    ).getOrThrow()
    assertTrue("Resting GHK voltage should be ~ -85 mV, got $vRest", vRest in -0.095..-0.070)
  }

  @Test
  fun membraneCurrentsZeroCurrentConsistencyAndTimeConstant() {
    val channels = listOf(
      IonChannelSpec("K+", +1, 140.0, 4.0, 10.0),
      IonChannelSpec("Na+", +1, 12.0, 145.0, 0.5),
    )
    val summary = BiophysicsEngine.membraneCurrents(-0.070, channels, 310.15).getOrThrow()
    val atZero = BiophysicsEngine.membraneCurrents(summary.zeroCurrentPotentialV, channels, 310.15).getOrThrow()
    assertEquals(0.0, atZero.totalCurrentDensityAPerM2, 1e-12)
    assertEquals(summary.components.sumOf { it.currentDensityAPerM2 }, summary.totalCurrentDensityAPerM2, 1e-12)

    // Typical lipid bilayer C_m ≈ 0.01 F/m², R_m ≈ 0.1 Ω·m² → τ = 1 ms
    assertEquals(1e-3, BiophysicsEngine.membraneTimeConstantS(0.1, 0.01).getOrThrow(), 1e-15)
  }

  @Test
  fun hodgkinHuxleyRestingAndActionPotentialTrajectory() {
    val (mInf, hInf, nInf) = BiophysicsEngine.hodgkinHuxleySteadyStateGates(-65.0).getOrThrow()
    assertTrue(mInf in 0.0..1.0 && hInf in 0.0..1.0 && nInf in 0.0..1.0)
    assertTrue("At rest m_inf should be small, got $mInf", mInf < 0.1)
    assertTrue("At rest h_inf should be open (~0.6), got $hInf", hInf in 0.5..0.75)

    // Zero stimulus remains near resting potential (~ -65 mV) without firing
    val restTraj = BiophysicsEngine.simulateHodgkinHuxley(
      params = HodgkinHuxleyParams(stimulusCurrentUaPerCm2 = 0.0),
      durationMs = 20.0,
    ).getOrThrow()
    assertEquals(0, restTraj.spikeCount)
    assertTrue(abs(restTraj.copyVoltageMv().last() - (-65.0)) < 1.0)

    // Suprathreshold stimulus (10 μA/cm²) evokes at least one bounded action potential (> +20 mV peak)
    val spikeTraj = BiophysicsEngine.simulateHodgkinHuxley(
      params = HodgkinHuxleyParams(stimulusCurrentUaPerCm2 = 10.0, stimulusStartMs = 5.0, stimulusEndMs = 30.0),
      durationMs = 35.0,
    ).getOrThrow()
    assertTrue("Expected action potential spike, peak=${spikeTraj.peakVoltageMv}", spikeTraj.spikeCount >= 1)
    assertTrue("Peak should overshoot 0 mV, got ${spikeTraj.peakVoltageMv}", spikeTraj.peakVoltageMv in 20.0..50.0)
    assertTrue("Hyperpolarization stays above E_K (-77 mV), got ${spikeTraj.minVoltageMv}", spikeTraj.minVoltageMv > -80.0)
    assertTrue(spikeTraj.copyM().all { it in -1e-4..1.0001 })
    assertTrue(spikeTraj.copyH().all { it in -1e-4..1.0001 })
    assertTrue(spikeTraj.copyN().all { it in -1e-4..1.0001 })
  }

  @Test
  fun hemodynamicsPoiseuilleResistancePwvAndTwoStateEquilibrium() {
    val r1 = 2.0e-3
    val r2 = 1.0e-3
    val len = 0.1
    val dP = 200.0
    val h1 = BiophysicsEngine.analyzeVascularSegment(
      vesselRadiusM = r1, vesselLengthM = len, pressureDropPa = dP,
      wallYoungsModulusPa = 4.0e5, wallThicknessM = 5.0e-4, arterialComplianceM3PerPa = 1.5e-8,
    ).getOrThrow()
    val h2 = BiophysicsEngine.analyzeVascularSegment(vesselRadiusM = r2, vesselLengthM = len, pressureDropPa = dP).getOrThrow()

    // Exact delegation matches EF-10 FluidMechanicsEngine
    val qRef = (FluidMechanicsEngine.hagenPoiseuilleFlowRate(r1, len, dP, BiophysicsConstants.BLOOD_VISCOSITY_PA_S) as FluidResult.Ok).value
    assertEquals(qRef, h1.flowRateM3PerS, 0.0)
    // Resistance R ∝ r^(-4): halving radius increases resistance by 16x
    assertEquals(16.0, h2.hydraulicResistancePaSPerM3 / h1.hydraulicResistancePaSPerM3, 1e-10)
    assertEquals(dP, h1.flowRateM3PerS * h1.hydraulicResistancePaSPerM3, 1e-10)
    assertTrue("PWV should be ~6-8 m/s, got ${h1.pulseWaveVelocityMps}", h1.pulseWaveVelocityMps!! in 5.0..10.0)
    assertTrue(h1.windkesselTimeConstantS!! > 0.0)

    // Two-state folding equilibrium: at ΔG = 0 with equal degeneracy, folded = unfolded = 0.5
    val eq0 = BiophysicsEngine.twoStateBiomolecularEquilibrium(0.0, 310.15, 1.0).getOrThrow()
    assertEquals(0.5, eq0.foldedFraction, 1e-12)
    assertEquals(1.0, eq0.equilibriumConstantK, 1e-12)
    // Positive ΔG stabilizes folded state
    val eqPos = BiophysicsEngine.twoStateBiomolecularEquilibrium(10_000.0, 310.15, 1.0).getOrThrow()
    assertTrue(eqPos.foldedFraction > 0.95)
    assertEquals(1.0, eqPos.foldedFraction + eqPos.unfoldedFraction, 1e-12)
  }

  @Test
  fun invalidBiophysicsParametersRejectedCleanly() {
    assertTrue(BiophysicsEngine.nernstPotentialV(0.0, 10.0, +1) is BiophysicsResult.Err)
    assertTrue(BiophysicsEngine.nernstPotentialV(10.0, 10.0, 0) is BiophysicsResult.Err)
    assertTrue(BiophysicsEngine.goldmanHodgkinKatzVoltageV(0.0, 1.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0, 1.0) is BiophysicsResult.Err)
    assertTrue(BiophysicsEngine.goldmanHodgkinKatzVoltageV(1.0, -1.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0, 1.0) is BiophysicsResult.Err)
    assertTrue(BiophysicsEngine.membraneCurrents(-0.07, emptyList()) is BiophysicsResult.Err)
    assertTrue(BiophysicsEngine.membraneTimeConstantS(-1.0, 0.01) is BiophysicsResult.Err)
    assertTrue(BiophysicsEngine.simulateHodgkinHuxley(durationMs = -5.0) is BiophysicsResult.Err)
    assertTrue(BiophysicsEngine.analyzeVascularSegment(0.0, 0.1, 100.0) is BiophysicsResult.Err)
    assertTrue(BiophysicsEngine.twoStateBiomolecularEquilibrium(-100.0) is BiophysicsResult.Err)
  }
}
