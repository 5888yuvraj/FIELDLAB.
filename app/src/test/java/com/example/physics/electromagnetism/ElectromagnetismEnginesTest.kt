package com.example.physics.electromagnetism

import com.example.physics.foundations.BoundaryCondition2D
import com.example.physics.foundations.BoundarySpec2D
import com.example.physics.foundations.Grid2D
import com.example.physics.foundations.MaxwellFdtd2DSolver
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Complex
import com.example.physics.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

class ElectromagnetismEnginesTest {

  private fun <T> unwrap(result: EmResult<T>): T = when (result) {
    is EmResult.Ok -> result.value
    is EmResult.Err -> throw AssertionError("Expected Ok, got Err(${result.failure})")
  }

  @Test
  fun electrostatics_coulombQuantizationDipoleAndGradientMatch() {
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val qOk = unwrap(ElectrostaticsFieldEngine.checkChargeQuantization(3.0 * e))
    assertTrue(qOk.isQuantized)
    assertEquals(3L, qOk.nearestIntegerCount)
    val qBad = unwrap(ElectrostaticsFieldEngine.checkChargeQuantization(2.5 * e))
    assertFalse(qBad.isQuantized)

    val c1 = PointCharge3D(2e-6, Vec3(0.0, 0.0, 0.0))
    val c2 = PointCharge3D(-3e-6, Vec3(0.3, 0.4, 0.0))
    val f12 = unwrap(ElectrostaticsFieldEngine.coulombForce(c1, c2))
    val f21 = unwrap(ElectrostaticsFieldEngine.coulombForce(c2, c1))
    assertEquals(-f12.x, f21.x, 1e-12)
    assertEquals(-f12.y, f21.y, 1e-12)
    assertEquals(-f12.z, f21.z, 1e-12)
    assertTrue(ElectrostaticsFieldEngine.coulombForce(c1, c1) is EmResult.Err)

    // Dipole field matches numerical -∇V
    val dipole = ElectricDipole3D(momentCm = Vec3(1e-9, -2e-9, 0.5e-9), positionM = Vec3(0.1, -0.2, 0.05))
    val obs = Vec3(0.7, 0.5, -0.3)
    val eDip = unwrap(ElectrostaticsFieldEngine.dipoleElectricField(dipole, obs))
    val eGrad = unwrap(
      ElectrostaticsFieldEngine.fieldFromPotentialGradient(obs, stepM = 1e-5) { pt ->
        unwrap(ElectrostaticsFieldEngine.dipolePotential(dipole, pt))
      },
    )
    assertEquals(eDip.x, eGrad.x, abs(eDip.x) * 1e-6 + 1e-9)
    assertEquals(eDip.y, eGrad.y, abs(eDip.y) * 1e-6 + 1e-9)
    assertEquals(eDip.z, eGrad.z, abs(eDip.z) * 1e-6 + 1e-9)

    // Finite uniform rod on perpendicular bisector via adaptive quadrature
    val lambda = 5e-9
    val halfL = 0.5
    val y = 0.4
    val eRod = unwrap(
      ElectrostaticsFieldEngine.lineChargeField1D(-halfL, halfL, Vec3(0.0, y, 0.0), { lambda }),
    )
    val expectedEy = PhysicalConstants.COULOMB_CONSTANT_KE * lambda * (2.0 * halfL) / (y * sqrt(y * y + halfL * halfL))
    assertEquals(0.0, eRod.x, 1e-6)
    assertEquals(expectedEy, eRod.y, expectedEy * 1e-8)
    assertEquals(0.0, eRod.z, 1e-6)

    // Disc limit as z -> 0+ approaches infinite sheet sigma / (2 eps0)
    val sigma = 4e-6
    val eSheet = unwrap(ElectrostaticsFieldEngine.infiniteSheetFieldMagnitude(sigma))
    val eDiscClose = unwrap(ElectrostaticsFieldEngine.chargedDiscOnAxisField(sigma, discRadiusM = 100.0, zM = 1e-4))
    assertEquals(eSheet, eDiscClose, eSheet * 1e-5)
  }

