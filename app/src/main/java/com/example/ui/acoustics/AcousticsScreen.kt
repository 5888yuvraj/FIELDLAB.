package com.example.ui.acoustics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.physics.acoustics.AcousticRecorderState
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabCyanContainer
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import kotlinx.coroutines.isActive

/**
 * Interactive one-dimensional linear acoustics laboratory screen hosting:
 * - **Uniform Medium** (default, Stage 6S backed by Stage 6R [com.example.physics.acoustics.AcousticWaveEngine]).
 * - **Layered Media** (Stage 6T backed by [com.example.physics.acoustics.LayeredAcousticWaveEngine]).
 * - **Time-Domain** (Stage 7B backed by Stage 7A [com.example.physics.acoustics.LayeredRelaxationWaveEngine]).
 *
 * Only the active experience mounts its lifecycle-aware `withFrameNanos` loop; switching
 * experiences or leaving the Acoustics module cancels and disposes inactive simulation loops.
 * No nested Scaffold layouts.
 */
@Composable
fun AcousticsScreen(
  controller: AcousticController = viewModel<AcousticViewModel>().controller,
  layeredController: LayeredAcousticController = viewModel<LayeredAcousticViewModel>().controller,
  layeredTimeDomainController: LayeredTimeDomainController =
    viewModel<LayeredTimeDomainViewModel>().controller,
  initialExperience: AcousticsExperience = AcousticsExperience.UNIFORM_MEDIUM,
  modifier: Modifier = Modifier,
  layeredTimeDomainProbeSession: LayeredTimeDomainProbeSession? = null,
) {
  var activeExperience by rememberSaveable { mutableStateOf(initialExperience) }
  val externalProbeSession = layeredTimeDomainProbeSession ?: layeredTimeDomainController.attachedProbeSession
  val ownedFallbackProbeSession = remember(layeredTimeDomainController, externalProbeSession) {
    if (externalProbeSession == null) {
      LayeredTimeDomainProbeSession(controller = layeredTimeDomainController)
    } else {
      null
    }
  }
  DisposableEffect(ownedFallbackProbeSession) {
    onDispose {
      ownedFallbackProbeSession?.dispose()
    }
  }
  val activeProbeSession = externalProbeSession ?: ownedFallbackProbeSession!!

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(LabCanvasBg)
      .testTag("acoustics_screen"),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Internal sub-experience bar (Uniform Medium default, Layered Media, Time-Domain).
    Surface(
      color = LabSurface,
      border = BorderStroke(1.dp, LabBorderSubtle),
      modifier = Modifier
        .widthIn(max = 720.dp)
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 6.dp)
        .testTag("acoustics_experience_bar"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        AcousticsExperienceTab(
          label = stringResource(R.string.acoustics_exp_uniform),
          selected = activeExperience == AcousticsExperience.UNIFORM_MEDIUM,
          onClick = { activeExperience = AcousticsExperience.UNIFORM_MEDIUM },
          testTag = "acoustics_exp_uniform_tab",
          contentDescription = stringResource(R.string.cd_acoustics_exp_uniform),
          modifier = Modifier.weight(1f),
        )
        AcousticsExperienceTab(
          label = stringResource(R.string.acoustics_exp_layered),
          selected = activeExperience == AcousticsExperience.LAYERED_MEDIA,
          onClick = { activeExperience = AcousticsExperience.LAYERED_MEDIA },
          testTag = "acoustics_exp_layered_tab",
          contentDescription = stringResource(R.string.cd_acoustics_exp_layered),
          modifier = Modifier.weight(1f),
        )
        AcousticsExperienceTab(
          label = stringResource(R.string.acoustics_exp_layered_td),
          selected = activeExperience == AcousticsExperience.LAYERED_TIME_DOMAIN,
          onClick = { activeExperience = AcousticsExperience.LAYERED_TIME_DOMAIN },
          testTag = "acoustics_exp_layered_td_tab",
          contentDescription = stringResource(R.string.cd_acoustics_exp_layered_td),
          modifier = Modifier.weight(1f),
        )
      }
    }

    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      when (activeExperience) {
        AcousticsExperience.UNIFORM_MEDIUM -> UniformMediumContent(controller = controller)
        AcousticsExperience.LAYERED_MEDIA -> LayeredMediaContent(controller = layeredController)
        AcousticsExperience.LAYERED_TIME_DOMAIN ->
          LayeredTimeDomainContent(
            controller = layeredTimeDomainController,
            probeSession = activeProbeSession,
          )
      }
    }
  }
}

