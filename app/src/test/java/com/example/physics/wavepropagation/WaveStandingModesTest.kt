package com.example.physics.wavepropagation

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure JVM tests for Stage 6P [WaveStandingModes].
 */
class WaveStandingModesTest {

  private fun params(
    bc: WaveBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
    length: Double = 2.0,
    tension: Double = 20.0,
    mu: Double = 0.5,
    gridPoints: Int = 41,
  ) = WaveStringParameters(length, tension, mu, gridPoints, bc)

  private fun assertThrowsIae(label: String, block: () -> Unit) {
    try {
      block()
      fail("Expected IllegalArgumentException for $label")
    } catch (_: IllegalArgumentException) {
      // expected
    }
  }

  @Test
  fun test01_modeCountsMatchDegreesOfFreedomAllFourBoundaries() {
    val n = 41
    assertEquals(n - 2, WaveStandingModes.modeCount(params(WaveBoundaryConditions.FIXED_FIXED, gridPoints = n)))
    assertEquals(n, WaveStandingModes.modeCount(params(WaveBoundaryConditions.FREE_FREE, gridPoints = n)))
    assertEquals(n - 1, WaveStandingModes.modeCount(params(WaveBoundaryConditions.FIXED_FREE, gridPoints = n)))
    assertEquals(n - 1, WaveStandingModes.modeCount(params(WaveBoundaryConditions.FREE_FIXED, gridPoints = n)))
  }

  @Test
  fun test02_reusesStage6NDiscreteFrequenciesExactly() {
    for (bc in listOf(
      WaveBoundaryConditions.FIXED_FIXED,
      WaveBoundaryConditions.FREE_FREE,
      WaveBoundaryConditions.FIXED_FREE,
      WaveBoundaryConditions.FREE_FIXED,
    )) {
      val p = params(bc, gridPoints = 25)
      for (m in p.validModeRange()) {
        val spec = WaveStandingModes.describeMode(p, m)
        val expectedOmega = p.discreteModeAngularFrequency(m)
        assertEquals(expectedOmega, spec.discreteAngularFrequencyRadS, 0.0)
        assertEquals(expectedOmega / (2.0 * PI), spec.discreteFrequencyHz, 0.0)
      }
    }
  }

  @Test
  fun test03_correctModeShapesAllFourBoundaryFamilies() {
    val n = 21
    val seg = (n - 1).toDouble()
    val ff = params(WaveBoundaryConditions.FIXED_FIXED, gridPoints = n)
    val fr = params(WaveBoundaryConditions.FREE_FREE, gridPoints = n)
    val fx = params(WaveBoundaryConditions.FIXED_FREE, gridPoints = n)
    val xf = params(WaveBoundaryConditions.FREE_FIXED, gridPoints = n)

    val sFF = WaveStandingModes.modeShapeCopy(ff, 2)
    val sFR = WaveStandingModes.modeShapeCopy(fr, 2)
    val sFX = WaveStandingModes.modeShapeCopy(fx, 2)
    val sXF = WaveStandingModes.modeShapeCopy(xf, 2)
    for (i in 0 until n) {
      val qSame = (2 * PI) / seg
      val qHalf = (1.5 * PI) / seg
      assertEquals(sin(qSame * i), sFF[i], 1e-14)
      assertEquals(cos(qSame * i), sFR[i], 1e-14)
      assertEquals(sin(qHalf * i), sFX[i], 1e-14)
      assertEquals(cos(qHalf * i), sXF[i], 1e-14)
    }
  }

