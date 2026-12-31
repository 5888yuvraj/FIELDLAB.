package com.example.physics.gravitation

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsFailure
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.SolutionOrigin
import com.example.physics.orbits.CelestialBody
import com.example.physics.orbits.CelestialMechanicsEngine
import com.example.physics.orbits.ClassicalOrbitalElements
import com.example.physics.orbits.J2OblatenessForceModel
import com.example.physics.orbits.NBodyPropagationMethod
import com.example.physics.orbits.NewtonianNBodyForceModel
import com.example.physics.orbits.OrbitResult
import com.example.physics.orbits.OrbitType
import com.example.physics.orbits.OrbitalConstants
import com.example.physics.orbits.OrbitalMechanicsEngine
import com.example.physics.orbits.StateVector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// ---- Presets & DTOs for G64–G75 ----

enum class PlanetPreset(
  val label: String,
  val semiMajorAu: Double,
  val eccentricity: Double,
  val inclinationDeg: Double,
  val periodYears: Double,
) {
  MERCURY("Mercury", 0.3871, 0.2056, 7.00, 0.2408),
  VENUS("Venus", 0.7233, 0.0068, 3.39, 0.6152),
  EARTH("Earth", 1.0000, 0.0167, 0.00, 1.0000),
  MARS("Mars", 1.5237, 0.0934, 1.85, 1.8809),
  JUPITER("Jupiter", 5.2044, 0.0489, 1.30, 11.862),
  SATURN("Saturn", 9.5826, 0.0565, 2.49, 29.457),
  URANUS("Uranus", 19.218, 0.0463, 0.77, 84.02),
  NEPTUNE("Neptune", 30.110, 0.0095, 1.77, 164.8),
}

enum class MoonSystemPreset(
  val label: String,
  val primaryName: String,
  val moonName: String,
  val primaryMassKg: Double,
  val moonMassKg: Double,
  val primaryRadiusM: Double,
  val moonRadiusM: Double,
  val semiMajorKm: Double,
  val eccentricity: Double,
  val inclinationDeg: Double,
) {
  EARTH_MOON("Earth–Moon", "Earth", "Moon", 5.9722e24, 7.342e22, 6_371_000.0, 1_737_400.0, 384_400.0, 0.0549, 5.145),
  JUPITER_IO("Jupiter–Io", "Jupiter", "Io", 1.8982e27, 8.932e22, 69_911_000.0, 1_821_600.0, 421_700.0, 0.0041, 0.05),
  JUPITER_EUROPA("Jupiter–Europa", "Jupiter", "Europa", 1.8982e27, 4.800e22, 69_911_000.0, 1_560_800.0, 671_034.0, 0.009, 0.47),
  SATURN_TITAN("Saturn–Titan", "Saturn", "Titan", 5.6834e26, 1.345e23, 58_232_000.0, 2_574_700.0, 1_221_870.0, 0.0288, 0.35),
  MARS_PHOBOS("Mars–Phobos", "Mars", "Phobos", 6.4171e23, 1.066e16, 3_389_500.0, 11_267.0, 9_376.0, 0.0151, 1.09),
}

enum class EclipseClassification(val label: String) {
  NONE("No Eclipse"),
  TOTAL_SOLAR("Total Solar"),
  ANNULAR_SOLAR("Annular Solar"),
  PARTIAL_SOLAR("Partial Solar"),
  TOTAL_LUNAR("Total Lunar"),
  PARTIAL_LUNAR("Partial Lunar"),
  PENUMBRAL_LUNAR("Penumbral Lunar"),
}

enum class SmallBodyPreset(
  val label: String,
  val isComet: Boolean,
  val semiMajorAu: Double,
  val eccentricity: Double,
  val inclinationDeg: Double,
) {
  CERES("Ceres (Asteroid)", false, 2.767, 0.076, 10.6),
  APOPHIS("Apophis (NEO)", false, 0.922, 0.191, 3.3),
  ENCKE("2P/Encke (Comet)", true, 2.215, 0.848, 11.8),
  HALLEY("1P/Halley (Comet)", true, 17.834, 0.967, 162.3),
  HALE_BOPP("Hale-Bopp (Comet)", true, 186.0, 0.995, 89.4),
}

enum class SpacecraftPerturbChoice(val label: String) {
  KEPLERIAN("Two-Body Ideal"),
  J2_OBLATENESS("J₂ Oblateness"),
  J2_AND_DRAG("J₂ + Residual Drag"),
}

enum class InterplanetaryMissionPreset(
  val label: String,
  val originAu: Double,
  val targetAu: Double,
  val originPeriodDays: Double,
  val targetPeriodDays: Double,
  val departureBodyGM: Double,
  val departureParkRadiusKm: Double,
  val arrivalBodyGM: Double,
  val arrivalParkRadiusKm: Double,
) {
  EARTH_MARS("Earth → Mars", 1.0, 1.5237, 365.256, 686.98, OrbitalConstants.GM_EARTH, 6_678.0, OrbitalConstants.GM_MARS, 3_690.0),
  EARTH_VENUS("Earth → Venus", 1.0, 0.7233, 365.256, 224.70, OrbitalConstants.GM_EARTH, 6_678.0, 3.24859e14, 6_351.0),
  EARTH_JUPITER("Earth → Jupiter", 1.0, 5.2044, 365.256, 4332.59, OrbitalConstants.GM_EARTH, 6_678.0, OrbitalConstants.GM_JUPITER, 74_911.0),
  EARTH_MERCURY("Earth → Mercury", 1.0, 0.3871, 365.256, 87.97, OrbitalConstants.GM_EARTH, 6_678.0, 2.2032e13, 2_740.0),
  EARTH_SATURN("Earth → Saturn", 1.0, 9.5826, 365.256, 10759.2, OrbitalConstants.GM_EARTH, 6_678.0, 3.7931e16, 63_232.0),
}

enum class ReentryPreset(
  val label: String,
  val entryAltKm: Double,
  val entrySpeedKmS: Double,
  val flightPathAngleDeg: Double,
  val ballisticCoeffKgM2: Double,
  val noseRadiusM: Double,
) {
  LEO_CAPSULE("LEO Capsule", 120.0, 7.6, -2.2, 320.0, 2.0),
  LUNAR_RETURN("Lunar Return", 120.0, 10.9, -6.5, 420.0, 2.2),
  STEEP_BALLISTIC("Steep Ballistic", 120.0, 7.4, -12.0, 600.0, 0.8),
}

