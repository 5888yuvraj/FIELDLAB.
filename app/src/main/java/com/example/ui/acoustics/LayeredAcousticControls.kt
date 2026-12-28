package com.example.ui.acoustics

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.acoustics.AcousticAttenuationParameters
import com.example.physics.acoustics.AcousticEndCondition
import com.example.physics.acoustics.AcousticFrequencySpacing
import com.example.physics.acoustics.AcousticIncidenceDirection
import com.example.physics.acoustics.AcousticLayer
import com.example.physics.acoustics.AcousticPropagationDirection
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabOnAccent
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale

private val layeredAccent: androidx.compose.ui.graphics.Color
  @Composable get() = LabTokens.colors.branches.accentFor(LabBranchId.ACOUSTICS)

private val layeredAccentContainer: androidx.compose.ui.graphics.Color
  @Composable get() = layeredAccent.copy(alpha = 0.16f)

@Composable
fun LayeredAcousticPlaybackCard(
  uiState: LayeredAcousticUiState,
  onStart: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onReset: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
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
          text = "Playback",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        Surface(
          color = when (uiState.playbackState) {
            AcousticPlaybackState.RUNNING -> LabEmerald.copy(alpha = 0.16f)
            AcousticPlaybackState.PAUSED -> LabAmber.copy(alpha = 0.16f)
            AcousticPlaybackState.READY -> layeredAccentContainer
          },
          shape = RoundedCornerShape(8.dp),
        ) {
          Text(
            text = uiState.playbackState.label,
            style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = when (uiState.playbackState) {
              AcousticPlaybackState.RUNNING -> LabEmerald
              AcousticPlaybackState.PAUSED -> LabAmber
              AcousticPlaybackState.READY -> layeredAccent
            },
            modifier = Modifier
              .padding(horizontal = 8.dp, vertical = 4.dp)
              .testTag("layered_playback_state"),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        when (uiState.playbackState) {
          AcousticPlaybackState.READY -> {
            Button(
              onClick = onStart,
              colors = ButtonDefaults.buttonColors(containerColor = layeredAccent, contentColor = LabOnAccent),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("layered_start_button"),
            ) {
              Text(stringResource(R.string.shm_action_start), fontWeight = FontWeight.SemiBold)
            }
          }
          AcousticPlaybackState.RUNNING -> {
            Button(
              onClick = onPause,
              colors = ButtonDefaults.buttonColors(containerColor = LabAmber, contentColor = LabOnAccent),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("layered_pause_button"),
            ) {
              Text(stringResource(R.string.shm_action_pause), fontWeight = FontWeight.SemiBold)
            }
          }
          AcousticPlaybackState.PAUSED -> {
            Button(
              onClick = onResume,
              colors = ButtonDefaults.buttonColors(containerColor = LabEmerald, contentColor = LabOnAccent),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("layered_resume_button"),
            ) {
              Text(stringResource(R.string.shm_action_resume), fontWeight = FontWeight.SemiBold)
            }
          }
        }
        OutlinedButton(
          onClick = onReset,
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("layered_reset_button"),
        ) {
          Text(stringResource(R.string.shm_action_reset), color = LabTextPrimary)
        }
      }

      uiState.numericalWarning?.let { warning ->
        Surface(
          color = LabAmber.copy(alpha = 0.14f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, LabAmber.copy(alpha = 0.55f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("layered_numerical_warning"),
        ) {
          Text(
            text = warning,
            style = MaterialTheme.typography.bodySmall,
            color = LabAmber,
            modifier = Modifier.padding(10.dp),
          )
        }
      }

      uiState.errorMessage?.let { error ->
        Surface(
          color = LabDanger.copy(alpha = 0.14f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.55f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("layered_error_banner"),
        ) {
          Text(
            text = error,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(10.dp),
          )
        }
      }
    }
  }
}

/** Expandable analytical single-interface scattering panel (`R_p, T_p, R_u, T_u, R_E, T_E`). */
@Composable
fun LayeredAcousticInterfaceAnalysisCard(
  uiState: LayeredAcousticUiState,
  expanded: Boolean,
  onToggle: () -> Unit,
  onSelectInterface: (Int) -> Unit,
  onSelectIncidence: (AcousticIncidenceDirection) -> Unit,
  modifier: Modifier = Modifier,
) {
  val cdExpand = if (expanded) {
    stringResource(R.string.cd_layered_interface_collapse)
  } else {
    stringResource(R.string.cd_layered_interface_expand)
  }
  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Surface(
        onClick = onToggle,
        color = LabTokens.colors.surfaceElevated,
        shape = LabTokens.shapes.control,
        border = BorderStroke(1.dp, if (expanded) layeredAccent else LabTokens.colors.borderSubtle),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = cdExpand }
          .testTag("layered_interface_toggle"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.layered_interface_title),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (expanded) layeredAccent else LabTextPrimary,
          )
          Text(
            text = if (expanded) "Hide ▲" else "Show ▼",
            style = MonoReadoutStyle.copy(fontSize = 11.sp),
            color = layeredAccent,
          )
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("layered_interface_content"),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          // Interface selector.
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            uiState.interfaces.forEach { meta ->
              val selected = meta.interfaceIndex == uiState.selectedInterfaceIndex
              LayeredChip(
                label = "I${meta.interfaceIndex + 1} (${String.format(Locale.US, "%.2f", meta.positionMeters)} m)",
                selected = selected,
                onClick = { onSelectInterface(meta.interfaceIndex) },
                testTag = "layered_interface_chip_${meta.interfaceIndex}",
                modifier = Modifier.weight(1f),
              )
            }
          }

          // Incidence direction toggle.
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            AcousticIncidenceDirection.entries.forEach { dir ->
              LayeredChip(
                label = dir.label,
                selected = uiState.incidenceDirection == dir,
                onClick = { onSelectIncidence(dir) },
                testTag = "layered_incidence_${dir.name.lowercase(Locale.US)}",
                modifier = Modifier.weight(1f),
              )
            }
          }

          val a = uiState.interfaceAnalysis
          HorizontalDivider(color = LabBorderSubtle)
          LayeredMetricRow("Incident medium", "${a.incidentLabel} (Z₁ = ${String.format(Locale.US, "%.2f", a.incidentImpedance)} Pa·s/m)")
          LayeredMetricRow("Transmitted medium", "${a.transmittedLabel} (Z₂ = ${String.format(Locale.US, "%.2f", a.transmittedImpedance)} Pa·s/m)")
          LayeredMetricRow("Direction", a.incidenceDirection.label)
          HorizontalDivider(color = LabBorderSubtle)
          LayeredMetricRow("Pressure reflection Rₚ", String.format(Locale.US, "%+.6f", a.pressureReflection))
          LayeredMetricRow("Pressure transmission Tₚ", String.format(Locale.US, "%+.6f", a.pressureTransmission))
          LayeredMetricRow("Velocity reflection Rᵤ", String.format(Locale.US, "%+.6f", a.velocityReflection))
          LayeredMetricRow("Velocity transmission Tᵤ", String.format(Locale.US, "%+.6f", a.velocityTransmission))
          HorizontalDivider(color = LabBorderSubtle)
          LayeredMetricRow("Reflected energy R_E", String.format(Locale.US, "%.6f", a.energyReflection), valueColor = LabAmber)
          LayeredMetricRow("Transmitted energy T_E", String.format(Locale.US, "%.6f", a.energyTransmission), valueColor = LabEmerald)
          LayeredMetricRow("Energy residual (R_E+T_E−1)", String.format(Locale.US, "%+.3e", a.energyBalanceResidual))

          Text(
            text = "Analytical normal-incidence plane-wave coefficients (T_E = 4 Z₁ Z₂ / (Z₁+Z₂)², not Tₚ²). Shown separately from the time-domain transient simulation.",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = LabTextMuted,
          )
        }
      }
    }
  }
}

