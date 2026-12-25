package com.example.ui.acoustics

import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.AcousticRelaxationMaterial
import com.example.physics.acoustics.AcousticRelaxationMechanism
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationInteriorLayer
import com.example.physics.acoustics.LayeredRelaxationReferenceBuffer
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions

/**
 * Identifies a specific region inside a [LayeredTimeDomainRegionEditorDraft].
 *
 * - [LeftReference] maps to region index `0`.
 * - [InteriorLayer] maps to region index `interiorIndex + 1`.
 * - [RightReference] maps to region index `interiorLayers.size + 1`.
 */
sealed interface LayeredTimeDomainRegionTarget {
  data object LeftReference : LayeredTimeDomainRegionTarget
  data class InteriorLayer(val interiorIndex: Int) : LayeredTimeDomainRegionTarget
  data object RightReference : LayeredTimeDomainRegionTarget
}

/**
 * Immutable string-backed draft for a single causal Debye bulk-modulus relaxation mechanism.
 *
 * Numeric values are kept as raw text so blank, malformed, or out-of-range inputs can be
 * preserved and reported as structured validation issues without silent clamping.
 */
data class LayeredTimeDomainMechanismDraft(
  val strengthText: String,
  val relaxationTimeSecondsText: String,
) {
  companion object {
    const val DEFAULT_REFERENCE_TAU_SECONDS: Double = LayeredTimeDomainDefaults.DEFAULT_RELAXATION_TIME_S

    fun from(mechanism: AcousticRelaxationMechanism): LayeredTimeDomainMechanismDraft =
      LayeredTimeDomainMechanismDraft(
        strengthText = formatDraftDouble(mechanism.strength),
        relaxationTimeSecondsText = formatDraftDouble(mechanism.relaxationTimeSeconds),
      )

    fun lossless(
      referenceRelaxationTimeSecondsText: String = formatDraftDouble(DEFAULT_REFERENCE_TAU_SECONDS),
    ): LayeredTimeDomainMechanismDraft = LayeredTimeDomainMechanismDraft(
      strengthText = "0.0",
      relaxationTimeSecondsText = referenceRelaxationTimeSecondsText,
    )

    fun defaultRelaxing(): LayeredTimeDomainMechanismDraft = LayeredTimeDomainMechanismDraft(
      strengthText = formatDraftDouble(LayeredTimeDomainDefaults.DEFAULT_RELAXATION_STRENGTH),
      relaxationTimeSecondsText = formatDraftDouble(LayeredTimeDomainDefaults.DEFAULT_RELAXATION_TIME_S),
    )
  }
}

/**
 * Immutable string-backed draft for an [AcousticRelaxationMaterial].
 */
data class LayeredTimeDomainMaterialDraft(
  val label: String,
  val densityKgPerM3Text: String,
  val relaxedSoundSpeedMPerSText: String,
  val mechanisms: List<LayeredTimeDomainMechanismDraft>,
) {
  val isLosslessDraft: Boolean
    get() = mechanisms.isNotEmpty() && mechanisms.all { mech ->
      val parsed = mech.strengthText.trim().toDoubleOrNull()
      parsed != null && parsed.isFinite() && parsed == 0.0
    }

  /** Returns a new material draft with an appended relaxation mechanism. */
  fun addMechanism(
    mechanism: LayeredTimeDomainMechanismDraft = LayeredTimeDomainMechanismDraft.defaultRelaxing(),
  ): LayeredTimeDomainMaterialDraft = copy(mechanisms = mechanisms + mechanism)

  /** Returns a new material draft with the mechanism at [index] replaced, or `this` if out of range. */
  fun updateMechanism(
    index: Int,
    mechanism: LayeredTimeDomainMechanismDraft,
  ): LayeredTimeDomainMaterialDraft {
    if (index !in mechanisms.indices) return this
    val updated = mechanisms.toMutableList()
    updated[index] = mechanism
    return copy(mechanisms = updated.toList())
  }

  /**
   * Returns a new material draft with the mechanism at [index] removed.
   *
   * Because Stage 7A requires at least one mechanism per material, removing the final remaining
   * mechanism returns `this` unchanged rather than creating an invalid empty list. Use
   * [toLossless] to represent a lossless material explicitly.
   */
  fun removeMechanism(index: Int): LayeredTimeDomainMaterialDraft {
    if (index !in mechanisms.indices || mechanisms.size <= 1) return this
    val updated = mechanisms.toMutableList()
    updated.removeAt(index)
    return copy(mechanisms = updated.toList())
  }

  /** Converts this material draft to an explicit single-mechanism lossless representation. */
  fun toLossless(
    referenceRelaxationTimeSecondsText: String =
      mechanisms.firstOrNull()?.relaxationTimeSecondsText
        ?: formatDraftDouble(LayeredTimeDomainMechanismDraft.DEFAULT_REFERENCE_TAU_SECONDS),
  ): LayeredTimeDomainMaterialDraft = copy(
    mechanisms = listOf(LayeredTimeDomainMechanismDraft.lossless(referenceRelaxationTimeSecondsText)),
  )

  companion object {
    fun from(material: AcousticRelaxationMaterial): LayeredTimeDomainMaterialDraft =
      LayeredTimeDomainMaterialDraft(
        label = material.label,
        densityKgPerM3Text = formatDraftDouble(material.densityKgPerM3),
        relaxedSoundSpeedMPerSText = formatDraftDouble(material.relaxedSoundSpeedMPerS),
        mechanisms = material.mechanisms.map { LayeredTimeDomainMechanismDraft.from(it) },
      )

    fun defaultInterior(label: String = "Interior Layer"): LayeredTimeDomainMaterialDraft =
      LayeredTimeDomainMaterialDraft(
        label = label,
        densityKgPerM3Text = "4.8",
        relaxedSoundSpeedMPerSText = "500.0",
        mechanisms = listOf(LayeredTimeDomainMechanismDraft.defaultRelaxing()),
      )
  }
}

