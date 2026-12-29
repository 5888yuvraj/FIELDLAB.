package com.example.physics.foundations

import com.example.physics.math.Complex
import com.example.physics.math.MathTolerances
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/** Typed failure taxonomy for EF-5 sparse matrix and 2D PDE routines. */
sealed interface SparseFailure {
  data class InvalidInput(val detail: String) : SparseFailure
  data class DimensionMismatch(val detail: String) : SparseFailure
  data class InvalidIndex(val detail: String) : SparseFailure
  data class NonFiniteInput(val detail: String) : SparseFailure
  data class NonFiniteOutput(val detail: String) : SparseFailure
  data class LimitExceeded(val detail: String) : SparseFailure
  data class StructuralError(val detail: String) : SparseFailure
  data class IncompatibleBoundary(val residual: Double, val tolerance: Double, val detail: String) : SparseFailure
  data class SingularSystem(val detail: String) : SparseFailure
  data class SolverDidNotConverge(val status: IterativeSolverStatus, val residual: Double, val detail: String) : SparseFailure
}

/** Result wrapper shared across EF-5 sparse matrix and PDE APIs. */
sealed interface SparseResult<out T> {
  data class Ok<T>(val value: T) : SparseResult<T>
  data class Err(val failure: SparseFailure) : SparseResult<Nothing>
}

/** Coordinate-format (COO) real sparse entry. */
data class SparseTriplet(val row: Int, val col: Int, val value: Double)

/** Coordinate-format (COO) complex sparse entry. */
data class ComplexSparseTriplet(val row: Int, val col: Int, val re: Double, val im: Double)

/**
 * Immutable real Compressed Sparse Row (CSR) matrix (`rows × cols`).
 *
 * Invariants guaranteed at construction:
 * - `rows >= 1`, `cols >= 1`, `nnz <= MAX_NNZ`.
 * - `rowPtr.size == rows + 1`, `rowPtr[0] == 0`, `rowPtr[rows] == nnz`, non-decreasing.
 * - Column indices within each row are in `[0, cols)` and strictly ascending (no duplicates).
 * - All stored values are finite; signed zero (`-0.0`) is canonicalized to `+0.0`.
 * - All array boundaries perform defensive copies; internal storage is never exposed.
 */
