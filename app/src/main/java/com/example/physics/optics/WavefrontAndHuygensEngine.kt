package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM engines for **O39 — Wavefronts** and **O40 — Huygens' Principle**.
 *
 * Distinct physical learning objectives:
 * - **Wavefronts (`O39`)**: spatial surfaces of constant phase across plane, spherical, and
 *   cylindrical geometries, enforcing ray–wavefront orthogonality, optical path length `OPL = n·d`,
 *   and geometric amplitude/intensity attenuation (`I ∝ 1`, `1/r`, `1/r²`).
 * - **Huygens' Principle (`O40`)**: secondary spherical wavelet envelope construction propagating
 *   a wavefront in time `Δt` (`r_w = v·Δt`), explicitly deriving Snell refraction from the ratio of
 *   wavelet radii `r₂/r₁ = v₂/v₁ = n₁/n₂` across a planar boundary.
 */
enum class WavefrontGeometry(val label: String) {
  PLANE("Plane"),
  SPHERICAL("Spherical"),
  CYLINDRICAL("Cylindrical"),
}

data class WavefrontParams(
  val geometry: WavefrontGeometry = WavefrontGeometry.SPHERICAL,
  val wavelengthNm: Double = 550.0,
  val refractiveIndex: Double = 1.0,
  val probeRadiusMm: Double = 2.0,
  val phaseAdvanceCycles: Double = 0.0,
)

data class WavefrontResult(
  val geometry: WavefrontGeometry,
  val mediumWavelengthNm: Double,
  val phaseSpeedMPerS: Double,
  val wavenumberPerUm: Double,
  val opticalPathLengthMm: Double,
  val relativeAmplitudeAtProbe: Double,
  val relativeIntensityAtProbe: Double,
  val phaseShiftDeg: Double,
  val wavefrontCurvaturePerM: Double,
)

object WavefrontEngine {
  private const val C_LIGHT = 2.99792458e8
  private const val REF_RADIUS_MM = 1.0

  fun solve(params: WavefrontParams): WavefrontResult {
    val lambda0 = params.wavelengthNm.coerceIn(380.0, 750.0)
    val n = params.refractiveIndex.coerceIn(1.0, 2.5)
    val rMm = params.probeRadiusMm.coerceIn(0.5, 5.0)
    val lambdaMedNm = lambda0 / n
    val v = C_LIGHT / n
    val kPerUm = (2.0 * PI) / (lambdaMedNm * 1e-3)
    val oplMm = n * rMm

    val (amp, intensity, curvature) = when (params.geometry) {
      WavefrontGeometry.PLANE -> Triple(1.0, 1.0, 0.0)
      WavefrontGeometry.SPHERICAL -> {
        val ratio = REF_RADIUS_MM / rMm
        Triple(ratio, ratio * ratio, 1.0 / (rMm * 1e-3))
      }
      WavefrontGeometry.CYLINDRICAL -> {
        val ratio = sqrt(REF_RADIUS_MM / rMm)
        Triple(ratio, ratio * ratio, 1.0 / (rMm * 1e-3))
      }
    }

    val phaseCycles = (oplMm * 1e6) / lambda0 + params.phaseAdvanceCycles
    val phaseDeg = ((phaseCycles % 1.0) + 1.0) % 1.0 * 360.0

    return WavefrontResult(
      geometry = params.geometry,
      mediumWavelengthNm = lambdaMedNm,
      phaseSpeedMPerS = v,
      wavenumberPerUm = kPerUm,
      opticalPathLengthMm = oplMm,
      relativeAmplitudeAtProbe = amp,
      relativeIntensityAtProbe = intensity,
      phaseShiftDeg = phaseDeg,
      wavefrontCurvaturePerM = curvature,
    )
  }
}

enum class HuygensMode(val label: String) {
  FLAT_PROPAGATION("Flat Propag."),
  REFRACTION_BOUNDARY("Refraction"),
  SINGLE_SLIT_WAVELETS("Aperture Fan"),
}

data class HuygensParams(
  val mode: HuygensMode = HuygensMode.REFRACTION_BOUNDARY,
  val incidenceAngleDeg: Double = 38.0,
  val n1: Double = 1.00,
  val n2: Double = 1.50,
  val timeStepScale: Double = 1.0,
  val waveletCount: Int = 7,
)

data class HuygensResult(
  val mode: HuygensMode,
  val incidenceAngleDeg: Double,
  val refractedAngleDeg: Double?,
  val speedRatioV2OverV1: Double,
  val waveletRadiusRatio: Double,
  val isTotalInternalReflection: Boolean,
  val primaryStepDistanceNorm: Double,
  val secondaryStepDistanceNorm: Double,
  val waveletCount: Int,
  val snellResidual: Double?,
)

object HuygensPrincipleEngine {
  fun solve(params: HuygensParams): HuygensResult {
    val theta1Deg = params.incidenceAngleDeg.coerceIn(0.0, 75.0)
    val n1 = params.n1.coerceIn(1.0, 2.2)
    val n2 = params.n2.coerceIn(1.0, 2.2)
    val dt = params.timeStepScale.coerceIn(0.35, 1.45)
    val count = params.waveletCount.coerceIn(4, 11)

    val theta1Rad = theta1Deg * PI / 180.0
    val ratio = n1 / n2 // v2 / v1 = r2 / r1
    val sinTheta2 = ratio * sin(theta1Rad)
    val isTir = params.mode == HuygensMode.REFRACTION_BOUNDARY && abs(sinTheta2) > 1.0
    val theta2Rad = if (isTir) null else asin(sinTheta2.coerceIn(-1.0, 1.0))
    val theta2Deg = theta2Rad?.let { it * 180.0 / PI }

    val r1 = 0.24 * dt
    val r2 = r1 * ratio
    val residual = if (params.mode == HuygensMode.REFRACTION_BOUNDARY && theta2Rad != null) {
      abs(n1 * sin(theta1Rad) - n2 * sin(theta2Rad))
    } else null

    return HuygensResult(
      mode = params.mode,
      incidenceAngleDeg = theta1Deg,
      refractedAngleDeg = if (params.mode == HuygensMode.REFRACTION_BOUNDARY) theta2Deg else theta1Deg,
      speedRatioV2OverV1 = ratio,
      waveletRadiusRatio = ratio,
      isTotalInternalReflection = isTir,
      primaryStepDistanceNorm = r1,
      secondaryStepDistanceNorm = if (params.mode == HuygensMode.REFRACTION_BOUNDARY) r2 else r1,
      waveletCount = count,
      snellResidual = residual,
    )
  }
}