/**
 * Immutable draft for a computational outer reference buffer (`left` or `right`).
 */
data class LayeredTimeDomainReferenceBufferDraft(
  val label: String,
  val bufferLengthMetersText: String,
  val cellCountText: String,
  val material: LayeredTimeDomainMaterialDraft,
) {
  companion object {
    fun from(
      buffer: LayeredRelaxationReferenceBuffer,
      cellCount: Int,
    ): LayeredTimeDomainReferenceBufferDraft = LayeredTimeDomainReferenceBufferDraft(
      label = buffer.label,
      bufferLengthMetersText = formatDraftDouble(buffer.bufferLengthMeters),
      cellCountText = cellCount.toString(),
      material = LayeredTimeDomainMaterialDraft.from(buffer.material),
    )
  }
}

/**
 * Immutable draft for a single finite physical interior layer.
 */
data class LayeredTimeDomainInteriorLayerDraft(
  val label: String,
  val thicknessMetersText: String,
  val cellCountText: String,
  val material: LayeredTimeDomainMaterialDraft,
) {
  companion object {
    fun from(
      layer: LayeredRelaxationInteriorLayer,
      cellCount: Int,
    ): LayeredTimeDomainInteriorLayerDraft = LayeredTimeDomainInteriorLayerDraft(
      label = layer.label,
      thicknessMetersText = formatDraftDouble(layer.thicknessMeters),
      cellCountText = cellCount.toString(),
      material = LayeredTimeDomainMaterialDraft.from(layer.material),
    )

    fun defaultLayer(
      label: String = "Interior Layer",
      thicknessMetersText: String = formatDraftDouble(LayeredTimeDomainDefaults.DEFAULT_INTERIOR_THICKNESS_M),
      cellCountText: String = LayeredTimeDomainDefaults.DEFAULT_INTERIOR_CELL_COUNT.toString(),
      material: LayeredTimeDomainMaterialDraft = LayeredTimeDomainMaterialDraft.defaultInterior(label),
    ): LayeredTimeDomainInteriorLayerDraft = LayeredTimeDomainInteriorLayerDraft(
      label = label,
      thicknessMetersText = thicknessMetersText,
      cellCountText = cellCountText,
      material = material,
    )
  }
}

/**
 * Immutable draft for [LayeredTimeDomainInitialStateSelection].
 */
sealed interface LayeredTimeDomainInitialStateDraft {
  data object Equilibrium : LayeredTimeDomainInitialStateDraft

  data class GaussianPulse(
    val amplitudePaText: String,
    val centerMetersText: String,
    val widthMetersText: String,
    val direction: AcousticPropagationDirection,
    val sourceRegionIndex: Int,
    val useUnrelaxedImpedance: Boolean = true,
  ) : LayeredTimeDomainInitialStateDraft

