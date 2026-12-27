package com.example.physics.math

import java.util.Collections
import java.util.LinkedHashSet
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Immutable closed scalar interval `[low, high]`. */
data class ScalarInterval(
  val low: Double,
  val high: Double,
)

/** Available bracketed scalar root-finding algorithms. */
enum class RootMethod {
  BISECT,
  BRENT,
  SAFEGUARDED_NEWTON,
  SAFEGUARDED_SECANT,
}

/** Explains why [ScalarRootFinder] terminated with a solution. */
enum class RootTerminationReason {
  EXACT_ENDPOINT_ROOT,
  EXACT_INTERIOR_ROOT,
  CONVERGED_INTERVAL,
  CONVERGED_RESIDUAL,
}

/** Non-fatal diagnostic warnings emitted by [ScalarRootFinder]. */
enum class RootWarning {
  /** Interval tolerance was met while `|f(x)|` remained non-trivial relative to the initial bracket. */
  LARGE_RESIDUAL_AT_CONVERGENCE,

  /**
   * Heuristic indicator that the bracket shrank sharply without proportional residual reduction
   * (consistent with a jump discontinuity or pole; **not** a proof of discontinuity).
   */
  DISCONTINUITY_SUSPECTED,

  /** Bracket collapsed to adjacent binary64 values inside the configured interval tolerance. */
  BRACKET_COLLAPSED_AT_TOLERANCE,
}

/**
 * Non-throwing configuration for [ScalarRootFinder].
 *
 * Defaults set [residualAbsTol] and [residualRelTol] to `0.0` (exact zero only, unless opted in)
 * so flat or multiple roots do not terminate prematurely far from `x*` due to tiny function values.
 */
data class ScalarRootConfig(
  val xAbsTol: Double = 1e-12,
  val xRelTol: Double = 4.0 * MathTolerances.MACHINE_EPSILON_DOUBLE,
  val residualAbsTol: Double = 0.0,
  val residualRelTol: Double = 0.0,
  val maxIterations: Int = 100,
  val maxEvaluations: Int = 200,
  val isCancelled: () -> Boolean = { false },
)

/** Evaluated scalar point `(x, f(x))`. */
data class RootCandidate(
  val x: Double,
  val fx: Double,
)

/** Immutable diagnostics accompanying a [ScalarRootFinder] solution or failure. */
class RootDiagnostics private constructor(
  val method: RootMethod,
  val iterations: Int,
  val functionEvaluations: Int,
  val derivativeEvaluations: Int,
  val bisectionFallbacks: Int,
  val finalBracket: ScalarInterval?,
  val terminationReason: RootTerminationReason?,
  warnings: Set<RootWarning>,
) {
  /** Immutable defensive copy of warnings emitted during the solve. */
  val warnings: Set<RootWarning> = Collections.unmodifiableSet(LinkedHashSet(warnings))

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is RootDiagnostics) return false
    return method == other.method &&
      iterations == other.iterations &&
      functionEvaluations == other.functionEvaluations &&
      derivativeEvaluations == other.derivativeEvaluations &&
      bisectionFallbacks == other.bisectionFallbacks &&
      finalBracket == other.finalBracket &&
      terminationReason == other.terminationReason &&
      warnings == other.warnings
  }

  override fun hashCode(): Int {
    var result = method.hashCode()
    result = 31 * result + iterations
    result = 31 * result + functionEvaluations
    result = 31 * result + derivativeEvaluations
    result = 31 * result + bisectionFallbacks
    result = 31 * result + (finalBracket?.hashCode() ?: 0)
    result = 31 * result + (terminationReason?.hashCode() ?: 0)
    result = 31 * result + warnings.hashCode()
    return result
  }

  override fun toString(): String =
    "RootDiagnostics(method=$method, iters=$iterations, fEvals=$functionEvaluations, " +
      "dfEvals=$derivativeEvaluations, fallbacks=$bisectionFallbacks, " +
      "reason=$terminationReason, warnings=$warnings)"

  companion object {
    internal fun create(
      method: RootMethod,
      iterations: Int,
      functionEvaluations: Int,
      derivativeEvaluations: Int,
      bisectionFallbacks: Int,
      finalBracket: ScalarInterval?,
      terminationReason: RootTerminationReason?,
      warnings: Set<RootWarning>,
    ): RootDiagnostics = RootDiagnostics(
      method = method,
      iterations = iterations,
      functionEvaluations = functionEvaluations,
      derivativeEvaluations = derivativeEvaluations,
      bisectionFallbacks = bisectionFallbacks,
      finalBracket = finalBracket,
      terminationReason = terminationReason,
      warnings = warnings,
    )
  }
}

