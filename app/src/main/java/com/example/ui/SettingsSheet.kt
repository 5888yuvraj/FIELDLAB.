package com.example.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import com.example.physics.IntegratorType
import com.example.ui.designsystem.LabTokens

/**
 * Compact-screen modal bottom sheet host for the shared [ElectromagnetismInspectorPanel].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimulationSettingsSheet(
  uiState: SandboxUiState,
  activeTab: ElectromagnetismInspectorTab = ElectromagnetismInspectorTab.CONTROLS,
  onSelectTab: (ElectromagnetismInspectorTab) -> Unit = {},
  onDismiss: () -> Unit,
  onSelectIntegrator: (IntegratorType) -> Unit,
  onToggleEFieldGrid: (Boolean) -> Unit,
  onToggleVelocityVectors: (Boolean) -> Unit,
  onToggleForceVectors: (Boolean) -> Unit,
  onEGridSpacingChange: (Float) -> Unit,
  onTrailLengthChange: (Int) -> Unit,
  onSofteningChange: (Double) -> Unit,
  onLaunchSignChange: (Boolean) -> Unit,
  onBZonePolarityChange: (Boolean) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = LabTokens.colors.surface,
    contentColor = LabTokens.colors.textPrimary,
  ) {
    ElectromagnetismInspectorPanel(
      uiState = uiState,
      activeTab = activeTab,
      onSelectTab = onSelectTab,
      onSelectIntegrator = onSelectIntegrator,
      onToggleEFieldGrid = onToggleEFieldGrid,
      onToggleVelocityVectors = onToggleVelocityVectors,
      onToggleForceVectors = onToggleForceVectors,
      onEGridSpacingChange = onEGridSpacingChange,
      onTrailLengthChange = onTrailLengthChange,
      onSofteningChange = onSofteningChange,
      onLaunchSignChange = onLaunchSignChange,
      onBZonePolarityChange = onBZonePolarityChange,
      onClose = onDismiss,
    )
  }
}
