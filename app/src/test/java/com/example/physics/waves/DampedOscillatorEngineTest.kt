package com.example.physics.waves

import com.example.physics.FIXED_DT
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

class DampedOscillatorEngineTest {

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
  fun test01_naturalFrequencyDampingRatioAndRegimeClassification() {
    // m = 2 kg, k = 18 N/m => ω₀ = 3 rad/s, critical b = 2 * sqrt(36) = 12 N·s/m.
    val baseShm = ShmParameters(mass = 2.0, springConstant = 18.0, initialDisplacement = 0.5, initialVelocity = 0.0)

    val undamped = DampedOscillatorParameters(baseShm, dampingCoefficient = 0.0)
    assertEquals(3.0, undamped.omega0, 1e-15)
    assertEquals(0.0, undamped.gamma, 0.0)
    assertEquals(0.0, undamped.dampingRatio, 0.0)
    assertEquals(DampingRegime.UNDERDAMPED, undamped.regime)
    assertEquals(3.0, undamped.dampedAngularFrequency, 1e-15)

    val under = DampedOscillatorParameters(baseShm, dampingCoefficient = 3.0)
    assertEquals(0.75, under.gamma, 1e-15)
    assertEquals(0.25, under.dampingRatio, 1e-15)
    assertEquals(DampingRegime.UNDERDAMPED, under.regime)
    assertEquals(3.0 * sqrt(1.0 - 0.0625), under.dampedAngularFrequency, 1e-15)

    val critical = DampedOscillatorParameters(baseShm, dampingCoefficient = 12.0)
    assertEquals(3.0, critical.gamma, 1e-15)
    assertEquals(1.0, critical.dampingRatio, 1e-15)
    assertEquals(DampingRegime.CRITICALLY_DAMPED, critical.regime)
    assertEquals(0.0, critical.dampedAngularFrequency, 0.0)

    val over = DampedOscillatorParameters(baseShm, dampingCoefficient = 20.0)
    assertEquals(5.0, over.gamma, 1e-15)
    assertEquals(5.0 / 3.0, over.dampingRatio, 1e-15)
    assertEquals(DampingRegime.OVERDAMPED, over.regime)
    assertEquals(0.0, over.dampedAngularFrequency, 0.0)
    // λ_max = γ + sqrt(γ² - ω₀²) = 5 + sqrt(25 - 9) = 9 s⁻¹
    assertEquals(9.0, over.lambdaMax, 1e-14)
  }

  @Test
  fun test02_underdampedAnalyticalDisplacementAndVelocityAgreement() {
    // ω₀ = 2π rad/s, ζ = 0.15 => b = 2 * ζ * ω₀ * m
    val m = 1.0
    val omega0 = 2.0 * PI
    val k = m * omega0 * omega0
    val b = 2.0 * 0.15 * omega0 * m
    val params = DampedOscillatorParameters(
      ShmParameters(mass = m, springConstant = k, initialDisplacement = 0.8, initialVelocity = -0.5),
      dampingCoefficient = b,
    )
    assertEquals(DampingRegime.UNDERDAMPED, params.regime)

    val engine = DampedOscillatorEngine(params)
    var maxDx = 0.0
    var maxDv = 0.0
    val steps = 5 * 240 // 5 natural periods
    for (i in 1..steps) {
      assertTrue(engine.step(FIXED_DT))
      val exact = engine.analyticalStateAt(i * FIXED_DT)
      val dx = abs(engine.displacement - exact.displacement)
      val dv = abs(engine.velocity - exact.velocity)
      if (dx > maxDx) maxDx = dx
      if (dv > maxDv) maxDv = dv
    }

    assertTrue("Underdamped max displacement error too large: $maxDx", maxDx < 1e-6)
    assertTrue("Underdamped max velocity error too large: $maxDv", maxDv < 1e-5)
  }

