package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM physics engine for **O17 — Critical Angle**.
 *
 * Analyzes the transition from partial refraction to total internal reflection (TIR) at a planar
 * optical boundary:
 * - Critical angle exists strictly when `n1 > n2`: `theta_c = arcsin(n2 / n1)`.
 * - Computes exact grazing limit, angle margin `theta1 - theta_c`, evanescent wave penetration
 *   depth `d_p = lambda0 / (2 * pi * sqrt(n1^2 sin^2(theta1) - n2^2))` for `theta1 > theta_c`,
 *   and an angular reflectance/refraction sweep curve across `0°..89°`.
 */
enum class CriticalAngleRegime {
  NO_CRITICAL_ANGLE,
  SUBCRITICAL_TRANSMITTED,
  AT_CRITICAL,
  TOTAL_INTERNAL_REFLECTION,
}

data class CriticalAngleParams(
  val n1: Double = OpticalMediaCatalog.CROWN_GLASS.refractiveIndex,
  val n2: Double = OpticalMediaCatalog.AIR.refractiveIndex,
  val incidenceAngleDeg: Double = 35.0,
  val vacuumWavelengthNm: Double = 589.0,
) {
  init {
    require(n1.isFinite() && n1 >= 1.0) { "n1 must be >= 1.0" }
    require(n2.isFinite() && n2 >= 1.0) { "n2 must be >= 1.0" }
    require(incidenceAngleDeg.isFinite()) { "incidenceAngleDeg must be finite" }
    require(vacuumWavelengthNm.isFinite() && vacuumWavelengthNm > 0.0) { "vacuumWavelengthNm must be > 0" }
  }
}

data class CriticalSweepPoint(
  val incidenceDeg: Double,
  val refractedDeg: Double?,
  val reflectance: Double,
)

data class CriticalAngleResult(
  val n1: Double,
  val n2: Double,
  val incidenceAngleDeg: Double,
  val indexRatioN2OverN1: Double,
  val criticalAngleDeg: Double?,
  val marginFromCriticalDeg: Double?,
  val refractedAngleDeg: Double?,
  val fresnelReflectance: Double,
  val evanescentPenetrationDepthNm: Double?,
  val regime: CriticalAngleRegime,
  val sweep: List<CriticalSweepPoint>,
)

object CriticalAngleEngine {
  private const val CRITICAL_TOLERANCE_DEG = 0.35

  fun solve(params: CriticalAngleParams): CriticalAngleResult {
    val n1 = params.n1.coerceIn(SnellsLawEngine.MIN_INDEX, SnellsLawEngine.MAX_INDEX)
    val n2 = params.n2.coerceIn(SnellsLawEngine.MIN_INDEX, SnellsLawEngine.MAX_INDEX)
    val theta1 = params.incidenceAngleDeg.coerceIn(
      SnellsLawEngine.MIN_ANGLE_DEG,
      SnellsLawEngine.MAX_ANGLE_DEG,
    )
    val lambda0 = params.vacuumWavelengthNm.coerceIn(380.0, 750.0)

    val snell = SnellsLawEngine.solve(
      SnellsLawParams(
        n1 = n1,
        n2 = n2,
        incidenceAngleDeg = theta1,
        vacuumWavelengthNm = lambda0,
      ),
    )

    val criticalDeg = if (n1 > n2 + 1e-6) {
      asin((n2 / n1).coerceIn(-1.0, 1.0)) * 180.0 / PI
    } else {
      null
    }

    val regime = when {
      criticalDeg == null -> CriticalAngleRegime.NO_CRITICAL_ANGLE
      abs(theta1 - criticalDeg) <= CRITICAL_TOLERANCE_DEG -> CriticalAngleRegime.AT_CRITICAL
      theta1 > criticalDeg -> CriticalAngleRegime.TOTAL_INTERNAL_REFLECTION
      else -> CriticalAngleRegime.SUBCRITICAL_TRANSMITTED
    }

    val penetrationDepthNm = if (criticalDeg != null && theta1 > criticalDeg) {
      val s = n1 * sin(theta1 * PI / 180.0)
      val rad = (s * s - n2 * n2).coerceAtLeast(0.0)
      if (rad > 1e-9) lambda0 / (2.0 * PI * sqrt(rad)) else null
    } else {
      null
    }

    val sweep = (0..89 step 1).map { deg ->
      val p = SnellsLawEngine.solve(
        SnellsLawParams(
          n1 = n1,
          n2 = n2,
          incidenceAngleDeg = deg.toDouble(),
          vacuumWavelengthNm = lambda0,
        ),
      )
      CriticalSweepPoint(
        incidenceDeg = deg.toDouble(),
        refractedDeg = p.refractedAngleDeg,
        reflectance = p.fresnelReflectance,
      )
    }

    return CriticalAngleResult(
      n1 = n1,
      n2 = n2,
      incidenceAngleDeg = theta1,
      indexRatioN2OverN1 = n2 / n1,
      criticalAngleDeg = criticalDeg,
      marginFromCriticalDeg = criticalDeg?.let { theta1 - it },
      refractedAngleDeg = snell.refractedAngleDeg,
      fresnelReflectance = snell.fresnelReflectance,
      evanescentPenetrationDepthNm = penetrationDepthNm,
      regime = regime,
      sweep = sweep,
    )
  }
}
