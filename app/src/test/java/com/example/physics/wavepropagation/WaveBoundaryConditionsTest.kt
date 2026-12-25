package com.example.physics.wavepropagation

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp

/**
 * Pure JVM unit tests verifying Stage 6N independently configurable fixed (`u = 0`) and
 * free (`∂u/∂x = 0`) boundary conditions, inverted/non-inverted pulse reflections,
 * boundary-aware discrete normal modes, half-cell kinetic energy accounting, CFL substepping,
 * atomic rollback, and full backward compatibility with Stage 6L fixed–fixed defaults.
 */
class WaveBoundaryConditionsTest {

  private fun standardParams(
    bc: WaveBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
    length: Double = 2.0,
    tension: Double = 20.0,
    mu: Double = 0.5,
    gridPoints: Int = 81,
  ) = WaveStringParameters(
    lengthMeters = length,
    tensionNewtons = tension,
    linearDensityKgPerM = mu,
    gridPointCount = gridPoints,
    boundaryConditions = bc,
  )

  private fun assertThrowsIllegalArgument(label: String, block: () -> Unit) {
    try {
      block()
      fail("Expected IllegalArgumentException for: $label")
    } catch (_: IllegalArgumentException) {
      // expected
    }
  }

  @Test
  fun test01_fixedFixedDefaultsPreserveStage6LBackwardCompatibility() {
    val defaultParams = WaveStringParameters(
      lengthMeters = 2.0,
      tensionNewtons = 20.0,
      linearDensityKgPerM = 0.5,
      gridPointCount = 81,
    )
    assertEquals(WaveBoundaryConditions.FIXED_FIXED, defaultParams.boundaryConditions)
    assertEquals("Fixed–Fixed", defaultParams.boundaryConditions.label)
    assertEquals(0.0, defaultParams.boundaryConditions.leftKineticWeight, 0.0)
    assertEquals(0.0, defaultParams.boundaryConditions.rightKineticWeight, 0.0)
    assertEquals(1..79, defaultParams.validModeRange())

    val u = DoubleArray(81)
    val v = DoubleArray(81)
    u[40] = 0.05
    val defaultInit = WaveInitialState(u, v)
    assertEquals(WaveBoundaryConditions.FIXED_FIXED, defaultInit.boundaryConditions)

    val engine = WaveEquationEngine(defaultParams, defaultInit)
    assertEquals(WaveBoundaryConditions.FIXED_FIXED, engine.boundaryConditions)
    assertEquals(WaveBoundaryConditions.FIXED_FIXED, engine.snapshot().boundaryConditions)

    val pulse = WaveInitialState.localizedGaussianPulse(defaultParams, 1.0, 0.12, 0.04)
    val seg = defaultParams.segmentCount.toDouble()
    val invTwoW2 = 1.0 / (2.0 * 0.12 * 0.12)
    val g0 = exp(-(1.0 * 1.0) * invTwoW2)
    val gEnd = exp(-(1.0 * 1.0) * invTwoW2)
    for (i in 0 until defaultParams.gridPointCount) {
      val x = i * defaultParams.dx
      val raw = exp(-((x - 1.0) * (x - 1.0)) * invTwoW2)
      val expected = if (i == 0 || i == defaultParams.segmentCount) {
        0.0
      } else {
        0.04 * (raw - (g0 + (gEnd - g0) * (i / seg)))
      }
      assertEquals(expected, pulse.displacementAt(i), 0.0)
    }

    val modeOld = WaveInitialState.discreteSineMode(defaultParams, 3, 0.05)
    val modeNew = WaveInitialState.discreteNormalMode(defaultParams, 3, 0.05)
    assertEquals(modeOld, modeNew)
  }

