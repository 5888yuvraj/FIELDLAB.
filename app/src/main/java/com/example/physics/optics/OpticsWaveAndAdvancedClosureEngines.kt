package com.example.physics.optics

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.SpecialFunctions
import com.example.physics.math.Complex
import com.example.physics.metamaterials.ConstitutiveResponse
import com.example.physics.metamaterials.DrudeParams
import com.example.physics.metamaterials.HomogenizationCheck
import com.example.physics.metamaterials.LayerSpec
import com.example.physics.metamaterials.MetamaterialResult
import com.example.physics.metamaterials.MetamaterialsEngine
import com.example.physics.metamaterials.NegativeRefractionResult
import com.example.physics.metamaterials.SplitRingPermeabilityParams
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM engines closing **Branch O — Groups O-C & O-D** remaining concepts:
 * `O41`, `O48`, `O51`, `O52`, `O56`, `O57`, `O58`, `O62`, `O63`, `O64`, `O65`, `O66`, `O85`, `O86`.
 *
 * Reuses accepted engines: [FresnelDiffractionEngine], [FraunhoferDiffractionEngine],
 * [CoherentSourcesEngine], [SpecialFunctions.besselJ1], [MetamaterialsEngine], [Complex],
 * and [PhysicalConstants].
 */

// --- O41: Interference of light (preserved COMPLETE) ---
data class InterferenceParams(
  val intensity1: Double = 1.0,
  val intensity2: Double = 1.0,
  val phaseDifferenceDeg: Double = 60.0,
)

data class InterferenceResult(
  val iMax: Double,
  val iMin: Double,
  val iResultant: Double,
  val visibility: Double,
  val conditionLabel: String,
  val phaseCurve: List<Pair<Double, Double>>,
)

object InterferenceSuperpositionEngine {
  fun solve(params: InterferenceParams): InterferenceResult {
    val i1 = if (params.intensity1.isFinite()) params.intensity1.coerceIn(0.05, 4.0) else 1.0
    val i2 = if (params.intensity2.isFinite()) params.intensity2.coerceIn(0.05, 4.0) else 1.0
    val dDeg = if (params.phaseDifferenceDeg.isFinite()) params.phaseDifferenceDeg.coerceIn(-360.0, 360.0) else 60.0
    val dRad = dDeg * PI / 180.0
    val cross = 2.0 * sqrt(i1 * i2)
    val iMax = i1 + i2 + cross
    val iMin = (i1 + i2 - cross).coerceAtLeast(0.0)
    val iRes = (i1 + i2 + cross * cos(dRad)).coerceAtLeast(0.0)
    val vis = if (iMax + iMin > 1e-12) (iMax - iMin) / (iMax + iMin) else 0.0
    val c = cos(dRad)
    val cond = when {
      c > 0.95 -> "Constructive"
      c < -0.95 -> "Destructive"
      else -> "Intermediate"
    }
    val curve = (-180..180 step 4).map { a ->
      a.toDouble() to (i1 + i2 + cross * cos(a * PI / 180.0)) / iMax
    }
    return InterferenceResult(iMax, iMin, iRes, vis, cond, curve)
  }
}

// --- O48: Diffraction of light (domain-aligned Fresnel/Fraunhofer intersection) ---
data class DiffractionApertureParams(
  val apertureWidthMm: Double = 0.45,
  val wavelengthNm: Double = 550.0,
  val screenDistanceM: Double = 0.40,
)

data class DiffractionApertureResult(
  val effectiveApertureMm: Double,
  val effectiveWavelengthNm: Double,
  val effectiveDistanceM: Double,
  val fresnel: FresnelResult,
  val fraunhofer: FraunhoferResult,
  val spreadAngleDeg: Double,
  val regimeLabel: String,
  val isNearFieldActive: Boolean,
  val activeProfile: List<Pair<Double, Double>>,
)

object DiffractionApertureEngine {
  // Intersection of FresnelDiffractionEngine ([0.2, 5.0] mm, [0.02, 5.0] m)
  // and FraunhoferDiffractionEngine ([0.04, 1.0] mm, [0.2, 6.0] m).
  const val MIN_APERTURE_MM = 0.20
  const val MAX_APERTURE_MM = 1.00
  const val MIN_DISTANCE_M = 0.20
  const val MAX_DISTANCE_M = 5.00
  const val MIN_WAVELENGTH_NM = 380.0
  const val MAX_WAVELENGTH_NM = 750.0

