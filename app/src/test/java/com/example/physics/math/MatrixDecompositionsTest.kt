package com.example.physics.math

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

class MatrixDecompositionsTest {
  private fun <T> expectOk(result: LinearAlgebraResult<T>): T {
    assertTrue("Expected Ok, got $result", result is LinearAlgebraResult.Ok)
    return (result as LinearAlgebraResult.Ok).value
  }

  private fun expectErr(result: LinearAlgebraResult<*>): LinearAlgebraFailure {
    assertTrue("Expected Err, got $result", result is LinearAlgebraResult.Err)
    return (result as LinearAlgebraResult.Err).failure
  }

  @Test
  fun triangularSolvers_solveAndRejectZeroDiagonalAndAliasing() {
    val l = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(2.0, 0.0), doubleArrayOf(3.0, 4.0))))
    val u = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(2.0, 1.0), doubleArrayOf(0.0, 5.0))))
    val b = doubleArrayOf(4.0, 14.0)

    assertArrayEquals(doubleArrayOf(4.0, 2.0), expectOk(TriangularSolvers.forwardSubstituteUnitLower(l, b)), 1e-14)
    assertArrayEquals(doubleArrayOf(2.0, 2.0), expectOk(TriangularSolvers.forwardSubstituteLower(l, b)), 1e-14)
    assertArrayEquals(doubleArrayOf(0.6, 2.8), expectOk(TriangularSolvers.backSubstituteUpper(u, b)), 1e-14)

    val out = DoubleArray(2)
    assertTrue(expectErr(TriangularSolvers.forwardSubstituteUnitLowerInto(l, b, b)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(TriangularSolvers.forwardSubstituteLowerInto(l, b, b)) is LinearAlgebraFailure.InvalidInput)
    assertTrue(expectErr(TriangularSolvers.backSubstituteUpperInto(u, b, b)) is LinearAlgebraFailure.InvalidInput)
    expectOk(TriangularSolvers.backSubstituteUpperInto(u, b, out))
    assertArrayEquals(doubleArrayOf(0.6, 2.8), out, 1e-14)

    val singL = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(2.0, 0.0), doubleArrayOf(1.0, 0.0))))
    val singU = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 2.0))))
    assertTrue(expectErr(TriangularSolvers.forwardSubstituteLower(singL, b)) is LinearAlgebraFailure.ExactZeroPivot)
    assertTrue(expectErr(TriangularSolvers.backSubstituteUpper(singU, b)) is LinearAlgebraFailure.ExactZeroPivot)
  }

  @Test
  fun lu_verifiesFactorizationTransposeMultiRhsInverseAndImmutability() {
    val a = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(2.0, 1.0, -1.0),
          doubleArrayOf(-3.0, -1.0, 2.0),
          doubleArrayOf(-2.0, 1.0, 2.0),
        ),
      ),
    )
    val lu = expectOk(LuDecomposition.factorize(a))
    val l = lu.copyL()
    val u = lu.copyU()
    val perm = lu.copyPermutation()
    perm[0] = 99
    assertTrue(lu.copyPermutation()[0] in 0..2)

    val pActual = lu.copyPermutation()
    val luProd = expectOk(l.multiply(u))
    for (r in 0 until 3) {
      for (c in 0 until 3) {
        assertEquals(a[pActual[r], c], luProd[r, c], 1e-13)
      }
    }

    val b = doubleArrayOf(8.0, -11.0, -3.0)
    val x = expectOk(lu.solve(b))
    assertArrayEquals(doubleArrayOf(2.0, 3.0, -1.0), x, 1e-12)
    assertTrue(expectErr(lu.solveInto(b, b)) is LinearAlgebraFailure.InvalidInput)

    // Transpose solve: A^T y = rhs
    val rhsT = doubleArrayOf(-11.0, 3.0, 1.0)
    val y = expectOk(lu.solveTranspose(rhsT))
    val aTy = expectOk(a.multiplyTransposeVector(y))
    assertArrayEquals(rhsT, aTy, 1e-12)
    assertTrue(expectErr(lu.solveTransposeInto(rhsT, rhsT)) is LinearAlgebraFailure.InvalidInput)

    // Multi-RHS solve.
    val rhsMat = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(8.0, 1.0),
          doubleArrayOf(-11.0, 0.0),
          doubleArrayOf(-3.0, 0.0),
        ),
      ),
    )
    val xMat = expectOk(lu.solveMultiple(rhsMat))
    val check = expectOk(a.multiply(xMat))
    for (r in 0 until 3) {
      for (c in 0 until 2) {
        assertEquals(rhsMat[r, c], check[r, c], 1e-12)
      }
    }

    // Secondary inverse convenience.
    val inv = expectOk(lu.inverse())
    val prodId = expectOk(a.multiply(inv))
    for (r in 0 until 3) {
      for (c in 0 until 3) {
        assertEquals(if (r == c) 1.0 else 0.0, prodId[r, c], 1e-12)
      }
    }
  }

  @Test
  fun lu_distinguishesExactZeroNearSingularAndDeterminantRegimes() {
    val zero = expectOk(DenseMatrix.zeros(2, 2))
    val zFail = expectErr(LuDecomposition.factorize(zero))
    assertTrue(zFail is LinearAlgebraFailure.ExactZeroPivot)
    assertEquals(DeterminantResult.Zero, expectOk(LuDecomposition.determinant(zero)))

    val singular = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(1.0, 2.0), doubleArrayOf(2.0, 4.0))))
    assertTrue(expectErr(LuDecomposition.factorize(singular)) is LinearAlgebraFailure.ExactZeroPivot)
    assertEquals(DeterminantResult.Zero, expectOk(LuDecomposition.determinant(singular)))

    // diag(1e200, 1e-200): default pivotTol rejects; pivotTol=0.0 succeeds with det = 1.0.
    val extreme = expectOk(DenseMatrix.diagonal(doubleArrayOf(1e200, 1e-200)))
    val nearFail = expectErr(LuDecomposition.factorize(extreme))
    assertTrue("Expected NearSingularPivot, got $nearFail", nearFail is LinearAlgebraFailure.NearSingularPivot)
    val ns = nearFail as LinearAlgebraFailure.NearSingularPivot
    assertEquals(1, ns.step)
    assertEquals(1e-200, ns.pivotMagnitude, 0.0)
    assertEquals(1e200, ns.matrixScale, 0.0)

    val extremeLu = expectOk(LuDecomposition.factorize(extreme, pivotTol = 0.0))
    val extremeDet = expectOk(extremeLu.determinant())
    assertTrue(extremeDet is DeterminantResult.Finite)
    assertEquals(1.0, (extremeDet as DeterminantResult.Finite).value, 1e-12)
    assertEquals(1, extremeDet.sign)
    assertEquals(0.0, extremeDet.logAbs, 1e-12)

    // 0.01 * I_100 -> Finite (1e-200)
    val detFinite = expectOk(LuDecomposition.determinant(expectOk(DenseMatrix.diagonal(DoubleArray(100) { 0.01 }))))
    assertTrue(detFinite is DeterminantResult.Finite)
    assertEquals(1, (detFinite as DeterminantResult.Finite).sign)
    assertEquals(100.0 * ln(0.01), detFinite.logAbs, 1e-11)

    // 0.01 * I_170 -> Underflow (NOT Zero, NOT Finite(0.0))
    val dUnder = DoubleArray(170) { 0.01 }
    dUnder[0] = -0.01
    val detUnder = expectOk(LuDecomposition.determinant(expectOk(DenseMatrix.diagonal(dUnder))))
    assertTrue("Expected Underflow, got $detUnder", detUnder is DeterminantResult.Underflow)
    assertEquals(-1, (detUnder as DeterminantResult.Underflow).sign)
    assertEquals(170.0 * ln(0.01), detUnder.logAbs, 1e-11)

    // 100.0 * I_170 -> Overflow
    val dOver = DoubleArray(170) { 100.0 }
    dOver[0] = -100.0
    val detOver = expectOk(LuDecomposition.determinant(expectOk(DenseMatrix.diagonal(dOver))))
    assertTrue("Expected Overflow, got $detOver", detOver is DeterminantResult.Overflow)
    assertEquals(-1, (detOver as DeterminantResult.Overflow).sign)
    assertEquals(170.0 * ln(100.0), detOver.logAbs, 1e-11)

    // Finite subnormal determinant: 0.01 * I_158 (~1e-316).
    val detSub = expectOk(LuDecomposition.determinant(expectOk(DenseMatrix.diagonal(DoubleArray(158) { 0.01 }))))
    assertTrue(detSub is DeterminantResult.Finite)
    assertTrue((detSub as DeterminantResult.Finite).value > 0.0)
    assertTrue(detSub.value < MathTolerances.MIN_NORMAL_DOUBLE)
  }

  @Test
  fun qr_verifiesOrthogonalityLeastSquaresRankDeficiencyAndHouseholderScaling() {
    val wide = expectOk(DenseMatrix.zeros(2, 3))
    assertTrue(expectErr(QrDecomposition.factorize(wide)) is LinearAlgebraFailure.InvalidInput)

    // Overdetermined linear regression y = 1 + 2*t on t = [0, 1, 2, 3] with small noise.
    val a = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(1.0, 0.0),
          doubleArrayOf(1.0, 1.0),
          doubleArrayOf(1.0, 2.0),
          doubleArrayOf(1.0, 3.0),
        ),
      ),
    )
    val b = doubleArrayOf(1.1, 2.9, 5.1, 6.9)
    val qr = expectOk(QrDecomposition.factorize(a))
    assertEquals(2, qr.numericalRank)

    val q = expectOk(qr.buildThinQ())
    val r = qr.copyThinR()
    assertTrue(expectOk(q.isOrthogonal(absTol = 1e-13, relTol = 1e-13)))

    val qrProd = expectOk(q.multiply(r))
    val perm = qr.copyColumnPermutation()
    for (row in 0 until 4) {
      for (col in 0 until 2) {
        assertEquals(a[row, perm[col]], qrProd[row, col], 1e-13)
      }
    }

    val x = expectOk(qr.solveLeastSquares(b))
    // Normal equation orthogonality: A^T (b - A x) ≈ 0.
    val res = expectOk(MatrixNorms.residual(a, x, b))
    val normalRes = expectOk(a.multiplyTransposeVector(res))
    assertEquals(0.0, normalRes[0], 1e-12)
    assertEquals(0.0, normalRes[1], 1e-12)

    val qtBuf = DoubleArray(4)
    assertTrue(expectErr(qr.applyQTransposeInto(b, b)) is LinearAlgebraFailure.InvalidInput)
    expectOk(qr.applyQTransposeInto(b, qtBuf))
    assertArrayEquals(expectOk(qr.applyQTranspose(b)), qtBuf, 1e-14)

    // Multi-RHS least squares.
    val bMat = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(1.0, 1.1),
          doubleArrayOf(3.0, 2.9),
          doubleArrayOf(5.0, 5.1),
          doubleArrayOf(7.0, 6.9),
        ),
      ),
    )
    val xMat = expectOk(qr.solveLeastSquaresMultiple(bMat))
    assertEquals(1.0, xMat[0, 0], 1e-12)
    assertEquals(2.0, xMat[1, 0], 1e-12)

    // Rank-deficient matrix: solveLeastSquares rejects; solveBasicLeastSquares gives basic solution.
    val rankDef = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(1.0, 2.0),
          doubleArrayOf(2.0, 4.0),
          doubleArrayOf(3.0, 6.0),
        ),
      ),
    )
    val qrDef = expectOk(QrDecomposition.factorize(rankDef))
    assertEquals(1, qrDef.numericalRank)
    val rhsDef = doubleArrayOf(3.0, 6.0, 9.0)
    assertTrue(expectErr(qrDef.solveLeastSquares(rhsDef)) is LinearAlgebraFailure.RankDeficient)
    val xBasic = expectOk(qrDef.solveBasicLeastSquares(rhsDef))
    assertEquals(1, xBasic.count { abs(it) > 0.0 })
    val resDef = expectOk(MatrixNorms.residual(rankDef, xBasic, rhsDef))
    assertEquals(0.0, resDef[0], 1e-12)
    assertEquals(0.0, resDef[1], 1e-12)
    assertEquals(0.0, resDef[2], 1e-12)

    // Unit-normalized Householder reflector extreme scaling.
    val wExpected0 = 2.0 / sqrt(5.0)
    val wExpected1 = 1.0 / sqrt(5.0)

    val refBig = expectOk(QrDecomposition.buildHouseholderReflector(doubleArrayOf(3e200, 4e200)))!!
    assertEquals(wExpected0, refBig.unitVector[0], 1e-15)
    assertEquals(wExpected1, refBig.unitVector[1], 1e-15)
    assertEquals(-5e200, refBig.diagonal, 1e186)

    val refTiny = expectOk(QrDecomposition.buildHouseholderReflector(doubleArrayOf(3e-200, 4e-200)))!!
    assertEquals(wExpected0, refTiny.unitVector[0], 1e-15)
    assertEquals(wExpected1, refTiny.unitVector[1], 1e-15)
    assertEquals(-5e-200, refTiny.diagonal, 1e-214)

    // Genuine IEEE-754 diagonal overflow: sqrt(2) * 1.5e308 > Double.MAX_VALUE.
    assertTrue(
      expectErr(
        QrDecomposition.buildHouseholderReflector(doubleArrayOf(1.5e308, 1.5e308)),
      ) is LinearAlgebraFailure.NonFiniteOutput,
    )
    // sqrt(2) * 1e308 stays finite.
    val refEdge = expectOk(QrDecomposition.buildHouseholderReflector(doubleArrayOf(1e308, 1e308)))!!
    assertEquals(-sqrt(2.0) * 1e308, refEdge.diagonal, 1e294)
  }

  @Test
  fun cholesky_verifiesFactorizationDeterminantAndFailureModes() {
    val spd = expectOk(
      DenseMatrix.fromRows(
        arrayOf(
          doubleArrayOf(4.0, 12.0, -16.0),
          doubleArrayOf(12.0, 37.0, -43.0),
          doubleArrayOf(-16.0, -43.0, 98.0),
        ),
      ),
    )
    val chol = expectOk(CholeskyDecomposition.factorize(spd))
    val l = chol.copyL()
    assertArrayEquals(
      doubleArrayOf(2.0, 0.0, 0.0, 6.0, 1.0, 0.0, -8.0, 5.0, 3.0),
      l.copyData(),
      1e-12,
    )
    val det = expectOk(chol.determinant())
    assertTrue(det is DeterminantResult.Finite)
    assertEquals(36.0, (det as DeterminantResult.Finite).value, 1e-11)

    val b = doubleArrayOf(1.0, 2.0, 3.0)
    val x = expectOk(chol.solve(b))
    val ax = expectOk(spd.multiplyVector(x))
    assertArrayEquals(b, ax, 1e-11)
    assertTrue(expectErr(chol.solveInto(b, b)) is LinearAlgebraFailure.InvalidInput)

    val rhsMat = expectOk(DenseMatrix.identity(3))
    val inv = expectOk(chol.solveMultiple(rhsMat))
    val check = expectOk(spd.multiply(inv))
    for (r in 0 until 3) {
      for (c in 0 until 3) {
        assertEquals(if (r == c) 1.0 else 0.0, check[r, c], 1e-11)
      }
    }

    val nonSym = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(4.0, 1.0), doubleArrayOf(2.0, 4.0))))
    assertTrue(expectErr(CholeskyDecomposition.factorize(nonSym)) is LinearAlgebraFailure.NonSymmetric)

    val indefinite = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(1.0, 2.0), doubleArrayOf(2.0, 1.0))))
    assertTrue(expectErr(CholeskyDecomposition.factorize(indefinite)) is LinearAlgebraFailure.NotPositiveDefinite)

    val semiDef = expectOk(DenseMatrix.fromRows(arrayOf(doubleArrayOf(1.0, 1.0), doubleArrayOf(1.0, 1.0))))
    assertTrue(expectErr(CholeskyDecomposition.factorize(semiDef)) is LinearAlgebraFailure.NotPositiveDefinite)

    val underChol = expectOk(CholeskyDecomposition.factorize(expectOk(DenseMatrix.diagonal(DoubleArray(170) { 0.01 }))))
    assertTrue(expectOk(underChol.determinant()) is DeterminantResult.Underflow)
    val overChol = expectOk(CholeskyDecomposition.factorize(expectOk(DenseMatrix.diagonal(DoubleArray(170) { 100.0 }))))
    assertTrue(expectOk(overChol.determinant()) is DeterminantResult.Overflow)
  }
}
