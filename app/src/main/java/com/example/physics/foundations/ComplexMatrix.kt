package com.example.physics.foundations

import com.example.physics.math.Complex
import com.example.physics.math.DenseMatrix
import com.example.physics.math.MathTolerances
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/** Typed failure taxonomy for EF-4 complex linear algebra and quantum-operator routines. */
sealed interface ComplexLaFailure {
  data class InvalidInput(val detail: String) : ComplexLaFailure
  data class DimensionMismatch(val detail: String) : ComplexLaFailure
  data class NonFiniteInput(val detail: String) : ComplexLaFailure
  data class NonFiniteOutput(val detail: String) : ComplexLaFailure
  data class SingularMatrix(val step: Int, val pivotAbs: Double, val threshold: Double, val detail: String) : ComplexLaFailure
  data class NotHermitian(val maxError: Double, val tolerance: Double) : ComplexLaFailure
  data class EigenSolverError(val detail: String) : ComplexLaFailure
  data class LimitExceeded(val detail: String) : ComplexLaFailure
}

/** Result wrapper shared across EF-4 complex linear algebra operations. */
sealed interface ComplexLaResult<out T> {
  data class Ok<T>(val value: T) : ComplexLaResult<T>
  data class Err(val failure: ComplexLaFailure) : ComplexLaResult<Nothing>
}

/** Selects which subsystem to trace out in a bipartite partial trace `H_A ⊗ H_B`. */
enum class Subsystem {
  /** Trace out subsystem `A`, returning reduced operator on `H_B` (`dimB × dimB`). */
  A,

  /** Trace out subsystem `B`, returning reduced operator on `H_A` (`dimA × dimA`). */
  B,
}

/**
 * Immutable rectangular complex matrix (`rows × cols`) backed by a private interleaved row-major
 * [DoubleArray] (`re` at `2 * (r * cols + c)`, `im` at `2 * (r * cols + c) + 1`).
 *
 * Contracts:
 * - Zero Android, Compose, or external dependencies; reuses [Complex] and [DenseMatrix].
 * - Positive dimensions only, guarded by [MAX_ELEMENTS].
 * - Defensive copies on all constructor and accessor array boundaries; internal backing array is
 *   never exposed.
 * - Signed zero (`-0.0`) is canonicalized to `+0.0`.
 * - Non-finite entries (`NaN`, `±Infinity`) are rejected explicitly.
 * - Structural predicates (`isHermitian`, `isUnitary`, `isNormal`, etc.) use explicit
 *   scale-aware tolerances `absTol + relTol * maxEntry`.
 */