/** Successful result payload returned by [ScalarRootFinder]. */
data class RootSolution(
  val candidate: RootCandidate,
  val diagnostics: RootDiagnostics,
)

/** Typed failure taxonomy for [ScalarRootFinder]. */
sealed interface RootFailure {
  data class InvalidInput(val detail: String) : RootFailure

  data class InvalidBracket(
    val interval: ScalarInterval,
    val fLow: Double?,
    val fHigh: Double?,
    val diagnostics: RootDiagnostics,
    val detail: String,
  ) : RootFailure

  data class NonFiniteEvaluation(
    val x: Double,
    val value: Double,
    val isDerivative: Boolean,
    val bestCandidate: RootCandidate?,
    val bracket: ScalarInterval?,
    val diagnostics: RootDiagnostics,
    val detail: String,
  ) : RootFailure

  data class BracketCollapsed(
    val bestCandidate: RootCandidate,
    val bracket: ScalarInterval,
    val diagnostics: RootDiagnostics,
    val detail: String,
  ) : RootFailure

  data class MaxIterationsExceeded(
    val bestCandidate: RootCandidate?,
    val bracket: ScalarInterval?,
    val diagnostics: RootDiagnostics,
    val detail: String,
  ) : RootFailure

  data class MaxEvaluationsExceeded(
    val bestCandidate: RootCandidate?,
    val bracket: ScalarInterval?,
    val diagnostics: RootDiagnostics,
    val detail: String,
  ) : RootFailure

  data class Cancelled(
    val bestCandidate: RootCandidate?,
    val bracket: ScalarInterval?,
    val diagnostics: RootDiagnostics,
    val detail: String,
  ) : RootFailure
}

/** Result wrapper returned by all [ScalarRootFinder] entry points. */
sealed interface ScalarRootResult<out T> {
  data class Ok<T>(val value: T) : ScalarRootResult<T>
  data class Err(val failure: RootFailure) : ScalarRootResult<Nothing>
}

/**
 * Pure-Kotlin, strictly offline bracketed scalar root finders for `f(x) = 0`.
 *
 * Contracts:
 * - Reuses [ShootingBvpSolver.safeMidpoint] and [MathTolerances] without duplicating shared logic.
 * - Unordered finite endpoints `(a, b)` are normalized to `[min(a, b), max(a, b)]`.
 * - Both endpoints are evaluated before sign checking; exact zeros return immediately, otherwise
 *   strict opposite signs are verified without multiplying function values.
 * - Every accepted step remains strictly inside the current sign-changing bracket.
 * - Non-finite callback return values produce [RootFailure.NonFiniteEvaluation]; caller-thrown
 *   exceptions propagate untouched (matching [Quadrature]).
 * - Evaluates `f(x)` at most once per distinct trial point with zero hidden retries.
 * - Interval convergence never claims `f(x*) == 0` unless an exact or residual criterion matched.
 */
object ScalarRootFinder {

  /** Preferred general-purpose bracketed solver using Brent–Dekker (IQI / secant / bisection). */
  fun brent(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    config: ScalarRootConfig = ScalarRootConfig(),
  ): ScalarRootResult<RootSolution> {
    val ctx = initializeBracket(RootMethod.BRENT, f, a, b, config)
    return when (ctx) {
      is InitOutcome.Done -> ctx.result
      is InitOutcome.Ready -> runBrent(f, ctx.state, config)
    }
  }

  /** Guaranteed-monotone bracketed bisection solver using [ShootingBvpSolver.safeMidpoint]. */
  fun bisect(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    config: ScalarRootConfig = ScalarRootConfig(),
  ): ScalarRootResult<RootSolution> {
    val ctx = initializeBracket(RootMethod.BISECT, f, a, b, config)
    return when (ctx) {
      is InitOutcome.Done -> ctx.result
      is InitOutcome.Ready -> runBisect(f, ctx.state, config)
    }
  }

  /**
   * Bracketed safeguarded Newton–Raphson solver (`rtsafe`-style). Evaluates [df] only at accepted
   * iterates and falls back to bisection whenever the Newton step is non-finite, exits the bracket,
   * or fails the step-shrink guard.
   */
  fun safeguardedNewton(
    f: (Double) -> Double,
    df: (Double) -> Double,
    a: Double,
    b: Double,
    config: ScalarRootConfig = ScalarRootConfig(),
    initialGuess: Double? = null,
  ): ScalarRootResult<RootSolution> {
    if (initialGuess != null) {
      if (!initialGuess.isFinite()) {
        return ScalarRootResult.Err(RootFailure.InvalidInput("initialGuess must be finite, got $initialGuess"))
      }
      if (a.isFinite() && b.isFinite()) {
        val lo = min(a, b)
        val hi = max(a, b)
        if (initialGuess < lo || initialGuess > hi) {
          return ScalarRootResult.Err(
            RootFailure.InvalidInput(
              "initialGuess ($initialGuess) must lie within bracket [$lo, $hi]",
            ),
          )
        }
      }
    }
    val ctx = initializeBracket(RootMethod.SAFEGUARDED_NEWTON, f, a, b, config)
    val state = when (ctx) {
      is InitOutcome.Done -> return ctx.result
      is InitOutcome.Ready -> ctx.state
    }
    return runSafeguardedNewton(f, df, state, config, initialGuess)
  }

