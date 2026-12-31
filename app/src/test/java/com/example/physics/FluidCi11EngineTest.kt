package com.example.physics

import com.example.physics.fluids.DragBodyPreset
import com.example.physics.fluids.EulerCasePreset
import com.example.physics.fluids.FluidFlowEquationsFacade
import com.example.physics.fluids.FluidResult
import com.example.physics.fluids.FluidSubstancePreset
import com.example.physics.fluids.FluidViscosityResistanceFacade
import com.example.physics.fluids.FlowRegime
import com.example.physics.fluids.NavierStokesCasePreset
import com.example.physics.fluids.NonNewtonianPreset
import com.example.physics.fluids.ReynoldsGeometryPreset
import com.example.physics.fluids.SphereMaterialPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

class FluidCi11EngineTest {

  private fun <T> ok(r: FluidResult<T>): T {
    assertTrue("Expected Ok but got $r", r is FluidResult.Ok)
    return (r as FluidResult.Ok).value
  }

  // ---- F29: Venturi effect ----
  @Test
  fun f29_venturiContinuityRecoveryCavitationAndValidation() {
    val res = ok(
      FluidFlowEquationsFacade.evaluateVenturi(
        fluid = FluidSubstancePreset.FRESH_WATER,
        inletDiameterM = 0.16,
        throatDiameterM = 0.08,
        inletPressureKPa = 180.0,
        deltaP12KPa = 45.0,
        dischargeCoeff = 0.98,
        pressureRecoveryFactor = 0.88,
      ),
    )
    assertTrue(res.v2MPerS > res.v1MPerS)
    assertEquals(res.area1M2 * res.v1MPerS, res.area2M2 * res.v2MPerS, 1e-6)
    assertEquals(0.98 * res.idealFlowRateM3PerS, res.actualFlowRateM3PerS, 1e-6)
    assertEquals(135.0, res.p2KPa, 1e-6)
    assertTrue(res.p3RecoveredKPa > res.p2KPa && res.p3RecoveredKPa < res.p1KPa)
    assertEquals(res.p1KPa - res.p3RecoveredKPa, res.permanentLossKPa, 1e-6)
    assertFalse(res.cavitationRisk)

    // Cavitation risk when P2 falls below vapor pressure
    val cav = ok(
      FluidFlowEquationsFacade.evaluateVenturi(
        fluid = FluidSubstancePreset.FRESH_WATER,
        inletPressureKPa = 100.0,
        deltaP12KPa = 99.0,
      ),
    )
    assertTrue(cav.cavitationRisk)
    assertNotNull(cav.warningNote)

    // Invalid throat diameter >= 0.95 * inlet
    val bad = FluidFlowEquationsFacade.evaluateVenturi(inletDiameterM = 0.10, throatDiameterM = 0.10)
    assertTrue(bad is FluidResult.Err)
  }

  // ---- F30: Torricelli's theorem ----
  @Test
  fun f30_torricelliIdealVsRealCoefficientsZeroHeadAndRange() {
    val res = ok(
      FluidFlowEquationsFacade.evaluateTorricelli(
        headM = 3.2,
        orificeDiameterM = 0.04,
        nozzleDropM = 1.5,
        velocityCoeffCv = 0.97,
        contractionCoeffCc = 0.64,
      ),
    )
    val expectedIdeal = sqrt(2.0 * 9.80665 * 3.2)
    assertEquals(expectedIdeal, res.idealSpeedMPerS, 1e-4)
    assertEquals(0.97 * res.idealSpeedMPerS, res.actualSpeedMPerS, 1e-4)
    assertEquals(0.97 * 0.64, res.cd, 1e-6)
    assertEquals(res.cd * res.idealDischargeM3PerS, res.actualDischargeM3PerS, 1e-7)
    val expectedRange = res.actualSpeedMPerS * sqrt(2.0 * 1.5 / 9.80665)
    assertEquals(expectedRange, res.jetHorizontalRangeM, 1e-4)
    assertTrue(res.drainHalfTimeS > 0.0)

    val zero = ok(FluidFlowEquationsFacade.evaluateTorricelli(headM = 0.0))
    assertEquals(0.0, zero.idealSpeedMPerS, 1e-9)
    assertEquals(0.0, zero.actualSpeedMPerS, 1e-9)
    assertNotNull(zero.warningNote)
  }

