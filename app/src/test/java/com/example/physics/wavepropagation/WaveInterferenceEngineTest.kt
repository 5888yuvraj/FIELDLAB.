package com.example.physics.wavepropagation

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Pure JVM tests for Stage 6O [WaveInterferenceEngine].
 */
class WaveInterferenceEngineTest {

  private fun params(
    bc: WaveBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
    length: Double = 2.0,
    tension: Double = 25.0,
    mu: Double = 0.25, // c = 10 m/s
    gridPoints: Int = 101,
  ) = WaveStringParameters(length, tension, mu, gridPoints, bc)

  @Test
  fun test01_independentComponentInitialization() {
    val p = params()
    val pulses = listOf(
      TravelingGaussianPulse(0.04, 0.6, 0.08, WavePropagationDirection.RIGHT),
      TravelingGaussianPulse(-0.025, 1.4, 0.10, WavePropagationDirection.LEFT),
    )
    val engine = WaveInterferenceEngine.fromPulses(p, pulses)
    assertEquals(2, engine.componentCount)
    assertEquals(p.gridPointCount, engine.gridPointCount)
    val s0 = pulses[0].toInitialState(p)
    val s1 = pulses[1].toInitialState(p)
    assertArrayEquals(s0.displacementCopy(), engine.componentDisplacementCopy(0), 0.0)
    assertArrayEquals(s0.velocityCopy(), engine.componentVelocityCopy(0), 0.0)
    assertArrayEquals(s1.displacementCopy(), engine.componentDisplacementCopy(1), 0.0)
    assertArrayEquals(s1.velocityCopy(), engine.componentVelocityCopy(1), 0.0)
  }

  @Test
  fun test02_resultantInitialStateEqualsComponentSum() {
    val p = params()
    val pulses = listOf(
      TravelingGaussianPulse(0.04, 0.5, 0.09, WavePropagationDirection.RIGHT),
      TravelingGaussianPulse(-0.03, 1.1, 0.08, WavePropagationDirection.LEFT),
      TravelingGaussianPulse(0.02, 1.5, 0.10, WavePropagationDirection.LEFT),
    )
    val engine = WaveInterferenceEngine.fromPulses(p, pulses)
    for (i in 0 until p.gridPointCount) {
      val uSum = (0 until 3).sumOf { engine.componentDisplacementAt(it, i) }
      val vSum = (0 until 3).sumOf { engine.componentVelocityAt(it, i) }
      assertEquals(uSum, engine.resultantDisplacementAt(i), 1e-15)
      assertEquals(vSum, engine.resultantVelocityAt(i), 1e-15)
    }
  }

  @Test
  fun test03_numericalSuperpositionPreservedDuringPropagation() {
    val p = params()
    val pulses = WaveInterferencePresets.pulsesFor(WaveInterferencePreset.CONSTRUCTIVE, p)
    val engine = WaveInterferenceEngine.fromPulses(p, pulses)
    repeat(160) {
      assertTrue(engine.step(0.001))
    }
    var maxDiffU = 0.0
    var maxDiffV = 0.0
    for (i in 0 until p.gridPointCount) {
      val uSum = engine.componentDisplacementAt(0, i) + engine.componentDisplacementAt(1, i)
      val vSum = engine.componentVelocityAt(0, i) + engine.componentVelocityAt(1, i)
      maxDiffU = maxOf(maxDiffU, abs(engine.resultantDisplacementAt(i) - uSum))
      maxDiffV = maxOf(maxDiffV, abs(engine.resultantVelocityAt(i) - vSum))
    }
    assertTrue("Linear superposition error too large in u: $maxDiffU", maxDiffU < 1e-13)
    assertTrue("Linear superposition error too large in v: $maxDiffV", maxDiffV < 1e-11)
  }

  @Test
  fun test04_constructivePulseOverlapDoublesAmplitude() {
    val p = params() // c = 10 m/s; pulses at 0.6 and 1.4 meet at x = 1.0 (idx 50) at t = 0.04 s.
    val pulses = WaveInterferencePresets.pulsesFor(WaveInterferencePreset.CONSTRUCTIVE, p)
    val engine = WaveInterferenceEngine.fromPulses(p, pulses)
    var maxMid = 0.0
    repeat(80) {
      assertTrue(engine.step(0.001))
      maxMid = maxOf(maxMid, engine.resultantDisplacementAt(50))
    }
    assertTrue("Expected constructive overlap peak > 0.072 m, got $maxMid", maxMid > 0.072)
  }

  @Test
  fun test05_destructivePulseOverlapCancelsDisplacement() {
    val p = params()
    val pulses = WaveInterferencePresets.pulsesFor(WaveInterferencePreset.DESTRUCTIVE, p)
    val engine = WaveInterferenceEngine.fromPulses(p, pulses)
    // At t = 0.04 s (40 steps of 0.001 s), symmetric opposite pulses meet directly at x = 1.0 m.
    repeat(40) {
      assertTrue(engine.step(0.001))
    }
    val resMaxAbs = (0 until p.gridPointCount).maxOf { abs(engine.resultantDisplacementAt(it)) }
    val compPeak = (0 until p.gridPointCount).maxOf { abs(engine.componentDisplacementAt(0, it)) }
    assertTrue("Individual component must remain substantial (>0.03 m), got $compPeak", compPeak > 0.03)
    assertTrue("Resultant should cancel closely (<0.005 m) at overlap, got $resMaxAbs", resMaxAbs < 0.005)
  }

