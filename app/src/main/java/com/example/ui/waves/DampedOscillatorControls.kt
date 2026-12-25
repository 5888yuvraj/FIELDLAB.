package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import com.example.physics.waves.DampedOscillatorSnapshot
import com.example.physics.waves.DampingRegime
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.round

/** Displays the engine-classified [DampingRegime], damping ratio `ζ`, and plain-language explanation. */
@Composable
fun DampedRegimeCard(
  regime: DampingRegime,
  dampingRatio: Double,
  modifier: Modifier = Modifier,
) {
  val accent = regimeAccentColor(regime)
  val explanation = when (regime) {
    DampingRegime.UNDERDAMPED -> stringResource(R.string.damped_regime_desc_underdamped)
    DampingRegime.CRITICALLY_DAMPED -> stringResource(R.string.damped_regime_desc_critical)
    DampingRegime.OVERDAMPED -> stringResource(R.string.damped_regime_desc_overdamped)
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = accent.copy(alpha = 0.09f),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.50f)),
    modifier = modifier
      .fillMaxWidth()
      .testTag("damped_regime_card"),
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
            text = regime.label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = accent,
            modifier = Modifier.testTag("damped_regime_label"),
          )
        }
        Text(
          text = String.format(Locale.US, "ζ = %.3f", dampingRatio),
          style = MonoReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
          color = accent,
        )
      }
      Text(
        text = explanation,
        style = MaterialTheme.typography.bodySmall,
        color = LabTextSecondary,
      )
    }
  }
}

/**
 * Displays complete SI telemetry from [DampedOscillatorEngine], including energy dissipation
 * balance and regime-aware damped frequency/period (never showing a finite period when `ζ >= 1`).
 */
@Composable
fun DampedMeasurementsCard(
  snapshot: DampedOscillatorSnapshot,
  dampedPeriodSeconds: Double?,
  modifier: Modifier = Modifier,
) {
  val accent = regimeAccentColor(snapshot.regime)

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("damped_measurements_card"),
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
          text = stringResource(R.string.damped_section_measurements),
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
        DampedMetricCell("TIME (t)", formatDampedSi(snapshot.timeSeconds, 2, "s"), LabTextPrimary, Modifier.weight(1f))
        DampedMetricCell("DISP (x)", formatDampedSi(snapshot.displacement, 3, "m"), accent, Modifier.weight(1f))
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        DampedMetricCell("VEL (v)", formatDampedSi(snapshot.velocity, 3, "m/s"), LabEmerald, Modifier.weight(1f))
        DampedMetricCell("ACCEL (a)", formatDampedSi(snapshot.acceleration, 3, "m/s²"), LabAmber, Modifier.weight(1f))
      }

      // Energy breakdown (mechanical + dissipated = total accounted)
      val accounted = snapshot.totalAccountedEnergy
      val ke = snapshot.mechanicalEnergy.kineticEnergy
      val pe = snapshot.mechanicalEnergy.potentialEnergy
      val mechTotal = snapshot.mechanicalEnergy.totalEnergy
      val diss = snapshot.dissipatedEnergy
      val barTotal = if (accounted > 1e-12) accounted else 1.0
      val keFrac = (ke / barTotal).toFloat().coerceIn(0f, 1f)
      val peFrac = (pe / barTotal).toFloat().coerceIn(0f, 1f)
      val dissFrac = (diss / barTotal).toFloat().coerceIn(0f, 1f)

      Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          DampedMetricCell("KE (½mv²)", formatDampedSi(ke, 3, "J"), LabEmerald, Modifier.weight(1f))
          DampedMetricCell("PE (½kx²)", formatDampedSi(pe, 3, "J"), LabCyan, Modifier.weight(1f))
          DampedMetricCell("MECH (E)", formatDampedSi(mechTotal, 3, "J"), LabTextPrimary, Modifier.weight(1f))
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          DampedMetricCell("DISSIPATED", formatDampedSi(diss, 3, "J"), LabAmber, Modifier.weight(1f))
          DampedMetricCell("ACCOUNTED", formatDampedSi(accounted, 3, "J"), LabTextSecondary, Modifier.weight(1f))
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(LabSurfaceContainer),
        ) {
          if (keFrac > 0.001f) {
            Box(modifier = Modifier.weight(keFrac).height(6.dp).background(LabEmerald))
          }
          if (peFrac > 0.001f) {
            Box(modifier = Modifier.weight(peFrac).height(6.dp).background(LabCyan))
          }
          if (dissFrac > 0.001f) {
            Box(modifier = Modifier.weight(dissFrac).height(6.dp).background(LabAmber))
          }
        }
      }

      // Natural frequency, damping ratio, and regime
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        DampedMetricCell("ω₀", formatDampedSi(snapshot.omega0, 2, "rad/s"), LabTextSecondary, Modifier.weight(1f))
        DampedMetricCell("f₀", formatDampedSi(snapshot.frequencyHz, 2, "Hz"), LabTextSecondary, Modifier.weight(1f))
        DampedMetricCell("RATIO (ζ)", String.format(Locale.US, "%.3f", snapshot.dampingRatio), accent, Modifier.weight(1f))
      }

      // Damped angular frequency and period (strictly underdamped only)
      val omegaDText = if (snapshot.regime == DampingRegime.UNDERDAMPED && snapshot.dampedAngularFrequency > 0.0) {
        formatDampedSi(snapshot.dampedAngularFrequency, 2, "rad/s")
      } else {
        "—"
      }
      val periodDText = if (snapshot.regime == DampingRegime.UNDERDAMPED && dampedPeriodSeconds != null && dampedPeriodSeconds.isFinite()) {
        formatDampedSi(dampedPeriodSeconds, 2, "s")
      } else {
        "—"
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        DampedMetricCell("REGIME", snapshot.regime.label, accent, Modifier.weight(1.2f))
        DampedMetricCell(
          "ω_d",
          omegaDText,
          if (omegaDText != "—") LabTextPrimary else LabTextMuted,
          Modifier.weight(1f),
          testTag = "damped_omega_d_value",
        )
        DampedMetricCell(
          "PERIOD (T_d)",
          periodDText,
          if (periodDText != "—") LabTextPrimary else LabTextMuted,
          Modifier.weight(1f),
          testTag = "damped_period_value",
        )
      }
    }
  }
}