  data class StandingWaveMode(
    val modeNumberText: String,
    val strainAmplitudeText: String,
    val initializeUnrelaxedMemory: Boolean = false,
  ) : LayeredTimeDomainInitialStateDraft

  companion object {
    fun from(selection: LayeredTimeDomainInitialStateSelection): LayeredTimeDomainInitialStateDraft =
      when (selection) {
        LayeredTimeDomainInitialStateSelection.Equilibrium -> Equilibrium
        is LayeredTimeDomainInitialStateSelection.GaussianPulse -> GaussianPulse(
          amplitudePaText = formatDraftDouble(selection.amplitudePa),
          centerMetersText = formatDraftDouble(selection.centerMeters),
          widthMetersText = formatDraftDouble(selection.widthMeters),
          direction = selection.direction,
          sourceRegionIndex = selection.sourceRegionIndex,
          useUnrelaxedImpedance = selection.useUnrelaxedImpedance,
        )
        is LayeredTimeDomainInitialStateSelection.StandingWaveMode -> StandingWaveMode(
          modeNumberText = selection.modeNumber.toString(),
          strainAmplitudeText = formatDraftDouble(selection.strainAmplitude),
          initializeUnrelaxedMemory = selection.initializeUnrelaxedMemory,
        )
      }
  }
}

/**
 * Immutable, Compose-independent draft representing an editable Layered Time-Domain configuration.
 *
 * Every transformation returns a new draft without mutating `this`, any Stage 7A object, or any
 * controller state.
 */
