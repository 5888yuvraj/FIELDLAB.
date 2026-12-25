package com.example.ui.acoustics

import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LayeredTimeDomainProbePublicationTest {

  private fun newTestController(
    testScope: TestScope,
    configuration: LayeredTimeDomainConfiguration = LayeredTimeDomainDefaults.defaultConfiguration(),
  ): LayeredTimeDomainController {
    val dispatcher = StandardTestDispatcher(testScope.testScheduler)
    return LayeredTimeDomainController(
      initialConfiguration = configuration,
      coroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
      computeDispatcher = dispatcher,
      mainDispatcher = dispatcher,
    )
  }

  private fun createAlternateConfiguration(): LayeredTimeDomainConfiguration {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, 2.0e-4, "Air")
    val foam = AcousticRelaxationMaterial.singleRelaxation(2.5, 280.0, 0.15, 2.0e-4, "Foam")
    val params = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, 1.0, "Left"),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(foam, 0.5, "Foam")),
      rightReference = LayeredRelaxationReferenceBuffer(air, 1.0, "Right"),
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = 30,
      interiorLayerCellCounts = listOf(20),
      rightBufferCellCount = 30,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
    )
    return LayeredTimeDomainConfiguration(
      parameters = params,
      initialStateSelection = LayeredTimeDomainInitialStateSelection.StandingWaveMode(
        modeNumber = 1,
        strainAmplitude = 5e-5,
      ),
    )
  }

  @Test
  fun initialRegistration_replayTrueReplaysCurrentAndReplayFalseSkipsCurrent() = runTest {
    val controller = newTestController(this)
    try {
      val replayed = mutableListOf<LayeredTimeDomainSnapshotEvent>()
      val liveOnly = mutableListOf<LayeredTimeDomainSnapshotEvent>()

      val subReplay = controller.observeSnapshots(replayCurrent = true) { replayed.add(it) }
      val subLive = controller.observeSnapshots(replayCurrent = false) { liveOnly.add(it) }

      assertEquals(1, replayed.size)
      assertEquals(LayeredTimeDomainPublicationReason.SUBSCRIPTION_REPLAY, replayed[0].reason)
      assertEquals(1L, replayed[0].sequenceNumber)
      assertEquals(1L, replayed[0].generation)
      assertEquals(0L, replayed[0].stepCount)
      assertEquals(0.0, replayed[0].simulationTimeSeconds, 0.0)
      assertEquals(controller.uiState.value.configuration, replayed[0].configuration)
      assertTrue(liveOnly.isEmpty())

      // Next single step arrives identically to both subscriptions.
      assertNotNull(controller.stepSingle(2.0e-5))
      advanceUntilIdle()

      assertEquals(2, replayed.size)
      assertEquals(1, liveOnly.size)
      assertEquals(replayed[1].sequenceNumber, liveOnly[0].sequenceNumber)
      assertEquals(LayeredTimeDomainPublicationReason.SINGLE_STEP, liveOnly[0].reason)
      assertEquals(1L, liveOnly[0].stepCount)

      subReplay.close()
      subLive.close()
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun orderedDelivery_acrossMultipleFrameDrainsNeverLosesIntermediateSnapshots() = runTest {
    val controller = newTestController(this)
    try {
      val events = mutableListOf<LayeredTimeDomainSnapshotEvent>()
      val sub = controller.observeSnapshots(replayCurrent = false) { events.add(it) }

      assertTrue(controller.start())
      repeat(6) {
        assertNotNull(controller.advanceByWallDelta(0.01))
        advanceUntilIdle()
      }

      assertEquals(6, events.size)
      for (i in events.indices) {
        val e = events[i]
        assertEquals(LayeredTimeDomainPublicationReason.FRAME_DRAIN, e.reason)
        assertEquals(1L, e.generation)
        if (i > 0) {
          assertTrue("sequenceNumber must strictly increase", e.sequenceNumber > events[i - 1].sequenceNumber)
          assertTrue("stepCount must strictly increase", e.stepCount > events[i - 1].stepCount)
          assertTrue(
            "simulationTimeSeconds must strictly increase",
            e.simulationTimeSeconds > events[i - 1].simulationTimeSeconds,
          )
        }
      }
      assertEquals(controller.latestSnapshot.stepCount, events.last().stepCount)
      assertEquals(controller.latestSnapshot.timeSeconds, events.last().simulationTimeSeconds, 0.0)
      sub.close()
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun singleStepResetAndConfigApply_emitExactReasonsGenerationsAndConsistentConfigs() = runTest {
    val controller = newTestController(this)
    val altConfig = createAlternateConfiguration()
    try {
      val events = mutableListOf<LayeredTimeDomainSnapshotEvent>()
      val sub = controller.observeSnapshots(replayCurrent = false) { events.add(it) }

      // Single step.
      assertNotNull(controller.stepSingle(2.0e-5))
      advanceUntilIdle()

      // Reset.
      val genBeforeReset = controller.currentGeneration
      controller.reset()
      val genAfterReset = controller.currentGeneration
      assertTrue(genAfterReset > genBeforeReset)

      // Invalid configuration apply must emit ZERO events.
      val invalidApplied = controller.applyValidatedConfiguration(
        parameters = controller.uiState.value.configuration.parameters,
        initialStateSelection = LayeredTimeDomainInitialStateSelection.StandingWaveMode(
          modeNumber = 1,
          strainAmplitude = 1e-4,
        ),
      )
      assertTrue(invalidApplied.isInvalid)

      // Valid configuration apply emits exactly one CONFIGURATION_APPLIED event.
      assertTrue(controller.applyConfiguration(altConfig))
      val genAfterConfig = controller.currentGeneration
      assertTrue(genAfterConfig > genAfterReset)

      // Single step under new configuration carries altConfig and genAfterConfig.
      assertNotNull(controller.stepSingle(2.0e-5))
      advanceUntilIdle()

      assertEquals(4, events.size)
      assertEquals(LayeredTimeDomainPublicationReason.SINGLE_STEP, events[0].reason)
      assertEquals(genBeforeReset, events[0].generation)
      assertEquals(1L, events[0].stepCount)

      assertEquals(LayeredTimeDomainPublicationReason.RESET, events[1].reason)
      assertEquals(genAfterReset, events[1].generation)
      assertEquals(0L, events[1].stepCount)
      assertEquals(0.0, events[1].simulationTimeSeconds, 0.0)

      assertEquals(LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED, events[2].reason)
      assertEquals(genAfterConfig, events[2].generation)
      assertEquals(altConfig, events[2].configuration)
      assertEquals(0L, events[2].stepCount)
      assertEquals(altConfig.parameters.cellCount, events[2].snapshot.cellCount)
      assertEquals(altConfig.parameters.boundaryConditions, events[2].snapshot.boundaryConditions)

      assertEquals(LayeredTimeDomainPublicationReason.SINGLE_STEP, events[3].reason)
      assertEquals(genAfterConfig, events[3].generation)
      assertEquals(altConfig, events[3].configuration)
      assertEquals(1L, events[3].stepCount)
      assertEquals(altConfig.parameters.cellCount, events[3].snapshot.cellCount)

      sub.close()
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun staleGenerationWork_doesNotPublishEventsAfterResetOrConfigReplacement() = runTest {
    val controller = newTestController(this)
    try {
      val events = mutableListOf<LayeredTimeDomainSnapshotEvent>()
      val sub = controller.observeSnapshots(replayCurrent = false) { events.add(it) }

      // Queue frame drain without running scheduler yet, then reset before it runs.
      assertTrue(controller.start())
      assertNotNull(controller.advanceByWallDelta(0.02))
      controller.reset()
      val resetGen = controller.currentGeneration
      advanceUntilIdle()

      assertEquals(1, events.size)
      assertEquals(LayeredTimeDomainPublicationReason.RESET, events[0].reason)
      assertEquals(resetGen, events[0].generation)
      assertEquals(0L, events[0].stepCount)

      // Queue single step without running scheduler, then replace configuration.
      assertNotNull(controller.stepSingle(2.0e-5))
      val altConfig = createAlternateConfiguration()
      assertTrue(controller.applyConfiguration(altConfig))
      val configGen = controller.currentGeneration
      advanceUntilIdle()

      assertEquals(2, events.size)
      assertEquals(LayeredTimeDomainPublicationReason.CONFIGURATION_APPLIED, events[1].reason)
      assertEquals(configGen, events[1].generation)
      assertEquals(altConfig, events[1].configuration)
      assertEquals(0L, events[1].stepCount)

      sub.close()
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun rejectedStepAndUiOnlyChanges_emitNoDuplicateOrSpuriousPublications() = runTest {
    val controller = newTestController(this)
    try {
      val events = mutableListOf<LayeredTimeDomainSnapshotEvent>()
      val sub = controller.observeSnapshots(replayCurrent = false) { events.add(it) }

      // Rejected invalid single steps.
      assertNull(controller.stepSingle(Double.NaN))
      assertNull(controller.stepSingle(-1.0))
      assertNotNull(controller.stepSingle(10.0)) // rejected by CFL/substep limits
      advanceUntilIdle()

      // UI-only and transport state updates (no snapshot commit).
      assertTrue(controller.setPlaybackSpeed(0.5).isValid)
      assertTrue(controller.setDisplayGain(2.5).isValid)
      controller.setDisplaySettings(LayeredTimeDomainDisplaySettings(displayGain = 1.5, showEnergyDensityOverlay = true))
      assertTrue(controller.selectRegion(1).isValid)
      assertTrue(controller.start())
      controller.pause()
      assertTrue(controller.resume())
      controller.onVisibilityLost()
      val loopToken = controller.onFrameLoopStarted()
      controller.onFrameLoopStopped(loopToken)

      assertTrue("UI-only and rejected operations must emit zero events", events.isEmpty())
      sub.close()
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun twoObservers_throwingIsolationRepeatedRegistrationAndCloseSemantics() = runTest {
    val controller = newTestController(this)
    try {
      val observerA = mutableListOf<LayeredTimeDomainSnapshotEvent>()
      val observerB = mutableListOf<LayeredTimeDomainSnapshotEvent>()
      val sharedCalls = AtomicInteger(0)
      val sharedObserver = LayeredTimeDomainSnapshotObserver { sharedCalls.incrementAndGet() }

      val subThrowing = controller.observeSnapshots(replayCurrent = true) {
        throw IllegalStateException("Simulated observer failure")
      }
      val subA = controller.observeSnapshots(replayCurrent = false) { observerA.add(it) }
      val subB = controller.observeSnapshots(replayCurrent = false) { observerB.add(it) }
      val subShared1 = controller.observeSnapshots(replayCurrent = false, observer = sharedObserver)
      val subShared2 = controller.observeSnapshots(replayCurrent = false, observer = sharedObserver)

      // Step 1: throwing observer must not break A, B, or controller.
      assertNotNull(controller.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(1, observerA.size)
      assertEquals(1, observerB.size)
      assertEquals(observerA[0].sequenceNumber, observerB[0].sequenceNumber)
      assertSame(observerA[0].snapshot, observerB[0].snapshot)
      assertEquals(2, sharedCalls.get()) // same listener registered twice gets 2 deliveries

      // Close first handle for shared listener + close B; A and second shared handle keep receiving.
      subShared1.close()
      subShared1.close() // idempotent close
      subB.close()
      subThrowing.close()

      assertNotNull(controller.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(2, observerA.size)
      assertEquals(1, observerB.size) // no further deliveries after close
      assertEquals(3, sharedCalls.get()) // only subShared2 received step 2

      subA.close()
      subShared2.close()
    } finally {
      controller.dispose()
    }
  }

  @Test
  fun observerDoesNotAlterPhysicsAndPublicationNeverAutoResumesPausedSimulation() = runTest {
    val baseline = newTestController(this)
    val observed = newTestController(this)
    try {
      val seen = mutableListOf<LayeredTimeDomainSnapshotEvent>()
      val sub = observed.observeSnapshots(replayCurrent = true) { event ->
        // Mutating caller copies must never affect controller-owned snapshot data.
        val p = event.snapshot.pressureCopy()
        if (p.isNotEmpty()) p[0] = 999999.0
        seen.add(event)
      }

      // Single steps from READY leave simulation PAUSED.
      assertNotNull(baseline.stepSingle(2.0e-5))
      assertNotNull(observed.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(LayeredTimeDomainPlaybackState.PAUSED, observed.uiState.value.playbackState)
      assertEquals(baseline.latestSnapshot.stepCount, observed.latestSnapshot.stepCount)
      assertEquals(baseline.latestSnapshot.timeSeconds, observed.latestSnapshot.timeSeconds, 0.0)
      assertEquals(baseline.latestSnapshot.pressureAt(0), observed.latestSnapshot.pressureAt(0), 0.0)
      assertEquals(baseline.latestSnapshot.energy, observed.latestSnapshot.energy)

      // Reset publication never auto-resumes.
      observed.reset()
      assertEquals(LayeredTimeDomainPlaybackState.READY, observed.uiState.value.playbackState)
      assertTrue(seen.isNotEmpty())
      sub.close()
    } finally {
      baseline.dispose()
      observed.dispose()
    }
  }

  @Test
  fun callbacksExecuteOutsideStateLockAndEngineSlotMutexAndSupportReentrantMutations() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val controller = LayeredTimeDomainController(
      initialConfiguration = LayeredTimeDomainDefaults.defaultConfiguration(),
      coroutineScope = scope,
      computeDispatcher = Dispatchers.Default,
      mainDispatcher = Dispatchers.Default,
    )
    try {
      // 1. Re-entrant pause/close/reset inside callback works synchronously without deadlock.
      val events = CopyOnWriteArrayList<LayeredTimeDomainSnapshotEvent>()
      lateinit var subRef: LayeredTimeDomainSnapshotSubscription
      val triggeredReset = AtomicInteger(0)
      subRef = controller.observeSnapshots(replayCurrent = false) { event ->
        events.add(event)
        // Re-entrant calls acquiring stateLock must not deadlock.
        controller.pause()
        if (event.reason == LayeredTimeDomainPublicationReason.SINGLE_STEP &&
          triggeredReset.compareAndSet(0, 1)
        ) {
          controller.reset()
        } else if (event.reason == LayeredTimeDomainPublicationReason.RESET) {
          subRef.close()
        }
      }

      val stepJob = controller.stepSingle(2.0e-5)
      assertNotNull(stepJob)
      stepJob!!.join()

      assertEquals(2, events.size)
      assertEquals(LayeredTimeDomainPublicationReason.SINGLE_STEP, events[0].reason)
      assertEquals(LayeredTimeDomainPublicationReason.RESET, events[1].reason)
      assertTrue(events[1].sequenceNumber > events[0].sequenceNumber)
      assertEquals(LayeredTimeDomainPlaybackState.READY, controller.uiState.value.playbackState)

      // 2. Concurrent thread can acquire stateLock while an observer callback is paused on a latch.
      val enteredCallback = CountDownLatch(1)
      val releaseCallback = CountDownLatch(1)
      val subSlow = controller.observeSnapshots(replayCurrent = false) {
        if (it.reason == LayeredTimeDomainPublicationReason.SINGLE_STEP) {
          enteredCallback.countDown()
          releaseCallback.await(5, TimeUnit.SECONDS)
        }
      }

      val slowStep = controller.stepSingle(2.0e-5)
      assertNotNull(slowStep)
      assertTrue("Observer callback must enter", enteredCallback.await(5, TimeUnit.SECONDS))

      // If stateLock or EngineSlot.mutex were held during callback, this concurrent call would deadlock.
      val stateLockAccessible = CountDownLatch(1)
      val readerJob = launch(Dispatchers.Default) {
        val pending = controller.pendingAccumulatorSeconds
        assertTrue(pending.isFinite())
        controller.pause()
        assertTrue(controller.setDisplayGain(1.5).isValid)
        stateLockAccessible.countDown()
      }
      assertTrue(
        "stateLock must remain unlocked while observer callback executes",
        stateLockAccessible.await(5, TimeUnit.SECONDS),
      )
      readerJob.join()
      releaseCallback.countDown()
      slowStep!!.join()
      subSlow.close()
    } finally {
      controller.dispose()
      scope.cancel()
    }
  }

  @Test
  fun registrationAndRemovalAroundBoundariesAndDispose_preventLeaksAndMissedEvents() = runTest {
    val controller = newTestController(this)
    try {
      val afterDispose = mutableListOf<LayeredTimeDomainSnapshotEvent>()
      val before = mutableListOf<LayeredTimeDomainSnapshotEvent>()
      val subBefore = controller.observeSnapshots(replayCurrent = false) { before.add(it) }

      // Register second observer directly before committing a single step.
      val mid = mutableListOf<LayeredTimeDomainSnapshotEvent>()
      val subMid = controller.observeSnapshots(replayCurrent = false) { mid.add(it) }

      assertNotNull(controller.stepSingle(2.0e-5))
      advanceUntilIdle()
      assertEquals(1, before.size)
      assertEquals(1, mid.size)
      assertEquals(before[0].sequenceNumber, mid[0].sequenceNumber)

      // Unsubscribe subMid immediately before reset.
      subMid.close()
      controller.reset()
      assertEquals(2, before.size)
      assertEquals(1, mid.size)

      // Dispose prevents further registrations from replaying or receiving events.
      controller.dispose()
      val subAfter = controller.observeSnapshots(replayCurrent = true) { afterDispose.add(it) }
      controller.reset()
      assertTrue(afterDispose.isEmpty())
      subAfter.close()
      subBefore.close()
    } finally {
      controller.dispose()
    }
  }
}
