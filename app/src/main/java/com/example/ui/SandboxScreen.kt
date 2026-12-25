package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabSurface
import com.example.ui.theme.MonoReadoutStyle
import kotlinx.coroutines.isActive

@Composable
fun SandboxScreen(
  viewModel: SandboxViewModel = viewModel(),
  applySystemBarsPadding: Boolean = true,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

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
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(LabCanvasBg)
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
    TopInstrumentBar(
      objectCount = uiState.snapshot.totalObjectCount,
      activePreset = uiState.activePreset,
      onSelectPreset = { viewModel.selectPreset(it) },
      onOpenSettings = { viewModel.setShowSettingsSheet(true) },
    )

    // Large interactive simulation viewport
    Box(
      modifier = Modifier
        .weight(1f)
        .background(LabCanvasBg),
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

      TelemetryHudCard(
        visible = uiState.showHud,
        fps = uiState.fps,
        timeScale = uiState.timeScale,
        snapshot = uiState.snapshot,
        onToggleCollapse = { viewModel.toggleHudVisibility() },
        modifier = Modifier
          .align(Alignment.TopStart)
          .padding(10.dp),
      )

      FloatingCameraControls(
        onZoomIn = { viewModel.zoomBy(1.25) },
        onZoomOut = { viewModel.zoomBy(0.80) },
        onResetCamera = { viewModel.resetCameraToPreset() },
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .padding(10.dp),
      )

      // Subtle active-tool indicator pill
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = LabSurface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, LabBorderSubtle),
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(10.dp),
      ) {
        Text(
          text = "TOOL: ${uiState.activeTool.shortLabel.uppercase()}",
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabCyan,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
        )
      }
    }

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

  if (uiState.showSettingsSheet) {
    SimulationSettingsSheet(
      uiState = uiState,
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
