package com.example.physics.optics

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.PI

/**
 * Pure Kotlin/JVM physics engine for **O6 — Plane Mirrors**.
 *
 * Models virtual image formation and full-height observer ray tracing for a vertical plane mirror
 * situated at `x = 0`:
 * - Object sits at `x = -objectDistanceM` spanning `y = [0, objectHeightM]`.
 * - Virtual upright image sits behind the mirror at `x = +objectDistanceM` (`d_i = -d_o`, `m = +1`).
 * - Exact mirror strike heights for an observer eye at `(-observerDistanceM, eyeHeightM)`:
 *   top ray strikes at `y_top = (h_o * d_e + y_e * d_o) / (d_o + d_e)` and foot ray strikes at
 *   `y_bot = (y_e * d_o) / (d_o + d_e)`.
 * - For `d_e = d_o`, `y_top - y_bot = h_o / 2` exactly (independent of distance).
 */
data class PlaneMirrorParams(
  val objectDistanceM: Double = 1.6,
  val objectHeightM: Double = 1.7,
  val observerDistanceM: Double = 1.6,
  val eyeHeightM: Double = 1.55,
) {
  init {
    require(objectDistanceM.isFinite() && objectDistanceM > 0.0) { "objectDistanceM must be > 0" }
    require(objectHeightM.isFinite() && objectHeightM > 0.0) { "objectHeightM must be > 0" }
    require(observerDistanceM.isFinite() && observerDistanceM > 0.0) { "observerDistanceM must be > 0" }
    require(eyeHeightM.isFinite() && eyeHeightM >= 0.0) { "eyeHeightM must be >= 0" }
  }
}

data class PlaneMirrorResult(
  val objectDistanceM: Double,
  val imageDistanceSignedM: Double,
  val objectHeightM: Double,
  val imageHeightM: Double,
  val magnification: Double,
  val objectToImageSeparationM: Double,
  val observerDistanceM: Double,
  val eyeHeightM: Double,
  val topMirrorHitYM: Double,
  val bottomMirrorHitYM: Double,
  val minimumMirrorHeightM: Double,
  val halfObjectHeightM: Double,
  val topRayIncidenceDeg: Double,
  val bottomRayIncidenceDeg: Double,
  val isLaterallyInverted: Boolean,
  val isVirtual: Boolean,
  val isUpright: Boolean,
  val isSelfView: Boolean,
)

object PlaneMirrorEngine {
  const val MIN_DISTANCE_M: Double = 0.5
  const val MAX_DISTANCE_M: Double = 4.0
  const val MIN_HEIGHT_M: Double = 0.6
  const val MAX_HEIGHT_M: Double = 2.4

  fun solve(params: PlaneMirrorParams): PlaneMirrorResult {
    val dO = params.objectDistanceM.coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M)
    val hO = params.objectHeightM.coerceIn(MIN_HEIGHT_M, MAX_HEIGHT_M)
    val dE = params.observerDistanceM.coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M)
    val yE = params.eyeHeightM.coerceIn(0.2, hO.coerceAtLeast(0.2) + 0.4)

    val denom = dO + dE
    // Line from image point (+dO, y_obj) to eye (-dE, yE) intersects mirror plane x = 0 at:
    val yTop = (hO * dE + yE * dO) / denom
    val yBot = (yE * dO) / denom
    val minMirrorHeight = abs(yTop - yBot)

    val topIncidenceDeg = atan(abs(hO - yTop) / dO) * 180.0 / PI
    val botIncidenceDeg = atan(abs(yBot) / dO) * 180.0 / PI

    return PlaneMirrorResult(
      objectDistanceM = dO,
      imageDistanceSignedM = -dO,
      objectHeightM = hO,
      imageHeightM = hO,
      magnification = 1.0,
      objectToImageSeparationM = 2.0 * dO,
      observerDistanceM = dE,
      eyeHeightM = yE,
      topMirrorHitYM = yTop,
      bottomMirrorHitYM = yBot,
      minimumMirrorHeightM = minMirrorHeight,
      halfObjectHeightM = hO * 0.5,
      topRayIncidenceDeg = topIncidenceDeg,
      bottomRayIncidenceDeg = botIncidenceDeg,
      isLaterallyInverted = true,
      isVirtual = true,
      isUpright = true,
      isSelfView = abs(dO - dE) < 1e-3,
    )
  }
}
