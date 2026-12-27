package com.example.physics.math

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OdeJacobianBuilderTest {
  private fun nonlinearSystem(): OdeSystem = OdeSystem { _, y, out ->
    out[0] = y[0] * y[0] + sin(y[1])
    out[1] = y[0] * y[1] - cos(y[0])
  }

  private fun nonlinearJacobian(): OdeJacobian = OdeJacobian { _, y, out ->
    out[0] = 2.0 * y[0]
    out[1] = cos(y[1])
    out[2] = y[1] + sin(y[0])
    out[3] = y[0]
  }

  private fun buildHelper(
    system: OdeSystem,
    jacobian: OdeJacobian?,
    t: Double,
    y: DoubleArray,
    jacConfig: JacobianConfig,
    precomputedBase: DoubleArray? = null,
    maxRhs: Long = 1_000L,
    maxJac: Long = 100L,
    isCancelled: (() -> Boolean)? = null,
    counters: ImplicitRunCounters = ImplicitRunCounters(),
  ): JacobianBuildResult {
    val n = y.size
    return OdeJacobianBuilder.buildJacobian(
      system = system,
      jacobian = jacobian,
      t = t,
      y = y,
      jacConfig = jacConfig,
      maxRhsEvaluations = maxRhs,
      maxJacobianEvaluations = maxJac,
      isCancelled = isCancelled,
      counters = counters,
      callbackIn = DoubleArray(n),
      callbackOut = DoubleArray(n),
      jacScratch = DoubleArray(n * n),
      precomputedBaseRhs = precomputedBase,
    )
  }

  @Test
  fun analyticForwardAndCentralJacobiansAgree() {
    val sys = nonlinearSystem()
    val jac = nonlinearJacobian()
    val y = doubleArrayOf(1.3, -0.7)

    val countersA = ImplicitRunCounters()
    val resA = buildHelper(sys, jac, 0.5, y, JacobianConfig(strategy = JacobianStrategy.ANALYTIC), counters = countersA)
    assertTrue("Expected Ok, got $resA", resA is JacobianBuildResult.Ok)
    val matA = (resA as JacobianBuildResult.Ok).matrix
    assertEquals(1L, countersA.jacobianEvaluations)
    assertEquals(0L, countersA.rhsEvaluations)

    val base = DoubleArray(2)
    sys.evaluate(0.5, y.copyOf(), base)
    val countersF = ImplicitRunCounters()
    val resF = buildHelper(
      sys,
      null,
      0.5,
      y,
      JacobianConfig(strategy = JacobianStrategy.FINITE_DIFFERENCE_FORWARD),
      precomputedBase = base,
      counters = countersF,
    )
    assertTrue("Expected Ok, got $resF", resF is JacobianBuildResult.Ok)
    val matF = (resF as JacobianBuildResult.Ok).matrix
    assertEquals(1L, countersF.jacobianEvaluations)
    assertEquals(2L, countersF.rhsEvaluations) // precomputed base reused

    val countersC = ImplicitRunCounters()
    val resC = buildHelper(
      sys,
      null,
      0.5,
      y,
      JacobianConfig(strategy = JacobianStrategy.FINITE_DIFFERENCE_CENTRAL),
      counters = countersC,
    )
    assertTrue("Expected Ok, got $resC", resC is JacobianBuildResult.Ok)
    val matC = (resC as JacobianBuildResult.Ok).matrix
    assertEquals(1L, countersC.jacobianEvaluations)
    assertEquals(4L, countersC.rhsEvaluations) // 2n evaluations

    for (r in 0 until 2) {
      for (c in 0 until 2) {
        assertEquals(matA.getUnchecked(r, c), matF.getUnchecked(r, c), 1e-6)
        assertEquals(matA.getUnchecked(r, c), matC.getUnchecked(r, c), 1e-9)
      }
    }
  }

  @Test
  fun forwardFdPerturbationUnderflowReturnsUnrepresentable() {
    val sys = OdeSystem { _, y, out -> out[0] = y[0] }
    val res = buildHelper(
      sys,
      null,
      0.0,
      doubleArrayOf(1e20),
      JacobianConfig(
        strategy = JacobianStrategy.FINITE_DIFFERENCE_FORWARD,
        finiteDifferenceFactor = 1e-20,
      ),
    )
    assertTrue("Expected Unrepresentable, got $res", res is JacobianBuildResult.Unrepresentable)
    val u = res as JacobianBuildResult.Unrepresentable
    assertEquals(UnrepresentableKind.UNDERFLOW_TO_ZERO, u.kind)
    assertEquals("jacobian_fd_step", u.stage)
  }

  @Test
  fun forwardFdQuotientOverflowReturnsUnrepresentable() {
    // Distinct finite probes whose difference overflows when divided by a tiny effH.
    val sys = OdeSystem { _, y, out ->
      out[0] = if (y[0] > 0.0) 1e300 else -1e300
    }
    val res = buildHelper(
      sys,
      null,
      0.0,
      doubleArrayOf(0.0),
      JacobianConfig(
        strategy = JacobianStrategy.FINITE_DIFFERENCE_FORWARD,
        typicalScale = 1.0,
        finiteDifferenceFactor = 1e-20,
      ),
      precomputedBase = doubleArrayOf(-1e300),
    )
    assertTrue("Expected Unrepresentable, got $res", res is JacobianBuildResult.Unrepresentable)
    val u = res as JacobianBuildResult.Unrepresentable
    assertEquals(UnrepresentableKind.OVERFLOW, u.kind)
    assertEquals("jacobian_fd_quotient", u.stage)
  }

  @Test
  fun analyticNonFiniteJacobianFailsWithExactStage() {
    val sys = OdeSystem { _, y, out -> out[0] = y[0] }
    val badJac = OdeJacobian { _, _, out -> out[0] = Double.NaN }
    val res = buildHelper(sys, badJac, 0.25, doubleArrayOf(1.0), JacobianConfig(strategy = JacobianStrategy.ANALYTIC))
    assertTrue("Expected NonFinite, got $res", res is JacobianBuildResult.NonFinite)
    val nf = res as JacobianBuildResult.NonFinite
    assertEquals("analytic_jacobian", nf.stage)
    assertEquals(0.25, nf.t, 0.0)
  }

  @Test
  fun forwardFdFlipsSignOnceOnDomainBoundaryThenFailsIfBothNonFinite() {
    // Defined only for y <= 0.0: +delta produces NaN, flipped -delta succeeds.
    val oneSided = OdeSystem { _, y, out ->
      out[0] = if (y[0] > 0.0) Double.NaN else 3.0 * y[0]
    }
    val okFlip = buildHelper(
      oneSided,
      null,
      0.0,
      doubleArrayOf(0.0),
      JacobianConfig(strategy = JacobianStrategy.FINITE_DIFFERENCE_FORWARD),
      precomputedBase = doubleArrayOf(0.0),
    )
    assertTrue("Expected sign-flip recovery, got $okFlip", okFlip is JacobianBuildResult.Ok)
    assertEquals(3.0, (okFlip as JacobianBuildResult.Ok).matrix.getUnchecked(0, 0), 1e-6)

    // Both directions non-finite -> NonFinite("fd_jacobian_probe").
    val bothBad = OdeSystem { _, _, out -> out[0] = Double.POSITIVE_INFINITY }
    val failRes = buildHelper(
      bothBad,
      null,
      0.0,
      doubleArrayOf(1.0),
      JacobianConfig(strategy = JacobianStrategy.FINITE_DIFFERENCE_FORWARD),
      precomputedBase = doubleArrayOf(1.0),
    )
    assertTrue("Expected NonFinite, got $failRes", failRes is JacobianBuildResult.NonFinite)
    assertEquals("fd_jacobian_probe", (failRes as JacobianBuildResult.NonFinite).stage)
  }

  @Test
  fun assembleIterationMatrixDetectsProductOverflow() {
    val hugeJ = DenseMatrix.fromRowMajor(1, 1, doubleArrayOf(1e308))
    assertTrue(hugeJ is LinearAlgebraResult.Ok)
    val res = OdeJacobianBuilder.assembleIterationMatrix((hugeJ as LinearAlgebraResult.Ok).value, 10.0)
    assertTrue("Expected Overflow, got $res", res is IterationMatrixResult.Overflow)
    assertEquals("assemble_w_product", (res as IterationMatrixResult.Overflow).stage)

    val okRes = OdeJacobianBuilder.assembleIterationMatrix(hugeJ.value, 0.5)
    assertTrue("Expected Ok, got $okRes", okRes is IterationMatrixResult.Ok)
    val w = (okRes as IterationMatrixResult.Ok).matrix
    assertTrue(abs(w.getUnchecked(0, 0) - (1.0 - 5e307)) < 1e293)
  }

  @Test
  fun callbackIsolationAndFdCancellationAndBudgets() {
    val yOrig = doubleArrayOf(2.0, -3.0)
    val maliciousJac = OdeJacobian { _, state, out ->
      out[0] = state[0]
      out[1] = 0.0
      out[2] = 0.0
      out[3] = state[1]
      state[0] = 999.0
      state[1] = -999.0
    }
    val sys = OdeSystem { _, y, out ->
      out[0] = y[0]
      out[1] = y[1]
    }
    val res = buildHelper(sys, maliciousJac, 0.0, yOrig, JacobianConfig(strategy = JacobianStrategy.ANALYTIC))
    assertTrue(res is JacobianBuildResult.Ok)
    assertEquals(2.0, yOrig[0], 0.0)
    assertEquals(-3.0, yOrig[1], 0.0)

    // Cancel inside FD loop before column 2.
    var calls = 0
    val cancelCounters = ImplicitRunCounters()
    val cancelRes = buildHelper(
      sys,
      null,
      0.0,
      yOrig,
      JacobianConfig(strategy = JacobianStrategy.FINITE_DIFFERENCE_FORWARD),
      precomputedBase = doubleArrayOf(2.0, -3.0),
      isCancelled = { calls++ >= 1 },
      counters = cancelCounters,
    )
    assertTrue("Expected Cancelled, got $cancelRes", cancelRes is JacobianBuildResult.Cancelled)

    // Strict RHS budget inside FD loop.
    val budCounters = ImplicitRunCounters()
    val budRes = buildHelper(
      sys,
      null,
      0.0,
      yOrig,
      JacobianConfig(strategy = JacobianStrategy.FINITE_DIFFERENCE_FORWARD),
      precomputedBase = doubleArrayOf(2.0, -3.0),
      maxRhs = 1L,
      counters = budCounters,
    )
    assertTrue("Expected BudgetExceeded, got $budRes", budRes is JacobianBuildResult.BudgetExceeded)
    assertEquals(1L, budCounters.rhsEvaluations)
  }
}
