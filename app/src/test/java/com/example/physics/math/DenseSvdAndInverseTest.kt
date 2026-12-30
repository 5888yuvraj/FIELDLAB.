package com.example.physics.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

class DenseSvdAndInverseTest {

  private fun assertSvdIntegrity(a: DenseMatrix, svd: SvdDecomposition, tol: Double = 1e-11) {
    assertTrue("SVD should converge", svd.converged)
    assertTrue("Relative recon error too large: ${svd.relativeReconstructionError}", svd.relativeReconstructionError <= tol)
    assertTrue("U orthogonality error too large: ${svd.uOrthogonalityError}", svd.uOrthogonalityError <= tol)
    assertTrue("V orthogonality error too large: ${svd.vOrthogonalityError}", svd.vOrthogonalityError <= tol)
    val s = svd.copySingularValues()
    for (i in s.indices) {
      assertTrue("Singular value must be >= 0: ${s[i]}", s[i] >= 0.0)
      if (i > 0) assertTrue("Singular values must be non-increasing", s[i - 1] >= s[i])
    }
    assertEquals(a.rows, svd.u.rows)
    assertEquals(svd.rankK, svd.u.cols)
    assertEquals(a.cols, svd.v.rows)
    assertEquals(svd.rankK, svd.v.cols)
  }

  private fun assertMatrixClose(expected: DenseMatrix, actual: DenseMatrix, tol: Double) {
    assertEquals(expected.rows, actual.rows)
    assertEquals(expected.cols, actual.cols)
    for (r in 0 until expected.rows) {
      for (c in 0 until expected.cols) {
        assertEquals("Mismatch at ($r,$c)", expected[r, c], actual[r, c], tol)
      }
    }
  }

  @Test
  fun svd_squareTallWideAndReferenceSingularValues() {
    // Classic 2x2 textbook matrix: [[3, 1], [1, 3]] -> sigma = [4, 2]
    val sq = (DenseMatrix.fromRows(arrayOf(doubleArrayOf(3.0, 1.0), doubleArrayOf(1.0, 3.0)))
      as LinearAlgebraResult.Ok).value
    val svdSq = (DenseSvdSolver.decompose(sq) as SvdResult.Ok).value
    assertSvdIntegrity(sq, svdSq)
    assertEquals(4.0, svdSq.singularValueAt(0), 1e-13)
    assertEquals(2.0, svdSq.singularValueAt(1), 1e-13)
    assertEquals(2.0, (svdSq.conditionDiagnostics() as SvdResult.Ok).value.cond2!!, 1e-12)

    // Tall 4x2 matrix
    val tall = (DenseMatrix.fromRows(
      arrayOf(
        doubleArrayOf(1.0, 2.0),
        doubleArrayOf(3.0, 4.0),
        doubleArrayOf(5.0, 6.0),
        doubleArrayOf(7.0, 8.0),
      ),
    ) as LinearAlgebraResult.Ok).value
    val svdTall = (DenseSvdSolver.decompose(tall) as SvdResult.Ok).value
    assertSvdIntegrity(tall, svdTall)
    assertEquals(2, svdTall.rankK)
    assertEquals(2, svdTall.numericalRank())

    // Wide 2x4 matrix (transpose of tall -> identical singular values!)
    val wide = tall.transpose()
    val svdWide = (DenseSvdSolver.decompose(wide) as SvdResult.Ok).value
    assertSvdIntegrity(wide, svdWide)
    assertEquals(svdTall.singularValueAt(0), svdWide.singularValueAt(0), 1e-12)
    assertEquals(svdTall.singularValueAt(1), svdWide.singularValueAt(1), 1e-12)
  }

