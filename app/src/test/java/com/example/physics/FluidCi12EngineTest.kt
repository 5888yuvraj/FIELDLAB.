package com.example.physics

import com.example.physics.fluids.FlowFieldPreset
import com.example.physics.fluids.FluidAdvancedFacade
import com.example.physics.fluids.FluidResult
import com.example.physics.fluids.FluidSubstancePreset
import com.example.physics.fluids.FluidSurfaceTensionFacade
import com.example.physics.fluids.PotentialPreset
import com.example.physics.fluids.SurfaceLiquidPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos

class FluidCi12EngineTest {

  private fun <T> ok(r: FluidResult<T>): T {
    assertTrue("Expected Ok but got $r", r is FluidResult.Ok)
    return (r as FluidResult.Ok).value
  }

  // ---- F49: Turbulence and vortices ----
  @Test
  fun f49_laminarVortexVsIllustrativeTurbulentEddies() {
    val lam = ok(FluidAdvancedFacade.evaluateTurbulenceVortices(reynoldsNumber = 500.0))
    assertFalse(lam.isTurbulentRegime)
    assertEquals(0.0, lam.fluctuationIntensityPct, 1e-9)
    assertNull(lam.warningNote)

    val turb = ok(FluidAdvancedFacade.evaluateTurbulenceVortices(reynoldsNumber = 12_000.0))
    assertTrue(turb.isTurbulentRegime)
    assertTrue(turb.fluctuationIntensityPct > 0.0)
    assertNotNull(turb.warningNote)
    assertTrue(turb.swirlVectors.all { it.third.first.isFinite() && it.third.second.isFinite() })
  }

  // ---- F50: Surface tension ----
  @Test
  fun f50_surfaceTensionTemperatureAndTwoFaceForce() {
    val cold = ok(FluidSurfaceTensionFacade.evaluateSurfaceTension(SurfaceLiquidPreset.WATER, 20.0, 0.1))
    val hot = ok(FluidSurfaceTensionFacade.evaluateSurfaceTension(SurfaceLiquidPreset.WATER, 80.0, 0.1))
    assertTrue("Surface tension must decrease with temperature", hot.gammaNPerM < cold.gammaNPerM)
    assertEquals(2.0 * cold.singleInterfaceForceN, cold.twoInterfaceForceN, 1e-9)
    assertEquals(cold.gammaNPerM * 0.1, cold.singleInterfaceForceN, 1e-9)
  }

  // ---- F51: Surface energy ----
  @Test
  fun f51_surfaceEnergyDropVsDoubleFilm() {
    val e = ok(FluidSurfaceTensionFacade.evaluateSurfaceEnergy(SurfaceLiquidPreset.WATER, 1.0, 2.0))
    assertEquals(2.0 * e.energyChangeDropJ, e.energyChangeFilmJ, 1e-12)
    val expectedDA = 4.0 * PI * (0.002 * 0.002 - 0.001 * 0.001)
    assertEquals(expectedDA, e.deltaAreaSingleM2, 1e-10)
    assertEquals(e.gammaNPerM * expectedDA, e.energyChangeDropJ, 1e-12)
  }

  // ---- F52: Cohesion and adhesion ----
  @Test
  fun f52_cohesionAdhesionWettingTransition() {
    val wet = ok(FluidSurfaceTensionFacade.evaluateCohesionAdhesion(cohesionStrength = 1.0, adhesionStrength = 1.6))
    assertTrue(wet.predictedContactAngleDeg < 90.0)
    assertTrue(wet.meniscusProfileXToZ.last().second > 0.0) // concave edge rises

    val nonWet = ok(FluidSurfaceTensionFacade.evaluateCohesionAdhesion(cohesionStrength = 1.6, adhesionStrength = 0.6))
    assertTrue(nonWet.predictedContactAngleDeg > 90.0)
    assertTrue(nonWet.meniscusProfileXToZ.last().second < 0.0) // convex edge drops
  }

