package com.example.physics.math

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Classifies a square-matrix determinant without collapsing underflowed nonzero determinants
 * into exact zero or silently overflowing to `±Infinity`.
 *
 * Note: When [Finite.value] lies below [MathTolerances.MIN_NORMAL_DOUBLE], IEEE-754 subnormal
 * representation loses significant bits; [Finite.logAbs] preserves full working precision.
 */
sealed interface DeterminantResult {
  data object Zero : DeterminantResult

  data class Finite(
    val value: Double,
    val sign: Int,
    val logAbs: Double,
  ) : DeterminantResult

  data class Underflow(
    val sign: Int,
    val logAbs: Double,
  ) : DeterminantResult

  data class Overflow(
    val sign: Int,
    val logAbs: Double,
  ) : DeterminantResult
}

internal fun classifyDeterminant(sign: Int, logAbs: Double): LinearAlgebraResult<DeterminantResult> {
  if (!logAbs.isFinite()) {
    return LinearAlgebraResult.Err(
      LinearAlgebraFailure.NonFiniteOutput("Log absolute determinant is not finite: $logAbs"),
    )
  }
  val normalizedSign = if (sign >= 0) 1 else -1
  if (logAbs > ErrorMetrics.LN_MAX_DOUBLE) {
    return LinearAlgebraResult.Ok(DeterminantResult.Overflow(normalizedSign, logAbs))
  }
  val mag = exp(logAbs)
  if (!mag.isFinite()) {
    return LinearAlgebraResult.Ok(DeterminantResult.Overflow(normalizedSign, logAbs))
  }
  if (mag == 0.0) {
    return LinearAlgebraResult.Ok(DeterminantResult.Underflow(normalizedSign, logAbs))
  }
  val signed = MathTolerances.canonicalizeZero(normalizedSign.toDouble() * mag)
  if (!signed.isFinite()) {
    return LinearAlgebraResult.Ok(DeterminantResult.Overflow(normalizedSign, logAbs))
  }
  return LinearAlgebraResult.Ok(DeterminantResult.Finite(signed, normalizedSign, logAbs))
}

/**
 * Direct triangular forward and backward substitution helpers using [NeumaierAccumulator].
 * Zero-allocation `*Into` methods reject aliasing (`rhs === out`) explicitly.
 */
object TriangularSolvers {
  /** Solves `L x = b` assuming unit diagonal (`L[i, i] = 1.0`, ignoring stored diagonal entries). */
  fun forwardSubstituteUnitLower(
    l: DenseMatrix,
    rhs: DoubleArray,
  ): LinearAlgebraResult<DoubleArray> {
    if (!l.isSquare) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("Triangular solve requires a square matrix, got ${l.rows}×${l.cols}"),
      )
    }
    if (rhs.size != l.rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs length (${rhs.size}) must match matrix size (${l.rows})"),
      )
    }
    val out = DoubleArray(l.rows)
    return when (val r = forwardSubstituteUnitLowerInto(l, rhs, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /** Zero-allocation unit lower-triangular solve `L x = b` written into [out]. */
  fun forwardSubstituteUnitLowerInto(
    l: DenseMatrix,
    rhs: DoubleArray,
    out: DoubleArray,
  ): LinearAlgebraResult<Unit> {
    if (rhs === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("rhs and out buffers must not alias"),
      )
    }
    if (!l.isSquare) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("Triangular solve requires a square matrix, got ${l.rows}×${l.cols}"),
      )
    }
    val n = l.rows
    if (rhs.size != n || out.size != n) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs (${rhs.size}) and out (${out.size}) lengths must equal $n"),
      )
    }
    validateFiniteVector(rhs, "rhs")?.let { return LinearAlgebraResult.Err(it) }
    for (i in 0 until n) {
      val acc = NeumaierAccumulator()
      if (!acc.add(rhs[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Forward substitution overflowed at row $i"),
        )
      }
      for (j in 0 until i) {
        if (!acc.add(-l.getUnchecked(i, j) * out[j])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Forward substitution overflowed at ($i, $j)"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Forward substitution overflowed at row $i"),
        )
      out[i] = MathTolerances.canonicalizeZero(total)
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Solves `L x = b` for a general lower-triangular matrix, failing on exact zero diagonal entries. */
  fun forwardSubstituteLower(
    l: DenseMatrix,
    rhs: DoubleArray,
  ): LinearAlgebraResult<DoubleArray> {
    if (!l.isSquare) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("Triangular solve requires a square matrix, got ${l.rows}×${l.cols}"),
      )
    }
    if (rhs.size != l.rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs length (${rhs.size}) must match matrix size (${l.rows})"),
      )
    }
    val out = DoubleArray(l.rows)
    return when (val r = forwardSubstituteLowerInto(l, rhs, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /** Zero-allocation lower-triangular solve `L x = b` written into [out]. */
  fun forwardSubstituteLowerInto(
    l: DenseMatrix,
    rhs: DoubleArray,
    out: DoubleArray,
  ): LinearAlgebraResult<Unit> {
    if (rhs === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("rhs and out buffers must not alias"),
      )
    }
    if (!l.isSquare) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("Triangular solve requires a square matrix, got ${l.rows}×${l.cols}"),
      )
    }
    val n = l.rows
    if (rhs.size != n || out.size != n) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs (${rhs.size}) and out (${out.size}) lengths must equal $n"),
      )
    }
    validateFiniteVector(rhs, "rhs")?.let { return LinearAlgebraResult.Err(it) }
    val scale = MatrixNorms.normMax(l)
    for (i in 0 until n) {
      val diag = l.getUnchecked(i, i)
      if (diag == 0.0) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.ExactZeroPivot(
            step = i,
            matrixScale = scale,
            detail = "Exact zero diagonal entry in lower-triangular matrix at row $i",
          ),
        )
      }
      val acc = NeumaierAccumulator()
      if (!acc.add(rhs[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Forward substitution overflowed at row $i"),
        )
      }
      for (j in 0 until i) {
        if (!acc.add(-l.getUnchecked(i, j) * out[j])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Forward substitution overflowed at ($i, $j)"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Forward substitution overflowed at row $i"),
        )
      val x = total / diag
      if (!x.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Forward substitution division overflowed at row $i"),
        )
      }
      out[i] = MathTolerances.canonicalizeZero(x)
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Solves `U x = b` for an upper-triangular matrix, failing on exact zero diagonal entries. */
  fun backSubstituteUpper(
    u: DenseMatrix,
    rhs: DoubleArray,
  ): LinearAlgebraResult<DoubleArray> {
    if (!u.isSquare) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("Triangular solve requires a square matrix, got ${u.rows}×${u.cols}"),
      )
    }
    if (rhs.size != u.rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs length (${rhs.size}) must match matrix size (${u.rows})"),
      )
    }
    val out = DoubleArray(u.rows)
    return when (val r = backSubstituteUpperInto(u, rhs, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /** Zero-allocation upper-triangular solve `U x = b` written into [out]. */
  fun backSubstituteUpperInto(
    u: DenseMatrix,
    rhs: DoubleArray,
    out: DoubleArray,
  ): LinearAlgebraResult<Unit> {
    if (rhs === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("rhs and out buffers must not alias"),
      )
    }
    if (!u.isSquare) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("Triangular solve requires a square matrix, got ${u.rows}×${u.cols}"),
      )
    }
    val n = u.rows
    if (rhs.size != n || out.size != n) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs (${rhs.size}) and out (${out.size}) lengths must equal $n"),
      )
    }
    validateFiniteVector(rhs, "rhs")?.let { return LinearAlgebraResult.Err(it) }
    val scale = MatrixNorms.normMax(u)
    for (i in n - 1 downTo 0) {
      val diag = u.getUnchecked(i, i)
      if (diag == 0.0) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.ExactZeroPivot(
            step = i,
            matrixScale = scale,
            detail = "Exact zero diagonal entry in upper-triangular matrix at row $i",
          ),
        )
      }
      val acc = NeumaierAccumulator()
      if (!acc.add(rhs[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Backward substitution overflowed at row $i"),
        )
      }
      for (j in i + 1 until n) {
        if (!acc.add(-u.getUnchecked(i, j) * out[j])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Backward substitution overflowed at ($i, $j)"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Backward substitution overflowed at row $i"),
        )
      val x = total / diag
      if (!x.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Backward substitution division overflowed at row $i"),
        )
      }
      out[i] = MathTolerances.canonicalizeZero(x)
    }
    return LinearAlgebraResult.Ok(Unit)
  }
}

