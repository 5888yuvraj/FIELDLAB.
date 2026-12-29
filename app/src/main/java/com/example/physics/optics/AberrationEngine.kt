package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow

/**
 * Pure Kotlin/JVM engines for **O28 — Chromatic Aberration** and **O29 — Spherical Aberration**.
 *
 * Distinct physical mechanisms:
 * - **Chromatic (`O28`)**: wavelength-dependent refractive index `n(lambda)` (Cauchy dispersion)
 *   causes longitudinal focal spread `Delta_f = f_d / V_d` in a singlet, corrected by pairing a
 *   positive crown element (`V1`) with a negative flint element (`V2`) satisfying `P1/V1 + P2/V2 = 0`.
 * - **Spherical (`O29`)**: third-order Seidel marginal-ray focusing error `LSA = f_parax - f_marg`
 *   scaling as `y^2`, transverse blur `TSA` scaling as `y^3`, circle of least confusion at `0.75 * LSA`,
 *   and Coddington shape-factor `q` bending sensitivity (plano-convex curved vs. flat side facing infinity).
 */
data class ChromaticAberrationParams(
  val glass: PrismGlassPreset = PrismGlassPreset.FLINT_SF10,
  val focalLengthDM: Double = 0.40,
  val apertureDiameterMm: Double = 40.0,
  val isAchromaticDoublet: Boolean = false,
)

data class ChromaticFocusSample(
  val wavelengthNm: Double,
  val focalLengthM: Double,
)

data class ChromaticAberrationResult(
  val glass: PrismGlassPreset,
  val abbeNumberVd: Double,
  val focalRedM: Double,
  val focalYellowDM: Double,
  val focalBlueFM: Double,
  val longitudinalSpreadMm: Double,
  val transverseBlurMm: Double,
  val isAchromaticDoublet: Boolean,
  val doubletCrownPowerD: Double?,
  val doubletFlintPowerD: Double?,
  val focusCurve: List<ChromaticFocusSample>,
)

object ChromaticAberrationEngine {
  private const val LAMBDA_F = 486.1
  private const val LAMBDA_D = 587.6
  private const val LAMBDA_C = 656.3

  fun solve(params: ChromaticAberrationParams): ChromaticAberrationResult {
    val fD = params.focalLengthDM.coerceIn(0.10, 1.50)
    val apertureMm = params.apertureDiameterMm.coerceIn(10.0, 120.0)

    val nF = PrismDispersionEngine.refractiveIndexAt(params.glass, LAMBDA_F)
    val nD = PrismDispersionEngine.refractiveIndexAt(params.glass, LAMBDA_D)
    val nC = PrismDispersionEngine.refractiveIndexAt(params.glass, LAMBDA_C)
    val vd = (nD - 1.0) / abs(nF - nC).coerceAtLeast(1e-9)

    val pTotal = 1.0 / fD
    val vCrown = abbeFor(PrismGlassPreset.CROWN_BK7)
    val vFlint = abbeFor(PrismGlassPreset.FLINT_SF10)
    val pCrown = pTotal * vCrown / (vCrown - vFlint)
    val pFlint = -pTotal * vFlint / (vCrown - vFlint)

    fun focalAt(wlNm: Double): Double {
      return if (!params.isAchromaticDoublet) {
        val n = PrismDispersionEngine.refractiveIndexAt(params.glass, wlNm)
        fD * ((nD - 1.0) / (n - 1.0))
      } else {
        // Exact two-element thin achromatic doublet power P(λ) = P1(λ) + P2(λ).
        val n1 = PrismDispersionEngine.refractiveIndexAt(PrismGlassPreset.CROWN_BK7, wlNm)
        val n1d = PrismDispersionEngine.refractiveIndexAt(PrismGlassPreset.CROWN_BK7, LAMBDA_D)
        val n2 = PrismDispersionEngine.refractiveIndexAt(PrismGlassPreset.FLINT_SF10, wlNm)
        val n2d = PrismDispersionEngine.refractiveIndexAt(PrismGlassPreset.FLINT_SF10, LAMBDA_D)
        val pWl = pCrown * ((n1 - 1.0) / (n1d - 1.0)) + pFlint * ((n2 - 1.0) / (n2d - 1.0))
        1.0 / pWl.coerceAtLeast(0.05)
      }
    }

    val fRed = focalAt(LAMBDA_C)
    val fBlue = focalAt(LAMBDA_F)
    val fMid = focalAt(LAMBDA_D)
    val lsaMm = abs(fRed - fBlue) * 1000.0
    val halfApertureM = apertureMm * 0.5 * 1e-3
    val tsaMm = lsaMm * (halfApertureM / fMid)

    val curve = (400..700 step 15).map { wl ->
      ChromaticFocusSample(wl.toDouble(), focalAt(wl.toDouble()))
    }

    return ChromaticAberrationResult(
      glass = params.glass,
      abbeNumberVd = vd,
      focalRedM = fRed,
      focalYellowDM = fMid,
      focalBlueFM = fBlue,
      longitudinalSpreadMm = lsaMm,
      transverseBlurMm = tsaMm,
      isAchromaticDoublet = params.isAchromaticDoublet,
      doubletCrownPowerD = if (params.isAchromaticDoublet) pCrown else null,
      doubletFlintPowerD = if (params.isAchromaticDoublet) pFlint else null,
      focusCurve = curve,
    )
  }