  @Test
  fun test02_initialStateValidationAcrossAllFourBoundaryConfigurations() {
    val n = 11
    val zero = DoubleArray(n)

    // Nonzero left displacement rejected iff left is FIXED.
    val leftU = zero.copyOf().also { it[0] = 0.03 }
    assertThrowsIllegalArgument("FIXED_FIXED nonzero u[0]") {
      WaveInitialState(leftU, zero, WaveBoundaryConditions.FIXED_FIXED)
    }
    assertThrowsIllegalArgument("FIXED_FREE nonzero u[0]") {
      WaveInitialState(leftU, zero, WaveBoundaryConditions.FIXED_FREE)
    }
    assertEquals(0.03, WaveInitialState(leftU, zero, WaveBoundaryConditions.FREE_FREE).displacementAt(0), 0.0)
    assertEquals(0.03, WaveInitialState(leftU, zero, WaveBoundaryConditions.FREE_FIXED).displacementAt(0), 0.0)

    // Nonzero right velocity rejected iff right is FIXED.
    val rightV = zero.copyOf().also { it[n - 1] = -0.2 }
    assertThrowsIllegalArgument("FIXED_FIXED nonzero v[N-1]") {
      WaveInitialState(zero, rightV, WaveBoundaryConditions.FIXED_FIXED)
    }
    assertThrowsIllegalArgument("FREE_FIXED nonzero v[N-1]") {
      WaveInitialState(zero, rightV, WaveBoundaryConditions.FREE_FIXED)
    }
    assertEquals(-0.2, WaveInitialState(zero, rightV, WaveBoundaryConditions.FREE_FREE).velocityAt(n - 1), 0.0)
    assertEquals(-0.2, WaveInitialState(zero, rightV, WaveBoundaryConditions.FIXED_FREE).velocityAt(n - 1), 0.0)

    // Non-finite free endpoint values still rejected.
    val nanLeft = zero.copyOf().also { it[0] = Double.NaN }
    assertThrowsIllegalArgument("FREE_FREE NaN u[0]") {
      WaveInitialState(nanLeft, zero, WaveBoundaryConditions.FREE_FREE)
    }

    // Mismatched fixed-end initial state also rejected by engine constructor against params.
    val freeState = WaveInitialState(leftU, zero, WaveBoundaryConditions.FREE_FREE)
    assertThrowsIllegalArgument("Engine rejects nonzero left u on FIXED_FIXED params") {
      WaveEquationEngine(standardParams(WaveBoundaryConditions.FIXED_FIXED, gridPoints = n), freeState)
    }
    assertThrowsIllegalArgument("Engine rejects nonzero right v on FREE_FIXED params") {
      WaveEquationEngine(
        standardParams(WaveBoundaryConditions.FREE_FIXED, gridPoints = n),
        WaveInitialState(zero, rightV, WaveBoundaryConditions.FREE_FREE),
      )
    }
  }

  @Test
  fun test03_secondOrderNeumannEndpointAccelerationVerifiedDirectly() {
    val params = standardParams(WaveBoundaryConditions.FREE_FREE, length = 1.0, tension = 25.0, mu = 0.25, gridPoints = 11)
    val dx = params.dx // 0.1
    val c2OverDx2 = params.waveSpeedSquared / (dx * dx) // 100 / 0.01 = 10000
    val u = DoubleArray(11)
    val v = DoubleArray(11)
    u[0] = 0.02
    u[1] = 0.05
    u[9] = -0.01
    u[10] = 0.03

    val engine = WaveEquationEngine(params, WaveInitialState(u, v, WaveBoundaryConditions.FREE_FREE))
    val dt = 1e-6 // tiny step so v(dt)/dt equals a(0) to high precision
    assertTrue(engine.step(dt))

    val expectedA0 = 2.0 * (u[1] - u[0]) * c2OverDx2
    val expectedALast = 2.0 * (u[9] - u[10]) * c2OverDx2
    assertEquals(expectedA0, engine.velocityAt(0) / dt, abs(expectedA0) * 1e-4)
    assertEquals(expectedALast, engine.velocityAt(10) / dt, abs(expectedALast) * 1e-4)
  }

  @Test
  fun test04_fixedEndpointsRemainStrictlyZeroWhileFreeEndpointsMove() {
    val configs = listOf(
      WaveBoundaryConditions.FIXED_FIXED,
      WaveBoundaryConditions.FREE_FREE,
      WaveBoundaryConditions.FIXED_FREE,
      WaveBoundaryConditions.FREE_FIXED,
    )
    for (bc in configs) {
      val params = standardParams(bc, length = 2.0, tension = 36.0, mu = 0.25, gridPoints = 81) // c = 12 m/s
      val init = WaveInitialState.localizedGaussianPulse(params, centerMeters = 1.0, widthMeters = 0.1, amplitudeMeters = 0.05)
      val engine = WaveEquationEngine(params, init)

      var maxLeftAbs = 0.0
      var maxRightAbs = 0.0
      repeat(120) {
        assertTrue(engine.step(0.001))
        val u0 = engine.displacementAt(0)
        val v0 = engine.velocityAt(0)
        val uL = engine.displacementAt(params.segmentCount)
        val vL = engine.velocityAt(params.segmentCount)

        if (bc.left == WaveEndCondition.FIXED) {
          assertEquals("Left u must remain 0 for ${bc.label}", 0.0, u0, 0.0)
          assertEquals("Left v must remain 0 for ${bc.label}", 0.0, v0, 0.0)
        } else {
          maxLeftAbs = maxOf(maxLeftAbs, abs(u0))
        }

        if (bc.right == WaveEndCondition.FIXED) {
          assertEquals("Right u must remain 0 for ${bc.label}", 0.0, uL, 0.0)
          assertEquals("Right v must remain 0 for ${bc.label}", 0.0, vL, 0.0)
        } else {
          maxRightAbs = maxOf(maxRightAbs, abs(uL))
        }
      }

      if (bc.left == WaveEndCondition.FREE) {
        assertTrue("Free left endpoint should move noticeably for ${bc.label}, got $maxLeftAbs", maxLeftAbs > 0.02)
      }
      if (bc.right == WaveEndCondition.FREE) {
        assertTrue("Free right endpoint should move noticeably for ${bc.label}, got $maxRightAbs", maxRightAbs > 0.02)
      }
    }
  }

