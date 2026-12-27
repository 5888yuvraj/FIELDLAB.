package com.example.physics.math

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.nextDown
import kotlin.math.nextUp
import kotlin.math.sqrt

/**
 * Classifies unrepresentable numerical outcomes encountered during Stage 2B-7b exact scaling,
 * unscaling, or eigenvalue extraction without collapsing nonzero values into silent zeros or
 * `±Infinity`.
 */
enum class SchurUnrepresentableKind {
  OVERFLOW,
  UNDERFLOW_TO_ZERO,
}

/**
 * Typed failure hierarchy for Stage 2B-7b general real nonsymmetric Schur decompositions and
 * posterior diagnostics.
 *
 * Kept separate from Stage 2B-7a's `EigenFailure` and Stage 2B-6's `LinearAlgebraFailure` so all
 * previously accepted stages remain unmodified.
 */
sealed interface SchurFailure {
  data class InvalidInput(val detail: String) : SchurFailure
  data class DimensionMismatch(val detail: String) : SchurFailure
  data class NonFiniteInput(val detail: String) : SchurFailure

  data class InvalidTolerance(
    val name: String,
    val value: Double,
    val detail: String,
  ) : SchurFailure

  data class NonFiniteOutput(
    val stage: String,
    val detail: String,
    val qrIterations: Int = 0,
    val bulgeChasingSteps: Long = 0L,
  ) : SchurFailure

  data class UnrepresentableResult(
    val kind: SchurUnrepresentableKind,
    val stage: String,
    val detail: String,
  ) : SchurFailure

  data class LinearAlgebra(val failure: LinearAlgebraFailure) : SchurFailure

  data class DidNotConverge(
    val qrIterations: Int,
    val maxQrIterations: Int,
    val bulgeChasingSteps: Long,
    val exceptionalShifts: Int,
    val activeStart: Int,
    val activeEnd: Int,
    val detail: String,
  ) : SchurFailure

  data class Stagnated(
    val qrIterations: Int,
    val bulgeChasingSteps: Long,
    val exceptionalShifts: Int,
    val activeStart: Int,
    val activeEnd: Int,
    val detail: String,
  ) : SchurFailure

  data class LimitExceeded(
    val limitKind: String,
    val observed: Long,
    val limit: Long,
    val qrIterations: Int,
    val bulgeChasingSteps: Long,
    val exceptionalShifts: Int,
    val detail: String,
  ) : SchurFailure
}

/** Result wrapper for Stage 2B-7b real Schur solver and diagnostic routines. */
sealed interface SchurResult<out T> {
  data class Ok<T>(val value: T) : SchurResult<T>
  data class Err(val failure: SchurFailure) : SchurResult<Nothing>
}

/**
 * Eigenvalue emitted by a single diagonal block of a canonical real Schur matrix `T`.
 *
 * Complex conjugate pairs store only the canonical upper-half representative (`imagAbs > 0.0`);
 * [RealSchurDecomposition.copyExpandedEigenvalues] expands each pair as `(real, +imagAbs)` then
 * `(real, -imagAbs)`.
 */
sealed interface SchurEigenvalue {
  data class Real(val value: Double) : SchurEigenvalue {
    init {
      require(value.isFinite()) { "SchurEigenvalue.Real must be finite, got $value" }
    }
  }

  data class ComplexPair(val real: Double, val imagAbs: Double) : SchurEigenvalue {
    init {
      require(real.isFinite()) { "ComplexPair.real must be finite, got $real" }
      require(imagAbs.isFinite() && imagAbs > 0.0) {
        "ComplexPair.imagAbs must be finite and > 0, got $imagAbs"
      }
    }
  }
}

/**
 * Minimal pure-Kotlin complex eigenvalue value type used by
 * [RealSchurDecomposition.copyExpandedEigenvalues]. Independent of domain acoustic complex types.
 */
data class SchurComplexValue(val real: Double, val imag: Double) {
  init {
    require(real.isFinite() && imag.isFinite()) {
      "SchurComplexValue components must be finite, got ($real, $imag)"
    }
  }
}

/**
 * Canonical diagonal block metadata in a real quasi-upper-triangular Schur factor `T`.
 *
 * - Every `1×1` block (`size == 1`) holds a [SchurEigenvalue.Real] equal to `T[startIndex, startIndex]`.
 * - Every `2×2` block (`size == 2`) holds a [SchurEigenvalue.ComplexPair] with
 *   `T[k, k] == T[k + 1, k + 1]`, `T[k, k + 1] * T[k + 1, k] < 0.0`, and
 *   `imagAbs == sqrt(|T[k, k + 1]| * |T[k + 1, k]|)`.
 */
data class SchurBlock(
  val startIndex: Int,
  val endIndex: Int,
  val eigenvalue: SchurEigenvalue,
) {
  val size: Int
    get() = endIndex - startIndex + 1

  init {
    require(startIndex >= 0 && endIndex >= startIndex) {
      "Invalid block bounds [$startIndex, $endIndex]"
    }
    require(size == 1 || size == 2) { "SchurBlock size must be 1 or 2, got $size" }
    require((size == 1 && eigenvalue is SchurEigenvalue.Real) || (size == 2 && eigenvalue is SchurEigenvalue.ComplexPair)) {
      "SchurBlock size ($size) does not match eigenvalue kind ($eigenvalue)"
    }
  }
}

/**
 * Immutable configuration for [RealSchurSolver].
 *
 * All tolerances and limits are validated inside [RealSchurSolver.decompose] and return
 * [SchurResult.Err] rather than throwing.
 *
 * Deflation note:
 * - [deflationRelTol] (default `2^-52`) enables the project-specific Ahues–Tisseur-inspired local
 *   three-part conjunction (Primary, Secondary A, Secondary B) with no global Frobenius fallback and
 *   no hidden `SMLNUM` floor.
 * - [deflationAbsTol] (default `0.0`) is an **opt-in approximate spectral splitting threshold** in
 *   the original matrix space. Leaving it `0.0` disables approximate absolute deflation.
 */
data class RealSchurConfig(
  val deflationRelTol: Double = MathTolerances.MACHINE_EPSILON_DOUBLE,
  val deflationAbsTol: Double = 0.0,
  val computeSchurVectors: Boolean = true,
  val maxMatrixOrder: Int = RealSchurSolver.DEFAULT_MAX_MATRIX_ORDER,
  val maxQrIterationsPerOrder: Int = RealSchurSolver.DEFAULT_MAX_QR_ITERATIONS_PER_ORDER,
  val maxBulgeSteps: Long = RealSchurSolver.DEFAULT_MAX_BULGE_STEPS,
  val maxExceptionalShifts: Int = RealSchurSolver.DEFAULT_MAX_EXCEPTIONAL_SHIFTS,
)

/**
 * Deterministic execution statistics and scaling/underflow metadata for a real Schur solve.
 *
 * [scalingFactor] is `null` whenever `2^scalingExponent` is not representable as a finite nonzero
 * IEEE-754 binary64 value (for example, subnormal inputs requiring `scalingExponent > 1023`).
 */
data class RealSchurStats(
  val matrixOrder: Int,
  val hessenbergReflectors: Int,
  val qrIterations: Int,
  val bulgeChasingSteps: Long,
  val exceptionalShifts: Int,
  val deflationCount: Int,
  val block1x1Count: Int,
  val block2x2Count: Int,
  val scalingExponent: Int,
  val scalingFactor: Double?,
  val usedFastPath: Boolean,
  val hasSubnormalInputs: Boolean,
  val hasUnderflowedInputEntries: Boolean,
  val hasUnderflowedSchurEntries: Boolean,
  val underflowedOffBlockCount: Int,
  val underflowedOffBlockRelativeNorm: Double,
  val maxCanonicalizationPerturbationRatio: Double,
)

/**
 * Immutable result of the real Schur decomposition `A = Q T Qᵀ`.
 *
 * All exposed matrices and arrays are defensive copies.
 */
class RealSchurDecomposition internal constructor(
  val size: Int,
  private val tMatrix: DenseMatrix,
  private val qMatrix: DenseMatrix?,
  blocks: List<SchurBlock>,
  val stats: RealSchurStats,
) {
  /** Immutable list of contiguous diagonal Schur blocks partitioning `0 until size`. */
  val blocks: List<SchurBlock> = blocks.toList()

  /** Whether orthogonal Schur vectors `Q` were computed and stored. */
  val hasSchurVectors: Boolean
    get() = qMatrix != null

  /** Returns a defensive copy of the real quasi-upper-triangular factor `T`. */
  fun copyT(): DenseMatrix = DenseMatrix.fromOwnedRowMajor(size, size, tMatrix.copyData())

  /** Returns a defensive copy of the orthogonal factor `Q`, or `null` if not computed. */
  fun copyQ(): DenseMatrix? =
    qMatrix?.let { DenseMatrix.fromOwnedRowMajor(size, size, it.copyData()) }

  /**
   * Returns a defensive list of all `size` eigenvalues in Schur block order, expanding each
   * [SchurEigenvalue.ComplexPair] as `(real, +imagAbs)` followed by `(real, -imagAbs)`.
   */
  fun copyExpandedEigenvalues(): List<SchurComplexValue> {
    val out = ArrayList<SchurComplexValue>(size)
    for (block in blocks) {
      when (val eig = block.eigenvalue) {
        is SchurEigenvalue.Real -> out.add(SchurComplexValue(eig.value, 0.0))
        is SchurEigenvalue.ComplexPair -> {
          out.add(SchurComplexValue(eig.real, eig.imagAbs))
          out.add(SchurComplexValue(eig.real, -eig.imagAbs))
        }
      }
    }
    return out.toList()
  }
}

/** Exact binary64 decomposition `value = sig * 2^(binExp - 52)` with `sig ∈ [2^52, 2^53 - 1]`. */
internal data class DyadicSignificand(val sig: ULong, val binExp: Int)

/** Scaled binary64 bound `value * 2^extraExp` produced by overflow-safe `TwoSum` helpers. */
internal data class ScaledBound(val value: Double, val extraExp: Long)

/** Exact unsigned 128-bit integer `(hi, lo)` returned by [mul64To128]. */
internal data class UInt128(val hi: ULong, val lo: ULong)

/** Result of `2×2` canonicalization `M' = Gᵀ M G` with proper orthogonal `G = [[cs, -sn], [sn, cs]]`. */
internal data class Standardized2x2Result(
  val a: Double,
  val b: Double,
  val c: Double,
  val d: Double,
  val cs: Double,
  val sn: Double,
  val isComplex: Boolean,
  val imagAbs: Double,
  val perturbation: Double,
)

/**
 * Internal seam enabling deterministic failure-precedence and consumed-step-count tests for
 * Francis bulge chasing without modifying production control flow.
 */
internal fun interface BulgeStepApplier {
  /**
   * Called immediately after incrementing `bulgeChasingSteps` and before applying a length-3 or
   * length-2 reflector. Return a non-null [SchurFailure] to abort the step with that failure.
   */
  fun beforeStep(stepNumber: Long, qrIteration: Int, k: Int, length: Int): SchurFailure?
}

/**
 * Internal seam enabling deterministic tests for exceptional-shift zero-bit-change stagnation
 * without altering production shift selection or public APIs.
 */
internal fun interface ShiftOverride {
  /**
   * Returns a 4-element `[w00, w01, w10, w11]` override for the current Francis sweep, or `null`
   * to keep the solver-selected shift unchanged.
   */
  fun overrideShift(qrIteration: Int, useExceptionalShift: Boolean, ilo: Int, ihi: Int): DoubleArray?
}

/** Reusable per-solve mutable scratch holder for unnormalized 2-component Householder reflectors. */
internal class Reflector2 {
  var tauU: Double = 0.0
  var v0: Double = 0.0
  var v1: Double = 0.0
}

