package com.example.physics.math

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Classifies unrepresentable numerical outcomes produced during exact scaling, unscaling, or
 * back-transformation without collapsing nonzero values into silent zeros or `±Infinity`.
 */
enum class UnrepresentableKind {
  OVERFLOW,
  UNDERFLOW_TO_ZERO,
  SUBNORMAL_PRECISION_LOSS,
}

/** Normalization convention for eigenvectors returned by [SymmetricEigenSolver.solveGeneralized]. */
enum class GeneralizedNormalization {
  /** Eigenvectors satisfy `Xᵀ B X = I` (with exact power-of-two unscaling by `2^{-m}`). */
  B_ORTHONORMAL,

  /** Eigenvectors satisfy `‖x_i‖₂ = 1` (scaled in the reduced space without the `2^{-m}` shift). */
  EUCLIDEAN_UNIT,
}

/**
 * Typed failure hierarchy for Stage 2B-7a real symmetric and generalized symmetric-definite
 * eigensolvers and diagnostics.
 *
 * Kept local to Stage 2B-7a so previously accepted Stage 2B-1 through Stage 2B-6 files remain
 * unmodified. When [LinearAlgebra] wraps a [LinearAlgebraFailure.NotPositiveDefinite] emitted by
 * `CholeskyDecomposition.factorize(B_s, ...)` during [SymmetricEigenSolver.solveGeneralized], its
 * `pivotValue` and `threshold` fields are expressed in the **scaled space of `B_s = 2^{-2m} B`**.
 */
sealed interface EigenFailure {
  data class InvalidInput(val detail: String) : EigenFailure
  data class DimensionMismatch(val detail: String) : EigenFailure
  data class NonFiniteInput(val detail: String) : EigenFailure

  data class InvalidTolerance(
    val name: String,
    val value: Double,
    val detail: String,
  ) : EigenFailure

  data class NonFiniteOutput(
    val stage: String,
    val detail: String,
    val totalRotations: Long = 0L,
    val sweepsPerformed: Int = 0,
  ) : EigenFailure

  data class UnrepresentableResult(
    val kind: UnrepresentableKind,
    val stage: String,
    val detail: String,
  ) : EigenFailure

  data class LinearAlgebra(val failure: LinearAlgebraFailure) : EigenFailure

  data class DidNotConverge(
    val sweepsPerformed: Int,
    val maxSweeps: Int,
    val totalRotations: Long,
    val offDiagonalNorm: Double,
    val threshold: Double,
    val detail: String,
  ) : EigenFailure

  data class Stagnated(
    val sweepsPerformed: Int,
    val totalRotations: Long,
    val offDiagonalNorm: Double,
    val threshold: Double,
    val detail: String,
  ) : EigenFailure

  data class LimitExceeded(
    val limitKind: String,
    val observed: Long,
    val limit: Long,
    val sweepsPerformed: Int,
    val totalRotations: Long,
    val offDiagonalNorm: Double?,
    val threshold: Double?,
    val detail: String,
  ) : EigenFailure
}

/** Result wrapper for Stage 2B-7a eigensolver and diagnostic routines. */
sealed interface EigenResult<out T> {
  data class Ok<T>(val value: T) : EigenResult<T>
  data class Err(val failure: EigenFailure) : EigenResult<Nothing>
}

/**
 * Plain immutable configuration for [SymmetricEigenSolver].
 *
 * All fields are validated inside solver routines (returning [EigenResult.Err] rather than
 * throwing exceptions).
 *
 * Accuracy note:
 * - Under default normwise stopping (`scaledSpdPairConvergence = false`), classical cyclic Jacobi
 *   provides normwise backward stability: `|λ̂_i - λ_i| ≤ O(p(n) ε) ‖A‖_F`,
 *   `‖Q̂ᵀ Q̂ - I‖_F ≤ O(p(n) ε)`, and `‖A - Q̂ Λ̂ Q̂ᵀ‖_F ≤ O(p(n) ε) ‖A‖_F`.
 * - Enabling [scaledSpdPairConvergence] adds the pair criterion
 *   `|a_pq| <= tol * sqrt(a_pp) * sqrt(a_qq)` whenever `a_pp > 0 && a_qq > 0`. High relative
 *   accuracy on small eigenvalues is conditionally expected only for SPD matrices `A = D H D` with
 *   well-conditioned scaled part `H` (`κ₂(H) ≪ 1/ε`)—not as a universal guarantee for arbitrary
 *   ill-conditioned inputs.
 */
data class SymmetricEigenConfig(
  val convergenceAbsTol: Double = 0.0,
  val convergenceRelTol: Double = 16.0 * MathTolerances.MACHINE_EPSILON_DOUBLE,
  val symAbsTol: Double = 0.0,
  val symRelTol: Double = 16.0 * MathTolerances.MACHINE_EPSILON_DOUBLE,
  val bSymAbsTol: Double = 0.0,
  val bSymRelTol: Double = 16.0 * MathTolerances.MACHINE_EPSILON_DOUBLE,
  val bPdTol: Double = 0.0,
  val scaledSpdPairConvergence: Boolean = false,
  val clusterAbsTol: Double = MathTolerances.DEFAULT_APPROX_ZERO_TOLERANCE,
  val clusterRelTol: Double = 1e-8,
  val maxMatrixOrder: Int = SymmetricEigenSolver.DEFAULT_MAX_MATRIX_ORDER,
  val maxSweeps: Int = SymmetricEigenSolver.DEFAULT_MAX_SWEEPS,
  val maxTotalRotations: Long = SymmetricEigenSolver.DEFAULT_MAX_TOTAL_ROTATIONS,
)

/**
 * Contiguous cluster of numerically close eigenvalues in ascending order.
 *
 * Grouping uses the strictly pair-local scale `s_i = max(|λ_{i-1}|, |λ_i|)` and threshold
 * `tol = max(clusterAbsTol, clusterRelTol * s_i)` with single-linkage contiguous chaining.
 * [spread] is `null` only if `maxValue - minValue` overflows `Double.MAX_VALUE`.
 */
data class EigenvalueCluster(
  val startIndex: Int,
  val endIndex: Int,
  val multiplicity: Int,
  val minValue: Double,
  val maxValue: Double,
  val representative: Double,
  val spread: Double?,
) {
  val isRepeated: Boolean
    get() = multiplicity > 1
}

/** Deterministic execution statistics and metadata for a symmetric eigensolve. */
data class SymmetricEigenStats(
  val matrixOrder: Int,
  val sweepsPerformed: Int,
  val totalRotations: Long,
  val finalOffDiagonalNorm: Double,
  val convergenceThreshold: Double,
  val scalingExponent: Int,
  val scalingFactor: Double,
  val usedExactDiagonalPath: Boolean,
  val hasSubnormalEigenvalues: Boolean,
  val hasSubnormalEigenvectorComponents: Boolean,
  val hasSubnormalInputs: Boolean = false,
)

/**
 * Immutable result of the real symmetric eigendecomposition `A = Q Λ Qᵀ`.
 *
 * Eigenvalues are sorted ascending; each eigenvector column has its largest-magnitude component
 * positive (lowest-index tie-break). All exposed arrays and matrices are defensive copies.
 */
class SymmetricEigenResult internal constructor(
  val size: Int,
  private val eigenvalues: DoubleArray,
  private val eigenvectors: DenseMatrix,
  clusters: List<EigenvalueCluster>,
  val stats: SymmetricEigenStats,
) {
  /** Immutable list of detected contiguous eigenvalue clusters in ascending order. */
  val clusters: List<EigenvalueCluster> = clusters.toList()

  /** Returns the eigenvalue at ascending index [index]. */
  fun eigenvalueAt(index: Int): Double {
    require(index in 0 until size) { "index ($index) out of bounds [0, $size)" }
    return eigenvalues[index]
  }

  /** Returns a defensive copy of the ascending eigenvalue array. */
  fun copyEigenvalues(): DoubleArray = eigenvalues.copyOf()

  /** Copies the ascending eigenvalues into [target]. */
  fun copyEigenvaluesInto(target: DoubleArray): EigenResult<Unit> {
    if (target.size != size) {
      return EigenResult.Err(
        EigenFailure.DimensionMismatch("target length (${target.size}) must equal $size"),
      )
    }
    eigenvalues.copyInto(target)
    return EigenResult.Ok(Unit)
  }

  /** Returns a defensive copy of the orthogonal eigenvector matrix `Q` (columns match eigenvalues). */
  fun copyEigenvectors(): DenseMatrix = DenseMatrix.fromOwnedRowMajor(size, size, eigenvectors.copyData())

  /** Returns a defensive copy of eigenvector column [index]. */
  fun copyEigenvector(index: Int): DoubleArray {
    require(index in 0 until size) { "index ($index) out of bounds [0, $size)" }
    return eigenvectors.copyColumn(index)
  }

  /** Copies eigenvector column [index] into [target]. */
  fun copyEigenvectorInto(index: Int, target: DoubleArray): EigenResult<Unit> {
    if (index !in 0 until size) {
      return EigenResult.Err(
        EigenFailure.InvalidInput("index ($index) out of bounds [0, $size)"),
      )
    }
    return when (val r = eigenvectors.copyColumnInto(index, target)) {
      is LinearAlgebraResult.Err -> EigenResult.Err(EigenFailure.LinearAlgebra(r.failure))
      is LinearAlgebraResult.Ok -> EigenResult.Ok(Unit)
    }
  }
}

