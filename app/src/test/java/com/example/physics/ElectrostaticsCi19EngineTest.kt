package com.example.physics

import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.BreakdownMaterial
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.DielectricMode
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.EnergyMinScenario
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.FemBenchmark
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.ImageGeometry
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade.QuadrupoleLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ElectrostaticsCi19EngineTest {

  @Test
  fun capacitorsParallelDielectricEnergyDensityBreakdown() {
    // E60: Parallel capacitors
    val par = ElectrostaticsAdvancedFacade.evaluateParallelCapacitors(4.0, 6.0, 12.0, 24.0)
    assertEquals(22.0e-6, par.cEqF, 1e-12)
    assertEquals(0.0, par.energyBalanceResidualJ, 1e-12)
    assertEquals(par.qTotalC, par.q1C + par.q2C + par.q3C, 1e-12)

    // E61: Dielectrics fixed-V vs fixed-Q
    val fixedV = ElectrostaticsAdvancedFacade.evaluateDielectricCapacitor(400.0, 2.0, 4.0, 24.0, 1.0, DielectricMode.FIXED_VOLTAGE)
    assertEquals(4.0, fixedV.cPartialF / fixedV.cVacF, 1e-9)
    assertEquals(fixedV.voltageBeforeV, fixedV.voltageAfterV, 1e-9)
    assertTrue(fixedV.energyAfterJ > fixedV.energyBeforeJ)
    assertTrue(fixedV.cSeriesTwoLayerF > fixedV.cVacF && fixedV.cSeriesTwoLayerF < fixedV.cFullF)

    val fixedQ = ElectrostaticsAdvancedFacade.evaluateDielectricCapacitor(400.0, 2.0, 4.0, 24.0, 1.0, DielectricMode.FIXED_CHARGE)
    assertEquals(fixedQ.chargeBeforeC, fixedQ.chargeAfterC, 1e-15)
    assertEquals(0.25, fixedQ.voltageAfterV / fixedQ.voltageBeforeV, 1e-9)
    assertTrue(fixedQ.energyAfterJ < fixedQ.energyBeforeJ)

    // E62 & E63: Stored energy & energy density
    val en = ElectrostaticsAdvancedFacade.evaluateCapEnergy(10.0, 50.0)
    assertEquals(0.0125, en.uFromCV2J, 1e-12)
    assertTrue(en.maxDiscrepancyJ < 1e-12)

    val den = ElectrostaticsAdvancedFacade.evaluateEnergyDensity(400.0, 2.0, 100.0, 2.0)
    assertEquals(den.totalEnergyJ, den.energyDensityJPerM3 * den.volumeM3, 1e-15)
    assertTrue(den.energyDensityJPerM3 > 0.0)

    // E64: Breakdown threshold
    val safe = ElectrostaticsAdvancedFacade.evaluateBreakdown(BreakdownMaterial.DRY_AIR, 2.0, 4.0)
    assertFalse(safe.breakdownExceeded)
    val over = ElectrostaticsAdvancedFacade.evaluateBreakdown(BreakdownMaterial.DRY_AIR, 2.0, 8.0)
    assertTrue(over.breakdownExceeded)
  }

  @Test
  fun imagesBoundaryConditionsMultipoleQuadrupoleForceAndMinimization() {
    // E65: Method of images plane & sphere
    val plane = ElectrostaticsAdvancedFacade.evaluateMethodOfImages(ImageGeometry.GROUNDED_PLANE, 10.0, 0.8, 0.3)
    assertEquals(-plane.realChargeC, plane.imageChargeC, 1e-15)
    assertEquals(-plane.realPosX, plane.imagePosX, 1e-12)
    assertTrue(plane.maxSurfacePotentialErrorV < 1e-9)
    assertTrue(plane.forceOnRealN < 0.0)

    val sphere = ElectrostaticsAdvancedFacade.evaluateMethodOfImages(ImageGeometry.GROUNDED_SPHERE, 10.0, 0.9, 0.3)
    assertTrue(sphere.maxSurfacePotentialErrorV < 1e-9)
    assertTrue(sphere.forceOnRealN < 0.0)

    // E66: Boundary conditions
    val bc = ElectrostaticsAdvancedFacade.evaluateBoundaryConditions(1000.0, 35.0, 1.0, 4.0, 5.0)
    assertTrue(bc.result.satisfied)
    assertTrue(bc.result.tangentialResidualVPerM < 1e-6)
    assertTrue(bc.result.normalDisplacementResidualCPerM2 < 1e-15)

    // E70: Multipole expansion truncation error decreases with r/a and quadrupole improves accuracy
    val nearMp = ElectrostaticsAdvancedFacade.evaluateMultipoleDemo(5.0, 10.0, 3.0, 30.0)
    val farMp = ElectrostaticsAdvancedFacade.evaluateMultipoleDemo(5.0, 10.0, 8.0, 30.0)
    assertTrue(nearMp.quadErrorV < nearMp.monoDipErrorV)
    assertTrue(farMp.quadErrorV < nearMp.quadErrorV)

    // E71: Symmetric linear and square quadrupoles have Q=0, p=0, ~1/r^3 decay (ratio ~8)
    val linQ = ElectrostaticsAdvancedFacade.evaluateQuadrupole(QuadrupoleLayout.LINEAR, 5.0, 5.0, 1.0, 0.0)
    assertTrue(abs(linQ.totalChargeC) < 1e-18)
    assertTrue(abs(linQ.dipoleMagnitudeCm) < 1e-18)
    assertEquals(8.0, linQ.decayRatio, 1e-6)

    val sqQ = ElectrostaticsAdvancedFacade.evaluateQuadrupole(QuadrupoleLayout.SQUARE, 5.0, 5.0, 1.0, 45.0)
    assertTrue(abs(sqQ.totalChargeC) < 1e-18)
    assertTrue(abs(sqQ.dipoleMagnitudeCm) < 1e-18)
    assertEquals(8.0, sqQ.decayRatio, 1e-6)

    // E72 & E73: Conductor force and electrostatic pressure equivalence
    val fp = ElectrostaticsAdvancedFacade.evaluateConductorForceAndPressure(400.0, 2.0, 100.0, 2.0)
    assertEquals(fp.pressurePa, fp.pressureFromFieldPa, 1e-12)
    assertEquals(fp.forceOnPlateN, fp.pressurePa * fp.plateAreaM2, 1e-15)

    // E74: Energy minimization matches exact analytic solutions
    val freeMin = ElectrostaticsAdvancedFacade.evaluateEnergyMinimization(EnergyMinScenario.FREE_CHARGE_1D, 4.0, 10.0)
    assertEquals(freeMin.exactParam, freeMin.optimalParam, 1e-6)

    val shareMin = ElectrostaticsAdvancedFacade.evaluateEnergyMinimization(EnergyMinScenario.CHARGE_SHARING, 3.0, 12.0)
    assertEquals(shareMin.exactParam, shareMin.optimalParam, 1e-14)
  }

  @Test
  fun poissonLaplaceUniquenessFdAndGenuineP1FemConvergence() {
    // E67 & E68: Poisson vs Laplace
    val pois = ElectrostaticsAdvancedFacade.solveFiniteDifferenceBvp(11, 100.0, 20.0, isLaplace = false)
    assertTrue(pois.maxResidual < 1e-7)
    val lap = ElectrostaticsAdvancedFacade.solveFiniteDifferenceBvp(11, 100.0, 0.0, isLaplace = true)
    assertTrue(lap.maxResidual < 1e-7)
    assertTrue(lap.minPotentialV >= -1e-6 && lap.maxPotentialV <= 100.0 + 1e-6)

    // E69: Uniqueness theorem
    val uniq = ElectrostaticsAdvancedFacade.verifyUniqueness(100.0, 25.0)
    assertEquals(0.0, uniq.sameBoundaryMaxDiffV, 1e-12)
    assertEquals(0.0, uniq.harmonicDiffMaxV, 1e-12)
    assertTrue(uniq.differentBoundaryMaxDiffV > 10.0)

    // E75 & E76: FD manufactured sinusoidal refinement
    val fdCoarse = ElectrostaticsAdvancedFacade.solveFdManufacturedSinusoidal(7)
    val fdFine = ElectrostaticsAdvancedFacade.solveFdManufacturedSinusoidal(15)
    assertTrue((fdFine.analyticErrorMaxV ?: 1.0) < (fdCoarse.analyticErrorMaxV ?: 0.0))

    // E77: Genuine 2D P1 triangular FEM linear patch test (exact to machine precision!)
    val patch = ElectrostaticsAdvancedFacade.solveP1Fem2D(6, FemBenchmark.LINEAR_PATCH)
    assertEquals(36, patch.totalNodes)
    assertEquals(50, patch.triangleCount)
    assertTrue("P1 FEM linear patch error must be ~0, got ${patch.maxErrorVsExactV}", patch.maxErrorVsExactV < 1e-10)

    // E77: P1 FEM convergence under mesh refinement on manufactured sinusoidal Poisson BVP
    val femCoarse = ElectrostaticsAdvancedFacade.solveP1Fem2D(5, FemBenchmark.SINUSOIDAL, topVoltageV = 100.0)
    val femFine = ElectrostaticsAdvancedFacade.solveP1Fem2D(9, FemBenchmark.SINUSOIDAL, topVoltageV = 100.0)
    assertTrue("Refined P1 FEM L2 error should shrink significantly", femFine.l2ErrorVsExactV < femCoarse.l2ErrorVsExactV * 0.4)
  }
}
