package com.example.physics.optics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.sin

class Batch43OpticsPhysicsTest {

  @Test
  fun reflectionLaws_enforcesSpecularEqualityAndDeviation() {
    val result = ReflectionLawsEngine.solve(
      ReflectionLawsParams(incidenceAngleDeg = 35.0, surfaceTiltDeg = 12.0, rayLengthMeters = 1.5),
    )

    assertEquals(35.0, result.incidenceAngleDeg, 1e-9)
    assertEquals(35.0, result.reflectionAngleDeg, 1e-6)
    assertEquals(0.0, result.specularResidualDeg, 1e-6)
    assertEquals(55.0, result.glancingAngleDeg, 1e-9)
    assertEquals(110.0, result.deviationAngleDeg, 1e-9)
    assertEquals(24.0, result.rayRotationFromTiltDeg, 1e-9)
    assertEquals(3.0, result.totalPathLengthMeters, 1e-9)
    assertFalse(result.isNormalIncidence)
    assertFalse(result.isGrazingIncidence)

    val normal = ReflectionLawsEngine.solve(ReflectionLawsParams(incidenceAngleDeg = 0.0))
    assertTrue(normal.isNormalIncidence)
    assertEquals(180.0, normal.deviationAngleDeg, 1e-9)
  }

  @Test
  fun planeMirror_selfViewRequiresExactlyHalfObjectHeight() {
    val result = PlaneMirrorEngine.solve(
      PlaneMirrorParams(
        objectDistanceM = 2.0,
        objectHeightM = 1.8,
        observerDistanceM = 2.0,
        eyeHeightM = 1.66,
      ),
    )

    assertTrue(result.isVirtual)
    assertTrue(result.isUpright)
    assertTrue(result.isLaterallyInverted)
    assertTrue(result.isSelfView)
    assertEquals(-2.0, result.imageDistanceSignedM, 1e-9)
    assertEquals(1.0, result.magnification, 1e-9)
    assertEquals(4.0, result.objectToImageSeparationM, 1e-9)
    assertEquals(0.9, result.minimumMirrorHeightM, 1e-9)
    assertEquals(result.halfObjectHeightM, result.minimumMirrorHeightM, 1e-9)

    // For a closer observer (d_e < d_o), required mirror height is smaller than h_o / 2.
    val closer = PlaneMirrorEngine.solve(
      PlaneMirrorParams(
        objectDistanceM = 3.0,
        objectHeightM = 1.8,
        observerDistanceM = 1.0,
        eyeHeightM = 1.6,
      ),
    )
    assertFalse(closer.isSelfView)
    assertTrue(closer.minimumMirrorHeightM < closer.halfObjectHeightM)
    assertEquals(0.45, closer.minimumMirrorHeightM, 1e-9)
  }

  @Test
  fun sphericalMirror_coversAllConcaveAndConvexRegimes() {
    // Concave d_o > 2f -> real, inverted, diminished.
    val dim = SphericalMirrorEngine.solve(
      SphericalMirrorParams(SphericalMirrorType.CONCAVE, focalLengthMagnitudeM = 0.5, objectDistanceM = 1.5, objectHeightM = 0.4),
    )
    assertEquals(SphericalImageRegime.REAL_INVERTED_DIMINISHED, dim.regime)
    assertEquals(0.75, dim.imageDistanceSignedM!!, 1e-9)
    assertEquals(-0.5, dim.magnification!!, 1e-9)

    // Concave d_o == 2f -> real, inverted, 1:1.
    val same = SphericalMirrorEngine.solve(
      SphericalMirrorParams(SphericalMirrorType.CONCAVE, focalLengthMagnitudeM = 0.5, objectDistanceM = 1.0, objectHeightM = 0.4),
    )
    assertEquals(SphericalImageRegime.REAL_INVERTED_SAME_SIZE, same.regime)
    assertEquals(1.0, same.imageDistanceSignedM!!, 1e-9)
    assertEquals(-1.0, same.magnification!!, 1e-9)

    // Concave d_o == f -> at infinity.
    val inf = SphericalMirrorEngine.solve(
      SphericalMirrorParams(SphericalMirrorType.CONCAVE, focalLengthMagnitudeM = 0.5, objectDistanceM = 0.5, objectHeightM = 0.4),
    )
    assertTrue(inf.isAtInfinity)
    assertNull(inf.imageDistanceSignedM)
    assertEquals(SphericalImageRegime.AT_INFINITY, inf.regime)

    // Concave d_o < f -> virtual, upright, magnified.
    val virtMag = SphericalMirrorEngine.solve(
      SphericalMirrorParams(SphericalMirrorType.CONCAVE, focalLengthMagnitudeM = 0.5, objectDistanceM = 0.25, objectHeightM = 0.3),
    )
    assertEquals(SphericalImageRegime.VIRTUAL_UPRIGHT_MAGNIFIED, virtMag.regime)
    assertEquals(-0.5, virtMag.imageDistanceSignedM!!, 1e-9)
    assertEquals(2.0, virtMag.magnification!!, 1e-9)

    // Convex -> always virtual, upright, diminished.
    val convex = SphericalMirrorEngine.solve(
      SphericalMirrorParams(SphericalMirrorType.CONVEX, focalLengthMagnitudeM = 0.5, objectDistanceM = 1.0, objectHeightM = 0.4),
    )
    assertEquals(SphericalImageRegime.VIRTUAL_UPRIGHT_DIMINISHED, convex.regime)
    assertEquals(-1.0 / 3.0, convex.imageDistanceSignedM!!, 1e-9)
    assertEquals(1.0 / 3.0, convex.magnification!!, 1e-9)
  }

