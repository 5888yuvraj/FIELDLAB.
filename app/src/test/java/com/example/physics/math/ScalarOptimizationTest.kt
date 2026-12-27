package com.example.physics.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

class ScalarOptimizationTest {

  @Test
  fun rootFinder_exactEndpointInteriorAndDegenerateIntervals() {
    val f: (Double) -> Double = { x -> x - 2.0 }

    val left = (ScalarRootFinder.brent(f, 2.0, 5.0) as ScalarRootResult.Ok).value
    assertEquals(2.0, left.candidate.x, 0.0)
    assertEquals(0.0, left.candidate.fx, 0.0)
    assertEquals(RootTerminationReason.EXACT_ENDPOINT_ROOT, left.diagnostics.terminationReason)
    assertEquals(2, left.diagnostics.functionEvaluations)

    val right = (ScalarRootFinder.brent(f, 5.0, 2.0) as ScalarRootResult.Ok).value // unordered endpoints
    assertEquals(2.0, right.candidate.x, 0.0)
    assertEquals(RootTerminationReason.EXACT_ENDPOINT_ROOT, right.diagnostics.terminationReason)

    val degenOk = (ScalarRootFinder.bisect(f, 2.0, 2.0) as ScalarRootResult.Ok).value
    assertEquals(2.0, degenOk.candidate.x, 0.0)
    assertEquals(1, degenOk.diagnostics.functionEvaluations)

    val degenFail = ScalarRootFinder.bisect(f, 3.0, 3.0)
    assertTrue(degenFail is ScalarRootResult.Err && degenFail.failure is RootFailure.InvalidBracket)

    val interiorExact = (ScalarRootFinder.bisect(f, 0.0, 4.0) as ScalarRootResult.Ok).value
    assertEquals(2.0, interiorExact.candidate.x, 0.0)
    assertEquals(RootTerminationReason.EXACT_INTERIOR_ROOT, interiorExact.diagnostics.terminationReason)
  }

  @Test
  fun rootFinder_allFourMethodsConvergeOnSmoothRoots() {
    val f: (Double) -> Double = { x -> cos(x) - x }
    val df: (Double) -> Double = { x -> -sin(x) - 1.0 }
    val expected = 0.7390851332151607

    val brent = (ScalarRootFinder.brent(f, 0.0, 1.0) as ScalarRootResult.Ok).value
    val bisect = (ScalarRootFinder.bisect(f, 0.0, 1.0) as ScalarRootResult.Ok).value
    val newton = (ScalarRootFinder.safeguardedNewton(f, df, 0.0, 1.0) as ScalarRootResult.Ok).value
    val secant = (ScalarRootFinder.safeguardedSecant(f, 0.0, 1.0) as ScalarRootResult.Ok).value

    for (sol in listOf(brent, bisect, newton, secant)) {
      assertEquals(expected, sol.candidate.x, 1e-11)
      assertTrue(abs(sol.candidate.fx) <= 1e-11)
      val bracket = sol.diagnostics.finalBracket
      assertNotNull(bracket)
      assertTrue(sol.candidate.x >= bracket!!.low)
      assertTrue(sol.candidate.x <= bracket.high)
    }
    // Brent and Newton require strictly fewer iterations than plain bisection.
    assertTrue(brent.diagnostics.iterations < bisect.diagnostics.iterations)
    assertTrue(newton.diagnostics.iterations < bisect.diagnostics.iterations)
  }

  @Test
  fun rootFinder_newtonAndSecantFallbacks_preserveBracket() {
    // Zero derivative everywhere forces safeguarded Newton to fall back strictly to bisection.
    val f: (Double) -> Double = { x -> x * x * x - 1.0 }
    val zeroDf: (Double) -> Double = { 0.0 }
    val newton = (ScalarRootFinder.safeguardedNewton(f, zeroDf, 0.0, 2.0, initialGuess = 0.5) as ScalarRootResult.Ok).value
    assertEquals(1.0, newton.candidate.x, 1e-11)
    assertTrue(newton.diagnostics.bisectionFallbacks > 0)

    // Steep exponential stresses secant proposals, triggering safeguarded bisection fallbacks.
    val steep: (Double) -> Double = { x -> exp(20.0 * x) - 2.0 }
    val secant = (ScalarRootFinder.safeguardedSecant(steep, -1.0, 2.0) as ScalarRootResult.Ok).value
    assertEquals(kotlin.math.ln(2.0) / 20.0, secant.candidate.x, 1e-11)
    assertTrue(secant.diagnostics.bisectionFallbacks > 0)
  }

