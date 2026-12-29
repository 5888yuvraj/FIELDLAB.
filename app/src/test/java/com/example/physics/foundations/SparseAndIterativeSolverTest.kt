package com.example.physics.foundations

import com.example.physics.math.Complex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class SparseAndIterativeSolverTest {

  private fun assertVecClose(expected: DoubleArray, actual: DoubleArray, tol: Double = 1e-9) {
    assertEquals("Vector length mismatch", expected.size, actual.size)
    var maxErr = 0.0
    for (i in expected.indices) {
      maxErr = maxOf(maxErr, abs(expected[i] - actual[i]))
    }
    assertTrue("Max vector error $maxErr exceeds tol $tol", maxErr <= tol)
  }

  @Test
  fun csrConstruction_duplicatesZeroDropTransposeAndIsolation() {
    // Unsorted triplets with duplicates, cancellation to zero, and empty row 2
    val triplets = listOf(
      SparseTriplet(1, 2, 3.0),
      SparseTriplet(0, 0, 2.0),
      SparseTriplet(0, 0, 1.5),   // duplicate -> 3.5
      SparseTriplet(0, 2, 4.0),
      SparseTriplet(0, 2, -4.0),  // cancels to 0 -> dropped
      SparseTriplet(1, 0, -1.0),
      SparseTriplet(3, 1, 5.0),
    )
    val mat = (SparseCsrMatrix.fromTriplets(4, 3, triplets) as SparseResult.Ok).value
    assertEquals(4, mat.rows)
    assertEquals(3, mat.cols)
    assertEquals(4, mat.nnz) // (0,0)=3.5, (1,0)=-1, (1,2)=3, (3,1)=5
    assertEquals(1, mat.emptyRowCount)
    assertEquals(3.5, mat[0, 0], 1e-15)
    assertEquals(0.0, mat[0, 2], 1e-15)
    assertEquals(-1.0, mat[1, 0], 1e-15)
    assertEquals(3.0, mat[1, 2], 1e-15)
    assertEquals(5.0, mat[3, 1], 1e-15)
    assertEquals(0.0, mat.rowSum(2), 1e-15)

    // Defensive copy isolation
    val vals = mat.copyValues()
    vals[0] = -999.0
    assertEquals(3.5, mat[0, 0], 1e-15)

    // SpMV & transpose SpMV
    val x = doubleArrayOf(2.0, -1.0, 4.0)
    assertVecClose(doubleArrayOf(7.0, 10.0, 0.0, -5.0), mat.multiply(x), 1e-14)
    val t = mat.transpose()
    assertEquals(3, t.rows)
    assertEquals(4, t.cols)
    assertEquals(4, t.nnz)
    val y = doubleArrayOf(1.0, 2.0, 3.0, -1.0)
    assertVecClose(mat.multiplyTranspose(y), t.multiply(y), 1e-14)

    // Sparse addition & scaling
    val scaled = mat.scale(2.0)
    assertEquals(7.0, scaled[0, 0], 1e-15)
    assertVecClose(doubleArrayOf(14.0, 20.0, 0.0, -10.0), (mat + mat).multiply(x), 1e-14)
    assertEquals(0, (mat - mat).nnz)

    // Norms
    assertEquals(5.0, mat.normMax(), 1e-15)
    assertEquals(5.0, mat.normInf(), 1e-15)
    assertEquals(5.0, mat.norm1(), 1e-15)
    assertEquals(sqrt(3.5 * 3.5 + 1.0 + 9.0 + 25.0), mat.normFrobenius(), 1e-14)

    // Invalid raw CSR rejected
    val badRowPtr = SparseCsrMatrix.fromRawCsr(2, 2, intArrayOf(0, 2, 1), intArrayOf(0, 1), doubleArrayOf(1.0, 2.0))
    assertTrue(badRowPtr is SparseResult.Err && badRowPtr.failure is SparseFailure.StructuralError)

    val unsortedCols = SparseCsrMatrix.fromRawCsr(1, 3, intArrayOf(0, 2), intArrayOf(2, 1), doubleArrayOf(1.0, 2.0))
    assertTrue(unsortedCols is SparseResult.Err && unsortedCols.failure is SparseFailure.StructuralError)

    val oob = SparseCsrMatrix.fromTriplets(2, 2, listOf(SparseTriplet(0, 2, 1.0)))
    assertTrue(oob is SparseResult.Err && oob.failure is SparseFailure.InvalidIndex)

    val nan = SparseCsrMatrix.fromTriplets(2, 2, listOf(SparseTriplet(0, 0, Double.NaN)))
    assertTrue(nan is SparseResult.Err && nan.failure is SparseFailure.NonFiniteInput)
  }

  @Test
  fun complexCsr_duplicatesAdjointAndSpMV() {
    val triplets = listOf(
      ComplexSparseTriplet(0, 1, 1.0, 2.0),
      ComplexSparseTriplet(0, 1, 0.5, -1.0), // -> (1.5, 1.0)
      ComplexSparseTriplet(1, 0, 1.5, -1.0),
      ComplexSparseTriplet(0, 0, 3.0, 0.0),
      ComplexSparseTriplet(1, 1, -2.0, 0.0),
    )
    val cMat = (ComplexCsrMatrix.fromTriplets(2, 2, triplets) as SparseResult.Ok).value
    assertEquals(0.0, cMat.hermitianError(), 1e-15)
    val v = arrayOf(Complex(1.0, -1.0), Complex(2.0, 1.0))
    val prod = cMat.multiply(v)
    // row0: 3*(1-i) + (1.5+i)*(2+i) = (3-3i) + (2+3.5i) = 5 + 0.5i
    assertEquals(5.0, prod[0].re, 1e-14)
    assertEquals(0.5, prod[0].im, 1e-14)
    assertEquals(0.0, cMat.adjoint().hermitianError(), 1e-15)
  }

  @Test
  fun conjugateGradient_spdConvergencePreconditioningAndFailurePaths() {
    // 1D SPD tridiagonal Poisson matrix of size 50 with variable diagonal scaling
    val n = 50
    val trips = ArrayList<SparseTriplet>(3 * n)
    for (i in 0 until n) {
      val scale = if (i < n / 2) 1.0 else 100.0
      trips.add(SparseTriplet(i, i, 2.0 * scale))
      if (i > 0) trips.add(SparseTriplet(i, i - 1, -1.0 * minOf(scale, if (i - 1 < n / 2) 1.0 else 100.0)))
      if (i < n - 1) trips.add(SparseTriplet(i, i + 1, -1.0 * minOf(scale, if (i + 1 < n / 2) 1.0 else 100.0)))
    }
    val a = (SparseCsrMatrix.fromTriplets(n, n, trips) as SparseResult.Ok).value
    assertTrue(a.isSymmetric())

    val xTrue = DoubleArray(n) { i -> (i + 1).toDouble() / n.toDouble() }
    val b = a.multiply(xTrue)

    val jacobiRes = ConjugateGradient.solve(
      a, b,
      config = IterativeSolverConfig(absTol = 1e-12, relTol = 1e-11, maxIterations = 500, preconditioner = PreconditionerType.JACOBI),
    )
    val plainRes = ConjugateGradient.solve(
      a, b,
      config = IterativeSolverConfig(absTol = 1e-12, relTol = 1e-11, maxIterations = 500, preconditioner = PreconditionerType.NONE),
    )
    assertEquals(IterativeSolverStatus.CONVERGED, jacobiRes.status)
    assertEquals(IterativeSolverStatus.CONVERGED, plainRes.status)
    assertVecClose(xTrue, jacobiRes.copySolution(), 1e-9)
    assertTrue("Jacobi should take fewer iterations (${jacobiRes.iterations} vs ${plainRes.iterations})",
      jacobiRes.iterations < plainRes.iterations)
    assertTrue(jacobiRes.copyResidualHistory().size >= 2)

    // Iteration-limit termination
    val limited = ConjugateGradient.solve(
      a, b,
      config = IterativeSolverConfig(absTol = 1e-14, relTol = 1e-14, maxIterations = 2),
    )
    assertEquals(IterativeSolverStatus.MAX_ITERATIONS, limited.status)

    // Zero RHS
    val zeroRes = ConjugateGradient.solve(a, DoubleArray(n))
    assertEquals(IterativeSolverStatus.ZERO_RHS, zeroRes.status)
    assertVecClose(DoubleArray(n), zeroRes.copySolution(), 1e-15)

    // Nonsymmetric matrix rejected explicitly by CG
    val nonsym = (SparseCsrMatrix.fromTriplets(2, 2, listOf(
      SparseTriplet(0, 0, 2.0), SparseTriplet(0, 1, 1.0), SparseTriplet(1, 1, 2.0),
    )) as SparseResult.Ok).value
    val rej = ConjugateGradient.solve(nonsym, doubleArrayOf(1.0, 1.0))
    assertEquals(IterativeSolverStatus.INVALID_INPUT, rej.status)

    // Indefinite symmetric matrix rejected as NON_SPD_DETECTED
    val indef = (SparseCsrMatrix.fromTriplets(2, 2, listOf(
      SparseTriplet(0, 0, 1.0), SparseTriplet(1, 1, -2.0),
    )) as SparseResult.Ok).value
    val indefRes = ConjugateGradient.solve(indef, doubleArrayOf(1.0, 1.0))
    assertEquals(IterativeSolverStatus.NON_SPD_DETECTED, indefRes.status)
  }

  @Test
  fun bicgstab_nonsymmetricAndBreakdownHandling() {
    // Strongly nonsymmetric advection-diffusion-like 1D operator
    val n = 40
    val trips = ArrayList<SparseTriplet>(3 * n)
    for (i in 0 until n) {
      trips.add(SparseTriplet(i, i, 4.0))
      if (i > 0) trips.add(SparseTriplet(i, i - 1, -2.2)) // upwind dominance -> nonsymmetric
      if (i < n - 1) trips.add(SparseTriplet(i, i + 1, -0.8))
    }
    val a = (SparseCsrMatrix.fromTriplets(n, n, trips) as SparseResult.Ok).value
    assertFalse(a.isSymmetric())
    val xTrue = DoubleArray(n) { i -> 1.0 + 0.05 * i }
    val b = a.multiply(xTrue)

    val res = BiCgStab.solve(
      a, b,
      config = IterativeSolverConfig(absTol = 1e-12, relTol = 1e-11, maxIterations = 500, preconditioner = PreconditionerType.JACOBI),
    )
    assertEquals(IterativeSolverStatus.CONVERGED, res.status)
    assertVecClose(xTrue, res.copySolution(), 1e-10)

    // Zero diagonal with Jacobi triggers explicit BREAKDOWN
    val zeroDiag = (SparseCsrMatrix.fromTriplets(2, 2, listOf(
      SparseTriplet(0, 1, 1.0), SparseTriplet(1, 0, 1.0),
    )) as SparseResult.Ok).value
    val bd = BiCgStab.solve(
      zeroDiag, doubleArrayOf(1.0, 2.0),
      config = IterativeSolverConfig(preconditioner = PreconditionerType.JACOBI),
    )
    assertEquals(IterativeSolverStatus.BREAKDOWN, bd.status)

    // Complex BiCGSTAB on (I + i H) system
    val cTrips = listOf(
      ComplexSparseTriplet(0, 0, 1.0, 2.0), ComplexSparseTriplet(0, 1, 0.0, -0.5),
      ComplexSparseTriplet(1, 0, 0.0, -0.5), ComplexSparseTriplet(1, 1, 1.0, 3.0),
      ComplexSparseTriplet(1, 2, 0.0, -0.5), ComplexSparseTriplet(2, 1, 0.0, -0.5),
      ComplexSparseTriplet(2, 2, 1.0, 1.5),
    )
    val cMat = (ComplexCsrMatrix.fromTriplets(3, 3, cTrips) as SparseResult.Ok).value
    val xRe = doubleArrayOf(1.0, -0.5, 2.0)
    val xIm = doubleArrayOf(0.25, 1.5, -1.0)
    val bRe = DoubleArray(3); val bIm = DoubleArray(3)
    cMat.multiplyInto(xRe, xIm, bRe, bIm)
    val cRes = ComplexBiCgStab.solve(cMat, bRe, bIm, config = IterativeSolverConfig(absTol = 1e-13, relTol = 1e-12))
    assertEquals(IterativeSolverStatus.CONVERGED, cRes.status)
    assertVecClose(xRe, cRes.copySolutionRe(), 1e-11)
    assertVecClose(xIm, cRes.copySolutionIm(), 1e-11)
  }
}
