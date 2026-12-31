package com.example.ui.gravitation

import androidx.compose.runtime.Immutable
import com.example.physics.gravitation.*
import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsResult
import java.util.Locale
import kotlin.math.abs

// ---- Isolated per-concept parameter models for G4–G23 ----

@Immutable data class FieldStrengthParams(val mLogKg: Double = 24.78, val distanceLogM: Double = 6.80) {
  val massKg: Double get() = Math.pow(10.0, mLogKg)
  val distanceM: Double get() = Math.pow(10.0, distanceLogM)
}

@Immutable data class PotentialParams(val m1LogKg: Double = 24.78, val r1LogM: Double = 6.80, val secondEnabled: Boolean = false, val m2LogKg: Double = 22.86, val r2LogM: Double = 7.40) {
  val m1Kg: Double get() = Math.pow(10.0, m1LogKg)
  val r1M: Double get() = Math.pow(10.0, r1LogM)
  val m2Kg: Double get() = Math.pow(10.0, m2LogKg)
  val r2M: Double get() = Math.pow(10.0, r2LogM)
}

@Immutable data class PotentialEnergyParams(val m1LogKg: Double = 24.78, val m2Kg: Double = 1000.0, val r1Km: Double = 6378.0, val r2Km: Double = 6778.0) {
  val m1Kg: Double get() = Math.pow(10.0, m1LogKg)
}

@Immutable data class FieldLinesParams(val m1LogKg: Double = 11.0, val binaryEnabled: Boolean = true, val m2LogKg: Double = 10.6, val separationM: Double = 6.0) {
  val m1Kg: Double get() = Math.pow(10.0, m1LogKg)
  val m2Kg: Double get() = Math.pow(10.0, m2LogKg)
}

@Immutable data class SuperpositionParams(val m1LogKg: Double = 11.2, val m2LogKg: Double = 10.8, val thirdEnabled: Boolean = true, val m3LogKg: Double = 10.7, val probeXM: Double = 0.4, val probeYM: Double = 2.6) {
  val m1Kg: Double get() = Math.pow(10.0, m1LogKg)
  val m2Kg: Double get() = Math.pow(10.0, m2LogKg)
  val m3Kg: Double get() = Math.pow(10.0, m3LogKg)
}

@Immutable data class GravityAccelParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val testMassKg: Double = 12.0, val fallTimeS: Double = 5.0)
@Immutable data class AltitudeParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val altitudeKm: Double = 400.0)
@Immutable data class DepthParams(val depthKm: Double = 1500.0, val coreDensityRatio: Double = 2.4)
@Immutable data class LatitudeParams(val latitudeDeg: Double = 45.0, val rotationScale: Double = 1.0)
@Immutable data class ShieldingParams(val barrierEnabled: Boolean = true, val barrierLogKg: Double = 11.0, val probeXM: Double = 3.5) {
  val barrierMassKg: Double get() = Math.pow(10.0, barrierLogKg)
}
@Immutable data class SphereQueryParams(val queryRatioR: Double = 0.65, val mLogKg: Double = 24.78, val radiusKm: Double = 6378.0) {
  val massKg: Double get() = Math.pow(10.0, mLogKg)
}

@Immutable data class KeplerFirstParams(val semiMajorAu: Double = 1.0, val eccentricity: Double = 0.50, val trueAnomalyDeg: Double = 55.0)
@Immutable data class KeplerSecondParams(val semiMajorAu: Double = 1.0, val eccentricity: Double = 0.58, val sweepFraction: Double = 0.08)
@Immutable data class KeplerThirdParams(val centralMassSolar: Double = 1.0, val customSemiMajorAu: Double = 2.5)
@Immutable data class CircularOrbitParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val altitudeKm: Double = 400.0, val phaseDeg: Double = 40.0)
@Immutable data class EllipticalOrbitParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val periapsisAltKm: Double = 500.0, val eccentricity: Double = 0.45, val meanAnomalyDeg: Double = 65.0)
@Immutable data class OrbitalVelocityParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val altitudeKm: Double = 400.0, val speedRatio: Double = 1.0)
@Immutable data class OrbitalPeriodParams(val body: GravityBodyPreset = GravityBodyPreset.EARTH, val altitudeKm: Double = 20200.0)
@Immutable data class GeostationaryParams(val inclinationDeg: Double = 0.0, val eccentricity: Double = 0.0, val periodRatio: Double = 1.0, val prograde: Boolean = true)

