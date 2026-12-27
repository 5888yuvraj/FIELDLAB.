package com.example.physics.math

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** Induced operator-norm kind supported by Stage 2B-6 diagnostics and condition estimates. */
enum class MatrixNormKind {
  ONE,
  INFINITY,
}

/** Records why a Hager–Higham estimator or exact inverse-norm calculation terminated. */
enum class ConditionStopReason {
  EXACT_SCALAR,
  REPEATED_SIGN_VECTOR,
  NO_IMPROVEMENT,
  OPTIMALITY_CRITERION,
  MAX_ITERATIONS,
  EXACT_COLUMN_SOLVES,
  SINGULAR_OR_ZERO,
}

/** Residual and Rigal–Gaches normwise backward-error diagnostics for `A x ≈ b`. */
data class ResidualDiagnostics(
  val normKind: MatrixNormKind,
  val residualNorm: Double,
  val rhsNorm: Double,
  val matrixNorm: Double,
  val solutionNorm: Double,
  val relativeResidual: RatioValue,
  val backwardError: RatioValue,
)

/**
 * Condition-number diagnostic in the 1-norm or infinity norm.
 *
 * When [isExact] is `false`, [value] is a deterministic Hager–Higham **lower-bound estimate**
 * (which may underestimate on rare adversarial matrices). When [isExact] is `true`, [value] is
 * computed from column-by-column `PA = LU` solves and is exact up to binary64 rounding (not
 * certified interval arithmetic).
 */
data class ConditionEstimate(
  val normKind: MatrixNormKind,
  val value: RatioValue,
  val isExact: Boolean,
  val iterations: Int,
  val stopReason: ConditionStopReason,
)

/**
 * Pure-Kotlin matrix norms, residual/backward-error diagnostics, and condition-number estimation.
 *
 * Reuses [RatioValue], [UndefinedRatioReason], [ErrorMetrics.LN_MAX_DOUBLE], and
 * [NeumaierAccumulator] without modifying any Stage 2B-1 through Stage 2B-5 file.
 */
object MatrixNorms {
  const val DEFAULT_ESTIMATOR_MAX_ITERATIONS: Int = 5

  /** Maximum absolute-entry norm `max_{i,j} |a_ij|` (always finite on a valid [DenseMatrix]). */
  fun normMax(a: DenseMatrix): Double {
    var maxAbs = 0.0
    for (r in 0 until a.rows) {
      for (c in 0 until a.cols) {
        val av = abs(a.getUnchecked(r, c))
        if (av > maxAbs) maxAbs = av
      }
    }
    return MathTolerances.canonicalizeZero(maxAbs)
  }