/**
 * Immutable result of the generalized symmetric-definite eigendecomposition `A x = λ B x`.
 *
 * Eigenvalues are sorted ascending; each eigenvector column has its largest-magnitude component
 * positive (lowest-index tie-break). All exposed arrays and matrices are defensive copies.
 */
class GeneralizedEigenResult internal constructor(
  val size: Int,
  val normalization: GeneralizedNormalization,
  private val eigenvalues: DoubleArray,
  private val eigenvectors: DenseMatrix,
  clusters: List<EigenvalueCluster>,
  val stats: SymmetricEigenStats,
  val aScalingExponent: Int,
  val bScalingExponent: Int,
) {
  /** Immutable list of detected contiguous eigenvalue clusters in ascending order. */
  val clusters: List<EigenvalueCluster> = clusters.toList()

  /** Returns the eigenvalue at ascending index [index]. */
  fun eigenvalueAt(index: Int): Double {
    require(index in 0 until size) { "index ($index) out of bounds [0, $size)" }
    return eigenvalues[index]
  }

  /** Returns a defensive copy of the ascending eigenvalue array. */
  fun copyEigenvalues(): DoubleArray = eigenvalues.copyOf()

  /** Copies the ascending eigenvalues into [target]. */
  fun copyEigenvaluesInto(target: DoubleArray): EigenResult<Unit> {
    if (target.size != size) {
      return EigenResult.Err(
        EigenFailure.DimensionMismatch("target length (${target.size}) must equal $size"),
      )
    }
    eigenvalues.copyInto(target)
    return EigenResult.Ok(Unit)
  }

  /** Returns a defensive copy of the eigenvector matrix `X` (columns match eigenvalues). */
  fun copyEigenvectors(): DenseMatrix = DenseMatrix.fromOwnedRowMajor(size, size, eigenvectors.copyData())

  /** Returns a defensive copy of eigenvector column [index]. */
  fun copyEigenvector(index: Int): DoubleArray {
    require(index in 0 until size) { "index ($index) out of bounds [0, $size)" }
    return eigenvectors.copyColumn(index)
  }

  /** Copies eigenvector column [index] into [target]. */
  fun copyEigenvectorInto(index: Int, target: DoubleArray): EigenResult<Unit> {
    if (index !in 0 until size) {
      return EigenResult.Err(
        EigenFailure.InvalidInput("index ($index) out of bounds [0, $size)"),
      )
    }
    return when (val r = eigenvectors.copyColumnInto(index, target)) {
      is LinearAlgebraResult.Err -> EigenResult.Err(EigenFailure.LinearAlgebra(r.failure))
      is LinearAlgebraResult.Ok -> EigenResult.Ok(Unit)
    }
  }
}

/** Scale-safe Jacobi rotation parameters for eliminating off-diagonal entry `(p, q)`. */
internal data class JacobiRotation(
  val t: Double,
  val c: Double,
  val s: Double,
  val tauRot: Double,
)

/**
 * Internal seam for applying a Jacobi similarity rotation to working array [work] and eigenvector
 * accumulator [q]. Returns `true` if any bit of [work] changed, `false` if the rotation was an
 * effective no-op, or `null` if any intermediate or updated entry became non-finite.
 */
internal fun interface JacobiRotationApplier {
  fun apply(
    work: DoubleArray,
    q: DoubleArray,
    n: Int,
    p: Int,
    qIdx: Int,
    rot: JacobiRotation,
  ): Boolean?
}

/**
 * Computes the unbiased binary64 exponent `e` such that `|value| ∈ [2^e, 2^{e+1})` for any finite
 * nonzero [value]. Handles both normal and subnormal values without logarithms.
 */
internal fun extractBinaryExponent(value: Double): Int {
  require(value.isFinite() && value != 0.0) { "Expected finite nonzero Double, got $value" }
  val absBits = value.toRawBits() and 0x7FFF_FFFF_FFFF_FFFFL
  val biasedExp = ((absBits ushr 52) and 0x7FFL).toInt()
  return if (biasedExp > 0) {
    biasedExp - 1023
  } else {
    val leadingBitPos = 63 - absBits.countLeadingZeroBits()
    leadingBitPos - 1074
  }
}

/**
 * Exact single-rounding IEEE-754 binary64 power-of-two scaling (`value * 2^exp`), equivalent to
 * `ldexp` with round-to-nearest-even rounding for subnormals and zero double-rounding.
 *
 * Canonicalizes `-0.0` to `+0.0`.
 */
internal fun scaleByPow2Exact(value: Double, exp: Int): Double {
  if (!value.isFinite()) return value
  if (value == 0.0) return 0.0
  if (exp == 0) return MathTolerances.canonicalizeZero(value)

  val rawBits = value.toRawBits()
  val signBit = rawBits and Long.MIN_VALUE
  val absBits = rawBits and 0x7FFF_FFFF_FFFF_FFFFL
  val biasedExp = ((absBits ushr 52) and 0x7FFL).toInt()
  val frac = absBits and 0x000F_FFFF_FFFF_FFFFL

  val sig: Long
  val binExp: Int
  if (biasedExp > 0) {
    sig = (1L shl 52) or frac
    binExp = biasedExp - 1023
  } else {
    val leadingBitPos = 63 - frac.countLeadingZeroBits()
    val shiftNorm = 52 - leadingBitPos
    sig = frac shl shiftNorm
    binExp = -1022 - shiftNorm
  }

  val targetExp = binExp.toLong() + exp.toLong()
  if (targetExp > 1023L) {
    return Double.fromBits(signBit or 0x7FF0_0000_0000_0000L)
  }
  if (targetExp >= -1022L) {
    val newBiased = targetExp + 1023L
    val newFrac = sig and 0x000F_FFFF_FFFF_FFFFL
    return Double.fromBits(signBit or (newBiased shl 52) or newFrac)
  }

  val rightShiftLong = -1022L - targetExp
  if (rightShiftLong > 53L) {
    return 0.0
  }
  val rShift = rightShiftLong.toInt()
  val quotient = sig ushr rShift
  val halfway = 1L shl (rShift - 1)
  val remMask = (1L shl rShift) - 1L
  val rem = sig and remMask
  val rounded = if (rem > halfway || (rem == halfway && (quotient and 1L) != 0L)) {
    quotient + 1L
  } else {
    quotient
  }
  if (rounded == 0L) return 0.0
  return Double.fromBits(signBit or rounded)
}

/**
 * Computes a scale-safe Jacobi rotation parameter set eliminating `a_pq` without forming the
 * overflow-/underflow-prone expression `(a_qq - a_pp) / (2 * a_pq)`.
 *
 * Returns `null` if `apq == 0.0` or if `t` or `s` underflows to zero.
 */
internal fun computeJacobiRotation(
  app: Double,
  aqq: Double,
  apq: Double,
): JacobiRotation? {
  if (apq == 0.0) return null
  val halfDiff = 0.5 * aqq - 0.5 * app
  val absDiff = abs(halfDiff)
  val absPq = abs(apq)
  val tauSign = if (halfDiff >= 0.0) {
    if (apq >= 0.0) 1.0 else -1.0
  } else {
    if (apq >= 0.0) -1.0 else 1.0
  }
  val t = if (absDiff >= absPq) {
    val r = absPq / absDiff
    tauSign * r / (1.0 + hypot(1.0, r))
  } else {
    val tau = if (halfDiff == 0.0) 0.0 else halfDiff / apq
    tauSign / (abs(tau) + hypot(1.0, tau))
  }
  if (t == 0.0 || !t.isFinite()) return null
  val c = 1.0 / hypot(1.0, t)
  val sRot = t * c
  if (sRot == 0.0 || !c.isFinite() || !sRot.isFinite()) return null
  val tauRot = sRot / (1.0 + c)
  if (!tauRot.isFinite()) return null
  return JacobiRotation(t = t, c = c, s = sRot, tauRot = tauRot)
}