  /** Bracketed safeguarded secant solver with bisection fallback on slow shrink or invalid steps. */
  fun safeguardedSecant(
    f: (Double) -> Double,
    a: Double,
    b: Double,
    config: ScalarRootConfig = ScalarRootConfig(),
  ): ScalarRootResult<RootSolution> {
    val ctx = initializeBracket(RootMethod.SAFEGUARDED_SECANT, f, a, b, config)
    return when (ctx) {
      is InitOutcome.Done -> ctx.result
      is InitOutcome.Ready -> runSafeguardedSecant(f, ctx.state, config)
    }
  }

  private fun runBisect(
    f: (Double) -> Double,
    st: SolverState,
    config: ScalarRootConfig,
  ): ScalarRootResult<RootSolution> {
    val resTol = effectiveResidualTol(config, st.initialResidualScale)
    while (true) {
      val halfWidth = safeHalfWidth(st.lo, st.hi)
      val scale = max(abs(st.lo), abs(st.hi))
      val best = st.best!!
      if (best.fx == 0.0) {
        return okSolution(st, best, RootTerminationReason.EXACT_INTERIOR_ROOT)
      }
      if (resTol > 0.0 && abs(best.fx) <= resTol) {
        return okSolution(st, best, RootTerminationReason.CONVERGED_RESIDUAL)
      }
      if (isWithinIntervalTol(halfWidth, config.xAbsTol, config.xRelTol, scale)) {
        addIntervalWarnings(st, best, resTol, collapsed = false)
        return okSolution(st, best, RootTerminationReason.CONVERGED_INTERVAL)
      }

      val mid = ShootingBvpSolver.safeMidpoint(st.lo, st.hi)
      if (mid == st.lo || mid == st.hi) {
        return handleBracketCollapse(st, config, scale)
      }

      checkBudgetOrCancel(st, config)?.let { return ScalarRootResult.Err(it) }
      st.iterations++
      val fm = evaluateF(f, mid, st) ?: return ScalarRootResult.Err(st.lastFailure!!)
      if (fm == 0.0) {
        return okSolution(st, RootCandidate(mid, 0.0), RootTerminationReason.EXACT_INTERIOR_ROOT)
      }
      if (hasOppositeSign(st.flo, fm)) {
        st.hi = mid
        st.fhi = fm
      } else {
        st.lo = mid
        st.flo = fm
      }
    }
  }

