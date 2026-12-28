package com.example.physics.waves

import kotlin.math.sqrt

/** State of matter category for acoustic speed comparison. */
enum class AcousticMediumState(val label: String) {
  GAS("Gas"),
  LIQUID("Liquid"),
  SOLID("Solid"),
}

/**
 * Standard physical media with SI thermodynamic/elastic properties for W44 — Speed of Sound (W64).
 *
 * - Gases: `c = √(γ R T / M)`
 * - Liquids: `c = √(B / ρ)` (with gentle temperature coefficient for water)
 * - Solids: longitudinal rod `c_rod = √(E / ρ)`, bulk P-wave `c_bulk = √((B + 4G/3) / ρ)`,
 *   and transverse shear `c_shear = √(G / ρ)`.
 */
enum class SoundMediumPreset(
  val label: String,
  val shortLabel: String,
  val state: AcousticMediumState,
  val densityKgPerM3: Double,
  val gamma: Double = 1.4,
  val molarMassKgPerMol: Double = 0.02897,
  val bulkModulusPa: Double = 0.0,
  val youngsModulusPa: Double = 0.0,
  val shearModulusPa: Double = 0.0,
) {
  DRY_AIR(
    label = "Dry Air",
    shortLabel = "Air",
    state = AcousticMediumState.GAS,
    densityKgPerM3 = 1.204,
    gamma = 1.400,
    molarMassKgPerMol = 0.028965,
  ),
  HELIUM(
    label = "Helium",
    shortLabel = "He",
    state = AcousticMediumState.GAS,
    densityKgPerM3 = 0.1664,
    gamma = 1.667,
    molarMassKgPerMol = 0.0040026,
  ),
  CO2(
    label = "Carbon Dioxide",
    shortLabel = "CO₂",
    state = AcousticMediumState.GAS,
    densityKgPerM3 = 1.842,
    gamma = 1.289,
    molarMassKgPerMol = 0.04401,
  ),
  FRESH_WATER(
    label = "Fresh Water",
    shortLabel = "Water",
    state = AcousticMediumState.LIQUID,
    densityKgPerM3 = 998.2,
    bulkModulusPa = 2.18e9,
  ),
  SEAWATER(
    label = "Seawater",
    shortLabel = "Sea H₂O",
    state = AcousticMediumState.LIQUID,
    densityKgPerM3 = 1025.0,
    bulkModulusPa = 2.34e9,
  ),
  ALUMINUM(
    label = "Aluminum",
    shortLabel = "Al",
    state = AcousticMediumState.SOLID,
    densityKgPerM3 = 2700.0,
    bulkModulusPa = 76.0e9,
    youngsModulusPa = 69.0e9,
    shearModulusPa = 26.0e9,
  ),
  STEEL(
    label = "Structural Steel",
    shortLabel = "Steel",
    state = AcousticMediumState.SOLID,
    densityKgPerM3 = 7850.0,
    bulkModulusPa = 160.0e9,
    youngsModulusPa = 200.0e9,
    shearModulusPa = 79.3e9,
  );
}

/** Validated parameters for W44 — Speed of Sound (Curriculum W64). */
data class SpeedOfSoundParameters(
  val medium: SoundMediumPreset = SoundMediumPreset.DRY_AIR,
  /** Medium temperature in degrees Celsius (`−40..+80 °C`). Strongly affects gases. */
  val temperatureC: Double = DEFAULT_TEMP_C,
  /** Test acoustic frequency (Hz) for wavelength `λ = c / f`. */
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  /** Test propagation distance `d` (m) for pulse transit time `t = d / c`. */
  val distanceMeters: Double = DEFAULT_DISTANCE_M,
) {
  init {
    require(temperatureC.isFinite() && temperatureC in -100.0..200.0) {
      "temperatureC must be in -100..200"
    }
    require(frequencyHz.isFinite() && frequencyHz > 0.0) { "frequencyHz must be > 0" }
    require(distanceMeters.isFinite() && distanceMeters > 0.0) { "distanceMeters must be > 0" }
  }

  companion object {
    const val DEFAULT_TEMP_C = 20.0
    const val DEFAULT_FREQUENCY_HZ = 440.0
    const val DEFAULT_DISTANCE_M = 500.0
    const val UNIVERSAL_GAS_CONSTANT = 8.314462618
    const val STANDARD_AIR_20C_MPS = 343.21
  }
}