data class LayeredTimeDomainRegionEditorDraft(
  val leftReference: LayeredTimeDomainReferenceBufferDraft,
  val interiorLayers: List<LayeredTimeDomainInteriorLayerDraft>,
  val rightReference: LayeredTimeDomainReferenceBufferDraft,
  val crossSectionAreaM2Text: String,
  val boundaryConditions: RelaxationAcousticBoundaryConditions,
  val leftRadiationImpedanceText: String,
  val rightRadiationImpedanceText: String,
  val initialState: LayeredTimeDomainInitialStateDraft,
  val maxCourantNumberText: String,
  val maxInternalSubstepsText: String,
) {
  /** Total region count (`leftReference + interiorLayers + rightReference`). */
  val regionCount: Int get() = interiorLayers.size + 2

  /** Adds a new interior layer (with its paired cell count) at [insertIndex] (clamped to valid list bounds). */
  fun addInteriorLayer(
    layer: LayeredTimeDomainInteriorLayerDraft = LayeredTimeDomainInteriorLayerDraft.defaultLayer(
      label = "Layer ${interiorLayers.size + 1}",
    ),
    insertIndex: Int = interiorLayers.size,
  ): LayeredTimeDomainRegionEditorDraft {
    val updated = interiorLayers.toMutableList()
    val safeIndex = insertIndex.coerceIn(0, updated.size)
    updated.add(safeIndex, layer)
    return copy(interiorLayers = updated.toList())
  }

  /** Removes the interior layer (and its paired cell count) at [interiorIndex], or returns `this` if out of range. */
  fun removeInteriorLayer(interiorIndex: Int): LayeredTimeDomainRegionEditorDraft {
    if (interiorIndex !in interiorLayers.indices) return this
    val updated = interiorLayers.toMutableList()
    updated.removeAt(interiorIndex)
    return copy(interiorLayers = updated.toList())
  }

  /** Reorders an interior layer (with its paired cell count) from [fromIndex] to [toIndex], or returns `this` if invalid. */
  fun moveInteriorLayer(fromIndex: Int, toIndex: Int): LayeredTimeDomainRegionEditorDraft {
    if (fromIndex !in interiorLayers.indices || toIndex !in interiorLayers.indices || fromIndex == toIndex) {
      return this
    }
    val updated = interiorLayers.toMutableList()
    val item = updated.removeAt(fromIndex)
    updated.add(toIndex, item)
    return copy(interiorLayers = updated.toList())
  }

  /** Returns a new draft with the interior layer at [interiorIndex] replaced via [transform]. */
  fun updateInteriorLayer(
    interiorIndex: Int,
    transform: (LayeredTimeDomainInteriorLayerDraft) -> LayeredTimeDomainInteriorLayerDraft,
  ): LayeredTimeDomainRegionEditorDraft {
    if (interiorIndex !in interiorLayers.indices) return this
    val updated = interiorLayers.toMutableList()
    updated[interiorIndex] = transform(updated[interiorIndex])
    return copy(interiorLayers = updated.toList())
  }

  /** Returns a new draft with the left computational reference buffer updated via [transform]. */
  fun updateLeftReference(
    transform: (LayeredTimeDomainReferenceBufferDraft) -> LayeredTimeDomainReferenceBufferDraft,
  ): LayeredTimeDomainRegionEditorDraft = copy(leftReference = transform(leftReference))

  /** Returns a new draft with the right computational reference buffer updated via [transform]. */
  fun updateRightReference(
    transform: (LayeredTimeDomainReferenceBufferDraft) -> LayeredTimeDomainReferenceBufferDraft,
  ): LayeredTimeDomainRegionEditorDraft = copy(rightReference = transform(rightReference))

  /** Updates the material draft for [target] cleanly without affecting other regions. */
  fun updateMaterial(
    target: LayeredTimeDomainRegionTarget,
    transform: (LayeredTimeDomainMaterialDraft) -> LayeredTimeDomainMaterialDraft,
  ): LayeredTimeDomainRegionEditorDraft = when (target) {
    LayeredTimeDomainRegionTarget.LeftReference ->
      updateLeftReference { it.copy(material = transform(it.material)) }
    is LayeredTimeDomainRegionTarget.InteriorLayer ->
      updateInteriorLayer(target.interiorIndex) { it.copy(material = transform(it.material)) }
    LayeredTimeDomainRegionTarget.RightReference ->
      updateRightReference { it.copy(material = transform(it.material)) }
  }

  /** Appends a relaxation mechanism to the material of [target]. */
  fun addMechanism(
    target: LayeredTimeDomainRegionTarget,
    mechanism: LayeredTimeDomainMechanismDraft = LayeredTimeDomainMechanismDraft.defaultRelaxing(),
  ): LayeredTimeDomainRegionEditorDraft = updateMaterial(target) { it.addMechanism(mechanism) }

  /** Replaces the relaxation mechanism at [mechanismIndex] on [target]. */
  fun updateMechanism(
    target: LayeredTimeDomainRegionTarget,
    mechanismIndex: Int,
    mechanism: LayeredTimeDomainMechanismDraft,
  ): LayeredTimeDomainRegionEditorDraft =
    updateMaterial(target) { it.updateMechanism(mechanismIndex, mechanism) }

  /** Removes the relaxation mechanism at [mechanismIndex] on [target] (never removes the final mechanism). */
  fun removeMechanism(
    target: LayeredTimeDomainRegionTarget,
    mechanismIndex: Int,
  ): LayeredTimeDomainRegionEditorDraft =
    updateMaterial(target) { it.removeMechanism(mechanismIndex) }

  /** Converts the material of [target] to an explicit lossless single-mechanism representation. */
  fun makeMaterialLossless(
    target: LayeredTimeDomainRegionTarget,
    referenceRelaxationTimeSecondsText: String? = null,
  ): LayeredTimeDomainRegionEditorDraft = updateMaterial(target) { mat ->
    if (referenceRelaxationTimeSecondsText != null) {
      mat.toLossless(referenceRelaxationTimeSecondsText)
    } else {
      mat.toLossless()
    }
  }

  /** Updates the draft's boundary condition pair. */
  fun updateBoundaryConditions(
    boundaryConditions: RelaxationAcousticBoundaryConditions,
  ): LayeredTimeDomainRegionEditorDraft = copy(boundaryConditions = boundaryConditions)

  /** Updates the draft's initial-state selection. */
  fun updateInitialState(
    initialState: LayeredTimeDomainInitialStateDraft,
  ): LayeredTimeDomainRegionEditorDraft = copy(initialState = initialState)

  /** Validates and builds an immutable [LayeredTimeDomainConfiguration], or returns structured issues. */
  fun buildConfiguration(): LayeredTimeDomainValidationResult<LayeredTimeDomainConfiguration> =
    LayeredTimeDomainRegionEditorBuilder.build(this)

  companion object {
    /** Creates an editor draft preserving all supported values from [configuration]. */
    fun fromConfiguration(
      configuration: LayeredTimeDomainConfiguration,
    ): LayeredTimeDomainRegionEditorDraft {
      val p = configuration.parameters
      return LayeredTimeDomainRegionEditorDraft(
        leftReference = LayeredTimeDomainReferenceBufferDraft.from(
          buffer = p.leftReference,
          cellCount = p.leftBufferCellCount,
        ),
        interiorLayers = p.interiorLayers.mapIndexed { idx, layer ->
          LayeredTimeDomainInteriorLayerDraft.from(
            layer = layer,
            cellCount = p.interiorLayerCellCounts[idx],
          )
        },
        rightReference = LayeredTimeDomainReferenceBufferDraft.from(
          buffer = p.rightReference,
          cellCount = p.rightBufferCellCount,
        ),
        crossSectionAreaM2Text = formatDraftDouble(p.crossSectionAreaM2),
        boundaryConditions = p.boundaryConditions,
        leftRadiationImpedanceText = formatDraftDouble(p.leftRadiationImpedancePaSPerM),
        rightRadiationImpedanceText = formatDraftDouble(p.rightRadiationImpedancePaSPerM),
        initialState = LayeredTimeDomainInitialStateDraft.from(configuration.initialStateSelection),
        maxCourantNumberText = formatDraftDouble(configuration.maxCourantNumber),
        maxInternalSubstepsText = configuration.maxInternalSubsteps.toString(),
      )
    }
  }
}

