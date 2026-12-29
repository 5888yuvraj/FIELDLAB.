package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.pow

/**
 * Pure Kotlin/JVM engines for optical instruments:
 * - **O30 — Compound Microscopes**
 * - **O31 — Astronomical Telescopes** (Keplerian refractor)
 * - **O33 — Reflecting Telescopes** (Newtonian / Cassegrain with central obstruction)
 */
data class CompoundMicroscopeParams(
  val objectiveFocalMm: Double = 8.0,
  val eyepieceFocalMm: Double = 25.0,
  val tubeLengthMm: Double = 160.0,
  val numericalAperture: Double = 0.65,
  val wavelengthNm: Double = 550.0,
  val nearPointAccommodated: Boolean = false,
)

data class CompoundMicroscopeResult(
  val objectiveMagnification: Double,
  val eyepieceMagnification: Double,
  val totalMagnification: Double,
  val workingDistanceMm: Double,
  val physicalLengthMm: Double,
  val numericalAperture: Double,
  val rayleighResolutionUm: Double,
  val maxUsefulMagnification: Double,
)

object CompoundMicroscopeEngine {
  private const val NEAR_POINT_MM = 250.0

  fun solve(params: CompoundMicroscopeParams): CompoundMicroscopeResult {
    val fo = params.objectiveFocalMm.coerceIn(2.0, 40.0)
    val fe = params.eyepieceFocalMm.coerceIn(10.0, 60.0)
    val tubeL = params.tubeLengthMm.coerceIn(100.0, 220.0)
    val na = params.numericalAperture.coerceIn(0.10, 1.40)
    val wlUm = params.wavelengthNm.coerceIn(400.0, 700.0) * 1e-3

    val mObj = -tubeL / fo
    val mEye = if (params.nearPointAccommodated) 1.0 + NEAR_POINT_MM / fe else NEAR_POINT_MM / fe
    val mTotal = mObj * mEye
    // Object sits just outside objective focal length: 1/d_o = 1/f_o - 1/(L + f_o)
    val dI1 = tubeL + fo
    val dO1 = 1.0 / ((1.0 / fo) - (1.0 / dI1))
    val resolutionUm = 0.61 * wlUm / na
    val physLen = dI1 + if (params.nearPointAccommodated) (fe * NEAR_POINT_MM) / (fe + NEAR_POINT_MM) else fe

    return CompoundMicroscopeResult(
      objectiveMagnification = mObj,
      eyepieceMagnification = mEye,
      totalMagnification = mTotal,
      workingDistanceMm = dO1,
      physicalLengthMm = physLen,
      numericalAperture = na,
      rayleighResolutionUm = resolutionUm,
      maxUsefulMagnification = 1000.0 * na,
    )
  }
}

data class AstronomicalTelescopeParams(
  val objectiveFocalMm: Double = 900.0,
  val eyepieceFocalMm: Double = 25.0,
  val objectiveDiameterMm: Double = 100.0,
  val wavelengthNm: Double = 550.0,
  val nearPointAccommodated: Boolean = false,
)

data class AstronomicalTelescopeResult(
  val angularMagnification: Double,
  val tubeLengthMm: Double,
  val fRatio: Double,
  val exitPupilMm: Double,
  val rayleighLimitArcsec: Double,
  val lightGatheringFactor: Double,
  val isImageInverted: Boolean,
)

object AstronomicalTelescopeEngine {
  private const val NEAR_POINT_MM = 250.0
  private const val HUMAN_DARK_PUPIL_MM = 7.0

  fun solve(params: AstronomicalTelescopeParams): AstronomicalTelescopeResult {
    val fo = params.objectiveFocalMm.coerceIn(300.0, 2500.0)
    val fe = params.eyepieceFocalMm.coerceIn(5.0, 60.0)
    val dObj = params.objectiveDiameterMm.coerceIn(40.0, 350.0)
    val wlM = params.wavelengthNm.coerceIn(400.0, 700.0) * 1e-9

    val mag = if (params.nearPointAccommodated) -(fo / fe) * (1.0 + fe / NEAR_POINT_MM) else -(fo / fe)
    val eyeDist = if (params.nearPointAccommodated) (fe * NEAR_POINT_MM) / (fe + NEAR_POINT_MM) else fe
    val exitPupil = dObj / kotlin.math.abs(mag).coerceAtLeast(1e-3)
    val thetaRad = 1.22 * wlM / (dObj * 1e-3)
    val thetaArcsec = thetaRad * (180.0 / PI) * 3600.0
    val gathering = (dObj / HUMAN_DARK_PUPIL_MM).pow(2)

    return AstronomicalTelescopeResult(
      angularMagnification = mag,
      tubeLengthMm = fo + eyeDist,
      fRatio = fo / dObj,
      exitPupilMm = exitPupil,
      rayleighLimitArcsec = thetaArcsec,
      lightGatheringFactor = gathering,
      isImageInverted = true,
    )
  }
}

enum class ReflectorDesign(val label: String) {
  NEWTONIAN("Newtonian"),
  CASSEGRAIN("Cassegrain"),
}

data class ReflectingTelescopeParams(
  val design: ReflectorDesign = ReflectorDesign.NEWTONIAN,
  val primaryDiameterMm: Double = 200.0,
  val primaryFocalMm: Double = 1000.0,
  val secondaryMultiplier: Double = 3.0,
  val obstructionRatio: Double = 0.25,
  val eyepieceFocalMm: Double = 20.0,
)

data class ReflectingTelescopeResult(
  val design: ReflectorDesign,
  val effectiveFocalMm: Double,
  val primaryRadiusMm: Double,
  val angularMagnification: Double,
  val effectiveFRatio: Double,
  val effectiveCollectingAreaCm2: Double,
  val obstructionLossPercent: Double,
  val exitPupilMm: Double,
  val chromaticAberrationMm: Double,
)

object ReflectingTelescopeEngine {
  fun solve(params: ReflectingTelescopeParams): ReflectingTelescopeResult {
    val dPri = params.primaryDiameterMm.coerceIn(75.0, 600.0)
    val f1 = params.primaryFocalMm.coerceIn(400.0, 3000.0)
    val mult = if (params.design == ReflectorDesign.CASSEGRAIN) params.secondaryMultiplier.coerceIn(2.0, 6.0) else 1.0
    val eps = params.obstructionRatio.coerceIn(0.10, 0.45)
    val fe = params.eyepieceFocalMm.coerceIn(6.0, 50.0)

    val fEff = f1 * mult
    val mag = fEff / fe
    val areaMm2 = (PI / 4.0) * dPri * dPri * (1.0 - eps * eps)
    val lossPct = eps * eps * 100.0

    return ReflectingTelescopeResult(
      design = params.design,
      effectiveFocalMm = fEff,
      primaryRadiusMm = 2.0 * f1,
      angularMagnification = mag,
      effectiveFRatio = fEff / dPri,
      effectiveCollectingAreaCm2 = areaMm2 * 0.01,
      obstructionLossPercent = lossPct,
      exitPupilMm = dPri / mag.coerceAtLeast(1e-3),
      chromaticAberrationMm = 0.0, // Pure reflection is strictly achromatic.
    )
  }
}
