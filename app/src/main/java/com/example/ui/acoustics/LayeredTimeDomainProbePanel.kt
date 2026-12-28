package com.example.ui.acoustics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.acoustics.AcousticProbeAnalysisResult
import com.example.physics.acoustics.AcousticProbeConfig
import com.example.physics.acoustics.AcousticProbeTrace
import com.example.physics.acoustics.AcousticRecordStatus
import com.example.physics.acoustics.AcousticRecorderState
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabOnAccent
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.math.BigDecimal
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

private val probeAccent: Color
  @Composable get() = LabTokens.colors.branches.accentFor(LabBranchId.ACOUSTICS)

private val probeAccentContainer: Color
  @Composable get() = probeAccent.copy(alpha = 0.16f)

private const val MAX_PLOT_POINTS: Int = 512
private const val MIN_PRESSURE_FLOOR_PA: Double = 1e-6
private const val MIN_VELOCITY_FLOOR_M_PER_S: Double = 1e-9
private const val MIN_INTENSITY_FLOOR_W_PER_M2: Double = 1e-12

/**
 * Coordinator-connected standalone Acoustic Probe Panel for the Layered Time-Domain Laboratory.
 *
 * Strictly delegates all probe validation, lifecycle transitions, mutations, and recording state
 * to [coordinator]. Never starts a simulation frame loop, creates a second recorder, or duplicates
 * physics interpolation / boundary rules.
 */
@Composable
fun LayeredTimeDomainProbePanel(
  coordinator: LayeredTimeDomainProbeCoordinator,
  modifier: Modifier = Modifier,
) {
  val uiState by coordinator.uiState.collectAsStateWithLifecycle()
  LayeredTimeDomainProbePanelContent(
    uiState = uiState,
    onAddProbe = { coordinator.addProbe(it) },
    onReplaceProbe = { coordinator.replaceProbe(it) },
    onSetProbeEnabled = { id, enabled -> coordinator.setProbeEnabled(id, enabled) },
    onRemoveProbe = { coordinator.removeProbe(it) },
    onSelectProbe = { coordinator.selectProbe(it) },
    onStartRecording = { coordinator.startRecording() },
    onPauseRecording = { coordinator.pauseRecording() },
    onResumeRecording = { coordinator.resumeRecording() },
    onStopRecording = { coordinator.stopRecording() },
    onClearSamples = { coordinator.onSimulationReset() },
    onRetryAnalysis = { coordinator.retryAnalysis() },
    onSetMinSampleInterval = { coordinator.setMinSampleInterval(it) },
    modifier = modifier,
  )
}

/**
 * Reusable stateless content entry point for the standalone Acoustic Probe Panel.
 *
 * Hosts recording transport, probe management with inline add/edit/recovery/confirmation flows,
 * three separate time-series Canvas plots (`p'(t)`, `u(t)`, `I(t)`), and the Stage 7C
 * statistical summary card for the selected probe.
 */