data class PlanetaryMotionEval(
  val preset: PlanetPreset,
  val semiMajorAu: Double,
  val eccentricity: Double,
  val perihelionAu: Double,
  val aphelionAu: Double,
  val periodYears: Double,
  val perihelionSpeedKmS: Double,
  val aphelionSpeedKmS: Double,
  val includeJupiterPerturb: Boolean,
  val maxPerturbOffsetAu: Double,
  val keplerPointsAu: List<Pair<Double, Double>>,
  val perturbedPointsAu: List<Pair<Double, Double>>,
  val currentPlanetAu: Pair<Double, Double>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class MoonMotionEval(
  val preset: MoonSystemPreset,
  val semiMajorKm: Double,
  val eccentricity: Double,
  val inclinationDeg: Double,
  val periodDays: Double,
  val periapsisSpeedKmS: Double,
  val apoapsisSpeedKmS: Double,
  val barycenterFromPrimaryKm: Double,
  val barycenterInsidePrimary: Boolean,
  val orbitPointsKm: List<Pair<Double, Double>>,
  val primaryWobblePointsKm: List<Pair<Double, Double>>,
  val currentMoonKm: Pair<Double, Double>,
  val currentPrimaryKm: Pair<Double, Double>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class EclipseEval(
  val phaseAngleDeg: Double,
  val nodalInclinationDeg: Double,
  val earthMoonDistanceScale: Double,
  val earthMoonDistanceKm: Double,
  val angularSunDeg: Double,
  val angularMoonDeg: Double,
  val umbraRadiusAtTargetKm: Double,
  val penumbraRadiusAtTargetKm: Double,
  val moonOffsetFromAxisKm: Double,
  val classification: EclipseClassification,
  val isSolarSide: Boolean,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class TidalLockingEval(
  val preset: MoonSystemPreset,
  val tidalAccelMPerS2: Double,
  val orbitalPeriodHours: Double,
  val spinPeriodHours: Double,
  val spinToOrbitRatio: Double,
  val bulgeLagDeg: Double,
  val isSynchronouslyLocked: Boolean,
  val estimatedDespinMyr: Double,
  val spinDecayCurve: List<Pair<Double, Double>>, // (normalized time, spin/orbit ratio)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class SmallBodyEval(
  val preset: SmallBodyPreset,
  val semiMajorAu: Double,
  val eccentricity: Double,
  val inclinationDeg: Double,
  val perihelionAu: Double,
  val aphelionAu: Double,
  val periodYears: Double,
  val perihelionSpeedKmS: Double,
  val aphelionSpeedKmS: Double,
  val crossesFrostLine: Boolean,
  val orbitPointsAu: List<Pair<Double, Double>>,
  val currentBodyAu: Pair<Double, Double>,
  val earthOrbitRadiusAu: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class MeteorTrajectoryEval(
  val entrySpeedKmS: Double,
  val entryAngleDeg: Double,
  val initialMassKg: Double,
  val peakDecelG: Double,
  val peakHeatFluxMwM2: Double,
  val finalAltitudeKm: Double,
  val remainingMassFraction: Double,
  val outcomeLabel: String,
  val trajectoryKm: List<Pair<Double, Double>>, // (downrange km, altitude km)
  val decelCurveG: List<Pair<Double, Double>>, // (altitude km, decel g)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class SpacecraftTrajectoryEval(
  val perturbChoice: SpacecraftPerturbChoice,
  val altitudeKm: Double,
  val eccentricity: Double,
  val inclinationDeg: Double,
  val periodMin: Double,
  val deltaVToRaise100KmMPerS: Double,
  val finalAltitudeDropKm: Double,
  val raanDriftDegPerDay: Double,
  val orbitPointsKm: List<Pair<Double, Double>>,
  val referenceCircleKm: Double,
  val currentPosKm: Pair<Double, Double>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class RocketPropulsionEval(
  val dryMassKg: Double,
  val propellantMassKg: Double,
  val ispS: Double,
  val massFlowKgS: Double,
  val pressureThrustTermN: Double,
  val exhaustVelocityMPerS: Double,
  val thrustN: Double,
  val burnTimeS: Double,
  val totalImpulseNs: Double,
  val idealDeltaVMPerS: Double,
  val gravityLossEstMPerS: Double,
  val dragLossEstMPerS: Double,
  val netDeltaVMPerS: Double,
  val massCurve: List<Pair<Double, Double>>, // (t/t_b, m/m0)
  val deltaVCurve: List<Pair<Double, Double>>, // (t/t_b, Δv m/s)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class RocketStageSummary(
  val stageIndex: Int,
  val initialMassKg: Double,
  val finalMassKg: Double,
  val massRatio: Double,
  val deltaVMPerS: Double,
)

data class MultiStageRocketEval(
  val stageCount: Int,
  val payloadMassKg: Double,
  val totalInitialMassKg: Double,
  val payloadFraction: Double,
  val totalDeltaVMPerS: Double,
  val equivalentSstoDeltaVMPerS: Double,
  val stagingAdvantageMPerS: Double,
  val stages: List<RocketStageSummary>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class InterplanetaryEval(
  val preset: InterplanetaryMissionPreset,
  val transferTimeDays: Double,
  val synodicPeriodDays: Double,
  val requiredPhaseAngleDeg: Double,
  val departureVInfKmS: Double,
  val departureC3Km2S2: Double,
  val departureBurnDeltaVKmS: Double,
  val arrivalVInfKmS: Double,
  val arrivalBurnDeltaVKmS: Double,
  val totalIdealDeltaVKmS: Double,
  val helioDeltaVKmS: Double,
  val originOrbitAu: Double,
  val targetOrbitAu: Double,
  val transferPointsAu: List<Pair<Double, Double>>,
  val currentCraftAu: Pair<Double, Double>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class ReentryEval(
  val preset: ReentryPreset,
  val entryAltKm: Double,
  val entrySpeedKmS: Double,
  val flightPathAngleDeg: Double,
  val ballisticCoeffKgM2: Double,
  val peakGLoad: Double,
  val peakHeatFluxMwM2: Double,
  val touchdownSpeedMPerS: Double,
  val flightTimeS: Double,
  val altVsSpeedProfile: List<Pair<Double, Double>>, // (speed km/s, altitude km)
  val altVsGLoadProfile: List<Pair<Double, Double>>, // (g-load, altitude km)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class SpaceDebrisEval(
  val targetAltKm: Double,
  val debrisAltOffsetKm: Double,
  val relInclinationDeg: Double,
  val missDistanceM: Double,
  val relativeSpeedKmS: Double,
  val combinedRadiusM: Double,
  val positionSigmaM: Double,
  val collisionProbability: Double,
  val riskLabel: String,
  val targetTrackKm: List<Pair<Double, Double>>,
  val debrisTrackKm: List<Pair<Double, Double>>,
  val currentTargetKm: Pair<Double, Double>,
  val currentDebrisKm: Pair<Double, Double>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

/**
 * Pure Kotlin/JVM facade for CI-9 Gravitation completion (`G64–G75`).
 * Reuses EF-7 (`OrbitalMechanicsEngine`, `CelestialMechanicsEngine`) and EF-2 (`PhysicalConstants`)
 * with zero Android/Compose dependencies.
 */
object GravitationSpaceFlightFacade {

  private const val R_SUN_M = 6.957e8
  private const val R_EARTH_M = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M
  private const val R_MOON_M = 1_737_400.0
  private const val MEAN_EARTH_MOON_M = 384_400_000.0
  private const val G0 = PhysicalConstants.STANDARD_GRAVITY_G0

  private fun invalid(msg: String) = MechanicsResult.Err(MechanicsFailure.InvalidInput(msg))

  // ---- G64: Planetary motion ----
  fun evaluatePlanetaryMotion(
    preset: PlanetPreset = PlanetPreset.MARS,
    semiMajorAu: Double = preset.semiMajorAu,
    eccentricity: Double = preset.eccentricity,
    includeJupiterPerturb: Boolean = true,
    phaseFraction: Double = 0.25,
  ): MechanicsResult<PlanetaryMotionEval> {
    if (!semiMajorAu.isFinite() || semiMajorAu <= 0.1 || semiMajorAu > 40.0) {
      return invalid("semiMajorAu must be in (0.1, 40.0]")
    }
    if (!eccentricity.isFinite() || eccentricity !in 0.0..<0.95) {
      return invalid("eccentricity must be in [0.0, 0.95)")
    }
    val mu = OrbitalConstants.GM_SUN
    val aM = semiMajorAu * OrbitalConstants.AU_M
    val pM = aM * (1.0 - eccentricity * eccentricity)
    val periodS = when (val r = OrbitalMechanicsEngine.orbitalPeriod(aM, mu)) {
      is OrbitResult.Ok -> r.value
      is OrbitResult.Err -> return invalid(r.failure.toString())
    }
    val rpM = aM * (1.0 - eccentricity)
    val raM = aM * (1.0 + eccentricity)
    val vp = (OrbitalMechanicsEngine.visVivaSpeed(rpM, aM, mu) as OrbitResult.Ok).value / 1000.0
    val va = (OrbitalMechanicsEngine.visVivaSpeed(raM, aM, mu) as OrbitResult.Ok).value / 1000.0

    val nPts = 72
    val keplerPts = (0..nPts).map { i ->
      val nu = 2.0 * PI * i / nPts
      val r = (OrbitalMechanicsEngine.conicRadius(pM, eccentricity, nu) as OrbitResult.Ok).value / OrbitalConstants.AU_M
      (r * cos(nu)) to (r * sin(nu))
    }

    var perturbedPts = keplerPts
    var maxOffset = 0.0
    if (includeJupiterPerturb && abs(semiMajorAu - 5.2044) > 0.35) {
      val vP = vp * 1000.0
      val sun = CelestialBody("Sun", 1.98847e30, Vec3.ZERO, Vec3.ZERO)
      val planet = CelestialBody("Planet", 5.9722e24, Vec3(rpM, 0.0, 0.0), Vec3(0.0, vP, 0.0))
      val rJ = 5.2044 * OrbitalConstants.AU_M
      val vJ = sqrt(mu / rJ)
      val jup = CelestialBody("Jupiter", 1.8982e27, Vec3(0.0, rJ, 0.0), Vec3(-vJ, 0.0, 0.0))
      val sim = CelestialMechanicsEngine.propagateNBody(
        initialBodies = listOf(sun, planet, jup),
        tStartS = 0.0,
        tEndS = periodS,
        method = NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4,
        forceModel = NewtonianNBodyForceModel,
        symplecticSteps = 220,
        maxRecordedSnapshots = 80,
      )
      if (sim is OrbitResult.Ok && sim.value.snapshots.isNotEmpty()) {
        perturbedPts = sim.value.snapshots.map { snap ->
          val rel = snap.bodies[1].positionM - snap.bodies[0].positionM
          (rel.x / OrbitalConstants.AU_M) to (rel.y / OrbitalConstants.AU_M)
        }
        for (i in perturbedPts.indices) {
          val k = keplerPts[min(i * keplerPts.lastIndex / max(1, perturbedPts.lastIndex), keplerPts.lastIndex)]
          val d = hypot(perturbedPts[i].first - k.first, perturbedPts[i].second - k.second)
          if (d > maxOffset) maxOffset = d
        }
      }
    }

    val idx = (phaseFraction.coerceIn(0.0, 1.0) * keplerPts.lastIndex).toInt().coerceIn(0, keplerPts.lastIndex)
    return MechanicsResult.Ok(
      PlanetaryMotionEval(
        preset = preset,
        semiMajorAu = semiMajorAu,
        eccentricity = eccentricity,
        perihelionAu = rpM / OrbitalConstants.AU_M,
        aphelionAu = raM / OrbitalConstants.AU_M,
        periodYears = periodS / OrbitalConstants.JULIAN_YEAR_S,
        perihelionSpeedKmS = vp,
        aphelionSpeedKmS = va,
        includeJupiterPerturb = includeJupiterPerturb,
        maxPerturbOffsetAu = maxOffset,
        keplerPointsAu = keplerPts,
        perturbedPointsAu = perturbedPts,
        currentPlanetAu = keplerPts[idx],
        scopeNote = "Ideal 2-body Keplerian ellipse via EF-7 compared against a simplified Sun-planet-Jupiter Yoshida-4 N-body propagation; omits other planets and relativistic precession.",
      ),
    )
  }

  // ---- G65: Moon and natural satellite motion ----
  fun evaluateMoonMotion(
    preset: MoonSystemPreset = MoonSystemPreset.EARTH_MOON,
    eccentricity: Double = preset.eccentricity,
    inclinationDeg: Double = preset.inclinationDeg,
    phaseFraction: Double = 0.25,
  ): MechanicsResult<MoonMotionEval> {
    if (!eccentricity.isFinite() || eccentricity !in 0.0..<0.85) {
      return invalid("eccentricity must be in [0.0, 0.85)")
    }
    if (!inclinationDeg.isFinite() || inclinationDeg !in 0.0..180.0) {
      return invalid("inclinationDeg must be in [0, 180]")
    }
    val mu = OrbitalConstants.G * (preset.primaryMassKg + preset.moonMassKg)
    val aM = preset.semiMajorKm * 1000.0
    val pM = aM * (1.0 - eccentricity * eccentricity)
    val periodS = (OrbitalMechanicsEngine.orbitalPeriod(aM, mu) as OrbitResult.Ok).value
    val vp = (OrbitalMechanicsEngine.visVivaSpeed(aM * (1.0 - eccentricity), aM, mu) as OrbitResult.Ok).value / 1000.0
    val va = (OrbitalMechanicsEngine.visVivaSpeed(aM * (1.0 + eccentricity), aM, mu) as OrbitResult.Ok).value / 1000.0

    val bRes = CelestialMechanicsEngine.computeBarycenter(
      listOf(
        CelestialBody(preset.primaryName, preset.primaryMassKg, Vec3.ZERO, Vec3.ZERO, preset.primaryRadiusM),
        CelestialBody(preset.moonName, preset.moonMassKg, Vec3(aM, 0.0, 0.0), Vec3.ZERO, preset.moonRadiusM),
      ),
    )
    val bDistKm = if (bRes is OrbitResult.Ok) bRes.value.positionM.magnitude() / 1000.0 else 0.0
    val inside = bDistKm < preset.primaryRadiusM / 1000.0
    val massFracPrimary = preset.moonMassKg / (preset.primaryMassKg + preset.moonMassKg)
    val massFracMoon = preset.primaryMassKg / (preset.primaryMassKg + preset.moonMassKg)

    val nPts = 72
    val moonPts = (0..nPts).map { i ->
      val nu = 2.0 * PI * i / nPts
      val rKm = (OrbitalMechanicsEngine.conicRadius(pM, eccentricity, nu) as OrbitResult.Ok).value / 1000.0
      (rKm * massFracMoon * cos(nu)) to (rKm * massFracMoon * sin(nu))
    }
    val primaryPts = (0..nPts).map { i ->
      val nu = 2.0 * PI * i / nPts
      val rKm = (OrbitalMechanicsEngine.conicRadius(pM, eccentricity, nu) as OrbitResult.Ok).value / 1000.0
      (-rKm * massFracPrimary * cos(nu)) to (-rKm * massFracPrimary * sin(nu))
    }
    val idx = (phaseFraction.coerceIn(0.0, 1.0) * moonPts.lastIndex).toInt().coerceIn(0, moonPts.lastIndex)

    return MechanicsResult.Ok(
      MoonMotionEval(
        preset = preset,
        semiMajorKm = preset.semiMajorKm,
        eccentricity = eccentricity,
        inclinationDeg = inclinationDeg,
        periodDays = periodS / OrbitalConstants.DAY_S,
        periapsisSpeedKmS = vp,
        apoapsisSpeedKmS = va,
        barycenterFromPrimaryKm = bDistKm,
        barycenterInsidePrimary = inside,
        orbitPointsKm = moonPts,
        primaryWobblePointsKm = primaryPts,
        currentMoonKm = moonPts[idx],
        currentPrimaryKm = primaryPts[idx],
        scopeNote = "Mutual two-body barycentric motion via EF-7 computeBarycenter & conicRadius. Solar perturbations and tidal nodal regression are omitted; primary wobble may be visually magnified when internal.",
      ),
    )
  }

  // ---- G66: Lunar and solar eclipses ----
  fun evaluateEclipse(
    phaseAngleDeg: Double = 0.0,
    nodalInclinationDeg: Double = 0.0,
    earthMoonDistanceScale: Double = 1.0,
  ): MechanicsResult<EclipseEval> {
    if (!phaseAngleDeg.isFinite() || !nodalInclinationDeg.isFinite() || nodalInclinationDeg !in 0.0..6.0) {
      return invalid("nodalInclinationDeg must be in [0, 6]")
    }
    if (!earthMoonDistanceScale.isFinite() || earthMoonDistanceScale !in 0.90..1.10) {
      return invalid("earthMoonDistanceScale must be in [0.90, 1.10]")
    }
    val normPhase = ((phaseAngleDeg % 360.0) + 360.0) % 360.0
    val dEm = MEAN_EARTH_MOON_M * earthMoonDistanceScale
    val dSe = OrbitalConstants.AU_M
    val incRad = Math.toRadians(nodalInclinationDeg)

    val angularSunDeg = Math.toDegrees(2.0 * acos(min(1.0, sqrt(max(0.0, 1.0 - (R_SUN_M / dSe).pow(2))))))
    val angularMoonDeg = Math.toDegrees(2.0 * acos(min(1.0, sqrt(max(0.0, 1.0 - (R_MOON_M / dEm).pow(2))))))

    val nearNew = normPhase <= 25.0 || normPhase >= 335.0
    val nearFull = abs(normPhase - 180.0) <= 25.0
    val isSolarSide = nearNew || (!nearFull && (normPhase < 90.0 || normPhase > 270.0))

    // Angular offset along syzygy axis
    val phaseDevRad = if (isSolarSide) {
      Math.toRadians(min(normPhase, 360.0 - normPhase))
    } else {
      Math.toRadians(abs(normPhase - 180.0))
    }
    val axisOffsetM = dEm * hypot(sin(phaseDevRad), cos(phaseDevRad) * sin(incRad))

    val (umbraKm, penumbraKm, classification) = if (isSolarSide) {
      // Moon casts shadow toward Earth
      val umbraAtEarth = R_MOON_M - (R_SUN_M - R_MOON_M) * (dEm / (dSe - dEm)) // negative means antumbra (annular)
      val penumbraAtEarth = R_MOON_M + (R_SUN_M + R_MOON_M) * (dEm / (dSe - dEm))
      val absUmbra = abs(umbraAtEarth)
      val cls = when {
        axisOffsetM < absUmbra + R_EARTH_M && umbraAtEarth > 0.0 ->
          if (axisOffsetM < R_EARTH_M - umbraAtEarth * 0.1) EclipseClassification.TOTAL_SOLAR else EclipseClassification.PARTIAL_SOLAR
        axisOffsetM < absUmbra + R_EARTH_M && umbraAtEarth <= 0.0 ->
          if (axisOffsetM < R_EARTH_M * 0.85) EclipseClassification.ANNULAR_SOLAR else EclipseClassification.PARTIAL_SOLAR
        axisOffsetM < penumbraAtEarth + R_EARTH_M -> EclipseClassification.PARTIAL_SOLAR
        else -> EclipseClassification.NONE
      }
      Triple(umbraAtEarth / 1000.0, penumbraAtEarth / 1000.0, cls)
    } else {
      // Earth casts shadow toward Moon
      val umbraAtMoon = R_EARTH_M - (R_SUN_M - R_EARTH_M) * (dEm / dSe)
      val penumbraAtMoon = R_EARTH_M + (R_SUN_M + R_EARTH_M) * (dEm / dSe)
      val cls = when {
        axisOffsetM + R_MOON_M <= umbraAtMoon -> EclipseClassification.TOTAL_LUNAR
        axisOffsetM < umbraAtMoon + R_MOON_M -> EclipseClassification.PARTIAL_LUNAR
        axisOffsetM < penumbraAtMoon + R_MOON_M -> EclipseClassification.PENUMBRAL_LUNAR
        else -> EclipseClassification.NONE
      }
      Triple(umbraAtMoon / 1000.0, penumbraAtMoon / 1000.0, cls)
    }

    return MechanicsResult.Ok(
      EclipseEval(
        phaseAngleDeg = normPhase,
        nodalInclinationDeg = nodalInclinationDeg,
        earthMoonDistanceScale = earthMoonDistanceScale,
        earthMoonDistanceKm = dEm / 1000.0,
        angularSunDeg = angularSunDeg,
        angularMoonDeg = angularMoonDeg,
        umbraRadiusAtTargetKm = umbraKm,
        penumbraRadiusAtTargetKm = penumbraKm,
        moonOffsetFromAxisKm = axisOffsetM / 1000.0,
        classification = classification,
        isSolarSide = isSolarSide,
        scopeNote = "Conical umbra/penumbra/antumbra shadow geometry using mean Sun–Earth (1 AU) and scaled Earth–Moon distances. Omits atmospheric refraction (blood-moon reddening) and parallax across Earth's surface.",
      ),
    )
  }

  // ---- G67: Tides and tidal locking ----
  fun evaluateTidalLocking(
    preset: MoonSystemPreset = MoonSystemPreset.EARTH_MOON,
    spinPeriodHours: Double = 24.0,
    bulgeLagDeg: Double = 2.9,
  ): MechanicsResult<TidalLockingEval> {
    if (!spinPeriodHours.isFinite() || spinPeriodHours <= 1.0 || spinPeriodHours > 2000.0) {
      return invalid("spinPeriodHours must be in (1.0, 2000.0]")
    }
    if (!bulgeLagDeg.isFinite() || bulgeLagDeg !in 0.0..40.0) {
      return invalid("bulgeLagDeg must be in [0, 40]")
    }
    val mu = OrbitalConstants.G * (preset.primaryMassKg + preset.moonMassKg)
    val aM = preset.semiMajorKm * 1000.0
    val periodS = (OrbitalMechanicsEngine.orbitalPeriod(aM, mu) as OrbitResult.Ok).value
    val periodH = periodS / 3600.0
    val tidalAccel = (CelestialMechanicsEngine.tidalAccelerationGradient(preset.moonMassKg, aM, preset.primaryRadiusM) as OrbitResult.Ok).value

    val ratio = periodH / spinPeriodHours
    val locked = abs(ratio - 1.0) < 0.06
    // Order-of-magnitude despin timescale scaling: τ ∝ a⁶ / (m_s² R_p³ Q_eff)
    val refTauMyr = 1500.0
    val dRatio = (aM / MEAN_EARTH_MOON_M).pow(6.0)
    val mRatio = (7.342e22 / preset.moonMassKg).pow(2.0)
    val rRatio = (6_371_000.0 / preset.primaryRadiusM).pow(3.0)
    val despinMyr = (refTauMyr * dRatio * mRatio * rRatio * (3.0 / max(0.25, bulgeLagDeg))).coerceIn(0.01, 1e8)

    val curve = (0..24).map { i ->
      val u = i / 24.0
      val valY = 1.0 + (ratio - 1.0) * exp(-3.2 * u)
      u to valY
    }

    return MechanicsResult.Ok(
      TidalLockingEval(
        preset = preset,
        tidalAccelMPerS2 = tidalAccel,
        orbitalPeriodHours = periodH,
        spinPeriodHours = spinPeriodHours,
        spinToOrbitRatio = ratio,
        bulgeLagDeg = bulgeLagDeg,
        isSynchronouslyLocked = locked,
        estimatedDespinMyr = despinMyr,
        spinDecayCurve = curve,
        scopeNote = "Tidal acceleration Δa = 2GMR/d³ via EF-7. Despin timescale is an illustrative constant-lag exponential estimate; real tidal dissipation (Q, ocean resonance, mantle rheology) is strongly time-dependent.",
      ),
    )
  }

  // ---- G68: Comets and asteroids ----
  fun evaluateSmallBody(
    preset: SmallBodyPreset = SmallBodyPreset.HALLEY,
    semiMajorAu: Double = preset.semiMajorAu,
    eccentricity: Double = preset.eccentricity,
    inclinationDeg: Double = preset.inclinationDeg,
    phaseFraction: Double = 0.08,
  ): MechanicsResult<SmallBodyEval> {
    if (!semiMajorAu.isFinite() || semiMajorAu < 0.3 || semiMajorAu > 250.0) {
      return invalid("semiMajorAu must be in [0.3, 250.0]")
    }
    if (!eccentricity.isFinite() || eccentricity !in 0.0..<0.996) {
      return invalid("eccentricity must be in [0.0, 0.996)")
    }
    val mu = OrbitalConstants.GM_SUN
    val aM = semiMajorAu * OrbitalConstants.AU_M
    val pM = aM * (1.0 - eccentricity * eccentricity)
    val rpAu = semiMajorAu * (1.0 - eccentricity)
    val raAu = semiMajorAu * (1.0 + eccentricity)
    val periodY = (OrbitalMechanicsEngine.orbitalPeriod(aM, mu) as OrbitResult.Ok).value / OrbitalConstants.JULIAN_YEAR_S
    val vp = (OrbitalMechanicsEngine.visVivaSpeed(rpAu * OrbitalConstants.AU_M, aM, mu) as OrbitResult.Ok).value / 1000.0
    val va = (OrbitalMechanicsEngine.visVivaSpeed(raAu * OrbitalConstants.AU_M, aM, mu) as OrbitResult.Ok).value / 1000.0

    val nPts = 96
    val pts = (0..nPts).map { i ->
      val nu = 2.0 * PI * i / nPts
      val r = (OrbitalMechanicsEngine.conicRadius(pM, eccentricity, nu) as OrbitResult.Ok).value / OrbitalConstants.AU_M
      (r * cos(nu)) to (r * sin(nu))
    }
    val idx = (phaseFraction.coerceIn(0.0, 1.0) * pts.lastIndex).toInt().coerceIn(0, pts.lastIndex)

    return MechanicsResult.Ok(
      SmallBodyEval(
        preset = preset,
        semiMajorAu = semiMajorAu,
        eccentricity = eccentricity,
        inclinationDeg = inclinationDeg,
        perihelionAu = rpAu,
        aphelionAu = raAu,
        periodYears = periodY,
        perihelionSpeedKmS = vp,
        aphelionSpeedKmS = va,
        crossesFrostLine = rpAu < 3.0 && raAu > 3.0,
        orbitPointsAu = pts,
        currentBodyAu = pts[idx],
        earthOrbitRadiusAu = 1.0,
        scopeNote = "Heliocentric Keplerian orbit via EF-7. Orbit eccentricity alone does not prove comet vs asteroid nature—volatile sublimation (coma/tail) depends on ice composition near r ≲ 3 AU.",
      ),
    )
  }

  // ---- G69: Meteor trajectories ----
  fun evaluateMeteorTrajectory(
    entrySpeedKmS: Double = 18.0,
    entryAngleDeg: Double = 28.0,
    initialMassKg: Double = 10.0,
  ): MechanicsResult<MeteorTrajectoryEval> {
    if (!entrySpeedKmS.isFinite() || entrySpeedKmS !in 11.0..72.0) {
      return invalid("entrySpeedKmS must be in [11, 72] km/s")
    }
    if (!entryAngleDeg.isFinite() || entryAngleDeg !in 5.0..88.0) {
      return invalid("entryAngleDeg must be in [5, 88] deg")
    }
    if (!initialMassKg.isFinite() || initialMassKg !in 0.01..10_000.0) {
      return invalid("initialMassKg must be in [0.01, 10000] kg")
    }
    // Bounded point-mass atmospheric entry (RK4) with simple ablation
    val rhoS = 3000.0 // stony meteoroid density kg/m³
    val cd = 1.2
    val ch = 0.08 // heat transfer fraction
    val qAbl = 8.0e6 // latent heat of ablation J/kg
    val scaleH = 7_500.0
    val rho0 = 1.225

    var h = 110_000.0
    var downrange = 0.0
    var v = entrySpeedKmS * 1000.0
    var gamma = -Math.toRadians(entryAngleDeg) // downward negative
    var m = initialMassKg
    var peakG = 0.0
    var peakHeatMw = 0.0

    val traj = mutableListOf<Pair<Double, Double>>()
    val decelCurve = mutableListOf<Pair<Double, Double>>()
    val dt = 0.05
    var t = 0.0
    var step = 0
    while (h > 0.0 && m > 1e-4 * initialMassKg && v > 150.0 && t < 80.0) {
      val rho = rho0 * exp(-h / scaleH)
      val vol = m / rhoS
      val area = 1.21 * vol.pow(2.0 / 3.0) // spherical cross-section factor
      val drag = 0.5 * rho * v * v * cd * area
      val aDrag = drag / m
      val gLocal = G0 * (R_EARTH_M / (R_EARTH_M + h)).pow(2.0)
      val gLoad = aDrag / G0
      val qFlux = 0.5 * ch * rho * v * v * v / 1e6 // MW/m²
      if (gLoad > peakG) peakG = gLoad
      if (qFlux > peakHeatMw) peakHeatMw = qFlux

      if (step % 4 == 0) {
        traj.add((downrange / 1000.0) to (h / 1000.0))
        decelCurve.add(gLoad to (h / 1000.0))
      }

      // Simple RK2 midpoint for coupled (v, gamma, h, x, m)
      val dv = -aDrag - gLocal * sin(gamma)
      val dGamma = -(gLocal / max(1.0, v) - v / (R_EARTH_M + h)) * cos(gamma)
      val dm = -(0.5 * ch * rho * area * v * v * v) / qAbl

      val vMid = max(50.0, v + 0.5 * dt * dv)
      val gMid = gamma + 0.5 * dt * dGamma
      val hMid = h + 0.5 * dt * v * sin(gamma)
      val rhoMid = rho0 * exp(-max(0.0, hMid) / scaleH)
      val mMid = max(1e-5 * initialMassKg, m + 0.5 * dt * dm)
      val areaMid = 1.21 * (mMid / rhoS).pow(2.0 / 3.0)
      val aDragMid = 0.5 * rhoMid * vMid * vMid * cd * areaMid / mMid
      val gLocMid = G0 * (R_EARTH_M / (R_EARTH_M + max(0.0, hMid))).pow(2.0)

      v = max(0.0, v + dt * (-aDragMid - gLocMid * sin(gMid)))
      gamma += dt * (-(gLocMid / max(1.0, vMid) - vMid / (R_EARTH_M + max(0.0, hMid))) * cos(gMid))
      h += dt * vMid * sin(gMid)
      downrange += dt * vMid * cos(gMid)
      m = max(0.0, m - dt * (0.5 * ch * rhoMid * areaMid * vMid * vMid * vMid) / qAbl)
      t += dt
      step++
    }
    if (traj.isEmpty()) traj.add(0.0 to (h / 1000.0))
    val remFrac = (m / initialMassKg).coerceIn(0.0, 1.0)
    val outcome = when {
      h <= 500.0 && remFrac > 0.01 -> "Meteorite (Survivor)"
      peakG > 80.0 && remFrac < 0.05 -> "Airburst / Ablated"
      else -> "Meteor (High Ablation)"
    }

    return MechanicsResult.Ok(
      MeteorTrajectoryEval(
        entrySpeedKmS = entrySpeedKmS,
        entryAngleDeg = entryAngleDeg,
        initialMassKg = initialMassKg,
        peakDecelG = peakG,
        peakHeatFluxMwM2 = peakHeatMw,
        finalAltitudeKm = max(0.0, h / 1000.0),
        remainingMassFraction = remFrac,
        outcomeLabel = outcome,
        trajectoryKm = traj,
        decelCurveG = decelCurve,
        scopeNote = "Bounded point-mass exponential-atmosphere entry with simple ablation (RK2). Distinguishes meteoroid (space), meteor (luminous entry), and meteorite (ground survivor); not a CFD shock-radiation model.",
      ),
    )
  }

  // ---- G70: Spacecraft trajectories ----
  fun evaluateSpacecraftTrajectory(
    perturbChoice: SpacecraftPerturbChoice = SpacecraftPerturbChoice.J2_OBLATENESS,
    altitudeKm: Double = 450.0,
    eccentricity: Double = 0.08,
    inclinationDeg: Double = 51.6,
    phaseFraction: Double = 0.25,
  ): MechanicsResult<SpacecraftTrajectoryEval> {
    if (!altitudeKm.isFinite() || altitudeKm !in 180.0..36_000.0) {
      return invalid("altitudeKm must be in [180, 36000]")
    }
    if (!eccentricity.isFinite() || eccentricity !in 0.0..<0.75) {
      return invalid("eccentricity must be in [0.0, 0.75)")
    }
    if (!inclinationDeg.isFinite() || inclinationDeg !in 0.0..180.0) {
      return invalid("inclinationDeg must be in [0, 180]")
    }
    val mu = OrbitalConstants.GM_EARTH
    val rpM = R_EARTH_M + altitudeKm * 1000.0
    val aM = rpM / (1.0 - eccentricity)
    val periodS = (OrbitalMechanicsEngine.orbitalPeriod(aM, mu) as OrbitResult.Ok).value
    val incRad = Math.toRadians(inclinationDeg)

    val j2Rates = CelestialMechanicsEngine.j2SecularRates(aM, eccentricity, incRad)
    val raanDegDay = if (perturbChoice != SpacecraftPerturbChoice.KEPLERIAN && j2Rates is OrbitResult.Ok) {
      Math.toDegrees(j2Rates.value.raanDotRadPerS) * OrbitalConstants.DAY_S
    } else 0.0

    val raiseRes = OrbitalMechanicsEngine.hohmannTransfer(rpM, rpM + 100_000.0, mu)
    val dvRaise = if (raiseRes is OrbitResult.Ok) raiseRes.value.totalDeltaVMPerS else 0.0

    val pM = aM * (1.0 - eccentricity * eccentricity)
    val dragDecayFactor = if (perturbChoice == SpacecraftPerturbChoice.J2_AND_DRAG) {
      val rho = 1.2e-12 * exp(-(altitudeKm - 400.0) / 60.0)
      (rho / 1.2e-12).coerceIn(0.0, 4.0) * 0.045
    } else 0.0
    val finalDropKm = if (perturbChoice == SpacecraftPerturbChoice.J2_AND_DRAG) {
      dragDecayFactor * aM * 0.01 / 1000.0
    } else 0.0

    // Sample 1.5 orbits showing optional J2 nodal rotation & drag spiral
    val nPts = 90
    val dOmegaPerOrbit = Math.toRadians(raanDegDay * (periodS / OrbitalConstants.DAY_S)) * 18.0 // mild visual emphasis note
    val pts = (0..nPts).map { i ->
      val u = i.toDouble() / nPts
      val nu = 3.0 * PI * u
      val decay = 1.0 - dragDecayFactor * u
      val rKm = ((OrbitalMechanicsEngine.conicRadius(pM, eccentricity, nu) as OrbitResult.Ok).value * decay) / 1000.0
      val rot = if (perturbChoice != SpacecraftPerturbChoice.KEPLERIAN) dOmegaPerOrbit * (nu / (2.0 * PI)) else 0.0
      (rKm * cos(nu + rot)) to (rKm * sin(nu + rot))
    }
    val idx = (phaseFraction.coerceIn(0.0, 1.0) * pts.lastIndex).toInt().coerceIn(0, pts.lastIndex)

    return MechanicsResult.Ok(
      SpacecraftTrajectoryEval(
        perturbChoice = perturbChoice,
        altitudeKm = altitudeKm,
        eccentricity = eccentricity,
        inclinationDeg = inclinationDeg,
        periodMin = periodS / 60.0,
        deltaVToRaise100KmMPerS = dvRaise,
        finalAltitudeDropKm = finalDropKm,
        raanDriftDegPerDay = raanDegDay,
        orbitPointsKm = pts,
        referenceCircleKm = R_EARTH_M / 1000.0,
        currentPosKm = pts[idx],
        scopeNote = "Central gravity via EF-7 with secular J₂ rate (exact) and optional illustrative residual drag spiral. Displayed J₂ precession is visually scaled so drift is legible within 1.5 orbits.",
      ),
    )
  }

  // ---- G71: Rocket propulsion fundamentals ----
  fun evaluateRocketPropulsion(
    dryMassKg: Double = 2_000.0,
    propellantMassKg: Double = 8_000.0,
    ispS: Double = 320.0,
    massFlowKgS: Double = 80.0,
    pressureThrustTermN: Double = 0.0,
  ): MechanicsResult<RocketPropulsionEval> {
    if (!dryMassKg.isFinite() || dryMassKg <= 0.0) return invalid("dryMassKg must be > 0")
    if (!propellantMassKg.isFinite() || propellantMassKg <= 0.0) return invalid("propellantMassKg must be > 0")
    if (!ispS.isFinite() || ispS !in 50.0..5000.0) return invalid("ispS must be in [50, 5000] s")
    if (!massFlowKgS.isFinite() || massFlowKgS <= 0.0) return invalid("massFlowKgS must be > 0")
    if (!pressureThrustTermN.isFinite()) return invalid("pressureThrustTermN must be finite")

    val m0 = dryMassKg + propellantMassKg
    val ve = ispS * G0
    val thrust = massFlowKgS * ve + pressureThrustTermN
    if (thrust <= 0.0) return invalid("Resulting thrust must be > 0")
    val burnTime = propellantMassKg / massFlowKgS
    val totalImpulse = thrust * burnTime
    val idealDv = ve * ln(m0 / dryMassKg)

    // Educational ascent loss estimates (vertical gravity + atmospheric drag order-of-magnitude)
    val twr0 = thrust / (m0 * G0)
    val gravLoss = if (twr0 > 1.0) (G0 * burnTime * 0.45).coerceAtMost(idealDv * 0.6) else idealDv
    val dragLoss = (180.0 * (massFlowKgS / 80.0).coerceIn(0.4, 2.5)).coerceAtMost(idealDv * 0.15)
    val netDv = max(0.0, idealDv - gravLoss - dragLoss)

    val massCurve = (0..24).map { i ->
      val u = i / 24.0
      val mCur = m0 - propellantMassKg * u
      u to (mCur / m0)
    }
    val dvCurve = (0..24).map { i ->
      val u = i / 24.0
      val mCur = m0 - propellantMassKg * u
      u to (ve * ln(m0 / mCur))
    }

    return MechanicsResult.Ok(
      RocketPropulsionEval(
        dryMassKg = dryMassKg,
        propellantMassKg = propellantMassKg,
        ispS = ispS,
        massFlowKgS = massFlowKgS,
        pressureThrustTermN = pressureThrustTermN,
        exhaustVelocityMPerS = ve,
        thrustN = thrust,
        burnTimeS = burnTime,
        totalImpulseNs = totalImpulse,
        idealDeltaVMPerS = idealDv,
        gravityLossEstMPerS = gravLoss,
        dragLossEstMPerS = dragLoss,
        netDeltaVMPerS = netDv,
        massCurve = massCurve,
        deltaVCurve = dvCurve,
        scopeNote = "Ideal Tsiolkovsky equation Δv = v_e ln(m₀/m_f) assumes constant v_e, zero external forces, and instant burn. Gravity and drag losses are shown separately as illustrative ascent estimates.",
      ),
    )
  }

  // ---- G72: Multi-stage rockets ----
  fun evaluateMultiStageRocket(
    payloadMassKg: Double = 1_000.0,
    stage1DryKg: Double = 6_000.0,
    stage1PropKg: Double = 54_000.0,
    stage1IspS: Double = 285.0,
    stage2DryKg: Double = 2_000.0,
    stage2PropKg: Double = 16_000.0,
    stage2IspS: Double = 340.0,
    stageCount: Int = 2,
    stage3DryKg: Double = 800.0,
    stage3PropKg: Double = 4_200.0,
    stage3IspS: Double = 450.0,
  ): MechanicsResult<MultiStageRocketEval> {
    if (stageCount !in 1..3) return invalid("stageCount must be in 1..3")
    if (!payloadMassKg.isFinite() || payloadMassKg <= 0.0) return invalid("payloadMassKg must be > 0")
    val stageDefs = buildList {
      add(Triple(stage1DryKg, stage1PropKg, stage1IspS))
      if (stageCount >= 2) add(Triple(stage2DryKg, stage2PropKg, stage2IspS))
      if (stageCount >= 3) add(Triple(stage3DryKg, stage3PropKg, stage3IspS))
    }
    for ((idx, d) in stageDefs.withIndex()) {
      if (!d.first.isFinite() || d.first <= 0.0 || !d.second.isFinite() || d.second <= 0.0 || !d.third.isFinite() || d.third !in 50.0..5000.0) {
        return invalid("Stage ${idx + 1} requires positive dry/propellant masses and Isp in [50, 5000] s")
      }
    }

    val totalDry = stageDefs.sumOf { it.first }
    val totalProp = stageDefs.sumOf { it.second }
    val totalInitial = payloadMassKg + totalDry + totalProp

    val summaries = mutableListOf<RocketStageSummary>()
    var upperMass = payloadMassKg + totalDry + totalProp
    var totalDv = 0.0
    for ((idx, def) in stageDefs.withIndex()) {
      val (dry, prop, isp) = def
      val mInit = upperMass
      val mFinal = mInit - prop
      if (mFinal <= payloadMassKg) return invalid("Impossible mass budget at stage ${idx + 1}")
      val mr = mInit / mFinal
      val dv = isp * G0 * ln(mr)
      totalDv += dv
      summaries.add(RocketStageSummary(idx + 1, mInit, mFinal, mr, dv))
      upperMass = mFinal - dry // jettison spent stage dry mass
    }

    // Compare against equivalent SSTO with same total dry/prop and mass-weighted Isp
    val avgIsp = stageDefs.sumOf { it.second * it.third } / totalProp
    val sstoDv = avgIsp * G0 * ln(totalInitial / (payloadMassKg + totalDry))

    return MechanicsResult.Ok(
      MultiStageRocketEval(
        stageCount = stageCount,
        payloadMassKg = payloadMassKg,
        totalInitialMassKg = totalInitial,
        payloadFraction = payloadMassKg / totalInitial,
        totalDeltaVMPerS = totalDv,
        equivalentSstoDeltaVMPerS = sstoDv,
        stagingAdvantageMPerS = totalDv - sstoDv,
        stages = summaries,
        scopeNote = "Sequential ideal Tsiolkovsky staging with instantaneous dry-mass jettison between burns. Compares against an SSTO carrying the same total dry mass and propellant-weighted Isp.",
      ),
    )
  }

  // ---- G73: Interplanetary trajectories ----
  fun evaluateInterplanetary(
    preset: InterplanetaryMissionPreset = InterplanetaryMissionPreset.EARTH_MARS,
    phaseFraction: Double = 0.5,
  ): MechanicsResult<InterplanetaryEval> {
    val muSun = OrbitalConstants.GM_SUN
    val r1 = preset.originAu * OrbitalConstants.AU_M
    val r2 = preset.targetAu * OrbitalConstants.AU_M
    val hoh = when (val r = OrbitalMechanicsEngine.hohmannTransfer(r1, r2, muSun)) {
      is OrbitResult.Ok -> r.value
      is OrbitResult.Err -> return invalid(r.failure.toString())
    }
    val synS = when (val r = OrbitalMechanicsEngine.synodicPeriod(preset.originPeriodDays * OrbitalConstants.DAY_S, preset.targetPeriodDays * OrbitalConstants.DAY_S)) {
      is OrbitResult.Ok -> r.value
      is OrbitResult.Err -> return invalid(r.failure.toString())
    }

    val vInfDep = abs(hoh.deltaV1MPerS)
    val vInfArr = abs(hoh.deltaV2MPerS)
    val rpDep = preset.departureParkRadiusKm * 1000.0
    val rpArr = preset.arrivalParkRadiusKm * 1000.0
    val vParkDep = sqrt(preset.departureBodyGM / rpDep)
    val vHypDep = sqrt(vInfDep * vInfDep + 2.0 * preset.departureBodyGM / rpDep)
    val hypDep = (OrbitalMechanicsEngine.hyperbolicExcessAndC3(rpDep, vHypDep, preset.departureBodyGM) as OrbitResult.Ok).value
    val dvDepBurn = vHypDep - vParkDep

    val vParkArr = sqrt(preset.arrivalBodyGM / rpArr)
    val vHypArr = sqrt(vInfArr * vInfArr + 2.0 * preset.arrivalBodyGM / rpArr)
    val dvArrBurn = vHypArr - vParkArr

    val aT = hoh.transferSemiMajorAxisM / OrbitalConstants.AU_M
    val eT = hoh.transferEccentricity
    val pT = aT * (1.0 - eT * eT)
    val isOutward = preset.targetAu > preset.originAu
    val pts = (0..48).map { i ->
      val u = i / 48.0
      val nu = if (isOutward) PI * u else PI + PI * u
      val r = pT / (1.0 + eT * cos(nu))
      (r * cos(nu)) to (r * sin(nu))
    }
    val idx = (phaseFraction.coerceIn(0.0, 1.0) * pts.lastIndex).toInt().coerceIn(0, pts.lastIndex)

    return MechanicsResult.Ok(
      InterplanetaryEval(
        preset = preset,
        transferTimeDays = hoh.transferTimeS / OrbitalConstants.DAY_S,
        synodicPeriodDays = synS / OrbitalConstants.DAY_S,
        requiredPhaseAngleDeg = Math.toDegrees(hoh.requiredPhaseAngleRad),
        departureVInfKmS = vInfDep / 1000.0,
        departureC3Km2S2 = hypDep.characteristicEnergyC3M2PerS2 / 1e6,
        departureBurnDeltaVKmS = dvDepBurn / 1000.0,
        arrivalVInfKmS = vInfArr / 1000.0,
        arrivalBurnDeltaVKmS = dvArrBurn / 1000.0,
        totalIdealDeltaVKmS = (dvDepBurn + dvArrBurn) / 1000.0,
        helioDeltaVKmS = hoh.totalDeltaVMPerS / 1000.0,
        originOrbitAu = preset.originAu,
        targetOrbitAu = preset.targetAu,
        transferPointsAu = pts,
        currentCraftAu = pts[idx],
        scopeNote = "Coplanar circular patched-conic Hohmann transfer reusing EF-7 hohmannTransfer, synodicPeriod, and hyperbolicExcessAndC3. Omits planetary eccentricity, inclination, gravity assists, and aerobraking.",
      ),
    )
  }

  // ---- G74: Re-entry dynamics ----
  fun evaluateReentry(
    preset: ReentryPreset = ReentryPreset.LEO_CAPSULE,
    flightPathAngleDeg: Double = preset.flightPathAngleDeg,
    ballisticCoeffKgM2: Double = preset.ballisticCoeffKgM2,
    entrySpeedKmS: Double = preset.entrySpeedKmS,
  ): MechanicsResult<ReentryEval> {
    if (!flightPathAngleDeg.isFinite() || flightPathAngleDeg !in -30.0..-0.5) {
      return invalid("flightPathAngleDeg must be in [-30.0, -0.5]")
    }
    if (!ballisticCoeffKgM2.isFinite() || ballisticCoeffKgM2 !in 50.0..2000.0) {
      return invalid("ballisticCoeffKgM2 must be in [50, 2000] kg/m²")
    }
    if (!entrySpeedKmS.isFinite() || entrySpeedKmS !in 3.0..12.5) {
      return invalid("entrySpeedKmS must be in [3.0, 12.5] km/s")
    }
    val scaleH = 7_500.0
    val rho0 = 1.225
    val kSg = 1.7415e-4 // Sutton–Graves Earth air constant W / (m² · (kg/m³)^0.5 · m^-0.5 · (m/s)³)

    var h = preset.entryAltKm * 1000.0
    var v = entrySpeedKmS * 1000.0
    var gamma = Math.toRadians(flightPathAngleDeg)
    var peakG = 0.0
    var peakHeatMw = 0.0
    val dt = 0.25
    var t = 0.0
    val altSpeed = mutableListOf<Pair<Double, Double>>()
    val altG = mutableListOf<Pair<Double, Double>>()
    var step = 0
    while (h > 0.0 && t < 1800.0) {
      val rho = rho0 * exp(-h / scaleH)
      val aDrag = 0.5 * rho * v * v / ballisticCoeffKgM2
      val gLoc = G0 * (R_EARTH_M / (R_EARTH_M + h)).pow(2.0)
      val gLoad = aDrag / G0
      val qFluxMw = kSg * sqrt(rho / preset.noseRadiusM) * v * v * v / 1e6
      if (gLoad > peakG) peakG = gLoad
      if (qFluxMw > peakHeatMw) peakHeatMw = qFluxMw
      if (step % 4 == 0) {
        altSpeed.add((v / 1000.0) to (h / 1000.0))
        altG.add(gLoad to (h / 1000.0))
      }

      val dv = -aDrag - gLoc * sin(gamma)
      val dGamma = -(gLoc / max(1.0, v) - v / (R_EARTH_M + h)) * cos(gamma)
      val vMid = max(10.0, v + 0.5 * dt * dv)
      val gMid = (gamma + 0.5 * dt * dGamma).coerceIn(-PI * 0.49, 0.2)
      val hMid = max(0.0, h + 0.5 * dt * v * sin(gamma))
      val rhoMid = rho0 * exp(-hMid / scaleH)
      val aDragMid = 0.5 * rhoMid * vMid * vMid / ballisticCoeffKgM2
      val gLocMid = G0 * (R_EARTH_M / (R_EARTH_M + hMid)).pow(2.0)

      v = max(10.0, v + dt * (-aDragMid - gLocMid * sin(gMid)))
      gamma = (gamma + dt * (-(gLocMid / max(1.0, vMid) - vMid / (R_EARTH_M + hMid)) * cos(gMid))).coerceIn(-PI * 0.49, 0.2)
      h += dt * vMid * sin(gMid)
      t += dt
      step++
    }
    if (altSpeed.isEmpty()) altSpeed.add(entrySpeedKmS to preset.entryAltKm)

    return MechanicsResult.Ok(
      ReentryEval(
        preset = preset,
        entryAltKm = preset.entryAltKm,
        entrySpeedKmS = entrySpeedKmS,
        flightPathAngleDeg = flightPathAngleDeg,
        ballisticCoeffKgM2 = ballisticCoeffKgM2,
        peakGLoad = peakG,
        peakHeatFluxMwM2 = peakHeatMw,
        touchdownSpeedMPerS = v,
        flightTimeS = t,
        altVsSpeedProfile = altSpeed,
        altVsGLoadProfile = altG,
        scopeNote = "Point-mass ballistic entry (zero lift) with exponential atmosphere and Sutton–Graves stagnation heat-flux indicator. Does not replace full 3D flight dynamics or thermal-protection-system (TPS) sizing.",
      ),
    )
  }

  // ---- G75: Space debris and collision modelling ----
  fun evaluateSpaceDebris(
    targetAltKm: Double = 550.0,
    debrisAltOffsetKm: Double = 1.2,
    relInclinationDeg: Double = 18.0,
    positionSigmaM: Double = 800.0,
    phaseFraction: Double = 0.5,
  ): MechanicsResult<SpaceDebrisEval> {
    if (!targetAltKm.isFinite() || targetAltKm !in 250.0..2000.0) {
      return invalid("targetAltKm must be in [250, 2000]")
    }
    if (!debrisAltOffsetKm.isFinite() || debrisAltOffsetKm !in -50.0..50.0) {
      return invalid("debrisAltOffsetKm must be in [-50, 50]")
    }
    if (!relInclinationDeg.isFinite() || relInclinationDeg !in 0.5..180.0) {
      return invalid("relInclinationDeg must be in [0.5, 180]")
    }
    if (!positionSigmaM.isFinite() || positionSigmaM !in 20.0..10_000.0) {
      return invalid("positionSigmaM must be in [20, 10000] m")
    }
    val mu = OrbitalConstants.GM_EARTH
    val rT = R_EARTH_M + targetAltKm * 1000.0
    val rD = max(R_EARTH_M + 160_000.0, rT + debrisAltOffsetKm * 1000.0)
    val vT = sqrt(mu / rT)
    val vD = sqrt(mu / rD)
    val incRad = Math.toRadians(relInclinationDeg)

    // Evaluate relative geometry at closest nodal crossing via EF-7
    val targetState = StateVector(Vec3(rT, 0.0, 0.0), Vec3(0.0, vT, 0.0))
    val debrisState = StateVector(Vec3(rD, 0.0, 0.0), Vec3(0.0, vD * cos(incRad), vD * sin(incRad)))
    val rel = (OrbitalMechanicsEngine.relativeOrbitGeometry(targetState, debrisState) as OrbitResult.Ok).value
    val missM = rel.rangeM
    val relSpeedKmS = rel.relativeVelocityInertialMPerS.magnitude() / 1000.0

    val hardBodyM = 12.0 // combined target + debris effective radius
    // Simplified isotropic 2D Gaussian collision probability Pc ≈ (R_c² / (2 σ²)) exp(-d² / (2 σ²))
    val exponent = -(missM * missM) / (2.0 * positionSigmaM * positionSigmaM)
    val pc = ((hardBodyM * hardBodyM) / (2.0 * positionSigmaM * positionSigmaM) * exp(exponent)).coerceIn(0.0, 1.0)
    val risk = when {
      pc >= 1e-4 -> "ACTION (RED)"
      pc >= 1e-6 -> "WATCH (AMBER)"
      else -> "NOMINAL (GREEN)"
    }

    val nPts = 64
    val tTrack = (0..nPts).map { i ->
      val th = 2.0 * PI * i / nPts
      ((rT / 1000.0) * cos(th)) to ((rT / 1000.0) * sin(th))
    }
    val dTrack = (0..nPts).map { i ->
      val th = 2.0 * PI * i / nPts
      ((rD / 1000.0) * cos(th)) to ((rD / 1000.0) * sin(th) * cos(incRad))
    }
    val idx = (phaseFraction.coerceIn(0.0, 1.0) * tTrack.lastIndex).toInt().coerceIn(0, tTrack.lastIndex)

    return MechanicsResult.Ok(
      SpaceDebrisEval(
        targetAltKm = targetAltKm,
        debrisAltOffsetKm = debrisAltOffsetKm,
        relInclinationDeg = relInclinationDeg,
        missDistanceM = missM,
        relativeSpeedKmS = relSpeedKmS,
        combinedRadiusM = hardBodyM,
        positionSigmaM = positionSigmaM,
        collisionProbability = pc,
        riskLabel = risk,
        targetTrackKm = tTrack,
        debrisTrackKm = dTrack,
        currentTargetKm = tTrack[idx],
        currentDebrisKm = dTrack[idx],
        scopeNote = "Conjunction geometry via EF-7 relativeOrbitGeometry and simplified isotropic 2D-Gaussian Pc estimate. A close conjunction is not a deterministic collision; real screening uses full 6×6 covariance matrices.",
      ),
    )
  }
}
