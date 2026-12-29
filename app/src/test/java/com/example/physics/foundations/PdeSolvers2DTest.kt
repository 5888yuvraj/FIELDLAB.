package com.example.physics.foundations

import com.example.physics.math.Complex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

class PdeSolvers2DTest {

  @Test
  fun poisson2D_dirichletAnalyticalAndSecondOrderRefinement() {
    // Exact: u(x, y) = sin(pi x) sin(pi y), -laplacian(u) = 2 pi^2 sin(pi x) sin(pi y)
    val exact: (Double, Double) -> Double = { x, y -> sin(PI * x) * sin(PI * y) }
    val source: (Double, Double) -> Double = { x, y -> 2.0 * PI * PI * sin(PI * x) * sin(PI * y) }
    val bc = BoundarySpec2D.allDirichlet(0.0)

    fun maxErr(n: Int): Double {
      val h = 1.0 / (n - 1)
      val grid = Grid2D(n, n, h, h)
      val sol = (Poisson2DSolver.solve(grid, bc, source) as SparseResult.Ok).value
      var m = 0.0
      for (iy in 0 until n) {
        for (ix in 0 until n) {
          m = maxOf(m, abs(sol.valueAt(ix, iy) - exact(grid.xAt(ix), grid.yAt(iy))))
        }
      }
      assertTrue(sol.solveResult.converged)
      return m
    }

    val eCoarse = maxErr(17) // h = 1/16
    val eFine = maxErr(33)   // h = 1/32
    val ratio = eCoarse / eFine
    // Second-order O(h^2): halving h reduces error by ~4x
    assertTrue("Expected ~4x error reduction, got ratio=$ratio ($eCoarse -> $eFine)", ratio in 3.7..4.3)
    assertTrue("Fine grid error $eFine should be < 2e-3", eFine < 2e-3)
  }

  @Test
  fun laplace2D_exactHarmonicAndPureNeumannCompatibilityAndGauge() {
    // Exact harmonic function: u(x, y) = x^2 - y^2
    val grid = Grid2D(21, 21, 0.05, 0.05)
    val exact: (Double, Double) -> Double = { x, y -> x * x - y * y }
    val dirBc = BoundarySpec2D(
      left = BoundaryCondition2D.Dirichlet(exact),
      right = BoundaryCondition2D.Dirichlet(exact),
      bottom = BoundaryCondition2D.Dirichlet(exact),
      top = BoundaryCondition2D.Dirichlet(exact),
    )
    val lapSol = (Poisson2DSolver.solveLaplace(grid, dirBc) as SparseResult.Ok).value
    for (iy in 0 until grid.ny) {
      for (ix in 0 until grid.nx) {
        // 5-point stencil is exact on quadratic harmonic polynomials!
        assertEquals(exact(grid.xAt(ix), grid.yAt(iy)), lapSol.valueAt(ix, iy), 1e-9)
      }
    }

    // Compatible pure-Neumann: u(x, y) = cos(pi x) cos(pi y), du/dn = 0 on all walls,
    // -laplacian(u) = 2 pi^2 cos(pi x) cos(pi y) (integrates to 0!)
    val nGrid = Grid2D(25, 25, 1.0 / 24.0, 1.0 / 24.0)
    val nExact: (Double, Double) -> Double = { x, y -> cos(PI * x) * cos(PI * y) }
    val nSource: (Double, Double) -> Double = { x, y -> 2.0 * PI * PI * cos(PI * x) * cos(PI * y) }
    val nSol = (Poisson2DSolver.solve(
      nGrid, BoundarySpec2D.allInsulatedNeumann(), nSource,
      gaugeMode = NeumannGaugeMode.ZERO_MEAN,
    ) as SparseResult.Ok).value
    assertTrue(nSol.isPureNeumann)
    assertTrue("Compatibility residual too large: ${nSol.compatibilityResidual}", nSol.compatibilityResidual < 1e-12)
    assertEquals(0.0, nSol.discreteMean, 1e-12)
    var maxNErr = 0.0
    for (iy in 0 until nGrid.ny) {
      for (ix in 0 until nGrid.nx) {
        maxNErr = maxOf(maxNErr, abs(nSol.valueAt(ix, iy) - nExact(nGrid.xAt(ix), nGrid.yAt(iy))))
      }
    }
    assertTrue("Pure-Neumann cosine error $maxNErr too large", maxNErr < 2e-3)

    // Incompatible pure-Neumann (positive constant source with insulated walls) MUST be rejected
    val incompat = Poisson2DSolver.solve(nGrid, BoundarySpec2D.allInsulatedNeumann(), { _, _ -> 1.0 })
    assertTrue(incompat is SparseResult.Err && incompat.failure is SparseFailure.IncompatibleBoundary)
  }

