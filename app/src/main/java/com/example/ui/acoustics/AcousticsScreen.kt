package com.example.ui.acoustics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.physics.acoustics.AcousticRecorderState
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabTokens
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
  controller: AcousticController? = null,
  layeredController: LayeredAcousticController? = null,
  layeredTimeDomainController: LayeredTimeDomainController? = null,
  initialExperience: AcousticsExperience = AcousticsExperience.UNIFORM_MEDIUM,
  launchKey: String? = null,
  modifier: Modifier = Modifier,
  layeredTimeDomainProbeSession: LayeredTimeDomainProbeSession? = null,
) {
  var activeExperience by rememberSaveable { mutableStateOf(initialExperience) }
  var appliedLaunchKey by rememberSaveable { mutableStateOf<String?>(null) }
  var showInspectorSheet by rememberSaveable { mutableStateOf(false) }
  var activeInspectorTab by rememberSaveable { mutableStateOf(AcousticsInspectorTab.THEORY) }

  LaunchedEffect(launchKey, initialExperience) {
    if (launchKey != null && launchKey != appliedLaunchKey) {
      appliedLaunchKey = launchKey
      activeExperience = initialExperience
    }
  }

  // Lazily resolve only the active experience's ViewModel so inactive engines never initialize
  // eagerly while retaining ViewModelStoreOwner ownership across experience switches.
  val activeUniformController = if (activeExperience == AcousticsExperience.UNIFORM_MEDIUM) {
    controller ?: viewModel<AcousticViewModel>().controller
  } else {
    null
  }
  val activeLayeredController = if (activeExperience == AcousticsExperience.LAYERED_MEDIA) {
    layeredController ?: viewModel<LayeredAcousticViewModel>().controller
  } else {
    null
  }
  val activeTimeDomainController = if (activeExperience == AcousticsExperience.LAYERED_TIME_DOMAIN) {
    layeredTimeDomainController ?: viewModel<LayeredTimeDomainViewModel>().controller
  } else {
    null
  }

  val externalProbeSession = if (activeTimeDomainController != null) {
    layeredTimeDomainProbeSession ?: activeTimeDomainController.attachedProbeSession
  } else {
    null
  }
  val ownedFallbackProbeSession = remember(activeTimeDomainController, externalProbeSession) {
    if (activeTimeDomainController != null && externalProbeSession == null) {
      LayeredTimeDomainProbeSession(controller = activeTimeDomainController)
    } else {
      null
    }
  }
  DisposableEffect(ownedFallbackProbeSession) {
    onDispose {
      ownedFallbackProbeSession?.dispose()
    }
  }
  val activeProbeSession = externalProbeSession ?: ownedFallbackProbeSession

  // Collect read-only UI states solely to populate the header badge and shared inspector without
  // starting any inactive frame loops.
  val inspectorSnapshot = when (activeExperience) {
    AcousticsExperience.UNIFORM_MEDIUM -> {
      val state by activeUniformController!!.uiState.collectAsStateWithLifecycle()
      buildUniformInspectorSnapshot(state)
    }
    AcousticsExperience.LAYERED_MEDIA -> {
      val state by activeLayeredController!!.uiState.collectAsStateWithLifecycle()
      buildLayeredInspectorSnapshot(state)
    }
    AcousticsExperience.LAYERED_TIME_DOMAIN -> {
      val tdState by activeTimeDomainController!!.uiState.collectAsStateWithLifecycle()
      val probeState by activeProbeSession!!.coordinator.uiState.collectAsStateWithLifecycle()
      buildTimeDomainInspectorSnapshot(tdState, probeState)
    }
  }

  val colors = LabTokens.colors

  val onInspectorStart: () -> Unit = {
    when (activeExperience) {
      AcousticsExperience.UNIFORM_MEDIUM -> activeUniformController?.start()
      AcousticsExperience.LAYERED_MEDIA -> activeLayeredController?.start()
      AcousticsExperience.LAYERED_TIME_DOMAIN -> activeTimeDomainController?.start()
    }
  }
  val onInspectorPause: () -> Unit = {
    when (activeExperience) {
      AcousticsExperience.UNIFORM_MEDIUM -> activeUniformController?.pause()
      AcousticsExperience.LAYERED_MEDIA -> activeLayeredController?.pause()
      AcousticsExperience.LAYERED_TIME_DOMAIN -> activeTimeDomainController?.pause()
    }
  }
  val onInspectorResume: () -> Unit = {
    when (activeExperience) {
      AcousticsExperience.UNIFORM_MEDIUM -> activeUniformController?.resume()
      AcousticsExperience.LAYERED_MEDIA -> activeLayeredController?.resume()
      AcousticsExperience.LAYERED_TIME_DOMAIN -> activeTimeDomainController?.resume()
    }
  }
  val onInspectorReset: () -> Unit = {
    when (activeExperience) {
      AcousticsExperience.UNIFORM_MEDIUM -> activeUniformController?.reset()
      AcousticsExperience.LAYERED_MEDIA -> activeLayeredController?.reset()
      AcousticsExperience.LAYERED_TIME_DOMAIN -> activeTimeDomainController?.reset()
    }
  }

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("acoustics_screen"),
  ) {
    val isWideLayout = maxWidth >= 720.dp
    val inspectorWidth = (maxWidth * 0.34f).coerceIn(290.dp, 340.dp)

    val openInspector: (AcousticsInspectorTab) -> Unit = { tab ->
      activeInspectorTab = tab
      if (!isWideLayout) {
        showInspectorSheet = true
      }
    }

    Row(modifier = Modifier.fillMaxSize()) {
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight()
          .background(colors.canvasBg),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        AcousticsWorkspaceHeader(
          activeExperience = activeExperience,
          playbackLabel = inspectorSnapshot.playbackLabel,
          statusKind = inspectorSnapshot.statusKind,
          onOpenTheory = { openInspector(AcousticsInspectorTab.THEORY) },
          onOpenInspector = { openInspector(AcousticsInspectorTab.CONTROLS) },
          showInspectorAction = !isWideLayout,
        )

        AcousticsExperienceStrip(
          activeExperience = activeExperience,
          onSelectExperience = { activeExperience = it },
        )

        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
          contentAlignment = Alignment.TopCenter,
        ) {
          when (activeExperience) {
            AcousticsExperience.UNIFORM_MEDIUM -> UniformMediumContent(
              controller = activeUniformController!!,
              onOpenMeasurements = { openInspector(AcousticsInspectorTab.MEASUREMENTS) },
            )
            AcousticsExperience.LAYERED_MEDIA -> LayeredMediaContent(
              controller = activeLayeredController!!,
              onOpenMeasurements = { openInspector(AcousticsInspectorTab.MEASUREMENTS) },
            )
            AcousticsExperience.LAYERED_TIME_DOMAIN ->
              LayeredTimeDomainContent(
                controller = activeTimeDomainController!!,
                probeSession = activeProbeSession!!,
                onOpenMeasurements = { openInspector(AcousticsInspectorTab.MEASUREMENTS) },
              )
          }
        }
      }

      if (isWideLayout) {
        VerticalDivider(
          thickness = LabTokens.shapes.dividerThickness,
          color = colors.divider,
        )
        AcousticsInspectorPanel(
          snapshot = inspectorSnapshot,
          activeTab = activeInspectorTab,
          onSelectTab = { activeInspectorTab = it },
          onSelectExperience = { activeExperience = it },
          onStart = onInspectorStart,
          onPause = onInspectorPause,
          onResume = onInspectorResume,
          onReset = onInspectorReset,
          modifier = Modifier
            .width(inspectorWidth)
            .fillMaxHeight(),
        )
      }
    }

    if (!isWideLayout && showInspectorSheet) {
      AcousticsInspectorSheet(
        snapshot = inspectorSnapshot,
        activeTab = activeInspectorTab,
        onSelectTab = { activeInspectorTab = it },
        onSelectExperience = { activeExperience = it },
        onStart = onInspectorStart,
        onPause = onInspectorPause,
        onResume = onInspectorResume,
        onReset = onInspectorReset,
        onDismiss = { showInspectorSheet = false },
      )
    }
  }
}