@Composable
fun LayeredTimeDomainProbePanelContent(
  uiState: LayeredTimeDomainProbeUiState,
  onAddProbe: (AcousticProbeConfig) -> LayeredTimeDomainValidationResult<AcousticProbeConfig>,
  onReplaceProbe: (AcousticProbeConfig) -> LayeredTimeDomainValidationResult<AcousticProbeConfig>,
  onSetProbeEnabled: (String, Boolean) -> LayeredTimeDomainValidationResult<AcousticProbeConfig>,
  onRemoveProbe: (String) -> Boolean,
  onSelectProbe: (String?) -> Boolean,
  onStartRecording: () -> Unit,
  onPauseRecording: () -> Unit,
  onResumeRecording: () -> Unit,
  onStopRecording: () -> Unit,
  onClearSamples: () -> Unit,
  modifier: Modifier = Modifier,
  onRetryAnalysis: () -> Unit = {},
  onSetMinSampleInterval: (Double) -> LayeredTimeDomainValidationResult<Double> = {
    LayeredTimeDomainValidationResult.Valid(it)
  },
) {
  var showAddForm by rememberSaveable { mutableStateOf(false) }
  var addIdText by rememberSaveable { mutableStateOf("") }
  var addLabelText by rememberSaveable { mutableStateOf("") }
  var addPositionText by rememberSaveable { mutableStateOf("") }
  var addError by rememberSaveable { mutableStateOf<String?>(null) }

  var editingProbeId by rememberSaveable { mutableStateOf<String?>(null) }
  var editLabelText by rememberSaveable { mutableStateOf("") }
  var editPositionText by rememberSaveable { mutableStateOf("") }
  var editError by rememberSaveable { mutableStateOf<String?>(null) }

  var confirmingRemoveProbeId by rememberSaveable { mutableStateOf<String?>(null) }
  var confirmingClearSamples by rememberSaveable { mutableStateOf(false) }

  val selectedProbe = uiState.selectedProbe

  Column(
    modifier = modifier
      .fillMaxWidth()
      .testTag("probe_panel"),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // 1. Recording transport & telemetry card.
    ProbeRecordingTransportCard(
      uiState = uiState,
      selectedProbe = selectedProbe,
      confirmingClear = confirmingClearSamples,
      onStart = {
        confirmingClearSamples = false
        onStartRecording()
      },
      onPause = {
        confirmingClearSamples = false
        onPauseRecording()
      },
      onResume = {
        confirmingClearSamples = false
        onResumeRecording()
      },
      onStop = {
        confirmingClearSamples = false
        onStopRecording()
      },
      onRequestClear = { confirmingClearSamples = true },
      onConfirmClear = {
        confirmingClearSamples = false
        onClearSamples()
      },
      onCancelClear = { confirmingClearSamples = false },
      onSetMinSampleInterval = onSetMinSampleInterval,
    )

    // Coordinator-wide error, overload, and geometry warning banners.
    val processing = uiState.processingStatus
    if (processing.overloaded && !processing.overloadMessage.isNullOrBlank()) {
      StatusBanner(
        message = processing.overloadMessage,
        accent = LabDanger,
        testTag = "probe_overload_banner",
      )
    }
    if (!processing.workerErrorMessage.isNullOrBlank()) {
      StatusBanner(
        message = processing.workerErrorMessage,
        accent = LabDanger,
        testTag = "probe_worker_error_banner",
      )
    }
    if (processing.canRetryAnalysis || processing.isRetryingAnalysis) {
      val staleCount = processing.staleProbeIds.size
      val retryLabel = if (processing.isRetryingAnalysis) {
        "Retrying Analysis…"
      } else {
        "Retry Analysis"
      }
      val retryDesc = if (processing.isRetryingAnalysis) {
        "Retrying statistical analysis for $staleCount stale probe(s)"
      } else {
        "Retry statistical analysis for $staleCount stale probe(s) without resuming recording"
      }
      val retryStateDesc = if (processing.isRetryingAnalysis) "In progress" else "Available"
      OutlinedButton(
        onClick = onRetryAnalysis,
        enabled = processing.canRetryAnalysis && !processing.isRetryingAnalysis,
        colors = ButtonDefaults.outlinedButtonColors(
          containerColor = LabAmber.copy(alpha = 0.12f),
          contentColor = LabAmber,
          disabledContainerColor = LabSurfaceElevated,
          disabledContentColor = LabTextMuted,
        ),
        border = BorderStroke(
          1.dp,
          if (processing.isRetryingAnalysis) LabBorderSubtle else LabAmber.copy(alpha = 0.7f),
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics {
            contentDescription = retryDesc
            stateDescription = retryStateDesc
          }
          .testTag("probe_retry_analysis_button"),
      ) {
        Text(
          text = retryLabel,
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (processing.isRetryingAnalysis) {
        Text(
          text = "Retrying analysis for stale probe data (recording state unchanged).",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = probeAccent,
          modifier = Modifier.testTag("probe_retry_status"),
        )
      }
    }
    if (!uiState.errorMessage.isNullOrBlank()) {
      StatusBanner(
        message = uiState.errorMessage,
        accent = LabDanger,
        testTag = "probe_panel_error",
      )
    }
    if (uiState.warnings.isNotEmpty()) {
      StatusBanner(
        message = uiState.warnings.joinToString(separator = "\n"),
        accent = LabAmber,
        testTag = "probe_panel_warnings",
      )
    }

    // 2. Probe management section.
    Surface(
      color = LabTokens.colors.surface,
      shape = LabTokens.shapes.card,
      border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("probe_list_section"),
    ) {
      Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Acoustic Probes",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = LabTextPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "Domain: 0 m to ${formatExactMeters(uiState.domainLengthMeters)} m",
              style = MonoReadoutStyle.copy(fontSize = 9.sp),
              color = LabTextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          OutlinedButton(
            onClick = {
              if (!showAddForm) {
                val suggestedIndex = uiState.probes.size + 1
                if (addIdText.isBlank()) addIdText = "p$suggestedIndex"
                if (addLabelText.isBlank()) addLabelText = "Probe $suggestedIndex"
                if (addPositionText.isBlank()) {
                  addPositionText = formatExactMeters(uiState.domainLengthMeters * 0.5)
                }
                addError = null
              }
              showAddForm = !showAddForm
            },
            border = BorderStroke(1.dp, probeAccent.copy(alpha = 0.65f)),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier
              .heightIn(min = 48.dp)
              .semantics {
                contentDescription = if (showAddForm) "Close add probe form" else "Open add probe form"
              }
              .testTag("probe_add_toggle"),
          ) {
            Text(
              text = if (showAddForm) "Close" else "+ Add Probe",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = probeAccent,
              maxLines = 1,
            )
          }
        }

        if (showAddForm) {
          AddProbeInlineForm(
            idText = addIdText,
            labelText = addLabelText,
            positionText = addPositionText,
            errorMessage = addError,
            onIdChange = {
              addIdText = it
              addError = null
            },
            onLabelChange = {
              addLabelText = it
              addError = null
            },
            onPositionChange = {
              addPositionText = it
              addError = null
            },
            onConfirm = {
              val parsedPos = addPositionText.trim().toDoubleOrNull()
              if (parsedPos == null || !parsedPos.isFinite()) {
                addError = "Enter a valid finite position in metres."
                return@AddProbeInlineForm
              }
              val draftResult = LayeredTimeDomainProbeValidator.validateProbeDraft(
                id = addIdText.trim(),
                label = addLabelText.trim(),
                positionMeters = parsedPos,
                enabled = true,
              )
              when (draftResult) {
                is LayeredTimeDomainValidationResult.Invalid -> {
                  addError = draftResult.summaryMessage
                }
                is LayeredTimeDomainValidationResult.Valid -> {
                  when (val added = onAddProbe(draftResult.value)) {
                    is LayeredTimeDomainValidationResult.Invalid -> {
                      addError = added.summaryMessage
                    }
                    is LayeredTimeDomainValidationResult.Valid -> {
                      addError = null
                      addIdText = ""
                      addLabelText = ""
                      addPositionText = ""
                      showAddForm = false
                      onSelectProbe(added.value.id)
                    }
                  }
                }
              }
            },
            onCancel = {
              addError = null
              showAddForm = false
            },
          )
        }

        if (uiState.probes.isEmpty()) {
          Surface(
            color = LabCanvasBg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, LabBorderSubtle),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("probe_empty_state"),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = "No acoustic probes placed",
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp),
                color = LabTextPrimary,
              )
              Text(
                text = "Add a probe inside [0, ${formatExactMeters(uiState.domainLengthMeters)}] m to record p′(t), u(t), and instantaneous I(t).",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                color = LabTextSecondary,
                textAlign = TextAlign.Center,
              )
            }
          }
        } else {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            uiState.probes.forEach { entry ->
              key(entry.id) {
                val isSelected = entry.id == uiState.selectedProbeId
                val isEditing = editingProbeId == entry.id
                val isConfirmingRemove = confirmingRemoveProbeId == entry.id

                ProbeEntryCard(
                  entry = entry,
                  isSelected = isSelected,
                  isEditing = isEditing,
                  editLabelText = if (isEditing) editLabelText else "",
                  editPositionText = if (isEditing) editPositionText else "",
                  editError = if (isEditing) editError else null,
                  isConfirmingRemove = isConfirmingRemove,
                  onSelect = { onSelectProbe(entry.id) },
                  onToggleEnabled = {
                    onSetProbeEnabled(entry.id, !entry.config.enabled)
                  },
                  onStartEdit = {
                    confirmingRemoveProbeId = null
                    editingProbeId = entry.id
                    editLabelText = entry.label
                    editPositionText = formatExactMeters(entry.positionMeters)
                    editError = null
                  },
                  onEditLabelChange = {
                    editLabelText = it
                    editError = null
                  },
                  onEditPositionChange = {
                    editPositionText = it
                    editError = null
                  },
                  onSaveEdit = {
                    val parsedPos = editPositionText.trim().toDoubleOrNull()
                    if (parsedPos == null || !parsedPos.isFinite()) {
                      editError = "Enter a valid finite position in metres."
                      return@ProbeEntryCard
                    }
                    val draftResult = LayeredTimeDomainProbeValidator.validateProbeDraft(
                      id = entry.id,
                      label = editLabelText.trim(),
                      positionMeters = parsedPos,
                      enabled = entry.config.enabled,
                    )
                    when (draftResult) {
                      is LayeredTimeDomainValidationResult.Invalid -> {
                        editError = draftResult.summaryMessage
                      }
                      is LayeredTimeDomainValidationResult.Valid -> {
                        when (val replaced = onReplaceProbe(draftResult.value)) {
                          is LayeredTimeDomainValidationResult.Invalid -> {
                            editError = replaced.summaryMessage
                          }
                          is LayeredTimeDomainValidationResult.Valid -> {
                            editError = null
                            editingProbeId = null
                          }
                        }
                      }
                    }
                  },
                  onCancelEdit = {
                    editError = null
                    editingProbeId = null
                  },
                  onRequestRemove = {
                    editingProbeId = null
                    confirmingRemoveProbeId = entry.id
                  },
                  onConfirmRemove = {
                    confirmingRemoveProbeId = null
                    if (editingProbeId == entry.id) editingProbeId = null
                    onRemoveProbe(entry.id)
                  },
                  onCancelRemove = { confirmingRemoveProbeId = null },
                )
              }
            }
          }
        }
      }
    }

    // 3. Measurement time-series plots (selected probe).
    val probeHeaderLabel = selectedProbe?.let { "${it.label} (${it.id})" } ?: "No probe selected"
    val selectedTrace = selectedProbe?.cachedTrace

    LayeredTimeDomainProbePressurePlot(
      probeLabel = probeHeaderLabel,
      trace = selectedTrace,
    )
    LayeredTimeDomainProbeVelocityPlot(
      probeLabel = probeHeaderLabel,
      trace = selectedTrace,
    )
    LayeredTimeDomainProbeIntensityPlot(
      probeLabel = probeHeaderLabel,
      trace = selectedTrace,
    )

    // 4. Statistical summary card (Stage 7C AcousticProbeAnalysisResult).
    LayeredTimeDomainProbeStatisticsCard(
      probe = selectedProbe,
      analysisFreshness = uiState.processingStatus.analysisFreshness,
      workerState = uiState.processingStatus.workerState,
      isRetryingAnalysis = uiState.processingStatus.isRetryingAnalysis,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProbeRecordingTransportCard(
  uiState: LayeredTimeDomainProbeUiState,
  selectedProbe: LayeredTimeDomainProbeEntry?,
  confirmingClear: Boolean,
  onStart: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onStop: () -> Unit,
  onRequestClear: () -> Unit,
  onConfirmClear: () -> Unit,
  onCancelClear: () -> Unit,
  onSetMinSampleInterval: (Double) -> LayeredTimeDomainValidationResult<Double>,
) {
  val state = uiState.recorderState
  val telemetry = uiState.telemetry
  val stateAccent = when (state) {
    AcousticRecorderState.STOPPED -> LabTextSecondary
    AcousticRecorderState.RECORDING -> LabEmerald
    AcousticRecorderState.PAUSED -> LabAmber
  }

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("probe_recording_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      val processing = uiState.processingStatus
      val workerAccent = when (processing.workerState) {
        LayeredTimeDomainProbeWorkerState.IDLE -> LabTextSecondary
        LayeredTimeDomainProbeWorkerState.PROCESSING -> probeAccent
        LayeredTimeDomainProbeWorkerState.OVERLOADED -> LabDanger
        LayeredTimeDomainProbeWorkerState.FAILED -> LabDanger
        LayeredTimeDomainProbeWorkerState.SHUTDOWN -> LabTextMuted
      }
      val freshnessAccent = when (processing.analysisFreshness) {
        LayeredTimeDomainProbeAnalysisFreshness.EMPTY -> LabTextMuted
        LayeredTimeDomainProbeAnalysisFreshness.CURRENT -> LabEmerald
        LayeredTimeDomainProbeAnalysisFreshness.STALE -> LabAmber
        LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED -> LabCoral
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Probe Recording",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        ProbePill(
          text = state.name,
          accent = stateAccent,
          backgroundColor = stateAccent.copy(alpha = 0.16f),
          contentDescription = "Recorder state: ${state.name}",
          modifier = Modifier.testTag("probe_recorder_state"),
        )
      }

      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        ProbePill(
          text = "Worker: ${processing.workerState.name}",
          accent = workerAccent,
          backgroundColor = workerAccent.copy(alpha = 0.14f),
          contentDescription = "Probe worker state: ${processing.workerState.name}",
          modifier = Modifier.testTag("probe_worker_state"),
        )
        ProbePill(
          text = "Stats: ${processing.analysisFreshness.name}",
          accent = freshnessAccent,
          backgroundColor = freshnessAccent.copy(alpha = 0.14f),
          contentDescription = "Probe analysis freshness: ${processing.analysisFreshness.name}",
          modifier = Modifier.testTag("probe_analysis_freshness"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        CompactTransportButton(
          label = "Start",
          enabled = uiState.canStart,
          containerColor = LabEmerald,
          contentColor = LabOnAccent,
          contentDescription = "Start recording probe samples",
          onClick = onStart,
          modifier = Modifier
            .weight(1f)
            .testTag("probe_record_start_button"),
        )
        CompactTransportButton(
          label = "Pause",
          enabled = uiState.canPause,
          containerColor = LabAmber,
          contentColor = LabOnAccent,
          contentDescription = "Pause recording probe samples",
          onClick = onPause,
          modifier = Modifier
            .weight(1f)
            .testTag("probe_record_pause_button"),
        )
        CompactTransportButton(
          label = "Resume",
          enabled = uiState.canResume,
          containerColor = probeAccent,
          contentColor = LabOnAccent,
          contentDescription = "Resume recording probe samples",
          onClick = onResume,
          modifier = Modifier
            .weight(1f)
            .testTag("probe_record_resume_button"),
        )
        CompactTransportButton(
          label = "Stop",
          enabled = uiState.canStop,
          containerColor = LabSurfaceElevated,
          contentColor = LabTextPrimary,
          contentDescription = "Stop recording probe samples",
          onClick = onStop,
          modifier = Modifier
            .weight(1f)
            .testTag("probe_record_stop_button"),
        )
      }

      // Clear recorded samples with explicit two-step confirmation.
      if (!confirmingClear) {
        OutlinedButton(
          onClick = onRequestClear,
          colors = ButtonDefaults.outlinedButtonColors(
            containerColor = LabDanger.copy(alpha = 0.08f),
            contentColor = LabDanger,
          ),
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.55f)),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = "Clear all recorded probe samples" }
            .testTag("probe_record_clear_button"),
        ) {
          Text(
            text = "Clear Recorded Samples",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      } else {
        Surface(
          color = LabDanger.copy(alpha = 0.12f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.55f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "Clear all recorded samples and timestamp watermarks? Probes remain configured.",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
              color = LabTextPrimary,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onConfirmClear,
                colors = ButtonDefaults.buttonColors(
                  containerColor = LabDanger,
                  contentColor = LabTextPrimary,
                ),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("probe_record_clear_confirm_button"),
              ) {
                Text("Confirm Clear", maxLines = 1, fontSize = 11.sp)
              }
              OutlinedButton(
                onClick = onCancelClear,
                border = BorderStroke(1.dp, LabBorderSubtle),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("probe_record_clear_cancel_button"),
              ) {
                Text("Cancel", maxLines = 1, fontSize = 11.sp, color = LabTextPrimary)
              }
            }
          }
        }
      }

      HorizontalDivider(color = LabBorderSubtle)

      // Telemetry readout grid (adapts cleanly to 320.dp via FlowRow).
      FlowRow(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("probe_telemetry_grid"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        TelemetryCell("Active", "${telemetry.activeProbeCount}/${telemetry.boundProbeCount}")
        TelemetryCell("Samples", "${selectedProbe?.sampleCount ?: 0}")
        TelemetryCell("Total rec.", "${selectedProbe?.totalRecordedCount ?: 0L}")
        TelemetryCell("Overwritten", "${telemetry.totalOverwrittenSamples}")
        TelemetryCell("Capacity", "${telemetry.sampleCapacityPerProbe}")
        TelemetryCell("Min Δt", formatSiValue(telemetry.minSampleIntervalSeconds, "s", 4))
        TelemetryCell(
          "Last t",
          telemetry.lastRecordedTimeSeconds?.let { formatSiValue(it, "s", 5) } ?: "—",
        )
        TelemetryCell(
          "Queue",
          "${processing.pendingEventCount}/${processing.maxPendingEventCount}",
        )
        if (processing.interruptedSampleCount > 0L) {
          TelemetryCell("Interrupted", "${processing.interruptedSampleCount}")
        }
      }

      HorizontalDivider(color = LabBorderSubtle)

      MinSampleIntervalControl(
        currentIntervalSeconds = telemetry.minSampleIntervalSeconds,
        enabled = processing.workerState != LayeredTimeDomainProbeWorkerState.SHUTDOWN,
        onSetMinSampleInterval = onSetMinSampleInterval,
      )

      telemetry.lastRecordStatus?.let { status ->
        val isProblem = status == AcousticRecordStatus.REJECTED_INVALID_INPUT ||
          status == AcousticRecordStatus.REJECTED_NON_FINITE_MEASUREMENT ||
          status == AcousticRecordStatus.REJECTED_NON_MONOTONIC_TIMESTAMP ||
          status == AcousticRecordStatus.REJECTED_STALE_TIMESTAMP
        val isSkipped = status == AcousticRecordStatus.SKIPPED_MIN_INTERVAL ||
          status == AcousticRecordStatus.IGNORED_NO_ACTIVE_PROBES
        val statusColor = when {
          isProblem -> LabDanger
          isSkipped -> LabAmber
          status == AcousticRecordStatus.RECORDED -> LabEmerald
          else -> LabTextMuted
        }
        Text(
          text = buildString {
            append("Last record: ")
            append(status.name)
            telemetry.lastRecordMessage?.takeIf { it.isNotBlank() }?.let {
              append(" — ")
              append(it)
            }
          },
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = statusColor,
          modifier = Modifier.testTag("probe_last_record_status"),
        )
      }
    }
  }
}

