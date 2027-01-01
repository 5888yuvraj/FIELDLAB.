package com.example.physics.optics

import com.example.physics.electromagnetism.AdvancedEmFacade
import com.example.physics.electromagnetism.EmResult
import com.example.physics.foundations.PhysicalConstants
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM engines closing **Branch O — Groups O-A & O-B** remaining concepts:
 * `O1`, `O2`, `O3`, `O4`, `O7`, `O8`, `O9`, `O11`, `O12`, `O13`, `O20`, `O27`, `O32`.
 *
 * Reuses accepted engines: [ReflectionLawsEngine], [SphericalMirrorEngine], [SnellsLawEngine],
 * [ChromaticAberrationEngine], [SphericalAberrationEngine], [AstronomicalTelescopeEngine],
 * [PrismDispersionEngine], [AdvancedEmFacade.computeMieSphere], and [PhysicalConstants].
 */

// --- O1: Nature of light ---
data class NatureOfLightParams(
  val wavelengthNm: Double = 550.0,
  val intensityWPerM2: Double = 100.0,
)

data class NatureOfLightResult(
  val wavelengthNm: Double,
  val frequencyThz: Double,
  val photonEnergyEv: Double,
  val photonEnergyJ: Double,
  val photonMomentumKgMps: Double,
  val photonFluxPerM2S: Double,
  val bandLabel: String,
  val windowWavelengthNm: Double,
  val visibleCycles: Double,
  val waveSample: List<Double>,
)

object NatureOfLightEngine {
  private const val C = PhysicalConstants.SPEED_OF_LIGHT_C
  private const val H = PhysicalConstants.PLANCK_CONSTANT_H
  private const val E_CHARGE = PhysicalConstants.ELEMENTARY_CHARGE_E
  const val WINDOW_NM = 1500.0

  fun solve(params: NatureOfLightParams): NatureOfLightResult {
    val wlNm = if (params.wavelengthNm.isFinite()) params.wavelengthNm.coerceIn(100.0, 2000.0) else 550.0
    val intensity = if (params.intensityWPerM2.isFinite()) params.intensityWPerM2.coerceIn(0.1, 1e5) else 100.0
    val wlM = wlNm * 1e-9
    val freqHz = C / wlM
    val energyJ = H * freqHz
    val energyEv = energyJ / E_CHARGE
    val momentum = H / wlM
    val flux = intensity / energyJ
    val band = when {
      wlNm < 380.0 -> "Ultraviolet (UV)"
      wlNm <= 750.0 -> "Visible"
      else -> "Infrared (IR)"
    }
    // Deliberate fixed 1500 nm spatial window so N = 1500/λ scales monotonically across 150–1500 nm.
    val cycles = WINDOW_NM / wlNm
    val sampleCount = 160
    val wave = (0..sampleCount).map { i ->
      val u = i / sampleCount.toDouble()
      sin(2.0 * PI * cycles * u)
    }
    return NatureOfLightResult(
      wavelengthNm = wlNm,
      frequencyThz = freqHz * 1e-12,
      photonEnergyEv = energyEv,
      photonEnergyJ = energyJ,
      photonMomentumKgMps = momentum,
      photonFluxPerM2S = flux,
      bandLabel = band,
      windowWavelengthNm = WINDOW_NM,
      visibleCycles = cycles,
      waveSample = wave,
    )
  }
}

// --- O2: Rectilinear propagation of light ---
enum class RectilinearMode(val label: String) {
  SHADOW("Umbra / Penumbra"),
  PINHOLE("Pinhole Camera"),
}

data class RectilinearParams(
  val mode: RectilinearMode = RectilinearMode.SHADOW,
  val sourceDiameterCm: Double = 6.0,
  val apertureOrObstacleCm: Double = 4.0,
  val sourceToMaskCm: Double = 40.0,
  val maskToScreenCm: Double = 60.0,
)

data class RectilinearResult(
  val mode: RectilinearMode,
  val umbraDiameterCm: Double,
  val penumbraDiameterCm: Double,
  val hasUmbraOnScreen: Boolean,
  val magnification: Double,
  val geometricBlurCm: Double,
  val halfSpanCm: Double,
  val intensityProfileCm: List<Pair<Double, Double>>,
  val intensityProfile: List<Double>,
)

