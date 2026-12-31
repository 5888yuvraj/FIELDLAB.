package com.example.ui.gravitation

import androidx.compose.runtime.Immutable
import com.example.physics.gravitation.*
import com.example.physics.mechanics.MechanicsResult
import java.util.Locale

// ---- Isolated per-concept parameter models for G64–G75 ----

@Immutable data class PlanetaryMotionParams(val preset: PlanetPreset = PlanetPreset.MARS, val semiMajorAu: Double = 1.5237, val eccentricity: Double = 0.0934, val includeJupiterPerturb: Boolean = true)
@Immutable data class MoonMotionParams(val preset: MoonSystemPreset = MoonSystemPreset.EARTH_MOON, val eccentricity: Double = 0.0549, val inclinationDeg: Double = 5.145)
@Immutable data class EclipseParams(val phaseAngleDeg: Double = 0.0, val nodalInclinationDeg: Double = 0.0, val distanceScale: Double = 1.0)
@Immutable data class TidalLockingParams(val preset: MoonSystemPreset = MoonSystemPreset.EARTH_MOON, val spinPeriodHours: Double = 24.0, val bulgeLagDeg: Double = 2.9)
@Immutable data class SmallBodyParams(val preset: SmallBodyPreset = SmallBodyPreset.HALLEY, val semiMajorAu: Double = 17.834, val eccentricity: Double = 0.967, val inclinationDeg: Double = 162.3)
@Immutable data class MeteorParams(val entrySpeedKmS: Double = 18.0, val entryAngleDeg: Double = 28.0, val initialMassKg: Double = 10.0)
@Immutable data class SpacecraftParams(val perturbChoice: SpacecraftPerturbChoice = SpacecraftPerturbChoice.J2_OBLATENESS, val altitudeKm: Double = 450.0, val eccentricity: Double = 0.08, val inclinationDeg: Double = 51.6)
@Immutable data class RocketPropulsionParams(val dryMassKg: Double = 2_000.0, val propellantMassKg: Double = 8_000.0, val ispS: Double = 320.0, val massFlowKgS: Double = 80.0, val pressureThrustN: Double = 0.0)
@Immutable data class MultiStageParams(val stageCount: Int = 2, val payloadKg: Double = 1_000.0, val s1DryKg: Double = 6_000.0, val s1PropKg: Double = 54_000.0, val s1IspS: Double = 285.0, val s2DryKg: Double = 2_000.0, val s2PropKg: Double = 16_000.0, val s2IspS: Double = 340.0)
@Immutable data class InterplanetaryParams(val preset: InterplanetaryMissionPreset = InterplanetaryMissionPreset.EARTH_MARS)
@Immutable data class ReentryParams(val preset: ReentryPreset = ReentryPreset.LEO_CAPSULE, val flightPathAngleDeg: Double = -2.2, val ballisticCoeffKgM2: Double = 320.0, val entrySpeedKmS: Double = 7.6)
@Immutable data class SpaceDebrisParams(val targetAltKm: Double = 550.0, val debrisAltOffsetKm: Double = 1.2, val relInclinationDeg: Double = 18.0, val positionSigmaM: Double = 800.0)

internal object GravitationCi9Evaluator {

  private fun err(msg: String) = GravitationDisplaySnapshot(regimeLabel = "INVALID INPUT", errorMessage = msg)

