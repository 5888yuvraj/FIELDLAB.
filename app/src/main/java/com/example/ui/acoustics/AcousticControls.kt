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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.physics.acoustics.AcousticEndCondition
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
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale

private val acousticsAccent: Color
  @Composable get() = LabTokens.colors.branches.accentFor(LabBranchId.ACOUSTICS)

private val acousticsAccentContainer: Color
  @Composable get() = acousticsAccent.copy(alpha = 0.16f)

@Composable
fun AcousticPlaybackCard(
  uiState: AcousticUiState,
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
            AcousticPlaybackState.READY -> acousticsAccentContainer
          },
          shape = RoundedCornerShape(8.dp),
        ) {
          Text(
            text = uiState.playbackState.label,
            style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = when (uiState.playbackState) {
              AcousticPlaybackState.RUNNING -> LabEmerald
              AcousticPlaybackState.PAUSED -> LabAmber
              AcousticPlaybackState.READY -> acousticsAccent
            },
            modifier = Modifier
              .padding(horizontal = 8.dp, vertical = 4.dp)
              .testTag("acoustic_playback_state"),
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
              colors = ButtonDefaults.buttonColors(containerColor = acousticsAccent, contentColor = LabOnAccent),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("acoustic_start_button"),
            ) { Text("Start") }
          }
          AcousticPlaybackState.RUNNING -> {
            Button(
              onClick = onPause,
              colors = ButtonDefaults.buttonColors(containerColor = LabAmber, contentColor = LabOnAccent),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("acoustic_pause_button"),
            ) { Text("Pause") }
          }
          AcousticPlaybackState.PAUSED -> {
            Button(
              onClick = onResume,
              colors = ButtonDefaults.buttonColors(containerColor = LabEmerald, contentColor = LabOnAccent),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("acoustic_resume_button"),
            ) { Text("Resume") }
          }
        }
        OutlinedButton(
          onClick = onReset,
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("acoustic_reset_button"),
        ) {
          Text("Reset", color = LabTextPrimary)
        }
      }

      uiState.numericalWarning?.let { warning ->
        Surface(
          color = LabAmber.copy(alpha = 0.14f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, LabAmber.copy(alpha = 0.6f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("acoustic_numerical_warning"),
        ) {
          Text(
            text = warning,
            style = MaterialTheme.typography.bodySmall,
            color = LabAmber,
            modifier = Modifier.padding(10.dp),
          )
        }
      }

      uiState.errorMessage?.let { err ->
        Surface(
          color = LabDanger.copy(alpha = 0.14f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, LabDanger.copy(alpha = 0.6f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("acoustic_error_banner"),
        ) {
          Text(
            text = err,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(10.dp),
          )
        }
      }
    }
  }
}

@Composable
fun AcousticBoundarySelectorCard(
  uiState: AcousticUiState,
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
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.acoustics_section_boundaries),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = LabTextPrimary,
      )

      Text(
        text = "Left endpoint (x = 0)",
        style = MaterialTheme.typography.labelMedium,
        color = LabTextSecondary,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OptionChip(
          label = "Rigid",
          selected = uiState.boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED,
          onClick = { onSelectLeft(AcousticEndCondition.RIGID_CLOSED) },
          testTag = "acoustic_left_rigid",
          modifier = Modifier.weight(1f),
        )
        OptionChip(
          label = "Ideal Open",
          selected = uiState.boundaryConditions.left == AcousticEndCondition.OPEN_PRESSURE_RELEASE,
          onClick = { onSelectLeft(AcousticEndCondition.OPEN_PRESSURE_RELEASE) },
          testTag = "acoustic_left_open",
          modifier = Modifier.weight(1f),
        )
      }

      Text(
        text = "Right endpoint (x = L)",
        style = MaterialTheme.typography.labelMedium,
        color = LabTextSecondary,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OptionChip(
          label = "Rigid",
          selected = uiState.boundaryConditions.right == AcousticEndCondition.RIGID_CLOSED,
          onClick = { onSelectRight(AcousticEndCondition.RIGID_CLOSED) },
          testTag = "acoustic_right_rigid",
          modifier = Modifier.weight(1f),
        )
        OptionChip(
          label = "Ideal Open",
          selected = uiState.boundaryConditions.right == AcousticEndCondition.OPEN_PRESSURE_RELEASE,
          onClick = { onSelectRight(AcousticEndCondition.OPEN_PRESSURE_RELEASE) },
          testTag = "acoustic_right_open",
          modifier = Modifier.weight(1f),
        )
      }

      HorizontalDivider(color = LabBorderSubtle)
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Endpoint", style = MaterialTheme.typography.labelSmall, color = LabTextMuted, modifier = Modifier.weight(1f))
        Text("Pressure Rₚ", style = MaterialTheme.typography.labelSmall, color = LabTextMuted, modifier = Modifier.weight(1f))
        Text("Velocity Rᵤ", style = MaterialTheme.typography.labelSmall, color = LabTextMuted, modifier = Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth()) {
        Text("Rigid (u = 0)", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabTextSecondary, modifier = Modifier.weight(1f))
        Text("Non-inverted (+1)", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabTextSecondary, modifier = Modifier.weight(1f))
        Text("Inverted (−1)", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabTextSecondary, modifier = Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth()) {
        Text("Ideal open (p′ = 0)", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabCyan, modifier = Modifier.weight(1f))
        Text("Inverted (−1)", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabCyan, modifier = Modifier.weight(1f))
        Text("Non-inverted (+1)", style = MonoReadoutStyle.copy(fontSize = 10.sp), color = LabCyan, modifier = Modifier.weight(1f))
      }
    }
  }
}

