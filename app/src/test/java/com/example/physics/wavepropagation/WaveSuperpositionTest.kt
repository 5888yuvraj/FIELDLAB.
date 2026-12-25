package com.example.physics.wavepropagation

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs

/**
 * Pure JVM tests for Stage 6O [TravelingGaussianPulse] and [WaveSuperposition].
 */
class WaveSuperpositionTest {

  private fun params(
    bc: WaveBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
    length: Double = 2.0,
    tension: Double = 20.0,
    mu: Double = 0.5,
    gridPoints: Int = 101,
  ) = WaveStringParameters(length, tension, mu, gridPoints, bc)

  private fun assertThrowsIae(label: String, block: () -> Unit) {
    try {
      block()
      fail("Expected IllegalArgumentException for $label")
    } catch (_: IllegalArgumentException) {
      // expected
    }
  }

  @Test
  fun test01_twoStateDisplacementAddition() {
    val p = params()
    val s1 = TravelingGaussianPulse(0.04, 0.7, 0.10, WavePropagationDirection.RIGHT).toInitialState(p)
    val s2 = TravelingGaussianPulse(-0.025, 1.1, 0.12, WavePropagationDirection.LEFT).toInitialState(p)
    val sum = WaveSuperposition.combine(p, listOf(s1, s2))
    for (i in 0 until p.gridPointCount) {
      assertEquals(s1.displacementAt(i) + s2.displacementAt(i), sum.displacementAt(i), 1e-15)
    }
  }

  @Test
  fun test02_twoStateVelocityAddition() {
    val p = params()
    val s1 = TravelingGaussianPulse(0.04, 0.7, 0.10, WavePropagationDirection.RIGHT).toInitialState(p)
    val s2 = TravelingGaussianPulse(-0.025, 1.1, 0.12, WavePropagationDirection.LEFT).toInitialState(p)
    val sum = WaveSuperposition.combine(p, listOf(s1, s2))
    for (i in 0 until p.gridPointCount) {
      assertEquals(s1.velocityAt(i) + s2.velocityAt(i), sum.velocityAt(i), 1e-15)
    }
  }

  @Test
  fun test03_threeAndFourComponentSuperposition() {
    val p = params()
    val s1 = TravelingGaussianPulse(0.03, 0.4, 0.08, WavePropagationDirection.RIGHT).toInitialState(p)
    val s2 = TravelingGaussianPulse(-0.02, 0.8, 0.09, WavePropagationDirection.LEFT).toInitialState(p)
    val s3 = TravelingGaussianPulse(0.025, 1.2, 0.10, WavePropagationDirection.RIGHT).toInitialState(p)
    val s4 = TravelingGaussianPulse(-0.015, 1.6, 0.08, WavePropagationDirection.LEFT).toInitialState(p)

    val sum3 = WaveSuperposition.combine(p, s1, s2, s3)
    val sum4 = WaveSuperposition.combine(p, s1, s2, s3, s4)
    for (i in 0 until p.gridPointCount) {
      assertEquals(
        s1.displacementAt(i) + s2.displacementAt(i) + s3.displacementAt(i),
        sum3.displacementAt(i),
        1e-15,
      )
      assertEquals(
        s1.velocityAt(i) + s2.velocityAt(i) + s3.velocityAt(i),
        sum3.velocityAt(i),
        1e-15,
      )
      assertEquals(
        s1.displacementAt(i) + s2.displacementAt(i) + s3.displacementAt(i) + s4.displacementAt(i),
        sum4.displacementAt(i),
        1e-15,
      )
      assertEquals(
        s1.velocityAt(i) + s2.velocityAt(i) + s3.velocityAt(i) + s4.velocityAt(i),
        sum4.velocityAt(i),
        1e-15,
      )
    }
  }

  @Test
  fun test04_sourceOrderIndependence() {
    val p = params()
    val s1 = TravelingGaussianPulse(0.04, 0.5, 0.09, WavePropagationDirection.RIGHT).toInitialState(p)
    val s2 = TravelingGaussianPulse(-0.03, 1.0, 0.11, WavePropagationDirection.LEFT).toInitialState(p)
    val s3 = TravelingGaussianPulse(0.02, 1.4, 0.08, WavePropagationDirection.RIGHT).toInitialState(p)

    val forward = WaveSuperposition.combine(p, listOf(s1, s2, s3))
    val reversed = WaveSuperposition.combine(p, listOf(s3, s2, s1))
    for (i in 0 until p.gridPointCount) {
      assertEquals(forward.displacementAt(i), reversed.displacementAt(i), 1e-14)
      assertEquals(forward.velocityAt(i), reversed.velocityAt(i), 1e-14)
    }
  }

