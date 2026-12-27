package com.example.physics.math

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.withSign

/**
 * Pure-Kotlin single-shooting solver for scalar second-order 1D boundary-value problems:
 *
 * `y'' = f(x, y, y')` on `[xStart, xEnd]` (forward or backward)
 * with separated linear boundary conditions:
 * - `alpha_a * y(xStart) + beta_a * y'(xStart) = rhs_a`
 * - `alpha_b * y(xEnd)   + beta_b * y'(xEnd)   = rhs_b`
 *
 * Key design properties:
 * - Zero Android, Compose, network, or global mutable state dependencies.
 * - Reuses existing [AdaptiveOdeSolver] and [ImplicitOdeSolver] backends without modification.
 * - Dimensionless left-boundary pivot selection using exact exponent-normalized `ln(|xEnd - xStart|)`
 *   (handles all finite distinct binary64 pairs including adjacent subnormals and extreme opposite
 *   signs). Does not claim optimal conditioning for the full BVP or boundary layers smaller than `L`.
 * - Two-tier left-BC state initialization (direct formula, then divided-form fallback when a direct
 *   intermediate overflows; fails closed if both paths produce non-finite results).
 * - Safeguarded secant-bisection root finding with strict bracket integrity and independent
 *   `bestCandidate` selection by minimum normalized residual.
 * - Pure log-domain local terminal IVP-scale heuristic (`eta_scale`); not a rigorous physical error
 *   bound. For [ShootingIvpBackend.AdaptiveDp54], [AdaptiveOdeConfig.absTol] is a scalar applied
 *   componentwise in the separate numerical units of `y` and `y'`.
 */
object ShootingBvpSolver {
  private val LN_2: Double = ln(2.0)
  private val LN_MAX_D: Double = ln(Double.MAX_VALUE)
  private val LN_MIN_D: Double = ln(Double.MIN_VALUE)
  private const val MIN_REFINED_ABS_TOL: Double = MathTolerances.MIN_NORMAL_DOUBLE
  private const val MIN_REFINED_REL_TOL: Double = 10.0 * MathTolerances.MACHINE_EPSILON_DOUBLE

  /** Solves [problem] starting from [start] using [backend] and [config]. */
  fun solve(
    problem: ScalarBvpProblem,
    start: ShootingStart,
    backend: ShootingIvpBackend = ShootingIvpBackend.AdaptiveDp54(),
    config: ShootingBvpConfig = ShootingBvpConfig(),
  ): ShootingResult<BvpSolution> {
    val validationError = validateInputs(problem, start, backend, config)
    if (validationError != null) return ShootingResult.Err(validationError)

    val xStart = MathTolerances.canonicalizeZero(problem.xStart)
    val xEnd = MathTolerances.canonicalizeZero(problem.xEnd)
    val leftBc = problem.leftBoundary
    val rightBc = problem.rightBoundary
    val backendKind = when (backend) {
      is ShootingIvpBackend.AdaptiveDp54 -> ShootingBackendKind.ADAPTIVE_DP54
      is ShootingIvpBackend.Implicit -> ShootingBackendKind.IMPLICIT
    }
    val parameterization = selectParameterization(xStart, xEnd, leftBc)
    val odeSystem = OdeSystem { x, state, out ->
      out[0] = state[1]
      out[1] = problem.ode.evaluateSecondDerivative(x, state[0], state[1])
    }

    val ctx = RunContext(
      problem = problem,
      xStart = xStart,
      xEnd = xEnd,
      leftBc = leftBc,
      rightBc = rightBc,
      backend = backend,
      backendKind = backendKind,
      parameterization = parameterization,
      config = config,
      odeSystem = odeSystem,
    )

    // --- Initial shots ---
    when (start) {
      is ShootingStart.Bracket -> {
        val lowShot = ctx.shoot(start.low, ShootingShotKind.BRACKET_LOW)
        if (lowShot.outcome == ShootingShotOutcome.CANCELLED) {
          return ShootingResult.Err(ctx.cancelledFailure("Cancelled during initial lower bracket shot"))
        }
        val lowSample = lowShot.validSample ?: return ShootingResult.Err(
          ShootingFailure.InitialEndpointFailed(
            endpointRole = InitialEndpointRole.BRACKET_LOW,
            parameter = start.low,
            shotOutcome = lowShot.outcome,
            ivpFailure = lowShot.ivpFailure,
            bestCandidate = ctx.bestCandidateForFailure(),
            diagnostics = ctx.buildDiagnostics(null),
            detail = lowShot.detail ?: "Initial lower bracket shot failed",
          ),
        )
        if (lowSample.converged) {
          return ctx.finishConverged(lowSample)
        }

        val highShot = ctx.shoot(start.high, ShootingShotKind.BRACKET_HIGH)
        if (highShot.outcome == ShootingShotOutcome.CANCELLED) {
          return ShootingResult.Err(ctx.cancelledFailure("Cancelled during initial upper bracket shot"))
        }
        val highSample = highShot.validSample ?: return ShootingResult.Err(
          ShootingFailure.InitialEndpointFailed(
            endpointRole = InitialEndpointRole.BRACKET_HIGH,
            parameter = start.high,
            shotOutcome = highShot.outcome,
            ivpFailure = highShot.ivpFailure,
            bestCandidate = ctx.bestCandidateForFailure(),
            diagnostics = ctx.buildDiagnostics(null),
            detail = highShot.detail ?: "Initial upper bracket shot failed",
          ),
        )
        if (highSample.converged) {
          return ctx.finishConverged(highSample)
        }

        if (!hasOppositeSign(lowSample.residual, highSample.residual)) {
          return ShootingResult.Err(
            ShootingFailure.BracketNotSignChanging(
              lowEndpoint = lowSample.toEndpoint(),
              highEndpoint = highSample.toEndpoint(),
              bestCandidate = ctx.bestCandidateForFailure()!!,
              diagnostics = ctx.buildDiagnostics(null),
              detail = "Initial bracket [${start.low}, ${start.high}] does not straddle zero " +
                "(R_low=${lowSample.residual}, R_high=${highSample.residual})",
            ),
          )
        }
        ctx.bracketLow = lowSample
        ctx.bracketHigh = highSample
      }

      is ShootingStart.Guess -> {
        val s0 = MathTolerances.canonicalizeZero(start.initialParameter)
        val shot0 = ctx.shoot(s0, ShootingShotKind.INITIAL_GUESS)
        if (shot0.outcome == ShootingShotOutcome.CANCELLED) {
          return ShootingResult.Err(ctx.cancelledFailure("Cancelled during initial guess shot"))
        }
        val sample0 = shot0.validSample ?: return ShootingResult.Err(
          ShootingFailure.InitialEndpointFailed(
            endpointRole = InitialEndpointRole.INITIAL_GUESS,
            parameter = s0,
            shotOutcome = shot0.outcome,
            ivpFailure = shot0.ivpFailure,
            bestCandidate = ctx.bestCandidateForFailure(),
            diagnostics = ctx.buildDiagnostics(null),
            detail = shot0.detail ?: "Initial guess shot failed",
          ),
        )
        if (sample0.converged) {
          return ctx.finishConverged(sample0)
        }

        val probeParam = chooseInitialProbe(s0, start.initialStep, config)
          ?: return ShootingResult.Err(
            ShootingFailure.ParameterBoundsExhausted(
              attemptedParameter = s0,
              boundSide = determineExhaustedSide(s0, config),
              bestCandidate = ctx.bestCandidateForFailure()!!,
              diagnostics = ctx.buildDiagnostics(null),
              detail = "Unable to choose a distinct finite in-bounds initial probe from s=$s0",
            ),
          )

        when (val probeOutcome = ctx.shootWithRecovery(probeParam, ShootingShotKind.INITIAL_PROBE, sample0)) {
          is RecoveryStep.Converged -> return ctx.finishConverged(probeOutcome.sample)
          is RecoveryStep.Valid -> {
            if (hasOppositeSign(sample0.residual, probeOutcome.sample.residual)) {
              ctx.setBracket(sample0, probeOutcome.sample)
            }
          }
          is RecoveryStep.Failed -> return ShootingResult.Err(probeOutcome.failure)
        }
      }
    }

    // --- Main safeguarded secant-bisection loop ---
    while (true) {
      if (ctx.isCancelledRequested()) {
        return ShootingResult.Err(ctx.cancelledFailure("Cancelled before iteration ${ctx.iterationsPerformed + 1}"))
      }
      if (ctx.iterationsPerformed >= config.maxIterations) {
        return ShootingResult.Err(
          ShootingFailure.LimitExceeded(
            limitKind = ShootingLimitKind.MAX_ITERATIONS,
            observed = ctx.iterationsPerformed,
            limit = config.maxIterations,
            bestCandidate = ctx.bestCandidateForFailure(),
            diagnostics = ctx.buildDiagnostics(null),
            detail = "Reached maxIterations (${config.maxIterations}) without residual convergence",
          ),
        )
      }
      if (ctx.totalShots >= config.maxShots) {
        return ShootingResult.Err(
          ShootingFailure.LimitExceeded(
            limitKind = ShootingLimitKind.MAX_SHOTS,
            observed = ctx.totalShots,
            limit = config.maxShots,
            bestCandidate = ctx.bestCandidateForFailure(),
            diagnostics = ctx.buildDiagnostics(null),
            detail = "Reached maxShots (${config.maxShots}) without residual convergence",
          ),
        )
      }

      val curr = ctx.lastValid!!
      val prev = ctx.prevValid
      val hasBracket = ctx.hasBracket()

      val proposal = if (hasBracket) {
        val lo = ctx.bracketLow!!
        val hi = ctx.bracketHigh!!
        val mid = safeMidpoint(lo.parameter, hi.parameter)
        if (mid == lo.parameter || mid == hi.parameter) {
          return ShootingResult.Err(
            ShootingFailure.BracketCollapsed(
              bracket = ctx.bracketSnapshot()!!,
              bestCandidate = ctx.bestCandidateForFailure()!!,
              diagnostics = ctx.buildDiagnostics(null),
              detail = "Bracket [${lo.parameter}, ${hi.parameter}] collapsed to adjacent Doubles without convergence",
            ),
          )
        }

        val secantCandidate = if (ctx.consecutiveSlowSecantShrinks < 2 && prev != null) {
          computeSecantProposal(prev, curr, config.maxSecantStepMagnitude)
        } else {
          SecantProposal.Unavailable
        }

        val acceptSecant = secantCandidate is SecantProposal.Finite &&
          secantCandidate.value > lo.parameter &&
          secantCandidate.value < hi.parameter &&
          secantCandidate.value != curr.parameter &&
          (prev == null || secantCandidate.value != prev.parameter)

        if (acceptSecant) {
          TrialProposal(secantCandidate.value, ShootingShotKind.SECANT)
        } else {
          ctx.consecutiveSlowSecantShrinks = 0
          TrialProposal(mid, ShootingShotKind.BISECTION)
        }
      } else {
        if (prev == null) {
          return ShootingResult.Err(
            ShootingFailure.UnrepresentableStep(
              fromParameter = curr.parameter,
              bestCandidate = ctx.bestCandidateForFailure()!!,
              diagnostics = ctx.buildDiagnostics(null),
              detail = "Missing previous distinct valid shot for unbracketed secant update",
            ),
          )
        }
        val dR = curr.residual - prev.residual
        if (!dR.isFinite() || !(curr.parameter - prev.parameter).isFinite()) {
          return ShootingResult.Err(
            ShootingFailure.UnrepresentableStep(
              fromParameter = curr.parameter,
              bestCandidate = ctx.bestCandidateForFailure()!!,
              diagnostics = ctx.buildDiagnostics(null),
              detail = "Non-finite difference in unbracketed secant update",
            ),
          )
        }
        if (dR == 0.0) {
          return ShootingResult.Err(
            ShootingFailure.ZeroSensitivity(
              previousParameter = prev.parameter,
              currentParameter = curr.parameter,
              commonResidual = curr.residual,
              bestCandidate = ctx.bestCandidateForFailure()!!,
              diagnostics = ctx.buildDiagnostics(null),
              detail = "Residual difference is exactly zero between s=${prev.parameter} and s=${curr.parameter}",
            ),
          )
        }
        val secant = computeSecantProposal(prev, curr, config.maxSecantStepMagnitude)
        val rawNext = when (secant) {
          is SecantProposal.Finite -> secant.value
          else -> return ShootingResult.Err(
            ShootingFailure.UnrepresentableStep(
              fromParameter = curr.parameter,
              bestCandidate = ctx.bestCandidateForFailure()!!,
              diagnostics = ctx.buildDiagnostics(null),
              detail = "Unbracketed secant proposal overflowed or was non-finite",
            ),
          )
        }
        val clamped = rawNext.coerceIn(config.parameterLowerBound, config.parameterUpperBound)
        if (clamped == curr.parameter) {
          if (rawNext < config.parameterLowerBound) {
            return ShootingResult.Err(
              ShootingFailure.ParameterBoundsExhausted(
                attemptedParameter = rawNext,
                boundSide = ShootingBoundSide.LOWER,
                bestCandidate = ctx.bestCandidateForFailure()!!,
                diagnostics = ctx.buildDiagnostics(null),
                detail = "Secant step stalled against lower parameter bound ${config.parameterLowerBound}",
              ),
            )
          }
          if (rawNext > config.parameterUpperBound) {
            return ShootingResult.Err(
              ShootingFailure.ParameterBoundsExhausted(
                attemptedParameter = rawNext,
                boundSide = ShootingBoundSide.UPPER,
                bestCandidate = ctx.bestCandidateForFailure()!!,
                diagnostics = ctx.buildDiagnostics(null),
                detail = "Secant step stalled against upper parameter bound ${config.parameterUpperBound}",
              ),
            )
          }
          return ShootingResult.Err(
            ShootingFailure.UnrepresentableStep(
              fromParameter = curr.parameter,
              bestCandidate = ctx.bestCandidateForFailure()!!,
              diagnostics = ctx.buildDiagnostics(null),
              detail = "Secant step underflowed below representable parameter precision at s=${curr.parameter}",
            ),
          )
        }
        TrialProposal(MathTolerances.canonicalizeZero(clamped), ShootingShotKind.SECANT)
      }

      ctx.iterationsPerformed++
      val oldBracket = if (hasBracket) ctx.bracketLow!! to ctx.bracketHigh!! else null

      when (val stepOutcome = ctx.shootWithRecovery(proposal.parameter, proposal.kind, curr)) {
        is RecoveryStep.Converged -> return ctx.finishConverged(stepOutcome.sample)
        is RecoveryStep.Failed -> return ShootingResult.Err(stepOutcome.failure)
        is RecoveryStep.Valid -> {
          val nextSample = stepOutcome.sample
          if (oldBracket != null) {
            val (loOld, hiOld) = oldBracket
            if (hasOppositeSign(nextSample.residual, loOld.residual)) {
              ctx.bracketLow = loOld
              ctx.bracketHigh = nextSample
            } else {
              ctx.bracketLow = nextSample
              ctx.bracketHigh = hiOld
            }
            if (proposal.kind == ShootingShotKind.SECANT && !stepOutcome.usedRecovery) {
              val oldHalfW = safeHalfWidth(loOld.parameter, hiOld.parameter)
              val newHalfW = safeHalfWidth(ctx.bracketLow!!.parameter, ctx.bracketHigh!!.parameter)
              if (newHalfW > 0.5 * oldHalfW) {
                ctx.consecutiveSlowSecantShrinks++
              } else {
                ctx.consecutiveSlowSecantShrinks = 0
              }
            } else {
              ctx.consecutiveSlowSecantShrinks = 0
            }
          } else if (hasOppositeSign(curr.residual, nextSample.residual)) {
            ctx.setBracket(curr, nextSample)
            ctx.consecutiveSlowSecantShrinks = 0
          }
        }
      }
    }
  }