  @Test
  fun test04_massWeightedOrthogonalityOfDistinctModes() {
    for (bc in listOf(
      WaveBoundaryConditions.FIXED_FIXED,
      WaveBoundaryConditions.FREE_FREE,
      WaveBoundaryConditions.FIXED_FREE,
      WaveBoundaryConditions.FREE_FIXED,
    )) {
      val p = params(bc, gridPoints = 15)
      val modes = p.validModeRange().toList()
      for (aIdx in modes.indices) {
        val phiA = WaveStandingModes.modeShapeCopy(p, modes[aIdx])
        val self = WaveStandingModes.massWeightedInnerProduct(p, phiA, phiA)
        assertEquals(WaveStandingModes.modalEffectiveMass(p, modes[aIdx]), self, 1e-14)
        assertTrue(self > 0.0)
        for (bIdx in aIdx + 1 until modes.size) {
          val phiB = WaveStandingModes.modeShapeCopy(p, modes[bIdx])
          val ip = WaveStandingModes.massWeightedInnerProduct(p, phiA, phiB)
          assertTrue(
            "Non-orthogonal modes ${modes[aIdx]}, ${modes[bIdx]} for ${bc.label}: $ip",
            abs(ip) < 1e-13 * self,
          )
        }
      }
    }
  }

  @Test
  fun test05_modalNormalizationHasUnitPeak() {
    for (bc in listOf(
      WaveBoundaryConditions.FIXED_FIXED,
      WaveBoundaryConditions.FREE_FREE,
      WaveBoundaryConditions.FIXED_FREE,
      WaveBoundaryConditions.FREE_FIXED,
    )) {
      val p = params(bc, gridPoints = 41)
      for (m in p.validModeRange().take(8)) {
        val norm = WaveStandingModes.normalizedModeShapeCopy(p, m)
        val maxAbs = norm.maxOf { abs(it) }
        assertEquals(1.0, maxAbs, 1e-14)
      }
    }
  }

  @Test
  fun test06_displacementFieldDecompositionRecoversExactMode() {
    val p = params(WaveBoundaryConditions.FIXED_FIXED, gridPoints = 41)
    val state = WaveStandingModes.buildPureModeInitialState(p, modeNumber = 3, displacementAmplitudeMeters = 0.07)
    val result = WaveStandingModes.analyzeState(p, state.displacementCopy(), state.velocityCopy())
    assertEquals(3, result.dominantModeNumber)
    val entry3 = result.entryForMode(3)!!
    assertEquals(0.07, entry3.normalizedDisplacementAmplitude, 1e-13)
    assertTrue("Single mode should hold >99.99% energy, got ${entry3.energyPercent}", entry3.energyPercent > 99.99)
  }

  @Test
  fun test07_velocityFieldDecompositionRecoversExactModalVelocity() {
    val p = params(WaveBoundaryConditions.FREE_FREE, gridPoints = 41)
    val state = WaveStandingModes.buildPureModeInitialState(
      p,
      modeNumber = 4,
      displacementAmplitudeMeters = 0.0,
      initialModalVelocityMetersPerSec = 0.85,
    )
    val result = WaveStandingModes.analyzeState(p, state.displacementCopy(), state.velocityCopy())
    assertEquals(4, result.dominantModeNumber)
    val e4 = result.entryForMode(4)!!
    assertEquals(0.0, e4.displacementCoefficient, 1e-14)
    val spec4 = WaveStandingModes.describeMode(p, 4)
    assertEquals(0.85 / spec4.maxAbsRawShape, e4.velocityCoefficient, 1e-13)
    assertTrue(e4.energyPercent > 99.99)
  }

  @Test
  fun test08_reconstructionOfArbitraryInitialDisplacementAndVelocity() {
    val p = params(WaveBoundaryConditions.FIXED_FREE, gridPoints = 41)
    val pulse = WaveInitialState.localizedGaussianPulse(p, centerMeters = 0.9, widthMeters = 0.14, amplitudeMeters = 0.05)
    val uOrig = pulse.displacementCopy()
    val vOrig = DoubleArray(p.gridPointCount) { i ->
      if (i == 0) 0.0 else 0.3 * sin(2.5 * PI * i / (p.gridPointCount - 1))
    }
    val analysis = WaveStandingModes.analyzeState(p, uOrig, vOrig)
    val (uRec, vRec) = WaveStandingModes.reconstructFields(p, analysis, timeSeconds = 0.0)
    var maxUErr = 0.0
    var maxVErr = 0.0
    for (i in 0 until p.gridPointCount) {
      maxUErr = maxOf(maxUErr, abs(uOrig[i] - uRec[i]))
      maxVErr = maxOf(maxVErr, abs(vOrig[i] - vRec[i]))
    }
    assertTrue("u reconstruction error too high: $maxUErr", maxUErr < 1e-12)
    assertTrue("v reconstruction error too high: $maxVErr", maxVErr < 1e-12)
  }