/** Reusable per-solve mutable scratch holder for unnormalized 3-component Householder reflectors. */
internal class Reflector3 {
  var tauU: Double = 0.0
  var v0: Double = 0.0
  var v1: Double = 0.0
  var v2: Double = 0.0
}

/** Decomposes any finite strictly positive [value] (normal or subnormal) exactly without rounding. */
internal fun decomposeFinitePositive(value: Double): DyadicSignificand {
  require(value.isFinite() && value > 0.0) { "Expected finite positive Double, got $value" }
  val bits = value.toRawBits()
  val biasedExp = ((bits ushr 52) and 0x7FFL).toInt()
  val frac = bits and 0x000F_FFFF_FFFF_FFFFL
  return if (biasedExp > 0) {
    DyadicSignificand(((1L shl 52) or frac).toULong(), biasedExp - 1023)
  } else {
    val lead = 63 - frac.countLeadingZeroBits()
    val shift = 52 - lead
    DyadicSignificand((frac shl shift).toULong(), -1022 - shift)
  }
}

/**
 * Exact unsigned `64 × 64 -> 128`-bit multiplication using 32-bit partial products.
 *
 * Worst-case carry proof: `p00 ushr 32 <= 2^32 - 2`, `mid <= 3 * 2^32 - 4 < 2^34`,
 * `mid ushr 32 <= 2`, and `hi <= (2^64 - 2^33 + 1) + 2*(2^32 - 2) + 2 = 2^64 - 1`.
 */
internal fun mul64To128(a: ULong, b: ULong): UInt128 {
  val mask = 0xFFFF_FFFFUL
  val a0 = a and mask
  val a1 = a shr 32
  val b0 = b and mask
  val b1 = b shr 32

  val p00 = a0 * b0
  val p01 = a0 * b1
  val p10 = a1 * b0
  val p11 = a1 * b1

  val mid = (p00 shr 32) + (p01 and mask) + (p10 and mask)
  val lo = (mid shl 32) or (p00 and mask)
  val hi = p11 + (p01 shr 32) + (p10 shr 32) + (mid shr 32)
  return UInt128(hi, lo)
}

/**
 * Exact comparison of `a * b * 2^extraExpL` versus `tol * c * d * 2^extraExpR` for finite
 * non-negative binary64 values (normal and subnormal), using 106-bit vs 159-bit exact unsigned
 * integer arithmetic and `Long` exponents. Returns `-1`, `0`, or `+1`.
 */
internal fun compareScaledProductExact(
  a: Double,
  b: Double,
  tol: Double,
  c: Double,
  d: Double,
  extraExpL: Long = 0L,
  extraExpR: Long = 0L,
): Int {
  require(a.isFinite() && a >= 0.0) { "a must be finite and >= 0, got $a" }
  require(b.isFinite() && b >= 0.0) { "b must be finite and >= 0, got $b" }
  require(tol.isFinite() && tol >= 0.0) { "tol must be finite and >= 0, got $tol" }
  require(c.isFinite() && c >= 0.0) { "c must be finite and >= 0, got $c" }
  require(d.isFinite() && d >= 0.0) { "d must be finite and >= 0, got $d" }

  val lhsZero = (a == 0.0 || b == 0.0)
  val rhsZero = (tol == 0.0 || c == 0.0 || d == 0.0)
  if (lhsZero && rhsZero) return 0
  if (lhsZero) return -1
  if (rhsZero) return 1

  val dA = decomposeFinitePositive(a)
  val dB = decomposeFinitePositive(b)
  val dTol = decomposeFinitePositive(tol)
  val dC = decomposeFinitePositive(c)
  val dD = decomposeFinitePositive(d)

  // LHS: P_L = sigA * sigB in [2^104, 2^106), normalized so MSB sits at bit 158 (w2 bit 30).
  val pL = mul64To128(dA.sig, dB.sig)
  val bL = if ((pL.hi and (1UL shl 41)) != 0UL) 105 else 104
  val sL = 158 - bL // strictly 53 or 54 (safe: both sL and 64 - sL in 1..63)
  val lW0 = pL.lo shl sL
  val lW1 = (pL.hi shl sL) or (pL.lo shr (64 - sL))
  val lW2 = pL.hi shr (64 - sL)
  val expL = dA.binExp.toLong() + dB.binExp.toLong() - 104L + bL.toLong() + extraExpL

  // RHS: P_R = sigC * sigD * sigTol in [2^156, 2^159), normalized so MSB sits at bit 158.
  val pCD = mul64To128(dC.sig, dD.sig)
  val lowPart = mul64To128(pCD.lo, dTol.sig)
  val highPart = mul64To128(pCD.hi, dTol.sig)
  val w0 = lowPart.lo
  val w1 = highPart.lo + lowPart.hi
  val carry = if (w1 < highPart.lo) 1UL else 0UL
  val w2 = highPart.hi + carry // strictly < 2^31

  val topBit = 63 - w2.countLeadingZeroBits() // 28, 29, or 30
  val sR = 30 - topBit // 0, 1, or 2
  val bR = 128 + topBit // 156, 157, or 158
  val rW2: ULong
  val rW1: ULong
  val rW0: ULong
  // Explicit branch avoids JVM shift-by-64 masking when sR == 0.
  if (sR > 0) {
    val invSR = 64 - sR
    rW2 = (w2 shl sR) or (w1 shr invSR)
    rW1 = (w1 shl sR) or (w0 shr invSR)
    rW0 = w0 shl sR
  } else {
    rW2 = w2
    rW1 = w1
    rW0 = w0
  }
  val expR = dTol.binExp.toLong() + dC.binExp.toLong() + dD.binExp.toLong() - 156L + bR.toLong() + extraExpR

  val expCmp = expL.compareTo(expR)
  if (expCmp != 0) return expCmp
  val w2Cmp = lW2.compareTo(rW2)
  if (w2Cmp != 0) return w2Cmp
  val w1Cmp = lW1.compareTo(rW1)
  if (w1Cmp != 0) return w1Cmp
  return lW0.compareTo(rW0)
}

/** Exact comparison of `a * b` versus `c * d` for finite non-negative binary64 values. */
internal fun compareProductsExact(a: Double, b: Double, c: Double, d: Double): Int =
  compareScaledProductExact(a = a, b = b, tol = 1.0, c = c, d = d)

/** Knuth `TwoSum(a, b)` conservative lower bound for `x + y` (`x >= 0, y >= 0`). */
internal fun addLowerBoundPair(x: Double, y: Double): ScaledBound {
  require(x.isFinite() && x >= 0.0 && y.isFinite() && y >= 0.0) {
    "Expected finite non-negative inputs, got ($x, $y)"
  }
  if (x == 0.0) return ScaledBound(y, 0L)
  if (y == 0.0) return ScaledBound(x, 0L)
  if (max(x, y) >= TWO_POW_1022) {
    val xS = if (extractBinaryExponent(x) < 1018) 0.0 else scaleByPow2Exact(x, -2)
    val yS = if (extractBinaryExponent(y) < 1018) 0.0 else scaleByPow2Exact(y, -2)
    val s = xS + yS
    val bb = s - xS
    val err = (xS - (s - bb)) + (yS - bb)
    val lo = if (err < 0.0) s.nextDown() else s
    return ScaledBound(lo, 2L)
  }
  val s = x + y
  val bb = s - x
  val err = (x - (s - bb)) + (y - bb)
  val lo = if (err < 0.0) s.nextDown() else s
  return ScaledBound(lo, 0L)
}

/** Conservative lower bound for `|x - y|` on arbitrary finite binary64 values. */
internal fun absDiffLowerBoundPair(x: Double, y: Double): ScaledBound {
  require(x.isFinite() && y.isFinite()) { "Expected finite inputs, got ($x, $y)" }
  if (x == y) return ScaledBound(0.0, 0L)
  if (x == 0.0) return ScaledBound(abs(y), 0L)
  if (y == 0.0) return ScaledBound(abs(x), 0L)
  if ((x > 0.0) != (y > 0.0)) {
    return addLowerBoundPair(abs(x), abs(y))
  }
  // Same sign: subtraction cannot overflow Double.MAX_VALUE.
  val negY = -y
  val s = x + negY
  val bb = s - x
  val err = (x - (s - bb)) + (negY - bb)
  val absS = abs(s)
  val lo = if (err != 0.0 && (s > 0.0) != (err > 0.0)) absS.nextDown() else absS
  return ScaledBound(lo, 0L)
}

/** Knuth `TwoSum(x, y)` conservative upper bound for `x + y` (`x >= 0, y >= 0`). */
internal fun addUpperBoundPair(x: Double, y: Double): ScaledBound {
  require(x.isFinite() && x >= 0.0 && y.isFinite() && y >= 0.0) {
    "Expected finite non-negative inputs, got ($x, $y)"
  }
  if (x == 0.0) return ScaledBound(y, 0L)
  if (y == 0.0) return ScaledBound(x, 0L)
  if (max(x, y) >= TWO_POW_1022) {
    val xS = scaleByPow2Exact(x, -2)
    val yS = scaleByPow2Exact(y, -2)
    val droppedTail = xS == 0.0 || yS == 0.0 ||
      xS < MathTolerances.MIN_NORMAL_DOUBLE || yS < MathTolerances.MIN_NORMAL_DOUBLE
    val s = xS + yS
    val bb = s - xS
    val err = (xS - (s - bb)) + (yS - bb)
    val hi = if (err > 0.0 || droppedTail) s.nextUp() else s
    return ScaledBound(hi, 2L)
  }
  val s = x + y
  val bb = s - x
  val err = (x - (s - bb)) + (y - bb)
  val hi = if (err > 0.0) s.nextUp() else s
  return ScaledBound(hi, 0L)
}

/**
 * Exact project-specific Ahues–Tisseur-inspired local deflation predicate on subdiagonal `H[k, k-1]`
 * with no global Frobenius-norm fallback and no hidden `SMLNUM` floor.
 *
 * Returns `true` iff `H[k, k - 1]` may be deflated to `0.0`.
 */
internal fun shouldDeflateSubdiagonal(
  h10Raw: Double,
  h00: Double,
  h11: Double,
  h01Raw: Double,
  hPrevRaw: Double,
  hNextRaw: Double,
  deflationRelTol: Double,
  scaledAbsTol: Double,
): Boolean {
  val h10 = abs(h10Raw)
  // Rule 0: exact zero decoupling.
  if (h10 == 0.0) return true
  // Rule 1: opt-in approximate absolute splitting (default disabled when scaledAbsTol == 0.0).
  if (scaledAbsTol > 0.0 && h10 <= scaledAbsTol) return true
  // Rule 2 disabled when deflationRelTol == 0.0.
  if (deflationRelTol <= 0.0) return false

  val dSum = addLowerBoundPair(abs(h00), abs(h11))
  if (dSum.value == 0.0) return false

  // Primary: h10 <= tol_rel * dSum (equivalent to h10 * 1 <= tol_rel * dSum * 1).
  if (compareScaledProductExact(h10, 1.0, deflationRelTol, dSum.value, 1.0, extraExpR = dSum.extraExp) > 0) {
    return false
  }

  // Secondary A: if h01 > 0, require dDiff > 0 and h10 * h01 <= tol_rel * dSum * dDiff.
  val h01 = abs(h01Raw)
  if (h01 > 0.0) {
    val dDiff = absDiffLowerBoundPair(h11, h00)
    if (dDiff.value == 0.0) return false
    if (
      compareScaledProductExact(
        a = h10,
        b = h01,
        tol = deflationRelTol,
        c = dSum.value,
        d = dDiff.value,
        extraExpR = dSum.extraExp + dDiff.extraExp,
      ) > 0
    ) {
      return false
    }
  }

  // Secondary B: if nSum > 0, require h10 * nSum <= tol_rel * dSum * dSum.
  val nSum = addUpperBoundPair(abs(hPrevRaw), abs(hNextRaw))
  if (nSum.value > 0.0) {
    if (
      compareScaledProductExact(
        a = h10,
        b = nSum.value,
        tol = deflationRelTol,
        c = dSum.value,
        d = dSum.value,
        extraExpL = nSum.extraExp,
        extraExpR = dSum.extraExp + dSum.extraExp,
      ) > 0
    ) {
      return false
    }
  }

  return true
}

