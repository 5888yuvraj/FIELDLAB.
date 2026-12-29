package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure Kotlin/JVM physics engine for **O16 — Total Internal Reflection** optical applications
 * (right-angle 90° prism deflector, 180° Porro retroreflector, and multi-bounce dielectric slab).
 */
enum class TirApplicationType {
  RIGHT_ANGLE_90,
  PORRO_180,
  SLAB_WAVEGUIDE,
}

data class TirApplicationParams(
  val application: TirApplicationType = TirApplicationType.RIGHT_ANGLE_90,
  val coreIndexN1: Double = OpticalMediaCatalog.CROWN_GLASS.refractiveIndex,
  val surroundingIndexN2: Double = OpticalMediaCatalog.AIR.refractiveIndex,
  val slabIncidenceDeg: Double = 60.0,
  val slabLengthM: Double = 0.24,
  val slabThicknessM: Double = 0.04,
) {
  init {
    require(coreIndexN1.isFinite() && coreIndexN1 >= 1.0) { "coreIndexN1 must be >= 1.0" }
    require(surroundingIndexN2.isFinite() && surroundingIndexN2 >= 1.0) { "surroundingIndexN2 must be >= 1.0" }
    require(slabLengthM.isFinite() && slabLengthM > 0.0) { "slabLengthM must be > 0" }
    require(slabThicknessM.isFinite() && slabThicknessM > 0.0) { "slabThicknessM must be > 0" }
  }
}

data class TirApplicationResult(
  val application: TirApplicationType,
  val coreIndexN1: Double,
  val surroundingIndexN2: Double,
  val effectiveIncidenceDeg: Double,
  val criticalAngleDeg: Double?,
  val minimumIndexForTir: Double,
  val isTirAchieved: Boolean,
  val bounceCount: Int,
  val totalReflectance: Double,
  val metallicMirrorComparisonReflectance: Double,
  val bounceSpacingM: Double?,
  val exitDeviationDeg: Double,
)

object TotalInternalReflectionEngine {
  const val METAL_MIRROR_SINGLE_REFLECTANCE: Double = 0.90

  fun solve(params: TirApplicationParams): TirApplicationResult {
    val n1 = params.coreIndexN1.coerceIn(1.0, 2.6)
    val n2 = params.surroundingIndexN2.coerceIn(1.0, 2.6)
    val criticalDeg = if (n1 > n2 + 1e-6) {
      asin((n2 / n1).coerceIn(-1.0, 1.0)) * 180.0 / PI
    } else {
      null
    }

    val incidenceDeg = when (params.application) {
      TirApplicationType.RIGHT_ANGLE_90, TirApplicationType.PORRO_180 -> 45.0
      TirApplicationType.SLAB_WAVEGUIDE -> params.slabIncidenceDeg.coerceIn(10.0, 86.0)
    }

    val minIndex = n2 / kotlin.math.sin(incidenceDeg * PI / 180.0)
    val isTir = criticalDeg != null && incidenceDeg >= criticalDeg - 1e-6

    val bounces: Int
    val spacing: Double?
    val exitDev: Double
    when (params.application) {
      TirApplicationType.RIGHT_ANGLE_90 -> {
        bounces = 1
        spacing = null
        exitDev = 90.0
      }
      TirApplicationType.PORRO_180 -> {
        bounces = 2
        spacing = null
        exitDev = 180.0
      }
      TirApplicationType.SLAB_WAVEGUIDE -> {
        val tRad = incidenceDeg * PI / 180.0
        val step = params.slabThicknessM.coerceIn(0.01, 0.2) * tan(tRad)
        spacing = step
        bounces = floor(params.slabLengthM.coerceIn(0.05, 1.0) / step).toInt().coerceAtLeast(1)
        exitDev = if (bounces % 2 == 0) 0.0 else 180.0 - 2.0 * incidenceDeg
      }
    }

    val perBounceR = if (isTir) {
      1.0
    } else {
      val snell = SnellsLawEngine.solve(SnellsLawParams(n1 = n1, n2 = n2, incidenceAngleDeg = incidenceDeg))
      snell.fresnelReflectance
    }

    return TirApplicationResult(
      application = params.application,
      coreIndexN1 = n1,
      surroundingIndexN2 = n2,
      effectiveIncidenceDeg = incidenceDeg,
      criticalAngleDeg = criticalDeg,
      minimumIndexForTir = minIndex,
      isTirAchieved = isTir,
      bounceCount = bounces,
      totalReflectance = perBounceR.pow(bounces),
      metallicMirrorComparisonReflectance = METAL_MIRROR_SINGLE_REFLECTANCE.pow(bounces),
      bounceSpacingM = spacing,
      exitDeviationDeg = exitDev,
    )
  }
}