  @Test
  fun snellsLaw_satisfiesInvariantAndFresnelConservationAndTir() {
    val result = SnellsLawEngine.solve(
      SnellsLawParams(
        n1 = OpticalMediaCatalog.AIR.refractiveIndex,
        n2 = OpticalMediaCatalog.CROWN_GLASS.refractiveIndex,
        incidenceAngleDeg = 40.0,
        vacuumWavelengthNm = 589.0,
      ),
    )

    assertEquals(RefractionRegime.TOWARD_NORMAL, result.regime)
    assertFalse(result.isTotalInternalReflection)
    val t2 = result.refractedAngleDeg!!
    val lhs = result.n1 * sin(result.incidenceAngleDeg * PI / 180.0)
    val rhs = result.n2 * sin(t2 * PI / 180.0)
    assertEquals(lhs, rhs, 1e-9)
    assertEquals(1.0, result.fresnelReflectance + result.fresnelTransmittance, 1e-12)
    assertEquals(result.speed1MPerS / result.speed2MPerS, result.n2 / result.n1, 1e-9)
    assertEquals(result.wavelength1Nm / result.wavelength2Nm, result.n2 / result.n1, 1e-9)

    // Glass -> Air past critical angle triggers TIR.
    val tir = SnellsLawEngine.solve(
      SnellsLawParams(
        n1 = OpticalMediaCatalog.CROWN_GLASS.refractiveIndex,
        n2 = OpticalMediaCatalog.AIR.refractiveIndex,
        incidenceAngleDeg = 55.0,
      ),
    )
    assertTrue(tir.isTotalInternalReflection)
    assertNull(tir.refractedAngleDeg)
    assertEquals(1.0, tir.fresnelReflectance, 1e-12)
    assertEquals(0.0, tir.fresnelTransmittance, 1e-12)
  }

  @Test
  fun criticalAngle_detectsThresholdNoCriticalCaseAndEvanescentDepth() {
    val n1 = OpticalMediaCatalog.CROWN_GLASS.refractiveIndex
    val n2 = OpticalMediaCatalog.AIR.refractiveIndex
    val expectedTc = asin(n2 / n1) * 180.0 / PI

    val sub = CriticalAngleEngine.solve(CriticalAngleParams(n1 = n1, n2 = n2, incidenceAngleDeg = 25.0))
    assertEquals(CriticalAngleRegime.SUBCRITICAL_TRANSMITTED, sub.regime)
    assertEquals(expectedTc, sub.criticalAngleDeg!!, 1e-6)
    assertNull(sub.evanescentPenetrationDepthNm)
    assertEquals(90, sub.sweep.size)

    val tir = CriticalAngleEngine.solve(CriticalAngleParams(n1 = n1, n2 = n2, incidenceAngleDeg = 60.0))
    assertEquals(CriticalAngleRegime.TOTAL_INTERNAL_REFLECTION, tir.regime)
    assertEquals(1.0, tir.fresnelReflectance, 1e-12)
    val depth = tir.evanescentPenetrationDepthNm
    assertNotNull(depth)
    assertTrue(depth!! > 50.0 && depth < 1000.0)

    val noCrit = CriticalAngleEngine.solve(CriticalAngleParams(n1 = 1.0003, n2 = 1.52, incidenceAngleDeg = 45.0))
    assertEquals(CriticalAngleRegime.NO_CRITICAL_ANGLE, noCrit.regime)
    assertNull(noCrit.criticalAngleDeg)
    assertTrue(abs(noCrit.indexRatioN2OverN1 - 1.52 / 1.0003) < 1e-9)
  }
}
