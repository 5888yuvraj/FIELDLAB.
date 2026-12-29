package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM engines for Wave Optics interferometry and multi-slit diffraction:
 * - **O45 — Thin-Film Interference** (Airy reflection phase shifts, AR coating `R(λ)` spectrum)
 * - **O46 — Newton's Rings** (air/liquid wedge thickness `r²/(2R)`, `D_m²` slope vs order)
 * - **O47 — Michelson Interferometer** (OPD `2 n Δd`, Haidinger circular fringes, shift count `N`)
 * - **O53 — Diffraction Gratings** (`d sin θ = mλ`, `N`-slit sharpness, resolving power `R = m·N`)
 */
enum class ThinFilmPreset(val label: String, val n1: Double, val n2: Double, val n3: Double) {
  SOAP_BUBBLE("Soap Film", 1.00, 1.33, 1.00),
  AR_COATING("MgF₂ on Glass", 1.00, 1.38, 1.52),
  OIL_ON_WATER("Oil on Water", 1.00, 1.48, 1.33),
  HIGH_INDEX("TiO₂ on Glass", 1.00, 2.20, 1.52),
}

data class ThinFilmParams(
  val preset: ThinFilmPreset = ThinFilmPreset.SOAP_BUBBLE,
  val thicknessNm: Double = 240.0,
  val incidenceAngleDeg: Double = 15.0,
  val targetWavelengthNm: Double = 550.0,
)

data class SpectralReflectSample(
  val wavelengthNm: Double,
  val reflectance: Double,
)

data class ThinFilmResult(
  val preset: ThinFilmPreset,
  val n1: Double,
  val n2: Double,
  val n3: Double,
  val refractedAngleDeg: Double,
  val opticalPathDiffNm: Double,
  val hasHalfWaveShift: Boolean,
  val reflectanceAtTarget: Double,
  val dominantConstructiveNm: Double,
  val spectrum: List<SpectralReflectSample>,
)

object ThinFilmEngine {
  fun solve(params: ThinFilmParams): ThinFilmResult {
    val n1 = params.preset.n1
    val n2 = params.preset.n2
    val n3 = params.preset.n3
    val tNm = params.thicknessNm.coerceIn(40.0, 900.0)
    val theta1Rad = params.incidenceAngleDeg.coerceIn(0.0, 65.0) * PI / 180.0
    val theta2Rad = asin((n1 * sin(theta1Rad) / n2).coerceIn(-1.0, 1.0))

    val shift1 = n2 > n1
    val shift2 = n3 > n2
    val netHalfWaveShift = shift1 != shift2

    val r1 = (n1 - n2) / (n1 + n2)
    val r2 = (n2 - n3) / (n2 + n3)
    val opdGeom = 2.0 * n2 * tNm * cos(theta2Rad)

    fun reflectanceAt(wlNm: Double): Double {
      val delta = (2.0 * PI * opdGeom) / wlNm
      // Exact two-beam Airy slab reflectance formula (r1, r2 carry exact reflection sign!).
      val num = r1 * r1 + r2 * r2 + 2.0 * r1 * r2 * cos(delta)
      val den = 1.0 + r1 * r1 * r2 * r2 + 2.0 * r1 * r2 * cos(delta)
      return (num / den.coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)
    }

    val curve = (380..740 step 10).map { wl ->
      SpectralReflectSample(wl.toDouble(), reflectanceAt(wl.toDouble()))
    }
    val peak = curve.maxByOrNull { it.reflectance }?.wavelengthNm ?: 550.0
    val targetR = reflectanceAt(params.targetWavelengthNm.coerceIn(380.0, 740.0))

    return ThinFilmResult(
      preset = params.preset,
      n1 = n1,
      n2 = n2,
      n3 = n3,
      refractedAngleDeg = theta2Rad * 180.0 / PI,
      opticalPathDiffNm = opdGeom,
      hasHalfWaveShift = netHalfWaveShift,
      reflectanceAtTarget = targetR,
      dominantConstructiveNm = peak,
      spectrum = curve,
    )
  }
}

data class NewtonsRingsParams(
  val wavelengthNm: Double = 589.0,
  val lensRadiusM: Double = 1.00,
  val gapIndex: Double = 1.00,
  val highlightOrder: Int = 5,
)

data class NewtonsRingsResult(
  val darkRadiiMm: List<Double>,
  val brightRadiiMm: List<Double>,
  val highlightedDarkDiameterMm: Double,
  val highlightedAirGapUm: Double,
  val dmSquaredSlopeMm2: Double,
)

