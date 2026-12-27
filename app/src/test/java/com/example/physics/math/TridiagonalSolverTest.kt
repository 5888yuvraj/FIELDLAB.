package com.example.physics.math

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TridiagonalSolverTest {
  private fun <T> expectOk(result: LinearAlgebraResult<T>): T {
    assertTrue("Expected Ok, got $result", result is LinearAlgebraResult.Ok)
    return (result as LinearAlgebraResult.Ok).value
  }

  private fun expectErr(result: LinearAlgebraResult<*>): LinearAlgebraFailure {
    assertTrue("Expected Err, got $result", result is LinearAlgebraResult.Err)
    return (result as LinearAlgebraResult.Err).failure
  }

  @Test
  fun create_validatesDimensionsNonFiniteImmutabilityAndSignedZero() {
    assertTrue(
      expectErr(TridiagonalMatrix.create(doubleArrayOf(), doubleArrayOf(), doubleArrayOf())) is LinearAlgebraFailure.InvalidInput,
    )
    assertTrue(
      expectErr(TridiagonalMatrix.create(doubleArrayOf(1.0), doubleArrayOf(2.0), doubleArrayOf())) is LinearAlgebraFailure.DimensionMismatch,
    )
    assertTrue(
      expectErr(TridiagonalMatrix.create(doubleArrayOf(), doubleArrayOf(2.0), doubleArrayOf(1.0))) is LinearAlgebraFailure.DimensionMismatch,
    )
    assertTrue(
      expectErr(TridiagonalMatrix.create(doubleArrayOf(Double.NaN), doubleArrayOf(1.0, 1.0), doubleArrayOf(0.0))) is LinearAlgebraFailure.NonFiniteInput,
    )

    val l = doubleArrayOf(-0.0)
    val d = doubleArrayOf(2.0, -0.0)
    val u = doubleArrayOf(3.0)
    val t = expectOk(TridiagonalMatrix.create(l, d, u))
    l[0] = 99.0
    d[0] = 99.0
    u[0] = 99.0

    assertEquals(0L, t.lowerAt(0).toRawBits())
    assertEquals(0L, t.mainAt(1).toRawBits())
    assertEquals(2.0, t.mainAt(0), 0.0)
    assertEquals(3.0, t.upperAt(0), 0.0)

    assertThrows(IllegalArgumentException::class.java) { t.lowerAt(1) }
    assertThrows(IllegalArgumentException::class.java) { t.mainAt(2) }
    assertThrows(IllegalArgumentException::class.java) { t.upperAt(-1) }
  }

  @Test
  fun sizeOne_handlesInvertibleAndZeroCases() {
    val one = expectOk(TridiagonalMatrix.create(doubleArrayOf(), doubleArrayOf(4.0), doubleArrayOf()))
    assertEquals(1, one.size)
    assertTrue(one.isStrictlyDiagonallyDominant())
    assertArrayEquals(doubleArrayOf(2.0), expectOk(one.solveThomas(doubleArrayOf(8.0))), 0.0)
    assertArrayEquals(doubleArrayOf(2.0), expectOk(one.solvePivoted(doubleArrayOf(8.0))), 0.0)

    val zero = expectOk(TridiagonalMatrix.create(doubleArrayOf(), doubleArrayOf(0.0), doubleArrayOf()))
    assertTrue(expectErr(zero.solveThomas(doubleArrayOf(1.0))) is LinearAlgebraFailure.ExactZeroPivot)
    assertTrue(expectErr(zero.factorizePivoted()) is LinearAlgebraFailure.ExactZeroPivot)
  }

  @Test
  fun poissonAndDominance_solveAccuratelyWithCompactResidual() {
    val n = 8
    val lower = DoubleArray(n - 1) { -1.0 }
    val main = DoubleArray(n) { 2.0 }
    val upper = DoubleArray(n - 1) { -1.0 }
    val poisson = expectOk(TridiagonalMatrix.create(lower, main, upper))
    assertFalse(poisson.isStrictlyDiagonallyDominant())

    val xTrue = DoubleArray(n) { i -> (i + 1).toDouble() }
    val b = expectOk(poisson.multiplyVector(xTrue))
    val denseB = expectOk(expectOk(poisson.toDenseMatrix()).multiplyVector(xTrue))
    assertArrayEquals(denseB, b, 0.0)

    val xThomas = expectOk(poisson.solveThomas(b))
    val xPivoted = expectOk(poisson.solvePivoted(b))
    assertArrayEquals(xTrue, xThomas, 1e-12)
    assertArrayEquals(xTrue, xPivoted, 1e-12)

    val r = expectOk(poisson.residual(xThomas, b))
    for (v in r) assertEquals(0.0, v, 1e-12)

    val sdd = expectOk(TridiagonalMatrix.create(doubleArrayOf(-1.0, -1.0), doubleArrayOf(4.0, 4.0, 4.0), doubleArrayOf(-1.0, -1.0)))
    assertTrue(sdd.isStrictlyDiagonallyDominant())
  }

  @Test
  fun pivotedFactor_handlesZeroPivotFillInTieBreakAndDefensiveCopies() {
    // [[0, 1, 0], [1, 0, 2], [0, 1, 1]], b = [2, 7, 5] => exact x = [1, 2, 3].
    val zeroPivotMat = expectOk(
      TridiagonalMatrix.create(
        lower = doubleArrayOf(1.0, 1.0),
        main = doubleArrayOf(0.0, 0.0, 1.0),
        upper = doubleArrayOf(1.0, 2.0),
      ),
    )
    val b1 = doubleArrayOf(2.0, 7.0, 5.0)
    val thomasFail = expectErr(zeroPivotMat.solveThomas(b1))
    assertTrue(thomasFail is LinearAlgebraFailure.ExactZeroPivot)
    assertEquals(0, (thomasFail as LinearAlgebraFailure.ExactZeroPivot).step)
    assertArrayEquals(doubleArrayOf(1.0, 2.0, 3.0), expectOk(zeroPivotMat.solvePivoted(b1)), 1e-14)

    // [[1, 2, 0], [2, 1, 3], [0, 4, 5]], b = [3, 6, 9] => swaps k=0,1, u2[0] = 3.0, x = [1, 1, 1].
    val fillInMat = expectOk(
      TridiagonalMatrix.create(
        lower = doubleArrayOf(2.0, 4.0),
        main = doubleArrayOf(1.0, 1.0, 5.0),
        upper = doubleArrayOf(2.0, 3.0),
      ),
    )
    val factor = expectOk(fillInMat.factorizePivoted())
    val swaps = factor.copySwapped()
    val u2 = factor.copyU2()
    assertArrayEquals(booleanArrayOf(true, true), swaps)
    assertEquals(3.0, u2[0], 0.0)
    // Verify defensive copies do not mutate factor state.
    swaps[0] = false
    u2[0] = -999.0
    assertTrue(factor.copySwapped()[0])
    assertEquals(3.0, factor.copyU2()[0], 0.0)

    val x2 = expectOk(factor.solvePivoted(doubleArrayOf(3.0, 6.0, 9.0)))
    assertArrayEquals(doubleArrayOf(1.0, 1.0, 1.0), x2, 1e-14)

    // Strict '>' tie-break: |lower[0]| == |main[0]| does not swap.
    val tieMat = expectOk(
      TridiagonalMatrix.create(
        lower = doubleArrayOf(2.0),
        main = doubleArrayOf(2.0, 5.0),
        upper = doubleArrayOf(1.0),
      ),
    )
    val tieFactor = expectOk(tieMat.factorizePivoted())
    assertFalse(tieFactor.copySwapped()[0])

    // Multi-RHS solves.
    val rhsMat = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(3.0, 1.0),
          doubleArrayOf(6.0, 2.0),
          doubleArrayOf(9.0, 4.0),
        ),
      ),
    )
    val xMat = expectOk(factor.solvePivotedMultiple(rhsMat))
    val check = expectOk(expectOk(fillInMat.toDenseMatrix()).multiply(xMat))
    for (r in 0 until 3) {
      for (c in 0 until 2) {
        assertEquals(rhsMat[r, c], check[r, c], 1e-13)
      }
    }

    // Aliasing checks.
    val buf = doubleArrayOf(1.0, 2.0, 3.0)
    val rhs = doubleArrayOf(3.0, 6.0, 9.0)
    assertTrue(expectErr(fillInMat.multiplyVectorInto(buf, buf)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(fillInMat.residualInto(buf, rhs, buf)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(fillInMat.residualInto(buf, rhs, rhs)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(fillInMat.solveThomasInto(rhs, rhs)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(factor.solvePivotedInto(rhs, rhs)) is LinearAlgebraFailure.InvalidInput)

    // Near-singular pivot classification matches LU.
    val extremeDiag = expectOk(
      TridiagonalMatrix.create(
        lower = doubleArrayOf(0.0),
        main = doubleArrayOf(1e200, 1e-200),
        upper = doubleArrayOf(0.0),
      ),
    )
    assertTrue(expectErr(extremeDiag.solveThomas(doubleArrayOf(1e200, 1e-200))) is LinearAlgebraFailure.NearSingularPivot)
    assertArrayEquals(
      doubleArrayOf(1.0, 1.0),
      expectOk(extremeDiag.solveThomas(doubleArrayOf(1e200, 1e-200), pivotTol = 0.0)),
      1e-14,
    )
  }
}
