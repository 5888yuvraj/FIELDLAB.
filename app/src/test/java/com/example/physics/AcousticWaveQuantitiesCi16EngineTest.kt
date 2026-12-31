package com.example.physics

import com.example.physics.waves.AcousticWaveQuantitiesCi16Facade
import com.example.physics.waves.DispersionModel
import com.example.physics.waves.DispersionRegime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AcousticWaveQuantitiesCi16EngineTest {

  @Test
  fun w70_acousticBeats_a4Plus4HzMatchesExactBeatAndCarrierLaws() {
    val ev = AcousticWaveQuantitiesCi16Facade.evaluateAcousticBeats(
      frequency1Hz = 440.0,
      frequency2Hz = 444.0,
      amplitude1Norm = 1.0,
      amplitude2Norm = 1.0,
    )
    assertEquals(4.0, ev.beatFrequencyHz, 1e-6)
    assertEquals(442.0, ev.carrierFrequencyHz, 1e-6)
    assertEquals(0.25, ev.beatPeriodS!!, 1e-6)
    assertEquals(1.0, ev.modulationDepth, 1e-6)
    assertEquals(343.2 / 442.0, ev.wavelengthAvgM, 1e-4)
    assertEquals("AUDIBLE BEATS", ev.regimeLabel)
    assertEquals(ev.resultantWave.size, ev.upperEnvelope.size)
    assertTrue(ev.envelopeMaxNorm == 2.0)
    assertEquals(0.0, ev.envelopeMinNorm, 1e-9)
  }

  @Test
  fun w70_acousticBeats_unisonAndRoughnessRegimes() {
    val unison = AcousticWaveQuantitiesCi16Facade.evaluateAcousticBeats(
      frequency1Hz = 440.0,
      frequency2Hz = 440.0,
    )
    assertEquals(0.0, unison.beatFrequencyHz, 1e-9)
    assertNull(unison.beatPeriodS)
    assertEquals("UNISON · NO BEATS", unison.regimeLabel)

    val rough = AcousticWaveQuantitiesCi16Facade.evaluateAcousticBeats(
      frequency1Hz = 440.0,
      frequency2Hz = 468.0,
      amplitude1Norm = 1.0,
      amplitude2Norm = 0.5,
    )
    assertEquals(28.0, rough.beatFrequencyHz, 1e-6)
    assertEquals("ROUGHNESS ZONE", rough.regimeLabel)
    assertTrue(rough.modulationDepth < 0.99)
  }

  @Test
  fun w84_acousticInterference_inPhaseCenterGivesPlus6DbOverSingleSpeaker() {
    val ev = AcousticWaveQuantitiesCi16Facade.evaluateAcousticInterference(
      frequencyHz = 686.4,
      separationM = 1.5,
      relativePhaseDeg = 0.0,
      isCoherent = true,
      singleSpeakerSplDb = 70.0,
      probeXM = 6.0,
      probeYM = 0.0,
    )
    assertEquals(0.5, ev.wavelengthM, 1e-3)
    assertEquals(0.0, ev.pathDifferenceM, 1e-6)
    assertEquals(76.02, ev.coherentSplDb, 0.05)
    assertEquals(73.01, ev.incoherentSplDb, 0.05)
    assertEquals(3.01, ev.interferenceGainDb, 0.05)
    assertTrue(ev.constructiveCount >= 5)
    assertTrue(ev.destructiveCount >= 4)
  }

  @Test
  fun w84_acousticInterference_antiphaseNullAndIncoherentFlatBaseline() {
    val anti = AcousticWaveQuantitiesCi16Facade.evaluateAcousticInterference(
      frequencyHz = 686.4,
      separationM = 1.5,
      relativePhaseDeg = 180.0,
      isCoherent = true,
      singleSpeakerSplDb = 70.0,
      probeXM = 6.0,
      probeYM = 0.0,
    )
    assertTrue(anti.coherentSplDb < 30.0)
    assertTrue(anti.classificationLabel.contains("DESTRUCTIVE"))

    val inc = AcousticWaveQuantitiesCi16Facade.evaluateAcousticInterference(
      frequencyHz = 686.4,
      separationM = 1.5,
      relativePhaseDeg = 180.0,
      isCoherent = false,
      singleSpeakerSplDb = 70.0,
      probeXM = 6.0,
      probeYM = 0.0,
    )
    assertEquals(inc.incoherentSplDb, inc.coherentSplDb, 0.02)
    assertEquals(0.0, inc.interferenceGainDb, 0.02)
    assertTrue(inc.classificationLabel.contains("INCOHERENT"))
  }

  @Test
  fun w96_mechanicalDispersion_stiffStringIsAnomalousAndMatchesSecant() {
    val ev = AcousticWaveQuantitiesCi16Facade.evaluateMechanicalDispersion(
      model = DispersionModel.STIFF_STRING,
      probeKRadPerM = 2.0,
      stiffnessAlphaM2 = 0.2,
      baseSpeedMps = 2.5,
    )
    assertEquals(DispersionRegime.ANOMALOUS, ev.regime)
    assertTrue(ev.groupVelocityMps > ev.phaseVelocityMps)
    assertEquals(ev.groupVelocityMps, ev.secantGroupVelocityMps, 0.15)
    assertEquals(120, ev.omegaCurve.size)
  }

  @Test
  fun w96_mechanicalDispersion_deepWaterLinearAndBackwardRegimes() {
    val water = AcousticWaveQuantitiesCi16Facade.evaluateMechanicalDispersion(
      model = DispersionModel.DEEP_WATER,
      probeKRadPerM = 2.0,
    )
    assertEquals(DispersionRegime.NORMAL, water.regime)
    assertEquals(0.5, water.ratioVgOverVp, 1e-4)

    val linear = AcousticWaveQuantitiesCi16Facade.evaluateMechanicalDispersion(
      model = DispersionModel.NON_DISPERSIVE,
      probeKRadPerM = 2.0,
      baseSpeedMps = 3.0,
    )
    assertEquals(DispersionRegime.NON_DISPERSIVE, linear.regime)
    assertEquals(3.0, linear.phaseVelocityMps, 1e-6)
    assertEquals(3.0, linear.groupVelocityMps, 1e-6)

    val back = AcousticWaveQuantitiesCi16Facade.evaluateMechanicalDispersion(
      model = DispersionModel.BACKWARD_ENVELOPE,
      probeKRadPerM = 2.0,
    )
    assertEquals(DispersionRegime.BACKWARD, back.regime)
    assertTrue(back.groupVelocityMps < 0.0 && back.phaseVelocityMps > 0.0)
  }
}
