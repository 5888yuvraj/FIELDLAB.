package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM unit tests for [CurvilinearFrames]. */
class CurvilinearFramesTest {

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

  private fun assertVec2Close(expected: Vec2, actual: Vec2, tol: Double) {
    assertEquals("x mismatch", expected.x, actual.x, tol)
    assertEquals("y mismatch", expected.y, actual.y, tol)
  }

  private fun assertVec3Close(expected: Vec3, actual: Vec3, tol: Double) {
    assertEquals("x mismatch", expected.x, actual.x, tol)
    assertEquals("y mismatch", expected.y, actual.y, tol)
    assertEquals("z mismatch", expected.z, actual.z, tol)
  }

  @Test
  fun test_polarBasisOrthonormalityOrientationAndQuadrants() {
    val angles = doubleArrayOf(0.0, PI / 6.0, 0.5 * PI, 0.75 * PI, PI, -PI, -0.5 * PI, -PI / 3.0)
    for (theta in angles) {
      val basis = CurvilinearFrames.polarBasis(theta)
      assertEquals(1.0, basis.eR.magnitude(), 1e-15)
      assertEquals(1.0, basis.eTheta.magnitude(), 1e-15)
      assertEquals(0.0, basis.eR.dot(basis.eTheta), 1e-15)
      assertEquals(1.0, basis.eR.cross2D(basis.eTheta), 1e-15)
    }

    // Exact π and -π must produce identical clean axes with no sin(π) drift.
    val atPi = CurvilinearFrames.polarBasis(PI)
    val atNegPi = CurvilinearFrames.polarBasis(-PI)
    assertEquals(atPi, atNegPi)
    assertEquals(-1.0, atPi.eR.x, 0.0)
    assertPositiveZero(atPi.eR.y)
    assertPositiveZero(atPi.eTheta.x)
    assertEquals(-1.0, atPi.eTheta.y, 0.0)

    // Origin singularity.
    assertTrue(CurvilinearFrames.polarBasisAt(Vec2(0.0, -0.0)) is PolarBasisResult.Origin)

    // Quadrant point-based evaluation.
    val pts = listOf(Vec2(2.0, 3.0), Vec2(-2.0, 3.0), Vec2(-2.0, -3.0), Vec2(2.0, -3.0))
    for (p in pts) {
      val res = CurvilinearFrames.polarBasisAt(p) as PolarBasisResult.Defined
      val rUnit = p.normalizedOrNull()!!
      assertVec2Close(rUnit, res.basis.eR, 1e-15)
      assertEquals(1.0, res.basis.eR.cross2D(res.basis.eTheta), 1e-15)
    }
  }

  @Test
  fun test_cylindricalBasisOrthonormalityOrientationAndAxisSingularity() {
    val phis = doubleArrayOf(0.0, 0.4, 0.5 * PI, 2.1, PI, -PI, -1.7, -0.3)
    for (phi in phis) {
      val b = CurvilinearFrames.cylindricalBasis(phi)
      assertEquals(1.0, b.eRho.magnitude(), 1e-15)
      assertEquals(1.0, b.ePhi.magnitude(), 1e-15)
      assertEquals(Vec3.UNIT_Z, b.eZ)
      assertEquals(0.0, b.eRho.dot(b.ePhi), 1e-15)
      assertEquals(0.0, b.eRho.dot(b.eZ), 0.0)
      assertEquals(0.0, b.ePhi.dot(b.eZ), 0.0)
      assertVec3Close(b.eZ, b.eRho.cross(b.ePhi), 1e-15)
    }

    assertTrue(CurvilinearFrames.cylindricalBasisAt(Vec3(0.0, -0.0, 5.0)) is CylindricalBasisResult.OnZAxis)
    assertTrue(CurvilinearFrames.cylindricalBasisAt(Vec3.ZERO) is CylindricalBasisResult.OnZAxis)

    val octant = CurvilinearFrames.cylindricalBasisAt(Vec3(-3.0, 4.0, -2.0)) as CylindricalBasisResult.Defined
    assertVec3Close(Vec3(-0.6, 0.8, 0.0), octant.basis.eRho, 1e-15)
    assertVec3Close(Vec3(-0.8, -0.6, 0.0), octant.basis.ePhi, 1e-15)
  }

