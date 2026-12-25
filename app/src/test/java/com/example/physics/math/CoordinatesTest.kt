package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM unit tests for [Coordinates] and [CoordinateTransforms]. */
class CoordinatesTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    try {
      block()
      throw AssertionError("Expected IllegalArgumentException but none was thrown")
    } catch (_: IllegalArgumentException) {
      // Expected.
    }
  }

  private fun assertPositiveZero(value: Double) {
    assertEquals(0L, java.lang.Double.doubleToRawLongBits(value))
  }

  private fun assertVec3RelClose(expected: Vec3, actual: Vec3, relTol: Double = 1e-13) {
    val scale = max(1.0, expected.magnitude())
    val tol = scale * relTol
    assertEquals("x mismatch for $expected vs $actual", expected.x, actual.x, tol)
    assertEquals("y mismatch for $expected vs $actual", expected.y, actual.y, tol)
    assertEquals("z mismatch for $expected vs $actual", expected.z, actual.z, tol)
  }

  private fun assertVec2RelClose(expected: Vec2, actual: Vec2, relTol: Double = 1e-13) {
    val scale = max(1.0, expected.magnitude())
    val tol = scale * relTol
    assertEquals("x mismatch for $expected vs $actual", expected.x, actual.x, tol)
    assertEquals("y mismatch for $expected vs $actual", expected.y, actual.y, tol)
  }

  @Test
  fun test_constructorValidationRejectsInvalidRadiiAnglesAndNonFinite() {
    assertThrowsIllegalArgument { PolarCoord(-1e-15, 0.0) }
    assertThrowsIllegalArgument { PolarCoord(Double.NaN, 0.0) }
    assertThrowsIllegalArgument { PolarCoord(Double.POSITIVE_INFINITY, 0.0) }
    assertThrowsIllegalArgument { PolarCoord(1.0, -PI) }
    assertThrowsIllegalArgument { PolarCoord(1.0, PI + 1e-15) }
    assertThrowsIllegalArgument { PolarCoord(1.0, Double.NaN) }

    assertThrowsIllegalArgument { CylindricalCoord(-0.1, 0.0, 0.0) }
    assertThrowsIllegalArgument { CylindricalCoord(1.0, -PI, 0.0) }
    assertThrowsIllegalArgument { CylindricalCoord(1.0, 0.0, Double.NaN) }
    assertThrowsIllegalArgument { CylindricalCoord(1.0, 0.0, Double.NEGATIVE_INFINITY) }

    assertThrowsIllegalArgument { SphericalCoord(-1.0, 0.5, 0.0) }
    assertThrowsIllegalArgument { SphericalCoord(1.0, -1e-15, 0.0) }
    assertThrowsIllegalArgument { SphericalCoord(1.0, PI + 1e-15, 0.0) }
    assertThrowsIllegalArgument { SphericalCoord(1.0, 0.5, -PI) }
    assertThrowsIllegalArgument { SphericalCoord(1.0, Double.NaN, 0.0) }
    assertThrowsIllegalArgument { SphericalCoord(1.0, 0.5, Double.POSITIVE_INFINITY) }

    assertThrowsIllegalArgument { SphericalConversionResult.OnPolarAxis(0.0, 0.0) }
    assertThrowsIllegalArgument { SphericalConversionResult.OnPolarAxis(1.0, 0.5 * PI) }
  }

  @Test
  fun test_polarRoundTripAndOriginSingularity() {
    val origin = CoordinateTransforms.cartesianToPolar(Vec2(0.0, -0.0))
    assertTrue(origin is PolarConversionResult.Origin)
    assertEquals(Vec2(0.0, 0.0), CoordinateTransforms.polarToCartesian(PolarCoord(0.0, 1.23)))

    // Negative zero y with negative x must map azimuth strictly to +π, never -π.
    val negX = CoordinateTransforms.cartesianToPolar(Vec2(-2.5, -0.0)) as PolarConversionResult.Defined
    assertEquals(2.5, negX.coord.r, 0.0)
    assertEquals(PI, negX.coord.thetaRad, 0.0)

    val points = listOf(
      Vec2(1.0, 0.0), Vec2(0.0, 1.0), Vec2(-1.0, 0.0), Vec2(0.0, -1.0),
      Vec2(3.0, 4.0), Vec2(-3.0, 4.0), Vec2(-3.0, -4.0), Vec2(3.0, -4.0),
    )
    for (p in points) {
      val res = CoordinateTransforms.cartesianToPolar(p) as PolarConversionResult.Defined
      val back = CoordinateTransforms.polarToCartesian(res.coord)
      assertVec2RelClose(p, back)
    }

    assertThrowsIllegalArgument { CoordinateTransforms.cartesianToPolar(Vec2(Double.NaN, 0.0)) }
    assertThrowsIllegalArgument { CoordinateTransforms.cartesianToPolar(Vec2(Double.MAX_VALUE, Double.MAX_VALUE)) }
  }

  @Test
  fun test_cylindricalRoundTripAndAxisSingularity() {
    val onAxis = CoordinateTransforms.cartesianToCylindrical(Vec3(0.0, -0.0, -7.25))
    assertTrue(onAxis is CylindricalConversionResult.OnZAxis)
    assertEquals(-7.25, (onAxis as CylindricalConversionResult.OnZAxis).z, 0.0)

    val onOrigin = CoordinateTransforms.cartesianToCylindrical(Vec3(0.0, 0.0, -0.0))
    assertTrue(onOrigin is CylindricalConversionResult.OnZAxis)
    assertPositiveZero((onOrigin as CylindricalConversionResult.OnZAxis).z)

    val octants = buildAllOctants()
    for (p in octants) {
      val res = CoordinateTransforms.cartesianToCylindrical(p) as CylindricalConversionResult.Defined
      val back = CoordinateTransforms.cylindricalToCartesian(res.coord)
      assertVec3RelClose(p, back)
    }

    assertThrowsIllegalArgument { CoordinateTransforms.cartesianToCylindrical(Vec3(0.0, Double.POSITIVE_INFINITY, 1.0)) }
  }

  @Test
  fun test_sphericalRoundTripAllOctantsOriginAndPoles() {
    // Origin singularity: both angles undefined.
    assertTrue(CoordinateTransforms.cartesianToSpherical(Vec3.ZERO) is SphericalConversionResult.Origin)

    // North pole (+Z): theta = 0, phi undefined.
    val north = CoordinateTransforms.cartesianToSpherical(Vec3(0.0, 0.0, 5.0))
    assertTrue(north is SphericalConversionResult.OnPolarAxis)
    assertEquals(5.0, (north as SphericalConversionResult.OnPolarAxis).r, 0.0)
    assertEquals(0.0, north.thetaRad, 0.0)
    assertEquals(Vec3(0.0, 0.0, 5.0), CoordinateTransforms.sphericalToCartesian(SphericalCoord(5.0, 0.0, 1.234)))

    // South pole (-Z): theta = π, phi undefined, must land strictly on z-axis (no sin(PI) drift).
    val south = CoordinateTransforms.cartesianToSpherical(Vec3(0.0, -0.0, -5.0))
    assertTrue(south is SphericalConversionResult.OnPolarAxis)
    assertEquals(5.0, (south as SphericalConversionResult.OnPolarAxis).r, 0.0)
    assertEquals(PI, south.thetaRad, 0.0)
    val southBack = CoordinateTransforms.sphericalToCartesian(SphericalCoord(5.0, PI, -0.75))
    assertPositiveZero(southBack.x)
    assertPositiveZero(southBack.y)
    assertEquals(-5.0, southBack.z, 0.0)

    // ISO 80000-2 convention checks on axes.
    val posX = (CoordinateTransforms.cartesianToSpherical(Vec3(2.0, 0.0, 0.0)) as SphericalConversionResult.Defined).coord
    assertEquals(0.5 * PI, posX.thetaRad, 1e-15)
    assertEquals(0.0, posX.phiRad, 0.0)
    val posY = (CoordinateTransforms.cartesianToSpherical(Vec3(0.0, 2.0, 0.0)) as SphericalConversionResult.Defined).coord
    assertEquals(0.5 * PI, posY.thetaRad, 1e-15)
    assertEquals(0.5 * PI, posY.phiRad, 1e-15)

    // All 8 Cartesian octants round trip cleanly.
    for (p in buildAllOctants()) {
      val res = CoordinateTransforms.cartesianToSpherical(p) as SphericalConversionResult.Defined
      assertTrue(res.coord.thetaRad in 0.0..PI)
      assertTrue(res.coord.phiRad > -PI && res.coord.phiRad <= PI)
      val back = CoordinateTransforms.sphericalToCartesian(res.coord)
      assertVec3RelClose(p, back)
    }

    assertThrowsIllegalArgument {
      CoordinateTransforms.cartesianToSpherical(Vec3(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE))
    }
  }

  @Test
  fun test_nearAxisMinNormalAndVeryLargeFiniteRadii() {
    // Near-axis point (1e-15 off +Z).
    val nearAxis = Vec3(1e-15, 0.0, 1.0)
    val sphNear = CoordinateTransforms.cartesianToSpherical(nearAxis) as SphericalConversionResult.Defined
    assertEquals(1e-15, sphNear.coord.thetaRad, 1e-29)
    assertEquals(0.0, sphNear.coord.phiRad, 0.0)
    val backNear = CoordinateTransforms.sphericalToCartesian(sphNear.coord)
    assertEquals(nearAxis.x, backNear.x, 1e-30)
    assertEquals(nearAxis.z, backNear.z, 1e-15)

    // Near Double.MIN_NORMAL.
    val tiny = MathTolerances.MIN_NORMAL_DOUBLE
    val tinyPt = Vec3(tiny, tiny, tiny)
    val tinySph = CoordinateTransforms.cartesianToSpherical(tinyPt) as SphericalConversionResult.Defined
    assertEquals(sqrt(3.0) * tiny, tinySph.coord.r, tiny * 1e-14)
    val tinyBack = CoordinateTransforms.sphericalToCartesian(tinySph.coord)
    assertEquals(tinyPt.x, tinyBack.x, tiny * 1e-14)
    assertEquals(tinyPt.y, tinyBack.y, tiny * 1e-14)
    assertEquals(tinyPt.z, tinyBack.z, tiny * 1e-14)

    // Very large finite radii (1e250).
    val big = 1e250
    val bigPt = Vec3(-big, 0.5 * big, -0.75 * big)
    val bigSph = CoordinateTransforms.cartesianToSpherical(bigPt) as SphericalConversionResult.Defined
    assertTrue(bigSph.coord.r.isFinite())
    val bigBack = CoordinateTransforms.sphericalToCartesian(bigSph.coord)
    assertEquals(bigPt.x, bigBack.x, big * 1e-14)
    assertEquals(bigPt.y, bigBack.y, big * 1e-14)
    assertEquals(bigPt.z, bigBack.z, big * 1e-14)
  }

  @Test
  fun test_scaleFactorsAndJacobiansIncludingSingularities() {
    val p0 = CoordinateTransforms.polarScaleFactors(0.0)
    assertTrue(p0.isSingular)
    assertEquals(0.0, p0.jacobianMagnitude, 0.0)
    assertEquals(1.0, p0.hR, 0.0)
    assertEquals(0.0, p0.hTheta, 0.0)

    val p = CoordinateTransforms.polarScaleFactors(PolarCoord(3.5, 0.4))
    assertFalse(p.isSingular)
    assertEquals(3.5, p.hTheta, 0.0)
    assertEquals(3.5, p.jacobianMagnitude, 0.0)

    val c0 = CoordinateTransforms.cylindricalScaleFactors(0.0)
    assertTrue(c0.isSingular)
    assertEquals(0.0, c0.jacobianMagnitude, 0.0)
    val c = CoordinateTransforms.cylindricalScaleFactors(CylindricalCoord(2.2, -1.0, 9.0))
    assertFalse(c.isSingular)
    assertEquals(1.0, c.hRho, 0.0)
    assertEquals(2.2, c.hPhi, 0.0)
    assertEquals(1.0, c.hZ, 0.0)
    assertEquals(2.2, c.jacobianMagnitude, 0.0)

    val sOrigin = CoordinateTransforms.sphericalScaleFactors(0.0, 0.5 * PI)
    assertTrue(sOrigin.isSingular)
    assertEquals(0.0, sOrigin.jacobianMagnitude, 0.0)

    val sNorth = CoordinateTransforms.sphericalScaleFactors(4.0, 0.0)
    assertTrue(sNorth.isSingular)
    assertEquals(0.0, sNorth.hPhi, 0.0)
    assertEquals(0.0, sNorth.jacobianMagnitude, 0.0)

    val sSouth = CoordinateTransforms.sphericalScaleFactors(4.0, PI)
    assertTrue(sSouth.isSingular)
    assertPositiveZero(sSouth.hPhi)
    assertPositiveZero(sSouth.jacobianMagnitude)

    val theta = PI / 6.0 // sin(pi/6) = 0.5
    val sGen = CoordinateTransforms.sphericalScaleFactors(SphericalCoord(3.0, theta, 0.2))
    assertFalse(sGen.isSingular)
    assertEquals(1.0, sGen.hR, 0.0)
    assertEquals(3.0, sGen.hTheta, 0.0)
    assertEquals(3.0 * sin(theta), sGen.hPhi, 1e-15)
    assertEquals(9.0 * sin(theta), sGen.jacobianMagnitude, 1e-14)
    assertTrue(sGen.jacobianMagnitude > 0.0)

    // Overflowing Jacobian throws explicitly instead of silently returning Infinity.
    assertThrowsIllegalArgument { CoordinateTransforms.sphericalScaleFactors(1e200, 0.5 * PI) }
    assertThrowsIllegalArgument { CoordinateTransforms.polarScaleFactors(-1.0) }
    assertThrowsIllegalArgument { CoordinateTransforms.cylindricalScaleFactors(Double.NaN) }
    assertThrowsIllegalArgument { CoordinateTransforms.sphericalScaleFactors(1.0, PI + 1e-10) }
  }

  private fun buildAllOctants(): List<Vec3> {
    val xs = doubleArrayOf(1.2, -1.2)
    val ys = doubleArrayOf(2.3, -2.3)
    val zs = doubleArrayOf(3.4, -3.4)
    val result = mutableListOf<Vec3>()
    for (x in xs) {
      for (y in ys) {
        for (z in zs) {
          result.add(Vec3(x, y, z))
        }
      }
    }
    return result
  }
}
