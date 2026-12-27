package com.example.physics.math

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DenseMatrixTest {
  private fun <T> expectOk(result: LinearAlgebraResult<T>): T {
    assertTrue("Expected Ok, got $result", result is LinearAlgebraResult.Ok)
    return (result as LinearAlgebraResult.Ok).value
  }

  private fun expectErr(result: LinearAlgebraResult<*>): LinearAlgebraFailure {
    assertTrue("Expected Err, got $result", result is LinearAlgebraResult.Err)
    return (result as LinearAlgebraResult.Err).failure
  }

  @Test
  fun fromRowMajor_defensiveOwnershipAndSignedZeroCanonicalization() {
    val src = doubleArrayOf(-0.0, 2.0, 3.0, -0.0)
    val m = expectOk(DenseMatrix.fromRowMajor(2, 2, src))
    src[0] = 999.0

    assertEquals(2, m.rows)
    assertEquals(2, m.cols)
    assertEquals(4, m.elementCount)
    assertEquals(0L, m[0, 0].toRawBits())
    assertEquals(0L, m[1, 1].toRawBits())
    assertEquals(2.0, m[0, 1], 0.0)
    assertEquals(3.0, m[1, 0], 0.0)

    val copied = m.copyData()
    copied[1] = -777.0
    assertEquals(2.0, m[0, 1], 0.0)

    val row0 = m.copyRow(0)
    row0[0] = 123.0
    assertEquals(0.0, m[0, 0], 0.0)

    val col1 = m.copyColumn(1)
    col1[0] = 456.0
    assertEquals(2.0, m[0, 1], 0.0)
  }

  @Test
  fun copyInto_validatesBoundsAndDimensions() {
    val m = expectOk(DenseMatrix.fromRowMajor(2, 3, doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0)))
    val flat = DoubleArray(6)
    expectOk(m.copyDataInto(flat))
    assertArrayEquals(doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0), flat, 0.0)

    val row = DoubleArray(3)
    expectOk(m.copyRowInto(1, row))
    assertArrayEquals(doubleArrayOf(4.0, 5.0, 6.0), row, 0.0)

    val col = DoubleArray(2)
    expectOk(m.copyColumnInto(2, col))
    assertArrayEquals(doubleArrayOf(3.0, 6.0), col, 0.0)

    assertTrue(expectErr(m.copyDataInto(DoubleArray(5))) is LinearAlgebraFailure.DimensionMismatch)
    assertTrue(expectErr(m.copyRowInto(2, row)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(m.copyRowInto(0, DoubleArray(2))) is LinearAlgebraFailure.DimensionMismatch)
    assertTrue(expectErr(m.copyColumnInto(-1, col)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(m.copyColumnInto(0, DoubleArray(3))) is LinearAlgebraFailure.DimensionMismatch)

    assertThrows(IllegalArgumentException::class.java) { m[2, 0] }
    assertThrows(IllegalArgumentException::class.java) { m[0, 3] }
    assertThrows(IllegalArgumentException::class.java) { m.copyRow(2) }
    assertThrows(IllegalArgumentException::class.java) { m.copyColumn(3) }
  }

  @Test
  fun factories_validateDimensionsRaggednessNonFiniteAndMaxElements() {
    assertTrue(expectErr(DenseMatrix.zeros(0, 2)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(DenseMatrix.zeros(2, -1)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(DenseMatrix.zeros(5000, 5000)) is LinearAlgebraFailure.LimitExceeded)
    assertTrue(expectErr(DenseMatrix.zeros(100_000, 100_000)) is LinearAlgebraFailure.LimitExceeded)

    assertTrue(expectErr(DenseMatrix.fromRowMajor(2, 2, doubleArrayOf(1.0, 2.0))) is LinearAlgebraFailure.DimensionMismatch)
    assertTrue(expectErr(DenseMatrix.fromRowMajor(1, 2, doubleArrayOf(1.0, Double.NaN))) is LinearAlgebraFailure.NonFiniteInput)
    assertTrue(expectErr(DenseMatrix.fromRowMajor(1, 2, doubleArrayOf(1.0, Double.POSITIVE_INFINITY))) is LinearAlgebraFailure.NonFiniteInput)

    assertTrue(expectErr(DenseMatrix.fromRows(emptyArray())) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(DenseMatrix.fromRows(arrayOf(doubleArrayOf()))) is LinearAlgebraFailure.InvalidInput)
    assertTrue(
      expectErr(
        DenseMatrix.fromRows(arrayOf(doubleArrayOf(1.0, 2.0), doubleArrayOf(3.0))),
      ) is LinearAlgebraFailure.DimensionMismatch,
    )
    assertTrue(
      expectErr(
        DenseMatrix.fromRows(arrayOf(doubleArrayOf(1.0, Double.NEGATIVE_INFINITY))),
      ) is LinearAlgebraFailure.NonFiniteInput,
    )

    assertTrue(expectErr(DenseMatrix.diagonal(doubleArrayOf())) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(DenseMatrix.diagonal(doubleArrayOf(1.0, Double.NaN))) is LinearAlgebraFailure.NonFiniteInput)

    val id = expectOk(DenseMatrix.identity(3))
    assertEquals(1.0, id[0, 0], 0.0)
    assertEquals(0.0, id[0, 1], 0.0)
    assertEquals(1.0, id[2, 2], 0.0)

    val diag = expectOk(DenseMatrix.diagonal(doubleArrayOf(2.0, -3.0)))
    assertEquals(2.0, diag[0, 0], 0.0)
    assertEquals(-3.0, diag[1, 1], 0.0)
    assertEquals(0.0, diag[0, 1], 0.0)

    val col = expectOk(DenseMatrix.columnVector(doubleArrayOf(1.0, 2.0, 3.0)))
    assertTrue(col.isColumnVector)
    assertFalse(col.isRowVector)
    assertFalse(col.isSquare)

    val row = expectOk(DenseMatrix.rowVector(doubleArrayOf(1.0, 2.0, 3.0)))
    assertTrue(row.isRowVector)
    assertFalse(row.isColumnVector)
    assertFalse(row.isSquare)
  }

  @Test
  fun structuralAndTolerancePredicates_behaveAsSpecified() {
    val upper = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(2.0, 5.0),
          doubleArrayOf(0.0, 3.0),
        ),
      ),
    )
    assertTrue(upper.isSquare)
    assertTrue(expectOk(upper.isUpperTriangular()))
    assertFalse(expectOk(upper.isLowerTriangular()))
    assertFalse(expectOk(upper.isDiagonal()))
    assertFalse(expectOk(upper.isSymmetric()))

    val lower = upper.transpose()
    assertTrue(expectOk(lower.isLowerTriangular()))
    assertFalse(expectOk(lower.isUpperTriangular()))

    val diag = expectOk(DenseMatrix.diagonal(doubleArrayOf(1.0, 4.0)))
    assertTrue(expectOk(diag.isDiagonal()))
    assertTrue(expectOk(diag.isUpperTriangular()))
    assertTrue(expectOk(diag.isLowerTriangular()))
    assertTrue(expectOk(diag.isSymmetric()))

    // Halved-space overflow-safe symmetry check on extreme opposite-sign values.
    val extremeAsym = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(0.0, 1e308),
          doubleArrayOf(-1e308, 0.0),
        ),
      ),
    )
    assertFalse(expectOk(extremeAsym.isSymmetric()))

    val rect = expectOk(DenseMatrix.fromRowMajor(3, 2, doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)))
    assertFalse(expectOk(rect.isSymmetric()))
    assertTrue(expectOk(rect.isOrthogonal()))

    val wide = rect.transpose()
    assertFalse(expectOk(wide.isOrthogonal()))

    assertTrue(expectErr(diag.isSymmetric(absTol = -1.0)) is LinearAlgebraFailure.InvalidTolerance)
    assertTrue(expectErr(diag.isDiagonal(relTol = Double.NaN)) is LinearAlgebraFailure.InvalidTolerance)
    assertTrue(expectErr(diag.isOrthogonal(absTol = Double.POSITIVE_INFINITY)) is LinearAlgebraFailure.InvalidTolerance)
  }

  @Test
  fun arithmeticTraceProductsAndOverflow_workCorrectly() {
    val a = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(1.0, 2.0), doubleArrayOf(3.0, 4.0))))
    val b = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(5.0, 6.0), doubleArrayOf(7.0, 8.0))))

    val sum = expectOk(a.add(b))
    assertArrayEquals(doubleArrayOf(6.0, 8.0, 10.0, 12.0), sum.copyData(), 0.0)

    val diff = expectOk(b.subtract(a))
    assertArrayEquals(doubleArrayOf(4.0, 4.0, 4.0, 4.0), diff.copyData(), 0.0)

    val scaled = expectOk(a.scale(-0.0))
    assertEquals(0L, scaled[0, 0].toRawBits())
    assertEquals(0L, scaled[1, 1].toRawBits())

    val neg = a.negate()
    assertArrayEquals(doubleArrayOf(-1.0, -2.0, -3.0, -4.0), neg.copyData(), 0.0)

    // Neumaier-compensated trace.
    val comp = expectOk(DenseMatrix.diagonal(doubleArrayOf(1e16, 1.0, -1e16)))
    assertEquals(1.0, expectOk(comp.trace()), 0.0)
    assertTrue(
      expectErr(
        expectOk(DenseMatrix.zeros(2, 3)).trace(),
      ) is LinearAlgebraFailure.DimensionMismatch,
    )

    val prod = expectOk(a.multiply(b))
    assertArrayEquals(doubleArrayOf(19.0, 22.0, 43.0, 50.0), prod.copyData(), 0.0)

    val vec = doubleArrayOf(10.0, -1.0)
    assertArrayEquals(doubleArrayOf(8.0, 26.0), expectOk(a.multiplyVector(vec)), 0.0)
    assertArrayEquals(doubleArrayOf(7.0, 16.0), expectOk(a.multiplyTransposeVector(vec)), 0.0)

    // Explicit aliasing rejection.
    assertTrue(expectErr(a.multiplyVectorInto(vec, vec)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(a.multiplyTransposeVectorInto(vec, vec)) is LinearAlgebraFailure.InvalidInput)

    // Overflow reported explicitly.
    val huge = expectOk(DenseMatrix.diagonal(doubleArrayOf(1e308, 1e308)))
    assertTrue(expectErr(huge.add(huge)) is LinearAlgebraFailure.NonFiniteOutput)
    assertTrue(expectErr(huge.scale(10.0)) is LinearAlgebraFailure.NonFiniteOutput)
    assertTrue(expectErr(huge.multiply(huge)) is LinearAlgebraFailure.NonFiniteOutput)
    assertTrue(expectErr(huge.multiplyVector(doubleArrayOf(10.0, 1.0))) is LinearAlgebraFailure.NonFiniteOutput)
    assertTrue(expectErr(huge.scale(Double.NaN)) is LinearAlgebraFailure.NonFiniteInput)

    val aCopy = expectOk(DenseMatrix.fromRowMajor(2, 2, doubleArrayOf(1.0, 2.0, 3.0, 4.0)))
    assertEquals(a, aCopy)
    assertEquals(a.hashCode(), aCopy.hashCode())
    assertNotEquals(a, b)
    assertEquals("DenseMatrix(2×2)", a.toString())
  }
}
