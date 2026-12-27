package com.example.physics.math

import kotlin.math.abs

/**
 * Typed failure hierarchy for Stage 2B-6 real matrix, decomposition, norm, and tridiagonal
 * operations.
 *
 * Kept local to Stage 2B-6 so previously accepted Stage 2B-1 through Stage 2B-5 files (including
 * `ErrorMetrics.kt` and `AnalysisFailure`) remain unmodified.
 */
sealed interface LinearAlgebraFailure {
  data class InvalidInput(val detail: String) : LinearAlgebraFailure
  data class DimensionMismatch(val detail: String) : LinearAlgebraFailure
  data class NonFiniteInput(val detail: String) : LinearAlgebraFailure
  data class NonFiniteOutput(val detail: String) : LinearAlgebraFailure

  data class InvalidTolerance(
    val name: String,
    val value: Double,
    val detail: String,
  ) : LinearAlgebraFailure

  data class DivisionByZero(val detail: String) : LinearAlgebraFailure

  /** Working-precision pivot is strictly `0.0` (exact zero in IEEE-754 elimination). */
  data class ExactZeroPivot(
    val step: Int,
    val matrixScale: Double,
    val detail: String,
  ) : LinearAlgebraFailure

  /**
   * Nonzero pivot fell at or below `relativeTolerance * matrixScale`. This is a configurable
   * threshold rejection — not a proof of algebraic singularity.
   */
  data class NearSingularPivot(
    val step: Int,
    val pivotMagnitude: Double,
    val matrixScale: Double,
    val threshold: Double,
    val relativeTolerance: Double,
    val detail: String,
  ) : LinearAlgebraFailure

  /** Unpivoted zero or below-threshold pivot encountered in Thomas elimination. */
  data class ZeroPivot(
    val index: Int,
    val pivotMagnitude: Double,
    val threshold: Double,
    val detail: String,
  ) : LinearAlgebraFailure

  data class RankDeficient(
    val numericalRank: Int,
    val expectedRank: Int,
    val threshold: Double,
    val detail: String,
  ) : LinearAlgebraFailure

  data class NonSymmetric(
    val row: Int,
    val col: Int,
    val asymmetry: Double,
    val tolerance: Double,
    val detail: String,
  ) : LinearAlgebraFailure

  data class NotPositiveDefinite(
    val index: Int,
    val pivotValue: Double,
    val threshold: Double,
    val detail: String,
  ) : LinearAlgebraFailure

  data class LimitExceeded(val detail: String) : LinearAlgebraFailure
}

/** Result wrapper shared across all Stage 2B-6 linear-algebra operations. */
sealed interface LinearAlgebraResult<out T> {
  data class Ok<T>(val value: T) : LinearAlgebraResult<T>
  data class Err(val failure: LinearAlgebraFailure) : LinearAlgebraResult<Nothing>
}

/**
 * Immutable rectangular real matrix (`rows × cols`) backed by a private row-major flat
 * [DoubleArray] (`index = row * cols + col`, 0-based indexing).
 *
 * Contracts:
 * - Positive dimensions only, guarded by [MAX_ELEMENTS] prior to allocation.
 * - All constructor and factory inputs are defensively copied; internal arrays are never exposed.
 * - Signed zero (`-0.0`) is canonicalized to `+0.0` at every storage and output boundary.
 * - Non-finite entries (`NaN`, `±Infinity`) are rejected with [LinearAlgebraFailure.NonFiniteInput].
 * - Exact structural queries ([isSquare], [isRowVector], [isColumnVector]) are separated from
 *   tolerance-based numerical predicates ([isDiagonal], [isUpperTriangular], [isLowerTriangular],
 *   [isSymmetric], [isOrthogonal]).
 * - All matrix products and traces accumulate via [NeumaierAccumulator] and fail explicitly with
 *   [LinearAlgebraFailure.NonFiniteOutput] on overflow rather than silently saturating or zeroing.
 * - Zero-allocation `*Into` methods reject buffer aliasing explicitly and may leave the output
 *   buffer partially modified if a runtime [LinearAlgebraFailure.NonFiniteOutput] occurs mid-loop.
 */