class ComplexMatrix private constructor(
  val rows: Int,
  val cols: Int,
  private val data: DoubleArray,
) {
  val elementCount: Int get() = rows * cols
  val isSquare: Boolean get() = rows == cols

  /** Zero-based element access returning [Complex]. Throws [IllegalArgumentException] if out of bounds. */
  operator fun get(row: Int, col: Int): Complex {
    require(row in 0 until rows) { "row ($row) out of bounds [0, $rows)" }
    require(col in 0 until cols) { "col ($col) out of bounds [0, $cols)" }
    val idx = (row * cols + col) shl 1
    return Complex(data[idx], data[idx + 1])
  }

  internal fun reAt(row: Int, col: Int): Double = data[(row * cols + col) shl 1]
  internal fun imAt(row: Int, col: Int): Double = data[((row * cols + col) shl 1) + 1]

  /** Returns a defensive copy of the interleaved row-major backing array. */
  fun copyInterleavedData(): DoubleArray = data.copyOf()

  /** Returns a defensive copy of column [col]. */
  fun copyColumn(col: Int): Array<Complex> {
    require(col in 0 until cols) { "col ($col) out of bounds [0, $cols)" }
    return Array(rows) { r ->
      val idx = (r * cols + col) shl 1
      Complex(data[idx], data[idx + 1])
    }
  }

  /** Returns a defensive copy of row [row]. */
  fun copyRow(row: Int): Array<Complex> {
    require(row in 0 until rows) { "row ($row) out of bounds [0, $rows)" }
    val base = (row * cols) shl 1
    return Array(cols) { c -> Complex(data[base + (c shl 1)], data[base + (c shl 1) + 1]) }
  }

  /** Extracts the real part as a [DenseMatrix]. */
  fun realPart(): DenseMatrix {
    val re = DoubleArray(elementCount) { i -> data[i shl 1] }
    return (DenseMatrix.fromRowMajor(rows, cols, re) as com.example.physics.math.LinearAlgebraResult.Ok).value
  }

  /** Extracts the imaginary part as a [DenseMatrix]. */
  fun imagPart(): DenseMatrix {
    val im = DoubleArray(elementCount) { i -> data[(i shl 1) + 1] }
    return (DenseMatrix.fromRowMajor(rows, cols, im) as com.example.physics.math.LinearAlgebraResult.Ok).value
  }

  // ---------------------------------------------------------------------------
  // Arithmetic
  // ---------------------------------------------------------------------------

  operator fun unaryMinus(): ComplexMatrix {
    val out = DoubleArray(data.size) { i -> MathTolerances.canonicalizeZero(-data[i]) }
    return ComplexMatrix(rows, cols, out)
  }

  operator fun plus(other: ComplexMatrix): ComplexMatrix {
    require(rows == other.rows && cols == other.cols) {
      "Matrix add dimension mismatch: ${rows}x$cols vs ${other.rows}x${other.cols}"
    }
    val out = DoubleArray(data.size) { i ->
      val v = data[i] + other.data[i]
      require(v.isFinite()) { "Matrix addition overflowed at slot $i" }
      MathTolerances.canonicalizeZero(v)
    }
    return ComplexMatrix(rows, cols, out)
  }

  operator fun minus(other: ComplexMatrix): ComplexMatrix {
    require(rows == other.rows && cols == other.cols) {
      "Matrix subtract dimension mismatch: ${rows}x$cols vs ${other.rows}x${other.cols}"
    }
    val out = DoubleArray(data.size) { i ->
      val v = data[i] - other.data[i]
      require(v.isFinite()) { "Matrix subtraction overflowed at slot $i" }
      MathTolerances.canonicalizeZero(v)
    }
    return ComplexMatrix(rows, cols, out)
  }

  /** Multiplies every entry by real scalar [scalar]. */
  fun scale(scalar: Double): ComplexMatrix {
    require(scalar.isFinite()) { "scalar must be finite, got $scalar" }
    val out = DoubleArray(data.size) { i ->
      val v = data[i] * scalar
      require(v.isFinite()) { "Matrix scaling overflowed" }
      MathTolerances.canonicalizeZero(v)
    }
    return ComplexMatrix(rows, cols, out)
  }

  /** Multiplies every entry by complex scalar [scalar]. */
  fun scale(scalar: Complex): ComplexMatrix {
    require(scalar.isFinite) { "complex scalar must be finite, got $scalar" }
    val sr = scalar.re
    val si = scalar.im
    val out = DoubleArray(data.size)
    var i = 0
    while (i < data.size) {
      val ar = data[i]
      val ai = data[i + 1]
      val re = ar * sr - ai * si
      val im = ar * si + ai * sr
      require(re.isFinite() && im.isFinite()) { "Complex scaling overflowed" }
      out[i] = MathTolerances.canonicalizeZero(re)
      out[i + 1] = MathTolerances.canonicalizeZero(im)
      i += 2
    }
    return ComplexMatrix(rows, cols, out)
  }

  /** Complex matrix multiplication `this * other` (`(m×k) * (k×n) -> (m×n)`). */
  operator fun times(other: ComplexMatrix): ComplexMatrix {
    require(cols == other.rows) {
      "Matrix multiply dimension mismatch: ${rows}x$cols * ${other.rows}x${other.cols}"
    }
    val m = rows
    val kDim = cols
    val n = other.cols
    val out = DoubleArray((m * n) shl 1)
    for (r in 0 until m) {
      val rOff = r * kDim
      val outRow = r * n
      for (k in 0 until kDim) {
        val aIdx = (rOff + k) shl 1
        val ar = data[aIdx]
        val ai = data[aIdx + 1]
        if (ar == 0.0 && ai == 0.0) continue
        val bRow = k * n
        for (c in 0 until n) {
          val bIdx = (bRow + c) shl 1
          val br = other.data[bIdx]
          val bi = other.data[bIdx + 1]
          val oIdx = (outRow + c) shl 1
          out[oIdx] += ar * br - ai * bi
          out[oIdx + 1] += ar * bi + ai * br
        }
      }
    }
    for (i in out.indices) {
      require(out[i].isFinite()) { "Matrix multiplication overflowed" }
      if (out[i] == 0.0) out[i] = 0.0
    }
    return ComplexMatrix(m, n, out)
  }

  /** Matrix-vector product `A * v` (`(m×n) * n -> m`). */
  fun multiplyVector(vector: Array<Complex>): Array<Complex> {
    require(vector.size == cols) { "Vector length (${vector.size}) must match cols ($cols)" }
    for (i in vector.indices) {
      require(vector[i].isFinite) { "Non-finite vector entry at $i: ${vector[i]}" }
    }
    return Array(rows) { r ->
      var sr = 0.0
      var si = 0.0
      val rowOff = r * cols
      for (c in 0 until cols) {
        val idx = (rowOff + c) shl 1
        val ar = data[idx]
        val ai = data[idx + 1]
        val v = vector[c]
        sr += ar * v.re - ai * v.im
        si += ar * v.im + ai * v.re
      }
      require(sr.isFinite() && si.isFinite()) { "Matrix-vector multiply overflowed at row $r" }
      Complex(MathTolerances.canonicalizeZero(sr), MathTolerances.canonicalizeZero(si))
    }
  }

  /** Ordinary transpose `Aᵀ` (without conjugation). */
  fun transpose(): ComplexMatrix {
    val out = DoubleArray(data.size)
    for (r in 0 until rows) {
      for (c in 0 until cols) {
        val src = (r * cols + c) shl 1
        val dst = (c * rows + r) shl 1
        out[dst] = data[src]
        out[dst + 1] = data[src + 1]
      }
    }
    return ComplexMatrix(cols, rows, out)
  }

  /** Entrywise complex conjugate `A*`. */
  fun conjugate(): ComplexMatrix {
    val out = DoubleArray(data.size)
    var i = 0
    while (i < data.size) {
      out[i] = data[i]
      out[i + 1] = MathTolerances.canonicalizeZero(-data[i + 1])
      i += 2
    }
    return ComplexMatrix(rows, cols, out)
  }

  /** Conjugate transpose (Hermitian adjoint) `A† = (A*)ᵀ`. */
  fun adjoint(): ComplexMatrix {
    val out = DoubleArray(data.size)
    for (r in 0 until rows) {
      for (c in 0 until cols) {
        val src = (r * cols + c) shl 1
        val dst = (c * rows + r) shl 1
        out[dst] = data[src]
        out[dst + 1] = MathTolerances.canonicalizeZero(-data[src + 1])
      }
    }
    return ComplexMatrix(cols, rows, out)
  }

  /** Trace `tr(A) = Σ A_ii` (square matrices only). */
  fun trace(): Complex {
    require(isSquare) { "trace requires square matrix, got ${rows}x$cols" }
    var sr = 0.0
    var si = 0.0
    for (i in 0 until rows) {
      val idx = (i * cols + i) shl 1
      sr += data[idx]
      si += data[idx + 1]
    }
    return Complex(MathTolerances.canonicalizeZero(sr), MathTolerances.canonicalizeZero(si))
  }

  /** Frobenius inner product `⟨this, other⟩_F = tr(this† * other)`. */
  fun frobeniusInnerProduct(other: ComplexMatrix): Complex {
    require(rows == other.rows && cols == other.cols) { "Dimension mismatch for inner product" }
    var sr = 0.0
    var si = 0.0
    var i = 0
    while (i < data.size) {
      val ar = data[i]
      val ai = data[i + 1]
      val br = other.data[i]
      val bi = other.data[i + 1]
      sr += ar * br + ai * bi
      si += ar * bi - ai * br
      i += 2
    }
    return Complex(MathTolerances.canonicalizeZero(sr), MathTolerances.canonicalizeZero(si))
  }

  // ---------------------------------------------------------------------------
  // Norms
  // ---------------------------------------------------------------------------

  /** Maximum entry modulus `max_{i,j} |A_ij|`. */
  fun normMax(): Double {
    var m = 0.0
    var i = 0
    while (i < data.size) {
      val a = hypot(data[i], data[i + 1])
      if (a > m) m = a
      i += 2
    }
    return m
  }

  /** Induced 1-norm (maximum absolute column sum). */
  fun norm1(): Double {
    var maxSum = 0.0
    for (c in 0 until cols) {
      var colSum = 0.0
      for (r in 0 until rows) {
        val idx = (r * cols + c) shl 1
        colSum += hypot(data[idx], data[idx + 1])
      }
      if (colSum > maxSum) maxSum = colSum
    }
    return maxSum
  }

  /** Induced infinity-norm (maximum absolute row sum). */
  fun normInf(): Double {
    var maxSum = 0.0
    for (r in 0 until rows) {
      var rowSum = 0.0
      val rowOff = r * cols
      for (c in 0 until cols) {
        val idx = (rowOff + c) shl 1
        rowSum += hypot(data[idx], data[idx + 1])
      }
      if (rowSum > maxSum) maxSum = rowSum
    }
    return maxSum
  }

  /** Overflow/underflow-safe Frobenius norm `√(Σ |A_ij|²)`. */
  fun normFrobenius(): Double {
    val maxVal = normMax()
    if (maxVal == 0.0) return 0.0
    var sum = 0.0
    var i = 0
    while (i < data.size) {
      val sr = data[i] / maxVal
      val si = data[i + 1] / maxVal
      sum += sr * sr + si * si
      i += 2
    }
    return maxVal * sqrt(sum)
  }

  // ---------------------------------------------------------------------------
  // Structural predicates
  // ---------------------------------------------------------------------------

  fun isApproxEqual(
    other: ComplexMatrix,
    absTol: Double = 1e-12,
    relTol: Double = 1e-12,
  ): Boolean {
    if (rows != other.rows || cols != other.cols) return false
    val scale = max(normMax(), other.normMax())
    val tol = absTol + relTol * scale
    for (i in data.indices) {
      if (abs(data[i] - other.data[i]) > tol) return false
    }
    return true
  }

  fun hermitianError(): Double {
    if (!isSquare) return Double.POSITIVE_INFINITY
    var maxErr = 0.0
    for (r in 0 until rows) {
      maxErr = max(maxErr, abs(imAt(r, r)))
      for (c in (r + 1) until cols) {
        val dr = reAt(r, c) - reAt(c, r)
        val di = imAt(r, c) + imAt(c, r)
        maxErr = max(maxErr, hypot(dr, di))
      }
    }
    return maxErr
  }

  fun isHermitian(absTol: Double = 1e-12, relTol: Double = 1e-12): Boolean =
    isSquare && hermitianError() <= absTol + relTol * normMax()

  fun isSkewHermitian(absTol: Double = 1e-12, relTol: Double = 1e-12): Boolean {
    if (!isSquare) return false
    val tol = absTol + relTol * normMax()
    for (r in 0 until rows) {
      if (abs(reAt(r, r)) > tol) return false
      for (c in (r + 1) until cols) {
        val dr = reAt(r, c) + reAt(c, r)
        val di = imAt(r, c) - imAt(c, r)
        if (hypot(dr, di) > tol) return false
      }
    }
    return true
  }

  fun isSymmetric(absTol: Double = 1e-12, relTol: Double = 1e-12): Boolean {
    if (!isSquare) return false
    val tol = absTol + relTol * normMax()
    for (r in 0 until rows) {
      for (c in (r + 1) until cols) {
        val dr = reAt(r, c) - reAt(c, r)
        val di = imAt(r, c) - imAt(c, r)
        if (hypot(dr, di) > tol) return false
      }
    }
    return true
  }

  fun unitarityError(): Double {
    if (!isSquare) return Double.POSITIVE_INFINITY
    val eye = identity(rows)
    return (adjoint() * this - eye).normFrobenius()
  }

  fun isUnitary(absTol: Double = 1e-11, relTol: Double = 1e-11): Boolean =
    isSquare && unitarityError() <= absTol + relTol * max(1.0, normFrobenius())

  fun isNormal(absTol: Double = 1e-11, relTol: Double = 1e-11): Boolean {
    if (!isSquare) return false
    val adj = adjoint()
    val diff = (this * adj - adj * this).normFrobenius()
    val scale = normFrobenius()
    return diff <= absTol + relTol * scale * scale
  }

  fun isDiagonal(absTol: Double = 1e-12, relTol: Double = 1e-12): Boolean {
    val tol = absTol + relTol * normMax()
    for (r in 0 until rows) {
      for (c in 0 until cols) {
        if (r != c && hypot(reAt(r, c), imAt(r, c)) > tol) return false
      }
    }
    return true
  }

  // ---------------------------------------------------------------------------
  // Tensor & bipartite quantum operations
  // ---------------------------------------------------------------------------

  /** Kronecker (tensor) product `this ⊗ other` (`(m·p) × (n·q)`). */
  fun kronecker(other: ComplexMatrix): ComplexMatrix {
    val outRows = rows * other.rows
    val outCols = cols * other.cols
    val total = outRows.toLong() * outCols.toLong()
    require(total <= MAX_ELEMENTS.toLong()) { "Kronecker product size $total exceeds MAX_ELEMENTS" }
    val out = DoubleArray((total.toInt()) shl 1)
    for (r1 in 0 until rows) {
      for (c1 in 0 until cols) {
        val aIdx = (r1 * cols + c1) shl 1
        val ar = data[aIdx]
        val ai = data[aIdx + 1]
        if (ar == 0.0 && ai == 0.0) continue
        for (r2 in 0 until other.rows) {
          val outR = r1 * other.rows + r2
          for (c2 in 0 until other.cols) {
            val outC = c1 * other.cols + c2
            val bIdx = (r2 * other.cols + c2) shl 1
            val br = other.data[bIdx]
            val bi = other.data[bIdx + 1]
            val oIdx = (outR * outCols + outC) shl 1
            out[oIdx] = MathTolerances.canonicalizeZero(ar * br - ai * bi)
            out[oIdx + 1] = MathTolerances.canonicalizeZero(ar * bi + ai * br)
          }
        }
      }
    }
    return ComplexMatrix(outRows, outCols, out)
  }

  /**
   * Partial trace of a bipartite operator on `H_A ⊗ H_B` (`rows == cols == dimA * dimB`).
   *
   * - [Subsystem.B]: returns `ρ_A = Tr_B(ρ)` of dimension `dimA × dimA`.
   * - [Subsystem.A]: returns `ρ_B = Tr_A(ρ)` of dimension `dimB × dimB`.
   */
  fun partialTrace(dimA: Int, dimB: Int, traceOut: Subsystem): ComplexMatrix {
    require(dimA >= 1 && dimB >= 1) { "Subsystem dimensions must be >= 1" }
    require(isSquare && rows == dimA * dimB) {
      "Matrix must be square of dimension dimA*dimB (${dimA * dimB}), got ${rows}x$cols"
    }
    return when (traceOut) {
      Subsystem.B -> {
        val out = DoubleArray((dimA * dimA) shl 1)
        for (i in 0 until dimA) {
          for (j in 0 until dimA) {
            var sr = 0.0
            var si = 0.0
            for (k in 0 until dimB) {
              val idx = ((i * dimB + k) * rows + (j * dimB + k)) shl 1
              sr += data[idx]
              si += data[idx + 1]
            }
            val oIdx = (i * dimA + j) shl 1
            out[oIdx] = MathTolerances.canonicalizeZero(sr)
            out[oIdx + 1] = MathTolerances.canonicalizeZero(si)
          }
        }
        ComplexMatrix(dimA, dimA, out)
      }
      Subsystem.A -> {
        val out = DoubleArray((dimB * dimB) shl 1)
        for (i in 0 until dimB) {
          for (j in 0 until dimB) {
            var sr = 0.0
            var si = 0.0
            for (k in 0 until dimA) {
              val idx = ((k * dimB + i) * rows + (k * dimB + j)) shl 1
              sr += data[idx]
              si += data[idx + 1]
            }
            val oIdx = (i * dimB + j) shl 1
            out[oIdx] = MathTolerances.canonicalizeZero(sr)
            out[oIdx + 1] = MathTolerances.canonicalizeZero(si)
          }
        }
        ComplexMatrix(dimB, dimB, out)
      }
    }
  }

  override fun toString(): String = "ComplexMatrix(${rows}x$cols)"

  companion object {
    const val MAX_ELEMENTS: Int = 1_048_576 // 1024 x 1024 guard for mobile memory

    internal fun fromOwnedInterleaved(rows: Int, cols: Int, owned: DoubleArray): ComplexMatrix {
      for (i in owned.indices) if (owned[i] == 0.0) owned[i] = 0.0
      return ComplexMatrix(rows, cols, owned)
    }

    /** Creates a matrix from defensively copied interleaved row-major `[re00, im00, re01, im01, ...]`. */
    fun fromInterleaved(rows: Int, cols: Int, interleaved: DoubleArray): ComplexMatrix {
      validateDims(rows, cols)
      val expected = (rows * cols) shl 1
      require(interleaved.size == expected) {
        "Expected $expected interleaved doubles for ${rows}x$cols, got ${interleaved.size}"
      }
      val copy = DoubleArray(expected) { i ->
        val v = interleaved[i]
        require(v.isFinite()) { "Non-finite matrix entry at interleaved index $i: $v" }
        MathTolerances.canonicalizeZero(v)
      }
      return ComplexMatrix(rows, cols, copy)
    }

    /** Creates a matrix from 2D row array of [Complex]. */
    fun fromRows(rowsData: Array<Array<Complex>>): ComplexMatrix {
      require(rowsData.isNotEmpty()) { "rowsData must not be empty" }
      val rCount = rowsData.size
      val cCount = rowsData[0].size
      validateDims(rCount, cCount)
      val out = DoubleArray((rCount * cCount) shl 1)
      for (r in 0 until rCount) {
        val row = rowsData[r]
        require(row.size == cCount) { "Ragged row $r: expected $cCount cols, got ${row.size}" }
        for (c in 0 until cCount) {
          val v = row[c]
          require(v.isFinite) { "Non-finite entry at ($r, $c): $v" }
          val idx = (r * cCount + c) shl 1
          out[idx] = MathTolerances.canonicalizeZero(v.re)
          out[idx + 1] = MathTolerances.canonicalizeZero(v.im)
        }
      }
      return ComplexMatrix(rCount, cCount, out)
    }

    /** Lifts a real [DenseMatrix] into a [ComplexMatrix] with zero imaginary part. */
    fun fromReal(real: DenseMatrix): ComplexMatrix {
      validateDims(real.rows, real.cols)
      val out = DoubleArray((real.rows * real.cols) shl 1)
      val src = real.copyData()
      for (i in src.indices) out[i shl 1] = MathTolerances.canonicalizeZero(src[i])
      return ComplexMatrix(real.rows, real.cols, out)
    }

    /** Constructs `re + i * im` from two equal-sized [DenseMatrix] instances. */
    fun fromRealAndImag(real: DenseMatrix, imag: DenseMatrix): ComplexMatrix {
      require(real.rows == imag.rows && real.cols == imag.cols) {
        "Real (${real.rows}x${real.cols}) and imag (${imag.rows}x${imag.cols}) dimensions must match"
      }
      validateDims(real.rows, real.cols)
      val rData = real.copyData()
      val iData = imag.copyData()
      val out = DoubleArray((real.rows * real.cols) shl 1)
      for (i in rData.indices) {
        out[i shl 1] = MathTolerances.canonicalizeZero(rData[i])
        out[(i shl 1) + 1] = MathTolerances.canonicalizeZero(iData[i])
      }
      return ComplexMatrix(real.rows, real.cols, out)
    }

    fun zeros(rows: Int, cols: Int): ComplexMatrix {
      validateDims(rows, cols)
      return ComplexMatrix(rows, cols, DoubleArray((rows * cols) shl 1))
    }

    fun identity(size: Int): ComplexMatrix {
      validateDims(size, size)
      val out = DoubleArray((size * size) shl 1)
      for (i in 0 until size) out[(i * size + i) shl 1] = 1.0
      return ComplexMatrix(size, size, out)
    }

    fun diagonal(entries: Array<Complex>): ComplexMatrix {
      require(entries.isNotEmpty()) { "Diagonal entries must not be empty" }
      val n = entries.size
      validateDims(n, n)
      val out = DoubleArray((n * n) shl 1)
      for (i in 0 until n) {
        val v = entries[i]
        require(v.isFinite) { "Non-finite diagonal entry at $i: $v" }
        val idx = (i * n + i) shl 1
        out[idx] = MathTolerances.canonicalizeZero(v.re)
        out[idx + 1] = MathTolerances.canonicalizeZero(v.im)
      }
      return ComplexMatrix(n, n, out)
    }

    fun columnVector(values: Array<Complex>): ComplexMatrix =
      fromRows(Array(values.size) { r -> arrayOf(values[r]) })

    private fun validateDims(rows: Int, cols: Int) {
      require(rows >= 1 && cols >= 1) { "Matrix dimensions must be positive, got ${rows}x$cols" }
      val total = rows.toLong() * cols.toLong()
      require(total <= MAX_ELEMENTS.toLong()) { "Matrix element count $total exceeds MAX_ELEMENTS ($MAX_ELEMENTS)" }
    }
  }
}