object RectilinearPropagationEngine {
  fun solve(params: RectilinearParams): RectilinearResult {
    val s = if (params.sourceDiameterCm.isFinite()) params.sourceDiameterCm.coerceIn(0.2, 16.0) else 6.0
    val d = if (params.apertureOrObstacleCm.isFinite()) params.apertureOrObstacleCm.coerceIn(0.2, 14.0) else 4.0
    val u = if (params.sourceToMaskCm.isFinite()) params.sourceToMaskCm.coerceIn(10.0, 120.0) else 40.0
    val v = if (params.maskToScreenCm.isFinite()) params.maskToScreenCm.coerceIn(10.0, 120.0) else 60.0

    val ratio = v / u
    val umbraSigned = d - (s - d) * ratio
    val umbra = umbraSigned.coerceAtLeast(0.0)
    val penumbra = d + (s + d) * ratio
    val mag = -ratio
    val blur = d * (1.0 + ratio)

    val halfSpan = if (params.mode == RectilinearMode.SHADOW) {
      (penumbra * 0.75).coerceAtLeast(8.0)
    } else {
      ((s * ratio + blur) * 0.75).coerceAtLeast(8.0)
    }
    val profilePairs = (0..100).map { i ->
      val ySigned = ((i / 100.0) * 2.0 - 1.0) * halfSpan
      val y = abs(ySigned)
      val rU = umbra * 0.5
      val rP = penumbra * 0.5
      val valI = if (params.mode == RectilinearMode.SHADOW) {
        when {
          y <= rU -> 0.0
          y >= rP -> 1.0
          else -> ((y - rU) / (rP - rU).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)
        }
      } else {
        val rImg = (s * ratio * 0.5).coerceAtLeast(0.2)
        val rEdge = rImg + blur * 0.5
        val rFlat = (rImg - blur * 0.5).coerceAtLeast(0.0)
        when {
          y <= rFlat -> 1.0
          y >= rEdge -> 0.0
          else -> (1.0 - (y - rFlat) / (rEdge - rFlat).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)
        }
      }
      ySigned to valI
    }
    return RectilinearResult(
      mode = params.mode,
      umbraDiameterCm = umbra,
      penumbraDiameterCm = penumbra,
      hasUmbraOnScreen = umbraSigned > 0.0,
      magnification = mag,
      geometricBlurCm = blur,
      halfSpanCm = halfSpan,
      intensityProfileCm = profilePairs,
      intensityProfile = profilePairs.map { it.second },
    )
  }
}

// --- O3: Speed of light ---
data class SpeedOfLightParams(
  val toothedWheelTeeth: Int = 720,
  val wheelSpeedRevPerS: Double = 12.6,
  val roundTripOneWayKm: Double = 8.63,
  val mediumIndex: Double = 1.00,
)

data class SpeedOfLightResult(
  val exactSpeedMps: Double,
  val mediumSpeedMps: Double,
  val fizeauMeasuredMps: Double,
  val fizeauExactRevPerS: Double,
  val fractionalErrorPercent: Double,
  val roundTripTimeUs: Double,
  val distancePerNsCm: Double,
  val fizeauSweepCurve: List<Pair<Double, Double>>,
  val mediumSpeedCurve: List<Pair<Double, Double>>,
)

object SpeedOfLightEngine {
  private const val C = PhysicalConstants.SPEED_OF_LIGHT_C

  fun solve(params: SpeedOfLightParams): SpeedOfLightResult {
    val nTeeth = params.toothedWheelTeeth.coerceIn(100, 2000)
    val fRev = if (params.wheelSpeedRevPerS.isFinite()) params.wheelSpeedRevPerS.coerceIn(1.0, 80.0) else 12.6
    val dKm = if (params.roundTripOneWayKm.isFinite()) params.roundTripOneWayKm.coerceIn(0.5, 40.0) else 8.63
    val n = if (params.mediumIndex.isFinite()) params.mediumIndex.coerceIn(1.0, 2.6) else 1.0

    val dM = dKm * 1000.0
    val vMed = C / n
    // Fizeau first eclipse: t_rt = 2d/c = 1 / (2 N f_rev) => c = 4 N d f_rev
    val cMeas = 4.0 * nTeeth * dM * fRev
    val fExact = C / (4.0 * nTeeth * dM)
    val errPct = (cMeas - C) / C * 100.0
    val tRtUs = (2.0 * dM / vMed) * 1e6
    val cmPerNs = vMed * 1e-9 * 100.0

    val fizeauCurve = (4..30).map { f ->
      f.toDouble() to (4.0 * nTeeth * dM * f * 1e-8)
    }
    val medCurve = (10..26).map { ni ->
      val idx = ni / 10.0
      idx to (C / idx * 1e-8)
    }

    return SpeedOfLightResult(
      exactSpeedMps = C,
      mediumSpeedMps = vMed,
      fizeauMeasuredMps = cMeas,
      fizeauExactRevPerS = fExact,
      fractionalErrorPercent = errPct,
      roundTripTimeUs = tRtUs,
      distancePerNsCm = cmPerNs,
      fizeauSweepCurve = fizeauCurve,
      mediumSpeedCurve = medCurve,
    )
  }
}

