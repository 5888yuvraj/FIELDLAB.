package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TorsionalPendulumEngineTest {

  @Test
  fun analyticalFrequencyPeriodAndAmplitudeIndependence() {
    val small = TorsionalPendulumParameters(
      momentOfInertiaKgM2 = 0.25,
      torsionalConstantNmPerRad = 1.0,
      initialAngleRad = 0.1,
    )
    val huge = small.copy(initialAngleRad = 2.5 * PI) // 450° twist — still linear in ideal wire model

    val expectedOmega = sqrt(1.0 / 0.25) // 2.0 rad/s
    val expectedFreq = expectedOmega / (2.0 * PI)
    val expectedPeriod = 2.0 * PI * sqrt(0.25 / 1.0) // π s

    assertEquals(expectedOmega, small.naturalOmegaRadPerS, 1e-12)
    assertEquals(expectedFreq, small.frequencyHz, 1e-12)
    assertEquals(expectedPeriod, small.periodSeconds, 1e-12)
    // Period is strictly independent of twist angle (unlike gravitational pendulums).
    assertEquals(small.periodSeconds, huge.periodSeconds, 0.0)
    assertEquals(small.naturalOmegaRadPerS, huge.naturalOmegaRadPerS, 0.0)
  }

  @Test
  fun numericalTrajectoryMatchesExactSolutionEvenAtLargeTwist() {
    val params = TorsionalPendulumParameters(
      momentOfInertiaKgM2 = 0.18,
      torsionalConstantNmPerRad = 0.72,
      initialAngleRad = Math.toRadians(220.0), // > 180°, verifies linear model (not sin θ)
      initialAngularVelocityRadPerS = 0.8,
    )
    val engine = TorsionalPendulumEngine(params)
    var maxAngleErr = 0.0
    var maxOmegaErr = 0.0

    while (engine.simulationTimeSeconds < 4.0 * params.periodSeconds) {
      assertTrue(engine.step(0.01))
      val snap = engine.snapshot()
      maxAngleErr = maxOf(maxAngleErr, abs(snap.angleErrorRad))
      maxOmegaErr = maxOf(maxOmegaErr, abs(snap.angularVelocityRadPerS - snap.analyticalAngularVelocityRadPerS))
    }
    assertTrue("Expected angle error < 5e-4 rad over 4 periods, got $maxAngleErr", maxAngleErr < 5e-4)
    assertTrue("Expected omega error < 1e-3 rad/s over 4 periods, got $maxOmegaErr", maxOmegaErr < 1e-3)
  }

  @Test
  fun multiPeriodEnergyIsConservedAndMatchesMaxExtrema() {
    val params = TorsionalPendulumParameters(
      momentOfInertiaKgM2 = 0.16,
      torsionalConstantNmPerRad = 0.64,
      initialAngleRad = Math.toRadians(120.0),
      initialAngularVelocityRadPerS = 1.5,
    )
    val engine = TorsionalPendulumEngine(params)
    val e0 = engine.snapshot().energy.totalJ
    assertEquals(sqrt(2.0 * e0 / params.torsionalConstantNmPerRad), params.maxAngleRad, 1e-12)
    assertEquals(sqrt(2.0 * e0 / params.momentOfInertiaKgM2), params.maxAngularVelocityRadPerS, 1e-12)
    assertEquals(
      hypot(params.initialAngleRad, params.initialAngularVelocityRadPerS / params.naturalOmegaRadPerS),
      params.maxAngleRad,
      1e-12,
    )

    var maxRelDrift = 0.0
    while (engine.simulationTimeSeconds < 10.0 * params.periodSeconds) {
      assertTrue(engine.step(0.01))
      val snap = engine.snapshot()
      assertTrue(snap.energy.rotationalKineticJ >= 0.0)
      assertTrue(snap.energy.torsionalPotentialJ >= 0.0)
      assertEquals(snap.energy.rotationalKineticJ + snap.energy.torsionalPotentialJ, snap.energy.totalJ, 1e-15)
      maxRelDrift = maxOf(maxRelDrift, abs(snap.energyDriftJ) / e0)
    }
    assertTrue("Expected max relative energy drift < 1e-4 over 10 periods, got $maxRelDrift", maxRelDrift < 1e-4)
  }

  @Test
  fun restoringTorqueAccelerationAndMomentumFollowExactLaws() {
    val params = TorsionalPendulumParameters(
      momentOfInertiaKgM2 = 0.30,
      torsionalConstantNmPerRad = 1.20,
      initialAngleRad = -1.75,
      initialAngularVelocityRadPerS = 2.25,
    )
    val engine = TorsionalPendulumEngine(params)
    val s0 = engine.snapshot()
    assertEquals(-1.20 * (-1.75), s0.restoringTorqueNm, 1e-12)
    assertTrue("Negative angle must produce positive restoring torque", s0.restoringTorqueNm > 0.0)
    assertEquals(s0.restoringTorqueNm / 0.30, s0.angularAccelerationRadPerS2, 1e-12)
    assertEquals(0.30 * 2.25, s0.angularMomentumKgM2PerS, 1e-12)

    repeat(100) {
      assertTrue(engine.step(0.015))
      val s = engine.snapshot()
      assertEquals(-params.torsionalConstantNmPerRad * s.angleRad, s.restoringTorqueNm, 1e-12)
      assertEquals(s.restoringTorqueNm / params.momentOfInertiaKgM2, s.angularAccelerationRadPerS2, 1e-12)
      assertEquals(params.momentOfInertiaKgM2 * s.angularVelocityRadPerS, s.angularMomentumKgM2PerS, 1e-12)
    }
  }

  @Test
  fun inertiaAndTorsionalConstantScalingFollowSqrtIOverK() {
    val base = TorsionalPendulumParameters(momentOfInertiaKgM2 = 0.2, torsionalConstantNmPerRad = 0.5)
    val quadI = base.copy(momentOfInertiaKgM2 = 0.8)
    val quadK = base.copy(torsionalConstantNmPerRad = 2.0)

    assertEquals(2.0 * base.periodSeconds, quadI.periodSeconds, 1e-12)
    assertEquals(0.5 * base.naturalOmegaRadPerS, quadI.naturalOmegaRadPerS, 1e-12)
    assertEquals(0.5 * base.periodSeconds, quadK.periodSeconds, 1e-12)
    assertEquals(2.0 * base.naturalOmegaRadPerS, quadK.naturalOmegaRadPerS, 1e-12)
  }

  @Test
  fun geometryPresetsMatchExactCentroidalMomentsOfInertia() {
    val disk = TorsionalPendulumParameters.solidDiskCenterPivot(massKg = 2.0, radiusM = 0.4)
    assertEquals(0.5 * 2.0 * 0.16, disk.momentOfInertiaKgM2, 1e-12)

    val ring = TorsionalPendulumParameters.thinRingCenterPivot(massKg = 1.5, radiusM = 0.4)
    assertEquals(1.5 * 0.16, ring.momentOfInertiaKgM2, 1e-12)

    val rod = TorsionalPendulumParameters.uniformRodCenterPivot(massKg = 1.8, lengthM = 1.0)
    assertEquals(1.8 / 12.0, rod.momentOfInertiaKgM2, 1e-12)
  }

  @Test
  fun initialConditionsDeterministicIntegrationAndStaticEquilibrium() {
    val eqEngine = TorsionalPendulumEngine(
      TorsionalPendulumParameters(initialAngleRad = 0.0, initialAngularVelocityRadPerS = 0.0),
    )
    repeat(40) { assertTrue(eqEngine.step(0.02)) }
    assertEquals(0.0, eqEngine.snapshot().angleRad, 0.0)
    assertEquals(0.0, eqEngine.snapshot().angularVelocityRadPerS, 0.0)
    assertEquals(0.0, eqEngine.snapshot().energy.totalJ, 0.0)

    // Velocity-only launch starts at θ = 0 and reaches θ_max = ω₀ / ω_n.
    val velLaunch = TorsionalPendulumParameters(
      momentOfInertiaKgM2 = 0.25,
      torsionalConstantNmPerRad = 1.0,
      initialAngleRad = 0.0,
      initialAngularVelocityRadPerS = 3.0,
    )
    assertEquals(1.5, velLaunch.maxAngleRad, 1e-12)
    assertEquals(3.0, velLaunch.maxAngularVelocityRadPerS, 1e-12)

    // Determinism across two identical engines.
    val e1 = TorsionalPendulumEngine(velLaunch)
    val e2 = TorsionalPendulumEngine(velLaunch)
    repeat(120) {
      assertTrue(e1.step(0.0125))
      assertTrue(e2.step(0.0125))
      assertEquals(e1.snapshot().angleRad, e2.snapshot().angleRad, 0.0)
      assertEquals(e1.snapshot().angularVelocityRadPerS, e2.snapshot().angularVelocityRadPerS, 0.0)
    }
  }

  @Test
  fun invalidParametersAndNonFiniteStepsAreRejected() {
    val invalidCases = listOf(
      { TorsionalPendulumParameters(momentOfInertiaKgM2 = 0.0) },
      { TorsionalPendulumParameters(momentOfInertiaKgM2 = -0.2) },
      { TorsionalPendulumParameters(momentOfInertiaKgM2 = Double.NaN) },
      { TorsionalPendulumParameters(torsionalConstantNmPerRad = 0.0) },
      { TorsionalPendulumParameters(torsionalConstantNmPerRad = -1.0) },
      { TorsionalPendulumParameters(torsionalConstantNmPerRad = Double.POSITIVE_INFINITY) },
      { TorsionalPendulumParameters(initialAngleRad = Double.NaN) },
      { TorsionalPendulumParameters(initialAngleRad = Double.POSITIVE_INFINITY) },
      { TorsionalPendulumParameters(initialAngularVelocityRadPerS = Double.NEGATIVE_INFINITY) },
    )
    for ((idx, block) in invalidCases.withIndex()) {
      try {
        block()
        fail("Expected IllegalArgumentException for invalid case #$idx")
      } catch (_: IllegalArgumentException) {
        // Expected
      }
    }

    val engine = TorsionalPendulumEngine()
    val before = engine.snapshot()
    assertFalse(engine.step(0.0))
    assertFalse(engine.step(-0.01))
    assertFalse(engine.step(Double.NaN))
    assertFalse(engine.step(Double.POSITIVE_INFINITY))
    val after = engine.snapshot()
    assertEquals(before.timeSeconds, after.timeSeconds, 0.0)
    assertEquals(before.angleRad, after.angleRad, 0.0)
    assertEquals(before.angularVelocityRadPerS, after.angularVelocityRadPerS, 0.0)
  }
}