/** Expandable explicit-action analytical frequency-response panel for layered transmission. */
@Composable
fun LayeredAcousticFrequencyResponseCard(
  uiState: LayeredAcousticUiState,
  expanded: Boolean,
  onToggle: () -> Unit,
  onAnalyze: (minHz: Double, maxHz: Double, samples: Int, spacing: AcousticFrequencySpacing) -> Unit,
  onInvalidInput: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var minHzText by remember { mutableStateOf("20") }
  var maxHzText by remember { mutableStateOf("1200") }
  var samplesText by remember { mutableStateOf("241") }
  var spacing by remember { mutableStateOf(AcousticFrequencySpacing.LINEAR) }
  var inspectedIndex by remember { mutableStateOf(0) }

  val attSweep = uiState.lastAttenuatedSweepResult
  val dispSweep = uiState.lastDispersiveSweepResult
  LaunchedEffect(attSweep, dispSweep, uiState.analysisMode) {
    when (uiState.analysisMode) {
      LayeredAnalysisMode.POWER_LAW_ATTENUATION -> {
        if (attSweep != null && attSweep.samples.isNotEmpty()) {
          inspectedIndex = if (attSweep.maxAbsorptionSample.energyAbsorption > 1e-6) {
            attSweep.samples.indexOfFirst { it.frequencyHz == attSweep.maxAbsorptionSample.frequencyHz }
              .coerceAtLeast(0)
          } else {
            attSweep.samples.size / 2
          }
        }
      }

      LayeredAnalysisMode.CAUSAL_RELAXATION -> {
        if (dispSweep != null && dispSweep.samples.isNotEmpty()) {
          inspectedIndex = if (dispSweep.maxAbsorptionSample.interiorEnergyAbsorption > 1e-6) {
            dispSweep.samples.indexOfFirst { it.frequencyHz == dispSweep.maxAbsorptionSample.frequencyHz }
              .coerceAtLeast(0)
          } else {
            dispSweep.samples.size / 2
          }
        }
      }
    }
  }

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Surface(
        onClick = onToggle,
        color = LabTokens.colors.surfaceElevated,
        shape = LabTokens.shapes.control,
        border = BorderStroke(1.dp, if (expanded) layeredAccent else LabTokens.colors.borderSubtle),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("layered_freq_toggle"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.layered_freq_title),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (expanded) layeredAccent else LabTextPrimary,
          )
          Text(
            text = if (expanded) "Hide ▲" else "Show ▼",
            style = MonoReadoutStyle.copy(fontSize = 11.sp),
            color = layeredAccent,
          )
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("layered_freq_content"),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = if (uiState.analysisMode == LayeredAnalysisMode.CAUSAL_RELAXATION) {
              "Model: Causal Relaxation K*(ω) (Stage 6W+6X) • Convention: e^{+jωt} (forward e^{-jk*x}, k* = ω/cₚ − jα). Incidence: ${uiState.incidenceDirection.label}. Outer layers act as semi-infinite media."
            } else {
              "Model: Power-Law Attenuation (Stage 6U) • Convention: e^{+jωt} (forward e^{-jkx}, k = ω/c − jα). Incidence: ${uiState.incidenceDirection.label}. Outer layers act as semi-infinite media; interior layers produce multiple internal reflections."
            },
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = LabTextMuted,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = minHzText,
              onValueChange = { minHzText = it },
              label = { Text("Min Hz", fontSize = 10.sp) },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier
                .weight(1f)
                .testTag("layered_freq_min_input"),
            )
            OutlinedTextField(
              value = maxHzText,
              onValueChange = { maxHzText = it },
              label = { Text("Max Hz", fontSize = 10.sp) },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier
                .weight(1f)
                .testTag("layered_freq_max_input"),
            )
            OutlinedTextField(
              value = samplesText,
              onValueChange = { samplesText = it },
              label = { Text("Samples", fontSize = 10.sp) },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              singleLine = true,
              modifier = Modifier
                .weight(0.9f)
                .testTag("layered_freq_samples_input"),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            AcousticFrequencySpacing.entries.forEach { mode ->
              LayeredChip(
                label = mode.label,
                selected = spacing == mode,
                onClick = { spacing = mode },
                testTag = "layered_freq_spacing_${mode.name.lowercase(Locale.US)}",
                modifier = Modifier.weight(1f),
              )
            }
          }

          Button(
            onClick = {
              val fMin = minHzText.trim().toDoubleOrNull()
              val fMax = maxHzText.trim().toDoubleOrNull()
              val n = samplesText.trim().toIntOrNull()
              if (fMin == null || fMax == null || n == null) {
                onInvalidInput("Enter valid finite Min Hz, Max Hz, and integer sample count.")
              } else {
                onAnalyze(fMin, fMax, n, spacing)
              }
            },
            enabled = !uiState.isSweepInProgress,
            colors = ButtonDefaults.buttonColors(containerColor = layeredAccent, contentColor = LabOnAccent),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("layered_freq_analyze_button"),
          ) {
            if (uiState.isSweepInProgress) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testTag("layered_freq_loading_indicator"),
              ) {
                CircularProgressIndicator(
                  color = layeredAccent,
                  strokeWidth = 2.dp,
                  modifier = Modifier.size(16.dp),
                )
                Text("Calculating sweep…", fontWeight = FontWeight.SemiBold, color = LabTextPrimary)
              }
            } else {
              Text(stringResource(R.string.freq_action_analyze), fontWeight = FontWeight.SemiBold)
            }
          }

          uiState.sweepErrorMessage?.let { err ->
            Surface(
              color = LabDanger.copy(alpha = 0.14f),
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.55f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("layered_freq_error"),
            ) {
              Text(err, style = MaterialTheme.typography.bodySmall, color = LabDanger, modifier = Modifier.padding(8.dp))
            }
          }

          if (uiState.isSweepOutdated || uiState.isAttenuatedSweepOutdated || uiState.isDispersiveSweepOutdated) {
            Surface(
              color = LabAmber.copy(alpha = 0.14f),
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, LabAmber.copy(alpha = 0.55f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("layered_freq_outdated_notice"),
            ) {
              Text(
                text = if (uiState.analysisMode == LayeredAnalysisMode.CAUSAL_RELAXATION) {
                  "Layer properties, relaxation mechanisms, or incidence direction changed since the last sweep. Press Analyze to refresh."
                } else {
                  "Layer properties, attenuation, or incidence direction changed since the last sweep. Press Analyze to refresh."
                },
                style = MaterialTheme.typography.bodySmall,
                color = LabAmber,
                modifier = Modifier.padding(8.dp),
              )
            }
          }

          if (uiState.analysisMode == LayeredAnalysisMode.CAUSAL_RELAXATION) {
            if (dispSweep != null && dispSweep.samples.isNotEmpty()) {
              LayeredDispersiveFrequencyResultsSection(
                sweep = dispSweep,
                inspectedIndex = inspectedIndex,
                onInspectedIndexChange = { inspectedIndex = it },
              )
            } else if (uiState.sweepErrorMessage != null) {
              Text(
                text = "Dispersive frequency-response results unavailable until valid sweep and relaxation parameters are entered.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = LabDanger,
                modifier = Modifier.testTag("layered_freq_unavailable_notice"),
              )
            }
          } else if (attSweep != null && attSweep.samples.isNotEmpty()) {
            val safeIdx = inspectedIndex.coerceIn(attSweep.samples.indices)
            val sample = attSweep.samples[safeIdx]

            LayeredAttenuatedFrequencyResponseGraphs(
              sweep = attSweep,
              inspectedIndex = safeIdx,
            )

            // Frequency inspector slider over computed samples (zero extra solver calls).
            if (attSweep.samples.size > 1) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = String.format(Locale.US, "Inspect: %.1f Hz", sample.frequencyHz),
                  style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                  color = layeredAccent,
                )
                Slider(
                  value = safeIdx.toFloat(),
                  onValueChange = { inspectedIndex = it.toInt().coerceIn(attSweep.samples.indices) },
                  valueRange = 0f..attSweep.samples.lastIndex.toFloat(),
                  colors = SliderDefaults.colors(thumbColor = layeredAccent, activeTrackColor = layeredAccent),
                  modifier = Modifier
                    .weight(1f)
                    .testTag("layered_freq_inspect_slider"),
                )
              }
            }

            HorizontalDivider(color = LabTokens.colors.borderSubtle)
            Text(
              text = "Pressure-Amplitude Coefficients (dimensionless, complex magnitude)",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
              color = layeredAccent,
            )
            LayeredMetricRow(
              label = "Pressure reflection |Rₚ| (∠Rₚ)",
              value = String.format(Locale.US, "%.4f (%+.2f rad)", sample.reflectionMagnitude, sample.reflectionPhaseRad),
              valueColor = LabAmber,
              valueTag = "layered_freq_rp_readout",
            )
            LayeredMetricRow(
              label = "Pressure transmission |Tₚ| (∠Tₚ)",
              value = String.format(Locale.US, "%.4f (%+.2f rad)", sample.transmissionMagnitude, sample.transmissionPhaseRad),
              valueColor = LabCyan,
              valueTag = "layered_freq_tp_readout",
            )

            HorizontalDivider(color = LabBorderSubtle)
            Text(
              text = "Energy Fractions (% of incident acoustic energy power)",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
              color = LabTextPrimary,
            )
            LayeredMetricRow(
              label = "Reflected energy R_E",
              value = String.format(Locale.US, "%.2f%% (%.4f)", sample.energyReflection * 100.0, sample.energyReflection),
              valueColor = LabAmber,
              valueTag = "layered_freq_re_readout",
            )
            LayeredMetricRow(
              label = "Transmitted energy T_E",
              value = String.format(Locale.US, "%.2f%% (%.4f)", sample.energyTransmission * 100.0, sample.energyTransmission),
              valueColor = LabEmerald,
              valueTag = "layered_freq_te_readout",
            )
            LayeredMetricRow(
              label = "Absorbed energy A_E",
              value = String.format(Locale.US, "%.2f%% (%.4f)", sample.energyAbsorption * 100.0, sample.energyAbsorption),
              valueColor = LabCoral,
              valueTag = "layered_freq_ae_readout",
            )
            LayeredMetricRow(
              label = "Energy balance (R_E+T_E+A_E−1)",
              value = String.format(Locale.US, "%+.2e", sample.energyBalanceResidual),
            )

            HorizontalDivider(color = LabBorderSubtle)
            Text(
              text = "Layer Attenuation α_i(f) at ${String.format(Locale.US, "%.1f", sample.frequencyHz)} Hz",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
              color = LabTextSecondary,
            )
            sample.layerAttenuationsNpPerM.forEachIndexed { idx, alpha ->
              val isOuter = idx == 0 || idx == sample.layerAttenuationsNpPerM.lastIndex
              val suffix = if (isOuter) " (outer ref)" else ""
              LayeredMetricRow(
                label = "L${idx + 1} (${attSweep.parameters.layers[idx].displayLabel(idx)})$suffix",
                value = String.format(Locale.US, "%.4f Np/m", alpha),
                valueColor = if (!isOuter && alpha > 0.0) LabCoral else LabTextSecondary,
              )
            }

            HorizontalDivider(color = LabBorderSubtle)
            LayeredMetricRow(
              "Sampled max |Tₚ|",
              String.format(Locale.US, "%.4f @ %.1f Hz", attSweep.maxTransmissionSample.transmissionMagnitude, attSweep.maxTransmissionSample.frequencyHz),
            )
            LayeredMetricRow(
              "Sampled min |Tₚ|",
              String.format(Locale.US, "%.4f @ %.1f Hz", attSweep.minTransmissionSample.transmissionMagnitude, attSweep.minTransmissionSample.frequencyHz),
            )
            LayeredMetricRow(
              "Sampled max A_E",
              String.format(Locale.US, "%.2f%% @ %.1f Hz", attSweep.maxAbsorptionSample.energyAbsorption * 100.0, attSweep.maxAbsorptionSample.frequencyHz),
              valueColor = LabCoral,
            )
            LayeredMetricRow("Max |R_E + T_E + A_E − 1|", String.format(Locale.US, "%.2e", attSweep.maxEnergyBalanceResidual))
            Text(
              text = "Frequency-domain steady-state analysis only (e^{+jωt}). Absorption A_E represents power dissipated in attenuating interior layers and is not simulated as a propagating time-domain wave. Listed extrema are sampled grid points.",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
              color = LabTextMuted,
            )
          } else if (uiState.lastSweepResult != null) {
            val sweep = uiState.lastSweepResult
            LayeredFrequencyResponseGraphs(sweep = sweep)
            HorizontalDivider(color = LabBorderSubtle)
            LayeredMetricRow(
              "Sampled max |Tₚ|",
              String.format(Locale.US, "%.4f @ %.1f Hz", sweep.maxTransmissionSample.transmissionMagnitude, sweep.maxTransmissionSample.frequencyHz),
            )
            LayeredMetricRow(
              "Sampled min |Tₚ|",
              String.format(Locale.US, "%.4f @ %.1f Hz", sweep.minTransmissionSample.transmissionMagnitude, sweep.minTransmissionSample.frequencyHz),
            )
            LayeredMetricRow("Max |R_E + T_E − 1|", String.format(Locale.US, "%.2e", sweep.maxEnergyBalanceResidual))
          } else if (uiState.sweepErrorMessage != null) {
            Text(
              text = "Frequency-response results unavailable until valid sweep and attenuation parameters are entered.",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
              color = LabDanger,
              modifier = Modifier.testTag("layered_freq_unavailable_notice"),
            )
          }
        }
      }
    }
  }
}