@Composable
private fun UniformMediumContent(
  controller: AcousticController,
  onOpenMeasurements: () -> Unit,
) {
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

  val stripReadouts = remember(
    uiState.maxAbsPressurePa,
    uiState.maxAbsVelocityMPerS,
    uiState.characteristicImpedance,
  ) {
    buildUniformInspectorSnapshot(uiState).stripReadouts
  }

  Column(
    modifier = Modifier
      .widthIn(max = 720.dp)
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = LabTokens.spacing.sm, vertical = LabTokens.spacing.xs),
    verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm),
  ) {
    AcousticDuctVisualizationCard(
      controller = controller,
      lengthMeters = uiState.lengthMeters,
      simulationTime = uiState.simulationTime,
      boundaryConditions = uiState.boundaryConditions,
      probeNormalizedPosition = uiState.probe.normalizedPosition,
    )
    AcousticsLiveTelemetryStrip(
      readouts = stripReadouts,
      onOpenMeasurements = onOpenMeasurements,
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
private fun LayeredMediaContent(
  controller: LayeredAcousticController,
  onOpenMeasurements: () -> Unit,
) {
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

  val stripReadouts = remember(
    uiState.maxAbsPressurePa,
    uiState.layers.size,
    uiState.interfaces.size,
    uiState.interfaceAnalysis.energyReflection,
    uiState.interfaceAnalysis.energyTransmission,
  ) {
    buildLayeredInspectorSnapshot(uiState).stripReadouts
  }

  Column(
    modifier = Modifier
      .widthIn(max = 720.dp)
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = LabTokens.spacing.sm, vertical = LabTokens.spacing.xs)
      .testTag("layered_acoustics_content"),
    verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm),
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
    AcousticsLiveTelemetryStrip(
      readouts = stripReadouts,
      onOpenMeasurements = onOpenMeasurements,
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
  onOpenMeasurements: () -> Unit,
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

  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(LabBranchId.ACOUSTICS)
  val stripReadouts = remember(
    uiState.simulationTimeSeconds,
    uiState.stepCount,
    probeUiState.probes.size,
    probeUiState.recorderState,
  ) {
    buildTimeDomainInspectorSnapshot(uiState, probeUiState).stripReadouts
  }

  Column(
    modifier = Modifier
      .widthIn(max = 720.dp)
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = LabTokens.spacing.sm, vertical = LabTokens.spacing.xs)
      .testTag("layered_td_content"),
    verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.sm),
  ) {
    LayeredTimeDomainVisualization(
      uiState = uiState,
      snapshot = currentSnapshot,
      probeMarkers = probeMarkers,
    )

    AcousticsLiveTelemetryStrip(
      readouts = stripReadouts,
      onOpenMeasurements = onOpenMeasurements,
    )

    LayeredTimeDomainPlaybackControlsCard(controller = controller)

    Surface(
      onClick = { editorExpanded = !editorExpanded },
      color = colors.surface,
      shape = LabTokens.shapes.card,
      border = BorderStroke(
        width = LabTokens.shapes.borderWidth,
        color = if (editorExpanded) accent.copy(alpha = 0.65f) else colors.borderSubtle,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = LabTokens.spacing.minTouchTarget)
        .semantics { contentDescription = expandDescription }
        .testTag("layered_td_editor_toggle"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = LabTokens.spacing.sm, vertical = LabTokens.spacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.layered_td_editor_panel_title),
          style = LabTokens.typography.cardTitle,
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          when {
            validationIssues.isNotEmpty() -> {
              LabStatusBadge(
                label = "ISSUES",
                kind = LabStatusKind.ERROR,
                showDot = false,
              )
            }
            isDraftDirty -> {
              LabStatusBadge(
                label = "UNSAVED",
                kind = LabStatusKind.WARNING,
                showDot = false,
              )
            }
          }
          Text(
            text = if (editorExpanded) "Hide" else "Edit",
            style = LabTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
            color = if (editorExpanded) colors.textMuted else accent,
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
      color = colors.surface,
      shape = LabTokens.shapes.card,
      border = BorderStroke(
        width = LabTokens.shapes.borderWidth,
        color = if (probePanelExpanded) accent.copy(alpha = 0.65f) else colors.borderSubtle,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = LabTokens.spacing.minTouchTarget)
        .semantics { contentDescription = probeExpandDescription }
        .testTag("layered_td_probe_panel_toggle"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = LabTokens.spacing.sm, vertical = LabTokens.spacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.layered_td_probe_panel_title),
          style = LabTokens.typography.cardTitle,
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          when {
            processingStatus.workerState == LayeredTimeDomainProbeWorkerState.FAILED -> {
              CollapsedProbeStatusBadge(
                label = "FAILED",
                kind = LabStatusKind.ERROR,
                testTag = "layered_td_probe_panel_status_badge",
              )
            }
            processingStatus.overloaded || processingStatus.workerState == LayeredTimeDomainProbeWorkerState.OVERLOADED -> {
              CollapsedProbeStatusBadge(
                label = "OVERLOADED",
                kind = LabStatusKind.ERROR,
                testTag = "layered_td_probe_panel_status_badge",
              )
            }
            probeUiState.hasUnresolvedProbes -> {
              CollapsedProbeStatusBadge(
                label = "UNRESOLVED",
                kind = LabStatusKind.ERROR,
                testTag = "layered_td_probe_panel_status_badge",
              )
            }
            hasReboundDisabledProbes -> {
              CollapsedProbeStatusBadge(
                label = "REBOUND",
                kind = LabStatusKind.WARNING,
                testTag = "layered_td_probe_panel_status_badge",
              )
            }
            probeUiState.recorderState == AcousticRecorderState.RECORDING -> {
              CollapsedProbeStatusBadge(
                label = "REC",
                kind = LabStatusKind.READY,
                testTag = "layered_td_probe_panel_status_badge",
              )
            }
            probeUiState.recorderState == AcousticRecorderState.PAUSED -> {
              CollapsedProbeStatusBadge(
                label = "PAUSED",
                kind = LabStatusKind.WARNING,
                testTag = "layered_td_probe_panel_status_badge",
              )
            }
          }
          if (probeUiState.probes.isNotEmpty()) {
            Text(
              text = "${probeUiState.probes.size}",
              style = LabTokens.typography.badge,
              color = colors.textSecondary,
            )
          }
          Text(
            text = if (probePanelExpanded) "Hide" else "Open",
            style = LabTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
            color = if (probePanelExpanded) colors.textMuted else accent,
          )
        }
      }
    }

    if (probePanelExpanded) {
      LayeredTimeDomainProbePanel(coordinator = probeCoordinator)
    }
  }
}