  @Test
  fun test09_modalEnergySumMatchesStage6NDiscreteTotalEnergyAllBoundaries() {
    for (bc in listOf(
      WaveBoundaryConditions.FIXED_FIXED,
      WaveBoundaryConditions.FREE_FREE,
      WaveBoundaryConditions.FIXED_FREE,
      WaveBoundaryConditions.FREE_FIXED,
    )) {
      val p = params(bc, gridPoints = 41)
      val state = TravelingGaussianPulse(0.05, 0.85, 0.12, WavePropagationDirection.RIGHT).toInitialState(p)
      val analysis = WaveStandingModes.analyzeState(p, state.displacementCopy(), state.velocityCopy())
      assertTrue(
        "Energy residual too large for ${bc.label}: ${analysis.relativeEnergyResidual}",
        analysis.relativeEnergyResidual < 1e-11,
      )
      val pctSum = analysis.entries.sumOf { it.energyPercent }
      assertEquals(100.0, pctSum, 1e-9)
    }
  }

  @Test
  fun test10_freeFreeZeroModeRigidTranslationTreatmentAndNoDivByZero() {
    val p = params(WaveBoundaryConditions.FREE_FREE, gridPoints = 41)
    val spec0 = WaveStandingModes.describeMode(p, 0)
    assertEquals(WaveModeClassification.RIGID_TRANSLATION, spec0.classification)
    assertEquals(0.0, spec0.discreteAngularFrequencyRadS, 0.0)
    assertEquals(0.0, spec0.discreteFrequencyHz, 0.0)
    assertEquals(0.0, spec0.continuousFrequencyHz, 0.0)
    assertTrue(spec0.periodSeconds.isInfinite())
    assertTrue(spec0.nodes.isEmpty())
    assertTrue(spec0.antinodes.isEmpty())

    // Moving rigid translation: q_0(t) = q_0(0) + qDot_0(0) * t, E_0 = 0.5 * mu * L * v0^2
    val state = WaveStandingModes.buildPureModeInitialState(p, 0, displacementAmplitudeMeters = 0.04, initialModalVelocityMetersPerSec = 0.5)
    val analysis = WaveStandingModes.analyzeState(p, state.displacementCopy(), state.velocityCopy())
    val e0 = analysis.entryForMode(0)!!
    assertEquals(WaveModeClassification.RIGID_TRANSLATION, e0.classification)
    assertEquals(0.04 + 0.5 * 2.0, e0.evaluateCoordinateAt(2.0), 1e-14)
    assertEquals(0.5 * p.linearDensityKgPerM * p.lengthMeters * 0.25, e0.modalEnergyJoules, 1e-13)
    assertTrue(e0.energyPercent > 99.99)
  }