/**
 * Pure-Kotlin classical cyclic Jacobi eigensolver for real symmetric (`A = Q Λ Qᵀ`) and
 * generalized symmetric-definite (`A x = λ B x`) problems.
 *
 * Reuses [DenseMatrix], [MatrixNorms], [CholeskyDecomposition], [TriangularSolvers],
 * [MathTolerances], [ErrorMetrics], and [NeumaierAccumulator] without modifying any existing file.
 */
object SymmetricEigenSolver {
  const val DEFAULT_MAX_MATRIX_ORDER: Int = 256
  const val HARD_MAX_MATRIX_ORDER: Int = 512
  const val DEFAULT_MAX_SWEEPS: Int = 100
  const val HARD_MAX_SWEEPS: Int = 1000
  const val DEFAULT_MAX_TOTAL_ROTATIONS: Long = 10_000_000L
  const val HARD_MAX_TOTAL_ROTATIONS: Long = 100_000_000L

  private const val SCALE_UPPER_THRESHOLD: Double = 1e150
  private const val SCALE_LOWER_THRESHOLD: Double = 1e-150
  private const val RUTISHAUSER_START_SWEEP: Int = 4

  internal val defaultRotationApplier: JacobiRotationApplier = JacobiRotationApplier { work, q, n, p, qIdx, rot ->
    val pOff = p * n
    val qOff = qIdx * n
    val app = work[pOff + p]
    val aqq = work[qOff + qIdx]
    val apq = work[pOff + qIdx]
    val t = rot.t
    val s = rot.s
    val tauRot = rot.tauRot

    val delta = t * apq
    if (!delta.isFinite()) return@JacobiRotationApplier null
    val newApp = app - delta
    val newAqq = aqq + delta
    if (!newApp.isFinite() || !newAqq.isFinite()) return@JacobiRotationApplier null

    var changed = (newApp != app) || (newAqq != aqq)

    // First verify off-diagonal updates won't produce non-finite intermediates and detect bit changes.
    for (i in 0 until n) {
      if (i == p || i == qIdx) continue
      val iOff = i * n
      val aip = work[iOff + p]
      val aiq = work[iOff + qIdx]
      val newAip = aip - s * (aiq + tauRot * aip)
      val newAiq = aiq + s * (aip - tauRot * aiq)
      if (!newAip.isFinite() || !newAiq.isFinite()) return@JacobiRotationApplier null
      if (newAip != aip || newAiq != aiq) changed = true
    }

    // Never forcibly zero a_pq when the computed rotation produced no bit change in work.
    if (!changed) return@JacobiRotationApplier false

    work[pOff + p] = MathTolerances.canonicalizeZero(newApp)
    work[qOff + qIdx] = MathTolerances.canonicalizeZero(newAqq)
    work[pOff + qIdx] = 0.0
    work[qOff + p] = 0.0

    for (i in 0 until n) {
      if (i == p || i == qIdx) continue
      val iOff = i * n
      val aip = work[iOff + p]
      val aiq = work[iOff + qIdx]
      val newAip = MathTolerances.canonicalizeZero(aip - s * (aiq + tauRot * aip))
      val newAiq = MathTolerances.canonicalizeZero(aiq + s * (aip - tauRot * aiq))
      work[iOff + p] = newAip
      work[pOff + i] = newAip
      work[iOff + qIdx] = newAiq
      work[qOff + i] = newAiq
    }

    for (i in 0 until n) {
      val iOff = i * n
      val qip = q[iOff + p]
      val qiq = q[iOff + qIdx]
      val newQip = qip - s * (qiq + tauRot * qip)
      val newQiq = qiq + s * (qip - tauRot * qiq)
      if (!newQip.isFinite() || !newQiq.isFinite()) return@JacobiRotationApplier null
      q[iOff + p] = MathTolerances.canonicalizeZero(newQip)
      q[iOff + qIdx] = MathTolerances.canonicalizeZero(newQiq)
    }

    true
  }

  /**
   * Computes the real symmetric eigendecomposition `A = Q Λ Qᵀ` via scaled classical cyclic Jacobi.
   */
  fun solve(
    a: DenseMatrix,
    config: SymmetricEigenConfig = SymmetricEigenConfig(),
  ): EigenResult<SymmetricEigenResult> = solveInternal(a, config, defaultRotationApplier)

