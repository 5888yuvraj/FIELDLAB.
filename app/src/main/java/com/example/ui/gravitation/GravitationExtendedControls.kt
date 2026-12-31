package com.example.ui.gravitation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.example.physics.gravitation.GravityBodyPreset
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabTokens
import com.example.ui.mechanics.LabSliderRow

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BodyPresetRow(
  selected: GravityBodyPreset,
  accentColor: Color,
  tagPrefix: String,
  bodies: List<GravityBodyPreset> = listOf(GravityBodyPreset.EARTH, GravityBodyPreset.MOON, GravityBodyPreset.MARS, GravityBodyPreset.JUPITER),
  onSelect: (GravityBodyPreset) -> Unit,
) {
  FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
  ) {
    bodies.forEach { b ->
      LabPresetChip(
        label = b.label,
        selected = selected == b,
        onClick = { onSelect(b) },
        accentColor = accentColor,
        testTag = "${tagPrefix}_${b.name.lowercase()}",
      )
    }
  }
}

@Composable
internal fun GravToggleRow(
  label: String,
  checked: Boolean,
  testTag: String,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().heightIn(min = LabTokens.spacing.minTouchTarget),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(text = label, style = LabTokens.typography.label, color = LabTokens.colors.textPrimary, modifier = Modifier.weight(1f))
    Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.testTag(testTag))
  }
}

