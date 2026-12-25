package com.example.physics.math

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Supported Gauss–Legendre quadrature orders on `[-1, 1]`.
 * An order-`p` rule integrates polynomials of degree `<= 2p - 1` exactly (up to IEEE-754 rounding)
 * on each panel.
 */
enum class GaussLegendreOrder(val points: Int) {
  N1(1),
  N2(2),
  N3(3),
  N4(4),
  N5(5),
  N8(8),
  N12(12),
  N16(16),
}

/** Identifies which side of a two-sided comparison or theorem check failed. */
enum class IntegrationSide {
  BOUNDARY,
  INTERIOR,
  PATH_A,
  PATH_B,
}

/** Shared type-safe failure taxonomy preserved across quadrature, geometric integrals, and theorem checks. */
sealed interface MathFailure {
  data class InvalidParameters(val reason: String) : MathFailure
  data class InvalidInterval(val reason: String) : MathFailure
  data class NonFiniteEvaluation(val detail: String) : MathFailure

  /** Adaptive Simpson hit `maxDepth` or bisection precision limit; `estimatedError` is a non-rigorous heuristic. */
  data class RecursionLimitExceeded(
    val bestEstimate: Double,
    val estimatedError: Double,
    val evaluationCount: Int,
  ) : MathFailure

  /** Adaptive Simpson hit `maxEvaluations`; `estimatedError` is a non-rigorous heuristic. */
  data class EvaluationLimitExceeded(
    val bestEstimate: Double,
    val estimatedError: Double,
    val evaluationCount: Int,
  ) : MathFailure

  data class DegenerateGeometry(val detail: String) : MathFailure
  data class DifferentialFailure(val result: DifferentialResult<*>) : MathFailure
}

/**
 * Explicit error-estimate classification avoiding dishonest `0.0` sentinels on fixed rules.
 *
 * - [Unavailable]: No error estimate was computed (fixed-rule completion only; no tolerance checked).
 * - [ExactZeroMeasure]: Zero measure follows algebraically from declared bounds/parameters (`value == 0.0`, `evaluationCount == 0`).
 * - [AdaptiveHeuristic]: Non-negative heuristic Richardson error estimate from Adaptive Simpson.
 *   **Not** a rigorous mathematical upper bound on true integration error.
 */
sealed interface QuadratureErrorEstimate {
  data object Unavailable : QuadratureErrorEstimate
  data object ExactZeroMeasure : QuadratureErrorEstimate

  data class AdaptiveHeuristic(val value: Double) : QuadratureErrorEstimate {
    init {
      require(value.isFinite() && value >= 0.0) {
        "AdaptiveHeuristic value must be finite and >= 0.0, got $value"
      }
    }
  }
}

/** Result of a numerical quadrature or geometric integral evaluation. */
sealed interface QuadratureResult<out T> {
  /**
   * Successful completion of the requested rule. Note: for fixed rules, [errorEstimate] is
   * [QuadratureErrorEstimate.Unavailable] and this indicates completion only—not proven convergence.
   */
  data class Succeeded<T>(
    val value: T,
    val errorEstimate: QuadratureErrorEstimate,
    val evaluationCount: Int,
  ) : QuadratureResult<T> {
    /** Derived nullable view: `null` for [QuadratureErrorEstimate.Unavailable], `0.0` for [QuadratureErrorEstimate.ExactZeroMeasure], or heuristic value. */
    val estimatedError: Double?
      get() = when (errorEstimate) {
        QuadratureErrorEstimate.Unavailable -> null
        QuadratureErrorEstimate.ExactZeroMeasure -> 0.0
        is QuadratureErrorEstimate.AdaptiveHeuristic -> errorEstimate.value
      }
  }

  data class Failed(val failure: MathFailure) : QuadratureResult<Nothing>
}

/**
 * Neumaier compensated floating-point accumulator for cancellation-resistant summation.
 * Returns non-finite immediately if overflow occurs instead of corrupting the compensation term.
 */
internal class NeumaierAccumulator {
  private var sum: Double = 0.0
  private var compensation: Double = 0.0
  private var overflowed: Boolean = false

