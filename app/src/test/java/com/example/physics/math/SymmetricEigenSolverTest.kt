package com.example.physics.math

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class SymmetricEigenSolverTest {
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

  private fun diag(vararg entries: Double): DenseMatrix =
    expectLaOk(DenseMatrix.diagonal(entries))

  private fun eye(n: Int): DenseMatrix =
    expectLaOk(DenseMatrix.identity(n))

  // --- Binary64 exact exponent & scaling helper tests ---

  @Test
  fun binaryScalingHelpers_exactNormalSubnormalAndRoundingSemantics() {
    assertEquals(0, extractBinaryExponent(1.0))
    assertEquals(1, extractBinaryExponent(2.0))
    assertEquals(-1022, extractBinaryExponent(MathTolerances.MIN_NORMAL_DOUBLE))
    assertEquals(-1074, extractBinaryExponent(Double.MIN_VALUE))
    assertEquals(664, extractBinaryExponent(scaleByPow2Exact(1.0, 664)))

    assertEquals(0L, scaleByPow2Exact(-0.0, 5).toRawBits())
    assertEquals(0L, scaleByPow2Exact(-0.0, 0).toRawBits())
    assertEquals(1.5, scaleByPow2Exact(scaleByPow2Exact(1.5, 1023), -1023), 0.0)
    assertEquals(Double.POSITIVE_INFINITY, scaleByPow2Exact(1.0, 2000), 0.0)
    assertEquals(Double.NEGATIVE_INFINITY, scaleByPow2Exact(-1.0, 2000), 0.0)
    assertEquals(0.0, scaleByPow2Exact(1.0, -2000), 0.0)

    // Ties-to-even at 2^-1075: 1.0 * 2^-1075 rounds to 0.0 (even).
    assertEquals(0.0, scaleByPow2Exact(1.0, -1075), 0.0)
    // 1.05 * 2^-1075 > 0.5 * 2^-1074 rounds up to Double.MIN_VALUE.
    assertEquals(Double.MIN_VALUE, scaleByPow2Exact(1.05, -1075), 0.0)
    // Exact power-of-two subnormal round-trip.
    val u = scaleByPow2Exact(1.0, -410)
    val scaledSub = scaleByPow2Exact(u, -664)
    assertEquals(Double.MIN_VALUE, scaledSub, 0.0)
    assertEquals(u, scaleByPow2Exact(scaledSub, 664), 0.0)
  }

  // --- Input validation, limits, and exact-diagonal fast path ---

  @Test
  fun solve_validatesEmptyNonSquareNonSymmetricAndConfigLimits() {
    // DenseMatrix rejects empty (0x0) matrices at construction boundary.
    val emptyResult = DenseMatrix.fromRowMajor(0, 0, DoubleArray(0))
    assertTrue(emptyResult is LinearAlgebraResult.Err)

    val rect = mat(doubleArrayOf(1.0, 2.0, 3.0), doubleArrayOf(4.0, 5.0, 6.0))
    assertTrue(expectErr(SymmetricEigenSolver.solve(rect)) is EigenFailure.DimensionMismatch)

    val nonSym = mat(doubleArrayOf(1.0, 2.0), doubleArrayOf(0.0, 3.0))
    val nsErr = expectErr(SymmetricEigenSolver.solve(nonSym))
    assertTrue(nsErr is EigenFailure.LinearAlgebra)
    assertTrue((nsErr as EigenFailure.LinearAlgebra).failure is LinearAlgebraFailure.NonSymmetric)

    val id2 = eye(2)
    assertTrue(
      expectErr(SymmetricEigenSolver.solve(id2, SymmetricEigenConfig(maxMatrixOrder = 0))) is EigenFailure.InvalidInput,
    )
    assertTrue(
      expectErr(
        SymmetricEigenSolver.solve(
          id2,
          SymmetricEigenConfig(maxMatrixOrder = SymmetricEigenSolver.HARD_MAX_MATRIX_ORDER + 1),
        ),
      ) is EigenFailure.InvalidInput,
    )
    assertTrue(
      expectErr(SymmetricEigenSolver.solve(id2, SymmetricEigenConfig(maxSweeps = 0))) is EigenFailure.InvalidInput,
    )
    assertTrue(
      expectErr(
        SymmetricEigenSolver.solve(
          id2,
          SymmetricEigenConfig(maxSweeps = SymmetricEigenSolver.HARD_MAX_SWEEPS + 1),
        ),
      ) is EigenFailure.InvalidInput,
    )
    assertTrue(
      expectErr(SymmetricEigenSolver.solve(id2, SymmetricEigenConfig(maxTotalRotations = 0L))) is EigenFailure.InvalidInput,
    )
    assertTrue(
      expectErr(
        SymmetricEigenSolver.solve(
          id2,
          SymmetricEigenConfig(maxTotalRotations = SymmetricEigenSolver.HARD_MAX_TOTAL_ROTATIONS + 1L),
        ),
      ) is EigenFailure.InvalidInput,
    )
    assertTrue(
      expectErr(SymmetricEigenSolver.solve(id2, SymmetricEigenConfig(convergenceRelTol = -1e-12))) is EigenFailure.InvalidTolerance,
    )
    assertTrue(
      expectErr(SymmetricEigenSolver.solve(id2, SymmetricEigenConfig(clusterAbsTol = Double.NaN))) is EigenFailure.InvalidTolerance,
    )
  }

  @Test
  fun solve_enforcesMatrixOrderLimitBeforeExactDiagonalFastPath() {
    val cfg = SymmetricEigenConfig(maxMatrixOrder = 8)
    expectOk(SymmetricEigenSolver.solve(eye(7), cfg))
    expectOk(SymmetricEigenSolver.solve(eye(8), cfg))

    val err = expectErr(SymmetricEigenSolver.solve(eye(9), cfg))
    assertTrue(err is EigenFailure.LimitExceeded)
    val limit = err as EigenFailure.LimitExceeded
    assertEquals("matrix_order", limit.limitKind)
    assertEquals(9L, limit.observed)
    assertEquals(8L, limit.limit)
    assertEquals(0, limit.sweepsPerformed)
    assertEquals(0L, limit.totalRotations)
  }

  @Test
  fun solve_oneByOneAndExactDiagonalFastPathPreserveBitValues() {
    val single = expectOk(SymmetricEigenSolver.solve(mat(doubleArrayOf(-0.0))))
    assertEquals(1, single.size)
    assertEquals(0L, single.eigenvalueAt(0).toRawBits())
    assertEquals(1.0, single.copyEigenvectors()[0, 0], 0.0)
    assertTrue(single.stats.usedExactDiagonalPath)
    assertEquals(0, single.stats.sweepsPerformed)
    assertEquals(0L, single.stats.totalRotations)

    val extremeDiag = diag(1e200, -0.0, 1e-200, -3.5)
    val res = expectOk(SymmetricEigenSolver.solve(extremeDiag))
    assertTrue(res.stats.usedExactDiagonalPath)
    assertEquals(0, res.stats.sweepsPerformed)
    assertEquals(0L, res.stats.totalRotations)
    assertEquals(1.0, res.stats.scalingFactor, 0.0)
    assertArrayEquals(doubleArrayOf(-3.5, 0.0, 1e-200, 1e200), res.copyEigenvalues(), 0.0)
    assertEquals(0L, res.eigenvalueAt(1).toRawBits())

    val subDiag = diag(2e-316, 1e-316)
    val subRes = expectOk(SymmetricEigenSolver.solve(subDiag))
    assertTrue(subRes.stats.usedExactDiagonalPath)
    assertTrue(subRes.stats.hasSubnormalInputs)
    assertTrue(subRes.stats.hasSubnormalEigenvalues)
    assertEquals(1e-316, subRes.eigenvalueAt(0), 0.0)
    assertEquals(2e-316, subRes.eigenvalueAt(1), 0.0)
  }

  @Test
  fun solve_defensiveCopiesPreventMutationOfResult() {
    val a = mat(doubleArrayOf(2.0, 1.0), doubleArrayOf(1.0, 2.0))
    val res = expectOk(SymmetricEigenSolver.solve(a))
    val eigs = res.copyEigenvalues()
    eigs[0] = -999.0
    assertEquals(1.0, res.eigenvalueAt(0), 0.0)

    val col = res.copyEigenvector(0)
    col[0] = 999.0
    assertEquals(1.0 / sqrt(2.0), abs(res.copyEigenvector(0)[0]), 1e-14)
  }

  // --- Analytical spectra, definiteness classes, sign conventions ---

  @Test
  fun solve_analyticalTwoByTwoAndDefinitenessClasses() {
    // Symmetric 2x2: [[2, 1], [1, 2]] -> eigenvalues 1, 3; eigenvectors normalized, largest-mag positive.
    val res = expectOk(SymmetricEigenSolver.solve(mat(doubleArrayOf(2.0, 1.0), doubleArrayOf(1.0, 2.0))))
    assertEquals(1.0, res.eigenvalueAt(0), 1e-14)
    assertEquals(3.0, res.eigenvalueAt(1), 1e-14)
    val v0 = res.copyEigenvector(0)
    val v1 = res.copyEigenvector(1)
    // Tie-break: lowest index (row 0) wins and must be positive.
    assertTrue("Expected v0[0] > 0, got ${v0[0]}", v0[0] > 0.0)
    assertTrue("Expected v1[0] > 0, got ${v1[0]}", v1[0] > 0.0)
    assertEquals(1.0 / sqrt(2.0), v0[0], 1e-14)
    assertEquals(-1.0 / sqrt(2.0), v0[1], 1e-14)
    assertEquals(1.0 / sqrt(2.0), v1[0], 1e-14)
    assertEquals(1.0 / sqrt(2.0), v1[1], 1e-14)

    // Negative-definite
    val nd = expectOk(SymmetricEigenSolver.solve(mat(doubleArrayOf(-4.0, -1.0), doubleArrayOf(-1.0, -4.0))))
    assertEquals(-5.0, nd.eigenvalueAt(0), 1e-14)
    assertEquals(-3.0, nd.eigenvalueAt(1), 1e-14)

    // Indefinite
    val ind = expectOk(SymmetricEigenSolver.solve(mat(doubleArrayOf(0.0, 2.0), doubleArrayOf(2.0, 0.0))))
    assertEquals(-2.0, ind.eigenvalueAt(0), 1e-14)
    assertEquals(2.0, ind.eigenvalueAt(1), 1e-14)

    // Singular rank-1 matrix [[1, 1], [1, 1]] -> [0, 2]
    val sing = expectOk(SymmetricEigenSolver.solve(mat(doubleArrayOf(1.0, 1.0), doubleArrayOf(1.0, 1.0))))
    assertEquals(0.0, sing.eigenvalueAt(0), 1e-14)
    assertEquals(2.0, sing.eigenvalueAt(1), 1e-14)
  }

  @Test
  fun solve_standingWaveTridiagonalLaplacianMatchesAnalyticalSpectrum() {
    val m = 8
    val data = Array(m) { r ->
      DoubleArray(m) { c ->
        when {
          r == c -> 2.0
          abs(r - c) == 1 -> -1.0
          else -> 0.0
        }
      }
    }
    val lap = expectLaOk(DenseMatrix.fromRows(data))
    val res = expectOk(SymmetricEigenSolver.solve(lap))
    for (k in 1..m) {
      val expected = 4.0 * sin(k * PI / (2.0 * (m + 1))).let { it * it }
      assertEquals("Mode $k mismatch", expected, res.eigenvalueAt(k - 1), 1e-12)
    }
    val diag = expectOk(EigenDiagnostics.diagnoseSymmetric(lap, res))
    assertTrue(diag.orthogonalityErrorFrobenius < 1e-13)
    assertTrue(diag.maxPairResidual < 1e-13)
  }

  @Test
  fun solve_gradedSpdEvaluatesAbsoluteAndRelativeSmallEigenvalueErrorsSeparately() {
    // A = D H D, D = diag(1e3, 1.0, 1e-3), H = [[1, 0.25, 0.1], [0.25, 1, 0.25], [0.1, 0.25, 1]]
    val d = doubleArrayOf(1e3, 1.0, 1e-3)
    val h = arrayOf(
      doubleArrayOf(1.0, 0.25, 0.1),
      doubleArrayOf(0.25, 1.0, 0.25),
      doubleArrayOf(0.1, 0.25, 1.0),
    )
    val a = expectLaOk(
      DenseMatrix.fromRows(
        Array(3) { r -> DoubleArray(3) { c -> d[r] * h[r][c] * d[c] } },
      ),
    )

    // Reference smallest eigenvalue via scaled SPD pair convergence vs default normwise.
    val tightCfg = SymmetricEigenConfig(
      convergenceRelTol = 1e-14,
      scaledSpdPairConvergence = true,
    )
    val resTight = expectOk(SymmetricEigenSolver.solve(a, tightCfg))
    val resDefault = expectOk(SymmetricEigenSolver.solve(a))

    // For H well-conditioned and D strongly graded, smallest eigenvalue is ~O(1e-6).
    val lambdaMinRef = resTight.eigenvalueAt(0)
    assertTrue("Expected positive smallest eigenvalue, got $lambdaMinRef", lambdaMinRef > 0.0)
    val diagTight = expectOk(EigenDiagnostics.diagnoseSymmetric(a, resTight))
    val relRecon = (diagTight.relativeReconstructionError as RatioValue.Defined).value
    assertTrue("Expected small relative reconstruction error, got $relRecon", relRecon < 1e-13)

    // Compute exact determinant identity: det(A) = det(D)^2 * det(H) = 1.0 * (1 - 0.0625 - 0.01 - 0.0625 + 0.0125) = 0.8775
    val detH = 1.0 * (1.0 - 0.0625) - 0.25 * (0.25 - 0.025) + 0.1 * (0.0625 - 0.1)
    val detFromTight = resTight.eigenvalueAt(0) * resTight.eigenvalueAt(1) * resTight.eigenvalueAt(2)
    val relDetErrTight = abs(detFromTight - detH) / detH
    assertTrue("Expected tight SPD product accuracy < 1e-12, got $relDetErrTight", relDetErrTight < 1e-12)

    // Default normwise guarantees absolute error <= O(eps * ||A||_F) even if small eigenvalue differs relatively.
    val aFrob = expectLaOk(MatrixNorms.normFrobenius(a))
    val absSmallErrDefault = abs(resDefault.eigenvalueAt(0) - lambdaMinRef)
    assertTrue(
      "Expected default absolute error <= 1e-11 * ||A||_F, got $absSmallErrDefault",
      absSmallErrDefault <= 1e-11 * aFrob,
    )
  }

  // --- Scale-safe extreme Jacobi rotation arithmetic ---

  @Test
  fun computeJacobiRotation_handlesExtremeMagnitudesSafely() {
    val r1 = computeJacobiRotation(-1e308, 1e308, 1e308)
    assertNotNull(r1)
    assertTrue(r1!!.t.isFinite() && r1.c.isFinite() && r1.s.isFinite() && r1.tauRot.isFinite())
    assertEquals(sqrt(2.0) - 1.0, r1.t, 1e-14)

    val r2 = computeJacobiRotation(-1e308, 1e308, 1e-320)
    assertNull(r2)

    val r3 = computeJacobiRotation(0.0, 0.0, 1e-320)
    assertNotNull(r3)
    assertEquals(1.0, r3!!.t, 0.0)
    assertEquals(cos(PI / 4.0), r3.c, 1e-14)
    assertEquals(sin(PI / 4.0), r3.s, 1e-14)

    // Zero-tolerance solve on [[0, 1e-320], [1e-320, 0]] yields exact subnormals ±1e-320.
    val subOff = expectOk(
      SymmetricEigenSolver.solve(
        mat(doubleArrayOf(0.0, 1e-320), doubleArrayOf(1e-320, 0.0)),
        SymmetricEigenConfig(convergenceAbsTol = 0.0, convergenceRelTol = 0.0),
      ),
    )
    assertEquals(-1e-320, subOff.eigenvalueAt(0), 0.0)
    assertEquals(1e-320, subOff.eigenvalueAt(1), 0.0)
    assertTrue(subOff.stats.hasSubnormalEigenvalues)

    // Zero-tolerance solve on [[1.0, 1e-320], [1e-320, 2.0]] must stagnate without forcibly zeroing apq.
    val stag = expectErr(
      SymmetricEigenSolver.solve(
        mat(doubleArrayOf(1.0, 1e-320), doubleArrayOf(1e-320, 2.0)),
        SymmetricEigenConfig(convergenceAbsTol = 0.0, convergenceRelTol = 0.0),
      ),
    )
    assertTrue("Expected Stagnated, got $stag", stag is EigenFailure.Stagnated)
  }

  @Test
  fun solve_extremeScalingAndSweepLimitFailure() {
    val big = expectOk(
      SymmetricEigenSolver.solve(mat(doubleArrayOf(2e200, 1e200), doubleArrayOf(1e200, 2e200))),
    )
    assertTrue(big.stats.scalingExponent > 0)
    assertEquals(1e200, big.eigenvalueAt(0), 1e186)
    assertEquals(3e200, big.eigenvalueAt(1), 1e186)

    // Dense 4x4 with maxSweeps = 1 and tight zero tolerance exercises DidNotConverge with budget left.
    val dense4 = mat(
      doubleArrayOf(4.0, 1.0, 2.0, 0.5),
      doubleArrayOf(1.0, 3.0, 0.7, 1.2),
      doubleArrayOf(2.0, 0.7, 5.0, 1.5),
      doubleArrayOf(0.5, 1.2, 1.5, 2.0),
    )
    val dnc = expectErr(
      SymmetricEigenSolver.solve(
        dense4,
        SymmetricEigenConfig(maxSweeps = 1, convergenceAbsTol = 0.0, convergenceRelTol = 0.0),
      ),
    )
    assertTrue("Expected DidNotConverge, got $dnc", dnc is EigenFailure.DidNotConverge)
    val dncFail = dnc as EigenFailure.DidNotConverge
    assertEquals(1, dncFail.sweepsPerformed)
    assertEquals(1, dncFail.maxSweeps)
    assertTrue(dncFail.totalRotations > 0L)
  }

  // --- Generalized symmetric-definite solver & scaling preservation (Cases 1a–1f) ---

  @Test
  fun solveGeneralized_analyticalSpdAndBothNormalizations() {
    val a = mat(doubleArrayOf(2.0, 1.0), doubleArrayOf(1.0, 3.0))
    val b = mat(doubleArrayOf(4.0, 1.0), doubleArrayOf(1.0, 2.0))

    val bRes = expectOk(
      SymmetricEigenSolver.solveGeneralized(a, b, GeneralizedNormalization.B_ORTHONORMAL),
    )
    val bDiag = expectOk(EigenDiagnostics.diagnoseGeneralized(a, b, bRes))
    assertTrue(bDiag.maxPairResidual < 1e-13)
    assertTrue(bDiag.bOrthogonalityErrorFrobenius!! < 1e-13)
    assertNull(bDiag.euclideanNormErrorMax)

    val eRes = expectOk(
      SymmetricEigenSolver.solveGeneralized(a, b, GeneralizedNormalization.EUCLIDEAN_UNIT),
    )
    val eDiag = expectOk(EigenDiagnostics.diagnoseGeneralized(a, b, eRes))
    assertTrue(eDiag.maxPairResidual < 1e-13)
    assertTrue(eDiag.euclideanNormErrorMax!! < 1e-13)
    assertNull(eDiag.bOrthogonalityErrorFrobenius)
    assertArrayEquals(bRes.copyEigenvalues(), eRes.copyEigenvalues(), 1e-13)
  }

  @Test
  fun solveGeneralized_preservesCholeskyFailuresAndDimensionlessBPdTolUnderScaling() {
    val a = eye(2)
    val nonPd = mat(doubleArrayOf(1.0, 2.0), doubleArrayOf(2.0, 1.0))
    val err = expectErr(SymmetricEigenSolver.solveGeneralized(a, nonPd))
    assertTrue(err is EigenFailure.LinearAlgebra)
    assertTrue((err as EigenFailure.LinearAlgebra).failure is LinearAlgebraFailure.NotPositiveDefinite)

    // bPdTol is dimensionless & relative to maxDiagAbs: b = diag(1e200, 1e195) has ratio 1e-5.
    val bBig = diag(1e200, 1e195)
    val aBig = diag(1e200, 1e200)
    // bPdTol = 1e-4 rejects the smaller diagonal pivot 1e-5 <= 1e-4.
    val rejBig = expectErr(
      SymmetricEigenSolver.solveGeneralized(aBig, bBig, config = SymmetricEigenConfig(bPdTol = 1e-4)),
    )
    assertTrue(rejBig is EigenFailure.LinearAlgebra)
    assertTrue((rejBig as EigenFailure.LinearAlgebra).failure is LinearAlgebraFailure.NotPositiveDefinite)

    // bPdTol = 1e-6 accepts it; scaling keeps criterion identical at 1e-200 scale too.
    expectOk(SymmetricEigenSolver.solveGeneralized(aBig, bBig, config = SymmetricEigenConfig(bPdTol = 1e-6)))
    val bSmall = diag(1e-200, 1e-205)
    val aSmall = diag(1e-200, 1e-200)
    val rejSmall = expectErr(
      SymmetricEigenSolver.solveGeneralized(aSmall, bSmall, config = SymmetricEigenConfig(bPdTol = 1e-4)),
    )
    assertTrue((rejSmall as EigenFailure.LinearAlgebra).failure is LinearAlgebraFailure.NotPositiveDefinite)
    expectOk(SymmetricEigenSolver.solveGeneralized(aSmall, bSmall, config = SymmetricEigenConfig(bPdTol = 1e-6)))
  }

  @Test
  fun solveGeneralized_extremeUnrepresentableEigenvaluesAndSingularZero() {
    val ov = expectErr(SymmetricEigenSolver.solveGeneralized(diag(1e200, 1e200), diag(1e-200, 1e-200)))
    assertTrue(ov is EigenFailure.UnrepresentableResult)
    assertEquals(UnrepresentableKind.OVERFLOW, (ov as EigenFailure.UnrepresentableResult).kind)
    assertEquals("unscale_eigenvalues", ov.stage)

    val un = expectErr(SymmetricEigenSolver.solveGeneralized(diag(1e-200, 1e-200), diag(1e200, 1e200)))
    assertTrue(un is EigenFailure.UnrepresentableResult)
    assertEquals(UnrepresentableKind.UNDERFLOW_TO_ZERO, (un as EigenFailure.UnrepresentableResult).kind)
    assertEquals("unscale_eigenvalues", un.stage)

    val sing = expectOk(SymmetricEigenSolver.solveGeneralized(mat(doubleArrayOf(1.0, 1.0), doubleArrayOf(1.0, 1.0)), eye(2)))
    assertEquals(0L, sing.eigenvalueAt(0).toRawBits())
    assertEquals(2.0, sing.eigenvalueAt(1), 1e-14)
  }

  @Test
  fun solveGeneralized_scalingCase1a_differentInternalMagnitudesSucceeds() {
    // Differing internal spans: A spans 1e55 (1e200..1e145), B spans 1e50 (2e200..2e150), both lossless.
    val a = diag(1e200, 1e145)
    val b = mat(doubleArrayOf(2e200, 1e170), doubleArrayOf(1e170, 2e150))
    val res = expectOk(SymmetricEigenSolver.solveGeneralized(a, b))
    val detScale = 1.0 - 0.25e-10
    val eigSum = (0.5 + 0.5e-5) / detScale
    val eigProd = 0.25e-5 / detScale
    val expectedLambda1 = 0.5 * (eigSum + sqrt(eigSum * eigSum - 4.0 * eigProd))
    val expectedLambda0 = eigProd / expectedLambda1
    assertEquals(expectedLambda1, res.eigenvalueAt(1), 1e-13)
    assertEquals(expectedLambda0, res.eigenvalueAt(0), 1e-14)
    val diag = expectOk(EigenDiagnostics.diagnoseGeneralized(a, b, res))
    assertTrue(diag.bOrthogonalityErrorFrobenius!! < 1e-12)
    assertTrue(diag.relativePairResiduals.all { (it as RatioValue.Defined).value < 1e-13 })

    // Extreme internal span (A: 1e300) still passes scaling gate and achieves normwise stability.
    val aExtreme = diag(1e200, 1e-100)
    val resExtreme = expectOk(SymmetricEigenSolver.solveGeneralized(aExtreme, b))
    assertEquals(0.5 / detScale, resExtreme.eigenvalueAt(1), 1e-13)
    assertTrue(abs(resExtreme.eigenvalueAt(0) - 5e-251) <= 1e-14 * 0.5)
    val diagExtreme = expectOk(EigenDiagnostics.diagnoseGeneralized(aExtreme, b, resExtreme))
    assertTrue(diagExtreme.relativePairResiduals.all { (it as RatioValue.Defined).value < 1e-13 })
  }

  @Test
  fun solveGeneralized_scalingCase1b_vanishingBOffDiagonalRejectedBeforeCholesky() {
    val s = scaleByPow2Exact(1.0, 664)
    val a = diag(s, s)
    val b = mat(doubleArrayOf(s, 1e-125), doubleArrayOf(1e-125, 1.0))
    val err = expectErr(SymmetricEigenSolver.solveGeneralized(a, b))
    assertTrue("Expected UnrepresentableResult, got $err", err is EigenFailure.UnrepresentableResult)
    val u = err as EigenFailure.UnrepresentableResult
    assertEquals(UnrepresentableKind.UNDERFLOW_TO_ZERO, u.kind)
    assertEquals("scale_b", u.stage)
  }

  @Test
  fun solveGeneralized_scalingCase1c_vanishingBOffDiagonalFlippingPositiveDefinitenessRejected() {
    val s = scaleByPow2Exact(1.0, 664)
    val u = scaleByPow2Exact(1.0, -410)
    val off = -0.45 * u
    val bRows = Array(5) { r ->
      DoubleArray(5) { c ->
        when {
          r == 0 && c == 0 -> s
          r == 0 || c == 0 -> 0.0
          r == c -> u
          else -> off
        }
      }
    }
    val b = expectLaOk(DenseMatrix.fromRows(bRows))
    val a = diag(s, s, s, s, s)
    val err = expectErr(SymmetricEigenSolver.solveGeneralized(a, b))
    assertTrue("Expected UnrepresentableResult, got $err", err is EigenFailure.UnrepresentableResult)
    val fail = err as EigenFailure.UnrepresentableResult
    assertEquals(UnrepresentableKind.UNDERFLOW_TO_ZERO, fail.kind)
    assertEquals("scale_b", fail.stage)
  }

  @Test
  fun solveGeneralized_scalingCase1d_vanishingAOffDiagonalRejectedBeforeCholesky() {
    val s = scaleByPow2Exact(1.0, 664)
    val u = scaleByPow2Exact(1.0, -410)
    val off = 0.45 * u
    val a = mat(
      doubleArrayOf(s, 0.0, 0.0),
      doubleArrayOf(0.0, u, off),
      doubleArrayOf(0.0, off, u),
    )
    val b = diag(s, s, s)
    val err = expectErr(SymmetricEigenSolver.solveGeneralized(a, b))
    assertTrue("Expected UnrepresentableResult, got $err", err is EigenFailure.UnrepresentableResult)
    val fail = err as EigenFailure.UnrepresentableResult
    assertEquals(UnrepresentableKind.UNDERFLOW_TO_ZERO, fail.kind)
    assertEquals("scale_a", fail.stage)
  }

  @Test
  fun solveGeneralized_scalingCase1e_subnormalScalingDownPrecisionLossRejected() {
    val s = scaleByPow2Exact(1.0, 664)
    val u = scaleByPow2Exact(1.0, -410)
    val a = diag(s, 1.05 * u)
    val b = diag(s, s)
    val err = expectErr(SymmetricEigenSolver.solveGeneralized(a, b))
    assertTrue("Expected UnrepresentableResult, got $err", err is EigenFailure.UnrepresentableResult)
    val fail = err as EigenFailure.UnrepresentableResult
    assertEquals(UnrepresentableKind.SUBNORMAL_PRECISION_LOSS, fail.kind)
    assertEquals("scale_a", fail.stage)
  }

  @Test
  fun solveGeneralized_scalingCase1f_unscaledSubnormalPreserved() {
    val a = diag(1e-316, 2e-316)
    val b = eye(2)
    val res = expectOk(SymmetricEigenSolver.solveGeneralized(a, b))
    assertTrue(res.stats.hasSubnormalInputs)
    assertTrue(res.stats.hasSubnormalEigenvalues)
    assertEquals(1e-316, res.eigenvalueAt(0), 0.0)
    assertEquals(2e-316, res.eigenvalueAt(1), 0.0)
  }

  // --- Scale-local eigenvalue cluster detection (Cases 2a–2g) ---

  @Test
  fun detectEigenvalueClusters_cases2aThrough2g() {
    // 2a: Graded spectrum, purely relative (absTol = 0.0)
    val c2a = SymmetricEigenSolver.detectEigenvalueClusters(
      doubleArrayOf(1e-200, 2e-200, 1e200),
      clusterAbsTol = 0.0,
      clusterRelTol = 1e-8,
    )
    assertEquals(3, c2a.size)
    assertTrue(c2a.all { it.multiplicity == 1 && !it.isRepeated && it.spread == 0.0 })

    // 2b: Graded spectrum with default absolute near-zero floor (1e-15)
    val c2b = SymmetricEigenSolver.detectEigenvalueClusters(
      doubleArrayOf(1e-200, 2e-200, 1e200),
      clusterAbsTol = 1e-15,
      clusterRelTol = 1e-8,
    )
    assertEquals(2, c2b.size)
    assertEquals(2, c2b[0].multiplicity)
    assertEquals(1.5e-200, c2b[0].representative, 1e-214)
    assertEquals(1e-200, c2b[0].spread!!, 1e-214)
    assertEquals(1, c2b[1].multiplicity)
    assertEquals(1e200, c2b[1].representative, 0.0)

    // 2c: Exact repeated eigenvalues near zero
    val c2cZero = SymmetricEigenSolver.detectEigenvalueClusters(
      doubleArrayOf(0.0, 0.0, 1.0),
      clusterAbsTol = 0.0,
      clusterRelTol = 1e-8,
    )
    assertEquals(2, c2cZero.size)
    assertEquals(2, c2cZero[0].multiplicity)
    assertEquals(0L, c2cZero[0].representative.toRawBits())
    assertEquals(0.0, c2cZero[0].spread!!, 0.0)

    val c2cTiny = SymmetricEigenSolver.detectEigenvalueClusters(
      doubleArrayOf(1e-300, 1e-300, 1.0),
      clusterAbsTol = 0.0,
      clusterRelTol = 1e-8,
    )
    assertEquals(2, c2cTiny.size)
    assertEquals(2, c2cTiny[0].multiplicity)
    assertEquals(1e-300, c2cTiny[0].representative, 0.0)
    assertEquals(0.0, c2cTiny[0].spread!!, 0.0)

    // 2d: Tightly clustered pair next to huge eigenvalue
    val c2d = SymmetricEigenSolver.detectEigenvalueClusters(
      doubleArrayOf(1.0, 1.0 + 1e-11, 1e12),
      clusterAbsTol = 1e-15,
      clusterRelTol = 1e-8,
    )
    assertEquals(2, c2d.size)
    assertEquals(2, c2d[0].multiplicity)
    assertEquals(1e-11, c2d[0].spread!!, 1e-15)
    assertEquals(1, c2d[1].multiplicity)

    // 2e: Anti-global-inflation check (well-separated pair next to 1e12)
    val c2e = SymmetricEigenSolver.detectEigenvalueClusters(
      doubleArrayOf(1.0, 1.1, 1e12),
      clusterAbsTol = 1e-15,
      clusterRelTol = 1e-8,
    )
    assertEquals(3, c2e.size)

    // 2f: Mixed-sign spectrum with near-zero pair
    val c2fAbs = SymmetricEigenSolver.detectEigenvalueClusters(
      doubleArrayOf(-2.0, -1e-16, 1e-16, 2.0),
      clusterAbsTol = 1e-15,
      clusterRelTol = 1e-8,
    )
    assertEquals(3, c2fAbs.size)
    assertEquals(2, c2fAbs[1].multiplicity)
    assertEquals(0L, c2fAbs[1].representative.toRawBits())
    assertEquals(2e-16, c2fAbs[1].spread!!, 1e-30)

    val c2fRel = SymmetricEigenSolver.detectEigenvalueClusters(
      doubleArrayOf(-2.0, -1e-16, 1e-16, 2.0),
      clusterAbsTol = 0.0,
      clusterRelTol = 1e-8,
    )
    assertEquals(4, c2fRel.size)

    // 2g: Overflow-safe halved-space comparison on extreme opposite signs
    val c2g = SymmetricEigenSolver.detectEigenvalueClusters(
      doubleArrayOf(-1e308, 1e308),
      clusterAbsTol = 1e-15,
      clusterRelTol = 1e-8,
    )
    assertEquals(2, c2g.size)
    assertEquals(0.0, c2g[0].spread!!, 0.0)
    assertEquals(0.0, c2g[1].spread!!, 0.0)
  }

  // --- Exact rotation-budget semantics (Cases 3a–3e) ---

  private fun blockDiag5x5(): DenseMatrix = mat(
    doubleArrayOf(2.0, 1.0, 0.0, 0.0, 0.0),
    doubleArrayOf(1.0, 2.0, 0.0, 0.0, 0.0),
    doubleArrayOf(0.0, 0.0, 5.0, 2.0, 0.0),
    doubleArrayOf(0.0, 0.0, 2.0, 5.0, 0.0),
    doubleArrayOf(0.0, 0.0, 0.0, 0.0, 9.0),
  )

  @Test
  fun solve_rotationBudgetCases3aThrough3e() {
    val a = blockDiag5x5()

    // 3a: Budget one below required (R - 1 = 1)
    val err1 = expectErr(SymmetricEigenSolver.solve(a, SymmetricEigenConfig(maxTotalRotations = 1L)))
    assertTrue("Expected LimitExceeded, got $err1", err1 is EigenFailure.LimitExceeded)
    val l1 = err1 as EigenFailure.LimitExceeded
    assertEquals("total_rotations", l1.limitKind)
    assertEquals(1L, l1.observed)
    assertEquals(1L, l1.limit)
    assertEquals(1, l1.sweepsPerformed)
    assertEquals(1L, l1.totalRotations)
    assertNotNull(l1.offDiagonalNorm)
    assertTrue(l1.offDiagonalNorm!! > 1.0)

    // 3b & 3d: Budget exactly equal (R = 2) succeeds immediately mid-sweep on rotation 2
    val ok2 = expectOk(SymmetricEigenSolver.solve(a, SymmetricEigenConfig(maxTotalRotations = 2L)))
    assertEquals(2L, ok2.stats.totalRotations)
    assertEquals(1, ok2.stats.sweepsPerformed)
    assertArrayEquals(doubleArrayOf(1.0, 3.0, 3.0, 7.0, 9.0), ok2.copyEigenvalues(), 1e-13)

    // 3c: Budget one above required (R + 1 = 3) uses only R = 2 rotations
    val ok3 = expectOk(SymmetricEigenSolver.solve(a, SymmetricEigenConfig(maxTotalRotations = 3L)))
    assertEquals(2L, ok3.stats.totalRotations)
    assertEquals(1, ok3.stats.sweepsPerformed)

    // 3e: Rotation failing numerically AFTER consuming its budget (including final permitted rotation)
    for (failOn in listOf(1, 2)) {
      var callCount = 0
      val failingApplier = JacobiRotationApplier { work, q, n, p, qIdx, rot ->
        callCount += 1
        if (callCount == failOn) null else SymmetricEigenSolver.defaultRotationApplier.apply(work, q, n, p, qIdx, rot)
      }
      val fail = expectErr(
        SymmetricEigenSolver.solveInternal(
          a,
          SymmetricEigenConfig(maxTotalRotations = 2L),
          failingApplier,
        ),
      )
      assertTrue("Expected NonFiniteOutput on failOn=$failOn, got $fail", fail is EigenFailure.NonFiniteOutput)
      val nf = fail as EigenFailure.NonFiniteOutput
      assertEquals("jacobi_rotation", nf.stage)
      assertEquals(failOn.toLong(), nf.totalRotations)
      assertEquals(1, nf.sweepsPerformed)
      assertFalse(nf.detail.isEmpty())
    }
  }
}