  @Test
  fun test03_criticallyDampedAnalyticalDisplacementAndVelocityAgreement() {
    // m = 1 kg, k = 16 N/m => ω₀ = 4 rad/s, critical b = 8 N·s/m.
    val params = DampedOscillatorParameters(
      ShmParameters(mass = 1.0, springConstant = 16.0, initialDisplacement = 0.6, initialVelocity = 1.2),
      dampingCoefficient = 8.0,
    )
    assertEquals(DampingRegime.CRITICALLY_DAMPED, params.regime)

    val engine = DampedOscillatorEngine(params)
    var maxDx = 0.0
    var maxDv = 0.0
    val steps = 3 * 240 // 3.0 s = 12 decay time constants
    for (i in 1..steps) {
      assertTrue(engine.step(FIXED_DT))
      val exact = engine.analyticalStateAt(i * FIXED_DT)
      val dx = abs(engine.displacement - exact.displacement)
      val dv = abs(engine.velocity - exact.velocity)
      if (dx > maxDx) maxDx = dx
      if (dv > maxDv) maxDv = dv
    }

    assertTrue("Critically damped max displacement error too large: $maxDx", maxDx < 1e-8)
    assertTrue("Critically damped max velocity error too large: $maxDv", maxDv < 1e-7)
    // Verify expected decay without oscillation (initial v0 > 0 rises once then approaches 0 from above).
    assertTrue(engine.displacement > 0.0 && engine.displacement < 1e-4)
  }

  @Test
  fun test04_overdampedAnalyticalDisplacementAndVelocityAgreement() {
    // m = 1 kg, k = 9 N/m => ω₀ = 3 rad/s, b = 10 N·s/m => γ = 5, ζ = 5/3, β = 4, r1 = -1, r2 = -9.
    val params = DampedOscillatorParameters(
      ShmParameters(mass = 1.0, springConstant = 9.0, initialDisplacement = 1.0, initialVelocity = -0.5),
      dampingCoefficient = 10.0,
    )
    assertEquals(DampingRegime.OVERDAMPED, params.regime)

    val engine = DampedOscillatorEngine(params)
    var maxDx = 0.0
    var maxDv = 0.0
    // Test both hyperbolic region (βt ≤ 10) and large-t direct-root region (βt > 10, up to βt = 16).
    val steps = 4 * 240 // 4.0 s
    for (i in 1..steps) {
      assertTrue(engine.step(FIXED_DT))
      val exact = engine.analyticalStateAt(i * FIXED_DT)
      val dx = abs(engine.displacement - exact.displacement)
      val dv = abs(engine.velocity - exact.velocity)
      if (dx > maxDx) maxDx = dx
      if (dv > maxDv) maxDv = dv
    }

    assertTrue("Overdamped max displacement error too large: $maxDx", maxDx < 1e-7)
    assertTrue("Overdamped max velocity error too large: $maxDv", maxDv < 1e-6)

    // Verify large-t analytical stability (no overflow when βt >> 10).
    val farFuture = engine.analyticalStateAt(50.0)
    assertTrue(farFuture.displacement.isFinite() && farFuture.velocity.isFinite())
    assertEquals(0.0, farFuture.displacement, 1e-18)
  }