@Composable
internal fun GravitationExtendedControlsPanel(
  mode: GravitationMode,
  s: GravitationUiState,
  accent: Color,
  vm: GravitationViewModel,
) {
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    when (mode) {
      GravitationMode.FIELD_STRENGTH -> {
        val p = s.fieldStrengthParams
        LabSliderRow("Source M (log₁₀)", p.mLogKg, 18.0..28.0, "kg", accent, "slider_g4_m") { v -> vm.updateFieldStrength { it.copy(mLogKg = v) } }
        LabSliderRow("Distance r (log₁₀)", p.distanceLogM, 5.0..9.0, "m", accent, "slider_g4_r") { v -> vm.updateFieldStrength { it.copy(distanceLogM = v) } }
      }
      GravitationMode.GRAVITATIONAL_POTENTIAL -> {
        val p = s.potentialParams
        LabSliderRow("Mass M₁ (log₁₀)", p.m1LogKg, 18.0..28.0, "kg", accent, "slider_g5_m1") { v -> vm.updatePotential { it.copy(m1LogKg = v) } }
        LabSliderRow("Radius r₁ (log₁₀)", p.r1LogM, 5.5..9.0, "m", accent, "slider_g5_r1") { v -> vm.updatePotential { it.copy(r1LogM = v) } }
        GravToggleRow("Add 2nd source M₂", p.secondEnabled, "toggle_g5_m2") { c -> vm.updatePotential { it.copy(secondEnabled = c) } }
        if (p.secondEnabled) {
          LabSliderRow("Mass M₂ (log₁₀)", p.m2LogKg, 18.0..27.0, "kg", accent, "slider_g5_m2") { v -> vm.updatePotential { it.copy(m2LogKg = v) } }
          LabSliderRow("Radius r₂ (log₁₀)", p.r2LogM, 5.5..9.0, "m", accent, "slider_g5_r2") { v -> vm.updatePotential { it.copy(r2LogM = v) } }
        }
      }
      GravitationMode.POTENTIAL_ENERGY -> {
        val p = s.potentialEnergyParams
        LabSliderRow("Test mass m₂", p.m2Kg, 100.0..5000.0, "kg", accent, "slider_g6_m2") { v -> vm.updatePotentialEnergy { it.copy(m2Kg = v) } }
        LabSliderRow("Start r₁", p.r1Km, 6378.0..15000.0, "km", accent, "slider_g6_r1") { v -> vm.updatePotentialEnergy { it.copy(r1Km = v) } }
        LabSliderRow("End r₂", p.r2Km, 6378.0..25000.0, "km", accent, "slider_g6_r2") { v -> vm.updatePotentialEnergy { it.copy(r2Km = v) } }
      }
      GravitationMode.FIELD_LINES -> {
        val p = s.fieldLinesParams
        LabSliderRow("Source M₁ (log₁₀)", p.m1LogKg, 8.0..14.0, "kg", accent, "slider_g7_m1") { v -> vm.updateFieldLines { it.copy(m1LogKg = v) } }
        GravToggleRow("Binary second sink M₂", p.binaryEnabled, "toggle_g7_bin") { c -> vm.updateFieldLines { it.copy(binaryEnabled = c) } }
        if (p.binaryEnabled) {
          LabSliderRow("Source M₂ (log₁₀)", p.m2LogKg, 8.0..14.0, "kg", accent, "slider_g7_m2") { v -> vm.updateFieldLines { it.copy(m2LogKg = v) } }
          LabSliderRow("Separation", p.separationM, 3.0..10.0, "m", accent, "slider_g7_sep") { v -> vm.updateFieldLines { it.copy(separationM = v) } }
        }
      }
      GravitationMode.FIELD_SUPERPOSITION -> {
        val p = s.superpositionParams
        GravToggleRow("Include 3rd source M₃", p.thirdEnabled, "toggle_g8_m3") { c -> vm.updateSuperposition { it.copy(thirdEnabled = c) } }
        LabSliderRow("Source M₁ (log₁₀)", p.m1LogKg, 9.0..13.0, "kg", accent, "slider_g8_m1") { v -> vm.updateSuperposition { it.copy(m1LogKg = v) } }
        LabSliderRow("Source M₂ (log₁₀)", p.m2LogKg, 9.0..13.0, "kg", accent, "slider_g8_m2") { v -> vm.updateSuperposition { it.copy(m2LogKg = v) } }
        LabSliderRow("Probe x", p.probeXM, -6.0..6.0, "m", accent, "slider_g8_px") { v -> vm.updateSuperposition { it.copy(probeXM = v) } }
        LabSliderRow("Probe y", p.probeYM, -5.0..5.0, "m", accent, "slider_g8_py") { v -> vm.updateSuperposition { it.copy(probeYM = v) } }
      }
      GravitationMode.GRAVITATIONAL_ACCELERATION -> {
        val p = s.gravityAccelParams
        BodyPresetRow(p.body, accent, "g9_body") { b -> vm.updateGravityAccel { it.copy(body = b) } }
        LabSliderRow("Test mass m", p.testMassKg, 1.0..100.0, "kg", accent, "slider_g9_m") { v -> vm.updateGravityAccel { it.copy(testMassKg = v) } }
        LabSliderRow("Fall time t", p.fallTimeS, 1.0..15.0, "s", accent, "slider_g9_t") { v -> vm.updateGravityAccel { it.copy(fallTimeS = v) } }
      }
      GravitationMode.ALTITUDE_VARIATION -> {
        val p = s.altitudeParams
        BodyPresetRow(p.body, accent, "g10_body") { b -> vm.updateAltitude { it.copy(body = b) } }
        LabSliderRow("Altitude h", p.altitudeKm, 0.0..10000.0, "km", accent, "slider_g10_h") { v -> vm.updateAltitude { it.copy(altitudeKm = v) } }
      }
      GravitationMode.DEPTH_VARIATION -> {
        val p = s.depthParams
        LabSliderRow("Depth d", p.depthKm, 0.0..6378.0, "km", accent, "slider_g11_d") { v -> vm.updateDepth { it.copy(depthKm = v) } }
        LabSliderRow("Core/mantle ρ ratio", p.coreDensityRatio, 1.0..4.0, "×", accent, "slider_g11_rho") { v -> vm.updateDepth { it.copy(coreDensityRatio = v) } }
      }
      GravitationMode.LATITUDE_VARIATION -> {
        val p = s.latitudeParams
        LabSliderRow("Latitude φ", p.latitudeDeg, -90.0..90.0, "deg", accent, "slider_g12_lat") { v -> vm.updateLatitude { it.copy(latitudeDeg = v) } }
        LabSliderRow("Spin rate scale", p.rotationScale, 0.0..2.5, "×ω⊕", accent, "slider_g12_w") { v -> vm.updateLatitude { it.copy(rotationScale = v) } }
      }
      GravitationMode.SHIELDING_MISCONCEPTIONS -> {
        val p = s.shieldingParams
        GravToggleRow("Insert passive mass barrier", p.barrierEnabled, "toggle_g13_bar") { c -> vm.updateShielding { it.copy(barrierEnabled = c) } }
        LabSliderRow("Barrier mass (log₁₀)", p.barrierLogKg, 9.0..13.0, "kg", accent, "slider_g13_mb") { v -> vm.updateShielding { it.copy(barrierLogKg = v) } }
        LabSliderRow("Probe x", p.probeXM, 1.8..6.8, "m", accent, "slider_g13_px") { v -> vm.updateShielding { it.copy(probeXM = v) } }
      }
      GravitationMode.SPHERICAL_POTENTIAL -> {
        val p = s.spherePotentialParams
        LabSliderRow("Query ratio r / R", p.queryRatioR, 0.0..3.0, "R", accent, "slider_g14_r") { v -> vm.updateSpherePotential { it.copy(queryRatioR = v) } }
      }
      GravitationMode.UNIFORM_SPHERE_FIELD -> {
        val p = s.sphereFieldParams
        LabSliderRow("Query ratio r / R", p.queryRatioR, 0.0..3.0, "R", accent, "slider_g15_r") { v -> vm.updateSphereField { it.copy(queryRatioR = v) } }
      }
      GravitationMode.KEPLER_FIRST -> {
        val p = s.keplerFirstParams
        LabSliderRow("Semi-major a", p.semiMajorAu, 0.4..5.0, "AU", accent, "slider_g16_a") { v -> vm.updateKeplerFirst { it.copy(semiMajorAu = v) } }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..0.85, "", accent, "slider_g16_e") { v -> vm.updateKeplerFirst { it.copy(eccentricity = v) } }
        LabSliderRow("True anomaly ν", p.trueAnomalyDeg, 0.0..360.0, "deg", accent, "slider_g16_nu") { v -> vm.updateKeplerFirst { it.copy(trueAnomalyDeg = v) } }
      }
      GravitationMode.KEPLER_SECOND -> {
        val p = s.keplerSecondParams
        LabSliderRow("Eccentricity e", p.eccentricity, 0.05..0.80, "", accent, "slider_g17_e") { v -> vm.updateKeplerSecond { it.copy(eccentricity = v) } }
        LabSliderRow("Sweep Δt / T", p.sweepFraction, 0.03..0.20, "", accent, "slider_g17_dt") { v -> vm.updateKeplerSecond { it.copy(sweepFraction = v) } }
      }
      GravitationMode.KEPLER_THIRD -> {
        val p = s.keplerThirdParams
        LabSliderRow("Central mass", p.centralMassSolar, 0.2..5.0, "M☉", accent, "slider_g18_m") { v -> vm.updateKeplerThird { it.copy(centralMassSolar = v) } }
        LabSliderRow("Custom orbit a", p.customSemiMajorAu, 0.4..30.0, "AU", accent, "slider_g18_a") { v -> vm.updateKeplerThird { it.copy(customSemiMajorAu = v) } }
      }
      GravitationMode.CIRCULAR_ORBITS -> {
        val p = s.circularOrbitParams
        BodyPresetRow(p.body, accent, "g19_body", listOf(GravityBodyPreset.EARTH, GravityBodyPreset.MOON, GravityBodyPreset.MARS)) { b -> vm.updateCircularOrbit { it.copy(body = b) } }
        LabSliderRow("Altitude h", p.altitudeKm, 160.0..36000.0, "km", accent, "slider_g19_h") { v -> vm.updateCircularOrbit { it.copy(altitudeKm = v) } }
        LabSliderRow("Orbit phase", p.phaseDeg, 0.0..360.0, "deg", accent, "slider_g19_ph") { v -> vm.updateCircularOrbit { it.copy(phaseDeg = v) } }
      }
      GravitationMode.ELLIPTICAL_ORBITS -> {
        val p = s.ellipticalOrbitParams
        LabSliderRow("Periapsis alt", p.periapsisAltKm, 200.0..10000.0, "km", accent, "slider_g20_hp") { v -> vm.updateEllipticalOrbit { it.copy(periapsisAltKm = v) } }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.05..0.80, "", accent, "slider_g20_e") { v -> vm.updateEllipticalOrbit { it.copy(eccentricity = v) } }
        LabSliderRow("Mean anomaly M", p.meanAnomalyDeg, 0.0..360.0, "deg", accent, "slider_g20_m") { v -> vm.updateEllipticalOrbit { it.copy(meanAnomalyDeg = v) } }
      }
      GravitationMode.ORBITAL_VELOCITY -> {
        val p = s.orbitalVelocityParams
        BodyPresetRow(p.body, accent, "g21_body", listOf(GravityBodyPreset.EARTH, GravityBodyPreset.MOON, GravityBodyPreset.MARS)) { b -> vm.updateOrbitalVelocity { it.copy(body = b) } }
        LabSliderRow("Altitude h", p.altitudeKm, 160.0..36000.0, "km", accent, "slider_g21_h") { v -> vm.updateOrbitalVelocity { it.copy(altitudeKm = v) } }
        LabSliderRow("Speed ratio v/v_c", p.speedRatio, 0.7..1.7, "", accent, "slider_g21_vr") { v -> vm.updateOrbitalVelocity { it.copy(speedRatio = v) } }
      }
      GravitationMode.ORBITAL_PERIOD -> {
        val p = s.orbitalPeriodParams
        BodyPresetRow(p.body, accent, "g22_body", listOf(GravityBodyPreset.EARTH, GravityBodyPreset.MOON, GravityBodyPreset.MARS)) { b -> vm.updateOrbitalPeriod { it.copy(body = b) } }
        LabSliderRow("Altitude h", p.altitudeKm, 160.0..40000.0, "km", accent, "slider_g22_h") { v -> vm.updateOrbitalPeriod { it.copy(altitudeKm = v) } }
      }
      GravitationMode.GEOSTATIONARY_SATELLITES -> {
        val p = s.geostationaryParams
        LabSliderRow("Inclination i", p.inclinationDeg, 0.0..45.0, "deg", accent, "slider_g23_i") { v -> vm.updateGeostationary { it.copy(inclinationDeg = v) } }
        LabSliderRow("Eccentricity e", p.eccentricity, 0.0..0.25, "", accent, "slider_g23_e") { v -> vm.updateGeostationary { it.copy(eccentricity = v) } }
        LabSliderRow("Period / T_sid", p.periodRatio, 0.8..1.2, "", accent, "slider_g23_t") { v -> vm.updateGeostationary { it.copy(periodRatio = v) } }
        GravToggleRow("Prograde (eastward)", p.prograde, "toggle_g23_pro") { c -> vm.updateGeostationary { it.copy(prograde = c) } }
      }
      else -> GravitationCelestialControlsPanel(mode, s, accent, vm)
    }
  }
}
