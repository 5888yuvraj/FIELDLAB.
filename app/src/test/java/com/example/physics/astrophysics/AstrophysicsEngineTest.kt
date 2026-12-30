package com.example.physics.astrophysics

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.statmech.StatisticalMechanicsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

class AstrophysicsEngineTest {

  @Test
  fun solarHydrostaticRadiativeAndNuclearScalingBenchmarks() {
    val sun = AstrophysicsEngine.stellarStructureEstimates(
      massKg = AstroConstants.SOLAR_MASS_KG,
      radiusM = AstroConstants.SOLAR_RADIUS_M,
      luminosityW = AstroConstants.SOLAR_LUMINOSITY_W,
      meanMolecularWeightMu = 0.61,
    ).getOrThrow()
    // Solar mean density ≈ 1408 kg/m³, surface gravity ≈ 274 m/s², KH time ≈ 31 Myr (0.031 Gyr)
    assertEquals(1408.0, sun.meanDensityKgM3, 15.0)
    assertEquals(274.0, sun.surfaceGravityMps2, 2.0)
    // Exact uniform-sphere Kelvin–Helmholtz time: t_KH = (3 G M²) / (5 R L) ≈ 0.01884 Gyr
    assertEquals(0.01884, sun.kelvinHelmholtzTimeGyr, 0.0005)
    assertTrue("Virial temperature should be a few MK", sun.virialMeanTemperatureK in 2e6..5e6)
    assertTrue("Free-fall time should be ~1700 s", sun.freeFallTimeS in 1500.0..2000.0)

    val tEff = AstrophysicsEngine.effectiveTemperatureK(
      AstroConstants.SOLAR_LUMINOSITY_W,
      AstroConstants.SOLAR_RADIUS_M,
    ).getOrThrow()
    assertEquals(5772.0, tEff, 5.0)

    val dTdr = AstrophysicsEngine.radiativeTemperatureGradient(
      opacityM2PerKg = 0.1,
      densityKgM3 = 1000.0,
      luminosityW = AstroConstants.SOLAR_LUMINOSITY_W,
      temperatureK = 1e6,
      radiusM = 0.5 * AstroConstants.SOLAR_RADIUS_M,
    ).getOrThrow()
    assertTrue("Radiative temperature gradient must be negative, got $dTdr", dTdr < 0.0)

    val (pp, cno) = AstrophysicsEngine.relativeNuclearGenerationRate(1.57e7, 1.57e7).getOrThrow()
    assertEquals(1.0, pp, 1e-12)
    assertEquals(1.0, cno, 1e-12)
    val (ppHot, cnoHot) = AstrophysicsEngine.relativeNuclearGenerationRate(2.0 * 1.57e7, 1.57e7).getOrThrow()
    assertEquals(16.0, ppHot, 1e-10)
    assertEquals(2.0.pow(17.0), cnoHot, 1e-6)
  }

  @Test
  fun eddingtonLuminositySolarValueAndLinearMassScaling() {
    val l1 = AstrophysicsEngine.eddingtonLuminosity(AstroConstants.SOLAR_MASS_KG).getOrThrow()
    val l10 = AstrophysicsEngine.eddingtonLuminosity(10.0 * AstroConstants.SOLAR_MASS_KG).getOrThrow()
    // Pure-H Thomson L_Edd(1 M_sun) ≈ 1.26e31 W ≈ 3.29e4 L_sun
    assertEquals(1.26e31, l1.eddingtonLuminosityW, 0.03e31)
    assertEquals(10.0, l10.eddingtonLuminosityW / l1.eddingtonLuminosityW, 1e-12)
  }