  @Test
  fun heat2D_analyticalDecayAndInsulatedConservation() {
    // Mode (1,1) decay with zero Dirichlet walls: u(x,y,t) = exp(-2 pi^2 alpha t) sin(pi x) sin(pi y)
    val n = 25
    val h = 1.0 / (n - 1)
    val grid = Grid2D(n, n, h, h)
    val alpha = 0.1
    val dt = 0.005
    val steps = 40 // T = 0.2
    val tFinal = steps * dt
    val sol = (Heat2DSolver.solve(
      grid = grid,
      diffusivity = alpha,
      boundaries = BoundarySpec2D.allDirichlet(0.0),
      initialCondition = { x, y -> sin(PI * x) * sin(PI * y) },
      dt = dt,
      steps = steps,
    ) as SparseResult.Ok).value

    assertTrue(sol.monotoneGuaranteed) // rx = ry = 0.1*0.005/(1/24)^2 = 0.288 -> rx+ry = 0.576 <= 1
    assertTrue(sol.minValue >= -1e-12)
    assertTrue(sol.maxValue <= 1.0 + 1e-12)

    val decay = exp(-2.0 * PI * PI * alpha * tFinal)
    var maxErr = 0.0
    for (iy in 0 until n) {
      for (ix in 0 until n) {
        val exact = decay * sin(PI * grid.xAt(ix)) * sin(PI * grid.yAt(iy))
        maxErr = maxOf(maxErr, abs(sol.valueAt(ix, iy) - exact))
      }
    }
    assertTrue("Heat 2D decay error $maxErr too large", maxErr < 1e-3)

    // Insulated Neumann walls conserve total thermal content ∫ u dA exactly
    val insSol = (Heat2DSolver.solve(
      grid = grid,
      diffusivity = alpha,
      boundaries = BoundarySpec2D.allInsulatedNeumann(),
      initialCondition = { x, y -> 1.0 + 0.5 * cos(PI * x) * cos(PI * y) },
      dt = 0.02,
      steps = 25,
    ) as SparseResult.Ok).value
    val relDrift = abs(insSol.finalThermalContent - insSol.initialThermalContent) / insSol.initialThermalContent
    assertTrue("Insulated heat content drift $relDrift too large", relDrift < 1e-10)
    // Non-homogeneous Dirichlet steady-state sanity (alpha must scale boundary fluxRhs correctly!)
    val hotSol = (Heat2DSolver.solve(
      grid = Grid2D(11, 11, 0.1, 0.1),
      diffusivity = 0.25,
      boundaries = BoundarySpec2D.allDirichlet(100.0),
      initialCondition = { _, _ -> 100.0 },
      dt = 0.05,
      steps = 10,
    ) as SparseResult.Ok).value
    assertEquals(100.0, hotSol.minValue, 1e-9)
    assertEquals(100.0, hotSol.maxValue, 1e-9)
  }

  @Test
  fun schrodinger2D_normConservationAndEigenstateEvolution() {
    // 2D infinite square well [0, 1] x [0, 1] in natural units (hbar = 1, m = 1)
    // Ground state: ψ(x, y, t) = 2 sin(πx) sin(πy) exp(-i π^2 t) with E_11 = π^2
    val n = 21
    val h = 1.0 / (n - 1)
    val grid = Grid2D(n, n, h, h)
    val psi0: (Double, Double) -> Complex = { x, y -> Complex(2.0 * sin(PI * x) * sin(PI * y), 0.0) }
    val dt = 0.01
    val steps = 20 // T = 0.2
    val sol = (Schrodinger2DSolver.solve(
      grid = grid,
      mass = 1.0,
      potential = { _, _ -> 0.0 },
      initialPsi = psi0,
      dt = dt,
      steps = steps,
      hbar = 1.0,
    ) as SparseResult.Ok).value

    assertTrue("Expected unitary evolution within tol, maxDrift=${sol.maxNormDrift}", sol.isUnitaryWithinTolerance)
    assertTrue("Norm drift ${sol.maxNormDrift} too large", sol.maxNormDrift < 1e-9)
    // Energy conserved
    assertEquals(sol.initialExpectedEnergy, sol.finalExpectedEnergy, 1e-9)
    // Discrete ground-state energy close to analytical π^2 ≈ 9.8696
    assertEquals(PI * PI, sol.initialExpectedEnergy, 0.05)

    // Probability density |ψ|^2 stays nearly stationary (up to O(dt^2, h^2))
    val maxProbErr = run {
      var m = 0.0
      for (iy in 0 until n) {
        for (ix in 0 until n) {
          val p0 = (2.0 * sin(PI * grid.xAt(ix)) * sin(PI * grid.yAt(iy))).let { it * it }
          m = maxOf(m, abs(sol.probabilityDensityAt(ix, iy) - p0))
        }
      }
      m
    }
    assertTrue("Stationary ground-state density error $maxProbErr too large", maxProbErr < 1e-3)

    // Non-stationary Gaussian wavepacket also conserves norm strictly in SI-scale units (m_e, hbar)
    val nm = 1e-9
    val siGrid = Grid2D(17, 17, 0.5 * nm, 0.5 * nm)
    val xC = 4.0 * nm
    val yC = 4.0 * nm
    val sigma = 1.0 * nm
    val wpSol = (Schrodinger2DSolver.solve(
      grid = siGrid,
      mass = PhysicalConstants.ELECTRON_MASS_KG,
      potential = { _, _ -> 0.0 },
      initialPsi = { x, y ->
        val r2 = (x - xC) * (x - xC) + (y - yC) * (y - yC)
        Complex.fromPolar(exp(-r2 / (2.0 * sigma * sigma)), 2.0e9 * (x - xC))
      },
      dt = 1e-16,
      steps = 10,
    ) as SparseResult.Ok).value
    assertTrue(wpSol.isUnitaryWithinTolerance)
    assertTrue("SI wavepacket norm drift ${wpSol.maxNormDrift} too large", wpSol.maxNormDrift < 1e-9)
  }