/**
 * Expandable per-layer attenuation & absorption editor configuring Stage 6U power-law parameters:
 * `α(f) = α_ref · (f / f_ref)^n`.
 *
 * Invalid inputs are rejected with explicit error feedback and are never silently replaced with
 * default values. Outer semi-infinite layers are labeled explicitly as reference media carrying
 * no finite propagation length inside the transfer matrix.
 */
@Composable
fun LayeredAcousticAttenuationCard(
  uiState: LayeredAcousticUiState,
  expanded: Boolean,
  onToggle: () -> Unit,
  onApplyLayerAttenuation: (layerIndex: Int, alphaRef: Double, fRefHz: Double, exponent: Double) -> Unit,
  onResetAllLossless: () -> Unit,
  onInvalidInput: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val cdExpand = if (expanded) {
    stringResource(R.string.cd_layered_att_collapse)
  } else {
    stringResource(R.string.cd_layered_att_expand)
  }
  val alphaTexts = remember { mutableStateListOf<String>() }
  val fRefTexts = remember { mutableStateListOf<String>() }
  val expTexts = remember { mutableStateListOf<String>() }
  var lastSynced by remember { mutableStateOf<List<AcousticAttenuationParameters>>(emptyList()) }

  // Sync only when layer count changes or a specific layer's committed model updates.
  // Never overwrite unapplied/invalid user text edits in sibling layers.
  LaunchedEffect(uiState.layerAttenuations) {
    val models = uiState.layerAttenuations
    if (alphaTexts.size != models.size) {
      alphaTexts.clear(); fRefTexts.clear(); expTexts.clear()
      models.forEach { m ->
        alphaTexts.add(m.referenceAttenuationNpPerM.toString())
        fRefTexts.add(m.referenceFrequencyHz.toString())
        expTexts.add(m.frequencyExponent.toString())
      }
      lastSynced = models
    } else {
      models.forEachIndexed { idx, m ->
        if (lastSynced.getOrNull(idx) != m) {
          alphaTexts[idx] = m.referenceAttenuationNpPerM.toString()
          fRefTexts[idx] = m.referenceFrequencyHz.toString()
          expTexts[idx] = m.frequencyExponent.toString()
        }
      }
      lastSynced = models
    }
  }

  val anyLossy = uiState.layerAttenuations.any { it.referenceAttenuationNpPerM > 0.0 }

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Surface(
        onClick = onToggle,
        color = LabTokens.colors.surfaceElevated,
        shape = LabTokens.shapes.control,
        border = BorderStroke(1.dp, if (expanded) layeredAccent else LabTokens.colors.borderSubtle),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = cdExpand }
          .testTag("layered_att_toggle"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.layered_att_title),
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = if (expanded) layeredAccent else LabTextPrimary,
            )
            Text(
              text = if (anyLossy) "Active attenuation configured" else "Lossless defaults (α_ref = 0 Np/m)",
              style = MonoReadoutStyle.copy(fontSize = 9.sp),
              color = if (anyLossy) LabCoral else LabTextMuted,
            )
          }
          Text(
            text = if (expanded) "Hide ▲" else "Show ▼",
            style = MonoReadoutStyle.copy(fontSize = 11.sp),
            color = layeredAccent,
          )
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("layered_att_content"),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "Power law: α(f) = α_ref · (f / f_ref)^n. α_ref ≥ 0 (Np/m), f_ref > 0 (Hz), n ≥ 0. Phenomenological model: sound speed c and impedance Z remain real/constant (no dispersion).",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = LabTextMuted,
          )

          uiState.attenuationErrorMessage?.let { err ->
            Surface(
              color = LabDanger.copy(alpha = 0.14f),
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.55f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("layered_att_error_banner"),
            ) {
              Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = LabDanger,
                modifier = Modifier.padding(8.dp),
              )
            }
          }

          uiState.layers.forEachIndexed { idx, layer ->
            val isOuter = idx == 0 || idx == uiState.layers.lastIndex
            val roleLabel = when (idx) {
              0 -> "Outer ref (semi-infinite, no finite thickness)"
              uiState.layers.lastIndex -> "Outer ref (semi-infinite, no finite thickness)"
              else -> String.format(Locale.US, "Interior (L = %.3f m)", layer.cellCount * uiState.dx)
            }
            val currentModel = uiState.layerAttenuations.getOrNull(idx) ?: AcousticAttenuationParameters.LOSSLESS

            Surface(
              color = LabSurfaceElevated,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(
                1.dp,
                if (currentModel.referenceAttenuationNpPerM > 0.0 && !isOuter) LabCoral.copy(alpha = 0.55f) else LabBorderSubtle,
              ),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("layered_att_l${idx}_card"),
            ) {
              Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "Layer ${idx + 1} (${layer.displayLabel(idx)})",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = layeredAccent,
                  )
                  Text(
                    text = String.format(
                      Locale.US,
                      "α=%.3g @ %.0f Hz, n=%.2g",
                      currentModel.referenceAttenuationNpPerM,
                      currentModel.referenceFrequencyHz,
                      currentModel.frequencyExponent,
                    ),
                    style = MonoReadoutStyle.copy(fontSize = 9.sp),
                    color = if (currentModel.referenceAttenuationNpPerM > 0.0) LabCoral else LabTextMuted,
                    modifier = Modifier.testTag("layered_att_l${idx}_summary"),
                  )
                }
                Text(
                  text = roleLabel,
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                  color = LabTextMuted,
                )

                if (idx < alphaTexts.size) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    OutlinedTextField(
                      value = alphaTexts[idx],
                      onValueChange = { alphaTexts[idx] = it },
                      label = { Text("α_ref (Np/m)", fontSize = 9.sp) },
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                      singleLine = true,
                      modifier = Modifier
                        .weight(1.1f)
                        .testTag("layered_att_l${idx}_alpha_input"),
                    )
                    OutlinedTextField(
                      value = fRefTexts[idx],
                      onValueChange = { fRefTexts[idx] = it },
                      label = { Text("f_ref (Hz)", fontSize = 9.sp) },
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                      singleLine = true,
                      modifier = Modifier
                        .weight(1f)
                        .testTag("layered_att_l${idx}_fref_input"),
                    )
                    OutlinedTextField(
                      value = expTexts[idx],
                      onValueChange = { expTexts[idx] = it },
                      label = { Text("Exp n", fontSize = 9.sp) },
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                      singleLine = true,
                      modifier = Modifier
                        .weight(0.8f)
                        .testTag("layered_att_l${idx}_exp_input"),
                    )
                  }
                  OutlinedButton(
                    onClick = {
                      val alpha = alphaTexts[idx].trim().toDoubleOrNull()
                      val fRef = fRefTexts[idx].trim().toDoubleOrNull()
                      val expN = expTexts[idx].trim().toDoubleOrNull()
                      if (alpha == null || !alpha.isFinite() || fRef == null || !fRef.isFinite() || expN == null || !expN.isFinite()) {
                        onInvalidInput("Layer ${idx + 1}: enter valid finite α_ref (Np/m), f_ref (Hz), and exponent n.")
                      } else {
                        onApplyLayerAttenuation(idx, alpha, fRef, expN)
                      }
                    },
                    border = BorderStroke(1.dp, layeredAccent.copy(alpha = 0.65f)),
                    modifier = Modifier
                      .fillMaxWidth()
                      .heightIn(min = 48.dp)
                      .testTag("layered_att_l${idx}_apply_button"),
                  ) {
                    Text(
                      text = stringResource(R.string.layered_att_apply, idx + 1),
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                      color = layeredAccent,
                    )
                  }
                }
              }
            }
          }

          OutlinedButton(
            onClick = onResetAllLossless,
            border = BorderStroke(1.dp, LabBorderSubtle),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("layered_att_reset_lossless_button"),
          ) {
            Text(stringResource(R.string.layered_att_reset_lossless), color = LabTextPrimary)
          }
        }
      }
    }
  }
}