/** Exact half-exponent geometric mean `sqrt(|b| * |c|)` for finite nonzero `b, c`. */
internal fun exactGeometricMean(b: Double, c: Double): Double {
  val ab = abs(b)
  val ac = abs(c)
  require(ab.isFinite() && ab > 0.0 && ac.isFinite() && ac > 0.0) {
    "Expected finite nonzero values, got ($b, $c)"
  }
  val eB = extractBinaryExponent(ab)
  val eC = extractBinaryExponent(ac)
  val sB = scaleByPow2Exact(ab, -eB)
  val sC = scaleByPow2Exact(ac, -eC)
  val sumExp = eB.toLong() + eC.toLong()
  val halfExp = if ((sumExp and 1L) == 0L) (sumExp shr 1).toInt() else ((sumExp - 1L) shr 1).toInt()
  val rem = (sumExp - 2L * halfExp.toLong()).toInt()
  val mant = sqrt(sB * sC * (if (rem == 1) 2.0 else 1.0))
  return scaleByPow2Exact(mant, halfExp)
}

/**
 * Scale-safe unnormalized length-2 Householder reflector `P = I - tauU * v * vᵀ`.
 *
 * Uses exact zero transverse check (`y == 0.0`), never `sigma == 0.0`, and avoids `ys / v0`.
 */
internal fun computeHouseholder2Into(x: Double, y: Double, out: Reflector2) {
  if (y == 0.0) {
    out.tauU = 0.0
    out.v0 = 0.0
    out.v1 = 0.0
    return
  }
  val m = max(abs(x), abs(y))
  val e = extractBinaryExponent(m)
  val xs = scaleByPow2Exact(x, -e)
  val ys = scaleByPow2Exact(y, -e)
  val sigma = ys * ys
  val alpha = sqrt(xs * xs + sigma)
  val beta = if (xs >= 0.0) -alpha else alpha
  val v0 = xs - beta
  val vNormSq = v0 * v0 + sigma
  out.v0 = v0
  out.v1 = ys
  out.tauU = 2.0 / vNormSq
}

/**
 * Scale-safe unnormalized length-3 Householder reflector `P = I - tauU * v * vᵀ`.
 *
 * Uses exact zero transverse check (`y == 0.0 && z == 0.0`), never `sigma == 0.0`, and avoids
 * `ys / v0` and `zs / v0` division underflow.
 */
internal fun computeHouseholder3Into(x: Double, y: Double, z: Double, out: Reflector3) {
  if (y == 0.0 && z == 0.0) {
    out.tauU = 0.0
    out.v0 = 0.0
    out.v1 = 0.0
    out.v2 = 0.0
    return
  }
  val m = max(abs(x), max(abs(y), abs(z)))
  val e = extractBinaryExponent(m)
  val xs = scaleByPow2Exact(x, -e)
  val ys = scaleByPow2Exact(y, -e)
  val zs = scaleByPow2Exact(z, -e)
  val sigma = ys * ys + zs * zs
  val alpha = sqrt(xs * xs + sigma)
  val beta = if (xs >= 0.0) -alpha else alpha
  val v0 = xs - beta
  val vNormSq = v0 * v0 + sigma
  out.v0 = v0
  out.v1 = ys
  out.v2 = zs
  out.tauU = 2.0 / vNormSq
}

/**
 * Computes the `h10`-factored, scale-safe initial Francis double-shift vector `(mX, mY, mZ)`
 * proportional to the first three components of `((H - w00 I)(H - w11 I) - w01 w10 I) e_1`.
 *
 * Writes normalized components (`max(|x|, |y|, |z|) ∈ [1.0, 2.0)`) into [out].
 * Requires `h10 != 0.0` and `h21 != 0.0` (enforced by active-block deflation before calling).
 */
internal fun computeFrancisBulgeVectorInto(
  w00: Double,
  w01: Double,
  w10: Double,
  w11: Double,
  h00: Double,
  h01: Double,
  h10: Double,
  h11: Double,
  h21: Double,
  out: DoubleArray,
) {
  require(h10 != 0.0 && h21 != 0.0) { "Francis bulge vector requires nonzero h10 and h21" }

  var e9 = Int.MIN_VALUE
  fun trackExp(v: Double) {
    if (v != 0.0) {
      val e = extractBinaryExponent(v)
      if (e > e9) e9 = e
    }
  }
  trackExp(w00); trackExp(w01); trackExp(w10); trackExp(w11)
  trackExp(h00); trackExp(h01); trackExp(h10); trackExp(h11); trackExp(h21)

  val w00s = scaleByPow2Exact(w00, -e9)
  val w01s = scaleByPow2Exact(w01, -e9)
  val w10s = scaleByPow2Exact(w10, -e9)
  val w11s = scaleByPow2Exact(w11, -e9)
  val h00s = scaleByPow2Exact(h00, -e9)
  val h01s = scaleByPow2Exact(h01, -e9)
  val h10s = scaleByPow2Exact(h10, -e9)
  val h11s = scaleByPow2Exact(h11, -e9)
  val h21s = scaleByPow2Exact(h21, -e9)

  val d33 = w00s - h00s
  val d44 = w11s - h00s
  val mYRaw = (h11s - h00s) - d33 - d44
  val mZRaw = h21s

  // Form t_num = d33 * d44 - w01s * w10s in common exponent space eNum (prevents 1e-170^2 underflow).
  val hasP1 = d33 != 0.0 && d44 != 0.0
  val hasP2 = w01s != 0.0 && w10s != 0.0
  var tVal = 0.0
  var eNum = Int.MIN_VALUE
  if (hasP1 || hasP2) {
    val e33 = if (hasP1) extractBinaryExponent(d33) else 0
    val e44 = if (hasP1) extractBinaryExponent(d44) else 0
    val e01w = if (hasP2) extractBinaryExponent(w01s) else 0
    val e10w = if (hasP2) extractBinaryExponent(w10s) else 0
    val eP1 = if (hasP1) e33 + e44 else Int.MIN_VALUE
    val eP2 = if (hasP2) e01w + e10w else Int.MIN_VALUE
    eNum = max(eP1, eP2)

    val p1 = if (hasP1 && eP1 - eNum >= -60) {
      val m1 = scaleByPow2Exact(d33, -e33) * scaleByPow2Exact(d44, -e44)
      scaleByPow2Exact(m1, eP1 - eNum)
    } else {
      0.0
    }
    val p2 = if (hasP2 && eP2 - eNum >= -60) {
      val m2 = scaleByPow2Exact(w01s, -e01w) * scaleByPow2Exact(w10s, -e10w)
      scaleByPow2Exact(m2, eP2 - eNum)
    } else {
      0.0
    }
    tVal = p1 - p2
  }

  // Divide by h10s using exact binary exponent subtraction: eTDiv = eNum - e10 + exp(tVal / s10).
  val e10 = extractBinaryExponent(h10s)
  val s10 = scaleByPow2Exact(h10s, -e10)
  val hasT = tVal != 0.0
  val tTerm: Double
  val eT: Int
  if (hasT) {
    val tDiv = tVal / s10
    val eDiv = extractBinaryExponent(tDiv)
    tTerm = scaleByPow2Exact(tDiv, -eDiv)
    eT = (eNum - e10) + eDiv
  } else {
    tTerm = 0.0
    eT = Int.MIN_VALUE
  }

  val hasH01 = h01s != 0.0
  val e01 = if (hasH01) extractBinaryExponent(h01s) else Int.MIN_VALUE
  val h01Term = if (hasH01) scaleByPow2Exact(h01s, -e01) else 0.0

  var mXNorm = 0.0
  var eX = Int.MIN_VALUE
  when {
    hasT && hasH01 -> {
      eX = max(eT, e01)
      val tPart = if (eT - eX >= -60) scaleByPow2Exact(tTerm, eT - eX) else 0.0
      val hPart = if (e01 - eX >= -60) scaleByPow2Exact(h01Term, e01 - eX) else 0.0
      val sum = tPart + hPart
      if (sum != 0.0) {
        val eSum = extractBinaryExponent(sum)
        mXNorm = scaleByPow2Exact(sum, -eSum)
        eX += eSum
      } else {
        eX = Int.MIN_VALUE
      }
    }
    hasT -> {
      mXNorm = tTerm
      eX = eT
    }
    hasH01 -> {
      mXNorm = h01Term
      eX = e01
    }
  }

  val eY = if (mYRaw != 0.0) extractBinaryExponent(mYRaw) else Int.MIN_VALUE
  val mYNorm = if (mYRaw != 0.0) scaleByPow2Exact(mYRaw, -eY) else 0.0
  val eZ = if (mZRaw != 0.0) extractBinaryExponent(mZRaw) else Int.MIN_VALUE
  val mZNorm = if (mZRaw != 0.0) scaleByPow2Exact(mZRaw, -eZ) else 0.0

  val eVec = max(eX, max(eY, eZ))
  out[0] = if (eX == Int.MIN_VALUE) 0.0 else scaleByPow2Exact(mXNorm, eX - eVec)
  out[1] = if (eY == Int.MIN_VALUE) 0.0 else scaleByPow2Exact(mYNorm, eY - eVec)
  out[2] = if (eZ == Int.MIN_VALUE) 0.0 else scaleByPow2Exact(mZNorm, eZ - eVec)
}

/**
 * Robust `DLANV2`-style canonicalization for any finite real `2×2` matrix `M = [[a, b], [c, d]]`.
 *
 * Uses proper orthogonal `G = [[cs, -sn], [sn, cs]]` (`det(G) = +1`) applied as `M' = Gᵀ M G`.
 * Complex blocks guarantee `a' == d'`, `b' * c' < 0.0`, and `imagAbs = exactGeometricMean(|b'|, |c'|)`.
 * Real blocks guarantee `c' == 0.0` (split into two `1×1` blocks by the caller).
 */
