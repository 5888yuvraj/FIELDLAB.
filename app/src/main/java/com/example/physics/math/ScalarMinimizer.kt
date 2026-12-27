package com.example.physics.math

import java.util.Collections
import java.util.LinkedHashSet
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Available bounded 1D minimization algorithms. */
enum class MinimizerMethod {
  GOLDEN_SECTION,
  BRENT,
}

/** Explains why [ScalarMinimizer] terminated with a solution. */
enum class MinimizerTerminationReason {
  EXACT_POINT_INTERVAL,
  CONVERGED_INTERVAL,
  COLLAPSED_INTERVAL,
}

/** Non-fatal diagnostic warnings emitted by [ScalarMinimizer]. */
enum class MinimizerWarning {
  /** All sampled objective values agreed within [MathTolerances.isApproxEqual]. */
  FLAT_OBJECTIVE,

  /** Returned best point lies on either boundary of the search interval. */
  BOUNDARY_MINIMUM,

  /** Interval collapsed to adjacent binary64 values prior to reaching the configured tolerance. */
  COLLAPSED_AT_PRECISION_FLOOR,
}

/**
 * Non-throwing configuration for [ScalarMinimizer].
 *
 * [xRelTol] defaults to `sqrt(MACHINE_EPSILON_DOUBLE)` (`≈ 1.49e-8`), reflecting the fundamental
 * binary64 curvature floor where smooth functions flatten near a minimum (`f(x* + h) ≈ f(x*) + O(h²)`).
 */
data class ScalarMinimizerConfig(
  val xAbsTol: Double = 1e-12,
  val xRelTol: Double = sqrt(MathTolerances.MACHINE_EPSILON_DOUBLE),
  val maxIterations: Int = 200,
  val maxEvaluations: Int = 300,
  val evaluateEndpoints: Boolean = true,
  val isCancelled: () -> Boolean = { false },
)

/** Evaluated scalar objective point `(x, f(x))`. */
data class MinimizerCandidate(
  val x: Double,
  val fx: Double,
)

/** Immutable diagnostics accompanying a [ScalarMinimizer] solution or failure. */
class MinimizerDiagnostics private constructor(
  val method: MinimizerMethod,
  val iterations: Int,
  val functionEvaluations: Int,
  val parabolicSteps: Int,
  val goldenFallbacks: Int,
  val finalInterval: ScalarInterval,
  val terminationReason: MinimizerTerminationReason?,
  warnings: Set<MinimizerWarning>,
) {
  /** Immutable defensive copy of warnings emitted during optimization. */
  val warnings: Set<MinimizerWarning> = Collections.unmodifiableSet(LinkedHashSet(warnings))

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is MinimizerDiagnostics) return false
    return method == other.method &&
      iterations == other.iterations &&
      functionEvaluations == other.functionEvaluations &&
      parabolicSteps == other.parabolicSteps &&
      goldenFallbacks == other.goldenFallbacks &&
      finalInterval == other.finalInterval &&
      terminationReason == other.terminationReason &&
      warnings == other.warnings
  }

  override fun hashCode(): Int {
    var result = method.hashCode()
    result = 31 * result + iterations
    result = 31 * result + functionEvaluations
    result = 31 * result + parabolicSteps
    result = 31 * result + goldenFallbacks
    result = 31 * result + finalInterval.hashCode()
    result = 31 * result + (terminationReason?.hashCode() ?: 0)
    result = 31 * result + warnings.hashCode()
    return result
  }

  override fun toString(): String =
    "MinimizerDiagnostics(method=$method, iters=$iterations, evals=$functionEvaluations, " +
      "parabolic=$parabolicSteps, golden=$goldenFallbacks, reason=$terminationReason, warnings=$warnings)"

  companion object {
    internal fun create(
      method: MinimizerMethod,
      iterations: Int,
      functionEvaluations: Int,
      parabolicSteps: Int,
      goldenFallbacks: Int,
      finalInterval: ScalarInterval,
      terminationReason: MinimizerTerminationReason?,
      warnings: Set<MinimizerWarning>,
    ): MinimizerDiagnostics = MinimizerDiagnostics(
      method = method,
      iterations = iterations,
      functionEvaluations = functionEvaluations,
      parabolicSteps = parabolicSteps,
      goldenFallbacks = goldenFallbacks,
      finalInterval = finalInterval,
      terminationReason = terminationReason,
      warnings = warnings,
    )
  }
}