/**
 * Pure validator and configuration builder converting [LayeredTimeDomainRegionEditorDraft] into
 * immutable Stage 7A and Stage 7B-R2.2 configuration objects.
 *
 * Delegates authoritative physics validation to Stage 7A constructors and
 * [LayeredTimeDomainValidator], never silently clamps invalid values, and never returns a
 * partially valid configuration.
 */
object LayeredTimeDomainRegionEditorBuilder {

  fun build(
    draft: LayeredTimeDomainRegionEditorDraft,
  ): LayeredTimeDomainValidationResult<LayeredTimeDomainConfiguration> {
    val issues = mutableListOf<LayeredTimeDomainValidationIssue>()

    // 1. Parse and build materials + buffers + interior layers (1:1 cell count alignment preserved).
    val leftMaterial = buildMaterial(draft.leftReference.material, "leftReference", issues)
    val leftLen = parsePositiveFiniteDouble(
      text = draft.leftReference.bufferLengthMetersText,
      field = "leftReference.bufferLengthMeters",
      label = "Left reference buffer length (m)",
      issues = issues,
    )
    val leftCells = parsePositiveInt(
      text = draft.leftReference.cellCountText,
      field = "leftReference.cellCount",
      label = "Left reference cell count",
      issues = issues,
    )
    val leftBuffer = if (leftMaterial != null && leftLen != null) {
      constructOrIssue(field = "leftReference", issues = issues) {
        LayeredRelaxationReferenceBuffer(
          material = leftMaterial,
          bufferLengthMeters = leftLen,
          label = draft.leftReference.label,
        )
      }
    } else {
      null
    }

    val interiorLayerList = mutableListOf<LayeredRelaxationInteriorLayer>()
    val interiorCellList = mutableListOf<Int>()
    var interiorOk = true
    draft.interiorLayers.forEachIndexed { idx, layerDraft ->
      val prefix = "interiorLayers[$idx]"
      val mat = buildMaterial(layerDraft.material, prefix, issues)
      val thickness = parsePositiveFiniteDouble(
        text = layerDraft.thicknessMetersText,
        field = "$prefix.thicknessMeters",
        label = "Interior layer ${idx + 1} thickness (m)",
        issues = issues,
      )
      val cells = parsePositiveInt(
        text = layerDraft.cellCountText,
        field = "$prefix.cellCount",
        label = "Interior layer ${idx + 1} cell count",
        issues = issues,
      )
      val builtLayer = if (mat != null && thickness != null) {
        constructOrIssue(field = prefix, issues = issues) {
          LayeredRelaxationInteriorLayer(
            material = mat,
            thicknessMeters = thickness,
            label = layerDraft.label,
          )
        }
      } else {
        null
      }
      if (builtLayer != null && cells != null) {
        interiorLayerList.add(builtLayer)
        interiorCellList.add(cells)
      } else {
        interiorOk = false
      }
    }

    val rightMaterial = buildMaterial(draft.rightReference.material, "rightReference", issues)
    val rightLen = parsePositiveFiniteDouble(
      text = draft.rightReference.bufferLengthMetersText,
      field = "rightReference.bufferLengthMeters",
      label = "Right reference buffer length (m)",
      issues = issues,
    )
    val rightCells = parsePositiveInt(
      text = draft.rightReference.cellCountText,
      field = "rightReference.cellCount",
      label = "Right reference cell count",
      issues = issues,
    )
    val rightBuffer = if (rightMaterial != null && rightLen != null) {
      constructOrIssue(field = "rightReference", issues = issues) {
        LayeredRelaxationReferenceBuffer(
          material = rightMaterial,
          bufferLengthMeters = rightLen,
          label = draft.rightReference.label,
        )
      }
    } else {
      null
    }

    // 2. Parse duct geometry, radiation impedances, and solver limits.
    val area = parsePositiveFiniteDouble(
      text = draft.crossSectionAreaM2Text,
      field = "crossSectionAreaM2",
      label = "Cross-section area (m²)",
      issues = issues,
    )
    val leftZ = parsePositiveFiniteDouble(
      text = draft.leftRadiationImpedanceText,
      field = "leftRadiationImpedancePaSPerM",
      label = "Left radiation impedance (Pa·s/m)",
      issues = issues,
    )
    val rightZ = parsePositiveFiniteDouble(
      text = draft.rightRadiationImpedanceText,
      field = "rightRadiationImpedancePaSPerM",
      label = "Right radiation impedance (Pa·s/m)",
      issues = issues,
    )
    val maxCourant = parseFiniteDouble(
      text = draft.maxCourantNumberText,
      field = "maxCourantNumber",
      label = "Max Courant number",
      issues = issues,
    )
    val maxSubsteps = parseInt(
      text = draft.maxInternalSubstepsText,
      field = "maxInternalSubsteps",
      label = "Max internal substeps",
      issues = issues,
    )
    if (maxCourant != null && maxSubsteps != null) {
      issues.addAll(
        LayeredTimeDomainValidator.validateSolverLimits(maxCourant, maxSubsteps).issuesOrEmpty(),
      )
    }

    // 3. Authoritative Stage 7A + R2.2 duct parameter validation.
    val params: LayeredRelaxationDuctParameters? = if (
      leftBuffer != null &&
      leftCells != null &&
      rightBuffer != null &&
      rightCells != null &&
      interiorOk &&
      area != null &&
      leftZ != null &&
      rightZ != null
    ) {
      when (
        val ductResult = LayeredTimeDomainValidator.validateDuctParameters(
          leftReference = leftBuffer,
          interiorLayers = interiorLayerList,
          rightReference = rightBuffer,
          crossSectionAreaM2 = area,
          leftBufferCellCount = leftCells,
          interiorLayerCellCounts = interiorCellList,
          rightBufferCellCount = rightCells,
          boundaryConditions = draft.boundaryConditions,
          leftRadiationImpedancePaSPerM = leftZ,
          rightRadiationImpedancePaSPerM = rightZ,
        )
      ) {
        is LayeredTimeDomainValidationResult.Valid -> ductResult.value
        is LayeredTimeDomainValidationResult.Invalid -> {
          issues.addAll(ductResult.issues)
          null
        }
      }
    } else {
      null
    }

    // 4. Parse and validate initial state (delegating cross-checks to R2.2 validator).
    val selection: LayeredTimeDomainInitialStateSelection? =
      buildInitialState(draft.initialState, params, issues)

    if (issues.isNotEmpty() || params == null || selection == null || maxCourant == null || maxSubsteps == null) {
      return LayeredTimeDomainValidationResult.Invalid(issues)
    }

    // 5. Final authoritative configuration validation.
    return try {
      LayeredTimeDomainValidator.validateConfiguration(
        parameters = params,
        initialStateSelection = selection,
        maxCourantNumber = maxCourant,
        maxInternalSubsteps = maxSubsteps,
      )
    } catch (e: IllegalArgumentException) {
      LayeredTimeDomainValidationResult.invalid(
        field = "configuration",
        message = e.message ?: "Invalid layered time-domain configuration.",
      )
    }
  }

