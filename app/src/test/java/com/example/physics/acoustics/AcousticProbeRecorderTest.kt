package com.example.physics.acoustics

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Pure-JVM deterministic verification suite for Stage 7C:
 * [AcousticProbeConfig], [AcousticProbeInterpolator], [AcousticProbeRecorder], and
 * [AcousticProbeAnalysis].
 */
class AcousticProbeRecorderTest {

  private fun nonuniformDuct(
    bc: RelaxationAcousticBoundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
  ): LayeredRelaxationDuctParameters {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, label = "Air")
    val core = AcousticRelaxationMaterial.singleRelaxation(
      densityKgPerM3 = 4.0,
      relaxedSoundSpeedMPerS = 500.0,
      strength = 0.25,
      relaxationTimeSeconds = 8.0e-4,
      label = "Relaxing Core",
    )
    // Deliberately nonuniform cell widths:
    // Left buffer:  1.0 m / 20 cells -> dx = 0.05 m  (x in [0.0, 1.0])
    // Interior:     0.6 m / 30 cells -> dx = 0.02 m  (x in [1.0, 1.6])
    // Right buffer: 1.2 m / 20 cells -> dx = 0.06 m  (x in [1.6, 2.8])
    return LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, bufferLengthMeters = 1.0, label = "Left Air"),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(core, thicknessMeters = 0.6, label = "Core")),
      rightReference = LayeredRelaxationReferenceBuffer(air, bufferLengthMeters = 1.2, label = "Right Air"),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = 20,
      interiorLayerCellCounts = listOf(30),
      rightBufferCellCount = 20,
      boundaryConditions = bc,
    )
  }

  private fun pulseState(params: LayeredRelaxationDuctParameters): LayeredRelaxationInitialState =
    LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      parameters = params,
      amplitudePa = 25.0,
      centerMeters = 0.50,
      widthMeters = 0.10,
      sourceRegionIndex = 0,
      useUnrelaxedImpedance = true,
    )

  private fun expectIllegalArgument(block: () -> Unit) {
    var threw = false
    try {
      block()
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue("Expected IllegalArgumentException", threw)
  }

  @Test
  fun test01_probeConfigurationValidation() {
    expectIllegalArgument { AcousticProbeConfig("", "Blank ID", 0.5) }
    expectIllegalArgument { AcousticProbeConfig("   ", "Whitespace ID", 0.5) }
    expectIllegalArgument { AcousticProbeConfig("p1", "", 0.5) }
    expectIllegalArgument { AcousticProbeConfig("p1", "NaN pos", Double.NaN) }
    expectIllegalArgument { AcousticProbeConfig("p1", "Inf pos", Double.POSITIVE_INFINITY) }

    val params = nonuniformDuct()
    val recorder = AcousticProbeRecorder(sampleCapacityPerProbe = 8, parameters = params)
    expectIllegalArgument { recorder.addProbe(AcousticProbeConfig("neg", "Outside left", -1e-6)) }
    expectIllegalArgument {
      recorder.addProbe(AcousticProbeConfig("over", "Outside right", params.totalComputationalLengthMeters + 1e-6))
    }
    // Exact boundary endpoints are valid.
    recorder.addProbe(AcousticProbeConfig("left_edge", "Left Edge", 0.0))
    recorder.addProbe(AcousticProbeConfig("right_edge", "Right Edge", params.totalComputationalLengthMeters))
    assertEquals(2, recorder.probeCount)
  }

  @Test
  fun test02_uniqueIdentifierEnforcement() {
    val params = nonuniformDuct()
    val recorder = AcousticProbeRecorder(sampleCapacityPerProbe = 8, parameters = params)
    recorder.addProbe(AcousticProbeConfig("p1", "First", 0.5))
    expectIllegalArgument {
      recorder.addProbe(AcousticProbeConfig("p1", "Duplicate", 1.2))
    }
    assertEquals(1, recorder.probeCount)
    assertEquals("First", recorder.probeConfigs().single().label)
  }

  @Test
  fun test03_correctProbeCoordinatesInNonuniformGrids() {
    val params = nonuniformDuct()
    val recorder = AcousticProbeRecorder(sampleCapacityPerProbe = 4, parameters = params)
    // Placed in interior layer with dx = 0.02 m, right buffer with dx = 0.06 m.
    recorder.addProbe(AcousticProbeConfig("core_mid", "Core Mid", 1.31))
    recorder.addProbe(AcousticProbeConfig("right_mid", "Right Mid", 2.15))

    val coreLoc = recorder.probeLocation("core_mid")!!
    assertEquals(1, coreLoc.regionIndex)
    assertFalse(coreLoc.isReferenceBuffer)
    assertEquals(0.31, coreLoc.localCoordinateInRegionMeters, 1e-12)

    val rightLoc = recorder.probeLocation("right_mid")!!
    assertEquals(2, rightLoc.regionIndex)
    assertTrue(rightLoc.isReferenceBuffer)
    assertEquals(0.55, rightLoc.localCoordinateInRegionMeters, 1e-12)
  }

  @Test
  fun test04_pressureInterpolationBetweenCellCenters() {
    val params = nonuniformDuct()
    val engine = LayeredRelaxationWaveEngine(params, pulseState(params))
    val snap = engine.snapshot()

    // Exact nonuniform bracket spanning cell 19 (center 0.975, dx=0.05) and cell 20 (center 1.01, dx=0.02).
    val x0 = params.cellCenterPositionAt(19)
    val x1 = params.cellCenterPositionAt(20)
    val xQuery = x0 + 0.37 * (x1 - x0)

    val geom = AcousticProbeInterpolator.resolveGeometry(
      config = AcousticProbeConfig("p", "Between", xQuery),
      cellCenters = snap.cellCentersCopy(),
      facePositions = snap.facePositionsCopy(),
      regions = snap.regions,
      interfaces = snap.interfaces,
      boundaryConditions = snap.boundaryConditions,
    )
    assertEquals(19, geom.pressureLeftCellIndex)
    assertEquals(20, geom.pressureRightCellIndex)
    assertEquals(0.37, geom.pressureRightWeight, 1e-12)

    // Advance so pressure is nonzero at both cells.
    repeat(30) { assertTrue(engine.step(2e-5)) }
    val moved = engine.snapshot()
    val expectedP = (1.0 - 0.37) * moved.pressureAt(19) + 0.37 * moved.pressureAt(20)
    assertEquals(expectedP, AcousticProbeInterpolator.interpolatePressure(geom, moved), 1e-12)
  }

  @Test
  fun test05_velocityInterpolationBetweenStaggeredFaces() {
    val params = nonuniformDuct()
    val engine = LayeredRelaxationWaveEngine(params, pulseState(params))
    val snap = engine.snapshot()

    val fL = params.facePositionAt(10)
    val fR = params.facePositionAt(11)
    val xQuery = fL + 0.25 * (fR - fL)

    val geom = AcousticProbeInterpolator.resolveGeometry(
      config = AcousticProbeConfig("u_probe", "Mid Face", xQuery),
      cellCenters = snap.cellCentersCopy(),
      facePositions = snap.facePositionsCopy(),
      regions = snap.regions,
      interfaces = snap.interfaces,
      boundaryConditions = snap.boundaryConditions,
    )
    assertEquals(10, geom.velocityLeftFaceIndex)
    assertEquals(11, geom.velocityRightFaceIndex)
    assertEquals(0.25, geom.velocityRightWeight, 1e-12)

    val expectedU = 0.75 * snap.velocityAt(10) + 0.25 * snap.velocityAt(11)
    assertEquals(expectedU, AcousticProbeInterpolator.interpolateVelocity(geom, snap), 1e-12)
  }

  @Test
  fun test06_correctMeasurementAtExactMaterialInterface() {
    val params = nonuniformDuct()
    val engine = LayeredRelaxationWaveEngine(params, pulseState(params))
    // Propagate pulse across interface 0 at x = 1.0 m (face 20, dxL=0.05, dxR=0.02).
    repeat(90) { assertTrue(engine.step(2e-5)) }
    val snap = engine.snapshot()
    val iface = snap.interfaces[0]

    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 4,
      initialProbes = listOf(AcousticProbeConfig("iface0", "Interface 0", iface.positionMeters)),
      parameters = params,
    )
    recorder.start()
    val res = recorder.record(snap)
    assertEquals(AcousticRecordStatus.RECORDED, res.status)

    val loc = recorder.probeLocation("iface0")!!
    assertTrue(loc.isAtMaterialInterface)
    assertEquals(0, loc.interfaceIndex)

    val sample = recorder.exportTrace("iface0").sampleAt(0)
    // Shared interface velocity must match face value verbatim.
    assertEquals(snap.velocityAt(iface.faceIndex), sample.velocityMPerS, 0.0)
    // Interface pressure must match Stage 7A distance-weighted face pressure identically.
    val dxL = params.cellDxAt(iface.faceIndex - 1)
    val dxR = params.cellDxAt(iface.faceIndex)
    val expectedPFace = (dxR * snap.pressureAt(iface.faceIndex - 1) + dxL * snap.pressureAt(iface.faceIndex)) / (dxL + dxR)
    assertEquals(expectedPFace, sample.pressurePa, 1e-12)
    assertEquals(snap.intensityAt(iface.faceIndex), sample.intensityWPerM2, 1e-12)
  }

  @Test
  fun test07_correctIntensityCalculationPxU() {
    val params = nonuniformDuct()
    val engine = LayeredRelaxationWaveEngine(params, pulseState(params))
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 8,
      initialProbes = listOf(AcousticProbeConfig("src", "Source", 0.50)),
      parameters = params,
    )
    recorder.start()
    assertTrue(recorder.record(engine.snapshot()).recorded)
    val s = recorder.exportTrace("src").sampleAt(0)
    assertTrue(s.pressurePa > 10.0)
    assertTrue(s.velocityMPerS > 0.0)
    assertEquals(s.pressurePa * s.velocityMPerS, s.intensityWPerM2, 1e-12)
    assertTrue(s.intensityWPerM2 > 0.0)
  }

  @Test
  fun test08_multipleIndependentProbes() {
    val params = nonuniformDuct()
    val engine = LayeredRelaxationWaveEngine(params, pulseState(params))
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 10,
      initialProbes = listOf(
        AcousticProbeConfig("p_left", "Left", 0.45),
        AcousticProbeConfig("p_core", "Core", 1.30),
        AcousticProbeConfig("p_right", "Right", 2.20),
      ),
      parameters = params,
    )
    recorder.start()
    repeat(3) {
      assertEquals(3, recorder.record(engine.snapshot()).recordedProbeCount)
      assertTrue(engine.step(2e-5))
    }
    val traces = recorder.exportAllTraces()
    assertEquals(3, traces.size)
    assertTrue(traces[0].pressureAt(0) > 10.0)
    assertEquals(0.0, traces[1].pressureAt(0), 1e-12)
    assertEquals(0.0, traces[2].pressureAt(0), 1e-12)

    // Removing one probe does not corrupt remaining traces.
    assertTrue(recorder.removeProbe("p_core"))
    assertEquals(3, recorder.sampleCount("p_left"))
    assertEquals(3, recorder.sampleCount("p_right"))
  }

  @Test
  fun test09_referenceBufferProbePositions() {
    val params = nonuniformDuct()
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 4,
      initialProbes = listOf(
        AcousticProbeConfig("bufL", "Left Buffer", 0.25),
        AcousticProbeConfig("bufR", "Right Buffer", 2.50),
      ),
      parameters = params,
    )
    assertTrue(recorder.probeLocation("bufL")!!.isReferenceBuffer)
    assertEquals(0, recorder.probeLocation("bufL")!!.regionIndex)
    assertTrue(recorder.probeLocation("bufR")!!.isReferenceBuffer)
    assertEquals(2, recorder.probeLocation("bufR")!!.regionIndex)
  }

  @Test
  fun test10_physicalInteriorLayerProbePositions() {
    val params = nonuniformDuct()
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 4,
      initialProbes = listOf(AcousticProbeConfig("int1", "Interior", 1.25)),
      parameters = params,
    )
    val loc = recorder.probeLocation("int1")!!
    assertFalse(loc.isReferenceBuffer)
    assertEquals(1, loc.regionIndex)
    assertEquals("Core", loc.regionLabel)
    assertEquals(0.25, loc.localCoordinateInRegionMeters, 1e-12)
  }

  @Test
  fun test11_ringBufferChronologicalOrdering() {
    val params = nonuniformDuct()
    val engine = LayeredRelaxationWaveEngine(params, pulseState(params))
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 5,
      initialProbes = listOf(AcousticProbeConfig("p1", "P1", 0.50)),
      parameters = params,
    )
    recorder.start()
    val recordedTimes = DoubleArray(8)
    for (k in 0 until 8) {
      val snap = engine.snapshot()
      recordedTimes[k] = snap.timeSeconds
      assertTrue(recorder.record(snap).recorded)
      assertTrue(engine.step(2e-5))
    }
    val trace = recorder.exportTrace("p1")
    assertEquals(5, trace.sampleCount)
    assertArrayEquals(recordedTimes.copyOfRange(3, 8), trace.timesCopy(), 0.0)
    for (k in 1 until trace.sampleCount) {
      assertTrue(trace.timeAt(k) > trace.timeAt(k - 1))
    }
  }

  @Test
  fun test12_oldestSampleOverwriteBehavior() {
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 3,
      initialProbes = listOf(AcousticProbeConfig("p1", "P1", 0.50)),
    )
    recorder.start()
    for (k in 1..5) {
      assertTrue(
        recorder.recordRawMeasurementsForTest(
          timeSeconds = k * 0.001,
          stepCount = k.toLong(),
          pressuresPa = doubleArrayOf(k * 10.0),
          velocitiesMPerS = doubleArrayOf(k.toDouble()),
        ).recorded,
      )
    }
    val trace = recorder.exportTrace("p1")
    assertArrayEquals(doubleArrayOf(30.0, 40.0, 50.0), trace.pressuresCopy(), 0.0)
    assertArrayEquals(doubleArrayOf(3.0, 4.0, 5.0), trace.velocitiesCopy(), 0.0)
    assertArrayEquals(doubleArrayOf(90.0, 160.0, 250.0), trace.intensitiesCopy(), 0.0)
  }

  @Test
  fun test13_sampleAndOverwrittenSampleCounters() {
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 4,
      initialProbes = listOf(AcousticProbeConfig("p1", "P1", 0.50)),
    )
    recorder.start()
    for (k in 1..10) {
      recorder.recordRawMeasurementsForTest(k * 0.001, k.toLong(), doubleArrayOf(k.toDouble()), doubleArrayOf(1.0))
    }
    assertEquals(4, recorder.sampleCount("p1"))
    assertEquals(10L, recorder.totalRecordedCount("p1"))
    assertEquals(6L, recorder.overwrittenCount("p1"))
    val trace = recorder.exportTrace("p1")
    assertEquals(10L, trace.totalRecordedCount)
    assertEquals(6L, trace.overwrittenCount)
  }

  @Test
  fun test14_recordingPauseAndResume() {
    val params = nonuniformDuct()
    val engine = LayeredRelaxationWaveEngine(params, pulseState(params))
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 10,
      initialProbes = listOf(AcousticProbeConfig("p1", "P1", 0.50)),
      parameters = params,
    )
    // Stopped initially
    assertEquals(AcousticRecordStatus.IGNORED_NOT_RECORDING, recorder.record(engine.snapshot()).status)
    recorder.start()
    assertTrue(recorder.record(engine.snapshot()).recorded)
    assertTrue(engine.step(2e-5))

    recorder.pause()
    assertEquals(AcousticRecorderState.PAUSED, recorder.state)
    assertEquals(AcousticRecordStatus.IGNORED_NOT_RECORDING, recorder.record(engine.snapshot()).status)
    assertTrue(engine.step(2e-5))
    assertEquals(1, recorder.sampleCount("p1"))

    recorder.resume()
    assertEquals(AcousticRecorderState.RECORDING, recorder.state)
    assertTrue(recorder.record(engine.snapshot()).recorded)
    assertEquals(2, recorder.sampleCount("p1"))
  }

  @Test
  fun test15_recordingReset() {
    val params = nonuniformDuct()
    val engine = LayeredRelaxationWaveEngine(params, pulseState(params))
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 4,
      initialProbes = listOf(AcousticProbeConfig("p1", "P1", 0.50)),
      parameters = params,
    )
    recorder.start()
    for (k in 0 until 6) {
      recorder.record(engine.snapshot())
      engine.step(2e-5)
    }
    assertEquals(6L, recorder.totalRecordedCount("p1"))
    assertEquals(2L, recorder.overwrittenCount("p1"))

    recorder.reset()
    assertEquals(0, recorder.sampleCount("p1"))
    assertEquals(0L, recorder.totalRecordedCount("p1"))
    assertEquals(0L, recorder.overwrittenCount("p1"))
    assertNull(recorder.lastRecordedTimeSeconds)
    assertEquals(1, recorder.probeCount)

    // After reset, earlier timestamps (like t = 0) are accepted again.
    engine.reset()
    assertTrue(recorder.record(engine.snapshot()).recorded)
    assertEquals(0.0, recorder.exportTrace("p1").timeAt(0), 0.0)
  }

  @Test
  fun test16_minimumSampleIntervalBehavior() {
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 10,
      initialMinSampleIntervalSeconds = 0.010,
      initialProbes = listOf(AcousticProbeConfig("p1", "P1", 0.50)),
    )
    recorder.start()
    assertEquals(AcousticRecordStatus.RECORDED, recorder.recordRawMeasurementsForTest(0.000, 0, doubleArrayOf(1.0), doubleArrayOf(1.0)).status)
    assertEquals(AcousticRecordStatus.SKIPPED_MIN_INTERVAL, recorder.recordRawMeasurementsForTest(0.005, 1, doubleArrayOf(2.0), doubleArrayOf(1.0)).status)
    assertEquals(AcousticRecordStatus.RECORDED, recorder.recordRawMeasurementsForTest(0.010, 2, doubleArrayOf(3.0), doubleArrayOf(1.0)).status)
    // Sparse publication (gap = 0.050 > 0.010) records ONLY the actual sample, never inventing intermediates.
    assertEquals(AcousticRecordStatus.RECORDED, recorder.recordRawMeasurementsForTest(0.060, 3, doubleArrayOf(4.0), doubleArrayOf(1.0)).status)

    val trace = recorder.exportTrace("p1")
    assertEquals(3, trace.sampleCount)
    assertArrayEquals(doubleArrayOf(0.000, 0.010, 0.060), trace.timesCopy(), 0.0)
  }

  @Test
  fun test17_staleTimestampRejection() {
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 10,
      initialProbes = listOf(AcousticProbeConfig("p1", "P1", 0.50)),
    )
    recorder.start()
    assertEquals(AcousticRecordStatus.RECORDED, recorder.recordRawMeasurementsForTest(0.002, 10, doubleArrayOf(5.0), doubleArrayOf(1.0)).status)
    assertEquals(AcousticRecordStatus.REJECTED_STALE_TIMESTAMP, recorder.recordRawMeasurementsForTest(0.002, 11, doubleArrayOf(6.0), doubleArrayOf(1.0)).status)
    assertEquals(1, recorder.sampleCount("p1"))
    assertEquals(5.0, recorder.exportTrace("p1").pressureAt(0), 0.0)
  }

  @Test
  fun test18_nonMonotonicTimestampRejection() {
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 10,
      initialProbes = listOf(AcousticProbeConfig("p1", "P1", 0.50)),
    )
    recorder.start()
    assertEquals(AcousticRecordStatus.RECORDED, recorder.recordRawMeasurementsForTest(0.010, 5, doubleArrayOf(5.0), doubleArrayOf(1.0)).status)
    assertEquals(AcousticRecordStatus.REJECTED_NON_MONOTONIC_TIMESTAMP, recorder.recordRawMeasurementsForTest(0.008, 4, doubleArrayOf(9.0), doubleArrayOf(1.0)).status)
    assertEquals(1, recorder.sampleCount("p1"))
    assertEquals(0.010, recorder.lastRecordedTimeSeconds!!, 0.0)
  }

  @Test
  fun test19_invalidNumericalMeasurementsRejectedAtomically() {
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 10,
      initialProbes = listOf(
        AcousticProbeConfig("p1", "Good", 0.4),
        AcousticProbeConfig("p2", "Bad", 0.8),
      ),
    )
    recorder.start()
    assertEquals(
      AcousticRecordStatus.RECORDED,
      recorder.recordRawMeasurementsForTest(0.0, 0, doubleArrayOf(1.0, 2.0), doubleArrayOf(0.5, 0.5)).status,
    )
    // Second probe has NaN -> BOTH probes must remain unchanged!
    assertEquals(
      AcousticRecordStatus.REJECTED_NON_FINITE_MEASUREMENT,
      recorder.recordRawMeasurementsForTest(0.001, 1, doubleArrayOf(10.0, Double.NaN), doubleArrayOf(1.0, 1.0)).status,
    )
    // Overflow intensity p*u -> rejected atomically!
    assertEquals(
      AcousticRecordStatus.REJECTED_NON_FINITE_MEASUREMENT,
      recorder.recordRawMeasurementsForTest(0.002, 2, doubleArrayOf(1e200, 1e200), doubleArrayOf(1.0, 1e200)).status,
    )
    assertEquals(1, recorder.sampleCount("p1"))
    assertEquals(1, recorder.sampleCount("p2"))
    assertEquals(0.0, recorder.lastRecordedTimeSeconds!!, 0.0)
    assertEquals(1.0, recorder.exportTrace("p1").pressureAt(0), 0.0)
    assertEquals(2.0, recorder.exportTrace("p2").pressureAt(0), 0.0)
  }

  @Test
  fun test20_emptyRecordingAnalysisBehavior() {
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 8,
      initialProbes = listOf(AcousticProbeConfig("empty", "Empty", 0.5)),
    )
    val result = AcousticProbeAnalysis.analyze(recorder.exportTrace("empty"))
    assertTrue(result is AcousticProbeAnalysisResult.Empty)

    val arrResult = AcousticProbeAnalysis.analyzeArrays(
      DoubleArray(0), DoubleArray(0), DoubleArray(0), DoubleArray(0),
    )
    assertTrue(arrResult is AcousticProbeAnalysisResult.Empty)
  }

  @Test
  fun test21_pressureStatistics() {
    val t = doubleArrayOf(0.0, 0.1, 0.2, 0.3)
    val p = doubleArrayOf(-6.0, 2.0, 4.0, -4.0)
    val u = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
    val intensity = doubleArrayOf(0.0, 0.0, 0.0, 0.0)

    val res = AcousticProbeAnalysis.analyzeArrays(t, p, u, intensity) as AcousticProbeAnalysisResult.Computed
    val s = res.statistics
    assertEquals(4, s.sampleCount)
    assertEquals(0.3, s.durationSeconds, 1e-12)
    assertEquals(-6.0, s.minPressurePa, 1e-12)
    assertEquals(4.0, s.maxPressurePa, 1e-12)
    assertEquals(6.0, s.peakAbsPressurePa, 1e-12)
    assertEquals(-1.0, s.meanPressurePa, 1e-12)
    assertEquals(sqrt((36.0 + 4.0 + 16.0 + 16.0) / 4.0), s.rmsPressurePa, 1e-12)
  }

  @Test
  fun test22_velocityStatistics() {
    val t = doubleArrayOf(0.0, 0.1, 0.2, 0.3)
    val p = doubleArrayOf(1.0, 1.0, 1.0, 1.0)
    val u = doubleArrayOf(-3.5, 0.5, 2.0, -1.0)
    val intensity = doubleArrayOf(-3.5, 0.5, 2.0, -1.0)

    val s = (AcousticProbeAnalysis.analyzeArrays(t, p, u, intensity) as AcousticProbeAnalysisResult.Computed).statistics
    assertEquals(-3.5, s.minVelocityMPerS, 1e-12)
    assertEquals(2.0, s.maxVelocityMPerS, 1e-12)
    assertEquals(3.5, s.peakAbsVelocityMPerS, 1e-12)
  }

  @Test
  fun test23_acousticIntensityStatistics() {
    val t = doubleArrayOf(0.0, 0.01, 0.02, 0.03)
    val p = doubleArrayOf(10.0, -10.0, 20.0, -5.0)
    val u = doubleArrayOf(2.0, 1.0, 3.0, -2.0)
    val intensity = DoubleArray(4) { p[it] * u[it] } // [20, -10, 60, 10]

    val s = (AcousticProbeAnalysis.analyzeArrays(t, p, u, intensity) as AcousticProbeAnalysisResult.Computed).statistics
    assertEquals(20.0, s.meanIntensityWPerM2, 1e-12)
    assertEquals(60.0, s.peakPositiveIntensityWPerM2, 1e-12)
    assertEquals(-10.0, s.peakNegativeIntensityWPerM2, 1e-12)

    // Non-finite input must be rejected explicitly by analysis.
    expectIllegalArgument {
      AcousticProbeAnalysis.analyzeArrays(t, doubleArrayOf(1.0, Double.NaN, 2.0, 3.0), u, intensity)
    }
  }

  @Test
  fun test24_deterministicRepeatedRecordings() {
    fun runOnce(): AcousticProbeTrace {
      val params = nonuniformDuct()
      val engine = LayeredRelaxationWaveEngine(params, pulseState(params))
      val recorder = AcousticProbeRecorder(
        sampleCapacityPerProbe = 16,
        initialProbes = listOf(AcousticProbeConfig("probe", "Probe", 1.12)),
        parameters = params,
      )
      recorder.start()
      repeat(12) {
        recorder.record(engine.snapshot())
        engine.step(2e-5)
      }
      return recorder.exportTrace("probe")
    }
    val a = runOnce()
    val b = runOnce()
    assertArrayEquals(a.timesCopy(), b.timesCopy(), 0.0)
    assertArrayEquals(a.pressuresCopy(), b.pressuresCopy(), 0.0)
    assertArrayEquals(a.velocitiesCopy(), b.velocitiesCopy(), 0.0)
    assertArrayEquals(a.intensitiesCopy(), b.intensitiesCopy(), 0.0)
  }

  @Test
  fun test25_recordingDoesNotMutateSnapshotOrEngineState() {
    val params = nonuniformDuct()
    val engine = LayeredRelaxationWaveEngine(params, pulseState(params))
    repeat(10) { engine.step(2e-5) }
    val snap = engine.snapshot()
    val pBefore = snap.pressureCopy()
    val uBefore = snap.velocityCopy()
    val eBefore = snap.energy
    val engPBefore = engine.pressureCopy()
    val engUBefore = engine.velocityCopy()

    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 8,
      initialProbes = listOf(
        AcousticProbeConfig("a", "A", 0.0),
        AcousticProbeConfig("b", "B", 1.0),
        AcousticProbeConfig("c", "C", 2.8),
      ),
      parameters = params,
    )
    recorder.start()
    assertTrue(recorder.record(snap).recorded)

    // Mutate exported trace arrays — internal recorder buffers and snapshot must stay untouched.
    val exported = recorder.exportTrace("b")
    val mutated = exported.pressuresCopy()
    mutated[0] = 999999.0
    assertEquals(exported.pressureAt(0), recorder.exportTrace("b").pressureAt(0), 0.0)

    assertArrayEquals(pBefore, snap.pressureCopy(), 0.0)
    assertArrayEquals(uBefore, snap.velocityCopy(), 0.0)
    assertEquals(eBefore, snap.energy)
    assertArrayEquals(engPBefore, engine.pressureCopy(), 0.0)
    assertArrayEquals(engUBefore, engine.velocityCopy(), 0.0)
  }

  @Test
  fun test26_boundaryPressureRulesForRigidOpenAndRadiatingEnds() {
    val rigidParams = nonuniformDuct(RelaxationAcousticBoundaryConditions.RIGID_RIGID)
    val openParams = nonuniformDuct(RelaxationAcousticBoundaryConditions.OPEN_OPEN)
    val radParams = nonuniformDuct(RelaxationAcousticBoundaryConditions.RADIATING_RADIATING)

    val rigidEngine = LayeredRelaxationWaveEngine(rigidParams, pulseState(rigidParams))
    val openEngine = LayeredRelaxationWaveEngine(openParams, pulseState(openParams))
    val radEngine = LayeredRelaxationWaveEngine(radParams, pulseState(radParams))
    repeat(30) {
      rigidEngine.step(2e-5)
      openEngine.step(2e-5)
      radEngine.step(2e-5)
    }

    val rigidSnap = rigidEngine.snapshot()
    val openSnap = openEngine.snapshot()
    val radSnap = radEngine.snapshot()

    val gRigid = AcousticProbeInterpolator.resolveGeometry(
      AcousticProbeConfig("e0", "Left edge", 0.0),
      rigidSnap.cellCentersCopy(), rigidSnap.facePositionsCopy(), rigidSnap.regions, rigidSnap.interfaces, rigidSnap.boundaryConditions,
    )
    assertEquals(AcousticBoundaryPressureRule.RIGID_ZERO_GRADIENT, gRigid.pressureBoundaryRule)
    assertEquals(rigidSnap.pressureAt(0), AcousticProbeInterpolator.interpolatePressure(gRigid, rigidSnap), 0.0)

    val gOpen = AcousticProbeInterpolator.resolveGeometry(
      AcousticProbeConfig("e0", "Left edge", 0.0),
      openSnap.cellCentersCopy(), openSnap.facePositionsCopy(), openSnap.regions, openSnap.interfaces, openSnap.boundaryConditions,
    )
    assertEquals(AcousticBoundaryPressureRule.OPEN_ZERO_PRESSURE, gOpen.pressureBoundaryRule)
    assertEquals(0.0, AcousticProbeInterpolator.interpolatePressure(gOpen, openSnap), 0.0)

    val gRad = AcousticProbeInterpolator.resolveGeometry(
      AcousticProbeConfig("e0", "Left edge", 0.0),
      radSnap.cellCentersCopy(), radSnap.facePositionsCopy(), radSnap.regions, radSnap.interfaces, radSnap.boundaryConditions,
    )
    assertEquals(AcousticBoundaryPressureRule.RADIATING_CHARACTERISTIC_FACE, gRad.pressureBoundaryRule)
    assertEquals(
      -radSnap.leftRadiationImpedancePaSPerM * radSnap.velocityAt(0),
      AcousticProbeInterpolator.interpolatePressure(gRad, radSnap),
      1e-12,
    )
  }

  @Test
  fun test27_replaceProbePositionClearsOnlyThatProbeAndExtremeRmsIsStable() {
    val params = nonuniformDuct()
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 4,
      initialProbes = listOf(
        AcousticProbeConfig("p1", "One", 0.5),
        AcousticProbeConfig("p2", "Two", 1.2),
      ),
      parameters = params,
    )
    recorder.start()
    recorder.recordRawMeasurementsForTest(0.0, 0, doubleArrayOf(10.0, 20.0), doubleArrayOf(1.0, 1.0))

    // Label-only update preserves recorded sample.
    recorder.replaceProbe(AcousticProbeConfig("p1", "One Renamed", 0.5))
    assertEquals(1, recorder.sampleCount("p1"))
    // Moving p1 clears only p1; p2 keeps its sample untouched.
    recorder.replaceProbe(AcousticProbeConfig("p1", "One Moved", 0.75))
    assertEquals(0, recorder.sampleCount("p1"))
    assertEquals(1, recorder.sampleCount("p2"))

    // Peak-scaled RMS must not overflow on 1e200 Pa synthetic test arrays.
    val big = doubleArrayOf(1e200, -1e200)
    val s = (AcousticProbeAnalysis.analyzeArrays(doubleArrayOf(0.0, 1.0), big, doubleArrayOf(0.0, 0.0), doubleArrayOf(0.0, 0.0)) as AcousticProbeAnalysisResult.Computed).statistics
    assertTrue(s.rmsPressurePa.isFinite())
    assertEquals(1e200, s.rmsPressurePa, 1e186)

    // Mismatched geometry snapshot rejected cleanly.
    val otherParams = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(AcousticRelaxationMaterial.lossless(1.2, 340.0), 2.0),
      interiorLayers = emptyList(),
      rightReference = LayeredRelaxationReferenceBuffer(AcousticRelaxationMaterial.lossless(1.2, 340.0), 2.0),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = 25,
      interiorLayerCellCounts = emptyList(),
      rightBufferCellCount = 25,
    )
    val otherSnap = LayeredRelaxationWaveEngine(otherParams, LayeredRelaxationInitialState.equilibrium(otherParams)).snapshot()
    assertEquals(AcousticRecordStatus.REJECTED_INVALID_INPUT, recorder.record(otherSnap).status)
    assertNotNull(recorder.probeLocation("p2"))
  }
}
