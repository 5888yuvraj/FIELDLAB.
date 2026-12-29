package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM physics engine for **O14 — Snell's Law** across a planar dielectric interface.
 *
 * Computes:
 * - `n1 sin(theta1) = n2 sin(theta2)`
 * - Phase velocity `v = c / n`, wavelength `lambda = lambda0 / n`, invariant frequency `f = c / lambda0`
 * - Exact unpolarized Fresnel reflectance `R = 0.5 * (Rs + Rp)` and transmittance `T = 1 - R`
 * - Exact detection of total internal reflection when `n1 * sin(theta1) > n2`.
 */
enum class RefractionRegime {
  TOWARD_NORMAL,
  AWAY_FROM_NORMAL,
  UNDEVIATED_NORMAL,
  UNDEVIATED_MATCHED,
  TOTAL_INTERNAL_REFLECTION,
}

data class SnellsLawParams(
  val n1: Double = OpticalMediaCatalog.AIR.refractiveIndex,
  val n2: Double = OpticalMediaCatalog.CROWN_GLASS.refractiveIndex,
  val incidenceAngleDeg: Double = 42.0,
  val vacuumWavelengthNm: Double = 589.0,
) {
  init {
    require(n1.isFinite() && n1 >= 1.0) { "n1 must be >= 1.0" }
    require(n2.isFinite() && n2 >= 1.0) { "n2 must be >= 1.0" }
    require(incidenceAngleDeg.isFinite()) { "incidenceAngleDeg must be finite" }
    require(vacuumWavelengthNm.isFinite() && vacuumWavelengthNm > 0.0) { "vacuumWavelengthNm must be > 0" }
  }
}

data class SnellsLawResult(
  val n1: Double,
  val n2: Double,
  val incidenceAngleDeg: Double,
  val refractedAngleDeg: Double?,
  val criticalAngleDeg: Double?,
  val deviationAngleDeg: Double?,
  val sinTheta2Raw: Double,
  val isTotalInternalReflection: Boolean,
  val speed1MPerS: Double,
  val speed2MPerS: Double,
  val wavelength1Nm: Double,
  val wavelength2Nm: Double,
  val frequencyTHz: Double,
  val fresnelReflectance: Double,
  val fresnelTransmittance: Double,
  val regime: RefractionRegime,
)

object SnellsLawEngine {
  const val MIN_INDEX: Double = 1.0
  const val MAX_INDEX: Double = 2.6
  const val MIN_ANGLE_DEG: Double = 0.0
  const val MAX_ANGLE_DEG: Double = 89.0

  fun solve(params: SnellsLawParams): SnellsLawResult {
    val n1 = params.n1.coerceIn(MIN_INDEX, MAX_INDEX)
    val n2 = params.n2.coerceIn(MIN_INDEX, MAX_INDEX)
    val theta1Deg = params.incidenceAngleDeg.coerceIn(MIN_ANGLE_DEG, MAX_ANGLE_DEG)
    val lambda0 = params.vacuumWavelengthNm.coerceIn(380.0, 750.0)

    val theta1Rad = theta1Deg * PI / 180.0
    val sinTheta2Raw = (n1 / n2) * sin(theta1Rad)
    val criticalDeg = if (n1 > n2) asin((n2 / n1).coerceIn(-1.0, 1.0)) * 180.0 / PI else null

    val v1 = OpticalMediaCatalog.SPEED_OF_LIGHT_M_PER_S / n1
    val v2 = OpticalMediaCatalog.SPEED_OF_LIGHT_M_PER_S / n2
    val lambda1 = lambda0 / n1
    val lambda2 = lambda0 / n2
    val freqTHz = (OpticalMediaCatalog.SPEED_OF_LIGHT_M_PER_S / (lambda0 * 1e-9)) * 1e-12

    if (sinTheta2Raw > 1.0 + 1e-12) {
      return SnellsLawResult(
        n1 = n1,
        n2 = n2,
        incidenceAngleDeg = theta1Deg,
        refractedAngleDeg = null,
        criticalAngleDeg = criticalDeg,
        deviationAngleDeg = null,
        sinTheta2Raw = sinTheta2Raw,
        isTotalInternalReflection = true,
        speed1MPerS = v1,
        speed2MPerS = v2,
        wavelength1Nm = lambda1,
        wavelength2Nm = lambda2,
        frequencyTHz = freqTHz,
        fresnelReflectance = 1.0,
        fresnelTransmittance = 0.0,
        regime = RefractionRegime.TOTAL_INTERNAL_REFLECTION,
      )
    }

    val clampedSin2 = sinTheta2Raw.coerceIn(-1.0, 1.0)
    val theta2Rad = asin(clampedSin2)
    val theta2Deg = theta2Rad * 180.0 / PI
    val deviation = abs(theta1Deg - theta2Deg)

    val cos1 = cos(theta1Rad)
    val cos2 = sqrt((1.0 - clampedSin2 * clampedSin2).coerceAtLeast(0.0))
    val reflectance = unpolarizedFresnelReflectance(n1, n2, cos1, cos2)

    val regime = when {
      theta1Deg <= 0.1 -> RefractionRegime.UNDEVIATED_NORMAL
      abs(n1 - n2) < 1e-4 -> RefractionRegime.UNDEVIATED_MATCHED
      n2 > n1 -> RefractionRegime.TOWARD_NORMAL
      else -> RefractionRegime.AWAY_FROM_NORMAL
    }

    return SnellsLawResult(
      n1 = n1,
      n2 = n2,
      incidenceAngleDeg = theta1Deg,
      refractedAngleDeg = theta2Deg,
      criticalAngleDeg = criticalDeg,
      deviationAngleDeg = deviation,
      sinTheta2Raw = sinTheta2Raw,
      isTotalInternalReflection = false,
      speed1MPerS = v1,
      speed2MPerS = v2,
      wavelength1Nm = lambda1,
      wavelength2Nm = lambda2,
      frequencyTHz = freqTHz,
      fresnelReflectance = reflectance,
      fresnelTransmittance = 1.0 - reflectance,
      regime = regime,
    )
  }

  /** Computes unpolarized Fresnel reflectance `R = 0.5 * (Rs + Rp)` at a non-magnetic boundary. */
  fun unpolarizedFresnelReflectance(n1: Double, n2: Double, cos1: Double, cos2: Double): Double {
    val rsDen = n1 * cos1 + n2 * cos2
    val rpDen = n1 * cos2 + n2 * cos1
    val rs = if (rsDen > 1e-12) ((n1 * cos1 - n2 * cos2) / rsDen).pow(2) else 1.0
    val rp = if (rpDen > 1e-12) ((n1 * cos2 - n2 * cos1) / rpDen).pow(2) else 1.0
    return (0.5 * (rs + rp)).coerceIn(0.0, 1.0)
  }
}
