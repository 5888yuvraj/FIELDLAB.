package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM engines for **O49 — Fresnel Diffraction**, **O50 — Fraunhofer Diffraction**,
 * **O54 — Resolving Power**, and **O55 — Rayleigh Criterion**.
 */
data class FresnelParams(
  val apertureWidthMm: Double = 1.0,
  val wavelengthNm: Double = 550.0,
  val screenDistanceM: Double = 0.20,
)

data class FresnelResult(
  val fresnelNumber: Double,
  val firstZoneRadiusMm: Double,
  val zoneCount: Double,
  val onAxisRelativeIntensity: Double,
  val regimeLabel: String,
  val radialProfile: List<Double>,
)

object FresnelDiffractionEngine {
  fun solve(params: FresnelParams): FresnelResult {
    val aMm = params.apertureWidthMm.coerceIn(0.2, 5.0)
    val aM = aMm * 1e-3
    val wlM = params.wavelengthNm.coerceIn(380.0, 750.0) * 1e-9
    val lM = params.screenDistanceM.coerceIn(0.02, 5.0)

    // Circular/slit half-width Fresnel number N_F = (a/2)^2 / (λ L)
    val halfAM = aM * 0.5
    val nf = (halfAM * halfAM) / (wlM * lM)
    val r1Mm = sqrt(wlM * lM) * 1000.0
    // On-axis irradiance for circular aperture: I/I0 = 4 sin²(π N_F / 2)
    val onAxis = 4.0 * sin(PI * nf * 0.5).pow(2)
    val regime = when {
      nf > 1.0 -> "Near-field (Fresnel)"
      nf > 0.1 -> "Transition zone"
      else -> "Far-field (Fraunhofer)"
    }
    // Normalized radial intensity profile across aperture shadow with Fresnel edge ringing.
    val profile = (0..100).map { i ->
      val u = (i / 100.0) * 2.0 - 1.0 // -1..+1 across normalized width (aperture is |u|<=0.5)
      val edgeDist = 0.5 - abs(u)
      val freq = (4.0 + 3.5 * nf).coerceAtMost(24.0)
      if (edgeDist >= 0.0) {
        (0.55 + 0.45 * cos(freq * edgeDist * PI) * (1.0 / (1.0 + 2.0 * edgeDist))).coerceIn(0.0, 1.35)
      } else {
        (0.25 * kotlin.math.exp(edgeDist * (6.0 + 4.0 * nf.coerceAtMost(4.0)))).coerceIn(0.0, 1.0)
      }
    }
    return FresnelResult(
      fresnelNumber = nf,
      firstZoneRadiusMm = r1Mm,
      zoneCount = nf,
      onAxisRelativeIntensity = onAxis,
      regimeLabel = regime,
      radialProfile = profile,
    )
  }
}

data class FraunhoferParams(
  val apertureWidthMm: Double = 0.15,
  val wavelengthNm: Double = 550.0,
  val screenDistanceM: Double = 2.0,
)

data class FraunhoferResult(
  val fraunhoferMinDistanceM: Double,
  val centralMaxHalfAngleDeg: Double,
  val centralMaxWidthMm: Double,
  val isValidFarField: Boolean,
  val intensityProfile: List<Double>,
)

object FraunhoferDiffractionEngine {
  fun solve(params: FraunhoferParams): FraunhoferResult {
    val aM = params.apertureWidthMm.coerceIn(0.04, 1.0) * 1e-3
    val wlM = params.wavelengthNm.coerceIn(380.0, 750.0) * 1e-9
    val lM = params.screenDistanceM.coerceIn(0.2, 6.0)

    val zFraun = (2.0 * aM * aM) / wlM
    val sinFirst = (wlM / aM).coerceAtMost(1.0)
    val halfDeg = kotlin.math.asin(sinFirst) * 180.0 / PI
    val widthMm = 2.0 * lM * (wlM / aM) * 1000.0
    val profile = (-100..100).map { step ->
      val u = step / 100.0 * 3.2 // spans ±3.2 * (λ/a)
      val beta = PI * u
      if (abs(beta) < 1e-6) 1.0 else (sin(beta) / beta).pow(2)
    }
    return FraunhoferResult(
      fraunhoferMinDistanceM = zFraun,
      centralMaxHalfAngleDeg = halfDeg,
      centralMaxWidthMm = widthMm,
      isValidFarField = lM >= zFraun,
      intensityProfile = profile,
    )
  }
}

enum class InstrumentKind(val label: String) {
  TELESCOPE("Telescope"),
  MICROSCOPE("Microscope"),
  GRATING("Grating"),
}

data class ResolvingPowerParams(
  val instrument: InstrumentKind = InstrumentKind.TELESCOPE,
  val apertureOrNa: Double = 100.0, // Telescope D (mm) or Microscope NA (0.1..1.4)
  val wavelengthNm: Double = 550.0,
  val gratingOrderTimesN: Int = 600,
)

data class ResolvingPowerResult(
  val instrument: InstrumentKind,
  val resolvingPower: Double,
  val limitValue: Double,
  val limitUnit: String,
  val formulaLabel: String,
)