  @Test
  fun maxwellFdtd2D_cavityPropagationCflRejectionAndStability() {
    // Vacuum square PEC cavity [0, 1m] x [0, 1m], fundamental TM_110 mode:
    // Ez(x, y, 0) = sin(pi x) sin(pi y), H(0) = 0 -> oscillates at ω = c * pi * sqrt(2)
    val n = 25
    val h = 1.0 / (n - 1)
    val grid = Grid2D(n, n, h, h)
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val cflDt = MaxwellFdtd2DSolver.cflLimitDt(grid, c)
    assertEquals(1.0 / (c * hypot(1.0 / h, 1.0 / h)), cflDt, 1e-18)

    // Exceeding CFL must be rejected by default
    val rejected = MaxwellFdtd2DSolver.simulate(grid, dt = 1.05 * cflDt, steps = 5)
    assertTrue(rejected is SparseResult.Err && rejected.failure is SparseFailure.InvalidInput)

    // Run at half CFL for roughly one half-period of TM_110 mode
    val omega = c * PI * sqrt(2.0)
    val dt = 0.5 * cflDt
    val halfPeriod = PI / omega
    val steps = (halfPeriod / dt).toInt()
    val sol = (MaxwellFdtd2DSolver.simulate(
      grid = grid,
      dt = dt,
      steps = steps,
      initialEz = { x, y -> sin(PI * x) * sin(PI * y) },
    ) as SparseResult.Ok).value

    assertTrue(sol.cflSatisfied)
    assertTrue(sol.stable)
    assertTrue(sol.courantNumber < 0.51)

    // PEC walls remain strictly zero
    for (i in 0 until n) {
      assertEquals(0.0, sol.ezAt(i, 0), 0.0)
      assertEquals(0.0, sol.ezAt(i, n - 1), 0.0)
      assertEquals(0.0, sol.ezAt(0, i), 0.0)
      assertEquals(0.0, sol.ezAt(n - 1, i), 0.0)
    }

    // Center node Ez tracks cos(omega * t) accurately
    val mid = n / 2
    val expectedCenter = cos(omega * sol.finalTime)
    assertEquals(expectedCenter, sol.ezAt(mid, mid), 0.05)

    // Energy remains bounded and close to initial energy (0.5 * eps0 * 0.25)
    val e0 = 0.5 * PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * 0.25
    val hist = sol.peakEnergyHistory
    val maxEnergyRatio = hist.maxOf { abs(it - e0) / e0 }
    assertTrue("Cavity EM energy variation $maxEnergyRatio too large", maxEnergyRatio < 0.05)

    // Running with allowUnstableDt=true flags CFL violation clearly
    val unstableFlag = (MaxwellFdtd2DSolver.simulate(
      grid = grid,
      dt = 1.5 * cflDt,
      steps = 30,
      initialEz = { x, y -> sin(PI * x) * sin(PI * y) },
      allowUnstableDt = true,
    ) as SparseResult.Ok).value
    assertFalse(unstableFlag.cflSatisfied)
    assertTrue(unstableFlag.courantNumber > 1.49)
  }
}
