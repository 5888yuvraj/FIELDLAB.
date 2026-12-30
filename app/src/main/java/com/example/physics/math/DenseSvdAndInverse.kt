package com.example.physics.math

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Typed failure taxonomy for dense SVD and regularized linear inverse operations. */
sealed interface SvdFailure {
  data class InvalidInput(val detail: String) : SvdFailure
  data class DimensionMismatch(val detail: String) : SvdFailure
  data class NonFiniteInput(val detail: String) : SvdFailure
  data class NonFiniteOutput(val detail: String) : SvdFailure
  data class LimitExceeded(val detail: String) : SvdFailure
  data class ConvergenceFailure(
    val sweepsCompleted: Int,
    val maxOffDiagCosine: Double,
    val detail: String,
  ) : SvdFailure
}

/** Result wrapper returned by checked SVD and regularized inverse-problem APIs. */
sealed interface SvdResult<out T> {
  data class Ok<T>(val value: T) : SvdResult<T>
  data class Err(val failure: SvdFailure) : SvdResult<Nothing>
}

/** Configuration for one-sided Jacobi [DenseSvdSolver.decompose]. */
data class SvdConfig(
  val maxMatrixOrder: Int = DEFAULT_MAX_ORDER,
  val maxSweeps: Int = DEFAULT_MAX_SWEEPS,
  val convergenceTol: Double = DEFAULT_CONVERGENCE_TOL,
) {
  companion object {
    const val DEFAULT_MAX_ORDER: Int = 256
    const val HARD_MAX_ORDER: Int = 512
    const val DEFAULT_MAX_SWEEPS: Int = 60
    const val HARD_MAX_SWEEPS: Int = 200
    const val DEFAULT_CONVERGENCE_TOL: Double = 1e-14
  }
}

/** Condition-number and rank diagnostics derived from thin SVD singular values. */
data class SvdConditionDiagnostics(
  val sigmaMax: Double,
  val sigmaMin: Double,
  /** `sigmaMax / sigmaMin`, or `null` when zero/rank-deficient (infinite condition number). */
  val cond2: Double?,
  val numericalRank: Int,
  val minDimension: Int,
  val isRankDeficient: Boolean,
  val isZeroMatrix: Boolean,
  val rankToleranceUsed: Double,
)

/** Minimum-norm least-squares solution computed directly via SVD (zero normal equations). */
class SvdLeastSquaresResult internal constructor(
  private val xData: DoubleArray,
  private val residualData: DoubleArray,
  val residualNorm2: Double,
  val solutionNorm2: Double,
  val numericalRank: Int,
  val rankToleranceUsed: Double,
) {
  fun copySolution(): DoubleArray = xData.copyOf()
  fun copyResidual(): DoubleArray = residualData.copyOf()
}

/** Solution and diagnostic metrics for a single Tikhonov/ridge parameter `λ >= 0`. */
class TikhonovSolution internal constructor(
  val lambda: Double,
  private val xData: DoubleArray,
  private val residualData: DoubleArray,
  val residualNorm2: Double,
  val solutionNorm2: Double,
  /** Effective degrees of freedom `tr(A (Aᵀ A + λ² I)⁻¹ Aᵀ) = Σ σ_i² / (σ_i² + λ²)`. */
  val effectiveDoF: Double,
  /** Generalized Cross-Validation score `(‖r‖² / m) / (1 - df/m)²`, or `null` if undefined. */
  val gcvScore: Double?,
  /** `log10(‖r‖₂)`, or `null` when `‖r‖₂ == 0`. */
  val lCurveLogResidual: Double?,
  /** `log10(‖x‖₂)`, or `null` when `‖x‖₂ == 0`. */
  val lCurveLogSolution: Double?,
) {
  fun copySolution(): DoubleArray = xData.copyOf()
  fun copyResidual(): DoubleArray = residualData.copyOf()
}

/** Sweep results over a sequence of Tikhonov regularization parameters with GCV & L-curve selectors. */
data class TikhonovSweepResult(
  val solutions: List<TikhonovSolution>,
  val bestGcvIndex: Int?,
  val bestGcvLambda: Double?,
  val lCurveCornerIndex: Int?,
  val lCurveCornerLambda: Double?,
)

