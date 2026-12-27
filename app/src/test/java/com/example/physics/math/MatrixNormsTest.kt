package com.example.physics.math

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MatrixNormsTest {
  private fun <T> expectOk(result: LinearAlgebraResult<T>): T {
    assertTrue("Expected Ok, got $result", result is LinearAlgebraResult.Ok)
    return (result as LinearAlgebraResult.Ok).value
  }

  private fun expectErr(result: LinearAlgebraResult<*>): LinearAlgebraFailure {
    assertTrue("Expected Err, got $result", result is LinearAlgebraResult.Err)
    return (result as LinearAlgebraResult.Err).failure
  }

  @Test
  fun norms_computeExactValuesAndResistSpuriousOverflowOrUnderflow() {
    val a = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(1.0, -2.0, 3.0),
          doubleArrayOf(-4.0, 5.0, -6.0),
        ),
      ),
    )
    assertEquals(6.0, MatrixNorms.normMax(a), 0.0)
    assertEquals(9.0, expectOk(MatrixNorms.norm1(a)), 0.0)
    assertEquals(15.0, expectOk(MatrixNorms.normInf(a)), 0.0)
    assertEquals(kotlin.math.sqrt(91.0), expectOk(MatrixNorms.normFrobenius(a)), 1e-14)

    val big = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(3e200, 4e200))))
    assertEquals(5e200, expectOk(MatrixNorms.normFrobenius(big)), 1e186)

    val tiny = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(3e-200, 4e-200))))
    assertEquals(5e-200, expectOk(MatrixNorms.normFrobenius(tiny)), 1e-214)

    val overflow = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(1e308, 1e308),
          doubleArrayOf(1e308, 1e308),
        ),
      ),
    )
    assertTrue(expectErr(MatrixNorms.norm1(overflow)) is LinearAlgebraFailure.NonFiniteOutput)
    assertTrue(expectErr(MatrixNorms.normInf(overflow)) is LinearAlgebraFailure.NonFiniteOutput)
    assertTrue(expectErr(MatrixNorms.normFrobenius(overflow)) is LinearAlgebraFailure.NonFiniteOutput)
  }

  @Test
  fun residualAndDiagnostics_distinguishZeroReferenceZeroDenominatorAndOverflow() {
    val a = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(2.0, 1.0), doubleArrayOf(1.0, 3.0))))
    val x = doubleArrayOf(1.0, 2.0)
    val b = doubleArrayOf(4.0, 7.0)

    assertArrayEquals(doubleArrayOf(0.0, 0.0), expectOk(MatrixNorms.residual(a, x, b)), 0.0)
    val buf = DoubleArray(2)
    assertTrue(expectErr(MatrixNorms.residualInto(a, x, b, x)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(MatrixNorms.residualInto(a, x, b, b)) is LinearAlgebraFailure.InvalidInput)
    expectOk(MatrixNorms.residualInto(a, x, b, buf))
    assertArrayEquals(doubleArrayOf(0.0, 0.0), buf, 0.0)

    val exactDiag = expectOk(MatrixNorms.diagnoseResidual(a, x, b, MatrixNormKind.INFINITY))
    assertEquals(0.0, exactDiag.residualNorm, 0.0)
    assertEquals(RatioValue.Defined(0.0), exactDiag.relativeResidual)
    assertEquals(RatioValue.Defined(0.0), exactDiag.backwardError)

    // b == 0, A != 0, x != 0 => relativeResidual = ZERO_REFERENCE, backwardError defined.
    val zeroB = expectOk(MatrixNorms.diagnoseResidual(a, x, doubleArrayOf(0.0, 0.0), MatrixNormKind.ONE))
    assertEquals(RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE), zeroB.relativeResidual)
    assertTrue(zeroB.backwardError is RatioValue.Defined)

    // A != 0, x == 0, b == 0 => backwardError = ZERO_DENOMINATOR.
    val zeroXB = expectOk(MatrixNorms.diagnoseResidual(a, doubleArrayOf(0.0, 0.0), doubleArrayOf(0.0, 0.0)))
    assertEquals(RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE), zeroXB.relativeResidual)
    assertEquals(RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR), zeroXB.backwardError)

    // A == 0, x == 0, b == 0 => backwardError = ZERO_DENOMINATOR.
    val zeroAll = expectOk(
      MatrixNorms.diagnoseResidual(
        expectOk(DenseMatrix.zeros(2, 2)),
        doubleArrayOf(0.0, 0.0),
        doubleArrayOf(0.0, 0.0),
      ),
    )
    assertEquals(RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE), zeroAll.relativeResidual)
    assertEquals(RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR), zeroAll.backwardError)

    // Overflow-safe log-domain backward error when ||A|| * ||x|| exceeds Double.MAX_VALUE.
    // A = diag(1e200, 1e-200), x = [1e100, 1e200], b = [0, 0]: ||A||_inf = 1e200, ||x||_inf = 1e200,
    // ||A||*||x|| = 1e400 (overflows), while A*x = [1e300, 1.0] stays finite.
    val mixedA = expectOk(DenseMatrix.diagonal(doubleArrayOf(1e200, 1e-200)))
    val mixedX = doubleArrayOf(1e100, 1e200)
    val mixedB = doubleArrayOf(0.0, 0.0)
    val logDiag = expectOk(MatrixNorms.diagnoseResidual(mixedA, mixedX, mixedB, MatrixNormKind.INFINITY))
    assertTrue(
      "Expected finite log-domain backward error, got ${logDiag.backwardError}",
      logDiag.backwardError is RatioValue.Defined,
    )
    val eta = (logDiag.backwardError as RatioValue.Defined).value
    // exp(ln(1e300) - (ln(1e200) + ln(1e200))) incurs ~O(|ln|*eps) relative error (~6.8e-14).
    assertEquals(1e-100, eta, 1e-112)
  }

  @Test
  fun hagerHighamEstimator_matchesDeterministicTraceAndExactSolves() {
    val a = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(1.0, 2.0),
          doubleArrayOf(3.0, 4.0),
        ),
      ),
    )

    val est1 = expectOk(MatrixNorms.estimateConditionNumber1(a))
    assertFalse(est1.isExact)
    assertEquals(MatrixNormKind.ONE, est1.normKind)
    assertEquals(2, est1.iterations)
    assertEquals(ConditionStopReason.REPEATED_SIGN_VECTOR, est1.stopReason)
    assertEquals(21.0, (est1.value as RatioValue.Defined).value, 1e-12)

    val exact1 = expectOk(MatrixNorms.exactConditionNumber1(a))
    assertTrue(exact1.isExact)
    assertEquals(ConditionStopReason.EXACT_COLUMN_SOLVES, exact1.stopReason)
    assertEquals(21.0, (exact1.value as RatioValue.Defined).value, 1e-12)

    val exactInf = expectOk(MatrixNorms.exactConditionNumberInf(a))
    assertTrue(exactInf.isExact)
    assertEquals(21.0, (exactInf.value as RatioValue.Defined).value, 1e-12)

    // Precomputed LU reuse matches matrix overload.
    val lu = expectOk(LuDecomposition.factorize(a))
    val est1FromLu = expectOk(MatrixNorms.estimateConditionNumber1(lu))
    assertEquals(est1, est1FromLu)
    val estInfFromLu = expectOk(MatrixNorms.estimateConditionNumberInf(lu))
    val estInf = expectOk(MatrixNorms.estimateConditionNumberInf(a))
    assertEquals(estInf, estInfFromLu)
    assertEquals(21.0, (estInf.value as RatioValue.Defined).value, 1e-12)

    // 0.01 * I_100 has exact condition number 1.0 in both norms.
    val scaledI = expectOk(DenseMatrix.diagonal(DoubleArray(100) { 0.01 }))
    assertEquals(1.0, (expectOk(MatrixNorms.estimateConditionNumber1(scaledI)).value as RatioValue.Defined).value, 1e-12)
    assertEquals(1.0, (expectOk(MatrixNorms.exactConditionNumber1(scaledI)).value as RatioValue.Defined).value, 1e-12)
    assertEquals(1.0, (expectOk(MatrixNorms.exactConditionNumberInf(scaledI)).value as RatioValue.Defined).value, 1e-12)

    // 1x1 exact scalar path.
    val scalar = expectOk(DenseMatrix.diagonal(doubleArrayOf(-7.0)))
    val estScalar = expectOk(MatrixNorms.estimateConditionNumber1(scalar))
    assertEquals(ConditionStopReason.EXACT_SCALAR, estScalar.stopReason)
    assertEquals(1.0, (estScalar.value as RatioValue.Defined).value, 0.0)
  }

  @Test
  fun conditionNumbers_handleHilbertSingularAndOverflowCases() {
    // 6x6 Hilbert matrix: ill-conditioned but invertible in binary64.
    val n = 6
    val hData = DoubleArray(n * n)
    for (r in 0 until n) {
      for (c in 0 until n) {
        hData[r * n + c] = 1.0 / (r + c + 1).toDouble()
      }
    }
    val hilbert = expectOk(DenseMatrix.fromRowMajor(n, n, hData))
    val estInf = expectOk(MatrixNorms.estimateConditionNumberInf(hilbert))
    val exactInf = expectOk(MatrixNorms.exactConditionNumberInf(hilbert))
    val estVal = (estInf.value as RatioValue.Defined).value
    val exactVal = (exactInf.value as RatioValue.Defined).value
    assertTrue("Expected est ($estVal) <= exact ($exactVal)", estVal <= exactVal * (1.0 + 1e-10))
    assertTrue("Expected Hilbert H_6 condition number > 1e7, got $exactVal", exactVal > 1e7)
    assertTrue(abs(estVal - exactVal) / exactVal < 0.25)

    // Singular matrix reports SINGULAR_OR_ZERO with ZERO_DENOMINATOR.
    val singular = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(1.0, 2.0), doubleArrayOf(2.0, 4.0))))
    val sEst = expectOk(MatrixNorms.estimateConditionNumber1(singular))
    assertEquals(ConditionStopReason.SINGULAR_OR_ZERO, sEst.stopReason)
    assertEquals(RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR), sEst.value)

    val sExact = expectOk(MatrixNorms.exactConditionNumberInf(singular))
    assertEquals(ConditionStopReason.SINGULAR_OR_ZERO, sExact.stopReason)
    assertEquals(RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR), sExact.value)

    // diag(1e200, 1e-200) with pivotTol = 0.0 has true kappa = 1e400 -> OVERFLOW.
    val extreme = expectOk(DenseMatrix.diagonal(doubleArrayOf(1e200, 1e-200)))
    val k1Overflow = expectOk(MatrixNorms.exactConditionNumber1(extreme, pivotTol = 0.0))
    val kInfOverflow = expectOk(MatrixNorms.exactConditionNumberInf(extreme, pivotTol = 0.0))
    assertEquals(RatioValue.Undefined(UndefinedRatioReason.OVERFLOW), k1Overflow.value)
    assertEquals(RatioValue.Undefined(UndefinedRatioReason.OVERFLOW), kInfOverflow.value)

    // Input validation.
    val rect = expectOk(DenseMatrix.zeros(2, 3))
    assertTrue(expectErr(MatrixNorms.estimateConditionNumber1(rect)) is LinearAlgebraFailure.DimensionMismatch)
    assertTrue(expectErr(MatrixNorms.exactConditionNumberInf(rect)) is LinearAlgebraFailure.DimensionMismatch)
    assertTrue(expectErr(MatrixNorms.estimateConditionNumber1(hilbert, maxIterations = 0)) is LinearAlgebraFailure.InvalidInput)
  }
}
