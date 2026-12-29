package com.example.physics.foundations

import com.example.physics.math.Complex
import com.example.physics.math.ComplexFunctions
import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

class ComplexLinearAlgebraAndQuantumTest {

  private fun assertComplexEquals(expected: Complex, actual: Complex, tol: Double = 1e-12) {
    assertEquals("Real part mismatch: expected=$expected actual=$actual", expected.re, actual.re, tol)
    assertEquals("Imag part mismatch: expected=$expected actual=$actual", expected.im, actual.im, tol)
  }

  private fun assertMatrixClose(expected: ComplexMatrix, actual: ComplexMatrix, tol: Double = 1e-12) {
    assertEquals("Row mismatch", expected.rows, actual.rows)
    assertEquals("Col mismatch", expected.cols, actual.cols)
    val err = (expected - actual).normFrobenius()
    assertTrue("Matrix Frobenius error $err exceeds tol $tol", err <= tol)
  }

  private fun unwrapOk(result: ComplexLaResult<ComplexMatrix>): ComplexMatrix =
    (result as ComplexLaResult.Ok).value

  private fun ketToDensity(psi: Array<Complex>): ComplexMatrix {
    val n = psi.size
    return ComplexMatrix.fromRows(
      Array(n) { r ->
        Array(n) { c -> psi[r] * Complex(psi[c].re, -psi[c].im) }
      },
    )
  }

