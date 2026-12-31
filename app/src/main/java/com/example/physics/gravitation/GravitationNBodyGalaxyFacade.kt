package com.example.physics.gravitation

import com.example.physics.astrophysics.AstroConstants
import com.example.physics.astrophysics.AstroResult
import com.example.physics.astrophysics.AstrophysicsEngine
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.SeededRng
import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsFailure
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.SolutionOrigin
import com.example.physics.nonlinear.NonlinearDynamicsEngine
import com.example.physics.nonlinear.NonlinearResult
import com.example.physics.orbits.CelestialBody
import com.example.physics.orbits.CelestialMechanicsEngine
import com.example.physics.orbits.ClassicalOrbitalElements
import com.example.physics.orbits.GravityConfig
import com.example.physics.orbits.NBodyPropagationMethod
import com.example.physics.orbits.NewtonianNBodyForceModel
import com.example.physics.orbits.OrbitResult
import com.example.physics.orbits.OrbitType
import com.example.physics.orbits.OrbitalConstants
import com.example.physics.orbits.OrbitalMechanicsEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// ---- DTOs & presets for G44–G50 and G63 ----

enum class ChaosSystemPreset(val label: String) {
  PYTHAGOREAN("Pythagorean 3-Body"),
  FIGURE_EIGHT("Figure-8 (Stable)"),
  HIERARCHICAL("Hierarchical Triple"),
}

