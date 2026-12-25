package com.example.physics.wavepropagation

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.sqrt

class WaveEquationEngineTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    var threw = false
    try {
      block()
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue("Expected IllegalArgumentException", threw)
  }

  private fun standardParams(gridPointCount: Int = 65): WaveStringParameters =
    WaveStringParameters(
      lengthMeters = 2.0,
      tensionNewtons = 100.0,
      linearDensityKgPerM = 0.25,
      gridPointCount = gridPointCount,
    )

  private fun maxAbsDiff(a: DoubleArray, b: DoubleArray): Double {
    assertEquals(a.size, b.size)
    var best = 0.0
    for (i in a.indices) {
      best = max(best, abs(a[i] - b[i]))
    }
    return best
  }

  @Test
  fun test01_waveSpeedCalculation() {
    val params = WaveStringParameters(
      lengthMeters = 3.0,
      tensionNewtons = 144.0,
      linearDensityKgPerM = 0.04,
      gridPointCount = 101,
    )
    assertEquals(3600.0, params.waveSpeedSquared, 1e-12)
    assertEquals(60.0, params.waveSpeed, 1e-12)

    val engine = WaveEquationEngine(params, WaveInitialState.equilibrium(101))
    assertEquals(sqrt(144.0 / 0.04), engine.waveSpeed, 1e-12)
  }

  @Test
  fun test02_spatialGridSpacing() {
    val params = WaveStringParameters(
      lengthMeters = 2.5,
      tensionNewtons = 50.0,
      linearDensityKgPerM = 0.5,
      gridPointCount = 51,
    )
    assertEquals(50, params.segmentCount)
    assertEquals(49, params.interiorPointCount)
    assertEquals(0.05, params.dx, 1e-15)
    assertEquals(0.0, params.positionAt(0), 0.0)
    assertEquals(1.25, params.positionAt(25), 1e-15)
    assertEquals(2.5, params.positionAt(50), 1e-15)
    assertThrowsIllegalArgument { params.positionAt(-1) }
    assertThrowsIllegalArgument { params.positionAt(51) }
  }

  @Test
  fun test03_physicalParameterValidation() {
    assertThrowsIllegalArgument { WaveStringParameters(0.0, 10.0, 1.0, 11) }
    assertThrowsIllegalArgument { WaveStringParameters(-1.0, 10.0, 1.0, 11) }
    assertThrowsIllegalArgument { WaveStringParameters(Double.NaN, 10.0, 1.0, 11) }
    assertThrowsIllegalArgument { WaveStringParameters(Double.POSITIVE_INFINITY, 10.0, 1.0, 11) }

    assertThrowsIllegalArgument { WaveStringParameters(1.0, 0.0, 1.0, 11) }
    assertThrowsIllegalArgument { WaveStringParameters(1.0, -5.0, 1.0, 11) }
    assertThrowsIllegalArgument { WaveStringParameters(1.0, Double.NaN, 1.0, 11) }
    assertThrowsIllegalArgument { WaveStringParameters(1.0, Double.POSITIVE_INFINITY, 1.0, 11) }

    assertThrowsIllegalArgument { WaveStringParameters(1.0, 10.0, 0.0, 11) }
    assertThrowsIllegalArgument { WaveStringParameters(1.0, 10.0, -0.2, 11) }
    assertThrowsIllegalArgument { WaveStringParameters(1.0, 10.0, Double.NaN, 11) }
    assertThrowsIllegalArgument { WaveStringParameters(1.0, 10.0, Double.POSITIVE_INFINITY, 11) }

    // Derived wave-speed squared overflow check
    assertThrowsIllegalArgument { WaveStringParameters(1.0, 1e300, 1e-20, 11) }
    // Derived c^2 / dx^2 overflow check
    assertThrowsIllegalArgument { WaveStringParameters(1e-200, 1e100, 1.0, 11) }
    // Derived dx underflow to 0 check
    assertThrowsIllegalArgument { WaveStringParameters(1e-324, 1.0, 1.0, 11) }
  }

  @Test
  fun test04_gridSizeValidation() {
    assertThrowsIllegalArgument { WaveStringParameters(1.0, 10.0, 1.0, 0) }
    assertThrowsIllegalArgument { WaveStringParameters(1.0, 10.0, 1.0, 1) }
    assertThrowsIllegalArgument { WaveStringParameters(1.0, 10.0, 1.0, 2) }
    assertThrowsIllegalArgument { WaveStringParameters(1.0, 10.0, 1.0, MAX_GRID_POINTS + 1) }

    // Boundary values MIN_GRID_POINTS and MAX_GRID_POINTS succeed.
    val minParams = WaveStringParameters(1.0, 10.0, 1.0, MIN_GRID_POINTS)
    assertEquals(MIN_GRID_POINTS, minParams.gridPointCount)
    val maxParams = WaveStringParameters(1.0, 10.0, 1.0, MAX_GRID_POINTS)
    assertEquals(MAX_GRID_POINTS, maxParams.gridPointCount)

    // Invalid maxCourantNumber and maxInternalSubsteps on engine constructor.
    val init = WaveInitialState.equilibrium(MIN_GRID_POINTS)
    assertThrowsIllegalArgument { WaveEquationEngine(minParams, init, maxCourantNumber = 0.0) }
    assertThrowsIllegalArgument { WaveEquationEngine(minParams, init, maxCourantNumber = 0.95) }
    assertThrowsIllegalArgument { WaveEquationEngine(minParams, init, maxCourantNumber = Double.NaN) }
    assertThrowsIllegalArgument { WaveEquationEngine(minParams, init, maxInternalSubsteps = 0) }
  }

  @Test
  fun test05_invalidInitialArrayLengths() {
    assertThrowsIllegalArgument { WaveInitialState(DoubleArray(0), DoubleArray(0)) }
    assertThrowsIllegalArgument { WaveInitialState(DoubleArray(2), DoubleArray(2)) }
    assertThrowsIllegalArgument { WaveInitialState(DoubleArray(10), DoubleArray(11)) }

    val params = standardParams(15)
    val wrongLen = WaveInitialState.equilibrium(16)
    assertThrowsIllegalArgument { WaveEquationEngine(params, wrongLen) }
  }

  @Test
  fun test06_nonFiniteAndNonZeroEndpointInitialStateRejection() {
    val uBad = DoubleArray(7)
    val vOk = DoubleArray(7)
    uBad[3] = Double.NaN
    assertThrowsIllegalArgument { WaveInitialState(uBad, vOk) }
    uBad[3] = Double.POSITIVE_INFINITY
    assertThrowsIllegalArgument { WaveInitialState(uBad, vOk) }
    uBad[3] = Double.NEGATIVE_INFINITY
    assertThrowsIllegalArgument { WaveInitialState(uBad, vOk) }

    val uOk = DoubleArray(7)
    val vBad = DoubleArray(7)
    vBad[2] = Double.NaN
    assertThrowsIllegalArgument { WaveInitialState(uOk, vBad) }
    vBad[2] = Double.NEGATIVE_INFINITY
    assertThrowsIllegalArgument { WaveInitialState(uOk, vBad) }

    // Nonzero fixed endpoints rejected.
    val uLeft = DoubleArray(7).also { it[0] = 1e-6 }
    val uRight = DoubleArray(7).also { it[6] = -1e-6 }
    val vLeft = DoubleArray(7).also { it[0] = 1e-6 }
    val vRight = DoubleArray(7).also { it[6] = -1e-6 }
    assertThrowsIllegalArgument { WaveInitialState(uLeft, DoubleArray(7)) }
    assertThrowsIllegalArgument { WaveInitialState(uRight, DoubleArray(7)) }
    assertThrowsIllegalArgument { WaveInitialState(DoubleArray(7), vLeft) }
    assertThrowsIllegalArgument { WaveInitialState(DoubleArray(7), vRight) }

    // Infinite initial energy rejected by engine.
    val hugeU = DoubleArray(5).also { it[2] = 1e200 }
    val params = standardParams(5)
    assertThrowsIllegalArgument { WaveEquationEngine(params, WaveInitialState(hugeU, DoubleArray(5))) }
  }

  @Test
  fun test07_fixedEndpointPreservation() {
    val params = standardParams(65)
    val init = WaveInitialState.localizedGaussianPulse(
      parameters = params,
      centerMeters = 0.7,
      widthMeters = 0.12,
      amplitudeMeters = 0.05,
    )
    val engine = WaveEquationEngine(params, init)
    val dt = params.maxStableSubstepDt * 0.8
    repeat(400) {
      assertTrue(engine.step(dt))
      assertEquals(0.0, engine.displacementAt(0), 0.0)
      assertEquals(0.0, engine.displacementAt(params.segmentCount), 0.0)
      assertEquals(0.0, engine.velocityAt(0), 0.0)
      assertEquals(0.0, engine.velocityAt(params.segmentCount), 0.0)
    }
  }

  @Test
  fun test08_discreteSineModePropagation() {
    val params = standardParams(49)
    val amp = 0.04
    for (mode in listOf(1, 3, 7)) {
      val init = WaveInitialState.discreteSineMode(params, mode, amp)
      val engine = WaveEquationEngine(params, init)
      val omegaP = params.discreteModeAngularFrequency(mode)
      val halfPeriod = PI / omegaP
      val quarterPeriod = halfPeriod / 2.0

      // Quarter period: displacements near zero, velocities near maximum magnitude.
      val stepsQ = 100
      val dtQ = quarterPeriod / stepsQ
      repeat(stepsQ) { assertTrue(engine.step(dtQ)) }
      val expectedUQ = DoubleArray(params.gridPointCount) { i ->
        WaveEquationEngine.semiDiscreteModeDisplacement(params, mode, amp, engine.simulationTime, i)
      }
      assertTrue(
        "Mode $mode quarter-period displacement mismatch",
        maxAbsDiff(engine.displacementCopy(), expectedUQ) < 1e-4 * amp,
      )

      // Half period: inverted sine mode.
      repeat(stepsQ) { assertTrue(engine.step(dtQ)) }
      val expectedUH = DoubleArray(params.gridPointCount) { i ->
        WaveEquationEngine.semiDiscreteModeDisplacement(params, mode, amp, engine.simulationTime, i)
      }
      assertTrue(
        "Mode $mode half-period displacement mismatch",
        maxAbsDiff(engine.displacementCopy(), expectedUH) < 1e-3 * amp,
      )
    }
  }

  @Test
  fun test09_agreementWithSemiDiscreteAnalyticalReference() {
    val params = standardParams(33)
    val mode = 3
    val amp = 0.025
    val init = WaveInitialState.discreteSineMode(params, mode, amp)
    val engine = WaveEquationEngine(params, init)
    val omegaP = params.discreteModeAngularFrequency(mode)
    val totalTime = (2.0 * PI / omegaP) * 1.37
    val dt = 0.0001
    val steps = (totalTime / dt).toInt()
    val exactDt = totalTime / steps

    repeat(steps) { assertTrue(engine.step(exactDt)) }

    val uRef = DoubleArray(params.gridPointCount) { i ->
      WaveEquationEngine.semiDiscreteModeDisplacement(params, mode, amp, totalTime, i)
    }
    val vRef = DoubleArray(params.gridPointCount) { i ->
      WaveEquationEngine.semiDiscreteModeVelocity(params, mode, amp, totalTime, i)
    }

    val uErr = maxAbsDiff(engine.displacementCopy(), uRef)
    val vErr = maxAbsDiff(engine.velocityCopy(), vRef)
    assertTrue("Expected tight displacement agreement with semi-discrete solution, got $uErr", uErr < 5e-4 * amp)
    assertTrue("Expected tight velocity agreement with semi-discrete solution, got $vErr", vErr < 5e-4 * amp * omegaP)
  }

  @Test
  fun test10_secondOrderTemporalConvergence() {
    val params = standardParams(33)
    val mode = 2
    val amp = 0.05
    val omegaP = params.discreteModeAngularFrequency(mode)
    val totalTime = (2.0 * PI / omegaP) * 0.75

    fun errorForSteps(steps: Int): Double {
      val engine = WaveEquationEngine(params, WaveInitialState.discreteSineMode(params, mode, amp))
      val dt = totalTime / steps
      repeat(steps) { assertTrue(engine.step(dt)) }
      val ref = DoubleArray(params.gridPointCount) { i ->
        WaveEquationEngine.semiDiscreteModeDisplacement(params, mode, amp, totalTime, i)
      }
      return maxAbsDiff(engine.displacementCopy(), ref)
    }

    val e1 = errorForSteps(40)
    val e2 = errorForSteps(80)
    val e3 = errorForSteps(160)
    val order12 = log2(e1 / e2)
    val order23 = log2(e2 / e3)

    assertTrue("Expected second-order convergence (e1/e2), got order=$order12 (e1=$e1, e2=$e2)", order12 in 1.9..2.15)
    assertTrue("Expected second-order convergence (e2/e3), got order=$order23 (e2=$e2, e3=$e3)", order23 in 1.9..2.15)
  }

  @Test
  fun test11_longDurationBoundedEnergyError() {
    val params = standardParams(65)
    val init = WaveInitialState.localizedGaussianPulse(
      parameters = params,
      centerMeters = 0.85,
      widthMeters = 0.14,
      amplitudeMeters = 0.03,
    )
    val engine = WaveEquationEngine(params, init)
    val e0 = engine.initialTotalEnergy
    assertTrue(e0 > 0.0)

    val dt = params.maxStableSubstepDt * 0.5
    var maxRelDrift = 0.0
    // Over ~50 fundamental periods of the string (T_1 = 2L/c = 0.2 s -> 10.0 s)
    val targetSteps = ceil(10.0 / dt).toInt()
    repeat(targetSteps) {
      assertTrue(engine.step(dt))
      val e = engine.energy()
      assertTrue(e.isFinite())
      assertEquals(e.kineticEnergy + e.potentialEnergy, e.totalEnergy, 1e-13 * max(1.0, e0))
      val rel = abs(e.totalEnergy - e0) / e0
      if (rel > maxRelDrift) maxRelDrift = rel
    }
    assertTrue("Expected bounded symplectic energy error, got maxRelDrift=$maxRelDrift", maxRelDrift < 5e-3)
  }

  @Test
  fun test12_equilibriumRemainsIdenticallyZero() {
    val params = standardParams(31)
    val engine = WaveEquationEngine(params, WaveInitialState.equilibrium(31))
    val expectedZero = DoubleArray(31)
    repeat(100) {
      assertTrue(engine.step(0.01))
      assertArrayEquals(expectedZero, engine.displacementCopy(), 0.0)
      assertArrayEquals(expectedZero, engine.velocityCopy(), 0.0)
      val e = engine.energy()
      assertEquals(0.0, e.kineticEnergy, 0.0)
      assertEquals(0.0, e.potentialEnergy, 0.0)
      assertEquals(0.0, e.totalEnergy, 0.0)
    }
  }

  @Test
  fun test13_superpositionOfIndependentWaveSolutions() {
    val params = standardParams(41)
    val initA = WaveInitialState.discreteSineMode(params, modeNumber = 1, amplitudeMeters = 0.03)
    val initB = WaveInitialState.discreteSineMode(params, modeNumber = 4, amplitudeMeters = -0.015)

    val uSum = DoubleArray(params.gridPointCount) { i -> initA.displacementAt(i) + initB.displacementAt(i) }
    val vSum = DoubleArray(params.gridPointCount) { i -> initA.velocityAt(i) + initB.velocityAt(i) }
    val initAB = WaveInitialState(uSum, vSum)

    val engA = WaveEquationEngine(params, initA)
    val engB = WaveEquationEngine(params, initB)
    val engAB = WaveEquationEngine(params, initAB)

    val dt = params.maxStableSubstepDt * 0.75
    repeat(200) {
      assertTrue(engA.step(dt))
      assertTrue(engB.step(dt))
      assertTrue(engAB.step(dt))
    }

    val expectedU = DoubleArray(params.gridPointCount) { i -> engA.displacementAt(i) + engB.displacementAt(i) }
    val expectedV = DoubleArray(params.gridPointCount) { i -> engA.velocityAt(i) + engB.velocityAt(i) }
    assertTrue(maxAbsDiff(engAB.displacementCopy(), expectedU) < 1e-14)
    assertTrue(maxAbsDiff(engAB.velocityCopy(), expectedV) < 1e-12)
  }

  @Test
  fun test14_symmetricPropagationOfCenteredLocalizedPulse() {
    val params = standardParams(81) // Odd N => exact midpoint node at index 40 (x = L/2)
    val init = WaveInitialState.localizedGaussianPulse(
      parameters = params,
      centerMeters = params.lengthMeters * 0.5,
      widthMeters = 0.09,
      amplitudeMeters = 0.05,
    )
    val engine = WaveEquationEngine(params, init)
    val n = params.gridPointCount
    val dt = params.maxStableSubstepDt * 0.6

    // Confirm pulse splits symmetrically into two outward-moving halves and reflects symmetrically.
    var maxLeftHalf = 0.0
    var maxRightHalf = 0.0
    repeat(150) {
      assertTrue(engine.step(dt))
      for (i in 0 until n / 2) {
        val j = n - 1 - i
        assertEquals("Displacement symmetry violated at step $it index $i", engine.displacementAt(i), engine.displacementAt(j), 1e-14)
        assertEquals("Velocity symmetry violated at step $it index $i", engine.velocityAt(i), engine.velocityAt(j), 1e-12)
      }
      maxLeftHalf = max(maxLeftHalf, abs(engine.displacementAt(20)))
      maxRightHalf = max(maxRightHalf, abs(engine.displacementAt(60)))
    }
    // Verify the split pulse packets propagated symmetrically outward across nodes 20 and 60 (~A/2 = 0.025 m).
    assertTrue("Expected left-going packet at node 20, max=$maxLeftHalf", maxLeftHalf > 0.02)
    assertTrue("Expected right-going packet at node 60, max=$maxRightHalf", maxRightHalf > 0.02)
    assertEquals(maxLeftHalf, maxRightHalf, 1e-14)
  }

  @Test
  fun test15_courantNumberAutomaticSubstepping() {
    val params = standardParams(65)
    val engine = WaveEquationEngine(params, WaveInitialState.discreteSineMode(params, 1, 0.02))

    // Small step: C < 0.9 => exactly 1 substep.
    val smallDt = params.maxStableSubstepDt * 0.5
    assertTrue(engine.step(smallDt))
    assertEquals(1, engine.lastSubsteps)
    assertTrue(engine.lastCourantNumber <= MAX_COURANT_NUMBER)
    assertEquals((params.waveSpeed * smallDt) / params.dx, engine.lastCourantNumber, 1e-15)

    // Large step: requires multiple equal substeps satisfying C_sub <= 0.9.
    val requestedFactor = 12.3
    val largeDt = params.maxStableSubstepDt * requestedFactor
    assertTrue(engine.step(largeDt))
    val expectedSubsteps = ceil((params.waveSpeed * largeDt / params.dx) / MAX_COURANT_NUMBER).toInt()
    assertEquals(expectedSubsteps, engine.lastSubsteps)
    assertTrue(engine.lastCourantNumber > 0.0 && engine.lastCourantNumber <= MAX_COURANT_NUMBER)
    assertEquals((params.waveSpeed * (largeDt / expectedSubsteps)) / params.dx, engine.lastCourantNumber, 1e-15)
  }

  @Test
  fun test16_correctTotalElapsedTime() {
    val params = standardParams(41)
    val engine = WaveEquationEngine(params, WaveInitialState.discreteSineMode(params, 1, 0.02))
    val dts = listOf(0.001, 0.0075, 0.013, 0.025, 0.002)
    var expectedTotal = 0.0
    for (dt in dts) {
      assertTrue(engine.step(dt))
      expectedTotal += dt
      assertEquals(expectedTotal, engine.simulationTime, 1e-15)
    }
    assertEquals(dts.size.toLong(), engine.stepCount)
  }

  @Test
  fun test17_substepCapRejection() {
    val params = standardParams(65)
    val engine = WaveEquationEngine(params, WaveInitialState.discreteSineMode(params, 1, 0.02))
    assertEquals(MAX_INTERNAL_SUBSTEPS, engine.maxInternalSubsteps)

    // Exactly at 256-substep cap succeeds.
    val atCapDt = params.maxStableSubstepDt * MAX_INTERNAL_SUBSTEPS
    // Use slight safety margin below exact IEEE rounding boundary to test acceptance.
    assertTrue(engine.step(atCapDt * (1.0 - 1e-12)))
    assertTrue(engine.lastSubsteps <= MAX_INTERNAL_SUBSTEPS)

    // Clearly above 256-substep cap must be rejected.
    val overCapDt = params.maxStableSubstepDt * (MAX_INTERNAL_SUBSTEPS + 0.5)
    assertFalse(engine.step(overCapDt))
  }

  @Test
  fun test18_atomicRollbackAfterRejectedSteps() {
    val params = standardParams(41)
    val init = WaveInitialState.discreteSineMode(params, 2, 0.03)
    val engine = WaveEquationEngine(params, init)

    // Advance into a non-trivial state first.
    assertTrue(engine.step(0.005))
    val before = engine.snapshot()

    val badSteps = listOf(
      0.0,
      -0.001,
      Double.NaN,
      Double.POSITIVE_INFINITY,
      Double.NEGATIVE_INFINITY,
      params.maxStableSubstepDt * (MAX_INTERNAL_SUBSTEPS + 10.0),
    )
    for (badDt in badSteps) {
      assertFalse("Expected rejection for dt=$badDt", engine.step(badDt))
      assertEquals(before, engine.snapshot())
    }
  }

  @Test
  fun test19_atomicRollbackAfterNonFiniteCalculations() {
    // Minimal 3-node string with c = 1, dx = 1, T = 2, mu = 2:
    // E_K = v_1^2, E_P = 2 * u_1^2.
    // Starting from pure velocity u=[0,0,0], v=[0, 0.9*sqrt(MAX_VALUE), 0]:
    // E_0 = 0.81 * MAX_VALUE (strictly finite), but after one C=0.8 Verlet step,
    // E_total_new = 1.4096 * 0.81 * MAX_VALUE > MAX_VALUE => +Infinity => must roll back atomically!
    val params = WaveStringParameters(
      lengthMeters = 2.0,
      tensionNewtons = 2.0,
      linearDensityKgPerM = 2.0,
      gridPointCount = 3,
    )
    val v1 = sqrt(Double.MAX_VALUE) * 0.9
    val init = WaveInitialState(
      displacement = doubleArrayOf(0.0, 0.0, 0.0),
      velocity = doubleArrayOf(0.0, v1, 0.0),
    )
    val engine = WaveEquationEngine(params, init)
    assertTrue(engine.energy().isFinite())
    val before = engine.snapshot()

    // C = c * dt / dx = 1.0 * 0.8 / 1.0 = 0.8 <= 0.9 (valid timestep, triggers real energy overflow)
    assertFalse("Expected atomic rollback on non-finite energy post-condition", engine.step(0.8))
    assertEquals(before, engine.snapshot())
    assertEquals(0.0, engine.displacementAt(1), 0.0)
    assertEquals(v1, engine.velocityAt(1), 0.0)
    assertEquals(0.0, engine.simulationTime, 0.0)
    assertEquals(0L, engine.stepCount)
  }

  @Test
  fun test20_resetRestoresOriginalStateAndTelemetry() {
    val params = standardParams(45)
    val init = WaveInitialState.localizedGaussianPulse(params, 0.6, 0.1, 0.04)
    val engine = WaveEquationEngine(params, init)
    val origU = engine.displacementCopy()
    val origV = engine.velocityCopy()
    val origE = engine.energy()

    // Run for 0.04 s (well away from the fundamental full period T₁ = 2L/c = 0.2 s).
    repeat(10) { assertTrue(engine.step(0.004)) }
    assertTrue(engine.simulationTime > 0.03)
    assertTrue(engine.stepCount == 10L)
    assertTrue(engine.lastSubsteps >= 1)
    assertTrue(engine.lastCourantNumber > 0.0)
    assertTrue(maxAbsDiff(origU, engine.displacementCopy()) > 0.01)

    engine.reset()
    assertArrayEquals(origU, engine.displacementCopy(), 0.0)
    assertArrayEquals(origV, engine.velocityCopy(), 0.0)
    assertEquals(origE, engine.energy())
    assertEquals(0.0, engine.simulationTime, 0.0)
    assertEquals(0L, engine.stepCount)
    assertEquals(0, engine.lastSubsteps)
    assertEquals(0.0, engine.lastCourantNumber, 0.0)
  }

  @Test
  fun test21_deterministicExecution() {
    val params = standardParams(65)
    val init = WaveInitialState.localizedGaussianPulse(params, 0.55, 0.11, 0.035)
    val eng1 = WaveEquationEngine(params, init)
    val eng2 = WaveEquationEngine(params, init)

    val schedule = listOf(0.0005, 0.003, 0.01, 0.0012, 0.008)
    repeat(10) {
      for (dt in schedule) {
        assertTrue(eng1.step(dt))
        assertTrue(eng2.step(dt))
      }
    }
    assertEquals(eng1.snapshot(), eng2.snapshot())
    assertArrayEquals(eng1.displacementCopy(), eng2.displacementCopy(), 0.0)
    assertArrayEquals(eng1.velocityCopy(), eng2.velocityCopy(), 0.0)
  }

  @Test
  fun test22_defensiveCopyingAndSnapshotImmutability() {
    val params = standardParams(11)
    val uIn = DoubleArray(11) { if (it in 1..9) 0.01 * it else 0.0 }
    val vIn = DoubleArray(11) { if (it in 1..9) -0.02 * it else 0.0 }
    val init = WaveInitialState(uIn, vIn)

    // Mutate original input arrays after constructing WaveInitialState.
    uIn.fill(99.0)
    vIn.fill(-99.0)
    assertEquals(0.05, init.displacementAt(5), 0.0)
    assertEquals(-0.10, init.velocityAt(5), 0.0)

    // Mutate copies returned from WaveInitialState.
    val initUCopy = init.displacementCopy().also { it[5] = 123.0 }
    val initVCopy = init.velocityCopy().also { it[5] = -123.0 }
    assertTrue(initUCopy[5] != init.displacementAt(5))
    assertTrue(initVCopy[5] != init.velocityAt(5))

    val engine = WaveEquationEngine(params, init)
    val snap = engine.snapshot()

    // Mutate copies returned from engine & snapshot.
    val engUCopy = engine.displacementCopy().also { it[5] = 777.0 }
    val snapUCopy = snap.displacementCopy().also { it[5] = 888.0 }
    assertEquals(0.05, engine.displacementAt(5), 0.0)
    assertEquals(0.05, snap.displacementAt(5), 0.0)
    assertTrue(engUCopy[5] != snap.displacementAt(5))
    assertTrue(snapUCopy[5] != engine.displacementAt(5))

    // Advancing the engine must not alter an earlier snapshot.
    assertTrue(engine.step(0.01))
    assertEquals(0.0, snap.timeSeconds, 0.0)
    assertEquals(0.05, snap.displacementAt(5), 0.0)
    assertTrue(engine.simulationTime > snap.timeSeconds)
  }

  @Test
  fun test23_callerProvidedBufferSizeValidation() {
    val params = standardParams(17)
    val init = WaveInitialState.discreteSineMode(params, 1, 0.02)
    val engine = WaveEquationEngine(params, init)
    val snap = engine.snapshot()

    val tooSmall = DoubleArray(16)
    val tooLarge = DoubleArray(18)
    val exactU = DoubleArray(17)
    val exactV = DoubleArray(17)

    assertThrowsIllegalArgument { init.copyDisplacementInto(tooSmall) }
    assertThrowsIllegalArgument { init.copyVelocityInto(tooLarge) }
    assertThrowsIllegalArgument { engine.copyDisplacementInto(tooSmall) }
    assertThrowsIllegalArgument { engine.copyVelocityInto(tooLarge) }
    assertThrowsIllegalArgument { snap.copyDisplacementInto(tooSmall) }
    assertThrowsIllegalArgument { snap.copyVelocityInto(tooLarge) }

    init.copyDisplacementInto(exactU)
    init.copyVelocityInto(exactV)
    assertArrayEquals(init.displacementCopy(), exactU, 0.0)
    assertArrayEquals(init.velocityCopy(), exactV, 0.0)

    engine.copyDisplacementInto(exactU)
    engine.copyVelocityInto(exactV)
    assertArrayEquals(engine.displacementCopy(), exactU, 0.0)
    assertArrayEquals(engine.velocityCopy(), exactV, 0.0)

    snap.copyDisplacementInto(exactU)
    snap.copyVelocityInto(exactV)
    assertArrayEquals(snap.displacementCopy(), exactU, 0.0)
    assertArrayEquals(snap.velocityCopy(), exactV, 0.0)
  }
}