  @Test
  fun test05_nearCriticalDampingBoundaryBothSides() {
    val m = 1.0
    val k = 16.0 // ω₀ = 4 rad/s, b_crit = 8.0
    val bCrit = 2.0 * sqrt(k * m)
    val shm = ShmParameters(mass = m, springConstant = k, initialDisplacement = 0.75, initialVelocity = -0.4)

    val critParams = DampedOscillatorParameters(shm, bCrit)
    val critEngine = DampedOscillatorEngine(critParams)

    val deltas = doubleArrayOf(1e-3, 1e-6, 1e-9)
    for (eps in deltas) {
      val underParams = DampedOscillatorParameters(shm, bCrit * (1.0 - eps))
      val overParams = DampedOscillatorParameters(shm, bCrit * (1.0 + eps))
      assertEquals("Expected underdamped at 1-$eps", DampingRegime.UNDERDAMPED, underParams.regime)
      assertEquals("Expected overdamped at 1+$eps", DampingRegime.OVERDAMPED, overParams.regime)

      val underEngine = DampedOscillatorEngine(underParams)
      val overEngine = DampedOscillatorEngine(overParams)

      val steps = 240 // 1.0 s
      for (i in 1..steps) {
        assertTrue(underEngine.step(FIXED_DT))
        assertTrue(overEngine.step(FIXED_DT))
        val exactU = underEngine.analyticalStateAt(i * FIXED_DT)
        val exactO = overEngine.analyticalStateAt(i * FIXED_DT)
        assertTrue("Underdamped analytical mismatch at eps=$eps: ${abs(underEngine.displacement - exactU.displacement)}",
          abs(underEngine.displacement - exactU.displacement) < 1e-7)
        assertTrue("Underdamped velocity mismatch at eps=$eps: ${abs(underEngine.velocity - exactU.velocity)}",
          abs(underEngine.velocity - exactU.velocity) < 1e-6)
        assertTrue("Overdamped analytical mismatch at eps=$eps: ${abs(overEngine.displacement - exactO.displacement)}",
          abs(overEngine.displacement - exactO.displacement) < 1e-7)
        assertTrue("Overdamped velocity mismatch at eps=$eps: ${abs(overEngine.velocity - exactO.velocity)}",
          abs(overEngine.velocity - exactO.velocity) < 1e-6)
      }

      // Near-critical states must smoothly approach the critically damped analytical reference.
      val ref = critEngine.analyticalStateAt(1.0)
      val bound = if (eps >= 1e-4) 1e-2 else eps * 20.0
      assertTrue("Continuity failed on underdamped side for eps=$eps", abs(underEngine.displacement - ref.displacement) < bound)
      assertTrue("Continuity failed on overdamped side for eps=$eps", abs(overEngine.displacement - ref.displacement) < bound)
    }
  }

  @Test
  fun test06_zeroDampingEquivalenceWithStage6BRk4ShmEngine() {
    val shm = ShmParameters(
      mass = 1.25,
      springConstant = 20.0,
      initialDisplacement = 0.45,
      initialVelocity = -0.9,
    )
    val undampedShm = OscillationEngine(shm, integratorType = OscillatorIntegratorType.RK4)
    val zeroDamped = DampedOscillatorEngine(DampedOscillatorParameters(shm, dampingCoefficient = 0.0))

    val steps = 480 // 2.0 s
    for (i in 1..steps) {
      assertTrue(undampedShm.step(FIXED_DT))
      assertTrue(zeroDamped.step(FIXED_DT))
      assertEquals(undampedShm.lastSubsteps, zeroDamped.lastSubsteps)
      assertEquals(undampedShm.derivativeEvaluationCount, zeroDamped.derivativeEvaluationCount)
      assertEquals(undampedShm.displacement, zeroDamped.displacement, 1e-14)
      assertEquals(undampedShm.velocity, zeroDamped.velocity, 1e-14)
      assertEquals(0.0, zeroDamped.dissipatedEnergy, 0.0)
    }
  }

  @Test
  fun test07_mechanicalEnergyDecaysUnderPositiveDamping() {
    val m = 1.0
    val k = 16.0 // ω₀ = 4, b_crit = 8
    val regimes = listOf(
      DampedOscillatorParameters(ShmParameters(m, k, 1.0, 0.2), dampingCoefficient = 1.2),  // underdamped
      DampedOscillatorParameters(ShmParameters(m, k, 1.0, 0.2), dampingCoefficient = 8.0),  // critical
      DampedOscillatorParameters(ShmParameters(m, k, 1.0, 0.2), dampingCoefficient = 16.0), // overdamped
    )

    for (params in regimes) {
      val engine = DampedOscillatorEngine(params)
      var prevEnergy = engine.mechanicalEnergy().totalEnergy
      val initialEnergy = prevEnergy
      repeat(480) { stepIdx ->
        assertTrue(engine.step(FIXED_DT))
        val currEnergy = engine.mechanicalEnergy().totalEnergy
        // Allow only tiny floating-point/RK4 discretization slack when v ≈ 0 at turning points.
        assertTrue(
          "Mechanical energy increased in ${params.regime} at step $stepIdx: prev=$prevEnergy curr=$currEnergy",
          currEnergy <= prevEnergy + 1e-11 * initialEnergy,
        )
        prevEnergy = currEnergy
      }
      assertTrue("Mechanical energy did not significantly decay in ${params.regime}", prevEnergy < initialEnergy * 0.25)
    }
  }