  // ---- F53: Contact angle (Young's equation) ----
  @Test
  fun f53_youngsEquationAndWettingClassification() {
    val hydro = ok(FluidSurfaceTensionFacade.evaluateContactAngle(gammaLv = 0.0728, gammaSv = 0.080, gammaSl = 0.030))
    val expectedCos = (0.080 - 0.030) / 0.0728
    assertEquals(expectedCos, hydro.cosThetaYoung, 1e-6)
    assertTrue(hydro.contactAngleDeg < 90.0)

    val phobic = ok(FluidSurfaceTensionFacade.evaluateContactAngle(gammaLv = 0.0728, gammaSv = 0.020, gammaSl = 0.060))
    assertTrue(phobic.contactAngleDeg > 90.0)
    assertTrue(phobic.classification.contains("HYDROPHOBIC"))

    val spread = ok(FluidSurfaceTensionFacade.evaluateContactAngle(gammaLv = 0.05, gammaSv = 0.12, gammaSl = 0.01))
    assertTrue(spread.isCompleteWetting)
    assertEquals(0.0, spread.contactAngleDeg, 1e-9)
  }

  // ---- F54: Capillary rise and depression ----
  @Test
  fun f54_jurinLawRiseDepressionAndBondCheck() {
    val water = ok(FluidSurfaceTensionFacade.evaluateCapillaryRise(SurfaceLiquidPreset.WATER, tubeRadiusMm = 0.5, contactAngleDeg = 0.0))
    val expectedH = (2.0 * 0.0728 * cos(0.0)) / (998.2 * 9.80665 * 0.0005) * 1000.0
    assertEquals(expectedH, water.capillaryHeightMm, 0.05)
    assertTrue(water.capillaryHeightMm > 0.0)
    assertTrue(water.isEquilibriumValid)

    val hg = ok(FluidSurfaceTensionFacade.evaluateCapillaryRise(SurfaceLiquidPreset.MERCURY, tubeRadiusMm = 0.5, contactAngleDeg = 140.0))
    assertTrue("Mercury must show capillary depression", hg.capillaryHeightMm < 0.0)

    val wide = ok(FluidSurfaceTensionFacade.evaluateCapillaryRise(SurfaceLiquidPreset.WATER, tubeRadiusMm = 10.0, contactAngleDeg = 20.0))
    assertFalse(wide.isEquilibriumValid)
    assertNotNull(wide.warningNote)
  }

  // ---- F55: Meniscus formation ----
  @Test
  fun f55_meniscusConcaveFlatConvex() {
    val conc = ok(FluidSurfaceTensionFacade.evaluateMeniscus(SurfaceLiquidPreset.WATER, 2.0, 20.0))
    assertTrue(conc.meniscusKind.contains("CONCAVE"))
    assertTrue(conc.meniscusSagMm > 0.0)

    val flat = ok(FluidSurfaceTensionFacade.evaluateMeniscus(SurfaceLiquidPreset.WATER, 2.0, 90.0))
    assertTrue(flat.meniscusKind.contains("FLAT"))
    assertEquals(0.0, flat.meniscusSagMm, 1e-5)

    val conv = ok(FluidSurfaceTensionFacade.evaluateMeniscus(SurfaceLiquidPreset.MERCURY, 2.0, 140.0))
    assertTrue(conv.meniscusKind.contains("CONVEX"))
    assertTrue(conv.meniscusSagMm < 0.0)
  }

  // ---- F56 & F57: Liquid drop (2γ/r) vs Soap bubble (4γ/r) ----
  @Test
  fun f56AndF57_dropVsBubbleExactFactorOfTwo() {
    val drop = ok(FluidSurfaceTensionFacade.evaluateLiquidDropPressure(SurfaceLiquidPreset.WATER, radiusMm = 2.0))
    val bubble = ok(FluidSurfaceTensionFacade.evaluateSoapBubblePressure(SurfaceLiquidPreset.WATER, radiusMm = 2.0))
    assertEquals(1, drop.interfaceCount)
    assertEquals(2, bubble.interfaceCount)
    assertEquals(2.0 * 0.0728 / 0.002, drop.excessPressurePa, 1e-6)
    assertEquals(4.0 * 0.0728 / 0.002, bubble.excessPressurePa, 1e-6)
    assertEquals(2.0 * drop.excessPressurePa, bubble.excessPressurePa, 1e-6)
  }

