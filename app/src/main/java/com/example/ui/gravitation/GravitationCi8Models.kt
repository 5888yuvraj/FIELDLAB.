package com.example.ui.gravitation

import androidx.compose.runtime.Immutable
import com.example.physics.gravitation.*
import com.example.physics.mechanics.MechanicsResult
import java.util.Locale
import kotlin.math.abs

// ---- Isolated per-concept parameter models for G44–G63 ----

@Immutable data class ChaosOrbitParams(val preset: ChaosSystemPreset = ChaosSystemPreset.PYTHAGOREAN, val log10Perturbation: Double = -4.0, val steps: Int = 500, val durationScale: Double = 1.0)
@Immutable data class OrbitPrecessionParams(val preset: PrecessionPreset = PrecessionPreset.MERCURY, val eccentricity: Double = 0.2056, val inclinationDeg: Double = 28.5, val orbitsToShow: Int = 8)
@Immutable data class NBodySimParams(val preset: NBodyPreset = NBodyPreset.RING_FIVE, val integrator: NBodyIntegratorChoice = NBodyIntegratorChoice.YOSHIDA_4, val softening: Double = 0.08, val durationScale: Double = 1.0)
@Immutable data class BarycenterParams(val preset: BarycenterPreset = BarycenterPreset.EARTH_MOON, val massRatioScale: Double = 1.0)
@Immutable data class BinaryStarParams(val m1Solar: Double = 1.4, val m2Solar: Double = 0.7, val semiMajorAu: Double = 1.8, val eccentricity: Double = 0.4)
@Immutable data class StarClusterParams(val starCount: Int = 14, val virialScale: Double = 0.85, val softening: Double = 0.22)
@Immutable data class GalacticRotationParams(val haloKind: HaloProfileKind = HaloProfileKind.NFW, val baryonicMass10e10: Double = 6.0, val diskScaleKpc: Double = 3.2, val haloScaleKpc: Double = 14.0, val vInfKmS: Double = 210.0, val queryRadiusKpc: Double = 12.0)
@Immutable data class GrFundamentalsParams(val massSolar: Double = 1.0, val radiusInRs: Double = 6.0)
@Immutable data class CurvedSpacetimeParams(val massSolar: Double = 10.0, val queryRadiusInRs: Double = 3.0, val angularMomentumDim: Double = 2.0)
@Immutable data class GravTimeDilationParams(val preset: CompactBodyPreset = CompactBodyPreset.EARTH, val emitterScale: Double = 1.0, val orbitSpeedKmS: Double = 3.874)
@Immutable data class GravLensingParams(val log10MassSolar: Double = 11.0, val log10ImpactRs: Double = 5.0, val sourceOffset: Double = 0.45)
@Immutable data class SchwarzschildParams(val preset: CompactBodyPreset = CompactBodyPreset.SUN, val log10MassSolar: Double = 0.0)
@Immutable data class BlackHoleParams(val log10MassSolar: Double = 1.0, val probeRadiusInRs: Double = 4.0)
@Immutable data class EventHorizonParams(val massSolar: Double = 10.0, val probeRadiusInRs: Double = 2.2)
@Immutable data class NeutronStarParams(val massSolar: Double = 1.4, val radiusKm: Double = 12.0)
@Immutable data class GravWaveParams(val polarization: GwPolarization = GwPolarization.PLUS, val amplitude1e21: Double = 1.2, val frequencyHz: Double = 2.0, val chirpMassSolar: Double = 28.0)
@Immutable data class CosmologyParamsUi(val preset: CosmologyModelPreset = CosmologyModelPreset.PLANCK_LCDM, val redshiftZ: Double = 1.5)
@Immutable data class DarkEnergyParams(val omegaLambda: Double = 0.685)
@Immutable data class SolarSystemParams(val preset: SolarSystemPreset = SolarSystemPreset.INNER_SYSTEM, val integrator: NBodyIntegratorChoice = NBodyIntegratorChoice.YOSHIDA_4, val durationScale: Double = 1.0)

internal object GravitationCi8Evaluator {

