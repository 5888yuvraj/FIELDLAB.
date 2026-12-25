package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM unit tests for [FiniteDifference]. */
class FiniteDifferenceTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    try {
      block()
      throw AssertionError("Expected IllegalArgumentException but none was thrown")
    } catch (_: IllegalArgumentException) {
      // Expected.
    }
  }

  @Test
  fun test_polynomialTrigAndExponentialDerivatives() {
    val poly: (Double) -> Double = { x -> 2.0 * x * x * x - 5.0 * x * x + 3.0 * x - 7.0 }
    val x = 1.4
    val expectedFirst = 6.0 * x * x - 10.0 * x + 3.0
    val expectedSecond = 12.0 * x - 10.0

    assertEquals(expectedFirst, FiniteDifference.firstDerivative(poly, x, scheme = DerivativeScheme.CENTRAL_2)!!, 1e-8)
    assertEquals(expectedFirst, FiniteDifference.firstDerivative(poly, x, scheme = DerivativeScheme.CENTRAL_4)!!, 1e-10)
    assertEquals(expectedSecond, FiniteDifference.secondDerivative(poly, x, scheme = DerivativeScheme.CENTRAL_2)!!, 1e-6)
    assertEquals(expectedSecond, FiniteDifference.secondDerivative(poly, x, scheme = DerivativeScheme.CENTRAL_4)!!, 1e-8)

    val trig: (Double) -> Double = { t -> sin(2.0 * t) + cos(0.7 * t) }
    val t = 0.85
    assertEquals(2.0 * cos(2.0 * t) - 0.7 * sin(0.7 * t), FiniteDifference.firstDerivative(trig, t)!!, 1e-10)
    assertEquals(-4.0 * sin(2.0 * t) - 0.49 * cos(0.7 * t), FiniteDifference.secondDerivative(trig, t)!!, 1e-7)

    val expo: (Double) -> Double = { u -> exp(-0.5 * u) }
    val u = 1.2
    assertEquals(-0.5 * exp(-0.5 * u), FiniteDifference.firstDerivative(expo, u)!!, 1e-10)
    assertEquals(0.25 * exp(-0.5 * u), FiniteDifference.secondDerivative(expo, u)!!, 1e-7)
  }

  @Test
  fun test_partialAndMixedPartialsWithClairautSymmetry() {
    val f2: (Vec2) -> Double = { p -> p.x * p.x * p.y * p.y * p.y + sin(p.x * p.y) }
    val p2 = Vec2(0.8, -1.1)
    val expectedFx = 2.0 * p2.x * p2.y * p2.y * p2.y + p2.y * cos(p2.x * p2.y)
    val expectedFy = 3.0 * p2.x * p2.x * p2.y * p2.y + p2.x * cos(p2.x * p2.y)
    val expectedFxy = 6.0 * p2.x * p2.y * p2.y + cos(p2.x * p2.y) - p2.x * p2.y * sin(p2.x * p2.y)

    assertEquals(expectedFx, FiniteDifference.partialX(f2, p2)!!, 1e-9)
    assertEquals(expectedFy, FiniteDifference.partialY(f2, p2)!!, 1e-9)
    val fxy = FiniteDifference.secondPartial(f2, p2, Axis2D.X, Axis2D.Y)!!
    val fyx = FiniteDifference.secondPartial(f2, p2, Axis2D.Y, Axis2D.X)!!
    assertEquals(expectedFxy, fxy, 1e-6)
    assertEquals(expectedFxy, fyx, 1e-6)
    assertEquals(fxy, fyx, 1e-6)

    // 3D mixed partials including ∂²/∂x∂z and ∂²/∂y∂z.
    val f3: (Vec3) -> Double = { p -> p.x * p.x * sin(p.y) * exp(0.4 * p.z) }
    val p3 = Vec3(1.3, 0.6, -0.5)
    val expectedFxz = 2.0 * p3.x * sin(p3.y) * 0.4 * exp(0.4 * p3.z)
    val expectedFyz = p3.x * p3.x * cos(p3.y) * 0.4 * exp(0.4 * p3.z)
    assertEquals(expectedFxz, FiniteDifference.secondPartial(f3, p3, Axis3D.X, Axis3D.Z)!!, 1e-6)
    assertEquals(expectedFxz, FiniteDifference.secondPartial(f3, p3, Axis3D.Z, Axis3D.X)!!, 1e-6)
    assertEquals(expectedFyz, FiniteDifference.secondPartial(f3, p3, Axis3D.Y, Axis3D.Z)!!, 1e-6)
    assertEquals(expectedFyz, FiniteDifference.secondPartial(f3, p3, Axis3D.Z, Axis3D.Y)!!, 1e-6)
  }

  @Test
  fun test_central2VsCentral4ConvergenceOrder() {
    val f: (Double) -> Double = { x -> exp(x) }
    val x = 0.7
    val exact = exp(x)

    val h1 = 0.05
    val h2 = 0.025
    val err2H1 = abs(FiniteDifference.firstDerivative(f, x, h1, DerivativeScheme.CENTRAL_2)!! - exact)
    val err2H2 = abs(FiniteDifference.firstDerivative(f, x, h2, DerivativeScheme.CENTRAL_2)!! - exact)
    val ratio2 = err2H1 / err2H2
    assertTrue("Expected CENTRAL_2 ratio ~4, got $ratio2", ratio2 in 3.8..4.2)

    val err4H1 = abs(FiniteDifference.firstDerivative(f, x, h1, DerivativeScheme.CENTRAL_4)!! - exact)
    val err4H2 = abs(FiniteDifference.firstDerivative(f, x, h2, DerivativeScheme.CENTRAL_4)!! - exact)
    val ratio4 = err4H1 / err4H2
    assertTrue("Expected CENTRAL_4 ratio ~16, got $ratio4", ratio4 in 15.0..17.0)
    assertTrue("Expected CENTRAL_4 to be much more accurate than CENTRAL_2", err4H2 < err2H2 * 1e-3)

    // True 4th-order mixed partial convergence (16-point tensor product).
    val fm: (Vec2) -> Double = { p -> exp(p.x + p.y) }
    val pm = Vec2(0.3, 0.4)
    val exactMixed = exp(0.7)
    val eMix1 = abs(FiniteDifference.secondPartial(fm, pm, Axis2D.X, Axis2D.Y, 0.1, 0.1, DerivativeScheme.CENTRAL_4)!! - exactMixed)
    val eMix2 = abs(FiniteDifference.secondPartial(fm, pm, Axis2D.X, Axis2D.Y, 0.05, 0.05, DerivativeScheme.CENTRAL_4)!! - exactMixed)
    val ratioMix4 = eMix1 / eMix2
    assertTrue("Expected mixed CENTRAL_4 ratio ~16, got $ratioMix4", ratioMix4 in 14.5..17.5)
  }

  @Test
  fun test_stepScalingAtSmallOrdinaryAndLargeCoordinates() {
    val sSmall = FiniteDifference.defaultFirstDerivativeStep(1e-10, DerivativeScheme.CENTRAL_4)
    val sOne = FiniteDifference.defaultFirstDerivativeStep(1.0, DerivativeScheme.CENTRAL_4)
    val sLarge = FiniteDifference.defaultFirstDerivativeStep(1e10, DerivativeScheme.CENTRAL_4)

    assertEquals(sOne, sSmall, 0.0)
    assertEquals(sOne * 1e10, sLarge, sLarge * 1e-14)
    assertTrue(1e10 + sLarge != 1e10)

    // Default derivative remains accurate even at large coordinate offset.
    val xBig = 1e8
    val deriv = FiniteDifference.firstDerivative({ x -> 2.0 * x }, xBig)
    assertNotNull(deriv)
    assertEquals(2.0, deriv!!, 1e-4)

    val s2C2 = FiniteDifference.defaultSecondDerivativeStep(1.0, DerivativeScheme.CENTRAL_2)
    val s2C4 = FiniteDifference.defaultSecondDerivativeStep(1.0, DerivativeScheme.CENTRAL_4)
    assertTrue(s2C4 > s2C2)

    assertThrowsIllegalArgument { FiniteDifference.defaultFirstDerivativeStep(Double.NaN) }
    assertThrowsIllegalArgument { FiniteDifference.defaultSecondDerivativeStep(Double.POSITIVE_INFINITY) }
  }

  @Test
  fun test_failureContractInvalidStepsUnderflowNonFiniteAndOverflow() {
    val ok: (Double) -> Double = { x -> x * x }

    // Invalid step or coordinate -> null.
    assertNull(FiniteDifference.firstDerivative(ok, 1.0, step = 0.0))
    assertNull(FiniteDifference.firstDerivative(ok, 1.0, step = -1e-4))
    assertNull(FiniteDifference.firstDerivative(ok, 1.0, step = Double.NaN))
    assertNull(FiniteDifference.firstDerivative(ok, 1.0, step = Double.POSITIVE_INFINITY))
    assertNull(FiniteDifference.firstDerivative(ok, Double.NaN))
    assertNull(FiniteDifference.secondDerivative(ok, 1.0, step = 0.0))

    // x + h == x (unresolvable step) -> null.
    assertNull(FiniteDifference.firstDerivative(ok, 1.0, step = 1e-20))
    assertNull(FiniteDifference.firstDerivative(ok, 1e12, step = 1e-6))
    assertNull(FiniteDifference.secondDerivative(ok, 1e10, step = 1e-10))

    // Non-finite sample evaluation -> null.
    assertNull(FiniteDifference.firstDerivative({ x -> if (x > 1.0) Double.NaN else x }, 1.0, step = 1e-3))
    assertNull(FiniteDifference.secondDerivative({ x -> if (x == 1.0) Double.POSITIVE_INFINITY else x }, 1.0, step = 1e-3))
    assertNull(FiniteDifference.partialX({ p -> if (p.x > 0.5) Double.POSITIVE_INFINITY else 0.0 }, Vec2(0.5, 0.0), step = 1e-3))

    // Overflow inside stencil arithmetic -> null.
    val hugeSlope: (Double) -> Double = { x -> if (x >= 0.0) Double.MAX_VALUE else -Double.MAX_VALUE }
    assertNull(FiniteDifference.firstDerivative(hugeSlope, 0.0, step = 1e-3, scheme = DerivativeScheme.CENTRAL_2))
    assertNull(FiniteDifference.firstDerivative(hugeSlope, 0.0, step = 1e-3, scheme = DerivativeScheme.CENTRAL_4))
    assertNull(FiniteDifference.secondDerivative({ x -> if (x == 0.0) 0.0 else Double.MAX_VALUE }, 0.0, step = 1e-3))

    // Caller-thrown exceptions propagate rather than being swallowed.
    try {
      FiniteDifference.firstDerivative({ throw IllegalStateException("boom") }, 1.0, step = 1e-3)
      throw AssertionError("Expected IllegalStateException to propagate")
    } catch (_: IllegalStateException) {
      // Expected.
    }
  }
}
