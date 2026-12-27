package com.example.physics.math

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SymplecticIntegratorsTest {
  private fun <T> expectOk(result: AnalysisResult<T>): T {
    assertTrue("Expected Ok, got $result", result is AnalysisResult.Ok)
    return (result as AnalysisResult.Ok).value
  }

  private fun expectErr(result: AnalysisResult<*>): AnalysisFailure {
    assertTrue("Expected Err, got $result", result is AnalysisResult.Err)
    return (result as AnalysisResult.Err).failure
  }

  private val harmonicAccel = SecondOrderSystem { _, q, out -> out[0] = -q[0] }
  private val keplerAccel = SecondOrderSystem { _, q, out ->
    val r2 = q[0] * q[0] + q[1] * q[1]
    val invR3 = -1.0 / (r2 * sqrt(r2))
    out[0] = invR3 * q[0]
    out[1] = invR3 * q[1]
  }

  private fun keplerEnergy(s: MechanicalState): Double {
    val qx = s.positionAt(0)
    val qy = s.positionAt(1)
    val vx = s.velocityAt(0)
    val vy = s.velocityAt(1)
    return 0.5 * (vx * vx + vy * vy) - 1.0 / sqrt(qx * qx + qy * qy)
  }

  @Test
  fun evaluationCounts_exactContractsForAllThreeMethodsAndSubstepped() {
    val n = 25
    val init = MechanicalState(0.0, doubleArrayOf(1.0), doubleArrayOf(0.0))

    val expectedEvals = mapOf(
      SymplecticMethod.SYMPLECTIC_EULER to n.toLong(),
      SymplecticMethod.VELOCITY_VERLET to (1 + n).toLong(),
      SymplecticMethod.YOSHIDA_4 to (1 + 3 * n).toLong(),
    )

    for ((method, expected) in expectedEvals) {
      var callbackCalls = 0L
      val sys = SecondOrderSystem { _, q, out ->
        callbackCalls++
        out[0] = -q[0]
      }
      val res = expectOk(
        SymplecticIntegrators.solve(
          system = sys,
          initialState = init,
          tEnd = 2.0,
          method = method,
          config = OdeStepConfig(stepCount = n, recordTrajectory = false),
        ),
      )
      assertEquals("Eval count mismatch for $method", expected, res.stats.rhsEvaluations)
      assertEquals("Callback count mismatch for $method", expected, callbackCalls)
    }

    // Substepped: outer=4, span=2.0 -> dtOuter=0.5, omega=4.0 -> advance=2.0, maxAdvance=0.9 -> 3 substeps/outer -> S=12
    val sTotal = 12L
    val expectedSubEvals = mapOf(
      SymplecticMethod.SYMPLECTIC_EULER to sTotal,
      SymplecticMethod.VELOCITY_VERLET to 1L + sTotal,
      SymplecticMethod.YOSHIDA_4 to 1L + 3L * sTotal,
    )
    for ((method, expected) in expectedSubEvals) {
      var calls = 0L
      val sys = SecondOrderSystem { _, q, out ->
        calls++
        out[0] = -16.0 * q[0]
      }
      val res = expectOk(
        SymplecticIntegrators.solveSubstepped(
          system = sys,
          initialState = init,
          tEnd = 2.0,
          angularFrequency = 4.0,
          method = method,
          config = SubstepConfig(outerStepCount = 4, maxAdvancePerSubstep = 0.9, recordTrajectory = true),
        ),
      )
      assertEquals(sTotal.toInt(), res.stats.acceptedSteps)
      assertEquals("Substepped eval mismatch for $method", expected, res.stats.rhsEvaluations)
      assertEquals("Substepped callback mismatch for $method", expected, calls)
      assertEquals(5, res.trajectory!!.sampleCount)
    }
  }

  @Test
  fun convergenceOrders_harmonicOscillator() {
    val init = MechanicalState(0.0, doubleArrayOf(1.0), doubleArrayOf(0.0))
    val tEnd = 2.0
    val exactQ = cos(tEnd)
    val ns = intArrayOf(40, 80, 160, 320)

    val targets = mapOf(
      SymplecticMethod.SYMPLECTIC_EULER to 1.0,
      SymplecticMethod.VELOCITY_VERLET to 2.0,
      SymplecticMethod.YOSHIDA_4 to 4.0,
    )

    for ((method, targetOrder) in targets) {
      val steps = DoubleArray(ns.size) { i -> tEnd / ns[i].toDouble() }
      val errors = DoubleArray(ns.size) { i ->
        val res = expectOk(
          SymplecticIntegrators.solve(
            system = harmonicAccel,
            initialState = init,
            tEnd = tEnd,
            method = method,
            config = OdeStepConfig(stepCount = ns[i], recordTrajectory = false),
          ),
        )
        abs(res.finalState.positionAt(0) - exactQ)
      }
      val fit = expectOk(ConvergenceAnalysis.fitLogLogOrder(steps, errors))
      assertEquals(
        "Order mismatch for $method: got ${fit.slope}",
        targetOrder,
        fit.slope,
        0.1,
      )
    }
  }

  @Test
  fun constantAcceleration_exactForVerletAndYoshida() {
    val g = -9.81
    val constAccel = SecondOrderSystem { _, _, out -> out[0] = g }
    val init = MechanicalState(0.0, doubleArrayOf(5.0), doubleArrayOf(12.0))
    val tEnd = 3.0
    val exactQ = 5.0 + 12.0 * tEnd + 0.5 * g * tEnd * tEnd
    val exactV = 12.0 + g * tEnd

    for (method in listOf(SymplecticMethod.VELOCITY_VERLET, SymplecticMethod.YOSHIDA_4)) {
      val res = expectOk(
        SymplecticIntegrators.solve(
          system = constAccel,
          initialState = init,
          tEnd = tEnd,
          method = method,
          config = OdeStepConfig(stepCount = 10, recordTrajectory = false),
        ),
      )
      assertEquals(exactQ, res.finalState.positionAt(0), 1e-12)
      assertEquals(exactV, res.finalState.velocityAt(0), 1e-12)
    }
  }

  @Test
  fun kepler100Periods_boundedEnergyForSymplecticVsRk4Drift() {
    val e = 0.5
    val q0 = doubleArrayOf(1.0 - e, 0.0)
    val v0 = doubleArrayOf(0.0, sqrt((1.0 + e) / (1.0 - e)))
    val init = MechanicalState(0.0, q0, v0)
    val e0 = keplerEnergy(init)
    val tEnd = 100.0 * 2.0 * Math.PI
    val steps = 20_000

    val verlet = expectOk(
      SymplecticIntegrators.solve(
        system = keplerAccel,
        initialState = init,
        tEnd = tEnd,
        method = SymplecticMethod.VELOCITY_VERLET,
        config = OdeStepConfig(stepCount = steps, recordTrajectory = true),
      ),
    )
    var maxVerletDrift = 0.0
    val vTraj = verlet.trajectory!!
    for (i in 0 until vTraj.sampleCount step 50) {
      val d = abs(keplerEnergy(vTraj.stateAt(i)) - e0)
      if (d > maxVerletDrift) maxVerletDrift = d
    }
    assertTrue("Expected Verlet energy drift bounded (< 0.05), got $maxVerletDrift", maxVerletDrift < 0.05)

    val yoshida = expectOk(
      SymplecticIntegrators.solve(
        system = keplerAccel,
        initialState = init,
        tEnd = tEnd,
        method = SymplecticMethod.YOSHIDA_4,
        config = OdeStepConfig(stepCount = steps, recordTrajectory = false),
      ),
    )
    val yoshidaDrift = abs(keplerEnergy(yoshida.finalState) - e0)
    assertTrue("Expected Yoshida 4 energy drift tiny (< 1e-5), got $yoshidaDrift", yoshidaDrift < 1e-5)

    // Compare against explicit Euler which diverges badly on Kepler orbits
    val rkEuler = expectOk(
      ExplicitRungeKutta.solve(
        system = OdeSystem { _, y, out ->
          val r2 = y[0] * y[0] + y[1] * y[1]
          val invR3 = -1.0 / (r2 * sqrt(r2))
          out[0] = y[2]
          out[1] = y[3]
          out[2] = invR3 * y[0]
          out[3] = invR3 * y[1]
        },
        t0 = 0.0,
        y0 = doubleArrayOf(q0[0], q0[1], v0[0], v0[1]),
        tEnd = 10.0 * 2.0 * Math.PI,
        method = ExplicitRkMethod.EULER,
        config = OdeStepConfig(stepCount = 2000, recordTrajectory = false),
      ),
    )
    val eulerE = 0.5 * (rkEuler.finalState[2] * rkEuler.finalState[2] + rkEuler.finalState[3] * rkEuler.finalState[3]) -
      1.0 / sqrt(rkEuler.finalState[0] * rkEuler.finalState[0] + rkEuler.finalState[1] * rkEuler.finalState[1])
    assertTrue("Expected explicit Euler energy drift to exceed Verlet by far", abs(eulerE - e0) > maxVerletDrift * 10.0)
  }

  @Test
  fun timeReversibility_verletAndYoshida_andNonlinearPendulum() {
    val pendulum = SecondOrderSystem { _, q, out -> out[0] = -sin(q[0]) }
    val init = MechanicalState(0.0, doubleArrayOf(1.2), doubleArrayOf(0.5))

    for (method in listOf(SymplecticMethod.VELOCITY_VERLET, SymplecticMethod.YOSHIDA_4)) {
      val fwd = expectOk(
        SymplecticIntegrators.solve(
          system = pendulum,
          initialState = init,
          tEnd = 5.0,
          method = method,
          config = OdeStepConfig(stepCount = 250, recordTrajectory = false),
        ),
      )
      val back = expectOk(
        SymplecticIntegrators.solve(
          system = pendulum,
          initialState = fwd.finalState,
          tEnd = 0.0,
          method = method,
          config = OdeStepConfig(stepCount = 250, recordTrajectory = false),
        ),
      )
      assertEquals(0.0, back.finalState.t, 0.0)
      assertEquals(init.positionAt(0), back.finalState.positionAt(0), 1e-11)
      assertEquals(init.velocityAt(0), back.finalState.velocityAt(0), 1e-11)
      assertTrue(back.stats.lastStepSize > 0.0)
    }
  }

  @Test
  fun yoshida4_negativeIntermediateSubstepOvershoot_isDocumentedAndObserved() {
    val seenTimes = ArrayList<Double>()
    val recorder = SecondOrderSystem { t, q, out ->
      seenTimes.add(t)
      out[0] = -q[0]
    }
    expectOk(
      SymplecticIntegrators.solve(
        system = recorder,
        initialState = MechanicalState(0.0, doubleArrayOf(1.0), doubleArrayOf(0.0)),
        tEnd = 1.0,
        method = SymplecticMethod.YOSHIDA_4,
        config = OdeStepConfig(stepCount = 1, recordTrajectory = false),
      ),
    )
    // 1 + 3*1 = 4 calls: t0=0.0, t1=w1≈1.3512 (> 1.0!), t2=w1+w0≈-0.3512 (< 0.0!), tNext=1.0
    assertEquals(4, seenTimes.size)
    assertTrue("Expected overshoot > tEnd, got ${seenTimes[1]}", seenTimes[1] > 1.0)
    assertTrue("Expected negative backward substep < t0, got ${seenTimes[2]}", seenTimes[2] < 0.0)
    assertEquals(1.0, seenTimes[3], 0.0)
  }

  @Test
  fun zeroSpan_callbackIsolation_andErrorHandling() {
    for (method in SymplecticMethod.entries) {
      val zero = expectOk(
        SymplecticIntegrators.solve(
          system = SecondOrderSystem { _, _, _ -> throw AssertionError("Must not evaluate on zero-span") },
          initialState = MechanicalState(-0.0, doubleArrayOf(2.0), doubleArrayOf(-1.0)),
          tEnd = 0.0,
          method = method,
          config = OdeStepConfig(stepCount = 5, recordTrajectory = true),
        ),
      )
      assertEquals(0L, zero.finalState.t.toRawBits())
      assertEquals(0L, zero.stats.rhsEvaluations)
      assertEquals(0, zero.stats.acceptedSteps)
      assertEquals(1, zero.trajectory!!.sampleCount)
    }

    // Callback mutation isolation
    val malicious = SecondOrderSystem { _, q, out ->
      out[0] = -q[0]
      q[0] = 1e8
    }
    val isolated = expectOk(
      SymplecticIntegrators.solve(
        system = malicious,
        initialState = MechanicalState(0.0, doubleArrayOf(1.0), doubleArrayOf(0.0)),
        tEnd = 1.0,
        method = SymplecticMethod.VELOCITY_VERLET,
        config = OdeStepConfig(stepCount = 100),
      ),
    )
    assertEquals(cos(1.0), isolated.finalState.positionAt(0), 1e-4)

    // Non-finite tEnd and callback output
    val init = MechanicalState(0.0, doubleArrayOf(1.0), doubleArrayOf(0.0))
    assertTrue(
      expectErr(
        SymplecticIntegrators.solve(harmonicAccel, init, Double.POSITIVE_INFINITY, config = OdeStepConfig(2)),
      ) is AnalysisFailure.NonFiniteInput,
    )
    assertTrue(
      expectErr(
        SymplecticIntegrators.solve(
          SecondOrderSystem { _, _, out -> out[0] = Double.NaN },
          init,
          1.0,
          method = SymplecticMethod.VELOCITY_VERLET,
          config = OdeStepConfig(2),
        ),
      ) is AnalysisFailure.NonFiniteOutput,
    )
  }
}