@Composable
private fun AddProbeInlineForm(
  idText: String,
  labelText: String,
  positionText: String,
  errorMessage: String?,
  onIdChange: (String) -> Unit,
  onLabelChange: (String) -> Unit,
  onPositionChange: (String) -> Unit,
  onConfirm: () -> Unit,
  onCancel: () -> Unit,
) {
  Surface(
    color = LabSurfaceElevated,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, probeAccent.copy(alpha = 0.5f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("probe_add_form"),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = "Add Acoustic Probe",
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = probeAccent,
      )
      ProbeTextField(
        value = idText,
        label = "Probe ID (stable, unique)",
        keyboardType = KeyboardType.Ascii,
        onValueChange = onIdChange,
        modifier = Modifier.testTag("probe_add_id_field"),
      )
      ProbeTextField(
        value = labelText,
        label = "Label",
        keyboardType = KeyboardType.Text,
        onValueChange = onLabelChange,
        modifier = Modifier.testTag("probe_add_label_field"),
      )
      ProbeTextField(
        value = positionText,
        label = "Position (m)",
        keyboardType = KeyboardType.Decimal,
        onValueChange = onPositionChange,
        modifier = Modifier.testTag("probe_add_position_field"),
      )
      if (!errorMessage.isNullOrBlank()) {
        Text(
          text = errorMessage,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = LabDanger,
          modifier = Modifier.testTag("probe_add_error"),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = onConfirm,
          colors = ButtonDefaults.buttonColors(
            containerColor = probeAccent,
            contentColor = LabOnAccent,
          ),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("probe_add_confirm_button"),
        ) {
          Text("Add Probe", maxLines = 1, fontSize = 11.sp)
        }
        OutlinedButton(
          onClick = onCancel,
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("probe_add_cancel_button"),
        ) {
          Text("Cancel", maxLines = 1, fontSize = 11.sp, color = LabTextPrimary)
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProbeEntryCard(
  entry: LayeredTimeDomainProbeEntry,
  isSelected: Boolean,
  isEditing: Boolean,
  editLabelText: String,
  editPositionText: String,
  editError: String?,
  isConfirmingRemove: Boolean,
  onSelect: () -> Unit,
  onToggleEnabled: () -> Unit,
  onStartEdit: () -> Unit,
  onEditLabelChange: (String) -> Unit,
  onEditPositionChange: (String) -> Unit,
  onSaveEdit: () -> Unit,
  onCancelEdit: () -> Unit,
  onRequestRemove: () -> Unit,
  onConfirmRemove: () -> Unit,
  onCancelRemove: () -> Unit,
) {
  val borderColor = when {
    !entry.isResolved -> LabDanger.copy(alpha = 0.7f)
    isSelected -> probeAccent
    else -> LabTokens.colors.borderSubtle
  }
  val bgColor = if (isSelected) probeAccentContainer.copy(alpha = 0.45f) else LabTokens.colors.surfaceElevated
  val loc = entry.location

  Surface(
    onClick = onSelect,
    color = bgColor,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .semantics {
        role = Role.Button
        selected = isSelected
        contentDescription = buildString {
          append("Probe ${entry.label}, id ${entry.id}, position ${formatExactMeters(entry.positionMeters)} metres, ")
          append(
            when {
              entry.isReboundDisabled -> "rebound but disabled, valid in current domain, enable explicitly to record, "
              entry.config.enabled -> "enabled, "
              else -> "disabled, "
            },
          )
          append("status ${entry.resolutionStatus.name}")
          if (entry.isAnalysisStale) {
            append(", analysis stale")
          }
          if (loc != null) {
            append(", region ${loc.regionIndex} ${loc.regionLabel}, ")
            append(if (loc.isReferenceBuffer) "reference buffer" else "physical layer")
            if (loc.isAtMaterialInterface) append(", at interface ${loc.interfaceIndex}")
            if (loc.isAtLeftDomainBoundary) append(", left domain boundary")
            if (loc.isAtRightDomainBoundary) append(", right domain boundary")
          }
        }
      }
      .testTag("probe_item_${entry.id}"),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      // Title + resolution status + enabled state.
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "${entry.label} (${entry.id})",
            style = MaterialTheme.typography.titleSmall.copy(
              fontSize = 12.sp,
              fontWeight = FontWeight.SemiBold,
            ),
            color = LabTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "x = ${formatExactMeters(entry.positionMeters)} m • ${entry.sampleCount} samples",
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = probeAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        ProbePill(
          text = entry.resolutionStatus.name,
          accent = if (entry.isResolved) LabEmerald else LabDanger,
          backgroundColor = (if (entry.isResolved) LabEmerald else LabDanger).copy(alpha = 0.14f),
          contentDescription = "Resolution status ${entry.resolutionStatus.name}",
          modifier = Modifier.testTag("probe_status_${entry.id}"),
        )
      }

      // Location metadata badges.
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        ProbePill(
          text = if (entry.config.enabled) "ENABLED" else "DISABLED",
          accent = if (entry.config.enabled) probeAccent else LabTextMuted,
          backgroundColor = (if (entry.config.enabled) probeAccent else LabTextMuted).copy(alpha = 0.14f),
          contentDescription = if (entry.config.enabled) "Probe enabled" else "Probe disabled",
        )
        if (entry.isReboundDisabled) {
          ProbePill(
            text = "REBOUND",
            accent = LabAmber,
            backgroundColor = LabAmber.copy(alpha = 0.16f),
            contentDescription = "Geometrically rebound inside current domain but disabled until explicitly enabled",
            modifier = Modifier.testTag("probe_rebound_badge_${entry.id}"),
          )
        }
        if (entry.isAnalysisStale) {
          ProbePill(
            text = "STALE",
            accent = LabAmber,
            backgroundColor = LabAmber.copy(alpha = 0.16f),
            contentDescription = "Probe analysis is stale and awaiting update or retry",
            modifier = Modifier.testTag("probe_stale_badge_${entry.id}"),
          )
        }
        if (loc != null) {
          ProbePill(
            text = "R${loc.regionIndex}: ${loc.regionLabel}",
            accent = LabTextSecondary,
            backgroundColor = LabCanvasBg,
            contentDescription = "Region ${loc.regionIndex} ${loc.regionLabel}",
          )
          ProbePill(
            text = if (loc.isReferenceBuffer) "Ref. Buffer" else "Physical Layer",
            accent = if (loc.isReferenceBuffer) LabTextSecondary else LabAmber,
            backgroundColor = (if (loc.isReferenceBuffer) LabTextSecondary else LabAmber).copy(alpha = 0.14f),
            contentDescription = if (loc.isReferenceBuffer) "Computational reference buffer" else "Physical interior layer",
          )
          if (loc.isAtMaterialInterface) {
            ProbePill(
              text = "Interface #${loc.interfaceIndex ?: "?"}",
              accent = probeAccent,
              backgroundColor = probeAccentContainer,
              contentDescription = "Exact material interface index ${loc.interfaceIndex}",
            )
          }
          if (loc.isAtLeftDomainBoundary) {
            ProbePill(
              text = "Left Boundary (x=0)",
              accent = LabAmber,
              backgroundColor = LabAmber.copy(alpha = 0.14f),
              contentDescription = "At left computational domain boundary",
            )
          }
          if (loc.isAtRightDomainBoundary) {
            ProbePill(
              text = "Right Boundary (x=L)",
              accent = LabAmber,
              backgroundColor = LabAmber.copy(alpha = 0.14f),
              contentDescription = "At right computational domain boundary",
            )
          }
        }
      }

      if (entry.isReboundDisabled) {
        Text(
          text = "Geometrically valid again in current domain; enable explicitly to record.",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = LabAmber,
          modifier = Modifier.testTag("probe_rebound_notice_${entry.id}"),
        )
      }

      if (!entry.warningMessage.isNullOrBlank()) {
        Text(
          text = entry.warningMessage,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = LabDanger,
          modifier = Modifier.testTag("probe_warning_${entry.id}"),
        )
      }

      // Action buttons (all >= 48.dp height).
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        OutlinedButton(
          onClick = onToggleEnabled,
          enabled = entry.isResolved,
          border = BorderStroke(
            1.dp,
            if (entry.isResolved) probeAccent.copy(alpha = 0.6f) else LabTokens.colors.borderSubtle,
          ),
          contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("probe_toggle_${entry.id}"),
        ) {
          Text(
            text = if (entry.config.enabled) "Disable" else "Enable",
            fontSize = 10.sp,
            color = if (entry.isResolved) probeAccent else LabTextMuted,
            maxLines = 1,
          )
        }
        OutlinedButton(
          onClick = onStartEdit,
          border = BorderStroke(1.dp, LabAmber.copy(alpha = 0.6f)),
          contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("probe_edit_${entry.id}"),
        ) {
          Text(
            text = if (entry.isResolved) "Edit" else "Recover",
            fontSize = 10.sp,
            color = LabAmber,
            maxLines = 1,
          )
        }
        OutlinedButton(
          onClick = onRequestRemove,
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.55f)),
          contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("probe_remove_${entry.id}"),
        ) {
          Text(
            text = "Remove",
            fontSize = 10.sp,
            color = LabDanger,
            maxLines = 1,
          )
        }
      }

      if (isConfirmingRemove) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Button(
            onClick = onConfirmRemove,
            colors = ButtonDefaults.buttonColors(
              containerColor = LabDanger,
              contentColor = LabTextPrimary,
            ),
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("probe_remove_confirm_${entry.id}"),
          ) {
            Text("Confirm Remove", fontSize = 10.sp, maxLines = 1)
          }
          OutlinedButton(
            onClick = onCancelRemove,
            border = BorderStroke(1.dp, LabBorderSubtle),
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("probe_remove_cancel_${entry.id}"),
          ) {
            Text("Cancel", fontSize = 10.sp, color = LabTextPrimary, maxLines = 1)
          }
        }
      }

      if (isEditing) {
        Surface(
          color = LabCanvasBg,
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, probeAccent.copy(alpha = 0.5f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("probe_edit_form"),
        ) {
          Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "Editing ${entry.id} (stable ID preserved)",
              style = MonoReadoutStyle.copy(fontSize = 9.sp),
              color = LabTextSecondary,
            )
            ProbeTextField(
              value = editLabelText,
              label = "Label",
              keyboardType = KeyboardType.Text,
              onValueChange = onEditLabelChange,
              modifier = Modifier.testTag("probe_edit_label_field"),
            )
            ProbeTextField(
              value = editPositionText,
              label = "Position (m)",
              keyboardType = KeyboardType.Decimal,
              onValueChange = onEditPositionChange,
              modifier = Modifier.testTag("probe_edit_position_field"),
            )
            if (!editError.isNullOrBlank()) {
              Text(
                text = editError,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = LabDanger,
                modifier = Modifier.testTag("probe_edit_error"),
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Button(
                onClick = onSaveEdit,
                colors = ButtonDefaults.buttonColors(
                  containerColor = probeAccent,
                  contentColor = LabOnAccent,
                ),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("probe_edit_save_button"),
              ) {
                Text("Save", fontSize = 11.sp, maxLines = 1)
              }
              OutlinedButton(
                onClick = onCancelEdit,
                border = BorderStroke(1.dp, LabBorderSubtle),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("probe_edit_cancel_button"),
              ) {
                Text("Cancel", fontSize = 11.sp, color = LabTextPrimary, maxLines = 1)
              }
            }
          }
        }
      }
    }
  }
}