  @Test
  fun test05_fixedEndInvertsPulseAndFreeEndReflectsWithoutInversion() {
    val amp = 0.04
    val length = 2.0
    val tension = 25.0
    val mu = 0.25 // c = 10 m/s
    val dt = 0.001

    // Pulse centered at x = 1.0 m splits into left-going (+A/2) and right-going (+A/2) packets.
    // Right packet reaches x = 2.0 m at t = 0.10 s and returns to x = 1.4 m at t = 0.16 s.
    val ff = standardParams(WaveBoundaryConditions.FIXED_FIXED, length, tension, mu, gridPoints = 101)
    val ffEngine = WaveEquationEngine(ff, WaveInitialState.localizedGaussianPulse(ff, 1.0, 0.08, amp))

    val fr = standardParams(WaveBoundaryConditions.FREE_FREE, length, tension, mu, gridPoints = 101)
    val frEngine = WaveEquationEngine(fr, WaveInitialState.localizedGaussianPulse(fr, 1.0, 0.08, amp))

    var ffMinAfterReflect = 0.0
    var frMaxEnd = 0.0
    var frMinAfterReflect = Double.POSITIVE_INFINITY
    val probeIdx = 70 // x = 1.4 m

    repeat(170) { step ->
      assertTrue(ffEngine.step(dt))
      assertTrue(frEngine.step(dt))
      val t = (step + 1) * dt
      frMaxEnd = maxOf(frMaxEnd, frEngine.displacementAt(100))
      if (t >= 0.12) {
        ffMinAfterReflect = minOf(ffMinAfterReflect, ffEngine.displacementAt(probeIdx))
        frMinAfterReflect = minOf(frMinAfterReflect, frEngine.displacementAt(probeIdx))
      }
    }

    // Fixed–Fixed produces an inverted reflected packet (R = −1, near −A/2 = −0.02 m).
    assertTrue("Expected inverted reflection < -0.4*A on Fixed–Fixed, got $ffMinAfterReflect", ffMinAfterReflect < -0.4 * amp)

    // Free–Free produces non-inverted reflection (R = +1) with constructive doubling near +A at the wall.
    assertTrue("Expected constructive free-end peak > 0.85*A on Free–Free, got $frMaxEnd", frMaxEnd > 0.85 * amp)
    assertTrue("Expected no inverted packet on Free–Free, got min $frMinAfterReflect", frMinAfterReflect > -0.05 * amp)
  }

