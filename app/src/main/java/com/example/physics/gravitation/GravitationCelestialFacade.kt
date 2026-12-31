package com.example.physics.gravitation

import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsFailure
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.SolutionOrigin
import com.example.physics.orbits.CelestialBody
import com.example.physics.orbits.CelestialMechanicsEngine
import com.example.physics.orbits.ClassicalOrbitalElements
import com.example.physics.orbits.CompositeForceModel
import com.example.physics.orbits.EarthOrbitRegime
import com.example.physics.orbits.ForceModel
import com.example.physics.orbits.GravityConfig
import com.example.physics.orbits.J2OblatenessForceModel
import com.example.physics.orbits.NBodyPropagationMethod
import com.example.physics.orbits.NewtonianNBodyForceModel
import com.example.physics.orbits.OrbitResult
import com.example.physics.orbits.OrbitType
import com.example.physics.orbits.OrbitalConstants
import com.example.physics.orbits.OrbitalMechanicsEngine
import com.example.physics.orbits.ThirdBodyPerturbationModel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ---- Shared helper ----
internal fun <T> OrbitResult<T>.asMechanics(): MechanicsResult<T> = when (this) {
  is OrbitResult.Ok -> MechanicsResult.Ok(value)
  is OrbitResult.Err -> MechanicsResult.Err(MechanicsFailure.InvalidInput(failure.toString()))
}

// ---- Result DTOs for G24–G35 ----

