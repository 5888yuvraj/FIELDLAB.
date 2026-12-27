package com.example.physics.math

import kotlin.math.abs
import kotlin.math.cbrt

/**
 * Explicit symplectic integrators for velocity-independent second-order mechanical systems
 * `d²q/dt² = a(t, q)`.
 *
 * Exact acceleration evaluation counts for `N` steps (`tEnd != t0`):
 * - [SYMPLECTIC_EULER]: `N` evaluations (`initialEvaluations = 0`, `evaluationsPerStep = 1`)
 * - [VELOCITY_VERLET]: `1 + N` evaluations (`initialEvaluations = 1`, `evaluationsPerStep = 1`)
 * - [YOSHIDA_4]: `1 + 3N` evaluations (`initialEvaluations = 1`, `evaluationsPerStep = 3`)
 *
 * For zero-span integration (`tEnd == t0` after `-0.0 -> +0.0` canonicalization), all methods
 * perform `0` acceleration evaluations.
 */
enum class SymplecticMethod(
  val order: Int,
  val initialEvaluations: Int,
  val evaluationsPerStep: Int,
) {
  /**
   * Symplectic (semi-implicit) Euler (1st order, kick-drift).
   * Uses `N` acceleration evaluations (`a(t_k, q_k)` once per step; no final-endpoint evaluation).
   */
  SYMPLECTIC_EULER(order = 1, initialEvaluations = 0, evaluationsPerStep = 1),

  /**
   * Velocity Verlet / Störmer–Verlet (2nd order, time-reversible, FSAL).
   * Uses `1 + N` acceleration evaluations (initial `a(t_0, q_0)` reused across step boundaries).
   */
  VELOCITY_VERLET(order = 2, initialEvaluations = 1, evaluationsPerStep = 1),

  /**
   * Yoshida 4th-order KDK composition (4th order, time-reversible, FSAL).
   * Uses `1 + 3N` acceleration evaluations.
   *
   * **Caveat:** Because `w0 < 0`, intermediate position drifts move backward and may briefly
   * evaluate `a(t, q)` at times outside `[t_k, t_{k+1}]` or at positions outside the monotonic
   * path (for example `t_k + w1 * h` overshoots `t_{k+1}` since `w1 ≈ 1.3512 > 1`). Avoid
   * non-smooth, clamped, or domain-restricted time-dependent forces with this method.
   */
  YOSHIDA_4(order = 4, initialEvaluations = 1, evaluationsPerStep = 3),
}

/**
 * Pure-Kotlin explicit symplectic integrators ([SymplecticMethod.SYMPLECTIC_EULER],
 * [SymplecticMethod.VELOCITY_VERLET], [SymplecticMethod.YOSHIDA_4]) for separable
 * velocity-independent mechanical systems `d²q/dt² = a(t, q)`.
 */
object SymplecticIntegrators {
  private val TWO_CBRT: Double = cbrt(2.0)

  // Yoshida 4th-order KDK composition coefficients (sum(d) = 1, sum(c) = 1, 2*w1^3 + w0^3 = 0)
  internal val YOSHIDA_W1: Double = 1.0 / (2.0 - TWO_CBRT)
  internal val YOSHIDA_W0: Double = -TWO_CBRT / (2.0 - TWO_CBRT)

  internal val YOSHIDA_D1: Double = 0.5 * YOSHIDA_W1
  internal val YOSHIDA_D2: Double = 0.5 * (YOSHIDA_W0 + YOSHIDA_W1)
  internal val YOSHIDA_D3: Double = YOSHIDA_D2
  internal val YOSHIDA_D4: Double = YOSHIDA_D1

  internal val YOSHIDA_C1: Double = YOSHIDA_W1
  internal val YOSHIDA_C2: Double = YOSHIDA_W0
  internal val YOSHIDA_C3: Double = YOSHIDA_W1

