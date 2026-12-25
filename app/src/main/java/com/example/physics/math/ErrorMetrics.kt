package com.example.physics.math

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** Explains why a dimensionless ratio or precision-loss metric is mathematically undefined or unrepresentable. */
enum class UndefinedRatioReason {
  ZERO_REFERENCE,
  ZERO_DENOMINATOR,
  ZERO_MAGNITUDE_SUM,
  ZERO_FUNCTION_VALUE,
  OVERFLOW,
}

/** Explicit value-or-reason representation for ratios so `0.0` is never substituted for undefined quotients. */
sealed interface RatioValue {
  data class Defined(val value: Double) : RatioValue {
    init {
      require(value.isFinite()) { "RatioValue.Defined must be finite, got $value" }
    }
  }

  data class Undefined(val reason: UndefinedRatioReason) : RatioValue
}

/** Typed failure taxonomy for Stage 2B-4 error analysis, uncertainty propagation, convergence, and stability routines. */
sealed interface AnalysisFailure {
  data class InvalidInput(val detail: String) : AnalysisFailure
  data class NonFiniteInput(val detail: String) : AnalysisFailure
  data class NonFiniteOutput(val detail: String) : AnalysisFailure
  data class DomainError(val detail: String) : AnalysisFailure
  data class DivisionByZero(val detail: String) : AnalysisFailure

  data class NegativeVariance(
    val computedVariance: Double,
    val tolerance: Double,
    val detail: String,
  ) : AnalysisFailure

  data class DerivativeUnavailable(val detail: String) : AnalysisFailure
  data class InsufficientData(val detail: String) : AnalysisFailure
  data class InvalidRefinement(val detail: String) : AnalysisFailure
  data class SolverBracketFailed(val detail: String) : AnalysisFailure
  data class SolverDidNotConverge(val iterations: Int, val detail: String) : AnalysisFailure
  data class LimitExceeded(val detail: String) : AnalysisFailure
  data class DimensionMismatch(val detail: String) : AnalysisFailure
}

/** Result wrapper shared across Stage 2B-4 analysis functions. */
sealed interface AnalysisResult<out T> {
  data class Ok<T>(val value: T) : AnalysisResult<T>
  data class Err(val failure: AnalysisFailure) : AnalysisResult<Nothing>
}

/**
 * Combined absolute/relative tolerance specification: `|actual - reference| <= max(absTol, relTol * max(|actual|, |reference|))`.
 *
 * Distinct from [MathTolerances.isApproxEqual] by carrying named immutable configuration fields
 * and applying overflow-safe difference scaling near [Double.MAX_VALUE].
 */
data class ToleranceSpec(
  val absTol: Double = MathTolerances.DEFAULT_APPROX_ZERO_TOLERANCE,
  val relTol: Double = MathTolerances.DEFAULT_RELATIVE_TOLERANCE,
) {
  init {
    MathTolerances.requireNonNegative(absTol, "absTol")
    MathTolerances.requireNonNegative(relTol, "relTol")
  }

  /** Evaluates whether [actual] agrees with [reference] under this tolerance specification. */
  fun isWithin(actual: Double, reference: Double): Boolean {
    if (!actual.isFinite() || !reference.isFinite()) return false
    if (actual == reference) return true
    val scale = max(abs(actual), abs(reference))
    val directDiff = abs(actual - reference)
    if (directDiff.isFinite()) {
      return directDiff <= max(absTol, relTol * scale)
    }
    // Opposite-sign extreme values overflow direct subtraction: compare in halved space.
    val halfDiff = abs(0.5 * actual - 0.5 * reference)
    val halfTol = max(0.5 * absTol, 0.5 * relTol * scale)
    return halfDiff <= halfTol
  }
}

/** Scalar error metrics between an actual value and a reference value. */
data class ScalarErrorSummary(
  val actual: Double,
  val reference: Double,
  val signedError: Double,
  val absoluteError: Double,
  val relativeError: RatioValue,
  val symmetricRelativeError: RatioValue,
  val percentageError: RatioValue,
)

/** Vector L1, scaled L2, and L-infinity error norms and reference-relative errors. */
data class VectorErrorSummary(
  val dimension: Int,
  val absL1: Double,
  val absL2: Double,
  val absLInf: Double,
  val refL1: Double,
  val refL2: Double,
  val refLInf: Double,
  val relL1: RatioValue,
  val relL2: RatioValue,
  val relLInf: RatioValue,
)

