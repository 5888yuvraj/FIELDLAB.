package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

class WaveEnergyPowerEngineTest {

  @Test
  fun travelingWave_satisfiesLocalEquipartitionAndPowerFluxIdentity() {
    val p = WaveEnergyPowerParameters.baseline() // A=0.05, f=2, μ=0.04, T=16 => v=20, λ=10
    assertEquals(20.0, p.waveSpeedMPerS, 1e-12)
    assertEquals(10.0, p.wavelengthM!!, 1e-12)
    assertEquals(0.5, p.periodSeconds!!, 1e-12)
    assertTrue(p.isSmallSlopeValid)

    val expectedAvgEnergy = 0.5 * 0.04 * (4.0 * PI) * (4.0 * PI) * 0.05 * 0.05
    val expectedAvgPower = expectedAvgEnergy * 20.0
    assertEquals(expectedAvgEnergy, p.averageEnergyDensityJPerM, 1e-12)
    assertEquals(expectedAvgPower, p.averagePowerWatts, 1e-12)
    assertEquals(expectedAvgEnergy * 10.0, p.energyPerWavelengthJ, 1e-12)

    val engine = WaveEnergyPowerEngine(p)
    val s = engine.evaluate(xM = 1.73, tSeconds = 0.21)
    assertEquals(s.kineticDensityJPerM, s.potentialDensityJPerM, 1e-12)
    assertEquals(p.waveSpeedMPerS * s.totalDensityJPerM, s.instantaneousPowerWatts, 1e-12)
    assertTrue(s.instantaneousPowerWatts >= 0.0)

    // Numerical time average matches analytical ½ μ v ω² A²
    assertEquals(p.averagePowerWatts, engine.numericalAveragePowerAt(1.73), 1e-10)
  }

  @Test
  fun leftTravelingWave_reversesInstantaneousAndAveragePowerSign() {
    val right = WaveEnergyPowerParameters.baseline()
    val left = WaveEnergyPowerParameters.leftTraveling()
    assertEquals(-right.averagePowerWatts, left.averagePowerWatts, 1e-12)

    val leftEngine = WaveEnergyPowerEngine(left)
    val s = leftEngine.evaluate(xM = 2.4, tSeconds = 0.13)
    assertTrue(s.instantaneousPowerWatts <= 0.0)
    assertEquals(-left.waveSpeedMPerS * s.totalDensityJPerM, s.instantaneousPowerWatts, 1e-12)
    assertEquals(left.averagePowerWatts, leftEngine.numericalAveragePowerAt(2.4), 1e-10)
  }

  @Test
  fun amplitudeFrequencyDensityAndTensionScaling_matchAnalyticalLaws() {
    val base = WaveEnergyPowerParameters.baseline()
    val amp2x = WaveEnergyPowerParameters.highAmplitude()
    val freq2x = WaveEnergyPowerParameters.highFrequency()
    val mu4x = WaveEnergyPowerParameters.heavyString()

    // P ∝ A²
    assertEquals(4.0, amp2x.averagePowerWatts / base.averagePowerWatts, 1e-12)
    assertEquals(4.0, amp2x.averageEnergyDensityJPerM / base.averageEnergyDensityJPerM, 1e-12)

    // P ∝ f²
    assertEquals(4.0, freq2x.averagePowerWatts / base.averagePowerWatts, 1e-12)
    assertEquals(4.0, freq2x.averageEnergyDensityJPerM / base.averageEnergyDensityJPerM, 1e-12)

    // At fixed T: μ -> 4μ halves v and doubles P = ½ √(μT) ω² A²
    assertEquals(0.5, mu4x.waveSpeedMPerS / base.waveSpeedMPerS, 1e-12)
    assertEquals(2.0, mu4x.averagePowerWatts / base.averagePowerWatts, 1e-12)

    // At fixed μ: T -> 4T doubles v and doubles P
    val t4x = base.copy(tensionNewtons = base.tensionNewtons * 4.0)
    assertEquals(2.0, t4x.waveSpeedMPerS / base.waveSpeedMPerS, 1e-12)
    assertEquals(2.0, t4x.averagePowerWatts / base.averagePowerWatts, 1e-12)
    assertEquals(sqrt(t4x.tensionNewtons / t4x.linearMassDensityKgPerM), t4x.waveSpeedMPerS, 1e-12)
  }

