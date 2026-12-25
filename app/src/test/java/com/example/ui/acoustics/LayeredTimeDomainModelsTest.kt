package com.example.ui.acoustics

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.LayeredRelaxationWaveEngine
import com.example.physics.acoustics.MAX_ACOUSTIC_CELLS
import com.example.physics.acoustics.MAX_ACOUSTIC_COURANT_NUMBER
import com.example.physics.acoustics.MIN_ACOUSTIC_CELLS
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests for Stage 7B-R2 immutable Layered Time-Domain Laboratory models
 * and validation rules.
 */
class LayeredTimeDomainModelsTest {

  private fun losslessAir(): AcousticRelaxationMaterial =
    AcousticRelaxationMaterial.lossless(
      densityKgPerM3 = 1.2,
      soundSpeedMPerS = 340.0,
      referenceRelaxationTimeSeconds = 1.0e-3,
      label = "Air-like",
    )

  private fun relaxingSlab(): AcousticRelaxationMaterial =
    AcousticRelaxationMaterial.singleRelaxation(
      densityKgPerM3 = 4.8,
      relaxedSoundSpeedMPerS = 500.0,
      strength = 0.25,
      relaxationTimeSeconds = 2.0e-4,
      label = "Relaxing Slab",
    )

  private fun paramsWithBoundaries(
    bc: RelaxationAcousticBoundaryConditions,
  ): LayeredRelaxationDuctParameters = LayeredRelaxationDuctParameters(
    leftReference = LayeredRelaxationReferenceBuffer(losslessAir(), bufferLengthMeters = 1.0, label = "Left"),
    interiorLayers = listOf(LayeredRelaxationInteriorLayer(relaxingSlab(), thicknessMeters = 0.5, label = "Mid")),
    rightReference = LayeredRelaxationReferenceBuffer(losslessAir(), bufferLengthMeters = 1.0, label = "Right"),
    crossSectionAreaM2 = 0.04,
    leftBufferCellCount = 50,
    interiorLayerCellCounts = listOf(25),
    rightBufferCellCount = 50,
    boundaryConditions = bc,
  )

  private fun assertThrowsIllegalArgument(block: () -> Unit): IllegalArgumentException {
    try {
      block()
      throw AssertionError("Expected IllegalArgumentException to be thrown")
    } catch (e: IllegalArgumentException) {
      return e
    }
  }

  @Test
  fun defaultConfigurationAndInitialUiStateAreValidAndEngineReady() {
    val config = LayeredTimeDomainDefaults.defaultConfiguration()
    val params = config.parameters
    assertEquals(3, params.regionCount)
    assertEquals(2, params.interfaces.size)
    assertEquals(RelaxationAcousticBoundaryConditions.RADIATING_RADIATING, params.boundaryConditions)
    assertTrue(params.regions[0].isReferenceBuffer)
    assertFalse(params.regions[1].isReferenceBuffer)
    assertTrue(params.regions[2].isReferenceBuffer)
    assertTrue(params.regions[0].material.isLossless)
    assertFalse(params.regions[1].material.isLossless)
    assertEquals(MAX_ACOUSTIC_COURANT_NUMBER, config.maxCourantNumber, 0.0)
    assertEquals(MAX_INTERNAL_SUBSTEPS, config.maxInternalSubsteps)

    val initialState = config.buildInitialState()
    val engine = LayeredRelaxationWaveEngine(params, initialState)
    val snapshot = engine.snapshot()
    assertTrue(snapshot.maxAbsPressurePa > 0.0)
    assertTrue(snapshot.energy.initialTotalEnergy > 0.0)

    val uiState = LayeredTimeDomainUiState.initial(
      configuration = config,
      initialSnapshot = snapshot,
    )
    assertEquals(LayeredTimeDomainPlaybackState.READY, uiState.playbackState)
    assertTrue(uiState.playbackState.canStart)
    assertFalse(uiState.playbackState.canPause)
    assertFalse(uiState.playbackState.canResume)
    assertEquals(LayeredTimeDomainSimulationSpeed.DEFAULT, uiState.simulationSpeed)
    assertEquals(LayeredTimeDomainDisplaySettings.DEFAULT, uiState.displaySettings)
    assertEquals(0, uiState.selectedRegionIndex)
    assertEquals(0L, uiState.stepCount)
    assertEquals(snapshot.maxAbsPressurePa, uiState.maxAbsPressurePa, 0.0)
    assertEquals(snapshot.energy.initialTotalEnergy, uiState.energy.initialTotalEnergy, 0.0)
    assertTrue(uiState.validationIssues.isEmpty())
    assertNull(uiState.errorMessage)
    assertNull(uiState.numericalWarning)
  }