/** Standalone pressure perturbation `p′(t)` (`Pa`) versus simulation time (`s`) plot. */
@Composable
fun LayeredTimeDomainProbePressurePlot(
  probeLabel: String,
  trace: AcousticProbeTrace?,
  modifier: Modifier = Modifier,
) {
  ProbeTimeSeriesPlotCard(
    title = "Pressure p′(t) [Pa]",
    probeLabel = probeLabel,
    unit = "Pa",
    decimals = 2,
    floorValue = MIN_PRESSURE_FLOOR_PA,
    lineColor = LabCoral,
    note = "Time-domain pressure perturbation vs simulation time (no FFT).",
    trace = trace,
    valueAt = { t, idx -> t.pressureAt(idx) },
    cardTestTag = "probe_plot_pressure",
    canvasTestTag = "probe_plot_pressure_canvas",
    modifier = modifier,
  )
}

/** Standalone particle velocity `u(t)` (`m/s`) versus simulation time (`s`) plot. */
@Composable
fun LayeredTimeDomainProbeVelocityPlot(
  probeLabel: String,
  trace: AcousticProbeTrace?,
  modifier: Modifier = Modifier,
) {
  ProbeTimeSeriesPlotCard(
    title = "Velocity u(t) [m/s]",
    probeLabel = probeLabel,
    unit = "m/s",
    decimals = 4,
    floorValue = MIN_VELOCITY_FLOOR_M_PER_S,
    lineColor = LabEmerald,
    note = "Longitudinal particle velocity vs simulation time (no FFT).",
    trace = trace,
    valueAt = { t, idx -> t.velocityAt(idx) },
    cardTestTag = "probe_plot_velocity",
    canvasTestTag = "probe_plot_velocity_canvas",
    modifier = modifier,
  )
}

