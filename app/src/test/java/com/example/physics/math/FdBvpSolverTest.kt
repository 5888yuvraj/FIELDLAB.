package com.example.physics.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

class FdBvpSolverTest {

  private fun maxAbsError(solution: FdBvpSolution, exact: (Double) -> Double): Double {
    var err = 0.0
    for (i in 0 until solution.nodeCount) {
      val e = abs(solution.yAt(i) - exact(solution.xAt(i)))
      if (e > err) err = e
    }
    return err
  }

  private fun requireOk(result: FdBvpResult): FdBvpSolution {
    assertTrue("Expected Ok, got $result", result is FdBvpResult.Ok)
    return (result as FdBvpResult.Ok).solution
  }

  @Test
  fun dirichletDirichletLinear_secondOrderGridRefinement() {
    // y'' = -pi^2 * sin(pi * x), y(0) = 0, y(1) = 0 -> y(x) = sin(pi * x)
    val counts = intArrayOf(21, 41, 81, 161)
    val errors = DoubleArray(counts.size)
    for (k in counts.indices) {
      val sol = requireOk(
        FdBvpSolver.solve(
          FdBvpProblem.Linear(
            grid = FdGrid.Uniform(0.0, 1.0, counts[k]),
            leftBc = FdBoundaryCondition.Dirichlet(0.0),
            rightBc = FdBoundaryCondition.Dirichlet(0.0),
            p = { 0.0 },
            q = { 0.0 },
            rhs = { x -> -PI * PI * sin(PI * x) },
          ),
        ),
      )
      assertEquals(FdLinearSolveMode.TRIDIAGONAL_PIVOTED, sol.diagnostics.linearSolveMode)
      assertEquals(0, sol.diagnostics.newtonIterations)
      assertNull(sol.diagnostics.conditionEstimate)
      assertTrue(sol.diagnostics.residualInfNorm < 1e-10)
      errors[k] = maxAbsError(sol) { x -> sin(PI * x) }
    }
    // Check observed convergence order between consecutive doublings approaches 2.0.
    val slope = ln(errors[1] / errors[3]) / ln(4.0)
    assertTrue("Expected ~2nd-order convergence, got slope=$slope (errors=${errors.contentToString()})", slope in 1.95..2.05)
    assertTrue("Expected fine-grid error < 1e-4, got ${errors.last()}", errors.last() < 1e-4)
  }

