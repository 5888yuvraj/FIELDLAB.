package com.example.physics.foundations

import com.example.physics.math.Complex
import com.example.physics.math.ComplexFunctions
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max

/**
 * Numerically robust complex matrix exponential `exp(A)` using **scaling-and-squaring with the
 * [13/13] diagonal Padé approximant** (Higham 2005, *SIAM J. Matrix Anal. Appl.* 26(4), 1179–1193).
 *
 * Algorithm summary:
 * - Fast exact paths for `0` matrix (`I`), `1×1` scalar, and diagonal matrices (`diag(exp(a_ii))`).
 * - Computes `‖A‖₁` and selects minimal squaring count `s = max(0, ceil(log₂(‖A‖₁ / θ₁₃)))`, where
 *   `θ₁₃ = 5.371920351148152` guarantees backward error `<= 2⁻⁵³` for IEEE-754 binary64.
 * - Evaluates `[13/13]` Padé numerator `V + U` and denominator `V - U` using only 6 matrix
 *   multiplications (`A₂, A₄, A₆`, then factored inner products).
 * - Solves `(V - U) R₁₃ = (V + U)` via [ComplexLuDecomposition].
 * - Squares `R ← R²` exactly `s` times.
 *
 * Limits:
 * - Rejects non-square matrices and rejects extreme norms requiring `s > MAX_SQUARINGS (60)` to
 *   prevent silent overflow or runaway loss of precision.
 */
object ComplexMatrixExponential {
  /** Higham (2005) optimal 1-norm threshold for the [13/13] Padé approximant in binary64. */
  private const val THETA_13: Double = 5.371_920_351_148_152

  /** Safety cap on squaring steps (`2^60 * 5.37 ~ 6e18`). */
  const val MAX_SQUARINGS: Int = 60

  private val INV_LN2 = 1.0 / ln(2.0)

  // [13/13] Padé coefficients normalized by b_0 = 1.0 via exact ratio recurrence:
  // b_k = b_{k-1} * (14 - k) / (k * (27 - k))
  private val PADE_13: DoubleArray = DoubleArray(14).also { b ->
    b[0] = 1.0
    for (k in 1..13) {
      b[k] = b[k - 1] * (14 - k).toDouble() / (k.toDouble() * (27 - k).toDouble())
    }
  }

  /** Computes `exp(A)` for square [ComplexMatrix] [a]. */
  fun exp(a: ComplexMatrix): ComplexLaResult<ComplexMatrix> {
    if (!a.isSquare) {
      return ComplexLaResult.Err(
        ComplexLaFailure.DimensionMismatch("Matrix exponential requires square matrix, got ${a.rows}x${a.cols}"),
      )
    }
    val n = a.rows
    val norm1 = a.norm1()
    if (!norm1.isFinite()) {
      return ComplexLaResult.Err(ComplexLaFailure.NonFiniteInput("Matrix 1-norm is not finite"))
    }
    if (norm1 == 0.0) {
      return ComplexLaResult.Ok(ComplexMatrix.identity(n))
    }
    // Fast exact path for diagonal matrices (incl. 1×1)
    if (n == 1 || a.isDiagonal(absTol = 0.0, relTol = 0.0)) {
      val diag = Array(n) { i ->
        val e = ComplexFunctions.exp(a[i, i])
        if (!e.isFinite) {
          return ComplexLaResult.Err(ComplexLaFailure.NonFiniteOutput("Diagonal exp overflowed at index $i"))
        }
        e
      }
      return ComplexLaResult.Ok(ComplexMatrix.diagonal(diag))
    }

    val s = if (norm1 <= THETA_13) 0 else ceil(ln(norm1 / THETA_13) * INV_LN2).toInt()
    if (s > MAX_SQUARINGS) {
      return ComplexLaResult.Err(
        ComplexLaFailure.LimitExceeded("Matrix 1-norm ($norm1) requires $s squarings > MAX_SQUARINGS ($MAX_SQUARINGS)"),
      )
    }

    val scaled = if (s == 0) a else a.scale(1.0 / (1L shl s).toDouble())
    val eye = ComplexMatrix.identity(n)
    val a2 = scaled * scaled
    val a4 = a2 * a2
    val a6 = a2 * a4

    // U = A * (A6 * (b13*A6 + b11*A4 + b9*A2) + b7*A6 + b5*A4 + b3*A2 + b1*I)
    val uInner = a6.scale(PADE_13[13]) + a4.scale(PADE_13[11]) + a2.scale(PADE_13[9])
    val uPoly = a6 * uInner + a6.scale(PADE_13[7]) + a4.scale(PADE_13[5]) + a2.scale(PADE_13[3]) + eye.scale(PADE_13[1])
    val u = scaled * uPoly

    // V = A6 * (b12*A6 + b10*A4 + b8*A2) + b6*A6 + b4*A4 + b2*A2 + b0*I
    val vInner = a6.scale(PADE_13[12]) + a4.scale(PADE_13[10]) + a2.scale(PADE_13[8])
    val v = a6 * vInner + a6.scale(PADE_13[6]) + a4.scale(PADE_13[4]) + a2.scale(PADE_13[2]) + eye.scale(PADE_13[0])

    val lu = when (val f = ComplexLuDecomposition.factorize(v - u)) {
      is ComplexLaResult.Ok -> f.value
      is ComplexLaResult.Err -> return f
    }
    var r = when (val sol = lu.solveMultiple(v + u)) {
      is ComplexLaResult.Ok -> sol.value
      is ComplexLaResult.Err -> return sol
    }

    for (step in 0 until s) {
      r = r * r
      if (!r.normMax().isFinite()) {
        return ComplexLaResult.Err(ComplexLaFailure.NonFiniteOutput("Matrix exponential overflowed during squaring step $step"))
      }
    }
    return ComplexLaResult.Ok(r)
  }
}