  @Test
  fun test06_partialCancellationForUnequalPulses() {
    val p = params()
    val pulses = WaveInterferencePresets.pulsesFor(WaveInterferencePreset.PARTIAL, p)
    val engine = WaveInterferenceEngine.fromPulses(p, pulses)
    repeat(40) {
      assertTrue(engine.step(0.001))
    }
    val extrema = engine.resultantExtrema()
    assertTrue("Expected incomplete cancellation (max > 0.01 m), got ${extrema.maxMeters}", extrema.maxMeters > 0.01)
    assertTrue("Expected smaller peak than pulse 1 alone (< 0.045 m), got ${extrema.maxMeters}", extrema.maxMeters < 0.045)
  }

  @Test
  fun test07_superpositionUnderAllFourBoundaryConfigurations() {
    val configs = listOf(
      WaveBoundaryConditions.FIXED_FIXED,
      WaveBoundaryConditions.FREE_FREE,
      WaveBoundaryConditions.FIXED_FREE,
      WaveBoundaryConditions.FREE_FIXED,
    )
    for (bc in configs) {
      val p = params(bc)
      val pulses = listOf(
        TravelingGaussianPulse(0.04, 0.5, 0.08, WavePropagationDirection.LEFT),
        TravelingGaussianPulse(0.03, 1.5, 0.08, WavePropagationDirection.RIGHT),
      )
      val engine = WaveInterferenceEngine.fromPulses(p, pulses)
      repeat(140) {
        assertTrue(engine.step(0.001))
      }
      for (i in 0 until p.gridPointCount) {
        val uSum = engine.componentDisplacementAt(0, i) + engine.componentDisplacementAt(1, i)
        assertEquals("Superposition mismatch for ${bc.label} at node $i", uSum, engine.resultantDisplacementAt(i), 1e-13)
      }
      if (bc.left == WaveEndCondition.FIXED) {
        assertEquals(0.0, engine.resultantDisplacementAt(0), 0.0)
      }
      if (bc.right == WaveEndCondition.FIXED) {
        assertEquals(0.0, engine.resultantDisplacementAt(p.segmentCount), 0.0)
      }
    }
  }

  @Test
  fun test08_individualAndResultantDisplacementArraysMatch() {
    val p = params()
    val pulses = WaveInterferencePresets.pulsesFor(WaveInterferencePreset.CUSTOM, p)
    val engine = WaveInterferenceEngine.fromPulses(p, pulses)
    repeat(25) { assertTrue(engine.step(0.001)) }
    val c0 = engine.componentDisplacementCopy(0)
    val c1 = engine.componentDisplacementCopy(1)
    val res = engine.resultantDisplacementCopy()
    assertEquals(p.gridPointCount, c0.size)
    assertEquals(p.gridPointCount, c1.size)
    assertEquals(p.gridPointCount, res.size)
    for (i in 0 until p.gridPointCount) {
      assertEquals(c0[i] + c1[i], res[i], 1e-13)
    }
  }

  @Test
  fun test09_synchronizedComponentSimulationTimes() {
    val p = params()
    val engine = WaveInterferenceEngine.fromPulses(
      p,
      WaveInterferencePresets.pulsesFor(WaveInterferencePreset.CONSTRUCTIVE, p),
    )
    repeat(35) {
      assertTrue(engine.step(0.002))
      val t = engine.simulationTime
      val steps = engine.stepCount
      for (j in 0 until engine.componentCount) {
        assertEquals(t, engine.componentSimulationTime(j), 0.0)
        assertEquals(steps, engine.componentStepCount(j))
      }
    }
  }

  @Test
  fun test10_synchronizedCflSubstepping() {
    val p = params()
    val engine = WaveInterferenceEngine.fromPulses(
      p,
      WaveInterferencePresets.pulsesFor(WaveInterferencePreset.CONSTRUCTIVE, p),
    )
    val dt = p.maxStableSubstepDt * 4.7
    assertTrue(engine.step(dt))
    assertTrue(engine.lastSubsteps >= 5)
    assertTrue(engine.lastCourantNumber > 0.0 && engine.lastCourantNumber <= MAX_COURANT_NUMBER)
    for (j in 0 until engine.componentCount) {
      assertEquals(engine.lastSubsteps, engine.componentLastSubsteps(j))
      assertEquals(engine.lastCourantNumber, engine.componentLastCourantNumber(j), 0.0)
    }
  }

