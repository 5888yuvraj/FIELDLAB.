package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

class Batch37WavePhysicsTest {

  private val eps = 1e-6

  // --- W37 / W56: Nodes and Antinodes ---

  @Test
  fun nodesAntinodes_fixedFixedGeometryZeroDisplacementAndPhaseFlip() {
    val engine = NodesAntinodesEngine(
      NodesAntinodesParameters(
        boundary = StandingBoundaryCondition.FIXED_FIXED,
        lengthMeters = 2.0,
        waveSpeedMps = 4.0,
        orderIndex = 3,
        amplitudeMeters = 0.8,
      ),
    )
    val info = engine.analyze()
    assertEquals(3, info.harmonicNumber)
    assertEquals(4.0 / 3.0, info.wavelengthMeters, eps)
    assertEquals(3.0, info.frequencyHz, eps)
    assertEquals(4, info.nodePositionsMeters.size)
    assertEquals(3, info.antinodePositionsMeters.size)
    assertEquals(info.wavelengthMeters / 2.0, info.nodeToNodeSpacingMeters, eps)
    assertEquals(info.wavelengthMeters / 4.0, info.nodeToAntinodeSpacingMeters, eps)

    // Exact zero displacement at every node for arbitrary time t.
    info.nodePositionsMeters.forEach { nodeX ->
      assertEquals(0.0, engine.displacementAt(nodeX, tSeconds = 0.17), 1e-9)
      assertEquals(0.0, engine.envelopeAt(nodeX), 1e-9)
    }

    // Probe phase flips from 0° in lobe 1 to 180° in adjacent lobe 2.
    engine.updateParameters(engine.parameters.copy(probeFraction = 1.0 / 6.0))
    val lobe1 = engine.evaluateProbe(tSeconds = 0.0)
    assertTrue(lobe1.isAtAntinode)
    assertEquals(0.0, lobe1.lobePhaseDeg, eps)

    engine.updateParameters(engine.parameters.copy(probeFraction = 0.5))
    val lobe2 = engine.evaluateProbe(tSeconds = 0.0)
    assertTrue(lobe2.isAtAntinode)
    assertEquals(180.0, lobe2.lobePhaseDeg, eps)
  }

  @Test
  fun nodesAntinodes_fixedFreeOddHarmonicsAndFreeFreeCounts() {
    val fixedFree = NodesAntinodesEngine(
      NodesAntinodesParameters(
        boundary = StandingBoundaryCondition.FIXED_FREE,
        lengthMeters = 2.0,
        orderIndex = 2,
      ),
    )
    val ffInfo = fixedFree.analyze()
    assertEquals(3, ffInfo.harmonicNumber) // m=2 -> n=2m-1=3
    assertEquals(8.0 / 3.0, ffInfo.wavelengthMeters, eps)
    assertEquals(2, ffInfo.nodePositionsMeters.size)
    assertEquals(2, ffInfo.antinodePositionsMeters.size)
    assertEquals(0.0, ffInfo.nodePositionsMeters.first(), eps)
    assertEquals(2.0, ffInfo.antinodePositionsMeters.last(), eps)

    val freeFree = NodesAntinodesEngine(
      NodesAntinodesParameters(
        boundary = StandingBoundaryCondition.FREE_FREE,
        lengthMeters = 2.0,
        orderIndex = 3,
      ),
    )
    val freeInfo = freeFree.analyze()
    assertEquals(3, freeInfo.harmonicNumber)
    assertEquals(3, freeInfo.nodePositionsMeters.size)
    assertEquals(4, freeInfo.antinodePositionsMeters.size)
    assertEquals(0.0, freeInfo.antinodePositionsMeters.first(), eps)
    assertEquals(2.0, freeInfo.antinodePositionsMeters.last(), eps)
  }

  // --- W38 / W57: Normal Modes ---

