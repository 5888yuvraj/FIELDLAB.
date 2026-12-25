package com.example.physics.acoustics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Focused Stage 7C qualification tests covering boundary symmetry, interface neighborhoods,
 * unbound recorder semantics, defensive trace exports, and numerical analysis edge cases.
 */
class AcousticProbeStage7CQualificationTest {

  private fun nonuniformDuct(
    bc: RelaxationAcousticBoundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
  ): LayeredRelaxationDuctParameters {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, label = "Air")
    val core = AcousticRelaxationMaterial.singleRelaxation(
      densityKgPerM3 = 4.0,
      relaxedSoundSpeedMPerS = 500.0,
      strength = 0.25,
      relaxationTimeSeconds = 8.0e-4,
      label = "Core",
    )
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

  private fun rightPulse(params: LayeredRelaxationDuctParameters): LayeredRelaxationInitialState =
    LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      parameters = params,
      amplitudePa = 25.0,
      centerMeters = params.totalComputationalLengthMeters - 0.35,
      widthMeters = 0.10,
      sourceRegionIndex = 2,
      useUnrelaxedImpedance = true,
    )

  private fun leftPulse(params: LayeredRelaxationDuctParameters): LayeredRelaxationInitialState =
    LayeredRelaxationInitialState.leftTravelingGaussianPulse(
      parameters = params,
      amplitudePa = 25.0,
      centerMeters = 0.35,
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
  fun rightBoundaryRulesMatchStage7AEquationsAndIntensity() {
    val rigidParams = nonuniformDuct(RelaxationAcousticBoundaryConditions.RIGID_RIGID)
    val openParams = nonuniformDuct(RelaxationAcousticBoundaryConditions.OPEN_OPEN)
    val radParams = nonuniformDuct(RelaxationAcousticBoundaryConditions.RADIATING_RADIATING)

    val rigidEngine = LayeredRelaxationWaveEngine(rigidParams, rightPulse(rigidParams))
    val openEngine = LayeredRelaxationWaveEngine(openParams, rightPulse(openParams))
    val radEngine = LayeredRelaxationWaveEngine(radParams, rightPulse(radParams))
    repeat(60) {
      rigidEngine.step(2e-5)
      openEngine.step(2e-5)
      radEngine.step(2e-5)
    }

    val rightX = rigidParams.totalComputationalLengthMeters
    val rigidSnap = rigidEngine.snapshot()
    val openSnap = openEngine.snapshot()
    val radSnap = radEngine.snapshot()

    val gRigid = AcousticProbeInterpolator.resolveGeometry(
      AcousticProbeConfig("r_rigid", "Right Rigid", rightX),
      rigidSnap.cellCentersCopy(), rigidSnap.facePositionsCopy(), rigidSnap.regions, rigidSnap.interfaces, rigidSnap.boundaryConditions,
    )
    assertTrue(gRigid.location.isAtRightDomainBoundary)
    assertEquals(1.2, gRigid.location.localCoordinateInRegionMeters, 1e-12)
    assertEquals(AcousticBoundaryPressureRule.RIGID_ZERO_GRADIENT, gRigid.pressureBoundaryRule)
    val (pr, ur, ir) = AcousticProbeInterpolator.sample(gRigid, rigidSnap)
    assertEquals(rigidSnap.pressureAt(rigidSnap.cellCount - 1), pr, 0.0)
    assertEquals(0.0, ur, 0.0)
    assertEquals(rigidSnap.intensityAt(rigidSnap.cellCount), ir, 0.0)

    val gOpen = AcousticProbeInterpolator.resolveGeometry(
      AcousticProbeConfig("r_open", "Right Open", rightX),
      openSnap.cellCentersCopy(), openSnap.facePositionsCopy(), openSnap.regions, openSnap.interfaces, openSnap.boundaryConditions,
    )
    assertEquals(AcousticBoundaryPressureRule.OPEN_ZERO_PRESSURE, gOpen.pressureBoundaryRule)
    val (po, _, io) = AcousticProbeInterpolator.sample(gOpen, openSnap)
    assertEquals(0.0, po, 0.0)
    assertEquals(openSnap.intensityAt(openSnap.cellCount), io, 0.0)

    val gRad = AcousticProbeInterpolator.resolveGeometry(
      AcousticProbeConfig("r_rad", "Right Radiating", rightX),
      radSnap.cellCentersCopy(), radSnap.facePositionsCopy(), radSnap.regions, radSnap.interfaces, radSnap.boundaryConditions,
    )
    assertEquals(AcousticBoundaryPressureRule.RADIATING_CHARACTERISTIC_FACE, gRad.pressureBoundaryRule)
    val (pRad, uRad, iRad) = AcousticProbeInterpolator.sample(gRad, radSnap)
    assertTrue(uRad > 0.0)
    assertEquals(radSnap.rightRadiationImpedancePaSPerM * uRad, pRad, 1e-12)
    assertEquals(radSnap.intensityAt(radSnap.cellCount), iRad, 1e-12)
  }

  @Test
  fun leftRadiatingBoundaryIntensityMatchesSnapshot() {
    val radParams = nonuniformDuct(RelaxationAcousticBoundaryConditions.RADIATING_RADIATING)
    val engine = LayeredRelaxationWaveEngine(radParams, leftPulse(radParams))
    repeat(60) { engine.step(2e-5) }
    val snap = engine.snapshot()

    val gLeft = AcousticProbeInterpolator.resolveGeometry(
      AcousticProbeConfig("l_rad", "Left Radiating", 0.0),
      snap.cellCentersCopy(), snap.facePositionsCopy(), snap.regions, snap.interfaces, snap.boundaryConditions,
    )
    assertTrue(gLeft.location.isAtLeftDomainBoundary)
    assertEquals(0.0, gLeft.location.localCoordinateInRegionMeters, 0.0)
    val (p, u, intensity) = AcousticProbeInterpolator.sample(gLeft, snap)
    assertTrue(u < 0.0)
    assertEquals(-snap.leftRadiationImpedancePaSPerM * u, p, 1e-12)
    assertEquals(snap.intensityAt(0), intensity, 1e-12)
    assertTrue(intensity < 0.0)
  }

  @Test
  fun interfaceNeighborhoodAndLocalCoordinatesRemainExact() {
    val params = nonuniformDuct()
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 4,
      initialProbes = listOf(
        AcousticProbeConfig("just_left", "Left Side", 0.995),
        AcousticProbeConfig("at_iface", "Interface", 1.0),
        AcousticProbeConfig("just_right", "Right Side", 1.005),
      ),
      parameters = params,
    )
    val leftLoc = recorder.probeLocation("just_left")!!
    val ifaceLoc = recorder.probeLocation("at_iface")!!
    val rightLoc = recorder.probeLocation("just_right")!!

    assertEquals(0, leftLoc.regionIndex)
    assertFalse(leftLoc.isAtMaterialInterface)
    assertEquals(0.995, leftLoc.localCoordinateInRegionMeters, 1e-12)

    assertEquals(1, ifaceLoc.regionIndex)
    assertTrue(ifaceLoc.isAtMaterialInterface)
    assertEquals(0, ifaceLoc.interfaceIndex)
    assertEquals(0.0, ifaceLoc.localCoordinateInRegionMeters, 0.0)

    assertEquals(1, rightLoc.regionIndex)
    assertFalse(rightLoc.isAtMaterialInterface)
    assertEquals(0.005, rightLoc.localCoordinateInRegionMeters, 1e-12)
  }

  @Test
  fun sampleAtAndExportAllTracesAreBoundsCheckedAndDefensive() {
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 4,
      initialProbes = listOf(
        AcousticProbeConfig("first", "First", 0.2),
        AcousticProbeConfig("second", "Second", 0.8),
      ),
    )
    recorder.start()
    assertTrue(
      recorder.recordRawMeasurementsForTest(
        timeSeconds = 0.001,
        stepCount = 1,
        pressuresPa = doubleArrayOf(3.0, -4.0),
        velocitiesMPerS = doubleArrayOf(0.5, 2.0),
      ).recorded,
    )
    assertTrue(
      recorder.recordRawMeasurementsForTest(
        timeSeconds = 0.007,
        stepCount = 7,
        pressuresPa = doubleArrayOf(5.0, -6.0),
        velocitiesMPerS = doubleArrayOf(1.0, -1.0),
      ).recorded,
    )

    val all = recorder.exportAllTraces()
    assertEquals(listOf("first", "second"), all.map { it.probe.id })
    assertEquals(AcousticProbeSample(0.001, 3.0, 0.5, 1.5), all[0].sampleAt(0))
    assertEquals(AcousticProbeSample(0.007, -6.0, -1.0, 6.0), all[1].sampleAt(1))
    expectIllegalArgument { all[0].sampleAt(-1) }
    expectIllegalArgument { all[0].sampleAt(2) }

    val copy = all[0].timesCopy()
    copy[0] = 42.0
    assertEquals(0.001, recorder.exportTrace("first").timeAt(0), 0.0)
  }

  @Test
  fun unboundRecorderRejectsSnapshotsWithoutFabricatingGeometryAndRespectsDisabledProbes() {
    val params = nonuniformDuct()
    val snap = LayeredRelaxationWaveEngine(params, LayeredRelaxationInitialState.equilibrium(params)).snapshot()
    val recorder = AcousticProbeRecorder(
      sampleCapacityPerProbe = 4,
      initialProbes = listOf(
        AcousticProbeConfig("a", "A", 0.2, enabled = true),
        AcousticProbeConfig("b", "B", 0.4, enabled = false),
      ),
    )
    assertNull(recorder.probeLocation("a"))
    recorder.start()

    assertEquals(AcousticRecordStatus.REJECTED_INVALID_INPUT, recorder.record(snap).status)
    // Mismatched array length (2 instead of 1 enabled probe) rejected cleanly.
    assertEquals(
      AcousticRecordStatus.REJECTED_INVALID_INPUT,
      recorder.recordRawMeasurementsForTest(0.0, 0, doubleArrayOf(1.0, 2.0), doubleArrayOf(1.0, 1.0)).status,
    )
    // Single entry targets only enabled probe "a".
    val ok = recorder.recordRawMeasurementsForTest(0.0, 0, doubleArrayOf(7.0), doubleArrayOf(2.0))
    assertEquals(AcousticRecordStatus.RECORDED, ok.status)
    assertEquals(1, ok.recordedProbeCount)
    assertEquals(1, recorder.sampleCount("a"))
    assertEquals(0, recorder.sampleCount("b"))
  }

  @Test
  fun analyzeArraysRejectsInvalidInputsAndStaysStableAcrossExtremeMagnitudes() {
    val t = doubleArrayOf(0.0, 0.1, 0.2)
    val p = doubleArrayOf(1.0, 2.0, 3.0)
    val u = doubleArrayOf(0.5, 0.5, 0.5)
    val i = doubleArrayOf(0.5, 1.0, 1.5)

    expectIllegalArgument { AcousticProbeAnalysis.analyzeArrays(doubleArrayOf(0.0, 0.1), p, u, i) }
    expectIllegalArgument { AcousticProbeAnalysis.analyzeArrays(doubleArrayOf(0.0, 0.2, 0.1), p, u, i) }
    expectIllegalArgument { AcousticProbeAnalysis.analyzeArrays(doubleArrayOf(0.0, Double.NaN, 0.2), p, u, i) }
    expectIllegalArgument { AcousticProbeAnalysis.analyzeArrays(t, p, doubleArrayOf(0.5, Double.POSITIVE_INFINITY, 0.5), i) }
    expectIllegalArgument { AcousticProbeAnalysis.analyzeArrays(t, p, u, doubleArrayOf(0.5, Double.NEGATIVE_INFINITY, 0.5)) }

    val tiny = doubleArrayOf(1e-180, -1e-180, 1e-180)
    val tinyStats = (AcousticProbeAnalysis.analyzeArrays(t, tiny, doubleArrayOf(0.0, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 0.0))
      as AcousticProbeAnalysisResult.Computed).statistics
    assertEquals(1e-180, tinyStats.rmsPressurePa, 1e-194)

    val huge = doubleArrayOf(1e308, 1e308, 1e308)
    val hugeStats = (AcousticProbeAnalysis.analyzeArrays(t, huge, doubleArrayOf(0.0, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 0.0))
      as AcousticProbeAnalysisResult.Computed).statistics
    assertTrue(hugeStats.meanPressurePa.isFinite())
    assertEquals(1e308, hugeStats.meanPressurePa, 1e294)
    assertTrue(hugeStats.rmsPressurePa.isFinite())
    assertEquals(1e308, hugeStats.rmsPressurePa, 1e294)
  }
}