/**
 * Partial-pivoting LU factorization `P A = L U` for a square real matrix.
 *
 * Internal backing arrays are private and never exposed; callers inspect `L`, `U`, and the row
 * permutation via defensive copies. Zero-pivot handling distinguishes strictly zero pivots
 * ([LinearAlgebraFailure.ExactZeroPivot]) from nonzero pivots rejected by a positive relative
 * threshold ([LinearAlgebraFailure.NearSingularPivot]).
 */
class LuDecomposition private constructor(
  val size: Int,
  val swapParity: Int,
  val determinantSign: Int,
  internal val sourceNorm1: Double?,
  internal val sourceNormInf: Double?,
  private val factors: DoubleArray,
  private val rowPerm: IntArray,
) {
  /** Returns a defensive copy of the row permutation vector `p` where `(P A)[i, *] = A[p[i], *]`. */
  fun copyPermutation(): IntArray = rowPerm.copyOf()

  /** Returns a defensive copy of the unit lower-triangular factor `L`. */
  fun copyL(): DenseMatrix {
    val l = DoubleArray(size * size)
    for (r in 0 until size) {
      l[r * size + r] = 1.0
      for (c in 0 until r) {
        l[r * size + c] = factors[r * size + c]
      }
    }
    return DenseMatrix.fromOwnedRowMajor(size, size, l)
  }

  /** Returns a defensive copy of the upper-triangular factor `U`. */
  fun copyU(): DenseMatrix {
    val u = DoubleArray(size * size)
    for (r in 0 until size) {
      for (c in r until size) {
        u[r * size + c] = factors[r * size + c]
      }
    }
    return DenseMatrix.fromOwnedRowMajor(size, size, u)
  }

  /** Computes `ln|det(A)| = Σ ln|U[i, i]|` via compensated summation. */
  fun logAbsDeterminant(): LinearAlgebraResult<Double> {
    val acc = NeumaierAccumulator()
    for (i in 0 until size) {
      val diagAbs = abs(factors[i * size + i])
      if (diagAbs == 0.0) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.ExactZeroPivot(
            step = i,
            matrixScale = 0.0,
            detail = "Cannot compute log|det| of a matrix with zero diagonal pivot at step $i",
          ),
        )
      }
      val term = ln(diagAbs)
      if (!acc.add(term)) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Log absolute determinant overflowed at index $i"),
        )
      }
    }
    val total = acc.resultOrNull()
      ?: return LinearAlgebraResult.Err(
        LinearAlgebraFailure.NonFiniteOutput("Log absolute determinant summation overflowed"),
      )
    return LinearAlgebraResult.Ok(MathTolerances.canonicalizeZero(total))
  }

  /** Classifies `det(A)` as [DeterminantResult.Zero], [Finite], [Underflow], or [Overflow]. */
  fun determinant(): LinearAlgebraResult<DeterminantResult> {
    for (i in 0 until size) {
      if (factors[i * size + i] == 0.0) {
        return LinearAlgebraResult.Ok(DeterminantResult.Zero)
      }
    }
    val logAbs = when (val r = logAbsDeterminant()) {
      is LinearAlgebraResult.Err -> return r
      is LinearAlgebraResult.Ok -> r.value
    }
    return classifyDeterminant(determinantSign, logAbs)
  }

  /** Solves `A x = b` using this cached factorization. */
  fun solve(rhs: DoubleArray): LinearAlgebraResult<DoubleArray> {
    if (rhs.size != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs length (${rhs.size}) must match matrix size ($size)"),
      )
    }
    val out = DoubleArray(size)
    return when (val r = solveInto(rhs, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /**
   * Zero-allocation solve `A x = b` written into [out].
   * Rejects buffer aliasing (`rhs === out`) explicitly.
   */
  fun solveInto(rhs: DoubleArray, out: DoubleArray): LinearAlgebraResult<Unit> {
    if (rhs === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("rhs and out buffers must not alias"),
      )
    }
    if (rhs.size != size || out.size != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs (${rhs.size}) and out (${out.size}) lengths must equal $size"),
      )
    }
    validateFiniteVector(rhs, "rhs")?.let { return LinearAlgebraResult.Err(it) }

    // Forward substitution: L z = P b
    for (i in 0 until size) {
      val acc = NeumaierAccumulator()
      if (!acc.add(rhs[rowPerm[i]])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("LU forward substitution overflowed at row $i"),
        )
      }
      val rowOff = i * size
      for (j in 0 until i) {
        if (!acc.add(-factors[rowOff + j] * out[j])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("LU forward substitution overflowed at ($i, $j)"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("LU forward substitution overflowed at row $i"),
        )
      out[i] = MathTolerances.canonicalizeZero(total)
    }

    // Backward substitution: U x = z
    for (i in size - 1 downTo 0) {
      val rowOff = i * size
      val diag = factors[rowOff + i]
      if (diag == 0.0) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.ExactZeroPivot(
            step = i,
            matrixScale = 0.0,
            detail = "Exact zero pivot encountered in U at step $i",
          ),
        )
      }
      val acc = NeumaierAccumulator()
      if (!acc.add(out[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("LU backward substitution overflowed at row $i"),
        )
      }
      for (j in i + 1 until size) {
        if (!acc.add(-factors[rowOff + j] * out[j])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("LU backward substitution overflowed at ($i, $j)"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("LU backward substitution overflowed at row $i"),
        )
      val xi = total / diag
      if (!xi.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("LU backward substitution division overflowed at row $i"),
        )
      }
      out[i] = MathTolerances.canonicalizeZero(xi)
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Solves `Aᵀ x = b` via `Uᵀ z = b`, `Lᵀ y = z`, `x = Pᵀ y`. */
  fun solveTranspose(rhs: DoubleArray): LinearAlgebraResult<DoubleArray> {
    if (rhs.size != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs length (${rhs.size}) must match matrix size ($size)"),
      )
    }
    val out = DoubleArray(size)
    return when (val r = solveTransposeInto(rhs, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /**
   * Zero-allocation transpose solve `Aᵀ x = b` written into [out].
   * Rejects buffer aliasing (`rhs === out`) explicitly.
   */
  fun solveTransposeInto(rhs: DoubleArray, out: DoubleArray): LinearAlgebraResult<Unit> {
    if (rhs === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("rhs and out buffers must not alias"),
      )
    }
    if (rhs.size != size || out.size != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs (${rhs.size}) and out (${out.size}) lengths must equal $size"),
      )
    }
    validateFiniteVector(rhs, "rhs")?.let { return LinearAlgebraResult.Err(it) }

    val y = DoubleArray(size)
    // Forward substitution: Uᵀ z = b (stored temporarily in y)
    for (i in 0 until size) {
      val diag = factors[i * size + i]
      if (diag == 0.0) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.ExactZeroPivot(
            step = i,
            matrixScale = 0.0,
            detail = "Exact zero pivot encountered in Uᵀ at step $i",
          ),
        )
      }
      val acc = NeumaierAccumulator()
      if (!acc.add(rhs[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("LU transpose forward substitution overflowed at row $i"),
        )
      }
      for (j in 0 until i) {
        if (!acc.add(-factors[j * size + i] * y[j])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("LU transpose forward substitution overflowed at ($i, $j)"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("LU transpose forward substitution overflowed at row $i"),
        )
      val zi = total / diag
      if (!zi.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("LU transpose division overflowed at row $i"),
        )
      }
      y[i] = MathTolerances.canonicalizeZero(zi)
    }

    // Backward substitution: Lᵀ y = z
    for (i in size - 1 downTo 0) {
      val acc = NeumaierAccumulator()
      if (!acc.add(y[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("LU transpose backward substitution overflowed at row $i"),
        )
      }
      for (j in i + 1 until size) {
        if (!acc.add(-factors[j * size + i] * y[j])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("LU transpose backward substitution overflowed at ($i, $j)"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("LU transpose backward substitution overflowed at row $i"),
        )
      y[i] = MathTolerances.canonicalizeZero(total)
    }

    // Apply Pᵀ: y[k] = (P x)[k] = x[rowPerm[k]]
    for (k in 0 until size) {
      out[rowPerm[k]] = y[k]
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Solves `A X = B` for multiple right-hand sides stored as columns of [rhsMatrix]. */
  fun solveMultiple(rhsMatrix: DenseMatrix): LinearAlgebraResult<DenseMatrix> {
    if (rhsMatrix.rows != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "rhsMatrix rows (${rhsMatrix.rows}) must match matrix size ($size)",
        ),
      )
    }
    val k = rhsMatrix.cols
    val count = when (val s = safeElementCount(size, k)) {
      is LinearAlgebraResult.Err -> return s
      is LinearAlgebraResult.Ok -> s.value
    }
    val xData = DoubleArray(count)
    val bCol = DoubleArray(size)
    val xCol = DoubleArray(size)
    for (c in 0 until k) {
      for (r in 0 until size) bCol[r] = rhsMatrix.getUnchecked(r, c)
      when (val res = solveInto(bCol, xCol)) {
        is LinearAlgebraResult.Err -> return res
        is LinearAlgebraResult.Ok -> Unit
      }
      for (r in 0 until size) xData[r * k + c] = xCol[r]
    }
    return LinearAlgebraResult.Ok(DenseMatrix.fromOwnedRowMajor(size, k, xData))
  }

  /**
   * Computes `A⁻¹` explicitly by solving `A X = I`. Prefer [solve] / [solveMultiple] whenever an
   * explicit inverse is not mathematically required.
   */
  fun inverse(): LinearAlgebraResult<DenseMatrix> {
    val count = when (val s = safeElementCount(size, size)) {
      is LinearAlgebraResult.Err -> return s
      is LinearAlgebraResult.Ok -> s.value
    }
    val invData = DoubleArray(count)
    val e = DoubleArray(size)
    val col = DoubleArray(size)
    for (j in 0 until size) {
      if (j > 0) e[j - 1] = 0.0
      e[j] = 1.0
      when (val res = solveInto(e, col)) {
        is LinearAlgebraResult.Err -> return res
        is LinearAlgebraResult.Ok -> Unit
      }
      for (i in 0 until size) {
        invData[i * size + j] = col[i]
      }
    }
    return LinearAlgebraResult.Ok(DenseMatrix.fromOwnedRowMajor(size, size, invData))
  }

  companion object {
    /** Default relative pivot tolerance `n * ε_double`. */
    fun defaultPivotTolerance(n: Int): Double = n.toDouble() * MathTolerances.MACHINE_EPSILON_DOUBLE

    /**
     * Factors a square matrix `A` as `P A = L U` with partial pivoting and strict `>` tie-breaking
     * (smallest row index wins ties).
     *
     * Setting [pivotTol] to `0.0` switches to exact-zero-only mode, permitting well-conditioned
     * or extreme-scale diagonal systems such as `diag(1e200, 1e-200)` to factor without threshold
     * rejection.
     */
    fun factorize(
      a: DenseMatrix,
      pivotTol: Double = defaultPivotTolerance(a.rows),
    ): LinearAlgebraResult<LuDecomposition> {
      if (!a.isSquare) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.DimensionMismatch("LU factorization requires a square matrix, got ${a.rows}×${a.cols}"),
        )
      }
      validateNonNegativeTolerance(pivotTol, "pivotTol")?.let { return LinearAlgebraResult.Err(it) }

      val n = a.rows
      val matrixScale = MatrixNorms.normMax(a)
      if (matrixScale == 0.0) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.ExactZeroPivot(
            step = 0,
            matrixScale = 0.0,
            detail = "Cannot factorize zero matrix: exact zero pivot at step 0",
          ),
        )
      }
      val threshold = pivotTol * matrixScale
      if (!threshold.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("LU pivot threshold overflowed for matrixScale=$matrixScale"),
        )
      }

      val lu = a.copyData()
      val perm = IntArray(n) { it }
      var parity = 1

      for (k in 0 until n) {
        var pivotRow = k
        var pivotAbs = abs(lu[k * n + k])
        for (i in k + 1 until n) {
          val candidate = abs(lu[i * n + k])
          if (candidate > pivotAbs) {
            pivotAbs = candidate
            pivotRow = i
          }
        }
        if (pivotAbs == 0.0) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.ExactZeroPivot(
              step = k,
              matrixScale = matrixScale,
              detail = "Exact zero pivot encountered during LU factorization at step $k",
            ),
          )
        }
        if (pivotTol > 0.0 && pivotAbs <= threshold) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NearSingularPivot(
              step = k,
              pivotMagnitude = pivotAbs,
              matrixScale = matrixScale,
              threshold = threshold,
              relativeTolerance = pivotTol,
              detail = "Pivot magnitude $pivotAbs <= threshold $threshold at LU step $k",
            ),
          )
        }

        if (pivotRow != k) {
          val tmpP = perm[k]
          perm[k] = perm[pivotRow]
          perm[pivotRow] = tmpP
          parity = -parity
          val offK = k * n
          val offR = pivotRow * n
          for (j in 0 until n) {
            val tmp = lu[offK + j]
            lu[offK + j] = lu[offR + j]
            lu[offR + j] = tmp
          }
        }

        val offK = k * n
        val pivotVal = lu[offK + k]
        for (i in k + 1 until n) {
          val offI = i * n
          val multiplier = lu[offI + k] / pivotVal
          if (!multiplier.isFinite()) {
            return LinearAlgebraResult.Err(
              LinearAlgebraFailure.NonFiniteOutput("LU multiplier overflowed at ($i, $k)"),
            )
          }
          lu[offI + k] = MathTolerances.canonicalizeZero(multiplier)
          for (j in k + 1 until n) {
            val updated = lu[offI + j] - multiplier * lu[offK + j]
            if (!updated.isFinite()) {
              return LinearAlgebraResult.Err(
                LinearAlgebraFailure.NonFiniteOutput("LU elimination overflowed at ($i, $j)"),
              )
            }
            lu[offI + j] = MathTolerances.canonicalizeZero(updated)
          }
        }
      }

      var detSign = parity
      for (i in 0 until n) {
        if (lu[i * n + i] < 0.0) detSign = -detSign
      }

      val srcNorm1 = (MatrixNorms.norm1(a) as? LinearAlgebraResult.Ok)?.value
      val srcNormInf = (MatrixNorms.normInf(a) as? LinearAlgebraResult.Ok)?.value

      return LinearAlgebraResult.Ok(
        LuDecomposition(
          size = n,
          swapParity = parity,
          determinantSign = detSign,
          sourceNorm1 = srcNorm1,
          sourceNormInf = srcNormInf,
          factors = lu,
          rowPerm = perm,
        ),
      )
    }

    /**
     * Convenience determinant routine running exact-zero-only LU (`pivotTol = 0.0`) so
     * [LinearAlgebraFailure.ExactZeroPivot] maps cleanly to [DeterminantResult.Zero] while
     * extreme-scale finite determinants are still classified accurately.
     */
    fun determinant(a: DenseMatrix): LinearAlgebraResult<DeterminantResult> {
      if (!a.isSquare) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.DimensionMismatch("determinant requires a square matrix, got ${a.rows}×${a.cols}"),
        )
      }
      return when (val fac = factorize(a, pivotTol = 0.0)) {
        is LinearAlgebraResult.Ok -> fac.value.determinant()
        is LinearAlgebraResult.Err -> when (fac.failure) {
          is LinearAlgebraFailure.ExactZeroPivot -> LinearAlgebraResult.Ok(DeterminantResult.Zero)
          else -> fac
        }
      }
    }
  }
}

