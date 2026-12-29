package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.sin

/**
 * Pure Kotlin/JVM physics engine for **O19 — Dispersion of Light** through a triangular optical
 * prism using two-term Cauchy dispersion `n(lambda) = B + C / lambda_um^2`.
 */
enum class PrismGlassPreset(
  val label: String,
  val cauchyB: Double,
  val cauchyC: Double,
) {
  CROWN_BK7("Crown (BK7)", 1.5046, 0.00420),
  FLINT_SF10("Flint (SF10)", 1.6980, 0.01100),
  FUSED_SILICA("Fused Silica", 1.4480, 0.00354),
  DIAMOND("Diamond", 2.3780, 0.01350),
}

data class PrismSpectralRay(
  val wavelengthNm: Double,
  val refractiveIndex: Double,
  val internalR1Deg: Double,
  val internalR2Deg: Double,
  val exitTheta2Deg: Double?,
  val deviationDeg: Double?,
  val isTirAtExit: Boolean,
)

data class PrismDispersionParams(
  val glass: PrismGlassPreset = PrismGlassPreset.FLINT_SF10,
  val apexAngleDeg: Double = 60.0,
  val incidenceAngleDeg: Double = 58.0,
) {
  init {
    require(apexAngleDeg.isFinite() && apexAngleDeg > 0.0) { "apexAngleDeg must be > 0" }
    require(incidenceAngleDeg.isFinite()) { "incidenceAngleDeg must be finite" }
  }
}

data class PrismDispersionResult(
  val glass: PrismGlassPreset,
  val apexAngleDeg: Double,
  val incidenceAngleDeg: Double,
  val nRed: Double,
  val nYellowD: Double,
  val nViolet: Double,
  val abbeNumberVd: Double,
  val minDeviationDegD: Double?,
  val angularSpreadDeg: Double?,
  val spectralRays: List<PrismSpectralRay>,
  val curveWavelengths: List<Pair<Double, Double>>,
)

object PrismDispersionEngine {
  private const val LAMBDA_VIOLET_NM = 400.0
  private const val LAMBDA_F_NM = 486.1
  private const val LAMBDA_D_NM = 587.6
  private const val LAMBDA_C_NM = 656.3
  private const val LAMBDA_RED_NM = 700.0

  private val FAN_WAVELENGTHS_NM = listOf(400.0, 440.0, 480.0, 520.0, 560.0, 600.0, 650.0, 700.0)

  fun refractiveIndexAt(glass: PrismGlassPreset, wavelengthNm: Double): Double {
    val lambdaUm = (wavelengthNm / 1000.0).coerceAtLeast(0.35)
    return glass.cauchyB + glass.cauchyC / (lambdaUm * lambdaUm)
  }

  fun solve(params: PrismDispersionParams): PrismDispersionResult {
    val apexDeg = params.apexAngleDeg.coerceIn(20.0, 75.0)
    val theta1Deg = params.incidenceAngleDeg.coerceIn(15.0, 82.0)
    val glass = params.glass

    val nRed = refractiveIndexAt(glass, LAMBDA_RED_NM)
    val nF = refractiveIndexAt(glass, LAMBDA_F_NM)
    val nD = refractiveIndexAt(glass, LAMBDA_D_NM)
    val nC = refractiveIndexAt(glass, LAMBDA_C_NM)
    val nViolet = refractiveIndexAt(glass, LAMBDA_VIOLET_NM)
    val abbeVd = (nD - 1.0) / abs(nF - nC).coerceAtLeast(1e-9)

    val sinHalf = nD * sin((apexDeg * 0.5) * PI / 180.0)
    val minDevD = if (sinHalf <= 1.0) {
      2.0 * asin(sinHalf) * 180.0 / PI - apexDeg
    } else {
      null
    }

    val rays = FAN_WAVELENGTHS_NM.map { wl ->
      traceRay(glass, apexDeg, theta1Deg, wl)
    }

    val redRay = rays.last()
    val violetRay = rays.first()
    val spread = if (redRay.deviationDeg != null && violetRay.deviationDeg != null) {
      violetRay.deviationDeg - redRay.deviationDeg
    } else {
      null
    }

    val curve = (400..700 step 15).mapNotNull { wl ->
      val r = traceRay(glass, apexDeg, theta1Deg, wl.toDouble())
      r.deviationDeg?.let { wl.toDouble() to it }
    }

    return PrismDispersionResult(
      glass = glass,
      apexAngleDeg = apexDeg,
      incidenceAngleDeg = theta1Deg,
      nRed = nRed,
      nYellowD = nD,
      nViolet = nViolet,
      abbeNumberVd = abbeVd,
      minDeviationDegD = minDevD,
      angularSpreadDeg = spread,
      spectralRays = rays,
      curveWavelengths = curve,
    )
  }

  private fun traceRay(
    glass: PrismGlassPreset,
    apexDeg: Double,
    theta1Deg: Double,
    wavelengthNm: Double,
  ): PrismSpectralRay {
    val n = refractiveIndexAt(glass, wavelengthNm)
    val t1Rad = theta1Deg * PI / 180.0
    val r1Deg = asin((sin(t1Rad) / n).coerceIn(-1.0, 1.0)) * 180.0 / PI
    val r2Deg = apexDeg - r1Deg
    val sinExit = n * sin(r2Deg * PI / 180.0)
    if (abs(sinExit) > 1.0 + 1e-12) {
      return PrismSpectralRay(
        wavelengthNm = wavelengthNm,
        refractiveIndex = n,
        internalR1Deg = r1Deg,
        internalR2Deg = r2Deg,
        exitTheta2Deg = null,
        deviationDeg = null,
        isTirAtExit = true,
      )
    }
    val exitDeg = asin(sinExit.coerceIn(-1.0, 1.0)) * 180.0 / PI
    val devDeg = theta1Deg + exitDeg - apexDeg
    return PrismSpectralRay(
      wavelengthNm = wavelengthNm,
      refractiveIndex = n,
      internalR1Deg = r1Deg,
      internalR2Deg = r2Deg,
      exitTheta2Deg = exitDeg,
      deviationDeg = devDeg,
      isTirAtExit = false,
    )
  }
}