// --- O4: Reflection of light (specular vs qualitative area-normalized microfacet/Lambertian lobe) ---
data class ReflectionTypesParams(
  val incidenceAngleDeg: Double = 35.0,
  val surfaceRoughnessDeg: Double = 2.0,
)

data class ReflectionTypesResult(
  val baseReflection: ReflectionLawsResult,
  val surfaceRoughnessDeg: Double,
  val specularFraction: Double,
  val integratedLobeSum: Double,
  val regimeLabel: String,
  val scatteredLobeDeg: List<Pair<Double, Double>>,
)

object ReflectionTypesEngine {
  /**
   * Qualitative 1D angular scattering blend combining a Gaussian specular lobe centered at `θᵣ = θᵢ`
   * with a Lambertian diffuse `cos θ` lobe, using heuristic weight `f_spec = exp(-(σ/10°)²)`.
   * Both component profiles are discretely area-normalized over `[-80°, +80°]` (step `2°`) so the
   * resulting slice integrates to `1.0` across roughness changes (illustrative 1D slice, not a full
   * 3D physically measured BRDF).
   */
  fun solve(params: ReflectionTypesParams): ReflectionTypesResult {
    val inc = if (params.incidenceAngleDeg.isFinite()) params.incidenceAngleDeg.coerceIn(0.0, 85.0) else 35.0
    val sigma = if (params.surfaceRoughnessDeg.isFinite()) params.surfaceRoughnessDeg.coerceIn(0.5, 45.0) else 2.0
    val base = ReflectionLawsEngine.solve(ReflectionLawsParams(incidenceAngleDeg = inc, surfaceTiltDeg = 0.0))

    val specFrac = exp(-((sigma / 10.0).pow(2))).coerceIn(0.0, 1.0)
    val regime = when {
      sigma <= 3.0 -> "Specular (mirror-like)"
      sigma <= 15.0 -> "Glossy / Semi-diffuse"
      else -> "Diffuse (matte)"
    }
    val stepDeg = 2.0
    val angles = (-80..80 step 2).map { it.toDouble() }
    val rawGauss = angles.map { d -> exp(-((d - inc) / sigma).pow(2) * 0.5) }
    val rawLamb = angles.map { d -> cos(d * PI / 180.0).coerceAtLeast(0.0) }
    val gaussArea = (rawGauss.sum() * stepDeg).coerceAtLeast(1e-12)
    val lambArea = (rawLamb.sum() * stepDeg).coerceAtLeast(1e-12)

    val lobe = angles.indices.map { i ->
      val pdf = specFrac * (rawGauss[i] / gaussArea) + (1.0 - specFrac) * (rawLamb[i] / lambArea)
      angles[i] to pdf
    }
    val totalIntegral = lobe.sumOf { it.second } * stepDeg
    return ReflectionTypesResult(
      baseReflection = base,
      surfaceRoughnessDeg = sigma,
      specularFraction = specFrac,
      integratedLobeSum = totalIntegral,
      regimeLabel = regime,
      scatteredLobeDeg = lobe,
    )
  }
}

// --- O7: Spherical mirrors (geometry, sagitta & marginal aberration) ---
data class SphericalMirrorGeoParams(
  val mirrorType: SphericalMirrorType = SphericalMirrorType.CONCAVE,
  val radiusOfCurvatureCm: Double = 60.0,
  val apertureRadiusCm: Double = 14.0,
)

data class SphericalMirrorGeoResult(
  val mirrorType: SphericalMirrorType,
  val radiusOfCurvatureCm: Double,
  val effectiveApertureCm: Double,
  val maxAllowedApertureCm: Double,
  val paraxialFocalCm: Double,
  val sagittaCm: Double,
  val marginalFocusCm: Double,
  val longitudinalErrorCm: Double,
  val profileCurveCm: List<Pair<Double, Double>>,
)

object SphericalMirrorGeometryEngine {
  const val MIN_RADIUS_CM = 30.0
  const val MAX_RADIUS_CM = 160.0
  const val MIN_APERTURE_CM = 2.0
  const val MAX_APERTURE_RATIO = 0.65

  fun maxApertureForRadius(radiusCm: Double): Double =
    (if (radiusCm.isFinite()) radiusCm.coerceIn(MIN_RADIUS_CM, MAX_RADIUS_CM) else 60.0) * MAX_APERTURE_RATIO

