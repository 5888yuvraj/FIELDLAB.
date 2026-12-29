package com.example.physics.foundations

import com.example.physics.math.Complex
import com.example.physics.math.ComplexFunctions
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Termination status for iterative Krylov linear solvers. */
enum class IterativeSolverStatus {
  CONVERGED,
  ZERO_RHS,
  MAX_ITERATIONS,
  BREAKDOWN,
  NON_SPD_DETECTED,
  NON_FINITE,
  INVALID_INPUT,
}

/** Preconditioning strategy supported by EF-5 iterative solvers. */
enum class PreconditionerType {
  NONE,
  JACOBI,
}

/**
 * Configuration shared across CG, BiCGSTAB, and Complex BiCGSTAB.
 *
 * Stopping criterion: `‖r‖₂ <= max(absTol, relTol * ‖b‖₂)`.
 */
data class IterativeSolverConfig(
  val absTol: Double = 1e-10,
  val relTol: Double = 1e-8,
  val maxIterations: Int = 5_000,
  val preconditioner: PreconditionerType = PreconditionerType.JACOBI,
  val recordHistory: Boolean = true,
  val maxHistoryEntries: Int = 500,
) {
  init {
    require(absTol.isFinite() && absTol >= 0.0) { "absTol must be finite and >= 0" }
    require(relTol.isFinite() && relTol >= 0.0) { "relTol must be finite and >= 0" }
    require(maxIterations >= 1) { "maxIterations must be >= 1" }
    require(maxHistoryEntries >= 1) { "maxHistoryEntries must be >= 1" }
  }
}

/** Result and convergence diagnostics for real iterative solvers. */
class IterativeSolveResult internal constructor(
  private val solutionData: DoubleArray,
  val status: IterativeSolverStatus,
  val iterations: Int,
  val residualNorm: Double,
  val relativeResidual: Double,
  val rhsNorm: Double,
  private val historyData: DoubleArray,
  val diagnostic: String,
) {
  val converged: Boolean get() = status == IterativeSolverStatus.CONVERGED || status == IterativeSolverStatus.ZERO_RHS
  fun copySolution(): DoubleArray = solutionData.copyOf()
  fun copyResidualHistory(): DoubleArray = historyData.copyOf()
}

/** Result and convergence diagnostics for complex iterative solvers. */
class ComplexIterativeSolveResult internal constructor(
  private val solRe: DoubleArray,
  private val solIm: DoubleArray,
  val status: IterativeSolverStatus,
  val iterations: Int,
  val residualNorm: Double,
  val relativeResidual: Double,
  val rhsNorm: Double,
  private val historyData: DoubleArray,
  val diagnostic: String,
) {
  val converged: Boolean get() = status == IterativeSolverStatus.CONVERGED || status == IterativeSolverStatus.ZERO_RHS
  fun copySolutionRe(): DoubleArray = solRe.copyOf()
  fun copySolutionIm(): DoubleArray = solIm.copyOf()
  fun copyResidualHistory(): DoubleArray = historyData.copyOf()
}

internal object VecOps {
  fun norm2(v: DoubleArray): Double {
    var m = 0.0
    for (x in v) {
      val a = abs(x)
      if (!a.isFinite()) return Double.POSITIVE_INFINITY
      if (a > m) m = a
    }
    if (m == 0.0) return 0.0
    var s = 0.0
    for (x in v) {
      val q = x / m
      s += q * q
    }
    return m * sqrt(s)
  }

  fun dot(a: DoubleArray, b: DoubleArray): Double {
    var s = 0.0
    for (i in a.indices) s += a[i] * b[i]
    return s
  }

  fun complexNorm2(re: DoubleArray, im: DoubleArray): Double {
    var m = 0.0
    for (i in re.indices) {
      val a = kotlin.math.hypot(re[i], im[i])
      if (!a.isFinite()) return Double.POSITIVE_INFINITY
      if (a > m) m = a
    }
    if (m == 0.0) return 0.0
    var s = 0.0
    for (i in re.indices) {
      val qr = re[i] / m
      val qi = im[i] / m
      s += qr * qr + qi * qi
    }
    return m * sqrt(s)
  }

