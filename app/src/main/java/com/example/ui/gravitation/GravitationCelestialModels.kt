package com.example.ui.gravitation

import androidx.compose.runtime.Immutable
import com.example.physics.gravitation.*
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.orbits.OrbitalConstants
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max

// ---- Isolated per-concept parameter models for G24–G43 ----

@Immutable data class PolarSatelliteParams(val altitudeKm: Double = 700.0, val inclinationDeg: Double = 98.2, val orbitCount: Int = 3)
@Immutable data class LeoParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val altitudeKm: Double = 400.0, val inclinationDeg: Double = 51.6)
@Immutable data class MeoParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val altitudeKm: Double = 20_200.0, val inclinationDeg: Double = 55.0)
@Immutable data class GeosynchronousParams(val inclinationDeg: Double = 35.0, val eccentricity: Double = 0.12, val argPeriapsisDeg: Double = 270.0, val periodRatio: Double = 1.0, val prograde: Boolean = true)
@Immutable data class EscapeVelocityParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val altitudeKm: Double = 0.0, val speedRatioToEsc: Double = 1.0)
@Immutable data class EscapeEnergyParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val altitudeKm: Double = 400.0, val massKg: Double = 1000.0, val speedRatioToEsc: Double = 1.0)
@Immutable data class OrbitalEnergyParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val periapsisAltKm: Double = 500.0, val eccentricity: Double = 0.45)
@Immutable data class TransferOrbitParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val r1AltKm: Double = 400.0, val r2AltKm: Double = 35_786.0, val biEllipticRatio: Double = 1.6)
@Immutable data class HohmannParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val r1AltKm: Double = 400.0, val r2AltKm: Double = 35_786.0, val ispS: Double = 320.0)
@Immutable data class InclinationParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val altitudeKm: Double = 400.0, val inclinationDeg: Double = 28.5, val deltaInclinationDeg: Double = 15.0)
@Immutable data class EccentricityParams(val periapsisAltKm: Double = 600.0, val eccentricity: Double = 0.55)
@Immutable data class PerturbationParams(val model: PerturbationModelKind = PerturbationModelKind.J2_OBLATENESS, val altitudeKm: Double = 600.0, val inclinationDeg: Double = 55.0, val eccentricity: Double = 0.25, val durationOrbits: Double = 3.0)
@Immutable data class TidalForcesParams(val pair: TidalPairPreset = TidalPairPreset.MOON_ON_EARTH, val distanceScale: Double = 1.0)
@Immutable data class RocheLimitParams(val preset: RochePreset = RochePreset.EARTH_MOON, val primaryDensity: Double = 5514.0, val satelliteDensity: Double = 3344.0, val queryRadii: Double = 2.6)
@Immutable data class HillSphereParams(val preset: HillPreset = HillPreset.SUN_EARTH, val eccentricity: Double = 0.0167, val massScale: Double = 1.0)
@Immutable data class LagrangePointsParams(val log10MuStar: Double = -1.915)
@Immutable data class SlingshotParams(val preset: FlybyPreset = FlybyPreset.JUPITER_VOYAGER, val vInfKmS: Double = 10.5, val inAngleDeg: Double = -90.0, val periapsisRadii: Double = 2.0, val passBehind: Boolean = true)
@Immutable data class TwoBodyProblemParams(val massRatio: Double = 0.4, val eccentricity: Double = 0.45, val separationAu: Double = 1.0)
@Immutable data class ThreeBodyParams(val preset: ThreeBodyPreset = ThreeBodyPreset.FIGURE_EIGHT, val durationScale: Double = 1.0, val useSymplectic: Boolean = true)
@Immutable data class Cr3bpParams(val preset: Cr3bpPreset = Cr3bpPreset.EARTH_MOON_LYAP, val perturbationOffset: Double = 0.015, val durationDim: Double = 8.0)

internal object GravitationCelestialEvaluator {

  private fun err(msg: String) = GravitationDisplaySnapshot(regimeLabel = "INVALID INPUT", errorMessage = msg)

  private fun fmtHrs(s: Double): String {
    val hrs = s / 3600.0
    return if (hrs < 2.0) String.format(Locale.US, "%.1f min", s / 60.0)
    else if (hrs < 72.0) String.format(Locale.US, "%.2f h", hrs)
    else String.format(Locale.US, "%.2f d", s / OrbitalConstants.DAY_S)
  }

