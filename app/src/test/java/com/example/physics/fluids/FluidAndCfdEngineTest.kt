package com.example.physics.fluids

import com.example.physics.Vec2
import com.example.physics.foundations.BoundaryCondition2D
import com.example.physics.foundations.BoundarySpec2D
import com.example.physics.foundations.Grid2D
import com.example.physics.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class FluidAndCfdEngineTest {

  private fun <T> requireOk(result: FluidResult<T>): T = when (result) {
    is FluidResult.Ok -> result.value
    is FluidResult.Err -> throw AssertionError("Expected Ok, got Err(${result.failure})")
  }

  private fun assertErr(result: FluidResult<*>) {
    assertTrue("Expected Err, got $result", result is FluidResult.Err)
  }

  @Test
  fun fluids_hydrostaticsManometersHydraulicBuoyancyAndStability() {
    val rho = 1000.0
    val g = FluidConstants.G0
    val p10 = requireOk(FluidMechanicsEngine.hydrostaticPressure(rho, 10.0, surfacePressurePa = 101_325.0))
    assertEquals(101_325.0 + rho * g * 10.0, p10, 1e-6)

    // Variable-density integral matches linear stratification ρ(z) = 1000 + 2z
    val pVar = requireOk(FluidMechanicsEngine.hydrostaticPressureVariableDensity(10.0, { z -> 1000.0 + 2.0 * z }, 0.0, g))
    assertEquals((1000.0 * 10.0 + 100.0) * g, pVar, 1e-4)

    // Inclined manometer (30°) doubles column length sensitivity vs vertical
    val dpVert = requireOk(FluidMechanicsEngine.manometerPressureDifference(13_600.0, 0.25, 0.5 * PI))
    val dpIncl = requireOk(FluidMechanicsEngine.manometerPressureDifference(13_600.0, 0.50, PI / 6.0))
    assertEquals(dpVert, dpIncl, 1e-6)

    // Multi-fluid U-tube manometer
    val dpMulti = requireOk(FluidMechanicsEngine.multiFluidManometerDeltaP(listOf(1000.0 to -0.3, 13_600.0 to 0.2, 850.0 to 0.1)))
    assertEquals((-300.0 + 2720.0 + 85.0) * g, dpMulti, 1e-6)

    // Hydraulic press work conservation: F_in * d_in == F_out * d_out
    val press = requireOk(FluidMechanicsEngine.hydraulicPress(100.0, 0.01, 0.20, 0.40))
    assertEquals(2000.0, press.outputForceN, 1e-9)
    assertEquals(100.0 * 0.40, press.outputForceN * press.outputDisplacementM, 1e-9)

    // Submerged vertical rectangular gate (width=2 m, height=4 m, top edge at surface -> h_c=2 m, h_cp=8/3 m)
    val ixx = 2.0 * 4.0 * 4.0 * 4.0 / 12.0
    val gate = requireOk(FluidMechanicsEngine.planeSurfaceForce(rho, 8.0, 2.0, ixx, 0.5 * PI))
    assertEquals(rho * g * 2.0 * 8.0, gate.resultantForceN, 1e-4)
    assertEquals(8.0 / 3.0, gate.verticalCenterOfPressureDepthM, 1e-9)

    // Accelerating & rotating fluid statics
    val slope = requireOk(FluidMechanicsEngine.linearlyAcceleratingFluidSlope(g, 0.0, g))
    assertEquals(-1.0, slope, 1e-12)
    val rot = requireOk(FluidMechanicsEngine.rotatingFluidState(rho, 10.0, 0.2, 0.5, 0.5, g))
    assertEquals(0.5 + (100.0 * 0.04) / (2.0 * g), rot.surfaceHeightAtRadiusM, 1e-9)

    // Buoyancy & floating equilibrium (wood block ρ=600 kg/m³ floating at 60% submerged)
    val wood = requireOk(FluidMechanicsEngine.buoyancy(1000.0, 600.0, 1.0, submergedVolumeM3 = 0.6))
    assertTrue(wood.isFloatingInEquilibrium)
    assertEquals(0.6, wood.equilibriumSubmergedFraction!!, 1e-12)
    assertEquals(0.0, wood.apparentWeightN, 1e-6)

    // Floating stability: wide barge (stable GM > 0) vs tall narrow spar (unstable GM < 0)
    val stable = requireOk(FluidMechanicsEngine.floatingStability(waterplaneSecondMomentM4 = 50.0, displacedVolumeM3 = 10.0, centerOfGravityHeightM = 1.5, centerOfBuoyancyHeightM = 0.5))
    assertTrue(stable.isStable && stable.metacentricHeightGmM == 4.0)
    val unstable = requireOk(FluidMechanicsEngine.floatingStability(waterplaneSecondMomentM4 = 2.0, displacedVolumeM3 = 10.0, centerOfGravityHeightM = 1.5, centerOfBuoyancyHeightM = 0.5))
    assertFalse(unstable.isStable)
  }

  @Test
  fun fluids_continuityBernoulliMomentumViscosityPipeNetworksAndBoundaryLayer() {
    val water = FluidProperties.WATER_20C
    // Continuity & Bernoulli ideal Venturi
    val v2 = requireOk(FluidMechanicsEngine.continuityVelocity(0.04, 2.0, 0.01))
    assertEquals(8.0, v2, 1e-12)
    val bIdeal = requireOk(FluidMechanicsEngine.bernoulliStation2(1000.0, 200_000.0, 2.0, 0.0, 8.0, 0.0))
    assertTrue(bIdeal.isIdealInviscid)
    assertEquals(bIdeal.totalHead1M, bIdeal.totalHead2M, 1e-12)
    val dp = 200_000.0 - bIdeal.staticPressure2Pa
    val qVent = requireOk(FluidMechanicsEngine.venturiFlowRate(1000.0, 0.04, 0.01, dp))
    assertEquals(0.08, qVent, 1e-9)

    // Dissipative Bernoulli lowers total head by headLossM
    val bLoss = requireOk(FluidMechanicsEngine.bernoulliStation2(1000.0, 200_000.0, 2.0, 0.0, 8.0, 0.0, headLossM = 3.0))
    assertFalse(bLoss.isIdealInviscid)
    assertEquals(3.0, bLoss.totalHead1M - bLoss.totalHead2M, 1e-12)

    // Torricelli & Pitot-static
    val vTorr = requireOk(FluidMechanicsEngine.torricelliSpeed(5.0))
    assertEquals(sqrt(2.0 * FluidConstants.G0 * 5.0), vTorr, 1e-12)
    assertEquals(10.0, requireOk(FluidMechanicsEngine.pitotStaticSpeed(1000.0, 150_000.0, 100_000.0)), 1e-12)

    // Control-volume momentum: 180° jet reversal on vane -> F_on_structure = 2 * ṁ * v
    val jet = requireOk(FluidMechanicsEngine.controlVolumeMomentum(5.0, Vec3(10.0, 0.0, 0.0), Vec3(-10.0, 0.0, 0.0)))
    assertEquals(100.0, jet.forceOnStructureN.x, 1e-9)
    assertEquals(-100.0, jet.forceOnFluidN.x, 1e-9)

    // Newtonian & non-Newtonian shear
    assertEquals(2.0, requireOk(FluidMechanicsEngine.newtonianShearStress(0.5, 4.0)), 1e-12)
    assertEquals(5.0, requireOk(FluidMechanicsEngine.nonNewtonianShearStress(2.0, 1.5, 1.0, yieldStressPa = 2.0)), 1e-12)

    // Laminar Hagen–Poiseuille exact match with Darcy–Weisbach (f = 64/Re)
    val d = 0.02; val l = 10.0; val mu = 0.05; val rho = 900.0
    val oil = FluidProperties("Oil", rho, mu)
    val qLam = 1e-4
    val seg = PipeSegmentSpec("oilPipe", l, d, roughnessM = 0.0)
    val pipeLam = requireOk(FluidMechanicsEngine.analyzePipeFlow(oil, seg, qLam))
    assertEquals(FlowRegime.LAMINAR, pipeLam.regime)
    assertEquals(FrictionFactorModel.POISEUILLE_EXACT, pipeLam.frictionFactorModel)
    val qCheck = requireOk(FluidMechanicsEngine.hagenPoiseuilleFlowRate(0.5 * d, l, pipeLam.pressureDropPa, mu))
    assertEquals(qLam, qCheck, 1e-11)
    // Centerline speed is 2x mean speed; wall speed is 0
    assertEquals(2.0 * pipeLam.meanVelocityMPerS, requireOk(FluidMechanicsEngine.poiseuilleVelocityAtRadius(pipeLam.meanVelocityMPerS, 0.5 * d, 0.0)), 1e-12)
    assertEquals(0.0, requireOk(FluidMechanicsEngine.poiseuilleVelocityAtRadius(pipeLam.meanVelocityMPerS, 0.5 * d, 0.5 * d)), 1e-12)

    // Turbulent Colebrook–White matches Haaland/Swamee–Jain closely
    val (_, fCole) = requireOk(FluidMechanicsEngine.darcyFrictionFactor(1e5, 0.001, FrictionFactorModel.COLEBROOK_WHITE))
    val (_, fSj) = requireOk(FluidMechanicsEngine.darcyFrictionFactor(1e5, 0.001, FrictionFactorModel.SWAMEE_JAIN))
    val (_, fHaa) = requireOk(FluidMechanicsEngine.darcyFrictionFactor(1e5, 0.001, FrictionFactorModel.HAALAND))
    assertEquals(fCole, fSj, 5e-4)
    assertEquals(fCole, fHaa, 5e-4)

    // Parallel pipe network conservation: sum(Q_i) == Q_total & identical head loss across branches
    val b1 = PipeSegmentSpec("b1", 50.0, 0.10, 0.0001)
    val b2 = PipeSegmentSpec("b2", 80.0, 0.08, 0.0001)
    val net = requireOk(FluidMechanicsEngine.solveParallelPipeNetwork(water, listOf(b1, b2), 0.05))
    assertEquals(0.05, net.totalFlowRateM3PerS, 1e-7)
    assertEquals(net.branchResults["b1"]!!.totalHeadLossM, net.branchResults["b2"]!!.totalHeadLossM, 1e-6)
    assertTrue(net.branchFlowRatesM3PerS["b1"]!! > net.branchFlowRatesM3PerS["b2"]!!)

    // Flat-plate Blasius laminar & turbulent boundary layer
    val blLam = requireOk(FluidMechanicsEngine.flatPlateBoundaryLayer(FluidProperties.AIR_15C, 5.0, 0.5))
    assertEquals(FlowRegime.LAMINAR, blLam.regime)
    assertEquals(2.0 * blLam.localSkinFrictionCf, blLam.averageSkinFrictionCfBar, 1e-12)
    val blTurb = requireOk(FluidMechanicsEngine.flatPlateBoundaryLayer(FluidProperties.AIR_15C, 50.0, 2.0))
    assertEquals(FlowRegime.TURBULENT, blTurb.regime)

    // Stokes terminal velocity
    val vt = requireOk(FluidMechanicsEngine.stokesTerminalVelocity(2500.0, 1000.0, 1e-4, 0.01))
    val fd = requireOk(FluidMechanicsEngine.stokesDrag(0.01, 1e-4, vt))
    val netWeight = (4.0 / 3.0) * PI * 1e-12 * (2500.0 - 1000.0) * FluidConstants.G0
    assertEquals(netWeight, fd, 1e-12)
  }

  @Test
  fun fluids_compressibleNormalShockOpenChannelAndInvalidInputs() {
    // Isentropic Mach 2.0 (air, γ=1.4): T/T0 = 1/1.8 ≈ 0.5556, P/P0 ≈ 0.1278
    val iso = requireOk(FluidMechanicsEngine.isentropicFlow(2.0, gamma = 1.4, stagnationTempK = 300.0))
    assertEquals(1.0 / 1.8, iso.tOverT0, 1e-12)
    assertEquals(0.1278045, iso.pOverP0, 1e-6)

    // Normal shock Mach 2.0 (air, γ=1.4): M2 ≈ 0.57735, P2/P1 = 4.5, P02/P01 ≈ 0.72087
    val shock = requireOk(FluidMechanicsEngine.normalShock(2.0, gamma = 1.4))
    assertEquals(0.57735, shock.m2, 1e-4)
    assertEquals(4.5, shock.p2OverP1, 1e-10)
    assertEquals(0.72087, shock.p02OverP01, 1e-4)
    assertTrue(shock.p02OverP01 < 1.0) // Second law: total pressure decreases

    // Hydraulic jump: supercritical Fr1 > 1 transitions to subcritical Fr2 < 1 with positive head loss
    val jump = requireOk(FluidMechanicsEngine.hydraulicJumpRectangular(0.5, 6.0))
    assertTrue(jump.froude1 > 1.0 && jump.froude2 < 1.0 && jump.sequentDepth2M > 0.5 && jump.headLossM > 0.0)
    assertErr(FluidMechanicsEngine.hydraulicJumpRectangular(2.0, 1.0)) // Subcritical rejected

    // Cavitation & Manning
    assertTrue(requireOk(FluidMechanicsEngine.cavitationNumber(100_000.0, 2339.0, 998.2, 10.0)) > 0.0)
    assertTrue(requireOk(FluidMechanicsEngine.manningFlowRate(0.013, 4.0, 1.0, 0.001)) > 0.0)

    // Assumption & invalid-input checks
    assertErr(FluidMechanicsEngine.darcyFrictionFactor(10_000.0, 0.0, FrictionFactorModel.POISEUILLE_EXACT))
    assertErr(FluidMechanicsEngine.analyzePipeFlow(FluidProperties("Inviscid", 1000.0, 0.0), PipeSegmentSpec("p", 1.0, 0.1), 0.01))
    assertErr(FluidMechanicsEngine.pitotStaticSpeed(1000.0, 90_000.0, 100_000.0))
    assertErr(FluidMechanicsEngine.normalShock(0.8))
    assertErr(FluidMechanicsEngine.linearlyAcceleratingFluidSlope(1.0, -FluidConstants.G0))
  }

  @Test
  fun potentialFlow_elementarySuperpositionCylinderMagnusAndStreamline() {
    val uInf = 10.0
    val radius = 1.0
    val gammaCw = 4.0 * PI * 5.0 // CCW = -gammaCw
    val cyl = requireOk(PotentialFlowAndCfdEngine.cylinderFlow(radius, uInf, circulationCcwM2PerS = -gammaCw))

    // Cylinder surface r = R is a constant streamline (ψ ≈ const) when Γ = 0
    val cylNoCirc = requireOk(PotentialFlowAndCfdEngine.cylinderFlow(radius, uInf, 0.0))
    val psi0 = requireOk(cylNoCirc.evaluate(Vec2(radius, 0.0))).streamFunctionPsi
    val psiTop = requireOk(cylNoCirc.evaluate(Vec2(0.0, radius))).streamFunctionPsi
    assertEquals(psi0, psiTop, 1e-10)
    // Peak speed on top of cylinder = 2 U_∞
    assertEquals(2.0 * uInf, requireOk(cylNoCirc.evaluate(Vec2(0.0, radius))).speedMPerS, 1e-10)

    // Stagnation points have ~0 velocity
    val stags = requireOk(PotentialFlowAndCfdEngine.cylinderStagnationPoints(radius, uInf, -gammaCw))
    assertEquals(2, stags.size)
    for (p in stags) {
      assertEquals(0.0, requireOk(cyl.evaluate(p)).speedMPerS, 1e-9)
    }

    // Circulation contour integral equals exact Γ (CCW)
    val gammaInt = requireOk(PotentialFlowAndCfdEngine.circulationAroundCircle(cyl, Vec2(0.0, 0.0), 2.5))
    assertEquals(-gammaCw, gammaInt, 1e-4)

    // Potential flow is irrotational outside singularities (ω_z ≈ 0)
    val vort = requireOk(PotentialFlowAndCfdEngine.estimateVorticityZ(cyl, Vec2(2.0, 1.5)))
    assertEquals(0.0, vort, 1e-6)

    // Singularity at vortex core returns explicit Err
    val singRes = cyl.evaluate(Vec2(0.0, 0.0))
    assertTrue(singRes is FluidResult.Err && singRes.failure is FluidFailure.SingularityEncountered)

    // Kutta–Joukowski / Magnus lift & drag
    assertEquals(1.225 * uInf * gammaCw, requireOk(PotentialFlowAndCfdEngine.kuttaJoukowskiLiftPerUnitDepth(1.225, uInf, gammaCw)), 1e-9)
    val ld = requireOk(PotentialFlowAndCfdEngine.liftAndDrag(1.225, 30.0, 10.0, 0.8, 0.04))
    assertEquals(20.0, ld.liftToDragRatio!!, 1e-9)

    // Streamline tracer avoids cylinder interior
    val line = requireOk(PotentialFlowAndCfdEngine.traceStreamline(cylNoCirc, Vec2(-4.0, 0.4), tEnd = 0.8))
    assertTrue(line.size > 5)
    assertTrue("Streamline must stay outside cylinder", line.all { hypotPoint(it) >= radius - 1e-2 })
  }

  @Test
  fun cfd_laplacePotentialAnalyticalMatchAndLidDrivenCavityBenchmark() {
    // 1. 2D Laplace potential flow: manufactured stagnation/corner flow φ(x, y) = 0.5 * (x² - y²)
    val gridLap = Grid2D(nx = 21, ny = 21, dx = 0.05, dy = 0.05)
    val phiExact = { x: Double, y: Double -> 0.5 * (x * x - y * y) }
    val bc = BoundarySpec2D(
      left = BoundaryCondition2D.Dirichlet(phiExact),
      right = BoundaryCondition2D.Dirichlet(phiExact),
      bottom = BoundaryCondition2D.Dirichlet(phiExact),
      top = BoundaryCondition2D.Dirichlet(phiExact),
    )
    val lapSol = requireOk(PotentialFlowAndCfdEngine.solvePotentialLaplace2D(gridLap, bc))
    var maxPhiErr = 0.0
    for (iy in 0 until gridLap.ny) {
      for (ix in 0 until gridLap.nx) {
        maxPhiErr = maxOf(maxPhiErr, abs(lapSol.scalarAt(ix, iy) - phiExact(gridLap.xAt(ix), gridLap.yAt(iy))))
      }
    }
    assertTrue("Laplace corner-flow error too large: $maxPhiErr", maxPhiErr < 1e-8)
    assertTrue("Discrete divergence should be tiny: ${lapSol.maxInteriorDivergence}", lapSol.maxInteriorDivergence < 1e-6)
    assertTrue("Discrete vorticity should be tiny: ${lapSol.maxInteriorVorticity}", lapSol.maxInteriorVorticity < 1e-6)

    // 2. 2D incompressible viscous Navier–Stokes lid-driven cavity (Re = 20 on 17x17 grid)
    val cavCfg = LidDrivenCavityConfig(
      grid = Grid2D(nx = 17, ny = 17, dx = 1.0 / 16.0, dy = 1.0 / 16.0),
      lidVelocityMPerS = 1.0,
      densityKgM3 = 1.0,
      dynamicViscosityPaS = 0.05, // Re = 20
      maxTimeSteps = 4_000,
      steadyTolDeltaOmega = 5e-4,
      stabilitySafetyFactor = 0.45,
      computePressureField = true,
    )
    val cav = requireOk(PotentialFlowAndCfdEngine.solveLidDrivenCavity2D(cavCfg))
    assertEquals(20.0, cav.reynoldsNumber, 1e-9)
    assertTrue("Cavity solver should converge (last Δω=${cav.maxAbsDeltaOmega})", cav.converged)
    assertTrue("Primary clockwise vortex requires ψ_min < 0, got ${cav.minStreamFunction}", cav.minStreamFunction < -0.05)
    assertTrue("Vortex center should lie inside upper half of cavity: ${cav.primaryVortexCenter}", cav.primaryVortexCenter.y > 0.5)
    assertEquals("Net wall mass flux must vanish", 0.0, cav.netBoundaryMassFlux, 1e-12)
    assertTrue("Interior discrete divergence must be small: ${cav.maxAbsDivergence}", cav.maxAbsDivergence < 1e-8)
    assertTrue("CFL bounded", cav.finalCourantNumber <= 1.0)
    assertTrue("Diffusion stability number bounded", cav.finalDiffusionNumber <= 0.5)
    assertNotNull("Pressure recovery field should be present", cav.copyPressure())
    assertTrue("Lid velocity boundary condition preserved", cav.uAt(8, 16) == 1.0)
    assertTrue("Bottom wall no-slip preserved", cav.uAt(8, 0) == 0.0 && cav.vAt(8, 0) == 0.0)
  }

  private fun hypotPoint(p: Vec2): Double = sqrt(p.x * p.x + p.y * p.y)
}