@Composable
fun AcousticProfileSelectorCard(
  uiState: AcousticUiState,
  onSelectProfile: (AcousticProfileType) -> Unit,
  onPulseAmplitudeChange: (Double) -> Unit,
  onPulseCenterFractionChange: (Double) -> Unit,
  onPulseWidthChange: (Double) -> Unit,
  onPulseDirectionChange: (AcousticPropagationDirection) -> Unit,
  onModeNumberChange: (Int) -> Unit,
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
      Text(
        text = stringResource(R.string.acoustics_section_profile),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = LabTextPrimary,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        OptionChip(
          label = "Equilibrium",
          selected = uiState.profileType == AcousticProfileType.EQUILIBRIUM,
          onClick = { onSelectProfile(AcousticProfileType.EQUILIBRIUM) },
          testTag = "acoustic_profile_equilibrium",
          modifier = Modifier.weight(1f),
        )
        OptionChip(
          label = "Pulse",
          selected = uiState.profileType == AcousticProfileType.GAUSSIAN_PULSE,
          onClick = { onSelectProfile(AcousticProfileType.GAUSSIAN_PULSE) },
          testTag = "acoustic_profile_gaussian",
          modifier = Modifier.weight(1f),
        )
        OptionChip(
          label = "Normal Mode",
          selected = uiState.profileType == AcousticProfileType.NORMAL_MODE,
          onClick = { onSelectProfile(AcousticProfileType.NORMAL_MODE) },
          testTag = "acoustic_profile_mode",
          modifier = Modifier.weight(1f),
        )
      }

      when (uiState.profileType) {
        AcousticProfileType.EQUILIBRIUM -> {
          Text(
            text = "Uniform equilibrium state: p′(x, 0) = 0 Pa and u(x, 0) = 0 m/s everywhere.",
            style = MaterialTheme.typography.bodySmall,
            color = LabTextSecondary,
          )
        }

        AcousticProfileType.GAUSSIAN_PULSE -> {
          Text(
            text = "Propagation direction (via u = ±p′ / Z₀)",
            style = MaterialTheme.typography.labelMedium,
            color = LabTextSecondary,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OptionChip(
              label = "Left (−x)",
              selected = uiState.pulseDirection == AcousticPropagationDirection.LEFT,
              onClick = { onPulseDirectionChange(AcousticPropagationDirection.LEFT) },
              testTag = "acoustic_dir_left",
              modifier = Modifier.weight(1f),
            )
            OptionChip(
              label = "Right (+x)",
              selected = uiState.pulseDirection == AcousticPropagationDirection.RIGHT,
              onClick = { onPulseDirectionChange(AcousticPropagationDirection.RIGHT) },
              testTag = "acoustic_dir_right",
              modifier = Modifier.weight(1f),
            )
          }

          LabeledSlider(
            label = "Signed amplitude Aₚ",
            valueText = String.format(Locale.US, "%+.1f Pa", uiState.pulseAmplitudePa),
            value = uiState.pulseAmplitudePa.toFloat(),
            valueRange = AcousticControlRanges.MIN_PULSE_AMPLITUDE_PA.toFloat()..AcousticControlRanges.MAX_PULSE_AMPLITUDE_PA.toFloat(),
            onValueChange = { onPulseAmplitudeChange(it.toDouble()) },
            testTag = "acoustic_pulse_amplitude_slider",
          )
          LabeledSlider(
            label = "Pulse center x₀",
            valueText = String.format(Locale.US, "%.2f m", uiState.pulseCenterMeters),
            value = uiState.pulseCenterFraction.toFloat(),
            valueRange = AcousticControlRanges.MIN_CENTER_FRACTION.toFloat()..AcousticControlRanges.MAX_CENTER_FRACTION.toFloat(),
            onValueChange = { onPulseCenterFractionChange(it.toDouble()) },
            testTag = "acoustic_pulse_center_slider",
          )
          val minW = uiState.dx.coerceAtLeast(0.01)
          val maxW = AcousticControlRanges.MAX_PULSE_WIDTH_M.coerceAtLeast(minW * 2.0)
          LabeledSlider(
            label = "Gaussian width σ (≥ Δx)",
            valueText = String.format(Locale.US, "%.3f m", uiState.pulseWidthMeters),
            value = uiState.pulseWidthMeters.toFloat().coerceIn(minW.toFloat(), maxW.toFloat()),
            valueRange = minW.toFloat()..maxW.toFloat(),
            onValueChange = { onPulseWidthChange(it.toDouble()) },
            testTag = "acoustic_pulse_width_slider",
          )
        }

        AcousticProfileType.NORMAL_MODE -> {
          val range = uiState.validModeRange
          val desc = uiState.selectedModeDescriptor
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedButton(
              onClick = { onModeNumberChange((uiState.modeNumber - 1).coerceIn(range)) },
              enabled = uiState.modeNumber > range.first,
              border = BorderStroke(1.dp, LabBorderSubtle),
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("acoustic_mode_prev"),
            ) { Text("−", color = LabTextPrimary) }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = "Mode n = ${uiState.modeNumber}",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = acousticsAccent,
                modifier = Modifier.testTag("acoustic_mode_label"),
              )
              Text(
                text = "Valid range: ${range.first}..${range.last}",
                style = MonoReadoutStyle.copy(fontSize = 10.sp),
                color = LabTextMuted,
              )
            }
            OutlinedButton(
              onClick = { onModeNumberChange((uiState.modeNumber + 1).coerceIn(range)) },
              enabled = uiState.modeNumber < range.last,
              border = BorderStroke(1.dp, LabBorderSubtle),
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("acoustic_mode_next"),
            ) { Text("+", color = LabTextPrimary) }
          }

          LabeledSlider(
            label = "Mode pressure amplitude Aₚ",
            valueText = String.format(Locale.US, "%+.1f Pa", uiState.pulseAmplitudePa),
            value = uiState.pulseAmplitudePa.toFloat(),
            valueRange = AcousticControlRanges.MIN_PULSE_AMPLITUDE_PA.toFloat()..AcousticControlRanges.MAX_PULSE_AMPLITUDE_PA.toFloat(),
            onValueChange = { onPulseAmplitudeChange(it.toDouble()) },
            testTag = "acoustic_mode_amplitude_slider",
          )

          if (desc != null) {
            if (desc.isStaticUniformMode) {
              Surface(
                color = acousticsAccentContainer.copy(alpha = 0.7f),
                shape = LabTokens.shapes.control,
                border = BorderStroke(1.dp, acousticsAccent.copy(alpha = 0.5f)),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("acoustic_static_mode_notice"),
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = "Static Uniform Pressure Mode (n = 0)",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = acousticsAccent,
                  )
                  Text(
                    text = "ω₀ = 0 rad/s • f₀ = 0 Hz • Period: none (no finite oscillation period). Not an oscillatory acoustic harmonic; pressure is uniform and velocity is zero.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LabTextSecondary,
                  )
                }
              }
            } else {
              MeasurementRow("Discrete ωₙ", String.format(Locale.US, "%.2f rad/s", desc.angularFrequencyRadS))
              MeasurementRow("Frequency fₙ", String.format(Locale.US, "%.2f Hz", desc.frequencyHz))
              MeasurementRow("Period Tₙ", desc.periodSeconds?.let { String.format(Locale.US, "%.5f s", it) } ?: "—")
            }

            val isLeftRigid = uiState.boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED
            val pShape = if (isLeftRigid) "pᵢ ∝ cos(qₙ(i + ½))" else "pᵢ ∝ sin(qₙ(i + ½))"
            val uShape = if (isLeftRigid) "uⱼ ∝ sin(qₙj)" else "uⱼ ∝ cos(qₙj)"
            Text(
              text = "Shapes: $pShape • $uShape",
              style = MonoReadoutStyle.copy(fontSize = 10.sp),
              color = LabTextMuted,
            )
          }
        }
      }
    }
  }
}

