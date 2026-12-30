package com.example.physics.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp

class NonlinearSolversAndOptimizationTest {

  @Test
  fun multivariateNewton_convergesWithAnalyticAndFdJacobians() {
    // System: x^2 + y^2 - 4 = 0, x - y = 0 -> root at (sqrt(2), sqrt(2))
    val system: (DoubleArray) -> DoubleArray = { p ->
      doubleArrayOf(p[0] * p[0] + p[1] * p[1] - 4.0, p[0] - p[1])
    }
    val jac: (DoubleArray) -> DenseMatrix = { p ->
      (DenseMatrix.fromRows(arrayOf(doubleArrayOf(2.0 * p[0], 2.0 * p[1]), doubleArrayOf(1.0, -1.0)))
        as LinearAlgebraResult.Ok).value
    }
    val expected = kotlin.math.sqrt(2.0)

    val analytic = (MultivariateNewtonSolver.solve(doubleArrayOf(1.0, 2.5), system, jac)
      as NonlinearSolveResult.Ok).value
    assertEquals(expected, analytic.copyX()[0], 1e-11)
    assertEquals(expected, analytic.copyX()[1], 1e-11)
    assertTrue(analytic.residualNorm2 <= 1e-10)
    assertEquals(0, analytic.jacobianEvaluations - analytic.iterations)

    val fd = (MultivariateNewtonSolver.solve(
      doubleArrayOf(1.0, 2.5),
      system,
      analyticJacobian = null,
      config = MultivariateNewtonConfig(jacobianMode = FiniteDiffJacobianMode.CENTRAL),
    ) as NonlinearSolveResult.Ok).value
    assertEquals(expected, fd.copyX()[0], 1e-10)
    assertEquals(expected, fd.copyX()[1], 1e-10)
    assertTrue(fd.functionEvaluations > analytic.functionEvaluations)
  }

  @Test
  fun multivariateNewton_handlesSingularJacobianAndIterationLimit() {
    // Singular Jacobian at (0, 0): F = (x^2, y^2)
    val singularSys: (DoubleArray) -> DoubleArray = { p -> doubleArrayOf(p[0] * p[0] + 1.0, p[1] * p[1] + 1.0) }
    val res = MultivariateNewtonSolver.solve(doubleArrayOf(0.0, 0.0), singularSys)
    assertTrue(res is NonlinearSolveResult.Err && res.failure is NonlinearOptFailure.SingularJacobian)

    // Iteration limit exceeded must not report false convergence
    val rootSys: (DoubleArray) -> DoubleArray = { p -> doubleArrayOf(p[0] * p[0] + p[1] * p[1] - 4.0, p[0] - p[1]) }
    val limited = MultivariateNewtonSolver.solve(
      doubleArrayOf(50.0, 10.0),
      rootSys,
      config = MultivariateNewtonConfig(maxIterations = 2),
    )
    assertTrue(limited is NonlinearSolveResult.Err && limited.failure is NonlinearOptFailure.MaxIterationsExceeded)
  }

  @Test
  fun levenbergMarquardt_recoversExponentialParametersCovarianceAndChiSquared() {
    // Fit y(t) = A * exp(-k * t) with known noise sigma = 0.02
    val aTrue = 3.2
    val kTrue = 0.65
    val t = DoubleArray(15) { it * 0.3 }
    val sigma = 0.02
    val pert = doubleArrayOf(
      0.01, -0.015, 0.008, -0.012, 0.02, -0.005, 0.011, -0.018, 0.007, -0.009, 0.014, -0.011, 0.006, -0.013, 0.009,
    )
    val y = DoubleArray(t.size) { i -> aTrue * exp(-kTrue * t[i]) + pert[i] }
    val weights = DoubleArray(t.size) { 1.0 / (sigma * sigma) }

    val residual: (DoubleArray) -> DoubleArray = { p ->
      DoubleArray(t.size) { i -> p[0] * exp(-p[1] * t[i]) - y[i] }
    }
    val jac: (DoubleArray) -> DenseMatrix = { p ->
      val rows = Array(t.size) { i ->
        val e = exp(-p[1] * t[i])
        doubleArrayOf(e, -p[0] * t[i] * e)
      }
      (DenseMatrix.fromRows(rows) as LinearAlgebraResult.Ok).value
    }

    val solA = (LevenbergMarquardtSolver.solve(
      initialParams = doubleArrayOf(1.5, 0.2),
      residual = residual,
      analyticJacobian = jac,
      weights = weights,
    ) as NonlinearSolveResult.Ok).value
    val pA = solA.copyParameters()
    assertEquals(aTrue, pA[0], 0.05)
    assertEquals(kTrue, pA[1], 0.05)
    assertEquals(t.size - 2, solA.degreesOfFreedom)
    assertNotNull(solA.reducedChiSquared)
    assertTrue("Expected reasonable reduced chi^2, got ${solA.reducedChiSquared}", solA.reducedChiSquared!! in 0.05..2.0)
    assertTrue(solA.covarianceValid)
    val cov = solA.copyCovarianceMatrix()!!
    assertEquals(cov[0, 1], cov[1, 0], 1e-15)
    assertTrue(cov[0, 0] > 0.0 && cov[1, 1] > 0.0)
    assertEquals(kotlin.math.sqrt(cov[0, 0]), solA.copyStandardErrors()!![0], 1e-15)

    // Compare with finite-difference Jacobian path
    val solFd = (LevenbergMarquardtSolver.solve(
      initialParams = doubleArrayOf(1.5, 0.2),
      residual = residual,
      analyticJacobian = null,
      weights = weights,
    ) as NonlinearSolveResult.Ok).value
    assertEquals(pA[0], solFd.copyParameters()[0], 1e-6)
    assertEquals(pA[1], solFd.copyParameters()[1], 1e-6)
  }