/** Derived speed-of-sound metrics and comparisons. */
data class SpeedOfSoundAnalysis(
  val speedMps: Double,
  val shearSpeedMps: Double?,
  val linearAirApproxMps: Double?,
  val temperatureKelvin: Double,
  val densityKgPerM3: Double,
  val acousticImpedanceRayl: Double,
  val wavelengthMeters: Double,
  val transitTimeSeconds: Double,
  val ratioVsAir20C: Double,
  val formulaText: String,
)

/**
 * Pure Kotlin/JVM physics engine for W44 — Speed of Sound (Curriculum W64).
 *
 * Computes speed of sound in gases `√(γRT/M)`, liquids `√(B/ρ)`, and solids
 * `√((B + 4G/3)/ρ)` (plus transverse shear `√(G/ρ)`), pulse transit time, and wavelength.
 */
class SpeedOfSoundEngine(
  initialParameters: SpeedOfSoundParameters = SpeedOfSoundParameters(),
) {
  var parameters: SpeedOfSoundParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun updateParameters(next: SpeedOfSoundParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  fun speedForMedium(medium: SoundMediumPreset, temperatureC: Double): Double {
    val tK = temperatureC + 273.15
    return when (medium.state) {
      AcousticMediumState.GAS ->
        sqrt((medium.gamma * SpeedOfSoundParameters.UNIVERSAL_GAS_CONSTANT * tK) / medium.molarMassKgPerMol)
      AcousticMediumState.LIQUID -> {
        // Approximate thermal stiffening of water near 20 °C (+3.0 m/s per °C, clamped to positive).
        val base = sqrt(medium.bulkModulusPa / medium.densityKgPerM3)
        (base + 3.0 * (temperatureC - 20.0)).coerceAtLeast(1000.0)
      }
      AcousticMediumState.SOLID ->
        sqrt((medium.bulkModulusPa + (4.0 / 3.0) * medium.shearModulusPa) / medium.densityKgPerM3)
    }
  }

  fun analyze(): SpeedOfSoundAnalysis {
    val p = parameters
    val m = p.medium
    val tK = p.temperatureC + 273.15
    val c = speedForMedium(m, p.temperatureC)
    val rho = if (m.state == AcousticMediumState.GAS) {
      // Ideal gas density at 1 atm = 101,325 Pa.
      (101_325.0 * m.molarMassKgPerMol) / (SpeedOfSoundParameters.UNIVERSAL_GAS_CONSTANT * tK)
    } else {
      m.densityKgPerM3
    }
    val shear = if (m.state == AcousticMediumState.SOLID && m.shearModulusPa > 0.0) {
      sqrt(m.shearModulusPa / rho)
    } else {
      null
    }
    val airApprox = if (m == SoundMediumPreset.DRY_AIR) {
      331.3 + 0.606 * p.temperatureC
    } else {
      null
    }
    val formula = when (m.state) {
      AcousticMediumState.GAS -> "c = √(γ R T / M)"
      AcousticMediumState.LIQUID -> "c = √(B / ρ)"
      AcousticMediumState.SOLID -> "c_P = √((B + 4G/3) / ρ)"
    }

    return SpeedOfSoundAnalysis(
      speedMps = c,
      shearSpeedMps = shear,
      linearAirApproxMps = airApprox,
      temperatureKelvin = tK,
      densityKgPerM3 = rho,
      acousticImpedanceRayl = rho * c,
      wavelengthMeters = c / p.frequencyHz,
      transitTimeSeconds = p.distanceMeters / c,
      ratioVsAir20C = c / SpeedOfSoundParameters.STANDARD_AIR_20C_MPS,
      formulaText = formula,
    )
  }

  /** Normalized pulse front position `[0, 1]` along `distanceMeters` using slow-motion factor. */
  fun pulseProgress(speedMps: Double, tSeconds: Double = timeSeconds): Double {
    // Visual race scaled so 343 m/s crosses 500 m in ~1.6 s.
    val cycleSeconds = (parameters.distanceMeters / speedMps) * 1.1
    val loopDuration = cycleSeconds.coerceIn(0.08, 4.0)
    return (tSeconds % loopDuration) / loopDuration
  }

  /** Single-shot capped progress `[0, 1]` for fair side-by-side race against Dry Air 20 °C. */
  fun raceFraction(speedMps: Double, tSeconds: Double = timeSeconds): Double {
    // Scale elapsed animation seconds into real acoustic seconds (0.35 real s per visual s).
    val realTime = tSeconds * 0.35
    return ((speedMps * realTime) / parameters.distanceMeters).coerceIn(0.0, 1.0)
  }
}