  @Test
  fun playbackStateTransitionHelpersMatchSemantics() {
    assertTrue(LayeredTimeDomainPlaybackState.READY.canStart)
    assertFalse(LayeredTimeDomainPlaybackState.READY.canPause)
    assertFalse(LayeredTimeDomainPlaybackState.READY.canResume)

    assertFalse(LayeredTimeDomainPlaybackState.RUNNING.canStart)
    assertTrue(LayeredTimeDomainPlaybackState.RUNNING.canPause)
    assertFalse(LayeredTimeDomainPlaybackState.RUNNING.canResume)

    assertFalse(LayeredTimeDomainPlaybackState.PAUSED.canStart)
    assertFalse(LayeredTimeDomainPlaybackState.PAUSED.canPause)
    assertTrue(LayeredTimeDomainPlaybackState.PAUSED.canResume)
  }

  @Test
  fun frequencyDomainAnalysisModesRemainUnmodified() {
    assertEquals(
      listOf(
        LayeredAnalysisMode.POWER_LAW_ATTENUATION,
        LayeredAnalysisMode.CAUSAL_RELAXATION,
      ),
      LayeredAnalysisMode.entries,
    )
  }

  @Test
  fun simulationSpeedAcceptsValidBoundsAndPresetsAndRejectsInvalidValuesWithoutClamping() {
    assertEquals(0.25, LayeredTimeDomainSimulationSpeed.MIN_MULTIPLIER, 0.0)
    assertEquals(1.0, LayeredTimeDomainSimulationSpeed.DEFAULT_MULTIPLIER, 0.0)
    assertEquals(2.0, LayeredTimeDomainSimulationSpeed.MAX_MULTIPLIER, 0.0)
    assertEquals(1.0, LayeredTimeDomainSimulationSpeed.DEFAULT.multiplier, 0.0)
    assertEquals(
      listOf(0.25, 0.5, 1.0, 1.5, 2.0),
      LayeredTimeDomainSimulationSpeed.PRESETS.map { it.multiplier },
    )

    val validValues = listOf(
      LayeredTimeDomainSimulationSpeed.MIN_MULTIPLIER,
      LayeredTimeDomainSimulationSpeed.DEFAULT_MULTIPLIER,
      LayeredTimeDomainSimulationSpeed.MAX_MULTIPLIER,
    ) + LayeredTimeDomainSimulationSpeed.PRESETS.map { it.multiplier }

    for (v in validValues) {
      val result = LayeredTimeDomainSimulationSpeed.validate(v)
      assertTrue("Expected speed $v to be valid", result.isValid)
      assertEquals(v, result.getOrNull()?.multiplier ?: Double.NaN, 0.0)
      assertTrue(result.issuesOrEmpty().isEmpty())
    }

    val invalidValues = listOf(
      Double.NaN,
      Double.POSITIVE_INFINITY,
      Double.NEGATIVE_INFINITY,
      0.0,
      -0.5,
      0.002,
      0.05,
      0.2499,
      2.0001,
      3.0,
    )
    for (bad in invalidValues) {
      val result = LayeredTimeDomainSimulationSpeed.validate(bad)
      assertTrue("Expected speed $bad to be rejected", result.isInvalid)
      assertNull(result.getOrNull())
      val invalid = result as LayeredTimeDomainValidationResult.Invalid
      assertEquals("simulationSpeed", invalid.issues.single().field)
      assertTrue(invalid.summaryMessage.contains("Playback speed multiplier"))
      assertThrowsIllegalArgument { LayeredTimeDomainSimulationSpeed(bad) }
    }
  }

