package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan

/**
 * Shared pure Kotlin/JVM paraxial thin-lens engine backing:
 * - **O21 — Convex lenses** (`f > 0`, five object-position zones)
 * - **O22 — Concave lenses** (`f < 0`, always virtual/upright/diminished)
 * - **O23 — Lens formula** (`1/f = 1/d_o + 1/d_i` with hyperbolic `d_i(d_o)` curve)
 * - **O25 — Power of a lens** (`P = 1/f` diopters, parallel-beam deflection `theta = atan(h * P)`)
 */
enum class ThinLensType {
  CONVERGING_CONVEX,
  DIVERGING_CONCAVE,
}

enum class ThinLensRegime {
  BEYOND_2F_REAL_DIMINISHED,
  AT_2F_REAL_SAME_SIZE,
  BETWEEN_F_AND_2F_REAL_MAGNIFIED,
  AT_FOCUS_INFINITY,
  INSIDE_F_VIRTUAL_MAGNIFIED,
  DIVERGING_VIRTUAL_DIMINISHED,
}

data class ThinLensParams(
  val lensType: ThinLensType = ThinLensType.CONVERGING_CONVEX,
  val focalLengthMagnitudeM: Double = 0.5,
  val objectDistanceM: Double = 1.4,
  val objectHeightM: Double = 0.35,
) {
  init {
    require(focalLengthMagnitudeM.isFinite() && focalLengthMagnitudeM > 0.0) {
      "focalLengthMagnitudeM must be > 0"
    }
    require(objectDistanceM.isFinite() && objectDistanceM > 0.0) { "objectDistanceM must be > 0" }
    require(objectHeightM.isFinite() && objectHeightM > 0.0) { "objectHeightM must be > 0" }
  }
}

data class ThinLensResult(
  val lensType: ThinLensType,
  val signedFocalLengthM: Double,
  val opticalPowerDiopters: Double,
  val objectDistanceM: Double,
  val objectHeightM: Double,
  val imageDistanceSignedM: Double?,
  val imageHeightM: Double?,
  val magnification: Double?,
  val objectToImageSeparationM: Double?,
  val regime: ThinLensRegime,
  val isReal: Boolean,
  val isUpright: Boolean,
  val isAtInfinity: Boolean,
)

data class LensPowerResult(
  val powerDiopters: Double,
  val focalLengthMeters: Double?,
  val focalLengthCm: Double?,
  val marginalRayHeightM: Double,
  val deflectionAngleDeg: Double,
  val isConverging: Boolean,
  val isPlano: Boolean,
)

object ThinLensEngine {
  const val MIN_FOCAL_M: Double = 0.25
  const val MAX_FOCAL_M: Double = 1.5
  const val MIN_OBJECT_M: Double = 0.10
  const val MAX_OBJECT_M: Double = 3.2
  private const val INFINITY_TOL = 1e-3

  fun solve(params: ThinLensParams): ThinLensResult {
    val fMag = params.focalLengthMagnitudeM.coerceIn(MIN_FOCAL_M, MAX_FOCAL_M)
    val f = if (params.lensType == ThinLensType.CONVERGING_CONVEX) fMag else -fMag
    val dO = params.objectDistanceM.coerceIn(MIN_OBJECT_M, MAX_OBJECT_M)
    val hO = params.objectHeightM.coerceIn(0.1, 0.75)
    val power = 1.0 / f

    val invDi = (1.0 / f) - (1.0 / dO)
    if (abs(invDi) < INFINITY_TOL) {
      return ThinLensResult(
        lensType = params.lensType,
        signedFocalLengthM = f,
        opticalPowerDiopters = power,
        objectDistanceM = dO,
        objectHeightM = hO,
        imageDistanceSignedM = null,
        imageHeightM = null,
        magnification = null,
        objectToImageSeparationM = null,
        regime = ThinLensRegime.AT_FOCUS_INFINITY,
        isReal = false,
        isUpright = false,
        isAtInfinity = true,
      )
    }

    val dI = 1.0 / invDi
    val mag = -dI / dO
    val hI = mag * hO
    val isReal = dI > 0.0
    val isUpright = mag > 0.0

    val regime = when {
      params.lensType == ThinLensType.DIVERGING_CONCAVE -> ThinLensRegime.DIVERGING_VIRTUAL_DIMINISHED
      !isReal -> ThinLensRegime.INSIDE_F_VIRTUAL_MAGNIFIED
      abs(abs(mag) - 1.0) < 0.03 -> ThinLensRegime.AT_2F_REAL_SAME_SIZE
      abs(mag) > 1.0 -> ThinLensRegime.BETWEEN_F_AND_2F_REAL_MAGNIFIED
      else -> ThinLensRegime.BEYOND_2F_REAL_DIMINISHED
    }

    return ThinLensResult(
      lensType = params.lensType,
      signedFocalLengthM = f,
      opticalPowerDiopters = power,
      objectDistanceM = dO,
      objectHeightM = hO,
      imageDistanceSignedM = dI,
      imageHeightM = hI,
      magnification = mag,
      objectToImageSeparationM = dO + dI,
      regime = regime,
      isReal = isReal,
      isUpright = isUpright,
      isAtInfinity = false,
    )
  }

  /** Evaluates diopter optical power `P = 1/f` and marginal ray deflection at height `h`. */
  fun solvePower(powerDiopters: Double, marginalRayHeightCm: Double = 2.0): LensPowerResult {
    val p = powerDiopters.coerceIn(-10.0, 10.0)
    val hM = marginalRayHeightCm.coerceIn(0.5, 5.0) * 0.01
    val isPlano = abs(p) < 0.02
    val fM = if (isPlano) null else 1.0 / p
    val deflectDeg = atan(hM * p) * 180.0 / PI
    return LensPowerResult(
      powerDiopters = p,
      focalLengthMeters = fM,
      focalLengthCm = fM?.let { it * 100.0 },
      marginalRayHeightM = hM,
      deflectionAngleDeg = deflectDeg,
      isConverging = p > 0.02,
      isPlano = isPlano,
    )
  }

  /** Samples `d_i(d_o)` points for the **O23 Lens formula** curve plot. */
  fun sampleHyperbola(signedFocalLengthM: Double, count: Int = 64): List<Pair<Double, Double>> {
    val f = signedFocalLengthM
    val pts = ArrayList<Pair<Double, Double>>(count)
    for (i in 0 until count) {
      val dO = MIN_OBJECT_M + (MAX_OBJECT_M - MIN_OBJECT_M) * (i.toDouble() / (count - 1))
      val invDi = (1.0 / f) - (1.0 / dO)
      if (abs(invDi) > 0.12) {
        val dI = 1.0 / invDi
        if (abs(dI) <= 4.5) {
          pts.add(dO to dI)
        }
      }
    }
    return pts
  }
}
