package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.WaveEquationBoundary
import com.example.physics.waves.WaveEquationProfile
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/** Live telemetry card displaying wave speed, Δx, Δt, Courant number r, and discrete energy. */
@Composable
fun WaveEquationTelemetryCard(
  uiState: WaveEquationUiState,
  modifier: Modifier = Modifier,
) {
  val energy = uiState.snapshot.energy
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w23_telemetry_card"),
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
          text = stringResource(R.string.pendulum_section_measurements),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = String.format(Locale.US, "t = %.2f s (n=%d)", uiState.snapshot.timeSeconds, uiState.snapshot.stepCount),
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W23MetricTile("c", String.format(Locale.US, "%.2f m/s", uiState.waveSpeedMPerS), LabAmberSoft, Modifier.weight(1f))
        W23MetricTile("Δx", String.format(Locale.US, "%.3f m", uiState.dxM), LabTextPrimary, Modifier.weight(1f))
        W23MetricTile("Δt", String.format(Locale.US, "%.4f s", uiState.timeStepSeconds), LabCyan, Modifier.weight(1f))
        W23MetricTile(
          "r = cΔt/Δx",
          String.format(Locale.US, "%.2f", uiState.courantNumber),
          if (uiState.isCflStable) LabEmerald else LabDanger,
          Modifier.weight(1f),
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W23MetricTile("E_K", String.format(Locale.US, "%.2f", energy.kineticEnergy), LabCyan, Modifier.weight(1f))
        W23MetricTile("E_P", String.format(Locale.US, "%.2f", energy.potentialEnergy), LabViolet, Modifier.weight(1f))
        W23MetricTile("E_tot", String.format(Locale.US, "%.2f", energy.totalEnergy), LabEmerald, Modifier.weight(1f))
        W23MetricTile("Drift", String.format(Locale.US, "%+.1f%%", energy.relativeDrift * 100.0), LabTextSecondary, Modifier.weight(1f))
      }

      uiState.statusMessage?.let { msg ->
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabDanger.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.65f)),
          modifier = Modifier.fillMaxWidth().testTag("w23_status_banner"),
        ) {
          Text(
            text = msg,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
          )
        }
      }
    }
  }
}

/** Interactive controls: presets, profile/BC selectors, overlays, speed, grid, CFL factor, playback speed. */
@Composable
fun WaveEquationControlsCard(
  uiState: WaveEquationUiState,
  onSelectPreset: (WaveEquationPreset) -> Unit,
  onSelectProfile: (WaveEquationProfile) -> Unit,
  onSelectBoundary: (WaveEquationBoundary) -> Unit,
  onToggleAnalytical: () -> Unit,
  onToggleGrid: () -> Unit,
  onToggleInitial: () -> Unit,
  onWaveSpeedChange: (Double) -> Unit,
  onGridSegmentsChange: (Int) -> Unit,
  onCflFactorChange: (Double) -> Unit,
  onPlaybackSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WaveEquationControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w23_parameters_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      Text(
        text = stringResource(R.string.pendulum_section_parameters),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.SemiBold,
      )

      // 5 required presets across 2 compact rows
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W23PresetChip(stringResource(R.string.w23_preset_gaussian), WaveEquationPreset.TRAVELING_GAUSSIAN.testTag, { onSelectPreset(WaveEquationPreset.TRAVELING_GAUSSIAN) }, Modifier.weight(1f))
        W23PresetChip(stringResource(R.string.w23_preset_sine), WaveEquationPreset.SINUSOIDAL_TRAVELING.testTag, { onSelectPreset(WaveEquationPreset.SINUSOIDAL_TRAVELING) }, Modifier.weight(1f))
        W23PresetChip(stringResource(R.string.w23_preset_standing), WaveEquationPreset.STANDING_WAVE.testTag, { onSelectPreset(WaveEquationPreset.STANDING_WAVE) }, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W23PresetChip(stringResource(R.string.w23_preset_fixed_end), WaveEquationPreset.FIXED_END_STRING.testTag, { onSelectPreset(WaveEquationPreset.FIXED_END_STRING) }, Modifier.weight(1f))
        W23PresetChip(stringResource(R.string.w23_preset_periodic), WaveEquationPreset.PERIODIC_WAVE.testTag, { onSelectPreset(WaveEquationPreset.PERIODIC_WAVE) }, Modifier.weight(1f))
      }

      // Boundary condition selector
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W23ChoiceChip(
          label = stringResource(R.string.w23_bc_fixed),
          selected = uiState.boundary == WaveEquationBoundary.FIXED,
          accent = LabCoral,
          testTag = "w23_bc_fixed",
          onClick = { onSelectBoundary(WaveEquationBoundary.FIXED) },
          modifier = Modifier.weight(1f),
        )
        W23ChoiceChip(
          label = stringResource(R.string.w23_bc_periodic),
          selected = uiState.boundary == WaveEquationBoundary.PERIODIC,
          accent = LabAmberSoft,
          testTag = "w23_bc_periodic",
          onClick = { onSelectBoundary(WaveEquationBoundary.PERIODIC) },
          modifier = Modifier.weight(1f),
        )
      }

      // Overlay toggles
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W23ChoiceChip(stringResource(R.string.w23_toggle_exact), uiState.showAnalyticalOverlay, LabEmerald, "w23_toggle_exact", onToggleAnalytical, Modifier.weight(1f))
        W23ChoiceChip(stringResource(R.string.w23_toggle_grid), uiState.showGridPoints, LabCyan, "w23_toggle_grid", onToggleGrid, Modifier.weight(1f))
        W23ChoiceChip(stringResource(R.string.w23_toggle_initial), uiState.showInitialProfile, LabTextSecondary, "w23_toggle_initial", onToggleInitial, Modifier.weight(1f))
      }

      // Quick profile selector row
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
          WaveEquationProfile.GAUSSIAN_TRAVELING to "Pulse",
          WaveEquationProfile.SINUSOIDAL_TRAVELING to "Sine",
          WaveEquationProfile.STANDING_WAVE to "Stand",
        ).forEach { (prof, label) ->
          W23ChoiceChip(label, uiState.profile == prof, LabViolet, "w23_prof_${prof.name.lowercase()}", { onSelectProfile(prof) }, Modifier.weight(1f))
        }
      }

      W23Slider("Wave speed c (m/s)", uiState.waveSpeedMPerS, r.MIN_WAVE_SPEED_M_PER_S, r.MAX_WAVE_SPEED_M_PER_S, 0.1, LabAmberSoft, "w23_slider_speed", onWaveSpeedChange)
      W23Slider(
        "Spatial segments N (Δx = L/N)",
        uiState.gridSegments.toDouble(),
        r.MIN_GRID_SEGMENTS.toDouble(),
        r.MAX_GRID_SEGMENTS.toDouble(),
        4.0,
        LabCyan,
        "w23_slider_grid",
        { onGridSegmentsChange(WaveEquationController.snapGridSegments(it.toFloat())) },
      )
      W23Slider(
        "CFL factor r = cΔt/Δx (stable ≤ 1.00)",
        uiState.courantNumber.coerceIn(r.MIN_CFL_FACTOR, r.MAX_CFL_FACTOR),
        r.MIN_CFL_FACTOR,
        r.MAX_CFL_FACTOR,
        0.05,
        if (uiState.isCflStable) LabEmerald else LabDanger,
        "w23_slider_cfl",
        onCflFactorChange,
      )

      // Playback speed selector
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.w20_label_speed),
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary,
        )
        listOf(0.5 to "0.5×", 1.0 to "1×", 2.0 to "2×").forEach { (speed, label) ->
          W23ChoiceChip(label, abs(uiState.playbackSpeed - speed) < 0.05, LabCyan, "w23_play_$label", { onPlaybackSpeedChange(speed) }, Modifier.weight(1f))
        }
      }
    }
  }
}

