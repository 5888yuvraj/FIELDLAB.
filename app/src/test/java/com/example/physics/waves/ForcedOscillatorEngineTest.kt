package com.example.physics.waves

import com.example.physics.FIXED_DT
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ForcedOscillatorEngineTest {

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
  fun test01_parameterValidationAndZeroForceHandling() {
    assertThrowsIllegalArgument { PeriodicDrivingForce(-1.0, 2.0, 0.0) }
    assertThrowsIllegalArgument { PeriodicDrivingForce(Double.NaN, 2.0, 0.0) }
    assertThrowsIllegalArgument { PeriodicDrivingForce(Double.POSITIVE_INFINITY, 2.0, 0.0) }
    assertThrowsIllegalArgument { PeriodicDrivingForce(1.0, -0.1, 0.0) }
    assertThrowsIllegalArgument { PeriodicDrivingForce(1.0, Double.NaN, 0.0) }
    assertThrowsIllegalArgument { PeriodicDrivingForce(1.0, Double.POSITIVE_INFINITY, 0.0) }
    assertThrowsIllegalArgument { PeriodicDrivingForce(1.0, 2.0, Double.NaN) }
    assertThrowsIllegalArgument { PeriodicDrivingForce(1.0, 2.0, Double.NEGATIVE_INFINITY) }

    // Overflow in F0 / m rejected cleanly
    val tinyMass = DampedOscillatorParameters(ShmParameters(1e-300, 1.0, 0.0, 0.0), 0.1)
    assertThrowsIllegalArgument { ForcedOscillatorParameters(tinyMass, PeriodicDrivingForce(1e20, 1.0, 0.0)) }

    // Zero force and zero frequency are valid.
    val normal = DampedOscillatorParameters(ShmParameters(1.0, 4.0, 0.5, 0.0), 0.5)
    val zeroForce = ForcedOscillatorParameters(normal, PeriodicDrivingForce(0.0, 0.0, 0.7))
    val resp = zeroForce.steadyStateResponse()
    assertTrue(resp is SteadyStateResponse.Bounded)
    val bounded = resp as SteadyStateResponse.Bounded
    assertEquals(0.0, bounded.amplitude, 0.0)
    assertEquals(0.0, bounded.phaseLagRadians, 0.0)
    assertEquals(0.0, zeroForce.drivingForce.forceAt(3.5), 0.0)
  }

  @Test
  fun test02_timeDependentForceEvaluationIncludingStaticZeroFrequency() {
    val m = 2.0
    val k = 8.0
    val b = 0.0
    val f0 = 4.0
    val omega = 3.0
    val phi = PI / 3.0
    val params = ForcedOscillatorParameters(
      DampedOscillatorParameters(ShmParameters(m, k, 0.0, 0.0), b),
      PeriodicDrivingForce(f0, omega, phi),
    )
    val engine = ForcedOscillatorEngine(params)

    assertEquals(f0 * cos(phi), engine.drivingForceAt(0.0), 1e-15)
    assertEquals(f0 * cos(omega * 0.7 + phi), engine.drivingForceAt(0.7), 1e-15)
    // At t = 0, x = 0, v = 0 => a(0) = F(0) / m
    assertEquals(f0 * cos(phi) / m, engine.accelerationAt(0.0, 0.0, 0.0), 1e-15)

    // Zero driving frequency behaves as a constant force F0 * cos(phi) -> static equilibrium x_ss = F0*cos(phi)/k.
    val staticParams = ForcedOscillatorParameters(
      DampedOscillatorParameters(ShmParameters(1.0, 10.0, 0.0, 0.0), dampingCoefficient = 2.0),
      PeriodicDrivingForce(amplitude = 5.0, angularFrequency = 0.0, phaseRadians = PI / 3.0),
    )
    val staticEngine = ForcedOscillatorEngine(staticParams)
    val ss = staticEngine.steadyStateAt(1.0)
    assertNotNull(ss)
    assertEquals(0.5 * cos(PI / 3.0), ss!!.displacement, 1e-15)
    assertEquals(0.0, ss.velocity, 0.0)
    repeat(12 * 240) { assertTrue(staticEngine.step(FIXED_DT)) }
    assertEquals(ss.displacement, staticEngine.displacement, 1e-4)
    assertTrue(abs(staticEngine.velocity) < 1e-4)
  }

  @Test
  fun test03_rk4DerivativeEvaluationCount() {
    val soft = ForcedOscillatorEngine(
      ForcedOscillatorParameters(
        DampedOscillatorParameters(ShmParameters(1.0, 4.0, 0.0, 0.0), 0.5),
        PeriodicDrivingForce(2.0, 3.0, 0.0),
      )
    )
    assertTrue(soft.step(FIXED_DT))
    assertEquals(1, soft.lastSubsteps)
    assertEquals(4L, soft.derivativeEvaluationCount)

    // High driving frequency ω = 120 rad/s forces ceil(120/240 / 0.1) = 5 substeps => 20 evals.
    val highFreq = ForcedOscillatorEngine(
      ForcedOscillatorParameters(
        DampedOscillatorParameters(ShmParameters(1.0, 4.0, 0.0, 0.0), 0.5),
        PeriodicDrivingForce(2.0, 120.0, 0.0),
      )
    )
    assertTrue(highFreq.step(FIXED_DT))
    assertEquals(5, highFreq.lastSubsteps)
    assertEquals(4L * highFreq.lastSubsteps, highFreq.derivativeEvaluationCount)

    highFreq.resetDerivativeCounter()
    assertEquals(0L, highFreq.derivativeEvaluationCount)
    assertTrue(highFreq.step(FIXED_DT))
    assertEquals(4L * highFreq.lastSubsteps, highFreq.derivativeEvaluationCount)
  }

  @Test
  fun test04_zeroForceEquivalenceWithStage6C() {
    val dampedParams = DampedOscillatorParameters(
      ShmParameters(mass = 1.2, springConstant = 18.0, initialDisplacement = 0.45, initialVelocity = -0.8),
      dampingCoefficient = 1.8,
    )
    val stage6C = DampedOscillatorEngine(dampedParams)
    val forcedZero = ForcedOscillatorEngine(
      ForcedOscillatorParameters(dampedParams, PeriodicDrivingForce(0.0, 2.0, 0.5)),
    )

    repeat(480) {
      assertTrue(stage6C.step(FIXED_DT))
      assertTrue(forcedZero.step(FIXED_DT))
      assertEquals(stage6C.lastSubsteps, forcedZero.lastSubsteps)
      assertEquals(stage6C.derivativeEvaluationCount, forcedZero.derivativeEvaluationCount)
      assertEquals(stage6C.displacement, forcedZero.displacement, 1e-14)
      assertEquals(stage6C.velocity, forcedZero.velocity, 1e-14)
      assertEquals(stage6C.dissipatedEnergy, forcedZero.dissipatedEnergy, 1e-14)
      assertEquals(0.0, forcedZero.drivingWork, 0.0)
    }
  }

  @Test
  fun test05_theoreticalSteadyStateAmplitudeAndPhase() {
    val m = 2.0
    val k = 32.0 // ω₀ = 4.0 rad/s
    val b = 4.0
    val f0 = 10.0

    // At resonance (ω = ω₀ = 4.0): A = F0 / (b*ω₀) = 10 / 16 = 0.625 m, δ = π/2.
    val atRes = ForcedOscillatorParameters(
      DampedOscillatorParameters(ShmParameters(m, k, 0.0, 0.0), b),
      PeriodicDrivingForce(f0, 4.0, 0.25),
    ).steadyStateResponse() as SteadyStateResponse.Bounded
    assertEquals(10.0 / 16.0, atRes.amplitude, 1e-15)
    assertEquals(PI / 2.0, atRes.phaseLagRadians, 1e-15)

    // Off-resonance (ω = 2.0): k - mω² = 24, bω = 8 => A = 10/hypot(24,8), δ = atan2(8, 24).
    val below = ForcedOscillatorParameters(
      DampedOscillatorParameters(ShmParameters(m, k, 0.0, 0.0), b),
      PeriodicDrivingForce(f0, 2.0, 0.0),
    ).steadyStateResponse() as SteadyStateResponse.Bounded
    assertEquals(10.0 / hypot(24.0, 8.0), below.amplitude, 1e-15)
    assertEquals(kotlin.math.atan2(8.0, 24.0), below.phaseLagRadians, 1e-15)

    // Above resonance with zero damping (ω = 6.0): k - mω² = -40, δ = π.
    val aboveUndamped = ForcedOscillatorParameters(
      DampedOscillatorParameters(ShmParameters(m, k, 0.0, 0.0), 0.0),
      PeriodicDrivingForce(f0, 6.0, 0.0),
    ).steadyStateResponse() as SteadyStateResponse.Bounded
    assertEquals(10.0 / 40.0, aboveUndamped.amplitude, 1e-15)
    assertEquals(PI, aboveUndamped.phaseLagRadians, 1e-15)
  }

  @Test
  fun test06_numericalAgreementWhenInitializedAtSteadyState() {
    val m = 1.0
    val k = 16.0
    val b = 1.5
    val drive = PeriodicDrivingForce(amplitude = 6.0, angularFrequency = 3.2, phaseRadians = 0.4)
    val baseDamped = DampedOscillatorParameters(ShmParameters(m, k, 0.0, 0.0), b)
    val resp = ForcedOscillatorParameters(baseDamped, drive).steadyStateResponse() as SteadyStateResponse.Bounded
    val ss0 = resp.stateAt(0.0, drive)

    val engine = ForcedOscillatorEngine(
      ForcedOscillatorParameters(
        DampedOscillatorParameters(ShmParameters(m, k, ss0.displacement, ss0.velocity), b),
        drive,
      )
    )

    var maxDx = 0.0
    var maxDv = 0.0
    repeat(6 * 240) { i ->
      assertTrue(engine.step(FIXED_DT))
      val expected = engine.steadyStateAt((i + 1) * FIXED_DT)!!
      maxDx = maxOf(maxDx, abs(engine.displacement - expected.displacement))
      maxDv = maxOf(maxDv, abs(engine.velocity - expected.velocity))
      val transient = engine.transientState()!!
      assertTrue(abs(transient.displacement) < 1e-6)
      assertTrue(abs(transient.velocity) < 1e-5)
    }

    assertTrue("Steady-state displacement drift too large: $maxDx", maxDx < 1e-6)
    assertTrue("Steady-state velocity drift too large: $maxDv", maxDv < 1e-5)
  }

  @Test
  fun test07_transientResponseDecaysUnderPositiveDamping() {
    // Start far from steady state (x0 = 1.5 m, v0 = -1.0 m/s) with positive damping b = 2.0.
    val params = ForcedOscillatorParameters(
      DampedOscillatorParameters(ShmParameters(1.0, 16.0, 1.5, -1.0), dampingCoefficient = 2.0),
      PeriodicDrivingForce(amplitude = 8.0, angularFrequency = 3.0, phaseRadians = 0.2),
    )
    val engine = ForcedOscillatorEngine(params)
    val initTransient = engine.transientState()!!
    val initAmp = hypot(initTransient.displacement, initTransient.velocity)
    assertTrue(initAmp > 1.0)

    // After 10 s = 10 decay time constants (γ = 1.0 s⁻¹), transient < e^-10 ≈ 4.5e-5.
    repeat(10 * 240) { assertTrue(engine.step(FIXED_DT)) }
    val finalSnap = engine.snapshot()
    assertNotNull(finalSnap.steadyState)
    assertNotNull(finalSnap.transientState)
    val finalAmp = hypot(finalSnap.transientState!!.displacement, finalSnap.transientState.velocity)
    assertTrue("Transient did not decay: finalAmp=$finalAmp", finalAmp < 5e-4)
  }

  @Test
  fun test08_persistentTransientBehaviorWhenDampingIsZero() {
    // Undamped off-resonance oscillator starting from rest:
    // x(t) = x_ss(t) + x_tr(t), where x_tr(t) = -A cos(ω₀ t) persists indefinitely!
    val m = 1.0
    val k = 16.0 // ω₀ = 4.0
    val omega = 2.5
    val drive = PeriodicDrivingForce(amplitude = 5.0, angularFrequency = omega, phaseRadians = 0.0)
    val engine = ForcedOscillatorEngine(
      ForcedOscillatorParameters(
        DampedOscillatorParameters(ShmParameters(m, k, 0.0, 0.0), dampingCoefficient = 0.0),
        drive,
      )
    )
    val ssResp = engine.steadyStateResponse as SteadyStateResponse.Bounded
    val expectedTransientAmp = ssResp.amplitude

    var maxLateTransientX = 0.0
    val steps = 15 * 240 // 15 seconds (~9.5 natural periods)
    for (i in 1..steps) {
      assertTrue(engine.step(FIXED_DT))
      val tr = engine.transientState()!!
      // Exact analytical check: x_tr(t) = -A cos(ω₀ t)
      val exactTrX = -expectedTransientAmp * cos(4.0 * i * FIXED_DT)
      assertTrue("Transient deviated from exact persistent SHM: ${abs(tr.displacement - exactTrX)}",
        abs(tr.displacement - exactTrX) < 1e-4)
      if (i > 12 * 240) {
        maxLateTransientX = maxOf(maxLateTransientX, abs(tr.displacement))
      }
    }

    assertTrue("Zero-damping transient must persist near A=$expectedTransientAmp, got $maxLateTransientX",
      maxLateTransientX > expectedTransientAmp * 0.95)
  }

  @Test
  fun test09_exactUndampedResonanceHandledWithoutNonFiniteValues() {
    val m = 1.0
    val k = 16.0 // ω₀ = 4.0
    val f0 = 2.0
    val params = ForcedOscillatorParameters(
      DampedOscillatorParameters(ShmParameters(m, k, 0.0, 0.0), dampingCoefficient = 0.0),
      PeriodicDrivingForce(amplitude = f0, angularFrequency = 4.0, phaseRadians = 0.0),
    )
    val engine = ForcedOscillatorEngine(params)

    assertTrue(engine.steadyStateResponse is SteadyStateResponse.UnboundedResonance)
    assertNull(engine.steadyStateAt(1.0))
    assertNull(engine.transientState())

    // Numerical integration still advances cleanly, matching exact secular growth:
    // x(t) = (F₀ / (2 m ω₀)) * t * sin(ω₀ t)
    val growthRate = f0 / (2.0 * m * 4.0)
    repeat(3 * 240) { i ->
      assertTrue(engine.step(FIXED_DT))
      val t = (i + 1) * FIXED_DT
      val exactX = growthRate * t * sin(4.0 * t)
      assertTrue(engine.displacement.isFinite() && engine.velocity.isFinite())
      assertEquals(exactX, engine.displacement, 1e-5)
    }

    val snap = engine.snapshot()
    assertTrue(snap.steadyStateResponse is SteadyStateResponse.UnboundedResonance)
    assertNull(snap.steadyState)
    assertNull(snap.transientState)
    assertTrue(snap.displacement.isFinite() && snap.energyBalanceError.isFinite())
  }

  @Test
  fun test10_drivingWorkAndDissipatedEnergyBalance() {
    val params = ForcedOscillatorParameters(
      DampedOscillatorParameters(ShmParameters(1.2, 20.0, 0.4, -0.5), dampingCoefficient = 1.4),
      PeriodicDrivingForce(amplitude = 7.0, angularFrequency = 3.5, phaseRadians = 0.6),
    )
    val engine = ForcedOscillatorEngine(params)
    var maxRelBalanceErr = 0.0

    repeat(5 * 240) {
      assertTrue(engine.step(FIXED_DT))
      val snap = engine.snapshot()
      assertTrue(snap.dissipatedEnergy > 0.0)
      assertTrue(snap.drivingWork.isFinite())
      assertTrue(abs(snap.relativeEnergyBalanceError) < 1e-6)
      maxRelBalanceErr = maxOf(maxRelBalanceErr, abs(snap.relativeEnergyBalanceError))
    }

    assertTrue("Work-energy balance error too large: $maxRelBalanceErr", maxRelBalanceErr < 1e-6)
  }

  @Test
  fun test11_fourthOrderConvergence() {
    // Compare against exact solution for undamped off-resonance forced motion starting from rest:
    // x(t) = A*(cos(ωt) - cos(ω₀t)), v(t) = A*(-ω sin(ωt) + ω₀ sin(ω₀t)).
    val m = 1.0
    val k = 4.0 // ω₀ = 2.0
    val omega = 1.5
    val f0 = 3.0
    val amp = f0 / (k - m * omega * omega)
    val params = ForcedOscillatorParameters(
      DampedOscillatorParameters(ShmParameters(m, k, 0.0, 0.0), dampingCoefficient = 0.0),
      PeriodicDrivingForce(amplitude = f0, angularFrequency = omega, phaseRadians = 0.0),
    )

    fun errorForSteps(n: Int): Double {
      val engine = ForcedOscillatorEngine(params)
      val dt = 2.0 / n
      repeat(n) {
        assertTrue(engine.step(dt))
        assertEquals(1, engine.lastSubsteps)
      }
      val exactX = amp * (cos(omega * 2.0) - cos(2.0 * 2.0))
      val exactV = amp * (-omega * sin(omega * 2.0) + 2.0 * sin(2.0 * 2.0))
      return abs(engine.displacement - exactX) + abs(engine.velocity - exactV)
    }

    val e40 = errorForSteps(40)   // dt = 0.05, stabilityRate*dt = 2.0*0.05 = 0.10
    val e80 = errorForSteps(80)
    val e160 = errorForSteps(160)

    val r1 = e40 / e80
    val r2 = e80 / e160
    assertTrue("Expected ~16x convergence (40->80), got $r1", r1 in 15.0..17.0)
    assertTrue("Expected ~16x convergence (80->160), got $r2", r2 in 15.0..17.0)
  }

  @Test
  fun test12_highFrequencyDrivingForceSubstepLimiting() {
    // Low natural frequency ω₀ = 2, low damping γ = 0.25, VERY high driving frequency ω = 240 rad/s.
    val engine = ForcedOscillatorEngine(
      ForcedOscillatorParameters(
        DampedOscillatorParameters(ShmParameters(1.0, 4.0, 0.0, 0.0), dampingCoefficient = 0.5),
        PeriodicDrivingForce(amplitude = 10.0, angularFrequency = 240.0, phaseRadians = 0.0),
      )
    )
    assertEquals(240.0, engine.stabilityRate, 0.0)
    assertTrue(engine.step(FIXED_DT))
    // ω * (1/240) = 1.0 rad => ceil(1.0 / 0.1) = 10 substeps
    assertEquals(10, engine.lastSubsteps)
    assertTrue(engine.stabilityRate * (FIXED_DT / engine.lastSubsteps) <= MAX_OSCILLATION_PHASE_STEP)
  }

  @Test
  fun test13_maxSubstepRejectionAndAtomicity() {
    // Driving frequency ω = 260 rad/s => dt = 0.1 s needs 260 > 256 substeps => must reject.
    val engine = ForcedOscillatorEngine(
      ForcedOscillatorParameters(
        DampedOscillatorParameters(ShmParameters(1.0, 4.0, 0.2, -0.1), dampingCoefficient = 0.5),
        PeriodicDrivingForce(amplitude = 5.0, angularFrequency = 260.0, phaseRadians = 0.3),
      )
    )
    repeat(5) { assertTrue(engine.step(FIXED_DT)) }
    val baseline = engine.snapshot()

    assertFalse(engine.step(0.1))
    assertEquals(baseline, engine.snapshot())

    // Within cap: dt = 0.05 s => 130 substeps ≤ 256.
    assertTrue(engine.step(0.05))
    assertTrue(engine.lastSubsteps <= MAX_INTERNAL_SUBSTEPS)
    assertTrue(engine.stabilityRate * (0.05 / engine.lastSubsteps) <= MAX_OSCILLATION_PHASE_STEP)
  }

  @Test
  fun test14_resetDeterminismAndInvalidStateRejection() {
    val params = ForcedOscillatorParameters(
      DampedOscillatorParameters(ShmParameters(1.0, 16.0, 0.3, -0.2), dampingCoefficient = 1.2),
      PeriodicDrivingForce(amplitude = 4.0, angularFrequency = 3.0, phaseRadians = 0.5),
    )
    val dts = doubleArrayOf(0.002, FIXED_DT, 0.007, 0.012)

    val a = ForcedOscillatorEngine(params)
    val b = ForcedOscillatorEngine(params)
    for (dt in dts) {
      assertTrue(a.step(dt))
      assertTrue(b.step(dt))
      assertEquals(a.snapshot(), b.snapshot())
    }

    val baseline = a.snapshot()
    for (badDt in doubleArrayOf(0.0, -0.01, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
      assertFalse(a.step(badDt))
      assertEquals(baseline, a.snapshot())
    }

    a.reset()
    assertEquals(0.3, a.displacement, 0.0)
    assertEquals(-0.2, a.velocity, 0.0)
    assertEquals(0.0, a.simulationTime, 0.0)
    assertEquals(0.0, a.drivingWork, 0.0)
    assertEquals(0.0, a.dissipatedEnergy, 0.0)
    assertEquals(0L, a.stepCount)
    assertEquals(0, a.lastSubsteps)
    assertEquals(0L, a.derivativeEvaluationCount)

    for (dt in dts) assertTrue(a.step(dt))
    assertEquals(baseline, a.snapshot())
  }
}