internal fun standardize2x2Block(
  aIn: Double,
  bIn: Double,
  cIn: Double,
  dIn: Double,
): Standardized2x2Result {
  val a0 = MathTolerances.canonicalizeZero(aIn)
  val b0 = MathTolerances.canonicalizeZero(bIn)
  val c0 = MathTolerances.canonicalizeZero(cIn)
  val d0 = MathTolerances.canonicalizeZero(dIn)

  // Fast Path 1: already upper-triangular.
  if (c0 == 0.0) {
    return Standardized2x2Result(a0, b0, 0.0, d0, 1.0, 0.0, false, 0.0, 0.0)
  }
  // Fast Path 2: lower-triangular; exact 90-degree rotation [[0, -1], [1, 0]].
  if (b0 == 0.0) {
    return Standardized2x2Result(
      a = d0,
      b = MathTolerances.canonicalizeZero(-c0),
      c = 0.0,
      d = a0,
      cs = 0.0,
      sn = 1.0,
      isComplex = false,
      imagAbs = 0.0,
      perturbation = 0.0,
    )
  }
  // Fast Path 3: already canonical complex-conjugate block (preserves extreme imbalances bit-for-bit).
  if (a0 == d0 && (b0 > 0.0) != (c0 > 0.0)) {
    return Standardized2x2Result(
      a = a0,
      b = b0,
      c = c0,
      d = d0,
      cs = 1.0,
      sn = 0.0,
      isComplex = true,
      imagAbs = exactGeometricMean(b0, c0),
      perturbation = 0.0,
    )
  }

  // Exact discriminant sign classification without pre-scaling M by max(|a|,|b|,|c|,|d|).
  var classifyComplex = false
  if ((b0 > 0.0) != (c0 > 0.0)) {
    val diffBracket = exactAbsDiffBracket(a0, d0)
    // Compare diff^2 vs 4 * |b| * |c|.
    val hiCmp = compareScaledProductExact(
      a = diffBracket.hi,
      b = diffBracket.hi,
      tol = 4.0,
      c = abs(b0),
      d = abs(c0),
      extraExpL = 2L * diffBracket.extraExp,
    )
    if (hiCmp < 0) {
      classifyComplex = true
    } else {
      val loCmp = compareScaledProductExact(
        a = diffBracket.lo,
        b = diffBracket.lo,
        tol = 4.0,
        c = abs(b0),
        d = abs(c0),
        extraExpL = 2L * diffBracket.extraExp,
      )
      // Deterministic tie-break on 1-ULP straddle: try complex branch (falls back to real if b'*c' >= 0).
      classifyComplex = loCmp < 0
    }
  }

  var curA = a0
  var curB = b0
  var curC = c0
  var curD = d0
  var totalCs = 1.0
  var totalSn = 0.0

  if (classifyComplex) {
    val uPair = exactSignedDiff(curA, curD)
    val vPair = exactSignedSum(curB, curC)
    val kUV = max(uPair.exp, vPair.exp)
    val u0 = if (uPair.value == 0.0 || kUV == Int.MIN_VALUE) 0.0 else scaleByPow2Exact(uPair.value, uPair.exp - kUV)
    val v0 = if (vPair.value == 0.0 || kUV == Int.MIN_VALUE) 0.0 else scaleByPow2Exact(vPair.value, vPair.exp - kUV)
    val r = hypot(u0, v0)
    val cs: Double
    val sn: Double
    if (r == 0.0) {
      cs = 1.0
      sn = 0.0
    } else {
      val cos2 = abs(v0) / r
      val sin2 = if (v0 >= 0.0) -u0 / r else u0 / r
      cs = sqrt(0.5 + 0.5 * cos2)
      sn = 0.5 * sin2 / cs
    }

    val snV = if (vPair.value == 0.0) 0.0 else scaleByPow2Exact(sn * v0, kUV)
    val snU = if (uPair.value == 0.0) 0.0 else scaleByPow2Exact(sn * uPair.value, uPair.exp)
    val deltaDiag = cs * snV - sn * snU
    val deltaOff = cs * snU + sn * snV

    val aRaw = curA + deltaDiag
    val dRaw = curD - deltaDiag
    val bRaw = curB - deltaOff
    val cRaw = curC - deltaOff

    if (bRaw.isFinite() && cRaw.isFinite() && aRaw.isFinite() && dRaw.isFinite() &&
      bRaw != 0.0 && cRaw != 0.0 && (bRaw > 0.0) != (cRaw > 0.0)
    ) {
      val realAvg = if (aRaw == dRaw) aRaw else {
        val avg = 0.5 * aRaw + 0.5 * dRaw
        if (avg.isFinite()) avg else aRaw
      }
      val diagPerturb = if (aRaw == dRaw) 0.0 else abs(0.5 * aRaw - 0.5 * dRaw)
      return Standardized2x2Result(
        a = MathTolerances.canonicalizeZero(realAvg),
        b = MathTolerances.canonicalizeZero(bRaw),
        c = MathTolerances.canonicalizeZero(cRaw),
        d = MathTolerances.canonicalizeZero(realAvg),
        cs = MathTolerances.canonicalizeZero(cs),
        sn = MathTolerances.canonicalizeZero(sn),
        isComplex = true,
        imagAbs = exactGeometricMean(bRaw, cRaw),
        perturbation = MathTolerances.canonicalizeZero(diagPerturb),
      )
    }

    // Near-real complex pair rounded to bRaw * cRaw >= 0.0: commit rotation and fall through to real branch.
    curA = MathTolerances.canonicalizeZero(aRaw)
    curB = MathTolerances.canonicalizeZero(bRaw)
    curC = MathTolerances.canonicalizeZero(cRaw)
    curD = MathTolerances.canonicalizeZero(dRaw)
    totalCs = cs
    totalSn = sn
    if (curC == 0.0) {
      return Standardized2x2Result(curA, curB, 0.0, curD, totalCs, totalSn, false, 0.0, 0.0)
    }
    if (curB == 0.0) {
      val newCs = -totalSn
      val newSn = totalCs
      return Standardized2x2Result(
        a = curD,
        b = MathTolerances.canonicalizeZero(-curC),
        c = 0.0,
        d = curA,
        cs = MathTolerances.canonicalizeZero(newCs),
        sn = MathTolerances.canonicalizeZero(newSn),
        isComplex = false,
        imagAbs = 0.0,
        perturbation = 0.0,
      )
    }
  }

  // Real eigenvalues branch: cancellation-free nullspace Givens rotation.
  val uPair = exactSignedDiff(curA, curD)
  val eP = if (uPair.value == 0.0) Int.MIN_VALUE else uPair.exp - 1 // p = 0.5 * (curA - curD)
  val pVal = if (uPair.value == 0.0) 0.0 else uPair.value

  val hasBC = curB != 0.0 && curC != 0.0
  var halfBC = Int.MIN_VALUE
  var bcMant = 0.0
  if (hasBC) {
    val eB = extractBinaryExponent(curB)
    val eC = extractBinaryExponent(curC)
    val sB = scaleByPow2Exact(abs(curB), -eB)
    val sC = scaleByPow2Exact(abs(curC), -eC)
    val sumExp = eB.toLong() + eC.toLong()
    halfBC = if ((sumExp and 1L) == 0L) (sumExp shr 1).toInt() else ((sumExp - 1L) shr 1).toInt()
    val rem = (sumExp - 2L * halfBC.toLong()).toInt()
    bcMant = sB * sC * (if (rem == 1) 2.0 else 1.0)
  }

  val eS = max(eP, halfBC)
  val pScaled = if (eP == Int.MIN_VALUE) 0.0 else scaleByPow2Exact(pVal, eP - eS)
  val bcScaled = if (hasBC) {
    val shift = 2 * (halfBC - eS)
    if (shift < -120) 0.0 else scaleByPow2Exact(bcMant, shift)
  } else {
    0.0
  }
  val signedBc = if ((curB > 0.0) == (curC > 0.0)) bcScaled else -bcScaled
  val discScaled = max(0.0, pScaled * pScaled + signedBc)
  val sScaled = sqrt(discScaled)
  val signP = if (pScaled >= 0.0) 1.0 else -1.0
  val wScaled = pScaled + signP * sScaled

  val eC = extractBinaryExponent(curC)
  val cMant = scaleByPow2Exact(curC, -eC)
  val eW = if (wScaled == 0.0) Int.MIN_VALUE else eS + extractBinaryExponent(wScaled)
  val wMant = if (wScaled == 0.0) 0.0 else scaleByPow2Exact(wScaled, -extractBinaryExponent(wScaled))
  val eWC = max(eW, eC)
  val wn = if (eW == Int.MIN_VALUE) 0.0 else scaleByPow2Exact(wMant, eW - eWC)
  val cn = scaleByPow2Exact(cMant, eC - eWC)
  val rWC = hypot(wn, cn)
  var cs = wn / rWC
  var sn = cn / rWC
  if (cs < 0.0) {
    cs = -cs
    sn = -sn
  }

  val vPair = exactSignedSum(curB, curC)
  val kUV = max(uPair.exp, vPair.exp)
  val v0 = if (vPair.value == 0.0 || kUV == Int.MIN_VALUE) 0.0 else scaleByPow2Exact(vPair.value, vPair.exp - kUV)
  val snV = if (vPair.value == 0.0) 0.0 else scaleByPow2Exact(sn * v0, kUV)
  val snU = if (uPair.value == 0.0) 0.0 else scaleByPow2Exact(sn * uPair.value, uPair.exp)
  val deltaDiag = cs * snV - sn * snU
  val deltaOff = cs * snU + sn * snV

  val aOut = MathTolerances.canonicalizeZero(curA + deltaDiag)
  val dOut = MathTolerances.canonicalizeZero(curD - deltaDiag)
  val bOut = MathTolerances.canonicalizeZero(curB - deltaOff)
  val cRaw = curC - deltaOff

  // Compose combined rotation G_total = G_complex * G_real when fallback ran.
  val finalCs = totalCs * cs - totalSn * sn
  val finalSn = totalSn * cs + totalCs * sn

  return Standardized2x2Result(
    a = aOut,
    b = bOut,
    c = 0.0,
    d = dOut,
    cs = MathTolerances.canonicalizeZero(finalCs),
    sn = MathTolerances.canonicalizeZero(finalSn),
    isComplex = false,
    imagAbs = 0.0,
    perturbation = MathTolerances.canonicalizeZero(abs(cRaw)),
  )
}

/**
 * Pure-Kotlin general real nonsymmetric Schur solver computing `A = Q T Qᵀ` where `T` is real
 * quasi-upper-triangular and `Q` is orthogonal (when requested).
 *
 * Uses Householder reduction to upper Hessenberg form, implicit Francis double-shift QR with
 * local Ahues–Tisseur-inspired deflation (no global Frobenius fallback), separate length-3 and
 * length-2 bulge-chasing updates, and `DLANV2`-style `2×2` standardization.
 */
object RealSchurSolver {
  const val DEFAULT_MAX_MATRIX_ORDER: Int = 256
  const val HARD_MAX_MATRIX_ORDER: Int = 512

  /** Matches standard LAPACK `DLAHQR` budget of `30 * n` iterations. */
  const val DEFAULT_MAX_QR_ITERATIONS_PER_ORDER: Int = 30
  const val HARD_MAX_QR_ITERATIONS: Int = 30_000

  const val DEFAULT_MAX_BULGE_STEPS: Long = 10_000_000L
  const val HARD_MAX_BULGE_STEPS: Long = 100_000_000L

  const val DEFAULT_MAX_EXCEPTIONAL_SHIFTS: Int = 200
  const val HARD_MAX_EXCEPTIONAL_SHIFTS: Int = 1_000

  /** Combined-Frobenius underflow allowance (`16 * MACHINE_EPSILON_DOUBLE`). */
  const val UNDERFLOW_FROBENIUS_TOL_FACTOR: Double = 16.0

  private const val SCALE_HIGH_THRESHOLD: Double = 1e150
  private const val SCALE_LOW_THRESHOLD: Double = 1e-150
  private const val EXCEPTIONAL_SHIFT_CADENCE: Int = 10

  /** Computes the real Schur decomposition `A = Q T Qᵀ` of square finite matrix [a]. */
  fun decompose(
    a: DenseMatrix,
    config: RealSchurConfig = RealSchurConfig(),
  ): SchurResult<RealSchurDecomposition> = decomposeInternal(a, config, applier = null)