/**
 * Column-pivoted Householder QR factorization `A P = Q R` for tall or square matrices (`rows >= cols`).
 *
 * Uses unit-normalized reflector vectors (`‖w‖₂ = 1.0`, fixed `β = 2.0`) scaled by the active
 * slice's maximum magnitude to avoid squaring overflow/underflow. Column norms are recomputed
 * directly at every step (no cancellation-prone norm downdating) with strict `>` tie-breaking.
 *
 * [numericalRank] is a tolerance-based estimate (`|R[k, k]| > rankTol * max_j |R[j, j]|`,
 * stopping at the first violation), not a certified algebraic rank.
 */
class QrDecomposition private constructor(
  val rows: Int,
  val cols: Int,
  val numericalRank: Int,
  val rankThreshold: Double,
  private val reflectors: Array<DoubleArray?>,
  private val thinR: DoubleArray,
  private val colPerm: IntArray,
) {
  /** Returns a defensive copy of the column permutation `p` where `(A P)[*, j] = A[*, p[j]]`. */
  fun copyColumnPermutation(): IntArray = colPerm.copyOf()

  /** Returns a defensive copy of the `cols × cols` upper-triangular thin factor `R`. */
  fun copyThinR(): DenseMatrix = DenseMatrix.fromOwnedRowMajor(cols, cols, thinR.copyOf())

  /** Materializes the `rows × cols` thin orthonormal factor `Q`. */
  fun buildThinQ(): LinearAlgebraResult<DenseMatrix> {
    val count = when (val s = safeElementCount(rows, cols)) {
      is LinearAlgebraResult.Err -> return s
      is LinearAlgebraResult.Ok -> s.value
    }
    val qData = DoubleArray(count)
    val colVec = DoubleArray(rows)
    for (j in 0 until cols) {
      colVec.fill(0.0)
      colVec[j] = 1.0
      for (k in cols - 1 downTo 0) {
        val w = reflectors[k] ?: continue
        when (val res = applyHouseholderInPlace(w, colVec, k)) {
          is LinearAlgebraResult.Err -> return res
          is LinearAlgebraResult.Ok -> Unit
        }
      }
      for (r in 0 until rows) {
        qData[r * cols + j] = colVec[r]
      }
    }
    return LinearAlgebraResult.Ok(DenseMatrix.fromOwnedRowMajor(rows, cols, qData))
  }

  /** Applies `Qᵀ rhs` using the implicit Householder reflector chain (returning length `rows`). */
  fun applyQTranspose(rhs: DoubleArray): LinearAlgebraResult<DoubleArray> {
    if (rhs.size != rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs length (${rhs.size}) must match rows ($rows)"),
      )
    }
    val out = DoubleArray(rows)
    return when (val r = applyQTransposeInto(rhs, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /**
   * Zero-allocation application of `Qᵀ rhs` written into [out] (length `rows`).
   * Rejects buffer aliasing (`rhs === out`) explicitly.
   */
  fun applyQTransposeInto(rhs: DoubleArray, out: DoubleArray): LinearAlgebraResult<Unit> {
    if (rhs === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("rhs and out buffers must not alias"),
      )
    }
    if (rhs.size != rows || out.size != rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs (${rhs.size}) and out (${out.size}) lengths must equal rows ($rows)"),
      )
    }
    validateFiniteVector(rhs, "rhs")?.let { return LinearAlgebraResult.Err(it) }
    for (i in 0 until rows) out[i] = MathTolerances.canonicalizeZero(rhs[i])
    for (k in 0 until cols) {
      val w = reflectors[k] ?: continue
      when (val res = applyHouseholderInPlace(w, out, k)) {
        is LinearAlgebraResult.Err -> return res
        is LinearAlgebraResult.Ok -> Unit
      }
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /**
   * Solves the full-rank linear least-squares problem `min ‖A x - b‖₂`.
   * Rejects numerically rank-deficient factorizations with [LinearAlgebraFailure.RankDeficient].
   */
  fun solveLeastSquares(rhs: DoubleArray): LinearAlgebraResult<DoubleArray> {
    if (numericalRank < cols) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.RankDeficient(
          numericalRank = numericalRank,
          expectedRank = cols,
          threshold = rankThreshold,
          detail = "Matrix is numerically rank-deficient (rank $numericalRank < cols $cols)",
        ),
      )
    }
    return solveWithRank(rhs, cols)
  }

  /**
   * Solves multiple full-rank least-squares right-hand sides stored as columns of [rhsMatrix].
   */
  fun solveLeastSquaresMultiple(rhsMatrix: DenseMatrix): LinearAlgebraResult<DenseMatrix> {
    if (rhsMatrix.rows != rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "rhsMatrix rows (${rhsMatrix.rows}) must match matrix rows ($rows)",
        ),
      )
    }
    if (numericalRank < cols) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.RankDeficient(
          numericalRank = numericalRank,
          expectedRank = cols,
          threshold = rankThreshold,
          detail = "Matrix is numerically rank-deficient (rank $numericalRank < cols $cols)",
        ),
      )
    }
    val k = rhsMatrix.cols
    val count = when (val s = safeElementCount(cols, k)) {
      is LinearAlgebraResult.Err -> return s
      is LinearAlgebraResult.Ok -> s.value
    }
    val xData = DoubleArray(count)
    val bCol = DoubleArray(rows)
    for (c in 0 until k) {
      for (r in 0 until rows) bCol[r] = rhsMatrix.getUnchecked(r, c)
      val xCol = when (val res = solveWithRank(bCol, cols)) {
        is LinearAlgebraResult.Err -> return res
        is LinearAlgebraResult.Ok -> res.value
      }
      for (r in 0 until cols) xData[r * k + c] = xCol[r]
    }
    return LinearAlgebraResult.Ok(DenseMatrix.fromOwnedRowMajor(cols, k, xData))
  }

  /**
   * Computes a **basic** least-squares solution for possibly rank-deficient matrices by setting
   * the trailing `cols - numericalRank` permuted unknowns to `0.0` and back-substituting the
   * leading `numericalRank × numericalRank` block of `R`.
   *
   * This returns a *basic* solution (at most [numericalRank] nonzeros), **not** the minimum-norm
   * Moore–Penrose pseudoinverse solution.
   */
  fun solveBasicLeastSquares(rhs: DoubleArray): LinearAlgebraResult<DoubleArray> =
    solveWithRank(rhs, numericalRank)

  private fun solveWithRank(rhs: DoubleArray, activeRank: Int): LinearAlgebraResult<DoubleArray> {
    val qtB = when (val res = applyQTranspose(rhs)) {
      is LinearAlgebraResult.Err -> return res
      is LinearAlgebraResult.Ok -> res.value
    }
    val y = DoubleArray(cols)
    for (i in activeRank - 1 downTo 0) {
      val diag = thinR[i * cols + i]
      if (diag == 0.0) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.ExactZeroPivot(
            step = i,
            matrixScale = 0.0,
            detail = "Exact zero diagonal entry in R at index $i",
          ),
        )
      }
      val acc = NeumaierAccumulator()
      if (!acc.add(qtB[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("QR back substitution overflowed at row $i"),
        )
      }
      for (j in i + 1 until activeRank) {
        if (!acc.add(-thinR[i * cols + j] * y[j])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("QR back substitution overflowed at ($i, $j)"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("QR back substitution overflowed at row $i"),
        )
      val yi = total / diag
      if (!yi.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("QR back substitution division overflowed at row $i"),
        )
      }
      y[i] = MathTolerances.canonicalizeZero(yi)
    }
    val x = DoubleArray(cols)
    for (j in 0 until cols) {
      x[colPerm[j]] = y[j]
    }
    return LinearAlgebraResult.Ok(x)
  }

  companion object {
    internal data class HouseholderReflector(
      val unitVector: DoubleArray,
      val diagonal: Double,
    )

    /** Default relative rank tolerance `max(rows, cols) * ε_double`. */
    fun defaultRankTolerance(rows: Int, cols: Int): Double =
      max(rows, cols).toDouble() * MathTolerances.MACHINE_EPSILON_DOUBLE

    /**
     * Constructs a unit-normalized Householder reflector `H = I - 2 w wᵀ` mapping [slice] to
     * `[diagonal, 0, ..., 0]ᵀ`. Returns `Ok(null)` when the tail is identically zero.
     */
    internal fun buildHouseholderReflector(
      slice: DoubleArray,
    ): LinearAlgebraResult<HouseholderReflector?> {
      if (slice.isEmpty()) return LinearAlgebraResult.Ok(null)
      var scale = 0.0
      var tailMax = 0.0
      for (i in slice.indices) {
        val av = abs(slice[i])
        if (av > scale) scale = av
        if (i >= 1 && av > tailMax) tailMax = av
      }
      if (scale == 0.0 || tailMax == 0.0) {
        return LinearAlgebraResult.Ok(null)
      }

      val xs = DoubleArray(slice.size) { i -> slice[i] / scale }
      val sqAcc = NeumaierAccumulator()
      for (i in xs.indices) {
        if (!sqAcc.add(xs[i] * xs[i])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Householder norm scaling overflowed"),
          )
        }
      }
      val sumSq = sqAcc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Householder norm scaling overflowed"),
        )
      val alphaScaled = sqrt(sumSq)
      val sigma = if (xs[0] >= 0.0) alphaScaled else -alphaScaled
      val diag = -sigma * scale
      if (!diag.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Householder diagonal overflowed Double.MAX_VALUE"),
        )
      }

      val u = xs
      u[0] = xs[0] + sigma
      val uSqAcc = NeumaierAccumulator()
      for (i in u.indices) {
        if (!uSqAcc.add(u[i] * u[i])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Householder reflector vector norm overflowed"),
          )
        }
      }
      val uSumSq = uSqAcc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Householder reflector vector norm overflowed"),
        )
      val uNorm = sqrt(uSumSq)
      if (uNorm == 0.0 || !uNorm.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Householder reflector normalization failed"),
        )
      }
      val w = DoubleArray(u.size) { i -> MathTolerances.canonicalizeZero(u[i] / uNorm) }
      return LinearAlgebraResult.Ok(
        HouseholderReflector(
          unitVector = w,
          diagonal = MathTolerances.canonicalizeZero(diag),
        ),
      )
    }

    /** Applies `H y = (I - 2 w wᵀ) y` in place on `y[offset until offset + w.size]`. */
    internal fun applyHouseholderInPlace(
      w: DoubleArray,
      y: DoubleArray,
      offset: Int,
    ): LinearAlgebraResult<Unit> {
      var yScale = 0.0
      for (j in w.indices) {
        val av = abs(y[offset + j])
        if (av > yScale) yScale = av
      }
      if (yScale == 0.0) return LinearAlgebraResult.Ok(Unit)

      val dotAcc = NeumaierAccumulator()
      for (j in w.indices) {
        val ys = y[offset + j] / yScale
        if (!dotAcc.add(w[j] * ys)) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Householder application dot product overflowed"),
          )
        }
      }
      val dotScaled = dotAcc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Householder application dot product overflowed"),
        )
      val twoDot = 2.0 * dotScaled
      for (j in w.indices) {
        val ys = y[offset + j] / yScale
        val updated = yScale * (ys - twoDot * w[j])
        if (!updated.isFinite()) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Householder application overflowed at offset ${offset + j}"),
          )
        }
        y[offset + j] = MathTolerances.canonicalizeZero(updated)
      }
      return LinearAlgebraResult.Ok(Unit)
    }

    /** Computes `max_{i >= startRow} |col|` scaled safely against overflow and underflow. */
    private fun scaledTrailingColumnNorm(
      work: DoubleArray,
      rows: Int,
      cols: Int,
      col: Int,
      startRow: Int,
    ): LinearAlgebraResult<Double> {
      var maxAbs = 0.0
      for (r in startRow until rows) {
        val av = abs(work[r * cols + col])
        if (av > maxAbs) maxAbs = av
      }
      if (maxAbs == 0.0) return LinearAlgebraResult.Ok(0.0)
      val acc = NeumaierAccumulator()
      for (r in startRow until rows) {
        val s = work[r * cols + col] / maxAbs
        if (!acc.add(s * s)) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Column norm scaling overflowed at col $col"),
          )
        }
      }
      val sumSq = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Column norm scaling overflowed at col $col"),
        )
      val norm = maxAbs * sqrt(sumSq)
      if (!norm.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Trailing column norm overflowed at col $col"),
        )
      }
      return LinearAlgebraResult.Ok(norm)
    }

    /**
     * Factors `A` (`rows >= cols`) as `A P = Q R` using column-pivoted unit-normalized Householder
     * reflections.
     */
    fun factorize(
      a: DenseMatrix,
      rankTol: Double = defaultRankTolerance(a.rows, a.cols),
    ): LinearAlgebraResult<QrDecomposition> {
      if (a.rows < a.cols) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.InvalidInput(
            "QR factorization requires rows >= cols, got ${a.rows}×${a.cols}",
          ),
        )
      }
      validateNonNegativeTolerance(rankTol, "rankTol")?.let { return LinearAlgebraResult.Err(it) }

      val m = a.rows
      val n = a.cols
      val work = a.copyData()
      val perm = IntArray(n) { it }
      val reflectors = arrayOfNulls<DoubleArray>(n)
      val colSlice = DoubleArray(m)

      for (k in 0 until n) {
        // Recompute exact scaled trailing column 2-norms (no downdating).
        var pivotCol = k
        var bestNorm = -1.0
        for (j in k until n) {
          val norm = when (val res = scaledTrailingColumnNorm(work, m, n, j, k)) {
            is LinearAlgebraResult.Err -> return res
            is LinearAlgebraResult.Ok -> res.value
          }
          if (norm > bestNorm) {
            bestNorm = norm
            pivotCol = j
          }
        }
        if (pivotCol != k) {
          val tmpP = perm[k]
          perm[k] = perm[pivotCol]
          perm[pivotCol] = tmpP
          for (r in 0 until m) {
            val rowOff = r * n
            val tmp = work[rowOff + k]
            work[rowOff + k] = work[rowOff + pivotCol]
            work[rowOff + pivotCol] = tmp
          }
        }

        val activeLen = m - k
        val slice = DoubleArray(activeLen) { idx -> work[(k + idx) * n + k] }
        val reflector = when (val res = buildHouseholderReflector(slice)) {
          is LinearAlgebraResult.Err -> return res
          is LinearAlgebraResult.Ok -> res.value
        } ?: continue

        reflectors[k] = reflector.unitVector
        work[k * n + k] = reflector.diagonal
        for (r in k + 1 until m) {
          work[r * n + k] = 0.0
        }

        // Apply reflector H_k to trailing columns j = k+1 .. n-1.
        for (j in k + 1 until n) {
          for (r in k until m) colSlice[r] = work[r * n + j]
          when (val res = applyHouseholderInPlace(reflector.unitVector, colSlice, k)) {
            is LinearAlgebraResult.Err -> return res
            is LinearAlgebraResult.Ok -> Unit
          }
          for (r in k until m) work[r * n + j] = colSlice[r]
        }
      }

      val thinR = DoubleArray(n * n)
      var maxDiag = 0.0
      for (r in 0 until n) {
        for (c in r until n) {
          val v = MathTolerances.canonicalizeZero(work[r * n + c])
          thinR[r * n + c] = v
          if (r == c && abs(v) > maxDiag) maxDiag = abs(v)
        }
      }
      val threshold = rankTol * maxDiag
      if (!threshold.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("QR rank threshold overflowed for maxDiag=$maxDiag"),
        )
      }
      var rank = 0
      if (maxDiag > 0.0) {
        for (k in 0 until n) {
          if (abs(thinR[k * n + k]) > threshold) {
            rank++
          } else {
            break
          }
        }
      }

      return LinearAlgebraResult.Ok(
        QrDecomposition(
          rows = m,
          cols = n,
          numericalRank = rank,
          rankThreshold = MathTolerances.canonicalizeZero(threshold),
          reflectors = reflectors,
          thinR = thinR,
          colPerm = perm,
        ),
      )
    }
  }
}