/** Successful result payload returned by [ScalarMinimizer]. */
data class MinimizerSolution(
  val candidate: MinimizerCandidate,
  val diagnostics: MinimizerDiagnostics,
)

/** Typed failure taxonomy for [ScalarMinimizer]. */
sealed interface MinimizerFailure {
  data class InvalidInput(val detail: String) : MinimizerFailure

  data class NonFiniteEvaluation(
    val x: Double,
    val value: Double,
    val bestCandidate: MinimizerCandidate?,
    val interval: ScalarInterval,
    val diagnostics: MinimizerDiagnostics,
    val detail: String,
  ) : MinimizerFailure

  data class MaxIterationsExceeded(
    val bestCandidate: MinimizerCandidate?,
    val interval: ScalarInterval,
    val diagnostics: MinimizerDiagnostics,
    val detail: String,
  ) : MinimizerFailure

  data class MaxEvaluationsExceeded(
    val bestCandidate: MinimizerCandidate?,
    val interval: ScalarInterval,
    val diagnostics: MinimizerDiagnostics,
    val detail: String,
  ) : MinimizerFailure

  data class Cancelled(
    val bestCandidate: MinimizerCandidate?,
    val interval: ScalarInterval,
    val diagnostics: MinimizerDiagnostics,
    val detail: String,
  ) : MinimizerFailure
}

/** Result wrapper returned by all [ScalarMinimizer] entry points. */
sealed interface ScalarMinimizerResult<out T> {
  data class Ok<T>(val value: T) : ScalarMinimizerResult<T>
  data class Err(val failure: MinimizerFailure) : ScalarMinimizerResult<Nothing>
}

/**
 * Pure-Kotlin, strictly offline bounded 1D minimization (and thin maximization wrapper).
 *
 * **Unimodality assumption:** Both [brent] and [goldenSection] guarantee convergence to the unique
 * minimum only when [f] is unimodal on `[a, b]`. On multimodal functions they converge
 * deterministically to a local minimum (or boundary point if lower), not necessarily the global
 * minimum.
 *
 * Reuses [ShootingBvpSolver.safeMidpoint], [ScalarRootFinder] interval helpers, and
 * [MathTolerances]. Non-finite callback returns produce [MinimizerFailure.NonFiniteEvaluation];
 * caller-thrown exceptions propagate untouched.
 */
object ScalarMinimizer {
  /** Exact golden-section complement `(3 - sqrt(5)) / 2 ≈ 0.3819660112501051`. */
  private val GOLDEN_COMPLEMENT: Double = 0.5 * (3.0 - sqrt(5.0))

