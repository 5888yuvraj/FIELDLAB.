package com.example.physics.waves

import com.example.physics.FIXED_DT
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class OscillationEngineTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    var threw = false
    try {
      block()
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue("Expected IllegalArgumentException", threw)
  }

  @Test
  fun test01_naturalAngularFrequencyFrequencyAndPeriod() {
    val params = ShmParameters(
      mass = 2.0,
      springConstant = 8.0,
      initialDisplacement = 0.5,
      initialVelocity = 0.0,
    )
    val engine = OscillationEngine(params)

    assertEquals(2.0, params.omega0, 1e-15)
    assertEquals(2.0, engine.omega0, 1e-15)
    assertEquals(1.0 / PI, params.frequencyHz, 1e-15)
    assertEquals(1.0 / PI, engine.frequencyHz, 1e-15)
    assertEquals(PI, params.periodSeconds, 1e-15)
    assertEquals(PI, engine.periodSeconds, 1e-15)
    assertEquals(1.0, params.initialTotalEnergy, 1e-15)

    // Zero spring constant is valid (free particle at constant velocity).
    val freeParams = ShmParameters(mass = 3.0, springConstant = 0.0, initialDisplacement = 0.2, initialVelocity = 1.5)
    val freeEngine = OscillationEngine(freeParams)
    assertEquals(0.0, freeEngine.omega0, 0.0)
    assertEquals(0.0, freeEngine.frequencyHz, 0.0)
    assertEquals(Double.POSITIVE_INFINITY, freeEngine.periodSeconds, 0.0)
    assertTrue(freeEngine.step(0.1))
    assertEquals(0.35, freeEngine.displacement, 1e-15)
    assertEquals(1.5, freeEngine.velocity, 1e-15)
  }

  @Test
  fun test02_velocityVerletAnalyticalDisplacementAgreement() {
    // ω₀ = 2π rad/s => T = 1.0 s, ω₀·dt = 2π/240 ≈ 0.02618 rad.
    // Over 5 periods (10π rad), Velocity Verlet global phase error ≈ (ω₀·dt)²/24 · 10π ≈ 9e-4 rad.
    val k = 4.0 * PI * PI
    val params = ShmParameters(
      mass = 1.0,
      springConstant = k,
      initialDisplacement = 0.5,
      initialVelocity = 0.25,
    )
    val engine = OscillationEngine(params, integratorType = OscillatorIntegratorType.VELOCITY_VERLET)

    var maxDisplacementErr = 0.0
    val steps = 5 * 240
    for (i in 1..steps) {
      assertTrue(engine.step(FIXED_DT))
      val exact = engine.analyticalStateAt(i * FIXED_DT)
      val err = abs(engine.displacement - exact.displacement)
      if (err > maxDisplacementErr) maxDisplacementErr = err
    }

    assertTrue("Velocity Verlet max displacement error too large: $maxDisplacementErr", maxDisplacementErr < 1e-3)
  }

  @Test
  fun test03_rk4AnalyticalDisplacementAndVelocityAgreement() {
    // Same oscillator parameters: 4th-order RK4 phase/amplitude drift over 5 periods is ~1e-7.
    val k = 4.0 * PI * PI
    val params = ShmParameters(
      mass = 1.0,
      springConstant = k,
      initialDisplacement = 0.5,
      initialVelocity = 0.25,
    )
    val engine = OscillationEngine(params, integratorType = OscillatorIntegratorType.RK4)

    var maxDisplacementErr = 0.0
    var maxVelocityErr = 0.0
    val steps = 5 * 240
    for (i in 1..steps) {
      assertTrue(engine.step(FIXED_DT))
      val exact = engine.analyticalStateAt(i * FIXED_DT)
      val dx = abs(engine.displacement - exact.displacement)
      val dv = abs(engine.velocity - exact.velocity)
      if (dx > maxDisplacementErr) maxDisplacementErr = dx
      if (dv > maxVelocityErr) maxVelocityErr = dv
    }

    assertTrue("RK4 max displacement error too large: $maxDisplacementErr", maxDisplacementErr < 1e-6)
    assertTrue("RK4 max velocity error too large: $maxVelocityErr", maxVelocityErr < 1e-5)
  }

  @Test
  fun test04_velocityVerletLongTermEnergyConservationOver50Periods() {
    // For Velocity Verlet on SHM with h = ω₀·dt = 2π/240 ≈ 0.02618,
    // exact bounded relative energy oscillation amplitude is h²/(4 - h²) ≈ 1.714e-4 with zero secular drift.
    val k = 4.0 * PI * PI
    val params = ShmParameters(
      mass = 1.0,
      springConstant = k,
      initialDisplacement = 1.0,
      initialVelocity = 0.0,
    )
    val engine = OscillationEngine(params, integratorType = OscillatorIntegratorType.VELOCITY_VERLET)
    val e0 = engine.initialTotalEnergy

    val stepsPerPeriod = 240
    val totalPeriods = 50
    val totalSteps = stepsPerPeriod * totalPeriods

    var maxRelEnergyErr = 0.0
    var earlyMaxRelErr = 0.0
    var lateMaxRelErr = 0.0

    for (step in 1..totalSteps) {
      assertTrue("Step $step unexpectedly failed", engine.step(FIXED_DT))
      val relErr = abs(engine.energy().totalEnergy - e0) / e0
      if (relErr > maxRelEnergyErr) maxRelEnergyErr = relErr
      if (step <= 10 * stepsPerPeriod && relErr > earlyMaxRelErr) earlyMaxRelErr = relErr
      if (step > 40 * stepsPerPeriod && relErr > lateMaxRelErr) lateMaxRelErr = relErr
    }

    assertTrue("Energy oscillation exceeded symplectic bound: $maxRelEnergyErr", maxRelEnergyErr < 2.5e-4)
    // Confirm no secular energy growth between periods 1–10 and periods 41–50.
    assertTrue(
      "Unexpected secular energy growth: early=$earlyMaxRelErr, late=$lateMaxRelErr",
      lateMaxRelErr < earlyMaxRelErr * 1.05,
    )
  }

  @Test
  fun test05_rk4FourDerivativeEvaluationsPerInternalSubstep() {
    // Single-substep case: ω₀ = 2 rad/s, dt = 1/240 s => 1 substep => 4 evaluations.
    val softEngine = OscillationEngine(
      ShmParameters(mass = 1.0, springConstant = 4.0, initialDisplacement = 1.0, initialVelocity = 0.0),
      integratorType = OscillatorIntegratorType.RK4,
    )
    assertTrue(softEngine.step(FIXED_DT))
    assertEquals(1, softEngine.lastSubsteps)
    assertEquals(4L, softEngine.derivativeEvaluationCount)

    // Multi-substep case: ω₀ = 100 rad/s, dt = 1/240 s => ω₀·dt = 0.4167 => 5 substeps => 20 evaluations.
    val stiffEngine = OscillationEngine(
      ShmParameters(mass = 1.0, springConstant = 10_000.0, initialDisplacement = 0.1, initialVelocity = 0.0),
      integratorType = OscillatorIntegratorType.RK4,
    )
    assertTrue(stiffEngine.step(FIXED_DT))
    assertEquals(5, stiffEngine.lastSubsteps)
    assertEquals(4L * stiffEngine.lastSubsteps, stiffEngine.derivativeEvaluationCount)

    stiffEngine.resetDerivativeCounter()
    assertEquals(0L, stiffEngine.derivativeEvaluationCount)
    assertTrue(stiffEngine.step(FIXED_DT))
    assertEquals(4L * stiffEngine.lastSubsteps, stiffEngine.derivativeEvaluationCount)
  }

  @Test
  fun test06_rk4FourthOrderConvergenceOnHalvedTimestep() {
    // ω₀ = 2.0 rad/s, integrated to T = 2.0 s with single-substep dt values satisfying ω₀·dt ≤ 0.1.
    val params = ShmParameters(
      mass = 1.0,
      springConstant = 4.0,
      initialDisplacement = 1.0,
      initialVelocity = 0.5,
    )

    fun globalErrorForSteps(numSteps: Int): Double {
      val engine = OscillationEngine(params, integratorType = OscillatorIntegratorType.RK4)
      val dt = 2.0 / numSteps
      repeat(numSteps) {
        assertTrue(engine.step(dt))
        assertEquals(1, engine.lastSubsteps)
      }
      val exact = engine.analyticalStateAt(2.0)
      return abs(engine.displacement - exact.displacement) + abs(engine.velocity - exact.velocity)
    }

    val err40 = globalErrorForSteps(40)   // dt = 0.05 s, ω₀·dt = 0.10
    val err80 = globalErrorForSteps(80)   // dt = 0.025 s, ω₀·dt = 0.05
    val err160 = globalErrorForSteps(160) // dt = 0.0125 s, ω₀·dt = 0.025

    val ratio1 = err40 / err80
    val ratio2 = err80 / err160

    assertTrue("Expected ~16x error reduction (40->80), got $ratio1", ratio1 in 15.0..17.0)
    assertTrue("Expected ~16x error reduction (80->160), got $ratio2", ratio2 in 15.0..17.0)
  }

  @Test
  fun test07_deterministicResultsForIdenticalInputsAndTimestepSequences() {
    val params = ShmParameters(
      mass = 0.75,
      springConstant = 12.0,
      initialDisplacement = -0.35,
      initialVelocity = 1.2,
    )
    val sequence = doubleArrayOf(0.002, 1.0 / 240.0, 0.01, 0.0033, 1.0 / 120.0, 0.025)

    for (integrator in OscillatorIntegratorType.entries) {
      val a = OscillationEngine(params, integratorType = integrator)
      val b = OscillationEngine(params, integratorType = integrator)

      for (dt in sequence) {
        assertTrue(a.step(dt))
        assertTrue(b.step(dt))
        assertEquals(a.displacement, b.displacement, 0.0)
        assertEquals(a.velocity, b.velocity, 0.0)
        assertEquals(a.simulationTime, b.simulationTime, 0.0)
        assertEquals(a.stepCount, b.stepCount)
        assertEquals(a.lastSubsteps, b.lastSubsteps)
        assertEquals(a.derivativeEvaluationCount, b.derivativeEvaluationCount)
      }
      assertEquals(a.snapshot(), b.snapshot())
    }
  }

  @Test
  fun test08_resetRestoresInitialConditionsAndSimulationTime() {
    val params = ShmParameters(
      mass = 1.5,
      springConstant = 24.0,
      initialDisplacement = 0.4,
      initialVelocity = -0.8,
    )

    for (integrator in OscillatorIntegratorType.entries) {
      val engine = OscillationEngine(params, integratorType = integrator)
      repeat(50) { assertTrue(engine.step(FIXED_DT)) }
      val firstRunSnap = engine.snapshot()

      engine.reset()
      assertEquals(params.initialDisplacement, engine.displacement, 0.0)
      assertEquals(params.initialVelocity, engine.velocity, 0.0)
      assertEquals(0.0, engine.simulationTime, 0.0)
      assertEquals(0L, engine.stepCount)
      assertEquals(0, engine.lastSubsteps)
      assertEquals(0L, engine.derivativeEvaluationCount)
      assertEquals(params.initialTotalEnergy, engine.energy().totalEnergy, 0.0)

      repeat(50) { assertTrue(engine.step(FIXED_DT)) }
      assertEquals(firstRunSnap, engine.snapshot())
    }
  }

  @Test
  fun test09_invalidParameterRejectionIncludingNaNInfinityAndOverflow() {
    // Mass validation
    assertThrowsIllegalArgument { ShmParameters(0.0, 1.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(-2.0, 1.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(Double.NaN, 1.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(Double.POSITIVE_INFINITY, 1.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(Double.NEGATIVE_INFINITY, 1.0, 0.0, 0.0) }

    // Spring constant validation
    assertThrowsIllegalArgument { ShmParameters(1.0, -0.001, 0.0, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(1.0, Double.NaN, 0.0, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(1.0, Double.POSITIVE_INFINITY, 0.0, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(1.0, Double.NEGATIVE_INFINITY, 0.0, 0.0) }

    // Initial state validation
    assertThrowsIllegalArgument { ShmParameters(1.0, 1.0, Double.NaN, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(1.0, 1.0, Double.NEGATIVE_INFINITY, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(1.0, 1.0, 0.0, Double.NaN) }
    assertThrowsIllegalArgument { ShmParameters(1.0, 1.0, 0.0, Double.POSITIVE_INFINITY) }

    // Derived ratio/omega overflow
    assertThrowsIllegalArgument { ShmParameters(1e-300, 1e300, 0.0, 0.0) }

    // Engine configuration validation
    val valid = ShmParameters(1.0, 1.0, 1.0, 0.0)
    assertThrowsIllegalArgument { OscillationEngine(valid, maxPhaseStep = 0.0) }
    assertThrowsIllegalArgument { OscillationEngine(valid, maxPhaseStep = -0.1) }
    assertThrowsIllegalArgument { OscillationEngine(valid, maxPhaseStep = Double.NaN) }
    assertThrowsIllegalArgument { OscillationEngine(valid, maxInternalSubsteps = 0) }
  }

  @Test
  fun test10_phaseBasedSubsteppingAndMaxSubstepRejection() {
    // Case A: ω₀ = 200 rad/s, dt = 1/240 s => ω₀·dt = 0.8333 rad => ceil(8.333) = 9 substeps.
    val stiff = OscillationEngine(
      ShmParameters(mass = 1.0, springConstant = 40_000.0, initialDisplacement = 0.05, initialVelocity = 0.0),
      integratorType = OscillatorIntegratorType.VELOCITY_VERLET,
    )
    assertTrue(stiff.step(FIXED_DT))
    assertEquals(9, stiff.lastSubsteps)
    val actualPhase = stiff.omega0 * (FIXED_DT / stiff.lastSubsteps)
    assertTrue("Phase per substep $actualPhase exceeded $MAX_OSCILLATION_PHASE_STEP", actualPhase <= MAX_OSCILLATION_PHASE_STEP)

    // Case B: Just within 256-substep cap (ω₀ = 250 rad/s, dt = 0.1 s => ω₀·dt = 25.0 ≤ 25.6).
    val withinCap = OscillationEngine(
      ShmParameters(mass = 1.0, springConstant = 62_500.0, initialDisplacement = 0.05, initialVelocity = 0.0),
      integratorType = OscillatorIntegratorType.RK4,
    )
    assertTrue(withinCap.step(0.1))
    assertTrue(withinCap.lastSubsteps <= MAX_INTERNAL_SUBSTEPS)
    assertTrue(withinCap.omega0 * (0.1 / withinCap.lastSubsteps) <= MAX_OSCILLATION_PHASE_STEP)

    // Case C: Exceeds 256-substep cap (ω₀ = 257 rad/s, dt = 0.1 s => ω₀·dt = 25.7 > 25.6).
    val beyondCap = OscillationEngine(
      ShmParameters(mass = 1.0, springConstant = 257.0 * 257.0, initialDisplacement = 0.05, initialVelocity = 0.0),
      integratorType = OscillatorIntegratorType.VELOCITY_VERLET,
    )
    assertFalse(beyondCap.step(0.1))
    assertEquals(0L, beyondCap.stepCount)
    assertEquals(0.0, beyondCap.simulationTime, 0.0)
  }

  @Test
  fun test11_failedStepAtomicityPreservesPreviousState() {
    // ω₀ = 20 rad/s => max single-step dt within 256 substeps is 25.6 / 20 = 1.28 s.
    val params = ShmParameters(
      mass = 1.0,
      springConstant = 400.0,
      initialDisplacement = 0.3,
      initialVelocity = -0.6,
    )
    val invalidTimesteps = doubleArrayOf(
      0.0,
      -0.01,
      Double.NaN,
      Double.POSITIVE_INFINITY,
      Double.NEGATIVE_INFINITY,
      2.0, // ω₀·dt = 40.0 > 256 * 0.1 = 25.6
    )

    for (integrator in OscillatorIntegratorType.entries) {
      val engine = OscillationEngine(params, integratorType = integrator)
      repeat(10) { assertTrue(engine.step(FIXED_DT)) }
      val baseline = engine.snapshot()

      for (badDt in invalidTimesteps) {
        assertFalse("Expected rejection for dt=$badDt ($integrator)", engine.step(badDt))
        assertEquals("State mutated after rejected dt=$badDt ($integrator)", baseline, engine.snapshot())
      }
    }
  }
}