  @Test
  fun levenbergMarquardt_respectsBoundsAndFlagsRankDeficientCovariance() {
    // Active upper bound test: true unconstrained min is x=5, constrained to [0, 2] -> x=2
    val bounded = (LevenbergMarquardtSolver.solve(
      initialParams = doubleArrayOf(0.5),
      residual = { p -> doubleArrayOf(p[0] - 5.0, p[0] - 5.0) },
      lowerBounds = doubleArrayOf(0.0),
      upperBounds = doubleArrayOf(2.0),
    ) as NonlinearSolveResult.Ok).value
    assertEquals(2.0, bounded.copyParameters()[0], 1e-9)
    assertEquals(1, bounded.copyActiveBoundIndices().size)
    // All parameters pinned -> covariance invalid
    assertTrue(!bounded.covarianceValid)
    assertNull(bounded.copyCovarianceMatrix())

    // Collinear/rank-deficient Jacobian: r = (p0 + p1 - 3, 2*(p0 + p1 - 3))
    val rankDef = (LevenbergMarquardtSolver.solve(
      initialParams = doubleArrayOf(0.0, 0.0),
      residual = { p ->
        val d = p[0] + p[1] - 3.0
        doubleArrayOf(d, 2.0 * d, 3.0 * d)
      },
    ) as NonlinearSolveResult.Ok).value
    assertEquals(3.0, rankDef.copyParameters()[0] + rankDef.copyParameters()[1], 1e-6)
    assertTrue("Rank-deficient Jacobian must invalidate covariance", !rankDef.covarianceValid)
    assertNull(rankDef.copyCovarianceMatrix())

    // Initial guess outside bounds fails cleanly
    val badInit = LevenbergMarquardtSolver.solve(
      initialParams = doubleArrayOf(3.0),
      residual = { p -> doubleArrayOf(p[0]) },
      lowerBounds = doubleArrayOf(0.0),
      upperBounds = doubleArrayOf(2.0),
    )
    assertTrue(badInit is NonlinearSolveResult.Err && badInit.failure is NonlinearOptFailure.InvalidInput)
  }

  @Test
  fun nelderMead_convergesOnRosenbrockAndBoundedQuadraticAndReportsEvalLimit() {
    // Classic 2D Rosenbrock: min at (1, 1) with f = 0
    val rosenbrock: (DoubleArray) -> Double = { x ->
      val t1 = 1.0 - x[0]
      val t2 = x[1] - x[0] * x[0]
      t1 * t1 + 100.0 * t2 * t2
    }
    val sol = (NelderMeadOptimizer.minimize(
      initialPoint = doubleArrayOf(-1.2, 1.0),
      objective = rosenbrock,
      config = NelderMeadConfig(xTol = 1e-6, fTol = 1e-10, maxIterations = 2_000, maxFunctionEvaluations = 5_000),
    ) as NonlinearSolveResult.Ok).value
    assertEquals(1.0, sol.copyX()[0], 1e-4)
    assertEquals(1.0, sol.copyX()[1], 1e-4)
    assertTrue(sol.value < 1e-8)

    // Bounded quadratic: unconstrained min at (4, -3), constrained to [0, 2] x [-1, 5] -> (2, -1)
    val quad: (DoubleArray) -> Double = { x -> (x[0] - 4.0) * (x[0] - 4.0) + (x[1] + 3.0) * (x[1] + 3.0) }
    val bounded = (NelderMeadOptimizer.minimize(
      initialPoint = doubleArrayOf(0.5, 1.0),
      objective = quad,
      lowerBounds = doubleArrayOf(0.0, -1.0),
      upperBounds = doubleArrayOf(2.0, 5.0),
    ) as NonlinearSolveResult.Ok).value
    assertEquals(2.0, bounded.copyX()[0], 1e-6)
    assertEquals(-1.0, bounded.copyX()[1], 1e-6)
    assertEquals(8.0, bounded.value, 1e-6)

    // Tight evaluation limit must report MaxEvaluationsExceeded without false convergence
    val limited = NelderMeadOptimizer.minimize(
      initialPoint = doubleArrayOf(-1.2, 1.0),
      objective = rosenbrock,
      config = NelderMeadConfig(maxFunctionEvaluations = 12),
    )
    assertTrue(limited is NonlinearSolveResult.Err && limited.failure is NonlinearOptFailure.MaxEvaluationsExceeded)
  }
}