  private fun buildMaterial(
    draft: LayeredTimeDomainMaterialDraft,
    prefix: String,
    issues: MutableList<LayeredTimeDomainValidationIssue>,
  ): AcousticRelaxationMaterial? {
    val rho = parsePositiveFiniteDouble(
      text = draft.densityKgPerM3Text,
      field = "$prefix.densityKgPerM3",
      label = "$prefix density (kg/m³)",
      issues = issues,
    )
    val c0 = parsePositiveFiniteDouble(
      text = draft.relaxedSoundSpeedMPerSText,
      field = "$prefix.relaxedSoundSpeedMPerS",
      label = "$prefix relaxed sound speed (m/s)",
      issues = issues,
    )
    if (draft.mechanisms.isEmpty()) {
      issues.add(
        LayeredTimeDomainValidationIssue(
          field = "$prefix.mechanisms",
          message = "At least one relaxation mechanism is required for $prefix.",
        ),
      )
      return null
    }

    val mechanisms = mutableListOf<AcousticRelaxationMechanism>()
    var mechsOk = true
    draft.mechanisms.forEachIndexed { idx, mechDraft ->
      val mPrefix = "$prefix.mechanisms[$idx]"
      val strength = parseFiniteDouble(
        text = mechDraft.strengthText,
        field = "$mPrefix.strength",
        label = "$mPrefix strength Δ",
        issues = issues,
      )
      val tau = parseFiniteDouble(
        text = mechDraft.relaxationTimeSecondsText,
        field = "$mPrefix.relaxationTimeSeconds",
        label = "$mPrefix relaxation time τ (s)",
        issues = issues,
      )
      if (strength != null && tau != null) {
        when (val result = LayeredTimeDomainValidator.validateRelaxationMechanism(strength, tau)) {
          is LayeredTimeDomainValidationResult.Valid -> mechanisms.add(result.value)
          is LayeredTimeDomainValidationResult.Invalid -> {
            mechsOk = false
            result.issues.forEach { issue ->
              val mappedField = when (issue.field) {
                "relaxationStrength" -> "$mPrefix.strength"
                "relaxationTimeSeconds" -> "$mPrefix.relaxationTimeSeconds"
                else -> mPrefix
              }
              issues.add(LayeredTimeDomainValidationIssue(field = mappedField, message = issue.message))
            }
          }
        }
      } else {
        mechsOk = false
      }
    }

    if (rho == null || c0 == null || !mechsOk) return null

    return constructOrIssue(field = "$prefix.material", issues = issues) {
      if (mechanisms.size == 1 && mechanisms[0].strength == 0.0) {
        AcousticRelaxationMaterial.lossless(
          densityKgPerM3 = rho,
          soundSpeedMPerS = c0,
          referenceRelaxationTimeSeconds = mechanisms[0].relaxationTimeSeconds,
          label = draft.label,
        )
      } else {
        AcousticRelaxationMaterial(
          densityKgPerM3 = rho,
          relaxedSoundSpeedMPerS = c0,
          mechanisms = mechanisms,
          label = draft.label,
        )
      }
    }
  }