  @Test
  fun test08_energyDissipationAndWorkBalanceAccuracy() {
    val m = 1.0
    val k = 25.0 // ω₀ = 5 rad/s
    val cases = listOf(
      DampedOscillatorParameters(ShmParameters(m, k, 0.8, 1.0), dampingCoefficient = 1.5),  // underdamped
      DampedOscillatorParameters(ShmParameters(m, k, 0.8, 1.0), dampingCoefficient = 10.0), // critical
      DampedOscillatorParameters(ShmParameters(m, k, 0.8, 1.0), dampingCoefficient = 20.0), // overdamped
    )

    for (params in cases) {
      val engine = DampedOscillatorEngine(params)
      val e0 = engine.initialTotalEnergy
      var maxRelBalanceErr = 0.0

      repeat(480) {
        assertTrue(engine.step(FIXED_DT))
        val snap = engine.snapshot()
        assertTrue("Dissipated energy must be positive", snap.dissipatedEnergy > 0.0)
        // Ensure mechanical energy and total accounted energy remain distinct quantities.
        assertTrue(snap.mechanicalEnergy.totalEnergy < snap.totalAccountedEnergy)
        val relErr = abs(snap.energyBalanceError) / e0
        if (relErr > maxRelBalanceErr) maxRelBalanceErr = relErr
      }

      assertTrue(
        "Energy balance error too large for ${params.regime}: $maxRelBalanceErr",
        maxRelBalanceErr < 1e-6,
      )
    }
  }

  @Test
  fun test09_fourRk4DerivativeEvaluationsPerInternalSubstep() {
    // Soft case: ω₀ = 2, λ_max = 1 => stabilityRate = 2, dt = 1/240 => 1 substep => 4 evals.
    val soft = DampedOscillatorEngine(
      DampedOscillatorParameters(ShmParameters(1.0, 4.0, 0.5, 0.0), dampingCoefficient = 2.0),
    )
    assertTrue(soft.step(FIXED_DT))
    assertEquals(1, soft.lastSubsteps)
    assertEquals(4L, soft.derivativeEvaluationCount)

    // Stiff overdamped case: ω₀ = 2, b = 400 => γ = 200, λ_max ≈ 399.99 > ω₀.
    // stabilityRate * (1/240) ≈ 1.667 => ceil(16.67) = 17 substeps => 68 evaluations.
    val stiff = DampedOscillatorEngine(
      DampedOscillatorParameters(ShmParameters(1.0, 4.0, 0.5, 0.0), dampingCoefficient = 400.0),
    )
    assertTrue(stiff.step(FIXED_DT))
    assertTrue("Expected multi-substep execution, got ${stiff.lastSubsteps}", stiff.lastSubsteps >= 17)
    assertEquals(4L * stiff.lastSubsteps, stiff.derivativeEvaluationCount)

    stiff.resetDerivativeCounter()
    assertEquals(0L, stiff.derivativeEvaluationCount)
    assertTrue(stiff.step(FIXED_DT))
    assertEquals(4L * stiff.lastSubsteps, stiff.derivativeEvaluationCount)
  }

  @Test
  fun test10_fourthOrderConvergenceUnderTimestepRefinement() {
    // m = 1, k = 4 (ω₀ = 2), b = 1 (γ = 0.5, ζ = 0.25) => stabilityRate = 2.0.
    // With T = 2.0 s and steps = 40, 80, 160, stabilityRate * dt ≤ 0.1 so every step uses 1 substep.
    val params = DampedOscillatorParameters(
      ShmParameters(mass = 1.0, springConstant = 4.0, initialDisplacement = 1.0, initialVelocity = 0.5),
      dampingCoefficient = 1.0,
    )

    fun errorForSteps(n: Int): Double {
      val engine = DampedOscillatorEngine(params)
      val dt = 2.0 / n
      repeat(n) {
        assertTrue(engine.step(dt))
        assertEquals(1, engine.lastSubsteps)
      }
      val exact = engine.analyticalStateAt(2.0)
      return abs(engine.displacement - exact.displacement) + abs(engine.velocity - exact.velocity)
    }

    val e40 = errorForSteps(40)
    val e80 = errorForSteps(80)
    val e160 = errorForSteps(160)

    val ratio1 = e40 / e80
    val ratio2 = e80 / e160

    assertTrue("Expected ~16x convergence (40->80), got $ratio1", ratio1 in 15.0..17.0)
    assertTrue("Expected ~16x convergence (80->160), got $ratio2", ratio2 in 15.0..17.0)
  }