/** Standalone instantaneous acoustic intensity `I(t) = p′·u` (`W/m²`) versus simulation time (`s`) plot. */
@Composable
fun LayeredTimeDomainProbeIntensityPlot(
  probeLabel: String,
  trace: AcousticProbeTrace?,
  modifier: Modifier = Modifier,
) {
  ProbeTimeSeriesPlotCard(
    title = "Intensity I(t) [W/m²]",
    probeLabel = probeLabel,
    unit = "W/m²",
    decimals = 3,
    floorValue = MIN_INTENSITY_FLOOR_W_PER_M2,
    lineColor = LabAmber,
    note = "Instantaneous flux p′·u (not cumulative energy or FFT).",
    trace = trace,
    valueAt = { t, idx -> t.intensityAt(idx) },
    cardTestTag = "probe_plot_intensity",
    canvasTestTag = "probe_plot_intensity_canvas",
    modifier = modifier,
  )
}

@Composable
private fun ProbeTimeSeriesPlotCard(
  title: String,
  probeLabel: String,
  unit: String,
  decimals: Int,
  floorValue: Double,
  lineColor: Color,
  note: String,
  trace: AcousticProbeTrace?,
  valueAt: (AcousticProbeTrace, Int) -> Double,
  cardTestTag: String,
  canvasTestTag: String,
  modifier: Modifier = Modifier,
) {
  val sampleCount = trace?.sampleCount ?: 0
  val scaleStats = remember(trace, floorValue) {
    if (trace == null || trace.isEmpty) {
      null
    } else {
      var minT = Double.POSITIVE_INFINITY
      var maxT = Double.NEGATIVE_INFINITY
      var maxAbsV = 0.0
      var finiteCount = 0
      for (i in 0 until trace.sampleCount) {
        val t = trace.timeAt(i)
        val v = valueAt(trace, i)
        if (!t.isFinite() || !v.isFinite()) continue
        if (t < minT) minT = t
        if (t > maxT) maxT = t
        val av = abs(v)
        if (av > maxAbsV) maxAbsV = av
        finiteCount++
      }
      if (finiteCount == 0) {
        null
      } else {
        val safeScale = max(maxAbsV, floorValue)
        Triple(minT, maxT, if (safeScale.isFinite() && safeScale > 0.0) safeScale else floorValue)
      }
    }
  }
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) }

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag(cardTestTag),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = probeLabel,
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = lineColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      if (trace == null || scaleStats == null) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .semantics {
              contentDescription = "$title for $probeLabel: no recorded samples available"
            }
            .testTag(canvasTestTag),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "No recorded samples yet for $probeLabel",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
            color = LabTextMuted,
            textAlign = TextAlign.Center,
          )
        }
      } else {
        val (firstT, lastT, visualScale) = scaleStats
        val tSpan = lastT - firstT
        val desc = buildString {
          append("$title for $probeLabel, $sampleCount samples from ")
          append(formatSiValue(firstT, "s", 5))
          append(" to ")
          append(formatSiValue(lastT, "s", 5))
          append(", scale plus or minus ")
          append(formatSiValue(visualScale, unit, decimals))
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(
            modifier = Modifier
              .width(56.dp)
              .height(104.dp)
              .padding(end = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
          ) {
            Text(
              text = "+${formatSiValue(visualScale, unit, decimals)}",
              style = MonoReadoutStyle.copy(fontSize = 7.sp),
              color = LabTextMuted,
              maxLines = 1,
            )
            Text(
              text = "0",
              style = MonoReadoutStyle.copy(fontSize = 7.sp),
              color = LabTextMuted,
            )
            Text(
              text = "−${formatSiValue(visualScale, unit, decimals)}",
              style = MonoReadoutStyle.copy(fontSize = 7.sp),
              color = LabTextMuted,
              maxLines = 1,
            )
          }

          Canvas(
            modifier = Modifier
              .weight(1f)
              .height(104.dp)
              .semantics { contentDescription = desc }
              .testTag(canvasTestTag),
          ) {
            drawRect(color = LabCanvasBg, size = size)
            val padY = 8.dp.toPx()
            val w = size.width.coerceAtLeast(8f)
            val h = (size.height - 2f * padY).coerceAtLeast(8f)
            val midY = padY + h * 0.5f

            // Zero reference line.
            drawLine(
              color = LabTextMuted.copy(alpha = 0.65f),
              start = Offset(0f, midY),
              end = Offset(w, midY),
              strokeWidth = 1.dp.toPx(),
              pathEffect = dash,
            )

            val n = trace.sampleCount
            if (n == 1 || tSpan <= 0.0) {
              val v = valueAt(trace, n - 1)
              if (v.isFinite()) {
                val norm = (v / visualScale).coerceIn(-1.0, 1.0).toFloat()
                val cy = midY - norm * (h * 0.44f)
                if (cy.isFinite()) {
                  drawCircle(
                    color = lineColor,
                    radius = 4.dp.toPx(),
                    center = Offset(w * 0.5f, cy),
                  )
                }
              }
            } else {
              // Bounded drawing without copying trace arrays.
              val stride = max(1, (n + MAX_PLOT_POINTS - 1) / MAX_PLOT_POINTS)
              val path = Path()
              var open = false
              var segments = 0

              fun plotIndex(idx: Int) {
                val t = trace.timeAt(idx)
                val v = valueAt(trace, idx)
                if (!t.isFinite() || !v.isFinite()) {
                  open = false
                  return
                }
                val x = ((t - firstT) / tSpan).coerceIn(0.0, 1.0).toFloat() * w
                val norm = (v / visualScale).coerceIn(-1.0, 1.0).toFloat()
                val y = midY - norm * (h * 0.44f)
                if (!x.isFinite() || !y.isFinite()) {
                  open = false
                  return
                }
                if (!open) {
                  path.moveTo(x, y)
                  open = true
                } else {
                  path.lineTo(x, y)
                  segments++
                }
              }

              var idx = 0
              while (idx < n) {
                plotIndex(idx)
                idx += stride
              }
              if ((n - 1) % stride != 0) {
                plotIndex(n - 1)
              }
              if (segments > 0) {
                drawPath(
                  path = path,
                  color = lineColor,
                  style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Spacer(modifier = Modifier.width(56.dp))
          Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = formatSiValue(firstT, "s", 5),
              style = MonoReadoutStyle.copy(fontSize = 8.sp),
              color = LabTextMuted,
            )
            Text(
              text = "$sampleCount pts",
              style = MonoReadoutStyle.copy(fontSize = 8.sp),
              color = LabTextSecondary,
            )
            Text(
              text = formatSiValue(lastT, "s", 5),
              style = MonoReadoutStyle.copy(fontSize = 8.sp),
              color = LabTextMuted,
            )
          }
        }
      }

      Text(
        text = note,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
        color = LabTextMuted,
      )
    }
  }
}