  @Test
  fun test06_mixedBoundariesProduceOppositeReflectionsAndAreMirrorSymmetric() {
    val amp = 0.05
    val paramsLR = standardParams(WaveBoundaryConditions.FIXED_FREE, length = 2.0, tension = 25.0, mu = 0.25, gridPoints = 101)
    val paramsRL = standardParams(WaveBoundaryConditions.FREE_FIXED, length = 2.0, tension = 25.0, mu = 0.25, gridPoints = 101)
    val eLR = WaveEquationEngine(paramsLR, WaveInitialState.localizedGaussianPulse(paramsLR, 1.0, 0.08, amp))
    val eRL = WaveEquationEngine(paramsRL, WaveInitialState.localizedGaussianPulse(paramsRL, 1.0, 0.08, amp))

    val dt = 0.001
    var leftSideMin = 0.0
    var rightSideMax = 0.0
    var rightWallPeak = 0.0
    var maxMirrorDiff = 0.0
    val n = paramsLR.gridPointCount

    repeat(170) { step ->
      assertTrue(eLR.step(dt))
      assertTrue(eRL.step(dt))
      val t = (step + 1) * dt
      rightWallPeak = maxOf(rightWallPeak, eLR.displacementAt(n - 1))
      if (t >= 0.12) {
        leftSideMin = minOf(leftSideMin, eLR.displacementAt(30))   // x = 0.6 m (from fixed left end)
        rightSideMax = maxOf(rightSideMax, eLR.displacementAt(70)) // x = 1.4 m (from free right end)
      }
      for (i in 0 until n) {
        maxMirrorDiff = maxOf(maxMirrorDiff, abs(eLR.displacementAt(i) - eRL.displacementAt(n - 1 - i)))
      }
    }

    assertTrue("Fixed left end must invert pulse (< -0.4*A), got $leftSideMin", leftSideMin < -0.4 * amp)
    assertTrue("Free right end must reflect upright (> 0.4*A), got $rightSideMax", rightSideMax > 0.4 * amp)
    assertTrue("Free right wall constructive peak > 0.85*A, got $rightWallPeak", rightWallPeak > 0.85 * amp)
    assertTrue("FIXED–FREE and FREE–FIXED must be exact mirror images, diff=$maxMirrorDiff", maxMirrorDiff < 1e-13)
  }

  @Test
  fun test07_allFourBoundaryModeFamiliesMatchSemiDiscreteAnalyticalReference() {
    val configs = listOf(
      WaveBoundaryConditions.FIXED_FIXED to listOf(1, 2, 4),
      WaveBoundaryConditions.FREE_FREE to listOf(1, 2, 4),
      WaveBoundaryConditions.FIXED_FREE to listOf(1, 2, 4),
      WaveBoundaryConditions.FREE_FIXED to listOf(1, 2, 4),
    )
    val amp = 0.03
    val dt = 0.0001
    val steps = 400 // t = 0.04 s

    for ((bc, modes) in configs) {
      val params = standardParams(bc, length = 2.0, tension = 20.0, mu = 0.5, gridPoints = 41)
      for (p in modes) {
        val omega = params.discreteModeAngularFrequency(p)
        val engine = WaveEquationEngine(params, WaveInitialState.discreteNormalMode(params, p, amp))
        repeat(steps) {
          assertTrue(engine.step(dt))
        }
        val t = engine.simulationTime
        var maxUErr = 0.0
        var maxVErr = 0.0
        for (i in 0 until params.gridPointCount) {
          val refU = WaveEquationEngine.semiDiscreteModeDisplacement(params, p, amp, t, i)
          val refV = WaveEquationEngine.semiDiscreteModeVelocity(params, p, amp, t, i)
          maxUErr = maxOf(maxUErr, abs(engine.displacementAt(i) - refU))
          maxVErr = maxOf(maxVErr, abs(engine.velocityAt(i) - refV))
        }
        assertTrue(
          "Displacement mismatch for ${bc.label} p=$p: $maxUErr",
          maxUErr < 5e-4 * amp,
        )
        assertTrue(
          "Velocity mismatch for ${bc.label} p=$p: $maxVErr",
          maxVErr < 5e-4 * amp * omega,
        )
      }
    }
  }