  /**
   * Integrates `d²q/dt² = system(t, q)` from [initialState] to `tEnd` using [config.stepCount]
   * fixed steps of [method].
   */
  fun solve(
    system: SecondOrderSystem,
    initialState: MechanicalState,
    tEnd: Double,
    method: SymplecticMethod = SymplecticMethod.VELOCITY_VERLET,
    config: OdeStepConfig,
  ): AnalysisResult<SymplecticIntegrationResult> {
    val (t0Norm, tEndNorm) = when (val v = validateMechanicalInputs(initialState, tEnd)) {
      is AnalysisResult.Err -> return v
      is AnalysisResult.Ok -> v.value
    }

    val dim = initialState.dimension
    if (tEndNorm == t0Norm) {
      val finalState = MechanicalState(t0Norm, initialState.copyPosition(), initialState.copyVelocity())
      val trajectory = if (config.recordTrajectory) {
        MechanicalTrajectory(
          doubleArrayOf(t0Norm),
          arrayOf(finalState.copyPosition()),
          arrayOf(finalState.copyVelocity()),
        )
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
      return AnalysisResult.Ok(SymplecticIntegrationResult(finalState, stats, trajectory))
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
        AnalysisFailure.LimitExceeded("Step size invalid for span=$span, stepCount=$stepCount"),
      )
    }

    val q = initialState.copyPosition()
    val v = initialState.copyVelocity()
    val scratch = SymplecticScratch(dim)

    val times = if (config.recordTrajectory) DoubleArray(stepCount + 1) else null
    val positions = if (config.recordTrajectory) Array(stepCount + 1) { DoubleArray(dim) } else null
    val velocities = if (config.recordTrajectory) Array(stepCount + 1) { DoubleArray(dim) } else null
    if (times != null && positions != null && velocities != null) {
      times[0] = t0Norm
      q.copyInto(positions[0])
      v.copyInto(velocities[0])
    }

    var evals = 0L
    if (method.initialEvaluations > 0) {
      evalAccelIsolated(system, t0Norm, q, scratch.callbackIn, scratch.a)?.let {
        return AnalysisResult.Err(it)
      }
      evals++
    }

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

      val failure = advanceOneStep(system, method, tCurr, tNext, hStep, q, v, scratch)
      evals += method.evaluationsPerStep.toLong()
      if (failure != null) {
        return AnalysisResult.Err(failure)
      }

      val hMag = abs(hStep)
      if (k == 0) initialStepMag = hMag
      lastStepMag = hMag
      if (hMag < minStepMag) minStepMag = hMag
      if (hMag > maxStepMag) maxStepMag = hMag

      tCurr = tNext
      if (times != null && positions != null && velocities != null) {
        times[k + 1] = tCurr
        q.copyInto(positions[k + 1])
        v.copyInto(velocities[k + 1])
      }
    }

