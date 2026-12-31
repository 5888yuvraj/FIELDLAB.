package com.example.ui.mechanics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.physics.mechanics.LabMetricValue
import com.example.physics.mechanics.SolutionOrigin
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MechanicsControlsPanel(
  mode: MechanicsMode,
  uiState: MechanicsUiState,
  accentColor: Color,
  viewModel: MechanicsWorkspaceViewModel,
  modifier: Modifier = Modifier,
) {
  val spacing = LabTokens.spacing
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(spacing.sm),
  ) {
    when (mode) {
      MechanicsMode.DISTANCE_DISPLACEMENT -> {
        val p = uiState.distanceParams
        PresetStrip(
          presets = listOf(
            MechanicsPreset.UNIDIRECTIONAL,
            MechanicsPreset.OUT_AND_BACK,
            MechanicsPreset.CLOSED_LOOP,
          ),
          accentColor = accentColor,
          onSelect = { viewModel.applyPreset(mode, it) },
        )
        LabSliderRow("Outbound d₁", p.outDistanceM, 0.0..150.0, "m", accentColor, "slider_m1_out") { v ->
          viewModel.updateDistance { it.copy(outDistanceM = v) }
        }
        LabSliderRow("Return d₂", p.returnDistanceM, 0.0..150.0, "m", accentColor, "slider_m1_ret") { v ->
          viewModel.updateDistance { it.copy(returnDistanceM = v) }
        }
        LabSliderRow("Lateral offset", p.lateralOffsetM, -80.0..80.0, "m", accentColor, "slider_m1_lat") { v ->
          viewModel.updateDistance { it.copy(lateralOffsetM = v) }
        }
        LabSliderRow("Duration", p.durationS, 1.0..40.0, "s", accentColor, "slider_m1_dur") { v ->
          viewModel.updateDistance { it.copy(durationS = v) }
        }
      }

      MechanicsMode.SPEED_VELOCITY,
      MechanicsMode.POSITION_TIME_GRAPH,
      MechanicsMode.VELOCITY_TIME_GRAPH,
      MechanicsMode.ACCELERATION_TIME_GRAPH,
      MechanicsMode.EQUATIONS_OF_MOTION,
      -> {
        val p = uiState.linearParams
        LabSliderRow("Initial x₀", p.x0M, -30.0..30.0, "m", accentColor, "slider_lin_x0") { v ->
          viewModel.updateLinear { it.copy(x0M = v) }
        }
        LabSliderRow("Initial v₀", p.v0MPerS, -18.0..18.0, "m/s", accentColor, "slider_lin_v0") { v ->
          viewModel.updateLinear { it.copy(v0MPerS = v) }
        }
        LabSliderRow("Acceleration a", p.accelMPerS2, -8.0..8.0, "m/s²", accentColor, "slider_lin_a") { v ->
          viewModel.updateLinear { it.copy(accelMPerS2 = v) }
        }
        LabSliderRow("Window t_max", p.tMaxS, 4.0..18.0, "s", accentColor, "slider_lin_tmax") { v ->
          viewModel.updateLinear { it.copy(tMaxS = v) }
        }
      }

      MechanicsMode.ACCELERATION -> {
        val p = uiState.linearParams
        LabSliderRow("Initial v₀", p.v0MPerS, -18.0..18.0, "m/s", accentColor, "slider_m3_v0") { v ->
          viewModel.updateLinear { it.copy(v0MPerS = v) }
        }
        LabSliderRow("Initial a₀", p.accelMPerS2, -8.0..8.0, "m/s²", accentColor, "slider_m3_a0") { v ->
          viewModel.updateLinear { it.copy(accelMPerS2 = v) }
        }
        LabSliderRow("Jerk j = da/dt", p.jerkMPerS3, -1.5..1.5, "m/s³", accentColor, "slider_m3_jerk") { v ->
          viewModel.updateLinear { it.copy(jerkMPerS3 = v) }
        }
      }

      MechanicsMode.UNIFORM_MOTION -> {
        val p = uiState.linearParams
        LabSliderRow("Initial x₀", p.x0M, -30.0..30.0, "m", accentColor, "slider_m4_x0") { v ->
          viewModel.updateLinear { it.copy(x0M = v) }
        }
        LabSliderRow("Constant v", p.v0MPerS, -18.0..18.0, "m/s", accentColor, "slider_m4_v") { v ->
          viewModel.updateLinear { it.copy(v0MPerS = v) }
        }
        LabSliderRow("Window t_max", p.tMaxS, 4.0..18.0, "s", accentColor, "slider_m4_tmax") { v ->
          viewModel.updateLinear { it.copy(tMaxS = v) }
        }
      }

      MechanicsMode.NON_UNIFORM_MOTION -> {
        val p = uiState.linearParams
        LabSliderRow("Drift v₀", p.v0MPerS, -10.0..10.0, "m/s", accentColor, "slider_m5_v0") { v ->
          viewModel.updateLinear { it.copy(v0MPerS = v) }
        }
        LabSliderRow("Amplitude A", p.waveAmpM, 0.0..25.0, "m", accentColor, "slider_m5_amp") { v ->
          viewModel.updateLinear { it.copy(waveAmpM = v) }
        }
        LabSliderRow("Frequency f", p.waveFreqHz, 0.05..0.6, "Hz", accentColor, "slider_m5_freq") { v ->
          viewModel.updateLinear { it.copy(waveFreqHz = v) }
        }
      }

      MechanicsMode.MOTION_1D -> {
        val p = uiState.freeFallParams
        LabSliderRow("Initial Height y₀", p.x0M, 0.0..60.0, "m", accentColor, "slider_m11_y0") { v ->
          viewModel.updateFreeFall { it.copy(x0M = v) }
        }
        LabSliderRow("Launch v₀y", p.v0MPerS, -20.0..30.0, "m/s", accentColor, "slider_m11_v0") { v ->
          viewModel.updateFreeFall { it.copy(v0MPerS = v) }
        }
        LabSliderRow("Window t_max", p.tMaxS, 2.0..10.0, "s", accentColor, "slider_m11_tmax") { v ->
          viewModel.updateFreeFall { it.copy(tMaxS = v) }
        }
      }

      MechanicsMode.RELATIVE_MOTION -> {
        val p = uiState.relativeParams
        PresetStrip(
          presets = listOf(
            MechanicsPreset.ZERO_DRIFT,
            MechanicsPreset.STRAIGHT_AIM,
            MechanicsPreset.DOWNSTREAM,
          ),
          accentColor = accentColor,
          onSelect = { viewModel.applyPreset(mode, it) },
        )
        LabSliderRow("Swimmer |v_A/F|", p.bodySpeedMPerS, 1.0..14.0, "m/s", accentColor, "slider_m10_va") { v ->
          viewModel.updateRelative { it.copy(bodySpeedMPerS = v) }
        }
        LabSliderRow("Heading θ", p.bodyAngleDeg, 0.0..180.0, "deg", accentColor, "slider_m10_angle") { v ->
          viewModel.updateRelative { it.copy(bodyAngleDeg = v) }
        }
        LabSliderRow("Current |v_F/G|", p.frameSpeedMPerS, 0.0..10.0, "m/s", accentColor, "slider_m10_vf") { v ->
          viewModel.updateRelative { it.copy(frameSpeedMPerS = v) }
        }
        LabSliderRow("River Width", p.riverWidthM, 20.0..120.0, "m", accentColor, "slider_m10_width") { v ->
          viewModel.updateRelative { it.copy(riverWidthM = v) }
        }
      }

      MechanicsMode.MOTION_2D -> {
        val p = uiState.multiDParams
        LabSliderRow("v₀x", p.v0XMPerS, -16.0..16.0, "m/s", accentColor, "slider_m12_vx") { v ->
          viewModel.updateMultiD { it.copy(v0XMPerS = v) }
        }
        LabSliderRow("v₀y", p.v0YMPerS, -16.0..16.0, "m/s", accentColor, "slider_m12_vy") { v ->
          viewModel.updateMultiD { it.copy(v0YMPerS = v) }
        }
        LabSliderRow("a_x", p.aXMPerS2, -6.0..6.0, "m/s²", accentColor, "slider_m12_ax") { v ->
          viewModel.updateMultiD { it.copy(aXMPerS2 = v) }
        }
        LabSliderRow("a_y", p.aYMPerS2, -6.0..6.0, "m/s²", accentColor, "slider_m12_ay") { v ->
          viewModel.updateMultiD { it.copy(aYMPerS2 = v) }
        }
      }

      MechanicsMode.MOTION_3D -> {
        val p = uiState.multiDParams
        LabSliderRow("Helix Radius R", p.helixRadiusM, 1.5..10.0, "m", accentColor, "slider_m13_r") { v ->
          viewModel.updateMultiD { it.copy(helixRadiusM = v) }
        }
        LabSliderRow("Angular ω", p.helixOmegaRadPerS, 0.3..3.2, "rad/s", accentColor, "slider_m13_w") { v ->
          viewModel.updateMultiD { it.copy(helixOmegaRadPerS = v) }
        }
        LabSliderRow("Axial Speed v_z", p.helixVzMPerS, -5.0..5.0, "m/s", accentColor, "slider_m13_vz") { v ->
          viewModel.updateMultiD { it.copy(helixVzMPerS = v) }
        }
      }

      MechanicsMode.PROJECTILE_MOTION,
      MechanicsMode.OBLIQUE_PROJECTILE,
      -> {
        val p = uiState.projectileParams
        PresetStrip(
          presets = buildList {
            add(MechanicsPreset.EARTH_G)
            add(MechanicsPreset.MOON_G)
            add(MechanicsPreset.MARS_G)
            if (mode == MechanicsMode.OBLIQUE_PROJECTILE) add(MechanicsPreset.ANGLE_45)
          },
          accentColor = accentColor,
          onSelect = { viewModel.applyPreset(mode, it) },
        )
        LabSliderRow("Launch Speed v₀", p.launchSpeedMPerS, 5.0..50.0, "m/s", accentColor, "slider_proj_v0") { v ->
          viewModel.updateProjectile(false) { it.copy(launchSpeedMPerS = v) }
        }
        LabSliderRow("Launch Angle θ", p.launchAngleDeg, 5.0..85.0, "deg", accentColor, "slider_proj_angle") { v ->
          viewModel.updateProjectile(false) { it.copy(launchAngleDeg = v) }
        }
        LabSliderRow("Height y₀", p.launchHeightM, 0.0..45.0, "m", accentColor, "slider_proj_y0") { v ->
          viewModel.updateProjectile(false) { it.copy(launchHeightM = v) }
        }
        if (mode == MechanicsMode.PROJECTILE_MOTION) {
          LabToggleRow("Compare quadratic drag", p.compareDrag, "toggle_proj_drag") { checked ->
            viewModel.updateProjectile(false) { it.copy(compareDrag = checked) }
          }
          if (p.compareDrag) {
            LabSliderRow("Drag coeff k", p.quadraticDragCoeffKgPerM, 0.0..0.15, "kg/m", accentColor, "slider_proj_k") { v ->
              viewModel.updateProjectile(false) { it.copy(quadraticDragCoeffKgPerM = v) }
            }
          }
        } else {
          LabToggleRow("Show complementary (90°−θ)", p.compareComplementary, "toggle_proj_comp") { checked ->
            viewModel.updateProjectile(false) { it.copy(compareComplementary = checked) }
          }
        }
      }

      MechanicsMode.HORIZONTAL_PROJECTILE -> {
        val p = uiState.horizontalProjectileParams
        PresetStrip(
          presets = listOf(MechanicsPreset.EARTH_G, MechanicsPreset.MOON_G, MechanicsPreset.MARS_G),
          accentColor = accentColor,
          onSelect = { viewModel.applyPreset(mode, it) },
        )
        LabSliderRow("Horizontal v₀", p.launchSpeedMPerS, 2.0..45.0, "m/s", accentColor, "slider_m15_v0") { v ->
          viewModel.updateProjectile(true) { it.copy(launchSpeedMPerS = v) }
        }
        LabSliderRow("Cliff Height h", p.launchHeightM, 2.0..90.0, "m", accentColor, "slider_m15_h") { v ->
          viewModel.updateProjectile(true) { it.copy(launchHeightM = v) }
        }
      }

      MechanicsMode.CIRCULAR_MOTION,
      MechanicsMode.UNIFORM_CIRCULAR_MOTION,
      MechanicsMode.NON_UNIFORM_CIRCULAR_MOTION,
      -> {
        val p = uiState.circularParams
        LabSliderRow("Radius r", p.radiusM, 1.0..10.0, "m", accentColor, "slider_circ_r") { v ->
          viewModel.updateCircular { it.copy(radiusM = v) }
        }
        LabSliderRow("Initial ω₀", p.omega0RadPerS, -3.5..3.5, "rad/s", accentColor, "slider_circ_w0") { v ->
          viewModel.updateCircular { it.copy(omega0RadPerS = v) }
        }
        if (mode != MechanicsMode.UNIFORM_CIRCULAR_MOTION) {
          LabSliderRow("Angular α", p.alphaRadPerS2, -1.8..1.8, "rad/s²", accentColor, "slider_circ_alpha") { v ->
            viewModel.updateCircular { it.copy(alphaRadPerS2 = v) }
          }
        }
      }

      MechanicsMode.POLAR_COORDINATES -> {
        val p = uiState.polarParams
        LabSliderRow("Initial r₀", p.r0M, 0.0..6.0, "m", accentColor, "slider_m20_r0") { v ->
          viewModel.updatePolar { it.copy(r0M = v) }
        }
        LabSliderRow("Radial ṙ", p.rDotMPerS, -2.0..2.5, "m/s", accentColor, "slider_m20_rdot") { v ->
          viewModel.updatePolar { it.copy(rDotMPerS = v) }
        }
        LabSliderRow("Angular θ̇", p.thetaDotRadPerS, -2.5..2.5, "rad/s", accentColor, "slider_m20_thdot") { v ->
          viewModel.updatePolar { it.copy(thetaDotRadPerS = v) }
        }
        LabSliderRow("Angular θ̈", p.thetaDDotRadPerS2, -1.2..1.2, "rad/s²", accentColor, "slider_m20_thddot") { v ->
          viewModel.updatePolar { it.copy(thetaDDotRadPerS2 = v) }
        }
      }

      else -> if (mode.isWorkEnergyMode) {
        WorkEnergyControlsPanel(
          mode = mode,
          uiState = uiState,
          accentColor = accentColor,
          viewModel = viewModel,
        )
      } else if (mode.isAdvancedMechanicsMode) {
        RotationalControlsPanel(
          mode = mode,
          uiState = uiState,
          accentColor = accentColor,
          viewModel = viewModel,
        )
      } else if (mode.isExtendedMechanicsMode) {
        ExtendedMechanicsControlsPanel(
          mode = mode,
          uiState = uiState,
          accentColor = accentColor,
          viewModel = viewModel,
        )
      } else {
        DynamicsControlsPanel(
          mode = mode,
          uiState = uiState,
          accentColor = accentColor,
          viewModel = viewModel,
        )
      }
    }

    OutlinedButton(
      onClick = { viewModel.resetMode(mode) },
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = LabTokens.spacing.minTouchTarget)
        .testTag("mechanics_reset_button"),
    ) {
      Text(stringResource(R.string.mech_reset_defaults))
    }
  }
}

