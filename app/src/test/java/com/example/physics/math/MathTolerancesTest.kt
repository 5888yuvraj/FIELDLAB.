package com.example.physics.math

import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM unit tests for [MathTolerances]. */
class MathTolerancesTest {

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

  @Test
  fun test_validationHelpersAcceptValidAndRejectInvalid() {
    assertEquals(-3.5, MathTolerances.requireFinite(-3.5, "x"), 0.0)
    assertThrowsIllegalArgument { MathTolerances.requireFinite(Double.NaN, "x") }
    assertThrowsIllegalArgument { MathTolerances.requireFinite(Double.POSITIVE_INFINITY, "x") }
    assertThrowsIllegalArgument { MathTolerances.requireFinite(Double.NEGATIVE_INFINITY, "x") }

    assertEquals(1e-300, MathTolerances.requirePositive(1e-300, "p"), 0.0)
    assertThrowsIllegalArgument { MathTolerances.requirePositive(0.0, "p") }
    assertThrowsIllegalArgument { MathTolerances.requirePositive(-1e-12, "p") }
    assertThrowsIllegalArgument { MathTolerances.requirePositive(Double.NaN, "p") }
    assertThrowsIllegalArgument { MathTolerances.requirePositive(Double.POSITIVE_INFINITY, "p") }

    assertEquals(0.0, MathTolerances.requireNonNegative(0.0, "n"), 0.0)
    assertEquals(0.0, MathTolerances.requireNonNegative(-0.0, "n"), 0.0)
    assertThrowsIllegalArgument { MathTolerances.requireNonNegative(-1e-300, "n") }
    assertThrowsIllegalArgument { MathTolerances.requireNonNegative(Double.NaN, "n") }

    assertEquals(0.5, MathTolerances.requireInClosedRange(0.5, 0.0, 1.0, "u"), 0.0)
    assertEquals(0.0, MathTolerances.requireInClosedRange(0.0, 0.0, 1.0, "u"), 0.0)
    assertEquals(1.0, MathTolerances.requireInClosedRange(1.0, 0.0, 1.0, "u"), 0.0)
    assertThrowsIllegalArgument { MathTolerances.requireInClosedRange(-1e-15, 0.0, 1.0, "u") }
    assertThrowsIllegalArgument { MathTolerances.requireInClosedRange(1.0 + 1e-15, 0.0, 1.0, "u") }
    assertThrowsIllegalArgument { MathTolerances.requireInClosedRange(0.5, 1.0, 0.0, "u") }
  }

  @Test
  fun test_canonicalizeZeroClearsNegativeZeroSignBit() {
    assertPositiveZero(MathTolerances.canonicalizeZero(-0.0))
    assertPositiveZero(MathTolerances.canonicalizeZero(0.0))
    assertEquals(-1.0, MathTolerances.canonicalizeZero(-1.0), 0.0)
  }

  @Test
  fun test_degreeRadianConversionsAndRoundTrips() {
    val testDegrees = doubleArrayOf(-360.0, -270.0, -180.0, -90.0, 0.0, 30.0, 45.0, 60.0, 90.0, 180.0, 270.0, 360.0)
    for (deg in testDegrees) {
      val rad = MathTolerances.degreesToRadians(deg)
      assertEquals(deg * PI / 180.0, rad, 1e-15 * kotlin.math.max(1.0, kotlin.math.abs(rad)))
      val back = MathTolerances.radiansToDegrees(rad)
      assertEquals(deg, back, 1e-12 * kotlin.math.max(1.0, kotlin.math.abs(deg)))
    }
    assertPositiveZero(MathTolerances.degreesToRadians(-0.0))
    assertPositiveZero(MathTolerances.radiansToDegrees(-0.0))

    assertThrowsIllegalArgument { MathTolerances.degreesToRadians(Double.NaN) }
    assertThrowsIllegalArgument { MathTolerances.degreesToRadians(Double.POSITIVE_INFINITY) }
    assertThrowsIllegalArgument { MathTolerances.radiansToDegrees(Double.NaN) }
    assertThrowsIllegalArgument { MathTolerances.radiansToDegrees(Double.MAX_VALUE) }
  }