  @Test
  fun test11_fastestDecayRateSubstepLimitingForStiffOverdampedCase() {
    // Low natural frequency ω₀ = 1.0 rad/s, extreme viscous damping b = 1000 N·s/m, m = 1.0 kg.
    // γ = 500 s⁻¹, λ_max ≈ 999.999 s⁻¹ (far exceeds ω₀!).
    val params = DampedOscillatorParameters(
      ShmParameters(mass = 1.0, springConstant = 1.0, initialDisplacement = 0.5, initialVelocity = 0.0),
      dampingCoefficient = 1000.0,
    )
    assertEquals(DampingRegime.OVERDAMPED, params.regime)
    assertTrue(params.lambdaMax > 999.0 && params.lambdaMax > params.omega0 * 900.0)

    val engine = DampedOscillatorEngine(params)
    assertTrue(engine.step(FIXED_DT))
    val actualRateDt = engine.stabilityRate * (FIXED_DT / engine.lastSubsteps)
    assertTrue("Substep limit violated: $actualRateDt > $MAX_OSCILLATION_PHASE_STEP", actualRateDt <= MAX_OSCILLATION_PHASE_STEP)
    assertTrue(engine.lastSubsteps in 42..MAX_INTERNAL_SUBSTEPS)

    // Verify fast mode decays accurately against the analytical root solution.
    val exact = engine.analyticalStateAt(FIXED_DT)
    assertEquals(exact.displacement, engine.displacement, 1e-6)
    assertEquals(exact.velocity, engine.velocity, 1e-5)
    assertTrue(abs(engine.snapshot().relativeEnergyBalanceError) < 1e-4)
  }

  @Test
  fun test12_rejectionWhenMoreThan256SubstepsRequired() {
    // Case A: High natural frequency (ω₀ = 257, dt = 0.1 => 25.7 > 25.6).
    val stiffSpring = DampedOscillatorEngine(
      DampedOscillatorParameters(
        ShmParameters(1.0, 257.0 * 257.0, 0.2, 0.0),
        dampingCoefficient = 1.0,
      ),
    )
    assertFalse(stiffSpring.step(0.1))
    assertEquals(0L, stiffSpring.stepCount)

    // Case B: Low ω₀ = 1.0, but stiff overdamped λ_max ≈ 300 => dt = 0.1 requires ~300 > 256 substeps.
    val stiffDamped = DampedOscillatorEngine(
      DampedOscillatorParameters(
        ShmParameters(1.0, 1.0, 0.2, 0.0),
        dampingCoefficient = 300.0,
      ),
    )
    assertTrue(stiffDamped.lambdaMax > 299.0)
    assertFalse(stiffDamped.step(0.1))
    assertEquals(0L, stiffDamped.stepCount)

    // Just inside the 256 limit succeeds: λ_max ≈ 200, dt = 0.1 => ~200 substeps ≤ 256.
    val withinCap = DampedOscillatorEngine(
      DampedOscillatorParameters(
        ShmParameters(1.0, 1.0, 0.2, 0.0),
        dampingCoefficient = 200.0,
      ),
    )
    assertTrue(withinCap.step(0.1))
    assertTrue(withinCap.lastSubsteps <= MAX_INTERNAL_SUBSTEPS)
    assertTrue(withinCap.stabilityRate * (0.1 / withinCap.lastSubsteps) <= MAX_OSCILLATION_PHASE_STEP)
  }