  @Test
  fun normalModes_orthogonalityEnergyConservationAndSuperposition() {
    val engine = NormalModesEngine(
      NormalModesParameters(
        boundary = StandingBoundaryCondition.FIXED_FIXED,
        lengthMeters = 2.0,
        waveSpeedMps = 4.0,
        linearDensityKgPerM = 0.05,
        modalAmplitudesMeters = listOf(0.5, 0.3, 0.2, 0.1, 0.0),
      ),
    )
    val t = 0.23
    val summary = engine.summarize(t)

    // Eigenfrequencies f_n = n * f_1 for fixed-fixed string (f_1 = v / 2L = 1 Hz).
    assertEquals(1.0, summary.fundamentalFrequencyHz, eps)
    summary.modes.forEach { mode ->
      assertEquals(mode.orderIndex * 1.0, mode.frequencyHz, eps)
    }

    // Exact orthogonal energy sum: E_total = Σ E_m and K(t) + U(t) = E_total.
    val sumModeEnergies = summary.modes.sumOf { it.totalEnergyJoules }
    assertEquals(sumModeEnergies, summary.totalEnergyJoules, 1e-9)
    assertEquals(summary.totalEnergyJoules, summary.totalKineticJoules + summary.totalPotentialJoules, 1e-9)
    assertEquals(1.0, summary.modes.sumOf { it.energyFraction }, 1e-9)

    // Check analytical E_1 = 0.25 * mu * L * omega_1^2 * c_1^2.
    val omega1 = 2.0 * PI * 1.0
    val expectedE1 = 0.25 * 0.05 * 2.0 * omega1 * omega1 * 0.5 * 0.5
    assertEquals(expectedE1, summary.modes[0].totalEnergyJoules, 1e-9)

    // Superposition matches explicit sum of modal displacements.
    val x = 0.73
    val manualSum = (1..5).sumOf { engine.modeDisplacementAt(it, x, t) }
    assertEquals(manualSum, engine.totalDisplacementAt(x, t), 1e-12)
  }

  // --- W39 / W58: Harmonics ---

  @Test
  fun harmonics_fixedFreeForbidsEvenHarmonicsAndNumbersOvertones() {
    val engine = HarmonicsEngine(
      HarmonicsParameters(
        boundary = StandingBoundaryCondition.FIXED_FREE,
        fundamentalHz = 100.0,
        weights = listOf(1.0, 0.8, 0.5, 0.4, 0.3, 0.2, 0.1, 0.05),
      ),
    )
    val analysis = engine.analyze()

    // Even harmonics must be forbidden and zeroed out.
    listOf(2, 4, 6, 8).forEach { n ->
      val partial = analysis.partials[n - 1]
      assertFalse(partial.isAllowedByBoundary)
      assertEquals(0.0, partial.effectiveWeight, eps)
      assertNull(partial.overtoneIndex)
      assertEquals(0.0, engine.harmonicWaveAt(n, thetaRad = 0.7, phaseOffsetRad = 0.0), eps)
    }

    // Odd harmonics get sequential overtone numbering: H1=0, H3=1, H5=2, H7=3.
    assertEquals(0, analysis.partials[0].overtoneIndex)
    assertEquals(1, analysis.partials[2].overtoneIndex)
    assertEquals(2, analysis.partials[4].overtoneIndex)
    assertEquals(3, analysis.partials[6].overtoneIndex)

    // RMS = sqrt(0.5 * sum(effective^2)).
    val expectedRms = sqrt(0.5 * (1.0 * 1.0 + 0.5 * 0.5 + 0.3 * 0.3 + 0.1 * 0.1))
    assertEquals(expectedRms, analysis.rmsAmplitude, 1e-9)
  }