@Composable
fun AcousticMediumControlsCard(
  uiState: AcousticUiState,
  onApplyPreset: (AcousticMediumPreset) -> Unit,
  onApplyCellCount: (Int) -> Unit,
  onApplyCustom: (density: Double, speed: Double, length: Double, area: Double, cells: Int) -> Unit,
  onInvalidInput: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var rhoText by remember { mutableStateOf(formatPlain(uiState.densityKgPerM3)) }
  var cText by remember { mutableStateOf(formatPlain(uiState.soundSpeedMPerS)) }
  var lText by remember { mutableStateOf(formatPlain(uiState.lengthMeters)) }
  var aText by remember { mutableStateOf(formatPlain(uiState.crossSectionAreaM2)) }
  var nText by remember { mutableStateOf(uiState.cellCount.toString()) }

  LaunchedEffect(
    uiState.densityKgPerM3,
    uiState.soundSpeedMPerS,
    uiState.lengthMeters,
    uiState.crossSectionAreaM2,
    uiState.cellCount,
  ) {
    rhoText = formatPlain(uiState.densityKgPerM3)
    cText = formatPlain(uiState.soundSpeedMPerS)
    lText = formatPlain(uiState.lengthMeters)
    aText = formatPlain(uiState.crossSectionAreaM2)
    nText = uiState.cellCount.toString()
  }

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
      Text(
        text = stringResource(R.string.acoustics_section_medium),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = LabTextPrimary,
      )
      Text(
        text = stringResource(R.string.acoustics_medium_example_note),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
        color = LabTextMuted,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        AcousticControlRanges.MEDIUM_PRESETS.forEachIndexed { idx, preset ->
          OptionChip(
            label = preset.label.substringBefore(" "),
            selected = kotlin.math.abs(uiState.densityKgPerM3 - preset.densityKgPerM3) < 1e-6 &&
              kotlin.math.abs(uiState.soundSpeedMPerS - preset.soundSpeedMPerS) < 1e-6,
            onClick = { onApplyPreset(preset) },
            testTag = "acoustic_medium_preset_$idx",
            modifier = Modifier.weight(1f),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        NumericField("ρ₀ (kg/m³)", rhoText, { rhoText = it }, "acoustic_input_density", Modifier.weight(1f))
        NumericField("c (m/s)", cText, { cText = it }, "acoustic_input_speed", Modifier.weight(1f))
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        NumericField("Length L (m)", lText, { lText = it }, "acoustic_input_length", Modifier.weight(1f))
        NumericField("Area A (m²)", aText, { aText = it }, "acoustic_input_area", Modifier.weight(1f))
      }
      NumericField("Pressure cells N", nText, { nText = it }, "acoustic_input_cells", Modifier.fillMaxWidth())

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        AcousticControlRanges.CELL_COUNT_PRESETS.forEach { presetN ->
          OptionChip(
            label = "$presetN",
            selected = uiState.cellCount == presetN,
            onClick = { onApplyCellCount(presetN) },
            testTag = "acoustic_cells_preset_$presetN",
            modifier = Modifier.weight(1f),
          )
        }
      }

      Button(
        onClick = {
          val rho = rhoText.trim().toDoubleOrNull()
          val c = cText.trim().toDoubleOrNull()
          val l = lText.trim().toDoubleOrNull()
          val a = aText.trim().toDoubleOrNull()
          val n = nText.trim().toIntOrNull()
          if (rho == null || c == null || l == null || a == null || n == null) {
            onInvalidInput("Enter valid finite numeric values for ρ₀, c, L, A, and integer N.")
          } else {
            onApplyCustom(rho, c, l, a, n)
          }
        },
        colors = ButtonDefaults.buttonColors(containerColor = acousticsAccent, contentColor = LabOnAccent),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("acoustic_apply_params_button"),
      ) {
        Text("Apply Medium & Duct")
      }

      HorizontalDivider(color = LabBorderSubtle)
      MeasurementRow("Bulk modulus K = ρ₀c²", String.format(Locale.US, "%.4g Pa", uiState.bulkModulusPa))
      MeasurementRow("Impedance Z₀ = ρ₀c", String.format(Locale.US, "%.4g Pa·s/m", uiState.characteristicImpedance))
      MeasurementRow("Spacing Δx = L / N", String.format(Locale.US, "%.5f m", uiState.dx))
    }
  }
}