  fun add(value: Double): Boolean {
    if (overflowed || !value.isFinite()) {
      overflowed = true
      return false
    }
    val t = sum + value
    if (!t.isFinite()) {
      overflowed = true
      return false
    }
    compensation += if (abs(sum) >= abs(value)) {
      (sum - t) + value
    } else {
      (value - t) + sum
    }
    if (!compensation.isFinite()) {
      overflowed = true
      return false
    }
    sum = t
    return true
  }

  fun resultOrNull(): Double? {
    if (overflowed) return null
    val total = sum + compensation
    return if (total.isFinite()) MathTolerances.canonicalizeZero(total) else null
  }
}

internal fun neumaierSum(values: DoubleArray): Double? {
  val acc = NeumaierAccumulator()
  for (v in values) {
    if (!acc.add(v)) return null
  }
  return acc.resultOrNull()
}

/**
 * Pure-Kotlin 1D and fixed tensor-product 2D/3D numerical quadrature routines.
 *
 * Conventions:
 * - Signed 1D limits are supported: `∫_a^b f(x) dx = -∫_b^a f(x) dx`.
 * - Non-finite endpoints return [MathFailure.InvalidInterval].
 * - Zero-width intervals (`a == b`) and zero-thickness boxes return
 *   `Succeeded(0.0, ExactZeroMeasure, 0)` without invoking the integrand.
 * - Fixed rules return [QuadratureErrorEstimate.Unavailable] on non-trivial domains and never
 *   perform hidden refinement or extra error-estimation passes.
 * - Caller-thrown exceptions propagate untouched.
 */
object Quadrature {

