package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Acoustic medium specifying density, wave speed, and standard SPL reference pressure. */
enum class SoundPressureMedium(
  val label: String,
  val shortLabel: String,
  val densityKgPerM3: Double,
  val speedMps: Double,
  val refPressurePa: Double,
  val ambientPressurePa: Double,
) {
  AIR_20C(
    label = "Air (20 °C)",
    shortLabel = "Air",
    densityKgPerM3 = 1.204,
    speedMps = 343.2,
    refPressurePa = 20.0e-6, // 20 µPa standard in air
    ambientPressurePa = 101_325.0,
  ),
  WATER_20C(
    label = "Water (20 °C)",
    shortLabel = "Water",
    densityKgPerM3 = 998.2,
    speedMps = 1482.0,
    refPressurePa = 1.0e-6, // 1 µPa standard underwater
    ambientPressurePa = 101_325.0,
  );

  val acousticImpedanceRayl: Double
    get() = densityKgPerM3 * speedMps
}

/** Validated parameters for W46 — Sound Pressure (Curriculum W66). */
data class SoundPressureParameters(
  val medium: SoundPressureMedium = SoundPressureMedium.AIR_20C,
  /** Target Sound Pressure Level `L_p` (dB re `p_ref`). */
  val splDb: Double = DEFAULT_SPL_DB,
  /** Harmonic wave frequency (Hz). */
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
) {
  init {
    require(splDb.isFinite() && splDb in 0.0..180.0) { "splDb must be in 0..180" }
    require(frequencyHz.isFinite() && frequencyHz > 0.0) { "frequencyHz must be > 0" }
  }

  companion object {
    const val DEFAULT_SPL_DB = 70.0
    const val DEFAULT_FREQUENCY_HZ = 500.0
  }
}

/** Derived acoustic pressure, particle motion, impedance, and SPL metrics. */
data class SoundPressureAnalysis(
  val acousticImpedanceRayl: Double,
  val pRmsPa: Double,
  val pPeakPa: Double,
  val pPeakToPeakPa: Double,
  val overpressureFractionOfAtm: Double,
  val particleVelocityPeakMps: Double,
  val particleDisplacementPeakM: Double,
  val intensityWPerM2: Double,
  val intensityLevelDb: Double,
  val wavelengthMeters: Double,
  val wavenumberRadPerM: Double,
  val angularFreqRadPerS: Double,
  val splDb: Double,
)

/**
 * Pure Kotlin/JVM physics engine for W46 — Sound Pressure (Curriculum W66).
 *
 * Models plane harmonic acoustic waves linking acoustic pressure perturbation `Δp`,
 * particle displacement `s`, and particle velocity `u`:
 * - `s(x, t) = −s_max cos(kx − ωt)`
 * - `u(x, t) = ∂s/∂t = v_max sin(kx − ωt)` (in phase with `Δp`)
 * - `Δp(x, t) = −B ∂s/∂x = p_max sin(kx − ωt)` (90° ahead of displacement `s`)
 * - `p_max = Z v_max = ρ c ω s_max`, `p_rms = p_max / √2`, `L_p = 20 log₁₀(p_rms / p_ref)`.
 */
class SoundPressureEngine(
  initialParameters: SoundPressureParameters = SoundPressureParameters(),
) {
  var parameters: SoundPressureParameters = initialParameters
    private set

  /** Normalized animated cycle phase `ω t` in radians (slow-motion visual display). */
  var phaseRad: Double = 0.0
    private set

  fun updateParameters(next: SoundPressureParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double, displayCyclesPerSec: Double = 0.55) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    phaseRad = (phaseRad + 2.0 * PI * displayCyclesPerSec * dtSeconds) % (2.0 * PI)
  }

  fun resetPhase() {
    phaseRad = 0.0
  }

  fun analyze(): SoundPressureAnalysis {
    val p = parameters
    val m = p.medium
    val z = m.acousticImpedanceRayl
    val omega = 2.0 * PI * p.frequencyHz
    val lambda = m.speedMps / p.frequencyHz
    val k = 2.0 * PI / lambda

    val pRms = m.refPressurePa * 10.0.pow(p.splDb / 20.0)
    val pPeak = pRms * sqrt(2.0)
    val vPeak = pPeak / z
    val sPeak = vPeak / omega
    val intensity = (pRms * pRms) / z
    val levelI = 10.0 * log10((intensity / 1.0e-12).coerceAtLeast(1e-12))

    return SoundPressureAnalysis(
      acousticImpedanceRayl = z,
      pRmsPa = pRms,
      pPeakPa = pPeak,
      pPeakToPeakPa = 2.0 * pPeak,
      overpressureFractionOfAtm = pPeak / m.ambientPressurePa,
      particleVelocityPeakMps = vPeak,
      particleDisplacementPeakM = sPeak,
      intensityWPerM2 = intensity,
      intensityLevelDb = levelI,
      wavelengthMeters = lambda,
      wavenumberRadPerM = k,
      angularFreqRadPerS = omega,
      splDb = p.splDb,
    )
  }

  /** Normalized acoustic pressure perturbation `Δp / p_max = sin(2π x/λ − φ)`. */
  fun normalizedPressureAt(wavelengthsX: Double, phaseOffsetRad: Double = phaseRad): Double =
    sin(2.0 * PI * wavelengthsX - phaseOffsetRad)

  /** Normalized particle velocity `u / v_max = sin(2π x/λ − φ)` (in phase with `Δp`). */
  fun normalizedVelocityAt(wavelengthsX: Double, phaseOffsetRad: Double = phaseRad): Double =
    sin(2.0 * PI * wavelengthsX - phaseOffsetRad)

  /** Normalized particle displacement `s / s_max = −cos(2π x/λ − φ)` (90° quadrature with `Δp`). */
  fun normalizedDisplacementAt(wavelengthsX: Double, phaseOffsetRad: Double = phaseRad): Double =
    -cos(2.0 * PI * wavelengthsX - phaseOffsetRad)
}