  // ---- F31: Dynamic pressure ----
  @Test
  fun f31_dynamicPressureDecompositionAndHighMachWarning() {
    val low = ok(
      FluidFlowEquationsFacade.evaluateDynamicPressure(
        fluid = FluidSubstancePreset.AIR,
        staticPressureKPa = 101.325,
        speedMPerS = 40.0,
      ),
    )
    val expectedQ = 0.5 * FluidSubstancePreset.AIR.properties.densityKgM3 * 1600.0
    assertEquals(expectedQ, low.dynamicPressurePa, 1e-4)
    assertEquals(101.325 + expectedQ / 1000.0, low.stagnationPressureKPa, 1e-5)
    assertTrue(low.machNumber < 0.3)
    assertNull(low.warningNote)

    val high = ok(
      FluidFlowEquationsFacade.evaluateDynamicPressure(
        fluid = FluidSubstancePreset.AIR,
        staticPressureKPa = 101.325,
        speedMPerS = 140.0,
      ),
    )
    assertTrue(high.machNumber > 0.3)
    assertNotNull(high.warningNote)
  }

  // ---- F32: Pitot tube ----
  @Test
  fun f32_pitotTubeSpeedInferenceZeroDeltaPAndHighMach() {
    val rhoAir = FluidSubstancePreset.AIR.properties.densityKgM3
    val res = ok(FluidFlowEquationsFacade.evaluatePitotTube(FluidSubstancePreset.AIR, deltaPPa = 1500.0))
    assertEquals(sqrt(2.0 * 1500.0 / rhoAir), res.inferredSpeedMPerS, 1e-4)
    assertTrue(res.waterColumnHeadMm > 100.0)
    assertTrue(res.isLowMachValid)

    val zero = ok(FluidFlowEquationsFacade.evaluatePitotTube(FluidSubstancePreset.AIR, deltaPPa = 0.0))
    assertEquals(0.0, zero.inferredSpeedMPerS, 1e-9)
    assertNotNull(zero.warningNote)

    val fast = ok(FluidFlowEquationsFacade.evaluatePitotTube(FluidSubstancePreset.AIR, deltaPPa = 15_000.0))
    assertFalse(fast.isLowMachValid)
    assertNotNull(fast.warningNote)
  }

  // ---- F33: Euler's equation ----
  @Test
  fun f33_eulerEquationNozzleAndVerticalJetZeroResidual() {
    val nozzle = ok(FluidFlowEquationsFacade.evaluateEulerEquation(EulerCasePreset.HORIZONTAL_NOZZLE))
    assertEquals(0.0, nozzle.bodyForceNPerM3, 1e-9)
    assertEquals(0.0, nozzle.momentumResidualNPerM3, 1e-6)
    assertTrue(nozzle.pressureGradForceNPerM3 > 0.0) // favorable pressure drop accelerates flow
    assertTrue(nozzle.pressureProfileSToKPa.last().second < nozzle.pressureProfileSToKPa.first().second)

    val jet = ok(
      FluidFlowEquationsFacade.evaluateEulerEquation(
        preset = EulerCasePreset.VERTICAL_JET,
        inletSpeedMPerS = 8.0,
        ductLengthM = 1.5,
      ),
    )
    assertTrue(jet.bodyForceNPerM3 < 0.0)
    assertEquals(0.0, jet.momentumResidualNPerM3, 1e-6)
    assertTrue(jet.speedProfileSToMps.last().second < jet.speedProfileSToMps.first().second)
  }