  @Test
  fun test05_fixedEndpointPreservation() {
    val p = params(WaveBoundaryConditions.FIXED_FIXED)
    val s1 = TravelingGaussianPulse(0.05, 0.15, 0.10, WavePropagationDirection.LEFT).toInitialState(p)
    val s2 = TravelingGaussianPulse(0.04, 1.85, 0.10, WavePropagationDirection.RIGHT).toInitialState(p)
    val sum = WaveSuperposition.combine(p, s1, s2)
    val last = p.segmentCount
    assertEquals(0.0, s1.displacementAt(0), 0.0)
    assertEquals(0.0, s1.velocityAt(0), 0.0)
    assertEquals(0.0, sum.displacementAt(0), 0.0)
    assertEquals(0.0, sum.velocityAt(0), 0.0)
    assertEquals(0.0, sum.displacementAt(last), 0.0)
    assertEquals(0.0, sum.velocityAt(last), 0.0)
  }

  @Test
  fun test06_freeEndpointCompatibilityAllowsNonzeroEndpointAndZeroSlope() {
    val p = params(WaveBoundaryConditions.FREE_FREE)
    // Pulse close to left free end so even mirror image creates nonzero u[0] without clamping to 0.
    val s1 = TravelingGaussianPulse(0.05, 0.12, 0.12, WavePropagationDirection.RIGHT).toInitialState(p)
    val s2 = TravelingGaussianPulse(0.04, 1.88, 0.12, WavePropagationDirection.LEFT).toInitialState(p)
    val sum = WaveSuperposition.combine(p, s1, s2)
    val last = p.segmentCount
    assertTrue("Expected nonzero free left endpoint u[0], got ${sum.displacementAt(0)}", sum.displacementAt(0) > 0.02)
    assertTrue("Expected nonzero free right endpoint u[N-1], got ${sum.displacementAt(last)}", sum.displacementAt(last) > 0.015)
  }

  @Test
  fun test07_mixedBoundaryCompatibility() {
    val pFR = params(WaveBoundaryConditions.FIXED_FREE)
    val s1 = TravelingGaussianPulse(0.05, 0.12, 0.12, WavePropagationDirection.RIGHT).toInitialState(pFR)
    val s2 = TravelingGaussianPulse(0.05, 1.88, 0.12, WavePropagationDirection.LEFT).toInitialState(pFR)
    val sumFR = WaveSuperposition.combine(pFR, s1, s2)
    val last = pFR.segmentCount
    assertEquals(0.0, sumFR.displacementAt(0), 0.0)
    assertEquals(0.0, sumFR.velocityAt(0), 0.0)
    assertTrue(sumFR.displacementAt(last) > 0.02)

    val pRF = params(WaveBoundaryConditions.FREE_FIXED)
    val r1 = TravelingGaussianPulse(0.05, 0.12, 0.12, WavePropagationDirection.RIGHT).toInitialState(pRF)
    val r2 = TravelingGaussianPulse(0.05, 1.88, 0.12, WavePropagationDirection.LEFT).toInitialState(pRF)
    val sumRF = WaveSuperposition.combine(pRF, r1, r2)
    assertTrue(sumRF.displacementAt(0) > 0.02)
    assertEquals(0.0, sumRF.displacementAt(last), 0.0)
    assertEquals(0.0, sumRF.velocityAt(last), 0.0)
  }

  @Test
  fun test08_invalidComponentCountRejection() {
    val p = params()
    val s = TravelingGaussianPulse(0.03, 1.0, 0.10, WavePropagationDirection.RIGHT).toInitialState(p)
    assertThrowsIae("0 components") { WaveSuperposition.combine(p, emptyList()) }
    assertThrowsIae("1 component") { WaveSuperposition.combine(p, listOf(s)) }
    assertThrowsIae("5 components") { WaveSuperposition.combine(p, List(5) { s }) }
  }

  @Test
  fun test09_gridAndBoundaryCompatibilityChecks() {
    val p1 = params(WaveBoundaryConditions.FIXED_FIXED, gridPoints = 101)
    val p2 = params(WaveBoundaryConditions.FIXED_FIXED, gridPoints = 81)
    val pFree = params(WaveBoundaryConditions.FREE_FREE, gridPoints = 101)

    val s1 = TravelingGaussianPulse(0.04, 1.0, 0.10, WavePropagationDirection.RIGHT).toInitialState(p1)
    val sWrongGrid = TravelingGaussianPulse(0.04, 1.0, 0.10, WavePropagationDirection.LEFT).toInitialState(p2)
    val sWrongBc = TravelingGaussianPulse(0.04, 1.0, 0.10, WavePropagationDirection.LEFT).toInitialState(pFree)

    assertThrowsIae("mismatched grid count") { WaveSuperposition.combine(p1, s1, sWrongGrid) }
    assertThrowsIae("mismatched boundary conditions") { WaveSuperposition.combine(p1, s1, sWrongBc) }
  }