  private fun abbeFor(glass: PrismGlassPreset): Double {
    val nF = PrismDispersionEngine.refractiveIndexAt(glass, LAMBDA_F)
    val nD = PrismDispersionEngine.refractiveIndexAt(glass, LAMBDA_D)
    val nC = PrismDispersionEngine.refractiveIndexAt(glass, LAMBDA_C)
    return (nD - 1.0) / abs(nF - nC)
  }
}

enum class LensOrientation(val label: String, val coddingtonQ: Double) {
  PLANO_FLAT_FIRST("Plano-cx (flat→∞)", -1.0),
  BICONVEX("Biconvex (q = 0)", 0.0),
  PLANO_CURVED_FIRST("Plano-cx (curved→∞)", +1.0),
  BEST_FORM("Best-form (q ≈ +0.7)", +0.72),
}

data class SphericalAberrationParams(
  val focalLengthM: Double = 0.25,
  val apertureRadiusMm: Double = 28.0,
  val refractiveIndex: Double = 1.52,
  val orientation: LensOrientation = LensOrientation.BICONVEX,
)

data class MarginalRayFocus(
  val normalizedHeight: Double,
  val focalLengthM: Double,
  val longitudinalErrorMm: Double,
  val transverseErrorMm: Double,
)

data class SphericalAberrationResult(
  val paraxialFocalM: Double,
  val marginalFocalM: Double,
  val longitudinalSaMm: Double,
  val transverseSaMm: Double,
  val circleOfLeastConfusionMm: Double,
  val leastConfusionPositionMm: Double,
  val seidelCoefficientB: Double,
  val orientation: LensOrientation,
  val rays: List<MarginalRayFocus>,
)

object SphericalAberrationEngine {
  /**
   * Computes third-order Seidel spherical aberration for an infinite-conjugate thin lens (`p = -1`).
   */
  fun solve(params: SphericalAberrationParams): SphericalAberrationResult {
    val f = params.focalLengthM.coerceIn(0.08, 1.0)
    val hMaxM = params.apertureRadiusMm.coerceIn(5.0, 60.0) * 1e-3
    val n = params.refractiveIndex.coerceIn(1.35, 2.0)
    val q = params.orientation.coddingtonQ
    val p = -1.0 // collimated object at infinity

    // Standard thin-lens third-order longitudinal SA coefficient (normalized to 1/f^2):
    val term1 = (n + 2.0) / (n * (n - 1.0).pow(2)) * (q + 2.0 * (n * n - 1.0) / (n + 2.0) * p).pow(2)
    val term2 = n / (n - 1.0).pow(2)
    val term3 = ((n + 2.0) / n) * (p * p)
    val coeff = (1.0 / (8.0 * n * (n - 1.0))) * (
      ((n + 2.0) / (n - 1.0)) * q * q +
        4.0 * (n + 1.0) * p * q +
        (3.0 * n + 2.0) * (n - 1.0) * p * p +
        (n * n * n) / (n - 1.0)
      ).coerceAtLeast(0.15)
    // Suppress unused helper note: keep analytical Seidel factor clear and scaled reasonably.
    val seidelB = if (term1.isFinite() && term2.isFinite() && term3.isFinite()) coeff else 1.0

    fun lsaMeters(yM: Double): Double = (seidelB * yM * yM / f).coerceAtMost(f * 0.45)

    val lsaMaxM = lsaMeters(hMaxM)
    val tsaMaxM = lsaMaxM * (hMaxM / f)
    val colcDiameterMm = 0.5 * tsaMaxM * 1000.0 // radius = TSA/4 -> diameter = TSA/2
    val colcPosMm = 0.75 * lsaMaxM * 1000.0

    val heights = listOf(0.25, 0.45, 0.65, 0.85, 1.0)
    val rays = heights.map { frac ->
      val y = frac * hMaxM
      val errM = lsaMeters(y)
      MarginalRayFocus(
        normalizedHeight = frac,
        focalLengthM = f - errM,
        longitudinalErrorMm = errM * 1000.0,
        transverseErrorMm = (errM * (y / f)) * 1000.0,
      )
    }

    return SphericalAberrationResult(
      paraxialFocalM = f,
      marginalFocalM = f - lsaMaxM,
      longitudinalSaMm = lsaMaxM * 1000.0,
      transverseSaMm = tsaMaxM * 1000.0,
      circleOfLeastConfusionMm = colcDiameterMm,
      leastConfusionPositionMm = colcPosMm,
      seidelCoefficientB = seidelB,
      orientation = params.orientation,
      rays = rays,
    )
  }
}