  fun allFinite(v: DoubleArray): Boolean {
    for (x in v) if (!x.isFinite()) return false
    return true
  }
}

/**
 * Preconditioned **Conjugate Gradient (CG)** solver for **symmetric positive-definite (SPD)**
 * real CSR systems `A x = b`.
 *
 * Precondition warning: CG is NOT a general-purpose solver. It validates matrix symmetry when
 * [validateSymmetry] is `true`, rejects non-positive diagonal entries under Jacobi preconditioning,
 * and halts with [IterativeSolverStatus.NON_SPD_DETECTED] upon detecting negative/zero curvature
 * `pᵀ A p <= 0`.
 */
object ConjugateGradient {
  fun solve(
    matrix: SparseCsrMatrix,
    rhs: DoubleArray,
    initialGuess: DoubleArray? = null,
    config: IterativeSolverConfig = IterativeSolverConfig(),
    validateSymmetry: Boolean = true,
    symmetryAbsTol: Double = 1e-12,
    symmetryRelTol: Double = 1e-10,
  ): IterativeSolveResult {
    val n = matrix.rows
    if (!matrix.isSquare || rhs.size != n || (initialGuess != null && initialGuess.size != n)) {
      return IterativeSolveResult(
        DoubleArray(0), IterativeSolverStatus.INVALID_INPUT, 0, Double.NaN, Double.NaN, Double.NaN, DoubleArray(0),
        "Dimension mismatch: matrix=${matrix.rows}x${matrix.cols}, rhs=${rhs.size}, x0=${initialGuess?.size}",
      )
    }
    if (!VecOps.allFinite(rhs) || (initialGuess != null && !VecOps.allFinite(initialGuess))) {
      return IterativeSolveResult(
        DoubleArray(n), IterativeSolverStatus.NON_FINITE, 0, Double.NaN, Double.NaN, Double.NaN, DoubleArray(0),
        "Non-finite RHS or initial guess",
      )
    }
    if (validateSymmetry && !matrix.isSymmetric(symmetryAbsTol, symmetryRelTol)) {
      return IterativeSolveResult(
        DoubleArray(n), IterativeSolverStatus.INVALID_INPUT, 0, Double.NaN, Double.NaN, VecOps.norm2(rhs), DoubleArray(0),
        "Matrix is not symmetric (err=${matrix.symmetryError()}); use BiCgStab for nonsymmetric systems",
      )
    }

    val bNorm = VecOps.norm2(rhs)
    val tol = max(config.absTol, config.relTol * bNorm)
    val x = initialGuess?.copyOf() ?: DoubleArray(n)
    val r = DoubleArray(n)
    val ap = DoubleArray(n)

    if (bNorm == 0.0) {
      return IterativeSolveResult(
        DoubleArray(n), IterativeSolverStatus.ZERO_RHS, 0, 0.0, 0.0, 0.0, doubleArrayOf(0.0),
        "Zero RHS yields exact zero solution",
      )
    }

    // Jacobi preconditioner: M = diag(A), requires strictly positive diagonal for SPD
    val invDiag = if (config.preconditioner == PreconditionerType.JACOBI) {
      val diag = matrix.diagonal()
      val inv = DoubleArray(n)
      for (i in 0 until n) {
        if (diag[i] <= 0.0 || !diag[i].isFinite()) {
          return IterativeSolveResult(
            x, IterativeSolverStatus.NON_SPD_DETECTED, 0, bNorm, 1.0, bNorm, DoubleArray(0),
            "Non-positive diagonal entry A[$i,$i]=${diag[i]} violates SPD precondition",
          )
        }
        inv[i] = 1.0 / diag[i]
      }
      inv
    } else null

    // Initial residual r = b - A x
    matrix.multiplyInto(x, ap)
    for (i in 0 until n) r[i] = rhs[i] - ap[i]
    var rNorm = VecOps.norm2(r)
    val history = ArrayList<Double>()
    if (config.recordHistory) history.add(rNorm)

    if (rNorm <= tol) {
      return IterativeSolveResult(
        x, IterativeSolverStatus.CONVERGED, 0, rNorm, rNorm / bNorm, bNorm, history.toDoubleArray(),
        "Initial guess already satisfies tolerance",
      )
    }

    val z = DoubleArray(n)
    val p = DoubleArray(n)
    var rz = 0.0
    for (i in 0 until n) {
      z[i] = if (invDiag != null) r[i] * invDiag[i] else r[i]
      p[i] = z[i]
      rz += r[i] * z[i]
    }
    if (!rz.isFinite() || rz <= 0.0) {
      return IterativeSolveResult(
        x, IterativeSolverStatus.NON_SPD_DETECTED, 0, rNorm, rNorm / bNorm, bNorm, history.toDoubleArray(),
        "Invalid initial preconditioned inner product rᵀz = $rz",
      )
    }

    for (iter in 1..config.maxIterations) {
      matrix.multiplyInto(p, ap)
      val pAp = VecOps.dot(p, ap)
      if (!pAp.isFinite()) {
        return IterativeSolveResult(
          x, IterativeSolverStatus.NON_FINITE, iter, rNorm, rNorm / bNorm, bNorm, history.toDoubleArray(),
          "Non-finite curvature pᵀAp at iteration $iter",
        )
      }
      if (pAp <= 0.0) {
        return IterativeSolveResult(
          x, IterativeSolverStatus.NON_SPD_DETECTED, iter, rNorm, rNorm / bNorm, bNorm, history.toDoubleArray(),
          "Non-positive curvature pᵀAp=$pAp at iteration $iter (matrix is not SPD)",
        )
      }

      val alpha = rz / pAp
      if (!alpha.isFinite()) {
        return IterativeSolveResult(
          x, IterativeSolverStatus.BREAKDOWN, iter, rNorm, rNorm / bNorm, bNorm, history.toDoubleArray(),
          "Alpha breakdown at iteration $iter",
        )
      }
      for (i in 0 until n) {
        x[i] += alpha * p[i]
        r[i] -= alpha * ap[i]
      }
      rNorm = VecOps.norm2(r)
      if (!rNorm.isFinite()) {
        return IterativeSolveResult(
          x, IterativeSolverStatus.NON_FINITE, iter, rNorm, Double.NaN, bNorm, history.toDoubleArray(),
          "Non-finite residual at iteration $iter",
        )
      }
      if (config.recordHistory && history.size < config.maxHistoryEntries) history.add(rNorm)

      if (rNorm <= tol) {
        // Recompute true residual b - A x to confirm no floating-point drift
        matrix.multiplyInto(x, ap)
        for (i in 0 until n) r[i] = rhs[i] - ap[i]
        val trueNorm = VecOps.norm2(r)
        if (trueNorm <= tol || iter == config.maxIterations) {
          return IterativeSolveResult(
            x,
            if (trueNorm <= tol) IterativeSolverStatus.CONVERGED else IterativeSolverStatus.MAX_ITERATIONS,
            iter, trueNorm, trueNorm / bNorm, bNorm, history.toDoubleArray(),
            if (trueNorm <= tol) "Converged in $iter iterations" else "True residual drifted above tolerance",
          )
        }
        rNorm = trueNorm
      }

      var rzNew = 0.0
      for (i in 0 until n) {
        z[i] = if (invDiag != null) r[i] * invDiag[i] else r[i]
        rzNew += r[i] * z[i]
      }
      if (!rzNew.isFinite() || rz == 0.0) {
        return IterativeSolveResult(
          x, IterativeSolverStatus.BREAKDOWN, iter, rNorm, rNorm / bNorm, bNorm, history.toDoubleArray(),
          "Inner-product breakdown at iteration $iter",
        )
      }
      val beta = rzNew / rz
      for (i in 0 until n) p[i] = z[i] + beta * p[i]
      rz = rzNew
    }

    matrix.multiplyInto(x, ap)
    for (i in 0 until n) r[i] = rhs[i] - ap[i]
    val trueNorm = VecOps.norm2(r)
    return IterativeSolveResult(
      x,
      if (trueNorm <= tol) IterativeSolverStatus.CONVERGED else IterativeSolverStatus.MAX_ITERATIONS,
      config.maxIterations, trueNorm, trueNorm / bNorm, bNorm, history.toDoubleArray(),
      "Reached maxIterations=${config.maxIterations} with residual $trueNorm (tol=$tol)",
    )
  }
}