  private fun buildInitialState(
    draft: LayeredTimeDomainInitialStateDraft,
    parameters: LayeredRelaxationDuctParameters?,
    issues: MutableList<LayeredTimeDomainValidationIssue>,
  ): LayeredTimeDomainInitialStateSelection? = when (draft) {
    LayeredTimeDomainInitialStateDraft.Equilibrium ->
      LayeredTimeDomainInitialStateSelection.Equilibrium

    is LayeredTimeDomainInitialStateDraft.GaussianPulse -> {
      val amplitude = parseFiniteDouble(
        text = draft.amplitudePaText,
        field = "initialState.amplitudePa",
        label = "Pulse amplitude (Pa)",
        issues = issues,
      )
      val center = parseFiniteDouble(
        text = draft.centerMetersText,
        field = "initialState.centerMeters",
        label = "Pulse center (m)",
        issues = issues,
      )
      val width = parsePositiveFiniteDouble(
        text = draft.widthMetersText,
        field = "initialState.widthMeters",
        label = "Pulse width (m)",
        issues = issues,
      )
      if (amplitude == null || center == null || width == null) {
        null
      } else if (parameters != null) {
        when (
          val result = LayeredTimeDomainValidator.validateGaussianPulse(
            parameters = parameters,
            amplitudePa = amplitude,
            centerMeters = center,
            widthMeters = width,
            direction = draft.direction,
            sourceRegionIndex = draft.sourceRegionIndex,
            useUnrelaxedImpedance = draft.useUnrelaxedImpedance,
          )
        ) {
          is LayeredTimeDomainValidationResult.Valid -> result.value
          is LayeredTimeDomainValidationResult.Invalid -> {
            result.issues.forEach { issue ->
              issues.add(
                LayeredTimeDomainValidationIssue(
                  field = "initialState.${issue.field}",
                  message = issue.message,
                ),
              )
            }
            null
          }
        }
      } else {
        null
      }
    }

    is LayeredTimeDomainInitialStateDraft.StandingWaveMode -> {
      val modeNumber = parsePositiveInt(
        text = draft.modeNumberText,
        field = "initialState.modeNumber",
        label = "Standing-wave mode number",
        issues = issues,
      )
      val strain = parseFiniteDouble(
        text = draft.strainAmplitudeText,
        field = "initialState.strainAmplitude",
        label = "Standing-wave strain amplitude",
        issues = issues,
      )
      if (modeNumber == null || strain == null) {
        null
      } else if (parameters != null) {
        when (
          val result = LayeredTimeDomainValidator.validateStandingWaveMode(
            parameters = parameters,
            modeNumber = modeNumber,
            strainAmplitude = strain,
            initializeUnrelaxedMemory = draft.initializeUnrelaxedMemory,
          )
        ) {
          is LayeredTimeDomainValidationResult.Valid -> result.value
          is LayeredTimeDomainValidationResult.Invalid -> {
            result.issues.forEach { issue ->
              issues.add(
                LayeredTimeDomainValidationIssue(
                  field = "initialState.${issue.field}",
                  message = issue.message,
                ),
              )
            }
            null
          }
        }
      } else {
        null
      }
    }
  }