  internal fun decomposeInternal(
    a: DenseMatrix,
    config: RealSchurConfig,
    applier: BulgeStepApplier?,
    shiftOverride: ShiftOverride? = null,
  ): SchurResult<RealSchurDecomposition> {
    if (!a.isSquare) {
      return SchurResult.Err(
        SchurFailure.DimensionMismatch("Matrix A must be square, got ${a.rows}×${a.cols}"),
      )
    }
    val n = a.rows
    if (n <= 0) {
      return SchurResult.Err(SchurFailure.InvalidInput("Matrix order must be positive, got $n"))
    }
    validateConfig(config)?.let { return SchurResult.Err(it) }
    if (n > config.maxMatrixOrder) {
      return SchurResult.Err(
        SchurFailure.LimitExceeded(
          limitKind = "matrix_order",
          observed = n.toLong(),
          limit = config.maxMatrixOrder.toLong(),
          qrIterations = 0,
          bulgeChasingSteps = 0L,
          exceptionalShifts = 0,
          detail = "Matrix order $n exceeds maxMatrixOrder=${config.maxMatrixOrder}",
        ),
      )
    }

    // Validate finite inputs and inspect subnormals.
    val h = a.copyData()
    var maxAbsA = 0.0
    var hasSubnormalInputs = false
    for (idx in h.indices) {
      val v = h[idx]
      if (!v.isFinite()) {
        return SchurResult.Err(
          SchurFailure.NonFiniteInput("Input matrix contains non-finite value $v at flat index $idx"),
        )
      }
      val av = abs(v)
      if (av > 0.0 && av < MathTolerances.MIN_NORMAL_DOUBLE) hasSubnormalInputs = true
      if (av > maxAbsA) maxAbsA = av
      h[idx] = MathTolerances.canonicalizeZero(v)
    }

    val normFA = when (val r = MatrixNorms.normFrobenius(a)) {
      is LinearAlgebraResult.Err -> return SchurResult.Err(SchurFailure.LinearAlgebra(r.failure))
      is LinearAlgebraResult.Ok -> r.value
    }

    // Exact fast path: zero matrix.
    if (maxAbsA == 0.0) {
      val blocks = List(n) { i -> SchurBlock(i, i, SchurEigenvalue.Real(0.0)) }
      val q = if (config.computeSchurVectors) identityMatrix(n) else null
      return SchurResult.Ok(
        RealSchurDecomposition(
          size = n,
          tMatrix = DenseMatrix.fromOwnedRowMajor(n, n, DoubleArray(n * n)),
          qMatrix = q,
          blocks = blocks,
          stats = RealSchurStats(
            matrixOrder = n,
            hessenbergReflectors = 0,
            qrIterations = 0,
            bulgeChasingSteps = 0L,
            exceptionalShifts = 0,
            deflationCount = 0,
            block1x1Count = n,
            block2x2Count = 0,
            scalingExponent = 0,
            scalingFactor = 1.0,
            usedFastPath = true,
            hasSubnormalInputs = false,
            hasUnderflowedInputEntries = false,
            hasUnderflowedSchurEntries = false,
            underflowedOffBlockCount = 0,
            underflowedOffBlockRelativeNorm = 0.0,
            maxCanonicalizationPerturbationRatio = 0.0,
          ),
        ),
      )
    }

    // Exact fast path: 1×1 matrix.
    if (n == 1) {
      val diagVal = h[0]
      val q = if (config.computeSchurVectors) identityMatrix(1) else null
      return SchurResult.Ok(
        RealSchurDecomposition(
          size = 1,
          tMatrix = DenseMatrix.fromOwnedRowMajor(1, 1, doubleArrayOf(diagVal)),
          qMatrix = q,
          blocks = listOf(SchurBlock(0, 0, SchurEigenvalue.Real(diagVal))),
          stats = RealSchurStats(
            matrixOrder = 1,
            hessenbergReflectors = 0,
            qrIterations = 0,
            bulgeChasingSteps = 0L,
            exceptionalShifts = 0,
            deflationCount = 0,
            block1x1Count = 1,
            block2x2Count = 0,
            scalingExponent = 0,
            scalingFactor = 1.0,
            usedFastPath = true,
            hasSubnormalInputs = hasSubnormalInputs,
            hasUnderflowedInputEntries = false,
            hasUnderflowedSchurEntries = false,
            underflowedOffBlockCount = 0,
            underflowedOffBlockRelativeNorm = 0.0,
            maxCanonicalizationPerturbationRatio = 0.0,
          ),
        ),
      )
    }

    // Pre-scale matrix by exact power of two when extreme magnitudes are present.
    var scaleExp = 0
    var hasUnderflowedInputs = false
    if (maxAbsA > SCALE_HIGH_THRESHOLD || maxAbsA < SCALE_LOW_THRESHOLD) {
      scaleExp = -extractBinaryExponent(maxAbsA)
      val droppedSqAcc = NeumaierAccumulator()
      val invNormFA = if (normFA > 0.0) 1.0 / normFA else 0.0
      var droppedMax = 0.0
      var droppedCount = 0
      for (idx in h.indices) {
        val orig = h[idx]
        if (orig != 0.0) {
          val scaled = scaleByPow2Exact(orig, scaleExp)
          if (!scaled.isFinite()) {
            return SchurResult.Err(
              SchurFailure.UnrepresentableResult(
                SchurUnrepresentableKind.OVERFLOW,
                "prescale_input",
                "Entry overflowed during pre-scaling by 2^$scaleExp",
              ),
            )
          }
          if (scaled == 0.0) {
            hasUnderflowedInputs = true
            droppedCount++
            val ao = abs(orig)
            if (ao > droppedMax) droppedMax = ao
            if (invNormFA.isFinite() && invNormFA > 0.0) {
              val s = ao * invNormFA
              droppedSqAcc.add(s * s)
            }
          }
          h[idx] = scaled
        }
      }
      if (droppedCount > 0) {
        val droppedRelNorm = if (invNormFA.isFinite() && invNormFA > 0.0) {
          val sumSq = droppedSqAcc.resultOrNull() ?: Double.POSITIVE_INFINITY
          sqrt(sumSq)
        } else {
          // Safe fallback using droppedMax scaling when 1 / normFA overflows.
          val droppedScaled = computeScaledFrobeniusDroppedInput(a, h, droppedMax)
          if (normFA == 0.0) Double.POSITIVE_INFINITY else droppedScaled / normFA
        }
        val tol = UNDERFLOW_FROBENIUS_TOL_FACTOR * MathTolerances.MACHINE_EPSILON_DOUBLE
        if (!droppedRelNorm.isFinite() || droppedRelNorm > tol) {
          return SchurResult.Err(
            SchurFailure.UnrepresentableResult(
              SchurUnrepresentableKind.UNDERFLOW_TO_ZERO,
              "prescale_input",
              "Pre-scaling underflowed $droppedCount nonzero input entries (relative norm $droppedRelNorm > $tol)",
            ),
          )
        }
      }
    }

    // Scale optional absolute deflation tolerance into working matrix space H_s = 2^scaleExp * A.
    val scaledAbsTol = if (config.deflationAbsTol > 0.0) {
      val st = scaleByPow2Exact(config.deflationAbsTol, scaleExp)
      if (!st.isFinite()) {
        return SchurResult.Err(
          SchurFailure.UnrepresentableResult(
            SchurUnrepresentableKind.OVERFLOW,
            "scale_deflation_abs_tol",
            "deflationAbsTol (${config.deflationAbsTol}) overflowed under scaling by 2^$scaleExp",
          ),
        )
      }
      st
    } else {
      0.0
    }

    val qData = if (config.computeSchurVectors) {
      DoubleArray(n * n).also { arr ->
        for (i in 0 until n) arr[i * n + i] = 1.0
      }
    } else {
      null
    }

    // Fast path: exact upper-triangular or exact quasi-upper-triangular input.
    var maxCanonPerturb = 0.0
    if (isExactUpperTriangular(h, n)) {
      return finalizeDecomposition(
        n = n,
        h = h,
        qData = qData,
        scaleExp = scaleExp,
        blockStarts = IntArray(n) { it },
        blockSizes = IntArray(n) { 1 },
        blockCount = n,
        hessenbergReflectors = 0,
        qrIterations = 0,
        bulgeSteps = 0L,
        exceptionalShifts = 0,
        deflationCount = 0,
        usedFastPath = true,
        hasSubnormalInputs = hasSubnormalInputs,
        hasUnderflowedInputs = hasUnderflowedInputs,
        maxCanonPerturb = 0.0,
      )
    }

    if (isExactQuasiUpperTriangular(h, n)) {
      val blockStarts = IntArray(n)
      val blockSizes = IntArray(n)
      var blockCount = 0
      var idx = 0
      while (idx < n) {
        if (idx + 1 < n && h[(idx + 1) * n + idx] != 0.0) {
          val std = standardize2x2Block(
            h[idx * n + idx],
            h[idx * n + idx + 1],
            h[(idx + 1) * n + idx],
            h[(idx + 1) * n + idx + 1],
          )
          if (!allFinite4(std.a, std.b, std.c, std.d)) {
            return SchurResult.Err(
              SchurFailure.NonFiniteOutput(
                "standardize_2x2",
                "Non-finite value during 2×2 standardization at index $idx",
              ),
            )
          }
          applyGivensToMatrix(h, qData, n, idx, std)
          if (std.perturbation > maxCanonPerturb) maxCanonPerturb = std.perturbation
          if (std.isComplex) {
            blockStarts[blockCount] = idx
            blockSizes[blockCount] = 2
            blockCount++
          } else {
            blockStarts[blockCount] = idx
            blockSizes[blockCount] = 1
            blockCount++
            blockStarts[blockCount] = idx + 1
            blockSizes[blockCount] = 1
            blockCount++
          }
          idx += 2
        } else {
          blockStarts[blockCount] = idx
          blockSizes[blockCount] = 1
          blockCount++
          idx += 1
        }
      }
      return finalizeDecomposition(
        n = n,
        h = h,
        qData = qData,
        scaleExp = scaleExp,
        blockStarts = blockStarts,
        blockSizes = blockSizes,
        blockCount = blockCount,
        hessenbergReflectors = 0,
        qrIterations = 0,
        bulgeSteps = 0L,
        exceptionalShifts = 0,
        deflationCount = 0,
        usedFastPath = true,
        hasSubnormalInputs = hasSubnormalInputs,
        hasUnderflowedInputs = hasUnderflowedInputs,
        maxCanonPerturb = maxCanonPerturb,
      )
    }

    // Stage 1: Householder reduction to upper Hessenberg form.
    var hessenbergReflectors = 0
    val hessVec = DoubleArray(n)
    for (k in 0 until n - 2) {
      val start = k + 1
      val len = n - start
      var hasNonZeroBelow = false
      var colMax = abs(h[start * n + k])
      for (r in start + 1 until n) {
        val av = abs(h[r * n + k])
        if (av > 0.0) hasNonZeroBelow = true
        if (av > colMax) colMax = av
      }
      if (!hasNonZeroBelow || colMax == 0.0) continue

      val e = extractBinaryExponent(colMax)
      var sigma = 0.0
      for (i in 0 until len) {
        val sv = scaleByPow2Exact(h[(start + i) * n + k], -e)
        hessVec[i] = sv
        if (i > 0) sigma += sv * sv
      }
      val xs = hessVec[0]
      val alpha = sqrt(xs * xs + sigma)
      val beta = if (xs >= 0.0) -alpha else alpha
      val v0 = xs - beta
      hessVec[0] = v0
      val vNormSq = v0 * v0 + sigma
      val tauU = 2.0 / vNormSq

      // Left update: rows start..n-1, cols k..n-1.
      for (j in k until n) {
        var dot = 0.0
        for (i in 0 until len) {
          dot += hessVec[i] * h[(start + i) * n + j]
        }
        val s = tauU * dot
        for (i in 0 until len) {
          h[(start + i) * n + j] -= s * hessVec[i]
        }
      }
      // Right update: cols start..n-1, rows 0..n-1.
      for (r in 0 until n) {
        val rowOff = r * n
        var dot = 0.0
        for (i in 0 until len) {
          dot += hessVec[i] * h[rowOff + start + i]
        }
        val s = tauU * dot
        for (i in 0 until len) {
          h[rowOff + start + i] -= s * hessVec[i]
        }
      }
      // Optional right Q update.
      if (qData != null) {
        for (r in 0 until n) {
          val rowOff = r * n
          var dot = 0.0
          for (i in 0 until len) {
            dot += hessVec[i] * qData[rowOff + start + i]
          }
          val s = tauU * dot
          for (i in 0 until len) {
            qData[rowOff + start + i] -= s * hessVec[i]
          }
        }
      }
      // Explicitly zero mathematically annihilated sub-subdiagonal entries.
      for (r in start + 1 until n) {
        h[r * n + k] = 0.0
      }
      hessenbergReflectors++

      if (!allFiniteMatrix(h)) {
        return SchurResult.Err(
          SchurFailure.NonFiniteOutput(
            "hessenberg_reduction",
            "Non-finite entry encountered during Hessenberg reduction at column $k",
          ),
        )
      }
      if (qData != null && !allFiniteMatrix(qData)) {
        return SchurResult.Err(
          SchurFailure.NonFiniteOutput(
            "hessenberg_reduction_q",
            "Non-finite entry encountered in Q during Hessenberg reduction at column $k",
          ),
        )
      }
    }

    // Stage 2: Implicit real Francis double-shift QR iteration.
    val maxQrIterations = min(config.maxQrIterationsPerOrder.toLong() * n.toLong(), HARD_MAX_QR_ITERATIONS.toLong()).toInt()
    val ref2 = Reflector2()
    val ref3 = Reflector3()
    val bulgeVec = DoubleArray(3)
    var qrIterations = 0
    var bulgeSteps = 0L
    var exceptionalShifts = 0
    var deflationCount = 0
    var itersSinceDeflation = 0
    var forceExceptionalNext = false

    // Record Schur blocks from bottom to top, then reverse at the end.
    val revStarts = IntArray(n)
    val revSizes = IntArray(n)
    var revCount = 0

    var ihi = n - 1
    while (ihi >= 0) {
      if (ihi == 0) {
        revStarts[revCount] = 0
        revSizes[revCount] = 1
        revCount++
        break
      }

      // Scan downward from ihi to find the start ilo of the trailing unreduced block.
      var ilo = 0
      var kScan = ihi
      while (kScan >= 1) {
        val h10 = h[kScan * n + (kScan - 1)]
        val h00 = h[(kScan - 1) * n + (kScan - 1)]
        val h11 = h[kScan * n + kScan]
        val h01 = h[(kScan - 1) * n + kScan]
        val hPrev = if (kScan - 1 > 0) h[(kScan - 1) * n + (kScan - 2)] else 0.0
        val hNext = if (kScan < ihi) h[(kScan + 1) * n + kScan] else 0.0
        if (
          shouldDeflateSubdiagonal(
            h10Raw = h10,
            h00 = h00,
            h11 = h11,
            h01Raw = h01,
            hPrevRaw = hPrev,
            hNextRaw = hNext,
            deflationRelTol = config.deflationRelTol,
            scaledAbsTol = scaledAbsTol,
          )
        ) {
          if (h10 != 0.0) {
            deflationCount++
            itersSinceDeflation = 0
            forceExceptionalNext = false
          }
          h[kScan * n + (kScan - 1)] = 0.0
          ilo = kScan
          break
        }
        kScan--
      }

      // Converged 1×1 block at ihi.
      if (ilo == ihi) {
        revStarts[revCount] = ihi
        revSizes[revCount] = 1
        revCount++
        ihi -= 1
        itersSinceDeflation = 0
        forceExceptionalNext = false
        continue
      }

      // Converged 2×2 block at [ihi - 1, ihi].
      if (ilo == ihi - 1) {
        val idx = ihi - 1
        val std = standardize2x2Block(
          h[idx * n + idx],
          h[idx * n + idx + 1],
          h[(idx + 1) * n + idx],
          h[(idx + 1) * n + idx + 1],
        )
        if (!allFinite4(std.a, std.b, std.c, std.d)) {
          return SchurResult.Err(
            SchurFailure.NonFiniteOutput(
              "standardize_2x2",
              "Non-finite value during 2×2 standardization at index $idx",
              qrIterations = qrIterations,
              bulgeChasingSteps = bulgeSteps,
            ),
          )
        }
        applyGivensToMatrix(h, qData, n, idx, std)
        if (std.perturbation > maxCanonPerturb) maxCanonPerturb = std.perturbation
        if (std.isComplex) {
          revStarts[revCount] = idx
          revSizes[revCount] = 2
          revCount++
        } else {
          // Bottom block first because we reverse at the end.
          revStarts[revCount] = idx + 1
          revSizes[revCount] = 1
          revCount++
          revStarts[revCount] = idx
          revSizes[revCount] = 1
          revCount++
        }
        ihi -= 2
        itersSinceDeflation = 0
        forceExceptionalNext = false
        continue
      }

      // Check QR iteration limit before starting the next Francis sweep.
      if (qrIterations >= maxQrIterations) {
        return SchurResult.Err(
          SchurFailure.DidNotConverge(
            qrIterations = qrIterations,
            maxQrIterations = maxQrIterations,
            bulgeChasingSteps = bulgeSteps,
            exceptionalShifts = exceptionalShifts,
            activeStart = ilo,
            activeEnd = ihi,
            detail = "Francis double-shift QR reached iteration cap $maxQrIterations on active block [$ilo, $ihi]",
          ),
        )
      }

      // Snapshot active block bits to detect true zero-bit-change stagnation.
      val activeDim = ihi - ilo + 1
      val preBits = LongArray(activeDim * activeDim)
      for (r in 0 until activeDim) {
        val srcOff = (ilo + r) * n + ilo
        val dstOff = r * activeDim
        for (c in 0 until activeDim) {
          preBits[dstOff + c] = h[srcOff + c].toRawBits()
        }
      }

      qrIterations++
      val useExceptionalShift = forceExceptionalNext ||
        (itersSinceDeflation > 0 && itersSinceDeflation % EXCEPTIONAL_SHIFT_CADENCE == 0)
      forceExceptionalNext = false
      val overridden = shiftOverride?.overrideShift(qrIterations, useExceptionalShift, ilo, ihi)
      val w00: Double
      val w01: Double
      val w10: Double
      val w11: Double
      if (useExceptionalShift) {
        exceptionalShifts++
        if (exceptionalShifts > config.maxExceptionalShifts) {
          return SchurResult.Err(
            SchurFailure.LimitExceeded(
              limitKind = "exceptional_shifts",
              observed = exceptionalShifts.toLong(),
              limit = config.maxExceptionalShifts.toLong(),
              qrIterations = qrIterations,
              bulgeChasingSteps = bulgeSteps,
              exceptionalShifts = exceptionalShifts,
              detail = "Exceptional shift count $exceptionalShifts exceeded limit ${config.maxExceptionalShifts}",
            ),
          )
        }
        val s1 = abs(h[ihi * n + (ihi - 1)])
        val s2 = abs(h[(ihi - 1) * n + (ihi - 2)])
        val sRaw = if (max(s1, s2) >= TWO_POW_1022) {
          scaleByPow2Exact(scaleByPow2Exact(s1, -1) + scaleByPow2Exact(s2, -1), 1)
        } else {
          s1 + s2
        }
        val dEnd = h[ihi * n + ihi]
        val wDiag = 0.75 * sRaw + dEnd
        if (!sRaw.isFinite() || !wDiag.isFinite()) {
          return SchurResult.Err(
            SchurFailure.NonFiniteOutput(
              "francis_exceptional_shift",
              "Exceptional shift overflowed on active block [$ilo, $ihi]",
              qrIterations = qrIterations,
              bulgeChasingSteps = bulgeSteps,
            ),
          )
        }
        w00 = overridden?.get(0) ?: wDiag
        w11 = overridden?.get(3) ?: wDiag
        w01 = overridden?.get(1) ?: (-0.4375 * sRaw)
        w10 = overridden?.get(2) ?: sRaw
      } else {
        w00 = overridden?.get(0) ?: h[(ihi - 1) * n + (ihi - 1)]
        w01 = overridden?.get(1) ?: h[(ihi - 1) * n + ihi]
        w10 = overridden?.get(2) ?: h[ihi * n + (ihi - 1)]
        w11 = overridden?.get(3) ?: h[ihi * n + ihi]
      }
      itersSinceDeflation++

      // Compute h10-factored initial Francis bulge vector at m = ilo.
      computeFrancisBulgeVectorInto(
        w00 = w00,
        w01 = w01,
        w10 = w10,
        w11 = w11,
        h00 = h[ilo * n + ilo],
        h01 = h[ilo * n + ilo + 1],
        h10 = h[(ilo + 1) * n + ilo],
        h11 = h[(ilo + 1) * n + ilo + 1],
        h21 = h[(ilo + 2) * n + ilo + 1],
        out = bulgeVec,
      )

      // Path A: Length-3 bulge-chasing steps (k in ilo .. ihi - 2; k + 2 <= ihi <= n - 1).
      for (k in ilo..(ihi - 2)) {
        if (k == ilo) {
          computeHouseholder3Into(bulgeVec[0], bulgeVec[1], bulgeVec[2], ref3)
        } else {
          val col = k - 1
          computeHouseholder3Into(h[k * n + col], h[(k + 1) * n + col], h[(k + 2) * n + col], ref3)
        }

        bulgeSteps++
        applier?.beforeStep(bulgeSteps, qrIterations, k, 3)?.let { injected ->
          return SchurResult.Err(injected)
        }
        if (bulgeSteps > config.maxBulgeSteps) {
          return SchurResult.Err(
            SchurFailure.LimitExceeded(
              limitKind = "bulge_steps",
              observed = bulgeSteps,
              limit = config.maxBulgeSteps,
              qrIterations = qrIterations,
              bulgeChasingSteps = bulgeSteps,
              exceptionalShifts = exceptionalShifts,
              detail = "Bulge chasing step count $bulgeSteps exceeded limit ${config.maxBulgeSteps}",
            ),
          )
        }

        if (ref3.tauU != 0.0) {
          val tauU = ref3.tauU
          val v0 = ref3.v0
          val v1 = ref3.v1
          val v2 = ref3.v2
          val jStart = if (k == ilo) ilo else k - 1
          val r0Off = k * n
          val r1Off = (k + 1) * n
          val r2Off = (k + 2) * n

          // Left H update: rows (k, k+1, k+2), cols jStart .. n - 1.
          for (j in jStart until n) {
            val dot = v0 * h[r0Off + j] + v1 * h[r1Off + j] + v2 * h[r2Off + j]
            val s = tauU * dot
            h[r0Off + j] -= s * v0
            h[r1Off + j] -= s * v1
            h[r2Off + j] -= s * v2
          }

          // Right H update: cols (k, k+1, k+2), rows 0 .. min(k + 3, ihi).
          val iEnd = min(k + 3, ihi)
          for (i in 0..iEnd) {
            val rowOff = i * n
            val dot = v0 * h[rowOff + k] + v1 * h[rowOff + k + 1] + v2 * h[rowOff + k + 2]
            val s = tauU * dot
            h[rowOff + k] -= s * v0
            h[rowOff + k + 1] -= s * v1
            h[rowOff + k + 2] -= s * v2
          }

          // Optional right Q update: cols (k, k+1, k+2), rows 0 .. n - 1.
          if (qData != null) {
            for (i in 0 until n) {
              val rowOff = i * n
              val dot = v0 * qData[rowOff + k] + v1 * qData[rowOff + k + 1] + v2 * qData[rowOff + k + 2]
              val s = tauU * dot
              qData[rowOff + k] -= s * v0
              qData[rowOff + k + 1] -= s * v1
              qData[rowOff + k + 2] -= s * v2
            }
          }
        }

        if (k > ilo) {
          h[(k + 1) * n + (k - 1)] = 0.0
          h[(k + 2) * n + (k - 1)] = 0.0
        }
      }

      // Path B: Separate final length-2 exit step on (ihi - 1, ihi); never accesses ihi + 1.
      val kLast = ihi - 1
      val colLast = ihi - 2
      computeHouseholder2Into(h[kLast * n + colLast], h[ihi * n + colLast], ref2)

      bulgeSteps++
      applier?.beforeStep(bulgeSteps, qrIterations, kLast, 2)?.let { injected ->
        return SchurResult.Err(injected)
      }
      if (bulgeSteps > config.maxBulgeSteps) {
        return SchurResult.Err(
          SchurFailure.LimitExceeded(
            limitKind = "bulge_steps",
            observed = bulgeSteps,
            limit = config.maxBulgeSteps,
            qrIterations = qrIterations,
            bulgeChasingSteps = bulgeSteps,
            exceptionalShifts = exceptionalShifts,
            detail = "Bulge chasing step count $bulgeSteps exceeded limit ${config.maxBulgeSteps}",
          ),
        )
      }

      if (ref2.tauU != 0.0) {
        val tauU = ref2.tauU
        val v0 = ref2.v0
        val v1 = ref2.v1
        val r0Off = kLast * n
        val r1Off = ihi * n

        // Left H update: rows (ihi - 1, ihi), cols (ihi - 2) .. (n - 1).
        for (j in colLast until n) {
          val dot = v0 * h[r0Off + j] + v1 * h[r1Off + j]
          val s = tauU * dot
          h[r0Off + j] -= s * v0
          h[r1Off + j] -= s * v1
        }

        // Right H update: cols (ihi - 1, ihi), rows 0 .. ihi.
        for (i in 0..ihi) {
          val rowOff = i * n
          val dot = v0 * h[rowOff + kLast] + v1 * h[rowOff + ihi]
          val s = tauU * dot
          h[rowOff + kLast] -= s * v0
          h[rowOff + ihi] -= s * v1
        }

        // Optional right Q update: cols (ihi - 1, ihi), rows 0 .. n - 1.
        if (qData != null) {
          for (i in 0 until n) {
            val rowOff = i * n
            val dot = v0 * qData[rowOff + kLast] + v1 * qData[rowOff + ihi]
            val s = tauU * dot
            qData[rowOff + kLast] -= s * v0
            qData[rowOff + ihi] -= s * v1
          }
        }
      }

      // Explicitly zero annihilated final bulge entry H[ihi, ihi - 2].
      h[ihi * n + colLast] = 0.0

      // Post-sweep finiteness check (takes precedence over Stagnated / LimitExceeded).
      if (!allFiniteMatrix(h)) {
        return SchurResult.Err(
          SchurFailure.NonFiniteOutput(
            "francis_qr_sweep",
            "Non-finite entry encountered in H after QR sweep $qrIterations",
            qrIterations = qrIterations,
            bulgeChasingSteps = bulgeSteps,
          ),
        )
      }
      if (qData != null && !allFiniteMatrix(qData)) {
        return SchurResult.Err(
          SchurFailure.NonFiniteOutput(
            "francis_qr_sweep_q",
            "Non-finite entry encountered in Q after QR sweep $qrIterations",
            qrIterations = qrIterations,
            bulgeChasingSteps = bulgeSteps,
          ),
        )
      }

      // Dynamic rescaling on extreme transient non-normal element growth.
      val maxH = maxAbsArray(h)
      if (maxH > SCALE_HIGH_THRESHOLD) {
        val deltaExp = -extractBinaryExponent(maxH)
        for (idx in h.indices) {
          if (h[idx] != 0.0) h[idx] = scaleByPow2Exact(h[idx], deltaExp)
        }
        scaleExp += deltaExp
      }

      // Stagnation check: zero bit changes across H[ilo..ihi, ilo..ihi] while ihi - ilo >= 2.
      var anyChanged = false
      for (r in 0 until activeDim) {
        val srcOff = (ilo + r) * n + ilo
        val dstOff = r * activeDim
        for (c in 0 until activeDim) {
          if (h[srcOff + c].toRawBits() != preBits[dstOff + c]) {
            anyChanged = true
            break
          }
        }
        if (anyChanged) break
      }
      if (!anyChanged) {
        if (!useExceptionalShift) {
          // Ordinary shift hit a cyclic/symmetry fixed point (e.g. P_3): force an exceptional shift next.
          forceExceptionalNext = true
        } else {
          return SchurResult.Err(
            SchurFailure.Stagnated(
              qrIterations = qrIterations,
              bulgeChasingSteps = bulgeSteps,
              exceptionalShifts = exceptionalShifts,
              activeStart = ilo,
              activeEnd = ihi,
              detail = "QR sweep $qrIterations (exceptional shift) produced zero bit changes on active block [$ilo, $ihi]",
            ),
          )
        }
      }
    }

    // Reverse block lists to ascending Schur block order.
    val blockStarts = IntArray(revCount)
    val blockSizes = IntArray(revCount)
    for (i in 0 until revCount) {
      blockStarts[i] = revStarts[revCount - 1 - i]
      blockSizes[i] = revSizes[revCount - 1 - i]
    }

    return finalizeDecomposition(
      n = n,
      h = h,
      qData = qData,
      scaleExp = scaleExp,
      blockStarts = blockStarts,
      blockSizes = blockSizes,
      blockCount = revCount,
      hessenbergReflectors = hessenbergReflectors,
      qrIterations = qrIterations,
      bulgeSteps = bulgeSteps,
      exceptionalShifts = exceptionalShifts,
      deflationCount = deflationCount,
      usedFastPath = false,
      hasSubnormalInputs = hasSubnormalInputs,
      hasUnderflowedInputs = hasUnderflowedInputs,
      maxCanonPerturb = maxCanonPerturb,
    )
  }

