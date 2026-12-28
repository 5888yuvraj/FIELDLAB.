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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.example.physics.acoustics.ComplexNumber
import com.example.physics.acoustics.DispersiveLayeredSweepResult
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs

private val relaxAccent: Color
  @Composable get() = LabTokens.colors.branches.accentFor(LabBranchId.ACOUSTICS)

private val relaxAccentContainer: Color
  @Composable get() = relaxAccent.copy(alpha = 0.16f)

/**
 * Selector card distinguishing the two physically distinct frequency-domain analysis modes:
 * - Stage 6U Power-Law Attenuation (`α(f) = α_ref (f / f_ref)^n`)
 * - Stage 6W+6X Causal Relaxation / Dispersive Media (`K*(ω)`)
 */
@Composable
fun LayeredAnalysisModeSelectorCard(
  activeMode: LayeredAnalysisMode,
  onSelectMode: (LayeredAnalysisMode) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("layered_mode_selector_card"),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.layered_mode_title),
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        Surface(
          color = if (activeMode == LayeredAnalysisMode.CAUSAL_RELAXATION) LabCoral.copy(alpha = 0.16f) else relaxAccentContainer,
          shape = RoundedCornerShape(6.dp),
          border = BorderStroke(
            1.dp,
            if (activeMode == LayeredAnalysisMode.CAUSAL_RELAXATION) LabCoral.copy(alpha = 0.6f) else relaxAccent.copy(alpha = 0.6f),
          ),
        ) {
          Text(
            text = if (activeMode == LayeredAnalysisMode.CAUSAL_RELAXATION) "Stage 6W+6X" else "Stage 6U",
            style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
            color = if (activeMode == LayeredAnalysisMode.CAUSAL_RELAXATION) LabCoral else relaxAccent,
            modifier = Modifier
              .padding(horizontal = 6.dp, vertical = 2.dp)
              .testTag("layered_active_mode_badge"),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        ModeChoiceChip(
          label = stringResource(R.string.layered_mode_power_law),
          selected = activeMode == LayeredAnalysisMode.POWER_LAW_ATTENUATION,
          onClick = { onSelectMode(LayeredAnalysisMode.POWER_LAW_ATTENUATION) },
          testTag = "layered_mode_power_law_chip",
          modifier = Modifier.weight(1f),
        )
        ModeChoiceChip(
          label = stringResource(R.string.layered_mode_relaxation),
          selected = activeMode == LayeredAnalysisMode.CAUSAL_RELAXATION,
          onClick = { onSelectMode(LayeredAnalysisMode.CAUSAL_RELAXATION) },
          testTag = "layered_mode_relaxation_chip",
          modifier = Modifier.weight(1f),
        )
      }

      Text(
        text = if (activeMode == LayeredAnalysisMode.CAUSAL_RELAXATION) {
          "Active model: Causal bulk-modulus relaxation K*(ω) = K₀[1 + Σ Δᵢ jωτᵢ/(1+jωτᵢ)]. Steady-state frequency-domain only; time-domain wave duct remains lossless. Switching modes clears prior sweep results."
        } else {
          "Active model: Empirical power-law attenuation α(f) = α_ref(f/f_ref)^n. Switching modes clears prior sweep results without transferring incompatible parameters."
        },
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = LabTextMuted,
        modifier = Modifier.testTag("layered_active_mode_description"),
      )
    }
  }
}

/**
 * Expandable per-layer editor configuring independent Stage 6W causal relaxation mechanisms
 * `(Δᵢ >= 0, τᵢ > 0 s)`. Zero mechanisms explicitly represents a lossless material via
 * `AcousticRelaxationMaterial.lossless`.
 */
