package com.example.physics.math

import kotlin.math.abs
import kotlin.math.max

/**
 * Immutable compact tridiagonal matrix storing only the subdiagonal (`lower`, length `n - 1`),
 * main diagonal (`main`, length `n`), and superdiagonal (`upper`, length `n - 1`).
 *
 * Provides `O(n)` matrix-vector product, `O(n)` residual computation, unpivoted Thomas
 * elimination, and `O(n)` time/memory adjacent-row partial-pivoted elimination (at most one
 * fill-in superdiagonal `u2`).
 *
 * Pivot classification matches [LuDecomposition]: exact zero pivots return
 * [LinearAlgebraFailure.ExactZeroPivot], while nonzero pivots at or below
 * `pivotTol * matrixScale` return [LinearAlgebraFailure.NearSingularPivot].
 */
class TridiagonalMatrix private constructor(
  private val lower: DoubleArray,
  private val main: DoubleArray,
  private val upper: DoubleArray,
) {
  val size: Int
    get() = main.size

  /** Subdiagonal entry `A[index + 1, index]` for `0 <= index < size - 1`. */
  fun lowerAt(index: Int): Double {
    require(index in 0 until lower.size) { "lower index ($index) out of bounds [0, ${lower.size})" }
    return lower[index]
  }

  /** Main diagonal entry `A[index, index]` for `0 <= index < size`. */
  fun mainAt(index: Int): Double {
    require(index in 0 until main.size) { "main index ($index) out of bounds [0, ${main.size})" }
    return main[index]
  }

  /** Superdiagonal entry `A[index, index + 1]` for `0 <= index < size - 1`. */
  fun upperAt(index: Int): Double {
    require(index in 0 until upper.size) { "upper index ($index) out of bounds [0, ${upper.size})" }
    return upper[index]
  }

  /** Defensive copy of the subdiagonal array (length `size - 1`). */
  fun copyLower(): DoubleArray = lower.copyOf()

  /** Defensive copy of the main diagonal array (length `size`). */
  fun copyMain(): DoubleArray = main.copyOf()

  /** Defensive copy of the superdiagonal array (length `size - 1`). */
  fun copyUpper(): DoubleArray = upper.copyOf()

  /** Maximum absolute entry `max_{i,j} |a_ij|`. */
  fun normMax(): Double {
    var m = 0.0
    for (v in main) {
      val av = abs(v)
      if (av > m) m = av
    }
    for (v in lower) {
      val av = abs(v)
      if (av > m) m = av
    }
    for (v in upper) {
      val av = abs(v)
      if (av > m) m = av
    }
    return MathTolerances.canonicalizeZero(m)
  }

  /**
   * Returns `true` if every row satisfies strict diagonal dominance `|d_i| > |l_{i-1}| + |u_i|`.
   * Strict diagonal dominance is sufficient (not necessary) for nonsingularity and unpivoted
   * Thomas stability.
   */
  fun isStrictlyDiagonallyDominant(): Boolean {
    val n = size
    for (i in 0 until n) {
      val d = abs(main[i])
      val l = if (i > 0) abs(lower[i - 1]) else 0.0
      val u = if (i < n - 1) abs(upper[i]) else 0.0
      val offSum = l + u
      val dominant = if (!offSum.isFinite()) {
        0.5 * d > 0.5 * l + 0.5 * u
      } else {
        d > offSum
      }
      if (!dominant) return false
    }
    return true
  }

  /** `O(n)` matrix-vector product `A x`. */
  fun multiplyVector(x: DoubleArray): LinearAlgebraResult<DoubleArray> {
    if (x.size != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("x length (${x.size}) must match matrix size ($size)"),
      )
    }
    val out = DoubleArray(size)
    return when (val r = multiplyVectorInto(x, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /**
   * Zero-allocation `O(n)` matrix-vector product `A x` written into [out].
   * Rejects aliasing (`x === out`) explicitly.
   */
  fun multiplyVectorInto(x: DoubleArray, out: DoubleArray): LinearAlgebraResult<Unit> {
    if (x === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("Input vector and output buffer must not alias"),
      )
    }
    val n = size
    if (x.size != n || out.size != n) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("x (${x.size}) and out (${out.size}) lengths must equal $n"),
      )
    }
    validateFiniteVector(x, "x")?.let { return LinearAlgebraResult.Err(it) }
    for (i in 0 until n) {
      val acc = NeumaierAccumulator()
      if (i > 0 && !acc.add(lower[i - 1] * x[i - 1])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Tridiagonal multiply overflowed at row $i (lower)"),
        )
      }
      if (!acc.add(main[i] * x[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Tridiagonal multiply overflowed at row $i (main)"),
        )
      }
      if (i < n - 1 && !acc.add(upper[i] * x[i + 1])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Tridiagonal multiply overflowed at row $i (upper)"),
        )
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Tridiagonal multiply overflowed at row $i"),
        )
      out[i] = MathTolerances.canonicalizeZero(total)
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /** `O(n)` residual vector `r = b - A x`. */
  fun residual(x: DoubleArray, b: DoubleArray): LinearAlgebraResult<DoubleArray> {
    if (x.size != size || b.size != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("x (${x.size}) and b (${b.size}) lengths must equal $size"),
      )
    }
    val out = DoubleArray(size)
    return when (val r = residualInto(x, b, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /**
   * Zero-allocation `O(n)` residual computation `r = b - A x` written into [out].
   * Rejects aliasing (`out === x` or `out === b`) explicitly.
   */
  fun residualInto(
    x: DoubleArray,
    b: DoubleArray,
    out: DoubleArray,
  ): LinearAlgebraResult<Unit> {
    if (out === x || out === b) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("Residual output buffer must not alias x or b"),
      )
    }
    val n = size
    if (x.size != n || b.size != n || out.size != n) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("x (${x.size}), b (${b.size}), and out (${out.size}) lengths must equal $n"),
      )
    }
    validateFiniteVector(x, "x")?.let { return LinearAlgebraResult.Err(it) }
    validateFiniteVector(b, "b")?.let { return LinearAlgebraResult.Err(it) }
    for (i in 0 until n) {
      val acc = NeumaierAccumulator()
      if (!acc.add(b[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Tridiagonal residual overflowed at row $i"),
        )
      }
      if (i > 0 && !acc.add(-lower[i - 1] * x[i - 1])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Tridiagonal residual overflowed at row $i (lower)"),
        )
      }
      if (!acc.add(-main[i] * x[i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Tridiagonal residual overflowed at row $i (main)"),
        )
      }
      if (i < n - 1 && !acc.add(-upper[i] * x[i + 1])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Tridiagonal residual overflowed at row $i (upper)"),
        )
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Tridiagonal residual overflowed at row $i"),
        )
      out[i] = MathTolerances.canonicalizeZero(total)
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /**
   * Solves `A x = b` using unpivoted Thomas elimination.
   * May fail on nonsingular matrices that have a zero or tiny intermediate pivot; use
   * [factorizePivoted] / [TridiagonalPivotedFactor.solvePivoted] in that case.
   */
  fun solveThomas(
    rhs: DoubleArray,
    pivotTol: Double = defaultPivotTolerance(size),
  ): LinearAlgebraResult<DoubleArray> {
    if (rhs.size != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs length (${rhs.size}) must match matrix size ($size)"),
      )
    }
    val out = DoubleArray(size)
    return when (val r = solveThomasInto(rhs, out, pivotTol)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /**
   * Zero-allocation unpivoted Thomas solve `A x = b` written into [out].
   * Rejects aliasing (`rhs === out`) explicitly.
   */
  fun solveThomasInto(
    rhs: DoubleArray,
    out: DoubleArray,
    pivotTol: Double = defaultPivotTolerance(size),
  ): LinearAlgebraResult<Unit> {
    if (rhs === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("rhs and out buffers must not alias"),
      )
    }
    val n = size
    if (rhs.size != n || out.size != n) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs (${rhs.size}) and out (${out.size}) lengths must equal $n"),
      )
    }
    validateFiniteVector(rhs, "rhs")?.let { return LinearAlgebraResult.Err(it) }
    validateNonNegativeTolerance(pivotTol, "pivotTol")?.let { return LinearAlgebraResult.Err(it) }

    val matrixScale = normMax()
    if (matrixScale == 0.0) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.ExactZeroPivot(
          step = 0,
          matrixScale = 0.0,
          detail = "Cannot solve zero tridiagonal matrix: exact zero pivot at step 0",
        ),
      )
    }
    val threshold = pivotTol * matrixScale
    if (!threshold.isFinite()) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.NonFiniteOutput("Thomas pivot threshold overflowed for matrixScale=$matrixScale"),
      )
    }

    val cPrime = if (n > 1) DoubleArray(n - 1) else DoubleArray(0)
    val dPrime = DoubleArray(n)

    var pivot = main[0]
    checkPivot(0, pivot, matrixScale, threshold, pivotTol, "Thomas")?.let {
      return LinearAlgebraResult.Err(it)
    }
    dPrime[0] = MathTolerances.canonicalizeZero(rhs[0] / pivot)
    if (!dPrime[0].isFinite()) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.NonFiniteOutput("Thomas forward sweep overflowed at step 0"),
      )
    }
    if (n > 1) {
      val c0 = upper[0] / pivot
      if (!c0.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Thomas superdiagonal sweep overflowed at step 0"),
        )
      }
      cPrime[0] = MathTolerances.canonicalizeZero(c0)
    }

    for (i in 1 until n) {
      pivot = main[i] - lower[i - 1] * cPrime[i - 1]
      if (!pivot.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Thomas pivot overflowed at step $i"),
        )
      }
      checkPivot(i, pivot, matrixScale, threshold, pivotTol, "Thomas")?.let {
        return LinearAlgebraResult.Err(it)
      }
      val rhsMod = rhs[i] - lower[i - 1] * dPrime[i - 1]
      if (!rhsMod.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Thomas RHS update overflowed at step $i"),
        )
      }
      val di = rhsMod / pivot
      if (!di.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Thomas forward sweep division overflowed at step $i"),
        )
      }
      dPrime[i] = MathTolerances.canonicalizeZero(di)
      if (i < n - 1) {
        val ci = upper[i] / pivot
        if (!ci.isFinite()) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Thomas superdiagonal sweep overflowed at step $i"),
          )
        }
        cPrime[i] = MathTolerances.canonicalizeZero(ci)
      }
    }

    out[n - 1] = dPrime[n - 1]
    for (i in n - 2 downTo 0) {
      val xi = dPrime[i] - cPrime[i] * out[i + 1]
      if (!xi.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Thomas backward substitution overflowed at step $i"),
        )
      }
      out[i] = MathTolerances.canonicalizeZero(xi)
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Solves `A X = B` for multiple right-hand sides via unpivoted Thomas elimination. */
  fun solveThomasMultiple(
    rhsMatrix: DenseMatrix,
    pivotTol: Double = defaultPivotTolerance(size),
  ): LinearAlgebraResult<DenseMatrix> {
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
      when (val res = solveThomasInto(bCol, xCol, pivotTol)) {
        is LinearAlgebraResult.Err -> return res
        is LinearAlgebraResult.Ok -> Unit
      }
      for (r in 0 until size) xData[r * k + c] = xCol[r]
    }
    return LinearAlgebraResult.Ok(DenseMatrix.fromOwnedRowMajor(size, k, xData))
  }

  /**
   * Computes an `O(n)` time and `O(n)` memory adjacent-row partial-pivoted factorization of this
   * tridiagonal matrix.
   */
  fun factorizePivoted(
    pivotTol: Double = defaultPivotTolerance(size),
  ): LinearAlgebraResult<TridiagonalPivotedFactor> =
    TridiagonalPivotedFactor.factorize(this, pivotTol)

  /** Convenience shortcut combining [factorizePivoted] and [TridiagonalPivotedFactor.solvePivoted]. */
  fun solvePivoted(
    rhs: DoubleArray,
    pivotTol: Double = defaultPivotTolerance(size),
  ): LinearAlgebraResult<DoubleArray> {
    val factor = when (val f = factorizePivoted(pivotTol)) {
      is LinearAlgebraResult.Err -> return f
      is LinearAlgebraResult.Ok -> f.value
    }
    return factor.solvePivoted(rhs)
  }

  /** Converts this compact tridiagonal representation into a dense `n × n` [DenseMatrix]. */
  fun toDenseMatrix(): LinearAlgebraResult<DenseMatrix> {
    val n = size
    val count = when (val s = safeElementCount(n, n)) {
      is LinearAlgebraResult.Err -> return s
      is LinearAlgebraResult.Ok -> s.value
    }
    val data = DoubleArray(count)
    for (i in 0 until n) {
      data[i * n + i] = main[i]
      if (i < n - 1) {
        data[i * n + (i + 1)] = upper[i]
        data[(i + 1) * n + i] = lower[i]
      }
    }
    return LinearAlgebraResult.Ok(DenseMatrix.fromOwnedRowMajor(n, n, data))
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is TridiagonalMatrix) return false
    return lower.contentEquals(other.lower) &&
      main.contentEquals(other.main) &&
      upper.contentEquals(other.upper)
  }

  override fun hashCode(): Int {
    var result = lower.contentHashCode()
    result = 31 * result + main.contentHashCode()
    result = 31 * result + upper.contentHashCode()
    return result
  }

  override fun toString(): String = "TridiagonalMatrix($size×$size)"

  companion object {
    /** Default relative pivot tolerance `n * ε_double`. */
    fun defaultPivotTolerance(n: Int): Double = n.toDouble() * MathTolerances.MACHINE_EPSILON_DOUBLE

    /**
     * Creates a validated immutable [TridiagonalMatrix] from defensive copies of [lower], [main],
     * and [upper]. Supports `size == 1` with empty `lower` and `upper`.
     */
    fun create(
      lower: DoubleArray,
      main: DoubleArray,
      upper: DoubleArray,
    ): LinearAlgebraResult<TridiagonalMatrix> {
      val n = main.size
      if (n < 1) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.InvalidInput("main diagonal must be non-empty, got length $n"),
        )
      }
      if (lower.size != n - 1) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.DimensionMismatch(
            "lower length (${lower.size}) must equal main.size - 1 (${n - 1})",
          ),
        )
      }
      if (upper.size != n - 1) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.DimensionMismatch(
            "upper length (${upper.size}) must equal main.size - 1 (${n - 1})",
          ),
        )
      }
      val lCopy = DoubleArray(lower.size)
      for (i in lower.indices) {
        val v = lower[i]
        if (!v.isFinite()) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteInput("Non-finite lower diagonal entry at index $i: $v"),
          )
        }
        lCopy[i] = MathTolerances.canonicalizeZero(v)
      }
      val dCopy = DoubleArray(n)
      for (i in main.indices) {
        val v = main[i]
        if (!v.isFinite()) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteInput("Non-finite main diagonal entry at index $i: $v"),
          )
        }
        dCopy[i] = MathTolerances.canonicalizeZero(v)
      }
      val uCopy = DoubleArray(upper.size)
      for (i in upper.indices) {
        val v = upper[i]
        if (!v.isFinite()) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteInput("Non-finite upper diagonal entry at index $i: $v"),
          )
        }
        uCopy[i] = MathTolerances.canonicalizeZero(v)
      }
      return LinearAlgebraResult.Ok(TridiagonalMatrix(lCopy, dCopy, uCopy))
    }

    internal fun checkPivot(
      step: Int,
      pivot: Double,
      matrixScale: Double,
      threshold: Double,
      pivotTol: Double,
      solverName: String,
    ): LinearAlgebraFailure? {
      val mag = abs(pivot)
      if (mag == 0.0) {
        return LinearAlgebraFailure.ExactZeroPivot(
          step = step,
          matrixScale = matrixScale,
          detail = "Exact zero pivot encountered in $solverName elimination at step $step",
        )
      }
      if (pivotTol > 0.0 && mag <= threshold) {
        return LinearAlgebraFailure.NearSingularPivot(
          step = step,
          pivotMagnitude = mag,
          matrixScale = matrixScale,
          threshold = threshold,
          relativeTolerance = pivotTol,
          detail = "Pivot magnitude $mag <= threshold $threshold in $solverName elimination at step $step",
        )
      }
      return null
    }
  }
}