/** Convenience complex vector and commutator operations following physics bra-ket conventions. */
object ComplexMatrixOps {
  /** Commutator `[A, B] = A B - B A`. */
  fun commutator(a: ComplexMatrix, b: ComplexMatrix): ComplexMatrix {
    require(a.isSquare && b.isSquare && a.rows == b.rows) { "Commutator requires same-order square matrices" }
    return a * b - b * a
  }

  /** Anticommutator `{A, B} = A B + B A`. */
  fun anticommutator(a: ComplexMatrix, b: ComplexMatrix): ComplexMatrix {
    require(a.isSquare && b.isSquare && a.rows == b.rows) { "Anticommutator requires same-order square matrices" }
    return a * b + b * a
  }

  /** Physics bra–ket inner product `⟨bra | ket⟩ = Σ conj(bra_i) * ket_i`. */
  fun innerProduct(bra: Array<Complex>, ket: Array<Complex>): Complex {
    require(bra.size == ket.size) { "State vector lengths must match (${bra.size} vs ${ket.size})" }
    var sr = 0.0
    var si = 0.0
    for (i in bra.indices) {
      val a = bra[i]
      val b = ket[i]
      sr += a.re * b.re + a.im * b.im
      si += a.re * b.im - a.im * b.re
    }
    return Complex(MathTolerances.canonicalizeZero(sr), MathTolerances.canonicalizeZero(si))
  }