  @Test
  fun nominalPacingConstantIsSeparateFromPlaybackSpeedAndFollowsScalingFormula() {
    val nominal = LayeredTimeDomainTiming.NOMINAL_PHYSICS_SECONDS_PER_WALL_SECOND
    assertEquals(0.002, nominal, 0.0)
    assertNotEquals(nominal, LayeredTimeDomainSimulationSpeed.DEFAULT.multiplier, 0.0)
    assertTrue(LayeredTimeDomainSimulationSpeed.validate(nominal).isInvalid)

    val wallDt = 1.0 / 60.0
    val cases = listOf(0.25, 0.5, 1.0, 1.5, 2.0)
    for (multiplier in cases) {
      val speed = LayeredTimeDomainSimulationSpeed(multiplier)
      val targetPhysicsDt = wallDt * nominal * speed.multiplier
      assertEquals(wallDt * 0.002 * multiplier, targetPhysicsDt, 1e-15)
    }

    // Confirm default physics parameters remain independent of playback scaling.
    val config = LayeredTimeDomainDefaults.defaultConfiguration()
    val params = config.parameters
    val relaxedTransitS = 2.0 * (1.2 / 340.0) + (0.6 / 500.0)
    val unrelaxedSlabSpeed = params.regions[1].material.unrelaxedSoundSpeedMPerS
    val unrelaxedTransitS = 2.0 * (1.2 / 340.0) + (0.6 / unrelaxedSlabSpeed)
    assertTrue(unrelaxedTransitS < relaxedTransitS)
    assertEquals(4.1294, relaxedTransitS / nominal, 1e-3)
    assertEquals(4.0771, unrelaxedTransitS / nominal, 1e-3)
  }

  @Test
  fun displayGainValidationRejectsNonFiniteAndOutOfRangeValues() {
    assertTrue(LayeredTimeDomainValidator.validateDisplayGain(LayeredTimeDomainDisplaySettings.MIN_DISPLAY_GAIN).isValid)
    assertTrue(LayeredTimeDomainValidator.validateDisplayGain(LayeredTimeDomainDisplaySettings.DEFAULT_DISPLAY_GAIN).isValid)
    assertTrue(LayeredTimeDomainValidator.validateDisplayGain(LayeredTimeDomainDisplaySettings.MAX_DISPLAY_GAIN).isValid)

    val invalidGains = listOf(
      Double.NaN,
      Double.POSITIVE_INFINITY,
      Double.NEGATIVE_INFINITY,
      0.0,
      -1.0,
      0.2499,
      5.0001,
    )
    for (gain in invalidGains) {
      val result = LayeredTimeDomainValidator.validateDisplayGain(gain)
      assertTrue("Expected displayGain $gain to be invalid", result.isInvalid)
      val invalid = result as LayeredTimeDomainValidationResult.Invalid
      assertEquals("displayGain", invalid.issues.single().field)
      assertTrue(invalid.summaryMessage.contains("Display gain"))
      assertThrowsIllegalArgument { LayeredTimeDomainDisplaySettings(displayGain = gain) }
    }
  }

