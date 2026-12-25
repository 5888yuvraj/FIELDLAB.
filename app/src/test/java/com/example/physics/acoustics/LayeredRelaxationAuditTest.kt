package com.example.physics.acoustics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Stage 7A.1 focused audit tests supplying explicit verification evidence for:
 * - Four-layer dispersive stack TD vs Stage 6X FD for both FROM_LEFT and FROM_RIGHT incidence.
 * - Exact cell energy-density volume integral matching stored total energy on piecewise-uniform grids.
 * - Quantified temporal order (~O(h^2)) and spatial refinement convergence of energy balance and
 *   interface pressure continuity.
 * - Combined smallest-cell dx and highest unrelaxed speed c_inf,max CFL enforcement.
 * - Explicit rejection of mismatched per-cell relaxation mechanism counts at engine construction.
 * - Independent asymmetric left/right reference radiation impedances.
 */
class LayeredRelaxationAuditTest {

  private fun lossless(rho: Double, c0: Double, label: String = "") =
    AcousticRelaxationMaterial.lossless(rho, c0, referenceRelaxationTimeSeconds = 1e-3, label = label)

  private fun singleRelax(rho: Double, c0: Double, delta: Double, tau: Double, label: String = "") =
    AcousticRelaxationMaterial.singleRelaxation(rho, c0, delta, tau, label = label)