  @Test
  fun rootFinder_multipleRoots_discontinuityWarning_andCallbackContracts() {
    // Odd-multiplicity flat root (x - 1)^3 converges to x* within xAbsTol
    val odd: (Double) -> Double = { x -> val d = x - 1.0; d * d * d }
    val oddCfg = ScalarRootConfig(xAbsTol = 1e-10, residualAbsTol = 0.0)
    val oddSol = (ScalarRootFinder.brent(odd, 0.2, 2.3, oddCfg) as ScalarRootResult.Ok).value
    assertEquals(1.0, oddSol.candidate.x, 1e-9)

    // Even-multiplicity root cannot be bracketed by sign change
    val even: (Double) -> Double = { x -> val d = x - 1.0; d * d }
    val evenErr = ScalarRootFinder.brent(even, 0.0, 2.0)
    assertTrue(evenErr is ScalarRootResult.Err && evenErr.failure is RootFailure.InvalidBracket)

    // Sign-changing jump discontinuity warns heuristically and does not claim exact zero residual
    val step: (Double) -> Double = { x -> if (x < 0.7) -1.0 else 1.0 }
    val stepSol = (ScalarRootFinder.brent(step, 0.0, 1.0) as ScalarRootResult.Ok).value
    assertEquals(0.7, stepSol.candidate.x, 1e-11)
    assertEquals(RootTerminationReason.CONVERGED_INTERVAL, stepSol.diagnostics.terminationReason)
    assertTrue(stepSol.diagnostics.warnings.contains(RootWarning.LARGE_RESIDUAL_AT_CONVERGENCE))
    assertTrue(stepSol.diagnostics.warnings.contains(RootWarning.DISCONTINUITY_SUSPECTED))

    // Non-finite callback return produces typed failure with best candidate
    val nanMid: (Double) -> Double = { x -> if (abs(x - 1.0) < 0.2) Double.NaN else x - 1.0 }
    val nanRes = ScalarRootFinder.bisect(nanMid, 0.0, 2.0)
    assertTrue(nanRes is ScalarRootResult.Err && nanRes.failure is RootFailure.NonFiniteEvaluation)
    val nanFail = (nanRes as ScalarRootResult.Err).failure as RootFailure.NonFiniteEvaluation
    assertNotNull(nanFail.bestCandidate)

    // Caller-thrown exception propagates untouched (midpoint x = 0.0 is deterministically evaluated by bisect)
    var threw = false
    try {
      ScalarRootFinder.bisect({ x -> if (x == 0.0) throw IllegalStateException("boom") else x - 0.5 }, -1.0, 1.0)
    } catch (e: IllegalStateException) {
      threw = e.message == "boom"
    }
    assertTrue(threw)
  }

  @Test
  fun rootFinder_extremeEndpoints_subnormals_budgets_cancellation_andEvalCounting() {
    // Extreme finite endpoints [-Double.MAX_VALUE, +Double.MAX_VALUE]
    val linearHuge: (Double) -> Double = { x -> (x / Double.MAX_VALUE) * 2.0 - 0.5 }
    val hugeRes = (ScalarRootFinder.bisect(linearHuge, -Double.MAX_VALUE, Double.MAX_VALUE) as ScalarRootResult.Ok).value
    assertEquals(0.25 * Double.MAX_VALUE, hugeRes.candidate.x, 1e-11 * Double.MAX_VALUE)

    // Exact callback invocation count matches diagnostics
    var count = 0
    val counted: (Double) -> Double = { x ->
      count++
      x * x - 2.0
    }
    val sol = (ScalarRootFinder.brent(counted, 0.0, 2.0) as ScalarRootResult.Ok).value
    assertEquals(count, sol.diagnostics.functionEvaluations)
    assertEquals(sqrt(2.0), sol.candidate.x, 1e-11)

    // Iteration limit preserves best candidate & bracket
    val iterFail = ScalarRootFinder.bisect(
      { x -> x * x - 2.0 },
      0.0,
      2.0,
      ScalarRootConfig(maxIterations = 2),
    )
    assertTrue(iterFail is ScalarRootResult.Err && iterFail.failure is RootFailure.MaxIterationsExceeded)
    val fIter = (iterFail as ScalarRootResult.Err).failure as RootFailure.MaxIterationsExceeded
    assertNotNull(fIter.bestCandidate)
    assertNotNull(fIter.bracket)

    // Evaluation limit
    val evalFail = ScalarRootFinder.brent(
      { x -> x * x - 2.0 },
      0.0,
      2.0,
      ScalarRootConfig(maxEvaluations = 3),
    )
    assertTrue(evalFail is ScalarRootResult.Err && evalFail.failure is RootFailure.MaxEvaluationsExceeded)

    // Cooperative cancellation
    var calls = 0
    val cancelRes = ScalarRootFinder.bisect(
      { x -> x * x - 2.0 },
      0.0,
      2.0,
      ScalarRootConfig(isCancelled = { ++calls >= 4 }),
    )
    assertTrue(cancelRes is ScalarRootResult.Err && cancelRes.failure is RootFailure.Cancelled)
    assertNotNull(((cancelRes as ScalarRootResult.Err).failure as RootFailure.Cancelled).bestCandidate)

    // Invalid config & non-finite bounds
    assertTrue((ScalarRootFinder.brent({ it }, Double.NaN, 1.0) as ScalarRootResult.Err).failure is RootFailure.InvalidInput)
    assertTrue(
      (ScalarRootFinder.brent({ it }, -1.0, 1.0, ScalarRootConfig(xAbsTol = 0.0, xRelTol = 0.0)) as ScalarRootResult.Err)
        .failure is RootFailure.InvalidInput,
    )
    assertTrue(
      (ScalarRootFinder.safeguardedNewton({ it }, { 1.0 }, 0.0, 2.0, initialGuess = 5.0) as ScalarRootResult.Err)
        .failure is RootFailure.InvalidInput,
    )
    assertTrue(
      ScalarRootFinder.hasOppositeSign(-Double.MIN_VALUE, Double.MIN_VALUE),
    )
  }