  /** Preferred general-purpose bounded 1D minimizer (parabolic interpolation + golden fallback). */
  fun brent(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    config: ScalarMinimizerConfig = ScalarMinimizerConfig(),
  ): ScalarMinimizerResult<MinimizerSolution> {
    val validated = validateInputs(MinimizerMethod.BRENT, a, b, config)
    val st = when (validated) {
      is ValidationOutcome.Err -> return ScalarMinimizerResult.Err(validated.failure)
      is ValidationOutcome.Ok -> validated.state
    }
    if (st.lo == st.hi) {
      checkCancel(st, config)?.let { return ScalarMinimizerResult.Err(it) }
      val fx = evalF(f, st.lo, st) ?: return ScalarMinimizerResult.Err(st.lastFailure!!)
      return okSolution(st, MinimizerCandidate(st.lo, fx), MinimizerTerminationReason.EXACT_POINT_INTERVAL)
    }

    var x = safeConvexPoint(st.lo, st.hi, GOLDEN_COMPLEMENT)
    if (x == st.lo || x == st.hi) {
      return finishWithOptionalEndpoints(f, st, config, MinimizerTerminationReason.COLLAPSED_INTERVAL)
    }
    checkCancelOrEvalBudget(st, config)?.let { return ScalarMinimizerResult.Err(it) }
    var fx = evalF(f, x, st) ?: return ScalarMinimizerResult.Err(st.lastFailure!!)
    var w = x
    var fw = fx
    var v = x
    var fv = fx
    var d = 0.0
    var e = 0.0

    while (true) {
      val xm = ShootingBvpSolver.safeMidpoint(st.a, st.b)
      val tol1 = config.xAbsTol + config.xRelTol * abs(x)
      val effTol1 = if (tol1.isFinite() && tol1 > 0.0) tol1 else max(config.xAbsTol, 0.0)
      val maxDistToEnd = max(safeHalfDist(st.a, x), safeHalfDist(x, st.b)) * 2.0
      if (maxDistToEnd <= 2.0 * effTol1) {
        return finishWithOptionalEndpoints(f, st, config, MinimizerTerminationReason.CONVERGED_INTERVAL)
      }

      val checkLeft = ShootingBvpSolver.safeMidpoint(st.a, x)
      val checkRight = ShootingBvpSolver.safeMidpoint(x, st.b)
      if ((checkLeft == st.a || checkLeft == x) && (checkRight == x || checkRight == st.b)) {
        st.warnings.add(MinimizerWarning.COLLAPSED_AT_PRECISION_FLOOR)
        return finishWithOptionalEndpoints(f, st, config, MinimizerTerminationReason.COLLAPSED_INTERVAL)
      }

      checkBudgetOrCancel(st, config)?.let { return ScalarMinimizerResult.Err(it) }
      st.iterations++

      var u: Double? = null
      if (abs(e) > effTol1) {
        val xw = x - w
        val xv = x - v
        val fxv = fx - fv
        val fxw = fx - fw
        if (xw.isFinite() && xv.isFinite() && fxv.isFinite() && fxw.isFinite()) {
          val r = xw * fxv
          val q = xv * fxw
          val p = xv * q - xw * r
          val q2 = 2.0 * (q - r)
          if (r.isFinite() && q.isFinite() && p.isFinite() && q2.isFinite() && q2 != 0.0) {
            val step = -p / q2
            val cand = x + step
            if (step.isFinite() && cand.isFinite() && abs(step) < 0.5 * abs(e) && cand > st.a && cand < st.b && cand != x) {
              u = MathTolerances.canonicalizeZero(cand)
              e = d
              d = step
              st.parabolicSteps++
            }
          }
        }
      }

      if (u == null) {
        val useRight = x < xm
        val next = if (useRight) {
          e = safeSignedDiff(st.b, x)
          safeConvexPoint(x, st.b, GOLDEN_COMPLEMENT)
        } else {
          e = safeSignedDiff(st.a, x)
          safeConvexPoint(x, st.a, GOLDEN_COMPLEMENT)
        }
        if (next <= st.a || next >= st.b || next == x) {
          st.warnings.add(MinimizerWarning.COLLAPSED_AT_PRECISION_FLOOR)
          return finishWithOptionalEndpoints(f, st, config, MinimizerTerminationReason.COLLAPSED_INTERVAL)
        }
        d = if (e.isFinite()) GOLDEN_COMPLEMENT * e else safeSignedDiff(next, x)
        u = next
        st.goldenFallbacks++
      }

      val fu = evalF(f, u, st) ?: return ScalarMinimizerResult.Err(st.lastFailure!!)
      if (fu <= fx) {
        if (u >= x) st.a = x else st.b = x
        v = w
        fv = fw
        w = x
        fw = fx
        x = u
        fx = fu
      } else {
        if (u < x) st.a = u else st.b = u
        if (fu <= fw || w == x) {
          v = w
          fv = fw
          w = u
          fw = fu
        } else if (fu <= fv || v == x || v == w) {
          v = u
          fv = fu
        }
      }
    }
  }