  @Test
  fun svd_rankDeficientAndZeroMatrixAndPseudoinverseIdentities() {
    // Rank-1 3x3 matrix: outer product [1, 2, 3]^T * [4, 5, 6]
    val r1 = (DenseMatrix.fromRows(
      arrayOf(
        doubleArrayOf(4.0, 5.0, 6.0),
        doubleArrayOf(8.0, 10.0, 12.0),
        doubleArrayOf(12.0, 15.0, 18.0),
      ),
    ) as LinearAlgebraResult.Ok).value
    val svdR1 = (DenseSvdSolver.decompose(r1) as SvdResult.Ok).value
    assertSvdIntegrity(r1, svdR1, tol = 1e-11)
    assertEquals(1, svdR1.numericalRank(1e-10))
    val condR1 = (svdR1.conditionDiagnostics(1e-10) as SvdResult.Ok).value
    assertTrue(condR1.isRankDeficient)
    assertNull(condR1.cond2)

    // Exact Moore–Penrose identities: A A+ A = A, A+ A A+ = A+, (A A+)^T = A A+, (A+ A)^T = A+ A
    val pinv = (svdR1.pseudoinverse(1e-10) as SvdResult.Ok).value
    val aPinv = (r1.multiply(pinv) as LinearAlgebraResult.Ok).value
    val pinvA = (pinv.multiply(r1) as LinearAlgebraResult.Ok).value
    val aPinvA = (aPinv.multiply(r1) as LinearAlgebraResult.Ok).value
    val pinvAPinv = (pinvA.multiply(pinv) as LinearAlgebraResult.Ok).value
    assertMatrixClose(r1, aPinvA, 1e-11)
    assertMatrixClose(pinv, pinvAPinv, 1e-11)
    assertMatrixClose(aPinv, aPinv.transpose(), 1e-11)
    assertMatrixClose(pinvA, pinvA.transpose(), 1e-11)

    // Zero matrix
    val z = (DenseMatrix.zeros(3, 4) as LinearAlgebraResult.Ok).value
    val svdZ = (DenseSvdSolver.decompose(z) as SvdResult.Ok).value
    assertSvdIntegrity(z, svdZ, tol = 1e-15)
    assertEquals(0, svdZ.numericalRank())
    assertEquals(0.0, svdZ.shannonEffectiveRank(), 0.0)
    assertEquals(0, (svdZ.effectiveRankByEnergy(0.9) as SvdResult.Ok).value)
    val condZ = (svdZ.conditionDiagnostics() as SvdResult.Ok).value
    assertTrue(condZ.isZeroMatrix)
    assertNull(condZ.cond2)
    val pinvZ = (svdZ.pseudoinverse() as SvdResult.Ok).value
    assertEquals(0.0, MatrixNorms.normMax(pinvZ), 0.0)
  }

  @Test
  fun svd_leastSquaresAndEffectiveRank() {
    // Overdetermined linear fit y = 2 + 3 x
    val xs = doubleArrayOf(0.0, 1.0, 2.0, 3.0, 4.0)
    val a = (DenseMatrix.fromRows(Array(xs.size) { i -> doubleArrayOf(1.0, xs[i]) }) as LinearAlgebraResult.Ok).value
    val b = DoubleArray(xs.size) { 2.0 + 3.0 * xs[it] }
    val svd = (DenseSvdSolver.decompose(a) as SvdResult.Ok).value
    val ls = (svd.solveLeastSquares(b) as SvdResult.Ok).value
    val xSol = ls.copySolution()
    assertEquals(2.0, xSol[0], 1e-12)
    assertEquals(3.0, xSol[1], 1e-12)
    assertEquals(0.0, ls.residualNorm2, 1e-12)

    // Minimum-norm underdetermined solve: x + y = 2 -> minimum norm solution is [1, 1]
    val under = (DenseMatrix.fromRows(arrayOf(doubleArrayOf(1.0, 1.0))) as LinearAlgebraResult.Ok).value
    val svdU = (DenseSvdSolver.decompose(under) as SvdResult.Ok).value
    val lsU = (svdU.solveLeastSquares(doubleArrayOf(2.0)) as SvdResult.Ok).value
    assertEquals(1.0, lsU.copySolution()[0], 1e-13)
    assertEquals(1.0, lsU.copySolution()[1], 1e-13)

    // Effective rank diagnostics
    val diag = (DenseMatrix.diagonal(doubleArrayOf(10.0, 1.0, 0.01)) as LinearAlgebraResult.Ok).value
    val svdD = (DenseSvdSolver.decompose(diag) as SvdResult.Ok).value
    assertEquals(1, (svdD.effectiveRankByEnergy(0.95) as SvdResult.Ok).value)
    assertEquals(2, (svdD.effectiveRankByEnergy(0.9999) as SvdResult.Ok).value)
    val shannon = svdD.shannonEffectiveRank()
    assertTrue("Shannon effective rank should lie in (1, 3): $shannon", shannon > 1.0 && shannon < 3.0)
  }

