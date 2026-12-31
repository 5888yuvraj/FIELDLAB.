package com.example.physics

import com.example.physics.waves.WaveLockMode
import com.example.physics.waves.WaveMediumPreset
import com.example.physics.waves.WaveQuantitiesCi15Facade
import kotlin.math.PI
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Focused pure-JVM tests for CI-15 Wave Speed (W40) and Wavelength & Frequency (W41). */
class WaveQuantitiesCi15EngineTest {

  @Test
  fun w40_tautString_matchesSqrtTensionOverDensityAndTravelTime() {
    val eval = WaveQuantitiesCi15Facade.evaluateWaveSpeed(
      medium = WaveMediumPreset.TAUT_STRING,
      tensionN = 64.0,
      linearDensityKgPerM = 0.25,
      amplitudeM = 0.5,
      referenceFrequencyHz = 2.0,
      travelDistanceM = 32.0,
    )
    assertEquals(16.0, eval.waveSpeedMPerS, 1e-9)
    assertEquals(2.0, eval.travelTimeS, 1e-9)
    assertEquals(8.0, eval.wavelengthM, 1e-9)
    assertEquals(0.5 * 2.0 * PI * 2.0, eval.maxParticleSpeedMPerS, 1e-9)
    assertEquals(3, eval.comparisonBars.size)
    assertTrue(eval.comparisonBars.single { it.isSelected }.label == "String")
  }

  @Test
  fun w40_shallowWater_matchesSqrtGhAndScalesWithDepth() {
    val shallow = WaveQuantitiesCi15Facade.evaluateWaveSpeed(
      medium = WaveMediumPreset.SHALLOW_WATER,
      waterDepthM = 1.0,
    )
    val deep = WaveQuantitiesCi15Facade.evaluateWaveSpeed(
      medium = WaveMediumPreset.SHALLOW_WATER,
      waterDepthM = 4.0,
    )
    assertEquals(sqrt(9.80665 * 1.0), shallow.waveSpeedMPerS, 1e-6)
    assertEquals(2.0 * shallow.waveSpeedMPerS, deep.waveSpeedMPerS, 1e-6)
  }

  @Test
  fun w40_dryAirSound_matchesIdealGas20CelsiusAndIncreasesWithTemp() {
    val cool = WaveQuantitiesCi15Facade.evaluateWaveSpeed(
      medium = WaveMediumPreset.DRY_AIR_SOUND,
      temperatureC = 0.0,
    )
    val room = WaveQuantitiesCi15Facade.evaluateWaveSpeed(
      medium = WaveMediumPreset.DRY_AIR_SOUND,
      temperatureC = 20.0,
    )
    assertEquals(343.2, room.waveSpeedMPerS, 0.4)
    assertTrue(room.waveSpeedMPerS > cool.waveSpeedMPerS)
    assertTrue(room.spatialProfile.size == 100)
  }

  @Test
  fun w41_fixedSpeed_enforcesInverseWavelengthFrequencyRelation() {
    val lowF = WaveQuantitiesCi15Facade.evaluateWavelengthFrequency(
      lockMode = WaveLockMode.FIXED_SPEED,
      frequencyHz = 0.5,
      lockedSpeedMPerS = 4.0,
    )
    val highF = WaveQuantitiesCi15Facade.evaluateWavelengthFrequency(
      lockMode = WaveLockMode.FIXED_SPEED,
      frequencyHz = 2.0,
      lockedSpeedMPerS = 4.0,
    )
    assertEquals(4.0, lowF.waveSpeedMPerS, 1e-9)
    assertEquals(4.0, highF.waveSpeedMPerS, 1e-9)
    assertEquals(8.0, lowF.wavelengthM, 1e-9)
    assertEquals(2.0, highF.wavelengthM, 1e-9)
    assertEquals(4.0, highF.wavelengthM * highF.frequencyHz, 1e-9)
    assertEquals(highF.waveSpeedMPerS, highF.angularFrequencyRadPerS / highF.waveNumberRadPerM, 1e-9)
    assertEquals(4.0, highF.cyclesInWindow / lowF.cyclesInWindow, 1e-9)
  }

  @Test
  fun w41_fixedWavelengthAndFixedFrequency_scaleWaveSpeedConsistently() {
    val fixedLambda = WaveQuantitiesCi15Facade.evaluateWavelengthFrequency(
      lockMode = WaveLockMode.FIXED_WAVELENGTH,
      frequencyHz = 1.5,
      wavelengthM = 3.0,
    )
    assertEquals(4.5, fixedLambda.waveSpeedMPerS, 1e-9)
    assertEquals(1.0 / 1.5, fixedLambda.periodS, 1e-9)

    val fixedFreq = WaveQuantitiesCi15Facade.evaluateWavelengthFrequency(
      lockMode = WaveLockMode.FIXED_FREQUENCY,
      frequencyHz = 2.0,
      wavelengthM = 2.5,
    )
    assertEquals(5.0, fixedFreq.waveSpeedMPerS, 1e-9)
    assertEquals(2.0 * PI / 2.5, fixedFreq.waveNumberRadPerM, 1e-9)
    assertTrue(fixedFreq.inverseCurveFreqToLambda.isNotEmpty())
  }
}