  fun solve(params: SphericalMirrorGeoParams): SphericalMirrorGeoResult {
    val rCm = if (params.radiusOfCurvatureCm.isFinite()) params.radiusOfCurvatureCm.coerceIn(MIN_RADIUS_CM, MAX_RADIUS_CM) else 60.0
    val maxAp = rCm * MAX_APERTURE_RATIO
    val yCm = if (params.apertureRadiusCm.isFinite()) params.apertureRadiusCm.coerceIn(MIN_APERTURE_CM, maxAp) else 14.0.coerceAtMost(maxAp)
    val fAbs = rCm * 0.5
    val sag = rCm - sqrt((rCm * rCm - yCm * yCm).coerceAtLeast(0.0))
    val cosAlpha = sqrt((1.0 - (yCm / rCm).pow(2)).coerceAtLeast(1e-4))
    // Exact spherical reflection axial intercept from vertex: f_m = R - R / (2 cos α)
    val fMarg = rCm - rCm / (2.0 * cosAlpha)
    val sign = if (params.mirrorType == SphericalMirrorType.CONCAVE) 1.0 else -1.0
    val profile = (0..40).map { i ->
      val y = (i / 40.0) * yCm
      val s = rCm - sqrt((rCm * rCm - y * y).coerceAtLeast(0.0))
      y to (sign * s)
    }
    return SphericalMirrorGeoResult(
      mirrorType = params.mirrorType,
      radiusOfCurvatureCm = rCm,
      effectiveApertureCm = yCm,
      maxAllowedApertureCm = maxAp,
      paraxialFocalCm = sign * fAbs,
      sagittaCm = sag,
      marginalFocusCm = sign * fMarg,
      longitudinalErrorCm = fAbs - fMarg,
      profileCurveCm = profile,
    )
  }
}

// --- O8: Concave mirrors & O9: Convex mirrors ---
data class SpecificMirrorResult(
  val mirror: SphericalMirrorResult,
  val zoneLabel: String,
  val mirrorApertureM: Double,
  val fieldOfViewDeg: Double,
  val diRealBranchCm: List<Pair<Double, Double>>,
  val diVirtualBranchCm: List<Pair<Double, Double>>,
  val diCurveCm: List<Pair<Double, Double>>,
)

object SpecificMirrorFacade {
  const val DEFAULT_CONCAVE_APERTURE_M = 0.30
  const val DEFAULT_CONVEX_APERTURE_M = 0.50

  fun solveConcave(
    focalM: Double,
    objectDistM: Double,
    objectHeightM: Double = 0.35,
    apertureDiameterM: Double = DEFAULT_CONCAVE_APERTURE_M,
  ): SpecificMirrorResult {
    val f = if (focalM.isFinite()) focalM.coerceIn(SphericalMirrorEngine.MIN_FOCAL_M, SphericalMirrorEngine.MAX_FOCAL_M) else 0.5
    val dO = if (objectDistM.isFinite()) objectDistM.coerceIn(SphericalMirrorEngine.MIN_OBJECT_DIST_M, SphericalMirrorEngine.MAX_OBJECT_DIST_M) else 1.3
    val ap = if (apertureDiameterM.isFinite()) apertureDiameterM.coerceIn(0.10, 1.00) else DEFAULT_CONCAVE_APERTURE_M
    val res = SphericalMirrorEngine.solve(SphericalMirrorParams(SphericalMirrorType.CONCAVE, f, dO, objectHeightM))
    val zone = when {
      res.isAtInfinity -> "At focus (d_o = f)"
      dO > 2.05 * f -> "Beyond C (d_o > 2f)"
      abs(dO - 2.0 * f) <= 0.05 * f -> "At center C (d_o = 2f)"
      dO > f -> "Between F and C"
      else -> "Inside F (virtual magnifier)"
    }
    val virtBranch = ArrayList<Pair<Double, Double>>()
    val realBranch = ArrayList<Pair<Double, Double>>()
    for (i in 1..120) {
      val x = 0.1 + i * 0.025
      if (abs(x - f) < 0.03) continue
      val r = SphericalMirrorEngine.solve(SphericalMirrorParams(SphericalMirrorType.CONCAVE, f, x, objectHeightM))
      val diCm = r.imageDistanceSignedM?.times(100.0)?.coerceIn(-350.0, 350.0) ?: continue
      val pt = (x * 100.0) to diCm
      if (x < f) virtBranch.add(pt) else realBranch.add(pt)
    }
    return SpecificMirrorResult(
      mirror = res,
      zoneLabel = zone,
      mirrorApertureM = ap,
      fieldOfViewDeg = 2.0 * atan((ap * 0.5) / f) * 180.0 / PI,
      diRealBranchCm = realBranch,
      diVirtualBranchCm = virtBranch,
      diCurveCm = virtBranch + realBranch,
    )
  }