  private fun runBrent(
    f: (Double) -> Double,
    st: SolverState,
    config: ScalarRootConfig,
  ): ScalarRootResult<RootSolution> {
    val resTol = effectiveResidualTol(config, st.initialResidualScale)
    // b = current best endpoint, c = contrapoint (opposite sign), a = previous b.
    var b: Double
    var fb: Double
    var c: Double
    var fc: Double
    if (abs(st.flo) <= abs(st.fhi)) {
      b = st.lo
      fb = st.flo
      c = st.hi
      fc = st.fhi
    } else {
      b = st.hi
      fb = st.fhi
      c = st.lo
      fc = st.flo
    }
    var a = c
    var fa = fc
    var d = safeAbsDiff(c, b)
    var e = d

    while (true) {
      if (abs(fc) < abs(fb)) {
        a = b
        fa = fb
        b = c
        fb = fc
        c = a
        fc = fa
      }
      st.lo = min(b, c)
      st.hi = max(b, c)
      st.flo = if (b <= c) fb else fc
      st.fhi = if (b <= c) fc else fb

      val halfWidth = safeHalfWidth(st.lo, st.hi)
      val scale = max(abs(st.lo), abs(st.hi))
      val currentBest = RootCandidate(b, fb)
      if (fb == 0.0) {
        return okSolution(st, currentBest, RootTerminationReason.EXACT_INTERIOR_ROOT)
      }
      if (resTol > 0.0 && abs(fb) <= resTol) {
        return okSolution(st, currentBest, RootTerminationReason.CONVERGED_RESIDUAL)
      }
      if (isWithinIntervalTol(halfWidth, config.xAbsTol, config.xRelTol, scale)) {
        addIntervalWarnings(st, currentBest, resTol, collapsed = false)
        return okSolution(st, currentBest, RootTerminationReason.CONVERGED_INTERVAL)
      }

      val mid = ShootingBvpSolver.safeMidpoint(st.lo, st.hi)
      if (mid == st.lo || mid == st.hi) {
        return handleBracketCollapse(st, config, scale)
      }

      checkBudgetOrCancel(st, config)?.let { return ScalarRootResult.Err(it) }
      st.iterations++

      val xm = safeSignedHalfDiff(c, b)
      val stepTol = max(config.xAbsTol, config.xRelTol * max(abs(b), abs(c)))
      var nextX: Double? = null

      if (e.isFinite() && abs(e) >= stepTol && abs(fa) > abs(fb) && fa != 0.0 && fc != 0.0) {
        val s = fb / fa
        val p: Double
        val q: Double
        if (a == c) {
          p = 2.0 * xm * s
          q = 1.0 - s
        } else {
          val qRatio = fa / fc
          val rRatio = fb / fc
          val ba = b - a
          if (ba.isFinite()) {
            p = s * (2.0 * xm * qRatio * (qRatio - rRatio) - ba * (rRatio - 1.0))
            q = (qRatio - 1.0) * (rRatio - 1.0) * (s - 1.0)
          } else {
            p = Double.NaN
            q = Double.NaN
          }
        }
        if (p.isFinite() && q.isFinite() && q != 0.0) {
          val step = -p / q
          val cand = b + step
          val stepAbs = abs(step)
          val sameDir = (step > 0.0 && xm > 0.0) || (step < 0.0 && xm < 0.0)
          val accept = step.isFinite() &&
            cand.isFinite() &&
            sameDir &&
            cand > st.lo &&
            cand < st.hi &&
            cand != b &&
            cand != c &&
            stepAbs < 1.5 * abs(xm) &&
            stepAbs < 0.5 * abs(e)
          if (accept) {
            nextX = MathTolerances.canonicalizeZero(cand)
          }
        }
      }

      val trialX: Double
      val usedBisection: Boolean
      if (nextX != null) {
        trialX = nextX
        usedBisection = false
      } else {
        trialX = mid
        usedBisection = true
        st.bisectionFallbacks++
      }

      val prevB = b
      val prevFb = fb
      val ft = evaluateF(f, trialX, st) ?: return ScalarRootResult.Err(st.lastFailure!!)
      a = prevB
      fa = prevFb
      b = trialX
      fb = ft
      if (!hasOppositeSign(fb, fc)) {
        c = a
        fc = fa
      }
      val newDist = safeAbsDiff(b, a)
      if (usedBisection) {
        d = halfWidth
        e = halfWidth
      } else {
        e = d
        d = newDist
      }
    }
  }

  private fun runSafeguardedNewton(
    f: (Double) -> Double,
    df: (Double) -> Double,
    st: SolverState,
    config: ScalarRootConfig,
    initialGuess: Double?,
  ): ScalarRootResult<RootSolution> {
    val resTol = effectiveResidualTol(config, st.initialResidualScale)
    var x: Double
    var fx: Double
    if (initialGuess != null && initialGuess > st.lo && initialGuess < st.hi) {
      checkBudgetOrCancel(st, config)?.let { return ScalarRootResult.Err(it) }
      val fg = evaluateF(f, initialGuess, st) ?: return ScalarRootResult.Err(st.lastFailure!!)
      x = initialGuess
      fx = fg
      if (fg == 0.0) {
        return okSolution(st, RootCandidate(x, 0.0), RootTerminationReason.EXACT_INTERIOR_ROOT)
      }
      if (hasOppositeSign(st.flo, fg)) {
        st.hi = x
        st.fhi = fg
      } else {
        st.lo = x
        st.flo = fg
      }
    } else if (initialGuess == st.lo) {
      x = st.lo
      fx = st.flo
    } else if (initialGuess == st.hi) {
      x = st.hi
      fx = st.fhi
    } else if (abs(st.flo) <= abs(st.fhi)) {
      x = st.lo
      fx = st.flo
    } else {
      x = st.hi
      fx = st.fhi
    }

    var dxOld = safeAbsDiff(st.hi, st.lo)
    while (true) {
      val halfWidth = safeHalfWidth(st.lo, st.hi)
      val scale = max(abs(st.lo), abs(st.hi))
      val current = RootCandidate(x, fx)
      if (fx == 0.0) {
        return okSolution(st, current, RootTerminationReason.EXACT_INTERIOR_ROOT)
      }
      if (resTol > 0.0 && abs(fx) <= resTol) {
        return okSolution(st, current, RootTerminationReason.CONVERGED_RESIDUAL)
      }
      if (isWithinIntervalTol(halfWidth, config.xAbsTol, config.xRelTol, scale)) {
        addIntervalWarnings(st, current, resTol, collapsed = false)
        return okSolution(st, current, RootTerminationReason.CONVERGED_INTERVAL)
      }

      val mid = ShootingBvpSolver.safeMidpoint(st.lo, st.hi)
      if (mid == st.lo || mid == st.hi) {
        return handleBracketCollapse(st, config, scale)
      }

      checkBudgetOrCancel(st, config)?.let { return ScalarRootResult.Err(it) }
      st.iterations++

      val dfx = evaluateDf(df, x, st) ?: return ScalarRootResult.Err(st.lastFailure!!)
      var trialX: Double? = null
      if (dfx != 0.0) {
        val step = fx / dfx
        if (step.isFinite()) {
          val cand = MathTolerances.canonicalizeZero(x - step)
          val stepAbs = abs(step)
          val shrinks = !dxOld.isFinite() || stepAbs <= 0.5 * dxOld
          if (cand.isFinite() && cand > st.lo && cand < st.hi && cand != x && shrinks) {
            trialX = cand
          }
        }
      }

      val nextX = if (trialX != null) {
        trialX
      } else {
        st.bisectionFallbacks++
        mid
      }
      val fn = evaluateF(f, nextX, st) ?: return ScalarRootResult.Err(st.lastFailure!!)
      dxOld = safeAbsDiff(nextX, x)
      x = nextX
      fx = fn
      if (fn == 0.0) {
        return okSolution(st, RootCandidate(x, 0.0), RootTerminationReason.EXACT_INTERIOR_ROOT)
      }
      if (hasOppositeSign(st.flo, fn)) {
        st.hi = x
        st.fhi = fn
      } else {
        st.lo = x
        st.flo = fn
      }
    }
  }