  /**
   * Guaranteed-contraction golden-section search performing strictly one new objective evaluation
   * per iteration after initialization.
   */
  fun goldenSection(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    config: ScalarMinimizerConfig = ScalarMinimizerConfig(),
  ): ScalarMinimizerResult<MinimizerSolution> {
    val validated = validateInputs(MinimizerMethod.GOLDEN_SECTION, a, b, config)
    val st = when (validated) {
      is ValidationOutcome.Err -> return ScalarMinimizerResult.Err(validated.failure)
      is ValidationOutcome.Ok -> validated.state
    }
    if (st.lo == st.hi) {
      checkCancel(st, config)?.let { return ScalarMinimizerResult.Err(it) }
      val fx = evalF(f, st.lo, st) ?: return ScalarMinimizerResult.Err(st.lastFailure!!)
      return okSolution(st, MinimizerCandidate(st.lo, fx), MinimizerTerminationReason.EXACT_POINT_INTERVAL)
    }

    var c = safeConvexPoint(st.lo, st.hi, GOLDEN_COMPLEMENT)
    var d = safeConvexPoint(st.hi, st.lo, GOLDEN_COMPLEMENT)
    if (c <= st.lo || d >= st.hi || c >= d) {
      return finishWithOptionalEndpoints(f, st, config, MinimizerTerminationReason.COLLAPSED_INTERVAL)
    }
    checkCancelOrEvalBudget(st, config)?.let { return ScalarMinimizerResult.Err(it) }
    var fc = evalF(f, c, st) ?: return ScalarMinimizerResult.Err(st.lastFailure!!)
    checkCancelOrEvalBudget(st, config)?.let { return ScalarMinimizerResult.Err(it) }
    var fd = evalF(f, d, st) ?: return ScalarMinimizerResult.Err(st.lastFailure!!)

    while (true) {
      val halfWidth = ScalarRootFinder.safeHalfWidth(st.a, st.b)
      val scale = max(abs(st.a), abs(st.b))
      if (ScalarRootFinder.isWithinIntervalTol(halfWidth, config.xAbsTol, config.xRelTol, scale)) {
        return finishWithOptionalEndpoints(f, st, config, MinimizerTerminationReason.CONVERGED_INTERVAL)
      }
      if (c <= st.a || d >= st.b || c >= d) {
        st.warnings.add(MinimizerWarning.COLLAPSED_AT_PRECISION_FLOOR)
        return finishWithOptionalEndpoints(f, st, config, MinimizerTerminationReason.COLLAPSED_INTERVAL)
      }

      checkBudgetOrCancel(st, config)?.let { return ScalarMinimizerResult.Err(it) }
      st.iterations++
      st.goldenFallbacks++

      if (fc <= fd) {
        st.b = d
        d = c
        fd = fc
        val nextC = safeConvexPoint(st.a, st.b, GOLDEN_COMPLEMENT)
        if (nextC <= st.a || nextC >= d) {
          st.warnings.add(MinimizerWarning.COLLAPSED_AT_PRECISION_FLOOR)
          return finishWithOptionalEndpoints(f, st, config, MinimizerTerminationReason.COLLAPSED_INTERVAL)
        }
        c = nextC
        fc = evalF(f, c, st) ?: return ScalarMinimizerResult.Err(st.lastFailure!!)
      } else {
        st.a = c
        c = d
        fc = fd
        val nextD = safeConvexPoint(st.b, st.a, GOLDEN_COMPLEMENT)
        if (nextD <= c || nextD >= st.b) {
          st.warnings.add(MinimizerWarning.COLLAPSED_AT_PRECISION_FLOOR)
          return finishWithOptionalEndpoints(f, st, config, MinimizerTerminationReason.COLLAPSED_INTERVAL)
        }
        d = nextD
        fd = evalF(f, d, st) ?: return ScalarMinimizerResult.Err(st.lastFailure!!)
      }
    }
  }

  /**
   * Thin sign-transformed maximization wrapper minimizing `-f(x)` on `[a, b]` and negating the
   * resulting objective value back to the original sign.
   */
  fun maximize(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    config: ScalarMinimizerConfig = ScalarMinimizerConfig(),
    method: MinimizerMethod = MinimizerMethod.BRENT,
  ): ScalarMinimizerResult<MinimizerSolution> {
    val negated: (Double) -> Double = { x -> -f(x) }
    val raw = when (method) {
      MinimizerMethod.BRENT -> brent(negated, a, b, config)
      MinimizerMethod.GOLDEN_SECTION -> goldenSection(negated, a, b, config)
    }
    return when (raw) {
      is ScalarMinimizerResult.Ok -> ScalarMinimizerResult.Ok(
        raw.value.copy(candidate = negateCandidate(raw.value.candidate)),
      )
      is ScalarMinimizerResult.Err -> ScalarMinimizerResult.Err(negateFailure(raw.failure))
    }
  }

