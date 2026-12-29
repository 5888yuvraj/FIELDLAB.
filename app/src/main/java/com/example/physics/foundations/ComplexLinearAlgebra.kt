package com.example.physics.foundations

import com.example.physics.math.Complex
import com.example.physics.math.DenseMatrix
import com.example.physics.math.EigenResult
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.MathTolerances
import com.example.physics.math.SymmetricEigenConfig
import com.example.physics.math.SymmetricEigenSolver
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Partial-pivoting complex LU factorization `P A = L U`.
 *
 * Uses unit-diagonal lower triangular `L`, upper triangular `U`, and row permutation `P`.
 * Rejects singular and near-singular pivots explicitly via [ComplexLaResult.Err].
 */
class ComplexLuDecomposition private constructor(
  val size: Int,
  private val lu: DoubleArray, // interleaved row-major size x size
  private val pivots: IntArray,
  private val pivotSign: Double,
  val matrixScale: Double,
) {
  /** Overflow-safe determinant decomposition `(ln|det(A)|, unitPhase)` so `det = exp(logAbs) * phase`. */
  fun logAbsDeterminant(): Pair<Double, Complex> {
    var logAbs = 0.0
    var phase = Complex(pivotSign, 0.0)
    for (i in 0 until size) {
      val idx = (i * size + i) shl 1
      val u = Complex(lu[idx], lu[idx + 1])
      val mag = u.abs()
      if (mag == 0.0) return Pair(Double.NEGATIVE_INFINITY, Complex.ZERO)
      logAbs += ln(mag)
      phase *= Complex(u.re / mag, u.im / mag)
    }
    return Pair(logAbs, phase)
  }

  /** Direct determinant `det(A)` (may overflow/underflow for very large orders; use [logAbsDeterminant]). */
  fun determinant(): Complex {
    var det = Complex(pivotSign, 0.0)
    for (i in 0 until size) {
      val idx = (i * size + i) shl 1
      det *= Complex(lu[idx], lu[idx + 1])
    }
    return det.canonicalizeZero()
  }

  /** Solves `A x = rhs`. */
  fun solve(rhs: Array<Complex>): ComplexLaResult<Array<Complex>> {
    if (rhs.size != size) {
      return ComplexLaResult.Err(
        ComplexLaFailure.DimensionMismatch("rhs length (${rhs.size}) must equal $size"),
      )
    }
    val x = Array(size) { i ->
      val v = rhs[pivots[i]]
      if (!v.isFinite) {
        return ComplexLaResult.Err(ComplexLaFailure.NonFiniteInput("Non-finite rhs entry at ${pivots[i]}"))
      }
      v
    }
    // Forward substitution L y = P b (unit diagonal)
    for (i in 0 until size) {
      var sr = x[i].re
      var si = x[i].im
      val rowOff = i * size
      for (j in 0 until i) {
        val idx = (rowOff + j) shl 1
        val lr = lu[idx]
        val li = lu[idx + 1]
        val y = x[j]
        sr -= lr * y.re - li * y.im
        si -= lr * y.im + li * y.re
      }
      x[i] = Complex(sr, si)
    }
    // Backward substitution U x = y
    for (i in size - 1 downTo 0) {
      var sr = x[i].re
      var si = x[i].im
      val rowOff = i * size
      for (j in i + 1 until size) {
        val idx = (rowOff + j) shl 1
        val ur = lu[idx]
        val ui = lu[idx + 1]
        val xj = x[j]
        sr -= ur * xj.re - ui * xj.im
        si -= ur * xj.im + ui * xj.re
      }
      val diagIdx = (rowOff + i) shl 1
      val diag = Complex(lu[diagIdx], lu[diagIdx + 1])
      val res = Complex(sr, si) / diag
      if (!res.isFinite) {
        return ComplexLaResult.Err(ComplexLaFailure.NonFiniteOutput("Solve overflowed at row $i"))
      }
      x[i] = res.canonicalizeZero()
    }
    return ComplexLaResult.Ok(x)
  }

  /** Solves `A X = B` for multiple right-hand side columns stored in [rhsMatrix]. */
  fun solveMultiple(rhsMatrix: ComplexMatrix): ComplexLaResult<ComplexMatrix> {
    if (rhsMatrix.rows != size) {
      return ComplexLaResult.Err(
        ComplexLaFailure.DimensionMismatch("rhs rows (${rhsMatrix.rows}) must equal $size"),
      )
    }
    val kCols = rhsMatrix.cols
    val out = DoubleArray((size * kCols) shl 1)
    for (c in 0 until kCols) {
      val col = rhsMatrix.copyColumn(c)
      val x = when (val r = solve(col)) {
        is ComplexLaResult.Ok -> r.value
        is ComplexLaResult.Err -> return r
      }
      for (r in 0 until size) {
        val oIdx = (r * kCols + c) shl 1
        out[oIdx] = x[r].re
        out[oIdx + 1] = x[r].im
      }
    }
    return ComplexLaResult.Ok(ComplexMatrix.fromOwnedInterleaved(size, kCols, out))
  }

  /** Computes the explicit inverse `A⁻¹`. */
  fun inverse(): ComplexLaResult<ComplexMatrix> = solveMultiple(ComplexMatrix.identity(size))

  companion object {
    /**
     * Factorizes square complex matrix [a] with partial pivoting.
     * Pivots satisfying `|pivot| <= relPivotTol * maxEntry` are rejected as singular.
     */
    fun factorize(
      a: ComplexMatrix,
      relPivotTol: Double = 64.0 * MathTolerances.MACHINE_EPSILON_DOUBLE,
    ): ComplexLaResult<ComplexLuDecomposition> {
      if (!a.isSquare) {
        return ComplexLaResult.Err(
          ComplexLaFailure.DimensionMismatch("Complex LU requires square matrix, got ${a.rows}x${a.cols}"),
        )
      }
      val n = a.rows
      val work = a.copyInterleavedData()
      val scale = a.normMax()
      val threshold = relPivotTol * scale
      val pivots = IntArray(n) { it }
      var sign = 1.0

      for (k in 0 until n) {
        var pivotRow = k
        var maxMag = 0.0
        for (r in k until n) {
          val idx = (r * n + k) shl 1
          val mag = hypot(work[idx], work[idx + 1])
          if (mag > maxMag) {
            maxMag = mag
            pivotRow = r
          }
        }
        if (maxMag == 0.0 || maxMag <= threshold) {
          return ComplexLaResult.Err(
            ComplexLaFailure.SingularMatrix(
              step = k,
              pivotAbs = maxMag,
              threshold = threshold,
              detail = "Zero or near-singular pivot at step $k (|p|=$maxMag <= $threshold)",
            ),
          )
        }
        if (pivotRow != k) {
          sign = -sign
          val tmpP = pivots[k]
          pivots[k] = pivots[pivotRow]
          pivots[pivotRow] = tmpP
          for (c in 0 until n) {
            val i1 = (k * n + c) shl 1
            val i2 = (pivotRow * n + c) shl 1
            val tr = work[i1]
            val ti = work[i1 + 1]
            work[i1] = work[i2]
            work[i1 + 1] = work[i2 + 1]
            work[i2] = tr
            work[i2 + 1] = ti
          }
        }

        val pIdx = (k * n + k) shl 1
        val pivot = Complex(work[pIdx], work[pIdx + 1])
        for (r in k + 1 until n) {
          val mIdx = (r * n + k) shl 1
          val mult = Complex(work[mIdx], work[mIdx + 1]) / pivot
          if (!mult.isFinite) {
            return ComplexLaResult.Err(ComplexLaFailure.NonFiniteOutput("LU multiplier overflow at ($r, $k)"))
          }
          work[mIdx] = mult.re
          work[mIdx + 1] = mult.im
          val mr = mult.re
          val mi = mult.im
          if (mr == 0.0 && mi == 0.0) continue
          for (c in k + 1 until n) {
            val kIdx = (k * n + c) shl 1
            val kr = work[kIdx]
            val ki = work[kIdx + 1]
            val rcIdx = (r * n + c) shl 1
            work[rcIdx] -= mr * kr - mi * ki
            work[rcIdx + 1] -= mr * ki + mi * kr
          }
        }
      }
      return ComplexLaResult.Ok(ComplexLuDecomposition(n, work, pivots, sign, scale))
    }
  }
}

