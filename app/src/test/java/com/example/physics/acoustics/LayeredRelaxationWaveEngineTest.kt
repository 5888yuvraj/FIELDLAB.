package com.example.physics.acoustics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Stage 7A verification suite (20 focused pure-JVM tests) for
 * [LayeredRelaxationWaveEngine] and [LayeredRelaxationDuctParameters].
 */
class LayeredRelaxationWaveEngineTest {

  private fun lossless(rho: Double = 1.2, c0: Double = 340.0, label: String = "") =
    AcousticRelaxationMaterial.lossless(rho, c0, referenceRelaxationTimeSeconds = 1e-3, label = label)

  private fun singleRelax(rho: Double, c0: Double, delta: Double, tau: Double, label: String = "") =
    AcousticRelaxationMaterial.singleRelaxation(rho, c0, delta, tau, label = label)

  /**
   * Launches a narrowband causal Gaussian-windowed cosine tone burst inside uniform region
   * [sourceRegionIndex] at carrier frequency [frequencyHz] so time-domain simulations can be
   * compared cleanly against Stage 6W and Stage 6X steady-state frequency-domain predictions.
   */
  private fun toneBurstPulse(
    params: LayeredRelaxationDuctParameters,
    amplitudePa: Double,
    centerMeters: Double,
    sigmaMeters: Double,
    frequencyHz: Double,
    direction: AcousticPropagationDirection,
    sourceRegionIndex: Int,
  ): LayeredRelaxationInitialState {
    val src = params.regions[sourceRegionIndex]
    val mat = src.material
    val sample = AcousticRelaxationAnalysis.evaluate(mat, frequencyHz)
    val kRe = sample.wavenumber.real
    val zMag = sample.characteristicImpedance.magnitude
    val k0 = mat.relaxedBulkModulusPa
    val mNorm = sample.normalizedModulus
    val eAmp = amplitudePa / (k0 * mNorm.magnitude)
    val phiP = mNorm.phaseRad
    val phiZ = sample.characteristicImpedance.phaseRad
    val invTwoSigmaSq = 1.0 / (2.0 * sigmaMeters * sigmaMeters)

    val n = params.cellCount
    val e = DoubleArray(n)
    val m = Array(n) { i ->
      DoubleArray(params.regions[params.regionIndexForCell(i)].material.mechanismCount)
    }

    val omega = 2.0 * PI * frequencyHz
    for (i in src.startCellIndex until src.endCellExclusive) {
      val d = params.cellCenterPositionAt(i) - centerMeters
      val env = exp(-(d * d) * invTwoSigmaSq)
      // Spatial phase for wave traveling in `direction`: cos(kRe * d) -> phase theta = -direction.sign * kRe * d.
      val phase = -direction.sign * kRe * d - phiP
      val eVal = eAmp * env * cos(phase)
      e[i] = eVal
      val row = m[i]
      for (k in row.indices) {
        val delta = mat.strengthAt(k)
        val tau = mat.relaxationTimeAt(k)
        if (delta == 0.0) continue
        val wt = omega * tau
        val hRe = (wt * wt) / (1.0 + wt * wt)
        val hIm = wt / (1.0 + wt * wt)
        // m_k = Re(H_k * e_amp * exp(j*phase))
        row[k] = delta * eAmp * env * (hRe * cos(phase) - hIm * sin(phase))
      }
    }

    val u = DoubleArray(n + 1)
    for (j in src.startCellIndex..src.endCellExclusive) {
      val d = params.facePositionAt(j) - centerMeters
      val env = exp(-(d * d) * invTwoSigmaSq)
      val phase = -direction.sign * kRe * d - phiZ
      u[j] = (direction.sign * amplitudePa / zMag) * env * cos(phase)
    }
    return LayeredRelaxationInitialState(params, e, u, m)
  }

  // --- Test 1: Uniform lossless reproduces Stage 6R and Stage 6Z ---

  @Test
  fun uniformLosslessLayered_reproducesStage6rAndStage6z() {
    val mat = lossless(1.2, 340.0, "Air")
    val layeredParams = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(mat, 1.0, "Left"),
      interiorLayers = emptyList(),
      rightReference = LayeredRelaxationReferenceBuffer(mat, 1.0, "Right"),
      crossSectionAreaM2 = 0.02,
      leftBufferCellCount = 50,
      interiorLayerCellCounts = emptyList(),
      rightBufferCellCount = 50,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
    )
    assertTrue(layeredParams.isUniformGrid)
    assertTrue(layeredParams.isLossless)

    val s6zParams = RelaxationAcousticDuctParameters(2.0, 0.02, 100, mat, AcousticBoundaryConditions.RIGID_RIGID)
    val s6zInit = RelaxationAcousticInitialState.gaussianPressurePulse(
      s6zParams, 200.0, 0.5, 0.10, AcousticPropagationDirection.RIGHT,
    )
    val s6rParams = s6zParams.toRelaxedLosslessDuct()
    val s6rInit = AcousticInitialState.gaussianPressurePulse(
      s6rParams, 200.0, 0.5, 0.10, AcousticPropagationDirection.RIGHT,
    )

    val layeredInit = LayeredRelaxationInitialState.fromUniformStage6zState(layeredParams, s6zInit)
    val engine7a = LayeredRelaxationWaveEngine(layeredParams, layeredInit)
    val engine6z = RelaxationAcousticWaveEngine(s6zParams, s6zInit)
    val engine6r = AcousticWaveEngine(s6rParams, s6rInit)

    val dt = 0.5 * layeredParams.minDxMeters / layeredParams.maxUnrelaxedSoundSpeedMPerS
    repeat(80) {
      assertTrue(engine7a.step(dt))
      assertTrue(engine6z.step(dt))
      assertTrue(engine6r.step(dt))
    }