/**
 * Compact pill styled with the same [LabTokens] as [LabStatusBadge] (`showDot = false`), placing
 * [testTag] directly on the [Text] node so unmerged semantics queries observe the status label
 * without duplicating text semantics for accessibility services.
 */
@Composable
private fun CollapsedProbeStatusBadge(
  label: String,
  kind: LabStatusKind,
  testTag: String,
) {
  val colors = LabTokens.colors
  val (fg, bg) = when (kind) {
    LabStatusKind.READY -> colors.success to colors.successContainer
    LabStatusKind.PLANNED -> colors.textSecondary to colors.surfaceContainer
    LabStatusKind.ACTIVE -> colors.info to colors.infoContainer
    LabStatusKind.INFO -> colors.info to colors.infoContainer
    LabStatusKind.WARNING -> colors.warning to colors.warningContainer
    LabStatusKind.ERROR -> colors.error to colors.errorContainer
  }
  Text(
    text = label,
    style = LabTokens.typography.badge,
    color = fg,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier
      .background(bg, LabTokens.shapes.badge)
      .border(LabTokens.shapes.borderWidth, fg.copy(alpha = 0.45f), LabTokens.shapes.badge)
      .padding(horizontal = LabTokens.spacing.xs, vertical = LabTokens.spacing.xxs)
      .testTag(testTag),
  )
}