/**
 * Displays the precomputed Stage 7C [AcousticProbeAnalysisResult] statistics for [probe].
 * Never recomputes statistics inside Compose and distinguishes empty data from zero-valued signals.
 */
@Composable
fun LayeredTimeDomainProbeStatisticsCard(
  probe: LayeredTimeDomainProbeEntry?,
  modifier: Modifier = Modifier,
  analysisFreshness: LayeredTimeDomainProbeAnalysisFreshness =
    LayeredTimeDomainProbeAnalysisFreshness.EMPTY,
  workerState: LayeredTimeDomainProbeWorkerState =
    LayeredTimeDomainProbeWorkerState.IDLE,
  isRetryingAnalysis: Boolean = false,
) {
  val freshnessBadgeColor = when {
    analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE &&
      workerState == LayeredTimeDomainProbeWorkerState.FAILED -> LabDanger
    analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.EMPTY -> LabTextMuted
    analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.CURRENT -> LabEmerald
    analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE -> LabAmber
    else -> LabCoral
  }

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("probe_stats_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Statistical Summary",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        Text(
          text = probe?.let { "${it.label} (${it.id})" } ?: "None",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = probeAccent,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.testTag("probe_stats_probe_header"),
        )
      }

      if (analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE ||
        analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.INVALIDATED
      ) {
        val badgeText = when {
          analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE && isRetryingAnalysis ->
            "STALE — retrying analysis…"
          analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE &&
            workerState == LayeredTimeDomainProbeWorkerState.FAILED ->
            "STALE — failed; retry analysis"
          analysisFreshness == LayeredTimeDomainProbeAnalysisFreshness.STALE ->
            "STALE — updating statistics"
          else ->
            "INVALIDATED — cleared by reset or geometry change"
        }
        ProbePill(
          text = badgeText,
          accent = freshnessBadgeColor,
          backgroundColor = freshnessBadgeColor.copy(alpha = 0.14f),
          contentDescription = "Statistical summary freshness: $badgeText",
          modifier = Modifier.testTag("probe_stats_freshness_badge"),
        )
      }

      when {
        probe == null -> {
          Text(
            text = "Select a probe to inspect time-domain statistics.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = LabTextMuted,
            modifier = Modifier.testTag("probe_stats_empty"),
          )
        }
        probe.analysisResult is AcousticProbeAnalysisResult.Empty -> {
          Text(
            text = "Empty recording — no samples recorded yet for ${probe.label}.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = LabTextMuted,
            modifier = Modifier.testTag("probe_stats_empty"),
          )
        }
        probe.analysisResult is AcousticProbeAnalysisResult.Computed -> {
          val s = probe.analysisResult.statistics
          val allZero = s.peakAbsPressurePa == 0.0 &&
            s.peakAbsVelocityMPerS == 0.0 &&
            s.peakPositiveIntensityWPerM2 == 0.0 &&
            s.peakNegativeIntensityWPerM2 == 0.0
          if (allZero) {
            Text(
              text = "Zero-valued physical measurement across ${s.sampleCount} recorded sample(s).",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
              color = probeAccent,
              modifier = Modifier.testTag("probe_stats_zero_note"),
            )
          }

          StatGroup(title = "Window") {
            StatRow("Samples", "${s.sampleCount}")
            StatRow("First t", formatSiValue(s.firstTimeSeconds, "s", 5))
            StatRow("Last t", formatSiValue(s.lastTimeSeconds, "s", 5))
            StatRow("Duration", formatSiValue(s.durationSeconds, "s", 5))
          }
          StatGroup(title = "Pressure p′ (Pa)") {
            StatRow("Min", formatSiValue(s.minPressurePa, "Pa", 3))
            StatRow("Max", formatSiValue(s.maxPressurePa, "Pa", 3))
            StatRow("Peak |p′|", formatSiValue(s.peakAbsPressurePa, "Pa", 3))
            StatRow("Mean", formatSiValue(s.meanPressurePa, "Pa", 3))
            StatRow("RMS", formatSiValue(s.rmsPressurePa, "Pa", 3))
          }
          StatGroup(title = "Velocity u (m/s)") {
            StatRow("Min", formatSiValue(s.minVelocityMPerS, "m/s", 5))
            StatRow("Max", formatSiValue(s.maxVelocityMPerS, "m/s", 5))
            StatRow("Peak |u|", formatSiValue(s.peakAbsVelocityMPerS, "m/s", 5))
          }
          StatGroup(title = "Instantaneous Intensity I = p′·u (W/m²)") {
            StatRow("Mean", formatSiValue(s.meanIntensityWPerM2, "W/m²", 4))
            StatRow("Peak +", formatSiValue(s.peakPositiveIntensityWPerM2, "W/m²", 4))
            StatRow("Peak −", formatSiValue(s.peakNegativeIntensityWPerM2, "W/m²", 4))
          }
        }
      }
    }
  }
}

