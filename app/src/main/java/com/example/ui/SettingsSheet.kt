package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.physics.IntegratorType
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabCyanContainer
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimulationSettingsSheet(
  uiState: SandboxUiState,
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
    containerColor = LabSurface,
    contentColor = LabTextPrimary,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = "Physics & Display Settings",
        style = MaterialTheme.typography.titleLarge,
        color = LabTextPrimary,
      )

      // Integrator selection
      Text(
        text = "NUMERICAL INTEGRATOR (dt = 1/240 s)",
        style = MonoReadoutStyle.copy(fontSize = 10.sp),
        color = LabTextMuted,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        IntegratorOptionChip(
          title = "Boris Pusher",
          subtitle = "EM Default",
          selected = uiState.integrator == IntegratorType.BORIS,
          onClick = { onSelectIntegrator(IntegratorType.BORIS) },
          modifier = Modifier.weight(1f).testTag("integrator_boris_button"),
        )
        IntegratorOptionChip(
          title = "RK4",
          subtitle = "4-Stage",
          selected = uiState.integrator == IntegratorType.RK4,
          onClick = { onSelectIntegrator(IntegratorType.RK4) },
          modifier = Modifier.weight(1f).testTag("integrator_rk4_button"),
        )
      }

      HorizontalDivider(color = LabBorderSubtle)

      // Overlays
      Text(
        text = "CANVAS OVERLAYS",
        style = MonoReadoutStyle.copy(fontSize = 10.sp),
        color = LabTextMuted,
      )
      ToggleRow(
        label = "Electric field vector grid",
        checked = uiState.showEFieldGrid,
        onCheckedChange = onToggleEFieldGrid,
        testTag = "toggle_e_grid_switch",
      )
      ToggleRow(
        label = "Velocity vectors (green)",
        checked = uiState.showVelocityVectors,
        onCheckedChange = onToggleVelocityVectors,
        testTag = "toggle_velocity_switch",
      )
      ToggleRow(
        label = "Net Lorentz force vectors (amber)",
        checked = uiState.showForceVectors,
        onCheckedChange = onToggleForceVectors,
        testTag = "toggle_force_switch",
      )

      LabeledSlider(
        label = "Vector Grid Spacing",
        readout = "${uiState.eGridSpacingPx.toInt()} dp",
        value = uiState.eGridSpacingPx,
        range = 30f..88f,
        onValueChange = onEGridSpacingChange,
      )

      LabeledSlider(
        label = "Trail Length",
        readout = "${uiState.trailLength} pts",
        value = uiState.trailLength.toFloat(),
        range = 60f..1200f,
        onValueChange = { onTrailLengthChange(it.toInt()) },
      )

      LabeledSlider(
        label = "Coulomb Softening (ε)",
        readout = Formatters.formatDistance(uiState.softeningEpsilon),
        value = uiState.softeningEpsilon.toFloat(),
        range = 0.02f..0.20f,
        onValueChange = { onSofteningChange(it.toDouble()) },
      )

      HorizontalDivider(color = LabBorderSubtle)

      Text(
        text = "PLACEMENT DEFAULTS",
        style = MonoReadoutStyle.copy(fontSize = 10.sp),
        color = LabTextMuted,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        IntegratorOptionChip(
          title = "Launch +q",
          subtitle = "+1.0 µC",
          selected = uiState.launchPositiveCharge,
          onClick = { onLaunchSignChange(true) },
          modifier = Modifier.weight(1f),
        )
        IntegratorOptionChip(
          title = "Launch −q",
          subtitle = "−1.0 µC",
          selected = !uiState.launchPositiveCharge,
          onClick = { onLaunchSignChange(false) },
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        IntegratorOptionChip(
          title = "B-Zone ⊙ Out",
          subtitle = "+Bz (+z)",
          selected = uiState.bZonePositiveOut,
          onClick = { onBZonePolarityChange(true) },
          modifier = Modifier.weight(1f),
        )
        IntegratorOptionChip(
          title = "B-Zone × In",
          subtitle = "−Bz (−z)",
          selected = !uiState.bZonePositiveOut,
          onClick = { onBZonePolarityChange(false) },
          modifier = Modifier.weight(1f),
        )
      }

      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Stage 1 · 100% offline SI physics engine (m, kg, C, V/m, T, J). Magnetic substeps enforce ω·Δt ≤ 0.1 rad.",
        style = MaterialTheme.typography.bodySmall,
        color = LabTextMuted,
      )
    }
  }
}

@Composable
private fun IntegratorOptionChip(
  title: String,
  subtitle: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) LabCyanContainer else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = modifier.heightIn(min = 52.dp),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.Center,
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = if (selected) LabCyan else LabTextPrimary,
      )
      Text(
        text = subtitle,
        style = MonoReadoutStyle.copy(fontSize = 10.sp),
        color = LabTextSecondary,
      )
    }
  }
}

@Composable
private fun ToggleRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = LabTextPrimary,
    )
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = LabSurface,
        checkedTrackColor = LabCyan,
        uncheckedTrackColor = LabSurfaceContainer,
      ),
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun LabeledSlider(
  label: String,
  readout: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = LabTextSecondary,
      )
      Text(
        text = readout,
        style = MonoReadoutStyle.copy(fontSize = 11.sp),
        color = LabCyan,
      )
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = range,
      colors = SliderDefaults.colors(
        thumbColor = LabCyan,
        activeTrackColor = LabCyan,
        inactiveTrackColor = LabSurfaceContainer,
      ),
    )
  }
}