  @Test
  fun electrostatics_capacitorsDielectricsImagesMultipolesAndPoisson2D() {
    // Multilayer parallel plate equals series capacitors
    val area = 0.05
    val c1 = unwrap(ElectrostaticsFieldEngine.parallelPlateCapacitor(area, 0.002, 2.0)).capacitanceF
    val c2 = unwrap(ElectrostaticsFieldEngine.parallelPlateCapacitor(area, 0.003, 6.0)).capacitanceF
    val cSeries = unwrap(ElectrostaticsFieldEngine.capacitorsSeries(doubleArrayOf(c1, c2)))
    val cMulti = unwrap(ElectrostaticsFieldEngine.multilayerParallelPlateCapacitor(area, listOf(0.002 to 2.0, 0.003 to 6.0)))
    assertEquals(cSeries, cMulti, cSeries * 1e-12)

    val cCyl = unwrap(ElectrostaticsFieldEngine.cylindricalCapacitor(0.01, 0.02, 1.0, 1.0))
    val expectedCyl = 2.0 * PI * PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 / ln(2.0)
    assertEquals(expectedCyl, cCyl.capacitanceF, expectedCyl * 1e-12)

    // Grounded plane image yields V = 0 on the plane
    val realQ = PointCharge3D(1e-8, Vec3(0.0, 0.0, 0.25))
    val planeImg = unwrap(ElectrostaticsFieldEngine.imageChargeGroundedPlane(realQ, Vec3.ZERO, Vec3(0.0, 0.0, 1.0)))
    val vOnPlane = unwrap(
      ElectrostaticsFieldEngine.electricPotentialAt(
        listOf(realQ, PointCharge3D(planeImg.imageChargeC, planeImg.imagePositionM)),
        Vec3(0.3, -0.4, 0.0),
      ),
    )
    assertEquals(0.0, vOnPlane, 1e-9)
    assertTrue(planeImg.forceOnRealChargeN.z < 0.0) // attracted toward plane

    // Grounded sphere image yields V = 0 on the sphere surface
    val rSphere = 0.15
    val sphereImg = unwrap(ElectrostaticsFieldEngine.imageChargeGroundedSphere(realQ, Vec3.ZERO, rSphere))
    val onSphere = Vec3(rSphere * 0.6, rSphere * 0.8, 0.0)
    val vOnSphere = unwrap(
      ElectrostaticsFieldEngine.electricPotentialAt(
        listOf(realQ, PointCharge3D(sphereImg.imageChargeC, sphereImg.imagePositionM)),
        onSphere,
      ),
    )
    assertEquals(0.0, vOnSphere, 1e-7)

    // Dielectric interface boundary conditions
    val e1 = Vec3(3.0, 4.0, 10.0)
    val e2 = Vec3(3.0, 4.0, 2.5) // epsR1=1, epsR2=4 => E2n = E1n/4
    val bc = unwrap(ElectrostaticsFieldEngine.verifyBoundaryConditions(e1, e2, 1.0, 4.0, Vec3(0.0, 0.0, 1.0)))
    assertTrue(bc.satisfied)

    // Linear quadrupole along z: traceless tensor and Legendre P2 match
    val q = 1e-9
    val a = 0.02
    val quadCharges = listOf(
      PointCharge3D(q, Vec3(0.0, 0.0, a)),
      PointCharge3D(q, Vec3(0.0, 0.0, -a)),
      PointCharge3D(-2.0 * q, Vec3.ZERO),
    )
    val obsQuad = Vec3(0.0, 0.5, 0.5)
    val mp = unwrap(ElectrostaticsFieldEngine.multipoleExpansion(quadCharges, obsQuad))
    assertEquals(0.0, mp.totalChargeC, 1e-20)
    assertEquals(0.0, mp.dipoleMomentCm.magnitude(), 1e-20)
    val trace = mp.quadrupoleTensorCm2[0][0] + mp.quadrupoleTensorCm2[1][1] + mp.quadrupoleTensorCm2[2][2]
    assertEquals(0.0, trace, 1e-24)
    val r = obsQuad.magnitude()
    val cosTheta = obsQuad.z / r
    val vLeg = unwrap(
      ElectrostaticsFieldEngine.axisymmetricMultipolePotential(
        moments = doubleArrayOf(0.0, 0.0, 2.0 * q * a * a),
        rM = r,
        cosTheta = cosTheta,
      ),
    )
    assertEquals(vLeg, mp.quadrupolePotentialV, abs(vLeg) * 1e-12)

    // 2D Laplace BVP via EF-5 Poisson2DSolver: parallel plates V(0)=100, V(1)=0
    val grid = Grid2D(nx = 21, ny = 11, dx = 0.05, dy = 0.05)
    val spec = BoundarySpec2D(
      left = BoundaryCondition2D.Dirichlet.constant(100.0),
      right = BoundaryCondition2D.Dirichlet.constant(0.0),
      bottom = BoundaryCondition2D.Neumann.INSULATED,
      top = BoundaryCondition2D.Neumann.INSULATED,
    )
    val sol = unwrap(ElectrostaticsFieldEngine.solvePoisson2D(grid, spec, relativePermittivity = 2.0))
    assertEquals(50.0, sol.potentialAt(10, 5), 1e-6)
    assertEquals(100.0, sol.exAt(10, 5), 1e-4)
    assertEquals(0.0, sol.eyAt(10, 5), 1e-5)
    val expectedEnergy = 0.5 * PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * 2.0 * 100.0 * 100.0 * grid.lx * grid.ly
    assertEquals(expectedEnergy, sol.electrostaticEnergyPerMeterJPerM, expectedEnergy * 1e-4)
  }