class SparseCsrMatrix private constructor(
  val rows: Int,
  val cols: Int,
  private val rowPtr: IntArray,
  private val colIdx: IntArray,
  private val values: DoubleArray,
) {
  val nnz: Int get() = values.size
  val isSquare: Boolean get() = rows == cols
  val density: Double get() = nnz.toDouble() / (rows.toDouble() * cols.toDouble())
  val emptyRowCount: Int
    get() {
      var count = 0
      for (r in 0 until rows) if (rowPtr[r] == rowPtr[r + 1]) count++
      return count
    }

  fun copyRowPtr(): IntArray = rowPtr.copyOf()
  fun copyColIdx(): IntArray = colIdx.copyOf()
  fun copyValues(): DoubleArray = values.copyOf()

  /** Zero-based random access using binary search inside row [row]. */
  operator fun get(row: Int, col: Int): Double {
    require(row in 0 until rows) { "row ($row) out of bounds [0, $rows)" }
    require(col in 0 until cols) { "col ($col) out of bounds [0, $cols)" }
    val pos = colIdx.binarySearch(col, rowPtr[row], rowPtr[row + 1])
    return if (pos >= 0) values[pos] else 0.0
  }

  /** Returns a defensive copy of row [row] as `(colIdx, value)` pairs sorted ascending by column. */
  fun copyRow(row: Int): List<Pair<Int, Double>> {
    require(row in 0 until rows) { "row ($row) out of bounds [0, $rows)" }
    val start = rowPtr[row]
    val end = rowPtr[row + 1]
    val out = ArrayList<Pair<Int, Double>>(end - start)
    for (p in start until end) out.add(colIdx[p] to values[p])
    return out
  }

  /** Sum of entries in row [row]. */
  fun rowSum(row: Int): Double {
    require(row in 0 until rows) { "row ($row) out of bounds [0, $rows)" }
    var sum = 0.0
    for (p in rowPtr[row] until rowPtr[row + 1]) sum += values[p]
    return MathTolerances.canonicalizeZero(sum)
  }

  /** Extracts the main diagonal of length `min(rows, cols)`. */
  fun diagonal(): DoubleArray {
    val len = minOf(rows, cols)
    val d = DoubleArray(len)
    for (r in 0 until len) {
      val pos = colIdx.binarySearch(r, rowPtr[r], rowPtr[r + 1])
      if (pos >= 0) d[r] = values[pos]
    }
    return d
  }

  /** Computes `out = A * x` in-place into preallocated [out] (must not alias [x]). */
  fun multiplyInto(x: DoubleArray, out: DoubleArray) {
    require(x.size == cols) { "x length (${x.size}) must equal cols ($cols)" }
    require(out.size == rows) { "out length (${out.size}) must equal rows ($rows)" }
    require(x !== out) { "out must not alias x" }
    for (r in 0 until rows) {
      var sum = 0.0
      val start = rowPtr[r]
      val end = rowPtr[r + 1]
      for (p in start until end) {
        sum += values[p] * x[colIdx[p]]
      }
      out[r] = MathTolerances.canonicalizeZero(sum)
    }
  }

  /** Sparse matrix-vector multiplication `A * x`. */
  fun multiply(x: DoubleArray): DoubleArray {
    val out = DoubleArray(rows)
    multiplyInto(x, out)
    return out
  }

  /** Sparse transpose matrix-vector multiplication `Aᵀ * x`. */
  fun multiplyTranspose(x: DoubleArray): DoubleArray {
    require(x.size == rows) { "x length (${x.size}) must equal rows ($rows)" }
    val out = DoubleArray(cols)
    for (r in 0 until rows) {
      val xr = x[r]
      if (xr == 0.0) continue
      for (p in rowPtr[r] until rowPtr[r + 1]) {
        out[colIdx[p]] += values[p] * xr
      }
    }
    for (c in out.indices) if (out[c] == 0.0) out[c] = 0.0
    return out
  }

  /** Returns `scalar * this`, preserving sparsity structure (drops zeros if `scalar == 0.0`). */
  fun scale(scalar: Double): SparseCsrMatrix {
    MathTolerances.requireFinite(scalar, "scalar")
    if (scalar == 0.0 || nnz == 0) return zeros(rows, cols)
    val out = DoubleArray(nnz) { i ->
      val v = values[i] * scalar
      require(v.isFinite()) { "CSR scaling overflowed at entry $i" }
      MathTolerances.canonicalizeZero(v)
    }
    return SparseCsrMatrix(rows, cols, rowPtr.copyOf(), colIdx.copyOf(), out)
  }

  /** Computes `this + alpha * other` strictly in sparse CSR format. */
  fun addScaled(other: SparseCsrMatrix, alpha: Double = 1.0, dropZeroTol: Double = 0.0): SparseCsrMatrix {
    require(rows == other.rows && cols == other.cols) {
      "CSR add dimension mismatch: ${rows}x$cols vs ${other.rows}x${other.cols}"
    }
    MathTolerances.requireFinite(alpha, "alpha")
    MathTolerances.requireNonNegative(dropZeroTol, "dropZeroTol")
    if (alpha == 0.0) return this

    val newRowPtr = IntArray(rows + 1)
    val cap = minOf(MAX_NNZ, nnz + other.nnz)
    var outCols = IntArray(cap)
    var outVals = DoubleArray(cap)
    var cursor = 0

    for (r in 0 until rows) {
      var p1 = rowPtr[r]
      val e1 = rowPtr[r + 1]
      var p2 = other.rowPtr[r]
      val e2 = other.rowPtr[r + 1]
      while (p1 < e1 || p2 < e2) {
        val c: Int
        val v: Double
        if (p2 >= e2 || (p1 < e1 && colIdx[p1] < other.colIdx[p2])) {
          c = colIdx[p1]
          v = values[p1]
          p1++
        } else if (p1 >= e1 || other.colIdx[p2] < colIdx[p1]) {
          c = other.colIdx[p2]
          v = alpha * other.values[p2]
          p2++
        } else {
          c = colIdx[p1]
          v = values[p1] + alpha * other.values[p2]
          p1++
          p2++
        }
        require(v.isFinite()) { "CSR addScaled overflowed at row $r, col $c" }
        if (abs(v) > dropZeroTol) {
          if (cursor == outCols.size) {
            require(cursor < MAX_NNZ) { "Result exceeds MAX_NNZ ($MAX_NNZ)" }
            val newSize = minOf(MAX_NNZ, max(16, outCols.size * 2))
            outCols = outCols.copyOf(newSize)
            outVals = outVals.copyOf(newSize)
          }
          outCols[cursor] = c
          outVals[cursor] = MathTolerances.canonicalizeZero(v)
          cursor++
        }
      }
      newRowPtr[r + 1] = cursor
    }
    return SparseCsrMatrix(rows, cols, newRowPtr, outCols.copyOf(cursor), outVals.copyOf(cursor))
  }

  operator fun plus(other: SparseCsrMatrix): SparseCsrMatrix = addScaled(other, 1.0)
  operator fun minus(other: SparseCsrMatrix): SparseCsrMatrix = addScaled(other, -1.0)

  /** Exact `O(rows + cols + nnz)` CSR transpose yielding sorted columns per row. */
  fun transpose(): SparseCsrMatrix {
    val tRowPtr = IntArray(cols + 1)
    for (p in 0 until nnz) tRowPtr[colIdx[p] + 1]++
    for (c in 0 until cols) tRowPtr[c + 1] += tRowPtr[c]

    val writePos = tRowPtr.copyOf(cols)
    val tColIdx = IntArray(nnz)
    val tValues = DoubleArray(nnz)
    for (r in 0 until rows) {
      for (p in rowPtr[r] until rowPtr[r + 1]) {
        val c = colIdx[p]
        val dst = writePos[c]++
        tColIdx[dst] = r
        tValues[dst] = values[p]
      }
    }
    return SparseCsrMatrix(cols, rows, tRowPtr, tColIdx, tValues)
  }

  /** Maximum entry magnitude `max |A_ij|`. */
  fun normMax(): Double {
    var m = 0.0
    for (v in values) {
      val a = abs(v)
      if (a > m) m = a
    }
    return m
  }

  /** Induced infinity-norm (maximum absolute row sum). */
  fun normInf(): Double {
    var maxSum = 0.0
    for (r in 0 until rows) {
      var s = 0.0
      for (p in rowPtr[r] until rowPtr[r + 1]) s += abs(values[p])
      if (s > maxSum) maxSum = s
    }
    return maxSum
  }

  /** Induced 1-norm (maximum absolute column sum). */
  fun norm1(): Double {
    val colSums = DoubleArray(cols)
    for (p in 0 until nnz) colSums[colIdx[p]] += abs(values[p])
    var maxSum = 0.0
    for (s in colSums) if (s > maxSum) maxSum = s
    return maxSum
  }

  /** Overflow-safe Frobenius norm `√(Σ A_ij²)`. */
  fun normFrobenius(): Double {
    val scale = normMax()
    if (scale == 0.0) return 0.0
    var sum = 0.0
    for (v in values) {
      val s = v / scale
      sum += s * s
    }
    return scale * sqrt(sum)
  }

  /**
   * Computes `max |A_ij - A_ji|` without materializing a full dense or transposed copy for
   * symmetric checks. Returns `+Infinity` if non-square.
   */
  fun symmetryError(): Double {
    if (!isSquare) return Double.POSITIVE_INFINITY
    var maxErr = 0.0
    for (r in 0 until rows) {
      for (p in rowPtr[r] until rowPtr[r + 1]) {
        val c = colIdx[p]
        if (c == r) continue
        val revPos = colIdx.binarySearch(r, rowPtr[c], rowPtr[c + 1])
        val other = if (revPos >= 0) values[revPos] else 0.0
        maxErr = max(maxErr, abs(values[p] - other))
      }
    }
    return maxErr
  }

  fun isSymmetric(absTol: Double = 1e-12, relTol: Double = 1e-12): Boolean =
    isSquare && symmetryError() <= absTol + relTol * normMax()

  override fun toString(): String = "SparseCsrMatrix(${rows}x$cols, nnz=$nnz)"

  companion object {
    const val MAX_NNZ: Int = 5_000_000

    /** Creates an empty `rows × cols` CSR matrix. */
    fun zeros(rows: Int, cols: Int): SparseCsrMatrix {
      require(rows >= 1 && cols >= 1) { "Matrix dimensions must be positive, got ${rows}x$cols" }
      return SparseCsrMatrix(rows, cols, IntArray(rows + 1), IntArray(0), DoubleArray(0))
    }

    /** Creates a square identity CSR matrix of order [size]. */
    fun identity(size: Int): SparseCsrMatrix {
      require(size >= 1) { "size must be >= 1, got $size" }
      return SparseCsrMatrix(
        rows = size,
        cols = size,
        rowPtr = IntArray(size + 1) { it },
        colIdx = IntArray(size) { it },
        values = DoubleArray(size) { 1.0 },
      )
    }

    /** Creates a square diagonal CSR matrix from [entries], omitting exact zeros by default. */
    fun diagonal(entries: DoubleArray, dropZeros: Boolean = true): SparseCsrMatrix {
      require(entries.isNotEmpty()) { "entries must not be empty" }
      val n = entries.size
      val rowPtr = IntArray(n + 1)
      val cols = IntArray(n)
      val vals = DoubleArray(n)
      var k = 0
      for (i in 0 until n) {
        val v = MathTolerances.canonicalizeZero(MathTolerances.requireFinite(entries[i], "entries[$i]"))
        if (!dropZeros || v != 0.0) {
          cols[k] = i
          vals[k] = v
          k++
        }
        rowPtr[i + 1] = k
      }
      return SparseCsrMatrix(n, n, rowPtr, cols.copyOf(k), vals.copyOf(k))
    }

    /**
     * Builds a canonical CSR matrix from unsorted coordinate [triplets].
     *
     * Duplicate `(row, col)` entries are summed; exact zeros (or entries with `|v| <= zeroDropTol`
     * when [dropZeros] is true) are omitted.
     */
    fun fromTriplets(
      rows: Int,
      cols: Int,
      triplets: List<SparseTriplet>,
      dropZeros: Boolean = true,
      zeroDropTol: Double = 0.0,
    ): SparseResult<SparseCsrMatrix> {
      if (rows < 1 || cols < 1) {
        return SparseResult.Err(SparseFailure.InvalidInput("Dimensions must be positive, got ${rows}x$cols"))
      }
      if (!zeroDropTol.isFinite() || zeroDropTol < 0.0) {
        return SparseResult.Err(SparseFailure.InvalidInput("zeroDropTol must be finite and >= 0"))
      }
      if (triplets.size > MAX_NNZ) {
        return SparseResult.Err(SparseFailure.LimitExceeded("Triplet count ${triplets.size} exceeds MAX_NNZ ($MAX_NNZ)"))
      }
      if (triplets.isEmpty()) {
        return SparseResult.Ok(zeros(rows, cols))
      }

      val rowCounts = IntArray(rows)
      for (t in triplets) {
        if (t.row !in 0 until rows || t.col !in 0 until cols) {
          return SparseResult.Err(
            SparseFailure.InvalidIndex("Triplet (${t.row}, ${t.col}) out of bounds for ${rows}x$cols"),
          )
        }
        if (!t.value.isFinite()) {
          return SparseResult.Err(
            SparseFailure.NonFiniteInput("Non-finite triplet value at (${t.row}, ${t.col}): ${t.value}"),
          )
        }
        rowCounts[t.row]++
      }

      // Bucket triplets by row via counting sort
      val bucketPtr = IntArray(rows + 1)
      for (r in 0 until rows) bucketPtr[r + 1] = bucketPtr[r] + rowCounts[r]
      val writePos = bucketPtr.copyOf(rows)
      val tmpCols = IntArray(triplets.size)
      val tmpVals = DoubleArray(triplets.size)
      for (t in triplets) {
        val dst = writePos[t.row]++
        tmpCols[dst] = t.col
        tmpVals[dst] = t.value
      }

      val outRowPtr = IntArray(rows + 1)
      val outCols = IntArray(triplets.size)
      val outVals = DoubleArray(triplets.size)
      var outCursor = 0

      for (r in 0 until rows) {
        val start = bucketPtr[r]
        val end = bucketPtr[r + 1]
        if (start < end) {
          sortPairRange(tmpCols, tmpVals, start, end - 1)
          var i = start
          while (i < end) {
            val c = tmpCols[i]
            var sum = tmpVals[i]
            i++
            while (i < end && tmpCols[i] == c) {
              sum += tmpVals[i]
              i++
            }
            if (!sum.isFinite()) {
              return SparseResult.Err(SparseFailure.NonFiniteOutput("Summed duplicate entry overflowed at ($r, $c)"))
            }
            if (!dropZeros || abs(sum) > zeroDropTol) {
              outCols[outCursor] = c
              outVals[outCursor] = MathTolerances.canonicalizeZero(sum)
              outCursor++
            }
          }
        }
        outRowPtr[r + 1] = outCursor
      }

      return SparseResult.Ok(
        SparseCsrMatrix(rows, cols, outRowPtr, outCols.copyOf(outCursor), outVals.copyOf(outCursor)),
      )
    }

    /**
     * Builds a validated CSR matrix from raw arrays with defensive copying.
     *
     * Rejects mismatched lengths, non-monotonic `rowPtr`, out-of-range/unsorted/duplicate
     * column indices, and non-finite values.
     */
    fun fromRawCsr(
      rows: Int,
      cols: Int,
      rowPtr: IntArray,
      colIdx: IntArray,
      values: DoubleArray,
    ): SparseResult<SparseCsrMatrix> {
      if (rows < 1 || cols < 1) {
        return SparseResult.Err(SparseFailure.InvalidInput("Dimensions must be positive, got ${rows}x$cols"))
      }
      if (rowPtr.size != rows + 1) {
        return SparseResult.Err(SparseFailure.StructuralError("rowPtr length (${rowPtr.size}) must equal rows + 1 (${rows + 1})"))
      }
      if (colIdx.size != values.size) {
        return SparseResult.Err(SparseFailure.StructuralError("colIdx (${colIdx.size}) and values (${values.size}) lengths must match"))
      }
      if (values.size > MAX_NNZ) {
        return SparseResult.Err(SparseFailure.LimitExceeded("nnz (${values.size}) exceeds MAX_NNZ ($MAX_NNZ)"))
      }
      if (rowPtr[0] != 0 || rowPtr[rows] != values.size) {
        return SparseResult.Err(
          SparseFailure.StructuralError("rowPtr endpoints must be [0, ${values.size}], got [${rowPtr[0]}, ${rowPtr[rows]}]"),
        )
      }
      for (r in 0 until rows) {
        val start = rowPtr[r]
        val end = rowPtr[r + 1]
        if (end < start) {
          return SparseResult.Err(SparseFailure.StructuralError("rowPtr is not non-decreasing at row $r"))
        }
        var prevCol = -1
        for (p in start until end) {
          val c = colIdx[p]
          if (c !in 0 until cols) {
            return SparseResult.Err(SparseFailure.InvalidIndex("colIdx[$p]=$c out of bounds [0, $cols)"))
          }
          if (c <= prevCol) {
            return SparseResult.Err(SparseFailure.StructuralError("Row $r columns must be strictly ascending (got $c after $prevCol)"))
          }
          if (!values[p].isFinite()) {
            return SparseResult.Err(SparseFailure.NonFiniteInput("Non-finite value at row $r, col $c"))
          }
          prevCol = c
        }
      }
      val vCopy = DoubleArray(values.size) { i -> MathTolerances.canonicalizeZero(values[i]) }
      return SparseResult.Ok(SparseCsrMatrix(rows, cols, rowPtr.copyOf(), colIdx.copyOf(), vCopy))
    }

    internal fun sortPairRange(keys: IntArray, vals: DoubleArray, left: Int, right: Int) {
      if (left >= right) return
      // Insertion sort for short CSR rows (typical 5-point stencil has <= 5 entries)
      if (right - left <= 16) {
        for (i in (left + 1)..right) {
          val k = keys[i]
          val v = vals[i]
          var j = i - 1
          while (j >= left && keys[j] > k) {
            keys[j + 1] = keys[j]
            vals[j + 1] = vals[j]
            j--
          }
          keys[j + 1] = k
          vals[j + 1] = v
        }
        return
      }
      val pivot = keys[(left + right) ushr 1]
      var i = left
      var j = right
      while (i <= j) {
        while (keys[i] < pivot) i++
        while (keys[j] > pivot) j--
        if (i <= j) {
          val tk = keys[i]; keys[i] = keys[j]; keys[j] = tk
          val tv = vals[i]; vals[i] = vals[j]; vals[j] = tv
          i++
          j--
        }
      }
      if (left < j) sortPairRange(keys, vals, left, j)
      if (i < right) sortPairRange(keys, vals, i, right)
    }
  }
}