class DenseMatrix private constructor(
  val rows: Int,
  val cols: Int,
  private val data: DoubleArray,
) {
  val elementCount: Int
    get() = data.size

  val isSquare: Boolean
    get() = rows == cols

  val isRowVector: Boolean
    get() = rows == 1

  val isColumnVector: Boolean
    get() = cols == 1

  /** Zero-based indexed element access. Throws [IllegalArgumentException] if out of bounds. */
  operator fun get(row: Int, col: Int): Double {
    require(row in 0 until rows) { "row ($row) out of bounds [0, $rows)" }
    require(col in 0 until cols) { "col ($col) out of bounds [0, $cols)" }
    return data[row * cols + col]
  }

  internal fun getUnchecked(row: Int, col: Int): Double = data[row * cols + col]

  /** Returns a defensive copy of the underlying row-major backing array. */
  fun copyData(): DoubleArray = data.copyOf()

  /** Copies the row-major elements into [target]. */
  fun copyDataInto(target: DoubleArray): LinearAlgebraResult<Unit> {
    if (target.size != data.size) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "target length (${target.size}) must match elementCount (${data.size})",
        ),
      )
    }
    data.copyInto(target)
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Returns a defensive copy of row [row]. Throws [IllegalArgumentException] if out of bounds. */
  fun copyRow(row: Int): DoubleArray {
    require(row in 0 until rows) { "row ($row) out of bounds [0, $rows)" }
    val offset = row * cols
    return data.copyOfRange(offset, offset + cols)
  }

  /** Copies row [row] into [target]. */
  fun copyRowInto(row: Int, target: DoubleArray): LinearAlgebraResult<Unit> {
    if (row !in 0 until rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("row ($row) out of bounds [0, $rows)"),
      )
    }
    if (target.size != cols) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("target length (${target.size}) must match cols ($cols)"),
      )
    }
    val offset = row * cols
    data.copyInto(target, destinationOffset = 0, startIndex = offset, endIndex = offset + cols)
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Returns a defensive copy of column [col]. Throws [IllegalArgumentException] if out of bounds. */
  fun copyColumn(col: Int): DoubleArray {
    require(col in 0 until cols) { "col ($col) out of bounds [0, $cols)" }
    return DoubleArray(rows) { r -> data[r * cols + col] }
  }

  /** Copies column [col] into [target]. */
  fun copyColumnInto(col: Int, target: DoubleArray): LinearAlgebraResult<Unit> {
    if (col !in 0 until cols) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("col ($col) out of bounds [0, $cols)"),
      )
    }
    if (target.size != rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("target length (${target.size}) must match rows ($rows)"),
      )
    }
    for (r in 0 until rows) {
      target[r] = data[r * cols + col]
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Tolerance-based check that all off-diagonal entries satisfy `|a_ij| <= absTol + relTol * maxEntry`. */
  fun isDiagonal(
    absTol: Double = MathTolerances.DEFAULT_APPROX_ZERO_TOLERANCE,
    relTol: Double = MathTolerances.DEFAULT_RELATIVE_TOLERANCE,
  ): LinearAlgebraResult<Boolean> {
    validateNonNegativeTolerance(absTol, "absTol")?.let { return LinearAlgebraResult.Err(it) }
    validateNonNegativeTolerance(relTol, "relTol")?.let { return LinearAlgebraResult.Err(it) }
    val scale = MatrixNorms.normMax(this)
    val tol = absTol + relTol * scale
    if (!tol.isFinite()) {
      return LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("Tolerance scale overflowed"))
    }
    for (r in 0 until rows) {
      val rowOff = r * cols
      for (c in 0 until cols) {
        if (r != c && abs(data[rowOff + c]) > tol) {
          return LinearAlgebraResult.Ok(false)
        }
      }
    }
    return LinearAlgebraResult.Ok(true)
  }

  /** Tolerance-based check that all entries strictly below the main diagonal vanish within tolerance. */
  fun isUpperTriangular(
    absTol: Double = MathTolerances.DEFAULT_APPROX_ZERO_TOLERANCE,
    relTol: Double = MathTolerances.DEFAULT_RELATIVE_TOLERANCE,
  ): LinearAlgebraResult<Boolean> {
    validateNonNegativeTolerance(absTol, "absTol")?.let { return LinearAlgebraResult.Err(it) }
    validateNonNegativeTolerance(relTol, "relTol")?.let { return LinearAlgebraResult.Err(it) }
    val scale = MatrixNorms.normMax(this)
    val tol = absTol + relTol * scale
    if (!tol.isFinite()) {
      return LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("Tolerance scale overflowed"))
    }
    for (r in 1 until rows) {
      val rowOff = r * cols
      val end = if (r < cols) r else cols
      for (c in 0 until end) {
        if (abs(data[rowOff + c]) > tol) return LinearAlgebraResult.Ok(false)
      }
    }
    return LinearAlgebraResult.Ok(true)
  }

  /** Tolerance-based check that all entries strictly above the main diagonal vanish within tolerance. */
  fun isLowerTriangular(
    absTol: Double = MathTolerances.DEFAULT_APPROX_ZERO_TOLERANCE,
    relTol: Double = MathTolerances.DEFAULT_RELATIVE_TOLERANCE,
  ): LinearAlgebraResult<Boolean> {
    validateNonNegativeTolerance(absTol, "absTol")?.let { return LinearAlgebraResult.Err(it) }
    validateNonNegativeTolerance(relTol, "relTol")?.let { return LinearAlgebraResult.Err(it) }
    val scale = MatrixNorms.normMax(this)
    val tol = absTol + relTol * scale
    if (!tol.isFinite()) {
      return LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("Tolerance scale overflowed"))
    }
    for (r in 0 until rows) {
      val rowOff = r * cols
      for (c in (r + 1) until cols) {
        if (abs(data[rowOff + c]) > tol) return LinearAlgebraResult.Ok(false)
      }
    }
    return LinearAlgebraResult.Ok(true)
  }

  /**
   * Tolerance-based symmetry check. Returns `Ok(false)` for non-square matrices.
   * For square matrices, checks `|a_ij - a_ji| <= absTol + relTol * max(|a_ij|, |a_ji|)`.
   */
  fun isSymmetric(
    absTol: Double = MathTolerances.DEFAULT_APPROX_ZERO_TOLERANCE,
    relTol: Double = MathTolerances.DEFAULT_RELATIVE_TOLERANCE,
  ): LinearAlgebraResult<Boolean> {
    validateNonNegativeTolerance(absTol, "absTol")?.let { return LinearAlgebraResult.Err(it) }
    validateNonNegativeTolerance(relTol, "relTol")?.let { return LinearAlgebraResult.Err(it) }
    if (!isSquare) return LinearAlgebraResult.Ok(false)
    for (r in 0 until rows) {
      for (c in (r + 1) until cols) {
        val a = data[r * cols + c]
        val b = data[c * cols + r]
        val diff = abs(a - b)
        val entryScale = maxOf(abs(a), abs(b))
        val tol = absTol + relTol * entryScale
        if (!diff.isFinite() || !tol.isFinite()) {
          // Compare in halved space to prevent spurious overflow on opposite-sign extremes.
          val halfDiff = abs(0.5 * a - 0.5 * b)
          val halfTol = 0.5 * absTol + 0.5 * relTol * entryScale
          if (halfDiff > halfTol) return LinearAlgebraResult.Ok(false)
        } else if (diff > tol) {
          return LinearAlgebraResult.Ok(false)
        }
      }
    }
    return LinearAlgebraResult.Ok(true)
  }

  /**
   * Tolerance-based check for orthonormal columns (`max_{i,j} |(Aᵀ A - I)_ij| <= absTol + relTol`).
   * Returns `Ok(false)` if `rows < cols`. For square matrices, `Aᵀ A ≈ I` implies `A Aᵀ ≈ I`.
   */
  fun isOrthogonal(
    absTol: Double = MathTolerances.DEFAULT_ORTHOGONALITY_TOLERANCE,
    relTol: Double = MathTolerances.DEFAULT_ORTHOGONALITY_TOLERANCE,
  ): LinearAlgebraResult<Boolean> {
    validateNonNegativeTolerance(absTol, "absTol")?.let { return LinearAlgebraResult.Err(it) }
    validateNonNegativeTolerance(relTol, "relTol")?.let { return LinearAlgebraResult.Err(it) }
    if (rows < cols) return LinearAlgebraResult.Ok(false)
    val tol = absTol + relTol
    if (!tol.isFinite()) {
      return LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("Orthogonality tolerance overflowed"))
    }
    for (i in 0 until cols) {
      for (j in i until cols) {
        val sumAcc = NeumaierAccumulator()
        for (r in 0 until rows) {
          val prod = data[r * cols + i] * data[r * cols + j]
          if (!sumAcc.add(prod)) {
            return LinearAlgebraResult.Err(
              LinearAlgebraFailure.NonFiniteOutput("Gram-matrix entry ($i, $j) overflowed"),
            )
          }
        }
        val gram = sumAcc.resultOrNull()
          ?: return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Gram-matrix entry ($i, $j) overflowed"),
          )
        val target = if (i == j) 1.0 else 0.0
        val err = abs(gram - target)
        if (!err.isFinite()) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Orthogonality residual ($i, $j) overflowed"),
          )
        }
        if (err > tol) return LinearAlgebraResult.Ok(false)
      }
    }
    return LinearAlgebraResult.Ok(true)
  }

  /** Elementwise addition `this + other`. */
  fun add(other: DenseMatrix): LinearAlgebraResult<DenseMatrix> {
    if (rows != other.rows || cols != other.cols) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "Cannot add ${rows}×$cols and ${other.rows}×${other.cols} matrices",
        ),
      )
    }
    val out = DoubleArray(data.size)
    for (i in data.indices) {
      val v = data[i] + other.data[i]
      if (!v.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Matrix addition overflowed at flat index $i"),
        )
      }
      out[i] = MathTolerances.canonicalizeZero(v)
    }
    return LinearAlgebraResult.Ok(DenseMatrix(rows, cols, out))
  }

  /** Elementwise subtraction `this - other`. */
  fun subtract(other: DenseMatrix): LinearAlgebraResult<DenseMatrix> {
    if (rows != other.rows || cols != other.cols) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "Cannot subtract ${other.rows}×${other.cols} from ${rows}×$cols matrix",
        ),
      )
    }
    val out = DoubleArray(data.size)
    for (i in data.indices) {
      val v = data[i] - other.data[i]
      if (!v.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Matrix subtraction overflowed at flat index $i"),
        )
      }
      out[i] = MathTolerances.canonicalizeZero(v)
    }
    return LinearAlgebraResult.Ok(DenseMatrix(rows, cols, out))
  }

  /** Scalar multiplication `scalar * this`. */
  fun scale(scalar: Double): LinearAlgebraResult<DenseMatrix> {
    if (!scalar.isFinite()) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.NonFiniteInput("scalar must be finite, got $scalar"),
      )
    }
    val out = DoubleArray(data.size)
    for (i in data.indices) {
      val v = data[i] * scalar
      if (!v.isFinite()) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Scalar multiplication overflowed at flat index $i"),
        )
      }
      out[i] = MathTolerances.canonicalizeZero(v)
    }
    return LinearAlgebraResult.Ok(DenseMatrix(rows, cols, out))
  }

  /** Unary negation `-this` with signed-zero canonicalization. */
  fun negate(): DenseMatrix {
    val out = DoubleArray(data.size) { i -> MathTolerances.canonicalizeZero(-data[i]) }
    return DenseMatrix(rows, cols, out)
  }

  /** Exact matrix transpose `thisᵀ` (`cols × rows`). */
  fun transpose(): DenseMatrix {
    val out = DoubleArray(data.size)
    for (r in 0 until rows) {
      val rowOff = r * cols
      for (c in 0 until cols) {
        out[c * rows + r] = data[rowOff + c]
      }
    }
    return DenseMatrix(cols, rows, out)
  }

  /** Compensated trace `Σ A[i, i]` for square matrices. */
  fun trace(): LinearAlgebraResult<Double> {
    if (!isSquare) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("trace requires a square matrix, got ${rows}×$cols"),
      )
    }
    val acc = NeumaierAccumulator()
    for (i in 0 until rows) {
      if (!acc.add(data[i * cols + i])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("trace summation overflowed at diagonal index $i"),
        )
      }
    }
    val result = acc.resultOrNull()
      ?: return LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("trace summation overflowed"))
    return LinearAlgebraResult.Ok(MathTolerances.canonicalizeZero(result))
  }

  /** Matrix multiplication `this * other` using compensated inner products. */
  fun multiply(other: DenseMatrix): LinearAlgebraResult<DenseMatrix> {
    if (cols != other.rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "Cannot multiply ${rows}×$cols by ${other.rows}×${other.cols}",
        ),
      )
    }
    val outSize = when (val s = safeElementCount(rows, other.cols)) {
      is LinearAlgebraResult.Err -> return s
      is LinearAlgebraResult.Ok -> s.value
    }
    val out = DoubleArray(outSize)
    return when (val r = multiplyInto(other, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(DenseMatrix(rows, other.cols, out))
    }
  }

  /**
   * Zero-allocation matrix multiplication writing row-major `this * other` into [outRowMajor].
   * Because matrix backing arrays are private, operand aliasing is impossible.
   */
  fun multiplyInto(other: DenseMatrix, outRowMajor: DoubleArray): LinearAlgebraResult<Unit> {
    if (cols != other.rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "Cannot multiply ${rows}×$cols by ${other.rows}×${other.cols}",
        ),
      )
    }
    val expected = when (val s = safeElementCount(rows, other.cols)) {
      is LinearAlgebraResult.Err -> return s
      is LinearAlgebraResult.Ok -> s.value
    }
    if (outRowMajor.size != expected) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "outRowMajor length (${outRowMajor.size}) must equal $expected (${rows}×${other.cols})",
        ),
      )
    }
    val p = other.cols
    for (r in 0 until rows) {
      val aOff = r * cols
      val oOff = r * p
      for (c in 0 until p) {
        val acc = NeumaierAccumulator()
        for (k in 0 until cols) {
          val prod = data[aOff + k] * other.data[k * p + c]
          if (!acc.add(prod)) {
            return LinearAlgebraResult.Err(
              LinearAlgebraFailure.NonFiniteOutput("Matrix product overflowed at ($r, $c), k=$k"),
            )
          }
        }
        val total = acc.resultOrNull()
          ?: return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Matrix product overflowed at ($r, $c)"),
          )
        outRowMajor[oOff + c] = MathTolerances.canonicalizeZero(total)
      }
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Matrix-vector product `A x` using compensated dot products. */
  fun multiplyVector(vector: DoubleArray): LinearAlgebraResult<DoubleArray> {
    if (vector.size != cols) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "vector length (${vector.size}) must match cols ($cols)",
        ),
      )
    }
    val out = DoubleArray(rows)
    return when (val r = multiplyVectorInto(vector, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /**
   * Zero-allocation matrix-vector product `A x` written into [out].
   * Rejects aliasing (`vector === out`) explicitly with [LinearAlgebraFailure.InvalidInput].
   */
  fun multiplyVectorInto(vector: DoubleArray, out: DoubleArray): LinearAlgebraResult<Unit> {
    if (vector === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("Input vector and output buffer must not alias"),
      )
    }
    if (vector.size != cols) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "vector length (${vector.size}) must match cols ($cols)",
        ),
      )
    }
    if (out.size != rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "out length (${out.size}) must match rows ($rows)",
        ),
      )
    }
    validateFiniteVector(vector, "vector")?.let { return LinearAlgebraResult.Err(it) }

    for (r in 0 until rows) {
      val rowOff = r * cols
      val acc = NeumaierAccumulator()
      for (c in 0 until cols) {
        val prod = data[rowOff + c] * vector[c]
        if (!acc.add(prod)) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Matrix-vector product overflowed at row $r, col $c"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Matrix-vector product overflowed at row $r"),
        )
      out[r] = MathTolerances.canonicalizeZero(total)
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /** Transpose matrix-vector product `Aᵀ x` without materializing `Aᵀ`. */
  fun multiplyTransposeVector(vector: DoubleArray): LinearAlgebraResult<DoubleArray> {
    if (vector.size != rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "vector length (${vector.size}) must match rows ($rows)",
        ),
      )
    }
    val out = DoubleArray(cols)
    return when (val r = multiplyTransposeVectorInto(vector, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /**
   * Zero-allocation transpose matrix-vector product `Aᵀ x` written into [out].
   * Rejects aliasing (`vector === out`) explicitly with [LinearAlgebraFailure.InvalidInput].
   */
  fun multiplyTransposeVectorInto(vector: DoubleArray, out: DoubleArray): LinearAlgebraResult<Unit> {
    if (vector === out) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("Input vector and output buffer must not alias"),
      )
    }
    if (vector.size != rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "vector length (${vector.size}) must match rows ($rows)",
        ),
      )
    }
    if (out.size != cols) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch(
          "out length (${out.size}) must match cols ($cols)",
        ),
      )
    }
    validateFiniteVector(vector, "vector")?.let { return LinearAlgebraResult.Err(it) }

    for (c in 0 until cols) {
      val acc = NeumaierAccumulator()
      for (r in 0 until rows) {
        val prod = data[r * cols + c] * vector[r]
        if (!acc.add(prod)) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Transpose matrix-vector product overflowed at col $c, row $r"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Transpose matrix-vector product overflowed at col $c"),
        )
      out[c] = MathTolerances.canonicalizeZero(total)
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is DenseMatrix) return false
    return rows == other.rows && cols == other.cols && data.contentEquals(other.data)
  }

  override fun hashCode(): Int {
    var result = rows
    result = 31 * result + cols
    result = 31 * result + data.contentHashCode()
    return result
  }

  override fun toString(): String = "DenseMatrix(${rows}×$cols)"

  companion object {
    /**
     * Upper bound on total matrix elements (`16,000,000` doubles ≈ 128 MB per array), guarding
     * `rows * cols` against integer overflow and runaway allocations before allocating.
     */
    const val MAX_ELEMENTS: Int = 16_000_000

    /** Creates an immutable matrix by defensively copying a row-major flat array. */
    fun fromRowMajor(
      rows: Int,
      cols: Int,
      values: DoubleArray,
    ): LinearAlgebraResult<DenseMatrix> {
      val expected = when (val s = safeElementCount(rows, cols)) {
        is LinearAlgebraResult.Err -> return s
        is LinearAlgebraResult.Ok -> s.value
      }
      if (values.size != expected) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.DimensionMismatch(
            "values length (${values.size}) must equal rows * cols ($expected)",
          ),
        )
      }
      val copy = DoubleArray(expected)
      for (i in 0 until expected) {
        val v = values[i]
        if (!v.isFinite()) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteInput("Non-finite matrix entry at flat index $i: $v"),
          )
        }
        copy[i] = MathTolerances.canonicalizeZero(v)
      }
      return LinearAlgebraResult.Ok(DenseMatrix(rows, cols, copy))
    }

    /** Creates an immutable matrix from an array of rows, rejecting empty or ragged inputs. */
    fun fromRows(rows: Array<DoubleArray>): LinearAlgebraResult<DenseMatrix> {
      if (rows.isEmpty()) {
        return LinearAlgebraResult.Err(LinearAlgebraFailure.InvalidInput("rows must not be empty"))
      }
      val rowCount = rows.size
      val colCount = rows[0].size
      if (colCount <= 0) {
        return LinearAlgebraResult.Err(LinearAlgebraFailure.InvalidInput("rows[0] must not be empty"))
      }
      val expected = when (val s = safeElementCount(rowCount, colCount)) {
        is LinearAlgebraResult.Err -> return s
        is LinearAlgebraResult.Ok -> s.value
      }
      val flat = DoubleArray(expected)
      for (r in 0 until rowCount) {
        val row = rows[r]
        if (row.size != colCount) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.DimensionMismatch(
              "Ragged matrix input: row $r has length ${row.size}, expected $colCount",
            ),
          )
        }
        val rowOff = r * colCount
        for (c in 0 until colCount) {
          val v = row[c]
          if (!v.isFinite()) {
            return LinearAlgebraResult.Err(
              LinearAlgebraFailure.NonFiniteInput("Non-finite matrix entry at ($r, $c): $v"),
            )
          }
          flat[rowOff + c] = MathTolerances.canonicalizeZero(v)
        }
      }
      return LinearAlgebraResult.Ok(DenseMatrix(rowCount, colCount, flat))
    }

    /** Creates a `rows × cols` zero matrix. */
    fun zeros(rows: Int, cols: Int): LinearAlgebraResult<DenseMatrix> {
      val count = when (val s = safeElementCount(rows, cols)) {
        is LinearAlgebraResult.Err -> return s
        is LinearAlgebraResult.Ok -> s.value
      }
      return LinearAlgebraResult.Ok(DenseMatrix(rows, cols, DoubleArray(count)))
    }

    /** Creates a `size × size` identity matrix. */
    fun identity(size: Int): LinearAlgebraResult<DenseMatrix> {
      val count = when (val s = safeElementCount(size, size)) {
        is LinearAlgebraResult.Err -> return s
        is LinearAlgebraResult.Ok -> s.value
      }
      val flat = DoubleArray(count)
      for (i in 0 until size) {
        flat[i * size + i] = 1.0
      }
      return LinearAlgebraResult.Ok(DenseMatrix(size, size, flat))
    }

    /** Creates a square diagonal matrix from [entries]. */
    fun diagonal(entries: DoubleArray): LinearAlgebraResult<DenseMatrix> {
      if (entries.isEmpty()) {
        return LinearAlgebraResult.Err(LinearAlgebraFailure.InvalidInput("diagonal entries must not be empty"))
      }
      val n = entries.size
      val count = when (val s = safeElementCount(n, n)) {
        is LinearAlgebraResult.Err -> return s
        is LinearAlgebraResult.Ok -> s.value
      }
      val flat = DoubleArray(count)
      for (i in 0 until n) {
        val v = entries[i]
        if (!v.isFinite()) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteInput("Non-finite diagonal entry at index $i: $v"),
          )
        }
        flat[i * n + i] = MathTolerances.canonicalizeZero(v)
      }
      return LinearAlgebraResult.Ok(DenseMatrix(n, n, flat))
    }

    /** Creates an `n × 1` column-vector matrix from [values]. */
    fun columnVector(values: DoubleArray): LinearAlgebraResult<DenseMatrix> =
      fromRowMajor(values.size, 1, values)

    /** Creates a `1 × n` row-vector matrix from [values]. */
    fun rowVector(values: DoubleArray): LinearAlgebraResult<DenseMatrix> =
      fromRowMajor(1, values.size, values)

    internal fun fromOwnedRowMajor(rows: Int, cols: Int, ownedData: DoubleArray): DenseMatrix {
      for (i in ownedData.indices) {
        if (ownedData[i] == 0.0) ownedData[i] = 0.0
      }
      return DenseMatrix(rows, cols, ownedData)
    }
  }
}

