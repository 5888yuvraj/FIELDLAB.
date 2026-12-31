package com.example.ui.gravitation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.physics.gravitation.*
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens
import com.example.ui.mechanics.LabSliderRow

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> PresetChipRow(
  items: List<T>,
  selected: T,
  label: (T) -> String,
  tagPrefix: String,
  accent: Color,
  onSelect: (T) -> Unit,
) {
  FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
  ) {
    items.forEach { item ->
      LabPresetChip(
        label = label(item),
        selected = item == selected,
        onClick = { onSelect(item) },
        accentColor = accent,
        testTag = "${tagPrefix}_${label(item).lowercase().replace(" ", "_")}",
      )
    }
  }
}

@Composable
internal fun GravitationCelestialControlsPanel(
  mode: GravitationMode,
  s: GravitationUiState,
  accent: Color,
  vm: GravitationViewModel,
) {
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    when (mode) {
      GravitationMode.POLAR_SATELLITES -> {
        val p = s.polarParams
        LabSliderRow("Altitude", p.altitudeKm, 250.0..4000.0, "km", accent, "slider_g24_alt") { v -> vm.updatePolar { it.copy(altitudeKm = v) } }
        LabSliderRow("Inclination i", p.inclinationDeg, 70.0..110.0, "°", accent, "slider_g24_inc") { v -> vm.updatePolar { it.copy(inclinationDeg = v) } }
        LabSliderRow("Orbits shown", p.orbitCount.toDouble(), 1.0..5.0, "", accent, "slider_g24_orb") { v -> vm.updatePolar { it.copy(orbitCount = v.toInt().coerceIn(1, 5)) } }
      }
      GravitationMode.LOW_EARTH_ORBIT -> {
        val p = s.leoParams
        BodyPresetRow(p.body, accent, "body_g25") { b -> vm.updateLeo { it.copy(body = b) } }
        LabSliderRow("Altitude", p.altitudeKm, 160.0..2000.0, "km", accent, "slider_g25_alt") { v -> vm.updateLeo { it.copy(altitudeKm = v) } }
        LabSliderRow("Inclination i", p.inclinationDeg, 0.0..100.0, "°", accent, "slider_g25_inc") { v -> vm.updateLeo { it.copy(inclinationDeg = v) } }
      }
      GravitationMode.MEDIUM_EARTH_ORBIT -> {
        val p = s.meoParams
        BodyPresetRow(p.body, accent, "body_g26") { b -> vm.updateMeo { it.copy(body = b) } }
        LabSliderRow("Altitude", p.altitudeKm, 2000.0..34000.0, "km", accent, "slider_g26_alt") { v -> vm.updateMeo { it.copy(altitudeKm = v) } }
        LabSliderRow("Inclination i", p.inclinationDeg, 0.0..90.0, "°", accent, "slider_g26_inc") { v -> vm.updateMeo { it.copy(inclinationDeg = v) } }
      }
      GravitationMode.GEOSYNCHRONOUS_ORBITS -> {
        val p = s.geosyncParams
        LabSliderRow("Inclination i", p.inclinationDeg, 0.0..85.0, "°", accent, "slider_g27_inc") { v -> vm.updateGeosync { it.copy(inclinationDeg = v) } }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..0.55, "", accent, "slider_g27_ecc") { v -> vm.updateGeosync { it.copy(eccentricity = v) } }
        LabSliderRow("Arg periapsis ω", p.argPeriapsisDeg, 0.0..360.0, "°", accent, "slider_g27_w") { v -> vm.updateGeosync { it.copy(argPeriapsisDeg = v) } }
        LabSliderRow("Period / T_sid", p.periodRatio, 0.7..1.3, "×", accent, "slider_g27_t") { v -> vm.updateGeosync { it.copy(periodRatio = v) } }
        GravToggleRow("Prograde (eastward)", p.prograde, "toggle_g27_pro") { c -> vm.updateGeosync { it.copy(prograde = c) } }
      }
      GravitationMode.ESCAPE_VELOCITY -> {
        val p = s.escapeVelParams
        BodyPresetRow(p.body, accent, "body_g28", listOf(GravityBodyPreset.EARTH, GravityBodyPreset.MOON, GravityBodyPreset.MARS, GravityBodyPreset.JUPITER, GravityBodyPreset.SUN)) { b -> vm.updateEscapeVel { it.copy(body = b) } }
        LabSliderRow("Launch alt", p.altitudeKm, 0.0..5000.0, "km", accent, "slider_g28_alt") { v -> vm.updateEscapeVel { it.copy(altitudeKm = v) } }
        LabSliderRow("Speed / v_esc", p.speedRatioToEsc, 0.4..1.8, "×", accent, "slider_g28_vr") { v -> vm.updateEscapeVel { it.copy(speedRatioToEsc = v) } }
      }
      GravitationMode.ESCAPE_ENERGY -> {
        val p = s.escapeEnergyParams
        BodyPresetRow(p.body, accent, "body_g29") { b -> vm.updateEscapeEnergy { it.copy(body = b) } }
        LabSliderRow("Spacecraft mass", p.massKg, 100.0..10000.0, "kg", accent, "slider_g29_m") { v -> vm.updateEscapeEnergy { it.copy(massKg = v) } }
        LabSliderRow("Altitude", p.altitudeKm, 0.0..5000.0, "km", accent, "slider_g29_alt") { v -> vm.updateEscapeEnergy { it.copy(altitudeKm = v) } }
        LabSliderRow("Speed / v_esc", p.speedRatioToEsc, 0.4..1.5, "×", accent, "slider_g29_vr") { v -> vm.updateEscapeEnergy { it.copy(speedRatioToEsc = v) } }
      }
      GravitationMode.ORBITAL_ENERGY -> {
        val p = s.orbitalEnergyParams
        BodyPresetRow(p.body, accent, "body_g30") { b -> vm.updateOrbitalEnergy { it.copy(body = b) } }
        LabSliderRow("Periapsis alt", p.periapsisAltKm, 200.0..5000.0, "km", accent, "slider_g30_rp") { v -> vm.updateOrbitalEnergy { it.copy(periapsisAltKm = v) } }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..2.2, "", accent, "slider_g30_e") { v -> vm.updateOrbitalEnergy { it.copy(eccentricity = v) } }
      }
      GravitationMode.TRANSFER_ORBITS -> {
        val p = s.transferParams
        BodyPresetRow(p.body, accent, "body_g31") { b -> vm.updateTransfer { it.copy(body = b) } }
        LabSliderRow("Start alt r₁", p.r1AltKm, 200.0..5000.0, "km", accent, "slider_g31_r1") { v -> vm.updateTransfer { it.copy(r1AltKm = v) } }
        LabSliderRow("Target alt r₂", p.r2AltKm, 1000.0..42000.0, "km", accent, "slider_g31_r2") { v -> vm.updateTransfer { it.copy(r2AltKm = v) } }
        LabSliderRow("Bi-elliptic r_int / max", p.biEllipticRatio, 1.0..4.0, "×", accent, "slider_g31_bi") { v -> vm.updateTransfer { it.copy(biEllipticRatio = v) } }
      }
      GravitationMode.HOHMANN_TRANSFERS -> {
        val p = s.hohmannParams
        BodyPresetRow(p.body, accent, "body_g32") { b -> vm.updateHohmann { it.copy(body = b) } }
        LabSliderRow("Start alt r₁", p.r1AltKm, 200.0..40000.0, "km", accent, "slider_g32_r1") { v -> vm.updateHohmann { it.copy(r1AltKm = v) } }
        LabSliderRow("Target alt r₂", p.r2AltKm, 200.0..40000.0, "km", accent, "slider_g32_r2") { v -> vm.updateHohmann { it.copy(r2AltKm = v) } }
        LabSliderRow("Engine I_sp", p.ispS, 150.0..1200.0, "s", accent, "slider_g32_isp") { v -> vm.updateHohmann { it.copy(ispS = v) } }
      }
      GravitationMode.ORBITAL_INCLINATION -> {
        val p = s.inclinationParams
        BodyPresetRow(p.body, accent, "body_g33") { b -> vm.updateInclination { it.copy(body = b) } }
        LabSliderRow("Altitude", p.altitudeKm, 200.0..35786.0, "km", accent, "slider_g33_alt") { v -> vm.updateInclination { it.copy(altitudeKm = v) } }
        LabSliderRow("Inclination i", p.inclinationDeg, 0.0..180.0, "°", accent, "slider_g33_i") { v -> vm.updateInclination { it.copy(inclinationDeg = v) } }
        LabSliderRow("Plane change Δi", p.deltaInclinationDeg, 0.0..90.0, "°", accent, "slider_g33_di") { v -> vm.updateInclination { it.copy(deltaInclinationDeg = v) } }
      }
      GravitationMode.ORBITAL_ECCENTRICITY -> {
        val p = s.eccentricityParams
        LabSliderRow("Periapsis alt", p.periapsisAltKm, 200.0..4000.0, "km", accent, "slider_g34_rp") { v -> vm.updateEccentricity { it.copy(periapsisAltKm = v) } }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..2.4, "", accent, "slider_g34_e") { v -> vm.updateEccentricity { it.copy(eccentricity = v) } }
      }
      GravitationMode.ORBITAL_PERTURBATIONS -> {
        val p = s.perturbationParams
        PresetChipRow(PerturbationModelKind.entries, p.model, { it.label }, "pert_g35", accent) { m -> vm.updatePerturbation { it.copy(model = m) } }
        LabSliderRow("Altitude", p.altitudeKm, 220.0..20000.0, "km", accent, "slider_g35_alt") { v -> vm.updatePerturbation { it.copy(altitudeKm = v) } }
        LabSliderRow("Inclination i", p.inclinationDeg, 0.0..120.0, "°", accent, "slider_g35_i") { v -> vm.updatePerturbation { it.copy(inclinationDeg = v) } }
        LabSliderRow("Duration", p.durationOrbits, 1.0..6.0, "orbits", accent, "slider_g35_dur") { v -> vm.updatePerturbation { it.copy(durationOrbits = v) } }
      }
      GravitationMode.TIDAL_FORCES -> {
        val p = s.tidalParams
        PresetChipRow(TidalPairPreset.entries, p.pair, { it.label }, "tidal_g36", accent) { pr -> vm.updateTidal { it.copy(pair = pr) } }
        LabSliderRow("Distance scale", p.distanceScale, 0.5..3.0, "×", accent, "slider_g36_d") { v -> vm.updateTidal { it.copy(distanceScale = v) } }
      }
      GravitationMode.ROCHE_LIMIT -> {
        val p = s.rocheParams
        PresetChipRow(RochePreset.entries, p.preset, { it.label }, "roche_g37", accent) { pr ->
          vm.updateRoche { it.copy(preset = pr, primaryDensity = pr.primaryDensity, satelliteDensity = pr.satelliteDensity) }
        }
        LabSliderRow("Satellite ρ_s", p.satelliteDensity, 500.0..6000.0, "kg/m³", accent, "slider_g37_rs") { v -> vm.updateRoche { it.copy(satelliteDensity = v) } }
        LabSliderRow("Query dist d", p.queryRadii, 1.0..5.0, "R_p", accent, "slider_g37_q") { v -> vm.updateRoche { it.copy(queryRadii = v) } }
      }
      GravitationMode.HILL_SPHERE -> {
        val p = s.hillParams
        PresetChipRow(HillPreset.entries, p.preset, { it.label }, "hill_g38", accent) { pr ->
          vm.updateHill { it.copy(preset = pr, eccentricity = pr.defaultEcc) }
        }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..0.65, "", accent, "slider_g38_e") { v -> vm.updateHill { it.copy(eccentricity = v) } }
        LabSliderRow("Mass scale", p.massScale, 0.2..5.0, "×", accent, "slider_g38_m") { v -> vm.updateHill { it.copy(massScale = v) } }
      }
      GravitationMode.LAGRANGE_POINTS -> {
        val p = s.lagrangeParams
        LabSliderRow("log₁₀(μ*)", p.log10MuStar, -4.5..-0.35, "", accent, "slider_g39_mu") { v -> vm.updateLagrange { it.copy(log10MuStar = v) } }
      }
      GravitationMode.GRAVITATIONAL_SLINGSHOT -> {
        val p = s.slingshotParams
        PresetChipRow(FlybyPreset.entries, p.preset, { it.label }, "fly_g40", accent) { pr ->
          vm.updateSlingshot { it.copy(preset = pr, vInfKmS = pr.defaultVInfKmS, inAngleDeg = pr.defaultInAngleDeg) }
        }
        LabSliderRow("Incoming v_∞", p.vInfKmS, 2.0..25.0, "km/s", accent, "slider_g40_v") { v -> vm.updateSlingshot { it.copy(vInfKmS = v) } }
        LabSliderRow("Periapsis r_p", p.periapsisRadii, 1.1..8.0, "R_p", accent, "slider_g40_rp") { v -> vm.updateSlingshot { it.copy(periapsisRadii = v) } }
        GravToggleRow("Pass behind planet (gain energy)", p.passBehind, "toggle_g40_behind") { c -> vm.updateSlingshot { it.copy(passBehind = c) } }
      }
      GravitationMode.TWO_BODY_PROBLEM -> {
        val p = s.twoBodyProblemParams
        LabSliderRow("Mass ratio m₂/m₁", p.massRatio, 0.05..1.0, "", accent, "slider_g41_q") { v -> vm.updateTwoBodyProblem { it.copy(massRatio = v) } }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..0.75, "", accent, "slider_g41_e") { v -> vm.updateTwoBodyProblem { it.copy(eccentricity = v) } }
      }
      GravitationMode.THREE_BODY_PROBLEM -> {
        val p = s.threeBodyParams
        PresetChipRow(ThreeBodyPreset.entries, p.preset, { it.label }, "tb_g42", accent) { pr -> vm.updateThreeBody { it.copy(preset = pr) } }
        LabSliderRow("Duration scale", p.durationScale, 0.3..1.6, "×", accent, "slider_g42_dur") { v -> vm.updateThreeBody { it.copy(durationScale = v) } }
        GravToggleRow("Symplectic Yoshida-4", p.useSymplectic, "toggle_g42_sym") { c -> vm.updateThreeBody { it.copy(useSymplectic = c) } }
      }
      GravitationMode.RESTRICTED_THREE_BODY -> {
        val p = s.cr3bpParams
        PresetChipRow(Cr3bpPreset.entries, p.preset, { it.label }, "cr3_g43", accent) { pr -> vm.updateCr3bp { it.copy(preset = pr) } }
        LabSliderRow("Perturbation", p.perturbationOffset, -0.08..0.08, "dim", accent, "slider_g43_off") { v -> vm.updateCr3bp { it.copy(perturbationOffset = v) } }
        LabSliderRow("Duration", p.durationDim, 2.0..16.0, "dim", accent, "slider_g43_dur") { v -> vm.updateCr3bp { it.copy(durationDim = v) } }
      }
      else -> GravitationCi8ControlsPanel(mode, s, accent, vm)
    }
  }
}