  private fun finalizeDecomposition(
    n: Int,
    h: DoubleArray,
    qData: DoubleArray?,
    scaleExp: Int,
    blockStarts: IntArray,
    blockSizes: IntArray,
    blockCount: Int,
    hessenbergReflectors: Int,
    qrIterations: Int,
    bulgeSteps: Long,
    exceptionalShifts: Int,
    deflationCount: Int,
    usedFastPath: Boolean,
    hasSubnormalInputs: Boolean,
    hasUnderflowedInputs: Boolean,
    maxCanonPerturb: Double,
  ): SchurResult<RealSchurDecomposition> {
    val normFTs = scaledFrobeniusArray(h)
      ?: return SchurResult.Err(
        SchurFailure.NonFiniteOutput(
          "unscale_t",
          "Frobenius norm of scaled Schur factor overflowed",
          qrIterations = qrIterations,
          bulgeChasingSteps = bulgeSteps,
        ),
      )

    // Mark structural entries (1×1 diagonals and all 4 entries of each 2×2 complex block).
    val isStructural = BooleanArray(n * n)
    var block1x1 = 0
    var block2x2 = 0
    for (bi in 0 until blockCount) {
      val s = blockStarts[bi]
      if (blockSizes[bi] == 1) {
        isStructural[s * n + s] = true
        block1x1++
      } else {
        isStructural[s * n + s] = true
        isStructural[s * n + (s + 1)] = true
        isStructural[(s + 1) * n + s] = true
        isStructural[(s + 1) * n + (s + 1)] = true
        block2x2++
      }
    }

    // Unscale T with strict structural/overflow rules and bounded combined-Frobenius off-block exception.
    val tOut = DoubleArray(n * n)
    var underflowOffCount = 0
    var droppedMax = 0.0
    val droppedIndices = ArrayList<Int>()
    for (r in 0 until n) {
      for (c in 0 until n) {
        val idx = r * n + c
        val scaledVal = MathTolerances.canonicalizeZero(h[idx])
        if (scaledVal == 0.0) {
          tOut[idx] = 0.0
          continue
        }
        val unscaled = if (scaleExp == 0) scaledVal else scaleByPow2Exact(scaledVal, -scaleExp)
        if (!unscaled.isFinite()) {
          return SchurResult.Err(
            SchurFailure.UnrepresentableResult(
              SchurUnrepresentableKind.OVERFLOW,
              "unscale_t",
              "Schur entry ($r, $c) overflowed during unscaling by 2^${-scaleExp}",
            ),
          )
        }
        if (unscaled == 0.0) {
          if (isStructural[idx] || c <= r) {
            return SchurResult.Err(
              SchurFailure.UnrepresentableResult(
                SchurUnrepresentableKind.UNDERFLOW_TO_ZERO,
                "unscale_t",
                "Structural Schur entry ($r, $c) underflowed to zero during unscaling by 2^${-scaleExp}",
              ),
            )
          }
          // Strictly upper-triangular off-block entry: check combined Frobenius norm below.
          underflowOffCount++
          droppedIndices.add(idx)
          val av = abs(scaledVal)
          if (av > droppedMax) droppedMax = av
          tOut[idx] = 0.0
        } else {
          tOut[idx] = MathTolerances.canonicalizeZero(unscaled)
        }
      }
    }

    var underflowOffRelNorm = 0.0
    if (underflowOffCount > 0) {
      val acc = NeumaierAccumulator()
      for (idx in droppedIndices) {
        val s = h[idx] / droppedMax
        acc.add(s * s)
      }
      val droppedNorm = droppedMax * sqrt(acc.resultOrNull() ?: Double.POSITIVE_INFINITY)
      underflowOffRelNorm = if (normFTs > 0.0) droppedNorm / normFTs else Double.POSITIVE_INFINITY
      val tol = UNDERFLOW_FROBENIUS_TOL_FACTOR * MathTolerances.MACHINE_EPSILON_DOUBLE
      if (!underflowOffRelNorm.isFinite() || underflowOffRelNorm > tol) {
        return SchurResult.Err(
          SchurFailure.UnrepresentableResult(
            SchurUnrepresentableKind.UNDERFLOW_TO_ZERO,
            "unscale_t",
            "Underflowed off-block Schur entries ($underflowOffCount) exceed $tol relative Frobenius bound (got $underflowOffRelNorm)",
          ),
        )
      }
    }

    // Extract and unscale eigenvalues with strict overflow/underflow checks.
    val blocks = ArrayList<SchurBlock>(blockCount)
    for (bi in 0 until blockCount) {
      val s = blockStarts[bi]
      if (blockSizes[bi] == 1) {
        val eigScaled = h[s * n + s]
        val eigUnscaled = tOut[s * n + s]
        if (eigScaled != 0.0 && eigUnscaled == 0.0) {
          return SchurResult.Err(
            SchurFailure.UnrepresentableResult(
              SchurUnrepresentableKind.UNDERFLOW_TO_ZERO,
              "unscale_eigenvalues",
              "Real eigenvalue at block $s underflowed to zero during unscaling",
            ),
          )
        }
        blocks.add(SchurBlock(s, s, SchurEigenvalue.Real(eigUnscaled)))
      } else {
        val realScaled = h[s * n + s]
        val realUnscaled = tOut[s * n + s]
        if (realScaled != 0.0 && realUnscaled == 0.0) {
          return SchurResult.Err(
            SchurFailure.UnrepresentableResult(
              SchurUnrepresentableKind.UNDERFLOW_TO_ZERO,
              "unscale_eigenvalues",
              "Complex eigenvalue real part at block [$s, ${s + 1}] underflowed to zero",
            ),
          )
        }
        val bOut = tOut[s * n + (s + 1)]
        val cOut = tOut[(s + 1) * n + s]
        if (bOut == 0.0 || cOut == 0.0 || (bOut > 0.0) == (cOut > 0.0)) {
          return SchurResult.Err(
            SchurFailure.UnrepresentableResult(
              SchurUnrepresentableKind.UNDERFLOW_TO_ZERO,
              "unscale_t",
              "Complex 2×2 block [$s, ${s + 1}] lost opposite-sign off-diagonals during unscaling",
            ),
          )
        }
        val imagScaled = exactGeometricMean(h[s * n + (s + 1)], h[(s + 1) * n + s])
        val imagUnscaled = if (scaleExp == 0) imagScaled else scaleByPow2Exact(imagScaled, -scaleExp)
        if (!imagUnscaled.isFinite()) {
          return SchurResult.Err(
            SchurFailure.UnrepresentableResult(
              SchurUnrepresentableKind.OVERFLOW,
              "unscale_eigenvalues",
              "Complex eigenvalue imaginary part at block [$s, ${s + 1}] overflowed during unscaling",
            ),
          )
        }
        if (imagUnscaled == 0.0) {
          return SchurResult.Err(
            SchurFailure.UnrepresentableResult(
              SchurUnrepresentableKind.UNDERFLOW_TO_ZERO,
              "unscale_eigenvalues",
              "Complex eigenvalue imaginary part at block [$s, ${s + 1}] underflowed to zero",
            ),
          )
        }
        blocks.add(SchurBlock(s, s + 1, SchurEigenvalue.ComplexPair(realUnscaled, imagUnscaled)))
      }
    }

    val scalingFactor: Double? = if (scaleExp in -1074..1023) {
      val f = scaleByPow2Exact(1.0, scaleExp)
      if (f.isFinite() && f > 0.0) f else null
    } else {
      null
    }
    val maxCanonRatio = if (normFTs > 0.0) maxCanonPerturb / normFTs else 0.0

    return SchurResult.Ok(
      RealSchurDecomposition(
        size = n,
        tMatrix = DenseMatrix.fromOwnedRowMajor(n, n, tOut),
        qMatrix = qData?.let { DenseMatrix.fromOwnedRowMajor(n, n, it) },
        blocks = blocks,
        stats = RealSchurStats(
          matrixOrder = n,
          hessenbergReflectors = hessenbergReflectors,
          qrIterations = qrIterations,
          bulgeChasingSteps = bulgeSteps,
          exceptionalShifts = exceptionalShifts,
          deflationCount = deflationCount,
          block1x1Count = block1x1,
          block2x2Count = block2x2,
          scalingExponent = scaleExp,
          scalingFactor = scalingFactor,
          usedFastPath = usedFastPath,
          hasSubnormalInputs = hasSubnormalInputs,
          hasUnderflowedInputEntries = hasUnderflowedInputs,
          hasUnderflowedSchurEntries = underflowOffCount > 0,
          underflowedOffBlockCount = underflowOffCount,
          underflowedOffBlockRelativeNorm = MathTolerances.canonicalizeZero(underflowOffRelNorm),
          maxCanonicalizationPerturbationRatio = MathTolerances.canonicalizeZero(maxCanonRatio),
        ),
      ),
    )
  }

