package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Representative isotropic Earth crust/mantle rock presets for W97 — Seismic Waves. */
enum class SeismicMediumPreset(
  val label: String,
  val shortLabel: String,
  val bulkModulusGPa: Double,
  val shearModulusGPa: Double,
  val densityKgM3: Double,
) {
  SOIL_SEDIMENT("Sediment", "Sediment", 6.5, 1.8, 2000.0),
  SANDSTONE("Sandstone", "Sandstone", 18.0, 11.0, 2350.0),
  GRANITE("Granite Crust", "Granite", 50.0, 30.0, 2700.0),
  BASALT("Oceanic Basalt", "Basalt", 68.0, 38.0, 2950.0),
  PERIDOTITE("Upper Mantle", "Mantle", 125.0, 72.0, 3300.0),
}

data class SeismicWaveParameters(
  val medium: SeismicMediumPreset = SeismicMediumPreset.GRANITE,
  /** Epicentral distance from source to station (km). */
  val distanceKm: Double = 180.0,
  /** Hypocenter focal depth (km) modulating surface-wave amplitude. */
  val focalDepthKm: Double = 12.0,
) {
  init {
    require(distanceKm.isFinite() && distanceKm in 20.0..1000.0) { "distanceKm out of range" }
    require(focalDepthKm.isFinite() && focalDepthKm in 1.0..200.0) { "focalDepthKm out of range" }
  }
}

data class SeismicWaveAnalysis(
  val pWaveSpeedKmPerS: Double,
  val sWaveSpeedKmPerS: Double,
  val rayleighSpeedKmPerS: Double,
  val vpVsRatio: Double,
  val poissonRatio: Double,
  val rayleighOverSRatio: Double,
  val pArrivalSeconds: Double,
  val sArrivalSeconds: Double,
  val rayleighArrivalSeconds: Double,
  val sMinusPDelaySeconds: Double,
  /** Distance reconstructed purely from `Δt = t_S − t_P` (consistency check). */
  val inferredDistanceKm: Double,
  val surfaceWaveWeight: Double,
)

/**
 * Pure Kotlin/JVM physics engine for W97 — Seismic Waves.
 *
 * Computes exact elastic body wave speeds (`v_P`, `v_S`), Poisson's ratio `ν`,
 * exact Rayleigh surface wave speed via bisection of the secular cubic
 * `x³ − 8x² + (24 − 16α)x + 16(α − 1) = 0`, arrival delays, and synthetic seismogram traces.
 */
class SeismicWavesEngine {

  fun analyze(params: SeismicWaveParameters): SeismicWaveAnalysis {
    val kPa = params.medium.bulkModulusGPa * 1e9
    val muPa = params.medium.shearModulusGPa * 1e9
    val rho = params.medium.densityKgM3

    val vp = sqrt((kPa + (4.0 / 3.0) * muPa) / rho) / 1000.0 // km/s
    val vs = sqrt(muPa / rho) / 1000.0                       // km/s
    val vpVs = vp / vs
    val nu = ((3.0 * kPa - 2.0 * muPa) / (2.0 * (3.0 * kPa + muPa))).coerceIn(0.01, 0.499)

    val rayleighRatio = solveRayleighRatio(nu)
    val vr = rayleighRatio * vs

    val tP = params.distanceKm / vp
    val tS = params.distanceKm / vs
    val tR = params.distanceKm / vr
    val dt = tS - tP
    val inferredDist = dt / ((1.0 / vs) - (1.0 / vp))

    // Shallow quakes strongly excite surface waves; deep quakes suppress them.
    val surfaceWeight = exp(-params.focalDepthKm / 45.0).coerceIn(0.12, 1.0)

    return SeismicWaveAnalysis(
      pWaveSpeedKmPerS = vp,
      sWaveSpeedKmPerS = vs,
      rayleighSpeedKmPerS = vr,
      vpVsRatio = vpVs,
      poissonRatio = nu,
      rayleighOverSRatio = rayleighRatio,
      pArrivalSeconds = tP,
      sArrivalSeconds = tS,
      rayleighArrivalSeconds = tR,
      sMinusPDelaySeconds = dt,
      inferredDistanceKm = inferredDist,
      surfaceWaveWeight = surfaceWeight,
    )
  }

  /**
   * Solves the exact Rayleigh secular equation for `v_R / v_S` given Poisson's ratio `ν`.
   * For `α = (v_S/v_P)² = (1 - 2ν)/(2 - 2ν)`, `f(x) = x³ - 8x² + (24 - 16α)x + 16(α - 1)`
   * strictly crosses zero once on `(0.5, 1.0)`.
   */
  fun solveRayleighRatio(poissonRatio: Double): Double {
    val nu = poissonRatio.coerceIn(0.0, 0.499)
    val alpha = (1.0 - 2.0 * nu) / (2.0 - 2.0 * nu)
    fun f(x: Double): Double = x * x * x - 8.0 * x * x + (24.0 - 16.0 * alpha) * x + 16.0 * (alpha - 1.0)

    var lo = 0.5
    var hi = 0.995
    repeat(48) {
      val mid = 0.5 * (lo + hi)
      if (f(mid) > 0.0) hi = mid else lo = mid
    }
    return sqrt(0.5 * (lo + hi))
  }

  /** Generates a synthetic 1D station seismogram trace spanning `[0, tEndSeconds]`. */
  fun sampleSeismogram(
    params: SeismicWaveParameters,
    tEndSeconds: Double,
    count: Int = 220,
  ): DoubleArray {
    val a = analyze(params)
    val out = DoubleArray(count)
    val dtP = (tEndSeconds * 0.025).coerceAtLeast(1.1)
    val dtS = (tEndSeconds * 0.036).coerceAtLeast(1.7)
    val dtR = (tEndSeconds * 0.055).coerceAtLeast(2.6)

    for (i in 0 until count) {
      val t = tEndSeconds * i / (count - 1).coerceAtLeast(1)
      val pPacket = gaussianWavelet(t - a.pArrivalSeconds, dtP, 2.2) * 0.34
      val sPacket = gaussianWavelet(t - a.sArrivalSeconds, dtS, 1.35) * 0.68
      val rPacket = gaussianWavelet(t - a.rayleighArrivalSeconds, dtR, 0.72) * (0.98 * a.surfaceWaveWeight)
      out[i] = (pPacket + sPacket + rPacket).coerceIn(-1.2, 1.2)
    }
    return out
  }

  /** Elliptical retrograde Rayleigh particle trajectory offset `(dx, dz)` normalized to 1. */
  fun rayleighParticleOffset(phaseRad: Double, depthFactor: Double): Pair<Double, Double> {
    val decay = exp(-depthFactor.coerceAtLeast(0.0) * 1.4)
    val dx = 0.68 * decay * cos(phaseRad)
    val dz = 1.00 * decay * sin(phaseRad)
    return dx to dz
  }

  private fun gaussianWavelet(dt: Double, sigma: Double, freqHz: Double): Double {
    val env = exp(-0.5 * (dt / sigma) * (dt / sigma))
    return env * sin(2.0 * PI * freqHz * dt)
  }
}