  @Test
  fun solverLimitsAndRegionSelectionValidationWorkAccurately() {
    val params = LayeredTimeDomainDefaults.defaultParameters()

    assertTrue(LayeredTimeDomainValidator.validateRegionSelection(0, params).isValid)
    assertTrue(LayeredTimeDomainValidator.validateRegionSelection(params.regionCount - 1, params).isValid)
    assertTrue(LayeredTimeDomainValidator.validateRegionSelection(-1, params).isInvalid)
    assertTrue(LayeredTimeDomainValidator.validateRegionSelection(params.regionCount, params).isInvalid)

    assertTrue(LayeredTimeDomainValidator.validateSolverLimits(0.5, 64).isValid)
    assertTrue(LayeredTimeDomainValidator.validateSolverLimits(MAX_ACOUSTIC_COURANT_NUMBER, 1).isValid)

    val bothBad = LayeredTimeDomainValidator.validateSolverLimits(Double.NaN, 0)
    assertTrue(bothBad.isInvalid)
    val bothIssues = bothBad.issuesOrEmpty()
    assertEquals(2, bothIssues.size)
    assertEquals(setOf("maxCourantNumber", "maxInternalSubsteps"), bothIssues.map { it.field }.toSet())

    assertTrue(LayeredTimeDomainValidator.validateSolverLimits(0.0, 16).isInvalid)
    assertTrue(LayeredTimeDomainValidator.validateSolverLimits(-0.2, 16).isInvalid)
    assertTrue(LayeredTimeDomainValidator.validateSolverLimits(MAX_ACOUSTIC_COURANT_NUMBER + 0.05, 16).isInvalid)
    assertTrue(LayeredTimeDomainValidator.validateSolverLimits(Double.POSITIVE_INFINITY, 16).isInvalid)
    assertTrue(LayeredTimeDomainValidator.validateSolverLimits(0.5, -5).isInvalid)
  }

  @Test
  fun relaxationMechanismValidationCollectsAllInvalidFields() {
    val ok = LayeredTimeDomainValidator.validateRelaxationMechanism(strength = 0.0, relaxationTimeSeconds = 1e-4)
    assertTrue(ok.isValid)
    assertEquals(0.0, ok.getOrNull()!!.strength, 0.0)

    val badBoth = LayeredTimeDomainValidator.validateRelaxationMechanism(strength = -0.1, relaxationTimeSeconds = 0.0)
    assertTrue(badBoth.isInvalid)
    assertEquals(
      setOf("relaxationStrength", "relaxationTimeSeconds"),
      badBoth.issuesOrEmpty().map { it.field }.toSet(),
    )

    assertTrue(LayeredTimeDomainValidator.validateRelaxationMechanism(Double.NaN, 1e-4).isInvalid)
    assertTrue(LayeredTimeDomainValidator.validateRelaxationMechanism(0.2, Double.POSITIVE_INFINITY).isInvalid)
    assertTrue(LayeredTimeDomainValidator.validateRelaxationMechanism(0.2, -1e-4).isInvalid)
  }

  @Test
  fun rawDuctParametersValidationReportsActionableErrors() {
    val left = LayeredRelaxationReferenceBuffer(losslessAir(), 1.0, "Left")
    val mid = LayeredRelaxationInteriorLayer(relaxingSlab(), 0.5, "Mid")
    val right = LayeredRelaxationReferenceBuffer(losslessAir(), 1.0, "Right")

    val valid = LayeredTimeDomainValidator.validateDuctParameters(
      leftReference = left,
      interiorLayers = listOf(mid),
      rightReference = right,
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = 20,
      interiorLayerCellCounts = listOf(10),
      rightBufferCellCount = 20,
    )
    assertTrue(valid.isValid)
    assertEquals(50, valid.getOrNull()!!.cellCount)

    val multiInvalid = LayeredTimeDomainValidator.validateDuctParameters(
      leftReference = left,
      interiorLayers = listOf(mid),
      rightReference = right,
      crossSectionAreaM2 = -0.04,
      leftBufferCellCount = 0,
      interiorLayerCellCounts = listOf(0, 10),
      rightBufferCellCount = -2,
      leftRadiationImpedancePaSPerM = Double.NaN,
      rightRadiationImpedancePaSPerM = 0.0,
    )
    assertTrue(multiInvalid.isInvalid)
    val fields = multiInvalid.issuesOrEmpty().map { it.field }.toSet()
    assertTrue(fields.contains("crossSectionAreaM2"))
    assertTrue(fields.contains("leftBufferCellCount"))
    assertTrue(fields.contains("rightBufferCellCount"))
    assertTrue(fields.contains("interiorLayerCellCounts"))
    assertTrue(fields.contains("leftRadiationImpedancePaSPerM"))
    assertTrue(fields.contains("rightRadiationImpedancePaSPerM"))

    val tooManyCells = LayeredTimeDomainValidator.validateDuctParameters(
      leftReference = left,
      interiorLayers = emptyList(),
      rightReference = right,
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = MAX_ACOUSTIC_CELLS,
      interiorLayerCellCounts = emptyList(),
      rightBufferCellCount = 1,
    )
    assertTrue(tooManyCells.isInvalid)
    assertTrue(tooManyCells.issuesOrEmpty().any { it.field == "cellCount" })

    val minAllowed = LayeredTimeDomainValidator.validateDuctParameters(
      leftReference = left,
      interiorLayers = emptyList(),
      rightReference = right,
      crossSectionAreaM2 = 0.04,
      leftBufferCellCount = 1,
      interiorLayerCellCounts = emptyList(),
      rightBufferCellCount = 1,
    )
    assertEquals(MIN_ACOUSTIC_CELLS, minAllowed.getOrNull()!!.cellCount)
  }