  @Test
  fun magnetostatics_lorentzCyclotronBiotSavartAndAmpereMatch() {
    val eField = Vec3(0.0, 200.0, 0.0)
    val bField = Vec3(0.0, 0.0, 0.5)
    val cyc = unwrap(
      MagnetostaticsAndInductionEngine.cyclotronMotion(
        chargeC = PhysicalConstants.ELEMENTARY_CHARGE_E,
        massKg = PhysicalConstants.PROTON_MASS_KG,
        velocityMps = Vec3(1e5, 0.0, 5e4),
        bFieldT = bField,
        eFieldVPerM = eField,
      ),
    )
    assertEquals(PhysicalConstants.ELEMENTARY_CHARGE_E * 0.5 / PhysicalConstants.PROTON_MASS_KG, cyc.cyclotronFrequencyRadPerS, 1e-3)
    val vDrift = cyc.driftVelocityMps!!
    assertEquals(400.0, vDrift.x, 1e-10)
    assertEquals(0.0, vDrift.y, 1e-10)
    // E + v_d x B = 0
    val residual = eField + vDrift.cross(bField)
    assertEquals(0.0, residual.magnitude(), 1e-10)

    // Finite wire approaches infinite wire
    val i = 10.0
    val d = 0.05
    val bInf = unwrap(MagnetostaticsAndInductionEngine.infiniteWireB(i, d))
    val bFin = unwrap(
      MagnetostaticsAndInductionEngine.biotSavartSegment(
        CurrentSegment3D(Vec3(0.0, 0.0, -50.0), Vec3(0.0, 0.0, 50.0), i),
        Vec3(d, 0.0, 0.0),
      ),
    )
    assertEquals(bInf, bFin.magnitude(), bInf * 1e-5)

    // Square loop center B = 2 sqrt(2) mu0 I / (pi s)
    val s = 0.4
    val h = s / 2.0
    val square = listOf(
      CurrentSegment3D(Vec3(-h, -h, 0.0), Vec3(h, -h, 0.0), i),
      CurrentSegment3D(Vec3(h, -h, 0.0), Vec3(h, h, 0.0), i),
      CurrentSegment3D(Vec3(h, h, 0.0), Vec3(-h, h, 0.0), i),
      CurrentSegment3D(Vec3(-h, h, 0.0), Vec3(-h, -h, 0.0), i),
    )
    val bSq = unwrap(MagnetostaticsAndInductionEngine.biotSavartPolyline(square, Vec3.ZERO))
    val bSqExact = 2.0 * sqrt(2.0) * PhysicalConstants.VACUUM_PERMEABILITY_MU0 * i / (PI * s)
    assertEquals(bSqExact, bSq.z, bSqExact * 1e-12)

    // Parametric Biot-Savart circular loop matches analytical on-axis formula
    val rLoop = 0.2
    val zObs = 0.15
    val bLoopExact = unwrap(MagnetostaticsAndInductionEngine.circularLoopOnAxisB(i, rLoop, zObs))
    val bLoopQuad = unwrap(
      MagnetostaticsAndInductionEngine.biotSavartCurve(
        currentA = i,
        tMin = 0.0,
        tMax = 2.0 * PI,
        position = { t -> Vec3(rLoop * cos(t), rLoop * sin(t), 0.0) },
        tangent = { t -> Vec3(-rLoop * sin(t), rLoop * cos(t), 0.0) },
        observationM = Vec3(0.0, 0.0, zObs),
      ),
    )
    assertEquals(bLoopExact, bLoopQuad.z, bLoopExact * 1e-7)

    // Cylindrical wire continuity at r = R
    val bIn = unwrap(MagnetostaticsAndInductionEngine.cylindricalWireB(i, 0.01, 0.01 - 1e-9))
    val bOut = unwrap(MagnetostaticsAndInductionEngine.cylindricalWireB(i, 0.01, 0.01))
    assertEquals(bOut, bIn, bOut * 1e-6)

    // Magnetic boundary condition check with surface current K = (1000, 0, 0) A/m along x
    // n = +z, muR1 = muR2 = 1 => n x (H2 - H1) = K => H2y - H1y = -1000
    val mu0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
    val b1 = Vec3(0.0, 0.0, 0.2)
    val b2 = Vec3(0.0, -1000.0 * mu0, 0.2)
    val mbc = unwrap(
      MagnetostaticsAndInductionEngine.verifyBoundaryConditions(
        b1T = b1,
        b2T = b2,
        muR1 = 1.0,
        muR2 = 1.0,
        unitNormal1To2 = Vec3(0.0, 0.0, 1.0),
        freeSurfaceCurrentAPerM = Vec3(1000.0, 0.0, 0.0),
      ),
    )
    assertTrue(mbc.satisfied)
  }