  fun solveConvex(
    focalM: Double,
    objectDistM: Double,
    objectHeightM: Double = 0.35,
    apertureDiameterM: Double = DEFAULT_CONVEX_APERTURE_M,
  ): SpecificMirrorResult {
    val f = if (focalM.isFinite()) focalM.coerceIn(SphericalMirrorEngine.MIN_FOCAL_M, SphericalMirrorEngine.MAX_FOCAL_M) else 0.5
    val dO = if (objectDistM.isFinite()) objectDistM.coerceIn(SphericalMirrorEngine.MIN_OBJECT_DIST_M, SphericalMirrorEngine.MAX_OBJECT_DIST_M) else 1.2
    val ap = if (apertureDiameterM.isFinite()) apertureDiameterM.coerceIn(0.15, 1.00) else DEFAULT_CONVEX_APERTURE_M
    val res = SphericalMirrorEngine.solve(SphericalMirrorParams(SphericalMirrorType.CONVEX, f, dO, objectHeightM))
    val fov = 2.0 * atan((ap * 0.5) / f) * 180.0 / PI
    val curve = (1..60).mapNotNull { i ->
      val x = 0.1 + i * 0.05
      val r = SphericalMirrorEngine.solve(SphericalMirrorParams(SphericalMirrorType.CONVEX, f, x, objectHeightM))
      r.imageDistanceSignedM?.let { (x * 100.0) to (it * 100.0) }
    }
    return SpecificMirrorResult(
      mirror = res,
      zoneLabel = "Virtual, upright, diminished",
      mirrorApertureM = ap,
      fieldOfViewDeg = fov,
      diRealBranchCm = emptyList(),
      diVirtualBranchCm = curve,
      diCurveCm = curve,
    )
  }
}

// --- O11: Magnification ---
data class MagnificationParams(
  val focalLengthCm: Double = 25.0,
  val objectDistanceCm: Double = 45.0,
  val nearPointCm: Double = 25.0,
)

data class MagnificationResult(
  val imageDistanceCm: Double?,
  val lateralMagnification: Double?,
  val longitudinalMagnification: Double?,
  val angularMagnificationRelaxed: Double,
  val angularMagnificationNearPoint: Double,
  val regimeLabel: String,
  val virtualBranchCurve: List<Pair<Double, Double>>,
  val realBranchCurve: List<Pair<Double, Double>>,
)

object MagnificationEngine {
  fun solve(params: MagnificationParams): MagnificationResult {
    val f = if (params.focalLengthCm.isFinite()) params.focalLengthCm.coerceIn(5.0, 120.0) else 25.0
    val dO = if (params.objectDistanceCm.isFinite()) params.objectDistanceCm.coerceIn(5.0, 200.0) else 45.0
    val dNear = if (params.nearPointCm.isFinite()) params.nearPointCm.coerceIn(15.0, 40.0) else 25.0

    val virt = ArrayList<Pair<Double, Double>>()
    val real = ArrayList<Pair<Double, Double>>()
    for (i in 0..150) {
      val d = 5.0 + i * 1.1
      val inv = 1.0 / f - 1.0 / d
      if (abs(inv) < 0.008) continue
      val m = (-(1.0 / inv) / d).coerceIn(-6.0, 6.0)
      if (d < f) virt.add(d to m) else real.add(d to m)
    }

    val invDi = (1.0 / f) - (1.0 / dO)
    val angRelaxed = dNear / f
    val angNear = 1.0 + dNear / f
    if (abs(invDi) < 1e-4) {
      return MagnificationResult(null, null, null, angRelaxed, angNear, "Image at infinity", virt, real)
    }
    val dI = 1.0 / invDi
    val mLat = -dI / dO
    val mLong = -(mLat * mLat)
    val regime = when {
      dI < 0.0 -> "Virtual upright (magnifier)"
      abs(abs(mLat) - 1.0) < 0.03 -> "Real inverted (1:1)"
      abs(mLat) > 1.0 -> "Real inverted magnified"
      else -> "Real inverted diminished"
    }
    return MagnificationResult(dI, mLat, mLong, angRelaxed, angNear, regime, virt, real)
  }
}

// --- O12: Refraction of light (Snell + Fermat least-time principle, explicit TIR handling) ---
data class FermatRefractionParams(
  val n1: Double = 1.00,
  val n2: Double = 1.52,
  val incidenceAngleDeg: Double = 42.0,
)