  /**
   * Internal entry point supporting deterministic rotation-application failure testing via
   * [rotationApplier] without exposing any test hook on the public API.
   */
  internal fun solveInternal(
    a: DenseMatrix,
    config: SymmetricEigenConfig,
    rotationApplier: JacobiRotationApplier,
  ): EigenResult<SymmetricEigenResult> {
    // 1. Config validation
    validateConfig(config)?.let { return EigenResult.Err(it) }

    // 2. Shape check
    if (!a.isSquare) {
      return EigenResult.Err(
        EigenFailure.DimensionMismatch(
          "Symmetric eigensolver requires a square matrix, got ${a.rows}×${a.cols}",
        ),
      )
    }

    // 3. Matrix-order work limit (strictly BEFORE exact-diagonal fast path)
    val n = a.rows
    if (n > config.maxMatrixOrder) {
      return EigenResult.Err(
        EigenFailure.LimitExceeded(
          limitKind = "matrix_order",
          observed = n.toLong(),
          limit = config.maxMatrixOrder.toLong(),
          sweepsPerformed = 0,
          totalRotations = 0L,
          offDiagonalNorm = null,
          threshold = null,
          detail = "Matrix order $n exceeds configured maxMatrixOrder ${config.maxMatrixOrder}",
        ),
      )
    }

    // 4. Finiteness check (defensive against any hypothetical non-finite source)
    validateFiniteMatrix(a, "A")?.let { return EigenResult.Err(it) }

    // 5. Symmetry check on original unscaled A
    checkSymmetry(a, config.symAbsTol, config.symRelTol, "A")?.let { return EigenResult.Err(it) }

    val hasSubnormalInputs = hasSubnormalEntries(a)

    // 6. Exact-diagonal fast path (0 sweeps, 0 rotations, no scaling)
    if (isExactDiagonal(a)) {
      val diagValues = DoubleArray(n) { i -> MathTolerances.canonicalizeZero(a.getUnchecked(i, i)) }
      val qIdentity = identityFlat(n)
      sortAndCanonicalize(diagValues, qIdentity, n)
      val clusters = detectEigenvalueClusters(diagValues, config.clusterAbsTol, config.clusterRelTol)
      val stats = SymmetricEigenStats(
        matrixOrder = n,
        sweepsPerformed = 0,
        totalRotations = 0L,
        finalOffDiagonalNorm = 0.0,
        convergenceThreshold = 0.0,
        scalingExponent = 0,
        scalingFactor = 1.0,
        usedExactDiagonalPath = true,
        hasSubnormalEigenvalues = hasSubnormalArray(diagValues),
        hasSubnormalEigenvectorComponents = hasSubnormalArray(qIdentity),
        hasSubnormalInputs = hasSubnormalInputs,
      )
      return EigenResult.Ok(
        SymmetricEigenResult(
          size = n,
          eigenvalues = diagValues,
          eigenvectors = DenseMatrix.fromOwnedRowMajor(n, n, qIdentity),
          clusters = clusters,
          stats = stats,
        ),
      )
    }

    // 7. Normwise power-of-two scaling (for extreme magnitudes)
    val maxAbs = MatrixNorms.normMax(a)
    val shiftExp = if (maxAbs > 0.0 && (maxAbs > SCALE_UPPER_THRESHOLD || maxAbs < SCALE_LOWER_THRESHOLD)) {
      extractBinaryExponent(maxAbs)
    } else {
      0
    }
    val scalingFactor = if (shiftExp == 0) 1.0 else scaleByPow2Exact(1.0, shiftExp)
    val work = DoubleArray(n * n)
    for (r in 0 until n) {
      val rowOff = r * n
      // Symmetrize into exact symmetric working copy while scaling.
      work[rowOff + r] = scaleEntryUnchecked(a.getUnchecked(r, r), -shiftExp)
      for (c in r + 1 until n) {
        val avg = halvedAverage(a.getUnchecked(r, c), a.getUnchecked(c, r))
        val scaled = scaleEntryUnchecked(avg, -shiftExp)
        work[rowOff + c] = scaled
        work[c * n + r] = scaled
      }
    }

    val scaledFrob = computeFrobeniusFromFlat(work, n)
      ?: return EigenResult.Err(
        EigenFailure.NonFiniteOutput(
          stage = "initial_norm",
          detail = "Scaled matrix Frobenius norm overflowed",
        ),
      )
    val scaledAbsTol = if (shiftExp == 0) {
      config.convergenceAbsTol
    } else {
      scaleByPow2Exact(config.convergenceAbsTol, -shiftExp)
    }
    val relTerm = config.convergenceRelTol * scaledFrob
    val threshold = if (!relTerm.isFinite()) {
      return EigenResult.Err(
        EigenFailure.NonFiniteOutput(
          stage = "convergence_threshold",
          detail = "Convergence threshold overflowed for scaled Frobenius norm $scaledFrob",
        ),
      )
    } else {
      max(scaledAbsTol, relTerm)
    }

    val qData = identityFlat(n)
    var totalRotations = 0L
    var sweepsPerformed = 0

    // 8. Pre-sweep convergence check (0 sweeps, 0 rotations if already converged)
    val initialOffNorm = computeOffDiagonalNorm(work, n)
      ?: return EigenResult.Err(
        EigenFailure.NonFiniteOutput(
          stage = "initial_off_norm",
          detail = "Initial off-diagonal norm overflowed",
        ),
      )
    if (isConverged(work, n, initialOffNorm, threshold, config.scaledSpdPairConvergence, config.convergenceRelTol)) {
      val eigs = DoubleArray(n) { i -> MathTolerances.canonicalizeZero(scaleByPow2Exact(work[i * n + i], shiftExp)) }
      sortAndCanonicalize(eigs, qData, n)
      val clusters = detectEigenvalueClusters(eigs, config.clusterAbsTol, config.clusterRelTol)
      val finalOffUnscaled = if (shiftExp == 0) initialOffNorm else scaleByPow2Exact(initialOffNorm, shiftExp)
      val finalTolUnscaled = if (shiftExp == 0) threshold else scaleByPow2Exact(threshold, shiftExp)
      val stats = SymmetricEigenStats(
        matrixOrder = n,
        sweepsPerformed = 0,
        totalRotations = 0L,
        finalOffDiagonalNorm = finalOffUnscaled,
        convergenceThreshold = finalTolUnscaled,
        scalingExponent = shiftExp,
        scalingFactor = scalingFactor,
        usedExactDiagonalPath = false,
        hasSubnormalEigenvalues = hasSubnormalArray(eigs),
        hasSubnormalEigenvectorComponents = hasSubnormalArray(qData),
        hasSubnormalInputs = hasSubnormalInputs,
      )
      return EigenResult.Ok(
        SymmetricEigenResult(
          size = n,
          eigenvalues = eigs,
          eigenvectors = DenseMatrix.fromOwnedRowMajor(n, n, qData),
          clusters = clusters,
          stats = stats,
        ),
      )
    }

    // 9. Cyclic Jacobi loop with exact Step A–Step E rotation-budget semantics
    var lastOffNorm = initialOffNorm
    var converged = false

    sweepLoop@ for (sweep in 1..config.maxSweeps) {
      sweepsPerformed = sweep
      var rotationsInSweep = 0

      for (p in 0 until n) {
        for (qIdx in (p + 1) until n) {
          val apq = work[p * n + qIdx]
          if (apq == 0.0) continue

          val app = work[p * n + p]
          val aqq = work[qIdx * n + qIdx]

          // Rutishauser no-op guard after sweep 4 when scaled SPD pair convergence is disabled.
          if (sweep > RUTISHAUSER_START_SWEEP && !config.scaledSpdPairConvergence) {
            val absPq = abs(apq)
            val absPp = abs(app)
            val absQq = abs(aqq)
            val minDiag = min(absPp, absQq)
            if (absPp + absPq == absPp &&
              absQq + absPq == absQq &&
              absPq <= 0.5 * MathTolerances.MACHINE_EPSILON_DOUBLE * minDiag
            ) {
              continue
            }
          }

          val rot = computeJacobiRotation(app, aqq, apq) ?: continue

          // Step A: Budget check strictly BEFORE execution.
          if (totalRotations >= config.maxTotalRotations) {
            val offNow = computeOffDiagonalNorm(work, n) ?: Double.POSITIVE_INFINITY
            return EigenResult.Err(
              EigenFailure.LimitExceeded(
                limitKind = "total_rotations",
                observed = totalRotations,
                limit = config.maxTotalRotations,
                sweepsPerformed = sweepsPerformed,
                totalRotations = totalRotations,
                offDiagonalNorm = if (offNow.isFinite()) scaleIfFinite(offNow, shiftExp) else null,
                threshold = scaleIfFinite(threshold, shiftExp),
                detail = "Rotation budget ${config.maxTotalRotations} exhausted before convergence at sweep $sweep",
              ),
            )
          }

          // Step B: Consume budget immediately before applying the rotation.
          totalRotations += 1L

          // Step C: Apply rotation and check finiteness.
          val changed = rotationApplier.apply(work, qData, n, p, qIdx, rot)
            ?: return EigenResult.Err(
              EigenFailure.NonFiniteOutput(
                stage = "jacobi_rotation",
                detail = "Non-finite intermediate during Jacobi rotation #$totalRotations at ($p, $qIdx), sweep $sweep",
                totalRotations = totalRotations,
                sweepsPerformed = sweepsPerformed,
              ),
            )

          // Step D: Track effective state change (do not zero ineffective off-diagonals).
          if (changed) {
            rotationsInSweep += 1
          }

          // Step E: Immediate full convergence check right after the final permitted rotation.
          if (totalRotations == config.maxTotalRotations) {
            val offNow = computeOffDiagonalNorm(work, n)
              ?: return EigenResult.Err(
                EigenFailure.NonFiniteOutput(
                  stage = "off_norm",
                  detail = "Off-diagonal norm overflowed after rotation #$totalRotations",
                  totalRotations = totalRotations,
                  sweepsPerformed = sweepsPerformed,
                ),
              )
            lastOffNorm = offNow
            if (isConverged(work, n, offNow, threshold, config.scaledSpdPairConvergence, config.convergenceRelTol)) {
              converged = true
              break@sweepLoop
            }
          }
        }
      }

      // End-of-sweep precedence: Ok -> Stagnated -> LimitExceeded -> DidNotConverge -> next sweep.
      val offNow = computeOffDiagonalNorm(work, n)
        ?: return EigenResult.Err(
          EigenFailure.NonFiniteOutput(
            stage = "off_norm",
            detail = "Off-diagonal norm overflowed at end of sweep $sweep",
            totalRotations = totalRotations,
            sweepsPerformed = sweepsPerformed,
          ),
        )
      lastOffNorm = offNow

      if (isConverged(work, n, offNow, threshold, config.scaledSpdPairConvergence, config.convergenceRelTol)) {
        converged = true
        break@sweepLoop
      }

      if (rotationsInSweep == 0) {
        return EigenResult.Err(
          EigenFailure.Stagnated(
            sweepsPerformed = sweepsPerformed,
            totalRotations = totalRotations,
            offDiagonalNorm = scaleIfFinite(offNow, shiftExp) ?: offNow,
            threshold = scaleIfFinite(threshold, shiftExp) ?: threshold,
            detail = "Cyclic Jacobi stagnated in sweep $sweep with zero effective rotations",
          ),
        )
      }

      if (totalRotations >= config.maxTotalRotations) {
        return EigenResult.Err(
          EigenFailure.LimitExceeded(
            limitKind = "total_rotations",
            observed = totalRotations,
            limit = config.maxTotalRotations,
            sweepsPerformed = sweepsPerformed,
            totalRotations = totalRotations,
            offDiagonalNorm = scaleIfFinite(offNow, shiftExp),
            threshold = scaleIfFinite(threshold, shiftExp),
            detail = "Rotation budget ${config.maxTotalRotations} exhausted at end of sweep $sweep before convergence",
          ),
        )
      }

      if (sweep >= config.maxSweeps) {
        return EigenResult.Err(
          EigenFailure.DidNotConverge(
            sweepsPerformed = sweepsPerformed,
            maxSweeps = config.maxSweeps,
            totalRotations = totalRotations,
            offDiagonalNorm = scaleIfFinite(offNow, shiftExp) ?: offNow,
            threshold = scaleIfFinite(threshold, shiftExp) ?: threshold,
            detail = "Cyclic Jacobi did not converge within maxSweeps=${config.maxSweeps}",
          ),
        )
      }
    }

    if (!converged) {
      return EigenResult.Err(
        EigenFailure.DidNotConverge(
          sweepsPerformed = sweepsPerformed,
          maxSweeps = config.maxSweeps,
          totalRotations = totalRotations,
          offDiagonalNorm = scaleIfFinite(lastOffNorm, shiftExp) ?: lastOffNorm,
          threshold = scaleIfFinite(threshold, shiftExp) ?: threshold,
          detail = "Cyclic Jacobi terminated without convergence",
        ),
      )
    }

    // 10. Unscaling, ascending sort, sign canonicalization, scale-local cluster detection, stats.
    val eigenvalues = DoubleArray(n)
    for (i in 0 until n) {
      val scaledEig = work[i * n + i]
      val unscaled = scaleByPow2Exact(scaledEig, shiftExp)
      if (!unscaled.isFinite()) {
        return EigenResult.Err(
          EigenFailure.UnrepresentableResult(
            kind = UnrepresentableKind.OVERFLOW,
            stage = "unscale_eigenvalues",
            detail = "Eigenvalue $i overflowed while unscaling by 2^$shiftExp",
          ),
        )
      }
      if (scaledEig != 0.0 && unscaled == 0.0) {
        return EigenResult.Err(
          EigenFailure.UnrepresentableResult(
            kind = UnrepresentableKind.UNDERFLOW_TO_ZERO,
            stage = "unscale_eigenvalues",
            detail = "Nonzero eigenvalue $i ($scaledEig) underflowed to 0.0 while unscaling by 2^$shiftExp",
          ),
        )
      }
      eigenvalues[i] = MathTolerances.canonicalizeZero(unscaled)
    }

    sortAndCanonicalize(eigenvalues, qData, n)
    val clusters = detectEigenvalueClusters(eigenvalues, config.clusterAbsTol, config.clusterRelTol)
    val finalOffUnscaled = if (shiftExp == 0) lastOffNorm else scaleByPow2Exact(lastOffNorm, shiftExp)
    val finalTolUnscaled = if (shiftExp == 0) threshold else scaleByPow2Exact(threshold, shiftExp)

    val stats = SymmetricEigenStats(
      matrixOrder = n,
      sweepsPerformed = sweepsPerformed,
      totalRotations = totalRotations,
      finalOffDiagonalNorm = MathTolerances.canonicalizeZero(finalOffUnscaled),
      convergenceThreshold = MathTolerances.canonicalizeZero(finalTolUnscaled),
      scalingExponent = shiftExp,
      scalingFactor = scalingFactor,
      usedExactDiagonalPath = false,
      hasSubnormalEigenvalues = hasSubnormalArray(eigenvalues),
      hasSubnormalEigenvectorComponents = hasSubnormalArray(qData),
      hasSubnormalInputs = hasSubnormalInputs,
    )

    return EigenResult.Ok(
      SymmetricEigenResult(
        size = n,
        eigenvalues = eigenvalues,
        eigenvectors = DenseMatrix.fromOwnedRowMajor(n, n, qData),
        clusters = clusters,
        stats = stats,
      ),
    )
  }