/**
 * Compact `O(n)` time and `O(n)` memory adjacent-row partial-pivoted LU factor for a
 * [TridiagonalMatrix].
 *
 * Uses strict `>` pivot selection (`|lower[k]| > |curD|`; ties keep the current row) and stores
 * at most one fill-in superdiagonal (`u2`, length `max(0, n - 2)`), with zero dense matrix
 * allocation.
 */
class TridiagonalPivotedFactor private constructor(
  val size: Int,
  private val u0: DoubleArray,
  private val u1: DoubleArray,
  private val u2: DoubleArray,
  private val multipliers: DoubleArray,
  private val swapped: BooleanArray,
) {
  /** Defensive copy of the main diagonal `u0` of `U` (length `size`). */
  fun copyU0(): DoubleArray = u0.copyOf()

  /** Defensive copy of the first superdiagonal `u1` of `U` (length `max(0, size - 1)`). */
  fun copyU1(): DoubleArray = u1.copyOf()

  /** Defensive copy of the fill-in second superdiagonal `u2` of `U` (length `max(0, size - 2)`). */
  fun copyU2(): DoubleArray = u2.copyOf()

  /** Defensive copy of elimination multipliers (length `max(0, size - 1)`). */
  fun copyMultipliers(): DoubleArray = multipliers.copyOf()

  /** Defensive copy of adjacent-row swap flags (length `max(0, size - 1)`). */
  fun copySwapped(): BooleanArray = swapped.copyOf()

  /** Solves `A x = b` in `O(n)` using the cached pivoted factor. */
  fun solvePivoted(rhs: DoubleArray): LinearAlgebraResult<DoubleArray> {
    if (rhs.size != size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs length (${rhs.size}) must match matrix size ($size)"),
      )
    }
    val out = DoubleArray(size)
    return when (val r = solvePivotedInto(rhs, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /**
   * Zero-allocation `O(n)` solve `A x = b` written into [out].
   * Rejects aliasing (`rhs === out`) explicitly.
   */
  fun solvePivotedInto(rhs: DoubleArray, out: DoubleArray): LinearAlgebraResult<Unit> {
    if (rhs === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("rhs and out buffers must not alias"),
      )
    }
    val n = size
    if (rhs.size != n || out.size != n) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("rhs (${rhs.size}) and out (${out.size}) lengths must equal $n"),
      )
    }
    validateFiniteVector(rhs, "rhs")?.let { return LinearAlgebraResult.Err(it) }

    // Forward sweep using out as working vector y.
    for (i in 0 until n) out[i] = MathTolerances.canonicalizeZero(rhs[i])
    for (k in 0 until n - 1) {
      if (swapped[k]) {
        val tmp = out[k]
        out[k] = out[k + 1]
        out[k + 1] = tmp
      }
      val updated = out[k + 1] - multipliers[k] * out[k]
      if (!updated.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Pivoted tridiagonal forward sweep overflowed at step $k"),
        )
      }
      out[k + 1] = MathTolerances.canonicalizeZero(updated)
    }

    // Backward substitution using u0, u1, and fill-in u2.
    for (k in n - 1 downTo 0) {
      val acc = NeumaierAccumulator()
      if (!acc.add(out[k])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Pivoted tridiagonal backward sweep overflowed at step $k"),
        )
      }
      if (k < n - 1 && !acc.add(-u1[k] * out[k + 1])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Pivoted tridiagonal backward sweep overflowed at u1[$k]"),
        )
      }
      if (k < n - 2 && !acc.add(-u2[k] * out[k + 2])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Pivoted tridiagonal backward sweep overflowed at u2[$k]"),
        )
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Pivoted tridiagonal backward sweep overflowed at step $k"),
        )
      val xk = total / u0[k]
      if (!xk.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Pivoted tridiagonal division overflowed at step $k"),
        )
      }
      out[k] = MathTolerances.canonicalizeZero(xk)
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Solves `A X = B` for multiple right-hand sides stored as columns of [rhsMatrix]. */
  fun solvePivotedMultiple(rhsMatrix: DenseMatrix): LinearAlgebraResult<DenseMatrix> {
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
      when (val res = solvePivotedInto(bCol, xCol)) {
        is LinearAlgebraResult.Err -> return res
        is LinearAlgebraResult.Ok -> Unit
      }
      for (r in 0 until size) xData[r * k + c] = xCol[r]
    }
    return LinearAlgebraResult.Ok(DenseMatrix.fromOwnedRowMajor(size, k, xData))
  }

  companion object {
    /**
     * Computes an `O(n)` adjacent-row partial-pivoted factorization of [matrix].
     *
     * At step `k`, swaps rows `k` and `k + 1` iff `|lower[k]| > |curD|` (ties keep current row).
     */
    fun factorize(
      matrix: TridiagonalMatrix,
      pivotTol: Double = TridiagonalMatrix.defaultPivotTolerance(matrix.size),
    ): LinearAlgebraResult<TridiagonalPivotedFactor> {
      validateNonNegativeTolerance(pivotTol, "pivotTol")?.let { return LinearAlgebraResult.Err(it) }
      val n = matrix.size
      val matrixScale = matrix.normMax()
      if (matrixScale == 0.0) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.ExactZeroPivot(
            step = 0,
            matrixScale = 0.0,
            detail = "Cannot factorize zero tridiagonal matrix: exact zero pivot at step 0",
          ),
        )
      }
      val threshold = pivotTol * matrixScale
      if (!threshold.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput(
            "Pivoted tridiagonal threshold overflowed for matrixScale=$matrixScale",
          ),
        )
      }

      val u0 = DoubleArray(n)
      val u1 = DoubleArray(max(0, n - 1))
      val u2 = DoubleArray(max(0, n - 2))
      val multipliers = DoubleArray(max(0, n - 1))
      val swapped = BooleanArray(max(0, n - 1))

      var curD = matrix.mainAt(0)
      var curU1 = if (n > 1) matrix.upperAt(0) else 0.0

      for (k in 0 until n - 1) {
        val below = matrix.lowerAt(k)
        val row2D = matrix.mainAt(k + 1)
        val row2U = if (k + 1 < n - 1) matrix.upperAt(k + 1) else 0.0

        val doSwap = abs(below) > abs(curD)
        val pivot: Double
        val u1k: Double
        val u2k: Double
        val m: Double
        val nextD: Double
        val nextU1: Double

        if (doSwap) {
          pivot = below
          u1k = row2D
          u2k = row2U
          TridiagonalMatrix.checkPivot(k, pivot, matrixScale, threshold, pivotTol, "Pivoted tridiagonal")?.let {
            return LinearAlgebraResult.Err(it)
          }
          m = curD / pivot
          if (!m.isFinite()) {
            return LinearAlgebraResult.Err(
              LinearAlgebraFailure.NonFiniteOutput("Pivoted tridiagonal multiplier overflowed at step $k"),
            )
          }
          nextD = curU1 - m * row2D
          nextU1 = -m * row2U
        } else {
          pivot = curD
          u1k = curU1
          u2k = 0.0
          TridiagonalMatrix.checkPivot(k, pivot, matrixScale, threshold, pivotTol, "Pivoted tridiagonal")?.let {
            return LinearAlgebraResult.Err(it)
          }
          m = below / pivot
          if (!m.isFinite()) {
            return LinearAlgebraResult.Err(
              LinearAlgebraFailure.NonFiniteOutput("Pivoted tridiagonal multiplier overflowed at step $k"),
            )
          }
          nextD = row2D - m * curU1
          nextU1 = row2U
        }

        if (!nextD.isFinite() || !nextU1.isFinite()) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Pivoted tridiagonal elimination overflowed at step $k"),
          )
        }

        swapped[k] = doSwap
        u0[k] = MathTolerances.canonicalizeZero(pivot)
        u1[k] = MathTolerances.canonicalizeZero(u1k)
        if (k < n - 2) {
          u2[k] = MathTolerances.canonicalizeZero(u2k)
        }
        multipliers[k] = MathTolerances.canonicalizeZero(m)
        curD = MathTolerances.canonicalizeZero(nextD)
        curU1 = MathTolerances.canonicalizeZero(nextU1)
      }

      TridiagonalMatrix.checkPivot(n - 1, curD, matrixScale, threshold, pivotTol, "Pivoted tridiagonal")?.let {
        return LinearAlgebraResult.Err(it)
      }
      u0[n - 1] = MathTolerances.canonicalizeZero(curD)

      return LinearAlgebraResult.Ok(
        TridiagonalPivotedFactor(
          size = n,
          u0 = u0,
          u1 = u1,
          u2 = u2,
          multipliers = multipliers,
          swapped = swapped,
        ),
      )
    }
  }
}