  // ---- F58: Soap films ----
  @Test
  fun f58_soapFilmTwoSurfaceForceWorkAndEnergy() {
    val f = ok(FluidSurfaceTensionFacade.evaluateSoapFilm(SurfaceLiquidPreset.SOAP_SOLUTION, widthM = 0.06, lengthM = 0.08, extensionM = 0.03))
    val expectedF = 2.0 * SurfaceLiquidPreset.SOAP_SOLUTION.gamma20C * 0.06
    assertEquals(expectedF, f.tensionForceN, 1e-9)
    assertEquals(expectedF * 0.03, f.workDoneJ, 1e-9)
    assertEquals(2.0 * 0.06 * 0.11, f.totalSurfaceAreaM2, 1e-9)
    assertEquals(SurfaceLiquidPreset.SOAP_SOLUTION.gamma20C * f.totalSurfaceAreaM2, f.totalSurfaceEnergyJ, 1e-9)
  }

  // ---- F59: Capillary action in tubes ----
  @Test
  fun f59_capillaryComparisonInverseRadiusScaling() {
    val c = ok(FluidSurfaceTensionFacade.evaluateCapillaryComparison(SurfaceLiquidPreset.WATER, 20.0, radiusAMm = 0.4, radiusBMm = 1.2))
    assertEquals(3.0, c.ratioAOverB, 1e-4)
    assertEquals(3.0 * c.riseBMm, c.riseAMm, 1e-4)
  }

  // ---- F60: Vorticity ----
  @Test
  fun f60_vorticityAnalyticalFields() {
    val solid = ok(FluidAdvancedFacade.evaluateVorticity(FlowFieldPreset.SOLID_BODY_ROTATION, strength = 2.5))
    assertEquals(5.0, solid.omegaZ, 1e-4)
    assertFalse(solid.isIrrotational)

    val shear = ok(FluidAdvancedFacade.evaluateVorticity(FlowFieldPreset.UNIFORM_SHEAR, strength = 3.0))
    assertEquals(-3.0, shear.omegaZ, 1e-4)

    val free = ok(FluidAdvancedFacade.evaluateVorticity(FlowFieldPreset.FREE_VORTEX, strength = 4.0, probeX = 0.6, probeY = 0.0))
    assertEquals(0.0, free.omegaZ, 1e-3)
    assertTrue(free.isIrrotational)
  }

  // ---- F61: Circulation ----
  @Test
  fun f61_circulationMatchesStokesTheorem() {
    val free = ok(FluidAdvancedFacade.evaluateCirculation(FlowFieldPreset.FREE_VORTEX, strength = 3.5, contourRadiusM = 0.8))
    assertEquals(3.5, free.circulationCcw, 1e-4)
    assertTrue(free.isSingularCoreEnclosed)

    val solid = ok(FluidAdvancedFacade.evaluateCirculation(FlowFieldPreset.SOLID_BODY_ROTATION, strength = 2.0, contourRadiusM = 0.5))
    assertEquals(2.0 * 2.0 * PI * 0.25, solid.circulationCcw, 1e-3)
    assertTrue(solid.stokesDifference < 1e-2)

    val uniform = ok(FluidAdvancedFacade.evaluateCirculation(FlowFieldPreset.UNIFORM_STREAM, strength = 3.0, contourRadiusM = 0.6))
    assertEquals(0.0, uniform.circulationCcw, 1e-6)
  }

  // ---- F62: Irrotational vs rotational ----
  @Test
  fun f62_irrotationalFreeVortexHasZeroOmegaYetNonZeroGamma() {
    val cmp = ok(FluidAdvancedFacade.evaluateRotationalComparison(strength = 3.0, probeRadiusM = 0.6))
    assertEquals(0.0, cmp.freeVortexOmegaZ, 1e-3)
    assertTrue(abs(cmp.freeVortexGamma) > 2.9)
    assertEquals(6.0, cmp.solidBodyOmegaZ, 1e-3)
    assertTrue(cmp.solidBodyGamma > 0.0)
  }

  // ---- F63: Potential flow ----
  @Test
  fun f63_potentialFlowSuperpositionAndStagnationPoints() {
    val cyl = ok(FluidAdvancedFacade.evaluatePotentialFlow(PotentialPreset.CYLINDER_FLOW, freeStreamU = 2.0, strength = 0.0))
    assertEquals(2, cyl.stagnationPoints.size)
    assertTrue(cyl.streamlines.isNotEmpty())
    assertTrue(cyl.sampleSpeed.isFinite())

    val rankine = ok(FluidAdvancedFacade.evaluatePotentialFlow(PotentialPreset.UNIFORM_PLUS_SOURCE, freeStreamU = 2.0, strength = 4.0))
    assertEquals(1, rankine.stagnationPoints.size)
    assertTrue(rankine.stagnationPoints.first().x < 0.0)
  }

