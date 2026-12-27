package com.example.physics.math

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sinh
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShootingBvpSolverTest {
  private fun <T> expectOk(result: ShootingResult<T>): T {
    assertTrue("Expected Ok, got $result", result is ShootingResult.Ok)
    return (result as ShootingResult.Ok).value
  }

  private fun expectErr(result: ShootingResult<*>): ShootingFailure {
    assertTrue("Expected Err, got $result", result is ShootingResult.Err)
    return (result as ShootingResult.Err).failure
  }

  @Test
  fun linearAnalyticalBvp_dirichletForwardBackwardRefinementAndIntervalLogScale() {
    // 1. Forward interval: y'' + y = 0, y(0) = 0, y(pi/2) = 1 -> y(x) = sin(x), y'(0) = 1
    val problemFwd = ScalarBvpProblem(
      ode = { _, y, _ -> -y },
      xStart = 0.0,
      xEnd = PI / 2.0,
      leftBoundary = BvpBoundaryCondition.Dirichlet(0.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(1.0),
    )
    val solFwd = expectOk(
      ShootingBvpSolver.solve(
        problem = problemFwd,
        start = ShootingStart.Bracket(0.0, 2.0),
      ),
    )
    assertEquals(ShootingBackendKind.ADAPTIVE_DP54, solFwd.diagnostics.backend)
    assertEquals(ShootingParameterization.SOLVE_FOR_DERIVATIVE, solFwd.diagnostics.parameterization)
    assertEquals(ShootingTerminationReason.CONVERGED_RESIDUAL, solFwd.diagnostics.terminationReason)
    assertEquals(ResidualRefinementStatus.NOT_REQUESTED, solFwd.diagnostics.refinementCheck.status)
    assertEquals(solFwd.diagnostics.totalShots, solFwd.diagnostics.shotHistory.size)
    assertEquals(1.0, solFwd.candidate.parameter, 1e-7)
    assertTrue(abs(solFwd.candidate.residual) <= solFwd.candidate.effectiveTolerance!!)
    assertEquals(0.0, solFwd.candidate.endState[1], 1e-7)
    assertNotNull(solFwd.diagnostics.terminalToleranceScaleRatio)
    val midEval = solFwd.candidate.denseOutput!!.evaluate(PI / 4.0)
    assertTrue(midEval is AnalysisResult.Ok)
    val midState = (midEval as AnalysisResult.Ok).value
    assertEquals(sin(PI / 4.0), midState[0], 1e-7)
    assertEquals(cos(PI / 4.0), midState[1], 1e-7)

    // 2. Optional refinement check adds exactly 1 shot and does not alter primary parameter
    val solRef = expectOk(
      ShootingBvpSolver.solve(
        problem = problemFwd,
        start = ShootingStart.Bracket(0.0, 2.0),
        config = ShootingBvpConfig(verifyResidualRefinement = true, refinementToleranceFactor = 0.1),
      ),
    )
    assertEquals(ShootingTerminationReason.CONVERGED_RESIDUAL_WITH_REFINEMENT, solRef.diagnostics.terminationReason)
    assertEquals(ResidualRefinementStatus.PASSED, solRef.diagnostics.refinementCheck.status)
    assertEquals(solFwd.diagnostics.totalShots + 1, solRef.diagnostics.totalShots)
    assertEquals(solFwd.diagnostics.totalShots + 1, solRef.diagnostics.shotHistory.size)
    assertEquals(solFwd.candidate.parameter, solRef.candidate.parameter, 0.0)
    assertEquals(ShootingShotKind.REFINEMENT_CHECK, solRef.diagnostics.shotHistory.last().kind)
    assertEquals(solFwd.diagnostics.sensitivity.secantDerivative, solRef.diagnostics.sensitivity.secantDerivative)

    // 3. Backward interval: y'' + y = 0, y(pi/2) = 1, y(0) = 0 -> y'(pi/2) = 0
    val problemBwd = ScalarBvpProblem(
      ode = { _, y, _ -> -y },
      xStart = PI / 2.0,
      xEnd = 0.0,
      leftBoundary = BvpBoundaryCondition.Dirichlet(1.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(0.0),
    )
    val solBwd = expectOk(
      ShootingBvpSolver.solve(
        problem = problemBwd,
        start = ShootingStart.Guess(0.5),
      ),
    )
    assertEquals(0.0, solBwd.candidate.parameter, 1e-7)
    assertEquals(1.0, solBwd.candidate.endState[1], 1e-7)
    assertEquals(solBwd.diagnostics.totalShots, solBwd.diagnostics.shotHistory.size)

    // 4. R6 exponent-normalized ln(L) on extreme finite and adjacent subnormal endpoints
    val lnMaxSpan = ShootingBvpSolver.computeLnIntervalLength(-Double.MAX_VALUE, Double.MAX_VALUE)
    assertTrue(lnMaxSpan.isFinite())
    assertEquals(ln(Double.MAX_VALUE) + ln(2.0), lnMaxSpan, 1e-12)

    val lnSubnormal = ShootingBvpSolver.computeLnIntervalLength(Double.MIN_VALUE, 2.0 * Double.MIN_VALUE)
    assertTrue(lnSubnormal.isFinite())
    assertEquals(-1074.0 * ln(2.0), lnSubnormal, 1e-11)

    val lnBoundary = ShootingBvpSolver.computeLnIntervalLength(
      Math.nextDown(MathTolerances.MIN_NORMAL_DOUBLE),
      MathTolerances.MIN_NORMAL_DOUBLE,
    )
    assertTrue(lnBoundary.isFinite())
    assertEquals(-1074.0 * ln(2.0), lnBoundary, 1e-11)

    val lnNormalAdj = ShootingBvpSolver.computeLnIntervalLength(1.0, Math.nextUp(1.0))
    assertTrue(lnNormalAdj.isFinite())
    assertEquals(-52.0 * ln(2.0), lnNormalAdj, 1e-12)
  }

  @Test
  fun nonlinearAnalyticalBvp_bracketingSensitivityAndRescalingInvariance() {
    // y'' = 2 y^3, y(1) = 1, y(2) = 0.5 -> exact y(x) = 1/x, y'(1) = -1
    val baseProblem = ScalarBvpProblem(
      ode = { _, y, _ -> 2.0 * y * y * y },
      xStart = 1.0,
      xEnd = 2.0,
      leftBoundary = BvpBoundaryCondition.Dirichlet(1.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(0.5),
    )
    val baseSol = expectOk(
      ShootingBvpSolver.solve(
        problem = baseProblem,
        start = ShootingStart.Bracket(-2.0, 0.0),
      ),
    )
    assertEquals(-1.0, baseSol.candidate.parameter, 1e-6)
    val mid = (baseSol.candidate.denseOutput!!.evaluate(1.5) as AnalysisResult.Ok).value
    assertEquals(1.0 / 1.5, mid[0], 1e-6)
    assertNotNull(baseSol.diagnostics.activeBracket)
    assertEquals(SensitivityStatus.AVAILABLE, baseSol.diagnostics.sensitivity.status)
    assertTrue(baseSol.diagnostics.warnings.none { it == ShootingWarning.HIGH_NORMALIZED_SENSITIVITY })

    // Rescale right BC by c = 1e7: raw derivative scales by 1e7 (LARGE_RAW_DERIVATIVE),
    // while dimensionless kappa_rel stays invariant (no HIGH_NORMALIZED_SENSITIVITY).
    val scale = 1e7
    val scaledProblem = baseProblem.copy(
      rightBoundary = BvpBoundaryCondition.Robin(alpha = scale, beta = 0.0, rhs = 0.5 * scale),
    )
    val scaledSol = expectOk(
      ShootingBvpSolver.solve(
        problem = scaledProblem,
        start = ShootingStart.Bracket(-2.0, 0.0),
        config = ShootingBvpConfig(residualAbsTol = 1e-7 * scale, residualRelTol = 1e-6),
      ),
    )
    assertTrue(scaledSol.diagnostics.warnings.contains(ShootingWarning.LARGE_RAW_DERIVATIVE))
    assertFalse(scaledSol.diagnostics.warnings.contains(ShootingWarning.HIGH_NORMALIZED_SENSITIVITY))
    val baseK = (baseSol.diagnostics.sensitivity.normalizedSensitivity as RatioValue.Defined).value
    val scaledK = (scaledSol.diagnostics.sensitivity.normalizedSensitivity as RatioValue.Defined).value
    assertEquals(baseK, scaledK, 1e-3 * baseK)

    // Genuinely ill-conditioned shooting: y'' = 400 y, y(0) = 1, y(1) = 1
    // Exact slope s = -20 * tanh(10) ~ -20, |dR/ds| = sinh(20)/20 ~ 1.21e7, kappa_rel ~ 1.21e8.
    val steepProblem = ScalarBvpProblem(
      ode = { _, y, _ -> 400.0 * y },
      xStart = 0.0,
      xEnd = 1.0,
      leftBoundary = BvpBoundaryCondition.Dirichlet(1.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(1.0),
    )
    val steepSol = expectOk(
      ShootingBvpSolver.solve(
        problem = steepProblem,
        start = ShootingStart.Bracket(-20.001, -19.999),
        backend = ShootingIvpBackend.AdaptiveDp54(
          AdaptiveOdeConfig(absTol = 1e-11, relTol = 1e-10, recordTrajectory = false),
        ),
        config = ShootingBvpConfig(residualAbsTol = 1e-4, residualRelTol = 1e-4),
      ),
    )
    assertTrue(steepSol.diagnostics.warnings.contains(ShootingWarning.HIGH_NORMALIZED_SENSITIVITY))

    // Pure log-domain terminal scale diagnostic must not overflow on 1e300-scale terms.
    val hugeEta = ShootingBvpSolver.computeTerminalScaleRatio(
      rightBc = BvpBoundaryCondition.Robin(alpha = 1e300, beta = 0.0, rhs = 1e300),
      yB = 1e20,
      yPrimeB = 0.0,
      absTolY = 1e-10,
      absTolYPrime = 1e-10,
      relTol = 1e-8,
      tolEff = 1e295,
    )
    assertTrue(hugeEta is RatioValue.Defined)
    assertEquals(1e17, (hugeEta as RatioValue.Defined).value, 1e10)
  }

  @Test
  fun mixedBoundaryConditions_neumannRobinAndDimensionlessPivotFallback() {
    // Case A: y'' - y = 0, exact y(x) = cosh(x)
    // Left pure Neumann y'(0) = 0 -> SOLVE_FOR_VALUE (s = y(0) = 1.0)
    // Right Robin y(1) + y'(1) = cosh(1) + sinh(1)
    val neumannProblem = ScalarBvpProblem(
      ode = { _, y, _ -> y },
      xStart = 0.0,
      xEnd = 1.0,
      leftBoundary = BvpBoundaryCondition.Neumann(0.0),
      rightBoundary = BvpBoundaryCondition.Robin(alpha = 1.0, beta = 1.0, rhs = cosh(1.0) + sinh(1.0)),
    )
    val neumannSol = expectOk(
      ShootingBvpSolver.solve(
        problem = neumannProblem,
        start = ShootingStart.Guess(0.5),
      ),
    )
    assertEquals(ShootingParameterization.SOLVE_FOR_VALUE, neumannSol.diagnostics.parameterization)
    assertEquals(1.0, neumannSol.candidate.parameter, 1e-7)
    assertEquals(cosh(1.0), neumannSol.candidate.endState[0], 1e-7)

    // Case B: Left dominant-alpha Robin 2 y(0) + y'(0) = 2 on [0, 1] -> SOLVE_FOR_DERIVATIVE (s = y'(0) = 0.0)
    val robinProblem = ScalarBvpProblem(
      ode = { _, y, _ -> y },
      xStart = 0.0,
      xEnd = 1.0,
      leftBoundary = BvpBoundaryCondition.Robin(alpha = 2.0, beta = 1.0, rhs = 2.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(cosh(1.0)),
    )
    val robinSol = expectOk(
      ShootingBvpSolver.solve(
        problem = robinProblem,
        start = ShootingStart.Bracket(-1.0, 1.0),
      ),
    )
    assertEquals(ShootingParameterization.SOLVE_FOR_DERIVATIVE, robinSol.diagnostics.parameterization)
    assertEquals(0.0, robinSol.candidate.parameter, 1e-7)

    // Dimensionless pivot check: |alpha_a| = 0.5 < |beta_a| = 1.0, yet on [0, 10]
    // |alpha_a| * L = 5.0 >= 1.0 -> must choose SOLVE_FOR_DERIVATIVE.
    val longPivot = ShootingBvpSolver.selectParameterization(
      xStart = 0.0,
      xEnd = 10.0,
      leftBc = BvpBoundaryCondition.Robin(alpha = 0.5, beta = 1.0, rhs = 1.0),
    )
    assertEquals(ShootingParameterization.SOLVE_FOR_DERIVATIVE, longPivot)

    // Divided-form left-BC initialization fallback when direct beta_a * s overflows.
    val hugeInit = ShootingBvpSolver.buildInitialState(
      xStart = 0.0,
      leftBc = BvpBoundaryCondition.Robin(alpha = 1e300, beta = 1e300, rhs = 1e300),
      parameterization = ShootingParameterization.SOLVE_FOR_DERIVATIVE,
      parameter = 1e20,
    )
    assertNotNull(hugeInit)
    assertEquals(1.0 - 1e20, hugeInit!![0], 1e8)
  }

  @Test
  fun resonanceAndZeroSensitivity_inconsistentFailsAndConsistentConverges() {
    val piSq = PI * PI

    // 1. Exact zero-sensitivity: y'' = 0, y'(0) = 0, y'(1) = 1 -> R(s) = -1 identically for all s = y(0).
    val exactZeroSens = ScalarBvpProblem(
      ode = { _, _, _ -> 0.0 },
      xStart = 0.0,
      xEnd = 1.0,
      leftBoundary = BvpBoundaryCondition.Neumann(0.0),
      rightBoundary = BvpBoundaryCondition.Neumann(1.0),
    )
    val zeroErr = expectErr(
      ShootingBvpSolver.solve(
        problem = exactZeroSens,
        start = ShootingStart.Guess(0.5),
      ),
    )
    assertTrue("Expected ZeroSensitivity, got $zeroErr", zeroErr is ShootingFailure.ZeroSensitivity)
    val z = zeroErr as ShootingFailure.ZeroSensitivity
    assertEquals(SensitivityStatus.ZERO_RESIDUAL_DIFFERENCE, z.diagnostics.sensitivity.status)
    assertEquals(RatioValue.Defined(0.0), z.diagnostics.sensitivity.secantDerivative)
    assertEquals(RatioValue.Defined(0.0), z.diagnostics.sensitivity.normalizedSensitivity)
    assertEquals(
      RatioValue.Undefined(UndefinedRatioReason.ZERO_DENOMINATOR),
      z.diagnostics.sensitivity.estimatedParameterShiftAtTol,
    )
    assertTrue(z.diagnostics.warnings.contains(ShootingWarning.NEAR_ZERO_SENSITIVITY))
    assertEquals(z.diagnostics.totalShots, z.diagnostics.shotHistory.size)

    // 2. Bounded inconsistent resonant problem: y'' + pi^2 y = 0, y(0) = 0, y(1) = 1.
    // Finite bounds prevent unbounded secant extrapolation to |s| ~ 5e9 where DP54 phase noise matches y(1)=1.
    val inconsistent = ScalarBvpProblem(
      ode = { _, y, _ -> -piSq * y },
      xStart = 0.0,
      xEnd = 1.0,
      leftBoundary = BvpBoundaryCondition.Dirichlet(0.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(1.0),
    )
    val err = expectErr(
      ShootingBvpSolver.solve(
        problem = inconsistent,
        start = ShootingStart.Guess(0.5),
        config = ShootingBvpConfig(
          parameterLowerBound = -10.0,
          parameterUpperBound = 10.0,
          maxIterations = 12,
          maxShots = 20,
        ),
      ),
    )
    assertTrue(
      "Expected ParameterBoundsExhausted, ZeroSensitivity, UnrepresentableStep, or LimitExceeded, got $err",
      err is ShootingFailure.ParameterBoundsExhausted ||
        err is ShootingFailure.ZeroSensitivity ||
        err is ShootingFailure.UnrepresentableStep ||
        err is ShootingFailure.LimitExceeded,
    )
    val diag = when (err) {
      is ShootingFailure.ParameterBoundsExhausted -> err.diagnostics
      is ShootingFailure.ZeroSensitivity -> err.diagnostics
      is ShootingFailure.UnrepresentableStep -> err.diagnostics
      is ShootingFailure.LimitExceeded -> err.diagnostics
      else -> error("Unexpected failure: $err")
    }
    val resSens = diag.sensitivity.normalizedSensitivity
    assertTrue("Expected finite Defined normalizedSensitivity, got $resSens", resSens is RatioValue.Defined)
    assertTrue(
      "Expected tiny resonant sensitivity (< 1e-5), got $resSens",
      (resSens as RatioValue.Defined).value < 1e-5,
    )
    assertEquals(diag.totalShots, diag.shotHistory.size)

    // 3. Consistent resonant problem: y'' + pi^2 y = 0, y(0) = 0, y(1) = 0 starting at exact solution s = 0.0
    val consistent = inconsistent.copy(rightBoundary = BvpBoundaryCondition.Dirichlet(0.0))
    val ok = expectOk(
      ShootingBvpSolver.solve(
        problem = consistent,
        start = ShootingStart.Guess(0.0),
      ),
    )
    assertEquals(1, ok.diagnostics.totalShots)
    assertEquals(SensitivityStatus.INSUFFICIENT_SHOTS, ok.diagnostics.sensitivity.status)
    assertNull(ok.diagnostics.sensitivity.secantDerivative)
    assertTrue(abs(ok.candidate.residual) <= ok.candidate.effectiveTolerance!!)
  }

  @Test
  fun invalidInputsAndFailedIvpRecovery_preservesBracketAndDropsTrajectory() {
    val base = ScalarBvpProblem(
      ode = { _, y, _ -> -y },
      xStart = 0.0,
      xEnd = 1.0,
      leftBoundary = BvpBoundaryCondition.Dirichlet(0.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(sin(1.0)),
    )

    // Non-throwing input validation matrix
    val invalidCases = listOf(
      Triple(base.copy(leftBoundary = BvpBoundaryCondition.Robin(0.0, 0.0, 1.0)), ShootingStart.Guess(0.0), ShootingInvalidInputKind.DEGENERATE_LEFT_BOUNDARY),
      Triple(base.copy(rightBoundary = BvpBoundaryCondition.Robin(0.0, 0.0, 1.0)), ShootingStart.Guess(0.0), ShootingInvalidInputKind.DEGENERATE_RIGHT_BOUNDARY),
      Triple(base.copy(leftBoundary = BvpBoundaryCondition.Robin(Double.NaN, 1.0, 0.0)), ShootingStart.Guess(0.0), ShootingInvalidInputKind.NON_FINITE_BOUNDARY_COEFFICIENT),
      Triple(base.copy(xEnd = 0.0), ShootingStart.Guess(0.0), ShootingInvalidInputKind.ZERO_INTERVAL_SPAN),
      Triple(base, ShootingStart.Bracket(2.0, 1.0), ShootingInvalidInputKind.INVALID_BRACKET),
    )
    for ((p, s, expectedReason) in invalidCases) {
      val f = expectErr(ShootingBvpSolver.solve(p, s))
      assertTrue("Expected InvalidInput for $expectedReason, got $f", f is ShootingFailure.InvalidInput)
      assertEquals(expectedReason, (f as ShootingFailure.InvalidInput).reason)
    }
    val badBounds = expectErr(
      ShootingBvpSolver.solve(base, ShootingStart.Guess(0.0), config = ShootingBvpConfig(parameterLowerBound = 5.0, parameterUpperBound = 5.0)),
    )
    assertEquals(ShootingInvalidInputKind.INVALID_PARAMETER_BOUNDS, (badBounds as ShootingFailure.InvalidInput).reason)
    val badTol = expectErr(
      ShootingBvpSolver.solve(base, ShootingStart.Guess(0.0), config = ShootingBvpConfig(residualAbsTol = 0.0, residualRelTol = 0.0)),
    )
    assertEquals(ShootingInvalidInputKind.INVALID_TOLERANCE, (badTol as ShootingFailure.InvalidInput).reason)

    // Failed initial bracket endpoint
    val failLow = ScalarBvpProblem(
      ode = { x, _, yPrime -> if (x == 0.0 && yPrime <= 0.0) Double.NaN else 0.0 },
      xStart = 0.0,
      xEnd = 1.0,
      leftBoundary = BvpBoundaryCondition.Dirichlet(0.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(1.0),
    )
    val fLow = expectErr(ShootingBvpSolver.solve(failLow, ShootingStart.Bracket(-1.0, 2.0)))
    assertTrue(fLow is ShootingFailure.InitialEndpointFailed)
    assertEquals(InitialEndpointRole.BRACKET_LOW, (fLow as ShootingFailure.InitialEndpointFailed).endpointRole)
    assertNull(fLow.bestCandidate)
    assertEquals(1, fLow.diagnostics.totalShots)
    assertEquals(fLow.diagnostics.totalShots, fLow.diagnostics.shotHistory.size)

    // Unrecoverable interior band with valid bracket [0.0, 2.0]: failed shots never enter bracket.
    val unrecProblem = ScalarBvpProblem(
      ode = { x, _, yPrime ->
        if (x == 0.0 && yPrime in 0.01..1.99) Double.NaN else 0.0
      },
      xStart = 0.0,
      xEnd = 1.0,
      leftBoundary = BvpBoundaryCondition.Dirichlet(0.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(1.0),
    )
    val unrecErr = expectErr(
      ShootingBvpSolver.solve(
        problem = unrecProblem,
        start = ShootingStart.Bracket(0.0, 2.0),
        config = ShootingBvpConfig(maxRecoveryHalvings = 3, retainBestTrajectory = false),
      ),
    )
    assertTrue("Expected ShotRecoveryExhausted, got $unrecErr", unrecErr is ShootingFailure.ShotRecoveryExhausted)
    val exhausted = unrecErr as ShootingFailure.ShotRecoveryExhausted
    assertNull(exhausted.bestCandidate.trajectory)
    assertNull(exhausted.bestCandidate.denseOutput)
    assertNotNull(exhausted.bestCandidate.endState)
    assertNotNull(exhausted.diagnostics.activeBracket)
    assertTrue(exhausted.diagnostics.recoveryShots > 0)
    assertEquals(exhausted.diagnostics.totalShots, exhausted.diagnostics.shotHistory.size)
    // Failed shots never enter the bracket endpoints.
    val brk = exhausted.diagnostics.activeBracket!!
    assertEquals(0.0, brk.low.parameter, 0.0)
    assertEquals(2.0, brk.high.parameter, 0.0)

    // Also verify a recoverable interior failure using a nonlinear blowup curve where the first
    // secant misses into the NaN band and recovery halving reaches a valid point and converges.
    val recoverable = ScalarBvpProblem(
      ode = { x, _, yPrime ->
        if (x == 0.0 && yPrime in 1.2..2.2) Double.NaN else 0.0
      },
      xStart = 0.0,
      xEnd = 1.0,
      leftBoundary = BvpBoundaryCondition.Dirichlet(0.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(1.0),
    )
    val recStart = ShootingStart.Guess(initialParameter = 0.0, initialStep = 2.0)
    val recSol = expectOk(
      ShootingBvpSolver.solve(
        problem = recoverable,
        start = recStart,
        config = ShootingBvpConfig(maxRecoveryHalvings = 6),
      ),
    )
    assertEquals(1.0, recSol.candidate.parameter, 1e-7)
    assertTrue(recSol.diagnostics.recoveryShots > 0)
    assertTrue(recSol.diagnostics.failedShots > 0)
    assertEquals(recSol.diagnostics.totalShots, recSol.diagnostics.shotHistory.size)
  }

  @Test
  fun implicitBackendAndCancellation_convergesAndCancelsCleanly() {
    // y'' = 25 y, y(0) = 1, y(1) = 1 -> exact y'(0) = -5 * tanh(2.5)
    val problem = ScalarBvpProblem(
      ode = { _, y, _ -> 25.0 * y },
      xStart = 0.0,
      xEnd = 1.0,
      leftBoundary = BvpBoundaryCondition.Dirichlet(1.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(1.0),
    )
    val exactSlope = -5.0 * (sinh(2.5) / cosh(2.5))
    val sol = expectOk(
      ShootingBvpSolver.solve(
        problem = problem,
        start = ShootingStart.Bracket(-6.0, -4.0),
        backend = ShootingIvpBackend.Implicit(),
      ),
    )
    assertEquals(ShootingBackendKind.IMPLICIT, sol.diagnostics.backend)
    assertNotNull(sol.candidate.implicitStats)
    assertNull(sol.candidate.denseOutput)
    assertEquals(exactSlope, sol.candidate.parameter, 1e-5)
    assertEquals(sol.diagnostics.totalShots, sol.diagnostics.shotHistory.size)

    // Cancellation after 1st shot preserves bestCandidate and stops cleanly
    var evalCount = 0
    val cancelProblem = ScalarBvpProblem(
      ode = { x, y, _ ->
        if (x == 0.0) evalCount++
        25.0 * y
      },
      xStart = 0.0,
      xEnd = 1.0,
      leftBoundary = BvpBoundaryCondition.Dirichlet(1.0),
      rightBoundary = BvpBoundaryCondition.Dirichlet(1.0),
    )
    val cancelled = expectErr(
      ShootingBvpSolver.solve(
        problem = cancelProblem,
        start = ShootingStart.Bracket(-6.0, -4.0),
        backend = ShootingIvpBackend.Implicit(),
        config = ShootingBvpConfig(isCancelled = { evalCount >= 1 }),
      ),
    )
    assertTrue("Expected Cancelled, got $cancelled", cancelled is ShootingFailure.Cancelled)
    val c = cancelled as ShootingFailure.Cancelled
    assertEquals(c.diagnostics.totalShots, c.diagnostics.shotHistory.size)
    assertTrue("Expected shot count <= 2 on cancellation, got ${c.diagnostics.totalShots}", c.diagnostics.totalShots <= 2)
  }
}
