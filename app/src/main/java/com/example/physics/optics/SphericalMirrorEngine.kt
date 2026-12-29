package com.example.physics.optics

import kotlin.math.abs

/**
 * Pure Kotlin/JVM physics engine for **O10 — Mirror Formula** (paraxial spherical mirrors).
 *
 * Uses the standard optics sign convention with mirror vertex at `x = 0` and real object side at
 * `x < 0`:
 * - Concave mirror: `f > 0`, `R = 2f > 0` (focus and center on the real/front side `x < 0`).
 * - Convex mirror: `f < 0`, `R = 2f < 0` (focus and center behind the mirror `x > 0`).
 * - Mirror equation: `1/f = 1/d_o + 1/d_i`.
 * - Lateral magnification: `m = -d_i / d_o = h_i / h_o`.
 */
enum class SphericalMirrorType {
  CONCAVE,
  CONVEX,
}

enum class SphericalImageRegime {
  REAL_INVERTED_DIMINISHED,
  REAL_INVERTED_SAME_SIZE,
  REAL_INVERTED_MAGNIFIED,
  AT_INFINITY,
  VIRTUAL_UPRIGHT_MAGNIFIED,
  VIRTUAL_UPRIGHT_DIMINISHED,
}

data class SphericalMirrorParams(
  val mirrorType: SphericalMirrorType = SphericalMirrorType.CONCAVE,
  val focalLengthMagnitudeM: Double = 0.5,
  val objectDistanceM: Double = 1.4,
  val objectHeightM: Double = 0.4,
) {
  init {
    require(focalLengthMagnitudeM.isFinite() && focalLengthMagnitudeM > 0.0) {
      "focalLengthMagnitudeM must be > 0"
    }
    require(objectDistanceM.isFinite() && objectDistanceM > 0.0) { "objectDistanceM must be > 0" }
    require(objectHeightM.isFinite() && objectHeightM > 0.0) { "objectHeightM must be > 0" }
  }
}

data class SphericalMirrorResult(
  val mirrorType: SphericalMirrorType,
  val signedFocalLengthM: Double,
  val signedRadiusM: Double,
  val objectDistanceM: Double,
  val objectHeightM: Double,
  val imageDistanceSignedM: Double?,
  val imageHeightM: Double?,
  val magnification: Double?,
  val opticalPowerDiopters: Double,
  val regime: SphericalImageRegime,
  val isReal: Boolean,
  val isUpright: Boolean,
  val isAtInfinity: Boolean,
)

object SphericalMirrorEngine {
  const val MIN_FOCAL_M: Double = 0.25
  const val MAX_FOCAL_M: Double = 1.5
  const val MIN_OBJECT_DIST_M: Double = 0.1
  const val MAX_OBJECT_DIST_M: Double = 3.0
  const val MIN_OBJECT_HEIGHT_M: Double = 0.15
  const val MAX_OBJECT_HEIGHT_M: Double = 0.75
  private const val INFINITY_TOLERANCE = 1e-3

  fun solve(params: SphericalMirrorParams): SphericalMirrorResult {
    val fMag = params.focalLengthMagnitudeM.coerceIn(MIN_FOCAL_M, MAX_FOCAL_M)
    val f = if (params.mirrorType == SphericalMirrorType.CONCAVE) fMag else -fMag
    val r = 2.0 * f
    val dO = params.objectDistanceM.coerceIn(MIN_OBJECT_DIST_M, MAX_OBJECT_DIST_M)
    val hO = params.objectHeightM.coerceIn(MIN_OBJECT_HEIGHT_M, MAX_OBJECT_HEIGHT_M)

    val power = 1.0 / f
    val invDi = (1.0 / f) - (1.0 / dO)
    if (abs(invDi) < INFINITY_TOLERANCE) {
      return SphericalMirrorResult(
        mirrorType = params.mirrorType,
        signedFocalLengthM = f,
        signedRadiusM = r,
        objectDistanceM = dO,
        objectHeightM = hO,
        imageDistanceSignedM = null,
        imageHeightM = null,
        magnification = null,
        opticalPowerDiopters = power,
        regime = SphericalImageRegime.AT_INFINITY,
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
      params.mirrorType == SphericalMirrorType.CONVEX -> SphericalImageRegime.VIRTUAL_UPRIGHT_DIMINISHED
      !isReal -> SphericalImageRegime.VIRTUAL_UPRIGHT_MAGNIFIED
      abs(abs(mag) - 1.0) < 0.03 -> SphericalImageRegime.REAL_INVERTED_SAME_SIZE
      abs(mag) > 1.0 -> SphericalImageRegime.REAL_INVERTED_MAGNIFIED
      else -> SphericalImageRegime.REAL_INVERTED_DIMINISHED
    }

    return SphericalMirrorResult(
      mirrorType = params.mirrorType,
      signedFocalLengthM = f,
      signedRadiusM = r,
      objectDistanceM = dO,
      objectHeightM = hO,
      imageDistanceSignedM = dI,
      imageHeightM = hI,
      magnification = mag,
      opticalPowerDiopters = power,
      regime = regime,
      isReal = isReal,
      isUpright = isUpright,
      isAtInfinity = false,
    )
  }
}
