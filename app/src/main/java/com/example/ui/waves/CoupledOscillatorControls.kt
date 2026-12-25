package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.CoupledOscillatorSnapshot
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

/**
 * Displays complete SI telemetry strictly from Stage 6F [CoupledOscillatorSnapshot], including
 * per-mass kinematics/energies, coupling potential, total energy conservation, and normal-mode frequencies.
 */
@Composable
fun CoupledMeasurementsCard(
  snapshot: CoupledOscillatorSnapshot,
  excitationMode: CoupledExcitationMode,
  modifier: Modifier = Modifier,
) {
  val e = snapshot.energy
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("coupled_measurements_card"),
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
          text = stringResource(R.string.coupled_section_measurements),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Text(
          text = "${excitationMode.label} • t=${formatCoupledSi(snapshot.timeSeconds, 2, "s")}",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabViolet,
          modifier = Modifier.testTag("coupled_excitation_badge"),
        )
      }

      // Mass 1 column | Mass 2 column
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
          Text("MASS 1", style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold), color = LabCyan)
          CoupledMetricCell("x₁", formatCoupledSignedSi(snapshot.displacement1, 3, "m"), LabCyan)
          CoupledMetricCell("v₁", formatCoupledSignedSi(snapshot.velocity1, 3, "m/s"), LabEmerald)
          CoupledMetricCell("KE₁", formatCoupledSi(e.kineticEnergy1, 3, "J"), LabEmerald)
          CoupledMetricCell("PE₁ (outer)", formatCoupledSi(e.potentialEnergy1, 3, "J"), LabCyan)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
          Text("MASS 2", style = MonoReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold), color = LabCoral)
          CoupledMetricCell("x₂", formatCoupledSignedSi(snapshot.displacement2, 3, "m"), LabCoral)
          CoupledMetricCell("v₂", formatCoupledSignedSi(snapshot.velocity2, 3, "m/s"), LabEmerald)
          CoupledMetricCell("KE₂", formatCoupledSi(e.kineticEnergy2, 3, "J"), LabEmerald)
          CoupledMetricCell("PE₂ (outer)", formatCoupledSi(e.potentialEnergy2, 3, "J"), LabCoral)
        }
      }

      // System energy breakdown
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CoupledMetricCell("PE_c (coup)", formatCoupledSi(e.couplingPotentialEnergy, 3, "J"), LabViolet, Modifier.weight(1f))
        CoupledMetricCell("TOTAL KE", formatCoupledSi(e.kineticEnergy, 3, "J"), LabEmerald, Modifier.weight(1f))
        CoupledMetricCell("TOTAL PE", formatCoupledSi(e.potentialEnergy, 3, "J"), LabCyan, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CoupledMetricCell("TOTAL E", formatCoupledSi(e.totalEnergy, 3, "J"), LabTextPrimary, Modifier.weight(1f))
        CoupledMetricCell("INIT E₀", formatCoupledSi(snapshot.initialTotalEnergy, 3, "J"), LabTextSecondary, Modifier.weight(1f))
        CoupledMetricCell("DRIFT (ΔE)", formatCoupledDrift(snapshot.energyDrift), LabTextSecondary, Modifier.weight(1f))
      }

      // Both normal-mode frequencies
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CoupledMetricCell("ω₁ / f₁", String.format(Locale.US, "%.2f / %.2f Hz", snapshot.mode1.angularFrequency, snapshot.mode1.frequencyHz), LabCyan, Modifier.weight(1f))
        CoupledMetricCell("ω₂ / f₂", String.format(Locale.US, "%.2f / %.2f Hz", snapshot.mode2.angularFrequency, snapshot.mode2.frequencyHz), LabViolet, Modifier.weight(1f))
      }
    }
  }
}

@Composable
private fun CoupledMetricCell(
  label: String,
  value: String,
  valueColor: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = LabSurfaceElevated,
    border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.7f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
      verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
      Text(label, style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted, maxLines = 1)
      Text(value, style = MonoReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold), color = valueColor, maxLines = 1)
    }
  }
}