/** Result of a unitary time-evolution operator calculation with explicit unitarity diagnostic. */
data class UnitaryEvolutionResult(
  val unitary: ComplexMatrix,
  val unitarityError: Double,
  val warning: String? = null,
)

/** Diagnostic check result for a quantum density operator `ρ`. */
data class DensityMatrixCheck(
  val isValid: Boolean,
  val trace: Complex,
  val hermitianError: Double,
  val minEigenvalue: Double,
  val purity: Double,
  val reason: String,
)

/**
 * Standard quantum-mechanics / quantum-information operators and evolution utilities.
 *
 * Unit convention:
 * - [timeEvolutionDimensionless] takes dimensionless `H τ` (caller explicitly handles `ℏ`).
 * - [timeEvolutionSI] takes Hamiltonian `H` in **joules** and time `t` in **seconds**, explicitly
 *   dividing by [PhysicalConstants.REDUCED_PLANCK_HBAR].
 */
object QuantumOperators {
  val PAULI_I: ComplexMatrix = ComplexMatrix.identity(2)

  val PAULI_X: ComplexMatrix = ComplexMatrix.fromRows(
    arrayOf(
      arrayOf(Complex.ZERO, Complex.ONE),
      arrayOf(Complex.ONE, Complex.ZERO),
    ),
  )

  val PAULI_Y: ComplexMatrix = ComplexMatrix.fromRows(
    arrayOf(
      arrayOf(Complex.ZERO, Complex(0.0, -1.0)),
      arrayOf(Complex(0.0, 1.0), Complex.ZERO),
    ),
  )

  val PAULI_Z: ComplexMatrix = ComplexMatrix.fromRows(
    arrayOf(
      arrayOf(Complex.ONE, Complex.ZERO),
      arrayOf(Complex.ZERO, Complex(-1.0, 0.0)),
    ),
  )

  val SIGMA_PLUS: ComplexMatrix = ComplexMatrix.fromRows(
    arrayOf(
      arrayOf(Complex.ZERO, Complex.ONE),
      arrayOf(Complex.ZERO, Complex.ZERO),
    ),
  )

  val SIGMA_MINUS: ComplexMatrix = ComplexMatrix.fromRows(
    arrayOf(
      arrayOf(Complex.ZERO, Complex.ZERO),
      arrayOf(Complex.ONE, Complex.ZERO),
    ),
  )

  val HADAMARD: ComplexMatrix = ComplexMatrix.fromRows(
    arrayOf(
      arrayOf(Complex.ONE, Complex.ONE),
      arrayOf(Complex.ONE, Complex(-1.0, 0.0)),
    ),
  ).scale(1.0 / kotlin.math.sqrt(2.0))

  val PHASE_S: ComplexMatrix = ComplexMatrix.diagonal(arrayOf(Complex.ONE, Complex.I))

  val T_GATE: ComplexMatrix = ComplexMatrix.diagonal(
    arrayOf(Complex.ONE, Complex.fromPolar(1.0, kotlin.math.PI * 0.25)),
  )

  val CNOT: ComplexMatrix = ComplexMatrix.fromRows(
    arrayOf(
      arrayOf(Complex.ONE, Complex.ZERO, Complex.ZERO, Complex.ZERO),
      arrayOf(Complex.ZERO, Complex.ONE, Complex.ZERO, Complex.ZERO),
      arrayOf(Complex.ZERO, Complex.ZERO, Complex.ZERO, Complex.ONE),
      arrayOf(Complex.ZERO, Complex.ZERO, Complex.ONE, Complex.ZERO),
    ),
  )

  /** Chained Kronecker product `ops[0] ⊗ ops[1] ⊗ ...`. */
  fun tensorProduct(operators: List<ComplexMatrix>): ComplexMatrix {
    require(operators.isNotEmpty()) { "operators list must not be empty" }
    var acc = operators[0]
    for (i in 1 until operators.size) acc = acc.kronecker(operators[i])
    return acc
  }