  private fun parseFiniteDouble(
    text: String,
    field: String,
    label: String,
    issues: MutableList<LayeredTimeDomainValidationIssue>,
  ): Double? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) {
      issues.add(LayeredTimeDomainValidationIssue(field, "$label must not be blank."))
      return null
    }
    val value = trimmed.toDoubleOrNull()
    if (value == null) {
      issues.add(LayeredTimeDomainValidationIssue(field, "$label is not a valid number (got '$trimmed')."))
      return null
    }
    if (!value.isFinite()) {
      issues.add(LayeredTimeDomainValidationIssue(field, "$label must be finite (got '$trimmed')."))
      return null
    }
    return value
  }

  private fun parsePositiveFiniteDouble(
    text: String,
    field: String,
    label: String,
    issues: MutableList<LayeredTimeDomainValidationIssue>,
  ): Double? {
    val value = parseFiniteDouble(text, field, label, issues) ?: return null
    if (value <= 0.0) {
      issues.add(LayeredTimeDomainValidationIssue(field, "$label must be > 0 (got $value)."))
      return null
    }
    return value
  }

  private fun parseInt(
    text: String,
    field: String,
    label: String,
    issues: MutableList<LayeredTimeDomainValidationIssue>,
  ): Int? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) {
      issues.add(LayeredTimeDomainValidationIssue(field, "$label must not be blank."))
      return null
    }
    val value = trimmed.toIntOrNull()
    if (value == null) {
      issues.add(LayeredTimeDomainValidationIssue(field, "$label must be a valid integer (got '$trimmed')."))
      return null
    }
    return value
  }

  private fun parsePositiveInt(
    text: String,
    field: String,
    label: String,
    issues: MutableList<LayeredTimeDomainValidationIssue>,
  ): Int? {
    val value = parseInt(text, field, label, issues) ?: return null
    if (value < 1) {
      issues.add(LayeredTimeDomainValidationIssue(field, "$label must be >= 1 (got $value)."))
      return null
    }
    return value
  }

  private inline fun <T> constructOrIssue(
    field: String,
    issues: MutableList<LayeredTimeDomainValidationIssue>,
    block: () -> T,
  ): T? = try {
    block()
  } catch (e: IllegalArgumentException) {
    issues.add(
      LayeredTimeDomainValidationIssue(
        field = field,
        message = e.message ?: "Invalid parameter for $field.",
      ),
    )
    null
  }
}

/** Exact lossless IEEE-754 decimal text representation for round-trip draft preservation. */
internal fun formatDraftDouble(value: Double): String = java.lang.Double.toString(value)