object ResolvingPowerEngine {
  fun solve(params: ResolvingPowerParams): ResolvingPowerResult {
    val wlM = params.wavelengthNm.coerceIn(380.0, 750.0) * 1e-9
    return when (params.instrument) {
      InstrumentKind.TELESCOPE -> {
        val dM = params.apertureOrNa.coerceIn(10.0, 500.0) * 1e-3
        val thetaArcsec = (1.22 * wlM / dM) * (180.0 / PI) * 3600.0
        ResolvingPowerResult(
          instrument = InstrumentKind.TELESCOPE,
          resolvingPower = dM / (1.22 * wlM),
          limitValue = thetaArcsec,
          limitUnit = "arcsec",
          formulaLabel = "θ_min = 1.22λ / D",
        )
      }
      InstrumentKind.MICROSCOPE -> {
        val na = params.apertureOrNa.coerceIn(0.10, 1.40)
        val dMinUm = (0.61 * wlM / na) * 1e6
        ResolvingPowerResult(
          instrument = InstrumentKind.MICROSCOPE,
          resolvingPower = na / (0.61 * wlM),
          limitValue = dMinUm,
          limitUnit = "µm",
          formulaLabel = "d_min = 0.61λ / NA",
        )
      }
      InstrumentKind.GRATING -> {
        val r = params.gratingOrderTimesN.coerceIn(20, 10000).toDouble()
        val deltaLambdaNm = params.wavelengthNm.coerceIn(380.0, 750.0) / r
        ResolvingPowerResult(
          instrument = InstrumentKind.GRATING,
          resolvingPower = r,
          limitValue = deltaLambdaNm,
          limitUnit = "nm",
          formulaLabel = "R = mN = λ / Δλ",
        )
      }
    }
  }
}

data class RayleighParams(
  val separationRatioToRayleigh: Double = 1.0, // θ / θ_R
  val wavelengthNm: Double = 550.0,
  val apertureMm: Double = 2.0,
)

enum class ResolutionVerdict(val label: String) {
  RESOLVED("Resolved"),
  JUST_RESOLVED("Rayleigh Limit"),
  SPARROW_LIMIT("Sparrow Dip Lost"),
  UNRESOLVED("Unresolved"),
}

data class RayleighResult(
  val rayleighAngleArcsec: Double,
  val separationAngleArcsec: Double,
  val centralDipRatio: Double, // I(0) / I_peak
  val verdict: ResolutionVerdict,
  val source1Profile: List<Double>,
  val source2Profile: List<Double>,
  val combinedProfile: List<Double>,
)

object RayleighCriterionEngine {
  /** Exact polynomial approximation for J₁(x) valid cleanly for Airy-disc evaluation. */
  internal fun airyIntensity(x: Double): Double {
    val ax = abs(x)
    if (ax < 1e-4) return 1.0
    val j1 = besselJ1(ax)
    val val2 = (2.0 * j1 / ax)
    return (val2 * val2).coerceIn(0.0, 1.0)
  }

  private fun besselJ1(x: Double): Double {
    // Rapidly convergent power series up to x <= 14 (plenty for central Airy lobe + 3 rings).
    var sum = 0.0
    var term = x * 0.5
    var k = 0
    while (k < 28 && abs(term) > 1e-12) {
      sum += term
      k++
      term *= -(x * x * 0.25) / (k.toDouble() * (k + 1.0))
    }
    return sum
  }

  fun solve(params: RayleighParams): RayleighResult {
    val ratio = params.separationRatioToRayleigh.coerceIn(0.2, 2.2)
    val wlM = params.wavelengthNm.coerceIn(380.0, 750.0) * 1e-9
    val dM = params.apertureMm.coerceIn(0.2, 20.0) * 1e-3
    val thetaR = (1.21967 * wlM / dM) * (180.0 / PI) * 3600.0
    val firstZeroX = 3.83170597 // First root of J₁(x)

    val halfSepX = 0.5 * ratio * firstZeroX
    val s1 = ArrayList<Double>(121)
    val s2 = ArrayList<Double>(121)
    val comb = ArrayList<Double>(121)
    var peak = 1e-9
    for (i in 0..120) {
      val x = ((i / 120.0) * 2.0 - 1.0) * 8.5
      val v1 = airyIntensity(x + halfSepX)
      val v2 = airyIntensity(x - halfSepX)
      s1.add(v1)
      s2.add(v2)
      val c = v1 + v2
      if (c > peak) peak = c
      comb.add(c)
    }
    val iCenter = airyIntensity(halfSepX) + airyIntensity(-halfSepX)
    val dipRatio = (iCenter / peak).coerceIn(0.0, 1.0)
    val verdict = when {
      ratio > 1.08 -> ResolutionVerdict.RESOLVED
      ratio >= 0.94 -> ResolutionVerdict.JUST_RESOLVED
      ratio >= 0.74 -> ResolutionVerdict.SPARROW_LIMIT
      else -> ResolutionVerdict.UNRESOLVED
    }
    return RayleighResult(
      rayleighAngleArcsec = thetaR,
      separationAngleArcsec = thetaR * ratio,
      centralDipRatio = dipRatio,
      verdict = verdict,
      source1Profile = s1,
      source2Profile = s2,
      combinedProfile = comb.map { it / peak },
    )
  }
}