  @Test
  fun magnetostatics_inductionInductanceEnergyAndActuator() {
    val emf = unwrap(MagnetostaticsAndInductionEngine.faradayInducedEmf(turns = 50, dFluxDtWbPerS = 0.02))
    assertEquals(-1.0, emf.emfV, 1e-12)

    val mot = unwrap(
      MagnetostaticsAndInductionEngine.motionalEmf(
        velocityMps = Vec3(5.0, 0.0, 0.0),
        bFieldT = Vec3(0.0, 0.0, 0.4),
        lengthVectorM = Vec3(0.0, -0.5, 0.0),
      ),
    )
    assertEquals(1.0, mot, 1e-12)

    val brake = unwrap(MagnetostaticsAndInductionEngine.eddyCurrentBrake(3.5e7, 0.002, 0.01, 0.5, 4.0))
    assertEquals(brake.brakingForceN * 4.0, brake.inducedPowerW, 1e-10)

    val lSol = unwrap(MagnetostaticsAndInductionEngine.solenoidInductance(1000, 1e-3, 0.5))
    val expectedL = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * 1e6 * 1e-3 / 0.5
    assertEquals(expectedL, lSol, expectedL * 1e-12)

    val mut = unwrap(MagnetostaticsAndInductionEngine.mutualInductance(0.04, 0.09, 0.5, 2.0, 1.0))
    assertEquals(0.03, mut.mutualInductanceH, 1e-12)
    assertEquals(0.5 * 0.04 * 4.0 + 0.5 * 0.09 * 1.0 + 0.03 * 2.0, mut.magneticEnergyJ!!, 1e-12)

    val act = unwrap(MagnetostaticsAndInductionEngine.electromagnetAirGapForce(1.0, 0.01, 0.001))
    val expectedF = 0.01 / (2.0 * PhysicalConstants.VACUUM_PERMEABILITY_MU0)
    assertEquals(expectedF, act.attractiveForceN, expectedF * 1e-12)
  }

