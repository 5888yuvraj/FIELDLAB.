package com.example.physics.math

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.nextDown
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorPropagationTest {

  private fun <T> expectOk(res: AnalysisResult<T>): T {
    assertTrue("Expected Ok but got $res", res is AnalysisResult.Ok)
    return (res as AnalysisResult.Ok<T>).value
  }

  private fun expectErr(res: AnalysisResult<*>): AnalysisFailure {
    assertTrue("Expected Err but got $res", res is AnalysisResult.Err)
    return (res as AnalysisResult.Err).failure
  }

  @Test
  fun elementaryOperationsMatchAnalyticFormulas() {
    val a = UncertainValue(3.0, 0.3)
    val b = UncertainValue(4.0, 0.4)

    val sum = expectOk(ErrorPropagation.add(a, b))
    assertEquals(7.0, sum.value, 1e-15)
    assertEquals(0.5, sum.rssUncertainty, 1e-15)
    assertEquals(0.7, sum.worstCaseUncertainty, 1e-15)
    assertEquals(DerivativeSource.ANALYTIC_OVERRIDE, sum.derivativeSource)

    val diff = expectOk(ErrorPropagation.subtract(a, b))
    assertEquals(-1.0, diff.value, 1e-15)
    assertEquals(0.5, diff.rssUncertainty, 1e-15)
    assertEquals(0.7, diff.worstCaseUncertainty, 1e-15)

    val prod = expectOk(ErrorPropagation.multiply(a, b))
    assertEquals(12.0, prod.value, 1e-15)
    assertEquals(sqrt(1.2 * 1.2 + 1.2 * 1.2), prod.rssUncertainty, 1e-14)
    assertEquals(2.4, prod.worstCaseUncertainty, 1e-14)

    val quot = expectOk(ErrorPropagation.divide(a, b))
    assertEquals(0.75, quot.value, 1e-15)
    assertEquals(0.75 * sqrt(0.1 * 0.1 + 0.1 * 0.1), quot.rssUncertainty, 1e-14)

    val powConst = expectOk(ErrorPropagation.power(UncertainValue(2.0, 0.1), 3.0))
    assertEquals(8.0, powConst.value, 1e-15)
    assertEquals(1.2, powConst.rssUncertainty, 1e-14)

    val powTwo = expectOk(ErrorPropagation.power(UncertainValue(2.0, 0.1), UncertainValue(3.0, 0.2)))
    assertEquals(8.0, powTwo.value, 1e-15)
    val expectedPowRss = sqrt((12.0 * 0.1) * (12.0 * 0.1) + (8.0 * ln(2.0) * 0.2) * (8.0 * ln(2.0) * 0.2))
    assertEquals(expectedPowRss, powTwo.rssUncertainty, 1e-13)

    val sq = expectOk(ErrorPropagation.sqrt(UncertainValue(9.0, 0.6)))
    assertEquals(3.0, sq.value, 1e-15)
    assertEquals(0.1, sq.rssUncertainty, 1e-15)

    val ex = expectOk(ErrorPropagation.exp(UncertainValue(1.0, 0.05)))
    assertEquals(exp(1.0), ex.value, 1e-15)
    assertEquals(0.05 * exp(1.0), ex.rssUncertainty, 1e-14)

    val lo = expectOk(ErrorPropagation.ln(UncertainValue(2.0, 0.1)))
    assertEquals(ln(2.0), lo.value, 1e-15)
    assertEquals(0.05, lo.rssUncertainty, 1e-15)

    val si = expectOk(ErrorPropagation.sin(UncertainValue(PI / 6.0, 0.02)))
    assertEquals(0.5, si.value, 1e-15)
    assertEquals(cos(PI / 6.0) * 0.02, si.rssUncertainty, 1e-15)

    val co = expectOk(ErrorPropagation.cos(UncertainValue(PI / 6.0, 0.02)))
    assertEquals(cos(PI / 6.0), co.value, 1e-15)
    assertEquals(sin(PI / 6.0) * 0.02, co.rssUncertainty, 1e-15)
  }

  @Test
  fun correlatedPropagationPositiveNegativeAndClamping() {
    val x = UncertainValue(5.0, 0.3)
    val y = UncertainValue(2.0, 0.3)

    val pos = expectOk(
      ErrorPropagation.propagate2DCorrelated(
        f = { vx, vy -> vx + vy },
        x = x,
        y = y,
        correlation = 1.0,
        analyticDx = { _, _ -> 1.0 },
        analyticDy = { _, _ -> 1.0 },
      ),
    )
    assertEquals(0.6, pos.rssUncertainty, 1e-15)
    assertEquals(0.6, pos.worstCaseUncertainty, 1e-15)
    assertFalse(pos.clampedNegativeVariance)

    val neg = expectOk(
      ErrorPropagation.propagate2DCorrelated(
        f = { vx, vy -> vx + vy },
        x = x,
        y = y,
        correlation = -1.0,
        analyticDx = { _, _ -> 1.0 },
        analyticDy = { _, _ -> 1.0 },
      ),
    )
    assertEquals(0.0, neg.rssUncertainty, 1e-15)
    assertEquals(0.6, neg.worstCaseUncertainty, 1e-15)
    assertTrue(neg.covarianceTerm < 0.0)

    val half = expectOk(
      ErrorPropagation.propagate2DCorrelated(
        f = { vx, vy -> vx + vy },
        x = UncertainValue(1.0, 1.0),
        y = UncertainValue(1.0, 1.0),
        correlation = -0.5,
      ),
    )
    assertEquals(1.0, half.rssUncertainty, 1e-10)
    assertEquals(sqrt(2.0), half.independentRssUncertainty, 1e-10)
    assertEquals(DerivativeSource.NUMERICAL_FINITE_DIFFERENCE, half.derivativeSource)

    assertTrue(
      expectErr(
        ErrorPropagation.propagate2DCorrelated({ vx, vy -> vx + vy }, x, y, correlation = 1.01),
      ) is AnalysisFailure.InvalidInput,
    )
    assertTrue(
      expectErr(
        ErrorPropagation.propagate2DCorrelated({ vx, vy -> vx + vy }, x, y, correlation = -1.01),
      ) is AnalysisFailure.InvalidInput,
    )
  }

  @Test
  fun correlatedVarianceBoundaryCasesStayNonNegativeWithoutClamping() {
    val oneDown = 1.0.nextDown()
    // Tuple: (ux, uy, dy, rho) — keeps uncertainties valid (>= 0) while testing opposite-sign sensitivity.
    val cases = listOf(
      arrayOf(1.0, 1.0, 1.0, -1.0),
      arrayOf(1.0, oneDown, 1.0, -1.0),
      arrayOf(1.0, oneDown, -1.0, 1.0),
      arrayOf(1.0, 0.75.nextDown(), 1.0, -1.0),
      arrayOf(1.0, 0.5, 1.0, -1.0),
    )
    for (c in cases) {
      val ux = c[0]
      val uy = c[1]
      val dy = c[2]
      val rho = c[3]
      val res = expectOk(
        ErrorPropagation.propagate2DCorrelated(
          f = { vx, vy -> vx + dy * vy },
          x = UncertainValue(0.0, ux),
          y = UncertainValue(0.0, uy),
          correlation = rho,
          analyticDx = { _, _ -> 1.0 },
          analyticDy = { _, _ -> dy },
        ),
      )
      assertTrue("Expected variance >= 0 for ($ux, $uy, dy=$dy, rho=$rho), got ${res.variance}", res.variance >= 0.0)
      assertTrue("Expected rss >= 0 for ($ux, $uy, dy=$dy, rho=$rho), got ${res.rssUncertainty}", res.rssUncertainty >= 0.0)
      assertFalse(
        "Valid IEEE-754 binary64 inputs should not require clamping for ($ux, $uy, dy=$dy, rho=$rho)",
        res.clampedNegativeVariance,
      )
    }
  }

  @Test
  fun domainErrorsZeroUncertaintiesInvalidInputsAndOverflow() {
    assertTrue(expectErr(ErrorPropagation.divide(UncertainValue(1.0, 0.1), UncertainValue(0.0, 0.1))) is AnalysisFailure.DivisionByZero)
    assertTrue(expectErr(ErrorPropagation.sqrt(UncertainValue(-1.0, 0.1))) is AnalysisFailure.DomainError)
    assertTrue(expectErr(ErrorPropagation.sqrt(UncertainValue(0.0, 0.1))) is AnalysisFailure.DerivativeUnavailable)
    assertTrue(expectErr(ErrorPropagation.ln(UncertainValue(0.0, 0.1))) is AnalysisFailure.DomainError)
    assertTrue(expectErr(ErrorPropagation.ln(UncertainValue(-2.0, 0.1))) is AnalysisFailure.DomainError)
    assertTrue(expectErr(ErrorPropagation.power(UncertainValue(-2.0, 0.1), 0.5)) is AnalysisFailure.DomainError)
    assertTrue(expectErr(ErrorPropagation.power(UncertainValue(0.0, 0.1), -1.0)) is AnalysisFailure.DomainError)
    assertTrue(expectErr(ErrorPropagation.power(UncertainValue(0.0, 0.1), 0.5)) is AnalysisFailure.DerivativeUnavailable)
    assertTrue(expectErr(ErrorPropagation.power(UncertainValue(-1.0, 0.1), UncertainValue(2.0, 0.1))) is AnalysisFailure.DomainError)
    assertTrue(expectErr(ErrorPropagation.exp(UncertainValue(1000.0, 0.1))) is AnalysisFailure.NonFiniteOutput)
    assertTrue(expectErr(ErrorPropagation.add(UncertainValue(1.0, -0.1), UncertainValue(1.0, 0.1))) is AnalysisFailure.InvalidInput)
    assertTrue(expectErr(ErrorPropagation.add(UncertainValue(Double.NaN, 0.1), UncertainValue(1.0, 0.1))) is AnalysisFailure.NonFiniteInput)

    val exactZero = expectOk(ErrorPropagation.multiply(UncertainValue(5.0, 0.0), UncertainValue(3.0, 0.0)))
    assertEquals(15.0, exactZero.value, 0.0)
    assertEquals(0.0, exactZero.rssUncertainty, 0.0)
    assertEquals(0.0, exactZero.worstCaseUncertainty, 0.0)
  }

  @Test
  fun allOrNothingOverridesFiniteDifferenceFallbackAndDefensiveCopies() {
    val partial2D = expectErr(
      ErrorPropagation.propagate2D(
        f = { x, y -> x * y },
        x = UncertainValue(2.0, 0.1),
        y = UncertainValue(3.0, 0.2),
        analyticDx = { _, y -> y },
        analyticDy = null,
      ),
    )
    assertTrue(partial2D is AnalysisFailure.InvalidInput)

    val partial3D = expectErr(
      ErrorPropagation.propagate3D(
        f = { x, y, z -> x + y + z },
        x = UncertainValue(1.0, 0.1),
        y = UncertainValue(2.0, 0.1),
        z = UncertainValue(3.0, 0.1),
        analyticDx = { _, _, _ -> 1.0 },
      ),
    )
    assertTrue(partial3D is AnalysisFailure.InvalidInput)

    val numeric3D = expectOk(
      ErrorPropagation.propagate3D(
        f = { x, y, z -> x * x + y * z },
        x = UncertainValue(2.0, 0.1),
        y = UncertainValue(3.0, 0.2),
        z = UncertainValue(4.0, 0.1),
      ),
    )
    assertEquals(DerivativeSource.NUMERICAL_FINITE_DIFFERENCE, numeric3D.derivativeSource)
    assertEquals(4.0, numeric3D.sensitivities[0], 1e-9)
    assertEquals(4.0, numeric3D.sensitivities[1], 1e-9)
    assertEquals(3.0, numeric3D.sensitivities[2], 1e-9)

    // Mutate the coordinate array inside f to prove propagateND passes defensive copies.
    val nd = expectOk(
      ErrorPropagation.propagateND(
        f = { arr ->
          val res = 2.0 * arr[0] + 3.0 * arr[1]
          arr[0] = 999.0
          arr[1] = -999.0
          res
        },
        inputs = listOf(UncertainValue(1.0, 0.3), UncertainValue(2.0, 0.4)),
      ),
    )
    assertEquals(8.0, nd.value, 1e-12)
    assertEquals(2.0, nd.sensitivities[0], 1e-9)
    assertEquals(3.0, nd.sensitivities[1], 1e-9)
    assertEquals(sqrt(0.6 * 0.6 + 1.2 * 1.2), nd.rssUncertainty, 1e-9)
  }

  @Test
  fun conditionNumberElasticityAndExceptionPropagation() {
    val cubic = expectOk(ErrorPropagation.conditionNumber1D({ x -> x * x * x }, x = 2.5))
    assertEquals(3.0, (cubic.relativeSensitivity as RatioValue.Defined).value, 1e-9)
    assertEquals(3.0, (cubic.conditionNumber as RatioValue.Defined).value, 1e-9)

    val zeroVal = expectOk(
      ErrorPropagation.conditionNumber1D({ x -> x - 2.0 }, x = 2.0, analyticDerivative = { 1.0 }),
    )
    assertEquals(
      UndefinedRatioReason.ZERO_FUNCTION_VALUE,
      (zeroVal.relativeSensitivity as RatioValue.Undefined).reason,
    )
    assertEquals(
      UndefinedRatioReason.ZERO_FUNCTION_VALUE,
      (zeroVal.conditionNumber as RatioValue.Undefined).reason,
    )

    var threw = false
    try {
      ErrorPropagation.propagate1D({ throw IllegalStateException("boom") }, UncertainValue(1.0, 0.1))
    } catch (e: IllegalStateException) {
      threw = e.message == "boom"
    }
    assertTrue("Caller exception must propagate untouched", threw)
  }
}