/**
 * Immutable thin real Singular Value Decomposition `A = U diag(σ) Vᵀ`.
 *
 * Dimensions: `A` is `m × n`, `k = min(m, n)`, `U` is `m × k` with `Uᵀ U = I_k`,
 * `V` is `n × k` with `Vᵀ V = I_k`, and `σ_0 >= σ_1 >= ... >= σ_{k-1} >= 0`.
 *
 * Algorithmic complexity: `O(m n k)` per Jacobi sweep (typically 6–15 sweeps). Practical size limit
 * matches [SymmetricEigenSolver] (`default = 256`, `hard max = 512` on `max(m, n)`).
 * Never forms `Aᵀ A` or normal equations.
 */
class SvdDecomposition internal constructor(
  val rows: Int,
  val cols: Int,
  private val singularValuesData: DoubleArray,
  val u: DenseMatrix,
  val v: DenseMatrix,
  val sweeps: Int,
  val converged: Boolean,
  val reconstructionErrorFrobenius: Double,
  val relativeReconstructionError: Double,
  val uOrthogonalityError: Double,
  val vOrthogonalityError: Double,
  private val originalFrobeniusNorm: Double,
) {
  val rankK: Int get() = singularValuesData.size

  fun singularValueAt(index: Int): Double = singularValuesData[index]
  fun copySingularValues(): DoubleArray = singularValuesData.copyOf()

  /** Default rank cutoff tolerance `max(m, n) * ε * σ_max` expressed as a relative threshold. */
  fun defaultRelativeRankTolerance(): Double = max(rows, cols).toDouble() * MathTolerances.MACHINE_EPSILON_DOUBLE

  /** Counts singular values strictly exceeding `relTol * σ_max`. */
  fun numericalRank(relTol: Double = defaultRelativeRankTolerance()): Int {
    require(relTol.isFinite() && relTol >= 0.0) { "relTol must be finite and >= 0, got $relTol" }
    val sMax = singularValuesData[0]
    if (sMax == 0.0) return 0
    val threshold = relTol * sMax
    var r = 0
    for (s in singularValuesData) {
      if (s > threshold) r++
    }
    return r
  }

  /**
   * Smallest index count `r` whose cumulative singular-value energy `Σ_{i<r} σ_i²` reaches
   * `energyFraction * Σ σ_i²` (useful for PCA / truncated SVD). Returns `0` for a zero matrix.
   */
  fun effectiveRankByEnergy(energyFraction: Double): SvdResult<Int> {
    if (!energyFraction.isFinite() || energyFraction <= 0.0 || energyFraction > 1.0) {
      return SvdResult.Err(SvdFailure.InvalidInput("energyFraction must be in (0, 1], got $energyFraction"))
    }
    val sMax = singularValuesData[0]
    if (sMax == 0.0) return SvdResult.Ok(0)
    val totalAcc = NeumaierAccumulator()
    for (s in singularValuesData) {
      val q = s / sMax
      totalAcc.add(q * q)
    }
    val total = totalAcc.resultOrNull() ?: return SvdResult.Err(SvdFailure.NonFiniteOutput("Energy sum overflowed"))
    val target = energyFraction * total
    val running = NeumaierAccumulator()
    for (i in singularValuesData.indices) {
      val q = singularValuesData[i] / sMax
      running.add(q * q)
      val cur = running.resultOrNull() ?: return SvdResult.Err(SvdFailure.NonFiniteOutput("Running energy overflowed"))
      if (cur >= target) return SvdResult.Ok(i + 1)
    }
    return SvdResult.Ok(rankK)
  }

  /**
   * Roy–Vetterli Shannon effective rank `exp(-Σ p_i ln p_i)` with `p_i = σ_i / Σ σ_j`.
   * Returns `0.0` for a zero matrix.
   */
  fun shannonEffectiveRank(): Double {
    val sMax = singularValuesData[0]
    if (sMax == 0.0) return 0.0
    var sumScaled = 0.0
    for (s in singularValuesData) sumScaled += s / sMax
    if (sumScaled == 0.0) return 0.0
    var entropy = 0.0
    for (s in singularValuesData) {
      val p = (s / sMax) / sumScaled
      if (p > 0.0) entropy -= p * ln(p)
    }
    return MathTolerances.canonicalizeZero(exp(entropy))
  }

  /** Evaluates spectral condition number `κ₂ = σ_max / σ_min` and rank deficiency flags. */
  fun conditionDiagnostics(relTol: Double = defaultRelativeRankTolerance()): SvdResult<SvdConditionDiagnostics> {
    if (!relTol.isFinite() || relTol < 0.0) {
      return SvdResult.Err(SvdFailure.InvalidInput("relTol must be finite and >= 0, got $relTol"))
    }
    val sMax = singularValuesData[0]
    val sMin = singularValuesData[rankK - 1]
    val isZero = sMax == 0.0
    val numRank = numericalRank(relTol)
    val rankDeficient = numRank < rankK
    val cond = if (isZero || rankDeficient || sMin == 0.0) {
      null
    } else {
      val c = sMax / sMin
      if (c.isFinite()) c else null
    }
    return SvdResult.Ok(
      SvdConditionDiagnostics(
        sigmaMax = sMax,
        sigmaMin = sMin,
        cond2 = cond,
        numericalRank = numRank,
        minDimension = rankK,
        isRankDeficient = rankDeficient,
        isZeroMatrix = isZero,
        rankToleranceUsed = if (isZero) 0.0 else relTol * sMax,
      ),
    )
  }

  /** Computes the `cols × rows` Moore–Penrose pseudoinverse `A⁺ = V Σ⁺ Uᵀ`. */
  fun pseudoinverse(relTol: Double = defaultRelativeRankTolerance()): SvdResult<DenseMatrix> {
    if (!relTol.isFinite() || relTol < 0.0) {
      return SvdResult.Err(SvdFailure.InvalidInput("relTol must be finite and >= 0, got $relTol"))
    }
    val sMax = singularValuesData[0]
    val threshold = relTol * sMax
    val out = DoubleArray(cols * rows)
    if (sMax > 0.0) {
      for (r in 0 until cols) {
        val outOff = r * rows
        for (c in 0 until rows) {
          val acc = NeumaierAccumulator()
          for (j in 0 until rankK) {
            val s = singularValuesData[j]
            if (s > threshold) {
              val term = (v.getUnchecked(r, j) * u.getUnchecked(c, j)) / s
              if (!acc.add(term)) {
                return SvdResult.Err(SvdFailure.NonFiniteOutput("Pseudoinverse overflowed at ($r, $c)"))
              }
            }
          }
          val value = acc.resultOrNull()
            ?: return SvdResult.Err(SvdFailure.NonFiniteOutput("Pseudoinverse accumulation overflowed at ($r, $c)"))
          out[outOff + c] = MathTolerances.canonicalizeZero(value)
        }
      }
    }
    return SvdResult.Ok(DenseMatrix.fromOwnedRowMajor(cols, rows, out))
  }

  /** Computes the minimum-norm least-squares solution `min ‖A x - b‖₂` directly from the SVD. */
  fun solveLeastSquares(
    b: DoubleArray,
    relTol: Double = defaultRelativeRankTolerance(),
  ): SvdResult<SvdLeastSquaresResult> {
    if (b.size != rows) {
      return SvdResult.Err(SvdFailure.DimensionMismatch("b length (${b.size}) must match matrix rows ($rows)"))
    }
    if (!relTol.isFinite() || relTol < 0.0) {
      return SvdResult.Err(SvdFailure.InvalidInput("relTol must be finite and >= 0, got $relTol"))
    }
    for (i in b.indices) {
      if (!b[i].isFinite()) return SvdResult.Err(SvdFailure.NonFiniteInput("b[$i] is not finite: ${b[i]}"))
    }
    val sMax = singularValuesData[0]
    val threshold = relTol * sMax
    val utb = when (val r = u.multiplyTransposeVector(b)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return SvdResult.Err(SvdFailure.NonFiniteOutput("Uᵀb failed: ${r.failure}"))
    }
    val coeff = DoubleArray(rankK)
    var numRank = 0
    if (sMax > 0.0) {
      for (j in 0 until rankK) {
        val s = singularValuesData[j]
        if (s > threshold) {
          val cj = utb[j] / s
          if (!cj.isFinite()) return SvdResult.Err(SvdFailure.NonFiniteOutput("SVD LS coefficient overflowed at $j"))
          coeff[j] = cj
          numRank++
        }
      }
    }
    val x = when (val r = v.multiplyVector(coeff)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return SvdResult.Err(SvdFailure.NonFiniteOutput("V c failed: ${r.failure}"))
    }
    val residual = computeResidualFromSvd(b, utb, coeff)
    val resNorm = vectorNorm2Safe(residual)
    val solNorm = vectorNorm2Safe(x)
    if (!resNorm.isFinite() || !solNorm.isFinite()) {
      return SvdResult.Err(SvdFailure.NonFiniteOutput("Residual or solution norm overflowed"))
    }
    return SvdResult.Ok(
      SvdLeastSquaresResult(
        xData = x,
        residualData = residual,
        residualNorm2 = resNorm,
        solutionNorm2 = solNorm,
        numericalRank = numRank,
        rankToleranceUsed = threshold,
      ),
    )
  }

  /**
   * Solves Tikhonov / ridge-regularized least squares `min (‖A x - b‖₂² + λ² ‖x‖₂²)` using the
   * spectral filter factors `σ_i / (σ_i² + λ²)`.
   *
   * Also computes effective degrees of freedom, Generalized Cross-Validation score (when
   * `m > effectiveDoF`), and log10 L-curve coordinates.
   */
  fun solveTikhonov(b: DoubleArray, lambda: Double): SvdResult<TikhonovSolution> {
    if (b.size != rows) {
      return SvdResult.Err(SvdFailure.DimensionMismatch("b length (${b.size}) must match matrix rows ($rows)"))
    }
    if (!lambda.isFinite() || lambda < 0.0) {
      return SvdResult.Err(SvdFailure.InvalidInput("lambda must be finite and >= 0, got $lambda"))
    }
    for (i in b.indices) {
      if (!b[i].isFinite()) return SvdResult.Err(SvdFailure.NonFiniteInput("b[$i] is not finite: ${b[i]}"))
    }
    val utb = when (val r = u.multiplyTransposeVector(b)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return SvdResult.Err(SvdFailure.NonFiniteOutput("Uᵀb failed: ${r.failure}"))
    }
    val coeff = DoubleArray(rankK)
    var effDoF = 0.0
    for (j in 0 until rankK) {
      val s = singularValuesData[j]
      if (s == 0.0) continue
      // Overflow-safe computation of s / (s^2 + lambda^2) and s^2 / (s^2 + lambda^2)
      val denom = hypot(s, lambda)
      val f = (s / denom) * (s / denom) // filter factor s² / (s² + λ²) ∈ [0, 1]
      val cj = ((s / denom) / denom) * utb[j]
      if (!cj.isFinite() || !f.isFinite()) {
        return SvdResult.Err(SvdFailure.NonFiniteOutput("Tikhonov filter factor overflowed at index $j"))
      }
      coeff[j] = cj
      effDoF += f
    }
    val x = when (val r = v.multiplyVector(coeff)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return SvdResult.Err(SvdFailure.NonFiniteOutput("V c failed: ${r.failure}"))
    }
    val residual = computeResidualFromSvd(b, utb, coeff)
    val resNorm = vectorNorm2Safe(residual)
    val solNorm = vectorNorm2Safe(x)
    if (!resNorm.isFinite() || !solNorm.isFinite()) {
      return SvdResult.Err(SvdFailure.NonFiniteOutput("Tikhonov residual or solution norm overflowed"))
    }
    val mD = rows.toDouble()
    val gcvDenom = 1.0 - effDoF / mD
    val gcv: Double? = if (gcvDenom > 1e-15 && rows > 0) {
      val ratio = (resNorm / gcvDenom)
      val valGcv = (ratio * ratio) / mD
      if (valGcv.isFinite()) MathTolerances.canonicalizeZero(valGcv) else null
    } else {
      null
    }
    val logRes = if (resNorm > 0.0) log10(resNorm) else null
    val logSol = if (solNorm > 0.0) log10(solNorm) else null
    return SvdResult.Ok(
      TikhonovSolution(
        lambda = MathTolerances.canonicalizeZero(lambda),
        xData = x,
        residualData = residual,
        residualNorm2 = resNorm,
        solutionNorm2 = solNorm,
        effectiveDoF = MathTolerances.canonicalizeZero(effDoF),
        gcvScore = gcv,
        lCurveLogResidual = logRes,
        lCurveLogSolution = logSol,
      ),
    )
  }

  /**
   * Evaluates a sweep of Tikhonov parameters [lambdas] (sorted ascending internally for clean
   * L-curve geometry) and identifies the minimum-GCV parameter and maximum-curvature L-curve corner.
   */
  fun sweepTikhonov(b: DoubleArray, lambdas: DoubleArray): SvdResult<TikhonovSweepResult> {
    if (lambdas.isEmpty()) {
      return SvdResult.Err(SvdFailure.InvalidInput("lambdas must not be empty"))
    }
    for (i in lambdas.indices) {
      if (!lambdas[i].isFinite() || lambdas[i] < 0.0) {
        return SvdResult.Err(SvdFailure.InvalidInput("lambdas[$i] must be finite and >= 0, got ${lambdas[i]}"))
      }
    }
    val sorted = lambdas.copyOf().also { it.sort() }
    val solutions = ArrayList<TikhonovSolution>(sorted.size)
    for (lam in sorted) {
      when (val r = solveTikhonov(b, lam)) {
        is SvdResult.Ok -> solutions.add(r.value)
        is SvdResult.Err -> return r
      }
    }
    // Find minimum GCV score among defined entries
    var bestGcvIdx: Int? = null
    var bestGcvVal = Double.POSITIVE_INFINITY
    for (i in solutions.indices) {
      val g = solutions[i].gcvScore ?: continue
      if (g < bestGcvVal) {
        bestGcvVal = g
        bestGcvIdx = i
      }
    }
    // Discrete signed Menger curvature on interior log-log L-curve points (x = log10||r||, y = log10||x||).
    // For ascending lambda, x increases while y decreases; the elbow (corner) bends inward toward the origin
    // giving positive signed curvature (x2-x1)*(y3-y2) - (y2-y1)*(x3-x2) > 0.
    var bestCornerIdx: Int? = null
    var bestCurvature = 0.0
    if (solutions.size >= 3) {
      for (i in 1 until solutions.size - 1) {
        val x1 = solutions[i - 1].lCurveLogResidual ?: continue
        val y1 = solutions[i - 1].lCurveLogSolution ?: continue
        val x2 = solutions[i].lCurveLogResidual ?: continue
        val y2 = solutions[i].lCurveLogSolution ?: continue
        val x3 = solutions[i + 1].lCurveLogResidual ?: continue
        val y3 = solutions[i + 1].lCurveLogSolution ?: continue
        val d12 = hypot(x2 - x1, y2 - y1)
        val d23 = hypot(x3 - x2, y3 - y2)
        val d31 = hypot(x3 - x1, y3 - y1)
        val denom = d12 * d23 * d31
        if (denom <= 1e-24) continue
        val twiceArea = (x2 - x1) * (y3 - y2) - (y2 - y1) * (x3 - x2)
        val curvature = 2.0 * twiceArea / denom
        if (curvature.isFinite() && curvature > bestCurvature) {
          bestCurvature = curvature
          bestCornerIdx = i
        }
      }
    }
    return SvdResult.Ok(
      TikhonovSweepResult(
        solutions = solutions,
        bestGcvIndex = bestGcvIdx,
        bestGcvLambda = bestGcvIdx?.let { solutions[it].lambda },
        lCurveCornerIndex = bestCornerIdx,
        lCurveCornerLambda = bestCornerIdx?.let { solutions[it].lambda },
      ),
    )
  }

  private fun computeResidualFromSvd(
    b: DoubleArray,
    @Suppress("UNUSED_PARAMETER") utb: DoubleArray,
    coeff: DoubleArray,
  ): DoubleArray {
    // r = b - U (Σ coeff)
    val sigCoeff = DoubleArray(rankK) { j -> singularValuesData[j] * coeff[j] }
    val ax = when (val r = u.multiplyVector(sigCoeff)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> DoubleArray(rows)
    }
    return DoubleArray(rows) { i -> MathTolerances.canonicalizeZero(b[i] - ax[i]) }
  }
}