/** Concise expandable learning section explaining the 1D wave PDE, FD discretization, CFL, BC, and error. */
@Composable
fun WaveEquationEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w23_equations_card"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val actionDesc = if (expanded) {
        stringResource(R.string.cd_w23_equations_collapse)
      } else {
        stringResource(R.string.cd_w23_equations_expand)
      }
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = actionDesc }
          .testTag("w23_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w23_section_equations),
            style = MaterialTheme.typography.titleSmall,
            color = LabTextPrimary,
            fontWeight = FontWeight.SemiBold,
          )
          Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = LabTextSecondary,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      if (expanded) {
        Column(
          modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          W23EquationRow(stringResource(R.string.w23_eq_pde_label), "∂²u/∂t² = c² ∂²u/∂x²\nu(x, t) = F(x − ct) + G(x + ct)")
          W23EquationRow(stringResource(R.string.w23_eq_fd_label), "u_i^{n+1} = 2u_i^n − u_i^{n−1} + r²(u_{i+1}^n − 2u_i^n + u_{i−1}^n)\nr = c·Δt / Δx   (stability requires r ≤ 1)")
          Text(
            text = stringResource(R.string.w23_concepts_body),
            style = MaterialTheme.typography.bodySmall,
            color = LabTextSecondary,
            lineHeight = 18.sp,
          )
        }
      }
    }
  }
}

@Composable
private fun W23ChoiceChip(
  label: String,
  selected: Boolean,
  accent: Color,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) accent.copy(alpha = 0.16f) else LabSurfaceContainer,
    border = BorderStroke(1.dp, if (selected) accent else LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(modifier = Modifier.padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
        color = if (selected) accent else LabTextSecondary,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W23PresetChip(label: String, testTag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = LabTextPrimary,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W23MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(text = value, style = MonoReadoutStyle.copy(fontSize = 10.5.sp), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W23Slider(
  label: String,
  value: Double,
  minValue: Double,
  maxValue: Double,
  step: Double,
  accent: Color,
  testTag: String,
  onChange: (Double) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
      Text(
        text = if (step >= 1.0) String.format(Locale.US, "%.0f", value) else String.format(Locale.US, "%.2f", value),
        style = MonoReadoutStyle.copy(fontSize = 11.sp),
        color = accent,
      )
    }
    Slider(
      value = value.toFloat().coerceIn(minValue.toFloat(), maxValue.toFloat()),
      onValueChange = { raw ->
        val snapped = (round(raw.toDouble() / step) * step).coerceIn(minValue, maxValue)
        onChange(snapped)
      },
      valueRange = minValue.toFloat()..maxValue.toFloat(),
      colors = SliderDefaults.colors(
        thumbColor = accent,
        activeTrackColor = accent,
        inactiveTrackColor = LabSurfaceElevated,
      ),
      modifier = Modifier.fillMaxWidth().testTag(testTag),
    )
  }
}

@Composable
private fun W23EquationRow(label: String, formula: String) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(text = formula, style = MonoReadoutStyle.copy(fontSize = 11.sp, lineHeight = 16.sp), color = LabTextPrimary)
    }
  }
}