/**
 * Right-preconditioned **BiCGSTAB** (van der Vorst 1992) for general nonsymmetric real CSR
 * linear systems `A x = b`.
 */
object BiCgStab {
  fun solve(
    matrix: SparseCsrMatrix,
    rhs: DoubleArray,
    initialGuess: DoubleArray? = null,
    config: IterativeSolverConfig = IterativeSolverConfig(),
  ): IterativeSolveResult {
    val n = matrix.rows
    if (!matrix.isSquare || rhs.size != n || (initialGuess != null && initialGuess.size != n)) {
      return IterativeSolveResult(
        DoubleArray(0), IterativeSolverStatus.INVALID_INPUT, 0, Double.NaN, Double.NaN, Double.NaN, DoubleArray(0),
        "Dimension mismatch: matrix=${matrix.rows}x${matrix.cols}, rhs=${rhs.size}",
      )
    }
    if (!VecOps.allFinite(rhs) || (initialGuess != null && !VecOps.allFinite(initialGuess))) {
      return IterativeSolveResult(
        DoubleArray(n), IterativeSolverStatus.NON_FINITE, 0, Double.NaN, Double.NaN, Double.NaN, DoubleArray(0),
        "Non-finite RHS or initial guess",
      )
    }

    val bNorm = VecOps.norm2(rhs)
    if (bNorm == 0.0) {
      return IterativeSolveResult(
        DoubleArray(n), IterativeSolverStatus.ZERO_RHS, 0, 0.0, 0.0, 0.0, doubleArrayOf(0.0),
        "Zero RHS yields exact zero solution",
      )
    }
    val tol = max(config.absTol, config.relTol * bNorm)
    val x = initialGuess?.copyOf() ?: DoubleArray(n)
    val invDiag = if (config.preconditioner == PreconditionerType.JACOBI) {
      val diag = matrix.diagonal()
      DoubleArray(n) { i ->
        if (diag[i] == 0.0 || !diag[i].isFinite()) {
          return IterativeSolveResult(
            x, IterativeSolverStatus.BREAKDOWN, 0, bNorm, 1.0, bNorm, DoubleArray(0),
            "Zero/non-finite diagonal A[$i,$i]=${diag[i]} prevents Jacobi preconditioning",
          )
        }
        1.0 / diag[i]
      }
    } else null

    val r = DoubleArray(n)
    val tmp = DoubleArray(n)
    matrix.multiplyInto(x, tmp)
    for (i in 0 until n) r[i] = rhs[i] - tmp[i]
    val rNorm0 = VecOps.norm2(r)
    val history = ArrayList<Double>()
    if (config.recordHistory) history.add(rNorm0)

    if (rNorm0 <= tol) {
      return IterativeSolveResult(
        x, IterativeSolverStatus.CONVERGED, 0, rNorm0, rNorm0 / bNorm, bNorm, history.toDoubleArray(),
        "Initial guess already satisfies tolerance",
      )
    }

    val rHat = r.copyOf()
    val p = DoubleArray(n)
    val pHat = DoubleArray(n)
    val v = DoubleArray(n)
    val s = DoubleArray(n)
    val sHat = DoubleArray(n)
    val t = DoubleArray(n)

    var rhoPrev = 1.0
    var alpha = 1.0
    var omega = 1.0
    var rNorm = rNorm0
    val tiny = 1e-300

    for (iter in 1..config.maxIterations) {
      val rho = VecOps.dot(rHat, r)
      if (!rho.isFinite() || abs(rho) <= tiny) {
        return IterativeSolveResult(
          x, IterativeSolverStatus.BREAKDOWN, iter, rNorm, rNorm / bNorm, bNorm, history.toDoubleArray(),
          "BiCGSTAB rho breakdown ($rho) at iteration $iter",
        )
      }
      if (iter == 1) {
        System.arraycopy(r, 0, p, 0, n)
      } else {
        if (abs(omega) <= tiny) {
          return IterativeSolveResult(
            x, IterativeSolverStatus.BREAKDOWN, iter, rNorm, rNorm / bNorm, bNorm, history.toDoubleArray(),
            "BiCGSTAB omega breakdown at iteration $iter",
          )
        }
        val beta = (rho / rhoPrev) * (alpha / omega)
        if (!beta.isFinite()) {
          return IterativeSolveResult(
            x, IterativeSolverStatus.BREAKDOWN, iter, rNorm, rNorm / bNorm, bNorm, history.toDoubleArray(),
            "BiCGSTAB beta breakdown at iteration $iter",
          )
        }
        for (i in 0 until n) p[i] = r[i] + beta * (p[i] - omega * v[i])
      }

      for (i in 0 until n) pHat[i] = if (invDiag != null) p[i] * invDiag[i] else p[i]
      matrix.multiplyInto(pHat, v)
      val rHatV = VecOps.dot(rHat, v)
      if (!rHatV.isFinite() || abs(rHatV) <= tiny) {
        return IterativeSolveResult(
          x, IterativeSolverStatus.BREAKDOWN, iter, rNorm, rNorm / bNorm, bNorm, history.toDoubleArray(),
          "BiCGSTAB (r̂, v) breakdown at iteration $iter",
        )
      }
      alpha = rho / rHatV
      for (i in 0 until n) s[i] = r[i] - alpha * v[i]

      val sNorm = VecOps.norm2(s)
      if (sNorm <= tol) {
        for (i in 0 until n) x[i] += alpha * pHat[i]
        matrix.multiplyInto(x, tmp)
        for (i in 0 until n) r[i] = rhs[i] - tmp[i]
        val trueNorm = VecOps.norm2(r)
        if (config.recordHistory && history.size < config.maxHistoryEntries) history.add(trueNorm)
        if (trueNorm <= tol) {
          return IterativeSolveResult(
            x, IterativeSolverStatus.CONVERGED, iter, trueNorm, trueNorm / bNorm, bNorm, history.toDoubleArray(),
            "Converged (half-step) in $iter iterations",
          )
        }
      }

      for (i in 0 until n) sHat[i] = if (invDiag != null) s[i] * invDiag[i] else s[i]
      matrix.multiplyInto(sHat, t)
      val tt = VecOps.dot(t, t)
      if (!tt.isFinite() || tt == 0.0) {
        for (i in 0 until n) x[i] += alpha * pHat[i]
        return IterativeSolveResult(
          x, IterativeSolverStatus.BREAKDOWN, iter, sNorm, sNorm / bNorm, bNorm, history.toDoubleArray(),
          "BiCGSTAB (t, t) breakdown at iteration $iter",
        )
      }
      omega = VecOps.dot(t, s) / tt
      for (i in 0 until n) {
        x[i] += alpha * pHat[i] + omega * sHat[i]
        r[i] = s[i] - omega * t[i]
      }
      rNorm = VecOps.norm2(r)
      if (!rNorm.isFinite()) {
        return IterativeSolveResult(
          x, IterativeSolverStatus.NON_FINITE, iter, rNorm, Double.NaN, bNorm, history.toDoubleArray(),
          "Non-finite residual at iteration $iter",
        )
      }
      if (config.recordHistory && history.size < config.maxHistoryEntries) history.add(rNorm)

      if (rNorm <= tol) {
        matrix.multiplyInto(x, tmp)
        for (i in 0 until n) r[i] = rhs[i] - tmp[i]
        val trueNorm = VecOps.norm2(r)
        if (trueNorm <= tol) {
          return IterativeSolveResult(
            x, IterativeSolverStatus.CONVERGED, iter, trueNorm, trueNorm / bNorm, bNorm, history.toDoubleArray(),
            "Converged in $iter iterations",
          )
        }
        rNorm = trueNorm
      }
      rhoPrev = rho
    }

    matrix.multiplyInto(x, tmp)
    for (i in 0 until n) r[i] = rhs[i] - tmp[i]
    val trueNorm = VecOps.norm2(r)
    return IterativeSolveResult(
      x,
      if (trueNorm <= tol) IterativeSolverStatus.CONVERGED else IterativeSolverStatus.MAX_ITERATIONS,
      config.maxIterations, trueNorm, trueNorm / bNorm, bNorm, history.toDoubleArray(),
      "Reached maxIterations=${config.maxIterations} with residual $trueNorm (tol=$tol)",
    )
  }
}

