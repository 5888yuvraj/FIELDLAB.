package com.example.ui.electrostatics

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.physics.electromagnetism.ElectrostaticsChargeFacade.MaterialClass
import com.example.physics.electromagnetism.ElectrostaticsChargeFacade.TriboelectricPair
import com.example.physics.electromagnetism.ElectrostaticsFieldFacade.DistributionKind
import com.example.physics.electromagnetism.ElectrostaticsFieldFacade.FieldLinePreset
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens

@Composable
fun ElectrostaticsControlsPanel(
  mode: ElectrostaticsMode,
  s: ElectrostaticsUiState,
  accent: Color,
  vm: ElectrostaticsViewModel,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    when (mode) {
      ElectrostaticsMode.ELECTRIC_CHARGE -> {
        ElectroSliderRow("Charge Q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v ->
          vm.update { it.copy(chargeNc = v) }
        }
      }

      ElectrostaticsMode.POSITIVE_NEGATIVE -> {
        ElectroSliderRow("Charge q₁", s.q1Nc, -40.0..40.0, "nC", accent, "electro_slider_q1") { v -> vm.update { it.copy(q1Nc = v) } }
        ElectroSliderRow("Charge q₂", s.q2Nc, -40.0..40.0, "nC", accent, "electro_slider_q2") { v -> vm.update { it.copy(q2Nc = v) } }
        ElectroSliderRow("Distance r", s.distanceM, 0.2..2.5, "m", accent, "electro_slider_r") { v -> vm.update { it.copy(distanceM = v) } }
      }

      ElectrostaticsMode.CHARGE_CONSERVATION -> {
        ElectroSliderRow("Initial q₁", s.q1Nc, -40.0..40.0, "nC", accent, "electro_slider_q1") { v -> vm.update { it.copy(q1Nc = v) } }
        ElectroSliderRow("Initial q₂", s.q2Nc, -40.0..40.0, "nC", accent, "electro_slider_q2") { v -> vm.update { it.copy(q2Nc = v) } }
        ElectroSliderRow("Transfer Δq", s.transferNc, -25.0..25.0, "nC", accent, "electro_slider_dq") { v -> vm.update { it.copy(transferNc = v) } }
      }

      ElectrostaticsMode.CHARGE_QUANTIZATION -> {
        ElectroSliderRow("Multiple q / e", s.quantMultE, -6.0..6.0, "e", accent, "electro_slider_quant_n") { v ->
          vm.update { it.copy(quantMultE = v) }
        }
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(-2.0, 0.0, 1.5, 3.0, 4.0).forEach { n ->
            LabPresetChip(
              label = "%.1fe".format(n),
              selected = kotlin.math.abs(s.quantMultE - n) < 0.05,
              onClick = { vm.update { it.copy(quantMultE = n) } },
              accentColor = accent,
            )
          }
        }
      }

      ElectrostaticsMode.CONDUCTORS_INSULATORS -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          MaterialClass.entries.forEach { mat ->
            LabPresetChip(
              label = mat.label.substringBefore(" ("),
              selected = s.material == mat,
              onClick = { vm.update { it.copy(material = mat) } },
              accentColor = accent,
            )
          }
        }
      }

      ElectrostaticsMode.CHARGING_FRICTION -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          TriboelectricPair.entries.forEach { pair ->
            LabPresetChip(
              label = "${pair.materialA} / ${pair.materialB}",
              selected = s.frictionPair == pair,
              onClick = { vm.update { it.copy(frictionPair = pair) } },
              accentColor = accent,
            )
          }
        }
        ElectroSliderRow("Strokes", s.frictionStrokes.toDouble(), 0.0..20.0, "", accent, "electro_slider_strokes") { v ->
          vm.update { it.copy(frictionStrokes = v.toInt()) }
        }
      }

      ElectrostaticsMode.CHARGING_CONDUCTION -> {
        ElectroSliderRow("Initial q₁", s.q1Nc, -40.0..40.0, "nC", accent, "electro_slider_q1") { v -> vm.update { it.copy(q1Nc = v) } }
        ElectroSliderRow("Initial q₂", s.q2Nc, -40.0..40.0, "nC", accent, "electro_slider_q2") { v -> vm.update { it.copy(q2Nc = v) } }
        ElectroSliderRow("Radius r₁", s.condR1Cm, 2.0..18.0, "cm", accent, "electro_slider_r1") { v -> vm.update { it.copy(condR1Cm = v) } }
        ElectroSliderRow("Radius r₂", s.condR2Cm, 2.0..18.0, "cm", accent, "electro_slider_r2") { v -> vm.update { it.copy(condR2Cm = v) } }
      }

      ElectrostaticsMode.CHARGING_INDUCTION -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          (1..4).forEach { step ->
            LabPresetChip(
              label = "Step $step",
              selected = s.inductionStep == step,
              onClick = { vm.update { it.copy(inductionStep = step) } },
              accentColor = accent,
              testTag = "electro_induction_step_$step",
            )
          }
        }
        ElectroSliderRow("Rod charge", s.rodChargeNc, -35.0..35.0, "nC", accent, "electro_slider_rod_q") { v ->
          vm.update { it.copy(rodChargeNc = v) }
        }
      }

      ElectrostaticsMode.ELECTROSTATIC_EQUILIBRIUM -> {
        ElectroSliderRow("Total Q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
        ElectroSliderRow("Sphere radius R", s.sphereRadiusCm, 3.0..28.0, "cm", accent, "electro_slider_radius_cm") { v -> vm.update { it.copy(sphereRadiusCm = v) } }
      }

      ElectrostaticsMode.COULOMBS_LAW -> {
        ElectroSliderRow("Charge q₁", s.q1Nc, -40.0..40.0, "nC", accent, "electro_slider_q1") { v -> vm.update { it.copy(q1Nc = v) } }
        ElectroSliderRow("Charge q₂", s.q2Nc, -40.0..40.0, "nC", accent, "electro_slider_q2") { v -> vm.update { it.copy(q2Nc = v) } }
        ElectroSliderRow("Distance r", s.distanceM, 0.2..2.5, "m", accent, "electro_slider_r") { v -> vm.update { it.copy(distanceM = v) } }
        ElectroSliderRow("Permittivity ε_r", s.relativePermittivity, 1.0..12.0, "", accent, "electro_slider_er") { v -> vm.update { it.copy(relativePermittivity = v) } }
      }

      ElectrostaticsMode.SUPERPOSITION_FORCES -> {
        ElectroSliderRow("q₁ (bottom-left)", s.q1Nc, -30.0..30.0, "nC", accent, "electro_slider_q1") { v -> vm.update { it.copy(q1Nc = v) } }
        ElectroSliderRow("q₂ (bottom-right)", s.q2Nc, -30.0..30.0, "nC", accent, "electro_slider_q2") { v -> vm.update { it.copy(q2Nc = v) } }
        ElectroSliderRow("q₃ (top)", s.q3Nc, -30.0..30.0, "nC", accent, "electro_slider_q3") { v -> vm.update { it.copy(q3Nc = v) } }
        ElectroSliderRow("Target q₀", s.testChargeNc, -15.0..15.0, "nC", accent, "electro_slider_q0") { v -> vm.update { it.copy(testChargeNc = v) } }
        ElectroSliderRow("Probe x", s.probeXM, -0.5..0.5, "m", accent, "electro_slider_px") { v -> vm.update { it.copy(probeXM = v) } }
      }

      ElectrostaticsMode.CONTINUOUS_CHARGE_DIST -> {
        ElectroSliderRow("Rod length L", s.lineLengthM, 0.5..4.0, "m", accent, "electro_slider_length") { v -> vm.update { it.copy(lineLengthM = v) } }
        ElectroSliderRow("Total Q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
        ElectroSliderRow("Test charge q₀", s.testChargeNc, -15.0..15.0, "nC", accent, "electro_slider_q0") { v -> vm.update { it.copy(testChargeNc = v) } }
        ElectroSliderRow("Offset y", s.probeYM, 0.15..1.9, "m", accent, "electro_slider_py") { v -> vm.update { it.copy(probeYM = v) } }
      }

      ElectrostaticsMode.ELECTRIC_FIELD -> {
        ElectroSliderRow("Source Q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
        ElectroSliderRow("Test q₀", s.testChargeNc, 0.5..20.0, "nC", accent, "electro_slider_q0") { v -> vm.update { it.copy(testChargeNc = v) } }
        ElectroSliderRow("Distance r", s.distanceM, 0.25..2.5, "m", accent, "electro_slider_r") { v -> vm.update { it.copy(distanceM = v) } }
      }

      ElectrostaticsMode.ELECTRIC_FIELD_STRENGTH -> {
        ElectroSliderRow("Source Q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
        ElectroSliderRow("Distance r", s.distanceM, 0.2..2.5, "m", accent, "electro_slider_r") { v -> vm.update { it.copy(distanceM = v) } }
        ElectroSliderRow("Permittivity ε_r", s.relativePermittivity, 1.0..12.0, "", accent, "electro_slider_er") { v -> vm.update { it.copy(relativePermittivity = v) } }
      }

      ElectrostaticsMode.ELECTRIC_DIPOLES,
      ElectrostaticsMode.DIPOLE_MOMENT -> {
        ElectroSliderRow("Charge ±q", s.dipoleChargeNc, 1.0..35.0, "nC", accent, "electro_slider_dip_q") { v -> vm.update { it.copy(dipoleChargeNc = v) } }
        ElectroSliderRow("Separation d", s.dipoleSepCm, 2.0..36.0, "cm", accent, "electro_slider_dip_d") { v -> vm.update { it.copy(dipoleSepCm = v) } }
        ElectroSliderRow("Angle θ", s.dipoleOrientationDeg, -180.0..180.0, "°", accent, "electro_slider_dip_theta") { v -> vm.update { it.copy(dipoleOrientationDeg = v) } }
      }

      ElectrostaticsMode.DIPOLE_FIELD -> {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          LabPresetChip("Axial", s.dipoleIsAxial, { vm.update { it.copy(dipoleIsAxial = true) } }, accentColor = accent)
          LabPresetChip("Equatorial", !s.dipoleIsAxial, { vm.update { it.copy(dipoleIsAxial = false) } }, accentColor = accent)
        }
        ElectroSliderRow("Charge ±q", s.dipoleChargeNc, 1.0..35.0, "nC", accent, "electro_slider_dip_q") { v -> vm.update { it.copy(dipoleChargeNc = v) } }
        ElectroSliderRow("Ratio r / d", s.dipoleDistanceOverD, 1.2..8.0, "", accent, "electro_slider_r_over_d") { v -> vm.update { it.copy(dipoleDistanceOverD = v) } }
      }

      ElectrostaticsMode.DIPOLE_UNIFORM_FIELD,
      ElectrostaticsMode.DIPOLE_TORQUE -> {
        ElectroSliderRow("Uniform E", s.uniformFieldVPerM, 100.0..1800.0, "N/C", accent, "electro_slider_e") { v -> vm.update { it.copy(uniformFieldVPerM = v) } }
        ElectroSliderRow("Angle θ", s.dipoleOrientationDeg, -180.0..180.0, "°", accent, "electro_slider_dip_theta") { v -> vm.update { it.copy(dipoleOrientationDeg = v) } }
      }

      ElectrostaticsMode.LINE_CHARGE_FIELD -> {
        ElectroSliderRow("Rod length L", s.lineLengthM, 0.5..5.5, "m", accent, "electro_slider_length") { v -> vm.update { it.copy(lineLengthM = v) } }
        ElectroSliderRow("Density λ", s.linearDensityNcPerM, -25.0..25.0, "nC/m", accent, "electro_slider_lambda") { v -> vm.update { it.copy(linearDensityNcPerM = v) } }
        ElectroSliderRow("Distance r", s.distanceM, 0.15..2.4, "m", accent, "electro_slider_r") { v -> vm.update { it.copy(distanceM = v) } }
      }

      ElectrostaticsMode.CHARGED_RING_FIELD -> {
        ElectroSliderRow("Ring charge Q", s.chargeNc, -40.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
        ElectroSliderRow("Ring radius R", s.distRadiusM, 0.2..1.8, "m", accent, "electro_slider_R") { v -> vm.update { it.copy(distRadiusM = v) } }
        ElectroSliderRow("Axis position z", s.zM, -2.8..2.8, "m", accent, "electro_slider_z") { v -> vm.update { it.copy(zM = v) } }
      }

      ElectrostaticsMode.CHARGED_DISC_FIELD -> {
        ElectroSliderRow("Density σ", s.surfaceSigmaNcPerM2, -50.0..50.0, "nC/m²", accent, "electro_slider_sigma") { v -> vm.update { it.copy(surfaceSigmaNcPerM2 = v) } }
        ElectroSliderRow("Disc radius R", s.distRadiusM, 0.2..2.2, "m", accent, "electro_slider_R") { v -> vm.update { it.copy(distRadiusM = v) } }
        ElectroSliderRow("Axis position z", s.zM, -2.4..2.4, "m", accent, "electro_slider_z") { v -> vm.update { it.copy(zM = v) } }
      }

      ElectrostaticsMode.PLANE_SHEET_FIELD -> {
        ElectroSliderRow("Density σ", s.surfaceSigmaNcPerM2, -50.0..50.0, "nC/m²", accent, "electro_slider_sigma") { v -> vm.update { it.copy(surfaceSigmaNcPerM2 = v) } }
        ElectroSliderRow("Position z", s.zM, -2.4..2.4, "m", accent, "electro_slider_z") { v -> vm.update { it.copy(zM = v) } }
        ElectroSliderRow("Permittivity ε_r", s.relativePermittivity, 1.0..12.0, "", accent, "electro_slider_er") { v -> vm.update { it.copy(relativePermittivity = v) } }
      }

      ElectrostaticsMode.CONTINUOUS_DISTRIBUTIONS_FIELD -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          DistributionKind.entries.forEach { kind ->
            LabPresetChip(
              label = kind.label,
              selected = s.activeDistribution == kind,
              onClick = { vm.update { it.copy(activeDistribution = kind) } },
              accentColor = accent,
            )
          }
        }
        ElectroSliderRow("Total Q", s.chargeNc, 2.0..40.0, "nC", accent, "electro_slider_q") { v -> vm.update { it.copy(chargeNc = v) } }
        ElectroSliderRow("Scale R", s.distRadiusM, 0.25..1.8, "m", accent, "electro_slider_R") { v -> vm.update { it.copy(distRadiusM = v) } }
        ElectroSliderRow("Axis z", s.zM, 0.2..2.4, "m", accent, "electro_slider_z") { v -> vm.update { it.copy(zM = v) } }
      }

      ElectrostaticsMode.ELECTRIC_FIELD_LINES -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FieldLinePreset.entries.forEach { preset ->
            LabPresetChip(
              label = preset.label,
              selected = s.fieldLinePreset == preset,
              onClick = { vm.update { it.copy(fieldLinePreset = preset) } },
              accentColor = accent,
            )
          }
        }
        ElectroSliderRow("Probe x", s.probeXM, -1.0..1.0, "m", accent, "electro_slider_px") { v -> vm.update { it.copy(probeXM = v) } }
        ElectroSliderRow("Probe y", s.probeYM, -0.8..0.8, "m", accent, "electro_slider_py") { v -> vm.update { it.copy(probeYM = v) } }
      }

      ElectrostaticsMode.ELECTRIC_FLUX -> {
        ElectroSliderRow("Field E", s.uniformFieldVPerM, 100.0..1800.0, "N/C", accent, "electro_slider_e") { v -> vm.update { it.copy(uniformFieldVPerM = v) } }
        ElectroSliderRow("Area A", s.fluxAreaM2, 0.2..3.5, "m²", accent, "electro_slider_area") { v -> vm.update { it.copy(fluxAreaM2 = v) } }
        ElectroSliderRow("Tilt angle θ", s.fluxAngleDeg, 0.0..180.0, "°", accent, "electro_slider_flux_theta") { v -> vm.update { it.copy(fluxAngleDeg = v) } }
      }

      ElectrostaticsMode.GAUSS_LAW -> {
        ElectroSliderRow("Enclosed Q_enc", s.gaussEncNc, -35.0..35.0, "nC", accent, "electro_slider_q_enc") { v -> vm.update { it.copy(gaussEncNc = v) } }
        ElectroSliderRow("Outside Q_out", s.gaussOutNc, -35.0..35.0, "nC", accent, "electro_slider_q_out") { v -> vm.update { it.copy(gaussOutNc = v) } }
        ElectroSliderRow("Sphere radius R", s.gaussRadiusM, 0.3..1.8, "m", accent, "electro_slider_gauss_r") { v -> vm.update { it.copy(gaussRadiusM = v) } }
        ElectroSliderRow("Permittivity ε_r", s.relativePermittivity, 1.0..10.0, "", accent, "electro_slider_er") { v -> vm.update { it.copy(relativePermittivity = v) } }
      }

      else -> ElectrostaticsCi18ControlsPanel(mode, s, accent, vm)
    }
  }
}

@Composable
internal fun ElectroSliderRow(
  label: String,
  value: Double,
  range: ClosedFloatingPointRange<Double>,
  unit: String,
  accent: Color,
  testTag: String,
  onValueChange: (Double) -> Unit,
) {
  val colors = LabTokens.colors
  val formatted = if (unit.isEmpty()) "%.2f".format(value) else "%.2f %s".format(value, unit)
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = LabTokens.typography.bodySecondary, color = colors.textSecondary)
      Text(formatted, style = LabTokens.typography.telemetryCompact, color = accent)
    }
    Slider(
      value = value.toFloat().coerceIn(range.start.toFloat(), range.endInclusive.toFloat()),
      onValueChange = { onValueChange(it.toDouble()) },
      valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
      colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .testTag(testTag),
    )
  }
}
