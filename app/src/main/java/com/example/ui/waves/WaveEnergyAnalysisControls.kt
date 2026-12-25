package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableLongState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.wavepropagation.WavePowerDirection
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabCyanContainer
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs

/**
 * Expandable `Energy, Power & Intensity` panel integrated across all three String Waves views.
 *
 * Displays global energy, spatial energy density (`J/m`), signed mechanical link power (`W`),
 * bounded trapezoidal time-averaged power, cumulative transported energy (`J`), controls, and
 * physically accurate 1D string intensity terminology.
 */
@Composable
fun WaveEnergyAnalysisPanelCard(
  tracker: WaveEnergyAnalysisTracker,
  uiState: WaveEnergyAnalysisUiState,
  canvasTick: MutableLongState,
  tagPrefix: String,
  onToggleExpanded: () -> Unit,
  onProbeFractionChange: (Double) -> Unit,
  onWindowSecondsChange: (Double) -> Unit,
  onResetPowerMeasurement: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val expandCd = if (uiState.isExpanded) {
    stringResource(R.string.cd_energy_collapse)
  } else {
    stringResource(R.string.cd_energy_expand)
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, if (uiState.isExpanded) LabCyan.copy(alpha = 0.55f) else LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("${tagPrefix}_energy_panel"),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        onClick = onToggleExpanded,
        shape = RoundedCornerShape(10.dp),
        color = if (uiState.isExpanded) LabCyanContainer else LabSurfaceElevated,
        border = BorderStroke(1.dp, if (uiState.isExpanded) LabCyan else LabBorderSubtle),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = expandCd }
          .testTag("${tagPrefix}_energy_toggle"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.energy_panel_title),
            style = MaterialTheme.typography.titleSmall,
            color = if (uiState.isExpanded) LabCyan else LabTextPrimary,
          )
          Text(
            text = if (uiState.isExpanded) "Hide ▲" else "Show ▼",
            style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = if (uiState.isExpanded) LabCyan else LabTextSecondary,
          )
        }
      }

      if (uiState.isExpanded) {
        if (uiState.errorMessage != null) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = LabDanger.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = uiState.errorMessage,
              style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp),
              color = LabDanger,
              modifier = Modifier.padding(8.dp),
            )
          }
        }

        // Controls: probe position, observation window, and reset power measurement
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = LabSurfaceElevated.copy(alpha = 0.55f),
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = stringResource(R.string.energy_probe_position_label),
                  style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                  color = LabTextSecondary,
                )
                Text(
                  text = String.format(
                    Locale.US,
                    "%.3f m (link %d)",
                    uiState.summary.probe.positionMeters,
                    uiState.summary.probe.linkIndex,
                  ),
                  style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                  color = LabAmber,
                  modifier = Modifier.testTag("${tagPrefix}_energy_probe_position"),
                )
              }
              Slider(
                value = uiState.probeFraction.toFloat().coerceIn(0f, 1f),
                onValueChange = { onProbeFractionChange(it.toDouble()) },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                  thumbColor = LabAmber,
                  activeTrackColor = LabAmber,
                  inactiveTrackColor = LabBorderSubtle,
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 48.dp)
                  .testTag("${tagPrefix}_energy_probe_slider"),
              )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = stringResource(R.string.energy_window_label),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                color = LabTextSecondary,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                for (w in WaveEnergyAnalysisConfig.WINDOW_PRESETS_SECONDS) {
                  val selected = abs(uiState.observationWindowSeconds - w) < 1e-6
                  Surface(
                    onClick = { onWindowSecondsChange(w) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) LabCyanContainer else LabSurface,
                    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
                    modifier = Modifier
                      .weight(1f)
                      .heightIn(min = 48.dp)
                      .testTag("${tagPrefix}_energy_window_${(w * 100).toInt()}"),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Text(
                        text = String.format(Locale.US, "%.2fs", w),
                        style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                        color = if (selected) LabCyan else LabTextSecondary,
                      )
                    }
                  }
                }
              }
            }

            Surface(
              onClick = onResetPowerMeasurement,
              shape = RoundedCornerShape(10.dp),
              color = LabSurface,
              border = BorderStroke(1.dp, LabAmber.copy(alpha = 0.65f)),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("${tagPrefix}_energy_reset_power"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text(
                  text = stringResource(R.string.energy_action_reset_power),
                  style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp),
                  color = LabAmber,
                )
              }
            }
          }
        }

        // Charts: A. Spatial energy density, B. Power flow, C. Distribution
        WaveEnergyDensityChartCard(
          tracker = tracker,
          uiState = uiState,
          canvasTick = canvasTick,
          tagPrefix = tagPrefix,
        )
        WavePowerFlowChartCard(
          tracker = tracker,
          uiState = uiState,
          canvasTick = canvasTick,
          tagPrefix = tagPrefix,
        )
        WaveEnergyDistributionCard(
          uiState = uiState,
          tagPrefix = tagPrefix,
        )

        // Measurements: Global, Spatial, and Power Transport
        WaveEnergyMeasurementsCard(
          uiState = uiState,
          tagPrefix = tagPrefix,
        )

        // Physically accurate terminology explanation for 1D strings
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = LabSurfaceElevated.copy(alpha = 0.45f),
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text = stringResource(R.string.energy_intensity_title),
              style = MaterialTheme.typography.titleSmall.copy(fontSize = 10.sp),
              color = LabCyan,
            )
            Text(
              text = stringResource(R.string.energy_intensity_explanation),
              style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp, lineHeight = 13.sp),
              color = LabTextMuted,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun WaveEnergyMeasurementsCard(
  uiState: WaveEnergyAnalysisUiState,
  tagPrefix: String,
) {
  val s = uiState.summary
  val t = uiState.transport
  val interval = uiState.intervalEnergy
  val dirColor = when (t.direction) {
    WavePowerDirection.LEFT_TO_RIGHT -> LabCyan
    WavePowerDirection.RIGHT_TO_LEFT -> LabCoral
    WavePowerDirection.NEGLIGIBLE -> LabTextSecondary
  }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = LabSurfaceElevated.copy(alpha = 0.55f),
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("${tagPrefix}_energy_measurements"),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = "Global Mechanical Energy",
        style = MaterialTheme.typography.titleSmall.copy(fontSize = 10.sp),
        color = LabTextPrimary,
      )
      EnergyReadoutRow("Kinetic energy (E_K)", String.format(Locale.US, "%.5f J", s.energy.kineticEnergy), LabCyan, "${tagPrefix}_energy_ke")
      EnergyReadoutRow("Potential energy (E_P)", String.format(Locale.US, "%.5f J", s.energy.potentialEnergy), LabEmerald, "${tagPrefix}_energy_pe")
      EnergyReadoutRow("Total energy (E)", String.format(Locale.US, "%.5f J", s.energy.totalEnergy), LabViolet, "${tagPrefix}_energy_total")
      if (s.initialTotalEnergyJoules != null) {
        EnergyReadoutRow("Initial energy (E₀)", String.format(Locale.US, "%.5f J", s.initialTotalEnergyJoules), LabTextSecondary)
      }
      if (s.relativeEnergyDeviation != null) {
        EnergyReadoutRow(
          "Relative deviation",
          String.format(Locale.US, "%+.4f%%", s.relativeEnergyDeviation * 100.0),
          LabAmber,
        )
      }
      EnergyReadoutRow("Kinetic / Potential", String.format(Locale.US, "%.1f%% / %.1f%%", s.kineticPercent, s.potentialPercent), LabTextPrimary)

      Text(
        text = "Spatial Energy Density",
        style = MaterialTheme.typography.titleSmall.copy(fontSize = 10.sp),
        color = LabTextPrimary,
        modifier = Modifier.padding(top = 4.dp),
      )
      EnergyReadoutRow("Max local density", String.format(Locale.US, "%.4f J/m", s.maxEnergyDensityJPerM), LabViolet)
      EnergyReadoutRow("Max density position", String.format(Locale.US, "%.3f m", s.maxEnergyDensityPositionMeters), LabTextSecondary)
      EnergyReadoutRow(
        String.format(Locale.US, "Interval [%.2f–%.2f m]", interval.startMeters, interval.endMeters),
        String.format(Locale.US, "%.5f J", interval.totalEnergyJoules),
        LabEmerald,
      )

      Text(
        text = "Power Transport at Probe",
        style = MaterialTheme.typography.titleSmall.copy(fontSize = 10.sp),
        color = LabTextPrimary,
        modifier = Modifier.padding(top = 4.dp),
      )
      EnergyReadoutRow("Probe position", String.format(Locale.US, "%.3f m", t.probePositionMeters), LabAmber)
      EnergyReadoutRow(
        "Instantaneous power",
        String.format(Locale.US, "%+.4f W", t.instantaneousPowerWatts),
        dirColor,
        "${tagPrefix}_energy_inst_power",
      )
      EnergyReadoutRow(
        "Flow direction",
        "${t.direction.symbol} ${t.direction.label}",
        dirColor,
        "${tagPrefix}_energy_direction",
      )
      EnergyReadoutRow(
        "Time-averaged power",
        String.format(Locale.US, "%+.4f W", t.averagePowerWatts),
        LabCyan,
        "${tagPrefix}_energy_avg_power",
      )
      EnergyReadoutRow(
        "Net transported energy",
        String.format(Locale.US, "%+.5f J", t.netTransportedEnergyJoules),
        LabViolet,
        "${tagPrefix}_energy_net_transported",
      )
      EnergyReadoutRow(
        "Observation duration",
        String.format(Locale.US, "%.3f s (%d samples)", t.observationDurationSeconds, t.sampleCount),
        LabTextSecondary,
        "${tagPrefix}_energy_obs_duration",
      )
    }
  }
}

@Composable
private fun EnergyReadoutRow(
  label: String,
  value: String,
  valueColor: Color,
  valueTestTag: String? = null,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp),
      color = LabTextSecondary,
    )
    Text(
      text = value,
      style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
      color = valueColor,
      modifier = if (valueTestTag != null) Modifier.testTag(valueTestTag) else Modifier,
    )
  }
}