/**
 * Right-preconditioned complex **BiCGSTAB** for general complex CSR systems `A x = b`
 * (including complex-symmetric Crank–Nicolson Schrödinger operators `(I + i τ H) ψ^{n+1} = b`).
 */
object ComplexBiCgStab {
  private fun inner(aRe: DoubleArray, aIm: DoubleArray, bRe: DoubleArray, bIm: DoubleArray): Complex {
    var sr = 0.0
    var si = 0.0
    for (i in aRe.indices) {
      sr += aRe[i] * bRe[i] + aIm[i] * bIm[i]
      si += aRe[i] * bIm[i] - aIm[i] * bRe[i]
    }
    return Complex(sr, si)
  }

  fun solve(
    matrix: ComplexCsrMatrix,
    rhsRe: DoubleArray,
    rhsIm: DoubleArray,
    initialGuessRe: DoubleArray? = null,
    initialGuessIm: DoubleArray? = null,
    config: IterativeSolverConfig = IterativeSolverConfig(),
  ): ComplexIterativeSolveResult {
    val n = matrix.rows
    if (!matrix.isSquare || rhsRe.size != n || rhsIm.size != n ||
      (initialGuessRe != null && initialGuessRe.size != n) ||
      (initialGuessIm != null && initialGuessIm.size != n)
    ) {
      return ComplexIterativeSolveResult(
        DoubleArray(0), DoubleArray(0), IterativeSolverStatus.INVALID_INPUT, 0,
        Double.NaN, Double.NaN, Double.NaN, DoubleArray(0), "Dimension mismatch",
      )
    }
    val bNorm = VecOps.complexNorm2(rhsRe, rhsIm)
    if (!bNorm.isFinite()) {
      return ComplexIterativeSolveResult(
        DoubleArray(n), DoubleArray(n), IterativeSolverStatus.NON_FINITE, 0,
        Double.NaN, Double.NaN, Double.NaN, DoubleArray(0), "Non-finite RHS",
      )
    }
    if (bNorm == 0.0) {
      return ComplexIterativeSolveResult(
        DoubleArray(n), DoubleArray(n), IterativeSolverStatus.ZERO_RHS, 0,
        0.0, 0.0, 0.0, doubleArrayOf(0.0), "Zero RHS yields exact zero solution",
      )
    }
    val tol = max(config.absTol, config.relTol * bNorm)
    val xRe = initialGuessRe?.copyOf() ?: DoubleArray(n)
    val xIm = initialGuessIm?.copyOf() ?: DoubleArray(n)

    var invDRe: DoubleArray? = null
    var invDIm: DoubleArray? = null
    if (config.preconditioner == PreconditionerType.JACOBI) {
      val dRe = DoubleArray(n)
      val dIm = DoubleArray(n)
      matrix.copyDiagonalInto(dRe, dIm)
      invDRe = DoubleArray(n)
      invDIm = DoubleArray(n)
      for (i in 0 until n) {
        val inv = ComplexFunctions.divide(Complex.ONE, Complex(dRe[i], dIm[i]))
        if (!inv.isFinite) {
          return ComplexIterativeSolveResult(
            xRe, xIm, IterativeSolverStatus.BREAKDOWN, 0, bNorm, 1.0, bNorm, DoubleArray(0),
            "Zero/non-finite diagonal prevents complex Jacobi preconditioning at $i",
          )
        }
        invDRe[i] = inv.re
        invDIm[i] = inv.im
      }
    }

    val rRe = DoubleArray(n)
    val rIm = DoubleArray(n)
    val tRe = DoubleArray(n)
    val tIm = DoubleArray(n)
    matrix.multiplyInto(xRe, xIm, tRe, tIm)
    for (i in 0 until n) {
      rRe[i] = rhsRe[i] - tRe[i]
      rIm[i] = rhsIm[i] - tIm[i]
    }
    var rNorm = VecOps.complexNorm2(rRe, rIm)
    val history = ArrayList<Double>()
    if (config.recordHistory) history.add(rNorm)
    if (rNorm <= tol) {
      return ComplexIterativeSolveResult(
        xRe, xIm, IterativeSolverStatus.CONVERGED, 0, rNorm, rNorm / bNorm, bNorm,
        history.toDoubleArray(), "Initial guess already satisfies tolerance",
      )
    }

    val rHatRe = rRe.copyOf()
    val rHatIm = rIm.copyOf()
    val pRe = DoubleArray(n); val pIm = DoubleArray(n)
    val pHatRe = DoubleArray(n); val pHatIm = DoubleArray(n)
    val vRe = DoubleArray(n); val vIm = DoubleArray(n)
    val sRe = DoubleArray(n); val sIm = DoubleArray(n)
    val sHatRe = DoubleArray(n); val sHatIm = DoubleArray(n)

    var rhoPrev = Complex.ONE
    var alpha = Complex.ONE
    var omega = Complex.ONE
    val tiny = 1e-300

    for (iter in 1..config.maxIterations) {
      val rho = inner(rHatRe, rHatIm, rRe, rIm)
      if (!rho.isFinite || rho.abs() <= tiny) {
        return ComplexIterativeSolveResult(
          xRe, xIm, IterativeSolverStatus.BREAKDOWN, iter, rNorm, rNorm / bNorm, bNorm,
          history.toDoubleArray(), "Complex BiCGSTAB rho breakdown at iteration $iter",
        )
      }
      if (iter == 1) {
        System.arraycopy(rRe, 0, pRe, 0, n)
        System.arraycopy(rIm, 0, pIm, 0, n)
      } else {
        if (omega.abs() <= tiny) {
          return ComplexIterativeSolveResult(
            xRe, xIm, IterativeSolverStatus.BREAKDOWN, iter, rNorm, rNorm / bNorm, bNorm,
            history.toDoubleArray(), "Complex BiCGSTAB omega breakdown at iteration $iter",
          )
        }
        val beta = (rho / rhoPrev) * (alpha / omega)
        if (!beta.isFinite) {
          return ComplexIterativeSolveResult(
            xRe, xIm, IterativeSolverStatus.BREAKDOWN, iter, rNorm, rNorm / bNorm, bNorm,
            history.toDoubleArray(), "Complex BiCGSTAB beta breakdown at iteration $iter",
          )
        }
        val br = beta.re; val bi = beta.im
        val wr = omega.re; val wi = omega.im
        for (i in 0 until n) {
          val qr = pRe[i] - (wr * vRe[i] - wi * vIm[i])
          val qi = pIm[i] - (wr * vIm[i] + wi * vRe[i])
          pRe[i] = rRe[i] + (br * qr - bi * qi)
          pIm[i] = rIm[i] + (br * qi + bi * qr)
        }
      }

      if (invDRe != null && invDIm != null) {
        for (i in 0 until n) {
          pHatRe[i] = invDRe[i] * pRe[i] - invDIm[i] * pIm[i]
          pHatIm[i] = invDRe[i] * pIm[i] + invDIm[i] * pRe[i]
        }
      } else {
        System.arraycopy(pRe, 0, pHatRe, 0, n)
        System.arraycopy(pIm, 0, pHatIm, 0, n)
      }
      matrix.multiplyInto(pHatRe, pHatIm, vRe, vIm)
      val rHatV = inner(rHatRe, rHatIm, vRe, vIm)
      if (!rHatV.isFinite || rHatV.abs() <= tiny) {
        return ComplexIterativeSolveResult(
          xRe, xIm, IterativeSolverStatus.BREAKDOWN, iter, rNorm, rNorm / bNorm, bNorm,
          history.toDoubleArray(), "Complex BiCGSTAB (r̂, v) breakdown at iteration $iter",
        )
      }
      alpha = rho / rHatV
      val ar = alpha.re; val ai = alpha.im
      for (i in 0 until n) {
        sRe[i] = rRe[i] - (ar * vRe[i] - ai * vIm[i])
        sIm[i] = rIm[i] - (ar * vIm[i] + ai * vRe[i])
      }
      val sNorm = VecOps.complexNorm2(sRe, sIm)
      if (sNorm <= tol) {
        for (i in 0 until n) {
          xRe[i] += ar * pHatRe[i] - ai * pHatIm[i]
          xIm[i] += ar * pHatIm[i] + ai * pHatRe[i]
        }
        matrix.multiplyInto(xRe, xIm, tRe, tIm)
        for (i in 0 until n) {
          rRe[i] = rhsRe[i] - tRe[i]
          rIm[i] = rhsIm[i] - tIm[i]
        }
        val trueNorm = VecOps.complexNorm2(rRe, rIm)
        if (config.recordHistory && history.size < config.maxHistoryEntries) history.add(trueNorm)
        if (trueNorm <= tol) {
          return ComplexIterativeSolveResult(
            xRe, xIm, IterativeSolverStatus.CONVERGED, iter, trueNorm, trueNorm / bNorm, bNorm,
            history.toDoubleArray(), "Converged (half-step) in $iter iterations",
          )
        }
      }

      if (invDRe != null && invDIm != null) {
        for (i in 0 until n) {
          sHatRe[i] = invDRe[i] * sRe[i] - invDIm[i] * sIm[i]
          sHatIm[i] = invDRe[i] * sIm[i] + invDIm[i] * sRe[i]
        }
      } else {
        System.arraycopy(sRe, 0, sHatRe, 0, n)
        System.arraycopy(sIm, 0, sHatIm, 0, n)
      }
      matrix.multiplyInto(sHatRe, sHatIm, tRe, tIm)
      val tt = inner(tRe, tIm, tRe, tIm).re
      if (!tt.isFinite() || tt == 0.0) {
        return ComplexIterativeSolveResult(
          xRe, xIm, IterativeSolverStatus.BREAKDOWN, iter, sNorm, sNorm / bNorm, bNorm,
          history.toDoubleArray(), "Complex BiCGSTAB (t, t) breakdown at iteration $iter",
        )
      }
      val ts = inner(tRe, tIm, sRe, sIm)
      omega = Complex(ts.re / tt, ts.im / tt)
      val wr = omega.re; val wi = omega.im
      for (i in 0 until n) {
        xRe[i] += (ar * pHatRe[i] - ai * pHatIm[i]) + (wr * sHatRe[i] - wi * sHatIm[i])
        xIm[i] += (ar * pHatIm[i] + ai * pHatRe[i]) + (wr * sHatIm[i] + wi * sHatRe[i])
        rRe[i] = sRe[i] - (wr * tRe[i] - wi * tIm[i])
        rIm[i] = sIm[i] - (wr * tIm[i] + wi * tRe[i])
      }
      rNorm = VecOps.complexNorm2(rRe, rIm)
      if (!rNorm.isFinite()) {
        return ComplexIterativeSolveResult(
          xRe, xIm, IterativeSolverStatus.NON_FINITE, iter, rNorm, Double.NaN, bNorm,
          history.toDoubleArray(), "Non-finite residual at iteration $iter",
        )
      }
      if (config.recordHistory && history.size < config.maxHistoryEntries) history.add(rNorm)
      if (rNorm <= tol) {
        matrix.multiplyInto(xRe, xIm, tRe, tIm)
        for (i in 0 until n) {
          rRe[i] = rhsRe[i] - tRe[i]
          rIm[i] = rhsIm[i] - tIm[i]
        }
        val trueNorm = VecOps.complexNorm2(rRe, rIm)
        if (trueNorm <= tol) {
          return ComplexIterativeSolveResult(
            xRe, xIm, IterativeSolverStatus.CONVERGED, iter, trueNorm, trueNorm / bNorm, bNorm,
            history.toDoubleArray(), "Converged in $iter iterations",
          )
        }
        rNorm = trueNorm
      }
      rhoPrev = rho
    }

    matrix.multiplyInto(xRe, xIm, tRe, tIm)
    for (i in 0 until n) {
      rRe[i] = rhsRe[i] - tRe[i]
      rIm[i] = rhsIm[i] - tIm[i]
    }
    val trueNorm = VecOps.complexNorm2(rRe, rIm)
    return ComplexIterativeSolveResult(
      xRe, xIm,
      if (trueNorm <= tol) IterativeSolverStatus.CONVERGED else IterativeSolverStatus.MAX_ITERATIONS,
      config.maxIterations, trueNorm, trueNorm / bNorm, bNorm, history.toDoubleArray(),
      "Reached maxIterations=${config.maxIterations} with residual $trueNorm (tol=$tol)",
    )
  }
}