/**
 * Pure-Kotlin dense real SVD solver using scaled **one-sided Jacobi orthogonalization**.
 *
 * Avoids normal-equations squaring (`Aᵀ A`), preserves high relative accuracy across rectangular,
 * rank-deficient, ill-conditioned, and zero matrices, and guarantees orthonormal `U` and `V` factors
 * via selective DGKS Modified Gram–Schmidt completion.
 */
object DenseSvdSolver {
  fun decompose(
    a: DenseMatrix,
    config: SvdConfig = SvdConfig(),
  ): SvdResult<SvdDecomposition> {
    if (config.maxMatrixOrder < 1 || config.maxMatrixOrder > SvdConfig.HARD_MAX_ORDER) {
      return SvdResult.Err(
        SvdFailure.InvalidInput("maxMatrixOrder must be in [1, ${SvdConfig.HARD_MAX_ORDER}], got ${config.maxMatrixOrder}"),
      )
    }
    if (config.maxSweeps < 1 || config.maxSweeps > SvdConfig.HARD_MAX_SWEEPS) {
      return SvdResult.Err(
        SvdFailure.InvalidInput("maxSweeps must be in [1, ${SvdConfig.HARD_MAX_SWEEPS}], got ${config.maxSweeps}"),
      )
    }
    if (!config.convergenceTol.isFinite() || config.convergenceTol <= 0.0) {
      return SvdResult.Err(SvdFailure.InvalidInput("convergenceTol must be finite and > 0, got ${config.convergenceTol}"))
    }
    val maxDim = max(a.rows, a.cols)
    if (maxDim > config.maxMatrixOrder) {
      return SvdResult.Err(
        SvdFailure.LimitExceeded("Matrix dimension $maxDim exceeds maxMatrixOrder (${config.maxMatrixOrder})"),
      )
    }

    val m = a.rows
    val n = a.cols
    val k = min(m, n)
    val scale = MatrixNorms.normMax(a)
    val origFrob = when (val r = MatrixNorms.normFrobenius(a)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return SvdResult.Err(SvdFailure.NonFiniteOutput("Frobenius norm overflowed"))
    }

    // Exact zero matrix short-circuit
    if (scale == 0.0) {
      val uData = DoubleArray(m * k)
      val vData = DoubleArray(n * k)
      for (j in 0 until k) {
        uData[j * k + j] = 1.0
        vData[j * k + j] = 1.0
      }
      return SvdResult.Ok(
        SvdDecomposition(
          rows = m,
          cols = n,
          singularValuesData = DoubleArray(k),
          u = DenseMatrix.fromOwnedRowMajor(m, k, uData),
          v = DenseMatrix.fromOwnedRowMajor(n, k, vData),
          sweeps = 0,
          converged = true,
          reconstructionErrorFrobenius = 0.0,
          relativeReconstructionError = 0.0,
          uOrthogonalityError = 0.0,
          vOrthogonalityError = 0.0,
          originalFrobeniusNorm = 0.0,
        ),
      )
    }

    // Work on tall/square orientation: rowsW >= colsW == k
    val transposed = m < n
    val rowsW = if (transposed) n else m
    val wCols = DoubleArray(rowsW * k) // column-major: col * rowsW + row
    for (r in 0 until m) {
      for (c in 0 until n) {
        val scaled = a.getUnchecked(r, c) / scale
        if (transposed) {
          wCols[r * rowsW + c] = scaled // W = A^T
        } else {
          wCols[c * rowsW + r] = scaled // W = A
        }
      }
    }

    // Accumulate right orthogonal matrix V_w (k x k, column-major), initialized to I_k
    val vCols = DoubleArray(k * k)
    for (j in 0 until k) vCols[j * k + j] = 1.0

    var sweeps = 0
    var converged = false
    var maxOffCos = 0.0
    if (k == 1) {
      converged = true
    } else {
      for (sw in 1..config.maxSweeps) {
        sweeps = sw
        var rotated = false
        maxOffCos = 0.0
        for (p in 0 until k - 1) {
          val wpOff = p * rowsW
          val vpOff = p * k
          for (q in p + 1 until k) {
            val wqOff = q * rowsW
            var alpha = 0.0
            var beta = 0.0
            var gamma = 0.0
            for (r in 0 until rowsW) {
              val wp = wCols[wpOff + r]
              val wq = wCols[wqOff + r]
              alpha += wp * wp
              beta += wq * wq
              gamma += wp * wq
            }
            if (alpha == 0.0 || beta == 0.0) continue
            val denomNorm = sqrt(alpha) * sqrt(beta)
            if (denomNorm == 0.0) continue
            val cosAngle = abs(gamma) / denomNorm
            if (cosAngle > maxOffCos) maxOffCos = cosAngle
            if (cosAngle <= config.convergenceTol) continue

            rotated = true
            val tau = (beta - alpha) / (2.0 * gamma)
            val absTau = abs(tau)
            val tDenom = absTau + hypot(1.0, absTau)
            val t = if (tau >= 0.0) 1.0 / tDenom else -1.0 / tDenom
            val c = 1.0 / hypot(1.0, t)
            val s = c * t

            for (r in 0 until rowsW) {
              val wp = wCols[wpOff + r]
              val wq = wCols[wqOff + r]
              wCols[wpOff + r] = c * wp - s * wq
              wCols[wqOff + r] = s * wp + c * wq
            }
            val vqOff = q * k
            for (r in 0 until k) {
              val vp = vCols[vpOff + r]
              val vq = vCols[vqOff + r]
              vCols[vpOff + r] = c * vp - s * vq
              vCols[vqOff + r] = s * vp + c * vq
            }
          }
        }
        if (!rotated) {
          converged = true
          break
        }
      }
    }

    // Extract scaled column norms
    val colNorms = DoubleArray(k)
    var maxScaledNorm = 0.0
    for (j in 0 until k) {
      val nrm = columnNorm2(wCols, j * rowsW, rowsW)
      colNorms[j] = nrm
      if (nrm > maxScaledNorm) maxScaledNorm = nrm
    }

    // Sort indices by descending singular value
    val order = Array(k) { it }
    order.sortWith { i1, i2 -> colNorms[i2].compareTo(colNorms[i1]) }

    val sigma = DoubleArray(k)
    val uWork = DoubleArray(rowsW * k) // column-major sorted
    val vWork = DoubleArray(k * k) // column-major sorted
    val nullThreshold = maxScaledNorm * (max(rowsW, k).toDouble() * MathTolerances.MACHINE_EPSILON_DOUBLE * 4.0)

    for (outCol in 0 until k) {
      val srcCol = order[outCol]
      val sScaled = colNorms[srcCol]
      val s = sScaled * scale
      if (!s.isFinite()) {
        return SvdResult.Err(SvdFailure.NonFiniteOutput("Singular value overflowed at index $outCol"))
      }
      sigma[outCol] = MathTolerances.canonicalizeZero(s)

      // Copy V column
      val vSrcOff = srcCol * k
      val vDstOff = outCol * k
      for (r in 0 until k) vWork[vDstOff + r] = vCols[vSrcOff + r]

      // Normalize U column if non-degenerate
      val uDstOff = outCol * rowsW
      if (sScaled > nullThreshold && sScaled > 0.0) {
        val wSrcOff = srcCol * rowsW
        for (r in 0 until rowsW) uWork[uDstOff + r] = wCols[wSrcOff + r] / sScaled
        // Selective DGKS re-orthogonalization against preceding columns for extreme ill-conditioning
        reorthogonalizeColumn(uWork, outCol, rowsW)
      } else {
        // Fill null-space column via deterministic MGS completion against standard basis vectors
        completeOrthonormalColumn(uWork, outCol, rowsW)
      }
    }

    // Convert column-major (uWork, vWork) to row-major DenseMatrix, swapping U <-> V if transposed
    val uMat: DenseMatrix
    val vMat: DenseMatrix
    if (!transposed) {
      uMat = colMajorToDense(uWork, rowsW, k)
      vMat = colMajorToDense(vWork, k, k)
    } else {
      uMat = colMajorToDense(vWork, k, k) // m x k (m == k)
      vMat = colMajorToDense(uWork, rowsW, k) // n x k (rowsW == n)
    }

    val reconErr = computeReconstructionErrorFrob(a, uMat, sigma, vMat)
    val relReconErr = if (origFrob == 0.0) 0.0 else reconErr / origFrob
    val uOrthErr = computeOrthogonalityErrorFrob(uMat)
    val vOrthErr = computeOrthogonalityErrorFrob(vMat)

    return SvdResult.Ok(
      SvdDecomposition(
        rows = m,
        cols = n,
        singularValuesData = sigma,
        u = uMat,
        v = vMat,
        sweeps = sweeps,
        converged = converged,
        reconstructionErrorFrobenius = reconErr,
        relativeReconstructionError = relReconErr,
        uOrthogonalityError = uOrthErr,
        vOrthogonalityError = vOrthErr,
        originalFrobeniusNorm = origFrob,
      ),
    )
  }

