package com.example.physics.gravitation

import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsFailure
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.SolutionOrigin
import com.example.physics.orbits.ClassicalOrbitalElements
import com.example.physics.orbits.EarthOrbitRegime
import com.example.physics.orbits.OrbitResult
import com.example.physics.orbits.OrbitType
import com.example.physics.orbits.OrbitalConstants
import com.example.physics.orbits.OrbitalMechanicsEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ---- Central Body Presets shared by G9, G19–G22 ----

enum class GravityBodyPreset(
  val label: String,
  val mu: Double,
  val radiusM: Double,
  val rotationRateRadPerS: Double,
) {
  EARTH("Earth", OrbitalConstants.GM_EARTH, OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M, OrbitalConstants.EARTH_ROTATION_RATE_RAD_S),
  MOON("Moon", OrbitalConstants.GM_MOON, 1_737_400.0, 2.6617e-6),
  MARS("Mars", OrbitalConstants.GM_MARS, 3_396_200.0, 7.0882e-5),
  JUPITER("Jupiter", OrbitalConstants.GM_JUPITER, 71_492_000.0, 1.7585e-4),
  SUN("Sun", OrbitalConstants.GM_SUN, 696_340_000.0, 2.8653e-6),
}

// ---- Result DTOs for G16–G23 ----