@Composable
private fun UniformMediumContent(controller: AcousticController) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  var educationExpanded by rememberSaveable { mutableStateOf(false) }

  DisposableEffect(lifecycleOwner, controller) {
    val token = controller.onFrameLoopStarted()
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped(token)
    }
  }

  LaunchedEffect(controller) {
    while (isActive) {
      withFrameNanos { frameTimeNanos ->
        controller.onAnimationFrame(frameTimeNanos)
      }
    }
  }

  Column(
    modifier = Modifier
      .widthIn(max = 720.dp)
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    AcousticDuctVisualizationCard(
      controller = controller,
      lengthMeters = uiState.lengthMeters,
      simulationTime = uiState.simulationTime,
      boundaryConditions = uiState.boundaryConditions,
      probeNormalizedPosition = uiState.probe.normalizedPosition,
    )
    AcousticPressureGraphCard(
      controller = controller,
      lengthMeters = uiState.lengthMeters,
      cellCount = uiState.cellCount,
      boundaryConditions = uiState.boundaryConditions,
      simulationTime = uiState.simulationTime,
      maxAbsPressurePa = uiState.maxAbsPressurePa,
    )
    AcousticVelocityGraphCard(
      controller = controller,
      lengthMeters = uiState.lengthMeters,
      faceCount = uiState.faceCount,
      boundaryConditions = uiState.boundaryConditions,
      maxAbsVelocityMPerS = uiState.maxAbsVelocityMPerS,
    )
    AcousticPlaybackCard(
      uiState = uiState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
    AcousticProfileSelectorCard(
      uiState = uiState,
      onSelectProfile = { controller.selectProfile(it) },
      onPulseAmplitudeChange = { controller.applyParameters(amplitudePa = it) },
      onPulseCenterFractionChange = { controller.applyParameters(centerFraction = it) },
      onPulseWidthChange = { controller.applyParameters(widthMeters = it) },
      onPulseDirectionChange = { controller.applyParameters(direction = it) },
      onModeNumberChange = { controller.applyParameters(nextModeNumber = it) },
    )
    AcousticBoundarySelectorCard(
      uiState = uiState,
      onSelectLeft = { controller.setLeftEndCondition(it) },
      onSelectRight = { controller.setRightEndCondition(it) },
    )
    AcousticMediumControlsCard(
      uiState = uiState,
      onApplyPreset = { controller.applyMediumPreset(it) },
      onApplyCellCount = { controller.applyParameters(cellCount = it) },
      onApplyCustom = { rho, c, l, a, n ->
        controller.applyParameters(
          densityKgPerM3 = rho,
          soundSpeedMPerS = c,
          lengthMeters = l,
          crossSectionAreaM2 = a,
          cellCount = n,
        )
      },
      onInvalidInput = { controller.reportInputError(it) },
    )
    AcousticProbeCard(
      uiState = uiState,
      onProbeNormalizedChange = { controller.setProbeNormalizedPosition(it) },
    )
    AcousticMeasurementsCard(uiState = uiState)
    AcousticEducationCard(
      expanded = educationExpanded,
      onToggle = { educationExpanded = !educationExpanded },
    )
  }
}