/** Validated parameter sliders for all 9 Stage 6F [com.example.physics.waves.CoupledOscillatorParameters]. */
@Composable
fun CoupledParameterControlsCard(
  uiState: CoupledOscillatorUiState,
  onMass1Change: (Double) -> Unit,
  onMass2Change: (Double) -> Unit,
  onSpring1Change: (Double) -> Unit,
  onSpring2Change: (Double) -> Unit,
  onCouplingChange: (Double) -> Unit,
  onX1Change: (Double) -> Unit,
  onX2Change: (Double) -> Unit,
  onV1Change: (Double) -> Unit,
  onV2Change: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("coupled_parameters_card"),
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
          text = stringResource(R.string.coupled_section_parameters),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
        )
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = LabSurfaceContainer,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          Text(
            text = "VERLET",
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
            .testTag("coupled_error_banner"),
        ) {
          Text(
            text = uiState.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = LabDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      CoupledSlider("Mass 1 (m₁)", String.format(Locale.US, "%.2f kg", uiState.mass1Kg), uiState.mass1Kg.toFloat(),
        CoupledControlRanges.MIN_MASS_KG.toFloat()..CoupledControlRanges.MAX_MASS_KG.toFloat(), LabCyan, "coupled_m1_slider") {
        onMass1Change(roundCoupledTo(it.toDouble(), 0.1))
      }
      CoupledSlider("Mass 2 (m₂)", String.format(Locale.US, "%.2f kg", uiState.mass2Kg), uiState.mass2Kg.toFloat(),
        CoupledControlRanges.MIN_MASS_KG.toFloat()..CoupledControlRanges.MAX_MASS_KG.toFloat(), LabCoral, "coupled_m2_slider") {
        onMass2Change(roundCoupledTo(it.toDouble(), 0.1))
      }
      CoupledSlider("Spring 1 (k₁)", String.format(Locale.US, "%.1f N/m", uiState.spring1NPerM), uiState.spring1NPerM.toFloat(),
        CoupledControlRanges.MIN_SPRING_N_PER_M.toFloat()..CoupledControlRanges.MAX_SPRING_N_PER_M.toFloat(), LabCyan, "coupled_k1_slider") {
        onSpring1Change(roundCoupledTo(it.toDouble(), 1.0))
      }
      CoupledSlider("Spring 2 (k₂)", String.format(Locale.US, "%.1f N/m", uiState.spring2NPerM), uiState.spring2NPerM.toFloat(),
        CoupledControlRanges.MIN_SPRING_N_PER_M.toFloat()..CoupledControlRanges.MAX_SPRING_N_PER_M.toFloat(), LabCoral, "coupled_k2_slider") {
        onSpring2Change(roundCoupledTo(it.toDouble(), 1.0))
      }
      CoupledSlider("Coupling (k_c)", String.format(Locale.US, "%.1f N/m", uiState.couplingNPerM), uiState.couplingNPerM.toFloat(),
        CoupledControlRanges.MIN_COUPLING_N_PER_M.toFloat()..CoupledControlRanges.MAX_COUPLING_N_PER_M.toFloat(), LabViolet, "coupled_kc_slider") {
        onCouplingChange(roundCoupledTo(it.toDouble(), 0.5))
      }
      CoupledSlider("Initial x₁", String.format(Locale.US, "%+.2f m", uiState.initialDisplacement1M), uiState.initialDisplacement1M.toFloat(),
        CoupledControlRanges.MIN_DISPLACEMENT_M.toFloat()..CoupledControlRanges.MAX_DISPLACEMENT_M.toFloat(), LabCyan, "coupled_x1_slider") {
        onX1Change(roundCoupledTo(it.toDouble(), 0.05))
      }
      CoupledSlider("Initial x₂", String.format(Locale.US, "%+.2f m", uiState.initialDisplacement2M), uiState.initialDisplacement2M.toFloat(),
        CoupledControlRanges.MIN_DISPLACEMENT_M.toFloat()..CoupledControlRanges.MAX_DISPLACEMENT_M.toFloat(), LabCoral, "coupled_x2_slider") {
        onX2Change(roundCoupledTo(it.toDouble(), 0.05))
      }
      CoupledSlider("Initial v₁", String.format(Locale.US, "%+.2f m/s", uiState.initialVelocity1MPerS), uiState.initialVelocity1MPerS.toFloat(),
        CoupledControlRanges.MIN_VELOCITY_M_PER_S.toFloat()..CoupledControlRanges.MAX_VELOCITY_M_PER_S.toFloat(), LabCyan, "coupled_v1_slider") {
        onV1Change(roundCoupledTo(it.toDouble(), 0.1))
      }
      CoupledSlider("Initial v₂", String.format(Locale.US, "%+.2f m/s", uiState.initialVelocity2MPerS), uiState.initialVelocity2MPerS.toFloat(),
        CoupledControlRanges.MIN_VELOCITY_M_PER_S.toFloat()..CoupledControlRanges.MAX_VELOCITY_M_PER_S.toFloat(), LabCoral, "coupled_v2_slider") {
        onV2Change(roundCoupledTo(it.toDouble(), 0.1))
      }
    }
  }
}

@Composable
private fun CoupledSlider(
  label: String,
  valueText: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  accentColor: Color,
  testTag: String,
  onValueChange: (Float) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(label, style = MaterialTheme.typography.bodyMedium, color = LabTextSecondary)
      Text(valueText, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = accentColor)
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

private fun formatCoupledSi(value: Double, decimals: Int, unit: String): String {
  if (!value.isFinite()) return "—"
  return String.format(Locale.US, "%.${decimals}f %s", value, unit)
}

private fun formatCoupledSignedSi(value: Double, decimals: Int, unit: String): String {
  if (!value.isFinite()) return "—"
  return String.format(Locale.US, "%+.${decimals}f %s", value, unit)
}

private fun formatCoupledDrift(value: Double): String {
  if (!value.isFinite()) return "—"
  return if (abs(value) < 1e-3 && value != 0.0) {
    String.format(Locale.US, "%+.1e J", value)
  } else {
    String.format(Locale.US, "%+.4f J", value)
  }
}

private fun roundCoupledTo(value: Double, step: Double): Double =
  round(value / step) * step