  @Test
  fun test08_freeFreeZeroModeAndRigidBodyTranslationEnergyExact() {
    val params = standardParams(WaveBoundaryConditions.FREE_FREE, length = 2.5, tension = 30.0, mu = 0.4, gridPoints = 51)
    assertEquals(0..50, params.validModeRange())
    assertEquals(0.0, params.discreteModeWaveNumber(0), 0.0)
    assertEquals(0.0, params.discreteModeAngularFrequency(0), 0.0)

    // Static uniform offset u_i = A, v_i = 0 stays constant with zero energy.
    val staticMode = WaveInitialState.discreteNormalMode(params, modeNumber = 0, amplitudeMeters = 0.07)
    val staticEngine = WaveEquationEngine(params, staticMode)
    assertEquals(0.0, staticEngine.initialTotalEnergy, 0.0)
    repeat(100) {
      assertTrue(staticEngine.step(0.002))
    }
    for (i in 0 until params.gridPointCount) {
      assertEquals(0.07, staticEngine.displacementAt(i), 1e-14)
      assertEquals(0.0, staticEngine.velocityAt(i), 1e-14)
      assertEquals(0.07, WaveEquationEngine.semiDiscreteModeDisplacement(params, 0, 0.07, staticEngine.simulationTime, i), 0.0)
      assertEquals(0.0, WaveEquationEngine.semiDiscreteModeVelocity(params, 0, 0.07, staticEngine.simulationTime, i), 0.0)
    }

    // Rigid translating string v_i = v0: half-cell endpoint masses give exact E_K = 0.5 * μ * L * v0^2.
    val v0 = 0.5
    val uMoving = DoubleArray(params.gridPointCount) { 0.02 }
    val vMoving = DoubleArray(params.gridPointCount) { v0 }
    val movingEngine = WaveEquationEngine(params, WaveInitialState(uMoving, vMoving, WaveBoundaryConditions.FREE_FREE))
    val expectedKe = 0.5 * params.linearDensityKgPerM * params.lengthMeters * v0 * v0
    assertEquals(expectedKe, movingEngine.initialTotalEnergy, 1e-15)
    assertEquals(0.0, movingEngine.energy().potentialEnergy, 0.0)

    repeat(100) {
      assertTrue(movingEngine.step(0.002))
    }
    val expectedU = 0.02 + v0 * movingEngine.simulationTime
    for (i in 0 until params.gridPointCount) {
      assertEquals(expectedU, movingEngine.displacementAt(i), 1e-12)
      assertEquals(v0, movingEngine.velocityAt(i), 1e-12)
    }
    assertEquals(expectedKe, movingEngine.energy().kineticEnergy, 1e-13)
    assertEquals(0.0, movingEngine.energy().potentialEnergy, 1e-13)
  }

  @Test
  fun test09_halfCellEnergyWeightsAndSymplecticConservationAllBoundaries() {
    val configs = listOf(
      WaveBoundaryConditions.FIXED_FIXED,
      WaveBoundaryConditions.FREE_FREE,
      WaveBoundaryConditions.FIXED_FREE,
      WaveBoundaryConditions.FREE_FIXED,
    )
    for (bc in configs) {
      val params = standardParams(bc, length = 2.0, tension = 25.0, mu = 0.5, gridPoints = 61)
      val init = WaveInitialState.localizedGaussianPulse(params, centerMeters = 0.7, widthMeters = 0.12, amplitudeMeters = 0.04)
      val engine = WaveEquationEngine(params, init)
      val e0 = engine.initialTotalEnergy
      assertTrue(e0 > 0.0)

      var maxRelDrift = 0.0
      repeat(500) {
        assertTrue(engine.step(0.002))
        val e = engine.energy()
        assertTrue(e.isFinite())
        assertTrue(e.kineticEnergy >= 0.0 && e.potentialEnergy >= 0.0)
        val relDrift = abs(e.totalEnergy - e0) / e0
        maxRelDrift = maxOf(maxRelDrift, relDrift)
      }
      assertTrue(
        "Symplectic energy drift too large for ${bc.label}: $maxRelDrift",
        maxRelDrift < 5e-3,
      )
    }

    // Verify mixed-end half-cell weight directly with unit velocity only on the endpoints.
    val n = 5
    val uZero = DoubleArray(n)
    val vEnds = doubleArrayOf(2.0, 0.0, 0.0, 0.0, 3.0)
    val mu = 0.4
    val dx = 0.5
    val eFF = computeWaveEnergy(mu, 10.0, dx, uZero, vEnds, WaveBoundaryConditions.FIXED_FIXED)
    val eFR = computeWaveEnergy(mu, 10.0, dx, uZero, vEnds, WaveBoundaryConditions.FIXED_FREE)
    val eRF = computeWaveEnergy(mu, 10.0, dx, uZero, vEnds, WaveBoundaryConditions.FREE_FIXED)
    val eFree = computeWaveEnergy(mu, 10.0, dx, uZero, vEnds, WaveBoundaryConditions.FREE_FREE)
    val factor = 0.5 * mu * dx
    assertEquals(0.0, eFF.kineticEnergy, 0.0)
    assertEquals(factor * 0.5 * 9.0, eFR.kineticEnergy, 1e-15)
    assertEquals(factor * 0.5 * 4.0, eRF.kineticEnergy, 1e-15)
    assertEquals(factor * 0.5 * 13.0, eFree.kineticEnergy, 1e-15)
  }