  // ---------------------------------------------------------------------------
  // Exposed internal pure math helpers (directly verifiable in unit tests)
  // ---------------------------------------------------------------------------

  /**
   * Computes `ln(|xEnd - xStart|)` for any pair of finite distinct IEEE-754 binary64 endpoints
   * using exact power-of-two exponent scaling (`Math.getExponent` / `Math.scalb`).
   *
   * Never overflows, never underflows distinct subnormals to zero, and never returns `NaN` or
   * infinity for valid distinct finite inputs.
   */
  internal fun computeLnIntervalLength(xStart: Double, xEnd: Double): Double {
    val a0 = MathTolerances.canonicalizeZero(xStart)
    val b0 = MathTolerances.canonicalizeZero(xEnd)
    val a = min(a0, b0)
    val b = max(a0, b0)
    val e = max(Math.getExponent(a), Math.getExponent(b))
    val aScaled = Math.scalb(a, -e)
    val bScaled = Math.scalb(b, -e)
    val diffScaled = bScaled - aScaled
    return ln(diffScaled) + e.toDouble() * LN_2
  }

  /**
   * Dimensionless left-boundary pivot selection comparing `ln(|alpha_a|) + ln(L) >= ln(|beta_a|)`.
   * Zero coefficients are handled explicitly before any logarithm.
   */
  internal fun selectParameterization(
    xStart: Double,
    xEnd: Double,
    leftBc: BvpBoundaryCondition,
  ): ShootingParameterization {
    if (leftBc.beta == 0.0) return ShootingParameterization.SOLVE_FOR_DERIVATIVE
    if (leftBc.alpha == 0.0) return ShootingParameterization.SOLVE_FOR_VALUE
    val lnL = computeLnIntervalLength(xStart, xEnd)
    val lnAlphaL = ln(abs(leftBc.alpha)) + lnL
    val lnBeta = ln(abs(leftBc.beta))
    return if (lnAlphaL >= lnBeta) {
      ShootingParameterization.SOLVE_FOR_DERIVATIVE
    } else {
      ShootingParameterization.SOLVE_FOR_VALUE
    }
  }

  /**
   * Two-tier left-boundary initial state reconstruction:
   * 1. Direct expression `(rhs_a - other * s) / pivot`.
   * 2. Divided-form fallback `(rhs_a / pivot) - (other / pivot) * s` only when a direct
   *    intermediate or quotient is non-finite.
   * Returns `null` if both paths produce a non-finite result (fail closed).
   */
  internal fun buildInitialState(
    xStart: Double,
    leftBc: BvpBoundaryCondition,
    parameterization: ShootingParameterization,
    parameter: Double,
  ): OdeState? {
    if (!parameter.isFinite()) return null
    val s = MathTolerances.canonicalizeZero(parameter)
    val t0 = MathTolerances.canonicalizeZero(xStart)
    return when (parameterization) {
      ShootingParameterization.SOLVE_FOR_DERIVATIVE -> {
        val y0 = reconstructDependent(leftBc.rhs, leftBc.beta, leftBc.alpha, s) ?: return null
        OdeState(t0, doubleArrayOf(y0, s))
      }
      ShootingParameterization.SOLVE_FOR_VALUE -> {
        val yp0 = reconstructDependent(leftBc.rhs, leftBc.alpha, leftBc.beta, s) ?: return null
        OdeState(t0, doubleArrayOf(s, yp0))
      }
    }
  }

