package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/** Lossless linear dielectric/magnetic media for W95 — Electromagnetic Wave Fundamentals. */
enum class EmMediumPreset(
  val label: String,
  val shortLabel: String,
  val relativePermittivity: Double,
  val relativePermeability: Double = 1.0,
) {
  VACUUM("Vacuum", "Vacuum", 1.0, 1.0),
  AIR("Air (STP)", "Air", 1.00059, 1.0),
  FUSED_SILICA("Glass (SiO₂)", "Glass", 2.13, 1.0),
  WATER_OPTICAL("Water (optical)", "Water", 1.777, 1.0),
  SILICON("Silicon (IR)", "Silicon", 11.7, 1.0),
  FERRITE("Ferrite (μr=4)", "Ferrite", 10.0, 4.0),
}

data class EmWaveParameters(
  val medium: EmMediumPreset = EmMediumPreset.VACUUM,
  /** Peak electric field amplitude `E₀` in V/m. */
  val electricAmplitudeVPerM: Double = 120.0,
  /** Base-10 logarithm of frequency `log₁₀(f / Hz)` spanning radio (6) to EUV/X-ray (16). */
  val log10FrequencyHz: Double = 14.7, // ~500 THz visible green-yellow
) {
  init {
    require(electricAmplitudeVPerM.isFinite() && electricAmplitudeVPerM > 0.0) { "E0 > 0" }
    require(log10FrequencyHz.isFinite() && log10FrequencyHz in 3.0..20.0) { "log10(f) out of range" }
  }
}

data class EmWaveAnalysis(
  val frequencyHz: Double,
  val wavelengthMeters: Double,
  val refractiveIndex: Double,
  val phaseSpeedMps: Double,
  val waveImpedanceOhm: Double,
  val magneticAmplitudeTesla: Double,
  val timeAveragedIntensityWPerM2: Double,
  val peakPoyntingWPerM2: Double,
  val avgElectricEnergyDensityJPerM3: Double,
  val avgMagneticEnergyDensityJPerM3: Double,
  val radiationPressurePa: Double,
  val bandLabel: String,
)

/**
 * Pure Kotlin/JVM physics engine for W95 — Electromagnetic Wave Fundamentals.
 *
 * Models linearly polarized harmonic plane waves in a lossless homogeneous isotropic medium:
 * `E = E₀ cos(kx − ωt) ŷ`, `B = (E₀/v) cos(kx − ωt) ẑ`, `S = (E × B)/μ`.
 */
class EmWaveFundamentalsEngine {

  fun analyze(params: EmWaveParameters): EmWaveAnalysis {
    val er = params.medium.relativePermittivity
    val ur = params.medium.relativePermeability
    val eps = EPSILON_0 * er
    val mu = MU_0 * ur
    val n = sqrt(er * ur)
    val v = 1.0 / sqrt(eps * mu)
    val eta = sqrt(mu / eps)
    val f = 10.0.pow(params.log10FrequencyHz)
    val lambda = v / f
    val e0 = params.electricAmplitudeVPerM
    val b0 = e0 / v
    val sPeak = (e0 * b0) / mu
    val intensity = 0.5 * sPeak
    val uEAvg = 0.25 * eps * e0 * e0
    val uBAvg = 0.25 * (b0 * b0) / mu
    val pRad = intensity / v

    return EmWaveAnalysis(
      frequencyHz = f,
      wavelengthMeters = lambda,
      refractiveIndex = n,
      phaseSpeedMps = v,
      waveImpedanceOhm = eta,
      magneticAmplitudeTesla = b0,
      timeAveragedIntensityWPerM2 = intensity,
      peakPoyntingWPerM2 = sPeak,
      avgElectricEnergyDensityJPerM3 = uEAvg,
      avgMagneticEnergyDensityJPerM3 = uBAvg,
      radiationPressurePa = pRad,
      bandLabel = classifySpectrumBand(f),
    )
  }

  /** Normalized instantaneous electric/magnetic/Poynting waveforms along 2 visual wavelengths. */
  fun normalizedFieldsAt(xFraction: Double, phaseRad: Double): Triple<Double, Double, Double> {
    val theta = 2.0 * PI * 2.0 * xFraction - phaseRad
    val e = cos(theta)
    val b = cos(theta) // in phase in lossless isotropic media
    val s = e * b      // always >= 0, peaks at 2× frequency
    return Triple(e, b, s)
  }

  /** Formats wavelength with appropriate SI prefix for display readouts. */
  fun formatWavelength(wavelengthMeters: Double): Pair<String, String> = when {
    wavelengthMeters >= 1e3 -> String.format(java.util.Locale.US, "%.2f", wavelengthMeters / 1e3) to "km"
    wavelengthMeters >= 1.0 -> String.format(java.util.Locale.US, "%.2f", wavelengthMeters) to "m"
    wavelengthMeters >= 1e-2 -> String.format(java.util.Locale.US, "%.2f", wavelengthMeters * 1e2) to "cm"
    wavelengthMeters >= 1e-3 -> String.format(java.util.Locale.US, "%.2f", wavelengthMeters * 1e3) to "mm"
    wavelengthMeters >= 1e-6 -> String.format(java.util.Locale.US, "%.2f", wavelengthMeters * 1e6) to "µm"
    wavelengthMeters >= 1e-9 -> String.format(java.util.Locale.US, "%.1f", wavelengthMeters * 1e9) to "nm"
    wavelengthMeters >= 1e-12 -> String.format(java.util.Locale.US, "%.2f", wavelengthMeters * 1e12) to "pm"
    else -> String.format(java.util.Locale.US, "%.2e", wavelengthMeters) to "m"
  }

  private fun classifySpectrumBand(frequencyHz: Double): String {
    val lf = log10(frequencyHz)
    return when {
      lf < 8.5 -> "Radio"
      lf < 11.48 -> "Microwave"
      lf < 14.60 -> "Infrared"
      lf < 14.90 -> "Visible"
      lf < 16.48 -> "Ultraviolet"
      lf < 19.48 -> "X-Ray"
      else -> "Gamma"
    }
  }

  companion object {
    const val EPSILON_0 = 8.854_187_8128e-12 // F/m
    const val MU_0 = 4.0 * PI * 1e-7         // H/m
    const val SPEED_OF_LIGHT = 299_792_458.0 // m/s
  }
}
