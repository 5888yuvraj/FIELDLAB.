package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PhysicalPendulumEngineTest {

  private fun measureSimulatedPeriod(
    parameters: PhysicalPendulumParameters,
    dt: Double = 0.005,
    maxTimeSeconds: Double = 30.0,
  ): Double {
    val engine = PhysicalPendulumEngine(parameters)
    val upwardCrossings = mutableListOf<Double>()
    var prevT = engine.simulationTimeSeconds
    var prevTheta = engine.currentAngleRad

    while (prevT < maxTimeSeconds && upwardCrossings.size < 3) {
      assertTrue(engine.step(dt))
      val currT = engine.simulationTimeSeconds
      val currTheta = engine.currentAngleRad
      if (prevTheta < 0.0 && currTheta >= 0.0) {
        val fraction = -prevTheta / (currTheta - prevTheta)
        upwardCrossings += prevT + fraction * (currT - prevT)
      }
      prevT = currT
      prevTheta = currTheta
    }
    assertTrue("Expected at least 2 upward crossings", upwardCrossings.size >= 2)
    return upwardCrossings[1] - upwardCrossings[0]
  }

  @Test
  fun smallAnglePeriodAndShmAgreement() {
    val params = PhysicalPendulumParameters.uniformRodEndPivot(
      massKg = 2.0,
      lengthM = 1.5,
      gravityMPerS2 = 9.81,
      initialAngleRad = 0.05,
    )
    val expectedT0 = 2.0 * PI * sqrt(params.momentOfInertiaKgM2 / (params.massKg * params.gravityMPerS2 * params.comDistanceM))
    assertEquals(expectedT0, params.smallAnglePeriodSeconds, 1e-12)

    val engine = PhysicalPendulumEngine(params)
    val est = engine.snapshot().periodEstimate
    assertEquals(PendulumPeriodStatus.QUADRATURE_CONVERGED, est.status)
    assertEquals(expectedT0, est.nonlinearPeriodSeconds!!, expectedT0 * 3e-4)

    var maxAngleDiff = 0.0
    while (engine.simulationTimeSeconds < 3.0 * expectedT0) {
      assertTrue(engine.step(0.01))
      maxAngleDiff = maxOf(maxAngleDiff, abs(engine.snapshot().angleDifferenceFromShmRad))
    }
    assertTrue("Expected small-angle diff < 0.002 rad, got $maxAngleDiff", maxAngleDiff < 0.002)
  }

  @Test
  fun nonlinearPeriodMatchesReferenceRatiosAndIncreasesStrictly() {
    val knownRatios = listOf(
      60.0 to 1.0731820071,
      90.0 to 1.1803405990,
      120.0 to 1.3728805012,
    )
    for ((deg, expectedRatio) in knownRatios) {
      val params = PhysicalPendulumParameters.solidDiskRimPivot(
        massKg = 2.5,
        radiusM = 0.4,
        initialAngleRad = Math.toRadians(deg),
      )
      val est = PhysicalPendulumEngine.computePeriodEstimate(params)
      assertEquals(PendulumPeriodStatus.QUADRATURE_CONVERGED, est.status)
      assertEquals("Ratio mismatch at $deg deg", expectedRatio, est.periodRatio!!, 1e-9)
    }

    var prevPeriod = 0.0
    for (deg in listOf(0.0, 20.0, 45.0, 75.0, 110.0, 145.0, 170.0)) {
      val params = PhysicalPendulumParameters.uniformRodEndPivot(
        massKg = 1.5,
        lengthM = 1.2,
        initialAngleRad = Math.toRadians(deg),
      )
      val period = requireNotNull(PhysicalPendulumEngine.computePeriodEstimate(params).nonlinearPeriodSeconds)
      assertTrue("Period must increase strictly at $deg deg", period > prevPeriod)
      prevPeriod = period
    }
  }

  @Test
  fun uniformRodDiskRingAndPointMassPresetsSatisfyExactFormulas() {
    val rod = PhysicalPendulumParameters.uniformRodEndPivot(massKg = 3.0, lengthM = 1.8)
    assertEquals(0.9, rod.comDistanceM, 1e-12)
    assertEquals((1.0 / 3.0) * 3.0 * 1.8 * 1.8, rod.momentOfInertiaKgM2, 1e-12)
    assertEquals((2.0 / 3.0) * 1.8, rod.equivalentLengthM, 1e-12)
    assertEquals((1.0 / 12.0) * 3.0 * 1.8 * 1.8, rod.centroidalInertiaKgM2, 1e-12)
    assertEquals(2.0 * PI * sqrt((2.0 * 1.8) / (3.0 * 9.81)), rod.smallAnglePeriodSeconds, 1e-12)

    val disk = PhysicalPendulumParameters.solidDiskRimPivot(massKg = 2.0, radiusM = 0.5)
    assertEquals(0.5, disk.comDistanceM, 1e-12)
    assertEquals(1.5 * 2.0 * 0.25, disk.momentOfInertiaKgM2, 1e-12)
    assertEquals(0.75, disk.equivalentLengthM, 1e-12)
    assertEquals(0.5 * 2.0 * 0.25, disk.centroidalInertiaKgM2, 1e-12)

    val ring = PhysicalPendulumParameters.thinRingRimPivot(massKg = 1.5, radiusM = 0.6)
    assertEquals(0.6, ring.comDistanceM, 1e-12)
    assertEquals(2.0 * 1.5 * 0.36, ring.momentOfInertiaKgM2, 1e-12)
    assertEquals(1.2, ring.equivalentLengthM, 1e-12)
    assertEquals(1.5 * 0.36, ring.centroidalInertiaKgM2, 1e-12)

    val point = PhysicalPendulumParameters.pointMassLimit(massKg = 1.2, distanceM = 0.9)
    assertEquals(0.9, point.equivalentLengthM, 1e-12)
    assertEquals(0.0, point.centroidalInertiaKgM2, 1e-12)
  }

  @Test
  fun matchesEquivalentSimplePendulumTrajectoryAndSimulatedPeriod() {
    val physParams = PhysicalPendulumParameters.thinRingRimPivot(
      massKg = 2.2,
      radiusM = 0.55,
      gravityMPerS2 = 9.81,
      initialAngleRad = Math.toRadians(110.0),
    )
    val simpleParams = PendulumParameters(
      lengthM = physParams.equivalentLengthM,
      gravityMPerS2 = physParams.gravityMPerS2,
      massKg = physParams.massKg,
      initialAngleRad = physParams.initialAngleRad,
    )
    val physEngine = PhysicalPendulumEngine(physParams)
    val simpleEngine = SimplePendulumEngine(simpleParams)

    repeat(200) {
      assertTrue(physEngine.step(0.015))
      assertTrue(simpleEngine.step(0.015))
      val ps = physEngine.snapshot()
      val ss = simpleEngine.snapshot()
      assertEquals(ss.angleRad, ps.angleRad, 0.0)
      assertEquals(ss.angularVelocityRadPerS, ps.angularVelocityRadPerS, 0.0)
      assertEquals(ss.angularAccelerationRadPerS2, ps.angularAccelerationRadPerS2, 1e-12)
      assertEquals(
        -physParams.massKg * physParams.gravityMPerS2 * physParams.comDistanceM * sin(ps.angleRad),
        ps.gravitationalTorqueNm,
        1e-12,
      )
      assertEquals(ps.gravitationalTorqueNm / physParams.momentOfInertiaKgM2, ps.angularAccelerationRadPerS2, 1e-12)
      assertEquals(physParams.momentOfInertiaKgM2 * ps.angularVelocityRadPerS, ps.angularMomentumKgM2PerS, 1e-12)
    }

    val expectedPeriod = requireNotNull(PhysicalPendulumEngine.computePeriodEstimate(physParams).nonlinearPeriodSeconds)
    val measuredPeriod = measureSimulatedPeriod(physParams, dt = 0.005, maxTimeSeconds = 20.0)
    assertEquals(expectedPeriod, measuredPeriod, expectedPeriod * 5e-4)
  }

  @Test
  fun multiPeriodEnergyIsConserved() {
    for (angleDeg in listOf(60.0, 150.0)) {
      val params = PhysicalPendulumParameters.uniformRodEndPivot(
        massKg = 1.8,
        lengthM = 1.2,
        initialAngleRad = Math.toRadians(angleDeg),
      )
      val engine = PhysicalPendulumEngine(params)
      val e0 = engine.snapshot().energy.totalJ
      val period = requireNotNull(engine.snapshot().periodEstimate.nonlinearPeriodSeconds)
      var maxRelDrift = 0.0

      while (engine.simulationTimeSeconds < 10.0 * period) {
        assertTrue(engine.step(0.01))
        val snap = engine.snapshot()
        assertTrue(snap.energy.totalJ.isFinite())
        assertTrue(snap.energy.kineticJ >= 0.0)
        assertTrue(snap.energy.potentialJ >= 0.0)
        maxRelDrift = maxOf(maxRelDrift, abs(snap.energyDriftJ) / e0)
      }
      assertTrue(
        "Expected max relative energy drift < 2e-4 at $angleDeg deg, got $maxRelDrift",
        maxRelDrift < 2e-4,
      )
    }
  }

  @Test
  fun uniformMassScalingLeavesKinematicsInvariantAndScalesExtensiveQuantities() {
    val scale = 3.5
    val base = PhysicalPendulumParameters.uniformRodEndPivot(
      massKg = 1.2,
      lengthM = 1.4,
      initialAngleRad = Math.toRadians(80.0),
    )
    val scaled = base.copy(
      massKg = base.massKg * scale,
      momentOfInertiaKgM2 = base.momentOfInertiaKgM2 * scale,
    )
    assertEquals(base.equivalentLengthM, scaled.equivalentLengthM, 1e-12)
    assertEquals(base.smallAnglePeriodSeconds, scaled.smallAnglePeriodSeconds, 1e-12)

    val eBase = PhysicalPendulumEngine(base)
    val eScaled = PhysicalPendulumEngine(scaled)
    repeat(180) {
      assertTrue(eBase.step(0.016))
      assertTrue(eScaled.step(0.016))
      val s1 = eBase.snapshot()
      val s2 = eScaled.snapshot()
      assertEquals(s1.angleRad, s2.angleRad, 1e-12)
      assertEquals(s1.angularVelocityRadPerS, s2.angularVelocityRadPerS, 1e-12)
      assertEquals(s1.gravitationalTorqueNm * scale, s2.gravitationalTorqueNm, 1e-11)
      assertEquals(s1.angularMomentumKgM2PerS * scale, s2.angularMomentumKgM2PerS, 1e-11)
      assertEquals(s1.energy.kineticJ * scale, s2.energy.kineticJ, 1e-11)
      assertEquals(s1.energy.potentialJ * scale, s2.energy.potentialJ, 1e-11)
      assertEquals(s1.energy.totalJ * scale, s2.energy.totalJ, 1e-11)
    }
  }

  @Test
  fun invalidParametersNonFiniteOverflowAndBadStepsFailSafely() {
    val invalidCases = listOf(
      { PhysicalPendulumParameters(massKg = 0.0) },
      { PhysicalPendulumParameters(massKg = -1.0) },
      { PhysicalPendulumParameters(massKg = Double.NaN) },
      { PhysicalPendulumParameters(comDistanceM = 0.0) },
      { PhysicalPendulumParameters(comDistanceM = -0.5) },
      { PhysicalPendulumParameters(momentOfInertiaKgM2 = 0.0) },
      { PhysicalPendulumParameters(momentOfInertiaKgM2 = -0.5) },
      // Parallel-axis theorem violation: I < m*d^2 (1.0 * 1.0^2 = 1.0)
      { PhysicalPendulumParameters(massKg = 1.0, comDistanceM = 1.0, momentOfInertiaKgM2 = 0.99) },
      // Non-finite m*d^2 overflow
      { PhysicalPendulumParameters(massKg = 1e200, comDistanceM = 1e100, momentOfInertiaKgM2 = 1e250) },
      { PhysicalPendulumParameters(gravityMPerS2 = 0.0) },
      { PhysicalPendulumParameters(gravityMPerS2 = -9.81) },
      { PhysicalPendulumParameters(initialAngleRad = PI) },
      { PhysicalPendulumParameters(initialAngleRad = -PI) },
      { PhysicalPendulumParameters(initialAngularVelocityRadPerS = Double.POSITIVE_INFINITY) },
    )
    for ((idx, block) in invalidCases.withIndex()) {
      try {
        block()
        fail("Expected IllegalArgumentException for invalid case #$idx")
      } catch (_: IllegalArgumentException) {
        // Expected
      }
    }

    // Over-the-top energy reports NON_LIBRATIONAL_ENERGY without NaN/Inf.
    val spinning = PhysicalPendulumParameters.uniformRodEndPivot(
      massKg = 1.5,
      lengthM = 1.2,
      initialAngleRad = 0.0,
      initialAngularVelocityRadPerS = 10.0,
    )
    val spinningEst = PhysicalPendulumEngine.computePeriodEstimate(spinning)
    assertEquals(PendulumPeriodStatus.NON_LIBRATIONAL_ENERGY, spinningEst.status)
    assertNull(spinningEst.nonlinearPeriodSeconds)

    // Invalid step sizes do not mutate state.
    val engine = PhysicalPendulumEngine()
    val before = engine.snapshot()
    assertFalse(engine.step(0.0))
    assertFalse(engine.step(-0.01))
    assertFalse(engine.step(Double.NaN))
    assertFalse(engine.step(Double.POSITIVE_INFINITY))
    val after = engine.snapshot()
    assertEquals(before.timeSeconds, after.timeSeconds, 0.0)
    assertEquals(before.angleRad, after.angleRad, 0.0)
    assertEquals(before.angularVelocityRadPerS, after.angularVelocityRadPerS, 0.0)
    assertNotNull(after.periodEstimate.nonlinearPeriodSeconds)
  }
}