  // ---- F34: Navier–Stokes equations ----
  @Test
  fun f34_navierStokes1DExactAndBounded2DCavity() {
    val exact = ok(
      FluidFlowEquationsFacade.evaluateNavierStokes(
        preset = NavierStokesCasePreset.COUETTE_POISEUILLE_1D,
        pressureGradPaPerM = -80.0,
        topWallSpeedMPerS = 0.5,
        gapHeightM = 0.02,
        gravityTiltDeg = 5.0,
      ),
    )
    assertEquals(0.0, exact.inertialTermNPerM3, 1e-9)
    assertEquals(0.0, exact.residualNPerM3, 1e-6)
    assertEquals(21, exact.channelProfileYToU.size)
    assertNull(exact.cavityGridN)

    val cavity = ok(
      FluidFlowEquationsFacade.evaluateNavierStokes(
        preset = NavierStokesCasePreset.LID_DRIVEN_CAVITY_2D,
        topWallSpeedMPerS = 1.0,
      ),
    )
    assertEquals(11, cavity.cavityGridN)
    assertNotNull(cavity.cavityStepsTaken)
    assertTrue(cavity.cavityStepsTaken!! in 1..120)
    assertEquals(11, cavity.cavityCenterU?.size)
    assertTrue(cavity.cavityCenterU!!.all { it.second.isFinite() })
    assertTrue(cavity.residualNPerM3.isFinite())
  }

  // ---- F35: Viscosity ----
  @Test
  fun f35_viscosityCouetteShearForce() {
    val res = ok(
      FluidViscosityResistanceFacade.evaluateViscosityCouette(
        fluid = FluidSubstancePreset.OLIVE_OIL,
        plateSpeedMPerS = 0.8,
        gapHeightM = 0.01,
        plateAreaM2 = 0.25,
      ),
    )
    assertEquals(80.0, res.shearRateSInv, 1e-6)
    assertEquals(FluidSubstancePreset.OLIVE_OIL.properties.dynamicViscosityPaS * 80.0, res.shearStressPa, 1e-5)
    assertEquals(res.shearStressPa * 0.25, res.shearForceN, 1e-5)
  }

  // ---- F36: Dynamic viscosity ----
  @Test
  fun f36_dynamicViscosityUnitConversions() {
    val res = ok(FluidViscosityResistanceFacade.evaluateDynamicViscosity(FluidSubstancePreset.FRESH_WATER, 100.0))
    assertEquals(res.muPaS * 10.0, res.muPoise, 1e-9)
    assertEquals(res.muPaS * 1000.0, res.muMPaS, 1e-9)
    assertEquals(res.muPaS * 100.0, res.shearStressPa, 1e-7)
  }

  // ---- F37: Kinematic viscosity ----
  @Test
  fun f37_kinematicViscosityAirHigherThanWater() {
    val air = ok(FluidViscosityResistanceFacade.evaluateKinematicViscosity(FluidSubstancePreset.AIR))
    val water = ok(FluidViscosityResistanceFacade.evaluateKinematicViscosity(FluidSubstancePreset.FRESH_WATER))
    assertEquals(air.muPaS / air.densityKgM3, air.nuM2PerS, 1e-9)
    assertEquals(air.nuM2PerS * 1e4, air.nuStokes, 1e-6)
    assertEquals(air.nuM2PerS * 1e6, air.nuMm2PerS, 1e-4)
    assertTrue("Expected ν_air > ν_water", air.nuM2PerS > water.nuM2PerS)
  }

  // ---- F38: Newtonian fluids ----
  @Test
  fun f38_newtonianConstantViscosityLinearStress() {
    val r1 = ok(FluidViscosityResistanceFacade.evaluateNewtonian(FluidSubstancePreset.ETHANOL, 100.0))
    val r2 = ok(FluidViscosityResistanceFacade.evaluateNewtonian(FluidSubstancePreset.ETHANOL, 300.0))
    assertEquals(r1.muPaS, r2.muPaS, 1e-9)
    assertEquals(3.0 * r1.shearStressPa, r2.shearStressPa, 1e-6)
    assertTrue(r1.viscosityCurve.all { abs(it.second - r1.muPaS) < 1e-9 })
  }