  private fun columnNorm2(colMajor: DoubleArray, offset: Int, rows: Int): Double {
    var maxAbs = 0.0
    for (r in 0 until rows) {
      val av = abs(colMajor[offset + r])
      if (av > maxAbs) maxAbs = av
    }
    if (maxAbs == 0.0) return 0.0
    var sumSq = 0.0
    for (r in 0 until rows) {
      val q = colMajor[offset + r] / maxAbs
      sumSq += q * q
    }
    return maxAbs * sqrt(sumSq)
  }

  private fun reorthogonalizeColumn(uCols: DoubleArray, colIdx: Int, rows: Int) {
    val curOff = colIdx * rows
    repeat(2) {
      var modified = false
      for (prev in 0 until colIdx) {
        val pOff = prev * rows
        var dot = 0.0
        for (r in 0 until rows) dot += uCols[pOff + r] * uCols[curOff + r]
        if (abs(dot) > 1e-13) {
          modified = true
          for (r in 0 until rows) uCols[curOff + r] -= dot * uCols[pOff + r]
        }
      }
      if (!modified) return
      val nrm = columnNorm2(uCols, curOff, rows)
      if (nrm > 1e-14) {
        for (r in 0 until rows) uCols[curOff + r] /= nrm
      } else {
        completeOrthonormalColumn(uCols, colIdx, rows)
        return
      }
    }
  }