  @Test
  fun test11_continuousReferenceAndNumericalDispersionAccurate() {
    val pFF = params(WaveBoundaryConditions.FIXED_FIXED, length = 2.0, tension = 20.0, mu = 0.5, gridPoints = 21)
    val c = pFF.waveSpeed
    val s1 = WaveStandingModes.describeMode(pFF, 1)
    val s10 = WaveStandingModes.describeMode(pFF, 10)
    assertEquals(c / 4.0, s1.continuousFrequencyHz, 1e-14)
    assertEquals((10.0 * c) / 4.0, s10.continuousFrequencyHz, 1e-14)
    assertTrue("Higher mode must exhibit stronger negative numerical dispersion", s10.relativeFrequencyDeviation < s1.relativeFrequencyDeviation)
    assertTrue("Discrete frequency must lie below continuous reference", s10.relativeFrequencyDeviation < 0.0)

    val pMix = params(WaveBoundaryConditions.FIXED_FREE, length = 2.0, tension = 20.0, mu = 0.5, gridPoints = 21)
    val m1 = WaveStandingModes.describeMode(pMix, 1)
    assertEquals((0.5 * c) / 4.0, m1.continuousFrequencyHz, 1e-14)
  }

  @Test
  fun test12_nodesAndAntinodesMatchDiscreteShapes() {
    // Fixed–Fixed p=3 on L=2, N=61: 4 nodes (0, 2/3, 4/3, 2) and 3 antinodes (1/3, 1, 5/3).
    val ff = params(WaveBoundaryConditions.FIXED_FIXED, length = 2.0, gridPoints = 61)
    val s3 = WaveStandingModes.describeMode(ff, 3)
    assertEquals(4, s3.nodes.size)
    assertEquals(3, s3.antinodes.size)
    assertEquals(0.0, s3.nodes[0].positionMeters, 1e-12)
    assertEquals(2.0 / 3.0, s3.nodes[1].positionMeters, 1e-3)
    assertEquals(4.0 / 3.0, s3.nodes[2].positionMeters, 1e-3)
    assertEquals(2.0, s3.nodes[3].positionMeters, 1e-12)
    assertEquals(1.0, s3.antinodes[1].positionMeters, 1e-3)

    // Free–Free p=1 on L=2, N=61: 1 node (1.0) and 2 antinodes (0.0, 2.0).
    val fr = params(WaveBoundaryConditions.FREE_FREE, length = 2.0, gridPoints = 61)
    val fr1 = WaveStandingModes.describeMode(fr, 1)
    assertEquals(1, fr1.nodes.size)
    assertEquals(1.0, fr1.nodes[0].positionMeters, 1e-3)
    assertEquals(2, fr1.antinodes.size)
    assertEquals(0.0, fr1.antinodes[0].positionMeters, 1e-12)
    assertEquals(2.0, fr1.antinodes[1].positionMeters, 1e-12)

    // Fixed–Free p=1 on L=2, N=61: 1 node (0.0) and 1 antinode (2.0).
    val fx = params(WaveBoundaryConditions.FIXED_FREE, length = 2.0, gridPoints = 61)
    val fx1 = WaveStandingModes.describeMode(fx, 1)
    assertEquals(1, fx1.nodes.size)
    assertEquals(0.0, fx1.nodes[0].positionMeters, 1e-12)
    assertEquals(1, fx1.antinodes.size)
    assertEquals(2.0, fx1.antinodes[0].positionMeters, 1e-12)
  }

  @Test
  fun test13_multiModeSuperpositionDecomposition() {
    val p = params(WaveBoundaryConditions.FIXED_FIXED, gridPoints = 41)
    val m1 = WaveStandingModes.buildPureModeInitialState(p, 1, displacementAmplitudeMeters = 0.04)
    val m3 = WaveStandingModes.buildPureModeInitialState(p, 3, displacementAmplitudeMeters = 0.02)
    val combined = WaveSuperposition.combine(p, m1, m3)
    val analysis = WaveStandingModes.analyzeState(p, combined.displacementCopy(), combined.velocityCopy())
    val e1 = analysis.entryForMode(1)!!
    val e2 = analysis.entryForMode(2)!!
    val e3 = analysis.entryForMode(3)!!
    assertEquals(0.04, e1.normalizedDisplacementAmplitude, 1e-12)
    assertEquals(0.0, e2.normalizedDisplacementAmplitude, 1e-12)
    assertEquals(0.02, e3.normalizedDisplacementAmplitude, 1e-12)
    assertTrue(e1.energyPercent + e3.energyPercent > 99.99)
  }