data class KeplerFirstEval(
  val semiMajorAxisM: Double,
  val semiMinorAxisM: Double,
  val eccentricity: Double,
  val semiLatusRectumM: Double,
  val focalOffsetM: Double,
  val periapsisM: Double,
  val apoapsisM: Double,
  val probeTrueAnomalyRad: Double,
  val probeRadiusM: Double,
  val probePointM: Pair<Double, Double>,
  val focusDistanceSumResidualM: Double, // |r1 + r2 - 2a|
  val orbitPointsM: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class AreaSweepWedge(
  val startTrueAnomalyRad: Double,
  val endTrueAnomalyRad: Double,
  val durationS: Double,
  val numericalAreaM2: Double,
  val analyticalAreaM2: Double,
  val polygonPointsM: List<Pair<Double, Double>>,
  val meanSpeedMPerS: Double,
)

data class KeplerSecondEval(
  val semiMajorAxisM: Double,
  val eccentricity: Double,
  val periodS: Double,
  val arealVelocityM2PerS: Double,
  val specificAngularMomentumM2PerS: Double,
  val periapsisWedge: AreaSweepWedge,
  val apoapsisWedge: AreaSweepWedge,
  val areaDifferenceRel: Double,
  val orbitPointsM: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class PlanetaryKeplerEntry(
  val name: String,
  val semiMajorAxisAu: Double,
  val periodYears: Double,
  val t2OverA3: Double,
)

data class KeplerThirdEval(
  val centralMassSolar: Double,
  val customSemiMajorAxisAu: Double,
  val customPeriodYears: Double,
  val keplerConstantS2PerM3: Double,
  val customT2OverA3Solar: Double,
  val planets: List<PlanetaryKeplerEntry>,
  val logCurve: List<Pair<Double, Double>>, // (log10(a_AU), log10(T_yr))
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class CircularOrbitEval(
  val body: GravityBodyPreset,
  val radiusM: Double,
  val altitudeM: Double,
  val speedMPerS: Double,
  val escapeSpeedMPerS: Double,
  val speedRatioToEscape: Double,
  val periodS: Double,
  val centripetalAccelMPerS2: Double,
  val specificKineticJPerKg: Double,
  val specificPotentialJPerKg: Double,
  val specificTotalEnergyJPerKg: Double,
  val regime: EarthOrbitRegime?,
  val orbitPointsM: List<Pair<Double, Double>>,
  val probeAngleRad: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class EllipticalOrbitEval(
  val body: GravityBodyPreset,
  val elements: ClassicalOrbitalElements,
  val periapsisM: Double,
  val apoapsisM: Double,
  val periapsisSpeedMPerS: Double,
  val apoapsisSpeedMPerS: Double,
  val probeTrueAnomalyRad: Double,
  val probeRadiusM: Double,
  val probeSpeedMPerS: Double,
  val flightPathAngleRad: Double,
  val specificKineticJPerKg: Double,
  val specificPotentialJPerKg: Double,
  val specificTotalEnergyJPerKg: Double,
  val probePointM: Pair<Double, Double>,
  val probeVelocityUnit: Pair<Double, Double>,
  val orbitPointsM: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class OrbitalVelocityEval(
  val body: GravityBodyPreset,
  val radiusM: Double,
  val altitudeM: Double,
  val launchSpeedMPerS: Double,
  val circularSpeedMPerS: Double,
  val escapeSpeedMPerS: Double,
  val specificEnergyJPerKg: Double,
  val launchRegime: String,
  val circularCurve: List<Pair<Double, Double>>, // (altitudeKm, speedKmPerS)
  val escapeCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class OrbitalPeriodReference(
  val label: String,
  val semiMajorAxisM: Double,
  val periodS: Double,
)

data class OrbitalPeriodEval(
  val body: GravityBodyPreset,
  val semiMajorAxisM: Double,
  val altitudeM: Double,
  val periodS: Double,
  val meanMotionRadPerS: Double,
  val orbitsPerDay: Double,
  val regime: EarthOrbitRegime?,
  val curve: List<Pair<Double, Double>>, // (altitudeKm, periodHours)
  val references: List<OrbitalPeriodReference>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class GeostationaryEval(
  val geoRadiusM: Double,
  val geoAltitudeM: Double,
  val geoSpeedMPerS: Double,
  val siderealPeriodS: Double,
  val activeRadiusM: Double,
  val activePeriodS: Double,
  val inclinationDeg: Double,
  val eccentricity: Double,
  val prograde: Boolean,
  val classification: String, // "GEOSTATIONARY", "GEOSYNCHRONOUS (INCLINED)", "GEOSYNCHRONOUS (ECCENTRIC)", "RETROGRADE", "DRIFTING"
  val isTrueGeostationary: Boolean,
  val earthMaxVisibleLatitudeDeg: Double,
  val groundTrackDeg: List<Pair<Double, Double>>, // (relLonDeg, latDeg) over 1 sidereal day
  val earthRadiusM: Double,
  val orbitPointsM: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

/**
 * Thin stateless facade for Gravitation **`G16–G23`** (`GROUP G-B: Planetary and satellite motion`).
 * Strictly delegates two-body, Kepler, anomaly, vis-viva, period, and geostationary math to
 * accepted EF-7 [OrbitalMechanicsEngine] and [OrbitalConstants].
 */
object GravitationOrbitalFacade {

  private data class PlanetRef(val name: String, val aAu: Double)

  private val SOLAR_PLANETS = listOf(
    PlanetRef("Mercury", 0.3871),
    PlanetRef("Venus", 0.7233),
    PlanetRef("Earth", 1.0000),
    PlanetRef("Mars", 1.5237),
    PlanetRef("Jupiter", 5.2034),
    PlanetRef("Saturn", 9.5371),
    PlanetRef("Uranus", 19.1913),
    PlanetRef("Neptune", 30.0690),
  )

  private fun <T> OrbitResult<T>.toMechanics(): MechanicsResult<T> = when (this) {
    is OrbitResult.Ok -> MechanicsResult.Ok(value)
    is OrbitResult.Err -> MechanicsResult.Err(MechanicsFailure.InvalidInput(failure.toString()))
  }

  private fun sampleEllipsePoints(p: Double, e: Double, samples: Int = 96): List<Pair<Double, Double>> {
    return (0..samples).map { i ->
      val nu = 2.0 * PI * i / samples
      val r = (OrbitalMechanicsEngine.conicRadius(p, e, nu) as OrbitResult.Ok).value
      (r * cos(nu)) to (r * sin(nu))
    }
  }

  // ---- G16: Kepler's first law ----
  fun evaluateKeplerFirst(
    semiMajorAxisAu: Double,
    eccentricity: Double,
    probeTrueAnomalyDeg: Double,
  ): MechanicsResult<KeplerFirstEval> {
    if (!semiMajorAxisAu.isFinite() || semiMajorAxisAu <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Semi-major axis a must be finite and > 0 AU"))
    }
    if (!eccentricity.isFinite() || eccentricity < 0.0 || eccentricity >= 1.0) {
      return MechanicsResult.Err(
        MechanicsFailure.InvalidInput("Elliptical orbit requires 0 <= e < 1 (received e = $eccentricity); parabolic/hyperbolic are unbound"),
      )
    }
    if (!probeTrueAnomalyDeg.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("True anomaly must be finite"))
    }
    val aM = semiMajorAxisAu * OrbitalConstants.AU_M
    val pM = aM * (1.0 - eccentricity * eccentricity)
    val bM = aM * sqrt(1.0 - eccentricity * eccentricity)
    val cM = aM * eccentricity
    val nuRad = probeTrueAnomalyDeg * PI / 180.0
    val rProbe = when (val r = OrbitalMechanicsEngine.conicRadius(pM, eccentricity, nuRad).toMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val px = rProbe * cos(nuRad)
    val py = rProbe * sin(nuRad)
    val r2 = sqrt((px + 2.0 * cM) * (px + 2.0 * cM) + py * py)
    val pts = sampleEllipsePoints(pM, eccentricity)
    return MechanicsResult.Ok(
      KeplerFirstEval(
        semiMajorAxisM = aM,
        semiMinorAxisM = bM,
        eccentricity = eccentricity,
        semiLatusRectumM = pM,
        focalOffsetM = cM,
        periapsisM = aM * (1.0 - eccentricity),
        apoapsisM = aM * (1.0 + eccentricity),
        probeTrueAnomalyRad = nuRad,
        probeRadiusM = rProbe,
        probePointM = px to py,
        focusDistanceSumResidualM = abs((rProbe + r2) - 2.0 * aM),
        orbitPointsM = pts,
        scopeNote = "Kepler's 1st law via EF-7 conic r(ν) = p/(1+e cos ν). Primary mass sits at focus F₁(0,0); empty focus sits at F₂(−2ae, 0); constant r₁+r₂ = 2a.",
      ),
    )
  }

  // ---- G17: Kepler's second law ----
  fun evaluateKeplerSecond(
    semiMajorAxisAu: Double,
    eccentricity: Double,
    sweepFractionOfPeriod: Double = 0.08,
    phaseOffsetFraction: Double = 0.0,
  ): MechanicsResult<KeplerSecondEval> {
    if (!semiMajorAxisAu.isFinite() || semiMajorAxisAu <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Semi-major axis must be > 0"))
    }
    if (!eccentricity.isFinite() || eccentricity < 0.0 || eccentricity >= 1.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Kepler 2nd law elliptic demo requires 0 <= e < 1"))
    }
    if (!sweepFractionOfPeriod.isFinite() || sweepFractionOfPeriod <= 0.0 || sweepFractionOfPeriod > 0.25) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("sweepFractionOfPeriod must be in (0, 0.25]"))
    }
    val mu = OrbitalConstants.GM_SUN
    val aM = semiMajorAxisAu * OrbitalConstants.AU_M
    val pM = aM * (1.0 - eccentricity * eccentricity)
    val period = when (val r = OrbitalMechanicsEngine.orbitalPeriod(aM, mu).toMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val dt = period * sweepFractionOfPeriod
    val elementsAt = { nu: Double ->
      ClassicalOrbitalElements(
        semiMajorAxisM = aM,
        semiLatusRectumM = pM,
        eccentricity = eccentricity,
        inclinationRad = 0.0,
        raanRad = null,
        argPeriapsisRad = null,
        trueAnomalyRad = if (eccentricity == 0.0) null else nu,
        argLatitudeRad = null,
        longitudePeriapsisRad = if (eccentricity == 0.0) null else 0.0,
        trueLongitudeRad = if (eccentricity == 0.0) nu else null,
        orbitType = if (eccentricity == 0.0) OrbitType.CIRCULAR else OrbitType.ELLIPTICAL,
        singularities = emptySet(),
        periapsisM = aM * (1.0 - eccentricity),
        apoapsisM = aM * (1.0 + eccentricity),
        specificEnergyJPerKg = -mu / (2.0 * aM),
        specificAngularMomentumM2PerS = sqrt(mu * pM),
        periodS = period,
        meanMotionRadPerS = 2.0 * PI / period,
      )
    }

    val start0 = (phaseOffsetFraction * 2.0 * PI) % (2.0 * PI)
    val st0 = when (val r = OrbitalMechanicsEngine.elementsToState(elementsAt(start0), mu).toMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val dAdt = (OrbitalMechanicsEngine.arealVelocity(st0.positionM, st0.velocityMPerS) as OrbitResult.Ok).value
    val hMag = (OrbitalMechanicsEngine.specificAngularMomentum(st0.positionM, st0.velocityMPerS) as OrbitResult.Ok).value.magnitude()

    fun buildWedge(tStartFromPeri: Double): MechanicsResult<AreaSweepWedge> {
      val steps = 28
      val pts = ArrayList<Pair<Double, Double>>(steps + 2)
      pts.add(0.0 to 0.0)
      var speedSum = 0.0
      var firstNu = 0.0
      var lastNu = 0.0
      for (i in 0..steps) {
        val t = tStartFromPeri + dt * i / steps
        val st = when (val r = OrbitalMechanicsEngine.propagateKeplerian(elementsAt(0.0), t, mu).toMechanics()) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        pts.add(st.positionM.x to st.positionM.y)
        speedSum += st.speedMPerS
        val nu = kotlin.math.atan2(st.positionM.y, st.positionM.x)
        if (i == 0) firstNu = nu
        if (i == steps) lastNu = nu
      }
      // Shoelace polygon area
      var area2 = 0.0
      for (i in pts.indices) {
        val a = pts[i]
        val b = pts[(i + 1) % pts.size]
        area2 += a.first * b.second - b.first * a.second
      }
      return MechanicsResult.Ok(
        AreaSweepWedge(
          startTrueAnomalyRad = firstNu,
          endTrueAnomalyRad = lastNu,
          durationS = dt,
          numericalAreaM2 = 0.5 * abs(area2),
          analyticalAreaM2 = dAdt * dt,
          polygonPointsM = pts,
          meanSpeedMPerS = speedSum / (steps + 1),
        ),
      )
    }

    val periWedge = when (val r = buildWedge(phaseOffsetFraction * period - 0.5 * dt)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val apoWedge = when (val r = buildWedge(0.5 * period - 0.5 * dt)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val relDiff = abs(periWedge.numericalAreaM2 - apoWedge.numericalAreaM2) /
      maxOf(1e-30, apoWedge.analyticalAreaM2)

    return MechanicsResult.Ok(
      KeplerSecondEval(
        semiMajorAxisM = aM,
        eccentricity = eccentricity,
        periodS = period,
        arealVelocityM2PerS = dAdt,
        specificAngularMomentumM2PerS = hMag,
        periapsisWedge = periWedge,
        apoapsisWedge = apoWedge,
        areaDifferenceRel = relDiff,
        orbitPointsM = sampleEllipsePoints(pM, eccentricity),
        scopeNote = "Equal-time wedges propagated via EF-7 Kepler solver. Conservation of angular momentum h = |r×v| keeps dA/dt = h/2 constant everywhere along the ellipse.",
      ),
    )
  }

  // ---- G18: Kepler's third law ----
  fun evaluateKeplerThird(
    centralMassSolar: Double,
    customSemiMajorAxisAu: Double,
  ): MechanicsResult<KeplerThirdEval> {
    if (!centralMassSolar.isFinite() || centralMassSolar <= 0.0 || !customSemiMajorAxisAu.isFinite() || customSemiMajorAxisAu <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Central mass (M☉) and semi-major axis (AU) must be > 0"))
    }
    val mu = OrbitalConstants.GM_SUN * centralMassSolar
    val planets = SOLAR_PLANETS.map { p ->
      val aM = p.aAu * OrbitalConstants.AU_M
      val tS = (OrbitalMechanicsEngine.orbitalPeriod(aM, mu) as OrbitResult.Ok).value
      val tYr = tS / OrbitalConstants.JULIAN_YEAR_S
      val ratio = (tYr * tYr) / (p.aAu * p.aAu * p.aAu)
      PlanetaryKeplerEntry(p.name, p.aAu, tYr, ratio)
    }
    val customA = customSemiMajorAxisAu * OrbitalConstants.AU_M
    val customTs = when (val r = OrbitalMechanicsEngine.orbitalPeriod(customA, mu).toMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val customTYr = customTs / OrbitalConstants.JULIAN_YEAR_S
    val keplerConst = (4.0 * PI * PI) / mu
    val logCurve = (0..24).map { i ->
      val logA = -0.5 + 2.1 * i / 24.0
      val aM = Math.pow(10.0, logA) * OrbitalConstants.AU_M
      val tYr = (OrbitalMechanicsEngine.orbitalPeriod(aM, mu) as OrbitResult.Ok).value / OrbitalConstants.JULIAN_YEAR_S
      logA to kotlin.math.log10(tYr)
    }
    return MechanicsResult.Ok(
      KeplerThirdEval(
        centralMassSolar = centralMassSolar,
        customSemiMajorAxisAu = customSemiMajorAxisAu,
        customPeriodYears = customTYr,
        keplerConstantS2PerM3 = keplerConst,
        customT2OverA3Solar = (customTYr * customTYr) / (customSemiMajorAxisAu * customSemiMajorAxisAu * customSemiMajorAxisAu),
        planets = planets,
        logCurve = logCurve,
        scopeNote = "T² = (4π² / GM) a³ via EF-7 orbitalPeriod (test-particle limit m ≪ M). In units of yr and AU around 1 M☉, T²/a³ = 1.000; log₁₀ T vs log₁₀ a has slope 3/2.",
      ),
    )
  }

  // ---- G19: Circular orbits ----
  fun evaluateCircularOrbit(
    body: GravityBodyPreset,
    altitudeKm: Double,
    probePhaseDeg: Double,
  ): MechanicsResult<CircularOrbitEval> {
    if (!altitudeKm.isFinite() || altitudeKm < 0.0 || !probePhaseDeg.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Altitude must be finite and >= 0 km"))
    }
    val rM = body.radiusM + altitudeKm * 1000.0
    val v = when (val r = OrbitalMechanicsEngine.circularOrbitSpeed(rM, body.mu).toMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val vEsc = (OrbitalMechanicsEngine.escapeVelocity(rM, body.mu) as OrbitResult.Ok).value
    val period = (OrbitalMechanicsEngine.orbitalPeriod(rM, body.mu) as OrbitResult.Ok).value
    val eTot = (OrbitalMechanicsEngine.specificOrbitalEnergy(rM, v, body.mu) as OrbitResult.Ok).value
    val ke = 0.5 * v * v
    val pe = -body.mu / rM
    val regime = if (body == GravityBodyPreset.EARTH) {
      (OrbitalMechanicsEngine.classifyEarthOrbitRegime(altitudeKm * 1000.0, altitudeKm * 1000.0, 0.0, 0.0) as? OrbitResult.Ok)?.value
    } else null
    val pts = sampleEllipsePoints(rM, 0.0)
    return MechanicsResult.Ok(
      CircularOrbitEval(
        body = body,
        radiusM = rM,
        altitudeM = altitudeKm * 1000.0,
        speedMPerS = v,
        escapeSpeedMPerS = vEsc,
        speedRatioToEscape = vEsc / v,
        periodS = period,
        centripetalAccelMPerS2 = (v * v) / rM,
        specificKineticJPerKg = ke,
        specificPotentialJPerKg = pe,
        specificTotalEnergyJPerKg = eTot,
        regime = regime,
        orbitPointsM = pts,
        probeAngleRad = probePhaseDeg * PI / 180.0,
        scopeNote = "Circular orbit (e = 0) via EF-7: gravity supplies centripetal acceleration v²/r = μ/r². Virial theorem holds: K = −E = −U/2 and v_esc = √2 v_c.",
      ),
    )
  }

  // ---- G20: Elliptical orbits ----
  fun evaluateEllipticalOrbit(
    body: GravityBodyPreset,
    periapsisAltitudeKm: Double,
    eccentricity: Double,
    meanAnomalyDeg: Double,
  ): MechanicsResult<EllipticalOrbitEval> {
    if (!periapsisAltitudeKm.isFinite() || periapsisAltitudeKm < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Periapsis altitude must be finite and >= 0 km"))
    }
    if (!eccentricity.isFinite() || eccentricity <= 0.0 || eccentricity >= 1.0) {
      return MechanicsResult.Err(
        MechanicsFailure.InvalidInput("Elliptical orbit strictly requires 0 < e < 1 (received e = $eccentricity)"),
      )
    }
    if (!meanAnomalyDeg.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Mean anomaly must be finite"))
    }
    val rpM = body.radiusM + periapsisAltitudeKm * 1000.0
    val aM = rpM / (1.0 - eccentricity)
    val pM = aM * (1.0 - eccentricity * eccentricity)
    val raM = aM * (1.0 + eccentricity)
    val period = (OrbitalMechanicsEngine.orbitalPeriod(aM, body.mu) as OrbitResult.Ok).value
    val mRad = meanAnomalyDeg * PI / 180.0
    val nuRad = when (val r = OrbitalMechanicsEngine.meanToTrueAnomaly(mRad, eccentricity).toMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val elements = ClassicalOrbitalElements(
      semiMajorAxisM = aM,
      semiLatusRectumM = pM,
      eccentricity = eccentricity,
      inclinationRad = 0.0,
      raanRad = null,
      argPeriapsisRad = null,
      trueAnomalyRad = nuRad,
      argLatitudeRad = null,
      longitudePeriapsisRad = 0.0,
      trueLongitudeRad = null,
      orbitType = OrbitType.ELLIPTICAL,
      singularities = emptySet(),
      periapsisM = rpM,
      apoapsisM = raM,
      specificEnergyJPerKg = -body.mu / (2.0 * aM),
      specificAngularMomentumM2PerS = sqrt(body.mu * pM),
      periodS = period,
      meanMotionRadPerS = 2.0 * PI / period,
    )
    val state = when (val r = OrbitalMechanicsEngine.elementsToState(elements, body.mu).toMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val vp = (OrbitalMechanicsEngine.visVivaSpeed(rpM, aM, body.mu) as OrbitResult.Ok).value
    val va = (OrbitalMechanicsEngine.visVivaSpeed(raM, aM, body.mu) as OrbitResult.Ok).value
    val gamma = (OrbitalMechanicsEngine.flightPathAngleFromElements(eccentricity, nuRad) as OrbitResult.Ok).value
    val vMag = state.speedMPerS
    val rMag = state.radiusM
    val ke = 0.5 * vMag * vMag
    val pe = -body.mu / rMag
    val vUnit = if (vMag > 0.0) (state.velocityMPerS.x / vMag) to (state.velocityMPerS.y / vMag) else 0.0 to 1.0
    return MechanicsResult.Ok(
      EllipticalOrbitEval(
        body = body,
        elements = elements,
        periapsisM = rpM,
        apoapsisM = raM,
        periapsisSpeedMPerS = vp,
        apoapsisSpeedMPerS = va,
        probeTrueAnomalyRad = nuRad,
        probeRadiusM = rMag,
        probeSpeedMPerS = vMag,
        flightPathAngleRad = gamma,
        specificKineticJPerKg = ke,
        specificPotentialJPerKg = pe,
        specificTotalEnergyJPerKg = ke + pe,
        probePointM = state.positionM.x to state.positionM.y,
        probeVelocityUnit = vUnit,
        orbitPointsM = sampleEllipsePoints(pM, eccentricity),
        scopeNote = "Elliptical Keplerian orbit (0 < e < 1) via EF-7 meanToTrueAnomaly + elementsToState. Speed varies by vis-viva v² = μ(2/r − 1/a) while ε and h remain constant.",
      ),
    )
  }

  // ---- G21: Orbital velocity ----
  fun evaluateOrbitalVelocity(
    body: GravityBodyPreset,
    altitudeKm: Double,
    launchSpeedRatioToCircular: Double,
  ): MechanicsResult<OrbitalVelocityEval> {
    if (!altitudeKm.isFinite() || altitudeKm < 0.0 || !launchSpeedRatioToCircular.isFinite() || launchSpeedRatioToCircular <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Altitude >= 0 km and speed ratio > 0 required"))
    }
    val rM = body.radiusM + altitudeKm * 1000.0
    val vc = when (val r = OrbitalMechanicsEngine.circularOrbitSpeed(rM, body.mu).toMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val ve = (OrbitalMechanicsEngine.escapeVelocity(rM, body.mu) as OrbitResult.Ok).value
    val vLaunch = vc * launchSpeedRatioToCircular
    val eps = (OrbitalMechanicsEngine.specificOrbitalEnergy(rM, vLaunch, body.mu) as OrbitResult.Ok).value
    val regime = when {
      launchSpeedRatioToCircular < 0.995 -> "SUB-CIRCULAR (ELLIPSE W/ r_p < r)"
      launchSpeedRatioToCircular <= 1.005 -> "CIRCULAR (e ≈ 0)"
      launchSpeedRatioToCircular < sqrt(2.0) - 0.005 -> "ELLIPTICAL (r_a > r)"
      launchSpeedRatioToCircular <= sqrt(2.0) + 0.005 -> "PARABOLIC ESCAPE (e ≈ 1)"
      else -> "HYPERBOLIC ESCAPE (e > 1)"
    }
    val hMax = maxOf(altitudeKm * 2.2, 2000.0)
    val cCurve = (0..28).map { i ->
      val hKm = hMax * i / 28.0
      val ri = body.radiusM + hKm * 1000.0
      val vci = (OrbitalMechanicsEngine.circularOrbitSpeed(ri, body.mu) as OrbitResult.Ok).value
      hKm to (vci / 1000.0)
    }
    val eCurve = (0..28).map { i ->
      val hKm = hMax * i / 28.0
      val ri = body.radiusM + hKm * 1000.0
      val vei = (OrbitalMechanicsEngine.escapeVelocity(ri, body.mu) as OrbitResult.Ok).value
      hKm to (vei / 1000.0)
    }
    return MechanicsResult.Ok(
      OrbitalVelocityEval(
        body = body,
        radiusM = rM,
        altitudeM = altitudeKm * 1000.0,
        launchSpeedMPerS = vLaunch,
        circularSpeedMPerS = vc,
        escapeSpeedMPerS = ve,
        specificEnergyJPerKg = eps,
        launchRegime = regime,
        circularCurve = cCurve,
        escapeCurve = eCurve,
        scopeNote = "EF-7 circular v_c = √(μ/r) and escape v_esc = √(2μ/r) = √2 v_c. Assumes tangential launch outside atmosphere with zero drag.",
      ),
    )
  }

  // ---- G22: Orbital period ----
  fun evaluateOrbitalPeriod(
    body: GravityBodyPreset,
    altitudeKm: Double,
  ): MechanicsResult<OrbitalPeriodEval> {
    if (!altitudeKm.isFinite() || altitudeKm < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Altitude must be finite and >= 0 km"))
    }
    val aM = body.radiusM + altitudeKm * 1000.0
    val period = when (val r = OrbitalMechanicsEngine.orbitalPeriod(aM, body.mu).toMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val n = (2.0 * PI) / period
    val orbitsDay = OrbitalConstants.DAY_S / period
    val regime = if (body == GravityBodyPreset.EARTH) {
      (OrbitalMechanicsEngine.classifyEarthOrbitRegime(altitudeKm * 1000.0, altitudeKm * 1000.0, 0.0, 0.0) as? OrbitResult.Ok)?.value
    } else null
    val hMax = maxOf(altitudeKm * 1.4, if (body == GravityBodyPreset.EARTH) 40_000.0 else body.radiusM * 0.008)
    val curve = (0..32).map { i ->
      val hKm = hMax * i / 32.0
      val ai = body.radiusM + hKm * 1000.0
      val ti = (OrbitalMechanicsEngine.orbitalPeriod(ai, body.mu) as OrbitResult.Ok).value
      hKm to (ti / 3600.0)
    }
    val refs = if (body == GravityBodyPreset.EARTH) {
      listOf(
        OrbitalPeriodReference("LEO (400 km)", body.radiusM + 400_000.0, (OrbitalMechanicsEngine.orbitalPeriod(body.radiusM + 400_000.0, body.mu) as OrbitResult.Ok).value),
        OrbitalPeriodReference("MEO (20,200 km)", body.radiusM + 20_200_000.0, (OrbitalMechanicsEngine.orbitalPeriod(body.radiusM + 20_200_000.0, body.mu) as OrbitResult.Ok).value),
        OrbitalPeriodReference("GEO (35,786 km)", (OrbitalMechanicsEngine.geostationaryRadius() as OrbitResult.Ok).value, OrbitalConstants.SIDEREAL_DAY_S),
      )
    } else {
      listOf(
        OrbitalPeriodReference("Low (0.1 R)", body.radiusM * 1.1, (OrbitalMechanicsEngine.orbitalPeriod(body.radiusM * 1.1, body.mu) as OrbitResult.Ok).value),
        OrbitalPeriodReference("Mid (2 R)", body.radiusM * 2.0, (OrbitalMechanicsEngine.orbitalPeriod(body.radiusM * 2.0, body.mu) as OrbitResult.Ok).value),
        OrbitalPeriodReference("High (5 R)", body.radiusM * 5.0, (OrbitalMechanicsEngine.orbitalPeriod(body.radiusM * 5.0, body.mu) as OrbitResult.Ok).value),
      )
    }
    return MechanicsResult.Ok(
      OrbitalPeriodEval(
        body = body,
        semiMajorAxisM = aM,
        altitudeM = altitudeKm * 1000.0,
        periodS = period,
        meanMotionRadPerS = n,
        orbitsPerDay = orbitsDay,
        regime = regime,
        curve = curve,
        references = refs,
        scopeNote = "Orbital period T = 2π √(a³/μ) via EF-7 orbitalPeriod. Depends strictly on semi-major axis a, not eccentricity e or satellite mass (m ≪ M).",
      ),
    )
  }

  // ---- G23: Geostationary satellites ----
  fun evaluateGeostationary(
    inclinationDeg: Double,
    eccentricity: Double,
    periodRatioToSidereal: Double,
    prograde: Boolean,
  ): MechanicsResult<GeostationaryEval> {
    if (!inclinationDeg.isFinite() || inclinationDeg !in 0.0..90.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Inclination must be in [0°, 90°]"))
    }
    if (!eccentricity.isFinite() || eccentricity < 0.0 || eccentricity >= 0.45) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Eccentricity must be in [0, 0.45) for GSO/GEO visualization"))
    }
    if (!periodRatioToSidereal.isFinite() || periodRatioToSidereal !in 0.5..1.5) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Period ratio must be in [0.5, 1.5]"))
    }
    val mu = OrbitalConstants.GM_EARTH
    val re = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M
    val omegaE = OrbitalConstants.EARTH_ROTATION_RATE_RAD_S
    val rGeo = (OrbitalMechanicsEngine.geostationaryRadius(mu, omegaE) as OrbitResult.Ok).value
    val vGeo = (OrbitalMechanicsEngine.circularOrbitSpeed(rGeo, mu) as OrbitResult.Ok).value
    val tSid = OrbitalConstants.SIDEREAL_DAY_S
    val activeT = tSid * periodRatioToSidereal
    val activeA = (OrbitalMechanicsEngine.semiMajorAxisFromPeriod(activeT, mu) as OrbitResult.Ok).value
    val activeP = activeA * (1.0 - eccentricity * eccentricity)
    val incRad = inclinationDeg * PI / 180.0
    val dirSign = if (prograde) 1.0 else -1.0

    val nearSync = abs(periodRatioToSidereal - 1.0) <= 0.015
    val nearEq = inclinationDeg <= 1.0
    val nearCirc = eccentricity <= 0.015
    val isTrueGeo = prograde && nearSync && nearEq && nearCirc
    val cls = when {
      isTrueGeo -> "GEOSTATIONARY (GEO)"
      !prograde -> "RETROGRADE (NOT GEO)"
      nearSync && !nearEq -> "GEOSYNCHRONOUS (INCLINED)"
      nearSync && !nearCirc -> "GEOSYNCHRONOUS (ECCENTRIC)"
      else -> "DRIFTING (NON-SYNC)"
    }

    // Sub-satellite ground track over 1 sidereal day (lat, relLon in degrees)
    val track = (0..72).map { i ->
      val t = tSid * i / 72.0
      val meanM = (2.0 * PI / activeT) * t
      val nu = if (eccentricity < 1e-9) meanM else (OrbitalMechanicsEngine.meanToTrueAnomaly(meanM, eccentricity) as OrbitResult.Ok).value
      // Argument of latitude measured from ascending node
      val sinLat = sin(incRad) * sin(nu)
      val latDeg = kotlin.math.asin(sinLat.coerceIn(-1.0, 1.0)) * 180.0 / PI
      val lonInertial = kotlin.math.atan2(cos(incRad) * sin(nu), cos(nu)) * dirSign
      var relLon = (lonInertial - omegaE * t) * 180.0 / PI
      while (relLon > 180.0) relLon -= 360.0
      while (relLon < -180.0) relLon += 360.0
      relLon to latDeg
    }

    val maxVisLatDeg = acos((re / rGeo).coerceIn(0.0, 1.0)) * 180.0 / PI
    return MechanicsResult.Ok(
      GeostationaryEval(
        geoRadiusM = rGeo,
        geoAltitudeM = rGeo - re,
        geoSpeedMPerS = vGeo,
        siderealPeriodS = tSid,
        activeRadiusM = activeA,
        activePeriodS = activeT,
        inclinationDeg = inclinationDeg,
        eccentricity = eccentricity,
        prograde = prograde,
        classification = cls,
        isTrueGeostationary = isTrueGeo,
        earthMaxVisibleLatitudeDeg = maxVisLatDeg,
        groundTrackDeg = track,
        earthRadiusM = re,
        orbitPointsM = sampleEllipsePoints(activeP, eccentricity),
        scopeNote = "Exact GEO requires 4 conditions simultaneously: circular (e=0), equatorial (i=0°), prograde (eastward), and sidereal period T = 86,164.09 s (r = 42,164 km, h = 35,786 km). Non-zero i or e yields a geosynchronous figure-8 analemma.",
      ),
    )
  }
}