  @Test
  fun laneEmdenAnalyticalBenchmarksAndResidualVerification() {
    // n = 0 exact: θ(ξ) = 1 - ξ²/6, ξ₁ = √6, ρ_c/⟨ρ⟩ = 1
    val n0 = AstrophysicsEngine.solveLaneEmden(0.0, xiMax = 5.0).getOrThrow()
    assertNotNull(n0.firstZeroXi1)
    assertEquals(sqrt(6.0), n0.firstZeroXi1!!, 1e-5)
    assertEquals(1.0, n0.centralToMeanDensityRatio!!, 1e-4)
    assertTrue("n=0 residual too large: ${n0.maxOdeResidual}", n0.maxOdeResidual < 1e-2)

    // n = 1 exact: θ(ξ) = sin(ξ)/ξ, ξ₁ = π, ρ_c/⟨ρ⟩ = π²/3
    val n1 = AstrophysicsEngine.solveLaneEmden(1.0, xiMax = 5.0).getOrThrow()
    assertNotNull(n1.firstZeroXi1)
    assertEquals(PI, n1.firstZeroXi1!!, 1e-5)
    assertEquals((PI * PI) / 3.0, n1.centralToMeanDensityRatio!!, 1e-3)
    assertTrue("n=1 residual too large: ${n1.maxOdeResidual}", n1.maxOdeResidual < 1e-2)

    // n = 3 benchmark (Chandrasekhar): ξ₁ ≈ 6.89685, ω_3 ≈ 2.01824, ρ_c/⟨ρ⟩ ≈ 54.1825
    val n3 = AstrophysicsEngine.solveLaneEmden(3.0, xiMax = 10.0).getOrThrow()
    assertNotNull(n3.firstZeroXi1)
    assertEquals(6.89685, n3.firstZeroXi1!!, 2e-3)
    assertEquals(2.01824, n3.dimensionlessMassOmegaN!!, 2e-3)
    assertEquals(54.1825, n3.centralToMeanDensityRatio!!, 0.2)
    assertTrue("n=3 residual too large: ${n3.maxOdeResidual}", n3.maxOdeResidual < 1e-2)

    // n = 5 exact infinite-radius polytrope: θ(ξ) = (1 + ξ²/3)^{-1/2}, no finite zero
    val n5 = AstrophysicsEngine.solveLaneEmden(5.0, xiMax = 20.0).getOrThrow()
    assertNull(n5.firstZeroXi1)
    val xiEnd = n5.copyXi().last()
    val thEnd = n5.copyTheta().last()
    val thExact = 1.0 / sqrt(1.0 + xiEnd * xiEnd / 3.0)
    assertEquals(thExact, thEnd, 1e-4)
  }

  @Test
  fun whiteDwarfChandrasekharAndDegeneracyPressureDelegation() {
    val mCh = AstrophysicsEngine.chandrasekharLimitKg(2.0).getOrThrow()
    val mChSolar = mCh / AstroConstants.SOLAR_MASS_KG
    // Standard ideal ultra-relativistic limit: ≈ 1.456 M_sun for μ_e = 2
    assertEquals(1.456, mChSolar, 0.02)

    val wdLow = AstrophysicsEngine.whiteDwarfMassRadius(0.5 * AstroConstants.SOLAR_MASS_KG, 2.0).getOrThrow()
    val wdHigh = AstrophysicsEngine.whiteDwarfMassRadius(1.0 * AstroConstants.SOLAR_MASS_KG, 2.0).getOrThrow()
    assertFalse(wdLow.relativisticWarning)
    assertTrue(wdHigh.relativisticWarning)
    // Non-relativistic polytropic scaling: R ∝ M^{-1/3}
    val ratio = wdHigh.nonRelativisticRadiusM / wdLow.nonRelativisticRadiusM
    assertEquals(2.0.pow(-1.0 / 3.0), ratio, 1e-10)
    assertTrue("0.5 M_sun WD radius should be ~9000-11000 km", wdLow.nonRelativisticRadiusM in 8e6..1.2e7)

    // Delegation matches EF-9 StatisticalMechanicsEngine directly
    val nE = 1.0e36
    val pAstro = AstrophysicsEngine.electronDegeneracyPressurePa(nE).getOrThrow()
    val pStat = StatisticalMechanicsEngine.degenerateFermiGas3D(
      numberDensityM3 = nE,
      particleMassKg = PhysicalConstants.ELECTRON_MASS_KG,
      spinDegeneracyG = 2.0,
    ).let { (it as com.example.physics.statmech.StatMechResult.Ok).value.degeneracyPressurePa }
    assertEquals(pStat, pAstro, 0.0)
  }

