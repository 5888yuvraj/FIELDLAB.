package com.example.physics.math

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Immutable posterior diagnostics for a real symmetric eigendecomposition `A = Q Λ Qᵀ`.
 *
 * All ratio fields use [RatioValue] so undefined quotients (such as `‖A‖_F == 0.0` or
 * `|trace(A)| == 0.0`) are reported explicitly via [UndefinedRatioReason] rather than `0.0`.
 */
data class SymmetricEigenDiagnostics(
  val matrixFrobeniusNorm: Double,
  val reconstructionErrorFrobenius: Double,
  val relativeReconstructionError: RatioValue,
  val orthogonalityErrorFrobenius: Double,
  val maxPairResidual: Double,
  val pairResiduals: List<Double>,
  val relativePairResiduals: List<RatioValue>,
  val matrixTrace: Double,
  val eigenvalueSum: Double,
  val traceInvariantError: Double,
  val relativeTraceInvariantError: RatioValue,
  val matrixFrobeniusSquared: Double?,
  val eigenvalueSumSquares: Double?,
  val frobeniusInvariantError: Double,
  val relativeFrobeniusInvariantError: RatioValue,
)

/**
 * Immutable posterior diagnostics for a generalized symmetric-definite eigendecomposition
 * `A x = λ B x`.
 *
 * Exactly one of [bOrthogonalityErrorFrobenius] or [euclideanNormErrorMax] is populated, matching
 * [normalization].
 */
data class GeneralizedEigenDiagnostics(
  val normalization: GeneralizedNormalization,
  val aFrobeniusNorm: Double,
  val bFrobeniusNorm: Double,
  val pairResiduals: List<Double>,
  val relativePairResiduals: List<RatioValue>,
  val maxPairResidual: Double,
  val bOrthogonalityErrorFrobenius: Double?,
  val euclideanNormErrorMax: Double?,
)

/**
 * Pure-Kotlin posterior accuracy and invariant diagnostics for [SymmetricEigenSolver] results.
 *
 * Reuses [MatrixNorms], [ErrorMetrics], and [NeumaierAccumulator] without modifying input matrices
 * or solver results. All returned collections are immutable copies.
 */
object EigenDiagnostics {

