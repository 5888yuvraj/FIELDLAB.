package com.example.physics.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class InterpolationTest {

  @Test
  fun piecewiseLinear_reproducesLinearFunctionsAndExtrapolationPolicies() {
    val x = doubleArrayOf(-2.0, 0.5, 3.0, 7.0)
    val y = DoubleArray(x.size) { 3.5 * x[it] - 1.25 }
    val interp = (PiecewiseLinearInterpolator1D.create(x, y) as InterpolationResult.Ok).value

    for (q in doubleArrayOf(-2.0, -0.7, 0.5, 1.9, 3.0, 5.2, 7.0)) {
      val v = (interp.evaluate(q) as InterpolationResult.Ok).value
      assertEquals(3.5 * q - 1.25, v, 1e-12)
      val d = (interp.derivative(q) as InterpolationResult.Ok).value
      assertEquals(3.5, d, 1e-12)
      val d2 = (interp.secondDerivative(q) as InterpolationResult.Ok).value
      assertEquals(0.0, d2, 0.0)
    }

    // Extrapolation policies
    assertTrue(interp.evaluate(-3.0, ExtrapolationPolicy.REJECT) is InterpolationResult.Err)
    val rejectErr = (interp.evaluate(8.0, ExtrapolationPolicy.REJECT) as InterpolationResult.Err).failure
    assertTrue(rejectErr is InterpolationFailure.OutOfDomain)

    assertEquals(y.first(), (interp.evaluate(-5.0, ExtrapolationPolicy.CLAMP) as InterpolationResult.Ok).value, 0.0)
    assertEquals(y.last(), (interp.evaluate(10.0, ExtrapolationPolicy.CLAMP) as InterpolationResult.Ok).value, 0.0)
    assertEquals(0.0, (interp.derivative(-5.0, ExtrapolationPolicy.CLAMP) as InterpolationResult.Ok).value, 0.0)

    assertEquals(3.5 * (-4.0) - 1.25, (interp.evaluate(-4.0, ExtrapolationPolicy.LINEAR) as InterpolationResult.Ok).value, 1e-12)
    assertEquals(3.5 * 9.0 - 1.25, (interp.evaluate(9.0, ExtrapolationPolicy.LINEAR) as InterpolationResult.Ok).value, 1e-12)
  }

  @Test
  fun cubicSpline_naturalAndClampedReproduceReferenceFunctionsAndBcs() {
    // 1. Clamped spline reproduces any cubic polynomial exactly
    val xCubic = doubleArrayOf(-1.0, 0.0, 1.5, 3.0, 4.2)
    fun p(t: Double) = 0.5 * t * t * t - 2.0 * t * t + 3.0 * t - 4.0
    fun dp(t: Double) = 1.5 * t * t - 4.0 * t + 3.0
    fun d2p(t: Double) = 3.0 * t - 4.0
    val yCubic = DoubleArray(xCubic.size) { p(xCubic[it]) }

    val clamped = (CubicSplineInterpolator1D.clamped(xCubic, yCubic, dp(xCubic.first()), dp(xCubic.last()))
      as InterpolationResult.Ok).value
    for (q in doubleArrayOf(-1.0, -0.4, 0.7, 2.2, 3.8, 4.2)) {
      assertEquals(p(q), (clamped.evaluate(q) as InterpolationResult.Ok).value, 1e-11)
      assertEquals(dp(q), (clamped.derivative(q) as InterpolationResult.Ok).value, 1e-11)
      assertEquals(d2p(q), (clamped.secondDerivative(q) as InterpolationResult.Ok).value, 1e-10)
    }

    // 2. Natural spline enforces S''(x0) = S''(xn) = 0 and approximates sin(x) accurately
    val n = 17
    val xSin = DoubleArray(n) { it * Math.PI / (n - 1) }
    val ySin = DoubleArray(n) { sin(xSin[it]) }
    val natural = (CubicSplineInterpolator1D.natural(xSin, ySin) as InterpolationResult.Ok).value

    assertEquals(0.0, (natural.secondDerivative(xSin.first()) as InterpolationResult.Ok).value, 1e-12)
    assertEquals(0.0, (natural.secondDerivative(xSin.last()) as InterpolationResult.Ok).value, 1e-12)
    for (i in 0 until n - 1) {
      val mid = 0.5 * (xSin[i] + xSin[i + 1])
      assertEquals(sin(mid), (natural.evaluate(mid) as InterpolationResult.Ok).value, 1e-4)
      assertEquals(cos(mid), (natural.derivative(mid) as InterpolationResult.Ok).value, 1e-3)
    }

    // 3. Natural spline with 2 points reproduces a line exactly
    val line2 = (CubicSplineInterpolator1D.natural(doubleArrayOf(1.0, 5.0), doubleArrayOf(2.0, 10.0))
      as InterpolationResult.Ok).value
    assertEquals(6.0, (line2.evaluate(3.0) as InterpolationResult.Ok).value, 1e-12)
    assertEquals(14.0, (line2.evaluate(7.0, ExtrapolationPolicy.LINEAR) as InterpolationResult.Ok).value, 1e-12)
    assertEquals(2.0, (line2.evaluate(-1.0, ExtrapolationPolicy.CLAMP) as InterpolationResult.Ok).value, 1e-12)
    assertTrue(line2.evaluate(7.0, ExtrapolationPolicy.REJECT) is InterpolationResult.Err)
  }

  @Test
  fun monotoneHermite_preservesMonotonicityWithoutOvershoot() {
    // Classic step-like monotone dataset where unconstrained cubic spline overshoots
    val x = doubleArrayOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0)
    val y = doubleArrayOf(0.0, 0.0, 0.0, 1.0, 1.0, 1.0, 1.0)

    val pchip = (MonotoneCubicHermiteInterpolator1D.create(x, y) as InterpolationResult.Ok).value
    val natural = (CubicSplineInterpolator1D.natural(x, y) as InterpolationResult.Ok).value

    var prevVal = Double.NEGATIVE_INFINITY
    var naturalOvershot = false
    val samples = 600
    for (s in 0..samples) {
      val q = s * 6.0 / samples
      val pv = (pchip.evaluate(q) as InterpolationResult.Ok).value
      assertTrue("PCHIP must remain in [0, 1], got $pv at x=$q", pv in -1e-12..1.0 + 1e-12)
      assertTrue("PCHIP must be non-decreasing at x=$q: $pv < $prevVal", pv >= prevVal - 1e-12)
      prevVal = pv

      val nv = (natural.evaluate(q) as InterpolationResult.Ok).value
      if (nv < -1e-3 || nv > 1.0 + 1e-3) naturalOvershot = true
    }
    assertTrue("Expected natural cubic spline to overshoot on step data (sanity check)", naturalOvershot)

    // Verify exact reproduction of linear function
    val xl = doubleArrayOf(-2.0, -0.5, 1.0, 4.0)
    val yl = DoubleArray(xl.size) { -2.0 * xl[it] + 5.0 }
    val pchipLin = (MonotoneCubicHermiteInterpolator1D.create(xl, yl) as InterpolationResult.Ok).value
    assertEquals(1.0, (pchipLin.evaluate(2.0) as InterpolationResult.Ok).value, 1e-12)
    assertEquals(-2.0, (pchipLin.derivative(2.0) as InterpolationResult.Ok).value, 1e-12)
    // Extrapolation check
    assertTrue(pchipLin.evaluate(5.0, ExtrapolationPolicy.REJECT) is InterpolationResult.Err)
    assertEquals(yl.last(), (pchipLin.evaluate(5.0, ExtrapolationPolicy.CLAMP) as InterpolationResult.Ok).value, 0.0)
    assertEquals(-5.0, (pchipLin.evaluate(5.0, ExtrapolationPolicy.LINEAR) as InterpolationResult.Ok).value, 1e-12)
  }

  @Test
  fun bilinear2D_reproducesBilinearSurfaceGradientsAndPolicies() {
    val x = doubleArrayOf(0.0, 1.0, 3.0)
    val y = doubleArrayOf(-2.0, 0.0, 2.0)
    fun f(xv: Double, yv: Double) = 1.0 + 2.0 * xv - 3.0 * yv + 0.5 * xv * yv
    val z = DoubleArray(x.size * y.size) { idx ->
      val ix = idx % x.size
      val iy = idx / x.size
      f(x[ix], y[iy])
    }
    val interp = (BilinearInterpolator2D.create(x, y, z) as InterpolationResult.Ok).value

    for (qx in doubleArrayOf(0.0, 0.4, 1.0, 2.1, 3.0)) {
      for (qy in doubleArrayOf(-2.0, -0.8, 0.0, 1.3, 2.0)) {
        assertEquals(f(qx, qy), (interp.evaluate(qx, qy) as InterpolationResult.Ok).value, 1e-12)
        val g = (interp.gradient(qx, qy) as InterpolationResult.Ok).value
        assertEquals(2.0 + 0.5 * qy, g.dfdx, 1e-12)
        assertEquals(-3.0 + 0.5 * qx, g.dfdy, 1e-12)
      }
    }

    // Out-of-domain policies
    assertTrue(interp.evaluate(-0.5, 0.0, ExtrapolationPolicy.REJECT) is InterpolationResult.Err)
    assertEquals(f(0.0, 0.0), (interp.evaluate(-0.5, 0.0, ExtrapolationPolicy.CLAMP) as InterpolationResult.Ok).value, 1e-12)
    val clampedGrad = (interp.gradient(-0.5, 0.0, ExtrapolationPolicy.CLAMP) as InterpolationResult.Ok).value
    assertEquals(0.0, clampedGrad.dfdx, 0.0)
    assertEquals(-3.0, clampedGrad.dfdy, 1e-12)
    assertEquals(f(4.0, 3.0), (interp.evaluate(4.0, 3.0, ExtrapolationPolicy.LINEAR) as InterpolationResult.Ok).value, 1e-12)
  }

  @Test
  fun validation_rejectsInvalidDimensionsDuplicatesNonMonotonicAndNonFinite() {
    assertTrue(PiecewiseLinearInterpolator1D.create(doubleArrayOf(1.0), doubleArrayOf(2.0)) is InterpolationResult.Err)
    assertTrue(PiecewiseLinearInterpolator1D.create(doubleArrayOf(1.0, 2.0), doubleArrayOf(2.0)) is InterpolationResult.Err)
    val dup = PiecewiseLinearInterpolator1D.create(doubleArrayOf(0.0, 1.0, 1.0), doubleArrayOf(0.0, 1.0, 2.0))
    assertTrue(dup is InterpolationResult.Err && dup.failure is InterpolationFailure.NonMonotonicCoordinates)
    val nonMono = CubicSplineInterpolator1D.natural(doubleArrayOf(0.0, 2.0, 1.0), doubleArrayOf(0.0, 1.0, 2.0))
    assertTrue(nonMono is InterpolationResult.Err && nonMono.failure is InterpolationFailure.NonMonotonicCoordinates)
    assertTrue(
      MonotoneCubicHermiteInterpolator1D.create(doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, Double.NaN))
        is InterpolationResult.Err,
    )
    assertTrue(
      CubicSplineInterpolator1D.clamped(doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 1.0), Double.POSITIVE_INFINITY, 0.0)
        is InterpolationResult.Err,
    )
    assertTrue(
      BilinearInterpolator2D.create(doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 1.0), doubleArrayOf(1.0, 2.0, 3.0))
        is InterpolationResult.Err,
    )
    val good = (PiecewiseLinearInterpolator1D.create(doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 1.0))
      as InterpolationResult.Ok).value
    assertTrue(good.evaluate(Double.NaN) is InterpolationResult.Err)
    assertTrue(abs((good.evaluate(0.5) as InterpolationResult.Ok).value - 0.5) < 1e-15)
  }
}
