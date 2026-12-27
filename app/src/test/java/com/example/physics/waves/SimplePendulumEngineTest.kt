package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SimplePendulumEngineTest {

  private fun agmCompleteEllipticK(complementaryK: Double): Double {
    var a = 1.0
    var b = complementaryK
    for (i in 0 until 20) {
      val nextA = 0.5 * (a + b)
      val nextB = sqrt(a * b)
      a = nextA
      b = nextB
      if (abs(a - b) <= 1e-15 * a) break
    }
    return PI / (2.0 * a)
  }

  private fun measureSimulatedPeriod(
    parameters: PendulumParameters,
    dt: Double = 0.005,
    maxTimeSeconds: Double = 30.0,
  ): Double {
    val engine = SimplePendulumEngine(parameters)
    val positiveCrossings = mutableListOf<Double>()
    var prevT = engine.simulationTimeSeconds
    var prevTheta = engine.currentAngleRad

    while (prevT < maxTimeSeconds && positiveCrossings.size < 3) {
      assertTrue(engine.step(dt))
      val currT = engine.simulationTimeSeconds
      val currTheta = engine.currentAngleRad
      if (prevTheta < 0.0 && currTheta >= 0.0) {
        val fraction = -prevTheta / (currTheta - prevTheta)
        positiveCrossings += prevT + fraction * (currT - prevT)
      }
      prevT = currT
      prevTheta = currTheta
    }
    assertTrue("Expected at least 2 upward zero crossings", positiveCrossings.size >= 2)
    return positiveCrossings[1] - positiveCrossings[0]
  }

  @Test
  fun smallAngleMatchesAnalyticalShmClosely() {
    val params = PendulumParameters(
      lengthM = 1.2,
      gravityMPerS2 = 9.81,
      massKg = 1.5,
      initialAngleRad = 0.05, // ~2.86°
      initialAngularVelocityRadPerS = 0.0,
    )
    val engine = SimplePendulumEngine(params)
    val t0 = params.smallAnglePeriodSeconds

    // Period agreement at 0.05 rad: 1 + θ₀²/16 ≈ 1.000156
    val est = engine.snapshot().periodEstimate
    assertEquals(PendulumPeriodStatus.QUADRATURE_CONVERGED, est.status)
    assertNotNull(est.nonlinearPeriodSeconds)
    assertEquals(t0, est.nonlinearPeriodSeconds!!, t0 * 3e-4)

    // Trajectory agreement over 3 full periods
    val dt = 0.01
    var maxAngleDiff = 0.0
    var maxOmegaDiff = 0.0
    while (engine.simulationTimeSeconds < 3.0 * t0) {
      assertTrue(engine.step(dt))
      val snap = engine.snapshot()
      maxAngleDiff = maxOf(maxAngleDiff, abs(snap.angleDifferenceFromShmRad))
      maxOmegaDiff = maxOf(maxOmegaDiff, abs(snap.angularVelocityRadPerS - snap.shmAngularVelocityRadPerS))
    }
    assertTrue("Expected small angle diff < 0.002 rad, got $maxAngleDiff", maxAngleDiff < 0.002)
    assertTrue("Expected small omega diff < 0.006 rad/s, got $maxOmegaDiff", maxOmegaDiff < 0.006)
  }

  @Test
  fun largeAnglePeriodMatchesReferenceValuesAndAgmOracle() {
    val knownRatios = listOf(
      60.0 to 1.0731820071,
      90.0 to 1.1803405990,
      120.0 to 1.3728805012,
    )
    for ((angleDeg, expectedRatio) in knownRatios) {
      val params = PendulumParameters(
        lengthM = 1.0,
        gravityMPerS2 = 9.81,
        massKg = 1.0,
        initialAngleRad = Math.toRadians(angleDeg),
      )
      val est = SimplePendulumEngine.computePeriodEstimate(params)
      assertEquals(PendulumPeriodStatus.QUADRATURE_CONVERGED, est.status)
      assertNotNull(est.periodRatio)
      assertEquals("Ratio mismatch at $angleDeg deg", expectedRatio, est.periodRatio!!, 1e-9)
    }

    // Extreme angle near inverted equilibrium: 170° verified against independent AGM oracle.
    val extremeParams = PendulumParameters(
      lengthM = 1.0,
      gravityMPerS2 = 9.81,
      massKg = 1.0,
      initialAngleRad = Math.toRadians(170.0),
    )
    val extremeEst = SimplePendulumEngine.computePeriodEstimate(extremeParams)
    assertEquals(PendulumPeriodStatus.QUADRATURE_CONVERGED, extremeEst.status)
    assertNotNull(extremeEst.nonlinearPeriodSeconds)
    val agmPeriod = 4.0 * sqrt(1.0 / 9.81) * agmCompleteEllipticK(cos(Math.toRadians(85.0)))
    assertEquals(agmPeriod, extremeEst.nonlinearPeriodSeconds!!, 1e-9)
    assertTrue("Expected period at 170° > 2 * T0", extremeEst.periodRatio!! > 2.0)
  }

  @Test
  fun periodIncreasesStrictlyWithInitialAmplitude() {
    val anglesDeg = listOf(0.0, 15.0, 30.0, 60.0, 90.0, 120.0, 150.0, 170.0)
    var previousPeriod = 0.0
    for (angleDeg in anglesDeg) {
      val params = PendulumParameters(
        lengthM = 1.5,
        gravityMPerS2 = 9.81,
        initialAngleRad = Math.toRadians(angleDeg),
      )
      val est = SimplePendulumEngine.computePeriodEstimate(params)
      val period = requireNotNull(est.nonlinearPeriodSeconds)
      assertTrue("Period must increase strictly at $angleDeg deg ($period vs $previousPeriod)", period > previousPeriod)
      previousPeriod = period
    }
    // Zero-angle limit matches T0 exactly.
    val zeroEst = SimplePendulumEngine.computePeriodEstimate(PendulumParameters(initialAngleRad = 0.0))
    assertEquals(PendulumPeriodStatus.SMALL_ANGLE_LIMIT, zeroEst.status)
    assertEquals(zeroEst.smallAnglePeriodSeconds, zeroEst.nonlinearPeriodSeconds!!, 0.0)
  }

  @Test
  fun quadraturePeriodMatchesSimulatedZeroCrossings() {
    for (angleDeg in listOf(30.0, 60.0, 120.0, 160.0)) {
      val params = PendulumParameters(
        lengthM = 1.0,
        gravityMPerS2 = 9.81,
        initialAngleRad = Math.toRadians(angleDeg),
      )
      val est = SimplePendulumEngine.computePeriodEstimate(params)
      val expected = requireNotNull(est.nonlinearPeriodSeconds)
      val measured = measureSimulatedPeriod(params, dt = 0.005, maxTimeSeconds = 20.0)
      assertEquals(
        "Simulated period mismatch at $angleDeg deg",
        expected,
        measured,
        expected * 5e-4,
      )
    }
  }

  @Test
  fun multiPeriodEnergyIsWellConserved() {
    for (angleDeg in listOf(60.0, 150.0)) {
      val params = PendulumParameters(
        lengthM = 1.0,
        gravityMPerS2 = 9.81,
        massKg = 2.0,
        initialAngleRad = Math.toRadians(angleDeg),
      )
      val engine = SimplePendulumEngine(params)
      val initialEnergy = engine.snapshot().energy.totalJ
      val targetPeriod = requireNotNull(engine.snapshot().periodEstimate.nonlinearPeriodSeconds)
      val totalDuration = 10.0 * targetPeriod
      val dt = 0.01

      var maxRelativeDrift = 0.0
      while (engine.simulationTimeSeconds < totalDuration) {
        assertTrue(engine.step(dt))
        val snap = engine.snapshot()
        assertTrue(snap.energy.totalJ.isFinite())
        assertTrue(snap.energy.kineticJ >= 0.0)
        assertTrue(snap.energy.potentialJ >= 0.0)
        val relDrift = abs(snap.energyDriftJ) / initialEnergy
        maxRelativeDrift = maxOf(maxRelativeDrift, relDrift)
      }
      assertTrue(
        "Expected max relative energy drift < 2e-4 at $angleDeg deg, got $maxRelativeDrift",
        maxRelativeDrift < 2e-4,
      )
    }
  }

  @Test
  fun trajectoryAndPeriodAreMassIndependentWhileEnergyAndTensionScaleLinearly() {
    val light = PendulumParameters(lengthM = 1.4, gravityMPerS2 = 9.81, massKg = 0.5, initialAngleRad = Math.toRadians(75.0))
    val heavy = light.copy(massKg = 4.0) // 8x mass
    val engineLight = SimplePendulumEngine(light)
    val engineHeavy = SimplePendulumEngine(heavy)

    val pLight = engineLight.snapshot().periodEstimate
    val pHeavy = engineHeavy.snapshot().periodEstimate
    assertEquals(pLight.smallAnglePeriodSeconds, pHeavy.smallAnglePeriodSeconds, 0.0)
    assertEquals(pLight.nonlinearPeriodSeconds!!, pHeavy.nonlinearPeriodSeconds!!, 0.0)

    repeat(250) {
      assertTrue(engineLight.step(0.016))
      assertTrue(engineHeavy.step(0.016))
      val sL = engineLight.snapshot()
      val sH = engineHeavy.snapshot()
      assertEquals(sL.angleRad, sH.angleRad, 0.0)
      assertEquals(sL.angularVelocityRadPerS, sH.angularVelocityRadPerS, 0.0)
      assertEquals(sL.angularAccelerationRadPerS2, sH.angularAccelerationRadPerS2, 0.0)
      assertEquals(sL.energy.kineticJ * 8.0, sH.energy.kineticJ, 1e-12)
      assertEquals(sL.energy.potentialJ * 8.0, sH.energy.potentialJ, 1e-12)
      assertEquals(sL.energy.totalJ * 8.0, sH.energy.totalJ, 1e-12)
      assertEquals(sL.rodTensionN * 8.0, sH.rodTensionN, 1e-12)
    }
  }

  @Test
  fun lengthAndGravityFollowSqrtLOverGScaling() {
    val base = PendulumParameters(lengthM = 1.0, gravityMPerS2 = 9.81, initialAngleRad = Math.toRadians(80.0))
    val quadLength = base.copy(lengthM = 4.0)
    val quadGravity = base.copy(gravityMPerS2 = 9.81 * 4.0)

    val tBase = SimplePendulumEngine.computePeriodEstimate(base).nonlinearPeriodSeconds!!
    val tQuadL = SimplePendulumEngine.computePeriodEstimate(quadLength).nonlinearPeriodSeconds!!
    val tQuadG = SimplePendulumEngine.computePeriodEstimate(quadGravity).nonlinearPeriodSeconds!!

    assertEquals(2.0 * tBase, tQuadL, 1e-10)
    assertEquals(0.5 * tBase, tQuadG, 1e-10)
  }

  @Test
  fun rodTensionSupportsBothTensionAndRigidCompression() {
    val bottomParams = PendulumParameters(lengthM = 1.0, gravityMPerS2 = 9.81, massKg = 2.0, initialAngleRad = 0.0)
    val bottomSnap = SimplePendulumEngine(bottomParams).snapshot()
    assertEquals(2.0 * 9.81, bottomSnap.rodTensionN, 1e-12)

    val highParams = PendulumParameters(lengthM = 1.0, gravityMPerS2 = 9.81, massKg = 2.0, initialAngleRad = Math.toRadians(150.0))
    val highSnap = SimplePendulumEngine(highParams).snapshot()
    assertEquals(2.0 * 9.81 * cos(Math.toRadians(150.0)), highSnap.rodTensionN, 1e-12)
    assertTrue("Expected negative tension (compression) at 150° from rest", highSnap.rodTensionN < 0.0)
  }

  @Test
  fun staticEquilibriumAndNonLibrationalEnergyHandledCleanly() {
    val staticEngine = SimplePendulumEngine(PendulumParameters(initialAngleRad = 0.0, initialAngularVelocityRadPerS = 0.0))
    repeat(50) { assertTrue(staticEngine.step(0.02)) }
    val snap = staticEngine.snapshot()
    assertEquals(0.0, snap.angleRad, 0.0)
    assertEquals(0.0, snap.angularVelocityRadPerS, 0.0)
    assertEquals(0.0, snap.energy.totalJ, 0.0)

    // Energy above 2mgL separatrix -> over-the-top rotation, no finite libration period.
    val fastParams = PendulumParameters(
      lengthM = 1.0,
      gravityMPerS2 = 9.81,
      initialAngleRad = 0.0,
      initialAngularVelocityRadPerS = 7.0, // ω²L/(4g) = 49/39.24 > 1
    )
    val fastEst = SimplePendulumEngine.computePeriodEstimate(fastParams)
    assertEquals(PendulumPeriodStatus.NON_LIBRATIONAL_ENERGY, fastEst.status)
    assertNull(fastEst.nonlinearPeriodSeconds)
    assertNull(fastEst.periodRatio)
    assertNull(fastEst.periodDeviationPercent)
  }

  @Test
  fun invalidParametersAndStepsAreRejected() {
    val invalidCases = listOf(
      { PendulumParameters(lengthM = 0.0) },
      { PendulumParameters(lengthM = -1.0) },
      { PendulumParameters(lengthM = Double.NaN) },
      { PendulumParameters(gravityMPerS2 = 0.0) },
      { PendulumParameters(gravityMPerS2 = -9.81) },
      { PendulumParameters(gravityMPerS2 = Double.POSITIVE_INFINITY) },
      { PendulumParameters(massKg = 0.0) },
      { PendulumParameters(massKg = -2.0) },
      { PendulumParameters(initialAngleRad = PI) },
      { PendulumParameters(initialAngleRad = -PI) },
      { PendulumParameters(initialAngleRad = Double.NaN) },
      { PendulumParameters(initialAngularVelocityRadPerS = Double.NEGATIVE_INFINITY) },
    )
    for ((idx, block) in invalidCases.withIndex()) {
      try {
        block()
        fail("Expected IllegalArgumentException for invalid case #$idx")
      } catch (_: IllegalArgumentException) {
        // Expected
      }
    }

    val engine = SimplePendulumEngine()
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
