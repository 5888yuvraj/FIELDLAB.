package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorIntegralsTest {

  private fun expectSucceeded(result: QuadratureResult<Double>): QuadratureResult.Succeeded<Double> {
    assertTrue("Expected Succeeded but got $result", result is QuadratureResult.Succeeded)
    return result as QuadratureResult.Succeeded<Double>
  }

  private fun expectFailed(result: QuadratureResult<Double>): QuadratureResult.Failed {
    assertTrue("Expected Failed but got $result", result is QuadratureResult.Failed)
    return result as QuadratureResult.Failed
  }

  @Test
  fun scalarLineIntegral2DAnd3DInvariantUnderOrientationReversal() {
    val radius = 2.5
    val circle = ParametricCurve2D(
      tStart = 0.0,
      tEnd = 2.0 * PI,
      position = { t -> Vec2(radius * cos(t), radius * sin(t)) },
      derivative = { t -> Vec2(-radius * sin(t), radius * cos(t)) },
    )
    val lenFwd = expectSucceeded(VectorIntegrals.scalarLineIntegral2D({ 1.0 }, circle, GaussLegendreOrder.N8, 2))
    val lenRev = expectSucceeded(VectorIntegrals.scalarLineIntegral2D({ 1.0 }, circle.reversed(), GaussLegendreOrder.N8, 2))
    assertEquals(2.0 * PI * radius, lenFwd.value, 1e-12)
    assertEquals(lenFwd.value, lenRev.value, 1e-14)
    assertEquals(QuadratureErrorEstimate.Unavailable, lenFwd.errorEstimate)

    // 3D helix of radius 1, pitch 2π over [0, 2π]: speed = sqrt(2), arc length = 2π sqrt(2).
    val helix = ParametricCurve3D(
      tStart = 0.0,
      tEnd = 2.0 * PI,
      position = { t -> Vec3(cos(t), sin(t), t) },
      derivative = { t -> Vec3(-sin(t), cos(t), 1.0) },
    )
    val hFwd = expectSucceeded(VectorIntegrals.scalarLineIntegral3D({ 1.0 }, helix, GaussLegendreOrder.N8))
    val hRev = expectSucceeded(VectorIntegrals.scalarLineIntegral3D({ 1.0 }, helix.reversed(), GaussLegendreOrder.N8))
    assertEquals(2.0 * PI * kotlin.math.sqrt(2.0), hFwd.value, 1e-12)
    assertEquals(hFwd.value, hRev.value, 1e-14)
  }

  @Test
  fun vectorLineIntegralNegatesUnderOrientationReversal() {
    val field2 = VectorField2D { p -> Vec2(-p.y, p.x) }
    val circle = Disk2D(Vec2(0.0, 0.0), 2.0).boundaryCurve()
    val fwd = expectSucceeded(VectorIntegrals.vectorLineIntegral2D(field2, circle, GaussLegendreOrder.N8, 2))
    val rev = expectSucceeded(VectorIntegrals.vectorLineIntegral2D(field2, circle.reversed(), GaussLegendreOrder.N8, 2))
    // ∮ (-y, x)·dr = 2 * Area = 2 * π * 4 = 8π
    assertEquals(8.0 * PI, fwd.value, 1e-12)
    assertEquals(-fwd.value, rev.value, 1e-14)

    val field3 = VectorField3D { p -> Vec3(-p.y, p.x, p.z) }
    val helix = ParametricCurve3D(0.0, 2.0 * PI, { t -> Vec3(cos(t), sin(t), t) })
    val wFwd = expectSucceeded(VectorIntegrals.vectorLineIntegral3D(field3, helix, GaussLegendreOrder.N12, 2))
    val wRev = expectSucceeded(VectorIntegrals.vectorLineIntegral3D(field3, helix.reversed(), GaussLegendreOrder.N12, 2))
    // ∫_0^{2π} (sin^2 t + cos^2 t + t) dt = 2π + 2π^2
    assertEquals(2.0 * PI + 2.0 * PI * PI, wFwd.value, 1e-7)
    assertEquals(-wFwd.value, wRev.value, 1e-12)
  }

  @Test
  fun scalarSurfaceAndFluxIntegralsOnSphereHandlePolarDegeneracySmoothly() {
    val radius = 3.0
    val sphere = Ball3D(Vec3(1.0, -2.0, 0.5), radius).outwardBoundarySurface()

    // Unit normal is null at exact north/south poles (theta = 0, PI).
    assertNull(sphere.evaluateUnitNormalOrNull(0.0, 0.3))
    assertNull(sphere.evaluateUnitNormalOrNull(PI, 1.2))
    assertNotNull(sphere.evaluateUnitNormalOrNull(0.5 * PI, 0.0))

    // Scalar surface area is invariant under orientation reversal: 4πR².
    val areaFwd = expectSucceeded(VectorIntegrals.scalarSurfaceIntegral3D({ 1.0 }, sphere, GaussLegendreOrder.N12, 1, 1))
    val areaRev = expectSucceeded(VectorIntegrals.scalarSurfaceIntegral3D({ 1.0 }, sphere.reversed(), GaussLegendreOrder.N12, 1, 1))
    assertEquals(4.0 * PI * radius * radius, areaFwd.value, 1e-10)
    assertEquals(areaFwd.value, areaRev.value, 1e-13)

    // Outward flux of F(p) = (p - center) across sphere is R * 4πR² = 4πR³.
    val center = Vec3(1.0, -2.0, 0.5)
    val radialField = VectorField3D { p -> p - center }
    val fluxOut = expectSucceeded(VectorIntegrals.fluxIntegral3D(radialField, sphere, GaussLegendreOrder.N12, 1, 1))
    val fluxIn = expectSucceeded(VectorIntegrals.fluxIntegral3D(radialField, sphere.reversed(), GaussLegendreOrder.N12, 1, 1))
    assertEquals(4.0 * PI * radius * radius * radius, fluxOut.value, 1e-10)
    assertEquals(-fluxOut.value, fluxIn.value, 1e-13)
  }

  @Test
  fun volumeIntegralsCartesianCylindricalAndSphericalMatchAnalyticValues() {
    // Cartesian box volume & quadratic moment.
    val cartBox = Box3D(-1.0, 2.0, 0.0, 3.0, 1.0, 2.0)
    val cartVol = expectSucceeded(
      VectorIntegrals.volumeIntegralCartesian({ p -> p.x * p.x + 2.0 * p.y }, cartBox, GaussLegendreOrder.N4),
    )
    // ∫_-1^2 x^2 dx = 3; * 3 * 1 = 9. ∫_0^3 2y dy = 9; * 3 * 1 = 27. Total = 36.
    assertEquals(36.0, cartVol.value, 1e-12)

    // Cylindrical volume: cylinder radius 2, height 5, φ ∈ [0, 2π] -> tests azimuth normalization!
    val cylBox = CylindricalBox(0.0, 2.0, 0.0, 2.0 * PI, -1.0, 4.0)
    val cylVol = expectSucceeded(VectorIntegrals.volumeIntegralCylindrical({ 1.0 }, cylBox, GaussLegendreOrder.N8))
    assertEquals(PI * 4.0 * 5.0, cylVol.value, 1e-12)
    // Moment of inertia integral ∫ ρ² dV = 2π * 5 * (R⁴/4) = 10π * 4 = 40π.
    val cylMoment = expectSucceeded(
      VectorIntegrals.volumeIntegralCylindrical({ c -> c.rho * c.rho }, cylBox, GaussLegendreOrder.N8),
    )
    assertEquals(40.0 * PI, cylMoment.value, 1e-11)

    // Spherical volume: ball radius 2, φ ∈ [0, 2π] -> (4/3)πR³ = 32π/3.
    val sphBox = SphericalBox(0.0, 2.0, 0.0, PI, 0.0, 2.0 * PI)
    val sphVol = expectSucceeded(VectorIntegrals.volumeIntegralSpherical({ 1.0 }, sphBox, GaussLegendreOrder.N8))
    assertEquals((4.0 / 3.0) * PI * 8.0, sphVol.value, 1e-12)
    // ∫ r² dV = 4π * R⁵/5 = 128π/5.
    val sphMoment = expectSucceeded(
      VectorIntegrals.volumeIntegralSpherical({ c -> c.r * c.r }, sphBox, GaussLegendreOrder.N8),
    )
    assertEquals((128.0 / 5.0) * PI, sphMoment.value, 1e-11)
  }

  @Test
  fun finiteDifferenceTangentsStayStrictlyInsideParameterBoundsAtEndpoints() {
    var outOfBounds = false
    val line = ParametricCurve2D(
      tStart = 0.0,
      tEnd = 1.0,
      position = { t ->
        if (t < 0.0 || t > 1.0) outOfBounds = true
        Vec2(t, t * t)
      },
      derivative = null,
    )
    val d0 = line.evaluateTangentOrNull(0.0)
    val d1 = line.evaluateTangentOrNull(1.0)
    val dm = line.evaluateTangentOrNull(0.5)
    assertNotNull(d0)
    assertNotNull(d1)
    assertNotNull(dm)
    assertEquals(1.0, d0!!.x, 1e-6)
    assertEquals(0.0, d0.y, 1e-6)
    assertEquals(1.0, d1!!.x, 1e-6)
    assertEquals(2.0, d1.y, 1e-6)
    assertTrue("Finite-difference derivative must not evaluate outside [tStart, tEnd]", !outOfBounds)
  }

  @Test
  fun structuralExactZeroMeasureVsSampledZeroOnDegenerateUserCurve() {
    var calls = 0
    val zeroSpan = ParametricCurve2D(1.5, 1.5, { calls++; Vec2(it, it) })
    val resZero = expectSucceeded(VectorIntegrals.vectorLineIntegral2D({ calls++; Vec2(1.0, 2.0) }, zeroSpan))
    assertEquals(0.0, resZero.value, 0.0)
    assertEquals(QuadratureErrorEstimate.ExactZeroMeasure, resZero.errorEstimate)
    assertEquals(0, resZero.evaluationCount)
    assertEquals(0, calls)

    // Constant parametric curve over [0, 2π] has r'(t)=0 everywhere, but non-trivial bounds -> Unavailable!
    val constantCurve = ParametricCurve2D(0.0, 2.0 * PI, { Vec2(3.0, 4.0) }, { Vec2(0.0, 0.0) })
    val resConst = expectSucceeded(VectorIntegrals.vectorLineIntegral2D({ Vec2(5.0, -7.0) }, constantCurve, GaussLegendreOrder.N4))
    assertEquals(0.0, resConst.value, 0.0)
    assertEquals(QuadratureErrorEstimate.Unavailable, resConst.errorEstimate)
    assertEquals(4, resConst.evaluationCount)

    // Zero-thickness cylindrical/spherical/Cartesian boxes -> ExactZeroMeasure with 0 evals.
    val cylZero = expectSucceeded(
      VectorIntegrals.volumeIntegralCylindrical({ calls++; 1.0 }, CylindricalBox(1.0, 1.0, 0.0, 1.0, 0.0, 1.0)),
    )
    assertEquals(QuadratureErrorEstimate.ExactZeroMeasure, cylZero.errorEstimate)
    val sphZero = expectSucceeded(
      VectorIntegrals.volumeIntegralSpherical({ calls++; 1.0 }, SphericalBox(0.0, 2.0, 0.5, 0.5, 0.0, 1.0)),
    )
    assertEquals(QuadratureErrorEstimate.ExactZeroMeasure, sphZero.errorEstimate)
    assertEquals(0, calls)
  }

  @Test
  fun nonFiniteFieldPropagatesFailure() {
    val line = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, 0.0) }, { Vec2(1.0, 0.0) })
    val res = expectFailed(VectorIntegrals.vectorLineIntegral2D({ Vec2(Double.NaN, 0.0) }, line))
    assertTrue(res.failure is MathFailure.NonFiniteEvaluation)
  }

  @Test(expected = IllegalArgumentException::class)
  fun curveRejectsDescendingBounds() {
    ParametricCurve2D(2.0, 1.0, { Vec2(it, 0.0) })
  }

  @Test(expected = IllegalArgumentException::class)
  fun surfaceRejectsDescendingBounds() {
    ParametricSurface3D(0.0, 1.0, 3.0, 2.0, { u, v -> Vec3(u, v, 0.0) })
  }

  @Test(expected = IllegalArgumentException::class)
  fun cylindricalBoxRejectsPhiSpanGreaterThanTwoPi() {
    CylindricalBox(0.0, 1.0, 0.0, 2.0 * PI + 0.1, 0.0, 1.0)
  }

  @Test(expected = IllegalArgumentException::class)
  fun sphericalBoxRejectsInvalidThetaRange() {
    SphericalBox(0.0, 1.0, 0.0, PI + 0.1, 0.0, 1.0)
  }
}