  private fun validateConfig(config: RealSchurConfig): SchurFailure? {
    if (!config.deflationRelTol.isFinite() || config.deflationRelTol < 0.0) {
      return SchurFailure.InvalidTolerance(
        "deflationRelTol",
        config.deflationRelTol,
        "deflationRelTol must be finite and >= 0",
      )
    }
    if (!config.deflationAbsTol.isFinite() || config.deflationAbsTol < 0.0) {
      return SchurFailure.InvalidTolerance(
        "deflationAbsTol",
        config.deflationAbsTol,
        "deflationAbsTol must be finite and >= 0",
      )
    }
    if (config.maxMatrixOrder !in 1..HARD_MAX_MATRIX_ORDER) {
      return SchurFailure.InvalidInput(
        "maxMatrixOrder (${config.maxMatrixOrder}) must be in 1..$HARD_MAX_MATRIX_ORDER",
      )
    }
    if (config.maxQrIterationsPerOrder !in 1..HARD_MAX_QR_ITERATIONS) {
      return SchurFailure.InvalidInput(
        "maxQrIterationsPerOrder (${config.maxQrIterationsPerOrder}) must be in 1..$HARD_MAX_QR_ITERATIONS",
      )
    }
    if (config.maxBulgeSteps !in 1L..HARD_MAX_BULGE_STEPS) {
      return SchurFailure.InvalidInput(
        "maxBulgeSteps (${config.maxBulgeSteps}) must be in 1..$HARD_MAX_BULGE_STEPS",
      )
    }
    if (config.maxExceptionalShifts !in 1..HARD_MAX_EXCEPTIONAL_SHIFTS) {
      return SchurFailure.InvalidInput(
        "maxExceptionalShifts (${config.maxExceptionalShifts}) must be in 1..$HARD_MAX_EXCEPTIONAL_SHIFTS",
      )
    }
    return null
  }

