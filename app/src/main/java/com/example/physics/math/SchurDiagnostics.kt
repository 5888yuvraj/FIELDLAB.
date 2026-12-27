package com.example.physics.math

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Immutable posterior diagnostics for a Stage 2B-7b real Schur decomposition `A = Q T Qᵀ`.
 *
 * When `Q` was not computed (`computeSchurVectors == false`), [orthogonalityErrorFrobenius],
 * [reconstructionErrorFrobenius], and [relativeReconstructionError] are `null`.
 * Undefined dimensionless ratios (e.g., `‖A‖_F == 0.0` or `|trace(A)| == 0.0`) are represented
 * explicitly via [RatioValue.Undefined] and [UndefinedRatioReason].
 */
data class RealSchurDiagnostics(
  val matrixFrobeniusNorm: Double,
  val orthogonalityErrorFrobenius: Double?,
  val reconstructionErrorFrobenius: Double?,
  val relativeReconstructionError: RatioValue?,
  val matrixTrace: Double,
  val eigenvalueRealPartSum: Double,
  val traceInvariantError: Double,
  val relativeTraceInvariantError: RatioValue,
  val blocksPartitionValid: Boolean,
  val quasiUpperTriangularValid: Boolean,
  val maxSubBlockLeak: Double,
  val maxBlock2x2ImagMismatch: Double,
  val hasUnderflowedInputEntries: Boolean,
  val hasUnderflowedSchurEntries: Boolean,
  val underflowedOffBlockCount: Int,
  val underflowedOffBlockRelativeNorm: Double,
  val underflowToleranceSatisfied: Boolean,
  val maxCanonicalizationPerturbationRatio: Double,
)

/**
 * Pure-Kotlin posterior accuracy, structural-validity, and invariant diagnostics for
 * [RealSchurSolver] decompositions.
 *
 * Reuses [MatrixNorms], [NeumaierAccumulator], [neumaierSum], and [RatioValue] without mutating
 * the input matrix or the decomposition.
 */
object SchurDiagnostics {