  private fun runSafeguardedSecant(
    f: (Double) -> Double,
    st: SolverState,
    config: ScalarRootConfig,
  ): ScalarRootResult<RootSolution> {
    val resTol = effectiveResidualTol(config, st.initialResidualScale)
    var prevX: Double
    var prevF: Double
    var currX: Double
    var currF: Double
    if (abs(st.flo) <= abs(st.fhi)) {
      currX = st.lo
      currF = st.flo
      prevX = st.hi
      prevF = st.fhi
    } else {
      currX = st.hi
      currF = st.fhi
      prevX = st.lo
      prevF = st.flo
    }
    var slowShrinks = 0

    while (true) {
      val halfWidth = safeHalfWidth(st.lo, st.hi)
      val scale = max(abs(st.lo), abs(st.hi))
      val current = RootCandidate(currX, currF)
      if (currF == 0.0) {
        return okSolution(st, current, RootTerminationReason.EXACT_INTERIOR_ROOT)
      }
      if (resTol > 0.0 && abs(currF) <= resTol) {
        return okSolution(st, current, RootTerminationReason.CONVERGED_RESIDUAL)
      }
      if (isWithinIntervalTol(halfWidth, config.xAbsTol, config.xRelTol, scale)) {
        addIntervalWarnings(st, current, resTol, collapsed = false)
        return okSolution(st, current, RootTerminationReason.CONVERGED_INTERVAL)
      }

      val mid = ShootingBvpSolver.safeMidpoint(st.lo, st.hi)
      if (mid == st.lo || mid == st.hi) {
        return handleBracketCollapse(st, config, scale)
      }

      checkBudgetOrCancel(st, config)?.let { return ScalarRootResult.Err(it) }
      st.iterations++

      val secantX = if (slowShrinks < 2) {
        safeSecantProposal(prevX, prevF, currX, currF, st.lo, st.hi)
      } else {
        null
      }

      val nextX: Double
      val usedBisection: Boolean
      if (secantX != null) {
        nextX = secantX
        usedBisection = false
      } else {
        nextX = mid
        usedBisection = true
        slowShrinks = 0
        st.bisectionFallbacks++
      }

      val fn = evaluateF(f, nextX, st) ?: return ScalarRootResult.Err(st.lastFailure!!)
      prevX = currX
      prevF = currF
      currX = nextX
      currF = fn

      if (fn == 0.0) {
        return okSolution(st, RootCandidate(currX, 0.0), RootTerminationReason.EXACT_INTERIOR_ROOT)
      }
      if (hasOppositeSign(st.flo, fn)) {
        st.hi = currX
        st.fhi = fn
      } else {
        st.lo = currX
        st.flo = fn
      }
      if (!usedBisection) {
        val newHalfWidth = safeHalfWidth(st.lo, st.hi)
        slowShrinks = if (newHalfWidth <= 0.5 * halfWidth) 0 else slowShrinks + 1
      }
    }
  }