  @Test
  fun test_sphericalBasisOrthonormalityOrientationAndSingularities() {
    // Exact origin and polar axis singularities: never fabricate azimuth basis vectors.
    assertTrue(CurvilinearFrames.sphericalBasisAt(Vec3.ZERO) is SphericalBasisResult.Origin)
    val north = CurvilinearFrames.sphericalBasisAt(Vec3(0.0, 0.0, 4.0))
    assertTrue(north is SphericalBasisResult.OnPolarAxis)
    assertEquals(0.0, (north as SphericalBasisResult.OnPolarAxis).thetaRad, 0.0)

    val south = CurvilinearFrames.sphericalBasisAt(Vec3(0.0, -0.0, -4.0))
    assertTrue(south is SphericalBasisResult.OnPolarAxis)
    assertEquals(PI, (south as SphericalBasisResult.OnPolarAxis).thetaRad, 0.0)

    assertTrue(CurvilinearFrames.sphericalBasis(0.0, 0.7) is SphericalBasisResult.OnPolarAxis)
    assertTrue(CurvilinearFrames.sphericalBasis(PI, -1.2) is SphericalBasisResult.OnPolarAxis)

    // Verify all 8 octants + equatorial points.
    val thetas = doubleArrayOf(0.2, PI / 4.0, 0.5 * PI, 0.75 * PI, PI - 0.2)
    val phis = doubleArrayOf(-2.5, -0.5 * PI, 0.0, 0.7, PI)
    for (theta in thetas) {
      for (phi in phis) {
        val b = (CurvilinearFrames.sphericalBasis(theta, phi) as SphericalBasisResult.Defined).basis
        assertEquals(1.0, b.eR.magnitude(), 1e-15)
        assertEquals(1.0, b.eTheta.magnitude(), 1e-15)
        assertEquals(1.0, b.ePhi.magnitude(), 1e-15)
        assertEquals(0.0, b.eR.dot(b.eTheta), 1e-15)
        assertEquals(0.0, b.eR.dot(b.ePhi), 1e-15)
        assertEquals(0.0, b.eTheta.dot(b.ePhi), 1e-15)
        assertVec3Close(b.ePhi, b.eR.cross(b.eTheta), 1e-15)
        assertVec3Close(b.eR, b.eTheta.cross(b.ePhi), 1e-15)
        assertVec3Close(b.eTheta, b.ePhi.cross(b.eR), 1e-15)
      }
    }

    // Invalid polar angle outside [0, π].
    assertThrowsIllegalArgument { CurvilinearFrames.sphericalBasis(-1e-15, 0.0) }
    assertThrowsIllegalArgument { CurvilinearFrames.sphericalBasis(PI + 1e-15, 0.0) }
    assertThrowsIllegalArgument { SphericalBasisResult.OnPolarAxis(0.5 * PI) }
  }

