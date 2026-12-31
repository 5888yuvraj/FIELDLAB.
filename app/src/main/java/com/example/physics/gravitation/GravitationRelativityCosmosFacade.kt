package com.example.physics.gravitation

import com.example.physics.astrophysics.AstroConstants
import com.example.physics.astrophysics.AstroResult
import com.example.physics.astrophysics.AstrophysicsEngine
import com.example.physics.cosmology.CosmologyEngine
import com.example.physics.cosmology.CosmologyParams
import com.example.physics.cosmology.CosmologyResult
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.mechanics.MechanicsFailure
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.SolutionOrigin
import com.example.physics.orbits.OrbitalConstants
import com.example.physics.relativity.RelativityEngine
import com.example.physics.relativity.RelativityResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// ---- DTOs & presets for G51–G62 ----

data class GrFundamentalsEval(
  val massSolar: Double,
  val radiusInRs: Double,
  val gTt: Double,
  val gRr: Double,
  val clockRateFactor: Double,
  val weakFieldClockApprox: Double,
  val equivalenceAccelMPerS2: Double,
  val lightDeflectionArcsec: Double,
  val gTtCurve: List<Pair<Double, Double>>, // (r/r_s, g_tt)
  val newtonianPotentialCurve: List<Pair<Double, Double>>, // (r/r_s, 1 - r_s/r)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class CurvedSpacetimeEval(
  val massSolar: Double,
  val schwarzschildRadiusKm: Double,
  val queryRadiusInRs: Double,
  val properToCoordFactor: Double, // 1/sqrt(1 - r_s/r)
  val angularMomentumDim: Double,
  val flammProfile: List<Pair<Double, Double>>, // (r/r_s, z/r_s)
  val effectivePotentialCurve: List<Pair<Double, Double>>, // (r/r_s, V_eff)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class GravTimeDilationEval(
  val bodyLabel: String,
  val massKg: Double,
  val schwarzschildRadiusM: Double,
  val emitterRadiusM: Double,
  val observerRadiusM: Double,
  val tauObsOverTauEmit: Double,
  val redshiftZ: Double,
  val weakFieldZ: Double,
  val weakFieldValid: Boolean,
  val grDriftUsPerDay: Double,
  val srKinematicDriftUsPerDay: Double,
  val netDriftUsPerDay: Double,
  val rateCurve: List<Pair<Double, Double>>, // (r/r_s or r/R, dtau/dt)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class GravLensingEval(
  val lensMassSolar: Double,
  val impactParamInRs: Double,
  val deflectionArcsec: Double,
  val einsteinAngleArcsec: Double,
  val sourceOffsetBetaNorm: Double, // u = beta / theta_E
  val imagePlusNorm: Double,
  val imageMinusNorm: Double,
  val magnificationPlus: Double,
  val magnificationMinus: Double,
  val totalMagnification: Double,
  val weakFieldValid: Boolean,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

enum class CompactBodyPreset(val label: String, val massKg: Double, val physicalRadiusM: Double) {
  EARTH("Earth", OrbitalConstants.GM_EARTH / OrbitalConstants.G, OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M),
  JUPITER("Jupiter", OrbitalConstants.GM_JUPITER / OrbitalConstants.G, 71_492_000.0),
  SUN("Sun", AstroConstants.SOLAR_MASS_KG, AstroConstants.SOLAR_RADIUS_M),
  NEUTRON_STAR("1.4 M☉ NS", 1.4 * AstroConstants.SOLAR_MASS_KG, 12_000.0),
  SGR_A_STAR("Sgr A*", 4.154e6 * AstroConstants.SOLAR_MASS_KG, 1.227e10),
  M87_STAR("M87*", 6.5e9 * AstroConstants.SOLAR_MASS_KG, 1.92e13),
}

data class SchwarzschildRadiusEval(
  val massSolar: Double,
  val schwarzschildRadiusM: Double,
  val photonSphereM: Double,
  val iscoM: Double,
  val hawkingTempK: Double,
  val surfaceGravityMps2: Double,
  val comparisonName: String,
  val physicalRadiusM: Double,
  val compactnessRsOverR: Double,
  val comparisons: List<Triple<String, Double, Double>>, // (name, log10(rs), log10(R_phys))
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class BlackHoleEval(
  val massSolar: Double,
  val schwarzschildRadiusKm: Double,
  val photonSphereKm: Double,
  val iscoKm: Double,
  val hawkingTempK: Double,
  val surfaceGravityMps2: Double,
  val probeRadiusInRs: Double,
  val probeClockRate: Double,
  val orbitalPeriodAtProbeS: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class EventHorizonEval(
  val massSolar: Double,
  val schwarzschildRadiusKm: Double,
  val probeRadiusInRs: Double,
  val tortoiseRStarInRs: Double,
  val schwarzschildSlopeDtDr: Double,
  val kretschmannAtProbeNorm: Double, // normalized to value at r = r_s (12 / r^6)
  val kretschmannAtHorizon: Double,
  val ingoingConeCurve: List<Pair<Double, Double>>, // (r/r_s, slope)
  val kretschmannCurve: List<Pair<Double, Double>>, // (r/r_s, log10(K/K_h))
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class NeutronStarEval(
  val massSolar: Double,
  val radiusKm: Double,
  val compactnessGMOverRc2: Double,
  val surfaceGravityMps2: Double,
  val surfaceRedshiftZ: Double,
  val escapeSpeedFractionC: Double,
  val densityToNuclear: Double,
  val satisfiesBuchdahl: Boolean,
  val schwarzschildRadiusKm: Double,
  val massRadiusCurve: List<Triple<Double, Double, Boolean>>, // (R_km, M_max_solar_buchdahl, valid)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

enum class GwPolarization(val label: String) {
  PLUS("Plus (+)"),
  CROSS("Cross (×)"),
  INSPIRAL_CHIRP("Inspiral Chirp"),
}

data class GravWaveEval(
  val polarization: GwPolarization,
  val amplitude1e21: Double,
  val frequencyHz: Double,
  val chirpMassSolar: Double,
  val phaseRad: Double,
  val ringPoints: List<Pair<Double, Double>>, // distorted circle coords
  val waveformPoints: List<Pair<Double, Double>>, // (t, h in 1e-21)
  val visualAmplification: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

enum class CosmologyModelPreset(val label: String, val params: CosmologyParams) {
  PLANCK_LCDM("Flat ΛCDM", CosmologyParams.PLANCK_FLAT_LCDM),
  EINSTEIN_DE_SITTER("Matter Only (EdS)", CosmologyParams.EINSTEIN_DE_SITTER),
  EMPTY_MILNE("Empty Milne", CosmologyParams.EMPTY_MILNE),
}

data class CosmologyExpansionEval(
  val preset: CosmologyModelPreset,
  val redshiftZ: Double,
  val scaleFactorA: Double,
  val hubbleKmSPerMpc: Double,
  val ageGyr: Double,
  val lookbackGyr: Double,
  val comovingDistMpc: Double,
  val properDistAtEmissionMpc: Double,
  val lightTravelDistMpc: Double,
  val cmbTempK: Double,
  val decelerationQ: Double,
  val timesGyr: List<Double>,
  val scaleFactors: List<Double>,
  val hubbleCurve: List<Double>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class DarkEnergyCompareEval(
  val omegaLambda: Double,
  val omegaM: Double,
  val transitionRedshiftZ: Double?, // where q(z) = 0
  val currentQ0: Double,
  val ageLcdmGyr: Double,
  val ageEdSGyr: Double,
  val lcdmCurve: List<Pair<Double, Double>>, // (tGyr, a)
  val matterOnlyCurve: List<Pair<Double, Double>>,
  val milneCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

/**
 * Pure Kotlin/JVM stateless facade for **`G51–G60` & `G62`** (general relativity, curved spacetime,
 * gravitational time dilation, lensing, Schwarzschild/black holes/horizons, neutron stars,
 * gravitational waves, cosmology, and dark energy).
 * Strictly reuses EF-13 [RelativityEngine], EF-20 [AstrophysicsEngine]/[CosmologyEngine],
 * and EF-2 [PhysicalConstants].
 */
object GravitationRelativityCosmosFacade {

  private const val ARCSEC_PER_RAD = 206_264.806_247_096_36

  // ---- G51: General relativity fundamentals ----
  fun evaluateGrFundamentals(
    massSolar: Double = 1.0,
    radiusInRs: Double = 6.0,
  ): MechanicsResult<GrFundamentalsEval> {
    if (!massSolar.isFinite() || massSolar <= 0.0 || !radiusInRs.isFinite() || radiusInRs <= 1.05) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Require M > 0 and r > 1.05 r_s"))
    }
    val massKg = massSolar * AstroConstants.SOLAR_MASS_KG
    val diag = when (val r = RelativityEngine.schwarzschildDiagnostics(massKg)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    val rM = diag.schwarzschildRadiusM * radiusInRs
    val gTt = 1.0 - 1.0 / radiusInRs
    val gRr = -1.0 / gTt
    val zRes = when (val r = RelativityEngine.gravitationalTimeDilationAndRedshift(massKg, rM)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    val lens = when (val r = RelativityEngine.gravitationalLensing(massKg, max(rM, 1.6 * diag.schwarzschildRadiusM))) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    val gNewt = PhysicalConstants.GRAVITATIONAL_CONSTANT_G * massKg / (rM * rM)
    val curve = (0..28).map { k ->
      val ratio = 1.2 + 18.8 * k / 28.0
      ratio to (1.0 - 1.0 / ratio)
    }
    val weakCurve = (0..28).map { k ->
      val ratio = 1.2 + 18.8 * k / 28.0
      ratio to (1.0 - 0.5 / ratio) // sqrt(1-rs/r) ~ 1 - rs/(2r)
    }
    return MechanicsResult.Ok(
      GrFundamentalsEval(
        massSolar = massSolar,
        radiusInRs = radiusInRs,
        gTt = gTt,
        gRr = gRr,
        clockRateFactor = 1.0 / zRes.tauObserverOverTauEmitter,
        weakFieldClockApprox = 1.0 - zRes.weakFieldApproxZ,
        equivalenceAccelMPerS2 = gNewt,
        lightDeflectionArcsec = lens.deflectionAngleRad * ARCSEC_PER_RAD,
        gTtCurve = curve,
        newtonianPotentialCurve = weakCurve,
        scopeNote = "Reuses EF-13 exact exterior Schwarzschild metric (g_tt = 1−r_s/r, g_rr = −(1−r_s/r)⁻¹) and weak-field lensing. Illustrates equivalence principle & spacetime curvature; NOT a full Einstein-equation PDE solver.",
      ),
    )
  }

  // ---- G52: Curved spacetime ----
  fun evaluateCurvedSpacetime(
    massSolar: Double = 10.0,
    queryRadiusInRs: Double = 3.0,
    angularMomentumDim: Double = 2.0,
  ): MechanicsResult<CurvedSpacetimeEval> {
    if (!massSolar.isFinite() || massSolar <= 0.0 || !queryRadiusInRs.isFinite() || queryRadiusInRs <= 1.05 ||
      !angularMomentumDim.isFinite() || angularMomentumDim !in 1.0..4.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Require M > 0, r > 1.05 r_s, L̃ in [1, 4]"))
    }
    val diag = when (val r = RelativityEngine.schwarzschildDiagnostics(massSolar * AstroConstants.SOLAR_MASS_KG)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    val flamm = (0..36).map { k ->
      val ratio = 1.0 + 11.0 * k / 36.0
      ratio to (2.0 * sqrt((ratio - 1.0).coerceAtLeast(0.0))) // z/r_s = 2√(r/r_s - 1)
    }
    val eff = (0..40).map { k ->
      val ratio = 1.2 + 12.8 * k / 40.0
      val u = 1.0 / ratio
      val l2 = angularMomentumDim * angularMomentumDim
      // Dimensionless Schwarzschild effective potential: V_eff = (1 - 1/x)(1 + L̃²/x²)
      val vEff = (1.0 - u) * (1.0 + l2 * u * u)
      ratio to vEff
    }
    return MechanicsResult.Ok(
      CurvedSpacetimeEval(
        massSolar = massSolar,
        schwarzschildRadiusKm = diag.schwarzschildRadiusM / 1000.0,
        queryRadiusInRs = queryRadiusInRs,
        properToCoordFactor = 1.0 / sqrt(1.0 - 1.0 / queryRadiusInRs),
        angularMomentumDim = angularMomentumDim,
        flammProfile = flamm,
        effectivePotentialCurve = eff,
        scopeNote = "Flamm's paraboloid z(r) = 2√[r_s(r−r_s)] represents ONLY the constant-t equatorial spatial slice, NOT full 4D spacetime curvature. Radial potential curve shows stable/unstable Schwarzschild orbits (ISCO at 3 r_s).",
      ),
    )
  }

  // ---- G53: Gravitational time dilation ----
  fun evaluateGravitationalTimeDilation(
    preset: CompactBodyPreset = CompactBodyPreset.EARTH,
    emitterAltScale: Double = 1.0, // multiplier on physical radius (for BH, multiplier on r_s)
    orbitSpeedKmS: Double = 3.874, // GPS default for SR kinematic comparison
  ): MechanicsResult<GravTimeDilationEval> {
    if (!emitterAltScale.isFinite() || emitterAltScale <= 0.0 || !orbitSpeedKmS.isFinite() || orbitSpeedKmS < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Positive radius scale and speed >= 0 required"))
    }
    val diag = when (val r = RelativityEngine.schwarzschildDiagnostics(preset.massKg)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    val rs = diag.schwarzschildRadiusM
    val rBase = max(preset.physicalRadiusM, rs * 1.05)
    val rEmit = rBase * emitterAltScale
    if (rEmit <= rs) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Emitter radius must lie strictly outside event horizon r_s = ${String.format("%.2e", rs)} m"))
    }
    val zRes = when (val r = RelativityEngine.gravitationalTimeDilationAndRedshift(preset.massKg, rEmit)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    // Special-relativistic kinematic clock rate comparison via EF-13
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val beta = (orbitSpeedKmS * 1000.0 / c).coerceIn(0.0, 0.99)
    val sr = when (val r = RelativityEngine.timeDilationAndLengthContraction(properTimeS = 1.0, properLengthM = 1.0, beta = beta)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    val grDriftUsDay = ((1.0 / zRes.tauObserverOverTauEmitter) - 1.0) * OrbitalConstants.DAY_S * 1e6
    val srDriftUsDay = ((1.0 / sr.gamma) - 1.0) * OrbitalConstants.DAY_S * 1e6
    val minRatio = max(1.05, rs / rBase * 1.05)
    val curve = (0..32).map { k ->
      val ratio = minRatio + (6.0 - minRatio).coerceAtLeast(1.0) * k / 32.0
      val ri = rBase * ratio
      ratio to sqrt((1.0 - rs / ri).coerceAtLeast(0.0))
    }
    return MechanicsResult.Ok(
      GravTimeDilationEval(
        bodyLabel = preset.label,
        massKg = preset.massKg,
        schwarzschildRadiusM = rs,
        emitterRadiusM = rEmit,
        observerRadiusM = Double.POSITIVE_INFINITY,
        tauObsOverTauEmit = zRes.tauObserverOverTauEmitter,
        redshiftZ = zRes.redshiftZ,
        weakFieldZ = zRes.weakFieldApproxZ,
        weakFieldValid = zRes.weakFieldValid,
        grDriftUsPerDay = grDriftUsDay,
        srKinematicDriftUsPerDay = srDriftUsDay,
        netDriftUsPerDay = grDriftUsDay + srDriftUsDay,
        rateCurve = curve,
        scopeNote = "Exact static Schwarzschild gravitational time dilation (EF-13) compared against SR kinematic slowdown (γ⁻¹) for a moving clock. Strictly restricted to r > r_s.",
      ),
    )
  }

  // ---- G54: Gravitational lensing ----
  fun evaluateGravitationalLensing(
    lensMassSolar: Double = 1.0e11,
    impactParamInRs: Double = 1.0e5,
    sourceOffsetBetaNorm: Double = 0.45,
  ): MechanicsResult<GravLensingEval> {
    if (!lensMassSolar.isFinite() || lensMassSolar <= 0.0 ||
      !impactParamInRs.isFinite() || impactParamInRs <= 1.55 ||
      !sourceOffsetBetaNorm.isFinite() || sourceOffsetBetaNorm !in 0.05..2.5
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Require M > 0, b > 1.55 r_s, and source offset β/θ_E in [0.05, 2.5]"))
    }
    val massKg = lensMassSolar * AstroConstants.SOLAR_MASS_KG
    val diag = when (val r = RelativityEngine.schwarzschildDiagnostics(massKg)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    val bM = diag.schwarzschildRadiusM * impactParamInRs
    val dL = 1.0e9 * AstroConstants.PARSEC_M // 1 Gpc illustrative cosmological lens
    val dLS = 1.0e9 * AstroConstants.PARSEC_M
    val lens = when (val r = RelativityEngine.gravitationalLensing(massKg, bM, dL, dLS)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    val u = sourceOffsetBetaNorm
    val sq = sqrt(u * u + 4.0)
    val tPlus = 0.5 * (u + sq)
    val tMinus = 0.5 * (u - sq)
    val baseMag = (u * u + 2.0) / (u * sq)
    val mPlus = 0.5 * (baseMag + 1.0)
    val mMinus = 0.5 * (baseMag - 1.0)
    return MechanicsResult.Ok(
      GravLensingEval(
        lensMassSolar = lensMassSolar,
        impactParamInRs = impactParamInRs,
        deflectionArcsec = lens.deflectionAngleRad * ARCSEC_PER_RAD,
        einsteinAngleArcsec = (lens.einsteinRadiusRad ?: 0.0) * ARCSEC_PER_RAD,
        sourceOffsetBetaNorm = u,
        imagePlusNorm = tPlus,
        imageMinusNorm = tMinus,
        magnificationPlus = mPlus,
        magnificationMinus = mMinus,
        totalMagnification = baseMag,
        weakFieldValid = lens.weakFieldValid,
        scopeNote = "Weak-field point-mass thin-lens approximation via EF-13 (α = 4GM/c²b, θ± = ½[β ± √(β²+4θ_E²)]). Illustrative D_L = D_LS = 1 Gpc. NOT strong-field GR ray tracing.",
      ),
    )
  }

  // ---- G55: Schwarzschild radius ----
  fun evaluateSchwarzschildRadius(
    preset: CompactBodyPreset = CompactBodyPreset.SUN,
    log10MassSolar: Double = log10(preset.massKg / AstroConstants.SOLAR_MASS_KG),
  ): MechanicsResult<SchwarzschildRadiusEval> {
    if (!log10MassSolar.isFinite() || log10MassSolar !in -8.0..12.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("log10(M/M☉) must lie in [-8, 12]"))
    }
    val mKg = 10.0.pow(log10MassSolar) * AstroConstants.SOLAR_MASS_KG
    val diag = when (val r = RelativityEngine.schwarzschildDiagnostics(mKg)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    val comps = CompactBodyPreset.entries.map { p ->
      val pDiag = (RelativityEngine.schwarzschildDiagnostics(p.massKg) as RelativityResult.Ok).value
      Triple(p.label, kotlin.math.log10(pDiag.schwarzschildRadiusM), kotlin.math.log10(p.physicalRadiusM))
    }
    return MechanicsResult.Ok(
      SchwarzschildRadiusEval(
        massSolar = 10.0.pow(log10MassSolar),
        schwarzschildRadiusM = diag.schwarzschildRadiusM,
        photonSphereM = diag.photonSphereRadiusM,
        iscoM = diag.iscoRadiusM,
        hawkingTempK = diag.hawkingTemperatureK,
        surfaceGravityMps2 = diag.surfaceGravityMps2,
        comparisonName = preset.label,
        physicalRadiusM = preset.physicalRadiusM,
        compactnessRsOverR = diag.schwarzschildRadiusM / preset.physicalRadiusM,
        comparisons = comps,
        scopeNote = "Exact non-rotating Schwarzschild radius r_s = 2GM/c² (EF-13). Distinct from a star or planet's physical radius unless compressed inside r_s.",
      ),
    )
  }

  // ---- G56: Black holes ----
  fun evaluateBlackHole(
    log10MassSolar: Double = 1.0,
    probeRadiusInRs: Double = 4.0,
  ): MechanicsResult<BlackHoleEval> {
    if (!log10MassSolar.isFinite() || log10MassSolar !in 0.3..10.5 || !probeRadiusInRs.isFinite() || probeRadiusInRs !in 1.1..15.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("log10(M/M☉) in [0.3, 10.5] and r/r_s in [1.1, 15] required"))
    }
    val mKg = 10.0.pow(log10MassSolar) * AstroConstants.SOLAR_MASS_KG
    val diag = when (val r = RelativityEngine.schwarzschildDiagnostics(mKg)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    val rM = diag.schwarzschildRadiusM * probeRadiusInRs
    val zRes = (RelativityEngine.gravitationalTimeDilationAndRedshift(mKg, rM) as RelativityResult.Ok).value
    val mu = PhysicalConstants.GRAVITATIONAL_CONSTANT_G * mKg
    val tOrb = 2.0 * PI * sqrt((rM * rM * rM) / mu)
    return MechanicsResult.Ok(
      BlackHoleEval(
        massSolar = 10.0.pow(log10MassSolar),
        schwarzschildRadiusKm = diag.schwarzschildRadiusM / 1000.0,
        photonSphereKm = diag.photonSphereRadiusM / 1000.0,
        iscoKm = diag.iscoRadiusM / 1000.0,
        hawkingTempK = diag.hawkingTemperatureK,
        surfaceGravityMps2 = diag.surfaceGravityMps2,
        probeRadiusInRs = probeRadiusInRs,
        probeClockRate = 1.0 / zRes.tauObserverOverTauEmitter,
        orbitalPeriodAtProbeS = tOrb,
        scopeNote = "Non-rotating, uncharged Schwarzschild black hole (EF-13). Accretion disc & lensing arcs are conceptual schematics, NOT MHD or Kerr spin simulations.",
      ),
    )
  }

  // ---- G57: Event horizons ----
  fun evaluateEventHorizon(
    massSolar: Double = 10.0,
    probeRadiusInRs: Double = 2.2,
  ): MechanicsResult<EventHorizonEval> {
    if (!massSolar.isFinite() || massSolar <= 0.0 || !probeRadiusInRs.isFinite() || probeRadiusInRs !in 1.05..8.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Require M > 0 and probe r/r_s in [1.05, 8.0]"))
    }
    val diag = when (val r = RelativityEngine.schwarzschildDiagnostics(massSolar * AstroConstants.SOLAR_MASS_KG)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.toString()))
    }
    val rs = diag.schwarzschildRadiusM
    val rStarNorm = probeRadiusInRs + ln(probeRadiusInRs - 1.0)
    val slope = 1.0 / (1.0 - 1.0 / probeRadiusInRs) // c * dt/dr for outgoing null ray
    val kAtHorizon = 12.0 / (rs * rs * rs * rs)
    val kProbeNorm = 1.0 / probeRadiusInRs.pow(6.0)
    val coneCurve = (0..32).map { k ->
      val ratio = 1.08 + 4.92 * k / 32.0
      ratio to (1.0 / (1.0 - 1.0 / ratio)).coerceAtMost(15.0)
    }
    val kCurve = (0..32).map { k ->
      val ratio = 0.35 + 3.65 * k / 32.0
      ratio to kotlin.math.log10(1.0 / ratio.pow(6.0))
    }
    return MechanicsResult.Ok(
      EventHorizonEval(
        massSolar = massSolar,
        schwarzschildRadiusKm = rs / 1000.0,
        probeRadiusInRs = probeRadiusInRs,
        tortoiseRStarInRs = rStarNorm,
        schwarzschildSlopeDtDr = slope,
        kretschmannAtProbeNorm = kProbeNorm,
        kretschmannAtHorizon = kAtHorizon,
        ingoingConeCurve = coneCurve,
        kretschmannCurve = kCurve,
        scopeNote = "The horizon r = r_s is a causal one-way boundary, NOT a physical wall. Kretschmann scalar K = 12 r_s²/r⁶ stays finite at r_s (coordinate singularity only) and diverges at r = 0.",
      ),
    )
  }

  // ---- G58: Neutron stars ----
  fun evaluateNeutronStar(
    massSolar: Double = 1.4,
    radiusKm: Double = 12.0,
  ): MechanicsResult<NeutronStarEval> {
    if (!massSolar.isFinite() || massSolar !in 0.5..3.0 || !radiusKm.isFinite() || radiusKm !in 6.0..20.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Mass in [0.5, 3.0] M☉ and radius in [6, 20] km required"))
    }
    val mKg = massSolar * AstroConstants.SOLAR_MASS_KG
    val rM = radiusKm * 1000.0
    val est = when (val r = AstrophysicsEngine.neutronStarEstimate(mKg, rM)) {
      is AstroResult.Ok -> r.value
      is AstroResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.message))
    }
    val zRes = (RelativityEngine.gravitationalTimeDilationAndRedshift(mKg, rM) as RelativityResult.Ok).value
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val g = PhysicalConstants.GRAVITATIONAL_CONSTANT_G
    val curve = (0..24).map { k ->
      val rk = 6.0 + 14.0 * k / 24.0
      val mMaxBuchdahl = ((4.0 / 9.0) * (rk * 1000.0) * c * c / g) / AstroConstants.SOLAR_MASS_KG
      Triple(rk, mMaxBuchdahl, radiusKm <= rk && est.satisfiesBuchdahlBound)
    }
    return MechanicsResult.Ok(
      NeutronStarEval(
        massSolar = massSolar,
        radiusKm = radiusKm,
        compactnessGMOverRc2 = est.compactnessRsOver2R,
        surfaceGravityMps2 = est.surfaceGravityMps2,
        surfaceRedshiftZ = zRes.redshiftZ,
        escapeSpeedFractionC = est.newtonianEscapeSpeedFractionC,
        densityToNuclear = est.ratioToNuclearSaturation,
        satisfiesBuchdahl = est.satisfiesBuchdahlBound,
        schwarzschildRadiusKm = est.schwarzschild.schwarzschildRadiusM / 1000.0,
        massRadiusCurve = curve,
        scopeNote = "Reuses EF-20 neutronStarEstimate + EF-13 Schwarzschild redshift. Buchdahl bound GM/Rc² < 4/9 shown as idealized ceiling; NOT a relativistic TOV nuclear-EOS solver.",
      ),
    )
  }

  // ---- G59: Gravitational waves ----
  fun evaluateGravitationalWaves(
    polarization: GwPolarization = GwPolarization.PLUS,
    amplitude1e21: Double = 1.2,
    frequencyHz: Double = 2.0,
    chirpMassSolar: Double = 28.0,
    phaseFraction: Double = 0.25,
  ): MechanicsResult<GravWaveEval> {
    if (!amplitude1e21.isFinite() || amplitude1e21 !in 0.2..4.0 || !frequencyHz.isFinite() || frequencyHz !in 0.5..5.0 ||
      !chirpMassSolar.isFinite() || chirpMassSolar !in 5.0..60.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Invalid gravitational-wave parameters"))
    }
    val phaseRad = phaseFraction.coerceIn(0.0, 1.0) * 2.0 * PI * 2.0
    val visAmp = 0.14 * amplitude1e21.coerceIn(0.2, 3.0) // huge visual amplification explicitly disclosed
    val hPlus: Double
    val hCross: Double
    val waveform = (0..96).map { i ->
      val u = i / 96.0 // normalized time [0, 1]
      val h = when (polarization) {
        GwPolarization.PLUS, GwPolarization.CROSS -> amplitude1e21 * sin(2.0 * PI * frequencyHz * u)
        GwPolarization.INSPIRAL_CHIRP -> {
          val tau = (1.0 - 0.92 * u).coerceAtLeast(0.04)
          val amp = (amplitude1e21 * 0.45) * tau.pow(-0.25)
          val phi = 2.0 * PI * frequencyHz * (chirpMassSolar / 28.0).pow(0.4) * (1.0 - tau.pow(0.625)) * 4.5
          (amp * sin(phi)).coerceIn(-4.5, 4.5)
        }
      }
      u to h
    }
    val curH = waveform[(waveform.lastIndex * phaseFraction.coerceIn(0.0, 1.0)).toInt().coerceIn(0, waveform.lastIndex)].second
    val scaled = (curH / max(0.2, amplitude1e21)) * visAmp
    hPlus = if (polarization == GwPolarization.CROSS) 0.0 else scaled
    hCross = if (polarization == GwPolarization.CROSS) scaled else 0.0

    val ring = (0 until 16).map { i ->
      val th = 2.0 * PI * i / 16.0
      val x0 = cos(th); val y0 = sin(th)
      val x = (1.0 + 0.5 * hPlus) * x0 + 0.5 * hCross * y0
      val y = 0.5 * hCross * x0 + (1.0 - 0.5 * hPlus) * y0
      x to y
    }
    return MechanicsResult.Ok(
      GravWaveEval(
        polarization = polarization,
        amplitude1e21 = amplitude1e21,
        frequencyHz = frequencyHz,
        chirpMassSolar = chirpMassSolar,
        phaseRad = phaseRad,
        ringPoints = ring,
        waveformPoints = waveform,
        visualAmplification = visAmp / (amplitude1e21 * 1e-21),
        scopeNote = "Pedagogical transverse-traceless strain (h₊, h_×) on a ring of 16 free test particles. Strain displayed in units of 10⁻²¹ with explicit visual amplification factor; chirp envelope follows leading-order Newtonian inspiral scaling.",
      ),
    )
  }

  // ---- G60: Cosmological expansion ----
  fun evaluateCosmologicalExpansion(
    preset: CosmologyModelPreset = CosmologyModelPreset.PLANCK_LCDM,
    redshiftZ: Double = 1.5,
  ): MechanicsResult<CosmologyExpansionEval> {
    if (!redshiftZ.isFinite() || redshiftZ !in 0.0..10.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Redshift z must lie in [0, 10]"))
    }
    val params = preset.params
    val a = (CosmologyEngine.scaleFactorFromRedshift(redshiftZ) as CosmologyResult.Ok).value
    val dist = when (val r = CosmologyEngine.distancesAtRedshift(params, redshiftZ)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.message))
    }
    val times = when (val r = CosmologyEngine.cosmicTimeSummary(params, redshiftZ)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.message))
    }
    val diag = when (val r = CosmologyEngine.friedmannDiagnostics(params, a)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.message))
    }
    val cmb = when (val r = CosmologyEngine.cmbAtRedshift(params, redshiftZ)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.message))
    }
    val hist = when (val r = CosmologyEngine.integrateExpansionHistory(params, aStart = 0.08, tStartGyr = 0.5, tEndGyr = 16.0)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.message))
    }
    val cMpcPerGyr = (PhysicalConstants.SPEED_OF_LIGHT_C * AstroConstants.GYR_S) / AstroConstants.MEGAPARSEC_M
    val lightTravelMpc = times.lookbackTimeGyr * cMpcPerGyr
    val tArr = hist.copyTimesGyr()
    val aArr = hist.copyScaleFactors()
    val hArr = hist.copyHubbleKmSPerMpc()
    val stride = max(1, tArr.size / 48)
    val tList = mutableListOf<Double>(); val aList = mutableListOf<Double>(); val hList = mutableListOf<Double>()
    for (i in tArr.indices step stride) {
      tList.add(tArr[i]); aList.add(aArr[i]); hList.add(hArr[i])
    }
    return MechanicsResult.Ok(
      CosmologyExpansionEval(
        preset = preset,
        redshiftZ = redshiftZ,
        scaleFactorA = a,
        hubbleKmSPerMpc = diag.hubbleKmSPerMpc,
        ageGyr = times.ageAtZ0Gyr,
        lookbackGyr = times.lookbackTimeGyr,
        comovingDistMpc = dist.comovingDistanceMpc,
        properDistAtEmissionMpc = a * dist.comovingDistanceMpc,
        lightTravelDistMpc = lightTravelMpc,
        cmbTempK = cmb.temperatureK,
        decelerationQ = diag.decelerationParameterQ,
        timesGyr = tList,
        scaleFactors = aList,
        hubbleCurve = hList,
        scopeNote = "Homogeneous isotropic FLRW model via EF-20 CosmologyEngine (${preset.label}). Distinguishes comoving D_C, proper D_p(t_e) = a·D_C, and light-travel distance c·t_L. Expansion stretches metric space itself.",
      ),
    )
  }

  // ---- G62: Dark energy and cosmic expansion ----
  fun evaluateDarkEnergyCompare(
    omegaLambda: Double = 0.685,
  ): MechanicsResult<DarkEnergyCompareEval> {
    if (!omegaLambda.isFinite() || omegaLambda !in 0.0..0.90) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Ω_Λ must lie in [0.0, 0.90]"))
    }
    val omegaM = (1.0 - omegaLambda - 9.2e-5).coerceAtLeast(0.05)
    val pLcdm = CosmologyParams(h0KmSPerMpc = 67.4, omegaM = omegaM, omegaR = 9.2e-5, omegaLambda = omegaLambda)
    val hLcdm = when (val r = CosmologyEngine.integrateExpansionHistory(pLcdm, aStart = 0.1, tStartGyr = 0.6, tEndGyr = 20.0)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.message))
    }
    val hEds = when (val r = CosmologyEngine.integrateExpansionHistory(CosmologyParams.EINSTEIN_DE_SITTER, aStart = 0.1, tStartGyr = 0.6, tEndGyr = 20.0)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.message))
    }
    val hMilne = when (val r = CosmologyEngine.integrateExpansionHistory(CosmologyParams.EMPTY_MILNE, aStart = 0.1, tStartGyr = 0.6, tEndGyr = 20.0)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return MechanicsResult.Err(MechanicsFailure.InvalidInput(r.failure.message))
    }
    fun pairList(t: DoubleArray, a: DoubleArray): List<Pair<Double, Double>> {
      val st = max(1, t.size / 48)
      return t.indices.step(st).map { i -> t[i] to a[i] }
    }
    val q0 = (CosmologyEngine.decelerationParameterQ(pLcdm, 0.0) as CosmologyResult.Ok).value
    val zAcc = if (omegaLambda > 0.0 && omegaM > 0.0 && (2.0 * omegaLambda / omegaM) > 1.0) {
      (2.0 * omegaLambda / omegaM).pow(1.0 / 3.0) - 1.0
    } else null
    val ageLcdm = (CosmologyEngine.ageOfUniverseGyr(pLcdm) as CosmologyResult.Ok).value
    val ageEds = (CosmologyEngine.ageOfUniverseGyr(CosmologyParams.EINSTEIN_DE_SITTER) as CosmologyResult.Ok).value
    return MechanicsResult.Ok(
      DarkEnergyCompareEval(
        omegaLambda = omegaLambda,
        omegaM = omegaM,
        transitionRedshiftZ = zAcc,
        currentQ0 = q0,
        ageLcdmGyr = ageLcdm,
        ageEdSGyr = ageEds,
        lcdmCurve = pairList(hLcdm.copyTimesGyr(), hLcdm.copyScaleFactors()),
        matterOnlyCurve = pairList(hEds.copyTimesGyr(), hEds.copyScaleFactors()),
        milneCurve = pairList(hMilne.copyTimesGyr(), hMilne.copyScaleFactors()),
        scopeNote = "Compares flat ΛCDM (w = −1 cosmological constant) vs matter-only EdS vs empty Milne via EF-20. Dark energy drives late-time acceleration (q < 0) and is distinct from gravitating dark matter. Alternative dark-energy models exist.",
      ),
    )
  }
}