  /**
   * Computes `O(n³)` posterior diagnostics for `A ≈ Q T Qᵀ` (or structural/invariant diagnostics
   * when `Q` is `null`).
   */
  fun diagnose(
    a: DenseMatrix,
    decomposition: RealSchurDecomposition,
  ): SchurResult<RealSchurDiagnostics> {
    if (!a.isSquare || a.rows != decomposition.size) {
      return SchurResult.Err(
        SchurFailure.DimensionMismatch(
          "Matrix A (${a.rows}×${a.cols}) must be square with size matching decomposition (${decomposition.size})",
        ),
      )
    }

    val n = decomposition.size
    val aFrob = when (val r = MatrixNorms.normFrobenius(a)) {
      is LinearAlgebraResult.Err -> return SchurResult.Err(SchurFailure.LinearAlgebra(r.failure))
      is LinearAlgebraResult.Ok -> r.value
    }
    val traceA = when (val r = a.trace()) {
      is LinearAlgebraResult.Err -> return SchurResult.Err(SchurFailure.LinearAlgebra(r.failure))
      is LinearAlgebraResult.Ok -> r.value
    }

    val t = decomposition.copyT()
    val q = decomposition.copyQ()
    val blocks = decomposition.blocks

    // Validate block partition, 1×1 / 2×2 structural contracts, and zero entries below blocks.
    val blockCheck = verifyBlocksAndStructure(n, t, blocks)

    // Trace invariant: |trace(A) - Σ Re(λ_i)| using expanded eigenvalues (real parts).
    val expanded = decomposition.copyExpandedEigenvalues()
    val realParts = DoubleArray(expanded.size) { idx -> expanded[idx].real }
    val eigRealSum = neumaierSum(realParts)
      ?: return SchurResult.Err(
        SchurFailure.NonFiniteOutput("diagnostics_trace", "Eigenvalue real-part sum overflowed"),
      )
    val traceErr = abs(traceA - eigRealSum)
    if (!traceErr.isFinite()) {
      return SchurResult.Err(
        SchurFailure.NonFiniteOutput("diagnostics_trace", "Trace invariant difference overflowed"),
      )
    }
    val relTraceErr = safeRatio(traceErr, abs(traceA), UndefinedRatioReason.ZERO_REFERENCE)

    // Optional Q-dependent diagnostics.
    val orthoErr: Double?
    val reconErr: Double?
    val relReconErr: RatioValue?
    if (q != null) {
      val orthoDiff = DoubleArray(n * n)
      for (i in 0 until n) {
        for (j in 0 until n) {
          val acc = NeumaierAccumulator()
          for (r in 0 until n) {
            if (!acc.add(q.getUnchecked(r, i) * q.getUnchecked(r, j))) {
              return SchurResult.Err(
                SchurFailure.NonFiniteOutput(
                  "diagnostics_orthogonality",
                  "Gram matrix product overflowed at ($i, $j)",
                ),
              )
            }
          }
          val gram = acc.resultOrNull()
            ?: return SchurResult.Err(
              SchurFailure.NonFiniteOutput(
                "diagnostics_orthogonality",
                "Gram matrix sum overflowed at ($i, $j)",
              ),
            )
          val err = if (i == j) gram - 1.0 else gram
          if (!err.isFinite()) {
            return SchurResult.Err(
              SchurFailure.NonFiniteOutput(
                "diagnostics_orthogonality",
                "Orthogonality residual overflowed at ($i, $j)",
              ),
            )
          }
          orthoDiff[i * n + j] = MathTolerances.canonicalizeZero(err)
        }
      }
      orthoErr = scaledFrobeniusOrNull(orthoDiff)
        ?: return SchurResult.Err(
          SchurFailure.NonFiniteOutput(
            "diagnostics_orthogonality",
            "Orthogonality Frobenius norm overflowed",
          ),
        )

      // Compute QT = Q * T first, then A - (QT) * Qᵀ.
      val qt = DoubleArray(n * n)
      for (r in 0 until n) {
        for (c in 0 until n) {
          val acc = NeumaierAccumulator()
          for (k in 0 until n) {
            if (!acc.add(q.getUnchecked(r, k) * t.getUnchecked(k, c))) {
              return SchurResult.Err(
                SchurFailure.NonFiniteOutput(
                  "diagnostics_reconstruction",
                  "Q*T product overflowed at ($r, $c), k=$k",
                ),
              )
            }
          }
          val v = acc.resultOrNull()
            ?: return SchurResult.Err(
              SchurFailure.NonFiniteOutput(
                "diagnostics_reconstruction",
                "Q*T sum overflowed at ($r, $c)",
              ),
            )
          qt[r * n + c] = v
        }
      }

      val reconDiff = DoubleArray(n * n)
      for (r in 0 until n) {
        for (c in 0 until n) {
          val acc = NeumaierAccumulator()
          if (!acc.add(a.getUnchecked(r, c))) {
            return SchurResult.Err(
              SchurFailure.NonFiniteOutput(
                "diagnostics_reconstruction",
                "Reconstruction overflowed at ($r, $c)",
              ),
            )
          }
          for (k in 0 until n) {
            val term = -qt[r * n + k] * q.getUnchecked(c, k)
            if (!acc.add(term)) {
              return SchurResult.Err(
                SchurFailure.NonFiniteOutput(
                  "diagnostics_reconstruction",
                  "Reconstruction product overflowed at ($r, $c), k=$k",
                ),
              )
            }
          }
          val d = acc.resultOrNull()
            ?: return SchurResult.Err(
              SchurFailure.NonFiniteOutput(
                "diagnostics_reconstruction",
                "Reconstruction sum overflowed at ($r, $c)",
              ),
            )
          reconDiff[r * n + c] = MathTolerances.canonicalizeZero(d)
        }
      }
      reconErr = scaledFrobeniusOrNull(reconDiff)
        ?: return SchurResult.Err(
          SchurFailure.NonFiniteOutput(
            "diagnostics_reconstruction",
            "Reconstruction Frobenius norm overflowed",
          ),
        )
      relReconErr = safeRatio(reconErr, aFrob, UndefinedRatioReason.ZERO_REFERENCE)
    } else {
      orthoErr = null
      reconErr = null
      relReconErr = null
    }

    val stats = decomposition.stats
    val underflowTol = RealSchurSolver.UNDERFLOW_FROBENIUS_TOL_FACTOR * MathTolerances.MACHINE_EPSILON_DOUBLE
    val underflowOk = stats.underflowedOffBlockRelativeNorm.isFinite() &&
      stats.underflowedOffBlockRelativeNorm <= underflowTol

    return SchurResult.Ok(
      RealSchurDiagnostics(
        matrixFrobeniusNorm = aFrob,
        orthogonalityErrorFrobenius = orthoErr,
        reconstructionErrorFrobenius = reconErr,
        relativeReconstructionError = relReconErr,
        matrixTrace = traceA,
        eigenvalueRealPartSum = eigRealSum,
        traceInvariantError = MathTolerances.canonicalizeZero(traceErr),
        relativeTraceInvariantError = relTraceErr,
        blocksPartitionValid = blockCheck.blocksPartitionValid,
        quasiUpperTriangularValid = blockCheck.quasiUpperTriangularValid,
        maxSubBlockLeak = MathTolerances.canonicalizeZero(blockCheck.maxSubBlockLeak),
        maxBlock2x2ImagMismatch = MathTolerances.canonicalizeZero(blockCheck.maxBlock2x2ImagMismatch),
        hasUnderflowedInputEntries = stats.hasUnderflowedInputEntries,
        hasUnderflowedSchurEntries = stats.hasUnderflowedSchurEntries,
        underflowedOffBlockCount = stats.underflowedOffBlockCount,
        underflowedOffBlockRelativeNorm = stats.underflowedOffBlockRelativeNorm,
        underflowToleranceSatisfied = underflowOk,
        maxCanonicalizationPerturbationRatio = stats.maxCanonicalizationPerturbationRatio,
      ),
    )
  }

