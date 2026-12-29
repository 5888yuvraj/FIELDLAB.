package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure Kotlin/JVM physics engine for **O5 — Laws of Reflection**.
 *
 * Enforces specular reflection on a locally planar mirror with optional surface tilt `alpha`:
 * - Angle of incidence equals angle of reflection: `theta_r = theta_i`.
 * - Incident ray, reflected ray, and surface normal are strictly coplanar (2D plane of incidence).
 * - Total ray angular deviation: `delta = 180° - 2 * theta_i`.
 * - When the mirror tilts by `alpha`, the reflected ray rotates by `2 * alpha` for a fixed
 *   incident ray direction (verified via vector law `r = d - 2 (d · n) n`).
 */
data class ReflectionLawsParams(
  val incidenceAngleDeg: Double = 38.0,
  val surfaceTiltDeg: Double = 0.0,
  val rayLengthMeters: Double = 1.0,
) {
  init {
    require(incidenceAngleDeg.isFinite()) { "incidenceAngleDeg must be finite" }
    require(surfaceTiltDeg.isFinite()) { "surfaceTiltDeg must be finite" }
    require(rayLengthMeters.isFinite() && rayLengthMeters > 0.0) { "rayLengthMeters must be > 0" }
  }
}

data class OpticalVector2D(
  val x: Double,
  val y: Double,
)

data class ReflectionLawsResult(
  val incidenceAngleDeg: Double,
  val reflectionAngleDeg: Double,
  val surfaceTiltDeg: Double,
  val glancingAngleDeg: Double,
  val deviationAngleDeg: Double,
  val rayRotationFromTiltDeg: Double,
  val normalUnit: OpticalVector2D,
  val tangentUnit: OpticalVector2D,
  val incidentDirectionUnit: OpticalVector2D,
  val reflectedDirectionUnit: OpticalVector2D,
  val sourcePoint: OpticalVector2D,
  val reflectedEndPoint: OpticalVector2D,
  val specularResidualDeg: Double,
  val isNormalIncidence: Boolean,
  val isGrazingIncidence: Boolean,
  val totalPathLengthMeters: Double,
)

object ReflectionLawsEngine {
  const val MIN_INCIDENCE_DEG: Double = 0.0
  const val MAX_INCIDENCE_DEG: Double = 88.0
  const val MIN_TILT_DEG: Double = -30.0
  const val MAX_TILT_DEG: Double = 30.0

  fun solve(params: ReflectionLawsParams): ReflectionLawsResult {
    val thetaI = params.incidenceAngleDeg.coerceIn(MIN_INCIDENCE_DEG, MAX_INCIDENCE_DEG)
    val tilt = params.surfaceTiltDeg.coerceIn(MIN_TILT_DEG, MAX_TILT_DEG)
    val rayLen = params.rayLengthMeters.coerceIn(0.2, 5.0)

    val tiltRad = tilt * PI / 180.0
    val thetaIRad = thetaI * PI / 180.0

    // Mirror tangent rotated counterclockwise by tilt; upward normal perpendicular to tangent.
    val tangent = OpticalVector2D(cos(tiltRad), sin(tiltRad))
    val normal = OpticalVector2D(-sin(tiltRad), cos(tiltRad))

    // Incident ray travels from upper-left relative to the mirror normal down to the origin.
    val sourceAngleFromNormal = -thetaIRad
    val sourceDir = OpticalVector2D(
      x = normal.x * cos(sourceAngleFromNormal) + tangent.x * sin(sourceAngleFromNormal),
      y = normal.y * cos(sourceAngleFromNormal) + tangent.y * sin(sourceAngleFromNormal),
    )
    // Unit direction of travel `d` points from source toward the reflection point (0, 0).
    val d = OpticalVector2D(-sourceDir.x, -sourceDir.y)

    // Exact vector law of specular reflection: r = d - 2 (d · n) n
    val dotDN = d.x * normal.x + d.y * normal.y
    val r = OpticalVector2D(
      x = d.x - 2.0 * dotDN * normal.x,
      y = d.y - 2.0 * dotDN * normal.y,
    )

    val dotRN = (r.x * normal.x + r.y * normal.y).coerceIn(-1.0, 1.0)
    val thetaR = kotlin.math.acos(dotRN) * 180.0 / PI
    val glancing = 90.0 - thetaI
    val deviation = 180.0 - 2.0 * thetaI

    return ReflectionLawsResult(
      incidenceAngleDeg = thetaI,
      reflectionAngleDeg = thetaR,
      surfaceTiltDeg = tilt,
      glancingAngleDeg = glancing,
      deviationAngleDeg = deviation,
      rayRotationFromTiltDeg = 2.0 * tilt,
      normalUnit = normal,
      tangentUnit = tangent,
      incidentDirectionUnit = d,
      reflectedDirectionUnit = r,
      sourcePoint = OpticalVector2D(sourceDir.x * rayLen, sourceDir.y * rayLen),
      reflectedEndPoint = OpticalVector2D(r.x * rayLen, r.y * rayLen),
      specularResidualDeg = abs(thetaI - thetaR),
      isNormalIncidence = thetaI <= 0.5,
      isGrazingIncidence = thetaI >= 80.0,
      totalPathLengthMeters = 2.0 * rayLen,
    )
  }
}