  private fun completeOrthonormalColumn(uCols: DoubleArray, colIdx: Int, rows: Int) {
    val curOff = colIdx * rows
    var bestBasis = -1
    var bestNorm = -1.0
    val trial = DoubleArray(rows)
    for (basis in 0 until rows) {
      trial.fill(0.0)
      trial[basis] = 1.0
      repeat(2) {
        for (prev in 0 until colIdx) {
          val pOff = prev * rows
          var dot = 0.0
          for (r in 0 until rows) dot += uCols[pOff + r] * trial[r]
          for (r in 0 until rows) trial[r] -= dot * uCols[pOff + r]
        }
      }
      val nrm = columnNorm2(trial, 0, rows)
      if (nrm > bestNorm) {
        bestNorm = nrm
        bestBasis = basis
        if (nrm > 0.5) break
      }
    }
    trial.fill(0.0)
    trial[max(bestBasis, 0)] = 1.0
    repeat(2) {
      for (prev in 0 until colIdx) {
        val pOff = prev * rows
        var dot = 0.0
        for (r in 0 until rows) dot += uCols[pOff + r] * trial[r]
        for (r in 0 until rows) trial[r] -= dot * uCols[pOff + r]
      }
    }
    val nrm = columnNorm2(trial, 0, rows)
    val inv = if (nrm > 0.0) 1.0 / nrm else 0.0
    for (r in 0 until rows) uCols[curOff + r] = trial[r] * inv
  }