  // ---- F64: Lift and drag ----
  @Test
  fun f64_liftAndDragDecomposition() {
    val res = ok(FluidAdvancedFacade.evaluateLiftDrag(FluidSubstancePreset.AIR, speedMPerS = 40.0, refAreaM2 = 10.0, cl = 0.8, cd = 0.08))
    val q = 0.5 * FluidSubstancePreset.AIR.properties.densityKgM3 * 1600.0
    assertEquals(q * 10.0 * 0.8, res.liftForceN, 1e-3)
    assertEquals(q * 10.0 * 0.08, res.dragForceN, 1e-3)
    assertEquals(10.0, res.lOverD!!, 1e-6)
  }

  // ---- F65: Magnus effect ----
  @Test
  fun f65_magnusLiftSignReversesWithSpinDirection() {
    val up = ok(FluidAdvancedFacade.evaluateMagnus(spinRpm = 1_200.0))
    val down = ok(FluidAdvancedFacade.evaluateMagnus(spinRpm = -1_200.0))
    val zero = ok(FluidAdvancedFacade.evaluateMagnus(spinRpm = 0.0))
    assertTrue(up.liftPerUnitSpanNPerM > 0.0)
    assertTrue(down.liftPerUnitSpanNPerM < 0.0)
    assertEquals(-up.liftPerUnitSpanNPerM, down.liftPerUnitSpanNPerM, 1e-9)
    assertEquals(0.0, zero.liftPerUnitSpanNPerM, 1e-9)
  }

  // ---- F66: Aerofoil and wing dynamics ----
  @Test
  fun f66_aerofoilInducedDragAndStall() {
    val lowAr = ok(FluidAdvancedFacade.evaluateAerofoil(alphaDeg = 6.0, aspectRatio = 4.0))
    val highAr = ok(FluidAdvancedFacade.evaluateAerofoil(alphaDeg = 6.0, aspectRatio = 12.0))
    assertTrue(highAr.cdInduced < lowAr.cdInduced)
    assertTrue(highAr.lOverD > lowAr.lOverD)
    assertFalse(lowAr.isStalled)

    val stall = ok(FluidAdvancedFacade.evaluateAerofoil(alphaDeg = 18.0))
    assertTrue(stall.isStalled)
    assertNotNull(stall.warningNote)
  }

  // ---- F67: Shock waves ----
  @Test
  fun f67_normalShockRankineHugoniotAndEntropyRise() {
    val sonic = ok(FluidAdvancedFacade.evaluateNormalShock(m1 = 1.0))
    assertEquals(1.0, sonic.m2, 1e-6)
    assertEquals(1.0, sonic.p2OverP1, 1e-6)
    assertEquals(0.0, sonic.entropyJumpOverR, 1e-9)

    val m2 = ok(FluidAdvancedFacade.evaluateNormalShock(m1 = 2.0))
    assertTrue(m2.m2 < 1.0)
    assertTrue(m2.p2OverP1 > 4.0)
    assertTrue(m2.p02OverP01 < 1.0)
    assertTrue(m2.entropyJumpOverR > 0.0)

    assertTrue(FluidAdvancedFacade.evaluateNormalShock(m1 = 0.8) is FluidResult.Err)
  }

  // ---- F68: Supersonic flow ----
  @Test
  fun f68_supersonicMachAngleAndSubsonicNoCone() {
    val sub = ok(FluidAdvancedFacade.evaluateSupersonicFlow(mach = 0.7))
    assertFalse(sub.isSupersonic)
    assertNull(sub.machAngleDeg)

    val sup = ok(FluidAdvancedFacade.evaluateSupersonicFlow(mach = 2.0))
    assertTrue(sup.isSupersonic)
    assertEquals(Math.toDegrees(asin(0.5)), sup.machAngleDeg!!, 1e-6)
    assertEquals(30.0, sup.machAngleDeg, 1e-6)
    assertTrue(sup.pOverP0 < 1.0)
  }
}