  @Test
  fun svd_illConditionedHilbertAndTikhonovGcvLCurve() {
    // 6x6 Hilbert matrix: strongly ill-conditioned (cond2 ≈ 1.5e7)
    val n = 6
    val hRows = Array(n) { i -> DoubleArray(n) { j -> 1.0 / (i + j + 1.0) } }
    val h = (DenseMatrix.fromRows(hRows) as LinearAlgebraResult.Ok).value
    val svd = (DenseSvdSolver.decompose(h) as SvdResult.Ok).value
    assertSvdIntegrity(h, svd, tol = 1e-11)
    val cond = (svd.conditionDiagnostics() as SvdResult.Ok).value
    assertNotNull(cond.cond2)
    assertTrue("Hilbert 6x6 cond2 should exceed 1e7, got ${cond.cond2}", cond.cond2!! > 1e7)

    // Exact solution xTrue = [1, 1, ..., 1], add mild deterministic perturbation to RHS
    val xTrue = DoubleArray(n) { 1.0 }
    val bExact = (h.multiplyVector(xTrue) as LinearAlgebraResult.Ok).value
    val noise = doubleArrayOf(1e-4, -1e-4, 1.2e-4, -0.8e-4, 0.9e-4, -1.1e-4)
    val bNoisy = DoubleArray(n) { bExact[it] + noise[it] }

    val unreg = (svd.solveTikhonov(bNoisy, 0.0) as SvdResult.Ok).value
    val reg = (svd.solveTikhonov(bNoisy, 1e-3) as SvdResult.Ok).value
    assertTrue("Regularization should drastically reduce solution norm blow-up", reg.solutionNorm2 < unreg.solutionNorm2 * 1e-2)
    assertTrue("Residual norm should increase with larger lambda", reg.residualNorm2 >= unreg.residualNorm2)
    assertTrue("Effective DoF should decrease with larger lambda", reg.effectiveDoF < unreg.effectiveDoF)

    // Sweep lambda over decades and verify GCV + L-curve diagnostics
    val lambdas = DoubleArray(15) { i -> 10.0.pow(-6.0 + i * 0.5) }
    val sweep = (svd.sweepTikhonov(bNoisy, lambdas) as SvdResult.Ok).value
    assertEquals(lambdas.size, sweep.solutions.size)
    assertNotNull("Expected finite GCV minimum", sweep.bestGcvLambda)
    assertNotNull("Expected L-curve corner index", sweep.lCurveCornerIndex)
    // Verify monotonicity along L-curve: residual increases while solution norm decreases as lambda rises
    for (i in 1 until sweep.solutions.size) {
      assertTrue(sweep.solutions[i].residualNorm2 >= sweep.solutions[i - 1].residualNorm2 - 1e-15)
      assertTrue(sweep.solutions[i].solutionNorm2 <= sweep.solutions[i - 1].solutionNorm2 + 1e-15)
    }
    // Check that invalid inputs fail cleanly
    assertTrue(svd.solveTikhonov(bNoisy, -1e-3) is SvdResult.Err)
    assertTrue(svd.sweepTikhonov(bNoisy, DoubleArray(0)) is SvdResult.Err)
    assertTrue(abs(unreg.effectiveDoF - n.toDouble()) < 1e-8)
  }
}