  private fun colMajorToDense(colMajor: DoubleArray, rows: Int, cols: Int): DenseMatrix {
    val rowMajor = DoubleArray(rows * cols)
    for (c in 0 until cols) {
      val cOff = c * rows
      for (r in 0 until rows) {
        rowMajor[r * cols + c] = MathTolerances.canonicalizeZero(colMajor[cOff + r])
      }
    }
    return DenseMatrix.fromOwnedRowMajor(rows, cols, rowMajor)
  }

  private fun computeReconstructionErrorFrob(
    a: DenseMatrix,
    u: DenseMatrix,
    sigma: DoubleArray,
    v: DenseMatrix,
  ): Double {
    val k = sigma.size
    var maxAbs = 0.0
    val diffs = DoubleArray(a.rows * a.cols)
    for (r in 0 until a.rows) {
      val rowOff = r * a.cols
      for (c in 0 until a.cols) {
        val acc = NeumaierAccumulator()
        for (j in 0 until k) acc.add(u.getUnchecked(r, j) * sigma[j] * v.getUnchecked(c, j))
        val approx = acc.resultOrNull() ?: return Double.POSITIVE_INFINITY
        val d = abs(a.getUnchecked(r, c) - approx)
        diffs[rowOff + c] = d
        if (d > maxAbs) maxAbs = d
      }
    }
    if (maxAbs == 0.0) return 0.0
    var sumSq = 0.0
    for (d in diffs) {
      val q = d / maxAbs
      sumSq += q * q
    }
    return MathTolerances.canonicalizeZero(maxAbs * sqrt(sumSq))
  }