  @Test
  fun test10_nonFiniteAndOverflowedSumRejection() {
    val p = params(gridPoints = 11)
    val huge = 1e308
    val u1 = DoubleArray(11).also { it[5] = huge }
    val u2 = DoubleArray(11).also { it[5] = huge }
    val vZero = DoubleArray(11)
    val s1 = WaveInitialState(u1, vZero, p.boundaryConditions)
    val s2 = WaveInitialState(u2, vZero, p.boundaryConditions)
    assertThrowsIae("overflowed displacement sum") { WaveSuperposition.combine(p, s1, s2) }

    val uSmall = DoubleArray(11)
    val vHuge1 = DoubleArray(11).also { it[5] = 1e200 }
    val vHuge2 = DoubleArray(11).also { it[5] = 1e200 }
    val sv1 = WaveInitialState(uSmall, vHuge1, p.boundaryConditions)
    val sv2 = WaveInitialState(uSmall, vHuge2, p.boundaryConditions)
    assertThrowsIae("overflowed kinetic energy on sum") { WaveSuperposition.combine(p, sv1, sv2) }
  }

  @Test
  fun test11_defensiveCopyBehavior() {
    val p = params()
    val s1 = TravelingGaussianPulse(0.04, 0.8, 0.10, WavePropagationDirection.RIGHT).toInitialState(p)
    val s2 = TravelingGaussianPulse(0.03, 1.2, 0.10, WavePropagationDirection.LEFT).toInitialState(p)
    val sum = WaveSuperposition.combine(p, s1, s2)
    val orig = sum.displacementCopy()
    val copy = sum.displacementCopy()
    copy[50] = 999.0
    assertArrayEquals(orig, sum.displacementCopy(), 0.0)
  }

  @Test
  fun test12_rightTravelingInitialVelocitySign() {
    val p = params(length = 2.0, gridPoints = 101) // dx = 0.02, c = sqrt(40)
    val x0 = 1.0
    val pulse = TravelingGaussianPulse(0.04, x0, 0.10, WavePropagationDirection.RIGHT)
    val state = pulse.toInitialState(p)
    // On leading edge (x > x0), f'(x) < 0 so v = -c f'(x) > 0.
    // On trailing edge (x < x0), f'(x) > 0 so v = -c f'(x) < 0.
    assertTrue("Right pulse leading edge must have v > 0", state.velocityAt(55) > 0.0)
    assertTrue("Right pulse trailing edge must have v < 0", state.velocityAt(45) < 0.0)
    assertEquals(0.0, state.velocityAt(50), 1e-10)
  }

  @Test
  fun test13_leftTravelingInitialVelocitySign() {
    val p = params(length = 2.0, gridPoints = 101)
    val x0 = 1.0
    val pulse = TravelingGaussianPulse(0.04, x0, 0.10, WavePropagationDirection.LEFT)
    val state = pulse.toInitialState(p)
    // For LEFT travel, v = +c f'(x): leading edge (x < x0) has v > 0, trailing edge (x > x0) has v < 0.
    assertTrue("Left pulse leading edge must have v > 0", state.velocityAt(45) > 0.0)
    assertTrue("Left pulse trailing edge must have v < 0", state.velocityAt(55) < 0.0)
    assertEquals(0.0, state.velocityAt(50), 1e-10)
  }

  @Test
  fun test14_pulseCenterAndWidthValidation() {
    val p = params(length = 2.0, gridPoints = 101) // dx = 0.02
    assertThrowsIae("NaN amplitude") {
      TravelingGaussianPulse(Double.NaN, 1.0, 0.10, WavePropagationDirection.RIGHT)
    }
    assertThrowsIae("zero width") {
      TravelingGaussianPulse(0.04, 1.0, 0.0, WavePropagationDirection.RIGHT)
    }
    assertThrowsIae("negative width") {
      TravelingGaussianPulse(0.04, 1.0, -0.05, WavePropagationDirection.RIGHT)
    }
    assertThrowsIae("center at left wall") {
      TravelingGaussianPulse(0.04, 0.0, 0.10, WavePropagationDirection.RIGHT).toInitialState(p)
    }
    assertThrowsIae("center at right wall") {
      TravelingGaussianPulse(0.04, 2.0, 0.10, WavePropagationDirection.RIGHT).toInitialState(p)
    }
    assertThrowsIae("center outside domain") {
      TravelingGaussianPulse(0.04, 2.5, 0.10, WavePropagationDirection.RIGHT).toInitialState(p)
    }
    assertThrowsIae("under-resolved width relative to dx") {
      TravelingGaussianPulse(0.04, 1.0, 0.005, WavePropagationDirection.RIGHT).toInitialState(p)
    }
    // Positive polarity check on valid pulse
    val valid = TravelingGaussianPulse(0.04, 1.0, 0.08, WavePropagationDirection.RIGHT).toInitialState(p)
    assertTrue(abs(valid.displacementAt(50) - 0.04) < 1e-12)
  }
}