@Composable
private fun LayeredMediaContent(controller: LayeredAcousticController) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  var interfaceExpanded by rememberSaveable { mutableStateOf(true) }
  var attenuationExpanded by rememberSaveable { mutableStateOf(false) }
  var relaxationExpanded by rememberSaveable { mutableStateOf(false) }
  var freqExpanded by rememberSaveable { mutableStateOf(false) }

  DisposableEffect(lifecycleOwner, controller) {
    val token = controller.onFrameLoopStarted()
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped(token)
      controller.cancelActiveSweep()
    }
  }

  LaunchedEffect(controller) {
    while (isActive) {
      withFrameNanos { frameTimeNanos ->
        controller.onAnimationFrame(frameTimeNanos)
      }
    }
  }

  Column(
    modifier = Modifier
      .widthIn(max = 720.dp)
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 12.dp, vertical = 8.dp)
      .testTag("layered_acoustics_content"),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    LayeredAcousticDuctVisualizationCard(
      controller = controller,
      layers = uiState.layers,
      lengthMeters = uiState.lengthMeters,
      simulationTime = uiState.simulationTime,
      boundaryConditions = uiState.boundaryConditions,
      displayGain = uiState.displayGain,
      onDisplayGainChange = { controller.setDisplayGain(it) },
      layerAttenuations = if (uiState.analysisMode == LayeredAnalysisMode.POWER_LAW_ATTENUATION) {
        uiState.layerAttenuations
      } else {
        emptyList()
      },
    )
    LayeredAcousticPressureGraphCard(
      controller = controller,
      lengthMeters = uiState.lengthMeters,
      cellCount = uiState.cellCount,
      boundaryConditions = uiState.boundaryConditions,
      maxAbsPressurePa = uiState.maxAbsPressurePa,
      displayGain = uiState.displayGain,
    )
    LayeredAcousticVelocityGraphCard(
      controller = controller,
      lengthMeters = uiState.lengthMeters,
      faceCount = uiState.faceCount,
      boundaryConditions = uiState.boundaryConditions,
      maxAbsVelocityMPerS = uiState.maxAbsVelocityMPerS,
      displayGain = uiState.displayGain,
    )
    LayeredAcousticPlaybackCard(
      uiState = uiState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
    LayeredAcousticInterfaceAnalysisCard(
      uiState = uiState,
      expanded = interfaceExpanded,
      onToggle = { interfaceExpanded = !interfaceExpanded },
      onSelectInterface = { controller.selectInterface(it) },
      onSelectIncidence = { controller.setIncidenceDirection(it) },
    )
    LayeredAnalysisModeSelectorCard(
      activeMode = uiState.analysisMode,
      onSelectMode = { controller.setAnalysisMode(it) },
    )
    if (uiState.analysisMode == LayeredAnalysisMode.POWER_LAW_ATTENUATION) {
      LayeredAcousticAttenuationCard(
        uiState = uiState,
        expanded = attenuationExpanded,
        onToggle = { attenuationExpanded = !attenuationExpanded },
        onApplyLayerAttenuation = { idx, alphaRef, fRefHz, exponent ->
          controller.setLayerAttenuation(idx, alphaRef, fRefHz, exponent)
        },
        onResetAllLossless = { controller.resetLayerAttenuationToLossless() },
        onInvalidInput = { controller.reportAttenuationError(it) },
      )
    } else {
      LayeredAcousticRelaxationCard(
        uiState = uiState,
        expanded = relaxationExpanded,
        onToggle = { relaxationExpanded = !relaxationExpanded },
        onAddMechanism = { idx, delta, tau ->
          controller.addRelaxationMechanism(idx, delta, tau)
        },
        onRemoveMechanism = { idx, mechIdx ->
          controller.removeRelaxationMechanism(idx, mechIdx)
        },
        onClearLayer = { idx -> controller.clearLayerRelaxation(idx) },
        onResetAllLossless = { controller.clearLayerRelaxation(null) },
        onInvalidInput = { controller.reportRelaxationError(it) },
      )
    }
    LayeredAcousticFrequencyResponseCard(
      uiState = uiState,
      expanded = freqExpanded,
      onToggle = { freqExpanded = !freqExpanded },
      onAnalyze = { fMin, fMax, n, spacing ->
        controller.requestFrequencySweep(fMin, fMax, n, spacing)
      },
      onInvalidInput = { controller.reportSweepError(it) },
    )
    LayeredAcousticPulseCard(
      uiState = uiState,
      onApplyPulse = { amp, ctr, wid, dir, src ->
        controller.applyConfiguration(
          pulseAmplitudePa = amp,
          pulseCenterMeters = ctr,
          pulseWidthMeters = wid,
          pulseDirection = dir,
          sourceLayerIndex = src,
        )
      },
      onInvalidInput = { controller.reportInputError(it) },
    )
    LayeredAcousticLayerConfigCard(
      uiState = uiState,
      onSelectLayerCount = { controller.setLayerCount(it) },
      onApplyLayers = { l, a, nTot, layers ->
        val safeSrc = uiState.sourceLayerIndex.coerceIn(layers.indices)
        val dx = if (nTot > 0) l / nTot else uiState.dx
        var startM = 0.0
        for (i in 0 until safeSrc) startM += layers[i].cellCount * dx
        val endM = startM + layers[safeSrc].cellCount * dx
        val safeCenter = uiState.pulseCenterMeters.coerceIn(startM + 0.01, (endM - 0.01).coerceAtLeast(startM + 0.01))
        val safeWidth = uiState.pulseWidthMeters.coerceIn(dx, ((endM - startM) / 6.5).coerceAtLeast(dx))
        controller.applyConfiguration(
          lengthMeters = l,
          crossSectionAreaM2 = a,
          cellCount = nTot,
          layers = layers,
          sourceLayerIndex = safeSrc,
          pulseCenterMeters = safeCenter,
          pulseWidthMeters = safeWidth,
        )
      },
      onInvalidInput = { controller.reportInputError(it) },
    )
    LayeredAcousticBoundaryCard(
      uiState = uiState,
      onSelectLeft = { controller.setLeftEndCondition(it) },
      onSelectRight = { controller.setRightEndCondition(it) },
    )
    LayeredAcousticMeasurementsCard(uiState = uiState)
  }
}