  @Test
  fun test_componentRoundTripsAndNormPreservationAcrossScales() {
    val scales = doubleArrayOf(1e-100, 1.0, 1e100)
    val pBasis = CurvilinearFrames.polarBasis(1.13)
    val cBasis = CurvilinearFrames.cylindricalBasis(-2.05)
    val sBasis = (CurvilinearFrames.sphericalBasis(0.92, 2.31) as SphericalBasisResult.Defined).basis

    for (scale in scales) {
      val v2 = Vec2(1.7 * scale, -2.3 * scale)
      val pComp = CurvilinearFrames.vecToPolarComponents(v2, pBasis)
      assertEquals(v2.magnitude(), hypot(pComp.r, pComp.theta), v2.magnitude() * 1e-14)
      val v2Back = CurvilinearFrames.polarComponentsToVec2(pComp, pBasis)
      assertVec2Close(v2, v2Back, max(1e-150, v2.magnitude() * 1e-14))

      val v3 = Vec3(-1.4 * scale, 2.1 * scale, -0.8 * scale)
      val cComp = CurvilinearFrames.vecToCylindricalComponents(v3, cBasis)
      assertEquals(v3.magnitude(), Vec3(cComp.rho, cComp.phi, cComp.z).magnitude(), v3.magnitude() * 1e-14)
      val v3FromCyl = CurvilinearFrames.cylindricalComponentsToVec3(cComp, cBasis)
      assertVec3Close(v3, v3FromCyl, max(1e-150, v3.magnitude() * 1e-14))

      val sComp = CurvilinearFrames.vecToSphericalComponents(v3, sBasis)
      assertEquals(v3.magnitude(), Vec3(sComp.r, sComp.theta, sComp.phi).magnitude(), v3.magnitude() * 1e-14)
      val v3FromSph = CurvilinearFrames.sphericalComponentsToVec3(sComp, sBasis)
      assertVec3Close(v3, v3FromSph, max(1e-150, v3.magnitude() * 1e-14))
    }

    // Verify exact spherical component ordering (r, theta, phi) at the equator.
    // Note: binary64 0.5 * PI satisfies cos(0.5 * PI) ≈ 6.12e-17, so use 1e-15 tolerance.
    val eqBasis = (CurvilinearFrames.sphericalBasis(0.5 * PI, 0.0) as SphericalBasisResult.Defined).basis
    val eqX = CurvilinearFrames.vecToSphericalComponents(Vec3.UNIT_X, eqBasis)
    assertEquals(1.0, eqX.r, 1e-15)
    assertEquals(0.0, eqX.theta, 1e-15)
    assertEquals(0.0, eqX.phi, 1e-15)
    val eqY = CurvilinearFrames.vecToSphericalComponents(Vec3.UNIT_Y, eqBasis)
    assertEquals(0.0, eqY.r, 1e-15)
    assertEquals(0.0, eqY.theta, 1e-15)
    assertEquals(1.0, eqY.phi, 1e-15)
    assertVec3Close(
      Vec3(0.0, 0.0, -1.0),
      CurvilinearFrames.sphericalComponentsToVec3(SphericalComponents(0.0, 1.0, 0.0), eqBasis),
      1e-15,
    )
  }

  @Test
  fun test_nonFiniteInputRejection() {
    val pBasis = CurvilinearFrames.polarBasis(0.5)
    val cBasis = CurvilinearFrames.cylindricalBasis(0.5)
    val sBasis = (CurvilinearFrames.sphericalBasis(0.8, 0.5) as SphericalBasisResult.Defined).basis

    assertThrowsIllegalArgument { CurvilinearFrames.polarBasis(Double.NaN) }
    assertThrowsIllegalArgument { CurvilinearFrames.cylindricalBasis(Double.POSITIVE_INFINITY) }
    assertThrowsIllegalArgument { CurvilinearFrames.sphericalBasis(Double.NaN, 0.0) }
    assertThrowsIllegalArgument { CurvilinearFrames.polarBasisAt(Vec2(Double.NaN, 1.0)) }
    assertThrowsIllegalArgument { CurvilinearFrames.cylindricalBasisAt(Vec3(1.0, Double.NEGATIVE_INFINITY, 0.0)) }
    assertThrowsIllegalArgument { CurvilinearFrames.sphericalBasisAt(Vec3(0.0, 0.0, Double.NaN)) }

    assertThrowsIllegalArgument { CurvilinearFrames.vecToPolarComponents(Vec2(Double.NaN, 0.0), pBasis) }
    assertThrowsIllegalArgument { CurvilinearFrames.polarComponentsToVec2(PolarComponents(Double.POSITIVE_INFINITY, 0.0), pBasis) }
    assertThrowsIllegalArgument { CurvilinearFrames.vecToCylindricalComponents(Vec3(0.0, Double.NaN, 0.0), cBasis) }
    assertThrowsIllegalArgument { CurvilinearFrames.cylindricalComponentsToVec3(CylindricalComponents(1.0, Double.NaN, 0.0), cBasis) }
    assertThrowsIllegalArgument { CurvilinearFrames.vecToSphericalComponents(Vec3(0.0, 0.0, Double.POSITIVE_INFINITY), sBasis) }
    assertThrowsIllegalArgument { CurvilinearFrames.sphericalComponentsToVec3(SphericalComponents(1.0, 0.0, Double.NEGATIVE_INFINITY), sBasis) }
  }
}