  /**
   * Computes `O(n³)` posterior diagnostics for `A ≈ Q Λ Qᵀ`:
   * - reconstruction error `‖A - Q Λ Qᵀ‖_F` (and relative to `‖A‖_F`),
   * - orthogonality error `‖Qᵀ Q - I‖_F`,
   * - per-eigenpair residuals `‖A q_i - λ_i q_i‖₂` (and relative to `‖A‖_F ‖q_i‖₂`),
   * - trace invariant `|trace(A) - Σ λ_i|` and Frobenius invariant `|‖A‖_F - ‖λ‖₂|`.
   */
  fun diagnoseSymmetric(
    a: DenseMatrix,
    result: SymmetricEigenResult,
  ): EigenResult<SymmetricEigenDiagnostics> {
    if (!a.isSquare || a.rows != result.size) {
      return EigenResult.Err(
        EigenFailure.DimensionMismatch(
          "Matrix A (${a.rows}×${a.cols}) must be square with size matching result (${result.size})",
        ),
      )
    }

    val n = result.size
    val aFrob = when (val r = MatrixNorms.normFrobenius(a)) {
      is LinearAlgebraResult.Err -> return EigenResult.Err(EigenFailure.LinearAlgebra(r.failure))
      is LinearAlgebraResult.Ok -> r.value
    }
    val traceA = when (val r = a.trace()) {
      is LinearAlgebraResult.Err -> return EigenResult.Err(EigenFailure.LinearAlgebra(r.failure))
      is LinearAlgebraResult.Ok -> r.value
    }

    val eigs = result.copyEigenvalues()
    val q = result.copyEigenvectors()

    // Eigenvalue trace sum & Frobenius norm
    val eigSum = neumaierSum(eigs)
      ?: return EigenResult.Err(EigenFailure.NonFiniteOutput("diagnostics_trace", "Eigenvalue sum overflowed"))
    val traceErr = abs(traceA - eigSum)
    if (!traceErr.isFinite()) {
      return EigenResult.Err(
        EigenFailure.NonFiniteOutput("diagnostics_trace", "Trace invariant difference overflowed"),
      )
    }
    val relTraceErr = safeRatio(traceErr, abs(traceA), UndefinedRatioReason.ZERO_REFERENCE)

    val eigFrob = ErrorMetrics.l2NormOrNull(eigs)
      ?: return EigenResult.Err(EigenFailure.NonFiniteOutput("diagnostics_frobenius", "Eigenvalue L2 norm overflowed"))
    val frobInvErr = abs(aFrob - eigFrob)
    val relFrobInvErr = safeRatio(frobInvErr, aFrob, UndefinedRatioReason.ZERO_REFERENCE)
    val aFrobSqRaw = aFrob * aFrob
    val aFrobSq: Double? = if (aFrobSqRaw.isFinite()) MathTolerances.canonicalizeZero(aFrobSqRaw) else null
    val eigFrobSqRaw = eigFrob * eigFrob
    val eigFrobSq: Double? = if (eigFrobSqRaw.isFinite()) MathTolerances.canonicalizeZero(eigFrobSqRaw) else null

    // Per-eigenpair residuals: r_i = A q_i - λ_i q_i
    val qCol = DoubleArray(n)
    val aqCol = DoubleArray(n)
    val resCol = DoubleArray(n)
    val pairResiduals = mutableListOf<Double>()
    val relPairResiduals = mutableListOf<RatioValue>()
    var maxPairRes = 0.0

    for (col in 0 until n) {
      for (r in 0 until n) qCol[r] = q.getUnchecked(r, col)
      when (val mv = a.multiplyVectorInto(qCol, aqCol)) {
        is LinearAlgebraResult.Err -> return EigenResult.Err(EigenFailure.LinearAlgebra(mv.failure))
        is LinearAlgebraResult.Ok -> Unit
      }
      val lambda = eigs[col]
      for (r in 0 until n) {
        val diff = aqCol[r] - lambda * qCol[r]
        if (!diff.isFinite()) {
          return EigenResult.Err(
            EigenFailure.NonFiniteOutput(
              "diagnostics_residual",
              "Eigenpair $col residual overflowed at row $r",
            ),
          )
        }
        resCol[r] = MathTolerances.canonicalizeZero(diff)
      }
      val rNorm = ErrorMetrics.l2NormOrNull(resCol)
        ?: return EigenResult.Err(
          EigenFailure.NonFiniteOutput("diagnostics_residual", "Eigenpair $col residual norm overflowed"),
        )
      val qNorm = ErrorMetrics.l2NormOrNull(qCol)
        ?: return EigenResult.Err(
          EigenFailure.NonFiniteOutput("diagnostics_residual", "Eigenvector $col norm overflowed"),
        )
      pairResiduals.add(rNorm)
      if (rNorm > maxPairRes) maxPairRes = rNorm

      val denom = aFrob * qNorm
      val rel = when {
        denom == 0.0 -> RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
        !denom.isFinite() -> RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
        else -> safeRatio(rNorm, denom, UndefinedRatioReason.ZERO_REFERENCE)
      }
      relPairResiduals.add(rel)
    }

    // Reconstruction error: ‖A - Q Λ Qᵀ‖_F
    val reconDiff = DoubleArray(n * n)
    for (r in 0 until n) {
      for (c in 0 until n) {
        val acc = NeumaierAccumulator()
        if (!acc.add(a.getUnchecked(r, c))) {
          return EigenResult.Err(
            EigenFailure.NonFiniteOutput("diagnostics_reconstruction", "Reconstruction overflowed at ($r, $c)"),
          )
        }
        for (k in 0 until n) {
          val term = -q.getUnchecked(r, k) * eigs[k] * q.getUnchecked(c, k)
          if (!acc.add(term)) {
            return EigenResult.Err(
              EigenFailure.NonFiniteOutput(
                "diagnostics_reconstruction",
                "Reconstruction product overflowed at ($r, $c), k=$k",
              ),
            )
          }
        }
        val d = acc.resultOrNull()
          ?: return EigenResult.Err(
            EigenFailure.NonFiniteOutput("diagnostics_reconstruction", "Reconstruction sum overflowed at ($r, $c)"),
          )
        reconDiff[r * n + c] = MathTolerances.canonicalizeZero(d)
      }
    }
    val reconErr = scaledFrobeniusOrNull(reconDiff)
      ?: return EigenResult.Err(
        EigenFailure.NonFiniteOutput("diagnostics_reconstruction", "Reconstruction Frobenius norm overflowed"),
      )
    val relReconErr = safeRatio(reconErr, aFrob, UndefinedRatioReason.ZERO_REFERENCE)

    // Orthogonality error: ‖Qᵀ Q - I‖_F
    val orthoDiff = DoubleArray(n * n)
    for (i in 0 until n) {
      for (j in 0 until n) {
        val acc = NeumaierAccumulator()
        for (r in 0 until n) {
          if (!acc.add(q.getUnchecked(r, i) * q.getUnchecked(r, j))) {
            return EigenResult.Err(
              EigenFailure.NonFiniteOutput("diagnostics_orthogonality", "Gram matrix overflowed at ($i, $j)"),
            )
          }
        }
        val gram = acc.resultOrNull()
          ?: return EigenResult.Err(
            EigenFailure.NonFiniteOutput("diagnostics_orthogonality", "Gram matrix sum overflowed at ($i, $j)"),
          )
        val target = if (i == j) 1.0 else 0.0
        val err = gram - target
        if (!err.isFinite()) {
          return EigenResult.Err(
            EigenFailure.NonFiniteOutput("diagnostics_orthogonality", "Orthogonality difference overflowed at ($i, $j)"),
          )
        }
        orthoDiff[i * n + j] = MathTolerances.canonicalizeZero(err)
      }
    }
    val orthoErr = scaledFrobeniusOrNull(orthoDiff)
      ?: return EigenResult.Err(
        EigenFailure.NonFiniteOutput("diagnostics_orthogonality", "Orthogonality Frobenius norm overflowed"),
      )

    return EigenResult.Ok(
      SymmetricEigenDiagnostics(
        matrixFrobeniusNorm = aFrob,
        reconstructionErrorFrobenius = reconErr,
        relativeReconstructionError = relReconErr,
        orthogonalityErrorFrobenius = orthoErr,
        maxPairResidual = MathTolerances.canonicalizeZero(maxPairRes),
        pairResiduals = pairResiduals.toList(),
        relativePairResiduals = relPairResiduals.toList(),
        matrixTrace = traceA,
        eigenvalueSum = eigSum,
        traceInvariantError = MathTolerances.canonicalizeZero(traceErr),
        relativeTraceInvariantError = relTraceErr,
        matrixFrobeniusSquared = aFrobSq,
        eigenvalueSumSquares = eigFrobSq,
        frobeniusInvariantError = MathTolerances.canonicalizeZero(frobInvErr),
        relativeFrobeniusInvariantError = relFrobInvErr,
      ),
    )
  }

