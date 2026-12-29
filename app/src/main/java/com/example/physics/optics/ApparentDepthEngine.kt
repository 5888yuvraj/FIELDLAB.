package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * Pure Kotlin/JVM physics engine for **O15 — Apparent Depth**.
 *
 * Models a submerged object at real depth `d_real` in medium `n1` viewed from medium `n2`
 * (typically air) at refracted viewing angle `theta2` from the surface normal:
 * - Paraxial normal-incidence limit: `d_app,0 = d_real * (n2 / n1)`.
 * - Oblique single-ray intersection depth: `d_app,ray = d_real * tan(theta1) / tan(theta2)`.
 * - Meridional (narrow-bundle) apparent depth: `d_app,mer = d_real * (n2 / n1) * (cos(theta2) / cos(theta1))^3`.
 * - Normal apparent upward shift: `shift = d_real * (1 - n2 / n1)`.
 */
data class ApparentDepthParams(
  val realDepthMeters: Double = 2.0,
  val objectMediumN1: Double = OpticalMediaCatalog.WATER.refractiveIndex,
  val observerMediumN2: Double = OpticalMediaCatalog.AIR.refractiveIndex,
  val viewingAngleDeg: Double = 25.0,
) {
  init {
    require(realDepthMeters.isFinite() && realDepthMeters > 0.0) { "realDepthMeters must be > 0" }
    require(objectMediumN1.isFinite() && objectMediumN1 >= 1.0) { "objectMediumN1 must be >= 1.0" }
    require(observerMediumN2.isFinite() && observerMediumN2 >= 1.0) { "observerMediumN2 must be >= 1.0" }
    require(viewingAngleDeg.isFinite()) { "viewingAngleDeg must be finite" }
  }
}

data class ApparentDepthResult(
  val realDepthMeters: Double,
  val objectMediumN1: Double,
  val observerMediumN2: Double,
  val viewingAngleDeg: Double,
  val internalAngleDeg: Double,
  val paraxialApparentDepthM: Double,
  val obliqueRayApparentDepthM: Double,
  val meridionalApparentDepthM: Double,
  val normalShiftM: Double,
  val obliqueShiftM: Double,
  val surfaceOffsetM: Double,
  val isAppearsShallower: Boolean,
  val isAppearsDeeper: Boolean,
)

object ApparentDepthEngine {
  const val MIN_DEPTH_M: Double = 0.2
  const val MAX_DEPTH_M: Double = 6.0
  const val MIN_VIEW_ANGLE_DEG: Double = 0.0
  const val MAX_VIEW_ANGLE_DEG: Double = 75.0

  fun solve(params: ApparentDepthParams): ApparentDepthResult {
    val dReal = params.realDepthMeters.coerceIn(MIN_DEPTH_M, MAX_DEPTH_M)
    val n1 = params.objectMediumN1.coerceIn(1.0, 2.6)
    val n2 = params.observerMediumN2.coerceIn(1.0, 2.6)
    val theta2Deg = params.viewingAngleDeg.coerceIn(MIN_VIEW_ANGLE_DEG, MAX_VIEW_ANGLE_DEG)

    val theta2Rad = theta2Deg * PI / 180.0
    val sin1 = ((n2 / n1) * sin(theta2Rad)).coerceIn(-0.999999, 0.999999)
    val theta1Rad = asin(sin1)
    val theta1Deg = theta1Rad * 180.0 / PI

    val ratio = n2 / n1
    val paraxial = dReal * ratio
    val obliqueRay = if (theta2Deg < 0.25) {
      paraxial
    } else {
      dReal * (tan(theta1Rad) / tan(theta2Rad))
    }
    val cosRatio = (cos(theta2Rad) / cos(theta1Rad).coerceAtLeast(1e-6))
    val meridional = dReal * ratio * cosRatio.pow(3)
    val surfaceOffset = dReal * tan(theta1Rad)

    return ApparentDepthResult(
      realDepthMeters = dReal,
      objectMediumN1 = n1,
      observerMediumN2 = n2,
      viewingAngleDeg = theta2Deg,
      internalAngleDeg = theta1Deg,
      paraxialApparentDepthM = paraxial,
      obliqueRayApparentDepthM = obliqueRay,
      meridionalApparentDepthM = meridional,
      normalShiftM = dReal - paraxial,
      obliqueShiftM = dReal - obliqueRay,
      surfaceOffsetM = surfaceOffset,
      isAppearsShallower = n1 > n2 + 1e-4,
      isAppearsDeeper = n1 < n2 - 1e-4,
    )
  }
}
