package com.example.physics.math

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConvergenceAnalysisTest {

  private fun <T> expectOk(res: AnalysisResult<T>): T {
    assertTrue("Expected Ok but got $res", res is AnalysisResult.Ok)
    return (res as AnalysisResult.Ok<T>).value
  }

  private fun expectErr(res: AnalysisResult<*>): AnalysisFailure {
    assertTrue("Expected Err but got $res", res is AnalysisResult.Err)
    return (res as AnalysisResult.Err).failure
  }

  @Test
  fun pairwiseOrderRecoversExactPolynomialOrders() {
    for (p in listOf(1.0, 2.0, 4.0)) {
      val h1 = 0.2
      val h2 = 0.1
      val e1 = 3.5 * h1.pow(p)
      val e2 = 3.5 * h2.pow(p)
      val res = expectOk(ConvergenceAnalysis.pairwiseOrder(h1, h2, e1, e2))
      assertEquals(p, res.observedOrder, 1e-12)
      assertEquals(2.0, res.refinementRatio, 1e-12)
    }

    assertTrue(expectErr(ConvergenceAnalysis.pairwiseOrder(0.1, 0.2, 1.0, 0.5)) is AnalysisFailure.InvalidRefinement)
    assertTrue(expectErr(ConvergenceAnalysis.pairwiseOrder(0.2, 0.1, 0.0, 0.5)) is AnalysisFailure.DomainError)
  }

  @Test
  fun logLogFitRecoversOrderAndRejectsDegenerateDatasets() {
    val steps = doubleArrayOf(0.5, 0.25, 0.125, 0.0625)
    val errors = DoubleArray(steps.size) { 2.0 * steps[it].pow(3.0) }
    val fit = expectOk(ConvergenceAnalysis.fitLogLogOrder(steps, errors))
    assertEquals(3.0, fit.slope, 1e-12)
    assertEquals(ln(2.0), fit.intercept, 1e-12)
    assertEquals(1.0, fit.rSquared, 1e-12)
    assertEquals(4, fit.pointCount)

    assertTrue(expectErr(ConvergenceAnalysis.fitLogLogOrder(doubleArrayOf(0.1), doubleArrayOf(0.1))) is AnalysisFailure.InsufficientData)
    assertTrue(expectErr(ConvergenceAnalysis.fitLogLogOrder(doubleArrayOf(0.1, 0.1), doubleArrayOf(0.2, 0.1))) is AnalysisFailure.InvalidInput)
    assertTrue(expectErr(ConvergenceAnalysis.fitLogLogOrder(doubleArrayOf(0.2, 0.1), doubleArrayOf(0.2, 0.0))) is AnalysisFailure.DomainError)
    assertTrue(expectErr(ConvergenceAnalysis.fitLogLogOrder(doubleArrayOf(0.2), doubleArrayOf(0.2, 0.1))) is AnalysisFailure.DimensionMismatch)
  }

  @Test
  fun twoGridRichardsonUsesDefaultSafetyFactorAndUnverifiedStatus() {
    val res = expectOk(
      ConvergenceAnalysis.twoGridRichardson(
        hCoarse = 2.0,
        hFine = 1.0,
        fCoarse = 1.5 + 4.0,
        fFine = 1.5 + 1.0,
        assumedOrder = 2.0,
      ),
    )
    assertEquals(3.0, res.safetyFactor, 0.0)
    assertEquals(1.5, res.extrapolatedValue, 1e-12)
    assertEquals(TwoGridStatus.UNVERIFIED_TWO_GRID, res.status)
    assertEquals(1.2, (res.gciFine as RatioValue.Defined).value, 1e-12)

    val zeroFine = expectOk(
      ConvergenceAnalysis.twoGridRichardson(hCoarse = 2.0, hFine = 1.0, fCoarse = 3.0, fFine = 0.0, assumedOrder = 2.0),
    )
    assertEquals(UndefinedRatioReason.ZERO_REFERENCE, (zeroFine.gciFine as RatioValue.Undefined).reason)
  }

  @Test
  fun threeGridUniformAndNonUniformExactOrders() {
    // Uniform refinement: r21 = r32 = 2, f(h) = 10 + 2 h^2.
    val uniform = expectOk(
      ConvergenceAnalysis.threeGridRichardson(
        h1 = 0.4, h2 = 0.2, h3 = 0.1,
        f1 = 10.0 + 2.0 * 0.16,
        f2 = 10.0 + 2.0 * 0.04,
        f3 = 10.0 + 2.0 * 0.01,
      ),
    )
    assertEquals(2.0, uniform.observedOrder!!, 1e-10)
    assertEquals(10.0, uniform.extrapolatedValue!!, 1e-10)
    assertEquals(ThreeGridStatus.SOLVED_SCALE_CONSISTENT, uniform.status)

    // Non-uniform refinement: r21 = 1.5, r32 = 2.0, f(h) = 5 + 3 h^2.
    val h1 = 0.3
    val h2 = 0.2
    val h3 = 0.1
    val nonUniform = expectOk(
      ConvergenceAnalysis.threeGridRichardson(
        h1 = h1, h2 = h2, h3 = h3,
        f1 = 5.0 + 3.0 * h1 * h1,
        f2 = 5.0 + 3.0 * h2 * h2,
        f3 = 5.0 + 3.0 * h3 * h3,
      ),
    )
    assertEquals(2.0, nonUniform.observedOrder!!, 1e-10)
    assertEquals(5.0, nonUniform.extrapolatedValue!!, 1e-10)
    assertEquals(ThreeGridStatus.SOLVED_SCALE_CONSISTENT, nonUniform.status)
    // Exact ratio simplifies to |f3| / |f2|.
    val expectedRatio = (5.0 + 3.0 * h3 * h3) / (5.0 + 3.0 * h2 * h2)
    assertEquals(expectedRatio, (nonUniform.scaleConsistencyRatio as RatioValue.Defined).value, 1e-10)
  }

  @Test
  fun threeGridExactQuadraticToZeroMustBeScaleInconsistent() {
    val res = expectOk(
      ConvergenceAnalysis.threeGridRichardson(
        h1 = 4.0, h2 = 2.0, h3 = 1.0,
        f1 = 16.0, f2 = 4.0, f3 = 1.0,
      ),
    )
    assertEquals(2.0, res.observedOrder!!, 1e-10)
    assertEquals(0.0, res.extrapolatedValue!!, 1e-10)
    assertEquals(0.25, (res.scaleConsistencyRatio as RatioValue.Defined).value, 1e-10)
    assertEquals(ThreeGridStatus.SOLVED_SCALE_INCONSISTENT, res.status)
  }

  @Test
  fun threeGridThresholdBracketFailureIterationExhaustionAndZeroSolution() {
    // Non-uniform lower limiting threshold Q(0+) = ln(r21)/ln(r32).
    // With h1=3, h2=2, h3=1 -> r21=1.5, r32=2.0, Q(0+) ~ 0.58496.
    // Pick e21/e32 = 0.5 < Q(0+).
    val belowThreshold = expectOk(
      ConvergenceAnalysis.threeGridRichardson(
        h1 = 3.0, h2 = 2.0, h3 = 1.0,
        f1 = 1.5, f2 = 1.0, f3 = 0.0,
      ),
    )
    assertEquals(ThreeGridStatus.ORDER_BRACKET_FAILED, belowThreshold.status)
    assertNull(belowThreshold.observedOrder)

    // Root outside caller bracket [0.5, 1.5] for true p = 2.0.
    val outsideBracket = expectOk(
      ConvergenceAnalysis.threeGridRichardson(
        h1 = 4.0, h2 = 2.0, h3 = 1.0,
        f1 = 16.0, f2 = 4.0, f3 = 1.0,
        pMin = 0.5,
        pMax = 1.5,
      ),
    )
    assertEquals(ThreeGridStatus.ORDER_BRACKET_FAILED, outsideBracket.status)

    // Oscillatory differences.
    val osc = expectOk(
      ConvergenceAnalysis.threeGridRichardson(
        h1 = 4.0, h2 = 2.0, h3 = 1.0,
        f1 = 1.0, f2 = 0.0, f3 = 0.5,
      ),
    )
    assertEquals(ThreeGridStatus.ORDER_BRACKET_FAILED, osc.status)

    // Iteration exhaustion.
    val exhausted = expectErr(
      ConvergenceAnalysis.threeGridRichardson(
        h1 = 4.0, h2 = 2.0, h3 = 1.0,
        f1 = 16.0, f2 = 4.0, f3 = 1.0,
        maxIterations = 1,
      ),
    )
    assertTrue(exhausted is AnalysisFailure.SolverDidNotConverge)

    // Zero fine solution value -> Undefined GCI, scale inconsistent.
    val zeroF3 = expectOk(
      ConvergenceAnalysis.threeGridRichardson(
        h1 = 4.0, h2 = 2.0, h3 = 1.0,
        f1 = 15.0, f2 = 3.0, f3 = 0.0,
      ),
    )
    assertEquals(2.0, zeroF3.observedOrder!!, 1e-10)
    assertEquals(UndefinedRatioReason.ZERO_REFERENCE, (zeroF3.gci32 as RatioValue.Undefined).reason)
    assertEquals(ThreeGridStatus.SOLVED_SCALE_INCONSISTENT, zeroF3.status)
  }

  @Test
  fun stepSweepAndResidualSummaryWorkAccurately() {
    val steps = doubleArrayOf(0.2, 0.1, 0.05, 0.025)
    val sweep = expectOk(
      ConvergenceAnalysis.finiteDifferenceStepSweep(
        f = { x -> sin(x) },
        x = 0.7,
        reference = kotlin.math.cos(0.7),
        steps = steps,
        scheme = DerivativeScheme.CENTRAL_2,
      ),
    )
    assertEquals(4, sweep.points.size)
    assertEquals(3, sweep.bestIndex)
    assertEquals(2.0, sweep.estimatedOrder!!.slope, 0.05)

    val resid = expectOk(ConvergenceAnalysis.summarizeResiduals(doubleArrayOf(-1.0, 2.0, -2.0)))
    assertEquals(3, resid.count)
    assertEquals(5.0, resid.l1, 1e-15)
    assertEquals(3.0, resid.l2, 1e-15)
    assertEquals(2.0, resid.lInf, 1e-15)
    assertEquals(5.0 / 3.0, resid.meanAbs, 1e-15)
    assertEquals(3.0 / kotlin.math.sqrt(3.0), resid.rms, 1e-15)
    assertEquals(1, resid.maxAbsIndex)
    assertEquals(1.0, resid.minAbs, 1e-15)
    assertEquals(2.0, resid.maxAbs, 1e-15)
    assertTrue(expectErr(ConvergenceAnalysis.summarizeResiduals(doubleArrayOf())) is AnalysisFailure.InvalidInput)
  }
}