  private fun safeSecantProposal(
    a: Double,
    fa: Double,
    b: Double,
    fb: Double,
    lo: Double,
    hi: Double,
  ): Double? {
    if (a == b || fa == fb || fa == 0.0) return null
    val diffX = b - a
    if (!diffX.isFinite()) return null
    val step = if (abs(fb) <= abs(fa)) {
      val s = fb / fa
      val denom = 1.0 - s
      if (!denom.isFinite() || denom == 0.0) return null
      -(s / denom) * diffX
    } else {
      val r = fa / fb
      val denom = r - 1.0
      if (!denom.isFinite() || denom == 0.0) return null
      diffX / denom
    }
    if (!step.isFinite()) return null
    val cand = MathTolerances.canonicalizeZero(b + step)
    return if (cand.isFinite() && cand > lo && cand < hi && cand != a && cand != b) cand else null
  }

  private fun handleBracketCollapse(
    st: SolverState,
    config: ScalarRootConfig,
    scale: Double,
  ): ScalarRootResult<RootSolution> {
    val best = st.best!!
    val halfWidth = safeHalfWidth(st.lo, st.hi)
    val resTol = effectiveResidualTol(config, st.initialResidualScale)
    if (isWithinIntervalTol(halfWidth, config.xAbsTol, config.xRelTol, scale)) {
      st.warnings.add(RootWarning.BRACKET_COLLAPSED_AT_TOLERANCE)
      addIntervalWarnings(st, best, resTol, collapsed = true)
      return okSolution(st, best, RootTerminationReason.CONVERGED_INTERVAL)
    }
    if (abs(best.fx) >= 0.5 * st.initialResidualScale) {
      st.warnings.add(RootWarning.DISCONTINUITY_SUSPECTED)
    }
    return ScalarRootResult.Err(
      RootFailure.BracketCollapsed(
        bestCandidate = best,
        bracket = ScalarInterval(st.lo, st.hi),
        diagnostics = st.diagnostics(null),
        detail = "Bracket [${st.lo}, ${st.hi}] collapsed to adjacent binary64 values without reaching tolerance",
      ),
    )
  }

  private fun addIntervalWarnings(
    st: SolverState,
    best: RootCandidate,
    resTol: Double,
    collapsed: Boolean,
  ) {
    val r = abs(best.fx)
    if (r == 0.0) return
    val ref = max(st.initialResidualScale, 1.0)
    if (r > max(resTol, 1e-6 * ref) && r > 1e-10) {
      st.warnings.add(RootWarning.LARGE_RESIDUAL_AT_CONVERGENCE)
    }
    if (st.initialResidualScale > 0.0 && (collapsed || st.iterations >= 1) && r >= 0.5 * st.initialResidualScale) {
      st.warnings.add(RootWarning.DISCONTINUITY_SUSPECTED)
    }
  }

  private fun effectiveResidualTol(config: ScalarRootConfig, initialScale: Double): Double {
    val rel = config.residualRelTol * initialScale
    val sum = if (rel.isFinite()) config.residualAbsTol + rel else Double.POSITIVE_INFINITY
    return if (sum.isFinite()) sum else Double.POSITIVE_INFINITY
  }

  private fun checkBudgetOrCancel(st: SolverState, config: ScalarRootConfig): RootFailure? {
    if (config.isCancelled()) {
      return RootFailure.Cancelled(
        bestCandidate = st.best,
        bracket = st.bracketSnapshot(),
        diagnostics = st.diagnostics(null),
        detail = "Root search cancelled before iteration ${st.iterations + 1}",
      )
    }
    if (st.iterations >= config.maxIterations) {
      return RootFailure.MaxIterationsExceeded(
        bestCandidate = st.best,
        bracket = st.bracketSnapshot(),
        diagnostics = st.diagnostics(null),
        detail = "Reached maxIterations (${config.maxIterations}) without convergence",
      )
    }
    if (st.functionEvaluations >= config.maxEvaluations) {
      return RootFailure.MaxEvaluationsExceeded(
        bestCandidate = st.best,
        bracket = st.bracketSnapshot(),
        diagnostics = st.diagnostics(null),
        detail = "Reached maxEvaluations (${config.maxEvaluations}) without convergence",
      )
    }
    return null
  }

  private fun evaluateF(f: (Double) -> Double, x: Double, st: SolverState): Double? {
    st.functionEvaluations++
    val fx = f(x)
    if (!fx.isFinite()) {
      st.lastFailure = RootFailure.NonFiniteEvaluation(
        x = x,
        value = fx,
        isDerivative = false,
        bestCandidate = st.best,
        bracket = st.bracketSnapshot(),
        diagnostics = st.diagnostics(null),
        detail = "Non-finite f($x) = $fx",
      )
      return null
    }
    val clean = MathTolerances.canonicalizeZero(fx)
    val cand = RootCandidate(MathTolerances.canonicalizeZero(x), clean)
    val current = st.best
    if (current == null || abs(clean) < abs(current.fx) || (abs(clean) == abs(current.fx) && cand.x < current.x)) {
      st.best = cand
    }
    return clean
  }