/**
 * Cancellation diagnostics computed with the existing [NeumaierAccumulator] and log-domain
 * scaling to avoid premature underflow of `|S| / s`.
 *
 * Formulas for nonzero maximum term magnitude `s = max_i |x_i|` and compensated sum `S`:
 * - `M_s = neumaierSum(|x_i| / s)`
 * - `lnC = max(0.0, (ln(s) - ln(|S|)) + ln(M_s))`
 * - `estimatedBitsLost = lnC / ln(2)`
 * - `estimatedDigitsLost = lnC / ln(10)`
 * - `cancellationFactor = exp(lnC)` when `lnC <= ln(Double.MAX_VALUE)`, otherwise [UndefinedRatioReason.OVERFLOW].
 */
data class CancellationDiagnostics(
  val compensatedSum: Double,
  val maxTermMagnitude: Double,
  val scaledMagnitudeSum: Double,
  val magnitudeSum: Double?,
  val logCancellationFactor: RatioValue,
  val cancellationFactor: RatioValue,
  val estimatedBitsLost: RatioValue,
  val estimatedDigitsLost: RatioValue,
)

/** Named nonnegative error contribution inside an error budget. */
data class ErrorBudgetTerm(
  val name: String,
  val contribution: Double,
)

/** Worst-case linear and scaled-RSS error-budget aggregation. */
data class ErrorBudgetReport(
  val worstCaseTotal: Double,
  val rssTotal: Double,
  val dominantTermName: String,
  val dominantTermIndex: Int,
  val dominantContribution: Double,
  val relativeSharesWorstCase: List<Double>,
  val varianceSharesRss: List<Double>,
)

/**
 * Pure-Kotlin numerical error metrics, IEEE-754 binary64 ULP distance, cancellation diagnostics,
 * and error-budget aggregation.
 *
 * Reuses [NeumaierAccumulator] / [neumaierSum] from `Quadrature.kt` for compensated summation.
 * Zero Android, Compose, or engine dependencies.
 */
object ErrorMetrics {
  internal val LN_2: Double = ln(2.0)
  internal val LN_10: Double = ln(10.0)
  internal val LN_MAX_DOUBLE: Double = ln(Double.MAX_VALUE)

  private const val SIGN_MASK: ULong = 0x8000000000000000UL