@Composable
fun AcousticProbeCard(
  uiState: AcousticUiState,
  onProbeNormalizedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val probe = uiState.probe
  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = stringResource(R.string.acoustics_section_probe),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = LabTextPrimary,
      )
      LabeledSlider(
        label = "Probe position",
        valueText = String.format(Locale.US, "%.3f m (%.0f%%)", probe.requestedPositionMeters, probe.normalizedPosition * 100.0),
        value = probe.normalizedPosition.toFloat(),
        valueRange = 0f..1f,
        onValueChange = { onProbeNormalizedChange(it.toDouble()) },
        testTag = "acoustic_probe_slider",
      )
      MeasurementRow(
        "Pressure cell #${probe.pressureCellIndex} (xᵢ=${formatShort(probe.pressureCellPositionMeters)} m)",
        String.format(Locale.US, "%+.3f Pa", probe.pressurePa),
        valueColor = LabCoral,
      )
      MeasurementRow(
        "Velocity face #${probe.velocityFaceIndex} (xⱼ=${formatShort(probe.velocityFacePositionMeters)} m)",
        String.format(Locale.US, "%+.5f m/s", probe.velocityMPerS),
        valueColor = LabEmerald,
      )
      MeasurementRow(
        "Energy density eᵢ",
        String.format(Locale.US, "%.4g J/m³", probe.energyDensityJPerM3),
      )
      MeasurementRow(
        "Face intensity Iⱼ",
        String.format(Locale.US, "%+.4g W/m²", probe.intensityWPerM2),
      )
      MeasurementRow(
        "Face power Pⱼ = A·Iⱼ",
        String.format(Locale.US, "%+.4g W (%s)", probe.powerWatts, probe.directionLabel),
        valueColor = LabCyan,
      )
    }
  }
}

