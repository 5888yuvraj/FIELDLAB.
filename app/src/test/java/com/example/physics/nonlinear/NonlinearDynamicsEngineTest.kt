package com.example.physics.nonlinear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

class NonlinearDynamicsEngineTest {

  @Test
  fun fixedPointsAnd2DStabilityClassificationHold() {
    // Harmonic oscillator (0,0) -> center; saddle (x'=x, y'=-y) -> saddle; damped pendulum -> stable spiral
    val center = DynamicalSystem { _, s -> doubleArrayOf(s[1], -s[0]) }
    val cRes = NonlinearDynamicsEngine.classifyFixedPoint2D(center, doubleArrayOf(0.0, 0.0)).getOrThrow()
    assertEquals(FixedPointType.CENTER_OR_MARGINAL, cRes.type)
    assertEquals(0.0, cRes.trace, 1e-10)
    assertEquals(1.0, cRes.determinant, 1e-10)

    val saddle = DynamicalSystem { _, s -> doubleArrayOf(s[0], -s[1]) }
    val sRes = NonlinearDynamicsEngine.classifyFixedPoint2D(saddle, doubleArrayOf(0.0, 0.0)).getOrThrow()
    assertEquals(FixedPointType.SADDLE, sRes.type)
    assertTrue(sRes.determinant < 0.0)

    val damped = DynamicalSystem { _, s -> doubleArrayOf(s[1], -0.4 * s[1] - s[0]) }
    val dRes = NonlinearDynamicsEngine.classifyFixedPoint2D(damped, doubleArrayOf(0.0, 0.0)).getOrThrow()
    assertEquals(FixedPointType.STABLE_SPIRAL, dRes.type)

    // Newton finds nontrivial Lorenz fixed point (+sqrt(β(ρ-1)), +sqrt(β(ρ-1)), ρ-1)
    val lorenz = NonlinearDynamicsEngine.lorenzSystem(10.0, 28.0, 8.0 / 3.0)
    val expectedXY = sqrt((8.0 / 3.0) * 27.0)
    val fp = NonlinearDynamicsEngine.findFixedPoint(lorenz, doubleArrayOf(8.0, 8.0, 26.0)).getOrThrow()
    assertEquals(expectedXY, fp[0], 1e-9)
    assertEquals(expectedXY, fp[1], 1e-9)
    assertEquals(27.0, fp[2], 1e-9)
  }

  @Test
  fun logisticAndHenonMapsVerifyPeriodDoublingAndChaos() {
    // r = 2.8 -> fixed point x* = 1 - 1/r, negative Lyapunov λ = ln|2 - r|
    val rFix = 2.8
    val fixOrb = NonlinearDynamicsEngine.logisticMapOrbit(rFix, 0.3, burnIn = 300, samples = 200).getOrThrow()
    assertFalse(fixOrb.isChaoticEstimate)
    assertEquals(1, fixOrb.estimatedPeriod)
    assertEquals(1.0 - 1.0 / rFix, fixOrb.copyOrbit().last(), 1e-6)
    assertEquals(ln(abs(2.0 - rFix)), fixOrb.lyapunovExponent, 1e-4)

    // r = 3.2 -> stable period-2 cycle
    val p2 = NonlinearDynamicsEngine.logisticMapOrbit(3.2, 0.3, burnIn = 400, samples = 200).getOrThrow()
    assertEquals(2, p2.estimatedPeriod)
    assertFalse(p2.isChaoticEstimate)

    // r = 4.0 -> fully chaotic with analytical Lyapunov λ = ln(2) ≈ 0.6931
    val chaos = NonlinearDynamicsEngine.logisticMapOrbit(4.0, 0.314159, burnIn = 200, samples = 5000).getOrThrow()
    assertTrue(chaos.isChaoticEstimate)
    assertEquals(ln(2.0), chaos.lyapunovExponent, 0.04)

    // Bifurcation sweep shape check
    val sweep = NonlinearDynamicsEngine.logisticBifurcationSweep(2.5, 4.0, rSteps = 10, samplesPerR = 16).getOrThrow()
    assertEquals(10, sweep.size)

    // Classical Hénon attractor stays bounded
    val henon = NonlinearDynamicsEngine.henonMapOrbit(1.4, 0.3, 0.1, 0.1, steps = 500).getOrThrow()
    assertFalse(henon.diverged)
    assertEquals(500, henon.size)
  }