  @Test
  fun minimizer_brentAndGolden_boundaryFlatExtremeAndMaximize() {
    val q: (Double) -> Double = { x -> val d = x - 1.7; d * d + 3.0 }
    var goldenCount = 0
    val golden = (
      ScalarMinimizer.goldenSection(
        { x -> goldenCount++; q(x) },
        -2.0,
        5.0,
        ScalarMinimizerConfig(evaluateEndpoints = false),
      ) as ScalarMinimizerResult.Ok
      ).value
    assertEquals(1.7, golden.candidate.x, 1e-6)
    assertEquals(3.0, golden.candidate.fx, 1e-11)
    assertEquals(goldenCount, golden.diagnostics.functionEvaluations)
    // Strictly 1 evaluation per iteration after the 2 initial probes.
    assertEquals(golden.diagnostics.iterations + 2, golden.diagnostics.functionEvaluations)

    val brent = (ScalarMinimizer.brent(q, -2.0, 5.0) as ScalarMinimizerResult.Ok).value
    assertEquals(1.7, brent.candidate.x, 1e-7)
    assertEquals(3.0, brent.candidate.fx, 1e-12)
    assertTrue(brent.diagnostics.parabolicSteps > 0)
    assertTrue(brent.diagnostics.iterations < golden.diagnostics.iterations)

    // Monotonic boundary minimum resolved exactly via evaluateEndpoints = true
    val mono = (ScalarMinimizer.brent({ x -> 2.0 * x + 5.0 }, 0.0, 4.0) as ScalarMinimizerResult.Ok).value
    assertEquals(0.0, mono.candidate.x, 0.0)
    assertEquals(5.0, mono.candidate.fx, 0.0)
    assertTrue(mono.diagnostics.warnings.contains(MinimizerWarning.BOUNDARY_MINIMUM))

    // Flat objective warning
    val flat = (ScalarMinimizer.brent({ 4.2 }, -1.0, 1.0) as ScalarMinimizerResult.Ok).value
    assertEquals(4.2, flat.candidate.fx, 0.0)
    assertTrue(flat.diagnostics.warnings.contains(MinimizerWarning.FLAT_OBJECTIVE))

    // Maximize wrapper negates objective back cleanly
    val maxRes = (ScalarMinimizer.maximize({ x -> -q(x) }, -2.0, 5.0) as ScalarMinimizerResult.Ok).value
    assertEquals(1.7, maxRes.candidate.x, 1e-7)
    assertEquals(-3.0, maxRes.candidate.fx, 1e-12)

    // Extreme finite endpoints safe convex points & convergence
    val hugeMin = (
      ScalarMinimizer.goldenSection(
        { x -> val u = x / Double.MAX_VALUE; (u - 0.2) * (u - 0.2) },
        -Double.MAX_VALUE,
        Double.MAX_VALUE,
        ScalarMinimizerConfig(xAbsTol = 0.0, xRelTol = 1e-6),
      ) as ScalarMinimizerResult.Ok
      ).value
    assertEquals(0.2 * Double.MAX_VALUE, hugeMin.candidate.x, 1e-5 * Double.MAX_VALUE)

    // Degenerate point interval
    val point = (ScalarMinimizer.brent({ x -> x + 1.0 }, 3.0, 3.0) as ScalarMinimizerResult.Ok).value
    assertEquals(3.0, point.candidate.x, 0.0)
    assertEquals(4.0, point.candidate.fx, 0.0)
    assertEquals(MinimizerTerminationReason.EXACT_POINT_INTERVAL, point.diagnostics.terminationReason)

    // Non-finite evaluation & invalid config & cancellation
    val nanMin = ScalarMinimizer.brent({ x -> if (x > 0.0) Double.NaN else x * x }, -1.0, 2.0)
    assertTrue(nanMin is ScalarMinimizerResult.Err && nanMin.failure is MinimizerFailure.NonFiniteEvaluation)

    assertTrue((ScalarMinimizer.brent({ it }, Double.POSITIVE_INFINITY, 1.0) as ScalarMinimizerResult.Err).failure is MinimizerFailure.InvalidInput)
    assertTrue(
      (ScalarMinimizer.goldenSection({ it }, 0.0, 1.0, ScalarMinimizerConfig(xAbsTol = 0.0, xRelTol = 0.0)) as ScalarMinimizerResult.Err)
        .failure is MinimizerFailure.InvalidInput,
    )
    var mCancel = 0
    val cancelledMin = ScalarMinimizer.goldenSection(
      q,
      -2.0,
      5.0,
      ScalarMinimizerConfig(isCancelled = { ++mCancel >= 4 }),
    )
    assertTrue(cancelledMin is ScalarMinimizerResult.Err && cancelledMin.failure is MinimizerFailure.Cancelled)
  }
}