@Composable
fun AcousticMeasurementsCard(
  uiState: AcousticUiState,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("acoustic_measurements_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Text(
        text = stringResource(R.string.acoustics_section_measurements),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = LabTextPrimary,
      )
      Text(
        text = stringResource(R.string.acoustics_pressure_atm_note),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
        color = LabTextMuted,
      )

      SectionMiniTitle("Medium & Numerics")
      MeasurementRow("Density ρ₀", String.format(Locale.US, "%.4g kg/m³", uiState.densityKgPerM3))
      MeasurementRow("Sound speed c", String.format(Locale.US, "%.4g m/s", uiState.soundSpeedMPerS))
      MeasurementRow("Bulk modulus K", String.format(Locale.US, "%.4g Pa", uiState.bulkModulusPa))
      MeasurementRow("Impedance Z₀", String.format(Locale.US, "%.4g Pa·s/m", uiState.characteristicImpedance))
      MeasurementRow("Duct L × A", String.format(Locale.US, "%.2f m × %.4g m²", uiState.lengthMeters, uiState.crossSectionAreaM2))
      MeasurementRow("Grid N / Δx", String.format(Locale.US, "%d cells / %.5f m", uiState.cellCount, uiState.dx))
      MeasurementRow("Time t", String.format(Locale.US, "%.5f s (steps: %d)", uiState.simulationTime, uiState.stepCount))
      MeasurementRow("Last CFL / Substeps", String.format(Locale.US, "%.4f / %d", uiState.lastCourantNumber, uiState.lastSubsteps))

      HorizontalDivider(color = LabBorderSubtle, modifier = Modifier.padding(vertical = 2.dp))
      SectionMiniTitle("Pressure & Particle Motion")
      MeasurementRow("Max |p′|", String.format(Locale.US, "%.3f Pa", uiState.maxAbsPressurePa), LabCoral)
      MeasurementRow("Min p′ / Max p′", String.format(Locale.US, "%+.2f / %+.2f Pa", uiState.minPressurePa, uiState.maxPressurePa))
      MeasurementRow("Max |u|", String.format(Locale.US, "%.5f m/s", uiState.maxAbsVelocityMPerS), LabEmerald)

      HorizontalDivider(color = LabBorderSubtle, modifier = Modifier.padding(vertical = 2.dp))
      SectionMiniTitle("Acoustic Energy (J)")
      MeasurementRow("Potential E_P", String.format(Locale.US, "%.5g J", uiState.energy.potentialEnergy))
      MeasurementRow("Kinetic E_K", String.format(Locale.US, "%.5g J", uiState.energy.kineticEnergy))
      MeasurementRow("Total E", String.format(Locale.US, "%.5g J", uiState.energy.totalEnergy), LabCyan)
      MeasurementRow("Initial E₀", String.format(Locale.US, "%.5g J", uiState.initialTotalEnergy))
      MeasurementRow("Relative ΔE / E₀", String.format(Locale.US, "%+.4f%%", uiState.relativeEnergyDrift * 100.0))
    }
  }
}

