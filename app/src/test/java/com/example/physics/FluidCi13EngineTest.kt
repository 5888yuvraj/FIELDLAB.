package com.example.physics

import com.example.physics.fluids.ChannelShapePreset
import com.example.physics.fluids.FluidCi13Facade
import com.example.physics.fluids.FluidConstants
import com.example.physics.fluids.FluidResult
import com.example.physics.fluids.InstabilityRegime
import com.example.physics.fluids.MultiphaseKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.pow
import kotlin.math.sqrt

class FluidCi13EngineTest {

  private fun <T> ok(result: FluidResult<T>): T {
    assertTrue("Expected Ok but got $result", result is FluidResult.Ok)
    return (result as FluidResult.Ok).value
  }

  @Test
  fun f69_hypersonicFlow_reusesIsentropicAndNormalShockAndComputesRecoveryAndHeatFlux() {
    val high = ok(FluidCi13Facade.evaluateHypersonicFlow(mach = 7.0, freestreamTempK = 220.0, freestreamPressurePa = 1200.0, noseRadiusM = 0.25, isTurbulentBL = false))
    assertEquals("LOW HYPERSONIC (5 ≤ M < 10)", high.regimeLabel)
    val expectedT0 = 220.0 * (1.0 + 0.5 * (FluidConstants.AIR_GAMMA - 1.0) * 49.0)
    assertEquals(expectedT0, high.stagnationTempK, 1e-2)
    assertEquals(Math.toDegrees(asin(1.0 / 7.0)), high.machAngleDeg, 1e-4)
    assertTrue(high.shockM2 < 1.0)
    assertTrue(high.shockP2OverP1 > 50.0)
    assertTrue(high.shockP02OverP01 < 0.1)
    assertTrue(high.illustrativeHeatFluxWm2 > 0.0)
    assertEquals(sqrt(0.71), high.recoveryFactor, 1e-6)
    assertEquals(25, high.curveMachToT0Ratio.size)

    val turb = ok(FluidCi13Facade.evaluateHypersonicFlow(mach = 11.0, isTurbulentBL = true))
    assertTrue(turb.regimeLabel.contains("HIGH HYPERSONIC"))
    assertEquals(0.71.pow(1.0 / 3.0), turb.recoveryFactor, 1e-6)
    assertTrue(turb.recoveryTempK > high.recoveryTempK)

    assertTrue(FluidCi13Facade.evaluateHypersonicFlow(mach = 0.5) is FluidResult.Err)
    assertTrue(FluidCi13Facade.evaluateHypersonicFlow(mach = 25.0) is FluidResult.Err)
  }

  @Test
  fun f70_cavitation_detectsInceptionWhenThroatPressureDropsBelowVaporPressure() {
    val safe = ok(FluidCi13Facade.evaluateCavitation(upstreamPressureKPa = 250.0, freestreamSpeedMPerS = 3.0, areaRatio = 0.6))
    assertFalse(safe.isCavitating)
    assertTrue(safe.localMinPressurePa > safe.vaporPressurePa)
    assertEquals((1.0 / (0.6 * 0.6)) - 1.0, safe.inceptionSigma, 1e-6)

    val cav = ok(FluidCi13Facade.evaluateCavitation(upstreamPressureKPa = 60.0, freestreamSpeedMPerS = 8.0, areaRatio = 0.35))
    assertTrue(cav.isCavitating)
    assertTrue(cav.localMinPressurePa <= cav.vaporPressurePa)
    assertEquals(33, cav.stationCurveToPressureKPa.size)

    assertTrue(FluidCi13Facade.evaluateCavitation(areaRatio = 0.1) is FluidResult.Err)
  }

  @Test
  fun f71_fluidInstabilities_distinguishesStableMarginalAndUnstableGrowth() {
    val unstable = ok(FluidCi13Facade.evaluateFluidInstability(growthRatePerS = 1.0, wavenumberPerM = 4.0, initialAmplitudeM = 0.02, evalTimeS = 1.0))
    assertEquals(InstabilityRegime.UNSTABLE, unstable.regime)
    assertEquals(2.0 * PI / 4.0, unstable.wavelengthM, 1e-6)
    assertEquals(0.02 * kotlin.math.exp(1.0), unstable.currentAmplitudeM, 1e-5)

    val stable = ok(FluidCi13Facade.evaluateFluidInstability(growthRatePerS = -1.0, evalTimeS = 1.0))
    assertEquals(InstabilityRegime.STABLE, stable.regime)
    assertTrue(stable.currentAmplitudeM < stable.initialAmplitudeM)

    val marginal = ok(FluidCi13Facade.evaluateFluidInstability(growthRatePerS = 0.0))
    assertEquals(InstabilityRegime.MARGINAL, marginal.regime)
    assertEquals(marginal.initialAmplitudeM, marginal.currentAmplitudeM, 1e-9)
  }