  @Test
  fun neutronStarEstimateAndBlackHoleDomainRejection() {
    val ns = AstrophysicsEngine.neutronStarEstimate(
      massKg = 1.4 * AstroConstants.SOLAR_MASS_KG,
      radiusM = 12_000.0,
    ).getOrThrow()
    // R_s(1.4 M_sun) ≈ 4.13 km, compactness GM/(Rc²) ≈ 0.172 < 4/9 (Buchdahl)
    assertEquals(4134.0, ns.schwarzschild.schwarzschildRadiusM, 20.0)
    assertTrue(ns.satisfiesBuchdahlBound)
    assertTrue(ns.ratioToNuclearSaturation in 1.0..3.0)
    assertTrue(ns.newtonianEscapeSpeedFractionC in 0.5..0.7)

    // Radius <= Schwarzschild radius must be rejected with OutOfValidityDomain
    val bh = AstrophysicsEngine.neutronStarEstimate(
      massKg = 1.4 * AstroConstants.SOLAR_MASS_KG,
      radiusM = 4_000.0,
    )
    assertTrue(bh is AstroResult.Err && bh.failure is AstroFailure.OutOfValidityDomain)
  }

  @Test
  fun galacticRotationCurvesKeplerianPseudoIsothermalAndNfw() {
    val r1 = 10.0 * AstroConstants.KILOPARSEC_M
    val r2 = 40.0 * AstroConstants.KILOPARSEC_M
    val mDisk = 1.0e11 * AstroConstants.SOLAR_MASS_KG
    val v1 = AstrophysicsEngine.keplerianRotationVelocity(r1, mDisk).getOrThrow()
    val v2 = AstrophysicsEngine.keplerianRotationVelocity(r2, mDisk).getOrThrow()
    assertEquals(0.5, v2 / v1, 1e-12) // v ∝ r^{-1/2}

    val vInf = 220_000.0
    val rCore = 3.0 * AstroConstants.KILOPARSEC_M
    val isoFar = AstrophysicsEngine.pseudoIsothermalHalo(500.0 * rCore, vInf, rCore).getOrThrow()
    assertEquals(vInf, isoFar.circularVelocityMps, 0.01 * vInf)

    val rhoS = 1.0e-21
    val rS = 20.0 * AstroConstants.KILOPARSEC_M
    val nfwInner = AstrophysicsEngine.nfwHalo(0.1 * rS, rhoS, rS).getOrThrow()
    val nfwPeak = AstrophysicsEngine.nfwHalo(2.163 * rS, rhoS, rS).getOrThrow()
    val nfwOuter = AstrophysicsEngine.nfwHalo(50.0 * rS, rhoS, rS).getOrThrow()
    assertTrue("NFW rotation curve peaks near 2.163 r_s", nfwPeak.circularVelocityMps > nfwInner.circularVelocityMps)
    assertTrue("NFW rotation curve declines at large r", nfwPeak.circularVelocityMps > nfwOuter.circularVelocityMps)
    assertTrue("NFW density decreases monotonically", nfwInner.densityKgM3 > nfwPeak.densityKgM3 && nfwPeak.densityKgM3 > nfwOuter.densityKgM3)
  }

  @Test
  fun invalidInputsRejectedCleanly() {
    assertTrue(AstrophysicsEngine.stellarStructureEstimates(-1.0, 1e9, 1e26) is AstroResult.Err)
    assertTrue(AstrophysicsEngine.effectiveTemperatureK(0.0, 1e9) is AstroResult.Err)
    assertTrue(AstrophysicsEngine.eddingtonLuminosity(Double.NaN) is AstroResult.Err)
    assertTrue(AstrophysicsEngine.solveLaneEmden(6.0) is AstroResult.Err)
    assertTrue(AstrophysicsEngine.solveLaneEmden(-0.5) is AstroResult.Err)
    assertTrue(AstrophysicsEngine.chandrasekharLimitKg(0.0) is AstroResult.Err)
    assertTrue(AstrophysicsEngine.whiteDwarfMassRadius(-1.0) is AstroResult.Err)
    assertTrue(AstrophysicsEngine.keplerianRotationVelocity(0.0, 1e30) is AstroResult.Err)
    assertTrue(AstrophysicsEngine.pseudoIsothermalHalo(1e20, -10.0, 1e19) is AstroResult.Err)
    assertTrue(AstrophysicsEngine.nfwHalo(1e20, 0.0, 1e19) is AstroResult.Err)
    assertTrue(abs(AstrophysicsEngine.radiativeTemperatureGradient(0.1, 1.0, 0.0, 1e4, 1e8).getOrThrow()) == 0.0)
  }
}