  private fun toneBurst(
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
    val omega = 2.0 * PI * frequencyHz

    val n = params.cellCount
    val e = DoubleArray(n)
    val m = Array(n) { i ->
      DoubleArray(params.regions[params.regionIndexForCell(i)].material.mechanismCount)
    }
    for (i in src.startCellIndex until src.endCellExclusive) {
      val d = params.cellCenterPositionAt(i) - centerMeters
      val env = exp(-(d * d) * invTwoSigmaSq)
      val phase = -direction.sign * kRe * d - phiP
      e[i] = eAmp * env * cos(phase)
      val row = m[i]
      for (k in row.indices) {
        val delta = mat.strengthAt(k)
        val tau = mat.relaxationTimeAt(k)
        if (delta == 0.0) continue
        val wt = omega * tau
        val hRe = (wt * wt) / (1.0 + wt * wt)
        val hIm = wt / (1.0 + wt * wt)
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

  @Test
  fun stage7aVsStage6x_fourLayerStackAndBothIncidences() {
    val leftAir = lossless(1.2, 340.0, "LeftAir")
    val foam = singleRelax(2.4, 320.0, 0.25, 2e-4, "Foam")
    val rubber = singleRelax(3.6, 380.0, 0.30, 3e-4, "Rubber")
    val rightExit = lossless(1.8, 340.0, "RightExit")
    val freqHz = 700.0

    val params = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
      leftReference = LayeredRelaxationReferenceBuffer(leftAir, 3.2, "LeftAir"),
      interiorLayers = listOf(
        LayeredRelaxationInteriorLayer(foam, 0.14, "Foam"),
        LayeredRelaxationInteriorLayer(rubber, 0.19, "Rubber"),
      ),
      rightReference = LayeredRelaxationReferenceBuffer(rightExit, 3.2, "RightExit"),
      crossSectionAreaM2 = 0.01,
      targetDxMeters = 0.01,
      minCellsPerRegion = 10,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    val fdConfig = params.toDispersiveLayeredConfiguration("Audit-4Layer")

    for ((incDir, propDir, srcIdx, center) in listOf(
      FourTuple(AcousticIncidenceDirection.FROM_LEFT, AcousticPropagationDirection.RIGHT, 0, 1.6),
      FourTuple(AcousticIncidenceDirection.FROM_RIGHT, AcousticPropagationDirection.LEFT, 3, params.totalComputationalLengthMeters - 1.6),
    )) {
      val fd = DispersiveLayeredAcousticAnalysis.evaluate(fdConfig, freqHz, incDir)
      val init = toneBurst(params, 100.0, center, 0.45, freqHz, propDir, srcIdx)
      val engine = LayeredRelaxationWaveEngine(params, init)
      val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
      val steps = (7.2 / (340.0 * dt)).toInt()
      repeat(steps) { assertTrue(engine.step(dt)) }
      val e = engine.energy()
      val rTd = (if (incDir == AcousticIncidenceDirection.FROM_LEFT) e.leftBoundaryEnergyOutflow else e.rightBoundaryEnergyOutflow) / e.initialTotalEnergy
      val tTd = (if (incDir == AcousticIncidenceDirection.FROM_LEFT) e.rightBoundaryEnergyOutflow else e.leftBoundaryEnergyOutflow) / e.initialTotalEnergy
      val aTd = e.cumulativeRelaxationDissipation / e.initialTotalEnergy

      println("7A.1 4-layer $incDir (700 Hz): R_td=$rTd vs R_fd=${fd.energyReflection}, T_td=$tTd vs T_fd=${fd.energyTransmission}, A_td=$aTd vs A_fd=${fd.energyAbsorption}, res=${e.relativeEnergyBalanceResidual}")
      assertEquals(fd.energyReflection, rTd, 0.04)
      assertEquals(fd.energyTransmission, tTd, 0.04)
      assertEquals(fd.energyAbsorption, aTd, 0.04)
      assertTrue(abs(e.relativeEnergyBalanceResidual) < 1.5e-2)
    }
  }

  private data class FourTuple<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

  @Test
  fun discreteEnergyDensitySum_equalsStoredTotalEnergyOnPiecewiseUniformMesh() {
    val left = lossless(1.2, 340.0, "Left")
    val mid1 = AcousticRelaxationMaterial(
      2.2, 310.0,
      listOf(AcousticRelaxationMechanism(0.2, 2e-4), AcousticRelaxationMechanism(0.15, 9e-4)),
      "Mid1",
    )
    val mid2 = singleRelax(3.5, 420.0, 0.35, 3e-4, "Mid2")
    val right = singleRelax(1.6, 360.0, 0.1, 1e-3, "Right")

    val params = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
      leftReference = LayeredRelaxationReferenceBuffer(left, 1.0),
      interiorLayers = listOf(
        LayeredRelaxationInteriorLayer(mid1, 0.237),
        LayeredRelaxationInteriorLayer(mid2, 0.313),
      ),
      rightReference = LayeredRelaxationReferenceBuffer(right, 0.9),
      crossSectionAreaM2 = 0.025,
      targetDxMeters = 0.02,
      boundaryConditions = RelaxationAcousticBoundaryConditions.OPEN_RADIATING,
    )
    assertTrue(!params.isUniformGrid)
    val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(params, 150.0, 0.5, 0.08)
    val engine = LayeredRelaxationWaveEngine(params, init)
    val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
    repeat(180) { assertTrue(engine.step(dt)) }

    val w = engine.energyDensityCopy()
    var integral = 0.0
    for (i in 0 until params.cellCount) {
      integral += params.crossSectionAreaM2 * params.cellDxAt(i) * w[i]
    }
    val stored = engine.energy().storedTotalEnergy
    val relDiff = abs(integral - stored) / stored
    println("7A.1 energy density integral relDiff=$relDiff")
    assertTrue("Cell energy density integral must match storedTotalEnergy (relDiff=$relDiff)", relDiff < 1e-12)
  }

  @Test
  fun spatialAndTemporalConvergence_energyBalanceAndInterfaceJump() {
    val air = lossless(1.2, 340.0)
    val core = singleRelax(2.4, 380.0, delta = 0.4, tau = 3e-4)

    fun energyResidual(targetDx: Double, dt: Double, tEnd: Double): Double {
      val params = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
        leftReference = LayeredRelaxationReferenceBuffer(air, 0.9),
        interiorLayers = listOf(LayeredRelaxationInteriorLayer(core, 0.37)),
        rightReference = LayeredRelaxationReferenceBuffer(air, 0.9),
        crossSectionAreaM2 = 0.01,
        targetDxMeters = targetDx,
        boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
      )
      val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(params, 120.0, 0.45, 0.08)
      val engine = LayeredRelaxationWaveEngine(params, init)
      val steps = (tEnd / dt).toInt()
      repeat(steps) { assertTrue(engine.step(dt)) }
      return abs(engine.energy().relativeEnergyBalanceResidual)
    }

    // Temporal refinement at fixed piecewise-uniform mesh (dx ~ 0.02 m).
    val fixedParams = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
      LayeredRelaxationReferenceBuffer(air, 0.9),
      listOf(LayeredRelaxationInteriorLayer(core, 0.37)),
      LayeredRelaxationReferenceBuffer(air, 0.9),
      0.01, 0.02, boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
    )
    val baseDt = 0.8 * fixedParams.minDxMeters / fixedParams.maxUnrelaxedSoundSpeedMPerS
    val tEnd = 0.004
    val rDt1 = energyResidual(0.02, baseDt, tEnd)
    val rDt2 = energyResidual(0.02, baseDt / 2.0, tEnd)
    val rDt4 = energyResidual(0.02, baseDt / 4.0, tEnd)
    val tOrder = ln(rDt2 / rDt4) / ln(2.0)
    println("7A.1 temporal energy residual: h->$rDt1, h/2->$rDt2, h/4->$rDt4 (order=$tOrder)")
    assertTrue("Expected monotonic temporal energy balance convergence", rDt2 < rDt1 && rDt4 < rDt2)
    assertTrue("Expected ~O(h^2) temporal energy residual order, got $tOrder", tOrder in 1.8..2.2)

    // Spatial refinement at fixed CFL-safe small dt across all three meshes.
    val fixedSmallDt = 5e-6
    val rSp1 = energyResidual(0.04, fixedSmallDt, tEnd)
    val rSp2 = energyResidual(0.02, fixedSmallDt, tEnd)
    val rSp3 = energyResidual(0.01, fixedSmallDt, tEnd)
    println("7A.1 spatial energy residual (fixed dt=5us): dx=0.04->$rSp1, 0.02->$rSp2, 0.01->$rSp3")
    assertTrue("Expected all refined spatial meshes to maintain < 5e-5 energy residual", max(rSp1, max(rSp2, rSp3)) < 5e-5)

    // Interface pressure jump convergence across single impedance discontinuity.
    val left = lossless(1.2, 340.0)
    val right = lossless(4.8, 510.0)
    fun maxInterfaceJump(cellsPerSide: Int): Double {
      val params = LayeredRelaxationDuctParameters(
        LayeredRelaxationReferenceBuffer(left, 1.5),
        emptyList(),
        LayeredRelaxationReferenceBuffer(right, 1.5),
        0.01, cellsPerSide, emptyList(), cellsPerSide,
        RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      )
      val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(params, 100.0, 0.9, 0.10)
      val engine = LayeredRelaxationWaveEngine(params, init)
      val iface = params.interfaces[0].faceIndex
      val dt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
      var best = 0.0
      repeat((0.75 / (340.0 * dt)).toInt()) {
        assertTrue(engine.step(dt))
        best = max(best, abs(engine.pressureAt(iface - 1) - engine.pressureAt(iface)) / 100.0)
      }
      return best
    }
    val j80 = maxInterfaceJump(80)
    val j160 = maxInterfaceJump(160)
    val j320 = maxInterfaceJump(320)
    val jOrder = ln(j160 / j320) / ln(2.0)
    println("7A.1 interface pressure jump: N=80->$j80, 160->$j160, 320->$j320 (order=$jOrder)")
    assertTrue(j160 < j80 && j320 < j160)
    assertTrue("Expected >= O(dx) interface pressure continuity convergence, got $jOrder", jOrder > 0.85)
  }