  /**
   * Solves the generalized symmetric-definite eigenproblem `A x = λ B x` (symmetric `A`, SPD `B`)
   * using power-of-two scaling with mandatory entry-preservation checks, Cholesky factorization
   * `B_s = L_s L_sᵀ`, symmetric reduction `C = L_s⁻¹ A_s L_s⁻ᵀ`, [solve], and triangular
   * back-transformation `L_sᵀ x_s = y_i`.
   */
  fun solveGeneralized(
    a: DenseMatrix,
    b: DenseMatrix,
    normalization: GeneralizedNormalization = GeneralizedNormalization.B_ORTHONORMAL,
    config: SymmetricEigenConfig = SymmetricEigenConfig(),
  ): EigenResult<GeneralizedEigenResult> {
    // 1. Config validation
    validateConfig(config)?.let { return EigenResult.Err(it) }

    // 2. Shape checks
    if (!a.isSquare) {
      return EigenResult.Err(
        EigenFailure.DimensionMismatch("Matrix A must be square, got ${a.rows}×${a.cols}"),
      )
    }
    if (!b.isSquare) {
      return EigenResult.Err(
        EigenFailure.DimensionMismatch("Matrix B must be square, got ${b.rows}×${b.cols}"),
      )
    }
    if (a.rows != b.rows) {
      return EigenResult.Err(
        EigenFailure.DimensionMismatch("Matrix dimensions must match: A is ${a.rows}×${a.cols}, B is ${b.rows}×${b.cols}"),
      )
    }

    // 3. Matrix-order work limit
    val n = a.rows
    if (n > config.maxMatrixOrder) {
      return EigenResult.Err(
        EigenFailure.LimitExceeded(
          limitKind = "matrix_order",
          observed = n.toLong(),
          limit = config.maxMatrixOrder.toLong(),
          sweepsPerformed = 0,
          totalRotations = 0L,
          offDiagonalNorm = null,
          threshold = null,
          detail = "Matrix order $n exceeds configured maxMatrixOrder ${config.maxMatrixOrder}",
        ),
      )
    }

    // 4. Finiteness checks
    validateFiniteMatrix(a, "A")?.let { return EigenResult.Err(it) }
    validateFiniteMatrix(b, "B")?.let { return EigenResult.Err(it) }

    // 5. Symmetry checks on original unscaled A and B
    checkSymmetry(a, config.symAbsTol, config.symRelTol, "A")?.let { return EigenResult.Err(it) }
    checkSymmetry(b, config.bSymAbsTol, config.bSymRelTol, "B")?.let { return EigenResult.Err(it) }

    val hasSubnormalInputs = hasSubnormalEntries(a) || hasSubnormalEntries(b)

    // 6. Power-of-two scaling with mandatory entry-by-entry preservation gate BEFORE Cholesky
    val maxAbsA = MatrixNorms.normMax(a)
    val kA = if (maxAbsA > 0.0 && (maxAbsA > SCALE_UPPER_THRESHOLD || maxAbsA < SCALE_LOWER_THRESHOLD)) {
      extractBinaryExponent(maxAbsA)
    } else {
      0
    }

    val maxAbsB = MatrixNorms.normMax(b)
    val mB = if (maxAbsB > 0.0 && (maxAbsB > SCALE_UPPER_THRESHOLD || maxAbsB < SCALE_LOWER_THRESHOLD)) {
      floorDiv2(extractBinaryExponent(maxAbsB))
    } else {
      0
    }
    val twoMB = 2 * mB

    val aScaled = when (val res = scaleMatrixPreservingEntries(a, kA, "scale_a")) {
      is EigenResult.Err -> return res
      is EigenResult.Ok -> res.value
    }
    val bScaled = when (val res = scaleMatrixPreservingEntries(b, twoMB, "scale_b")) {
      is EigenResult.Err -> return res
      is EigenResult.Ok -> res.value
    }

    // 7. Cholesky factorization of B_s = L_s L_sᵀ.
    // config.bPdTol is dimensionless and relative to max_i |B_s[i, i]|, so passing it unchanged
    // preserves the caller's exact positive-definiteness criterion under uniform 2^{-2m} scaling.
    // Note: if B_s fails with NotPositiveDefinite, its pivotValue/threshold are in scaled B_s units.
    val cholesky = when (
      val res = CholeskyDecomposition.factorize(
        a = bScaled,
        symAbsTol = 0.0,
        symRelTol = max(config.bSymRelTol, 16.0 * MathTolerances.MACHINE_EPSILON_DOUBLE),
        pdTol = config.bPdTol,
      )
    ) {
      is LinearAlgebraResult.Err -> return EigenResult.Err(EigenFailure.LinearAlgebra(res.failure))
      is LinearAlgebraResult.Ok -> res.value
    }
    val lowerS = cholesky.copyL()

    // 8. Reduction C = L_s⁻¹ A_s L_s⁻ᵀ using TriangularSolvers.forwardSubstituteLowerInto
    // Step 8a: Solve L_s W = A_s (column by column)
    val wData = DoubleArray(n * n)
    val rhsCol = DoubleArray(n)
    val solCol = DoubleArray(n)
    for (c in 0 until n) {
      for (r in 0 until n) rhsCol[r] = aScaled.getUnchecked(r, c)
      when (val r = TriangularSolvers.forwardSubstituteLowerInto(lowerS, rhsCol, solCol)) {
        is LinearAlgebraResult.Err -> return EigenResult.Err(EigenFailure.LinearAlgebra(r.failure))
        is LinearAlgebraResult.Ok -> Unit
      }
      for (r in 0 until n) {
        val v = solCol[r]
        if (!v.isFinite()) {
          return EigenResult.Err(
            EigenFailure.NonFiniteOutput("reduction_w", "Non-finite intermediate W[$r, $c]"),
          )
        }
        wData[r * n + c] = MathTolerances.canonicalizeZero(v)
      }
    }

    // Step 8b: Solve L_s C_raw = Wᵀ (column by column: row c of W becomes rhs)
    val cRaw = DoubleArray(n * n)
    for (c in 0 until n) {
      for (r in 0 until n) rhsCol[r] = wData[c * n + r]
      when (val r = TriangularSolvers.forwardSubstituteLowerInto(lowerS, rhsCol, solCol)) {
        is LinearAlgebraResult.Err -> return EigenResult.Err(EigenFailure.LinearAlgebra(r.failure))
        is LinearAlgebraResult.Ok -> Unit
      }
      for (r in 0 until n) {
        val v = solCol[r]
        if (!v.isFinite()) {
          return EigenResult.Err(
            EigenFailure.NonFiniteOutput("reduction_c", "Non-finite intermediate C[$r, $c]"),
          )
        }
        cRaw[r * n + c] = MathTolerances.canonicalizeZero(v)
      }
    }

    // Halved-space symmetrization of C
    val cSymData = DoubleArray(n * n)
    for (r in 0 until n) {
      cSymData[r * n + r] = MathTolerances.canonicalizeZero(cRaw[r * n + r])
      for (c in (r + 1) until n) {
        val symVal = halvedAverage(cRaw[r * n + c], cRaw[c * n + r])
        if (!symVal.isFinite()) {
          return EigenResult.Err(
            EigenFailure.NonFiniteOutput("symmetrize_c", "Non-finite symmetrized C[$r, $c]"),
          )
        }
        cSymData[r * n + c] = symVal
        cSymData[c * n + r] = symVal
      }
    }
    val cMatrix = DenseMatrix.fromOwnedRowMajor(n, n, cSymData)

    // 9. Solve the reduced standard symmetric problem C y = λ_s y
    val reducedConfig = config.copy(
      symAbsTol = 0.0,
      symRelTol = max(config.symRelTol, 16.0 * MathTolerances.MACHINE_EPSILON_DOUBLE),
    )
    val reduced = when (val res = solve(cMatrix, reducedConfig)) {
      is EigenResult.Err -> return res
      is EigenResult.Ok -> res.value
    }

    // 10. Unscale eigenvalues (expShift = kA - 2*mB) and back-transform eigenvectors L_sᵀ x_s = y_i
    val expShift = kA - twoMB
    val eigenvalues = DoubleArray(n)
    for (i in 0 until n) {
      val lambdaS = reduced.eigenvalueAt(i)
      val lambda = scaleByPow2Exact(lambdaS, expShift)
      if (!lambda.isFinite()) {
        return EigenResult.Err(
          EigenFailure.UnrepresentableResult(
            kind = UnrepresentableKind.OVERFLOW,
            stage = "unscale_eigenvalues",
            detail = "Generalized eigenvalue $i ($lambdaS * 2^$expShift) overflowed Double.MAX_VALUE",
          ),
        )
      }
      if (lambdaS != 0.0 && lambda == 0.0) {
        return EigenResult.Err(
          EigenFailure.UnrepresentableResult(
            kind = UnrepresentableKind.UNDERFLOW_TO_ZERO,
            stage = "unscale_eigenvalues",
            detail = "Nonzero generalized eigenvalue $i ($lambdaS * 2^$expShift) underflowed to 0.0",
          ),
        )
      }
      eigenvalues[i] = MathTolerances.canonicalizeZero(lambda)
    }

    val yMatrix = reduced.copyEigenvectors()
    val xData = DoubleArray(n * n)
    val yCol = DoubleArray(n)
    val xCol = DoubleArray(n)

    for (col in 0 until n) {
      for (r in 0 until n) yCol[r] = yMatrix.getUnchecked(r, col)
      // Inline back-substitution L_sᵀ x_s = y_i using NeumaierAccumulator
      for (i in n - 1 downTo 0) {
        val acc = NeumaierAccumulator()
        if (!acc.add(yCol[i])) {
          return EigenResult.Err(
            EigenFailure.NonFiniteOutput(
              stage = "back_transform",
              detail = "Back-substitution overflowed for column $col at row $i",
            ),
          )
        }
        for (j in i + 1 until n) {
          if (!acc.add(-lowerS.getUnchecked(j, i) * xCol[j])) {
            return EigenResult.Err(
              EigenFailure.NonFiniteOutput(
                stage = "back_transform",
                detail = "Back-substitution subtraction overflowed for column $col at ($i, $j)",
              ),
            )
          }
        }
        val num = acc.resultOrNull()
          ?: return EigenResult.Err(
            EigenFailure.NonFiniteOutput(
              stage = "back_transform",
              detail = "Back-substitution summation overflowed for column $col at row $i",
            ),
          )
        val diag = lowerS.getUnchecked(i, i)
        val xi = num / diag
        if (!xi.isFinite()) {
          return EigenResult.Err(
            EigenFailure.NonFiniteOutput(
              stage = "back_transform",
              detail = "Back-substitution division overflowed for column $col at row $i",
            ),
          )
        }
        xCol[i] = MathTolerances.canonicalizeZero(xi)
      }

      when (normalization) {
        GeneralizedNormalization.B_ORTHONORMAL -> {
          var anyNonzeroScaled = false
          var anyNonzeroUnscaled = false
          for (i in 0 until n) {
            val xs = xCol[i]
            if (xs != 0.0) anyNonzeroScaled = true
            val xu = scaleByPow2Exact(xs, -mB)
            if (!xu.isFinite()) {
              return EigenResult.Err(
                EigenFailure.UnrepresentableResult(
                  kind = UnrepresentableKind.OVERFLOW,
                  stage = "unscale_eigenvectors",
                  detail = "Eigenvector $col component $i ($xs * 2^${-mB}) overflowed",
                ),
              )
            }
            if (xs != 0.0 && xu == 0.0) {
              return EigenResult.Err(
                EigenFailure.UnrepresentableResult(
                  kind = UnrepresentableKind.UNDERFLOW_TO_ZERO,
                  stage = "unscale_eigenvectors",
                  detail = "Nonzero eigenvector $col component $i ($xs * 2^${-mB}) underflowed to 0.0",
                ),
              )
            }
            if (xu != 0.0) anyNonzeroUnscaled = true
            xData[i * n + col] = MathTolerances.canonicalizeZero(xu)
          }
          if (anyNonzeroScaled && !anyNonzeroUnscaled) {
            return EigenResult.Err(
              EigenFailure.UnrepresentableResult(
                kind = UnrepresentableKind.UNDERFLOW_TO_ZERO,
                stage = "unscale_eigenvectors",
                detail = "Eigenvector $col collapsed completely to zero under 2^${-mB} unscaling",
              ),
            )
          }
        }

        GeneralizedNormalization.EUCLIDEAN_UNIT -> {
          val norm = ErrorMetrics.l2NormOrNull(xCol)
            ?: return EigenResult.Err(
              EigenFailure.NonFiniteOutput(
                stage = "normalize_eigenvectors",
                detail = "Eigenvector $col L2 norm overflowed",
              ),
            )
          if (norm == 0.0) {
            return EigenResult.Err(
              EigenFailure.UnrepresentableResult(
                kind = UnrepresentableKind.UNDERFLOW_TO_ZERO,
                stage = "normalize_eigenvectors",
                detail = "Eigenvector $col has zero norm after back-transformation",
              ),
            )
          }
          for (i in 0 until n) {
            val v = xCol[i] / norm
            if (!v.isFinite()) {
              return EigenResult.Err(
                EigenFailure.NonFiniteOutput(
                  stage = "normalize_eigenvectors",
                  detail = "Eigenvector $col normalization overflowed at row $i",
                ),
              )
            }
            xData[i * n + col] = MathTolerances.canonicalizeZero(v)
          }
        }
      }
    }

    sortAndCanonicalize(eigenvalues, xData, n)
    val clusters = detectEigenvalueClusters(eigenvalues, config.clusterAbsTol, config.clusterRelTol)

    val stats = SymmetricEigenStats(
      matrixOrder = n,
      sweepsPerformed = reduced.stats.sweepsPerformed,
      totalRotations = reduced.stats.totalRotations,
      finalOffDiagonalNorm = reduced.stats.finalOffDiagonalNorm,
      convergenceThreshold = reduced.stats.convergenceThreshold,
      scalingExponent = expShift,
      scalingFactor = scaleByPow2Exact(1.0, expShift),
      usedExactDiagonalPath = reduced.stats.usedExactDiagonalPath,
      hasSubnormalEigenvalues = hasSubnormalArray(eigenvalues),
      hasSubnormalEigenvectorComponents = hasSubnormalArray(xData),
      hasSubnormalInputs = hasSubnormalInputs,
    )

    return EigenResult.Ok(
      GeneralizedEigenResult(
        size = n,
        normalization = normalization,
        eigenvalues = eigenvalues,
        eigenvectors = DenseMatrix.fromOwnedRowMajor(n, n, xData),
        clusters = clusters,
        stats = stats,
        aScalingExponent = kA,
        bScalingExponent = twoMB,
      ),
    )
  }

