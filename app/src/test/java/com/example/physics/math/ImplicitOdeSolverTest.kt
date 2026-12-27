package com.example.physics.math

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImplicitOdeSolverTest {
  private fun <T> expectOk(result: ImplicitOdeResult<T>): T {
    assertTrue("Expected Ok, got $result", result is ImplicitOdeResult.Ok)
    return (result as ImplicitOdeResult.Ok).value
  }

  private fun expectErr(result: ImplicitOdeResult<*>): ImplicitOdeFailure {
    assertTrue("Expected Err, got $result", result is ImplicitOdeResult.Err)
    return (result as ImplicitOdeResult.Err).failure
  }

  // -------------------------------------------------------------------------
  // Scenario 1: Scalar stiff decay, exact stability functions, positivity distinction
  // -------------------------------------------------------------------------

  @Test
  fun scalarStiffDecay_matchesExactStabilityFunctionsAndDampingDistinctions() {
    val lambda = 100.0
    val decay = OdeSystem { _, y, out -> out[0] = -lambda * y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = -lambda }

    // (a) Single step at TR-BDF2 global real-axis minimum z* = -(4 + 3*sqrt(2)).
    val zStarMag = 4.0 + 3.0 * sqrt(2.0)
    val tMin = zStarMag / lambda
    val cfgEuler = ImplicitOdeConfig(method = ImplicitMethod.IMPLICIT_EULER, jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC))
    val cfgTr = ImplicitOdeConfig(method = ImplicitMethod.IMPLICIT_TRAPEZOIDAL, jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC))
    val cfgTrBdf2 = ImplicitOdeConfig(method = ImplicitMethod.TR_BDF2, jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC))

    val e1 = expectOk(ImplicitOdeSolver.solveFixed(decay, 0.0, doubleArrayOf(1.0), tMin, 1, jac, cfgEuler))
    val t1 = expectOk(ImplicitOdeSolver.solveFixed(decay, 0.0, doubleArrayOf(1.0), tMin, 1, jac, cfgTr))
    val b1 = expectOk(ImplicitOdeSolver.solveFixed(decay, 0.0, doubleArrayOf(1.0), tMin, 1, jac, cfgTrBdf2))

    assertTrue("Implicit Euler must stay positive", e1.finalState[0] > 0.0)
    assertEquals(1.0 / (1.0 + zStarMag), e1.finalState[0], 1e-12)
    assertTrue("Trapezoidal must turn negative for h*lambda > 2", t1.finalState[0] < 0.0)
    val expectedTrBdf2Min = -(sqrt(2.0) - 1.0) / 2.0
    assertEquals("TR-BDF2 achieves documented negative dip R(z*)", expectedTrBdf2Min, b1.finalState[0], 1e-6)

    // (b) 10 steps at h*lambda = 100 (tEnd = 10.0).
    val cfgEulerRec = ImplicitOdeConfig(
      method = ImplicitMethod.IMPLICIT_EULER,
      recordTrajectory = true,
      jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
    )
    val cfgTrRec = ImplicitOdeConfig(
      method = ImplicitMethod.IMPLICIT_TRAPEZOIDAL,
      recordTrajectory = true,
      jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
    )
    val e10 = expectOk(ImplicitOdeSolver.solveFixed(decay, 0.0, doubleArrayOf(1.0), 10.0, 10, jac, cfgEulerRec))
    val t10 = expectOk(ImplicitOdeSolver.solveFixed(decay, 0.0, doubleArrayOf(1.0), 10.0, 10, jac, cfgTrRec))
    val b10 = expectOk(ImplicitOdeSolver.solveFixed(decay, 0.0, doubleArrayOf(1.0), 10.0, 10, jac, cfgTrBdf2))

    val eTraj = e10.trajectory!!
    for (i in 1 until eTraj.sampleCount) {
      assertTrue(eTraj.stateAt(i)[0] > 0.0)
      assertTrue(eTraj.stateAt(i)[0] < eTraj.stateAt(i - 1)[0])
    }
    assertTrue("TR-BDF2 strongly damps stiff mode", abs(b10.finalState[0]) <= 1e-6)
    val tTraj = t10.trajectory!!
    assertTrue("Trapezoidal alternates sign", tTraj.stateAt(1)[0] < 0.0 && tTraj.stateAt(2)[0] > 0.0)
    assertTrue("Trapezoidal does not damp stiff mode", abs(t10.finalState[0]) > 0.6)
    var expectedTr10 = 1.0
    repeat(10) { expectedTr10 *= -49.0 / 51.0 }
    assertEquals(expectedTr10, t10.finalState[0], 1e-9)

    // (c) Adaptive TR-BDF2 at lambda = 1e6.
    val megaDecay = OdeSystem { _, y, out -> out[0] = -1e6 * y[0] }
    val megaJac = OdeJacobian { _, _, out -> out[0] = -1e6 }
    val adapt = expectOk(
      ImplicitOdeSolver.solve(
        megaDecay,
        0.0,
        doubleArrayOf(1.0),
        1.0,
        megaJac,
        ImplicitOdeConfig(
          method = ImplicitMethod.TR_BDF2,
          absTol = 1e-10,
          relTol = 1e-10,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
      ),
    )
    assertEquals(exp(-1e6), adapt.finalState[0], 1e-12)
  }

  // -------------------------------------------------------------------------
  // Scenario 2: Robertson stiff chemical system (empirical non-negativity note)
  // -------------------------------------------------------------------------

  @Test
  fun robertsonChemistry_conservesMassAndAdaptsAcrossOrdersOfMagnitude() {
    val robertson = OdeSystem { _, y, out ->
      val y1 = y[0]
      val y2 = y[1]
      val y3 = y[2]
      val r1 = 0.04 * y1
      val r2 = 1e4 * y2 * y3
      val r3 = 3e7 * y2 * y2
      out[0] = -r1 + r2
      out[1] = r1 - r2 - r3
      out[2] = r3
    }
    val jac = OdeJacobian { _, y, out ->
      val y2 = y[1]
      val y3 = y[2]
      out[0] = -0.04; out[1] = 1e4 * y3; out[2] = 1e4 * y2
      out[3] = 0.04; out[4] = -1e4 * y3 - 6e7 * y2; out[5] = -1e4 * y2
      out[6] = 0.0; out[7] = 6e7 * y2; out[8] = 0.0
    }
    val cfg = ImplicitOdeConfig(
      method = ImplicitMethod.TR_BDF2,
      relTol = 1e-6,
      componentAbsTols = doubleArrayOf(1e-8, 1e-12, 1e-8),
      initialStepSize = 1e-6,
      maxSteps = 6_000,
      recordTrajectory = true,
      jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
    )
    val sol = expectOk(ImplicitOdeSolver.solve(robertson, 0.0, doubleArrayOf(1.0, 0.0, 0.0), 1e5, jac, cfg))
    val traj = sol.trajectory!!
    for (i in 0 until traj.sampleCount) {
      val s = traj.stateAt(i)
      val mass = s[0] + s[1] + s[2]
      assertEquals("Mass conservation violated at t=${s.t}", 1.0, mass, 1e-6)
      // Empirical assertion for this specific setup/tolerance (NOT a general TR-BDF2 positivity guarantee).
      assertTrue("Empirical non-negativity violated at t=${s.t}: ${s[0]}, ${s[1]}, ${s[2]}", s[0] >= -1e-9 && s[1] >= -1e-9 && s[2] >= -1e-9)
    }
    val minH = sol.stats.minAcceptedStepSize!!
    val maxH = sol.stats.maxAcceptedStepSize!!
    assertTrue("Expected dynamic step growth >= 1e6, got max=$maxH / min=$minH", maxH / minH >= 1e6)
    assertTrue("Expected < 5000 accepted steps, got ${sol.stats.acceptedSteps}", sol.stats.acceptedSteps < 5_000)
  }

  // -------------------------------------------------------------------------
  // Scenario 3: Stiff Van der Pol (accuracy + structural comparison vs DP5(4))
  // -------------------------------------------------------------------------

  @Test
  fun stiffVanDerPol_matchesReferenceAndOutperformsExplicitStepCount() {
    val mu = 1000.0
    val vdp = OdeSystem { _, y, out ->
      val x = y[0]
      val v = y[1]
      out[0] = v
      out[1] = mu * ((1.0 - x * x) * v - x)
    }
    val vdpJac = OdeJacobian { _, y, out ->
      val x = y[0]
      val v = y[1]
      out[0] = 0.0; out[1] = 1.0
      out[2] = mu * (-2.0 * x * v - 1.0); out[3] = mu * (1.0 - x * x)
    }
    val y0 = doubleArrayOf(2.0, 0.0)
    // One full relaxation oscillation cycle (period ≈ 1.614 for this rescaled stiff Van der Pol).
    val tEnd = 2.0

    val refSol = expectOk(
      ImplicitOdeSolver.solve(
        vdp, 0.0, y0, tEnd, vdpJac,
        ImplicitOdeConfig(
          method = ImplicitMethod.TR_BDF2,
          absTol = 1e-8,
          relTol = 1e-7,
          maxSteps = 20_000,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
      ),
    )
    val sol = expectOk(
      ImplicitOdeSolver.solve(
        vdp, 0.0, y0, tEnd, vdpJac,
        ImplicitOdeConfig(
          method = ImplicitMethod.TR_BDF2,
          absTol = 1e-6,
          relTol = 1e-5,
          maxSteps = 10_000,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
      ),
    )
    assertTrue("Expected |y1| <= 2.2, got ${sol.finalState[0]}", abs(sol.finalState[0]) <= 2.2)
    assertEquals(refSol.finalState[0], sol.finalState[0], 5e-2)
    assertNotNull(sol.stats.minAcceptedStepSize)
    assertNotNull(sol.stats.maxAcceptedStepSize)

    val dp54 = AdaptiveOdeSolver.solve(
      vdp, 0.0, y0, tEnd,
      AdaptiveOdeConfig(absTol = 1e-6, relTol = 1e-5, maxSteps = 50_000),
    )
    assertTrue("Expected DP5(4) Ok, got $dp54", dp54 is AnalysisResult.Ok)
    val dpStats = (dp54 as AnalysisResult.Ok).value.stats
    assertTrue(
      "Expected TR-BDF2 fewer accepted steps (${sol.stats.acceptedSteps}) than DP5(4) (${dpStats.acceptedSteps})",
      sol.stats.acceptedSteps < dpStats.acceptedSteps,
    )
    assertTrue(
      "Expected TR-BDF2 larger max step (${sol.stats.maxAcceptedStepSize}) than DP5(4) (${dpStats.maxAcceptedStepSize})",
      sol.stats.maxAcceptedStepSize!! > dpStats.maxAcceptedStepSize,
    )
  }

  // -------------------------------------------------------------------------
  // Scenario 4: Known eigenvalues + opt-in spectral stiffness diagnostics
  // -------------------------------------------------------------------------

  @Test
  fun linearSystemAndSpectralStiffnessDiagnostic_handleRealAndComplexEigenvalues() {
    // 3x3 block-diagonal matrix with complex pair (-0.5 ± 2i, |λ| ≈ 2.06) and real eigenvalue (-500).
    // Stiffness ratio ≈ 500 / 2.06 ≈ 242 >= 100.
    val sys = OdeSystem { _, y, out ->
      out[0] = -0.5 * y[0] - 2.0 * y[1]
      out[1] = 2.0 * y[0] - 0.5 * y[1]
      out[2] = -500.0 * y[2]
    }
    val jac = OdeJacobian { _, _, out ->
      out[0] = -0.5; out[1] = -2.0; out[2] = 0.0
      out[3] = 2.0; out[4] = -0.5; out[5] = 0.0
      out[6] = 0.0; out[7] = 0.0; out[8] = -500.0
    }
    val report = expectOk(
      ImplicitOdeSolver.diagnoseSpectralStiffness(
        system = sys,
        t = 0.0,
        state = doubleArrayOf(1.0, 0.0, 1.0),
        stepSize = 0.1,
        jacobian = jac,
        jacobianConfig = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
      ),
    )
    assertEquals(StiffnessIndicator.SPECTRAL_INDICATOR, report.indicator)
    assertTrue(report.exceedsExplicitRealAxisReference)
    assertEquals(-500.0, report.minRealPart, 1e-10)
    assertEquals(-0.5, report.maxRealPart, 1e-10)
    assertTrue(report.eigenvalues.any { it.eigenvalue is SchurEigenvalue.ComplexPair })

    // Dimension limit enforcement.
    val dimErr = expectErr(
      ImplicitOdeSolver.diagnoseSpectralStiffness(
        system = OdeSystem { _, y, out -> y.copyInto(out) },
        t = 0.0,
        state = DoubleArray(5),
        stepSize = 0.1,
        jacobianConfig = JacobianConfig(maxDimension = 4),
      ),
    )
    assertTrue("Expected DimensionMismatch, got $dimErr", dimErr is ImplicitOdeFailure.DimensionMismatch)
  }

  // -------------------------------------------------------------------------
  // Scenario 5, 6, 8, 9, 10: Equilibrium, FD vs Analytic, scaling, zero comps, non-finite
  // -------------------------------------------------------------------------

  @Test
  fun nonlinearEquilibriumAndZeroComponentsAndExtremeScaling() {
    // Equilibrium at y = 1e6 stays exact within tolerance.
    val eq = OdeSystem { _, y, out -> out[0] = -1000.0 * (y[0] - 1e6) }
    val eqSol = expectOk(
      ImplicitOdeSolver.solve(eq, 0.0, doubleArrayOf(1e6), 1.0, config = ImplicitOdeConfig(absTol = 1e-9, relTol = 1e-9)),
    )
    assertEquals(1e6, eqSol.finalState[0], 1e-9)

    // Zero component with absTol = 0.0, relTol = 1e-8.
    val decay2 = OdeSystem { _, y, out ->
      out[0] = -y[0]
      out[1] = -y[1]
    }
    val zSol = expectOk(
      ImplicitOdeSolver.solve(
        decay2, 0.0, doubleArrayOf(0.0, 1.0), 1.0,
        config = ImplicitOdeConfig(absTol = 0.0, relTol = 1e-8),
      ),
    )
    assertEquals(0.0, zSol.finalState[0], 0.0)
    assertEquals(exp(-1.0), zSol.finalState[1], 1e-6)

    // Extreme mixed scaling [1e-12, 1e12].
    val mixedSol = expectOk(
      ImplicitOdeSolver.solve(
        decay2, 0.0, doubleArrayOf(1e-12, 1e12), 1.0,
        config = ImplicitOdeConfig(
          componentAbsTols = doubleArrayOf(1e-20, 1e4),
          relTol = 1e-7,
          jacobian = JacobianConfig(componentScales = doubleArrayOf(1e-12, 1e12)),
        ),
      ),
    )
    assertEquals(1e-12 * exp(-1.0), mixedSol.finalState[0], 1e-17)
    assertEquals(1e12 * exp(-1.0), mixedSol.finalState[1], 1e7)

    // Overflowing state fails cleanly with UnrepresentableResult or NonFiniteOutput.
    val overflowSys = OdeSystem { _, y, out -> out[0] = 1e10 * y[0] }
    val ovErr = expectErr(
      ImplicitOdeSolver.solve(overflowSys, 0.0, doubleArrayOf(1e308), 1.0),
    )
    assertTrue(
      "Expected overflow/non-finite failure, got $ovErr",
      ovErr is ImplicitOdeFailure.NonFiniteOutput ||
        ovErr is ImplicitOdeFailure.UnrepresentableResult ||
        ovErr is ImplicitOdeFailure.NonlinearSolveFailed ||
        ovErr is ImplicitOdeFailure.StepSizeUnderflow,
    )
  }

  @Test
  fun analyticNonFiniteJacobianAndFdNonFiniteProbeAreImmediatelyTerminal() {
    val sys = OdeSystem { _, y, out -> out[0] = -y[0] }
    val badJac = OdeJacobian { _, _, out -> out[0] = Double.NaN }
    val resAdapt = expectErr(
      ImplicitOdeSolver.solve(
        sys, 0.0, doubleArrayOf(1.0), 1.0, badJac,
        ImplicitOdeConfig(jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC)),
      ),
    )
    assertTrue("Expected NonFiniteOutput(analytic_jacobian), got $resAdapt", resAdapt is ImplicitOdeFailure.NonFiniteOutput)
    assertEquals("analytic_jacobian", (resAdapt as ImplicitOdeFailure.NonFiniteOutput).stage)
    assertEquals(0, resAdapt.stats.rejectedNewtonSteps)
    assertEquals(0, resAdapt.stats.rejectedLinearSteps)

    val badProbe = OdeSystem { _, y, out ->
      out[0] = if (y[0] == 1.0) -1.0 else Double.POSITIVE_INFINITY
    }
    val resProbe = expectErr(
      ImplicitOdeSolver.solve(
        badProbe, 0.0, doubleArrayOf(1.0), 1.0, null,
        ImplicitOdeConfig(
          initialStepSize = 0.1,
          jacobian = JacobianConfig(strategy = JacobianStrategy.FINITE_DIFFERENCE_CENTRAL),
        ),
      ),
    )
    assertTrue("Expected NonFiniteOutput(fd_jacobian_probe), got $resProbe", resProbe is ImplicitOdeFailure.NonFiniteOutput)
    assertEquals("fd_jacobian_probe", (resProbe as ImplicitOdeFailure.NonFiniteOutput).stage)
  }

  @Test
  fun wAssemblyProductOverflowReducesStepInAdaptiveAndTerminatesInFixed() {
    val sys = OdeSystem { _, y, out -> out[0] = -1e308 * y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = -1e308 }
    val fixedErr = expectErr(
      ImplicitOdeSolver.solveFixed(
        sys, 0.0, doubleArrayOf(0.0), 10.0, 1, jac,
        ImplicitOdeConfig(
          method = ImplicitMethod.IMPLICIT_EULER,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
      ),
    )
    assertTrue("Expected UnrepresentableResult, got $fixedErr", fixedErr is ImplicitOdeFailure.UnrepresentableResult)
    assertEquals("assemble_w_product", (fixedErr as ImplicitOdeFailure.UnrepresentableResult).stage)

    val adapt = expectOk(
      ImplicitOdeSolver.solve(
        sys, 0.0, doubleArrayOf(0.0), 1.0, jac,
        ImplicitOdeConfig(
          method = ImplicitMethod.IMPLICIT_EULER,
          initialStepSize = 1.0,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
      ),
    )
    assertEquals(0.0, adapt.finalState[0], 0.0)
  }

  // -------------------------------------------------------------------------
  // Scenario 7: Adaptive recovery on deterministic exact-zero-pivot
  // -------------------------------------------------------------------------

  @Test
  fun adaptiveSolverRecoversFromExactZeroPivot() {
    val sys = OdeSystem { _, y, out -> out[0] = 2.0 * y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = 2.0 }
    val sol = expectOk(
      ImplicitOdeSolver.solve(
        sys, 0.0, doubleArrayOf(1.0), 0.5, jac,
        ImplicitOdeConfig(
          method = ImplicitMethod.IMPLICIT_EULER,
          initialStepSize = 0.5, // W = 1 - 1*0.5*2 = 0.0 exactly
          absTol = 1e-4,
          relTol = 1e-4,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
      ),
    )
    assertTrue("Expected >= 1 linear rejection, got ${sol.stats.rejectedLinearSteps}", sol.stats.rejectedLinearSteps >= 1)
    assertEquals(exp(1.0), sol.finalState[0], 5e-2)
  }

  // -------------------------------------------------------------------------
  // Short-interval, zero-span, final-step dyadic pinning, & invalid bounds
  // -------------------------------------------------------------------------

  @Test
  fun shortIntervalsAndZeroSpanAndInvalidBounds() {
    val sys = OdeSystem { _, y, out -> out[0] = -y[0] }

    // Forward 1-ulp short interval: tEnd != t0, absSpan < hRes(1.0).
    val tNextUp = Math.nextUp(1.0)
    val fwdShort = expectOk(
      ImplicitOdeSolver.solve(
        sys, 1.0, doubleArrayOf(1.0), tNextUp,
        config = ImplicitOdeConfig(minStepSize = 0.0, maxStepSize = 1e-15),
      ),
    )
    assertEquals(1, fwdShort.stats.acceptedSteps)
    assertEquals(tNextUp, fwdShort.finalState.t, 0.0)
    assertFalse(fwdShort.stats.finalStepWasShortPinned)
    assertEquals(tNextUp - 1.0, fwdShort.stats.minAcceptedStepSize!!, 0.0)

    // Backward 1-ulp short interval.
    val tNextDown = Math.nextDown(1.0)
    val bwdShort = expectOk(
      ImplicitOdeSolver.solve(
        sys, 1.0, doubleArrayOf(1.0), tNextDown,
        config = ImplicitOdeConfig(minStepSize = 0.0, maxStepSize = 1e-15),
      ),
    )
    assertEquals(1, bwdShort.stats.acceptedSteps)
    assertEquals(tNextDown, bwdShort.finalState.t, 0.0)
    assertFalse(bwdShort.stats.finalStepWasShortPinned)

    // Zero-span short-circuit (0 evaluations, null step stats).
    val z = expectOk(ImplicitOdeSolver.solve(sys, 1.0, doubleArrayOf(2.0), 1.0))
    assertEquals(0, z.stats.acceptedSteps)
    assertEquals(0L, z.stats.rhsEvaluations)
    assertEquals(0L, z.stats.jacobianEvaluations)
    assertEquals(0L, z.stats.luFactorizations)
    assertEquals(0L, z.stats.linearSolves)
    assertNull(z.stats.minAcceptedStepSize)
    assertNull(z.stats.maxAcceptedStepSize)
    assertNull(z.stats.lastStepSize)
    assertFalse(z.stats.finalStepWasShortPinned)
    assertEquals(StiffnessIndicator.INDETERMINATE, z.stiffnessSummary.indicator)

    // minStepSize > absSpan -> InvalidInput with 0 evaluations.
    var rhsCalled = false
    val spySys = OdeSystem { _, y, out -> rhsCalled = true; out[0] = -y[0] }
    val minGtSpan = expectErr(
      ImplicitOdeSolver.solve(spySys, 0.0, doubleArrayOf(1.0), 0.1, config = ImplicitOdeConfig(minStepSize = 0.2)),
    )
    assertTrue(minGtSpan is ImplicitOdeFailure.InvalidInput)
    assertFalse(rhsCalled)

    // Impossible step under maxStepSize (ulp(1e16) = 2.0 > maxStepSize = 1.0).
    val imp = expectErr(
      ImplicitOdeSolver.solve(spySys, 1e16, doubleArrayOf(1.0), 1e16 + 10.0, config = ImplicitOdeConfig(maxStepSize = 1.0)),
    )
    assertTrue("Expected StepSizeUnderflow, got $imp", imp is ImplicitOdeFailure.StepSizeUnderflow)
    assertFalse(rhsCalled)

    // solveFixed hNominal < minStepSize -> InvalidInput with 0 evaluations.
    val fixedMinErr = expectErr(
      ImplicitOdeSolver.solveFixed(spySys, 0.0, doubleArrayOf(1.0), 1.0, 3, config = ImplicitOdeConfig(minStepSize = 0.4)),
    )
    assertTrue(fixedMinErr is ImplicitOdeFailure.InvalidInput)
    assertFalse(rhsCalled)
  }

  @Test
  fun deterministicDyadicFinalStepShortPinned_forwardAndBackward() {
    val decayFwd = OdeSystem { _, y, out -> out[0] = -y[0] }
    val cfg = ImplicitOdeConfig(
      method = ImplicitMethod.TR_BDF2,
      absTol = 1.0,
      relTol = 1.0,
      minStepSize = 0.75,
      maxStepSize = 0.75,
      initialStepSize = 0.75,
      recordTrajectory = true,
    )
    val fwd = expectOk(ImplicitOdeSolver.solve(decayFwd, 0.0, doubleArrayOf(1.0), 1.0, config = cfg))
    assertEquals(2, fwd.stats.acceptedSteps)
    assertEquals(0.75, fwd.trajectory!!.timeAt(1), 0.0)
    assertEquals(1.0, fwd.finalState.t, 0.0)
    assertEquals(0.25, fwd.stats.lastStepSize!!, 0.0)
    assertEquals(0.25, fwd.stats.minAcceptedStepSize!!, 0.0)
    assertEquals(0.75, fwd.stats.maxAcceptedStepSize!!, 0.0)
    assertTrue(fwd.stats.finalStepWasShortPinned)

    val decayBwd = OdeSystem { _, y, out -> out[0] = y[0] }
    val bwd = expectOk(ImplicitOdeSolver.solve(decayBwd, 1.0, doubleArrayOf(1.0), 0.0, config = cfg))
    assertEquals(2, bwd.stats.acceptedSteps)
    assertEquals(0.25, bwd.trajectory!!.timeAt(1), 0.0)
    assertEquals(0.0, bwd.finalState.t, 0.0)
    assertEquals(0.25, bwd.stats.lastStepSize!!, 0.0)
    assertEquals(0.25, bwd.stats.minAcceptedStepSize!!, 0.0)
    assertEquals(0.75, bwd.stats.maxAcceptedStepSize!!, 0.0)
    assertTrue(bwd.stats.finalStepWasShortPinned)
  }

  // -------------------------------------------------------------------------
  // Convergence order & cross-check vs Explicit RK
  // -------------------------------------------------------------------------

  @Test
  fun convergenceOrderAndCrossCheckVsExplicitRk() {
    val sys = OdeSystem { t, y, out -> out[0] = -y[0] + sin(t) }
    val exact: (Double) -> Double = { t -> 0.5 * (sin(t) - cos(t) + 3.0 * exp(-t)) }
    val counts = listOf(20, 40, 80, 160)
    val tEnd = 2.0

    for ((method, expectedMin, expectedMax) in listOf(
      Triple(ImplicitMethod.IMPLICIT_EULER, 0.90, 1.10),
      Triple(ImplicitMethod.IMPLICIT_TRAPEZOIDAL, 1.90, 2.10),
      Triple(ImplicitMethod.TR_BDF2, 1.90, 2.10),
    )) {
      val hs = DoubleArray(counts.size)
      val errs = DoubleArray(counts.size)
      for (i in counts.indices) {
        val n = counts[i]
        val sol = expectOk(
          ImplicitOdeSolver.solveFixed(
            sys, 0.0, doubleArrayOf(1.0), tEnd, n,
            config = ImplicitOdeConfig(method = method, absTol = 1e-12, relTol = 1e-12),
          ),
        )
        hs[i] = tEnd / n.toDouble()
        errs[i] = abs(sol.finalState[0] - exact(tEnd))
      }
      val fit = ConvergenceAnalysis.fitLogLogOrder(hs, errs)
      assertTrue("Expected Ok order fit for $method, got $fit", fit is AnalysisResult.Ok)
      val slope = (fit as AnalysisResult.Ok).value.slope
      assertTrue("Method $method order $slope not in [$expectedMin, $expectedMax]", slope in expectedMin..expectedMax)
    }

    // Cross-check harmonic oscillator vs RK4 and verify toOdeStats().
    val harmonic = OdeSystem { _, y, out -> out[0] = y[1]; out[1] = -y[0] }
    val impH = expectOk(
      ImplicitOdeSolver.solve(harmonic, 0.0, doubleArrayOf(1.0, 0.0), 1.0, config = ImplicitOdeConfig(absTol = 1e-8, relTol = 1e-8)),
    )
    val rkH = ExplicitRungeKutta.solve(harmonic, 0.0, doubleArrayOf(1.0, 0.0), 1.0, ExplicitRkMethod.RK4, OdeStepConfig(200))
    assertTrue(rkH is AnalysisResult.Ok)
    val rkState = (rkH as AnalysisResult.Ok).value.finalState
    assertEquals(rkState[0], impH.finalState[0], 1e-5)
    assertEquals(rkState[1], impH.finalState[1], 1e-5)
    val compat = impH.stats.toOdeStats()
    assertEquals(impH.stats.acceptedSteps, compat.acceptedSteps)
    assertEquals(impH.stats.rhsEvaluations, compat.rhsEvaluations)
  }

  // -------------------------------------------------------------------------
  // Budgets (zero overshoot), cancellation, immutability, determinism
  // -------------------------------------------------------------------------

  @Test
  fun resourceBudgetsEnforceStrictZeroOvershoot() {
    val sys = OdeSystem { _, y, out -> out[0] = -y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = -1.0 }
    val base = ImplicitOdeConfig(method = ImplicitMethod.TR_BDF2, jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC))

    val rhsLim = expectErr(ImplicitOdeSolver.solve(sys, 0.0, doubleArrayOf(1.0), 1.0, jac, ImplicitOdeConfig(maxRhsEvaluations = 3L, jacobian = base.jacobian)))
    assertTrue(rhsLim is ImplicitOdeFailure.LimitExceeded && rhsLim.limitKind == "max_rhs_evaluations" && rhsLim.observed == 3L)

    val jacLim = expectErr(ImplicitOdeSolver.solve(sys, 0.0, doubleArrayOf(1.0), 1.0, jac, ImplicitOdeConfig(maxJacobianEvaluations = 0L, jacobian = base.jacobian)))
    assertTrue(jacLim is ImplicitOdeFailure.LimitExceeded && jacLim.limitKind == "max_jacobian_evaluations" && jacLim.observed == 0L)

    val luLim = expectErr(ImplicitOdeSolver.solve(sys, 0.0, doubleArrayOf(1.0), 1.0, jac, ImplicitOdeConfig(maxLuFactorizations = 0L, jacobian = base.jacobian)))
    assertTrue(luLim is ImplicitOdeFailure.LimitExceeded && luLim.limitKind == "max_lu_factorizations" && luLim.observed == 0L)

    val solLim = expectErr(ImplicitOdeSolver.solve(sys, 0.0, doubleArrayOf(1.0), 1.0, jac, ImplicitOdeConfig(maxLinearSolves = 0L, jacobian = base.jacobian)))
    assertTrue(solLim is ImplicitOdeFailure.LimitExceeded && solLim.limitKind == "max_linear_solves" && solLim.observed == 0L)

    val stepLim = expectErr(ImplicitOdeSolver.solve(sys, 0.0, doubleArrayOf(1.0), 10.0, jac, ImplicitOdeConfig(maxSteps = 1, initialStepSize = 0.1, maxStepSize = 0.1, jacobian = base.jacobian)))
    assertTrue(stepLim is ImplicitOdeFailure.LimitExceeded && stepLim.limitKind == "max_steps" && stepLim.observed == 1L)

    val rejLim = expectErr(
      ImplicitOdeSolver.solve(
        OdeSystem { _, y, out -> out[0] = -1000.0 * y[0] },
        0.0,
        doubleArrayOf(1.0),
        1.0,
        OdeJacobian { _, _, out -> out[0] = -1000.0 },
        ImplicitOdeConfig(
          method = ImplicitMethod.IMPLICIT_EULER,
          absTol = 1e-12,
          relTol = 1e-12,
          initialStepSize = 1.0,
          maxConsecutiveRejections = 2,
          jacobian = base.jacobian,
        ),
      ),
    )
    assertTrue(rejLim is ImplicitOdeFailure.LimitExceeded && rejLim.limitKind == "max_consecutive_rejections" && rejLim.observed == 2L)
  }

  @Test
  fun cancellationInsideCallbacksAndDeterminismAndImmutability() {
    var cancel = false
    val sysCancelInJac = OdeSystem { _, y, out -> out[0] = -y[0] }
    val jacCancel = OdeJacobian { _, _, out ->
      cancel = true
      out[0] = -1.0
    }
    val cRes = expectErr(
      ImplicitOdeSolver.solve(
        sysCancelInJac, 0.0, doubleArrayOf(1.0), 1.0, jacCancel,
        ImplicitOdeConfig(jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC), isCancelled = { cancel }),
      ),
    )
    assertTrue("Expected Cancelled, got $cRes", cRes is ImplicitOdeFailure.Cancelled)
    val c = cRes as ImplicitOdeFailure.Cancelled
    assertEquals(0, c.stats.acceptedSteps)
    assertNull(c.stats.minAcceptedStepSize)
    assertEquals(0.0, c.lastAcceptedState.t, 0.0)

    // Determinism & input isolation.
    val yIn = doubleArrayOf(1.5)
    val malicious = OdeSystem { _, state, out ->
      out[0] = -2.0 * state[0]
      state[0] = 999.0
    }
    val r1 = expectOk(ImplicitOdeSolver.solve(malicious, -0.0, yIn, 1.0, config = ImplicitOdeConfig(absTol = 1e-8, relTol = 1e-8)))
    val r2 = expectOk(ImplicitOdeSolver.solve(malicious, -0.0, yIn, 1.0, config = ImplicitOdeConfig(absTol = 1e-8, relTol = 1e-8)))
    assertEquals(1.5, yIn[0], 0.0)
    assertEquals(r1.finalState[0].toBits(), r2.finalState[0].toBits())
    assertEquals(r1.stats, r2.stats)
  }

  // -------------------------------------------------------------------------
  // Mandatory Stage 2B-8F TR-BDF2 Estimator Recovery Tests (E1–E8)
  // -------------------------------------------------------------------------

  private data class ExactTrBdf2LinearStep(
    val y1: Double,
    val k2: Double,
    val y2: Double,
    val k3: Double,
    val eRaw: Double,
    val f1: Double,
    val f2: Double,
  )

  private fun exactTrBdf2Linear(lambda: Double, h: Double, y0: Double): ExactTrBdf2LinearStep {
    val s2 = sqrt(2.0)
    val d = 1.0 - s2 / 2.0
    val w = s2 / 4.0
    val e1 = (s2 - 1.0) / 3.0
    val e2 = -1.0 / 3.0
    val e3 = (2.0 - s2) / 3.0
    val z = -lambda * h
    val denom = 1.0 - d * z
    val k1 = -lambda * y0
    val y1 = (y0 + d * h * k1) / denom
    val k2 = -lambda * y1
    val y2 = (y0 + w * h * (k1 + k2)) / denom
    val k3 = -lambda * y2
    val eRaw = h * (e1 * k1 + e2 * k2 + e3 * k3)
    val f1 = eRaw / denom
    val f2 = f1 / denom
    return ExactTrBdf2LinearStep(y1, k2, y2, k3, eRaw, f1, f2)
  }

  private data class StageAttemptRecord(
    val stageIndex: Int,
    val tStage: Double,
    val hAbs: Double,
    val cacheOrigin: JacobianOrigin,
    val isExactAtStart: Boolean,
    var firstRhsT: Double = Double.NaN,
    var firstRhsY: Double = Double.NaN,
  )

  private fun assertEstimatorRecovery(failOnSolve: Int) {
    require(failOnSolve == 1 || failOnSolve == 2)
    val lambda = 10.0
    val y0 = 1.0
    val hInitial = 0.1
    val hReduced = 0.025
    val gamma = 2.0 - sqrt(2.0)
    val exactInitial = exactTrBdf2Linear(lambda, hInitial, y0)
    val exactRetry = exactTrBdf2Linear(lambda, hReduced, y0)

    val events = mutableListOf<String>()
    val stageRecords = mutableListOf<StageAttemptRecord>()
    val jacCalls = mutableListOf<Pair<Double, Double>>()
    var awaitingFirstRhs: StageAttemptRecord? = null
    var sameHRefreshes = 0

    var injectionFired = false
    var attempt1Solve1Ok = false
    var attempt1Lu1: LuDecomposition? = null
    var attempt1Lu2: LuDecomposition? = null
    var attempt1ERaw: DoubleArray? = null
    var attempt1ETmp: DoubleArray? = null

    var retryObsLu1: LuDecomposition? = null
    var retryObsLu2: LuDecomposition? = null
    var retrySeamLu1: LuDecomposition? = null
    var retrySeamLu2: LuDecomposition? = null
    var retryRhs1Ref: DoubleArray? = null
    var retryOut1Ref: DoubleArray? = null
    var retryRhs2Ref: DoubleArray? = null
    var retryOut2Ref: DoubleArray? = null
    var retryERawVal: DoubleArray? = null
    var retryF1Val: DoubleArray? = null
    var retryF2Val: DoubleArray? = null
    var retrySolve1InputWasFinite = false
    var retrySolve2InputWasFinite = false

    val sys = OdeSystem { t, y, out ->
      awaitingFirstRhs?.let { rec ->
        rec.firstRhsT = t
        rec.firstRhsY = y[0]
        awaitingFirstRhs = null
      }
      out[0] = -lambda * y[0]
    }
    val jac = OdeJacobian { t, y, out ->
      val attemptTag = when (stageRecords.size) {
        1 -> "A1"
        3 -> "A2"
        else -> "AX"
      }
      events.add("${attemptTag}_JAC")
      jacCalls.add(t to y[0])
      out[0] = -lambda
    }
    val observer = object : StageObserver {
      override fun onStageAttempt(
        stageIndex: Int,
        tStage: Double,
        hAbs: Double,
        cacheOrigin: JacobianOrigin,
        isExactAtStart: Boolean,
      ) {
        val rec = StageAttemptRecord(stageIndex, tStage, hAbs, cacheOrigin, isExactAtStart)
        stageRecords.add(rec)
        awaitingFirstRhs = rec
        val idx = stageRecords.size
        val tag = when (idx) {
          1 -> "A1_S1"
          2 -> "A1_S2"
          3 -> "A2_S1"
          4 -> "A2_S2"
          else -> "AX_S$stageIndex"
        }
        events.add(tag)
      }

      override fun onSameHRefresh(stageIndex: Int, tStage: Double, refreshCountForStage: Int) {
        sameHRefreshes++
        events.add("SAME_H_REFRESH_S$stageIndex")
      }

      override fun onBeforeEstimatorFilter(solveIndex: Int, lu: LuDecomposition) {
        when (stageRecords.size) {
          2 -> {
            events.add("A1_OBS_F$solveIndex")
            if (solveIndex == 1) attempt1Lu1 = lu else attempt1Lu2 = lu
          }
          4 -> {
            events.add("A2_OBS_F$solveIndex")
            if (solveIndex == 1) retryObsLu1 = lu else retryObsLu2 = lu
          }
        }
      }
    }
    val seam = FilterSolveSeam { idx, lu, rhs, out ->
      assertNotSame("Filter solve $idx buffers must not alias", rhs, out)
      when (stageRecords.size) {
        2 -> {
          if (idx == 1 && failOnSolve == 1) {
            attempt1ERaw = rhs.copyOf()
            assertEquals("Attempt 1 e_raw mismatch", exactInitial.eRaw, attempt1ERaw!![0], 1e-12)
            // Poison both eRaw and eTmp with NaN to detect any stale-value reuse on retry.
            rhs.fill(Double.NaN)
            out.fill(Double.NaN)
            injectionFired = true
            events.add("A1_SEAM_F1_ERR")
            LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("Injected E1 solve 1 failure"))
          } else if (idx == 1 && failOnSolve == 2) {
            attempt1ERaw = rhs.copyOf()
            assertEquals("Attempt 1 e_raw mismatch", exactInitial.eRaw, attempt1ERaw[0], 1e-12)
            val realR1 = lu.solveInto(rhs, out)
            assertTrue("E2 requires Solve 1 to succeed before injecting Solve 2 failure, got $realR1", realR1 is LinearAlgebraResult.Ok)
            attempt1Solve1Ok = true
            attempt1ETmp = out.copyOf()
            assertEquals("Attempt 1 filter solve 1 output mismatch", exactInitial.f1, attempt1ETmp[0], 1e-12)
            // Safe to poison eRaw after Solve 1 completes; Solve 2 only reads eTmp.
            rhs.fill(Double.NaN)
            events.add("A1_SEAM_F1_OK")
            realR1
          } else if (idx == 2 && failOnSolve == 2) {
            assertTrue("E2 Solve 1 must have succeeded before Solve 2 executes", attempt1Solve1Ok)
            assertTrue("Attempt 1 Solve 2 must share Attempt 1 Solve 1 LU snapshot", lu === attempt1Lu1)
            assertEquals("Attempt 1 Solve 2 input must match Solve 1 output", attempt1ETmp!![0], rhs[0], 1e-15)
            // Poison both eTmp and eFiltered with NaN to detect any stale-value reuse on retry.
            rhs.fill(Double.NaN)
            out.fill(Double.NaN)
            injectionFired = true
            events.add("A1_SEAM_F2_ERR")
            LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("Injected E2 solve 2 failure"))
          } else {
            error("Unexpected Attempt 1 filter seam call: failOnSolve=$failOnSolve, idx=$idx")
          }
        }
        4 -> {
          if (idx == 1) {
            retrySeamLu1 = lu
            retryRhs1Ref = rhs
            retryOut1Ref = out
            retrySolve1InputWasFinite = rhs.all { it.isFinite() }
            retryERawVal = rhs.copyOf()
            val realR1 = lu.solveInto(rhs, out)
            assertTrue("Retry Solve 1 must succeed, got $realR1", realR1 is LinearAlgebraResult.Ok)
            retryF1Val = out.copyOf()
            events.add("A2_SEAM_F1_OK")
            realR1
          } else {
            retrySeamLu2 = lu
            retryRhs2Ref = rhs
            retryOut2Ref = out
            retrySolve2InputWasFinite = rhs.all { it.isFinite() }
            val realR2 = lu.solveInto(rhs, out)
            assertTrue("Retry Solve 2 must succeed, got $realR2", realR2 is LinearAlgebraResult.Ok)
            retryF2Val = out.copyOf()
            events.add("A2_SEAM_F2_OK")
            realR2
          }
        }
        else -> null
      }
    }

    val sol = expectOk(
      ImplicitOdeSolver.solveInternal(
        system = sys,
        t0 = 0.0,
        y0 = doubleArrayOf(y0),
        tEnd = 0.1,
        jacobian = jac,
        config = ImplicitOdeConfig(
          method = ImplicitMethod.TR_BDF2,
          initialStepSize = hInitial,
          absTol = 1e-2,
          relTol = 1e-2,
          newtonFailureScaleFactor = 0.25,
          recordTrajectory = true,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
        filterSolveSeam = seam,
        observer = observer,
      ),
    )

    // 1. Injected error occurred at the intended filter solve and exact event order.
    assertTrue("Injection on solve $failOnSolve must have fired", injectionFired)
    assertEquals("No same-h refresh permitted on estimator failure", 0, sameHRefreshes)
    val expectedPrefix = if (failOnSolve == 1) {
      listOf(
        "A1_S1", "A1_JAC", "A1_S2", "A1_OBS_F1", "A1_SEAM_F1_ERR",
        "A2_S1", "A2_JAC", "A2_S2", "A2_OBS_F1", "A2_SEAM_F1_OK", "A2_OBS_F2", "A2_SEAM_F2_OK",
      )
    } else {
      listOf(
        "A1_S1", "A1_JAC", "A1_S2", "A1_OBS_F1", "A1_SEAM_F1_OK", "A1_OBS_F2", "A1_SEAM_F2_ERR",
        "A2_S1", "A2_JAC", "A2_S2", "A2_OBS_F1", "A2_SEAM_F1_OK", "A2_OBS_F2", "A2_SEAM_F2_OK",
      )
    }
    assertEquals("Exact Attempt 1 -> Retry event sequence mismatch", expectedPrefix, events.take(expectedPrefix.size))
    if (failOnSolve == 1) {
      assertNull("Solve 2 must not execute on failed Attempt 1 in E1", attempt1Lu2)
    } else {
      assertTrue("Solve 1 must succeed before Solve 2 failure in E2", attempt1Solve1Ok)
      assertNotNull("Solve 2 observer must run on Attempt 1 in E2", attempt1Lu2)
      assertTrue("Attempt 1 filter solves must share one LU snapshot", attempt1Lu1 === attempt1Lu2)
    }

    // 2. No accepted-step commit occurred for the failed attempt (t=0.1 was never committed).
    assertEquals(1, sol.stats.rejectedEstimatorSteps)
    assertEquals(hReduced, sol.stats.initialStepSizeUsed!!, 1e-12)
    val traj = sol.trajectory
    assertNotNull("Trajectory required to confirm non-commit", traj)
    assertEquals(0.0, traj!!.timeAt(0), 0.0)
    assertEquals(y0, traj.stateAt(0)[0], 0.0)
    assertEquals("First committed time must be retry t=0.025, not failed t=0.1", hReduced, traj.timeAt(1), 1e-15)
    assertEquals("First committed state must match retry TR-BDF2 y2", exactRetry.y2, traj.stateAt(1)[0], 1e-12)
    assertTrue(sol.stats.attemptedSteps >= sol.stats.acceptedSteps + 1)

    // 3, 4, 5. Cache invalidated before retry, reduced step size used, both stages recomputed from y0=1.0.
    assertTrue("Expected at least 4 stage records (Attempt 1 + Retry), got ${stageRecords.size}", stageRecords.size >= 4)
    val a1s1 = stageRecords[0]
    val a1s2 = stageRecords[1]
    val a2s1 = stageRecords[2]
    val a2s2 = stageRecords[3]

    assertEquals(1, a1s1.stageIndex)
    assertEquals(hInitial, a1s1.hAbs, 0.0)
    assertEquals(gamma * hInitial, a1s1.tStage, 1e-15)
    assertEquals(JacobianOrigin.NONE, a1s1.cacheOrigin)
    assertFalse(a1s1.isExactAtStart)

    assertEquals(2, a1s2.stageIndex)
    assertEquals(hInitial, a1s2.hAbs, 0.0)
    assertEquals(hInitial, a1s2.tStage, 1e-15)
    assertEquals(JacobianOrigin.CURRENT_STEP_OTHER_STAGE, a1s2.cacheOrigin)
    assertFalse(a1s2.isExactAtStart)

    assertEquals(1, a2s1.stageIndex)
    assertEquals(hReduced, a2s1.hAbs, 0.0)
    assertEquals(gamma * hReduced, a2s1.tStage, 1e-15)
    assertEquals("Cache must be invalidated (JacobianOrigin.NONE) before retry Stage 1", JacobianOrigin.NONE, a2s1.cacheOrigin)
    assertFalse("Retry Stage 1 must not see an exact cached Jacobian", a2s1.isExactAtStart)
    assertEquals(gamma * hReduced, a2s1.firstRhsT, 1e-15)
    assertEquals("Retry Stage 1 must start from last accepted y0=1.0", y0.toBits(), a2s1.firstRhsY.toBits())

    assertEquals(2, a2s2.stageIndex)
    assertEquals(hReduced, a2s2.hAbs, 0.0)
    assertEquals(hReduced, a2s2.tStage, 1e-15)
    assertEquals(JacobianOrigin.CURRENT_STEP_OTHER_STAGE, a2s2.cacheOrigin)
    assertFalse(a2s2.isExactAtStart)
    assertEquals(hReduced, a2s2.firstRhsT, 1e-15)
    assertEquals("Retry Stage 2 must start from last accepted y0=1.0", y0.toBits(), a2s2.firstRhsY.toBits())

    // 6. Retry obtained a fresh Jacobian and a distinct LU factorization.
    assertTrue("Expected at least 2 Jacobian evaluations, got ${jacCalls.size}", jacCalls.size >= 2)
    assertEquals(gamma * hInitial, jacCalls[0].first, 1e-15)
    assertEquals(y0.toBits(), jacCalls[0].second.toBits())
    assertEquals(gamma * hReduced, jacCalls[1].first, 1e-15)
    assertEquals(y0.toBits(), jacCalls[1].second.toBits())
    assertTrue(sol.stats.jacobianEvaluations >= 2L)
    assertTrue(sol.stats.luFactorizations >= 2L)
    assertNotNull(attempt1Lu1)
    assertNotNull(retryObsLu1)
    assertTrue("Retry must build a fresh LU distinct from failed Attempt 1", retryObsLu1 !== attempt1Lu1)

    // 7. Both estimator filter solves on retry used the retry's identical LU snapshot.
    assertTrue("Retry Solve 1 observer and seam must observe same LU", retryObsLu1 === retrySeamLu1)
    assertTrue("Retry Solve 2 observer and seam must observe same LU", retryObsLu2 === retrySeamLu2)
    assertTrue("Retry Solve 1 and Solve 2 must share the identical LU snapshot", retryObsLu1 === retryObsLu2)

    // 8. No stale stage values or poisoned estimator scratch values reused; buffers remain non-aliasing.
    assertNotNull(retryRhs1Ref)
    assertNotNull(retryOut1Ref)
    assertNotNull(retryRhs2Ref)
    assertNotNull(retryOut2Ref)
    assertNotSame(retryRhs1Ref, retryOut1Ref)
    assertNotSame(retryRhs2Ref, retryOut2Ref)
    assertTrue("Retry Solve 2 input must be Retry Solve 1 output", retryOut1Ref === retryRhs2Ref)
    assertNotSame("Retry Solve 2 output must differ from Retry Solve 1 input", retryRhs1Ref, retryOut2Ref)

    assertTrue("Retry eRaw must be cleanly overwritten (no NaN poison)", retrySolve1InputWasFinite)
    assertTrue("Retry eTmp must be cleanly overwritten (no NaN poison)", retrySolve2InputWasFinite)
    assertEquals("Retry e_raw must match exact h=0.025 formula (no stale stage data)", exactRetry.eRaw, retryERawVal!![0], 1e-12)
    assertEquals("Retry filter 1 must match exact h=0.025 W^-1 e_raw", exactRetry.f1, retryF1Val!![0], 1e-12)
    assertEquals("Retry filter 2 must match exact h=0.025 W^-2 e_raw", exactRetry.f2, retryF2Val!![0], 1e-12)
    assertTrue("Retry e_raw must differ from failed Attempt 1 e_raw", abs(retryERawVal[0] - attempt1ERaw!![0]) > 1e-3)
    if (failOnSolve == 2) {
      assertTrue("Retry filter 1 must differ from failed Attempt 1 filter 1", abs(retryF1Val[0] - attempt1ETmp!![0]) > 1e-3)
    }

    assertEquals(exp(-1.0), sol.finalState[0], 5e-2)
  }

  @Test
  fun estimator_E1_solve1FailureInvalidatesCacheAndRecomputesWithFreshFactor() {
    assertEstimatorRecovery(failOnSolve = 1)
  }

  @Test
  fun estimator_E2_solve2FailureAfterSolve1SuccessInvalidatesCacheAndRecomputesWithFreshFactor() {
    assertEstimatorRecovery(failOnSolve = 2)
  }

  @Test
  fun estimator_E1_E2_solve1AndSolve2FailuresCannotCommitAndRetryAtReducedH() {
    val sys = OdeSystem { _, y, out -> out[0] = -10.0 * y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = -10.0 }

    for (failOnSolve in listOf(1, 2)) {
      var injected = false
      val seam = FilterSolveSeam { idx, _, _, _ ->
        if (!injected && idx == failOnSolve) {
          injected = true
          LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("Injected filter solve $failOnSolve overflow"))
        } else {
          null
        }
      }
      val sol = expectOk(
        ImplicitOdeSolver.solveInternal(
          system = sys,
          t0 = 0.0,
          y0 = doubleArrayOf(1.0),
          tEnd = 0.1,
          jacobian = jac,
          config = ImplicitOdeConfig(
            method = ImplicitMethod.TR_BDF2,
            initialStepSize = 0.1,
            absTol = 1e-2,
            relTol = 1e-2,
            newtonFailureScaleFactor = 0.25,
            jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
          ),
          filterSolveSeam = seam,
          observer = null,
        ),
      )
      assertTrue("Injection on solve $failOnSolve must have fired", injected)
      assertEquals("Estimator rejection count for solve $failOnSolve", 1, sol.stats.rejectedEstimatorSteps)
      assertEquals("First accepted step must use reduced h=0.025", 0.025, sol.stats.initialStepSizeUsed!!, 1e-12)
      assertEquals(exp(-1.0), sol.finalState[0], 5e-2)
    }
  }

  @Test
  fun estimator_E3_structuralSolveErrorIsImmediatelyTerminal() {
    val sys = OdeSystem { _, y, out -> out[0] = -10.0 * y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = -10.0 }
    val seam = FilterSolveSeam { idx, _, _, _ ->
      if (idx == 1) LinearAlgebraResult.Err(LinearAlgebraFailure.InvalidInput("alias")) else null
    }
    val err = expectErr(
      ImplicitOdeSolver.solveInternal(
        system = sys,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0),
        tEnd = 0.1,
        jacobian = jac,
        config = ImplicitOdeConfig(
          method = ImplicitMethod.TR_BDF2,
          initialStepSize = 0.1,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
        filterSolveSeam = seam,
        observer = null,
      ),
    )
    assertTrue("Expected LinearAlgebra, got $err", err is ImplicitOdeFailure.LinearAlgebra)
    val la = err as ImplicitOdeFailure.LinearAlgebra
    assertTrue(la.failure is LinearAlgebraFailure.InvalidInput)
    assertEquals(0, la.stats.acceptedSteps)
    assertEquals(1, la.stats.rejectedEstimatorSteps)
  }

  @Test
  fun estimator_E4_noMixingOfStaleJacobianWithOldStagesOnRetry() {
    val sys = OdeSystem { _, y, out -> out[0] = -10.0 * y[0] }
    var jacCalls = 0
    val jac = OdeJacobian { _, _, out ->
      jacCalls++
      out[0] = -10.0
    }
    var stage1Calls = 0
    var stage2Calls = 0
    var filterLu1: LuDecomposition? = null
    var filterLu2: LuDecomposition? = null
    var failedOnce = false

    val observer = object : StageObserver {
      override fun onStageAttempt(stageIndex: Int, tStage: Double, hAbs: Double, cacheOrigin: JacobianOrigin, isExactAtStart: Boolean) {
        if (stageIndex == 1) stage1Calls++
        if (stageIndex == 2) stage2Calls++
      }

      override fun onBeforeEstimatorFilter(solveIndex: Int, lu: LuDecomposition) {
        if (failedOnce) {
          if (solveIndex == 1) filterLu1 = lu
          if (solveIndex == 2) filterLu2 = lu
        }
      }
    }
    val seam = FilterSolveSeam { idx, _, _, _ ->
      if (!failedOnce && idx == 1) {
        failedOnce = true
        LinearAlgebraResult.Err(LinearAlgebraFailure.NonFiniteOutput("Injected"))
      } else {
        null
      }
    }

    val sol = expectOk(
      ImplicitOdeSolver.solveInternal(
        system = sys,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0),
        tEnd = 0.02,
        jacobian = jac,
        config = ImplicitOdeConfig(
          method = ImplicitMethod.TR_BDF2,
          initialStepSize = 0.02,
          absTol = 1e-2,
          relTol = 1e-2,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
        filterSolveSeam = seam,
        observer = observer,
      ),
    )
    assertEquals(1, sol.stats.rejectedEstimatorSteps)
    assertTrue("Expected cache invalidation & fresh J on retry", jacCalls >= 2)
    assertTrue("Expected both stages recomputed after estimator failure", stage1Calls >= 2 && stage2Calls >= 2)
    assertNotNull(filterLu1)
    assertTrue("Both filter solves must share the identical LU snapshot", filterLu1 === filterLu2)
  }

  @Test
  fun estimator_E5_distinctNonAliasingScratchBuffersUsedForBothSolves() {
    val sys = OdeSystem { _, y, out -> out[0] = -10.0 * y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = -10.0 }
    var rhs1: DoubleArray? = null
    var out1: DoubleArray? = null
    var rhs2: DoubleArray? = null
    var out2: DoubleArray? = null
    val seam = FilterSolveSeam { idx, _, rhs, out ->
      assertNotSame("solveInto buffers must not alias", rhs, out)
      if (idx == 1) {
        rhs1 = rhs
        out1 = out
      } else {
        rhs2 = rhs
        out2 = out
      }
      null
    }
    expectOk(
      ImplicitOdeSolver.solveInternal(
        system = sys,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0),
        tEnd = 0.02,
        jacobian = jac,
        config = ImplicitOdeConfig(
          method = ImplicitMethod.TR_BDF2,
          initialStepSize = 0.02,
          absTol = 1e-2,
          relTol = 1e-2,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
        filterSolveSeam = seam,
        observer = null,
      ),
    )
    assertNotNull(rhs1)
    assertNotNull(out1)
    assertNotNull(rhs2)
    assertNotNull(out2)
    assertTrue("Solve 2 input must be Solve 1 output", out1 === rhs2)
    assertNotSame("Solve 2 output must differ from Solve 1 input", rhs1, out2)
  }

  @Test
  fun estimator_E6_cancellationBeforeBetweenAndAfterFilterSolvesNeverCommits() {
    val sys = OdeSystem { _, y, out -> out[0] = -10.0 * y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = -10.0 }

    for (cancelPoint in listOf(0, 1, 2)) {
      var cancel = false
      var seenFilterCalls = 0
      val observer = object : StageObserver {
        override fun onBeforeEstimatorFilter(solveIndex: Int, lu: LuDecomposition) {
          seenFilterCalls++
          if (cancelPoint == 0 && solveIndex == 1) {
            // Cancelled right before solve 1 check occurs (via pre-commit flag).
            cancel = true
          }
        }
      }
      val seam = FilterSolveSeam { idx, lu, rhs, out ->
        if (cancelPoint == 1 && idx == 1) {
          cancel = true
          lu.solveInto(rhs, out)
        } else if (cancelPoint == 2 && idx == 2) {
          cancel = true
          lu.solveInto(rhs, out)
        } else {
          null
        }
      }
      val res = expectErr(
        ImplicitOdeSolver.solveInternal(
          system = sys,
          t0 = 0.0,
          y0 = doubleArrayOf(1.0),
          tEnd = 0.02,
          jacobian = jac,
          config = ImplicitOdeConfig(
            method = ImplicitMethod.TR_BDF2,
            initialStepSize = 0.02,
            absTol = 1e-2,
            relTol = 1e-2,
            jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
            isCancelled = { cancel },
          ),
          filterSolveSeam = seam,
          observer = observer,
        ),
      )
      assertTrue("Expected Cancelled for cancelPoint=$cancelPoint, got $res", res is ImplicitOdeFailure.Cancelled)
      val c = res as ImplicitOdeFailure.Cancelled
      assertEquals(0, c.stats.acceptedSteps)
      assertNull(c.stats.minAcceptedStepSize)
      assertNull(c.stats.maxAcceptedStepSize)
      assertNull(c.stats.lastStepSize)
      assertEquals("Unexpected filter solve entries for cancelPoint=$cancelPoint", expectedFilterEntries(cancelPoint), seenFilterCalls)
    }
  }

  private fun expectedFilterEntries(cancelPoint: Int): Int = when (cancelPoint) {
    0 -> 1 // cancelled before solve 1 executes
    1 -> 2 // solve 1 ran; cancelled before solve 2 executes
    else -> 2 // solves 1 and 2 ran; cancelled before commit
  }

  @Test
  fun estimator_E7_linearSolveBudgetEnforcedAtEitherFilterSolve() {
    val sys = OdeSystem { _, y, out -> out[0] = -10.0 * y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = -10.0 }

    // Discover baseline linear solves for a single TR-BDF2 step (including +2 filter solves).
    val full = expectOk(
      ImplicitOdeSolver.solve(
        sys, 0.0, doubleArrayOf(1.0), 0.02, jac,
        ImplicitOdeConfig(
          method = ImplicitMethod.TR_BDF2,
          initialStepSize = 0.02,
          absTol = 1e-2,
          relTol = 1e-2,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
      ),
    )
    val newtonSolves = full.stats.linearSolves - 2L

    for (cap in listOf(newtonSolves, newtonSolves + 1L)) {
      val err = expectErr(
        ImplicitOdeSolver.solve(
          sys, 0.0, doubleArrayOf(1.0), 0.02, jac,
          ImplicitOdeConfig(
            method = ImplicitMethod.TR_BDF2,
            initialStepSize = 0.02,
            absTol = 1e-2,
            relTol = 1e-2,
            maxLinearSolves = cap,
            jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
          ),
        ),
      )
      assertTrue("Expected LimitExceeded for cap=$cap, got $err", err is ImplicitOdeFailure.LimitExceeded)
      val le = err as ImplicitOdeFailure.LimitExceeded
      assertEquals("max_linear_solves", le.limitKind)
      assertEquals(cap, le.observed)
      assertEquals(cap, le.limit)
      assertEquals(0, le.stats.acceptedSteps)
    }
  }

  @Test
  fun estimator_E8_fixedStepNeverInvokesEstimatorAndDoubleFilterDampsUltraStiffStep() {
    val sys = OdeSystem { _, y, out -> out[0] = -10.0 * y[0] }
    val jac = OdeJacobian { _, _, out -> out[0] = -10.0 }
    var filterCalls = 0
    val observer = object : StageObserver {
      override fun onBeforeEstimatorFilter(solveIndex: Int, lu: LuDecomposition) {
        filterCalls++
      }
    }
    val fixed = expectOk(
      ImplicitOdeSolver.solveFixedInternal(
        system = sys,
        t0 = 0.0,
        y0 = doubleArrayOf(1.0),
        tEnd = 0.1,
        stepCount = 2,
        jacobian = jac,
        config = ImplicitOdeConfig(
          method = ImplicitMethod.TR_BDF2,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
        observer = observer,
      ),
    )
    assertEquals("solveFixed must never invoke estimator filter", 0, filterCalls)
    assertEquals(2, fixed.stats.acceptedSteps)

    // Ultra-stiff steady decay y' = -1e8*y, single step h=1.0: W^-2 e_raw = O(1/z) -> 0.
    val ultraSys = OdeSystem { _, y, out -> out[0] = -1e8 * y[0] }
    val ultraJac = OdeJacobian { _, _, out -> out[0] = -1e8 }
    val ultra = expectOk(
      ImplicitOdeSolver.solve(
        ultraSys, 0.0, doubleArrayOf(1.0), 1.0, ultraJac,
        ImplicitOdeConfig(
          method = ImplicitMethod.TR_BDF2,
          initialStepSize = 1.0,
          absTol = 1e-6,
          relTol = 1e-6,
          jacobian = JacobianConfig(strategy = JacobianStrategy.ANALYTIC),
        ),
      ),
    )
    assertEquals(1, ultra.stats.acceptedSteps)
    assertEquals(0, ultra.stats.rejectedErrorSteps)
    // Exact analytical check: for y' = z*y (z = -1e8, h = 1), y1 ≈ -1, e_raw ≈ (e1-e2)*z ≈ -4.714e7,
    // W = 1 - d*z ≈ 2.929e7, ẽ = e_raw / W² ≈ -5.495e-8, sc = 2e-6 -> errNorm ≈ 0.0274754652.
    val observed = ultra.stats.lastEstimatedErrorNorm!!
    assertTrue("Expected damped error norm << 1.0, got $observed", observed <= 0.05)
    assertEquals(0.027475465204779864, observed, 1e-9)
  }
}