  @Test
  fun test10_cflSubsteppingAtomicRollbackResetAndSnapshotImmutabilityFreeEnds() {
    val params = standardParams(WaveBoundaryConditions.FREE_FREE, length = 2.0, tension = 25.0, mu = 0.25, gridPoints = 81)
    val init = WaveInitialState.localizedGaussianPulse(params, centerMeters = 0.4, widthMeters = 0.1, amplitudeMeters = 0.05)
    val engine = WaveEquationEngine(params, init)

    // Multi-substep step respects C <= 0.9.
    val largeSafeDt = params.maxStableSubstepDt * 5.3
    assertTrue(engine.step(largeSafeDt))
    assertTrue(engine.lastSubsteps >= 6)
    assertTrue(engine.lastCourantNumber > 0.0 && engine.lastCourantNumber <= MAX_COURANT_NUMBER)

    // Advance until free left endpoint has nonzero u[0] and v[0].
    repeat(30) {
      assertTrue(engine.step(0.001))
    }
    val snapBefore = engine.snapshot()
    assertEquals(WaveBoundaryConditions.FREE_FREE, snapBefore.boundaryConditions)
    val uBefore = snapBefore.displacementCopy()
    val vBefore = snapBefore.velocityCopy()
    assertTrue("Expected moving free left endpoint before rollback test", abs(vBefore[0]) > 1e-4)

    // Invalid step requests (exceeding 256 substeps, NaN, <= 0) roll back atomically.
    assertFalse(engine.step(params.maxStableSubstepDt * (MAX_INTERNAL_SUBSTEPS + 4.0)))
    assertFalse(engine.step(Double.NaN))
    assertFalse(engine.step(0.0))
    assertFalse(engine.step(-0.001))
    assertEquals(snapBefore, engine.snapshot())
    assertArrayEquals(uBefore, engine.displacementCopy(), 0.0)
    assertArrayEquals(vBefore, engine.velocityCopy(), 0.0)

    // Mutating returned snapshot copy never mutates snapshot or engine.
    val mutated = snapBefore.displacementCopy()
    mutated[0] = 999.0
    assertEquals(uBefore[0], snapBefore.displacementAt(0), 0.0)
    assertEquals(uBefore[0], engine.displacementAt(0), 0.0)

    // Determinism across identical engines.
    val engine2 = WaveEquationEngine(params, init)
    assertTrue(engine2.step(largeSafeDt))
    repeat(30) {
      assertTrue(engine2.step(0.001))
    }
    assertEquals(engine.snapshot(), engine2.snapshot())

    // Reset restores exact initial free-endpoint state.
    engine.reset()
    assertEquals(0.0, engine.simulationTime, 0.0)
    assertEquals(0L, engine.stepCount)
    assertArrayEquals(init.displacementCopy(), engine.displacementCopy(), 0.0)
    assertArrayEquals(init.velocityCopy(), engine.velocityCopy(), 0.0)
  }

  @Test
  fun test11_modeFrequencyOrderingMatchesContinuousTheoryInLowModeLimit() {
    val len = 2.0
    val tension = 20.0
    val mu = 0.5
    val c = kotlin.math.sqrt(tension / mu)
    val n = 201

    val ff = standardParams(WaveBoundaryConditions.FIXED_FIXED, len, tension, mu, n)
    val fr = standardParams(WaveBoundaryConditions.FREE_FREE, len, tension, mu, n)
    val mix1 = standardParams(WaveBoundaryConditions.FIXED_FREE, len, tension, mu, n)
    val mix2 = standardParams(WaveBoundaryConditions.FREE_FIXED, len, tension, mu, n)

    // Fixed–Fixed and Free–Free share identical nonzero modal spectra.
    for (p in 1..6) {
      val expectedCont = (p * PI * c) / len
      val omegaFF = ff.discreteModeAngularFrequency(p)
      val omegaFR = fr.discreteModeAngularFrequency(p)
      assertEquals(omegaFF, omegaFR, 1e-14)
      assertTrue(abs(omegaFF - expectedCont) / expectedCont < 1e-3)
    }

    // Fixed–Free and Free–Fixed share identical half-integer spectra: ω_p ≈ (p - 1/2) π c / L.
    for (p in 1..6) {
      val expectedCont = ((p - 0.5) * PI * c) / len
      val omega1 = mix1.discreteModeAngularFrequency(p)
      val omega2 = mix2.discreteModeAngularFrequency(p)
      assertEquals(omega1, omega2, 1e-14)
      assertTrue(abs(omega1 - expectedCont) / expectedCont < 1e-3)
    }

    // Fundamental frequency of Fixed–Free is ~half of Fixed–Fixed.
    val ratio = mix1.discreteModeAngularFrequency(1) / ff.discreteModeAngularFrequency(1)
    assertEquals(0.5, ratio, 1e-3)
  }
}