  /**
   * Detects contiguous eigenvalue clusters over sorted ascending [eigenvalues] using strictly
   * pair-local scale `s_i = max(|lambda[i - 1]|, |lambda[i]|)` and threshold
   * `tol = max(clusterAbsTol, clusterRelTol * s_i)` with overflow-safe halved-space fallback.
   */
  internal fun detectEigenvalueClusters(
    eigenvalues: DoubleArray,
    clusterAbsTol: Double,
    clusterRelTol: Double,
  ): List<EigenvalueCluster> {
    if (eigenvalues.isEmpty()) return emptyList()
    val clusters = mutableListOf<EigenvalueCluster>()
    var start = 0
    for (i in 1 until eigenvalues.size) {
      val prev = eigenvalues[i - 1]
      val curr = eigenvalues[i]
      val sPair = max(abs(prev), abs(curr))
      val directGap = curr - prev
      val tol = max(clusterAbsTol, clusterRelTol * sPair)
      val merge = if (directGap.isFinite() && tol.isFinite()) {
        directGap <= tol
      } else {
        val halfGap = 0.5 * curr - 0.5 * prev
        val halfScale = 0.5 * sPair
        val relHalf = if (sPair == 0.0) {
          0.0
        } else if (clusterRelTol > 0.0 && halfScale > Double.MAX_VALUE / clusterRelTol) {
          Double.POSITIVE_INFINITY
        } else {
          clusterRelTol * halfScale
        }
        val halfTol = max(0.5 * clusterAbsTol, relHalf)
        halfGap <= halfTol
      }
      if (!merge) {
        clusters.add(buildCluster(eigenvalues, start, i - 1))
        start = i
      }
    }
    clusters.add(buildCluster(eigenvalues, start, eigenvalues.size - 1))
    return clusters
  }