  @Test
  fun gaussianPulseValidationEnforcesFiniteInputsRegionBoundsWidthAndSupport() {
    val params = LayeredTimeDomainDefaults.defaultParameters()

    val valid = LayeredTimeDomainValidator.validateGaussianPulse(
      parameters = params,
      amplitudePa = 15.0,
      centerMeters = 0.60,
      widthMeters = 0.08,
      direction = AcousticPropagationDirection.RIGHT,
      sourceRegionIndex = 0,
    )
    assertTrue(valid.isValid)

    val badRaw = LayeredTimeDomainValidator.validateGaussianPulse(
      parameters = params,
      amplitudePa = Double.NaN,
      centerMeters = Double.POSITIVE_INFINITY,
      widthMeters = 0.0,
      direction = AcousticPropagationDirection.RIGHT,
      sourceRegionIndex = -1,
    )
    assertTrue(badRaw.isInvalid)
    assertEquals(
      setOf("amplitudePa", "centerMeters", "widthMeters", "sourceRegionIndex"),
      badRaw.issuesOrEmpty().map { it.field }.toSet(),
    )

    val badRegion = LayeredTimeDomainValidator.validateGaussianPulse(
      parameters = params,
      amplitudePa = 10.0,
      centerMeters = 0.5,
      widthMeters = 0.08,
      direction = AcousticPropagationDirection.RIGHT,
      sourceRegionIndex = params.regionCount,
    )
    assertTrue(badRegion.isInvalid)
    assertEquals("sourceRegionIndex", badRegion.issuesOrEmpty().single().field)

    // Width smaller than region dx (0.02 m).
    val tooNarrow = LayeredTimeDomainValidator.validateGaussianPulse(
      parameters = params,
      amplitudePa = 10.0,
      centerMeters = 0.6,
      widthMeters = 0.005,
      direction = AcousticPropagationDirection.RIGHT,
      sourceRegionIndex = 0,
    )
    assertTrue(tooNarrow.isInvalid)
    assertTrue(tooNarrow.issuesOrEmpty().any { it.field == "widthMeters" })

    // Center outside region 0 [0.0, 1.2].
    val outsideCenter = LayeredTimeDomainValidator.validateGaussianPulse(
      parameters = params,
      amplitudePa = 10.0,
      centerMeters = 1.2,
      widthMeters = 0.08,
      direction = AcousticPropagationDirection.RIGHT,
      sourceRegionIndex = 0,
    )
    assertTrue(outsideCenter.isInvalid)
    assertTrue(outsideCenter.issuesOrEmpty().any { it.field == "centerMeters" })
    assertTrue(outsideCenter.issuesOrEmpty().any { it.field == "pulseSupport" })

    // Center inside region 0, but ±3σ = ±0.30 m crosses interface at x = 1.2 m.
    val overlappingInterface = LayeredTimeDomainInitialStateSelection.GaussianPulse(
      amplitudePa = 10.0,
      centerMeters = 1.0,
      widthMeters = 0.10,
      direction = AcousticPropagationDirection.RIGHT,
      sourceRegionIndex = 0,
    )
    val overlapResult = LayeredTimeDomainValidator.validateConfiguration(params, overlappingInterface)
    assertTrue(overlapResult.isInvalid)
    assertTrue(overlapResult.issuesOrEmpty().any { it.field == "pulseSupport" })
    assertThrowsIllegalArgument {
      LayeredTimeDomainConfiguration(params, overlappingInterface)
    }
  }