@Composable
private fun LayeredTimeDomainContent(
  controller: LayeredTimeDomainController,
  probeSession: LayeredTimeDomainProbeSession,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val probeCoordinator = probeSession.coordinator
  val probeUiState by probeCoordinator.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val committedConfig = uiState.configuration

  // Read AtomicReference snapshot in lockstep with observable controller state updates.
  val currentSnapshot = remember(
    controller,
    committedConfig,
    uiState.stepCount,
    uiState.simulationTimeSeconds,
    uiState.energy,
  ) {
    controller.latestSnapshot
  }

  // Hoist editor state here so collapsing/expanding preserves unapplied draft edits and issues.
  // Leaving the tab disposes LayeredTimeDomainContent and resets unapplied drafts on re-entry.
  var editorExpanded by rememberSaveable { mutableStateOf(false) }
  var draft by remember(controller) {
    mutableStateOf(LayeredTimeDomainRegionEditorDraft.fromConfiguration(committedConfig))
  }
  var selectedTarget by remember(controller) {
    mutableStateOf(targetForRegionIndex(uiState.selectedRegionIndex, draft))
  }
  var validationIssues by remember(controller) {
    mutableStateOf<List<LayeredTimeDomainValidationIssue>>(emptyList())
  }
  var isApplying by remember(controller) { mutableStateOf(false) }

  LaunchedEffect(committedConfig) {
    val refreshed = LayeredTimeDomainRegionEditorDraft.fromConfiguration(committedConfig)
    draft = refreshed
    selectedTarget = clampTarget(selectedTarget, refreshed)
    validationIssues = emptyList()
    isApplying = false
  }

  var probePanelExpanded by rememberSaveable { mutableStateOf(false) }

  var activeLoopToken by remember(lifecycleOwner, controller) { mutableLongStateOf(0L) }
  DisposableEffect(lifecycleOwner, controller, probeSession) {
    val token = controller.onFrameLoopStarted()
    activeLoopToken = token
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        probeSession.onVisibilityLost()
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      probeSession.onVisibilityLost()
      controller.onFrameLoopStopped(token)
      activeLoopToken = 0L
    }
  }

  LaunchedEffect(controller, activeLoopToken) {
    val token = activeLoopToken
    if (token == 0L) return@LaunchedEffect
    while (isActive) {
      withFrameNanos { frameTimeNanos ->
        controller.onAnimationFrame(frameTimeNanos, token)
      }
    }
  }

  val committedDraft = remember(committedConfig) {
    LayeredTimeDomainRegionEditorDraft.fromConfiguration(committedConfig)
  }
  val isDraftDirty = draft != committedDraft
  val expandDescription = if (editorExpanded) {
    stringResource(R.string.cd_layered_td_editor_collapse)
  } else {
    stringResource(R.string.cd_layered_td_editor_expand)
  }

  val probeMarkers = remember(probeUiState.probes) {
    probeUiState.probes.toProbeMarkers()
  }
  val processingStatus = probeUiState.processingStatus
  val baseProbeExpandDescription = if (probePanelExpanded) {
    stringResource(R.string.cd_layered_td_probe_panel_collapse)
  } else {
    stringResource(R.string.cd_layered_td_probe_panel_expand)
  }
  val hasReboundDisabledProbes = probeUiState.probes.any { it.isReboundDisabled }
  val probeStatusSummary = when {
    processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED ->
      "Status: worker failed. Open to retry analysis."
    processingStatus.overloaded || processingStatus.workerState == LayeredTimeDomainProbeWorkerState.OVERLOADED ->
      "Status: overloaded and paused. Open to review and resume."
    probeUiState.hasUnresolvedProbes ->
      "Status: unresolved probes."
    hasReboundDisabledProbes ->
      "Status: rebound probe(s) disabled. Open to review and enable."
    else -> null
  }
  val probeExpandDescription = if (!probePanelExpanded && probeStatusSummary != null) {
    "$baseProbeExpandDescription. $probeStatusSummary"
  } else {
    baseProbeExpandDescription
  }

  Column(
    modifier = Modifier
      .widthIn(max = 720.dp)
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 12.dp, vertical = 8.dp)
      .testTag("layered_td_content"),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    LayeredTimeDomainVisualization(
      uiState = uiState,
      snapshot = currentSnapshot,
      probeMarkers = probeMarkers,
    )

    LayeredTimeDomainPlaybackControlsCard(controller = controller)

    Surface(
      onClick = { editorExpanded = !editorExpanded },
      color = LabSurface,
      shape = RoundedCornerShape(14.dp),
      border = BorderStroke(1.dp, LabBorderSubtle),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .semantics { contentDescription = expandDescription }
        .testTag("layered_td_editor_toggle"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.layered_td_editor_panel_title),
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          when {
            validationIssues.isNotEmpty() -> {
              Text(
                text = "ISSUES",
                style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = LabDanger,
              )
            }
            isDraftDirty -> {
              Text(
                text = "UNSAVED",
                style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = LabAmber,
              )
            }
          }
          Text(
            text = if (editorExpanded) "Hide" else "Edit",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (editorExpanded) LabTextMuted else LabCyan,
          )
        }
      }
    }

    if (editorExpanded) {
      LayeredTimeDomainRegionEditor(
        committedConfiguration = committedConfig,
        draft = draft,
        selectedTarget = clampTarget(selectedTarget, draft),
        validationIssues = validationIssues,
        isApplying = isApplying,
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
          if (isApplying) return@LayeredTimeDomainRegionEditor
          isApplying = true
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
            isApplying = false
          }
        },
        onRevert = {
          if (isApplying) return@LayeredTimeDomainRegionEditor
          val reverted = LayeredTimeDomainRegionEditorDraft.fromConfiguration(committedConfig)
          draft = reverted
          selectedTarget = clampTarget(selectedTarget, reverted)
          validationIssues = emptyList()
        },
      )
    }

    Surface(
      onClick = { probePanelExpanded = !probePanelExpanded },
      color = LabSurface,
      shape = RoundedCornerShape(14.dp),
      border = BorderStroke(1.dp, LabBorderSubtle),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .semantics { contentDescription = probeExpandDescription }
        .testTag("layered_td_probe_panel_toggle"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.layered_td_probe_panel_title),
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          when {
            processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED -> {
              Text(
                text = "FAILED",
                style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = LabDanger,
                modifier = Modifier.testTag("layered_td_probe_panel_status_badge"),
              )
            }
            processingStatus.overloaded || processingStatus.workerState == LayeredTimeDomainProbeWorkerState.OVERLOADED -> {
              Text(
                text = "OVERLOADED",
                style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = LabDanger,
                modifier = Modifier.testTag("layered_td_probe_panel_status_badge"),
              )
            }
            probeUiState.hasUnresolvedProbes -> {
              Text(
                text = "UNRESOLVED",
                style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = LabDanger,
                modifier = Modifier.testTag("layered_td_probe_panel_status_badge"),
              )
            }
            hasReboundDisabledProbes -> {
              Text(
                text = "REBOUND",
                style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = LabAmber,
                modifier = Modifier.testTag("layered_td_probe_panel_status_badge"),
              )
            }
            probeUiState.recorderState == AcousticRecorderState.RECORDING -> {
              Text(
                text = "REC",
                style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = LabEmerald,
                modifier = Modifier.testTag("layered_td_probe_panel_status_badge"),
              )
            }
            probeUiState.recorderState == AcousticRecorderState.PAUSED -> {
              Text(
                text = "PAUSED",
                style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = LabAmber,
                modifier = Modifier.testTag("layered_td_probe_panel_status_badge"),
              )
            }
          }
          if (probeUiState.probes.isNotEmpty()) {
            Text(
              text = "${probeUiState.probes.size}",
              style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
              color = LabTextSecondary,
            )
          }
          Text(
            text = if (probePanelExpanded) "Hide" else "Open",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (probePanelExpanded) LabTextMuted else LabCyan,
          )
        }
      }
    }

    if (probePanelExpanded) {
      LayeredTimeDomainProbePanel(coordinator = probeCoordinator)
    }
  }
}

@Composable
private fun AcousticsExperienceTab(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
  contentDescription: String? = null,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) LabCyanContainer else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = modifier
      .heightIn(min = 48.dp)
      .semantics {
        role = Role.Tab
        this.selected = selected
        if (contentDescription != null) {
          this.contentDescription = contentDescription
        }
      }
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall.copy(
          fontSize = 10.sp,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) LabCyan else LabTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