  @Test
  fun standingWave_hasLocalOscillatingPowerButZeroNetAverageTransport() {
    val stand = WaveEnergyPowerParameters.standingComparison()
    assertEquals(0.0, stand.averagePowerWatts, 0.0)
    assertEquals(0.5 * WaveEnergyPowerParameters.baseline().averageEnergyDensityJPerM, stand.averageEnergyDensityJPerM, 1e-12)

    val engine = WaveEnergyPowerEngine(stand)
    val lambda = stand.wavelengthM!!
    // At x = λ/8, sin(2kx) = sin(π/2) = 1; at ωt = π/4, sin(2ωt) = 1 => peak rightward local flux
    val tPlus = 1.0 / (8.0 * stand.frequencyHz)
    val sPlus = engine.evaluate(lambda / 8.0, tPlus)
    assertEquals(stand.peakInstantaneousPowerWatts, sPlus.instantaneousPowerWatts, 1e-12)

    // At ωt = 3π/4, flux reverses identically
    val tMinus = 3.0 / (8.0 * stand.frequencyHz)
    val sMinus = engine.evaluate(lambda / 8.0, tMinus)
    assertEquals(-stand.peakInstantaneousPowerWatts, sMinus.instantaneousPowerWatts, 1e-12)

    // Time-averaged power over a full cycle is strictly zero everywhere
    assertEquals(0.0, engine.numericalAveragePowerAt(lambda / 8.0), 1e-12)
    assertEquals(0.0, engine.numericalAveragePowerAt(lambda / 3.0), 1e-12)
  }

  @Test
  fun degenerateAndInvalidParameters_handledSafely() {
    val zeroAmp = WaveEnergyPowerParameters(amplitudeM = 0.0)
    assertEquals(0.0, zeroAmp.averageEnergyDensityJPerM, 0.0)
    assertEquals(0.0, zeroAmp.averagePowerWatts, 0.0)

    val zeroFreq = WaveEnergyPowerParameters(frequencyHz = 0.0)
    assertNull(zeroFreq.wavelengthM)
    assertNull(zeroFreq.periodSeconds)
    assertEquals(0.0, zeroFreq.waveNumberRadPerM, 0.0)
    assertEquals(0.0, zeroFreq.averagePowerWatts, 0.0)
    assertEquals(0.0, WaveEnergyPowerEngine(zeroFreq).evaluate(1.0, 0.5).instantaneousPowerWatts, 0.0)

    val engine = WaveEnergyPowerEngine()
    assertFalse(engine.step(0.0))
    assertFalse(engine.step(-0.1))
    assertFalse(engine.step(Double.NaN))
    assertTrue(engine.step(0.01))
    assertEquals(0.01, engine.timeSeconds, 1e-15)
    engine.reset()
    assertEquals(0.0, engine.timeSeconds, 0.0)

    val invalidBuilders = listOf(
      { WaveEnergyPowerParameters(amplitudeM = -0.01) },
      { WaveEnergyPowerParameters(frequencyHz = -1.0) },
      { WaveEnergyPowerParameters(linearMassDensityKgPerM = 0.0) },
      { WaveEnergyPowerParameters(tensionNewtons = -5.0) },
      { WaveEnergyPowerParameters(tensionNewtons = Double.NaN) },
      { WaveEnergyPowerParameters(linearMassDensityKgPerM = Double.POSITIVE_INFINITY) },
    )
    for (build in invalidBuilders) {
      var threw = false
      try {
        build()
      } catch (_: IllegalArgumentException) {
        threw = true
      }
      assertTrue("Expected IllegalArgumentException", threw)
    }
  }
}