@Composable
fun AcousticEducationCard(
  expanded: Boolean,
  onToggle: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val toggleCd = if (expanded) {
    stringResource(R.string.cd_acoustics_edu_collapse)
  } else {
    stringResource(R.string.cd_acoustics_edu_expand)
  }
  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Surface(
        onClick = onToggle,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = toggleCd }
          .testTag("acoustic_education_toggle"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.acoustics_edu_title),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = LabTextPrimary,
          )
          Text(
            text = if (expanded) "Hide" else "Show",
            style = MonoReadoutStyle.copy(fontSize = 11.sp),
            color = acousticsAccent,
          )
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
            .testTag("acoustic_education_content"),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          EduBullet("1. Longitudinal wave", "Sound propagates through coupled compression and rarefaction parallel to the duct axis.")
          EduBullet("2. p′ vs u", "Pressure perturbation p′ (Pa) is a scalar departure from equilibrium; particle velocity u (m/s) is the longitudinal velocity of fluid parcels.")
          EduBullet("3. Governing equations", "∂p′/∂t = −K ∂u/∂x and ∂u/∂t = −(1/ρ₀) ∂p′/∂x on a staggered grid.")
          EduBullet("4. Wave speed & medium", "Speed c (m/s) depends on the medium’s stiffness and inertia; different gases and liquids propagate sound at distinct speeds.")
          EduBullet("5. Bulk modulus & density", "K = ρ₀ c² (Pa) measures resistance to uniform compression for equilibrium density ρ₀ (kg/m³).")
          EduBullet("6. Characteristic impedance", "Z₀ = ρ₀ c (Pa·s/m) relates pressure and velocity in a progressive plane wave: u = ±p′ / Z₀.")
          EduBullet("7. Boundary reflections", "Rigid end (u = 0): Rₚ = +1, Rᵤ = −1. Ideal open end (p′ = 0): Rₚ = −1, Rᵤ = +1.")
          EduBullet("8. Energy & intensity", "e = p′²/(2K) + ½ρ₀u² (J/m³), I = p′u (W/m²), and duct power P = A·I (W).")
          EduBullet("9. Linear lossless model", "Assumes small-amplitude perturbations with no shock waves, viscosity, thermal damping, or turbulence.")
          EduBullet("10. Ideal open-end limit", "Real open pipes radiate energy and exhibit end corrections; this ideal p′ = 0 boundary reflects completely with zero net energy flux.")
        }
      }
    }
  }
}