  private fun reconstructDependent(rhs: Double, other: Double, pivot: Double, s: Double): Double? {
    if (pivot == 0.0) return null
    val term = other * s
    val num = rhs - term
    val q = num / pivot
    if (term.isFinite() && num.isFinite() && q.isFinite()) {
      return MathTolerances.canonicalizeZero(q)
    }
    val t1 = rhs / pivot
    val ratio = other / pivot
    val t2 = ratio * s
    val diff = t1 - t2
    return if (t1.isFinite() && ratio.isFinite() && t2.isFinite() && diff.isFinite()) {
      MathTolerances.canonicalizeZero(diff)
    } else {
      null
    }
  }

  internal fun safeMidpoint(a: Double, b: Double): Double {
    val diff = b - a
    val mid = if (diff.isFinite()) {
      a + 0.5 * diff
    } else {
      0.5 * a + 0.5 * b
    }
    return MathTolerances.canonicalizeZero(mid)
  }

  private fun safeHalfWidth(lo: Double, hi: Double): Double {
    val diff = hi - lo
    return if (diff.isFinite()) 0.5 * diff else (0.5 * hi - 0.5 * lo)
  }

  private fun hasOppositeSign(a: Double, b: Double): Boolean =
    (a < 0.0 && b > 0.0) || (a > 0.0 && b < 0.0)

  // Pure extended log-domain helpers (inputs finite and >= 0.0).
  private fun safeLn(z: Double): Double =
    if (z == 0.0) Double.NEGATIVE_INFINITY else ln(z)

  private fun logProd(u: Double, v: Double): Double =
    if (u == 0.0 || v == 0.0) Double.NEGATIVE_INFINITY else ln(u) + ln(v)

  private fun logSum(lnU: Double, lnW: Double): Double {
    if (lnU == Double.NEGATIVE_INFINITY) return lnW
    if (lnW == Double.NEGATIVE_INFINITY) return lnU
    val hi = max(lnU, lnW)
    val lo = min(lnU, lnW)
    return hi + ln1p(exp(lo - hi))
  }

  /**
   * Computes the passive local terminal IVP-scale heuristic `eta_scale = delta_R_loc / tol_eff`
   * purely in extended log space so inner products, inner sums, outer products, and outer sums
   * never overflow or prematurely underflow before taking logarithms.
   */
  internal fun computeTerminalScaleRatio(
    rightBc: BvpBoundaryCondition,
    yB: Double,
    yPrimeB: Double,
    absTolY: Double,
    absTolYPrime: Double,
    relTol: Double,
    tolEff: Double,
  ): RatioValue {
    if (tolEff == 0.0) return RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
    val lnRvY = logProd(relTol, abs(yB))
    val lnSy = logSum(safeLn(absTolY), lnRvY)

    val lnRvYp = logProd(relTol, abs(yPrimeB))
    val lnSp = logSum(safeLn(absTolYPrime), lnRvYp)

    val absAlpha = abs(rightBc.alpha)
    val absBeta = abs(rightBc.beta)
    val lnTermA = if (absAlpha == 0.0 || lnSy == Double.NEGATIVE_INFINITY) {
      Double.NEGATIVE_INFINITY
    } else {
      safeLn(absAlpha) + lnSy
    }
    val lnTermB = if (absBeta == 0.0 || lnSp == Double.NEGATIVE_INFINITY) {
      Double.NEGATIVE_INFINITY
    } else {
      safeLn(absBeta) + lnSp
    }

    val lnDelta = logSum(lnTermA, lnTermB)
    if (lnDelta == Double.NEGATIVE_INFINITY) return RatioValue.Defined(0.0)

    val lnEta = lnDelta - ln(tolEff)
    if (lnEta > LN_MAX_D) return RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    if (lnEta < LN_MIN_D) return RatioValue.Defined(0.0)
    val q = exp(lnEta)
    return if (q.isFinite()) {
      RatioValue.Defined(MathTolerances.canonicalizeZero(q))
    } else {
      RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }
  }

  private fun evaluateResidual(
    rightBc: BvpBoundaryCondition,
    yB: Double,
    yPrimeB: Double,
    tauA: Double,
    tauR: Double,
  ): ResidualEval? {
    val t1 = rightBc.alpha * yB
    val t2 = rightBc.beta * yPrimeB
    val u = t1 + t2
    val r = MathTolerances.canonicalizeZero(u - rightBc.rhs)
    if (!t1.isFinite() || !t2.isFinite() || !u.isFinite() || !r.isFinite()) {
      return null
    }

    val absT1 = abs(t1)
    val absT2 = abs(t2)
    val absRhs = abs(rightBc.rhs)
    val mB = max(absT1, max(absT2, absRhs))
    val sigmaB: Double
    val sBDirect: Double?
    val lnSb: Double
    if (mB == 0.0) {
      sigmaB = 0.0
      sBDirect = 0.0
      lnSb = Double.NEGATIVE_INFINITY
    } else {
      sigmaB = (absT1 / mB) + (absT2 / mB) + (absRhs / mB)
      val prod = mB * sigmaB
      sBDirect = if (prod.isFinite()) prod else null
      lnSb = ln(mB) + ln(sigmaB)
    }

    val pRel: Double = if (tauR == 0.0 || mB == 0.0) {
      0.0
    } else if (sBDirect != null) {
      val cand = tauR * sBDirect
      if (!cand.isFinite()) return null else cand
    } else {
      val scaled = tauR * mB
      if (!scaled.isFinite()) return null
      val cand = scaled * sigmaB
      if (!cand.isFinite()) return null else cand
    }

    val tolEff = max(tauA, pRel)
    val absR = abs(r)
    val converged = absR <= tolEff

    val normalizedResidual: RatioValue = when {
      tolEff == 0.0 -> RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
      absR == 0.0 -> RatioValue.Defined(0.0)
      else -> {
        val direct = absR / tolEff
        if (direct.isFinite()) {
          RatioValue.Defined(MathTolerances.canonicalizeZero(direct))
        } else {
          RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
        }
      }
    }

    val lnRho = when {
      absR == 0.0 && tolEff > 0.0 -> Double.NEGATIVE_INFINITY
      absR == 0.0 && tolEff == 0.0 -> 0.0
      absR > 0.0 && tolEff == 0.0 -> Double.POSITIVE_INFINITY
      else -> ln(absR) - ln(tolEff)
    }

    return ResidualEval(
      residual = r,
      mB = mB,
      sigmaB = sigmaB,
      boundaryScaleDirect = sBDirect,
      lnBoundaryScale = lnSb,
      effectiveTolerance = tolEff,
      normalizedResidual = normalizedResidual,
      lnRho = lnRho,
      converged = converged,
    )
  }

  private fun computeSecantProposal(
    prev: ValidSample,
    curr: ValidSample,
    maxStepMag: Double?,
  ): SecantProposal {
    val ds = curr.parameter - prev.parameter
    val dR = curr.residual - prev.residual
    if (!ds.isFinite() || !dR.isFinite() || dR == 0.0 || ds == 0.0) {
      return SecantProposal.Unavailable
    }

    val q = ds / dR
    val dRaw = -curr.residual * q
    var dSec: Double = if (dRaw.isFinite()) {
      dRaw
    } else {
      val sgn = -sign(curr.residual) * sign(ds) * sign(dR)
      val lnAbs = ln(abs(curr.residual)) + ln(abs(ds)) - ln(abs(dR))
      when {
        maxStepMag != null && lnAbs > ln(maxStepMag) -> sgn * maxStepMag
        lnAbs > LN_MAX_D -> return SecantProposal.Unavailable
        lnAbs < LN_MIN_D -> 0.0
        else -> {
          val mag = exp(lnAbs)
          if (!mag.isFinite()) return SecantProposal.Unavailable
          sgn * mag
        }
      }
    }

    if (maxStepMag != null && abs(dSec) > maxStepMag) {
      dSec = maxStepMag.withSign(dSec)
    }
    val sRaw = curr.parameter + dSec
    return if (sRaw.isFinite()) {
      SecantProposal.Finite(MathTolerances.canonicalizeZero(sRaw))
    } else {
      SecantProposal.Unavailable
    }
  }

  private fun chooseInitialProbe(
    s0: Double,
    explicitStep: Double?,
    config: ShootingBvpConfig,
  ): Double? {
    val baseDelta = explicitStep ?: (config.initialProbeScale * max(1.0, abs(s0)))
    if (!baseDelta.isFinite() || baseDelta == 0.0) return null
    val candidates = doubleArrayOf(baseDelta, -baseDelta)
    for (delta in candidates) {
      val raw = s0 + delta
      if (raw.isFinite()) {
        val clamped = raw.coerceIn(config.parameterLowerBound, config.parameterUpperBound)
        if (clamped != s0) return MathTolerances.canonicalizeZero(clamped)
      }
    }
    // Extreme s0 near Double.MAX_VALUE where s0 +/- delta both overflow or collapse: halve inward.
    var d = abs(baseDelta)
    val lo = config.parameterLowerBound
    val hi = config.parameterUpperBound
    repeat(64) {
      d *= 0.5
      if (d == 0.0) return null
      val down = s0 - d
      if (down.isFinite() && down in lo..hi && down != s0) return MathTolerances.canonicalizeZero(down)
      val up = s0 + d
      if (up.isFinite() && up in lo..hi && up != s0) return MathTolerances.canonicalizeZero(up)
    }
    return null
  }

