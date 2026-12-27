package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

class CoupledPendulumsEngineTest {

  @Test
  fun symmetricModes_matchExactSmallAngleFrequenciesAndShapes() {
    val g = 9.81
    val l = 1.25
    val m = 1.5
    val k = 3.0
    val params = CoupledPendulumsParameters.symmetric(
      massKg = m,
      lengthM = l,
      gravityMPerS2 = g,
      couplingSpringNPerM = k,
    )
    val eigen = CoupledPendulumsEngine.solveEigenmodes(params)

    val expectedOmega1 = sqrt(g / l)
    val expectedOmega2 = sqrt(g / l + 2.0 * k / m)

    assertFalse(eigen.isDegenerate)
    assertFalse(eigen.isUncoupled)
    assertEquals(expectedOmega1, eigen.mode1.angularFrequencyRadPerS, 1e-12)
    assertEquals(expectedOmega2, eigen.mode2.angularFrequencyRadPerS, 1e-12)
    assertEquals(2.0 * PI / expectedOmega1, eigen.mode1.periodSeconds, 1e-12)
    assertEquals(2.0 * PI / expectedOmega2, eigen.mode2.periodSeconds, 1e-12)
    assertEquals(1.0, eigen.mode1.angleRatio!!, 1e-11)
    assertEquals(-1.0, eigen.mode2.angleRatio!!, 1e-11)
    assertTrue(eigen.mode1.isInPhase)
    assertTrue(eigen.mode2.isOutOfPhase)
  }

  @Test
  fun asymmetricEigenproblem_satisfiesResidualAndMassOrthonormality() {
    val p = CoupledPendulumsParameters.asymmetric()
    val eigen = CoupledPendulumsEngine.solveEigenmodes(p)

    val i1 = p.inertia1KgM2
    val i2 = p.inertia2KgM2
    val k11 = p.mass1Kg * p.gravityMPerS2 * p.length1M + p.couplingSpringNPerM * p.length1M * p.length1M
    val k22 = p.mass2Kg * p.gravityMPerS2 * p.length2M + p.couplingSpringNPerM * p.length2M * p.length2M
    val k12 = -p.couplingSpringNPerM * p.length1M * p.length2M

    listOf(eigen.mode1, eigen.mode2).forEach { mode ->
      val r1 = (k11 * mode.phi1 + k12 * mode.phi2) - mode.eigenvalue * i1 * mode.phi1
      val r2 = (k12 * mode.phi1 + k22 * mode.phi2) - mode.eigenvalue * i2 * mode.phi2
      assertEquals(0.0, r1, 1e-11)
      assertEquals(0.0, r2, 1e-11)
      val normSq = mode.phi1 * i1 * mode.phi1 + mode.phi2 * i2 * mode.phi2
      assertEquals(1.0, normSq, 1e-12)
    }

    val ortho = eigen.mode1.phi1 * i1 * eigen.mode2.phi1 + eigen.mode1.phi2 * i2 * eigen.mode2.phi2
    assertEquals(0.0, ortho, 1e-12)
    assertTrue(eigen.mode2.angularFrequencyRadPerS > eigen.mode1.angularFrequencyRadPerS)
    assertEquals(
      CoupledPendulumsEngine.computeEnergy(p, p.initialTheta1Rad, p.initialTheta2Rad, p.initialOmega1RadPerS, p.initialOmega2RadPerS).totalEnergyJ,
      eigen.mode1.modalEnergyJ + eigen.mode2.modalEnergyJ,
      1e-12,
    )
  }

  @Test
  fun pureModeExcitation_preservesModeRatioAndLeavesRelativePhaseUndefined() {
    val base = CoupledPendulumsParameters.asymmetric()
    val mode1Params = CoupledPendulumsParameters.pureMode(base, modeIndex = 1, peakAngleRad = 0.14)
    val engine1 = CoupledPendulumsEngine(mode1Params)
    val targetRatio1 = engine1.normalModes.mode1.angleRatio!!

    assertEquals(CoupledPendulumExcitation.PURE_MODE_1, engine1.normalModes.excitation)
    assertNull(engine1.normalModes.relativePhaseRad)

    repeat(180) { assertTrue(engine1.step(1.0 / 60.0)) }
    val snap1 = engine1.snapshot()
    if (abs(snap1.theta1Rad) > 1e-3) {
      assertEquals(targetRatio1, snap1.theta2Rad / snap1.theta1Rad, 1e-4)
    }
    assertEquals(0.0, snap1.angleErrorRad, 1e-4)

    val mode2Params = CoupledPendulumsParameters.pureMode(base, modeIndex = 2, peakAngleRad = 0.14)
    val engine2 = CoupledPendulumsEngine(mode2Params)
    assertEquals(CoupledPendulumExcitation.PURE_MODE_2, engine2.normalModes.excitation)
    assertNull(engine2.normalModes.relativePhaseRad)
  }

