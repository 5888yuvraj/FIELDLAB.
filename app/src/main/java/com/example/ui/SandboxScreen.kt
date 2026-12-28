package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.physics.PresetId
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabTokens
import kotlinx.coroutines.isActive

@Composable
fun SandboxScreen(
  viewModel: SandboxViewModel = viewModel(),
  applySystemBarsPadding: Boolean = true,
  initialPreset: PresetId? = null,
  launchKey: String? = null,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  var activeInspectorTab by rememberSaveable {
    mutableStateOf(ElectromagnetismInspectorTab.CONTROLS)
  }
  var appliedLaunchKey by rememberSaveable { mutableStateOf<String?>(null) }

  LaunchedEffect(launchKey, initialPreset) {
    if (initialPreset != null && launchKey != null && launchKey != appliedLaunchKey) {
      appliedLaunchKey = launchKey
      viewModel.selectPreset(initialPreset)
    }
  }

  // Single deterministic animation loop tied to display vsync without recomposing HUD per frame.
  LaunchedEffect(viewModel) {
    while (isActive) {
      withFrameNanos { frameTimeNanos ->
        viewModel.onAnimationFrame(frameTimeNanos)
      }
    }
  }

  // Prevent particle teleportation after app backgrounding, screen lock, or module switch.
  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        viewModel.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      viewModel.onVisibilityLost()
      // Transient modal inspector sheet must not remain stale on Activity-scoped SandboxViewModel.
      viewModel.setShowSettingsSheet(false)
    }
  }

  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val emAccent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .then(
        if (applySystemBarsPadding) {
          Modifier
            .statusBarsPadding()
            .navigationBarsPadding()
        } else {
          Modifier
        },
      )
      .testTag("electromagnetism_screen"),
  ) {
    val isWideLayout = maxWidth >= 720.dp
    val inspectorWidth = (maxWidth * 0.36f).coerceIn(300.dp, 360.dp)

    val openInspector: (ElectromagnetismInspectorTab) -> Unit = { tab ->
      activeInspectorTab = tab
      if (!isWideLayout) {
        viewModel.setShowSettingsSheet(true)
      }
    }

    Row(modifier = Modifier.fillMaxSize()) {
      // Primary simulation workspace
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight()
          .background(colors.canvasBg),
      ) {
        SandboxWorkspaceHeader(
          activePreset = uiState.activePreset,
          onSelectPreset = { viewModel.selectPreset(it) },
          onOpenTheory = { openInspector(ElectromagnetismInspectorTab.THEORY) },
          onOpenInspector = { openInspector(ElectromagnetismInspectorTab.CONTROLS) },
          showInspectorAction = !isWideLayout,
        )

        // Dominant interactive simulation viewport
        Box(
          modifier = Modifier
            .weight(1f)
            .background(colors.canvasBg),
        ) {
          SandboxCanvas(
            viewModel = viewModel,
            activeTool = uiState.activeTool,
            showEFieldGrid = uiState.showEFieldGrid,
            showVelocityVectors = uiState.showVelocityVectors,
            showForceVectors = uiState.showForceVectors,
            eGridSpacingPx = uiState.eGridSpacingPx,
            launchPositiveCharge = uiState.launchPositiveCharge,
            bZonePositiveOut = uiState.bZonePositiveOut,
            eZoneStrength = uiState.eZoneStrength,
            bZoneStrength = uiState.bZoneStrength,
            pointChargeMagnitude = uiState.pointChargeMagnitude,
            contentDesc = stringResource(R.string.cd_sandbox_canvas),
          )

          // Minimal non-occluding top status indicators
          Row(
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            LabStatusBadge(
              label = "${stringResource(R.string.em_badge_tool_prefix)}: ${uiState.activeTool.shortLabel.uppercase()}",
              kind = LabStatusKind.INFO,
              accentOverride = emAccent,
              showDot = false,
              testTag = "em_active_tool_badge",
            )
            LabStatusBadge(
              label = "${uiState.snapshot.totalObjectCount} ${stringResource(R.string.em_badge_objects_suffix)}",
              kind = LabStatusKind.PLANNED,
              showDot = false,
              testTag = "object_count_badge",
            )
          }

          FloatingCameraControls(
            onZoomIn = { viewModel.zoomBy(1.25) },
            onZoomOut = { viewModel.zoomBy(0.80) },
            onResetCamera = { viewModel.resetCameraToPreset() },
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(spacing.xs),
          )
        }

        LiveTelemetryStrip(
          fps = uiState.fps,
          timeScale = uiState.timeScale,
          snapshot = uiState.snapshot,
          onClick = { openInspector(ElectromagnetismInspectorTab.MEASUREMENTS) },
        )

        InteractionToolStrip(
          activeTool = uiState.activeTool,
          onSelectTool = { viewModel.selectTool(it) },
        )

        BottomSimulationControlBar(
          isRunning = uiState.isRunning,
          timeScale = uiState.timeScale,
          onTogglePlayPause = { viewModel.togglePlayPause() },
          onStepFrame = { viewModel.singleStep() },
          onTimeScaleChange = { viewModel.setTimeScale(it) },
          onClearTrails = { viewModel.clearTrails() },
          onResetPreset = { viewModel.resetPreset() },
        )
      }

      // Docked supporting inspector pane on wide/landscape windows
      if (isWideLayout) {
        VerticalDivider(
          thickness = LabTokens.shapes.dividerThickness,
          color = colors.divider,
        )
        ElectromagnetismInspectorPanel(
          uiState = uiState,
          activeTab = activeInspectorTab,
          onSelectTab = { activeInspectorTab = it },
          onSelectIntegrator = { viewModel.setIntegrator(it) },
          onToggleEFieldGrid = { viewModel.setShowEFieldGrid(it) },
          onToggleVelocityVectors = { viewModel.setShowVelocityVectors(it) },
          onToggleForceVectors = { viewModel.setShowForceVectors(it) },
          onEGridSpacingChange = { viewModel.setEGridSpacingPx(it) },
          onTrailLengthChange = { viewModel.setTrailLength(it) },
          onSofteningChange = { viewModel.setSofteningEpsilon(it) },
          onLaunchSignChange = { viewModel.setLaunchPositiveCharge(it) },
          onBZonePolarityChange = { viewModel.setBZonePositiveOut(it) },
          modifier = Modifier
            .width(inspectorWidth)
            .fillMaxHeight(),
        )
      }
    }

    // Modal inspector bottom sheet on compact portrait windows
    if (!isWideLayout && uiState.showSettingsSheet) {
      SimulationSettingsSheet(
        uiState = uiState,
        activeTab = activeInspectorTab,
        onSelectTab = { activeInspectorTab = it },
        onDismiss = { viewModel.setShowSettingsSheet(false) },
        onSelectIntegrator = { viewModel.setIntegrator(it) },
        onToggleEFieldGrid = { viewModel.setShowEFieldGrid(it) },
        onToggleVelocityVectors = { viewModel.setShowVelocityVectors(it) },
        onToggleForceVectors = { viewModel.setShowForceVectors(it) },
        onEGridSpacingChange = { viewModel.setEGridSpacingPx(it) },
        onTrailLengthChange = { viewModel.setTrailLength(it) },
        onSofteningChange = { viewModel.setSofteningEpsilon(it) },
        onLaunchSignChange = { viewModel.setLaunchPositiveCharge(it) },
        onBZonePolarityChange = { viewModel.setBZonePositiveOut(it) },
      )
    }
  }
}