  /** Composite trapezoidal rule (`subintervals >= 1`, `O(h²)`, exact for degree `<= 1`). */
  fun compositeTrapezoid(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    subintervals: Int,
  ): QuadratureResult<Double> {
    if (!a.isFinite() || !b.isFinite()) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("Bounds must be finite: [$a, $b]"))
    }
    if (subintervals < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("subintervals must be >= 1, got $subintervals"))
    }
    if (a == b) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    val sign = if (a < b) 1.0 else -1.0
    val lo = min(a, b)
    val hi = max(a, b)
    val h = (hi - lo) / subintervals.toDouble()
    if (!h.isFinite() || h <= 0.0) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("Subinterval width unusable for [$a, $b], n=$subintervals"))
    }

    val acc = NeumaierAccumulator()
    var evalCount = 0
    fun sample(x: Double): Double? {
      evalCount++
      val y = f(x)
      return if (y.isFinite()) y else null
    }

    val fa = sample(lo) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($lo)"))
    if (!acc.add(0.5 * fa)) return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))

    for (i in 1 until subintervals) {
      val x = lo + i.toDouble() * h
      val fx = sample(x) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($x)"))
      if (!acc.add(fx)) return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))
    }

    val fb = sample(hi) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($hi)"))
    if (!acc.add(0.5 * fb)) return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))

    val sum = acc.resultOrNull() ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))
    val value = sign * sum * h
    return if (value.isFinite()) {
      QuadratureResult.Succeeded(MathTolerances.canonicalizeZero(value), QuadratureErrorEstimate.Unavailable, evalCount)
    } else {
      QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Integral result overflowed"))
    }
  }

  /** Composite Simpson's 1/3 rule (`subintervals >= 2` and even, `O(h⁴)`, exact for degree `<= 3`). */
  fun compositeSimpson13(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    subintervals: Int,
  ): QuadratureResult<Double> {
    if (!a.isFinite() || !b.isFinite()) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("Bounds must be finite: [$a, $b]"))
    }
    if (subintervals < 2 || subintervals % 2 != 0) {
      return QuadratureResult.Failed(
        MathFailure.InvalidParameters("Simpson 1/3 requires even subintervals >= 2, got $subintervals"),
      )
    }
    if (a == b) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    val sign = if (a < b) 1.0 else -1.0
    val lo = min(a, b)
    val hi = max(a, b)
    val h = (hi - lo) / subintervals.toDouble()
    if (!h.isFinite() || h <= 0.0) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("Subinterval width unusable for [$a, $b], n=$subintervals"))
    }

    val acc = NeumaierAccumulator()
    var evalCount = 0
    fun sample(x: Double): Double? {
      evalCount++
      val y = f(x)
      return if (y.isFinite()) y else null
    }

    val fa = sample(lo) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($lo)"))
    if (!acc.add(fa)) return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))

    for (i in 1 until subintervals) {
      val x = lo + i.toDouble() * h
      val fx = sample(x) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($x)"))
      val weight = if (i % 2 == 1) 4.0 else 2.0
      if (!acc.add(weight * fx)) return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))
    }

    val fb = sample(hi) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($hi)"))
    if (!acc.add(fb)) return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))

    val sum = acc.resultOrNull() ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))
    val value = sign * (sum * h) / 3.0
    return if (value.isFinite()) {
      QuadratureResult.Succeeded(MathTolerances.canonicalizeZero(value), QuadratureErrorEstimate.Unavailable, evalCount)
    } else {
      QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Integral result overflowed"))
    }
  }

  /** Composite Simpson's 3/8 rule (`subintervals >= 3` and multiple of 3, `O(h⁴)`, exact for degree `<= 3`). */
  fun compositeSimpson38(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    subintervals: Int,
  ): QuadratureResult<Double> {
    if (!a.isFinite() || !b.isFinite()) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("Bounds must be finite: [$a, $b]"))
    }
    if (subintervals < 3 || subintervals % 3 != 0) {
      return QuadratureResult.Failed(
        MathFailure.InvalidParameters("Simpson 3/8 requires subintervals >= 3 divisible by 3, got $subintervals"),
      )
    }
    if (a == b) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    val sign = if (a < b) 1.0 else -1.0
    val lo = min(a, b)
    val hi = max(a, b)
    val h = (hi - lo) / subintervals.toDouble()
    if (!h.isFinite() || h <= 0.0) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("Subinterval width unusable for [$a, $b], n=$subintervals"))
    }

    val acc = NeumaierAccumulator()
    var evalCount = 0
    fun sample(x: Double): Double? {
      evalCount++
      val y = f(x)
      return if (y.isFinite()) y else null
    }

    val fa = sample(lo) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($lo)"))
    if (!acc.add(fa)) return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))

    for (i in 1 until subintervals) {
      val x = lo + i.toDouble() * h
      val fx = sample(x) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($x)"))
      val weight = if (i % 3 == 0) 2.0 else 3.0
      if (!acc.add(weight * fx)) return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))
    }

    val fb = sample(hi) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($hi)"))
    if (!acc.add(fb)) return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))

    val sum = acc.resultOrNull() ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))
    val value = sign * ((sum * h) * 3.0) / 8.0
    return if (value.isFinite()) {
      QuadratureResult.Succeeded(MathTolerances.canonicalizeZero(value), QuadratureErrorEstimate.Unavailable, evalCount)
    } else {
      QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Integral result overflowed"))
    }
  }

  /**
   * Composite Gauss–Legendre quadrature over `[a, b]`.
   * Exact per panel for polynomials of degree `<= 2 * order.points - 1`.
   * Note: Open interior nodes do **not** guarantee convergence for improper endpoint singularities.
   */
  fun gaussLegendre(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
  ): QuadratureResult<Double> {
    if (!a.isFinite() || !b.isFinite()) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("Bounds must be finite: [$a, $b]"))
    }
    if (subintervals < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("subintervals must be >= 1, got $subintervals"))
    }
    if (a == b) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    val sign = if (a < b) 1.0 else -1.0
    val lo = min(a, b)
    val hi = max(a, b)
    val panelWidth = (hi - lo) / subintervals.toDouble()
    if (!panelWidth.isFinite() || panelWidth <= 0.0) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("Panel width unusable for [$a, $b], n=$subintervals"))
    }

    val nodes = nodesFor(order)
    val weights = weightsFor(order)
    val halfWidth = 0.5 * panelWidth
    val acc = NeumaierAccumulator()
    var evalCount = 0

    for (panel in 0 until subintervals) {
      val pStart = lo + panel.toDouble() * panelWidth
      val pEnd = if (panel == subintervals - 1) hi else pStart + panelWidth
      val mid = 0.5 * (pStart + pEnd)
      val hw = if (panel == subintervals - 1) 0.5 * (pEnd - pStart) else halfWidth
      for (k in nodes.indices) {
        val x = mid + hw * nodes[k]
        evalCount++
        val fx = f(x)
        if (!fx.isFinite()) {
          return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($x)"))
        }
        val term = hw * weights[k] * fx
        if (!acc.add(term)) {
          return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))
        }
      }
    }

    val sum = acc.resultOrNull() ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Accumulation overflow"))
    val value = sign * sum
    return if (value.isFinite()) {
      QuadratureResult.Succeeded(MathTolerances.canonicalizeZero(value), QuadratureErrorEstimate.Unavailable, evalCount)
    } else {
      QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Integral result overflowed"))
    }
  }

  /**
   * Adaptive Simpson quadrature with root L¹ magnitude scaling and additive tolerance allocation.
   *
   * Contract:
   * - Validates finite `[a, b]`, non-negative tolerances (at least one `> 0`), `maxDepth > 0`, and
   *   `maxEvaluations >= 5` prior to calling `f`.
   * - Equal endpoints return `Succeeded(0.0, ExactZeroMeasure, 0)`.
   * - Computes root L¹ scale `I_abs0` via 4-panel composite trapezoid on `|f|`, fixing
   *   `T_global = max(absTol, relTol * I_abs0)` so cancellation in `∫ f dx` cannot collapse scale.
   * - Halves `localTol` across every binary split and accepts a leaf iff `|S2 - S1| / 15 <= localTol`.
   * - Caches all shared endpoints/midpoints; splitting requires exactly 4 new evaluations.
   * - On depth or evaluation budget exhaustion, finalizes all remaining queued intervals using their
   *   already-computed Richardson values so `bestEstimate` covers the entire interval `[a, b]`.
   * - Non-finite evaluations/arithmetic always take precedence over budget failures.
   * - Returned [QuadratureErrorEstimate.AdaptiveHeuristic] is a non-rigorous Richardson heuristic,
   *   not a guaranteed mathematical upper bound.
   */
  fun adaptiveSimpson(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    absTol: Double = 1e-10,
    relTol: Double = 1e-10,
    maxDepth: Int = 20,
    maxEvaluations: Int = 100_000,
  ): QuadratureResult<Double> {
    if (!a.isFinite() || !b.isFinite()) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("Bounds must be finite: [$a, $b]"))
    }
    if (a == b) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }
    if (!absTol.isFinite() || absTol < 0.0 || !relTol.isFinite() || relTol < 0.0 || (absTol == 0.0 && relTol == 0.0)) {
      return QuadratureResult.Failed(
        MathFailure.InvalidParameters("Tolerances must be finite, >= 0, and not both 0 (absTol=$absTol, relTol=$relTol)"),
      )
    }
    if (maxDepth <= 0) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("maxDepth must be > 0, got $maxDepth"))
    }
    if (maxEvaluations < 5) {
      return QuadratureResult.Failed(
        MathFailure.InvalidParameters("maxEvaluations must be >= 5 for adaptiveSimpson, got $maxEvaluations"),
      )
    }

    val sign = if (a < b) 1.0 else -1.0
    val lo = min(a, b)
    val hi = max(a, b)
    val span = hi - lo
    if (!span.isFinite() || span <= 0.0) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("Interval span unusable for [$a, $b]"))
    }

    var evalCount = 0
    fun sample(x: Double): Double? {
      evalCount++
      val y = f(x)
      return if (y.isFinite()) y else null
    }

    val m0 = 0.5 * (lo + hi)
    val lm0 = 0.5 * (lo + m0)
    val rm0 = 0.5 * (m0 + hi)
    val fa0 = sample(lo) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($lo)"))
    val flm0 = sample(lm0) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($lm0)"))
    val fm0 = sample(m0) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($m0)"))
    val frm0 = sample(rm0) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($rm0)"))
    val fb0 = sample(hi) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($hi)"))

    // Non-canceling root L¹ magnitude scale via 4-panel composite trapezoid on |f|.
    val absSum = abs(fa0) + 2.0 * abs(flm0) + 2.0 * abs(fm0) + 2.0 * abs(frm0) + abs(fb0)
    val iAbs0 = (span / 8.0) * absSum
    if (!iAbs0.isFinite()) {
      return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Initial L1 magnitude scale overflowed"))
    }
    val globalTol = max(absTol, relTol * iAbs0)
    if (!globalTol.isFinite()) {
      return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Global tolerance overflowed"))
    }

    val valAcc = NeumaierAccumulator()
    val errAcc = NeumaierAccumulator()
    var hitEvalBudget = false
    var hitRecursionLimit = false

    val stack = ArrayDeque<AdaptiveNode>()
    stack.addLast(AdaptiveNode(lo, hi, fa0, flm0, fm0, frm0, fb0, globalTol, 0))

    while (stack.isNotEmpty()) {
      val node = stack.removeLast()
      val width = node.b - node.a
      val m = 0.5 * (node.a + node.b)
      val lm = 0.5 * (node.a + m)
      val rm = 0.5 * (m + node.b)

      val s1 = (width * (node.fa + 4.0 * node.fm + node.fb)) / 6.0
      val sLeft = ((m - node.a) * (node.fa + 4.0 * node.flm + node.fm)) / 6.0
      val sRight = ((node.b - m) * (node.fm + 4.0 * node.frm + node.fb)) / 6.0
      val s2 = sLeft + sRight
      val diff = s2 - s1
      val localErr = abs(diff) / 15.0
      val leafVal = s2 + diff / 15.0
      if (
        !s1.isFinite() || !sLeft.isFinite() || !sRight.isFinite() ||
        !s2.isFinite() || !diff.isFinite() || !localErr.isFinite() || !leafVal.isFinite()
      ) {
        return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Adaptive Simpson arithmetic overflowed"))
      }

      if (localErr <= node.localTol) {
        if (!valAcc.add(leafVal) || !errAcc.add(localErr)) {
          return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Adaptive Simpson accumulation overflowed"))
        }
      } else if (hitEvalBudget || hitRecursionLimit) {
        // Budget already exhausted: finalize remaining pending nodes without further f evaluations.
        if (!valAcc.add(leafVal) || !errAcc.add(localErr)) {
          return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Adaptive Simpson accumulation overflowed"))
        }
      } else if (node.depth >= maxDepth || lm == node.a || lm == m || rm == m || rm == node.b) {
        hitRecursionLimit = true
        if (!valAcc.add(leafVal) || !errAcc.add(localErr)) {
          return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Adaptive Simpson accumulation overflowed"))
        }
      } else if (evalCount + 4 > maxEvaluations) {
        hitEvalBudget = true
        if (!valAcc.add(leafVal) || !errAcc.add(localErr)) {
          return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Adaptive Simpson accumulation overflowed"))
        }
      } else {
        val l1 = 0.5 * (node.a + lm)
        val l2 = 0.5 * (lm + m)
        val r1 = 0.5 * (m + rm)
        val r2 = 0.5 * (rm + node.b)
        val fl1 = sample(l1) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($l1)"))
        val fl2 = sample(l2) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($l2)"))
        val fr1 = sample(r1) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($r1)"))
        val fr2 = sample(r2) ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Non-finite f($r2)"))
        val childTol = 0.5 * node.localTol
        val nextDepth = node.depth + 1
        stack.addLast(AdaptiveNode(m, node.b, node.fm, fr1, node.frm, fr2, node.fb, childTol, nextDepth))
        stack.addLast(AdaptiveNode(node.a, m, node.fa, fl1, node.flm, fl2, node.fm, childTol, nextDepth))
      }
    }

    val rawTotal = valAcc.resultOrNull()
      ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Adaptive Simpson total overflowed"))
    val totalErr = errAcc.resultOrNull()
      ?: return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Adaptive Simpson error sum overflowed"))
    val totalVal = sign * rawTotal
    if (!totalVal.isFinite() || !totalErr.isFinite() || totalErr < 0.0) {
      return QuadratureResult.Failed(MathFailure.NonFiniteEvaluation("Adaptive Simpson final value non-finite"))
    }
    val cleanVal = MathTolerances.canonicalizeZero(totalVal)
    val cleanErr = MathTolerances.canonicalizeZero(totalErr)

    return when {
      hitEvalBudget -> QuadratureResult.Failed(MathFailure.EvaluationLimitExceeded(cleanVal, cleanErr, evalCount))
      hitRecursionLimit -> QuadratureResult.Failed(MathFailure.RecursionLimitExceeded(cleanVal, cleanErr, evalCount))
      else -> QuadratureResult.Succeeded(
        value = cleanVal,
        errorEstimate = QuadratureErrorEstimate.AdaptiveHeuristic(cleanErr),
        evaluationCount = evalCount,
      )
    }
  }

  /** Fixed tensor-product 2D composite Gauss–Legendre integration over `[xMin, xMax] × [yMin, yMax]`. */
  fun integrate2D(
    f: (Double, Double) -> Double,
    xMin: Double,
    xMax: Double,
    yMin: Double,
    yMax: Double,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    xPanels: Int = 1,
    yPanels: Int = 1,
  ): QuadratureResult<Double> {
    if (!xMin.isFinite() || !xMax.isFinite() || !yMin.isFinite() || !yMax.isFinite()) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("2D bounds must be finite"))
    }
    if (xMin > xMax || yMin > yMax) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("2D bounds must be ascending"))
    }
    if (xPanels < 1 || yPanels < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("xPanels and yPanels must be >= 1"))
    }
    if (xMin == xMax || yMin == yMax) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    var totalEvals = 0
    val outer = gaussLegendre(
      f = { x ->
        when (val inner = gaussLegendre({ y -> f(x, y) }, yMin, yMax, order, yPanels)) {
          is QuadratureResult.Succeeded -> {
            totalEvals += inner.evaluationCount
            inner.value
          }
          is QuadratureResult.Failed -> Double.NaN
        }
      },
      a = xMin,
      b = xMax,
      order = order,
      subintervals = xPanels,
    )
    return when (outer) {
      is QuadratureResult.Succeeded ->
        QuadratureResult.Succeeded(outer.value, QuadratureErrorEstimate.Unavailable, totalEvals)
      is QuadratureResult.Failed -> outer
    }
  }

  /** Fixed tensor-product 3D composite Gauss–Legendre integration over `[xMin, xMax] × [yMin, yMax] × [zMin, zMax]`. */
  fun integrate3D(
    f: (Double, Double, Double) -> Double,
    xMin: Double,
    xMax: Double,
    yMin: Double,
    yMax: Double,
    zMin: Double,
    zMax: Double,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    xPanels: Int = 1,
    yPanels: Int = 1,
    zPanels: Int = 1,
  ): QuadratureResult<Double> {
    if (
      !xMin.isFinite() || !xMax.isFinite() ||
      !yMin.isFinite() || !yMax.isFinite() ||
      !zMin.isFinite() || !zMax.isFinite()
    ) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("3D bounds must be finite"))
    }
    if (xMin > xMax || yMin > yMax || zMin > zMax) {
      return QuadratureResult.Failed(MathFailure.InvalidInterval("3D bounds must be ascending"))
    }
    if (xPanels < 1 || yPanels < 1 || zPanels < 1) {
      return QuadratureResult.Failed(MathFailure.InvalidParameters("xPanels, yPanels, and zPanels must be >= 1"))
    }
    if (xMin == xMax || yMin == yMax || zMin == zMax) {
      return QuadratureResult.Succeeded(0.0, QuadratureErrorEstimate.ExactZeroMeasure, 0)
    }

    var totalEvals = 0
    val outer = gaussLegendre(
      f = { x ->
        when (val inner = integrate2D({ y, z -> f(x, y, z) }, yMin, yMax, zMin, zMax, order, yPanels, zPanels)) {
          is QuadratureResult.Succeeded -> {
            totalEvals += inner.evaluationCount
            inner.value
          }
          is QuadratureResult.Failed -> Double.NaN
        }
      },
      a = xMin,
      b = xMax,
      order = order,
      subintervals = xPanels,
    )
    return when (outer) {
      is QuadratureResult.Succeeded ->
        QuadratureResult.Succeeded(outer.value, QuadratureErrorEstimate.Unavailable, totalEvals)
      is QuadratureResult.Failed -> outer
    }
  }

  private class AdaptiveNode(
    val a: Double,
    val b: Double,
    val fa: Double,
    val flm: Double,
    val fm: Double,
    val frm: Double,
    val fb: Double,
    val localTol: Double,
    val depth: Int,
  )

  private fun nodesFor(order: GaussLegendreOrder): DoubleArray = when (order) {
    GaussLegendreOrder.N1 -> GL1_NODES
    GaussLegendreOrder.N2 -> GL2_NODES
    GaussLegendreOrder.N3 -> GL3_NODES
    GaussLegendreOrder.N4 -> GL4_NODES
    GaussLegendreOrder.N5 -> GL5_NODES
    GaussLegendreOrder.N8 -> GL8_NODES
    GaussLegendreOrder.N12 -> GL12_NODES
    GaussLegendreOrder.N16 -> GL16_NODES
  }

  private fun weightsFor(order: GaussLegendreOrder): DoubleArray = when (order) {
    GaussLegendreOrder.N1 -> GL1_WEIGHTS
    GaussLegendreOrder.N2 -> GL2_WEIGHTS
    GaussLegendreOrder.N3 -> GL3_WEIGHTS
    GaussLegendreOrder.N4 -> GL4_WEIGHTS
    GaussLegendreOrder.N5 -> GL5_WEIGHTS
    GaussLegendreOrder.N8 -> GL8_WEIGHTS
    GaussLegendreOrder.N12 -> GL12_WEIGHTS
    GaussLegendreOrder.N16 -> GL16_WEIGHTS
  }

  // Exact IEEE-754 binary64 Gauss–Legendre nodes and weights on [-1, 1] (computed at 55-digit precision).
  private val GL1_NODES = doubleArrayOf(0.0)
  private val GL1_WEIGHTS = doubleArrayOf(2.0)

  private val GL2_NODES = doubleArrayOf(-0.5773502691896257, 0.5773502691896257)
  private val GL2_WEIGHTS = doubleArrayOf(1.0, 1.0)

  private val GL3_NODES = doubleArrayOf(-0.7745966692414834, 0.0, 0.7745966692414834)
  private val GL3_WEIGHTS = doubleArrayOf(0.5555555555555556, 0.8888888888888888, 0.5555555555555556)

  private val GL4_NODES = doubleArrayOf(
    -0.8611363115940526, -0.33998104358485626, 0.33998104358485626, 0.8611363115940526,
  )
  private val GL4_WEIGHTS = doubleArrayOf(
    0.34785484513745385, 0.6521451548625461, 0.6521451548625461, 0.34785484513745385,
  )

  private val GL5_NODES = doubleArrayOf(
    -0.906179845938664, -0.5384693101056831, 0.0, 0.5384693101056831, 0.906179845938664,
  )
  private val GL5_WEIGHTS = doubleArrayOf(
    0.23692688505618908, 0.47862867049936647, 0.5688888888888889, 0.47862867049936647, 0.23692688505618908,
  )

  private val GL8_NODES = doubleArrayOf(
    -0.9602898564975363, -0.7966664774136267, -0.525532409916329, -0.1834346424956498,
    0.1834346424956498, 0.525532409916329, 0.7966664774136267, 0.9602898564975363,
  )
  private val GL8_WEIGHTS = doubleArrayOf(
    0.10122853629037626, 0.22238103445337448, 0.31370664587788727, 0.362683783378362,
    0.362683783378362, 0.31370664587788727, 0.22238103445337448, 0.10122853629037626,
  )

  private val GL12_NODES = doubleArrayOf(
    -0.9815606342467192, -0.9041172563704749, -0.7699026741943047, -0.5873179542866175,
    -0.3678314989981802, -0.1252334085114689, 0.1252334085114689, 0.3678314989981802,
    0.5873179542866175, 0.7699026741943047, 0.9041172563704749, 0.9815606342467192,
  )
  private val GL12_WEIGHTS = doubleArrayOf(
    0.04717533638651183, 0.10693932599531843, 0.16007832854334622, 0.20316742672306592,
    0.2334925365383548, 0.24914704581340277, 0.24914704581340277, 0.2334925365383548,
    0.20316742672306592, 0.16007832854334622, 0.10693932599531843, 0.04717533638651183,
  )

  private val GL16_NODES = doubleArrayOf(
    -0.9894009349916499, -0.9445750230732326, -0.8656312023878318, -0.755404408355003,
    -0.6178762444026438, -0.45801677765722737, -0.2816035507792589, -0.09501250983763744,
    0.09501250983763744, 0.2816035507792589, 0.45801677765722737, 0.6178762444026438,
    0.755404408355003, 0.8656312023878318, 0.9445750230732326, 0.9894009349916499,
  )
  private val GL16_WEIGHTS = doubleArrayOf(
    0.027152459411754096, 0.062253523938647894, 0.09515851168249279, 0.12462897125553388,
    0.14959598881657674, 0.16915651939500254, 0.18260341504492358, 0.1894506104550685,
    0.1894506104550685, 0.18260341504492358, 0.16915651939500254, 0.14959598881657674,
    0.12462897125553388, 0.09515851168249279, 0.062253523938647894, 0.027152459411754096,
  )
}