internal fun safeElementCount(rows: Int, cols: Int): LinearAlgebraResult<Int> {
  if (rows < 1 || cols < 1) {
    return LinearAlgebraResult.Err(
      LinearAlgebraFailure.InvalidInput("Matrix dimensions must be positive, got ${rows}×$cols"),
    )
  }
  val product = rows.toLong() * cols.toLong()
  if (product > DenseMatrix.MAX_ELEMENTS.toLong()) {
    return LinearAlgebraResult.Err(
      LinearAlgebraFailure.LimitExceeded(
        "Matrix element count $product (${rows}×$cols) exceeds MAX_ELEMENTS (${DenseMatrix.MAX_ELEMENTS})",
      ),
    )
  }
  return LinearAlgebraResult.Ok(product.toInt())
}

internal fun validateNonNegativeTolerance(value: Double, name: String): LinearAlgebraFailure? {
  if (!value.isFinite()) {
    return LinearAlgebraFailure.InvalidTolerance(name, value, "$name must be finite, got $value")
  }
  if (value < 0.0) {
    return LinearAlgebraFailure.InvalidTolerance(name, value, "$name must be >= 0.0, got $value")
  }
  return null
}

internal fun validateFiniteVector(vec: DoubleArray, name: String): LinearAlgebraFailure? {
  for (i in vec.indices) {
    val v = vec[i]
    if (!v.isFinite()) {
      return LinearAlgebraFailure.NonFiniteInput("Non-finite element in $name at index $i: $v")
    }
  }
  return null
}