  @Test
  fun cflUsesSmallestRegionDxAndHighestUnrelaxedSpeed() {
    val outer = lossless(1.2, 340.0)
    // Thin interior layer (dx = 0.005 m) with low c0 = 250 m/s but high Delta = 15 -> c_inf = 1000 m/s!
    val thinFast = singleRelax(1.5, 250.0, delta = 15.0, tau = 1e-3)
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(outer, 1.0),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(thinFast, 0.05)),
      rightReference = LayeredRelaxationReferenceBuffer(outer, 1.0),
      crossSectionAreaM2 = 0.01,
      leftBufferCellCount = 40,   // dx = 0.025 m
      interiorLayerCellCounts = listOf(10), // dx = 0.005 m (minDx!)
      rightBufferCellCount = 40,  // dx = 0.025 m
    )
    assertEquals(0.005, params.minDxMeters, 1e-12)
    assertEquals(1000.0, params.maxUnrelaxedSoundSpeedMPerS, 1e-9)

    val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(params, 100.0, 0.5, 0.08)
    val engine = LayeredRelaxationWaveEngine(params, init)
    val dt = 2.0e-5 // C_global = 1000 * 2e-5 / 0.005 = 4.0 > 0.9 -> needs 5 substeps
    assertTrue(engine.step(dt))
    val expectedSubsteps = ceil((1000.0 * dt / 0.005) / MAX_ACOUSTIC_COURANT_NUMBER).toInt()
    assertEquals(expectedSubsteps, engine.lastSubsteps)
    assertTrue(engine.lastCourantNumber <= MAX_ACOUSTIC_COURANT_NUMBER)
  }

  @Test
  fun mismatchedInitialStateRegionMechanisms_rejectedExplicitly() {
    val mat1 = singleRelax(1.2, 340.0, 0.2, 3e-4)
    val mat2 = AcousticRelaxationMaterial(
      1.2, 340.0,
      listOf(AcousticRelaxationMechanism(0.1, 2e-4), AcousticRelaxationMechanism(0.1, 8e-4)),
    )
    val paramsA = LayeredRelaxationDuctParameters(
      LayeredRelaxationReferenceBuffer(mat1, 1.0), emptyList(), LayeredRelaxationReferenceBuffer(mat1, 1.0),
      0.01, 20, emptyList(), 20,
    )
    val paramsB = LayeredRelaxationDuctParameters(
      LayeredRelaxationReferenceBuffer(mat2, 1.0), emptyList(), LayeredRelaxationReferenceBuffer(mat2, 1.0),
      0.01, 20, emptyList(), 20,
    )
    val initA = LayeredRelaxationInitialState.equilibrium(paramsA)
    try {
      LayeredRelaxationWaveEngine(paramsB, initA)
      fail("Expected IllegalArgumentException for mismatched per-cell mechanism counts")
    } catch (_: IllegalArgumentException) {
      // Expected.
    }
  }

  @Test
  fun asymmetricRadiationImpedances_independentLeftAndRightAccumulation() {
    val left = lossless(1.2, 340.0)   // Z_L = 408
    val right = lossless(3.6, 340.0)  // Z_R = 1224
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(left, 2.0),
      interiorLayers = emptyList(),
      rightReference = LayeredRelaxationReferenceBuffer(right, 2.0),
      crossSectionAreaM2 = 0.01,
      leftBufferCellCount = 160,
      interiorLayerCellCounts = emptyList(),
      rightBufferCellCount = 160,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    assertEquals(408.0, params.leftRadiationImpedancePaSPerM, 1e-9)
    assertEquals(1224.0, params.rightRadiationImpedancePaSPerM, 1e-9)

    val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(params, 100.0, 1.1, 0.09)
    val engine = LayeredRelaxationWaveEngine(params, init)
    val dt = 0.45 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
    repeat((4.5 / (340.0 * dt)).toInt()) { assertTrue(engine.step(dt)) }
    val e = engine.energy()
    assertEquals(0.25, e.leftBoundaryEnergyOutflow / e.initialTotalEnergy, 0.01)
    assertEquals(0.75, e.rightBoundaryEnergyOutflow / e.initialTotalEnergy, 0.01)
    assertTrue(abs(e.relativeEnergyBalanceResidual) < 1e-2)
  }
}
