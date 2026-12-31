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
private fun <T> Ci9ChipRow(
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
        testTag = "${tagPrefix}_${label(item).lowercase().replace(Regex("[^a-z0-9]+"), "_")}",
      )
    }
  }
}

/**
 * Interactive parameter controls for CI-9 modes `G64–G75`.
 * Reuses [LabSliderRow] and [LabPresetChip] with >=48.dp touch targets.
 */
@Composable
internal fun GravitationCi9ControlsPanel(
  mode: GravitationMode,
  s: GravitationUiState,
  accent: Color,
  vm: GravitationViewModel,
) {
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    when (mode) {
      GravitationMode.PLANETARY_MOTION -> {
        val p = s.planetaryParams
        Ci9ChipRow(PlanetPreset.entries, p.preset, { it.label }, "planet_g64", accent) { pr ->
          vm.updatePlanetary { it.copy(preset = pr, semiMajorAu = pr.semiMajorAu, eccentricity = pr.eccentricity) }
        }
        LabSliderRow("Semi-major a", p.semiMajorAu, 0.3..31.0, "AU", accent, "slider_g64_a") { v -> vm.updatePlanetary { it.copy(semiMajorAu = v) } }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..0.75, "", accent, "slider_g64_e") { v -> vm.updatePlanetary { it.copy(eccentricity = v) } }
        Ci9ChipRow(listOf(false, true), p.includeJupiterPerturb, { if (it) "+ Jupiter Perturb" else "2-Body Ideal" }, "jup_g64", accent) { flag ->
          vm.updatePlanetary { it.copy(includeJupiterPerturb = flag) }
        }
      }
      GravitationMode.MOON_SATELLITE_MOTION -> {
        val p = s.moonParams
        Ci9ChipRow(MoonSystemPreset.entries, p.preset, { it.label }, "moon_g65", accent) { pr ->
          vm.updateMoon { it.copy(preset = pr, eccentricity = pr.eccentricity, inclinationDeg = pr.inclinationDeg) }
        }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..0.60, "", accent, "slider_g65_e") { v -> vm.updateMoon { it.copy(eccentricity = v) } }
        LabSliderRow("Inclination i", p.inclinationDeg, 0.0..45.0, "°", accent, "slider_g65_i") { v -> vm.updateMoon { it.copy(inclinationDeg = v) } }
      }
      GravitationMode.LUNAR_SOLAR_ECLIPSES -> {
        val p = s.eclipseParams
        Ci9ChipRow(listOf(0.0, 180.0), p.phaseAngleDeg, { if (it < 90.0) "Solar (New)" else "Lunar (Full)" }, "ecl_g66", accent) { ph ->
          vm.updateEclipse { it.copy(phaseAngleDeg = ph) }
        }
        LabSliderRow("Orbital phase", p.phaseAngleDeg, 0.0..360.0, "°", accent, "slider_g66_ph") { v -> vm.updateEclipse { it.copy(phaseAngleDeg = v) } }
        LabSliderRow("Nodal incl.", p.nodalInclinationDeg, 0.0..5.5, "°", accent, "slider_g66_inc") { v -> vm.updateEclipse { it.copy(nodalInclinationDeg = v) } }
        LabSliderRow("Earth–Moon dist ×", p.distanceScale, 0.92..1.08, "×", accent, "slider_g66_d") { v -> vm.updateEclipse { it.copy(distanceScale = v) } }
      }
      GravitationMode.TIDES_TIDAL_LOCKING -> {
        val p = s.tidalLockingParams
        Ci9ChipRow(MoonSystemPreset.entries, p.preset, { it.label }, "tid_g67", accent) { pr -> vm.updateTidalLocking { it.copy(preset = pr) } }
        LabSliderRow("Spin period T_s", p.spinPeriodHours, 6.0..800.0, "h", accent, "slider_g67_ts") { v -> vm.updateTidalLocking { it.copy(spinPeriodHours = v) } }
        LabSliderRow("Bulge lag δ", p.bulgeLagDeg, 0.0..25.0, "°", accent, "slider_g67_lag") { v -> vm.updateTidalLocking { it.copy(bulgeLagDeg = v) } }
      }
      GravitationMode.COMETS_ASTEROIDS -> {
        val p = s.smallBodyParams
        Ci9ChipRow(SmallBodyPreset.entries, p.preset, { it.label }, "sb_g68", accent) { pr ->
          vm.updateSmallBody { it.copy(preset = pr, semiMajorAu = pr.semiMajorAu, eccentricity = pr.eccentricity, inclinationDeg = pr.inclinationDeg) }
        }
        LabSliderRow("Semi-major a", p.semiMajorAu, 0.6..60.0, "AU", accent, "slider_g68_a") { v -> vm.updateSmallBody { it.copy(semiMajorAu = v) } }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..0.98, "", accent, "slider_g68_e") { v -> vm.updateSmallBody { it.copy(eccentricity = v) } }
      }
      GravitationMode.METEOR_TRAJECTORIES -> {
        val p = s.meteorParams
        LabSliderRow("Entry speed", p.entrySpeedKmS, 12.0..68.0, "km/s", accent, "slider_g69_v") { v -> vm.updateMeteor { it.copy(entrySpeedKmS = v) } }
        LabSliderRow("Entry angle", p.entryAngleDeg, 8.0..85.0, "°", accent, "slider_g69_ang") { v -> vm.updateMeteor { it.copy(entryAngleDeg = v) } }
        LabSliderRow("Initial mass", p.initialMassKg, 0.1..500.0, "kg", accent, "slider_g69_m") { v -> vm.updateMeteor { it.copy(initialMassKg = v) } }
      }
      GravitationMode.SPACECRAFT_TRAJECTORIES -> {
        val p = s.spacecraftParams
        Ci9ChipRow(SpacecraftPerturbChoice.entries, p.perturbChoice, { it.label }, "sc_g70", accent) { c -> vm.updateSpacecraft { it.copy(perturbChoice = c) } }
        LabSliderRow("Periapsis alt", p.altitudeKm, 220.0..2000.0, "km", accent, "slider_g70_alt") { v -> vm.updateSpacecraft { it.copy(altitudeKm = v) } }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..0.55, "", accent, "slider_g70_e") { v -> vm.updateSpacecraft { it.copy(eccentricity = v) } }
        LabSliderRow("Inclination i", p.inclinationDeg, 0.0..120.0, "°", accent, "slider_g70_i") { v -> vm.updateSpacecraft { it.copy(inclinationDeg = v) } }
      }
      GravitationMode.ROCKET_PROPULSION -> {
        val p = s.rocketParams
        LabSliderRow("Dry mass m_f", p.dryMassKg, 500.0..10000.0, "kg", accent, "slider_g71_md") { v -> vm.updateRocket { it.copy(dryMassKg = v) } }
        LabSliderRow("Propellant m_p", p.propellantMassKg, 1000.0..40000.0, "kg", accent, "slider_g71_mp") { v -> vm.updateRocket { it.copy(propellantMassKg = v) } }
        LabSliderRow("Specific impulse I_sp", p.ispS, 150.0..480.0, "s", accent, "slider_g71_isp") { v -> vm.updateRocket { it.copy(ispS = v) } }
        LabSliderRow("Mass flow ṁ", p.massFlowKgS, 20.0..400.0, "kg/s", accent, "slider_g71_mdot") { v -> vm.updateRocket { it.copy(massFlowKgS = v) } }
      }
      GravitationMode.MULTI_STAGE_ROCKETS -> {
        val p = s.multiStageParams
        Ci9ChipRow(listOf(1, 2, 3), p.stageCount, { "$it Stage${if (it > 1) "s" else ""}" }, "stg_g72", accent) { n -> vm.updateMultiStage { it.copy(stageCount = n) } }
        LabSliderRow("Payload mass", p.payloadKg, 200.0..8000.0, "kg", accent, "slider_g72_pay") { v -> vm.updateMultiStage { it.copy(payloadKg = v) } }
        LabSliderRow("Stage 1 I_sp", p.s1IspS, 200.0..380.0, "s", accent, "slider_g72_isp1") { v -> vm.updateMultiStage { it.copy(s1IspS = v) } }
        if (p.stageCount >= 2) {
          LabSliderRow("Stage 2 I_sp", p.s2IspS, 260.0..465.0, "s", accent, "slider_g72_isp2") { v -> vm.updateMultiStage { it.copy(s2IspS = v) } }
        }
      }
      GravitationMode.INTERPLANETARY_TRAJECTORIES -> {
        val p = s.interplanetaryParams
        Ci9ChipRow(InterplanetaryMissionPreset.entries, p.preset, { it.label }, "ip_g73", accent) { pr -> vm.updateInterplanetary { it.copy(preset = pr) } }
      }
      GravitationMode.REENTRY_DYNAMICS -> {
        val p = s.reentryParams
        Ci9ChipRow(ReentryPreset.entries, p.preset, { it.label }, "re_g74", accent) { pr ->
          vm.updateReentry { it.copy(preset = pr, flightPathAngleDeg = pr.flightPathAngleDeg, ballisticCoeffKgM2 = pr.ballisticCoeffKgM2, entrySpeedKmS = pr.entrySpeedKmS) }
        }
        LabSliderRow("Entry γ", p.flightPathAngleDeg, -20.0..-1.0, "°", accent, "slider_g74_g") { v -> vm.updateReentry { it.copy(flightPathAngleDeg = v) } }
        LabSliderRow("Ballistic β", p.ballisticCoeffKgM2, 100.0..1200.0, "kg/m²", accent, "slider_g74_b") { v -> vm.updateReentry { it.copy(ballisticCoeffKgM2 = v) } }
      }
      GravitationMode.SPACE_DEBRIS_COLLISION -> {
        val p = s.debrisParams
        LabSliderRow("Target alt", p.targetAltKm, 350.0..1400.0, "km", accent, "slider_g75_alt") { v -> vm.updateDebris { it.copy(targetAltKm = v) } }
        LabSliderRow("Miss offset Δh", p.debrisAltOffsetKm, -10.0..10.0, "km", accent, "slider_g75_off") { v -> vm.updateDebris { it.copy(debrisAltOffsetKm = v) } }
        LabSliderRow("Rel. incl.", p.relInclinationDeg, 2.0..180.0, "°", accent, "slider_g75_inc") { v -> vm.updateDebris { it.copy(relInclinationDeg = v) } }
        LabSliderRow("Uncertainty σ", p.positionSigmaM, 50.0..5000.0, "m", accent, "slider_g75_sig") { v -> vm.updateDebris { it.copy(positionSigmaM = v) } }
      }
      else -> Unit
    }
  }
}