data class ChaoticOrbitEval(
  val preset: ChaosSystemPreset,
  val perturbationEps: Double,
  val stepsUsed: Int,
  val trajA: List<List<Pair<Double, Double>>>,
  val trajB: List<List<Pair<Double, Double>>>,
  val log10DivergenceCurve: List<Pair<Double, Double>>, // (t, log10(|Δr|/ε))
  val effectiveLyapunov: Double,
  val finalSeparation: Double,
  val numericalDiffAt2xSteps: Double,
  val energyErrorA: Double,
  val energyError2x: Double,
  val lorenzRefLyapunov: Double?,
  val isChaoticRegime: Boolean,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

enum class PrecessionPreset(
  val label: String,
  val centralMassKg: Double,
  val semiMajorM: Double,
  val eccentricity: Double,
  val periodS: Double,
  val isEarthSatellite: Boolean,
) {
  MERCURY("Mercury", OrbitalConstants.GM_SUN / OrbitalConstants.G, 5.790905e10, 0.205630, 87.969 * OrbitalConstants.DAY_S, false),
  VENUS("Venus", OrbitalConstants.GM_SUN / OrbitalConstants.G, 1.08208e11, 0.006772, 224.701 * OrbitalConstants.DAY_S, false),
  EARTH("Earth", OrbitalConstants.GM_SUN / OrbitalConstants.G, OrbitalConstants.AU_M, 0.016709, OrbitalConstants.JULIAN_YEAR_S, false),
  S2_SGR_A("S2 (Sgr A*)", 4.154e6 * AstroConstants.SOLAR_MASS_KG, 1.54e14, 0.88466, 16.0518 * OrbitalConstants.JULIAN_YEAR_S, false),
  EARTH_LEO_J2("Earth LEO (J₂)", OrbitalConstants.GM_EARTH / OrbitalConstants.G, OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M + 600_000.0, 0.15, 5800.0, true),
}

data class OrbitPrecessionEval(
  val preset: PrecessionPreset,
  val grAdvanceArcsecPerOrbit: Double,
  val grAdvanceArcsecPerCentury: Double,
  val j2AdvanceDegPerDay: Double?,
  val j2RaanDegPerDay: Double?,
  val totalOrbitsShown: Int,
  val visualExaggeration: Double,
  val rosettePoints: List<Pair<Double, Double>>,
  val accumulatedShiftCurve: List<Pair<Double, Double>>, // (orbit, arcsec)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

enum class NBodyPreset(val label: String) {
  RING_FIVE("5-Body Ring"),
  TWO_BINARIES("Two Binaries"),
  BINARY_TROJANS("Binary + Trojans"),
  CHAIN_COLLAPSE("4-Body Encounter"),
}

enum class NBodyIntegratorChoice(val label: String, val method: NBodyPropagationMethod) {
  YOSHIDA_4("Yoshida-4", NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4),
  VELOCITY_VERLET("Verlet", NBodyPropagationMethod.SYMPLECTIC_VELOCITY_VERLET),
  ADAPTIVE_DOPRI5("DOPRI5", NBodyPropagationMethod.ADAPTIVE_DOPRI5),
}

data class NBodySimEval(
  val preset: NBodyPreset,
  val integrator: NBodyIntegratorChoice,
  val bodyLabels: List<String>,
  val bodyMasses: List<Double>,
  val trajectories: List<List<Pair<Double, Double>>>,
  val currentPositions: List<Pair<Double, Double>>,
  val maxRelEnergyError: Double,
  val maxMomentumError: Double,
  val maxAngularMomentumError: Double,
  val closeEncounterCount: Int,
  val isSymplectic: Boolean,
  val softening: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

enum class BarycenterPreset(val label: String) {
  EARTH_MOON("Earth–Moon"),
  SUN_JUPITER("Sun–Jupiter"),
  PLUTO_CHARON("Pluto–Charon"),
  TRIPLE_SYSTEM("Triple System"),
}

data class BarycenterEval(
  val preset: BarycenterPreset,
  val totalMassKg: Double,
  val barycenterM: Vec3,
  val geometricMidpointM: Vec3,
  val offsetFromMidpointM: Double,
  val primaryRadiusM: Double,
  val distanceFromPrimaryM: Double,
  val insidePrimary: Boolean,
  val bodyLabels: List<String>,
  val bodyMassesKg: List<Double>,
  val bodyPositionsM: List<Pair<Double, Double>>,
  val bodyOrbitRadiiM: List<Double>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class BinaryStarEval(
  val m1Solar: Double,
  val m2Solar: Double,
  val reducedMassSolar: Double,
  val eccentricity: Double,
  val semiMajorAu: Double,
  val periodYears: Double,
  val star1OrbitAu: List<Pair<Double, Double>>,
  val star2OrbitAu: List<Pair<Double, Double>>,
  val relativeOrbitAu: List<Pair<Double, Double>>,
  val star1NowAu: Pair<Double, Double>,
  val star2NowAu: Pair<Double, Double>,
  val star1SpeedKmS: Double,
  val star2SpeedKmS: Double,
  val barycenterOffsetAu: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class StarClusterEval(
  val starCount: Int,
  val initialVirialRatio: Double,
  val finalVirialRatio: Double,
  val totalEnergy: Double,
  val crossingTime: Double,
  val boundCount: Int,
  val escapedCount: Int,
  val halfMassRadius: Double,
  val maxRelEnergyError: Double,
  val starTrajectories: List<List<Pair<Double, Double>>>,
  val currentPositions: List<Pair<Double, Double>>,
  val boundFlags: List<Boolean>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

enum class HaloProfileKind(val label: String) {
  PSEUDO_ISOTHERMAL("Pseudo-Isothermal"),
  NFW("NFW Profile"),
}

data class GalacticRotationEval(
  val haloKind: HaloProfileKind,
  val baryonicMassSolar: Double,
  val diskScaleKpc: Double,
  val haloScaleKpc: Double,
  val vInfKmS: Double,
  val queryRadiusKpc: Double,
  val queryVBaryonKmS: Double,
  val queryVHaloKmS: Double,
  val queryVTotalKmS: Double,
  val queryEnclosedBaryonSolar: Double,
  val queryEnclosedHaloSolar: Double,
  val darkMatterFraction: Double,
  val curveKpc: List<Double>,
  val vBaryonCurveKmS: List<Double>,
  val vHaloCurveKmS: List<Double>,
  val vTotalCurveKmS: List<Double>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

enum class SolarSystemPreset(val label: String, val durationYears: Double) {
  INNER_SYSTEM("Inner Planets", 2.0),
  OUTER_GIANTS("Outer Giants", 60.0),
  SUN_EARTH_JUPITER("Sun–Earth–Jupiter", 12.0),
}

data class SolarSystemEval(
  val preset: SolarSystemPreset,
  val integrator: NBodyIntegratorChoice,
  val bodyLabels: List<String>,
  val bodyPeriodsYears: List<Double>,
  val bodyCurrentSpeedsKmS: List<Double>,
  val trajectoriesAu: List<List<Pair<Double, Double>>>,
  val currentPositionsAu: List<Pair<Double, Double>>,
  val barycenterTrailAu: List<Pair<Double, Double>>,
  val maxSunBarycenterOffsetAu: Double,
  val maxRelEnergyError: Double,
  val maxMomentumError: Double,
  val maxAngularMomentumError: Double,
  val durationYears: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

/**
 * Pure Kotlin/JVM stateless facade for **`G44–G50`** and **`G63`** (chaos, precession,
 * N-body simulation, barycentres, binary stars, star clusters, galactic rotation, and solar system).
 * Strictly reuses EF-7 [CelestialMechanicsEngine], [OrbitalMechanicsEngine], EF-19
 * [NonlinearDynamicsEngine], EF-20 [AstrophysicsEngine], and EF-2 [SeededRng].
 */
object GravitationNBodyGalaxyFacade {

  private const val ARCSEC_PER_RAD = 206_264.806_247_096_36

  // ---- G44: Chaotic orbital dynamics ----
  fun evaluateChaoticOrbits(
    preset: ChaosSystemPreset = ChaosSystemPreset.PYTHAGOREAN,
    log10Perturbation: Double = -4.0,
    steps: Int = 500,
    durationScale: Double = 1.0,
    includeLorenzRef: Boolean = true,
  ): MechanicsResult<ChaoticOrbitEval> {
    if (!log10Perturbation.isFinite() || log10Perturbation !in -7.0..-2.0 ||
      !durationScale.isFinite() || durationScale !in 0.3..1.6
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Perturbation log10 in [-7, -2] and duration in [0.3, 1.6] required"))
    }
    val nSteps = steps.coerceIn(200, 900)
    val eps = 10.0.pow(log10Perturbation)
    val (gCfg, rawBodies, tBase) = when (preset) {
      ChaosSystemPreset.PYTHAGOREAN -> Triple(
        GravityConfig(gConstant = 1.0, softeningM = 0.14),
        listOf(
          CelestialBody("m₁", 3.0, Vec3(1.0, 3.0, 0.0), Vec3.ZERO),
          CelestialBody("m₂", 4.0, Vec3(-2.0, -1.0, 0.0), Vec3.ZERO),
          CelestialBody("m₃", 5.0, Vec3(1.0, -1.0, 0.0), Vec3.ZERO),
        ),
        10.0,
      )
      ChaosSystemPreset.FIGURE_EIGHT -> Triple(
        GravityConfig(gConstant = 1.0, softeningM = 0.0, closeEncounterMinRadiusFactor = 0.0),
        listOf(
          CelestialBody("A", 1.0, Vec3(0.97000436, -0.24308753, 0.0), Vec3(0.466203685, 0.43236573, 0.0)),
          CelestialBody("B", 1.0, Vec3(-0.97000436, 0.24308753, 0.0), Vec3(0.466203685, 0.43236573, 0.0)),
          CelestialBody("C", 1.0, Vec3(0.0, 0.0, 0.0), Vec3(-0.93240737, -0.86473146, 0.0)),
        ),
        6.3259,
      )
      ChaosSystemPreset.HIERARCHICAL -> Triple(
        GravityConfig(gConstant = 1.0, softeningM = 0.03),
        listOf(
          CelestialBody("S₁", 1.0, Vec3(-0.25, 0.0, 0.0), Vec3(0.0, -0.65, 0.0)),
          CelestialBody("S₂", 0.5, Vec3(0.50, 0.0, 0.0), Vec3(0.0, 1.30, 0.0)),
          CelestialBody("P", 0.02, Vec3(2.8, 0.0, 0.0), Vec3(0.0, 0.72, 0.0)),
        ),
        16.0,
      )
    }
    val baryA = (CelestialMechanicsEngine.computeBarycenter(rawBodies) as OrbitResult.Ok).value.bodiesInBarycentricFrame
    val pertBodies = rawBodies.mapIndexed { idx, b ->
      if (idx == 0) b.copy(positionM = b.positionM + Vec3(eps, 0.0, 0.0)) else b
    }
    val baryB = (CelestialMechanicsEngine.computeBarycenter(pertBodies) as OrbitResult.Ok).value.bodiesInBarycentricFrame
    val tEnd = tBase * durationScale

    val simA = when (
      val r = CelestialMechanicsEngine.propagateNBody(
        baryA, 0.0, tEnd, NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4,
        NewtonianNBodyForceModel, gCfg, symplecticSteps = nSteps, maxRecordedSnapshots = 160,
      ).asMechanics()
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val simB = when (
      val r = CelestialMechanicsEngine.propagateNBody(
        baryB, 0.0, tEnd, NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4,
        NewtonianNBodyForceModel, gCfg, symplecticSteps = nSteps, maxRecordedSnapshots = 160,
      ).asMechanics()
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    // Convergence cross-check at 2× steps (same unperturbed initial state)
    val sim2x = when (
      val r = CelestialMechanicsEngine.propagateNBody(
        baryA, 0.0, tEnd, NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4,
        NewtonianNBodyForceModel, gCfg, symplecticSteps = nSteps * 2, maxRecordedSnapshots = 160,
      ).asMechanics()
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }

    val count = min(simA.snapshots.size, simB.snapshots.size)
    val divCurve = (0 until count).map { i ->
      val sa = simA.snapshots[i]; val sb = simB.snapshots[i]
      var sq = 0.0
      for (k in sa.bodies.indices) {
        val dr = sa.bodies[k].positionM - sb.bodies[k].positionM
        sq += dr.magnitudeSquared()
      }
      val dist = sqrt(sq).coerceAtLeast(eps * 1e-3)
      sa.timeS to log10(dist / eps)
    }
    val finalSep = 10.0.pow(divCurve.last().second) * eps
    val effLyap = if (tEnd > 0.0) (ln((finalSep / eps).coerceAtLeast(1e-6)) / tEnd) else 0.0

    val lastA = simA.snapshots.last().bodies
    val last2x = sim2x.snapshots.last().bodies
    var numSq = 0.0
    for (k in lastA.indices) {
      numSq += (lastA[k].positionM - last2x[k].positionM).magnitudeSquared()
    }
    val numDiff = sqrt(numSq)

    val lorenzRef = if (includeLorenzRef) {
      val lr = NonlinearDynamicsEngine.estimateMaximalLyapunovExponent(
        name = "Lorenz",
        system = NonlinearDynamicsEngine.lorenzSystem(),
        initialState = doubleArrayOf(1.0, 1.0, 1.0),
        burnInTime = 4.0,
        totalTime = 12.0,
        renormInterval = 0.5,
      )
      (lr as? NonlinearResult.Ok)?.value?.maximalExponent
    } else null

    val isChaotic = finalSep > numDiff * 2.0 && effLyap > 0.12
    return MechanicsResult.Ok(
      ChaoticOrbitEval(
        preset = preset,
        perturbationEps = eps,
        stepsUsed = nSteps,
        trajA = List(3) { bi -> simA.snapshots.map { it.bodies[bi].positionM.x to it.bodies[bi].positionM.y } },
        trajB = List(3) { bi -> simB.snapshots.map { it.bodies[bi].positionM.x to it.bodies[bi].positionM.y } },
        log10DivergenceCurve = divCurve,
        effectiveLyapunov = effLyap,
        finalSeparation = finalSep,
        numericalDiffAt2xSteps = numDiff,
        energyErrorA = simA.conservation.maxRelEnergyError ?: 0.0,
        energyError2x = sim2x.conservation.maxRelEnergyError ?: 0.0,
        lorenzRefLyapunov = lorenzRef,
        isChaoticRegime = isChaotic,
        scopeNote = "Paired Yoshida-4 trajectories compare initial-condition divergence against step-doubling (N vs 2N) numerical error. True deterministic chaos requires |Δr_pert| ≫ |Δr_2x|. Reference Lorenz λ from EF-19.",
      ),
    )
  }

  // ---- G45: Precession of orbits ----
  fun evaluateOrbitPrecession(
    preset: PrecessionPreset = PrecessionPreset.MERCURY,
    eccentricityOverride: Double = preset.eccentricity,
    inclinationDeg: Double = 28.5,
    orbitsToShow: Int = 8,
  ): MechanicsResult<OrbitPrecessionEval> {
    if (!eccentricityOverride.isFinite() || eccentricityOverride !in 0.01..0.92) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Eccentricity must be in [0.01, 0.92]"))
    }
    val g = PhysicalConstants.GRAVITATIONAL_CONSTANT_G
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val a = preset.semiMajorM
    val e = eccentricityOverride
    val p = a * (1.0 - e * e)
    val nOrbits = orbitsToShow.coerceIn(3, 14)

    // Leading-order 1PN Schwarzschild apsidal advance per orbit: Δφ = 6πGM / [a(1-e²)c²]
    val dPhiRad = 6.0 * PI * g * preset.centralMassKg / (p * c * c)
    val dPhiArcsec = dPhiRad * ARCSEC_PER_RAD
    val orbitsPerCentury = (100.0 * OrbitalConstants.JULIAN_YEAR_S) / preset.periodS
    val dPhiCentury = dPhiArcsec * orbitsPerCentury

    val j2Rates = if (preset.isEarthSatellite) {
      (CelestialMechanicsEngine.j2SecularRates(a, e, inclinationDeg * PI / 180.0) as? OrbitResult.Ok)?.value
    } else null
    val j2OmegaDegDay = j2Rates?.let { it.argPeriapsisDotRadPerS * (180.0 / PI) * OrbitalConstants.DAY_S }
    val j2RaanDegDay = j2Rates?.let { it.raanDotRadPerS * (180.0 / PI) * OrbitalConstants.DAY_S }

    // Visual exaggeration so rosette advance is legible while readouts remain exact
    val realStepRad = if (j2Rates != null) abs(j2Rates.argPeriapsisDotRadPerS * preset.periodS) else dPhiRad
    val targetVisStepRad = 0.28 // ~16 deg per orbit visually
    val exag = if (realStepRad > 1e-12) (targetVisStepRad / realStepRad).coerceAtLeast(1.0) else 1.0
    val visStepRad = (if (j2Rates != null) j2Rates.argPeriapsisDotRadPerS * preset.periodS else dPhiRad) * exag

    val samplesPerOrbit = 40
    val pts = ArrayList<Pair<Double, Double>>(nOrbits * samplesPerOrbit + 1)
    for (k in 0..nOrbits * samplesPerOrbit) {
      val nu = 2.0 * PI * k / samplesPerOrbit
      val omega = (k.toDouble() / samplesPerOrbit) * visStepRad
      val r = (OrbitalMechanicsEngine.conicRadius(p, e, nu) as OrbitResult.Ok).value / a
      pts.add((r * cos(nu + omega)) to (r * sin(nu + omega)))
    }
    val curve = (0..nOrbits).map { i -> i.toDouble() to (i * dPhiArcsec) }
    return MechanicsResult.Ok(
      OrbitPrecessionEval(
        preset = preset,
        grAdvanceArcsecPerOrbit = dPhiArcsec,
        grAdvanceArcsecPerCentury = dPhiCentury,
        j2AdvanceDegPerDay = j2OmegaDegDay,
        j2RaanDegPerDay = j2RaanDegDay,
        totalOrbitsShown = nOrbits,
        visualExaggeration = exag,
        rosettePoints = pts,
        accumulatedShiftCurve = curve,
        scopeNote = "Leading-order Schwarzschild advance Δφ = 6πGM/[a(1−e²)c²] (Mercury ≈ 42.98″/century). J₂ oblateness dominates low Earth orbits (zero at critical i ≈ 63.43°). Rosette plot applies visual exaggeration.",
      ),
    )
  }

  // ---- G46: N-body gravitational simulation ----
  fun evaluateNBodySim(
    preset: NBodyPreset = NBodyPreset.RING_FIVE,
    integrator: NBodyIntegratorChoice = NBodyIntegratorChoice.YOSHIDA_4,
    softening: Double = 0.08,
    durationScale: Double = 1.0,
    phaseFraction: Double = 1.0,
  ): MechanicsResult<NBodySimEval> {
    if (!softening.isFinite() || softening !in 0.01..0.5 || !durationScale.isFinite() || durationScale !in 0.3..2.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Softening in [0.01, 0.5] and duration scale in [0.3, 2.0] required"))
    }
    val (rawBodies, tBase) = when (preset) {
      NBodyPreset.RING_FIVE -> {
        val list = (0 until 5).map { i ->
          val th = 2.0 * PI * i / 5.0
          CelestialBody("B${i + 1}", 1.0, Vec3(1.6 * cos(th), 1.6 * sin(th), 0.0), Vec3(-0.92 * sin(th), 0.92 * cos(th), 0.0))
        }
        list to 12.0
      }
      NBodyPreset.TWO_BINARIES -> listOf(
        CelestialBody("A₁", 1.2, Vec3(-1.5, -0.35, 0.0), Vec3(0.45, 0.35, 0.0)),
        CelestialBody("A₂", 0.8, Vec3(-1.5, 0.35, 0.0), Vec3(-0.55, 0.35, 0.0)),
        CelestialBody("B₁", 1.0, Vec3(1.5, -0.35, 0.0), Vec3(0.50, -0.35, 0.0)),
        CelestialBody("B₂", 1.0, Vec3(1.5, 0.35, 0.0), Vec3(-0.50, -0.35, 0.0)),
      ) to 14.0
      NBodyPreset.BINARY_TROJANS -> listOf(
        CelestialBody("Star", 4.0, Vec3(0.0, 0.0, 0.0), Vec3.ZERO),
        CelestialBody("Planet", 0.4, Vec3(2.2, 0.0, 0.0), Vec3(0.0, 1.38, 0.0)),
        CelestialBody("T₄", 0.01, Vec3(1.1, 1.905, 0.0), Vec3(-1.195, 0.69, 0.0)),
        CelestialBody("T₅", 0.01, Vec3(1.1, -1.905, 0.0), Vec3(1.195, 0.69, 0.0)),
      ) to 18.0
      NBodyPreset.CHAIN_COLLAPSE -> listOf(
        CelestialBody("C₁", 1.5, Vec3(-2.0, 0.25, 0.0), Vec3(0.05, -0.1, 0.0)),
        CelestialBody("C₂", 1.0, Vec3(-0.6, -0.3, 0.0), Vec3(-0.08, 0.25, 0.0)),
        CelestialBody("C₃", 1.2, Vec3(0.7, 0.35, 0.0), Vec3(0.06, -0.22, 0.0)),
        CelestialBody("C₄", 0.9, Vec3(2.0, -0.2, 0.0), Vec3(-0.04, 0.08, 0.0)),
      ) to 10.0
    }
    val bary0 = (CelestialMechanicsEngine.computeBarycenter(rawBodies) as OrbitResult.Ok).value.bodiesInBarycentricFrame
    val cfg = GravityConfig(gConstant = 1.0, softeningM = softening, closeEncounterAbsDistanceM = 0.25)
    val tEnd = tBase * durationScale
    val sim = when (
      val r = CelestialMechanicsEngine.propagateNBody(
        initialBodies = bary0,
        tStartS = 0.0,
        tEndS = tEnd,
        method = integrator.method,
        forceModel = NewtonianNBodyForceModel,
        gravityConfig = cfg,
        adaptiveConfig = AdaptiveOdeConfig(absTol = 1e-7, relTol = 1e-8, maxSteps = 4500, recordTrajectory = true),
        symplecticSteps = 500,
        maxRecordedSnapshots = 160,
      ).asMechanics()
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val n = bary0.size
    val trajs = List(n) { bi -> sim.snapshots.map { it.bodies[bi].positionM.x to it.bodies[bi].positionM.y } }
    val idx = (sim.snapshots.lastIndex * phaseFraction.coerceIn(0.0, 1.0)).toInt().coerceIn(0, sim.snapshots.lastIndex)
    val cur = sim.snapshots[idx].bodies.map { it.positionM.x to it.positionM.y }
    return MechanicsResult.Ok(
      NBodySimEval(
        preset = preset,
        integrator = integrator,
        bodyLabels = bary0.map { it.id },
        bodyMasses = bary0.map { it.massKg },
        trajectories = trajs,
        currentPositions = cur,
        maxRelEnergyError = sim.conservation.maxRelEnergyError ?: 0.0,
        maxMomentumError = sim.conservation.maxLinearMomentumErrorKgMPerS,
        maxAngularMomentumError = sim.conservation.maxAngularMomentumErrorKgM2PerS,
        closeEncounterCount = sim.closeEncounters.size,
        isSymplectic = sim.isSymplectic,
        softening = softening,
        scopeNote = "Bounded softened N-body integration via EF-7 (G=1 normalized units). Close encounters are tracked explicitly; softening prevents 1/r² singularities.",
      ),
    )
  }

  // ---- G47: Barycentres ----
  fun evaluateBarycenter(
    preset: BarycenterPreset = BarycenterPreset.EARTH_MOON,
    massRatioScale: Double = 1.0,
  ): MechanicsResult<BarycenterEval> {
    if (!massRatioScale.isFinite() || massRatioScale !in 0.1..5.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Mass ratio scale must be in [0.1, 5.0]"))
    }
    val (bodies, primaryR) = when (preset) {
      BarycenterPreset.EARTH_MOON -> listOf(
        CelestialBody("Earth", OrbitalConstants.GM_EARTH / OrbitalConstants.G, Vec3.ZERO, Vec3.ZERO),
        CelestialBody("Moon", (OrbitalConstants.GM_MOON / OrbitalConstants.G) * massRatioScale, Vec3(384_400_000.0, 0.0, 0.0), Vec3.ZERO),
      ) to OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M
      BarycenterPreset.SUN_JUPITER -> listOf(
        CelestialBody("Sun", OrbitalConstants.GM_SUN / OrbitalConstants.G, Vec3.ZERO, Vec3.ZERO),
        CelestialBody("Jupiter", (OrbitalConstants.GM_JUPITER / OrbitalConstants.G) * massRatioScale, Vec3(5.2034 * OrbitalConstants.AU_M, 0.0, 0.0), Vec3.ZERO),
      ) to AstroConstants.SOLAR_RADIUS_M
      BarycenterPreset.PLUTO_CHARON -> listOf(
        CelestialBody("Pluto", 1.303e22, Vec3.ZERO, Vec3.ZERO),
        CelestialBody("Charon", 1.586e21 * massRatioScale, Vec3(19_591_000.0, 0.0, 0.0), Vec3.ZERO),
      ) to 1_188_300.0
      BarycenterPreset.TRIPLE_SYSTEM -> listOf(
        CelestialBody("A", 1.0 * AstroConstants.SOLAR_MASS_KG, Vec3(-0.6 * OrbitalConstants.AU_M, -0.2 * OrbitalConstants.AU_M, 0.0), Vec3.ZERO),
        CelestialBody("B", 0.55 * massRatioScale * AstroConstants.SOLAR_MASS_KG, Vec3(0.8 * OrbitalConstants.AU_M, -0.1 * OrbitalConstants.AU_M, 0.0), Vec3.ZERO),
        CelestialBody("C", 0.30 * AstroConstants.SOLAR_MASS_KG, Vec3(0.1 * OrbitalConstants.AU_M, 0.9 * OrbitalConstants.AU_M, 0.0), Vec3.ZERO),
      ) to 1.4e10
    }
    val summary = when (val r = CelestialMechanicsEngine.computeBarycenter(bodies).asMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val mid = bodies.fold(Vec3.ZERO) { acc, b -> acc + b.positionM } / bodies.size.toDouble()
    val distPrimary = (summary.positionM - bodies.first().positionM).magnitude()
    val shifted = summary.bodiesInBarycentricFrame
    return MechanicsResult.Ok(
      BarycenterEval(
        preset = preset,
        totalMassKg = summary.totalMassKg,
        barycenterM = summary.positionM,
        geometricMidpointM = mid,
        offsetFromMidpointM = (summary.positionM - mid).magnitude(),
        primaryRadiusM = primaryR,
        distanceFromPrimaryM = distPrimary,
        insidePrimary = distPrimary < primaryR,
        bodyLabels = bodies.map { it.id },
        bodyMassesKg = bodies.map { it.massKg },
        bodyPositionsM = shifted.map { it.positionM.x to it.positionM.y },
        bodyOrbitRadiiM = shifted.map { it.positionM.magnitude() },
        scopeNote = "Barycentre R_cm = Σmᵢrᵢ / Σmᵢ computed via EF-7. Distinct from the unweighted geometric midpoint whenever masses are unequal.",
      ),
    )
  }

  // ---- G48: Binary star systems ----
  fun evaluateBinaryStar(
    m1Solar: Double = 1.4,
    m2Solar: Double = 0.7,
    semiMajorAu: Double = 1.8,
    eccentricity: Double = 0.4,
    phaseFraction: Double = 0.2,
  ): MechanicsResult<BinaryStarEval> {
    if (!m1Solar.isFinite() || m1Solar <= 0.0 || !m2Solar.isFinite() || m2Solar <= 0.0 ||
      !semiMajorAu.isFinite() || semiMajorAu <= 0.0 || !eccentricity.isFinite() || eccentricity !in 0.0..0.85
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Positive masses, a > 0, and e in [0, 0.85] required"))
    }
    val m1 = m1Solar * AstroConstants.SOLAR_MASS_KG
    val m2 = m2Solar * AstroConstants.SOLAR_MASS_KG
    val muRed = (OrbitalMechanicsEngine.reducedMass(m1, m2) as OrbitResult.Ok).value
    val muMut = (OrbitalMechanicsEngine.twoBodyMu(m1, m2) as OrbitResult.Ok).value
    val aM = semiMajorAu * OrbitalConstants.AU_M
    val pM = aM * (1.0 - eccentricity * eccentricity)
    val periodS = (OrbitalMechanicsEngine.orbitalPeriod(aM, muMut) as OrbitResult.Ok).value
    val mTot = m1 + m2
    val f1 = -m2 / mTot
    val f2 = m1 / mTot

    val relAu = (0..72).map { i ->
      val nu = 2.0 * PI * i / 72.0
      val r = (OrbitalMechanicsEngine.conicRadius(pM, eccentricity, nu) as OrbitResult.Ok).value / OrbitalConstants.AU_M
      (r * cos(nu)) to (r * sin(nu))
    }
    val els = ClassicalOrbitalElements(
      semiMajorAxisM = aM, semiLatusRectumM = pM, eccentricity = eccentricity, inclinationRad = 0.0,
      raanRad = null, argPeriapsisRad = null, trueAnomalyRad = if (eccentricity == 0.0) null else 0.0,
      argLatitudeRad = null, longitudePeriapsisRad = if (eccentricity == 0.0) null else 0.0,
      trueLongitudeRad = if (eccentricity == 0.0) 0.0 else null,
      orbitType = if (eccentricity == 0.0) OrbitType.CIRCULAR else OrbitType.ELLIPTICAL,
      singularities = emptySet(), periapsisM = aM * (1.0 - eccentricity), apoapsisM = aM * (1.0 + eccentricity),
      specificEnergyJPerKg = -muMut / (2.0 * aM), specificAngularMomentumM2PerS = sqrt(muMut * pM),
      periodS = periodS, meanMotionRadPerS = 2.0 * PI / periodS,
    )
    val stNow = (OrbitalMechanicsEngine.propagateKeplerian(els, phaseFraction.coerceIn(0.0, 1.0) * periodS, muMut) as OrbitResult.Ok).value
    val pair = (CelestialMechanicsEngine.binaryStarBarycentricBodies(m1, m2, stNow, "Star 1", "Star 2") as OrbitResult.Ok).value
    val bary = (CelestialMechanicsEngine.computeBarycenter(listOf(pair.first, pair.second)) as OrbitResult.Ok).value

    return MechanicsResult.Ok(
      BinaryStarEval(
        m1Solar = m1Solar,
        m2Solar = m2Solar,
        reducedMassSolar = muRed / AstroConstants.SOLAR_MASS_KG,
        eccentricity = eccentricity,
        semiMajorAu = semiMajorAu,
        periodYears = periodS / OrbitalConstants.JULIAN_YEAR_S,
        star1OrbitAu = relAu.map { (it.first * f1) to (it.second * f1) },
        star2OrbitAu = relAu.map { (it.first * f2) to (it.second * f2) },
        relativeOrbitAu = relAu,
        star1NowAu = (pair.first.positionM.x / OrbitalConstants.AU_M) to (pair.first.positionM.y / OrbitalConstants.AU_M),
        star2NowAu = (pair.second.positionM.x / OrbitalConstants.AU_M) to (pair.second.positionM.y / OrbitalConstants.AU_M),
        star1SpeedKmS = pair.first.velocityMPerS.magnitude() / 1000.0,
        star2SpeedKmS = pair.second.velocityMPerS.magnitude() / 1000.0,
        barycenterOffsetAu = bary.positionM.magnitude() / OrbitalConstants.AU_M,
        scopeNote = "Idealized Keplerian binary solved in barycentric frame via EF-7. Both stars share orbital period T and focus at the stationary barycentre.",
      ),
    )
  }

  // ---- G49: Star clusters ----
  fun evaluateStarCluster(
    starCount: Int = 14,
    virialScale: Double = 0.85,
    softening: Double = 0.22,
    phaseFraction: Double = 1.0,
    seed: Long = 42L,
  ): MechanicsResult<StarClusterEval> {
    val n = starCount.coerceIn(8, 22)
    if (!virialScale.isFinite() || virialScale !in 0.25..1.6 || !softening.isFinite() || softening !in 0.08..0.6) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Virial scale in [0.25, 1.6] and softening in [0.08, 0.6] required"))
    }
    val rng = SeededRng(seed)
    val rawPos = mutableListOf<Vec3>()
    val rawVel = mutableListOf<Vec3>()
    val masses = DoubleArray(n) { 0.8 + 0.4 * rng.nextDouble01() }
    for (i in 0 until n) {
      val r = 0.4 + 1.8 * rng.nextDouble01().pow(0.6)
      val phi = 2.0 * PI * rng.nextDouble01()
      val z = (rng.nextDouble01() - 0.5) * 0.9
      rawPos.add(Vec3(r * cos(phi), r * sin(phi), z))
      rawVel.add(Vec3(rng.nextDouble01() - 0.5, rng.nextDouble01() - 0.5, (rng.nextDouble01() - 0.5) * 0.5))
    }
    // Compute initial potential energy U0 (softened) and scale velocities to hit requested initial 2K/|U|
    var u0 = 0.0
    for (i in 0 until n) {
      for (j in i + 1 until n) {
        val d = sqrt((rawPos[i] - rawPos[j]).magnitudeSquared() + softening * softening)
        u0 -= masses[i] * masses[j] / d
      }
    }
    val kRaw = rawVel.indices.sumOf { i -> 0.5 * masses[i] * rawVel[i].magnitudeSquared() }.coerceAtLeast(1e-9)
    val targetK = 0.5 * virialScale * abs(u0)
    val vFactor = sqrt(targetK / kRaw)
    val bodies0 = List(n) { i -> CelestialBody("S$i", masses[i], rawPos[i], rawVel[i] * vFactor) }
    val bary0 = (CelestialMechanicsEngine.computeBarycenter(bodies0) as OrbitResult.Ok).value.bodiesInBarycentricFrame

    val cfg = GravityConfig(gConstant = 1.0, softeningM = softening, closeEncounterMinRadiusFactor = 0.0)
    val sim = when (
      val r = CelestialMechanicsEngine.propagateNBody(
        initialBodies = bary0, tStartS = 0.0, tEndS = 4.5,
        method = NBodyPropagationMethod.SYMPLECTIC_VELOCITY_VERLET,
        forceModel = NewtonianNBodyForceModel, gravityConfig = cfg,
        symplecticSteps = 220, maxRecordedSnapshots = 80,
      ).asMechanics()
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }

    fun virialOf(bodies: List<CelestialBody>): Pair<Double, List<Boolean>> {
      var kTot = 0.0
      var uTot = 0.0
      val flags = MutableList(bodies.size) { true }
      for (i in bodies.indices) {
        val ki = bodies[i].kineticEnergyJ
        kTot += ki
        var ui = 0.0
        for (j in bodies.indices) {
          if (i == j) continue
          val d = sqrt((bodies[i].positionM - bodies[j].positionM).magnitudeSquared() + softening * softening)
          ui -= bodies[i].massKg * bodies[j].massKg / d
          if (j > i) uTot -= bodies[i].massKg * bodies[j].massKg / d
        }
        flags[i] = (ki + ui) < 0.0
      }
      val ratio = if (abs(uTot) > 1e-12) 2.0 * kTot / abs(uTot) else 0.0
      return ratio to flags
    }

    val (qInit, _) = virialOf(sim.snapshots.first().bodies)
    val idx = (sim.snapshots.lastIndex * phaseFraction.coerceIn(0.0, 1.0)).toInt().coerceIn(0, sim.snapshots.lastIndex)
    val snap = sim.snapshots[idx]
    val (qEnd, boundFlags) = virialOf(snap.bodies)
    val radii = snap.bodies.map { it.positionM.magnitude() }.sorted()
    val halfMassR = radii[radii.size / 2]
    val vRms = sqrt(snap.bodies.sumOf { it.velocityMPerS.magnitudeSquared() } / n).coerceAtLeast(1e-6)
    val tCross = (2.0 * halfMassR) / vRms

    return MechanicsResult.Ok(
      StarClusterEval(
        starCount = n,
        initialVirialRatio = qInit,
        finalVirialRatio = qEnd,
        totalEnergy = snap.totalEnergyJ ?: 0.0,
        crossingTime = tCross,
        boundCount = boundFlags.count { it },
        escapedCount = boundFlags.count { !it },
        halfMassRadius = halfMassR,
        maxRelEnergyError = sim.conservation.maxRelEnergyError ?: 0.0,
        starTrajectories = List(n) { bi -> sim.snapshots.take(idx + 1).map { it.bodies[bi].positionM.x to it.bodies[bi].positionM.y } },
        currentPositions = snap.bodies.map { it.positionM.x to it.positionM.y },
        boundFlags = boundFlags,
        scopeNote = "Educational softened N-body cluster (G=1, Velocity Verlet via EF-7, seeded via EF-2 SeededRng). Virial equilibrium corresponds to 2K/|U| ≈ 1. Does NOT model stellar evolution or collisions.",
      ),
    )
  }

  // ---- G50 & G61: Galactic rotation / Dark matter halos ----
  fun evaluateGalacticRotation(
    haloKind: HaloProfileKind = HaloProfileKind.NFW,
    baryonicMass10e10Solar: Double = 6.0,
    diskScaleKpc: Double = 3.2,
    haloScaleKpc: Double = 14.0,
    vInfKmS: Double = 210.0,
    queryRadiusKpc: Double = 12.0,
  ): MechanicsResult<GalacticRotationEval> {
    if (!baryonicMass10e10Solar.isFinite() || baryonicMass10e10Solar <= 0.1 ||
      !diskScaleKpc.isFinite() || diskScaleKpc <= 0.2 ||
      !haloScaleKpc.isFinite() || haloScaleKpc <= 0.5 ||
      !vInfKmS.isFinite() || vInfKmS <= 10.0 ||
      !queryRadiusKpc.isFinite() || queryRadiusKpc !in 0.5..40.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Invalid galactic rotation parameters"))
    }
    val mBarTot = baryonicMass10e10Solar * 1e10 * AstroConstants.SOLAR_MASS_KG
    val aDiskM = diskScaleKpc * AstroConstants.KILOPARSEC_M
    val rScaleM = haloScaleKpc * AstroConstants.KILOPARSEC_M
    val vInfMps = vInfKmS * 1000.0
    // Choose NFW rho_s consistently from representative vInf at r = 2.163 r_s (NFW peak)
    val rhoS = (vInfMps * vInfMps) / (4.0 * PI * PhysicalConstants.GRAVITATIONAL_CONSTANT_G * rScaleM * rScaleM * 0.216)

    // Idealized spherical Hernquist baryonic proxy: M_enc(r) = M * r² / (r + a)²
    fun sampleAt(rKpc: Double): List<Double> {
      val rM = rKpc * AstroConstants.KILOPARSEC_M
      val frac = rM / (rM + aDiskM)
      val mBarEnc = mBarTot * frac * frac
      val vBar = (AstrophysicsEngine.keplerianRotationVelocity(rM, mBarEnc) as AstroResult.Ok).value
      val halo = when (haloKind) {
        HaloProfileKind.PSEUDO_ISOTHERMAL -> (AstrophysicsEngine.pseudoIsothermalHalo(rM, vInfMps, rScaleM) as AstroResult.Ok).value
        HaloProfileKind.NFW -> (AstrophysicsEngine.nfwHalo(rM, rhoS, rScaleM) as AstroResult.Ok).value
      }
      val vTot = hypot(vBar, halo.circularVelocityMps)
      return listOf(vBar / 1000.0, halo.circularVelocityMps / 1000.0, vTot / 1000.0, mBarEnc / AstroConstants.SOLAR_MASS_KG, halo.enclosedMassKg / AstroConstants.SOLAR_MASS_KG)
    }

    val radii = (0..32).map { i -> 0.5 + 39.5 * i / 32.0 }
    val samples = radii.map { sampleAt(it) }
    val q = sampleAt(queryRadiusKpc)
    val dmFrac = q[4] / max(1.0, q[3] + q[4])

    return MechanicsResult.Ok(
      GalacticRotationEval(
        haloKind = haloKind,
        baryonicMassSolar = baryonicMass10e10Solar * 1e10,
        diskScaleKpc = diskScaleKpc,
        haloScaleKpc = haloScaleKpc,
        vInfKmS = vInfKmS,
        queryRadiusKpc = queryRadiusKpc,
        queryVBaryonKmS = q[0],
        queryVHaloKmS = q[1],
        queryVTotalKmS = q[2],
        queryEnclosedBaryonSolar = q[3],
        queryEnclosedHaloSolar = q[4],
        darkMatterFraction = dmFrac,
        curveKpc = radii,
        vBaryonCurveKmS = samples.map { it[0] },
        vHaloCurveKmS = samples.map { it[1] },
        vTotalCurveKmS = samples.map { it[2] },
        scopeNote = "Illustrative spherical Hernquist baryonic proxy + EF-20 ${haloKind.label} dark-matter halo. NOT a direct observational fit to any specific galaxy.",
      ),
    )
  }

  // ---- G63: Solar system dynamics ----
  fun evaluateSolarSystem(
    preset: SolarSystemPreset = SolarSystemPreset.INNER_SYSTEM,
    integrator: NBodyIntegratorChoice = NBodyIntegratorChoice.YOSHIDA_4,
    durationScale: Double = 1.0,
    phaseFraction: Double = 1.0,
  ): MechanicsResult<SolarSystemEval> {
    if (!durationScale.isFinite() || durationScale !in 0.25..2.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Duration scale must be in [0.25, 2.0]"))
    }
    val g = OrbitalConstants.G
    val au = OrbitalConstants.AU_M
    val gmSun = OrbitalConstants.GM_SUN
    fun planet(id: String, gm: Double, aAu: Double): CelestialBody {
      val r = aAu * au
      val v = sqrt(gmSun / r)
      return CelestialBody(id, gm / g, Vec3(r, 0.0, 0.0), Vec3(0.0, v, 0.0))
    }
    val rawBodies = when (preset) {
      SolarSystemPreset.INNER_SYSTEM -> listOf(
        CelestialBody("Sun", gmSun / g, Vec3.ZERO, Vec3.ZERO),
        planet("Mercury", 2.2032e13, 0.3871),
        planet("Venus", 3.24859e14, 0.7233),
        planet("Earth", OrbitalConstants.GM_EARTH, 1.0000),
        planet("Mars", OrbitalConstants.GM_MARS, 1.5237),
      )
      SolarSystemPreset.OUTER_GIANTS -> listOf(
        CelestialBody("Sun", gmSun / g, Vec3.ZERO, Vec3.ZERO),
        planet("Jupiter", OrbitalConstants.GM_JUPITER, 5.2034),
        planet("Saturn", 3.79312e16, 9.5371),
        planet("Uranus", 5.79394e15, 19.1913),
        planet("Neptune", 6.83653e15, 30.0690),
      )
      SolarSystemPreset.SUN_EARTH_JUPITER -> listOf(
        CelestialBody("Sun", gmSun / g, Vec3.ZERO, Vec3.ZERO),
        planet("Earth", OrbitalConstants.GM_EARTH, 1.0000),
        planet("Jupiter", OrbitalConstants.GM_JUPITER, 5.2034),
      )
    }
    val bary0 = (CelestialMechanicsEngine.computeBarycenter(rawBodies) as OrbitResult.Ok).value.bodiesInBarycentricFrame
    val durYears = preset.durationYears * durationScale
    val tEndS = durYears * OrbitalConstants.JULIAN_YEAR_S
    val steps = if (preset == SolarSystemPreset.INNER_SYSTEM) 480 else 600

    val sim = when (
      val r = CelestialMechanicsEngine.propagateNBody(
        initialBodies = bary0, tStartS = 0.0, tEndS = tEndS,
        method = integrator.method, forceModel = NewtonianNBodyForceModel,
        gravityConfig = GravityConfig(gConstant = g, softeningM = 0.0, closeEncounterMinRadiusFactor = 0.0),
        adaptiveConfig = AdaptiveOdeConfig(absTol = 1e4, relTol = 1e-8, maxSteps = 5000, recordTrajectory = true),
        symplecticSteps = steps, maxRecordedSnapshots = 160,
      ).asMechanics()
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }

    val n = bary0.size
    val trajsAu = List(n) { bi ->
      sim.snapshots.map { s -> (s.bodies[bi].positionM.x / au) to (s.bodies[bi].positionM.y / au) }
    }
    val idx = (sim.snapshots.lastIndex * phaseFraction.coerceIn(0.0, 1.0)).toInt().coerceIn(0, sim.snapshots.lastIndex)
    val curSnap = sim.snapshots[idx]
    val curPosAu = curSnap.bodies.map { (it.positionM.x / au) to (it.positionM.y / au) }
    val curSpeeds = curSnap.bodies.map { it.velocityMPerS.magnitude() / 1000.0 }
    val periodsYr = rawBodies.mapIndexed { i, b ->
      if (i == 0) 0.0
      else ((OrbitalMechanicsEngine.orbitalPeriod(b.positionM.magnitude(), gmSun) as OrbitResult.Ok).value / OrbitalConstants.JULIAN_YEAR_S)
    }
    val sunOffsets = sim.snapshots.map { it.bodies[0].positionM.magnitude() / au }
    val sunTrail = sim.snapshots.map { (it.bodies[0].positionM.x / au) to (it.bodies[0].positionM.y / au) }

    return MechanicsResult.Ok(
      SolarSystemEval(
        preset = preset,
        integrator = integrator,
        bodyLabels = bary0.map { it.id },
        bodyPeriodsYears = periodsYr,
        bodyCurrentSpeedsKmS = curSpeeds,
        trajectoriesAu = trajsAu,
        currentPositionsAu = curPosAu,
        barycenterTrailAu = sunTrail,
        maxSunBarycenterOffsetAu = sunOffsets.maxOrNull() ?: 0.0,
        maxRelEnergyError = sim.conservation.maxRelEnergyError ?: 0.0,
        maxMomentumError = sim.conservation.maxLinearMomentumErrorKgMPerS,
        maxAngularMomentumError = sim.conservation.maxAngularMomentumErrorKgM2PerS,
        durationYears = durYears,
        scopeNote = "Simplified coplanar Newtonian reduced-body model via EF-7 (${integrator.label}). Circular initial orbits, NO relativistic terms, NO JPL high-precision ephemeris.",
      ),
    )
  }
}