  @Test
  fun f72_rayleighTaylor_computesAtwoodSignAndSurfaceTensionCutoff() {
    val unstable = ok(FluidCi13Facade.evaluateRayleighTaylor(rhoUpperKgM3 = 1000.0, rhoLowerKgM3 = 600.0, wavenumberPerM = 25.0, surfaceTensionNPerM = 0.05))
    assertEquals((1000.0 - 600.0) / 1600.0, unstable.atwoodNumber, 1e-6)
    assertEquals(InstabilityRegime.UNSTABLE, unstable.regime)
    assertNotNull(unstable.criticalWavenumberPerM)
    val expectedKc = sqrt((400.0 * FluidConstants.G0) / 0.05)
    assertEquals(expectedKc, unstable.criticalWavenumberPerM!!, 1e-3)
    assertTrue(unstable.growthRatePerS > 0.0)

    val heavyBottom = ok(FluidCi13Facade.evaluateRayleighTaylor(rhoUpperKgM3 = 600.0, rhoLowerKgM3 = 1000.0, wavenumberPerM = 25.0))
    assertTrue(heavyBottom.atwoodNumber < 0.0)
    assertNull(heavyBottom.criticalWavenumberPerM)
    assertEquals(InstabilityRegime.STABLE, heavyBottom.regime)
    assertEquals(0.0, heavyBottom.growthRatePerS, 1e-9)

    val noTension = ok(FluidCi13Facade.evaluateRayleighTaylor(rhoUpperKgM3 = 1000.0, rhoLowerKgM3 = 600.0, surfaceTensionNPerM = 0.0))
    assertNull(noTension.criticalWavenumberPerM)
  }

  @Test
  fun f73_kelvinHelmholtz_separatesSubcriticalAndSupercriticalShear() {
    val sub = ok(FluidCi13Facade.evaluateKelvinHelmholtz(shearVelocityMPerS = 1.0, wavenumberPerM = 15.0))
    assertEquals(InstabilityRegime.STABLE, sub.regime)
    assertEquals(0.0, sub.growthRatePerS, 1e-9)
    assertTrue(sub.criticalShearVelocityMPerS > 1.0)

    val sup = ok(FluidCi13Facade.evaluateKelvinHelmholtz(shearVelocityMPerS = sub.criticalShearVelocityMPerS + 5.0, wavenumberPerM = 15.0))
    assertEquals(InstabilityRegime.UNSTABLE, sup.regime)
    assertTrue(sup.growthRatePerS > 0.0)
  }

  @Test
  fun f74_cfdCavity_solvesBoundedLidDrivenCavityOnSmallGrid() {
    val cfd = ok(FluidCi13Facade.evaluateCfdCavity(gridSize = 9, lidVelocityMPerS = 1.0, reynoldsTarget = 20.0, maxTimeSteps = 80))
    assertEquals(9, cfd.gridSize)
    assertEquals(81, cfd.psiGrid.size)
    assertEquals(81, cfd.speedGrid.size)
    assertEquals(81, cfd.uGrid.size)
    assertEquals(81, cfd.vGrid.size)
    assertEquals(20.0, cfd.reynoldsNumber, 1e-6)
    assertTrue(cfd.timeStepsTaken in 1..80)
    assertTrue(cfd.finalCourantNumber.isFinite())
    assertTrue(cfd.finalDiffusionNumber.isFinite())
    assertTrue(cfd.maxAbsDivergence.isFinite())
    assertTrue(cfd.minStreamFunction < 0.0)
    assertTrue(cfd.residualHistory.isNotEmpty())
  }

  @Test
  fun f75_multiphaseFlow_computesMixtureDensitySuperficialVelocityAndBondNumber() {
    val gasLiq = ok(FluidCi13Facade.evaluateMultiphaseFlow(MultiphaseKind.GAS_LIQUID, dispersedVolumeFraction = 0.2, superficialDispersedMPerS = 0.5, superficialContinuousMPerS = 1.5, particleDiameterMm = 3.0))
    val expectedRho = 0.2 * 1.2 + 0.8 * 998.2
    assertEquals(expectedRho, gasLiq.mixtureDensityKgM3, 1e-4)
    assertEquals(2.0, gasLiq.mixtureVelocityMPerS, 1e-6)
    assertEquals("BUBBLY FLOW", gasLiq.flowRegimeLabel)
    assertNotNull(gasLiq.bondNumber)
    assertTrue(gasLiq.bondNumber!! > 0.0)
    assertTrue(gasLiq.slipVelocityMPerS > 0.0)

    val solid = ok(FluidCi13Facade.evaluateMultiphaseFlow(MultiphaseKind.SOLID_FLUID, dispersedVolumeFraction = 0.3))
    assertNull(solid.bondNumber)
    assertTrue(solid.slipVelocityMPerS < 0.0)
    assertEquals("SLURRY / HETEROGENEOUS", solid.flowRegimeLabel)
  }