  private fun applyGivensToMatrix(
    h: DoubleArray,
    qData: DoubleArray?,
    n: Int,
    idx: Int,
    std: Standardized2x2Result,
  ) {
    val cs = std.cs
    val sn = std.sn
    val r0Off = idx * n
    val r1Off = (idx + 1) * n

    // Apply Gᵀ on the left to columns right of the 2×2 block (idx + 2 .. n - 1).
    for (j in idx + 2 until n) {
      val x0 = h[r0Off + j]
      val x1 = h[r1Off + j]
      h[r0Off + j] = MathTolerances.canonicalizeZero(cs * x0 + sn * x1)
      h[r1Off + j] = MathTolerances.canonicalizeZero(-sn * x0 + cs * x1)
    }
    // Apply G on the right to rows above the 2×2 block (0 .. idx - 1).
    for (i in 0 until idx) {
      val rowOff = i * n
      val x0 = h[rowOff + idx]
      val x1 = h[rowOff + idx + 1]
      h[rowOff + idx] = MathTolerances.canonicalizeZero(cs * x0 + sn * x1)
      h[rowOff + idx + 1] = MathTolerances.canonicalizeZero(-sn * x0 + cs * x1)
    }
    // Write canonicalized 2×2 block entries directly.
    h[r0Off + idx] = std.a
    h[r0Off + idx + 1] = std.b
    h[r1Off + idx] = std.c
    h[r1Off + idx + 1] = std.d

    if (qData != null) {
      for (i in 0 until n) {
        val rowOff = i * n
        val q0 = qData[rowOff + idx]
        val q1 = qData[rowOff + idx + 1]
        qData[rowOff + idx] = MathTolerances.canonicalizeZero(cs * q0 + sn * q1)
        qData[rowOff + idx + 1] = MathTolerances.canonicalizeZero(-sn * q0 + cs * q1)
      }
    }
  }

  private fun isExactUpperTriangular(h: DoubleArray, n: Int): Boolean {
    for (r in 1 until n) {
      val rowOff = r * n
      for (c in 0 until r) {
        if (h[rowOff + c] != 0.0) return false
      }
    }
    return true
  }

  private fun isExactQuasiUpperTriangular(h: DoubleArray, n: Int): Boolean {
    for (r in 2 until n) {
      val rowOff = r * n
      for (c in 0 until r - 1) {
        if (h[rowOff + c] != 0.0) return false
      }
    }
    for (k in 1 until n - 1) {
      if (h[k * n + (k - 1)] != 0.0 && h[(k + 1) * n + k] != 0.0) return false
    }
    return true
  }

  private fun identityMatrix(n: Int): DenseMatrix {
    val data = DoubleArray(n * n)
    for (i in 0 until n) data[i * n + i] = 1.0
    return DenseMatrix.fromOwnedRowMajor(n, n, data)
  }

  private fun allFiniteMatrix(arr: DoubleArray): Boolean {
    for (v in arr) if (!v.isFinite()) return false
    return true
  }

  private fun allFinite4(a: Double, b: Double, c: Double, d: Double): Boolean =
    a.isFinite() && b.isFinite() && c.isFinite() && d.isFinite()

  private fun maxAbsArray(arr: DoubleArray): Double {
    var m = 0.0
    for (v in arr) {
      val av = abs(v)
      if (av > m) m = av
    }
    return m
  }

  private fun scaledFrobeniusArray(arr: DoubleArray): Double? {
    var maxAbs = 0.0
    for (v in arr) {
      if (!v.isFinite()) return null
      val av = abs(v)
      if (av > maxAbs) maxAbs = av
    }
    if (maxAbs == 0.0) return 0.0
    val acc = NeumaierAccumulator()
    for (v in arr) {
      val s = v / maxAbs
      if (!acc.add(s * s)) return null
    }
    val sumSq = acc.resultOrNull() ?: return null
    val norm = maxAbs * sqrt(sumSq)
    return if (norm.isFinite()) MathTolerances.canonicalizeZero(norm) else null
  }

  private fun computeScaledFrobeniusDroppedInput(
    a: DenseMatrix,
    scaled: DoubleArray,
    droppedMax: Double,
  ): Double {
    if (droppedMax == 0.0) return 0.0
    val n = a.rows
    val acc = NeumaierAccumulator()
    for (r in 0 until n) {
      for (c in 0 until n) {
        val orig = a.getUnchecked(r, c)
        if (orig != 0.0 && scaled[r * n + c] == 0.0) {
          val s = orig / droppedMax
          acc.add(s * s)
        }
      }
    }
    return droppedMax * sqrt(acc.resultOrNull() ?: Double.POSITIVE_INFINITY)
  }
}

private val TWO_POW_1022: Double = Double.fromBits(0x7FD0_0000_0000_0000L)

private data class ScaledSigned(val value: Double, val exp: Int)

private data class AbsDiffBracket(val lo: Double, val hi: Double, val extraExp: Long)

private fun exactAbsDiffBracket(a: Double, d: Double): AbsDiffBracket {
  if (a == d) return AbsDiffBracket(0.0, 0.0, 0L)
  if (a == 0.0) return AbsDiffBracket(abs(d), abs(d), 0L)
  if (d == 0.0) return AbsDiffBracket(abs(a), abs(a), 0L)
  if ((a > 0.0) != (d > 0.0) && max(abs(a), abs(d)) >= TWO_POW_1022) {
    val aS = scaleByPow2Exact(abs(a), -2)
    val dS = scaleByPow2Exact(abs(d), -2)
    val droppedTail = aS == 0.0 || dS == 0.0 ||
      aS < MathTolerances.MIN_NORMAL_DOUBLE || dS < MathTolerances.MIN_NORMAL_DOUBLE
    val s = aS + dS
    val bb = s - aS
    val err = (aS - (s - bb)) + (dS - bb)
    val lo = if (err < 0.0) s.nextDown() else s
    val hi = if (err > 0.0 || droppedTail) s.nextUp() else s
    return AbsDiffBracket(lo, hi, 2L)
  }
  val negD = -d
  val s = a + negD
  val bb = s - a
  val err = (a - (s - bb)) + (negD - bb)
  val absS = abs(s)
  if (err == 0.0) return AbsDiffBracket(absS, absS, 0L)
  return if ((s > 0.0) == (err > 0.0)) {
    AbsDiffBracket(absS, absS.nextUp(), 0L)
  } else {
    AbsDiffBracket(absS.nextDown(), absS, 0L)
  }
}

private fun exactSignedDiff(a: Double, d: Double): ScaledSigned {
  if (a == d) return ScaledSigned(0.0, Int.MIN_VALUE)
  if ((a > 0.0) != (d > 0.0) && max(abs(a), abs(d)) >= TWO_POW_1022) {
    val v = scaleByPow2Exact(a, -2) - scaleByPow2Exact(d, -2)
    return if (v == 0.0) ScaledSigned(0.0, Int.MIN_VALUE) else ScaledSigned(v, 2)
  }
  val v = a - d
  return if (v == 0.0) ScaledSigned(0.0, Int.MIN_VALUE) else ScaledSigned(v, 0)
}

private fun exactSignedSum(b: Double, c: Double): ScaledSigned {
  val sumZero = b == 0.0 && c == 0.0
  if (sumZero) return ScaledSigned(0.0, Int.MIN_VALUE)
  if ((b > 0.0) == (c > 0.0) && max(abs(b), abs(c)) >= TWO_POW_1022) {
    val v = scaleByPow2Exact(b, -2) + scaleByPow2Exact(c, -2)
    return if (v == 0.0) ScaledSigned(0.0, Int.MIN_VALUE) else ScaledSigned(v, 2)
  }
  val v = b + c
  return if (v == 0.0) ScaledSigned(0.0, Int.MIN_VALUE) else ScaledSigned(v, 0)
}