  fun solve(params: DiffractionApertureParams): DiffractionApertureResult {
    val aMm = if (params.apertureWidthMm.isFinite()) params.apertureWidthMm.coerceIn(MIN_APERTURE_MM, MAX_APERTURE_MM) else 0.45
    val wlNm = if (params.wavelengthNm.isFinite()) params.wavelengthNm.coerceIn(MIN_WAVELENGTH_NM, MAX_WAVELENGTH_NM) else 550.0
    val lM = if (params.screenDistanceM.isFinite()) params.screenDistanceM.coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M) else 0.40
    val fr = FresnelDiffractionEngine.solve(FresnelParams(aMm, wlNm, lM))
    val fh = FraunhoferDiffractionEngine.solve(FraunhoferParams(aMm, wlNm, lM))
    val spread = asin((wlNm * 1e-9 / (aMm * 1e-3)).coerceAtMost(1.0)) * 180.0 / PI
    val nearField = fr.fresnelNumber > 0.5
    val active = if (nearField) {
      fr.radialProfile.mapIndexed { i, v -> (((i / 100.0) * 2.0 - 1.0) * aMm) to v }
    } else {
      val n = (fh.intensityProfile.size - 1).coerceAtLeast(1)
      fh.intensityProfile.mapIndexed { i, v ->
        val u = ((i.toDouble() / n) * 2.0 - 1.0) * 3.2
        val thetaDeg = asin((u * wlNm * 1e-9 / (aMm * 1e-3)).coerceIn(-1.0, 1.0)) * 180.0 / PI
        thetaDeg to v
      }
    }
    return DiffractionApertureResult(
      effectiveApertureMm = aMm,
      effectiveWavelengthNm = wlNm,
      effectiveDistanceM = lM,
      fresnel = fr,
      fraunhofer = fh,
      spreadAngleDeg = spread,
      regimeLabel = fr.regimeLabel,
      isNearFieldActive = nearField,
      activeProfile = active,
    )
  }
}

// --- O51: Single-slit diffraction (physical angle axis so a and λ visibly reshape central lobe) ---
data class SingleSlitParams(
  val slitWidthMm: Double = 0.12,
  val wavelengthNm: Double = 550.0,
  val screenDistanceM: Double = 1.5,
)

data class SingleSlitResult(
  val firstMinAngleDeg: Double,
  val centralWidthMm: Double,
  val firstSecondaryRatio: Double,
  val angularWindowDeg: Double,
  val profile: List<Pair<Double, Double>>,
)

object SingleSlitDiffractionEngine {
  const val ANGULAR_WINDOW_DEG = 1.5

  fun solve(params: SingleSlitParams): SingleSlitResult {
    val aM = (if (params.slitWidthMm.isFinite()) params.slitWidthMm.coerceIn(0.03, 0.8) else 0.12) * 1e-3
    val wlM = (if (params.wavelengthNm.isFinite()) params.wavelengthNm.coerceIn(380.0, 750.0) else 550.0) * 1e-9
    val lM = if (params.screenDistanceM.isFinite()) params.screenDistanceM.coerceIn(0.4, 5.0) else 1.5
    val sin1 = (wlM / aM).coerceAtMost(1.0)
    val theta1Deg = asin(sin1) * 180.0 / PI
    val widthMm = 2.0 * lM * (wlM / aM) * 1000.0
    val betaSec = 1.4303 * PI
    val secRatio = (sin(betaSec) / betaSec).pow(2)
    val steps = 200
    val profile = (0..steps).map { i ->
      val thetaDeg = ((i.toDouble() / steps) * 2.0 - 1.0) * ANGULAR_WINDOW_DEG
      val beta = PI * aM * sin(thetaDeg * PI / 180.0) / wlM
      val intensity = if (abs(beta) < 1e-6) 1.0 else (sin(beta) / beta).pow(2)
      thetaDeg to intensity
    }
    return SingleSlitResult(theta1Deg, widthMm, secRatio, ANGULAR_WINDOW_DEG, profile)
  }
}

// --- O52: Double-slit diffraction (preserved COMPLETE; unused wavelengthNm removed) ---
data class DoubleSlitDiffParams(
  val slitWidthMm: Double = 0.08,
  val slitSeparationMm: Double = 0.32,
)