@Composable
fun LayeredAcousticRelaxationCard(
  uiState: LayeredAcousticUiState,
  expanded: Boolean,
  onToggle: () -> Unit,
  onAddMechanism: (layerIndex: Int, strength: Double, tauSeconds: Double) -> Boolean,
  onRemoveMechanism: (layerIndex: Int, mechanismIndex: Int) -> Boolean,
  onClearLayer: (layerIndex: Int) -> Unit,
  onResetAllLossless: () -> Unit,
  onInvalidInput: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val cdExpand = if (expanded) {
    stringResource(R.string.cd_layered_relax_collapse)
  } else {
    stringResource(R.string.cd_layered_relax_expand)
  }
  val deltaDrafts = androidx.compose.runtime.remember { mutableStateListOf<String>() }
  val tauDrafts = androidx.compose.runtime.remember { mutableStateListOf<String>() }

  LaunchedEffect(uiState.layers.size) {
    if (deltaDrafts.size != uiState.layers.size) {
      deltaDrafts.clear()
      tauDrafts.clear()
      repeat(uiState.layers.size) {
        deltaDrafts.add("0.15")
        tauDrafts.add("0.0005")
      }
    }
  }

  val totalMechanisms = uiState.layerRelaxationMechanisms.sumOf { it.size }
  val anyActive = uiState.layerRelaxationMechanisms.any { list -> list.any { it.strength > 0.0 } }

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
        border = BorderStroke(1.dp, if (expanded) relaxAccent else LabTokens.colors.borderSubtle),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = cdExpand }
          .testTag("layered_relax_toggle"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.layered_relax_title),
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = if (expanded) relaxAccent else LabTextPrimary,
            )
            Text(
              text = if (anyActive) {
                "$totalMechanisms active mechanism${if (totalMechanisms == 1) "" else "s"} across layers"
              } else {
                "All layers lossless (0 active mechanisms)"
              },
              style = MonoReadoutStyle.copy(fontSize = 9.sp),
              color = if (anyActive) LabCoral else LabTextMuted,
            )
          }
          Text(
            text = if (expanded) "Hide ▲" else "Show ▼",
            style = MonoReadoutStyle.copy(fontSize = 11.sp),
            color = relaxAccent,
          )
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("layered_relax_content"),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "Convention: e^{+jωt}. Each layer uses ρ and relaxed sound speed c₀ from its duct definition. Outer layers (first & last) are semi-infinite reference media with no finite propagation thickness.",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = LabTextMuted,
          )

          uiState.relaxationErrorMessage?.let { err ->
            Surface(
              color = LabDanger.copy(alpha = 0.14f),
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.55f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("layered_relax_error_banner"),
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
            val roleLabel = if (isOuter) {
              "Semi-infinite outer reference medium (no finite thickness)"
            } else {
              String.format(Locale.US, "Interior layer (L = %.3f m)", layer.cellCount * uiState.dx)
            }
            val mechanisms = uiState.layerRelaxationMechanisms.getOrNull(idx).orEmpty()
            val hasPositiveStrength = mechanisms.any { it.strength > 0.0 }

            Surface(
              color = LabSurfaceElevated,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(
                1.dp,
                if (hasPositiveStrength) LabCoral.copy(alpha = 0.55f) else LabBorderSubtle,
              ),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("layered_relax_l${idx}_card"),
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
                    color = relaxAccent,
                  )
                  Text(
                    text = String.format(Locale.US, "ρ=%.3g kg/m³, c₀=%.1f m/s", layer.densityKgPerM3, layer.soundSpeedMPerS),
                    style = MonoReadoutStyle.copy(fontSize = 9.sp),
                    color = LabTextSecondary,
                    modifier = Modifier.testTag("layered_relax_l${idx}_medium"),
                  )
                }

                Text(
                  text = roleLabel,
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                  color = LabTextMuted,
                  modifier = Modifier.testTag("layered_relax_l${idx}_role"),
                )

                if (mechanisms.isEmpty()) {
                  Text(
                    text = stringResource(R.string.layered_relax_no_mechanisms),
                    style = MonoReadoutStyle.copy(fontSize = 10.sp),
                    color = LabEmerald,
                    modifier = Modifier.testTag("layered_relax_l${idx}_status"),
                  )
                } else {
                  mechanisms.forEachIndexed { mIdx, mech ->
                    Surface(
                      color = LabSurface,
                      shape = RoundedCornerShape(8.dp),
                      border = BorderStroke(1.dp, LabBorderSubtle),
                      modifier = Modifier
                        .fillMaxWidth()
                        .testTag("layered_relax_l${idx}_mech_$mIdx"),
                    ) {
                      Row(
                        modifier = Modifier
                          .fillMaxWidth()
                          .padding(start = 8.dp, top = 2.dp, bottom = 2.dp, end = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Column(modifier = Modifier.weight(1f)) {
                          Text(
                            text = String.format(
                              Locale.US,
                              "#%d: Δ=%.4g • τ=%.4g s",
                              mIdx + 1,
                              mech.strength,
                              mech.relaxationTimeSeconds,
                            ),
                            style = MonoReadoutStyle.copy(fontSize = 10.sp),
                            color = if (mech.strength > 0.0) LabTextPrimary else LabTextMuted,
                          )
                          Text(
                            text = String.format(Locale.US, "Transition fᵢ ≈ %.1f Hz", mech.characteristicFrequencyHz),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = LabTextMuted,
                          )
                        }
                        IconButton(
                          onClick = { onRemoveMechanism(idx, mIdx) },
                          modifier = Modifier.testTag("layered_relax_l${idx}_mech_${mIdx}_remove"),
                        ) {
                          Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "${stringResource(R.string.cd_layered_relax_remove_mech)} ${mIdx + 1} from Layer ${idx + 1}",
                            tint = LabDanger,
                          )
                        }
                      }
                    }
                  }
                }

                if (idx < deltaDrafts.size && idx < tauDrafts.size) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    OutlinedTextField(
                      value = deltaDrafts[idx],
                      onValueChange = { deltaDrafts[idx] = it },
                      label = { Text("Δ (≥ 0)", fontSize = 9.sp) },
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                      singleLine = true,
                      modifier = Modifier
                        .weight(1f)
                        .testTag("layered_relax_l${idx}_add_delta_input"),
                    )
                    OutlinedTextField(
                      value = tauDrafts[idx],
                      onValueChange = { tauDrafts[idx] = it },
                      label = { Text("τ (s, > 0)", fontSize = 9.sp) },
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                      singleLine = true,
                      modifier = Modifier
                        .weight(1f)
                        .testTag("layered_relax_l${idx}_add_tau_input"),
                    )
                  }

                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    OutlinedButton(
                      onClick = {
                        val delta = deltaDrafts[idx].trim().toDoubleOrNull()
                        val tau = tauDrafts[idx].trim().toDoubleOrNull()
                        if (delta == null || !delta.isFinite() || tau == null || !tau.isFinite()) {
                          onInvalidInput("Layer ${idx + 1}: enter valid finite Δ (≥ 0) and τ (> 0 s).")
                        } else {
                          onAddMechanism(idx, delta, tau)
                        }
                      },
                      border = BorderStroke(1.dp, relaxAccent.copy(alpha = 0.65f)),
                      modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("layered_relax_l${idx}_add_button"),
                    ) {
                      Text(
                        text = stringResource(R.string.layered_relax_add_mechanism),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = relaxAccent,
                      )
                    }
                    if (mechanisms.isNotEmpty()) {
                      OutlinedButton(
                        onClick = { onClearLayer(idx) },
                        border = BorderStroke(1.dp, LabBorderSubtle),
                        modifier = Modifier
                          .heightIn(min = 48.dp)
                          .testTag("layered_relax_l${idx}_clear_button"),
                      ) {
                        Text(
                          text = stringResource(R.string.layered_relax_clear_layer, idx + 1),
                          style = MaterialTheme.typography.labelSmall,
                          color = LabTextSecondary,
                        )
                      }
                    }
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
              .testTag("layered_relax_reset_all_button"),
          ) {
            Text(stringResource(R.string.layered_relax_reset_all), color = LabTextPrimary)
          }
        }
      }
    }
  }
}

