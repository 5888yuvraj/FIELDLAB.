package com.example.physics.gravitation

import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsFailure
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.NewtonianGravitation
import com.example.physics.mechanics.SolutionOrigin
import com.example.physics.orbits.CelestialBody
import com.example.physics.orbits.CelestialMechanicsEngine
import com.example.physics.orbits.ClassicalOrbitalElements
import com.example.physics.orbits.Cr3bpLagrangePoints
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
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// ---- Presets & DTOs for G36–G43 ----

enum class TidalPairPreset(
  val label: String,
  val primaryMassKg: Double,
  val distanceM: Double,
  val secondaryRadiusM: Double,
  val surfaceGravityMPerS2: Double,
) {
  EARTH_MOON("Earth–Moon", OrbitalConstants.GM_EARTH / OrbitalConstants.G, 384_400_000.0, 1_737_400.0, 1.62),
  MOON_ON_EARTH("Moon→Earth", OrbitalConstants.GM_MOON / OrbitalConstants.G, 384_400_000.0, OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M, 9.81),
  SUN_ON_EARTH("Sun→Earth", OrbitalConstants.GM_SUN / OrbitalConstants.G, OrbitalConstants.AU_M, OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M, 9.81),
  JUPITER_IO("Jupiter–Io", OrbitalConstants.GM_JUPITER / OrbitalConstants.G, 421_700_000.0, 1_821_600.0, 1.796),
}