  /** Induced matrix 1-norm `max_j Σ_i |a_ij|` using compensated column summation. */
  fun norm1(a: DenseMatrix): LinearAlgebraResult<Double> {
    var maxCol = 0.0
    for (c in 0 until a.cols) {
      val acc = NeumaierAccumulator()
      for (r in 0 until a.rows) {
        if (!acc.add(abs(a.getUnchecked(r, c)))) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Matrix 1-norm overflowed at column $c"),
          )
        }
      }
      val colSum = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Matrix 1-norm overflowed at column $c"),
        )
      if (colSum > maxCol) maxCol = colSum
    }
    return LinearAlgebraResult.Ok(MathTolerances.canonicalizeZero(maxCol))
  }

  /** Induced matrix infinity norm `max_i Σ_j |a_ij|` using compensated row summation. */
  fun normInf(a: DenseMatrix): LinearAlgebraResult<Double> {
    var maxRow = 0.0
    for (r in 0 until a.rows) {
      val acc = NeumaierAccumulator()
      for (c in 0 until a.cols) {
        if (!acc.add(abs(a.getUnchecked(r, c)))) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Matrix infinity norm overflowed at row $r"),
          )
        }
      }
      val rowSum = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Matrix infinity norm overflowed at row $r"),
        )
      if (rowSum > maxRow) maxRow = rowSum
    }
    return LinearAlgebraResult.Ok(MathTolerances.canonicalizeZero(maxRow))
  }

  /**
   * Overflow- and underflow-resistant Frobenius norm `maxAbs * sqrt(Σ (a_ij / maxAbs)²)` using
   * compensated summation. Fails with [LinearAlgebraFailure.NonFiniteOutput] only when the true
   * mathematical norm exceeds [Double.MAX_VALUE].
   */
  fun normFrobenius(a: DenseMatrix): LinearAlgebraResult<Double> {
    val maxAbs = normMax(a)
    if (maxAbs == 0.0) return LinearAlgebraResult.Ok(0.0)
    val acc = NeumaierAccumulator()
    for (r in 0 until a.rows) {
      for (c in 0 until a.cols) {
        val scaled = a.getUnchecked(r, c) / maxAbs
        if (!acc.add(scaled * scaled)) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Frobenius norm scaled sum overflowed"),
          )
        }
      }
    }
    val sumSq = acc.resultOrNull()
      ?: return LinearAlgebraResult.Err(
        LinearAlgebraFailure.NonFiniteOutput("Frobenius norm scaled sum overflowed"),
      )
    val norm = maxAbs * sqrt(sumSq)
    if (!norm.isFinite()) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.NonFiniteOutput("Frobenius norm overflowed Double.MAX_VALUE"),
      )
    }
    return LinearAlgebraResult.Ok(MathTolerances.canonicalizeZero(norm))
  }

  /** Computes the residual vector `r = b - A x` using compensated accumulation. */
  fun residual(
    a: DenseMatrix,
    x: DoubleArray,
    b: DoubleArray,
  ): LinearAlgebraResult<DoubleArray> {
    if (x.size != a.cols) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("x length (${x.size}) must match cols (${a.cols})"),
      )
    }
    if (b.size != a.rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("b length (${b.size}) must match rows (${a.rows})"),
      )
    }
    val out = DoubleArray(a.rows)
    return when (val r = residualInto(a, x, b, out)) {
      is LinearAlgebraResult.Err -> r
      is LinearAlgebraResult.Ok -> LinearAlgebraResult.Ok(out)
    }
  }

  /**
   * Zero-allocation residual computation `r = b - A x` written into [out].
   * Rejects aliasing (`out === x` or `out === b`) explicitly.
   */
  fun residualInto(
    a: DenseMatrix,
    x: DoubleArray,
    b: DoubleArray,
    out: DoubleArray,
  ): LinearAlgebraResult<Unit> {
    if (out === x || out === b) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("Residual output buffer must not alias x or b"),
      )
    }
    if (x.size != a.cols) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("x length (${x.size}) must match cols (${a.cols})"),
      )
    }
    if (b.size != a.rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("b length (${b.size}) must match rows (${a.rows})"),
      )
    }
    if (out.size != a.rows) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("out length (${out.size}) must match rows (${a.rows})"),
      )
    }
    validateFiniteVector(x, "x")?.let { return LinearAlgebraResult.Err(it) }
    validateFiniteVector(b, "b")?.let { return LinearAlgebraResult.Err(it) }

    for (r in 0 until a.rows) {
      val acc = NeumaierAccumulator()
      if (!acc.add(b[r])) {
        return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Residual overflowed at row $r"),
        )
      }
      for (c in 0 until a.cols) {
        val term = -a.getUnchecked(r, c) * x[c]
        if (!acc.add(term)) {
          return LinearAlgebraResult.Err(
            LinearAlgebraFailure.NonFiniteOutput("Residual overflowed at row $r, col $c"),
          )
        }
      }
      val total = acc.resultOrNull()
        ?: return LinearAlgebraResult.Err(
          LinearAlgebraFailure.NonFiniteOutput("Residual overflowed at row $r"),
        )
      out[r] = MathTolerances.canonicalizeZero(total)
    }
    return LinearAlgebraResult.Ok(Unit)
  }

  /**
   * Computes residual norm, relative residual `‖r‖ / ‖b‖`, and Rigal–Gaches normwise backward
   * error `‖r‖ / (‖A‖ ‖x‖ + ‖b‖)` in [normKind].
   *
   * Zero-denominator distinction:
   * - `‖b‖ == 0.0` → `relativeResidual = Undefined(ZERO_REFERENCE)`
   * - `‖A‖ ‖x‖ + ‖b‖ == 0.0` → `backwardError = Undefined(ZERO_DENOMINATOR)`
   */
  fun diagnoseResidual(
    a: DenseMatrix,
    x: DoubleArray,
    b: DoubleArray,
    normKind: MatrixNormKind = MatrixNormKind.INFINITY,
  ): LinearAlgebraResult<ResidualDiagnostics> {
    val r = when (val res = residual(a, x, b)) {
      is LinearAlgebraResult.Err -> return res
      is LinearAlgebraResult.Ok -> res.value
    }
    val aNorm = when (val n = matrixNorm(a, normKind)) {
      is LinearAlgebraResult.Err -> return n
      is LinearAlgebraResult.Ok -> n.value
    }
    val rNorm = vectorNormOrNull(r, normKind)
      ?: return LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("Residual norm overflowed"))
    val bNorm = vectorNormOrNull(b, normKind)
      ?: return LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("RHS norm overflowed"))
    val xNorm = vectorNormOrNull(x, normKind)
      ?: return LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("Solution norm overflowed"))

    val relResidual = if (bNorm == 0.0) {
      RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
    } else {
      safeQuotient(rNorm, bNorm)
    }

    val backwardErr = computeBackwardError(rNorm, aNorm, xNorm, bNorm)

    return LinearAlgebraResult.Ok(
      ResidualDiagnostics(
        normKind = normKind,
        residualNorm = rNorm,
        rhsNorm = bNorm,
        matrixNorm = aNorm,
        solutionNorm = xNorm,
        relativeResidual = relResidual,
        backwardError = backwardErr,
      ),
    )
  }

  /** Estimates `κ₁(A)` via deterministic Hager–Higham iteration using a new `PA = LU` factor. */
  fun estimateConditionNumber1(
    a: DenseMatrix,
    pivotTol: Double = LuDecomposition.defaultPivotTolerance(a.rows),
    maxIterations: Int = DEFAULT_ESTIMATOR_MAX_ITERATIONS,
  ): LinearAlgebraResult<ConditionEstimate> =
    estimateFromMatrix(a, MatrixNormKind.ONE, pivotTol, maxIterations)

  /** Estimates `κ_∞(A)` via deterministic Hager–Higham iteration on `Aᵀ` using a new `PA = LU` factor. */
  fun estimateConditionNumberInf(
    a: DenseMatrix,
    pivotTol: Double = LuDecomposition.defaultPivotTolerance(a.rows),
    maxIterations: Int = DEFAULT_ESTIMATOR_MAX_ITERATIONS,
  ): LinearAlgebraResult<ConditionEstimate> =
    estimateFromMatrix(a, MatrixNormKind.INFINITY, pivotTol, maxIterations)

  /** Estimates `κ₁(A)` from an existing [LuDecomposition] via deterministic Hager–Higham iteration. */
  fun estimateConditionNumber1(
    lu: LuDecomposition,
    maxIterations: Int = DEFAULT_ESTIMATOR_MAX_ITERATIONS,
  ): LinearAlgebraResult<ConditionEstimate> =
    estimateFromLu(lu, MatrixNormKind.ONE, maxIterations)

  /** Estimates `κ_∞(A)` from an existing [LuDecomposition] via deterministic Hager–Higham iteration. */
  fun estimateConditionNumberInf(
    lu: LuDecomposition,
    maxIterations: Int = DEFAULT_ESTIMATOR_MAX_ITERATIONS,
  ): LinearAlgebraResult<ConditionEstimate> =
    estimateFromLu(lu, MatrixNormKind.INFINITY, maxIterations)

  /** Computes `κ₁(A)` via `n` column solves reusing [lu] without storing a full inverse matrix. */
  fun exactConditionNumber1(lu: LuDecomposition): LinearAlgebraResult<ConditionEstimate> =
    exactFromLu(lu, MatrixNormKind.ONE)

  /** Computes `κ_∞(A)` via `n` column solves reusing [lu] without storing a full inverse matrix. */
  fun exactConditionNumberInf(lu: LuDecomposition): LinearAlgebraResult<ConditionEstimate> =
    exactFromLu(lu, MatrixNormKind.INFINITY)

  /** Convenience overload factoring [a] and computing `κ₁(A)` via column solves. */
  fun exactConditionNumber1(
    a: DenseMatrix,
    pivotTol: Double = LuDecomposition.defaultPivotTolerance(a.rows),
  ): LinearAlgebraResult<ConditionEstimate> =
    exactFromMatrix(a, MatrixNormKind.ONE, pivotTol)

  /** Convenience overload factoring [a] and computing `κ_∞(A)` via column solves. */
  fun exactConditionNumberInf(
    a: DenseMatrix,
    pivotTol: Double = LuDecomposition.defaultPivotTolerance(a.rows),
  ): LinearAlgebraResult<ConditionEstimate> =
    exactFromMatrix(a, MatrixNormKind.INFINITY, pivotTol)

  private fun estimateFromMatrix(
    a: DenseMatrix,
    kind: MatrixNormKind,
    pivotTol: Double,
    maxIterations: Int,
  ): LinearAlgebraResult<ConditionEstimate> {
    if (!a.isSquare) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("Condition number requires a square matrix, got ${a.rows}×${a.cols}"),
      )
    }
    if (maxIterations < 1) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("maxIterations must be >= 1, got $maxIterations"),
      )
    }
    return when (val fac = LuDecomposition.factorize(a, pivotTol)) {
      is LinearAlgebraResult.Ok -> estimateFromLu(fac.value, kind, maxIterations)
      is LinearAlgebraResult.Err -> when (fac.failure) {
        is LinearAlgebraFailure.ExactZeroPivot,
        is LinearAlgebraFailure.NearSingularPivot,
        -> LinearAlgebraResult.Ok(
          ConditionEstimate(
            normKind = kind,
            value = RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR),
            isExact = false,
            iterations = 0,
            stopReason = ConditionStopReason.SINGULAR_OR_ZERO,
          ),
        )
        else -> fac
      }
    }
  }

  private fun exactFromMatrix(
    a: DenseMatrix,
    kind: MatrixNormKind,
    pivotTol: Double,
  ): LinearAlgebraResult<ConditionEstimate> {
    if (!a.isSquare) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.DimensionMismatch("Condition number requires a square matrix, got ${a.rows}×${a.cols}"),
      )
    }
    return when (val fac = LuDecomposition.factorize(a, pivotTol)) {
      is LinearAlgebraResult.Ok -> exactFromLu(fac.value, kind)
      is LinearAlgebraResult.Err -> when (fac.failure) {
        is LinearAlgebraFailure.ExactZeroPivot,
        is LinearAlgebraFailure.NearSingularPivot,
        -> LinearAlgebraResult.Ok(
          ConditionEstimate(
            normKind = kind,
            value = RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR),
            isExact = true,
            iterations = 0,
            stopReason = ConditionStopReason.SINGULAR_OR_ZERO,
          ),
        )
        else -> fac
      }
    }
  }

  private fun estimateFromLu(
    lu: LuDecomposition,
    kind: MatrixNormKind,
    maxIterations: Int,
  ): LinearAlgebraResult<ConditionEstimate> {
    if (maxIterations < 1) {
      return LinearAlgebraResult.Err(
        LinearAlgebraFailure.InvalidInput("maxIterations must be >= 1, got $maxIterations"),
      )
    }
    val aNorm = luNormFor(lu, kind)
      ?: return LinearAlgebraResult.Ok(
        ConditionEstimate(
          normKind = kind,
          value = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
          isExact = false,
          iterations = 0,
          stopReason = ConditionStopReason.MAX_ITERATIONS,
        ),
      )
    if (aNorm == 0.0) {
      return LinearAlgebraResult.Ok(
        ConditionEstimate(
          normKind = kind,
          value = RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR),
          isExact = false,
          iterations = 0,
          stopReason = ConditionStopReason.SINGULAR_OR_ZERO,
        ),
      )
    }

    val n = lu.size
    val v = DoubleArray(n) { 1.0 / n.toDouble() }
    val xiDouble = DoubleArray(n)
    val xi = IntArray(n)
    var prevXi: IntArray? = null
    var gammaBest = 0.0
    var iterations = 0
    var stopReason = ConditionStopReason.MAX_ITERATIONS

    for (iter in 1..maxIterations) {
      iterations = iter
      val w = when (
        val res = if (kind == MatrixNormKind.ONE) lu.solve(v) else lu.solveTranspose(v)
      ) {
        is LinearAlgebraResult.Err -> {
          return if (res.failure is LinearAlgebraFailure.NonFiniteOutput) {
            LinearAlgebraResult.Ok(
              ConditionEstimate(
                normKind = kind,
                value = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
                isExact = false,
                iterations = iter,
                stopReason = ConditionStopReason.MAX_ITERATIONS,
              ),
            )
          } else {
            res
          }
        }
        is LinearAlgebraResult.Ok -> res.value
      }

      if (iter == 1 && n == 1) {
        gammaBest = abs(w[0])
        stopReason = ConditionStopReason.EXACT_SCALAR
        break
      }

      val gamma = ErrorMetrics.l1NormOrNull(w)
        ?: return LinearAlgebraResult.Ok(
          ConditionEstimate(
            normKind = kind,
            value = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
            isExact = false,
            iterations = iter,
            stopReason = ConditionStopReason.MAX_ITERATIONS,
          ),
        )

      for (i in 0 until n) {
        val s = if (w[i] >= 0.0) 1 else -1
        xi[i] = s
        xiDouble[i] = s.toDouble()
      }

      if (iter >= 2 && prevXi != null && xi.contentEquals(prevXi)) {
        if (gamma > gammaBest) gammaBest = gamma
        stopReason = ConditionStopReason.REPEATED_SIGN_VECTOR
        break
      }
      if (iter >= 2 && gamma <= gammaBest) {
        stopReason = ConditionStopReason.NO_IMPROVEMENT
        break
      }
      gammaBest = gamma
      prevXi = xi.copyOf()

      val z = when (
        val res = if (kind == MatrixNormKind.ONE) lu.solveTranspose(xiDouble) else lu.solve(xiDouble)
      ) {
        is LinearAlgebraResult.Err -> {
          return if (res.failure is LinearAlgebraFailure.NonFiniteOutput) {
            LinearAlgebraResult.Ok(
              ConditionEstimate(
                normKind = kind,
                value = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
                isExact = false,
                iterations = iter,
                stopReason = ConditionStopReason.MAX_ITERATIONS,
              ),
            )
          } else {
            res
          }
        }
        is LinearAlgebraResult.Ok -> res.value
      }

      // Deterministic argmax with strict '>' (smallest index wins ties).
      var bestIdx = 0
      var bestAbs = abs(z[0])
      for (i in 1 until n) {
        val az = abs(z[i])
        if (az > bestAbs) {
          bestAbs = az
          bestIdx = i
        }
      }

      val dotAcc = NeumaierAccumulator()
      for (i in 0 until n) {
        if (!dotAcc.add(z[i] * v[i])) {
          return LinearAlgebraResult.Ok(
            ConditionEstimate(
              normKind = kind,
              value = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
              isExact = false,
              iterations = iter,
              stopReason = ConditionStopReason.MAX_ITERATIONS,
            ),
          )
        }
      }
      val zDotV = dotAcc.resultOrNull() ?: Double.POSITIVE_INFINITY
      if (iter >= 2 && bestAbs <= zDotV) {
        stopReason = ConditionStopReason.OPTIMALITY_CRITERION
        break
      }

      for (i in 0 until n) {
        v[i] = if (i == bestIdx) 1.0 else 0.0
      }
    }

    val kappa = multiplyPositiveLogSafe(aNorm, gammaBest)
    return LinearAlgebraResult.Ok(
      ConditionEstimate(
        normKind = kind,
        value = kappa,
        isExact = false,
        iterations = iterations,
        stopReason = stopReason,
      ),
    )
  }

  private fun exactFromLu(
    lu: LuDecomposition,
    kind: MatrixNormKind,
  ): LinearAlgebraResult<ConditionEstimate> {
    val aNorm = luNormFor(lu, kind)
      ?: return LinearAlgebraResult.Ok(
        ConditionEstimate(
          normKind = kind,
          value = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
          isExact = true,
          iterations = 0,
          stopReason = ConditionStopReason.EXACT_COLUMN_SOLVES,
        ),
      )
    if (aNorm == 0.0) {
      return LinearAlgebraResult.Ok(
        ConditionEstimate(
          normKind = kind,
          value = RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR),
          isExact = true,
          iterations = 0,
          stopReason = ConditionStopReason.SINGULAR_OR_ZERO,
        ),
      )
    }

    val n = lu.size
    val e = DoubleArray(n)
    val col = DoubleArray(n)
    val rowAccumulators = if (kind == MatrixNormKind.INFINITY) {
      Array(n) { NeumaierAccumulator() }
    } else {
      null
    }
    var maxColSum = 0.0

    for (j in 0 until n) {
      if (j > 0) e[j - 1] = 0.0
      e[j] = 1.0
      when (val res = lu.solveInto(e, col)) {
        is LinearAlgebraResult.Err -> {
          return if (res.failure is LinearAlgebraFailure.NonFiniteOutput) {
            LinearAlgebraResult.Ok(
              ConditionEstimate(
                normKind = kind,
                value = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
                isExact = true,
                iterations = j + 1,
                stopReason = ConditionStopReason.EXACT_COLUMN_SOLVES,
              ),
            )
          } else {
            res
          }
        }
        is LinearAlgebraResult.Ok -> Unit
      }

      if (kind == MatrixNormKind.ONE) {
        val colSum = ErrorMetrics.l1NormOrNull(col)
          ?: return LinearAlgebraResult.Ok(
            ConditionEstimate(
              normKind = kind,
              value = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
              isExact = true,
              iterations = j + 1,
              stopReason = ConditionStopReason.EXACT_COLUMN_SOLVES,
            ),
          )
        if (colSum > maxColSum) maxColSum = colSum
      } else if (rowAccumulators != null) {
        for (i in 0 until n) {
          if (!rowAccumulators[i].add(abs(col[i]))) {
            return LinearAlgebraResult.Ok(
              ConditionEstimate(
                normKind = kind,
                value = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
                isExact = true,
                iterations = j + 1,
                stopReason = ConditionStopReason.EXACT_COLUMN_SOLVES,
              ),
            )
          }
        }
      }
    }

    val invNorm = if (kind == MatrixNormKind.ONE) {
      maxColSum
    } else {
      var maxRow = 0.0
      for (acc in rowAccumulators!!) {
        val s = acc.resultOrNull()
          ?: return LinearAlgebraResult.Ok(
            ConditionEstimate(
              normKind = kind,
              value = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
              isExact = true,
              iterations = n,
              stopReason = ConditionStopReason.EXACT_COLUMN_SOLVES,
            ),
          )
        if (s > maxRow) maxRow = s
      }
      maxRow
    }

    val kappa = multiplyPositiveLogSafe(aNorm, invNorm)
    return LinearAlgebraResult.Ok(
      ConditionEstimate(
        normKind = kind,
        value = kappa,
        isExact = true,
        iterations = n,
        stopReason = ConditionStopReason.EXACT_COLUMN_SOLVES,
      ),
    )
  }

  private fun luNormFor(lu: LuDecomposition, kind: MatrixNormKind): Double? =
    if (kind == MatrixNormKind.ONE) lu.sourceNorm1 else lu.sourceNormInf

  private fun matrixNorm(a: DenseMatrix, kind: MatrixNormKind): LinearAlgebraResult<Double> =
    when (kind) {
      MatrixNormKind.ONE -> norm1(a)
      MatrixNormKind.INFINITY -> normInf(a)
    }

  private fun vectorNormOrNull(v: DoubleArray, kind: MatrixNormKind): Double? =
    when (kind) {
      MatrixNormKind.ONE -> ErrorMetrics.l1NormOrNull(v)
      MatrixNormKind.INFINITY -> ErrorMetrics.lInfNorm(v)
    }

  private fun safeQuotient(num: Double, den: Double): RatioValue {
    val q = num / den
    return if (q.isFinite()) {
      RatioValue.Defined(MathTolerances.canonicalizeZero(q))
    } else {
      RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }
  }

  private fun computeBackwardError(
    rNorm: Double,
    aNorm: Double,
    xNorm: Double,
    bNorm: Double,
  ): RatioValue {
    if (aNorm == 0.0 && bNorm == 0.0) {
      return RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
    }
    if (xNorm == 0.0 && bNorm == 0.0) {
      return RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
    }
    if (rNorm == 0.0) {
      return RatioValue.Defined(0.0)
    }
    val axProd = aNorm * xNorm
    if (axProd.isFinite()) {
      val den = axProd + bNorm
      if (den.isFinite()) {
        return if (den == 0.0) {
          RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
        } else {
          safeQuotient(rNorm, den)
        }
      }
      // axProd + bNorm overflowed: scale by max(axProd, bNorm).
      val scale = max(axProd, bNorm)
      val scaledDen = axProd / scale + bNorm / scale
      val q = (rNorm / scale) / scaledDen
      return if (q.isFinite()) {
        RatioValue.Defined(MathTolerances.canonicalizeZero(q))
      } else {
        RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
      }
    }
    // aNorm * xNorm overflowed beyond Double.MAX_VALUE: evaluate in log domain.
    val lnAx = ln(aNorm) + ln(xNorm)
    val lnDen = if (bNorm > 0.0) {
      val lnB = ln(bNorm)
      if (lnAx >= lnB) lnAx + ln(1.0 + exp(lnB - lnAx)) else lnB + ln(1.0 + exp(lnAx - lnB))
    } else {
      lnAx
    }
    val lnEta = ln(rNorm) - lnDen
    if (!lnEta.isFinite() || lnEta > ErrorMetrics.LN_MAX_DOUBLE) {
      return RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }
    val eta = exp(lnEta)
    return if (eta.isFinite()) {
      RatioValue.Defined(MathTolerances.canonicalizeZero(eta))
    } else {
      RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }
  }

  private fun multiplyPositiveLogSafe(a: Double, b: Double): RatioValue {
    if (a == 0.0 || b == 0.0) {
      return RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
    }
    val direct = a * b
    if (direct.isFinite()) {
      return RatioValue.Defined(MathTolerances.canonicalizeZero(direct))
    }
    val lnProd = ln(a) + ln(b)
    if (!lnProd.isFinite() || lnProd > ErrorMetrics.LN_MAX_DOUBLE) {
      return RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }
    val value = exp(lnProd)
    return if (value.isFinite()) {
      RatioValue.Defined(MathTolerances.canonicalizeZero(value))
    } else {
      RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }
  }
}