/**
 * Immutable complex Compressed Sparse Row (CSR) matrix using split SoA arrays (`re`, `im`) to
 * avoid per-element object allocation inside sparse matrix-vector products and Krylov loops.
 */
class ComplexCsrMatrix private constructor(
  val rows: Int,
  val cols: Int,
  private val rowPtr: IntArray,
  private val colIdx: IntArray,
  private val re: DoubleArray,
  private val im: DoubleArray,
) {
  val nnz: Int get() = re.size
  val isSquare: Boolean get() = rows == cols

  fun copyRowPtr(): IntArray = rowPtr.copyOf()
  fun copyColIdx(): IntArray = colIdx.copyOf()
  fun copyRe(): DoubleArray = re.copyOf()
  fun copyIm(): DoubleArray = im.copyOf()

  operator fun get(row: Int, col: Int): Complex {
    require(row in 0 until rows) { "row ($row) out of bounds [0, $rows)" }
    require(col in 0 until cols) { "col ($col) out of bounds [0, $cols)" }
    val pos = colIdx.binarySearch(col, rowPtr[row], rowPtr[row + 1])
    return if (pos >= 0) Complex(re[pos], im[pos]) else Complex.ZERO
  }

  /** Extracts the main diagonal into [outRe] and [outIm] (lengths must equal `min(rows, cols)`). */
  fun copyDiagonalInto(outRe: DoubleArray, outIm: DoubleArray) {
    val len = minOf(rows, cols)
    require(outRe.size == len && outIm.size == len) { "Diagonal buffer size mismatch" }
    for (r in 0 until len) {
      val pos = colIdx.binarySearch(r, rowPtr[r], rowPtr[r + 1])
      if (pos >= 0) {
        outRe[r] = re[pos]
        outIm[r] = im[pos]
      } else {
        outRe[r] = 0.0
        outIm[r] = 0.0
      }
    }
  }

  /** Computes `out = A * x` in split real/imag arrays (must not alias input arrays). */
  fun multiplyInto(xRe: DoubleArray, xIm: DoubleArray, outRe: DoubleArray, outIm: DoubleArray) {
    require(xRe.size == cols && xIm.size == cols) { "Input vector size mismatch" }
    require(outRe.size == rows && outIm.size == rows) { "Output vector size mismatch" }
    require(outRe !== xRe && outIm !== xIm) { "Output arrays must not alias inputs" }
    for (r in 0 until rows) {
      var sr = 0.0
      var si = 0.0
      val start = rowPtr[r]
      val end = rowPtr[r + 1]
      for (p in start until end) {
        val c = colIdx[p]
        val ar = re[p]
        val ai = im[p]
        val xr = xRe[c]
        val xi = xIm[c]
        sr += ar * xr - ai * xi
        si += ar * xi + ai * xr
      }
      outRe[r] = MathTolerances.canonicalizeZero(sr)
      outIm[r] = MathTolerances.canonicalizeZero(si)
    }
  }

  fun multiply(x: Array<Complex>): Array<Complex> {
    require(x.size == cols) { "x length (${x.size}) must equal cols ($cols)" }
    val xRe = DoubleArray(cols) { x[it].re }
    val xIm = DoubleArray(cols) { x[it].im }
    val oRe = DoubleArray(rows)
    val oIm = DoubleArray(rows)
    multiplyInto(xRe, xIm, oRe, oIm)
    return Array(rows) { Complex(oRe[it], oIm[it]) }
  }

  /** Exact Hermitian adjoint `A† = (A*)ᵀ` in CSR format. */
  fun adjoint(): ComplexCsrMatrix {
    val tRowPtr = IntArray(cols + 1)
    for (p in 0 until nnz) tRowPtr[colIdx[p] + 1]++
    for (c in 0 until cols) tRowPtr[c + 1] += tRowPtr[c]
    val writePos = tRowPtr.copyOf(cols)
    val tColIdx = IntArray(nnz)
    val tRe = DoubleArray(nnz)
    val tIm = DoubleArray(nnz)
    for (r in 0 until rows) {
      for (p in rowPtr[r] until rowPtr[r + 1]) {
        val c = colIdx[p]
        val dst = writePos[c]++
        tColIdx[dst] = r
        tRe[dst] = re[p]
        tIm[dst] = MathTolerances.canonicalizeZero(-im[p])
      }
    }
    return ComplexCsrMatrix(cols, rows, tRowPtr, tColIdx, tRe, tIm)
  }

  fun hermitianError(): Double {
    if (!isSquare) return Double.POSITIVE_INFINITY
    var maxErr = 0.0
    for (r in 0 until rows) {
      for (p in rowPtr[r] until rowPtr[r + 1]) {
        val c = colIdx[p]
        if (c == r) {
          maxErr = max(maxErr, abs(im[p]))
        } else {
          val revPos = colIdx.binarySearch(r, rowPtr[c], rowPtr[c + 1])
          val oRe = if (revPos >= 0) re[revPos] else 0.0
          val oIm = if (revPos >= 0) im[revPos] else 0.0
          maxErr = max(maxErr, hypot(re[p] - oRe, im[p] + oIm))
        }
      }
    }
    return maxErr
  }

  fun normMax(): Double {
    var m = 0.0
    for (p in 0 until nnz) m = max(m, hypot(re[p], im[p]))
    return m
  }

  companion object {
    fun zeros(rows: Int, cols: Int): ComplexCsrMatrix {
      require(rows >= 1 && cols >= 1) { "Matrix dimensions must be positive" }
      return ComplexCsrMatrix(rows, cols, IntArray(rows + 1), IntArray(0), DoubleArray(0), DoubleArray(0))
    }

    /** Lifts a real [SparseCsrMatrix] into a [ComplexCsrMatrix] with zero imaginary part. */
    fun fromReal(real: SparseCsrMatrix): ComplexCsrMatrix =
      ComplexCsrMatrix(real.rows, real.cols, real.copyRowPtr(), real.copyColIdx(), real.copyValues(), DoubleArray(real.nnz))

    /** Builds a canonical [ComplexCsrMatrix] from unsorted triplets, merging duplicates and dropping zeros. */
    fun fromTriplets(
      rows: Int,
      cols: Int,
      triplets: List<ComplexSparseTriplet>,
      dropZeros: Boolean = true,
      zeroDropTol: Double = 0.0,
    ): SparseResult<ComplexCsrMatrix> {
      if (rows < 1 || cols < 1) {
        return SparseResult.Err(SparseFailure.InvalidInput("Dimensions must be positive, got ${rows}x$cols"))
      }
      if (!zeroDropTol.isFinite() || zeroDropTol < 0.0) {
        return SparseResult.Err(SparseFailure.InvalidInput("zeroDropTol must be finite and >= 0"))
      }
      if (triplets.size > SparseCsrMatrix.MAX_NNZ) {
        return SparseResult.Err(SparseFailure.LimitExceeded("Triplet count exceeds MAX_NNZ"))
      }
      if (triplets.isEmpty()) return SparseResult.Ok(zeros(rows, cols))

      val rowCounts = IntArray(rows)
      for (t in triplets) {
        if (t.row !in 0 until rows || t.col !in 0 until cols) {
          return SparseResult.Err(SparseFailure.InvalidIndex("Triplet (${t.row}, ${t.col}) out of bounds"))
        }
        if (!t.re.isFinite() || !t.im.isFinite()) {
          return SparseResult.Err(SparseFailure.NonFiniteInput("Non-finite triplet at (${t.row}, ${t.col})"))
        }
        rowCounts[t.row]++
      }

      val bucketPtr = IntArray(rows + 1)
      for (r in 0 until rows) bucketPtr[r + 1] = bucketPtr[r] + rowCounts[r]
      val writePos = bucketPtr.copyOf(rows)
      val tmpCols = IntArray(triplets.size)
      val tmpRe = DoubleArray(triplets.size)
      val tmpIm = DoubleArray(triplets.size)
      for (t in triplets) {
        val dst = writePos[t.row]++
        tmpCols[dst] = t.col
        tmpRe[dst] = t.re
        tmpIm[dst] = t.im
      }

      val outRowPtr = IntArray(rows + 1)
      val outCols = IntArray(triplets.size)
      val outRe = DoubleArray(triplets.size)
      val outIm = DoubleArray(triplets.size)
      var outCursor = 0

      for (r in 0 until rows) {
        val start = bucketPtr[r]
        val end = bucketPtr[r + 1]
        if (start < end) {
          sortComplexPairRange(tmpCols, tmpRe, tmpIm, start, end - 1)
          var i = start
          while (i < end) {
            val c = tmpCols[i]
            var sr = tmpRe[i]
            var si = tmpIm[i]
            i++
            while (i < end && tmpCols[i] == c) {
              sr += tmpRe[i]
              si += tmpIm[i]
              i++
            }
            if (!sr.isFinite() || !si.isFinite()) {
              return SparseResult.Err(SparseFailure.NonFiniteOutput("Duplicate merge overflowed at ($r, $c)"))
            }
            if (!dropZeros || hypot(sr, si) > zeroDropTol) {
              outCols[outCursor] = c
              outRe[outCursor] = MathTolerances.canonicalizeZero(sr)
              outIm[outCursor] = MathTolerances.canonicalizeZero(si)
              outCursor++
            }
          }
        }
        outRowPtr[r + 1] = outCursor
      }
      return SparseResult.Ok(
        ComplexCsrMatrix(rows, cols, outRowPtr, outCols.copyOf(outCursor), outRe.copyOf(outCursor), outIm.copyOf(outCursor)),
      )
    }

    private fun sortComplexPairRange(cols: IntArray, re: DoubleArray, im: DoubleArray, left: Int, right: Int) {
      if (left >= right) return
      if (right - left <= 16) {
        for (i in (left + 1)..right) {
          val k = cols[i]
          val vr = re[i]
          val vi = im[i]
          var j = i - 1
          while (j >= left && cols[j] > k) {
            cols[j + 1] = cols[j]
            re[j + 1] = re[j]
            im[j + 1] = im[j]
            j--
          }
          cols[j + 1] = k
          re[j + 1] = vr
          im[j + 1] = vi
        }
        return
      }
      val pivot = cols[(left + right) ushr 1]
      var i = left
      var j = right
      while (i <= j) {
        while (cols[i] < pivot) i++
        while (cols[j] > pivot) j--
        if (i <= j) {
          val tk = cols[i]; cols[i] = cols[j]; cols[j] = tk
          val tr = re[i]; re[i] = re[j]; re[j] = tr
          val ti = im[i]; im[i] = im[j]; im[j] = ti
          i++
          j--
        }
      }
      if (left < j) sortComplexPairRange(cols, re, im, left, j)
      if (i < right) sortComplexPairRange(cols, re, im, i, right)
    }
  }
}
