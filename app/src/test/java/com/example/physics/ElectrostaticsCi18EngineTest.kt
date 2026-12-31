package com.example.physics

import com.example.physics.electromagnetism.ElectrostaticsConductorsCapsFacade
import com.example.physics.electromagnetism.ElectrostaticsConductorsCapsFacade.DielectricMaterial
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.GaussSymmetry
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.PlaneConfig
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.PotentialDistKind
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade.SphereProfile
import com.example.physics.foundations.PhysicalConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class ElectrostaticsCi18EngineTest {

  @Test
  fun gaussApplicationsAndDistributions_verifySymmetriesAndContinuityAtR() {
    val sph = ElectrostaticsGaussPotentialFacade.evaluateGaussApplication(GaussSymmetry.SPHERICAL, 10.0, 1.0)
    val cyl = ElectrostaticsGaussPotentialFacade.evaluateGaussApplication(GaussSymmetry.CYLINDRICAL, 10.0, 1.0)
    val pln = ElectrostaticsGaussPotentialFacade.evaluateGaussApplication(GaussSymmetry.PLANAR, 10.0, 1.0)
    assertEquals(sph.totalFluxNm2PerC, sph.fieldMagnitudeVPerM * sph.gaussianAreaM2, 1e-6)
    assertEquals(cyl.totalFluxNm2PerC, cyl.fieldMagnitudeVPerM * cyl.gaussianAreaM2, 1e-6)
    assertEquals(pln.totalFluxNm2PerC, pln.fieldMagnitudeVPerM * pln.gaussianAreaM2, 1e-6)

    // Solid uniform & linear radial spheres must match continuously at r = R
    for (profile in listOf(SphereProfile.SOLID_UNIFORM, SphereProfile.LINEAR_RADIAL)) {
      val inside = ElectrostaticsGaussPotentialFacade.evaluateSphericalDistribution(profile, 12.0, 1.0, 0.999)
      val outside = ElectrostaticsGaussPotentialFacade.evaluateSphericalDistribution(profile, 12.0, 1.0, 1.001)
      assertEquals("E continuity for $profile", inside.fieldVPerM, outside.fieldVPerM, inside.surfaceFieldVPerM * 0.01)
      assertEquals("V continuity for $profile", inside.potentialV, outside.potentialV, inside.surfacePotentialV * 0.01)
    }
    // Hollow shell has E = 0 inside
    val shellIn = ElectrostaticsGaussPotentialFacade.evaluateSphericalDistribution(SphereProfile.HOLLOW_SHELL, 12.0, 1.0, 0.5)
    assertEquals(0.0, shellIn.fieldVPerM, 1e-9)
    assertEquals(shellIn.surfacePotentialV, shellIn.potentialV, 1e-6)

    // Hollow cylinder has E = 0 inside, solid has E = E(R) * r/R
    val cylHollow = ElectrostaticsGaussPotentialFacade.evaluateCylindricalDistribution(true, 10.0, 0.5, 0.4)
    val cylSolid = ElectrostaticsGaussPotentialFacade.evaluateCylindricalDistribution(false, 10.0, 0.5, 0.5)
    assertEquals(0.0, cylHollow.fieldVPerM, 1e-9)
    assertEquals(0.5 * cylSolid.surfaceFieldVPerM, cylSolid.fieldVPerM, 1e-6)

    // Plane sheet configurations
    val opp = ElectrostaticsGaussPotentialFacade.evaluatePlaneDistribution(PlaneConfig.OPPOSITE_SHEETS, 20.0, 0.5, 0.0)
    val same = ElectrostaticsGaussPotentialFacade.evaluatePlaneDistribution(PlaneConfig.SAME_SHEETS, 20.0, 0.5, 0.0)
    val slab = ElectrostaticsGaussPotentialFacade.evaluatePlaneDistribution(PlaneConfig.CONDUCTING_SLAB, 20.0, 0.5, 0.0)
    assertEquals(20e-9 / PhysicalConstants.VACUUM_PERMITTIVITY_EPS0, opp.eMidVPerM, 1e-4)
    assertEquals(0.0, opp.eRightVPerM, 1e-9)
    assertEquals(0.0, same.eMidVPerM, 1e-9)
    assertEquals(0.0, slab.eMidVPerM, 1e-9)
  }

  @Test
  fun potentialWorkGradientDipoleAndSystemEnergy_obeyConservationAndLimits() {
    val pt = ElectrostaticsGaussPotentialFacade.evaluatePointPotential(10.0, 1.0, referenceRM = 2.0)
    val ptInf = ElectrostaticsGaussPotentialFacade.evaluatePointPotential(10.0, 1.0, referenceRM = null)
    assertEquals(0.5 * ptInf.potentialV, pt.potentialV, 1e-6)

    val work = ElectrostaticsGaussPotentialFacade.evaluatePotentialDiffAndWork(10.0, 2.0, rAM = 0.5, rBM = 1.5)
    assertEquals(-work.workByFieldJ, work.workByExternalAgentJ, 1e-18)
    assertEquals(work.uAJ - work.uBJ, work.workByFieldJ, 1e-15)
    assertTrue("Moving +q away from +Q yields positive field work", work.workByFieldJ > 0.0)

    val multi = ElectrostaticsGaussPotentialFacade.evaluateMultiChargePotential(5.0, 5.0, -10.0, probeXM = 0.0)
    assertTrue(multi.potentialV.isFinite())

    // Continuous potentials converge to point-charge limit at large z
    for (kind in PotentialDistKind.entries) {
      val far = ElectrostaticsGaussPotentialFacade.evaluateContinuousPotential(kind, 10.0, scaleM = 0.2, zM = 2.8)
      val relErr = abs(far.potentialV - far.pointChargeLimitV) / abs(far.pointChargeLimitV)
      assertTrue("Expected $kind to approach point-charge limit, err=$relErr", relErr < 0.02)
    }

    // Dipole potential vanishes on equatorial plane and matches far-field at large r/d
    val eqDip = ElectrostaticsGaussPotentialFacade.evaluateDipolePotential(8.0, 6.0, 5.0, angleDeg = 90.0)
    assertEquals(0.0, eqDip.exactPotentialV, 1e-6)
    val axDip = ElectrostaticsGaussPotentialFacade.evaluateDipolePotential(8.0, 6.0, 8.0, angleDeg = 0.0)
    assertTrue(axDip.relativeErrorPercent < 1.0)

    // Equipotential grid has expected dimensions and finite clamped entries
    val grid = ElectrostaticsGaussPotentialFacade.evaluateEquipotentialGrid(isDipole = true, chargeNc = 10.0)
    assertEquals(grid.nx * grid.ny, grid.potentialGrid.size)
    assertTrue(grid.potentialGrid.all { it.isFinite() })

    // E = -∇V matches analytic field closely
    val grad = ElectrostaticsGaussPotentialFacade.evaluateFieldPotentialRelation(15.0, xM = 0.9)
    assertTrue("Expected E=-grad(V) error < 0.01%, got ${grad.relativeErrorPercent}", grad.relativeErrorPercent < 0.01)

    // Pairwise system energy without double-counting: 3 equal charges +q on equilateral triangle side s => 3 k q^2 / s
    val sysPos = ElectrostaticsGaussPotentialFacade.evaluateSystemEnergy(10.0, 10.0, 10.0, sideM = 1.0)
    val expected = 3.0 * PhysicalConstants.COULOMB_CONSTANT_KE * (10e-9) * (10e-9) / 1.0
    assertEquals(3, sysPos.pairCount)
    assertEquals(expected, sysPos.totalEnergyJ, 1e-12)
    assertFalse(sysPos.isBoundSystem)

    val sysBound = ElectrostaticsGaussPotentialFacade.evaluateSystemEnergy(10.0, -10.0, -10.0, sideM = 1.0)
    assertTrue(sysBound.isBoundSystem)
  }

  @Test
  fun conductorsShieldingImagesDielectricsAndCapacitors_matchExactAnalyticalLaws() {
    // Curvature ratio σ₁/σ₂ = r₂/r₁
    val cond = ElectrostaticsConductorsCapsFacade.evaluateConductorDistribution(24.0, r1Cm = 3.0, r2Cm = 9.0)
    assertEquals(3.0, cond.sigmaRatio, 1e-6)
    assertEquals(24e-9, cond.q1C + cond.q2C, 1e-15)

    // Dirichlet Laplace cavity solve yields uniform interior potential V = V_wall and E ≈ 0
    val cavity = ElectrostaticsConductorsCapsFacade.evaluateShieldingCavity(wallPotentialV = 120.0, apertureFraction = 0.0)
    assertEquals(120.0, cavity.centerPotentialV, 1e-3)
    assertTrue(cavity.maxInteriorDeviationV < 1e-2)
    assertTrue(cavity.maxInteriorFieldVPerM < 1e-2)
    assertEquals(0.0, cavity.leakageFractionEstimate, 1e-9)

    // Method of images: q_image = -q at -d
    val img = ElectrostaticsConductorsCapsFacade.evaluateGroundedPlaneInduction(10.0, heightM = 0.8)
    assertEquals(-10e-9, img.imageChargeResult.imageChargeC, 1e-16)
    assertEquals(-0.8, img.imageChargeResult.imagePositionM.y, 1e-9)
    assertTrue(img.sigmaInducedCPerM2.all { it < 0.0 })

    // Dielectric relation D = ε₀E + P and vacuum χ_e = 0
    val vac = ElectrostaticsConductorsCapsFacade.evaluateDielectric(DielectricMaterial.VACUUM, 1000.0)
    assertEquals(0.0, vac.response.susceptibility, 1e-12)
    assertEquals(0.0, vac.boundSurfaceChargeCPerM2, 1e-18)
    val glass = ElectrostaticsConductorsCapsFacade.evaluateDielectric(DielectricMaterial.GLASS, 2400.0)
    assertEquals(400.0, glass.reducedFieldInSlabVPerM, 1e-6)
    val dExpected = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * glass.reducedFieldInSlabVPerM + glass.response.polarizationCPerM2.x
    assertEquals(dExpected, glass.response.displacementCPerM2.x, 1e-18)

    // Parallel-plate capacitor
    val pp = ElectrostaticsConductorsCapsFacade.evaluateParallelPlate(areaCm2 = 500.0, separationMm = 2.0, relativePermittivity = 4.0, voltageV = 100.0)
    val cExpected = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * 4.0 * 0.05 / 0.002
    assertEquals(cExpected, pp.capacitanceF, 1e-16)
    assertEquals(pp.capacitanceF * 100.0, pp.chargeC, 1e-14)
    assertEquals(0.5 * pp.capacitanceF * 10000.0, pp.energyJ, 1e-12)

    // Cylindrical & spherical capacitors (+ isolated-sphere limit)
    val cylCap = ElectrostaticsConductorsCapsFacade.evaluateCylindricalCap(innerMm = 5.0, outerMm = 15.0, lengthM = 1.0, relativePermittivity = 2.0, voltageV = 50.0)
    assertEquals(2.0 * PI * PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * 2.0 * 1.0 / kotlin.math.ln(3.0), cylCap.result.capacitanceF, 1e-16)

    val sphCap = ElectrostaticsConductorsCapsFacade.evaluateSphericalCap(innerCm = 2.0, outerCm = 40.0, relativePermittivity = 1.0, voltageV = 50.0)
    val isoExpected = 4.0 * PI * PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * 0.02
    assertEquals(isoExpected, sphCap.isolatedInnerSphereF, 1e-18)
    assertTrue(sphCap.result.capacitanceF > sphCap.isolatedInnerSphereF)

    // Series capacitors: 1/C_eq = 1/4 + 1/6 + 1/12 = 6/12 => C_eq = 2 μF
    val ser = ElectrostaticsConductorsCapsFacade.evaluateSeriesCapacitors(4.0, 6.0, 12.0, totalVoltageV = 24.0)
    assertEquals(2.0e-6, ser.equivalentF, 1e-12)
    assertEquals(48.0e-6, ser.commonChargeC, 1e-12)
    assertEquals(12.0, ser.voltagesV[0], 1e-6)
    assertEquals(8.0, ser.voltagesV[1], 1e-6)
    assertEquals(4.0, ser.voltagesV[2], 1e-6)
    assertEquals(ser.energyFromEqJ, ser.totalEnergyJ, 1e-12)
  }
}
