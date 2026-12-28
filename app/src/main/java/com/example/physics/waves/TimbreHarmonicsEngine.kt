package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * Distinct acoustic instrument timbre profiles defined by partial ratios, relative amplitudes,
 * and amplitude attack/decay envelope shaping (W49 — Timbre & Harmonics / W69).
 *
 * Notice [BELL] intentionally includes inharmonic ratios to demonstrate metallic tone color.
 */
enum class InstrumentTimbrePreset(
  val label: String,
  val shortLabel: String,
  val partialRatios: List<Double>,
  val amplitudes: List<Double>,
  val attackMs: Double,
  val decayTimeS: Double,
  val description: String,
) {
  FLUTE(
    label = "Flute",
    shortLabel = "Flute",
    partialRatios = listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0),
    amplitudes = listOf(1.00, 0.24, 0.08, 0.03, 0.01, 0.0),
    attackMs = 70.0,
    decayTimeS = 0.70,
    description = "Warm fundamental-dominant spectrum with soft breathy attack",
  ),
  CLARINET(
    label = "Clarinet",
    shortLabel = "Clarinet",
    partialRatios = listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0),
    amplitudes = listOf(1.00, 0.08, 0.72, 0.05, 0.42, 0.04),
    attackMs = 45.0,
    decayTimeS = 0.65,
    description = "Hollow woody timbre dominated by odd harmonics (closed–open bore)",
  ),
  VIOLIN(
    label = "Bowed Violin",
    shortLabel = "Violin",
    partialRatios = listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0),
    amplitudes = listOf(1.00, 0.68, 0.46, 0.34, 0.25, 0.18),
    attackMs = 95.0,
    decayTimeS = 0.85,
    description = "Bright sawtooth-like harmonic roll-off with gradual bow onset",
  ),
  BRASS(
    label = "Trumpet / Brass",
    shortLabel = "Brass",
    partialRatios = listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0),
    amplitudes = listOf(0.85, 1.00, 0.82, 0.60, 0.38, 0.24),
    attackMs = 28.0,
    decayTimeS = 0.55,
    description = "Punchy onset with strong 2nd–4th harmonics driving bright centroid",
  ),
  BELL(
    label = "Inharmonic Bell",
    shortLabel = "Bell",
    partialRatios = listOf(1.0, 2.0, 2.76, 4.07, 5.40, 6.80),
    amplitudes = listOf(1.00, 0.65, 0.50, 0.35, 0.22, 0.14),
    attackMs = 6.0,
    decayTimeS = 0.38,
    description = "Instant metallic strike with non-integer overtone ratios",
  );
}

/** Validated parameters for W49 — Timbre and Harmonics (Curriculum W69). */
data class TimbreHarmonicsParameters(
  val preset: InstrumentTimbrePreset = InstrumentTimbrePreset.CLARINET,
  val fundamentalHz: Double = DEFAULT_FUNDAMENTAL_HZ,
  /** Spectral brightness tilt scalar `[0.2, 2.0]` scaling upper partials `k ≥ 2`. */
  val brightnessTilt: Double = 1.0,
) {
  init {
    require(fundamentalHz.isFinite() && fundamentalHz in 80.0..1200.0) {
      "fundamentalHz must be in 80..1200"
    }
    require(brightnessTilt.isFinite() && brightnessTilt in 0.2..2.0) {
      "brightnessTilt must be in 0.2..2.0"
    }
  }

  companion object {
    const val DEFAULT_FUNDAMENTAL_HZ = 261.63 // C4
  }
}

/** Quantitative timbre descriptors distinguishing tone colors at identical pitch & loudness. */
data class TimbreAnalysis(
  val effectiveAmplitudes: List<Double>,
  val spectralCentroidHz: Double,
  val brightnessRatio: Double, // centroid / f₁
  val oddToEvenRatio: Double?,
  val isHarmonicSeries: Boolean,
  val peakWaveAmplitude: Double,
  val toneCharacter: String,
)

/**
 * Pure Kotlin/JVM physics engine for W49 — Timbre and Harmonics (Curriculum W69).
 *
 * Demonstrates why equal pitch (`f₁`) and equal loudness still sound unmistakably different:
 * relative partial energy (spectral centroid), odd/even balance, harmonicity vs. inharmonicity,
 * and attack–decay temporal envelope shaping.
 */
class TimbreHarmonicsEngine(
  initialParameters: TimbreHarmonicsParameters = TimbreHarmonicsParameters(),
) {
  var parameters: TimbreHarmonicsParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun updateParameters(next: TimbreHarmonicsParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  fun effectiveAmplitudes(): List<Double> {
    val p = parameters
    return p.preset.amplitudes.mapIndexed { idx, amp ->
      if (idx == 0) amp else (amp * p.brightnessTilt).coerceAtMost(1.5)
    }
  }

  fun analyze(): TimbreAnalysis {
    val p = parameters
    val eff = effectiveAmplitudes()
    val ratios = p.preset.partialRatios
    val ampSum = eff.sum().coerceAtLeast(1e-9)
    val centroid = eff.indices.sumOf { i -> ratios[i] * p.fundamentalHz * eff[i] } / ampSum
    val brightness = centroid / p.fundamentalHz

    val isHarmonic = ratios.all { r -> abs(r - kotlin.math.round(r)) < 1e-4 }
    val oddPower = eff.indices.filter { it % 2 == 0 }.sumOf { eff[it] * eff[it] }
    val evenPower = eff.indices.filter { it % 2 == 1 }.sumOf { eff[it] * eff[it] }
    val oddEven = if (isHarmonic && evenPower > 1e-9) oddPower / evenPower else null

    var peak = 0.0
    val samples = 256
    for (s in 0 until samples) {
      val cyc = s.toDouble() / samples
      peak = max(peak, abs(steadyWaveformAt(cyc, phaseOffsetRad = 0.0)))
    }

    val character = when {
      !isHarmonic -> "Metallic / Inharmonic"
      brightness < 1.5 -> "Warm / Pure"
      oddEven != null && oddEven > 5.0 -> "Hollow / Woody"
      brightness > 2.6 -> "Bright / Brassy"
      else -> "Rich / Balanced"
    }

    return TimbreAnalysis(
      effectiveAmplitudes = eff,
      spectralCentroidHz = centroid,
      brightnessRatio = brightness,
      oddToEvenRatio = oddEven,
      isHarmonicSeries = isHarmonic,
      peakWaveAmplitude = peak,
      toneCharacter = character,
    )
  }

  /** Normalized attack–decay amplitude envelope over `t ∈ [0, 1]` s. */
  fun envelopeAt(tNormSeconds: Double): Double {
    val attackS = (parameters.preset.attackMs / 1000.0).coerceAtLeast(0.004)
    val t = tNormSeconds.coerceIn(0.0, 1.0)
    return if (t < attackS) {
      t / attackS
    } else {
      exp(-(t - attackS) / parameters.preset.decayTimeS)
    }
  }

  /** Steady-state additive waveform over `cycles ∈ [0, 2]` fundamental cycles. */
  fun steadyWaveformAt(cycles: Double, phaseOffsetRad: Double = timeSeconds * 2.5): Double {
    val eff = effectiveAmplitudes()
    val ratios = parameters.preset.partialRatios
    var sum = 0.0
    for (i in eff.indices) {
      sum += eff[i] * sin(2.0 * PI * ratios[i] * cycles - ratios[i] * phaseOffsetRad)
    }
    return sum
  }
}
