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
import kotlin.math.log10

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Ci8ChipRow(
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
 * Interactive parameter controls for CI-8 modes `G44–G63`.
 * Reuses shared [LabSliderRow] and [LabPresetChip] components with >=48.dp touch targets.
 */
@Composable
internal fun GravitationCi8ControlsPanel(
  mode: GravitationMode,
  s: GravitationUiState,
  accent: Color,
  vm: GravitationViewModel,
) {
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    when (mode) {
      GravitationMode.CHAOTIC_ORBITAL_DYNAMICS -> {
        val p = s.chaosParams
        Ci8ChipRow(ChaosSystemPreset.entries, p.preset, { it.label }, "chaos_g44", accent) { pr -> vm.updateChaos { it.copy(preset = pr) } }
        LabSliderRow("log₁₀(ε pert)", p.log10Perturbation, -7.0..-2.0, "", accent, "slider_g44_eps") { v -> vm.updateChaos { it.copy(log10Perturbation = v) } }
        LabSliderRow("Steps (N vs 2N)", p.steps.toDouble(), 200.0..900.0, "", accent, "slider_g44_steps") { v -> vm.updateChaos { it.copy(steps = v.toInt().coerceIn(200, 900)) } }
        LabSliderRow("Duration scale", p.durationScale, 0.3..1.6, "×", accent, "slider_g44_dur") { v -> vm.updateChaos { it.copy(durationScale = v) } }
      }
      GravitationMode.ORBIT_PRECESSION -> {
        val p = s.precessionParams
        Ci8ChipRow(PrecessionPreset.entries, p.preset, { it.label }, "prec_g45", accent) { pr ->
          vm.updatePrecession { it.copy(preset = pr, eccentricity = pr.eccentricity) }
        }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.01..0.90, "", accent, "slider_g45_e") { v -> vm.updatePrecession { it.copy(eccentricity = v) } }
        if (p.preset.isEarthSatellite) {
          LabSliderRow("Inclination i", p.inclinationDeg, 0.0..120.0, "°", accent, "slider_g45_i") { v -> vm.updatePrecession { it.copy(inclinationDeg = v) } }
        }
        LabSliderRow("Orbits shown", p.orbitsToShow.toDouble(), 3.0..14.0, "", accent, "slider_g45_n") { v -> vm.updatePrecession { it.copy(orbitsToShow = v.toInt().coerceIn(3, 14)) } }
      }
      GravitationMode.NBODY_SIMULATION -> {
        val p = s.nBodyParams
        Ci8ChipRow(NBodyPreset.entries, p.preset, { it.label }, "nbody_g46", accent) { pr -> vm.updateNBody { it.copy(preset = pr) } }
        Ci8ChipRow(NBodyIntegratorChoice.entries, p.integrator, { it.label }, "nbint_g46", accent) { ig -> vm.updateNBody { it.copy(integrator = ig) } }
        LabSliderRow("Softening ε", p.softening, 0.02..0.40, "", accent, "slider_g46_soft") { v -> vm.updateNBody { it.copy(softening = v) } }
        LabSliderRow("Duration scale", p.durationScale, 0.3..1.8, "×", accent, "slider_g46_dur") { v -> vm.updateNBody { it.copy(durationScale = v) } }
      }
      GravitationMode.BARYCENTRES -> {
        val p = s.barycenterParams
        Ci8ChipRow(BarycenterPreset.entries, p.preset, { it.label }, "bary_g47", accent) { pr -> vm.updateBarycenter { it.copy(preset = pr) } }
        LabSliderRow("Secondary mass ×", p.massRatioScale, 0.1..5.0, "×", accent, "slider_g47_scale") { v -> vm.updateBarycenter { it.copy(massRatioScale = v) } }
      }
      GravitationMode.BINARY_STAR_SYSTEMS -> {
        val p = s.binaryStarParams
        LabSliderRow("Primary M₁", p.m1Solar, 0.3..5.0, "M☉", accent, "slider_g48_m1") { v -> vm.updateBinaryStar { it.copy(m1Solar = v) } }
        LabSliderRow("Secondary M₂", p.m2Solar, 0.3..5.0, "M☉", accent, "slider_g48_m2") { v -> vm.updateBinaryStar { it.copy(m2Solar = v) } }
        LabSliderRow("Semi-major a", p.semiMajorAu, 0.5..5.0, "AU", accent, "slider_g48_a") { v -> vm.updateBinaryStar { it.copy(semiMajorAu = v) } }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..0.80, "", accent, "slider_g48_e") { v -> vm.updateBinaryStar { it.copy(eccentricity = v) } }
      }
      GravitationMode.STAR_CLUSTERS -> {
        val p = s.starClusterParams
        LabSliderRow("Star count N", p.starCount.toDouble(), 8.0..22.0, "", accent, "slider_g49_n") { v -> vm.updateStarCluster { it.copy(starCount = v.toInt().coerceIn(8, 22)) } }
        LabSliderRow("Initial 2K/|U|", p.virialScale, 0.3..1.5, "", accent, "slider_g49_q") { v -> vm.updateStarCluster { it.copy(virialScale = v) } }
        LabSliderRow("Softening ε", p.softening, 0.08..0.55, "", accent, "slider_g49_soft") { v -> vm.updateStarCluster { it.copy(softening = v) } }
      }
      GravitationMode.GALACTIC_ROTATION, GravitationMode.DARK_MATTER_EFFECTS -> {
        val p = s.galacticParams
        val tag = if (mode == GravitationMode.GALACTIC_ROTATION) "g50" else "g61"
        Ci8ChipRow(HaloProfileKind.entries, p.haloKind, { it.label }, "halo_$tag", accent) { hk -> vm.updateGalactic { it.copy(haloKind = hk) } }
        LabSliderRow("Baryon mass", p.baryonicMass10e10, 1.0..15.0, "×10¹⁰M☉", accent, "slider_${tag}_mb") { v -> vm.updateGalactic { it.copy(baryonicMass10e10 = v) } }
        LabSliderRow("Halo v_∞", p.vInfKmS, 80.0..320.0, "km/s", accent, "slider_${tag}_vinf") { v -> vm.updateGalactic { it.copy(vInfKmS = v) } }
        LabSliderRow("Query radius r", p.queryRadiusKpc, 1.0..38.0, "kpc", accent, "slider_${tag}_r") { v -> vm.updateGalactic { it.copy(queryRadiusKpc = v) } }
      }
      GravitationMode.GENERAL_RELATIVITY_FUNDAMENTALS -> {
        val p = s.grParams
        LabSliderRow("Mass M", p.massSolar, 1.0..100.0, "M☉", accent, "slider_g51_m") { v -> vm.updateGrFundamentals { it.copy(massSolar = v) } }
        LabSliderRow("Radius r / r_s", p.radiusInRs, 1.2..20.0, "r_s", accent, "slider_g51_r") { v -> vm.updateGrFundamentals { it.copy(radiusInRs = v) } }
      }
      GravitationMode.CURVED_SPACETIME -> {
        val p = s.curvedParams
        LabSliderRow("Mass M", p.massSolar, 1.0..100.0, "M☉", accent, "slider_g52_m") { v -> vm.updateCurvedSpacetime { it.copy(massSolar = v) } }
        LabSliderRow("Query r / r_s", p.queryRadiusInRs, 1.2..11.0, "r_s", accent, "slider_g52_r") { v -> vm.updateCurvedSpacetime { it.copy(queryRadiusInRs = v) } }
        LabSliderRow("Ang. mom. L̃", p.angularMomentumDim, 1.0..4.0, "", accent, "slider_g52_l") { v -> vm.updateCurvedSpacetime { it.copy(angularMomentumDim = v) } }
      }
      GravitationMode.GRAVITATIONAL_TIME_DILATION -> {
        val p = s.timeDilationParams
        Ci8ChipRow(CompactBodyPreset.entries, p.preset, { it.label }, "td_g53", accent) { pr -> vm.updateTimeDilation { it.copy(preset = pr) } }
        LabSliderRow("Emitter r scale", p.emitterScale, 1.0..5.0, "×", accent, "slider_g53_r") { v -> vm.updateTimeDilation { it.copy(emitterScale = v) } }
        LabSliderRow("SR speed v", p.orbitSpeedKmS, 0.0..50000.0, "km/s", accent, "slider_g53_v") { v -> vm.updateTimeDilation { it.copy(orbitSpeedKmS = v) } }
      }
      GravitationMode.GRAVITATIONAL_LENSING -> {
        val p = s.lensingParams
        LabSliderRow("log₁₀(M/M☉)", p.log10MassSolar, 6.0..14.0, "", accent, "slider_g54_m") { v -> vm.updateLensing { it.copy(log10MassSolar = v) } }
        LabSliderRow("log₁₀(b/r_s)", p.log10ImpactRs, 2.0..7.0, "", accent, "slider_g54_b") { v -> vm.updateLensing { it.copy(log10ImpactRs = v) } }
        LabSliderRow("Source β / θ_E", p.sourceOffset, 0.08..2.2, "", accent, "slider_g54_u") { v -> vm.updateLensing { it.copy(sourceOffset = v) } }
      }
      GravitationMode.SCHWARZSCHILD_RADIUS -> {
        val p = s.schwarzschildParams
        Ci8ChipRow(CompactBodyPreset.entries, p.preset, { it.label }, "rs_g55", accent) { pr ->
          vm.updateSchwarzschild { it.copy(preset = pr, log10MassSolar = log10(pr.massKg / 1.98847e30)) }
        }
        LabSliderRow("log₁₀(M/M☉)", p.log10MassSolar, -6.0..10.5, "", accent, "slider_g55_m") { v -> vm.updateSchwarzschild { it.copy(log10MassSolar = v) } }
      }
      GravitationMode.BLACK_HOLES -> {
        val p = s.blackHoleParams
        LabSliderRow("log₁₀(M/M☉)", p.log10MassSolar, 0.5..10.0, "", accent, "slider_g56_m") { v -> vm.updateBlackHole { it.copy(log10MassSolar = v) } }
        LabSliderRow("Probe r / r_s", p.probeRadiusInRs, 1.2..12.0, "r_s", accent, "slider_g56_r") { v -> vm.updateBlackHole { it.copy(probeRadiusInRs = v) } }
      }
      GravitationMode.EVENT_HORIZONS -> {
        val p = s.eventHorizonParams
        LabSliderRow("Mass M", p.massSolar, 1.0..100.0, "M☉", accent, "slider_g57_m") { v -> vm.updateEventHorizon { it.copy(massSolar = v) } }
        LabSliderRow("Probe r / r_s", p.probeRadiusInRs, 1.1..6.0, "r_s", accent, "slider_g57_r") { v -> vm.updateEventHorizon { it.copy(probeRadiusInRs = v) } }
      }
      GravitationMode.NEUTRON_STARS -> {
        val p = s.neutronStarParams
        LabSliderRow("Mass M", p.massSolar, 0.5..2.8, "M☉", accent, "slider_g58_m") { v -> vm.updateNeutronStar { it.copy(massSolar = v) } }
        LabSliderRow("Radius R", p.radiusKm, 7.0..18.0, "km", accent, "slider_g58_r") { v -> vm.updateNeutronStar { it.copy(radiusKm = v) } }
      }
      GravitationMode.GRAVITATIONAL_WAVES -> {
        val p = s.gravWaveParams
        Ci8ChipRow(GwPolarization.entries, p.polarization, { it.label }, "gw_g59", accent) { pol -> vm.updateGravWave { it.copy(polarization = pol) } }
        LabSliderRow("Strain h₀ (10⁻²¹)", p.amplitude1e21, 0.2..3.8, "", accent, "slider_g59_h") { v -> vm.updateGravWave { it.copy(amplitude1e21 = v) } }
        LabSliderRow("Frequency", p.frequencyHz, 0.5..5.0, "Hz", accent, "slider_g59_f") { v -> vm.updateGravWave { it.copy(frequencyHz = v) } }
        if (p.polarization == GwPolarization.INSPIRAL_CHIRP) {
          LabSliderRow("Chirp mass M_c", p.chirpMassSolar, 5.0..60.0, "M☉", accent, "slider_g59_mc") { v -> vm.updateGravWave { it.copy(chirpMassSolar = v) } }
        }
      }
      GravitationMode.COSMOLOGICAL_EXPANSION -> {
        val p = s.cosmologyParams
        Ci8ChipRow(CosmologyModelPreset.entries, p.preset, { it.label }, "cos_g60", accent) { pr -> vm.updateCosmology { it.copy(preset = pr) } }
        LabSliderRow("Redshift z", p.redshiftZ, 0.0..8.0, "", accent, "slider_g60_z") { v -> vm.updateCosmology { it.copy(redshiftZ = v) } }
      }
      GravitationMode.DARK_ENERGY_EXPANSION -> {
        val p = s.darkEnergyParams
        LabSliderRow("Dark energy Ω_Λ", p.omegaLambda, 0.0..0.90, "", accent, "slider_g62_ol") { v -> vm.updateDarkEnergy { it.copy(omegaLambda = v) } }
      }
      GravitationMode.SOLAR_SYSTEM_DYNAMICS -> {
        val p = s.solarSystemParams
        Ci8ChipRow(SolarSystemPreset.entries, p.preset, { it.label }, "sol_g63", accent) { pr -> vm.updateSolarSystem { it.copy(preset = pr) } }
        Ci8ChipRow(NBodyIntegratorChoice.entries, p.integrator, { it.label }, "solint_g63", accent) { ig -> vm.updateSolarSystem { it.copy(integrator = ig) } }
        LabSliderRow("Duration scale", p.durationScale, 0.3..1.8, "×", accent, "slider_g63_dur") { v -> vm.updateSolarSystem { it.copy(durationScale = v) } }
      }
      else -> GravitationCi9ControlsPanel(mode, s, accent, vm)
    }
  }
}