  // ---- F39: Non-Newtonian fluids ----
  @Test
  fun f39_nonNewtonianRheologyModels() {
    val thinLow = ok(FluidViscosityResistanceFacade.evaluateNonNewtonian(NonNewtonianPreset.SHEAR_THINNING, 10.0))
    val thinHigh = ok(FluidViscosityResistanceFacade.evaluateNonNewtonian(NonNewtonianPreset.SHEAR_THINNING, 100.0))
    assertTrue(thinHigh.apparentViscosityPaS < thinLow.apparentViscosityPaS)

    val thickLow = ok(FluidViscosityResistanceFacade.evaluateNonNewtonian(NonNewtonianPreset.SHEAR_THICKENING, 10.0))
    val thickHigh = ok(FluidViscosityResistanceFacade.evaluateNonNewtonian(NonNewtonianPreset.SHEAR_THICKENING, 100.0))
    assertTrue(thickHigh.apparentViscosityPaS > thickLow.apparentViscosityPaS)

    val binghamZero = ok(FluidViscosityResistanceFacade.evaluateNonNewtonian(NonNewtonianPreset.BINGHAM_PLASTIC, 0.0))
    // EF-8 returns 0 at exact γ̇ = 0 (stress is indeterminate in |τ| ≤ τ_y); apparent viscosity is infinite.
    assertEquals(0.0, binghamZero.shearStressPa, 1e-9)
    assertTrue(binghamZero.apparentViscosityPaS.isInfinite())
    val binghamYield = ok(FluidViscosityResistanceFacade.evaluateNonNewtonian(NonNewtonianPreset.BINGHAM_PLASTIC, 1.0))
    assertEquals(
      NonNewtonianPreset.BINGHAM_PLASTIC.yieldStressPa + NonNewtonianPreset.BINGHAM_PLASTIC.k,
      binghamYield.shearStressPa,
      1e-6,
    )
  }

  // ---- F40: Poiseuille's law ----
  @Test
  fun f40_poiseuilleR4ScalingAndTurbulentWarning() {
    val r1 = ok(FluidViscosityResistanceFacade.evaluatePoiseuillesLaw(FluidSubstancePreset.OLIVE_OIL, radiusM = 0.005, lengthM = 2.0, pressureDropKPa = 10.0))
    val r2 = ok(FluidViscosityResistanceFacade.evaluatePoiseuillesLaw(FluidSubstancePreset.OLIVE_OIL, radiusM = 0.010, lengthM = 2.0, pressureDropKPa = 10.0))
    assertEquals(16.0, r2.flowRateM3PerS / r1.flowRateM3PerS, 1e-6)
    assertEquals(10_000.0 / r1.flowRateM3PerS, r1.hydraulicResistance, 1e-2)
    assertTrue(r1.isLaminarValid)

    val turb = ok(FluidViscosityResistanceFacade.evaluatePoiseuillesLaw(FluidSubstancePreset.FRESH_WATER, radiusM = 0.03, lengthM = 0.5, pressureDropKPa = 40.0))
    assertFalse(turb.isLaminarValid)
    assertNotNull(turb.warningNote)
  }

  // ---- F41: Hagen–Poiseuille flow ----
  @Test
  fun f41_hagenPoiseuilleProfileAndWallShear() {
    val res = ok(FluidViscosityResistanceFacade.evaluateHagenPoiseuille(FluidSubstancePreset.GLYCERIN, radiusM = 0.02, lengthM = 2.0, pressureDropKPa = 25.0))
    assertEquals(2.0 * res.meanVelocityMPerS, res.maxVelocityMPerS, 1e-7)
    assertEquals(0.02 * 25_000.0 / 4.0, res.wallShearStressPa, 1e-5)
    assertTrue(res.isLaminarValid)
    // Wall nodes (r/R = ±1) satisfy no-slip u = 0; center (r/R = 0) has u/u_max = 1
    assertEquals(0.0, res.velocityProfile.first().second, 1e-9)
    assertEquals(0.0, res.velocityProfile.last().second, 1e-9)
    val mid = res.velocityProfile.first { it.first == 0.0 }
    assertEquals(1.0, mid.second, 1e-9)
  }