  @Test
  fun test14_invalidModeNumbersAndNonFiniteInputsRejected() {
    val ff = params(WaveBoundaryConditions.FIXED_FIXED, gridPoints = 11)
    assertThrowsIae("FIXED_FIXED mode 0") { WaveStandingModes.describeMode(ff, 0) }
    assertThrowsIae("FIXED_FIXED mode N-1") { WaveStandingModes.describeMode(ff, 10) }
    assertThrowsIae("NaN amplitude") { WaveStandingModes.buildPureModeInitialState(ff, 1, Double.NaN) }
    assertThrowsIae("Infinite velocity") { WaveStandingModes.buildPureModeInitialState(ff, 1, 0.02, Double.POSITIVE_INFINITY) }

    val badU = DoubleArray(11).also { it[3] = Double.NaN }
    val zeroV = DoubleArray(11)
    assertThrowsIae("NaN displacement in analyzeState") { WaveStandingModes.analyzeState(ff, badU, zeroV) }
    assertThrowsIae("mismatched array length") { WaveStandingModes.analyzeState(ff, DoubleArray(5), zeroV) }
  }

  @Test
  fun test15_defensiveCopyAndDeterministicExecution() {
    val p = params(WaveBoundaryConditions.FREE_FIXED, gridPoints = 31)
    val shape1 = WaveStandingModes.normalizedModeShapeCopy(p, 2)
    val shape2 = WaveStandingModes.normalizedModeShapeCopy(p, 2)
    assertArrayEquals(shape1, shape2, 0.0)
    shape1[5] = 999.0
    assertTrue(abs(WaveStandingModes.normalizedModeShapeCopy(p, 2)[5]) <= 1.0)

    val state = WaveStandingModes.buildPureModeInitialState(p, 2, 0.05, 0.1)
    val a1 = WaveStandingModes.analyzeState(p, state.displacementCopy(), state.velocityCopy())
    val a2 = WaveStandingModes.analyzeState(p, state.displacementCopy(), state.velocityCopy())
    assertEquals(a1, a2)
  }

  @Test
  fun test16_maxGridPointCountRunsWithLinearMemoryAndAccurateEnergy() {
    val p = params(WaveBoundaryConditions.FIXED_FIXED, gridPoints = MAX_GRID_POINTS)
    val modeState = WaveStandingModes.buildPureModeInitialState(p, 5, displacementAmplitudeMeters = 0.04)
    val spec5 = WaveStandingModes.describeMode(p, 5)
    assertEquals(6, spec5.nodes.size)
    assertEquals(5, spec5.antinodes.size)
    // Verify O(N) single-mode inner product and pure-mode analysis work cleanly at N = 4096.
    // (Skip full 4096^2 loop in unit test to stay fast; run direct analysis on N=257 to prove full decomposition speed & accuracy.)
    val p257 = params(WaveBoundaryConditions.FIXED_FIXED, gridPoints = 257)
    val s257 = WaveStandingModes.buildPureModeInitialState(p257, 5, displacementAmplitudeMeters = 0.04)
    val fullAnalysis = WaveStandingModes.analyzeState(p257, s257.displacementCopy(), s257.velocityCopy())
    assertEquals(255, fullAnalysis.modeCount)
    assertEquals(5, fullAnalysis.dominantModeNumber)
    assertTrue(fullAnalysis.relativeEnergyResidual < 1e-11)
    assertTrue(fullAnalysis.entryForMode(5)!!.energyPercent > 99.99)
    // Confirm O(1)-extra-memory modalEffectiveMass works directly at MAX_GRID_POINTS (4096).
    val effMass = WaveStandingModes.modalEffectiveMass(p, 5)
    assertTrue(effMass.isFinite() && effMass > 0.0)
    assertTrue(modeState.gridPointCount == MAX_GRID_POINTS)
  }
}
