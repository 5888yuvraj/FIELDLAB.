package com.example.physics.math

import kotlin.math.abs

/** Fixed-step explicit Runge–Kutta methods with exact order and per-step evaluation metadata. */
enum class ExplicitRkMethod(
  val order: Int,
  val evaluationsPerStep: Int,
) {
  /** Forward Euler (1st order, `N` RHS evaluations for `N` steps). */
  EULER(order = 1, evaluationsPerStep = 1),

  /** Canonical Heun / explicit trapezoidal RK2 (2nd order, `2N` RHS evaluations for `N` steps). */
  HEUN(order = 2, evaluationsPerStep = 2),

  /** Classical fourth-order Runge–Kutta (4th order, `4N` RHS evaluations for `N` steps). */
  RK4(order = 4, evaluationsPerStep = 4),
}

/**
 * Pure-Kotlin fixed-step and stability-substepped explicit Runge–Kutta solvers (`EULER`, `HEUN`,
 * `RK4`) supporting both forward (`tEnd > t0`) and backward (`tEnd < t0`) integration.
 *
 * Design guarantees:
 * - Zero Android, Compose, or domain-engine dependencies.
 * - Preallocated scratch buffers with callback isolation (`stageState.copyInto(callbackIn)` before
 *   every user RHS invocation).
 * - Exact endpoint pinning at canonicalized `tEnd`, atomic failure on floating-point spacing
 *   collapse, and zero-span short-circuiting with `0` RHS evaluations.
 */
object ExplicitRungeKutta {
  /**
   * Integrates `dy/dt = system(t, y)` from `(t0, y0)` to `tEnd` using [config.stepCount] fixed
   * steps of [method].
   */
  fun solve(
    system: OdeSystem,
    t0: Double,
    y0: DoubleArray,
    tEnd: Double,
    method: ExplicitRkMethod = ExplicitRkMethod.RK4,
    config: OdeStepConfig,
  ): AnalysisResult<OdeIntegrationResult> {
    val (t0Norm, tEndNorm) = when (val v = validateOdeInputs(t0, y0, tEnd)) {
      is AnalysisResult.Err -> return v
      is AnalysisResult.Ok -> v.value
    }

    val dim = y0.size
    if (tEndNorm == t0Norm) {
      val finalState = OdeState(t0Norm, y0)
      val trajectory = if (config.recordTrajectory) {
        OdeTrajectory(doubleArrayOf(t0Norm), arrayOf(y0))
      } else {
        null
      }
      val stats = OdeStats(
        acceptedSteps = 0,
        rejectedSteps = 0,
        rhsEvaluations = 0L,
        initialStepSizeUsed = 0.0,
        lastStepSize = 0.0,
        minAcceptedStepSize = 0.0,
        maxAcceptedStepSize = 0.0,
      )
      return AnalysisResult.Ok(OdeIntegrationResult(finalState, stats, trajectory))
    }

    val span = tEndNorm - t0Norm
    if (!span.isFinite()) {
      return AnalysisResult.Err(
        AnalysisFailure.NonFiniteOutput("Time span (tEnd - t0) overflowed: $tEndNorm - $t0Norm"),
      )
    }
    val dir = if (span > 0.0) 1.0 else -1.0
    val stepCount = config.stepCount
    val hNominal = span / stepCount.toDouble()
    if (!hNominal.isFinite() || hNominal == 0.0) {
      return AnalysisResult.Err(
        AnalysisFailure.LimitExceeded("Step size underflowed or overflowed for span=$span, stepCount=$stepCount"),
      )
    }

    val buffers = RkScratch(dim)
    val y = y0.copyOf()
    val times = if (config.recordTrajectory) DoubleArray(stepCount + 1) else null
    val states = if (config.recordTrajectory) Array(stepCount + 1) { DoubleArray(dim) } else null
    if (times != null && states != null) {
      times[0] = t0Norm
      y.copyInto(states[0])
    }

    var evals = 0L
    var initialStepMag = 0.0
    var lastStepMag = 0.0
    var minStepMag = Double.POSITIVE_INFINITY
    var maxStepMag = 0.0

    var tCurr = t0Norm
    for (k in 0 until stepCount) {
      val tNext = if (k == stepCount - 1) {
        tEndNorm
      } else {
        MathTolerances.canonicalizeZero(t0Norm + (k + 1).toDouble() * hNominal)
      }
      val hStep = tNext - tCurr
      if (!hStep.isFinite() || hStep * dir <= 0.0) {
        return AnalysisResult.Err(
          AnalysisFailure.LimitExceeded(
            "Floating-point time spacing collapsed at step $k (tCurr=$tCurr, tNext=$tNext)",
          ),
        )
      }

      val stepEval = advanceOneStep(system, method, tCurr, hStep, y, buffers)
      evals += stepEval.evalCount
      if (stepEval.failure != null) {
        return AnalysisResult.Err(stepEval.failure)
      }

      val hMag = abs(hStep)
      if (k == 0) initialStepMag = hMag
      lastStepMag = hMag
      if (hMag < minStepMag) minStepMag = hMag
      if (hMag > maxStepMag) maxStepMag = hMag

      tCurr = tNext
      if (times != null && states != null) {
        times[k + 1] = tCurr
        y.copyInto(states[k + 1])
      }
    }

    val finalState = OdeState(tEndNorm, y)
    val trajectory = if (times != null && states != null) OdeTrajectory(times, states) else null
    val stats = OdeStats(
      acceptedSteps = stepCount,
      rejectedSteps = 0,
      rhsEvaluations = evals,
      initialStepSizeUsed = MathTolerances.canonicalizeZero(initialStepMag),
      lastStepSize = MathTolerances.canonicalizeZero(lastStepMag),
      minAcceptedStepSize = MathTolerances.canonicalizeZero(minStepMag),
      maxAcceptedStepSize = MathTolerances.canonicalizeZero(maxStepMag),
    )
    return AnalysisResult.Ok(OdeIntegrationResult(finalState, stats, trajectory))
  }