@Composable
fun MechanicsMeasurementsPanel(
  metrics: List<LabMetricValue>,
  accentColor: Color,
  modifier: Modifier = Modifier,
) {
  val spacing = LabTokens.spacing
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(spacing.xs),
  ) {
    metrics.chunked(2).forEach { pair ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      ) {
        pair.forEach { metric ->
          LabMetricTile(
            label = metric.label,
            value = formatMetric(metric.value, metric.precision),
            unit = metric.unit.ifEmpty { null },
            accentColor = if (metric.isHighlight) accentColor else LabTokens.colors.textPrimary,
            modifier = Modifier.weight(1f),
          )
        }
        if (pair.size == 1) {
          androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
        }
      }
    }
  }
}

@Composable
fun MechanicsTheoryPanel(
  mode: MechanicsMode,
  snapshot: MechanicsDisplaySnapshot,
  accentColor: Color,
  modifier: Modifier = Modifier,
) {
  val spacing = LabTokens.spacing
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(spacing.sm),
  ) {
    LabEquationCard(
      label = "${mode.curriculumId} · ${mode.engineName}",
      formula = mode.formula,
      explanation = snapshot.interpretation.ifBlank { stringResource(mode.summaryRes) },
      assumptions = mode.assumptions,
      accentColor = accentColor,
      testTag = "mechanics_equation_card",
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      LabStatusBadge(
        label = when (snapshot.origin) {
          SolutionOrigin.EXACT_ANALYTICAL -> stringResource(R.string.mech_origin_exact)
          SolutionOrigin.NUMERICAL_APPROXIMATION -> stringResource(R.string.mech_origin_numerical)
        },
        kind = LabStatusKind.INFO,
        accentOverride = accentColor,
      )
      LabStatusBadge(
        label = snapshot.regimeLabel,
        kind = LabStatusKind.ACTIVE,
        accentOverride = accentColor,
      )
    }

    if (!snapshot.edgeNote.isNullOrBlank()) {
      LabSurface(
        tone = LabSurfaceTone.CONTAINER,
        borderColor = LabTokens.colors.warning.copy(alpha = 0.45f),
        contentPadding = PaddingValues(spacing.sm),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = snapshot.edgeNote,
          style = LabTokens.typography.bodySecondary,
          color = LabTokens.colors.warning,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetStrip(
  presets: List<MechanicsPreset>,
  accentColor: Color,
  onSelect: (MechanicsPreset) -> Unit,
) {
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    modifier = Modifier.fillMaxWidth(),
  ) {
    presets.forEach { preset ->
      LabPresetChip(
        label = preset.label,
        selected = false,
        onClick = { onSelect(preset) },
        accentColor = accentColor,
        testTag = "mechanics_preset_${preset.name.lowercase()}",
      )
    }
  }
}

@Composable
internal fun LabSliderRow(
  label: String,
  value: Double,
  range: ClosedFloatingPointRange<Double>,
  unit: String,
  accentColor: Color,
  testTag: String,
  onChange: (Double) -> Unit,
) {
  val colors = LabTokens.colors
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = LabTokens.typography.label,
        color = colors.textSecondary,
      )
      Text(
        text = "${String.format(Locale.US, "%.2f", value)} $unit",
        style = LabTokens.typography.telemetryValue,
        color = accentColor,
      )
    }
    Slider(
      value = value.toFloat().coerceIn(range.start.toFloat(), range.endInclusive.toFloat()),
      onValueChange = { onChange(it.toDouble()) },
      valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
      colors = SliderDefaults.colors(
        thumbColor = accentColor,
        activeTrackColor = accentColor,
        inactiveTrackColor = colors.surfaceContainer,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = LabTokens.spacing.minTouchTarget)
        .testTag(testTag),
    )
  }
}

@Composable
private fun LabToggleRow(
  label: String,
  checked: Boolean,
  testTag: String,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = LabTokens.spacing.minTouchTarget),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = LabTokens.typography.label,
      color = LabTokens.colors.textPrimary,
      modifier = Modifier.weight(1f),
    )
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}

private fun formatMetric(value: Double, precision: Int): String {
  if (!value.isFinite()) return "—"
  return String.format(Locale.US, "%.${precision}f", value)
}
