package com.example.ui.acoustics

import com.example.physics.acoustics.AcousticProbeAnalysisResult
import com.example.physics.acoustics.AcousticProbeConfig
import com.example.physics.acoustics.AcousticRecordStatus
import com.example.physics.acoustics.AcousticRecorderState
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInitialState
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.LayeredRelaxationWaveEngine
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LayeredTimeDomainProbeCoordinatorTest {

  private fun createParameters(
    leftLength: Double = 1.2,
    interiorLength: Double = 0.6,
    rightLength: Double = 1.2,
    leftCells: Int = 60,
    interiorCells: Int = 30,
    rightCells: Int = 60,
    boundaryConditions: RelaxationAcousticBoundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
  ): LayeredRelaxationDuctParameters {
    val air = AcousticRelaxationMaterial.lossless(
      densityKgPerM3 = 1.2,
      soundSpeedMPerS = 340.0,
      label = "Air",
    )
    val slab = AcousticRelaxationMaterial.singleRelaxation(
      densityKgPerM3 = 4.8,
      relaxedSoundSpeedMPerS = 500.0,
      strength = 0.2,
      relaxationTimeSeconds = 2.0e-4,
      label = "Slab",
    )
    return LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, bufferLengthMeters = leftLength, label = "Left"),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(slab, thicknessMeters = interiorLength, label = "Slab")),
      rightReference = LayeredRelaxationReferenceBuffer(air, bufferLengthMeters = rightLength, label = "Right"),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = leftCells,
      interiorLayerCellCounts = listOf(interiorCells),
      rightBufferCellCount = rightCells,
      boundaryConditions = boundaryConditions,
    )
  }

  private fun createEngine(params: LayeredRelaxationDuctParameters): LayeredRelaxationWaveEngine {
    val pulseCenter = (params.leftReference.bufferLengthMeters * 0.5).coerceAtLeast(0.35)
    val state = LayeredRelaxationInitialState.rightTravelingGaussianPulse(
      parameters = params,
      amplitudePa = 20.0,
      centerMeters = pulseCenter,
      widthMeters = 0.08,
      sourceRegionIndex = 0,
      useUnrelaxedImpedance = true,
    )
    return LayeredRelaxationWaveEngine(params, state)
  }

  @Test
  fun initialState_isStoppedEmptyAndExposesConfiguredTelemetry() {
    val params = createParameters()
    val coordinator = LayeredTimeDomainProbeCoordinator(
      initialParameters = params,
      sampleCapacityPerProbe = 32,
      initialMinSampleIntervalSeconds = 1e-5,
    )

    val state = coordinator.uiState.value
    assertEquals(params.totalComputationalLengthMeters, state.domainLengthMeters, 0.0)
    assertEquals(1L, state.geometryGeneration)
    assertEquals(AcousticRecorderState.STOPPED, state.recorderState)
    assertTrue(state.probes.isEmpty())
    assertNull(state.selectedProbeId)
    assertFalse(state.hasUnresolvedProbes)
    assertNull(state.errorMessage)
    assertTrue(state.validationIssues.isEmpty())
    assertTrue(state.warnings.isEmpty())
    assertEquals(32, state.telemetry.sampleCapacityPerProbe)
    assertEquals(1e-5, state.telemetry.minSampleIntervalSeconds, 0.0)
    assertEquals(0, state.telemetry.totalRegisteredProbeCount)
    assertEquals(0, state.telemetry.boundProbeCount)
    assertEquals(0, state.telemetry.activeProbeCount)
    assertEquals(0, state.telemetry.unresolvedProbeCount)
    assertEquals(0L, state.telemetry.exportCount)
    assertNull(state.telemetry.lastRecordedTimeSeconds)
  }

  @Test
  fun addAndRemoveProbes_preserveIndependentTracesAndSelection() {
    val params = createParameters()
    val engine = createEngine(params)
    val coordinator = LayeredTimeDomainProbeCoordinator(params, sampleCapacityPerProbe = 16)

    assertTrue(coordinator.addProbe(AcousticProbeConfig("p1", "Left Buf", 0.6)).isValid)
    assertTrue(coordinator.addProbe(AcousticProbeConfig("p2", "Interface", 1.2)).isValid)
    assertTrue(coordinator.addProbe(AcousticProbeConfig("p3", "Right Buf", 2.4)).isValid)

    val afterAdd = coordinator.uiState.value
    assertEquals(3, afterAdd.probes.size)
    assertEquals("p1", afterAdd.selectedProbeId)
    assertTrue(afterAdd.probes[0].location!!.isReferenceBuffer)
    assertTrue(afterAdd.probes[1].location!!.isAtMaterialInterface)
    assertTrue(afterAdd.probes[2].location!!.isReferenceBuffer)

    coordinator.startRecording()
    assertEquals(AcousticRecordStatus.RECORDED, coordinator.recordSnapshot(engine.snapshot()).status)
    assertTrue(engine.step(2e-5))
    assertEquals(AcousticRecordStatus.RECORDED, coordinator.recordSnapshot(engine.snapshot()).status)

    // Remove middle probe; outer probes keep their samples intact.
    assertTrue(coordinator.selectProbe("p2"))
    assertTrue(coordinator.removeProbe("p2"))

    val afterRemove = coordinator.uiState.value
    assertEquals(listOf("p1", "p3"), afterRemove.probes.map { it.id })
    assertEquals("p1", afterRemove.selectedProbeId)
    assertEquals(2, afterRemove.probes[0].sampleCount)
    assertEquals(2, afterRemove.probes[1].sampleCount)
    assertNull(coordinator.getCachedTrace("p2"))
  }

  @Test
  fun moveProbe_clearsOnlyMovedProbeSamplesWithoutMixingLocations() {
    val params = createParameters()
    val engine = createEngine(params)
    val coordinator = LayeredTimeDomainProbeCoordinator(params, sampleCapacityPerProbe = 16)

    assertTrue(coordinator.addProbe(AcousticProbeConfig("p1", "Source", 0.6)).isValid)
    assertTrue(coordinator.addProbe(AcousticProbeConfig("p2", "Slab", 1.5)).isValid)
    coordinator.startRecording()
    assertTrue(coordinator.recordSnapshot(engine.snapshot()).recorded)
    assertTrue(engine.step(2e-5))
    assertTrue(coordinator.recordSnapshot(engine.snapshot()).recorded)

    val p2TimesBefore = coordinator.getCachedTrace("p2")!!.timesCopy()
    val p2PressuresBefore = coordinator.getCachedTrace("p2")!!.pressuresCopy()

    // Moving p1 clears only p1; p2 stays untouched.
    assertTrue(coordinator.moveProbe("p1", 0.85).isValid)
    val afterMove = coordinator.uiState.value
    val p1 = afterMove.probes.first { it.id == "p1" }
    val p2 = afterMove.probes.first { it.id == "p2" }
    assertEquals(0.85, p1.positionMeters, 0.0)
    assertEquals(0, p1.sampleCount)
    assertEquals(AcousticProbeAnalysisResult.Empty, p1.analysisResult)
    assertEquals(2, p2.sampleCount)
    assertArrayEquals(p2TimesBefore, p2.cachedTrace!!.timesCopy(), 0.0)
    assertArrayEquals(p2PressuresBefore, p2.cachedTrace.pressuresCopy(), 0.0)

    // Subsequent snapshot records at the new p1 coordinate without mixing old data.
    assertTrue(engine.step(2e-5))
    assertTrue(coordinator.recordSnapshot(engine.snapshot()).recorded)
    val p1Trace = coordinator.getCachedTrace("p1")!!
    assertEquals(1, p1Trace.sampleCount)
    assertEquals(engine.snapshot().timeSeconds, p1Trace.timeAt(0), 0.0)
  }

  @Test
  fun enableAndDisableProbe_skipsSamplingAndPreservesExistingSamples() {
    val params = createParameters()
    val engine = createEngine(params)
    val coordinator = LayeredTimeDomainProbeCoordinator(params, sampleCapacityPerProbe = 16)

    assertTrue(coordinator.addProbe(AcousticProbeConfig("p1", "P1", 0.6)).isValid)
    assertTrue(coordinator.addProbe(AcousticProbeConfig("p2", "P2", 1.5)).isValid)
    coordinator.startRecording()

    assertTrue(coordinator.recordSnapshot(engine.snapshot()).recorded)
    assertTrue(coordinator.setProbeEnabled("p1", false).isValid)
    assertEquals(1, coordinator.uiState.value.telemetry.activeProbeCount)

    assertTrue(engine.step(2e-5))
    val res = coordinator.recordSnapshot(engine.snapshot())
    assertEquals(AcousticRecordStatus.RECORDED, res.status)
    assertEquals(1, res.recordedProbeCount)
    assertEquals(1, coordinator.getCachedTrace("p1")!!.sampleCount)
    assertEquals(2, coordinator.getCachedTrace("p2")!!.sampleCount)

    // Disable all probes -> timestamp gate is not consumed.
    assertTrue(coordinator.setProbeEnabled("p2", false).isValid)
    assertTrue(engine.step(2e-5))
    assertEquals(
      AcousticRecordStatus.IGNORED_NO_ACTIVE_PROBES,
      coordinator.recordSnapshot(engine.snapshot()).status,
    )

    // Re-enable p1 -> records next snapshot alongside preserved earlier sample.
    assertTrue(coordinator.setProbeEnabled("p1", true).isValid)
    assertTrue(engine.step(2e-5))
    assertEquals(AcousticRecordStatus.RECORDED, coordinator.recordSnapshot(engine.snapshot()).status)
    assertEquals(2, coordinator.getCachedTrace("p1")!!.sampleCount)
  }

  @Test
  fun recordingLifecycle_startPauseResumeStopAndSimulationTimestamps() {
    val params = createParameters()
    val engine = createEngine(params)
    val coordinator = LayeredTimeDomainProbeCoordinator(params, sampleCapacityPerProbe = 16)
    assertTrue(coordinator.addProbe(AcousticProbeConfig("p1", "P1", 0.6)).isValid)

    // Stopped ignores snapshots.
    assertEquals(
      AcousticRecordStatus.IGNORED_NOT_RECORDING,
      coordinator.recordSnapshot(engine.snapshot()).status,
    )
    assertEquals(0, coordinator.getCachedTrace("p1")!!.sampleCount)

    coordinator.startRecording()
    assertEquals(AcousticRecorderState.RECORDING, coordinator.recorderState)
    val s0 = engine.snapshot()
    assertEquals(AcousticRecordStatus.RECORDED, coordinator.recordSnapshot(s0).status)

    coordinator.pauseRecording()
    assertEquals(AcousticRecorderState.PAUSED, coordinator.recorderState)
    assertTrue(engine.step(2e-5))
    assertEquals(
      AcousticRecordStatus.IGNORED_NOT_RECORDING,
      coordinator.recordSnapshot(engine.snapshot()).status,
    )

    coordinator.resumeRecording()
    assertEquals(AcousticRecorderState.RECORDING, coordinator.recorderState)
    assertTrue(engine.step(2e-5))
    val s2 = engine.snapshot()
    assertEquals(AcousticRecordStatus.RECORDED, coordinator.recordSnapshot(s2).status)

    coordinator.stopRecording()
    assertEquals(AcousticRecorderState.STOPPED, coordinator.recorderState)
    assertTrue(engine.step(2e-5))
    assertEquals(
      AcousticRecordStatus.IGNORED_NOT_RECORDING,
      coordinator.recordSnapshot(engine.snapshot()).status,
    )

    val trace = coordinator.getCachedTrace("p1")!!
    assertEquals(2, trace.sampleCount)
    assertEquals(s0.timeSeconds, trace.timeAt(0), 0.0)
    assertEquals(s2.timeSeconds, trace.timeAt(1), 0.0)
  }

  @Test
  fun staleNonMonotonicAndMinInterval_preserveCachedStateWithoutCorruption() {
    val params = createParameters()
    val engine = createEngine(params)
    val coordinator = LayeredTimeDomainProbeCoordinator(
      initialParameters = params,
      sampleCapacityPerProbe = 16,
      initialMinSampleIntervalSeconds = 3.0e-5,
    )
    assertTrue(coordinator.addProbe(AcousticProbeConfig("p1", "P1", 0.6)).isValid)
    coordinator.startRecording()

    val s0 = engine.snapshot()
    assertEquals(AcousticRecordStatus.RECORDED, coordinator.recordSnapshot(s0).status)
    val exportsAfterFirst = coordinator.totalExportCount

    // Duplicate timestamp rejected cleanly.
    assertEquals(AcousticRecordStatus.REJECTED_STALE_TIMESTAMP, coordinator.recordSnapshot(s0).status)
    assertEquals(exportsAfterFirst, coordinator.totalExportCount)

    // Smaller elapsed interval than minSampleInterval skipped cleanly.
    assertTrue(engine.step(1.0e-5))
    assertEquals(
      AcousticRecordStatus.SKIPPED_MIN_INTERVAL,
      coordinator.recordSnapshot(engine.snapshot()).status,
    )
    assertEquals(exportsAfterFirst, coordinator.totalExportCount)

    // Advance beyond interval -> recorded.
    assertTrue(engine.step(3.0e-5))
    val s2 = engine.snapshot()
    assertEquals(AcousticRecordStatus.RECORDED, coordinator.recordSnapshot(s2).status)
    val exportsAfterSecond = coordinator.totalExportCount
    assertTrue(exportsAfterSecond > exportsAfterFirst)

    // Earlier snapshot timestamp rejected as non-monotonic without altering cached trace.
    assertEquals(
      AcousticRecordStatus.REJECTED_NON_MONOTONIC_TIMESTAMP,
      coordinator.recordSnapshot(s0).status,
    )
    assertEquals(exportsAfterSecond, coordinator.totalExportCount)
    assertEquals(2, coordinator.getCachedTrace("p1")!!.sampleCount)
    assertEquals(s2.timeSeconds, coordinator.uiState.value.telemetry.lastRecordedTimeSeconds!!, 0.0)
  }

  @Test
  fun geometryReplacement_preservesValidProbesRetainsOutOfDomainUnresolvedAndNeverAutoResumes() {
    val initialParams = createParameters(leftLength = 1.2, interiorLength = 0.6, rightLength = 1.2) // L = 3.0 m
    val initialEngine = createEngine(initialParams)
    val coordinator = LayeredTimeDomainProbeCoordinator(initialParams, sampleCapacityPerProbe = 16)

    assertTrue(coordinator.addProbe(AcousticProbeConfig("inside", "Inside", 0.5, enabled = true)).isValid)
    assertTrue(coordinator.addProbe(AcousticProbeConfig("muted", "Muted", 0.8, enabled = false)).isValid)
    assertTrue(coordinator.addProbe(AcousticProbeConfig("outside", "Outside", 2.5, enabled = true)).isValid)

    coordinator.startRecording()
    assertTrue(coordinator.recordSnapshot(initialEngine.snapshot()).recorded)
    assertEquals(1, coordinator.getCachedTrace("inside")!!.sampleCount)

    // Shrink domain from 3.0 m -> 2.0 m so "outside" (2.5 m) becomes OUT_OF_DOMAIN.
    val shrunkParams = createParameters(
      leftLength = 0.8,
      interiorLength = 0.4,
      rightLength = 0.8,
      leftCells = 40,
      interiorCells = 20,
      rightCells = 40,
    )
    assertTrue(coordinator.replaceParameters(shrunkParams))

    val state = coordinator.uiState.value
    assertEquals(2.0, state.domainLengthMeters, 0.0)
    assertEquals(2L, state.geometryGeneration)
    assertEquals(AcousticRecorderState.STOPPED, state.recorderState)
    assertTrue(state.hasUnresolvedProbes)
    assertEquals(2, state.telemetry.boundProbeCount)
    assertEquals(1, state.telemetry.activeProbeCount)
    assertEquals(1, state.telemetry.unresolvedProbeCount)
    assertTrue(state.warnings.isNotEmpty())

    val inside = state.probes.first { it.id == "inside" }
    val muted = state.probes.first { it.id == "muted" }
    val outside = state.probes.first { it.id == "outside" }

    assertEquals(LayeredTimeDomainProbeResolutionStatus.BOUND, inside.resolutionStatus)
    assertTrue(inside.config.enabled)
    assertEquals(0, inside.sampleCount)
    assertEquals(AcousticProbeAnalysisResult.Empty, inside.analysisResult)

    assertEquals(LayeredTimeDomainProbeResolutionStatus.BOUND, muted.resolutionStatus)
    assertFalse(muted.config.enabled)
    assertEquals(0, muted.sampleCount)

    assertEquals(LayeredTimeDomainProbeResolutionStatus.OUT_OF_DOMAIN, outside.resolutionStatus)
    assertFalse(outside.config.enabled)
    assertEquals(2.5, outside.positionMeters, 0.0)
    assertNull(outside.location)
    assertNotNull(outside.warningMessage)
    assertNull(coordinator.getCachedTrace("outside"))

    // Cannot enable unresolved probe until moved back inside [0, 2.0].
    assertTrue(coordinator.setProbeEnabled("outside", true).isInvalid)

    // Reposition unresolved probe back inside domain -> recovers cleanly as BOUND with empty trace.
    assertTrue(coordinator.moveProbe("outside", 1.5).isValid)
    val recovered = coordinator.uiState.value.probes.first { it.id == "outside" }
    assertEquals(LayeredTimeDomainProbeResolutionStatus.BOUND, recovered.resolutionStatus)
    assertEquals(1.5, recovered.positionMeters, 0.0)
    assertNotNull(recovered.location)
    assertEquals(0, recovered.sampleCount)
    assertFalse(coordinator.uiState.value.hasUnresolvedProbes)

    // Structurally identical parameters are a no-op (generation unchanged).
    assertFalse(coordinator.replaceParameters(shrunkParams))
    assertEquals(2L, coordinator.uiState.value.geometryGeneration)
  }

  @Test
  fun simulationResetAndVisibilityLoss_preserveProbesClearOrPauseWithoutAutoResume() {
    val params = createParameters()
    val engine = createEngine(params)
    val coordinator = LayeredTimeDomainProbeCoordinator(params, sampleCapacityPerProbe = 16)
    assertTrue(coordinator.addProbe(AcousticProbeConfig("p1", "P1", 0.6)).isValid)

    coordinator.startRecording()
    assertTrue(coordinator.recordSnapshot(engine.snapshot()).recorded)
    assertTrue(engine.step(2e-5))
    assertTrue(coordinator.recordSnapshot(engine.snapshot()).recorded)
    assertEquals(2, coordinator.getCachedTrace("p1")!!.sampleCount)

    // Visibility loss pauses recording without losing samples.
    coordinator.onVisibilityLost()
    assertEquals(AcousticRecorderState.PAUSED, coordinator.recorderState)
    assertEquals(2, coordinator.getCachedTrace("p1")!!.sampleCount)

    // Calling visibility loss again while already paused keeps it paused.
    coordinator.onVisibilityLost()
    assertEquals(AcousticRecorderState.PAUSED, coordinator.recorderState)

    // Explicit resume works, then simulation reset clears samples/timestamps and pauses.
    coordinator.resumeRecording()
    assertEquals(AcousticRecorderState.RECORDING, coordinator.recorderState)
    coordinator.onSimulationReset()

    val afterReset = coordinator.uiState.value
    assertEquals(AcousticRecorderState.PAUSED, afterReset.recorderState)
    assertEquals(1, afterReset.probes.size)
    assertEquals(0, afterReset.probes[0].sampleCount)
    assertEquals(AcousticProbeAnalysisResult.Empty, afterReset.probes[0].analysisResult)
    assertNull(afterReset.telemetry.lastRecordedTimeSeconds)
    assertNull(afterReset.telemetry.lastRecordedStepCount)

    // After reset + explicit resume, t = 0 is accepted again.
    engine.reset()
    coordinator.resumeRecording()
    assertEquals(AcousticRecordStatus.RECORDED, coordinator.recordSnapshot(engine.snapshot()).status)
    assertEquals(0.0, coordinator.getCachedTrace("p1")!!.timeAt(0), 0.0)
  }

  @Test
  fun exportCaching_reExportsOnlyWhenDataOrRelevantConfigChanges() {
    val params = createParameters()
    val engine = createEngine(params)
    val coordinator = LayeredTimeDomainProbeCoordinator(params, sampleCapacityPerProbe = 16)
    assertTrue(coordinator.addProbe(AcousticProbeConfig("p1", "P1", 0.6)).isValid)
    assertTrue(coordinator.addProbe(AcousticProbeConfig("p2", "P2", 1.5)).isValid)

    val baselineExports = coordinator.totalExportCount

    // Lifecycle transitions and repeated cached reads do not trigger recorder exports.
    coordinator.startRecording()
    coordinator.pauseRecording()
    coordinator.resumeRecording()
    assertTrue(coordinator.selectProbe("p2"))
    val trace1 = coordinator.getCachedTrace("p1")!!
    val trace2 = coordinator.getCachedTrace("p1")!!
    assertSame(trace1, trace2)
    assertNotNull(coordinator.getCachedAnalysis("p1"))
    assertEquals(2, coordinator.getCachedTraces().size)
    assertEquals(baselineExports, coordinator.totalExportCount)

    // Recording a new snapshot updates cached traces and statistics exactly once per bound probe.
    assertTrue(coordinator.recordSnapshot(engine.snapshot()).recorded)
    val exportsAfterRecord = coordinator.totalExportCount
    assertEquals(baselineExports + 2L, exportsAfterRecord)
    val computed = coordinator.getCachedAnalysis("p1") as AcousticProbeAnalysisResult.Computed
    assertEquals(1, computed.statistics.sampleCount)
    assertTrue(computed.statistics.peakAbsPressurePa > 0.0)

    // Re-reading unchanged cache triggers zero additional exports.
    assertEquals(1, coordinator.getCachedTrace("p1")!!.sampleCount)
    assertEquals(exportsAfterRecord, coordinator.totalExportCount)
  }

  @Test
  fun invalidOperations_returnControlledErrorsWithoutCorruptingState() {
    val params = createParameters()
    val coordinator = LayeredTimeDomainProbeCoordinator(params, sampleCapacityPerProbe = 16)
    assertTrue(coordinator.addProbe(AcousticProbeConfig("p1", "P1", 0.6)).isValid)

    // Duplicate ID.
    assertTrue(coordinator.addProbe(AcousticProbeConfig("p1", "Dup", 0.7)).isInvalid)
    assertNotNull(coordinator.uiState.value.errorMessage)

    // Out-of-domain add.
    assertTrue(coordinator.addProbe(AcousticProbeConfig("bad", "Bad", 9.0)).isInvalid)
    assertEquals(listOf("p1"), coordinator.probeConfigs().map { it.id })

    // Invalid move preserves original position.
    assertTrue(coordinator.moveProbe("p1", -1.0).isInvalid)
    assertEquals(0.6, coordinator.probeConfigs().single().positionMeters, 0.0)
    assertTrue(coordinator.moveProbe("p1", Double.NaN).isInvalid)
    assertEquals(0.6, coordinator.probeConfigs().single().positionMeters, 0.0)

    // Missing probe operations.
    assertFalse(coordinator.removeProbe("missing"))
    assertTrue(coordinator.replaceProbe(AcousticProbeConfig("missing", "M", 0.5)).isInvalid)
    assertTrue(coordinator.moveProbe("missing", 0.5).isInvalid)
    assertTrue(coordinator.setProbeEnabled("missing", false).isInvalid)
    assertFalse(coordinator.selectProbe("missing"))

    // Invalid minimum sample interval rejected without altering current interval.
    assertTrue(coordinator.setMinSampleInterval(-0.1).isInvalid)
    assertTrue(coordinator.setMinSampleInterval(Double.POSITIVE_INFINITY).isInvalid)
    assertEquals(0.0, coordinator.uiState.value.telemetry.minSampleIntervalSeconds, 0.0)

    // Valid operation clears prior error state cleanly.
    assertTrue(coordinator.setMinSampleInterval(1e-5).isValid)
    assertNull(coordinator.uiState.value.errorMessage)
    assertTrue(coordinator.uiState.value.validationIssues.isEmpty())
  }

  @Test
  fun concurrentCoordinatorOperations_serializeSafelyWithoutErrors() {
    val params = createParameters()
    val engine = createEngine(params)
    val snapshots = buildList {
      add(engine.snapshot())
      repeat(40) {
        assertTrue(engine.step(2e-5))
        add(engine.snapshot())
      }
    }

    val coordinator = LayeredTimeDomainProbeCoordinator(
      initialParameters = params,
      sampleCapacityPerProbe = 64,
      initialProbes = listOf(
        AcousticProbeConfig("p1", "P1", 0.55),
        AcousticProbeConfig("p2", "P2", 1.20),
        AcousticProbeConfig("p3", "P3", 2.10),
      ),
    )
    coordinator.startRecording()

    val pool = Executors.newFixedThreadPool(4)
    val startLatch = CountDownLatch(1)
    val nextIdx = AtomicInteger(0)
    try {
      val tasks = listOf(
        Callable {
          startLatch.await()
          while (true) {
            val idx = nextIdx.getAndIncrement()
            if (idx >= snapshots.size) break
            coordinator.recordSnapshot(snapshots[idx])
          }
        },
        Callable {
          startLatch.await()
          repeat(40) {
            coordinator.getCachedTraces()
            coordinator.getCachedAnalysis("p1")
          }
        },
        Callable {
          startLatch.await()
          repeat(20) { i ->
            coordinator.setProbeEnabled("p3", i % 2 == 0)
            coordinator.selectProbe(if (i % 2 == 0) "p1" else "p2")
          }
        },
        Callable {
          startLatch.await()
          repeat(30) {
            val st = coordinator.uiState.value
            assertTrue(st.probes.size == 3)
            assertEquals(3, st.telemetry.boundProbeCount)
          }
        },
      )
      val futures = tasks.map { pool.submit(it) }
      startLatch.countDown()
      futures.forEach { it.get() }
    } finally {
      pool.shutdownNow()
    }

    // Final traces remain strictly monotonic and finite with no corrupted buffers.
    for (id in listOf("p1", "p2", "p3")) {
      val trace = coordinator.getCachedTrace(id)!!
      for (k in 1 until trace.sampleCount) {
        assertTrue(trace.timeAt(k) > trace.timeAt(k - 1))
      }
      val analysis = coordinator.getCachedAnalysis(id)
      if (analysis is AcousticProbeAnalysisResult.Computed) {
        assertTrue(analysis.statistics.rmsPressurePa.isFinite())
      }
    }
  }
}