data class FermatRefractionResult(
  val snell: SnellsLawResult,
  val isTotalInternalReflection: Boolean,
  val criticalAngleDeg: Double?,
  val optimalInterceptNorm: Double?,
  val minimumOplUnits: Double?,
  val oplCurve: List<Pair<Double, Double>>,
)

object RefractionBoundaryEngine {
  fun solve(params: FermatRefractionParams): FermatRefractionResult {
    val n1 = if (params.n1.isFinite()) params.n1.coerceIn(1.0, 2.5) else 1.0
    val n2 = if (params.n2.isFinite()) params.n2.coerceIn(1.0, 2.5) else 1.52
    val theta1 = if (params.incidenceAngleDeg.isFinite()) params.incidenceAngleDeg.coerceIn(0.0, 82.0) else 42.0
    val snell = SnellsLawEngine.solve(SnellsLawParams(n1 = n1, n2 = n2, incidenceAngleDeg = theta1))

    if (snell.isTotalInternalReflection || snell.refractedAngleDeg == null) {
      return FermatRefractionResult(
        snell = snell,
        isTotalInternalReflection = true,
        criticalAngleDeg = snell.criticalAngleDeg,
        optimalInterceptNorm = null,
        minimumOplUnits = null,
        oplCurve = emptyList(),
      )
    }

    // Construct fixed endpoints A(0, -1) and B(xB, +1) consistent with Snell's law intercept x0.
    val y1 = 1.0
    val y2 = 1.0
    val x0 = y1 * kotlin.math.tan(theta1 * PI / 180.0)
    val theta2Rad = snell.refractedAngleDeg * PI / 180.0
    val xB = x0 + y2 * kotlin.math.tan(theta2Rad)
    val span = xB.coerceAtLeast(0.6)
    val samples = (0..80).map { i ->
      val u = i / 80.0
      val x = u * span
      val opl = n1 * sqrt(x * x + y1 * y1) + n2 * sqrt((xB - x).pow(2) + y2 * y2)
      u to opl
    }
    val minOpl = samples.minOf { it.second }
    val optU = if (span > 1e-6) (x0 / span).coerceIn(0.0, 1.0) else 0.5
    return FermatRefractionResult(
      snell = snell,
      isTotalInternalReflection = false,
      criticalAngleDeg = snell.criticalAngleDeg,
      optimalInterceptNorm = optU,
      minimumOplUnits = minOpl,
      oplCurve = samples,
    )
  }
}

// --- O13: Refractive index (preserved COMPLETE) ---
enum class OpticalIndexMedium(val label: String, val a: Double, val bUm2: Double) {
  AIR("Air", 1.000277, 0.0),
  WATER("Water", 1.324, 0.0031),
  FUSED_SILICA("Fused Silica", 1.448, 0.0036),
  CROWN_GLASS("Crown BK7", 1.504, 0.0042),
  FLINT_GLASS("Dense Flint", 1.613, 0.0130),
  DIAMOND("Diamond", 2.382, 0.0128),
}

data class RefractiveIndexParams(
  val medium: OpticalIndexMedium = OpticalIndexMedium.CROWN_GLASS,
  val referenceMedium: OpticalIndexMedium = OpticalIndexMedium.WATER,
  val wavelengthNm: Double = 589.0,
  val slabThicknessMm: Double = 1.0,
)

data class RefractiveIndexResult(
  val absoluteIndex: Double,
  val relativeIndex: Double,
  val phaseSpeedMps: Double,
  val wavelengthInMediumNm: Double,
  val phaseDelayCyclesPerMm: Double,
  val dispersionCurve: List<Pair<Double, Double>>,
)

object RefractiveIndexEngine {
  private const val C = PhysicalConstants.SPEED_OF_LIGHT_C

  fun cauchyIndex(medium: OpticalIndexMedium, wavelengthNm: Double): Double {
    val wlUm = wavelengthNm.coerceIn(380.0, 750.0) * 1e-3
    return medium.a + medium.bUm2 / (wlUm * wlUm)
  }

  fun solve(params: RefractiveIndexParams): RefractiveIndexResult {
    val wlNm = if (params.wavelengthNm.isFinite()) params.wavelengthNm.coerceIn(380.0, 750.0) else 589.0
    val thickMm = if (params.slabThicknessMm.isFinite()) params.slabThicknessMm.coerceIn(0.1, 10.0) else 1.0
    val n = cauchyIndex(params.medium, wlNm)
    val nRef = cauchyIndex(params.referenceMedium, wlNm)
    val curve = (380..750 step 10).map { l -> l.toDouble() to cauchyIndex(params.medium, l.toDouble()) }
    val delayCycles = (n - 1.0) * (thickMm * 1e-3) / (wlNm * 1e-9)
    return RefractiveIndexResult(
      absoluteIndex = n,
      relativeIndex = n / nRef,
      phaseSpeedMps = C / n,
      wavelengthInMediumNm = wlNm / n,
      phaseDelayCyclesPerMm = delayCycles / thickMm,
      dispersionCurve = curve,
    )
  }
}

