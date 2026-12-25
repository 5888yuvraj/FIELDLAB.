package com.example.physics.math

import kotlin.math.ln
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorMetricsTest {

  private fun <T> expectOk(res: AnalysisResult<T>): T {
    assertTrue("Expected Ok but got $res", res is AnalysisResult.Ok)
    return (res as AnalysisResult.Ok<T>).value
  }

  private fun expectErr(res: AnalysisResult<*>): AnalysisFailure {
    assertTrue("Expected Err but got $res", res is AnalysisResult.Err)
    return (res as AnalysisResult.Err).failure
  }

  private fun expectDefined(ratio: RatioValue): Double {
    assertTrue("Expected Defined but got $ratio", ratio is RatioValue.Defined)
    return (ratio as RatioValue.Defined).value
  }

  private fun expectUndefined(ratio: RatioValue): UndefinedRatioReason {
    assertTrue("Expected Undefined but got $ratio", ratio is RatioValue.Undefined)
    return (ratio as RatioValue.Undefined).reason
  }

  @Test
  fun zeroReferenceRelativeAndPercentageErrorsAreUndefined() {
    val scalar = expectOk(ErrorMetrics.scalarError(1.5, 0.0))
    assertEquals(1.5, scalar.signedError, 0.0)
    assertEquals(1.5, scalar.absoluteError, 0.0)
    assertEquals(UndefinedRatioReason.ZERO_REFERENCE, expectUndefined(scalar.relativeError))
    assertEquals(UndefinedRatioReason.ZERO_REFERENCE, expectUndefined(scalar.percentageError))
    assertEquals(2.0, expectDefined(scalar.symmetricRelativeError), 1e-15)
  }

  @Test
  fun symmetricRelativeErrorSafeNearOverflowAndBounded() {
    val extreme = expectDefined(expectOk(ErrorMetrics.symmetricRelativeError(1e308, -1e308)))
    assertEquals(2.0, extreme, 1e-15)

    val identical = expectDefined(expectOk(ErrorMetrics.symmetricRelativeError(-1e308, -1e308)))
    assertEquals(0.0, identical, 0.0)

    val bothZero = expectUndefined(expectOk(ErrorMetrics.symmetricRelativeError(0.0, -0.0)))
    assertEquals(UndefinedRatioReason.ZERO_DENOMINATOR, bothZero)

    val tinySubnormals = expectDefined(
      expectOk(ErrorMetrics.symmetricRelativeError(Double.MIN_VALUE, -Double.MIN_VALUE)),
    )
    assertEquals(2.0, tinySubnormals, 1e-15)

    val regular = expectDefined(expectOk(ErrorMetrics.symmetricRelativeError(10.0, 6.0)))
    assertEquals(0.5, regular, 1e-15)
    assertTrue(regular in 0.0..2.0)

    val scalarOverflow = expectErr(ErrorMetrics.scalarError(1e308, -1e308))
    assertTrue(scalarOverflow is AnalysisFailure.NonFiniteOutput)
  }

  @Test
  fun ulpDistanceSignedZeroAndExtremeFiniteBoundaries() {
    assertEquals(0UL, expectOk(ErrorMetrics.ulpDistance(-0.0, +0.0)))
    assertEquals(1UL, expectOk(ErrorMetrics.ulpDistance(-Double.MIN_VALUE, +0.0)))
    assertEquals(1UL, expectOk(ErrorMetrics.ulpDistance(+0.0, Double.MIN_VALUE)))
    assertEquals(2UL, expectOk(ErrorMetrics.ulpDistance(-Double.MIN_VALUE, Double.MIN_VALUE)))
    assertEquals(1UL, expectOk(ErrorMetrics.ulpDistance(1.0, 1.0 + MathTolerances.MACHINE_EPSILON_DOUBLE)))

    val fullSpan = expectOk(ErrorMetrics.ulpDistance(-Double.MAX_VALUE, Double.MAX_VALUE))
    assertEquals(0xFFDFFFFFFFFFFFFEUL, fullSpan)
    assertEquals(fullSpan, expectOk(ErrorMetrics.ulpDistance(Double.MAX_VALUE, -Double.MAX_VALUE)))

    assertTrue(expectOk(ErrorMetrics.isWithinUlps(1.0, 1.0 + MathTolerances.MACHINE_EPSILON_DOUBLE, 1UL)))
    assertFalse(expectOk(ErrorMetrics.isWithinUlps(1.0, 1.0 + 2.0 * MathTolerances.MACHINE_EPSILON_DOUBLE, 1UL)))

    assertTrue(expectErr(ErrorMetrics.ulpDistance(Double.NaN, 0.0)) is AnalysisFailure.NonFiniteInput)
    assertTrue(expectErr(ErrorMetrics.ulpDistance(Double.POSITIVE_INFINITY, 0.0)) is AnalysisFailure.NonFiniteInput)
    assertTrue(expectErr(ErrorMetrics.ulpDistance(0.0, Double.NEGATIVE_INFINITY)) is AnalysisFailure.NonFiniteInput)
  }

  @Test
  fun vectorErrorNormsHandleExtremeScalesAndValidation() {
    val summary = expectOk(
      ErrorMetrics.vectorError(
        actual = doubleArrayOf(3e200, 4e200),
        reference = doubleArrayOf(0.0, 0.0),
      ),
    )
    assertEquals(2, summary.dimension)
    assertEquals(7e200, summary.absL1, 1e186)
    assertEquals(5e200, summary.absL2, 1e186)
    assertEquals(4e200, summary.absLInf, 0.0)
    assertEquals(UndefinedRatioReason.ZERO_REFERENCE, expectUndefined(summary.relL1))
    assertEquals(UndefinedRatioReason.ZERO_REFERENCE, expectUndefined(summary.relL2))
    assertEquals(UndefinedRatioReason.ZERO_REFERENCE, expectUndefined(summary.relLInf))

    val tiny = expectOk(
      ErrorMetrics.vectorError(
        actual = doubleArrayOf(3e-200, 4e-200),
        reference = doubleArrayOf(6e-200, 8e-200),
      ),
    )
    assertEquals(5e-200, tiny.absL2, 1e-214)
    assertEquals(0.5, expectDefined(tiny.relL2), 1e-14)

    assertTrue(expectErr(ErrorMetrics.vectorError(doubleArrayOf(), doubleArrayOf())) is AnalysisFailure.InvalidInput)
    assertTrue(expectErr(ErrorMetrics.vectorError(doubleArrayOf(1.0), doubleArrayOf(1.0, 2.0))) is AnalysisFailure.DimensionMismatch)
    assertTrue(expectErr(ErrorMetrics.vectorError(doubleArrayOf(Double.NaN), doubleArrayOf(1.0))) is AnalysisFailure.NonFiniteInput)
  }

  @Test
  fun cancellationDiagnosticsZeroMagnitudeAndExactCancellation() {
    val allZero = expectOk(ErrorMetrics.diagnoseCancellation(doubleArrayOf(0.0, -0.0)))
    assertEquals(0.0, allZero.compensatedSum, 0.0)
    assertEquals(0.0, allZero.maxTermMagnitude, 0.0)
    assertEquals(0.0, allZero.scaledMagnitudeSum, 0.0)
    assertEquals(0.0, allZero.magnitudeSum!!, 0.0)
    assertEquals(UndefinedRatioReason.ZERO_MAGNITUDE_SUM, expectUndefined(allZero.logCancellationFactor))
    assertEquals(UndefinedRatioReason.ZERO_MAGNITUDE_SUM, expectUndefined(allZero.cancellationFactor))
    assertEquals(UndefinedRatioReason.ZERO_MAGNITUDE_SUM, expectUndefined(allZero.estimatedBitsLost))
    assertEquals(UndefinedRatioReason.ZERO_MAGNITUDE_SUM, expectUndefined(allZero.estimatedDigitsLost))

    val exactCancel = expectOk(ErrorMetrics.diagnoseCancellation(doubleArrayOf(1e200, -1e200)))
    assertEquals(0.0, exactCancel.compensatedSum, 0.0)
    assertEquals(1e200, exactCancel.maxTermMagnitude, 0.0)
    assertEquals(2.0, exactCancel.scaledMagnitudeSum, 0.0)
    assertEquals(2e200, exactCancel.magnitudeSum!!, 1e186)
    assertEquals(UndefinedRatioReason.ZERO_DENOMINATOR, expectUndefined(exactCancel.logCancellationFactor))
    assertEquals(UndefinedRatioReason.ZERO_DENOMINATOR, expectUndefined(exactCancel.cancellationFactor))
    assertEquals(UndefinedRatioReason.ZERO_DENOMINATOR, expectUndefined(exactCancel.estimatedBitsLost))
    assertEquals(UndefinedRatioReason.ZERO_DENOMINATOR, expectUndefined(exactCancel.estimatedDigitsLost))
  }

  @Test
  fun cancellationDiagnosticsSevereFiniteFactorCase() {
    val diag = expectOk(ErrorMetrics.diagnoseCancellation(doubleArrayOf(1e200, 1.0, -1e200)))
    assertEquals(1.0, diag.compensatedSum, 0.0)
    assertEquals(1e200, diag.maxTermMagnitude, 0.0)
    assertEquals(2.0, diag.scaledMagnitudeSum, 1e-15)
    assertEquals(2e200, diag.magnitudeSum!!, 1e186)

    val expectedLnC = 200.0 * ln(10.0) + ln(2.0)
    val lnC = expectDefined(diag.logCancellationFactor)
    assertEquals(expectedLnC, lnC, 1e-12)

    val bits = expectDefined(diag.estimatedBitsLost)
    val digits = expectDefined(diag.estimatedDigitsLost)
    assertTrue(bits.isFinite() && bits >= 0.0)
    assertTrue(digits.isFinite() && digits >= 0.0)
    assertEquals(expectedLnC / ln(2.0), bits, 1e-11)
    assertEquals(expectedLnC / ln(10.0), digits, 1e-11)

    // 2e200 is strictly representable in binary64 (lnC ~ 461.21 < ln(Double.MAX_VALUE) ~ 709.78).
    val factor = expectDefined(diag.cancellationFactor)
    assertEquals(2e200, factor, 1e186)
  }

  @Test
  fun cancellationDiagnosticsOverflowingFactorWithFiniteAndUnrepresentableMagnitudeSum() {
    val finiteMag = expectOk(ErrorMetrics.diagnoseCancellation(doubleArrayOf(1e200, 1e-120, -1e200)))
    assertEquals(1e-120, finiteMag.compensatedSum, 0.0)
    assertEquals(1e200, finiteMag.maxTermMagnitude, 0.0)
    assertEquals(2.0, finiteMag.scaledMagnitudeSum, 1e-15)
    assertEquals(2e200, finiteMag.magnitudeSum!!, 1e186)
    assertEquals(320.0 * ln(10.0) + ln(2.0), expectDefined(finiteMag.logCancellationFactor), 1e-11)
    assertEquals(320.0 + ln(2.0) / ln(10.0), expectDefined(finiteMag.estimatedDigitsLost), 1e-11)
    assertEquals(UndefinedRatioReason.OVERFLOW, expectUndefined(finiteMag.cancellationFactor))

    val overflowMag = expectOk(ErrorMetrics.diagnoseCancellation(doubleArrayOf(1e308, 1.0, -1e308)))
    assertEquals(1.0, overflowMag.compensatedSum, 0.0)
    assertEquals(1e308, overflowMag.maxTermMagnitude, 0.0)
    assertEquals(2.0, overflowMag.scaledMagnitudeSum, 1e-15)
    assertNull(overflowMag.magnitudeSum)
    assertEquals(308.0 * ln(10.0) + ln(2.0), expectDefined(overflowMag.logCancellationFactor), 1e-11)
    assertEquals(308.0 + ln(2.0) / ln(10.0), expectDefined(overflowMag.estimatedDigitsLost), 1e-11)
    assertEquals(UndefinedRatioReason.OVERFLOW, expectUndefined(overflowMag.cancellationFactor))
  }

  @Test
  fun errorBudgetWorstCaseScaledRssTieBreakAndValidation() {
    val report = expectOk(
      ErrorMetrics.evaluateErrorBudget(
        listOf(
          ErrorBudgetTerm("a", 3e200),
          ErrorBudgetTerm("b", 4e200),
          ErrorBudgetTerm("c", 4e200),
        ),
      ),
    )
    assertEquals(11e200, report.worstCaseTotal, 1e187)
    // sqrt(9 + 16 + 16) = sqrt(41) ~ 6.4031242374328485
    assertEquals(kotlin.math.sqrt(41.0) * 1e200, report.rssTotal, 1e186)
    // Tie between index 1 and 2: first max wins.
    assertEquals("b", report.dominantTermName)
    assertEquals(1, report.dominantTermIndex)
    assertEquals(9.0 / 41.0, report.varianceSharesRss[0], 1e-14)
    assertEquals(16.0 / 41.0, report.varianceSharesRss[1], 1e-14)
    assertEquals(16.0 / 41.0, report.varianceSharesRss[2], 1e-14)

    val zeroBudget = expectOk(ErrorMetrics.evaluateErrorBudget(doubleArrayOf(0.0, 0.0)))
    assertEquals(0.0, zeroBudget.worstCaseTotal, 0.0)
    assertEquals(0.0, zeroBudget.rssTotal, 0.0)
    assertEquals(0, zeroBudget.dominantTermIndex)
    assertEquals(listOf(0.0, 0.0), zeroBudget.relativeSharesWorstCase)
    assertEquals(listOf(0.0, 0.0), zeroBudget.varianceSharesRss)

    assertTrue(expectErr(ErrorMetrics.evaluateErrorBudget(emptyList())) is AnalysisFailure.InvalidInput)
    assertTrue(expectErr(ErrorMetrics.evaluateErrorBudget(doubleArrayOf(-1.0))) is AnalysisFailure.InvalidInput)
    assertTrue(expectErr(ErrorMetrics.evaluateErrorBudget(doubleArrayOf(Double.POSITIVE_INFINITY))) is AnalysisFailure.NonFiniteInput)
  }

  @Test
  fun toleranceSpecHandlesNormalAndExtremeValues() {
    val tol = ToleranceSpec(absTol = 1e-9, relTol = 1e-6)
    assertTrue(tol.isWithin(1.0, 1.0 + 5e-7))
    assertFalse(tol.isWithin(1.0, 1.0 + 2e-6))
    assertTrue(tol.isWithin(1e308, 1e308))
    assertFalse(tol.isWithin(1e308, -1e308))
    assertFalse(tol.isWithin(Double.NaN, 0.0))
  }
}