/**
 * Results, graphs, and frequency inspector for Stage 6W+6X causal relaxation sweeps.
 * Clearly separates pressure-amplitude coefficients, energy fractions, raw reference residual `A_E`,
 * and physical interior energy dissipation `interiorEnergyAbsorption`.
 */
@Composable
fun LayeredDispersiveFrequencyResultsSection(
  sweep: DispersiveLayeredSweepResult,
  inspectedIndex: Int,
  onInspectedIndexChange: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (sweep.samples.isEmpty()) return
  val safeIdx = inspectedIndex.coerceIn(sweep.samples.indices)
  val sample = sweep.samples[safeIdx]
  val hasLossyIncidentOuter = abs(sample.incidentSusceptance) > 0.0

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    LayeredDispersiveFrequencyResponseGraphs(
      sweep = sweep,
      inspectedIndex = safeIdx,
    )

    if (sweep.samples.size > 1) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = String.format(Locale.US, "Inspect: %.1f Hz", sample.frequencyHz),
          style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
          color = relaxAccent,
        )
        Slider(
          value = safeIdx.toFloat(),
          onValueChange = { onInspectedIndexChange(it.toInt().coerceIn(sweep.samples.indices)) },
          valueRange = 0f..sweep.samples.lastIndex.toFloat(),
          colors = SliderDefaults.colors(thumbColor = relaxAccent, activeTrackColor = relaxAccent),
          modifier = Modifier
            .weight(1f)
            .testTag("layered_freq_inspect_slider"),
        )
      }
    }

    HorizontalDivider(color = LabTokens.colors.borderSubtle)
    Text(
      text = "Pressure-Amplitude Coefficients (dimensionless, complex)",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
      color = relaxAccent,
    )
    DispersiveMetricRow(
      label = "Pressure reflection |Rₚ| (∠Rₚ)",
      value = String.format(Locale.US, "%.4f (%+.2f rad)", sample.reflectionMagnitude, sample.reflectionPhaseRad),
      valueColor = LabAmber,
      valueTag = "layered_freq_rp_readout",
    )
    DispersiveMetricRow(
      label = "Complex Rₚ (Re + j Im)",
      value = formatComplex(sample.reflectionCoefficient),
      valueColor = LabTextSecondary,
      valueTag = "layered_freq_rp_complex_readout",
    )
    DispersiveMetricRow(
      label = "Pressure transmission |Tₚ| (∠Tₚ)",
      value = String.format(Locale.US, "%.4f (%+.2f rad)", sample.transmissionMagnitude, sample.transmissionPhaseRad),
      valueColor = LabCyan,
      valueTag = "layered_freq_tp_readout",
    )
    DispersiveMetricRow(
      label = "Complex Tₚ (Re + j Im)",
      value = formatComplex(sample.transmissionCoefficient),
      valueColor = LabTextSecondary,
      valueTag = "layered_freq_tp_complex_readout",
    )

    HorizontalDivider(color = LabBorderSubtle)
    Text(
      text = "Energy Fractions & Dissipation Accounting",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
      color = LabTextPrimary,
    )
    DispersiveMetricRow(
      label = "Reflected energy R_E",
      value = String.format(Locale.US, "%.2f%% (%.4f)", sample.energyReflection * 100.0, sample.energyReflection),
      valueColor = LabAmber,
      valueTag = "layered_freq_re_readout",
    )
    DispersiveMetricRow(
      label = "Transmitted energy T_E",
      value = String.format(Locale.US, "%.2f%% (%.4f)", sample.energyTransmission * 100.0, sample.energyTransmission),
      valueColor = LabEmerald,
      valueTag = "layered_freq_te_readout",
    )
    DispersiveMetricRow(
      label = "Reference residual A_E = 1−R_E−T_E (unclamped)",
      value = String.format(Locale.US, "%+.2f%% (%+.4f)", sample.energyAbsorption * 100.0, sample.energyAbsorption),
      valueColor = LabCoral,
      valueTag = "layered_freq_ae_readout",
    )
    DispersiveMetricRow(
      label = "Physical interior dissipation",
      value = String.format(Locale.US, "%.2f%% (%.4f)", sample.interiorEnergyAbsorption * 100.0, sample.interiorEnergyAbsorption),
      valueColor = LabCyan,
      valueTag = "layered_freq_interior_ae_readout",
    )
    if (hasLossyIncidentOuter) {
      DispersiveMetricRow(
        label = "Incident/reflected flux cross-term",
        value = String.format(Locale.US, "%+.4f", sample.incidentReflectedFluxCrossTerm),
        valueColor = LabAmber,
        valueTag = "layered_freq_cross_term_readout",
      )
      Text(
        text = "Incident outer medium is lossy (B_in ≠ 0): raw A_E = 1 − R_E − T_E includes interference flux at the entrance plane and may be negative. Physical interior dissipation = A_E + 2(B_in/G_in)Im(r) ≥ 0.",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
        color = LabAmber,
        modifier = Modifier.testTag("layered_freq_lossy_outer_note"),
      )
    }
    DispersiveMetricRow(
      label = "Energy balance (R_E+T_E+A_E−1)",
      value = String.format(Locale.US, "%+.2e", sample.energyBalanceResidual),
    )

    HorizontalDivider(color = LabBorderSubtle)
    Text(
      text = "Per-Layer Response at ${String.format(Locale.US, "%.1f", sample.frequencyHz)} Hz",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
      color = LabTextSecondary,
    )
    sample.layerSamples.forEachIndexed { idx, ls ->
      val isOuter = idx == 0 || idx == sample.layerSamples.lastIndex
      val roleSuffix = if (isOuter) " (semi-inf ref)" else ""
      Text(
        text = "L${idx + 1} (${ls.label})$roleSuffix",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
        color = LabTextPrimary,
      )
      DispersiveMetricRow(
        label = "  α_${idx + 1}(f)",
        value = String.format(Locale.US, "%.4f Np/m", ls.attenuationNpPerM),
        valueColor = if (ls.attenuationNpPerM > 0.0) LabCoral else LabTextSecondary,
        valueTag = "layered_freq_layer_${idx}_alpha_readout",
      )
      DispersiveMetricRow(
        label = "  cₚ_${idx + 1}(f)",
        value = String.format(Locale.US, "%.2f m/s", ls.phaseVelocityMPerS),
        valueColor = LabCyan,
        valueTag = "layered_freq_layer_${idx}_cp_readout",
      )
    }

    HorizontalDivider(color = LabBorderSubtle)
    DispersiveMetricRow(
      "Sampled max |Tₚ|",
      String.format(Locale.US, "%.4f @ %.1f Hz", sweep.maxTransmissionSample.transmissionMagnitude, sweep.maxTransmissionSample.frequencyHz),
    )
    DispersiveMetricRow(
      "Sampled min |Tₚ|",
      String.format(Locale.US, "%.4f @ %.1f Hz", sweep.minTransmissionSample.transmissionMagnitude, sweep.minTransmissionSample.frequencyHz),
    )
    DispersiveMetricRow(
      "Sampled max A_E",
      String.format(Locale.US, "%+.2f%% @ %.1f Hz", sweep.maxAbsorptionSample.energyAbsorption * 100.0, sweep.maxAbsorptionSample.frequencyHz),
      valueColor = LabCoral,
    )
    DispersiveMetricRow("Max |R_E + T_E + A_E − 1|", String.format(Locale.US, "%.2e", sweep.maxEnergyBalanceResidual))
    Text(
      text = "Steady-state frequency-domain analysis only (e^{+jωt}). Causal relaxation dispersion and attenuation are NOT simulated by the time-domain acoustic wave duct. Listed extrema are sampled grid points.",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
      color = LabTextMuted,
      modifier = Modifier.testTag("layered_disp_freq_domain_disclaimer"),
    )
  }
}

private fun formatComplex(z: ComplexNumber): String {
  val sign = if (z.imag >= 0.0) "+" else "−"
  return String.format(Locale.US, "%.4f %s j%.4f", z.real, sign, abs(z.imag))
}

@Composable
private fun ModeChoiceChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = LabTokens.shapes.control,
    color = if (selected) relaxAccentContainer else LabTokens.colors.surfaceElevated,
    border = BorderStroke(1.dp, if (selected) relaxAccent else LabTokens.colors.borderSubtle),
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
        color = if (selected) relaxAccent else LabTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun DispersiveMetricRow(
  label: String,
  value: String,
  valueColor: Color = LabTextPrimary,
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
