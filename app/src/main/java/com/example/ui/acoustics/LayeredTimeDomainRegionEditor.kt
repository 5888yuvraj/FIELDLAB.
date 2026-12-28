package com.example.ui.acoustics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import com.example.physics.acoustics.RelaxationEndCondition
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabOnAccent
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle

private val editorAccent: Color
  @Composable get() = LabTokens.colors.branches.accentFor(LabBranchId.ACOUSTICS)

private val editorAccentContainer: Color
  @Composable get() = editorAccent.copy(alpha = 0.16f)

private val BoundaryPresets: List<Pair<String, RelaxationAcousticBoundaryConditions>> = listOf(
  "rigid_rigid" to RelaxationAcousticBoundaryConditions.RIGID_RIGID,
  "open_open" to RelaxationAcousticBoundaryConditions.OPEN_OPEN,
  "rigid_open" to RelaxationAcousticBoundaryConditions.RIGID_OPEN,
  "open_rigid" to RelaxationAcousticBoundaryConditions.OPEN_RIGID,
  "rigid_radiating" to RelaxationAcousticBoundaryConditions.RIGID_RADIATING,
  "radiating_rigid" to RelaxationAcousticBoundaryConditions.RADIATING_RIGID,
  "radiating_radiating" to RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
  "open_radiating" to RelaxationAcousticBoundaryConditions.OPEN_RADIATING,
  "radiating_open" to RelaxationAcousticBoundaryConditions.RADIATING_OPEN,
)

/**
 * Controller-connected standalone Region & Material Editor card backed by the R6B immutable draft
 * model and R3 [LayeredTimeDomainController].
 *
 * Edits happen purely in a local draft. Valid Apply calls [LayeredTimeDomainController.applyValidatedConfiguration],
 * which replaces the active engine at `t = 0 s` (`READY`) without auto-resuming. Invalid Apply
 * preserves both the active simulation and the user's draft intact.
 */
@Composable
fun LayeredTimeDomainRegionEditorCard(
  controller: LayeredTimeDomainController,
  modifier: Modifier = Modifier,
  isApplying: Boolean = false,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val committedConfig = uiState.configuration

  var draft by remember {
    mutableStateOf(LayeredTimeDomainRegionEditorDraft.fromConfiguration(committedConfig))
  }
  var selectedTarget by remember {
    mutableStateOf(targetForRegionIndex(uiState.selectedRegionIndex, draft))
  }
  var validationIssues by remember {
    mutableStateOf<List<LayeredTimeDomainValidationIssue>>(emptyList())
  }
  var localApplying by remember { mutableStateOf(false) }

  // Keep draft synchronized when committed configuration changes externally (e.g. Apply / reset).
  LaunchedEffect(committedConfig) {
    val refreshed = LayeredTimeDomainRegionEditorDraft.fromConfiguration(committedConfig)
    draft = refreshed
    selectedTarget = clampTarget(selectedTarget, refreshed)
    validationIssues = emptyList()
    localApplying = false
  }

  val busy = isApplying || localApplying

  LayeredTimeDomainRegionEditor(
    committedConfiguration = committedConfig,
    draft = draft,
    selectedTarget = clampTarget(selectedTarget, draft),
    validationIssues = validationIssues,
    isApplying = busy,
    playbackState = uiState.playbackState,
    onSelectTarget = { target ->
      selectedTarget = target
      val committedIdx = regionIndexForTarget(target, draft)
      if (committedIdx in 0 until committedConfig.parameters.regionCount) {
        controller.selectRegion(committedIdx)
      }
    },
    onDraftChange = { nextDraft ->
      draft = nextDraft
      selectedTarget = clampTarget(selectedTarget, nextDraft)
    },
    onApply = {
      if (busy) return@LayeredTimeDomainRegionEditor
      localApplying = true
      try {
        when (val built = LayeredTimeDomainRegionEditorBuilder.build(draft)) {
          is LayeredTimeDomainValidationResult.Invalid -> {
            validationIssues = built.issues
          }
          is LayeredTimeDomainValidationResult.Valid -> {
            val cfg = built.value
            when (
              val applied = controller.applyValidatedConfiguration(
                parameters = cfg.parameters,
                initialStateSelection = cfg.initialStateSelection,
                maxCourantNumber = cfg.maxCourantNumber,
                maxInternalSubsteps = cfg.maxInternalSubsteps,
              )
            ) {
              is LayeredTimeDomainValidationResult.Invalid -> {
                validationIssues = applied.issues
              }
              is LayeredTimeDomainValidationResult.Valid -> {
                validationIssues = emptyList()
                draft = LayeredTimeDomainRegionEditorDraft.fromConfiguration(applied.value)
                selectedTarget = clampTarget(selectedTarget, draft)
              }
            }
          }
        }
      } finally {
        localApplying = false
      }
    },
    onRevert = {
      if (busy) return@LayeredTimeDomainRegionEditor
      val reverted = LayeredTimeDomainRegionEditorDraft.fromConfiguration(committedConfig)
      draft = reverted
      selectedTarget = clampTarget(selectedTarget, reverted)
      validationIssues = emptyList()
    },
    modifier = modifier,
  )
}