// --- O20: Scattering of light (preserved COMPLETE; reusing exact AdvancedEmFacade.computeMieSphere) ---
data class OpticalScatteringParams(
  val particleRadiusNm: Double = 35.0,
  val wavelengthNm: Double = 520.0,
  val relativeIndex: Double = 1.50,
)

data class OpticalScatteringResult(
  val sizeParameterX: Double,
  val qScaExactMie: Double,
  val qRayleigh: Double,
  val asymmetryG: Double,
  val regimeLabel: String,
  val spectrumBlueToRed: List<Pair<Double, Double>>,
)

object OpticalScatteringEngine {
  fun solve(params: OpticalScatteringParams): OpticalScatteringResult {
    val aNm = if (params.particleRadiusNm.isFinite()) params.particleRadiusNm.coerceIn(5.0, 800.0) else 35.0
    val wlNm = if (params.wavelengthNm.isFinite()) params.wavelengthNm.coerceIn(380.0, 750.0) else 520.0
    val m = if (params.relativeIndex.isFinite()) params.relativeIndex.coerceIn(1.05, 2.2) else 1.50

    val x = 2.0 * PI * aNm / wlNm
    val mie = (AdvancedEmFacade.computeMieSphere(x, m) as? EmResult.Ok)?.value
    val m2 = m * m
    val kFactor = ((m2 - 1.0) / (m2 + 2.0)).pow(2)
    val qRay = (8.0 / 3.0) * x.pow(4) * kFactor
    val regime = when {
      x < 0.25 -> "Rayleigh (∝ λ⁻⁴)"
      x < 4.0 -> "Mie transition"
      else -> "Geometric scattering"
    }
    val spectrum = (380..740 step 20).map { l ->
      val xl = 2.0 * PI * aNm / l.toDouble()
      val ml = (AdvancedEmFacade.computeMieSphere(xl, m) as? EmResult.Ok)?.value
      l.toDouble() to (ml?.qSca ?: 0.0)
    }
    return OpticalScatteringResult(
      sizeParameterX = x,
      qScaExactMie = mie?.qSca ?: qRay,
      qRayleigh = qRay,
      asymmetryG = mie?.gAsymmetry ?: 0.0,
      regimeLabel = regime,
      spectrumBlueToRed = spectrum,
    )
  }
}

// --- O27: Lens aberrations (reusing Chromatic + Spherical + Petzval field curvature; no undeclared heuristic distortion) ---
data class LensAberrationsParams(
  val focalLengthCm: Double = 10.0,
  val apertureMm: Double = 36.0,
  val fieldHeightMm: Double = 12.0,
  val glass: PrismGlassPreset = PrismGlassPreset.CROWN_BK7,
)

data class LensAberrationsResult(
  val glass: PrismGlassPreset,
  val indexNd: Double,
  val chromatic: ChromaticAberrationResult,
  val spherical: SphericalAberrationResult,
  val petzvalSagMm: Double,
  val combinedSpotUm: Double,
  val sphericalBlurVsApertureUm: List<Pair<Double, Double>>,
  val chromaticBlurVsApertureUm: List<Pair<Double, Double>>,
  val petzvalDefocusVsApertureUm: List<Pair<Double, Double>>,
)

