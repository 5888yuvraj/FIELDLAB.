package com.example.ui.acoustics

import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.AcousticRelaxationMechanism
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayeredTimeDomainRegionEditorModelsTest {

  private fun assertValidConfig(
    draft: LayeredTimeDomainRegionEditorDraft,
  ): LayeredTimeDomainConfiguration {
    val result = draft.buildConfiguration()
    assertTrue(
      "Expected valid config but got: ${result.issuesOrEmpty()}",
      result is LayeredTimeDomainValidationResult.Valid,
    )
    return (result as LayeredTimeDomainValidationResult.Valid).value
  }

  private fun assertInvalidFields(
    draft: LayeredTimeDomainRegionEditorDraft,
    vararg expectedFields: String,
  ): List<LayeredTimeDomainValidationIssue> {
    val result = draft.buildConfiguration()
    assertTrue("Expected invalid result for $expectedFields", result is LayeredTimeDomainValidationResult.Invalid)
    val issues = (result as LayeredTimeDomainValidationResult.Invalid).issues
    assertNull(result.getOrNull())
    val actualFields = issues.map { it.field }.toSet()
    for (field in expectedFields) {
      assertTrue("Expected field '$field' in $actualFields (issues=$issues)", actualFields.contains(field))
    }
    return issues
  }

  @Test
  fun fromDefaults_roundTripsAllConfigurationValuesExactly() {
    val original = LayeredTimeDomainDefaults.defaultConfiguration()
    val draft = LayeredTimeDomainRegionEditorDraft.fromConfiguration(original)
    val rebuilt = assertValidConfig(draft)

    assertEquals(original.parameters.regionCount, rebuilt.parameters.regionCount)
    assertEquals(original.parameters.cellCount, rebuilt.parameters.cellCount)
    assertEquals(original.parameters.crossSectionAreaM2, rebuilt.parameters.crossSectionAreaM2, 0.0)
    assertEquals(original.parameters.boundaryConditions, rebuilt.parameters.boundaryConditions)
    assertEquals(original.parameters.leftRadiationImpedancePaSPerM, rebuilt.parameters.leftRadiationImpedancePaSPerM, 0.0)
    assertEquals(original.parameters.rightRadiationImpedancePaSPerM, rebuilt.parameters.rightRadiationImpedancePaSPerM, 0.0)
    assertEquals(original.parameters.leftReference, rebuilt.parameters.leftReference)
    assertEquals(original.parameters.rightReference, rebuilt.parameters.rightReference)
    assertEquals(original.parameters.interiorLayers, rebuilt.parameters.interiorLayers)
    assertEquals(original.parameters.leftBufferCellCount, rebuilt.parameters.leftBufferCellCount)
    assertEquals(original.parameters.interiorLayerCellCounts, rebuilt.parameters.interiorLayerCellCounts)
    assertEquals(original.parameters.rightBufferCellCount, rebuilt.parameters.rightBufferCellCount)
    assertEquals(original.initialStateSelection, rebuilt.initialStateSelection)
    assertEquals(original.maxCourantNumber, rebuilt.maxCourantNumber, 0.0)
    assertEquals(original.maxInternalSubsteps, rebuilt.maxInternalSubsteps)
  }

  @Test
  fun supportsZeroOneAndMultipleInteriorLayers() {
    val base = LayeredTimeDomainRegionEditorDraft.fromConfiguration(
      LayeredTimeDomainDefaults.defaultConfiguration(),
    )

    // 0 interior layers (single interface between two reference buffers).
    val zeroLayerDraft = base.removeInteriorLayer(0)
    val zeroCfg = assertValidConfig(zeroLayerDraft)
    assertEquals(0, zeroCfg.parameters.interiorLayerCount)
    assertEquals(2, zeroCfg.parameters.regionCount)
    assertEquals(1, zeroCfg.parameters.interfaces.size)
    assertEquals(120, zeroCfg.parameters.cellCount)

    // 1 interior layer.
    val oneCfg = assertValidConfig(base)
    assertEquals(1, oneCfg.parameters.interiorLayerCount)
    assertEquals(3, oneCfg.parameters.regionCount)
    assertEquals(2, oneCfg.parameters.interfaces.size)

    // 3 interior layers.
    val threeDraft = base
      .addInteriorLayer(
        LayeredTimeDomainInteriorLayerDraft.defaultLayer(
          label = "Foam",
          thicknessMetersText = "0.3",
          cellCountText = "15",
          material = LayeredTimeDomainMaterialDraft(
            label = "Foam",
            densityKgPerM3Text = "2.5",
            relaxedSoundSpeedMPerSText = "280.0",
            mechanisms = listOf(LayeredTimeDomainMechanismDraft("0.12", "0.0003")),
          ),
        ),
      )
      .addInteriorLayer(
        LayeredTimeDomainInteriorLayerDraft.defaultLayer(
          label = "Steel",
          thicknessMetersText = "0.2",
          cellCountText = "10",
          material = LayeredTimeDomainMaterialDraft(
            label = "Steel",
            densityKgPerM3Text = "7800.0",
            relaxedSoundSpeedMPerSText = "5000.0",
            mechanisms = listOf(LayeredTimeDomainMechanismDraft.lossless("0.001")),
          ),
        ),
      )
    val threeCfg = assertValidConfig(threeDraft)
    assertEquals(3, threeCfg.parameters.interiorLayerCount)
    assertEquals(5, threeCfg.parameters.regionCount)
    assertEquals(listOf(30, 15, 10), threeCfg.parameters.interiorLayerCellCounts)
    assertEquals(listOf("Relaxing Slab", "Foam", "Steel"), threeCfg.parameters.interiorLayers.map { it.label })
  }

  @Test
  fun addRemoveReorderInteriorLayers_preserveCellCountAlignmentAndOriginalDraftImmutability() {
    val initial = LayeredTimeDomainRegionEditorDraft.fromConfiguration(
      LayeredTimeDomainDefaults.defaultConfiguration(),
    )
    val layerA = LayeredTimeDomainInteriorLayerDraft.defaultLayer(label = "A", thicknessMetersText = "0.25", cellCountText = "12")
    val layerB = LayeredTimeDomainInteriorLayerDraft.defaultLayer(label = "B", thicknessMetersText = "0.50", cellCountText = "25")

    val withAB = initial.addInteriorLayer(layerA).addInteriorLayer(layerB)
    // Original unchanged.
    assertEquals(1, initial.interiorLayers.size)
    assertEquals(3, withAB.interiorLayers.size)

    // Reorder B (index 2) to index 0.
    val reordered = withAB.moveInteriorLayer(fromIndex = 2, toIndex = 0)
    assertEquals(listOf("Relaxing Slab", "A", "B"), withAB.interiorLayers.map { it.label })
    assertEquals(listOf("B", "Relaxing Slab", "A"), reordered.interiorLayers.map { it.label })

    val rebuilt = assertValidConfig(reordered)
    assertEquals(listOf("B", "Relaxing Slab", "A"), rebuilt.parameters.interiorLayers.map { it.label })
    assertEquals(listOf(25, 30, 12), rebuilt.parameters.interiorLayerCellCounts)
    assertEquals(listOf(0.50, 0.60, 0.25), rebuilt.parameters.interiorLayers.map { it.thicknessMeters })

    // Invalid remove/move indices are safe no-ops leaving draft untouched.
    assertEquals(reordered, reordered.removeInteriorLayer(99))
    assertEquals(reordered, reordered.moveInteriorLayer(-1, 0))
  }

  @Test
  fun independentReferenceBufferAndInteriorMaterialEdits_doNotLeakAcrossRegions() {
    val base = LayeredTimeDomainRegionEditorDraft.fromConfiguration(
      LayeredTimeDomainDefaults.defaultConfiguration(),
    )
    val edited = base
      .updateLeftReference {
        it.copy(
          label = "Left Gas",
          bufferLengthMetersText = "1.5",
          cellCountText = "75",
          material = it.material.copy(densityKgPerM3Text = "1.5", relaxedSoundSpeedMPerSText = "360.0"),
        )
      }
      .updateRightReference {
        it.copy(
          label = "Right Liquid",
          bufferLengthMetersText = "0.8",
          cellCountText = "40",
          material = it.material.copy(densityKgPerM3Text = "998.0", relaxedSoundSpeedMPerSText = "1480.0"),
        )
      }
      .updateInteriorLayer(0) {
        it.copy(
          label = "Custom Slab",
          thicknessMetersText = "0.4",
          cellCountText = "20",
        )
      }
      .copy(crossSectionAreaM2Text = "0.08")

    val cfg = assertValidConfig(edited)
    assertEquals("Left Gas", cfg.parameters.leftReference.label)
    assertEquals(1.5, cfg.parameters.leftReference.bufferLengthMeters, 0.0)
    assertEquals(1.5, cfg.parameters.leftReference.material.densityKgPerM3, 0.0)
    assertEquals(360.0, cfg.parameters.leftReference.material.relaxedSoundSpeedMPerS, 0.0)

    assertEquals("Right Liquid", cfg.parameters.rightReference.label)
    assertEquals(0.8, cfg.parameters.rightReference.bufferLengthMeters, 0.0)
    assertEquals(998.0, cfg.parameters.rightReference.material.densityKgPerM3, 0.0)
    assertEquals(1480.0, cfg.parameters.rightReference.material.relaxedSoundSpeedMPerS, 0.0)

    assertEquals("Custom Slab", cfg.parameters.interiorLayers[0].label)
    assertEquals(0.4, cfg.parameters.interiorLayers[0].thicknessMeters, 0.0)
    assertEquals(4.8, cfg.parameters.interiorLayers[0].material.densityKgPerM3, 0.0)
    assertEquals(0.08, cfg.parameters.crossSectionAreaM2, 0.0)
  }

  @Test
  fun relaxationMechanismEditingAndLosslessConversion_workWithoutMutatingPriorDraft() {
    val base = LayeredTimeDomainRegionEditorDraft.fromConfiguration(
      LayeredTimeDomainDefaults.defaultConfiguration(),
    )
    val target = LayeredTimeDomainRegionTarget.InteriorLayer(0)

    val withTwo = base
      .addMechanism(target, LayeredTimeDomainMechanismDraft("0.35", "0.0005"))
      .updateMechanism(target, 0, LayeredTimeDomainMechanismDraft("0.10", "0.0001"))

    assertEquals(1, base.interiorLayers[0].material.mechanisms.size)
    assertEquals(2, withTwo.interiorLayers[0].material.mechanisms.size)

    val twoCfg = assertValidConfig(withTwo)
    val mat2 = twoCfg.parameters.interiorLayers[0].material
    assertEquals(2, mat2.mechanismCount)
    assertFalse(mat2.isLossless)
    assertEquals(0.45, mat2.totalRelaxationStrength, 1e-12)

    val withOne = withTwo.removeMechanism(target, 1)
    assertEquals(1, withOne.interiorLayers[0].material.mechanisms.size)
    // Removing the final remaining mechanism is safely ignored.
    assertEquals(withOne, withOne.removeMechanism(target, 0))

    val losslessDraft = withTwo.makeMaterialLossless(target, "0.0004")
    assertTrue(losslessDraft.interiorLayers[0].material.isLosslessDraft)
    val losslessCfg = assertValidConfig(losslessDraft)
    assertTrue(losslessCfg.parameters.interiorLayers[0].material.isLossless)
    assertEquals(1, losslessCfg.parameters.interiorLayers[0].material.mechanismCount)
    assertEquals(0.0004, losslessCfg.parameters.interiorLayers[0].material.mechanisms[0].relaxationTimeSeconds, 0.0)
    assertEquals("Relaxing Slab", losslessCfg.parameters.interiorLayers[0].material.label)
  }

  @Test
  fun invalidNumericAndNonFiniteInputs_returnFieldSpecificIssuesWithNoPartialConfig() {
    val base = LayeredTimeDomainRegionEditorDraft.fromConfiguration(
      LayeredTimeDomainDefaults.defaultConfiguration(),
    )
    val bad = base
      .updateLeftReference {
        it.copy(
          bufferLengthMetersText = " ",
          cellCountText = "12.5",
          material = it.material.copy(
            densityKgPerM3Text = "NaN",
            relaxedSoundSpeedMPerSText = "Infinity",
            mechanisms = listOf(LayeredTimeDomainMechanismDraft("abc", "-Infinity")),
          ),
        )
      }
      .copy(
        crossSectionAreaM2Text = "0.0",
        leftRadiationImpedanceText = "-10.0",
        rightRadiationImpedanceText = "",
        maxCourantNumberText = "1.5",
        maxInternalSubstepsText = "0",
      )

    assertInvalidFields(
      bad,
      "leftReference.bufferLengthMeters",
      "leftReference.cellCount",
      "leftReference.densityKgPerM3",
      "leftReference.relaxedSoundSpeedMPerS",
      "leftReference.mechanisms[0].strength",
      "leftReference.mechanisms[0].relaxationTimeSeconds",
      "crossSectionAreaM2",
      "leftRadiationImpedancePaSPerM",
      "rightRadiationImpedancePaSPerM",
      "maxCourantNumber",
      "maxInternalSubsteps",
    )
  }

  @Test
  fun invalidGeometryCellCountsAndEmptyMechanisms_areRejectedWithoutSilentClamping() {
    val base = LayeredTimeDomainRegionEditorDraft.fromConfiguration(
      LayeredTimeDomainDefaults.defaultConfiguration(),
    )

    assertInvalidFields(
      base.updateInteriorLayer(0) { it.copy(thicknessMetersText = "-0.1", cellCountText = "0") },
      "interiorLayers[0].thicknessMeters",
      "interiorLayers[0].cellCount",
    )

    // Total cell count exceeding MAX_ACOUSTIC_CELLS (4096).
    assertInvalidFields(
      base.updateRightReference { it.copy(cellCountText = "4090") },
      "cellCount",
    )

    // Empty mechanisms list rejected explicitly.
    assertInvalidFields(
      base.updateMaterial(LayeredTimeDomainRegionTarget.RightReference) {
        it.copy(mechanisms = emptyList())
      },
      "rightReference.mechanisms",
    )

    // Negative mechanism strength rejected.
    assertInvalidFields(
      base.updateMechanism(
        LayeredTimeDomainRegionTarget.InteriorLayer(0),
        0,
        LayeredTimeDomainMechanismDraft("-0.05", "0.0"),
      ),
      "interiorLayers[0].mechanisms[0].strength",
      "interiorLayers[0].mechanisms[0].relaxationTimeSeconds",
    )
  }

  @Test
  fun invalidBoundaryAndInitialStateCombinations_areRejectedWithUsefulFields() {
    val base = LayeredTimeDomainRegionEditorDraft.fromConfiguration(
      LayeredTimeDomainDefaults.defaultConfiguration(),
    )

    // Standing-wave mode incompatible with radiating ends.
    assertInvalidFields(
      base.updateInitialState(
        LayeredTimeDomainInitialStateDraft.StandingWaveMode(
          modeNumberText = "1",
          strainAmplitudeText = "1e-4",
        ),
      ),
      "initialState.boundaryConditions",
    )

    // Valid standing-wave mode with RIGID_RIGID succeeds.
    val validStanding = base
      .updateBoundaryConditions(RelaxationAcousticBoundaryConditions.RIGID_RIGID)
      .updateInitialState(
        LayeredTimeDomainInitialStateDraft.StandingWaveMode(
          modeNumberText = "2",
          strainAmplitudeText = "5e-5",
          initializeUnrelaxedMemory = true,
        ),
      )
    val standingCfg = assertValidConfig(validStanding)
    assertEquals(RelaxationAcousticBoundaryConditions.RIGID_RIGID, standingCfg.parameters.boundaryConditions)
    assertTrue(standingCfg.initialStateSelection is LayeredTimeDomainInitialStateSelection.StandingWaveMode)

    // Gaussian pulse overlapping interface rejected.
    assertInvalidFields(
      base.updateInitialState(
        LayeredTimeDomainInitialStateDraft.GaussianPulse(
          amplitudePaText = "20.0",
          centerMetersText = "1.15",
          widthMetersText = "0.08",
          direction = AcousticPropagationDirection.RIGHT,
          sourceRegionIndex = 0,
        ),
      ),
      "initialState.pulseSupport",
    )

    // Out-of-range pulse sourceRegionIndex after deleting a layer is rejected rather than silently shifted.
    val shiftedDraft = base
      .updateInitialState(
        LayeredTimeDomainInitialStateDraft.GaussianPulse(
          amplitudePaText = "10.0",
          centerMetersText = "2.4",
          widthMetersText = "0.08",
          direction = AcousticPropagationDirection.LEFT,
          sourceRegionIndex = 2,
        ),
      )
      .removeInteriorLayer(0)
    assertInvalidFields(shiftedDraft, "initialState.sourceRegionIndex")

    // Invalid standing-wave inputs.
    assertInvalidFields(
      base
        .updateBoundaryConditions(RelaxationAcousticBoundaryConditions.OPEN_OPEN)
        .updateInitialState(
          LayeredTimeDomainInitialStateDraft.StandingWaveMode(
            modeNumberText = "0",
            strainAmplitudeText = "NaN",
          ),
        ),
      "initialState.modeNumber",
      "initialState.strainAmplitude",
    )

    // Equilibrium initial state works with all boundary presets.
    for (bc in listOf(
      RelaxationAcousticBoundaryConditions.RIGID_RIGID,
      RelaxationAcousticBoundaryConditions.OPEN_OPEN,
      RelaxationAcousticBoundaryConditions.RIGID_OPEN,
      RelaxationAcousticBoundaryConditions.OPEN_RIGID,
      RelaxationAcousticBoundaryConditions.RIGID_RADIATING,
      RelaxationAcousticBoundaryConditions.RADIATING_RIGID,
      RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      RelaxationAcousticBoundaryConditions.OPEN_RADIATING,
      RelaxationAcousticBoundaryConditions.RADIATING_OPEN,
    )) {
      val cfg = assertValidConfig(
        base
          .updateBoundaryConditions(bc)
          .updateInitialState(LayeredTimeDomainInitialStateDraft.Equilibrium),
      )
      assertEquals(bc, cfg.parameters.boundaryConditions)
      assertEquals(LayeredTimeDomainInitialStateSelection.Equilibrium, cfg.initialStateSelection)
    }
  }

  @Test
  fun failedDraftEdit_doesNotAffectPriorValidDraftOrBuild() {
    val original = LayeredTimeDomainRegionEditorDraft.fromConfiguration(
      LayeredTimeDomainDefaults.defaultConfiguration(),
    )
    val invalid = original.updateInteriorLayer(0) { it.copy(thicknessMetersText = "invalid") }

    assertNotEquals(original, invalid)
    assertTrue(invalid.buildConfiguration().isInvalid)
    assertNotNull(original.buildConfiguration().getOrNull())
  }
}