  @Test
  fun complexMatrix_arithmeticNormsPredicatesAndIsolation() {
    val raw = doubleArrayOf(
      2.0, 0.0, 1.0, -1.0,
      1.0, 1.0, 3.0, 0.0,
    )
    val h = ComplexMatrix.fromInterleaved(2, 2, raw)
    // Mutating caller buffer must not mutate matrix
    raw[0] = 999.0
    assertComplexEquals(Complex(2.0, 0.0), h[0, 0])

    val leaked = h.copyInterleavedData()
    leaked[0] = -123.0
    assertComplexEquals(Complex(2.0, 0.0), h[0, 0])

    assertTrue(h.isHermitian())
    assertTrue(h.isNormal())
    assertFalse(h.isSkewHermitian())
    assertFalse(h.isSymmetric())
    assertFalse(h.isDiagonal())
    assertFalse(h.isUnitary())

    val skew = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex(0.0, 2.0), Complex(1.0, 3.0)),
        arrayOf(Complex(-1.0, 3.0), Complex(0.0, -1.0)),
      ),
    )
    assertTrue(skew.isSkewHermitian())
    assertTrue(skew.isNormal())

    val sym = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex(1.0, 2.0), Complex(3.0, -1.0)),
        arrayOf(Complex(3.0, -1.0), Complex(4.0, 0.0)),
      ),
    )
    assertTrue(sym.isSymmetric())
    assertFalse(sym.isHermitian())

    assertMatrixClose(h, h.adjoint())
    assertMatrixClose(h.transpose().conjugate(), h.adjoint())
    assertComplexEquals(Complex(5.0, 0.0), h.trace())
    assertComplexEquals(
      (h.adjoint() * sym).trace(),
      h.frobeniusInnerProduct(sym),
    )

    // Norms
    val sqrt2 = sqrt(2.0)
    assertEquals(3.0, h.normMax(), 1e-14)
    assertEquals(3.0 + sqrt2, h.norm1(), 1e-14)
    assertEquals(3.0 + sqrt2, h.normInf(), 1e-14)
    assertEquals(sqrt(4.0 + 2.0 + 2.0 + 9.0), h.normFrobenius(), 1e-14)

    // Overflow-safe Frobenius norm
    val huge = ComplexMatrix.diagonal(arrayOf(Complex(3e200, 0.0), Complex(0.0, 4e200)))
    assertEquals(5e200, huge.normFrobenius(), 1e186)

    // Unitarity of Hadamard and real-part round trip
    assertTrue(QuantumOperators.HADAMARD.isUnitary())
    val rePart = h.realPart()
    val imPart = h.imagPart()
    assertMatrixClose(h, ComplexMatrix.fromRealAndImag(rePart, imPart))

    // DenseMatrix lifting
    val realDm = (DenseMatrix.identity(2) as LinearAlgebraResult.Ok).value
    assertMatrixClose(ComplexMatrix.identity(2), ComplexMatrix.fromReal(realDm))

    // Arithmetic sanity
    val sum = h + skew
    assertMatrixClose(h, sum - skew)
    assertMatrixClose(h.scale(Complex(0.0, 2.0)), h.scale(2.0).scale(Complex.I))
    assertMatrixClose(ComplexMatrix.zeros(2, 2), h + (-h))

    // Non-finite and dimension errors
    var rejected = false
    try {
      ComplexMatrix.fromInterleaved(2, 2, doubleArrayOf(Double.NaN, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0))
    } catch (_: IllegalArgumentException) {
      rejected = true
    }
    assertTrue("Expected NaN entry to be rejected", rejected)
  }

  @Test
  fun complexLuDecomposition_solveInverseDeterminantAndFailures() {
    // Requires row swap at step 0 (top-left entry is 0)
    val a = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex.ZERO, Complex(1.0, 1.0), Complex(2.0, -1.0)),
        arrayOf(Complex(2.0, 1.0), Complex(-1.0, 0.0), Complex(0.0, 3.0)),
        arrayOf(Complex(1.0, -1.0), Complex(0.0, 2.0), Complex(1.0, 1.0)),
      ),
    )
    val lu = (ComplexLuDecomposition.factorize(a) as ComplexLaResult.Ok).value

    val xTrue = arrayOf(Complex(1.0, -2.0), Complex(3.0, 0.5), Complex(-1.0, 1.5))
    val b = a.multiplyVector(xTrue)
    val xSolved = (lu.solve(b) as ComplexLaResult.Ok).value
    for (i in xTrue.indices) {
      assertComplexEquals(xTrue[i], xSolved[i], tol = 1e-12)
    }

    // Multiple RHS & inverse
    val inv = (lu.inverse() as ComplexLaResult.Ok).value
    assertMatrixClose(ComplexMatrix.identity(3), a * inv, tol = 1e-12)
    assertMatrixClose(ComplexMatrix.identity(3), inv * a, tol = 1e-12)

    val rhsMat = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex(1.0, 0.0), Complex(0.0, 1.0)),
        arrayOf(Complex(2.0, -1.0), Complex(1.0, 1.0)),
        arrayOf(Complex(-1.0, 2.0), Complex(3.0, 0.0)),
      ),
    )
    val xMat = (lu.solveMultiple(rhsMat) as ComplexLaResult.Ok).value
    assertMatrixClose(rhsMat, a * xMat, tol = 1e-12)

    // Exact 3x3 determinant expansion along row 0:
    // -(1+i)*((2+i)(1+i) - (3i)(1-i)) + (2-i)*((2+i)(2i) - (-1)(1-i))
    val detExpected = -(Complex(1.0, 1.0) * (Complex(2.0, 1.0) * Complex(1.0, 1.0) - Complex(0.0, 3.0) * Complex(1.0, -1.0))) +
      Complex(2.0, -1.0) * (Complex(2.0, 1.0) * Complex(0.0, 2.0) - Complex(-1.0, 0.0) * Complex(1.0, -1.0))
    val det = lu.determinant()
    assertComplexEquals(detExpected, det, tol = 1e-12)
    val (logAbs, phase) = lu.logAbsDeterminant()
    assertEquals(ln(detExpected.abs()), logAbs, 1e-12)
    val mag = exp(logAbs)
    assertComplexEquals(detExpected, Complex(phase.re * mag, phase.im * mag), tol = 1e-12)

    // Singular matrix rejected
    val singular = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex(1.0, 1.0), Complex(2.0, 2.0)),
        arrayOf(Complex(0.0, 1.0), Complex(0.0, 2.0)),
      ),
    )
    val singRes = ComplexLuDecomposition.factorize(singular)
    assertTrue(singRes is ComplexLaResult.Err && singRes.failure is ComplexLaFailure.SingularMatrix)

    // Non-square matrix rejected
    val rect = ComplexMatrix.zeros(2, 3)
    val rectRes = ComplexLuDecomposition.factorize(rect)
    assertTrue(rectRes is ComplexLaResult.Err && rectRes.failure is ComplexLaFailure.DimensionMismatch)
  }

  @Test
  fun hermitianEigenSolver_pauliGeneralDegenerateAndRejection() {
    // All Pauli matrices have eigenvalues {-1, +1}
    for (pauli in listOf(QuantumOperators.PAULI_X, QuantumOperators.PAULI_Y, QuantumOperators.PAULI_Z)) {
      val res = (HermitianEigenSolver.solve(pauli) as ComplexLaResult.Ok).value
      assertEquals(HermitianEigenStatus.OK, res.status)
      assertEquals(-1.0, res.eigenvalueAt(0), 1e-13)
      assertEquals(1.0, res.eigenvalueAt(1), 1e-13)
      assertTrue(res.maxResidual < 1e-13)
      assertTrue(res.orthogonalityError < 1e-13)
      val v = res.copyEigenvectors()
      val lam = ComplexMatrix.diagonal(Array(2) { k -> Complex(res.eigenvalueAt(k), 0.0) })
      assertMatrixClose(pauli, v * lam * v.adjoint(), tol = 1e-13)
    }

    // General complex 3x3 Hermitian matrix
    val h3 = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex(4.0, 0.0), Complex(1.0, -2.0), Complex(0.0, 3.0)),
        arrayOf(Complex(1.0, 2.0), Complex(-1.0, 0.0), Complex(2.0, -1.0)),
        arrayOf(Complex(0.0, -3.0), Complex(2.0, 1.0), Complex(2.5, 0.0)),
      ),
    )
    val res3 = (HermitianEigenSolver.solve(h3) as ComplexLaResult.Ok).value
    assertEquals(HermitianEigenStatus.OK, res3.status)
    assertTrue(res3.eigenvalueAt(0) < res3.eigenvalueAt(1) && res3.eigenvalueAt(1) < res3.eigenvalueAt(2))
    assertTrue("Residual too large: ${res3.maxResidual}", res3.maxResidual < 1e-13)
    assertTrue("Orthogonality error too large: ${res3.orthogonalityError}", res3.orthogonalityError < 1e-13)
    val v3 = res3.copyEigenvectors()
    val lam3 = ComplexMatrix.diagonal(Array(3) { k -> Complex(res3.eigenvalueAt(k), 0.0) })
    assertMatrixClose(h3, v3 * lam3 * v3.adjoint(), tol = 1e-12)

    // Trace & Frobenius invariants
    assertEquals(h3.trace().re, res3.copyEigenvalues().sum(), 1e-12)
    // Largest-magnitude entry of each eigenvector is real and non-negative
    for (k in 0 until 3) {
      val vec = res3.copyEigenvector(k)
      val maxComp = vec.maxBy { it.abs() }
      assertTrue("Expected positive real dominant component, got $maxComp", maxComp.re > 0.0 && abs(maxComp.im) < 1e-13)
    }

    // Degenerate eigenvalues: I_3
    val id3 = ComplexMatrix.identity(3)
    val resId = (HermitianEigenSolver.solve(id3) as ComplexLaResult.Ok).value
    assertEquals(HermitianEigenStatus.DEGENERATE_EIGENVALUES, resId.status)
    assertEquals(1, resId.clusters.size)
    assertEquals(3, resId.clusters[0].multiplicity)
    assertTrue(resId.orthogonalityError < 1e-13)
    assertTrue(resId.maxResidual < 1e-13)

    // Degenerate 4x4: σ_z ⊗ I_2 has {-1, -1, +1, +1}
    val zi = QuantumOperators.PAULI_Z.kronecker(QuantumOperators.PAULI_I)
    val resZi = (HermitianEigenSolver.solve(zi) as ComplexLaResult.Ok).value
    assertEquals(HermitianEigenStatus.DEGENERATE_EIGENVALUES, resZi.status)
    assertEquals(2, resZi.clusters.size)
    assertEquals(2, resZi.clusters[0].multiplicity)
    assertEquals(2, resZi.clusters[1].multiplicity)
    assertEquals(-1.0, resZi.clusters[0].representative, 1e-13)
    assertEquals(1.0, resZi.clusters[1].representative, 1e-13)
    assertTrue(resZi.orthogonalityError < 1e-13)
    assertTrue(resZi.maxResidual < 1e-13)

    // Non-Hermitian rejected
    val nonH = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex.ONE, Complex(1.0, 0.0)),
        arrayOf(Complex.ZERO, Complex.ONE),
      ),
    )
    val rej = HermitianEigenSolver.solve(nonH)
    assertTrue(rej is ComplexLaResult.Err && rej.failure is ComplexLaFailure.NotHermitian)
  }

  @Test
  fun tensorPartialTraceCommutatorsAndDensityChecks() {
    val sx = QuantumOperators.PAULI_X
    val sy = QuantumOperators.PAULI_Y
    val sz = QuantumOperators.PAULI_Z

    // [σ_x, σ_y] = 2i σ_z, {σ_x, σ_y} = 0
    assertMatrixClose(sz.scale(Complex(0.0, 2.0)), ComplexMatrixOps.commutator(sx, sy), tol = 1e-14)
    assertMatrixClose(ComplexMatrix.zeros(2, 2), ComplexMatrixOps.anticommutator(sx, sy), tol = 1e-14)

    // Mixed-product property: (A ⊗ B)(C ⊗ D) = (AC) ⊗ (BD)
    val lhs = sx.kronecker(sz) * sy.kronecker(QuantumOperators.HADAMARD)
    val rhs = (sx * sy).kronecker(sz * QuantumOperators.HADAMARD)
    assertMatrixClose(rhs, lhs, tol = 1e-14)

    // Bell state |Φ+⟩ = (|00⟩ + |11⟩) / √2 -> reduced states are I/2 (purity = 0.5)
    val invSqrt2 = 1.0 / sqrt(2.0)
    val bell = arrayOf(Complex(invSqrt2, 0.0), Complex.ZERO, Complex.ZERO, Complex(invSqrt2, 0.0))
    val rhoBell = ketToDensity(bell)
    assertTrue(QuantumOperators.checkDensityMatrix(rhoBell).isValid)
    assertEquals(1.0, QuantumOperators.purity(rhoBell), 1e-14)

    val halfI = ComplexMatrix.identity(2).scale(0.5)
    val rhoA = rhoBell.partialTrace(2, 2, Subsystem.B)
    val rhoB = rhoBell.partialTrace(2, 2, Subsystem.A)
    assertMatrixClose(halfI, rhoA, tol = 1e-14)
    assertMatrixClose(halfI, rhoB, tol = 1e-14)
    assertEquals(0.5, QuantumOperators.purity(rhoA), 1e-14)
    assertEquals(0.5, QuantumOperators.purity(rhoB), 1e-14)

    // Separable state |0⟩ ⊗ |+⟩ -> pure reduced states (purity = 1.0)
    val ket0 = arrayOf(Complex.ONE, Complex.ZERO)
    val ketPlus = arrayOf(Complex(invSqrt2, 0.0), Complex(invSqrt2, 0.0))
    val rhoSep = ketToDensity(ket0).kronecker(ketToDensity(ketPlus))
    assertMatrixClose(ketToDensity(ket0), rhoSep.partialTrace(2, 2, Subsystem.B), tol = 1e-14)
    assertMatrixClose(ketToDensity(ketPlus), rhoSep.partialTrace(2, 2, Subsystem.A), tol = 1e-14)
    assertEquals(1.0, QuantumOperators.purity(rhoSep.partialTrace(2, 2, Subsystem.B)), 1e-14)

    // Expectation value matches tr(ρ O)
    assertComplexEquals(
      ComplexMatrixOps.expectationValue(ketPlus, sx),
      ComplexMatrixOps.densityExpectation(ketToDensity(ketPlus), sx),
      tol = 1e-14,
    )
    assertComplexEquals(Complex.ONE, ComplexMatrixOps.expectationValue(ketPlus, sx), tol = 1e-14)

    // Invalid density matrix checks
    val badEig = ComplexMatrix.diagonal(arrayOf(Complex(1.2, 0.0), Complex(-0.2, 0.0)))
    assertFalse(QuantumOperators.checkDensityMatrix(badEig).isValid)
    val badTrace = ComplexMatrix.identity(2)
    assertFalse(QuantumOperators.checkDensityMatrix(badTrace).isValid)
    val nonHerm = ComplexMatrix.fromRows(
      arrayOf(arrayOf(Complex(0.5, 0.0), Complex(0.2, 0.0)), arrayOf(Complex.ZERO, Complex(0.5, 0.0))),
    )
    assertFalse(QuantumOperators.checkDensityMatrix(nonHerm).isValid)

    // Chained tensorProduct matches pairwise kronecker
    val triple = QuantumOperators.tensorProduct(listOf(sx, sy, sz))
    assertEquals(8, triple.rows)
    assertMatrixClose(sx.kronecker(sy).kronecker(sz), triple, tol = 1e-14)
  }

  @Test
  fun complexMatrixExponential_analyticalScalingAndLimits() {
    // Zero -> I
    assertMatrixClose(ComplexMatrix.identity(3), unwrapOk(ComplexMatrixExponential.exp(ComplexMatrix.zeros(3, 3))))

    // Diagonal complex
    val d = ComplexMatrix.diagonal(arrayOf(Complex(0.0, PI), Complex(1.0, -0.5)))
    val expD = unwrapOk(ComplexMatrixExponential.exp(d))
    assertComplexEquals(Complex(-1.0, 0.0), expD[0, 0], tol = 1e-14)
    assertComplexEquals(ComplexFunctions.exp(Complex(1.0, -0.5)), expD[1, 1], tol = 1e-14)

    // exp(-i θ σ_y) = cos(θ) I - i sin(θ) σ_y
    val theta = 0.73
    val rotY = unwrapOk(ComplexMatrixExponential.exp(QuantumOperators.PAULI_Y.scale(Complex(0.0, -theta))))
    val expectedRotY = ComplexMatrix.identity(2).scale(cos(theta)) -
      QuantumOperators.PAULI_Y.scale(Complex(0.0, sin(theta)))
    assertMatrixClose(expectedRotY, rotY, tol = 1e-14)

    // Nilpotent N^2 = 0 -> exp(N) = I + N
    val nilp = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex.ZERO, Complex(1.0, 2.0)),
        arrayOf(Complex.ZERO, Complex.ZERO),
      ),
    )
    assertMatrixClose(ComplexMatrix.identity(2) + nilp, unwrapOk(ComplexMatrixExponential.exp(nilp)), tol = 1e-14)

    // Scaling-and-squaring regime (||A||_1 > theta_13 = 5.3719)
    val largeAngle = 15.0
    val bigGen = QuantumOperators.PAULI_X.scale(Complex(0.0, -largeAngle))
    assertTrue(bigGen.norm1() > 5.372)
    val expBig = unwrapOk(ComplexMatrixExponential.exp(bigGen))
    val expectedBig = ComplexMatrix.identity(2).scale(cos(largeAngle)) -
      QuantumOperators.PAULI_X.scale(Complex(0.0, sin(largeAngle)))
    assertMatrixClose(expectedBig, expBig, tol = 1e-12)

    // Non-normal matrix satisfies exp(A) * exp(-A) = I
    val nonNormal = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex(0.3, -0.4), Complex(2.0, 1.0), Complex(-0.5, 0.2)),
        arrayOf(Complex.ZERO, Complex(-0.2, 0.7), Complex(1.2, -0.8)),
        arrayOf(Complex(0.1, 0.3), Complex(0.0, 0.0), Complex(0.5, 0.1)),
      ),
    )
    val ePos = unwrapOk(ComplexMatrixExponential.exp(nonNormal))
    val eNeg = unwrapOk(ComplexMatrixExponential.exp(-nonNormal))
    assertMatrixClose(ComplexMatrix.identity(3), ePos * eNeg, tol = 1e-12)

    // Huge norm triggers LimitExceeded
    val wayTooBig = QuantumOperators.PAULI_X.scale(1e25)
    val limitRes = ComplexMatrixExponential.exp(wayTooBig)
    assertTrue(limitRes is ComplexLaResult.Err && limitRes.failure is ComplexLaFailure.LimitExceeded)

    // Non-square rejected
    val nonSq = ComplexMatrixExponential.exp(ComplexMatrix.zeros(2, 3))
    assertTrue(nonSq is ComplexLaResult.Err && nonSq.failure is ComplexLaFailure.DimensionMismatch)
  }

  @Test
  fun quantumOperators_timeEvolutionDimensionlessAndSI() {
    // Rabi / Larmor precession under H = (ω/2) σ_x starting in |0⟩
    val omega = 2.5
    val t = 0.8
    val hDim = QuantumOperators.PAULI_X.scale(0.5 * omega)
    val evo = (QuantumOperators.timeEvolutionDimensionless(hDim, t) as ComplexLaResult.Ok).value
    assertTrue(evo.unitarityError < 1e-13)
    assertEquals(null, evo.warning)

    val psi0 = arrayOf(Complex.ONE, Complex.ZERO)
    val psiT = QuantumOperators.evolveState(evo.unitary, psi0)
    assertEquals(1.0, ComplexMatrixOps.stateNorm(psiT), 1e-13)
    val p0 = psiT[0].abs() * psiT[0].abs()
    val p1 = psiT[1].abs() * psiT[1].abs()
    val c = cos(0.5 * omega * t)
    val s = sin(0.5 * omega * t)
    assertEquals(c * c, p0, 1e-13)
    assertEquals(s * s, p1, 1e-13)

    // Density matrix evolution preserves trace and purity
    val rho0 = ketToDensity(psi0)
    val rhoT = QuantumOperators.evolveDensityMatrix(evo.unitary, rho0)
    assertComplexEquals(Complex.ONE, rhoT.trace(), tol = 1e-13)
    assertEquals(1.0, QuantumOperators.purity(rhoT), 1e-13)
    assertTrue(QuantumOperators.checkDensityMatrix(rhoT).isValid)

    // SI evolution: H = (ℏ ω / 2) σ_z at t = π / ω yields U = diag(-i, +i)
    val omegaSi = 1.0e9
    val hSi = QuantumOperators.PAULI_Z.scale(0.5 * PhysicalConstants.REDUCED_PLANCK_HBAR * omegaSi)
    val evoSi = (QuantumOperators.timeEvolutionSI(hSi, PI / omegaSi) as ComplexLaResult.Ok).value
    assertTrue(evoSi.unitarityError < 1e-13)
    assertComplexEquals(Complex(0.0, -1.0), evoSi.unitary[0, 0], tol = 1e-13)
    assertComplexEquals(Complex(0.0, 1.0), evoSi.unitary[1, 1], tol = 1e-13)

    // Non-Hermitian Hamiltonian rejected in BOTH dimensionless and SI paths
    val badH = ComplexMatrix.fromRows(
      arrayOf(arrayOf(Complex.ZERO, Complex.ONE), arrayOf(Complex.ZERO, Complex.ZERO)),
    )
    val badRes = QuantumOperators.timeEvolutionDimensionless(badH, 1.0)
    assertTrue(badRes is ComplexLaResult.Err && badRes.failure is ComplexLaFailure.NotHermitian)

    val badHSi = badH.scale(PhysicalConstants.REDUCED_PLANCK_HBAR * 1e9)
    val badSiRes = QuantumOperators.timeEvolutionSI(badHSi, 1e-9)
    assertTrue(badSiRes is ComplexLaResult.Err && badSiRes.failure is ComplexLaFailure.NotHermitian)
  }
}