  fun evaluate(mode: GravitationMode, s: GravitationUiState): GravitationDisplaySnapshot = when (mode) {
    GravitationMode.PLANETARY_MOTION -> {
      val p = s.planetaryParams
      when (val r = GravitationLabEngine.evaluatePlanetaryMotion(p.preset, p.semiMajorAu, p.eccentricity, p.includeJupiterPerturb, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.PlanetaryMotion(e),
            formattedMetrics = listOf(
              Triple("Period T", String.format(Locale.US, "%.2f", e.periodYears), "yr"),
              Triple("Perihelion / Aphelion", "${String.format(Locale.US, "%.2f", e.perihelionAu)} / ${String.format(Locale.US, "%.2f", e.aphelionAu)}", "AU"),
              Triple("v_p / v_a", "${String.format(Locale.US, "%.1f", e.perihelionSpeedKmS)} / ${String.format(Locale.US, "%.1f", e.aphelionSpeedKmS)}", "km/s"),
              Triple("Jupiter Δr_max", String.format(Locale.US, "%.4f", e.maxPerturbOffsetAu), "AU"),
            ),
            regimeLabel = if (e.includeJupiterPerturb) "KEPLER + JUPITER" else "2-BODY KEPLER",
            interpretation = "Shows heliocentric elliptical motion via EF-7 alongside optional perturbation from Jupiter (Yoshida-4).",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.MOON_SATELLITE_MOTION -> {
      val p = s.moonParams
      when (val r = GravitationLabEngine.evaluateMoonMotion(p.preset, p.eccentricity, p.inclinationDeg, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.MoonMotion(e),
            formattedMetrics = listOf(
              Triple("Period T", String.format(Locale.US, "%.2f", e.periodDays), "d"),
              Triple("v_p / v_a", "${String.format(Locale.US, "%.2f", e.periapsisSpeedKmS)} / ${String.format(Locale.US, "%.2f", e.apoapsisSpeedKmS)}", "km/s"),
              Triple("Barycentre offset", gravFmt(e.barycenterFromPrimaryKm), "km"),
              Triple("Inside primary?", if (e.barycenterInsidePrimary) "YES" else "NO", ""),
            ),
            regimeLabel = e.preset.label.uppercase(Locale.US),
            interpretation = "Natural satellite and primary mutually orbit their common barycentre with exact EF-7 vis-viva speeds.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.LUNAR_SOLAR_ECLIPSES -> {
      val p = s.eclipseParams
      when (val r = GravitationLabEngine.evaluateEclipse(p.phaseAngleDeg, p.nodalInclinationDeg, p.distanceScale)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Eclipse(e),
            formattedMetrics = listOf(
              Triple("Classification", e.classification.label, ""),
              Triple("Sun / Moon angle", "${String.format(Locale.US, "%.3f", e.angularSunDeg)}° / ${String.format(Locale.US, "%.3f", e.angularMoonDeg)}°", ""),
              Triple("Umbra radius", String.format(Locale.US, "%+.0f", e.umbraRadiusAtTargetKm), "km"),
              Triple("Axis offset", String.format(Locale.US, "%.0f", e.moonOffsetFromAxisKm), "km"),
            ),
            regimeLabel = e.classification.label.uppercase(Locale.US),
            interpretation = "Small nodal inclination or perigee/apogee distance scale determines total vs annular solar or lunar eclipses.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.TIDES_TIDAL_LOCKING -> {
      val p = s.tidalLockingParams
      when (val r = GravitationLabEngine.evaluateTidalLocking(p.preset, p.spinPeriodHours, p.bulgeLagDeg)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.TidalLocking(e),
            formattedMetrics = listOf(
              Triple("Δa_tidal (EF-7)", String.format(Locale.US, "%.2e", e.tidalAccelMPerS2), "m/s²"),
              Triple("T_orb / T_spin", String.format(Locale.US, "%.2f", e.spinToOrbitRatio), "×"),
              Triple("Bulge lag δ", String.format(Locale.US, "%.1f", e.bulgeLagDeg), "°"),
              Triple("Est. despin τ", gravFmt(e.estimatedDespinMyr), "Myr"),
            ),
            regimeLabel = if (e.isSynchronouslyLocked) "TIDALLY LOCKED" else "DESPINNING",
            interpretation = "Tidal torque on a lagged bulge transfers angular momentum until spin period matches orbital period.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.COMETS_ASTEROIDS -> {
      val p = s.smallBodyParams
      when (val r = GravitationLabEngine.evaluateSmallBody(p.preset, p.semiMajorAu, p.eccentricity, p.inclinationDeg, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.SmallBody(e),
            formattedMetrics = listOf(
              Triple("q / Q", "${String.format(Locale.US, "%.2f", e.perihelionAu)} / ${String.format(Locale.US, "%.1f", e.aphelionAu)}", "AU"),
              Triple("Period T", String.format(Locale.US, "%.2f", e.periodYears), "yr"),
              Triple("v_p / v_a", "${String.format(Locale.US, "%.1f", e.perihelionSpeedKmS)} / ${String.format(Locale.US, "%.1f", e.aphelionSpeedKmS)}", "km/s"),
              Triple("Crosses 3 AU?", if (e.crossesFrostLine) "YES (ACTIVE)" else "NO", ""),
            ),
            regimeLabel = if (e.crossesFrostLine) "HIGH-e / FROST" else "BOUND ORBIT",
            interpretation = "Compares near-circular asteroids with highly eccentric comets; volatile activity depends on ice composition near r ≲ 3 AU.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.METEOR_TRAJECTORIES -> {
      val p = s.meteorParams
      when (val r = GravitationLabEngine.evaluateMeteorTrajectory(p.entrySpeedKmS, p.entryAngleDeg, p.initialMassKg)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.MeteorTrajectory(e),
            formattedMetrics = listOf(
              Triple("Outcome", e.outcomeLabel, ""),
              Triple("Peak decel", String.format(Locale.US, "%.1f", e.peakDecelG), "g"),
              Triple("Peak heat flux", String.format(Locale.US, "%.1f", e.peakHeatFluxMwM2), "MW/m²"),
              Triple("Mass remaining", String.format(Locale.US, "%.1f", e.remainingMassFraction * 100.0), "%"),
            ),
            regimeLabel = e.outcomeLabel.uppercase(Locale.US),
            interpretation = "Atmospheric drag scales as ρv² and heating as ρv³, rapidly ablating fast or low-mass meteoroids.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.SPACECRAFT_TRAJECTORIES -> {
      val p = s.spacecraftParams
      when (val r = GravitationLabEngine.evaluateSpacecraftTrajectory(p.perturbChoice, p.altitudeKm, p.eccentricity, p.inclinationDeg, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.SpacecraftTrajectory(e),
            formattedMetrics = listOf(
              Triple("Period T", String.format(Locale.US, "%.1f", e.periodMin), "min"),
              Triple("Δv (+100 km)", String.format(Locale.US, "%.1f", e.deltaVToRaise100KmMPerS), "m/s"),
              Triple("J₂ dΩ/dt", String.format(Locale.US, "%+.2f", e.raanDriftDegPerDay), "°/d"),
              Triple("Drag decay", String.format(Locale.US, "%.2f", e.finalAltitudeDropKm), "km"),
            ),
            regimeLabel = e.perturbChoice.label.uppercase(Locale.US),
            interpretation = "Demonstrates orbital insertion energy plus secular J₂ nodal regression and residual LEO drag.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ROCKET_PROPULSION -> {
      val p = s.rocketParams
      when (val r = GravitationLabEngine.evaluateRocketPropulsion(p.dryMassKg, p.propellantMassKg, p.ispS, p.massFlowKgS, p.pressureThrustN)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.RocketPropulsion(e),
            formattedMetrics = listOf(
              Triple("Thrust F", gravFmt(e.thrustN / 1000.0), "kN"),
              Triple("Exhaust v_e", gravFmt(e.exhaustVelocityMPerS), "m/s"),
              Triple("Ideal Δv", gravFmt(e.idealDeltaVMPerS), "m/s"),
              Triple("Net Δv (est.)", gravFmt(e.netDeltaVMPerS), "m/s"),
            ),
            regimeLabel = "TSIOLKOVSKY",
            interpretation = "Logarithmic mass ratio ln(m₀/m_f) drives Δv; gravity (≈${gravFmt(e.gravityLossEstMPerS)} m/s) & drag losses reduce net gain.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.MULTI_STAGE_ROCKETS -> {
      val p = s.multiStageParams
      when (val r = GravitationLabEngine.evaluateMultiStageRocket(p.payloadKg, p.s1DryKg, p.s1PropKg, p.s1IspS, p.s2DryKg, p.s2PropKg, p.s2IspS, p.stageCount)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.MultiStageRocket(e),
            formattedMetrics = listOf(
              Triple("Staged Δv", gravFmt(e.totalDeltaVMPerS), "m/s"),
              Triple("Equiv. SSTO Δv", gravFmt(e.equivalentSstoDeltaVMPerS), "m/s"),
              Triple("Staging gain", "+${gravFmt(e.stagingAdvantageMPerS)}", "m/s"),
              Triple("Payload frac.", String.format(Locale.US, "%.2f", e.payloadFraction * 100.0), "%"),
            ),
            regimeLabel = "${e.stageCount}-STAGE",
            interpretation = "Dropping empty tank mass mid-ascent sharply boosts effective mass ratio compared to an equivalent SSTO.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.INTERPLANETARY_TRAJECTORIES -> {
      val p = s.interplanetaryParams
      when (val r = GravitationLabEngine.evaluateInterplanetary(p.preset, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Interplanetary(e),
            formattedMetrics = listOf(
              Triple("TOF / Synodic", "${String.format(Locale.US, "%.0f", e.transferTimeDays)} / ${String.format(Locale.US, "%.0f", e.synodicPeriodDays)}", "d"),
              Triple("Phase angle", String.format(Locale.US, "%.1f", e.requiredPhaseAngleDeg), "°"),
              Triple("Dep. C₃ / v_∞", "${String.format(Locale.US, "%.1f", e.departureC3Km2S2)} / ${String.format(Locale.US, "%.2f", e.departureVInfKmS)}", ""),
              Triple("Ideal Δv total", String.format(Locale.US, "%.2f", e.totalIdealDeltaVKmS), "km/s"),
            ),
            regimeLabel = e.preset.label.uppercase(Locale.US),
            interpretation = "Minimum-energy patched-conic transfer reusing EF-7 Hohmann, synodic period, and hyperbolic excess C₃.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.REENTRY_DYNAMICS -> {
      val p = s.reentryParams
      when (val r = GravitationLabEngine.evaluateReentry(p.preset, p.flightPathAngleDeg, p.ballisticCoeffKgM2, p.entrySpeedKmS)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Reentry(e),
            formattedMetrics = listOf(
              Triple("Peak g-load", String.format(Locale.US, "%.1f", e.peakGLoad), "g"),
              Triple("Peak heat flux", String.format(Locale.US, "%.2f", e.peakHeatFluxMwM2), "MW/m²"),
              Triple("Impact/final v", String.format(Locale.US, "%.0f", e.touchdownSpeedMPerS), "m/s"),
              Triple("Flight time", String.format(Locale.US, "%.0f", e.flightTimeS), "s"),
            ),
            regimeLabel = e.preset.label.uppercase(Locale.US),
            interpretation = "Steeper entry angles spike peak g-load and heat flux; lower ballistic coefficient slows vehicles higher up.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.SPACE_DEBRIS_COLLISION -> {
      val p = s.debrisParams
      when (val r = GravitationLabEngine.evaluateSpaceDebris(p.targetAltKm, p.debrisAltOffsetKm, p.relInclinationDeg, p.positionSigmaM, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.SpaceDebris(e),
            formattedMetrics = listOf(
              Triple("Miss distance", gravFmt(e.missDistanceM), "m"),
              Triple("Rel. speed", String.format(Locale.US, "%.2f", e.relativeSpeedKmS), "km/s"),
              Triple("P_c (2D Gauss)", String.format(Locale.US, "%.2e", e.collisionProbability), ""),
              Triple("Risk tier", e.riskLabel, ""),
            ),
            regimeLabel = e.riskLabel,
            interpretation = "Evaluates conjunction miss distance and probabilistic collision risk P_c from position uncertainty σ.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    else -> err("Unhandled CI-9 mode ${mode.curriculumId}")
  }
}