  @Test
  fun lorenzChaosLyapunovAndPoincareSectionVerify() {
    val lorenz = NonlinearDynamicsEngine.lorenzSystem(10.0, 28.0, 8.0 / 3.0)
    // Classical Lorenz maximal Lyapunov exponent ≈ 0.9056
    val lyap = NonlinearDynamicsEngine.estimateMaximalLyapunovExponent(
      "Lorenz", lorenz, doubleArrayOf(1.0, 1.0, 1.0),
      burnInTime = 10.0, totalTime = 40.0, renormInterval = 0.5,
    ).getOrThrow()
    assertTrue("Expected positive Lorenz Lyapunov exponent, got ${lyap.maximalExponent}", lyap.isChaoticEstimate)
    assertTrue("Lorenz λ_max expected near 0.9, got ${lyap.maximalExponent}", lyap.maximalExponent in 0.5..1.4)

    // Contrast with stable damped harmonic oscillator (λ_max = -0.2 < 0)
    val damped = DynamicalSystem { _, s -> doubleArrayOf(s[1], -0.4 * s[1] - s[0]) }
    val lyapDamped = NonlinearDynamicsEngine.estimateMaximalLyapunovExponent(
      "Damped", damped, doubleArrayOf(1.0, 0.0),
      burnInTime = 0.0, totalTime = 20.0, renormInterval = 0.5,
    ).getOrThrow()
    assertFalse(lyapDamped.isChaoticEstimate)
    assertEquals(-0.2, lyapDamped.maximalExponent, 0.05)

    // Poincaré section crossings of z = 27 hyperplane on Lorenz trajectory
    val traj = NonlinearDynamicsEngine.integrate("Lorenz", lorenz, doubleArrayOf(1.0, 1.0, 1.0), 0.0, 20.0).getOrThrow()
    val sec = NonlinearDynamicsEngine.extractPoincareSection(traj, coordIndex = 2, sectionValue = 27.0).getOrThrow()
    assertTrue("Expected multiple Poincaré crossings, got ${sec.crossingCount}", sec.crossingCount >= 5)
    for (i in 0 until sec.crossingCount) {
      assertEquals(27.0, sec.copyCrossingAt(i)[2], 1e-10)
    }

    // Rössler and Duffing integrate cleanly
    assertTrue(NonlinearDynamicsEngine.integrate("Rossler", NonlinearDynamicsEngine.rosslerSystem(), doubleArrayOf(1.0, 0.0, 0.0), 0.0, 5.0) is NonlinearResult.Ok)
    assertTrue(NonlinearDynamicsEngine.integrate("Duffing", NonlinearDynamicsEngine.duffingSystem(), doubleArrayOf(0.5, 0.0), 0.0, 5.0) is NonlinearResult.Ok)
  }

  @Test
  fun limitsAndInvalidInputsRejected() {
    assertTrue(NonlinearDynamicsEngine.logisticMapOrbit(4.5, 0.5) is NonlinearResult.Err)
    assertTrue(NonlinearDynamicsEngine.logisticMapOrbit(3.5, 1.2) is NonlinearResult.Err)
    assertTrue(NonlinearDynamicsEngine.logisticMapOrbit(3.5, 0.5, burnIn = 0, samples = NonlinearDynamicsEngine.MAX_ITERATIONS + 1) is NonlinearResult.Err)
    assertTrue(NonlinearDynamicsEngine.henonMapOrbit(steps = 0) is NonlinearResult.Err)
    assertTrue(NonlinearDynamicsEngine.classifyFixedPoint2D(NonlinearDynamicsEngine.lorenzSystem(), doubleArrayOf(0.0, 0.0, 0.0)) is NonlinearResult.Err)
  }
}