  @Test
  fun maxwell_lossyWavesFresnelSpectrumAndDipoleAntennas() {
    val cont = unwrap(MaxwellFdtdAndWaveguideEngine.chargeContinuityResidual(0.5, -0.5))
    assertEquals(0.0, cont, 1e-12)

    val poynting = unwrap(
      MaxwellFdtdAndWaveguideEngine.poyntingVector(
        Vec3(100.0, 0.0, 0.0),
        Vec3(0.0, 100.0 / PhysicalConstants.SPEED_OF_LIGHT_C, 0.0),
      ),
    )
    assertEquals(0.0, poynting.x, 1e-12)
    assertEquals(0.0, poynting.y, 1e-12)
    assertTrue(poynting.z > 26.0)

    // Lossless glass n = 1.5
    val glass = unwrap(MaxwellFdtdAndWaveguideEngine.analyzeLossyPlaneWave(5e14, relativePermittivity = 2.25))
    assertEquals(0.0, glass.attenuationAlphaNpPerM, 1e-12)
    assertEquals(PhysicalConstants.SPEED_OF_LIGHT_C / 1.5, glass.phaseSpeedMps, 1e2)
    assertEquals(EmSpectrumBand.VISIBLE, glass.band)

    // Copper at 1 GHz: good conductor skin depth
    val sigmaCu = 5.8e7
    val f = 1e9
    val copper = unwrap(MaxwellFdtdAndWaveguideEngine.analyzeLossyPlaneWave(f, conductivitySPerM = sigmaCu))
    assertTrue(copper.isGoodConductor)
    val expectedSkin = sqrt(2.0 / (2.0 * PI * f * PhysicalConstants.VACUUM_PERMEABILITY_MU0 * sigmaCu))
    assertEquals(expectedSkin, copper.skinDepthM, expectedSkin * 1e-4)

    // Normal incidence Fresnel air -> glass (n = 1.5)
    val z0 = PhysicalConstants.VACUUM_IMPEDANCE_Z0
    val fr = unwrap(
      MaxwellFdtdAndWaveguideEngine.normalIncidenceFresnel(Complex.ofReal(z0), Complex.ofReal(z0 / 1.5)),
    )
    assertEquals(0.04, fr.powerReflectance, 1e-12)
    assertEquals(0.96, fr.powerTransmittance, 1e-12)
    assertEquals(0.0, fr.conservationResidual, 1e-12)

    // Normal incidence Fresnel air -> lossy conductor conserves R + T = 1
    val frLossy = unwrap(
      MaxwellFdtdAndWaveguideEngine.normalIncidenceFresnel(Complex.ofReal(z0), copper.intrinsicImpedanceOhm),
    )
    assertEquals(0.0, frLossy.conservationResidual, 1e-10)
    assertTrue(frLossy.powerReflectance > 0.999)

    // Dipole antennas (exact lambda = c / f)
    val shortDip = unwrap(MaxwellFdtdAndWaveguideEngine.shortDipoleAntenna(0.01, 300e6, 2.0))
    val exactLambda = PhysicalConstants.SPEED_OF_LIGHT_C / 300e6
    assertEquals(80.0 * PI * PI * (0.01 / exactLambda) * (0.01 / exactLambda), shortDip.radiationResistanceOhm, 1e-12)
    assertEquals(1.5, shortDip.directivityLinear, 1e-12)

    val halfDip = unwrap(MaxwellFdtdAndWaveguideEngine.halfWaveDipoleAntenna(300e6, 1.0))
    assertEquals(73.129285, halfDip.radiationResistanceOhm, 1e-5)
    assertEquals(1.640922, halfDip.directivityLinear, 1e-5)

    // Larmor radiation non-negative and quadratic in q, a
    val p1 = unwrap(MaxwellFdtdAndWaveguideEngine.larmorRadiatedPowerW(PhysicalConstants.ELEMENTARY_CHARGE_E, 1e15))
    val p2 = unwrap(MaxwellFdtdAndWaveguideEngine.larmorRadiatedPowerW(PhysicalConstants.ELEMENTARY_CHARGE_E, 2e15))
    assertEquals(4.0 * p1, p2, p2 * 1e-12)
  }