  private fun finishWithOptionalEndpoints(
    f: (Double) -> Double,
    st: MinimizerState,
    config: ScalarMinimizerConfig,
    reason: MinimizerTerminationReason,
  ): ScalarMinimizerResult<MinimizerSolution> {
    if (config.evaluateEndpoints) {
      checkCancelOrEvalBudget(st, config)?.let { return ScalarMinimizerResult.Err(it) }
      evalF(f, st.lo, st) ?: return ScalarMinimizerResult.Err(st.lastFailure!!)
      if (st.hi != st.lo) {
        checkCancelOrEvalBudget(st, config)?.let { return ScalarMinimizerResult.Err(it) }
        evalF(f, st.hi, st) ?: return ScalarMinimizerResult.Err(st.lastFailure!!)
      }
    }
    val best = st.best
      ?: MinimizerCandidate(ShootingBvpSolver.safeMidpoint(st.lo, st.hi), Double.NaN).also {
        return ScalarMinimizerResult.Err(
          MinimizerFailure.NonFiniteEvaluation(
            x = it.x,
            value = Double.NaN,
            bestCandidate = null,
            interval = st.intervalSnapshot(),
            diagnostics = st.diagnostics(null),
            detail = "No finite objective evaluations completed on [${st.lo}, ${st.hi}]",
          ),
        )
      }
    if (best.x == st.lo || best.x == st.hi) {
      st.warnings.add(MinimizerWarning.BOUNDARY_MINIMUM)
    }
    if (st.evalCountFinite >= 2 && MathTolerances.isApproxEqual(st.minFx, st.maxFx)) {
      st.warnings.add(MinimizerWarning.FLAT_OBJECTIVE)
    }
    return okSolution(st, best, reason)
  }

  private fun okSolution(
    st: MinimizerState,
    candidate: MinimizerCandidate,
    reason: MinimizerTerminationReason,
  ): ScalarMinimizerResult<MinimizerSolution> = ScalarMinimizerResult.Ok(
    MinimizerSolution(
      candidate = MinimizerCandidate(
        MathTolerances.canonicalizeZero(candidate.x),
        MathTolerances.canonicalizeZero(candidate.fx),
      ),
      diagnostics = st.diagnostics(reason),
    ),
  )

  private fun evalF(f: (Double) -> Double, x: Double, st: MinimizerState): Double? {
    st.functionEvaluations++
    val fx = f(x)
    if (!fx.isFinite()) {
      st.lastFailure = MinimizerFailure.NonFiniteEvaluation(
        x = x,
        value = fx,
        bestCandidate = st.best,
        interval = st.intervalSnapshot(),
        diagnostics = st.diagnostics(null),
        detail = "Non-finite f($x) = $fx",
      )
      return null
    }
    val clean = MathTolerances.canonicalizeZero(fx)
    val cleanX = MathTolerances.canonicalizeZero(x)
    if (st.evalCountFinite == 0) {
      st.minFx = clean
      st.maxFx = clean
    } else {
      if (clean < st.minFx) st.minFx = clean
      if (clean > st.maxFx) st.maxFx = clean
    }
    st.evalCountFinite++
    val cur = st.best
    if (cur == null || clean < cur.fx || (clean == cur.fx && cleanX < cur.x)) {
      st.best = MinimizerCandidate(cleanX, clean)
    }
    return clean
  }

  private fun checkCancel(st: MinimizerState, config: ScalarMinimizerConfig): MinimizerFailure? =
    if (config.isCancelled()) {
      MinimizerFailure.Cancelled(
        bestCandidate = st.best,
        interval = st.intervalSnapshot(),
        diagnostics = st.diagnostics(null),
        detail = "Minimization cancelled before iteration ${st.iterations + 1}",
      )
    } else {
      null
    }

  private fun checkCancelOrEvalBudget(st: MinimizerState, config: ScalarMinimizerConfig): MinimizerFailure? {
    checkCancel(st, config)?.let { return it }
    if (st.functionEvaluations >= config.maxEvaluations) {
      return MinimizerFailure.MaxEvaluationsExceeded(
        bestCandidate = st.best,
        interval = st.intervalSnapshot(),
        diagnostics = st.diagnostics(null),
        detail = "Reached maxEvaluations (${config.maxEvaluations})",
      )
    }
    return null
  }

  private fun checkBudgetOrCancel(st: MinimizerState, config: ScalarMinimizerConfig): MinimizerFailure? {
    checkCancelOrEvalBudget(st, config)?.let { return it }
    if (st.iterations >= config.maxIterations) {
      return MinimizerFailure.MaxIterationsExceeded(
        bestCandidate = st.best,
        interval = st.intervalSnapshot(),
        diagnostics = st.diagnostics(null),
        detail = "Reached maxIterations (${config.maxIterations})",
      )
    }
    return null
  }