  /** Computes overflow-safe relative error `|actual - reference| / |reference|`. */
  fun relativeError(actual: Double, reference: Double): AnalysisResult<RatioValue> {
    if (!actual.isFinite() || !reference.isFinite()) {
      return AnalysisResult.Err(
        AnalysisFailure.NonFiniteInput("Inputs must be finite: actual=$actual, reference=$reference"),
      )
    }
    if (reference == 0.0) {
      return AnalysisResult.Ok(RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE))
    }
    val diff = abs(actual - reference)
    val ratio = if (diff.isFinite()) {
      diff / abs(reference)
    } else {
      val scale = max(abs(actual), abs(reference))
      val sa = actual / scale
      val sb = reference / scale
      abs(sa - sb) / abs(sb)
    }
    return if (ratio.isFinite()) {
      AnalysisResult.Ok(RatioValue.Defined(MathTolerances.canonicalizeZero(ratio)))
    } else {
      AnalysisResult.Ok(RatioValue.Undefined(UndefinedRatioReason.OVERFLOW))
    }
  }

  /**
   * Computes overflow-safe symmetric relative error `2 * |actual - reference| / (|actual| + |reference|)`
   * guaranteed to lie in `[0.0, 2.0]` when defined.
   */
  fun symmetricRelativeError(actual: Double, reference: Double): AnalysisResult<RatioValue> {
    if (!actual.isFinite() || !reference.isFinite()) {
      return AnalysisResult.Err(
        AnalysisFailure.NonFiniteInput("Inputs must be finite: actual=$actual, reference=$reference"),
      )
    }
    val scale = max(abs(actual), abs(reference))
    if (scale == 0.0) {
      return AnalysisResult.Ok(RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR))
    }
    val sa = actual / scale
    val sb = reference / scale
    val num = abs(sa - sb)
    val den = 0.5 * (abs(sa) + abs(sb))
    val raw = num / den
    if (!raw.isFinite()) {
      return AnalysisResult.Ok(RatioValue.Undefined(UndefinedRatioReason.OVERFLOW))
    }
    val clamped = raw.coerceIn(0.0, 2.0)
    return AnalysisResult.Ok(RatioValue.Defined(MathTolerances.canonicalizeZero(clamped)))
  }

  /** Computes percentage error `100 * |actual - reference| / |reference|`. */
  fun percentageError(actual: Double, reference: Double): AnalysisResult<RatioValue> {
    return when (val rel = relativeError(actual, reference)) {
      is AnalysisResult.Err -> rel
      is AnalysisResult.Ok -> when (val r = rel.value) {
        is RatioValue.Undefined -> rel
        is RatioValue.Defined -> {
          val pct = 100.0 * r.value
          if (pct.isFinite()) {
            AnalysisResult.Ok(RatioValue.Defined(MathTolerances.canonicalizeZero(pct)))
          } else {
            AnalysisResult.Ok(RatioValue.Undefined(UndefinedRatioReason.OVERFLOW))
          }
        }
      }
    }
  }

  /** Computes a complete scalar error summary. Fails with [AnalysisFailure.NonFiniteOutput] if `actual - reference` overflows. */
  fun scalarError(actual: Double, reference: Double): AnalysisResult<ScalarErrorSummary> {
    if (!actual.isFinite() || !reference.isFinite()) {
      return AnalysisResult.Err(
        AnalysisFailure.NonFiniteInput("Inputs must be finite: actual=$actual, reference=$reference"),
      )
    }
    val signed = actual - reference
    if (!signed.isFinite()) {
      return AnalysisResult.Err(
        AnalysisFailure.NonFiniteOutput("Signed error overflowed for actual=$actual, reference=$reference"),
      )
    }
    val cleanSigned = MathTolerances.canonicalizeZero(signed)
    val absErr = MathTolerances.canonicalizeZero(abs(cleanSigned))
    val relErr = (relativeError(actual, reference) as AnalysisResult.Ok).value
    val symErr = (symmetricRelativeError(actual, reference) as AnalysisResult.Ok).value
    val pctErr = (percentageError(actual, reference) as AnalysisResult.Ok).value

    return AnalysisResult.Ok(
      ScalarErrorSummary(
        actual = MathTolerances.canonicalizeZero(actual),
        reference = MathTolerances.canonicalizeZero(reference),
        signedError = cleanSigned,
        absoluteError = absErr,
        relativeError = relErr,
        symmetricRelativeError = symErr,
        percentageError = pctErr,
      ),
    )
  }

  /** Computes L1, max-abs scaled L2, and L-infinity error norms and relative norms between equal-length vectors. */
  fun vectorError(actual: DoubleArray, reference: DoubleArray): AnalysisResult<VectorErrorSummary> {
    if (actual.isEmpty() || reference.isEmpty()) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("Input vectors must not be empty"))
    }
    if (actual.size != reference.size) {
      return AnalysisResult.Err(
        AnalysisFailure.DimensionMismatch(
          "Vector lengths differ: actual=${actual.size}, reference=${reference.size}",
        ),
      )
    }
    val n = actual.size
    val diff = DoubleArray(n)
    for (i in 0 until n) {
      val a = actual[i]
      val r = reference[i]
      if (!a.isFinite() || !r.isFinite()) {
        return AnalysisResult.Err(
          AnalysisFailure.NonFiniteInput("Non-finite element at index $i: actual=$a, reference=$r"),
        )
      }
      val d = a - r
      if (!d.isFinite()) {
        return AnalysisResult.Err(
          AnalysisFailure.NonFiniteOutput("Difference overflowed at index $i: $a - $r"),
        )
      }
      diff[i] = d
    }

    val absL1 = l1NormOrNull(diff)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Absolute L1 norm overflowed"))
    val absL2 = l2NormOrNull(diff)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Absolute L2 norm overflowed"))
    val absLInf = lInfNorm(diff)

    val refL1 = l1NormOrNull(reference)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Reference L1 norm overflowed"))
    val refL2 = l2NormOrNull(reference)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Reference L2 norm overflowed"))
    val refLInf = lInfNorm(reference)

    return AnalysisResult.Ok(
      VectorErrorSummary(
        dimension = n,
        absL1 = absL1,
        absL2 = absL2,
        absLInf = absLInf,
        refL1 = refL1,
        refL2 = refL2,
        refLInf = refLInf,
        relL1 = safeNormRatio(absL1, refL1),
        relL2 = safeNormRatio(absL2, refL2),
        relLInf = safeNormRatio(absLInf, refLInf),
      ),
    )
  }

  /**
   * Maps any finite IEEE-754 binary64 value onto a strictly order-preserving [ULong] index
   * with `-0.0` canonicalized to `+0.0` so `ulpDistance(-Double.MIN_VALUE, +0.0) == 1UL`.
   *
   * Rejects `NaN` and `±Infinity` with [AnalysisFailure.NonFiniteInput].
   */
  fun orderedBinary64Index(value: Double): AnalysisResult<ULong> {
    if (!value.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("ULP index requires finite Double, got $value"))
    }
    val clean = MathTolerances.canonicalizeZero(value)
    val bits = clean.toRawBits()
    val ordered = if (bits < 0L) {
      bits.inv().toULong() + 1UL
    } else {
      bits.toULong() xor SIGN_MASK
    }
    return AnalysisResult.Ok(ordered)
  }

  /**
   * Exact unsigned IEEE-754 binary64 ULP distance between two finite values.
   * Canonicalizes `-0.0` to `+0.0` and rejects `NaN` and `±Infinity`.
   */
  fun ulpDistance(a: Double, b: Double): AnalysisResult<ULong> {
    val idxA = when (val res = orderedBinary64Index(a)) {
      is AnalysisResult.Ok -> res.value
      is AnalysisResult.Err -> return res
    }
    val idxB = when (val res = orderedBinary64Index(b)) {
      is AnalysisResult.Ok -> res.value
      is AnalysisResult.Err -> return res
    }
    val dist = if (idxA >= idxB) idxA - idxB else idxB - idxA
    return AnalysisResult.Ok(dist)
  }

  /** Returns whether two finite values are separated by at most [maxUlps] binary64 ULPs. */
  fun isWithinUlps(a: Double, b: Double, maxUlps: ULong): AnalysisResult<Boolean> =
    when (val d = ulpDistance(a, b)) {
      is AnalysisResult.Ok -> AnalysisResult.Ok(d.value <= maxUlps)
      is AnalysisResult.Err -> d
    }

  /**
   * Diagnoses catastrophic cancellation in summing [values] using [NeumaierAccumulator] and
   * log-domain arithmetic.
   *
   * Avoids computing the potentially underflowing intermediate `|S| / s` directly:
   * `lnC = max(0.0, (ln(s) - ln(|S|)) + ln(M_s))`.
   */
  fun diagnoseCancellation(values: DoubleArray): AnalysisResult<CancellationDiagnostics> {
    if (values.isEmpty()) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("values must not be empty"))
    }
    var maxAbs = 0.0
    for (i in values.indices) {
      val v = values[i]
      if (!v.isFinite()) {
        return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("Non-finite value at index $i: $v"))
      }
      val av = abs(v)
      if (av > maxAbs) maxAbs = av
    }

    val sum = neumaierSum(values)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Compensated sum overflowed"))

    if (maxAbs == 0.0) {
      val undef = RatioValue.Undefined(UndefinedRatioReason.ZERO_MAGNITUDE_SUM)
      return AnalysisResult.Ok(
        CancellationDiagnostics(
          compensatedSum = 0.0,
          maxTermMagnitude = 0.0,
          scaledMagnitudeSum = 0.0,
          magnitudeSum = 0.0,
          logCancellationFactor = undef,
          cancellationFactor = undef,
          estimatedBitsLost = undef,
          estimatedDigitsLost = undef,
        ),
      )
    }

    val scaledAbs = DoubleArray(values.size) { i -> abs(values[i]) / maxAbs }
    val scaledMagSum = neumaierSum(scaledAbs)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Scaled magnitude sum overflowed"))
    val rawMagSum = maxAbs * scaledMagSum
    val magSum: Double? = if (rawMagSum.isFinite()) rawMagSum else null

    if (sum == 0.0) {
      val undef = RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR)
      return AnalysisResult.Ok(
        CancellationDiagnostics(
          compensatedSum = 0.0,
          maxTermMagnitude = maxAbs,
          scaledMagnitudeSum = scaledMagSum,
          magnitudeSum = magSum,
          logCancellationFactor = undef,
          cancellationFactor = undef,
          estimatedBitsLost = undef,
          estimatedDigitsLost = undef,
        ),
      )
    }

    val lnC = max(0.0, (ln(maxAbs) - ln(abs(sum))) + ln(scaledMagSum))
    if (!lnC.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Log cancellation factor non-finite"))
    }
    val cleanLnC = MathTolerances.canonicalizeZero(lnC)
    val bitsLost = MathTolerances.canonicalizeZero(cleanLnC / LN_2)
    val digitsLost = MathTolerances.canonicalizeZero(cleanLnC / LN_10)
    if (!bitsLost.isFinite() || !digitsLost.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Precision-loss estimate non-finite"))
    }

    val factor: RatioValue = if (cleanLnC > LN_MAX_DOUBLE) {
      RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    } else {
      val direct = if (magSum != null) magSum / abs(sum) else Double.NaN
      val rawFactor = if (direct.isFinite() && direct >= 1.0) direct else exp(cleanLnC)
      if (rawFactor.isFinite()) {
        RatioValue.Defined(rawFactor)
      } else {
        RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
      }
    }

    return AnalysisResult.Ok(
      CancellationDiagnostics(
        compensatedSum = sum,
        maxTermMagnitude = maxAbs,
        scaledMagnitudeSum = scaledMagSum,
        magnitudeSum = magSum,
        logCancellationFactor = RatioValue.Defined(cleanLnC),
        cancellationFactor = factor,
        estimatedBitsLost = RatioValue.Defined(bitsLost),
        estimatedDigitsLost = RatioValue.Defined(digitsLost),
      ),
    )
  }

  /**
   * Evaluates worst-case linear summation and max-abs scaled RSS aggregation for named nonnegative
   * error-budget contributions. On ties for dominant term, the first maximum index wins.
   */
  fun evaluateErrorBudget(terms: List<ErrorBudgetTerm>): AnalysisResult<ErrorBudgetReport> {
    if (terms.isEmpty()) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("Error budget terms must not be empty"))
    }
    val contributions = DoubleArray(terms.size)
    var dominantIndex = 0
    var dominantValue = -1.0
    for (i in terms.indices) {
      val c = terms[i].contribution
      if (!c.isFinite()) {
        return AnalysisResult.Err(
          AnalysisFailure.NonFiniteInput("Non-finite error budget term '${terms[i].name}' at index $i: $c"),
        )
      }
      if (c < 0.0) {
        return AnalysisResult.Err(
          AnalysisFailure.InvalidInput("Error budget term '${terms[i].name}' must be >= 0.0, got $c"),
        )
      }
      val clean = MathTolerances.canonicalizeZero(c)
      contributions[i] = clean
      if (clean > dominantValue) {
        dominantValue = clean
        dominantIndex = i
      }
    }

    val worstCase = l1NormOrNull(contributions)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Worst-case error budget sum overflowed"))
    val rss = l2NormOrNull(contributions)
      ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("RSS error budget norm overflowed"))

    val sharesLinear = if (worstCase == 0.0) {
      List(terms.size) { 0.0 }
    } else {
      contributions.map { MathTolerances.canonicalizeZero(it / worstCase) }
    }

    val sharesVariance = if (dominantValue == 0.0) {
      List(terms.size) { 0.0 }
    } else {
      val scaledSq = DoubleArray(terms.size) { i ->
        val s = contributions[i] / dominantValue
        s * s
      }
      val scaledSumSq = neumaierSum(scaledSq)
        ?: return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("RSS variance share sum overflowed"))
      scaledSq.map { MathTolerances.canonicalizeZero(it / scaledSumSq) }
    }

    return AnalysisResult.Ok(
      ErrorBudgetReport(
        worstCaseTotal = worstCase,
        rssTotal = rss,
        dominantTermName = terms[dominantIndex].name,
        dominantTermIndex = dominantIndex,
        dominantContribution = dominantValue,
        relativeSharesWorstCase = sharesLinear,
        varianceSharesRss = sharesVariance,
      ),
    )
  }

  /** Convenience overload labeling contributions `"term_0"`, `"term_1"`, etc. */
  fun evaluateErrorBudget(contributions: DoubleArray): AnalysisResult<ErrorBudgetReport> =
    evaluateErrorBudget(contributions.mapIndexed { i, v -> ErrorBudgetTerm("term_$i", v) })

  internal fun l1NormOrNull(values: DoubleArray): Double? {
    val acc = NeumaierAccumulator()
    for (v in values) {
      if (!acc.add(abs(v))) return null
    }
    return acc.resultOrNull()
  }

  internal fun l2NormOrNull(values: DoubleArray): Double? {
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
    val scaledSumSq = acc.resultOrNull() ?: return null
    val norm = maxAbs * sqrt(scaledSumSq)
    return if (norm.isFinite()) MathTolerances.canonicalizeZero(norm) else null
  }

  internal fun lInfNorm(values: DoubleArray): Double {
    var maxAbs = 0.0
    for (v in values) {
      val av = abs(v)
      if (av > maxAbs) maxAbs = av
    }
    return MathTolerances.canonicalizeZero(maxAbs)
  }

  private fun safeNormRatio(num: Double, den: Double): RatioValue {
    if (den == 0.0) return RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
    val r = num / den
    return if (r.isFinite()) {
      RatioValue.Defined(MathTolerances.canonicalizeZero(r))
    } else {
      RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }
  }
}