/** Diagnostic status for [HermitianEigenSolver]. */
enum class HermitianEigenStatus {
  OK,
  DEGENERATE_EIGENVALUES,
}

/** Contiguous cluster of numerically degenerate eigenvalues of a Hermitian matrix. */
data class HermitianEigenCluster(
  val startIndex: Int,
  val endIndex: Int,
  val multiplicity: Int,
  val representative: Double,
)

/**
 * Eigendecomposition `H = V Λ V†` of an `n × n` Hermitian matrix.
 *
 * - [eigenvalues] are real and sorted ascending.
 * - Columns of [eigenvectors] are orthonormal complex eigenvectors with deterministic phase
 *   (largest-magnitude component rotated to the positive real axis).
 * - [maxResidual] is `max_k ‖H v_k - λ_k v_k‖₂ / max(1, ‖H‖_F)`.
 * - [orthogonalityError] is `‖V† V - I‖_F`.
 */
class HermitianEigenResult internal constructor(
  val size: Int,
  private val eigenvalues: DoubleArray,
  private val eigenvectors: ComplexMatrix,
  val clusters: List<HermitianEigenCluster>,
  val maxResidual: Double,
  val orthogonalityError: Double,
  val status: HermitianEigenStatus,
) {
  fun eigenvalueAt(index: Int): Double = eigenvalues[index]
  fun copyEigenvalues(): DoubleArray = eigenvalues.copyOf()
  fun copyEigenvectors(): ComplexMatrix =
    ComplexMatrix.fromOwnedInterleaved(size, size, eigenvectors.copyInterleavedData())
  fun copyEigenvector(index: Int): Array<Complex> = eigenvectors.copyColumn(index)
}