  private fun computeOrthogonalityErrorFrob(q: DenseMatrix): Double {
    val k = q.cols
    var maxAbs = 0.0
    val errs = DoubleArray(k * k)
    for (i in 0 until k) {
      for (j in 0 until k) {
        val acc = NeumaierAccumulator()
        for (r in 0 until q.rows) acc.add(q.getUnchecked(r, i) * q.getUnchecked(r, j))
        val dot = acc.resultOrNull() ?: return Double.POSITIVE_INFINITY
        val target = if (i == j) 1.0 else 0.0
        val e = abs(dot - target)
        errs[i * k + j] = e
        if (e > maxAbs) maxAbs = e
      }
    }
    if (maxAbs == 0.0) return 0.0
    var sumSq = 0.0
    for (e in errs) {
      val s = e / maxAbs
      sumSq += s * s
    }
    return MathTolerances.canonicalizeZero(maxAbs * sqrt(sumSq))
  }
}

private fun vectorNorm2Safe(v: DoubleArray): Double {
  var maxAbs = 0.0
  for (x in v) {
    val av = abs(x)
    if (av > maxAbs) maxAbs = av
  }
  if (maxAbs == 0.0) return 0.0
  if (!maxAbs.isFinite()) return Double.POSITIVE_INFINITY
  var sumSq = 0.0
  for (x in v) {
    val q = x / maxAbs
    sumSq += q * q
  }
  return MathTolerances.canonicalizeZero(maxAbs * sqrt(sumSq))
}