  // ---- F42: Stokes' law ----
  @Test
  fun f42_stokesLawLinearScalingAndValidityWarning() {
    val r1 = ok(FluidViscosityResistanceFacade.evaluateStokesLaw(FluidSubstancePreset.GLYCERIN, sphereRadiusMm = 2.0, speedMPerS = 0.02))
    val r2 = ok(FluidViscosityResistanceFacade.evaluateStokesLaw(FluidSubstancePreset.GLYCERIN, sphereRadiusMm = 2.0, speedMPerS = 0.04))
    assertTrue(r1.isCreepingValid)
    assertEquals(2.0 * r1.stokesDragN, r2.stokesDragN, 1e-9)
    val expected = 6.0 * PI * FluidSubstancePreset.GLYCERIN.properties.dynamicViscosityPaS * 0.002 * 0.02
    assertEquals(expected, r1.stokesDragN, 1e-9)

    val highRe = ok(FluidViscosityResistanceFacade.evaluateStokesLaw(FluidSubstancePreset.FRESH_WATER, sphereRadiusMm = 10.0, speedMPerS = 0.5))
    assertFalse(highRe.isCreepingValid)
    assertTrue(highRe.schillerNaumannDragN > highRe.stokesDragN)
    assertNotNull(highRe.warningNote)
  }

  // ---- F43: Terminal velocity in fluids ----
  @Test
  fun f43_terminalVelocitySettlingAndRisingSignConvention() {
    val steel = ok(FluidViscosityResistanceFacade.evaluateTerminalVelocity(SphereMaterialPreset.STEEL, FluidSubstancePreset.GLYCERIN, sphereRadiusMm = 2.0))
    assertFalse(steel.isRising)
    assertTrue("Settling velocity must be negative", steel.stokesTerminalSpeedMPerS < 0.0)
    assertTrue(steel.weightForceN > steel.buoyancyForceN)

    val cork = ok(FluidViscosityResistanceFacade.evaluateTerminalVelocity(SphereMaterialPreset.CORK, FluidSubstancePreset.GLYCERIN, sphereRadiusMm = 2.0))
    assertTrue(cork.isRising)
    assertTrue("Rising velocity must be positive", cork.stokesTerminalSpeedMPerS > 0.0)
    assertTrue(cork.buoyancyForceN > cork.weightForceN)
  }

  // ---- F44: Reynolds number ----
  @Test
  fun f44_reynoldsNumberGeometrySpecificThresholds() {
    val pipe = ok(FluidViscosityResistanceFacade.evaluateReynoldsNumber(ReynoldsGeometryPreset.INTERNAL_PIPE, FluidSubstancePreset.FRESH_WATER, speedMPerS = 0.02, charLengthM = 0.05))
    assertTrue(pipe.reynoldsNumber < 2300.0)
    assertEquals("LAMINAR", pipe.regimeLabel)

    val pipeTurb = ok(FluidViscosityResistanceFacade.evaluateReynoldsNumber(ReynoldsGeometryPreset.INTERNAL_PIPE, FluidSubstancePreset.FRESH_WATER, speedMPerS = 1.0, charLengthM = 0.05))
    assertEquals("TURBULENT", pipeTurb.regimeLabel)

    // Same Re ~ 50,000 is turbulent in pipe, laminar on flat plate, subcritical wake on sphere
    val v = 1.0
    val l = 0.05
    val p = ok(FluidViscosityResistanceFacade.evaluateReynoldsNumber(ReynoldsGeometryPreset.INTERNAL_PIPE, FluidSubstancePreset.FRESH_WATER, v, l))
    val fp = ok(FluidViscosityResistanceFacade.evaluateReynoldsNumber(ReynoldsGeometryPreset.FLAT_PLATE, FluidSubstancePreset.FRESH_WATER, v, l))
    val sp = ok(FluidViscosityResistanceFacade.evaluateReynoldsNumber(ReynoldsGeometryPreset.SPHERE, FluidSubstancePreset.FRESH_WATER, v, l))
    assertEquals("TURBULENT", p.regimeLabel)
    assertEquals("LAMINAR", fp.regimeLabel)
    assertEquals("SUBCRITICAL WAKE", sp.regimeLabel)
  }