  @Test
  fun maxwell_waveguidesBesselZerosCavityAndFdtd2DTmz() {
    // WR-90 rectangular waveguide: a = 22.86 mm, b = 10.16 mm
    val a = 0.02286
    val b = 0.01016
    val te10 = unwrap(
      MaxwellFdtdAndWaveguideEngine.rectangularWaveguideMode(a, b, WaveguideModeType.TE, 1, 0, 10e9),
    )
    assertTrue(te10.isPropagating)
    assertEquals(PhysicalConstants.SPEED_OF_LIGHT_C / (2.0 * a), te10.cutoffFrequencyHz, 1e4)
    val c2 = PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C
    assertEquals(c2, te10.phaseVelocityMps!! * te10.groupVelocityMps!!, c2 * 1e-10)

    val evanescent = unwrap(
      MaxwellFdtdAndWaveguideEngine.rectangularWaveguideMode(a, b, WaveguideModeType.TE, 1, 0, 4e9),
    )
    assertFalse(evanescent.isPropagating)
    assertTrue(evanescent.attenuationAlphaNpPerM > 0.0)
    assertTrue(
      MaxwellFdtdAndWaveguideEngine.rectangularWaveguideMode(a, b, WaveguideModeType.TM, 0, 1, 10e9) is EmResult.Err,
    )

    // Circular waveguide Bessel zeros
    val chiP11 = unwrap(MaxwellFdtdAndWaveguideEngine.findBesselRoot(1, 1, derivative = true))
    val chi01 = unwrap(MaxwellFdtdAndWaveguideEngine.findBesselRoot(0, 1, derivative = false))
    val chiP21 = unwrap(MaxwellFdtdAndWaveguideEngine.findBesselRoot(2, 1, derivative = true))
    val chiP01 = unwrap(MaxwellFdtdAndWaveguideEngine.findBesselRoot(0, 1, derivative = true))
    val chi11 = unwrap(MaxwellFdtdAndWaveguideEngine.findBesselRoot(1, 1, derivative = false))
    assertEquals(1.84118378, chiP11, 1e-6)
    assertEquals(2.40482556, chi01, 1e-6)
    assertEquals(3.05423693, chiP21, 1e-6)
    assertEquals(3.83170597, chiP01, 1e-6)
    assertEquals(chiP01, chi11, 1e-6)

    // Cubic PEC cavity fundamental f_110 = c / (a sqrt(2))
    val cav = unwrap(MaxwellFdtdAndWaveguideEngine.rectangularCavityMode(0.1, 0.1, 0.1, 1, 1, 0))
    assertEquals(PhysicalConstants.SPEED_OF_LIGHT_C / (0.1 * sqrt(2.0)), cav.resonantFrequencyHz, 1e2)

    // EF-5 2D TM_z PEC FDTD adapter
    val grid = Grid2D(nx = 31, ny = 31, dx = 0.01, dy = 0.01)
    val cfl = MaxwellFdtd2DSolver.cflLimitDt(grid, PhysicalConstants.SPEED_OF_LIGHT_C)

    // CFL violation maps cleanly to StabilityViolation
    val bad = MaxwellFdtdAndWaveguideEngine.simulateFdtd2DTmz(
      Fdtd2DTmzConfig(grid = grid, dtS = cfl * 1.25, steps = 5),
    )
    assertTrue(bad is EmResult.Err && bad.failure is EmFailure.StabilityViolation)

    // Stable TM_z Gaussian pulse in vacuum PEC box (S = 0.4 reduces O(dt^2) staggered-energy ripple)
    val good = unwrap(
      MaxwellFdtdAndWaveguideEngine.simulateFdtd2DTmz(
        Fdtd2DTmzConfig(
          grid = grid,
          dtS = cfl * 0.4,
          steps = 25,
          initialEzVPerM = { x, y ->
            val dx = x - 0.15
            val dy = y - 0.15
            kotlin.math.exp(-(dx * dx + dy * dy) / (2.0 * 0.025 * 0.025))
          },
        ),
      ),
    )
    assertTrue(good.stable)
    assertTrue(good.cflSatisfied)
    assertTrue(good.modelScope.contains("2D TM_z"))
    assertEquals(0.0, good.ezAt(0, 15), 0.0)
    assertEquals(0.0, good.ezAt(30, 15), 0.0)
    val hist = good.copyTotalEnergyHistory()
    assertEquals(25, hist.size)
    assertNotNull(hist.last())
    assertTrue(hist.last() > 0.0 && hist.last().isFinite())
    // Lossless PEC cavity conserves electromagnetic energy up to O(dt^2) leapfrog ripple
    val drift = abs(hist.last() - hist.first()) / hist.first()
    assertTrue("Expected energy drift < 5%, got $drift", drift < 0.05)
  }