  private fun determineExhaustedSide(s0: Double, config: ShootingBvpConfig): ShootingBoundSide {
    if (s0 == config.parameterUpperBound) return ShootingBoundSide.UPPER
    if (s0 == config.parameterLowerBound) return ShootingBoundSide.LOWER
    val distLow = if (config.parameterLowerBound.isFinite()) s0 - config.parameterLowerBound else Double.POSITIVE_INFINITY
    val distHigh = if (config.parameterUpperBound.isFinite()) config.parameterUpperBound - s0 else Double.POSITIVE_INFINITY
    return if (distHigh <= distLow) ShootingBoundSide.UPPER else ShootingBoundSide.LOWER
  }

  private fun validateInputs(
    problem: ScalarBvpProblem,
    start: ShootingStart,
    backend: ShootingIvpBackend,
    config: ShootingBvpConfig,
  ): ShootingFailure.InvalidInput? {
    if (!problem.xStart.isFinite() || !problem.xEnd.isFinite()) {
      return ShootingFailure.InvalidInput(
        ShootingInvalidInputKind.NON_FINITE_INTERVAL,
        "Interval endpoints must be finite: [${problem.xStart}, ${problem.xEnd}]",
      )
    }
    val xStart = MathTolerances.canonicalizeZero(problem.xStart)
    val xEnd = MathTolerances.canonicalizeZero(problem.xEnd)
    if (xStart == xEnd) {
      return ShootingFailure.InvalidInput(
        ShootingInvalidInputKind.ZERO_INTERVAL_SPAN,
        "Interval endpoints must be distinct: xStart=$xStart, xEnd=$xEnd",
      )
    }

    val left = problem.leftBoundary
    val right = problem.rightBoundary
    if (!left.alpha.isFinite() || !left.beta.isFinite() || !left.rhs.isFinite()) {
      return ShootingFailure.InvalidInput(
        ShootingInvalidInputKind.NON_FINITE_BOUNDARY_COEFFICIENT,
        "Left boundary coefficients must be finite: alpha=${left.alpha}, beta=${left.beta}, rhs=${left.rhs}",
      )
    }
    if (!right.alpha.isFinite() || !right.beta.isFinite() || !right.rhs.isFinite()) {
      return ShootingFailure.InvalidInput(
        ShootingInvalidInputKind.NON_FINITE_BOUNDARY_COEFFICIENT,
        "Right boundary coefficients must be finite: alpha=${right.alpha}, beta=${right.beta}, rhs=${right.rhs}",
      )
    }
    if (left.alpha == 0.0 && left.beta == 0.0) {
      return ShootingFailure.InvalidInput(
        ShootingInvalidInputKind.DEGENERATE_LEFT_BOUNDARY,
        "Left boundary condition is degenerate (alpha == 0 and beta == 0)",
      )
    }
    if (right.alpha == 0.0 && right.beta == 0.0) {
      return ShootingFailure.InvalidInput(
        ShootingInvalidInputKind.DEGENERATE_RIGHT_BOUNDARY,
        "Right boundary condition is degenerate (alpha == 0 and beta == 0)",
      )
    }

    if (config.parameterLowerBound.isNaN() || config.parameterUpperBound.isNaN() ||
      config.parameterLowerBound >= config.parameterUpperBound
    ) {
      return ShootingFailure.InvalidInput(
        ShootingInvalidInputKind.INVALID_PARAMETER_BOUNDS,
        "Parameter bounds must not be NaN and must satisfy lower < upper: " +
          "[${config.parameterLowerBound}, ${config.parameterUpperBound}]",
      )
    }

    when (start) {
      is ShootingStart.Bracket -> {
        if (!start.low.isFinite() || !start.high.isFinite() || start.low >= start.high ||
          start.low < config.parameterLowerBound || start.high > config.parameterUpperBound
        ) {
          return ShootingFailure.InvalidInput(
            ShootingInvalidInputKind.INVALID_BRACKET,
            "Initial bracket [${start.low}, ${start.high}] must be finite, strictly ordered, " +
              "and within parameter bounds [${config.parameterLowerBound}, ${config.parameterUpperBound}]",
          )
        }
      }
      is ShootingStart.Guess -> {
        if (!start.initialParameter.isFinite() ||
          start.initialParameter < config.parameterLowerBound ||
          start.initialParameter > config.parameterUpperBound
        ) {
          return ShootingFailure.InvalidInput(
            ShootingInvalidInputKind.INVALID_INITIAL_GUESS,
            "Initial parameter ${start.initialParameter} must be finite and within " +
              "[${config.parameterLowerBound}, ${config.parameterUpperBound}]",
          )
        }
        val step = start.initialStep
        if (step != null && (!step.isFinite() || step == 0.0)) {
          return ShootingFailure.InvalidInput(
            ShootingInvalidInputKind.INVALID_INITIAL_STEP,
            "Initial probe step must be finite and non-zero, got $step",
          )
        }
      }
    }

    if (!config.residualAbsTol.isFinite() || config.residualAbsTol < 0.0 ||
      !config.residualRelTol.isFinite() || config.residualRelTol < 0.0 ||
      (config.residualAbsTol == 0.0 && config.residualRelTol == 0.0)
    ) {
      return ShootingFailure.InvalidInput(
        ShootingInvalidInputKind.INVALID_TOLERANCE,
        "Residual tolerances must be finite, >= 0.0, and not both zero: " +
          "absTol=${config.residualAbsTol}, relTol=${config.residualRelTol}",
      )
    }

    if (config.maxIterations < 1 || config.maxShots < 1 || config.maxRecoveryHalvings < 0 ||
      !config.initialProbeScale.isFinite() || config.initialProbeScale <= 0.0 ||
      (config.maxSecantStepMagnitude != null &&
        (!config.maxSecantStepMagnitude.isFinite() || config.maxSecantStepMagnitude <= 0.0)) ||
      !config.refinementToleranceFactor.isFinite() ||
      config.refinementToleranceFactor <= 0.0 || config.refinementToleranceFactor >= 1.0 ||
      !config.largeDerivativeWarningThreshold.isFinite() || config.largeDerivativeWarningThreshold <= 0.0 ||
      !config.highSensitivityWarningThreshold.isFinite() || config.highSensitivityWarningThreshold <= 0.0 ||
      !config.lowSensitivityWarningThreshold.isFinite() || config.lowSensitivityWarningThreshold <= 0.0
    ) {
      return ShootingFailure.InvalidInput(
        ShootingInvalidInputKind.INVALID_CONFIG_LIMIT,
        "Invalid ShootingBvpConfig limits, factors, or warning thresholds",
      )
    }

    when (backend) {
      is ShootingIvpBackend.AdaptiveDp54 -> {
        if (backend.config.absTol == 0.0 && backend.config.relTol == 0.0) {
          return ShootingFailure.InvalidInput(
            ShootingInvalidInputKind.INVALID_BACKEND_CONFIG,
            "AdaptiveDp54 backend requires at least one of absTol or relTol > 0.0",
          )
        }
      }
      is ShootingIvpBackend.Implicit -> {
        val comp = backend.config.copyComponentAbsTols()
        if (comp != null && comp.size != 2) {
          return ShootingFailure.InvalidInput(
            ShootingInvalidInputKind.INVALID_BACKEND_CONFIG,
            "Implicit backend componentAbsTols length (${comp.size}) must equal 2 for scalar 2nd-order BVP",
          )
        }
      }
    }
    return null
  }

  // ---------------------------------------------------------------------------
  // Internal run context & transactional state
  // ---------------------------------------------------------------------------

  private class ResidualEval(
    val residual: Double,
    val mB: Double,
    val sigmaB: Double,
    val boundaryScaleDirect: Double?,
    val lnBoundaryScale: Double,
    val effectiveTolerance: Double,
    val normalizedResidual: RatioValue,
    val lnRho: Double,
    val converged: Boolean,
  )

  private class ValidSample(
    val shotIndex: Int,
    val parameter: Double,
    val startState: OdeState,
    val endState: OdeState,
    val residual: Double,
    val mB: Double,
    val sigmaB: Double,
    val boundaryScaleDirect: Double?,
    val lnBoundaryScale: Double,
    val effectiveTolerance: Double,
    val normalizedResidual: RatioValue,
    val lnRho: Double,
    val converged: Boolean,
    val ivpStats: OdeStats,
    val implicitStats: ImplicitOdeStats?,
    val trajectory: OdeTrajectory?,
    val denseOutput: OdeDenseOutput?,
  ) {
    fun toEndpoint(): ShootingBracketEndpoint = ShootingBracketEndpoint(
      parameter = parameter,
      residual = residual,
      effectiveTolerance = effectiveTolerance,
      endState = endState,
    )

    fun toCandidate(keepTrajectory: Boolean): BvpCandidate = BvpCandidate(
      parameter = parameter,
      residual = residual,
      effectiveTolerance = effectiveTolerance,
      normalizedResidual = normalizedResidual,
      startState = startState,
      endState = endState,
      ivpStats = ivpStats,
      implicitStats = implicitStats,
      trajectory = if (keepTrajectory) trajectory else null,
      denseOutput = if (keepTrajectory) denseOutput else null,
    )
  }