  private fun evaluateDf(df: (Double) -> Double, x: Double, st: SolverState): Double? {
    st.derivativeEvaluations++
    val dfx = df(x)
    if (!dfx.isFinite()) {
      st.lastFailure = RootFailure.NonFiniteEvaluation(
        x = x,
        value = dfx,
        isDerivative = true,
        bestCandidate = st.best,
        bracket = st.bracketSnapshot(),
        diagnostics = st.diagnostics(null),
        detail = "Non-finite df($x) = $dfx",
      )
      return null
    }
    return MathTolerances.canonicalizeZero(dfx)
  }

  private fun okSolution(
    st: SolverState,
    candidate: RootCandidate,
    reason: RootTerminationReason,
  ): ScalarRootResult<RootSolution> = ScalarRootResult.Ok(
    RootSolution(
      candidate = RootCandidate(
        MathTolerances.canonicalizeZero(candidate.x),
        MathTolerances.canonicalizeZero(candidate.fx),
      ),
      diagnostics = st.diagnostics(reason),
    ),
  )

  private fun initializeBracket(
    method: RootMethod,
    f: (Double) -> Double,
    a: Double,
    b: Double,
    config: ScalarRootConfig,
  ): InitOutcome {
    validateConfig(config)?.let { return InitOutcome.Done(ScalarRootResult.Err(it)) }
    if (!a.isFinite() || !b.isFinite()) {
      return InitOutcome.Done(
        ScalarRootResult.Err(RootFailure.InvalidInput("Endpoints must be finite: a=$a, b=$b")),
      )
    }
    val lo = MathTolerances.canonicalizeZero(min(a, b))
    val hi = MathTolerances.canonicalizeZero(max(a, b))
    val st = SolverState(method = method, lo = lo, hi = hi)

    if (config.isCancelled()) {
      return InitOutcome.Done(
        ScalarRootResult.Err(
          RootFailure.Cancelled(null, null, st.diagnostics(null), "Cancelled before endpoint evaluation"),
        ),
      )
    }
    val flo = evaluateF(f, lo, st) ?: return InitOutcome.Done(ScalarRootResult.Err(st.lastFailure!!))
    if (lo == hi) {
      return if (flo == 0.0) {
        InitOutcome.Done(okSolution(st, RootCandidate(lo, 0.0), RootTerminationReason.EXACT_ENDPOINT_ROOT))
      } else {
        InitOutcome.Done(
          ScalarRootResult.Err(
            RootFailure.InvalidBracket(
              interval = ScalarInterval(lo, hi),
              fLow = flo,
              fHigh = flo,
              diagnostics = st.diagnostics(null),
              detail = "Degenerate interval [$lo, $hi] does not contain an exact root (f=$flo)",
            ),
          ),
        )
      }
    }

    if (config.isCancelled()) {
      return InitOutcome.Done(
        ScalarRootResult.Err(
          RootFailure.Cancelled(st.best, null, st.diagnostics(null), "Cancelled before second endpoint evaluation"),
        ),
      )
    }
    if (st.functionEvaluations >= config.maxEvaluations) {
      return InitOutcome.Done(
        ScalarRootResult.Err(
          RootFailure.MaxEvaluationsExceeded(
            bestCandidate = st.best,
            bracket = null,
            diagnostics = st.diagnostics(null),
            detail = "maxEvaluations (${config.maxEvaluations}) is insufficient to evaluate both bracket endpoints",
          ),
        ),
      )
    }
    val fhi = evaluateF(f, hi, st) ?: return InitOutcome.Done(ScalarRootResult.Err(st.lastFailure!!))
    st.flo = flo
    st.fhi = fhi
    st.hasValidBracket = true
    st.initialResidualScale = max(abs(flo), abs(fhi))

    if (flo == 0.0) {
      return InitOutcome.Done(okSolution(st, RootCandidate(lo, 0.0), RootTerminationReason.EXACT_ENDPOINT_ROOT))
    }
    if (fhi == 0.0) {
      return InitOutcome.Done(okSolution(st, RootCandidate(hi, 0.0), RootTerminationReason.EXACT_ENDPOINT_ROOT))
    }
    if (!hasOppositeSign(flo, fhi)) {
      return InitOutcome.Done(
        ScalarRootResult.Err(
          RootFailure.InvalidBracket(
            interval = ScalarInterval(lo, hi),
            fLow = flo,
            fHigh = fhi,
            diagnostics = st.diagnostics(null),
            detail = "Endpoints [$lo, $hi] do not bracket a sign change: f(lo)=$flo, f(hi)=$fhi",
          ),
        ),
      )
    }
    return InitOutcome.Ready(st)
  }