  @Test
  fun standingWaveModeRejectedForEveryRadiatingBoundaryAndAcceptedForIdealPairs() {
    val radiatingPairs = listOf(
      RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      RelaxationAcousticBoundaryConditions.RIGID_RADIATING,
      RelaxationAcousticBoundaryConditions.RADIATING_RIGID,
      RelaxationAcousticBoundaryConditions.OPEN_RADIATING,
      RelaxationAcousticBoundaryConditions.RADIATING_OPEN,
    )
    val modeSelection = LayeredTimeDomainInitialStateSelection.StandingWaveMode(
      modeNumber = 2,
      strainAmplitude = 1.0e-5,
      initializeUnrelaxedMemory = true,
    )
    for (bc in radiatingPairs) {
      val params = paramsWithBoundaries(bc)
      val validation = LayeredTimeDomainValidator.validateConfiguration(params, modeSelection)
      assertTrue("Expected standing wave rejected for ${bc.label}", validation.isInvalid)
      val invalid = validation as LayeredTimeDomainValidationResult.Invalid
      assertEquals("boundaryConditions", invalid.issues.single().field)
      assertTrue(invalid.summaryMessage.contains(bc.label))
      assertThrowsIllegalArgument {
        LayeredTimeDomainConfiguration(params, modeSelection)
      }
    }

    val idealPairs = listOf(
      RelaxationAcousticBoundaryConditions.RIGID_RIGID,
      RelaxationAcousticBoundaryConditions.OPEN_OPEN,
      RelaxationAcousticBoundaryConditions.RIGID_OPEN,
      RelaxationAcousticBoundaryConditions.OPEN_RIGID,
    )
    for (bc in idealPairs) {
      val params = paramsWithBoundaries(bc)
      val config = LayeredTimeDomainConfiguration(params, modeSelection)
      val state = config.buildInitialState()
      val engine = LayeredRelaxationWaveEngine(params, state)
      assertTrue("Expected non-zero mode energy for ${bc.label}", engine.energy().initialTotalEnergy > 0.0)
    }

    val badRawMode = LayeredTimeDomainValidator.validateStandingWaveMode(
      parameters = paramsWithBoundaries(RelaxationAcousticBoundaryConditions.RADIATING_RADIATING),
      modeNumber = 0,
      strainAmplitude = Double.NaN,
    )
    assertTrue(badRawMode.isInvalid)
    assertEquals(
      setOf("modeNumber", "strainAmplitude", "boundaryConditions"),
      badRawMode.issuesOrEmpty().map { it.field }.toSet(),
    )
  }

  @Test
  fun equilibriumSelectionWorksForAllBoundaryConditions() {
    val bcPairs = listOf(
      RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      RelaxationAcousticBoundaryConditions.RIGID_RIGID,
      RelaxationAcousticBoundaryConditions.OPEN_OPEN,
      RelaxationAcousticBoundaryConditions.RIGID_OPEN,
    )
    for (bc in bcPairs) {
      val params = paramsWithBoundaries(bc)
      val config = LayeredTimeDomainConfiguration(
        parameters = params,
        initialStateSelection = LayeredTimeDomainInitialStateSelection.Equilibrium,
      )
      val snapshot = LayeredRelaxationWaveEngine(params, config.buildInitialState()).snapshot()
      assertEquals(0.0, snapshot.energy.initialTotalEnergy, 0.0)
      assertEquals(0.0, snapshot.maxAbsPressurePa, 0.0)
      assertEquals(0.0, snapshot.maxAbsVelocityMPerS, 0.0)
    }
  }

