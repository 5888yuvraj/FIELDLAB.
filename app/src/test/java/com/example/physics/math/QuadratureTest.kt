package com.example.physics.math

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuadratureTest {

  private fun expectSucceeded(result: QuadratureResult<Double>): QuadratureResult.Succeeded<Double> {
    assertTrue("Expected Succeeded but got $result", result is QuadratureResult.Succeeded)
    return result as QuadratureResult.Succeeded<Double>
  }

  private fun expectFailed(result: QuadratureResult<Double>): QuadratureResult.Failed {
    assertTrue("Expected Failed but got $result", result is QuadratureResult.Failed)
    return result as QuadratureResult.Failed
  }

  @Test
  fun compositeTrapezoidExactForLinearAndUnavailableEstimate() {
    var calls = 0
    val res = expectSucceeded(
      Quadrature.compositeTrapezoid(
        f = { x -> calls++; 3.0 * x - 2.0 },
        a = 1.0,
        b = 5.0,
        subintervals = 4,
      ),
    )
    assertEquals(28.0, res.value, 1e-13)
    assertEquals(QuadratureErrorEstimate.Unavailable, res.errorEstimate)
    assertNull(res.estimatedError)
    assertEquals(5, res.evaluationCount)
    assertEquals(5, calls)
  }

  @Test
  fun compositeTrapezoidReversedBoundsNegates() {
    val fwd = expectSucceeded(Quadrature.compositeTrapezoid({ x -> x * x }, 0.0, 2.0, 100))
    val rev = expectSucceeded(Quadrature.compositeTrapezoid({ x -> x * x }, 2.0, 0.0, 100))
    assertEquals(-fwd.value, rev.value, 1e-15)
    assertEquals(8.0 / 3.0, fwd.value, 1e-3)
  }

  @Test
  fun compositeSimpson13ExactForCubicAndValidatesSubintervals() {
    val res = expectSucceeded(
      Quadrature.compositeSimpson13(
        f = { x -> 4.0 * x * x * x - 3.0 * x * x + 2.0 * x - 1.0 },
        a = -1.0,
        b = 3.0,
        subintervals = 2,
      ),
    )
    // Antiderivative: x^4 - x^3 + x^2 - x -> (81-27+9-3) - (1+1+1+1) = 60 - 4 = 56
    assertEquals(56.0, res.value, 1e-12)
    assertEquals(QuadratureErrorEstimate.Unavailable, res.errorEstimate)
    assertNull(res.estimatedError)
    assertEquals(3, res.evaluationCount)

    val oddFail = expectFailed(Quadrature.compositeSimpson13({ it }, 0.0, 1.0, 3))
    assertTrue(oddFail.failure is MathFailure.InvalidParameters)
    val smallFail = expectFailed(Quadrature.compositeSimpson13({ it }, 0.0, 1.0, 0))
    assertTrue(smallFail.failure is MathFailure.InvalidParameters)
  }

  @Test
  fun compositeSimpson38ExactForCubicAndValidatesSubintervals() {
    val res = expectSucceeded(
      Quadrature.compositeSimpson38(
        f = { x -> 2.0 * x * x * x - x * x + 5.0 },
        a = 0.0,
        b = 3.0,
        subintervals = 3,
      ),
    )
    // Antiderivative: 0.5 x^4 - (1/3)x^3 + 5x -> 40.5 - 9 + 15 = 46.5
    assertEquals(46.5, res.value, 1e-12)
    assertEquals(QuadratureErrorEstimate.Unavailable, res.errorEstimate)
    assertNull(res.estimatedError)
    assertEquals(4, res.evaluationCount)

    val badFail = expectFailed(Quadrature.compositeSimpson38({ it }, 0.0, 1.0, 4))
    assertTrue(badFail.failure is MathFailure.InvalidParameters)
    val sinRes = expectSucceeded(Quadrature.compositeSimpson38({ x -> sin(x) }, 0.0, PI, 6))
    // O(h^4) truncation error for n=6 on [0, pi] is ~2.01e-3; n=12 drops it by ~16x to ~1.25e-4.
    assertEquals(2.0, sinRes.value, 3e-3)
    assertEquals(7, sinRes.evaluationCount)
    val sinFine = expectSucceeded(Quadrature.compositeSimpson38({ x -> sin(x) }, 0.0, PI, 12))
    assertEquals(2.0, sinFine.value, 1e-3)
    assertEquals(13, sinFine.evaluationCount)
  }

  @Test
  fun allEightGaussLegendreOrdersExactUpToDegree2pMinus1() {
    for (order in GaussLegendreOrder.entries) {
      val exactDegree = 2 * order.points - 1
      var calls = 0
      val resEven = expectSucceeded(
        Quadrature.gaussLegendre(
          f = { x -> calls++; x.pow(exactDegree - 1) },
          a = -1.0,
          b = 1.0,
          order = order,
          subintervals = 1,
        ),
      )
      val expectedEven = 2.0 / exactDegree.toDouble()
      assertEquals("Order $order degree ${exactDegree - 1}", expectedEven, resEven.value, 1e-12)
      assertEquals(QuadratureErrorEstimate.Unavailable, resEven.errorEstimate)
      assertNull(resEven.estimatedError)
      assertEquals(order.points, resEven.evaluationCount)
      assertEquals(order.points, calls)

      // Shifted interval degree 2p - 1 polynomial (non-zero integral).
      val resOdd = expectSucceeded(
        Quadrature.gaussLegendre(
          f = { x -> x.pow(exactDegree) },
          a = 0.0,
          b = 1.0,
          order = order,
          subintervals = 1,
        ),
      )
      val expectedOdd = 1.0 / (exactDegree + 1).toDouble()
      assertEquals("Order $order degree $exactDegree on [0,1]", expectedOdd, resOdd.value, 1e-12)
    }
  }

  @Test
  fun gaussLegendreCompositeAndReversedBounds() {
    val fwd = expectSucceeded(Quadrature.gaussLegendre({ x -> exp(x) }, 0.0, 2.0, GaussLegendreOrder.N4, 4))
    val rev = expectSucceeded(Quadrature.gaussLegendre({ x -> exp(x) }, 2.0, 0.0, GaussLegendreOrder.N4, 4))
    // Theoretical GL4 error on exp(x) over [0, 2] with 4 panels is ~1.4e-11.
    assertEquals(exp(2.0) - 1.0, fwd.value, 1e-10)
    assertEquals(-fwd.value, rev.value, 1e-14)
    assertEquals(16, fwd.evaluationCount)
    assertEquals(QuadratureErrorEstimate.Unavailable, fwd.errorEstimate)
  }

  @Test
  fun equalBoundsReturnExactZeroMeasureWithoutCallingIntegrand() {
    var calls = 0
    val f: (Double) -> Double = { calls++; it * it }
    val results = listOf(
      Quadrature.compositeTrapezoid(f, 2.5, 2.5, 4),
      Quadrature.compositeSimpson13(f, 2.5, 2.5, 4),
      Quadrature.compositeSimpson38(f, 2.5, 2.5, 3),
      Quadrature.gaussLegendre(f, 2.5, 2.5, GaussLegendreOrder.N8, 2),
      Quadrature.adaptiveSimpson(f, 2.5, 2.5, absTol = 1e-8, relTol = 1e-8),
    )
    for (raw in results) {
      val res = expectSucceeded(raw)
      assertEquals(0.0, res.value, 0.0)
      assertEquals(QuadratureErrorEstimate.ExactZeroMeasure, res.errorEstimate)
      assertEquals(0.0, res.estimatedError!!, 0.0)
      assertEquals(0, res.evaluationCount)
    }
    assertEquals(0, calls)
  }

  @Test
  fun adaptiveSimpsonExactCubicReturnsAdaptiveHeuristicZeroNotExactZeroMeasure() {
    var calls = 0
    val res = expectSucceeded(
      Quadrature.adaptiveSimpson(
        f = { x -> calls++; x * x * x - 2.0 * x * x + x + 1.0 },
        a = 0.0,
        b = 2.0,
        absTol = 1e-10,
        relTol = 1e-10,
      ),
    )
    // Antiderivative: x^4/4 - 2x^3/3 + x^2/2 + x -> 4 - 16/3 + 2 + 2 = 8/3
    assertEquals(8.0 / 3.0, res.value, 1e-12)
    assertTrue(res.errorEstimate is QuadratureErrorEstimate.AdaptiveHeuristic)
    assertEquals(0.0, (res.errorEstimate as QuadratureErrorEstimate.AdaptiveHeuristic).value, 1e-14)
    assertEquals(5, res.evaluationCount)
    assertEquals(5, calls)
  }

  @Test
  fun adaptiveSimpsonCancellationSensitiveCosOnFullPeriodUsesL1Scale() {
    // ∫_0^{2π} cos(x) dx = 0 exactly, yet root L¹ scale I_abs0 > 0 and S1 != S2, so adaptive refinement engages.
    var calls = 0
    val res = expectSucceeded(
      Quadrature.adaptiveSimpson(
        f = { x -> calls++; cos(x) },
        a = 0.0,
        b = 2.0 * PI,
        absTol = 0.0,
        relTol = 1e-8,
      ),
    )
    assertEquals(0.0, res.value, 1e-7)
    assertTrue(res.errorEstimate is QuadratureErrorEstimate.AdaptiveHeuristic)
    assertTrue("Expected subdivision despite 0 final integral, got $calls calls", calls > 5)
    assertEquals(calls, res.evaluationCount)

    // Known heuristic limitation: odd-symmetric sin(x) at [0, π/2, π, 3π/2, 2π] gives S1 = S2 = 0 in 5 calls.
    val symSin = expectSucceeded(Quadrature.adaptiveSimpson({ x -> sin(x) }, 0.0, 2.0 * PI, 0.0, 1e-8))
    assertEquals(0.0, symSin.value, 1e-15)
    assertEquals(5, symSin.evaluationCount)
    assertTrue(symSin.errorEstimate is QuadratureErrorEstimate.AdaptiveHeuristic)

    // Reversed bounds negate cleanly.
    val rev = expectSucceeded(Quadrature.adaptiveSimpson({ x -> sin(x) + 1.0 }, 2.0 * PI, 0.0, 1e-9, 1e-9))
    assertEquals(-2.0 * PI, rev.value, 1e-9)
  }

  @Test
  fun adaptiveSimpsonAccurateForSmoothTranscendentalAndNarrowGaussian() {
    val res1 = expectSucceeded(Quadrature.adaptiveSimpson({ x -> exp(-x * x) }, 0.0, 1.0, 1e-10, 1e-10))
    // Known erf(1) * sqrt(pi)/2 ≈ 0.746824132812427
    assertEquals(0.746824132812427, res1.value, 1e-9)
    assertTrue(res1.errorEstimate is QuadratureErrorEstimate.AdaptiveHeuristic)

    val revRes = expectSucceeded(Quadrature.adaptiveSimpson({ x -> cos(x) }, 0.0, 0.5 * PI, 1e-10, 1e-10))
    assertEquals(1.0, revRes.value, 1e-10)
  }

  @Test
  fun adaptiveSimpsonEvaluationBudgetExhaustionFinalizesWholeInterval() {
    var calls = 0
    val res = expectFailed(
      Quadrature.adaptiveSimpson(
        f = { x -> calls++; sin(10.0 * x) + 1.0 },
        a = 0.0,
        b = 1.0,
        absTol = 1e-12,
        relTol = 1e-12,
        maxDepth = 20,
        maxEvaluations = 17,
      ),
    )
    assertTrue("Expected EvaluationLimitExceeded but got ${res.failure}", res.failure is MathFailure.EvaluationLimitExceeded)
    val failure = res.failure as MathFailure.EvaluationLimitExceeded
    assertTrue(failure.evaluationCount <= 17)
    assertEquals(calls, failure.evaluationCount)
    assertTrue(failure.bestEstimate.isFinite())
    assertTrue(failure.estimatedError.isFinite() && failure.estimatedError >= 0.0)
    // Whole interval integral of (sin(10x) + 1) on [0,1] ≈ 1.1839; bestEstimate should cover [0,1], not a sub-fragment.
    assertTrue("bestEstimate should reflect whole interval [0,1], got ${failure.bestEstimate}", failure.bestEstimate > 0.5 && failure.bestEstimate < 2.0)
  }

  @Test
  fun adaptiveSimpsonRecursionLimitExhaustionFinalizesWholeInterval() {
    var calls = 0
    val res = expectFailed(
      Quadrature.adaptiveSimpson(
        f = { x -> calls++; if (x < 0.5) 0.0 else 1.0 },
        a = 0.0,
        b = 1.0,
        absTol = 1e-10,
        relTol = 1e-10,
        maxDepth = 2,
        maxEvaluations = 1000,
      ),
    )
    assertTrue("Expected RecursionLimitExceeded but got ${res.failure}", res.failure is MathFailure.RecursionLimitExceeded)
    val failure = res.failure as MathFailure.RecursionLimitExceeded
    assertEquals(calls, failure.evaluationCount)
    assertTrue(failure.bestEstimate.isFinite())
    assertTrue(failure.bestEstimate > 0.2 && failure.bestEstimate < 0.8)
    assertTrue(failure.estimatedError >= 0.0)
  }

  @Test
  fun adaptiveSimpsonRejectsInvalidParametersBeforeCallingIntegrand() {
    var calls = 0
    val f: (Double) -> Double = { calls++; it }
    assertTrue(expectFailed(Quadrature.adaptiveSimpson(f, 0.0, 1.0, 0.0, 0.0)).failure is MathFailure.InvalidParameters)
    assertTrue(expectFailed(Quadrature.adaptiveSimpson(f, 0.0, 1.0, -1e-6, 1e-6)).failure is MathFailure.InvalidParameters)
    assertTrue(expectFailed(Quadrature.adaptiveSimpson(f, 0.0, 1.0, 1e-6, Double.NaN)).failure is MathFailure.InvalidParameters)
    assertTrue(expectFailed(Quadrature.adaptiveSimpson(f, 0.0, 1.0, 1e-6, 1e-6, maxDepth = 0)).failure is MathFailure.InvalidParameters)
    assertTrue(expectFailed(Quadrature.adaptiveSimpson(f, 0.0, 1.0, 1e-6, 1e-6, maxEvaluations = 4)).failure is MathFailure.InvalidParameters)
    assertTrue(expectFailed(Quadrature.adaptiveSimpson(f, Double.NaN, 1.0)).failure is MathFailure.InvalidInterval)
    assertTrue(expectFailed(Quadrature.adaptiveSimpson(f, 0.0, Double.POSITIVE_INFINITY)).failure is MathFailure.InvalidInterval)
    assertEquals(0, calls)
  }

  @Test
  fun adaptiveSimpsonNonFiniteTakesPrecedenceOverBudgetFailure() {
    val res = expectFailed(
      Quadrature.adaptiveSimpson(
        f = { x -> if (abs(x - 0.5) < 1e-9) Double.NaN else 1.0 },
        a = 0.0,
        b = 1.0,
        absTol = 1e-12,
        relTol = 1e-12,
        maxDepth = 1,
        maxEvaluations = 5,
      ),
    )
    assertTrue(res.failure is MathFailure.NonFiniteEvaluation)
  }

  @Test
  fun integrate2DAnd3DExactPolynomialsAndZeroThickness() {
    val res2 = expectSucceeded(
      Quadrature.integrate2D(
        f = { x, y -> x * x * y + 3.0 * y * y },
        xMin = 0.0, xMax = 2.0,
        yMin = -1.0, yMax = 3.0,
        order = GaussLegendreOrder.N3,
        xPanels = 1, yPanels = 1,
      ),
    )
    // ∫_0^2 x^2 dx * ∫_-1^3 y dy + 2 * ∫_-1^3 3 y^2 dy = (8/3)*4 + 2*28 = 32/3 + 56 = 200/3
    assertEquals(200.0 / 3.0, res2.value, 1e-12)
    assertEquals(QuadratureErrorEstimate.Unavailable, res2.errorEstimate)
    assertEquals(9, res2.evaluationCount)

    val res3 = expectSucceeded(
      Quadrature.integrate3D(
        f = { x, y, z -> x + y * y + z * z * z },
        xMin = 0.0, xMax = 1.0,
        yMin = 0.0, yMax = 2.0,
        zMin = 0.0, zMax = 3.0,
        order = GaussLegendreOrder.N3,
        xPanels = 1, yPanels = 1, zPanels = 1,
      ),
    )
    // 0.5*2*3 + 1*(8/3)*3 + 1*2*(81/4) = 3 + 8 + 40.5 = 51.5
    assertEquals(51.5, res3.value, 1e-12)
    assertEquals(QuadratureErrorEstimate.Unavailable, res3.errorEstimate)
    assertEquals(27, res3.evaluationCount)

    var calls = 0
    val zero2 = expectSucceeded(
      Quadrature.integrate2D({ _, _ -> calls++; 1.0 }, 1.0, 1.0, 0.0, 5.0),
    )
    assertEquals(0.0, zero2.value, 0.0)
    assertEquals(QuadratureErrorEstimate.ExactZeroMeasure, zero2.errorEstimate)
    assertEquals(0, zero2.evaluationCount)
    val zero3 = expectSucceeded(
      Quadrature.integrate3D({ _, _, _ -> calls++; 1.0 }, 0.0, 1.0, 2.0, 2.0, 0.0, 1.0),
    )
    assertEquals(0.0, zero3.value, 0.0)
    assertEquals(QuadratureErrorEstimate.ExactZeroMeasure, zero3.errorEstimate)
    assertEquals(0, calls)

    // Descending bounds rejected.
    assertTrue(expectFailed(Quadrature.integrate2D({ _, _ -> 1.0 }, 2.0, 1.0, 0.0, 1.0)).failure is MathFailure.InvalidInterval)
    assertTrue(expectFailed(Quadrature.integrate3D({ _, _, _ -> 1.0 }, 0.0, 1.0, 0.0, 1.0, 3.0, 1.0)).failure is MathFailure.InvalidInterval)
  }

  @Test
  fun neumaierCompensatedSumPreservesSmallTerms() {
    val arr = doubleArrayOf(1.0, 1e100, 1.0, -1e100)
    assertEquals(2.0, neumaierSum(arr)!!, 0.0)
    assertNull(neumaierSum(doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE)))
    assertNull(neumaierSum(doubleArrayOf(1.0, Double.NaN)))
  }

  @Test(expected = IllegalArgumentException::class)
  fun adaptiveHeuristicRejectsNegativeValue() {
    QuadratureErrorEstimate.AdaptiveHeuristic(-1e-12)
  }

  @Test(expected = IllegalArgumentException::class)
  fun adaptiveHeuristicRejectsNaN() {
    QuadratureErrorEstimate.AdaptiveHeuristic(Double.NaN)
  }

  @Test
  fun nonFiniteIntegrandFailsExplicitlyAcrossFixedRules() {
    val f: (Double) -> Double = { x -> if (x > 0.4) Double.POSITIVE_INFINITY else 1.0 }
    assertTrue(expectFailed(Quadrature.compositeTrapezoid(f, 0.0, 1.0, 4)).failure is MathFailure.NonFiniteEvaluation)
    assertTrue(expectFailed(Quadrature.compositeSimpson13(f, 0.0, 1.0, 4)).failure is MathFailure.NonFiniteEvaluation)
    assertTrue(expectFailed(Quadrature.compositeSimpson38(f, 0.0, 1.0, 3)).failure is MathFailure.NonFiniteEvaluation)
    assertTrue(expectFailed(Quadrature.gaussLegendre(f, 0.0, 1.0, GaussLegendreOrder.N4)).failure is MathFailure.NonFiniteEvaluation)
  }
}