data class DoubleSlitDiffResult(
  val dOverARatio: Double,
  val missingOrderLabel: String,
  val profile: List<Pair<Double, Double>>,
  val envelope: List<Pair<Double, Double>>,
)

object DoubleSlitDiffractionEngine {
  fun solve(params: DoubleSlitDiffParams): DoubleSlitDiffResult {
    val aMm = if (params.slitWidthMm.isFinite()) params.slitWidthMm.coerceIn(0.03, 0.3) else 0.08
    val dMm = (if (params.slitSeparationMm.isFinite()) params.slitSeparationMm.coerceIn(0.1, 1.2) else 0.32)
      .coerceAtLeast(aMm * 1.1)
    val ratio = dMm / aMm
    val nearestInt = kotlin.math.round(ratio).toInt()
    val missing = if (abs(ratio - nearestInt) < 0.08) "m = ±$nearestInt, ±${2 * nearestInt}" else "None (non-integer d/a)"
    val profile = ArrayList<Pair<Double, Double>>(201)
    val env = ArrayList<Pair<Double, Double>>(201)
    for (i in -100..100) {
      val u = (i / 100.0) * 2.5 // u = a sinθ / λ
      val beta = PI * u
      val sinc2 = if (abs(beta) < 1e-6) 1.0 else (sin(beta) / beta).pow(2)
      val deltaHalf = PI * ratio * u
      val cos2 = cos(deltaHalf).pow(2)
      profile.add(u to (sinc2 * cos2))
      env.add(u to sinc2)
    }
    return DoubleSlitDiffResult(ratio, missing, profile, env)
  }
}

// --- O56: Polarization of light (consistent analyzer angle θ_pol across all 4 states) ---
enum class PolarizationKind(val label: String) {
  UNPOLARIZED("Unpolarized"),
  LINEAR("Linear (horizontal)"),
  CIRCULAR("Circular (LH)"),
  ELLIPTICAL("Elliptical (LH)"),
}

data class PolarizationOverviewResult(
  val kind: PolarizationKind,
  val degreeOfPolarization: Double,
  val analyzerAngleDeg: Double,
  val polarizerTransmission: Double,
  val s0: Double,
  val s1: Double,
  val s2: Double,
  val s3: Double,
  val locusPoints: List<Pair<Double, Double>>,
)

object PolarizationStateEngine {
  const val ELLIPSE_EY = 0.55
  const val ELLIPSE_DELTA_RAD = PI / 3.0

  fun solve(kind: PolarizationKind, analyzerAngleDeg: Double = 30.0): PolarizationOverviewResult {
    val deg = if (analyzerAngleDeg.isFinite()) analyzerAngleDeg.coerceIn(0.0, 180.0) else 30.0
    val a = deg * PI / 180.0
    return when (kind) {
      PolarizationKind.UNPOLARIZED -> PolarizationOverviewResult(
        kind = kind,
        degreeOfPolarization = 0.0,
        analyzerAngleDeg = deg,
        polarizerTransmission = 0.5,
        s0 = 1.0, s1 = 0.0, s2 = 0.0, s3 = 0.0,
        locusPoints = emptyList(), // Rendered as isotropic random-orientation spoke ensemble.
      )
      PolarizationKind.LINEAR -> {
        val pts = (0..72).map { i -> cos(i * 2.0 * PI / 72.0) to 0.0 }
        PolarizationOverviewResult(
          kind = kind,
          degreeOfPolarization = 1.0,
          analyzerAngleDeg = deg,
          polarizerTransmission = cos(a).pow(2),
          s0 = 1.0, s1 = 1.0, s2 = 0.0, s3 = 0.0,
          locusPoints = pts,
        )
      }
      PolarizationKind.CIRCULAR -> {
        val pts = (0..72).map { i ->
          val p = i * 2.0 * PI / 72.0
          cos(p) to cos(p + PI / 2.0)
        }
        PolarizationOverviewResult(
          kind = kind,
          degreeOfPolarization = 1.0,
          analyzerAngleDeg = deg,
          polarizerTransmission = 0.5,
          s0 = 1.0, s1 = 0.0, s2 = 0.0, s3 = 1.0,
          locusPoints = pts,
        )
      }
      PolarizationKind.ELLIPTICAL -> {
        val ex = 1.0
        val ey = ELLIPSE_EY
        val d = ELLIPSE_DELTA_RAD
        val s0 = ex * ex + ey * ey
        val s1 = (ex * ex - ey * ey) / s0
        val s2 = (2.0 * ex * ey * cos(d)) / s0
        val s3 = (2.0 * ex * ey * sin(d)) / s0
        val pts = (0..72).map { i ->
          val p = i * 2.0 * PI / 72.0
          (ex * cos(p)) to (ey * cos(p + d))
        }
        PolarizationOverviewResult(
          kind = kind,
          degreeOfPolarization = 1.0,
          analyzerAngleDeg = deg,
          polarizerTransmission = 0.5 * (1.0 + s1 * cos(2.0 * a) + s2 * sin(2.0 * a)),
          s0 = 1.0, s1 = s1, s2 = s2, s3 = s3,
          locusPoints = pts,
        )
      }
    }
  }
}