  private class ShotResult(
    val outcome: ShootingShotOutcome,
    val validSample: ValidSample?,
    val ivpFailure: ShootingIvpFailure?,
    val detail: String?,
  )

  private sealed interface RecoveryStep {
    data class Converged(val sample: ValidSample) : RecoveryStep
    data class Valid(val sample: ValidSample, val usedRecovery: Boolean) : RecoveryStep
    data class Failed(val failure: ShootingFailure) : RecoveryStep
  }

  private sealed interface SecantProposal {
    data object Unavailable : SecantProposal
    data class Finite(val value: Double) : SecantProposal
  }

  private data class TrialProposal(val parameter: Double, val kind: ShootingShotKind)

  private class RunContext(
    val problem: ScalarBvpProblem,
    val xStart: Double,
    val xEnd: Double,
    val leftBc: BvpBoundaryCondition,
    val rightBc: BvpBoundaryCondition,
    val backend: ShootingIvpBackend,
    val backendKind: ShootingBackendKind,
    val parameterization: ShootingParameterization,
    val config: ShootingBvpConfig,
    val odeSystem: OdeSystem,
  ) {
    val shotHistory = ArrayList<ShootingShotRecord>()
    var iterationsPerformed: Int = 0
    var validShots: Int = 0
    var failedShots: Int = 0
    var recoveryShots: Int = 0
    var consecutiveSlowSecantShrinks: Int = 0

    // Chronological distinct valid primary shots (never contaminated by failed/refinement shots).
    var prevValid: ValidSample? = null
    var lastValid: ValidSample? = null

    // Valid sign-changing bracket (never contaminated by failed/refinement shots).
    var bracketLow: ValidSample? = null
    var bracketHigh: ValidSample? = null

    // Independent best candidate selected strictly by minimum normalized residual total order.
    var bestSample: ValidSample? = null

    var refinementCheck: ResidualRefinementCheck = ResidualRefinementCheck(
      status = ResidualRefinementStatus.NOT_REQUESTED,
      refinedResidual = null,
      refinedTolerance = null,
      residualDelta = null,
      normalizedRefinedResidual = null,
      normalizedDrift = null,
      tightenedAbsTol = null,
      tightenedRelTol = null,
      ivpFailure = null,
    )

    val totalShots: Int
      get() = shotHistory.size

    fun hasBracket(): Boolean = bracketLow != null && bracketHigh != null

    fun setBracket(s1: ValidSample, s2: ValidSample) {
      if (s1.parameter < s2.parameter) {
        bracketLow = s1
        bracketHigh = s2
      } else {
        bracketLow = s2
        bracketHigh = s1
      }
    }

    fun bracketSnapshot(): ShootingBracketSnapshot? {
      val lo = bracketLow ?: return null
      val hi = bracketHigh ?: return null
      return ShootingBracketSnapshot(lo.toEndpoint(), hi.toEndpoint())
    }

    fun isCancelledRequested(): Boolean = config.isCancelled?.invoke() == true ||
      (backend is ShootingIvpBackend.Implicit && backend.config.isCancelled?.invoke() == true)

    fun bestCandidateForFailure(): BvpCandidate? =
      bestSample?.toCandidate(keepTrajectory = config.retainBestTrajectory)

    fun cancelledFailure(detail: String): ShootingFailure.Cancelled = ShootingFailure.Cancelled(
      bestCandidate = bestCandidateForFailure(),
      diagnostics = buildDiagnostics(null),
      detail = detail,
    )

    fun shoot(parameter: Double, kind: ShootingShotKind): ShotResult {
      if (isCancelledRequested()) {
        return ShotResult(ShootingShotOutcome.CANCELLED, null, null, "Cancelled prior to shot")
      }
      val shotIndex = shotHistory.size + 1
      val isRecovery = kind == ShootingShotKind.RECOVERY_HALVE_TOWARD_ANCHOR ||
        kind == ShootingShotKind.RECOVERY_HALVE_TOWARD_OPPOSITE
      if (isRecovery) recoveryShots++

      val pNorm = MathTolerances.canonicalizeZero(parameter)
      val startState = buildInitialState(xStart, leftBc, parameterization, pNorm)
      if (startState == null || !startState.isFinite()) {
        failedShots++
        val detail = "Left-boundary state reconstruction produced non-finite value at s=$pNorm"
        shotHistory.add(
          ShootingShotRecord(
            shotIndex = shotIndex,
            parameter = pNorm,
            kind = kind,
            outcome = ShootingShotOutcome.FAILED_NON_FINITE_STATE,
            residual = null,
            effectiveTolerance = null,
            normalizedResidual = null,
            endState = null,
            ivpStats = null,
            ivpFailure = null,
            detail = detail,
          ),
        )
        return ShotResult(ShootingShotOutcome.FAILED_NON_FINITE_STATE, null, null, detail)
      }

      val y0 = startState.copyValues()
      var endState: OdeState? = null
      var odeStats: OdeStats? = null
      var implicitStats: ImplicitOdeStats? = null
      var trajectory: OdeTrajectory? = null
      var denseOutput: OdeDenseOutput? = null

      when (backend) {
        is ShootingIvpBackend.AdaptiveDp54 -> {
          when (val res = AdaptiveOdeSolver.solve(odeSystem, xStart, y0, xEnd, backend.config)) {
            is AnalysisResult.Err -> {
              failedShots++
              val wrapped = ShootingIvpFailure.Adaptive(res.failure)
              val detail = "Adaptive DP5(4) integration failed at s=$pNorm: ${res.failure}"
              shotHistory.add(
                ShootingShotRecord(
                  shotIndex = shotIndex,
                  parameter = pNorm,
                  kind = kind,
                  outcome = ShootingShotOutcome.FAILED_IVP,
                  residual = null,
                  effectiveTolerance = null,
                  normalizedResidual = null,
                  endState = null,
                  ivpStats = null,
                  ivpFailure = wrapped,
                  detail = detail,
                ),
              )
              return ShotResult(ShootingShotOutcome.FAILED_IVP, null, wrapped, detail)
            }
            is AnalysisResult.Ok -> {
              endState = res.value.finalState
              odeStats = res.value.stats
              trajectory = res.value.trajectory
              denseOutput = res.value.denseOutput
            }
          }
        }

        is ShootingIvpBackend.Implicit -> {
          val combinedCancel: (() -> Boolean)? = when {
            config.isCancelled == null && backend.config.isCancelled == null -> null
            config.isCancelled == null -> backend.config.isCancelled
            backend.config.isCancelled == null -> config.isCancelled
            else -> { { config.isCancelled.invoke() || backend.config.isCancelled.invoke() } }
          }
          val runConfig = if (combinedCancel === backend.config.isCancelled) {
            backend.config
          } else {
            copyImplicitConfig(backend.config, isCancelled = combinedCancel)
          }
          when (val res = ImplicitOdeSolver.solve(odeSystem, xStart, y0, xEnd, jacobian = null, config = runConfig)) {
            is ImplicitOdeResult.Err -> {
              val f = res.failure
              val wrapped = ShootingIvpFailure.Implicit(f)
              if (f is ImplicitOdeFailure.Cancelled) {
                val detail = "Implicit integration cancelled mid-shot at s=$pNorm"
                shotHistory.add(
                  ShootingShotRecord(
                    shotIndex = shotIndex,
                    parameter = pNorm,
                    kind = kind,
                    outcome = ShootingShotOutcome.CANCELLED,
                    residual = null,
                    effectiveTolerance = null,
                    normalizedResidual = null,
                    endState = null,
                    ivpStats = f.stats.toOdeStats(),
                    ivpFailure = wrapped,
                    detail = detail,
                  ),
                )
                return ShotResult(ShootingShotOutcome.CANCELLED, null, wrapped, detail)
              }
              failedShots++
              val failStats = extractImplicitOdeStats(f)?.toOdeStats()
              val detail = "Implicit integration failed at s=$pNorm: $f"
              shotHistory.add(
                ShootingShotRecord(
                  shotIndex = shotIndex,
                  parameter = pNorm,
                  kind = kind,
                  outcome = ShootingShotOutcome.FAILED_IVP,
                  residual = null,
                  effectiveTolerance = null,
                  normalizedResidual = null,
                  endState = null,
                  ivpStats = failStats,
                  ivpFailure = wrapped,
                  detail = detail,
                ),
              )
              return ShotResult(ShootingShotOutcome.FAILED_IVP, null, wrapped, detail)
            }
            is ImplicitOdeResult.Ok -> {
              endState = res.value.finalState
              implicitStats = res.value.stats
              odeStats = res.value.stats.toOdeStats()
              trajectory = res.value.trajectory
            }
          }
        }
      }

      val terminal = endState
      val stats = odeStats
      if (!terminal.isFinite() || terminal.dimension != 2) {
        failedShots++
        val detail = "IVP returned non-finite terminal state at s=$pNorm"
        shotHistory.add(
          ShootingShotRecord(
            shotIndex = shotIndex,
            parameter = pNorm,
            kind = kind,
            outcome = ShootingShotOutcome.FAILED_NON_FINITE_STATE,
            residual = null,
            effectiveTolerance = null,
            normalizedResidual = null,
            endState = null,
            ivpStats = stats,
            ivpFailure = null,
            detail = detail,
          ),
        )
        return ShotResult(ShootingShotOutcome.FAILED_NON_FINITE_STATE, null, null, detail)
      }

      val eval = evaluateResidual(
        rightBc = rightBc,
        yB = terminal[0],
        yPrimeB = terminal[1],
        tauA = config.residualAbsTol,
        tauR = config.residualRelTol,
      )
      if (eval == null) {
        failedShots++
        val detail = "Terminal residual or effective tolerance was non-finite / unrepresentable at s=$pNorm"
        shotHistory.add(
          ShootingShotRecord(
            shotIndex = shotIndex,
            parameter = pNorm,
            kind = kind,
            outcome = ShootingShotOutcome.FAILED_NON_FINITE_RESIDUAL,
            residual = null,
            effectiveTolerance = null,
            normalizedResidual = null,
            endState = terminal,
            ivpStats = stats,
            ivpFailure = null,
            detail = detail,
          ),
        )
        return ShotResult(ShootingShotOutcome.FAILED_NON_FINITE_RESIDUAL, null, null, detail)
      }

      validShots++
      val outcome = if (eval.converged) ShootingShotOutcome.CONVERGED else ShootingShotOutcome.ACCEPTED_INTERIOR
      shotHistory.add(
        ShootingShotRecord(
          shotIndex = shotIndex,
          parameter = pNorm,
          kind = kind,
          outcome = outcome,
          residual = eval.residual,
          effectiveTolerance = eval.effectiveTolerance,
          normalizedResidual = eval.normalizedResidual,
          endState = terminal,
          ivpStats = stats,
          ivpFailure = null,
        ),
      )

      val sample = ValidSample(
        shotIndex = shotIndex,
        parameter = pNorm,
        startState = startState,
        endState = terminal,
        residual = eval.residual,
        mB = eval.mB,
        sigmaB = eval.sigmaB,
        boundaryScaleDirect = eval.boundaryScaleDirect,
        lnBoundaryScale = eval.lnBoundaryScale,
        effectiveTolerance = eval.effectiveTolerance,
        normalizedResidual = eval.normalizedResidual,
        lnRho = eval.lnRho,
        converged = eval.converged,
        ivpStats = stats,
        implicitStats = implicitStats,
        trajectory = trajectory,
        denseOutput = denseOutput,
      )

      // Only primary shots update chronological sensitivity window and bestCandidate.
      if (kind != ShootingShotKind.REFINEMENT_CHECK) {
        recordPrimaryValidSample(sample)
      }
      return ShotResult(outcome, sample, null, null)
    }

    private fun recordPrimaryValidSample(sample: ValidSample) {
      val currentLast = lastValid
      if (currentLast == null) {
        lastValid = sample
      } else if (sample.parameter != currentLast.parameter) {
        prevValid = currentLast
        lastValid = sample
      } else {
        // Repeated parameter value: preserve prevValid so distinctness invariant holds.
        lastValid = sample
      }

      val currentBest = bestSample
      if (currentBest == null || isStrictlyBetterCandidate(sample, currentBest)) {
        bestSample = sample
      }
    }

    private fun isStrictlyBetterCandidate(cand: ValidSample, best: ValidSample): Boolean {
      val candZero = if (cand.residual == 0.0) 0 else 1
      val bestZero = if (best.residual == 0.0) 0 else 1
      if (candZero != bestZero) return candZero < bestZero

      val candPosTol = if (cand.effectiveTolerance > 0.0) 0 else 1
      val bestPosTol = if (best.effectiveTolerance > 0.0) 0 else 1
      if (candPosTol != bestPosTol) return candPosTol < bestPosTol

      if (cand.lnRho != best.lnRho) return cand.lnRho < best.lnRho
      val candAbsR = abs(cand.residual)
      val bestAbsR = abs(best.residual)
      if (candAbsR != bestAbsR) return candAbsR < bestAbsR
      return cand.shotIndex < best.shotIndex
    }

    fun shootWithRecovery(
      initialParam: Double,
      kind: ShootingShotKind,
      anchorSample: ValidSample,
    ): RecoveryStep {
      val firstAttempt = shoot(initialParam, kind)
      if (firstAttempt.outcome == ShootingShotOutcome.CANCELLED) {
        return RecoveryStep.Failed(cancelledFailure("Cancelled during shot at s=$initialParam"))
      }
      firstAttempt.validSample?.let {
        return if (it.converged) RecoveryStep.Converged(it) else RecoveryStep.Valid(it, usedRecovery = false)
      }

      var recoveriesUsed = 0
      var activeAnchor = anchorSample
      var lastFailedParam = MathTolerances.canonicalizeZero(initialParam)
      var lastOutcome = firstAttempt.outcome
      var lastIvpFailure = firstAttempt.ivpFailure
      var switchedToOpposite = false
      val originalFailedParam = lastFailedParam

      while (recoveriesUsed < config.maxRecoveryHalvings) {
        if (isCancelledRequested()) {
          return RecoveryStep.Failed(cancelledFailure("Cancelled during shot recovery"))
        }
        if (totalShots >= config.maxShots) {
          return RecoveryStep.Failed(
            ShootingFailure.LimitExceeded(
              limitKind = ShootingLimitKind.MAX_SHOTS,
              observed = totalShots,
              limit = config.maxShots,
              bestCandidate = bestCandidateForFailure(),
              diagnostics = buildDiagnostics(null),
              detail = "Shot budget (${config.maxShots}) exhausted during recovery halving",
            ),
          )
        }

        val mid = safeMidpoint(activeAnchor.parameter, lastFailedParam)
        val inBounds = mid in config.parameterLowerBound..config.parameterUpperBound
        val insideBracket = !hasBracket() ||
          (mid > bracketLow!!.parameter && mid < bracketHigh!!.parameter)
        val collapsed = mid == activeAnchor.parameter || mid == lastFailedParam || !inBounds || !insideBracket

        if (collapsed) {
          if (hasBracket() && !switchedToOpposite) {
            val lo = bracketLow!!
            val hi = bracketHigh!!
            val opposite = when {
              activeAnchor.parameter == lo.parameter -> hi
              activeAnchor.parameter == hi.parameter -> lo
              abs(originalFailedParam - lo.parameter) < abs(originalFailedParam - hi.parameter) -> hi
              else -> lo
            }
            if (opposite.parameter != activeAnchor.parameter) {
              activeAnchor = opposite
              lastFailedParam = originalFailedParam
              switchedToOpposite = true
              continue
            }
          }
          if (!inBounds || mid == config.parameterLowerBound || mid == config.parameterUpperBound) {
            return RecoveryStep.Failed(
              ShootingFailure.ParameterBoundsExhausted(
                attemptedParameter = mid,
                boundSide = determineExhaustedSide(activeAnchor.parameter, config),
                bestCandidate = bestCandidateForFailure()!!,
                diagnostics = buildDiagnostics(null),
                detail = "Recovery midpoint collapsed against parameter bounds after failed shot at s=$originalFailedParam",
              ),
            )
          }
          return RecoveryStep.Failed(
            ShootingFailure.ShotRecoveryExhausted(
              failedParameter = lastFailedParam,
              lastShotOutcome = lastOutcome,
              lastIvpFailure = lastIvpFailure,
              recoveriesAttempted = recoveriesUsed,
              bestCandidate = bestCandidateForFailure()!!,
              diagnostics = buildDiagnostics(null),
              detail = "Recovery midpoint collapsed before finding a valid shot from s=$originalFailedParam",
            ),
          )
        }

        val recKind = if (switchedToOpposite) {
          ShootingShotKind.RECOVERY_HALVE_TOWARD_OPPOSITE
        } else {
          ShootingShotKind.RECOVERY_HALVE_TOWARD_ANCHOR
        }
        recoveriesUsed++
        val recResult = shoot(mid, recKind)
        if (recResult.outcome == ShootingShotOutcome.CANCELLED) {
          return RecoveryStep.Failed(cancelledFailure("Cancelled during recovery shot at s=$mid"))
        }
        recResult.validSample?.let {
          return if (it.converged) RecoveryStep.Converged(it) else RecoveryStep.Valid(it, usedRecovery = true)
        }
        lastFailedParam = mid
        lastOutcome = recResult.outcome
        lastIvpFailure = recResult.ivpFailure
      }

      return RecoveryStep.Failed(
        ShootingFailure.ShotRecoveryExhausted(
          failedParameter = lastFailedParam,
          lastShotOutcome = lastOutcome,
          lastIvpFailure = lastIvpFailure,
          recoveriesAttempted = recoveriesUsed,
          bestCandidate = bestCandidateForFailure()!!,
          diagnostics = buildDiagnostics(null),
          detail = "Exhausted maxRecoveryHalvings (${config.maxRecoveryHalvings}) after failed shot at s=$originalFailedParam",
        ),
      )
    }

    fun finishConverged(primary: ValidSample): ShootingResult<BvpSolution> {
      if (!config.verifyResidualRefinement) {
        val candidate = primary.toCandidate(keepTrajectory = true)
        val diag = buildDiagnostics(
          terminationReason = ShootingTerminationReason.CONVERGED_RESIDUAL,
          reportedSample = primary,
        )
        return ShootingResult.Ok(BvpSolution(candidate, diag))
      }

      val factor = config.refinementToleranceFactor
      val tightResult = buildTightenedBackend(backend, factor)
      if (tightResult == null) {
        refinementCheck = ResidualRefinementCheck(
          status = ResidualRefinementStatus.SKIPPED_AT_FLOOR,
          refinedResidual = null,
          refinedTolerance = null,
          residualDelta = null,
          normalizedRefinedResidual = null,
          normalizedDrift = null,
          tightenedAbsTol = null,
          tightenedRelTol = null,
          ivpFailure = null,
        )
        val candidate = primary.toCandidate(keepTrajectory = true)
        val diag = buildDiagnostics(
          terminationReason = ShootingTerminationReason.CONVERGED_RESIDUAL_REFINEMENT_SKIPPED_AT_FLOOR,
          reportedSample = primary,
        )
        return ShootingResult.Ok(BvpSolution(candidate, diag))
      }

      if (isCancelledRequested()) {
        refinementCheck = ResidualRefinementCheck(
          status = ResidualRefinementStatus.CANCELLED,
          refinedResidual = null,
          refinedTolerance = null,
          residualDelta = null,
          normalizedRefinedResidual = null,
          normalizedDrift = null,
          tightenedAbsTol = tightResult.tightAbsTol,
          tightenedRelTol = tightResult.tightRelTol,
          ivpFailure = null,
        )
        return ShootingResult.Err(cancelledFailure("Cancelled before optional residual refinement check"))
      }

      if (totalShots >= config.maxShots) {
        return ShootingResult.Err(
          ShootingFailure.LimitExceeded(
            limitKind = ShootingLimitKind.MAX_SHOTS,
            observed = totalShots,
            limit = config.maxShots,
            bestCandidate = bestCandidateForFailure(),
            diagnostics = buildDiagnostics(null),
            detail = "Shot budget (${config.maxShots}) exhausted before optional residual refinement check",
          ),
        )
      }

      val refShot = shootRefinement(primary.parameter, tightResult.backend)
      if (refShot.outcome == ShootingShotOutcome.CANCELLED) {
        refinementCheck = ResidualRefinementCheck(
          status = ResidualRefinementStatus.CANCELLED,
          refinedResidual = null,
          refinedTolerance = null,
          residualDelta = null,
          normalizedRefinedResidual = null,
          normalizedDrift = null,
          tightenedAbsTol = tightResult.tightAbsTol,
          tightenedRelTol = tightResult.tightRelTol,
          ivpFailure = refShot.ivpFailure,
        )
        return ShootingResult.Err(cancelledFailure("Cancelled during optional residual refinement check"))
      }

      val refSample = refShot.validSample
      if (refSample == null) {
        val check = ResidualRefinementCheck(
          status = ResidualRefinementStatus.FAILED_INTEGRATION,
          refinedResidual = null,
          refinedTolerance = null,
          residualDelta = null,
          normalizedRefinedResidual = null,
          normalizedDrift = null,
          tightenedAbsTol = tightResult.tightAbsTol,
          tightenedRelTol = tightResult.tightRelTol,
          ivpFailure = refShot.ivpFailure,
        )
        refinementCheck = check
        return ShootingResult.Err(
          ShootingFailure.RefinementCheckFailed(
            primaryCandidate = primary.toCandidate(keepTrajectory = config.retainBestTrajectory),
            refinementCheck = check,
            diagnostics = buildDiagnostics(null, reportedSample = primary),
            detail = refShot.detail ?: "Refinement check integration failed",
          ),
        )
      }

      val rawDelta = abs(refSample.residual - primary.residual)
      val delta = if (rawDelta.isFinite()) MathTolerances.canonicalizeZero(rawDelta) else null
      val driftRatio: RatioValue = when {
        delta == null -> RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
        refSample.effectiveTolerance == 0.0 -> RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
        delta == 0.0 -> RatioValue.Defined(0.0)
        else -> {
          val q = delta / refSample.effectiveTolerance
          if (q.isFinite()) {
            RatioValue.Defined(MathTolerances.canonicalizeZero(q))
          } else {
            RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
          }
        }
      }

      if (refSample.converged) {
        refinementCheck = ResidualRefinementCheck(
          status = ResidualRefinementStatus.PASSED,
          refinedResidual = refSample.residual,
          refinedTolerance = refSample.effectiveTolerance,
          residualDelta = delta,
          normalizedRefinedResidual = refSample.normalizedResidual,
          normalizedDrift = driftRatio,
          tightenedAbsTol = tightResult.tightAbsTol,
          tightenedRelTol = tightResult.tightRelTol,
          ivpFailure = null,
        )
        val candidate = primary.toCandidate(keepTrajectory = true)
        val diag = buildDiagnostics(
          terminationReason = ShootingTerminationReason.CONVERGED_RESIDUAL_WITH_REFINEMENT,
          reportedSample = primary,
        )
        return ShootingResult.Ok(BvpSolution(candidate, diag))
      } else {
        val check = ResidualRefinementCheck(
          status = ResidualRefinementStatus.FAILED_TOLERANCE,
          refinedResidual = refSample.residual,
          refinedTolerance = refSample.effectiveTolerance,
          residualDelta = delta,
          normalizedRefinedResidual = refSample.normalizedResidual,
          normalizedDrift = driftRatio,
          tightenedAbsTol = tightResult.tightAbsTol,
          tightenedRelTol = tightResult.tightRelTol,
          ivpFailure = null,
        )
        refinementCheck = check
        return ShootingResult.Err(
          ShootingFailure.RefinementCheckFailed(
            primaryCandidate = primary.toCandidate(keepTrajectory = config.retainBestTrajectory),
            refinementCheck = check,
            diagnostics = buildDiagnostics(null, reportedSample = primary),
            detail = "Refined shot residual ${refSample.residual} exceeded tolerance ${refSample.effectiveTolerance}",
          ),
        )
      }
    }

    private fun shootRefinement(parameter: Double, refBackend: ShootingIvpBackend): ShotResult {
      val savedCtx = RunContext(
        problem = problem,
        xStart = xStart,
        xEnd = xEnd,
        leftBc = leftBc,
        rightBc = rightBc,
        backend = refBackend,
        backendKind = backendKind,
        parameterization = parameterization,
        config = config,
        odeSystem = odeSystem,
      )
      // Pre-seed history size so shotIndex continues monotonically across primary + refinement.
      val refShotIndex = shotHistory.size + 1
      val result = savedCtx.shoot(parameter, ShootingShotKind.REFINEMENT_CHECK)
      val rec = savedCtx.shotHistory.firstOrNull()
      if (rec != null) {
        shotHistory.add(rec.copy(shotIndex = refShotIndex))
        when (rec.outcome) {
          ShootingShotOutcome.CONVERGED, ShootingShotOutcome.ACCEPTED_INTERIOR -> validShots++
          ShootingShotOutcome.FAILED_IVP,
          ShootingShotOutcome.FAILED_NON_FINITE_STATE,
          ShootingShotOutcome.FAILED_NON_FINITE_RESIDUAL,
          -> failedShots++
          ShootingShotOutcome.CANCELLED -> Unit
        }
      }
      return result
    }

    fun buildDiagnostics(
      terminationReason: ShootingTerminationReason?,
      reportedSample: ValidSample? = bestSample,
    ): ShootingDiagnostics {
      val warnings = LinkedHashSet<ShootingWarning>()

      val termScaleRatio: RatioValue? = if (reportedSample != null) {
        val (ay, ayp, rIvp) = when (backend) {
          is ShootingIvpBackend.AdaptiveDp54 ->
            Triple(backend.config.absTol, backend.config.absTol, backend.config.relTol)
          is ShootingIvpBackend.Implicit ->
            Triple(backend.config.absTolAt(0), backend.config.absTolAt(1), backend.config.relTol)
        }
        computeTerminalScaleRatio(
          rightBc = rightBc,
          yB = reportedSample.endState[0],
          yPrimeB = reportedSample.endState[1],
          absTolY = ay,
          absTolYPrime = ayp,
          relTol = rIvp,
          tolEff = reportedSample.effectiveTolerance,
        )
      } else {
        null
      }

      if ((termScaleRatio is RatioValue.Defined && termScaleRatio.value > 1.0) ||
        (termScaleRatio is RatioValue.Undefined && termScaleRatio.reason == UndefinedRatioReason.OVERFLOW)
      ) {
        warnings.add(ShootingWarning.TERMINAL_IVP_SCALE_EXCEEDS_RESIDUAL_TOL)
      }

      val sensitivity = computeSensitivityDiagnostic(warnings)
      if (refinementCheck.status == ResidualRefinementStatus.SKIPPED_AT_FLOOR) {
        warnings.add(ShootingWarning.REFINEMENT_SKIPPED_AT_FLOOR)
      }

      return ShootingDiagnostics(
        backend = backendKind,
        parameterization = parameterization,
        terminationReason = terminationReason,
        iterationsPerformed = iterationsPerformed,
        totalShots = totalShots,
        validShots = validShots,
        failedShots = failedShots,
        recoveryShots = recoveryShots,
        terminalToleranceScaleRatio = termScaleRatio,
        sensitivity = sensitivity,
        refinementCheck = refinementCheck,
        activeBracket = bracketSnapshot(),
        warnings = warnings,
        shotHistory = shotHistory,
      )
    }

    private fun computeSensitivityDiagnostic(
      warnings: MutableSet<ShootingWarning>,
    ): ShootingSensitivityDiagnostic {
      val p = prevValid
      val q = lastValid
      if (p == null || q == null) {
        return ShootingSensitivityDiagnostic(
          status = SensitivityStatus.INSUFFICIENT_SHOTS,
          referenceParameter = p?.parameter,
          finalParameter = q?.parameter,
          parameterDifference = null,
          residualDifference = null,
          secantDerivative = null,
          normalizedSensitivity = null,
          estimatedParameterShiftAtTol = null,
          boundaryScale = q?.boundaryScaleDirect,
        )
      }

      val ds = q.parameter - p.parameter
      val dR = q.residual - p.residual
      if (!ds.isFinite() || !dR.isFinite()) {
        warnings.add(ShootingWarning.SENSITIVITY_UNAVAILABLE_NON_FINITE)
        return ShootingSensitivityDiagnostic(
          status = SensitivityStatus.NON_FINITE_OR_OVERFLOW,
          referenceParameter = p.parameter,
          finalParameter = q.parameter,
          parameterDifference = if (ds.isFinite()) ds else null,
          residualDifference = if (dR.isFinite()) dR else null,
          secantDerivative = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
          normalizedSensitivity = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
          estimatedParameterShiftAtTol = null,
          boundaryScale = q.boundaryScaleDirect,
        )
      }

      if (ds == 0.0) {
        warnings.add(ShootingWarning.SENSITIVITY_UNAVAILABLE_NON_FINITE)
        return ShootingSensitivityDiagnostic(
          status = SensitivityStatus.ZERO_PARAMETER_DIFFERENCE,
          referenceParameter = p.parameter,
          finalParameter = q.parameter,
          parameterDifference = 0.0,
          residualDifference = dR,
          secantDerivative = RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR),
          normalizedSensitivity = RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR),
          estimatedParameterShiftAtTol = null,
          boundaryScale = q.boundaryScaleDirect,
        )
      }