data class TidalForcesEval(
  val pair: TidalPairPreset,
  val distanceM: Double,
  val secondaryRadiusM: Double,
  val tidalAccelMPerS2: Double,
  val ratioToSurfaceGravity: Double,
  val nearSideDiffMPerS2: Double,
  val farSideDiffMPerS2: Double,
  val rimVectors: List<Pair<Pair<Double, Double>, Pair<Double, Double>>>, // (unitDir, tidalAccelNorm)
  val distanceCurve: List<Pair<Double, Double>>, // (distScale, tidalAccelMPerS2)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

enum class RochePreset(
  val label: String,
  val primaryRadiusKm: Double,
  val primaryDensity: Double,
  val satelliteDensity: Double,
) {
  EARTH_MOON("Earth–Moon", 6378.1, 5514.0, 3344.0),
  SATURN_ICE("Saturn–Ice", 60268.0, 687.0, 920.0),
  JUPITER_IO("Jupiter–Io", 71492.0, 1326.0, 3528.0),
}

data class RocheLimitEval(
  val preset: RochePreset,
  val primaryDensityKgM3: Double,
  val satelliteDensityKgM3: Double,
  val rigidLimitM: Double,
  val fluidLimitM: Double,
  val rigidLimitInRadii: Double,
  val fluidLimitInRadii: Double,
  val queryDistanceInRadii: Double,
  val classification: String,
  val rigidSweep: List<Pair<Double, Double>>, // (rhoP/rhoS, d/Rp)
  val fluidSweep: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

enum class HillPreset(
  val label: String,
  val primaryMassKg: Double,
  val secondaryMassKg: Double,
  val semiMajorAxisM: Double,
  val defaultEcc: Double,
) {
  SUN_EARTH("Sun–Earth", OrbitalConstants.GM_SUN / OrbitalConstants.G, OrbitalConstants.GM_EARTH / OrbitalConstants.G, OrbitalConstants.AU_M, 0.0167),
  SUN_JUPITER("Sun–Jupiter", OrbitalConstants.GM_SUN / OrbitalConstants.G, OrbitalConstants.GM_JUPITER / OrbitalConstants.G, 5.2034 * OrbitalConstants.AU_M, 0.0489),
  EARTH_MOON("Earth–Moon", OrbitalConstants.GM_EARTH / OrbitalConstants.G, OrbitalConstants.GM_MOON / OrbitalConstants.G, 384_400_000.0, 0.0549),
  SUN_MARS("Sun–Mars", OrbitalConstants.GM_SUN / OrbitalConstants.G, OrbitalConstants.GM_MARS / OrbitalConstants.G, 1.5237 * OrbitalConstants.AU_M, 0.0934),
}

data class HillSphereEval(
  val preset: HillPreset,
  val semiMajorAxisM: Double,
  val eccentricity: Double,
  val hillRadiusPeriM: Double,
  val hillRadiusCircM: Double,
  val approxStableZoneM: Double,
  val fractionOfA: Double,
  val eccSweep: List<Pair<Double, Double>>, // (e, rH/a)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class LagrangePointsEval(
  val muStar: Double,
  val routhCriticalMu: Double,
  val triangularStable: Boolean,
  val points: Cr3bpLagrangePoints,
  val jacobiAtPoints: List<Double>, // L1..L5
  val gridW: Int,
  val gridH: Int,
  val potentialGrid: DoubleArray, // clamped Ω(x,y) on [-1.6,1.6] x [-1.3,1.3]
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

enum class FlybyPreset(
  val label: String,
  val planetMu: Double,
  val planetRadiusM: Double,
  val planetHelioSpeedMPerS: Double,
  val defaultVInfKmS: Double,
  val defaultInAngleDeg: Double,
) {
  JUPITER_VOYAGER("Jupiter", OrbitalConstants.GM_JUPITER, 71_492_000.0, 13_070.0, 10.5, -90.0),
  VENUS_ASSIST("Venus", 3.24859e14, 6_051_800.0, 35_020.0, 8.2, -90.0),
  MARS_FLYBY("Mars", OrbitalConstants.GM_MARS, 3_396_200.0, 24_077.0, 6.5, -90.0),
}

data class SlingshotEval(
  val preset: FlybyPreset,
  val passBehind: Boolean,
  val periapsisM: Double,
  val vPlanetInertial: Vec3,
  val vSpacecraftInInertial: Vec3,
  val vSpacecraftOutInertial: Vec3,
  val vInfInRel: Vec3,
  val vInfOutRel: Vec3,
  val vInfMagnitudeMPerS: Double,
  val eccentricity: Double,
  val turningAngleDeg: Double,
  val inertialDeltaVMPerS: Double,
  val specificInertialEnergyChangeJPerKg: Double,
  val isEnergyGain: Boolean,
  val planetFrameEnergyDeltaJPerKg: Double,
  val hyperbolaRelPoints: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class TwoBodyProblemEval(
  val m1Kg: Double,
  val m2Kg: Double,
  val reducedMassKg: Double,
  val mutualMu: Double,
  val eccentricity: Double,
  val periodS: Double,
  val body1OrbitM: List<Pair<Double, Double>>,
  val body2OrbitM: List<Pair<Double, Double>>,
  val relativeOrbitM: List<Pair<Double, Double>>,
  val body1NowM: Pair<Double, Double>,
  val body2NowM: Pair<Double, Double>,
  val totalMomentumMag: Double,
  val totalAngularMomentumZ: Double,
  val barycenterOffsetM: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

enum class ThreeBodyPreset(val label: String) {
  FIGURE_EIGHT("Figure-8"),
  HIERARCHICAL("Hierarchical"),
  PYTHAGOREAN("3-Body Chaos"),
}

data class ThreeBodyEval(
  val preset: ThreeBodyPreset,
  val isSymplectic: Boolean,
  val methodLabel: String,
  val trajectories: List<List<Pair<Double, Double>>>, // 3 bodies
  val currentPositions: List<Pair<Double, Double>>,
  val maxRelEnergyError: Double,
  val maxMomentumError: Double,
  val maxAngularMomentumError: Double,
  val closeEncounterCount: Int,
  val durationLabel: String,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

enum class Cr3bpPreset(val label: String, val muStar: Double) {
  EARTH_MOON_LYAP("Earth–Moon (L₁)", 0.0121505856),
  SUN_JUPITER_TADPOLE("Sun–Jupiter (L₄)", 0.000953875),
  BINARY_HORSESHOE("Star–Planet", 0.015),
}

data class Cr3bpEval(
  val preset: Cr3bpPreset,
  val muStar: Double,
  val points: Cr3bpLagrangePoints,
  val trajectoryDim: List<Pair<Double, Double>>,
  val currentPosDim: Pair<Double, Double>,
  val jacobiConstant: Double,
  val maxAbsJacobiError: Double,
  val forbiddenMask: BooleanArray, // 29 x 23 grid where 2Ω < C_J
  val gridW: Int,
  val gridH: Int,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

/**
 * Pure Kotlin/JVM stateless facade for Gravitation **`G36–G43`** (tidal forces, Roche limit,
 * Hill sphere, Lagrange points, slingshot manoeuvres, and 2/3/CR3BP multi-body dynamics).
 * Strictly reuses EF-7 [CelestialMechanicsEngine], [OrbitalMechanicsEngine], and EF-6A [NewtonianGravitation].
 */
object GravitationMultiBodyFacade {

  const val ROUTH_CRITICAL_MU: Double = 0.038_520_896_504_551_37 // (1 - sqrt(23/27))/2

  // ---- G36: Tidal forces ----
  fun evaluateTidalForces(
    pair: TidalPairPreset = TidalPairPreset.MOON_ON_EARTH,
    distanceScale: Double = 1.0,
  ): MechanicsResult<TidalForcesEval> {
    if (!distanceScale.isFinite() || distanceScale !in 0.4..3.5) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Distance scale must be in [0.4, 3.5]"))
    }
    val d = pair.distanceM * distanceScale
    val rSec = pair.secondaryRadiusM
    val tid = when (val r = CelestialMechanicsEngine.tidalAccelerationGradient(pair.primaryMassKg, d, rSec).asMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val gCenter = (NewtonianGravitation.fieldAt(pair.primaryMassKg, Vec3.ZERO, Vec3(d, 0.0, 0.0)) as MechanicsResult.Ok).value
    val gNear = (NewtonianGravitation.fieldAt(pair.primaryMassKg, Vec3.ZERO, Vec3(d - rSec, 0.0, 0.0)) as MechanicsResult.Ok).value
    val gFar = (NewtonianGravitation.fieldAt(pair.primaryMassKg, Vec3.ZERO, Vec3(d + rSec, 0.0, 0.0)) as MechanicsResult.Ok).value
    val nearDiff = (gNear - gCenter).magnitude()
    val farDiff = (gFar - gCenter).magnitude()

    // 8 rim differential acceleration vectors normalized for diagram clarity
    val rim = (0 until 8).map { i ->
      val th = 2.0 * PI * i / 8.0
      val ux = cos(th); val uy = sin(th)
      val gPt = (NewtonianGravitation.fieldAt(pair.primaryMassKg, Vec3.ZERO, Vec3(d + rSec * ux, rSec * uy, 0.0)) as MechanicsResult.Ok).value
      val diff = gPt - gCenter
      (ux to uy) to ((diff.x / max(1e-30, tid)) to (diff.y / max(1e-30, tid)))
    }
    val curve = (0..28).map { k ->
      val sc = 0.5 + 2.5 * k / 28.0
      val v = (CelestialMechanicsEngine.tidalAccelerationGradient(pair.primaryMassKg, pair.distanceM * sc, rSec) as OrbitResult.Ok).value
      sc to v
    }
    return MechanicsResult.Ok(
      TidalForcesEval(
        pair = pair,
        distanceM = d,
        secondaryRadiusM = rSec,
        tidalAccelMPerS2 = tid,
        ratioToSurfaceGravity = tid / pair.surfaceGravityMPerS2,
        nearSideDiffMPerS2 = nearDiff,
        farSideDiffMPerS2 = farDiff,
        rimVectors = rim,
        distanceCurve = curve,
        scopeNote = "Leading-order differential tidal acceleration Δa = 2GMR/d³ via EF-7. Rim arrows show exact g(rim) − g(center) quadrupole stretching along the line of centers and compression transversely.",
      ),
    )
  }

  // ---- G37: Roche limit ----
  fun evaluateRocheLimit(
    preset: RochePreset = RochePreset.EARTH_MOON,
    primaryDensityKgM3: Double = preset.primaryDensity,
    satelliteDensityKgM3: Double = preset.satelliteDensity,
    queryDistanceInRadii: Double = 2.6,
  ): MechanicsResult<RocheLimitEval> {
    if (!primaryDensityKgM3.isFinite() || primaryDensityKgM3 <= 0.0 ||
      !satelliteDensityKgM3.isFinite() || satelliteDensityKgM3 <= 0.0 ||
      !queryDistanceInRadii.isFinite() || queryDistanceInRadii < 1.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Densities > 0 and distance >= 1.0 R_p required"))
    }
    val rpM = preset.primaryRadiusKm * 1000.0
    val dRigid = (CelestialMechanicsEngine.rocheLimitRigid(rpM, primaryDensityKgM3, satelliteDensityKgM3) as OrbitResult.Ok).value
    val dFluid = (CelestialMechanicsEngine.rocheLimitFluid(rpM, primaryDensityKgM3, satelliteDensityKgM3) as OrbitResult.Ok).value
    val rRig = dRigid / rpM
    val rFlu = dFluid / rpM
    val cls = when {
      queryDistanceInRadii < rRig -> "DISRUPTION (INSIDE RIGID & FLUID)"
      queryDistanceInRadii < rFlu -> "DEFORMING (BETWEEN RIGID & FLUID)"
      else -> "STABLE (OUTSIDE FLUID LIMIT)"
    }
    val rigSweep = (0..28).map { k ->
      val ratio = 0.4 + 7.6 * k / 28.0
      ratio to ((CelestialMechanicsEngine.rocheLimitRigid(rpM, ratio * 1000.0, 1000.0) as OrbitResult.Ok).value / rpM)
    }
    val fluSweep = (0..28).map { k ->
      val ratio = 0.4 + 7.6 * k / 28.0
      ratio to ((CelestialMechanicsEngine.rocheLimitFluid(rpM, ratio * 1000.0, 1000.0) as OrbitResult.Ok).value / rpM)
    }
    return MechanicsResult.Ok(
      RocheLimitEval(
        preset = preset,
        primaryDensityKgM3 = primaryDensityKgM3,
        satelliteDensityKgM3 = satelliteDensityKgM3,
        rigidLimitM = dRigid,
        fluidLimitM = dFluid,
        rigidLimitInRadii = rRig,
        fluidLimitInRadii = rFlu,
        queryDistanceInRadii = queryDistanceInRadii,
        classification = cls,
        rigidSweep = rigSweep,
        fluidSweep = fluSweep,
        scopeNote = "EF-7 analytical limits: rigid R_p(2ρ_p/ρ_s)^(1/3) vs fluid 2.44 R_p(ρ_p/ρ_s)^(1/3). Approximate boundaries omitting tensile rock strength, spin, and oblateness.",
      ),
    )
  }

  // ---- G38: Hill sphere ----
  fun evaluateHillSphere(
    preset: HillPreset = HillPreset.SUN_EARTH,
    eccentricity: Double = preset.defaultEcc,
    massRatioScale: Double = 1.0,
  ): MechanicsResult<HillSphereEval> {
    if (!eccentricity.isFinite() || eccentricity !in 0.0..<0.9 || !massRatioScale.isFinite() || massRatioScale <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Eccentricity in [0, 0.9) and mass scale > 0 required"))
    }
    val mSec = preset.secondaryMassKg * massRatioScale
    val rHPeri = when (val r = CelestialMechanicsEngine.hillSphereRadius(preset.semiMajorAxisM, eccentricity, preset.primaryMassKg, mSec).asMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val rHCirc = (CelestialMechanicsEngine.hillSphereRadius(preset.semiMajorAxisM, 0.0, preset.primaryMassKg, mSec) as OrbitResult.Ok).value
    val sweep = (0..28).map { k ->
      val e = 0.7 * k / 28.0
      val rh = (CelestialMechanicsEngine.hillSphereRadius(preset.semiMajorAxisM, e, preset.primaryMassKg, mSec) as OrbitResult.Ok).value
      e to (rh / preset.semiMajorAxisM)
    }
    return MechanicsResult.Ok(
      HillSphereEval(
        preset = preset,
        semiMajorAxisM = preset.semiMajorAxisM,
        eccentricity = eccentricity,
        hillRadiusPeriM = rHPeri,
        hillRadiusCircM = rHCirc,
        approxStableZoneM = 0.4 * rHPeri,
        fractionOfA = rHPeri / preset.semiMajorAxisM,
        eccSweep = sweep,
        scopeNote = "Approximate Hill radius at periapsis r_H = a(1−e)(m/3M)^(1/3) via EF-7. Real long-term stable prograde satellites typically stay inside ~0.3–0.5 r_H; not a sharp wall.",
      ),
    )
  }

  // ---- G39: Lagrange points ----
  fun evaluateLagrangePoints(log10MuStar: Double = -1.915): MechanicsResult<LagrangePointsEval> {
    if (!log10MuStar.isFinite() || log10MuStar < -5.5 || log10MuStar > -0.30103) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("log10(μ*) must lie in [-5.5, -0.301] (μ* ∈ (0, 0.5])"))
    }
    val muStar = 10.0.pow(log10MuStar).coerceIn(1e-6, 0.5)
    val pts = when (val r = CelestialMechanicsEngine.computeLagrangePoints(muStar).asMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val lpList = listOf(pts.l1, pts.l2, pts.l3, pts.l4, pts.l5)
    val jacobis = lpList.map { p ->
      (CelestialMechanicsEngine.cr3bpJacobiConstant(p, Vec3.ZERO, muStar) as OrbitResult.Ok).value
    }
    val gw = 29; val gh = 23
    val grid = DoubleArray(gw * gh)
    for (j in 0 until gh) {
      val y = -1.3 + 2.6 * j / (gh - 1)
      for (i in 0 until gw) {
        val x = -1.6 + 3.2 * i / (gw - 1)
        val res = CelestialMechanicsEngine.cr3bpEffectivePotential(Vec3(x, y, 0.0), muStar)
        grid[j * gw + i] = if (res is OrbitResult.Ok) res.value.coerceAtMost(4.5) else 4.5
      }
    }
    val triStable = muStar < ROUTH_CRITICAL_MU
    return MechanicsResult.Ok(
      LagrangePointsEval(
        muStar = muStar,
        routhCriticalMu = ROUTH_CRITICAL_MU,
        triangularStable = triStable,
        points = pts,
        jacobiAtPoints = jacobis,
        gridW = gw,
        gridH = gh,
        potentialGrid = grid,
        scopeNote = "Solved by EF-7 CR3BP Brent root finder (∂Ω/∂x = 0). L₁–L₃ are unstable saddles; L₄–L₅ are linearly stable only when μ* < μ_crit ≈ 0.03852 (Routh criterion).",
      ),
    )
  }

  // ---- G40: Gravitational slingshot manoeuvres ----
  fun evaluateSlingshot(
    preset: FlybyPreset = FlybyPreset.JUPITER_VOYAGER,
    vInfSpeedKmPerS: Double = preset.defaultVInfKmS,
    incomingAngleDeg: Double = preset.defaultInAngleDeg,
    periapsisRadii: Double = 2.0,
    passBehind: Boolean = true,
  ): MechanicsResult<SlingshotEval> {
    if (!vInfSpeedKmPerS.isFinite() || vInfSpeedKmPerS <= 0.1 || !periapsisRadii.isFinite() || periapsisRadii <= 1.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("v_∞ > 0.1 km/s and periapsis > 1.0 R_p required"))
    }
    val rp = preset.planetRadiusM * periapsisRadii
    val vPlanet = Vec3(preset.planetHelioSpeedMPerS, 0.0, 0.0)
    val ang = incomingAngleDeg * PI / 180.0
    val vInfMag = vInfSpeedKmPerS * 1000.0
    val vInfIn = Vec3(vInfMag * cos(ang), vInfMag * sin(ang), 0.0)
    val vScIn = vPlanet + vInfIn
    val bendNormal = if (passBehind) Vec3.UNIT_Z else Vec3(0.0, 0.0, -1.0)

    val fly = when (
      val r = OrbitalMechanicsEngine.gravityAssistFlyby(vScIn, vPlanet, rp, preset.planetMu, bendNormal).asMechanics()
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val pH = rp * (1.0 + fly.eccentricity)
    val nuAsym = kotlin.math.acos((-1.0 / fly.eccentricity).coerceIn(-1.0, 1.0)) * 0.85
    val pts = (0..48).map { i ->
      val nu = -nuAsym + 2.0 * nuAsym * i / 48.0
      val r = (OrbitalMechanicsEngine.conicRadius(pH, fly.eccentricity, nu) as OrbitResult.Ok).value
      (r * cos(nu)) to (r * sin(nu))
    }
    val planetFrameDeltaE = 0.5 * (fly.vInfOutHelioMPerS.magnitudeSquared() - fly.vInfInHelioMPerS.magnitudeSquared())
    return MechanicsResult.Ok(
      SlingshotEval(
        preset = preset,
        passBehind = passBehind,
        periapsisM = rp,
        vPlanetInertial = vPlanet,
        vSpacecraftInInertial = vScIn,
        vSpacecraftOutInertial = fly.vSpacecraftOutHelioMPerS,
        vInfInRel = fly.vInfInHelioMPerS,
        vInfOutRel = fly.vInfOutHelioMPerS,
        vInfMagnitudeMPerS = fly.vInfMagnitudeMPerS,
        eccentricity = fly.eccentricity,
        turningAngleDeg = fly.turningAngleRad * 180.0 / PI,
        inertialDeltaVMPerS = fly.heliocentricDeltaVMPerS,
        specificInertialEnergyChangeJPerKg = fly.specificHeliocentricEnergyChangeJPerKg,
        isEnergyGain = fly.specificHeliocentricEnergyChangeJPerKg >= 0.0,
        planetFrameEnergyDeltaJPerKg = planetFrameDeltaE,
        hyperbolaRelPoints = pts,
        scopeNote = "Patched-conic EF-7 flyby: |v_∞| is conserved in the planet frame (ΔE_rel ≈ 0), while rotating v_∞ changes inertial speed. Passing behind gains energy; passing ahead brakes the spacecraft.",
      ),
    )
  }

  // ---- G41: Two-body problem ----
  fun evaluateTwoBodyProblem(
    massRatioM2OverM1: Double = 0.4,
    eccentricity: Double = 0.45,
    separationAu: Double = 1.0,
    phaseFraction: Double = 0.0,
  ): MechanicsResult<TwoBodyProblemEval> {
    if (!massRatioM2OverM1.isFinite() || massRatioM2OverM1 !in 0.01..1.0 ||
      !eccentricity.isFinite() || eccentricity !in 0.0..0.8 ||
      !separationAu.isFinite() || separationAu <= 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Mass ratio in [0.01,1], e in [0,0.8], a > 0 required"))
    }
    val m1 = OrbitalConstants.GM_SUN / OrbitalConstants.G
    val m2 = m1 * massRatioM2OverM1
    val muRed = (OrbitalMechanicsEngine.reducedMass(m1, m2) as OrbitResult.Ok).value
    val muMut = (OrbitalMechanicsEngine.twoBodyMu(m1, m2) as OrbitResult.Ok).value
    val aM = separationAu * OrbitalConstants.AU_M
    val pM = aM * (1.0 - eccentricity * eccentricity)
    val period = (OrbitalMechanicsEngine.orbitalPeriod(aM, muMut) as OrbitResult.Ok).value
    val mTot = m1 + m2
    val f1 = -m2 / mTot
    val f2 = m1 / mTot

    val relPts = (0..72).map { i ->
      val nu = 2.0 * PI * i / 72.0
      val r = (OrbitalMechanicsEngine.conicRadius(pM, eccentricity, nu) as OrbitResult.Ok).value
      (r * cos(nu)) to (r * sin(nu))
    }
    val b1Pts = relPts.map { (x, y) -> (x * f1) to (y * f1) }
    val b2Pts = relPts.map { (x, y) -> (x * f2) to (y * f2) }

    val els = ClassicalOrbitalElements(
      semiMajorAxisM = aM, semiLatusRectumM = pM, eccentricity = eccentricity, inclinationRad = 0.0,
      raanRad = null, argPeriapsisRad = null, trueAnomalyRad = if (eccentricity == 0.0) null else 0.0,
      argLatitudeRad = null, longitudePeriapsisRad = if (eccentricity == 0.0) null else 0.0,
      trueLongitudeRad = if (eccentricity == 0.0) 0.0 else null,
      orbitType = if (eccentricity == 0.0) OrbitType.CIRCULAR else OrbitType.ELLIPTICAL,
      singularities = emptySet(), periapsisM = aM * (1.0 - eccentricity), apoapsisM = aM * (1.0 + eccentricity),
      specificEnergyJPerKg = -muMut / (2.0 * aM), specificAngularMomentumM2PerS = sqrt(muMut * pM),
      periodS = period, meanMotionRadPerS = 2.0 * PI / period,
    )
    val stNow = (OrbitalMechanicsEngine.propagateKeplerian(els, phaseFraction.coerceIn(0.0, 1.0) * period, muMut) as OrbitResult.Ok).value
    val pair = (CelestialMechanicsEngine.binaryStarBarycentricBodies(m1, m2, stNow) as OrbitResult.Ok).value
    val bary = (CelestialMechanicsEngine.computeBarycenter(listOf(pair.first, pair.second)) as OrbitResult.Ok).value
    return MechanicsResult.Ok(
      TwoBodyProblemEval(
        m1Kg = m1, m2Kg = m2, reducedMassKg = muRed, mutualMu = muMut,
        eccentricity = eccentricity, periodS = period,
        body1OrbitM = b1Pts, body2OrbitM = b2Pts, relativeOrbitM = relPts,
        body1NowM = pair.first.positionM.x to pair.first.positionM.y,
        body2NowM = pair.second.positionM.x to pair.second.positionM.y,
        totalMomentumMag = CelestialMechanicsEngine.totalLinearMomentum(bary.bodiesInBarycentricFrame).magnitude(),
        totalAngularMomentumZ = CelestialMechanicsEngine.totalAngularMomentum(bary.bodiesInBarycentricFrame).z,
        barycenterOffsetM = bary.positionM.magnitude(),
        scopeNote = "Exact analytical Keplerian reduction via EF-7: both stars orbit the stationary barycenter with r₁ = −(m₂/M)r, r₂ = (m₁/M)r, equivalent to one reduced mass μ_red = m₁m₂/(m₁+m₂).",
      ),
    )
  }

  // ---- G42: Three-body problem ----
  fun evaluateThreeBodyProblem(
    preset: ThreeBodyPreset = ThreeBodyPreset.FIGURE_EIGHT,
    durationScale: Double = 1.0,
    useSymplectic: Boolean = true,
    phaseFraction: Double = 1.0,
  ): MechanicsResult<ThreeBodyEval> {
    if (!durationScale.isFinite() || durationScale !in 0.2..1.8) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Duration scale must be in [0.2, 1.8]"))
    }
    val gCfg = when (preset) {
      ThreeBodyPreset.FIGURE_EIGHT -> GravityConfig(gConstant = 1.0, softeningM = 0.0, closeEncounterMinRadiusFactor = 0.0)
      ThreeBodyPreset.HIERARCHICAL -> GravityConfig(gConstant = 1.0, softeningM = 0.02)
      ThreeBodyPreset.PYTHAGOREAN -> GravityConfig(gConstant = 1.0, softeningM = 0.12)
    }
    val (bodies, tBase, label) = when (preset) {
      ThreeBodyPreset.FIGURE_EIGHT -> Triple(
        listOf(
          CelestialBody("A", 1.0, Vec3(0.97000436, -0.24308753, 0.0), Vec3(0.466203685, 0.43236573, 0.0)),
          CelestialBody("B", 1.0, Vec3(-0.97000436, 0.24308753, 0.0), Vec3(0.466203685, 0.43236573, 0.0)),
          CelestialBody("C", 1.0, Vec3(0.0, 0.0, 0.0), Vec3(-0.93240737, -0.86473146, 0.0)),
        ),
        6.3259,
        "1 period (G=1)",
      )
      ThreeBodyPreset.HIERARCHICAL -> Triple(
        listOf(
          CelestialBody("Star A", 1.0, Vec3(-0.25, 0.0, 0.0), Vec3(0.0, -0.65, 0.0)),
          CelestialBody("Star B", 0.5, Vec3(0.50, 0.0, 0.0), Vec3(0.0, 1.30, 0.0)),
          CelestialBody("Planet", 0.02, Vec3(2.8, 0.0, 0.0), Vec3(0.0, 0.72, 0.0)),
        ),
        22.0,
        "22 units (G=1)",
      )
      ThreeBodyPreset.PYTHAGOREAN -> Triple(
        listOf(
          CelestialBody("m₁=3", 3.0, Vec3(1.0, 3.0, 0.0), Vec3.ZERO),
          CelestialBody("m₂=4", 4.0, Vec3(-2.0, -1.0, 0.0), Vec3.ZERO),
          CelestialBody("m₃=5", 5.0, Vec3(1.0, -1.0, 0.0), Vec3.ZERO),
        ),
        12.0,
        "12 units (ε=0.12)",
      )
    }
    val bary0 = (CelestialMechanicsEngine.computeBarycenter(bodies) as OrbitResult.Ok).value.bodiesInBarycentricFrame
    val tEnd = tBase * durationScale
    val method = if (useSymplectic) NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4 else NBodyPropagationMethod.ADAPTIVE_DOPRI5
    val sim = when (
      val r = CelestialMechanicsEngine.propagateNBody(
        initialBodies = bary0,
        tStartS = 0.0,
        tEndS = tEnd,
        method = method,
        forceModel = NewtonianNBodyForceModel,
        gravityConfig = gCfg,
        adaptiveConfig = AdaptiveOdeConfig(absTol = 1e-8, relTol = 1e-9, maxSteps = 4000, recordTrajectory = true),
        symplecticSteps = 600,
        maxRecordedSnapshots = 200,
      ).asMechanics()
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val trajs = List(3) { bIdx -> sim.snapshots.map { s -> s.bodies[bIdx].positionM.x to s.bodies[bIdx].positionM.y } }
    val snapIdx = ((sim.snapshots.lastIndex) * phaseFraction.coerceIn(0.0, 1.0)).toInt().coerceIn(0, sim.snapshots.lastIndex)
    val cur = sim.snapshots[snapIdx].bodies.map { it.positionM.x to it.positionM.y }
    return MechanicsResult.Ok(
      ThreeBodyEval(
        preset = preset,
        isSymplectic = sim.isSymplectic,
        methodLabel = if (sim.isSymplectic) "Yoshida-4 (Symplectic)" else "DOPRI5 (Adaptive)",
        trajectories = trajs,
        currentPositions = cur,
        maxRelEnergyError = sim.conservation.maxRelEnergyError ?: 0.0,
        maxMomentumError = sim.conservation.maxLinearMomentumErrorKgMPerS,
        maxAngularMomentumError = sim.conservation.maxAngularMomentumErrorKgM2PerS,
        closeEncounterCount = sim.closeEncounters.size,
        durationLabel = String.format(java.util.Locale.US, "%.2f", tEnd) + " ($label)",
        scopeNote = "General 3-body problem has NO general closed-form solution. Propagated numerically via EF-7 (${if (sim.isSymplectic) "symplectic Yoshida-4" else "non-symplectic DOPRI5"}) in normalized units (G=1) with bounded steps.",
      ),
    )
  }

  // ---- G43: Restricted three-body problem (CR3BP) ----
  fun evaluateRestrictedThreeBody(
    preset: Cr3bpPreset = Cr3bpPreset.EARTH_MOON_LYAP,
    perturbationOffset: Double = 0.015,
    durationDim: Double = 8.0,
    phaseFraction: Double = 1.0,
  ): MechanicsResult<Cr3bpEval> {
    if (!durationDim.isFinite() || durationDim !in 1.0..18.0 || !perturbationOffset.isFinite() || abs(perturbationOffset) > 0.15) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Duration in [1, 18] and perturbation in [-0.15, 0.15] required"))
    }
    val muStar = preset.muStar
    val pts = when (val r = CelestialMechanicsEngine.computeLagrangePoints(muStar).asMechanics()) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val (p0, v0) = when (preset) {
      Cr3bpPreset.EARTH_MOON_LYAP -> {
        val x0 = pts.l1.x - 0.03 + perturbationOffset * 0.4
        Vec3(x0, 0.0, 0.0) to Vec3(0.0, 0.22 + perturbationOffset * 0.5, 0.0)
      }
      Cr3bpPreset.SUN_JUPITER_TADPOLE -> {
        Vec3(pts.l4.x + perturbationOffset, pts.l4.y, 0.0) to Vec3(0.01, -0.01, 0.0)
      }
      Cr3bpPreset.BINARY_HORSESHOE -> {
        Vec3(0.95 - perturbationOffset * 0.5, 0.35, 0.0) to Vec3(-0.08, -0.10, 0.0)
      }
    }
    val traj = when (
      val r = CelestialMechanicsEngine.propagateCr3bp(
        pos0Dim = p0,
        vel0Dim = v0,
        muStar = muStar,
        tEndDim = durationDim,
        config = AdaptiveOdeConfig(absTol = 1e-9, relTol = 1e-8, maxSteps = 3500, recordTrajectory = true),
      ).asMechanics()
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val cj0 = traj.jacobiConstants.first()
    val gw = 29; val gh = 23
    val mask = BooleanArray(gw * gh)
    for (j in 0 until gh) {
      val y = -1.35 + 2.7 * j / (gh - 1)
      for (i in 0 until gw) {
        val x = -1.55 + 3.1 * i / (gw - 1)
        val om = CelestialMechanicsEngine.cr3bpEffectivePotential(Vec3(x, y, 0.0), muStar)
        mask[j * gw + i] = om is OrbitResult.Ok && (2.0 * om.value < cj0)
      }
    }
    val stride = max(1, traj.positionsDim.size / 220)
    val xy = traj.positionsDim.filterIndexed { idx, _ -> idx == 0 || idx == traj.positionsDim.lastIndex || idx % stride == 0 }
      .map { it.x to it.y }
    val curIdx = (xy.lastIndex * phaseFraction.coerceIn(0.0, 1.0)).toInt().coerceIn(0, xy.lastIndex)
    return MechanicsResult.Ok(
      Cr3bpEval(
        preset = preset,
        muStar = muStar,
        points = pts,
        trajectoryDim = xy,
        currentPosDim = xy[curIdx],
        jacobiConstant = cj0,
        maxAbsJacobiError = traj.maxAbsJacobiError,
        forbiddenMask = mask,
        gridW = gw,
        gridH = gh,
        scopeNote = "Dimensionless CR3BP rotating synodic frame (EF-7 DOPRI5). Shaded cells mark forbidden zero-velocity regions (2Ω < C_J). Jacobi constant C_J = 2Ω − v² is conserved along the orbit.",
      ),
    )
  }
}