// --- O57: Malus's law (preserved COMPLETE) ---
data class MalusParams(
  val analyzerAngleDeg: Double = 35.0,
  val useMiddlePolarizer: Boolean = false,
  val middleAngleDeg: Double = 45.0,
)

data class MalusResult(
  val transmittedFraction: Double,
  val transmittedAmplitudeRatio: Double,
  val extinctionOffsetDeg: Double,
  val curve: List<Pair<Double, Double>>,
)

object MalusLawEngine {
  fun solve(params: MalusParams): MalusResult {
    val theta = if (params.analyzerAngleDeg.isFinite()) params.analyzerAngleDeg.coerceIn(0.0, 180.0) else 35.0
    val phi = if (params.middleAngleDeg.isFinite()) params.middleAngleDeg.coerceIn(0.0, 180.0) else 45.0
    val trans = if (params.useMiddlePolarizer) {
      cos(phi * PI / 180.0).pow(2) * cos((theta - phi) * PI / 180.0).pow(2)
    } else {
      cos(theta * PI / 180.0).pow(2)
    }
    val curve = (0..180 step 3).map { a ->
      val v = if (params.useMiddlePolarizer) {
        cos(phi * PI / 180.0).pow(2) * cos((a - phi) * PI / 180.0).pow(2)
      } else {
        cos(a * PI / 180.0).pow(2)
      }
      a.toDouble() to v
    }
    return MalusResult(trans, sqrt(trans), abs(theta - 90.0), curve)
  }
}

// --- O58: Brewster's law (preserved COMPLETE) ---
data class BrewsterParams(
  val n1: Double = 1.00,
  val n2: Double = 1.52,
  val incidenceAngleDeg: Double = 56.7,
)

data class BrewsterResult(
  val brewsterAngleDeg: Double,
  val refractedAtBrewsterDeg: Double,
  val rS: Double,
  val rP: Double,
  val dolpReflected: Double,
  val rsCurve: List<Pair<Double, Double>>,
  val rpCurve: List<Pair<Double, Double>>,
)

object BrewstersLawEngine {
  private fun fresnelRsRp(n1: Double, n2: Double, thetaDeg: Double): Pair<Double, Double> {
    val t1 = thetaDeg.coerceIn(0.0, 89.5) * PI / 180.0
    val sinT2 = (n1 / n2) * sin(t1)
    if (abs(sinT2) >= 1.0) return 1.0 to 1.0
    val cosT1 = cos(t1)
    val cosT2 = sqrt(1.0 - sinT2 * sinT2)
    val rs = ((n1 * cosT1 - n2 * cosT2) / (n1 * cosT1 + n2 * cosT2)).pow(2)
    val rp = ((n1 * cosT2 - n2 * cosT1) / (n1 * cosT2 + n2 * cosT1)).pow(2)
    return rs to rp
  }

  fun solve(params: BrewsterParams): BrewsterResult {
    val n1 = if (params.n1.isFinite()) params.n1.coerceIn(1.0, 2.5) else 1.0
    val n2 = if (params.n2.isFinite()) params.n2.coerceIn(1.0, 2.5) else 1.52
    val inc = if (params.incidenceAngleDeg.isFinite()) params.incidenceAngleDeg.coerceIn(0.0, 89.0) else 56.7
    val tbDeg = atan(n2 / n1) * 180.0 / PI
    val (rs, rp) = fresnelRsRp(n1, n2, inc)
    val dolp = if (rs + rp > 1e-12) abs(rs - rp) / (rs + rp) else 0.0
    val rsC = (0..88 step 2).map { a -> a.toDouble() to fresnelRsRp(n1, n2, a.toDouble()).first }
    val rpC = (0..88 step 2).map { a -> a.toDouble() to fresnelRsRp(n1, n2, a.toDouble()).second }
    return BrewsterResult(tbDeg, 90.0 - tbDeg, rs, rp, dolp, rsC, rpC)
  }
}

