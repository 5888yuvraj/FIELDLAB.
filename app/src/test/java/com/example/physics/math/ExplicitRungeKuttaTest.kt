package com.example.physics.math

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplicitRungeKuttaTest {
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
  fun convergenceOrders_matchTheoreticalValues() {
    val ns = intArrayOf(20, 40, 80, 160)
    val tEnd = 1.0
    val exact = exp(tEnd)

    val expectedOrders = mapOf(
      ExplicitRkMethod.EULER to 1.0,
      ExplicitRkMethod.HEUN to 2.0,
      ExplicitRkMethod.RK4 to 4.0,
    )

    for ((method, targetOrder) in expectedOrders) {
      val steps = DoubleArray(ns.size) { i -> tEnd / ns[i].toDouble() }
      val errors = DoubleArray(ns.size) { i ->
        val res = expectOk(
          ExplicitRungeKutta.solve(
            system = expGrowth,
            t0 = 0.0,
            y0 = doubleArrayOf(1.0),
            tEnd = tEnd,
            method = method,
            config = OdeStepConfig(stepCount = ns[i], recordTrajectory = false),
          ),
        )
        assertEquals(ns[i].toLong() * method.evaluationsPerStep.toLong(), res.stats.rhsEvaluations)
        assertNull(res.trajectory)
        abs(res.finalState[0] - exact)
      }
      val fit = expectOk(ConvergenceAnalysis.fitLogLogOrder(steps, errors))
      assertEquals(
        "Order mismatch for $method: got ${fit.slope}",
        targetOrder,
        fit.slope,
        0.08,
      )
    }
  }

  @Test
  fun harmonicOscillator_forwardAndBackwardReversibility() {
    val tEnd = 2.0 * Math.PI
    val fwd = expectOk(
      ExplicitRungeKutta.solve(
        system = harmonic,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0, 0.0),
        tEnd = tEnd,
        method = ExplicitRkMethod.RK4,
        config = OdeStepConfig(stepCount = 200, recordTrajectory = true),
      ),
    )
    assertEquals(cos(tEnd), fwd.finalState[0], 1e-7)
    assertEquals(-sin(tEnd), fwd.finalState[1], 1e-7)
    assertEquals(tEnd, fwd.finalState.t, 0.0)
    assertEquals(201, fwd.trajectory!!.sampleCount)
    assertEquals(4L * 200L, fwd.stats.rhsEvaluations)
    assertTrue(fwd.stats.lastStepSize > 0.0)

    val back = expectOk(
      ExplicitRungeKutta.solve(
        system = harmonic,
        t0 = tEnd,
        y0 = fwd.finalState.copyValues(),
        tEnd = 0.0,
        method = ExplicitRkMethod.RK4,
        config = OdeStepConfig(stepCount = 200, recordTrajectory = false),
      ),
    )
    assertEquals(0.0, back.finalState.t, 0.0)
    assertEquals(1.0, back.finalState[0], 1e-7)
    assertEquals(0.0, back.finalState[1], 1e-7)
    // All stats step sizes are non-negative magnitudes even for backward integration
    assertTrue(back.stats.initialStepSizeUsed > 0.0)
    assertTrue(back.stats.lastStepSize > 0.0)
    assertTrue(back.stats.minAcceptedStepSize > 0.0)
    assertTrue(back.stats.maxAcceptedStepSize > 0.0)
  }

  @Test
  fun zeroSpan_andSignedZeroCanonicalization() {
    val res = expectOk(
      ExplicitRungeKutta.solve(
        system = OdeSystem { _, _, _ -> throw AssertionError("RHS must not be called on zero-span") },
        t0 = -0.0,
        y0 = doubleArrayOf(2.5),
        tEnd = 0.0,
        method = ExplicitRkMethod.RK4,
        config = OdeStepConfig(stepCount = 10, recordTrajectory = true),
      ),
    )
    assertEquals(0L, res.finalState.t.toRawBits())
    assertEquals(2.5, res.finalState[0], 0.0)
    assertEquals(0, res.stats.acceptedSteps)
    assertEquals(0, res.stats.rejectedSteps)
    assertEquals(0L, res.stats.rhsEvaluations)
    assertEquals(0L, res.stats.lastStepSize.toRawBits())
    assertEquals(1, res.trajectory!!.sampleCount)

    val subZero = expectOk(
      ExplicitRungeKutta.solveSubstepped(
        system = OdeSystem { _, _, _ -> throw AssertionError("RHS must not be called on zero-span") },
        t0 = -0.0,
        y0 = doubleArrayOf(3.0),
        tEnd = -0.0,
        rate = 10.0,
        method = ExplicitRkMethod.HEUN,
        config = SubstepConfig(outerStepCount = 5, maxAdvancePerSubstep = 0.5),
      ),
    )
    assertEquals(0L, subZero.finalState.t.toRawBits())
    assertEquals(0L, subZero.stats.rhsEvaluations)
    assertEquals(1, subZero.trajectory!!.sampleCount)
  }

  @Test
  fun solveSubstepped_countsExactEvaluationsAndRecordsOuterSamplesOnly() {
    // span = 1.0, outerStepCount = 4 -> dtOuter = 0.25
    // rate = 10.0 -> totalAdvance = 2.5; maxAdvancePerSubstep = 1.0 -> ceil(2.5) = 3 substeps/outer
    // Total substeps S = 12, RK4 evals = 4 * 12 = 48
    var callbackCount = 0L
    val countingExp = OdeSystem { _, y, out ->
      callbackCount++
      out[0] = -10.0 * y[0]
    }
    val res = expectOk(
      ExplicitRungeKutta.solveSubstepped(
        system = countingExp,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0),
        tEnd = 1.0,
        rate = 10.0,
        method = ExplicitRkMethod.RK4,
        config = SubstepConfig(outerStepCount = 4, maxAdvancePerSubstep = 1.0, recordTrajectory = true),
      ),
    )
    assertEquals(12, res.stats.acceptedSteps)
    assertEquals(48L, res.stats.rhsEvaluations)
    assertEquals(48L, callbackCount)
    assertEquals(5, res.trajectory!!.sampleCount)
    assertEquals(exp(-10.0), res.finalState[0], 1e-3)
  }

  @Test
  fun callbackMutationIsolation_andErrorTaxonomy() {
    // Callback maliciously mutates the input state array it receives.
    val malicious = OdeSystem { _, y, out ->
      out[0] = y[0]
      y[0] = 1e9
    }
    val res = expectOk(
      ExplicitRungeKutta.solve(
        system = malicious,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0),
        tEnd = 1.0,
        method = ExplicitRkMethod.RK4,
        config = OdeStepConfig(stepCount = 50),
      ),
    )
    assertEquals(exp(1.0), res.finalState[0], 1e-7)

    // Input errors
    assertTrue(
      expectErr(
        ExplicitRungeKutta.solve(expGrowth, 0.0, doubleArrayOf(), 1.0, config = OdeStepConfig(1)),
      ) is AnalysisFailure.InvalidInput,
    )
    assertTrue(
      expectErr(
        ExplicitRungeKutta.solve(expGrowth, Double.NaN, doubleArrayOf(1.0), 1.0, config = OdeStepConfig(1)),
      ) is AnalysisFailure.NonFiniteInput,
    )
    // Non-finite callback output
    assertTrue(
      expectErr(
        ExplicitRungeKutta.solve(
          OdeSystem { _, _, out -> out[0] = Double.POSITIVE_INFINITY },
          0.0,
          doubleArrayOf(1.0),
          1.0,
          config = OdeStepConfig(4),
        ),
      ) is AnalysisFailure.NonFiniteOutput,
    )
    // Floating-point spacing collapse
    assertTrue(
      expectErr(
        ExplicitRungeKutta.solve(expGrowth, 1e16, doubleArrayOf(1.0), 1e16 + 10.0, config = OdeStepConfig(100)),
      ) is AnalysisFailure.LimitExceeded,
    )
    // Caller exception propagates untouched
    var caught = false
    try {
      ExplicitRungeKutta.solve(
        OdeSystem { _, _, _ -> throw IllegalStateException("boom") },
        0.0,
        doubleArrayOf(1.0),
        1.0,
        config = OdeStepConfig(2),
      )
    } catch (e: IllegalStateException) {
      caught = e.message == "boom"
    }
    assertTrue("Expected IllegalStateException to propagate", caught)
  }
}
