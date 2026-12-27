package com.example.physics.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EigenDiagnosticsTest {
  private fun <T> expectOk(result: EigenResult<T>): T {
    assertTrue("Expected EigenResult.Ok, got $result", result is EigenResult.Ok)
    return (result as EigenResult.Ok).value
  }

  private fun expectErr(result: EigenResult<*>): EigenFailure {
    assertTrue("Expected EigenResult.Err, got $result", result is EigenResult.Err)
    return (result as EigenResult.Err).failure
  }

  private fun <T> expectLaOk(result: LinearAlgebraResult<T>): T {
    assertTrue("Expected LinearAlgebraResult.Ok, got $result", result is LinearAlgebraResult.Ok)
    return (result as LinearAlgebraResult.Ok).value
  }

  private fun mat(vararg rows: DoubleArray): DenseMatrix =
    expectLaOk(DenseMatrix.fromRows(arrayOf(*rows)))

  @Test
  fun diagnoseSymmetric_verifiesResidualsReconstructionOrthogonalityAndInvariants() {
    val a = mat(
      doubleArrayOf(5.0, 2.0, 1.0),
      doubleArrayOf(2.0, 6.0, 3.0),
      doubleArrayOf(1.0, 3.0, 7.0),
    )
    val res = expectOk(SymmetricEigenSolver.solve(a))
    val diag = expectOk(EigenDiagnostics.diagnoseSymmetric(a, res))

    assertEquals(3, diag.pairResiduals.size)
    assertEquals(3, diag.relativePairResiduals.size)
    assertTrue(diag.maxPairResidual < 1e-13)
    assertTrue(diag.reconstructionErrorFrobenius < 1e-13)
    assertTrue((diag.relativeReconstructionError as RatioValue.Defined).value < 1e-13)
    assertTrue(diag.orthogonalityErrorFrobenius < 1e-13)
    assertEquals(18.0, diag.matrixTrace, 1e-13)
    assertEquals(18.0, diag.eigenvalueSum, 1e-13)
    assertTrue(diag.traceInvariantError < 1e-13)
    assertTrue((diag.relativeTraceInvariantError as RatioValue.Defined).value < 1e-13)
    assertNotNull(diag.matrixFrobeniusSquared)
    assertNotNull(diag.eigenvalueSumSquares)
    assertEquals(diag.matrixFrobeniusSquared!!, diag.eigenvalueSumSquares!!, 1e-11)
    assertTrue(diag.frobeniusInvariantError < 1e-13)
    assertTrue((diag.relativeFrobeniusInvariantError as RatioValue.Defined).value < 1e-13)
  }

  @Test
  fun diagnoseSymmetric_reportsZeroReferenceExplicitlyForZeroMatrix() {
    val zero = expectLaOk(DenseMatrix.zeros(3, 3))
    val res = expectOk(SymmetricEigenSolver.solve(zero))
    val diag = expectOk(EigenDiagnostics.diagnoseSymmetric(zero, res))

    assertEquals(0.0, diag.matrixFrobeniusNorm, 0.0)
    assertEquals(0.0, diag.reconstructionErrorFrobenius, 0.0)
    assertEquals(
      RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE),
      diag.relativeReconstructionError,
    )
    assertEquals(
      RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE),
      diag.relativeTraceInvariantError,
    )
    assertEquals(
      RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE),
      diag.relativeFrobeniusInvariantError,
    )
    assertTrue(
      diag.relativePairResiduals.all { it == RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE) },
    )
  }

  @Test
  fun diagnoseSymmetric_handlesOverflowingFrobeniusSquaredAndDimensionMismatch() {
    val huge = mat(doubleArrayOf(1e200, 0.0), doubleArrayOf(0.0, 2e200))
    val res = expectOk(SymmetricEigenSolver.solve(huge))
    val diag = expectOk(EigenDiagnostics.diagnoseSymmetric(huge, res))
    assertNull(diag.matrixFrobeniusSquared)
    assertNull(diag.eigenvalueSumSquares)
    assertEquals(0.0, diag.frobeniusInvariantError, 0.0)

    val wrongSize = expectLaOk(DenseMatrix.identity(3))
    assertTrue(expectErr(EigenDiagnostics.diagnoseSymmetric(wrongSize, res)) is EigenFailure.DimensionMismatch)
  }

  @Test
  fun diagnoseGeneralized_distinguishesNormalizationModesAndZeroDenominator() {
    val a = mat(doubleArrayOf(4.0, 1.0), doubleArrayOf(1.0, 3.0))
    val b = mat(doubleArrayOf(2.0, 0.5), doubleArrayOf(0.5, 1.0))

    val bRes = expectOk(SymmetricEigenSolver.solveGeneralized(a, b, GeneralizedNormalization.B_ORTHONORMAL))
    val bDiag = expectOk(EigenDiagnostics.diagnoseGeneralized(a, b, bRes))
    assertEquals(GeneralizedNormalization.B_ORTHONORMAL, bDiag.normalization)
    assertTrue(bDiag.maxPairResidual < 1e-13)
    assertTrue(bDiag.relativePairResiduals.all { (it as RatioValue.Defined).value < 1e-13 })
    assertNotNull(bDiag.bOrthogonalityErrorFrobenius)
    assertTrue(bDiag.bOrthogonalityErrorFrobenius!! < 1e-13)
    assertNull(bDiag.euclideanNormErrorMax)

    val uRes = expectOk(SymmetricEigenSolver.solveGeneralized(a, b, GeneralizedNormalization.EUCLIDEAN_UNIT))
    val uDiag = expectOk(EigenDiagnostics.diagnoseGeneralized(a, b, uRes))
    assertEquals(GeneralizedNormalization.EUCLIDEAN_UNIT, uDiag.normalization)
    assertTrue(uDiag.maxPairResidual < 1e-13)
    assertNull(uDiag.bOrthogonalityErrorFrobenius)
    assertNotNull(uDiag.euclideanNormErrorMax)
    assertTrue(uDiag.euclideanNormErrorMax!! < 1e-13)

    // Zero A with valid SPD B -> eigenvalues 0.0, defined zero residuals.
    val zeroA = expectLaOk(DenseMatrix.zeros(2, 2))
    val zRes = expectOk(SymmetricEigenSolver.solveGeneralized(zeroA, b))
    val zDiag = expectOk(EigenDiagnostics.diagnoseGeneralized(zeroA, b, zRes))
    assertEquals(0.0, zDiag.maxPairResidual, 0.0)
    assertEquals(
      RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR),
      zDiag.relativePairResiduals[0],
    )

    val wrongB = expectLaOk(DenseMatrix.identity(3))
    assertTrue(expectErr(EigenDiagnostics.diagnoseGeneralized(a, wrongB, bRes)) is EigenFailure.DimensionMismatch)
  }
}