// --- O62: Circular and elliptical polarization (preserved COMPLETE) ---
data class EllipticalPolParams(
  val ex: Double = 1.0,
  val ey: Double = 0.7,
  val phaseDeltaDeg: Double = 90.0,
)

data class EllipticalPolResult(
  val s0: Double,
  val s1Norm: Double,
  val s2Norm: Double,
  val s3Norm: Double,
  val tiltDeg: Double,
  val ellipticityDeg: Double,
  val stateLabel: String,
  val ellipsePoints: List<Pair<Double, Double>>,
)

object EllipticalPolarizationEngine {
  fun solve(params: EllipticalPolParams): EllipticalPolResult {
    val ex = if (params.ex.isFinite()) params.ex.coerceIn(0.0, 1.5) else 1.0
    val ey = if (params.ey.isFinite()) params.ey.coerceIn(0.0, 1.5) else 0.7
    val deltaDeg = if (params.phaseDeltaDeg.isFinite()) params.phaseDeltaDeg.coerceIn(-180.0, 180.0) else 90.0
    val d = deltaDeg * PI / 180.0
    val s0 = ex * ex + ey * ey
    if (s0 < 1e-9) return EllipticalPolResult(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, "Zero / Degenerate", emptyList())
    val s1 = (ex * ex - ey * ey) / s0
    val s2 = (2.0 * ex * ey * cos(d)) / s0
    val s3 = (2.0 * ex * ey * sin(d)) / s0
    val tilt = 0.5 * atan2(s2, s1) * 180.0 / PI
    val chi = 0.5 * asin(s3.coerceIn(-1.0, 1.0)) * 180.0 / PI
    val label = when {
      abs(s3) < 0.02 -> "Linear"
      abs(s3) > 0.98 -> if (s3 > 0.0) "Circular (LH)" else "Circular (RH)"
      else -> if (s3 > 0.0) "Elliptical (LH)" else "Elliptical (RH)"
    }
    val pts = (0..72).map { i ->
      val phi = i * 2.0 * PI / 72.0
      (ex * cos(phi)) to (ey * cos(phi + d))
    }
    return EllipticalPolResult(s0, s1, s2, s3, tilt, chi, label, pts)
  }
}

// --- O63: Electromagnetic nature of light ---
data class EmLightParams(
  val eFieldVPerM: Double = 120.0,
  val mediumIndex: Double = 1.0,
)

data class EmLightResult(
  val eFieldVPerM: Double,
  val mediumIndex: Double,
  val vacuumSpeedMps: Double,
  val mediumSpeedMps: Double,
  val waveImpedanceOhm: Double,
  val bFieldNT: Double,
  val poyntingIrWPerM2: Double,
  val radiationPressurePaAbs: Double,
  val radiationPressurePaRefl: Double,
)

object EmNatureOfLightEngine {
  private const val EPS0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
  private const val MU0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0

  fun solve(params: EmLightParams): EmLightResult {
    val e0 = if (params.eFieldVPerM.isFinite()) params.eFieldVPerM.coerceIn(1.0, 5000.0) else 120.0
    val n = if (params.mediumIndex.isFinite()) params.mediumIndex.coerceIn(1.0, 2.6) else 1.0
    val c = 1.0 / sqrt(MU0 * EPS0)
    val eta0 = sqrt(MU0 / EPS0)
    val v = c / n
    val b0 = e0 / v
    val sAvg = 0.5 * c * n * EPS0 * e0 * e0
    val pAbs = sAvg / v
    return EmLightResult(e0, n, c, v, eta0 / n, b0 * 1e9, sAvg, pAbs, 2.0 * pAbs)
  }
}