@Composable
private fun StatGroup(
  title: String,
  content: @Composable () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
      color = LabTextSecondary,
    )
    Surface(
      color = LabCanvasBg,
      shape = RoundedCornerShape(8.dp),
      border = BorderStroke(1.dp, LabBorderSubtle),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        content()
      }
    }
  }
}

@Composable
private fun StatRow(
  label: String,
  value: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
      color = LabTextMuted,
    )
    Text(
      text = value,
      style = MonoReadoutStyle.copy(fontSize = 10.sp),
      color = LabTextPrimary,
      textAlign = TextAlign.End,
    )
  }
}

@Composable
private fun CompactTransportButton(
  label: String,
  enabled: Boolean,
  containerColor: Color,
  contentColor: Color,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Button(
    onClick = onClick,
    enabled = enabled,
    colors = ButtonDefaults.buttonColors(
      containerColor = containerColor,
      contentColor = contentColor,
      disabledContainerColor = LabSurfaceElevated,
      disabledContentColor = LabTextMuted,
    ),
    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
    modifier = modifier
      .heightIn(min = 48.dp)
      .semantics { this.contentDescription = contentDescription },
  ) {
    Text(
      text = label,
      fontSize = 10.sp,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun TelemetryCell(
  label: String,
  value: String,
) {
  Column {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
      color = LabTextMuted,
    )
    Text(
      text = value,
      style = MonoReadoutStyle.copy(fontSize = 10.sp),
      color = LabTextPrimary,
      maxLines = 1,
    )
  }
}

@Composable
private fun ProbePill(
  text: String,
  accent: Color,
  backgroundColor: Color,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = backgroundColor,
    shape = RoundedCornerShape(6.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    modifier = modifier.semantics(mergeDescendants = true) { this.contentDescription = contentDescription },
  ) {
    Text(
      text = text,
      style = MonoReadoutStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.SemiBold),
      color = accent,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
    )
  }
}

@Composable
private fun StatusBanner(
  message: String,
  accent: Color,
  testTag: String,
) {
  Surface(
    color = accent.copy(alpha = 0.12f),
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
    modifier = Modifier
      .fillMaxWidth()
      .semantics(mergeDescendants = true) {}
      .testTag(testTag),
  ) {
    Text(
      text = message,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
      color = LabTextPrimary,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
    )
  }
}

@Composable
private fun MinSampleIntervalControl(
  currentIntervalSeconds: Double,
  enabled: Boolean,
  onSetMinSampleInterval: (Double) -> LayeredTimeDomainValidationResult<Double>,
) {
  var lastObservedInterval by rememberSaveable { mutableStateOf(currentIntervalSeconds) }
  var intervalText by rememberSaveable { mutableStateOf(formatExactSeconds(currentIntervalSeconds)) }
  var intervalError by rememberSaveable { mutableStateOf<String?>(null) }

  if (currentIntervalSeconds != lastObservedInterval) {
    lastObservedInterval = currentIntervalSeconds
    intervalText = formatExactSeconds(currentIntervalSeconds)
    intervalError = null
  }

  val formattedValue = formatExactSeconds(currentIntervalSeconds)
  val effectiveSummary = if (currentIntervalSeconds == 0.0) {
    "0 s (every snapshot)"
  } else {
    "$formattedValue s"
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("probe_min_interval_control"),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "Min Sample Interval",
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = LabTextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = effectiveSummary,
        style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
        color = probeAccent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
          .semantics {
            contentDescription = "Effective minimum sample interval: $effectiveSummary"
          }
          .testTag("probe_min_interval_value"),
      )
    }

    ProbeTextField(
      value = intervalText,
      label = "Minimum sample interval (s, 0 = every)",
      keyboardType = KeyboardType.Ascii,
      enabled = enabled,
      isError = !intervalError.isNullOrBlank(),
      onValueChange = { updated ->
        intervalText = updated
        if (intervalError != null) {
          intervalError = null
        }
      },
      modifier = Modifier
        .semantics {
          contentDescription = "Minimum sample interval in seconds, currently $effectiveSummary"
        }
        .testTag("probe_min_interval_field"),
    )

    if (!intervalError.isNullOrBlank()) {
      Text(
        text = intervalError.orEmpty(),
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = LabDanger,
        modifier = Modifier.testTag("probe_min_interval_error"),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = {
          val trimmed = intervalText.trim()
          val parsed = trimmed.toDoubleOrNull()
          if (trimmed.isEmpty() || parsed == null) {
            intervalError = "Enter a finite number in seconds (for example, 0, 0.001, or 2e-5)."
            return@Button
          }
          val normalized = if (parsed == 0.0) 0.0 else parsed
          when (val result = onSetMinSampleInterval(normalized)) {
            is LayeredTimeDomainValidationResult.Valid -> {
              intervalError = null
              lastObservedInterval = result.value
              intervalText = formatExactSeconds(result.value)
            }
            is LayeredTimeDomainValidationResult.Invalid -> {
              intervalError = result.issues.joinToString(separator = " ") { it.message }
            }
          }
        },
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
          containerColor = probeAccent,
          contentColor = LabOnAccent,
          disabledContainerColor = LabSurfaceElevated,
          disabledContentColor = LabTextMuted,
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = Modifier
          .weight(1f)
          .heightIn(min = 48.dp)
          .semantics {
            contentDescription = "Apply minimum sample interval in seconds"
          }
          .testTag("probe_min_interval_apply_button"),
      ) {
        Text(
          text = "Apply",
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      OutlinedButton(
        onClick = {
          when (val result = onSetMinSampleInterval(0.0)) {
            is LayeredTimeDomainValidationResult.Valid -> {
              intervalError = null
              lastObservedInterval = result.value
              intervalText = formatExactSeconds(result.value)
            }
            is LayeredTimeDomainValidationResult.Invalid -> {
              intervalError = result.issues.joinToString(separator = " ") { it.message }
            }
          }
        },
        enabled = enabled && currentIntervalSeconds != 0.0,
        border = BorderStroke(1.dp, LabBorderSubtle),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = Modifier
          .weight(1f)
          .heightIn(min = 48.dp)
          .semantics {
            contentDescription = "Set minimum sample interval to zero seconds to record every snapshot"
            stateDescription = if (currentIntervalSeconds == 0.0) "Active" else "Available"
          }
          .testTag("probe_min_interval_zero_button"),
      ) {
        Text(
          text = "Every (0 s)",
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          color = if (enabled && currentIntervalSeconds != 0.0) LabTextPrimary else LabTextMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun ProbeTextField(
  value: String,
  label: String,
  keyboardType: KeyboardType,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  isError: Boolean = false,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    enabled = enabled,
    isError = isError,
    singleLine = true,
    label = {
      Text(
        text = label,
        fontSize = 10.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    },
    textStyle = MonoReadoutStyle.copy(fontSize = 11.sp, color = LabTextPrimary),
    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    colors = OutlinedTextFieldDefaults.colors(
      focusedBorderColor = probeAccent,
      unfocusedBorderColor = LabTokens.colors.borderSubtle,
      focusedTextColor = LabTextPrimary,
      unfocusedTextColor = LabTextPrimary,
      focusedLabelColor = probeAccent,
      unfocusedLabelColor = LabTextSecondary,
      errorBorderColor = LabDanger,
      errorLabelColor = LabDanger,
    ),
    modifier = modifier.fillMaxWidth(),
  )
}

private fun formatExactMeters(value: Double): String {
  if (!value.isFinite()) return String.format(Locale.US, "%s", value)
  if (value == 0.0) return "0"
  return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
}

private fun formatExactSeconds(value: Double): String = formatExactMeters(value)