  fun evaluate(mode: GravitationMode, s: GravitationUiState): GravitationDisplaySnapshot = when (mode) {
    GravitationMode.POLAR_SATELLITES -> {
      val p = s.polarParams
      when (val r = GravitationLabEngine.evaluatePolarSatellite(p.altitudeKm, p.inclinationDeg, p.orbitCount)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.PolarSatellite(e, s.playbackPhase),
            formattedMetrics = listOf(
              Triple("Inclination i", String.format(Locale.US, "%.1f", e.inclinationDeg), "°"),
              Triple("Period T", fmtHrs(e.periodS), ""),
              Triple("Max |lat|", String.format(Locale.US, "%.1f", e.maxLatitudeDeg), "°"),
              Triple("J₂ dΩ/dt", String.format(Locale.US, "%+.2f", e.nodalPrecessionDegPerDay), "°/day"),
            ),
            regimeLabel = if (e.isNearSunSync) "SUN-SYNC (SSO)" else "POLAR LEO",
            interpretation = "Near-polar inclination sweeps over both poles as Earth rotates beneath, producing westward-shifted ground tracks.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.LOW_EARTH_ORBIT -> {
      val p = s.leoParams
      when (val r = GravitationLabEngine.evaluateLeoOrbit(p.body, p.altitudeKm, p.inclinationDeg)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          val m = mutableListOf(
            Triple("Speed v_c", String.format(Locale.US, "%.2f", e.speedMPerS / 1000.0), "km/s"),
            Triple("Period T", fmtHrs(e.periodS), ""),
            Triple("Orbits / day", String.format(Locale.US, "%.2f", e.orbitsPerDay), ""),
            Triple("Energy ε", String.format(Locale.US, "%.2f", e.specificEnergyJPerKg / 1e6), "MJ/kg"),
          )
          e.atmDensityKgM3?.let { m.add(Triple("Est. atm ρ", gravFmt(it), "kg/m³")) }
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.OrbitRegime(e),
            formattedMetrics = m,
            regimeLabel = e.regime?.name ?: "LOW ORBIT",
            interpretation = "LEO orbits complete ~14–16 revolutions/day at ~7.5–7.8 km/s with negative specific energy and residual atmospheric drag.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.MEDIUM_EARTH_ORBIT -> {
      val p = s.meoParams
      when (val r = GravitationLabEngine.evaluateMeoOrbit(p.body, p.altitudeKm, p.inclinationDeg)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.OrbitRegime(e),
            formattedMetrics = listOf(
              Triple("Speed v_c", String.format(Locale.US, "%.2f", e.speedMPerS / 1000.0), "km/s"),
              Triple("Period T", fmtHrs(e.periodS), ""),
              Triple("Orbits / day", String.format(Locale.US, "%.2f", e.orbitsPerDay), ""),
              Triple("Energy ε", String.format(Locale.US, "%.2f", e.specificEnergyJPerKg / 1e6), "MJ/kg"),
            ),
            regimeLabel = e.regime?.name ?: "MEO",
            interpretation = "MEO spans 2,000–35,786 km, ideal for GNSS constellations (GPS ~20,200 km, ~12 h period) with negligible drag.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.GEOSYNCHRONOUS_ORBITS -> {
      val p = s.geosyncParams
      when (val r = GravitationLabEngine.evaluateGeosynchronous(p.inclinationDeg, p.eccentricity, p.argPeriapsisDeg, p.periodRatio, p.prograde)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Geosynchronous(e, s.playbackPhase),
            formattedMetrics = listOf(
              Triple("Class", e.classification.substringBefore(" "), ""),
              Triple("Period T", fmtHrs(e.activePeriodS), ""),
              Triple("Semi-major alt", gravFmt(e.activeAltitudeKm), "km"),
              Triple("Max |lat|", String.format(Locale.US, "%.1f", e.maxLatitudeDeg), "°"),
            ),
            regimeLabel = e.classification,
            interpretation = if (e.isTrueGeostationary) "Exact GEO: circular, equatorial, prograde, and sidereal period." else "Geosynchronous ≠ geostationary: inclination or eccentricity traces a repeating 24 h sky loop.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ESCAPE_VELOCITY -> {
      val p = s.escapeVelParams
      when (val r = GravitationLabEngine.evaluateEscapeVelocity(p.body, p.altitudeKm, p.speedRatioToEsc)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.EscapeVelocity(e),
            formattedMetrics = listOf(
              Triple("v_esc(r)", String.format(Locale.US, "%.2f", e.escapeSpeedMPerS / 1000.0), "km/s"),
              Triple("v_circ(r)", String.format(Locale.US, "%.2f", e.circularSpeedMPerS / 1000.0), "km/s"),
              Triple("v_launch", String.format(Locale.US, "%.2f", e.launchSpeedMPerS / 1000.0), "km/s"),
              Triple("v_∞ excess", e.vInfinityMPerS?.let { String.format(Locale.US, "%.2f", it / 1000.0) } ?: "Bound", if (e.vInfinityMPerS != null) "km/s" else ""),
            ),
            regimeLabel = e.trajectoryClass,
            interpretation = "Escape velocity v_esc = √(2μ/r) = √2 v_c is independent of spacecraft mass and launch direction (neglecting impact/drag).",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ESCAPE_ENERGY -> {
      val p = s.escapeEnergyParams
      when (val r = GravitationLabEngine.evaluateEscapeEnergy(p.body, p.altitudeKm, p.massKg, p.speedRatioToEsc)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.EscapeEnergy(e),
            formattedMetrics = listOf(
              Triple("Specific ε", String.format(Locale.US, "%+.2f", e.specificTotalEnergyJPerKg / 1e6), "MJ/kg"),
              Triple("Total E = mε", gravFmt(e.totalMechanicalEnergyJ / 1e9), "GJ"),
              Triple("Min esc μ/r", String.format(Locale.US, "%.2f", e.specificEscapeEnergyMinJPerKg / 1e6), "MJ/kg"),
              Triple("K / |U| ratio", String.format(Locale.US, "%.3f", e.specificKineticJPerKg / max(1.0, abs(e.specificPotentialJPerKg))), ""),
            ),
            regimeLabel = e.regimeLabel,
            interpretation = "Zero total energy (K + U = 0) marks the exact parabolic escape threshold. Specific energy ε ignores mass; total E scales with m.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ORBITAL_ENERGY -> {
      val p = s.orbitalEnergyParams
      when (val r = GravitationLabEngine.evaluateOrbitalEnergy(p.body, p.periapsisAltKm, p.eccentricity)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.OrbitalEnergy(e),
            formattedMetrics = listOf(
              Triple("Orbit type", e.orbitType.name, ""),
              Triple("Energy ε", String.format(Locale.US, "%+.2f", e.specificEnergyJPerKg / 1e6), "MJ/kg"),
              Triple("Semi-major a", if (e.semiMajorAxisM.isInfinite()) "∞" else gravFmt(e.semiMajorAxisM / 1000.0), if (e.semiMajorAxisM.isInfinite()) "" else "km"),
              Triple("Period T", e.periodS?.let { fmtHrs(it) } ?: "Unbound", ""),
            ),
            regimeLabel = e.orbitType.name,
            interpretation = "Specific energy ε = −μ/(2a) determines whether a Keplerian conic is bound (ε < 0), parabolic (ε = 0), or hyperbolic (ε > 0).",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.TRANSFER_ORBITS -> {
      val p = s.transferParams
      when (val r = GravitationLabEngine.evaluateTransferOrbit(p.body, p.r1AltKm, p.r2AltKm, p.biEllipticRatio)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.TransferOrbit(e, s.playbackPhase),
            formattedMetrics = listOf(
              Triple("Hohmann Δv", String.format(Locale.US, "%.2f", e.hohmannDeltaVMPerS / 1000.0), "km/s"),
              Triple("Bi-elliptic Δv", String.format(Locale.US, "%.2f", e.biEllipticDeltaVMPerS / 1000.0), "km/s"),
              Triple("Hohmann TOF", fmtHrs(e.hohmannTimeS), ""),
              Triple("Bi-elliptic TOF", fmtHrs(e.biEllipticTimeS), ""),
            ),
            regimeLabel = if (e.isBiEllipticCheaper) "BI-ELLIPTIC WINS" else "HOHMANN WINS",
            interpretation = "Impulsive burns shift specific energy from ε₁ to transfer orbit(s) and finally ε₂. Bi-elliptic saves Δv only for very large r₂/r₁.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.HOHMANN_TRANSFERS -> {
      val p = s.hohmannParams
      when (val r = GravitationLabEngine.evaluateHohmannTransfer(p.body, p.r1AltKm, p.r2AltKm, p.ispS)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.HohmannTransfer(e, s.playbackPhase),
            formattedMetrics = listOf(
              Triple("Burn Δv₁", String.format(Locale.US, "%+.2f", e.deltaV1MPerS / 1000.0), "km/s"),
              Triple("Burn Δv₂", String.format(Locale.US, "%+.2f", e.deltaV2MPerS / 1000.0), "km/s"),
              Triple("Total Δv", String.format(Locale.US, "%.2f", e.totalDeltaVMPerS / 1000.0), "km/s"),
              Triple("TOF / Phase φ", "${fmtHrs(e.transferTimeS)} / ${String.format(Locale.US, "%.0f°", e.requiredPhaseAngleDeg)}", ""),
              Triple("v₁ → v_t1", "${String.format(Locale.US, "%.2f", e.v1CircularMPerS / 1000.0)}→${String.format(Locale.US, "%.2f", e.vTransferStartMPerS / 1000.0)}", "km/s"),
              Triple("Ideal prop frac", String.format(Locale.US, "%.1f", e.idealPropellantFraction * 100.0), "%"),
            ),
            regimeLabel = if (e.isSameOrbit) "SAME ORBIT" else if (e.isRaising) "ORBIT RAISING" else "ORBIT LOWERING",
            interpretation = "Two tangent impulsive burns join coplanar circular orbits r₁ and r₂ via a single half-ellipse with a_t = (r₁ + r₂)/2.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ORBITAL_INCLINATION -> {
      val p = s.inclinationParams
      when (val r = GravitationLabEngine.evaluateOrbitalInclination(p.body, p.altitudeKm, p.inclinationDeg, p.deltaInclinationDeg)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Inclination(e),
            formattedMetrics = listOf(
              Triple("Inclination i", String.format(Locale.US, "%.1f", e.inclinationDeg), "°"),
              Triple("Plane Δv(Δi)", String.format(Locale.US, "%.2f", e.planeChangeDeltaVMPerS / 1000.0), "km/s"),
              Triple("Orbital speed", String.format(Locale.US, "%.2f", e.orbitalSpeedMPerS / 1000.0), "km/s"),
              Triple("J₂ dΩ/dt", String.format(Locale.US, "%+.2f", e.nodalPrecessionDegPerDay), "°/day"),
            ),
            regimeLabel = if (e.inclinationDeg <= 90.0) "PROGRADE" else "RETROGRADE",
            interpretation = "Changing inclination rotates the angular momentum vector h at constant speed; Δv = 2v sin(|Δi|/2) rises steeply in fast LEO.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ORBITAL_ECCENTRICITY -> {
      val p = s.eccentricityParams
      when (val r = GravitationLabEngine.evaluateEccentricity(p.periapsisAltKm, p.eccentricity)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Eccentricity(e),
            formattedMetrics = listOf(
              Triple("Eccentricity e", String.format(Locale.US, "%.3f", e.eccentricity), ""),
              Triple("Conic type", e.orbitType.name, ""),
              Triple("Energy ε", String.format(Locale.US, "%+.2f", e.specificEnergyJPerKg / 1e6), "MJ/kg"),
              Triple("Asymptote θ", e.asymptoteAngleDeg?.let { String.format(Locale.US, "±%.1f°", it) } ?: "—", ""),
            ),
            regimeLabel = e.orbitType.name,
            interpretation = "Eccentricity shapes every two-body conic sharing periapsis r_p: circle (0), ellipse (<1), parabola (=1), hyperbola (>1).",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ORBITAL_PERTURBATIONS -> {
      val p = s.perturbationParams
      when (val r = GravitationLabEngine.evaluatePerturbation(p.model, p.altitudeKm, p.inclinationDeg, p.eccentricity, p.durationOrbits)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Perturbation(e, s.playbackPhase),
            formattedMetrics = listOf(
              Triple(e.metricAName, gravFmt(e.metricAValue), e.metricAUnit),
              Triple(e.metricBName, gravFmt(e.metricBValue), e.metricBUnit),
              Triple("Energy drift", String.format(Locale.US, "%.2e", e.energyChangeRel), "rel"),
              Triple("Conservative?", if (e.isConservative) "YES" else "NO", ""),
            ),
            regimeLabel = e.model.label,
            interpretation = "Compares ideal Keplerian two-body path (dashed) against selectable EF-7 perturbation model (${e.model.label}).",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.TIDAL_FORCES -> {
      val p = s.tidalParams
      when (val r = GravitationLabEngine.evaluateTidalForces(p.pair, p.distanceScale)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.TidalForces(e),
            formattedMetrics = listOf(
              Triple("Δa_tidal", gravFmt(e.tidalAccelMPerS2), "m/s²"),
              Triple("Δa / g_surf", gravFmt(e.ratioToSurfaceGravity), ""),
              Triple("Near diff", gravFmt(e.nearSideDiffMPerS2), "m/s²"),
              Triple("Far diff", gravFmt(e.farSideDiffMPerS2), "m/s²"),
            ),
            regimeLabel = "1/d³ TIDE",
            interpretation = "Tidal stretching scales as 2GMR/d³ — much faster falloff than 1/d² gravity — pulling near/far rims apart and squeezing poles.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ROCHE_LIMIT -> {
      val p = s.rocheParams
      when (val r = GravitationLabEngine.evaluateRocheLimit(p.preset, p.primaryDensity, p.satelliteDensity, p.queryRadii)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.RocheLimit(e),
            formattedMetrics = listOf(
              Triple("Rigid limit", String.format(Locale.US, "%.2f", e.rigidLimitInRadii), "R_p"),
              Triple("Fluid limit", String.format(Locale.US, "%.2f", e.fluidLimitInRadii), "R_p"),
              Triple("Query dist", String.format(Locale.US, "%.2f", e.queryDistanceInRadii), "R_p"),
              Triple("ρ_p / ρ_s", String.format(Locale.US, "%.2f", e.primaryDensityKgM3 / e.satelliteDensityKgM3), ""),
            ),
            regimeLabel = e.classification.substringBefore(" "),
            interpretation = "Fluid bodies deform and disrupt further out (~2.44 R_p(ρ_p/ρ_s)^(1/3)) than rigid bodies (~1.26 R_p(ρ_p/ρ_s)^(1/3)).",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.HILL_SPHERE -> {
      val p = s.hillParams
      when (val r = GravitationLabEngine.evaluateHillSphere(p.preset, p.eccentricity, p.massScale)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.HillSphere(e),
            formattedMetrics = listOf(
              Triple("Hill r_H(peri)", gravFmt(e.hillRadiusPeriM / 1e6), "Mm"),
              Triple("Circular r_H", gravFmt(e.hillRadiusCircM / 1e6), "Mm"),
              Triple("Stable ~0.4 r_H", gravFmt(e.approxStableZoneM / 1e6), "Mm"),
              Triple("r_H / a", String.format(Locale.US, "%.4f", e.fractionOfA), ""),
            ),
            regimeLabel = p.preset.label,
            interpretation = "Hill sphere approximates the secondary body's gravitational dominance zone at periapsis: r_H = a(1−e)(m/3M)^(1/3).",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.LAGRANGE_POINTS -> {
      val p = s.lagrangeParams
      when (val r = GravitationLabEngine.evaluateLagrangePoints(p.log10MuStar)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.LagrangePoints(e),
            formattedMetrics = listOf(
              Triple("Mass ratio μ*", String.format(Locale.US, "%.4f", e.muStar), ""),
              Triple("L₁ x / L₂ x", "${String.format(Locale.US, "%.2f", e.points.l1.x)} / ${String.format(Locale.US, "%.2f", e.points.l2.x)}", "dim"),
              Triple("L₄, L₅ stable?", if (e.triangularStable) "YES (μ*<0.0385)" else "NO (UNSTABLE)", ""),
              Triple("L₁–L₃ stable?", "NO (SADDLE)", ""),
            ),
            regimeLabel = if (e.triangularStable) "L₄/L₅ STABLE" else "ALL UNSTABLE",
            interpretation = "Equilibria where ∇Ω = 0 in the rotating CR3BP frame. Routh criterion requires μ* < 0.03852 for triangular stability.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.GRAVITATIONAL_SLINGSHOT -> {
      val p = s.slingshotParams
      when (val r = GravitationLabEngine.evaluateSlingshot(p.preset, p.vInfKmS, p.inAngleDeg, p.periapsisRadii, p.passBehind)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Slingshot(e),
            formattedMetrics = listOf(
              Triple("Turning δ", String.format(Locale.US, "%.1f", e.turningAngleDeg), "°"),
              Triple("Inertial Δv", String.format(Locale.US, "%.2f", e.inertialDeltaVMPerS / 1000.0), "km/s"),
              Triple("Δε_helio", String.format(Locale.US, "%+.1f", e.specificInertialEnergyChangeJPerKg / 1e6), "MJ/kg"),
              Triple("Planet Δε_rel", String.format(Locale.US, "%.2e", e.planetFrameEnergyDeltaJPerKg), "J/kg"),
            ),
            regimeLabel = if (e.isEnergyGain) "ENERGY GAIN" else "GRAVITY BRAKE",
            interpretation = "Speed |v_∞| stays unchanged in the planet frame, while turning the vector transfers energy to/from the planet in the inertial frame.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.TWO_BODY_PROBLEM -> {
      val p = s.twoBodyProblemParams
      when (val r = GravitationLabEngine.evaluateTwoBodyProblem(p.massRatio, p.eccentricity, p.separationAu, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.TwoBodyProblem(e),
            formattedMetrics = listOf(
              Triple("Reduced μ_red", gravFmt(e.reducedMassKg), "kg"),
              Triple("Period T", String.format(Locale.US, "%.1f", e.periodS / OrbitalConstants.DAY_S), "days"),
              Triple("Barycenter |R|", String.format(Locale.US, "%.2e", e.barycenterOffsetM), "m"),
              Triple("Momentum |P|", String.format(Locale.US, "%.2e", e.totalMomentumMag), "SI"),
            ),
            regimeLabel = "EXACT KEPLER",
            interpretation = "Both stars execute similar ellipses around the stationary center of mass; equivalent to one body of mass μ_red.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.THREE_BODY_PROBLEM -> {
      val p = s.threeBodyParams
      when (val r = GravitationLabEngine.evaluateThreeBodyProblem(p.preset, p.durationScale, p.useSymplectic, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.ThreeBodyProblem(e),
            formattedMetrics = listOf(
              Triple("Integrator", if (e.isSymplectic) "Yoshida-4" else "DOPRI5", ""),
              Triple("Max rel ΔE", String.format(Locale.US, "%.2e", e.maxRelEnergyError), ""),
              Triple("Max |ΔL|", String.format(Locale.US, "%.2e", e.maxAngularMomentumError), "SI"),
              Triple("Duration", e.durationLabel.substringBefore(" "), "norm"),
            ),
            regimeLabel = p.preset.label,
            interpretation = "Bounded numerical 3-body integration via EF-7. No general closed-form solution exists; watch energy/angular momentum drift.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.RESTRICTED_THREE_BODY -> {
      val p = s.cr3bpParams
      when (val r = GravitationLabEngine.evaluateRestrictedThreeBody(p.preset, p.perturbationOffset, p.durationDim, s.playbackPhase)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Cr3bp(e),
            formattedMetrics = listOf(
              Triple("Jacobi C_J", String.format(Locale.US, "%.4f", e.jacobiConstant), "dim"),
              Triple("Max |ΔC_J|", String.format(Locale.US, "%.2e", e.maxAbsJacobiError), ""),
              Triple("Mass ratio μ*", String.format(Locale.US, "%.5f", e.muStar), ""),
              Triple("Frame", "Rotating", "synodic"),
            ),
            regimeLabel = p.preset.label,
            interpretation = "Test particle moves under gravity + Coriolis + centrifugal forces in the rotating synodic frame; C_J = 2Ω − v² stays constant.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    else -> GravitationCi8Evaluator.evaluate(mode, s)
  }
}
