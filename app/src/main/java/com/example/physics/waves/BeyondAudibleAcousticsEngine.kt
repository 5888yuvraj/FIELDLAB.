package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.pow

/** Acoustic media with standard SI impedance `Z = ρc` (MRayl = 10⁶ kg/(m²·s)) for W60 (`W82`: Ultrasound). */
enum class UltrasoundMedium(
  val label: String,
  val speedMps: Double,
  val impedanceMRayl: Double,
  /** Approximate attenuation coefficient `α₀` in `dB / (cm · MHz)`. */
  val attenuationDbPerCmMHz: Double,
) {
  AIR("Air", 343.0, 0.0004, 12.0),
  WATER("Water", 1480.0, 1.48, 0.002),
  GEL_COUPLER("Coupling Gel", 1520.0, 1.52, 0.15),
  SOFT_TISSUE("Soft Tissue", 1540.0, 1.63, 0.54),
  BLOOD("Blood", 1570.0, 1.66, 0.18),
  BONE("Cortical Bone", 4080.0, 7.80, 10.0),
  STEEL("Steel (NDT)", 5900.0, 46.0, 0.03),
}

/** Validated parameters for W60 (`W82`: Ultrasound). */
data class UltrasoundParameters(
  val frequencyMHz: Double = 5.0,
  val depthCm: Double = 6.0,
  val medium1: UltrasoundMedium = UltrasoundMedium.SOFT_TISSUE,
  val medium2: UltrasoundMedium = UltrasoundMedium.BONE,
) {
  init {
    require(frequencyMHz.isFinite() && frequencyMHz in 0.02..20.0) { "f must be in 0.02..20 MHz" }
    require(depthCm.isFinite() && depthCm in 0.5..25.0) { "depth must be in 0.5..25 cm" }
  }
}

/** Complete analytical readout for W60 (`W82`: Ultrasound). */
data class UltrasoundAnalysis(
  val wavelengthMm: Double,
  val axialResolutionMm: Double,
  val roundTripEchoMicros: Double,
  val reflectionFraction: Double,
  val transmissionFraction: Double,
  val oneWayAttenuationDb: Double,
  val roundTripAttenuationDb: Double,
  val remainingAmplitudeFraction: Double,
  val isAirGapBlocked: Boolean,
)

/** Real-world infrasound sources for W61 (`W83`: Infrasound). */
enum class InfrasoundSourcePreset(
  val label: String,
  val frequencyHz: Double,
  val typicalObstacleMeters: Double,
  val description: String,
) {
  EARTHQUAKE("Seismic / P-Wave", 0.5, 500.0, "Sub-1 Hz crustal waves travel hundreds of km."),
  OCEAN_MICROBAROM("Ocean Microbarom", 0.2, 1000.0, "Standing ocean swells radiate global atmospheric hum."),
  VOLCANO("Volcano Plume", 1.2, 300.0, "Explosive eruptions monitored across continents."),
  BLUE_WHALE("Blue Whale Call", 16.0, 15.0, "High-amplitude ocean call propagates entire basins."),
  ELEPHANT("Elephant Rumble", 14.0, 10.0, "Long-range savanna communication below human hearing."),
  WIND_TURBINE("Wind Turbine", 4.0, 50.0, "Blade-pass pulsations diffract readily around hills."),
}

/** Validated parameters for W61 (`W83`: Infrasound). */
data class InfrasoundParameters(
  val frequencyHz: Double = 2.0,
  val obstacleSizeMeters: Double = 100.0,
  val soundSpeedMps: Double = 343.0,
  val compareHighFreqHz: Double = 2000.0,
) {
  init {
    require(frequencyHz.isFinite() && frequencyHz in 0.05..20.0) { "f must be in 0.05..20 Hz" }
    require(obstacleSizeMeters.isFinite() && obstacleSizeMeters >= 1.0) { "D must be >= 1 m" }
    require(soundSpeedMps.isFinite() && soundSpeedMps > 0.0) { "c must be > 0" }
  }
}

/** Complete analytical readout for W61 (`W83`: Infrasound). */
data class InfrasoundAnalysis(
  val wavelengthMeters: Double,
  val diffractionRatioLambdaOverD: Double,
  val diffractionRegime: String,
  /** Approximate classical atmospheric absorption `α ∝ f²` (dB per km). */
  val attenuationDbPerKm: Double,
  val audibleCompareAttenuationDbPerKm: Double,
  /** Distance over which classical absorption alone drops level by 10 dB. */
  val rangeFor10DbLossKm: Double,
)