    val finalState = MechanicalState(tEndNorm, q, v)
    val trajectory = if (times != null && positions != null && velocities != null) {
      MechanicalTrajectory(times, positions, velocities)
    } else {
      null
    }
    val stats = OdeStats(
      acceptedSteps = stepCount,
      rejectedSteps = 0,
      rhsEvaluations = evals,
      initialStepSizeUsed = MathTolerances.canonicalizeZero(initialStepMag),
      lastStepSize = MathTolerances.canonicalizeZero(lastStepMag),
      minAcceptedStepSize = MathTolerances.canonicalizeZero(minStepMag),
      maxAcceptedStepSize = MathTolerances.canonicalizeZero(maxStepMag),
    )
    return AnalysisResult.Ok(SymplecticIntegrationResult(finalState, stats, trajectory))
  }

  /**
   * Integrates `d²q/dt² = system(t, q)` over [config.outerStepCount] outer intervals while
   * subdividing each interval via [StabilityDiagnostics.safeSubstepCount] so that
   * `angularFrequency * |hSub| <= config.maxAdvancePerSubstep`.
   *
   * Total acceleration evaluations for `S` executed substeps (`tEnd != t0`):
   * - [SymplecticMethod.SYMPLECTIC_EULER]: `S`
   * - [SymplecticMethod.VELOCITY_VERLET]: `1 + S`
   * - [SymplecticMethod.YOSHIDA_4]: `1 + 3S`
   */
  fun solveSubstepped(
    system: SecondOrderSystem,
    initialState: MechanicalState,
    tEnd: Double,
    angularFrequency: Double,
    method: SymplecticMethod = SymplecticMethod.VELOCITY_VERLET,
    config: SubstepConfig,
  ): AnalysisResult<SymplecticIntegrationResult> {
    val (t0Norm, tEndNorm) = when (val v = validateMechanicalInputs(initialState, tEnd)) {
      is AnalysisResult.Err -> return v
      is AnalysisResult.Ok -> v.value
    }
    if (!angularFrequency.isFinite()) {
      return AnalysisResult.Err(
        AnalysisFailure.NonFiniteInput("angularFrequency must be finite, got $angularFrequency"),
      )
    }
    if (angularFrequency < 0.0) {
      return AnalysisResult.Err(
        AnalysisFailure.InvalidInput("angularFrequency must be >= 0.0, got $angularFrequency"),
      )
    }

    val dim = initialState.dimension
    if (tEndNorm == t0Norm) {
      val finalState = MechanicalState(t0Norm, initialState.copyPosition(), initialState.copyVelocity())
      val trajectory = if (config.recordTrajectory) {
        MechanicalTrajectory(
          doubleArrayOf(t0Norm),
          arrayOf(finalState.copyPosition()),
          arrayOf(finalState.copyVelocity()),
        )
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
      return AnalysisResult.Ok(SymplecticIntegrationResult(finalState, stats, trajectory))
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

    val q = initialState.copyPosition()
    val v = initialState.copyVelocity()
    val scratch = SymplecticScratch(dim)

    val times = if (config.recordTrajectory) DoubleArray(outerCount + 1) else null
    val positions = if (config.recordTrajectory) Array(outerCount + 1) { DoubleArray(dim) } else null
    val velocities = if (config.recordTrajectory) Array(outerCount + 1) { DoubleArray(dim) } else null
    if (times != null && positions != null && velocities != null) {
      times[0] = t0Norm
      q.copyInto(positions[0])
      v.copyInto(velocities[0])
    }

    var evals = 0L
    if (method.initialEvaluations > 0) {
      evalAccelIsolated(system, t0Norm, q, scratch.callbackIn, scratch.a)?.let {
        return AnalysisResult.Err(it)
      }
      evals++
    }

    var totalSubsteps = 0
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
      val totalAdvance = angularFrequency * abs(dtOuter)
      if (!totalAdvance.isFinite()) {
        return AnalysisResult.Err(
          AnalysisFailure.LimitExceeded(
            "Stability advance angularFrequency*|dtOuter| overflowed: $angularFrequency * ${abs(dtOuter)}",
          ),
        )
      }
      val substeps = if (angularFrequency == 0.0) {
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

        val failure = advanceOneStep(system, method, tSub, tSubNext, hSub, q, v, scratch)
        evals += method.evaluationsPerStep.toLong()
        if (failure != null) {
          return AnalysisResult.Err(failure)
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
      if (times != null && positions != null && velocities != null) {
        times[m + 1] = tOuter
        q.copyInto(positions[m + 1])
        v.copyInto(velocities[m + 1])
      }
    }

    val finalState = MechanicalState(tEndNorm, q, v)
    val trajectory = if (times != null && positions != null && velocities != null) {
      MechanicalTrajectory(times, positions, velocities)
    } else {
      null
    }
    val stats = OdeStats(
      acceptedSteps = totalSubsteps,
      rejectedSteps = 0,
      rhsEvaluations = evals,
      initialStepSizeUsed = MathTolerances.canonicalizeZero(initialStepMag),
      lastStepSize = MathTolerances.canonicalizeZero(lastStepMag),
      minAcceptedStepSize = MathTolerances.canonicalizeZero(minStepMag),
      maxAcceptedStepSize = MathTolerances.canonicalizeZero(maxStepMag),
    )
    return AnalysisResult.Ok(SymplecticIntegrationResult(finalState, stats, trajectory))
  }

  private class SymplecticScratch(dim: Int) {
    val callbackIn = DoubleArray(dim)
    val a = DoubleArray(dim)
  }

  private fun validateMechanicalInputs(
    initialState: MechanicalState,
    tEnd: Double,
  ): AnalysisResult<Pair<Double, Double>> {
    if (!tEnd.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("tEnd must be finite, got $tEnd"))
    }
    if (!initialState.isFinite()) {
      return AnalysisResult.Err(
        AnalysisFailure.NonFiniteInput("initialState must contain only finite t, position, and velocity"),
      )
    }
    return AnalysisResult.Ok(
      MathTolerances.canonicalizeZero(initialState.t) to MathTolerances.canonicalizeZero(tEnd),
    )
  }

  private fun evalAccelIsolated(
    system: SecondOrderSystem,
    t: Double,
    position: DoubleArray,
    callbackIn: DoubleArray,
    outAcceleration: DoubleArray,
  ): AnalysisFailure? {
    position.copyInto(callbackIn)
    system.evaluateAcceleration(t, callbackIn, outAcceleration)
    for (i in outAcceleration.indices) {
      if (!outAcceleration[i].isFinite()) {
        return AnalysisFailure.NonFiniteOutput(
          "Acceleration callback returned non-finite value at t=$t, index=$i: ${outAcceleration[i]}",
        )
      }
    }
    return null
  }

  private fun advanceOneStep(
    system: SecondOrderSystem,
    method: SymplecticMethod,
    tCurr: Double,
    tNext: Double,
    h: Double,
    q: DoubleArray,
    v: DoubleArray,
    scratch: SymplecticScratch,
  ): AnalysisFailure? {
    val n = q.size
    return when (method) {
      SymplecticMethod.SYMPLECTIC_EULER -> {
        // Kick-drift symplectic Euler: a_k = a(t_k, q_k); v_{k+1} = v_k + h*a_k; q_{k+1} = q_k + h*v_{k+1}
        evalAccelIsolated(system, tCurr, q, scratch.callbackIn, scratch.a)?.let { return it }
        for (i in 0 until n) {
          val vNext = v[i] + h * scratch.a[i]
          val qNext = q[i] + h * vNext
          if (!vNext.isFinite() || !qNext.isFinite()) {
            return AnalysisFailure.NonFiniteOutput("Symplectic Euler state overflowed at t=$tCurr, index=$i")
          }
          v[i] = vNext
          q[i] = qNext
        }
        null
      }

      SymplecticMethod.VELOCITY_VERLET -> {
        // FSAL: scratch.a already holds a(tCurr, q).
        val halfH = 0.5 * h
        for (i in 0 until n) {
          val vHalf = v[i] + halfH * scratch.a[i]
          val qNext = q[i] + h * vHalf
          if (!vHalf.isFinite() || !qNext.isFinite()) {
            return AnalysisFailure.NonFiniteOutput("Velocity Verlet drift overflowed at t=$tCurr, index=$i")
          }
          v[i] = vHalf
          q[i] = qNext
        }
        evalAccelIsolated(system, tNext, q, scratch.callbackIn, scratch.a)?.let { return it }
        for (i in 0 until n) {
          val vNext = v[i] + halfH * scratch.a[i]
          if (!vNext.isFinite()) {
            return AnalysisFailure.NonFiniteOutput("Velocity Verlet kick overflowed at t=$tNext, index=$i")
          }
          v[i] = vNext
        }
        null
      }

      SymplecticMethod.YOSHIDA_4 -> {
        // 4th-order KDK Yoshida composition with FSAL acceleration reuse across steps:
        //   K(d1), D(c1), eval a at tCurr + c1*h,
        //   K(d2), D(c2), eval a at tCurr + (c1 + c2)*h,
        //   K(d3), D(c3), eval a at tNext,
        //   K(d4).
        val t1 = tCurr + YOSHIDA_C1 * h
        val t2 = tCurr + (YOSHIDA_C1 + YOSHIDA_C2) * h
        if (!t1.isFinite() || !t2.isFinite()) {
          return AnalysisFailure.NonFiniteOutput("Yoshida 4 intermediate timestamp overflowed at t=$tCurr")
        }

        // K(d1), D(c1)
        kickAndDrift(h * YOSHIDA_D1, h * YOSHIDA_C1, q, v, scratch.a, tCurr)?.let { return it }
        evalAccelIsolated(system, t1, q, scratch.callbackIn, scratch.a)?.let { return it }

        // K(d2), D(c2)
        kickAndDrift(h * YOSHIDA_D2, h * YOSHIDA_C2, q, v, scratch.a, t1)?.let { return it }
        evalAccelIsolated(system, t2, q, scratch.callbackIn, scratch.a)?.let { return it }

        // K(d3), D(c3)
        kickAndDrift(h * YOSHIDA_D3, h * YOSHIDA_C3, q, v, scratch.a, t2)?.let { return it }
        evalAccelIsolated(system, tNext, q, scratch.callbackIn, scratch.a)?.let { return it }

        // Final K(d4)
        val kick4 = h * YOSHIDA_D4
        for (i in 0 until n) {
          val vNext = v[i] + kick4 * scratch.a[i]
          if (!vNext.isFinite()) {
            return AnalysisFailure.NonFiniteOutput("Yoshida 4 final kick overflowed at t=$tNext, index=$i")
          }
          v[i] = vNext
        }
        null
      }
    }
  }

  private fun kickAndDrift(
    kickH: Double,
    driftH: Double,
    q: DoubleArray,
    v: DoubleArray,
    a: DoubleArray,
    tLabel: Double,
  ): AnalysisFailure? {
    for (i in q.indices) {
      val vNext = v[i] + kickH * a[i]
      val qNext = q[i] + driftH * vNext
      if (!vNext.isFinite() || !qNext.isFinite()) {
        return AnalysisFailure.NonFiniteOutput("Yoshida 4 stage overflowed at t=$tLabel, index=$i")
      }
      v[i] = vNext
      q[i] = qNext
    }
    return null
  }
}