      if (dR == 0.0) {
        val normSens: RatioValue = if (q.mB > 0.0) {
          RatioValue.Defined(0.0)
        } else {
          RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
        }
        warnings.add(ShootingWarning.NEAR_ZERO_SENSITIVITY)
        return ShootingSensitivityDiagnostic(
          status = SensitivityStatus.ZERO_RESIDUAL_DIFFERENCE,
          referenceParameter = p.parameter,
          finalParameter = q.parameter,
          parameterDifference = ds,
          residualDifference = 0.0,
          secantDerivative = RatioValue.Defined(0.0),
          normalizedSensitivity = normSens,
          estimatedParameterShiftAtTol = RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR),
          boundaryScale = q.boundaryScaleDirect,
        )
      }

      val deriv = dR / ds
      if (!deriv.isFinite()) {
        warnings.add(ShootingWarning.SENSITIVITY_UNAVAILABLE_NON_FINITE)
        return ShootingSensitivityDiagnostic(
          status = SensitivityStatus.NON_FINITE_OR_OVERFLOW,
          referenceParameter = p.parameter,
          finalParameter = q.parameter,
          parameterDifference = ds,
          residualDifference = dR,
          secantDerivative = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
          normalizedSensitivity = RatioValue.Undefined(UndefinedRatioReason.OVERFLOW),
          estimatedParameterShiftAtTol = null,
          boundaryScale = q.boundaryScaleDirect,
        )
      }

      val derivRatio = RatioValue.Defined(MathTolerances.canonicalizeZero(deriv))
      if (abs(deriv) >= config.largeDerivativeWarningThreshold) {
        warnings.add(ShootingWarning.LARGE_RAW_DERIVATIVE)
      }

      val sScale = max(abs(p.parameter), abs(q.parameter))
      val normSens: RatioValue = if (q.mB == 0.0) {
        RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
      } else {
        val lnKappa = ln(abs(dR)) + ln(sScale) - ln(abs(ds)) - q.lnBoundaryScale
        when {
          lnKappa > LN_MAX_D -> RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
          lnKappa < LN_MIN_D -> RatioValue.Defined(0.0)
          else -> {
            val k = exp(lnKappa)
            if (k.isFinite()) RatioValue.Defined(MathTolerances.canonicalizeZero(k))
            else RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
          }
        }
      }

      if ((normSens is RatioValue.Defined && normSens.value >= config.highSensitivityWarningThreshold) ||
        (normSens is RatioValue.Undefined && normSens.reason == UndefinedRatioReason.OVERFLOW && q.mB > 0.0)
      ) {
        warnings.add(ShootingWarning.HIGH_NORMALIZED_SENSITIVITY)
      }
      if (normSens is RatioValue.Defined && normSens.value <= config.lowSensitivityWarningThreshold) {
        warnings.add(ShootingWarning.NEAR_ZERO_SENSITIVITY)
      }

      val shift: RatioValue = if (q.effectiveTolerance == 0.0) {
        RatioValue.Defined(0.0)
      } else {
        val lnShift = ln(q.effectiveTolerance) + ln(abs(ds)) - ln(abs(dR))
        when {
          lnShift > LN_MAX_D -> RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
          lnShift < LN_MIN_D -> RatioValue.Defined(0.0)
          else -> {
            val v = exp(lnShift)
            if (v.isFinite()) RatioValue.Defined(MathTolerances.canonicalizeZero(v))
            else RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
          }
        }
      }

      return ShootingSensitivityDiagnostic(
        status = SensitivityStatus.AVAILABLE,
        referenceParameter = p.parameter,
        finalParameter = q.parameter,
        parameterDifference = ds,
        residualDifference = dR,
        secantDerivative = derivRatio,
        normalizedSensitivity = normSens,
        estimatedParameterShiftAtTol = shift,
        boundaryScale = q.boundaryScaleDirect,
      )
    }
  }

  private data class TightenedBackend(
    val backend: ShootingIvpBackend,
    val tightAbsTol: Double,
    val tightRelTol: Double,
  )

  private fun tightenTol(value: Double, floor: Double, factor: Double): Double =
    if (value > floor) max(floor, value * factor) else value

  private fun buildTightenedBackend(
    backend: ShootingIvpBackend,
    factor: Double,
  ): TightenedBackend? = when (backend) {
    is ShootingIvpBackend.AdaptiveDp54 -> {
      val cfg = backend.config
      val tAbs = tightenTol(cfg.absTol, MIN_REFINED_ABS_TOL, factor)
      val tRel = tightenTol(cfg.relTol, MIN_REFINED_REL_TOL, factor)
      if (tAbs == cfg.absTol && tRel == cfg.relTol) {
        null
      } else {
        TightenedBackend(
          backend = ShootingIvpBackend.AdaptiveDp54(
            cfg.copy(
              absTol = tAbs,
              relTol = tRel,
              recordTrajectory = false,
              buildDenseOutput = false,
            ),
          ),
          tightAbsTol = tAbs,
          tightRelTol = tRel,
        )
      }
    }

    is ShootingIvpBackend.Implicit -> {
      val cfg = backend.config
      val tAbs = tightenTol(cfg.absTol, MIN_REFINED_ABS_TOL, factor)
      val tRel = tightenTol(cfg.relTol, MIN_REFINED_REL_TOL, factor)
      val origComp = cfg.copyComponentAbsTols()
      var compChanged = false
      val tightComp = origComp?.let { arr ->
        DoubleArray(arr.size) { i ->
          val tightened = tightenTol(arr[i], MIN_REFINED_ABS_TOL, factor)
          if (tightened < arr[i]) compChanged = true
          tightened
        }
      }
      if (tAbs == cfg.absTol && tRel == cfg.relTol && !compChanged) {
        null
      } else {
        TightenedBackend(
          backend = ShootingIvpBackend.Implicit(
            copyImplicitConfig(
              cfg,
              absTol = tAbs,
              relTol = tRel,
              componentAbsTols = tightComp,
              recordTrajectory = false,
            ),
          ),
          tightAbsTol = tAbs,
          tightRelTol = tRel,
        )
      }
    }
  }

  private fun copyImplicitConfig(
    cfg: ImplicitOdeConfig,
    absTol: Double = cfg.absTol,
    relTol: Double = cfg.relTol,
    componentAbsTols: DoubleArray? = cfg.copyComponentAbsTols(),
    recordTrajectory: Boolean = cfg.recordTrajectory,
    isCancelled: (() -> Boolean)? = cfg.isCancelled,
  ): ImplicitOdeConfig = ImplicitOdeConfig(
    method = cfg.method,
    absTol = absTol,
    relTol = relTol,
    componentAbsTols = componentAbsTols,
    errorNorm = cfg.errorNorm,
    initialStepSize = cfg.initialStepSize,
    minStepSize = cfg.minStepSize,
    maxStepSize = cfg.maxStepSize,
    maxSteps = cfg.maxSteps,
    maxRhsEvaluations = cfg.maxRhsEvaluations,
    maxJacobianEvaluations = cfg.maxJacobianEvaluations,
    maxLuFactorizations = cfg.maxLuFactorizations,
    maxLinearSolves = cfg.maxLinearSolves,
    maxConsecutiveRejections = cfg.maxConsecutiveRejections,
    safetyFactor = cfg.safetyFactor,
    minScaleFactor = cfg.minScaleFactor,
    maxScaleFactor = cfg.maxScaleFactor,
    newtonFailureScaleFactor = cfg.newtonFailureScaleFactor,
    recordTrajectory = recordTrajectory,
    jacobian = cfg.jacobian,
    newton = cfg.newton,
    isCancelled = isCancelled,
  )

  private fun extractImplicitOdeStats(failure: ImplicitOdeFailure): ImplicitOdeStats? = when (failure) {
    is ImplicitOdeFailure.NonFiniteOutput -> failure.stats
    is ImplicitOdeFailure.LinearAlgebra -> failure.stats
    is ImplicitOdeFailure.NonlinearSolveFailed -> failure.stats
    is ImplicitOdeFailure.StepSizeUnderflow -> failure.stats
    is ImplicitOdeFailure.LimitExceeded -> failure.stats
    is ImplicitOdeFailure.Cancelled -> failure.stats
    else -> null
  }
}