  @Test
  fun maxwell_fdtd2DTmzWaveSpeedMatchesVacuumC() {
    val grid = Grid2D(nx = 121, ny = 121, dx = 0.01, dy = 0.01)
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val cfl = MaxwellFdtd2DSolver.cflLimitDt(grid, c)
    val dt = cfl * 0.9
    val steps = 50
    val x0 = 0.60
    val y0 = 0.60
    val sigma = 0.025
    val sim = unwrap(
      MaxwellFdtdAndWaveguideEngine.simulateFdtd2DTmz(
        Fdtd2DTmzConfig(
          grid = grid,
          dtS = dt,
          steps = steps,
          initialEzVPerM = { x, y ->
            val dx = x - x0
            val dy = y - y0
            kotlin.math.exp(-(dx * dx + dy * dy) / (2.0 * sigma * sigma))
          },
        ),
      ),
    )
    // Locate peak |Ez| along the +x axis starting outside the origin
    val iyMid = 60
    var peakIx = 61
    var peakVal = -1.0
    for (ix in 61 until 115) {
      val v = abs(sim.ezAt(ix, iyMid))
      if (v > peakVal) {
        peakVal = v
        peakIx = ix
      }
    }
    val measuredDist = grid.xAt(peakIx) - x0
    val expectedDist = c * sim.finalTimeS
    val measuredSpeed = measuredDist / sim.finalTimeS
    // Cylindrical 2D Green's tail shifts peak slightly behind c*t; expect agreement within 20%
    // and strict causality (no significant wavefront beyond c*t + 4*sigma).
    assertTrue(
      "Expected measured wavefront speed near c ($c m/s), got $measuredSpeed m/s (dist=$measuredDist vs $expectedDist)",
      measuredSpeed in (0.75 * c)..(1.15 * c),
    )
    val farIdx = ((x0 + expectedDist + 4.5 * sigma) / grid.dx).toInt().coerceAtMost(grid.nx - 2)
    assertTrue("Causality check failed at x=${grid.xAt(farIdx)}", abs(sim.ezAt(farIdx, iyMid)) < 0.02)

    // Invalid geometry checks in magnetostatics
    assertTrue(MagnetostaticsAndInductionEngine.coaxialInductance(0.02, 0.01, 1.0) is EmResult.Err)
    assertTrue(MagnetostaticsAndInductionEngine.solenoidInductance(0, 1e-3, 0.5) is EmResult.Err)
    assertTrue(MagnetostaticsAndInductionEngine.toroidInteriorB(100, 1.0, 0.0) is EmResult.Err)
  }
}
