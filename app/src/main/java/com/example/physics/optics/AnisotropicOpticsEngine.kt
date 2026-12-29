package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure Kotlin/JVM engines for anisotropic & chiral crystal optics:
 * - **O59 — Birefringence** (uniaxial waveplates, phase retardance `δ = 2π|Δn|d/λ`, λ/4 & λ/2)
 * - **O60 — Double Refraction** (ordinary vs. extraordinary ray splitting & angular walk-off)
 * - **O61 — Optical Activity** (Biot's law `α = [α]_λ · l · c`, optical rotatory dispersion)
 */
enum class CrystalPreset(val label: String, val nO: Double, val nE: Double) {
  CALCITE("Calcite (−)", 1.658, 1.486),
  QUARTZ("Quartz (+)", 1.544, 1.553),
  SAPPHIRE("Sapphire (−)", 1.768, 1.760),
  KDP("KDP (−)", 1.510, 1.468),
}

data class BirefringenceParams(
  val crystal: CrystalPreset = CrystalPreset.CALCITE,
  val thicknessUm: Double = 20.0,
  val wavelengthNm: Double = 589.0,
)

data class BirefringenceResult(
  val crystal: CrystalPreset,
  val deltaN: Double,
  val isPositiveUniaxial: Boolean,
  val retardanceRad: Double,
  val retardanceWaves: Double,
  val quarterWaveThicknessUm: Double,
  val halfWaveThicknessUm: Double,
  val outputEllipticityLabel: String,
)

object BirefringenceEngine {
  fun solve(params: BirefringenceParams): BirefringenceResult {
    val dn = params.crystal.nE - params.crystal.nO
    val absDn = abs(dn).coerceAtLeast(1e-5)
    val wlUm = params.wavelengthNm.coerceIn(380.0, 750.0) * 1e-3
    val dUm = params.thicknessUm.coerceIn(0.5, 120.0)

    val waves = absDn * dUm / wlUm
    val frac = waves % 1.0
    val state = when {
      abs(frac - 0.25) < 0.06 || abs(frac - 0.75) < 0.06 -> "Circular (≈ λ/4)"
      abs(frac - 0.50) < 0.06 -> "Linear rotated (≈ λ/2)"
      frac < 0.06 || frac > 0.94 -> "Linear restored (≈ mλ)"
      else -> "Elliptical"
    }
    return BirefringenceResult(
      crystal = params.crystal,
      deltaN = dn,
      isPositiveUniaxial = dn > 0.0,
      retardanceRad = 2.0 * PI * waves,
      retardanceWaves = waves,
      quarterWaveThicknessUm = wlUm / (4.0 * absDn),
      halfWaveThicknessUm = wlUm / (2.0 * absDn),
      outputEllipticityLabel = state,
    )
  }
}

data class DoubleRefractionParams(
  val crystal: CrystalPreset = CrystalPreset.CALCITE,
  val incidenceAngleDeg: Double = 35.0,
  val slabThicknessMm: Double = 12.0,
  val opticAxisAngleDeg: Double = 45.0, // Angle of optic axis relative to surface normal
)

data class DoubleRefractionResult(
  val ordinaryAngleDeg: Double,
  val extraordinaryAngleDeg: Double,
  val effectiveExtraordinaryIndex: Double,
  val angularSeparationDeg: Double,
  val exitLateralSplitMm: Double,
  val walkOffAngleDeg: Double,
)

object DoubleRefractionEngine {
  fun solve(params: DoubleRefractionParams): DoubleRefractionResult {
    val nO = params.crystal.nO
    val nE = params.crystal.nE
    val theta1Rad = params.incidenceAngleDeg.coerceIn(0.0, 75.0) * PI / 180.0
    val psiRad = params.opticAxisAngleDeg.coerceIn(0.0, 90.0) * PI / 180.0
    val thickMm = params.slabThicknessMm.coerceIn(2.0, 40.0)

    val thetaORad = asin((sin(theta1Rad) / nO).coerceIn(-1.0, 1.0))
    // Index ellipsoid slice for e-ray wave normal at angle psi to optic axis:
    val denom = sqrt((cos(psiRad) / nO).let { it * it } + (sin(psiRad) / nE).let { it * it })
    val nEff = 1.0 / denom
    val thetaERad = asin((sin(theta1Rad) / nEff).coerceIn(-1.0, 1.0))

    // Poynting vector walk-off angle ρ in uniaxial crystal.
    val tanRho = ((nO * nO - nE * nE) * sin(psiRad) * cos(psiRad)) /
      (nE * nE * cos(psiRad) * cos(psiRad) + nO * nO * sin(psiRad) * sin(psiRad)).coerceAtLeast(1e-6)
    val rhoRad = atan(tanRho)
    val splitMm = thickMm * abs(tan(thetaORad) - tan(thetaERad + rhoRad * 0.25))

    return DoubleRefractionResult(
      ordinaryAngleDeg = thetaORad * 180.0 / PI,
      extraordinaryAngleDeg = thetaERad * 180.0 / PI,
      effectiveExtraordinaryIndex = nEff,
      angularSeparationDeg = abs(thetaORad - thetaERad) * 180.0 / PI,
      exitLateralSplitMm = splitMm,
      walkOffAngleDeg = rhoRad * 180.0 / PI,
    )
  }
}

enum class ChiralPreset(val label: String, val specificRotDegAt589: Double) {
  SUCROSE("Sucrose (+)", +66.5),
  GLUCOSE("D-Glucose (+)", +52.7),
  FRUCTOSE("Fructose (−)", -92.4),
  QUARTZ_ALPHA("α-Quartz (+)", +21.7), // per 1 mm when c = 100
}

data class OpticalActivityParams(
  val substance: ChiralPreset = ChiralPreset.SUCROSE,
  val pathLengthDm: Double = 2.0,
  val concentrationGPerMl: Double = 0.25,
  val wavelengthNm: Double = 589.0,
  val analyzerAngleDeg: Double = 33.2,
)

data class OpticalActivityResult(
  val rotationAngleDeg: Double,
  val ordFactor: Double,
  val isDextrorotatory: Boolean,
  val transmittedFraction: Double,
  val extinctionOffsetDeg: Double,
)

object OpticalActivityEngine {
  fun solve(params: OpticalActivityParams): OpticalActivityResult {
    val wl = params.wavelengthNm.coerceIn(400.0, 700.0)
    // Biot optical rotatory dispersion scaling ~ (589/λ)²
    val ord = (589.0 / wl) * (589.0 / wl)
    val lDm = params.pathLengthDm.coerceIn(0.2, 5.0)
    val conc = params.concentrationGPerMl.coerceIn(0.0, 0.80)
    val alpha = params.substance.specificRotDegAt589 * ord * lDm * conc

    val diffDeg = (params.analyzerAngleDeg - alpha)
    val trans = cos(diffDeg * PI / 180.0).let { it * it }
    return OpticalActivityResult(
      rotationAngleDeg = alpha,
      ordFactor = ord,
      isDextrorotatory = alpha >= 0.0,
      transmittedFraction = trans,
      extinctionOffsetDeg = abs(((diffDeg + 90.0) % 180.0) - 90.0),
    )
  }
}
