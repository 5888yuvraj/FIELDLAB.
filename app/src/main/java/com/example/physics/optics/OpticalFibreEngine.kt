package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure Kotlin/JVM physics engine for **O18 — Optical Fibres** (step-index dielectric waveguide).
 *
 * Computes:
 * - Numerical aperture: `NA = sqrt(n_core^2 - n_clad^2)` (when `n_core > n_clad`)
 * - Acceptance angle in external medium `n0`: `theta_acc = arcsin(min(1, NA / n0))`
 * - Core-cladding critical angle: `theta_c = arcsin(n_clad / n_core)`
 * - Fractional index step: `Delta = (n_core - n_clad) / n_core`
 * - Normalized frequency V-number: `V = (2*pi*a / lambda0) * NA`
 * - Intermodal pulse broadening over length `L`: `Delta_t = (L/c) * (n_core^2 / n_clad - n_core)`
 */
data class OpticalFibreParams(
  val coreIndex: Double = 1.480,
  val claddingIndex: Double = 1.460,
  val externalIndex: Double = OpticalMediaCatalog.AIR.refractiveIndex,
  val launchAngleDeg: Double = 10.0,
  val coreDiameterUm: Double = 50.0,
  val wavelengthNm: Double = 850.0,
  val fibreLengthKm: Double = 1.0,
) {
  init {
    require(coreIndex.isFinite() && coreIndex >= 1.0) { "coreIndex must be >= 1.0" }
    require(claddingIndex.isFinite() && claddingIndex >= 1.0) { "claddingIndex must be >= 1.0" }
    require(coreDiameterUm.isFinite() && coreDiameterUm > 0.0) { "coreDiameterUm must be > 0" }
    require(wavelengthNm.isFinite() && wavelengthNm > 0.0) { "wavelengthNm must be > 0" }
    require(fibreLengthKm.isFinite() && fibreLengthKm > 0.0) { "fibreLengthKm must be > 0" }
  }
}

data class OpticalFibreResult(
  val coreIndex: Double,
  val claddingIndex: Double,
  val launchAngleDeg: Double,
  val corePropagationAngleDeg: Double,
  val internalWallIncidenceDeg: Double,
  val numericalAperture: Double,
  val acceptanceAngleDeg: Double,
  val criticalAngleDeg: Double?,
  val deltaPercent: Double,
  val vNumber: Double,
  val isSingleMode: Boolean,
  val approxGuidedModes: Int,
  val isGuided: Boolean,
  val intermodalDispersionNs: Double,
  val bouncesPerMm: Double,
)

object OpticalFibreEngine {
  const val SINGLE_MODE_V_CUTOFF: Double = 2.405

  fun solve(params: OpticalFibreParams): OpticalFibreResult {
    val nCore = params.coreIndex.coerceIn(1.30, 1.80)
    val nClad = params.claddingIndex.coerceIn(1.25, 1.79)
    val n0 = params.externalIndex.coerceIn(1.0, 1.6)
    val theta0Deg = params.launchAngleDeg.coerceIn(0.0, 45.0)
    val diameterUm = params.coreDiameterUm.coerceIn(4.0, 200.0)
    val lambdaNm = params.wavelengthNm.coerceIn(400.0, 1650.0)
    val lengthM = params.fibreLengthKm.coerceIn(0.1, 50.0) * 1000.0

    val canGuide = nCore > nClad + 1e-5
    val na = if (canGuide) sqrt(nCore * nCore - nClad * nClad) else 0.0
    val accDeg = if (canGuide) asin((na / n0).coerceIn(0.0, 1.0)) * 180.0 / PI else 0.0
    val critDeg = if (canGuide) asin((nClad / nCore).coerceIn(0.0, 1.0)) * 180.0 / PI else null
    val delta = if (canGuide) ((nCore - nClad) / nCore) * 100.0 else 0.0

    val theta0Rad = theta0Deg * PI / 180.0
    val sinCore = ((n0 / nCore) * sin(theta0Rad)).coerceIn(0.0, 0.999999)
    val thetaCoreRad = asin(sinCore)
    val thetaCoreDeg = thetaCoreRad * 180.0 / PI
    val wallIncidenceDeg = 90.0 - thetaCoreDeg

    val isGuided = canGuide && theta0Deg <= accDeg + 1e-4

    val aMeters = (diameterUm * 0.5) * 1e-6
    val lambdaMeters = lambdaNm * 1e-9
    val vNumber = if (canGuide) (2.0 * PI * aMeters / lambdaMeters) * na else 0.0
    val isSingle = canGuide && vNumber < SINGLE_MODE_V_CUTOFF
    val modes = when {
      !canGuide -> 0
      isSingle -> 1
      else -> max(1, floor(0.5 * vNumber * vNumber).toInt())
    }

    val dispersionNs = if (canGuide) {
      val dtSec = (lengthM / OpticalMediaCatalog.SPEED_OF_LIGHT_M_PER_S) *
        ((nCore * nCore) / nClad - nCore)
      dtSec * 1e9
    } else {
      0.0
    }

    val bouncesPerMm = if (thetaCoreDeg > 0.1) {
      val pitchUm = diameterUm / tan(thetaCoreRad)
      1000.0 / pitchUm.coerceAtLeast(1e-3)
    } else {
      0.0
    }

    return OpticalFibreResult(
      coreIndex = nCore,
      claddingIndex = nClad,
      launchAngleDeg = theta0Deg,
      corePropagationAngleDeg = thetaCoreDeg,
      internalWallIncidenceDeg = wallIncidenceDeg,
      numericalAperture = na,
      acceptanceAngleDeg = accDeg,
      criticalAngleDeg = critDeg,
      deltaPercent = delta,
      vNumber = vNumber,
      isSingleMode = isSingle,
      approxGuidedModes = modes,
      isGuided = isGuided,
      intermodalDispersionNs = dispersionNs,
      bouncesPerMm = bouncesPerMm,
    )
  }
}