object NewtonsRingsEngine {
  fun solve(params: NewtonsRingsParams): NewtonsRingsResult {
    val lambdaM = params.wavelengthNm.coerceIn(400.0, 700.0) * 1e-9
    val rLensM = params.lensRadiusM.coerceIn(0.25, 4.0)
    val n = params.gapIndex.coerceIn(1.0, 1.8)
    val order = params.highlightOrder.coerceIn(1, 10)

    val dark = (1..10).map { m -> sqrt(m * lambdaM * rLensM / n) * 1000.0 }
    val bright = (1..10).map { m -> sqrt((m - 0.5) * lambdaM * rLensM / n) * 1000.0 }
    val dMm = 2.0 * dark[order - 1]
    val gapUm = (dark[order - 1] * 1e-3).pow(2) / (2.0 * rLensM) * 1e6
    val slopeMm2 = (4.0 * lambdaM * rLensM / n) * 1e6

    return NewtonsRingsResult(
      darkRadiiMm = dark,
      brightRadiiMm = bright,
      highlightedDarkDiameterMm = dMm,
      highlightedAirGapUm = gapUm,
      dmSquaredSlopeMm2 = slopeMm2,
    )
  }
}

data class MichelsonParams(
  val wavelengthNm: Double = 632.8,
  val mirrorShiftUm: Double = 1.50,
  val cellIndex: Double = 1.00,
)

data class MichelsonResult(
  val opticalPathDiffUm: Double,
  val fringeShiftCount: Double,
  val centerIntensity: Double,
  val fractionalPhaseRad: Double,
  val ringIntensities: List<Double>,
)

object MichelsonEngine {
  fun solve(params: MichelsonParams): MichelsonResult {
    val lambdaUm = params.wavelengthNm.coerceIn(400.0, 700.0) * 1e-3
    val deltaDUm = params.mirrorShiftUm.coerceIn(0.0, 10.0)
    val n = params.cellIndex.coerceIn(1.0, 1.5)

    val opdUm = 2.0 * n * deltaDUm
    val shiftCount = opdUm / lambdaUm
    val phaseRad = 2.0 * PI * shiftCount
    val centerI = cos(phaseRad * 0.5).let { it * it }

    // Radial Haidinger fringe intensity samples from center to edge (0..1).
    val rings = (0..60).map { idx ->
      val r = idx / 60.0
      val ringPhase = phaseRad - r * r * (2.0 * PI * 5.0)
      cos(ringPhase * 0.5).let { it * it }
    }

    return MichelsonResult(
      opticalPathDiffUm = opdUm,
      fringeShiftCount = shiftCount,
      centerIntensity = centerI,
      fractionalPhaseRad = phaseRad % (2.0 * PI),
      ringIntensities = rings,
    )
  }
}

data class GratingParams(
  val linesPerMm: Double = 600.0,
  val slitCountN: Int = 8,
  val wavelengthNm: Double = 550.0,
  val diffractionOrder: Int = 1,
)

data class GratingAngleSample(
  val angleDeg: Double,
  val normalizedIntensity: Double,
)

data class GratingResult(
  val grooveSpacingUm: Double,
  val orderAngleDeg: Double?,
  val maxVisibleOrder: Int,
  val resolvingPowerR: Int,
  val minResolvableDeltaLambdaNm: Double,
  val angularDispersionDegPerNm: Double?,
  val spectrumProfile: List<GratingAngleSample>,
)

object DiffractionGratingEngine {
  fun solve(params: GratingParams): GratingResult {
    val linesMm = params.linesPerMm.coerceIn(100.0, 1500.0)
    val dM = 1e-3 / linesMm
    val nSlits = params.slitCountN.coerceIn(2, 24)
    val wlNm = params.wavelengthNm.coerceIn(380.0, 750.0)
    val wlM = wlNm * 1e-9
    val maxOrder = ((dM / wlM) + 1e-9).toInt().coerceAtLeast(0)
    val m = params.diffractionOrder.coerceIn(1, maxOrder.coerceAtLeast(1))

    val sinTheta = m * wlM / dM
    val thetaDeg = if (abs(sinTheta) <= 1.0) asin(sinTheta) * 180.0 / PI else null
    val rPower = m * nSlits
    val deltaWl = wlNm / rPower.coerceAtLeast(1)
    val angDisp = thetaDeg?.let {
      val rad = it * PI / 180.0
      (m / (dM * cos(rad).coerceAtLeast(0.05))) * (180.0 / PI) * 1e-9
    }

    // N-slit principal & secondary maxima intensity profile across -75°..+75°.
    val samples = (-150..150).map { step ->
      val angDeg = step * 0.5
      val rad = angDeg * PI / 180.0
      val alpha = PI * dM * sin(rad) / wlM
      val s = sin(alpha)
      val multi = if (abs(s) < 1e-6) 1.0 else (sin(nSlits * alpha) / (nSlits * s)).let { it * it }
      // Mild single-groove envelope (a = d/4)
      val beta = 0.25 * alpha
      val env = if (abs(beta) < 1e-6) 1.0 else (sin(beta) / beta).let { it * it }
      GratingAngleSample(angDeg, (multi * env).coerceIn(0.0, 1.0))
    }

    return GratingResult(
      grooveSpacingUm = dM * 1e6,
      orderAngleDeg = thetaDeg,
      maxVisibleOrder = maxOrder,
      resolvingPowerR = rPower,
      minResolvableDeltaLambdaNm = deltaWl,
      angularDispersionDegPerNm = angDisp,
      spectrumProfile = samples,
    )
  }
}
