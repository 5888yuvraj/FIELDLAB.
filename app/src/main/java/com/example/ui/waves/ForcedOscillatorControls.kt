package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.ForcedOscillatorSnapshot
import com.example.physics.waves.SteadyStateResponse
import com.example.ui.theme.LabAmber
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.round

/**
 * Displays the current forced-oscillation operating status: unbounded undamped resonance,
 * zero-force free motion, undamped bounded (persistent transient), or damped forced motion.
 */
@Composable
fun ForcedStatusBannerCard(
  snapshot: ForcedOscillatorSnapshot,
  dampingCoefficient: Double,
  forceAmplitudeN: Double,
  modifier: Modifier = Modifier,
) {
  val isUnbounded = snapshot.steadyStateResponse is SteadyStateResponse.UnboundedResonance
  val isZeroForce = forceAmplitudeN == 0.0
  val isUndampedBounded = !isUnbounded && !isZeroForce && dampingCoefficient == 0.0

  val accent: Color
  val title: String
  val description: String
  when {
    isUnbounded -> {
      accent = LabDanger
      title = stringResource(R.string.forced_status_unbounded_title)
      description = stringResource(R.string.forced_status_unbounded_desc)
    }
    isZeroForce -> {
      accent = LabCyan
      title = stringResource(R.string.forced_status_zero_force_title)
      description = stringResource(R.string.forced_status_zero_force_desc)
    }
    isUndampedBounded -> {
      accent = LabAmber
      title = stringResource(R.string.forced_status_undamped_title)
      description = stringResource(R.string.forced_status_undamped_desc)
    }
    else -> {
      accent = regimeAccentColor(snapshot.regime)
      title = "${snapshot.regime.label} Forced Response"
      description = stringResource(R.string.forced_status_damped_desc)
    }
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = accent.copy(alpha = 0.09f),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.50f)),
    modifier = modifier
      .fillMaxWidth()
      .testTag(if (isUnbounded) "forced_resonance_banner" else "forced_status_banner"),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(7.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = Modifier
              .size(8.dp)
              .clip(CircleShape)
              .background(accent),
          )
          Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = accent,
            modifier = Modifier.testTag("forced_status_title"),
          )
        }
        Text(
          text = if (snapshot.dampingRatio.isFinite()) {
            String.format(Locale.US, "ζ = %.3f", snapshot.dampingRatio)
          } else {
            "ζ = —"
          },
          style = MonoReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
          color = accent,
        )
      }
      Text(
        text = description,
        style = MaterialTheme.typography.bodySmall,
        color = LabTextSecondary,
      )
    }
  }
}

/**
 * Displays complete SI telemetry from [ForcedOscillatorEngine], strictly distinguishing
 * actual numerical response, driving work, dissipation, energy balance residual, and
 * theoretical steady-state/transient response (never rendering `Infinity` or `NaN`).
 */