/**
 * Reusable stateless Compose UI for the Layered Time-Domain Region Editor.
 *
 * Uses flat divider-separated sections to avoid excessive nested card clutter and wraps cleanly
 * on narrow (`320.dp`) viewports.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LayeredTimeDomainRegionEditor(
  committedConfiguration: LayeredTimeDomainConfiguration,
  draft: LayeredTimeDomainRegionEditorDraft,
  selectedTarget: LayeredTimeDomainRegionTarget,
  validationIssues: List<LayeredTimeDomainValidationIssue>,
  onSelectTarget: (LayeredTimeDomainRegionTarget) -> Unit,
  onDraftChange: (LayeredTimeDomainRegionEditorDraft) -> Unit,
  onApply: () -> Unit,
  onRevert: () -> Unit,
  modifier: Modifier = Modifier,
  isApplying: Boolean = false,
  playbackState: LayeredTimeDomainPlaybackState? = null,
) {
  val committedDraft = remember(committedConfiguration) {
    LayeredTimeDomainRegionEditorDraft.fromConfiguration(committedConfiguration)
  }
  val isDirty = draft != committedDraft
  val canApply = !isApplying && isDirty
  val canRevert = !isApplying && (isDirty || validationIssues.isNotEmpty())
  val safeTarget = clampTarget(selectedTarget, draft)
  val issueByField = remember(validationIssues) {
    validationIssues.groupBy({ it.field }, { it.message })
  }

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("layered_td_editor_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header + dirty/status indicator.
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Region & Material Editor",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = LabTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "Draft edits stay isolated until Apply.",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = LabTextMuted,
          )
        }
        Surface(
          color = when {
            isApplying -> LabSurfaceElevated
            isDirty -> LabAmber.copy(alpha = 0.16f)
            else -> editorAccentContainer
          },
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier
            .semantics(mergeDescendants = true) {}
            .testTag("layered_td_editor_status"),
        ) {
          Text(
            text = when {
              isApplying -> "APPLYING"
              isDirty -> "UNSAVED"
              playbackState != null -> playbackState.label
              else -> "SYNCED"
            },
            style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
            color = when {
              isApplying -> LabTextSecondary
              isDirty -> LabAmber
              else -> editorAccent
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }

      // 1. Region navigation strip (reference buffers clearly distinguished from physical layers).
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("layered_td_editor_regions"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = "Regions (${draft.regionCount}: 2 ref. buffers, ${draft.interiorLayers.size} physical)",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          RegionSelectChip(
            title = draft.leftReference.label.ifBlank { "Left Reference" },
            kindLabel = "Ref. Buffer",
            summary = "ρ=${draft.leftReference.material.densityKgPerM3Text} c₀=${draft.leftReference.material.relaxedSoundSpeedMPerSText}",
            sizeInfo = "${draft.leftReference.bufferLengthMetersText} m • ${draft.leftReference.cellCountText} cells",
            isReferenceBuffer = true,
            isSelected = safeTarget == LayeredTimeDomainRegionTarget.LeftReference,
            enabled = !isApplying,
            onClick = { onSelectTarget(LayeredTimeDomainRegionTarget.LeftReference) },
            modifier = Modifier.testTag("layered_td_editor_region_left"),
          )

          draft.interiorLayers.forEachIndexed { idx, layer ->
            val target = LayeredTimeDomainRegionTarget.InteriorLayer(idx)
            RegionSelectChip(
              title = layer.label.ifBlank { "Layer ${idx + 1}" },
              kindLabel = "Physical",
              summary = "ρ=${layer.material.densityKgPerM3Text} c₀=${layer.material.relaxedSoundSpeedMPerSText}",
              sizeInfo = "${layer.thicknessMetersText} m • ${layer.cellCountText} cells",
              isReferenceBuffer = false,
              isSelected = safeTarget == target,
              enabled = !isApplying,
              onClick = { onSelectTarget(target) },
              modifier = Modifier.testTag("layered_td_editor_region_interior_$idx"),
            )
          }

          RegionSelectChip(
            title = draft.rightReference.label.ifBlank { "Right Reference" },
            kindLabel = "Ref. Buffer",
            summary = "ρ=${draft.rightReference.material.densityKgPerM3Text} c₀=${draft.rightReference.material.relaxedSoundSpeedMPerSText}",
            sizeInfo = "${draft.rightReference.bufferLengthMetersText} m • ${draft.rightReference.cellCountText} cells",
            isReferenceBuffer = true,
            isSelected = safeTarget == LayeredTimeDomainRegionTarget.RightReference,
            enabled = !isApplying,
            onClick = { onSelectTarget(LayeredTimeDomainRegionTarget.RightReference) },
            modifier = Modifier.testTag("layered_td_editor_region_right"),
          )
        }

        // Physical interior layer add / reorder / destructive remove actions.
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          CompactActionButton(
            label = "+ Add Layer",
            accent = editorAccent,
            enabled = !isApplying,
            contentDescription = "Add physical interior layer",
            onClick = {
              val insertIdx = draft.interiorLayers.size
              val updated = draft.addInteriorLayer(insertIndex = insertIdx)
              onDraftChange(updated)
              onSelectTarget(LayeredTimeDomainRegionTarget.InteriorLayer(insertIdx))
            },
            modifier = Modifier.testTag("layered_td_editor_add_layer"),
          )

          if (safeTarget is LayeredTimeDomainRegionTarget.InteriorLayer) {
            val idx = safeTarget.interiorIndex
            val canPrev = !isApplying && idx > 0
            val canNext = !isApplying && idx < draft.interiorLayers.lastIndex

            CompactActionButton(
              label = "Move ←",
              accent = LabTextSecondary,
              enabled = canPrev,
              contentDescription = "Move physical layer earlier",
              onClick = {
                val updated = draft.moveInteriorLayer(idx, idx - 1)
                onDraftChange(updated)
                onSelectTarget(LayeredTimeDomainRegionTarget.InteriorLayer(idx - 1))
              },
              modifier = Modifier.testTag("layered_td_editor_move_prev"),
            )
            CompactActionButton(
              label = "Move →",
              accent = LabTextSecondary,
              enabled = canNext,
              contentDescription = "Move physical layer later",
              onClick = {
                val updated = draft.moveInteriorLayer(idx, idx + 1)
                onDraftChange(updated)
                onSelectTarget(LayeredTimeDomainRegionTarget.InteriorLayer(idx + 1))
              },
              modifier = Modifier.testTag("layered_td_editor_move_next"),
            )
            CompactActionButton(
              label = "Remove Layer",
              accent = LabDanger,
              enabled = !isApplying,
              isDestructive = true,
              contentDescription = "Remove physical interior layer (destructive action)",
              onClick = {
                val updated = draft.removeInteriorLayer(idx)
                val nextTarget = selectTargetAfterRemove(idx, updated)
                onDraftChange(updated)
                onSelectTarget(nextTarget)
              },
              modifier = Modifier.testTag("layered_td_editor_remove_layer"),
            )
          }
        }
      }

      HorizontalDivider(color = LabBorderSubtle.copy(alpha = 0.7f))

      // 2. Selected region geometry, material, and relaxation mechanism editor.
      SelectedRegionPanel(
        draft = draft,
        target = safeTarget,
        issueByField = issueByField,
        enabled = !isApplying,
        onDraftChange = onDraftChange,
      )

      HorizontalDivider(color = LabBorderSubtle.copy(alpha = 0.7f))

      // 3. Duct area, all 9 boundary presets, radiation impedances, and solver limits.
      DuctBoundaryAndSolverSection(
        draft = draft,
        issueByField = issueByField,
        enabled = !isApplying,
        onDraftChange = onDraftChange,
      )

      HorizontalDivider(color = LabBorderSubtle.copy(alpha = 0.7f))

      // 4. Initial-state selection & parameters.
      InitialStateSection(
        draft = draft,
        issueByField = issueByField,
        enabled = !isApplying,
        onDraftChange = onDraftChange,
      )

      // 5. Validation summary banner.
      if (validationIssues.isNotEmpty()) {
        Surface(
          color = LabDanger.copy(alpha = 0.12f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.55f)),
          modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
              contentDescription = "Validation failed with ${validationIssues.size} issues"
            }
            .testTag("layered_td_editor_validation_summary"),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = "Validation Issues (${validationIssues.size}) — active simulation unchanged",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = LabDanger,
            )
            validationIssues.forEach { issue ->
              Text(
                text = "• ${issue.field}: ${issue.message}",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = LabTextPrimary,
              )
            }
          }
        }
      }

      // 6. Apply / Revert action row.
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = onApply,
          enabled = canApply,
          colors = ButtonDefaults.buttonColors(
            containerColor = editorAccent,
            contentColor = LabOnAccent,
            disabledContainerColor = LabSurfaceElevated,
            disabledContentColor = LabTextMuted,
          ),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .semantics {
              contentDescription = "Apply validated configuration and reset simulation to READY"
            }
            .testTag("layered_td_editor_apply_button"),
        ) {
          Text(
            text = if (isApplying) "Applying…" else "Apply",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
          )
        }
        OutlinedButton(
          onClick = onRevert,
          enabled = canRevert,
          border = BorderStroke(1.dp, if (canRevert) editorAccent.copy(alpha = 0.6f) else LabTokens.colors.borderSubtle),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .semantics {
              contentDescription = "Revert draft to latest committed configuration"
            }
            .testTag("layered_td_editor_revert_button"),
        ) {
          Text(
            text = "Revert",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (canRevert) LabTextPrimary else LabTextMuted,
            maxLines = 1,
          )
        }
      }

      Text(
        text = "Apply replaces the solver at t = 0 s (READY) and never resumes playback automatically.",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
        color = LabTextMuted,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectedRegionPanel(
  draft: LayeredTimeDomainRegionEditorDraft,
  target: LayeredTimeDomainRegionTarget,
  issueByField: Map<String, List<String>>,
  enabled: Boolean,
  onDraftChange: (LayeredTimeDomainRegionEditorDraft) -> Unit,
) {
  val prefix = fieldPrefixFor(target)
  val title: String
  val lengthLabel: String
  val labelText: String
  val lengthText: String
  val cellCountText: String
  val material: LayeredTimeDomainMaterialDraft
  val isRef: Boolean

  when (target) {
    LayeredTimeDomainRegionTarget.LeftReference -> {
      title = "Left Reference Buffer (Computational)"
      lengthLabel = "Buffer Length (m)"
      labelText = draft.leftReference.label
      lengthText = draft.leftReference.bufferLengthMetersText
      cellCountText = draft.leftReference.cellCountText
      material = draft.leftReference.material
      isRef = true
    }
    is LayeredTimeDomainRegionTarget.InteriorLayer -> {
      val layer = draft.interiorLayers[target.interiorIndex]
      title = "Interior Layer ${target.interiorIndex + 1} (Physical)"
      lengthLabel = "Thickness (m)"
      labelText = layer.label
      lengthText = layer.thicknessMetersText
      cellCountText = layer.cellCountText
      material = layer.material
      isRef = false
    }
    LayeredTimeDomainRegionTarget.RightReference -> {
      title = "Right Reference Buffer (Computational)"
      lengthLabel = "Buffer Length (m)"
      labelText = draft.rightReference.label
      lengthText = draft.rightReference.bufferLengthMetersText
      cellCountText = draft.rightReference.cellCountText
      material = draft.rightReference.material
      isRef = true
    }
  }

  val lengthFieldKey = if (isRef) "$prefix.bufferLengthMeters" else "$prefix.thicknessMeters"

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("layered_td_editor_selected_panel"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleSmall.copy(
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
      ),
      color = if (isRef) LabTextSecondary else LabAmber,
      modifier = Modifier.testTag("layered_td_editor_selected_title"),
    )

    EditorTextField(
      value = labelText,
      label = "Region Label",
      error = null,
      enabled = enabled,
      keyboardType = KeyboardType.Text,
      onValueChange = { next ->
        val updated = when (target) {
          LayeredTimeDomainRegionTarget.LeftReference ->
            draft.updateLeftReference { it.copy(label = next) }
          is LayeredTimeDomainRegionTarget.InteriorLayer ->
            draft.updateInteriorLayer(target.interiorIndex) { it.copy(label = next) }
          LayeredTimeDomainRegionTarget.RightReference ->
            draft.updateRightReference { it.copy(label = next) }
        }
        onDraftChange(updated)
      },
      modifier = Modifier.testTag("layered_td_editor_field_label"),
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      EditorTextField(
        value = lengthText,
        label = lengthLabel,
        error = issueByField[lengthFieldKey]?.firstOrNull(),
        enabled = enabled,
        keyboardType = KeyboardType.Decimal,
        onValueChange = { next ->
          val updated = when (target) {
            LayeredTimeDomainRegionTarget.LeftReference ->
              draft.updateLeftReference { it.copy(bufferLengthMetersText = next) }
            is LayeredTimeDomainRegionTarget.InteriorLayer ->
              draft.updateInteriorLayer(target.interiorIndex) { it.copy(thicknessMetersText = next) }
            LayeredTimeDomainRegionTarget.RightReference ->
              draft.updateRightReference { it.copy(bufferLengthMetersText = next) }
          }
          onDraftChange(updated)
        },
        modifier = Modifier
          .weight(1f)
          .testTag("layered_td_editor_field_length"),
      )
      EditorTextField(
        value = cellCountText,
        label = "Cells",
        error = issueByField["$prefix.cellCount"]?.firstOrNull()
          ?: issueByField["cellCount"]?.firstOrNull(),
        enabled = enabled,
        keyboardType = KeyboardType.Number,
        onValueChange = { next ->
          val updated = when (target) {
            LayeredTimeDomainRegionTarget.LeftReference ->
              draft.updateLeftReference { it.copy(cellCountText = next) }
            is LayeredTimeDomainRegionTarget.InteriorLayer ->
              draft.updateInteriorLayer(target.interiorIndex) { it.copy(cellCountText = next) }
            LayeredTimeDomainRegionTarget.RightReference ->
              draft.updateRightReference { it.copy(cellCountText = next) }
          }
          onDraftChange(updated)
        },
        modifier = Modifier
          .weight(1f)
          .testTag("layered_td_editor_field_cells"),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      EditorTextField(
        value = material.densityKgPerM3Text,
        label = "Density ρ (kg/m³)",
        error = issueByField["$prefix.densityKgPerM3"]?.firstOrNull(),
        enabled = enabled,
        keyboardType = KeyboardType.Decimal,
        onValueChange = { next ->
          onDraftChange(draft.updateMaterial(target) { it.copy(densityKgPerM3Text = next) })
        },
        modifier = Modifier
          .weight(1f)
          .testTag("layered_td_editor_field_density"),
      )
      EditorTextField(
        value = material.relaxedSoundSpeedMPerSText,
        label = "Sound Speed c₀ (m/s)",
        error = issueByField["$prefix.relaxedSoundSpeedMPerS"]?.firstOrNull(),
        enabled = enabled,
        keyboardType = KeyboardType.Decimal,
        onValueChange = { next ->
          onDraftChange(draft.updateMaterial(target) { it.copy(relaxedSoundSpeedMPerSText = next) })
        },
        modifier = Modifier
          .weight(1f)
          .testTag("layered_td_editor_field_c0"),
      )
    }

    // Relaxation mechanisms list + lossless conversion.
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .testTag("layered_td_editor_mechanisms"),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (material.isLosslessDraft) {
            "Relaxation Mechanisms (Lossless)"
          } else {
            "Relaxation Mechanisms (${material.mechanisms.size})"
          },
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          color = if (material.isLosslessDraft) LabEmerald else LabTextPrimary,
        )
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        CompactActionButton(
          label = "+ Add Mech",
          accent = editorAccent,
          enabled = enabled,
          contentDescription = "Add causal relaxation mechanism",
          onClick = { onDraftChange(draft.addMechanism(target)) },
          modifier = Modifier.testTag("layered_td_editor_add_mech"),
        )
        CompactActionButton(
          label = "Make Lossless",
          accent = LabEmerald,
          enabled = enabled && !material.isLosslessDraft,
          contentDescription = "Convert material to explicit lossless representation",
          onClick = { onDraftChange(draft.makeMaterialLossless(target)) },
          modifier = Modifier.testTag("layered_td_editor_make_lossless"),
        )
      }

      material.mechanisms.forEachIndexed { mIdx, mech ->
        val mPrefix = "$prefix.mechanisms[$mIdx]"
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            EditorTextField(
              value = mech.strengthText,
              label = "Δ${mIdx + 1}",
              error = issueByField["$mPrefix.strength"]?.firstOrNull(),
              enabled = enabled,
              keyboardType = KeyboardType.Decimal,
              onValueChange = { next ->
                onDraftChange(
                  draft.updateMechanism(target, mIdx, mech.copy(strengthText = next)),
                )
              },
              modifier = Modifier
                .weight(1f)
                .testTag("layered_td_editor_mech_${mIdx}_strength"),
            )
            EditorTextField(
              value = mech.relaxationTimeSecondsText,
              label = "τ${mIdx + 1} (s)",
              error = issueByField["$mPrefix.relaxationTimeSeconds"]?.firstOrNull(),
              enabled = enabled,
              keyboardType = KeyboardType.Decimal,
              onValueChange = { next ->
                onDraftChange(
                  draft.updateMechanism(target, mIdx, mech.copy(relaxationTimeSecondsText = next)),
                )
              },
              modifier = Modifier
                .weight(1f)
                .testTag("layered_td_editor_mech_${mIdx}_tau"),
            )
          }
          if (material.mechanisms.size > 1) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
              CompactActionButton(
                label = "Remove Mech ${mIdx + 1}",
                accent = LabDanger,
                enabled = enabled,
                isDestructive = true,
                contentDescription = "Remove relaxation mechanism ${mIdx + 1}",
                onClick = { onDraftChange(draft.removeMechanism(target, mIdx)) },
                modifier = Modifier.testTag("layered_td_editor_mech_${mIdx}_remove"),
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DuctBoundaryAndSolverSection(
  draft: LayeredTimeDomainRegionEditorDraft,
  issueByField: Map<String, List<String>>,
  enabled: Boolean,
  onDraftChange: (LayeredTimeDomainRegionEditorDraft) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("layered_td_editor_global_settings"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = "Duct Geometry, Boundaries & Solver Limits",
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )

    EditorTextField(
      value = draft.crossSectionAreaM2Text,
      label = "Cross-Section Area A (m²)",
      error = issueByField["crossSectionAreaM2"]?.firstOrNull(),
      enabled = enabled,
      keyboardType = KeyboardType.Decimal,
      onValueChange = { next -> onDraftChange(draft.copy(crossSectionAreaM2Text = next)) },
      modifier = Modifier.testTag("layered_td_editor_field_area"),
    )

    Text(
      text = "Boundary Conditions (${draft.boundaryConditions.label})",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextSecondary,
    )
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      BoundaryPresets.forEach { (key, bc) ->
        SelectableChip(
          label = bc.label,
          selected = draft.boundaryConditions == bc,
          enabled = enabled,
          onClick = { onDraftChange(draft.updateBoundaryConditions(bc)) },
          contentDescription = "Boundary condition ${bc.label}",
          modifier = Modifier.testTag("layered_td_editor_bc_$key"),
        )
      }
    }

    if (draft.boundaryConditions.hasRadiatingEnd) {
      Text(
        text = "Characteristic radiation uses a 1st-order local impedance approximation.",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
        color = LabAmber,
      )
    }

    if (draft.boundaryConditions.left == RelaxationEndCondition.RADIATING_CHARACTERISTIC ||
      draft.boundaryConditions.right == RelaxationEndCondition.RADIATING_CHARACTERISTIC
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (draft.boundaryConditions.left == RelaxationEndCondition.RADIATING_CHARACTERISTIC) {
          EditorTextField(
            value = draft.leftRadiationImpedanceText,
            label = "Z_rad,L (Pa·s/m)",
            error = issueByField["leftRadiationImpedancePaSPerM"]?.firstOrNull(),
            enabled = enabled,
            keyboardType = KeyboardType.Decimal,
            onValueChange = { next ->
              onDraftChange(draft.copy(leftRadiationImpedanceText = next))
            },
            modifier = Modifier
              .weight(1f)
              .testTag("layered_td_editor_field_z_left"),
          )
        }
        if (draft.boundaryConditions.right == RelaxationEndCondition.RADIATING_CHARACTERISTIC) {
          EditorTextField(
            value = draft.rightRadiationImpedanceText,
            label = "Z_rad,R (Pa·s/m)",
            error = issueByField["rightRadiationImpedancePaSPerM"]?.firstOrNull(),
            enabled = enabled,
            keyboardType = KeyboardType.Decimal,
            onValueChange = { next ->
              onDraftChange(draft.copy(rightRadiationImpedanceText = next))
            },
            modifier = Modifier
              .weight(1f)
              .testTag("layered_td_editor_field_z_right"),
          )
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      EditorTextField(
        value = draft.maxCourantNumberText,
        label = "Max Courant C (≤0.9)",
        error = issueByField["maxCourantNumber"]?.firstOrNull(),
        enabled = enabled,
        keyboardType = KeyboardType.Decimal,
        onValueChange = { next -> onDraftChange(draft.copy(maxCourantNumberText = next)) },
        modifier = Modifier
          .weight(1f)
          .testTag("layered_td_editor_field_cfl"),
      )
      EditorTextField(
        value = draft.maxInternalSubstepsText,
        label = "Max Substeps",
        error = issueByField["maxInternalSubsteps"]?.firstOrNull(),
        enabled = enabled,
        keyboardType = KeyboardType.Number,
        onValueChange = { next -> onDraftChange(draft.copy(maxInternalSubstepsText = next)) },
        modifier = Modifier
          .weight(1f)
          .testTag("layered_td_editor_field_substeps"),
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InitialStateSection(
  draft: LayeredTimeDomainRegionEditorDraft,
  issueByField: Map<String, List<String>>,
  enabled: Boolean,
  onDraftChange: (LayeredTimeDomainRegionEditorDraft) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("layered_td_editor_initial_state"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = "Initial State",
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
      color = LabTextPrimary,
    )

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      SelectableChip(
        label = "Equilibrium",
        selected = draft.initialState is LayeredTimeDomainInitialStateDraft.Equilibrium,
        enabled = enabled,
        contentDescription = "Initial state Equilibrium",
        onClick = {
          onDraftChange(draft.updateInitialState(LayeredTimeDomainInitialStateDraft.Equilibrium))
        },
        modifier = Modifier.testTag("layered_td_editor_init_equilibrium"),
      )
      SelectableChip(
        label = "Gaussian Pulse",
        selected = draft.initialState is LayeredTimeDomainInitialStateDraft.GaussianPulse,
        enabled = enabled,
        contentDescription = "Initial state Gaussian Pulse",
        onClick = {
          if (draft.initialState !is LayeredTimeDomainInitialStateDraft.GaussianPulse) {
            onDraftChange(
              draft.updateInitialState(
                LayeredTimeDomainInitialStateDraft.from(
                  LayeredTimeDomainDefaults.defaultPulseSelection(),
                ),
              ),
            )
          }
        },
        modifier = Modifier.testTag("layered_td_editor_init_pulse"),
      )
      SelectableChip(
        label = "Standing Wave",
        selected = draft.initialState is LayeredTimeDomainInitialStateDraft.StandingWaveMode,
        enabled = enabled,
        contentDescription = "Initial state Standing Wave Mode",
        onClick = {
          if (draft.initialState !is LayeredTimeDomainInitialStateDraft.StandingWaveMode) {
            onDraftChange(
              draft.updateInitialState(
                LayeredTimeDomainInitialStateDraft.StandingWaveMode(
                  modeNumberText = "1",
                  strainAmplitudeText = "1.0E-4",
                  initializeUnrelaxedMemory = false,
                ),
              ),
            )
          }
        },
        modifier = Modifier.testTag("layered_td_editor_init_standing"),
      )
    }

    when (val init = draft.initialState) {
      LayeredTimeDomainInitialStateDraft.Equilibrium -> {
        Text(
          text = "Zero initial pressure, velocity, and memory across all regions.",
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
          color = LabTextMuted,
        )
      }

      is LayeredTimeDomainInitialStateDraft.GaussianPulse -> {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          EditorTextField(
            value = init.amplitudePaText,
            label = "Amplitude (Pa)",
            error = issueByField["initialState.amplitudePa"]?.firstOrNull(),
            enabled = enabled,
            keyboardType = KeyboardType.Decimal,
            onValueChange = { next ->
              onDraftChange(draft.updateInitialState(init.copy(amplitudePaText = next)))
            },
            modifier = Modifier
              .weight(1f)
              .testTag("layered_td_editor_pulse_amplitude"),
          )
          EditorTextField(
            value = init.centerMetersText,
            label = "Center x₀ (m)",
            error = issueByField["initialState.centerMeters"]?.firstOrNull()
              ?: issueByField["initialState.pulseSupport"]?.firstOrNull(),
            enabled = enabled,
            keyboardType = KeyboardType.Decimal,
            onValueChange = { next ->
              onDraftChange(draft.updateInitialState(init.copy(centerMetersText = next)))
            },
            modifier = Modifier
              .weight(1f)
              .testTag("layered_td_editor_pulse_center"),
          )
        }
        EditorTextField(
          value = init.widthMetersText,
          label = "Width σ (m)",
          error = issueByField["initialState.widthMeters"]?.firstOrNull(),
          enabled = enabled,
          keyboardType = KeyboardType.Decimal,
          onValueChange = { next ->
            onDraftChange(draft.updateInitialState(init.copy(widthMetersText = next)))
          },
          modifier = Modifier.testTag("layered_td_editor_pulse_width"),
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          AcousticPropagationDirection.entries.forEach { dir ->
            SelectableChip(
              label = dir.label,
              selected = init.direction == dir,
              enabled = enabled,
              contentDescription = "Pulse direction ${dir.label}",
              onClick = { onDraftChange(draft.updateInitialState(init.copy(direction = dir))) },
              modifier = Modifier.testTag("layered_td_editor_pulse_dir_${dir.name.lowercase()}"),
            )
          }
          SelectableChip(
            label = if (init.useUnrelaxedImpedance) "Z_∞ unrelaxed" else "Z₀ relaxed",
            selected = init.useUnrelaxedImpedance,
            enabled = enabled,
            contentDescription = "Toggle unrelaxed impedance launch",
            onClick = {
              onDraftChange(
                draft.updateInitialState(init.copy(useUnrelaxedImpedance = !init.useUnrelaxedImpedance)),
              )
            },
            modifier = Modifier.testTag("layered_td_editor_pulse_unrelaxed"),
          )
        }
      }

      is LayeredTimeDomainInitialStateDraft.StandingWaveMode -> {
        if (draft.boundaryConditions.hasRadiatingEnd) {
          Text(
            text = "Standing-wave mode requires non-radiating (rigid/open) boundaries.",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = LabAmber,
            modifier = Modifier.testTag("layered_td_editor_standing_warning"),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          EditorTextField(
            value = init.modeNumberText,
            label = "Mode n (≥1)",
            error = issueByField["initialState.modeNumber"]?.firstOrNull(),
            enabled = enabled,
            keyboardType = KeyboardType.Number,
            onValueChange = { next ->
              onDraftChange(draft.updateInitialState(init.copy(modeNumberText = next)))
            },
            modifier = Modifier
              .weight(1f)
              .testTag("layered_td_editor_standing_mode"),
          )
          EditorTextField(
            value = init.strainAmplitudeText,
            label = "Strain Amp.",
            error = issueByField["initialState.strainAmplitude"]?.firstOrNull(),
            enabled = enabled,
            keyboardType = KeyboardType.Decimal,
            onValueChange = { next ->
              onDraftChange(draft.updateInitialState(init.copy(strainAmplitudeText = next)))
            },
            modifier = Modifier
              .weight(1f)
              .testTag("layered_td_editor_standing_strain"),
          )
        }
      }
    }
  }
}

@Composable
private fun RegionSelectChip(
  title: String,
  kindLabel: String,
  summary: String,
  sizeInfo: String,
  isReferenceBuffer: Boolean,
  isSelected: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val accent = if (isReferenceBuffer) LabTextSecondary else LabAmber
  val borderColor = when {
    isSelected -> editorAccent
    isReferenceBuffer -> LabBorderSubtle
    else -> LabAmber.copy(alpha = 0.50f)
  }
  val bg = when {
    isSelected && isReferenceBuffer -> LabSurfaceElevated
    isSelected -> LabAmber.copy(alpha = 0.18f)
    isReferenceBuffer -> LabSurfaceElevated.copy(alpha = 0.45f)
    else -> LabAmber.copy(alpha = 0.08f)
  }
  Surface(
    onClick = onClick,
    enabled = enabled,
    color = bg,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
    modifier = modifier
      .defaultMinSize(minHeight = 48.dp)
      .semantics {
        role = Role.RadioButton
        selected = isSelected
        contentDescription = "$title, $kindLabel, $sizeInfo, $summary"
      },
  ) {
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
      Text(
        text = "$title ($kindLabel)",
        style = MaterialTheme.typography.labelSmall.copy(
          fontSize = 9.sp,
          fontWeight = FontWeight.SemiBold,
        ),
        color = if (isSelected && !isReferenceBuffer) LabAmber else accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = sizeInfo,
        style = MonoReadoutStyle.copy(fontSize = 8.sp),
        color = LabTextPrimary,
        maxLines = 1,
      )
      Text(
        text = summary,
        style = MonoReadoutStyle.copy(fontSize = 8.sp),
        color = LabTextMuted,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun SelectableChip(
  label: String,
  selected: Boolean,
  enabled: Boolean,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    color = if (selected) editorAccentContainer else LabTokens.colors.surfaceElevated.copy(alpha = 0.65f),
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(1.dp, if (selected) editorAccent else LabTokens.colors.borderSubtle),
    modifier = modifier
      .defaultMinSize(minHeight = 48.dp)
      .semantics {
        role = Role.RadioButton
        this.selected = selected
        this.contentDescription = contentDescription
      },
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(
          fontSize = 10.sp,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected && enabled) editorAccent else if (enabled) LabTextPrimary else LabTextMuted,
        maxLines = 1,
        softWrap = false,
      )
    }
  }
}

@Composable
private fun CompactActionButton(
  label: String,
  accent: Color,
  enabled: Boolean,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  isDestructive: Boolean = false,
) {
  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    colors = ButtonDefaults.outlinedButtonColors(
      containerColor = if (isDestructive && enabled) LabDanger.copy(alpha = 0.10f) else Color.Transparent,
      contentColor = accent,
      disabledContentColor = LabTextMuted,
    ),
    border = BorderStroke(1.dp, if (enabled) accent.copy(alpha = 0.65f) else LabBorderSubtle),
    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    modifier = modifier
      .heightIn(min = 48.dp)
      .semantics { this.contentDescription = contentDescription },
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
      ),
      maxLines = 1,
      softWrap = false,
    )
  }
}

@Composable
private fun EditorTextField(
  value: String,
  label: String,
  error: String?,
  enabled: Boolean,
  keyboardType: KeyboardType,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    enabled = enabled,
    singleLine = true,
    isError = error != null,
    label = {
      Text(
        text = label,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        fontSize = 10.sp,
      )
    },
    supportingText = error?.let { msg ->
      {
        Text(
          text = msg,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
          color = LabDanger,
        )
      }
    },
    textStyle = MonoReadoutStyle.copy(fontSize = 12.sp, color = LabTextPrimary),
    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    colors = OutlinedTextFieldDefaults.colors(
      focusedBorderColor = editorAccent,
      unfocusedBorderColor = LabTokens.colors.borderSubtle,
      errorBorderColor = LabDanger,
      focusedTextColor = LabTextPrimary,
      unfocusedTextColor = LabTextPrimary,
      disabledTextColor = LabTextMuted,
      focusedLabelColor = editorAccent,
      unfocusedLabelColor = LabTextSecondary,
      errorLabelColor = LabDanger,
    ),
    modifier = modifier.fillMaxWidth(),
  )
}

internal fun fieldPrefixFor(target: LayeredTimeDomainRegionTarget): String = when (target) {
  LayeredTimeDomainRegionTarget.LeftReference -> "leftReference"
  is LayeredTimeDomainRegionTarget.InteriorLayer -> "interiorLayers[${target.interiorIndex}]"
  LayeredTimeDomainRegionTarget.RightReference -> "rightReference"
}

internal fun regionIndexForTarget(
  target: LayeredTimeDomainRegionTarget,
  draft: LayeredTimeDomainRegionEditorDraft,
): Int = when (target) {
  LayeredTimeDomainRegionTarget.LeftReference -> 0
  is LayeredTimeDomainRegionTarget.InteriorLayer -> target.interiorIndex + 1
  LayeredTimeDomainRegionTarget.RightReference -> draft.interiorLayers.size + 1
}

internal fun targetForRegionIndex(
  regionIndex: Int,
  draft: LayeredTimeDomainRegionEditorDraft,
): LayeredTimeDomainRegionTarget = when {
  regionIndex <= 0 -> LayeredTimeDomainRegionTarget.LeftReference
  regionIndex <= draft.interiorLayers.size -> LayeredTimeDomainRegionTarget.InteriorLayer(regionIndex - 1)
  else -> LayeredTimeDomainRegionTarget.RightReference
}

internal fun clampTarget(
  target: LayeredTimeDomainRegionTarget,
  draft: LayeredTimeDomainRegionEditorDraft,
): LayeredTimeDomainRegionTarget = when (target) {
  LayeredTimeDomainRegionTarget.LeftReference -> target
  LayeredTimeDomainRegionTarget.RightReference -> target
  is LayeredTimeDomainRegionTarget.InteriorLayer ->
    if (draft.interiorLayers.isEmpty()) {
      LayeredTimeDomainRegionTarget.LeftReference
    } else {
      LayeredTimeDomainRegionTarget.InteriorLayer(
        target.interiorIndex.coerceIn(0, draft.interiorLayers.lastIndex),
      )
    }
}

internal fun selectTargetAfterRemove(
  removedInteriorIndex: Int,
  updatedDraft: LayeredTimeDomainRegionEditorDraft,
): LayeredTimeDomainRegionTarget =
  if (updatedDraft.interiorLayers.isEmpty()) {
    LayeredTimeDomainRegionTarget.LeftReference
  } else {
    LayeredTimeDomainRegionTarget.InteriorLayer(
      removedInteriorIndex.coerceAtMost(updatedDraft.interiorLayers.lastIndex),
    )
  }