  @Test
  fun mixedNeumannDirichletAndRobinRobin_andDenseN3() {
    // Mixed Neumann-Dirichlet: y'' + y = 0 -> y'' = -y, y'(0) = 1, y(1) = sin(1) -> y(x) = sin(x)
    // (Note: [0, pi/2] would be resonant due to homogeneous mode cos(x).)
    val mixed = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = FdGrid.Uniform(0.0, 1.0, 101),
          leftBc = FdBoundaryCondition.Neumann(1.0),
          rightBc = FdBoundaryCondition.Dirichlet(sin(1.0)),
          p = { 0.0 },
          q = { -1.0 },
          rhs = { 0.0 },
        ),
      ),
    )
    val mixedErr = maxAbsError(mixed) { x -> sin(x) }
    assertTrue("Expected mixed error < 1e-4, got $mixedErr", mixedErr < 1e-4)
    assertEquals(1.0, mixed.yPrimeAt(0), 1e-10)

    // Robin-Robin: y'' = y, exact y(x) = exp(x) on [0, 1]
    // Left: 2*y(0) - y'(0) = 1; Right: y(1) + 3*y'(1) = 4*e
    val robin = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = FdGrid.Uniform(0.0, 1.0, 101),
          leftBc = FdBoundaryCondition.Robin(2.0, -1.0, 1.0),
          rightBc = FdBoundaryCondition.Robin(1.0, 3.0, 4.0 * exp(1.0)),
          p = { 0.0 },
          q = { 1.0 },
          rhs = { 0.0 },
        ),
      ),
    )
    val robinErr = maxAbsError(robin) { x -> exp(x) }
    assertTrue("Expected robin error < 1e-4, got $robinErr", robinErr < 1e-4)

    // N = 3 forces DENSE_LU route and populates conditionEstimate.
    val n3 = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = FdGrid.Uniform(0.0, 1.0, 3),
          leftBc = FdBoundaryCondition.Dirichlet(0.0),
          rightBc = FdBoundaryCondition.Dirichlet(1.0),
          p = { 0.0 },
          q = { 0.0 },
          rhs = { 0.0 },
        ),
      ),
    )
    assertEquals(FdLinearSolveMode.DENSE_LU, n3.diagnostics.linearSolveMode)
    assertNotNull(n3.diagnostics.conditionEstimate)
    assertEquals(0.5, n3.yAt(1), 1e-14)
  }

  @Test
  fun exactQuadraticRecovery_atBothBoundaries() {
    // y(x) = 3*x^2 - 2*x + 5, y'(x) = 6*x - 2, y''(x) = 6 on [0, 2]
    val exact: (Double) -> Double = { x -> 3.0 * x * x - 2.0 * x + 5.0 }
    val exactPrime: (Double) -> Double = { x -> 6.0 * x - 2.0 }
    val sol = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = FdGrid.Uniform(0.0, 2.0, 21),
          leftBc = FdBoundaryCondition.Robin(1.0, 2.0, exact(0.0) + 2.0 * exactPrime(0.0)),
          rightBc = FdBoundaryCondition.Robin(2.0, -1.0, 2.0 * exact(2.0) - exactPrime(2.0)),
          p = { 0.0 },
          q = { 0.0 },
          rhs = { 6.0 },
        ),
      ),
    )
    assertTrue("Quadratic recovery error too large: ${maxAbsError(sol, exact)}", maxAbsError(sol, exact) < 1e-11)
    assertEquals(exactPrime(0.0), sol.yPrimeAt(0), 1e-11)
    assertEquals(exactPrime(2.0), sol.yPrimeAt(sol.nodeCount - 1), 1e-11)
  }

  @Test
  fun nonuniformRightBoundary_unequalSpacings_catchesDenominatorBug() {
    // Unequal right-end spacings: hL = 1.5 - 1.0 = 0.5, hR = 2.5 - 1.5 = 1.0 (hL != hR).
    // Previous buggy denominator (hL*hS) fails even on y(x) = 1.
    val nodes = doubleArrayOf(0.0, 0.25, 0.6, 1.0, 1.5, 2.5)
    val grid = FdGrid.Custom(nodes)

    // Constant y(x) = 7 -> y'' = 0, y(0) = 7, y'(2.5) = 0 (also catches wR2 immediately).
    val constSol = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = grid,
          leftBc = FdBoundaryCondition.Dirichlet(7.0),
          rightBc = FdBoundaryCondition.Neumann(0.0),
          p = { 0.0 },
          q = { 0.0 },
          rhs = { 0.0 },
        ),
      ),
    )
    assertTrue(maxAbsError(constSol) { 7.0 } < 1e-12)
    assertEquals(0.0, constSol.yPrimeAt(constSol.nodeCount - 1), 1e-12)

    // Quadratic y(x) = 2*x^2 - 3*x + 4 -> right Robin BC 3*y(2.5) + 2*y'(2.5).
    val quad: (Double) -> Double = { x -> 2.0 * x * x - 3.0 * x + 4.0 }
    val quadPrime: (Double) -> Double = { x -> 4.0 * x - 3.0 }
    val rightRhs = 3.0 * quad(2.5) + 2.0 * quadPrime(2.5)
    val quadSol = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = grid,
          leftBc = FdBoundaryCondition.Dirichlet(quad(0.0)),
          rightBc = FdBoundaryCondition.Robin(3.0, 2.0, rightRhs),
          p = { 0.0 },
          q = { 0.0 },
          rhs = { 4.0 },
        ),
      ),
    )
    assertTrue("Nonuniform right-BC quadratic error: ${maxAbsError(quadSol, quad)}", maxAbsError(quadSol, quad) < 1e-11)
    assertEquals(quadPrime(2.5), quadSol.yPrimeAt(quadSol.nodeCount - 1), 1e-11)

    // Verify custom grid defensive copy.
    val original = doubleArrayOf(0.0, 0.5, 1.0)
    val customGrid = FdGrid.Custom(original)
    original[1] = 999.0
    assertEquals(0.5, customGrid.nodeAt(1), 0.0)
  }

  @Test
  fun nonuniformInteriorStencilsAndGridValidation() {
    // Smooth stretched grid x_i = t_i^2 on [0, 1] solving y'' = exp(x), y(0) = 1, y(1) = e.
    val n = 61
    val nodes = DoubleArray(n) { i ->
      val t = i.toDouble() / (n - 1).toDouble()
      t * t
    }
    val sol = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = FdGrid.Custom(nodes),
          leftBc = FdBoundaryCondition.Dirichlet(1.0),
          rightBc = FdBoundaryCondition.Dirichlet(exp(1.0)),
          p = { 0.0 },
          q = { 0.0 },
          rhs = { x -> exp(x) },
        ),
      ),
    )
    assertTrue(maxAbsError(sol) { x -> exp(x) } < 1e-3)
    assertTrue(sol.diagnostics.maxSpacingRatio > 10.0)

    // Defensive copy of returned arrays.
    val yCopy = sol.copyY()
    val saved = sol.yAt(1)
    yCopy[1] = -9999.0
    assertEquals(saved, sol.yAt(1), 0.0)

    // Unsorted / duplicate / non-finite / too-small grids rejected.
    val unsorted = FdBvpSolver.solve(
      FdBvpProblem.Linear(
        grid = FdGrid.Custom(doubleArrayOf(0.0, 0.6, 0.4, 1.0)),
        leftBc = FdBoundaryCondition.Dirichlet(0.0),
        rightBc = FdBoundaryCondition.Dirichlet(0.0),
        p = { 0.0 }, q = { 0.0 }, rhs = { 0.0 },
      ),
    )
    assertTrue(unsorted is FdBvpResult.Err && unsorted.failure is FdBvpFailure.InvalidGrid)

    val tooSmall = FdBvpSolver.solve(
      FdBvpProblem.Linear(
        grid = FdGrid.Uniform(0.0, 1.0, 2),
        leftBc = FdBoundaryCondition.Dirichlet(0.0),
        rightBc = FdBoundaryCondition.Dirichlet(0.0),
        p = { 0.0 }, q = { 0.0 }, rhs = { 0.0 },
      ),
    )
    assertTrue(tooSmall is FdBvpResult.Err && tooSmall.failure is FdBvpFailure.InvalidGrid)

    // Extreme stretching ratio triggers warning on valid custom grid.
    val stretched = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = FdGrid.Custom(doubleArrayOf(0.0, 1e-7, 1.0, 2.0)),
          leftBc = FdBoundaryCondition.Dirichlet(0.0),
          rightBc = FdBoundaryCondition.Dirichlet(2.0),
          p = { 0.0 }, q = { 0.0 }, rhs = { 0.0 },
        ),
      ),
    )
    assertTrue(FdBvpWarning.EXTREME_GRID_STRETCHING in stretched.diagnostics.warnings)

    // Unsafe grid spacing (underflowed product hL * hR == 0.0).
    val unsafe = FdBvpSolver.solve(
      FdBvpProblem.Linear(
        grid = FdGrid.Custom(doubleArrayOf(0.0, 1e-200, 2e-200, 3e-200)),
        leftBc = FdBoundaryCondition.Dirichlet(0.0),
        rightBc = FdBoundaryCondition.Dirichlet(1.0),
        p = { 0.0 }, q = { 0.0 }, rhs = { 0.0 },
      ),
    )
    assertTrue(unsafe is FdBvpResult.Err && unsafe.failure is FdBvpFailure.UnsafeGridSpacing)
  }

  @Test
  fun nonlinearNewton_analyticAndFiniteDifferencePartials() {
    // y'' = 2 * y^3, y(0) = 1, y(1) = 0.5 -> exact y(x) = 1 / (1 + x)
    val exact: (Double) -> Double = { x -> 1.0 / (1.0 + x) }

    val analytic = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Nonlinear(
          grid = FdGrid.Uniform(0.0, 1.0, 101),
          leftBc = FdBoundaryCondition.Dirichlet(1.0),
          rightBc = FdBoundaryCondition.Dirichlet(0.5),
          f = { _, y, _ -> 2.0 * y * y * y },
          dfDy = { _, y, _ -> 6.0 * y * y },
          dfDyPrime = { _, _, _ -> 0.0 },
        ),
      ),
    )
    val fd = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Nonlinear(
          grid = FdGrid.Uniform(0.0, 1.0, 101),
          leftBc = FdBoundaryCondition.Dirichlet(1.0),
          rightBc = FdBoundaryCondition.Dirichlet(0.5),
          f = { _, y, _ -> 2.0 * y * y * y },
        ),
      ),
    )
    assertTrue(maxAbsError(analytic, exact) < 1e-4)
    assertTrue(maxAbsError(fd, exact) < 1e-4)
    assertTrue(analytic.diagnostics.newtonIterations in 1..10)
    assertTrue(fd.diagnostics.newtonIterations in 1..10)
    assertTrue(analytic.diagnostics.residualInfNorm <= 1e-8)
    assertTrue(fd.diagnostics.residualInfNorm <= 1e-8)
    // Analytic and FD solutions match tightly.
    var diff = 0.0
    for (i in 0 until analytic.nodeCount) diff = max(diff, abs(analytic.yAt(i) - fd.yAt(i)))
    assertTrue("Analytic vs FD mismatch: $diff", diff < 1e-9)
  }

  @Test
  fun growingMode_remainsStableAndAccurate() {
    // y'' = lambda^2 * y with lambda = 20, decaying mode y(x) = exp(-20 * x)
    val lambda = 20.0
    val sol = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = FdGrid.Uniform(0.0, 1.0, 201),
          leftBc = FdBoundaryCondition.Dirichlet(1.0),
          rightBc = FdBoundaryCondition.Dirichlet(exp(-lambda)),
          p = { 0.0 },
          q = { lambda * lambda },
          rhs = { 0.0 },
        ),
      ),
    )
    assertTrue("Growing-mode error too large: ${maxAbsError(sol) { x -> exp(-lambda * x) }}", maxAbsError(sol) { x -> exp(-lambda * x) } < 1e-3)
  }

  @Test
  fun convectionDominated_warnsAndReportsCellPeclet() {
    // y'' - 200 * y' = 0 on [0, 1], N = 21 (h = 0.05) -> Pe = 0.5 * 200 * 0.05 = 5.0 > 1.0.
    val sol = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = FdGrid.Uniform(0.0, 1.0, 21),
          leftBc = FdBoundaryCondition.Dirichlet(0.0),
          rightBc = FdBoundaryCondition.Dirichlet(1.0),
          p = { 200.0 },
          q = { 0.0 },
          rhs = { 0.0 },
        ),
      ),
    )
    assertTrue(FdBvpWarning.CONVECTION_DOMINATED in sol.diagnostics.warnings)
    assertEquals(5.0, sol.diagnostics.maxCellPeclet, 1e-12)
  }

  @Test
  fun boundaryElimination_noSwapAndBothSwapMatchDenseLu() {
    // Case A (no swap on both ends): p = 0, q = 1 on N = 21 (h = 0.05).
    val noSwapProblem = FdBvpProblem.Linear(
      grid = FdGrid.Uniform(0.0, 1.0, 21),
      leftBc = FdBoundaryCondition.Neumann(1.0),
      rightBc = FdBoundaryCondition.Robin(1.0, 1.0, 2.0 * exp(1.0)),
      p = { 0.0 },
      q = { 1.0 },
      rhs = { 0.0 },
    )
    val noSwapTri = requireOk(FdBvpSolver.solve(noSwapProblem))
    val noSwapDense = requireOk(FdBvpSolver.solve(noSwapProblem, FdBvpConfig(preferDenseDiagnostics = true)))
    assertFalse(noSwapTri.diagnostics.leftBoundarySwapped)
    assertFalse(noSwapTri.diagnostics.rightBoundarySwapped)
    for (i in 0 until noSwapTri.nodeCount) {
      assertEquals(noSwapDense.yAt(i), noSwapTri.yAt(i), 1e-11)
    }

    // Case B (swap forced on BOTH ends simultaneously):
    // At node 1, p = +2/h makes J[1, 2] == 0 so left pair swaps.
    // At node N-2, p = -2/h makes J[N-2, N-3] == 0 so right pair swaps.
    val n = 21
    val h = 1.0 / (n - 1)
    val swapProblem = FdBvpProblem.Linear(
      grid = FdGrid.Uniform(0.0, 1.0, n),
      leftBc = FdBoundaryCondition.Robin(1.0, 1.0, 1.0),
      rightBc = FdBoundaryCondition.Robin(1.0, 1.0, 2.0),
      p = { x ->
        when {
          x < 0.075 -> 2.0 / h
          x > 0.925 -> -2.0 / h
          else -> 0.0
        }
      },
      q = { 1.0 },
      rhs = { 0.0 },
    )
    val swapTri = requireOk(FdBvpSolver.solve(swapProblem))
    val swapDense = requireOk(FdBvpSolver.solve(swapProblem, FdBvpConfig(preferDenseDiagnostics = true)))
    assertTrue("Expected left boundary swap", swapTri.diagnostics.leftBoundarySwapped)
    assertTrue("Expected right boundary swap", swapTri.diagnostics.rightBoundarySwapped)
    for (i in 0 until swapTri.nodeCount) {
      assertEquals(swapDense.yAt(i), swapTri.yAt(i), 1e-11)
    }
  }

  @Test
  fun exactSingularNeumannNeumann_andNearSingularDiscreteEigenvalue() {
    // Exact singular: y'' = 0, y'(0) = 0, y'(1) = 1 on dyadic N = 9 (h = 0.125).
    val singular = FdBvpSolver.solve(
      FdBvpProblem.Linear(
        grid = FdGrid.Uniform(0.0, 1.0, 9),
        leftBc = FdBoundaryCondition.Neumann(0.0),
        rightBc = FdBoundaryCondition.Neumann(1.0),
        p = { 0.0 },
        q = { 0.0 },
        rhs = { 0.0 },
      ),
    )
    assertTrue("Expected SingularSystem, got $singular", singular is FdBvpResult.Err && singular.failure is FdBvpFailure.SingularSystem)

    // Near-singular discrete Dirichlet eigenvalue: lambda_1 = (4 / h^2) * sin^2(pi / (2 * (N - 1))).
    val n = 21
    val h = 1.0 / (n - 1)
    val s = sin(PI / (2.0 * (n - 1)))
    val lambda1 = (4.0 / (h * h)) * s * s
    val nearSing = FdBvpSolver.solve(
      FdBvpProblem.Linear(
        grid = FdGrid.Uniform(0.0, 1.0, n),
        leftBc = FdBoundaryCondition.Dirichlet(0.0),
        rightBc = FdBoundaryCondition.Dirichlet(0.0),
        p = { 0.0 },
        q = { -lambda1 },
        rhs = { x -> sin(PI * x) },
      ),
      FdBvpConfig(preferDenseDiagnostics = true, pivotTol = 0.0, highConditionThreshold = 1e6),
    )
    when (nearSing) {
      is FdBvpResult.Err -> assertTrue(nearSing.failure is FdBvpFailure.SingularSystem)
      is FdBvpResult.Ok -> {
        assertTrue(FdBvpWarning.HIGH_CONDITION_ESTIMATE in nearSing.solution.diagnostics.warnings)
      }
    }
  }

  @Test
  fun largeN1001_tridiagonalRoute_andDenseCapEnforced() {
    val sol = requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = FdGrid.Uniform(0.0, 1.0, 1001),
          leftBc = FdBoundaryCondition.Dirichlet(0.0),
          rightBc = FdBoundaryCondition.Dirichlet(0.0),
          p = { 0.0 },
          q = { 0.0 },
          rhs = { x -> -PI * PI * sin(PI * x) },
        ),
      ),
    )
    assertEquals(1001, sol.nodeCount)
    assertEquals(FdLinearSolveMode.TRIDIAGONAL_PIVOTED, sol.diagnostics.linearSolveMode)
    assertNull(sol.diagnostics.conditionEstimate)
    assertTrue(maxAbsError(sol) { x -> sin(PI * x) } < 1e-5)

    // Dense cap exceeded returns typed failure without allocating a 600x600 matrix.
    val capErr = FdBvpSolver.solve(
      FdBvpProblem.Linear(
        grid = FdGrid.Uniform(0.0, 1.0, 600),
        leftBc = FdBoundaryCondition.Dirichlet(0.0),
        rightBc = FdBoundaryCondition.Dirichlet(0.0),
        p = { 0.0 }, q = { 0.0 }, rhs = { 0.0 },
      ),
      FdBvpConfig(preferDenseDiagnostics = true),
    )
    assertTrue(capErr is FdBvpResult.Err && capErr.failure is FdBvpFailure.DenseSizeLimitExceeded)

    // Also reject config.maxDenseNodes > HARD_MAX_DENSE_NODES.
    val badMaxDense = FdBvpSolver.solve(
      FdBvpProblem.Linear(
        grid = FdGrid.Uniform(0.0, 1.0, 11),
        leftBc = FdBoundaryCondition.Dirichlet(0.0),
        rightBc = FdBoundaryCondition.Dirichlet(0.0),
        p = { 0.0 }, q = { 0.0 }, rhs = { 0.0 },
      ),
      FdBvpConfig(maxDenseNodes = FdBvpConfig.HARD_MAX_DENSE_NODES + 1),
    )
    assertTrue(badMaxDense is FdBvpResult.Err && badMaxDense.failure is FdBvpFailure.InvalidInput)
  }

  @Test
  fun invalidInputs_nonFiniteCallbacks_newtonFailure_andCancellation() {
    // Degenerate Robin BC (alpha = 0, beta = 0).
    val badBc = FdBvpSolver.solve(
      FdBvpProblem.Linear(
        grid = FdGrid.Uniform(0.0, 1.0, 11),
        leftBc = FdBoundaryCondition.Robin(0.0, 0.0, 1.0),
        rightBc = FdBoundaryCondition.Dirichlet(0.0),
        p = { 0.0 }, q = { 0.0 }, rhs = { 0.0 },
      ),
    )
    assertTrue(badBc is FdBvpResult.Err && badBc.failure is FdBvpFailure.InvalidBoundaryCondition)

    // Non-finite linear callback.
    val nanP = FdBvpSolver.solve(
      FdBvpProblem.Linear(
        grid = FdGrid.Uniform(0.0, 1.0, 11),
        leftBc = FdBoundaryCondition.Dirichlet(0.0),
        rightBc = FdBoundaryCondition.Dirichlet(0.0),
        p = { Double.NaN }, q = { 0.0 }, rhs = { 0.0 },
      ),
    )
    assertTrue(nanP is FdBvpResult.Err && nanP.failure is FdBvpFailure.NonFiniteEvaluation)

    // Non-finite analytic partial derivative.
    val nanJac = FdBvpSolver.solve(
      FdBvpProblem.Nonlinear(
        grid = FdGrid.Uniform(0.0, 1.0, 11),
        leftBc = FdBoundaryCondition.Dirichlet(0.0),
        rightBc = FdBoundaryCondition.Dirichlet(1.0),
        f = { _, y, _ -> y * y },
        dfDy = { _, _, _ -> Double.POSITIVE_INFINITY },
      ),
    )
    assertTrue(nanJac is FdBvpResult.Err && nanJac.failure is FdBvpFailure.NonFiniteDerivative)

    // Non-finite initial guess.
    val nanGuess = FdBvpSolver.solve(
      FdBvpProblem.Nonlinear(
        grid = FdGrid.Uniform(0.0, 1.0, 11),
        leftBc = FdBoundaryCondition.Dirichlet(0.0),
        rightBc = FdBoundaryCondition.Dirichlet(1.0),
        f = { _, y, _ -> y * y },
        initialGuess = { Double.NaN },
      ),
    )
    assertTrue(nanGuess is FdBvpResult.Err && nanGuess.failure is FdBvpFailure.NonFiniteEvaluation)

    // Newton failure (maxNewtonIterations = 1 on nonlinear problem starting far from solution).
    val maxIter = FdBvpSolver.solve(
      FdBvpProblem.Nonlinear(
        grid = FdGrid.Uniform(0.0, 1.0, 21),
        leftBc = FdBoundaryCondition.Dirichlet(1.0),
        rightBc = FdBoundaryCondition.Dirichlet(0.5),
        f = { _, y, _ -> 2.0 * y * y * y },
        initialGuess = { 5.0 },
      ),
      FdBvpConfig(maxNewtonIterations = 1),
    )
    assertTrue(maxIter is FdBvpResult.Err && maxIter.failure is FdBvpFailure.MaxIterationsExceeded)

    // Cancellation.
    val cancelled = FdBvpSolver.solve(
      FdBvpProblem.Linear(
        grid = FdGrid.Uniform(0.0, 1.0, 21),
        leftBc = FdBoundaryCondition.Dirichlet(0.0),
        rightBc = FdBoundaryCondition.Dirichlet(1.0),
        p = { 0.0 }, q = { 0.0 }, rhs = { 0.0 },
      ),
      FdBvpConfig(isCancelled = { true }),
    )
    assertTrue(cancelled is FdBvpResult.Err && cancelled.failure is FdBvpFailure.Cancelled)

    // Verify ODE callbacks are NEVER evaluated at boundary nodes 0 and N-1.
    val touched = mutableListOf<Double>()
    requireOk(
      FdBvpSolver.solve(
        FdBvpProblem.Linear(
          grid = FdGrid.Uniform(0.0, 1.0, 11),
          leftBc = FdBoundaryCondition.Neumann(0.0),
          rightBc = FdBoundaryCondition.Dirichlet(1.0),
          p = { x -> touched.add(x); 0.0 },
          q = { 0.0 },
          rhs = { 0.0 },
        ),
      ),
    )
    assertFalse("Left endpoint evaluated", 0.0 in touched)
    assertFalse("Right endpoint evaluated", 1.0 in touched)
    assertEquals(9, touched.size)
  }
}
