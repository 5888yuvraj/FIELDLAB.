package com.example.physics.wavepropagation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class WaveEnergyAnalysisTest {

  private fun params(
    length: Double = 2.0,
    tension: Double = 20.0,
    mu: Double = 0.5,
    n: Int = 101,
    bc: WaveBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
  ) = WaveStringParameters(
    lengthMeters = length,
    tensionNewtons = tension,
    linearDensityKgPerM = mu,
    gridPointCount = n,
    boundaryConditions = bc,
  )

  private fun assertArrayClose(expected: Double, actual: Double, relTol: Double = 1e-11, absTol: Double = 1e-12) {
    val tol = maxOf(absTol, abs(expected) * relTol)
    assertEquals("expected=$expected actual=$actual tol=$tol", expected, actual, tol)
  }

  @Test
  fun test01_totalEnergyAgreesWithComputeWaveEnergy() {
    val p = params(bc = WaveBoundaryConditions.FIXED_FIXED)
    val state = TravelingGaussianPulse(0.05, 0.8, 0.14, WavePropagationDirection.RIGHT).toInitialState(p)
    val u = state.displacementCopy()
    val v = state.velocityCopy()

    val direct = computeWaveEnergy(p.linearDensityKgPerM, p.tensionNewtons, p.dx, u, v, p.boundaryConditions)
    val result = WaveEnergyAnalysis.analyze(p, u, v, initialTotalEnergyJoules = direct.totalEnergy)

    assertArrayClose(direct.kineticEnergy, result.energy.kineticEnergy)
    assertArrayClose(direct.potentialEnergy, result.energy.potentialEnergy)
    assertArrayClose(direct.totalEnergy, result.energy.totalEnergy)
    assertEquals(0.0, result.summary.relativeEnergyDeviation!!, 1e-14)
  }

  @Test
  fun test02_03_04_cellDensityIntegrationsAgreeWithGlobalEnergies() {
    val p = params(bc = WaveBoundaryConditions.FIXED_FIXED)
    val state = TravelingGaussianPulse(0.04, 1.0, 0.12, WavePropagationDirection.LEFT).toInitialState(p)
    val result = WaveEnergyAnalysis.analyze(p, state.displacementCopy(), state.velocityCopy())

    var sumK = 0.0
    var sumP = 0.0
    var sumT = 0.0
    for (i in 0 until p.segmentCount) {
      sumK += result.kineticDensityAt(i) * p.dx
      sumP += result.potentialDensityAt(i) * p.dx
      sumT += result.totalDensityAt(i) * p.dx
    }
    assertArrayClose(result.energy.kineticEnergy, sumK)
    assertArrayClose(result.energy.potentialEnergy, sumP)
    assertArrayClose(result.energy.totalEnergy, sumT)
    assertArrayClose(result.energy.kineticEnergy, result.summary.integratedKineticEnergyJoules)
    assertArrayClose(result.energy.potentialEnergy, result.summary.integratedPotentialEnergyJoules)
    assertArrayClose(result.energy.totalEnergy, result.summary.integratedTotalEnergyJoules)
  }

  @Test
  fun test05_allFourBoundaryConfigurationsConsistent() {
    val bcs = listOf(
      WaveBoundaryConditions.FIXED_FIXED,
      WaveBoundaryConditions.FREE_FREE,
      WaveBoundaryConditions.FIXED_FREE,
      WaveBoundaryConditions.FREE_FIXED,
    )
    for (bc in bcs) {
      val p = params(n = 65, bc = bc)
      val state = WaveStandingModes.buildPureModeInitialState(p, 2, 0.04, 0.6)
      val result = WaveEnergyAnalysis.analyze(p, state.displacementCopy(), state.velocityCopy())
      assertArrayClose(result.energy.kineticEnergy, result.summary.integratedKineticEnergyJoules)
      assertArrayClose(result.energy.potentialEnergy, result.summary.integratedPotentialEnergyJoules)
      assertArrayClose(result.energy.totalEnergy, result.summary.integratedTotalEnergyJoules)
      assertEquals(0.0, result.summary.leftBoundaryPowerWatts, 0.0)
      assertEquals(0.0, result.summary.rightBoundaryPowerWatts, 0.0)
    }
  }

  @Test
  fun test06_freeEndpointHalfCellKineticWeighting() {
    val p = params(length = 1.0, mu = 2.0, tension = 10.0, n = 5, bc = WaveBoundaryConditions.FREE_FREE)
    val u = DoubleArray(p.gridPointCount)
    val v = doubleArrayOf(3.0, 0.0, 0.0, 0.0, 4.0)
    val result = WaveEnergyAnalysis.analyze(p, u, v)
    val expectedKe = 0.5 * p.linearDensityKgPerM * p.dx * (0.5 * 9.0 + 0.5 * 16.0)
    assertArrayClose(expectedKe, result.energy.kineticEnergy)
    assertArrayClose(expectedKe, result.summary.integratedKineticEnergyJoules)
    // Cell 0 gets (mu/4)*(3^2+0) = 4.5 J/m -> *dx = 1.125 J
    assertArrayClose(0.25 * p.linearDensityKgPerM * 9.0, result.kineticDensityAt(0))
    assertArrayClose(0.25 * p.linearDensityKgPerM * 16.0, result.kineticDensityAt(p.segmentCount - 1))
  }

  @Test
  fun test07_fixedEndpointsContributeZeroKineticEnergy() {
    val p = params(length = 1.0, mu = 2.0, tension = 10.0, n = 5, bc = WaveBoundaryConditions.FIXED_FIXED)
    val u = DoubleArray(p.gridPointCount)
    val v = doubleArrayOf(99.0, 2.0, 0.0, 0.0, -77.0)
    val result = WaveEnergyAnalysis.analyze(p, u, v)
    val expectedKe = 0.5 * p.linearDensityKgPerM * p.dx * (4.0)
    assertArrayClose(expectedKe, result.energy.kineticEnergy)
    assertArrayClose(expectedKe, result.summary.integratedKineticEnergyJoules)
  }

  @Test
  fun test08_09_10_travelingPulsePowerSignAndMagnitude() {
    val p = params(length = 4.0, tension = 25.0, mu = 1.0, n = 201)
    val rightState = TravelingGaussianPulse(0.05, 2.0, 0.25, WavePropagationDirection.RIGHT).toInitialState(p)
    val leftState = TravelingGaussianPulse(0.05, 2.0, 0.25, WavePropagationDirection.LEFT).toInitialState(p)

    val rightRes = WaveEnergyAnalysis.analyze(p, rightState.displacementCopy(), rightState.velocityCopy(), probeLinkIndex = 108)
    val leftRes = WaveEnergyAnalysis.analyze(p, leftState.displacementCopy(), leftState.velocityCopy(), probeLinkIndex = 108)

    assertTrue("Right-traveling pulse must transport positive power", rightRes.probe.instantaneousPowerWatts > 0.0)
    assertEquals(WavePowerDirection.LEFT_TO_RIGHT, rightRes.probe.direction)

    assertTrue("Left-traveling pulse must transport negative power", leftRes.probe.instantaneousPowerWatts < 0.0)
    assertEquals(WavePowerDirection.RIGHT_TO_LEFT, leftRes.probe.direction)

    // Verify exact discrete link-power formula at link i
    val i = 108
    val vAvg = 0.5 * (rightState.velocityAt(i) + rightState.velocityAt(i + 1))
    val slope = (rightState.displacementAt(i + 1) - rightState.displacementAt(i)) / p.dx
    val expectedP = -p.tensionNewtons * vAvg * slope
    assertArrayClose(expectedP, rightRes.linkPowerAt(i))
    assertArrayClose(-rightRes.probe.instantaneousPowerWatts, leftRes.probe.instantaneousPowerWatts, relTol = 1e-3)
  }

  @Test
  fun test11_25_zeroStateAndZeroEnergyPercentages() {
    val p = params()
    val u = DoubleArray(p.gridPointCount)
    val v = DoubleArray(p.gridPointCount)
    val res = WaveEnergyAnalysis.analyze(p, u, v)

    assertEquals(0.0, res.energy.totalEnergy, 0.0)
    assertEquals(0.0, res.summary.kineticFraction, 0.0)
    assertEquals(0.0, res.summary.potentialFraction, 0.0)
    assertEquals(0.0, res.summary.kineticPercent, 0.0)
    assertEquals(0.0, res.summary.potentialPercent, 0.0)
    assertEquals(0.0, res.summary.maxEnergyDensityJPerM, 0.0)
    assertEquals(0.0, res.probe.instantaneousPowerWatts, 0.0)
    assertEquals(WavePowerDirection.NEGLIGIBLE, res.probe.direction)
  }

  @Test
  fun test12_freeFreeRigidTranslationEnergyAndZeroPower() {
    val p = params(length = 2.0, tension = 20.0, mu = 0.5, n = 51, bc = WaveBoundaryConditions.FREE_FREE)
    val state = WaveStandingModes.buildPureModeInitialState(p, 0, 0.08, 1.5)
    val res = WaveEnergyAnalysis.analyze(p, state.displacementCopy(), state.velocityCopy())

    assertEquals(0.0, res.energy.potentialEnergy, 1e-14)
    val expectedKe = 0.5 * p.linearDensityKgPerM * p.lengthMeters * 1.5 * 1.5
    assertArrayClose(expectedKe, res.energy.kineticEnergy)
    assertEquals(1.0, res.summary.kineticFraction, 1e-12)
    assertEquals(0.0, res.summary.potentialFraction, 1e-12)
    for (i in 0 until p.segmentCount) {
      assertEquals(0.0, res.linkPowerAt(i), 1e-14)
    }
  }

  @Test
  fun test13_14_standingModeInstantaneousNonzeroAndCycleAverageNearZero() {
    val p = params(length = 2.0, tension = 20.0, mu = 0.5, n = 101, bc = WaveBoundaryConditions.FIXED_FIXED)
    val mode = 2
    val amp = 0.05
    val state = WaveStandingModes.buildPureModeInitialState(p, mode, amp, 0.0)
    val engine = WaveEquationEngine(p, state)
    val omega = p.discreteModeAngularFrequency(mode)
    val period = (2.0 * PI) / omega
    val probeLink = 13 // between node and antinode
    val history = WavePowerHistoryBuffer(capacity = 1000, initialObservationWindowSeconds = period)

    var maxAbsInstP = 0.0
    val u = DoubleArray(p.gridPointCount)
    val v = DoubleArray(p.gridPointCount)
    val buffers = WaveEnergyFieldBuffers(p.segmentCount)
    val steps = 240
    val dt = period / steps

    for (s in 0..steps) {
      engine.copyDisplacementInto(u)
      engine.copyVelocityInto(v)
      val sum = WaveEnergyAnalysis.analyzeInto(p, u, v, buffers, probeLinkIndex = probeLink)
      maxAbsInstP = maxOf(maxAbsInstP, abs(sum.probe.instantaneousPowerWatts))
      history.recordSample(engine.simulationTime, sum.probe.instantaneousPowerWatts)
      if (s < steps) assertTrue(engine.step(dt))
    }

    assertTrue("Standing wave instantaneous power should oscillate nonzero internally", maxAbsInstP > 1e-2)
    val summary = history.summarize(probeLink, WaveEnergyAnalysis.linkPositionMeters(p, probeLink))
    assertTrue(
      "Standing wave cycle-averaged power should approach zero (got ${summary.averagePowerWatts}, peak=$maxAbsInstP)",
      abs(summary.averagePowerWatts) < 0.03 * maxAbsInstP,
    )
  }

  @Test
  fun test15_sinusoidalTravelingWaveAveragePowerMatchesAnalytical() {
    val p = params(length = 4.0, tension = 32.0, mu = 0.5, n = 401, bc = WaveBoundaryConditions.FREE_FREE)
    val amp = 0.02
    val k = (2.0 * PI) / 1.0 // wavelength = 1 m
    val omega = p.waveSpeed * k
    val period = (2.0 * PI) / omega
    val expectedRight = WaveEnergyAnalysis.travelingSinusoidalAveragePower(p, amp, omega, WavePropagationDirection.RIGHT)
    val expectedLeft = WaveEnergyAnalysis.travelingSinusoidalAveragePower(p, amp, omega, WavePropagationDirection.LEFT)
    assertArrayClose(0.5 * p.linearDensityKgPerM * p.waveSpeed * omega * omega * amp * amp, expectedRight)
    assertArrayClose(-expectedRight, expectedLeft)

    val probeLink = 200
    val samples = 160
    val u = DoubleArray(p.gridPointCount)
    val v = DoubleArray(p.gridPointCount)
    val buffers = WaveEnergyFieldBuffers(p.segmentCount)
    val rightHist = WavePowerHistoryBuffer(capacity = 300, initialObservationWindowSeconds = period)
    val leftHist = WavePowerHistoryBuffer(capacity = 300, initialObservationWindowSeconds = period)

    for (s in 0..samples) {
      val t = (s.toDouble() / samples) * period
      for (i in 0 until p.gridPointCount) {
        val x = i * p.dx
        u[i] = WaveEnergyAnalysis.travelingSinusoidalDisplacement(p, amp, k, t, WavePropagationDirection.RIGHT, x)
        v[i] = WaveEnergyAnalysis.travelingSinusoidalVelocity(p, amp, k, t, WavePropagationDirection.RIGHT, x)
      }
      val rSum = WaveEnergyAnalysis.analyzeInto(p, u, v, buffers, probeLinkIndex = probeLink)
      rightHist.recordSample(t, rSum.probe.instantaneousPowerWatts)

      for (i in 0 until p.gridPointCount) {
        val x = i * p.dx
        u[i] = WaveEnergyAnalysis.travelingSinusoidalDisplacement(p, amp, k, t, WavePropagationDirection.LEFT, x)
        v[i] = WaveEnergyAnalysis.travelingSinusoidalVelocity(p, amp, k, t, WavePropagationDirection.LEFT, x)
      }
      val lSum = WaveEnergyAnalysis.analyzeInto(p, u, v, buffers, probeLinkIndex = probeLink)
      leftHist.recordSample(t, lSum.probe.instantaneousPowerWatts)
    }

    val rAvg = rightHist.summarize(probeLink, WaveEnergyAnalysis.linkPositionMeters(p, probeLink)).averagePowerWatts
    val lAvg = leftHist.summarize(probeLink, WaveEnergyAnalysis.linkPositionMeters(p, probeLink)).averagePowerWatts
    assertArrayClose(expectedRight, rAvg, relTol = 0.01)
    assertArrayClose(expectedLeft, lAvg, relTol = 0.01)
  }

  @Test
  fun test16_17_18_19_invalidInputsNanInfAndOverflowRejected() {
    val p = params(n = 11)
    val validU = DoubleArray(11)
    val validV = DoubleArray(11)

    // Mismatched array lengths
    assertThrows(IllegalArgumentException::class.java) { WaveEnergyAnalysis.analyze(p, DoubleArray(10), validV) }
    assertThrows(IllegalArgumentException::class.java) { WaveEnergyAnalysis.analyze(p, validU, DoubleArray(12)) }
    assertThrows(IllegalArgumentException::class.java) {
      WaveEnergyAnalysis.analyzeInto(p, validU, validV, WaveEnergyFieldBuffers(5))
    }

    // NaN & Infinity
    val nanU = validU.copyOf().also { it[3] = Double.NaN }
    val infV = validV.copyOf().also { it[4] = Double.POSITIVE_INFINITY }
    assertThrows(IllegalArgumentException::class.java) { WaveEnergyAnalysis.analyze(p, nanU, validV) }
    assertThrows(IllegalArgumentException::class.java) { WaveEnergyAnalysis.analyze(p, validU, infV) }

    // Overflowed energy density
    val hugeV = validV.copyOf().also { it[5] = 1e200 }
    assertThrows(IllegalArgumentException::class.java) { WaveEnergyAnalysis.analyze(p, validU, hugeV) }

    // Overflowed power flow (huge slope * huge velocity)
    val bigU = validU.copyOf().also { it[5] = 1e160 }
    val bigV = validV.copyOf().also { it[5] = 1e160 }
    assertThrows(IllegalArgumentException::class.java) { WaveEnergyAnalysis.analyze(p, bigU, bigV) }
  }

  @Test
  fun test20_21_22_probeValidationMappingAndIntervalEnergy() {
    val p = params(length = 2.0, n = 101)
    val state = WaveStandingModes.buildPureModeInitialState(p, 1, 0.05, 0.3)
    val u = state.displacementCopy()
    val v = state.velocityCopy()

    assertThrows(IllegalArgumentException::class.java) { WaveEnergyAnalysis.analyze(p, u, v, probeLinkIndex = -1) }
    assertThrows(IllegalArgumentException::class.java) { WaveEnergyAnalysis.analyze(p, u, v, probeLinkIndex = p.segmentCount) }
    assertThrows(IllegalArgumentException::class.java) { WaveEnergyAnalysis.linkIndexForPosition(p, -0.01) }
    assertThrows(IllegalArgumentException::class.java) { WaveEnergyAnalysis.linkIndexForPosition(p, 2.01) }

    assertEquals(0, WaveEnergyAnalysis.linkIndexForPosition(p, 0.0))
    assertEquals(p.segmentCount - 1, WaveEnergyAnalysis.linkIndexForPosition(p, 2.0))
    val midIdx = WaveEnergyAnalysis.linkIndexForPosition(p, 1.0)
    assertTrue(abs(WaveEnergyAnalysis.linkPositionMeters(p, midIdx) - 1.0) <= p.dx)

    val res = WaveEnergyAnalysis.analyze(p, u, v)
    val full = res.intervalEnergy(0, p.segmentCount - 1)
    val leftHalf = res.intervalEnergy(0, 49)
    val rightHalf = res.intervalEnergy(50, p.segmentCount - 1)
    assertArrayClose(res.energy.totalEnergy, full.totalEnergyJoules)
    assertArrayClose(full.totalEnergyJoules, leftHalf.totalEnergyJoules + rightHalf.totalEnergyJoules)
    assertArrayClose(res.energy.kineticEnergy, leftHalf.kineticEnergyJoules + rightHalf.kineticEnergyJoules)
    assertArrayClose(res.energy.potentialEnergy, leftHalf.potentialEnergyJoules + rightHalf.potentialEnergyJoules)
  }

  @Test
  fun test23_24_determinismAndDefensiveCopies() {
    val p = params(n = 41)
    val state = TravelingGaussianPulse(0.04, 1.0, 0.15, WavePropagationDirection.RIGHT).toInitialState(p)
    val u = state.displacementCopy()
    val v = state.velocityCopy()

    val r1 = WaveEnergyAnalysis.analyze(p, u, v)
    val r2 = WaveEnergyAnalysis.analyze(p, u, v)
    assertEquals(r1.summary, r2.summary)
    assertTrue(r1.kineticEnergyDensityCopy().contentEquals(r2.kineticEnergyDensityCopy()))
    assertTrue(r1.linkPowerCopy().contentEquals(r2.linkPowerCopy()))

    val origK0 = r1.kineticDensityAt(0)
    val copyK = r1.kineticEnergyDensityCopy()
    copyK[0] = 123456.0
    assertEquals(origK0, r1.kineticDensityAt(0), 0.0)
  }

  @Test
  fun testHistory_trapezoidalNonuniformMonotonicBoundedAndReset() {
    val h = WavePowerHistoryBuffer(capacity = 5, initialObservationWindowSeconds = 1.0)
    // Zero-duration window safety
    val emptySummary = h.summarize(10, 0.5)
    assertEquals(0.0, emptySummary.averagePowerWatts, 0.0)
    assertEquals(0.0, emptySummary.observationDurationSeconds, 0.0)

    h.recordSample(0.0, 0.0)
    val singleSummary = h.summarize(10, 0.5)
    assertEquals(0.0, singleSummary.averagePowerWatts, 0.0)
    assertEquals(1, singleSummary.sampleCount)

    // Non-monotonic timestamp rejected
    assertThrows(IllegalArgumentException::class.java) { h.recordSample(0.0, 1.0) }
    assertThrows(IllegalArgumentException::class.java) { h.recordSample(-0.1, 1.0) }
    assertThrows(IllegalArgumentException::class.java) { h.recordSample(0.2, Double.NaN) }

    // Nonuniform trapezoidal integral of linear P(t) = 4t on [0, 0.6]: exact = 2*(0.6^2) = 0.72 J
    h.recordSample(0.1, 0.4)
    h.recordSample(0.35, 1.4)
    h.recordSample(0.6, 2.4)
    val linSummary = h.summarize(10, 0.5)
    assertArrayClose(0.72, linSummary.netTransportedEnergyJoules)
    assertArrayClose(0.72, linSummary.windowTransportedEnergyJoules)
    assertArrayClose(1.2, linSummary.averagePowerWatts)
    assertArrayClose(0.6, linSummary.observationDurationSeconds)

    // Overflow ring capacity and verify bounded size while cumulative energy keeps accumulating
    h.recordSample(0.8, 3.2)
    h.recordSample(1.1, 4.4)
    h.recordSample(1.5, 6.0)
    assertEquals(5, h.size)
    // Exact integral of 4t on [0, 1.5] = 2 * 2.25 = 4.5 J
    val cappedSummary = h.summarize(10, 1.0)
    assertArrayClose(4.5, cappedSummary.netTransportedEnergyJoules)
    assertArrayClose(1.0, cappedSummary.observationDurationSeconds)
    // Exact integral of 4t on [0.5, 1.5] = 2*(2.25 - 0.25) = 4.0 J -> avg = 4.0 W
    assertArrayClose(4.0, cappedSummary.windowTransportedEnergyJoules)
    assertArrayClose(4.0, cappedSummary.averagePowerWatts)

    // Reset clears history and cumulative energy
    h.clear()
    assertEquals(0, h.size)
    assertEquals(0.0, h.cumulativeTransportedEnergyJoules, 0.0)
  }

  @Test
  fun testHistory_cumulativeSignedEnergyForOscillatingPower() {
    val h = WavePowerHistoryBuffer(capacity = 400, initialObservationWindowSeconds = 2.0)
    val dt = 0.01
    for (k in 0..200) {
      val t = k * dt
      h.recordSample(t, sin(2.0 * PI * t)) // 2 full cycles -> net signed energy = 0
    }
    val s = h.summarize(5, 0.2)
    assertEquals(0.0, s.netTransportedEnergyJoules, 1e-12)
    assertEquals(0.0, s.averagePowerWatts, 1e-12)
  }

  @Test
  fun testSinusoidalTravelingWaveInstantaneousMatchesContinuumAtFineGrid() {
    val p = params(length = 4.0, tension = 16.0, mu = 0.25, n = 401, bc = WaveBoundaryConditions.FREE_FREE)
    val k = 2.0 * PI
    val amp = 0.01
    val t = 0.07
    val u = DoubleArray(p.gridPointCount) { i ->
      WaveEnergyAnalysis.travelingSinusoidalDisplacement(p, amp, k, t, WavePropagationDirection.RIGHT, i * p.dx)
    }
    val v = DoubleArray(p.gridPointCount) { i ->
      WaveEnergyAnalysis.travelingSinusoidalVelocity(p, amp, k, t, WavePropagationDirection.RIGHT, i * p.dx)
    }
    val res = WaveEnergyAnalysis.analyze(p, u, v, probeLinkIndex = 123)
    val xMid = WaveEnergyAnalysis.linkPositionMeters(p, 123)
    val omega = p.waveSpeed * k
    val sVal = sin(k * xMid - omega * t)
    val continuumP = p.tensionNewtons * k * omega * amp * amp * sVal * sVal
    assertArrayClose(continuumP, res.probe.instantaneousPowerWatts, relTol = 0.005)
    assertEquals(0.0, cos(0.0) * 0.0, 0.0)
  }
}