  private fun buildCluster(
    eigenvalues: DoubleArray,
    startIndex: Int,
    endIndex: Int,
  ): EigenvalueCluster {
    val count = endIndex - startIndex + 1
    val minVal = MathTolerances.canonicalizeZero(eigenvalues[startIndex])
    val maxVal = MathTolerances.canonicalizeZero(eigenvalues[endIndex])
    val representative = if (count == 1 || minVal == maxVal) {
      minVal
    } else {
      val scale = max(abs(minVal), abs(maxVal))
      if (scale == 0.0) {
        0.0
      } else {
        val acc = NeumaierAccumulator()
        for (k in startIndex..endIndex) {
          acc.add(eigenvalues[k] / scale)
        }
        val scaledSum = acc.resultOrNull() ?: 0.0
        MathTolerances.canonicalizeZero(scale * (scaledSum / count.toDouble()))
      }
    }
    val rawSpread = maxVal - minVal
    val spread: Double? = if (rawSpread.isFinite()) MathTolerances.canonicalizeZero(rawSpread) else null
    return EigenvalueCluster(
      startIndex = startIndex,
      endIndex = endIndex,
      multiplicity = count,
      minValue = minVal,
      maxValue = maxVal,
      representative = representative,
      spread = spread,
    )
  }

  /**
   * Scales matrix [m] by `2^{-shiftExp}` with mandatory entry-by-entry preservation checks.
   *
   * Within a single matrix scan, `OVERFLOW` and `UNDERFLOW_TO_ZERO` take precedence over
   * `SUBNORMAL_PRECISION_LOSS` so a lost nonzero entry is never masked by an earlier subnormal
   * rounding event.
   */
  private fun scaleMatrixPreservingEntries(
    m: DenseMatrix,
    shiftExp: Int,
    stage: String,
  ): EigenResult<DenseMatrix> {
    val n = m.rows
    val out = DoubleArray(n * n)
    var pendingSubnormalLoss: EigenFailure.UnrepresentableResult? = null

    for (r in 0 until n) {
      val rowOff = r * n
      for (c in 0 until n) {
        val orig = m.getUnchecked(r, c)
        if (orig == 0.0) {
          out[rowOff + c] = 0.0
          continue
        }
        if (shiftExp == 0) {
          out[rowOff + c] = orig
          continue
        }
        val scaled = scaleByPow2Exact(orig, -shiftExp)
        if (!scaled.isFinite()) {
          return EigenResult.Err(
            EigenFailure.UnrepresentableResult(
              kind = UnrepresentableKind.OVERFLOW,
              stage = stage,
              detail = "Entry ($r, $c) = $orig overflowed under scaling by 2^${-shiftExp}",
            ),
          )
        }
        if (scaled == 0.0) {
          return EigenResult.Err(
            EigenFailure.UnrepresentableResult(
              kind = UnrepresentableKind.UNDERFLOW_TO_ZERO,
              stage = stage,
              detail = "Nonzero entry ($r, $c) = $orig underflowed to 0.0 under scaling by 2^${-shiftExp}",
            ),
          )
        }
        if (shiftExp > 0 && abs(scaled) < MathTolerances.MIN_NORMAL_DOUBLE) {
          val roundTrip = scaleByPow2Exact(scaled, shiftExp)
          if (roundTrip != orig && pendingSubnormalLoss == null) {
            pendingSubnormalLoss = EigenFailure.UnrepresentableResult(
              kind = UnrepresentableKind.SUBNORMAL_PRECISION_LOSS,
              stage = stage,
              detail = "Entry ($r, $c) = $orig lost precision when scaled to subnormal $scaled by 2^${-shiftExp}",
            )
          }
        }
        out[rowOff + c] = MathTolerances.canonicalizeZero(scaled)
      }
    }

    if (pendingSubnormalLoss != null) {
      return EigenResult.Err(pendingSubnormalLoss)
    }

    return EigenResult.Ok(DenseMatrix.fromOwnedRowMajor(n, n, out))
  }

