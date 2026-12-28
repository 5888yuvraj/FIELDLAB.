package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Musical intervals comparing Just Intonation rational ratios against 12-TET equal temperament. */
enum class MusicalInterval(
  val label: String,
  val shortLabel: String,
  val semitones: Int,
  val justRatio: Double,
  val ratioLabel: String,
) {
  UNISON("Unison", "1:1", 0, 1.0, "1:1"),
  MINOR_THIRD("Minor 3rd", "m3", 3, 6.0 / 5.0, "6:5"),
  MAJOR_THIRD("Major 3rd", "M3", 4, 5.0 / 4.0, "5:4"),
  PERFECT_FOURTH("Perfect 4th", "P4", 5, 4.0 / 3.0, "4:3"),
  PERFECT_FIFTH("Perfect 5th", "P5", 7, 3.0 / 2.0, "3:2"),
  OCTAVE("Octave", "Oct", 12, 2.0, "2:1");
}

/** Validated parameters for W48 — Pitch and Frequency (Curriculum W68). */
data class PitchFrequencyParameters(
  /** Selected fundamental frequency in Hz (`55..3520 Hz`). */
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  /** Concert reference pitch `A4` in Hz (`415..466 Hz`, standard `440 Hz`). */
  val referenceA4Hz: Double = DEFAULT_A4_HZ,
  /** Interval ratio overlaid above the root pitch for harmonic comparison. */
  val interval: MusicalInterval = MusicalInterval.PERFECT_FIFTH,
) {
  init {
    require(frequencyHz.isFinite() && frequencyHz in 20.0..20_000.0) {
      "frequencyHz must be in 20..20000"
    }
    require(referenceA4Hz.isFinite() && referenceA4Hz in 400.0..480.0) {
      "referenceA4Hz must be in 400..480"
    }
  }

  companion object {
    const val DEFAULT_FREQUENCY_HZ = 440.0
    const val DEFAULT_A4_HZ = 440.0
    const val A4_MIDI = 69
  }
}

/** Pitch perception, equal-temperament note mapping, and interval error readout. */
data class PitchFrequencyAnalysis(
  val frequencyHz: Double,
  val periodMs: Double,
  val midiNumberExact: Double,
  val nearestMidiNote: Int,
  val noteName: String,
  val octave: Int,
  val exactNoteFreqHz: Double,
  val centsError: Double,
  val equalTempUpperHz: Double,
  val justUpperHz: Double,
  val intervalTemperamentDiffCents: Double,
  val octaveAboveHz: Double,
  val octaveBelowHz: Double,
  val hearingRegister: String,
)

/**
 * Pure Kotlin/JVM physics engine for W48 — Pitch and Frequency (Curriculum W68).
 *
 * Maps logarithmic frequency to musical pitch using 12-tone equal temperament
 * (`f = f_ref · 2^((m − 69)/12)`), cents deviation `Δc = 1200 log₂(f / f_note)`,
 * octave doubling, and Just Intonation vs. equal-temperament interval comparison.
 */
class PitchFrequencyEngine(
  initialParameters: PitchFrequencyParameters = PitchFrequencyParameters(),
) {
  var parameters: PitchFrequencyParameters = initialParameters
    private set

  var phaseRad: Double = 0.0
    private set

  fun updateParameters(next: PitchFrequencyParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double, displayCyclesPerSec: Double = 0.65) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    phaseRad = (phaseRad + 2.0 * PI * displayCyclesPerSec * dtSeconds) % (2.0 * PI)
  }

  fun resetPhase() {
    phaseRad = 0.0
  }

  private fun log2(x: Double): Double = ln(x) / ln(2.0)

  fun midiToFrequencyHz(midi: Double, referenceA4Hz: Double = parameters.referenceA4Hz): Double =
    referenceA4Hz * 2.0.pow((midi - PitchFrequencyParameters.A4_MIDI) / 12.0)

  fun frequencyToMidiExact(freqHz: Double, referenceA4Hz: Double = parameters.referenceA4Hz): Double =
    PitchFrequencyParameters.A4_MIDI + 12.0 * log2(freqHz / referenceA4Hz)

  fun centsBetween(freqHz: Double, refFreqHz: Double): Double =
    1200.0 * log2(freqHz / refFreqHz)

  fun analyze(): PitchFrequencyAnalysis {
    val p = parameters
    val midiExact = frequencyToMidiExact(p.frequencyHz, p.referenceA4Hz)
    val nearestMidi = midiExact.roundToInt()
    val exactNoteFreq = midiToFrequencyHz(nearestMidi.toDouble(), p.referenceA4Hz)
    val cents = centsBetween(p.frequencyHz, exactNoteFreq)

    val pitchClass = ((nearestMidi % 12) + 12) % 12
    val octave = (nearestMidi / 12) - 1
    val noteName = NOTE_NAMES[pitchClass] + octave

    val equalUpper = p.frequencyHz * 2.0.pow(p.interval.semitones / 12.0)
    val justUpper = p.frequencyHz * p.interval.justRatio
    val diffCents = centsBetween(equalUpper, justUpper)

    val register = when {
      p.frequencyHz < 130.0 -> "Bass"
      p.frequencyHz < 262.0 -> "Tenor / Low Mid"
      p.frequencyHz < 524.0 -> "Midrange"
      p.frequencyHz < 1047.0 -> "Treble"
      else -> "Upper Treble"
    }

    return PitchFrequencyAnalysis(
      frequencyHz = p.frequencyHz,
      periodMs = 1000.0 / p.frequencyHz,
      midiNumberExact = midiExact,
      nearestMidiNote = nearestMidi,
      noteName = noteName,
      octave = octave,
      exactNoteFreqHz = exactNoteFreq,
      centsError = cents,
      equalTempUpperHz = equalUpper,
      justUpperHz = justUpper,
      intervalTemperamentDiffCents = diffCents,
      octaveAboveHz = p.frequencyHz * 2.0,
      octaveBelowHz = p.frequencyHz * 0.5,
      hearingRegister = register,
    )
  }

  /** Normalized visual waveform normalized relative to 440 Hz for readability. */
  fun waveAt(xNorm: Double, freqHz: Double, phaseOffsetRad: Double = phaseRad): Double {
    val visualCycles = 2.0 * (freqHz / 440.0).coerceIn(0.4, 4.0)
    return sin(2.0 * PI * visualCycles * xNorm - phaseOffsetRad)
  }

  companion object {
    val NOTE_NAMES = listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
  }
}