/**
 * Pure Kotlin/JVM physics engine shared by W60 (`W82`: Ultrasound) and W61 (`W83`: Infrasound).
 */
class BeyondAudibleAcousticsEngine {

  fun analyzeUltrasound(params: UltrasoundParameters): UltrasoundAnalysis {
    val freqHz = params.frequencyMHz * 1_000_000.0
    val lambdaMeters = params.medium1.speedMps / freqHz
    val lambdaMm = lambdaMeters * 1_000.0
    // Ideal axial resolution limit ≈ λ / 2 (assuming short pulse).
    val axialResMm = lambdaMm / 2.0
    val depthMeters = params.depthCm / 100.0
    val roundTripSec = (2.0 * depthMeters) / params.medium1.speedMps
    val roundTripUs = roundTripSec * 1_000_000.0

    val z1 = params.medium1.impedanceMRayl
    val z2 = params.medium2.impedanceMRayl
    val rCoeff = ((z2 - z1) / (z2 + z1)).let { it * it }
    val tCoeff = (1.0 - rCoeff).coerceIn(0.0, 1.0)

    val oneWayDb = params.medium1.attenuationDbPerCmMHz * params.frequencyMHz * params.depthCm
    val roundTripDb = 2.0 * oneWayDb
    val remainingAmp = 10.0.pow((-roundTripDb / 20.0).coerceAtLeast(-6.0))

    return UltrasoundAnalysis(
      wavelengthMm = lambdaMm,
      axialResolutionMm = axialResMm,
      roundTripEchoMicros = roundTripUs,
      reflectionFraction = rCoeff,
      transmissionFraction = tCoeff,
      oneWayAttenuationDb = oneWayDb,
      roundTripAttenuationDb = roundTripDb,
      remainingAmplitudeFraction = remainingAmp,
      isAirGapBlocked = rCoeff >= 0.99,
    )
  }

  /** Normalized A-scan echo envelope signal across `[0, maxDepthCm]` for ultrasound visualization. */
  fun aScanSignalAt(
    depthCm: Double,
    params: UltrasoundParameters,
    analysis: UltrasoundAnalysis,
  ): Double {
    val sigma = 0.25
    // Initial transducer main-bang pulse near x = 0.
    val mainBang = kotlin.math.exp(-((depthCm - 0.35) / sigma).let { it * it })
    // Reflected interface pulse scaled by sqrt(R) * round-trip attenuation.
    val echoAmp = (kotlin.math.sqrt(analysis.reflectionFraction) * analysis.remainingAmplitudeFraction)
      .coerceIn(0.05, 1.0)
    val dx = depthCm - params.depthCm
    val echo = echoAmp * kotlin.math.exp(-(dx / sigma).let { it * it }) * kotlin.math.cos(2.0 * PI * 3.0 * dx)
    return (mainBang + echo).coerceIn(-1.0, 1.1)
  }

  fun analyzeInfrasound(params: InfrasoundParameters): InfrasoundAnalysis {
    val lambda = params.soundSpeedMps / params.frequencyHz
    val ratio = lambda / params.obstacleSizeMeters
    val regime = when {
      ratio >= 2.0 -> "Strong diffraction (bends right around)"
      ratio >= 0.4 -> "Moderate diffraction"
      else -> "Shadow zone / geometric reflection"
    }
    // Classical Stokes-Kirchhoff trend in dry air: α ≈ 1.6×10⁻⁶ · f² dB/km (order-of-magnitude educational model).
    val alphaInfra = CLASSICAL_ALPHA_COEFF_DB_PER_KM_HZ2 * params.frequencyHz * params.frequencyHz
    val alphaAudible = CLASSICAL_ALPHA_COEFF_DB_PER_KM_HZ2 * params.compareHighFreqHz * params.compareHighFreqHz
    val range10DbKm = (10.0 / alphaInfra.coerceAtLeast(1e-9)).coerceAtMost(20_000.0)

    return InfrasoundAnalysis(
      wavelengthMeters = lambda,
      diffractionRatioLambdaOverD = ratio,
      diffractionRegime = regime,
      attenuationDbPerKm = alphaInfra,
      audibleCompareAttenuationDbPerKm = alphaAudible,
      rangeFor10DbLossKm = range10DbKm,
    )
  }

  companion object {
    /** Approximate classical `f²` atmospheric absorption coefficient in `dB / (km · Hz²)`. */
    const val CLASSICAL_ALPHA_COEFF_DB_PER_KM_HZ2 = 1.6e-6
  }
}