  /**
   * Computes the dimensionless unitary evolution operator `U = exp(-i · hamiltonian · time)`.
   *
   * Validates that [hamiltonian] is Hermitian before exponentiating.
   */
  fun timeEvolutionDimensionless(
    hamiltonian: ComplexMatrix,
    dimensionlessTime: Double,
    hermAbsTol: Double = 1e-12,
    hermRelTol: Double = 1e-12,
  ): ComplexLaResult<UnitaryEvolutionResult> {
    if (!dimensionlessTime.isFinite()) {
      return ComplexLaResult.Err(ComplexLaFailure.NonFiniteInput("dimensionlessTime must be finite"))
    }
    if (!hamiltonian.isSquare) {
      return ComplexLaResult.Err(ComplexLaFailure.DimensionMismatch("Hamiltonian must be square"))
    }
    val hErr = hamiltonian.hermitianError()
    val hTol = hermAbsTol + hermRelTol * hamiltonian.normMax()
    if (hErr > hTol) {
      return ComplexLaResult.Err(ComplexLaFailure.NotHermitian(hErr, hTol))
    }
    val generator = hamiltonian.scale(Complex(0.0, -dimensionlessTime))
    val expRes = ComplexMatrixExponential.exp(generator)
    return when (expRes) {
      is ComplexLaResult.Err -> expRes
      is ComplexLaResult.Ok -> {
        val u = expRes.value
        val uErr = u.unitarityError()
        val warn = if (uErr > 1e-10) {
          "Elevated unitarity error %.3e (consider spectral evolution or smaller time step)".format(uErr)
        } else null
        ComplexLaResult.Ok(UnitaryEvolutionResult(u, uErr, warn))
      }
    }
  }

  /**
   * Computes the SI unitary evolution operator `U = exp(-i H t / ℏ)` where [hamiltonianJoules] is
   * in **joules** and [timeSeconds] is in **seconds**.
   */
  fun timeEvolutionSI(
    hamiltonianJoules: ComplexMatrix,
    timeSeconds: Double,
    hermAbsTol: Double = 1e-12,
    hermRelTol: Double = 1e-12,
  ): ComplexLaResult<UnitaryEvolutionResult> {
    if (!timeSeconds.isFinite()) {
      return ComplexLaResult.Err(ComplexLaFailure.NonFiniteInput("timeSeconds must be finite"))
    }
    if (!hamiltonianJoules.isSquare) {
      return ComplexLaResult.Err(ComplexLaFailure.DimensionMismatch("Hamiltonian must be square"))
    }
    val invHbar = 1.0 / PhysicalConstants.REDUCED_PLANCK_HBAR
    if (!(hamiltonianJoules.normMax() * invHbar).isFinite()) {
      return ComplexLaResult.Err(ComplexLaFailure.NonFiniteOutput("H / hbar overflowed"))
    }
    val hAngularFreq = hamiltonianJoules.scale(invHbar)
    return timeEvolutionDimensionless(hAngularFreq, timeSeconds, hermAbsTol, hermRelTol)
  }

  /** Evolves pure state vector `|ψ(t)⟩ = U |ψ(0)⟩`. */
  fun evolveState(unitary: ComplexMatrix, initialState: Array<Complex>): Array<Complex> =
    unitary.multiplyVector(initialState)

  /** Evolves density matrix `ρ(t) = U ρ(0) U†`. */
  fun evolveDensityMatrix(unitary: ComplexMatrix, rho: ComplexMatrix): ComplexMatrix =
    unitary * rho * unitary.adjoint()

  /** Density matrix purity `tr(ρ²)` (equals `1` for pure states, `1/d` for maximally mixed states). */
  fun purity(rho: ComplexMatrix): Double = (rho * rho).trace().re

  /** Validates whether [rho] is a valid density matrix (square, Hermitian, `tr(ρ) = 1`, `ρ ≽ 0`). */
  fun checkDensityMatrix(rho: ComplexMatrix, tol: Double = 1e-9): DensityMatrixCheck {
    if (!rho.isSquare) {
      return DensityMatrixCheck(false, Complex.ZERO, Double.POSITIVE_INFINITY, Double.NaN, Double.NaN, "Not square")
    }
    val hErr = rho.hermitianError()
    val tr = rho.trace()
    val pur = purity(rho)
    if (hErr > tol * max(1.0, rho.normMax())) {
      return DensityMatrixCheck(false, tr, hErr, Double.NaN, pur, "Not Hermitian (err=$hErr)")
    }
    if ((tr - Complex.ONE).abs() > tol) {
      return DensityMatrixCheck(false, tr, hErr, Double.NaN, pur, "Trace != 1 (tr=$tr)")
    }
    val eig = when (val r = HermitianEigenSolver.solve(rho, hermAbsTol = tol, hermRelTol = tol)) {
      is ComplexLaResult.Ok -> r.value
      is ComplexLaResult.Err -> return DensityMatrixCheck(false, tr, hErr, Double.NaN, pur, "Eigensolve failed: ${r.failure}")
    }
    val minEig = eig.eigenvalueAt(0)
    val ok = minEig >= -tol
    return DensityMatrixCheck(
      isValid = ok,
      trace = tr,
      hermitianError = hErr,
      minEigenvalue = minEig,
      purity = pur,
      reason = if (ok) "Valid density matrix" else "Negative eigenvalue $minEig < -$tol",
    )
  }
}