/** Layer geometry & material editor supporting 2 to 4 contiguous layers with live sum validation. */
@Composable
fun LayeredAcousticLayerConfigCard(
  uiState: LayeredAcousticUiState,
  onSelectLayerCount: (Int) -> Unit,
  onApplyLayers: (lengthM: Double, areaM2: Double, totalCells: Int, layers: List<AcousticLayer>) -> Unit,
  onInvalidInput: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var lengthText by remember { mutableStateOf(String.format(Locale.US, "%.2f", uiState.lengthMeters)) }
  var areaText by remember { mutableStateOf(String.format(Locale.US, "%.3f", uiState.crossSectionAreaM2)) }
  var totalCellsText by remember { mutableStateOf(uiState.cellCount.toString()) }

  val layerLabels = remember { mutableStateListOf<String>() }
  val layerCells = remember { mutableStateListOf<String>() }
  val layerRhos = remember { mutableStateListOf<String>() }
  val layerSpeeds = remember { mutableStateListOf<String>() }

  LaunchedEffect(uiState.layers, uiState.lengthMeters, uiState.crossSectionAreaM2, uiState.cellCount) {
    lengthText = String.format(Locale.US, "%.2f", uiState.lengthMeters)
    areaText = String.format(Locale.US, "%.3f", uiState.crossSectionAreaM2)
    totalCellsText = uiState.cellCount.toString()
    layerLabels.clear(); layerCells.clear(); layerRhos.clear(); layerSpeeds.clear()
    uiState.layers.forEachIndexed { idx, l ->
      layerLabels.add(l.displayLabel(idx))
      layerCells.add(l.cellCount.toString())
      layerRhos.add(l.densityKgPerM3.toString())
      layerSpeeds.add(l.soundSpeedMPerS.toString())
    }
  }

  val parsedTotal = totalCellsText.trim().toIntOrNull()
  val parsedSum = layerCells.sumOf { it.trim().toIntOrNull() ?: 0 }

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = stringResource(R.string.layered_section_config),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = LabTextPrimary,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf(2, 3, 4).forEach { count ->
          LayeredChip(
            label = "$count Layers",
            selected = uiState.layers.size == count,
            onClick = { onSelectLayerCount(count) },
            testTag = "layered_count_${count}_chip",
            modifier = Modifier.weight(1f),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        OutlinedTextField(
          value = lengthText,
          onValueChange = { lengthText = it },
          label = { Text("L (m)", fontSize = 10.sp) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("layered_length_input"),
        )
        OutlinedTextField(
          value = areaText,
          onValueChange = { areaText = it },
          label = { Text("A (m²)", fontSize = 10.sp) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("layered_area_input"),
        )
        OutlinedTextField(
          value = totalCellsText,
          onValueChange = { totalCellsText = it },
          label = { Text("Total N", fontSize = 10.sp) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("layered_total_cells_input"),
        )
      }

      Text(
        text = "Layer cells sum: $parsedSum / ${parsedTotal ?: "?"} • Δx = ${String.format(Locale.US, "%.4f", uiState.dx)} m",
        style = MonoReadoutStyle.copy(fontSize = 10.sp),
        color = if (parsedTotal != null && parsedSum == parsedTotal) LabEmerald else LabAmber,
        modifier = Modifier.testTag("layered_cell_sum_readout"),
      )

      for (idx in layerLabels.indices) {
        Surface(
          color = LabSurfaceElevated,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Layer ${idx + 1} (${layerLabels[idx]})",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = layeredAccent,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              OutlinedTextField(
                value = layerCells[idx],
                onValueChange = { layerCells[idx] = it },
                label = { Text("Cells", fontSize = 9.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(0.8f).testTag("layered_l${idx}_cells_input"),
              )
              OutlinedTextField(
                value = layerRhos[idx],
                onValueChange = { layerRhos[idx] = it },
                label = { Text("ρ (kg/m³)", fontSize = 9.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1.1f).testTag("layered_l${idx}_rho_input"),
              )
              OutlinedTextField(
                value = layerSpeeds[idx],
                onValueChange = { layerSpeeds[idx] = it },
                label = { Text("c (m/s)", fontSize = 9.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1.1f).testTag("layered_l${idx}_c_input"),
              )
            }
          }
        }
      }

      Button(
        onClick = {
          val l = lengthText.trim().toDoubleOrNull()
          val a = areaText.trim().toDoubleOrNull()
          val nTot = totalCellsText.trim().toIntOrNull()
          if (l == null || a == null || nTot == null) {
            onInvalidInput("Enter valid finite L, A, and integer total cell count N.")
            return@Button
          }
          val built = ArrayList<AcousticLayer>(layerLabels.size)
          for (idx in layerLabels.indices) {
            val nc = layerCells[idx].trim().toIntOrNull()
            val rho = layerRhos[idx].trim().toDoubleOrNull()
            val c = layerSpeeds[idx].trim().toDoubleOrNull()
            if (nc == null || rho == null || c == null) {
              onInvalidInput("Layer ${idx + 1} has invalid cell count, density, or sound speed.")
              return@Button
            }
            try {
              built.add(AcousticLayer(nc, rho, c, layerLabels[idx]))
            } catch (e: IllegalArgumentException) {
              onInvalidInput("Layer ${idx + 1}: ${e.message}")
              return@Button
            }
          }
          onApplyLayers(l, a, nTot, built)
        },
        colors = ButtonDefaults.buttonColors(containerColor = layeredAccent, contentColor = LabOnAccent),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("layered_apply_config_button"),
      ) {
        Text("Apply Layers", fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

/** Source-layer Gaussian pulse initializer controls. */
@Composable
fun LayeredAcousticPulseCard(
  uiState: LayeredAcousticUiState,
  onApplyPulse: (ampPa: Double, centerM: Double, widthM: Double, direction: AcousticPropagationDirection, sourceLayer: Int) -> Unit,
  onInvalidInput: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var ampText by remember { mutableStateOf(String.format(Locale.US, "%.1f", uiState.pulseAmplitudePa)) }
  var centerText by remember { mutableStateOf(String.format(Locale.US, "%.2f", uiState.pulseCenterMeters)) }
  var widthText by remember { mutableStateOf(String.format(Locale.US, "%.3f", uiState.pulseWidthMeters)) }
  var direction by remember { mutableStateOf(uiState.pulseDirection) }
  var sourceLayer by remember { mutableStateOf(uiState.sourceLayerIndex) }

  LaunchedEffect(uiState.pulseAmplitudePa, uiState.pulseCenterMeters, uiState.pulseWidthMeters, uiState.pulseDirection, uiState.sourceLayerIndex) {
    ampText = String.format(Locale.US, "%.1f", uiState.pulseAmplitudePa)
    centerText = String.format(Locale.US, "%.2f", uiState.pulseCenterMeters)
    widthText = String.format(Locale.US, "%.3f", uiState.pulseWidthMeters)
    direction = uiState.pulseDirection
    sourceLayer = uiState.sourceLayerIndex
  }

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = "Initial Gaussian Pulse",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = LabTextPrimary,
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        uiState.layers.indices.forEach { idx ->
          LayeredChip(
            label = "Layer ${idx + 1}",
            selected = sourceLayer == idx,
            onClick = { sourceLayer = idx },
            testTag = "layered_source_layer_$idx",
            modifier = Modifier.weight(1f),
          )
        }
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AcousticPropagationDirection.entries.forEach { dir ->
          LayeredChip(
            label = dir.label,
            selected = direction == dir,
            onClick = { direction = dir },
            testTag = "layered_pulse_dir_${dir.name.lowercase(Locale.US)}",
            modifier = Modifier.weight(1f),
          )
        }
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
          value = ampText,
          onValueChange = { ampText = it },
          label = { Text("Amp (Pa)", fontSize = 10.sp) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("layered_pulse_amp_input"),
        )
        OutlinedTextField(
          value = centerText,
          onValueChange = { centerText = it },
          label = { Text("x₀ (m)", fontSize = 10.sp) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("layered_pulse_center_input"),
        )
        OutlinedTextField(
          value = widthText,
          onValueChange = { widthText = it },
          label = { Text("σ (m)", fontSize = 10.sp) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("layered_pulse_width_input"),
        )
      }
      Button(
        onClick = {
          val amp = ampText.trim().toDoubleOrNull()
          val ctr = centerText.trim().toDoubleOrNull()
          val wid = widthText.trim().toDoubleOrNull()
          if (amp == null || ctr == null || wid == null) {
            onInvalidInput("Enter valid finite pulse amplitude, center, and width.")
          } else {
            onApplyPulse(amp, ctr, wid, direction, sourceLayer)
          }
        },
        colors = ButtonDefaults.buttonColors(containerColor = layeredAccent, contentColor = LabOnAccent),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("layered_apply_pulse_button"),
      ) {
        Text("Apply Pulse", fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

/** Outer boundary condition selector retaining Stage 6R rigid & ideal-open options. */
@Composable
fun LayeredAcousticBoundaryCard(
  uiState: LayeredAcousticUiState,
  onSelectLeft: (AcousticEndCondition) -> Unit,
  onSelectRight: (AcousticEndCondition) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = stringResource(R.string.acoustics_section_boundaries),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = LabTextPrimary,
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Left (x=0):", style = MaterialTheme.typography.labelSmall, color = LabTextSecondary, modifier = Modifier.align(Alignment.CenterVertically))
        AcousticEndCondition.entries.forEach { cond ->
          LayeredChip(
            label = cond.label,
            selected = uiState.boundaryConditions.left == cond,
            onClick = { onSelectLeft(cond) },
            testTag = "layered_left_bc_${cond.name.lowercase(Locale.US)}",
            modifier = Modifier.weight(1f),
          )
        }
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Right (x=L):", style = MaterialTheme.typography.labelSmall, color = LabTextSecondary, modifier = Modifier.align(Alignment.CenterVertically))
        AcousticEndCondition.entries.forEach { cond ->
          LayeredChip(
            label = cond.label,
            selected = uiState.boundaryConditions.right == cond,
            onClick = { onSelectRight(cond) },
            testTag = "layered_right_bc_${cond.name.lowercase(Locale.US)}",
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

/** Energy, CFL, and interface geometry telemetry card. */
@Composable
fun LayeredAcousticMeasurementsCard(
  uiState: LayeredAcousticUiState,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        text = "Layered Acoustics Measurements",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = LabTextPrimary,
      )
      LayeredMetricRow("Kinetic energy E_K", String.format(Locale.US, "%.4e J", uiState.energy.kineticEnergy))
      LayeredMetricRow("Potential energy E_P", String.format(Locale.US, "%.4e J", uiState.energy.potentialEnergy))
      LayeredMetricRow("Total energy E", String.format(Locale.US, "%.4e J", uiState.energy.totalEnergy), valueColor = LabCyan)
      LayeredMetricRow("Relative drift ΔE/E₀", String.format(Locale.US, "%+.3e", uiState.relativeEnergyDrift))
      HorizontalDivider(color = LabBorderSubtle)
      LayeredMetricRow("Max speed c_max", String.format(Locale.US, "%.1f m/s", uiState.maxSoundSpeedMPerS))
      LayeredMetricRow("Courant C / Substeps", String.format(Locale.US, "%.3f / %d", uiState.lastCourantNumber, uiState.lastSubsteps))
      LayeredMetricRow(
        "Interfaces (m)",
        uiState.interfaces.joinToString(", ") { String.format(Locale.US, "%.2f", it.positionMeters) },
      )
    }
  }
}

@Composable
private fun LayeredChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = LabTokens.shapes.control,
    color = if (selected) layeredAccentContainer else LabTokens.colors.surfaceElevated,
    border = BorderStroke(1.dp, if (selected) layeredAccent else LabTokens.colors.borderSubtle),
    modifier = modifier
      .heightIn(min = 48.dp)
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(
          fontSize = 10.sp,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) layeredAccent else LabTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun LayeredMetricRow(
  label: String,
  value: String,
  valueColor: androidx.compose.ui.graphics.Color = LabTextPrimary,
  valueTag: String? = null,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = LabTextSecondary,
      modifier = Modifier.weight(1f),
    )
    Text(
      text = value,
      style = MonoReadoutStyle.copy(fontSize = 11.sp),
      color = valueColor,
      modifier = if (valueTag != null) Modifier.testTag(valueTag) else Modifier,
    )
  }
}