  @Test
  fun test13_atomicityAfterRejectedOrNonFiniteSteps() {
    val params = DampedOscillatorParameters(
      ShmParameters(mass = 1.0, springConstant = 400.0, initialDisplacement = 0.4, initialVelocity = -0.3),
      dampingCoefficient = 12.0,
    )
    val engine = DampedOscillatorEngine(params)
    repeat(15) { assertTrue(engine.step(FIXED_DT)) }
    val baseline = engine.snapshot()

    val badTimesteps = doubleArrayOf(
      0.0,
      -0.01,
      Double.NaN,
      Double.POSITIVE_INFINITY,
      Double.NEGATIVE_INFINITY,
      2.0, // exceeds 256 substeps since stabilityRate > 20
    )

    for (dt in badTimesteps) {
      assertFalse("Expected rejection for dt=$dt", engine.step(dt))
      assertEquals("State mutated on rejected dt=$dt", baseline, engine.snapshot())
    }
  }

  @Test
  fun test14_resetAndDeterministicExecution() {
    val params = DampedOscillatorParameters(
      ShmParameters(mass = 0.8, springConstant = 18.0, initialDisplacement = -0.6, initialVelocity = 1.1),
      dampingCoefficient = 2.4,
    )
    val dts = doubleArrayOf(0.002, FIXED_DT, 0.008, 0.015, 0.004)

    val a = DampedOscillatorEngine(params)
    val b = DampedOscillatorEngine(params)
    for (dt in dts) {
      assertTrue(a.step(dt))
      assertTrue(b.step(dt))
      assertEquals(a.snapshot(), b.snapshot())
    }

    val firstRun = a.snapshot()
    a.reset()
    assertEquals(params.initialDisplacement, a.displacement, 0.0)
    assertEquals(params.initialVelocity, a.velocity, 0.0)
    assertEquals(0.0, a.simulationTime, 0.0)
    assertEquals(0.0, a.dissipatedEnergy, 0.0)
    assertEquals(0L, a.stepCount)
    assertEquals(0, a.lastSubsteps)
    assertEquals(0L, a.derivativeEvaluationCount)

    for (dt in dts) assertTrue(a.step(dt))
    assertEquals(firstRun, a.snapshot())
  }

  @Test
  fun test15_invalidParameterRejection() {
    val validShm = ShmParameters(mass = 1.0, springConstant = 10.0, initialDisplacement = 0.5, initialVelocity = 0.0)

    // Negative / non-finite damping
    assertThrowsIllegalArgument { DampedOscillatorParameters(validShm, -0.001) }
    assertThrowsIllegalArgument { DampedOscillatorParameters(validShm, Double.NaN) }
    assertThrowsIllegalArgument { DampedOscillatorParameters(validShm, Double.POSITIVE_INFINITY) }
    assertThrowsIllegalArgument { DampedOscillatorParameters(validShm, Double.NEGATIVE_INFINITY) }

    // k == 0 is allowed in Stage 6B ShmParameters, but rejected for DampedOscillatorParameters.
    val zeroK = ShmParameters(mass = 1.0, springConstant = 0.0, initialDisplacement = 0.5, initialVelocity = 1.0)
    assertThrowsIllegalArgument { DampedOscillatorParameters(zeroK, 1.0) }

    // Derived gamma / zeta overflow
    val tinyMass = ShmParameters(mass = 1e-300, springConstant = 1.0, initialDisplacement = 0.0, initialVelocity = 0.0)
    assertThrowsIllegalArgument { DampedOscillatorParameters(tinyMass, 1e20) }

    // Invalid mass / spring constants rejected by ShmParameters
    assertThrowsIllegalArgument { ShmParameters(0.0, 10.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(-1.0, 10.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(1.0, -5.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { ShmParameters(Double.NaN, 10.0, 0.0, 0.0) }

    // Invalid engine limits
    val validParams = DampedOscillatorParameters(validShm, 2.0)
    assertThrowsIllegalArgument { DampedOscillatorEngine(validParams, maxPhaseStep = 0.0) }
    assertThrowsIllegalArgument { DampedOscillatorEngine(validParams, maxPhaseStep = Double.NaN) }
    assertThrowsIllegalArgument { DampedOscillatorEngine(validParams, maxInternalSubsteps = 0) }
  }
}
