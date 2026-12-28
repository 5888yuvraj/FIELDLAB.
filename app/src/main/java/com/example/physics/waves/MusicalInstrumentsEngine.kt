package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Physical family classification for W59 (`W81`: Musical Instruments). */
enum class InstrumentFamily(val label: String) {
  CHORDOPHONE("String (Chordophone)"),
  AEROPHONE("Air Column (Aerophone)"),
  IDIOPHONE("Solid Bar (Idiophone)"),
  MEMBRANOPHONE("Membrane (Drum)"),
}

/** Instrument model specs comparing physical scaling laws and overtone structures. */
enum class MusicalInstrumentModel(
  val label: String,
  val family: InstrumentFamily,
  val defaultLengthMeters: Double,
  val minLengthMeters: Double,
  val maxLengthMeters: Double,
  val overtoneRatios: List<Double>,
  val relativeAmplitudes: List<Double>,
  val scalingLawSummary: String,
  val isHarmonic: Boolean,
  val referenceFundamentalHz: Double,
) {
  GUITAR(
    label = "Guitar String",
    family = InstrumentFamily.CHORDOPHONE,
    defaultLengthMeters = 0.65,
    minLengthMeters = 0.32,
    maxLengthMeters = 0.90,
    overtoneRatios = listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0),
    relativeAmplitudes = listOf(1.0, 0.72, 0.48, 0.32, 0.18, 0.10),
    scalingLawSummary = "f₁ = (1/2L)√(T/μ) · all harmonics",
    isHarmonic = true,
    referenceFundamentalHz = 196.0, // G3
  ),
  FLUTE(
    label = "Concert Flute",
    family = InstrumentFamily.AEROPHONE,
    defaultLengthMeters = 0.60,
    minLengthMeters = 0.30,
    maxLengthMeters = 0.90,
    overtoneRatios = listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0),
    relativeAmplitudes = listOf(1.0, 0.38, 0.14, 0.06, 0.03, 0.01),
    scalingLawSummary = "Open–open pipe · f₁ = c/(2L_eff)",
    isHarmonic = true,
    referenceFundamentalHz = 285.8,
  ),
  CLARINET(
    label = "Clarinet",
    family = InstrumentFamily.AEROPHONE,
    defaultLengthMeters = 0.60,
    minLengthMeters = 0.30,
    maxLengthMeters = 0.90,
    overtoneRatios = listOf(1.0, 3.0, 5.0, 7.0, 9.0, 11.0),
    relativeAmplitudes = listOf(1.0, 0.80, 0.46, 0.25, 0.12, 0.06),
    scalingLawSummary = "Closed cylindrical bore · odd harmonics dominate",
    isHarmonic = true,
    referenceFundamentalHz = 142.9,
  ),
  MARIMBA(
    label = "Marimba Bar",
    family = InstrumentFamily.IDIOPHONE,
    defaultLengthMeters = 0.42,
    minLengthMeters = 0.20,
    maxLengthMeters = 0.65,
    overtoneRatios = listOf(1.0, 2.756, 5.404, 8.933),
    relativeAmplitudes = listOf(1.0, 0.35, 0.16, 0.08),
    scalingLawSummary = "Free–free bar · f₁ ∝ 1/L² (inharmonic)",
    isHarmonic = false,
    referenceFundamentalHz = 261.6,
  ),
  TIMPANI(
    label = "Timpani Drum",
    family = InstrumentFamily.MEMBRANOPHONE,
    defaultLengthMeters = 0.36, // radius
    minLengthMeters = 0.20,
    maxLengthMeters = 0.50,
    overtoneRatios = listOf(1.0, 1.594, 2.136, 2.296, 2.653),
    relativeAmplitudes = listOf(1.0, 0.62, 0.40, 0.28, 0.18),
    scalingLawSummary = "Circular membrane · Bessel zeros (inharmonic)",
    isHarmonic = false,
    referenceFundamentalHz = 146.8,
  ),
}