  @Test
  fun harmonics_pureFundamentalHasZeroThd() {
    val engine = HarmonicsEngine(
      HarmonicsParameters(
        boundary = StandingBoundaryCondition.FIXED_FIXED,
        fundamentalHz = 220.0,
        weights = listOf(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
      ),
    )
    val analysis = engine.analyze()
    assertEquals(0.0, analysis.thdRatio!!, 1e-9)
    assertEquals(1.0, analysis.fundamentalPowerFraction, 1e-9)
    assertEquals(sqrt(0.5), analysis.rmsAmplitude, 1e-9)
    assertEquals(220.0, analysis.spectralCentroidHz, eps)
  }

  // --- W40 / W59: Wave Packets ---

  @Test
  fun wavePackets_uncertaintyRelationAndGvdSpreading() {
    val dispersive = WavePacketsEngine(
      WavePacketsParameters(
        carrierKRadPerM = 6.0,
        spectralWidthK = 0.7,
        phaseVelocityMps = 2.4,
        groupVelocityMps = 1.2,
        gvdBeta2 = 0.15,
      ),
    )
    val m0 = dispersive.metrics(tSeconds = 0.0)
    assertEquals(0.5, m0.initialUncertaintyProduct, 1e-9)
    assertEquals(0.5, m0.currentUncertaintyProduct, 1e-9)
    assertNotNull(m0.dispersionTimeSeconds)

    // At t = t_D, σ_x(t) must equal √2 · σ_x0.
    val mtD = dispersive.metrics(tSeconds = m0.dispersionTimeSeconds!!)
    assertEquals(sqrt(2.0), mtD.spreadRatio, 1e-6)
    assertTrue(mtD.currentSigmaXMeters > m0.initialSigmaXMeters)
    assertTrue(mtD.currentUncertaintyProduct > m0.initialUncertaintyProduct)

    // Non-dispersive packet preserves constant width for all t.
    val nonDispersive = WavePacketsEngine(
      WavePacketsParameters(gvdBeta2 = 0.0, spectralWidthK = 0.7),
    )
    assertNull(nonDispersive.metrics(0.0).dispersionTimeSeconds)
    assertEquals(
      nonDispersive.metrics(0.0).currentSigmaXMeters,
      nonDispersive.metrics(10.0).currentSigmaXMeters,
      1e-9,
    )

    // Peak envelope at center x = 0, t = 0 matches normalized discrete Fourier sample.
    assertEquals(1.0, dispersive.displacementAt(0.0, 0.0), 1e-9)
    assertEquals(1.0, dispersive.fourierSampledWave(0.0, 0.0, componentCount = 61), 1e-6)
  }

  // --- W41 / W60: Group Velocity ---

  @Test
  fun groupVelocity_allFiveDispersionModelsAndSecantConvergence() {
    val nonDisp = GroupVelocityEngine(GroupVelocityParameters(model = DispersionModel.NON_DISPERSIVE, baseSpeedC = 3.0))
    val ndA = nonDisp.analyze()
    assertEquals(3.0, ndA.phaseVelocityMps, eps)
    assertEquals(3.0, ndA.groupVelocityMps, eps)
    assertEquals(DispersionRegime.NON_DISPERSIVE, ndA.regime)

    val water = GroupVelocityEngine(GroupVelocityParameters(model = DispersionModel.DEEP_WATER, wavenumberK = 2.5))
    val wA = water.analyze()
    assertEquals(0.5, wA.ratioVgOverVp, 1e-6)
    assertEquals(DispersionRegime.NORMAL, wA.regime)

    val waveguide = GroupVelocityEngine(GroupVelocityParameters(model = DispersionModel.WAVEGUIDE, baseSpeedC = 2.5, cutoffOmegaC = 3.5))
    val wgA = waveguide.analyze()
    assertEquals(2.5 * 2.5, wgA.vpTimesVg, 1e-6)
    assertEquals(DispersionRegime.NORMAL, wgA.regime)

    val stiff = GroupVelocityEngine(GroupVelocityParameters(model = DispersionModel.STIFF_STRING, stiffnessAlpha = 0.2, wavenumberK = 2.0))
    val stA = stiff.analyze()
    assertTrue(stA.groupVelocityMps > stA.phaseVelocityMps)
    assertEquals(DispersionRegime.ANOMALOUS, stA.regime)

    val back = GroupVelocityEngine(GroupVelocityParameters(model = DispersionModel.BACKWARD_ENVELOPE, wavenumberK = 2.0))
    val bA = back.analyze()
    assertTrue(bA.groupVelocityMps < 0.0 && bA.phaseVelocityMps > 0.0)
    assertEquals(DispersionRegime.BACKWARD, bA.regime)

    // Secant finite difference Δω/Δk converges toward exact dω/dk as Δk -> 0.
    val coarse = GroupVelocityEngine(GroupVelocityParameters(model = DispersionModel.DEEP_WATER, wavenumberK = 2.0, deltaK = 0.5)).analyze()
    val fine = GroupVelocityEngine(GroupVelocityParameters(model = DispersionModel.DEEP_WATER, wavenumberK = 2.0, deltaK = 0.01)).analyze()
    assertTrue(abs(fine.secantGroupVelocityMps - fine.groupVelocityMps) < abs(coarse.secantGroupVelocityMps - coarse.groupVelocityMps))
    assertEquals(fine.groupVelocityMps, fine.secantGroupVelocityMps, 1e-4)
  }
}
