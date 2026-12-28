package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10

class Batch39WavePhysicsTest {

  private val eps = 1e-6

  // --- W47 / W67: Decibel Scale ---

  @Test
  fun decibelScale_ratiosIncoherentAdditionAndInverse() {
    val engine = DecibelScaleEngine(
      DecibelScaleParameters(
        kind = DecibelQuantityKind.POWER_INTENSITY,
        levelDb = 60.0,
        secondaryLevelDb = 60.0,
      ),
    )
    val a = engine.analyze()
    assertEquals(1.0e6, a.equivalentPowerRatio, 1.0)
    assertEquals(1.0e3, a.equivalentAmplitudeRatio, 1e-3)
    assertEquals(60.0 + 10.0 * log10(2.0), a.combinedIncoherentDb, 1e-4)
    assertEquals(10.0 * log10(2.0), a.additionGainOverMaxDb, 1e-4)
    assertEquals("Conversation", a.nearestLandmark.label)

    // Exact round-trip ratio <-> dB for both 10 log10 and 20 log10.
    assertEquals(10.0, engine.dbFromRatio(10.0, DecibelQuantityKind.POWER_INTENSITY), eps)
    assertEquals(20.0, engine.dbFromRatio(10.0, DecibelQuantityKind.FIELD_AMPLITUDE), eps)
    assertEquals(10.0, engine.ratioFromDb(20.0, DecibelQuantityKind.FIELD_AMPLITUDE), eps)

    // Extreme dynamic range stability (120 dB + 0 dB ≈ 120 dB).
    assertEquals(120.0, engine.addIncoherentLevelsDb(120.0, 0.0), 1e-6)
  }

  // --- W48 / W68: Pitch and Frequency ---

  @Test
  fun pitchFrequency_equalTemperamentOctavesAndJustIntervals() {
    val engine = PitchFrequencyEngine(
      PitchFrequencyParameters(
        frequencyHz = 440.0,
        referenceA4Hz = 440.0,
        interval = MusicalInterval.PERFECT_FIFTH,
      ),
    )
    val a4 = engine.analyze()
    assertEquals("A4", a4.noteName)
    assertEquals(69, a4.nearestMidiNote)
    assertEquals(0.0, a4.centsError, eps)
    assertEquals(880.0, a4.octaveAboveHz, eps)
    assertEquals(220.0, a4.octaveBelowHz, eps)
    // Equal-tempered fifth is ~1.955 cents narrower than pure 3:2.
    assertEquals(-1.955, a4.intervalTemperamentDiffCents, 0.05)

    // Major third in 12-TET is ~13.686 cents sharper than pure 5:4.
    engine.updateParameters(engine.parameters.copy(interval = MusicalInterval.MAJOR_THIRD))
    assertEquals(13.686, engine.analyze().intervalTemperamentDiffCents, 0.05)

    // One octave up maps exactly to A5 (MIDI 81).
    engine.updateParameters(engine.parameters.copy(frequencyHz = 880.0))
    assertEquals("A5", engine.analyze().noteName)
    assertEquals(81, engine.analyze().nearestMidiNote)
  }

  // --- W49 / W69: Timbre and Harmonics ---

  @Test
  fun timbreHarmonics_instrumentCentroidOddEvenAndInharmonicBell() {
    val flute = TimbreHarmonicsEngine(TimbreHarmonicsParameters(preset = InstrumentTimbrePreset.FLUTE)).analyze()
    val brass = TimbreHarmonicsEngine(TimbreHarmonicsParameters(preset = InstrumentTimbrePreset.BRASS)).analyze()
    val clarinet = TimbreHarmonicsEngine(TimbreHarmonicsParameters(preset = InstrumentTimbrePreset.CLARINET)).analyze()
    val bell = TimbreHarmonicsEngine(TimbreHarmonicsParameters(preset = InstrumentTimbrePreset.BELL)).analyze()

    assertTrue(flute.isHarmonicSeries)
    assertTrue(brass.spectralCentroidHz > flute.spectralCentroidHz)
    assertNotNull(clarinet.oddToEvenRatio)
    assertTrue(clarinet.oddToEvenRatio!! > 10.0)
    assertFalse(bell.isHarmonicSeries)
    assertNull(bell.oddToEvenRatio)

    // Brightness tilt strictly raises spectral centroid for brass.
    val brightBrass = TimbreHarmonicsEngine(
      TimbreHarmonicsParameters(preset = InstrumentTimbrePreset.BRASS, brightnessTilt = 1.8),
    ).analyze()
    assertTrue(brightBrass.spectralCentroidHz > brass.spectralCentroidHz)
  }

  // --- W50 / W71 & W51 / W72: Doppler Effect & Moving Source ---

  @Test
  fun doppler_generalAndMovingSourceWavelengthAsymmetryAndTransverseZero() {
    val engine = DopplerEffectEngine(
      DopplerParameters(
        sourceFrequencyHz = 440.0,
        soundSpeedMps = 343.0,
        sourceSpeedMps = 85.0,
        observerSpeedMps = 0.0,
        motionMode = DopplerMotionMode.APPROACHING,
      ),
    )
    val a = engine.analyze()
    assertEquals(440.0 * 343.0 / (343.0 - 85.0), a.approachFrequencyHz, 1e-4)
    assertEquals(440.0 * 343.0 / (343.0 + 85.0), a.recedeFrequencyHz, 1e-4)
    assertEquals(a.approachFrequencyHz, a.observedFrequencyHz, 1e-4)
    assertTrue(a.approachRecedeAsymmetryHz > 0.0)
    assertTrue(a.frontWavelengthMeters < a.emittedWavelengthMeters)
    assertTrue(a.backWavelengthMeters > a.emittedWavelengthMeters)
    assertEquals(a.frontWavelengthMeters * a.approachFrequencyHz, 343.0, 1e-4)

    // Purely transverse angle (θ = 90°) yields zero instantaneous radial Doppler shift.
    engine.updateParameters(
      engine.parameters.copy(
        motionMode = DopplerMotionMode.PASSING_ANGLE,
        lineOfSightAngleDeg = 90.0,
        observerSpeedMps = 25.0,
      ),
    )
    val transverse = engine.analyze()
    assertEquals(440.0, transverse.observedFrequencyHz, 1e-4)
    assertEquals(0.0, abs(transverse.frequencyShiftHz), 1e-4)

    // Both source and observer approaching yields strictly higher frequency than source alone.
    engine.updateParameters(
      DopplerParameters(
        sourceFrequencyHz = 440.0,
        soundSpeedMps = 343.0,
        sourceSpeedMps = 50.0,
        observerSpeedMps = 30.0,
        motionMode = DopplerMotionMode.APPROACHING,
      ),
    )
    val both = engine.analyze()
    assertEquals(440.0 * (343.0 + 30.0) / (343.0 - 50.0), both.observedFrequencyHz, 1e-4)
  }
}