  /**
   * Integrates `dy/dt = system(t, y)` over [config.outerStepCount] outer intervals while subdividing
   * each interval via [StabilityDiagnostics.safeSubstepCount] so that
   * `rate * |hSub| <= config.maxAdvancePerSubstep`.
   *
   * Recorded trajectories (when enabled) store outer-step samples only.
   * Total RHS evaluations equal `method.evaluationsPerStep * S`, where `S` is the total number of
   * substeps executed across all outer intervals.
   */
  fun solveSubstepped(
    system: OdeSystem,
    t0: Double,
    y0: DoubleArray,
    tEnd: Double,
    rate: Double,
    method: ExplicitRkMethod = ExplicitRkMethod.RK4,
    config: SubstepConfig,
  ): AnalysisResult<OdeIntegrationResult> {
    val (t0Norm, tEndNorm) = when (val v = validateOdeInputs(t0, y0, tEnd)) {
      is AnalysisResult.Err -> return v
      is AnalysisResult.Ok -> v.value
    }
    if (!rate.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("rate must be finite, got $rate"))
    }
    if (rate < 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("rate must be >= 0.0, got $rate"))
    }

    val dim = y0.size
    if (tEndNorm == t0Norm) {
      val finalState = OdeState(t0Norm, y0)
      val trajectory = if (config.recordTrajectory) {
        OdeTrajectory(doubleArrayOf(t0Norm), arrayOf(y0))
      } else {
        null
      }
      val stats = OdeStats(
        acceptedSteps = 0,
        rejectedSteps = 0,
        rhsEvaluations = 0L,
        initialStepSizeUsed = 0.0,
        lastStepSize = 0.0,
        minAcceptedStepSize = 0.0,
        maxAcceptedStepSize = 0.0,
      )
      return AnalysisResult.Ok(OdeIntegrationResult(finalState, stats, trajectory))
    }

    val span = tEndNorm - t0Norm
    if (!span.isFinite()) {
      return AnalysisResult.Err(
        AnalysisFailure.NonFiniteOutput("Time span (tEnd - t0) overflowed: $tEndNorm - $t0Norm"),
      )
    }
    val dir = if (span > 0.0) 1.0 else -1.0
    val outerCount = config.outerStepCount
    val hOuterNominal = span / outerCount.toDouble()
    if (!hOuterNominal.isFinite() || hOuterNominal == 0.0) {
      return AnalysisResult.Err(
        AnalysisFailure.LimitExceeded("Outer step size invalid for span=$span, outerStepCount=$outerCount"),
      )
    }

    val buffers = RkScratch(dim)
    val y = y0.copyOf()
    val times = if (config.recordTrajectory) DoubleArray(outerCount + 1) else null
    val states = if (config.recordTrajectory) Array(outerCount + 1) { DoubleArray(dim) } else null
    if (times != null && states != null) {
      times[0] = t0Norm
      y.copyInto(states[0])
    }

    var totalSubsteps = 0
    var evals = 0L
    var initialStepMag = 0.0
    var lastStepMag = 0.0
    var minStepMag = Double.POSITIVE_INFINITY
    var maxStepMag = 0.0

    var tOuter = t0Norm
    for (m in 0 until outerCount) {
      val tOuterNext = if (m == outerCount - 1) {
        tEndNorm
      } else {
        MathTolerances.canonicalizeZero(t0Norm + (m + 1).toDouble() * hOuterNominal)
      }
      val dtOuter = tOuterNext - tOuter
      if (!dtOuter.isFinite() || dtOuter * dir <= 0.0) {
        return AnalysisResult.Err(
          AnalysisFailure.LimitExceeded(
            "Outer time spacing collapsed at step $m (tOuter=$tOuter, tOuterNext=$tOuterNext)",
          ),
        )
      }
      val totalAdvance = rate * abs(dtOuter)
      if (!totalAdvance.isFinite()) {
        return AnalysisResult.Err(
          AnalysisFailure.LimitExceeded("Stability advance rate*|dtOuter| overflowed: $rate * ${abs(dtOuter)}"),
        )
      }
      val substeps = if (rate == 0.0) {
        1
      } else {
        when (
          val r = StabilityDiagnostics.safeSubstepCount(
            totalAdvance = totalAdvance,
            maxPerStep = config.maxAdvancePerSubstep,
            maxSubsteps = config.maxSubstepsPerStep,
          )
        ) {
          is AnalysisResult.Err -> return r
          is AnalysisResult.Ok -> r.value.coerceAtLeast(1)
        }
      }

      val hSubNominal = dtOuter / substeps.toDouble()
      if (!hSubNominal.isFinite() || hSubNominal == 0.0) {
        return AnalysisResult.Err(
          AnalysisFailure.LimitExceeded("Substep size collapsed for dtOuter=$dtOuter, substeps=$substeps"),
        )
      }

      var tSub = tOuter
      for (s in 0 until substeps) {
        val tSubNext = if (s == substeps - 1) {
          tOuterNext
        } else {
          MathTolerances.canonicalizeZero(tOuter + (s + 1).toDouble() * hSubNominal)
        }
        val hSub = tSubNext - tSub
        if (!hSub.isFinite() || hSub * dir <= 0.0) {
          return AnalysisResult.Err(
            AnalysisFailure.LimitExceeded(
              "Substep time spacing collapsed at outer=$m, sub=$s (tSub=$tSub, tSubNext=$tSubNext)",
            ),
          )
        }

        val stepEval = advanceOneStep(system, method, tSub, hSub, y, buffers)
        evals += stepEval.evalCount
        if (stepEval.failure != null) {
          return AnalysisResult.Err(stepEval.failure)
        }

        val hMag = abs(hSub)
        if (totalSubsteps == 0) initialStepMag = hMag
        lastStepMag = hMag
        if (hMag < minStepMag) minStepMag = hMag
        if (hMag > maxStepMag) maxStepMag = hMag
        totalSubsteps++
        tSub = tSubNext
      }

      tOuter = tOuterNext
      if (times != null && states != null) {
        times[m + 1] = tOuter
        y.copyInto(states[m + 1])
      }
    }

    val finalState = OdeState(tEndNorm, y)
    val trajectory = if (times != null && states != null) OdeTrajectory(times, states) else null
    val stats = OdeStats(
      acceptedSteps = totalSubsteps,
      rejectedSteps = 0,
      rhsEvaluations = evals,
      initialStepSizeUsed = MathTolerances.canonicalizeZero(initialStepMag),
      lastStepSize = MathTolerances.canonicalizeZero(lastStepMag),
      minAcceptedStepSize = MathTolerances.canonicalizeZero(minStepMag),
      maxAcceptedStepSize = MathTolerances.canonicalizeZero(maxStepMag),
    )
    return AnalysisResult.Ok(OdeIntegrationResult(finalState, stats, trajectory))
  }

  private class RkScratch(dim: Int) {
    val callbackIn = DoubleArray(dim)
    val stage = DoubleArray(dim)
    val k1 = DoubleArray(dim)
    val k2 = DoubleArray(dim)
    val k3 = DoubleArray(dim)
    val k4 = DoubleArray(dim)
  }

  private class StepOutcome(val evalCount: Long, val failure: AnalysisFailure?)

  private fun evalIsolated(
    system: OdeSystem,
    t: Double,
    sourceState: DoubleArray,
    callbackIn: DoubleArray,
    outDerivative: DoubleArray,
  ): AnalysisFailure? {
    sourceState.copyInto(callbackIn)
    system.evaluate(t, callbackIn, outDerivative)
    for (i in outDerivative.indices) {
      if (!outDerivative[i].isFinite()) {
        return AnalysisFailure.NonFiniteOutput(
          "RHS returned non-finite derivative at t=$t, index=$i: ${outDerivative[i]}",
        )
      }
    }
    return null
  }

  private fun advanceOneStep(
    system: OdeSystem,
    method: ExplicitRkMethod,
    t: Double,
    h: Double,
    y: DoubleArray,
    buf: RkScratch,
  ): StepOutcome {
    val n = y.size
    return when (method) {
      ExplicitRkMethod.EULER -> {
        val f1 = evalIsolated(system, t, y, buf.callbackIn, buf.k1)
        if (f1 != null) return StepOutcome(1L, f1)
        for (i in 0 until n) {
          val next = y[i] + h * buf.k1[i]
          if (!next.isFinite()) {
            return StepOutcome(1L, AnalysisFailure.NonFiniteOutput("Euler state overflowed at t=$t, index=$i"))
          }
          buf.stage[i] = next
        }
        buf.stage.copyInto(y)
        StepOutcome(1L, null)
      }

      ExplicitRkMethod.HEUN -> {
        val f1 = evalIsolated(system, t, y, buf.callbackIn, buf.k1)
        if (f1 != null) return StepOutcome(1L, f1)
        for (i in 0 until n) {
          val pred = y[i] + h * buf.k1[i]
          if (!pred.isFinite()) {
            return StepOutcome(1L, AnalysisFailure.NonFiniteOutput("Heun predictor overflowed at t=$t, index=$i"))
          }
          buf.stage[i] = pred
        }
        val f2 = evalIsolated(system, t + h, buf.stage, buf.callbackIn, buf.k2)
        if (f2 != null) return StepOutcome(2L, f2)
        val halfH = 0.5 * h
        for (i in 0 until n) {
          val next = y[i] + halfH * (buf.k1[i] + buf.k2[i])
          if (!next.isFinite()) {
            return StepOutcome(2L, AnalysisFailure.NonFiniteOutput("Heun state overflowed at t=$t, index=$i"))
          }
          buf.stage[i] = next
        }
        buf.stage.copyInto(y)
        StepOutcome(2L, null)
      }

      ExplicitRkMethod.RK4 -> {
        val f1 = evalIsolated(system, t, y, buf.callbackIn, buf.k1)
        if (f1 != null) return StepOutcome(1L, f1)

        val halfH = 0.5 * h
        val tMid = t + halfH
        for (i in 0 until n) {
          val s = y[i] + halfH * buf.k1[i]
          if (!s.isFinite()) {
            return StepOutcome(1L, AnalysisFailure.NonFiniteOutput("RK4 stage 2 overflowed at t=$t, index=$i"))
          }
          buf.stage[i] = s
        }
        val f2 = evalIsolated(system, tMid, buf.stage, buf.callbackIn, buf.k2)
        if (f2 != null) return StepOutcome(2L, f2)

        for (i in 0 until n) {
          val s = y[i] + halfH * buf.k2[i]
          if (!s.isFinite()) {
            return StepOutcome(2L, AnalysisFailure.NonFiniteOutput("RK4 stage 3 overflowed at t=$t, index=$i"))
          }
          buf.stage[i] = s
        }
        val f3 = evalIsolated(system, tMid, buf.stage, buf.callbackIn, buf.k3)
        if (f3 != null) return StepOutcome(3L, f3)

        for (i in 0 until n) {
          val s = y[i] + h * buf.k3[i]
          if (!s.isFinite()) {
            return StepOutcome(3L, AnalysisFailure.NonFiniteOutput("RK4 stage 4 overflowed at t=$t, index=$i"))
          }
          buf.stage[i] = s
        }
        val f4 = evalIsolated(system, t + h, buf.stage, buf.callbackIn, buf.k4)
        if (f4 != null) return StepOutcome(4L, f4)

        val sixthH = h / 6.0
        for (i in 0 until n) {
          val next = y[i] + sixthH * (buf.k1[i] + 2.0 * buf.k2[i] + 2.0 * buf.k3[i] + buf.k4[i])
          if (!next.isFinite()) {
            return StepOutcome(4L, AnalysisFailure.NonFiniteOutput("RK4 state overflowed at t=$t, index=$i"))
          }
          buf.stage[i] = next
        }
        buf.stage.copyInto(y)
        StepOutcome(4L, null)
      }
    }
  }
}