  @Test
  fun immutabilityDefensiveCopiesAndSnapshotApplicationBehaveCorrectly() {
    val mutableIssues = mutableListOf(
      LayeredTimeDomainValidationIssue(field = "widthMeters", message = "Too narrow."),
    )
    val invalidResult = LayeredTimeDomainValidationResult.Invalid(mutableIssues)
    mutableIssues.add(LayeredTimeDomainValidationIssue(field = "centerMeters", message = "Mutated!"))
    assertEquals(1, invalidResult.issues.size)
    assertEquals("widthMeters", invalidResult.issues.single().field)

    val config = LayeredTimeDomainDefaults.defaultConfiguration()
    val engine = LayeredRelaxationWaveEngine(config.parameters, config.buildInitialState())
    val t0 = engine.snapshot()
    val ui0 = LayeredTimeDomainUiState.initial(config, initialSnapshot = t0)
    val uiWithIssues = ui0.withValidationIssues(mutableIssues)
    mutableIssues.clear()
    assertEquals(2, uiWithIssues.validationIssues.size)
    assertTrue(ui0.validationIssues.isEmpty())

    // Changing presentation-only display settings must leave physics configuration intact.
    val newDisplay = ui0.displaySettings.copy(
      displayGain = 2.5,
      showEnergyDensityOverlay = true,
      showDissipationOverlay = true,
    )
    val uiDisplayChanged = ui0.copy(displaySettings = newDisplay)
    assertEquals(config, uiDisplayChanged.configuration)
    assertEquals(LayeredTimeDomainDisplaySettings.DEFAULT, ui0.displaySettings)
    assertNotEquals(ui0.displaySettings, uiDisplayChanged.displaySettings)

    // Advance engine one valid step and verify withSnapshot produces a distinct updated state.
    val dt = config.parameters.maxStableSubstepDt * 0.5
    assertTrue(engine.step(dt))
    val t1 = engine.snapshot()
    val ui1 = ui0.withSnapshot(t1)
    assertEquals(0L, ui0.stepCount)
    assertEquals(1L, ui1.stepCount)
    assertEquals(t1.timeSeconds, ui1.simulationTimeSeconds, 0.0)
    assertEquals(t1.maxAbsPressurePa, ui1.maxAbsPressurePa, 0.0)
    assertEquals(t1.energy, ui1.energy)

    // Reject snapshot from a mismatched configuration.
    val mismatchedParams = paramsWithBoundaries(RelaxationAcousticBoundaryConditions.RIGID_RIGID)
    val mismatchedEngine = LayeredRelaxationWaveEngine(
      mismatchedParams,
      LayeredTimeDomainConfiguration(
        mismatchedParams,
        LayeredTimeDomainInitialStateSelection.Equilibrium,
      ).buildInitialState(),
    )
    assertThrowsIllegalArgument {
      ui0.withSnapshot(mismatchedEngine.snapshot())
    }
  }

  @Test
  fun validationIssueAndInvalidResultRejectEmptyOrBlankArguments() {
    assertThrowsIllegalArgument { LayeredTimeDomainValidationIssue("", "Non-blank") }
    assertThrowsIllegalArgument { LayeredTimeDomainValidationIssue("field", "   ") }
    assertThrowsIllegalArgument { LayeredTimeDomainValidationResult.Invalid(emptyList()) }

    val valid = LayeredTimeDomainValidationResult.Valid(42)
    assertNotNull(valid.getOrNull())
    assertEquals(42, valid.getOrNull())
    assertTrue(valid.issuesOrEmpty().isEmpty())

    val invalid = LayeredTimeDomainValidationResult.invalid("f", "Bad value.")
    assertNull(invalid.getOrNull())
    assertEquals("Bad value.", invalid.summaryMessage)
    assertEquals(invalid, LayeredTimeDomainValidationResult.Invalid(listOf(LayeredTimeDomainValidationIssue("f", "Bad value."))))
  }
}