// --- O64: Dispersion relations (COMPLETE) & O65: Group and phase velocity (adds live velocity curves) ---
enum class DispersiveGlass(
  val label: String,
  val b1: Double, val c1Um2: Double,
  val b2: Double, val c2Um2: Double,
  val b3: Double, val c3Um2: Double,
) {
  BK7("Crown BK7", 1.03961212, 0.00600069867, 0.231792344, 0.0200179144, 1.01046945, 103.560653),
  FUSED_SILICA("Fused Silica", 0.6961663, 0.004679148, 0.4079426, 0.013512063, 0.8974794, 97.9340025),
  SF11("Dense Flint SF11", 1.73759695, 0.013188707, 0.313747346, 0.0623068142, 1.89878101, 155.23629),
}

data class DispersionRelResult(
  val indexN: Double,
  val dnDLambdaPerUm: Double,
  val groupIndexNg: Double,
  val phaseVelocityRatioC: Double,
  val groupVelocityRatioC: Double,
  val gvdFs2PerMm: Double,
  val omegaOverKC: List<Pair<Double, Double>>,
  val indexCurve: List<Pair<Double, Double>>,
  val phaseVelocityCurve: List<Pair<Double, Double>>,
  val groupVelocityCurve: List<Pair<Double, Double>>,
)

object DispersionRelationsEngine {
  private const val C_UM_PER_FS = 0.299792458

  fun sellmeierN(glass: DispersiveGlass, wlUm: Double): Double {
    val l2 = wlUm * wlUm
    val n2 = 1.0 +
      (glass.b1 * l2) / (l2 - glass.c1Um2) +
      (glass.b2 * l2) / (l2 - glass.c2Um2) +
      (glass.b3 * l2) / (l2 - glass.c3Um2)
    return sqrt(n2.coerceAtLeast(1.0))
  }

  private fun ngAt(glass: DispersiveGlass, wlUm: Double): Double {
    val h = 1e-4
    val n0 = sellmeierN(glass, wlUm)
    val np = sellmeierN(glass, wlUm + h)
    val nm = sellmeierN(glass, wlUm - h)
    return n0 - wlUm * ((np - nm) / (2.0 * h))
  }

  fun solve(glass: DispersiveGlass, wavelengthNm: Double): DispersionRelResult {
    val wlUm = (if (wavelengthNm.isFinite()) wavelengthNm.coerceIn(400.0, 1600.0) else 589.0) * 1e-3
    val h = 1e-4
    val n0 = sellmeierN(glass, wlUm)
    val np = sellmeierN(glass, wlUm + h)
    val nm = sellmeierN(glass, wlUm - h)
    val dnDl = (np - nm) / (2.0 * h)
    val d2nDl2 = (np - 2.0 * n0 + nm) / (h * h)
    val ng = n0 - wlUm * dnDl
    // GVD β₂ = (λ³ / (2π c²)) d²n/dλ² in fs²/µm -> * 1000 for fs²/mm
    val gvdFs2PerMm = ((wlUm.pow(3)) / (2.0 * PI * C_UM_PER_FS * C_UM_PER_FS)) * d2nDl2 * 1000.0
    val lambdas = (400..1500 step 25).map { it.toDouble() }
    val idxCurve = lambdas.map { l -> l to sellmeierN(glass, l * 1e-3) }
    val vpCurve = lambdas.map { l -> l to (1.0 / sellmeierN(glass, l * 1e-3)) }
    val vgCurve = lambdas.map { l -> l to (1.0 / ngAt(glass, l * 1e-3).coerceAtLeast(1e-3)) }
    val wkCurve = lambdas.map { l ->
      val nl = sellmeierN(glass, l * 1e-3)
      val wNorm = 1000.0 / l
      (nl * wNorm) to wNorm
    }
    return DispersionRelResult(
      indexN = n0,
      dnDLambdaPerUm = dnDl,
      groupIndexNg = ng,
      phaseVelocityRatioC = 1.0 / n0,
      groupVelocityRatioC = 1.0 / ng.coerceAtLeast(1e-3),
      gvdFs2PerMm = gvdFs2PerMm,
      omegaOverKC = wkCurve,
      indexCurve = idxCurve,
      phaseVelocityCurve = vpCurve,
      groupVelocityCurve = vgCurve,
    )
  }
}

// --- O66: Optical coherence (stable SpecialFunctions.besselJ1 across full domain incl. x≈40–55) ---
data class OpticalCoherenceParams(
  val sourcePreset: LightSourcePreset = LightSourcePreset.FILTERED_LED,
  val sourceDiameterMm: Double = 0.8,
  val sourceDistanceM: Double = 1.0,
  val slitSeparationMm: Double = 0.4,
)