  /** Overflow-safe Euclidean norm `‖ψ‖₂ = √(Σ |ψ_i|²)`. */
  fun stateNorm(psi: Array<Complex>): Double {
    var maxAbs = 0.0
    for (z in psi) maxAbs = max(maxAbs, z.abs())
    if (maxAbs == 0.0) return 0.0
    var sum = 0.0
    for (z in psi) {
      val s = z.abs() / maxAbs
      sum += s * s
    }
    return maxAbs * sqrt(sum)
  }

  /** Returns normalized state vector `ψ / ‖ψ‖₂`. Throws on zero norm. */
  fun normalizeState(psi: Array<Complex>): Array<Complex> {
    val n = stateNorm(psi)
    require(n > 0.0 && n.isFinite()) { "Cannot normalize zero or non-finite state vector" }
    return Array(psi.size) { i -> Complex(psi[i].re / n, psi[i].im / n) }
  }

  /** Pure-state expectation value `⟨ψ | O | ψ⟩` (unnormalized unless caller normalizes [psi]). */
  fun expectationValue(psi: Array<Complex>, operator: ComplexMatrix): Complex {
    require(operator.isSquare && operator.rows == psi.size) {
      "Operator dimension must match state vector length (${psi.size})"
    }
    val oPsi = operator.multiplyVector(psi)
    return innerProduct(psi, oPsi)
  }

  /** Mixed-state expectation value `tr(ρ O)`. */
  fun densityExpectation(rho: ComplexMatrix, operator: ComplexMatrix): Complex {
    require(rho.isSquare && operator.isSquare && rho.rows == operator.rows) {
      "Density matrix and operator must be square of equal order"
    }
    return (rho * operator).trace()
  }
}