  private fun validateConfig(config: SymmetricEigenConfig): EigenFailure? {
    if (config.maxMatrixOrder !in 1..HARD_MAX_MATRIX_ORDER) {
      return EigenFailure.InvalidInput(
        "maxMatrixOrder must be in [1, $HARD_MAX_MATRIX_ORDER], got ${config.maxMatrixOrder}",
      )
    }
    if (config.maxSweeps !in 1..HARD_MAX_SWEEPS) {
      return EigenFailure.InvalidInput(
        "maxSweeps must be in [1, $HARD_MAX_SWEEPS], got ${config.maxSweeps}",
      )
    }
    if (config.maxTotalRotations !in 1L..HARD_MAX_TOTAL_ROTATIONS) {
      return EigenFailure.InvalidInput(
        "maxTotalRotations must be in [1, $HARD_MAX_TOTAL_ROTATIONS], got ${config.maxTotalRotations}",
      )
    }
    checkNonNegTol(config.convergenceAbsTol, "convergenceAbsTol")?.let { return it }
    checkNonNegTol(config.convergenceRelTol, "convergenceRelTol")?.let { return it }
    checkNonNegTol(config.symAbsTol, "symAbsTol")?.let { return it }
    checkNonNegTol(config.symRelTol, "symRelTol")?.let { return it }
    checkNonNegTol(config.bSymAbsTol, "bSymAbsTol")?.let { return it }
    checkNonNegTol(config.bSymRelTol, "bSymRelTol")?.let { return it }
    checkNonNegTol(config.bPdTol, "bPdTol")?.let { return it }
    checkNonNegTol(config.clusterAbsTol, "clusterAbsTol")?.let { return it }
    checkNonNegTol(config.clusterRelTol, "clusterRelTol")?.let { return it }
    return null
  }

  private fun checkNonNegTol(value: Double, name: String): EigenFailure? {
    if (!value.isFinite() || value < 0.0) {
      return EigenFailure.InvalidTolerance(name, value, "$name must be finite and >= 0.0, got $value")
    }
    return null
  }

  private fun validateFiniteMatrix(m: DenseMatrix, name: String): EigenFailure? {
    for (r in 0 until m.rows) {
      for (c in 0 until m.cols) {
        val v = m.getUnchecked(r, c)
        if (!v.isFinite()) {
          return EigenFailure.NonFiniteInput("Non-finite entry in $name at ($r, $c): $v")
        }
      }
    }
    return null
  }

  private fun checkSymmetry(
    m: DenseMatrix,
    absTol: Double,
    relTol: Double,
    name: String,
  ): EigenFailure? {
    val n = m.rows
    for (r in 0 until n) {
      for (c in (r + 1) until n) {
        val aij = m.getUnchecked(r, c)
        val aji = m.getUnchecked(c, r)
        val diff = abs(aij - aji)
        val scale = max(abs(aij), abs(aji))
        val tol = absTol + relTol * scale
        val exceeds = if (!diff.isFinite() || !tol.isFinite()) {
          abs(0.5 * aij - 0.5 * aji) > 0.5 * absTol + 0.5 * relTol * scale
        } else {
          diff > tol
        }
        if (exceeds) {
          return EigenFailure.LinearAlgebra(
            LinearAlgebraFailure.NonSymmetric(
              row = r,
              col = c,
              asymmetry = if (diff.isFinite()) diff else abs(0.5 * aij - 0.5 * aji) * 2.0,
              tolerance = tol,
              detail = "Matrix $name asymmetry |$aij - $aji| exceeds tolerance $tol at ($r, $c)",
            ),
          )
        }
      }
    }
    return null
  }

  private fun isExactDiagonal(a: DenseMatrix): Boolean {
    val n = a.rows
    for (r in 0 until n) {
      for (c in (r + 1) until n) {
        if (a.getUnchecked(r, c) != 0.0 || a.getUnchecked(c, r) != 0.0) {
          return false
        }
      }
    }
    return true
  }

  private fun isConverged(
    work: DoubleArray,
    n: Int,
    offNorm: Double,
    threshold: Double,
    scaledSpdPairConvergence: Boolean,
    relTol: Double,
  ): Boolean {
    if (offNorm > threshold) return false
    if (!scaledSpdPairConvergence) return true
    for (p in 0 until n) {
      val app = work[p * n + p]
      if (app <= 0.0) continue
      val sqrtApp = sqrt(app)
      for (q in (p + 1) until n) {
        val aqq = work[q * n + q]
        if (aqq <= 0.0) continue
        val pairTol = relTol * sqrtApp * sqrt(aqq)
        if (abs(work[p * n + q]) > pairTol) return false
      }
    }
    return true
  }

  private fun computeOffDiagonalNorm(work: DoubleArray, n: Int): Double? {
    var maxAbs = 0.0
    for (r in 0 until n) {
      for (c in (r + 1) until n) {
        val av = abs(work[r * n + c])
        if (av > maxAbs) maxAbs = av
      }
    }
    if (maxAbs == 0.0) return 0.0
    val acc = NeumaierAccumulator()
    for (r in 0 until n) {
      for (c in (r + 1) until n) {
        val s = work[r * n + c] / maxAbs
        // Account for both symmetric off-diagonal entries (r, c) and (c, r).
        if (!acc.add(2.0 * s * s)) return null
      }
    }
    val scaledSumSq = acc.resultOrNull() ?: return null
    val norm = maxAbs * sqrt(scaledSumSq)
    return if (norm.isFinite()) MathTolerances.canonicalizeZero(norm) else null
  }

  private fun computeFrobeniusFromFlat(work: DoubleArray, n: Int): Double? {
    var maxAbs = 0.0
    for (i in 0 until n * n) {
      val av = abs(work[i])
      if (av > maxAbs) maxAbs = av
    }
    if (maxAbs == 0.0) return 0.0
    val acc = NeumaierAccumulator()
    for (i in 0 until n * n) {
      val s = work[i] / maxAbs
      if (!acc.add(s * s)) return null
    }
    val sumSq = acc.resultOrNull() ?: return null
    val norm = maxAbs * sqrt(sumSq)
    return if (norm.isFinite()) MathTolerances.canonicalizeZero(norm) else null
  }

  private fun sortAndCanonicalize(eigenvalues: DoubleArray, vectors: DoubleArray, n: Int) {
    // Stable insertion sort ascending by eigenvalue (preserves deterministic tie ordering).
    for (i in 1 until n) {
      val key = eigenvalues[i]
      var j = i - 1
      if (eigenvalues[j] <= key) continue
      val colCopy = DoubleArray(n) { r -> vectors[r * n + i] }
      while (j >= 0 && eigenvalues[j] > key) {
        eigenvalues[j + 1] = eigenvalues[j]
        for (r in 0 until n) {
          vectors[r * n + (j + 1)] = vectors[r * n + j]
        }
        j -= 1
      }
      eigenvalues[j + 1] = key
      for (r in 0 until n) {
        vectors[r * n + (j + 1)] = colCopy[r]
      }
    }

    // Sign canonicalization: largest-magnitude entry positive, lowest index wins strict ties.
    for (col in 0 until n) {
      var bestRow = 0
      var bestAbs = -1.0
      for (r in 0 until n) {
        val v = vectors[r * n + col]
        val av = abs(v)
        if (av > bestAbs) {
          bestAbs = av
          bestRow = r
        }
      }
      if (bestAbs > 0.0 && vectors[bestRow * n + col] < 0.0) {
        for (r in 0 until n) {
          vectors[r * n + col] = MathTolerances.canonicalizeZero(-vectors[r * n + col])
        }
      } else {
        for (r in 0 until n) {
          if (vectors[r * n + col] == 0.0) vectors[r * n + col] = 0.0
        }
      }
    }

    for (i in eigenvalues.indices) {
      if (eigenvalues[i] == 0.0) eigenvalues[i] = 0.0
    }
  }

  private fun scaleEntryUnchecked(value: Double, exp: Int): Double =
    MathTolerances.canonicalizeZero(scaleByPow2Exact(value, exp))

  private fun scaleIfFinite(value: Double, exp: Int): Double? {
    val s = scaleByPow2Exact(value, exp)
    return if (s.isFinite()) MathTolerances.canonicalizeZero(s) else null
  }

  private fun halvedAverage(a: Double, b: Double): Double =
    MathTolerances.canonicalizeZero(0.5 * a + 0.5 * b)

  private fun identityFlat(n: Int): DoubleArray {
    val out = DoubleArray(n * n)
    for (i in 0 until n) out[i * n + i] = 1.0
    return out
  }

  private fun floorDiv2(value: Int): Int =
    if (value >= 0) value / 2 else (value - 1) / 2

  private fun hasSubnormalArray(values: DoubleArray): Boolean {
    for (v in values) {
      if (v != 0.0 && abs(v) < MathTolerances.MIN_NORMAL_DOUBLE) return true
    }
    return false
  }

  private fun hasSubnormalEntries(m: DenseMatrix): Boolean {
    for (r in 0 until m.rows) {
      for (c in 0 until m.cols) {
        val v = m.getUnchecked(r, c)
        if (v != 0.0 && abs(v) < MathTolerances.MIN_NORMAL_DOUBLE) return true
      }
    }
    return false
  }
}