    assertArrayEquals(engine6z.pressureCopy(), engine7a.pressureCopy(), 1e-10)
    assertArrayEquals(engine6z.velocityCopy(), engine7a.velocityCopy(), 1e-12)
    assertArrayEquals(engine6r.pressureCopy(), engine7a.pressureCopy(), 1e-10)
    assertArrayEquals(engine6r.velocityCopy(), engine7a.velocityCopy(), 1e-12)
    assertEquals(0.0, engine7a.cumulativeRelaxationDissipation, 0.0)
    assertEquals(0.0, engine7a.cumulativeBoundaryEnergyOutflow, 0.0)
  }

  // --- Test 2: Uniform relaxing reproduces Stage 6Z homogeneous engine ---

  @Test
  fun uniformRelaxingLayered_reproducesStage6zHomogeneousEngine() {
    val mat = AcousticRelaxationMaterial(
      densityKgPerM3 = 1.25,
      relaxedSoundSpeedMPerS = 330.0,
      mechanisms = listOf(
        AcousticRelaxationMechanism(0.25, 3e-4),
        AcousticRelaxationMechanism(0.15, 1.5e-3),
      ),
      label = "RelaxingGas",
    )
    val layeredParams = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(mat, 0.8),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(mat, 0.4)),
      rightReference = LayeredRelaxationReferenceBuffer(mat, 0.8),
      crossSectionAreaM2 = 0.015,
      leftBufferCellCount = 40,
      interiorLayerCellCounts = listOf(20),
      rightBufferCellCount = 40,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    val s6zParams = RelaxationAcousticDuctParameters(
      lengthMeters = 2.0,
      crossSectionAreaM2 = 0.015,
      cellCount = 100,
      material = mat,
      boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
      relaxationBoundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    val s6zInit = RelaxationAcousticInitialState.gaussianPressurePulse(
      s6zParams, 150.0, 0.45, 0.08, AcousticPropagationDirection.RIGHT, useUnrelaxedImpedance = true,
    )
    val layeredInit = LayeredRelaxationInitialState.fromUniformStage6zState(layeredParams, s6zInit)
    val engine7a = LayeredRelaxationWaveEngine(layeredParams, layeredInit)
    val engine6z = RelaxationAcousticWaveEngine(s6zParams, s6zInit)

    val dt = 0.45 * layeredParams.minDxMeters / layeredParams.maxUnrelaxedSoundSpeedMPerS
    repeat(100) {
      assertTrue(engine7a.step(dt))
      assertTrue(engine6z.step(dt))
    }

    assertArrayEquals(engine6z.pressureCopy(), engine7a.pressureCopy(), 1e-10)
    assertArrayEquals(engine6z.velocityCopy(), engine7a.velocityCopy(), 1e-12)
    assertArrayEquals(engine6z.strainCopy(), engine7a.strainCopy(), 1e-12)
    for (i in 0 until layeredParams.cellCount) {
      assertEquals(engine6z.memoryAt(0, i), engine7a.memoryAt(i, 0), 1e-12)
      assertEquals(engine6z.memoryAt(1, i), engine7a.memoryAt(i, 1), 1e-12)
    }
    assertEquals(engine6z.cumulativeRelaxationDissipation, engine7a.cumulativeRelaxationDissipation, 1e-12)
    assertEquals(engine6z.cumulativeBoundaryEnergyOutflow, engine7a.cumulativeBoundaryEnergyOutflow, 1e-12)
  }

  // --- Test 3: Single interface produces expected Fresnel reflection and transmission ---

  @Test
  fun singleMaterialInterface_producesExpectedReflectionAndTransmission() {
    val left = lossless(rho = 1.2, c0 = 340.0, label = "Left")     // Z1 = 408
    val right = lossless(rho = 3.6, c0 = 340.0, label = "Right")   // Z2 = 1224 (3x Z1)
    val z1 = left.relaxedCharacteristicImpedance
    val z2 = right.relaxedCharacteristicImpedance
    val expectedR = (z2 - z1) / (z2 + z1)       // +0.5
    val expectedT = (2.0 * z2) / (z2 + z1)      // +1.5
    val expectedRE = expectedR * expectedR       // 0.25
    val expectedTE = (z1 / z2) * expectedT * expectedT // 0.75

    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(left, 2.0),
      interiorLayers = emptyList(),
      rightReference = LayeredRelaxationReferenceBuffer(right, 2.0),
      crossSectionAreaM2 = 0.01,
      leftBufferCellCount = 200,
      interiorLayerCellCounts = emptyList(),
      rightBufferCellCount = 200,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      params, amplitudePa = 100.0, centerMeters = 1.1, widthMeters = 0.10,
    )
    val engine = LayeredRelaxationWaveEngine(params, init)
    val dt = 0.45 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
    val stepsToSplit = (1.8 / (340.0 * dt)).toInt()

    repeat(stepsToSplit) { assertTrue(engine.step(dt)) }
    val p = engine.pressureCopy()
    val iface = params.interfaces[0].faceIndex
    val reflectedPeak = (0 until iface).maxOf { p[it] }
    val transmittedPeak = (iface until params.cellCount).maxOf { p[it] }
    assertEquals(100.0 * expectedR, reflectedPeak, 1.5)
    assertEquals(100.0 * expectedT, transmittedPeak, 2.0)

    // Continue until both pulses radiate out independently through left and right boundaries.
    val totalSteps = (4.5 / (340.0 * dt)).toInt()
    repeat(totalSteps - stepsToSplit) { assertTrue(engine.step(dt)) }
    val energy = engine.energy()
    assertEquals(expectedRE, energy.leftBoundaryEnergyOutflow / energy.initialTotalEnergy, 0.01)
    assertEquals(expectedTE, energy.rightBoundaryEnergyOutflow / energy.initialTotalEnergy, 0.01)
    assertEquals(0.0, energy.cumulativeRelaxationDissipation, 0.0)
  }

  // --- Test 4: Pressure and velocity continuity at interfaces ---

  @Test
  fun interfaceContinuity_pressureAndVelocityAtSharedFace() {
    val left = lossless(rho = 1.2, c0 = 340.0)
    val right = lossless(rho = 4.8, c0 = 510.0)

    fun interfacePressureGap(cellsPerSide: Int): Pair<Double, Double> {
      val params = LayeredRelaxationDuctParameters(
        leftReference = LayeredRelaxationReferenceBuffer(left, 1.5),
        interiorLayers = emptyList(),
        rightReference = LayeredRelaxationReferenceBuffer(right, 1.5),
        crossSectionAreaM2 = 0.01,
        leftBufferCellCount = cellsPerSide,
        interiorLayerCellCounts = emptyList(),
        rightBufferCellCount = cellsPerSide,
        boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      )
      val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
        params, amplitudePa = 100.0, centerMeters = 0.9, widthMeters = 0.10,
      )
      val engine = LayeredRelaxationWaveEngine(params, init)
      val iface = params.interfaces[0].faceIndex
      val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
      val steps = (0.75 / (340.0 * dt)).toInt()
      var maxRelJump = 0.0
      var peakSharedU = 0.0
      repeat(steps) {
        assertTrue(engine.step(dt))
        val pL = engine.pressureAt(iface - 1)
        val pR = engine.pressureAt(iface)
        val jump = abs(pL - pR) / 100.0
        maxRelJump = max(maxRelJump, jump)
        peakSharedU = max(peakSharedU, abs(engine.velocityAt(iface)))
      }
      return maxRelJump to peakSharedU
    }

    val (jumpCoarse, uCoarse) = interfacePressureGap(80)
    val (jumpFine, uFine) = interfacePressureGap(320)
    assertTrue("Expected non-trivial shared interface velocity", uCoarse > 0.05 && uFine > 0.05)
    assertTrue("Expected pressure jump across interface to shrink strongly under refinement: coarse=$jumpCoarse, fine=$jumpFine",
      jumpFine < jumpCoarse * 0.4,
    )
    assertTrue("Expected fine-grid interface pressure continuity < 3%, got $jumpFine", jumpFine < 0.03)
  }

  // --- Test 5: Reflection polarity and amplitude for impedance contrasts ---

  @Test
  fun reflectionPolarityAndAmplitude_forImpedanceContrasts() {
    val base = lossless(rho = 1.2, c0 = 340.0)
    val stiffer = lossless(rho = 3.6, c0 = 340.0)    // r = +0.5
    val softer = lossless(rho = 0.4, c0 = 340.0)     // r = -0.5
    val matched = lossless(rho = 1.2, c0 = 340.0)    // r = 0.0

    fun reflectedExtremum(rightMat: AcousticRelaxationMaterial): Pair<Double, Double> {
      val params = LayeredRelaxationDuctParameters(
        leftReference = LayeredRelaxationReferenceBuffer(base, 2.0),
        interiorLayers = emptyList(),
        rightReference = LayeredRelaxationReferenceBuffer(rightMat, 2.0),
        crossSectionAreaM2 = 0.01,
        leftBufferCellCount = 160,
        interiorLayerCellCounts = emptyList(),
        rightBufferCellCount = 160,
        boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      )
      val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
        params, amplitudePa = 100.0, centerMeters = 1.2, widthMeters = 0.10,
      )
      val engine = LayeredRelaxationWaveEngine(params, init)
      val dt = 0.45 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
      repeat((1.5 / (340.0 * dt)).toInt()) { assertTrue(engine.step(dt)) }
      val iface = params.interfaces[0].faceIndex
      val p = engine.pressureCopy()
      val minP = (0 until iface).minOf { p[it] }
      val maxP = (0 until iface).maxOf { p[it] }
      return minP to maxP
    }

    val (_, stiffMax) = reflectedExtremum(stiffer)
    val (softMin, _) = reflectedExtremum(softer)
    val (matchMin, matchMax) = reflectedExtremum(matched)

    assertEquals(50.0, stiffMax, 2.0)
    assertEquals(-50.0, softMin, 2.0)
    assertTrue("Matched interface must have negligible reflection, got min=$matchMin max=$matchMax",
      max(abs(matchMin), abs(matchMax)) < 1.0,
    )
  }

  // --- Test 6: Incidence from both directions ---

  @Test
  fun incidenceFromBothDirections_matchesAnalyticalSymmetry() {
    val matA = lossless(rho = 1.2, c0 = 340.0)
    val matB = lossless(rho = 2.4, c0 = 510.0)
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(matA, 2.0),
      interiorLayers = emptyList(),
      rightReference = LayeredRelaxationReferenceBuffer(matB, 2.0),
      crossSectionAreaM2 = 0.01,
      leftBufferCellCount = 160,
      interiorLayerCellCounts = emptyList(),
      rightBufferCellCount = 160,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )

    val lrInit = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      params, amplitudePa = 100.0, centerMeters = 1.1, widthMeters = 0.10, sourceRegionIndex = 0,
    )
    val rlInit = LayeredRelaxationInitialState.leftTravelingGaussianPulse(
      params, amplitudePa = 100.0, centerMeters = 2.9, widthMeters = 0.10, sourceRegionIndex = 1,
    )
    val engLR = LayeredRelaxationWaveEngine(params, lrInit)
    val engRL = LayeredRelaxationWaveEngine(params, rlInit)
    val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
    val steps = (5.0 / (340.0 * dt)).toInt()
    repeat(steps) {
      assertTrue(engLR.step(dt))
      assertTrue(engRL.step(dt))
    }

    val eLR = engLR.energy()
    val eRL = engRL.energy()
    val rE_LR = eLR.leftBoundaryEnergyOutflow / eLR.initialTotalEnergy
    val tE_LR = eLR.rightBoundaryEnergyOutflow / eLR.initialTotalEnergy
    val rE_RL = eRL.rightBoundaryEnergyOutflow / eRL.initialTotalEnergy
    val tE_RL = eRL.leftBoundaryEnergyOutflow / eRL.initialTotalEnergy

    assertEquals(rE_LR, rE_RL, 0.015)
    assertEquals(tE_LR, tE_RL, 0.015)
  }

  // --- Test 7: 2-, 3-, 4-, and 5-layer coherent propagation with exact interior thicknesses ---

  @Test
  fun twoThreeFourAndFiveLayerCoherentPropagation_preservesExactThicknesses() {
    val air = lossless(1.2, 340.0, "Air")
    val foam = singleRelax(2.5, 280.0, 0.3, 4e-4, "Foam")
    val rubber = singleRelax(4.0, 420.0, 0.5, 2e-4, "Rubber")
    val cork = singleRelax(3.0, 360.0, 0.2, 8e-4, "Cork")

    val configs = listOf(
      emptyList(),
      listOf(LayeredRelaxationInteriorLayer(foam, 0.173, "Foam")),
      listOf(
        LayeredRelaxationInteriorLayer(foam, 0.173, "Foam"),
        LayeredRelaxationInteriorLayer(rubber, 0.219, "Rubber"),
      ),
      listOf(
        LayeredRelaxationInteriorLayer(foam, 0.173, "Foam"),
        LayeredRelaxationInteriorLayer(rubber, 0.219, "Rubber"),
        LayeredRelaxationInteriorLayer(cork, 0.137, "Cork"),
      ),
    )

    for (interiors in configs) {
      val params = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
        leftReference = LayeredRelaxationReferenceBuffer(air, 1.0, "LeftAir"),
        interiorLayers = interiors,
        rightReference = LayeredRelaxationReferenceBuffer(air, 1.0, "RightAir"),
        crossSectionAreaM2 = 0.01,
        targetDxMeters = 0.02,
        minCellsPerRegion = 4,
      )
      assertEquals(interiors.size + 2, params.regionCount)
      assertEquals(interiors.size + 1, params.interfaces.size)
      // Verify every interior layer preserves its exact physical thickness with zero rounding.
      for (k in interiors.indices) {
        assertEquals(interiors[k].thicknessMeters, params.regions[k + 1].lengthMeters, 0.0)
        assertFalse(params.regions[k + 1].isReferenceBuffer)
      }
      assertTrue(params.regions.first().isReferenceBuffer)
      assertTrue(params.regions.last().isReferenceBuffer)

      val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
        params, amplitudePa = 100.0, centerMeters = 0.5, widthMeters = 0.08,
      )
      val engine = LayeredRelaxationWaveEngine(params, init)
      val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
      repeat((3.5 / (340.0 * dt)).toInt()) { assertTrue(engine.step(dt)) }
      val e = engine.energy()
      assertTrue(e.isFinite())
      assertTrue(e.rightBoundaryEnergyOutflow > 0.0)
      assertTrue("Energy balance residual too large for ${params.regionCount} regions: ${e.relativeEnergyBalanceResidual}",
        abs(e.relativeEnergyBalanceResidual) < 3e-2,
      )
      if (interiors.isNotEmpty()) {
        assertTrue(e.cumulativeRelaxationDissipation > 0.0)
        assertTrue(e.leftBoundaryEnergyOutflow > 0.0)
      }
    }
  }

  // --- Test 8: Multilayer interference vs Stage 6X frequency-domain ---

  @Test
  fun multilayerInterference_matchesStage6xFrequencyDomain() {
    val air = lossless(1.2, 340.0, "Air")
    val core = singleRelax(rho = 3.0, c0 = 340.0, delta = 0.35, tau = 1.5e-4, label = "RelaxCore")
    val freqHz = 800.0
    val coreThickness = 0.14

    val params = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
      leftReference = LayeredRelaxationReferenceBuffer(air, 3.0, "LeftAir"),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(core, coreThickness, "RelaxCore")),
      rightReference = LayeredRelaxationReferenceBuffer(air, 3.0, "RightAir"),
      crossSectionAreaM2 = 0.01,
      targetDxMeters = 0.01,
      minCellsPerRegion = 10,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    // Exact Stage 6X frequency-domain prediction.
    val fdConfig = params.toDispersiveLayeredConfiguration("TD-vs-FD")
    val fdSample = DispersiveLayeredAcousticAnalysis.evaluate(fdConfig, freqHz, AcousticIncidenceDirection.FROM_LEFT)

    val init = toneBurstPulse(
      params = params,
      amplitudePa = 100.0,
      centerMeters = 1.5,
      sigmaMeters = 0.42, // Narrow bandwidth centered at 800 Hz (λ = 0.425 m).
      frequencyHz = freqHz,
      direction = AcousticPropagationDirection.RIGHT,
      sourceRegionIndex = 0,
    )
    val engine = LayeredRelaxationWaveEngine(params, init)
    val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
    val steps = (6.5 / (340.0 * dt)).toInt()
    repeat(steps) { assertTrue(engine.step(dt)) }

    val e = engine.energy()
    val rTd = e.leftBoundaryEnergyOutflow / e.initialTotalEnergy
    val tTd = e.rightBoundaryEnergyOutflow / e.initialTotalEnergy
    val aTd = e.cumulativeRelaxationDissipation / e.initialTotalEnergy

    println("7A vs 6X (800 Hz): R_td=$rTd vs R_fd=${fdSample.energyReflection}, T_td=$tTd vs T_fd=${fdSample.energyTransmission}, A_td=$aTd vs A_fd=${fdSample.energyAbsorption}")
    assertEquals(fdSample.energyReflection, rTd, 0.04)
    assertEquals(fdSample.energyTransmission, tTd, 0.04)
    assertEquals(fdSample.energyAbsorption, aTd, 0.04)
    assertTrue("Time-domain energy balance must close tightly", abs(e.relativeEnergyBalanceResidual) < 1.5e-2)
  }

  // --- Test 9: Zero-relaxation limit reproduces Stage 6T lossless layered engine ---

  @Test
  fun zeroRelaxationLimits_reproduceStage6tLosslessLayeredEngine() {
    val l1 = lossless(1.2, 340.0, "Air")
    val l2 = lossless(2.8, 450.0, "Mid")
    val l3 = lossless(1.6, 300.0, "Exit")

    val params7a = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(l1, 1.0, "Air"),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(l2, 0.5, "Mid")),
      rightReference = LayeredRelaxationReferenceBuffer(l3, 1.0, "Exit"),
      crossSectionAreaM2 = 0.02,
      leftBufferCellCount = 40,
      interiorLayerCellCounts = listOf(20),
      rightBufferCellCount = 40,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_OPEN,
    )
    val params6t = LayeredAcousticDuctParameters(
      lengthMeters = 2.5,
      crossSectionAreaM2 = 0.02,
      cellCount = 100,
      layers = listOf(
        AcousticLayer(40, 1.2, 340.0, "Air"),
        AcousticLayer(20, 2.8, 450.0, "Mid"),
        AcousticLayer(40, 1.6, 300.0, "Exit"),
      ),
      boundaryConditions = AcousticBoundaryConditions.RIGID_OPEN,
    )

    val init6t = LayeredAcousticInitialState.gaussianPressurePulse(
      params6t, 120.0, 0.5, 0.09, AcousticPropagationDirection.RIGHT, sourceLayerIndex = 0,
    )
    // Copy exact (p/K0, u) initial arrays from Stage 6T so tail truncation cannot obscure machine-precision parity.
    val init7a = LayeredRelaxationInitialState(
      parameters = params7a,
      strain = DoubleArray(params7a.cellCount) { i -> init6t.pressureAt(i) / params6t.cellBulkModulusAt(i) },
      velocity = init6t.velocityCopy(),
      memoryByCell = Array(params7a.cellCount) { DoubleArray(1) },
    )

    val eng6t = LayeredAcousticWaveEngine(params6t, init6t)
    val eng7a = LayeredRelaxationWaveEngine(params7a, init7a)
    val dt = 0.45 * params7a.minDxMeters / params7a.maxUnrelaxedSoundSpeedMPerS
    repeat(140) {
      assertTrue(eng6t.step(dt))
      assertTrue(eng7a.step(dt))
    }

    assertArrayEquals(eng6t.pressureCopy(), eng7a.pressureCopy(), 1e-10)
    assertArrayEquals(eng6t.velocityCopy(), eng7a.velocityCopy(), 1e-12)
    assertEquals(0.0, eng7a.cumulativeRelaxationDissipation, 0.0)
    assertEquals(0.0, eng7a.cumulativeBoundaryEnergyOutflow, 0.0)
  }

  // --- Test 10: Per-layer attenuation & dispersion agree with Stage 6W ---

  @Test
  fun perLayerAttenuationAndDispersion_agreeWithStage6wPredictions() {
    val freqHz = 1000.0
    val mat = singleRelax(rho = 1.2, c0 = 340.0, delta = 0.25, tau = 1.5e-4, label = "Relax")
    val ref6w = AcousticRelaxationAnalysis.evaluate(mat, freqHz)

    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(mat, 3.0),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(mat, 2.0)),
      rightReference = LayeredRelaxationReferenceBuffer(mat, 3.0),
      crossSectionAreaM2 = 0.01,
      leftBufferCellCount = 300,
      interiorLayerCellCounts = listOf(200),
      rightBufferCellCount = 300,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    val init = toneBurstPulse(
      params = params,
      amplitudePa = 100.0,
      centerMeters = 2.0,
      sigmaMeters = 0.38,
      frequencyHz = freqHz,
      direction = AcousticPropagationDirection.RIGHT,
      sourceRegionIndex = 0,
    )
    val engine = LayeredRelaxationWaveEngine(params, init)
    val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS

    // Measure exact single-frequency attenuation and phase velocity using the complex DFT at f0
    // between two interior probes strictly downstream of the initial ±3σ pulse (2.0 ± 1.14 m)
    // and separated by Δx = 0.30 m < λ ≈ 0.361 m so phase difference is unwrapped directly.
    val pIdx1 = 360 // x = 3.605 m
    val pIdx2 = 390 // x = 3.905 m
    val xDist = params.cellCenterPositionAt(pIdx2) - params.cellCenterPositionAt(pIdx1)
    val omega = 2.0 * PI * freqHz
    var re1 = 0.0; var im1 = 0.0
    var re2 = 0.0; var im2 = 0.0
    val totalSteps = (4.8 / (340.0 * dt)).toInt()
    repeat(totalSteps) {
      assertTrue(engine.step(dt))
      val t = engine.simulationTime
      val cosWt = cos(omega * t)
      val sinWt = sin(omega * t)
      val v1 = engine.pressureAt(pIdx1)
      val v2 = engine.pressureAt(pIdx2)
      re1 += v1 * cosWt
      im1 -= v1 * sinWt
      re2 += v2 * cosWt
      im2 -= v2 * sinWt
    }

    val mag1 = sqrt(re1 * re1 + im1 * im1)
    val mag2 = sqrt(re2 * re2 + im2 * im2)
    val measuredAlpha = ln(mag1 / mag2) / xDist
    // Under e^{+jwt} convention, P(x2)/P(x1) = exp(-j * Re(k*) * xDist), so phase(P1) - phase(P2) = +Re(k*) * xDist.
    val phase1 = kotlin.math.atan2(im1, re1)
    val phase2 = kotlin.math.atan2(im2, re2)
    var dPhi = phase1 - phase2
    while (dPhi < 0.0) dPhi += 2.0 * PI
    while (dPhi >= 2.0 * PI) dPhi -= 2.0 * PI
    val measuredSpeed = (omega * xDist) / dPhi

    println("7A vs 6W DFT (1 kHz): alpha_td=$measuredAlpha vs alpha_6w=${ref6w.attenuationNpPerM}, c_p_td=$measuredSpeed vs c_p_6w=${ref6w.phaseVelocityMPerS}")
    assertEquals(ref6w.attenuationNpPerM, measuredAlpha, 0.05 * ref6w.attenuationNpPerM)
    assertTrue(
      "Measured phase velocity ($measuredSpeed m/s) must lie strictly between c0 (340) and c_inf (${mat.unrelaxedSoundSpeedMPerS})",
      measuredSpeed > 340.0 && measuredSpeed < mat.unrelaxedSoundSpeedMPerS,
    )
    assertEquals(ref6w.phaseVelocityMPerS, measuredSpeed, 0.02 * ref6w.phaseVelocityMPerS)
  }

  // --- Test 11: Different mechanisms and relaxation times independently across layers ---

  @Test
  fun differentMechanismsAndRelaxationTimes_workIndependentlyAcrossLayers() {
    val m0 = lossless(1.2, 340.0, "LosslessLeft") // 1 zero-strength mechanism
    val m1 = AcousticRelaxationMaterial(
      1.8, 320.0,
      listOf(AcousticRelaxationMechanism(0.2, 1e-4), AcousticRelaxationMechanism(0.15, 6e-4)),
      "TwoMech",
    )
    val m2 = AcousticRelaxationMaterial(
      2.4, 360.0,
      listOf(
        AcousticRelaxationMechanism(0.1, 8e-5),
        AcousticRelaxationMechanism(0.2, 3e-4),
        AcousticRelaxationMechanism(0.1, 2e-3),
      ),
      "ThreeMech",
    )
    val m3 = singleRelax(1.2, 340.0, 0.0, 1e-3, "LosslessRight") // 1 zero-strength mechanism

    val params = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
      leftReference = LayeredRelaxationReferenceBuffer(m0, 1.0),
      interiorLayers = listOf(
        LayeredRelaxationInteriorLayer(m1, 0.4),
        LayeredRelaxationInteriorLayer(m2, 0.4),
      ),
      rightReference = LayeredRelaxationReferenceBuffer(m3, 1.0),
      crossSectionAreaM2 = 0.01,
      targetDxMeters = 0.02,
    )
    val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      params, amplitudePa = 150.0, centerMeters = 0.5, widthMeters = 0.08,
    )
    val engine = LayeredRelaxationWaveEngine(params, init)
    val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
    repeat((2.8 / (340.0 * dt)).toInt()) { assertTrue(engine.step(dt)) }

    val dRates = engine.dissipationRateDensityCopy()
    // Lossless outer regions must carry strictly zero memory and zero dissipation rate.
    for (i in params.regions[0].startCellIndex until params.regions[0].endCellExclusive) {
      assertEquals(0.0, engine.memoryAt(i, 0), 0.0)
      assertEquals(0.0, dRates[i], 0.0)
    }
    for (i in params.regions[3].startCellIndex until params.regions[3].endCellExclusive) {
      assertEquals(0.0, engine.memoryAt(i, 0), 0.0)
      assertEquals(0.0, dRates[i], 0.0)
    }
    // Relaxing interior layers must have nonzero independent memory variables.
    val r1MaxM0 = (params.regions[1].startCellIndex until params.regions[1].endCellExclusive).maxOf { abs(engine.memoryAt(it, 0)) }
    val r1MaxM1 = (params.regions[1].startCellIndex until params.regions[1].endCellExclusive).maxOf { abs(engine.memoryAt(it, 1)) }
    val r2MaxM2 = (params.regions[2].startCellIndex until params.regions[2].endCellExclusive).maxOf { abs(engine.memoryAt(it, 2)) }
    assertTrue(r1MaxM0 > 0.0 && r1MaxM1 > 0.0 && r2MaxM2 > 0.0)
  }

  // --- Test 12: Positive physical relaxation dissipation ---

  @Test
  fun positivePhysicalRelaxationDissipation_localizedAndMonotonic() {
    val air = lossless(1.2, 340.0)
    val absorber = singleRelax(2.0, 340.0, delta = 0.5, tau = 3e-4)
    val params = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
      leftReference = LayeredRelaxationReferenceBuffer(air, 1.0),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(absorber, 0.5)),
      rightReference = LayeredRelaxationReferenceBuffer(air, 1.0),
      crossSectionAreaM2 = 0.02,
      targetDxMeters = 0.02,
    )
    val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      params, amplitudePa = 200.0, centerMeters = 0.5, widthMeters = 0.09,
    )
    val engine = LayeredRelaxationWaveEngine(params, init)
    val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
    var prevQ = 0.0
    repeat(160) {
      assertTrue(engine.step(dt))
      val q = engine.cumulativeRelaxationDissipation
      assertTrue("Relaxation dissipation decreased: $q < $prevQ", q >= prevQ)
      prevQ = q
    }
    assertTrue("Expected significant positive dissipation", prevQ > 0.05 * engine.initialTotalEnergy)
    val rates = engine.dissipationRateDensityCopy()
    assertTrue(rates.all { it >= 0.0 && it.isFinite() })
  }

  // --- Test 13: Independent left and right boundary energy outflows ---

  @Test
  fun independentBoundaryEnergyAccounting_leftAndRightOutflowsSeparated() {
    val matL = lossless(1.2, 340.0)
    val matR = lossless(4.8, 340.0) // Z2 = 4 * Z1 -> R_E = (3/5)^2 = 0.36, T_E = 0.64
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(matL, 1.8),
      interiorLayers = emptyList(),
      rightReference = LayeredRelaxationReferenceBuffer(matR, 1.8),
      crossSectionAreaM2 = 0.01,
      leftBufferCellCount = 180,
      interiorLayerCellCounts = emptyList(),
      rightBufferCellCount = 180,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      params, amplitudePa = 100.0, centerMeters = 0.9, widthMeters = 0.09,
    )
    val engine = LayeredRelaxationWaveEngine(params, init)
    val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
    repeat((4.2 / (340.0 * dt)).toInt()) { assertTrue(engine.step(dt)) }

    val e = engine.energy()
    assertEquals(e.leftBoundaryEnergyOutflow + e.rightBoundaryEnergyOutflow, e.cumulativeBoundaryEnergyOutflow, 1e-15)
    assertEquals(0.36, e.leftBoundaryEnergyOutflow / e.initialTotalEnergy, 0.015)
    assertEquals(0.64, e.rightBoundaryEnergyOutflow / e.initialTotalEnergy, 0.015)
    assertEquals(0.0, e.cumulativeRelaxationDissipation, 0.0)
  }

  // --- Test 14: Energy-balance convergence under timestep and spatial refinement ---

  @Test
  fun energyBalanceConvergence_underTimestepAndSpatialRefinement() {
    val air = lossless(1.2, 340.0)
    val core = singleRelax(2.4, 380.0, delta = 0.4, tau = 3e-4)

    fun runWith(targetDx: Double, dtScale: Double): Double {
      val params = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
        leftReference = LayeredRelaxationReferenceBuffer(air, 0.9),
        interiorLayers = listOf(LayeredRelaxationInteriorLayer(core, 0.37)), // Non-integer thickness ratio!
        rightReference = LayeredRelaxationReferenceBuffer(air, 0.9),
        crossSectionAreaM2 = 0.01,
        targetDxMeters = targetDx,
        boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
      )
      val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
        params, amplitudePa = 120.0, centerMeters = 0.45, widthMeters = 0.08,
      )
      val engine = LayeredRelaxationWaveEngine(params, init)
      val dt = dtScale * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
      val tEnd = 0.004
      val steps = (tEnd / dt).toInt()
      repeat(steps) { assertTrue(engine.step(dt)) }
      return abs(engine.energy().relativeEnergyBalanceResidual)
    }

    val rCoarseDt = runWith(0.02, 0.8)
    val rMidDt = runWith(0.02, 0.4)
    val rFineDt = runWith(0.02, 0.1)
    println("7A energy residual vs dtScale: 0.8->$rCoarseDt, 0.4->$rMidDt, 0.1->$rFineDt")
    assertTrue("Expected energy residual to shrink with smaller dt: $rCoarseDt -> $rMidDt -> $rFineDt",
      rMidDt < rCoarseDt && rFineDt < rMidDt,
    )
    assertTrue("Expected tight energy closure < 1e-4 at dtScale=0.1, got $rFineDt", rFineDt < 1e-4)

    val rFineSpace = runWith(0.01, 0.2)
    assertTrue("Expected tight energy closure on refined piecewise-uniform mesh, got $rFineSpace", rFineSpace < 1e-3)
  }

  // --- Test 15: All 9 boundary configurations behave correctly ---

  @Test
  fun allBoundaryConfigurations_behaveCorrectly() {
    val left = lossless(1.2, 340.0)
    val right = singleRelax(2.0, 340.0, 0.2, 4e-4)
    val allBcs = listOf(
      RelaxationAcousticBoundaryConditions.RIGID_RIGID,
      RelaxationAcousticBoundaryConditions.OPEN_OPEN,
      RelaxationAcousticBoundaryConditions.RIGID_OPEN,
      RelaxationAcousticBoundaryConditions.OPEN_RIGID,
      RelaxationAcousticBoundaryConditions.RIGID_RADIATING,
      RelaxationAcousticBoundaryConditions.RADIATING_RIGID,
      RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      RelaxationAcousticBoundaryConditions.OPEN_RADIATING,
      RelaxationAcousticBoundaryConditions.RADIATING_OPEN,
    )

    for (bc in allBcs) {
      val params = LayeredRelaxationDuctParameters(
        leftReference = LayeredRelaxationReferenceBuffer(left, 1.0),
        interiorLayers = emptyList(),
        rightReference = LayeredRelaxationReferenceBuffer(right, 1.0),
        crossSectionAreaM2 = 0.01,
        leftBufferCellCount = 50,
        interiorLayerCellCounts = emptyList(),
        rightBufferCellCount = 50,
        boundaryConditions = bc,
      )
      val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
        params, amplitudePa = 100.0, centerMeters = 0.5, widthMeters = 0.08,
      )
      val engine = LayeredRelaxationWaveEngine(params, init)
      val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
      val intensity = DoubleArray(params.faceCount)
      repeat(140) {
        assertTrue(engine.step(dt))
        engine.copyIntensityInto(intensity)
        assertTrue(intensity[0] <= 0.0)
        assertTrue(intensity[params.cellCount] >= 0.0)
        if (bc.left == RelaxationEndCondition.RIGID_CLOSED) {
          assertEquals(0.0, engine.velocityAt(0), 0.0)
        }
        if (bc.right == RelaxationEndCondition.RIGID_CLOSED) {
          assertEquals(0.0, engine.velocityAt(params.cellCount), 0.0)
        }
      }
      val e = engine.energy()
      assertTrue(e.isFinite())
      if (bc.left != RelaxationEndCondition.RADIATING_CHARACTERISTIC) {
        assertEquals(0.0, e.leftBoundaryEnergyOutflow, 0.0)
      }
      if (bc.right != RelaxationEndCondition.RADIATING_CHARACTERISTIC) {
        assertEquals(0.0, e.rightBoundaryEnergyOutflow, 0.0)
      } else {
        assertTrue("Expected positive right outflow for ${bc.label}", e.rightBoundaryEnergyOutflow > 0.0)
      }
      assertTrue("Energy balance residual too large for ${bc.label}: ${e.relativeEnergyBalanceResidual}",
        abs(e.relativeEnergyBalanceResidual) < 3e-2,
      )
    }
  }

  // --- Test 16: Global CFL uses maximum unrelaxed speed across every material ---

  @Test
  fun cflEnforcement_usesMaximumUnrelaxedSpeedAcrossEveryMaterial() {
    val outer = lossless(1.2, 340.0)
    // Low c0 = 300 m/s, but Delta = 8.0 -> c_inf = 300 * sqrt(9) = 900 m/s!
    val fastHighFreq = singleRelax(1.5, 300.0, delta = 8.0, tau = 1e-3)
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(outer, 1.0),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(fastHighFreq, 0.4)),
      rightReference = LayeredRelaxationReferenceBuffer(outer, 1.0),
      crossSectionAreaM2 = 0.01,
      leftBufferCellCount = 50,
      interiorLayerCellCounts = listOf(20),
      rightBufferCellCount = 50,
    )
    assertEquals(900.0, params.maxUnrelaxedSoundSpeedMPerS, 1e-9)
    val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      params, amplitudePa = 100.0, centerMeters = 0.5, widthMeters = 0.08,
    )
    val engine = LayeredRelaxationWaveEngine(params, init)

    // Choose dt safe for outer c0=340 m/s (C_outer = 0.85) but unsafe for c_inf=900 m/s (C_global = 2.25 > 0.9)!
    val dt = (0.85 * params.minDxMeters) / 340.0
    assertTrue(engine.step(dt))
    assertTrue("Expected internal substepping >= 3 for C_global=2.25, got ${engine.lastSubsteps}", engine.lastSubsteps >= 3)
    assertTrue("lastCourantNumber must be <= 0.9, got ${engine.lastCourantNumber}", engine.lastCourantNumber <= MAX_ACOUSTIC_COURANT_NUMBER)
    assertEquals(900.0 * (dt / engine.lastSubsteps) / params.minDxMeters, engine.lastCourantNumber, 1e-12)
  }

  // --- Test 17: Extreme valid impedance contrasts remain stable ---

  @Test
  fun extremeValidImpedanceContrasts_remainStable() {
    val air = lossless(1.2, 340.0)         // Z = 408
    val water = lossless(1000.0, 1500.0)   // Z = 1.5e6 (~3676x contrast!)
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, 1.5),
      interiorLayers = emptyList(),
      rightReference = LayeredRelaxationReferenceBuffer(water, 1.5),
      crossSectionAreaM2 = 0.01,
      leftBufferCellCount = 120,
      interiorLayerCellCounts = emptyList(),
      rightBufferCellCount = 120,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      params, amplitudePa = 100.0, centerMeters = 0.8, widthMeters = 0.08,
    )
    val engine = LayeredRelaxationWaveEngine(params, init)
    val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
    repeat((3.2 / (340.0 * dt)).toInt()) { assertTrue(engine.step(dt)) }
    val e = engine.energy()
    assertTrue(e.isFinite())
    assertTrue("Expected > 98% reflected energy at air-water interface, got ${e.leftBoundaryEnergyOutflow / e.initialTotalEnergy}",
      e.leftBoundaryEnergyOutflow > 0.98 * e.initialTotalEnergy,
    )
    assertTrue("Expected tiny positive transmitted energy, got ${e.rightBoundaryEnergyOutflow}",
      e.rightBoundaryEnergyOutflow > 0.0 && e.rightBoundaryEnergyOutflow < 0.02 * e.initialTotalEnergy,
    )
    assertTrue(abs(e.relativeEnergyBalanceResidual) < 2e-2)
  }

  // --- Test 18: Strong relaxation mechanisms remain stable ---

  @Test
  fun strongRelaxationMechanisms_remainStable() {
    val outer = lossless(1.2, 340.0)
    val strongModerate = singleRelax(2.0, 340.0, delta = 10.0, tau = 2e-4)
    val strongUltraStiff = singleRelax(2.0, 340.0, delta = 10.0, tau = 1e-11)

    for (mat in listOf(strongModerate, strongUltraStiff)) {
      val params = LayeredRelaxationDuctParameters(
        leftReference = LayeredRelaxationReferenceBuffer(outer, 1.0),
        interiorLayers = listOf(LayeredRelaxationInteriorLayer(mat, 0.4)),
        rightReference = LayeredRelaxationReferenceBuffer(outer, 1.0),
        crossSectionAreaM2 = 0.01,
        leftBufferCellCount = 50,
        interiorLayerCellCounts = listOf(20),
        rightBufferCellCount = 50,
        boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      )
      val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
        params, amplitudePa = 100.0, centerMeters = 0.5, widthMeters = 0.08,
      )
      val engine = LayeredRelaxationWaveEngine(params, init)
      val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
      var prevQ = 0.0
      repeat(180) {
        assertTrue(engine.step(dt))
        val e = engine.energy()
        assertTrue(e.isFinite())
        assertTrue(e.cumulativeRelaxationDissipation >= prevQ)
        prevQ = e.cumulativeRelaxationDissipation
        assertTrue(e.storedTotalEnergy <= e.initialTotalEnergy * 1.02)
      }
      assertTrue(prevQ > 0.0)
    }
  }

  // --- Test 19: Invalid configurations and timesteps rejected atomically ---

  @Test
  fun invalidConfigurationsAndTimesteps_rejectedAtomically() {
    val air = lossless(1.2, 340.0)
    val core = singleRelax(2.0, 340.0, 0.3, 4e-4)

    fun expectIllegal(block: () -> Unit) {
      try {
        block()
        fail("Expected IllegalArgumentException")
      } catch (_: IllegalArgumentException) {
        // Expected.
      }
    }

    expectIllegal { LayeredRelaxationReferenceBuffer(air, 0.0) }
    expectIllegal { LayeredRelaxationReferenceBuffer(air, -1.0) }
    expectIllegal { LayeredRelaxationReferenceBuffer(air, Double.NaN) }
    expectIllegal { LayeredRelaxationInteriorLayer(core, 0.0) }
    expectIllegal { LayeredRelaxationInteriorLayer(core, Double.POSITIVE_INFINITY) }
    expectIllegal {
      LayeredRelaxationDuctParameters(
        leftReference = LayeredRelaxationReferenceBuffer(air, 1.0),
        interiorLayers = listOf(LayeredRelaxationInteriorLayer(core, 0.4)),
        rightReference = LayeredRelaxationReferenceBuffer(air, 1.0),
        crossSectionAreaM2 = 0.01,
        leftBufferCellCount = 40,
        interiorLayerCellCounts = emptyList(), // Mismatch!
        rightBufferCellCount = 40,
      )
    }
    expectIllegal {
      LayeredRelaxationDuctParameters(
        leftReference = LayeredRelaxationReferenceBuffer(air, 1.0),
        interiorLayers = emptyList(),
        rightReference = LayeredRelaxationReferenceBuffer(air, 1.0),
        crossSectionAreaM2 = 0.01,
        leftBufferCellCount = 40,
        interiorLayerCellCounts = emptyList(),
        rightBufferCellCount = 40,
        leftRadiationImpedancePaSPerM = 0.0,
      )
    }

    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, 1.0),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(core, 0.4)),
      rightReference = LayeredRelaxationReferenceBuffer(air, 1.0),
      crossSectionAreaM2 = 0.01,
      leftBufferCellCount = 50,
      interiorLayerCellCounts = listOf(20),
      rightBufferCellCount = 50,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    // Pulse truncated across interface must be rejected.
    expectIllegal {
      LayeredRelaxationInitialState.rightTravelingGaussianPulse(
        params, amplitudePa = 100.0, centerMeters = 0.95, widthMeters = 0.1, sourceRegionIndex = 0,
      )
    }

    val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      params, amplitudePa = 100.0, centerMeters = 0.5, widthMeters = 0.08,
    )
    val engine = LayeredRelaxationWaveEngine(params, init, maxInternalSubsteps = 8)
    val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
    repeat(30) { assertTrue(engine.step(dt)) }
    val snap = engine.snapshot()

    for (badDt in doubleArrayOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -1e-4, 1.0)) {
      assertFalse("Expected rejection for dt=$badDt", engine.step(badDt))
      assertEquals(snap.timeSeconds, engine.simulationTime, 0.0)
      assertEquals(snap.stepCount, engine.stepCount)
      assertEquals(snap.lastSubsteps, engine.lastSubsteps)
      assertEquals(snap.lastCourantNumber, engine.lastCourantNumber, 0.0)
      assertEquals(snap.energy.cumulativeRelaxationDissipation, engine.cumulativeRelaxationDissipation, 0.0)
      assertEquals(snap.energy.leftBoundaryEnergyOutflow, engine.leftBoundaryEnergyOutflow, 0.0)
      assertEquals(snap.energy.rightBoundaryEnergyOutflow, engine.rightBoundaryEnergyOutflow, 0.0)
      assertArrayEquals(snap.pressureCopy(), engine.pressureCopy(), 0.0)
      assertArrayEquals(snap.velocityCopy(), engine.velocityCopy(), 0.0)
      assertArrayEquals(snap.strainCopy(), engine.strainCopy(), 0.0)
    }
  }

  // --- Test 20: Deterministic results, standing-wave mode, zero state, and immutable snapshots ---

  @Test
  fun deterministicResultsAndImmutableSnapshots() {
    val air = lossless(1.2, 340.0)
    val core = singleRelax(2.0, 380.0, 0.3, 4e-4)
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, 1.0),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(core, 0.4)),
      rightReference = LayeredRelaxationReferenceBuffer(air, 1.0),
      crossSectionAreaM2 = 0.01,
      leftBufferCellCount = 40,
      interiorLayerCellCounts = listOf(20),
      rightBufferCellCount = 40,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
    )

    // Zero-state equilibrium remains identically zero.
    val eqEngine = LayeredRelaxationWaveEngine(params, LayeredRelaxationInitialState.equilibrium(params))
    val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
    repeat(10) { assertTrue(eqEngine.step(dt)) }
    assertEquals(0.0, eqEngine.maxAbsPressure(), 0.0)
    assertEquals(0.0, eqEngine.maxAbsVelocity(), 0.0)
    assertEquals(0.0, eqEngine.cumulativeRelaxationDissipation, 0.0)

    // Standing-wave mode runs cleanly and deterministically.
    val swInit = LayeredRelaxationInitialState.standingWaveMode(params, modeNumber = 1, strainAmplitude = 1e-4)
    val engA = LayeredRelaxationWaveEngine(params, swInit)
    val engB = LayeredRelaxationWaveEngine(params, swInit)
    repeat(40) {
      assertTrue(engA.step(dt))
      assertTrue(engB.step(dt))
    }

    val snapA = engA.snapshot()
    val snapB = engB.snapshot()
    assertArrayEquals(snapA.pressureCopy(), snapB.pressureCopy(), 0.0)
    assertArrayEquals(snapA.velocityCopy(), snapB.velocityCopy(), 0.0)
    assertArrayEquals(snapA.strainCopy(), snapB.strainCopy(), 0.0)
    assertEquals(snapA.energy.cumulativeRelaxationDissipation, snapB.energy.cumulativeRelaxationDissipation, 0.0)

    // Mutating copied arrays must not mutate engine or snapshot state.
    val pCopy = snapA.pressureCopy()
    val savedP0 = pCopy[0]
    pCopy[0] = 999999.0
    assertEquals(savedP0, snapA.pressureAt(0), 0.0)
    assertEquals(savedP0, engA.pressureAt(0), 0.0)

    val uCopy = engA.velocityCopy()
    val savedU1 = uCopy[1]
    uCopy[1] = -999999.0
    assertEquals(savedU1, engA.velocityAt(1), 0.0)

    // Reset restores bit-for-bit reproducibility.
    engA.reset()
    assertEquals(0.0, engA.simulationTime, 0.0)
    assertEquals(0L, engA.stepCount)
    assertEquals(0.0, engA.cumulativeRelaxationDissipation, 0.0)
    repeat(40) { assertTrue(engA.step(dt)) }
    assertArrayEquals(snapB.pressureCopy(), engA.pressureCopy(), 0.0)
    assertArrayEquals(snapB.velocityCopy(), engA.velocityCopy(), 0.0)
    assertEquals(snapB.energy.cumulativeRelaxationDissipation, engA.cumulativeRelaxationDissipation, 0.0)
  }
}