data class OpticalCoherenceResult(
  val temporal: CoherentSourcesResult,
  val temporalCurveUm: List<Pair<Double, Double>>,
  val spatialCoherenceWidthMm: Double,
  val spatialGamma12: Double,
  val spatialCurve: List<Pair<Double, Double>>,
)

object OpticalCoherenceEngine {
  /** Signed `jinc(x) = 2 J₁(x) / x` evaluated with verified [SpecialFunctions.besselJ1] (no Taylor overflow). */
  fun signedJinc(x: Double): Double {
    if (!x.isFinite()) return 0.0
    val ax = abs(x)
    return if (ax < 1e-6) 1.0 else (2.0 * SpecialFunctions.besselJ1(ax)) / ax
  }

  fun solve(params: OpticalCoherenceParams): OpticalCoherenceResult {
    val sMm = if (params.sourceDiameterMm.isFinite()) params.sourceDiameterMm.coerceIn(0.1, 4.0) else 0.8
    val rM = if (params.sourceDistanceM.isFinite()) params.sourceDistanceM.coerceIn(0.2, 5.0) else 1.0
    val dMm = if (params.slitSeparationMm.isFinite()) params.slitSeparationMm.coerceIn(0.05, 2.5) else 0.4
    val wlNm = 550.0
    val temporal = CoherentSourcesEngine.solve(CoherentSourcesParams(params.sourcePreset, wlNm, 1.0, 1.0, 8.0))
    val lcUm = temporal.coherenceLengthUm.coerceAtLeast(1e-3)
    val maxOpdUm = (lcUm * 3.0).coerceIn(5.0, 120.0)
    val tempCurve = (0..80).map { i ->
      val opd = maxOpdUm * i / 80.0
      val g = exp(-0.5 * (opd / lcUm).pow(2))
      opd to g
    }

    val wCohMm = (1.22 * wlNm * 1e-9 * rM / (sMm * 1e-3)) * 1000.0
    val xAtD = PI * (sMm * 1e-3) * (dMm * 1e-3) / (wlNm * 1e-9 * rM)
    val gamma = abs(signedJinc(xAtD))
    val maxDMm = (wCohMm * 2.2).coerceIn(0.6, 2.5)
    val curve = (0..80).map { i ->
      val dm = maxDMm * i / 80.0
      val xd = PI * (sMm * 1e-3) * (dm * 1e-3) / (wlNm * 1e-9 * rM)
      dm to abs(signedJinc(xd))
    }
    return OpticalCoherenceResult(temporal, tempCurve, wCohMm, gamma, curve)
  }
}

// --- O85: Photonic crystals (preserved COMPLETE) ---
data class PhotonicCrystalParams(
  val nLow: Double = 1.46,
  val nHigh: Double = 2.15,
  val centerWavelengthNm: Double = 600.0,
  val periods: Int = 8,
)

data class PhotonicCrystalResult(
  val braggWavelengthNm: Double,
  val fractionalGapWidth: Double,
  val peakReflectance: Double,
  val reflectanceSpectrum: List<Pair<Double, Double>>,
  val gapBandRangeNm: Pair<Double, Double>,
)

object PhotonicCrystalEngine {
  private const val C = PhysicalConstants.SPEED_OF_LIGHT_C

