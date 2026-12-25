package com.example.ui.acoustics

import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LayeredTimeDomainControllerTest {

  private fun newTestController(
    testScope: TestScope,
    configuration: LayeredTimeDomainConfiguration = LayeredTimeDomainDefaults.defaultConfiguration(),
    speed: LayeredTimeDomainSimulationSpeed = LayeredTimeDomainSimulationSpeed.DEFAULT,
    displaySettings: LayeredTimeDomainDisplaySettings = LayeredTimeDomainDisplaySettings.DEFAULT,
    selectedRegionIndex: Int = 0,
  ): Pair<LayeredTimeDomainController, TestDispatcher> {
    val dispatcher = StandardTestDispatcher(testScope.testScheduler)
    val controller = LayeredTimeDomainController(
      initialConfiguration = configuration,
      initialSimulationSpeed = speed,
      initialDisplaySettings = displaySettings,
      initialSelectedRegionIndex = selectedRegionIndex,
      coroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
      computeDispatcher = dispatcher,
      mainDispatcher = dispatcher,
    )
    return controller to dispatcher
  }

  private fun createThreeRegionConfig(
    interiorCount: Int = 2,
    boundaryConditions: RelaxationAcousticBoundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    initialStateSelection: LayeredTimeDomainInitialStateSelection? = null,
    maxCourantNumber: Double = 0.9,
    maxInternalSubsteps: Int = 256,
  ): LayeredTimeDomainConfiguration {
    val air = AcousticRelaxationMaterial.lossless(
      densityKgPerM3 = 1.2,
      soundSpeedMPerS = 340.0,
      referenceRelaxationTimeSeconds = 2.0e-4,
      label = "Air",
    )
    val foam = AcousticRelaxationMaterial.singleRelaxation(
      densityKgPerM3 = 3.0,
      relaxedSoundSpeedMPerS = 260.0,
      strength = 0.15,
      relaxationTimeSeconds = 2.5e-4,
      label = "Foam",
    )
    val slab = AcousticRelaxationMaterial.singleRelaxation(
      densityKgPerM3 = 5.0,
      relaxedSoundSpeedMPerS = 520.0,
      strength = 0.25,
      relaxationTimeSeconds = 1.8e-4,
      label = "Slab",
    )
    val interiorLayers = buildList {
      repeat(interiorCount) { idx ->
        add(
          LayeredRelaxationInteriorLayer(
            material = if (idx % 2 == 0) foam else slab,
            thicknessMeters = 0.4,
            label = "Layer ${idx + 1}",
          ),
        )
      }
    }
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, bufferLengthMeters = 1.0, label = "Left"),
      interiorLayers = interiorLayers,
      rightReference = LayeredRelaxationReferenceBuffer(air, bufferLengthMeters = 1.0, label = "Right"),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = 40,
      interiorLayerCellCounts = List(interiorCount) { 20 },
      rightBufferCellCount = 40,
      boundaryConditions = boundaryConditions,
    )
    val selection = initialStateSelection ?: LayeredTimeDomainInitialStateSelection.GaussianPulse(
      amplitudePa = 15.0,
      centerMeters = 0.5,
      widthMeters = 0.06,
      direction = AcousticPropagationDirection.RIGHT,
      sourceRegionIndex = 0,
    )
    return LayeredTimeDomainConfiguration(
      parameters = params,
      initialStateSelection = selection,
      maxCourantNumber = maxCourantNumber,
      maxInternalSubsteps = maxInternalSubsteps,
    )
  }

  private fun assertSnapshotsConsistent(controller: LayeredTimeDomainController) {
    val state = controller.uiState.value
    val snap = controller.latestSnapshot
    assertEquals(state.simulationTimeSeconds, snap.timeSeconds, 0.0)
    assertEquals(state.stepCount, snap.stepCount)
    assertEquals(state.lastCourantNumber, snap.lastCourantNumber, 0.0)
    assertEquals(state.lastSubsteps, snap.lastSubsteps)
    assertEquals(state.maxAbsPressurePa, snap.maxAbsPressurePa, 0.0)
    assertEquals(state.maxAbsVelocityMPerS, snap.maxAbsVelocityMPerS, 0.0)
    assertEquals(state.maxAbsStrain, snap.maxAbsStrain, 0.0)
    assertEquals(state.energy, snap.energy)
    assertTrue(state.energy.isFinite())
  }

  @Test
  fun initialState_isReadyWithMatchingSnapshotEnergyAndGenerationOne() = runTest {
    val (controller, _) = newTestController(this)
    try {
      val state = controller.uiState.value
      assertEquals(LayeredTimeDomainPlaybackState.READY, state.playbackState)
      assertEquals(1L, controller.currentGeneration)
      assertEquals(0L, state.stepCount)
      assertEquals(0.0, state.simulationTimeSeconds, 0.0)
      assertEquals(LayeredTimeDomainSimulationSpeed.DEFAULT, state.simulationSpeed)
      assertEquals(LayeredTimeDomainDisplaySettings.DEFAULT, state.displaySettings)
      assertEquals(0, state.selectedRegionIndex)
      assertEquals(0.0, controller.pendingAccumulatorSeconds, 0.0)
      assertFalse(state.isFrameLoopActive)
      assertNull(state.errorMessage)
      assertNull(state.numericalWarning)
      assertTrue(state.validationIssues.isEmpty())
      assertTrue(state.energy.initialTotalEnergy > 0.0)
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun playbackTransitions_startPauseResumeFollowStrictLifecycleRules() = runTest {
    val (controller, _) = newTestController(this)
    try {
      // Cannot resume before starting.
      assertFalse(controller.resume())
      assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)

      // Idempotent pause from READY stays READY.
      controller.pause()
      assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)

      // READY -> RUNNING.
      assertTrue(controller.start())
      assertEquals(LayeredTimeDomainPlaybackState.RUNNING, controller.uiState.value.playbackState)

      // Cannot start again while RUNNING.
      assertFalse(controller.start())
      assertFalse(controller.resume())

      // RUNNING -> PAUSED.
      controller.pause()
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)

      // Idempotent pause keeps PAUSED.
      controller.pause()
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)

      // Cannot start from PAUSED; must resume.
      assertFalse(controller.start())
      assertTrue(controller.resume())
      assertEquals(LayeredTimeDomainPlaybackState.RUNNING, controller.uiState.value.playbackState)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun stepSingle_defaultStepFromReadyTransitionsToPausedAndAdvancesEngine() = runTest {
    val (controller, _) = newTestController(this)
    try {
      val job = controller.stepSingle()
      assertNotNull(job)
      advanceUntilIdle()

      val state = controller.uiState.value
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, state.playbackState)
      assertEquals(1L, state.stepCount)
      val expectedDt = controller.latestSnapshot.maxUnrelaxedSoundSpeedMPerS.let { cMax ->
        (0.9 * controller.latestSnapshot.minDxMeters / cMax) * 0.5
      }
      assertEquals(expectedDt, state.simulationTimeSeconds, 1e-12)
      assertEquals(1, state.lastSubsteps)
      assertTrue(state.lastCourantNumber in 0.44..0.46)
      assertNull(state.numericalWarning)
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun stepSingle_explicitValidDtAdvancesAndRejectedWhileRunning() = runTest {
    val (controller, _) = newTestController(this)
    try {
      val explicitDt = 2.0e-5
      assertNotNull(controller.stepSingle(explicitDt))
      advanceUntilIdle()

      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)
      assertEquals(1L, controller.uiState.value.stepCount)
      assertEquals(explicitDt, controller.uiState.value.simulationTimeSeconds, 1e-12)
      assertSnapshotsConsistent(controller)

      assertTrue(controller.start().not()) // PAUSED cannot start
      assertTrue(controller.resume())
      assertNull(controller.stepSingle(explicitDt))
      advanceUntilIdle()
      assertEquals(1L, controller.uiState.value.stepCount)
      assertEquals(explicitDt, controller.uiState.value.simulationTimeSeconds, 1e-12)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun stepSingle_invalidAndExcessiveDtRejectedWithoutMutatingState() = runTest {
    val (controller, _) = newTestController(this)
    try {
      val invalidValues = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -1e-4)
      for (dt in invalidValues) {
        assertNull(controller.stepSingle(dt))
        assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)
        assertEquals(0L, controller.uiState.value.stepCount)
        assertEquals(0.0, controller.uiState.value.simulationTimeSeconds, 0.0)
        assertNotNull(controller.uiState.value.numericalWarning)
      }

      // Exceeds Stage 7A CFL * maxInternalSubsteps budget.
      val job = controller.stepSingle(10.0)
      assertNotNull(job)
      advanceUntilIdle()
      assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)
      assertEquals(0L, controller.uiState.value.stepCount)
      assertEquals(0.0, controller.uiState.value.simulationTimeSeconds, 0.0)
      assertNotNull(controller.uiState.value.numericalWarning)
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun reset_createsNewGenerationRestoresInitialStatePreservesSettingsAndNeverAutoResumes() = runTest {
    val customSpeed = LayeredTimeDomainSimulationSpeed(1.5)
    val customDisplay = LayeredTimeDomainDisplaySettings(
      displayGain = 2.5,
      showEnergyDensityOverlay = true,
      showDissipationOverlay = true,
      showVelocityArrows = false,
      showInterfaceMarkers = true,
    )
    val (controller, _) = newTestController(
      testScope = this,
      speed = customSpeed,
      displaySettings = customDisplay,
      selectedRegionIndex = 1,
    )
    try {
      val gen1 = controller.currentGeneration
      val loopToken = controller.onFrameLoopStarted()
      assertTrue(controller.start())
      assertNotNull(controller.advanceByWallDelta(0.02))
      advanceUntilIdle()
      assertTrue(controller.uiState.value.stepCount > 0L)
      assertTrue(controller.uiState.value.simulationTimeSeconds > 0.0)

      controller.reset()
      advanceUntilIdle()

      val state = controller.uiState.value
      assertTrue(controller.currentGeneration > gen1)
      assertEquals(LayeredTimeDomainPlaybackState.READY, state.playbackState)
      assertEquals(0L, state.stepCount)
      assertEquals(0.0, state.simulationTimeSeconds, 0.0)
      assertEquals(0.0, controller.pendingAccumulatorSeconds, 0.0)
      assertEquals(customSpeed, state.simulationSpeed)
      assertEquals(customDisplay, state.displaySettings)
      assertEquals(1, state.selectedRegionIndex)
      assertTrue(state.isFrameLoopActive)
      assertNull(state.numericalWarning)
      assertNull(state.errorMessage)
      assertSnapshotsConsistent(controller)

      // Subsequent frame callback must not auto-resume from READY.
      assertNull(controller.onAnimationFrame(1_000_000_000L, loopToken))
      assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun setPlaybackSpeed_acceptsValidRangeAndRejectsInvalidWithoutMutatingCommittedSpeed() = runTest {
    val (controller, _) = newTestController(this)
    try {
      for (preset in LayeredTimeDomainSimulationSpeed.PRESETS) {
        val result = controller.setPlaybackSpeed(preset.multiplier)
        assertTrue(result.isValid)
        assertEquals(preset, controller.uiState.value.simulationSpeed)
        assertNull(controller.uiState.value.errorMessage)
      }

      val committed = controller.uiState.value.simulationSpeed
      val invalidMultipliers = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.002, 0.24, 2.5)
      for (bad in invalidMultipliers) {
        val result = controller.setPlaybackSpeed(bad)
        assertTrue(result.isInvalid)
        assertEquals(committed, controller.uiState.value.simulationSpeed)
        assertNotNull(controller.uiState.value.errorMessage)
        assertTrue(controller.uiState.value.validationIssues.isNotEmpty())
      }

      // Direct validated overload clears prior validation error.
      controller.setPlaybackSpeed(LayeredTimeDomainSimulationSpeed(0.5))
      assertEquals(0.5, controller.uiState.value.simulationSpeed.multiplier, 0.0)
      assertNull(controller.uiState.value.errorMessage)
      assertTrue(controller.uiState.value.validationIssues.isEmpty())
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun displaySettingsAndRegionSelection_doNotMutateGenerationOrPhysicsState() = runTest {
    val (controller, _) = newTestController(this)
    try {
      val genBefore = controller.currentGeneration
      val snapBefore = controller.latestSnapshot

      val updatedDisplay = LayeredTimeDomainDisplaySettings(
        displayGain = 3.0,
        showEnergyDensityOverlay = true,
        showDissipationOverlay = false,
        showVelocityArrows = false,
        showInterfaceMarkers = false,
      )
      controller.setDisplaySettings(updatedDisplay)
      assertEquals(updatedDisplay, controller.uiState.value.displaySettings)

      assertTrue(controller.setDisplayGain(0.5).isValid)
      assertEquals(0.5, controller.uiState.value.displaySettings.displayGain, 0.0)
      assertTrue(controller.setDisplayGain(10.0).isInvalid)
      assertEquals(0.5, controller.uiState.value.displaySettings.displayGain, 0.0)

      assertTrue(controller.selectRegion(2).isValid)
      assertEquals(2, controller.uiState.value.selectedRegionIndex)
      assertTrue(controller.selectRegion(3).isInvalid)
      assertTrue(controller.selectRegion(-1).isInvalid)
      assertEquals(2, controller.uiState.value.selectedRegionIndex)

      assertEquals(genBefore, controller.currentGeneration)
      assertEquals(snapBefore.stepCount, controller.latestSnapshot.stepCount)
      assertEquals(snapBefore.timeSeconds, controller.latestSnapshot.timeSeconds, 0.0)
      assertEquals(snapBefore.energy, controller.latestSnapshot.energy)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun nominalPacingFormula_matchesR22FormulaAcrossQuarterDefaultAndDoubleSpeed() = runTest {
    val wallDt = 1.0 / 60.0
    val expectedMultipliers = listOf(0.25, 1.0, 2.0)

    for (mult in expectedMultipliers) {
      val (controller, _) = newTestController(
        testScope = this,
        speed = LayeredTimeDomainSimulationSpeed(mult),
      )
      try {
        assertTrue(controller.start())
        assertNotNull(controller.advanceByWallDelta(wallDt))
        advanceUntilIdle()

        val expectedPhysicsDt =
          wallDt * LayeredTimeDomainTiming.NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND * mult
        assertEquals(
          expectedPhysicsDt,
          controller.uiState.value.simulationTimeSeconds,
          1e-12,
        )
        assertEquals(0.0, controller.pendingAccumulatorSeconds, 1e-15)
        assertSnapshotsConsistent(controller)
      } finally {
        controller.dispose()
      }
    }
  }

  @Test
  fun accumulator_preservesFractionalAndOverlappingFrameTimeWithoutSilentDrop() = runTest {
    val (controller, _) = newTestController(this)
    try {
      assertTrue(controller.start())

      // Part 1: Sub-epsilon increments are preserved until their sum crosses ACCUMULATOR_EPSILON_SECONDS.
      val tinyWallDt = 1.0e-10 // targetPhysicsDt = 2e-13 s
      repeat(5) {
        assertNotNull(controller.advanceByWallDelta(tinyWallDt))
        advanceUntilIdle()
      }
      assertEquals(0L, controller.uiState.value.stepCount)
      assertEquals(1.0e-12, controller.pendingAccumulatorSeconds, 1e-15)

      assertNotNull(controller.advanceByWallDelta(tinyWallDt))
      advanceUntilIdle()
      assertEquals(1L, controller.uiState.value.stepCount)
      assertEquals(1.2e-12, controller.uiState.value.simulationTimeSeconds, 1e-15)
      assertEquals(0.0, controller.pendingAccumulatorSeconds, 1e-15)

      // Part 2: Overlapping frame deltas queued before draining are accumulated without dropping time.
      val job1 = controller.advanceByWallDelta(0.01)
      val job2 = controller.advanceByWallDelta(0.01)
      assertNotNull(job1)
      assertNull(job2)
      assertEquals(4.0e-5, controller.pendingAccumulatorSeconds, 1e-12)

      advanceUntilIdle()
      assertEquals(1.2e-12 + 4.0e-5, controller.uiState.value.simulationTimeSeconds, 1e-12)
      assertEquals(0.0, controller.pendingAccumulatorSeconds, 1e-15)
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun accumulator_overflowExceedingBudgetPausesCleanlyWithWarning() = runTest {
    val (controller, _) = newTestController(
      testScope = this,
      speed = LayeredTimeDomainSimulationSpeed(2.0),
    )
    try {
      assertTrue(controller.start())
      // Each clamped 0.05 s wall frame at 2.0x adds 2e-4 s physics time.
      // 250 frames = 0.05 s (at bound); frame 251 exceeds MAX_PENDING_PHYSICS_SECONDS.
      repeat(250) {
        controller.advanceByWallDelta(LayeredTimeDomainController.MAX_WALL_FRAME_DT_SECONDS)
      }
      assertEquals(LayeredTimeDomainPlaybackState.RUNNING, controller.uiState.value.playbackState)
      assertEquals(
        LayeredTimeDomainController.MAX_PENDING_PHYSICS_SECONDS,
        controller.pendingAccumulatorSeconds,
        1e-12,
      )

      assertNull(controller.advanceByWallDelta(LayeredTimeDomainController.MAX_WALL_FRAME_DT_SECONDS))
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)
      assertEquals(0.0, controller.pendingAccumulatorSeconds, 0.0)
      assertNotNull(controller.uiState.value.numericalWarning)
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun wallDeltaClamping_clampsLargeFramePauseToMaxWallFrameDtSeconds() = runTest {
    val (controller, _) = newTestController(this)
    try {
      assertTrue(controller.start())
      assertNotNull(controller.advanceByWallDelta(5.0))
      advanceUntilIdle()

      val expected =
        LayeredTimeDomainController.MAX_WALL_FRAME_DT_SECONDS *
          LayeredTimeDomainTiming.NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND *
          1.0
      assertEquals(expected, controller.uiState.value.simulationTimeSeconds, 1e-12)
      assertEquals(0.0, controller.pendingAccumulatorSeconds, 1e-15)
      assertNull(controller.uiState.value.numericalWarning)
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun invalidFrameDeltasAndBackwardTimestamps_areRejectedWithoutAdvancingState() = runTest {
    val (controller, _) = newTestController(this)
    try {
      val token = controller.onFrameLoopStarted()
      assertTrue(controller.start())

      val badWallDts = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -0.01)
      for (dt in badWallDts) {
        assertNull(controller.advanceByWallDelta(dt))
        assertEquals(0.0, controller.pendingAccumulatorSeconds, 0.0)
        assertEquals(0L, controller.uiState.value.stepCount)
        assertNotNull(controller.uiState.value.numericalWarning)
      }

      // First frame establishes baseline only.
      assertNull(controller.onAnimationFrame(1_000_000_000L, token))
      // Equal and backward timestamps are ignored.
      assertNull(controller.onAnimationFrame(1_000_000_000L, token))
      assertNull(controller.onAnimationFrame(999_000_000L, token))
      advanceUntilIdle()
      assertEquals(0L, controller.uiState.value.stepCount)
      assertEquals(0.0, controller.uiState.value.simulationTimeSeconds, 0.0)

      // Valid forward frame advances by exact 16 ms.
      assertNotNull(controller.onAnimationFrame(1_016_000_000L, token))
      advanceUntilIdle()
      val expected = 0.016 * LayeredTimeDomainTiming.NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND
      assertEquals(expected, controller.uiState.value.simulationTimeSeconds, 1e-12)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun energyTelemetry_consistentFiniteNonNegativeDissipationAndLosslessBalance() = runTest {
    // Part 1: Default relaxing + radiating configuration.
    val (controller, _) = newTestController(this)
    try {
      assertTrue(controller.start())
      repeat(100) {
        controller.advanceByWallDelta(1.0 / 60.0)
        advanceUntilIdle()
      }
      val energy = controller.uiState.value.energy
      assertTrue(energy.isFinite())
      assertTrue(energy.storedTotalEnergy >= 0.0)
      assertTrue(energy.cumulativeRelaxationDissipation >= 0.0)
      assertTrue(energy.leftBoundaryEnergyOutflow >= 0.0)
      assertTrue(energy.rightBoundaryEnergyOutflow >= 0.0)
      assertTrue(
        "Relative energy balance residual too large: ${energy.relativeEnergyBalanceResidual}",
        abs(energy.relativeEnergyBalanceResidual) < 1e-5,
      )
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
    }

    // Part 2: Lossless rigid-rigid standing-wave mode conserves energy with zero dissipation/outflow.
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, 2.0e-4, "Air")
    val losslessParams = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, 1.0, "Left"),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(air, 0.5, "Mid")),
      rightReference = LayeredRelaxationReferenceBuffer(air, 1.0, "Right"),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = 20,
      interiorLayerCellCounts = listOf(10),
      rightBufferCellCount = 20,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
    )
    val standingConfig = LayeredTimeDomainConfiguration(
      parameters = losslessParams,
      initialStateSelection = LayeredTimeDomainInitialStateSelection.StandingWaveMode(
        modeNumber = 1,
        strainAmplitude = 1e-4,
      ),
    )
    val (standingController, _) = newTestController(this, configuration = standingConfig)
    try {
      assertTrue(standingController.start())
      repeat(20) {
        standingController.advanceByWallDelta(0.02)
        advanceUntilIdle()
      }
      val e = standingController.uiState.value.energy
      assertTrue(e.isFinite())
      assertEquals(0.0, e.cumulativeRelaxationDissipation, 0.0)
      assertEquals(0.0, e.cumulativeBoundaryEnergyOutflow, 0.0)
      assertTrue(
        "Lossless standing-wave residual too large: ${e.relativeEnergyBalanceResidual}",
        abs(e.relativeEnergyBalanceResidual) < 1e-4,
      )
      assertSnapshotsConsistent(standingController)
    } finally {
      standingController.dispose()
    }
  }

  @Test
  fun applyValidatedConfiguration_rejectsInvalidInputsWithoutMutatingActiveEngine() = runTest {
    val (controller, _) = newTestController(this)
    try {
      assertNotNull(controller.stepSingle(2.0e-5))
      advanceUntilIdle()
      val genBefore = controller.currentGeneration
      val snapBefore = controller.latestSnapshot
      val configBefore = controller.uiState.value.configuration

      // Standing-wave mode incompatible with radiating ends.
      val badStanding = controller.applyValidatedConfiguration(
        parameters = configBefore.parameters,
        initialStateSelection = LayeredTimeDomainInitialStateSelection.StandingWaveMode(
          modeNumber = 1,
          strainAmplitude = 1e-4,
        ),
      )
      assertTrue(badStanding.isInvalid)
      assertEquals(genBefore, controller.currentGeneration)
      assertEquals(configBefore, controller.uiState.value.configuration)
      assertEquals(snapBefore.stepCount, controller.latestSnapshot.stepCount)
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)
      assertNotNull(controller.uiState.value.errorMessage)

      // Pulse overlapping left/interior interface.
      val badPulse = controller.applyValidatedConfiguration(
        parameters = configBefore.parameters,
        initialStateSelection = LayeredTimeDomainInitialStateSelection.GaussianPulse(
          amplitudePa = 20.0,
          centerMeters = 1.15,
          widthMeters = 0.08,
          direction = AcousticPropagationDirection.RIGHT,
          sourceRegionIndex = 0,
        ),
      )
      assertTrue(badPulse.isInvalid)
      assertEquals(genBefore, controller.currentGeneration)
      assertEquals(snapBefore.timeSeconds, controller.latestSnapshot.timeSeconds, 0.0)

      // Invalid Courant limit (> 0.9).
      val badCfl = controller.applyValidatedConfiguration(
        parameters = configBefore.parameters,
        initialStateSelection = configBefore.initialStateSelection,
        maxCourantNumber = 1.2,
      )
      assertTrue(badCfl.isInvalid)
      assertEquals(genBefore, controller.currentGeneration)
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun applyConfiguration_replacesEngineAtomicallyClampsSelectionAndNeverAutoResumes() = runTest {
    val fourRegionConfig = createThreeRegionConfig(interiorCount = 2) // regions 0..3
    val (controller, _) = newTestController(
      testScope = this,
      configuration = fourRegionConfig,
      selectedRegionIndex = 3,
    )
    try {
      val gen1 = controller.currentGeneration
      assertTrue(controller.start())
      assertNotNull(controller.advanceByWallDelta(0.02))
      advanceUntilIdle()
      assertTrue(controller.uiState.value.stepCount > 0L)

      val threeRegionConfig = createThreeRegionConfig(
        interiorCount = 1,
        boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
        initialStateSelection = LayeredTimeDomainInitialStateSelection.StandingWaveMode(
          modeNumber = 2,
          strainAmplitude = 5e-5,
        ),
      )
      assertTrue(controller.applyConfiguration(threeRegionConfig))

      val state = controller.uiState.value
      assertTrue(controller.currentGeneration > gen1)
      assertEquals(LayeredTimeDomainPlaybackState.READY, state.playbackState)
      assertEquals(threeRegionConfig, state.configuration)
      assertEquals(2, state.selectedRegionIndex) // clamped from 3 to 2
      assertEquals(0L, state.stepCount)
      assertEquals(0.0, state.simulationTimeSeconds, 0.0)
      assertEquals(0.0, controller.pendingAccumulatorSeconds, 0.0)
      assertEquals(RelaxationAcousticBoundaryConditions.RIGID_RIGID, state.boundaryConditions)
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun applyConfiguration_customLowerCourantNumberStepsCleanlyWithoutSpuriousRejection() = runTest {
    val lowCflConfig = createThreeRegionConfig(
      interiorCount = 1,
      maxCourantNumber = 0.25,
      maxInternalSubsteps = 8,
    )
    val (controller, _) = newTestController(this, configuration = lowCflConfig)
    try {
      assertNotNull(controller.stepSingle())
      advanceUntilIdle()
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)
      assertEquals(1L, controller.uiState.value.stepCount)
      assertTrue(controller.uiState.value.lastCourantNumber <= 0.25)
      assertNull(controller.uiState.value.numericalWarning)

      assertTrue(controller.resume())
      assertNotNull(controller.advanceByWallDelta(0.05))
      advanceUntilIdle()
      assertEquals(LayeredTimeDomainPlaybackState.RUNNING, controller.uiState.value.playbackState)
      assertNull(controller.uiState.value.numericalWarning)
      assertTrue(controller.uiState.value.lastCourantNumber <= 0.25)
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun staleGenerationWork_cannotOverwriteResetOrReplacedConfiguration() = runTest {
    val (controller, _) = newTestController(this)
    try {
      assertTrue(controller.start())
      // Queue background step job but DO NOT drain scheduler yet.
      val staleJob = controller.advanceByWallDelta(0.02)
      assertNotNull(staleJob)

      // Reset before staleJob runs.
      controller.reset()
      val resetGen = controller.currentGeneration
      advanceUntilIdle()

      assertEquals(resetGen, controller.currentGeneration)
      assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)
      assertEquals(0L, controller.uiState.value.stepCount)
      assertEquals(0.0, controller.uiState.value.simulationTimeSeconds, 0.0)
      assertSnapshotsConsistent(controller)

      // Repeat for stepSingle + applyConfiguration.
      val staleSingle = controller.stepSingle(2.0e-5)
      assertNotNull(staleSingle)
      val replacement = createThreeRegionConfig(interiorCount = 1)
      assertTrue(controller.applyConfiguration(replacement))
      val replacedGen = controller.currentGeneration
      advanceUntilIdle()

      assertEquals(replacedGen, controller.currentGeneration)
      assertEquals(replacement, controller.uiState.value.configuration)
      assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)
      assertEquals(0L, controller.uiState.value.stepCount)
      assertEquals(0.0, controller.uiState.value.simulationTimeSeconds, 0.0)
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun duplicateFrameLoop_rejectsStaleLoopTokenFramesAndStaleStopCalls() = runTest {
    val (controller, _) = newTestController(this)
    try {
      val token1 = controller.onFrameLoopStarted()
      val token2 = controller.onFrameLoopStarted()
      assertTrue(token2 > token1)
      assertTrue(controller.start())

      // Old token cannot advance playback.
      assertNull(controller.onAnimationFrame(1_000_000_000L, token1))
      assertNull(controller.onAnimationFrame(1_016_000_000L, token1))
      advanceUntilIdle()
      assertEquals(0L, controller.uiState.value.stepCount)

      // Stopping old token must not disrupt the active loop.
      controller.onFrameLoopStopped(token1)
      assertTrue(controller.uiState.value.isFrameLoopActive)
      assertEquals(LayeredTimeDomainPlaybackState.RUNNING, controller.uiState.value.playbackState)

      // Active token drives playback normally.
      assertNull(controller.onAnimationFrame(2_000_000_000L, token2)) // baseline
      assertNotNull(controller.onAnimationFrame(2_016_000_000L, token2))
      advanceUntilIdle()
      assertTrue(controller.uiState.value.stepCount > 0L)

      // Stopping active token pauses cleanly and clears accumulator.
      controller.onFrameLoopStopped(token2)
      assertFalse(controller.uiState.value.isFrameLoopActive)
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)
      assertEquals(0.0, controller.pendingAccumulatorSeconds, 0.0)
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun noAutoResume_afterPauseVisibilityLossLoopStopResetConfigApplyAndDispose() = runTest {
    val (controller, _) = newTestController(this)
    val token = controller.onFrameLoopStarted()
    assertTrue(controller.start())

    controller.pause()
    assertNull(controller.onAnimationFrame(1_000_000_000L, token))
    assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)

    assertTrue(controller.resume())
    controller.onVisibilityLost()
    assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)
    assertEquals(0.0, controller.pendingAccumulatorSeconds, 0.0)
    assertNull(controller.onAnimationFrame(2_000_000_000L, token))
    assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)

    assertTrue(controller.resume())
    controller.onFrameLoopStopped(token)
    assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)
    val token2 = controller.onFrameLoopStarted()
    assertNull(controller.onAnimationFrame(3_000_000_000L, token2))
    assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)

    controller.reset()
    assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)
    assertNull(controller.onAnimationFrame(4_000_000_000L, token2))
    assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)

    assertTrue(controller.applyConfiguration(createThreeRegionConfig(interiorCount = 1)))
    assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)

    assertTrue(controller.start())
    controller.dispose()
    assertEquals(LayeredTimeDomainPlaybackState.PAUSED, controller.uiState.value.playbackState)
    assertFalse(controller.resume())
    assertFalse(controller.start())
    assertNull(controller.advanceByWallDelta(0.016))
  }

  @Test
  fun dispose_isIdempotentAndRejectsSubsequentActions() = runTest {
    val (controller, _) = newTestController(this)
    assertTrue(controller.start())
    controller.dispose()
    val genAfterFirst = controller.currentGeneration
    controller.dispose()
    assertEquals(genAfterFirst, controller.currentGeneration)

    assertFalse(controller.start())
    assertFalse(controller.resume())
    assertNull(controller.stepSingle())
    assertNull(controller.advanceByWallDelta(0.016))
    assertFalse(controller.applyConfiguration(LayeredTimeDomainDefaults.defaultConfiguration()))
    assertEquals(genAfterFirst, controller.currentGeneration)
  }

  @Test
  fun concurrentOperations_pauseResetApplyConfigAndAdvanceRemainSafeAndMonotonic() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val controller = LayeredTimeDomainController(
      initialConfiguration = LayeredTimeDomainDefaults.defaultConfiguration(),
      coroutineScope = scope,
      computeDispatcher = Dispatchers.Default,
      mainDispatcher = Dispatchers.Default,
    )
    try {
      val altConfig = createThreeRegionConfig(interiorCount = 1)
      val baseConfig = LayeredTimeDomainDefaults.defaultConfiguration()
      assertTrue(controller.start())

      val workers = (0 until 8).map { workerId ->
        async(Dispatchers.Default) {
          var prevGen = controller.currentGeneration
          repeat(25) { iter ->
            when ((workerId + iter) % 5) {
              0 -> controller.advanceByWallDelta(0.016)
              1 -> controller.pause()
              2 -> controller.resume()
              3 -> controller.reset()
              4 -> controller.applyConfiguration(if (iter % 2 == 0) altConfig else baseConfig)
            }
            val nowGen = controller.currentGeneration
            assertTrue("Generation regressed: $nowGen < $prevGen", nowGen >= prevGen)
            prevGen = nowGen
            assertTrue(controller.uiState.value.energy.isFinite())
          }
        }
      }
      workers.awaitAll()

      controller.pause()
      val settledState = controller.uiState.value.playbackState
      assertTrue(
        settledState == LayeredTimeDomainPlaybackState.PAUSED ||
          settledState == LayeredTimeDomainPlaybackState.READY,
      )
      controller.reset()
      val finalGen = controller.currentGeneration
      assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)
      assertEquals(0L, controller.uiState.value.stepCount)
      assertEquals(0.0, controller.uiState.value.simulationTimeSeconds, 0.0)
      assertEquals(finalGen, controller.currentGeneration)
      assertSnapshotsConsistent(controller)
    } finally {
      controller.dispose()
      scope.cancel()
    }
  }
}