  // ---- F45: Drag coefficient ----
  @Test
  fun f45_dragCoefficientMatchesHalfRhoV2ACd() {
    val plate = ok(FluidViscosityResistanceFacade.evaluateDragCoefficient(DragBodyPreset.FLAT_PLATE, FluidSubstancePreset.AIR, speedMPerS = 20.0, refAreaM2 = 0.5))
    val foil = ok(FluidViscosityResistanceFacade.evaluateDragCoefficient(DragBodyPreset.STREAMLINED_FOIL, FluidSubstancePreset.AIR, speedMPerS = 20.0, refAreaM2 = 0.5))
    val expectedPlate = 0.5 * FluidSubstancePreset.AIR.properties.densityKgM3 * 400.0 * 0.5 * DragBodyPreset.FLAT_PLATE.highReCd
    assertEquals(expectedPlate, plate.dragForceN, 1e-4)
    assertTrue(foil.dragForceN < plate.dragForceN * 0.05)
  }

  // ---- F46: Boundary layers ----
  @Test
  fun f46_boundaryLayerLaminarVsTurbulent() {
    val lam = ok(FluidViscosityResistanceFacade.evaluateBoundaryLayer(FluidSubstancePreset.AIR, freeStreamU = 2.0, plateLengthM = 1.0, evalXM = 0.5))
    assertEquals(FlowRegime.LAMINAR, lam.result.regime)
    assertTrue(lam.result.boundaryLayerThicknessM > 0.0)
    assertEquals(0.0, lam.laminarProfileYToU.first().second, 1e-9)
    assertEquals(1.0, lam.laminarProfileYToU.last().second, 1e-9)

    val turb = ok(FluidViscosityResistanceFacade.evaluateBoundaryLayer(FluidSubstancePreset.AIR, freeStreamU = 25.0, plateLengthM = 2.0, evalXM = 1.5))
    assertEquals(FlowRegime.TURBULENT, turb.result.regime)
    assertTrue(turb.deltaEnvelopeXToMm.last().second > turb.deltaEnvelopeXToMm.first().second)
  }

  // ---- F47: Flow separation ----
  @Test
  fun f47_flowSeparationAttachedVsSeparated() {
    val attached = ok(FluidViscosityResistanceFacade.evaluateFlowSeparation(0.15))
    assertFalse(attached.isSeparated)
    assertNull(attached.separationFracX)

    val sep = ok(FluidViscosityResistanceFacade.evaluateFlowSeparation(0.85))
    assertTrue(sep.isSeparated)
    assertNotNull(sep.separationFracX)
    assertTrue(sep.separationFracX!! in 0.28..0.92)
    // Reverse flow (u/U < 0) present at downstream station
    assertTrue(sep.profiles.last().second.any { it.second < 0.0 })
  }

  // ---- F48: Skin friction ----
  @Test
  fun f48_skinFrictionLocalAndDragBothSides() {
    val lam = ok(FluidViscosityResistanceFacade.evaluateSkinFriction(FluidSubstancePreset.AIR, freeStreamU = 2.0, plateLengthM = 1.0, evalXM = 0.5))
    assertEquals(FlowRegime.LAMINAR, lam.result.regime)
    assertTrue("Laminar C_f(x) must decrease monotonically with x", lam.cfCurveXToCf.first().second > lam.cfCurveXToCf.last().second)

    val res = ok(FluidViscosityResistanceFacade.evaluateSkinFriction(FluidSubstancePreset.AIR, freeStreamU = 10.0, plateLengthM = 2.0, evalXM = 1.0))
    val q = 0.5 * FluidSubstancePreset.AIR.properties.densityKgM3 * 100.0
    assertEquals(q * res.result.localSkinFrictionCf, res.localWallShearPa, 1e-6)
    assertTrue(res.totalFrictionDragBothSidesN > 0.0)
    // Air at U=10 m/s, x=2 m transitions past Re_x=5e5: turbulent C_f jumps above laminar tail
    assertEquals(FlowRegime.TURBULENT, res.result.regime)
    assertTrue(res.cfCurveXToCf.last().second > lam.cfCurveXToCf.last().second)
  }
}