@Composable
fun ForcedMeasurementsCard(
  snapshot: ForcedOscillatorSnapshot,
  forceAmplitudeN: Double,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("forced_measurements_card"),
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
        Text(
          text = stringResource(R.string.forced_section_measurements),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = "RK4 • SI UNITS",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabTextMuted,
        )
      }

      // Kinematics
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ForcedMetricCell("TIME (t)", formatForcedSi(snapshot.timeSeconds, 2, "s"), LabTextPrimary, Modifier.weight(1f))
        ForcedMetricCell(
          "DISP (x)",
          formatForcedSi(snapshot.displacement, 3, "m"),
          LabCyan,
          Modifier.weight(1f),
          testTag = "forced_actual_disp_value",
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ForcedMetricCell("VEL (v)", formatForcedSi(snapshot.velocity, 3, "m/s"), LabEmerald, Modifier.weight(1f))
        ForcedMetricCell("ACCEL (a)", formatForcedSi(snapshot.acceleration, 3, "m/s²"), LabAmber, Modifier.weight(1f))
      }

      // Driving force
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ForcedMetricCell(
          "DRIVE F(t)",
          formatForcedSignedSi(snapshot.drivingForce, 3, "N"),
          LabCoral,
          Modifier.weight(1f),
          testTag = "forced_instant_force_value",
        )
        ForcedMetricCell("FORCE AMP (F₀)", formatForcedSi(forceAmplitudeN, 2, "N"), LabCoral, Modifier.weight(1f))
      }

      // Energy accounting
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ForcedMetricCell("KE (½mv²)", formatForcedSi(snapshot.mechanicalEnergy.kineticEnergy, 3, "J"), LabEmerald, Modifier.weight(1f))
        ForcedMetricCell("PE (½kx²)", formatForcedSi(snapshot.mechanicalEnergy.potentialEnergy, 3, "J"), LabCyan, Modifier.weight(1f))
        ForcedMetricCell("MECH (E)", formatForcedSi(snapshot.mechanicalEnergy.totalEnergy, 3, "J"), LabTextPrimary, Modifier.weight(1f))
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ForcedMetricCell("WORK (W)", formatForcedSignedSi(snapshot.drivingWork, 3, "J"), LabCoral, Modifier.weight(1f))
        ForcedMetricCell("DISSIPATED", formatForcedSi(snapshot.dissipatedEnergy, 3, "J"), LabAmber, Modifier.weight(1f))
        ForcedMetricCell("RESIDUAL", formatForcedResidual(snapshot.energyBalanceError), LabTextSecondary, Modifier.weight(1f))
      }

      // Frequencies and damping ratio
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ForcedMetricCell("ω₀", formatForcedSi(snapshot.omega0, 2, "rad/s"), LabTextSecondary, Modifier.weight(1f))
        ForcedMetricCell("ω (DRIVE)", formatForcedSi(snapshot.drivingAngularFrequency, 2, "rad/s"), LabCoral, Modifier.weight(1f))
        ForcedMetricCell(
          "RATIO (ζ)",
          if (snapshot.dampingRatio.isFinite()) String.format(Locale.US, "%.3f", snapshot.dampingRatio) else "—",
          regimeAccentColor(snapshot.regime),
          Modifier.weight(1f),
        )
      }

      // Steady-state & transient decomposition
      when (val resp = snapshot.steadyStateResponse) {
        is SteadyStateResponse.Bounded -> {
          val ss = snapshot.steadyState
          val tr = snapshot.transientState
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ForcedMetricCell(
              "SS AMP (A)",
              formatForcedSi(resp.amplitude, 3, "m"),
              LabViolet,
              Modifier.weight(1f),
              testTag = "forced_ss_amp_value",
            )
            ForcedMetricCell(
              "PHASE LAG (δ)",
              formatForcedSi(resp.phaseLagRadians, 3, "rad"),
              LabViolet,
              Modifier.weight(1f),
              testTag = "forced_ss_phase_value",
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ForcedMetricCell(
              "SS DISP (x_ss)",
              if (ss != null) formatForcedSignedSi(ss.displacement, 3, "m") else "—",
              LabViolet,
              Modifier.weight(1f),
              testTag = "forced_ss_disp_value",
            )
            ForcedMetricCell(
              "TRANSIENT (x_tr)",
              if (tr != null) formatForcedSignedSi(tr.displacement, 3, "m") else "—",
              LabAmberSoft,
              Modifier.weight(1f),
              testTag = "forced_transient_disp_value",
            )
          }
        }

        is SteadyStateResponse.UnboundedResonance -> {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = LabDanger.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.55f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("forced_ss_status_value"),
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Text(
                text = stringResource(R.string.forced_ss_unbounded_label),
                style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = LabDanger,
              )
              Text(
                text = resp.reason,
                style = MaterialTheme.typography.bodySmall,
                color = LabTextSecondary,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ForcedMetricCell(
  label: String,
  value: String,
  valueColor: Color,
  modifier: Modifier = Modifier,
  testTag: String? = null,
) {
  Surface(
    shape = RoundedCornerShape(9.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.7f)),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MonoReadoutStyle.copy(fontSize = 9.sp),
        color = LabTextMuted,
        maxLines = 1,
      )
      Text(
        text = value,
        style = MonoReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
        color = valueColor,
        maxLines = 1,
        modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier,
      )
    }
  }
}

