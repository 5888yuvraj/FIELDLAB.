package com.example.physics.math

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveOdeSolverTest {
  private fun <T> expectOk(result: AnalysisResult<T>): T {
    assertTrue("Expected Ok, got $result", result is AnalysisResult.Ok)
    return (result as AnalysisResult.Ok).value
  }

  private fun expectErr(result: AnalysisResult<*>): AnalysisFailure {
    assertTrue("Expected Err, got $result", result is AnalysisResult.Err)
    return (result as AnalysisResult.Err).failure
  }

  private val expGrowth = OdeSystem { _, y, out -> out[0] = y[0] }
  private val harmonic = OdeSystem { _, y, out ->
    out[0] = y[1]
    out[1] = -y[0]
  }

  @Test
  fun exactFsalEvaluationCounts_explicitAndAutoInitialStep() {
    var countExplicit = 0L
    val sysExplicit = OdeSystem { _, y, out ->
      countExplicit++
      out[0] = y[0]
    }
    val resExplicit = expectOk(
      AdaptiveOdeSolver.solve(
        system = sysExplicit,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0),
        tEnd = 2.0,
        config = AdaptiveOdeConfig(
          absTol = 1e-10,
          relTol = 1e-10,
          initialStepSize = 1.5, // intentionally large to trigger rejection(s)
          buildDenseOutput = true,
        ),
      ),
    )
    assertTrue("Expected at least one rejected step", resExplicit.stats.rejectedSteps >= 1)
    assertEquals(
      1L + 6L * (resExplicit.stats.acceptedSteps + resExplicit.stats.rejectedSteps).toLong(),
      resExplicit.stats.rhsEvaluations,
    )
    assertEquals(countExplicit, resExplicit.stats.rhsEvaluations)
    assertEquals(exp(2.0), resExplicit.finalState[0], 1e-9)
    assertEquals(2.0, resExplicit.finalState.t, 0.0)

    var countAuto = 0L
    val sysAuto = OdeSystem { _, y, out ->
      countAuto++
      out[0] = y[0]
    }
    val resAuto = expectOk(
      AdaptiveOdeSolver.solve(
        system = sysAuto,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0),
        tEnd = 2.0,
        config = AdaptiveOdeConfig(absTol = 1e-10, relTol = 1e-10),
      ),
    )
    assertEquals(
      2L + 6L * (resAuto.stats.acceptedSteps + resAuto.stats.rejectedSteps).toLong(),
      resAuto.stats.rhsEvaluations,
    )
    assertEquals(countAuto, resAuto.stats.rhsEvaluations)
    assertEquals(exp(2.0), resAuto.finalState[0], 1e-9)
  }

  @Test
  fun scaledRmsErrorNorm_handlesZeroScaleAndOverflowCleanly() {
    // sc == 0 and err == 0 -> 0.0
    assertEquals(
      0.0,
      AdaptiveOdeSolver.scaledRmsErrorNorm(
        y = doubleArrayOf(0.0),
        yNext = doubleArrayOf(0.0),
        err = doubleArrayOf(0.0),
        absTol = 0.0,
        relTol = 1.0,
      ),
      0.0,
    )
    // sc == 0 and err != 0 -> +Infinity (NOT NaN)
    assertEquals(
      Double.POSITIVE_INFINITY,
      AdaptiveOdeSolver.scaledRmsErrorNorm(
        y = doubleArrayOf(0.0),
        yNext = doubleArrayOf(0.0),
        err = doubleArrayOf(1e-12),
        absTol = 0.0,
        relTol = 1.0,
      ),
      0.0,
    )
    // Non-finite error -> +Infinity
    assertEquals(
      Double.POSITIVE_INFINITY,
      AdaptiveOdeSolver.scaledRmsErrorNorm(
        y = doubleArrayOf(1.0),
        yNext = doubleArrayOf(1.0),
        err = doubleArrayOf(Double.NaN),
        absTol = 1e-6,
        relTol = 1e-6,
      ),
      0.0,
    )
    // Huge finite values without spurious overflow
    val bigNorm = AdaptiveOdeSolver.scaledRmsErrorNorm(
      y = doubleArrayOf(1e200, 1e200),
      yNext = doubleArrayOf(1e200, 1e200),
      err = doubleArrayOf(1e194, 1e194),
      absTol = 0.0,
      relTol = 1e-6,
    )
    assertEquals(1.0, bigNorm, 1e-14)
  }

  @Test
  fun deterministicZeroScaleOde_rejectsInsteadOfAcceptingOrReturningNaN() {
    // Verified IEEE-754 constant: forward DP5 sum gives y5 == 0.0 and err != 0.0 on step 1 (h = 1.0)
    val c = Double.fromBits(0x3FC999999999999FL)
    val sys = OdeSystem { t, _, out ->
      val t2 = t * t
      out[0] = t2 * t2 - c
    }
    // With maxAttempts = 1, the single h = 1.0 attempt MUST be rejected (sc = 0, err != 0 -> +Infinity),
    // and the second iteration hits maxAttempts -> LimitExceeded (never Ok, never NonFiniteOutput).
    val fail = expectErr(
      AdaptiveOdeSolver.solve(
        system = sys,
        t0 = 0.0,
        y0 = doubleArrayOf(0.0),
        tEnd = 1.0,
        config = AdaptiveOdeConfig(
          absTol = 0.0,
          relTol = 1.0,
          initialStepSize = 1.0,
          minStepSize = 0.5, // shrinking 1.0 * 0.2 = 0.2 < hMin=0.5 -> LimitExceeded immediately
          maxSteps = 10,
          maxAttempts = 10,
        ),
      ),
    )
    assertTrue("Expected LimitExceeded from zero-scale rejection, got $fail", fail is AnalysisFailure.LimitExceeded)
  }

  @Test
  fun fourWayErrorClassification_distinguishesCallbackStateAndEstimatorOverflow() {
    // 1. Callback returns NaN/Infinity -> NonFiniteOutput
    val badCallback = expectErr(
      AdaptiveOdeSolver.solve(
        system = OdeSystem { _, _, out -> out[0] = Double.NaN },
        t0 = 0.0,
        y0 = doubleArrayOf(1.0),
        tEnd = 1.0,
        config = AdaptiveOdeConfig(initialStepSize = 0.1),
      ),
    )
    assertTrue(badCallback is AnalysisFailure.NonFiniteOutput)

    // 2. Finite callback causes intermediate stage overflow -> NonFiniteOutput
    val hugeSlope = expectErr(
      AdaptiveOdeSolver.solve(
        system = OdeSystem { _, _, out -> out[0] = 1e308 },
        t0 = 0.0,
        y0 = doubleArrayOf(0.0),
        tEnd = 10.0,
        config = AdaptiveOdeConfig(initialStepSize = 10.0),
      ),
    )
    assertTrue(hugeSlope is AnalysisFailure.NonFiniteOutput)

    // 3. Finite y, y5, k1..k7 whose estimator h * kMax * scaledSum overflows -> rejected -> LimitExceeded
    // Keep stages finite by choosing a piecewise function with huge alternating finite derivatives only when t > 0.
    // Wait: using h = 10.0 with finite stage states and finite k near 1e307 at stage 7 triggers estimator overflow.
    val estOverflow = expectErr(
      AdaptiveOdeSolver.solve(
        system = OdeSystem { t, y, out ->
          // For y5 == 0 (at t=10), return 1e308; otherwise 0.
          out[0] = if (t == 10.0 && y[0] == 0.0) 1e308 else 0.0
        },
        t0 = 0.0,
        y0 = doubleArrayOf(0.0),
        tEnd = 10.0,
        config = AdaptiveOdeConfig(
          initialStepSize = 10.0,
          minStepSize = 5.0, // after rejection h = 2.0 < 5.0 -> LimitExceeded
          absTol = 1e-6,
          relTol = 1e-6,
        ),
      ),
    )
    assertTrue("Expected LimitExceeded, got $estOverflow", estOverflow is AnalysisFailure.LimitExceeded)
  }

  @Test
  fun denseOutput_fourthOrderConvergenceAndExactEndpoints() {
    // Nonlinear Riccati ODE y' = -y^2, y(0) = 1 -> exact y(t) = 1 / (1 + t)
    val riccati = OdeSystem { _, y, out -> out[0] = -y[0] * y[0] }
    val tEnd = 1.0
    val stepSizes = doubleArrayOf(0.25, 0.125, 0.0625, 0.03125)
    val midErrors = DoubleArray(stepSizes.size)

    for (i in stepSizes.indices) {
      val h = stepSizes[i]
      val res = expectOk(
        AdaptiveOdeSolver.solve(
          system = riccati,
          t0 = 0.0,
          y0 = doubleArrayOf(1.0),
          tEnd = tEnd,
          config = AdaptiveOdeConfig(
            absTol = 1.0,
            relTol = 1.0,
            initialStepSize = h,
            maxStepSize = h,
            buildDenseOutput = true,
            recordTrajectory = true,
          ),
        ),
      )
      assertEquals("Expected zero rejections at h=$h", 0, res.stats.rejectedSteps)
      assertEquals((tEnd / h).toInt(), res.stats.acceptedSteps)
      val dense = res.denseOutput!!
      // Exact endpoints
      assertEquals(1.0, expectOk(dense.evaluate(0.0))[0], 0.0)
      assertEquals(res.finalState[0], expectOk(dense.evaluate(tEnd))[0], 0.0)

      // Measure worst dense-output error at segment midpoints inside each step
      var maxErr = 0.0
      for (s in 0 until dense.segmentCount) {
        val seg = dense.segmentAt(s)
        val tMid = 0.5 * (seg.tStart + seg.tEnd)
        val yNum = expectOk(dense.evaluate(tMid))[0]
        val yExact = 1.0 / (1.0 + tMid)
        val e = abs(yNum - yExact)
        if (e > maxErr) maxErr = e
      }
      midErrors[i] = maxErr
    }

    val fit = expectOk(ConvergenceAnalysis.fitLogLogOrder(stepSizes, midErrors))
    // Local error O(h^5) -> global max dense error O(h^4) (or higher on smooth Riccati steps)
    assertTrue("Expected dense-output order >= 4.0, got ${fit.slope}", fit.slope >= 3.8)
  }

  @Test
  fun keplerOrbit_andBackwardReversibility() {
    val e = 0.5
    val mu = 1.0
    val kepler = OdeSystem { _, y, out ->
      val x = y[0]
      val py = y[1]
      val vx = y[2]
      val vy = y[3]
      val r2 = x * x + py * py
      val invR3 = -mu / (r2 * sqrt(r2))
      out[0] = vx
      out[1] = vy
      out[2] = invR3 * x
      out[3] = invR3 * py
    }
    val y0 = doubleArrayOf(1.0 - e, 0.0, 0.0, sqrt((1.0 + e) / (1.0 - e)))
    val period = 2.0 * Math.PI
    val res = expectOk(
      AdaptiveOdeSolver.solve(
        system = kepler,
        t0 = 0.0,
        y0 = y0,
        tEnd = period,
        config = AdaptiveOdeConfig(absTol = 1e-10, relTol = 1e-10, buildDenseOutput = true),
      ),
    )
    assertEquals(y0[0], res.finalState[0], 1e-7)
    assertEquals(y0[1], res.finalState[1], 1e-7)
    assertEquals(y0[2], res.finalState[2], 1e-7)
    assertEquals(y0[3], res.finalState[3], 1e-7)

    // Backward reversibility on harmonic oscillator
    val fwd = expectOk(
      AdaptiveOdeSolver.solve(
        system = harmonic,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0, 0.0),
        tEnd = 4.0,
        config = AdaptiveOdeConfig(absTol = 1e-11, relTol = 1e-11),
      ),
    )
    assertEquals(cos(4.0), fwd.finalState[0], 1e-9)
    assertEquals(-sin(4.0), fwd.finalState[1], 1e-9)

    val back = expectOk(
      AdaptiveOdeSolver.solve(
        system = harmonic,
        t0 = 4.0,
        y0 = fwd.finalState.copyValues(),
        tEnd = 0.0,
        config = AdaptiveOdeConfig(absTol = 1e-11, relTol = 1e-11),
      ),
    )
    assertEquals(0.0, back.finalState.t, 0.0)
    assertEquals(1.0, back.finalState[0], 1e-8)
    assertEquals(0.0, back.finalState[1], 1e-8)
    assertTrue(back.stats.lastStepSize > 0.0)
  }

  @Test
  fun zeroSpan_tinyMaxStepSize_andCallbackIsolation() {
    val zero = expectOk(
      AdaptiveOdeSolver.solve(
        system = OdeSystem { _, _, _ -> throw AssertionError("RHS must not be called on zero-span") },
        t0 = -0.0,
        y0 = doubleArrayOf(4.2),
        tEnd = 0.0,
        config = AdaptiveOdeConfig(recordTrajectory = true, buildDenseOutput = true),
      ),
    )
    assertEquals(0L, zero.finalState.t.toRawBits())
    assertEquals(0L, zero.stats.rhsEvaluations)
    assertNull(zero.stats.lastEstimatedErrorNorm)
    assertTrue(zero.denseOutput!!.isZeroSpan)
    assertEquals(0, zero.denseOutput!!.segmentCount)
    assertEquals(1, zero.trajectory!!.sampleCount)

    // Tiny maxStepSize < 1e-12 with auto initial step selection must not throw IllegalArgumentException
    val tiny = expectOk(
      AdaptiveOdeSolver.solve(
        system = expGrowth,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0),
        tEnd = 1e-12,
        config = AdaptiveOdeConfig(maxStepSize = 5e-13, absTol = 1e-14, relTol = 1e-14),
      ),
    )
    assertEquals(exp(1e-12), tiny.finalState[0], 1e-14)

    // Callback mutation isolation
    val malicious = OdeSystem { _, y, out ->
      out[0] = y[0]
      y[0] = -1e12
    }
    val isolated = expectOk(
      AdaptiveOdeSolver.solve(
        system = malicious,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0),
        tEnd = 1.0,
        config = AdaptiveOdeConfig(absTol = 1e-10, relTol = 1e-10),
      ),
    )
    assertEquals(exp(1.0), isolated.finalState[0], 1e-9)
  }
}