  private fun validateConfig(config: ScalarRootConfig): RootFailure.InvalidInput? {
    if (!config.xAbsTol.isFinite() || config.xAbsTol < 0.0) {
      return RootFailure.InvalidInput("xAbsTol must be finite and >= 0, got ${config.xAbsTol}")
    }
    if (!config.xRelTol.isFinite() || config.xRelTol < 0.0) {
      return RootFailure.InvalidInput("xRelTol must be finite and >= 0, got ${config.xRelTol}")
    }
    if (!config.residualAbsTol.isFinite() || config.residualAbsTol < 0.0) {
      return RootFailure.InvalidInput("residualAbsTol must be finite and >= 0, got ${config.residualAbsTol}")
    }
    if (!config.residualRelTol.isFinite() || config.residualRelTol < 0.0) {
      return RootFailure.InvalidInput("residualRelTol must be finite and >= 0, got ${config.residualRelTol}")
    }
    if (config.xAbsTol == 0.0 && config.xRelTol == 0.0 && config.residualAbsTol == 0.0 && config.residualRelTol == 0.0) {
      return RootFailure.InvalidInput("At least one convergence tolerance must be > 0")
    }
    if (config.maxIterations < 1) {
      return RootFailure.InvalidInput("maxIterations must be >= 1, got ${config.maxIterations}")
    }
    if (config.maxEvaluations < 1) {
      return RootFailure.InvalidInput("maxEvaluations must be >= 1, got ${config.maxEvaluations}")
    }
    return null
  }

  private sealed interface InitOutcome {
    data class Done(val result: ScalarRootResult<RootSolution>) : InitOutcome
    data class Ready(val state: SolverState) : InitOutcome
  }

  private class SolverState(
    val method: RootMethod,
    var lo: Double,
    var hi: Double,
  ) {
    var flo: Double = 0.0
    var fhi: Double = 0.0
    var hasValidBracket: Boolean = false
    var initialResidualScale: Double = 0.0
    var iterations: Int = 0
    var functionEvaluations: Int = 0
    var derivativeEvaluations: Int = 0
    var bisectionFallbacks: Int = 0
    var best: RootCandidate? = null
    var lastFailure: RootFailure? = null
    val warnings: LinkedHashSet<RootWarning> = LinkedHashSet()

    fun bracketSnapshot(): ScalarInterval? = if (hasValidBracket) ScalarInterval(lo, hi) else null

    fun diagnostics(reason: RootTerminationReason?): RootDiagnostics = RootDiagnostics.create(
      method = method,
      iterations = iterations,
      functionEvaluations = functionEvaluations,
      derivativeEvaluations = derivativeEvaluations,
      bisectionFallbacks = bisectionFallbacks,
      finalBracket = bracketSnapshot(),
      terminationReason = reason,
      warnings = warnings,
    )
  }

  /** Strict overflow-safe opposite-sign check without multiplying function values. */
  internal fun hasOppositeSign(a: Double, b: Double): Boolean =
    (a < 0.0 && b > 0.0) || (a > 0.0 && b < 0.0)

  /** Overflow-safe non-negative half-width of `[lo, hi]` with `lo <= hi`. */
  internal fun safeHalfWidth(lo: Double, hi: Double): Double {
    val diff = hi - lo
    return if (diff.isFinite()) 0.5 * diff else (0.5 * hi - 0.5 * lo)
  }

  /** Overflow-safe signed half-difference `0.5 * (b - a)`. */
  internal fun safeSignedHalfDiff(b: Double, a: Double): Double {
    val diff = b - a
    return if (diff.isFinite()) 0.5 * diff else (0.5 * b - 0.5 * a)
  }

  /** Overflow-safe absolute difference `|b - a|`. */
  internal fun safeAbsDiff(b: Double, a: Double): Double {
    val diff = b - a
    return if (diff.isFinite()) abs(diff) else Double.POSITIVE_INFINITY
  }

  /** Overflow-safe interval tolerance test `halfWidth <= absTol + relTol * scale`. */
  internal fun isWithinIntervalTol(
    halfWidth: Double,
    absTol: Double,
    relTol: Double,
    scale: Double,
  ): Boolean {
    if (halfWidth <= absTol) return true
    if (relTol <= 0.0 || scale <= 0.0) return false
    val relTerm = relTol * scale
    if (relTerm.isFinite()) {
      val tol = absTol + relTerm
      return if (tol.isFinite()) halfWidth <= tol else (halfWidth - absTol) <= relTerm
    }
    return true
  }
}