@Composable
private fun OptionChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = LabTokens.shapes.control,
    color = if (selected) acousticsAccentContainer else LabTokens.colors.surfaceElevated,
    border = BorderStroke(1.dp, if (selected) acousticsAccent else LabTokens.colors.borderSubtle),
    modifier = modifier
      .heightIn(min = 48.dp)
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium.copy(
          fontSize = 11.sp,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) acousticsAccent else LabTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun LabeledSlider(
  label: String,
  valueText: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  testTag: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.labelMedium, color = LabTextSecondary)
      Text(valueText, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = LabTextPrimary)
    }
    Slider(
      value = value.coerceIn(valueRange.start, valueRange.endInclusive),
      onValueChange = onValueChange,
      valueRange = valueRange,
      colors = SliderDefaults.colors(
        thumbColor = acousticsAccent,
        activeTrackColor = acousticsAccent,
        inactiveTrackColor = LabTokens.colors.borderSubtle,
      ),
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun NumericField(
  label: String,
  value: String,
  onValueChange: (String) -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    textStyle = MonoReadoutStyle.copy(fontSize = 12.sp, color = LabTextPrimary),
    modifier = modifier.testTag(testTag),
  )
}

@Composable
private fun MeasurementRow(
  label: String,
  value: String,
  valueColor: Color = LabTextPrimary,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
      color = LabTextSecondary,
      modifier = Modifier.weight(1f),
    )
    Text(
      text = value,
      style = MonoReadoutStyle.copy(fontSize = 11.sp),
      color = valueColor,
    )
  }
}

@Composable
private fun SectionMiniTitle(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
    color = acousticsAccent,
  )
}

@Composable
private fun EduBullet(title: String, body: String) {
  Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
    Text(title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = LabTextPrimary)
    Text(body, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = LabTextSecondary)
  }
}

private fun formatPlain(value: Double): String =
  if (value == value.toLong().toDouble()) value.toLong().toString() else String.format(Locale.US, "%.4g", value)

private fun formatShort(value: Double): String = String.format(Locale.US, "%.3f", value)