  @Test
  fun superposition_tracksAnalyticalSolutionAndConservesEnergy() {
    val p = CoupledPendulumsParameters.asymmetric()
    val engine = CoupledPendulumsEngine(p)
    val initialE = engine.snapshot().initialTotalEnergyJ
    assertEquals(CoupledPendulumExcitation.SUPERPOSITION, engine.normalModes.excitation)
    assertNotNull(engine.normalModes.relativePhaseRad)

    val dt = 1.0 / 120.0
    var maxDrift = 0.0
    var maxError = 0.0
    repeat(120 * 10) {
      assertTrue(engine.step(dt))
      val s = engine.snapshot()
      maxDrift = maxOf(maxDrift, abs(s.energyDriftJ))
      maxError = maxOf(maxError, s.angleErrorRad)
    }
    assertTrue("Expected bounded relative energy drift, got $maxDrift / $initialE", maxDrift < 1e-4 * initialE)
    assertTrue("Expected small numerical vs analytical error, got $maxError", maxError < 1e-3)
  }

  @Test
  fun symmetricBeatTransfer_transfersMajorityOfEnergyToSecondPendulum() {
    val p = CoupledPendulumsParameters.symmetric(
      massKg = 1.0,
      lengthM = 1.0,
      gravityMPerS2 = 9.81,
      couplingSpringNPerM = 2.0,
      initialTheta1Rad = 10.0 * PI / 180.0,
      initialTheta2Rad = 0.0,
    )
    val engine = CoupledPendulumsEngine(p)
    val totalE = engine.snapshot().initialTotalEnergyJ
    val beatPeriod = 2.0 * PI / (engine.normalModes.mode2.angularFrequencyRadPerS - engine.normalModes.mode1.angularFrequencyRadPerS)

    var maxE2 = 0.0
    val dt = 1.0 / 120.0
    val steps = (0.75 * beatPeriod / dt).toInt()
    repeat(steps) {
      assertTrue(engine.step(dt))
      maxE2 = maxOf(maxE2, engine.snapshot().energy.pendulum2LocalEnergyJ)
    }
    assertTrue("Expected >95% energy transferred to pendulum 2, got ${maxE2 / totalE}", maxE2 > 0.95 * totalE)
  }

  @Test
  fun uncoupledAndDegenerateLimits_areHandledExplicitly() {
    val uncoupledDegenerate = CoupledPendulumsParameters.symmetric(
      lengthM = 1.0,
      gravityMPerS2 = 9.81,
      couplingSpringNPerM = 0.0,
    )
    val eigenDeg = CoupledPendulumsEngine.solveEigenmodes(uncoupledDegenerate)
    assertTrue(eigenDeg.isUncoupled)
    assertTrue(eigenDeg.isDegenerate)
    assertNull(eigenDeg.relativePhaseRad)
    assertEquals(sqrt(9.81), eigenDeg.mode1.angularFrequencyRadPerS, 1e-12)
    assertEquals(sqrt(9.81), eigenDeg.mode2.angularFrequencyRadPerS, 1e-12)

    val uncoupledDiffLengths = CoupledPendulumsParameters(
      mass1Kg = 1.0,
      mass2Kg = 2.0,
      length1M = 0.8,
      length2M = 1.6,
      gravityMPerS2 = 9.81,
      couplingSpringNPerM = 0.0,
    )
    val eigenDiff = CoupledPendulumsEngine.solveEigenmodes(uncoupledDiffLengths)
    assertTrue(eigenDiff.isUncoupled)
    assertFalse(eigenDiff.isDegenerate)
    assertEquals(sqrt(9.81 / 1.6), eigenDiff.mode1.angularFrequencyRadPerS, 1e-12)
    assertEquals(sqrt(9.81 / 0.8), eigenDiff.mode2.angularFrequencyRadPerS, 1e-12)
  }

  @Test
  fun deterministicEvolutionAndValidation() {
    val p = CoupledPendulumsParameters.asymmetric()
    val a = CoupledPendulumsEngine(p)
    val b = CoupledPendulumsEngine(p)
    repeat(100) {
      assertTrue(a.step(1.0 / 120.0))
      assertTrue(b.step(1.0 / 120.0))
    }
    assertEquals(a.angle1Rad, b.angle1Rad, 0.0)
    assertEquals(a.angle2Rad, b.angle2Rad, 0.0)
    assertEquals(a.angularVelocity1RadPerS, b.angularVelocity1RadPerS, 0.0)
    assertEquals(a.angularVelocity2RadPerS, b.angularVelocity2RadPerS, 0.0)

    assertFalse(a.step(0.0))
    assertFalse(a.step(-0.01))
    assertFalse(a.step(Double.NaN))
    assertFalse(a.step(Double.POSITIVE_INFINITY))

    assertThrows(IllegalArgumentException::class.java) { CoupledPendulumsParameters(mass1Kg = 0.0) }
    assertThrows(IllegalArgumentException::class.java) { CoupledPendulumsParameters(length2M = -1.0) }
    assertThrows(IllegalArgumentException::class.java) { CoupledPendulumsParameters(gravityMPerS2 = 0.0) }
    assertThrows(IllegalArgumentException::class.java) { CoupledPendulumsParameters(couplingSpringNPerM = -0.5) }
    assertThrows(IllegalArgumentException::class.java) { CoupledPendulumsParameters(initialTheta1Rad = Double.NaN) }
    assertTrue(CoupledPendulumsEngine(CoupledPendulumsParameters(initialTheta1Rad = 0.35)).snapshot().exceedsSmallAngleAdvisory)
  }
}
