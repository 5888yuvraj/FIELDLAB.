package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM engines for optical double-slit & coherence phenomena:
 * - **O42 — Young's Double-Slit Experiment** (with dielectric slab phase-shift insertion)
 * - **O43 — Coherent Sources** (fringe visibility `V`, mutual coherence `|γ₁₂|`, coherence length `L_c`)
 * - **O44 — Fringe Width** (immersion scaling `β = λL / (n·d)` and parametric slope sweeps)
 */
data class YdseParams(
  val wavelengthNm: Double = 550.0,
  val slitSeparationMm: Double = 0.40,
  val screenDistanceM: Double = 1.50,
  val slabThicknessUm: Double = 0.0,
  val slabIndex: Double = 1.50,
)

data class YdseProfileSample(
  val positionMm: Double,
  val normalizedIntensity: Double,
)

data class YdseResult(
  val wavelengthNm: Double,
  val fringeWidthMm: Double,
  val angularSpacingMrad: Double,
  val slabPathShiftUm: Double,
  val centralMaximumShiftMm: Double,
  val fringeOrderShift: Double,
  val intensityProfile: List<YdseProfileSample>,
)

object YoungDoubleSlitEngine {
  fun solve(params: YdseParams): YdseResult {
    val lambdaM = params.wavelengthNm.coerceIn(380.0, 750.0) * 1e-9
    val dM = params.slitSeparationMm.coerceIn(0.10, 2.0) * 1e-3
    val lM = params.screenDistanceM.coerceIn(0.4, 4.0)
    val tM = params.slabThicknessUm.coerceIn(0.0, 12.0) * 1e-6
    val nSlab = params.slabIndex.coerceIn(1.0, 2.2)

    val betaM = lambdaM * lM / dM
    val betaMm = betaM * 1000.0
    val thetaMrad = (lambdaM / dM) * 1000.0
    val deltaOplM = (nSlab - 1.0) * tM
    val orderShift = deltaOplM / lambdaM
    val shiftMm = orderShift * betaMm

    val halfSpanMm = 12.0
    val steps = 120
    val profile = (0..steps).map { idx ->
      val yMm = -halfSpanMm + (2.0 * halfSpanMm * idx / steps)
      val phase = (2.0 * PI / betaMm) * (yMm - shiftMm)
      val intensity = cos(phase * 0.5).let { it * it }
      YdseProfileSample(positionMm = yMm, normalizedIntensity = intensity)
    }

    return YdseResult(
      wavelengthNm = params.wavelengthNm.coerceIn(380.0, 750.0),
      fringeWidthMm = betaMm,
      angularSpacingMrad = thetaMrad,
      slabPathShiftUm = deltaOplM * 1e6,
      centralMaximumShiftMm = shiftMm,
      fringeOrderShift = orderShift,
      intensityProfile = profile,
    )
  }
}

enum class LightSourcePreset(val label: String, val bandwidthNm: Double) {
  HE_NE_LASER("He-Ne Laser", 0.01),
  SODIUM_LAMP("Sodium D Lamp", 0.6),
  FILTERED_LED("Narrow LED", 12.0),
  WHITE_LAMP("Broadband Lamp", 180.0),
}

data class CoherentSourcesParams(
  val sourcePreset: LightSourcePreset = LightSourcePreset.FILTERED_LED,
  val centerWavelengthNm: Double = 550.0,
  val intensity1: Double = 1.0,
  val intensity2: Double = 1.0,
  val pathDifferenceUm: Double = 10.0,
)

data class CoherentSourcesResult(
  val coherenceLengthUm: Double,
  val coherenceTimeFs: Double,
  val temporalDegreeGamma: Double,
  val iMax: Double,
  val iMin: Double,
  val visibility: Double,
  val contrastEnvelope: List<YdseProfileSample>,
)

object CoherentSourcesEngine {
  private const val C_LIGHT = 2.99792458e8

  fun solve(params: CoherentSourcesParams): CoherentSourcesResult {
    val lambdaNm = params.centerWavelengthNm.coerceIn(400.0, 700.0)
    val bwNm = params.sourcePreset.bandwidthNm
    val i1 = params.intensity1.coerceIn(0.05, 2.0)
    val i2 = params.intensity2.coerceIn(0.05, 2.0)
    val opdUm = params.pathDifferenceUm.coerceIn(0.0, 60.0)

    // Gaussian spectral line temporal coherence length L_c = λ² / Δλ (in µm).
    val lcUm = (lambdaNm * lambdaNm / bwNm) * 1e-3
    val tauCFs = ((lcUm * 1e-6) / C_LIGHT) * 1e15
    val gamma = exp(-((opdUm / lcUm.coerceAtLeast(1e-3)).let { it * it } * 0.5))

    val cross = 2.0 * sqrt(i1 * i2) * gamma
    val iSum = i1 + i2
    val iMax = iSum + cross
    val iMin = (iSum - cross).coerceAtLeast(0.0)
    val vis = if (iSum <= 1e-9) 0.0 else (iMax - iMin) / (iMax + iMin)

    val steps = 100
    val curve = (0..steps).map { idx ->
      val y = -5.0 + 10.0 * idx / steps
      val phase = 2.0 * PI * y / 1.4
      val intensity = (iSum + cross * cos(phase)) / (iMax.coerceAtLeast(1e-6))
      YdseProfileSample(y, intensity.coerceIn(0.0, 1.0))
    }

    return CoherentSourcesResult(
      coherenceLengthUm = lcUm,
      coherenceTimeFs = tauCFs,
      temporalDegreeGamma = gamma,
      iMax = iMax,
      iMin = iMin,
      visibility = vis,
      contrastEnvelope = curve,
    )
  }
}

data class FringeWidthParams(
  val wavelengthNm: Double = 589.0,
  val slitSeparationMm: Double = 0.50,
  val screenDistanceM: Double = 1.60,
  val mediumIndex: Double = 1.00,
)

data class FringeWidthResult(
  val airFringeWidthMm: Double,
  val mediumFringeWidthMm: Double,
  val mediumWavelengthNm: Double,
  val angularWidthDeg: Double,
  val fringesPerCm: Double,
  val ratioToAir: Double,
)

object FringeWidthEngine {
  fun solve(params: FringeWidthParams): FringeWidthResult {
    val lambdaNm = params.wavelengthNm.coerceIn(380.0, 750.0)
    val dMm = params.slitSeparationMm.coerceIn(0.10, 2.0)
    val lM = params.screenDistanceM.coerceIn(0.30, 4.0)
    val n = params.mediumIndex.coerceIn(1.0, 2.0)

    val lambdaM = lambdaNm * 1e-9
    val betaAirMm = (lambdaM * lM / (dMm * 1e-3)) * 1000.0
    val betaMedMm = betaAirMm / n
    val angularDeg = atan(betaMedMm * 1e-3 / lM) * 180.0 / PI

    return FringeWidthResult(
      airFringeWidthMm = betaAirMm,
      mediumFringeWidthMm = betaMedMm,
      mediumWavelengthNm = lambdaNm / n,
      angularWidthDeg = angularDeg,
      fringesPerCm = 10.0 / betaMedMm.coerceAtLeast(1e-4),
      ratioToAir = 1.0 / n,
    )
  }
}
