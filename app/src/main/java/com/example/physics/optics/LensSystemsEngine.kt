package com.example.physics.optics

import kotlin.math.abs

/**
 * Pure Kotlin/JVM physics engines for:
 * - **O24 — Lens maker's equation**: `1/f = (n_lens / n_med - 1) * (1/R1 - 1/R2)`
 * - **O26 — Combination of lenses**: Gullstrand equation `P_eq = P1 + P2 - d * P1 * P2` and
 *   exact two-stage thin-lens image tracing.
 */
enum class LensShapePreset(
  val label: String,
  val curvature1InvM: Double,
  val curvature2InvM: Double,
) {
  BICONVEX("Biconvex", 2.5, -2.5),
  PLANO_CONVEX("Plano-convex", 2.5, 0.0),
  POS_MENISCUS("Pos. Meniscus", 3.5, 1.5),
  BICONCAVE("Biconcave", -2.5, 2.5),
  PLANO_CONCAVE("Plano-concave", -2.5, 0.0),
  NEG_MENISCUS("Neg. Meniscus", 1.5, 3.5),
}

data class LensMakersParams(
  val lensIndex: Double = OpticalMediaCatalog.CROWN_GLASS.refractiveIndex,
  val mediumIndex: Double = OpticalMediaCatalog.AIR.refractiveIndex,
  val curvature1InvM: Double = LensShapePreset.BICONVEX.curvature1InvM,
  val curvature2InvM: Double = LensShapePreset.BICONVEX.curvature2InvM,
)

data class LensMakersResult(
  val lensIndex: Double,
  val mediumIndex: Double,
  val relativeIndex: Double,
  val curvature1InvM: Double,
  val curvature2InvM: Double,
  val radius1M: Double?,
  val radius2M: Double?,
  val opticalPowerDiopters: Double,
  val focalLengthM: Double?,
  val isConverging: Boolean,
  val isFlippedByImmersion: Boolean,
)

object LensMakersEngine {
  fun solve(params: LensMakersParams): LensMakersResult {
    val nLens = params.lensIndex.coerceIn(1.30, 2.45)
    val nMed = params.mediumIndex.coerceIn(1.0, 2.0)
    val c1 = params.curvature1InvM.coerceIn(-6.0, 6.0)
    val c2 = params.curvature2InvM.coerceIn(-6.0, 6.0)

    val relN = nLens / nMed
    val shapeFactor = c1 - c2
    val power = (relN - 1.0) * shapeFactor
    val f = if (abs(power) < 1e-4) null else 1.0 / power
    val r1 = if (abs(c1) < 1e-3) null else 1.0 / c1
    val r2 = if (abs(c2) < 1e-3) null else 1.0 / c2

    val powerInAir = (nLens - 1.0) * shapeFactor
    val flipped = powerInAir * power < -1e-6

    return LensMakersResult(
      lensIndex = nLens,
      mediumIndex = nMed,
      relativeIndex = relN,
      curvature1InvM = c1,
      curvature2InvM = c2,
      radius1M = r1,
      radius2M = r2,
      opticalPowerDiopters = power,
      focalLengthM = f,
      isConverging = power > 0.0,
      isFlippedByImmersion = flipped,
    )
  }
}

data class LensCombinationParams(
  val power1Diopters: Double = 4.0,
  val power2Diopters: Double = 2.0,
  val separationM: Double = 0.0,
  val objectDistance1M: Double = 0.8,
  val objectHeightM: Double = 0.25,
)

data class LensCombinationResult(
  val power1Diopters: Double,
  val power2Diopters: Double,
  val separationM: Double,
  val focal1M: Double?,
  val focal2M: Double?,
  val equivalentPowerDiopters: Double,
  val equivalentFocalM: Double?,
  val isInContact: Boolean,
  val isAfocal: Boolean,
  val intermediateImageD1M: Double?,
  val intermediateHeightM: Double?,
  val finalImageFromLens2M: Double?,
  val finalHeightM: Double?,
  val totalMagnification: Double?,
  val isFinalReal: Boolean,
)

object LensCombinationEngine {
  fun solve(params: LensCombinationParams): LensCombinationResult {
    val p1 = params.power1Diopters.coerceIn(-8.0, 8.0)
    val p2 = params.power2Diopters.coerceIn(-8.0, 8.0)
    val d = params.separationM.coerceIn(0.0, 1.5)
    val dO1 = params.objectDistance1M.coerceIn(0.15, 3.0)
    val hO = params.objectHeightM.coerceIn(0.1, 0.5)

    val f1 = if (abs(p1) < 1e-3) null else 1.0 / p1
    val f2 = if (abs(p2) < 1e-3) null else 1.0 / p2

    // Gullstrand formula for two thin lenses separated by d.
    val pEq = p1 + p2 - d * p1 * p2
    val isAfocal = abs(pEq) < 0.02
    val fEq = if (isAfocal) null else 1.0 / pEq

    // Stage 1: Lens 1.
    val invDi1 = p1 - (1.0 / dO1)
    val dI1 = if (abs(invDi1) < 1e-3) null else 1.0 / invDi1
    val m1 = dI1?.let { -it / dO1 }
    val hI1 = m1?.let { it * hO }

    // Stage 2: Lens 2 (handles intermediate image at infinity -> focuses at f2).
    val dI2: Double?
    val mTotal: Double?
    val hFinal: Double?
    if (dI1 == null) {
      dI2 = f2
      mTotal = null
      hFinal = null
    } else {
      val dO2 = d - dI1
      val invDi2 = if (abs(dO2) < 1e-4) Double.POSITIVE_INFINITY else p2 - (1.0 / dO2)
      dI2 = when {
        invDi2.isInfinite() -> 0.0
        abs(invDi2) < 1e-3 -> null
        else -> 1.0 / invDi2
      }
      val m2 = when {
        dI2 == null -> null
        abs(dO2) < 1e-4 -> 1.0
        else -> -dI2 / dO2
      }
      mTotal = if (m1 != null && m2 != null) m1 * m2 else null
      hFinal = mTotal?.let { it * hO }
    }

    return LensCombinationResult(
      power1Diopters = p1,
      power2Diopters = p2,
      separationM = d,
      focal1M = f1,
      focal2M = f2,
      equivalentPowerDiopters = pEq,
      equivalentFocalM = fEq,
      isInContact = d < 1e-3,
      isAfocal = isAfocal,
      intermediateImageD1M = dI1,
      intermediateHeightM = hI1,
      finalImageFromLens2M = dI2,
      finalHeightM = hFinal,
      totalMagnification = mTotal,
      isFinalReal = dI2 != null && dI2 > 0.0,
    )
  }
}