  @Test
  fun f76_fsi_runsBoundedRk4AndTwoWayCouplingIntroducesAerodynamicDamping() {
    val fsi = ok(FluidCi13Facade.evaluateFsi(flowSpeedMPerS = 12.0, stiffnessNPerM = 45.0, dampingNsPerM = 1.2, massKg = 2.0))
    assertTrue(fsi.isStableStep)
    assertTrue(fsi.stabilityMetric <= 0.6)
    assertTrue(fsi.oneWaySteadyDispM > 0.0)
    assertTrue(fsi.twoWayPeakDispM > 0.0)
    assertEquals(fsi.oneWayTimeToX.size, fsi.twoWayTimeToX.size)
    // Two-way relative-velocity aerodynamic damping should reduce peak compared to uncoupled gust load
    val oneWayPeak = fsi.oneWayTimeToX.maxOf { kotlin.math.abs(it.second) }
    assertTrue(fsi.twoWayPeakDispM <= oneWayPeak + 1e-4)
    assertTrue(fsi.naturalFreqHz > 0.0)
  }

  @Test
  fun f77_shallowWater_conservesMassAndMaintainsCflLimit() {
    val sw = ok(FluidCi13Facade.evaluateShallowWater(leftDepthM = 2.4, rightDepthM = 0.4, evalTimeS = 0.9))
    assertEquals(48, sw.cellCount)
    assertTrue(sw.timeStepsTaken > 0)
    assertTrue(sw.maxCourantNumber <= 0.4 + 1e-9)
    assertTrue(sw.massErrorRel < 1e-9)
    assertTrue(sw.maxFroudeNumber > 0.0)
    assertTrue(sw.profileXToDepth.all { it.second >= 0.0 })
    assertEquals(48, sw.profileXToDepth.size)
    assertEquals(48, sw.profileXToVelocity.size)
    assertEquals(48, sw.profileXToDischarge.size)

    // Dry bed downstream positivity check
    val dry = ok(FluidCi13Facade.evaluateShallowWater(leftDepthM = 1.8, rightDepthM = 0.0, evalTimeS = 0.6))
    assertTrue(dry.profileXToDepth.all { it.second >= 0.0 })
    assertTrue(dry.massErrorRel < 1e-9)
  }

  @Test
  fun f78_openChannel_solvesManningNormalDepthAndComparesShapes() {
    val rect = ok(FluidCi13Facade.evaluateOpenChannel(ChannelShapePreset.RECTANGULAR, bottomWidthM = 3.0, bedSlope = 0.002, manningN = 0.015, dischargeM3PerS = 6.0))
    val recomputedQ = (1.0 / 0.015) * rect.flowAreaM2 * rect.hydraulicRadiusM.pow(2.0 / 3.0) * sqrt(0.002)
    assertEquals(6.0, recomputedQ, 1e-3)
    assertTrue(rect.companionNormalDepthM < rect.normalDepthM) // wider trapezoidal top carries same Q shallower
    assertEquals("Trapezoidal (1:1)", rect.companionShapeLabel)
    assertEquals(24, rect.depthCurveToQ.size)

    val trap = ok(FluidCi13Facade.evaluateOpenChannel(ChannelShapePreset.TRAPEZOIDAL, bottomWidthM = 3.0, bedSlope = 0.002, manningN = 0.015, dischargeM3PerS = 6.0))
    assertEquals(rect.companionNormalDepthM, trap.normalDepthM, 1e-4)
  }

  @Test
  fun f79_hydraulicJump_satisfiesBelangerEquationAndRejectsSubcriticalUpstream() {
    val jump = ok(FluidCi13Facade.evaluateHydraulicJump(depth1M = 0.4, velocity1MPerS = 5.5))
    val expectedFr1 = 5.5 / sqrt(FluidConstants.G0 * 0.4)
    val expectedY2 = 0.5 * 0.4 * (sqrt(1.0 + 8.0 * expectedFr1 * expectedFr1) - 1.0)
    assertEquals(expectedFr1, jump.fr1, 1e-5)
    assertEquals(expectedY2, jump.depth2M, 1e-4)
    assertTrue(jump.fr1 > 1.0)
    assertTrue(jump.fr2 < 1.0)
    assertTrue(jump.depth2M > jump.depth1M)
    assertTrue(jump.headLossM > 0.0)
    assertEquals(jump.specificEnergy1M - jump.specificEnergy2M, jump.headLossM, 1e-4)
    assertTrue(jump.powerDissipatedWPerM > 0.0)
    assertEquals(41, jump.profileXToDepth.size)

    // Subcritical upstream (Fr1 <= 1) must be rejected by EF-8 guard
    val subcritical = FluidCi13Facade.evaluateHydraulicJump(depth1M = 1.5, velocity1MPerS = 1.0)
    assertTrue("Expected Err for subcritical upstream", subcritical is FluidResult.Err)
  }
}
