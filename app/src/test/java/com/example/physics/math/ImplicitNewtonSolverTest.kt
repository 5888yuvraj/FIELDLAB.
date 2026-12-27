package com.example.physics.math

import kotlin.math.abs
import kotlin.math.exp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImplicitNewtonSolverTest {

  @Test
  fun factorCache_isExactAt_usesStrictBitEqualityWithCanonicalZero() {
    val cache = FactorCache()
    val j = (DenseMatrix.fromRowMajor(1, 1, doubleArrayOf(-1.0)) as LinearAlgebraResult.Ok).value
    cache.storeJacobian(-0.0, doubleArrayOf(-0.0), j, 1.0)

    assertTrue(cache.isExactAt(0.0, doubleArrayOf(0.0)))
    assertTrue(cache.isExactAt(-0.0, doubleArrayOf(-0.0)))
    // Even a 1-ulp perturbation must NOT be mislabeled exact.
    assertFalse(cache.isExactAt(Math.nextUp(0.0), doubleArrayOf(0.0)))
    assertFalse(cache.isExactAt(0.0, doubleArrayOf(Double.MIN_VALUE)))

    cache.markMovedToOtherStage()
    assertEquals(JacobianOrigin.CURRENT_STEP_OTHER_STAGE, cache.origin)
    assertTrue(cache.isExactAt(0.0, doubleArrayOf(0.0)))

    cache.markStepAccepted(0.1)
    assertEquals(JacobianOrigin.PRIOR_STEP, cache.origin)
    assertEquals(1, cache.stepsSinceJac)

    cache.invalidate()
    assertEquals(CacheState.EMPTY, cache.state)
    assertEquals(JacobianOrigin.NONE, cache.origin)
    assertFalse(cache.isExactAt(0.0, doubleArrayOf(0.0)))
  }

  @Test
  fun stageStartSingularMatrixDoesNotTriggerRedundantRefresh() {
    val sys = OdeSystem { _, y, out -> out[0] = 2.0 * y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = 2.0 }
    var refreshes = 0
    val observer = object : StageObserver {
      override fun onSameHRefresh(stageIndex: Int, tStage: Double, refreshCountForStage: Int) {
        refreshes++
      }
    }
    val config = ImplicitOdeConfig(
      method = ImplicitMethod.IMPLICIT_EULER,
      jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
    )
    val res = ImplicitOdeSolver.solveFixedInternal(
      system = sys,
      t0 = 0.0,
      y0 = doubleArrayOf(1.0),
      tEnd = 0.5, // d=1.0, h=0.5, J=2.0 -> W = 1.0 - 1.0 = 0.0 bit-for-bit exact
      stepCount = 1,
      jacobian = jac,
      config = config,
      observer = observer,
    )
    assertTrue("Expected Err, got $res", res is ImplicitOdeResult.Err)
    val fail = (res as ImplicitOdeResult.Err).failure
    assertTrue("Expected LinearAlgebra, got $fail", fail is ImplicitOdeFailure.LinearAlgebra)
    val la = fail as ImplicitOdeFailure.LinearAlgebra
    assertTrue("Expected ExactZeroPivot, got ${la.failure}", la.failure is LinearAlgebraFailure.ExactZeroPivot)
    assertEquals(null, la.conditionEstimateInf)
    assertEquals(0, refreshes)
    assertEquals(1L, la.stats.jacobianEvaluations)
    assertEquals(1L, la.stats.luFactorizations)
  }

  @Test
  fun movedIterateStallTriggersSingleSameHRefreshAndIsExactAtRetryPoint() {
    // At y = 1.0, f(y) = -y^5 gives J(1) = -5. With h = 1.0 and tiny maxIterations after moving,
    // Newton moves away from y=1.0 so stage-start J is no longer exact, then hits MaxIterationsExceeded
    // and triggers at most 1 same-h refresh at the moved iterate.
    val sys = OdeSystem { _, y, out -> out[0] = -y[0] * y[0] * y[0] * y[0] * y[0] }
    val jac = OdeJacobian { _, y, out ->
      val y2 = y[0] * y[0]
      out[0] = -5.0 * y2 * y2
    }

    var refreshes = 0
    val observer = object : StageObserver {
      override fun onSameHRefresh(stageIndex: Int, tStage: Double, refreshCountForStage: Int) {
        refreshes++
      }
    }
    val config = ImplicitOdeConfig(
      method = ImplicitMethod.IMPLICIT_EULER,
      absTol = 1e-12,
      relTol = 1e-12,
      jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
      newton = NewtonConfig(
        maxIterations = 2,
        lineSearch = LineSearchMode.BACKTRACKING_MERIT,
        maxBacktracks = 4,
      ),
    )
    val cache = FactorCache()
    val counters = ImplicitRunCounters()
    val scratch = NewtonScratch(1)
    val outcome = ImplicitNewtonSolver.solveStage(
      system = sys,
      jacobian = jac,
      tStage = 1.0,
      yBase = doubleArrayOf(3.0),
      hAbs = 1.0,
      hSigned = 1.0,
      dCoeff = 1.0,
      rhsConst = doubleArrayOf(0.0),
      initialDelta = null,
      stageIndex = 1,
      config = config,
      cache = cache,
      counters = counters,
      scratch = scratch,
      observer = observer,
    )
    assertTrue("Expected failure after max 1 refresh, got $outcome", outcome is StageSolveOutcome.Failed)
    assertEquals("Must refresh exactly once when iterate moved from stage start", 1, refreshes)
    assertEquals(2L, counters.jacobianEvaluations)
    assertEquals(2L, counters.luFactorizations)
  }

  @Test
  fun lineSearchRecoversOnSteepNonlinearityWhereUndampedNewtonFails() {
    // Concave arctan nonlinearity: from y0 = 5.0, the full Newton step overshoots to y ≈ -23.3
    // with |G(y1)| > |G(y0)|, so undamped Newton fails while Armijo backtracking recovers.
    val sys = OdeSystem { _, y, out -> out[0] = -100.0 * kotlin.math.atan(y[0]) }
    val jac = OdeJacobian { _, y, out -> out[0] = -100.0 / (1.0 + y[0] * y[0]) }

    val undampedCfg = ImplicitOdeConfig(
      method = ImplicitMethod.IMPLICIT_EULER,
      absTol = 1e-8,
      relTol = 1e-8,
      jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
      newton = NewtonConfig(
        maxIterations = 15,
        lineSearch = LineSearchMode.NONE,
      ),
    )
    val resUndamped = ImplicitOdeSolver.solveFixed(sys, 0.0, doubleArrayOf(5.0), 1.0, 1, jac, undampedCfg)
    assertTrue("Expected undamped Newton to fail on overshooting nonlinearity, got $resUndamped", resUndamped is ImplicitOdeResult.Err)
    val uf = (resUndamped as ImplicitOdeResult.Err).failure
    assertTrue("Expected NonlinearSolveFailed, got $uf", uf is ImplicitOdeFailure.NonlinearSolveFailed)
    val nf = (uf as ImplicitOdeFailure.NonlinearSolveFailed).failure
    assertTrue(
      "Expected Diverged or MaxIterationsExceeded, got $nf",
      nf is NonlinearFailure.Diverged || nf is NonlinearFailure.MaxIterationsExceeded,
    )

    val dampedCfg = ImplicitOdeConfig(
      method = ImplicitMethod.IMPLICIT_EULER,
      absTol = 1e-8,
      relTol = 1e-8,
      jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
      newton = NewtonConfig(
        maxIterations = 25,
        lineSearch = LineSearchMode.BACKTRACKING_MERIT,
        maxBacktracks = 10,
      ),
    )
    val resDamped = ImplicitOdeSolver.solveFixed(sys, 0.0, doubleArrayOf(5.0), 1.0, 1, jac, dampedCfg)
    assertTrue("Expected damped Newton to converge, got $resDamped", resDamped is ImplicitOdeResult.Ok)
    val sol = (resDamped as ImplicitOdeResult.Ok).value
    assertTrue("Expected backtracking activity", sol.stats.lineSearchBacktracks >= 1L)
    val y1 = sol.finalState[0]
    val residual = y1 + 100.0 * kotlin.math.atan(y1) - 5.0
    assertTrue("Expected accurate implicit Euler root, residual=$residual", abs(residual) <= 1e-7)
  }

  @Test
  fun tinyDampingFactorDoesNotFalselyConvergeWhenFullStepIsLarge() {
    // Non-smooth sign-flip RHS that stalls line search with large full Newton step.
    val sys = OdeSystem { _, y, out -> out[0] = if (y[0] >= 0.0) -10.0 else 10.0 }
    val jac = OdeJacobian { _, _, out -> out[0] = -1.0 }
    val cfg = ImplicitOdeConfig(
      method = ImplicitMethod.IMPLICIT_EULER,
      absTol = 1e-8,
      relTol = 1e-8,
      jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
      newton = NewtonConfig(
        maxIterations = 8,
        lineSearch = LineSearchMode.BACKTRACKING_MERIT,
        maxBacktracks = 4,
      ),
    )
    val res = ImplicitOdeSolver.solveFixed(sys, 0.0, doubleArrayOf(0.5), 1.0, 1, jac, cfg)
    assertTrue("Expected failure on non-smooth stalled RHS, got $res", res is ImplicitOdeResult.Err)
    val fail = (res as ImplicitOdeResult.Err).failure
    assertTrue("Expected NonlinearSolveFailed, got $fail", fail is ImplicitOdeFailure.NonlinearSolveFailed)
  }

  @Test
  fun trBdf2Stage2ReuseIsExplicitlyCurrentStepOtherStageAndSharesOneLu() {
    val sys = OdeSystem { _, y, out -> out[0] = -10.0 * y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = -10.0 }
    val stageOrigins = mutableListOf<Pair<Int, JacobianOrigin>>()
    val stageExactness = mutableListOf<Pair<Int, Boolean>>()
    val observer = object : StageObserver {
      override fun onStageAttempt(
        stageIndex: Int,
        tStage: Double,
        hAbs: Double,
        cacheOrigin: JacobianOrigin,
        isExactAtStart: Boolean,
      ) {
        stageOrigins.add(stageIndex to cacheOrigin)
        stageExactness.add(stageIndex to isExactAtStart)
      }
    }
    val cfg = ImplicitOdeConfig(
      method = ImplicitMethod.TR_BDF2,
      absTol = 1e-2,
      relTol = 1e-2,
      initialStepSize = 0.05,
      jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
      newton = NewtonConfig(estimateConditionOnFactor = true, computeLinearBackwardError = true),
    )
    val res = ImplicitOdeSolver.solveInternal(
      system = sys,
      t0 = 0.0,
      y0 = doubleArrayOf(1.0),
      tEnd = 0.05,
      jacobian = jac,
      config = cfg,
      filterSolveSeam = null,
      observer = observer,
    )
    assertTrue("Expected Ok, got $res", res is ImplicitOdeResult.Ok)
    val sol = (res as ImplicitOdeResult.Ok).value
    assertEquals(1, sol.stats.acceptedSteps)
    assertEquals(1L, sol.stats.jacobianEvaluations)
    assertEquals(1L, sol.stats.luFactorizations)
    // Newton solves + 2 filter solves
    assertTrue("Expected linearSolves >= 4 (newton + 2 filter), got ${sol.stats.linearSolves}", sol.stats.linearSolves >= 4L)
    assertEquals(JacobianOrigin.CURRENT_STEP_OTHER_STAGE, stageOrigins[1].second)
    assertFalse("Stage 2 reuse must NOT be labeled exact", stageExactness[1].second)
    assertTrue(sol.stats.maxObservedConditionEstimateInf is RatioValue.Defined)
    assertTrue(sol.stats.maxObservedLinearBackwardError is RatioValue.Defined)
    assertEquals(exp(-0.5), sol.finalState[0], 1e-2)
  }
}