  /**
   * Computes posterior diagnostics for a generalized eigenproblem `A x = λ B x`:
   * - per-eigenpair residuals `‖A x_i - λ_i B x_i‖₂` and relative residuals
   *   `‖A x_i - λ_i B x_i‖₂ / (‖A‖_F ‖x_i‖₂ + |λ_i| ‖B‖_F ‖x_i‖₂)`,
   * - `‖Xᵀ B X - I‖_F` when [GeneralizedEigenResult.normalization] is `B_ORTHONORMAL`,
   * - `max_i |‖x_i‖₂ - 1|` when [GeneralizedEigenResult.normalization] is `EUCLIDEAN_UNIT`.
   */
  fun diagnoseGeneralized(
    a: DenseMatrix,
    b: DenseMatrix,
    result: GeneralizedEigenResult,
  ): EigenResult<GeneralizedEigenDiagnostics> {
    if (!a.isSquare || !b.isSquare || a.rows != b.rows || a.rows != result.size) {
      return EigenResult.Err(
        EigenFailure.DimensionMismatch(
          "Matrices A (${a.rows}×${a.cols}) and B (${b.rows}×${b.cols}) must be square and match result size (${result.size})",
        ),
      )
    }

    val n = result.size
    val aFrob = when (val r = MatrixNorms.normFrobenius(a)) {
      is LinearAlgebraResult.Err -> return EigenResult.Err(EigenFailure.LinearAlgebra(r.failure))
      is LinearAlgebraResult.Ok -> r.value
    }
    val bFrob = when (val r = MatrixNorms.normFrobenius(b)) {
      is LinearAlgebraResult.Err -> return EigenResult.Err(EigenFailure.LinearAlgebra(r.failure))
      is LinearAlgebraResult.Ok -> r.value
    }

    val eigs = result.copyEigenvalues()
    val x = result.copyEigenvectors()
    val xCol = DoubleArray(n)
    val axCol = DoubleArray(n)
    val bxCol = DoubleArray(n)
    val resCol = DoubleArray(n)

    val pairResiduals = mutableListOf<Double>()
    val relPairResiduals = mutableListOf<RatioValue>()
    var maxPairRes = 0.0
    var maxUnitNormErr = 0.0

    for (col in 0 until n) {
      for (r in 0 until n) xCol[r] = x.getUnchecked(r, col)
      when (val mv = a.multiplyVectorInto(xCol, axCol)) {
        is LinearAlgebraResult.Err -> return EigenResult.Err(EigenFailure.LinearAlgebra(mv.failure))
        is LinearAlgebraResult.Ok -> Unit
      }
      when (val mv = b.multiplyVectorInto(xCol, bxCol)) {
        is LinearAlgebraResult.Err -> return EigenResult.Err(EigenFailure.LinearAlgebra(mv.failure))
        is LinearAlgebraResult.Ok -> Unit
      }
      val lambda = eigs[col]
      for (r in 0 until n) {
        val diff = axCol[r] - lambda * bxCol[r]
        if (!diff.isFinite()) {
          return EigenResult.Err(
            EigenFailure.NonFiniteOutput(
              "diagnostics_generalized_residual",
              "Generalized eigenpair $col residual overflowed at row $r",
            ),
          )
        }
        resCol[r] = MathTolerances.canonicalizeZero(diff)
      }
      val rNorm = ErrorMetrics.l2NormOrNull(resCol)
        ?: return EigenResult.Err(
          EigenFailure.NonFiniteOutput(
            "diagnostics_generalized_residual",
            "Generalized eigenpair $col residual norm overflowed",
          ),
        )
      val xNorm = ErrorMetrics.l2NormOrNull(xCol)
        ?: return EigenResult.Err(
          EigenFailure.NonFiniteOutput(
            "diagnostics_generalized_residual",
            "Generalized eigenvector $col norm overflowed",
          ),
        )

      pairResiduals.add(rNorm)
      if (rNorm > maxPairRes) maxPairRes = rNorm

      val normErr = abs(xNorm - 1.0)
      if (normErr > maxUnitNormErr) maxUnitNormErr = normErr

      val termA = aFrob * xNorm
      val termB = abs(lambda) * bFrob * xNorm
      val denom = termA + termB
      val rel = when {
        !termA.isFinite() || !termB.isFinite() || !denom.isFinite() -> RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
        denom == 0.0 -> RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
        else -> safeRatio(rNorm, denom, UndefinedRatioReason.ZERO_DENOMINATOR)
      }
      relPairResiduals.add(rel)
    }

    val bOrthoErr: Double?
    val unitErr: Double?
    when (result.normalization) {
      GeneralizedNormalization.B_ORTHONORMAL -> {
        // Compute B X, then Xᵀ (B X) - I
        val bxData = DoubleArray(n * n)
        for (col in 0 until n) {
          for (r in 0 until n) xCol[r] = x.getUnchecked(r, col)
          when (val mv = b.multiplyVectorInto(xCol, bxCol)) {
            is LinearAlgebraResult.Err -> return EigenResult.Err(EigenFailure.LinearAlgebra(mv.failure))
            is LinearAlgebraResult.Ok -> Unit
          }
          for (r in 0 until n) bxData[r * n + col] = bxCol[r]
        }
        val bOrthoDiff = DoubleArray(n * n)
        for (i in 0 until n) {
          for (j in 0 until n) {
            val acc = NeumaierAccumulator()
            for (r in 0 until n) {
              if (!acc.add(x.getUnchecked(r, i) * bxData[r * n + j])) {
                return EigenResult.Err(
                  EigenFailure.NonFiniteOutput(
                    "diagnostics_b_orthogonality",
                    "B-Gram entry overflowed at ($i, $j)",
                  ),
                )
              }
            }
            val gram = acc.resultOrNull()
              ?: return EigenResult.Err(
                EigenFailure.NonFiniteOutput(
                  "diagnostics_b_orthogonality",
                  "B-Gram summation overflowed at ($i, $j)",
                ),
              )
            val target = if (i == j) 1.0 else 0.0
            val err = gram - target
            if (!err.isFinite()) {
              return EigenResult.Err(
                EigenFailure.NonFiniteOutput(
                  "diagnostics_b_orthogonality",
                  "B-orthogonality difference overflowed at ($i, $j)",
                ),
              )
            }
            bOrthoDiff[i * n + j] = MathTolerances.canonicalizeZero(err)
          }
        }
        bOrthoErr = scaledFrobeniusOrNull(bOrthoDiff)
          ?: return EigenResult.Err(
            EigenFailure.NonFiniteOutput(
              "diagnostics_b_orthogonality",
              "B-orthogonality Frobenius norm overflowed",
            ),
          )
        unitErr = null
      }

      GeneralizedNormalization.EUCLIDEAN_UNIT -> {
        bOrthoErr = null
        unitErr = MathTolerances.canonicalizeZero(maxUnitNormErr)
      }
    }

    return EigenResult.Ok(
      GeneralizedEigenDiagnostics(
        normalization = result.normalization,
        aFrobeniusNorm = aFrob,
        bFrobeniusNorm = bFrob,
        pairResiduals = pairResiduals.toList(),
        relativePairResiduals = relPairResiduals.toList(),
        maxPairResidual = MathTolerances.canonicalizeZero(maxPairRes),
        bOrthogonalityErrorFrobenius = bOrthoErr,
        euclideanNormErrorMax = unitErr,
      ),
    )
  }

  private fun safeRatio(num: Double, den: Double, zeroReason: UndefinedRatioReason): RatioValue {
    if (den == 0.0) return RatioValue.Undefined(zeroReason)
    val q = num / den
    return if (q.isFinite()) {
      RatioValue.Defined(MathTolerances.canonicalizeZero(q))
    } else {
      RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }
  }

  private fun scaledFrobeniusOrNull(values: DoubleArray): Double? {
    var maxAbs = 0.0
    for (v in values) {
      if (!v.isFinite()) return null
      val av = abs(v)
      if (av > maxAbs) maxAbs = av
    }
    if (maxAbs == 0.0) return 0.0
    val acc = NeumaierAccumulator()
    for (v in values) {
      val s = v / maxAbs
      if (!acc.add(s * s)) return null
    }
    val sumSq = acc.resultOrNull() ?: return null
    val norm = maxAbs * sqrt(sumSq)
    return if (norm.isFinite()) MathTolerances.canonicalizeZero(norm) else null
  }
}