  fun solve(params: PhotonicCrystalParams): PhotonicCrystalResult {
    val n1 = if (params.nLow.isFinite()) params.nLow.coerceIn(1.1, 2.0) else 1.46
    val n2 = (if (params.nHigh.isFinite()) params.nHigh.coerceIn(1.5, 3.6) else 2.15).coerceAtLeast(n1 + 0.1)
    val lam0Nm = if (params.centerWavelengthNm.isFinite()) params.centerWavelengthNm.coerceIn(420.0, 950.0) else 600.0
    val nPeriods = params.periods.coerceIn(2, 16)

    val d1M = (lam0Nm * 1e-9) / (4.0 * n1)
    val d2M = (lam0Nm * 1e-9) / (4.0 * n2)
    val layers = ArrayList<LayerSpec>(nPeriods * 2)
    repeat(nPeriods) {
      layers.add(LayerSpec(thicknessM = d1M, epsR = Complex.ofReal(n1 * n1)))
      layers.add(LayerSpec(thicknessM = d2M, epsR = Complex.ofReal(n2 * n2)))
    }
    val fracGap = (4.0 / PI) * asin((n2 - n1) / (n2 + n1))
    val lamLo = lam0Nm * (1.0 - fracGap * 0.5)
    val lamHi = lam0Nm * (1.0 + fracGap * 0.5)

    val spectrum = ArrayList<Pair<Double, Double>>(71)
    var peakR = 0.0
    val lamStart = lam0Nm * 0.65
    val lamEnd = lam0Nm * 1.45
    for (i in 0..70) {
      val wlNm = lamStart + (lamEnd - lamStart) * i / 70.0
      val omega = 2.0 * PI * C / (wlNm * 1e-9)
      val r = when (val tmm = MetamaterialsEngine.layeredSlabTransferMatrix(layers, omega)) {
        is MetamaterialResult.Ok -> tmm.value.reflectanceR.coerceIn(0.0, 1.0)
        is MetamaterialResult.Err -> 0.0
      }
      if (r > peakR) peakR = r
      spectrum.add(wlNm to r)
    }
    return PhotonicCrystalResult(lam0Nm, fracGap, peakR, spectrum, lamLo to lamHi)
  }
}

// --- O86: Metamaterials and negative refractive index (preserved COMPLETE) ---
data class MetamaterialsLabParams(
  val frequencyRatioWp: Double = 0.55,
  val incidentAngleDeg: Double = 35.0,
)

data class MetamaterialsLabResult(
  val response: ConstitutiveResponse,
  val snell: NegativeRefractionResult,
  val homogenization: HomogenizationCheck,
  val epsCurve: List<Pair<Double, Double>>,
  val muCurve: List<Pair<Double, Double>>,
  val nRealCurve: List<Pair<Double, Double>>,
)

object MetamaterialsLabEngine {
  private val DRUDE = DrudeParams(omegaPRadPerS = 2.0 * PI * 10e9, gammaRadPerS = 2.0 * PI * 0.25e9)
  private val SRR = SplitRingPermeabilityParams(fillingFactorF = 0.56, omega0RadPerS = 2.0 * PI * 4.5e9, gammaRadPerS = 2.0 * PI * 0.2e9)

  fun solve(params: MetamaterialsLabParams): MetamaterialsLabResult? {
    val ratio = if (params.frequencyRatioWp.isFinite()) params.frequencyRatioWp.coerceIn(0.25, 1.35) else 0.55
    val angleDeg = if (params.incidentAngleDeg.isFinite()) params.incidentAngleDeg.coerceIn(0.0, 75.0) else 35.0
    val wp = DRUDE.omegaPRadPerS
    val omega = ratio * wp
    val pt = (MetamaterialsEngine.analyzeDrudeSrrMedium(omega, DRUDE, SRR) as? MetamaterialResult.Ok)?.value ?: return null
    val snell = (MetamaterialsEngine.negativeRefractionSnell(1.0, pt.refractiveIndex.re, angleDeg * PI / 180.0) as? MetamaterialResult.Ok)?.value ?: return null
    val lam0M = 2.0 * PI * PhysicalConstants.SPEED_OF_LIGHT_C / omega
    val hom = (MetamaterialsEngine.checkHomogenizationValidity(latticePeriodM = 0.003, freeSpaceWavelengthM = lam0M) as? MetamaterialResult.Ok)?.value ?: return null

    val epsC = ArrayList<Pair<Double, Double>>(45)
    val muC = ArrayList<Pair<Double, Double>>(45)
    val nC = ArrayList<Pair<Double, Double>>(45)
    for (i in 0..44) {
      val r = 0.25 + (1.10 * i / 44.0)
      val o = r * wp
      val p = (MetamaterialsEngine.analyzeDrudeSrrMedium(o, DRUDE, SRR) as? MetamaterialResult.Ok)?.value ?: continue
      epsC.add(r to p.epsR.re.coerceIn(-6.0, 6.0))
      muC.add(r to p.muR.re.coerceIn(-6.0, 6.0))
      nC.add(r to p.refractiveIndex.re.coerceIn(-4.0, 4.0))
    }
    return MetamaterialsLabResult(pt, snell, hom, epsC, muC, nC)
  }
}
