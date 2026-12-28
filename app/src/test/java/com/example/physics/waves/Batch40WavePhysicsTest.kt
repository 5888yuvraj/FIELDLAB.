package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Batch40WavePhysicsTest {

  @Test
  fun movingObserverDoppler_hasUniformWavelengthAndSymmetricShift() {
    val engine = DopplerEffectEngine(
      DopplerParameters(
        sourceFrequencyHz = 440.0,
        soundSpeedMps = 343.0,
        sourceSpeedMps = 0.0,
        observerSpeedMps = 34.3,
        motionMode = DopplerMotionMode.APPROACHING,
      ),
    )
    val a = engine.analyze()
    assertEquals(484.0, a.approachFrequencyHz, 1e-6)
    assertEquals(396.0, a.recedeFrequencyHz, 1e-6)
    assertEquals(0.0, a.approachRecedeAsymmetryHz, 1e-9)
    assertEquals(a.emittedWavelengthMeters, a.frontWavelengthMeters, 1e-9)
    assertEquals(a.emittedWavelengthMeters, a.backWavelengthMeters, 1e-9)
  }

  @Test
  fun bothMovingDoppler_breaksSymmetryWhenSwappingSpeeds() {
    val headOn = BothMovingDopplerEngine(
      BothMovingDopplerParameters(
        sourceFrequencyHz = 500.0,
        soundSpeedMps = 343.0,
        sourceSpeedMps = 100.0,
        observerSpeedMps = 20.0,
        motionCase = RelativeDopplerCase.HEAD_ON,
      ),
    ).analyze()

    assertEquals(500.0 * (343.0 + 20.0) / (343.0 - 100.0), headOn.observedFrequencyHz, 1e-6)
    assertEquals(500.0 * (343.0 + 100.0) / (343.0 - 20.0), headOn.swappedSpeedFrequencyHz, 1e-6)
    assertTrue("Swapping source and observer speeds must change frequency", headOn.frameAsymmetryHz > 50.0)

    val srcChase = BothMovingDopplerEngine(
      BothMovingDopplerParameters(
        sourceFrequencyHz = 440.0,
        soundSpeedMps = 343.0,
        sourceSpeedMps = 40.0,
        observerSpeedMps = 40.0,
        motionCase = RelativeDopplerCase.SOURCE_CHASING,
      ),
    ).analyze()
    assertEquals(440.0, srcChase.observedFrequencyHz, 1e-6)
  }

  @Test
  fun sonicBoom_computesMachConeOnlyAboveMachOne() {
    val sub = SonicBoomEngine(SonicBoomParameters(machNumber = 0.85, soundSpeedMps = 340.0, altitudeMeters = 3000.0)).analyze()
    assertFalse(sub.hasMachCone)
    assertNull(sub.machHalfAngleDeg)
    assertNull(sub.boomDelaySeconds)
    assertEquals(0.0, sub.relativeBoomStrength, 1e-9)

    val sup = SonicBoomEngine(SonicBoomParameters(machNumber = 2.0, soundSpeedMps = 340.0, altitudeMeters = 3000.0)).analyze()
    assertTrue(sup.hasMachCone)
    assertEquals(30.0, sup.machHalfAngleDeg!!, 1e-6)
    assertEquals(asin(0.5) * 180.0 / PI, sup.machHalfAngleDeg!!, 1e-6)
    val expectedLag = 3000.0 * sqrt(3.0)
    assertEquals(expectedLag, sup.groundLagDistanceMeters!!, 1e-6)
    assertEquals(expectedLag / 680.0, sup.boomDelaySeconds!!, 1e-6)
  }

  @Test
  fun roomAcoustics_echoDelayAndSabineVsEyring() {
    val engine = RoomAcousticsEngine()
    val near = engine.analyzeEcho(EchoParameters(reflectorDistanceMeters = 10.0, airTemperatureCelsius = 20.0))
    assertFalse(near.isDistinctEcho)
    assertTrue(near.minimumDistinctDistanceMeters > 17.0)

    val canyon = engine.analyzeEcho(EchoParameters(reflectorDistanceMeters = 171.71, airTemperatureCelsius = 20.0))
    assertTrue(canyon.isDistinctEcho)
    assertEquals(1.0, canyon.roundTripSeconds, 0.01)
    assertTrue(canyon.bounces[1].relativeAmplitude < canyon.bounces[0].relativeAmplitude)

    val liveRoom = engine.analyzeReverberation(ReverberationParameters(volumeM3 = 200.0, surfaceAreaM2 = 200.0, meanAbsorption = 0.1))
    assertEquals(0.161 * 200.0 / 20.0, liveRoom.rt60SabineSeconds, 1e-6)
    assertTrue("Eyring predicts shorter RT60 than Sabine", liveRoom.rt60EyringSeconds < liveRoom.rt60SabineSeconds)

    val deadRoom = engine.analyzeReverberation(ReverberationParameters(volumeM3 = 200.0, surfaceAreaM2 = 200.0, meanAbsorption = 0.8))
    assertTrue("Sabine overestimates strongly in dead rooms", deadRoom.sabineEyringDifferencePercent > 40.0)
  }

  @Test
  fun airColumnsAndOrganPipes_enforceEndCorrectionAndOddHarmonics() {
    val engine = AirColumnEngine()
    val col = engine.analyzeAirColumn(
      AirColumnParameters(
        tuningForkFrequencyHz = 512.0,
        tubeLengthMeters = 0.16,
        tubeRadiusMeters = 0.02,
        soundSpeedMps = 343.0,
      ),
    )
    assertEquals(0.012, col.endCorrectionMeters, 1e-9)
    assertEquals(col.wavelengthMeters / 2.0, col.deltaLMeters, 1e-9)
    assertEquals(343.0, col.measuredSpeedFromDeltaL, 1e-6)
    assertNotNull(col.nearestResonanceOrder)
    assertEquals(1, col.nearestResonanceOrder)

    val open = engine.analyzeOrganPipe(OrganPipeParameters(pipeType = OrganPipeType.OPEN_OPEN, pipeLengthMeters = 0.5, pipeRadiusMeters = 0.0))
    val closed = engine.analyzeOrganPipe(OrganPipeParameters(pipeType = OrganPipeType.CLOSED_OPEN, pipeLengthMeters = 0.5, pipeRadiusMeters = 0.0))
    assertEquals(2.0, open.frequencyRatioOpenToClosed, 1e-6)
    assertEquals(listOf(1, 2, 3, 4, 5, 6), open.harmonics.map { it.harmonicNumber })
    assertEquals(listOf(1, 3, 5, 7, 9, 11), closed.harmonics.map { it.harmonicNumber })
  }

  @Test
  fun musicalInstruments_scalingLawsAndInharmonicity() {
    val engine = MusicalInstrumentsEngine()
    val g1 = engine.analyze(MusicalInstrumentModel.GUITAR, lengthMeters = 0.65, tensionMultiplier = 1.0)
    val gHalf = engine.analyze(MusicalInstrumentModel.GUITAR, lengthMeters = 0.325, tensionMultiplier = 1.0)
    assertEquals(g1.fundamentalHz * 2.0, gHalf.fundamentalHz, 0.2)
    assertTrue(g1.partials.all { it.isHarmonicAligned })

    val m1 = engine.analyze(MusicalInstrumentModel.MARIMBA, lengthMeters = 0.42)
    val mHalf = engine.analyze(MusicalInstrumentModel.MARIMBA, lengthMeters = 0.21)
    assertEquals(m1.fundamentalHz * 4.0, mHalf.fundamentalHz, 0.5)
    assertTrue(m1.partials.any { !it.isHarmonicAligned })
  }

  @Test
  fun beyondAudibleAcoustics_ultrasoundAirGapAndInfrasoundDiffraction() {
    val engine = BeyondAudibleAcousticsEngine()
    val airTissue = engine.analyzeUltrasound(
      UltrasoundParameters(medium1 = UltrasoundMedium.AIR, medium2 = UltrasoundMedium.SOFT_TISSUE),
    )
    assertTrue("Air-to-tissue must block >99% of ultrasound", airTissue.isAirGapBlocked)
    assertTrue(airTissue.reflectionFraction > 0.99)

    val gelTissue = engine.analyzeUltrasound(
      UltrasoundParameters(medium1 = UltrasoundMedium.GEL_COUPLER, medium2 = UltrasoundMedium.SOFT_TISSUE, frequencyMHz = 5.0),
    )
    assertFalse(gelTissue.isAirGapBlocked)
    assertTrue("Coupling gel transmits >99%", gelTissue.transmissionFraction > 0.99)
    val higherFreq = engine.analyzeUltrasound(
      UltrasoundParameters(medium1 = UltrasoundMedium.GEL_COUPLER, medium2 = UltrasoundMedium.SOFT_TISSUE, frequencyMHz = 10.0),
    )
    assertEquals(gelTissue.axialResolutionMm / 2.0, higherFreq.axialResolutionMm, 1e-6)
    assertTrue(higherFreq.roundTripAttenuationDb > gelTissue.roundTripAttenuationDb)

    val infra = engine.analyzeInfrasound(InfrasoundParameters(frequencyHz = 1.0, obstacleSizeMeters = 100.0, soundSpeedMps = 343.0))
    assertEquals(343.0, infra.wavelengthMeters, 1e-6)
    assertEquals(3.43, infra.diffractionRatioLambdaOverD, 1e-6)
    assertTrue(infra.attenuationDbPerKm < infra.audibleCompareAttenuationDbPerKm / 1000.0)
  }
}