  private fun err(msg: String) = GravitationDisplaySnapshot(regimeLabel = "INVALID INPUT", errorMessage = msg)

  fun evaluate(mode: GravitationMode, s: GravitationUiState): GravitationDisplaySnapshot = when (mode) {
    GravitationMode.CHAOTIC_ORBITAL_DYNAMICS -> {
      val p = s.chaosParams
      when (val r = GravitationLabEngine.evaluateChaoticOrbits(p.preset, p.log10Perturbation, p.steps, p.durationScale)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.ChaoticOrbits(e, s.playbackPhase),
            formattedMetrics = listOf(
              Triple("λ_eff (3-body)", String.format(Locale.US, "%.3f", e.effectiveLyapunov), "1/t"),
              Triple("Final |Δr_pert|", gravFmt(e.finalSeparation), ""),
              Triple("2× step diff", gravFmt(e.numericalDiffAt2xSteps), ""),
              Triple("Lorenz λ (EF-19)", e.lorenzRefLyapunov?.let { String.format(Locale.US, "%.2f", it) } ?: "—", ""),
            ),
            regimeLabel = if (e.isChaoticRegime) "CHAOTIC" else "REGULAR/CONV.",
            interpretation = "Compares perturbation growth against step-doubling numerical error: chaos requires |Δr_pert| ≫ |Δr_2x|.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ORBIT_PRECESSION -> {
      val p = s.precessionParams
      when (val r = GravitationLabEngine.evaluateOrbitPrecession(p.preset, p.eccentricity, p.inclinationDeg, p.orbitsToShow)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.OrbitPrecession(e),
            formattedMetrics = listOf(
              Triple("GR Δφ / orbit", String.format(Locale.US, "%.4f", e.grAdvanceArcsecPerOrbit), "″"),
              Triple("GR / century", gravFmt(e.grAdvanceArcsecPerCentury), "″/cy"),
              Triple("J₂ dω/dt", e.j2AdvanceDegPerDay?.let { String.format(Locale.US, "%+.2f", it) } ?: "N/A", "°/d"),
              Triple("Visual exag.", gravFmt(e.visualExaggeration), "×"),
            ),
            regimeLabel = if (e.preset.isEarthSatellite) "J₂ DOMINANT" else "1PN GR ADVANCE",
            interpretation = "Periapsis rotates slowly due to spacetime curvature (1PN) or oblateness (J₂). Readouts are exact; rosette is exaggerated.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.NBODY_SIMULATION -> {
      val p = s.nBodyParams
      when (val r = GravitationLabEngine.evaluateNBodySim(p.preset, p.integrator, p.softening, p.durationScale, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.NBodySim(e),
            formattedMetrics = listOf(
              Triple("Max |ΔE/E|", String.format(Locale.US, "%.2e", e.maxRelEnergyError), ""),
              Triple("Max |ΔP|", String.format(Locale.US, "%.2e", e.maxMomentumError), ""),
              Triple("Max |ΔL|", String.format(Locale.US, "%.2e", e.maxAngularMomentumError), ""),
              Triple("Encounters", e.closeEncounterCount.toString(), ""),
            ),
            regimeLabel = if (e.isSymplectic) "SYMPLECTIC" else "ADAPTIVE",
            interpretation = "Bounded softened N-body evolution (${e.bodyLabels.size} bodies). Symplectic methods keep energy error bounded over long runs.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.BARYCENTRES -> {
      val p = s.barycenterParams
      when (val r = GravitationLabEngine.evaluateBarycenter(p.preset, p.massRatioScale)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Barycenter(e),
            formattedMetrics = listOf(
              Triple("From primary", gravFmt(e.distanceFromPrimaryM / 1000.0), "km"),
              Triple("From midpoint", gravFmt(e.offsetFromMidpointM / 1000.0), "km"),
              Triple("Primary R_p", gravFmt(e.primaryRadiusM / 1000.0), "km"),
              Triple("Inside body?", if (e.insidePrimary) "YES" else "NO", ""),
            ),
            regimeLabel = if (e.insidePrimary) "INTERNAL CM" else "EXTERNAL CM",
            interpretation = "All bodies orbit the mass-weighted barycentre R_cm, distinct from the unweighted geometric midpoint.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.BINARY_STAR_SYSTEMS -> {
      val p = s.binaryStarParams
      when (val r = GravitationLabEngine.evaluateBinaryStar(p.m1Solar, p.m2Solar, p.semiMajorAu, p.eccentricity, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.BinaryStar(e),
            formattedMetrics = listOf(
              Triple("Period T", String.format(Locale.US, "%.2f", e.periodYears), "yr"),
              Triple("Reduced μ", String.format(Locale.US, "%.3f", e.reducedMassSolar), "M☉"),
              Triple("v₁ / v₂", "${String.format(Locale.US, "%.1f", e.star1SpeedKmS)} / ${String.format(Locale.US, "%.1f", e.star2SpeedKmS)}", "km/s"),
              Triple("CM offset", String.format(Locale.US, "%.1e", e.barycenterOffsetAu), "AU"),
            ),
            regimeLabel = if (abs(e.m1Solar - e.m2Solar) < 0.05) "EQUAL MASS" else "UNEQUAL MASS",
            interpretation = "Both stars share the same period around the stationary barycentre; the lighter star sweeps the larger, faster ellipse.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.STAR_CLUSTERS -> {
      val p = s.starClusterParams
      when (val r = GravitationLabEngine.evaluateStarCluster(p.starCount, p.virialScale, p.softening, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.StarCluster(e),
            formattedMetrics = listOf(
              Triple("2K/|U| init→end", "${String.format(Locale.US, "%.2f", e.initialVirialRatio)}→${String.format(Locale.US, "%.2f", e.finalVirialRatio)}", ""),
              Triple("Bound / esc", "${e.boundCount} / ${e.escapedCount}", ""),
              Triple("Crossing t_c", String.format(Locale.US, "%.2f", e.crossingTime), "units"),
              Triple("Max |ΔE/E|", String.format(Locale.US, "%.2e", e.maxRelEnergyError), ""),
            ),
            regimeLabel = if (e.escapedCount == 0) "BOUND CLUSTER" else "${e.escapedCount} ESCAPING",
            interpretation = "Softened bounded cluster (${e.starCount} stars). Virialized systems oscillate near 2K/|U| ≈ 1.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.GALACTIC_ROTATION -> {
      val p = s.galacticParams
      when (val r = GravitationLabEngine.evaluateGalacticRotation(p.haloKind, p.baryonicMass10e10, p.diskScaleKpc, p.haloScaleKpc, p.vInfKmS, p.queryRadiusKpc)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.GalacticRotation(e, isDarkMatterFocus = false),
            formattedMetrics = listOf(
              Triple("v_total(r)", String.format(Locale.US, "%.1f", e.queryVTotalKmS), "km/s"),
              Triple("v_baryon(r)", String.format(Locale.US, "%.1f", e.queryVBaryonKmS), "km/s"),
              Triple("v_halo(r)", String.format(Locale.US, "%.1f", e.queryVHaloKmS), "km/s"),
              Triple("DM fraction", String.format(Locale.US, "%.1f%%", e.darkMatterFraction * 100.0), ""),
            ),
            regimeLabel = e.haloKind.label.uppercase(Locale.US),
            interpretation = "Baryonic matter predicts a falling Keplerian tail; an added halo sustains a flat outer rotation curve.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.GENERAL_RELATIVITY_FUNDAMENTALS -> {
      val p = s.grParams
      when (val r = GravitationLabEngine.evaluateGrFundamentals(p.massSolar, p.radiusInRs)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.GrFundamentals(e),
            formattedMetrics = listOf(
              Triple("g_tt = 1−r_s/r", String.format(Locale.US, "%.4f", e.gTt), ""),
              Triple("g_rr", String.format(Locale.US, "%.4f", e.gRr), ""),
              Triple("Clock dτ/dt", String.format(Locale.US, "%.4f", e.clockRateFactor), ""),
              Triple("Deflection α", gravFmt(e.lightDeflectionArcsec), "″"),
            ),
            regimeLabel = if (e.radiusInRs > 10.0) "WEAK FIELD" else "STRONG FIELD",
            interpretation = "Gravity manifests as spacetime curvature encoded in metric components g_tt and g_rr, bending both clocks and light.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.CURVED_SPACETIME -> {
      val p = s.curvedParams
      when (val r = GravitationLabEngine.evaluateCurvedSpacetime(p.massSolar, p.queryRadiusInRs, p.angularMomentumDim)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.CurvedSpacetime(e),
            formattedMetrics = listOf(
              Triple("r_s", String.format(Locale.US, "%.2f", e.schwarzschildRadiusKm), "km"),
              Triple("ds_prop / dr", String.format(Locale.US, "%.3f", e.properToCoordFactor), ""),
              Triple("ISCO", String.format(Locale.US, "%.2f", e.schwarzschildRadiusKm * 3.0), "km"),
              Triple("L̃ param", String.format(Locale.US, "%.2f", e.angularMomentumDim), ""),
            ),
            regimeLabel = "FLAMM SLICE",
            interpretation = "Flamm's paraboloid visualizes the stretched radial metric; proper radial distance exceeds coordinate dr near r_s.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.GRAVITATIONAL_TIME_DILATION -> {
      val p = s.timeDilationParams
      when (val r = GravitationLabEngine.evaluateGravitationalTimeDilation(p.preset, p.emitterScale, p.orbitSpeedKmS)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.GravTimeDilation(e),
            formattedMetrics = listOf(
              Triple("dτ_∞ / dτ_e", String.format(Locale.US, "%.6f", e.tauObsOverTauEmit), ""),
              Triple("Redshift z", gravFmt(e.redshiftZ), ""),
              Triple("GR drift", gravFmt(e.grDriftUsPerDay), "μs/d"),
              Triple("SR kin. drift", gravFmt(e.srKinematicDriftUsPerDay), "μs/d"),
            ),
            regimeLabel = if (e.weakFieldValid) "WEAK-FIELD OK" else "STRONG GR",
            interpretation = "Clocks deeper in a gravitational well tick slower than distant clocks — distinct from SR velocity time dilation.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.GRAVITATIONAL_LENSING -> {
      val p = s.lensingParams
      when (val r = GravitationLabEngine.evaluateGravitationalLensing(Math.pow(10.0, p.log10MassSolar), Math.pow(10.0, p.log10ImpactRs), p.sourceOffset)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.GravLensing(e),
            formattedMetrics = listOf(
              Triple("Deflection α", gravFmt(e.deflectionArcsec), "″"),
              Triple("Einstein θ_E", gravFmt(e.einsteinAngleArcsec), "″"),
              Triple("Images θ±/θ_E", "${String.format(Locale.US, "%.2f", e.imagePlusNorm)} / ${String.format(Locale.US, "%.2f", e.imageMinusNorm)}", ""),
              Triple("Total mag μ", String.format(Locale.US, "%.2f×", e.totalMagnification), ""),
            ),
            regimeLabel = if (e.weakFieldValid) "WEAK-FIELD" else "NEAR STRONG",
            interpretation = "Point-mass lensing splits a background source into two distorted images θ± around the Einstein angle θ_E.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.SCHWARZSCHILD_RADIUS -> {
      val p = s.schwarzschildParams
      when (val r = GravitationLabEngine.evaluateSchwarzschildRadius(p.preset, p.log10MassSolar)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.SchwarzschildRadius(e),
            formattedMetrics = listOf(
              Triple("r_s = 2GM/c²", gravFmt(e.schwarzschildRadiusM / 1000.0), "km"),
              Triple("Photon 1.5 r_s", gravFmt(e.photonSphereM / 1000.0), "km"),
              Triple("ISCO 3 r_s", gravFmt(e.iscoM / 1000.0), "km"),
              Triple("r_s / R_phys", gravFmt(e.compactnessRsOverR), ""),
            ),
            regimeLabel = if (e.compactnessRsOverR >= 1.0) "BLACK HOLE" else "EXTENDED BODY",
            interpretation = "An object becomes a Schwarzschild black hole only if compressed inside its gravitational radius r_s.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.BLACK_HOLES -> {
      val p = s.blackHoleParams
      when (val r = GravitationLabEngine.evaluateBlackHole(p.log10MassSolar, p.probeRadiusInRs)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.BlackHole(e),
            formattedMetrics = listOf(
              Triple("Horizon r_s", gravFmt(e.schwarzschildRadiusKm), "km"),
              Triple("Clock at probe", String.format(Locale.US, "%.4f", e.probeClockRate), ""),
              Triple("Hawking T_H", String.format(Locale.US, "%.2e", e.hawkingTempK), "K"),
              Triple("Period @ r", gravFmt(e.orbitalPeriodAtProbeS), "s"),
            ),
            regimeLabel = "SCHWARZSCHILD",
            interpretation = "Non-rotating black hole showing horizon (r_s), photon sphere (1.5 r_s), ISCO (3 r_s), and schematic accretion disc.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.EVENT_HORIZONS -> {
      val p = s.eventHorizonParams
      when (val r = GravitationLabEngine.evaluateEventHorizon(p.massSolar, p.probeRadiusInRs)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.EventHorizon(e),
            formattedMetrics = listOf(
              Triple("Tortoise r*/r_s", String.format(Locale.US, "%.2f", e.tortoiseRStarInRs), ""),
              Triple("c·dt/dr cone", String.format(Locale.US, "%.2f", e.schwarzschildSlopeDtDr), ""),
              Triple("K(r)/K(r_s)", String.format(Locale.US, "%.3f", e.kretschmannAtProbeNorm), ""),
              Triple("K at r_s", String.format(Locale.US, "%.2e", e.kretschmannAtHorizon), "m⁻⁴"),
            ),
            regimeLabel = "CAUSAL BOUNDARY",
            interpretation = "Light cones tip closed at r_s in Schwarzschild coordinates, yet curvature K stays strictly finite across the horizon.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.NEUTRON_STARS -> {
      val p = s.neutronStarParams
      when (val r = GravitationLabEngine.evaluateNeutronStar(p.massSolar, p.radiusKm)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.NeutronStar(e),
            formattedMetrics = listOf(
              Triple("GM/(Rc²)", String.format(Locale.US, "%.3f", e.compactnessGMOverRc2), ""),
              Triple("Redshift z", String.format(Locale.US, "%.3f", e.surfaceRedshiftZ), ""),
              Triple("ρ / ρ_nuc", String.format(Locale.US, "%.2f", e.densityToNuclear), "×"),
              Triple("v_esc / c", String.format(Locale.US, "%.3f", e.escapeSpeedFractionC), ""),
            ),
            regimeLabel = if (e.satisfiesBuchdahl) "BELOW BUCHDAHL" else "ABOVE BUCHDAHL",
            interpretation = "High compactness bends light and strongly redshifts surface emission; Buchdahl bound sits at GM/(Rc²) < 4/9.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.GRAVITATIONAL_WAVES -> {
      val p = s.gravWaveParams
      when (val r = GravitationLabEngine.evaluateGravitationalWaves(p.polarization, p.amplitude1e21, p.frequencyHz, p.chirpMassSolar, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.GravWave(e),
            formattedMetrics = listOf(
              Triple("Polarization", e.polarization.label, ""),
              Triple("Strain h₀", String.format(Locale.US, "%.1f×10⁻²¹", e.amplitude1e21), ""),
              Triple("Frequency", String.format(Locale.US, "%.2f", e.frequencyHz), "Hz"),
              Triple("Vis. amp", String.format(Locale.US, "%.1e", e.visualAmplification), "×"),
            ),
            regimeLabel = e.polarization.label.uppercase(Locale.US),
            interpretation = "Transverse-traceless waves alternately stretch and compress orthogonal axes of a ring of free test masses.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.COSMOLOGICAL_EXPANSION -> {
      val p = s.cosmologyParams
      when (val r = GravitationLabEngine.evaluateCosmologicalExpansion(p.preset, p.redshiftZ)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.CosmologyExpansion(e),
            formattedMetrics = listOf(
              Triple("Scale a(z)", String.format(Locale.US, "%.3f", e.scaleFactorA), ""),
              Triple("H(z)", String.format(Locale.US, "%.1f", e.hubbleKmSPerMpc), "km/s/Mpc"),
              Triple("Comoving D_C", String.format(Locale.US, "%.0f", e.comovingDistMpc), "Mpc"),
              Triple("Light-travel", String.format(Locale.US, "%.0f", e.lightTravelDistMpc), "Mpc"),
            ),
            regimeLabel = e.preset.label.uppercase(Locale.US),
            interpretation = "Age ≈ ${String.format(Locale.US, "%.2f", e.ageGyr)} Gyr, lookback = ${String.format(Locale.US, "%.2f", e.lookbackGyr)} Gyr, T_CMB(z) = ${String.format(Locale.US, "%.1f", e.cmbTempK)} K.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.DARK_MATTER_EFFECTS -> {
      val p = s.galacticParams
      when (val r = GravitationLabEngine.evaluateGalacticRotation(p.haloKind, p.baryonicMass10e10, p.diskScaleKpc, p.haloScaleKpc, p.vInfKmS, p.queryRadiusKpc)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.GalacticRotation(e, isDarkMatterFocus = true),
            formattedMetrics = listOf(
              Triple("DM fraction", String.format(Locale.US, "%.1f%%", e.darkMatterFraction * 100.0), ""),
              Triple("M_halo(r)", String.format(Locale.US, "%.2e", e.queryEnclosedHaloSolar), "M☉"),
              Triple("M_bar(r)", String.format(Locale.US, "%.2e", e.queryEnclosedBaryonSolar), "M☉"),
              Triple("v_total(r)", String.format(Locale.US, "%.1f", e.queryVTotalKmS), "km/s"),
            ),
            regimeLabel = "HALO DOMINANCE",
            interpretation = "Enclosed dark-matter mass dominates outer radii (r ≫ a_disk), lifting circular speed well above baryons alone.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.DARK_ENERGY_EXPANSION -> {
      val p = s.darkEnergyParams
      when (val r = GravitationLabEngine.evaluateDarkEnergyCompare(p.omegaLambda)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.DarkEnergyCompare(e),
            formattedMetrics = listOf(
              Triple("q₀ (now)", String.format(Locale.US, "%+.3f", e.currentQ0), ""),
              Triple("z_accel", e.transitionRedshiftZ?.let { String.format(Locale.US, "%.2f", it) } ?: "None", ""),
              Triple("Age ΛCDM", String.format(Locale.US, "%.2f", e.ageLcdmGyr), "Gyr"),
              Triple("Age EdS", String.format(Locale.US, "%.2f", e.ageEdSGyr), "Gyr"),
            ),
            regimeLabel = if (e.currentQ0 < 0.0) "ACCELERATING" else "DECELERATING",
            interpretation = "Adding Ω_Λ switches cosmic expansion from decelerating (q > 0) to accelerating (q < 0) at late times.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.SOLAR_SYSTEM_DYNAMICS -> {
      val p = s.solarSystemParams
      when (val r = GravitationLabEngine.evaluateSolarSystem(p.preset, p.integrator, p.durationScale, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.SolarSystem(e),
            formattedMetrics = listOf(
              Triple("Sun CM wobble", String.format(Locale.US, "%.4f", e.maxSunBarycenterOffsetAu), "AU"),
              Triple("Max |ΔE/E|", String.format(Locale.US, "%.2e", e.maxRelEnergyError), ""),
              Triple("Max |ΔL|", String.format(Locale.US, "%.2e", e.maxAngularMomentumError), ""),
              Triple("Duration", String.format(Locale.US, "%.1f", e.durationYears), "yr"),
            ),
            regimeLabel = e.preset.label.uppercase(Locale.US),
            interpretation = "Reduced-body barycentric Solar System via EF-7 (${e.integrator.label}); Jupiter noticeably displaces the Sun from the barycentre.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    else -> GravitationCi9Evaluator.evaluate(mode, s)
  }
}