  private fun validateInputs(
    method: MinimizerMethod,
    a: Double,
    b: Double,
    config: ScalarMinimizerConfig,
  ): ValidationOutcome {
    if (!config.xAbsTol.isFinite() || config.xAbsTol < 0.0) {
      return ValidationOutcome.Err(MinimizerFailure.InvalidInput("xAbsTol must be finite and >= 0, got ${config.xAbsTol}"))
    }
    if (!config.xRelTol.isFinite() || config.xRelTol < 0.0) {
      return ValidationOutcome.Err(MinimizerFailure.InvalidInput("xRelTol must be finite and >= 0, got ${config.xRelTol}"))
    }
    if (config.xAbsTol == 0.0 && config.xRelTol == 0.0) {
      return ValidationOutcome.Err(MinimizerFailure.InvalidInput("At least one of xAbsTol or xRelTol must be > 0"))
    }
    if (config.maxIterations < 1) {
      return ValidationOutcome.Err(MinimizerFailure.InvalidInput("maxIterations must be >= 1, got ${config.maxIterations}"))
    }
    if (config.maxEvaluations < 1) {
      return ValidationOutcome.Err(MinimizerFailure.InvalidInput("maxEvaluations must be >= 1, got ${config.maxEvaluations}"))
    }
    if (!a.isFinite() || !b.isFinite()) {
      return ValidationOutcome.Err(MinimizerFailure.InvalidInput("Interval endpoints must be finite: a=$a, b=$b"))
    }
    val lo = MathTolerances.canonicalizeZero(min(a, b))
    val hi = MathTolerances.canonicalizeZero(max(a, b))
    return ValidationOutcome.Ok(MinimizerState(method, lo, hi))
  }

  /** Overflow-safe convex combination `lo + fraction * (hi - lo)` supporting extreme finite bounds. */
  private fun safeConvexPoint(lo: Double, hi: Double, fraction: Double): Double {
    val diff = hi - lo
    val p = if (diff.isFinite()) {
      lo + fraction * diff
    } else {
      (1.0 - fraction) * lo + fraction * hi
    }
    return MathTolerances.canonicalizeZero(p)
  }

  private fun safeHalfDist(lo: Double, hi: Double): Double {
    val diff = hi - lo
    return if (diff.isFinite()) 0.5 * diff else (0.5 * hi - 0.5 * lo)
  }

  private fun safeSignedDiff(b: Double, a: Double): Double {
    val diff = b - a
    return if (diff.isFinite()) diff else Double.POSITIVE_INFINITY
  }

  private fun negateCandidate(c: MinimizerCandidate): MinimizerCandidate =
    MinimizerCandidate(c.x, MathTolerances.canonicalizeZero(-c.fx))

  private fun negateFailure(f: MinimizerFailure): MinimizerFailure = when (f) {
    is MinimizerFailure.InvalidInput -> f
    is MinimizerFailure.NonFiniteEvaluation -> f.copy(
      value = -f.value,
      bestCandidate = f.bestCandidate?.let(::negateCandidate),
    )
    is MinimizerFailure.MaxIterationsExceeded -> f.copy(
      bestCandidate = f.bestCandidate?.let(::negateCandidate),
    )
    is MinimizerFailure.MaxEvaluationsExceeded -> f.copy(
      bestCandidate = f.bestCandidate?.let(::negateCandidate),
    )
    is MinimizerFailure.Cancelled -> f.copy(
      bestCandidate = f.bestCandidate?.let(::negateCandidate),
    )
  }

  private sealed interface ValidationOutcome {
    data class Ok(val state: MinimizerState) : ValidationOutcome
    data class Err(val failure: MinimizerFailure) : ValidationOutcome
  }

  private class MinimizerState(
    val method: MinimizerMethod,
    val lo: Double,
    val hi: Double,
  ) {
    var a: Double = lo
    var b: Double = hi
    var iterations: Int = 0
    var functionEvaluations: Int = 0
    var parabolicSteps: Int = 0
    var goldenFallbacks: Int = 0
    var evalCountFinite: Int = 0
    var minFx: Double = 0.0
    var maxFx: Double = 0.0
    var best: MinimizerCandidate? = null
    var lastFailure: MinimizerFailure? = null
    val warnings: LinkedHashSet<MinimizerWarning> = LinkedHashSet()

    fun intervalSnapshot(): ScalarInterval = ScalarInterval(a, b)

    fun diagnostics(reason: MinimizerTerminationReason?): MinimizerDiagnostics = MinimizerDiagnostics.create(
      method = method,
      iterations = iterations,
      functionEvaluations = functionEvaluations,
      parabolicSteps = parabolicSteps,
      goldenFallbacks = goldenFallbacks,
      finalInterval = intervalSnapshot(),
      terminationReason = reason,
      warnings = warnings,
    )
  }
}