@Composable
private fun DampedMetricCell(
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

/** Validated sliders for Stage 6C [com.example.physics.waves.DampedOscillatorParameters]. */
@Composable
fun DampedParameterControlsCard(
  uiState: DampedOscillatorUiState,
  onMassChange: (Double) -> Unit,
  onSpringChange: (Double) -> Unit,
  onDampingChange: (Double) -> Unit,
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
      .testTag("damped_parameters_card"),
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
          text = stringResource(R.string.damped_section_parameters),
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
            .testTag("damped_error_banner"),
        ) {
          Text(
            text = uiState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      DampedParameterSlider(
        label = stringResource(R.string.shm_param_mass),
        valueText = String.format(Locale.US, "%.2f kg", uiState.massKg),
        value = uiState.massKg.toFloat(),
        range = DampedControlRanges.MIN_MASS_KG.toFloat()..DampedControlRanges.MAX_MASS_KG.toFloat(),
        onValueChange = { onMassChange(roundDampedTo(it.toDouble(), 0.1)) },
        testTag = "damped_mass_slider",
      )

      DampedParameterSlider(
        label = stringResource(R.string.shm_param_spring),
        valueText = String.format(Locale.US, "%.1f N/m", uiState.springConstantNPerM),
        value = uiState.springConstantNPerM.toFloat(),
        range = DampedControlRanges.MIN_SPRING_N_PER_M.toFloat()..DampedControlRanges.MAX_SPRING_N_PER_M.toFloat(),
        onValueChange = { onSpringChange(roundDampedTo(it.toDouble(), 1.0)) },
        testTag = "damped_spring_slider",
      )

      DampedParameterSlider(
        label = stringResource(R.string.damped_param_b),
        valueText = String.format(Locale.US, "%.1f N·s/m", uiState.dampingCoefficient),
        value = uiState.dampingCoefficient.toFloat(),
        range = DampedControlRanges.MIN_DAMPING_N_S_PER_M.toFloat()..DampedControlRanges.MAX_DAMPING_N_S_PER_M.toFloat(),
        onValueChange = { onDampingChange(roundDampedTo(it.toDouble(), 0.5)) },
        accentColor = LabAmber,
        testTag = "damped_b_slider",
      )

      DampedParameterSlider(
        label = stringResource(R.string.shm_param_x0),
        valueText = String.format(Locale.US, "%+.2f m", uiState.initialDisplacementM),
        value = uiState.initialDisplacementM.toFloat(),
        range = DampedControlRanges.MIN_DISPLACEMENT_M.toFloat()..DampedControlRanges.MAX_DISPLACEMENT_M.toFloat(),
        onValueChange = { onInitialDisplacementChange(roundDampedTo(it.toDouble(), 0.05)) },
        testTag = "damped_x0_slider",
      )

      DampedParameterSlider(
        label = stringResource(R.string.shm_param_v0),
        valueText = String.format(Locale.US, "%+.2f m/s", uiState.initialVelocityMPerS),
        value = uiState.initialVelocityMPerS.toFloat(),
        range = DampedControlRanges.MIN_VELOCITY_M_PER_S.toFloat()..DampedControlRanges.MAX_VELOCITY_M_PER_S.toFloat(),
        onValueChange = { onInitialVelocityChange(roundDampedTo(it.toDouble(), 0.1)) },
        testTag = "damped_v0_slider",
      )
    }
  }
}

@Composable
private fun DampedParameterSlider(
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

private fun formatDampedSi(value: Double, decimals: Int, unit: String): String {
  if (!value.isFinite()) return "—"
  return String.format(Locale.US, "%.${decimals}f %s", value, unit)
}

private fun roundDampedTo(value: Double, step: Double): Double =
  round(value / step) * step