/** Computed spectral partial for an instrument model. */
data class InstrumentPartial(
  val index: Int,
  val ratio: Double,
  val frequencyHz: Double,
  val amplitude: Double,
  val nearestIntegerRatio: Int,
  val isHarmonicAligned: Boolean,
)

/** Complete readout for W59 (`W81`: Musical Instruments). */
data class MusicalInstrumentAnalysis(
  val model: MusicalInstrumentModel,
  val fundamentalHz: Double,
  val nearestNoteLabel: String,
  val spectralCentroidHz: Double,
  val partials: List<InstrumentPartial>,
)

/**
 * Pure Kotlin/JVM physics engine for W59 — Musical Instruments (`W81`).
 *
 * Compares tuning scaling laws (`1/L`, `√T`, `1/L²`), harmonic vs. inharmonic spectra,
 * and acoustic resonator family characteristics.
 */
class MusicalInstrumentsEngine {

  private val noteNames = listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")

  fun analyze(
    model: MusicalInstrumentModel,
    lengthMeters: Double = model.defaultLengthMeters,
    tensionMultiplier: Double = 1.0,
    soundSpeedMps: Double = 343.0,
  ): MusicalInstrumentAnalysis {
    val l = lengthMeters.coerceIn(model.minLengthMeters, model.maxLengthMeters)
    val tScale = tensionMultiplier.coerceIn(0.4, 2.5)
    val lRatio = model.defaultLengthMeters / l

    val f1 = when (model) {
      MusicalInstrumentModel.GUITAR -> model.referenceFundamentalHz * lRatio * sqrt(tScale)
      MusicalInstrumentModel.FLUTE -> soundSpeedMps / (2.0 * l)
      MusicalInstrumentModel.CLARINET -> soundSpeedMps / (4.0 * l)
      MusicalInstrumentModel.MARIMBA -> model.referenceFundamentalHz * (lRatio * lRatio)
      MusicalInstrumentModel.TIMPANI -> model.referenceFundamentalHz * lRatio * sqrt(tScale)
    }

    var weightedSum = 0.0
    var totalAmp = 0.0
    val partials = model.overtoneRatios.mapIndexed { idx, ratio ->
      val amp = model.relativeAmplitudes.getOrElse(idx) { 0.05 }
      val freq = f1 * ratio
      weightedSum += amp * freq
      totalAmp += amp
      val nearestInt = ratio.roundToInt().coerceAtLeast(1)
      val aligned = kotlin.math.abs(ratio - nearestInt) < 0.02
      InstrumentPartial(
        index = idx + 1,
        ratio = ratio,
        frequencyHz = freq,
        amplitude = amp,
        nearestIntegerRatio = nearestInt,
        isHarmonicAligned = aligned,
      )
    }

    val centroid = if (totalAmp > 0.0) weightedSum / totalAmp else f1
    return MusicalInstrumentAnalysis(
      model = model,
      fundamentalHz = f1,
      nearestNoteLabel = nearestNoteName(f1),
      spectralCentroidHz = centroid,
      partials = partials,
    )
  }

  /** Normalized additive waveform `y(phaseCycles)` over `[0, 2]` cycles of the fundamental. */
  fun waveformSample(analysis: MusicalInstrumentAnalysis, cycles: Double): Double {
    var sum = 0.0
    var norm = 0.0
    analysis.partials.forEach { p ->
      sum += p.amplitude * sin(2.0 * PI * p.ratio * cycles)
      norm += p.amplitude
    }
    return if (norm > 0.0) sum / norm else 0.0
  }

  private fun nearestNoteName(freqHz: Double): String {
    if (!freqHz.isFinite() || freqHz <= 0.0) return "—"
    val midi = (69.0 + 12.0 * ln(freqHz / 440.0) / ln(2.0)).roundToInt()
    val name = noteNames[((midi % 12) + 12) % 12]
    val octave = (midi / 12) - 1
    return "$name$octave"
  }
}
