package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tanh

/** Liquid presets for W98 — Surface Waves (capillary–gravity finite-depth Airy model). */
enum class SurfaceLiquidPreset(
  val label: String,
  val shortLabel: String,
  val densityKgM3: Double,
  val surfaceTensionNPerM: Double,
) {
  WATER("Pure Water", "Water", 998.0, 0.0728),
  SEAWATER("Seawater", "Seawater", 1025.0, 0.0736),
  ETHANOL("Ethanol", "Ethanol", 789.0, 0.0221),
  MERCURY("Mercury", "Mercury", 13534.0, 0.4865),
}

enum class SurfaceWaveRegime(val label: String) {
  SHALLOW_GRAVITY("Shallow Water (v_g ≈ v_p)"),
  INTERMEDIATE("Intermediate Depth"),
  DEEP_GRAVITY("Deep Gravity (v_g ≈ ½ v_p)"),
  CAPILLARY_GRAVITY("Capillary–Gravity"),
  CAPILLARY("Capillary Ripple (v_g ≈ 1.5 v_p)"),
}

data class SurfaceWaveParameters(
  val liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER,
  /** Surface wavelength `λ` (meters), spanning ripples (0.005 m) to swell (20 m). */
  val wavelengthMeters: Double = 2.0,
  /** Water depth `h` (meters). */
  val depthMeters: Double = 0.8,
  /** Wave amplitude `a₀` (normalized display scale, m). */
  val amplitudeMeters: Double = 0.12,
) {
  init {
    require(wavelengthMeters.isFinite() && wavelengthMeters in 0.004..40.0) { "lambda out of range" }
    require(depthMeters.isFinite() && depthMeters in 0.05..20.0) { "depth out of range" }
    require(amplitudeMeters.isFinite() && amplitudeMeters > 0.0) { "amplitude > 0" }
  }
}

data class SurfaceWaveAnalysis(
  val wavenumberRadPerM: Double,
  val khProduct: Double,
  val angularFreqRadPerS: Double,
  val frequencyHz: Double,
  val phaseVelocityMps: Double,
  val groupVelocityMps: Double,
  val vgOverVpRatio: Double,
  /** Critical capillary–gravity minimum phase-speed wavelength `λ_m = 2π √(σ / (ρ g))`. */
  val minSpeedWavelengthM: Double,
  /** Bond-like ratio of capillary to gravity restoring terms `(σ/ρ)k² / g`. */
  val capillaryToGravityRatio: Double,
  val regime: SurfaceWaveRegime,
  val surfaceOrbitRatioAzOverAx: Double,
)

/**
 * Pure Kotlin/JVM physics engine for W98 — Surface Waves.
 *
 * Implements exact finite-depth linear capillary–gravity Airy wave dispersion:
 * `ω²(k) = (g k + (σ / ρ) k³) tanh(k h)`, analytical `v_g = dω / dk`, and subsurface
 * elliptical fluid particle orbits transitioning smoothly to horizontal seabed motion.
 */
class SurfaceWavesEngine {

  fun omegaAndSpeeds(
    k: Double,
    depthM: Double,
    liquid: SurfaceLiquidPreset,
  ): Triple<Double, Double, Double> {
    val sigOverRho = liquid.surfaceTensionNPerM / liquid.densityKgM3
    val kh = (k * depthM).coerceAtMost(40.0)
    val t = tanh(kh)
    val a = GRAVITY * k + sigOverRho * k * k * k
    val aPrime = GRAVITY + 3.0 * sigOverRho * k * k
    val omegaSq = (a * t).coerceAtLeast(1e-12)
    val omega = sqrt(omegaSq)
    val vp = omega / k
    val sechSq = (1.0 - t * t).coerceAtLeast(0.0)
    val dOmegaSqDk = aPrime * t + a * depthM * sechSq
    val vg = dOmegaSqDk / (2.0 * omega)
    return Triple(omega, vp, vg)
  }

  fun analyze(params: SurfaceWaveParameters): SurfaceWaveAnalysis {
    val k = 2.0 * PI / params.wavelengthMeters
    val kh = k * params.depthMeters
    val (omega, vp, vg) = omegaAndSpeeds(k, params.depthMeters, params.liquid)
    val sigOverRho = params.liquid.surfaceTensionNPerM / params.liquid.densityKgM3
    val capRatio = (sigOverRho * k * k) / GRAVITY
    val lambdaMin = 2.0 * PI * sqrt(sigOverRho / GRAVITY)
    val surfaceOrbitRatio = tanh(kh.coerceAtMost(40.0))

    val regime = when {
      capRatio > 3.0 -> SurfaceWaveRegime.CAPILLARY
      capRatio > 0.25 -> SurfaceWaveRegime.CAPILLARY_GRAVITY
      kh < 0.314 -> SurfaceWaveRegime.SHALLOW_GRAVITY
      kh > 3.14 -> SurfaceWaveRegime.DEEP_GRAVITY
      else -> SurfaceWaveRegime.INTERMEDIATE
    }

    return SurfaceWaveAnalysis(
      wavenumberRadPerM = k,
      khProduct = kh,
      angularFreqRadPerS = omega,
      frequencyHz = omega / (2.0 * PI),
      phaseVelocityMps = vp,
      groupVelocityMps = vg,
      vgOverVpRatio = vg / vp,
      minSpeedWavelengthM = lambdaMin,
      capillaryToGravityRatio = capRatio,
      regime = regime,
      surfaceOrbitRatioAzOverAx = surfaceOrbitRatio,
    )
  }

  /** Normalized orbital semi-axes `(ax/ax_surf, az/ax_surf)` at relative depth `frac ∈ [0, 1]` (`0` = surface, `1` = bed). */
  fun orbitSemiAxesNormalized(params: SurfaceWaveParameters, depthFraction: Double): Pair<Double, Double> {
    val k = 2.0 * PI / params.wavelengthMeters
    val kh = (k * params.depthMeters).coerceAtMost(20.0)
    val zPlusH = kh * (1.0 - depthFraction.coerceIn(0.0, 1.0))
    val denom = cosh(kh).coerceAtLeast(1e-9)
    val ax = cosh(zPlusH) / denom
    val az = sinh(zPlusH) / denom
    return ax to az
  }

  /** Instantaneous normalized particle offset `(dx, dz)` around equilibrium `(xFrac, depthFraction)`. */
  fun particleOffset(
    params: SurfaceWaveParameters,
    xFrac: Double,
    depthFraction: Double,
    phaseRad: Double,
  ): Pair<Double, Double> {
    val (ax, az) = orbitSemiAxesNormalized(params, depthFraction)
    val theta = 2.0 * PI * 2.0 * xFrac - phaseRad
    // Crest moves forward (+dx), trough backward (-dx).
    return (ax * sin(theta)) to (az * cos(theta))
  }

  companion object {
    const val GRAVITY = 9.80665 // m/s²
  }
}