data class PolarSatelliteEval(
  val altitudeKm: Double,
  val inclinationDeg: Double,
  val radiusM: Double,
  val speedMPerS: Double,
  val periodS: Double,
  val maxLatitudeDeg: Double,
  val nodalPrecessionDegPerDay: Double,
  val isNearSunSync: Boolean,
  val regime: EarthOrbitRegime?,
  val groundTrackDeg: List<Pair<Double, Double>>, // (lonDeg, latDeg)
  val orbitCount: Int,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class OrbitRegimeEval(
  val label: String,
  val body: GravityBodyPreset,
  val altitudeKm: Double,
  val inclinationDeg: Double,
  val radiusM: Double,
  val speedMPerS: Double,
  val escapeSpeedMPerS: Double,
  val periodS: Double,
  val orbitsPerDay: Double,
  val specificEnergyJPerKg: Double,
  val nodalPrecessionDegPerDay: Double?,
  val atmDensityKgM3: Double?,
  val regime: EarthOrbitRegime?,
  val references: List<Pair<String, Double>>, // (name, altitudeKm)
  val orbitPointsM: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class GeosynchronousEval(
  val geoRadiusM: Double,
  val activeSemiMajorAxisM: Double,
  val activeAltitudeKm: Double,
  val activePeriodS: Double,
  val inclinationDeg: Double,
  val eccentricity: Double,
  val argPeriapsisDeg: Double,
  val prograde: Boolean,
  val isTrueGeostationary: Boolean,
  val isGeosynchronous: Boolean,
  val classification: String,
  val maxLatitudeDeg: Double,
  val groundTrackDeg: List<Pair<Double, Double>>, // (relLonDeg, latDeg)
  val earthRadiusM: Double,
  val orbitPointsM: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class EscapeVelocityEval(
  val body: GravityBodyPreset,
  val altitudeKm: Double,
  val radiusM: Double,
  val circularSpeedMPerS: Double,
  val escapeSpeedMPerS: Double,
  val launchSpeedMPerS: Double,
  val vInfinityMPerS: Double?,
  val specificEnergyJPerKg: Double,
  val trajectoryClass: String,
  val escapeCurve: List<Pair<Double, Double>>, // (r/R, km/s)
  val circularCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class EscapeEnergyEval(
  val body: GravityBodyPreset,
  val altitudeKm: Double,
  val radiusM: Double,
  val spacecraftMassKg: Double,
  val escapeSpeedMPerS: Double,
  val speedMPerS: Double,
  val specificEscapeEnergyMinJPerKg: Double,
  val specificKineticJPerKg: Double,
  val specificPotentialJPerKg: Double,
  val specificTotalEnergyJPerKg: Double,
  val totalMechanicalEnergyJ: Double,
  val deficitOrExcessSpecificJPerKg: Double, // >= 0 means unbound excess
  val isParabolicLimit: Boolean,
  val regimeLabel: String,
  val energyCurves: List<Triple<Double, Double, Double>>, // (r/R, epsK, epsU)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class OrbitalEnergyEval(
  val body: GravityBodyPreset,
  val periapsisM: Double,
  val eccentricity: Double,
  val semiMajorAxisM: Double, // +∞ for parabolic, < 0 for hyperbolic
  val orbitType: OrbitType,
  val specificEnergyJPerKg: Double,
  val specificAngularMomentumM2PerS: Double,
  val periapsisSpeedMPerS: Double,
  val periodS: Double?,
  val trajectoryPointsM: List<Pair<Double, Double>>,
  val energyProfile: List<Triple<Double, Double, Double>>, // (r/rp, epsK, epsU)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class TransferOrbitEval(
  val body: GravityBodyPreset,
  val r1M: Double,
  val r2M: Double,
  val rIntermediateM: Double,
  val hohmannDeltaVMPerS: Double,
  val hohmannTimeS: Double,
  val biEllipticDeltaVMPerS: Double,
  val biEllipticTimeS: Double,
  val isBiEllipticCheaper: Boolean,
  val epsInitialJPerKg: Double,
  val epsTransfer1JPerKg: Double,
  val epsFinalJPerKg: Double,
  val hohmannPointsM: List<Pair<Double, Double>>,
  val biLeg1PointsM: List<Pair<Double, Double>>,
  val biLeg2PointsM: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class HohmannEval(
  val body: GravityBodyPreset,
  val r1M: Double,
  val r2M: Double,
  val isRaising: Boolean,
  val isSameOrbit: Boolean,
  val v1CircularMPerS: Double,
  val v2CircularMPerS: Double,
  val vTransferStartMPerS: Double,
  val vTransferEndMPerS: Double,
  val deltaV1MPerS: Double,
  val deltaV2MPerS: Double,
  val totalDeltaVMPerS: Double,
  val transferSemiMajorAxisM: Double,
  val transferEccentricity: Double,
  val transferTimeS: Double,
  val requiredPhaseAngleDeg: Double,
  val idealPropellantFraction: Double,
  val ispS: Double,
  val transferArcPointsM: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class InclinationEval(
  val body: GravityBodyPreset,
  val radiusM: Double,
  val inclinationDeg: Double,
  val deltaInclinationDeg: Double,
  val orbitalSpeedMPerS: Double,
  val planeChangeDeltaVMPerS: Double,
  val nodalPrecessionDegPerDay: Double,
  val orbitPoints3D: List<Vec3>,
  val deltaVCurve: List<Pair<Double, Double>>, // (deltaIncDeg, dvKmS)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class EccentricityEval(
  val periapsisM: Double,
  val eccentricity: Double,
  val orbitType: OrbitType,
  val semiMajorAxisM: Double,
  val semiLatusRectumM: Double,
  val specificEnergyJPerKg: Double,
  val periodS: Double?,
  val asymptoteAngleDeg: Double?,
  val activePointsM: List<Pair<Double, Double>>,
  val ghostConics: List<Pair<Double, List<Pair<Double, Double>>>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

enum class PerturbationModelKind(val label: String) {
  J2_OBLATENESS("J₂ Oblateness"),
  THIRD_BODY_LUNAR("3rd-Body (Moon)"),
  ATMOSPHERIC_DRAG("Atm. Drag (exp)"),
}

data class PerturbationEval(
  val model: PerturbationModelKind,
  val altitudeKm: Double,
  val inclinationDeg: Double,
  val eccentricity: Double,
  val durationS: Double,
  val unperturbedPointsM: List<Pair<Double, Double>>,
  val perturbedPointsM: List<Pair<Double, Double>>,
  val metricAName: String,
  val metricAValue: Double,
  val metricAUnit: String,
  val metricBName: String,
  val metricBValue: Double,
  val metricBUnit: String,
  val altitudeDriftKm: Double,
  val energyChangeRel: Double,
  val isConservative: Boolean,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

/**
 * Simplified exponential atmospheric drag plug-in reusing EF-7's [ForceModel] interface.
 * Valid only as an educational demonstration in LEO (`~180–1200 km`); NOT a high-fidelity model.
 */
private class SimplifiedLeoDragForceModel(
  private val centralBodyIndex: Int = 0,
  private val ballisticCoeffM2PerKg: Double = 0.025, // C_d * A / m (amplified educational default optional)
) : ForceModel {
  override val name: String = "SimplifiedExpDrag"
  override val isConservative: Boolean = false
  override val isVelocityIndependent: Boolean = false

  override fun accelerationOn(
    bodyIndex: Int,
    timeS: Double,
    bodies: List<CelestialBody>,
    config: GravityConfig,
  ): OrbitResult<Vec3> {
    if (bodyIndex == centralBodyIndex) return OrbitResult.Ok(Vec3.ZERO)
    val c = bodies[centralBodyIndex]
    val s = bodies[bodyIndex]
    val rRel = s.positionM - c.positionM
    val altM = rRel.magnitude() - OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M
    if (!altM.isFinite() || altM < 80_000.0) {
      return OrbitResult.Ok(Vec3.ZERO)
    }
    // Simplified reference exponential atmosphere anchored near 250 km
    val rho = 6.0e-11 * exp(-(altM - 250_000.0) / 55_000.0).coerceAtMost(1e6)
    val v = s.velocityMPerS - c.velocityMPerS
    val speed = v.magnitude()
    val a = v * (-0.5 * rho * ballisticCoeffM2PerKg * speed)
    return OrbitResult.Ok(a)
  }
}

/**
 * Pure Kotlin/JVM stateless facade for Gravitation **`G24–G35`** (satellite families, escape &
 * orbital energy, transfers, geometry, and perturbations).
 * Strictly reuses EF-7 [OrbitalMechanicsEngine], [CelestialMechanicsEngine], and [OrbitalConstants].
 */
object GravitationCelestialFacade {

  private const val G0 = 9.80665

  private fun sampleConic(pM: Double, e: Double, samples: Int = 96, maxR: Double = pM * 6.0): List<Pair<Double, Double>> {
    val pts = ArrayList<Pair<Double, Double>>(samples + 1)
    if (e < 1.0 - 1e-6) {
      for (i in 0..samples) {
        val nu = 2.0 * PI * i / samples
        val r = (OrbitalMechanicsEngine.conicRadius(pM, e, nu) as? OrbitResult.Ok)?.value ?: continue
        pts.add((r * cos(nu)) to (r * sin(nu)))
      }
    } else {
      val nuAsym = if (e <= 1.0 + 1e-6) PI * 0.92 else kotlin.math.acos((-1.0 / e).coerceIn(-1.0, 1.0)) * 0.92
      for (i in 0..samples) {
        val nu = -nuAsym + 2.0 * nuAsym * i / samples
        val r = (OrbitalMechanicsEngine.conicRadius(pM, e, nu) as? OrbitResult.Ok)?.value ?: continue
        if (r <= maxR && r.isFinite()) {
          pts.add((r * cos(nu)) to (r * sin(nu)))
        }
      }
    }
    return pts
  }

  private fun sampleHalfEllipse(r1: Double, r2: Double, samples: Int = 48): List<Pair<Double, Double>> {
    val a = 0.5 * (r1 + r2)
    val e = abs(r2 - r1) / (r1 + r2)
    val p = a * (1.0 - e * e)
    val startNu = if (r2 >= r1) 0.0 else PI
    val endNu = if (r2 >= r1) PI else 2.0 * PI
    return (0..samples).map { i ->
      val nu = startNu + (endNu - startNu) * i / samples
      val r = (OrbitalMechanicsEngine.conicRadius(p, e, nu) as OrbitResult.Ok).value
      (r * cos(nu)) to (r * sin(nu))
    }
  }

  // ---- G24: Polar satellites ----
  fun evaluatePolarSatellite(
    altitudeKm: Double = 700.0,
    inclinationDeg: Double = 98.2,
    orbitCount: Int = 3,
  ): MechanicsResult<PolarSatelliteEval> {
    if (!altitudeKm.isFinite() || altitudeKm < 160.0 || altitudeKm > 25_000.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Polar satellite altitude must be in [160, 25000] km"))
    }
    if (!inclinationDeg.isFinite() || inclinationDeg !in 65.0..115.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Inclination must be in [65°, 115°] for polar/SSO family"))
    }
    val orbits = orbitCount.coerceIn(1, 5)
    val mu = OrbitalConstants.GM_EARTH
    val re = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M
    val rM = re + altitudeKm * 1000.0
    val v = (OrbitalMechanicsEngine.circularOrbitSpeed(rM, mu) as OrbitResult.Ok).value
    val period = (OrbitalMechanicsEngine.orbitalPeriod(rM, mu) as OrbitResult.Ok).value
    val incRad = inclinationDeg * PI / 180.0
    val maxLat = if (inclinationDeg <= 90.0) inclinationDeg else 180.0 - inclinationDeg
    val j2 = (CelestialMechanicsEngine.j2SecularRates(rM, 0.0, incRad) as OrbitResult.Ok).value
    val raanDegDay = j2.raanDotRadPerS * (180.0 / PI) * OrbitalConstants.DAY_S
    val isSso = abs(raanDegDay - 0.9856) <= 0.15
    val regime = (OrbitalMechanicsEngine.classifyEarthOrbitRegime(altitudeKm * 1000.0, altitudeKm * 1000.0, 0.0, incRad) as? OrbitResult.Ok)?.value

    val omegaE = OrbitalConstants.EARTH_ROTATION_RATE_RAD_S
    val totalSteps = orbits * 48
    val track = (0..totalSteps).map { k ->
      val t = period * orbits * k / totalSteps
      val u = (2.0 * PI / period) * t
      val lat = asin((sin(incRad) * sin(u)).coerceIn(-1.0, 1.0)) * 180.0 / PI
      val lonI = atan2(cos(incRad) * sin(u), cos(u))
      var relLon = (lonI - omegaE * t) * 180.0 / PI
      while (relLon > 180.0) relLon -= 360.0
      while (relLon < -180.0) relLon += 360.0
      relLon to lat
    }
    return MechanicsResult.Ok(
      PolarSatelliteEval(
        altitudeKm = altitudeKm,
        inclinationDeg = inclinationDeg,
        radiusM = rM,
        speedMPerS = v,
        periodS = period,
        maxLatitudeDeg = maxLat,
        nodalPrecessionDegPerDay = raanDegDay,
        isNearSunSync = isSso,
        regime = regime,
        groundTrackDeg = track,
        orbitCount = orbits,
        scopeNote = "Idealized circular ground track over rotating spherical Earth; J₂ secular nodal rate shown separately (Sun-sync requires dΩ/dt ≈ +0.986°/day near i ≈ 98°).",
      ),
    )
  }

  // ---- G25: Low Earth orbit ----
  fun evaluateLeoOrbit(
    body: GravityBodyPreset = GravityBodyPreset.EARTH,
    altitudeKm: Double = 400.0,
    inclinationDeg: Double = 51.6,
  ): MechanicsResult<OrbitRegimeEval> {
    if (!altitudeKm.isFinite() || altitudeKm < 120.0 || !inclinationDeg.isFinite() || inclinationDeg !in 0.0..180.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("LEO altitude must be >= 120 km and inclination in [0°, 180°]"))
    }
    val maxLeo = if (body == GravityBodyPreset.EARTH) 2_500.0 else body.radiusM * 0.0006
    val altClamped = altitudeKm.coerceAtMost(max(2500.0, maxLeo))
    val rM = body.radiusM + altClamped * 1000.0
    val v = (OrbitalMechanicsEngine.circularOrbitSpeed(rM, body.mu) as OrbitResult.Ok).value
    val vEsc = (OrbitalMechanicsEngine.escapeVelocity(rM, body.mu) as OrbitResult.Ok).value
    val t = (OrbitalMechanicsEngine.orbitalPeriod(rM, body.mu) as OrbitResult.Ok).value
    val eps = (OrbitalMechanicsEngine.specificOrbitalEnergy(rM, v, body.mu) as OrbitResult.Ok).value
    val incRad = inclinationDeg * PI / 180.0
    val raan = if (body == GravityBodyPreset.EARTH) {
      (CelestialMechanicsEngine.j2SecularRates(rM, 0.0, incRad) as OrbitResult.Ok).value.raanDotRadPerS * (180.0 / PI) * OrbitalConstants.DAY_S
    } else null
    val rho = if (body == GravityBodyPreset.EARTH) {
      6.0e-11 * exp(-(altClamped * 1000.0 - 250_000.0) / 55_000.0)
    } else null
    val regime = if (body == GravityBodyPreset.EARTH) {
      (OrbitalMechanicsEngine.classifyEarthOrbitRegime(altClamped * 1000.0, altClamped * 1000.0, 0.0, incRad) as? OrbitResult.Ok)?.value
    } else null
    val refs = if (body == GravityBodyPreset.EARTH) {
      listOf("ISS" to 408.0, "Hubble" to 540.0, "SSO" to 705.0, "LEO top" to 2000.0)
    } else {
      listOf("Low" to altClamped * 0.5, "Active" to altClamped, "High" to altClamped * 1.5)
    }
    return MechanicsResult.Ok(
      OrbitRegimeEval(
        label = "LEO",
        body = body,
        altitudeKm = altClamped,
        inclinationDeg = inclinationDeg,
        radiusM = rM,
        speedMPerS = v,
        escapeSpeedMPerS = vEsc,
        periodS = t,
        orbitsPerDay = OrbitalConstants.DAY_S / t,
        specificEnergyJPerKg = eps,
        nodalPrecessionDegPerDay = raan,
        atmDensityKgM3 = rho,
        regime = regime,
        references = refs,
        orbitPointsM = sampleConic(rM, 0.0),
        scopeNote = "Idealized circular orbit metrics via EF-7. Real LEO satellites (160–2000 km) experience residual atmospheric drag and J₂ nodal drift requiring periodic reboosts.",
      ),
    )
  }

  // ---- G26: Medium Earth orbit ----
  fun evaluateMeoOrbit(
    body: GravityBodyPreset = GravityBodyPreset.EARTH,
    altitudeKm: Double = 20_200.0,
    inclinationDeg: Double = 55.0,
  ): MechanicsResult<OrbitRegimeEval> {
    if (!altitudeKm.isFinite() || altitudeKm < 2_000.0 || !inclinationDeg.isFinite() || inclinationDeg !in 0.0..180.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("MEO altitude must be >= 2000 km and inclination in [0°, 180°]"))
    }
    val rM = body.radiusM + altitudeKm * 1000.0
    val v = (OrbitalMechanicsEngine.circularOrbitSpeed(rM, body.mu) as OrbitResult.Ok).value
    val vEsc = (OrbitalMechanicsEngine.escapeVelocity(rM, body.mu) as OrbitResult.Ok).value
    val t = (OrbitalMechanicsEngine.orbitalPeriod(rM, body.mu) as OrbitResult.Ok).value
    val eps = (OrbitalMechanicsEngine.specificOrbitalEnergy(rM, v, body.mu) as OrbitResult.Ok).value
    val incRad = inclinationDeg * PI / 180.0
    val raan = if (body == GravityBodyPreset.EARTH) {
      (CelestialMechanicsEngine.j2SecularRates(rM, 0.0, incRad) as OrbitResult.Ok).value.raanDotRadPerS * (180.0 / PI) * OrbitalConstants.DAY_S
    } else null
    val regime = if (body == GravityBodyPreset.EARTH) {
      (OrbitalMechanicsEngine.classifyEarthOrbitRegime(altitudeKm * 1000.0, altitudeKm * 1000.0, 0.0, incRad) as? OrbitResult.Ok)?.value
    } else null
    val refs = if (body == GravityBodyPreset.EARTH) {
      listOf("GLONASS" to 19_100.0, "GPS" to 20_200.0, "Galileo" to 23_222.0, "GEO" to 35_786.0)
    } else {
      listOf("Inner" to altitudeKm * 0.5, "Active" to altitudeKm, "Outer" to altitudeKm * 1.4)
    }
    return MechanicsResult.Ok(
      OrbitRegimeEval(
        label = "MEO",
        body = body,
        altitudeKm = altitudeKm,
        inclinationDeg = inclinationDeg,
        radiusM = rM,
        speedMPerS = v,
        escapeSpeedMPerS = vEsc,
        periodS = t,
        orbitsPerDay = OrbitalConstants.DAY_S / t,
        specificEnergyJPerKg = eps,
        nodalPrecessionDegPerDay = raan,
        atmDensityKgM3 = null,
        regime = regime,
        references = refs,
        orbitPointsM = sampleConic(rM, 0.0),
        scopeNote = "Medium Earth orbit (2,000–35,786 km): ideal circular EF-7 solution. Navigation constellations (GPS/Galileo/GLONASS) experience negligible drag but traverse Van Allen belts and J₂/lunar-solar perturbations.",
      ),
    )
  }

  // ---- G27: Geosynchronous orbits ----
  fun evaluateGeosynchronous(
    inclinationDeg: Double = 35.0,
    eccentricity: Double = 0.12,
    argPeriapsisDeg: Double = 270.0,
    periodRatioToSidereal: Double = 1.0,
    prograde: Boolean = true,
  ): MechanicsResult<GeosynchronousEval> {
    if (!inclinationDeg.isFinite() || inclinationDeg !in 0.0..90.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Inclination must be in [0°, 90°]"))
    }
    if (!eccentricity.isFinite() || eccentricity < 0.0 || eccentricity >= 0.65) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Eccentricity must be in [0, 0.65)"))
    }
    if (!periodRatioToSidereal.isFinite() || periodRatioToSidereal !in 0.5..1.5) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Period ratio must be in [0.5, 1.5]"))
    }
    val mu = OrbitalConstants.GM_EARTH
    val re = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M
    val omegaE = OrbitalConstants.EARTH_ROTATION_RATE_RAD_S
    val rGeo = (OrbitalMechanicsEngine.geostationaryRadius(mu, omegaE) as OrbitResult.Ok).value
    val tSid = OrbitalConstants.SIDEREAL_DAY_S
    val activeT = tSid * periodRatioToSidereal
    val activeA = (OrbitalMechanicsEngine.semiMajorAxisFromPeriod(activeT, mu) as OrbitResult.Ok).value
    val activeP = activeA * (1.0 - eccentricity * eccentricity)
    val incRad = inclinationDeg * PI / 180.0
    val wRad = argPeriapsisDeg * PI / 180.0
    val dir = if (prograde) 1.0 else -1.0

    val nearSync = abs(periodRatioToSidereal - 1.0) <= 0.015
    val nearEq = inclinationDeg <= 1.0
    val nearCirc = eccentricity <= 0.015
    val isGeo = prograde && nearSync && nearEq && nearCirc
    val isGso = prograde && nearSync
    val cls = when {
      isGeo -> "GEOSTATIONARY (GEO)"
      !prograde -> "RETROGRADE (NOT GEO/GSO)"
      isGso && !nearEq && !nearCirc -> "GSO (INCLINED + ECCENTRIC)"
      isGso && !nearEq -> "GSO (INCLINED FIGURE-8)"
      isGso && !nearCirc -> "GSO (ECCENTRIC E–W LOOP)"
      else -> "NON-SYNCHRONOUS (DRIFTING)"
    }

    var maxLat = 0.0
    val track = (0..96).map { i ->
      val t = tSid * i / 96.0
      val mAng = (2.0 * PI / activeT) * t
      val nu = if (eccentricity < 1e-9) mAng else (OrbitalMechanicsEngine.meanToTrueAnomaly(mAng, eccentricity) as OrbitResult.Ok).value
      val u = wRad + nu
      val lat = asin((sin(incRad) * sin(u)).coerceIn(-1.0, 1.0)) * 180.0 / PI
      if (abs(lat) > maxLat) maxLat = abs(lat)
      val lonI = atan2(cos(incRad) * sin(u), cos(u)) * dir
      var relLon = (lonI - omegaE * t) * 180.0 / PI
      while (relLon > 180.0) relLon -= 360.0
      while (relLon < -180.0) relLon += 360.0
      relLon to lat
    }

    return MechanicsResult.Ok(
      GeosynchronousEval(
        geoRadiusM = rGeo,
        activeSemiMajorAxisM = activeA,
        activeAltitudeKm = (activeA - re) / 1000.0,
        activePeriodS = activeT,
        inclinationDeg = inclinationDeg,
        eccentricity = eccentricity,
        argPeriapsisDeg = argPeriapsisDeg,
        prograde = prograde,
        isTrueGeostationary = isGeo,
        isGeosynchronous = isGso,
        classification = cls,
        maxLatitudeDeg = maxLat,
        groundTrackDeg = track,
        earthRadiusM = re,
        orbitPointsM = sampleConic(activeP, eccentricity),
        scopeNote = "Every GEO satellite is geosynchronous, NOT vice-versa. Non-zero i creates a N–S figure-8 analemma; non-zero e creates an E–W oscillation; both create an asymmetric teardrop.",
      ),
    )
  }

  // ---- G28: Escape velocity ----
  fun evaluateEscapeVelocity(
    body: GravityBodyPreset = GravityBodyPreset.EARTH,
    altitudeKm: Double = 0.0,
    launchSpeedRatioToEscape: Double = 1.0,
  ): MechanicsResult<EscapeVelocityEval> {
    if (!altitudeKm.isFinite() || altitudeKm < 0.0 || !launchSpeedRatioToEscape.isFinite() || launchSpeedRatioToEscape <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Altitude >= 0 km and speed ratio > 0 required"))
    }
    val rM = body.radiusM + altitudeKm * 1000.0
    val vc = (OrbitalMechanicsEngine.circularOrbitSpeed(rM, body.mu) as OrbitResult.Ok).value
    val ve = (OrbitalMechanicsEngine.escapeVelocity(rM, body.mu) as OrbitResult.Ok).value
    val vL = ve * launchSpeedRatioToEscape
    val eps = (OrbitalMechanicsEngine.specificOrbitalEnergy(rM, vL, body.mu) as OrbitResult.Ok).value
    val vInf = if (vL >= ve * (1.0 - 1e-9)) {
      (OrbitalMechanicsEngine.hyperbolicExcessAndC3(rM, max(vL, ve), body.mu) as OrbitResult.Ok).value.vInfinityMPerS
    } else null
    val cls = when {
      abs(launchSpeedRatioToEscape - 1.0) <= 0.01 -> "PARABOLIC ESCAPE (v = v_esc)"
      launchSpeedRatioToEscape > 1.01 -> "HYPERBOLIC ESCAPE (v > v_esc)"
      launchSpeedRatioToEscape >= (1.0 / sqrt(2.0)) - 0.01 -> "BOUND ORBIT (v_c ≤ v < v_esc)"
      else -> "SUB-ORBITAL / IMPACT"
    }
    val escCurve = (0..32).map { i ->
      val ratio = 1.0 + 5.0 * i / 32.0
      val ri = body.radiusM * ratio
      ratio to ((OrbitalMechanicsEngine.escapeVelocity(ri, body.mu) as OrbitResult.Ok).value / 1000.0)
    }
    val circCurve = (0..32).map { i ->
      val ratio = 1.0 + 5.0 * i / 32.0
      val ri = body.radiusM * ratio
      ratio to ((OrbitalMechanicsEngine.circularOrbitSpeed(ri, body.mu) as OrbitResult.Ok).value / 1000.0)
    }
    return MechanicsResult.Ok(
      EscapeVelocityEval(
        body = body,
        altitudeKm = altitudeKm,
        radiusM = rM,
        circularSpeedMPerS = vc,
        escapeSpeedMPerS = ve,
        launchSpeedMPerS = vL,
        vInfinityMPerS = vInf,
        specificEnergyJPerKg = eps,
        trajectoryClass = cls,
        escapeCurve = escCurve,
        circularCurve = circCurve,
        scopeNote = "v_esc = √(2μ/r) = √2 v_c via EF-7. Neglects atmospheric drag, Earth rotation boost, and non-spherical gravity.",
      ),
    )
  }

  // ---- G29: Escape energy ----
  fun evaluateEscapeEnergy(
    body: GravityBodyPreset = GravityBodyPreset.EARTH,
    altitudeKm: Double = 400.0,
    spacecraftMassKg: Double = 1000.0,
    speedRatioToEscape: Double = 1.0,
  ): MechanicsResult<EscapeEnergyEval> {
    if (!altitudeKm.isFinite() || altitudeKm < 0.0 || !spacecraftMassKg.isFinite() || spacecraftMassKg <= 0.0 || !speedRatioToEscape.isFinite() || speedRatioToEscape < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Altitude >= 0, mass > 0, speed ratio >= 0 required"))
    }
    val rM = body.radiusM + altitudeKm * 1000.0
    val ve = (OrbitalMechanicsEngine.escapeVelocity(rM, body.mu) as OrbitResult.Ok).value
    val v = ve * speedRatioToEscape
    val epsMin = (OrbitalMechanicsEngine.specificEscapeEnergy(rM, body.mu) as OrbitResult.Ok).value
    val epsK = 0.5 * v * v
    val epsU = -body.mu / rM
    val epsTot = (OrbitalMechanicsEngine.specificOrbitalEnergy(rM, v, body.mu) as OrbitResult.Ok).value
    val isParabolic = abs(epsTot) <= 1e-4 * epsMin
    val regime = when {
      isParabolic -> "PARABOLIC LIMIT (ε ≈ 0)"
      epsTot > 0.0 -> "UNBOUND (ε > 0)"
      else -> "BOUND (ε < 0)"
    }
    val curves = (0..32).map { i ->
      val ratio = 1.0 + 4.0 * i / 32.0
      val ri = body.radiusM * ratio
      Triple(ratio, epsK / 1e6, (-body.mu / ri) / 1e6) // MJ/kg
    }
    return MechanicsResult.Ok(
      EscapeEnergyEval(
        body = body,
        altitudeKm = altitudeKm,
        radiusM = rM,
        spacecraftMassKg = spacecraftMassKg,
        escapeSpeedMPerS = ve,
        speedMPerS = v,
        specificEscapeEnergyMinJPerKg = epsMin,
        specificKineticJPerKg = epsK,
        specificPotentialJPerKg = epsU,
        specificTotalEnergyJPerKg = epsTot,
        totalMechanicalEnergyJ = spacecraftMassKg * epsTot,
        deficitOrExcessSpecificJPerKg = epsTot,
        isParabolicLimit = isParabolic,
        regimeLabel = regime,
        energyCurves = curves,
        scopeNote = "Specific escape energy μ/r (J/kg) is mass-independent; total mechanical energy E = m·ε (J) scales linearly with spacecraft mass. Assumes point-mass gravity and zero drag.",
      ),
    )
  }

  // ---- G30: Orbital energy ----
  fun evaluateOrbitalEnergy(
    body: GravityBodyPreset = GravityBodyPreset.EARTH,
    periapsisAltitudeKm: Double = 500.0,
    eccentricity: Double = 0.45,
  ): MechanicsResult<OrbitalEnergyEval> {
    if (!periapsisAltitudeKm.isFinite() || periapsisAltitudeKm < 0.0 || !eccentricity.isFinite() || eccentricity < 0.0 || eccentricity > 3.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Periapsis alt >= 0 km and e in [0, 3] required"))
    }
    val rpM = body.radiusM + periapsisAltitudeKm * 1000.0
    val pM = rpM * (1.0 + eccentricity)
    val isParabolic = abs(eccentricity - 1.0) <= 1e-4
    val aM = when {
      isParabolic -> Double.POSITIVE_INFINITY
      else -> rpM / (1.0 - eccentricity)
    }
    val vp = (OrbitalMechanicsEngine.visVivaSpeed(rpM, aM, body.mu) as OrbitResult.Ok).value
    val eps = (OrbitalMechanicsEngine.specificOrbitalEnergy(rpM, vp, body.mu) as OrbitResult.Ok).value
    val h = sqrt(body.mu * pM)
    val type = OrbitalMechanicsEngine.classifyOrbit(eccentricity, h, rpM, vp)
    val period = if (aM.isFinite() && aM > 0.0) (OrbitalMechanicsEngine.orbitalPeriod(aM, body.mu) as OrbitResult.Ok).value else null
    val pts = sampleConic(pM, eccentricity, samples = 96, maxR = rpM * 6.5)
    val rMaxRatio = if (aM.isFinite() && aM > 0.0) min(8.0, (aM * (1.0 + eccentricity)) / rpM) else 6.0
    val prof = (0..28).map { i ->
      val ratio = 1.0 + (rMaxRatio - 1.0).coerceAtLeast(0.5) * i / 28.0
      val ri = rpM * ratio
      val u = -body.mu / ri
      val k = (eps - u).coerceAtLeast(0.0)
      Triple(ratio, k / 1e6, u / 1e6) // MJ/kg
    }
    return MechanicsResult.Ok(
      OrbitalEnergyEval(
        body = body,
        periapsisM = rpM,
        eccentricity = eccentricity,
        semiMajorAxisM = aM,
        orbitType = type,
        specificEnergyJPerKg = if (isParabolic) 0.0 else eps,
        specificAngularMomentumM2PerS = h,
        periapsisSpeedMPerS = vp,
        periodS = period,
        trajectoryPointsM = pts,
        energyProfile = prof,
        scopeNote = "Conic classification via EF-7 vis-viva & ε = −μ/(2a): ε < 0 bound (circle/ellipse), ε = 0 parabolic (a = ∞), ε > 0 hyperbolic (a < 0). Point-mass gravity, zero drag.",
      ),
    )
  }

  // ---- G31: Transfer orbits ----
  fun evaluateTransferOrbit(
    body: GravityBodyPreset = GravityBodyPreset.EARTH,
    r1AltKm: Double = 400.0,
    r2AltKm: Double = 35_786.0,
    biEllipticRatio: Double = 1.8,
  ): MechanicsResult<TransferOrbitEval> {
    if (!r1AltKm.isFinite() || r1AltKm < 0.0 || !r2AltKm.isFinite() || r2AltKm < 0.0 || !biEllipticRatio.isFinite() || biEllipticRatio < 1.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Altitudes >= 0 km and bi-elliptic ratio >= 1.0 required"))
    }
    val r1 = body.radiusM + r1AltKm * 1000.0
    val r2 = body.radiusM + r2AltKm * 1000.0
    val rInt = max(r1, r2) * biEllipticRatio
    val hoh = when (val r = OrbitalMechanicsEngine.hohmannTransfer(r1, r2, body.mu).asMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val bi = when (val r = OrbitalMechanicsEngine.biEllipticTransfer(r1, r2, rInt, body.mu).asMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val eps1 = -body.mu / (2.0 * r1)
    val epsT = -body.mu / (2.0 * hoh.transferSemiMajorAxisM)
    val eps2 = -body.mu / (2.0 * r2)
    return MechanicsResult.Ok(
      TransferOrbitEval(
        body = body,
        r1M = r1,
        r2M = r2,
        rIntermediateM = rInt,
        hohmannDeltaVMPerS = hoh.totalDeltaVMPerS,
        hohmannTimeS = hoh.transferTimeS,
        biEllipticDeltaVMPerS = bi.totalDeltaVMPerS,
        biEllipticTimeS = bi.transferTimeS,
        isBiEllipticCheaper = bi.isLowerDeltaVThanHohmann,
        epsInitialJPerKg = eps1,
        epsTransfer1JPerKg = epsT,
        epsFinalJPerKg = eps2,
        hohmannPointsM = sampleHalfEllipse(r1, r2),
        biLeg1PointsM = sampleHalfEllipse(r1, rInt),
        biLeg2PointsM = sampleHalfEllipse(rInt, r2),
        scopeNote = "Compares coplanar impulsive 2-burn Hohmann vs 3-burn bi-elliptic transfers via EF-7. Bi-elliptic beats Hohmann in Δv only for very large radius ratios (r₂/r₁ > 11.94) at the cost of much longer flight time.",
      ),
    )
  }

  // ---- G32: Hohmann transfers ----
  fun evaluateHohmannTransfer(
    body: GravityBodyPreset = GravityBodyPreset.EARTH,
    r1AltKm: Double = 400.0,
    r2AltKm: Double = 35_786.0,
    ispS: Double = 320.0,
  ): MechanicsResult<HohmannEval> {
    if (!r1AltKm.isFinite() || r1AltKm < 0.0 || !r2AltKm.isFinite() || r2AltKm < 0.0 || !ispS.isFinite() || ispS < 50.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Altitudes >= 0 km and Isp >= 50 s required"))
    }
    val r1 = body.radiusM + r1AltKm * 1000.0
    val r2 = body.radiusM + r2AltKm * 1000.0
    val hoh = when (val r = OrbitalMechanicsEngine.hohmannTransfer(r1, r2, body.mu).asMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val propFrac = 1.0 - exp(-hoh.totalDeltaVMPerS / (ispS * G0))
    val same = abs(r2 - r1) < 1.0
    return MechanicsResult.Ok(
      HohmannEval(
        body = body,
        r1M = r1,
        r2M = r2,
        isRaising = r2 >= r1,
        isSameOrbit = same,
        v1CircularMPerS = hoh.v1CircularMPerS,
        v2CircularMPerS = hoh.v2CircularMPerS,
        vTransferStartMPerS = hoh.vTransferPeriapsisOrStartMPerS,
        vTransferEndMPerS = hoh.vTransferApoapsisOrEndMPerS,
        deltaV1MPerS = hoh.deltaV1MPerS,
        deltaV2MPerS = hoh.deltaV2MPerS,
        totalDeltaVMPerS = hoh.totalDeltaVMPerS,
        transferSemiMajorAxisM = hoh.transferSemiMajorAxisM,
        transferEccentricity = hoh.transferEccentricity,
        transferTimeS = hoh.transferTimeS,
        requiredPhaseAngleDeg = hoh.requiredPhaseAngleRad * 180.0 / PI,
        idealPropellantFraction = propFrac.coerceIn(0.0, 0.9999),
        ispS = ispS,
        transferArcPointsM = sampleHalfEllipse(r1, r2),
        scopeNote = "Assumes impulsive burns, two-body gravity, and coplanar circular starting/ending orbits. Propellant fraction uses the idealized Tsiolkovsky rocket equation for constant Isp (no dry-mass staging losses).",
      ),
    )
  }

  // ---- G33: Orbital inclination ----
  fun evaluateOrbitalInclination(
    body: GravityBodyPreset = GravityBodyPreset.EARTH,
    altitudeKm: Double = 400.0,
    inclinationDeg: Double = 28.5,
    deltaInclinationDeg: Double = 15.0,
  ): MechanicsResult<InclinationEval> {
    if (!altitudeKm.isFinite() || altitudeKm < 0.0 || !inclinationDeg.isFinite() || inclinationDeg !in 0.0..180.0 || !deltaInclinationDeg.isFinite() || deltaInclinationDeg !in 0.0..90.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Altitude >= 0, i in [0°,180°], Δi in [0°,90°] required"))
    }
    val rM = body.radiusM + altitudeKm * 1000.0
    val vc = (OrbitalMechanicsEngine.circularOrbitSpeed(rM, body.mu) as OrbitResult.Ok).value
    val pc = (OrbitalMechanicsEngine.planeChangeDeltaV(vc, deltaInclinationDeg * PI / 180.0) as OrbitResult.Ok).value
    val incRad = inclinationDeg * PI / 180.0
    val raan = if (body == GravityBodyPreset.EARTH) {
      (CelestialMechanicsEngine.j2SecularRates(rM, 0.0, incRad) as OrbitResult.Ok).value.raanDotRadPerS * (180.0 / PI) * OrbitalConstants.DAY_S
    } else 0.0
    val pts3d = (0..72).map { i ->
      val u = 2.0 * PI * i / 72.0
      Vec3(rM * cos(u), rM * sin(u) * cos(incRad), rM * sin(u) * sin(incRad))
    }
    val curve = (0..18).map { k ->
      val di = 90.0 * k / 18.0
      val dv = (OrbitalMechanicsEngine.planeChangeDeltaV(vc, di * PI / 180.0) as OrbitResult.Ok).value
      di to (dv.deltaVMPerS / 1000.0)
    }
    return MechanicsResult.Ok(
      InclinationEval(
        body = body,
        radiusM = rM,
        inclinationDeg = inclinationDeg,
        deltaInclinationDeg = deltaInclinationDeg,
        orbitalSpeedMPerS = vc,
        planeChangeDeltaVMPerS = pc.deltaVMPerS,
        nodalPrecessionDegPerDay = raan,
        orbitPoints3D = pts3d,
        deltaVCurve = curve,
        scopeNote = "Inclination i tilts orbital plane & angular momentum h = r×v relative to the equatorial reference plane. Pure plane change Δv = 2v sin(|Δi|/2) is most expensive in fast LEO.",
      ),
    )
  }

  // ---- G34: Orbital eccentricity ----
  fun evaluateEccentricity(
    periapsisAltKm: Double = 600.0,
    eccentricity: Double = 0.55,
  ): MechanicsResult<EccentricityEval> {
    if (!periapsisAltKm.isFinite() || periapsisAltKm < 0.0 || !eccentricity.isFinite() || eccentricity < 0.0 || eccentricity > 2.5) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Periapsis alt >= 0 and e in [0, 2.5] required"))
    }
    val mu = OrbitalConstants.GM_EARTH
    val rpM = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M + periapsisAltKm * 1000.0
    val pM = rpM * (1.0 + eccentricity)
    val isParabolic = abs(eccentricity - 1.0) <= 1e-4
    val aM = if (isParabolic) Double.POSITIVE_INFINITY else rpM / (1.0 - eccentricity)
    val vp = (OrbitalMechanicsEngine.visVivaSpeed(rpM, aM, mu) as OrbitResult.Ok).value
    val eps = if (isParabolic) 0.0 else (OrbitalMechanicsEngine.specificOrbitalEnergy(rpM, vp, mu) as OrbitResult.Ok).value
    val h = sqrt(mu * pM)
    val type = OrbitalMechanicsEngine.classifyOrbit(eccentricity, h, rpM, vp)
    val period = if (aM.isFinite() && aM > 0.0) (OrbitalMechanicsEngine.orbitalPeriod(aM, mu) as OrbitResult.Ok).value else null
    val asym = if (eccentricity > 1.0 + 1e-4) kotlin.math.acos(-1.0 / eccentricity) * 180.0 / PI else null
    val maxR = rpM * 5.2
    val ghosts = listOf(0.0, 0.6, 1.0, 1.6).map { eg ->
      eg to sampleConic(rpM * (1.0 + eg), eg, samples = 72, maxR = maxR)
    }
    return MechanicsResult.Ok(
      EccentricityEval(
        periapsisM = rpM,
        eccentricity = eccentricity,
        orbitType = type,
        semiMajorAxisM = aM,
        semiLatusRectumM = pM,
        specificEnergyJPerKg = eps,
        periodS = period,
        asymptoteAngleDeg = asym,
        activePointsM = sampleConic(pM, eccentricity, samples = 96, maxR = maxR),
        ghostConics = ghosts,
        scopeNote = "Conic family sharing periapsis r_p: e = 0 circle, 0 < e < 1 ellipse, e = 1 parabola (escape limit), e > 1 hyperbola (unbounded asymptote θ = arccos(−1/e)).",
      ),
    )
  }

  // ---- G35: Orbital perturbations ----
  fun evaluatePerturbation(
    model: PerturbationModelKind = PerturbationModelKind.J2_OBLATENESS,
    altitudeKm: Double = 600.0,
    inclinationDeg: Double = 55.0,
    eccentricity: Double = 0.25,
    durationOrbits: Double = 3.0,
  ): MechanicsResult<PerturbationEval> {
    if (!altitudeKm.isFinite() || altitudeKm < 180.0 || altitudeKm > 40_000.0 ||
      !eccentricity.isFinite() || eccentricity !in 0.0..0.7 ||
      !inclinationDeg.isFinite() || inclinationDeg !in 0.0..180.0 ||
      !durationOrbits.isFinite() || durationOrbits !in 0.5..6.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Invalid perturbation parameters"))
    }
    val mu = OrbitalConstants.GM_EARTH
    val re = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M
    val mEarth = mu / OrbitalConstants.G
    val rpM = re + altitudeKm * 1000.0
    val effE = if (model == PerturbationModelKind.ATMOSPHERIC_DRAG) min(eccentricity, 0.08) else eccentricity
    val aM = rpM / (1.0 - effE)
    val pM = aM * (1.0 - effE * effE)
    val incRad = inclinationDeg * PI / 180.0
    val period = (OrbitalMechanicsEngine.orbitalPeriod(aM, mu) as OrbitResult.Ok).value
    val tEnd = period * durationOrbits
    val vPeri = sqrt(mu * (2.0 / rpM - 1.0 / aM))

    // Initial state in 3D tilted plane
    val earth0 = CelestialBody(
      id = "Earth",
      massKg = mEarth,
      positionM = Vec3.ZERO,
      velocityMPerS = Vec3.ZERO,
      radiusM = re,
      j2 = if (model == PerturbationModelKind.J2_OBLATENESS) OrbitalConstants.EARTH_J2 * 25.0 else 0.0, // scaled for visible precession in few orbits
      equatorialRadiusM = re,
    )
    val sat0 = CelestialBody(
      id = "Sat",
      massKg = 1_000.0,
      positionM = Vec3(rpM, 0.0, 0.0),
      velocityMPerS = Vec3(0.0, vPeri * cos(incRad), vPeri * sin(incRad)),
    )

    val steps = (durationOrbits * 120.0).toInt().coerceIn(180, 600)
    val baseSim = when (
      val r = CelestialMechanicsEngine.propagateNBody(
        initialBodies = listOf(earth0.copy(j2 = 0.0), sat0),
        tStartS = 0.0,
        tEndS = tEnd,
        method = NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4,
        forceModel = NewtonianNBodyForceModel,
        symplecticSteps = steps,
        maxRecordedSnapshots = 160,
      ).asMechanics()
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }

    val pertRes = when (model) {
      PerturbationModelKind.J2_OBLATENESS -> {
        val fm = CompositeForceModel(listOf(NewtonianNBodyForceModel, J2OblatenessForceModel(0, includeReactionOnCentral = true)))
        CelestialMechanicsEngine.propagateNBody(
          initialBodies = listOf(earth0, sat0),
          tStartS = 0.0,
          tEndS = tEnd,
          method = NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4,
          forceModel = fm,
          symplecticSteps = steps,
          maxRecordedSnapshots = 160,
        ).asMechanics()
      }
      PerturbationModelKind.THIRD_BODY_LUNAR -> {
        val rMoon = 384_400_000.0
        val wMoon = sqrt(mu / (rMoon * rMoon * rMoon))
        val mMoon = (OrbitalConstants.GM_MOON / OrbitalConstants.G) * 20.0 // visually scaled lunar tidal factor noted below
        val fm = CompositeForceModel(
          listOf(
            NewtonianNBodyForceModel,
            ThirdBodyPerturbationModel(0, mMoon) { t -> Vec3(rMoon * cos(wMoon * t), rMoon * sin(wMoon * t), 0.0) },
          ),
        )
        CelestialMechanicsEngine.propagateNBody(
          initialBodies = listOf(earth0.copy(j2 = 0.0), sat0),
          tStartS = 0.0,
          tEndS = tEnd,
          method = NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4,
          forceModel = fm,
          symplecticSteps = steps,
          maxRecordedSnapshots = 160,
        ).asMechanics()
      }
      PerturbationModelKind.ATMOSPHERIC_DRAG -> {
        // Exaggerated educational ballistic coeff so decay is clearly visible over 3 orbits
        val fm = CompositeForceModel(listOf(NewtonianNBodyForceModel, SimplifiedLeoDragForceModel(0, ballisticCoeffM2PerKg = 80.0)))
        CelestialMechanicsEngine.propagateNBody(
          initialBodies = listOf(earth0.copy(j2 = 0.0), sat0),
          tStartS = 0.0,
          tEndS = tEnd,
          method = NBodyPropagationMethod.ADAPTIVE_DOPRI5,
          forceModel = fm,
          adaptiveConfig = AdaptiveOdeConfig(absTol = 1e-4, relTol = 1e-7, maxSteps = 4000, recordTrajectory = true),
          maxRecordedSnapshots = 160,
        ).asMechanics()
      }
    }
    val pertSim = when (pertRes) {
      is MechanicsResult.Ok -> pertRes.value
      is MechanicsResult.Err -> return pertRes
    }

    val unpPts = baseSim.snapshots.map { s -> (s.bodies[1].positionM - s.bodies[0].positionM).let { it.x to it.y } }
    val perPts = pertSim.snapshots.map { s -> (s.bodies[1].positionM - s.bodies[0].positionM).let { it.x to it.y } }
    val rStart = (pertSim.snapshots.first().bodies[1].positionM - pertSim.snapshots.first().bodies[0].positionM).magnitude()
    val rEnd = (pertSim.snapshots.last().bodies[1].positionM - pertSim.snapshots.last().bodies[0].positionM).magnitude()
    val altDriftKm = (rEnd - rStart) / 1000.0
    val vStartRel = (pertSim.snapshots.first().bodies[1].velocityMPerS - pertSim.snapshots.first().bodies[0].velocityMPerS).magnitude()
    val vEndRel = (pertSim.snapshots.last().bodies[1].velocityMPerS - pertSim.snapshots.last().bodies[0].velocityMPerS).magnitude()
    val epsStart = 0.5 * vStartRel * vStartRel - mu / rStart
    val epsEnd = 0.5 * vEndRel * vEndRel - mu / rEnd
    val eRel = if (model == PerturbationModelKind.J2_OBLATENESS) {
      pertSim.conservation.maxRelEnergyError ?: 0.0
    } else {
      (epsEnd - epsStart) / max(1.0, abs(epsStart))
    }

    val j2Real = (CelestialMechanicsEngine.j2SecularRates(aM, effE, incRad) as OrbitResult.Ok).value
    val (mA, vA, uA, mB, vB, uB, isCons, note) = when (model) {
      PerturbationModelKind.J2_OBLATENESS -> Octuple(
        "Real dΩ/dt", j2Real.raanDotRadPerS * (180.0 / PI) * OrbitalConstants.DAY_S, "°/day",
        "Real dω/dt", j2Real.argPeriapsisDotRadPerS * (180.0 / PI) * OrbitalConstants.DAY_S, "°/day",
        true,
        "Readouts show true Earth J₂ secular rates (critical inc ≈ 63.43° gives dω/dt = 0). Trajectory uses 25× J₂ via EF-7 SYMPLECTIC_YOSHIDA_4 so precession is visible over a few orbits. Simplified educational model, not a high-fidelity propagator.",
      )
      PerturbationModelKind.THIRD_BODY_LUNAR -> Octuple(
        "Δr end", altDriftKm, "km",
        "Tidal grad", (CelestialMechanicsEngine.tidalAccelerationGradient(OrbitalConstants.GM_MOON / OrbitalConstants.G, 384_400_000.0, aM) as OrbitResult.Ok).value, "m/s²",
        false,
        "Uses EF-7 ThirdBodyPerturbationModel (non-conservative relative energy). Trajectory scales lunar mass 20× for visual separation over short duration; readout shows unscaled real lunar tidal gradient. Simplified demo only.",
      )
      PerturbationModelKind.ATMOSPHERIC_DRAG -> Octuple(
        "End Δr", altDriftKm, "km",
        "End speed", (pertSim.snapshots.last().bodies[1].velocityMPerS - pertSim.snapshots.last().bodies[0].velocityMPerS).magnitude(), "m/s",
        false,
        "Simplified exponential drag plug-in (valid ~180–1200 km) propagated with EF-7 ADAPTIVE_DOPRI5; ballistic coefficient scaled up so orbital decay is visible across a few orbits. Not a high-fidelity ephemeris/MSIS model.",
      )
    }

    return MechanicsResult.Ok(
      PerturbationEval(
        model = model,
        altitudeKm = altitudeKm,
        inclinationDeg = inclinationDeg,
        eccentricity = effE,
        durationS = tEnd,
        unperturbedPointsM = unpPts,
        perturbedPointsM = perPts,
        metricAName = mA,
        metricAValue = vA,
        metricAUnit = uA,
        metricBName = mB,
        metricBValue = vB,
        metricBUnit = uB,
        altitudeDriftKm = altDriftKm,
        energyChangeRel = eRel,
        isConservative = isCons,
        scopeNote = note,
      ),
    )
  }

  private data class Octuple(
    val mA: String, val vA: Double, val uA: String,
    val mB: String, val vB: Double, val uB: String,
    val isCons: Boolean, val note: String,
  )
}