/**
 * Cholesky factorization `A = L Lᵀ` for real symmetric positive-definite matrices.
 *
 * Non-positive pivots are rejected strictly via [LinearAlgebraFailure.NotPositiveDefinite]
 * (never silently clamped or perturbed).
 */
class CholeskyDecomposition private constructor(
  val size: Int,
  private val lower: DoubleArray,
) {
  /** Returns a defensive copy of the lower-triangular factor `L`. */
  fun copyL(): DenseMatrix = DenseMatrix.fromOwnedRowMajor(size, size, lower.copyOf())

  /** Computes `ln(det(A)) = 2 * Σ ln(L[i, i])` via compensated summation. */
  fun logAbsDeterminant(): LinearAlgebraResult<Double> {
    val acc = NeumaierAccumulator()
    for (i in 0 until size) {
      val diag = lower[i * size + i]
      if (diag <= 0.0) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NotPositiveDefinite(
            index = i,
            pivotValue = diag,
            threshold = 0.0,
            detail = "Non-positive Cholesky diagonal at index $i",
          ),
        )
      }
      if (!acc.add(ln(diag))) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Cholesky log-determinant overflowed at index $i"),
        )
      }
    }
    val half = acc.resultOrNull()
      ?: return LinearAlgebraResult.Err(
        LinearAlgebraFailure.NonFiniteOutput("Cholesky log-determinant summation overflowed"),
      )
    val total = 2.0 * half
    if (!total.isFinite()) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.NonFiniteOutput("Cholesky log-determinant overflowed"),
      )
    }
    return LinearAlgebraResult.Ok(MathTolerances.canonicalizeZero(total))
  }

  /** Classifies `det(A) > 0` as [DeterminantResult.Finite], [Underflow], or [Overflow]. */
  fun determinant(): LinearAlgebraResult<DeterminantResult> {
    val logAbs = when (val r = logAbsDeterminant()) {
      is LinearAlgebraResult.Err -> return r
      is LinearAlgebraResult.Ok -> r.value
    }
    return classifyDeterminant(sign = 1, logAbs = logAbs)
  }

  /** Solves `A x = b` via `L z = b` followed by `Lᵀ x = z`. */
  fun solve(rhs: DoubleArray): LinearAlgebraResult<DoubleArray> {
    if (rhs.size != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs length (${rhs.size}) must match matrix size ($size)"),
      )
    }
    val out = DoubleArray(size)
    return when (val r = solveInto(rhs, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /**
   * Zero-allocation solve `A x = b` written into [out].
   * Rejects buffer aliasing (`rhs === out`) explicitly.
   */
  fun solveInto(rhs: DoubleArray, out: DoubleArray): LinearAlgebraResult<Unit> {
    if (rhs === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("rhs and out buffers must not alias"),
      )
    }
    if (rhs.size != size || out.size != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs (${rhs.size}) and out (${out.size}) lengths must equal $size"),
      )
    }
    validateFiniteVector(rhs, "rhs")?.let { return LinearAlgebraResult.Err(it) }

    // Forward substitution: L z = b
    for (i in 0 until size) {
      val rowOff = i * size
      val acc = NeumaierAccumulator()
      if (!acc.add(rhs[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Cholesky forward substitution overflowed at row $i"),
        )
      }
      for (j in 0 until i) {
        if (!acc.add(-lower[rowOff + j] * out[j])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Cholesky forward substitution overflowed at ($i, $j)"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Cholesky forward substitution overflowed at row $i"),
        )
      val zi = total / lower[rowOff + i]
      if (!zi.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Cholesky forward substitution overflowed at row $i"),
        )
      }
      out[i] = MathTolerances.canonicalizeZero(zi)
    }

    // Backward substitution: Lᵀ x = z
    for (i in size - 1 downTo 0) {
      val acc = NeumaierAccumulator()
      if (!acc.add(out[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Cholesky backward substitution overflowed at row $i"),
        )
      }
      for (j in i + 1 until size) {
        if (!acc.add(-lower[j * size + i] * out[j])) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Cholesky backward substitution overflowed at ($i, $j)"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Cholesky backward substitution overflowed at row $i"),
        )
      val xi = total / lower[i * size + i]
      if (!xi.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Cholesky backward substitution overflowed at row $i"),
        )
      }
      out[i] = MathTolerances.canonicalizeZero(xi)
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Solves `A X = B` for multiple right-hand sides stored as columns of [rhsMatrix]. */
  fun solveMultiple(rhsMatrix: DenseMatrix): LinearAlgebraResult<DenseMatrix> {
    if (rhsMatrix.rows != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "rhsMatrix rows (${rhsMatrix.rows}) must match matrix size ($size)",
        ),
      )
    }
    val k = rhsMatrix.cols
    val count = when (val s = safeElementCount(size, k)) {
      is LinearAlgebraResult.Err -> return s
      is LinearAlgebraResult.Ok -> s.value
    }
    val xData = DoubleArray(count)
    val bCol = DoubleArray(size)
    val xCol = DoubleArray(size)
    for (c in 0 until k) {
      for (r in 0 until size) bCol[r] = rhsMatrix.getUnchecked(r, c)
      when (val res = solveInto(bCol, xCol)) {
        is LinearAlgebraResult.Err -> return res
        is LinearAlgebraResult.Ok -> Unit
      }
      for (r in 0 until size) xData[r * k + c] = xCol[r]
    }
    return LinearAlgebraResult.Ok(DenseMatrix.fromOwnedRowMajor(size, k, xData))
  }

  companion object {
    /**
     * Factors a symmetric positive-definite matrix `A` as `A = L Lᵀ`.
     *
     * Symmetry is checked entrywise with `|a_ij - a_ji| <= symAbsTol + symRelTol * max(|a_ij|, |a_ji|)`
     * using halved-space fallback when needed to avoid spurious overflow.
     */
    fun factorize(
      a: DenseMatrix,
      symAbsTol: Double = 0.0,
      symRelTol: Double = 16.0 * MathTolerances.MACHINE_EPSILON_DOUBLE,
      pdTol: Double = 0.0,
    ): LinearAlgebraResult<CholeskyDecomposition> {
      if (!a.isSquare) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.DimensionMismatch("Cholesky factorization requires a square matrix, got ${a.rows}×${a.cols}"),
        )
      }
      validateNonNegativeTolerance(symAbsTol, "symAbsTol")?.let { return LinearAlgebraResult.Err(it) }
      validateNonNegativeTolerance(symRelTol, "symRelTol")?.let { return LinearAlgebraResult.Err(it) }
      validateNonNegativeTolerance(pdTol, "pdTol")?.let { return LinearAlgebraResult.Err(it) }

      val n = a.rows
      for (r in 0 until n) {
        for (c in r + 1 until n) {
          val aij = a.getUnchecked(r, c)
          val aji = a.getUnchecked(c, r)
          val diff = abs(aij - aji)
          val scale = max(abs(aij), abs(aji))
          val tol = symAbsTol + symRelTol * scale
          val exceeds = if (!diff.isFinite() || !tol.isFinite()) {
            abs(0.5 * aij - 0.5 * aji) > 0.5 * symAbsTol + 0.5 * symRelTol * scale
          } else {
            diff > tol
          }
          if (exceeds) {
            return LinearAlgebraResult.Err(
              LinearAlgebraFailure.NonSymmetric(
                row = r,
                col = c,
                asymmetry = diff,
                tolerance = tol,
                detail = "Matrix asymmetry |$aij - $aji| exceeds tolerance $tol at ($r, $c)",
              ),
            )
          }
        }
      }

      var maxDiagAbs = 0.0
      for (i in 0 until n) {
        val av = abs(a.getUnchecked(i, i))
        if (av > maxDiagAbs) maxDiagAbs = av
      }
      val pdThreshold = pdTol * maxDiagAbs
      if (!pdThreshold.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Cholesky positivity threshold overflowed"),
        )
      }

      val lower = DoubleArray(n * n)
      for (k in 0 until n) {
        val diagAcc = NeumaierAccumulator()
        if (!diagAcc.add(a.getUnchecked(k, k))) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Cholesky diagonal overflowed at index $k"),
          )
        }
        val rowOffK = k * n
        for (j in 0 until k) {
          val lkj = lower[rowOffK + j]
          if (!diagAcc.add(-lkj * lkj)) {
            return LinearAlgebraResult.Err(
              LinearAlgebraFailure.NonFiniteOutput("Cholesky diagonal subtraction overflowed at ($k, $j)"),
            )
          }
        }
        val diagVal = diagAcc.resultOrNull()
          ?: return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Cholesky diagonal summation overflowed at index $k"),
          )
        if (diagVal <= pdThreshold) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NotPositiveDefinite(
              index = k,
              pivotValue = diagVal,
              threshold = pdThreshold,
              detail = "Matrix is not positive definite: pivot $diagVal <= threshold $pdThreshold at index $k",
            ),
          )
        }
        val lkk = sqrt(diagVal)
        lower[rowOffK + k] = MathTolerances.canonicalizeZero(lkk)

        for (i in k + 1 until n) {
          val rowOffI = i * n
          val offAcc = NeumaierAccumulator()
          if (!offAcc.add(a.getUnchecked(i, k))) {
            return LinearAlgebraResult.Err(
              LinearAlgebraFailure.NonFiniteOutput("Cholesky off-diagonal overflowed at ($i, $k)"),
            )
          }
          for (j in 0 until k) {
            if (!offAcc.add(-lower[rowOffI + j] * lower[rowOffK + j])) {
              return LinearAlgebraResult.Err(
                LinearAlgebraFailure.NonFiniteOutput("Cholesky off-diagonal subtraction overflowed at ($i, $k, $j)"),
              )
            }
          }
          val num = offAcc.resultOrNull()
            ?: return LinearAlgebraResult.Err(
              LinearAlgebraFailure.NonFiniteOutput("Cholesky off-diagonal summation overflowed at ($i, $k)"),
            )
          val lik = num / lkk
          if (!lik.isFinite()) {
            return LinearAlgebraResult.Err(
              LinearAlgebraFailure.NonFiniteOutput("Cholesky division overflowed at ($i, $k)"),
            )
          }
          lower[rowOffI + k] = MathTolerances.canonicalizeZero(lik)
        }
      }

      return LinearAlgebraResult.Ok(CholeskyDecomposition(n, lower))
    }
  }
}