internal fun gravFmt(v: Double): String {
  if (!v.isFinite()) return "—"
  val av = abs(v)
  return if (av == 0.0) "0.00" else if (av < 0.01 || av >= 10000.0) String.format(Locale.US, "%.2e", v) else String.format(Locale.US, "%.3f", v)
}

internal object GravitationExtendedEvaluator {

  private fun err(msg: String) = GravitationDisplaySnapshot(regimeLabel = "INVALID INPUT", errorMessage = msg)

  fun evaluate(mode: GravitationMode, s: GravitationUiState): GravitationDisplaySnapshot = when (mode) {
    GravitationMode.FIELD_STRENGTH -> {
      val p = s.fieldStrengthParams
      when (val r = GravitationLabEngine.evaluateFieldStrength(p.massKg, p.distanceM)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.FieldStrength(e),
            formattedMetrics = listOf(
              Triple("|g(r)|", gravFmt(e.magnitudeMPerS2), "m/s²"),
              Triple("|g(2r)|", gravFmt(e.doubledDistanceMagMPerS2), "m/s²"),
              Triple("gₓ component", gravFmt(e.fieldVector.x), "N/kg"),
              Triple("Distance r", gravFmt(e.distanceM / 1000.0), "km"),
            ),
            regimeLabel = "1/r² FIELD",
            interpretation = "Field strength g = F/m₀ points inward toward the source and falls by 4× when r doubles.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.GRAVITATIONAL_POTENTIAL -> {
      val p = s.potentialParams
      when (val r = GravitationLabEngine.evaluatePotential(p.m1Kg, p.r1M, if (p.secondEnabled) p.m2Kg else null, if (p.secondEnabled) p.r2M else null)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Potential(e),
            formattedMetrics = listOf(
              Triple("Φ(r)", gravFmt(e.potentialJPerKg), "J/kg"),
              Triple("v_esc = √(−2Φ)", gravFmt(e.escapeSpeedMPerS), "m/s"),
              Triple("−dΦ/dr check", gravFmt(e.fieldRadialFromGradient), "m/s²"),
              Triple("Grad error", String.format(Locale.US, "%.2e", e.gradientCheckError), "m/s²"),
            ),
            regimeLabel = "Φ(∞) = 0",
            interpretation = "Gravitational potential is negative everywhere around positive mass; radial slope yields g_r = −dΦ/dr.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.POTENTIAL_ENERGY -> {
      val p = s.potentialEnergyParams
      when (val r = GravitationLabEngine.evaluatePotentialEnergy(p.m1Kg, p.m2Kg, p.r1Km * 1000.0, p.r2Km * 1000.0)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.PotentialEnergy(e),
            formattedMetrics = listOf(
              Triple("U(r₁)", gravFmt(e.u1J), "J"),
              Triple("U(r₂)", gravFmt(e.u2J), "J"),
              Triple("Exact ΔU", gravFmt(e.deltaUJ), "J"),
              Triple("m₂g₁Δr approx", gravFmt(e.nearSurfaceApproxDeltaUJ), "J"),
            ),
            regimeLabel = if (e.deltaUJ >= 0.0) "LIFTING ΔU>0" else "FALLING ΔU<0",
            interpretation = "Moving farther from M requires positive external work ΔU = U(r₂) − U(r₁).",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.FIELD_LINES -> {
      val p = s.fieldLinesParams
      val half = p.separationM * 0.5
      val s1 = Vec3(if (p.binaryEnabled) -half else 0.0, 0.0, 0.0)
      val s2 = if (p.binaryEnabled) Vec3(half, 0.0, 0.0) else null
      when (val r = GravitationLabEngine.evaluateFieldLines(p.m1Kg, s1, if (p.binaryEnabled) p.m2Kg else null, s2, extentM = 8.0)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.FieldLines(e),
            formattedMetrics = listOf(
              Triple("Streamlines", e.streamlines.size.toString(), "RK2"),
              Triple("Saddle x₀", e.saddlePointM?.let { String.format(Locale.US, "%.2f", it.first) } ?: "None", "m"),
              Triple("Sources", if (p.binaryEnabled) "2" else "1", "sinks"),
              Triple("Direction", "Inward", "→ M"),
            ),
            regimeLabel = if (p.binaryEnabled) "BINARY SINKS" else "RADIAL SINK",
            interpretation = "Streamlines integrate directly along NewtonianGravitation.fieldAt; arrows point strictly inward toward masses.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.FIELD_SUPERPOSITION -> {
      val p = s.superpositionParams
      val list = mutableListOf(
        Triple("M₁", p.m1Kg, Vec3(-3.0, -0.8, 0.0)),
        Triple("M₂", p.m2Kg, Vec3(3.0, -0.6, 0.0)),
      )
      if (p.thirdEnabled) list.add(Triple("M₃", p.m3Kg, Vec3(0.0, 3.6, 0.0)))
      when (val r = GravitationLabEngine.evaluateFieldSuperposition(list, Vec3(p.probeXM, p.probeYM, 0.0))) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Superposition(e),
            formattedMetrics = listOf(
              Triple("|g_net|", gravFmt(e.netMagnitudeMPerS2), "m/s²"),
              Triple("Σ|gᵢ| scalar", gravFmt(e.scalarMagnitudeSumMPerS2), "m/s²"),
              Triple("Φ_net", gravFmt(e.potentialNetJPerKg), "J/kg"),
              Triple("Sources", e.sources.size.toString(), "active"),
            ),
            regimeLabel = "${e.sources.size}-BODY SUM",
            interpretation = "Total field is the vector sum g_net = Σgᵢ; opposing pulls partially cancel while negative potentials always add.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.GRAVITATIONAL_ACCELERATION -> {
      val p = s.gravityAccelParams
      when (val r = GravitationLabEngine.evaluateGravitationalAcceleration(p.body, p.testMassKg, p.fallTimeS)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.GravityAccel(e),
            formattedMetrics = listOf(
              Triple("Surface g₀", String.format(Locale.US, "%.3f", e.surfaceGravityMPerS2), "m/s²"),
              Triple("Weight F=mg₀", gravFmt(e.forceOnTestMassN), "N"),
              Triple("Final v(t)", String.format(Locale.US, "%.2f", e.finalSpeedMPerS), "m/s"),
              Triple("Drop y(t)", String.format(Locale.US, "%.2f", e.dropDistanceM), "m"),
            ),
            regimeLabel = p.body.label.uppercase(Locale.US),
            interpretation = "Force scales with test mass m, so acceleration a = F/m = g₀ stays strictly constant.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ALTITUDE_VARIATION -> {
      val p = s.altitudeParams
      when (val r = GravitationLabEngine.evaluateAltitudeGravity(p.body, p.altitudeKm)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Altitude(e),
            formattedMetrics = listOf(
              Triple("Exact g(h)", String.format(Locale.US, "%.4f", e.exactGMPerS2), "m/s²"),
              Triple("Linear g(h)", String.format(Locale.US, "%.4f", e.linearApproxGMPerS2), "m/s²"),
              Triple("g(h) / g₀", String.format(Locale.US, "%.3f", e.fractionalGravity), ""),
              Triple("Approx err", String.format(Locale.US, "%.2f", e.approxRelativeError * 100.0), "%"),
            ),
            regimeLabel = p.body.label.uppercase(Locale.US),
            interpretation = "At 400 km (ISS), Earth's gravity is still ~88% of g₀; astronauts are weightless due to free-fall orbit.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.DEPTH_VARIATION -> {
      val p = s.depthParams
      when (val r = GravitationLabEngine.evaluateDepthGravity(p.depthKm, p.coreDensityRatio)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Depth(e),
            formattedMetrics = listOf(
              Triple("Uniform g(d)", String.format(Locale.US, "%.3f", e.uniformSphereGMPerS2), "m/s²"),
              Triple("2-layer g(d)", String.format(Locale.US, "%.3f", e.twoLayerGMPerS2), "m/s²"),
              Triple("Depth d", String.format(Locale.US, "%.0f", e.depthKm), "km"),
              Triple("CMB depth", String.format(Locale.US, "%.0f", e.earthRadiusKm - e.coreRadiusKm), "km"),
            ),
            regimeLabel = "INTERIOR MODEL",
            interpretation = "Uniform density decays linearly to 0 at Earth's center; a denser core creates a higher peak near the CMB.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.LATITUDE_VARIATION -> {
      val p = s.latitudeParams
      when (val r = GravitationLabEngine.evaluateLatitudeGravity(p.latitudeDeg, p.rotationScale)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Latitude(e),
            formattedMetrics = listOf(
              Triple("Spherical g", String.format(Locale.US, "%.4f", e.sphericalRotatingGMPerS2), "m/s²"),
              Triple("WGS84/IGF g", String.format(Locale.US, "%.4f", e.ellipsoidReferenceGMPerS2), "m/s²"),
              Triple("ω²R cos²φ", String.format(Locale.US, "%.4f", e.centrifugalReductionMPerS2), "m/s²"),
              Triple("Plumb tilt", String.format(Locale.US, "%.2f", e.plumbDeflectionArcmin), "arcmin"),
            ),
            regimeLabel = "ROTATING EARTH",
            interpretation = "Earth's spin and equatorial bulge lower effective gravity from poles (~9.832 m/s²) to equator (~9.780 m/s²).",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.SHIELDING_MISCONCEPTIONS -> {
      val p = s.shieldingParams
      when (val r = GravitationLabEngine.evaluateShieldingMisconception(1e12, p.barrierEnabled, p.barrierMassKg, p.probeXM)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Shielding(e),
            formattedMetrics = listOf(
              Triple("|g| no barrier", gravFmt(e.gWithoutBarrier.magnitude()), "m/s²"),
              Triple("|g| barrier", gravFmt(e.gBarrierOnly.magnitude()), "m/s²"),
              Triple("|g| combined", gravFmt(e.gWithBarrier.magnitude()), "m/s²"),
              Triple("Δ|g| added", "+${gravFmt(e.deltaMagnitudeMPerS2)}", "m/s²"),
            ),
            regimeLabel = "NO SHIELDING",
            interpretation = "Inserting a massive barrier never blocks gravity — positive masses always add constructively.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.SPHERICAL_POTENTIAL -> {
      val p = s.spherePotentialParams
      when (val r = GravitationLabEngine.evaluateSphericalPotential(p.massKg, p.radiusKm * 1000.0, p.queryRatioR)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.SpherePotential(e),
            formattedMetrics = listOf(
              Triple("Φ_solid(r)", gravFmt(e.solidPotentialJPerKg), "J/kg"),
              Triple("Φ_shell(r)", gravFmt(e.shellPotentialJPerKg), "J/kg"),
              Triple("Φ(0)/Φ(R)", String.format(Locale.US, "%.3f", e.centerSolidPotentialJPerKg / e.surfacePotentialJPerKg), "solid"),
              Triple("Surface ΔΦ", String.format(Locale.US, "%.2e", e.boundaryContinuityError), "J/kg"),
            ),
            regimeLabel = if (p.queryRatioR < 1.0) "INTERIOR r<R" else "EXTERIOR r≥R",
            interpretation = "Potential is continuous at r = R. Solid spheres dip to 1.5 Φ(R) at center; hollow shells stay flat inside.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.UNIFORM_SPHERE_FIELD -> {
      val p = s.sphereFieldParams
      when (val r = GravitationLabEngine.evaluateUniformSphereField(p.massKg, p.radiusKm * 1000.0, p.queryRatioR)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.SphereField(e),
            formattedMetrics = listOf(
              Triple("g_solid(r)", gravFmt(e.solidFieldMPerS2), "m/s²"),
              Triple("g_shell(r)", gravFmt(e.shellFieldMPerS2), "m/s²"),
              Triple("M_enc / M", String.format(Locale.US, "%.3f", e.enclosedMassFraction), ""),
              Triple("Surface Δg", String.format(Locale.US, "%.2e", e.continuityErrorAtSurface), "m/s²"),
            ),
            regimeLabel = if (p.queryRatioR < 1.0) "INTERIOR r<R" else "EXTERIOR r≥R",
            interpretation = "Only mass inside radius r contributes. Inside a uniform solid sphere g ∝ r; inside a thin shell g = 0.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.KEPLER_FIRST -> {
      val p = s.keplerFirstParams
      when (val r = GravitationLabEngine.evaluateKeplerFirst(p.semiMajorAu, p.eccentricity, p.trueAnomalyDeg)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          val au = com.example.physics.orbits.OrbitalConstants.AU_M
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.KeplerFirst(e),
            formattedMetrics = listOf(
              Triple("Periapsis r_p", String.format(Locale.US, "%.3f", e.periapsisM / au), "AU"),
              Triple("Apoapsis r_a", String.format(Locale.US, "%.3f", e.apoapsisM / au), "AU"),
              Triple("Radius r(ν)", String.format(Locale.US, "%.3f", e.probeRadiusM / au), "AU"),
              Triple("|r₁+r₂−2a|", String.format(Locale.US, "%.2e", e.focusDistanceSumResidualM), "m"),
            ),
            regimeLabel = if (e.eccentricity < 0.01) "NEAR CIRCULAR" else "ELLIPSE",
            interpretation = "Planets move along ellipses with the Sun at one focus F₁; the empty focus sits at (−2ae, 0).",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.KEPLER_SECOND -> {
      val p = s.keplerSecondParams
      when (val r = GravitationLabEngine.evaluateKeplerSecond(p.semiMajorAu, p.eccentricity, p.sweepFraction)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.KeplerSecond(e),
            formattedMetrics = listOf(
              Triple("dA/dt = h/2", gravFmt(e.arealVelocityM2PerS), "m²/s"),
              Triple("v_peri mean", String.format(Locale.US, "%.2f", e.periapsisWedge.meanSpeedMPerS / 1000.0), "km/s"),
              Triple("v_apo mean", String.format(Locale.US, "%.2f", e.apoapsisWedge.meanSpeedMPerS / 1000.0), "km/s"),
              Triple("Area Δ rel", String.format(Locale.US, "%.3f", e.areaDifferenceRel * 100.0), "%"),
            ),
            regimeLabel = "EQUAL AREAS",
            interpretation = "Both wedges cover equal Δt and sweep identical area because faster motion near periapsis balances shorter r.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.KEPLER_THIRD -> {
      val p = s.keplerThirdParams
      when (val r = GravitationLabEngine.evaluateKeplerThird(p.centralMassSolar, p.customSemiMajorAu)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.KeplerThird(e),
            formattedMetrics = listOf(
              Triple("Period T", String.format(Locale.US, "%.3f", e.customPeriodYears), "yr"),
              Triple("T² / a³", String.format(Locale.US, "%.4f", e.customT2OverA3Solar), "yr²/AU³"),
              Triple("a (custom)", String.format(Locale.US, "%.2f", e.customSemiMajorAxisAu), "AU"),
              Triple("4π² / GM", gravFmt(e.keplerConstantS2PerM3), "s²/m³"),
            ),
            regimeLabel = "SLOPE = 3/2",
            interpretation = "On a log–log plot of period vs semi-major axis, all bound planets share slope 1.5 fixed by central mass M.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.CIRCULAR_ORBITS -> {
      val p = s.circularOrbitParams
      when (val r = GravitationLabEngine.evaluateCircularOrbit(p.body, p.altitudeKm, p.phaseDeg)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.CircularOrbit(e),
            formattedMetrics = listOf(
              Triple("Speed v_c", String.format(Locale.US, "%.3f", e.speedMPerS / 1000.0), "km/s"),
              Triple("Period T", String.format(Locale.US, "%.1f", e.periodS / 60.0), "min"),
              Triple("v_esc / v_c", String.format(Locale.US, "%.4f", e.speedRatioToEscape), "≈√2"),
              Triple("Energy ε", gravFmt(e.specificTotalEnergyJPerKg * 1e-6), "MJ/kg"),
            ),
            regimeLabel = e.regime?.name ?: p.body.label.uppercase(Locale.US),
            interpretation = "Gravity provides exact centripetal acceleration v²/r = μ/r² while total energy ε = −μ/(2r) remains constant.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ELLIPTICAL_ORBITS -> {
      val p = s.ellipticalOrbitParams
      when (val r = GravitationLabEngine.evaluateEllipticalOrbit(p.body, p.periapsisAltKm, p.eccentricity, p.meanAnomalyDeg)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.EllipticalOrbit(e),
            formattedMetrics = listOf(
              Triple("v_p / v_a", "${String.format(Locale.US, "%.2f", e.periapsisSpeedMPerS / 1000.0)} / ${String.format(Locale.US, "%.2f", e.apoapsisSpeedMPerS / 1000.0)}", "km/s"),
              Triple("r_p / r_a", "${String.format(Locale.US, "%.0f", e.periapsisM / 1000.0)} / ${String.format(Locale.US, "%.0f", e.apoapsisM / 1000.0)}", "km"),
              Triple("Flight γ", String.format(Locale.US, "%.1f", e.flightPathAngleRad * 180.0 / kotlin.math.PI), "deg"),
              Triple("Speed v(M)", String.format(Locale.US, "%.3f", e.probeSpeedMPerS / 1000.0), "km/s"),
            ),
            regimeLabel = "e = ${String.format(Locale.US, "%.2f", e.elements.eccentricity)}",
            interpretation = "Eccentric motion exchanges kinetic and potential energy while keeping specific energy ε and angular momentum h constant.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ORBITAL_VELOCITY -> {
      val p = s.orbitalVelocityParams
      when (val r = GravitationLabEngine.evaluateOrbitalVelocity(p.body, p.altitudeKm, p.speedRatio)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.OrbitalVelocity(e),
            formattedMetrics = listOf(
              Triple("v_launch", String.format(Locale.US, "%.3f", e.launchSpeedMPerS / 1000.0), "km/s"),
              Triple("v_circular", String.format(Locale.US, "%.3f", e.circularSpeedMPerS / 1000.0), "km/s"),
              Triple("v_escape", String.format(Locale.US, "%.3f", e.escapeSpeedMPerS / 1000.0), "km/s"),
              Triple("Energy ε", gravFmt(e.specificEnergyJPerKg * 1e-6), "MJ/kg"),
            ),
            regimeLabel = e.launchRegime.substringBefore(" "),
            interpretation = "Bound orbits occur for ε < 0 (v < v_esc); parabolic escape sits at v_esc = √2 v_c (ε = 0).",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.ORBITAL_PERIOD -> {
      val p = s.orbitalPeriodParams
      when (val r = GravitationLabEngine.evaluateOrbitalPeriod(p.body, p.altitudeKm)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.OrbitalPeriod(e),
            formattedMetrics = listOf(
              Triple("Period T", String.format(Locale.US, "%.2f", e.periodS / 3600.0), "hr"),
              Triple("Orbits / day", String.format(Locale.US, "%.2f", e.orbitsPerDay), ""),
              Triple("Mean motion n", gravFmt(e.meanMotionRadPerS), "rad/s"),
              Triple("Semi-major a", String.format(Locale.US, "%.0f", e.semiMajorAxisM / 1000.0), "km"),
            ),
            regimeLabel = e.regime?.name ?: p.body.label.uppercase(Locale.US),
            interpretation = "Higher orbits have longer periods T ∝ a^(3/2); LEO orbits ~15×/day while GEO matches Earth's spin.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.GEOSTATIONARY_SATELLITES -> {
      val p = s.geostationaryParams
      when (val r = GravitationLabEngine.evaluateGeostationary(p.inclinationDeg, p.eccentricity, p.periodRatio, p.prograde)) {
        is MechanicsResult.Err -> err(r.failure.toString())
        is MechanicsResult.Ok -> r.value.let { e ->
          GravitationDisplaySnapshot(
            payload = GravitationVisualPayload.Geostationary(e),
            formattedMetrics = listOf(
              Triple("GEO alt h", String.format(Locale.US, "%.0f", e.geoAltitudeM / 1000.0), "km"),
              Triple("GEO speed", String.format(Locale.US, "%.3f", e.geoSpeedMPerS / 1000.0), "km/s"),
              Triple("Period T", String.format(Locale.US, "%.2f", e.activePeriodS / 3600.0), "hr"),
              Triple("Max vis. lat", String.format(Locale.US, "%.1f", e.earthMaxVisibleLatitudeDeg), "deg"),
            ),
            regimeLabel = if (e.isTrueGeostationary) "GEO LOCKED" else "NOT GEO",
            interpretation = e.classification + ": only circular, equatorial, prograde orbits with sidereal period stay fixed overhead.",
            edgeNote = e.scopeNote,
            origin = e.origin,
          )
        }
      }
    }

    GravitationMode.UNIVERSAL_LAW,
    GravitationMode.TWO_BODY_FORCE,
    GravitationMode.GRAVITATIONAL_FIELD,
    -> err("Handled by primary G1–G3 evaluator")

    else -> GravitationCelestialEvaluator.evaluate(mode, s)
  }
}
