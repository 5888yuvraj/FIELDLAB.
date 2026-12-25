package com.example.physics.math

import com.example.physics.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM unit tests for [Vec3] and non-invasive [Vec2] extensions. */
class Vec3AndVec2OpsTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    try {
      block()
      throw AssertionError("Expected IllegalArgumentException but none was thrown")
    } catch (_: IllegalArgumentException) {
      // Expected.
    }
  }

  private fun assertVec3Close(expected: Vec3, actual: Vec3, tol: Double) {
    assertEquals("x mismatch", expected.x, actual.x, tol)
    assertEquals("y mismatch", expected.y, actual.y, tol)
    assertEquals("z mismatch", expected.z, actual.z, tol)
  }

  private fun assertVec2Close(expected: Vec2, actual: Vec2, tol: Double) {
    assertEquals("x mismatch", expected.x, actual.x, tol)
    assertEquals("y mismatch", expected.y, actual.y, tol)
  }

  @Test
  fun test_zeroVectorBehavior() {
    assertEquals(0.0, Vec3.ZERO.magnitude(), 0.0)
    assertEquals(0.0, Vec3.ZERO.magnitudeSquared(), 0.0)
    assertNull(Vec3.ZERO.normalizedOrNull())
    assertNull(Vec3.ZERO.angleBetweenOrNull(Vec3.UNIT_X))
    assertNull(Vec3.UNIT_X.angleBetweenOrNull(Vec3.ZERO))
    assertNull(Vec3.UNIT_X.projectOntoOrNull(Vec3.ZERO))
    assertNull(Vec3.UNIT_X.rejectFromOrNull(Vec3.ZERO))
    assertVec3Close(Vec3.ZERO, Vec3.ZERO.projectOntoOrNull(Vec3.UNIT_X)!!, 0.0)
    assertVec3Close(Vec3.ZERO, Vec3.ZERO.rejectFromOrNull(Vec3.UNIT_X)!!, 0.0)
  }

  @Test
  fun test_unitBasisIdentitiesAndCrossOrientation() {
    assertEquals(1.0, Vec3.UNIT_X.magnitude(), 0.0)
    assertEquals(1.0, Vec3.UNIT_Y.magnitude(), 0.0)
    assertEquals(1.0, Vec3.UNIT_Z.magnitude(), 0.0)

    assertEquals(1.0, Vec3.UNIT_X.dot(Vec3.UNIT_X), 0.0)
    assertEquals(0.0, Vec3.UNIT_X.dot(Vec3.UNIT_Y), 0.0)
    assertEquals(0.0, Vec3.UNIT_Y.dot(Vec3.UNIT_Z), 0.0)
    assertEquals(0.0, Vec3.UNIT_Z.dot(Vec3.UNIT_X), 0.0)

    assertEquals(Vec3.UNIT_Z, Vec3.UNIT_X.cross(Vec3.UNIT_Y))
    assertEquals(Vec3.UNIT_X, Vec3.UNIT_Y.cross(Vec3.UNIT_Z))
    assertEquals(Vec3.UNIT_Y, Vec3.UNIT_Z.cross(Vec3.UNIT_X))
    assertEquals(-Vec3.UNIT_Z, Vec3.UNIT_Y.cross(Vec3.UNIT_X))
    assertEquals(Vec3.ZERO, -Vec3.ZERO)
    assertEquals(Vec2(0.0, 0.0), -Vec2(0.0, 0.0))
    assertEquals(1.0, Vec3.UNIT_X.scalarTriple(Vec3.UNIT_Y, Vec3.UNIT_Z), 0.0)
  }

  @Test
  fun test_magnitudeAndNormalizationAtExtremeScales() {
    val large = Vec3(1e300, 1e300, 1e300)
    val expectedLargeMag = sqrt(3.0) * 1e300
    assertTrue(large.magnitude().isFinite())
    assertEquals(expectedLargeMag, large.magnitude(), expectedLargeMag * 1e-15)

    val unitFromLarge = large.normalizedOrNull()
    assertNotNull(unitFromLarge)
    val invSqrt3 = 1.0 / sqrt(3.0)
    assertVec3Close(Vec3(invSqrt3, invSqrt3, invSqrt3), unitFromLarge!!, 1e-15)
    assertEquals(1.0, unitFromLarge.magnitude(), 1e-15)

    val small = Vec3(1e-200, 1e-200, 1e-200)
    val expectedSmallMag = sqrt(3.0) * 1e-200
    assertTrue(small.magnitude() > 0.0 && small.magnitude().isFinite())
    assertEquals(expectedSmallMag, small.magnitude(), expectedSmallMag * 1e-15)

    val unitFromSmall = small.normalizedOrNull()
    assertNotNull(unitFromSmall)
    assertVec3Close(Vec3(invSqrt3, invSqrt3, invSqrt3), unitFromSmall!!, 1e-15)

    val nearMinNormal = Vec3(MathTolerances.MIN_NORMAL_DOUBLE, -MathTolerances.MIN_NORMAL_DOUBLE, 0.0)
    val unitFromMin = nearMinNormal.normalizedOrNull()
    assertNotNull(unitFromMin)
    val invSqrt2 = 1.0 / sqrt(2.0)
    assertVec3Close(Vec3(invSqrt2, -invSqrt2, 0.0), unitFromMin!!, 1e-15)

    // True magnitude exceeds Double.MAX_VALUE -> honest +Infinity, NOT silently zero.
    val unrepresentable = Vec3(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE)
    assertTrue(unrepresentable.magnitude().isInfinite() && unrepresentable.magnitude() > 0.0)
    assertNotNull(unrepresentable.normalizedOrNull())
    assertEquals(1.0, unrepresentable.normalizedOrNull()!!.magnitude(), 1e-15)
  }

  @Test
  fun test_angleBetweenParallelAntiparallelOrthogonalAndNearParallel() {
    val a = Vec3(1.2, -3.4, 5.6)
    assertEquals(0.0, a.angleBetweenOrNull(a * 4.5)!!, 1e-15)
    assertEquals(PI, a.angleBetweenOrNull(a * -2.25)!!, 1e-15)
    assertEquals(0.5 * PI, Vec3(1.0, 2.0, 0.0).angleBetweenOrNull(Vec3(-2.0, 1.0, 0.0))!!, 1e-15)

    // Near-parallel angle where acos(dot / (|a||b|)) loses half its digits.
    val eps = 1e-12
    val v1 = Vec3(1.0, 0.0, 0.0)
    val v2 = Vec3(1.0, eps, 0.0)
    assertEquals(eps, v1.angleBetweenOrNull(v2)!!, 1e-15)
    val vAnti = Vec3(-1.0, eps, 0.0)
    assertEquals(PI - eps, v1.angleBetweenOrNull(vAnti)!!, 1e-15)

    // Extreme scale angle remains accurate because operands normalize first.
    val hugeA = Vec3(1e250, 0.0, 0.0)
    val tinyB = Vec3(0.0, 1e-250, 0.0)
    assertEquals(0.5 * PI, hugeA.angleBetweenOrNull(tinyB)!!, 1e-15)
  }

  @Test
  fun test_crossProductIdentitiesLagrangeAndScalarTriple() {
    val a = Vec3(2.3, -1.7, 4.1)
    val b = Vec3(-0.9, 3.2, -1.4)
    val c = Vec3(1.5, 2.8, 0.6)

    val ab = a.cross(b)
    val ba = b.cross(a)
    assertVec3Close(-ba, ab, 1e-14)
    assertEquals(0.0, ab.dot(a), 1e-13)
    assertEquals(0.0, ab.dot(b), 1e-13)

    // Lagrange identity: |a × b|² + (a · b)² = |a|² |b|²
    val lhs = ab.magnitudeSquared() + a.dot(b) * a.dot(b)
    val rhs = a.magnitudeSquared() * b.magnitudeSquared()
    assertEquals(rhs, lhs, rhs * 1e-14)

    // Cyclic invariance of scalar triple product: a·(b×c) = b·(c×a) = c·(a×b)
    val st1 = a.scalarTriple(b, c)
    val st2 = b.scalarTriple(c, a)
    val st3 = c.scalarTriple(a, b)
    assertEquals(st1, st2, abs(st1) * 1e-14)
    assertEquals(st1, st3, abs(st1) * 1e-14)
    assertEquals(-st1, a.scalarTriple(c, b), abs(st1) * 1e-14)
  }

  @Test
  fun test_projectionRejectionAndDistance() {
    val v = Vec3(3.0, 4.0, 5.0)
    val onto = Vec3(2.0, 0.0, 0.0)
    val proj = v.projectOntoOrNull(onto)!!
    val rej = v.rejectFromOrNull(onto)!!

    assertVec3Close(Vec3(3.0, 0.0, 0.0), proj, 1e-15)
    assertVec3Close(Vec3(0.0, 4.0, 5.0), rej, 1e-15)
    assertVec3Close(v, proj + rej, 1e-15)
    assertEquals(0.0, proj.dot(rej), 1e-15)

    // Scale invariance of onto vector even at 1e250.
    val projHugeOnto = v.projectOntoOrNull(Vec3(1e250, 0.0, 0.0))!!
    assertVec3Close(Vec3(3.0, 0.0, 0.0), projHugeOnto, 1e-15)

    assertEquals(5.0, Vec3(1.0, 2.0, 3.0).distanceTo(Vec3(1.0, 5.0, 7.0)), 1e-15)
    assertEquals(0.0, v.distanceTo(v), 0.0)
  }

  @Test
  fun test_scalarDivisionAndNonFiniteHandling() {
    val v = Vec3(4.0, -6.0, 8.0)
    assertVec3Close(Vec3(2.0, -3.0, 4.0), v / 2.0, 0.0)
    assertVec3Close(v, 2.0 * (v / 2.0), 0.0)
    assertThrowsIllegalArgument { v / 0.0 }
    assertThrowsIllegalArgument { v / Double.NaN }
    assertThrowsIllegalArgument { v / Double.POSITIVE_INFINITY }

    assertNull(v.dividedByOrNull(0.0))
    assertNull(v.dividedByOrNull(Double.NaN))
    assertNull(Vec3(Double.MAX_VALUE, 0.0, 0.0).dividedByOrNull(0.5))

    val nanVec = Vec3(Double.NaN, 1.0, 2.0)
    val infVec = Vec3(Double.POSITIVE_INFINITY, 0.0, 0.0)
    assertFalse(nanVec.isFinite())
    assertFalse(infVec.isFinite())
    assertTrue(nanVec.magnitude().isNaN())
    assertTrue(infVec.magnitude().isNaN())
    assertNull(nanVec.normalizedOrNull())
    assertNull(infVec.normalizedOrNull())
    assertNull(nanVec.angleBetweenOrNull(Vec3.UNIT_X))
    assertNull(nanVec.projectOntoOrNull(Vec3.UNIT_X))
    assertNull(Vec3.UNIT_X.projectOntoOrNull(infVec))
    assertNull(nanVec.rejectFromOrNull(Vec3.UNIT_X))

    // Unrepresentable overflow in projection returns null rather than silently clamping.
    assertNull(Vec3(Double.MAX_VALUE, Double.MAX_VALUE, 0.0).projectOntoOrNull(Vec3(1.0, 1.0, 0.0)))
  }

  @Test
  fun test_vec2ExtensionsAndBridgeInteroperability() {
    val a = Vec2(3.0, 4.0)
    val b = Vec2(-4.0, 3.0)

    assertVec2Close(Vec2(-1.0, 7.0), a + b, 0.0)
    assertVec2Close(Vec2(7.0, 1.0), a - b, 0.0)
    assertVec2Close(Vec2(-3.0, -4.0), -a, 0.0)
    assertVec2Close(Vec2(6.0, 8.0), a * 2.0, 0.0)
    assertVec2Close(Vec2(6.0, 8.0), 2.0 * a, 0.0)
    assertEquals(0.0, a.dot(b), 0.0)
    assertEquals(25.0, a.cross2D(b), 0.0)
    assertEquals(Vec3.UNIT_Z.z * a.cross2D(b), a.toVec3().cross(b.toVec3()).z, 0.0)
    assertEquals(sqrt(50.0), a.distanceTo(b), 1e-14)

    assertVec2Close(Vec2(0.6, 0.8), a.normalizedOrNull()!!, 1e-15)
    assertNull(Vec2(0.0, 0.0).normalizedOrNull())
    assertNull(Vec2(Double.NaN, 1.0).normalizedOrNull())
    assertEquals(0.5 * PI, a.angleBetweenOrNull(b)!!, 1e-15)
    assertEquals(1e-12, Vec2(1.0, 0.0).angleBetweenOrNull(Vec2(1.0, 1e-12))!!, 1e-15)
    assertEquals(PI - 1e-12, Vec2(1.0, 0.0).angleBetweenOrNull(Vec2(-1.0, 1e-12))!!, 1e-15)

    val huge2 = Vec2(1e300, 1e300)
    val invSqrt2 = 1.0 / sqrt(2.0)
    assertVec2Close(Vec2(invSqrt2, invSqrt2), huge2.normalizedOrNull()!!, 1e-15)

    val proj = a.projectOntoOrNull(Vec2(5.0, 0.0))!!
    val rej = a.rejectFromOrNull(Vec2(5.0, 0.0))!!
    assertVec2Close(Vec2(3.0, 0.0), proj, 1e-15)
    assertVec2Close(Vec2(0.0, 4.0), rej, 1e-15)
    assertNull(a.projectOntoOrNull(Vec2(0.0, 0.0)))

    val v3 = a.toVec3(z = -2.5)
    assertEquals(Vec3(3.0, 4.0, -2.5), v3)
    assertEquals(a, v3.xy())
  }
}