/** Validated parameter sliders for Stage 6D [com.example.physics.waves.ForcedOscillatorParameters]. */
@Composable
fun ForcedParameterControlsCard(
  uiState: ForcedOscillatorUiState,
  onMassChange: (Double) -> Unit,
  onSpringChange: (Double) -> Unit,
  onDampingChange: (Double) -> Unit,
  onForceAmplitudeChange: (Double) -> Unit,
  onDrivingFrequencyChange: (Double) -> Unit,
  onDrivingPhaseChange: (Double) -> Unit,
  onInitialDisplacementChange: (Double) -> Unit,
  onInitialVelocityChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("forced_parameters_card"),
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
        Text(
          text = stringResource(R.string.forced_section_parameters),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = LabSurfaceContainer,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          Text(
            text = "RK4",
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabCyan,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
          )
        }
      }

      if (uiState.errorMessage != null) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = LabDanger.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.6f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("forced_error_banner"),
        ) {
          Text(
            text = uiState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      ForcedParameterSlider(
        label = stringResource(R.string.shm_param_mass),
        valueText = String.format(Locale.US, "%.2f kg", uiState.massKg),
        value = uiState.massKg.toFloat(),
        range = ForcedControlRanges.MIN_MASS_KG.toFloat()..ForcedControlRanges.MAX_MASS_KG.toFloat(),
        onValueChange = { onMassChange(roundForcedTo(it.toDouble(), 0.1)) },
        testTag = "forced_mass_slider",
      )

      ForcedParameterSlider(
        label = stringResource(R.string.shm_param_spring),
        valueText = String.format(Locale.US, "%.1f N/m", uiState.springConstantNPerM),
        value = uiState.springConstantNPerM.toFloat(),
        range = ForcedControlRanges.MIN_SPRING_N_PER_M.toFloat()..ForcedControlRanges.MAX_SPRING_N_PER_M.toFloat(),
        onValueChange = { onSpringChange(roundForcedTo(it.toDouble(), 1.0)) },
        testTag = "forced_spring_slider",
      )

      ForcedParameterSlider(
        label = stringResource(R.string.damped_param_b),
        valueText = String.format(Locale.US, "%.1f N·s/m", uiState.dampingCoefficient),
        value = uiState.dampingCoefficient.toFloat(),
        range = ForcedControlRanges.MIN_DAMPING_N_S_PER_M.toFloat()..ForcedControlRanges.MAX_DAMPING_N_S_PER_M.toFloat(),
        onValueChange = { onDampingChange(roundForcedTo(it.toDouble(), 0.5)) },
        accentColor = LabAmber,
        testTag = "forced_b_slider",
      )

      ForcedParameterSlider(
        label = stringResource(R.string.forced_param_f0),
        valueText = String.format(Locale.US, "%.1f N", uiState.forceAmplitudeN),
        value = uiState.forceAmplitudeN.toFloat(),
        range = ForcedControlRanges.MIN_FORCE_AMPLITUDE_N.toFloat()..ForcedControlRanges.MAX_FORCE_AMPLITUDE_N.toFloat(),
        onValueChange = { onForceAmplitudeChange(roundForcedTo(it.toDouble(), 0.5)) },
        accentColor = LabCoral,
        testTag = "forced_f0_slider",
      )

      ForcedParameterSlider(
        label = stringResource(R.string.forced_param_omega),
        valueText = String.format(Locale.US, "%.2f rad/s", uiState.drivingAngularFrequencyRadS),
        value = uiState.drivingAngularFrequencyRadS.toFloat(),
        range = ForcedControlRanges.MIN_DRIVE_OMEGA_RAD_S.toFloat()..ForcedControlRanges.MAX_DRIVE_OMEGA_RAD_S.toFloat(),
        onValueChange = { onDrivingFrequencyChange(roundForcedTo(it.toDouble(), 0.25)) },
        accentColor = LabCoral,
        testTag = "forced_omega_slider",
      )

      ForcedParameterSlider(
        label = stringResource(R.string.forced_param_phi),
        valueText = String.format(Locale.US, "%+.2f rad", uiState.drivingPhaseRad),
        value = uiState.drivingPhaseRad.toFloat(),
        range = ForcedControlRanges.MIN_DRIVE_PHASE_RAD.toFloat()..ForcedControlRanges.MAX_DRIVE_PHASE_RAD.toFloat(),
        onValueChange = {
          val snapped = roundForcedTo(it.toDouble(), PI / 12.0)
          onDrivingPhaseChange(snapped.coerceIn(-PI, PI))
        },
        accentColor = LabCoral,
        testTag = "forced_phi_slider",
      )

      ForcedParameterSlider(
        label = stringResource(R.string.shm_param_x0),
        valueText = String.format(Locale.US, "%+.2f m", uiState.initialDisplacementM),
        value = uiState.initialDisplacementM.toFloat(),
        range = ForcedControlRanges.MIN_DISPLACEMENT_M.toFloat()..ForcedControlRanges.MAX_DISPLACEMENT_M.toFloat(),
        onValueChange = { onInitialDisplacementChange(roundForcedTo(it.toDouble(), 0.05)) },
        testTag = "forced_x0_slider",
      )

      ForcedParameterSlider(
        label = stringResource(R.string.shm_param_v0),
        valueText = String.format(Locale.US, "%+.2f m/s", uiState.initialVelocityMPerS),
        value = uiState.initialVelocityMPerS.toFloat(),
        range = ForcedControlRanges.MIN_VELOCITY_M_PER_S.toFloat()..ForcedControlRanges.MAX_VELOCITY_M_PER_S.toFloat(),
        onValueChange = { onInitialVelocityChange(roundForcedTo(it.toDouble(), 0.1)) },
        testTag = "forced_v0_slider",
      )
    }
  }
}

@Composable
private fun ForcedParameterSlider(
  label: String,
  valueText: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  accentColor: Color = LabCyan,
  testTag: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
        text = valueText,
        style = MonoReadoutStyle.copy(fontSize = 12.sp),
        color = accentColor,
      )
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onValueChange,
      valueRange = range,
      colors = SliderDefaults.colors(
        thumbColor = accentColor,
        activeTrackColor = accentColor,
        inactiveTrackColor = LabSurfaceContainer,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .semantics { contentDescription = "$label, $valueText" }
        .testTag(testTag),
    )
  }
}

private fun formatForcedSi(value: Double, decimals: Int, unit: String): String {
  if (!value.isFinite()) return "—"
  return String.format(Locale.US, "%.${decimals}f %s", value, unit)
}

private fun formatForcedSignedSi(value: Double, decimals: Int, unit: String): String {
  if (!value.isFinite()) return "—"
  return String.format(Locale.US, "%+.${decimals}f %s", value, unit)
}

private fun formatForcedResidual(value: Double): String {
  if (!value.isFinite()) return "—"
  return if (abs(value) < 1e-3 && value != 0.0) {
    String.format(Locale.US, "%+.1e J", value)
  } else {
    String.format(Locale.US, "%+.4f J", value)
  }
}

private fun roundForcedTo(value: Double, step: Double): Double =
  round(value / step) * step