  @Test
  fun test_azimuthNormalizationAroundBoundariesAndLargeFiniteAngles() {
    assertPositiveZero(MathTolerances.normalizeAzimuthRad(0.0))
    assertPositiveZero(MathTolerances.normalizeAzimuthRad(-0.0))
    assertPositiveZero(MathTolerances.normalizeAzimuthRad(2.0 * PI))
    assertPositiveZero(MathTolerances.normalizeAzimuthRad(-2.0 * PI))

    assertEquals(PI, MathTolerances.normalizeAzimuthRad(PI), 0.0)
    assertEquals(PI, MathTolerances.normalizeAzimuthRad(-PI), 0.0)
    assertEquals(PI, MathTolerances.normalizeAzimuthRad(3.0 * PI), 1e-14)
    assertEquals(PI, MathTolerances.normalizeAzimuthRad(-3.0 * PI), 1e-14)

    val halfPi = 0.5 * PI
    assertEquals(halfPi, MathTolerances.normalizeAzimuthRad(halfPi + 4.0 * PI), 1e-14)
    assertEquals(-halfPi, MathTolerances.normalizeAzimuthRad(-halfPi - 4.0 * PI), 1e-14)

    val largeNorm = MathTolerances.normalizeAzimuthRad(1e100)
    assertTrue(largeNorm.isFinite() && largeNorm > -PI && largeNorm <= PI)

    assertThrowsIllegalArgument { MathTolerances.normalizeAzimuthRad(Double.NaN) }
    assertThrowsIllegalArgument { MathTolerances.normalizeAzimuthRad(Double.POSITIVE_INFINITY) }
    assertThrowsIllegalArgument { MathTolerances.normalizeAzimuthRad(Double.NEGATIVE_INFINITY) }
  }

  @Test
  fun test_zeroToTwoPiNormalizationHandlesEdgeCases() {
    assertPositiveZero(MathTolerances.normalizeAngleZeroToTwoPiRad(0.0))
    assertPositiveZero(MathTolerances.normalizeAngleZeroToTwoPiRad(-0.0))
    assertPositiveZero(MathTolerances.normalizeAngleZeroToTwoPiRad(2.0 * PI))
    assertPositiveZero(MathTolerances.normalizeAngleZeroToTwoPiRad(-2.0 * PI))
    assertPositiveZero(MathTolerances.normalizeAngleZeroToTwoPiRad(-1e-17))

    assertEquals(PI, MathTolerances.normalizeAngleZeroToTwoPiRad(-PI), 1e-15)
    assertEquals(PI, MathTolerances.normalizeAngleZeroToTwoPiRad(PI), 1e-15)
    assertEquals(1.5 * PI, MathTolerances.normalizeAngleZeroToTwoPiRad(-0.5 * PI), 1e-15)

    val tinyPos = MathTolerances.normalizeAngleZeroToTwoPiRad(-1e-12)
    assertTrue(tinyPos >= 0.0 && tinyPos < 2.0 * PI)
    assertEquals(2.0 * PI - 1e-12, tinyPos, 1e-15)

    assertThrowsIllegalArgument { MathTolerances.normalizeAngleZeroToTwoPiRad(Double.NaN) }
    assertThrowsIllegalArgument { MathTolerances.normalizeAngleZeroToTwoPiRad(Double.NEGATIVE_INFINITY) }
  }

  @Test
  fun test_domainPredicatesAndApproxEqual() {
    assertTrue(MathTolerances.isValidPolarAngleRad(0.0))
    assertTrue(MathTolerances.isValidPolarAngleRad(PI))
    assertFalse(MathTolerances.isValidPolarAngleRad(-1e-15))
    assertFalse(MathTolerances.isValidPolarAngleRad(PI + 1e-15))
    assertFalse(MathTolerances.isValidPolarAngleRad(Double.NaN))

    assertTrue(MathTolerances.isValidAzimuthRad(PI))
    assertFalse(MathTolerances.isValidAzimuthRad(-PI))
    assertTrue(MathTolerances.isValidAzimuthRad(-PI + 1e-15))
    assertFalse(MathTolerances.isValidAzimuthRad(Double.POSITIVE_INFINITY))

    assertTrue(MathTolerances.isApproxEqual(1.0e20, 1.0e20 * (1.0 + 5e-13), absTol = 0.0, relTol = 1e-12))
    assertFalse(MathTolerances.isApproxEqual(1.0e20, 1.0e20 * (1.0 + 5e-12), absTol = 0.0, relTol = 1e-12))
    assertFalse(MathTolerances.isApproxEqual(Double.NaN, 0.0))
    assertFalse(MathTolerances.isApproxEqual(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY))
    assertThrowsIllegalArgument { MathTolerances.isApproxEqual(1.0, 1.0, absTol = -1e-9) }
    assertThrowsIllegalArgument { MathTolerances.isApproxEqual(1.0, 1.0, relTol = Double.NaN) }
  }
}