object LensAberrationsEngine {
  fun solve(params: LensAberrationsParams): LensAberrationsResult {
    val fCm = if (params.focalLengthCm.isFinite()) params.focalLengthCm.coerceIn(10.0, 40.0) else 10.0
    val dMm = if (params.apertureMm.isFinite()) params.apertureMm.coerceIn(10.0, 80.0) else 36.0
    val hMm = if (params.fieldHeightMm.isFinite()) params.fieldHeightMm.coerceIn(0.0, 25.0) else 12.0
    val n = PrismDispersionEngine.refractiveIndexAt(params.glass, 587.6)
    val chrom = ChromaticAberrationEngine.solve(
      ChromaticAberrationParams(
        glass = params.glass,
        focalLengthDM = fCm / 100.0,
        apertureDiameterMm = dMm,
        isAchromaticDoublet = false,
      ),
    )
    val sph = SphericalAberrationEngine.solve(
      SphericalAberrationParams(
        focalLengthM = fCm / 100.0,
        apertureRadiusMm = dMm * 0.5,
        refractiveIndex = n,
      ),
    )
    val fMm = fCm * 10.0
    // Thin-lens Petzval field curvature sag: Δz_P = -h² / (2 n f)
    val petzvalMm = -(hMm * hMm) / (2.0 * n * fMm)
    val chromBlurUm = abs(chrom.transverseBlurMm) * 1000.0
    val sphBlurUm = abs(sph.transverseSaMm) * 1000.0
    val petzvalBlurUm = abs(petzvalMm) * (dMm * 0.5 / fMm) * 1000.0
    val combinedUm = sqrt(chromBlurUm * chromBlurUm + sphBlurUm * sphBlurUm + petzvalBlurUm * petzvalBlurUm)

    // Aperture-swept transverse blur components so D, h, f, and glass all visibly drive the plot.
    val halfApMax = dMm * 0.5
    val steps = 20
    val sphCurve = ArrayList<Pair<Double, Double>>(steps + 1)
    val chrCurve = ArrayList<Pair<Double, Double>>(steps + 1)
    val petCurve = ArrayList<Pair<Double, Double>>(steps + 1)
    for (i in 0..steps) {
      val frac = i.toDouble() / steps
      val yMm = frac * halfApMax
      // Transverse blur scaling: SA ~ y³, Chromatic ~ y, Petzval defocus ~ y * h²
      sphCurve.add(yMm to (sphBlurUm * frac * frac * frac))
      chrCurve.add(yMm to (chromBlurUm * frac))
      petCurve.add(yMm to (petzvalBlurUm * frac))
    }

    return LensAberrationsResult(
      glass = params.glass,
      indexNd = n,
      chromatic = chrom,
      spherical = sph,
      petzvalSagMm = petzvalMm,
      combinedSpotUm = combinedUm,
      sphericalBlurVsApertureUm = sphCurve,
      chromaticBlurVsApertureUm = chrCurve,
      petzvalDefocusVsApertureUm = petCurve,
    )
  }
}

// --- O32: Refracting telescopes (Keplerian vs Galilean, reusing AstronomicalTelescopeEngine) ---
enum class RefractorType(val label: String) {
  KEPLERIAN("Keplerian (Inverted)"),
  GALILEAN("Galilean (Erect)"),
}

data class RefractingTelescopeParams(
  val type: RefractorType = RefractorType.KEPLERIAN,
  val objectiveFocalMm: Double = 800.0,
  val eyepieceFocalMm: Double = 25.0,
  val objectiveDiameterMm: Double = 90.0,
)

data class RefractingTelescopeResult(
  val type: RefractorType,
  val objectiveDiameterMm: Double,
  val baseKeplerian: AstronomicalTelescopeResult,
  val angularMagnification: Double,
  val tubeLengthMm: Double,
  val isErect: Boolean,
  val exitPupilMm: Double,
  val signedMagCurve: List<Pair<Double, Double>>,
)

object RefractingTelescopeEngine {
  fun solve(params: RefractingTelescopeParams): RefractingTelescopeResult {
    val fo = if (params.objectiveFocalMm.isFinite()) params.objectiveFocalMm.coerceIn(300.0, 2000.0) else 800.0
    val fe = if (params.eyepieceFocalMm.isFinite()) params.eyepieceFocalMm.coerceIn(8.0, 60.0) else 25.0
    val d = if (params.objectiveDiameterMm.isFinite()) params.objectiveDiameterMm.coerceIn(40.0, 250.0) else 90.0
    val base = AstronomicalTelescopeEngine.solve(
      AstronomicalTelescopeParams(objectiveFocalMm = fo, eyepieceFocalMm = fe, objectiveDiameterMm = d),
    )
    val sign = if (params.type == RefractorType.KEPLERIAN) -1.0 else +1.0
    val curve = (10..60 step 2).map { feStep -> feStep.toDouble() to (sign * fo / feStep.toDouble()) }
    return when (params.type) {
      RefractorType.KEPLERIAN -> RefractingTelescopeResult(
        type = RefractorType.KEPLERIAN,
        objectiveDiameterMm = d,
        baseKeplerian = base,
        angularMagnification = -(fo / fe),
        tubeLengthMm = fo + fe,
        isErect = false,
        exitPupilMm = base.exitPupilMm,
        signedMagCurve = curve,
      )
      RefractorType.GALILEAN -> {
        val m = fo / fe
        RefractingTelescopeResult(
          type = RefractorType.GALILEAN,
          objectiveDiameterMm = d,
          baseKeplerian = base,
          angularMagnification = m,
          tubeLengthMm = (fo - fe).coerceAtLeast(10.0),
          isErect = true,
          exitPupilMm = d / m,
          signedMagCurve = curve,
        )
      }
    }
  }
}