  @Test
  fun test11_resultantEnergyAccountsForQuadraticCrossTerms() {
    val p = params()
    // Nearly identical overlapping pulses: E(u + u) = 4 E(u) != 2 E(u) = E(u) + E(u).
    val p1 = TravelingGaussianPulse(0.04, 1.0, 0.10, WavePropagationDirection.RIGHT)
    val p2 = TravelingGaussianPulse(0.04, 1.0, 0.10, WavePropagationDirection.RIGHT)
    val engine = WaveInterferenceEngine.fromPulses(p, listOf(p1, p2))
    val eRes = engine.resultantEnergy().totalEnergy
    val eSum = engine.componentEnergy(0).totalEnergy + engine.componentEnergy(1).totalEnergy
    assertEquals(2.0 * eSum, eRes, eRes * 1e-12) // 4 E_1 = 2 * (E_1 + E_1)

    // Opposite overlapping pulses cancel completely: E(u - u) = 0 != 2 E(u).
    val pOpp = TravelingGaussianPulse(-0.04, 1.0, 0.10, WavePropagationDirection.RIGHT)
    val cancelEngine = WaveInterferenceEngine.fromPulses(p, listOf(p1, pOpp))
    assertEquals(0.0, cancelEngine.resultantEnergy().totalEnergy, 1e-15)
    assertTrue(cancelEngine.componentEnergy(0).totalEnergy > 0.0)
  }

  @Test
  fun test12_resetRestoresEveryComponentAndResultant() {
    val p = params()
    val engine = WaveInterferenceEngine.fromPulses(
      p,
      WaveInterferencePresets.pulsesFor(WaveInterferencePreset.PARTIAL, p),
    )
    val initSnap = engine.snapshot()
    repeat(60) { assertTrue(engine.step(0.001)) }
    assertTrue(engine.simulationTime > 0.0)
    engine.reset()
    assertEquals(0.0, engine.simulationTime, 0.0)
    assertEquals(0L, engine.stepCount)
    assertEquals(initSnap, engine.snapshot())
    assertNull(engine.lastWarningMessage)
    assertFalse(engine.lastGroupResetOccurred)
  }

  @Test
  fun test13_deterministicExecution() {
    val p = params(WaveBoundaryConditions.FIXED_FREE)
    val pulses = WaveInterferencePresets.pulsesFor(WaveInterferencePreset.PARTIAL, p)
    val e1 = WaveInterferenceEngine.fromPulses(p, pulses)
    val e2 = WaveInterferenceEngine.fromPulses(p, pulses)
    repeat(75) {
      assertTrue(e1.step(0.0015))
      assertTrue(e2.step(0.0015))
    }
    assertEquals(e1.snapshot(), e2.snapshot())
  }

  @Test
  fun test14_callerBufferAndSnapshotCorrectness() {
    val p = params()
    val engine = WaveInterferenceEngine.fromPulses(
      p,
      WaveInterferencePresets.pulsesFor(WaveInterferencePreset.CONSTRUCTIVE, p),
    )
    repeat(20) { assertTrue(engine.step(0.001)) }
    val snap = engine.snapshot()
    val resBuf = DoubleArray(p.gridPointCount)
    val c0Buf = DoubleArray(p.gridPointCount)
    val c1Buf = DoubleArray(p.gridPointCount)
    engine.copyResultantDisplacementInto(resBuf)
    engine.copyComponentDisplacementInto(0, c0Buf)
    engine.copyComponentDisplacementInto(1, c1Buf)
    assertArrayEquals(snap.resultantDisplacementCopy(), resBuf, 0.0)
    assertArrayEquals(snap.componentDisplacementCopy(0), c0Buf, 0.0)
    assertArrayEquals(snap.componentDisplacementCopy(1), c1Buf, 0.0)

    // Mutating returned snapshot copy must not affect snapshot or engine.
    val mutated = snap.resultantDisplacementCopy()
    mutated[40] = 123.0
    assertEquals(resBuf[40], snap.resultantDisplacementAt(40), 0.0)
    assertEquals(resBuf[40], engine.resultantDisplacementAt(40), 0.0)
  }

  @Test
  fun test15_groupRejectionHandlingNeverDesynchronizesMembers() {
    val p = params()
    val engine = WaveInterferenceEngine.fromPulses(
      p,
      WaveInterferencePresets.pulsesFor(WaveInterferencePreset.CONSTRUCTIVE, p),
    )
    repeat(15) { assertTrue(engine.step(0.001)) }
    val beforeSnap = engine.snapshot()

    val excessiveDt = p.maxStableSubstepDt * (MAX_INTERNAL_SUBSTEPS + 5.0)
    assertFalse(engine.step(excessiveDt))
    assertNotNull(engine.lastWarningMessage)
    assertEquals(beforeSnap, engine.snapshot())

    assertFalse(engine.step(Double.NaN))
    assertFalse(engine.step(0.0))
    assertFalse(engine.step(-0.001))
    assertEquals(beforeSnap, engine.snapshot())

    // Confirm all member times and step counts remain strictly equal.
    for (j in 0 until engine.componentCount) {
      assertEquals(engine.simulationTime, engine.componentSimulationTime(j), 0.0)
      assertEquals(engine.stepCount, engine.componentStepCount(j))
    }
  }
}
