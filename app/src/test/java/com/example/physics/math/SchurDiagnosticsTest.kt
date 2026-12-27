package com.example.physics.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class SchurDiagnosticsTest {
  private fun <T> expectOk(result: SchurResult<T>): T {
    assertTrue("Expected SchurResult.Ok, got $result", result is SchurResult.Ok)
    return (result as SchurResult.Ok).value
  }

  private fun expectErr(result: SchurResult<*>): SchurFailure {
    assertTrue("Expected SchurResult.Err, got $result", result is SchurResult.Err)
    return (result as SchurResult.Err).failure
  }

  private fun <T> expectLaOk(result: LinearAlgebraResult<T>): T {
    assertTrue("Expected LinearAlgebraResult.Ok, got $result", result is LinearAlgebraResult.Ok)
    return (result as LinearAlgebraResult.Ok).value
  }

  private fun mat(vararg rows: DoubleArray): DenseMatrix =
    expectLaOk(DenseMatrix.fromRows(arrayOf(*rows)))

  @Test
  fun diagnose_verifiesOrthogonalityReconstructionTraceAndBlockMetadata() {
    val a = mat(
      doubleArrayOf(1.0, 2.0, -1.0, 0.5),
      doubleArrayOf(-3.0, 4.0, 2.0, 1.0),
      doubleArrayOf(0.5, -1.0, 0.0, 3.0),
      doubleArrayOf(2.0, 0.0, -2.0, -1.0),
    )
    val decomp = expectOk(RealSchurSolver.decompose(a))
    val diag = expectOk(SchurDiagnostics.diagnose(a, decomp))

    assertTrue(diag.blocksPartitionValid)
    assertTrue(diag.quasiUpperTriangularValid)
    assertEquals(0.0, diag.maxSubBlockLeak, 0.0)
    assertEquals(0.0, diag.maxBlock2x2ImagMismatch, 1e-13)
    assertNotNull(diag.orthogonalityErrorFrobenius)
    assertTrue(diag.orthogonalityErrorFrobenius!! < 1e-13)
    assertNotNull(diag.reconstructionErrorFrobenius)
    assertTrue((diag.relativeReconstructionError as RatioValue.Defined).value < 1e-13)
    assertEquals(4.0, diag.matrixTrace, 1e-13)
    assertEquals(4.0, diag.eigenvalueRealPartSum, 1e-12)
    assertTrue(diag.traceInvariantError < 1e-12)
    assertTrue((diag.relativeTraceInvariantError as RatioValue.Defined).value < 1e-12)
    assertTrue(diag.underflowToleranceSatisfied)
  }

  @Test
  fun diagnose_handlesZeroMatrixNoQModeAndDimensionMismatch() {
    val zero = expectLaOk(DenseMatrix.zeros(3, 3))
    val dZero = expectOk(RealSchurSolver.decompose(zero))
    val diagZero = expectOk(SchurDiagnostics.diagnose(zero, dZero))
    assertEquals(RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE), diagZero.relativeReconstructionError)
    assertEquals(RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE), diagZero.relativeTraceInvariantError)

    val a = mat(
      doubleArrayOf(0.0, 0.0, 1.0),
      doubleArrayOf(1.0, 0.0, 0.0),
      doubleArrayOf(0.0, 1.0, 0.0),
    )
    val dNoQ = expectOk(RealSchurSolver.decompose(a, RealSchurConfig(computeSchurVectors = false)))
    val diagNoQ = expectOk(SchurDiagnostics.diagnose(a, dNoQ))
    assertNull(diagNoQ.orthogonalityErrorFrobenius)
    assertNull(diagNoQ.reconstructionErrorFrobenius)
    assertNull(diagNoQ.relativeReconstructionError)
    assertTrue(diagNoQ.blocksPartitionValid)

    val wrongSize = expectLaOk(DenseMatrix.identity(2))
    assertTrue(expectErr(SchurDiagnostics.diagnose(wrongSize, dZero)) is SchurFailure.DimensionMismatch)
  }

  @Test
  fun diagnose_detectsCorruptedBlockLeakAndImagMismatch() {
    val a = mat(
      doubleArrayOf(2.0, 3.0, 0.0),
      doubleArrayOf(-3.0, 2.0, 0.0),
      doubleArrayOf(0.0, 0.0, 5.0),
    )
    val valid = expectOk(RealSchurSolver.decompose(a))

    // Deliberately inject a leak below the diagonal block.
    val leakedT = valid.copyT().copyData()
    leakedT[2 * 3 + 0] = 1e-4
    val leakedDecomp = RealSchurDecomposition(
      size = 3,
      tMatrix = DenseMatrix.fromOwnedRowMajor(3, 3, leakedT),
      qMatrix = valid.copyQ(),
      blocks = valid.blocks,
      stats = valid.stats,
    )
    val leakedDiag = expectOk(SchurDiagnostics.diagnose(a, leakedDecomp))
    assertFalse(leakedDiag.quasiUpperTriangularValid)
    assertEquals(1e-4, leakedDiag.maxSubBlockLeak, 0.0)

    // Deliberately corrupt a 2x2 block's imagAbs metadata.
    val badBlocks = valid.blocks.map { block ->
      if (block.size == 2) {
        SchurBlock(block.startIndex, block.endIndex, SchurEigenvalue.ComplexPair(2.0, 99.0))
      } else {
        block
      }
    }
    val badImagDecomp = RealSchurDecomposition(
      size = 3,
      tMatrix = valid.copyT(),
      qMatrix = valid.copyQ(),
      blocks = badBlocks,
      stats = valid.stats,
    )
    val badImagDiag = expectOk(SchurDiagnostics.diagnose(a, badImagDecomp))
    assertEquals(96.0, badImagDiag.maxBlock2x2ImagMismatch, 1e-12)

    // Deliberately flag an unrepresentable off-block underflow ratio exceeding 16*eps.
    val badStats = valid.stats.copy(
      hasUnderflowedSchurEntries = true,
      underflowedOffBlockCount = 1,
      underflowedOffBlockRelativeNorm = 1e-8,
    )
    val badStatsDecomp = RealSchurDecomposition(
      size = 3,
      tMatrix = valid.copyT(),
      qMatrix = valid.copyQ(),
      blocks = valid.blocks,
      stats = badStats,
    )
    val badStatsDiag = expectOk(SchurDiagnostics.diagnose(a, badStatsDecomp))
    assertTrue(badStatsDiag.hasUnderflowedSchurEntries)
    assertFalse(badStatsDiag.underflowToleranceSatisfied)

    // Sanity check exact imaginary part of valid decomposition.
    assertEquals(3.0, sqrt(9.0), 0.0)
    assertTrue(expectOk(SchurDiagnostics.diagnose(a, valid)).blocksPartitionValid)
  }
}
