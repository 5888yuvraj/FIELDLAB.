package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveTransmissionEngineTest {

  @Test
  fun matchedImpedanceTransmitsAllEnergyWithZeroReflection() {
    val p = WaveTransmissionParameters.matched()
    assertEquals(0.0, p.amplitudeReflectionCoeff, 1e-12)
    assertEquals(1.0, p.amplitudeTransmissionCoeff, 1e-12)
    assertEquals(0.0, p.energyReflectionCoeff, 1e-12)
    assertEquals(1.0, p.energyTransmissionCoeff, 1e-12)
    assertEquals(1.0, p.energyReflectionCoeff + p.energyTransmissionCoeff, 1e-12)
    assertEquals(p.wavelength1M, p.wavelength2M, 1e-12)
    assertEquals(p.waveSpeed1MPerS, p.waveSpeed2MPerS, 1e-12)
    assertEquals(0.0, p.powerBalanceResidualWatts, 1e-12)
  }

  @Test
  fun lightToHeavyInvertsReflectedWaveAndShortensWavelength() {
    val p = WaveTransmissionParameters.lightToHeavy()
    // T=16, μ₁=1 -> Z₁=4, v₁=4; μ₂=9 -> Z₂=12, v₂=4/3
    assertEquals(4.0, p.impedance1, 1e-12)
    assertEquals(12.0, p.impedance2, 1e-12)
    assertEquals(-0.5, p.amplitudeReflectionCoeff, 1e-12)
    assertEquals(0.5, p.amplitudeTransmissionCoeff, 1e-12)
    assertEquals(0.25, p.energyReflectionCoeff, 1e-12)
    assertEquals(0.75, p.energyTransmissionCoeff, 1e-12)
    assertEquals(1.0, p.energyReflectionCoeff + p.energyTransmissionCoeff, 1e-12)
    assertTrue(p.isReflectedPhaseInverted)
    assertEquals(1.0 / 3.0, p.wavelengthRatio, 1e-12)
    assertEquals(p.waveSpeed1MPerS / p.wavelength1M, p.waveSpeed2MPerS / p.wavelength2M, 1e-12)
    assertEquals(0.0, p.powerBalanceResidualWatts, 1e-12)
  }

  @Test
  fun heavyToLightAllowsAmplitudeTransmissionAboveOneWhileConservingEnergy() {
    val p = WaveTransmissionParameters.heavyToLight()
    // r = +0.5, t = 1.5 (> 1.0!), t² = 2.25 (WRONG for energy!), true T_E = (Z₂/Z₁)·t² = (1/3)*2.25 = 0.75
    assertEquals(0.5, p.amplitudeReflectionCoeff, 1e-12)
    assertEquals(1.5, p.amplitudeTransmissionCoeff, 1e-12)
    assertTrue(p.amplitudeTransmissionCoeff > 1.0)
    assertEquals(2.25, p.naiveAmplitudeRatioSquared, 1e-12)
    assertEquals(0.75, p.energyTransmissionCoeff, 1e-12)
    assertEquals(
      p.energyTransmissionCoeff,
      WaveTransmissionEngine.energyTransmittanceFromFlux(p.impedance1, p.impedance2, p.amplitudeTransmissionCoeff),
      1e-12,
    )
    assertEquals(1.0, p.energyReflectionCoeff + p.energyTransmissionCoeff, 1e-12)
    assertFalse(p.isReflectedPhaseInverted)
    assertEquals(3.0, p.wavelengthRatio, 1e-12)
    assertEquals(0.0, p.powerBalanceResidualWatts, 1e-12)
  }

  @Test
  fun junctionDisplacementContinuityHoldsForSinusoidalAndPulseModes() {
    val sineEngine = WaveTransmissionEngine(WaveTransmissionParameters.lightToHeavy())
    val xJ = sineEngine.parameters.junctionXM
    val leftSine = sineEngine.evaluate(xJ, 0.37).resultantM
    val rightSine = sineEngine.evaluate(xJ + 1e-6, 0.37).transmittedM
    assertEquals(leftSine, rightSine, 1e-4)

    val pulseEngine = WaveTransmissionEngine(WaveTransmissionParameters.heavyToLightPulse())
    val tHit = pulseEngine.junctionArrivalTimeSeconds
    val leftPulse = pulseEngine.evaluate(xJ, tHit - 0.1).resultantM
    val rightPulse = pulseEngine.evaluate(xJ + 1e-6, tHit - 0.1).transmittedM
    assertEquals(leftPulse, rightPulse, 1e-4)
  }

  @Test
  fun extremeMismatchLimitsApproachTotalReflectionWithoutNaN() {
    val extreme = WaveTransmissionParameters.extremeMismatch()
    // T=16, μ₁=0.25 -> Z₁=2; μ₂=16 -> Z₂=16 => r = -14/18 = -7/9, R = 49/81, T_E = 32/81
    assertEquals(-7.0 / 9.0, extreme.amplitudeReflectionCoeff, 1e-12)
    assertEquals(2.0 / 9.0, extreme.amplitudeTransmissionCoeff, 1e-12)
    assertEquals(49.0 / 81.0, extreme.energyReflectionCoeff, 1e-12)
    assertEquals(32.0 / 81.0, extreme.energyTransmissionCoeff, 1e-12)
    assertEquals(1.0, extreme.energyReflectionCoeff + extreme.energyTransmissionCoeff, 1e-12)
    assertEquals(0.0, extreme.powerBalanceResidualWatts, 1e-12)
  }

  @Test
  fun zeroAmplitudeAndInvalidInputsAreHandledSafely() {
    val zero = WaveTransmissionEngine(WaveTransmissionParameters(incidentAmplitudeM = 0.0))
    assertEquals(0.0, zero.evaluate(4.0, 0.5).resultantM, 0.0)
    assertEquals(0.0, zero.parameters.incidentPowerWatts, 0.0)
    assertEquals(0.0, zero.parameters.transmittedPowerWatts, 0.0)
    assertFalse(zero.step(0.0))
    assertFalse(zero.step(-0.2))

    var threw = false
    try {
      WaveTransmissionParameters(frequencyHz = 0.0)
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue(threw)

    var threwMu = false
    try {
      WaveTransmissionParameters(density2KgPerM = -1.0)
    } catch (_: IllegalArgumentException) {
      threwMu = true
    }
    assertTrue(threwMu)
  }
}