  private data class BlockCheckResult(
    val blocksPartitionValid: Boolean,
    val quasiUpperTriangularValid: Boolean,
    val maxSubBlockLeak: Double,
    val maxBlock2x2ImagMismatch: Double,
  )

  private fun verifyBlocksAndStructure(
    n: Int,
    t: DenseMatrix,
    blocks: List<SchurBlock>,
  ): BlockCheckResult {
    var cursor = 0
    var partitionValid = true
    var maxImagMismatch = 0.0
    val blockOfRow = IntArray(n) { -1 }

    for ((blockIndex, block) in blocks.withIndex()) {
      if (block.startIndex != cursor || block.endIndex >= n) {
        partitionValid = false
        break
      }
      val s = block.startIndex
      when (block.size) {
        1 -> {
          blockOfRow[s] = blockIndex
          val eig = block.eigenvalue
          if (eig !is SchurEigenvalue.Real || eig.value != t.getUnchecked(s, s)) {
            partitionValid = false
          }
        }
        2 -> {
          blockOfRow[s] = blockIndex
          blockOfRow[s + 1] = blockIndex
          val eig = block.eigenvalue
          val a = t.getUnchecked(s, s)
          val b = t.getUnchecked(s, s + 1)
          val c = t.getUnchecked(s + 1, s)
          val d = t.getUnchecked(s + 1, s + 1)
          if (eig !is SchurEigenvalue.ComplexPair ||
            a != d ||
            eig.real != a ||
            b == 0.0 ||
            c == 0.0 ||
            (b > 0.0) == (c > 0.0)
          ) {
            partitionValid = false
            val tImag = if (b != 0.0 && c != 0.0 && (b > 0.0) != (c > 0.0)) {
              exactGeometricMean(b, c)
            } else {
              0.0
            }
            val mismatch = if (eig is SchurEigenvalue.ComplexPair) abs(eig.imagAbs - tImag) else 0.0
            if (mismatch > maxImagMismatch) maxImagMismatch = mismatch
          } else {
            val tImag = exactGeometricMean(b, c)
            val mismatch = abs(eig.imagAbs - tImag)
            if (mismatch > maxImagMismatch) maxImagMismatch = mismatch
          }
        }
        else -> {
          partitionValid = false
        }
      }
      cursor = block.endIndex + 1
    }
    if (cursor != n) partitionValid = false

    // Check strict zeros below diagonal blocks (and verify quasi-upper-triangular layout).
    var maxSubBlockLeak = 0.0
    var quasiValid = true
    for (r in 1 until n) {
      for (c in 0 until r) {
        val av = abs(t.getUnchecked(r, c))
        if (r - c >= 2 && av > 0.0) {
          quasiValid = false
        }
        if (partitionValid && blockOfRow[r] != blockOfRow[c] && av > 0.0) {
          if (av > maxSubBlockLeak) maxSubBlockLeak = av
          quasiValid = false
        }
      }
    }

    return BlockCheckResult(
      blocksPartitionValid = partitionValid,
      quasiUpperTriangularValid = quasiValid,
      maxSubBlockLeak = maxSubBlockLeak,
      maxBlock2x2ImagMismatch = maxImagMismatch,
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