/**
 * Hermitian matrix eigensolver backed by the audited real [SymmetricEigenSolver] via the exact
 * `2n × 2n` real symmetric block embedding:
 *
 * ```
 * H = A + i B   ↦   M = [ A  -B ]   (symmetric 2n × 2n)
 *                       [ B   A ]
 * ```
 *
 * Every eigenvalue `λ` of `H` appears with doubled multiplicity in `M`. Degenerate eigenspaces
 * are extracted via **two-pass complex Gram–Schmidt reorthogonalization** (DGKS) to preserve
 * machine-precision unitarity `‖V† V - I‖_F ~ 1e-15`.
 *
 * Scope note: general **non-Hermitian** complex eigensystems are intentionally NOT implemented in EF-4.
 * Matrix order is limited by `SymmetricEigenSolver.DEFAULT_MAX_MATRIX_ORDER / 2` (= 128 by default).
 */
object HermitianEigenSolver {
  fun solve(
    matrix: ComplexMatrix,
    hermAbsTol: Double = 1e-12,
    hermRelTol: Double = 1e-12,
    clusterRelTol: Double = 1e-8,
    maxOrder: Int = SymmetricEigenSolver.DEFAULT_MAX_MATRIX_ORDER / 2,
  ): ComplexLaResult<HermitianEigenResult> {
    if (!matrix.isSquare) {
      return ComplexLaResult.Err(
        ComplexLaFailure.DimensionMismatch("Hermitian eigensolver requires square matrix, got ${matrix.rows}x${matrix.cols}"),
      )
    }
    val n = matrix.rows
    if (n > maxOrder) {
      return ComplexLaResult.Err(
        ComplexLaFailure.LimitExceeded("Order $n exceeds HermitianEigenSolver limit $maxOrder (2n real embedding)"),
      )
    }
    val scale = matrix.normMax()
    val hErr = matrix.hermitianError()
    val hTol = hermAbsTol + hermRelTol * scale
    if (hErr > hTol) {
      return ComplexLaResult.Err(ComplexLaFailure.NotHermitian(hErr, hTol))
    }

    // Build real symmetric 2n x 2n embedding using exact Hermitian part 0.5*(H + H†)
    val twoN = 2 * n
    val block = Array(twoN) { DoubleArray(twoN) }
    for (r in 0 until n) {
      val diag = matrix.reAt(r, r)
      block[r][r] = diag
      block[r + n][r + n] = diag
      for (c in r + 1 until n) {
        val ar = 0.5 * (matrix.reAt(r, c) + matrix.reAt(c, r))
        val bi = 0.5 * (matrix.imAt(r, c) - matrix.imAt(c, r))
        block[r][c] = ar
        block[c][r] = ar
        block[r + n][c + n] = ar
        block[c + n][r + n] = ar
        // Upper-right: -B, lower-left: +B
        block[r][c + n] = -bi
        block[c][r + n] = bi
        block[r + n][c] = bi
        block[c + n][r] = -bi
      }
    }
    val mReal = (DenseMatrix.fromRows(block) as LinearAlgebraResult.Ok).value
    val sym = when (val res = SymmetricEigenSolver.solve(mReal, SymmetricEigenConfig(maxMatrixOrder = max(twoN, SymmetricEigenSolver.DEFAULT_MAX_MATRIX_ORDER)))) {
      is EigenResult.Ok -> res.value
      is EigenResult.Err -> return ComplexLaResult.Err(
        ComplexLaFailure.EigenSolverError("SymmetricEigenSolver failed: ${res.failure}"),
      )
    }

    val realVals = sym.copyEigenvalues()
    val qMat = sym.copyEigenvectors()

    // Extract n orthonormal complex eigenvectors using paired-cluster complex Gram-Schmidt
    val chosenVecs = ArrayList<Array<Complex>>(n)
    val chosenVals = DoubleArray(n)

    var idx = 0
    while (idx < twoN && chosenVecs.size < n) {
      var end = idx
      while (end + 1 < twoN) {
        val s = max(1.0, max(abs(realVals[end]), abs(realVals[end + 1])))
        if (abs(realVals[end + 1] - realVals[end]) <= clusterRelTol * s) end++ else break
      }
      val clusterCount2m = end - idx + 1
      val targetCountM = minOf((clusterCount2m + 1) / 2, n - chosenVecs.size)

      // Candidates as complex vectors z_j = u_j + i v_j
      val candidates = ArrayList<Array<Complex>>(clusterCount2m)
      for (col in idx..end) {
        candidates.add(Array(n) { r -> Complex(qMat[r, col], qMat[r + n, col]) })
      }

      var extracted = 0
      val used = BooleanArray(candidates.size)
      while (extracted < targetCountM) {
        var bestIdx = -1
        var bestNorm = -1.0
        var bestVec: Array<Complex>? = null
        for (c in candidates.indices) {
          if (used[c]) continue
          val v = candidates[c].copyOf()
          // Two-pass complex Gram-Schmidt (DGKS) against ALL already-chosen eigenvectors
          repeat(2) {
            for (q in chosenVecs) {
              val proj = ComplexMatrixOps.innerProduct(q, v)
              for (r in 0 until n) {
                v[r] = Complex(
                  v[r].re - (proj.re * q[r].re - proj.im * q[r].im),
                  v[r].im - (proj.re * q[r].im + proj.im * q[r].re),
                )
              }
            }
          }
          val nrm = ComplexMatrixOps.stateNorm(v)
          if (nrm > bestNorm) {
            bestNorm = nrm
            bestIdx = c
            bestVec = v
          }
        }
        if (bestIdx < 0 || bestVec == null || bestNorm < 1e-12) break
        used[bestIdx] = true
        val unit = ComplexMatrixOps.normalizeState(bestVec)
        val phased = canonicalizePhase(unit)
        val outIdx = chosenVecs.size
        chosenVecs.add(phased)
        // Exact real Rayleigh quotient keeps eigenpair residual tight
        chosenVals[outIdx] = ComplexMatrixOps.expectationValue(phased, matrix).re
        extracted++
      }
      idx = end + 1
    }

    if (chosenVecs.size != n) {
      return ComplexLaResult.Err(
        ComplexLaFailure.EigenSolverError("Extracted ${chosenVecs.size} of $n Hermitian eigenvectors"),
      )
    }

    // Sort ascending by Rayleigh eigenvalue
    val order = (0 until n).sortedBy { chosenVals[it] }
    val sortedVals = DoubleArray(n) { k -> MathTolerances.canonicalizeZero(chosenVals[order[k]]) }
    val vData = DoubleArray((n * n) shl 1)
    for (c in 0 until n) {
      val vec = chosenVecs[order[c]]
      for (r in 0 until n) {
        val oIdx = (r * n + c) shl 1
        vData[oIdx] = MathTolerances.canonicalizeZero(vec[r].re)
        vData[oIdx + 1] = MathTolerances.canonicalizeZero(vec[r].im)
      }
    }
    val vMat = ComplexMatrix.fromOwnedInterleaved(n, n, vData)

    // Diagnostics: residuals, orthogonality, and degeneracy clusters
    val normF = max(1.0, matrix.normFrobenius())
    var maxRes = 0.0
    for (k in 0 until n) {
      val vk = vMat.copyColumn(k)
      val hvk = matrix.multiplyVector(vk)
      val lam = sortedVals[k]
      val resVec = Array(n) { r -> Complex(hvk[r].re - lam * vk[r].re, hvk[r].im - lam * vk[r].im) }
      maxRes = max(maxRes, ComplexMatrixOps.stateNorm(resVec) / normF)
    }
    val orthoErr = vMat.unitarityError()

    val clusters = mutableListOf<HermitianEigenCluster>()
    var cStart = 0
    while (cStart < n) {
      var cEnd = cStart
      while (cEnd + 1 < n) {
        val sc = max(1.0, max(abs(sortedVals[cEnd]), abs(sortedVals[cEnd + 1])))
        if (abs(sortedVals[cEnd + 1] - sortedVals[cEnd]) <= clusterRelTol * sc) cEnd++ else break
      }
      clusters.add(
        HermitianEigenCluster(
          startIndex = cStart,
          endIndex = cEnd,
          multiplicity = cEnd - cStart + 1,
          representative = sortedVals[cStart],
        ),
      )
      cStart = cEnd + 1
    }
    val status = if (clusters.any { it.multiplicity > 1 }) {
      HermitianEigenStatus.DEGENERATE_EIGENVALUES
    } else {
      HermitianEigenStatus.OK
    }
    return ComplexLaResult.Ok(
      HermitianEigenResult(n, sortedVals, vMat, clusters, maxRes, orthoErr, status),
    )
  }

  /** Rotates [v] so its largest-magnitude component is real and strictly non-negative. */
  private fun canonicalizePhase(v: Array<Complex>): Array<Complex> {
    var bestIdx = 0
    var bestMag = -1.0
    for (i in v.indices) {
      val m = v[i].abs()
      if (m > bestMag) {
        bestMag = m
        bestIdx = i
      }
    }
    if (bestMag == 0.0) return v
    val phase = Complex(v[bestIdx].re / bestMag, -v[bestIdx].im / bestMag)
    return Array(v.size) { i -> (v[i] * phase).canonicalizeZero() }
  }
}
